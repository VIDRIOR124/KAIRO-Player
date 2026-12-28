#pragma once
// ═══════════════════════════════════════════════════════════════════════
// app_backend.h — Servidor nativo WinSock2 + Motor Bit-Perfect/DSD +
//                 HiFi Connect LAN (Android <-> PC) + LRCLIB + Repos
// ═══════════════════════════════════════════════════════════════════════

#include "desktop_audio_engine.h"
#include "library_manager.h"
#include "autoeq_db.h"
#include "discord_rpc.h"
#include "lastfm_scrobbler.h"

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <deque>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>
#include <nlohmann/json.hpp>

namespace kairo::qt { class KairoQtBridge; }
namespace kairo::slint_ui { class KairoSlintBridge; }

namespace hifi::native {

struct WindowHooks {
    std::function<void()> on_minimize;
    std::function<void()> on_toggle_maximize;
    std::function<void()> on_toggle_fullscreen;
    std::function<void()> on_close;
    std::function<void()> on_start_drag;
    std::function<void(bool)> on_set_compact;
    std::function<void(const std::unordered_map<std::string, std::string>&)> on_set_hotkeys;
    std::function<void(bool, bool, const std::string&, const std::string&, const std::string&, const std::string&)> on_smtc_update;
    std::function<std::string()> on_pick_folder;
    std::function<std::string()> on_pick_file;
    std::function<bool(const std::string&, const std::string&)> on_launch_installer;
};

struct AppUpdateState {
    bool        checking        = false;
    bool        downloading     = false;
    bool        hasUpdate       = false;
    std::string currentVersion;
    std::string latestVersion;
    std::string assetName;
    std::string assetUrl;
    std::string expectedSha256;
    int64_t     assetSizeBytes  = 0;
    int64_t     downloadedBytes = 0;
    std::string downloadedPath;
    std::string releasePageUrl;
    std::string statusMessage   = "Sin comprobar";
    std::string error;
};

struct TrustedDeviceEntry {
    std::string deviceId;
    std::string deviceName;
    std::string token;
};

struct SavedPeerEntry {
    std::string deviceId;
    std::string deviceName;
    std::string platform;
    std::string ip;
    int         port = 47821;
    std::string dacName;
};

struct ConnectPeerInfo {
    std::string deviceId;
    std::string deviceName;
    std::string platform;
    std::string ip;
    int         port       = 47821;
    std::string dacName;
    bool        isPlaying  = false;
    std::string trackTitle;
    std::string trackArtist;
    int64_t     lastSeenMs = 0;
};

struct LyricLineItem {
    int64_t     t = 0;
    std::string text;
};

struct RadioStationEntry {
    std::string uuid;
    std::string name;
    std::string url;
    std::string favicon;
    std::string country;
    std::string tags;
    std::string codec;
    int         bitrate  = 0;
    bool        isCustom = false;
};

struct GearProfile {
    std::string deviceId;
    std::string deviceName;
    int         outputMode    = 1;
    bool        eqEnabled     = false;
    double      eqPreampDb    = 0.0;
    std::string eqPresetName  = "Flat (Bit-Perfect)";
    std::vector<double> eqGains;
    std::string crossfeedMode = "OFF";
    std::string resampleMode  = "NATIVE";
    std::string iemName;
    int         safeVolume    = -1;
};

class AppBackend {
    friend class ::kairo::qt::KairoQtBridge;
    friend class ::kairo::slint_ui::KairoSlintBridge;
public:
    static constexpr int kDiscoveryPort = 47820;
    static constexpr int kHttpPort      = 47821;
    static constexpr size_t kHttpWorkerCount = 12;
    static constexpr int kMaxSseClients = 4;
    static constexpr const char* kAppVersion = "0.7.0-alpha";
    static constexpr const char* kGithubRepo = "VIDRIOR124/KAIRO-Player";

    AppBackend(std::string ui_dir, WindowHooks hooks);
    ~AppBackend();

    bool start(bool allow_no_network_fallback = false);
    void stop();

    void handle_media_key(const std::string& action); // "toggle", "next", "prev", "stop", "vol_up", "vol_down"
    bool open_external_file(const std::string& utf8_path);
    std::string get_tray_tooltip() const;

private:
    // Hilos del servidor y descubrimiento
    void http_server_loop();
    void http_worker_loop();
    void handle_client_socket(uintptr_t sock_raw);
    void handle_sse_stream(uintptr_t sock_raw, const std::string& cors_origin);
    bool is_allowed_host(const std::string& host_header) const;
    void udp_listener_loop();
    void udp_broadcaster_loop();
    void monitor_loop();

    // Reproducción local / remota
    bool play_track_by_id(const std::string& track_id, const std::vector<std::string>& queue_ids = {});
    bool play_local_track(const TrackRecord& track, int sacd_idx = 0, bool seamless = false, int cue_idx = 0);
    bool select_cue_track(int cue_idx);
    void apply_replay_gain_for_track(const TrackRecord& track);
    void update_discord_presence_now();
    void load_integrations_config();
    void save_integrations_config();
    bool resolve_connect_peer(const std::string& peer_id, ConnectPeerInfo& out_peer) const;
    static std::string detect_audio_ext(const std::vector<uint8_t>& bytes, const std::string& hint);
    static void prune_handoff_cache(const std::string& dir, const std::string& keep_path, uint64_t max_bytes = 512ULL * 1024 * 1024);
    bool handoff_pull_from_peer(std::string& out_msg);
    bool handoff_push_to_peer(std::string& out_msg);
    bool play_from_remote_stream(const ConnectPeerInfo& peer, const std::string& remote_track_id,
                                 const std::string& title, const std::string& artist,
                                 const std::string& album, int64_t seek_ms,
                                 const std::string& ext_hint = "");
    bool download_remote_track(const ConnectPeerInfo& peer, const std::string& remote_track_id,
                               const std::string& title, const std::string& artist,
                               const std::string& ext_hint, const std::string& file_name_hint,
                               std::string& out_path, TrackRecord& out_track);
    bool sync_collections_with_peer(int& out_merged);
    void toggle_play_pause();
    void skip_next();
    void skip_previous();
    void seek_seconds(double sec);
    void set_volume(int pct);
    void toggle_mute();
    void cycle_shuffle();
    void cycle_repeat();
    void rebuild_shuffled_queue_locked(const std::string& current_id, bool smart, bool preserve_history);

    // Letras (local .lrc + caché + LRCLIB)
    void load_lyrics_async(const TrackRecord& track, const std::string& title, const std::string& artist, double dur_sec, const std::string& cache_key);
    nlohmann::json search_lrclib(const std::string& title, const std::string& artist);
    bool parse_lrc(const std::string& raw, std::vector<LyricLineItem>& out);

    // Repositorios Lossless (archive.org + JSON custom + Navidrome/Subsonic + WebDAV)
    nlohmann::json search_archive_lossless(const std::string& query);
    nlohmann::json fetch_custom_repo(const std::string& url);
    nlohmann::json fetch_subsonic_repo(const std::string& base_url, const std::string& user, const std::string& pass, const std::string& query);
    nlohmann::json fetch_webdav_repo(const std::string& folder_url, const std::string& user, const std::string& pass);
    bool download_repo_track(const std::string& url, const std::string& file_name, std::string& out_path, const std::string& auth_header = "");

    // HiFi Connect remoto (WinHTTP)
    bool poll_remote_peer();
    bool send_remote_command(const ConnectPeerInfo& peer, const std::string& action, const nlohmann::json& extra = nlohmann::json::object());
    std::string peer_auth_header(const std::string& device_id) const;
    bool is_valid_incoming_token(const std::string& token) const;

    // Serialización de estado (compatible 100% con Android HIFI_CONNECT_V1)
    nlohmann::json build_connect_state_json();
    nlohmann::json build_ui_status_json();
    nlohmann::json build_bootstrap_json();

    // Utilidades WinHTTP
    static bool winhttp_request(
        const std::string& method,
        const std::string& full_url,
        const std::string& body,
        const std::string& content_type,
        std::vector<uint8_t>& out_resp,
        int& out_status,
        int timeout_ms = 5000,
        const std::string& extra_headers = ""
    );

    static bool download_url_to_file(
        const std::string& full_url,
        const std::string& dest_path,
        std::string& out_sha256,
        std::string& out_error,
        const std::function<void(int64_t, int64_t)>& progress_cb = nullptr
    );

    // Actualizaciones automáticas vía GitHub Releases
    nlohmann::json build_update_status_json() const;
    void start_update_check();
    void start_update_install();

    // Radio por internet (Radio Browser API + favoritos locales, solo reproducción directa)
    nlohmann::json fetch_radio_stations(const std::string& country, const std::string& tag, const std::string& query, int limit);
    std::string resolve_playlist_url(const std::string& raw_url);
    bool play_radio_station(const RadioStationEntry& station, std::string& out_resolved_url, std::string& out_err);
    nlohmann::json build_radio_favorites_json() const;

    std::string ui_dir_;
    WindowHooks hooks_;
    hifi::win::DesktopAudioEngine engine_;
    LibraryManager library_;
    AutoEqDatabase autoeq_db_;
    DiscordRpcClient discord_rpc_;
    LastFmScrobbler lastfm_;

    std::string local_device_id_;
    std::string local_device_name_;
    std::string local_ip_;

    std::atomic<bool> running_{false};
    uintptr_t listen_sock_ = static_cast<uintptr_t>(~0ULL);
    uintptr_t udp_sock_    = static_cast<uintptr_t>(~0ULL);

    std::thread http_thread_;
    std::vector<std::thread> http_workers_;
    std::mutex http_queue_mtx_;
    std::condition_variable http_queue_cv_;
    std::deque<uintptr_t> http_queue_;
    std::atomic<int> active_sse_clients_{0};
    std::atomic<bool> sse_wave_wanted_{false};
    std::mutex pair_rate_mtx_;
    std::unordered_map<std::string, std::pair<int, int64_t>> pair_failures_;
    std::thread udp_rx_thread_;
    std::thread udp_tx_thread_;
    std::thread monitor_thread_;

    // Estado de reproducción y cola
    mutable std::mutex state_mutex_;
    std::vector<TrackRecord> queue_;
    std::vector<TrackRecord> original_queue_;
    std::vector<TrackRecord> up_next_queue_;
    int queue_index_ = -1;
    TrackRecord current_track_{};
    bool has_current_track_ = false;
    std::string shuffle_mode_ = "OFF"; // OFF, NORMAL, SMART
    std::string repeat_mode_  = "OFF"; // OFF, ALL, ONE
    std::string selected_device_id_ = "default";
    int selected_output_mode_ = 0; // WASAPI_EXCLUSIVE
    bool is_scanning_ = false;
    std::string scan_progress_;
    std::string last_handled_ended_id_;
    std::atomic<uint64_t> library_version_{1};
    bool gapless_enabled_ = true;
    bool dsd_pcm_forced_  = false;
    bool smart_rewind_enabled_ = true;
    int64_t paused_at_ms_ = 0;
    int64_t sleep_timer_end_ms_ = 0;
    bool sleep_timer_end_of_track_ = false;
    std::unordered_map<std::string, double> saved_positions_;
    std::string replay_gain_mode_ = "OFF"; // OFF, TRACK, ALBUM
    std::string crossfeed_mode_   = "OFF"; // OFF, SOFT, BAUER, MEIER
    std::string resample_mode_    = "NATIVE"; // NATIVE, X2, X4, 96000, 192000, 384000
    std::string pcm_to_dsd_mode_  = "OFF"; // OFF, DSD64, DSD128, DSD256
    std::unordered_map<std::string, std::string> folder_images_;
    std::unordered_map<std::string, std::string> hotkeys_{
        {"toggle", "MediaPlayPause"},
        {"next", "MediaNext"},
        {"prev", "MediaPrev"},
        {"stop", "MediaStop"},
        {"vol_up", ""},
        {"vol_down", ""},
        {"compact", "Ctrl+Alt+M"}
    };
    std::unordered_map<std::string, GearProfile> gear_profiles_;
    std::string staged_gapless_id_;
    uint64_t last_seen_gapless_transitions_ = 0;

    // Hoja .CUE activa (si el track actual es un .cue)
    bool has_active_cue_ = false;
    CueSheetInfo active_cue_{};
    int active_cue_index_ = 0;

    // EQ 64-bit
    bool eq_enabled_ = false;
    double eq_preamp_db_ = 0.0;
    std::string eq_preset_ = "Flat (Bit-Perfect)";
    std::array<hifi::audio::EqBandConfig, hifi::audio::ParametricEq64::kNumBands> eq_bands_{};

    // Letras activas
    std::vector<LyricLineItem> lyrics_lines_;
    bool lyrics_synced_ = false;
    bool lyrics_loading_ = false;
    std::string lyrics_source_;
    std::string lyrics_cache_key_;
    std::atomic<uint64_t> lyrics_gen_{0};

    // HiFi Connect peers & estado remoto
    mutable std::mutex connect_mutex_;
    std::unordered_map<std::string, ConnectPeerInfo> peers_;
    bool controlling_remote_ = false;
    ConnectPeerInfo active_remote_{};
    nlohmann::json remote_snapshot_;
    std::string last_remote_art_key_;
    std::vector<uint8_t> remote_art_bytes_;
    std::string connect_pin_;
    std::unordered_map<std::string, TrustedDeviceEntry> trusted_incoming_;
    std::unordered_map<std::string, std::string> saved_peer_tokens_;
    std::unordered_map<std::string, SavedPeerEntry> saved_peers_;

    // Radio por internet
    mutable std::mutex radio_mutex_;
    std::vector<RadioStationEntry> radio_favorites_;
    std::unordered_map<std::string, std::pair<int64_t, nlohmann::json>> radio_cache_;
    bool is_live_radio_ = false;
    std::string radio_favicon_url_;

    // Estado de actualización automática (GitHub Releases)
    mutable std::mutex update_mutex_;
    AppUpdateState update_state_{.currentVersion = kAppVersion};

    // Caché de análisis DR / True Peak / envelope waveform
    std::mutex analysis_mutex_;
    std::unordered_map<std::string, hifi::win::TrackAnalysis> analysis_cache_;
};

} // namespace hifi::native
