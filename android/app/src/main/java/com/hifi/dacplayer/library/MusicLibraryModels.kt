package com.hifi.dacplayer.library

import android.net.Uri

enum class AudioQualityBadge {
    DSD,  // .dsf, .dff, SACD .iso
    HR,   // Hi-Res PCM (>= 88.2 kHz o 24-bit+)
    SQ,   // Standard Lossless (FLAC / WAV 44.1-48 kHz)
    STD   // Lossy (MP3, AAC, OGG)
}

data class SavedFolder(
    val treeUri: Uri,
    val displayName: String
)

data class LibraryTrack(
    val id: String,
    val uri: Uri,
    val folderName: String,
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String = "",
    val composer: String = "",
    val extension: String,
    val sampleRate: Int = 0,
    val durationMs: Long = 0L,
    val badge: AudioQualityBadge = AudioQualityBadge.STD,
    val coverFileUri: Uri? = null,
    val sacdTrackIndex: Int = -1,
    val trackNumber: Int = 0
) {
    val isDsdOrIso: Boolean
        get() = extension == "dsf" || extension == "dff" || extension == "iso"
}

enum class RepeatMode {
    OFF, ALL, ONE
}

enum class ShuffleMode {
    OFF, NORMAL, SMART
}

data class UserPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList()
)

data class TrackPlayStats(
    val playCount: Int = 0,
    val lastPlayedAtMs: Long = 0L
)
