package com.hifi.dacplayer.radio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class RadioStation(
    val uuid: String,
    val name: String,
    val url: String,
    val favicon: String = "",
    val country: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val isCustom: Boolean = false
)

/**
 * Directorio abierto de radio por internet (Radio Browser API).
 * Solo reproducción directa de streams públicos — sin descarga ni grabación.
 */
class RadioRepository(context: Context) {

    companion object {
        private const val PREFS_NAME = "kairo_radio_prefs"
        private const val KEY_FAVORITES = "radio_favorites"
        private const val USER_AGENT = "KAIROPlayer/0.3.4"
        private val MIRRORS = listOf(
            "https://de1.api.radio-browser.info",
            "https://fi1.api.radio-browser.info",
            "https://nl1.api.radio-browser.info"
        )
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cache = ConcurrentHashMap<String, Pair<Long, List<RadioStation>>>()
    private val faviconCache = object : LruCache<String, Bitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L) / 24L).toInt().coerceIn(4 * 1024, 10 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun getFavorites(): List<RadioStation> {
        val raw = prefs.getString(KEY_FAVORITES, "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RadioStation(
                    uuid = o.optString("uuid"),
                    name = o.optString("name"),
                    url = o.optString("url"),
                    favicon = o.optString("favicon"),
                    country = o.optString("country"),
                    tags = o.optString("tags"),
                    codec = o.optString("codec"),
                    bitrate = o.optInt("bitrate", 0),
                    isCustom = o.optBoolean("isCustom", false)
                )
            }.filter { it.url.startsWith("http://") || it.url.startsWith("https://") }
        }.getOrDefault(emptyList())
    }

    private fun saveFavorites(list: List<RadioStation>) {
        val arr = JSONArray()
        list.forEach { rs ->
            arr.put(
                JSONObject()
                    .put("uuid", rs.uuid)
                    .put("name", rs.name)
                    .put("url", rs.url)
                    .put("favicon", rs.favicon)
                    .put("country", rs.country)
                    .put("tags", rs.tags)
                    .put("codec", rs.codec)
                    .put("bitrate", rs.bitrate)
                    .put("isCustom", rs.isCustom)
            )
        }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).commit()
    }

    fun toggleFavorite(station: RadioStation): Pair<Boolean, List<RadioStation>> {
        val cur = getFavorites().toMutableList()
        val idx = cur.indexOfFirst { (station.uuid.isNotBlank() && it.uuid == station.uuid) || it.url == station.url }
        val added = if (idx >= 0) {
            cur.removeAt(idx)
            false
        } else {
            cur.add(0, station)
            true
        }
        saveFavorites(cur)
        return added to cur
    }

    fun addCustomStation(name: String, url: String): List<RadioStation> {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return getFavorites()
        val station = RadioStation(
            uuid = "custom_${cleanUrl.hashCode().toUInt().toString(16)}",
            name = name.trim().ifBlank { cleanUrl },
            url = cleanUrl,
            country = "Custom",
            tags = "online",
            isCustom = true
        )
        val cur = getFavorites().filterNot { it.url == cleanUrl }.toMutableList()
        cur.add(0, station)
        saveFavorites(cur)
        return cur
    }

    suspend fun searchStations(
        country: String,
        tag: String,
        query: String,
        limit: Int = 80
    ): List<RadioStation> = withContext(Dispatchers.IO) {
        if (tag.equals("favorites", ignoreCase = true)) {
            val favs = getFavorites()
            return@withContext if (query.isBlank()) favs else favs.filter {
                it.name.contains(query, true) || it.tags.contains(query, true)
            }
        }
        val key = "$country|$tag|$query|$limit"
        val now = System.currentTimeMillis()
        cache[key]?.let { (ts, items) ->
            if (now - ts < 60_000L) return@withContext items
        }

        val sb = StringBuilder("/json/stations/search?limit=")
            .append(limit.coerceIn(1, 150))
            .append("&hidebroken=true&order=clickcount&reverse=true")
        if (country.isNotBlank() && country != "ALL" && country != "world") {
            sb.append("&country=").append(URLEncoder.encode(country, "UTF-8").replace("+", "%20"))
        }
        if (query.isNotBlank()) {
            sb.append("&name=").append(URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20"))
        }
        val tagLow = tag.lowercase().trim()
        when {
            tagLow == "flac" || tagLow == "hires" -> sb.append("&codec=FLAC")
            tagLow.isNotBlank() && tagLow != "all" -> sb.append("&tag=").append(URLEncoder.encode(tag, "UTF-8").replace("+", "%20"))
        }

        for (mirror in MIRRORS) {
            val result = runCatching {
                val conn = (URL(mirror + sb.toString()).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 7000
                    readTimeout = 10000
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                try {
                    if (conn.responseCode != 200) return@runCatching null
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                    val arr = JSONArray(body)
                    val seen = HashSet<String>()
                    val list = ArrayList<RadioStation>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val rawUrl = o.optString("url_resolved").ifBlank { o.optString("url") }.trim()
                        if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) continue
                        if (!seen.add(rawUrl)) continue
                        val name = o.optString("name").trim()
                        if (name.isBlank()) continue
                        val fav = o.optString("favicon").trim().takeIf {
                            it.startsWith("http://") || it.startsWith("https://")
                        }.orEmpty()
                        list.add(
                            RadioStation(
                                uuid = o.optString("stationuuid").ifBlank { rawUrl.hashCode().toUInt().toString(16) },
                                name = name,
                                url = rawUrl,
                                favicon = fav,
                                country = o.optString("country").trim(),
                                tags = o.optString("tags").trim(),
                                codec = o.optString("codec").trim(),
                                bitrate = o.optInt("bitrate", 0)
                            )
                        )
                    }
                    list
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (result != null) {
                cache[key] = now to result
                return@withContext result
            }
        }
        emptyList()
    }

    private fun followRedirects(rawUrl: String, maxHops: Int = 5): String {
        var cur = rawUrl
        repeat(maxHops) {
            val next = runCatching {
                val conn = (URL(cur).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Range", "bytes=0-0")
                }
                try {
                    val code = conn.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val loc = conn.getHeaderField("Location")?.trim()
                        if (!loc.isNullOrBlank()) URL(URL(cur), loc).toString() else null
                    } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull() ?: return cur
            if (next == cur) return cur
            cur = next
        }
        return cur
    }

    suspend fun resolveStreamUrl(rawUrl: String): String = withContext(Dispatchers.IO) {
        val lower = rawUrl.substringBefore('?').lowercase()
        val isM3u = lower.endsWith(".m3u") || lower.endsWith(".m3u8")
        val isPls = lower.endsWith(".pls")
        val unwrapped = if (!isM3u && !isPls) {
            rawUrl
        } else {
            runCatching {
                val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                try {
                    if (conn.responseCode != 200) return@runCatching rawUrl
                    val text = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                    if (isM3u && lower.endsWith(".m3u8") && ("#EXT-X-TARGETDURATION" in text || "#EXT-X-STREAM-INF" in text)) {
                        return@runCatching rawUrl
                    }
                    for (rawLine in text.lineSequence()) {
                        val line = rawLine.trim()
                        if (line.isBlank() || line.startsWith("#")) continue
                        if (isPls && line.startsWith("File1=", ignoreCase = true)) {
                            val candidate = line.substring(6).trim()
                            if (candidate.startsWith("http://") || candidate.startsWith("https://")) return@runCatching candidate
                        } else if (isM3u && (line.startsWith("http://") || line.startsWith("https://"))) {
                            return@runCatching line
                        }
                    }
                    rawUrl
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(rawUrl)
        }
        followRedirects(unwrapped)
    }

    fun getCachedFavicon(url: String): Bitmap? = if (url.isBlank()) null else faviconCache.get(url)

    suspend fun loadFavicon(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext null
        faviconCache.get(url)?.let { return@withContext it }
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 4000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                if (conn.responseCode != 200) return@runCatching null
                val bytes = conn.inputStream.readBytes()
                if (bytes.isEmpty() || bytes.size > 1024 * 1024) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / sample > 256) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                    inSampleSize = sample
                })
                if (bmp != null) faviconCache.put(url, bmp)
                bmp
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}
