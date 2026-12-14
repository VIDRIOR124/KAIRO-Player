package com.hifi.dacplayer.audio

import android.content.Context
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class EqFilterType(val code: Int, val shortLabel: String, val fullName: String) {
    PEAK(0, "PK", "Peaking"),
    LOW_SHELF(1, "LS", "Low Shelf"),
    HIGH_SHELF(2, "HS", "High Shelf"),
    LOW_PASS(3, "LP", "Low Pass"),
    HIGH_PASS(4, "HP", "High Pass");

    companion object {
        fun fromCode(code: Int): EqFilterType = entries.firstOrNull { it.code == code } ?: PEAK
    }
}

data class EqBand(
    val index: Int,
    val enabled: Boolean = true,
    val type: EqFilterType = EqFilterType.PEAK,
    val freqHz: Double = 1000.0,
    val gainDb: Double = 0.0,
    val q: Double = 1.414
)

data class EqState(
    val enabled: Boolean = false, // false = Bit-Perfect Bypass
    val preampDb: Double = 0.0,
    val presetName: String = "Flat (Bypass)",
    val bands: List<EqBand> = defaultEqBands()
) {
    fun applyToNativeEngine() {
        NativeUsbBridge.configureEq(
            enabled = enabled,
            preampDb = preampDb,
            bandTypes = bands.map { it.type.code }.toIntArray(),
            bandFreqs = bands.map { it.freqHz }.toDoubleArray(),
            bandGains = bands.map { it.gainDb }.toDoubleArray(),
            bandQs = bands.map { it.q }.toDoubleArray(),
            bandEnabled = bands.map { it.enabled }.toBooleanArray()
        )
    }

    /**
     * Evalúa la curva combinada de respuesta en frecuencia |H(e^jw)| en dB
     * sobre 48 kHz de referencia para dibujar la gráfica tipo Neutron Player.
     */
    fun computeCombinedMagnitudeDb(freqHz: Double, sampleRate: Double = 48000.0): Double {
        var totalDb = preampDb
        if (!enabled) return 0.0

        val w = (2.0 * PI * freqHz) / sampleRate
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)

        for (band in bands) {
            if (!band.enabled) continue
            if ((band.type == EqFilterType.PEAK ||
                    band.type == EqFilterType.LOW_SHELF ||
                    band.type == EqFilterType.HIGH_SHELF) && abs(band.gainDb) < 0.02
            ) continue

            val f0 = band.freqHz.coerceIn(10.0, sampleRate * 0.49)
            val q = band.q.coerceIn(0.1, 20.0)
            val gain = band.gainDb.coerceIn(-24.0, 24.0)

            val w0 = (2.0 * PI * f0) / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val a = 10.0.pow(gain / 40.0)

            var b0 = 1.0
            var b1 = 0.0
            var b2 = 0.0
            var a0 = 1.0
            var a1 = 0.0
            var a2 = 0.0

            when (band.type) {
                EqFilterType.PEAK -> {
                    b0 = 1.0 + alpha * a; b1 = -2.0 * cosW0; b2 = 1.0 - alpha * a
                    a0 = 1.0 + alpha / a; a1 = -2.0 * cosW0; a2 = 1.0 - alpha / a
                }
                EqFilterType.LOW_SHELF -> {
                    val t = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + t)
                    b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - t)
                    a0 = (a + 1.0) + (a - 1.0) * cosW0 + t
                    a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                    a2 = (a + 1.0) + (a - 1.0) * cosW0 - t
                }
                EqFilterType.HIGH_SHELF -> {
                    val t = 2.0 * sqrt(a) * alpha
                    b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + t)
                    b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                    b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - t)
                    a0 = (a + 1.0) - (a - 1.0) * cosW0 + t
                    a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                    a2 = (a + 1.0) - (a - 1.0) * cosW0 - t
                }
                EqFilterType.LOW_PASS -> {
                    b0 = (1.0 - cosW0) * 0.5; b1 = 1.0 - cosW0; b2 = b0
                    a0 = 1.0 + alpha; a1 = -2.0 * cosW0; a2 = 1.0 - alpha
                }
                EqFilterType.HIGH_PASS -> {
                    b0 = (1.0 + cosW0) * 0.5; b1 = -(1.0 + cosW0); b2 = b0
                    a0 = 1.0 + alpha; a1 = -2.0 * cosW0; a2 = 1.0 - alpha
                }
            }

            if (abs(a0) < 1e-18) continue
            val nb0 = b0 / a0; val nb1 = b1 / a0; val nb2 = b2 / a0
            val na1 = a1 / a0; val na2 = a2 / a0

            // H(e^jw) = (b0 + b1*e^-jw + b2*e^-j2w) / (1 + a1*e^-jw + a2*e^-j2w)
            val numRe = nb0 + nb1 * cosW + nb2 * cos2W
            val numIm = -(nb1 * sinW + nb2 * sin2W)
            val denRe = 1.0 + na1 * cosW + na2 * cos2W
            val denIm = -(na1 * sinW + na2 * sin2W)

            val magSq = (numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm).coerceAtLeast(1e-24)
            totalDb += 10.0 * log10(magSq.coerceAtLeast(1e-12))
        }
        return totalDb
    }
}

fun defaultEqBands(): List<EqBand> {
    val freqs = listOf(31.5, 63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    return freqs.mapIndexed { idx, f ->
        val type = when (idx) {
            0 -> EqFilterType.LOW_SHELF
            freqs.lastIndex -> EqFilterType.HIGH_SHELF
            else -> EqFilterType.PEAK
        }
        EqBand(
            index = idx,
            enabled = true,
            type = type,
            freqHz = f,
            gainDb = 0.0,
            q = if (type == EqFilterType.PEAK) 1.414 else 0.707
        )
    }
}

object EqPresets {
    val all: List<Pair<String, EqState>> = listOf(
        "Flat (Bypass)" to EqState(enabled = false, preampDb = 0.0, presetName = "Flat (Bypass)", bands = defaultEqBands()),
        "Harman IEM" to makePreset("Harman IEM", -3.0, listOf(
            EqBand(0, true, EqFilterType.LOW_SHELF, 85.0, 3.5, 0.71),
            EqBand(1, true, EqFilterType.PEAK, 220.0, -1.8, 1.1),
            EqBand(2, true, EqFilterType.PEAK, 650.0, 0.0, 1.4),
            EqBand(3, true, EqFilterType.PEAK, 1500.0, 1.2, 1.3),
            EqBand(4, true, EqFilterType.PEAK, 3200.0, 2.8, 1.6),
            EqBand(5, true, EqFilterType.PEAK, 5500.0, -1.5, 2.5),
            EqBand(6, true, EqFilterType.PEAK, 8200.0, 1.0, 2.0),
            EqBand(7, true, EqFilterType.HIGH_SHELF, 12000.0, 1.8, 0.71),
            EqBand(8, false, EqFilterType.PEAK, 4000.0, 0.0, 1.4),
            EqBand(9, false, EqFilterType.PEAK, 16000.0, 0.0, 1.4)
        )),
        "Sub-Bass Punch" to makePreset("Sub-Bass Punch", -4.5, listOf(
            EqBand(0, true, EqFilterType.LOW_SHELF, 65.0, 4.5, 0.75),
            EqBand(1, true, EqFilterType.PEAK, 110.0, 2.0, 1.2),
            EqBand(2, true, EqFilterType.PEAK, 260.0, -1.5, 1.4),
            EqBand(3, true, EqFilterType.PEAK, 1000.0, 0.0, 1.4),
            EqBand(4, true, EqFilterType.PEAK, 3000.0, 1.2, 1.5),
            EqBand(5, true, EqFilterType.HIGH_SHELF, 10000.0, 1.5, 0.71),
            EqBand(6, false, EqFilterType.PEAK, 2000.0, 0.0, 1.4),
            EqBand(7, false, EqFilterType.PEAK, 4000.0, 0.0, 1.4),
            EqBand(8, false, EqFilterType.PEAK, 8000.0, 0.0, 1.4),
            EqBand(9, false, EqFilterType.PEAK, 16000.0, 0.0, 1.4)
        )),
        "Vocal Clarity" to makePreset("Vocal Clarity", -2.5, listOf(
            EqBand(0, true, EqFilterType.LOW_SHELF, 90.0, -1.0, 0.71),
            EqBand(1, true, EqFilterType.PEAK, 280.0, -1.5, 1.3),
            EqBand(2, true, EqFilterType.PEAK, 1400.0, 2.2, 1.2),
            EqBand(3, true, EqFilterType.PEAK, 3200.0, 2.5, 1.5),
            EqBand(4, true, EqFilterType.PEAK, 6800.0, -1.2, 2.4),
            EqBand(5, true, EqFilterType.HIGH_SHELF, 11000.0, 1.8, 0.71),
            EqBand(6, false, EqFilterType.PEAK, 2000.0, 0.0, 1.4),
            EqBand(7, false, EqFilterType.PEAK, 4000.0, 0.0, 1.4),
            EqBand(8, false, EqFilterType.PEAK, 8000.0, 0.0, 1.4),
            EqBand(9, false, EqFilterType.PEAK, 16000.0, 0.0, 1.4)
        )),
        "Warm Analog" to makePreset("Warm Analog", -2.0, listOf(
            EqBand(0, true, EqFilterType.LOW_SHELF, 110.0, 2.0, 0.65),
            EqBand(1, true, EqFilterType.PEAK, 320.0, 1.2, 1.0),
            EqBand(2, true, EqFilterType.PEAK, 2500.0, -1.0, 1.4),
            EqBand(3, true, EqFilterType.HIGH_SHELF, 8500.0, -2.2, 0.71),
            EqBand(4, false, EqFilterType.PEAK, 500.0, 0.0, 1.4),
            EqBand(5, false, EqFilterType.PEAK, 1000.0, 0.0, 1.4),
            EqBand(6, false, EqFilterType.PEAK, 2000.0, 0.0, 1.4),
            EqBand(7, false, EqFilterType.PEAK, 4000.0, 0.0, 1.4),
            EqBand(8, false, EqFilterType.PEAK, 8000.0, 0.0, 1.4),
            EqBand(9, false, EqFilterType.PEAK, 16000.0, 0.0, 1.4)
        ))
    )

    private fun makePreset(name: String, preampDb: Double, bands: List<EqBand>): EqState {
        return EqState(enabled = true, preampDb = preampDb, presetName = name, bands = bands)
    }
}

class EqPreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences("hifi_eq_prefs", Context.MODE_PRIVATE)

    fun load(): EqState {
        val raw = prefs.getString("eq_state_json", null) ?: return EqState()
        return try {
            val root = JSONObject(raw)
            val arr = root.getJSONArray("bands")
            val bands = (0 until 10).map { i ->
                val b = arr.getJSONObject(i)
                EqBand(
                    index = i,
                    enabled = b.optBoolean("enabled", true),
                    type = EqFilterType.fromCode(b.optInt("type", 0)),
                    freqHz = b.optDouble("freqHz", 1000.0),
                    gainDb = b.optDouble("gainDb", 0.0),
                    q = b.optDouble("q", 1.414)
                )
            }
            EqState(
                enabled = root.optBoolean("enabled", false),
                preampDb = root.optDouble("preampDb", 0.0),
                presetName = root.optString("presetName", "Custom"),
                bands = bands
            )
        } catch (_: Exception) {
            EqState()
        }
    }

    fun save(state: EqState) {
        val arr = JSONArray()
        for (b in state.bands) {
            arr.put(
                JSONObject().apply {
                    put("enabled", b.enabled)
                    put("type", b.type.code)
                    put("freqHz", b.freqHz)
                    put("gainDb", b.gainDb)
                    put("q", b.q)
                }
            )
        }
        val root = JSONObject().apply {
            put("enabled", state.enabled)
            put("preampDb", state.preampDb)
            put("presetName", state.presetName)
            put("bands", arr)
        }
        prefs.edit().putString("eq_state_json", root.toString()).apply()
    }
}

fun freqToLogFraction(freqHz: Double): Float {
    val minLog = ln(20.0)
    val maxLog = ln(20000.0)
    return ((ln(freqHz.coerceIn(20.0, 20000.0)) - minLog) / (maxLog - minLog)).toFloat()
}

fun logFractionToFreq(fraction: Float): Double {
    val minLog = ln(20.0)
    val maxLog = ln(20000.0)
    return kotlin.math.exp(minLog + fraction.coerceIn(0f, 1f) * (maxLog - minLog))
}
