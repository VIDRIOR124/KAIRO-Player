package com.hifi.dacplayer.ui.theme

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

val KairoSansFont = FontFamily(
    Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_regular, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_bold, FontWeight.Bold)
)

val KairoMonoFont = FontFamily(
    Font(R.font.jetbrains_mono_medium, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_medium, FontWeight.Bold)
)

val KairoTypography = Typography(
    displaySmall = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = KairoSansFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, lineHeight = 16.sp),
    labelMedium = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 13.sp, fontFeatureSettings = "tnum")
)

/**
 * Centralized rounded geometry tokens for KAIRO Player's cohesive minimalist UI.
 */
object KairoRadii {
    val Card = 16.dp
    val Control = 12.dp
    val Artwork = 10.dp
    val Dialog = 20.dp
}

/**
 * Cohesive minimalist dark palette with high contrast (WCAG AA+ / APCA)
 * and a semantic firewall keeping audio LED colors unmistakable.
 */
object HiFiColors {
    // Superficies mate cohesivas
    val Background       = Color(0xFF0D0E11)
    val Surface          = Color(0xFF14161B)
    val SurfaceElevated  = Color(0xFF1C1F26)
    val GlassSurface     = Color(0xF51A1D24)
    val MiniPlayerBg     = Color(0xFF1A1D24)
    val BorderSubtle     = Color(0xFF262A34)
    val BorderStrong     = Color(0xFF353B48)

    // Jerarquía de texto calibrada WCAG AA+ / APCA
    val TextPrimary      = Color(0xFFF1EFEA)
    val TextSecondary    = Color(0xFFB0B4BF)
    val TextMuted        = Color(0xFF8E93A0)

    // Acento base (Signal Orange V2) + tinta oscura obligatoria sobre rellenos claros
    val DefaultAccent    = Color(0xFFF26B3A)
    val AccentOnFill     = Color(0xFF0D0E11)
    @Volatile var dynamicAccentEnabled: Boolean = false
        private set
    private val _dynamicAccent = mutableStateOf(DefaultAccent)
    val AccentNowPlaying: Color
        get() = _dynamicAccent.value

    // Semántica LED de audio audiófilo (zona protegida)
    val AccentBitPerfect = Color(0xFF38C976) // LED Signal-Lock verde (USB Exclusive / Bit-Perfect)
    val AccentDsd        = Color(0xFFE5B546) // Ámbar/Oro Obi (DSD / SACD)
    val AccentPcm        = Color(0xFF5CA8FF) // Azul técnico PCM / DSP
    val BadgeHr          = Color(0xFFE5B546) // Dorado Obi [HR]
    val BadgeSq          = Color(0xFFCF86E6) // Morado Obi [SQ]
    val AccentWarning    = Color(0xFFF26B3A)
    val AccentError      = Color(0xFFC92A2A)

    fun setDynamicAccentEnabled(enabled: Boolean) {
        dynamicAccentEnabled = enabled
        if (!enabled) _dynamicAccent.value = DefaultAccent
    }

    fun resetDynamicAccent() {
        _dynamicAccent.value = DefaultAccent
    }

    /**
     * Extrae el acento solo cuando el usuario activa explícitamente el modo dinámico,
     * con zona de exclusión semántica (nunca verde BP, dorado DSD ni rojo LIVE).
     */
    fun updateDynamicAccentFromBitmap(bmp: Bitmap?) {
        if (!dynamicAccentEnabled) {
            _dynamicAccent.value = DefaultAccent
            return
        }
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
        var bestR = 242
        var bestG = 107
        var bestB = 58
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
        var hue = hsv[0]
        // Cortafuegos semántico: evita rojo LIVE, dorado DSD y verde Bit-Perfect
        hue = when {
            hue >= 345f || hue <= 18f -> 26f
            hue in 38f..64f -> if (hue < 51f) 32f else 72f
            hue in 95f..168f -> if (hue < 132f) 84f else 182f
            else -> hue
        }
        hsv[0] = hue
        hsv[1] = hsv[1].coerceIn(0.45f, 0.72f)
        hsv[2] = hsv[2].coerceIn(0.84f, 0.94f)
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
        onPrimary = HiFiColors.AccentOnFill,
        onSecondary = HiFiColors.AccentOnFill,
        onBackground = HiFiColors.TextPrimary,
        onSurface = HiFiColors.TextPrimary,
        onSurfaceVariant = HiFiColors.TextSecondary,
        error = HiFiColors.AccentError
    )
    MaterialTheme(
        colorScheme = colorScheme,
        typography = KairoTypography,
        content = content
    )
}
