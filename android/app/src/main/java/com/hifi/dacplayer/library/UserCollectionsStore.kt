package com.hifi.dacplayer.library

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persiste Favoritos, Playlists creadas por el usuario, Estadísticas de reproducción
 * (para Smart Shuffle / Most Played) y modos Repeat/Shuffle.
 */
class UserCollectionsStore(context: Context) {

    companion object {
        private const val PREFS_NAME = "hifi_user_collections"
        private const val KEY_FAVORITES = "favorite_track_ids"
        private const val KEY_REPEAT = "repeat_mode"
        private const val KEY_SHUFFLE = "shuffle_mode"
        private const val PLAYLISTS_FILE = "user_playlists.json"
        private const val STATS_FILE = "play_stats.json"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val playlistsFile = File(context.applicationContext.filesDir, PLAYLISTS_FILE)
    private val statsFile = File(context.applicationContext.filesDir, STATS_FILE)

    fun loadFavorites(): Set<String> {
        return (prefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()).toSet()
    }

    fun saveFavorites(ids: Set<String>) {
        prefs.edit().putStringSet(KEY_FAVORITES, ids.toSet()).apply()
    }

    fun loadRepeatMode(): RepeatMode {
        val raw = prefs.getString(KEY_REPEAT, RepeatMode.OFF.name) ?: RepeatMode.OFF.name
        return runCatching { RepeatMode.valueOf(raw) }.getOrDefault(RepeatMode.OFF)
    }

    fun saveRepeatMode(mode: RepeatMode) {
        prefs.edit().putString(KEY_REPEAT, mode.name).apply()
    }

    fun loadShuffleMode(): ShuffleMode {
        val raw = prefs.getString(KEY_SHUFFLE, ShuffleMode.OFF.name) ?: ShuffleMode.OFF.name
        return runCatching { ShuffleMode.valueOf(raw) }.getOrDefault(ShuffleMode.OFF)
    }

    fun saveShuffleMode(mode: ShuffleMode) {
        prefs.edit().putString(KEY_SHUFFLE, mode.name).apply()
    }

    fun loadPlaylists(): List<UserPlaylist> {
        if (!playlistsFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(playlistsFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val idsArr = obj.optJSONArray("trackIds") ?: JSONArray()
                val trackIds = (0 until idsArr.length()).mapNotNull { j ->
                    idsArr.optString(j).takeIf { it.isNotBlank() }
                }
                UserPlaylist(id = id, name = name, trackIds = trackIds)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePlaylists(playlists: List<UserPlaylist>) {
        try {
            val arr = JSONArray()
            for (pl in playlists) {
                arr.put(
                    JSONObject().apply {
                        put("id", pl.id)
                        put("name", pl.name)
                        put("trackIds", JSONArray(pl.trackIds))
                    }
                )
            }
            playlistsFile.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }

    fun loadPlayStats(): Map<String, TrackPlayStats> {
        if (!statsFile.exists()) return emptyMap()
        return try {
            val root = JSONObject(statsFile.readText())
            val out = LinkedHashMap<String, TrackPlayStats>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                out[id] = TrackPlayStats(
                    playCount = obj.optInt("playCount", 0),
                    lastPlayedAtMs = obj.optLong("lastPlayedAtMs", 0L)
                )
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    @Synchronized
    fun recordPlay(trackId: String): Map<String, TrackPlayStats> {
        val current = loadPlayStats().toMutableMap()
        val prev = current[trackId]
        current[trackId] = TrackPlayStats(
            playCount = (prev?.playCount ?: 0) + 1,
            lastPlayedAtMs = System.currentTimeMillis()
        )
        try {
            val root = JSONObject()
            for ((k, v) in current) {
                root.put(
                    k,
                    JSONObject().apply {
                        put("playCount", v.playCount)
                        put("lastPlayedAtMs", v.lastPlayedAtMs)
                    }
                )
            }
            statsFile.writeText(root.toString())
        } catch (_: Exception) {
        }
        return current
    }
}
