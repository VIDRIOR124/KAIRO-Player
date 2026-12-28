package com.hifi.dacplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoDesignConfig
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoFontOptions
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.KairoSansFont
import com.hifi.dacplayer.ui.theme.KairoUiFont
import com.hifi.dacplayer.ui.theme.kairoFontFamilyFor
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import kotlin.math.roundToInt

private data class DesignPresetSpec(
    val id: String,
    val category: String,
    val title: String,
    val subtitle: String,
    val bg: Color,
    val surface: Color,
    val accent: Color,
    val radius: Float,
    val fontFamilyId: String = "sans"
)

private val PRESET_CATEGORIES = listOf(
    "all" to "Todos (34)",
    "innovative" to "Inspiración",
    "modern" to "Moderno",
    "studio" to "Estudio Pro",
    "atmosphere" to "Atmósfera",
    "cyber" to "Cyber & Brutal",
    "retro" to "8/16-Bit & Retro"
)

private val MASTER_WORLD_IDS = listOf(
    "kairo_expressive",
    "kairo_studio",
    "sunset_poster",
    "warm_collector",
    "liquid_crystal",
    "amoled"
)

private data class StyleArchSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val bg: Color,
    val low: Color,
    val mid: Color,
    val high: Color,
    val acc: Color,
    val radius: Float
)

private val STYLE_ARCHITECTURES = listOf(
    StyleArchSpec("kairo_expressive", "KAIRO Expressive", "Tonal · Rail · Píldoras", Color(0xFF111216), Color(0xFF191B22), Color(0xFF21242D), Color(0xFF2B2F3B), Color(0xFFF26B3A), 18f),
    StyleArchSpec("kairo_glass", "KAIRO Liquid Glass", "Cristal · Scrim · Aire", Color(0xFF0B0F19), Color(0xFF111726), Color(0xFF151D2E), Color(0xFF1E2940), Color(0xFF7CE8FF), 20f),
    StyleArchSpec("kairo_studio", "KAIRO Studio Pro", "Mate · Líneas 1dp · Precisión", Color(0xFF0D0E11), Color(0xFF111317), Color(0xFF14161B), Color(0xFF1C1F26), Color(0xFFE65C2E), 6f),
    StyleArchSpec("kairo_amoled", "KAIRO AMOLED", "Negro puro · Nocturno", Color(0xFF000000), Color(0xFF0B0C10), Color(0xFF12141A), Color(0xFF1B1E27), Color(0xFFF1EFEA), 18f)
)

private val MASTER_WORLD_LABELS = mapOf(
    "kairo_expressive" to ("KAIRO Expressive" to "Tonal · Default"),
    "kairo_studio" to ("KAIRO Estudio" to "Neo-Hardware · Mate"),
    "sunset_poster" to ("Póster Atmosférico" to "Full-bleed · Dinámico"),
    "warm_collector" to ("Galería Vinilo" to "Espresso · Disco"),
    "liquid_crystal" to ("Cristal Líquido" to "Óptica adaptativa"),
    "amoled" to ("Tinta OLED Pura" to "Negro puro · Nocturno")
)

private val DESIGN_PRESETS = listOf(
    // Arquitecturas / Mundos Maestros
    DesignPresetSpec("kairo_expressive", "modern", "KAIRO Expressive", "Tonal · Rail · Píldoras", Color(0xFF111216), Color(0xFF21242D), Color(0xFFF26B3A), 18f, fontFamilyId = "geometric"),
    DesignPresetSpec("kairo_studio", "studio", "KAIRO Estudio", "Obsidiana · Mate · Naranja señal", Color(0xFF0D0E11), Color(0xFF191B1F), Color(0xFFF26B3A), 6f, fontFamilyId = "sans"),
    // Inspiración & Innovadores (9)
    DesignPresetSpec("sunset_poster", "innovative", "Atardecer Póster", "Full-bleed · Cristal Líquido", Color(0xFF130D14), Color(0xFF291D2C), Color(0xFFFFAEBC), 22f, fontFamilyId = "geometric"),
    DesignPresetSpec("liquid_crystal", "innovative", "Cristal Líquido", "Refractivo · Parallax vivo", Color(0xFF0E141B), Color(0xFF1F2B38), Color(0xFF7CE8FF), 22f, fontFamilyId = "geometric"),
    DesignPresetSpec("glossy_2000s", "innovative", "Cristal 2000s", "Brillo espejo · Translúcido", Color(0xFF0A1424), Color(0xFF182A46), Color(0xFF38C6FF), 16f, fontFamilyId = "sans"),
    DesignPresetSpec("prism_iridescent", "innovative", "Prisma Iridescente", "Borde espectral · Blur vivo", Color(0xFF0E0A1D), Color(0xFF211A3B), Color(0xFFB388FF), 20f, fontFamilyId = "geometric"),
    DesignPresetSpec("amber_drawer", "innovative", "Tarjeta & Letras", "Cálido · Panel inferior", Color(0xFF141210), Color(0xFF282420), Color(0xFFF4D06F), 14f),
    DesignPresetSpec("analog_tape", "innovative", "Casete 1989", "Carretes vivos · Analógico", Color(0xFF121214), Color(0xFF23252A), Color(0xFFFF8C42), 8f, fontFamilyId = "mono"),
    DesignPresetSpec("modular_bento", "innovative", "Bento Estudio", "Bloques de telemetría", Color(0xFF181A1F), Color(0xFF2A2E38), Color(0xFF7CE8FF), 16f, fontFamilyId = "geometric"),
    DesignPresetSpec("hairline_nordic", "innovative", "Trazo Nórdico", "Línea fina · Puntos", Color(0xFF000000), Color(0xFF15161A), Color(0xFFE8ECF2), 12f),
    DesignPresetSpec("glass_vinyl", "innovative", "Vinilo Cristal", "Disco giratorio · Menta", Color(0xFF101015), Color(0xFF252732), Color(0xFF7FFFD4), 20f, fontFamilyId = "editorial"),
    // Moderno (5)
    DesignPresetSpec("expressive", "modern", "Material Orgánico", "Suave · Cápsula viva", Color(0xFF0D0E11), Color(0xFF1C1F26), Color(0xFFF26B3A), 18f, fontFamilyId = "geometric"),
    DesignPresetSpec("frosted_glass", "modern", "Cristal Translúcido", "Blur total · Carmesí", Color(0xFF101015), Color(0xFF252732), Color(0xFFFF4D6D), 16f),
    DesignPresetSpec("acrylic_mica", "modern", "Mica & Acrílico", "Plano frío · Cielo", Color(0xFF14171E), Color(0xFF262C3A), Color(0xFF60CDFF), 8f),
    DesignPresetSpec("one_reach", "modern", "Alcance Curvo", "Espacioso · Redondo", Color(0xFF000000), Color(0xFF15161A), Color(0xFF3E91FF), 24f, fontFamilyId = "geometric"),
    DesignPresetSpec("dot_matrix", "modern", "Matriz Monocroma", "Mono · Alto contraste", Color(0xFF000000), Color(0xFF15161A), Color(0xFFE52421), 20f, fontFamilyId = "mono"),
    // Estudio Pro (4)
    DesignPresetSpec("braun", "studio", "Consola Anodizada", "Recto · Instrumento", Color(0xFF121214), Color(0xFF23252A), Color(0xFFE65C2E), 4f, fontFamilyId = "mono"),
    DesignPresetSpec("pure_utility", "studio", "Compacto de Precisión", "Ultra-denso · Sobrio", Color(0xFF181A1F), Color(0xFF2A2E38), Color(0xFFA8B5C8), 2f, fontFamilyId = "mono"),
    DesignPresetSpec("warm_collector", "studio", "Estantería Cálida", "Espresso · Disco giratorio", Color(0xFF141210), Color(0xFF282420), Color(0xFFE5B546), 10f, fontFamilyId = "editorial"),
    DesignPresetSpec("emerald", "studio", "Cabina Mastering", "Equilibrado · Verde", Color(0xFF121214), Color(0xFF23252A), Color(0xFF38C976), 12f),
    // Atmósfera (3)
    DesignPresetSpec("amoled", "atmosphere", "Tinta OLED Pura", "Negro absoluto · Blanco", Color(0xFF000000), Color(0xFF15161A), Color(0xFFFFFFFF), 18f),
    DesignPresetSpec("ocean", "atmosphere", "Océano Profundo", "Azul noche · Glow", Color(0xFF0B0F19), Color(0xFF1A2236), Color(0xFF56B4FF), 18f, fontFamilyId = "geometric"),
    DesignPresetSpec("velvet", "atmosphere", "Terciopelo Nocturno", "Ciruela · Disco giratorio", Color(0xFF130D14), Color(0xFF291D2C), Color(0xFFFF8AB8), 22f, fontFamilyId = "editorial"),
    // Cyber & Brutal (6)
    DesignPresetSpec("tactical_hud", "cyber", "HUD Táctico", "Grid neón · Cian", Color(0xFF070B12), Color(0xFF152236), Color(0xFF00F0FF), 3f, fontFamilyId = "cyber"),
    DesignPresetSpec("cyber_2099", "cyber", "Distrito Neón", "Amarillo ácido · HUD", Color(0xFF080510), Color(0xFF1C1238), Color(0xFFFCEE0A), 2f, fontFamilyId = "cyber"),
    DesignPresetSpec("acid_brutal", "cyber", "Ácido Brutalista", "0px · Lima extremo", Color(0xFF000000), Color(0xFF15161A), Color(0xFFCCFF00), 0f, fontFamilyId = "impact"),
    DesignPresetSpec("mech_cockpit", "cyber", "Cabina Mecha", "Naranja industrial · Grid", Color(0xFF121214), Color(0xFF23252A), Color(0xFFFF6B00), 2f, fontFamilyId = "cyber"),
    DesignPresetSpec("blood_moon", "cyber", "Carmesí Extremo", "Impacto · Láser rojo", Color(0xFF000000), Color(0xFF15161A), Color(0xFFFF0F39), 2f, fontFamilyId = "impact"),
    DesignPresetSpec("crimson_phantom", "cyber", "Estilizado Urbano", "Corte recto · Escarlata", Color(0xFF000000), Color(0xFF15161A), Color(0xFFFF2A42), 4f, fontFamilyId = "impact"),
    // 8/16-Bit & Retro (6)
    DesignPresetSpec("pixel_8bit", "retro", "Cartucho 8-Bit", "0px · Pixel puro", Color(0xFF000000), Color(0xFF15161A), Color(0xFFFF3864), 0f, fontFamilyId = "pixel"),
    DesignPresetSpec("arcade_16bit", "retro", "Arcade 16-Bit", "Azul gabinete · Dorado", Color(0xFF070B1E), Color(0xFF182457), Color(0xFFFFD13B), 2f, fontFamilyId = "arcade"),
    DesignPresetSpec("crt_phosphor", "retro", "Terminal CRT", "Fósforo verde · Scanlines", Color(0xFF030A05), Color(0xFF0E2414), Color(0xFF00FF66), 0f, fontFamilyId = "crt"),
    DesignPresetSpec("handheld_retro", "retro", "Consola Portátil", "Verde LCD · Retro", Color(0xFF0D1410), Color(0xFF1E2F25), Color(0xFFB8E986), 8f, fontFamilyId = "pixel"),
    DesignPresetSpec("vapor_drive", "retro", "Turbo 1984", "Magenta · Grid neón", Color(0xFF080510), Color(0xFF1C1238), Color(0xFFFF2EC4), 6f, fontFamilyId = "cyber"),
    DesignPresetSpec("synth_arcade", "retro", "Neón Nocturno", "Índigo · Violeta", Color(0xFF0D0A1A), Color(0xFF221B3D), Color(0xFFC77DFF), 16f, fontFamilyId = "cyber")
)

private val SURFACE_WORLD_GROUPS = listOf(
    "Neutras" to listOf(
        "obsidian" to "Obsidiana",
        "amoled" to "OLED Puro",
        "graphite" to "Grafito",
        "slate" to "Pizarra",
        "espresso" to "Espresso"
    ),
    "Nocturnas" to listOf(
        "midnight" to "Azul Noche",
        "frosted" to "Cristal",
        "mica" to "Mica",
        "plum" to "Ciruela",
        "indigo" to "Índigo"
    ),
    "Tácticas & Retro" to listOf(
        "cyber" to "Cibernético",
        "forest" to "Bosque",
        "neon_void" to "Vacío Neón",
        "arcade_navy" to "Azul Arcade",
        "crt_green" to "Fósforo CRT"
    )
)

private val ACCENT_SWATCHES = listOf(
    0xFFF26B3AL, // Signal Orange
    0xFFFFFFFFL, // Pure White
    0xFF56B4FFL, // Sky Blue
    0xFF38C976L, // Signal Green
    0xFFE5B546L, // Obi Gold
    0xFFFF8AB8L, // Sakura Pink
    0xFFB388FFL, // Lavender
    0xFF00F0FFL, // Cyber Cyan
    0xFFFF2A42L, // Scarlet
    0xFFB8E986L  // Phosphor Lime
)

private val RAINBOW_COLORS = listOf(
    Color(0xFFFF4D4D),
    Color(0xFFFFB84D),
    Color(0xFFFFFF4D),
    Color(0xFF4DFF88),
    Color(0xFF4DD2FF),
    Color(0xFF4D6AFF),
    Color(0xFFC24DFF),
    Color(0xFFFF4DA6),
    Color(0xFFFF4D4D)
)

@Composable
fun DesignCustomizationScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg = KairoDesignStore.config
    val hsv = KairoDesignStore.toHsv(cfg.accentArgb)
    var activeStudioTab by remember { mutableStateOf(0) }
    var previewLightBackdrop by remember { mutableStateOf(false) }
    var showFullCatalog by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("all") }
    val visiblePresets = remember(selectedCategory) {
        if (selectedCategory == "all") DESIGN_PRESETS
        else DESIGN_PRESETS.filter { it.category == selectedCategory }
    }
    val masterWorlds = remember {
        MASTER_WORLD_IDS.mapNotNull { id -> DESIGN_PRESETS.firstOrNull { it.id == id } }
    }

    val designMetrics = rememberKairoWindowMetrics()
    val topInset = LocalKairoTopBarInset.current
    val hPad = if (designMetrics.isNarrowPhone) 12.dp else 16.dp
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = designMetrics.contentMaxWidth)
                .fillMaxHeight()
                .padding(top = topInset + 6.dp)
        ) {
            // ── Zona Superior Fija (Sticky Live Stage) ────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StickyLiveDesignStage(
                    cfg = cfg,
                    uiState = uiState,
                    previewLightBackdrop = previewLightBackdrop,
                    onToggleBackdrop = { previewLightBackdrop = !previewLightBackdrop },
                    onAutoCalibrate = {
                        KairoDesignStore.update(context) { cur ->
                            cur.copy(glassTintLevel = cur.glassTintLevel.coerceAtLeast(0.72f))
                        }
                    },
                    onReset = {
                        KairoDesignStore.reset(context)
                        controller.setDynamicAccentEnabled(false)
                    }
                )

                // 3 Pestañas Progresivas en la zona cómoda del pulgar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .kairoMaterialSurface(
                            shape = RoundedCornerShape(KairoRadii.Control),
                            baseColor = HiFiColors.Surface,
                            accentTint = HiFiColors.AccentNowPlaying,
                            borderColor = HiFiColors.BorderSubtle,
                            isControl = true
                        )
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        "Mundos" to Icons.Rounded.Palette,
                        "Atmósfera" to Icons.Rounded.AutoAwesome,
                        "Precisión" to Icons.Rounded.Tune
                    ).forEachIndexed { idx, (label, icon) ->
                        val sel = activeStudioTab == idx
                        val bg by animateColorAsState(
                            if (sel) HiFiColors.AccentNowPlaying else Color.Transparent,
                            tween(180),
                            label = "studioTabBg"
                        )
                        val fg by animateColorAsState(
                            if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                            tween(180),
                            label = "studioTabFg"
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(KairoRadii.Control))
                                .background(bg)
                                .clickable { activeStudioTab = idx }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = label,
                                color = fg,
                                fontFamily = KairoUiFont,
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // ── Área Desplazable Progresiva (debajo del escenario fijo) ──────────
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = hPad, end = hPad, top = 2.dp, bottom = 176.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeStudioTab) {
                    // ═══ TAB 0: MUNDOS (4 Arquitecturas + Nivel de Cristal + 6 Maestros + cajón 35 estilos) ═══
                    0 -> {
                        StudioSectionCard(
                            title = "ARQUITECTURAS DE ESTILO (4)",
                            subtitle = "Contrato cerrado con escalera tonal OKLCH de 5 niveles y contraste AA+"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                STYLE_ARCHITECTURES.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { arch ->
                                            val sel = cfg.styleArchitecture == arch.id
                                            Surface(
                                                onClick = { KairoDesignStore.applyStyleArchitecture(context, arch.id) },
                                                shape = RoundedCornerShape(arch.radius.coerceIn(6f, 16f).dp),
                                                color = arch.low,
                                                border = BorderStroke(
                                                    width = if (sel) 2.dp else if (cfg.tonalContainment) 0.dp else 1.dp,
                                                    color = if (sel) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.10f)
                                                ),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            arch.title,
                                                            color = Color(0xFFF1EFEA),
                                                            fontFamily = KairoUiFont,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        if (sel) {
                                                            Icon(Icons.Rounded.CheckCircle, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(15.dp))
                                                        }
                                                    }
                                                    Text(
                                                        arch.subtitle,
                                                        color = Color(0xFFC2C6D1),
                                                        fontFamily = KairoUiFont,
                                                        fontSize = 9.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                        listOf(arch.bg, arch.low, arch.mid, arch.high, arch.acc).forEachIndexed { i, sw ->
                                                            Box(
                                                                Modifier
                                                                    .width(if (i == 4) 20.dp else 14.dp)
                                                                    .height(7.dp)
                                                                    .clip(RoundedCornerShape(3.dp))
                                                                    .background(sw)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (cfg.isGlass) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        "NIVEL DE CRISTAL",
                                        color = HiFiColors.TextMuted,
                                        fontFamily = KairoMonoFont,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            Triple("flat", "Plano", Icons.Rounded.Contrast),
                                            Triple("frosted", "Esmerilado", Icons.Rounded.BlurOn),
                                            Triple("liquid", "Líquido", Icons.Rounded.AutoAwesome)
                                        ).forEach { (gId, gLbl, gIc) ->
                                            val sel = cfg.glassLevel == gId
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(CircleShape)
                                                    .background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                                    .clickable { KairoDesignStore.update(context) { it.copy(glassLevel = gId) } }
                                                    .padding(vertical = 7.dp, horizontal = 6.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(gIc, null, tint = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(gLbl, color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        StudioSectionCard(
                            title = "MUNDOS MAESTROS (6)",
                            subtitle = "Identidades curadas con contraste y jerarquía garantizados"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                masterWorlds.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        pair.forEach { preset ->
                                            val active = cfg.presetId == preset.id
                                            val (mTitle, mSub) = MASTER_WORLD_LABELS[preset.id] ?: (preset.title to preset.subtitle)
                                            val pFont = kairoFontFamilyFor(preset.fontFamilyId)
                                            val cardShape = RoundedCornerShape(KairoRadii.Card)
                                            Surface(
                                                onClick = { KairoDesignStore.applyPreset(context, preset.id) },
                                                shape = cardShape,
                                                color = preset.surface,
                                                border = BorderStroke(
                                                    width = if (active) 2.dp else 1.dp,
                                                    color = if (active) preset.accent else Color.White.copy(alpha = 0.12f)
                                                ),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(7.dp)
                                                ) {
                                                    // Muestra visual compacta del mundo
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(42.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(
                                                                Brush.linearGradient(
                                                                    listOf(preset.bg, preset.accent.copy(alpha = 0.24f))
                                                                )
                                                            )
                                                            .padding(7.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth().align(Alignment.Center),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Box(
                                                                Modifier
                                                                    .size(20.dp)
                                                                    .clip(RoundedCornerShape(if (preset.radius <= 4f) 2.dp else 6.dp))
                                                                    .background(preset.accent)
                                                            )
                                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                                Box(Modifier.fillMaxWidth(0.85f).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.8f)))
                                                                Box(Modifier.fillMaxWidth(0.55f).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f)))
                                                            }
                                                            if (active) {
                                                                Icon(Icons.Rounded.Check, null, tint = preset.accent, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }
                                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                        Text(
                                                            mTitle,
                                                            color = Color.White,
                                                            fontFamily = pFont,
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            mSub,
                                                            color = HiFiColors.TextSecondary,
                                                            fontFamily = KairoUiFont,
                                                            fontSize = 9.5.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Cajón plegable con la colección completa (todos los 33+ estilos retro/cyber/cristal preservados)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .kairoMaterialSurface(
                                    shape = RoundedCornerShape(KairoRadii.Card),
                                    baseColor = HiFiColors.Surface,
                                    accentTint = HiFiColors.AccentNowPlaying,
                                    borderColor = HiFiColors.BorderSubtle
                                )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showFullCatalog = !showFullCatalog },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "COLECCIÓN COMPLETA & RETRO (${DESIGN_PRESETS.size})",
                                            color = HiFiColors.AccentNowPlaying,
                                            fontFamily = KairoMonoFont,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Cristal 2000s, Prisma, Casete, Cyber y 8/16-Bit (fuente UI protegida)",
                                            color = HiFiColors.TextMuted,
                                            fontFamily = KairoUiFont,
                                            fontSize = 10.5.sp
                                        )
                                    }
                                    Icon(
                                        imageVector = if (showFullCatalog) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = HiFiColors.TextSecondary
                                    )
                                }

                                if (showFullCatalog) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        PRESET_CATEGORIES.forEach { (catId, catLabel) ->
                                            val sel = selectedCategory == catId
                                            val bg by animateColorAsState(
                                                if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                                                tween(160),
                                                label = "catBg"
                                            )
                                            val fg by animateColorAsState(
                                                if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                                tween(160),
                                                label = "catFg"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(bg)
                                                    .border(1.dp, if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, CircleShape)
                                                    .clickable { selectedCategory = catId }
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Text(catLabel, color = fg, fontFamily = KairoUiFont, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        visiblePresets.forEach { preset ->
                                            val active = cfg.presetId == preset.id
                                            val shapeR = if (preset.radius <= 0.5f) 0.dp else (preset.radius * 0.7f).coerceIn(2f, 18f).dp
                                            val pFont = kairoFontFamilyFor(preset.fontFamilyId)
                                            val pBadge = when (preset.fontFamilyId) {
                                                "pixel" -> "8-BIT"
                                                "arcade" -> "16-BIT"
                                                "cyber" -> "CYBER"
                                                "impact" -> "BRUTAL"
                                                "crt" -> "CRT"
                                                "mono" -> "MONO"
                                                "editorial" -> "SERIF"
                                                else -> ""
                                            }
                                            Surface(
                                                onClick = { KairoDesignStore.applyPreset(context, preset.id) },
                                                shape = RoundedCornerShape(shapeR),
                                                color = preset.surface,
                                                border = BorderStroke(
                                                    width = if (active) 2.dp else 1.dp,
                                                    color = if (active) preset.accent else Color.White.copy(alpha = 0.12f)
                                                ),
                                                modifier = Modifier.width(152.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(if (preset.radius <= 0.5f) 0.dp else (preset.radius * 0.45f).coerceIn(2f, 12f).dp))
                                                            .background(preset.bg)
                                                            .padding(7.dp),
                                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Box(
                                                                Modifier
                                                                    .size(16.dp)
                                                                    .clip(RoundedCornerShape(if (preset.radius <= 0.5f) 0.dp else (preset.radius * 0.35f).coerceIn(2f, 8f).dp))
                                                                    .background(preset.accent.copy(alpha = 0.85f))
                                                            )
                                                            Box(
                                                                Modifier
                                                                    .width(44.dp)
                                                                    .height(5.dp)
                                                                    .clip(if (preset.radius <= 0.5f) RoundedCornerShape(0.dp) else CircleShape)
                                                                    .background(Color.White.copy(alpha = 0.25f))
                                                            )
                                                            Box(
                                                                Modifier
                                                                    .width(20.dp)
                                                                    .height(9.dp)
                                                                    .clip(RoundedCornerShape(if (preset.radius <= 0.5f) 0.dp else (preset.radius * 0.4f).coerceIn(2f, 6f).dp))
                                                                    .background(preset.accent)
                                                            )
                                                        }
                                                        Box(
                                                            Modifier
                                                                .fillMaxWidth(0.75f)
                                                                .height(3.dp)
                                                                .clip(if (preset.radius <= 0.5f) RoundedCornerShape(0.dp) else CircleShape)
                                                                .background(preset.accent.copy(alpha = 0.55f))
                                                        )
                                                    }

                                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                preset.title,
                                                                color = Color.White,
                                                                fontSize = when (preset.fontFamilyId) {
                                                                    "arcade" -> 8.2.sp
                                                                    "pixel" -> 9.2.sp
                                                                    "crt" -> 13.5.sp
                                                                    else -> 11.5.sp
                                                                },
                                                                fontWeight = FontWeight.Bold,
                                                                fontFamily = pFont,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            if (pBadge.isNotEmpty()) {
                                                                Text(
                                                                    pBadge,
                                                                    color = preset.accent,
                                                                    fontFamily = KairoMonoFont,
                                                                    fontSize = 7.5.sp,
                                                                    fontWeight = FontWeight.Bold
                                                                )
                                                            }
                                                        }
                                                        Text(preset.subtitle, color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ═══ TAB 1: ATMÓSFERA (Material, Scrim Claro↔Tintado, Superficies, Color OKLCH, Parallax) ═══
                    1 -> {
                        StudioSectionCard(
                            title = "MATERIAL Y CRISTAL ADAPTATIVO",
                            subtitle = "La curva de velo se ajusta sola ante portadas claras u oscuras"
                        ) {
                            StudioOptionRow(
                                label = "Transparencia / Material (6)",
                                options = SURFACE_MATERIAL_OPTIONS,
                                selected = cfg.surfaceMaterial,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", surfaceMaterial = v) } }
                            )
                            if (cfg.surfaceMaterial != "normal") {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Opacidad del cristal (Claro ↔ Tintado)", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.sp)
                                        Text("${(cfg.glassTintLevel * 100f).roundToInt()}%", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Slider(
                                        value = cfg.glassTintLevel,
                                        onValueChange = { v -> KairoDesignStore.update(context) { it.copy(glassTintLevel = v) } },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = HiFiColors.AccentNowPlaying,
                                            activeTrackColor = HiFiColors.AccentNowPlaying,
                                            inactiveTrackColor = HiFiColors.SurfaceElevated
                                        ),
                                        modifier = Modifier.fillMaxWidth().height(28.dp)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(0.20f to "Claro 20%", 0.50f to "Auto 50%", 0.85f to "Tintado 85%").forEach { (lv, lbl) ->
                                            val sel = kotlin.math.abs(cfg.glassTintLevel - lv) < 0.08f
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(KairoRadii.Control))
                                                    .background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                                    .border(1.dp, if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                                                    .clickable { KairoDesignStore.update(context) { it.copy(glassTintLevel = lv) } }
                                                    .padding(vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(lbl, color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                            SURFACE_WORLD_GROUPS.forEach { (groupTitle, items) ->
                                StudioOptionRow(
                                    label = "Superficies · $groupTitle",
                                    options = items,
                                    selected = cfg.surfaceTheme,
                                    onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", surfaceTheme = v) } }
                                )
                            }
                            StudioOptionRow(
                                label = "Intensidad de bordes",
                                options = listOf("none" to "Sin bordes", "subtle" to "Sutil", "strong" to "Marcado"),
                                selected = cfg.borderStrength,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", borderStrength = v) } }
                            )
                        }

                        StudioSectionCard(
                            title = "COLOR Y MOTOR OKLCH",
                            subtitle = "Acento perceptual uniforme con exclusión semántica de audio"
                        ) {
                            StudioToggleRow(
                                title = "Acento dinámico por carátula (OKLCH)",
                                subtitle = "Mantiene luminosidad perceptual segura en cualquier portada",
                                checked = uiState.dynamicAccentEnabled,
                                onCheckedChange = { controller.setDynamicAccentEnabled(it) }
                            )
                            Text("Acento base", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ACCENT_SWATCHES.forEach { argb ->
                                    val col = Color(argb.toInt())
                                    val selected = cfg.accentArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(col)
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                KairoDesignStore.update(context) { it.copy(presetId = "custom", accentArgb = argb) }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = if (col.luminance() > 0.185f) Color(0xFF0D0E11) else Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Tono personalizado", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.sp)
                                    Text("${hsv[0].roundToInt()}°", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(CircleShape)
                                        .background(Brush.horizontalGradient(RAINBOW_COLORS))
                                )
                                Slider(
                                    value = hsv[0],
                                    onValueChange = { newHue ->
                                        val nextArgb = KairoDesignStore.colorFromHsv(newHue, hsv[1].coerceAtLeast(0.45f), 0.96f)
                                        KairoDesignStore.update(context) { it.copy(presetId = "custom", accentArgb = nextArgb) }
                                    },
                                    valueRange = 0f..360f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = cfg.accentColor,
                                        activeTrackColor = Color.Transparent,
                                        inactiveTrackColor = Color.Transparent
                                    ),
                                    modifier = Modifier.fillMaxWidth().height(28.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Saturación", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.sp)
                                    Text("${(hsv[1] * 100f).roundToInt()}%", color = HiFiColors.TextPrimary, fontFamily = KairoMonoFont, fontSize = 11.sp)
                                }
                                Slider(
                                    value = hsv[1].coerceIn(0.25f, 0.95f),
                                    onValueChange = { newSat ->
                                        val nextArgb = KairoDesignStore.colorFromHsv(hsv[0], newSat, 0.96f)
                                        KairoDesignStore.update(context) { it.copy(presetId = "custom", accentArgb = nextArgb) }
                                    },
                                    valueRange = 0.25f..0.95f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = cfg.accentColor,
                                        activeTrackColor = cfg.accentColor,
                                        inactiveTrackColor = HiFiColors.SurfaceElevated
                                    ),
                                    modifier = Modifier.fillMaxWidth().height(28.dp)
                                )
                            }
                        }

                        StudioSectionCard(
                            title = "PROFUNDIDAD, PARALLAX Y MOVIMIENTO",
                            subtitle = "Respira al ritmo del audio sin comprometer fluidez"
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Redondeo global", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                                Text("${cfg.cornerRadiusDp.roundToInt()} dp", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = cfg.cornerRadiusDp,
                                onValueChange = { r -> KairoDesignStore.update(context) { it.copy(presetId = "custom", cornerRadiusDp = r) } },
                                valueRange = 0f..24f,
                                colors = SliderDefaults.colors(
                                    thumbColor = HiFiColors.AccentNowPlaying,
                                    activeTrackColor = HiFiColors.AccentNowPlaying,
                                    inactiveTrackColor = HiFiColors.SurfaceElevated
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            StudioToggleRow(
                                title = "Blur reactivo a la música",
                                subtitle = "El fondo difuminado respira al ritmo de la canción",
                                checked = cfg.npBlurReactive,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npBlurReactive = on) } }
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Intensidad de blur ambiental", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                                    Text("${(cfg.npBlurIntensity * 100f).roundToInt()}%", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = cfg.npBlurIntensity,
                                    onValueChange = { b -> KairoDesignStore.update(context) { it.copy(npBlurIntensity = b) } },
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = HiFiColors.AccentNowPlaying,
                                        activeTrackColor = HiFiColors.AccentNowPlaying,
                                        inactiveTrackColor = HiFiColors.SurfaceElevated
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            StudioToggleRow(
                                title = "Efecto Parallax (sensor)",
                                subtitle = "Profundidad sutil en portada, fondo, blur y barra",
                                checked = cfg.npParallaxEnabled,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npParallaxEnabled = on) } }
                            )
                            if (cfg.npParallaxEnabled) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Intensidad de parallax", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                                    Text("${(cfg.npParallaxStrength * 100f).roundToInt()}%", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = cfg.npParallaxStrength,
                                    onValueChange = { v -> KairoDesignStore.update(context) { it.copy(npParallaxStrength = v) } },
                                    valueRange = 0.20f..1.40f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = HiFiColors.AccentNowPlaying,
                                        activeTrackColor = HiFiColors.AccentNowPlaying,
                                        inactiveTrackColor = HiFiColors.SurfaceElevated
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            StudioOptionRow(
                                label = "Nivel de animaciones",
                                options = listOf("expressive" to "Expresivas", "subtle" to "Sutiles", "reduced" to "Reducidas"),
                                selected = cfg.animationsMode,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", animationsMode = v) } }
                            )
                        }
                    }

                    // ═══ TAB 2: PRECISIÓN (Layouts, Seekbars, Íconos, Tipografía Display, Escalas, Listas) ═══
                    else -> {
                        StudioSectionCard(
                            title = "TIPOGRAFÍA DISPLAY (9)",
                            subtitle = "Listas, navegación y telemetría siempre usan tipografía legible"
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KairoFontOptions.forEach { (id, label) ->
                                    val active = cfg.fontFamilyId == id
                                    val bg by animateColorAsState(
                                        if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                                        tween(160),
                                        label = "fontBg"
                                    )
                                    val fg by animateColorAsState(
                                        if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                        tween(160),
                                        label = "fontFg"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(KairoRadii.Control))
                                            .background(bg)
                                            .border(1.dp, if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                                            .clickable { KairoDesignStore.update(context) { it.copy(presetId = "custom", fontFamilyId = id) } }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = fg,
                                            fontFamily = kairoFontFamilyFor(id),
                                            fontSize = if (id == "arcade") 9.sp else if (id == "pixel") 10.sp else if (id == "crt") 14.sp else 11.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            StudioOptionRow(
                                label = "Atajos de radio",
                                options = listOf("0" to "0px Pixel", "2" to "Sharp 2", "4" to "Recto 4", "10" to "Suave 10", "18" to "Orgánico 18", "24" to "Cápsula 24"),
                                selected = cfg.cornerRadiusDp.roundToInt().toString(),
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", cornerRadiusDp = v.toFloat()) } }
                            )
                        }

                        StudioSectionCard(
                            title = "NOW PLAYING Y ESCALAS",
                            subtitle = "Layout, barra de progreso (12), íconos (8) y tamaños independientes"
                        ) {
                            StudioOptionRow(
                                label = "Estilo de reproductor",
                                options = NP_LAYOUT_OPTIONS,
                                selected = cfg.npLayoutStyle,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npLayoutStyle = v) } }
                            )
                            StudioOptionRow(
                                label = "Barra de progreso (12)",
                                options = NP_SEEKBAR_OPTIONS,
                                selected = cfg.npSeekbarStyle,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npSeekbarStyle = v) } }
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Grosor de barra de progreso", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                                Text("${cfg.npSeekbarThicknessDp.roundToInt()} dp", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = cfg.npSeekbarThicknessDp,
                                onValueChange = { th -> KairoDesignStore.update(context) { it.copy(npSeekbarThicknessDp = th) } },
                                valueRange = 2f..10f,
                                colors = SliderDefaults.colors(thumbColor = HiFiColors.AccentNowPlaying, activeTrackColor = HiFiColors.AccentNowPlaying, inactiveTrackColor = HiFiColors.SurfaceElevated),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tamaño de portada", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                                Text("${(cfg.npArtworkScale * 100f).roundToInt()}%", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = cfg.npArtworkScale,
                                onValueChange = { v -> KairoDesignStore.update(context) { it.copy(npArtworkScale = v) } },
                                valueRange = 0.80f..1.25f,
                                colors = SliderDefaults.colors(thumbColor = HiFiColors.AccentNowPlaying, activeTrackColor = HiFiColors.AccentNowPlaying, inactiveTrackColor = HiFiColors.SurfaceElevated),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tamaño de botones", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                                Text("${(cfg.npControlsScale * 100f).roundToInt()}%", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = cfg.npControlsScale,
                                onValueChange = { v -> KairoDesignStore.update(context) { it.copy(npControlsScale = v) } },
                                valueRange = 0.80f..1.25f,
                                colors = SliderDefaults.colors(thumbColor = HiFiColors.AccentNowPlaying, activeTrackColor = HiFiColors.AccentNowPlaying, inactiveTrackColor = HiFiColors.SurfaceElevated),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tamaño de textos", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 11.5.sp)
                                Text("${(cfg.npTextScale * 100f).roundToInt()}%", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = cfg.npTextScale,
                                onValueChange = { v -> KairoDesignStore.update(context) { it.copy(npTextScale = v) } },
                                valueRange = 0.80f..1.25f,
                                colors = SliderDefaults.colors(thumbColor = HiFiColors.AccentNowPlaying, activeTrackColor = HiFiColors.AccentNowPlaying, inactiveTrackColor = HiFiColors.SurfaceElevated),
                                modifier = Modifier.fillMaxWidth()
                            )
                            StudioOptionRow(
                                label = "Paquete de íconos (8)",
                                options = NP_ICON_PACK_OPTIONS,
                                selected = cfg.npIconPack,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npIconPack = v) } }
                            )
                            StudioOptionRow(
                                label = "Fondo de Now Playing",
                                options = NP_BACKGROUND_OPTIONS,
                                selected = cfg.npBackgroundStyle,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npBackgroundStyle = v) } }
                            )
                            StudioOptionRow(
                                label = "Estilo de portada",
                                options = NP_ARTWORK_OPTIONS,
                                selected = cfg.npArtworkStyle,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npArtworkStyle = v) } }
                            )
                            StudioOptionRow(
                                label = "Botón Play / Pause",
                                options = NP_PLAY_STYLE_OPTIONS,
                                selected = cfg.npPlayStyle,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npPlayStyle = v) } }
                            )
                            StudioToggleRow(
                                title = "Onda reactiva (Waveform)",
                                subtitle = "Visualizador detrás de la canción en el reproductor grande",
                                checked = cfg.npWaveformEnabled,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npWaveformEnabled = on) } }
                            )
                        }

                        StudioSectionCard(
                            title = "BARRA, MINI-PLAYER Y LISTAS",
                            subtitle = "La barra inferior permanece siempre visible al hacer scroll"
                        ) {
                            StudioOptionRow(
                                label = "Estilo de barra inferior",
                                options = listOf("capsule" to "Cápsula", "docked" to "Acoplada", "minimal" to "Minimal"),
                                selected = cfg.navBarStyle,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", navBarStyle = v) } }
                            )
                            StudioOptionRow(
                                label = "Etiquetas de pestañas",
                                options = listOf("active_only" to "Solo activa", "always" to "Siempre", "icons_only" to "Solo íconos"),
                                selected = cfg.navLabelMode,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", navLabelMode = v) } }
                            )
                            StudioToggleRow(
                                title = "Compactar cabecera al hacer scroll",
                                subtitle = "Oculta sub-pestañas e íconos secundarios al bajar",
                                checked = cfg.hideChromeOnScroll,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(hideChromeOnScroll = on) } }
                            )
                            StudioToggleRow(
                                title = "Botones Anterior / Siguiente en mini-player",
                                subtitle = "Navegación directa sin expandir",
                                checked = cfg.miniShowPrevNext,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(miniShowPrevNext = on) } }
                            )
                            StudioToggleRow(
                                title = "Barra de progreso en mini-player",
                                subtitle = "Toca o arrastra (se oculta en radio en vivo)",
                                checked = cfg.miniShowSeekbar,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(miniShowSeekbar = on) } }
                            )
                            StudioToggleRow(
                                title = "Botón Cola en mini-player",
                                subtitle = "Acceso rápido a la cola de reproducción",
                                checked = cfg.miniShowQueue,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(miniShowQueue = on) } }
                            )
                            StudioOptionRow(
                                label = "Densidad de canciones",
                                options = listOf("compact" to "Compacta", "comfortable" to "Cómoda", "spacious" to "Espaciosa"),
                                selected = cfg.listDensity,
                                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", listDensity = v) } }
                            )
                            StudioToggleRow(
                                title = "Mostrar badges ◆ DSD / ▲ HR / ● SQ",
                                subtitle = "Etiquetas técnicas de calidad con glifo accesible",
                                checked = cfg.showQualityBadges,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(showQualityBadges = on) } }
                            )
                            StudioToggleRow(
                                title = "Barras EQ animadas en pista actual",
                                subtitle = "Indicador sutil sobre la portada activa",
                                checked = cfg.showPlayingEqBars,
                                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(showPlayingEqBars = on) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickyLiveDesignStage(
    cfg: KairoDesignConfig,
    uiState: PlayerUiState,
    previewLightBackdrop: Boolean,
    onToggleBackdrop: () -> Unit,
    onAutoCalibrate: () -> Unit,
    onReset: () -> Unit
) {
    val accent = HiFiColors.AccentNowPlaying
    val onAccent = HiFiColors.AccentOnFill
    val accentContrast = HiFiColors.contrastRatio(onAccent, accent)
    val needsGlassCalib = previewLightBackdrop && cfg.surfaceMaterial != "normal" && cfg.glassTintLevel < 0.65f
    val contrastOk = accentContrast >= 4.5f && !needsGlassCalib
    val activeFont = KairoActiveFont
    val cardR by animateDpAsState(KairoRadii.Card, tween(200), label = "prevCardR")
    val artR by animateDpAsState(KairoRadii.Artwork, tween(200), label = "prevArtR")
    val inf = rememberInfiniteTransition(label = "prevEq")
    val eq1 by inf.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "pEq1"
    )
    val eq2 by inf.animateFloat(
        initialValue = 0.9f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(510, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "pEq2"
    )
    val stageBg = if (previewLightBackdrop) {
        Brush.linearGradient(listOf(Color(0xFFF3F4F7), Color(0xFFFFFFFF), Color(0xFFE7EBF3)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF0B0C10), HiFiColors.Background, accent.copy(alpha = 0.22f)))
    }
    val overrideLum = if (previewLightBackdrop) 0.98f else 0.05f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardR.coerceAtLeast(8.dp)))
            .background(stageBg)
            .border(1.dp, HiFiColors.BorderStrong, RoundedCornerShape(cardR.coerceAtLeast(8.dp)))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mini-player de prueba sobre el fondo oscuro/blanco seleccionado
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .kairoMaterialSurface(
                    shape = RoundedCornerShape(cardR),
                    baseColor = HiFiColors.MiniPlayerBg,
                    accentTint = accent,
                    elevated = true,
                    borderColor = HiFiColors.BorderSubtle,
                    backdropLuminanceOverride = overrideLum
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(artR))
                            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.85f), HiFiColors.SurfaceElevated))),
                        contentAlignment = Alignment.Center
                    ) {
                        if (cfg.showPlayingEqBars) {
                            Row(modifier = Modifier.height(12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                                Box(Modifier.width(2.5.dp).fillMaxHeight(eq1).clip(CircleShape).background(onAccent))
                                Box(Modifier.width(2.5.dp).fillMaxHeight(eq2).clip(CircleShape).background(onAccent))
                                Box(Modifier.width(2.5.dp).fillMaxHeight((eq1 + eq2) * 0.5f).clip(CircleShape).background(onAccent))
                            }
                        } else {
                            Icon(Icons.Rounded.MusicNote, null, tint = onAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            uiState.currentTrack?.title ?: "Back In Black (Hi-Res)",
                            color = HiFiColors.TextPrimary,
                            fontFamily = activeFont,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                uiState.currentTrack?.artist ?: "AC/DC",
                                color = HiFiColors.TextSecondary,
                                fontFamily = KairoUiFont,
                                fontSize = 10.5.sp,
                                maxLines = 1
                            )
                            if (cfg.showQualityBadges) {
                                Text(
                                    "◆ DSD",
                                    color = Color(0xFF0D0E11),
                                    fontFamily = KairoMonoFont,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(HiFiColors.AccentDsd)
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(if (cfg.npPlayStyle == "morphing_pill") 34.dp else 28.dp)
                            .height(28.dp)
                            .clip(
                                when (cfg.npPlayStyle) {
                                    "circle" -> CircleShape
                                    "block" -> RoundedCornerShape(KairoRadii.Control.coerceAtMost(4.dp))
                                    else -> RoundedCornerShape(10.dp)
                                }
                            )
                            .background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Pause, null, tint = onAccent, modifier = Modifier.size(15.dp))
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(cfg.npSeekbarThicknessDp.coerceIn(2f, 6f).dp).background(Color.White.copy(alpha = 0.12f))) {
                    Box(modifier = Modifier.fillMaxWidth(0.58f).height(cfg.npSeekbarThicknessDp.coerceIn(2f, 6f).dp).background(accent))
                }
            }
        }

        // Fila compacta de control: Fondo Oscuro/Blanca + Badge WCAG vivo + Calibrar / Restaurar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(KairoRadii.Control))
                    .background(HiFiColors.Surface.copy(alpha = 0.90f))
                    .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                    .clickable(onClick = onToggleBackdrop)
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (previewLightBackdrop) "Portada blanca" else "Fondo oscuro",
                    color = HiFiColors.TextPrimary,
                    fontFamily = KairoUiFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(KairoRadii.Control))
                    .background(
                        (if (contrastOk) HiFiColors.AccentBitPerfect else HiFiColors.AccentWarning).copy(alpha = 0.18f)
                    )
                    .border(
                        1.dp,
                        (if (contrastOk) HiFiColors.AccentBitPerfect else HiFiColors.AccentWarning).copy(alpha = 0.55f),
                        RoundedCornerShape(KairoRadii.Control)
                    )
                    .padding(horizontal = 7.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "${String.format(java.util.Locale.US, "%.1f", accentContrast)}:1",
                    color = if (contrastOk) HiFiColors.AccentBitPerfect else HiFiColors.AccentWarning,
                    fontFamily = KairoMonoFont,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (needsGlassCalib) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(KairoRadii.Control))
                        .background(HiFiColors.AccentNowPlaying)
                        .clickable(onClick = onAutoCalibrate)
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(
                        "Calibrar",
                        color = onAccent,
                        fontFamily = KairoMonoFont,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(KairoRadii.Control))
                    .background(HiFiColors.Surface.copy(alpha = 0.90f))
                    .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                    .clickable(onClick = onReset)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Rounded.RestartAlt, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(13.dp))
                    Text("Reset", color = HiFiColors.TextSecondary, fontFamily = KairoUiFont, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun StudioSectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = RoundedCornerShape(KairoRadii.Card),
                baseColor = HiFiColors.Surface,
                accentTint = HiFiColors.AccentNowPlaying,
                borderColor = HiFiColors.BorderSubtle
            )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = HiFiColors.TextMuted, fontSize = 11.sp)
            }
            content()
        }
    }
}

@Composable
private fun StudioToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = HiFiColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = HiFiColors.TextSecondary, fontSize = 10.5.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = HiFiColors.AccentOnFill,
                checkedTrackColor = HiFiColors.AccentNowPlaying,
                uncheckedThumbColor = HiFiColors.TextMuted,
                uncheckedTrackColor = HiFiColors.SurfaceElevated
            )
        )
    }
}

@Composable
private fun StudioOptionRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = HiFiColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (key, text) ->
                val active = selected == key
                val bg by animateColorAsState(
                    if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                    tween(160),
                    label = "optBg"
                )
                val fg by animateColorAsState(
                    if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                    tween(160),
                    label = "optFg"
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bg)
                        .border(1.dp, if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, CircleShape)
                        .clickable { onSelect(key) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(text, color = fg, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}
