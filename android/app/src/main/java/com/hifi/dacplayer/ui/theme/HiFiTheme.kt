package com.hifi.dacplayer.ui.theme

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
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
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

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

fun kairoUiFontFamilyFor(id: String): FontFamily = when (id) {
    "geometric" -> KairoGeometricFont
    "mono" -> KairoMonoFont
    else -> KairoSansFont
}

val KairoActiveFont: FontFamily
    get() = kairoFontFamilyFor(KairoDesignStore.config.fontFamilyId)

val KairoUiFont: FontFamily
    get() = kairoUiFontFamilyFor(KairoDesignStore.config.fontFamilyId)

val KairoFontScale: Float
    get() = kairoFontScaleFor(KairoDesignStore.config.fontFamilyId)

fun buildKairoTypography(fontFamilyId: String): Typography {
    // Invariante tipográfico: fuentes display/retro solo en titulares grandes; UI, listas y telemetría siempre legibles
    val displayFont = kairoFontFamilyFor(fontFamilyId)
    val uiFont = kairoUiFontFamilyFor(fontFamilyId)
    val ds = kairoFontScaleFor(fontFamilyId)
    val us = if (fontFamilyId == "mono") 0.93f else 1.0f
    return Typography(
        displaySmall = TextStyle(fontFamily = displayFont, fontWeight = FontWeight.Bold, fontSize = (26f * ds).sp, lineHeight = (32f * ds).sp),
        headlineSmall = TextStyle(fontFamily = displayFont, fontWeight = FontWeight.Bold, fontSize = (22f * ds).sp, lineHeight = (28f * ds).sp),
        titleLarge = TextStyle(fontFamily = displayFont, fontWeight = FontWeight.Bold, fontSize = (20f * ds).sp, lineHeight = (26f * ds).sp),
        titleMedium = TextStyle(fontFamily = uiFont, fontWeight = FontWeight.SemiBold, fontSize = (15f * us).sp, lineHeight = (20f * us).sp),
        titleSmall = TextStyle(fontFamily = uiFont, fontWeight = FontWeight.SemiBold, fontSize = (13f * us).sp, lineHeight = (18f * us).sp),
        bodyLarge = TextStyle(fontFamily = uiFont, fontWeight = FontWeight.Normal, fontSize = (14f * us).sp, lineHeight = (20f * us).sp),
        bodyMedium = TextStyle(fontFamily = uiFont, fontWeight = FontWeight.Normal, fontSize = (13f * us).sp, lineHeight = (18f * us).sp),
        bodySmall = TextStyle(fontFamily = uiFont, fontWeight = FontWeight.Normal, fontSize = (12f * us).sp, lineHeight = (16f * us).sp),
        labelLarge = TextStyle(fontFamily = uiFont, fontWeight = FontWeight.SemiBold, fontSize = (12.5f * us).sp, lineHeight = (16f * us).sp),
        labelMedium = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"),
        labelSmall = TextStyle(fontFamily = KairoMonoFont, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 13.sp, fontFeatureSettings = "tnum")
    )
}

val KairoTypography = buildKairoTypography("sans")
val KairoMonoTypography = buildKairoTypography("mono")

/**
 * Configuración modular serializable en JSON para el Mini-Player (prueba piloto de CustomizableSection).
 */
@Immutable
data class MiniPlayerSectionConfig(
    val layoutStyle: String = "studio",         // compact | studio | telemetry
    val showPrevNext: Boolean = true,
    val showSeekbar: Boolean = true,
    val showQueue: Boolean = true,
    val showChipFormat: Boolean = true,
    val showChipBitDepth: Boolean = true,
    val showChipSampleRate: Boolean = true,
    val showChipDac: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("layoutStyle", layoutStyle)
        put("showPrevNext", showPrevNext)
        put("showSeekbar", showSeekbar)
        put("showQueue", showQueue)
        put("showChipFormat", showChipFormat)
        put("showChipBitDepth", showChipBitDepth)
        put("showChipSampleRate", showChipSampleRate)
        put("showChipDac", showChipDac)
    }

    companion object {
        fun fromJson(
            obj: JSONObject?,
            fallbackPrevNext: Boolean = true,
            fallbackSeekbar: Boolean = true,
            fallbackQueue: Boolean = true
        ): MiniPlayerSectionConfig {
            if (obj == null) {
                return MiniPlayerSectionConfig(
                    showPrevNext = fallbackPrevNext,
                    showSeekbar = fallbackSeekbar,
                    showQueue = fallbackQueue
                )
            }
            val rawLayout = obj.optString("layoutStyle", "studio")
            val safeLayout = if (rawLayout == "compact" || rawLayout == "studio" || rawLayout == "telemetry") rawLayout else "studio"
            return MiniPlayerSectionConfig(
                layoutStyle = safeLayout,
                showPrevNext = obj.optBoolean("showPrevNext", fallbackPrevNext),
                showSeekbar = obj.optBoolean("showSeekbar", fallbackSeekbar),
                showQueue = obj.optBoolean("showQueue", fallbackQueue),
                showChipFormat = obj.optBoolean("showChipFormat", true),
                showChipBitDepth = obj.optBoolean("showChipBitDepth", true),
                showChipSampleRate = obj.optBoolean("showChipSampleRate", true),
                showChipDac = obj.optBoolean("showChipDac", false)
            )
        }
    }
}

/**
 * Full persisted design configuration for the live Android Design Studio.
 */
data class KairoDesignConfig(
    val presetId: String = "kairo_expressive",
    val styleArchitecture: String = "kairo_expressive", // kairo_expressive | kairo_glass | kairo_studio | kairo_amoled
    val glassLevel: String = "frosted",                 // flat | frosted | liquid
    val surfaceTheme: String = "obsidian",          // 15 cohesive dark surface worlds
    val surfaceMaterial: String = "normal",         // normal | liquid_glass | glossy_2000s | frosted_acrylic | smoked_glass | holo_prism
    val accentArgb: Long = 0xFFF26B3AL,
    val cornerRadiusDp: Float = 18f,                // 0f..24f
    val borderStrength: String = "none",            // none | subtle | strong
    val fontFamilyId: String = "geometric",         // sans | geometric | editorial | mono | cyber | impact | pixel | arcade | crt
    val navBarStyle: String = "capsule",            // capsule | docked | minimal
    val navLabelMode: String = "active_only",       // active_only | always | icons_only
    val hideChromeOnScroll: Boolean = true,
    val hideBottomBarOnScroll: Boolean = false,
    val miniShowPrevNext: Boolean = true,
    val miniShowSeekbar: Boolean = true,
    val miniShowQueue: Boolean = true,
    val miniPlayerSection: MiniPlayerSectionConfig = MiniPlayerSectionConfig(),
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
    val glassTintLevel: Float = 0.50f,              // 0f (Claro) .. 1f (Tintado alto contraste)
    val listDensity: String = "comfortable",        // compact | comfortable | spacious
    val showQualityBadges: Boolean = true,
    val showPlayingEqBars: Boolean = true,
    val animationsMode: String = "expressive"       // expressive | subtle | reduced
) {
    val isExpressive: Boolean get() = styleArchitecture == "kairo_expressive"
    val isGlass: Boolean get() = styleArchitecture == "kairo_glass"
    val isStudio: Boolean get() = styleArchitecture == "kairo_studio"
    val isAmoled: Boolean get() = styleArchitecture == "kairo_amoled"
    val tonalContainment: Boolean get() = isExpressive || isAmoled
    val expressiveMotion: Boolean get() = isExpressive && animationsMode != "reduced"
    val isLiveGlassBlurActive: Boolean get() = (isGlass || surfaceMaterial != "normal") && glassLevel != "flat"
    val useMonoTypography: Boolean
        get() = fontFamilyId == "mono" || fontFamilyId == "pixel" || fontFamilyId == "arcade" || fontFamilyId == "crt"
    val accentColor: Color get() = Color(accentArgb.toInt())
    // Cruce exacto WCAG entre #0D0E11 y #F8F8FA es Y = 0.1821 (corte en 0.185f)
    val onAccentColor: Color get() = if (accentColor.luminance() > 0.185f) Color(0xFF0D0E11) else Color(0xFFF8F8FA)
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
        val savedPreset = sp.getString("preset_id", "kairo_expressive") ?: "kairo_expressive"
        val savedSurface = sp.getString("surface_theme", "obsidian") ?: "obsidian"
        val savedMat = sp.getString("surface_material", "normal") ?: "normal"
        val rawArch = sp.getString("style_architecture", null)
        val migratedArch = when (rawArch) {
            "kairo_expressive", "kairo_glass", "kairo_studio", "kairo_amoled" -> rawArch
            else -> when {
                savedSurface == "amoled" -> "kairo_amoled"
                savedMat != "normal" -> "kairo_glass"
                savedPreset == "expressive" || savedPreset == "kairo_expressive" -> "kairo_expressive"
                else -> "kairo_studio"
            }
        }
        val savedGlassLevel = sp.getString("glass_level", "frosted")
            ?.takeIf { it == "flat" || it == "frosted" || it == "liquid" } ?: "frosted"
        val legacyPrevNext = sp.getBoolean("mini_show_prev_next", true)
        val legacySeekbar = sp.getBoolean("mini_show_seekbar", true)
        val legacyQueue = sp.getBoolean("mini_show_queue", true)
        val miniJsonRaw = sp.getString("mini_player_section_json", null)
        val miniSection = try {
            MiniPlayerSectionConfig.fromJson(
                if (miniJsonRaw.isNullOrBlank()) null else JSONObject(miniJsonRaw),
                fallbackPrevNext = legacyPrevNext,
                fallbackSeekbar = legacySeekbar,
                fallbackQueue = legacyQueue
            )
        } catch (_: Exception) {
            MiniPlayerSectionConfig(
                showPrevNext = legacyPrevNext,
                showSeekbar = legacySeekbar,
                showQueue = legacyQueue
            )
        }
        config = KairoDesignConfig(
            presetId = savedPreset,
            styleArchitecture = migratedArch,
            glassLevel = savedGlassLevel,
            surfaceTheme = savedSurface,
            surfaceMaterial = savedMat,
            accentArgb = sp.getLong("accent_argb", 0xFFF26B3AL),
            cornerRadiusDp = sp.getFloat("corner_radius_dp", 18f).coerceIn(0f, 24f),
            borderStrength = sp.getString("border_strength", if (migratedArch == "kairo_expressive" || migratedArch == "kairo_amoled") "none" else "subtle") ?: "none",
            fontFamilyId = resolvedFont,
            navBarStyle = sp.getString("nav_bar_style", "capsule") ?: "capsule",
            navLabelMode = sp.getString("nav_label_mode", "active_only") ?: "active_only",
            hideChromeOnScroll = sp.getBoolean("hide_chrome_on_scroll", true),
            hideBottomBarOnScroll = false,
            miniShowPrevNext = miniSection.showPrevNext,
            miniShowSeekbar = miniSection.showSeekbar,
            miniShowQueue = miniSection.showQueue,
            miniPlayerSection = miniSection,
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
            glassTintLevel = sp.getFloat("glass_tint_level", 0.50f).coerceIn(0f, 1f),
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
                glassTintLevel = it.glassTintLevel.coerceIn(0f, 1f),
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

    fun updateMiniPlayerSection(
        context: Context,
        transform: (MiniPlayerSectionConfig) -> MiniPlayerSectionConfig
    ) {
        update(context) { cur ->
            val updated = transform(cur.miniPlayerSection)
            cur.copy(
                miniPlayerSection = updated,
                miniShowPrevNext = updated.showPrevNext,
                miniShowSeekbar = updated.showSeekbar,
                miniShowQueue = updated.showQueue
            )
        }
    }

    fun resetMiniPlayerSection(context: Context) {
        updateMiniPlayerSection(context) { MiniPlayerSectionConfig() }
    }

    fun applyStyleArchitecture(context: Context, archId: String) {
        val cur = config
        val next = when (archId) {
            "kairo_expressive" -> cur.copy(
                styleArchitecture = "kairo_expressive",
                surfaceMaterial = "normal",
                borderStrength = "none",
                cornerRadiusDp = 18f,
                fontFamilyId = "geometric",
                npIconPack = "rounded",
                animationsMode = "expressive"
            )
            "kairo_glass" -> cur.copy(
                styleArchitecture = "kairo_glass",
                surfaceMaterial = if (cur.surfaceMaterial == "normal") "liquid_glass" else cur.surfaceMaterial,
                surfaceTheme = if (cur.surfaceTheme == "obsidian") "midnight" else cur.surfaceTheme,
                glassLevel = cur.glassLevel.takeIf { it == "flat" || it == "frosted" || it == "liquid" } ?: "frosted",
                borderStrength = "subtle",
                cornerRadiusDp = 20f,
                fontFamilyId = "geometric",
                npIconPack = "rounded",
                animationsMode = "subtle"
            )
            "kairo_amoled" -> cur.copy(
                styleArchitecture = "kairo_amoled",
                surfaceTheme = "amoled",
                surfaceMaterial = "normal",
                borderStrength = "none",
                cornerRadiusDp = 18f,
                fontFamilyId = "sans",
                npIconPack = "outlined"
            )
            else -> cur.copy(
                styleArchitecture = "kairo_studio",
                surfaceTheme = "obsidian",
                surfaceMaterial = "normal",
                borderStrength = "subtle",
                cornerRadiusDp = 6f,
                fontFamilyId = "sans",
                npIconPack = "rounded",
                animationsMode = "subtle"
            )
        }
        config = next
        persist(context, next)
    }

    fun applyPreset(context: Context, presetId: String) {
        val cur = config
        val next = when (presetId) {
            // ── Arquitecturas / Mundos Maestros ──
            "kairo_expressive" -> cur.copy(
                presetId = "kairo_expressive", styleArchitecture = "kairo_expressive", surfaceTheme = "obsidian", surfaceMaterial = "normal", accentArgb = 0xFFF26B3AL,
                cornerRadiusDp = 18f, borderStrength = "none", fontFamilyId = "geometric",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "immersive_bleed", npSeekbarStyle = "squiggly_wave", npIconPack = "rounded", npBackgroundStyle = "blur_vivid",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.85f, glassTintLevel = 0.50f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "expressive"
            )
            "kairo_studio" -> cur.copy(
                presetId = "kairo_studio", styleArchitecture = "kairo_studio", surfaceTheme = "obsidian", surfaceMaterial = "normal", accentArgb = 0xFFF26B3AL,
                cornerRadiusDp = 6f, borderStrength = "subtle", fontFamilyId = "sans",
                navBarStyle = "capsule", navLabelMode = "active_only",
                npLayoutStyle = "immersive_bleed", npSeekbarStyle = "smooth_pill", npIconPack = "rounded", npBackgroundStyle = "blur_vivid",
                npArtworkStyle = "rounded", npPlayStyle = "morphing_pill", npBlurIntensity = 0.85f, glassTintLevel = 0.50f,
                listDensity = "comfortable", showQualityBadges = true, showPlayingEqBars = true, animationsMode = "subtle"
            )
            // ── Moderno (5) ──
            "expressive" -> cur.copy(
                presetId = "expressive", styleArchitecture = "kairo_expressive", surfaceTheme = "obsidian", surfaceMaterial = "normal", accentArgb = 0xFFF26B3AL,
                cornerRadiusDp = 18f, borderStrength = "none", fontFamilyId = "geometric",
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
        }.let { mapped ->
            if (presetId == "kairo_expressive" || presetId == "kairo_studio" || presetId == "expressive") {
                mapped
            } else {
                val arch = when {
                    mapped.surfaceTheme == "amoled" -> "kairo_amoled"
                    mapped.surfaceMaterial != "normal" -> "kairo_glass"
                    presetId in setOf("modular_bento", "emerald") -> "kairo_expressive"
                    else -> "kairo_studio"
                }
                mapped.copy(styleArchitecture = arch)
            }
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
            .putString("style_architecture", c.styleArchitecture)
            .putString("glass_level", c.glassLevel)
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
            .putBoolean("mini_show_prev_next", c.miniPlayerSection.showPrevNext)
            .putBoolean("mini_show_seekbar", c.miniPlayerSection.showSeekbar)
            .putBoolean("mini_show_queue", c.miniPlayerSection.showQueue)
            .putString("mini_player_section_json", c.miniPlayerSection.toJson().toString())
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
            .putFloat("glass_tint_level", c.glassTintLevel)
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
    val Container: Dp get() = when (KairoDesignStore.config.styleArchitecture) {
        "kairo_studio" -> 8.dp
        "kairo_amoled" -> 18.dp
        else -> 22.dp
    }
    val Pill: Dp get() = if (KairoDesignStore.config.isStudio) 6.dp else 999.dp
    val Card: Dp get() {
        val r = KairoDesignStore.config.cornerRadiusDp
        return if (KairoDesignStore.config.isStudio) r.coerceIn(2f, 10f).dp else r.coerceIn(12f, 26f).dp
    }
    val Control: Dp get() {
        val r = KairoDesignStore.config.cornerRadiusDp
        return if (KairoDesignStore.config.isStudio) {
            if (r <= 0.5f) 0.dp else (r * 0.75f).coerceIn(2f, 8f).dp
        } else {
            (r * 0.85f).coerceIn(10f, 20f).dp
        }
    }
    val Artwork: Dp get() {
        val r = KairoDesignStore.config.cornerRadiusDp
        if (r <= 0.5f) return 0.dp
        return if (KairoDesignStore.config.isStudio) (r * 0.65f).coerceIn(2f, 8f).dp else (r * 0.72f).coerceIn(8f, 18f).dp
    }
    val Dialog: Dp get() = if (KairoDesignStore.config.isStudio) 8.dp else (KairoDesignStore.config.cornerRadiusDp + 4f).coerceIn(16f, 28f).dp
}

data class KairoTonalPalette(
    val bg: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val secondaryContainer: Color,
    val textOnSecondaryContainer: Color,
    val primary: Color,
    val textOnPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val outlineSubtle: Color,
    val outlineStrong: Color
)

private data class TonalCacheKey(
    val seedArgb: Int,
    val arch: String,
    val theme: String,
    val border: String,
    val glassLevel: String,
    val dynamicEnabled: Boolean
)

/**
 * Reactive palette driven live by KairoDesignStore with O(1) cached OKLCH 5-step
 * tonal ladder, 4 closed style architectures, and WCAG 2.2 AA+ auto-contrast.
 */
object HiFiColors {
    @Volatile private var cachedKey: TonalCacheKey? = null
    @Volatile private var cachedPalette: KairoTonalPalette? = null

    private fun mixColors(a: Color, b: Color, t: Float): Color {
        val u = t.coerceIn(0f, 1f)
        return Color(
            red = a.red * (1f - u) + b.red * u,
            green = a.green * (1f - u) + b.green * u,
            blue = a.blue * (1f - u) + b.blue * u,
            alpha = 1f
        )
    }

    private fun rgbToOklch(col: Color): FloatArray {
        val rl = srgbToLinear(col.red)
        val gl = srgbToLinear(col.green)
        val bl = srgbToLinear(col.blue)
        val l = cbrt((0.4122214708f * rl + 0.5363325363f * gl + 0.0514459929f * bl).toDouble()).toFloat()
        val m = cbrt((0.2119034982f * rl + 0.6806995451f * gl + 0.1073969566f * bl).toDouble()).toFloat()
        val s = cbrt((0.0883024619f * rl + 0.2817188376f * gl + 0.6299787005f * bl).toDouble()).toFloat()
        val okL = 0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s
        val okA = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s
        val okB = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s
        return floatArrayOf(okL, kotlin.math.sqrt(okA * okA + okB * okB), atan2(okB.toDouble(), okA.toDouble()).toFloat())
    }

    private fun oklchColor(L: Float, targetC: Float, hRad: Double): Color {
        var lo = 0f
        var hi = targetC.coerceAtLeast(0f)
        repeat(12) {
            val mid = (lo + hi) * 0.5f
            val rgb = oklchToLinearSrgb(L, mid, hRad)
            if (rgb[0] in 0f..1f && rgb[1] in 0f..1f && rgb[2] in 0f..1f) lo = mid else hi = mid
        }
        val lin = oklchToLinearSrgb(L, lo, hRad)
        return Color(
            red = (linearToSrgb(lin[0]) * 255f).roundToInt().coerceIn(0, 255),
            green = (linearToSrgb(lin[1]) * 255f).roundToInt().coerceIn(0, 255),
            blue = (linearToSrgb(lin[2]) * 255f).roundToInt().coerceIn(0, 255)
        )
    }

    private fun ensureContrast(fg: Color, bg: Color, minRatio: Float, lighten: Boolean): Color {
        if (contrastRatio(fg, bg) >= minRatio) return fg
        val lch = rgbToOklch(fg)
        var curL = lch[0]
        var out = fg
        for (i in 0 until 16) {
            curL = if (lighten) (curL + 0.025f).coerceAtMost(0.96f) else (curL - 0.025f).coerceAtLeast(0.06f)
            val cand = oklchColor(curL, lch[1], lch[2].toDouble())
            out = cand
            if (contrastRatio(cand, bg) >= minRatio) return cand
        }
        return out
    }

    private fun bestInkOn(fill: Color): Color {
        val darkInk = Color(0xFF111216)
        val lightInk = Color(0xFFF8F8FA)
        return if (contrastRatio(fill, darkInk) >= contrastRatio(fill, lightInk)) darkInk else lightInk
    }

    private fun worldColors(theme: String): Array<Color> = when (theme) {
        "amoled"      -> arrayOf(Color(0xFF000000), Color(0xFF0B0C0E), Color(0xFF15161A), Color(0xFF1F2128), Color(0xFF353B48))
        "graphite"    -> arrayOf(Color(0xFF121214), Color(0xFF1A1B1F), Color(0xFF23252A), Color(0xFF262A34), Color(0xFF353B48))
        "midnight"    -> arrayOf(Color(0xFF0B0F19), Color(0xFF121826), Color(0xFF1A2236), Color(0xFF263147), Color(0xFF3A4A68))
        "frosted"     -> arrayOf(Color(0xFF101015), Color(0xFF1B1C24), Color(0xFF252732), Color(0xFF2A2D3A), Color(0xFF3C4154))
        "mica"        -> arrayOf(Color(0xFF14171E), Color(0xFF1D212B), Color(0xFF262C3A), Color(0xFF263147), Color(0xFF3A4A68))
        "slate"       -> arrayOf(Color(0xFF181A1F), Color(0xFF20232A), Color(0xFF2A2E38), Color(0xFF2D323E), Color(0xFF3E4554))
        "espresso"    -> arrayOf(Color(0xFF141210), Color(0xFF1E1B18), Color(0xFF282420), Color(0xFF332D27), Color(0xFF483F37))
        "plum"        -> arrayOf(Color(0xFF130D14), Color(0xFF1E1520), Color(0xFF291D2C), Color(0xFF34243A), Color(0xFF4A3352))
        "cyber"       -> arrayOf(Color(0xFF070B12), Color(0xFF0E1624), Color(0xFF152236), Color(0xFF1A2E47), Color(0xFF2B4D75))
        "forest"      -> arrayOf(Color(0xFF0D1410), Color(0xFF16221B), Color(0xFF1E2F25), Color(0xFF24382B), Color(0xFF375542))
        "indigo"      -> arrayOf(Color(0xFF0D0A1A), Color(0xFF17122B), Color(0xFF221B3D), Color(0xFF2F2552), Color(0xFF453778))
        "neon_void"   -> arrayOf(Color(0xFF080510), Color(0xFF120B24), Color(0xFF1C1238), Color(0xFF352063), Color(0xFF4D2E91))
        "arcade_navy" -> arrayOf(Color(0xFF070B1E), Color(0xFF10183B), Color(0xFF182457), Color(0xFF293D8A), Color(0xFF3B56BA))
        "crt_green"   -> arrayOf(Color(0xFF030A05), Color(0xFF08160C), Color(0xFF0E2414), Color(0xFF184523), Color(0xFF216332))
        else          -> arrayOf(Color(0xFF0D0E11), Color(0xFF14161B), Color(0xFF1C1F26), Color(0xFF262A34), Color(0xFF353B48))
    }

    private fun activePalette(): KairoTonalPalette {
        val cfg = KairoDesignStore.config
        val seed = if (dynamicAccentEnabled) (_dynamicAccent.value ?: cfg.accentColor) else cfg.accentColor
        val key = TonalCacheKey(
            seedArgb = seed.toArgb(),
            arch = cfg.styleArchitecture,
            theme = cfg.surfaceTheme,
            border = cfg.borderStrength,
            glassLevel = cfg.glassLevel,
            dynamicEnabled = dynamicAccentEnabled
        )
        val cur = cachedPalette
        if (cur != null && cachedKey == key) return cur

        val lch = rgbToOklch(seed)
        val neutralSeed = lch[1] < 0.03f
        val tintHue = if (neutralSeed) 4.4 else lch[2].toDouble()

        val pal = when (cfg.styleArchitecture) {
            "kairo_expressive" -> {
                val cBase = if (neutralSeed) 0.008f else 0.011f
                val cMid  = if (neutralSeed) 0.011f else 0.015f
                val cHigh = if (neutralSeed) 0.014f else 0.019f
                val bg = oklchColor(0.180f, cBase, tintHue)
                val low = oklchColor(0.218f, cMid, tintHue)
                val mid = oklchColor(0.246f, cMid, tintHue)
                val high = oklchColor(0.285f, cHigh, tintHue)
                val sec = oklchColor(0.352f, if (neutralSeed) 0.025f else (lch[1] * 0.42f).coerceIn(0.042f, 0.072f), tintHue)
                val priBase = if (dynamicAccentEnabled) oklchColor(lch[0].coerceIn(0.74f, 0.83f), lch[1].coerceIn(0.09f, 0.16f), lch[2].toDouble()) else seed
                val pri = ensureContrast(priBase, mid, 4.6f, true)
                KairoTonalPalette(
                    bg = bg, surfaceContainerLow = low, surfaceContainer = mid, surfaceContainerHigh = high,
                    secondaryContainer = sec,
                    textOnSecondaryContainer = ensureContrast(oklchColor(0.935f, (lch[1] * 0.25f).coerceIn(0.015f, 0.045f), tintHue), sec, 7.0f, true),
                    primary = pri, textOnPrimary = bestInkOn(pri),
                    textPrimary = oklchColor(0.955f, 0.008f, tintHue),
                    textSecondary = ensureContrast(oklchColor(0.835f, 0.012f, tintHue), high, 6.2f, true),
                    textMuted = ensureContrast(oklchColor(0.715f, 0.012f, tintHue), mid, 4.5f, true),
                    outlineSubtle = Color.Transparent,
                    outlineStrong = oklchColor(0.420f, cHigh, tintHue)
                )
            }
            "kairo_amoled" -> {
                val cLow = if (neutralSeed) 0f else 0.009f
                val low = oklchColor(0.135f, cLow, tintHue)
                val mid = oklchColor(0.175f, cLow, tintHue)
                val high = oklchColor(0.220f, cLow * 1.3f, tintHue)
                val sec = oklchColor(0.305f, if (neutralSeed) 0.015f else (lch[1] * 0.45f).coerceIn(0.038f, 0.068f), tintHue)
                val pri = ensureContrast(seed, mid, 4.8f, true)
                KairoTonalPalette(
                    bg = Color(0xFF000000), surfaceContainerLow = low, surfaceContainer = mid, surfaceContainerHigh = high,
                    secondaryContainer = sec,
                    textOnSecondaryContainer = ensureContrast(Color(0xFFF4F3F0), sec, 7.0f, true),
                    primary = pri, textOnPrimary = bestInkOn(pri),
                    textPrimary = Color(0xFFF4F3F0),
                    textSecondary = ensureContrast(Color(0xFFC6CAD4), high, 6.2f, true),
                    textMuted = ensureContrast(Color(0xFFA0A6B4), mid, 4.5f, true),
                    outlineSubtle = Color.Transparent,
                    outlineStrong = Color(0xFF3A3F4C)
                )
            }
            "kairo_glass" -> {
                val w = worldColors(if (cfg.surfaceTheme == "obsidian") "midnight" else cfg.surfaceTheme)
                val low = mixColors(w[0], w[1], 0.72f)
                val mid = w[1]
                val high = w[2]
                val sec = mixColors(high, seed, 0.24f)
                val pri = ensureContrast(seed, mid, 4.6f, true)
                KairoTonalPalette(
                    bg = w[0], surfaceContainerLow = low, surfaceContainer = mid, surfaceContainerHigh = high,
                    secondaryContainer = sec,
                    textOnSecondaryContainer = ensureContrast(Color(0xFFF4F5F8), sec, 7.0f, true),
                    primary = pri, textOnPrimary = bestInkOn(pri),
                    textPrimary = Color(0xFFF4F5F8),
                    textSecondary = ensureContrast(Color(0xFFC8CEDA), high, 6.2f, true),
                    textMuted = ensureContrast(Color(0xFFA0A8B8), mid, 4.5f, true),
                    outlineSubtle = if (cfg.borderStrength == "strong") w[4] else w[3],
                    outlineStrong = w[4]
                )
            }
            else -> { // kairo_studio
                val w = worldColors(cfg.surfaceTheme)
                val low = mixColors(w[0], w[1], 0.65f)
                val mid = w[1]
                val high = w[2]
                val sec = mixColors(mid, seed, 0.18f)
                val pri = ensureContrast(seed, mid, 4.5f, true)
                val outlineSub = when (cfg.borderStrength) {
                    "none" -> Color.Transparent
                    "strong" -> w[4]
                    else -> w[3]
                }
                val outlineStr = if (cfg.borderStrength == "strong") mixColors(w[4], Color.White, 0.16f) else w[4]
                KairoTonalPalette(
                    bg = w[0], surfaceContainerLow = low, surfaceContainer = mid, surfaceContainerHigh = high,
                    secondaryContainer = sec,
                    textOnSecondaryContainer = ensureContrast(Color(0xFFF1EFEA), sec, 7.0f, true),
                    primary = pri, textOnPrimary = bestInkOn(pri),
                    textPrimary = Color(0xFFF1EFEA),
                    textSecondary = ensureContrast(Color(0xFFC2C6D1), high, 6.2f, true),
                    textMuted = ensureContrast(Color(0xFF9CA2B0), mid, 4.5f, true),
                    outlineSubtle = outlineSub,
                    outlineStrong = outlineStr
                )
            }
        }
        cachedKey = key
        cachedPalette = pal
        return pal
    }

    val Background: Color get() = activePalette().bg
    val SurfaceContainerLow: Color get() = activePalette().surfaceContainerLow
    val SurfaceContainer: Color get() = activePalette().surfaceContainer
    val SurfaceContainerHigh: Color get() = activePalette().surfaceContainerHigh
    val SecondaryContainer: Color get() = activePalette().secondaryContainer
    val TextOnSecondaryContainer: Color get() = activePalette().textOnSecondaryContainer

    val Surface: Color get() = activePalette().surfaceContainer
    val SurfaceElevated: Color get() = activePalette().surfaceContainerHigh
    val GlassSurface: Color get() = SurfaceElevated.copy(alpha = 0.96f)
    val MiniPlayerBg: Color get() = SurfaceContainerHigh
    val BorderSubtle: Color get() = activePalette().outlineSubtle
    val BorderStrong: Color get() = activePalette().outlineStrong

    // Jerarquía de texto calibrada WCAG 2.2 AA+ / APCA Lc >= 60 sobre superficies elevadas
    val TextPrimary: Color get() = activePalette().textPrimary
    val TextSecondary: Color get() = activePalette().textSecondary
    val TextMuted: Color get() = activePalette().textMuted

    // Acento base + tinta automática WCAG
    val DefaultAccent: Color get() = KairoDesignStore.config.accentColor
    val AccentOnFill: Color get() = activePalette().textOnPrimary

    @Volatile var dynamicAccentEnabled: Boolean = false
        private set
    private val _dynamicAccent = mutableStateOf<Color?>(null)
    val AccentNowPlaying: Color get() = activePalette().primary

    // Luminancia relativa media [0..1] de la portada/favicon activo para scrim adaptativo de cristal
    private val _activeArtworkLuminance = mutableStateOf(0.08f)
    val activeArtworkLuminance: Float
        get() = _activeArtworkLuminance.value

    // Semántica LED de audio audiófilo (zona protegida)
    val AccentBitPerfect = Color(0xFF38C976)
    val AccentDsd        = Color(0xFFE5B546)
    val AccentPcm        = Color(0xFF5CA8FF)
    val BadgeHr          = Color(0xFFE5B546)
    val BadgeSq          = Color(0xFFCF86E6)
    val AccentWarning    = Color(0xFFF26B3A)
    val AccentError      = Color(0xFFC92A2A)
    val AccentErrorInk   = Color(0xFFFF7A7A) // Texto/icono de error legible (L* >= 70 sobre oscuro)

    fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = max(fg.luminance(), bg.luminance())
        val l2 = min(fg.luminance(), bg.luminance())
        return (l1 + 0.05f) / (l2 + 0.05f)
    }

    fun setDynamicAccentEnabled(enabled: Boolean) {
        dynamicAccentEnabled = enabled
        if (!enabled) _dynamicAccent.value = null
    }

    fun resetDynamicAccent() {
        _dynamicAccent.value = null
        _activeArtworkLuminance.value = 0.08f
    }

    private fun srgbToLinear(v: Float): Float =
        if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)

    private fun linearToSrgb(v: Float): Float {
        val c = v.coerceIn(0f, 1f)
        return if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
    }

    private fun oklchToLinearSrgb(L: Float, C: Float, hRad: Double): FloatArray {
        val a = (C * cos(hRad)).toFloat()
        val b = (C * sin(hRad)).toFloat()
        val l_ = L + 0.3963377774f * a + 0.2158037573f * b
        val m_ = L - 0.1055613458f * a - 0.0638541728f * b
        val s_ = L - 0.0894841775f * a - 1.2914855480f * b
        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_
        return floatArrayOf(
            +4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s,
            -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s,
            -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s
        )
    }

    fun updateDynamicAccentFromBitmap(bmp: Bitmap?) {
        if (bmp == null || bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) {
            _activeArtworkLuminance.value = 0.08f
            _dynamicAccent.value = null
            return
        }
        val swSrc = try {
            if (bmp.config == Bitmap.Config.HARDWARE) {
                bmp.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                bmp
            }
        } catch (_: Throwable) {
            _activeArtworkLuminance.value = 0.08f
            _dynamicAccent.value = null
            return
        }
        val scaled = try {
            Bitmap.createScaledBitmap(swSrc, 32, 32, true)
        } catch (_: Throwable) {
            if (swSrc !== bmp) swSrc.recycle()
            _activeArtworkLuminance.value = 0.08f
            _dynamicAccent.value = null
            return
        }

        val wPx = scaled.width
        val hPx = scaled.height
        val pixels = IntArray(wPx * hPx)
        try {
            scaled.getPixels(pixels, 0, wPx, 0, 0, wPx, hPx)
        } catch (_: Throwable) {
            if (scaled !== swSrc) scaled.recycle()
            if (swSrc !== bmp) swSrc.recycle()
            _activeArtworkLuminance.value = 0.08f
            _dynamicAccent.value = null
            return
        }
        if (scaled !== swSrc) scaled.recycle()
        if (swSrc !== bmp) swSrc.recycle()

        var sumLum = 0.0
        val count = pixels.size
        val binW = FloatArray(24)
        val binSin = DoubleArray(24)
        val binCos = DoubleArray(24)
        val binC = DoubleArray(24)
        var chromaticPixels = 0

        for (y in 0 until hPx) {
            val rowOff = y * wPx
            for (x in 0 until wPx) {
                val px = pixels[rowOff + x]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val rl = srgbToLinear(r / 255f)
                val gl = srgbToLinear(g / 255f)
                val bl = srgbToLinear(b / 255f)
                val yLin = 0.2126f * rl + 0.7152f * gl + 0.0722f * bl
                sumLum += yLin.toDouble()

                // Conversión sRGB lineal -> OKLab para histograma perceptual de 24 bins
                val l = cbrt((0.4122214708f * rl + 0.5363325363f * gl + 0.0514459929f * bl).toDouble()).toFloat()
                val m = cbrt((0.2119034982f * rl + 0.6806995451f * gl + 0.1073969566f * bl).toDouble()).toFloat()
                val s = cbrt((0.0883024619f * rl + 0.2817188376f * gl + 0.6299787005f * bl).toDouble()).toFloat()
                val okL = 0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s
                val okA = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s
                val okB = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s
                val okC = kotlin.math.sqrt(okA * okA + okB * okB)

                // Descartar neutros, negros profundos y blancos quemados
                if (okL < 0.16f || okL > 0.94f || okC < 0.045f) continue

                val hRad = atan2(okB.toDouble(), okA.toDouble())
                val hDeg = ((Math.toDegrees(hRad).toFloat()) + 360f) % 360f
                val bin = ((hDeg / 15f).toInt()).coerceIn(0, 23)

                val chromaW = (okC / 0.18f).coerceIn(0.15f, 1.80f)
                val lightW = (1f - abs(okL - 0.56f) * 1.15f).coerceIn(0.25f, 1.0f)
                val centerW = if (x in 5..26 && y in 5..26) 1.25f else 0.75f
                val w = chromaW * lightW * centerW

                binW[bin] += w
                binSin[bin] += w * sin(hRad)
                binCos[bin] += w * cos(hRad)
                binC[bin] += w * okC
                chromaticPixels++
            }
        }

        // Actualizar luminancia siempre (incluso con Dynamic Accent apagado) para blindar liquid_glass / glossy_2000s
        if (count > 0) {
            _activeArtworkLuminance.value = (sumLum / count.toDouble()).toFloat().coerceIn(0f, 1f)
        }

        // Portadas en blanco y negro / grises regresan limpiamente a DefaultAccent
        if (!dynamicAccentEnabled || chromaticPixels < 28) {
            _dynamicAccent.value = null
            return
        }

        // Suavizado circular de 3 bins vecinos (15° c/u) para evitar saltos por ruido
        var bestBin = -1
        var bestSmooth = -1f
        for (i in 0 until 24) {
            val prev = (i + 23) % 24
            val next = (i + 1) % 24
            val smooth = binW[i] + 0.5f * (binW[prev] + binW[next])
            if (smooth > bestSmooth) {
                bestSmooth = smooth
                bestBin = i
            }
        }

        if (bestBin < 0 || bestSmooth < 3.5f) {
            _dynamicAccent.value = null
            return
        }

        val prevB = (bestBin + 23) % 24
        val nextB = (bestBin + 1) % 24
        val totalSin = binSin[bestBin] + 0.5 * (binSin[prevB] + binSin[nextB])
        val totalCos = binCos[bestBin] + 0.5 * (binCos[prevB] + binCos[nextB])
        val totalC = binC[bestBin] + 0.5 * (binC[prevB] + binC[nextB])
        val totalW = binW[bestBin].toDouble() + 0.5 * (binW[prevB].toDouble() + binW[nextB].toDouble())
        if (totalW <= 1e-6) {
            _dynamicAccent.value = null
            return
        }

        val domRad = atan2(totalSin, totalCos)
        val hDeg = ((Math.toDegrees(domRad).toFloat()) + 360f) % 360f
        val coverChroma = (totalC / totalW).toFloat()

        // Banda (baseL, maxC) adaptada al ridge sRGB por región de tono: conserva el tono real sin lavado pastel
        val (baseL, maxC) = when {
            hDeg < 42f || hDeg >= 315f -> 0.65f to 0.21f // Rojo / Coral / Magenta
            hDeg < 75f -> 0.70f to 0.19f                 // Naranja / Ámbar
            hDeg < 115f -> 0.76f to 0.16f                // Amarillo / Dorado
            hDeg < 170f -> 0.71f to 0.17f                // Verde / Esmeralda
            hDeg < 215f -> 0.73f to 0.15f                // Turquesa / Cian
            hDeg < 275f -> 0.67f to 0.19f                // Azul / Índigo
            else -> 0.67f to 0.19f                       // Violeta / Púrpura
        }
        val targetC = (coverChroma * 1.18f).coerceIn(0.11f, maxC)

        // Verificación de contraste WCAG AA >= 4.6:1 sobre #0D0E11
        val bgObsidian = Color(0xFF0D0E11)
        var curL = baseL
        var chosen = DefaultAccent
        for (step in 0 until 8) {
            var lo = 0f
            var hi = targetC
            repeat(10) {
                val mid = (lo + hi) * 0.5f
                val rgb = oklchToLinearSrgb(curL, mid, domRad)
                if (rgb[0] in 0f..1f && rgb[1] in 0f..1f && rgb[2] in 0f..1f) lo = mid else hi = mid
            }
            val lin = oklchToLinearSrgb(curL, lo, domRad)
            val rOut = (linearToSrgb(lin[0]) * 255f).roundToInt().coerceIn(0, 255)
            val gOut = (linearToSrgb(lin[1]) * 255f).roundToInt().coerceIn(0, 255)
            val bOut = (linearToSrgb(lin[2]) * 255f).roundToInt().coerceIn(0, 255)
            val candidate = Color(rOut, gOut, bOut)
            chosen = candidate
            if (contrastRatio(candidate, bgObsidian) >= 4.6f) break
            curL = (curL + 0.02f).coerceAtMost(0.80f)
        }
        _dynamicAccent.value = chosen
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
        secondaryContainer = HiFiColors.SecondaryContainer,
        onSecondaryContainer = HiFiColors.TextOnSecondaryContainer,
        background = HiFiColors.Background,
        surface = HiFiColors.Surface,
        surfaceVariant = HiFiColors.SurfaceElevated,
        surfaceContainerLow = HiFiColors.SurfaceContainerLow,
        surfaceContainer = HiFiColors.SurfaceContainer,
        surfaceContainerHigh = HiFiColors.SurfaceContainerHigh,
        outlineVariant = HiFiColors.BorderSubtle,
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
