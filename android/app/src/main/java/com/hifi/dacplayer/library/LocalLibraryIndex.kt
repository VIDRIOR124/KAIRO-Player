package com.hifi.dacplayer.library

import java.text.Normalizer
import java.util.Locale

private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
private val LEADING_TRACK_NUM_REGEX = Regex("^\\d{1,3}\\s*[-._)]\\s*")
private val BRACKET_SUFFIX_REGEX = Regex("\\s*[\\[(][^\\])]*[\\])]")
private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]+")
private val MULTI_SPACE_REGEX = Regex("\\s+")

private val GENERIC_ARTISTS = setOf(
    "", "unknown", "unknown artist", "artista desconocido", "various",
    "various artists", "local file", "dsd audio", "internet archive"
)

fun normalizeMusicKey(raw: String): String {
    if (raw.isBlank()) return ""
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
    val noAccents = DIACRITICS_REGEX.replace(decomposed, "")
    return noAccents
        .lowercase(Locale.ROOT)
        .let { LEADING_TRACK_NUM_REGEX.replace(it, "") }
        .let { BRACKET_SUFFIX_REGEX.replace(it, " ") }
        .let { NON_ALNUM_REGEX.replace(it, " ") }
        .let { MULTI_SPACE_REGEX.replace(it, " ") }
        .trim()
}

/**
 * Índice rápido O(1) para detectar si una canción de Telegram, Música Libre,
 * NAS o Repositorios JSON ya existe en las carpetas locales del usuario.
 */
class LocalLibraryIndex(tracks: List<LibraryTrack>) {
    private val byTitleArtist = HashMap<String, LibraryTrack>(tracks.size)
    private val byFileName = HashMap<String, LibraryTrack>(tracks.size)
    private val byTitle = HashMap<String, MutableList<LibraryTrack>>(tracks.size)

    init {
        for (t in tracks) {
            val normTitle = normalizeMusicKey(t.title)
            val normArtist = normalizeMusicKey(t.artist)
            val normFile = normalizeMusicKey(t.displayName.substringBeforeLast('.'))
            if (normTitle.isNotEmpty() && normArtist.isNotEmpty() && normArtist !in GENERIC_ARTISTS) {
                byTitleArtist.putIfAbsent("$normTitle|$normArtist", t)
            }
            if (normFile.length >= 4) {
                byFileName.putIfAbsent(normFile, t)
            }
            if (normTitle.length >= 4) {
                byTitle.getOrPut(normTitle) { mutableListOf() }.add(t)
            }
        }
    }

    fun findMatch(
        title: String,
        artist: String = "",
        fileName: String = ""
    ): LibraryTrack? {
        val normTitle = normalizeMusicKey(title.ifBlank { fileName.substringBeforeLast('.') })
        val normArtist = normalizeMusicKey(artist)
        val normFile = normalizeMusicKey(fileName.substringBeforeLast('.'))

        // 1. Coincidencia exacta título + artista
        if (normTitle.isNotEmpty() && normArtist.isNotEmpty() && normArtist !in GENERIC_ARTISTS) {
            byTitleArtist["$normTitle|$normArtist"]?.let { return it }
        }

        // 2. Coincidencia exacta por nombre de archivo limpio (ignora número de pista/extensión)
        if (normFile.length >= 4) {
            byFileName[normFile]?.let { return it }
        }

        // 3. Coincidencia por título (si artista es genérico/vacío o uno contiene al otro)
        if (normTitle.length >= 4) {
            val candidates = byTitle[normTitle]
            if (!candidates.isNullOrEmpty()) {
                if (normArtist.isEmpty() || normArtist in GENERIC_ARTISTS) {
                    return candidates.first()
                }
                for (c in candidates) {
                    val cArt = normalizeMusicKey(c.artist)
                    if (cArt.isEmpty() || cArt in GENERIC_ARTISTS || cArt.contains(normArtist) || normArtist.contains(cArt)) {
                        return c
                    }
                }
            }
        }
        return null
    }
}
