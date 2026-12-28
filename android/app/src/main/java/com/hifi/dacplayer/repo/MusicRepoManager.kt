package com.hifi.dacplayer.repo

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import com.hifi.dacplayer.util.DiagnosticLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * ════════════════════════════════════════════════════════════════════════════
 * MusicRepoManager — Gestor de Repositorios JSON (registry.json) y Descargas
 * ════════════════════════════════════════════════════════════════════════════
 *
 * Permite agregar repositorios por URL (servidor NAS personal, GitHub raw
 * registry.json o catálogos abiertos Hi-Res), explorar sus pistas y
 * descargarlas directamente en la carpeta de música SAF guardada en la app.
 */
class MusicRepoManager(private val context: Context) {

    companion object {
        private const val TAG = "MusicRepoManager"
        private const val PREFS_NAME = "hifi_music_repos"
        private const val KEY_REPOS_JSON = "saved_repos_json"
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 20_000

        const val SAMPLE_REGISTRY_SCHEMA = """{
  "name": "My Hi-Res Catalog",
  "description": "Personal FLAC & DSD repository",
  "tracks": [
    {
      "id": "track-01",
      "title": "Track Name",
      "artist": "Artist Name",
      "album": "Album Name",
      "format": "FLAC",
      "sampleRate": 96000,
      "bitDepth": 24,
      "fileName": "Track Name.flac",
      "downloadUrl": "https://example.com/music/track.flac",
      "lyricsUrl": "https://example.com/music/track.lrc"
    }
  ]
}"""
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSavedRepos(): List<MusicRepository> {
        val raw = prefs.getString(KEY_REPOS_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = obj.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                MusicRepository(
                    url = url,
                    name = obj.optString("name", url.substringAfterLast('/').ifBlank { "Repository" }),
                    description = obj.optString("description", ""),
                    enabled = obj.optBoolean("enabled", true),
                    trackCount = obj.optInt("trackCount", 0)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveRepos(repos: List<MusicRepository>) {
        val arr = JSONArray()
        for (r in repos) {
            arr.put(
                JSONObject().apply {
                    put("url", r.url)
                    put("name", r.name)
                    put("description", r.description)
                    put("enabled", r.enabled)
                    put("trackCount", r.trackCount)
                }
            )
        }
        prefs.edit().putString(KEY_REPOS_JSON, arr.toString()).apply()
    }

    /**
     * Busca grabaciones Lossless (FLAC 16/24-bit) públicas y legales en Internet Archive
     * (conciertos en vivo, grabaciones abiertas, jazz y música clásica).
     */
    suspend fun searchInternetArchiveLossless(query: String): Result<List<RemoteTrack>> =
        withContext(Dispatchers.IO) {
            try {
                val cleanQ = query.trim().ifBlank { "jazz" }
                val luceneQuery = "($cleanQ) AND mediatype:audio AND (format:\"24bit Flac\" OR format:\"Flac\")"
                val searchUrl = "https://archive.org/advancedsearch.php?q=" +
                    URLEncoder.encode(luceneQuery, "UTF-8") +
                    "&fl[]=identifier&fl[]=title&fl[]=creator&sort[]=downloads+desc&rows=10&output=json"

                val searchJson = JSONObject(httpGetText(searchUrl))
                val docs = searchJson.optJSONObject("response")?.optJSONArray("docs") ?: JSONArray()
                val tracks = mutableListOf<RemoteTrack>()

                for (i in 0 until docs.length()) {
                    if (tracks.size >= 40) break
                    val doc = docs.optJSONObject(i) ?: continue
                    val identifier = doc.optString("identifier").takeIf { it.isNotBlank() } ?: continue
                    val itemAlbum = doc.optString("title").takeIf { it.isNotBlank() } ?: identifier
                    val itemArtist = doc.optString("creator").takeIf { it.isNotBlank() } ?: "Internet Archive"

                    val meta = runCatching {
                        JSONObject(httpGetText("https://archive.org/metadata/$identifier"))
                    }.getOrNull() ?: continue

                    val files = meta.optJSONArray("files") ?: continue
                    var perItemCount = 0
                    for (j in 0 until files.length()) {
                        if (perItemCount >= 8 || tracks.size >= 40) break
                        val f = files.optJSONObject(j) ?: continue
                        if (f.optString("private") == "true") continue
                        val fileName = f.optString("name").takeIf { it.isNotBlank() } ?: continue
                        if (!fileName.lowercase().endsWith(".flac")) continue

                        val fmt = f.optString("format", "")
                        val is24Bit = fmt.contains("24", ignoreCase = true) ||
                            fileName.contains("24bit", ignoreCase = true)
                        val title = f.optString("title").takeIf { it.isNotBlank() }
                            ?: fileName.substringAfterLast('/').substringBeforeLast('.')
                        val artist = f.optString("creator").takeIf { it.isNotBlank() }
                            ?: f.optString("artist").takeIf { it.isNotBlank() }
                            ?: itemArtist
                        val encodedPath = fileName.split('/').joinToString("/") { seg ->
                            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
                        }
                        val dlUrl = "https://archive.org/download/$identifier/$encodedPath"
                        val safeName = sanitizeFileName(fileName.substringAfterLast('/'))

                        tracks.add(
                            RemoteTrack(
                                id = "archive:$identifier/$fileName",
                                repoUrl = "archive://open-lossless",
                                repoName = "Internet Archive Lossless",
                                title = title,
                                artist = artist,
                                album = itemAlbum,
                                format = "FLAC",
                                sampleRate = if (is24Bit) 96000 else 44100,
                                bitDepth = if (is24Bit) 24 else 16,
                                downloadUrl = dlUrl,
                                fileName = safeName,
                                lyricsUrl = null,
                                coverUrl = "https://archive.org/services/img/$identifier"
                            )
                        )
                        perItemCount++
                    }
                }

                DiagnosticLog.i(TAG, "Internet Archive search '$cleanQ' returned ${tracks.size} FLAC track(s)")
                Result.success(tracks)
            } catch (e: Exception) {
                DiagnosticLog.e(TAG, "Internet Archive search failed", e)
                Result.failure(e)
            }
        }

    /**
     * Catálogo abierto y legal de descubrimiento (API pública Audius, sin clave).
     * Incluye portadas 480×480, géneros modernos y streaming directo.
     */
    suspend fun fetchOpenDiscoveryTracks(
        genre: String? = null,
        query: String = "",
        limit: Int = 30
    ): Result<List<RemoteTrack>> = withContext(Dispatchers.IO) {
        try {
            val cleanQ = query.trim()
            val cleanGenre = genre?.trim().orEmpty()
            val url = if (cleanQ.isNotEmpty()) {
                "https://api.audius.co/v1/tracks/search?query=" +
                    URLEncoder.encode(cleanQ, "UTF-8") +
                    "&limit=$limit&app_name=KAIROPlayer"
            } else {
                val gParam = if (cleanGenre.isNotEmpty()) {
                    "&genre=" + URLEncoder.encode(cleanGenre, "UTF-8")
                } else ""
                "https://api.audius.co/v1/tracks/trending?limit=$limit$gParam&app_name=KAIROPlayer"
            }
            val root = JSONObject(httpGetText(url))
            val arr = root.optJSONArray("data") ?: JSONArray()
            val out = mutableListOf<RemoteTrack>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val title = obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                val userObj = obj.optJSONObject("user")
                val artist = userObj?.optString("name")?.takeIf { it.isNotBlank() } ?: "Artista independiente"
                val gLabel = obj.optString("genre").takeIf { it.isNotBlank() } ?: "Descubrimiento"
                val artObj = obj.optJSONObject("artwork")
                val cover = artObj?.optString("480x480")?.takeIf { it.startsWith("http") }
                    ?: artObj?.optString("150x150")?.takeIf { it.startsWith("http") }
                val safeFile = sanitizeFileName("$artist - $title.mp3")
                out.add(
                    RemoteTrack(
                        id = "open:$id",
                        repoUrl = "discovery://open",
                        repoName = "Catálogo Abierto",
                        title = title,
                        artist = artist,
                        album = gLabel,
                        format = "MP3",
                        sampleRate = 44100,
                        bitDepth = 16,
                        downloadUrl = "https://api.audius.co/v1/tracks/$id/stream?app_name=KAIROPlayer",
                        fileName = safeFile,
                        lyricsUrl = null,
                        coverUrl = cover
                    )
                )
            }
            Result.success(out)
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "Open discovery fetch failed", e)
            Result.failure(e)
        }
    }

    /**
     * Descarga y parsea el `registry.json` de una URL de repositorio.
     */
    suspend fun fetchRepository(repo: MusicRepository): Pair<MusicRepository, List<RemoteTrack>> =
        withContext(Dispatchers.IO) {
            try {
                val jsonText = httpGetText(repo.url)
                val root = JSONObject(jsonText)

                val repoName = root.optString("name").takeIf { it.isNotBlank() }
                    ?: root.optString("title").takeIf { it.isNotBlank() }
                    ?: repo.name
                val repoDesc = root.optString("description", repo.description)

                val arr = root.optJSONArray("tracks")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONArray("catalog")
                    ?: JSONArray()

                val tracks = buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val dlUrl = item.optString("downloadUrl").ifBlank {
                            item.optString("url").ifBlank { item.optString("streamUrl") }
                        }
                        if (dlUrl.isBlank()) continue

                        val title = item.optString("title", "Track ${i + 1}")
                        val artist = item.optString("artist", "Unknown Artist")
                        val album = item.optString("album", repoName)
                        val format = item.optString("format").ifBlank {
                            dlUrl.substringBefore('?').substringAfterLast('.', "FLAC").uppercase()
                        }
                        val defaultExt = format.lowercase().takeIf { it.length in 2..4 } ?: "flac"
                        val fileName = item.optString("fileName").ifBlank {
                            sanitizeFileName("$artist - $title.$defaultExt")
                        }

                        add(
                            RemoteTrack(
                                id = "${repo.url}#${item.optString("id", i.toString())}",
                                repoUrl = repo.url,
                                repoName = repoName,
                                title = title,
                                artist = artist,
                                album = album,
                                format = format.uppercase(),
                                sampleRate = item.optInt("sampleRate", 44100),
                                bitDepth = item.optInt("bitDepth", 16),
                                downloadUrl = dlUrl,
                                fileName = sanitizeFileName(fileName),
                                lyricsUrl = item.optString("lyricsUrl").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }

                DiagnosticLog.i(TAG, "Fetched repo '$repoName': ${tracks.size} track(s)")
                val updated = repo.copy(
                    name = repoName,
                    description = repoDesc,
                    trackCount = tracks.size,
                    lastError = null
                )
                updated to tracks
            } catch (e: Exception) {
                DiagnosticLog.e(TAG, "Failed to fetch repo ${repo.url}", e)
                val failed = repo.copy(lastError = e.localizedMessage ?: "Network or JSON error")
                failed to emptyList()
            }
        }

    /**
     * Descarga un [RemoteTrack] a un archivo local [targetFile] (reutilizando authHeader
     * para WebDAV/Subsonic y reportando progreso 0..1). Usado tanto para streaming
     * cacheado en reproducción directa como para descarga sin permiso SAF.
     */
    suspend fun downloadTrackToFile(
        track: RemoteTrack,
        targetFile: java.io.File,
        onProgress: (Float) -> Unit = {}
    ): Result<java.io.File> = withContext(Dispatchers.IO) {
        try {
            targetFile.parentFile?.mkdirs()
            val conn = (URL(track.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "KAIROPlayer/0.6.18")
                if (!track.authHeader.isNullOrBlank()) {
                    setRequestProperty("Authorization", track.authHeader)
                }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return@withContext Result.failure(IllegalStateException("HTTP $code"))
                }
                val totalBytes = conn.contentLengthLong
                val tmp = java.io.File(targetFile.parentFile, "${targetFile.name}.part")
                BufferedInputStream(conn.inputStream, 32 * 1024).use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var downloaded = 0L
                        var lastReported = -1f
                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            output.write(buffer, 0, n)
                            downloaded += n
                            if (totalBytes > 0L) {
                                val pct = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                if (pct - lastReported >= 0.03f || pct >= 0.99f) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                if (tmp.length() < 256L) {
                    runCatching { tmp.delete() }
                    return@withContext Result.failure(IllegalStateException("Archivo recibido vacío o inválido"))
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tmp.renameTo(targetFile)) {
                    tmp.copyTo(targetFile, overwrite = true)
                    tmp.delete()
                }
                onProgress(1f)
                Result.success(targetFile)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "downloadTrackToFile failed for ${track.title}", e)
            Result.failure(e)
        }
    }

    /**
     * Descarga un [RemoteTrack] directamente a la carpeta SAF destino del usuario
     * reportando progreso 0..1. Si tiene `lyricsUrl`, descarga también el `.lrc`.
     */
    suspend fun downloadTrackToFolder(
        track: RemoteTrack,
        targetFolderTreeUri: Uri,
        onProgress: (Float) -> Unit
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val parentDocId = DocumentsContract.getTreeDocumentId(targetFolderTreeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(targetFolderTreeUri, parentDocId)

            val mime = mimeForFormat(track.format)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mime,
                track.fileName
            ) ?: return@withContext Result.failure(IllegalStateException("Could not create file in selected folder"))

            val conn = (URL(track.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "HiFiDACPlayer/1.0")
                if (!track.authHeader.isNullOrBlank()) {
                    setRequestProperty("Authorization", track.authHeader)
                }
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    DocumentsContract.deleteDocument(context.contentResolver, createdUri)
                    return@withContext Result.failure(IllegalStateException("HTTP $code"))
                }

                val totalBytes = conn.contentLengthLong
                BufferedInputStream(conn.inputStream, 32 * 1024).use { input ->
                    context.contentResolver.openOutputStream(createdUri, "w")?.use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var downloaded = 0L
                        var lastReported = -1f

                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            output.write(buffer, 0, n)
                            downloaded += n
                            if (totalBytes > 0L) {
                                val pct = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                if (pct - lastReported >= 0.02f || pct >= 1f) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    } ?: return@withContext Result.failure(IllegalStateException("Unable to open output stream"))
                }
            } finally {
                conn.disconnect()
            }

            // Descargar .lrc asociado si existe en el catálogo
            if (!track.lyricsUrl.isNullOrBlank()) {
                runCatching {
                    val lrcText = httpGetText(track.lyricsUrl)
                    val lrcName = track.fileName.substringBeforeLast('.') + ".lrc"
                    val lrcUri = DocumentsContract.createDocument(
                        context.contentResolver,
                        parentDocUri,
                        "text/plain",
                        lrcName
                    )
                    if (lrcUri != null) {
                        context.contentResolver.openOutputStream(lrcUri, "w")?.use { out ->
                            out.write(lrcText.toByteArray(Charsets.UTF_8))
                        }
                    }
                }
            }

            onProgress(1f)
            DiagnosticLog.i(TAG, "Downloaded '${track.fileName}' to saved folder")
            Result.success(createdUri)
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "Download failed for ${track.fileName}", e)
            Result.failure(e)
        }
    }

    private fun httpGetText(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "HiFiDACPlayer/1.0")
            setRequestProperty("Accept", "application/json, text/plain, */*")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun mimeForFormat(format: String): String {
        return when (format.uppercase()) {
            "FLAC" -> "audio/flac"
            "WAV" -> "audio/wav"
            "MP3" -> "audio/mpeg"
            "M4A", "AAC" -> "audio/mp4"
            "OGG", "OPUS" -> "audio/ogg"
            else -> "application/octet-stream"
        }
    }

    fun loadNasConfig(): Triple<String, String, String> {
        return Triple(
            prefs.getString("nas_type", "subsonic") ?: "subsonic",
            prefs.getString("nas_url", "") ?: "",
            prefs.getString("nas_user", "") ?: ""
        )
    }

    fun saveNasConfig(type: String, url: String, user: String) {
        prefs.edit()
            .putString("nas_type", type)
            .putString("nas_url", url)
            .putString("nas_user", user)
            .apply()
    }

    suspend fun searchSubsonicServer(
        baseUrl: String,
        username: String,
        password: String,
        query: String
    ): Result<List<RemoteTrack>> = withContext(Dispatchers.IO) {
        try {
            val base = baseUrl.trim().trimEnd('/')
            if (base.isBlank()) return@withContext Result.failure(IllegalArgumentException("URL vacía"))
            val auth = "u=${URLEncoder.encode(username, "UTF-8")}&p=${URLEncoder.encode(password, "UTF-8")}&v=1.16.1&c=HiFiDACPlayer&f=json"
            val q = query.trim()
            val endpoint = if (q.isEmpty()) {
                "$base/rest/getRandomSongs?$auth&size=40"
            } else {
                "$base/rest/search3?$auth&query=${URLEncoder.encode(q, "UTF-8")}&songCount=50&albumCount=0&artistCount=0"
            }
            val root = JSONObject(httpGetText(endpoint))
            val sr = root.optJSONObject("subsonic-response")
                ?: return@withContext Result.failure(IllegalStateException("Respuesta Subsonic inválida"))
            if (sr.optString("status") == "failed") {
                val msg = sr.optJSONObject("error")?.optString("message") ?: "Error de autenticación"
                return@withContext Result.failure(IllegalStateException(msg))
            }
            val songs = sr.optJSONObject("searchResult3")?.optJSONArray("song")
                ?: sr.optJSONObject("randomSongs")?.optJSONArray("song")
                ?: JSONArray()
            val out = mutableListOf<RemoteTrack>()
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                val sid = s.optString("id").takeIf { it.isNotBlank() } ?: continue
                val title = s.optString("title", "Track")
                val suffix = s.optString("suffix", "flac").lowercase()
                val srHz = s.optInt("samplingRate", 44100)
                val bits = s.optInt("bitDepth", 16)
                out.add(
                    RemoteTrack(
                        id = "sub_$sid",
                        repoUrl = base,
                        repoName = "Navidrome / Subsonic",
                        title = title,
                        artist = s.optString("artist", "Unknown"),
                        album = s.optString("album", "NAS"),
                        format = suffix.uppercase(),
                        sampleRate = srHz,
                        bitDepth = bits,
                        downloadUrl = "$base/rest/download?$auth&id=${URLEncoder.encode(sid, "UTF-8")}",
                        fileName = sanitizeFileName("$title.$suffix")
                    )
                )
            }
            Result.success(out)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listWebDavFolder(
        folderUrl: String,
        username: String,
        password: String
    ): Result<List<RemoteTrack>> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = folderUrl.trim()
            if (cleanUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("URL vacía"))
            val authHeader = if (username.isNotBlank()) {
                val token = Base64.encodeToString("$username:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                "Basic $token"
            } else null

            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "PROPFIND"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "HiFiDACPlayer/1.0")
                setRequestProperty("Depth", "1")
                if (authHeader != null) setRequestProperty("Authorization", authHeader)
            }
            val xml = try {
                val code = conn.responseCode
                if (code !in 200..299) return@withContext Result.failure(IllegalStateException("WebDAV HTTP $code"))
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }

            val parsedUrl = URL(cleanUrl)
            val origin = "${parsedUrl.protocol}://${parsedUrl.host}" + if (parsedUrl.port > 0) ":${parsedUrl.port}" else ""
            val hrefRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?href>([^<]+)</(?:[a-zA-Z0-9_-]+:)?href>", RegexOption.IGNORE_CASE)
            val allowed = setOf("flac", "wav", "dsf", "dff", "mp3", "m4a", "ogg", "opus", "iso")
            val out = mutableListOf<RemoteTrack>()
            for (m in hrefRegex.findAll(xml)) {
                if (out.size >= 200) break
                val href = m.groupValues[1].trim()
                val ext = href.substringAfterLast('.', "").lowercase()
                if (ext !in allowed) continue
                val full = if (href.startsWith("http://") || href.startsWith("https://")) href else "$origin$href"
                val fname = java.net.URLDecoder.decode(href.substringAfterLast('/'), "UTF-8")
                val title = fname.substringBeforeLast('.')
                out.add(
                    RemoteTrack(
                        id = "dav_${out.size}_${fname.hashCode()}",
                        repoUrl = cleanUrl,
                        repoName = "WebDAV NAS",
                        title = title,
                        artist = "WebDAV NAS",
                        album = parsedUrl.host,
                        format = ext.uppercase(),
                        sampleRate = if (ext == "dsf" || ext == "dff" || ext == "iso") 2822400 else 44100,
                        bitDepth = if (ext == "dsf" || ext == "dff" || ext == "iso") 1 else 16,
                        downloadUrl = full,
                        fileName = sanitizeFileName(fname),
                        authHeader = authHeader
                    )
                )
            }
            Result.success(out)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
    }
}
