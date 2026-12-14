package com.hifi.dacplayer.ui.theme

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Tactile Neo-Hardware + Collector's Obi Palette (1:1 con Desktop HiFiDACPlayerNative):
 * Chasis anodizado mate, líneas hairline 1dp, LED verde Bit-Perfect y acento dinámico de carátula.
 */
object HiFiColors {
    // Superficies anodizadas mate
    val Background       = Color(0xFF0D0E11) // Chasis aluminio anodizado
    val Surface          = Color(0xFF131417) // Placa frontal mate
    val SurfaceElevated  = Color(0xFF191B1F) // Panel empotrado
    val GlassSurface     = Color(0xF516181D) // Placa hardware mate
    val MiniPlayerBg     = Color(0xFF16181D)
    val BorderSubtle     = Color(0xFF262930) // Hairline 1dp

    // Jerarquía de texto (serigrafía de estudio)
    val TextPrimary      = Color(0xFFF1EFEA)
    val TextSecondary    = Color(0xFF9699A2)
    val TextMuted        = Color(0xFF656973)

    // Acento base (Braun / Teenage Engineering Signal Orange) + estado dinámico reactivo
    val DefaultAccent    = Color(0xFFE65C2E)
    private val _dynamicAccent = mutableStateOf(DefaultAccent)
    val AccentNowPlaying: Color
        get() = _dynamicAccent.value

    // Semántica LED de audio audiófilo
    val AccentBitPerfect = Color(0xFF38C976) // LED Signal-Lock verde (USB Exclusive / Bit-Perfect)
    val AccentDsd        = Color(0xFFE5B546) // Ámbar/Oro Obi (DSD / SACD)
    val AccentPcm        = Color(0xFF4A9EFF) // Azul técnico PCM
    val BadgeHr          = Color(0xFFE5B546) // Dorado Obi [HR]
    val BadgeSq          = Color(0xFFC678DD) // Morado Obi [SQ]
    val AccentWarning    = Color(0xFFE65C2E)
    val AccentError      = Color(0xFFFF453A)

    fun resetDynamicAccent() {
        _dynamicAccent.value = DefaultAccent
    }

    /**
     * Extrae el color de acento vibrante de la carátula (misma lógica HSL que Desktop).
     */
    fun updateDynamicAccentFromBitmap(bmp: Bitmap?) {
        if (bmp == null || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
            _dynamicAccent.value = DefaultAccent
            return
        }
        val scaled = try {
            Bitmap.createScaledBitmap(bmp, 20, 20, true)
        } catch (_: Throwable) {
            _dynamicAccent.value = DefaultAccent
            return
        }
        var bestScore = -1f
        var bestR = 230
        var bestG = 92
        var bestB = 46
        for (y in 0 until scaled.height) {
            for (x in 0 until scaled.width) {
                val px = scaled.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                val lum = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                val sat = if (mx > 0) (mx - mn).toFloat() / mx.toFloat() else 0f
                val score = sat * 1.65f + (1f - abs(lum - 0.50f)) * 0.9f
                if (lum in 0.14f..0.86f && score > bestScore) {
                    bestScore = score
                    bestR = r; bestG = g; bestB = b
                }
            }
        }
        if (scaled !== bmp) scaled.recycle()
        if (bestScore < 0.42f) {
            _dynamicAccent.value = DefaultAccent
            return
        }
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(bestR, bestG, bestB, hsv)
        hsv[1] = hsv[1].coerceIn(0.62f, 0.92f)
        hsv[2] = hsv[2].coerceIn(0.76f, 0.96f)
        _dynamicAccent.value = Color(android.graphics.Color.HSVToColor(hsv))
    }
}

@Composable
fun HiFiDacTheme(content: @Composable () -> Unit) {
    val colorScheme = darkColorScheme(
        primary = HiFiColors.AccentNowPlaying,
        secondary = HiFiColors.AccentDsd,
        tertiary = HiFiColors.AccentPcm,
        background = HiFiColors.Background,
        surface = HiFiColors.Surface,
        surfaceVariant = HiFiColors.SurfaceElevated,
        onPrimary = Color.White,
        onSecondary = Color(0xFF1A1200),
        onBackground = HiFiColors.TextPrimary,
        onSurface = HiFiColors.TextPrimary,
        onSurfaceVariant = HiFiColors.TextSecondary,
        error = HiFiColors.AccentError
    )
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
