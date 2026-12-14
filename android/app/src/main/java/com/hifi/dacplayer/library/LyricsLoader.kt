package com.hifi.dacplayer.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.hifi.dacplayer.util.DiagnosticLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class LyricLine(
    val timeMs: Long?, // null = letra no sincronizada (texto plano)
    val text: String
)

data class TrackLyrics(
    val isSynced: Boolean,
    val sourceLabel: String,
    val lines: List<LyricLine>
)

data class LyricsRequest(
    val cacheKey: String,
    val trackUri: Uri,
    val displayName: String,
    val extension: String,
    val title: String,
    val artist: String,
    val album: String,
    val folderName: String,
    val durationMs: Long,
    val isSacdTrack: Boolean = false
)

data class LrclibCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val isSynced: Boolean,
    val lrcText: String
)

/**
 * ════════════════════════════════════════════════════════════════════════════
 * LyricsLoader — Lector y buscador LRCLIB de Lyrics (.lrc, SACD ISO, FLAC/ID3)
 * ════════════════════════════════════════════════════════════════════════════
 */
class LyricsLoader(private val context: Context) {

    private val lrcTagRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val lyricsCacheDir = File(context.applicationContext.filesDir, "lyrics_cache")

    suspend fun loadLyricsForRequest(
        req: LyricsRequest,
        savedFolders: List<SavedFolder>
    ): TrackLyrics? = withContext(Dispatchers.IO) {
        // 1. Archivo .lrc hermano (solo archivos de audio individuales, no SACD ISO multi-pista)
        if (!req.isSacdTrack) {
            val targetLrcName = req.displayName.substringBeforeLast('.') + ".lrc"
            val lrcUri = findSiblingLrcUri(req.trackUri, targetLrcName, savedFolders)
            if (lrcUri != null) {
                val text = readTextFromUri(lrcUri)
                if (!text.isNullOrBlank()) {
                    return@withContext parseLyricsText(text, ".lrc file")
                }
            }
        }

        // 2. Caché local por track key (cada pista de un SACD ISO tiene su propio cacheKey)
        val cachedLrc = cacheFileForKey(req.cacheKey)
        if (cachedLrc.exists()) {
            val text = runCatching { cachedLrc.readText(StandardCharsets.UTF_8) }.getOrNull()
            if (!text.isNullOrBlank()) {
                return@withContext parseLyricsText(text, "LRCLIB Cache")
            }
        }

        // 3. Tag embebido FLAC / MP3
        if (!req.isSacdTrack && req.extension == "flac") {
            val embedded = extractFlacLyrics(req.trackUri)
            if (!embedded.isNullOrBlank()) {
                return@withContext parseLyricsText(embedded, "FLAC tag")
            }
        }

        if (!req.isSacdTrack && req.extension == "mp3") {
            val embedded = extractId3UsltLyrics(req.trackUri)
            if (!embedded.isNullOrBlank()) {
                return@withContext parseLyricsText(embedded, "ID3 USLT")
            }
        }

        null
    }

    /**
     * Busca automáticamente letras sincronizadas en LRCLIB puntuando coincidencias
     * de título, artista y duración para no bajar la letra de otra canción.
     */
    suspend fun fetchAndSaveOnlineLyrics(
        req: LyricsRequest,
        savedFolders: List<SavedFolder>
    ): Result<TrackLyrics> = withContext(Dispatchers.IO) {
        try {
            val cleanTitle = cleanTitleField(req.title, req.displayName)
            val cleanArtist = cleanArtistField(req.artist, req.folderName)
            val cleanAlbum = cleanAlbumField(req.album, req.folderName)
            val durationSec = (req.durationMs / 1000L).toInt()

            var chosenText: String? = null
            var fallbackPlain: String? = null

            // 1. Intento exacto vía /api/get cuando tenemos artista válido
            if (cleanArtist.isNotEmpty()) {
                val sb = StringBuilder("https://lrclib.net/api/get?")
                sb.append("track_name=").append(URLEncoder.encode(cleanTitle, "UTF-8"))
                sb.append("&artist_name=").append(URLEncoder.encode(cleanArtist, "UTF-8"))
                if (cleanAlbum.isNotEmpty()) {
                    sb.append("&album_name=").append(URLEncoder.encode(cleanAlbum, "UTF-8"))
                }
                if (durationSec > 1) {
                    sb.append("&duration=").append(durationSec)
                }
                val resp = httpGetJsonOrNull(sb.toString())
                if (resp != null) {
                    val obj = JSONObject(resp)
                    chosenText = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                    if (chosenText == null) {
                        fallbackPlain = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                    }
                }
            }

            // 2. Fallback por búsqueda y ranking de candidatos
            if (chosenText.isNullOrBlank()) {
                val queries = listOfNotNull(
                    if (cleanArtist.isNotEmpty()) "$cleanArtist $cleanTitle" else null,
                    cleanTitle
                )
                for (q in queries) {
                    val candidates = querySearchCandidates(q)
                    if (candidates.isNotEmpty()) {
                        val best = rankBestCandidate(candidates, cleanTitle, cleanArtist, cleanAlbum, durationSec)
                        if (best != null) {
                            chosenText = best.lrcText
                            break
                        }
                    }
                }
            }
            if (chosenText.isNullOrBlank()) chosenText = fallbackPlain

            if (chosenText.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("No lyrics found on LRCLIB for \"$cleanTitle\"")
                )
            }

            val parsed = persistLyrics(req, chosenText, savedFolders)
            DiagnosticLog.i("LyricsLoader", "Downloaded LRCLIB lyrics (${parsed.lines.size} lines, synced=${parsed.isSynced}) for '$cleanTitle' by '$cleanArtist'")
            Result.success(parsed)
        } catch (e: Exception) {
            DiagnosticLog.w("LyricsLoader", "LRCLIB fetch failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun searchLyricsCandidates(query: String): Result<List<LrclibCandidate>> =
        withContext(Dispatchers.IO) {
            try {
                val clean = query.trim()
                if (clean.isBlank()) return@withContext Result.success(emptyList())
                Result.success(querySearchCandidates(clean))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun saveSelectedCandidate(
        req: LyricsRequest,
        candidate: LrclibCandidate,
        savedFolders: List<SavedFolder>
    ): TrackLyrics = withContext(Dispatchers.IO) {
        persistLyrics(req, candidate.lrcText, savedFolders)
    }

    fun clearCachedLyrics(cacheKey: String) {
        runCatching {
            val f = cacheFileForKey(cacheKey)
            if (f.exists()) f.delete()
        }
    }

    private fun persistLyrics(
        req: LyricsRequest,
        lrcText: String,
        savedFolders: List<SavedFolder>
    ): TrackLyrics {
        lyricsCacheDir.mkdirs()
        cacheFileForKey(req.cacheKey).writeText(lrcText, StandardCharsets.UTF_8)

        // Best-effort: guardar .lrc hermano solo para pistas individuales (nunca sobrescribir todo el SACD .iso)
        if (!req.isSacdTrack) {
            val targetLrcName = req.displayName.substringBeforeLast('.') + ".lrc"
            val existingSibling = findSiblingLrcUri(req.trackUri, targetLrcName, savedFolders)
            if (existingSibling == null) {
                runCatching {
                    val docId = DocumentsContract.getDocumentId(req.trackUri)
                    val parentPath = docId.substringBeforeLast('/', "")
                    val treeUri = savedFolders.firstOrNull {
                        req.trackUri.toString().startsWith(it.treeUri.toString().substringBefore("/document/"))
                    }?.treeUri ?: savedFolders.firstOrNull()?.treeUri
                    if (treeUri != null && parentPath.isNotEmpty()) {
                        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentPath)
                        val created = DocumentsContract.createDocument(
                            context.contentResolver,
                            parentDocUri,
                            "text/plain",
                            targetLrcName
                        )
                        created?.let { uri ->
                            context.contentResolver.openOutputStream(uri, "w")?.use { out ->
                                out.write(lrcText.toByteArray(StandardCharsets.UTF_8))
                            }
                        }
                    }
                }
            }
        }

        return parseLyricsText(lrcText, "LRCLIB")
    }

    private fun querySearchCandidates(query: String): List<LrclibCandidate> {
        val searchUrl = "https://lrclib.net/api/search?q=" + URLEncoder.encode(query, "UTF-8")
        val arrText = httpGetJsonOrNull(searchUrl) ?: return emptyList()
        val arr = runCatching { JSONArray(arrText) }.getOrNull() ?: return emptyList()
        val out = ArrayList<LrclibCandidate>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val synced = item.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            val plain = item.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            val text = synced ?: plain ?: continue
            out.add(
                LrclibCandidate(
                    id = item.optLong("id", i.toLong()),
                    trackName = item.optString("trackName", item.optString("name", "")),
                    artistName = item.optString("artistName", ""),
                    albumName = item.optString("albumName", ""),
                    durationSec = item.optDouble("duration", 0.0).toInt(),
                    isSynced = synced != null,
                    lrcText = text
                )
            )
        }
        return out
    }

    private fun rankBestCandidate(
        candidates: List<LrclibCandidate>,
        targetTitle: String,
        targetArtist: String,
        targetAlbum: String,
        targetDurationSec: Int
    ): LrclibCandidate? {
        val normTitle = normalizeForMatch(targetTitle)
        val normArtist = normalizeForMatch(targetArtist)
        val normAlbum = normalizeForMatch(targetAlbum)
        val localRaw = normalizeForMatch("$targetTitle $targetAlbum")
        val editions = listOf(
            "live", "acoustic", "remix", "radio edit", "single edit",
            "instrumental", "orchestral", "demo", "karaoke", "tribute", "cover"
        )
        val tsRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]""")

        return candidates.maxByOrNull { c ->
            var score = 0.0
            val cTitle = normalizeForMatch(c.trackName)
            val cArtist = normalizeForMatch(c.artistName)
            val cAlbum = normalizeForMatch(c.albumName)

            if (c.isSynced) score += 35.0
            val titleHit = when {
                normTitle.isNotEmpty() && cTitle == normTitle -> { score += 50.0; true }
                normTitle.isNotEmpty() && (cTitle.contains(normTitle) || normTitle.contains(cTitle)) -> { score += 28.0; true }
                else -> false
            }
            if (!titleHit) score -= 120.0

            if (normArtist.isNotEmpty()) {
                when {
                    cArtist == normArtist -> score += 35.0
                    cArtist.contains(normArtist) || normArtist.contains(cArtist) -> score += 18.0
                    else -> score -= 30.0
                }
            }

            if (normAlbum.isNotEmpty() && cAlbum.isNotEmpty()) {
                when {
                    cAlbum == normAlbum -> score += 26.0
                    cAlbum.contains(normAlbum) || normAlbum.contains(cAlbum) -> score += 14.0
                    else -> score -= 8.0
                }
            }

            if (targetDurationSec > 5 && c.durationSec > 5) {
                val diff = kotlin.math.abs(targetDurationSec - c.durationSec).toDouble()
                score += (45.0 - diff * 3.5).coerceIn(-75.0, 45.0)
            }

            val candRaw = normalizeForMatch("${c.trackName} ${c.artistName} ${c.albumName}")
            for (kw in editions) {
                val inLocal = localRaw.contains(kw)
                val inCand = candRaw.contains(kw)
                if (inCand && !inLocal) score -= 55.0
                else if (inCand && inLocal) score += 22.0
            }

            if (c.isSynced) {
                val matches = tsRegex.findAll(c.lrcText).toList()
                if (matches.size < 6) score -= 40.0
                val lastSec = matches.lastOrNull()?.let { m ->
                    val min = m.groupValues[1].toIntOrNull() ?: 0
                    val sec = m.groupValues[2].toIntOrNull() ?: 0
                    min * 60 + sec
                } ?: 0
                if (targetDurationSec > 5 && lastSec > targetDurationSec + 6) {
                    score -= 80.0
                }
            }
            score
        }
    }

    private fun cleanTitleField(rawTitle: String, displayName: String): String {
        val stripped = rawTitle
            .replace(Regex("""^\d{1,3}\s*[-._)]\s*"""), "")
            .replace(Regex("""^[\s:;\-–—]+|[\s:;\-–—]+$"""), "")
            .trim()
        return stripped.ifBlank { displayName.substringBeforeLast('.').trim() }
    }

    private fun cleanArtistField(rawArtist: String, folderName: String): String {
        val cleaned = rawArtist
            .replace(Regex("""^[\s:;\-–—]+|[\s:;\-–—]+$"""), "")
            .trim()
        val invalid = cleaned.isBlank() ||
            cleaned.equals(folderName, ignoreCase = true) ||
            cleaned.equals("Local File", ignoreCase = true) ||
            cleaned.equals("Unknown Artist", ignoreCase = true) ||
            cleaned.equals("DSD Audio", ignoreCase = true)
        return if (invalid) "" else cleaned
    }

    private fun cleanAlbumField(rawAlbum: String, folderName: String): String {
        val cleaned = rawAlbum
            .replace(Regex("""^[\s:;\-–—]+|[\s:;\-–—]+$"""), "")
            .trim()
        return if (cleaned.isBlank() || cleaned.equals(folderName, ignoreCase = true)) "" else cleaned
    }

    private fun normalizeForMatch(s: String): String {
        return s.lowercase()
            .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "")
            .replace(Regex("""[^a-z0-9\s]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cacheFileForKey(cacheKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(cacheKey.toByteArray(StandardCharsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(16)
        return File(lyricsCacheDir, "$hex.v3.lrc")
    }

    private fun httpGetJsonOrNull(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "HiFiDACPlayer/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) return null
            conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun parseLyricsText(raw: String, sourceLabel: String): TrackLyrics {
        val synced = mutableListOf<LyricLine>()
        val plain = mutableListOf<LyricLine>()

        for (rawLine in raw.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val matches = lrcTagRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lyricText = trimmed.replace(lrcTagRegex, "").trim()
                if (lyricText.isNotEmpty() || synced.isNotEmpty()) {
                    for (m in matches) {
                        val min = m.groupValues[1].toLongOrNull() ?: 0L
                        val sec = m.groupValues[2].toLongOrNull() ?: 0L
                        val fracStr = m.groupValues[3]
                        val ms = when (fracStr.length) {
                            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                            3 -> fracStr.toLongOrNull() ?: 0L
                            else -> 0L
                        }
                        synced.add(LyricLine(timeMs = (min * 60_000L) + (sec * 1_000L) + ms, text = lyricText))
                    }
                }
            } else if (!trimmed.startsWith("[")) {
                plain.add(LyricLine(timeMs = null, text = trimmed))
            }
        }

        return if (synced.isNotEmpty()) {
            TrackLyrics(isSynced = true, sourceLabel = sourceLabel, lines = synced.sortedBy { it.timeMs ?: 0L })
        } else {
            TrackLyrics(isSynced = false, sourceLabel = sourceLabel, lines = plain)
        }
    }

    private fun findSiblingLrcUri(
        trackUri: Uri,
        targetLrcName: String,
        savedFolders: List<SavedFolder>
    ): Uri? {
        return try {
            val docId = DocumentsContract.getDocumentId(trackUri)
            val parentPath = docId.substringBeforeLast('/', "")
            if (parentPath.isEmpty()) return null
            val treeUri = savedFolders.firstOrNull {
                trackUri.toString().startsWith(it.treeUri.toString().substringBefore("/document/"))
            }?.treeUri ?: savedFolders.firstOrNull()?.treeUri ?: return null

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentPath)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    if (name.equals(targetLrcName, ignoreCase = true)) {
                        val lrcDocId = if (idIdx >= 0) cursor.getString(idIdx) else return null
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, lrcDocId)
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun readTextFromUri(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(StandardCharsets.UTF_8).readText()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Lee el bloque METADATA_BLOCK_VORBIS_COMMENT (tipo 4) directamente de la
     * cabecera FLAC buscando `LYRICS=` o `UNSYNCEDLYRICS=`.
     */
    private fun extractFlacLyrics(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val sig = ByteArray(4)
                if (input.read(sig) != 4 || String(sig, StandardCharsets.US_ASCII) != "fLaC") return null

                var isLast = false
                while (!isLast) {
                    val hdr = ByteArray(4)
                    if (input.read(hdr) != 4) break
                    isLast = (hdr[0].toInt() and 0x80) != 0
                    val blockType = hdr[0].toInt() and 0x7F
                    val blockLen = ((hdr[1].toInt() and 0xFF) shl 16) or
                        ((hdr[2].toInt() and 0xFF) shl 8) or
                        (hdr[3].toInt() and 0xFF)
                    if (blockLen <= 0 || blockLen > 2 * 1024 * 1024) break

                    if (blockType == 4) { // VORBIS_COMMENT
                        val data = ByteArray(blockLen)
                        var readTotal = 0
                        while (readTotal < blockLen) {
                            val n = input.read(data, readTotal, blockLen - readTotal)
                            if (n <= 0) break
                            readTotal += n
                        }
                        if (readTotal < 8) return null
                        var pos = 0
                        val vendorLen = readLe32(data, pos)
                        pos += 4 + vendorLen
                        if (pos + 4 > readTotal) return null
                        val count = readLe32(data, pos)
                        pos += 4
                        for (i in 0 until count) {
                            if (pos + 4 > readTotal) break
                            val len = readLe32(data, pos)
                            pos += 4
                            if (len <= 0 || pos + len > readTotal) break
                            val comment = String(data, pos, len, StandardCharsets.UTF_8)
                            pos += len
                            val eqIdx = comment.indexOf('=')
                            if (eqIdx > 0) {
                                val key = comment.substring(0, eqIdx).uppercase()
                                if (key == "LYRICS" || key == "UNSYNCEDLYRICS") {
                                    return comment.substring(eqIdx + 1)
                                }
                            }
                        }
                        return null
                    } else {
                        var toSkip = blockLen.toLong()
                        while (toSkip > 0) {
                            val skipped = input.skip(toSkip)
                            if (skipped <= 0) break
                            toSkip -= skipped
                        }
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractId3UsltLyrics(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val hdr = ByteArray(10)
                if (input.read(hdr) != 10) return null
                if (hdr[0] != 'I'.code.toByte() || hdr[1] != 'D'.code.toByte() || hdr[2] != '3'.code.toByte()) {
                    return null
                }
                val tagSize = ((hdr[6].toInt() and 0x7F) shl 21) or
                    ((hdr[7].toInt() and 0x7F) shl 14) or
                    ((hdr[8].toInt() and 0x7F) shl 7) or
                    (hdr[9].toInt() and 0x7F)
                val maxRead = tagSize.coerceAtMost(512 * 1024)
                val buf = ByteArray(maxRead)
                val readN = input.read(buf)
                if (readN < 16) return null

                var pos = 0
                while (pos + 10 <= readN) {
                    val frameId = String(buf, pos, 4, StandardCharsets.US_ASCII)
                    if (frameId[0] == '\u0000') break
                    val frameSize = ((buf[pos + 4].toInt() and 0xFF) shl 24) or
                        ((buf[pos + 5].toInt() and 0xFF) shl 16) or
                        ((buf[pos + 6].toInt() and 0xFF) shl 8) or
                        (buf[pos + 7].toInt() and 0xFF)
                    pos += 10
                    if (frameSize <= 0 || pos + frameSize > readN) break
                    if (frameId == "USLT" && frameSize > 5) {
                        val enc = buf[pos].toInt() and 0xFF
                        val charset = when (enc) {
                            1, 2 -> StandardCharsets.UTF_16
                            3 -> StandardCharsets.UTF_8
                            else -> StandardCharsets.ISO_8859_1
                        }
                        // Saltar encoding(1) + language(3) + content descriptor null-terminated
                        var textStart = pos + 4
                        while (textStart < pos + frameSize && buf[textStart] != 0.toByte()) {
                            textStart++
                        }
                        textStart++
                        if (textStart < pos + frameSize) {
                            return String(buf, textStart, (pos + frameSize) - textStart, charset)
                        }
                    }
                    pos += frameSize
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readLe32(b: ByteArray, off: Int): Int {
        return (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
    }
}
