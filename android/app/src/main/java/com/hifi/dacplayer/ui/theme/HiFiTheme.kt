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

val KairoGeometricFont = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_regular, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold)
)

val KairoEditorialFont = FontFamily(
    Font(R.font.pt_serif_regular, FontWeight.Normal),
    Font(R.font.pt_serif_regular, FontWeight.Medium),
    Font(R.font.pt_serif_bold, FontWeight.SemiBold),
    Font(R.font.pt_serif_bold, FontWeight.Bold)
)

val KairoMonoFont = FontFamily(
    Font(R.font.jetbrains_mono_medium, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_medium, FontWeight.Bold)
)

val KairoCyberFont = FontFamily(
    Font(R.font.chakra_petch_regular, FontWeight.Normal),
    Font(R.font.chakra_petch_regular, FontWeight.Medium),
    Font(R.font.chakra_petch_bold, FontWeight.SemiBold),
    Font(R.font.chakra_petch_bold, FontWeight.Bold)
)

val KairoImpactFont = FontFamily(
    Font(R.font.russo_one_regular, FontWeight.Normal),
    Font(R.font.russo_one_regular, FontWeight.Medium),
    Font(R.font.russo_one_regular, FontWeight.SemiBold),
    Font(R.font.russo_one_regular, FontWeight.Bold)
)

val KairoPixelFont = FontFamily(
    Font(R.font.silkscreen_regular, FontWeight.Normal),
    Font(R.font.silkscreen_regular, FontWeight.Medium),
    Font(R.font.silkscreen_bold, FontWeight.SemiBold),
    Font(R.font.silkscreen_bold, FontWeight.Bold)
)

val KairoArcadeFont = FontFamily(
    Font(R.font.press_start_2p_regular, FontWeight.Normal),
    Font(R.font.press_start_2p_regular, FontWeight.Medium),
    Font(R.font.press_start_2p_regular, FontWeight.SemiBold),
    Font(R.font.press_start_2p_regular, FontWeight.Bold)
)

val KairoCrtFont = FontFamily(
    Font(R.font.vt323_regular, FontWeight.Normal),
    Font(R.font.vt323_regular, FontWeight.Medium),
    Font(R.font.vt323_regular, FontWeight.SemiBold),
    Font(R.font.vt323_regular, FontWeight.Bold)
)

val KairoFontOptions: List<Pair<String, String>> = listOf(
    "sans" to "Moderna",
    "geometric" to "Geométrica",
    "editorial" to "Editorial",
    "mono" to "Técnica Mono",
    "cyber" to "Cyber Sci-Fi",
    "impact" to "Brutalista",
    "pixel" to "Pixel 8-Bit",
    "arcade" to "Arcade 16-Bit",
    "crt" to "Terminal CRT"
)

fun kairoFontFamilyFor(id: String): FontFamily = when (id) {
    "geometric" -> KairoGeometricFont
    "editorial" -> KairoEditorialFont
    "mono" -> KairoMonoFont
    "cyber" -> KairoCyberFont
    "impact" -> KairoImpactFont
    "pixel" -> KairoPixelFont
    "arcade" -> KairoArcadeFont
    "crt" -> KairoCrtFont
    else -> KairoSansFont
}

fun kairoFontScaleFor(id: String): Float = when (id) {
    "mono" -> 0.93f
    "pixel" -> 0.84f
    "arcade" -> 0.72f
    "crt" -> 1.10f
    "impact" -> 0.96f
    else -> 1.0f
}

val KairoActiveFont: FontFamily
    get() = kairoFontFamilyFor(KairoDesignStore.config.fontFamilyId)

val KairoFontScale: Float
    get() = kairoFontScaleFor(KairoDesignStore.config.fontFamilyId)

fun buildKairoTypography(fontFamilyId: String): Typography {
    val bodyFont = kairoFontFamilyFor(fontFamilyId)
    val labelMonoFont = when (fontFamilyId) {
        "pixel" -> KairoPixelFont
        "arcade" -> KairoArcadeFont
        "crt" -> KairoCrtFont
        "cyber" -> KairoCyberFont
        else -> KairoMonoFont
    }
    val s = kairoFontScaleFor(fontFamilyId)
    val ls = s.coerceIn(0.74f, 1.08f)
    return Typography(
        displaySmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Bold, fontSize = (26f * s).sp, lineHeight = (32f * s).sp),
        headlineSmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Bold, fontSize = (22f * s).sp, lineHeight = (28f * s).sp),
        titleLarge = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Bold, fontSize = (20f * s).sp, lineHeight = (26f * s).sp),
        titleMedium = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.SemiBold, fontSize = (15f * s).sp, lineHeight = (20f * s).sp),
        titleSmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.SemiBold, fontSize = (13f * s).sp, lineHeight = (18f * s).sp),
        bodyLarge = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Normal, fontSize = (14f * s).sp, lineHeight = (20f * s).sp),
        bodyMedium = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Normal, fontSize = (13f * s).sp, lineHeight = (18f * s).sp),
        bodySmall = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.Normal, fontSize = (12f * s).sp, lineHeight = (16f * s).sp),
        labelLarge = TextStyle(fontFamily = bodyFont, fontWeight = FontWeight.SemiBold, fontSize = (12.5f * s).sp, lineHeight = (16f * s).sp),
        labelMedium = TextStyle(fontFamily = labelMonoFont, fontWeight = FontWeight.Medium, fontSize = (11f * ls).sp, lineHeight = (14f * ls).sp, fontFeatureSettings = "tnum"),
        labelSmall = TextStyle(fontFamily = labelMonoFont, fontWeight = FontWeight.Medium, fontSize = (10.5f * ls).sp, lineHeight = (13f * ls).sp, fontFeatureSettings = "tnum")
    )
}

val KairoTypography = buildKairoTypography("sans")
val KairoMonoTypography = buildKairoTypography("mono")

/**
 * Full persisted design configuration for the live Android Design Studio.
 */
data class KairoDesignConfig(
    val presetId: String = "expressive",
    val surfaceTheme: String = "obsidian",          // 15 cohesive dark surface worlds
    val surfaceMaterial: String = "normal",         // normal | liquid_glass | glossy_2000s | frosted_acrylic | smoked_glass | holo_prism
    val accentArgb: Long = 0xFFF26B3AL,
    val cornerRadiusDp: Float = 18f,                // 0f..24f
    val borderStrength: String = "subtle",          // none | subtle | strong
    val fontFamilyId: String = "sans",              // sans | geometric | editorial | mono | cyber | impact | pixel | arcade | crt
    val navBarStyle: String = "capsule",            // capsule | docked | minimal
    val navLabelMode: String = "active_only",       // active_only | always | icons_only
    val hideChromeOnScroll: Boolean = true,
    val hideBottomBarOnScroll: Boolean = false,
    val miniShowPrevNext: Boolean = true,
    val miniShowSeekbar: Boolean = true,
    val miniShowQueue: Boolean = true,
    val npLayoutStyle: String = "classic_card",     // immersive_bleed | tonal_poster | sheet_drawer | classic_card | vinyl_stage | cassette_deck | bento_studio | compact_deck | cyber_hud | pixel_retro
    val npSeekbarStyle: String = "smooth_pill",     // smooth_pill | pill_stem | dotted_rail | squiggly_wave | needle_bar | segmented_bars | pixel_blocks | neon_glow | dual_wave | vu_leds | gradient_ribbon | retro_track
    val npSeekbarThicknessDp: Float = 4f,           // 2f..10f
    val npArtworkScale: Float = 1.0f,               // 0.80f..1.25f
    val npControlsScale: Float = 1.0f,              // 0.80f..1.25f
    val npTextScale: Float = 1.0f,                  // 0.80f..1.25f
    val npIconPack: String = "rounded",             // rounded | outlined | sharp | bold_glyph | wire_minimal | split_capsule | pixel_retro | tonal_boxes
    val npBackgroundStyle: String = "blur_vivid",   // blur_vivid | blur | gradient | amoled_pure | cyber_grid | crt_scanlines
    val npBlurReactive: Boolean = true,
    val npParallaxEnabled: Boolean = true,
    val npParallaxStrength: Float = 0.65f,          // 0.20f..1.40f
    val npWaveformEnabled: Boolean = true,
    val npShowQualityBadge: Boolean = true,
    val npShowShuffleRepeat: Boolean = true,
    val npArtworkStyle: String = "rounded",         // rounded | square | glow | circle
    val npPlayStyle: String = "morphing_pill",      // morphing_pill | circle | block | minimal_icon
    val npBlurIntensity: Float = 0.85f,             // 0f..1f
    val listDensity: String = "comfortable",        // compact | comfortable | spacious
    val showQualityBadges: Boolean = true,
    val showPlayingEqBars: Boolean = true,
    val animationsMode: String = "expressive"       // expressive | subtle | reduced
) {
    val useMonoTypography: Boolean
        get() = fontFamilyId == "mono" || fontFamilyId == "pixel" || fontFamilyId == "arcade" || fontFamilyId == "crt"
    val accentColor: Color get() = Color(accentArgb.toInt())
    val onAccentColor: Color get() = if (accentColor.luminance() > 0.32f) Color(0xFF0D0E11) else Color(0xFFF8F8FA)
}

object KairoDesignStore {
    private const val PREFS = "kairo_design_prefs"
    var config by mutableStateOf(KairoDesignConfig())
        private set

    fun init(context: Context) {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val uiSp = context.getSharedPreferences("hifi_ui_prefs", Context.MODE_PRIVATE)
        val legacyMono = sp.getBoolean("use_mono_typography", false)
        val resolvedFont = sp.getString("font_family_id", null) ?: if (legacyMono) "mono" else "sans"
        val resolvedWave = if (sp.contains("np_waveform_enabled")) {
            sp.getBoolean("np_waveform_enabled", true)
        } else {
            uiSp.getBoolean("np_waveform_enabled", true)
        }
        config = KairoDesignConfig(
            presetId = sp.getString("preset_id", "expressive") ?: "expressive",
            surfaceTheme = sp.getString("surface_theme", "obsidian") ?: "obsidian",
            surfaceMaterial = sp.getString("surface_material", "normal") ?: "normal",
            accentArgb = sp.getLong("accent_argb", 0xFFF26B3AL),
            cornerRadiusDp = sp.getFloat("corner_radius_dp", 18f).coerceIn(0f, 24f),
            borderStrength = sp.getString("border_strength", "subtle") ?: "subtle",
            fontFamilyId = resolvedFont,
            navBarStyle = sp.getString("nav_bar_style", "capsule") ?: "capsule",
            navLabelMode = sp.getString("nav_label_mode", "active_only") ?: "active_only",
            hideChromeOnScroll = sp.getBoolean("hide_chrome_on_scroll", true),
            hideBottomBarOnScroll = false,
            miniShowPrevNext = sp.getBoolean("mini_show_prev_next", true),
            miniShowSeekbar = sp.getBoolean("mini_show_seekbar", true),
            miniShowQueue = sp.getBoolean("mini_show_queue", true),
            npLayoutStyle = sp.getString("np_layout_style", "classic_card") ?: "classic_card",
            npSeekbarStyle = sp.getString("np_seekbar_style", "smooth_pill") ?: "smooth_pill",
            npSeekbarThicknessDp = sp.getFloat("np_seekbar_thickness_dp", 4f).coerceIn(2f, 10f),
            npArtworkScale = sp.getFloat("np_artwork_scale", 1.0f).coerceIn(0.80f, 1.25f),
            npControlsScale = sp.getFloat("np_controls_scale", 1.0f).coerceIn(0.80f, 1.25f),
            npTextScale = sp.getFloat("np_text_scale", 1.0f).coerceIn(0.80f, 1.25f),
            npIconPack = sp.getString("np_icon_pack", "rounded") ?: "rounded",
            npBackgroundStyle = sp.getString("np_background_style", "blur_vivid") ?: "blur_vivid",
            npBlurReactive = sp.getBoolean("np_blur_reactive", true),
            npParallaxEnabled = sp.getBoolean("np_parallax_enabled", true),
            npParallaxStrength = sp.getFloat("np_parallax_strength", 0.65f).coerceIn(0.20f, 1.40f),
            npWaveformEnabled = resolvedWave,
            npShowQualityBadge = sp.getBoolean("np_show_quality_badge", true),
            npShowShuffleRepeat = sp.getBoolean("np_show_shuffle_repeat", true),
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
                cornerRadiusDp = it.cornerRadiusDp.coerceIn(0f, 24f),
                npBlurIntensity = it.npBlurIntensity.coerceIn(0f, 1f),
                npParallaxStrength = it.npParallaxStrength.coerceIn(0.20f, 1.40f),
                npSeekbarThicknessDp = it.npSeekbarThicknessDp.coerceIn(2f, 10f),
                npArtworkScale = it.npArtworkScale.coerceIn(0.80f, 1.25f),
                npControlsScale = it.npControlsScale.coerceIn(0.80f, 1.25f),
                npTextScale = it.npTextScale.coerceIn(0.80f, 1.25f),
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
            "expressive" -> cur.copy(
                presetId = "expressive", surfaceTheme = "obsidian", accentArgb = 0xFFF26B3AL,
                cornerRadiusDp = 18f, borderStrength = "subtle", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "immersive_bleed", npSeekbarStyle = "squiggly_wave", npIconPack = "rounded", npBackgroundStyle = "blur",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.85f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "frosted_glass" -> cur.copy(
                presetId = "frosted_glass", surfaceTheme = "frosted", surfaceMaterial = "liquid_glass", accentArgb = 0xFFFF4D6DL,
                cornerRadiusDp = 16f, borderStrength = "subtle", fontFamilyId = "sans",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "classic_card", npSeekbarStyle = "smooth_pill", npIconPack = "outlined", npBackgroundStyle = "blur",
                npArtworkStyle = "glow", npPlayStyle = "minimal_icon", npBlurIntensity = 1.0f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "acrylic_mica" -> cur.copy(
                presetId = "acrylic_mica", surfaceTheme = "mica", surfaceMaterial = "frosted_acrylic", accentArgb = 0xFF60CDFFL,
                cornerRadiusDp = 8f, borderStrength = "subtle", fontFamilyId = "sans",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "compact_deck", npSeekbarStyle = "needle_bar", npIconPack = "outlined", npBackgroundStyle = "gradient",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.90f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "one_reach" -> cur.copy(
                presetId = "one_reach", surfaceTheme = "amoled", accentArgb = 0xFF3E91FFL,
                cornerRadiusDp = 24f, borderStrength = "none", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "always",
                npLayoutStyle = "immersive_bleed", npSeekbarStyle = "smooth_pill", npIconPack = "rounded", npBackgroundStyle = "blur",
                npArtworkStyle = "rounded", npPlayStyle = "circle", npBlurIntensity = 0.70f,
                listDensity = "spacious", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "dot_matrix" -> cur.copy(
                presetId = "dot_matrix", surfaceTheme = "amoled", accentArgb = 0xFFE52421L,
                cornerRadiusDp = 20f, borderStrength = "strong", fontFamilyId = "mono",
                navBarStyle = "minimal", navLabelMode = "icons_only",
                npLayoutStyle = "compact_deck", npSeekbarStyle = "segmented_bars", npIconPack = "sharp", npBackgroundStyle = "amoled_pure",
                npArtworkStyle = "rounded", npPlayStyle = "circle", npBlurIntensity = 0.25f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            // ── Estudio Pro (4) ──
            "braun" -> cur.copy(
                presetId = "braun", surfaceTheme = "graphite", accentArgb = 0xFFE65C2EL,
                cornerRadiusDp = 4f, borderStrength = "strong", fontFamilyId = "mono",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "compact_deck", npSeekbarStyle = "needle_bar", npIconPack = "tonal_boxes", npBackgroundStyle = "gradient",
                npArtworkStyle = "square", npPlayStyle = "circle", npBlurIntensity = 0.35f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "pure_utility" -> cur.copy(
                presetId = "pure_utility", surfaceTheme = "slate", accentArgb = 0xFFA8B5C8L,
                cornerRadiusDp = 2f, borderStrength = "strong", fontFamilyId = "mono",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "compact_deck", npSeekbarStyle = "needle_bar", npIconPack = "sharp", npBackgroundStyle = "amoled_pure",
                npArtworkStyle = "square", npPlayStyle = "minimal_icon", npBlurIntensity = 0f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = false, animationsMode = "reduced"
            )
            "warm_collector" -> cur.copy(
                presetId = "warm_collector", surfaceTheme = "espresso", accentArgb = 0xFFE5B546L,
                cornerRadiusDp = 10f, borderStrength = "subtle", fontFamilyId = "editorial",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "vinyl_stage", npSeekbarStyle = "segmented_bars", npIconPack = "outlined", npBackgroundStyle = "blur",
                npArtworkStyle = "circle", npPlayStyle = "circle", npBlurIntensity = 0.65f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "emerald" -> cur.copy(
                presetId = "emerald", surfaceTheme = "graphite", accentArgb = 0xFF38C976L,
                cornerRadiusDp = 12f, borderStrength = "subtle", fontFamilyId = "sans",
                navBarStyle = "minimal", navLabelMode = "active_only",
                npLayoutStyle = "classic_card", npSeekbarStyle = "segmented_bars", npIconPack = "rounded", npBackgroundStyle = "blur",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.50f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            // ── Atmósfera (3) ──
            "amoled" -> cur.copy(
                presetId = "amoled", surfaceTheme = "amoled", accentArgb = 0xFFFFFFFFL,
                cornerRadiusDp = 18f, borderStrength = "subtle", fontFamilyId = "sans",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "classic_card", npSeekbarStyle = "smooth_pill", npIconPack = "outlined", npBackgroundStyle = "amoled_pure",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.40f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "ocean" -> cur.copy(
                presetId = "ocean", surfaceTheme = "midnight", accentArgb = 0xFF56B4FFL,
                cornerRadiusDp = 18f, borderStrength = "subtle", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "immersive_bleed", npSeekbarStyle = "squiggly_wave", npIconPack = "rounded", npBackgroundStyle = "blur",
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 0.95f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "velvet" -> cur.copy(
                presetId = "velvet", surfaceTheme = "plum", accentArgb = 0xFFFF8AB8L,
                cornerRadiusDp = 22f, borderStrength = "none", fontFamilyId = "editorial",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "vinyl_stage", npSeekbarStyle = "squiggly_wave", npIconPack = "rounded", npBackgroundStyle = "blur",
                npArtworkStyle = "circle", npPlayStyle = "morphing_pill", npBlurIntensity = 1.0f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            // ── Cyber & Brutal (6) ──
            "tactical_hud" -> cur.copy(
                presetId = "tactical_hud", surfaceTheme = "cyber", accentArgb = 0xFF00F0FFL,
                cornerRadiusDp = 3f, borderStrength = "strong", fontFamilyId = "cyber",
                navBarStyle = "docked", navLabelMode = "active_only",
                npLayoutStyle = "cyber_hud", npSeekbarStyle = "neon_glow", npIconPack = "sharp", npBackgroundStyle = "cyber_grid",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0.45f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "crimson_phantom" -> cur.copy(
                presetId = "crimson_phantom", surfaceTheme = "amoled", accentArgb = 0xFFFF2A42L,
                cornerRadiusDp = 4f, borderStrength = "strong", fontFamilyId = "impact",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "cyber_hud", npSeekbarStyle = "neon_glow", npIconPack = "sharp", npBackgroundStyle = "gradient",
                npArtworkStyle = "glow", npPlayStyle = "block", npBlurIntensity = 0.70f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "cyber_2099" -> cur.copy(
                presetId = "cyber_2099", surfaceTheme = "neon_void", accentArgb = 0xFFFCEE0AL,
                cornerRadiusDp = 2f, borderStrength = "strong", fontFamilyId = "cyber",
                navBarStyle = "docked", navLabelMode = "active_only",
                npLayoutStyle = "cyber_hud", npSeekbarStyle = "neon_glow", npIconPack = "sharp", npBackgroundStyle = "cyber_grid",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0.30f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "acid_brutal" -> cur.copy(
                presetId = "acid_brutal", surfaceTheme = "amoled", accentArgb = 0xFFCCFF00L,
                cornerRadiusDp = 0f, borderStrength = "strong", fontFamilyId = "impact",
                navBarStyle = "minimal", navLabelMode = "icons_only",
                npLayoutStyle = "cyber_hud", npSeekbarStyle = "segmented_bars", npIconPack = "sharp", npBackgroundStyle = "amoled_pure",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "mech_cockpit" -> cur.copy(
                presetId = "mech_cockpit", surfaceTheme = "graphite", accentArgb = 0xFFFF6B00L,
                cornerRadiusDp = 2f, borderStrength = "strong", fontFamilyId = "cyber",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "compact_deck", npSeekbarStyle = "needle_bar", npIconPack = "tonal_boxes", npBackgroundStyle = "cyber_grid",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0.25f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "blood_moon" -> cur.copy(
                presetId = "blood_moon", surfaceTheme = "amoled", accentArgb = 0xFFFF0F39L,
                cornerRadiusDp = 2f, borderStrength = "strong", fontFamilyId = "impact",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "cyber_hud", npSeekbarStyle = "neon_glow", npIconPack = "sharp", npBackgroundStyle = "gradient",
                npArtworkStyle = "glow", npPlayStyle = "block", npBlurIntensity = 0.65f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            // ── 8/16-Bit & Retro (6) ──
            "handheld_retro" -> cur.copy(
                presetId = "handheld_retro", surfaceTheme = "forest", accentArgb = 0xFFB8E986L,
                cornerRadiusDp = 8f, borderStrength = "strong", fontFamilyId = "pixel",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "pixel_retro", npSeekbarStyle = "pixel_blocks", npIconPack = "pixel_retro", npBackgroundStyle = "crt_scanlines",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0.10f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "synth_arcade" -> cur.copy(
                presetId = "synth_arcade", surfaceTheme = "indigo", accentArgb = 0xFFC77DFFL,
                cornerRadiusDp = 16f, borderStrength = "subtle", fontFamilyId = "cyber",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "cyber_hud", npSeekbarStyle = "segmented_bars", npIconPack = "outlined", npBackgroundStyle = "cyber_grid",
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 0.85f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "pixel_8bit" -> cur.copy(
                presetId = "pixel_8bit", surfaceTheme = "amoled", accentArgb = 0xFFFF3864L,
                cornerRadiusDp = 0f, borderStrength = "strong", fontFamilyId = "pixel",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "pixel_retro", npSeekbarStyle = "pixel_blocks", npIconPack = "pixel_retro", npBackgroundStyle = "crt_scanlines",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "arcade_16bit" -> cur.copy(
                presetId = "arcade_16bit", surfaceTheme = "arcade_navy", accentArgb = 0xFFFFD13BL,
                cornerRadiusDp = 2f, borderStrength = "strong", fontFamilyId = "arcade",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "pixel_retro", npSeekbarStyle = "pixel_blocks", npIconPack = "pixel_retro", npBackgroundStyle = "crt_scanlines",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "crt_phosphor" -> cur.copy(
                presetId = "crt_phosphor", surfaceTheme = "crt_green", accentArgb = 0xFF00FF66L,
                cornerRadiusDp = 0f, borderStrength = "strong", fontFamilyId = "crt",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "pixel_retro", npSeekbarStyle = "pixel_blocks", npIconPack = "sharp", npBackgroundStyle = "crt_scanlines",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "vapor_drive" -> cur.copy(
                presetId = "vapor_drive", surfaceTheme = "neon_void", accentArgb = 0xFFFF2EC4L,
                cornerRadiusDp = 6f, borderStrength = "strong", fontFamilyId = "cyber",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "cyber_hud", npSeekbarStyle = "segmented_bars", npIconPack = "outlined", npBackgroundStyle = "cyber_grid",
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 0.70f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            // ── Inspiración & Innovadores (6) ──
            "sunset_poster" -> cur.copy(
                presetId = "sunset_poster", surfaceTheme = "plum", surfaceMaterial = "liquid_glass", accentArgb = 0xFFFFAEBCL,
                cornerRadiusDp = 22f, borderStrength = "none", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "tonal_poster", npSeekbarStyle = "pill_stem", npIconPack = "split_capsule", npBackgroundStyle = "blur_vivid",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.78f,
                listDensity = "spacious", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "amber_drawer" -> cur.copy(
                presetId = "amber_drawer", surfaceTheme = "espresso", accentArgb = 0xFFF4D06FL,
                cornerRadiusDp = 14f, borderStrength = "subtle", fontFamilyId = "sans",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "sheet_drawer", npSeekbarStyle = "smooth_pill", npIconPack = "rounded", npBackgroundStyle = "blur_vivid",
                npArtworkStyle = "rounded", npPlayStyle = "circle", npBlurIntensity = 0.80f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "analog_tape" -> cur.copy(
                presetId = "analog_tape", surfaceTheme = "graphite", accentArgb = 0xFFFF8C42L,
                cornerRadiusDp = 8f, borderStrength = "strong", fontFamilyId = "mono",
                navBarStyle = "docked", navLabelMode = "always",
                npLayoutStyle = "cassette_deck", npSeekbarStyle = "segmented_bars", npIconPack = "tonal_boxes", npBackgroundStyle = "blur_vivid",
                npArtworkStyle = "square", npPlayStyle = "block", npBlurIntensity = 0.72f,
                listDensity = "compact", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            "modular_bento" -> cur.copy(
                presetId = "modular_bento", surfaceTheme = "slate", accentArgb = 0xFF7CE8FFL,
                cornerRadiusDp = 16f, borderStrength = "strong", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "bento_studio", npSeekbarStyle = "needle_bar", npIconPack = "bold_glyph", npBackgroundStyle = "blur_vivid",
                npArtworkStyle = "rounded", npPlayStyle = "circle", npBlurIntensity = 0.76f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "hairline_nordic" -> cur.copy(
                presetId = "hairline_nordic", surfaceTheme = "amoled", accentArgb = 0xFFE8ECF2L,
                cornerRadiusDp = 12f, borderStrength = "subtle", fontFamilyId = "sans",
                navBarStyle = "minimal", navLabelMode = "icons_only",
                npLayoutStyle = "classic_card", npSeekbarStyle = "dotted_rail", npIconPack = "wire_minimal", npBackgroundStyle = "blur",
                npArtworkStyle = "square", npPlayStyle = "minimal_icon", npBlurIntensity = 0.65f,
                listDensity = "spacious", showQualityBadges = true, showPlayingEqBars = false, animationsMode = "subtle"
            )
            "glass_vinyl" -> cur.copy(
                presetId = "glass_vinyl", surfaceTheme = "frosted", accentArgb = 0xFF7FFFD4L,
                cornerRadiusDp = 20f, borderStrength = "subtle", fontFamilyId = "editorial",
                navBarStyle = "capsule", navLabelMode = "active_only",
                surfaceMaterial = "smoked_glass",
                npLayoutStyle = "vinyl_stage", npSeekbarStyle = "squiggly_wave", npIconPack = "outlined", npBackgroundStyle = "blur_vivid",
                npArtworkStyle = "circle", npPlayStyle = "circle", npBlurIntensity = 0.90f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "liquid_crystal" -> cur.copy(
                presetId = "liquid_crystal", surfaceTheme = "frosted", surfaceMaterial = "liquid_glass", accentArgb = 0xFF7CE8FFL,
                cornerRadiusDp = 22f, borderStrength = "subtle", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "immersive_bleed", npSeekbarStyle = "squiggly_wave", npIconPack = "split_capsule", npBackgroundStyle = "blur_vivid",
                npBlurReactive = true, npParallaxEnabled = true, npParallaxStrength = 0.85f,
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.92f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "glossy_2000s" -> cur.copy(
                presetId = "glossy_2000s", surfaceTheme = "midnight", surfaceMaterial = "glossy_2000s", accentArgb = 0xFF38C6FFL,
                cornerRadiusDp = 16f, borderStrength = "strong", fontFamilyId = "sans",
                navBarStyle = "capsule", navLabelMode = "always",
                npLayoutStyle = "classic_card", npSeekbarStyle = "gradient_ribbon", npIconPack = "rounded", npBackgroundStyle = "blur_vivid",
                npBlurReactive = true, npParallaxEnabled = true, npParallaxStrength = 0.80f,
                npArtworkStyle = "glow", npPlayStyle = "circle", npBlurIntensity = 0.90f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "prism_iridescent" -> cur.copy(
                presetId = "prism_iridescent", surfaceTheme = "indigo", surfaceMaterial = "holo_prism", accentArgb = 0xFFB388FFL,
                cornerRadiusDp = 20f, borderStrength = "subtle", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "immersive_bleed", npSeekbarStyle = "gradient_ribbon", npIconPack = "split_capsule", npBackgroundStyle = "blur_vivid",
                npBlurReactive = true, npParallaxEnabled = true, npParallaxStrength = 0.90f,
                npArtworkStyle = "glow", npPlayStyle = "morphing_pill", npBlurIntensity = 0.95f,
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
            .putString("surface_material", c.surfaceMaterial)
            .putLong("accent_argb", c.accentArgb)
            .putFloat("corner_radius_dp", c.cornerRadiusDp)
            .putString("border_strength", c.borderStrength)
            .putString("font_family_id", c.fontFamilyId)
            .putBoolean("use_mono_typography", c.useMonoTypography)
            .putString("nav_bar_style", c.navBarStyle)
            .putString("nav_label_mode", c.navLabelMode)
            .putBoolean("hide_chrome_on_scroll", c.hideChromeOnScroll)
            .putBoolean("hide_bottom_bar_on_scroll", false)
            .putBoolean("mini_show_prev_next", c.miniShowPrevNext)
            .putBoolean("mini_show_seekbar", c.miniShowSeekbar)
            .putBoolean("mini_show_queue", c.miniShowQueue)
            .putString("np_layout_style", c.npLayoutStyle)
            .putString("np_seekbar_style", c.npSeekbarStyle)
            .putFloat("np_seekbar_thickness_dp", c.npSeekbarThicknessDp)
            .putFloat("np_artwork_scale", c.npArtworkScale)
            .putFloat("np_controls_scale", c.npControlsScale)
            .putFloat("np_text_scale", c.npTextScale)
            .putString("np_icon_pack", c.npIconPack)
            .putString("np_background_style", c.npBackgroundStyle)
            .putBoolean("np_blur_reactive", c.npBlurReactive)
            .putBoolean("np_parallax_enabled", c.npParallaxEnabled)
            .putFloat("np_parallax_strength", c.npParallaxStrength)
            .putBoolean("np_waveform_enabled", c.npWaveformEnabled)
            .putBoolean("np_show_quality_badge", c.npShowQualityBadge)
            .putBoolean("np_show_shuffle_repeat", c.npShowShuffleRepeat)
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
    val Control: Dp get() = KairoDesignStore.config.cornerRadiusDp.let { r -> if (r <= 0.5f) 0.dp else (r * 0.75f).coerceIn(1f, 18f).dp }
    val Artwork: Dp get() = KairoDesignStore.config.cornerRadiusDp.let { r -> if (r <= 0.5f) 0.dp else (r * 0.625f).coerceIn(1f, 16f).dp }
    val Dialog: Dp get() = KairoDesignStore.config.cornerRadiusDp.let { r -> if (r <= 0.5f) 2.dp else (r + 4f).coerceIn(4f, 28f).dp }
}

/**
 * Reactive palette driven live by KairoDesignStore with WCAG contrast auto-ink
 * and 15 cohesive dark surface worlds.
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
            "neon_void" -> Color(0xFF080510)
            "arcade_navy" -> Color(0xFF070B1E)
            "crt_green" -> Color(0xFF030A05)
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
            "neon_void" -> Color(0xFF120B24)
            "arcade_navy" -> Color(0xFF10183B)
            "crt_green" -> Color(0xFF08160C)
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
            "neon_void" -> Color(0xFF1C1238)
            "arcade_navy" -> Color(0xFF182457)
            "crt_green" -> Color(0xFF0E2414)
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
                "neon_void" -> Color(0xFF5E36B5)
                "arcade_navy" -> Color(0xFF4666D6)
                "crt_green" -> Color(0xFF277A3B)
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
                "neon_void" -> Color(0xFF352063)
                "arcade_navy" -> Color(0xFF293D8A)
                "crt_green" -> Color(0xFF184523)
                else -> Color(0xFF262A34)
            }
        }

    val BorderStrong: Color
        get() = when (KairoDesignStore.config.borderStrength) {
            "none" -> Color.White.copy(alpha = 0.08f)
            "strong" -> when (KairoDesignStore.config.surfaceTheme) {
                "cyber" -> Color(0xFF3474A8)
                "forest" -> Color(0xFF4F7A5E)
                "neon_void" -> Color(0xFF7B49E6)
                "arcade_navy" -> Color(0xFF5B80FF)
                "crt_green" -> Color(0xFF38B056)
                else -> Color(0xFF525B70)
            }
            else -> when (KairoDesignStore.config.surfaceTheme) {
                "midnight", "mica" -> Color(0xFF3A4A68)
                "neon_void" -> Color(0xFF4D2E91)
                "arcade_navy" -> Color(0xFF3B56BA)
                "crt_green" -> Color(0xFF216332)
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
        typography = buildKairoTypography(KairoDesignStore.config.fontFamilyId),
        content = content
    )
}
