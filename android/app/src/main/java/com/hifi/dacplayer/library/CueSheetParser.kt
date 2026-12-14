package com.hifi.dacplayer.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

data class CueTrackEntry(
    val trackNumber: Int,
    val title: String,
    val performer: String,
    val startSeconds: Double,
    val durationSeconds: Double
)

data class CueSheetAlbum(
    val cueUri: Uri,
    val audioUri: Uri,
    val albumTitle: String,
    val albumArtist: String,
    val tracks: List<CueTrackEntry>,
    val activeTrackIndex: Int = 0
)

/**
 * Parser estándar de hojas .CUE (Red Book MM:SS:FF a 75 frames/s) sobre Android SAF.
 */
object CueSheetParser {

    fun parse(context: Context, cueUri: Uri, folderUris: List<Uri>): CueSheetAlbum? {
        val text = runCatching {
            context.contentResolver.openInputStream(cueUri)?.bufferedReader(Charsets.UTF_8)?.readText()
        }.getOrNull() ?: return null

        var albumTitle = ""
        var albumArtist = ""
        var audioRef = ""
        val rawTracks = mutableListOf<CueTrackEntry>()
        var inTrack = false
        var tNum = 1
        var tTitle = ""
        var tPerf = ""
        var tStart = 0.0

        fun extractQuoted(line: String): String {
            val q1 = line.indexOf('"')
            if (q1 >= 0) {
                val q2 = line.indexOf('"', q1 + 1)
                if (q2 > q1) return line.substring(q1 + 1, q2)
            }
            return line.substringAfter(' ', "").trim()
        }

        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach
            val up = line.uppercase()
            when {
                up.startsWith("FILE ") -> audioRef = extractQuoted(line)
                up.startsWith("TRACK ") -> {
                    if (inTrack) rawTracks.add(CueTrackEntry(tNum, tTitle, tPerf, tStart, 0.0))
                    inTrack = true
                    tNum = line.substring(6).trim().substringBefore(' ').toIntOrNull() ?: (rawTracks.size + 1)
                    tTitle = ""
                    tPerf = ""
                    tStart = 0.0
                }
                up.startsWith("TITLE ") -> {
                    val v = extractQuoted(line)
                    if (inTrack) tTitle = v else albumTitle = v
                }
                up.startsWith("PERFORMER ") -> {
                    val v = extractQuoted(line)
                    if (inTrack) tPerf = v else albumArtist = v
                }
                inTrack && up.startsWith("INDEX 01 ") -> {
                    val parts = line.substring(9).trim().split(':')
                    if (parts.size == 3) {
                        val mm = parts[0].toIntOrNull() ?: 0
                        val ss = parts[1].toIntOrNull() ?: 0
                        val ff = parts[2].toIntOrNull() ?: 0
                        tStart = mm * 60.0 + ss + (ff / 75.0)
                    }
                }
            }
        }
        if (inTrack) rawTracks.add(CueTrackEntry(tNum, tTitle, tPerf, tStart, 0.0))
        if (rawTracks.isEmpty()) return null

        // Resolver archivo de audio referenciado en las carpetas SAF usando DocumentsContract
        val refLower = audioRef.lowercase()
        val refStem = refLower.substringBeforeLast('.')
        var resolvedAudio: Uri? = null
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        outer@ for (treeUri in folderUris) {
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue
            val stack = ArrayDeque<String>().apply { add(rootDocId) }
            while (stack.isNotEmpty()) {
                val parentDocId = stack.removeFirst()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                runCatching {
                    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        while (cursor.moveToNext()) {
                            val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                            val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                            val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                stack.addLast(docId)
                            } else {
                                val n = name.lowercase()
                                if (n == refLower || (refStem.isNotEmpty() && n.substringBeforeLast('.') == refStem &&
                                        (n.endsWith(".flac") || n.endsWith(".wav") || n.endsWith(".m4a")))) {
                                    resolvedAudio = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                    break
                                }
                            }
                        }
                    }
                }
                if (resolvedAudio != null) break@outer
            }
        }
        val audioUri = resolvedAudio ?: return null

        val finalTracks = rawTracks.mapIndexed { idx, entry ->
            val dur = if (idx + 1 < rawTracks.size) {
                (rawTracks[idx + 1].startSeconds - entry.startSeconds).coerceAtLeast(0.0)
            } else 0.0
            entry.copy(
                title = entry.title.ifBlank { "Track ${entry.trackNumber}" },
                performer = entry.performer.ifBlank { albumArtist.ifBlank { "Unknown Artist" } },
                durationSeconds = dur
            )
        }
        return CueSheetAlbum(
            cueUri = cueUri,
            audioUri = audioUri,
            albumTitle = albumTitle.ifBlank { audioRef.substringBeforeLast('.') },
            albumArtist = albumArtist.ifBlank { "Unknown Artist" },
            tracks = finalTracks
        )
    }
}
