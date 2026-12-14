#pragma once
// ═══════════════════════════════════════════════════════════════════════
// library_manager.h — Escáner nativo C++20, Parser de Tags/Portadas y Caché
// ═══════════════════════════════════════════════════════════════════════

#include <cstdint>
#include <functional>
#include <list>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>
#include <nlohmann/json.hpp>

namespace hifi::native {

struct CueTrackEntry {
    int         trackNumber     = 1;
    std::string title;
    std::string performer;
    double      startSeconds    = 0.0;
    double      durationSeconds = 0.0;
};

struct CueSheetInfo {
    std::string cuePath;
    std::string audioPath;
    std::string albumTitle;
    std::string albumArtist;
    std::vector<CueTrackEntry> tracks;
    nlohmann::json to_json(int active_idx = 0) const;
};

struct TrackRecord {
    std::string id;
    std::string filePath;
    std::string fileName;
    std::string folderName;
    std::string title;
    std::string artist;
    std::string album;
    std::string genre;
    std::string composer;
    std::string work;
    std::string extension;
    int64_t     durationMs    = 0;
    int64_t     fileSizeBytes = 0;
    int         sampleRateHz  = 0;
    int         bitDepth      = 0;
    int64_t     addedEpochMs  = 0;
    bool        isDsd         = false;
    bool        isSacdIso     = false;
    bool        isCueSheet    = false;
    int         sacdTrackIndex = -1;
    int         trackNumber    = 0;
    double      rgTrackDb     = 0.0;
    double      rgAlbumDb     = 0.0;
    bool        hasRgTrack    = false;
    bool        hasRgAlbum    = false;

    std::string qualityTier() const;
    std::string qualityBadge() const;
    nlohmann::json to_json() const;
    static TrackRecord from_json(const nlohmann::json& j);
};

struct PlaylistRecord {
    std::string id;
    std::string name;
    std::vector<std::string> trackIds;
};

struct PlayStatRecord {
    int     playCount    = 0;
    int64_t lastPlayedMs = 0;
};

struct SavedRepoRecord {
    std::string name;
    std::string url;
};

class LibraryManager {
public:
    using SacdProbeFn = std::function<std::string(const std::string&)>;

    explicit LibraryManager(SacdProbeFn sacd_probe);

    std::string data_dir() const { return data_dir_; }
    std::string default_downloads_dir() const;

    void load_cache_and_collections();
    void scan_all_folders(const std::function<void(int, int)>& on_progress = nullptr);

    TrackRecord parse_single_file(const std::string& utf8_path);
    std::vector<TrackRecord> parse_file_tracks(const std::string& utf8_path);
    void upsert_track(const TrackRecord& t);

    bool add_folder(const std::string& utf8_path);
    void remove_folder(const std::string& utf8_path);

    bool toggle_favorite(const std::string& track_id);
    PlaylistRecord create_playlist(const std::string& name, const std::string& initial_track_id = "");
    void add_track_to_playlist(const std::string& playlist_id, const std::string& track_id);
    void delete_playlist(const std::string& playlist_id);
    void record_track_played(const std::string& track_id);

    void add_repo(const std::string& name, const std::string& url);
    void remove_repo(const std::string& url);

    static std::string sanitize_utf8(const std::string& s);
    static bool parse_cue_sheet(const std::string& cue_path, CueSheetInfo& out);

    std::vector<TrackRecord> get_tracks_snapshot() const;
    bool find_track_by_id(const std::string& id, TrackRecord& out) const;
    bool find_track_by_path(const std::string& path, TrackRecord& out) const;
    bool find_track_by_meta(const std::string& title, const std::string& artist, TrackRecord& out) const;

    nlohmann::json get_collections_json() const;
    nlohmann::json get_sync_payload_json() const;
    int merge_synced_collections(const nlohmann::json& incoming);
    nlohmann::json get_library_json(const std::string& query = "", int limit = 0) const;

    /** Extrae portada embebida (FLAC/MP3/DSF) o cover.jpg de la carpeta con caché LRU. */
    bool get_artwork_bytes(const std::string& track_id, std::vector<uint8_t>& out_bytes, std::string& out_mime);

private:
    void save_cache_locked();
    void save_collections_locked();

    SacdProbeFn sacd_probe_;
    std::string data_dir_;
    std::string cache_path_;
    std::string collections_path_;
    std::string repos_path_;

    mutable std::mutex mutex_;
    std::vector<TrackRecord> tracks_;
    std::unordered_map<std::string, size_t> id_index_;

    std::vector<std::string> saved_folders_;
    std::unordered_set<std::string> favorites_;
    std::vector<PlaylistRecord> playlists_;
    std::unordered_map<std::string, PlayStatRecord> play_stats_;
    std::vector<std::string> recent_ids_;
    std::vector<SavedRepoRecord> saved_repos_;

    // Caché LRU de portadas (máx 140 entradas)
    struct ArtCacheItem {
        std::vector<uint8_t> bytes;
        std::string mime;
    };
    std::mutex art_mutex_;
    std::list<std::string> art_lru_;
    std::unordered_map<std::string, std::pair<ArtCacheItem, std::list<std::string>::iterator>> art_cache_;
    std::unordered_set<std::string> art_misses_;
};

} // namespace hifi::native
