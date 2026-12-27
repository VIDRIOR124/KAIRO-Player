package com.hifi.dacplayer.ui.theme

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
 * Full persisted design configuration for the live Android Design Studio.
 */
data class KairoDesignConfig(
    val presetId: String = "expressive",
    val surfaceTheme: String = "obsidian",          // obsidian | amoled | graphite | midnight
    val accentArgb: Long = 0xFFF26B3AL,
    val cornerRadiusDp: Float = 16f,                // 2f..24f
    val borderStrength: String = "subtle",          // none | subtle | strong
    val navBarStyle: String = "capsule",            // capsule | docked | minimal
    val navLabelMode: String = "active_only",       // active_only | always | icons_only
    val hideChromeOnScroll: Boolean = true,
    val hideBottomBarOnScroll: Boolean = true,
    val miniShowPrevNext: Boolean = true,
    val miniShowSeekbar: Boolean = true,
    val miniShowQueue: Boolean = true,
    val npArtworkStyle: String = "rounded",         // rounded | square | glow
    val npPlayStyle: String = "morphing_pill",      // morphing_pill | circle | minimal_icon
    val npBlurIntensity: Float = 0.85f,             // 0f..1f
    val listDensity: String = "comfortable",        // compact | comfortable | spacious
    val showQualityBadges: Boolean = true,
    val showPlayingEqBars: Boolean = true,
    val animationsMode: String = "expressive"       // expressive | subtle | reduced
) {
    val accentColor: Color get() = Color(accentArgb.toInt())
    val onAccentColor: Color get() = if (accentColor.luminance() > 0.32f) Color(0xFF0D0E11) else Color(0xFFF8F8FA)
}

object KairoDesignStore {
    private const val PREFS = "kairo_design_prefs"
    var config by mutableStateOf(KairoDesignConfig())
        private set

    fun init(context: Context) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        config = KairoDesignConfig(
            presetId = sp.getString("preset_id", "expressive") ?: "expressive",
            surfaceTheme = sp.getString("surface_theme", "obsidian") ?: "obsidian",
            accentArgb = sp.getLong("accent_argb", 0xFFF26B3AL),
            cornerRadiusDp = sp.getFloat("corner_radius_dp", 16f).coerceIn(2f, 24f),
            borderStrength = sp.getString("border_strength", "subtle") ?: "subtle",
            navBarStyle = sp.getString("nav_bar_style", "capsule") ?: "capsule",
            navLabelMode = sp.getString("nav_label_mode", "active_only") ?: "active_only",
            hideChromeOnScroll = sp.getBoolean("hide_chrome_on_scroll", true),
            hideBottomBarOnScroll = sp.getBoolean("hide_bottom_bar_on_scroll", true),
            miniShowPrevNext = sp.getBoolean("mini_show_prev_next", true),
            miniShowSeekbar = sp.getBoolean("mini_show_seekbar", true),
            miniShowQueue = sp.getBoolean("mini_show_queue", true),
            npArtworkStyle = sp.getString("np_artwork_style", "rounded") ?: "rounded",
            npPlayStyle = sp.getString("np_play_style", "morphing_pill") ?: "morphing_pill",
            npBlurIntensity = sp.getFloat("np_blur_intensity", 0.85f).coerceIn(0f, 1f),
            listDensity = sp.getString("list_density", "comfortable") ?: "comfortable",
            showQualityBadges = sp.getBoolean("show_quality_badges", true),
            showPlayingEqBars = sp.getBoolean("show_playing_eq_bars", true),
            animationsMode = sp.getString("animations_mode", "expressive") ?: "expressive"
        )
    }

    fun update(context: Context, transform: (KairoDesignConfig) -> KairoDesignConfig) {
        val next = transform(config).let {
            it.copy(
                cornerRadiusDp = it.cornerRadiusDp.coerceIn(2f, 24f),
                npBlurIntensity = it.npBlurIntensity.coerceIn(0f, 1f)
            )
        }
        config = next
        persist(context, next)
    }

    fun applyPreset(context: Context, presetId: String) {
        val cur = config
        val next = when (presetId) {
            "amoled" -> cur.copy(
                presetId = "amoled",
                surfaceTheme = "amoled",
                accentArgb = 0xFFFFFFFFL,
                cornerRadiusDp = 18f,
                borderStrength = "subtle",
                navBarStyle = "capsule",
                navLabelMode = "active_only",
                npArtworkStyle = "rounded",
                npPlayStyle = "morphing_pill",
                animationsMode = "expressive"
            )
            "braun" -> cur.copy(
                presetId = "braun",
                surfaceTheme = "graphite",
                accentArgb = 0xFFE65C2EL,
                cornerRadiusDp = 4f,
                borderStrength = "strong",
                navBarStyle = "docked",
                navLabelMode = "always",
                npArtworkStyle = "square",
                npPlayStyle = "circle",
                animationsMode = "subtle"
            )
            "ocean" -> cur.copy(
                presetId = "ocean",
                surfaceTheme = "midnight",
                accentArgb = 0xFF56B4FFL,
                cornerRadiusDp = 18f,
                borderStrength = "subtle",
                navBarStyle = "capsule",
                navLabelMode = "active_only",
                npArtworkStyle = "glow",
                npPlayStyle = "morphing_pill",
                animationsMode = "expressive"
            )
            "velvet" -> cur.copy(
                presetId = "velvet",
                surfaceTheme = "obsidian",
                accentArgb = 0xFFFF8AB8L,
                cornerRadiusDp = 22f,
                borderStrength = "none",
                navBarStyle = "capsule",
                navLabelMode = "active_only",
                npArtworkStyle = "glow",
                npPlayStyle = "morphing_pill",
                animationsMode = "expressive"
            )
            "emerald" -> cur.copy(
                presetId = "emerald",
                surfaceTheme = "graphite",
                accentArgb = 0xFF38C976L,
                cornerRadiusDp = 12f,
                borderStrength = "subtle",
                navBarStyle = "minimal",
                navLabelMode = "icons_only",
                npArtworkStyle = "rounded",
                npPlayStyle = "circle",
                animationsMode = "subtle"
            )
            else -> KairoDesignConfig()
        }
        config = next
        persist(context, next)
    }

    fun reset(context: Context) {
        val next = KairoDesignConfig()
        config = next
        persist(context, next)
    }

    private fun persist(context: Context, c: KairoDesignConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("preset_id", c.presetId)
            .putString("surface_theme", c.surfaceTheme)
            .putLong("accent_argb", c.accentArgb)
            .putFloat("corner_radius_dp", c.cornerRadiusDp)
            .putString("border_strength", c.borderStrength)
            .putString("nav_bar_style", c.navBarStyle)
            .putString("nav_label_mode", c.navLabelMode)
            .putBoolean("hide_chrome_on_scroll", c.hideChromeOnScroll)
            .putBoolean("hide_bottom_bar_on_scroll", c.hideBottomBarOnScroll)
            .putBoolean("mini_show_prev_next", c.miniShowPrevNext)
            .putBoolean("mini_show_seekbar", c.miniShowSeekbar)
            .putBoolean("mini_show_queue", c.miniShowQueue)
            .putString("np_artwork_style", c.npArtworkStyle)
            .putString("np_play_style", c.npPlayStyle)
            .putFloat("np_blur_intensity", c.npBlurIntensity)
            .putString("list_density", c.listDensity)
            .putBoolean("show_quality_badges", c.showQualityBadges)
            .putBoolean("show_playing_eq_bars", c.showPlayingEqBars)
            .putString("animations_mode", c.animationsMode)
            .apply()
    }

    fun colorFromHsv(hue: Float, sat: Float, value: Float = 0.96f): Long {
        val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue.coerceIn(0f, 360f), sat.coerceIn(0f, 1f), value.coerceIn(0.2f, 1f)))
        return argb.toLong() and 0xFFFFFFFFL
    }

    fun toHsv(argb: Long): FloatArray {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(argb.toInt(), hsv)
        return hsv
    }
}

/**
 * Reactive centralized geometry tokens driven live by KairoDesignStore.
 */
object KairoRadii {
    val Card: Dp get() = KairoDesignStore.config.cornerRadiusDp.dp
    val Control: Dp get() = (KairoDesignStore.config.cornerRadiusDp * 0.75f).coerceIn(2f, 18f).dp
    val Artwork: Dp get() = (KairoDesignStore.config.cornerRadiusDp * 0.625f).coerceIn(2f, 16f).dp
    val Dialog: Dp get() = (KairoDesignStore.config.cornerRadiusDp + 4f).coerceIn(6f, 28f).dp
}

/**
 * Reactive palette driven live by KairoDesignStore with WCAG contrast auto-ink
 * and semantic audio LED tokens.
 */
object HiFiColors {
    val Background: Color
        get() = when (KairoDesignStore.config.surfaceTheme) {
            "amoled" -> Color(0xFF000000)
            "graphite" -> Color(0xFF121214)
            "midnight" -> Color(0xFF0B0F19)
            else -> Color(0xFF0D0E11)
        }

    val Surface: Color
        get() = when (KairoDesignStore.config.surfaceTheme) {
            "amoled" -> Color(0xFF0B0C0E)
            "graphite" -> Color(0xFF1A1B1F)
            "midnight" -> Color(0xFF121826)
            else -> Color(0xFF14161B)
        }

    val SurfaceElevated: Color
        get() = when (KairoDesignStore.config.surfaceTheme) {
            "amoled" -> Color(0xFF15161A)
            "graphite" -> Color(0xFF23252A)
            "midnight" -> Color(0xFF1A2236)
            else -> Color(0xFF1C1F26)
        }

    val GlassSurface: Color
        get() = SurfaceElevated.copy(alpha = 0.96f)

    val MiniPlayerBg: Color
        get() = when (KairoDesignStore.config.surfaceTheme) {
            "amoled" -> Color(0xFF141519)
            "graphite" -> Color(0xFF202227)
            "midnight" -> Color(0xFF171E30)
            else -> Color(0xFF1A1D24)
        }

    val BorderSubtle: Color
        get() = when (KairoDesignStore.config.borderStrength) {
            "none" -> Color.Transparent
            "strong" -> when (KairoDesignStore.config.surfaceTheme) {
                "midnight" -> Color(0xFF33415F)
                else -> Color(0xFF3B4150)
            }
            else -> when (KairoDesignStore.config.surfaceTheme) {
                "amoled" -> Color(0xFF1F2128)
                "midnight" -> Color(0xFF243047)
                else -> Color(0xFF262A34)
            }
        }

    val BorderStrong: Color
        get() = when (KairoDesignStore.config.borderStrength) {
            "none" -> Color.White.copy(alpha = 0.08f)
            "strong" -> Color(0xFF4F576A)
            else -> when (KairoDesignStore.config.surfaceTheme) {
                "midnight" -> Color(0xFF354563)
                else -> Color(0xFF353B48)
            }
        }

    // Jerarquía de texto calibrada WCAG AA+ / APCA
    val TextPrimary      = Color(0xFFF1EFEA)
    val TextSecondary    = Color(0xFFB0B4BF)
    val TextMuted        = Color(0xFF8E93A0)

    // Acento base + tinta automática WCAG sobre rellenos
    val DefaultAccent: Color get() = KairoDesignStore.config.accentColor
    val AccentOnFill: Color
        get() = if (AccentNowPlaying.luminance() > 0.32f) Color(0xFF0D0E11) else Color(0xFFF8F8FA)

    @Volatile var dynamicAccentEnabled: Boolean = false
        private set
    private val _dynamicAccent = mutableStateOf<Color?>(null)
    val AccentNowPlaying: Color
        get() = if (dynamicAccentEnabled) (_dynamicAccent.value ?: DefaultAccent) else DefaultAccent

    // Semántica LED de audio audiófilo (zona protegida)
    val AccentBitPerfect = Color(0xFF38C976)
    val AccentDsd        = Color(0xFFE5B546)
    val AccentPcm        = Color(0xFF5CA8FF)
    val BadgeHr          = Color(0xFFE5B546)
    val BadgeSq          = Color(0xFFCF86E6)
    val AccentWarning    = Color(0xFFF26B3A)
    val AccentError      = Color(0xFFC92A2A)

    fun setDynamicAccentEnabled(enabled: Boolean) {
        dynamicAccentEnabled = enabled
        if (!enabled) _dynamicAccent.value = null
    }

    fun resetDynamicAccent() {
        _dynamicAccent.value = null
    }

    /**
     * Extrae el acento solo cuando el usuario activa explícitamente el modo dinámico,
     * con zona de exclusión semántica (nunca verde BP, dorado DSD ni rojo LIVE).
     */
    fun updateDynamicAccentFromBitmap(bmp: Bitmap?) {
        if (!dynamicAccentEnabled) {
            _dynamicAccent.value = null
            return
        }
        if (bmp == null || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
            _dynamicAccent.value = null
            return
        }
        val scaled = try {
            Bitmap.createScaledBitmap(bmp, 20, 20, true)
        } catch (_: Throwable) {
            _dynamicAccent.value = null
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
            _dynamicAccent.value = null
            return
        }
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(bestR, bestG, bestB, hsv)
        var hue = hsv[0]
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

    @Suppress("unused")
    fun argbOf(color: Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL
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
