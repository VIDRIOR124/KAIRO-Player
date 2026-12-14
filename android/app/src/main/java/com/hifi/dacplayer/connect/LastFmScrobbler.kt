package com.hifi.dacplayer.connect

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class LastFmStatus(
    val enabled: Boolean = false,
    val authenticated: Boolean = false,
    val username: String = "",
    val apiKey: String = "",
    val scrobbledCount: Int = 0,
    val lastStatus: String = ""
)

/**
 * Cliente nativo Last.fm API 2.0 para Android (MD5 api_sig + Now Playing + Scrobble al 50% / 4 min).
 */
class LastFmScrobbler(context: Context) {

    private val prefs = context.getSharedPreferences("hifi_lastfm_prefs", Context.MODE_PRIVATE)
    private var activeTrackId: String = ""
    private var activeTitle: String = ""
    private var activeArtist: String = ""
    private var activeAlbum: String = ""
    private var activeStartSec: Long = 0L
    private var activeScrobbled: Boolean = false
    private var scrobbledCount: Int = prefs.getInt("scrobble_count", 0)
    private var lastStatus: String = ""

    fun getStatus(): LastFmStatus = LastFmStatus(
        enabled = prefs.getBoolean("enabled", false),
        authenticated = prefs.getString("session_key", "").orEmpty().isNotBlank(),
        username = prefs.getString("username", "").orEmpty(),
        apiKey = prefs.getString("api_key", "").orEmpty(),
        scrobbledCount = scrobbledCount,
        lastStatus = lastStatus
    )

    fun setEnabled(enabled: Boolean): LastFmStatus {
        prefs.edit().putBoolean("enabled", enabled).apply()
        return getStatus()
    }

    suspend fun authenticate(
        apiKey: String,
        apiSecret: String,
        username: String,
        password: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || apiSecret.isBlank() || username.isBlank() || password.isBlank()) {
            return@withContext false to "Completa API Key, Secret, usuario y contraseña."
        }
        val body = buildSignedForm(
            mapOf(
                "api_key" to apiKey,
                "method" to "auth.getMobileSession",
                "password" to password,
                "username" to username
            ),
            apiSecret
        )
        val resp = postForm(body) ?: return@withContext false to "No se pudo conectar con Last.fm."
        val json = runCatching { JSONObject(resp) }.getOrNull() ?: return@withContext false to "Respuesta inválida."
        val sk = json.optJSONObject("session")?.optString("key").orEmpty()
        if (sk.isNotBlank()) {
            prefs.edit()
                .putBoolean("enabled", true)
                .putString("api_key", apiKey)
                .putString("api_secret", apiSecret)
                .putString("username", username)
                .putString("session_key", sk)
                .apply()
            lastStatus = "Conectado como $username"
            true to "Conectado a Last.fm como $username"
        } else {
            false to json.optString("message", "Credenciales inválidas")
        }
    }

    suspend fun onTrackStarted(trackId: String, title: String, artist: String, album: String, durationSec: Long) =
        withContext(Dispatchers.IO) {
            activeTrackId = trackId
            activeTitle = title
            activeArtist = artist
            activeAlbum = album
            activeStartSec = System.currentTimeMillis() / 1000L
            activeScrobbled = false

            if (!prefs.getBoolean("enabled", false)) return@withContext
            val key = prefs.getString("api_key", "").orEmpty()
            val secret = prefs.getString("api_secret", "").orEmpty()
            val sk = prefs.getString("session_key", "").orEmpty()
            if (key.isBlank() || secret.isBlank() || sk.isBlank() || title.isBlank() || artist.isBlank()) return@withContext

            val params = mutableMapOf(
                "api_key" to key,
                "artist" to artist,
                "method" to "track.updateNowPlaying",
                "sk" to sk,
                "track" to title
            )
            if (album.isNotBlank()) params["album"] = album
            if (durationSec > 0) params["duration"] = durationSec.toString()
            if (postForm(buildSignedForm(params, secret)) != null) {
                lastStatus = "Now Playing: $title"
            }
        }

    suspend fun onPlaybackProgress(trackId: String, posSec: Double, durSec: Double) = withContext(Dispatchers.IO) {
        if (!prefs.getBoolean("enabled", false) || activeScrobbled || trackId != activeTrackId) return@withContext
        if (durSec < 30.0) return@withContext
        val threshold = minOf(durSec * 0.5, 240.0)
        if (posSec < threshold) return@withContext

        val key = prefs.getString("api_key", "").orEmpty()
        val secret = prefs.getString("api_secret", "").orEmpty()
        val sk = prefs.getString("session_key", "").orEmpty()
        if (key.isBlank() || secret.isBlank() || sk.isBlank()) return@withContext

        activeScrobbled = true
        val params = mutableMapOf(
            "api_key" to key,
            "artist" to activeArtist,
            "method" to "track.scrobble",
            "sk" to sk,
            "timestamp" to activeStartSec.toString(),
            "track" to activeTitle
        )
        if (activeAlbum.isNotBlank()) params["album"] = activeAlbum
        if (postForm(buildSignedForm(params, secret)) != null) {
            scrobbledCount++
            prefs.edit().putInt("scrobble_count", scrobbledCount).apply()
            lastStatus = "Scrobble enviado: $activeTitle"
        }
    }

    private fun buildSignedForm(params: Map<String, String>, secret: String): String {
        val sorted = params.toSortedMap()
        val sigSrc = buildString {
            sorted.forEach { (k, v) -> append(k).append(v) }
            append(secret)
        }
        val sig = md5Hex(sigSrc)
        return sorted.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        } + "&api_sig=$sig&format=json"
    }

    private fun md5Hex(s: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun postForm(body: String): String? = runCatching {
        val conn = (URL("https://ws.audioscrobbler.com/2.0/").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 5000
            readTimeout = 6000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode == 200) conn.inputStream.bufferedReader(Charsets.UTF_8).readText() else null
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
