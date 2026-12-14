// ═══════════════════════════════════════════════════════════════════════
// lastfm_scrobbler.cpp — Cliente Last.fm API 2.0 + MD5 RFC 1321 nativo
// ═══════════════════════════════════════════════════════════════════════

#include "lastfm_scrobbler.h"

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <sstream>
#include <vector>

using json = nlohmann::json;

namespace hifi::native {

namespace {

std::string form_encode(const std::string& s) {
    std::ostringstream o;
    for (unsigned char c : s) {
        if (std::isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~') o << static_cast<char>(c);
        else { char b[4]; std::snprintf(b, sizeof(b), "%%%02X", c); o << b; }
    }
    return o.str();
}

int64_t unix_now_sec() {
    return std::chrono::duration_cast<std::chrono::seconds>(
               std::chrono::system_clock::now().time_since_epoch()).count();
}

} // namespace

// Implementación compacta RFC 1321 MD5 para api_sig de Last.fm
std::string LastFmScrobbler::md5_hex(const std::string& input) {
    static constexpr uint32_t kS[64] = {
        7,12,17,22,7,12,17,22,7,12,17,22,7,12,17,22,
        5,9,14,20,5,9,14,20,5,9,14,20,5,9,14,20,
        4,11,16,23,4,11,16,23,4,11,16,23,4,11,16,23,
        6,10,15,21,6,10,15,21,6,10,15,21,6,10,15,21
    };
    static constexpr uint32_t kK[64] = {
        0xd76aa478,0xe8c7b756,0x242070db,0xc1bdceee,0xf57c0faf,0x4787c62a,0xa8304613,0xfd469501,
        0x698098d8,0x8b44f7af,0xffff5bb1,0x895cd7be,0x6b901122,0xfd987193,0xa679438e,0x49b40821,
        0xf61e2562,0xc040b340,0x265e5a51,0xe9b6c7aa,0xd62f105d,0x02441453,0xd8a1e681,0xe7d3fbc8,
        0x21e1cde6,0xc33707d6,0xf4d50d87,0x455a14ed,0xa9e3e905,0xfcefa3f8,0x676f02d9,0x8d2a4c8a,
        0xfffa3942,0x8771f681,0x6d9d6122,0xfde5380c,0xa4beea44,0x4bdecfa9,0xf6bb4b60,0xbebfbc70,
        0x289b7ec6,0xeaa127fa,0xd4ef3085,0x04881d05,0xd9d4d039,0xe6db99e5,0x1fa27cf8,0xc4ac5665,
        0xf4292244,0x432aff97,0xab9423a7,0xfc93a039,0x655b59c3,0x8f0ccc92,0xffeff47d,0x85845dd1,
        0x6fa87e4f,0xfe2ce6e0,0xa3014314,0x4e0811a1,0xf7537e82,0xbd3af235,0x2ad7d2bb,0xeb86d391
    };

    std::vector<uint8_t> msg(input.begin(), input.end());
    uint64_t bit_len = static_cast<uint64_t>(msg.size()) * 8ULL;
    msg.push_back(0x80);
    while ((msg.size() % 64) != 56) msg.push_back(0x00);
    for (int i = 0; i < 8; ++i) msg.push_back(static_cast<uint8_t>((bit_len >> (8 * i)) & 0xFF));

    uint32_t a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
    for (size_t off = 0; off < msg.size(); off += 64) {
        uint32_t M[16];
        for (int i = 0; i < 16; ++i) {
            M[i] = static_cast<uint32_t>(msg[off + i * 4]) |
                   (static_cast<uint32_t>(msg[off + i * 4 + 1]) << 8) |
                   (static_cast<uint32_t>(msg[off + i * 4 + 2]) << 16) |
                   (static_cast<uint32_t>(msg[off + i * 4 + 3]) << 24);
        }
        uint32_t A = a0, B = b0, C = c0, D = d0;
        for (uint32_t i = 0; i < 64; ++i) {
            uint32_t F = 0, g = 0;
            if (i < 16)      { F = (B & C) | ((~B) & D); g = i; }
            else if (i < 32) { F = (D & B) | ((~D) & C); g = (5 * i + 1) % 16; }
            else if (i < 48) { F = B ^ C ^ D;            g = (3 * i + 5) % 16; }
            else             { F = C ^ (B | (~D));       g = (7 * i) % 16; }
            F = F + A + kK[i] + M[g];
            A = D; D = C; C = B;
            B = B + ((F << kS[i]) | (F >> (32 - kS[i])));
        }
        a0 += A; b0 += B; c0 += C; d0 += D;
    }

    uint32_t digest[4] = {a0, b0, c0, d0};
    char hex[33]{};
    for (int i = 0; i < 4; ++i) {
        std::snprintf(hex + i * 8, 9, "%02x%02x%02x%02x",
                      digest[i] & 0xFF, (digest[i] >> 8) & 0xFF,
                      (digest[i] >> 16) & 0xFF, (digest[i] >> 24) & 0xFF);
    }
    return std::string(hex, 32);
}

void LastFmScrobbler::configure(bool enabled, const std::string& api_key, const std::string& api_secret,
                                const std::string& username, const std::string& session_key) {
    std::lock_guard<std::mutex> lk(mutex_);
    enabled_ = enabled;
    if (!api_key.empty()) api_key_ = api_key;
    if (!api_secret.empty()) api_secret_ = api_secret;
    if (!username.empty()) username_ = username;
    if (!session_key.empty()) session_key_ = session_key;
}

std::string LastFmScrobbler::build_signed_form(std::vector<std::pair<std::string, std::string>> params) const {
    std::sort(params.begin(), params.end(), [](const auto& a, const auto& b) { return a.first < b.first; });
    std::string sig_src;
    std::ostringstream form;
    for (size_t i = 0; i < params.size(); ++i) {
        sig_src += params[i].first + params[i].second;
        if (i > 0) form << '&';
        form << form_encode(params[i].first) << '=' << form_encode(params[i].second);
    }
    sig_src += api_secret_;
    form << "&api_sig=" << md5_hex(sig_src) << "&format=json";
    return form.str();
}

bool LastFmScrobbler::authenticate(const std::string& api_key, const std::string& api_secret,
                                   const std::string& username, const std::string& password,
                                   const HttpPostFormFn& post_fn, std::string& out_error) {
    if (api_key.empty() || api_secret.empty() || username.empty() || password.empty()) {
        out_error = "Completa API Key, API Secret, usuario y contraseña de Last.fm.";
        return false;
    }
    {
        std::lock_guard<std::mutex> lk(mutex_);
        api_key_ = api_key;
        api_secret_ = api_secret;
        username_ = username;
    }
    std::string body;
    {
        std::lock_guard<std::mutex> lk(mutex_);
        body = build_signed_form({
            {"api_key", api_key_},
            {"method", "auth.getMobileSession"},
            {"password", password},
            {"username", username_}
        });
    }

    std::string resp;
    if (!post_fn || !post_fn("https://ws.audioscrobbler.com/2.0/", body, resp)) {
        out_error = "No se pudo conectar con Last.fm.";
        return false;
    }
    try {
        json j = json::parse(resp);
        if (j.contains("session") && j["session"].contains("key")) {
            std::lock_guard<std::mutex> lk(mutex_);
            session_key_ = j["session"]["key"].get<std::string>();
            enabled_ = true;
            last_status_ = "Conectado como " + username_;
            return true;
        }
        out_error = j.value("message", "Credenciales inválidas de Last.fm");
    } catch (...) {
        out_error = "Respuesta inválida de Last.fm";
    }
    return false;
}

void LastFmScrobbler::on_track_started(const std::string& track_id, const std::string& title,
                                       const std::string& artist, const std::string& album,
                                       int64_t duration_sec, const HttpPostFormFn& post_fn) {
    std::string form;
    {
        std::lock_guard<std::mutex> lk(mutex_);
        active_track_id_ = track_id;
        active_title_    = title;
        active_artist_   = artist;
        active_album_    = album;
        active_start_ts_ = unix_now_sec();
        active_scrobbled_ = false;
        if (!enabled_ || session_key_.empty() || api_key_.empty() || title.empty() || artist.empty()) return;

        std::vector<std::pair<std::string, std::string>> params = {
            {"api_key", api_key_},
            {"artist", artist},
            {"method", "track.updateNowPlaying"},
            {"sk", session_key_},
            {"track", title}
        };
        if (!album.empty()) params.push_back({"album", album});
        if (duration_sec > 0) params.push_back({"duration", std::to_string(duration_sec)});
        form = build_signed_form(std::move(params));
    }
    if (post_fn && !form.empty()) {
        std::string resp;
        if (post_fn("https://ws.audioscrobbler.com/2.0/", form, resp)) {
            std::lock_guard<std::mutex> lk(mutex_);
            last_status_ = "Now Playing: " + title;
        }
    }
}

void LastFmScrobbler::on_playback_progress(const std::string& track_id, double position_sec, double duration_sec,
                                           const HttpPostFormFn& post_fn) {
    std::string form;
    std::string title_copy;
    {
        std::lock_guard<std::mutex> lk(mutex_);
        if (!enabled_ || session_key_.empty() || active_scrobbled_) return;
        if (track_id != active_track_id_ || active_title_.empty() || active_artist_.empty()) return;
        if (duration_sec < 30.0) return;
        double threshold = std::min(duration_sec * 0.5, 240.0);
        if (position_sec < threshold) return;

        active_scrobbled_ = true;
        title_copy = active_title_;
        std::vector<std::pair<std::string, std::string>> params = {
            {"api_key", api_key_},
            {"artist", active_artist_},
            {"method", "track.scrobble"},
            {"sk", session_key_},
            {"timestamp", std::to_string(active_start_ts_)},
            {"track", active_title_}
        };
        if (!active_album_.empty()) params.push_back({"album", active_album_});
        form = build_signed_form(std::move(params));
    }

    if (post_fn && !form.empty()) {
        std::string resp;
        if (post_fn("https://ws.audioscrobbler.com/2.0/", form, resp)) {
            std::lock_guard<std::mutex> lk(mutex_);
            ++scrobbled_count_;
            last_status_ = "Scrobble enviado: " + title_copy;
        }
    }
}

json LastFmScrobbler::status_json() const {
    std::lock_guard<std::mutex> lk(mutex_);
    return {
        {"enabled", enabled_},
        {"authenticated", !session_key_.empty()},
        {"username", username_},
        {"apiKey", api_key_},
        {"scrobbledCount", scrobbled_count_},
        {"lastStatus", last_status_}
    };
}

json LastFmScrobbler::save_json() const {
    std::lock_guard<std::mutex> lk(mutex_);
    return {
        {"enabled", enabled_},
        {"apiKey", api_key_},
        {"apiSecret", api_secret_},
        {"username", username_},
        {"sessionKey", session_key_}
    };
}

void LastFmScrobbler::load_json(const json& j) {
    if (!j.is_object()) return;
    std::lock_guard<std::mutex> lk(mutex_);
    enabled_     = j.value("enabled", false);
    api_key_     = j.value("apiKey", "");
    api_secret_  = j.value("apiSecret", "");
    username_    = j.value("username", "");
    session_key_ = j.value("sessionKey", "");
}

} // namespace hifi::native
