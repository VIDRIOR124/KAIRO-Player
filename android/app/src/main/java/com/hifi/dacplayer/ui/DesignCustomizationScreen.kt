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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoDesignConfig
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import kotlin.math.roundToInt

private data class DesignPresetSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val bg: Color,
    val surface: Color,
    val accent: Color,
    val radius: Float
)

private val DESIGN_PRESETS = listOf(
    DesignPresetSpec("expressive", "Expressive", "Suave · Naranja", Color(0xFF0D0E11), Color(0xFF1C1F26), Color(0xFFF26B3A), 16f),
    DesignPresetSpec("amoled", "AMOLED Pure", "Negro real · Blanco", Color(0xFF000000), Color(0xFF15161A), Color(0xFFFFFFFF), 18f),
    DesignPresetSpec("braun", "Neo-Hardware", "Recto · Consola", Color(0xFF121214), Color(0xFF23252A), Color(0xFFE65C2E), 4f),
    DesignPresetSpec("ocean", "Midnight Ocean", "Azul noche · Glow", Color(0xFF0B0F19), Color(0xFF1A2236), Color(0xFF56B4FF), 18f),
    DesignPresetSpec("velvet", "Velvet Sakura", "Sin bordes · Rosa", Color(0xFF0D0E11), Color(0xFF1C1F26), Color(0xFFFF8AB8), 22f),
    DesignPresetSpec("emerald", "Emerald Studio", "Minimal · Verde", Color(0xFF121214), Color(0xFF23252A), Color(0xFF38C976), 12f)
)

private val ACCENT_SWATCHES = listOf(
    0xFFF26B3AL, // Signal Orange
    0xFFFFFFFFL, // Pure White
    0xFF56B4FFL, // Sky Blue
    0xFF38C976L, // Signal Green
    0xFFE5B546L, // Obi Gold
    0xFFFF8AB8L, // Sakura Pink
    0xFFB388FFL, // Lavender
    0xFF26D0CEL, // Teal Cyan
    0xFFFF5E5BL, // Coral Red
    0xFFFFA94DL  // Amber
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Interactive Preview Card
        LiveDesignPreviewCard(cfg = cfg, uiState = uiState)

        // 2. Temas Rápidos (Presets en 1 toque)
        StudioSectionCard(title = "TEMAS RÁPIDOS", subtitle = "Cambia paleta, bordes, barra y esquinas en un toque") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DESIGN_PRESETS.forEach { preset ->
                    val active = cfg.presetId == preset.id
                    Surface(
                        onClick = { KairoDesignStore.applyPreset(context, preset.id) },
                        shape = RoundedCornerShape(KairoRadii.Card),
                        color = preset.surface,
                        border = BorderStroke(
                            width = if (active) 2.dp else 1.dp,
                            color = if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle
                        ),
                        modifier = Modifier.width(134.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(Modifier.size(12.dp).clip(CircleShape).background(preset.bg).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
                                    Box(Modifier.size(12.dp).clip(CircleShape).background(preset.accent))
                                }
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(10.dp)
                                        .clip(RoundedCornerShape((preset.radius * 0.4f).dp))
                                        .background(preset.accent)
                                )
                            }
                            Column {
                                Text(preset.title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(preset.subtitle, color = HiFiColors.TextSecondary, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 3. Color de Acento & Superficie
        StudioSectionCard(title = "COLOR Y SUPERFICIE", subtitle = "Tinta de contraste WCAG ajustada automáticamente") {
            StudioToggleRow(
                title = "Acento dinámico por carátula",
                subtitle = "Extrae un color seguro de la portada actual",
                checked = uiState.dynamicAccentEnabled,
                onCheckedChange = { controller.setDynamicAccentEnabled(it) }
            )

            Text("Acento base", color = HiFiColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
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
                                tint = if (argb == 0xFFFFFFFFL || argb == 0xFFE5B546L || argb == 0xFFFF8AB8L || argb == 0xFF38C976L || argb == 0xFFFFA94DL || argb == 0xFF26D0CEL) Color(0xFF0D0E11) else Color(0xFF0D0E11),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Selector libre Tono (Hue) + Saturación
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tono personalizado", color = HiFiColors.TextSecondary, fontSize = 11.sp)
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
                    Text("Saturación", color = HiFiColors.TextSecondary, fontSize = 11.sp)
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

            StudioOptionRow(
                label = "Fondo de superficie",
                options = listOf("obsidian" to "Obsidiana", "amoled" to "AMOLED", "graphite" to "Grafito", "midnight" to "Azul Noche"),
                selected = cfg.surfaceTheme,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", surfaceTheme = v) } }
            )

            StudioOptionRow(
                label = "Intensidad de bordes",
                options = listOf("none" to "Sin bordes", "subtle" to "Sutil", "strong" to "Marcado"),
                selected = cfg.borderStrength,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", borderStrength = v) } }
            )
        }

        // 4. Geometría y Esquinas
        StudioSectionCard(title = "GEOMETRÍA Y ESQUINAS", subtitle = "Radio global aplicado en tiempo real a tarjetas, portadas y botones") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Redondeo global", color = HiFiColors.TextSecondary, fontSize = 11.5.sp)
                Text("${cfg.cornerRadiusDp.roundToInt()} dp", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = cfg.cornerRadiusDp,
                onValueChange = { r -> KairoDesignStore.update(context) { it.copy(presetId = "custom", cornerRadiusDp = r) } },
                valueRange = 2f..24f,
                colors = SliderDefaults.colors(
                    thumbColor = HiFiColors.AccentNowPlaying,
                    activeTrackColor = HiFiColors.AccentNowPlaying,
                    inactiveTrackColor = HiFiColors.SurfaceElevated
                ),
                modifier = Modifier.fillMaxWidth()
            )
            StudioOptionRow(
                label = "Atajos de forma",
                options = listOf("4" to "Técnico 4", "12" to "Equil. 12", "16" to "Soft 16", "22" to "Cápsula 22"),
                selected = cfg.cornerRadiusDp.roundToInt().toString(),
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", cornerRadiusDp = v.toFloat()) } }
            )
        }

        // 5. Barra Inferior y Scroll
        StudioSectionCard(title = "BARRA INFERIOR Y SCROLL", subtitle = "Esconde elementos al navegar para priorizar la música") {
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
                title = "Ocultar controles al hacer scroll",
                subtitle = "Compacta cabecera, sub-pestañas e íconos secundarios al bajar",
                checked = cfg.hideChromeOnScroll,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(hideChromeOnScroll = on) } }
            )
            StudioToggleRow(
                title = "Auto-ocultar barra inferior al hacer scroll",
                subtitle = "Libera toda la pantalla mientras recorres listas grandes",
                checked = cfg.hideBottomBarOnScroll,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(hideBottomBarOnScroll = on) } }
            )
        }

        // 6. Mini-Reproductor y Now Playing
        StudioSectionCard(title = "MINI-PLAYER Y NOW PLAYING", subtitle = "Elige los controles visibles y el estilo del reproductor grande") {
            StudioToggleRow(
                title = "Botones Anterior / Siguiente en mini-player",
                subtitle = "Incluye navegación directa sin abrir pantalla completa",
                checked = cfg.miniShowPrevNext,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(miniShowPrevNext = on) } }
            )
            StudioToggleRow(
                title = "Barra de progreso táctil en mini-player",
                subtitle = "Toca o arrastra para adelantar/retroceder (se oculta en radio)",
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
                label = "Estilo de portada (Now Playing)",
                options = listOf("rounded" to "Redondeada", "square" to "Cuadrada", "glow" to "Glow"),
                selected = cfg.npArtworkStyle,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(npArtworkStyle = v) } }
            )
            StudioOptionRow(
                label = "Botón Play / Pause (Now Playing)",
                options = listOf("morphing_pill" to "Cápsula", "circle" to "Círculo", "minimal_icon" to "Minimal"),
                selected = cfg.npPlayStyle,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(npPlayStyle = v) } }
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Intensidad de blur ambiental", color = HiFiColors.TextSecondary, fontSize = 11.5.sp)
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
            StudioOptionRow(
                label = "Estilo de letras sincronizadas",
                options = listOf("dynamic" to "Dinámico", "apple" to "Suave", "classic" to "Clásico"),
                selected = uiState.lyricsStyle,
                onSelect = { v -> controller.setLyricsStyle(v) }
            )
            StudioOptionRow(
                label = "Bandas Obi japonesas en portadas",
                options = listOf("masters" to "Masters", "all" to "Todas", "off" to "Ocultas"),
                selected = uiState.obiMode,
                onSelect = { v -> controller.setObiMode(v) }
            )
        }

        // 7. Lista y Animaciones
        StudioSectionCard(title = "LISTA Y ANIMACIONES", subtitle = "Ajusta densidad, indicadores y nivel de movimiento") {
            StudioOptionRow(
                label = "Densidad de canciones",
                options = listOf("compact" to "Compacta", "comfortable" to "Cómoda", "spacious" to "Espaciosa"),
                selected = cfg.listDensity,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(listDensity = v) } }
            )
            StudioToggleRow(
                title = "Mostrar badges DSD / HR / SQ",
                subtitle = "Etiquetas técnicas de calidad junto al artista",
                checked = cfg.showQualityBadges,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(showQualityBadges = on) } }
            )
            StudioToggleRow(
                title = "Barras EQ animadas en pista actual",
                subtitle = "Indicador sutil de movimiento sobre la portada activa",
                checked = cfg.showPlayingEqBars,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(showPlayingEqBars = on) } }
            )
            StudioOptionRow(
                label = "Nivel de animaciones",
                options = listOf("expressive" to "Expresivas", "subtle" to "Sutiles", "reduced" to "Reducidas"),
                selected = cfg.animationsMode,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(animationsMode = v) } }
            )
        }

        OutlinedButton(
            onClick = {
                KairoDesignStore.reset(context)
                controller.setDynamicAccentEnabled(false)
            },
            shape = CircleShape,
            border = BorderStroke(1.dp, HiFiColors.BorderStrong),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Restablecer diseño predeterminado", color = HiFiColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(176.dp))
    }
}

@Composable
private fun LiveDesignPreviewCard(
    cfg: KairoDesignConfig,
    uiState: PlayerUiState
) {
    val accent = HiFiColors.AccentNowPlaying
    val onAccent = HiFiColors.AccentOnFill
    val cardR by animateDpAsState(KairoRadii.Card, tween(200), label = "prevCardR")
    val artR by animateDpAsState(KairoRadii.Artwork, tween(200), label = "prevArtR")
    val rowPadV = when (cfg.listDensity) {
        "compact" -> 5.dp
        "spacious" -> 11.dp
        else -> 8.dp
    }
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

    Card(
        colors = CardDefaults.cardColors(containerColor = HiFiColors.Background),
        border = BorderStroke(1.dp, HiFiColors.BorderStrong),
        shape = RoundedCornerShape(cardR)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Palette, null, tint = accent, modifier = Modifier.size(16.dp))
                Text("VISTA PREVIA EN VIVO", color = accent, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }

            // Fila de canción de ejemplo
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape((cfg.cornerRadiusDp * 0.85f).dp))
                    .background(accent.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = rowPadV),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(artR))
                        .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.7f), HiFiColors.SurfaceElevated))),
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
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        uiState.currentTrack?.title ?: "Back In Black (Hi-Res)",
                        color = accent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(uiState.currentTrack?.artist ?: "AC/DC", color = HiFiColors.TextSecondary, fontSize = 10.5.sp, maxLines = 1)
                        if (cfg.showQualityBadges) {
                            Text(
                                "HR",
                                color = HiFiColors.AccentOnFill,
                                fontFamily = KairoMonoFont,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(HiFiColors.AccentDsd)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            // Mini-player de muestra
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardR))
                    .background(HiFiColors.MiniPlayerBg)
                    .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(cardR))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(artR)).background(HiFiColors.SurfaceElevated))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mini-player", color = HiFiColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("Toca para expandir", color = HiFiColors.TextSecondary, fontSize = 9.5.sp)
                    }
                    if (cfg.miniShowPrevNext) {
                        Icon(Icons.Rounded.SkipPrevious, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(16.dp))
                    }
                    Box(
                        modifier = Modifier
                            .width(if (cfg.npPlayStyle == "morphing_pill") 32.dp else 26.dp)
                            .height(26.dp)
                            .clip(if (cfg.npPlayStyle == "circle") CircleShape else RoundedCornerShape(10.dp))
                            .background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Pause, null, tint = onAccent, modifier = Modifier.size(14.dp))
                    }
                    if (cfg.miniShowPrevNext) {
                        Icon(Icons.Rounded.SkipNext, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(16.dp))
                    }
                    if (cfg.miniShowQueue) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(15.dp))
                    }
                }
                if (cfg.miniShowSeekbar) {
                    Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.08f))) {
                        Box(modifier = Modifier.fillMaxWidth(0.58f).height(3.dp).background(accent))
                    }
                }
            }

            // Barra inferior de muestra
            val navShape = when (cfg.navBarStyle) {
                "docked" -> RoundedCornerShape(6.dp)
                "minimal" -> CircleShape
                else -> RoundedCornerShape(24.dp)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(navShape)
                    .background(if (cfg.navBarStyle == "minimal") Color.Transparent else HiFiColors.SurfaceElevated)
                    .border(
                        if (cfg.navBarStyle == "minimal") 0.dp else 1.dp,
                        if (cfg.navBarStyle == "minimal") Color.Transparent else HiFiColors.BorderSubtle,
                        navShape
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    Triple("Canciones", Icons.Rounded.MusicNote, true),
                    Triple("Explorar", Icons.Rounded.LibraryMusic, false),
                    Triple("Radio", Icons.Rounded.Radio, false),
                    Triple("Red", Icons.Rounded.Devices, false),
                    Triple("Audio", Icons.Rounded.Tune, false)
                ).forEach { (lbl, ic, active) ->
                    val showLabel = when (cfg.navLabelMode) {
                        "always" -> true
                        "icons_only" -> false
                        else -> active
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) accent.copy(alpha = 0.18f) else Color.Transparent)
                            .padding(horizontal = if (active) 10.dp else 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(ic, null, tint = if (active) accent else HiFiColors.TextMuted, modifier = Modifier.size(15.dp))
                        if (showLabel) {
                            Text(
                                lbl,
                                color = if (active) accent else HiFiColors.TextMuted,
                                fontSize = 9.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    }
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
    Card(
        colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
        border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
        shape = RoundedCornerShape(KairoRadii.Card)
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
