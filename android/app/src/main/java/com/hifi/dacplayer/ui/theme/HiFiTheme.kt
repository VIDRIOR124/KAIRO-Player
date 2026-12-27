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

val KairoMonoTypography = Typography(
    displaySmall = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    titleSmall = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, lineHeight = 17.sp),
    bodyLarge = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    bodyMedium = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    bodySmall = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 15.sp),
    labelLarge = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp),
    labelMedium = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp, fontFeatureSettings = "tnum")
)

/**
 * Full persisted design configuration for the live Android Design Studio.
 */
data class KairoDesignConfig(
    val presetId: String = "expressive",
    val surfaceTheme: String = "obsidian",          // 12 cohesive dark surface worlds
    val accentArgb: Long = 0xFFF26B3AL,
    val cornerRadiusDp: Float = 18f,                // 2f..24f
    val borderStrength: String = "subtle",          // none | subtle | strong
    val useMonoTypography: Boolean = false,
    val navBarStyle: String = "capsule",            // capsule | docked | minimal
    val navLabelMode: String = "active_only",       // active_only | always | icons_only
    val hideChromeOnScroll: Boolean = true,
    val hideBottomBarOnScroll: Boolean = false,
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
            cornerRadiusDp = sp.getFloat("corner_radius_dp", 18f).coerceIn(2f, 24f),
            borderStrength = sp.getString("border_strength", "subtle") ?: "subtle",
            useMonoTypography = sp.getBoolean("use_mono_typography", false),
            navBarStyle = sp.getString("nav_bar_style", "capsule") ?: "capsule",
            navLabelMode = sp.getString("nav_label_mode", "active_only") ?: "active_only",
            hideChromeOnScroll = sp.getBoolean("hide_chrome_on_scroll", true),
            hideBottomBarOnScroll = false,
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
                npBlurIntensity = it.npBlurIntensity.coerceIn(0f, 1f),
                hideBottomBarOnScroll = false
            )
        }
        config = next
        persist(context, next)
    }

    fun applyPreset(context: Context, presetId: String) {
        val cur = config
        val next = when (presetId) {
            // ── Moderno (5) ──
            "frosted_glass" -> cur.copy(
                presetId = "frosted_glass", surfaceTheme = "frosted", accentArgb = 0xFFFF4D6DL,
                cornerRadiusDp = 16f, borderStrength = "subtle", useMonoTypography = false,
                navBarStyle = "docked", navLabelMode = "always",
                npArtworkStyle = "glow", npPlayStyle = "minimal_icon", npBlurIntensity = 1.0f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "acrylic_mica" -> cur.copy(
                presetId = "acrylic_mica", surfaceTheme = "mica", accentArgb = 0xFF60CDFFL,
                cornerRadiusDp = 8f, borderStrength = "subtle", useMonoTypography = false,
                navBarStyle = "docked", navLabelMode = "always",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.90f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "one_reach" -> cur.copy(
                presetId = "one_reach", surfaceTheme = "amoled", accentArgb = 0xFF3E91FFL,
                cornerRadiusDp = 24f, borderStrength = "none", useMonoTypography = false,
                navBarStyle = "capsule", navLabelMode = "always",
                npArtworkStyle = "rounded", npPlayStyle = "circle", npBlurIntensity = 0.70f,
                listDensity = "spacious", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "dot_matrix" -> cur.copy(
                presetId = "dot_matrix", surfaceTheme = "amoled", accentArgb = 0xFFE52421L,
                cornerRadiusDp = 20f, borderStrength = "strong", useMonoTypography = true,
                navBarStyle = "minimal", navLabelMode = "icons_only",
                npArtworkStyle = "rounded", npPlayStyle = "circle", npBlurIntensity = 0.25f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            // ── Estudio Pro (4) ──
            "braun" -> cur.copy(
                presetId = "braun", surfaceTheme = "graphite", accentArgb = 0xFFE65C2EL,
                cornerRadiusDp = 4f, borderStrength = "strong", useMonoTypography = true,
                navBarStyle = "docked", navLabelMode = "always",
                npArtworkStyle = "square", npPlayStyle = "circle", npBlurIntensity = 0.35f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "pure_utility" -> cur.copy(
                presetId = "pure_utility", surfaceTheme = "slate", accentArgb = 0xFFA8B5C8L,
                cornerRadiusDp = 2f, borderStrength = "strong", useMonoTypography = true,
                navBarStyle = "docked", navLabelMode = "always",
                npArtworkStyle = "square", npPlayStyle = "minimal_icon", npBlurIntensity = 0f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = false, animationsMode = "reduced"
            )
            "warm_collector" -> cur.copy(
                presetId = "warm_collector", surfaceTheme = "espresso", accentArgb = 0xFFE5B546L,
                cornerRadiusDp = 10f, borderStrength = "subtle", useMonoTypography = false,
                navBarStyle = "docked", navLabelMode = "always",
                npArtworkStyle = "rounded", npPlayStyle = "circle", npBlurIntensity = 0.65f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "emerald" -> cur.copy(
                presetId = "emerald", surfaceTheme = "graphite", accentArgb = 0xFF38C976L,
                cornerRadiusDp = 12f, borderStrength = "subtle", useMonoTypography = false,
                navBarStyle = "minimal", navLabelMode = "active_only",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.50f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            // ── Atmósfera (3) ──
            "amoled" -> cur.copy(
                presetId = "amoled", surfaceTheme = "amoled", accentArgb = 0xFFFFFFFFL,
                cornerRadiusDp = 18f, borderStrength = "subtle", useMonoTypography = false,
                navBarStyle = "capsule", navLabelMode = "active_only",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.40f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "ocean" -> cur.copy(
                presetId = "ocean", surfaceTheme = "midnight", accentArgb = 0xFF56B4FFL,
                cornerRadiusDp = 18f, borderStrength = "subtle", useMonoTypography = false,
                navBarStyle = "capsule", navLabelMode = "active_only",
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 0.95f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "velvet" -> cur.copy(
                presetId = "velvet", surfaceTheme = "plum", accentArgb = 0xFFFF8AB8L,
                cornerRadiusDp = 22f, borderStrength = "none", useMonoTypography = false,
                navBarStyle = "capsule", navLabelMode = "active_only",
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 1.0f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            // ── Lúdico & Retro (4) ──
            "tactical_hud" -> cur.copy(
                presetId = "tactical_hud", surfaceTheme = "cyber", accentArgb = 0xFF00F0FFL,
                cornerRadiusDp = 3f, borderStrength = "strong", useMonoTypography = true,
                navBarStyle = "docked", navLabelMode = "active_only",
                npArtworkStyle = "square", npPlayStyle = "morphing_pill", npBlurIntensity = 0.45f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "crimson_phantom" -> cur.copy(
                presetId = "crimson_phantom", surfaceTheme = "amoled", accentArgb = 0xFFFF2A42L,
                cornerRadiusDp = 4f, borderStrength = "strong", useMonoTypography = false,
                navBarStyle = "capsule", navLabelMode = "active_only",
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 0.70f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "handheld_retro" -> cur.copy(
                presetId = "handheld_retro", surfaceTheme = "forest", accentArgb = 0xFFB8E986L,
                cornerRadiusDp = 8f, borderStrength = "strong", useMonoTypography = true,
                navBarStyle = "docked", navLabelMode = "always",
                npArtworkStyle = "square", npPlayStyle = "circle", npBlurIntensity = 0.20f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "synth_arcade" -> cur.copy(
                presetId = "synth_arcade", surfaceTheme = "indigo", accentArgb = 0xFFC77DFFL,
                cornerRadiusDp = 16f, borderStrength = "subtle", useMonoTypography = false,
                navBarStyle = "capsule", navLabelMode = "active_only",
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 1.0f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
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
            .putBoolean("use_mono_typography", c.useMonoTypography)
            .putString("nav_bar_style", c.navBarStyle)
            .putString("nav_label_mode", c.navLabelMode)
            .putBoolean("hide_chrome_on_scroll", c.hideChromeOnScroll)
            .putBoolean("hide_bottom_bar_on_scroll", false)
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
 * and 12 cohesive dark surface worlds.
 */
object HiFiColors {
    val Background: Color
        get() = when (KairoDesignStore.config.surfaceTheme) {
            "amoled" -> Color(0xFF000000)
            "graphite" -> Color(0xFF121214)
            "midnight" -> Color(0xFF0B0F19)
            "frosted" -> Color(0xFF101015)
            "mica" -> Color(0xFF14171E)
            "slate" -> Color(0xFF181A1F)
            "espresso" -> Color(0xFF141210)
            "plum" -> Color(0xFF130D14)
            "cyber" -> Color(0xFF070B12)
            "forest" -> Color(0xFF0D1410)
            "indigo" -> Color(0xFF0D0A1A)
            else -> Color(0xFF0D0E11)
        }

    val Surface: Color
        get() = when (KairoDesignStore.config.surfaceTheme) {
            "amoled" -> Color(0xFF0B0C0E)
            "graphite" -> Color(0xFF1A1B1F)
            "midnight" -> Color(0xFF121826)
            "frosted" -> Color(0xFF1B1C24)
            "mica" -> Color(0xFF1D212B)
            "slate" -> Color(0xFF20232A)
            "espresso" -> Color(0xFF1E1B18)
            "plum" -> Color(0xFF1E1520)
            "cyber" -> Color(0xFF0E1624)
            "forest" -> Color(0xFF16221B)
            "indigo" -> Color(0xFF17122B)
            else -> Color(0xFF14161B)
        }

    val SurfaceElevated: Color
        get() = when (KairoDesignStore.config.surfaceTheme) {
            "amoled" -> Color(0xFF15161A)
            "graphite" -> Color(0xFF23252A)
            "midnight" -> Color(0xFF1A2236)
            "frosted" -> Color(0xFF252732)
            "mica" -> Color(0xFF262C3A)
            "slate" -> Color(0xFF2A2E38)
            "espresso" -> Color(0xFF282420)
            "plum" -> Color(0xFF291D2C)
            "cyber" -> Color(0xFF152236)
            "forest" -> Color(0xFF1E2F25)
            "indigo" -> Color(0xFF221B3D)
            else -> Color(0xFF1C1F26)
        }

    val GlassSurface: Color
        get() = SurfaceElevated.copy(alpha = 0.96f)

    val MiniPlayerBg: Color
        get() = SurfaceElevated

    val BorderSubtle: Color
        get() = when (KairoDesignStore.config.borderStrength) {
            "none" -> Color.Transparent
            "strong" -> when (KairoDesignStore.config.surfaceTheme) {
                "cyber" -> Color(0xFF254B6E)
                "forest" -> Color(0xFF355440)
                "midnight", "mica" -> Color(0xFF384763)
                else -> Color(0xFF3B4150)
            }
            else -> when (KairoDesignStore.config.surfaceTheme) {
                "amoled" -> Color(0xFF1F2128)
                "cyber" -> Color(0xFF1A2E47)
                "forest" -> Color(0xFF24382B)
                "plum" -> Color(0xFF34243A)
                "indigo" -> Color(0xFF2F2552)
                "espresso" -> Color(0xFF332D27)
                "midnight", "mica" -> Color(0xFF263147)
                else -> Color(0xFF262A34)
            }
        }

    val BorderStrong: Color
        get() = when (KairoDesignStore.config.borderStrength) {
            "none" -> Color.White.copy(alpha = 0.08f)
            "strong" -> when (KairoDesignStore.config.surfaceTheme) {
                "cyber" -> Color(0xFF3474A8)
                "forest" -> Color(0xFF4F7A5E)
                else -> Color(0xFF525B70)
            }
            else -> when (KairoDesignStore.config.surfaceTheme) {
                "midnight", "mica" -> Color(0xFF3A4A68)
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
        typography = if (KairoDesignStore.config.useMonoTypography) KairoMonoTypography else KairoTypography,
        content = content
    )
}
