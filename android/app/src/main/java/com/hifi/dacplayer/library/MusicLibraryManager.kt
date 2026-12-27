package com.hifi.dacplayer.library

import android.content.ComponentCallbacks2
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.LruCache
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import com.hifi.dacplayer.util.DiagnosticLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections

/**
 * ════════════════════════════════════════════════════════════════════════════
 * MusicLibraryManager — Carpetas persistentes SAF, escáner rápido y portadas
 * ════════════════════════════════════════════════════════════════════════════
 *
 * - Guarda los Tree URIs en SharedPreferences (sobreviven reinicios de la app).
 * - Escanea recursivamente usando DocumentsContract.buildChildDocumentsUriUsingTree
 *   (una sola consulta por subcarpeta, ~10x más rápido que DocumentFile).
 * - Extrae portadas reales (embebidas en FLAC/MP3/M4A o cover.jpg/folder.jpg
 *   en la misma carpeta para DSD/ISO/WAV) con caché LRU en memoria.
 */
class MusicLibraryManager(private val context: Context) {

    companion object {
        private const val TAG = "MusicLibraryManager"
        private const val PREFS_NAME = "hifi_music_library"
        private const val KEY_FOLDERS = "saved_folder_uris"
        private const val KEY_HAS_SCANNED_ONCE = "has_scanned_once"
        private const val CACHE_FILE_NAME = "library_tracks_cache.json"
        private const val DB_FILE_NAME = "kairo_library.db"
        private const val DB_VERSION = 1

        private val AUDIO_EXTENSIONS = setOf(
            "flac", "wav", "dsf", "dff", "iso", "cue", "mp3", "m4a", "aac", "ogg", "opus"
        )
        private val COVER_NAMES = setOf(
            "cover.jpg", "cover.jpeg", "cover.png",
            "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "front.jpeg", "front.png",
            "album.jpg", "album.png"
        )
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cacheFile = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    private val dbHelper = LibraryDbHelper(context.applicationContext)
    private val thumbCacheDir = File(context.applicationContext.cacheDir, "art_thumbs").apply { mkdirs() }

    // Semáforo para no saturar I/O al decodificar portadas mientras se hace scroll rápido
    private val artworkSemaphore = Semaphore(4)
    private val missingArtworkIds = Collections.synchronizedSet(HashSet<String>())

    // Caché en memoria adaptativo (16–32 MB) de thumbnails de portadas decodificadas
    private val artworkCache = object : LruCache<String, Bitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L) / 8L).toInt().coerceIn(16 * 1024, 32 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun trimArtworkMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            artworkCache.evictAll()
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            artworkCache.trimToSize(artworkCache.maxSize() / 2)
        }
    }

    private class LibraryDbHelper(context: Context) : SQLiteOpenHelper(context, DB_FILE_NAME, null, DB_VERSION) {
        @Volatile var hasFts5: Boolean = false
            private set

        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            db.enableWriteAheadLogging()
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS tracks (
                    rowid INTEGER PRIMARY KEY AUTOINCREMENT,
                    id TEXT NOT NULL UNIQUE,
                    uri TEXT NOT NULL,
                    folder_name TEXT NOT NULL DEFAULT '',
                    display_name TEXT NOT NULL DEFAULT '',
                    title TEXT NOT NULL DEFAULT '',
                    artist TEXT NOT NULL DEFAULT '',
                    album TEXT NOT NULL DEFAULT '',
                    genre TEXT NOT NULL DEFAULT '',
                    composer TEXT NOT NULL DEFAULT '',
                    extension TEXT NOT NULL DEFAULT '',
                    sample_rate INTEGER NOT NULL DEFAULT 0,
                    duration_ms INTEGER NOT NULL DEFAULT 0,
                    badge TEXT NOT NULL DEFAULT 'STD',
                    cover_file_uri TEXT,
                    sacd_track_index INTEGER NOT NULL DEFAULT -1,
                    track_number INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_sort ON tracks(artist COLLATE NOCASE, album COLLATE NOCASE, track_number, title COLLATE NOCASE)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_uri ON tracks(uri)")
            createFts(db)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Schema v1
        }

        private fun createFts(db: SQLiteDatabase) {
            try {
                db.execSQL(
                    "CREATE VIRTUAL TABLE IF NOT EXISTS tracks_fts USING fts5(" +
                        "title, artist, album, composer, genre, content='tracks', content_rowid='rowid', tokenize='unicode61')"
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS tracks_ai AFTER INSERT ON tracks BEGIN " +
                        "INSERT INTO tracks_fts(rowid, title, artist, album, composer, genre) VALUES (new.rowid, new.title, new.artist, new.album, new.composer, new.genre); END"
                )
                db.execSQL(
                    "CREATE TRIGGER IF NOT EXISTS tracks_ad AFTER DELETE ON tracks BEGIN " +
                        "INSERT INTO tracks_fts(tracks_fts, rowid, title, artist, album, composer, genre) VALUES ('delete', old.rowid, old.title, old.artist, old.album, old.composer, old.genre); END"
                )
                hasFts5 = true
            } catch (_: Exception) {
                hasFts5 = false
                runCatching {
                    db.execSQL(
                        "CREATE VIRTUAL TABLE IF NOT EXISTS tracks_fts USING fts4(" +
                            "title, artist, album, composer, genre, content='tracks')"
                    )
                    db.execSQL(
                        "CREATE TRIGGER IF NOT EXISTS tracks_ai AFTER INSERT ON tracks BEGIN " +
                            "INSERT INTO tracks_fts(docid, title, artist, album, composer, genre) VALUES (new.rowid, new.title, new.artist, new.album, new.composer, new.genre); END"
                    )
                    db.execSQL(
                        "CREATE TRIGGER IF NOT EXISTS tracks_ad AFTER DELETE ON tracks BEGIN " +
                            "DELETE FROM tracks_fts WHERE docid = old.rowid; END"
                    )
                }
            }
        }
    }

    /** Clave compartida por álbum para no decodificar ni duplicar en RAM 15 veces la misma portada. */
    fun artworkKeyFor(track: LibraryTrack): String {
        if (track.coverFileUri != null) return "cov:${track.coverFileUri}"
        val alb = track.album.trim().lowercase()
        if (alb.isNotEmpty() && alb != "unknown album" && alb != track.folderName.lowercase()) {
            val art = track.artist.trim().lowercase()
            return "alb:$alb|$art"
        }
        return track.id
    }

    private fun diskThumbFile(artKey: String): File {
        val h = artKey.hashCode().toUInt().toString(16)
        return File(thumbCacheDir, "t_${h}_${artKey.length}.jpg")
    }

    /** Consulta instantánea (sin I/O) en caché LRU; reutiliza un tamaño mayor si ya está en RAM. */
    fun getCachedArtwork(trackId: String, maxSizePx: Int = 256): Bitmap? {
        artworkCache.get("$trackId@$maxSizePx")?.let { return it }
        for (sz in intArrayOf(96, 128, 160, 256, 320, 512, 900)) {
            if (sz >= maxSizePx) {
                artworkCache.get("$trackId@$sz")?.let { return it }
            }
        }
        return null
    }

    fun getCachedArtwork(track: LibraryTrack, maxSizePx: Int = 256): Bitmap? {
        val key = artworkKeyFor(track)
        return getCachedArtwork(key, maxSizePx) ?: getCachedArtwork(track.id, maxSizePx)
    }

    private fun readTrackFromCursor(c: android.database.Cursor): LibraryTrack {
        val coverStr = if (c.isNull(12)) null else c.getString(12)?.takeIf { it.isNotBlank() }
        val badgeName = c.getString(11) ?: "STD"
        val badge = runCatching { AudioQualityBadge.valueOf(badgeName) }.getOrDefault(AudioQualityBadge.STD)
        return LibraryTrack(
            id = c.getString(0),
            uri = Uri.parse(c.getString(1)),
            folderName = c.getString(2) ?: "",
            displayName = c.getString(3) ?: "",
            title = c.getString(4) ?: "",
            artist = c.getString(5) ?: "",
            album = c.getString(6) ?: "",
            genre = c.getString(7) ?: "",
            composer = c.getString(8) ?: "",
            extension = c.getString(9) ?: "",
            sampleRate = c.getInt(10),
            durationMs = c.getLong(15),
            badge = badge,
            coverFileUri = coverStr?.let { Uri.parse(it) },
            sacdTrackIndex = c.getInt(13),
            trackNumber = c.getInt(14)
        )
    }

    private fun dbTrackCount(): Int {
        return try {
            dbHelper.readableDatabase.rawQuery("SELECT COUNT(*) FROM tracks", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun migrateLegacyJsonIfNeeded() {
        if (!cacheFile.exists() || dbTrackCount() > 0) return
        try {
            val arr = JSONArray(cacheFile.readText())
            val list = ArrayList<LibraryTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val uriStr = o.optString("uri").takeIf { it.isNotBlank() } ?: continue
                val trackId = o.optString("id").takeIf { it.isNotBlank() } ?: uriStr
                val coverStr = o.optString("coverFileUri").takeIf { it.isNotBlank() }
                val badge = runCatching { AudioQualityBadge.valueOf(o.optString("badge", "STD")) }
                    .getOrDefault(AudioQualityBadge.STD)
                list.add(
                    LibraryTrack(
                        id = trackId,
                        uri = Uri.parse(uriStr),
                        folderName = o.optString("folderName"),
                        displayName = o.optString("displayName"),
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        genre = o.optString("genre", ""),
                        composer = o.optString("composer", ""),
                        extension = o.optString("extension"),
                        sampleRate = o.optInt("sampleRate", 0),
                        durationMs = o.optLong("durationMs", 0L),
                        badge = badge,
                        coverFileUri = coverStr?.let { Uri.parse(it) },
                        sacdTrackIndex = o.optInt("sacdTrackIndex", -1),
                        trackNumber = o.optInt("trackNumber", 0)
                    )
                )
            }
            if (list.isNotEmpty()) {
                saveCachedTracks(list)
                runCatching { cacheFile.renameTo(File(cacheFile.parentFile, "$CACHE_FILE_NAME.bak")) }
                DiagnosticLog.i(TAG, "Migrated ${list.size} track(s) from legacy JSON to SQLite WAL")
            }
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "Legacy JSON migration skipped: ${e.message}")
        }
    }

    /**
     * Carga instantánea (<20 ms) de la biblioteca desde SQLite WAL (con migración automática desde JSON).
     */
    suspend fun loadCachedTracks(): List<LibraryTrack> = withContext(Dispatchers.IO) {
        try {
            migrateLegacyJsonIfNeeded()
            val list = ArrayList<LibraryTrack>()
            val sql = "SELECT id, uri, folder_name, display_name, title, artist, album, genre, composer, " +
                "extension, sample_rate, badge, cover_file_uri, sacd_track_index, track_number, duration_ms " +
                "FROM tracks ORDER BY artist COLLATE NOCASE, album COLLATE NOCASE, " +
                "CASE WHEN track_number > 0 THEN track_number ELSE 999999 END, title COLLATE NOCASE"
            dbHelper.readableDatabase.rawQuery(sql, null).use { c ->
                while (c.moveToNext()) list.add(readTrackFromCursor(c))
            }
            DiagnosticLog.i(TAG, "Loaded ${list.size} track(s) from SQLite WAL")
            list
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "Failed to read SQLite library: ${e.message}")
            emptyList()
        }
    }

    /** Búsqueda indexada FTS5/FTS4 con fallback LIKE en SQLite. */
    suspend fun searchTracks(query: String, limit: Int = 200): List<LibraryTrack> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext loadCachedTracks().take(limit)
        val cols = "t.id, t.uri, t.folder_name, t.display_name, t.title, t.artist, t.album, t.genre, t.composer, " +
            "t.extension, t.sample_rate, t.badge, t.cover_file_uri, t.sacd_track_index, t.track_number, t.duration_ms"
        val tokens = trimmed.split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotEmpty() }
        val result = ArrayList<LibraryTrack>()
        try {
            if (tokens.isNotEmpty()) {
                val ftsQuery = tokens.joinToString(" ") { "\"$it\"*" }
                val sql = "SELECT $cols FROM tracks_fts JOIN tracks t ON t.rowid = tracks_fts.rowid WHERE tracks_fts MATCH ? LIMIT ?"
                runCatching {
                    dbHelper.readableDatabase.rawQuery(sql, arrayOf(ftsQuery, limit.toString())).use { c ->
                        while (c.moveToNext()) result.add(readTrackFromCursor(c))
                    }
                }
            }
            if (result.isEmpty()) {
                val like = "%${trimmed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")}%"
                val sql = "SELECT $cols FROM tracks t WHERE t.title LIKE ? ESCAPE '\\' OR t.artist LIKE ? ESCAPE '\\' " +
                    "OR t.album LIKE ? ESCAPE '\\' OR t.composer LIKE ? ESCAPE '\\' LIMIT ?"
                dbHelper.readableDatabase.rawQuery(sql, arrayOf(like, like, like, like, limit.toString())).use { c ->
                    while (c.moveToNext()) result.add(readTrackFromCursor(c))
                }
            }
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "SQLite search error: ${e.message}")
        }
        result
    }

    private fun saveCachedTracks(tracks: List<LibraryTrack>) {
        try {
            val db = dbHelper.writableDatabase
            val sql = "INSERT OR REPLACE INTO tracks (" +
                "id, uri, folder_name, display_name, title, artist, album, genre, composer, " +
                "extension, sample_rate, duration_ms, badge, cover_file_uri, sacd_track_index, track_number" +
                ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
            db.beginTransactionNonExclusive()
            try {
                db.execSQL("DELETE FROM tracks")
                val stmt = db.compileStatement(sql)
                for (t in tracks) {
                    stmt.clearBindings()
                    stmt.bindString(1, t.id)
                    stmt.bindString(2, t.uri.toString())
                    stmt.bindString(3, t.folderName)
                    stmt.bindString(4, t.displayName)
                    stmt.bindString(5, t.title)
                    stmt.bindString(6, t.artist)
                    stmt.bindString(7, t.album)
                    stmt.bindString(8, t.genre)
                    stmt.bindString(9, t.composer)
                    stmt.bindString(10, t.extension)
                    stmt.bindLong(11, t.sampleRate.toLong())
                    stmt.bindLong(12, t.durationMs)
                    stmt.bindString(13, t.badge.name)
                    if (t.coverFileUri != null) stmt.bindString(14, t.coverFileUri.toString()) else stmt.bindNull(14)
                    stmt.bindLong(15, t.sacdTrackIndex.toLong())
                    stmt.bindLong(16, t.trackNumber.toLong())
                    stmt.executeInsert()
                }
                stmt.close()
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "Failed to save SQLite library: ${e.message}")
        }
    }

    suspend fun upsertTrack(track: LibraryTrack) = withContext(Dispatchers.IO) {
        try {
            val db = dbHelper.writableDatabase
            val sql = "INSERT OR REPLACE INTO tracks (" +
                "id, uri, folder_name, display_name, title, artist, album, genre, composer, " +
                "extension, sample_rate, duration_ms, badge, cover_file_uri, sacd_track_index, track_number" +
                ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
            val stmt = db.compileStatement(sql)
            stmt.bindString(1, track.id)
            stmt.bindString(2, track.uri.toString())
            stmt.bindString(3, track.folderName)
            stmt.bindString(4, track.displayName)
            stmt.bindString(5, track.title)
            stmt.bindString(6, track.artist)
            stmt.bindString(7, track.album)
            stmt.bindString(8, track.genre)
            stmt.bindString(9, track.composer)
            stmt.bindString(10, track.extension)
            stmt.bindLong(11, track.sampleRate.toLong())
            stmt.bindLong(12, track.durationMs)
            stmt.bindString(13, track.badge.name)
            if (track.coverFileUri != null) stmt.bindString(14, track.coverFileUri.toString()) else stmt.bindNull(14)
            stmt.bindLong(15, track.sacdTrackIndex.toLong())
            stmt.bindLong(16, track.trackNumber.toLong())
            stmt.executeInsert()
            stmt.close()
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "upsertTrack failed: ${e.message}")
        }
    }

    fun getSavedFolders(): List<SavedFolder> {
        val raw = prefs.getStringSet(KEY_FOLDERS, emptySet()) ?: emptySet()
        return raw.mapNotNull { str ->
            try {
                val uri = Uri.parse(str)
                SavedFolder(treeUri = uri, displayName = folderLabelFromTreeUri(uri))
            } catch (_: Exception) {
                null
            }
        }.sortedBy { it.displayName.lowercase() }
    }

    fun saveFolder(treeUri: Uri): List<SavedFolder> {
        val current = (prefs.getStringSet(KEY_FOLDERS, emptySet()) ?: emptySet()).toMutableSet()
        current.add(treeUri.toString())
        prefs.edit().putStringSet(KEY_FOLDERS, current).apply()
        DiagnosticLog.i(TAG, "Saved music folder: ${folderLabelFromTreeUri(treeUri)}")
        return getSavedFolders()
    }

    fun removeFolder(treeUri: Uri): List<SavedFolder> {
        val current = (prefs.getStringSet(KEY_FOLDERS, emptySet()) ?: emptySet()).toMutableSet()
        current.remove(treeUri.toString())
        prefs.edit().putStringSet(KEY_FOLDERS, current).apply()
        DiagnosticLog.i(TAG, "Removed music folder: ${folderLabelFromTreeUri(treeUri)}")
        return getSavedFolders()
    }

    fun hasCompletedScanOrCache(): Boolean =
        dbTrackCount() > 0 || cacheFile.exists() || prefs.getBoolean(KEY_HAS_SCANNED_ONCE, false)

    fun clearCache() {
        try {
            dbHelper.writableDatabase.execSQL("DELETE FROM tracks")
        } catch (_: Exception) {
        }
        try {
            if (cacheFile.exists()) cacheFile.delete()
        } catch (_: Exception) {
        }
        prefs.edit().putBoolean(KEY_HAS_SCANNED_ONCE, false).apply()
    }

    /**
     * Escanea todas las carpetas guardadas recursivamente en Dispatchers.IO.
     * Reutiliza metadatos ya guardados en caché y guarda checkpoints cada 20 pistas.
     */
    suspend fun scanAllFolders(
        onPartialProgress: ((List<LibraryTrack>) -> Unit)? = null
    ): List<LibraryTrack> = withContext(Dispatchers.IO) {
        val folders = getSavedFolders()
        val existingByUri = loadCachedTracks().groupBy { it.uri.toString() }
        val result = mutableListOf<LibraryTrack>()
        val seenIds = HashSet<String>()
        var tracksSinceCheckpoint = 0

        val onTrackAdded: () -> Unit = {
            tracksSinceCheckpoint++
            if (tracksSinceCheckpoint >= 20) {
                tracksSinceCheckpoint = 0
                val snapshot = result.toList()
                saveCachedTracks(snapshot)
                onPartialProgress?.invoke(snapshot)
            }
        }

        for (folder in folders) {
            try {
                val rootDocId = DocumentsContract.getTreeDocumentId(folder.treeUri)
                scanDirectoryRecursive(
                    treeUri = folder.treeUri,
                    parentDocId = rootDocId,
                    folderName = folder.displayName,
                    out = result,
                    seenIds = seenIds,
                    existingByUri = existingByUri,
                    onTrackAdded = onTrackAdded,
                    depth = 0
                )
            } catch (e: Exception) {
                DiagnosticLog.e(TAG, "Failed to scan folder ${folder.displayName}", e)
            }
        }

        // Incluir también archivos descargados en el directorio interno KAIRO_Downloads (Android 8-16)
        runCatching {
            val dlDir = File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC), "KAIRO_Downloads")
            if (dlDir.isDirectory) {
                dlDir.listFiles()?.forEach { f ->
                    if (!f.isFile || f.length() <= 256L) return@forEach
                    val ext = f.extension.lowercase()
                    if (ext !in AUDIO_EXTENSIONS) return@forEach
                    val uri = Uri.fromFile(f)
                    val cached = existingByUri[uri.toString()]
                    if (!cached.isNullOrEmpty()) {
                        cached.forEach { t -> if (seenIds.add(t.id)) result.add(t) }
                    } else {
                        val tid = "dl_${uri.toString().hashCode().toUInt().toString(16)}"
                        if (seenIds.add(tid)) {
                            val base = f.nameWithoutExtension
                            val parts = base.split(" - ", limit = 2)
                            val artist = if (parts.size == 2) parts[0].trim() else "Unknown Artist"
                            val title = if (parts.size == 2) parts[1].trim() else base
                            val badge = when (ext) {
                                "dsf", "dff", "iso" -> AudioQualityBadge.DSD
                                "flac", "wav" -> AudioQualityBadge.SQ
                                else -> AudioQualityBadge.STD
                            }
                            result.add(
                                LibraryTrack(
                                    id = tid,
                                    uri = uri,
                                    folderName = "KAIRO_Downloads",
                                    displayName = f.name,
                                    title = title,
                                    artist = artist,
                                    album = "KAIRO Downloads",
                                    extension = ext,
                                    badge = badge
                                )
                            )
                        }
                    }
                }
            }
        }

        DiagnosticLog.i(TAG, "Library scan complete: ${result.size} audio file(s) across ${folders.size} folder(s)")
        val sorted = result.sortedWith(
            compareBy<LibraryTrack> { it.artist.lowercase() }
                .thenBy { it.album.lowercase() }
                .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )
        saveCachedTracks(sorted)
        prefs.edit().putBoolean(KEY_HAS_SCANNED_ONCE, true).apply()
        missingArtworkIds.clear()
        sorted
    }

    private fun scanDirectoryRecursive(
        treeUri: Uri,
        parentDocId: String,
        folderName: String,
        out: MutableList<LibraryTrack>,
        seenIds: MutableSet<String>,
        existingByUri: Map<String, List<LibraryTrack>>,
        onTrackAdded: () -> Unit,
        depth: Int
    ) {
        if (depth > 8) return // Protección contra bucles de symlinks

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        val subDirs = mutableListOf<Pair<String, String>>()
        val audioEntries = mutableListOf<Pair<String, String>>() // docId -> displayName
        var folderCoverUri: Uri? = null

        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (!name.startsWith(".")) {
                            subDirs.add(docId to name)
                        }
                    } else {
                        val lower = name.lowercase()
                        if (folderCoverUri == null && lower in COVER_NAMES) {
                            folderCoverUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        } else {
                            val ext = lower.substringAfterLast('.', "")
                            if (ext in AUDIO_EXTENSIONS) {
                                audioEntries.add(docId to name)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "Skipping unreadable dir $folderName: ${e.message}")
            return
        }

        for ((docId, name) in audioEntries) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val uriKey = docUri.toString()
            val ext = name.substringAfterLast('.', "").lowercase()
            val cachedList = existingByUri[uriKey]

            if (ext == "iso") {
                val tracksForIso = if (!cachedList.isNullOrEmpty() && cachedList.first().sacdTrackIndex >= 0) {
                    cachedList.map { c ->
                        if (c.coverFileUri != folderCoverUri && folderCoverUri != null) {
                            c.copy(coverFileUri = folderCoverUri)
                        } else c
                    }
                } else {
                    expandSacdIsoUri(
                        uri = docUri,
                        displayName = name,
                        folderName = folderName,
                        coverFileUri = folderCoverUri
                    )
                }
                for (tr in tracksForIso) {
                    if (seenIds.add(tr.id)) {
                        out.add(tr)
                        onTrackAdded()
                    }
                }
                continue
            }

            if (!seenIds.add(uriKey)) continue

            val cached = cachedList?.firstOrNull()
            val track = if (cached != null) {
                var updated = if (cached.coverFileUri != folderCoverUri && folderCoverUri != null) {
                    cached.copy(coverFileUri = folderCoverUri)
                } else {
                    cached
                }
                if (updated.genre.isBlank() && !updated.isDsdOrIso) {
                    val quickGenre = extractQuickGenre(docUri)
                    if (quickGenre.isNotBlank()) {
                        updated = updated.copy(genre = quickGenre)
                    }
                }
                updated
            } else {
                buildTrackWithQuickMetadata(
                    uri = docUri,
                    displayName = name,
                    folderName = folderName,
                    ext = ext,
                    coverFileUri = folderCoverUri
                )
            }
            out.add(track)
            onTrackAdded()
        }

        for ((subId, subName) in subDirs) {
            scanDirectoryRecursive(treeUri, subId, subName, out, seenIds, existingByUri, onTrackAdded, depth + 1)
        }
    }

    /**
     * Expande una imagen SACD (.iso) en sus pistas individuales leyendo el TOC en C++.
     * Si no es un SACD válido o falla la apertura, devuelve una sola pista fallback.
     */
    fun expandSacdIsoUri(
        uri: Uri,
        displayName: String,
        folderName: String,
        coverFileUri: Uri?
    ): List<LibraryTrack> {
        val baseName = displayName.substringBeforeLast('.')
        try {
            val json = context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                NativeUsbBridge.probeSacdIso(pfd.fd)
            }
            if (!json.isNullOrBlank()) {
                val root = JSONObject(json)
                val albumTitle = root.optString("albumTitle").trim().ifBlank { baseName }
                val albumArtist = root.optString("albumArtist").trim().ifBlank { folderName }
                val arr = root.optJSONArray("tracks")
                if (arr != null && arr.length() > 0) {
                    val expanded = ArrayList<LibraryTrack>(arr.length())
                    for (i in 0 until arr.length()) {
                        val t = arr.optJSONObject(i) ?: continue
                        val trIdx = t.optInt("index", i)
                        val trNum = t.optInt("number", i + 1)
                        val trTitle = t.optString("title").trim().ifBlank { "Track ${trNum.toString().padStart(2, '0')}" }
                        val trPerf = t.optString("performer").trim().ifBlank { albumArtist }
                        val durMs = (t.optDouble("durationSeconds", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                        expanded.add(
                            LibraryTrack(
                                id = "${uri}#sacd_$trIdx",
                                uri = uri,
                                folderName = folderName,
                                displayName = displayName,
                                title = trTitle,
                                artist = trPerf,
                                album = albumTitle,
                                genre = "DSD / SACD",
                                extension = "iso",
                                sampleRate = 2_822_400,
                                durationMs = durMs,
                                badge = AudioQualityBadge.DSD,
                                coverFileUri = coverFileUri,
                                sacdTrackIndex = trIdx,
                                trackNumber = trNum
                            )
                        )
                    }
                    if (expanded.isNotEmpty()) {
                        DiagnosticLog.i(TAG, "Expanded SACD ISO '$displayName' into ${expanded.size} track(s)")
                        return expanded
                    }
                }
            }
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "Failed to expand SACD ISO '$displayName': ${e.message}")
        }
        return listOf(
            buildTrackWithQuickMetadata(
                uri = uri,
                displayName = displayName,
                folderName = folderName,
                ext = "iso",
                coverFileUri = coverFileUri
            )
        )
    }

    private fun buildTrackWithQuickMetadata(
        uri: Uri,
        displayName: String,
        folderName: String,
        ext: String,
        coverFileUri: Uri?
    ): LibraryTrack {
        val baseName = displayName.substringBeforeLast('.')
        var title = baseName
        var artist = folderName
        var album = folderName
        var genre = ""
        var composer = ""
        var durationMs = 0L
        var sampleRate = 0

        val isDsdOrIso = (ext == "dsf" || ext == "dff" || ext == "iso")

        if (!isDsdOrIso) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }?.let { title = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }?.let { artist = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.takeIf { it.isNotBlank() }?.let { album = it }
                genre = cleanGenreTag(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                )
                composer = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
                    ?.trim().orEmpty()
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull() ?: 0
            } catch (_: Exception) {
                // Fallback limpio al nombre del archivo
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        } else {
            genre = "DSD / SACD"
        }

        val badge = when {
            isDsdOrIso -> AudioQualityBadge.DSD
            sampleRate >= 88200 -> AudioQualityBadge.HR
            ext == "flac" || ext == "wav" -> AudioQualityBadge.SQ
            else -> AudioQualityBadge.STD
        }

        return LibraryTrack(
            id = uri.toString(),
            uri = uri,
            folderName = folderName,
            displayName = displayName,
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            composer = composer,
            extension = ext,
            sampleRate = sampleRate,
            durationMs = durationMs,
            badge = badge,
            coverFileUri = coverFileUri
        )
    }

    private fun extractQuickGenre(uri: Uri): String {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            cleanGenreTag(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE))
        } catch (_: Exception) {
            ""
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun cleanGenreTag(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        // Limpiar códigos ID3v1 numéricos tipo "(17)" o "17"
        val stripped = trimmed.replace(Regex("""^\(\d+\)\s*"""), "").trim()
        if (stripped.all { it.isDigit() }) return ""
        return stripped.split(';', '/', ',').firstOrNull()?.trim().orEmpty()
    }

    /**
     * Carga (o devuelve de caché LRU / caché en disco) la portada de una pista escalada a `maxSizePx`.
     */
    suspend fun loadArtwork(track: LibraryTrack, maxSizePx: Int = 512): Bitmap? {
        val artKey = artworkKeyFor(track)
        val cacheKey = "$artKey@$maxSizePx"
        getCachedArtwork(artKey, maxSizePx)?.let { return it }
        if (missingArtworkIds.contains(artKey)) return null

        return artworkSemaphore.withPermit {
            getCachedArtwork(artKey, maxSizePx)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                var bmp: Bitmap? = null

                // 0. Caché rápida de thumbnails en disco (<= 256px) para evitar MediaMetadataRetriever en SAF
                if (maxSizePx <= 256) {
                    val f = diskThumbFile(artKey)
                    if (f.exists() && f.length() > 0L) {
                        bmp = runCatching {
                            BitmapFactory.decodeFile(
                                f.absolutePath,
                                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
                            )
                        }.getOrNull()
                    }
                }

                // 1. Portada embebida (FLAC / MP3 / M4A / WAV)
                if (bmp == null && !track.isDsdOrIso) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, track.uri)
                        val artBytes = retriever.embeddedPicture
                        if (artBytes != null && artBytes.isNotEmpty()) {
                            bmp = decodeSampledBitmap(artBytes, maxSizePx)
                        }
                    } catch (_: Exception) {
                    } finally {
                        try {
                            retriever.release()
                        } catch (_: Exception) {
                        }
                    }
                }

                // 2. Fallback: archivo cover.jpg / folder.jpg en la misma carpeta
                if (bmp == null && track.coverFileUri != null) {
                    bmp = decodeSampledUri(track.coverFileUri, maxSizePx)
                }

                if (bmp != null) {
                    artworkCache.put(cacheKey, bmp)
                    if (maxSizePx <= 256) {
                        val f = diskThumbFile(artKey)
                        if (!f.exists()) {
                            runCatching {
                                f.outputStream().use { out ->
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
                                }
                            }
                        }
                    }
                } else {
                    missingArtworkIds.add(artKey)
                }
                bmp
            }
        }
    }

    private fun decodeSampledUri(uri: Uri, reqSize: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var inSample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / (inSample * 2) >= reqSize) {
                inSample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = inSample
                inPreferredConfig = if (reqSize >= 600) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, opts)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var inSample = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim / (inSample * 2) >= reqSize) {
            inSample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = inSample
            inPreferredConfig = if (reqSize >= 600) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun folderLabelFromTreeUri(treeUri: Uri): String {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            docId.substringAfterLast(':').ifBlank { docId }
        } catch (_: Exception) {
            treeUri.lastPathSegment ?: "Music Folder"
        }
    }
}
