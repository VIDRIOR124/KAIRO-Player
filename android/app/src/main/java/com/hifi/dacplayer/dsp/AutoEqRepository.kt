package com.hifi.dacplayer.dsp

import android.content.Context
import com.hifi.dacplayer.audio.EqBand
import com.hifi.dacplayer.audio.EqFilterType
import com.hifi.dacplayer.audio.EqState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AutoEqSearchResult(
    val id: String,
    val name: String,
    val source: String,
    val rawUrl: String = "",
    val isOffline: Boolean = false,
    val preset: EqState? = null
)

/**
 * Buscador oficial AutoEQ (jaakkopasanen/AutoEq en GitHub + catálogo curado offline)
 * + Parser universal ParametricEQ.txt (AutoEQ / squig.link).
 */
class AutoEqRepository(private val context: Context) {

    private var cachedOnlineIndex: List<AutoEqSearchResult>? = null

    private val offlineCatalog: List<AutoEqSearchResult> by lazy {
        listOf(
            offline("off_hd600", "Sennheiser HD 600", "oratory1990 (Harman)",
                "Preamp: -5.6 dB\nFilter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.71\nFilter 2: ON PK Fc 210 Hz Gain -1.2 dB Q 1.40\nFilter 3: ON PK Fc 1150 Hz Gain -1.0 dB Q 1.80\nFilter 4: ON PK Fc 3200 Hz Gain -2.2 dB Q 2.50\nFilter 5: ON PK Fc 5400 Hz Gain 1.8 dB Q 3.00\nFilter 6: ON HSC Fc 10000 Hz Gain 1.5 dB Q 0.71"),
            offline("off_hd650", "Sennheiser HD 650 / HD 6XX", "oratory1990 (Harman)",
                "Preamp: -6.2 dB\nFilter 1: ON LSC Fc 105 Hz Gain 6.0 dB Q 0.71\nFilter 2: ON PK Fc 190 Hz Gain -2.0 dB Q 1.20\nFilter 3: ON PK Fc 1100 Hz Gain -0.8 dB Q 2.00\nFilter 4: ON PK Fc 3500 Hz Gain -1.4 dB Q 2.80\nFilter 5: ON PK Fc 6500 Hz Gain 2.4 dB Q 2.50\nFilter 6: ON HSC Fc 10000 Hz Gain 2.2 dB Q 0.71"),
            offline("off_xm5", "Sony WH-1000XM5", "oratory1990 (Harman)",
                "Preamp: -3.2 dB\nFilter 1: ON PK Fc 125 Hz Gain -4.8 dB Q 0.80\nFilter 2: ON PK Fc 280 Hz Gain -2.4 dB Q 1.40\nFilter 3: ON PK Fc 850 Hz Gain 1.6 dB Q 1.50\nFilter 4: ON PK Fc 2600 Hz Gain 3.2 dB Q 1.60\nFilter 5: ON PK Fc 4900 Hz Gain -2.1 dB Q 3.20\nFilter 6: ON HSC Fc 9500 Hz Gain 2.0 dB Q 0.71"),
            offline("off_xm4", "Sony WH-1000XM4", "oratory1990 (Harman)",
                "Preamp: -3.5 dB\nFilter 1: ON PK Fc 110 Hz Gain -5.2 dB Q 0.75\nFilter 2: ON PK Fc 320 Hz Gain -1.8 dB Q 1.50\nFilter 3: ON PK Fc 2700 Hz Gain 3.4 dB Q 1.80\nFilter 4: ON PK Fc 5600 Hz Gain -2.5 dB Q 3.50\nFilter 5: ON HSC Fc 10000 Hz Gain 1.8 dB Q 0.71"),
            offline("off_chu2", "Moondrop Chu II (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -2.6 dB\nFilter 1: ON LSC Fc 80 Hz Gain 1.8 dB Q 0.71\nFilter 2: ON PK Fc 220 Hz Gain -1.4 dB Q 1.40\nFilter 3: ON PK Fc 1600 Hz Gain 1.2 dB Q 1.80\nFilter 4: ON PK Fc 3100 Hz Gain -1.6 dB Q 2.60\nFilter 5: ON PK Fc 5800 Hz Gain -2.2 dB Q 4.00\nFilter 6: ON PK Fc 11500 Hz Gain 2.5 dB Q 2.20"),
            offline("off_blessing3", "Moondrop Blessing 3 (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -4.2 dB\nFilter 1: ON LSC Fc 95 Hz Gain 4.0 dB Q 0.71\nFilter 2: ON PK Fc 260 Hz Gain -1.0 dB Q 1.50\nFilter 3: ON PK Fc 3000 Hz Gain -1.4 dB Q 2.50\nFilter 4: ON PK Fc 6400 Hz Gain -2.2 dB Q 4.20\nFilter 5: ON HSC Fc 11000 Hz Gain 1.5 dB Q 0.71"),
            offline("off_zerored", "Truthear x Crinacle ZERO:RED (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -2.4 dB\nFilter 1: ON LSC Fc 85 Hz Gain 2.2 dB Q 0.71\nFilter 2: ON PK Fc 250 Hz Gain -0.8 dB Q 1.40\nFilter 3: ON PK Fc 2800 Hz Gain 1.2 dB Q 2.20\nFilter 4: ON PK Fc 6200 Hz Gain -1.5 dB Q 3.80\nFilter 5: ON HSC Fc 12000 Hz Gain 1.6 dB Q 0.71"),
            offline("off_hexa", "Truthear HEXA (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -3.8 dB\nFilter 1: ON LSC Fc 105 Hz Gain 3.6 dB Q 0.71\nFilter 2: ON PK Fc 290 Hz Gain -1.1 dB Q 1.50\nFilter 3: ON PK Fc 3200 Hz Gain -0.9 dB Q 2.40\nFilter 4: ON PK Fc 8200 Hz Gain -1.8 dB Q 4.50"),
            offline("off_fh3", "FiiO FH3 (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -3.0 dB\nFilter 1: ON PK Fc 110 Hz Gain -1.8 dB Q 1.00\nFilter 2: ON PK Fc 360 Hz Gain 1.4 dB Q 1.40\nFilter 3: ON PK Fc 1550 Hz Gain -2.4 dB Q 2.40\nFilter 4: ON PK Fc 3200 Hz Gain 2.6 dB Q 1.90\nFilter 5: ON PK Fc 6000 Hz Gain -3.2 dB Q 3.60\nFilter 6: ON HSC Fc 10500 Hz Gain 2.2 dB Q 0.71"),
            offline("off_ft1", "FiiO FT1", "AutoEQ (Harman Over-Ear)",
                "Preamp: -2.8 dB\nFilter 1: ON PK Fc 90 Hz Gain -2.2 dB Q 0.90\nFilter 2: ON PK Fc 240 Hz Gain -1.4 dB Q 1.50\nFilter 3: ON PK Fc 1800 Hz Gain 2.0 dB Q 1.60\nFilter 4: ON PK Fc 4800 Hz Gain -2.6 dB Q 3.40\nFilter 5: ON HSC Fc 10000 Hz Gain 1.5 dB Q 0.71"),
            offline("off_dt770", "Beyerdynamic DT 770 Pro", "oratory1990 (Harman)",
                "Preamp: -4.8 dB\nFilter 1: ON LSC Fc 105 Hz Gain 3.0 dB Q 0.71\nFilter 2: ON PK Fc 210 Hz Gain 3.8 dB Q 2.20\nFilter 3: ON PK Fc 3800 Hz Gain 2.4 dB Q 2.50\nFilter 4: ON PK Fc 6100 Hz Gain -4.5 dB Q 4.00\nFilter 5: ON PK Fc 8400 Hz Gain -5.2 dB Q 4.50\nFilter 6: ON HSC Fc 11000 Hz Gain -2.0 dB Q 0.71"),
            offline("off_sundara", "HiFiMAN Sundara (2020)", "oratory1990 (Harman)",
                "Preamp: -6.0 dB\nFilter 1: ON LSC Fc 105 Hz Gain 5.8 dB Q 0.71\nFilter 2: ON PK Fc 2100 Hz Gain 2.8 dB Q 1.90\nFilter 3: ON PK Fc 4800 Hz Gain -1.8 dB Q 3.50\nFilter 4: ON PK Fc 8600 Hz Gain -2.6 dB Q 4.20"),
            offline("off_app2", "Apple AirPods Pro 2", "oratory1990 (Harman IEM)",
                "Preamp: -2.0 dB\nFilter 1: ON LSC Fc 75 Hz Gain 1.2 dB Q 0.71\nFilter 2: ON PK Fc 220 Hz Gain -1.6 dB Q 1.20\nFilter 3: ON PK Fc 1800 Hz Gain 1.1 dB Q 1.80\nFilter 4: ON PK Fc 5400 Hz Gain -2.0 dB Q 3.50\nFilter 5: ON HSC Fc 10500 Hz Gain 1.8 dB Q 0.71"),
            offline("off_7hz_zero", "7Hz Salnotes Zero (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -3.5 dB\nFilter 1: ON LSC Fc 100 Hz Gain 3.4 dB Q 0.71\nFilter 2: ON PK Fc 280 Hz Gain -0.8 dB Q 1.40\nFilter 3: ON PK Fc 3100 Hz Gain -1.2 dB Q 2.60\nFilter 4: ON PK Fc 11500 Hz Gain -2.8 dB Q 4.50"),
            offline("off_waner", "Tangzu Wan'er S.G (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -2.2 dB\nFilter 1: ON LSC Fc 85 Hz Gain 1.6 dB Q 0.71\nFilter 2: ON PK Fc 240 Hz Gain -1.8 dB Q 1.20\nFilter 3: ON PK Fc 2600 Hz Gain 1.4 dB Q 2.00\nFilter 4: ON PK Fc 7200 Hz Gain -2.0 dB Q 4.00"),
            offline("off_kzzsn", "KZ ZSN Pro / ZSN Pro X (IEM)", "Crinacle (Harman IEM)",
                "Preamp: -2.0 dB\nFilter 1: ON PK Fc 90 Hz Gain -2.8 dB Q 0.90\nFilter 2: ON PK Fc 550 Hz Gain 2.4 dB Q 1.20\nFilter 3: ON PK Fc 2600 Hz Gain -3.8 dB Q 2.20\nFilter 4: ON PK Fc 4800 Hz Gain -4.5 dB Q 3.20\nFilter 5: ON PK Fc 8200 Hz Gain -4.0 dB Q 4.00")
        )
    }

    private fun offline(id: String, name: String, source: String, txt: String): AutoEqSearchResult {
        return AutoEqSearchResult(
            id = id,
            name = name,
            source = source,
            isOffline = true,
            preset = parseParametricEqTxt(txt, "AutoEQ: $name")
        )
    }

    suspend fun search(query: String, limit: Int = 25): List<AutoEqSearchResult> = withContext(Dispatchers.IO) {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return@withContext offlineCatalog

        fun score(item: AutoEqSearchResult): Int {
            val hay = "${item.name} ${item.source}".lowercase()
            if (tokens.any { it !in hay }) return 0
            var sc = tokens.size * 10
            if (item.name.lowercase().startsWith(query.trim().lowercase())) sc += 25
            if ("oratory1990" in item.source.lowercase()) sc += 8
            else if ("crinacle" in item.source.lowercase()) sc += 6
            if (item.isOffline) sc += 5
            return sc
        }

        val combined = mutableListOf<Pair<Int, AutoEqSearchResult>>()
        offlineCatalog.forEach { item ->
            val s = score(item)
            if (s > 0) combined.add(s to item)
        }
        loadOnlineIndex().forEach { item ->
            val s = score(item)
            if (s > 0) combined.add(s to item)
        }
        combined.sortedByDescending { it.first }.map { it.second }.take(limit)
    }

    suspend fun resolveProfile(item: AutoEqSearchResult): EqState? = withContext(Dispatchers.IO) {
        if (item.preset != null) return@withContext item.preset
        if (item.rawUrl.isBlank()) return@withContext null
        val txt = httpGetText(item.rawUrl) ?: return@withContext null
        parseParametricEqTxt(txt, "AutoEQ: ${item.name}")
    }

    private fun loadOnlineIndex(): List<AutoEqSearchResult> {
        cachedOnlineIndex?.let { return it }
        val cacheFile = File(context.cacheDir, "autoeq_index.md")
        val body = if (cacheFile.exists() && cacheFile.length() > 10_000L) {
            runCatching { cacheFile.readText() }.getOrNull()
        } else {
            httpGetText("https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md")?.also {
                if (it.length > 10_000) runCatching { cacheFile.writeText(it) }
            }
        } ?: return emptyList()

        val out = mutableListOf<AutoEqSearchResult>()
        var seq = 0
        body.lineSequence().forEach { line ->
            if (!line.startsWith("- [")) return@forEach
            val b2 = line.indexOf("](")
            val p2 = if (b2 > 3) line.indexOf(')', b2 + 2) else -1
            if (b2 <= 3 || p2 <= b2) return@forEach
            val name = line.substring(3, b2)
            var rel = line.substring(b2 + 2, p2)
            if (rel.startsWith("./")) rel = rel.substring(2)
            val src = line.substringAfter(" by ", "AutoEQ").trim()
            val leaf = rel.substringAfterLast('/')
            val rawUrl = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/$rel/$leaf%20ParametricEQ.txt"
            out.add(AutoEqSearchResult("aeq_${++seq}", name, src, rawUrl, isOffline = false))
        }
        cachedOnlineIndex = out
        return out
    }

    private fun httpGetText(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 8000
            setRequestProperty("User-Agent", "HiFiDACPlayer/2.0")
        }
        try {
            if (conn.responseCode != 200) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    companion object {
        private val fallbackFreqs = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
        private val rxPreamp = Regex("""preamp\s*:\s*([-+]?\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
        private val rxFilter = Regex(
            """filter(?:\s+\d+)?\s*:\s*(on|off)\s+([a-z0-9]+)\s+fc\s+(\d+(?:\.\d+)?)\s*hz(?:\s+gain\s+([-+]?\d+(?:\.\d+)?)\s*db)?(?:\s+q\s+(\d+(?:\.\d+)?))?""",
            RegexOption.IGNORE_CASE
        )

        fun parseParametricEqTxt(text: String, presetName: String): EqState? {
            var preamp = 0.0
            val parsed = mutableListOf<EqBand>()
            text.lineSequence().forEach { line ->
                val pMatch = rxPreamp.find(line)
                if (pMatch != null) {
                    preamp = pMatch.groupValues[1].toDoubleOrNull()?.coerceIn(-24.0, 12.0) ?: 0.0
                    return@forEach
                }
                val fMatch = rxFilter.find(line)
                if (fMatch != null && parsed.size < 10) {
                    val on = fMatch.groupValues[1].equals("on", ignoreCase = true)
                    val typeStr = fMatch.groupValues[2].uppercase()
                    val fc = fMatch.groupValues[3].toDoubleOrNull()?.coerceIn(20.0, 20000.0) ?: 1000.0
                    val gainRaw = fMatch.groupValues[4]
                    val type = when {
                        typeStr.startsWith("LS") -> EqFilterType.LOW_SHELF
                        typeStr.startsWith("HS") -> EqFilterType.HIGH_SHELF
                        typeStr.startsWith("LP") -> EqFilterType.LOW_PASS
                        typeStr.startsWith("HP") -> EqFilterType.HIGH_PASS
                        else -> EqFilterType.PEAK
                    }
                    val isPass = type == EqFilterType.LOW_PASS || type == EqFilterType.HIGH_PASS
                    if (gainRaw.isBlank() && !isPass) return@forEach
                    val gain = gainRaw.toDoubleOrNull()?.coerceIn(-20.0, 20.0) ?: 0.0
                    val q = fMatch.groupValues[5].toDoubleOrNull()?.coerceIn(0.1, 18.0) ?: if (isPass) 0.707 else 1.414
                    parsed.add(EqBand(index = parsed.size, enabled = on, type = type, freqHz = fc, gainDb = gain, q = q))
                }
            }
            if (parsed.isEmpty()) return null
            while (parsed.size < 10) {
                val i = parsed.size
                parsed.add(EqBand(index = i, enabled = false, type = EqFilterType.PEAK, freqHz = fallbackFreqs[i], gainDb = 0.0, q = 1.414))
            }
            return EqState(enabled = true, preampDb = preamp, presetName = presetName, bands = parsed)
        }

        fun exportParametricEqTxt(eq: EqState): String {
            val sb = StringBuilder()
            sb.appendLine("# KODA 64-bit Parametric EQ — ${eq.presetName}")
            sb.appendLine("# Compatible with Equalizer APO, Peace GUI, AutoEQ, squig.link, REW")
            sb.appendLine(String.format(java.util.Locale.US, "Preamp: %.1f dB", eq.preampDb))
            eq.bands.forEachIndexed { idx, b ->
                val stateStr = if (b.enabled) "ON" else "OFF"
                val typeStr = when (b.type) {
                    EqFilterType.PEAK -> "PK"
                    EqFilterType.LOW_SHELF -> "LSC"
                    EqFilterType.HIGH_SHELF -> "HSC"
                    EqFilterType.LOW_PASS -> "LPQ"
                    EqFilterType.HIGH_PASS -> "HPQ"
                }
                if (b.type == EqFilterType.LOW_PASS || b.type == EqFilterType.HIGH_PASS) {
                    sb.appendLine(String.format(java.util.Locale.US, "Filter %d: %s %s Fc %d Hz Q %.2f", idx + 1, stateStr, typeStr, b.freqHz.toInt(), b.q))
                } else {
                    sb.appendLine(String.format(java.util.Locale.US, "Filter %d: %s %s Fc %d Hz Gain %.1f dB Q %.2f", idx + 1, stateStr, typeStr, b.freqHz.toInt(), b.gainDb, b.q))
                }
            }
            return sb.toString()
        }
    }
}
