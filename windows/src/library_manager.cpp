// ═══════════════════════════════════════════════════════════════════════
// library_manager.cpp — Escáner Nativo C++20 + Tags + Portadas LRU
// ═══════════════════════════════════════════════════════════════════════

#include "library_manager.h"
#include "win_posix_compat.h"
#include <sqlite3.h>

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <objbase.h>
#include <wincodec.h>
#else
#include <gdk-pixbuf/gdk-pixbuf.h>
#endif

#include <algorithm>
#include <cctype>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iomanip>
#include <sstream>

namespace fs = std::filesystem;
using json = nlohmann::json;

namespace hifi::native {

namespace {

std::string to_lower(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

std::string trim_meta(std::string s) {
    auto not_ws = [](unsigned char c) { return c > 0x20 && c != ':' && c != ';'; };
    while (!s.empty() && static_cast<unsigned char>(s.front()) <= 0x20) s.erase(s.begin());
    while (!s.empty() && !not_ws(static_cast<unsigned char>(s.back()))) s.pop_back();
    return s;
}

std::string clean_filename_title(std::string base) {
    size_t i = 0;
    while (i < base.size() && std::isdigit(static_cast<unsigned char>(base[i]))) ++i;
    if (i > 0 && i <= 3 && i < base.size() && (base[i] == ' ' || base[i] == '.' || base[i] == '-' || base[i] == '_')) {
        while (i < base.size() && (base[i] == ' ' || base[i] == '.' || base[i] == '-' || base[i] == '_')) ++i;
        if (i < base.size()) return base.substr(i);
    }
    return base;
}

std::string fnv1a_id(const std::string& input) {
    uint64_t h1 = 14695981039346656037ULL;
    uint64_t h2 = 1099511628211ULL;
    for (unsigned char c : input) {
        h1 ^= c;
        h1 *= 1099511628211ULL;
        h2 ^= (c + 0x9E);
        h2 *= 1099511628211ULL;
    }
    char buf[32];
    std::snprintf(buf, sizeof(buf), "%016llx%04x",
                  static_cast<unsigned long long>(h1),
                  static_cast<unsigned>(h2 & 0xFFFF));
    return std::string(buf);
}

int64_t now_epoch_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
               std::chrono::system_clock::now().time_since_epoch())
        .count();
}

std::string get_user_home_utf8() {
#ifdef _WIN32
    wchar_t buf[MAX_PATH]{};
    DWORD n = GetEnvironmentVariableW(L"USERPROFILE", buf, MAX_PATH);
    if (n > 0 && n < MAX_PATH) return hifi_wide_to_utf8(buf);
    return ".";
#else
    const char* h = std::getenv("HOME");
    return (h && h[0]) ? std::string(h) : std::string(".");
#endif
}

bool is_supported_ext(const std::string& ext) {
    static const std::unordered_set<std::string> exts = {
        "dsf", "dff", "iso", "cue", "flac", "wav", "mp3", "m4a", "aac", "alac", "ogg", "opus", "wma"
    };
    return exts.count(ext) > 0;
}

double parse_rg_db(const std::string& raw, bool& ok) {
    ok = false;
    try {
        std::string s;
        for (char c : raw) {
            if ((c >= '0' && c <= '9') || c == '.' || c == '-' || c == '+') s.push_back(c);
            else if (!s.empty()) break;
        }
        if (!s.empty()) {
            double v = std::stod(s);
            if (v >= -30.0 && v <= 30.0) { ok = true; return v; }
        }
    } catch (...) {}
    return 0.0;
}

uint16_t rd_le16(const uint8_t* p) { return static_cast<uint16_t>(p[0] | (p[1] << 8)); }
uint32_t rd_le32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}
uint64_t rd_le64(const uint8_t* p) {
    return static_cast<uint64_t>(rd_le32(p)) | (static_cast<uint64_t>(rd_le32(p + 4)) << 32);
}
uint32_t rd_be32(const uint8_t* p) {
    return (static_cast<uint32_t>(p[0]) << 24) | (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8) | static_cast<uint32_t>(p[3]);
}
uint32_t syncsafe_u32(const uint8_t* p) {
    return ((p[0] & 0x7Fu) << 21) | ((p[1] & 0x7Fu) << 14) | ((p[2] & 0x7Fu) << 7) | (p[3] & 0x7Fu);
}

std::string latin1_to_utf8(const uint8_t* data, size_t len) {
    std::string out;
    out.reserve(len);
    for (size_t i = 0; i < len; ++i) {
        uint8_t c = data[i];
        if (c == 0) break;
        if (c < 0x80) out.push_back(static_cast<char>(c));
        else {
            out.push_back(static_cast<char>(0xC0 | (c >> 6)));
            out.push_back(static_cast<char>(0x80 | (c & 0x3F)));
        }
    }
    return out;
}

std::string decode_id3_text(const uint8_t* data, size_t len) {
    if (len <= 1) return {};
    uint8_t enc = data[0];
    const uint8_t* p = data + 1;
    size_t n = len - 1;
    if (enc == 0) return latin1_to_utf8(p, n);
    if (enc == 3) {
        size_t actual = 0;
        while (actual < n && p[actual] != 0) ++actual;
        return LibraryManager::sanitize_utf8(std::string(reinterpret_cast<const char*>(p), actual));
    }
    // UTF-16 (enc 1 con BOM o enc 2 BE)
    bool be = (enc == 2);
    size_t start = 0;
    if (enc == 1 && n >= 2) {
        if (p[0] == 0xFE && p[1] == 0xFF) { be = true; start = 2; }
        else if (p[0] == 0xFF && p[1] == 0xFE) { be = false; start = 2; }
    }
    std::string out;
    auto append_cp = [&](uint32_t cp) {
        if (cp < 0x80) {
            out.push_back(static_cast<char>(cp));
        } else if (cp < 0x800) {
            out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    };
    for (size_t i = start; i + 1 < n; i += 2) {
        uint16_t u = be ? static_cast<uint16_t>((p[i] << 8) | p[i + 1])
                        : static_cast<uint16_t>(p[i] | (p[i + 1] << 8));
        if (u == 0) break;
        if (u >= 0xD800 && u <= 0xDBFF && i + 3 < n) {
            uint16_t u2 = be ? static_cast<uint16_t>((p[i + 2] << 8) | p[i + 3])
                             : static_cast<uint16_t>(p[i + 2] | (p[i + 3] << 8));
            if (u2 >= 0xDC00 && u2 <= 0xDFFF) {
                i += 2;
                append_cp(0x10000u + (((static_cast<uint32_t>(u) - 0xD800u) << 10) | (u2 - 0xDC00u)));
                continue;
            }
        }
        append_cp(u);
    }
    return out;
}

struct ParsedTags {
    std::string title, artist, album, genre, composer, work;
    int sampleRate = 0, bitDepth = 0;
    int64_t durationMs = 0;
    double rgTrackDb = 0.0, rgAlbumDb = 0.0;
    bool hasRgTrack = false, hasRgAlbum = false;
};

ParsedTags parse_id3v2(FILE* fp, int64_t offset, int64_t file_size) {
    ParsedTags t;
    if (offset + 10 >= file_size) return t;
    _fseeki64(fp, offset, SEEK_SET);
    uint8_t hdr[10]{};
    if (std::fread(hdr, 1, 10, fp) != 10 || std::memcmp(hdr, "ID3", 3) != 0) return t;
    uint8_t ver = hdr[3];
    uint32_t tag_sz = syncsafe_u32(hdr + 6);
    int64_t limit = std::min<int64_t>(offset + 10 + tag_sz, file_size);

    while (_ftelli64(fp) + 10 < limit) {
        uint8_t fh[10]{};
        if (std::fread(fh, 1, 10, fp) != 10 || fh[0] == 0) break;
        uint32_t fsz = (ver >= 4) ? syncsafe_u32(fh + 4) : rd_be32(fh + 4);
        if (fsz == 0 || _ftelli64(fp) + fsz > limit) break;
        std::string fid(reinterpret_cast<char*>(fh), 4);
        if ((fid == "TIT2" || fid == "TPE1" || fid == "TPE2" || fid == "TALB" || fid == "TCON" ||
             fid == "TCOM" || fid == "TIT1" || fid == "GRP1") && fsz < 8192) {
            std::vector<uint8_t> buf(fsz);
            if (std::fread(buf.data(), 1, fsz, fp) != fsz) break;
            std::string val = trim_meta(decode_id3_text(buf.data(), buf.size()));
            if (fid == "TIT2" && !val.empty()) t.title = val;
            else if (fid == "TPE1" && !val.empty()) t.artist = val;
            else if (fid == "TPE2" && t.artist.empty() && !val.empty()) t.artist = val;
            else if (fid == "TALB" && !val.empty()) t.album = val;
            else if (fid == "TCON" && !val.empty()) t.genre = val;
            else if (fid == "TCOM" && !val.empty()) t.composer = val;
            else if ((fid == "TIT1" || fid == "GRP1") && t.work.empty() && !val.empty()) t.work = val;
        } else if (fid == "TXXX" && fsz > 2 && fsz < 2048) {
            std::vector<uint8_t> buf(fsz);
            if (std::fread(buf.data(), 1, fsz, fp) != fsz) break;
            uint8_t enc = buf[0];
            size_t idx = 1;
            std::string desc, val;
            if (enc == 0 || enc == 3) {
                while (idx < buf.size() && buf[idx] != 0) desc.push_back(static_cast<char>(buf[idx++]));
                if (idx < buf.size()) ++idx;
                while (idx < buf.size() && buf[idx] != 0) val.push_back(static_cast<char>(buf[idx++]));
            }
            std::string dk = to_lower(desc);
            bool ok = false;
            if (dk == "replaygain_track_gain") {
                double db = parse_rg_db(val, ok);
                if (ok) { t.rgTrackDb = db; t.hasRgTrack = true; }
            } else if (dk == "replaygain_album_gain") {
                double db = parse_rg_db(val, ok);
                if (ok) { t.rgAlbumDb = db; t.hasRgAlbum = true; }
            }
        } else {
            _fseeki64(fp, fsz, SEEK_CUR);
        }
    }
    return t;
}

bool extract_id3v2_art(FILE* fp, int64_t offset, int64_t file_size, std::vector<uint8_t>& out, std::string& mime) {
    if (offset + 10 >= file_size) return false;
    _fseeki64(fp, offset, SEEK_SET);
    uint8_t hdr[10]{};
    if (std::fread(hdr, 1, 10, fp) != 10 || std::memcmp(hdr, "ID3", 3) != 0) return false;
    uint8_t ver = hdr[3];
    uint32_t tag_sz = syncsafe_u32(hdr + 6);
    int64_t limit = std::min<int64_t>(offset + 10 + tag_sz, file_size);

    while (_ftelli64(fp) + 10 < limit) {
        uint8_t fh[10]{};
        if (std::fread(fh, 1, 10, fp) != 10 || fh[0] == 0) break;
        uint32_t fsz = (ver >= 4) ? syncsafe_u32(fh + 4) : rd_be32(fh + 4);
        if (fsz == 0 || _ftelli64(fp) + fsz > limit) break;
        if (std::memcmp(fh, "APIC", 4) == 0 && fsz > 16 && fsz < 12 * 1024 * 1024) {
            std::vector<uint8_t> d(fsz);
            if (std::fread(d.data(), 1, fsz, fp) != fsz) return false;
            uint8_t enc = d[0];
            size_t idx = 1;
            std::string m;
            while (idx < d.size() && d[idx] != 0) { m.push_back(static_cast<char>(d[idx])); ++idx; }
            idx += 2; // null + pic type
            if (enc == 1 || enc == 2) {
                while (idx + 1 < d.size() && !(d[idx] == 0 && d[idx + 1] == 0)) idx += 2;
                idx += 2;
            } else {
                while (idx < d.size() && d[idx] != 0) ++idx;
                idx += 1;
            }
            if (idx < d.size()) {
                out.assign(d.begin() + static_cast<ptrdiff_t>(idx), d.end());
                mime = m.empty() ? "image/jpeg" : m;
                return true;
            }
        } else {
            _fseeki64(fp, fsz, SEEK_CUR);
        }
    }
    return false;
}

ParsedTags parse_flac(FILE* fp, int64_t file_size) {
    ParsedTags t;
    uint8_t magic[4]{};
    if (std::fread(magic, 1, 4, fp) != 4 || std::memcmp(magic, "fLaC", 4) != 0) return t;
    while (_ftelli64(fp) + 4 < file_size) {
        uint8_t bh[4]{};
        if (std::fread(bh, 1, 4, fp) != 4) break;
        bool last = (bh[0] & 0x80) != 0;
        uint8_t type = bh[0] & 0x7F;
        uint32_t len = (static_cast<uint32_t>(bh[1]) << 16) | (static_cast<uint32_t>(bh[2]) << 8) | bh[3];
        int64_t next = _ftelli64(fp) + len;

        if (type == 0 && len >= 34) {
            uint8_t info[34]{};
            if (std::fread(info, 1, 34, fp) == 34) {
                int sr = (info[10] << 12) | (info[11] << 4) | (info[12] >> 4);
                int bps = (((info[12] & 0x01) << 4) | (info[13] >> 4)) + 1;
                uint64_t samples = (static_cast<uint64_t>(info[13] & 0x0F) << 32) |
                                   (static_cast<uint64_t>(info[14]) << 24) |
                                   (static_cast<uint64_t>(info[15]) << 16) |
                                   (static_cast<uint64_t>(info[16]) << 8) | info[17];
                t.sampleRate = sr;
                t.bitDepth = bps;
                if (sr > 0 && samples > 0) t.durationMs = static_cast<int64_t>((samples * 1000ULL) / sr);
            }
        } else if (type == 4 && len >= 8 && len < 2 * 1024 * 1024) {
            std::vector<uint8_t> buf(len);
            if (std::fread(buf.data(), 1, len, fp) == len) {
                uint32_t vlen = rd_le32(buf.data());
                size_t pos = 4 + vlen;
                if (pos + 4 <= buf.size()) {
                    uint32_t cnt = rd_le32(buf.data() + pos);
                    pos += 4;
                    for (uint32_t i = 0; i < std::min<uint32_t>(cnt, 200) && pos + 4 <= buf.size(); ++i) {
                        uint32_t clen = rd_le32(buf.data() + pos);
                        pos += 4;
                        if (pos + clen > buf.size()) break;
                        std::string entry(reinterpret_cast<char*>(buf.data() + pos), clen);
                        pos += clen;
                        auto eq = entry.find('=');
                        if (eq != std::string::npos) {
                            std::string k = entry.substr(0, eq);
                            for (char& c : k) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
                            std::string v = trim_meta(entry.substr(eq + 1));
                            if (k == "TITLE" && t.title.empty()) t.title = v;
                            else if ((k == "ARTIST" || k == "ALBUMARTIST") && (t.artist.empty() || k == "ARTIST")) t.artist = v;
                            else if (k == "ALBUM" && t.album.empty()) t.album = v;
                            else if (k == "GENRE" && t.genre.empty()) t.genre = v;
                            else if (k == "COMPOSER" && t.composer.empty()) t.composer = v;
                            else if ((k == "WORK" || k == "CONTENTGROUP" || k == "GROUPING") && t.work.empty()) t.work = v;
                            else if (k == "REPLAYGAIN_TRACK_GAIN") {
                                bool ok = false; double db = parse_rg_db(v, ok);
                                if (ok) { t.rgTrackDb = db; t.hasRgTrack = true; }
                            } else if (k == "REPLAYGAIN_ALBUM_GAIN") {
                                bool ok = false; double db = parse_rg_db(v, ok);
                                if (ok) { t.rgAlbumDb = db; t.hasRgAlbum = true; }
                            }
                        }
                    }
                }
            }
        }
        _fseeki64(fp, next, SEEK_SET);
        if (last) break;
    }
    return t;
}

bool extract_flac_art(FILE* fp, int64_t file_size, std::vector<uint8_t>& out, std::string& mime) {
    uint8_t magic[4]{};
    if (std::fread(magic, 1, 4, fp) != 4 || std::memcmp(magic, "fLaC", 4) != 0) return false;
    while (_ftelli64(fp) + 4 < file_size) {
        uint8_t bh[4]{};
        if (std::fread(bh, 1, 4, fp) != 4) break;
        bool last = (bh[0] & 0x80) != 0;
        uint8_t type = bh[0] & 0x7F;
        uint32_t len = (static_cast<uint32_t>(bh[1]) << 16) | (static_cast<uint32_t>(bh[2]) << 8) | bh[3];
        int64_t next = _ftelli64(fp) + len;
        if (type == 6 && len > 32 && len < 12 * 1024 * 1024) {
            std::vector<uint8_t> b(len);
            if (std::fread(b.data(), 1, len, fp) != len) return false;
            size_t pos = 4; // pic type
            if (pos + 4 > b.size()) return false;
            uint32_t mlen = rd_be32(b.data() + pos); pos += 4;
            if (pos + mlen > b.size()) return false;
            std::string m(reinterpret_cast<char*>(b.data() + pos), mlen); pos += mlen;
            if (pos + 4 > b.size()) return false;
            uint32_t dlen = rd_be32(b.data() + pos); pos += 4 + dlen + 16;
            if (pos + 4 > b.size()) return false;
            uint32_t ilen = rd_be32(b.data() + pos); pos += 4;
            if (ilen > 0 && pos + ilen <= b.size()) {
                out.assign(b.begin() + static_cast<ptrdiff_t>(pos), b.begin() + static_cast<ptrdiff_t>(pos + ilen));
                mime = m.empty() ? "image/jpeg" : m;
                return true;
            }
        }
        _fseeki64(fp, next, SEEK_SET);
        if (last) break;
    }
    return false;
}

ParsedTags parse_dsf(FILE* fp, int64_t file_size) {
    ParsedTags t;
    uint8_t hdr[80]{};
    if (std::fread(hdr, 1, 80, fp) != 80 || std::memcmp(hdr, "DSD ", 4) != 0) return t;
    uint64_t meta_off = rd_le64(hdr + 20);
    if (std::memcmp(hdr + 28, "fmt ", 4) == 0) {
        uint32_t sr = rd_le32(hdr + 28 + 24);
        uint64_t samples = rd_le64(hdr + 28 + 32);
        t.sampleRate = static_cast<int>(sr);
        t.bitDepth = 1;
        if (sr > 0 && samples > 0) t.durationMs = static_cast<int64_t>((samples * 1000ULL) / sr);
    }
    if (meta_off > 0 && static_cast<int64_t>(meta_off) < file_size) {
        auto id3 = parse_id3v2(fp, static_cast<int64_t>(meta_off), file_size);
        t.title = id3.title; t.artist = id3.artist; t.album = id3.album; t.genre = id3.genre;
        t.composer = id3.composer; t.work = id3.work;
    }
    return t;
}

ParsedTags parse_wav(FILE* fp, int64_t file_size) {
    ParsedTags t;
    uint8_t hdr[12]{};
    if (std::fread(hdr, 1, 12, fp) != 12 || std::memcmp(hdr, "RIFF", 4) != 0) return t;
    int ch = 2;
    while (_ftelli64(fp) + 8 <= file_size) {
        uint8_t chdr[8]{};
        if (std::fread(chdr, 1, 8, fp) != 8) break;
        uint32_t sz = rd_le32(chdr + 4);
        int64_t next = _ftelli64(fp) + sz + (sz & 1u);
        if (std::memcmp(chdr, "fmt ", 4) == 0 && sz >= 16) {
            uint8_t fb[16]{};
            if (std::fread(fb, 1, 16, fp) == 16) {
                ch = rd_le16(fb + 2);
                t.sampleRate = static_cast<int>(rd_le32(fb + 4));
                t.bitDepth = rd_le16(fb + 14);
            }
        } else if (std::memcmp(chdr, "data", 4) == 0 && t.sampleRate > 0 && t.bitDepth > 0 && ch > 0) {
            int fbytes = ch * (t.bitDepth / 8);
            if (fbytes > 0) t.durationMs = static_cast<int64_t>((static_cast<uint64_t>(sz) / fbytes) * 1000ULL / t.sampleRate);
            break;
        }
        _fseeki64(fp, next, SEEK_SET);
    }
    return t;
}

std::string detect_mime(const std::vector<uint8_t>& b, const std::string& fallback) {
    if (b.size() >= 4 && b[0] == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
    if (b.size() >= 2 && b[0] == 0xFF && b[1] == 0xD8) return "image/jpeg";
    return fallback.empty() ? "image/jpeg" : fallback;
}

std::string stmt_text(sqlite3_stmt* st, int col) {
    const unsigned char* txt = sqlite3_column_text(st, col);
    const int n = sqlite3_column_bytes(st, col);
    if (!txt || n <= 0) return {};
    return std::string(reinterpret_cast<const char*>(txt), static_cast<size_t>(n));
}

bool exec_sql(sqlite3* db, const char* sql) {
    if (!db) return false;
    char* err = nullptr;
    const int rc = sqlite3_exec(db, sql, nullptr, nullptr, &err);
    if (err) sqlite3_free(err);
    return rc == SQLITE_OK;
}

constexpr const char* kTrackColumnsSql =
    "id, file_path, file_name, folder_name, title, artist, album, genre, composer, work, "
    "extension, duration_ms, file_size_bytes, sample_rate_hz, bit_depth, added_epoch_ms, "
    "is_dsd, is_sacd_iso, is_cue_sheet, sacd_track_index, track_number, "
    "rg_track_db, rg_album_db, has_rg_track, has_rg_album";

constexpr const char* kInsertTrackSql =
    "INSERT INTO tracks ("
    "id, file_path, file_path_lower, file_name, folder_name, title, artist, album, genre, composer, work, "
    "extension, duration_ms, file_size_bytes, sample_rate_hz, bit_depth, added_epoch_ms, "
    "is_dsd, is_sacd_iso, is_cue_sheet, sacd_track_index, track_number, "
    "rg_track_db, rg_album_db, has_rg_track, has_rg_album"
    ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
    "ON CONFLICT(id) DO UPDATE SET "
    "file_path=excluded.file_path, file_path_lower=excluded.file_path_lower, "
    "file_name=excluded.file_name, folder_name=excluded.folder_name, "
    "title=excluded.title, artist=excluded.artist, album=excluded.album, "
    "genre=excluded.genre, composer=excluded.composer, work=excluded.work, "
    "extension=excluded.extension, duration_ms=excluded.duration_ms, "
    "file_size_bytes=excluded.file_size_bytes, sample_rate_hz=excluded.sample_rate_hz, "
    "bit_depth=excluded.bit_depth, added_epoch_ms=excluded.added_epoch_ms, "
    "is_dsd=excluded.is_dsd, is_sacd_iso=excluded.is_sacd_iso, is_cue_sheet=excluded.is_cue_sheet, "
    "sacd_track_index=excluded.sacd_track_index, track_number=excluded.track_number, "
    "rg_track_db=excluded.rg_track_db, rg_album_db=excluded.rg_album_db, "
    "has_rg_track=excluded.has_rg_track, has_rg_album=excluded.has_rg_album";

void bind_text(sqlite3_stmt* st, int idx, const std::string& s) {
    sqlite3_bind_text(st, idx, s.c_str(), static_cast<int>(s.size()), SQLITE_TRANSIENT);
}

void bind_track_insert(sqlite3_stmt* st, const TrackRecord& t) {
    sqlite3_reset(st);
    sqlite3_clear_bindings(st);
    std::string fp_clean = LibraryManager::sanitize_utf8(t.filePath);
    std::string fp_lower = to_lower(fp_clean);
    bind_text(st, 1, t.id);
    bind_text(st, 2, fp_clean);
    bind_text(st, 3, fp_lower);
    bind_text(st, 4, LibraryManager::sanitize_utf8(t.fileName));
    bind_text(st, 5, LibraryManager::sanitize_utf8(t.folderName));
    bind_text(st, 6, LibraryManager::sanitize_utf8(t.title));
    bind_text(st, 7, LibraryManager::sanitize_utf8(t.artist));
    bind_text(st, 8, LibraryManager::sanitize_utf8(t.album));
    bind_text(st, 9, LibraryManager::sanitize_utf8(t.genre));
    bind_text(st, 10, LibraryManager::sanitize_utf8(t.composer));
    bind_text(st, 11, LibraryManager::sanitize_utf8(t.work));
    bind_text(st, 12, t.extension);
    sqlite3_bind_int64(st, 13, t.durationMs);
    sqlite3_bind_int64(st, 14, t.fileSizeBytes);
    sqlite3_bind_int(st, 15, t.sampleRateHz);
    sqlite3_bind_int(st, 16, t.bitDepth);
    sqlite3_bind_int64(st, 17, t.addedEpochMs);
    sqlite3_bind_int(st, 18, t.isDsd ? 1 : 0);
    sqlite3_bind_int(st, 19, t.isSacdIso ? 1 : 0);
    sqlite3_bind_int(st, 20, t.isCueSheet ? 1 : 0);
    sqlite3_bind_int(st, 21, t.sacdTrackIndex);
    sqlite3_bind_int(st, 22, t.trackNumber);
    sqlite3_bind_double(st, 23, t.rgTrackDb);
    sqlite3_bind_double(st, 24, t.rgAlbumDb);
    sqlite3_bind_int(st, 25, t.hasRgTrack ? 1 : 0);
    sqlite3_bind_int(st, 26, t.hasRgAlbum ? 1 : 0);
}

TrackRecord row_to_track(sqlite3_stmt* st) {
    TrackRecord t;
    t.id             = stmt_text(st, 0);
    t.filePath       = stmt_text(st, 1);
    t.fileName       = stmt_text(st, 2);
    t.folderName     = stmt_text(st, 3);
    t.title          = stmt_text(st, 4);
    t.artist         = stmt_text(st, 5);
    t.album          = stmt_text(st, 6);
    t.genre          = stmt_text(st, 7);
    t.composer       = stmt_text(st, 8);
    t.work           = stmt_text(st, 9);
    t.extension      = stmt_text(st, 10);
    t.durationMs     = sqlite3_column_int64(st, 11);
    t.fileSizeBytes  = sqlite3_column_int64(st, 12);
    t.sampleRateHz   = sqlite3_column_int(st, 13);
    t.bitDepth       = sqlite3_column_int(st, 14);
    t.addedEpochMs   = sqlite3_column_int64(st, 15);
    t.isDsd          = sqlite3_column_int(st, 16) != 0;
    t.isSacdIso      = sqlite3_column_int(st, 17) != 0;
    t.isCueSheet     = sqlite3_column_int(st, 18) != 0;
    t.sacdTrackIndex = sqlite3_column_int(st, 19);
    t.trackNumber    = sqlite3_column_int(st, 20);
    t.rgTrackDb      = sqlite3_column_double(st, 21);
    t.rgAlbumDb      = sqlite3_column_double(st, 22);
    t.hasRgTrack     = sqlite3_column_int(st, 23) != 0;
    t.hasRgAlbum     = sqlite3_column_int(st, 24) != 0;
    return t;
}

std::string build_fts_match_query(const std::string& raw) {
    std::string out;
    std::string tok;
    auto flush = [&]() {
        if (tok.empty()) return;
        if (!out.empty()) out.push_back(' ');
        out.push_back('"');
        out.append(tok);
        out.append("\"*");
        tok.clear();
    };
    for (unsigned char c : raw) {
        if (std::isalnum(c) || c >= 0x80 || c == '\'') {
            if (c != '"') tok.push_back(static_cast<char>(c));
        } else {
            flush();
        }
    }
    flush();
    return out;
}

std::string escape_like_pattern(const std::string& raw) {
    std::string out;
    out.reserve(raw.size() + 4);
    out.push_back('%');
    for (char c : raw) {
        if (c == '\\' || c == '%' || c == '_') out.push_back('\\');
        out.push_back(c);
    }
    out.push_back('%');
    return out;
}

const char* sort_clause_for(const std::string& sort_key, const char* prefix = "") {
    std::string s = to_lower(sort_key);
    bool t = (prefix && prefix[0] != '\0');
    if (s == "title")    return t ? "ORDER BY t.title COLLATE NOCASE ASC" : "ORDER BY title COLLATE NOCASE ASC";
    if (s == "artist")   return t ? "ORDER BY t.artist COLLATE NOCASE ASC, t.album COLLATE NOCASE ASC" : "ORDER BY artist COLLATE NOCASE ASC, album COLLATE NOCASE ASC";
    if (s == "duration") return t ? "ORDER BY t.duration_ms DESC" : "ORDER BY duration_ms DESC";
    if (s == "recent")   return t ? "ORDER BY t.added_epoch_ms DESC" : "ORDER BY added_epoch_ms DESC";
    if (s == "quality") {
        return t
            ? "ORDER BY (CASE WHEN t.is_dsd=1 OR t.is_sacd_iso=1 THEN 4 WHEN t.bit_depth>=24 OR t.sample_rate_hz>48000 THEN 3 WHEN t.extension IN ('flac','wav','alac') THEN 2 ELSE 1 END) DESC, t.sample_rate_hz DESC"
            : "ORDER BY (CASE WHEN is_dsd=1 OR is_sacd_iso=1 THEN 4 WHEN bit_depth>=24 OR sample_rate_hz>48000 THEN 3 WHEN extension IN ('flac','wav','alac') THEN 2 ELSE 1 END) DESC, sample_rate_hz DESC";
    }
    return t
        ? "ORDER BY t.artist COLLATE NOCASE ASC, t.album COLLATE NOCASE ASC, CASE WHEN t.track_number > 0 THEN t.track_number ELSE 999999 END ASC, t.title COLLATE NOCASE ASC"
        : "ORDER BY artist COLLATE NOCASE ASC, album COLLATE NOCASE ASC, CASE WHEN track_number > 0 THEN track_number ELSE 999999 END ASC, title COLLATE NOCASE ASC";
}

bool resize_image_to_thumb_jpeg(const std::vector<uint8_t>& src, uint32_t max_dim, std::vector<uint8_t>& out_jpeg) {
    out_jpeg.clear();
    if (src.empty() || max_dim == 0) return false;
#ifdef _WIN32
    struct ScopedCom {
        HRESULT hr;
        ScopedCom() : hr(CoInitializeEx(nullptr, COINIT_MULTITHREADED)) {}
        ~ScopedCom() { if (hr == S_OK || hr == S_FALSE) CoUninitialize(); }
    } com;

    IWICImagingFactory* factory = nullptr;
    IWICStream* in_stream = nullptr;
    IWICBitmapDecoder* decoder = nullptr;
    IWICBitmapFrameDecode* frame = nullptr;
    IWICBitmapScaler* scaler = nullptr;
    IStream* out_stream = nullptr;
    IWICBitmapEncoder* encoder = nullptr;
    IWICBitmapFrameEncode* enc_frame = nullptr;
    IPropertyBag2* props = nullptr;

    auto cleanup = [&]() {
        if (props) props->Release();
        if (enc_frame) enc_frame->Release();
        if (encoder) encoder->Release();
        if (out_stream) out_stream->Release();
        if (scaler) scaler->Release();
        if (frame) frame->Release();
        if (decoder) decoder->Release();
        if (in_stream) in_stream->Release();
        if (factory) factory->Release();
    };

    if (FAILED(CoCreateInstance(CLSID_WICImagingFactory, nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&factory))) || !factory) {
        cleanup(); return false;
    }
    if (FAILED(factory->CreateStream(&in_stream)) || !in_stream) { cleanup(); return false; }
    if (FAILED(in_stream->InitializeFromMemory(const_cast<BYTE*>(src.data()), static_cast<DWORD>(src.size())))) {
        cleanup(); return false;
    }
    if (FAILED(factory->CreateDecoderFromStream(in_stream, nullptr, WICDecodeMetadataCacheOnDemand, &decoder)) || !decoder) {
        cleanup(); return false;
    }
    if (FAILED(decoder->GetFrame(0, &frame)) || !frame) { cleanup(); return false; }
    UINT w = 0, h = 0;
    if (FAILED(frame->GetSize(&w, &h)) || w == 0 || h == 0) { cleanup(); return false; }

    UINT tw = w, th = h;
    if (w > max_dim || h > max_dim) {
        if (w >= h) {
            tw = max_dim;
            th = std::max<UINT>(1, static_cast<UINT>((static_cast<uint64_t>(h) * max_dim) / w));
        } else {
            th = max_dim;
            tw = std::max<UINT>(1, static_cast<UINT>((static_cast<uint64_t>(w) * max_dim) / h));
        }
    }

    if (FAILED(factory->CreateBitmapScaler(&scaler)) || !scaler) { cleanup(); return false; }
    if (FAILED(scaler->Initialize(frame, tw, th, WICBitmapInterpolationModeFant))) { cleanup(); return false; }
    if (FAILED(CreateStreamOnHGlobal(nullptr, TRUE, &out_stream)) || !out_stream) { cleanup(); return false; }
    if (FAILED(factory->CreateEncoder(GUID_ContainerFormatJpeg, nullptr, &encoder)) || !encoder) { cleanup(); return false; }
    if (FAILED(encoder->Initialize(out_stream, WICBitmapEncoderNoCache))) { cleanup(); return false; }
    if (FAILED(encoder->CreateNewFrame(&enc_frame, &props)) || !enc_frame) { cleanup(); return false; }
    if (props) {
        PROPBAG2 opt{};
        opt.pstrName = const_cast<LPOLESTR>(L"ImageQuality");
        VARIANT var;
        VariantInit(&var);
        var.vt = VT_R4;
        var.fltVal = 0.84f;
        props->Write(1, &opt, &var);
        VariantClear(&var);
    }
    if (FAILED(enc_frame->Initialize(props))) { cleanup(); return false; }
    if (FAILED(enc_frame->SetSize(tw, th))) { cleanup(); return false; }
    WICPixelFormatGUID pf = GUID_WICPixelFormat24bppBGR;
    enc_frame->SetPixelFormat(&pf);
    if (FAILED(enc_frame->WriteSource(scaler, nullptr))) { cleanup(); return false; }
    if (FAILED(enc_frame->Commit())) { cleanup(); return false; }
    if (FAILED(encoder->Commit())) { cleanup(); return false; }

    HGLOBAL hglob = nullptr;
    if (FAILED(GetHGlobalFromStream(out_stream, &hglob)) || !hglob) { cleanup(); return false; }
    const SIZE_T sz = GlobalSize(hglob);
    void* locked = GlobalLock(hglob);
    bool ok = false;
    if (locked && sz > 0) {
        const auto* ptr = static_cast<const uint8_t*>(locked);
        out_jpeg.assign(ptr, ptr + sz);
        ok = true;
    }
    if (locked) GlobalUnlock(hglob);
    cleanup();
    return ok;
#else
    GdkPixbufLoader* loader = gdk_pixbuf_loader_new();
    if (!loader) return false;
    GError* err = nullptr;
    if (!gdk_pixbuf_loader_write(loader, src.data(), src.size(), &err)) {
        if (err) g_error_free(err);
        g_object_unref(loader);
        return false;
    }
    if (!gdk_pixbuf_loader_close(loader, &err)) {
        if (err) g_error_free(err);
        g_object_unref(loader);
        return false;
    }
    GdkPixbuf* pb = gdk_pixbuf_loader_get_pixbuf(loader);
    if (!pb) { g_object_unref(loader); return false; }
    int w = gdk_pixbuf_get_width(pb);
    int h = gdk_pixbuf_get_height(pb);
    if (w <= 0 || h <= 0) { g_object_unref(loader); return false; }
    int tw = w, th = h;
    if (w > static_cast<int>(max_dim) || h > static_cast<int>(max_dim)) {
        if (w >= h) { tw = static_cast<int>(max_dim); th = std::max(1, (h * tw) / w); }
        else { th = static_cast<int>(max_dim); tw = std::max(1, (w * th) / h); }
    }
    GdkPixbuf* scaled = gdk_pixbuf_scale_simple(pb, tw, th, GDK_INTERP_BILINEAR);
    g_object_unref(loader);
    if (!scaled) return false;
    gchar* buf = nullptr;
    gsize bsz = 0;
    const gboolean saved = gdk_pixbuf_save_to_buffer(scaled, &buf, &bsz, "jpeg", &err, "quality", "84", nullptr);
    g_object_unref(scaled);
    if (err) g_error_free(err);
    if (!saved || !buf || bsz == 0) { if (buf) g_free(buf); return false; }
    out_jpeg.assign(reinterpret_cast<const uint8_t*>(buf), reinterpret_cast<const uint8_t*>(buf) + bsz);
    g_free(buf);
    return true;
#endif
}

} // namespace

// ── TrackRecord ───────────────────────────────────────────────────────

std::string TrackRecord::qualityTier() const {
    if (isDsd || isSacdIso) return "DSD";
    if ((extension == "flac" || extension == "wav" || extension == "alac") && (bitDepth >= 24 || sampleRateHz > 48000))
        return "HIRES";
    if (extension == "flac" || extension == "wav" || extension == "alac") return "LOSSLESS";
    return "LOSSY";
}

std::string TrackRecord::qualityBadge() const {
    if (isSacdIso) return "SACD ISO";
    if (isDsd) {
        if (sampleRateHz >= 11289600) return "DSD256";
        if (sampleRateHz >= 5644800) return "DSD128";
        return "DSD64";
    }
    if (sampleRateHz > 0 && bitDepth > 0) {
        char buf[32];
        if (sampleRateHz % 1000 == 0) std::snprintf(buf, sizeof(buf), "%db/%dk", bitDepth, sampleRateHz / 1000);
        else std::snprintf(buf, sizeof(buf), "%db/%.1fk", bitDepth, sampleRateHz / 1000.0);
        return std::string(buf);
    }
    std::string up = extension;
    for (char& c : up) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
    return up;
}

json TrackRecord::to_json() const {
    return {
        {"id", id},
        {"filePath", LibraryManager::sanitize_utf8(filePath)},
        {"fileName", LibraryManager::sanitize_utf8(fileName)},
        {"folderName", LibraryManager::sanitize_utf8(folderName)},
        {"title", LibraryManager::sanitize_utf8(title)},
        {"artist", LibraryManager::sanitize_utf8(artist)},
        {"album", LibraryManager::sanitize_utf8(album)},
        {"genre", LibraryManager::sanitize_utf8(genre)},
        {"composer", LibraryManager::sanitize_utf8(composer)},
        {"work", LibraryManager::sanitize_utf8(work)},
        {"extension", extension}, {"durationMs", durationMs}, {"fileSizeBytes", fileSizeBytes},
        {"sampleRateHz", sampleRateHz}, {"bitDepth", bitDepth}, {"addedEpochMs", addedEpochMs},
        {"isDsd", isDsd}, {"isSacdIso", isSacdIso}, {"isCueSheet", isCueSheet},
        {"sacdTrackIndex", sacdTrackIndex}, {"trackNumber", trackNumber},
        {"rgTrackDb", rgTrackDb}, {"rgAlbumDb", rgAlbumDb},
        {"hasRgTrack", hasRgTrack}, {"hasRgAlbum", hasRgAlbum},
        {"qualityTier", qualityTier()}, {"qualityBadge", qualityBadge()}
    };
}

std::string LibraryManager::sanitize_utf8(const std::string& s) {
    std::string out;
    out.reserve(s.size());
    const size_t n = s.size();
    size_t i = 0;
    while (i < n) {
        uint8_t c = static_cast<uint8_t>(s[i]);
        if (c < 0x80) {
            if (c >= 0x20 || c == '\t' || c == '\n' || c == '\r') out.push_back(static_cast<char>(c));
            ++i;
            continue;
        }
        size_t seq_len = 0;
        if ((c & 0xE0) == 0xC0 && c >= 0xC2) seq_len = 2;
        else if ((c & 0xF0) == 0xE0) seq_len = 3;
        else if ((c & 0xF8) == 0xF0 && c <= 0xF4) seq_len = 4;

        bool valid = (seq_len > 0 && i + seq_len <= n);
        if (valid) {
            for (size_t k = 1; k < seq_len; ++k) {
                if ((static_cast<uint8_t>(s[i + k]) & 0xC0) != 0x80) { valid = false; break; }
            }
        }
        if (valid) {
            out.append(s, i, seq_len);
            i += seq_len;
        } else {
            // Tratar byte suelto como Latin-1 -> UTF-8
            out.push_back(static_cast<char>(0xC0 | (c >> 6)));
            out.push_back(static_cast<char>(0x80 | (c & 0x3F)));
            ++i;
        }
    }
    return out;
}

TrackRecord TrackRecord::from_json(const json& j) {
    TrackRecord t;
    t.id            = j.value("id", "");
    t.filePath      = j.value("filePath", "");
    t.fileName      = j.value("fileName", "");
    t.folderName    = j.value("folderName", "");
    t.title         = j.value("title", "");
    t.artist        = j.value("artist", "Unknown Artist");
    t.album         = j.value("album", "");
    t.genre         = j.value("genre", "");
    t.composer      = j.value("composer", "");
    t.work          = j.value("work", "");
    t.extension     = j.value("extension", "");
    t.durationMs    = j.value("durationMs", 0LL);
    t.fileSizeBytes = j.value("fileSizeBytes", 0LL);
    t.sampleRateHz  = j.value("sampleRateHz", 0);
    t.bitDepth      = j.value("bitDepth", 0);
    t.addedEpochMs  = j.value("addedEpochMs", 0LL);
    t.isDsd         = j.value("isDsd", false);
    t.isSacdIso     = j.value("isSacdIso", false);
    t.isCueSheet    = j.value("isCueSheet", false);
    t.sacdTrackIndex = j.value("sacdTrackIndex", -1);
    t.trackNumber    = j.value("trackNumber", 0);
    t.rgTrackDb     = j.value("rgTrackDb", 0.0);
    t.rgAlbumDb     = j.value("rgAlbumDb", 0.0);
    t.hasRgTrack    = j.value("hasRgTrack", false);
    t.hasRgAlbum    = j.value("hasRgAlbum", false);
    return t;
}

json CueSheetInfo::to_json(int active_idx) const {
    json arr = json::array();
    for (const auto& tr : tracks) {
        arr.push_back({
            {"trackNumber", tr.trackNumber},
            {"title", tr.title},
            {"performer", tr.performer.empty() ? albumArtist : tr.performer},
            {"startSeconds", tr.startSeconds},
            {"durationSeconds", tr.durationSeconds}
        });
    }
    return {
        {"cuePath", cuePath},
        {"audioPath", audioPath},
        {"albumTitle", albumTitle},
        {"albumArtist", albumArtist},
        {"activeTrackIndex", active_idx},
        {"tracks", arr}
    };
}

bool LibraryManager::parse_cue_sheet(const std::string& cue_path, CueSheetInfo& out) {
    out = {};
    out.cuePath = cue_path;
    fs::path cp = hifi_fs_path(cue_path);
    std::ifstream f(cp);
    if (!f.is_open()) return false;

    auto extract_quoted = [](const std::string& ln) -> std::string {
        auto q1 = ln.find('"');
        if (q1 != std::string::npos) {
            auto q2 = ln.find('"', q1 + 1);
            if (q2 != std::string::npos) return ln.substr(q1 + 1, q2 - q1 - 1);
        }
        auto sp = ln.find(' ');
        if (sp == std::string::npos) return {};
        return trim_meta(ln.substr(sp + 1));
    };

    std::string audio_ref;
    std::string line;
    bool in_track = false;
    CueTrackEntry cur{};
    while (std::getline(f, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        size_t s = 0;
        while (s < line.size() && (line[s] == ' ' || line[s] == '\t')) ++s;
        std::string trimmed = line.substr(s);
        if (trimmed.empty()) continue;

        std::string up = trimmed;
        for (char& c : up) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));

        if (up.rfind("FILE ", 0) == 0) {
            audio_ref = extract_quoted(trimmed);
        } else if (up.rfind("TRACK ", 0) == 0) {
            if (in_track) out.tracks.push_back(cur);
            cur = {};
            in_track = true;
            std::istringstream iss(trimmed.substr(6));
            iss >> cur.trackNumber;
        } else if (up.rfind("TITLE ", 0) == 0) {
            std::string v = extract_quoted(trimmed);
            if (in_track) cur.title = v; else out.albumTitle = v;
        } else if (up.rfind("PERFORMER ", 0) == 0) {
            std::string v = extract_quoted(trimmed);
            if (in_track) cur.performer = v; else out.albumArtist = v;
        } else if (in_track && up.rfind("INDEX 01 ", 0) == 0) {
            int mm = 0, ss = 0, ff = 0;
            if (std::sscanf(trimmed.c_str() + 9, "%d:%d:%d", &mm, &ss, &ff) == 3) {
                cur.startSeconds = mm * 60.0 + ss + (ff / 75.0);
            }
        }
    }
    if (in_track) out.tracks.push_back(cur);
    if (out.tracks.empty()) return false;

    // Resolver archivo de audio referenciado (con fallback .flac/.wav en la misma carpeta)
    fs::path dir = cp.parent_path();
    std::error_code ec;
    fs::path resolved;
    if (!audio_ref.empty()) {
        fs::path cand = dir / hifi_fs_path(audio_ref);
        if (fs::is_regular_file(cand, ec)) resolved = cand;
        else {
            fs::path stem_cand = dir / hifi_fs_path(audio_ref).stem();
            for (const char* ex : {".flac", ".wav", ".wv", ".ape", ".m4a"}) {
                fs::path alt = stem_cand; alt += ex;
                if (fs::is_regular_file(alt, ec)) { resolved = alt; break; }
            }
        }
    }
    if (resolved.empty()) {
        fs::path same_stem = dir / cp.stem();
        for (const char* ex : {".flac", ".wav"}) {
            fs::path alt = same_stem; alt += ex;
            if (fs::is_regular_file(alt, ec)) { resolved = alt; break; }
        }
    }
    if (resolved.empty()) return false;
    out.audioPath = hifi_path_to_utf8(resolved);

    // Calcular duración de cada pista (la última usa la duración del archivo de audio)
    double total_audio_sec = 0.0;
    {
        FILE* afp = hifi_fopen_utf8(out.audioPath, "rb");
        if (afp) {
            int64_t asz = static_cast<int64_t>(fs::file_size(resolved, ec));
            std::string aext = to_lower(hifi_path_to_utf8(resolved.extension()));
            ParsedTags atags = (aext == ".flac") ? parse_flac(afp, asz) : parse_wav(afp, asz);
            std::fclose(afp);
            total_audio_sec = atags.durationMs / 1000.0;
        }
    }
    for (size_t i = 0; i < out.tracks.size(); ++i) {
        if (i + 1 < out.tracks.size()) {
            out.tracks[i].durationSeconds = std::max(0.0, out.tracks[i + 1].startSeconds - out.tracks[i].startSeconds);
        } else if (total_audio_sec > out.tracks[i].startSeconds) {
            out.tracks[i].durationSeconds = total_audio_sec - out.tracks[i].startSeconds;
        }
        if (out.tracks[i].title.empty()) out.tracks[i].title = "Track " + std::to_string(out.tracks[i].trackNumber);
        if (out.tracks[i].performer.empty()) out.tracks[i].performer = out.albumArtist;
    }
    if (out.albumTitle.empty()) out.albumTitle = hifi_path_to_utf8(cp.stem());
    if (out.albumArtist.empty()) out.albumArtist = "Unknown Artist";
    return true;
}

// ── LibraryManager ────────────────────────────────────────────────────

LibraryManager::LibraryManager(SacdProbeFn sacd_probe) : sacd_probe_(std::move(sacd_probe)) {
    std::string home = get_user_home_utf8();
#ifdef _WIN32
    data_dir_ = home + "\\.hifi_dac_player";
    const std::string sep = "\\";
#else
    data_dir_ = home + "/.hifi_dac_player";
    const std::string sep = "/";
#endif
    thumbs_dir_       = data_dir_ + sep + "art_thumbs";
    db_path_          = data_dir_ + sep + "library.db";
    std::error_code ec;
    fs::create_directories(hifi_fs_path(data_dir_), ec);
    fs::create_directories(hifi_fs_path(thumbs_dir_), ec);
    cache_path_       = data_dir_ + sep + "desktop_library_cache.json";
    collections_path_ = data_dir_ + sep + "desktop_collections.json";
    repos_path_       = data_dir_ + sep + "desktop_repos.json";

    art_thumb_cache_.max_bytes = 24u * 1024u * 1024u; // 24 MB miniaturas 256px
    art_thumb_cache_.max_items = 2048;
    art_full_cache_.max_bytes  = 8u * 1024u * 1024u;  // 8 MB portadas full-res
    art_full_cache_.max_items  = 4;
}

LibraryManager::~LibraryManager() {
    std::lock_guard<std::mutex> lock(db_mutex_);
    close_database_locked();
}

bool LibraryManager::open_database_locked() {
    if (db_) return true;
    const int rc = sqlite3_open_v2(
        db_path_.c_str(), &db_,
        SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE | SQLITE_OPEN_FULLMUTEX,
        nullptr);
    if (rc != SQLITE_OK || !db_) {
        if (db_) { sqlite3_close(db_); db_ = nullptr; }
        return false;
    }

    exec_sql(db_, "PRAGMA journal_mode = WAL;");
    exec_sql(db_, "PRAGMA synchronous = NORMAL;");
    exec_sql(db_, "PRAGMA temp_store = MEMORY;");
    exec_sql(db_, "PRAGMA cache_size = -16000;");
    exec_sql(db_, "PRAGMA busy_timeout = 5000;");
    // Solo mmap en disco local (nunca en rutas UNC/SMB donde .db-shm/mmap fallan)
    if (!(data_dir_.size() >= 2 && data_dir_[0] == '\\' && data_dir_[1] == '\\')) {
        exec_sql(db_, "PRAGMA mmap_size = 67108864;");
    }

    const bool ok = exec_sql(db_,
        "CREATE TABLE IF NOT EXISTS tracks ("
        "  rowid INTEGER PRIMARY KEY AUTOINCREMENT,"
        "  id TEXT NOT NULL UNIQUE,"
        "  file_path TEXT NOT NULL,"
        "  file_path_lower TEXT NOT NULL,"
        "  file_name TEXT NOT NULL DEFAULT '',"
        "  folder_name TEXT NOT NULL DEFAULT '',"
        "  title TEXT NOT NULL DEFAULT '',"
        "  artist TEXT NOT NULL DEFAULT 'Unknown Artist',"
        "  album TEXT NOT NULL DEFAULT '',"
        "  genre TEXT NOT NULL DEFAULT '',"
        "  composer TEXT NOT NULL DEFAULT '',"
        "  work TEXT NOT NULL DEFAULT '',"
        "  extension TEXT NOT NULL DEFAULT '',"
        "  duration_ms INTEGER NOT NULL DEFAULT 0,"
        "  file_size_bytes INTEGER NOT NULL DEFAULT 0,"
        "  sample_rate_hz INTEGER NOT NULL DEFAULT 0,"
        "  bit_depth INTEGER NOT NULL DEFAULT 0,"
        "  added_epoch_ms INTEGER NOT NULL DEFAULT 0,"
        "  is_dsd INTEGER NOT NULL DEFAULT 0,"
        "  is_sacd_iso INTEGER NOT NULL DEFAULT 0,"
        "  is_cue_sheet INTEGER NOT NULL DEFAULT 0,"
        "  sacd_track_index INTEGER NOT NULL DEFAULT -1,"
        "  track_number INTEGER NOT NULL DEFAULT 0,"
        "  rg_track_db REAL NOT NULL DEFAULT 0.0,"
        "  rg_album_db REAL NOT NULL DEFAULT 0.0,"
        "  has_rg_track INTEGER NOT NULL DEFAULT 0,"
        "  has_rg_album INTEGER NOT NULL DEFAULT 0"
        ");"
        "CREATE INDEX IF NOT EXISTS idx_tracks_default ON tracks(artist COLLATE NOCASE, album COLLATE NOCASE, track_number, title COLLATE NOCASE);"
        "CREATE INDEX IF NOT EXISTS idx_tracks_path_lower ON tracks(file_path_lower);"
        "CREATE INDEX IF NOT EXISTS idx_tracks_added ON tracks(added_epoch_ms DESC);"
        "CREATE VIRTUAL TABLE IF NOT EXISTS tracks_fts USING fts5("
        "  title, artist, album, composer, work, genre,"
        "  content='tracks', content_rowid='rowid',"
        "  tokenize='unicode61 remove_diacritics 2'"
        ");"
        "CREATE TRIGGER IF NOT EXISTS tracks_ai AFTER INSERT ON tracks BEGIN "
        "  INSERT INTO tracks_fts(rowid, title, artist, album, composer, work, genre) "
        "  VALUES (new.rowid, new.title, new.artist, new.album, new.composer, new.work, new.genre); "
        "END;"
        "CREATE TRIGGER IF NOT EXISTS tracks_ad AFTER DELETE ON tracks BEGIN "
        "  INSERT INTO tracks_fts(tracks_fts, rowid, title, artist, album, composer, work, genre) "
        "  VALUES ('delete', old.rowid, old.title, old.artist, old.album, old.composer, old.work, old.genre); "
        "END;"
        "CREATE TRIGGER IF NOT EXISTS tracks_au AFTER UPDATE ON tracks BEGIN "
        "  INSERT INTO tracks_fts(tracks_fts, rowid, title, artist, album, composer, work, genre) "
        "  VALUES ('delete', old.rowid, old.title, old.artist, old.album, old.composer, old.work, old.genre); "
        "  INSERT INTO tracks_fts(rowid, title, artist, album, composer, work, genre) "
        "  VALUES (new.rowid, new.title, new.artist, new.album, new.composer, new.work, new.genre); "
        "END;"
    );
    return ok;
}

void LibraryManager::close_database_locked() {
    if (!db_) return;
    sqlite3_wal_checkpoint_v2(db_, nullptr, SQLITE_CHECKPOINT_PASSIVE, nullptr, nullptr);
    sqlite3_close(db_);
    db_ = nullptr;
}

void LibraryManager::migrate_legacy_json_locked() {
    if (!db_) return;
    int existing_count = 0;
    {
        sqlite3_stmt* st = nullptr;
        if (sqlite3_prepare_v2(db_, "SELECT COUNT(*) FROM tracks;", -1, &st, nullptr) == SQLITE_OK) {
            if (sqlite3_step(st) == SQLITE_ROW) existing_count = sqlite3_column_int(st, 0);
            sqlite3_finalize(st);
        }
    }
    if (existing_count > 0) return;

    fs::path legacy_path = hifi_fs_path(cache_path_);
    std::error_code ec;
    if (!fs::is_regular_file(legacy_path, ec)) return;

    std::ifstream f(legacy_path);
    if (!f.is_open()) return;
    try {
        json arr = json::parse(f);
        f.close();
        if (!arr.is_array() || arr.empty()) return;
        exec_sql(db_, "BEGIN IMMEDIATE;");
        sqlite3_stmt* ins = nullptr;
        if (sqlite3_prepare_v2(db_, kInsertTrackSql, -1, &ins, nullptr) == SQLITE_OK) {
            for (const auto& item : arr) {
                auto t = TrackRecord::from_json(item);
                if (t.id.empty() || t.filePath.empty()) continue;
                bind_track_insert(ins, t);
                sqlite3_step(ins);
            }
            sqlite3_finalize(ins);
            exec_sql(db_, "COMMIT;");
            sqlite3_wal_checkpoint_v2(db_, nullptr, SQLITE_CHECKPOINT_PASSIVE, nullptr, nullptr);
            std::error_code ren_ec;
            fs::rename(legacy_path, hifi_fs_path(cache_path_ + ".bak"), ren_ec);
        } else {
            exec_sql(db_, "ROLLBACK;");
        }
    } catch (...) {
        exec_sql(db_, "ROLLBACK;");
    }
}

std::string LibraryManager::default_downloads_dir() const {
#ifdef _WIN32
    std::string dir = get_user_home_utf8() + "\\Music\\HiFiDAC_Downloads";
#else
    std::string dir = get_user_home_utf8() + "/Music/HiFiDAC_Downloads";
#endif
    std::error_code ec;
    fs::create_directories(hifi_fs_path(dir), ec);
    return dir;
}

void LibraryManager::load_cache_and_collections() {
    std::lock_guard<std::mutex> lock(mutex_);

    // 1. Colecciones (folders, favorites, playlists, stats, recent)
    if (std::ifstream f(hifi_fs_path(collections_path_)); f.is_open()) {
        try {
            json o = json::parse(f);
            saved_folders_ = o.value("folders", std::vector<std::string>{});
            for (const auto& id : o.value("favorites", std::vector<std::string>{})) favorites_.insert(id);
            recent_ids_ = o.value("recent", std::vector<std::string>{});
            playlists_.clear();
            if (o.contains("playlists") && o["playlists"].is_array()) {
                for (const auto& p : o["playlists"]) {
                    playlists_.push_back({
                        p.value("id", ""), p.value("name", "Playlist"),
                        p.value("trackIds", std::vector<std::string>{})
                    });
                }
            }
            play_stats_.clear();
            if (o.contains("playStats") && o["playStats"].is_object()) {
                for (auto& [k, v] : o["playStats"].items()) {
                    play_stats_[k] = {v.value("count", 0), v.value("last", 0LL)};
                }
            }
        } catch (...) {}
    }

    if (saved_folders_.empty()) {
#ifdef _WIN32
        std::string def_music = get_user_home_utf8() + "\\Music";
#else
        std::string def_music = get_user_home_utf8() + "/Music";
#endif
        std::error_code ec;
        if (fs::is_directory(hifi_fs_path(def_music), ec)) {
            saved_folders_.push_back(def_music);
            save_collections_locked();
        }
    }

    // 2. Repos guardados
    if (std::ifstream f(hifi_fs_path(repos_path_)); f.is_open()) {
        try {
            json arr = json::parse(f);
            saved_repos_.clear();
            if (arr.is_array()) {
                for (const auto& r : arr) {
                    saved_repos_.push_back({r.value("name", "Repo"), r.value("url", "")});
                }
            }
        } catch (...) {}
    }

    // 3. Base de datos SQLite 3 WAL + FTS5 (con migración automática única desde desktop_library_cache.json)
    {
        std::lock_guard<std::mutex> dblk(db_mutex_);
        if (open_database_locked()) {
            migrate_legacy_json_locked();
        }
    }
}

TrackRecord LibraryManager::parse_single_file(const std::string& utf8_path) {
    fs::path p = hifi_fs_path(utf8_path);
    std::string ext = to_lower(hifi_path_to_utf8(p.extension()));
    if (!ext.empty() && ext[0] == '.') ext.erase(ext.begin());

    std::string file_name = hifi_path_to_utf8(p.filename());
    std::string stem = hifi_path_to_utf8(p.stem());
    std::string folder = hifi_path_to_utf8(p.parent_path().filename());
    if (folder.empty()) folder = "Music";

    TrackRecord t;
    t.id         = fnv1a_id(to_lower(utf8_path));
    t.filePath   = utf8_path;
    t.fileName   = file_name;
    t.folderName = folder;
    t.title      = clean_filename_title(stem);
    t.artist     = "Unknown Artist";
    t.album      = folder;
    t.extension  = ext;
    t.isSacdIso  = (ext == "iso");
    t.isCueSheet = (ext == "cue");
    t.isDsd      = (ext == "dsf" || ext == "dff" || ext == "iso");

    auto dash = stem.find(" - ");
    if (dash != std::string::npos && dash > 1 && dash + 3 < stem.size()) {
        t.artist = trim_meta(stem.substr(0, dash));
        t.title  = trim_meta(stem.substr(dash + 3));
    }

    std::error_code ec;
    t.fileSizeBytes = static_cast<int64_t>(fs::file_size(p, ec));
    auto ftime = fs::last_write_time(p, ec);
    if (!ec) {
        auto sctp = std::chrono::time_point_cast<std::chrono::milliseconds>(
            ftime - fs::file_time_type::clock::now() + std::chrono::system_clock::now());
        t.addedEpochMs = sctp.time_since_epoch().count();
    }

    FILE* fp = hifi_fopen_utf8(utf8_path, "rb");
    if (fp) {
        ParsedTags tags;
        if (ext == "flac") tags = parse_flac(fp, t.fileSizeBytes);
        else if (ext == "dsf") tags = parse_dsf(fp, t.fileSizeBytes);
        else if (ext == "wav") tags = parse_wav(fp, t.fileSizeBytes);
        else if (ext == "mp3") { tags = parse_id3v2(fp, 0, t.fileSizeBytes); tags.sampleRate = 44100; tags.bitDepth = 16; }
        else if (ext == "dff") { tags.sampleRate = 2822400; tags.bitDepth = 1; }
        std::fclose(fp);

        if (!tags.title.empty()) t.title = tags.title;
        if (!tags.artist.empty()) t.artist = tags.artist;
        if (!tags.album.empty()) t.album = tags.album;
        if (!tags.genre.empty()) t.genre = tags.genre;
        if (!tags.composer.empty()) t.composer = tags.composer;
        if (!tags.work.empty()) t.work = tags.work;
        if (tags.sampleRate > 0) t.sampleRateHz = tags.sampleRate;
        if (tags.bitDepth > 0) t.bitDepth = tags.bitDepth;
        if (tags.durationMs > 0) t.durationMs = tags.durationMs;
        if (tags.hasRgTrack) { t.rgTrackDb = tags.rgTrackDb; t.hasRgTrack = true; }
        if (tags.hasRgAlbum) { t.rgAlbumDb = tags.rgAlbumDb; t.hasRgAlbum = true; }
    }

    if (ext == "cue") {
        CueSheetInfo cue;
        if (parse_cue_sheet(utf8_path, cue)) {
            t.title = cue.albumTitle;
            t.album = cue.albumTitle;
            t.artist = cue.albumArtist;
            double total_s = 0.0;
            for (const auto& ct : cue.tracks) total_s += ct.durationSeconds;
            t.durationMs = static_cast<int64_t>(total_s * 1000.0);
            t.sampleRateHz = 44100;
            t.bitDepth = 16;
            FILE* afp = hifi_fopen_utf8(cue.audioPath, "rb");
            if (afp) {
                std::error_code aec;
                fs::path ap = hifi_fs_path(cue.audioPath);
                int64_t asz = static_cast<int64_t>(fs::file_size(ap, aec));
                std::string aext = to_lower(hifi_path_to_utf8(ap.extension()));
                ParsedTags at = (aext == ".flac") ? parse_flac(afp, asz) : parse_wav(afp, asz);
                std::fclose(afp);
                if (at.sampleRate > 0) t.sampleRateHz = at.sampleRate;
                if (at.bitDepth > 0) t.bitDepth = at.bitDepth;
                if (at.durationMs > 0 && t.durationMs == 0) t.durationMs = at.durationMs;
                if (at.hasRgAlbum) { t.rgAlbumDb = at.rgAlbumDb; t.hasRgAlbum = true; }
            }
        }
    }

    if (ext == "iso" && sacd_probe_) {
        t.sampleRateHz = 2822400;
        t.bitDepth = 1;
        std::string raw = sacd_probe_(utf8_path);
        if (!raw.empty()) {
            try {
                json sj = json::parse(raw);
                std::string at = sj.value("albumTitle", "");
                std::string aa = sj.value("albumArtist", "");
                if (!at.empty()) { t.title = at; t.album = at; }
                if (!aa.empty()) t.artist = aa;
                double total_sec = 0.0;
                if (sj.contains("tracks") && sj["tracks"].is_array()) {
                    for (const auto& tr : sj["tracks"]) total_sec += tr.value("durationSeconds", 0.0);
                }
                t.durationMs = static_cast<int64_t>(total_sec * 1000.0);
            } catch (...) {}
        }
    }

    return t;
}

std::vector<TrackRecord> LibraryManager::parse_file_tracks(const std::string& utf8_path) {
    TrackRecord base = parse_single_file(utf8_path);
    if (base.isSacdIso && sacd_probe_) {
        std::string raw = sacd_probe_(utf8_path);
        if (!raw.empty()) {
            try {
                json sj = json::parse(raw);
                if (sj.contains("tracks") && sj["tracks"].is_array() && !sj["tracks"].empty()) {
                    std::string alb_title  = sj.value("albumTitle", base.album);
                    std::string alb_artist = sj.value("albumArtist", base.artist);
                    if (alb_title.empty()) alb_title = base.album;
                    if (alb_artist.empty()) alb_artist = base.artist;

                    std::vector<TrackRecord> out;
                    out.reserve(sj["tracks"].size());
                    int idx = 0;
                    for (const auto& tr : sj["tracks"]) {
                        TrackRecord item = base;
                        int tr_idx = tr.value("index", idx);
                        int tr_num = tr.value("trackNumber", tr.value("number", tr_idx + 1));
                        std::string tt = trim_meta(tr.value("title", ""));
                        std::string tp = trim_meta(tr.value("performer", ""));
                        double dur_s   = tr.value("durationSeconds", 0.0);

                        item.id             = fnv1a_id(to_lower(utf8_path) + "#sacd_" + std::to_string(tr_idx));
                        item.sacdTrackIndex = tr_idx;
                        item.trackNumber    = tr_num;
                        item.album          = alb_title;
                        item.title          = tt.empty() ? ("Track " + std::to_string(tr_num)) : tt;
                        item.artist         = tp.empty() ? alb_artist : tp;
                        item.durationMs     = static_cast<int64_t>(dur_s * 1000.0);
                        item.sampleRateHz   = 2822400;
                        item.bitDepth       = 1;
                        item.isSacdIso      = true;
                        item.isDsd          = true;
                        out.push_back(std::move(item));
                        ++idx;
                    }
                    if (!out.empty()) return out;
                }
            } catch (...) {}
        }
    }
    return {std::move(base)};
}

void LibraryManager::scan_all_folders(const std::function<void(int, int)>& on_progress) {
    std::vector<std::string> folders;
    std::unordered_map<std::string, std::vector<TrackRecord>> existing_by_path;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        folders = saved_folders_;
    }
    {
        std::lock_guard<std::mutex> dblk(db_mutex_);
        if (open_database_locked()) {
            std::string sql = std::string("SELECT ") + kTrackColumnsSql + " FROM tracks;";
            sqlite3_stmt* st = nullptr;
            if (sqlite3_prepare_v2(db_, sql.c_str(), -1, &st, nullptr) == SQLITE_OK) {
                while (sqlite3_step(st) == SQLITE_ROW) {
                    TrackRecord t = row_to_track(st);
                    existing_by_path[to_lower(t.filePath)].push_back(std::move(t));
                }
                sqlite3_finalize(st);
            }
        }
    }

    std::vector<fs::path> files;
    for (const auto& fp : folders) {
        std::error_code ec;
        fs::path root = hifi_fs_path(fp);
        if (!fs::is_directory(root, ec)) continue;
        for (auto it = fs::recursive_directory_iterator(root, fs::directory_options::skip_permission_denied, ec);
             it != fs::recursive_directory_iterator(); it.increment(ec))
        {
            if (ec) { ec.clear(); continue; }
            if (!it->is_regular_file(ec)) continue;
            std::string ext = to_lower(hifi_path_to_utf8(it->path().extension()));
            if (!ext.empty() && ext[0] == '.') ext.erase(ext.begin());
            if (is_supported_ext(ext)) files.push_back(it->path());
        }
    }

    std::vector<TrackRecord> scanned;
    scanned.reserve(files.size());
    int total = static_cast<int>(files.size());
    for (int i = 0; i < total; ++i) {
        std::string utf8 = hifi_path_to_utf8(files[i]);
        std::error_code ec;
        int64_t sz = static_cast<int64_t>(fs::file_size(files[i], ec));
        auto it = existing_by_path.find(to_lower(utf8));
        bool reuse_cache = false;
        if (it != existing_by_path.end() && !it->second.empty() && it->second[0].fileSizeBytes == sz) {
            bool needs_sacd_expand = it->second[0].isSacdIso && it->second[0].sacdTrackIndex < 0;
            reuse_cache = !needs_sacd_expand;
        }
        if (reuse_cache) {
            for (const auto& cached_tr : it->second) scanned.push_back(cached_tr);
        } else {
            auto parsed_list = parse_file_tracks(utf8);
            for (auto& pt : parsed_list) scanned.push_back(std::move(pt));
        }
        if (on_progress && ((i + 1) % 20 == 0 || i + 1 == total)) on_progress(i + 1, total);
    }

    {
        std::lock_guard<std::mutex> dblk(db_mutex_);
        if (open_database_locked()) {
            exec_sql(db_, "BEGIN IMMEDIATE;");
            exec_sql(db_, "DELETE FROM tracks;");
            sqlite3_stmt* ins = nullptr;
            if (sqlite3_prepare_v2(db_, kInsertTrackSql, -1, &ins, nullptr) == SQLITE_OK) {
                for (const auto& t : scanned) {
                    bind_track_insert(ins, t);
                    sqlite3_step(ins);
                }
                sqlite3_finalize(ins);
                exec_sql(db_, "COMMIT;");
                sqlite3_wal_checkpoint_v2(db_, nullptr, SQLITE_CHECKPOINT_PASSIVE, nullptr, nullptr);
            } else {
                exec_sql(db_, "ROLLBACK;");
            }
        }
    }
    {
        std::lock_guard<std::mutex> alk(art_mutex_);
        art_misses_.clear();
    }
}

void LibraryManager::upsert_track(const TrackRecord& t) {
    if (t.id.empty() || t.filePath.empty()) return;
    std::lock_guard<std::mutex> dblk(db_mutex_);
    if (!open_database_locked()) return;
    sqlite3_stmt* ins = nullptr;
    if (sqlite3_prepare_v2(db_, kInsertTrackSql, -1, &ins, nullptr) == SQLITE_OK) {
        bind_track_insert(ins, t);
        sqlite3_step(ins);
        sqlite3_finalize(ins);
    }
}

bool LibraryManager::add_folder(const std::string& utf8_path) {
    std::error_code ec;
    fs::path p = hifi_fs_path(utf8_path);
    if (!fs::is_directory(p, ec)) return false;
    std::string norm = hifi_path_to_utf8(fs::weakly_canonical(p, ec));
    if (norm.empty()) norm = utf8_path;

    std::lock_guard<std::mutex> lock(mutex_);
    for (const auto& f : saved_folders_) {
        if (to_lower(f) == to_lower(norm)) return false;
    }
    saved_folders_.push_back(norm);
    save_collections_locked();
    return true;
}

void LibraryManager::remove_folder(const std::string& utf8_path) {
    std::lock_guard<std::mutex> lock(mutex_);
    std::string target = to_lower(utf8_path);
    saved_folders_.erase(std::remove_if(saved_folders_.begin(), saved_folders_.end(),
                                        [&](const std::string& f) { return to_lower(f) == target; }),
                         saved_folders_.end());
    save_collections_locked();
}

bool LibraryManager::toggle_favorite(const std::string& track_id) {
    std::lock_guard<std::mutex> lock(mutex_);
    bool added = false;
    if (favorites_.count(track_id)) favorites_.erase(track_id);
    else { favorites_.insert(track_id); added = true; }
    save_collections_locked();
    return added;
}

PlaylistRecord LibraryManager::create_playlist(const std::string& name, const std::string& initial_track_id) {
    std::lock_guard<std::mutex> lock(mutex_);
    PlaylistRecord pl;
    pl.id = "pl_" + std::to_string(now_epoch_ms());
    pl.name = name.empty() ? "Playlist" : name;
    if (!initial_track_id.empty()) pl.trackIds.push_back(initial_track_id);
    playlists_.push_back(pl);
    save_collections_locked();
    return pl;
}

void LibraryManager::add_track_to_playlist(const std::string& playlist_id, const std::string& track_id) {
    std::lock_guard<std::mutex> lock(mutex_);
    for (auto& pl : playlists_) {
        if (pl.id == playlist_id) {
            if (std::find(pl.trackIds.begin(), pl.trackIds.end(), track_id) == pl.trackIds.end()) {
                pl.trackIds.push_back(track_id);
                save_collections_locked();
            }
            break;
        }
    }
}

void LibraryManager::delete_playlist(const std::string& playlist_id) {
    std::lock_guard<std::mutex> lock(mutex_);
    playlists_.erase(std::remove_if(playlists_.begin(), playlists_.end(),
                                    [&](const PlaylistRecord& p) { return p.id == playlist_id; }),
                     playlists_.end());
    save_collections_locked();
}

void LibraryManager::record_track_played(const std::string& track_id) {
    std::lock_guard<std::mutex> lock(mutex_);
    auto& st = play_stats_[track_id];
    st.playCount++;
    st.lastPlayedMs = now_epoch_ms();
    recent_ids_.erase(std::remove(recent_ids_.begin(), recent_ids_.end(), track_id), recent_ids_.end());
    recent_ids_.insert(recent_ids_.begin(), track_id);
    if (recent_ids_.size() > 60) recent_ids_.resize(60);
    save_collections_locked();
}

void LibraryManager::add_repo(const std::string& name, const std::string& url) {
    std::lock_guard<std::mutex> lock(mutex_);
    for (const auto& r : saved_repos_) if (to_lower(r.url) == to_lower(url)) return;
    saved_repos_.push_back({name.empty() ? "Custom Repo" : name, url});
    json arr = json::array();
    for (const auto& r : saved_repos_) arr.push_back({{"name", r.name}, {"url", r.url}});
    std::ofstream f(hifi_fs_path(repos_path_));
    if (f.is_open()) f << arr.dump(2, ' ', false, json::error_handler_t::replace);
}

void LibraryManager::remove_repo(const std::string& url) {
    std::lock_guard<std::mutex> lock(mutex_);
    saved_repos_.erase(std::remove_if(saved_repos_.begin(), saved_repos_.end(),
                                      [&](const SavedRepoRecord& r) { return to_lower(r.url) == to_lower(url); }),
                       saved_repos_.end());
    json arr = json::array();
    for (const auto& r : saved_repos_) arr.push_back({{"name", r.name}, {"url", r.url}});
    std::ofstream f(hifi_fs_path(repos_path_));
    if (f.is_open()) f << arr.dump(2, ' ', false, json::error_handler_t::replace);
}

int LibraryManager::get_track_count() const {
    std::lock_guard<std::mutex> dblk(db_mutex_);
    if (!db_) return 0;
    int count = 0;
    sqlite3_stmt* st = nullptr;
    if (sqlite3_prepare_v2(db_, "SELECT COUNT(*) FROM tracks;", -1, &st, nullptr) == SQLITE_OK) {
        if (sqlite3_step(st) == SQLITE_ROW) count = sqlite3_column_int(st, 0);
        sqlite3_finalize(st);
    }
    return count;
}

std::vector<TrackRecord> LibraryManager::get_tracks_snapshot() const {
    std::lock_guard<std::mutex> dblk(db_mutex_);
    std::vector<TrackRecord> out;
    if (!db_) return out;
    std::string sql = std::string("SELECT ") + kTrackColumnsSql + " FROM tracks " + sort_clause_for("default") + ";";
    sqlite3_stmt* st = nullptr;
    if (sqlite3_prepare_v2(db_, sql.c_str(), -1, &st, nullptr) == SQLITE_OK) {
        while (sqlite3_step(st) == SQLITE_ROW) {
            out.push_back(row_to_track(st));
        }
        sqlite3_finalize(st);
    }
    return out;
}

bool LibraryManager::find_track_by_id_db_locked(const std::string& id, TrackRecord& out) const {
    if (!db_ || id.empty()) return false;
    std::string sql = std::string("SELECT ") + kTrackColumnsSql + " FROM tracks WHERE id = ? LIMIT 1;";
    sqlite3_stmt* st = nullptr;
    bool found = false;
    if (sqlite3_prepare_v2(db_, sql.c_str(), -1, &st, nullptr) == SQLITE_OK) {
        bind_text(st, 1, id);
        if (sqlite3_step(st) == SQLITE_ROW) {
            out = row_to_track(st);
            found = true;
        }
        sqlite3_finalize(st);
    }
    return found;
}

bool LibraryManager::find_track_by_meta_db_locked(const std::string& title, const std::string& artist, TrackRecord& out) const {
    if (!db_) return false;
    std::string t = trim_meta(title);
    std::string a = trim_meta(artist);
    if (t.empty()) return false;
    sqlite3_stmt* st = nullptr;
    bool found = false;
    if (!a.empty()) {
        std::string sql = std::string("SELECT ") + kTrackColumnsSql +
            " FROM tracks WHERE title = ? COLLATE NOCASE AND artist = ? COLLATE NOCASE LIMIT 1;";
        if (sqlite3_prepare_v2(db_, sql.c_str(), -1, &st, nullptr) == SQLITE_OK) {
            bind_text(st, 1, t);
            bind_text(st, 2, a);
            if (sqlite3_step(st) == SQLITE_ROW) { out = row_to_track(st); found = true; }
            sqlite3_finalize(st);
        }
        if (found) return true;
    }
    std::string sql = std::string("SELECT ") + kTrackColumnsSql +
        " FROM tracks WHERE title = ? COLLATE NOCASE LIMIT 1;";
    if (sqlite3_prepare_v2(db_, sql.c_str(), -1, &st, nullptr) == SQLITE_OK) {
        bind_text(st, 1, t);
        if (sqlite3_step(st) == SQLITE_ROW) { out = row_to_track(st); found = true; }
        sqlite3_finalize(st);
    }
    return found;
}

bool LibraryManager::find_track_by_id(const std::string& id, TrackRecord& out) const {
    std::lock_guard<std::mutex> dblk(db_mutex_);
    return find_track_by_id_db_locked(id, out);
}

bool LibraryManager::find_track_by_path(const std::string& path, TrackRecord& out) const {
    std::lock_guard<std::mutex> dblk(db_mutex_);
    if (!db_ || path.empty()) return false;
    std::string sql = std::string("SELECT ") + kTrackColumnsSql + " FROM tracks WHERE file_path_lower = ? LIMIT 1;";
    sqlite3_stmt* st = nullptr;
    bool found = false;
    if (sqlite3_prepare_v2(db_, sql.c_str(), -1, &st, nullptr) == SQLITE_OK) {
        bind_text(st, 1, to_lower(path));
        if (sqlite3_step(st) == SQLITE_ROW) { out = row_to_track(st); found = true; }
        sqlite3_finalize(st);
    }
    return found;
}

bool LibraryManager::find_track_by_meta(const std::string& title, const std::string& artist, TrackRecord& out) const {
    std::lock_guard<std::mutex> dblk(db_mutex_);
    return find_track_by_meta_db_locked(title, artist, out);
}

json LibraryManager::get_sync_payload_json() const {
    std::lock_guard<std::mutex> lock(mutex_);
    std::lock_guard<std::mutex> dblk(db_mutex_);
    auto meta_for = [&](const std::string& id) -> json {
        TrackRecord t;
        if (!find_track_by_id_db_locked(id, t)) return nullptr;
        return {{"id", t.id}, {"title", t.title}, {"artist", t.artist}, {"album", t.album}};
    };

    json favs = json::array();
    for (const auto& id : favorites_) {
        json m = meta_for(id);
        if (!m.is_null()) favs.push_back(m);
    }

    json pls = json::array();
    for (const auto& p : playlists_) {
        json tracks_meta = json::array();
        for (const auto& tid : p.trackIds) {
            json m = meta_for(tid);
            if (!m.is_null()) tracks_meta.push_back(m);
        }
        pls.push_back({{"id", p.id}, {"name", p.name}, {"tracks", tracks_meta}});
    }

    json stats = json::array();
    for (const auto& [tid, st] : play_stats_) {
        json m = meta_for(tid);
        if (!m.is_null()) {
            m["playCount"] = st.playCount;
            m["lastPlayedMs"] = st.lastPlayedMs;
            stats.push_back(m);
        }
    }

    return {{"favorites", favs}, {"playlists", pls}, {"playStats", stats}};
}

int LibraryManager::merge_synced_collections(const json& incoming) {
    if (!incoming.is_object()) return 0;
    std::lock_guard<std::mutex> lock(mutex_);
    std::lock_guard<std::mutex> dblk(db_mutex_);
    int merged = 0;

    auto resolve_local_id = [&](const json& item) -> std::string {
        TrackRecord tr;
        std::string id = item.value("id", "");
        if (!id.empty() && find_track_by_id_db_locked(id, tr)) return tr.id;
        if (find_track_by_meta_db_locked(item.value("title", ""), item.value("artist", ""), tr)) return tr.id;
        return {};
    };

    if (incoming.contains("favorites") && incoming["favorites"].is_array()) {
        for (const auto& f : incoming["favorites"]) {
            std::string lid = resolve_local_id(f);
            if (!lid.empty() && favorites_.insert(lid).second) ++merged;
        }
    }

    if (incoming.contains("playlists") && incoming["playlists"].is_array()) {
        for (const auto& p : incoming["playlists"]) {
            std::string pname = trim_meta(p.value("name", ""));
            if (pname.empty()) continue;
            auto it = std::find_if(playlists_.begin(), playlists_.end(), [&](const PlaylistRecord& x) {
                return to_lower(x.name) == to_lower(pname);
            });
            if (it == playlists_.end()) {
                PlaylistRecord nr;
                nr.id = p.value("id", fnv1a_id(pname + std::to_string(now_epoch_ms())));
                nr.name = pname;
                playlists_.push_back(nr);
                it = std::prev(playlists_.end());
                ++merged;
            }
            if (p.contains("tracks") && p["tracks"].is_array()) {
                for (const auto& tr : p["tracks"]) {
                    std::string lid = resolve_local_id(tr);
                    if (!lid.empty() && std::find(it->trackIds.begin(), it->trackIds.end(), lid) == it->trackIds.end()) {
                        it->trackIds.push_back(lid);
                        ++merged;
                    }
                }
            }
        }
    }

    if (incoming.contains("playStats") && incoming["playStats"].is_array()) {
        for (const auto& s : incoming["playStats"]) {
            std::string lid = resolve_local_id(s);
            if (lid.empty()) continue;
            int cnt = s.value("playCount", 0);
            int64_t lp = s.value("lastPlayedMs", 0LL);
            auto& cur = play_stats_[lid];
            if (cnt > cur.playCount) { cur.playCount = cnt; ++merged; }
            if (lp > cur.lastPlayedMs) cur.lastPlayedMs = lp;
        }
    }

    if (merged > 0) save_collections_locked();
    return merged;
}

json LibraryManager::get_collections_json() const {
    std::lock_guard<std::mutex> lock(mutex_);
    json pls = json::array();
    for (const auto& p : playlists_) pls.push_back({{"id", p.id}, {"name", p.name}, {"trackIds", p.trackIds}});
    json stats = json::object();
    for (const auto& [k, v] : play_stats_) stats[k] = {{"count", v.playCount}, {"last", v.lastPlayedMs}};
    json repos = json::array();
    for (const auto& r : saved_repos_) repos.push_back({{"name", r.name}, {"url", r.url}});
    return {
        {"folders", saved_folders_},
        {"favorites", std::vector<std::string>(favorites_.begin(), favorites_.end())},
        {"playlists", pls},
        {"recent", recent_ids_},
        {"playStats", stats},
        {"repos", repos}
    };
}

LibraryPage LibraryManager::query_library_page(const std::string& query, int limit, int offset, const std::string& sort) const {
    LibraryPage page;
    page.items  = json::array();
    page.offset = std::max(0, offset);
    page.limit  = std::max(0, limit);

    std::lock_guard<std::mutex> dblk(db_mutex_);
    if (!db_) return page;

    std::string qtrim = trim_meta(query);
    std::string sql_cols =
        "t.id, t.file_path, t.file_name, t.folder_name, t.title, t.artist, t.album, t.genre, t.composer, t.work, "
        "t.extension, t.duration_ms, t.file_size_bytes, t.sample_rate_hz, t.bit_depth, t.added_epoch_ms, "
        "t.is_dsd, t.is_sacd_iso, t.is_cue_sheet, t.sacd_track_index, t.track_number, "
        "t.rg_track_db, t.rg_album_db, t.has_rg_track, t.has_rg_album";

    auto run_select = [&](const std::string& count_sql, const std::string& select_sql, const std::string& bind_param, bool is_like) -> bool {
        int total = 0;
        sqlite3_stmt* cst = nullptr;
        if (sqlite3_prepare_v2(db_, count_sql.c_str(), -1, &cst, nullptr) != SQLITE_OK) return false;
        if (!bind_param.empty()) {
            const int nbinds = is_like ? 6 : 1;
            for (int i = 1; i <= nbinds; ++i) bind_text(cst, i, bind_param);
        }
        if (sqlite3_step(cst) == SQLITE_ROW) total = sqlite3_column_int(cst, 0);
        sqlite3_finalize(cst);

        if (total == 0 && !bind_param.empty() && !is_like) return false; // Permitir fallback LIKE

        page.total = total;
        sqlite3_stmt* st = nullptr;
        if (sqlite3_prepare_v2(db_, select_sql.c_str(), -1, &st, nullptr) != SQLITE_OK) return false;
        int next_idx = 1;
        if (!bind_param.empty()) {
            const int nbinds = is_like ? 6 : 1;
            for (int i = 0; i < nbinds; ++i) bind_text(st, next_idx++, bind_param);
        }
        if (page.limit > 0) {
            sqlite3_bind_int(st, next_idx++, page.limit);
            sqlite3_bind_int(st, next_idx++, page.offset);
        }
        while (sqlite3_step(st) == SQLITE_ROW) {
            page.items.push_back(row_to_track(st).to_json());
        }
        sqlite3_finalize(st);
        page.hasMore = (page.limit > 0) && (page.offset + static_cast<int>(page.items.size()) < page.total);
        return true;
    };

    const std::string limit_sql = (page.limit > 0) ? " LIMIT ? OFFSET ?;" : ";";
    const std::string order_sql = sort_clause_for(sort, "t");

    if (qtrim.empty()) {
        std::string cnt = "SELECT COUNT(*) FROM tracks t;";
        std::string sel = "SELECT " + sql_cols + " FROM tracks t " + order_sql + limit_sql;
        run_select(cnt, sel, "", false);
        return page;
    }

    // 1. Búsqueda principal ultrarrápida con FTS5 (unicode61 + remove_diacritics 2)
    std::string fts_q = build_fts_match_query(qtrim);
    if (!fts_q.empty()) {
        std::string cnt = "SELECT COUNT(*) FROM tracks_fts JOIN tracks t ON t.rowid = tracks_fts.rowid WHERE tracks_fts MATCH ?;";
        std::string sel = "SELECT " + sql_cols + " FROM tracks_fts JOIN tracks t ON t.rowid = tracks_fts.rowid WHERE tracks_fts MATCH ? " + order_sql + limit_sql;
        if (run_select(cnt, sel, fts_q, false)) return page;
    }

    // 2. Fallback LIKE (subcadenas arbitrarias, signos de puntuación o extensiones)
    std::string like_p = escape_like_pattern(qtrim);
    std::string where_like =
        "WHERE (t.title LIKE ? ESCAPE '\\' OR t.artist LIKE ? ESCAPE '\\' OR t.album LIKE ? ESCAPE '\\' "
        "OR t.composer LIKE ? ESCAPE '\\' OR t.work LIKE ? ESCAPE '\\' OR t.extension LIKE ? ESCAPE '\\')";
    std::string cnt = "SELECT COUNT(*) FROM tracks t " + where_like + ";";
    std::string sel = "SELECT " + sql_cols + " FROM tracks t " + where_like + " " + order_sql + limit_sql;
    run_select(cnt, sel, like_p, true);
    return page;
}

json LibraryManager::get_library_json(const std::string& query, int limit) const {
    return query_library_page(query, limit, 0, "default").items;
}

bool LibraryManager::ByteBoundedArtCache::get(const std::string& key, std::vector<uint8_t>& out_bytes, std::string& out_mime) {
    auto it = map.find(key);
    if (it == map.end()) return false;
    lru.splice(lru.begin(), lru, it->second.second);
    out_bytes = it->second.first.bytes;
    out_mime  = it->second.first.mime;
    return true;
}

void LibraryManager::ByteBoundedArtCache::put(const std::string& key, std::vector<uint8_t> bytes, std::string mime) {
    const size_t sz = bytes.size();
    if (sz == 0 || (max_bytes > 0 && sz > max_bytes)) return;
    auto existing = map.find(key);
    if (existing != map.end()) {
        cur_bytes -= existing->second.first.bytes.size();
        lru.erase(existing->second.second);
        map.erase(existing);
    }
    while (!lru.empty() && ((max_bytes > 0 && cur_bytes + sz > max_bytes) || (max_items > 0 && map.size() >= max_items))) {
        auto victim = map.find(lru.back());
        if (victim != map.end()) {
            cur_bytes -= victim->second.first.bytes.size();
            map.erase(victim);
        }
        lru.pop_back();
    }
    lru.push_front(key);
    cur_bytes += sz;
    map[key] = {{std::move(bytes), std::move(mime)}, lru.begin()};
}

void LibraryManager::ByteBoundedArtCache::clear() {
    map.clear();
    lru.clear();
    cur_bytes = 0;
}

bool LibraryManager::get_artwork_bytes(const std::string& track_id, std::vector<uint8_t>& out_bytes, std::string& out_mime, bool thumbnail) {
    if (track_id.empty()) return false;

    if (!thumbnail) {
        std::lock_guard<std::mutex> lock(art_mutex_);
        if (art_full_cache_.get(track_id, out_bytes, out_mime)) return true;
        if (art_misses_.count(track_id)) return false;
    }

    TrackRecord tr;
    if (!find_track_by_id(track_id, tr)) return false;

    std::string thumb_key = track_id;
    std::string disk_thumb_path;
    if (thumbnail) {
        std::string alb_l = to_lower(trim_meta(tr.album));
        std::string art_l = to_lower(trim_meta(tr.artist));
        if (!alb_l.empty() && alb_l != "unknown album" && alb_l != to_lower(tr.folderName)) {
            thumb_key = fnv1a_id("alb:" + alb_l + "|" + art_l);
        }
        {
            std::lock_guard<std::mutex> lock(art_mutex_);
            if (art_thumb_cache_.get(thumb_key, out_bytes, out_mime)) return true;
            if (art_misses_.count(thumb_key)) return false;
        }
#ifdef _WIN32
        disk_thumb_path = thumbs_dir_ + "\\t_" + thumb_key + ".jpg";
#else
        disk_thumb_path = thumbs_dir_ + "/t_" + thumb_key + ".jpg";
#endif
        std::error_code ec;
        fs::path tp = hifi_fs_path(disk_thumb_path);
        if (fs::is_regular_file(tp, ec)) {
            auto fsz = fs::file_size(tp, ec);
            if (fsz > 64 && fsz < 2 * 1024 * 1024) {
                std::ifstream tf(tp, std::ios::binary);
                std::vector<uint8_t> tbytes((std::istreambuf_iterator<char>(tf)), std::istreambuf_iterator<char>());
                if (!tbytes.empty()) {
                    std::string tmime = detect_mime(tbytes, "image/jpeg");
                    {
                        std::lock_guard<std::mutex> lock(art_mutex_);
                        art_thumb_cache_.put(thumb_key, tbytes, tmime);
                    }
                    out_bytes = std::move(tbytes);
                    out_mime  = std::move(tmime);
                    return true;
                }
            }
        }
    }

    std::vector<uint8_t> bytes;
    std::string mime = "image/jpeg";
    bool found = false;

    fs::path p = hifi_fs_path(tr.filePath);
    FILE* fp = hifi_fopen_utf8(tr.filePath, "rb");
    if (fp) {
        if (tr.extension == "flac") {
            found = extract_flac_art(fp, tr.fileSizeBytes, bytes, mime);
        } else if (tr.extension == "mp3") {
            found = extract_id3v2_art(fp, 0, tr.fileSizeBytes, bytes, mime);
        } else if (tr.extension == "dsf") {
            uint8_t hdr[28]{};
            if (std::fread(hdr, 1, 28, fp) == 28 && std::memcmp(hdr, "DSD ", 4) == 0) {
                uint64_t moff = rd_le64(hdr + 20);
                if (moff > 0 && static_cast<int64_t>(moff) < tr.fileSizeBytes) {
                    found = extract_id3v2_art(fp, static_cast<int64_t>(moff), tr.fileSizeBytes, bytes, mime);
                }
            }
        } else if (tr.extension == "dff" && tr.fileSizeBytes > 128) {
            int64_t tail_sz = std::min<int64_t>(tr.fileSizeBytes, 2 * 1024 * 1024);
            int64_t tail_off = tr.fileSizeBytes - tail_sz;
            _fseeki64(fp, tail_off, SEEK_SET);
            std::vector<uint8_t> tail(static_cast<size_t>(tail_sz));
            if (std::fread(tail.data(), 1, tail.size(), fp) == tail.size()) {
                for (size_t i = 0; i + 10 < tail.size(); ++i) {
                    if (tail[i] == 'I' && tail[i + 1] == 'D' && tail[i + 2] == '3' &&
                        tail[i + 3] >= 2 && tail[i + 3] <= 4 && tail[i + 4] == 0) {
                        if (extract_id3v2_art(fp, tail_off + static_cast<int64_t>(i), tr.fileSizeBytes, bytes, mime)) {
                            found = true;
                            break;
                        }
                    }
                }
            }
        }
        std::fclose(fp);
    }

    auto try_cover_in_dir = [&](const fs::path& dir) -> bool {
        static const char* cover_names[] = {
            "cover.jpg", "cover.jpeg", "cover.png",
            "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "front.jpeg", "front.png", "thumb.jpg"
        };
        std::error_code ec;
        if (!fs::is_directory(dir, ec)) return false;
        for (const char* cn : cover_names) {
            fs::path cand = dir / cn;
            if (fs::is_regular_file(cand, ec)) {
                auto sz = fs::file_size(cand, ec);
                if (sz > 100 && sz < 10 * 1024 * 1024) {
                    std::ifstream cf(cand, std::ios::binary);
                    bytes.assign(std::istreambuf_iterator<char>(cf), std::istreambuf_iterator<char>());
                    if (!bytes.empty()) return true;
                }
            }
        }
        return false;
    };

    if (!found) {
        fs::path parent = p.parent_path();
        found = try_cover_in_dir(parent) ||
                try_cover_in_dir(parent / "Artwork") ||
                try_cover_in_dir(parent / "Scans") ||
                try_cover_in_dir(parent / "Covers");

        if (!found && parent.has_parent_path()) {
            fs::path grand = parent.parent_path();
            std::string album_l = to_lower(tr.album);
            std::string folder_l = to_lower(hifi_path_to_utf8(parent.filename()));
            std::string artist_l = to_lower(tr.artist);
            if (artist_l == "unknown artist") artist_l.clear();

            int best_score = 0;
            fs::path best_dir;
            std::error_code ec;
            for (const auto& entry : fs::directory_iterator(grand, fs::directory_options::skip_permission_denied, ec)) {
                if (!entry.is_directory(ec) || entry.path() == parent) continue;
                std::string sib_l = to_lower(hifi_path_to_utf8(entry.path().filename()));
                int sc = 0;
                if (album_l.size() >= 4 && sib_l.find(album_l) != std::string::npos) sc += 3;
                if (folder_l.size() >= 4 && sib_l.find(folder_l) != std::string::npos) sc += 3;
                if (sc > 0 && artist_l.size() >= 3 && sib_l.find(artist_l) != std::string::npos) sc += 4;
                if (sc > best_score) {
                    if (fs::is_regular_file(entry.path() / "folder.jpg", ec) ||
                        fs::is_regular_file(entry.path() / "cover.jpg", ec) ||
                        fs::is_regular_file(entry.path() / "Cover.jpg", ec) ||
                        fs::is_regular_file(entry.path() / "front.jpg", ec) ||
                        fs::is_regular_file(entry.path() / "thumb.jpg", ec) ||
                        fs::is_directory(entry.path() / "Artwork", ec)) {
                        best_score = sc;
                        best_dir = entry.path();
                    }
                }
            }
            if (!best_dir.empty()) {
                found = try_cover_in_dir(best_dir) ||
                        try_cover_in_dir(best_dir / "Artwork") ||
                        try_cover_in_dir(best_dir / "Scans");
            }
        }
    }

    if (!found || bytes.empty()) {
        std::lock_guard<std::mutex> lock(art_mutex_);
        art_misses_.insert(thumbnail ? thumb_key : track_id);
        return false;
    }

    mime = detect_mime(bytes, mime);

    if (thumbnail) {
        std::vector<uint8_t> jpeg_thumb;
        if (resize_image_to_thumb_jpeg(bytes, 256, jpeg_thumb) && !jpeg_thumb.empty()) {
            bytes = std::move(jpeg_thumb);
            mime  = "image/jpeg";
            std::string tmp_path = disk_thumb_path + ".tmp";
            {
                std::ofstream of(hifi_fs_path(tmp_path), std::ios::binary | std::ios::trunc);
                if (of.is_open()) {
                    of.write(reinterpret_cast<const char*>(bytes.data()), static_cast<std::streamsize>(bytes.size()));
                }
            }
            std::error_code ec;
            fs::rename(hifi_fs_path(tmp_path), hifi_fs_path(disk_thumb_path), ec);
            if (ec) fs::remove(hifi_fs_path(tmp_path), ec);
        }
        {
            std::lock_guard<std::mutex> lock(art_mutex_);
            art_thumb_cache_.put(thumb_key, bytes, mime);
        }
    } else {
        std::lock_guard<std::mutex> lock(art_mutex_);
        art_full_cache_.put(track_id, bytes, mime);
    }

    out_bytes = std::move(bytes);
    out_mime  = std::move(mime);
    return true;
}

void LibraryManager::save_collections_locked() {
    json pls = json::array();
    for (const auto& p : playlists_) pls.push_back({{"id", p.id}, {"name", p.name}, {"trackIds", p.trackIds}});
    json stats = json::object();
    for (const auto& [k, v] : play_stats_) stats[k] = {{"count", v.playCount}, {"last", v.lastPlayedMs}};
    json o = {
        {"folders", saved_folders_},
        {"favorites", std::vector<std::string>(favorites_.begin(), favorites_.end())},
        {"playlists", pls},
        {"recent", recent_ids_},
        {"playStats", stats}
    };
    std::ofstream f(hifi_fs_path(collections_path_));
    if (f.is_open()) f << o.dump(2, ' ', false, json::error_handler_t::replace);
}

} // namespace hifi::native
