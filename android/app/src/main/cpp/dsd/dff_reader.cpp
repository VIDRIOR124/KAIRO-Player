// ═══════════════════════════════════════════════════════════════════════
// dff_reader.cpp — Implementación del lector Philips DSDIFF (.dff)
// ═══════════════════════════════════════════════════════════════════════

#include "dff_reader.h"
#include "logging.h"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <unistd.h>

namespace hifi::dsd {

namespace {

constexpr size_t kDffReadChunkFrames = 2048;

uint16_t read_be16(const uint8_t* b) noexcept {
    return static_cast<uint16_t>((static_cast<uint16_t>(b[0]) << 8) | b[1]);
}

uint32_t read_be32(const uint8_t* b) noexcept {
    return (static_cast<uint32_t>(b[0]) << 24) |
           (static_cast<uint32_t>(b[1]) << 16) |
           (static_cast<uint32_t>(b[2]) << 8)  |
           static_cast<uint32_t>(b[3]);
}

uint64_t read_be64(const uint8_t* b) noexcept {
    return (static_cast<uint64_t>(read_be32(b)) << 32) | read_be32(b + 4);
}

bool pread_exact(int fd, void* dst, size_t len, uint64_t offset) {
    auto* ptr = static_cast<uint8_t*>(dst);
    size_t remaining = len;
    uint64_t pos = offset;

    while (remaining > 0) {
        const ssize_t n = pread(fd, ptr, remaining, static_cast<off_t>(pos));
        if (n < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (n == 0) {
            return false;
        }
        ptr       += n;
        pos       += static_cast<uint64_t>(n);
        remaining -= static_cast<size_t>(n);
    }
    return true;
}

struct ChunkHeader {
    char     id[4];
    uint64_t size;
};

bool read_chunk_header(int fd, uint64_t offset, ChunkHeader& out) {
    uint8_t raw[12]{};
    if (!pread_exact(fd, raw, sizeof(raw), offset)) {
        return false;
    }
    std::memcpy(out.id, raw, 4);
    out.size = read_be64(raw + 4);
    return true;
}

} // anonymous namespace

DffReader::~DffReader() {
    close();
}

bool DffReader::open(int fd) {
    close();

    if (fd < 0) {
        LOGE("DffReader::open: invalid fd=%d", fd);
        return false;
    }

    fd_ = dup(fd);
    if (fd_ < 0) {
        LOGE("DffReader::open: dup(fd=%d) failed: %s", fd, strerror(errno));
        return false;
    }

    // Cabecera raíz: "FRM8" (4) + form_size (8 BE) + "DSD " (4)
    ChunkHeader root{};
    if (!read_chunk_header(fd_, 0, root) || std::memcmp(root.id, "FRM8", 4) != 0) {
        LOGE("DffReader: missing FRM8 signature");
        close();
        return false;
    }

    char form_type[4]{};
    if (!pread_exact(fd_, form_type, 4, 12) || std::memcmp(form_type, "DSD ", 4) != 0) {
        LOGE("DffReader: FRM8 formType is not 'DSD '");
        close();
        return false;
    }

    info_ = {};
    info_.container       = DsdContainerType::DFF;
    info_.bits_per_sample = 8;
    info_.lsb_first       = false; // DSDIFF siempre es MSB-first

    const uint64_t form_end = 12u + root.size;
    uint64_t cursor = 16u;
    bool found_prop = false;
    bool found_dsd_data = false;

    while (cursor + 12u <= form_end) {
        ChunkHeader ch{};
        if (!read_chunk_header(fd_, cursor, ch)) {
            break;
        }

        const uint64_t data_pos = cursor + 12u;
        const uint64_t padded_size = ch.size + (ch.size & 1u);

        if (std::memcmp(ch.id, "PROP", 4) == 0) {
            found_prop = parse_prop_chunk(data_pos, ch.size);
        } else if (std::memcmp(ch.id, "DSD ", 4) == 0) {
            info_.data_offset     = data_pos;
            info_.data_size_bytes = ch.size;
            found_dsd_data        = true;
        } else if (std::memcmp(ch.id, "DST ", 4) == 0) {
            info_.is_compressed_dst = true;
            LOGE("DffReader: DST lossless compression is not supported yet (uncompressed DSD required)");
            close();
            return false;
        }

        if (data_pos + padded_size <= cursor) break; // Protección overflow
        cursor = data_pos + padded_size;
    }

    if (info_.is_compressed_dst) {
        LOGE("DffReader: DST-compressed DFF file rejected");
        close();
        return false;
    }

    if (!found_prop || !found_dsd_data || info_.channels == 0 ||
        info_.channels > 8 || info_.dsd_sample_rate == 0)
    {
        LOGE("DffReader: incomplete DFF metadata (prop=%d, data=%d, ch=%u, rate=%u)",
             found_prop, found_dsd_data, info_.channels, info_.dsd_sample_rate);
        close();
        return false;
    }

    const uint64_t bytes_per_dop_frame = static_cast<uint64_t>(info_.channels) * 2u;
    total_dop_frames_ = info_.data_size_bytes / bytes_per_dop_frame;
    info_.total_samples_per_ch = total_dop_frames_ * 16u;
    current_dop_frame_ = 0;

    read_scratch_.assign(kDffReadChunkFrames * static_cast<size_t>(bytes_per_dop_frame), 0);

    LOGI("DFF opened: %s (%u Hz -> DoP %u Hz), %u ch, MSB-first, duration=%.2f s",
         info_.dsd_label().c_str(),
         info_.dsd_sample_rate,
         info_.dop_pcm_rate(),
         info_.channels,
         info_.duration_seconds());

    return true;
}

bool DffReader::parse_prop_chunk(uint64_t prop_data_offset, uint64_t prop_data_size) {
    if (prop_data_size < 4u) return false;

    char prop_type[4]{};
    if (!pread_exact(fd_, prop_type, 4, prop_data_offset) ||
        std::memcmp(prop_type, "SND ", 4) != 0)
    {
        return false;
    }

    const uint64_t prop_end = prop_data_offset + prop_data_size;
    uint64_t cursor = prop_data_offset + 4u;

    while (cursor + 12u <= prop_end) {
        ChunkHeader sub{};
        if (!read_chunk_header(fd_, cursor, sub)) {
            break;
        }

        const uint64_t sub_data = cursor + 12u;
        const uint64_t padded_size = sub.size + (sub.size & 1u);

        if (std::memcmp(sub.id, "FS  ", 4) == 0 && sub.size >= 4u) {
            uint8_t raw[4]{};
            if (pread_exact(fd_, raw, 4, sub_data)) {
                info_.dsd_sample_rate = read_be32(raw);
            }
        } else if (std::memcmp(sub.id, "CHNL", 4) == 0 && sub.size >= 2u) {
            uint8_t raw[2]{};
            if (pread_exact(fd_, raw, 2, sub_data)) {
                info_.channels = read_be16(raw);
            }
        } else if (std::memcmp(sub.id, "CMPR", 4) == 0 && sub.size >= 4u) {
            char cmpr[4]{};
            if (pread_exact(fd_, cmpr, 4, sub_data)) {
                if (std::memcmp(cmpr, "DST ", 4) == 0) {
                    info_.is_compressed_dst = true;
                }
            }
        }

        if (sub_data + padded_size <= cursor) break;
        cursor = sub_data + padded_size;
    }

    return info_.dsd_sample_rate > 0 && info_.channels > 0;
}

void DffReader::close() {
    if (fd_ >= 0) {
        ::close(fd_);
        fd_ = -1;
    }
    read_scratch_.clear();
    total_dop_frames_  = 0;
    current_dop_frame_ = 0;
}

size_t DffReader::read_dop_pairs_msb(uint8_t* dst, size_t dop_frames_requested) {
    if (fd_ < 0 || dst == nullptr || dop_frames_requested == 0 ||
        current_dop_frame_ >= total_dop_frames_)
    {
        return 0;
    }

    const uint32_t ch_count = info_.channels;
    const size_t bytes_per_dop_frame = static_cast<size_t>(ch_count) * 2u;
    const uint64_t remaining = total_dop_frames_ - current_dop_frame_;
    const size_t target_frames = static_cast<size_t>(
        std::min<uint64_t>(dop_frames_requested, remaining));

    size_t produced = 0;
    uint8_t* out = dst;

    while (produced < target_frames) {
        const size_t chunk_frames = std::min<size_t>(
            target_frames - produced, kDffReadChunkFrames);
        const size_t chunk_bytes = chunk_frames * bytes_per_dop_frame;
        const uint64_t file_offset =
            info_.data_offset + (current_dop_frame_ * bytes_per_dop_frame);

        if (!pread_exact(fd_, read_scratch_.data(), chunk_bytes, file_offset)) {
            LOGW("DffReader: pread failed at frame %llu",
                 static_cast<unsigned long long>(current_dop_frame_));
            break;
        }

        // En DFF los bytes vienen intercalados como [L0, R0, L1, R1] por DoP frame.
        // Reordenamos a [L0, L1, R0, R1] (par MSB-first por canal) para DopPacker.
        const uint8_t* src = read_scratch_.data();
        for (size_t f = 0; f < chunk_frames; ++f) {
            const uint8_t* row0 = src;            // Primeros 8 bits DSD de cada canal
            const uint8_t* row1 = src + ch_count; // Siguientes 8 bits DSD de cada canal
            for (uint32_t ch = 0; ch < ch_count; ++ch) {
                out[0] = row0[ch];
                out[1] = row1[ch];
                out += 2;
            }
            src += bytes_per_dop_frame;
        }

        produced           += chunk_frames;
        current_dop_frame_ += chunk_frames;
    }

    return produced;
}

bool DffReader::seek_seconds(double seconds) {
    if (fd_ < 0 || info_.dop_pcm_rate() == 0) return false;

    const double clamped = std::clamp(seconds, 0.0, info_.duration_seconds());
    const uint64_t target_frame = static_cast<uint64_t>(
        clamped * static_cast<double>(info_.dop_pcm_rate()));

    current_dop_frame_ = std::min<uint64_t>(target_frame, total_dop_frames_);
    return true;
}

double DffReader::current_position_seconds() const noexcept {
    if (info_.dop_pcm_rate() == 0) return 0.0;
    return static_cast<double>(current_dop_frame_) /
           static_cast<double>(info_.dop_pcm_rate());
}

} // namespace hifi::dsd
