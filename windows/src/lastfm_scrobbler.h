#pragma once
// ═══════════════════════════════════════════════════════════════════════
// lastfm_scrobbler.h — Scrobbling nativo Last.fm API 2.0 (MD5 + WinHTTP)
// ═══════════════════════════════════════════════════════════════════════

#include <cstdint>
#include <functional>
#include <mutex>
#include <nlohmann/json.hpp>
#include <string>

namespace hifi::native {

using HttpPostFormFn = std::function<bool(const std::string& url, const std::string& form_body, std::string& out_resp)>;

class LastFmScrobbler {
public:
    void configure(bool enabled, const std::string& api_key, const std::string& api_secret,
                   const std::string& username, const std::string& session_key);

    /** Autentica con usuario + contraseña (getMobileSession) y guarda sessionKey. */
    bool authenticate(const std::string& api_key, const std::string& api_secret,
                      const std::string& username, const std::string& password,
                      const HttpPostFormFn& post_fn, std::string& out_error);

    /** Envía track.updateNowPlaying al iniciar una pista. */
    void on_track_started(const std::string& track_id, const std::string& title,
                          const std::string& artist, const std::string& album,
                          int64_t duration_sec, const HttpPostFormFn& post_fn);

    /** Llamado periódicamente durante reproducción; envía track.scrobble al 50% o 240s. */
    void on_playback_progress(const std::string& track_id, double position_sec, double duration_sec,
                              const HttpPostFormFn& post_fn);

    nlohmann::json status_json() const;
    nlohmann::json save_json() const;
    void load_json(const nlohmann::json& j);

    static std::string md5_hex(const std::string& input);

private:
    std::string build_signed_form(std::vector<std::pair<std::string, std::string>> params) const;

    mutable std::mutex mutex_;
    bool        enabled_     = false;
    std::string api_key_;
    std::string api_secret_;
    std::string username_;
    std::string session_key_;
    int         scrobbled_count_ = 0;
    std::string last_status_;

    // Pista actual para tracking del umbral de scrobble
    std::string active_track_id_;
    std::string active_title_;
    std::string active_artist_;
    std::string active_album_;
    int64_t     active_start_ts_ = 0;
    bool        active_scrobbled_ = false;
};

} // namespace hifi::native
