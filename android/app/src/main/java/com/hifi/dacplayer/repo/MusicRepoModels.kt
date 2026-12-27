package com.hifi.dacplayer.repo

import com.hifi.dacplayer.library.AudioQualityBadge

/**
 * Repositorio remoto configurado por el usuario mediante URL (estilo Mornye registry.json).
 */
data class MusicRepository(
    val url: String,
    val name: String,
    val description: String = "",
    val enabled: Boolean = true,
    val trackCount: Int = 0,
    val lastError: String? = null
)

/**
 * Pista disponible en un repositorio JSON remoto lista para descargar a la biblioteca local.
 */
data class RemoteTrack(
    val id: String,
    val repoUrl: String,
    val repoName: String,
    val title: String,
    val artist: String,
    val album: String,
    val format: String,       // "FLAC", "WAV", "DSF", "DFF", "ISO", "MP3"
    val sampleRate: Int,
    val bitDepth: Int,
    val downloadUrl: String,
    val fileName: String,
    val lyricsUrl: String? = null,
    val authHeader: String? = null,
    val coverUrl: String? = null
) {
    val badge: AudioQualityBadge
        get() {
            val f = format.uppercase()
            return when {
                f == "DSF" || f == "DFF" || f == "DSD" || f == "ISO" -> AudioQualityBadge.DSD
                sampleRate >= 88200 || bitDepth >= 24 -> AudioQualityBadge.HR
                f == "FLAC" || f == "WAV" -> AudioQualityBadge.SQ
                else -> AudioQualityBadge.STD
            }
        }
}

enum class DownloadStatus {
    IDLE, DOWNLOADING, COMPLETED, FAILED
}

data class TrackDownloadState(
    val trackId: String,
    val status: DownloadStatus = DownloadStatus.IDLE,
    val progress: Float = 0f,
    val error: String? = null
)
