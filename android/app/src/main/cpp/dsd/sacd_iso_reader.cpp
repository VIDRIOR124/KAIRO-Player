// ═══════════════════════════════════════════════════════════════════════
// sacd_iso_reader.cpp — Implementación Scarlet Book SACD ISO + DST
// ═══════════════════════════════════════════════════════════════════════

#include "sacd_iso_reader.h"
#include "logging.h"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <sstream>
#include <unistd.h>

namespace hifi::dsd {

namespace {

constexpr uint32_t kSacdLsnSize        = 2048;
constexpr uint32_t kSacdSampleRate     = 2822400; // DSD64 (64 * 44100 Hz)
constexpr uint32_t kSacdFrameRate      = 75;      // 75 frames SACD por segundo
constexpr uint32_t kMasterTocLsn       = 510;
constexpr uint32_t kMasterTocSectors   = 10;
constexpr size_t   kMaxDstFrameBytes   = 65536;
constexpr size_t   kDsdBytesPerChFrame = 4704;    // 588 * 8 bytes = 1/75 s de DSD64
constexpr size_t   kDopFramesPerSacd   = 2352;    // 4704 / 2 pares de bytes por frame SACD
constexpr uint8_t  kDataTypeAudio      = 2;

uint16_t read_be16(const uint8_t* p) noexcept {
    return static_cast<uint16_t>((static_cast<uint16_t>(p[0]) << 8) | p[1]);
}

uint32_t read_be32(const uint8_t* p) noexcept {
    return (static_cast<uint32_t>(p[0]) << 24) |
           (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8)  |
           static_cast<uint32_t>(p[3]);
}

bool pread_exact(int fd, void* dst, size_t len, uint64_t offset) noexcept {
    auto* ptr = static_cast<uint8_t*>(dst);
    size_t rem = len;
    uint64_t pos = offset;

    while (rem > 0) {
        const ssize_t n = pread(fd, ptr, rem, static_cast<off_t>(pos));
        if (n < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (n == 0) return false;
        ptr += n;
        pos += static_cast<uint64_t>(n);
        rem -= static_cast<size_t>(n);
    }
    return true;
}

/**
 * Convierte cadenas ISO-646 / ISO-8859-1 / UTF-8 de SACDText a UTF-8 limpio
 * y escapado para JSON/JNI (evita crashes de NewStringUTF en Android ART).
 */
std::string sanitize_sacd_string(const uint8_t* raw, size_t max_len) {
    std::string out;
    out.reserve(64);
    for (size_t i = 0; i < max_len && raw[i] != 0; ++i) {
        const uint8_t c = raw[i];
        if (c < 0x20) {
            out.push_back(' ');
        } else if (c < 0x80) {
            out.push_back(static_cast<char>(c));
        } else {
            // Conversión directa ISO-8859-1 -> UTF-8 de 2 bytes
            out.push_back(static_cast<char>(0xC0 | (c >> 6)));
            out.push_back(static_cast<char>(0x80 | (c & 0x3F)));
        }
    }
    // Trim espacios finales
    while (!out.empty() && out.back() == ' ') {
        out.pop_back();
    }
    return out;
}

std::string json_escape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 8);
    for (unsigned char c : s) {
        switch (c) {
            case '"':  out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += ' '; break;
            case '\r': break;
            case '\t': out += ' '; break;
            default:
                if (c >= 0x20) out.push_back(static_cast<char>(c));
                break;
        }
    }
    return out;
}

uint8_t decode_frame_channel_count(uint8_t flags_byte, uint8_t fallback_ch) noexcept {
    const uint8_t ch_bit_2 = (flags_byte >> 1) & 1u;
    const uint8_t ch_bit_3 = flags_byte & 1u;
    if (ch_bit_2 == 1 && ch_bit_3 == 0) return 6;
    if (ch_bit_2 == 0 && ch_bit_3 == 1) return 5;
    if (ch_bit_2 == 0 && ch_bit_3 == 0) return 2;
    return fallback_ch;
}

} // anonymous namespace

std::string SacdAlbumMetadata::to_json(int active_track_index) const {
    std::ostringstream js;
    js << "{\n";
    js << "  \"albumTitle\": \"" << json_escape(album_title) << "\",\n";
    js << "  \"albumArtist\": \"" << json_escape(album_artist) << "\",\n";
    js << "  \"isDst\": " << (is_dst_area ? "true" : "false") << ",\n";
    js << "  \"activeTrackIndex\": " << active_track_index << ",\n";
    js << "  \"tracks\": [\n";
    for (size_t i = 0; i < tracks.size(); ++i) {
        const auto& t = tracks[i];
        js << "    {\n";
        js << "      \"index\": " << t.index << ",\n";
        js << "      \"number\": " << t.track_number << ",\n";
        js << "      \"title\": \"" << json_escape(t.title) << "\",\n";
        js << "      \"performer\": \"" << json_escape(t.performer) << "\",\n";
        js << "      \"durationSeconds\": " << t.duration_seconds << "\n";
        js << "    }" << (i + 1 < tracks.size() ? "," : "") << "\n";
    }
    js << "  ]\n";
    js << "}";
    return js.str();
}

SacdIsoReader::~SacdIsoReader() {
    close();
}

bool SacdIsoReader::probe_is_sacd_iso(int fd) noexcept {
    if (fd < 0) return false;
    char sig[8]{};
    if (pread_exact(fd, sig, 8, static_cast<uint64_t>(kMasterTocLsn) * 2048ULL) &&
        std::memcmp(sig, "SACDMTOC", 8) == 0)
    {
        return true;
    }
    if (pread_exact(fd, sig, 8, static_cast<uint64_t>(kMasterTocLsn) * 2064ULL + 12ULL) &&
        std::memcmp(sig, "SACDMTOC", 8) == 0)
    {
        return true;
    }
    return false;
}

bool SacdIsoReader::read_lsn_sectors(uint32_t lsn, uint32_t count, uint8_t* dst) const {
    if (fd_ < 0 || dst == nullptr || count == 0) return false;

    if (raw_sector_size_ == kSacdLsnSize && sector_lead_in_ == 0) {
        const uint64_t offset = static_cast<uint64_t>(lsn) * kSacdLsnSize;
        const size_t bytes = static_cast<size_t>(count) * kSacdLsnSize;
        return pread_exact(fd_, dst, bytes, offset);
    }

    // Modo 2064 bytes/sector (12B header + 2048B payload + 4B trailer)
    for (uint32_t i = 0; i < count; ++i) {
        const uint64_t offset =
            static_cast<uint64_t>(lsn + i) * raw_sector_size_ + sector_lead_in_;
        if (!pread_exact(fd_, dst + (static_cast<size_t>(i) * kSacdLsnSize), kSacdLsnSize, offset)) {
            return false;
        }
    }
    return true;
}

bool SacdIsoReader::open(int fd) {
    close();
    if (fd < 0) return false;

    fd_ = dup(fd);
    if (fd_ < 0) {
        LOGE("SacdIsoReader: dup(fd=%d) failed: %s", fd, strerror(errno));
        return false;
    }

    const off_t end_off = lseek(fd_, 0, SEEK_END);
    file_size_ = (end_off > 0) ? static_cast<uint64_t>(end_off) : 0;

    char sig[8]{};
    if (pread_exact(fd_, sig, 8, static_cast<uint64_t>(kMasterTocLsn) * 2048ULL) &&
        std::memcmp(sig, "SACDMTOC", 8) == 0)
    {
        raw_sector_size_ = 2048;
        sector_lead_in_  = 0;
    } else if (pread_exact(fd_, sig, 8, static_cast<uint64_t>(kMasterTocLsn) * 2064ULL + 12ULL) &&
               std::memcmp(sig, "SACDMTOC", 8) == 0)
    {
        raw_sector_size_ = 2064;
        sector_lead_in_  = 12;
    } else {
        LOGE("SacdIsoReader: SACDMTOC not found at sector 510");
        close();
        return false;
    }

    if (!parse_master_and_area_toc() || album_.tracks.empty()) {
        LOGE("SacdIsoReader: failed to parse Scarlet Book Area TOC or no tracks found");
        close();
        return false;
    }

    sector_buf_.assign(kSacdLsnSize, 0);
    asm_frame_.data.assign(kMaxDstFrameBytes, 0);
    muxed_dsd_buf_.assign(6 * kDsdBytesPerChFrame, 0); // Soporta hasta 6ch antes de extraer L/R
    decoded_pairs_buf_.reserve(8 * kDopFramesPerSacd * 4); // Hasta 7 frames DST por sector sin realocar

    if (!select_track(0)) {
        close();
        return false;
    }

    LOGI("SACD ISO opened: '%s' by '%s' (%zu tracks, %s, sector=%u B)",
         album_.album_title.c_str(),
         album_.album_artist.c_str(),
         album_.tracks.size(),
         album_.is_dst_area ? "DST Lossless" : "Plain DSD",
         raw_sector_size_);

    return true;
}

bool SacdIsoReader::parse_master_and_area_toc() {
    std::vector<uint8_t> mtoc(kMasterTocSectors * kSacdLsnSize, 0);
    if (!read_lsn_sectors(kMasterTocLsn, kMasterTocSectors, mtoc.data())) {
        return false;
    }

    if (std::memcmp(mtoc.data(), "SACDMTOC", 8) != 0) {
        return false;
    }

    // Offsets exactos de master_toc_t según Scarlet Book (verificados con scarletbook.h):
    // 0..7: "SACDMTOC", 8..9: version, 10..15: res1, 16..19: set/seq, 20..23: res2,
    // 24..39: catalog(16), 40..55: genre(16), 56..63: res3(8) -> offset 64!
    const uint32_t area1_toc1_start = read_be32(mtoc.data() + 64);
    const uint32_t area1_toc2_start = read_be32(mtoc.data() + 68);
    const uint32_t area2_toc1_start = read_be32(mtoc.data() + 72);
    const uint32_t area2_toc2_start = read_be32(mtoc.data() + 76);
    // 80..83: disc_type + res4(3) -> offset 84!
    const uint16_t area1_toc_size   = read_be16(mtoc.data() + 84);
    const uint16_t area2_toc_size   = read_be16(mtoc.data() + 86);

    // Extraer título/artista del álbum desde SACDText (sector 511 = mtoc + 2048)
    const uint8_t* sacd_text = mtoc.data() + kSacdLsnSize;
    if (std::memcmp(sacd_text, "SACDText", 8) == 0) {
        const uint16_t album_title_pos  = read_be16(sacd_text + 16);
        const uint16_t album_artist_pos = read_be16(sacd_text + 18);
        const uint16_t disc_title_pos   = read_be16(sacd_text + 32);
        const uint16_t disc_artist_pos  = read_be16(sacd_text + 34);

        const uint16_t title_off = (album_title_pos > 0) ? album_title_pos : disc_title_pos;
        const uint16_t artist_off = (album_artist_pos > 0) ? album_artist_pos : disc_artist_pos;

        if (title_off > 0 && title_off < kSacdLsnSize) {
            album_.album_title = sanitize_sacd_string(sacd_text + title_off, kSacdLsnSize - title_off);
        }
        if (artist_off > 0 && artist_off < kSacdLsnSize) {
            album_.album_artist = sanitize_sacd_string(sacd_text + artist_off, kSacdLsnSize - artist_off);
        }
    }

    if (album_.album_title.empty()) {
        album_.album_title = "SACD Disc Image";
    }

    // Priorizar Area 1 (normalmente TWOCHTOC estéreo) y luego copia de respaldo TOC-2
    if (area1_toc1_start > 0 && area1_toc_size > 0 &&
        parse_area_toc(area1_toc1_start, area1_toc_size, true))
    {
        return true;
    }
    if (area1_toc2_start > 0 && area1_toc_size > 0 &&
        parse_area_toc(area1_toc2_start, area1_toc_size, true))
    {
        return true;
    }
    // Fallback a Area 2 si Area 1 no estaba presente o era multicanal
    if (area2_toc1_start > 0 && area2_toc_size > 0 &&
        parse_area_toc(area2_toc1_start, area2_toc_size, false))
    {
        return true;
    }
    if (area2_toc2_start > 0 && area2_toc_size > 0 &&
        parse_area_toc(area2_toc2_start, area2_toc_size, false))
    {
        return true;
    }

    return false;
}

bool SacdIsoReader::parse_area_toc(
    uint32_t toc_start_lsn,
    uint16_t toc_size_lsn,
    bool prefer_stereo)
{
    const uint16_t clamped_sectors = std::clamp<uint16_t>(toc_size_lsn, 1, 128);
    std::vector<uint8_t> area_buf(static_cast<size_t>(clamped_sectors) * kSacdLsnSize, 0);

    if (!read_lsn_sectors(toc_start_lsn, clamped_sectors, area_buf.data())) {
        return false;
    }

    const bool is_twoch = (std::memcmp(area_buf.data(), "TWOCHTOC", 8) == 0);
    const bool is_mulch = (std::memcmp(area_buf.data(), "MULCHTOC", 8) == 0);
    if (!is_twoch && !is_mulch) {
        return false;
    }
    if (prefer_stereo && !is_twoch) {
        return false;
    }

    // Offsets exactos de area_toc_t según Scarlet Book (verificados con scarletbook.h):
    // 0..7: id, 8..9: ver, 10..11: size, 12..15: res1, 16..19: max_byte_rate,
    // 20: sample_frequency, 21: frame_format (low nibble: 0=DST, 2=DSD_3_IN_14, 3=DSD_3_IN_16)
    // 22..31: res3(10), 32: channel_count
    // ... 64..66: total_playtime(3), 67: res7, 68: track_offset, 69: track_count,
    // 70..71: res8, 72..75: track_start, 76..79: track_end
    const uint16_t area_sectors  = std::min<uint16_t>(read_be16(area_buf.data() + 10), clamped_sectors);
    const uint8_t  frame_format  = area_buf[21] & 0x0Fu;
    const uint8_t  channel_count = std::clamp<uint8_t>(area_buf[32], 2, 6);
    const uint8_t  track_count   = area_buf[69];

    if (track_count == 0) {
        return false;
    }

    album_.is_dst_area   = (frame_format == 0);
    album_.area_channels = channel_count;
    album_.tracks.clear();
    album_.tracks.resize(track_count);

    for (uint8_t i = 0; i < track_count; ++i) {
        album_.tracks[i].index          = i;
        album_.tracks[i].track_number   = i + 1;
        album_.tracks[i].title          = "Track " + std::to_string(i + 1);
        album_.tracks[i].performer      = album_.album_artist;
        album_.tracks[i].is_dst_encoded = album_.is_dst_area;
    }

    bool found_trl1 = false;
    bool parsed_text = false;

    size_t offset = kSacdLsnSize;
    const size_t limit = static_cast<size_t>(area_sectors) * kSacdLsnSize;

    while (offset + kSacdLsnSize <= limit) {
        const uint8_t* p = area_buf.data() + offset;

        if (std::memcmp(p, "SACDTRL1", 8) == 0) {
            // 8..1027: uint32_t track_start_lsn[255]
            // 1028..2047: uint32_t track_length_lsn[255]
            for (uint8_t i = 0; i < track_count; ++i) {
                album_.tracks[i].start_lsn  = read_be32(p + 8 + static_cast<size_t>(i) * 4u);
                album_.tracks[i].length_lsn = read_be32(p + 8 + 255u * 4u + static_cast<size_t>(i) * 4u);
            }
            found_trl1 = true;
            offset += kSacdLsnSize;
        } else if (std::memcmp(p, "SACDTRL2", 8) == 0) {
            // start[255] (4B c/u) seguido de duration[255] (4B c/u: min, sec, frames, flags)
            const uint8_t* dur_base = p + 8 + (255u * 4u);
            for (uint8_t i = 0; i < track_count; ++i) {
                const uint8_t mins   = dur_base[static_cast<size_t>(i) * 4u + 0];
                const uint8_t secs   = dur_base[static_cast<size_t>(i) * 4u + 1];
                const uint8_t frames = dur_base[static_cast<size_t>(i) * 4u + 2];
                album_.tracks[i].duration_seconds =
                    static_cast<double>(mins) * 60.0 +
                    static_cast<double>(secs) +
                    (static_cast<double>(frames) / static_cast<double>(kSacdFrameRate));
            }
            offset += kSacdLsnSize;
        } else if (std::memcmp(p, "SACDTTxt", 8) == 0) {
            if (!parsed_text) {
                const size_t max_text_span = limit - offset;
                for (uint8_t i = 0; i < track_count; ++i) {
                    const uint16_t pos = read_be16(p + 8 + static_cast<size_t>(i) * 2u);
                    if (pos == 0 || pos + 6 >= max_text_span) continue;

                    const uint8_t item_count = p[pos];
                    size_t cursor = static_cast<size_t>(pos) + 4u;

                    for (uint8_t item = 0; item < item_count && cursor + 3 < max_text_span; ++item) {
                        const uint8_t text_type = p[cursor];
                        cursor += 2; // type + charset/padding byte
                        const std::string val = sanitize_sacd_string(p + cursor, max_text_span - cursor);
                        if (!val.empty()) {
                            if (text_type == 0x01) { // TRACK_TYPE_TITLE
                                album_.tracks[i].title = val;
                            } else if (text_type == 0x02) { // TRACK_TYPE_PERFORMER
                                album_.tracks[i].performer = val;
                            }
                        }
                        while (cursor < max_text_span && p[cursor] != 0) ++cursor;
                        while (cursor < max_text_span && p[cursor] == 0) ++cursor;
                    }
                }
                parsed_text = true;
            }
            offset += kSacdLsnSize;
        } else if (std::memcmp(p, "SACD_IGL", 8) == 0) {
            offset += kSacdLsnSize * 2u;
        } else if (std::memcmp(p, "SACD_ACC", 8) == 0) {
            offset += kSacdLsnSize * 32u;
        } else {
            offset += kSacdLsnSize;
        }
    }

    return found_trl1;
}

bool SacdIsoReader::select_track(int track_index) {
    if (track_index < 0 || static_cast<size_t>(track_index) >= album_.tracks.size()) {
        return false;
    }

    const auto& trk = album_.tracks[static_cast<size_t>(track_index)];
    if (trk.length_lsn == 0) {
        return false;
    }

    active_track_idx_ = track_index;
    track_start_lsn_  = trk.start_lsn;
    track_end_lsn_    = trk.start_lsn + trk.length_lsn;
    current_lsn_      = track_start_lsn_;

    // Reiniciar ensamblador y decodificador DST
    asm_frame_.size        = 0;
    asm_frame_.started     = false;
    asm_frame_.dst_encoded = trk.is_dst_encoded;
    asm_frame_.sector_count = 0;
    asm_frame_.channel_count = album_.area_channels;

    decoded_pairs_buf_.clear();
    decoded_pairs_avail_frames_ = 0;
    decoded_pairs_read_frame_   = 0;
    played_dop_frames_          = 0;

    if (!dst_decoder_.init(album_.area_channels, 64)) {
        LOGE("SacdIsoReader: failed to init DST decoder for %u channels", album_.area_channels);
        return false;
    }

    // Poblar DsdTrackInfo para DsdPlayer (siempre entregamos salida estéreo 2ch MSB-first)
    info_ = {};
    info_.container            = DsdContainerType::SACD_ISO;
    info_.dsd_sample_rate      = kSacdSampleRate;
    info_.channels             = 2;
    info_.bits_per_sample      = 8;
    info_.lsb_first            = false;
    info_.total_samples_per_ch = static_cast<uint64_t>(
        trk.duration_seconds * static_cast<double>(kSacdSampleRate));

    total_dop_frames_ = info_.total_samples_per_ch / 16u;
    if (total_dop_frames_ == 0) {
        total_dop_frames_ = static_cast<uint64_t>(trk.length_lsn) * 512u;
        info_.total_samples_per_ch = total_dop_frames_ * 16u;
    }

    LOGI("SACD Track #%d selected: '%s' (LSN %u..%u, %.2f s)",
         trk.track_number, trk.title.c_str(), track_start_lsn_, track_end_lsn_, trk.duration_seconds);

    return true;
}

void SacdIsoReader::commit_completed_sacd_frame() {
    uint8_t* muxed_src = nullptr;
    const uint8_t ch_count = std::clamp<uint8_t>(asm_frame_.channel_count, 2, 6);

    if (asm_frame_.dst_encoded) {
        if (ch_count != album_.area_channels || !dst_decoder_.is_initialized()) {
            album_.area_channels = ch_count;
            if (!dst_decoder_.init(ch_count, 64)) {
                asm_frame_.started = false;
                return;
            }
        }
        if (!dst_decoder_.decode_frame(asm_frame_.data.data(), asm_frame_.size, muxed_dsd_buf_.data())) {
            LOGW("SacdIsoReader: DST frame decode error; filling frame with DSD silence");
            std::memset(muxed_dsd_buf_.data(), 0x69, static_cast<size_t>(ch_count) * kDsdBytesPerChFrame);
        }
        muxed_src = muxed_dsd_buf_.data();
    } else {
        muxed_src = asm_frame_.data.data();
    }

    // Convertir 4704 muestras de byte intercaladas (ch_count canales) -> 2352 pares DoP estéreo (L, R)
    // Entrada por par temporal: fila 0 = [C0_0, C1_0, ...], fila 1 = [C0_1, C1_1, ...]
    // Salida estéreo para DopPacker: [L0, L1, R0, R1]
    // Anexar 2352 pares DoP estéreo [L0, L1, R0, R1] al FIFO (soporta múltiples frames por sector)
    const size_t prev_bytes = decoded_pairs_avail_frames_ * 4u;
    decoded_pairs_buf_.resize(prev_bytes + (kDopFramesPerSacd * 4u));
    uint8_t* out = decoded_pairs_buf_.data() + prev_bytes;
    const uint8_t* src = muxed_src;
    const size_t stride = static_cast<size_t>(ch_count) * 2u;

    for (size_t f = 0; f < kDopFramesPerSacd; ++f) {
        const uint8_t* row0 = src;
        const uint8_t* row1 = src + ch_count;
        out[0] = row0[0]; // L0 (MSB-first)
        out[1] = row1[0]; // L1 (MSB-first)
        out[2] = row0[1]; // R0 (MSB-first)
        out[3] = row1[1]; // R1 (MSB-first)
        out += 4;
        src += stride;
    }

    decoded_pairs_avail_frames_ += kDopFramesPerSacd;
    frame_ready_in_this_step_    = true;
    asm_frame_.started           = false;
}

bool SacdIsoReader::decode_next_sacd_frame() {
    frame_ready_in_this_step_ = false;

    while (!frame_ready_in_this_step_ && current_lsn_ < track_end_lsn_) {
        if (!read_lsn_sectors(current_lsn_, 1, sector_buf_.data())) {
            return false;
        }
        ++current_lsn_;

        const uint8_t* ptr = sector_buf_.data();
        const uint8_t* sector_end = ptr + kSacdLsnSize;

        // Byte 0: audio_frame_header_t (Big-Endian bit layout Scarlet Book)
        const uint8_t hdr = *ptr++;
        const uint8_t packet_count = (hdr >> 5) & 0x07u;
        const uint8_t frame_count  = (hdr >> 2) & 0x07u;
        const bool    dst_encoded  = (hdr & 0x01u) != 0;

        if (packet_count == 0 || packet_count > 7 || frame_count > 7) {
            continue;
        }

        struct PktInfo {
            bool     frame_start;
            uint8_t  data_type;
            uint16_t length;
        } pkts[7]{};

        if (ptr + (packet_count * 2u) > sector_end) continue;
        for (uint8_t i = 0; i < packet_count; ++i) {
            pkts[i].frame_start = ((ptr[0] >> 7) & 1u) != 0;
            pkts[i].data_type   = (ptr[0] >> 3) & 0x07u;
            pkts[i].length      = static_cast<uint16_t>(((ptr[0] & 0x07u) << 8) | ptr[1]);
            ptr += 2;
        }

        struct FrmInfo {
            int     sector_count;
            uint8_t channels;
        } frms[7]{};

        const size_t frm_hdr_size = dst_encoded ? 4u : 3u;
        if (ptr + (frame_count * frm_hdr_size) > sector_end) continue;

        for (uint8_t i = 0; i < frame_count; ++i) {
            if (dst_encoded) {
                const uint8_t flags = ptr[3];
                frms[i].sector_count = (flags >> 2) & 0x1Fu;
                frms[i].channels     = decode_frame_channel_count(flags, album_.area_channels);
            } else {
                frms[i].sector_count = 0;
                frms[i].channels     = album_.area_channels;
            }
            ptr += frm_hdr_size;
        }

        uint8_t frm_idx = 0;
        for (uint8_t p = 0; p < packet_count; ++p) {
            const auto& pkt = pkts[p];
            if (ptr + pkt.length > sector_end) {
                asm_frame_.started = false;
                break;
            }

            if (pkt.data_type == kDataTypeAudio) {
                if (pkt.frame_start) {
                    // Si había un frame completo previo esperando cierre, emitirlo
                    if (asm_frame_.started && asm_frame_.size > 0) {
                        const size_t expected_plain =
                            static_cast<size_t>(asm_frame_.channel_count) * kDsdBytesPerChFrame;
                        if ((asm_frame_.dst_encoded && asm_frame_.sector_count == 0) ||
                            (!asm_frame_.dst_encoded && asm_frame_.size == expected_plain))
                        {
                            commit_completed_sacd_frame();
                        }
                    }

                    asm_frame_.size          = 0;
                    asm_frame_.dst_encoded   = dst_encoded;
                    asm_frame_.started       = true;
                    if (frm_idx < frame_count) {
                        asm_frame_.sector_count  = frms[frm_idx].sector_count;
                        asm_frame_.channel_count = frms[frm_idx].channels;
                        ++frm_idx;
                    } else {
                        asm_frame_.sector_count  = 0;
                        asm_frame_.channel_count = album_.area_channels;
                    }
                }

                if (asm_frame_.started) {
                    if (asm_frame_.size + pkt.length <= kMaxDstFrameBytes) {
                        std::memcpy(asm_frame_.data.data() + asm_frame_.size, ptr, pkt.length);
                        asm_frame_.size += pkt.length;
                        if (asm_frame_.dst_encoded && asm_frame_.sector_count > 0) {
                            --asm_frame_.sector_count;
                        }

                        // Emitir tan pronto como el frame esté completo (evita sobrescritura si
                        // dos frames completan dentro del mismo sector)
                        const size_t expected_plain =
                            static_cast<size_t>(asm_frame_.channel_count) * kDsdBytesPerChFrame;
                        if ((asm_frame_.dst_encoded && asm_frame_.sector_count == 0) ||
                            (!asm_frame_.dst_encoded && asm_frame_.size == expected_plain))
                        {
                            commit_completed_sacd_frame();
                        }
                    } else {
                        asm_frame_.started = false;
                    }
                }
            }

            ptr += pkt.length;
        }
    }

    return frame_ready_in_this_step_;
}

size_t SacdIsoReader::read_dop_pairs_msb(uint8_t* dst, size_t dop_frames_requested) {
    if (fd_ < 0 || dst == nullptr || dop_frames_requested == 0) return 0;

    size_t produced = 0;
    uint8_t* out = dst;

    while (produced < dop_frames_requested) {
        if (decoded_pairs_read_frame_ >= decoded_pairs_avail_frames_) {
            decoded_pairs_buf_.clear();
            decoded_pairs_avail_frames_ = 0;
            decoded_pairs_read_frame_   = 0;
            if (!decode_next_sacd_frame()) {
                break;
            }
        }

        const size_t avail = decoded_pairs_avail_frames_ - decoded_pairs_read_frame_;
        const size_t chunk = std::min<size_t>(dop_frames_requested - produced, avail);
        const size_t chunk_bytes = chunk * 4u; // 2 canales * 2 bytes

        std::memcpy(
            out,
            decoded_pairs_buf_.data() + (decoded_pairs_read_frame_ * 4u),
            chunk_bytes
        );

        out                       += chunk_bytes;
        produced                  += chunk;
        decoded_pairs_read_frame_ += chunk;
        played_dop_frames_        += chunk;
    }

    return produced;
}

bool SacdIsoReader::seek_seconds(double seconds) {
    if (fd_ < 0 || track_end_lsn_ <= track_start_lsn_) return false;

    const double dur = std::max(info_.duration_seconds(), 0.001);
    const double ratio = std::clamp(seconds / dur, 0.0, 0.999);
    const uint32_t total_lsn = track_end_lsn_ - track_start_lsn_;

    current_lsn_ = track_start_lsn_ + static_cast<uint32_t>(ratio * static_cast<double>(total_lsn));
    asm_frame_.started          = false;
    asm_frame_.size             = 0;
    decoded_pairs_buf_.clear();
    decoded_pairs_avail_frames_ = 0;
    decoded_pairs_read_frame_   = 0;
    played_dop_frames_          = static_cast<uint64_t>(seconds * static_cast<double>(info_.dop_pcm_rate()));
    return true;
}

double SacdIsoReader::current_position_seconds() const noexcept {
    if (info_.dop_pcm_rate() == 0) return 0.0;
    return static_cast<double>(played_dop_frames_) /
           static_cast<double>(info_.dop_pcm_rate());
}

void SacdIsoReader::close() {
    dst_decoder_.close();
    if (fd_ >= 0) {
        ::close(fd_);
        fd_ = -1;
    }
    sector_buf_.clear();
    asm_frame_.data.clear();
    muxed_dsd_buf_.clear();
    decoded_pairs_buf_.clear();
    album_ = {};
    decoded_pairs_avail_frames_ = 0;
    decoded_pairs_read_frame_   = 0;
    played_dop_frames_          = 0;
}

} // namespace hifi::dsd
