package com.hifi.dacplayer.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import com.hifi.dacplayer.ui.theme.blurBitmapCompat
import com.hifi.dacplayer.ui.theme.optimalArtworkDecodePx
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.sharp.QueueMusic
import androidx.compose.material.icons.automirrored.sharp.VolumeOff
import androidx.compose.material.icons.automirrored.sharp.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.sharp.AutoAwesome
import androidx.compose.material.icons.sharp.Lyrics
import androidx.compose.material.icons.sharp.Pause
import androidx.compose.material.icons.sharp.PlayArrow
import androidx.compose.material.icons.sharp.Repeat
import androidx.compose.material.icons.sharp.RepeatOne
import androidx.compose.material.icons.sharp.Shuffle
import androidx.compose.material.icons.sharp.SkipNext
import androidx.compose.material.icons.sharp.SkipPrevious
import androidx.compose.material.icons.sharp.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.library.LibraryTrack
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoDesignConfig
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoFontOptions
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.kairoFontFamilyFor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

enum class NpIconSlot {
    PLAY, PAUSE, PREV, NEXT, SHUFFLE, SHUFFLE_SMART, REPEAT, REPEAT_ONE, LYRICS, QUEUE, EQ, VOLUME_ON, VOLUME_OFF
}

val NP_LAYOUT_OPTIONS: List<Pair<String, String>> = listOf(
    "tonal_poster" to "Póster Expresivo",
    "sheet_drawer" to "Tarjeta & Letras",
    "cassette_deck" to "Casete Analógico",
    "bento_studio" to "Panel Modular",
    "immersive_bleed" to "Editorial Fluido",
    "classic_card" to "Clásico Moderno",
    "vinyl_stage" to "Disco Giratorio",
    "compact_deck" to "Consola Hi-Fi",
    "cyber_hud" to "HUD Neón",
    "pixel_retro" to "Cartucho 8/16-Bit"
)

val NP_SEEKBAR_OPTIONS: List<Pair<String, String>> = listOf(
    "pill_stem" to "Tallo Vertical",
    "dotted_rail" to "Puntos Táctiles",
    "smooth_pill" to "Cápsula Suave",
    "squiggly_wave" to "Onda Viva",
    "dual_wave" to "Onda Doble",
    "vu_leds" to "Bloques LED",
    "gradient_ribbon" to "Cinta Gradiente",
    "retro_track" to "Carril Retro",
    "needle_bar" to "Aguja Estudio",
    "segmented_bars" to "Barras Audio",
    "pixel_blocks" to "Bloques 8-Bit",
    "neon_glow" to "Láser Neón"
)

val NP_ICON_PACK_OPTIONS: List<Pair<String, String>> = listOf(
    "split_capsule" to "Cápsulas Tonales",
    "bold_glyph" to "Sólidos Gruesos",
    "wire_minimal" to "Línea Fina",
    "rounded" to "Redondeados",
    "outlined" to "Contorno",
    "sharp" to "Geométricos",
    "pixel_retro" to "Pixel 8-Bit",
    "tonal_boxes" to "Cajas Táctiles"
)

val NP_BACKGROUND_OPTIONS: List<Pair<String, String>> = listOf(
    "blur_vivid" to "Blur Intenso",
    "blur" to "Blur Portada",
    "gradient" to "Degradado",
    "amoled_pure" to "OLED Puro",
    "cyber_grid" to "Grid Cyber",
    "crt_scanlines" to "Scanlines CRT"
)

val NP_ARTWORK_OPTIONS: List<Pair<String, String>> = listOf(
    "rounded" to "Redondeada",
    "square" to "Cuadrada",
    "glow" to "Glow",
    "circle" to "Circular"
)

val NP_PLAY_STYLE_OPTIONS: List<Pair<String, String>> = listOf(
    "morphing_pill" to "Cápsula",
    "circle" to "Círculo",
    "block" to "Bloque",
    "minimal_icon" to "Minimal"
)

private val QUICK_STYLE_SHORTCUTS: List<Pair<String, String>> = listOf(
    "sunset_poster" to "Póster Expresivo",
    "amber_drawer" to "Tarjeta & Letras",
    "analog_tape" to "Casete 1989",
    "modular_bento" to "Bento",
    "hairline_nordic" to "Nórdico",
    "glass_vinyl" to "Vinilo Cristal",
    "cyber_2099" to "Distrito Neón",
    "pixel_8bit" to "8-Bit",
    "arcade_16bit" to "16-Bit",
    "acid_brutal" to "Brutalista",
    "crt_phosphor" to "CRT"
)

private val WAVEFORM_BAR_HEIGHTS = FloatArray(36) { i ->
    val p = i.toFloat() / 35f
    val env = 0.35f + 0.65f * sin(p * PI).toFloat()
    val mod = 0.48f + 0.52f * abs(sin(i * 1.71f + 0.4f))
    (env * mod).coerceIn(0.18f, 1.0f)
}

/**
 * Fondo visual modular de Now Playing (6 modos + blur reactivo a la música + waveform opcional).
 */
@Composable
fun NowPlayingBackgroundLayer(
    design: KairoDesignConfig,
    controller: PlayerController,
    isPlaying: Boolean,
    artBitmap: Bitmap?,
    parallaxState: State<Offset>,
    bgTop: Color,
    bgMid: Color,
    waveformContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = HiFiColors.AccentNowPlaying
    val isBlurMode = design.npBackgroundStyle == "blur" || design.npBackgroundStyle == "blur_vivid"
    val lifecycleOwner = LocalLifecycleOwner.current

    var smoothBass by remember { mutableFloatStateOf(0f) }
    var smoothMid by remember { mutableFloatStateOf(0f) }
    var driftPhase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, isBlurMode, design.npBlurReactive, lifecycleOwner) {
        if (!isPlaying || !isBlurMode || !design.npBlurReactive) {
            smoothBass = 0f
            smoothMid = 0f
            return@LaunchedEffect
        }
        val bins = FloatArray(64)
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val hasSig = controller.sampleLiveWaveform(bins)
                var bassSum = 0f
                var midSum = 0f
                if (hasSig) {
                    for (i in 0..10) bassSum += abs(bins[i])
                    for (i in 12..44) midSum += abs(bins[i])
                    bassSum = (bassSum / 11f * 2.4f).coerceIn(0f, 1f)
                    midSum = (midSum / 33f * 2.6f).coerceIn(0f, 1f)
                } else {
                    bassSum = 0.22f + 0.14f * sin(driftPhase * 1.4f)
                    midSum = 0.18f + 0.12f * cos(driftPhase * 0.9f)
                }
                smoothBass = smoothBass * 0.72f + bassSum * 0.28f
                smoothMid = smoothMid * 0.76f + midSum * 0.24f
                driftPhase += 0.036f + smoothBass * 0.072f
                if (driftPhase > 628f) driftPhase -= 628f
                delay(40L)
            }
        }
    }

    val pScale = if (design.npParallaxEnabled) design.npParallaxStrength else 0f
    val reactiveOn = design.npBlurReactive && isPlaying

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                if (design.npBackgroundStyle == "amoled_pure") Color.Black
                else HiFiColors.Background
            )
    ) {
        when (design.npBackgroundStyle) {
            "blur", "blur_vivid" -> {
                val isVivid = design.npBackgroundStyle == "blur_vivid"
                // Pre-difuminado único en Dispatchers.Default (~72×72 px, ~20 KB VRAM) al cambiar pista:
                // 0 pases de blur GPU y 0 recomposiciones por segundo manteniendo el movimiento reactivo.
                val compatRadius = ((if (isVivid) 8 else 12) * design.npBlurIntensity.coerceAtLeast(0.35f))
                    .toInt()
                    .coerceIn(4, 14)
                val preBlurred by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
                    initialValue = null,
                    key1 = artBitmap,
                    key2 = compatRadius
                ) {
                    value = if (artBitmap != null) {
                        withContext(Dispatchers.Default) {
                            blurBitmapCompat(artBitmap, compatRadius).asImageBitmap()
                        }
                    } else null
                }
                val imgBmp = preBlurred
                if (imgBmp != null) {
                    Crossfade(
                        targetState = imgBmp,
                        animationSpec = tween(550),
                        label = "ambientArt"
                    ) { curBmp ->
                        Image(
                            bitmap = curBmp,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // Lectura diferida dentro de la fase de Dibujo: cero recomposiciones @ 25-30 Hz
                                    val b = smoothBass
                                    val m = smoothMid
                                    val ph = driftPhase
                                    val rScale = if (reactiveOn) {
                                        1.34f + b * 0.18f + sin(ph * 0.65f) * 0.035f
                                    } else 1.38f
                                    val rShiftX = if (reactiveOn) cos(ph * 0.85f) * (12f + m * 18f) else 0f
                                    val rShiftY = if (reactiveOn) sin(ph * 0.68f) * (10f + b * 16f) else 0f
                                    val rRot = if (reactiveOn) sin(ph * 0.45f) * (2.6f + b * 3.8f) else 0f
                                    val p = parallaxState.value
                                    scaleX = rScale + (0.045f * pScale)
                                    scaleY = rScale + (0.045f * pScale)
                                    translationX = p.x * 22.dp.toPx() * pScale + rShiftX.dp.toPx()
                                    translationY = p.y * 15.dp.toPx() * pScale + rShiftY.dp.toPx()
                                    rotationZ = rRot
                                }
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(listOf(bgTop.copy(alpha = 0.72f), bgMid.copy(alpha = 0.50f), Color(0xFF0A0B0E)))
                            )
                    )
                }
                if (design.npBlurReactive && isPlaying) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val p = parallaxState.value
                        val pOffX = p.x * 16.dp.toPx() * pScale
                        val pOffY = p.y * 10.dp.toPx() * pScale
                        val cx1 = size.width * (0.30f + 0.24f * cos(driftPhase * 0.7f)) + pOffX
                        val cy1 = size.height * (0.64f + 0.14f * sin(driftPhase * 0.55f)) + pOffY
                        val r1 = size.width * (0.58f + smoothBass * 0.28f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    bgTop.copy(alpha = (0.14f + smoothBass * 0.26f).coerceIn(0f, 0.42f)),
                                    Color.Transparent
                                ),
                                center = Offset(cx1, cy1),
                                radius = r1
                            ),
                            radius = r1,
                            center = Offset(cx1, cy1)
                        )
                        val cx2 = size.width * (0.72f - 0.22f * sin(driftPhase * 0.6f)) - pOffX * 0.7f
                        val cy2 = size.height * (0.78f - 0.12f * cos(driftPhase * 0.5f)) - pOffY * 0.7f
                        val r2 = size.width * (0.52f + smoothMid * 0.24f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    bgMid.copy(alpha = (0.12f + smoothMid * 0.24f).coerceIn(0f, 0.38f)),
                                    Color.Transparent
                                ),
                                center = Offset(cx2, cy2),
                                radius = r2
                            ),
                            radius = r2,
                            center = Offset(cx2, cy2)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (isVivid) {
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x140A0B0E),
                                        bgTop.copy(alpha = 0.14f),
                                        Color(0x380D0E11),
                                        Color(0x780D0E11)
                                    )
                                )
                            } else {
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x2E0D0E11),
                                        Color(0x580D0E11),
                                        Color(0x9C0D0E11)
                                    )
                                )
                            }
                        )
                )
            }

            "gradient" -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    bgTop.copy(alpha = 0.52f),
                                    bgMid.copy(alpha = 0.34f),
                                    Color(0xFF090A0D)
                                )
                            )
                        )
                )
                if (pScale > 0f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val p = parallaxState.value
                        val cx = size.width * 0.5f + p.x * 22.dp.toPx() * pScale
                        val cy = size.height * 0.34f + p.y * 14.dp.toPx() * pScale
                        val r = size.width * 0.78f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(bgTop.copy(alpha = 0.22f), Color.Transparent),
                                center = Offset(cx, cy),
                                radius = r
                            ),
                            radius = r,
                            center = Offset(cx, cy)
                        )
                    }
                }
            }

            "amoled_pure" -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                )
            }

            "cyber_grid" -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    HiFiColors.Background,
                                    accent.copy(alpha = 0.14f),
                                    HiFiColors.Background
                                )
                            )
                        )
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val horizonY = h * 0.58f
                    val p = parallaxState.value
                    val glowCenter = Offset(
                        w * 0.5f + p.x * 16.dp.toPx() * pScale,
                        h * 0.24f + p.y * 10.dp.toPx() * pScale
                    )
                    // Upper ambient neon glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.18f), Color.Transparent),
                            center = glowCenter,
                            radius = w * 0.65f
                        ),
                        radius = w * 0.65f,
                        center = glowCenter
                    )
                    // Horizon line
                    drawLine(
                        color = accent.copy(alpha = 0.42f),
                        start = Offset(0f, horizonY),
                        end = Offset(w, horizonY),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    // Horizontal perspective grid lines
                    val hRows = 9
                    for (i in 1..hRows) {
                        val t = (i.toFloat() / hRows.toFloat())
                        val y = horizonY + (h - horizonY) * (t * t)
                        drawLine(
                            color = accent.copy(alpha = 0.10f + 0.18f * t),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                    // Perspective radiating lines
                    val vCols = 8
                    val vpX = w * 0.5f
                    for (i in -vCols..vCols) {
                        val bottomX = vpX + i * (w / 7f)
                        val topX = vpX + i * (w / 32f)
                        drawLine(
                            color = accent.copy(alpha = 0.16f),
                            start = Offset(topX, horizonY),
                            end = Offset(bottomX, h),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
            }

            "crt_scanlines" -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.13f),
                                    HiFiColors.Background
                                ),
                                radius = 1200f
                            )
                        )
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 3.dp.toPx().coerceAtLeast(3f)
                    var y = 0f
                    val scanColor = Color.Black.copy(alpha = 0.34f)
                    while (y < size.height) {
                        drawLine(
                            color = scanColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                        y += step
                    }
                }
            }
        }

        if (design.npWaveformEnabled) {
            waveformContent()
        }
    }
}

/**
 * Barra de progreso interactiva con 6 estilos visuales reales (tap + drag).
 */
@Composable
fun NowPlayingCustomSeekbar(
    style: String,
    progressFrac: Float,
    isPlaying: Boolean,
    isDragging: Boolean,
    canSeek: Boolean,
    durationSec: Double,
    accentColor: Color,
    onSeekTo: (Double) -> Unit,
    onDragStart: (Double) -> Unit,
    onDragUpdate: (Double) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    thicknessDp: Float = 4f,
    modifier: Modifier = Modifier
) {
    val thickScale = (thicknessDp / 4f).coerceIn(0.5f, 2.5f)
    val boxHeight = (28f + (thicknessDp - 4f).coerceAtLeast(0f) * 2.2f).dp
    val canvasHeight = (22f + (thicknessDp - 4f).coerceAtLeast(0f) * 2.2f).dp
    val waveAmpTarget = if (isPlaying && style == "squiggly_wave") 1f else 0f
    val waveAmp by animateFloatAsState(
        targetValue = waveAmpTarget,
        animationSpec = tween(320),
        label = "sqWaveAmp"
    )
    val inf = rememberInfiniteTransition(label = "sqWavePhase")
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(
            animation = tween(1150, easing = LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "sqPhase"
    )

    val wavePath = remember { Path() }
    val clampedFrac = progressFrac.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(boxHeight)
            .pointerInput(canSeek, durationSec) {
                if (!canSeek) return@pointerInput
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekTo(frac * durationSec)
                }
            }
            .pointerInput(canSeek, durationSec) {
                if (!canSeek) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onDragStart(frac * durationSec)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onDragUpdate(frac * durationSec)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragCancel() }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(canvasHeight)
        ) {
            val w = size.width
            val h = size.height
            val cy = h / 2f
            val fillW = w * clampedFrac

            when (style) {
                "dual_wave" -> {
                    val count = 42
                    val gap = 2.dp.toPx()
                    val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(2f)
                    val maxAmp = (h * 0.44f * thickScale.coerceIn(0.65f, 1.15f))
                    for (i in 0 until count) {
                        val p = i.toFloat() / (count - 1).toFloat()
                        val env = 0.25f + 0.75f * sin(p * PI).toFloat()
                        val mod = 0.38f + 0.62f * abs(sin(i * 1.43f + 0.7f))
                        val halfH = (maxAmp * env * mod).coerceAtLeast(2.dp.toPx())
                        val lit = p <= clampedFrac
                        val x = i * (barW + gap)
                        drawRoundRect(
                            color = if (lit) accentColor else Color.White.copy(alpha = 0.18f),
                            topLeft = Offset(x, cy - halfH),
                            size = Size(barW, halfH * 2f),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }

                "vu_leds" -> {
                    val count = 24
                    val gap = 2.5.dp.toPx()
                    val segW = ((w - gap * (count - 1)) / count).coerceAtLeast(2f)
                    val segH = (thicknessDp * 1.8f).coerceIn(5f, 18f).dp.toPx()
                    for (i in 0 until count) {
                        val p = i.toFloat() / (count - 1).toFloat()
                        val lit = p <= clampedFrac
                        val ledColor = when {
                            p < 0.58f -> HiFiColors.AccentBitPerfect
                            p < 0.82f -> HiFiColors.AccentDsd
                            else -> accentColor
                        }
                        drawRoundRect(
                            color = if (lit) ledColor else Color.White.copy(alpha = 0.12f),
                            topLeft = Offset(i * (segW + gap), cy - segH / 2f),
                            size = Size(segW, segH),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                        )
                    }
                }

                "gradient_ribbon" -> {
                    val ribbonH = (thicknessDp * 1.25f).coerceIn(2.5f, 12f).dp.toPx()
                    val cr = CornerRadius(ribbonH / 2f, ribbonH / 2f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.14f),
                        topLeft = Offset(0f, cy - ribbonH / 2f),
                        size = Size(w, ribbonH),
                        cornerRadius = cr
                    )
                    if (fillW > 2f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(accentColor.copy(alpha = 0.45f), accentColor, Color.White),
                                startX = 0f,
                                endX = fillW
                            ),
                            topLeft = Offset(0f, cy - ribbonH / 2f),
                            size = Size(fillW, ribbonH),
                            cornerRadius = cr
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.35f),
                            radius = (ribbonH * 0.9f).coerceAtLeast(6.dp.toPx()),
                            center = Offset(fillW.coerceIn(ribbonH, w - ribbonH), cy)
                        )
                    }
                }

                "retro_track" -> {
                    val trackH = (thicknessDp * 1.6f).coerceIn(5f, 16f).dp.toPx()
                    drawRect(
                        color = Color.Black.copy(alpha = 0.55f),
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = Size(w, trackH)
                    )
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(1.dp.toPx(), cy - trackH / 2f + 1.dp.toPx()),
                        size = Size((fillW - 2.dp.toPx()).coerceAtLeast(0f), (trackH - 2.dp.toPx()).coerceAtLeast(1f))
                    )
                    drawRect(
                        color = Color.White.copy(alpha = 0.52f),
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = Size(w, trackH),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    val ticks = 10
                    for (t in 1 until ticks) {
                        val tx = w * (t.toFloat() / ticks.toFloat())
                        drawLine(
                            color = Color.White.copy(alpha = 0.28f),
                            start = Offset(tx, cy - trackH / 2f),
                            end = Offset(tx, cy + trackH / 2f),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                    val notchW = ((3.5f + thicknessDp * 0.42f)).dp.toPx()
                    val nx = fillW.coerceIn(notchW / 2f, (w - notchW / 2f).coerceAtLeast(notchW / 2f))
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(nx - notchW / 2f, cy - trackH * 0.78f),
                        size = Size(notchW, trackH * 1.56f)
                    )
                }

                "squiggly_wave" -> {
                    val strokeW = (thicknessDp * 0.8f).coerceIn(2f, 8f).dp.toPx()
                    // Inactive straight track
                    drawLine(
                        color = Color.White.copy(alpha = 0.20f),
                        start = Offset(fillW.coerceAtLeast(0f), cy),
                        end = Offset(w, cy),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                    // Active sine wave track
                    if (fillW > 2f) {
                        wavePath.reset()
                        val ampPx = 3.6.dp.toPx() * waveAmp
                        val wavelengthPx = 28.dp.toPx()
                        val stepPx = 3.dp.toPx()
                        var x = 0f
                        while (x <= fillW) {
                            val y = cy + sin((x / wavelengthPx) * (2f * PI.toFloat()) - wavePhase) * ampPx
                            if (x == 0f) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                            x += stepPx
                        }
                        if (x - stepPx < fillW) {
                            val yEnd = cy + sin((fillW / wavelengthPx) * (2f * PI.toFloat()) - wavePhase) * ampPx
                            wavePath.lineTo(fillW, yEnd)
                        }
                        drawPath(
                            path = wavePath,
                            color = accentColor,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    // Vertical capsule handle scaled proportionally with thicknessDp
                    val thumbW = ((if (isDragging) 5.5f else 4.2f) * thickScale.coerceIn(0.75f, 1.85f)).dp.toPx()
                    val thumbH = ((if (isDragging) 20f else 15f) + (thicknessDp - 4f) * 1.4f).coerceIn(11f, 28f).dp.toPx()
                    val tx = fillW.coerceIn(thumbW / 2f, (w - thumbW / 2f).coerceAtLeast(thumbW / 2f))
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(tx - thumbW / 2f, cy - thumbH / 2f),
                        size = Size(thumbW, thumbH),
                        cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
                    )
                }

                "needle_bar" -> {
                    val railH = (thicknessDp * 0.5f).coerceIn(1.5f, 6f).dp.toPx()
                    drawRect(
                        color = Color.White.copy(alpha = 0.20f),
                        topLeft = Offset(0f, cy - railH / 2f),
                        size = Size(w, railH)
                    )
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(0f, cy - railH / 2f),
                        size = Size(fillW, railH)
                    )
                    val needleW = ((if (isDragging) 4.0f else 2.8f) * thickScale.coerceIn(0.75f, 1.9f)).dp.toPx()
                    val needleH = ((if (isDragging) 22f else 17f) + (thicknessDp - 4f) * 1.4f).coerceIn(12f, 30f).dp.toPx()
                    val nx = fillW.coerceIn(needleW / 2f, (w - needleW / 2f).coerceAtLeast(needleW / 2f))
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(nx - needleW / 2f, cy - needleH / 2f),
                        size = Size(needleW, needleH)
                    )
                    drawRect(
                        color = accentColor,
                        topLeft = Offset(nx - needleW / 2f, cy - needleH / 2f),
                        size = Size(needleW, 4.dp.toPx())
                    )
                }

                "segmented_bars" -> {
                    val count = WAVEFORM_BAR_HEIGHTS.size
                    val gap = 2.5.dp.toPx()
                    val barW = ((w - gap * (count - 1)) / count).coerceAtLeast(2f)
                    for (i in 0 until count) {
                        val barX = i * (barW + gap)
                        val barH = (h * 0.88f * WAVEFORM_BAR_HEIGHTS[i]).coerceAtLeast(3.dp.toPx())
                        val lit = (i.toFloat() / count.toFloat()) <= clampedFrac
                        val activeHead = abs((barX + barW * 0.5f) - fillW) <= barW
                        drawRoundRect(
                            color = when {
                                activeHead && isDragging -> Color.White
                                lit -> accentColor
                                else -> Color.White.copy(alpha = 0.18f)
                            },
                            topLeft = Offset(barX, cy - barH / 2f),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                        )
                    }
                }

                "pixel_blocks" -> {
                    val count = 18
                    val gap = 3.dp.toPx()
                    val blockW = ((w - gap * (count - 1)) / count).coerceAtLeast(3f)
                    val blockH = if (isDragging) 12.dp.toPx() else 10.dp.toPx()
                    for (i in 0 until count) {
                        val bx = i * (blockW + gap)
                        val lit = (i.toFloat() / count.toFloat()) < clampedFrac || (clampedFrac >= 0.99f)
                        val isCursor = i == (clampedFrac * (count - 1)).roundToInt() && clampedFrac > 0f
                        drawRect(
                            color = when {
                                isCursor -> Color.White
                                lit -> accentColor
                                else -> Color.White.copy(alpha = 0.12f)
                            },
                            topLeft = Offset(bx, cy - blockH / 2f),
                            size = Size(blockW, blockH)
                        )
                        drawRect(
                            color = if (lit || isCursor) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.22f),
                            topLeft = Offset(bx, cy - blockH / 2f),
                            size = Size(blockW, blockH),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }

                "pill_stem" -> {
                    val railH = (thicknessDp * 0.75f).coerceIn(2f, 9f).dp.toPx()
                    val cr = CornerRadius(railH / 2f, railH / 2f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.16f),
                        topLeft = Offset(0f, cy - railH / 2f),
                        size = Size(w, railH),
                        cornerRadius = cr
                    )
                    if (fillW > 1f) {
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset(0f, cy - railH / 2f),
                            size = Size(fillW, railH),
                            cornerRadius = cr
                        )
                    }
                    drawCircle(
                        color = accentColor.copy(alpha = 0.72f),
                        radius = 2.dp.toPx(),
                        center = Offset(w - 2.dp.toPx(), cy)
                    )
                    val stemW = ((if (isDragging) 5.8f else 4.2f) * thickScale.coerceIn(0.75f, 1.85f)).dp.toPx()
                    val stemH = ((if (isDragging) 22f else 17f) + (thicknessDp - 4f) * 1.4f).coerceIn(12f, 30f).dp.toPx()
                    val sx = fillW.coerceIn(stemW / 2f, (w - stemW / 2f).coerceAtLeast(stemW / 2f))
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(sx - stemW / 2f, cy - stemH / 2f),
                        size = Size(stemW, stemH),
                        cornerRadius = CornerRadius(stemW / 2f, stemW / 2f)
                    )
                }

                "dotted_rail" -> {
                    val count = 24
                    val step = w / (count - 1).toFloat()
                    for (i in 0 until count) {
                        val x = i * step
                        val lit = (i.toFloat() / (count - 1).toFloat()) <= clampedFrac
                        drawCircle(
                            color = if (lit) accentColor else Color.White.copy(alpha = 0.22f),
                            radius = (if (lit) 2.4f else 1.7f).dp.toPx() * thickScale.coerceIn(0.75f, 1.5f),
                            center = Offset(x, cy)
                        )
                    }
                    val beadR = if (isDragging) 7.dp.toPx() else 5.2.dp.toPx()
                    val bx = fillW.coerceIn(beadR, (w - beadR).coerceAtLeast(beadR))
                    drawCircle(color = accentColor.copy(alpha = 0.28f), radius = beadR + 3.dp.toPx(), center = Offset(bx, cy))
                    drawCircle(color = Color.White, radius = beadR, center = Offset(bx, cy))
                }

                "neon_glow" -> {
                    val railH = 3.dp.toPx()
                    drawRect(
                        color = Color.White.copy(alpha = 0.14f),
                        topLeft = Offset(0f, cy - railH / 2f),
                        size = Size(w, railH)
                    )
                    // Outer neon halo
                    drawRect(
                        color = accentColor.copy(alpha = 0.30f),
                        topLeft = Offset(0f, cy - 5.dp.toPx()),
                        size = Size(fillW, 10.dp.toPx())
                    )
                    drawRect(
                        color = accentColor.copy(alpha = 0.65f),
                        topLeft = Offset(0f, cy - 2.5.dp.toPx()),
                        size = Size(fillW, 5.dp.toPx())
                    )
                    // Bright inner laser core
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(0f, cy - 0.9.dp.toPx()),
                        size = Size(fillW, 1.8.dp.toPx())
                    )
                    // Diamond spark marker
                    val d = if (isDragging) 7.5.dp.toPx() else 5.5.dp.toPx()
                    val mx = fillW.coerceIn(d, (w - d).coerceAtLeast(d))
                    val diamond = Path().apply {
                        moveTo(mx, cy - d)
                        lineTo(mx + d, cy)
                        lineTo(mx, cy + d)
                        lineTo(mx - d, cy)
                        close()
                    }
                    drawPath(diamond, color = accentColor)
                    val inner = d * 0.48f
                    val core = Path().apply {
                        moveTo(mx, cy - inner)
                        lineTo(mx + inner, cy)
                        lineTo(mx, cy + inner)
                        lineTo(mx - inner, cy)
                        close()
                    }
                    drawPath(core, color = Color.White)
                }

                else -> {
                    // smooth_pill (default)
                    val trackH = thicknessDp.coerceIn(2f, 10f).dp.toPx()
                    val cr = CornerRadius(trackH / 2f, trackH / 2f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.16f),
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = Size(w, trackH),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = Size(fillW, trackH),
                        cornerRadius = cr
                    )
                    val thumbR = (if (isDragging) 7f else 5.5f).coerceAtLeast(trackH * 0.65f / density).dp.toPx()
                    drawCircle(
                        color = Color.White,
                        radius = thumbR,
                        center = Offset(
                            fillW.coerceIn(thumbR, (w - thumbR).coerceAtLeast(thumbR)),
                            cy
                        )
                    )
                }
            }
        }
    }
}

/**
 * Iconos de transporte y utilidades para los 5 paquetes de iconos (incluido Pixel 8-Bit en Canvas).
 */
@Composable
fun NowPlayingTransportIcon(
    slot: NpIconSlot,
    iconPack: String,
    tint: Color,
    size: Dp,
    contentDescription: String? = null
) {
    if (iconPack == "bold_glyph" && slot in setOf(NpIconSlot.PLAY, NpIconSlot.PAUSE, NpIconSlot.PREV, NpIconSlot.NEXT)) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            when (slot) {
                NpIconSlot.PLAY -> {
                    val p = Path().apply {
                        moveTo(w * 0.22f, h * 0.14f)
                        lineTo(w * 0.88f, h * 0.50f)
                        lineTo(w * 0.22f, h * 0.86f)
                        close()
                    }
                    drawPath(p, color = tint)
                }
                NpIconSlot.PAUSE -> {
                    val bw = w * 0.26f
                    val bh = h * 0.72f
                    val top = h * 0.14f
                    drawRoundRect(tint, Offset(w * 0.18f, top), Size(bw, bh), CornerRadius(bw * 0.25f, bw * 0.25f))
                    drawRoundRect(tint, Offset(w * 0.56f, top), Size(bw, bh), CornerRadius(bw * 0.25f, bw * 0.25f))
                }
                NpIconSlot.PREV -> {
                    drawRect(tint, Offset(w * 0.16f, h * 0.18f), Size(w * 0.14f, h * 0.64f))
                    val p = Path().apply {
                        moveTo(w * 0.82f, h * 0.18f)
                        lineTo(w * 0.34f, h * 0.50f)
                        lineTo(w * 0.82f, h * 0.82f)
                        close()
                    }
                    drawPath(p, color = tint)
                }
                NpIconSlot.NEXT -> {
                    val p = Path().apply {
                        moveTo(w * 0.18f, h * 0.18f)
                        lineTo(w * 0.66f, h * 0.50f)
                        lineTo(w * 0.18f, h * 0.82f)
                        close()
                    }
                    drawPath(p, color = tint)
                    drawRect(tint, Offset(w * 0.70f, h * 0.18f), Size(w * 0.14f, h * 0.64f))
                }
                else -> {}
            }
        }
        return
    }

    if (iconPack == "wire_minimal" && slot in setOf(NpIconSlot.PLAY, NpIconSlot.PAUSE, NpIconSlot.PREV, NpIconSlot.NEXT)) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = (w * 0.068f).coerceAtLeast(1.5.dp.toPx())
            when (slot) {
                NpIconSlot.PLAY -> {
                    val p = Path().apply {
                        moveTo(w * 0.26f, h * 0.18f)
                        lineTo(w * 0.84f, h * 0.50f)
                        lineTo(w * 0.26f, h * 0.82f)
                        close()
                    }
                    drawPath(p, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round, cap = StrokeCap.Round))
                }
                NpIconSlot.PAUSE -> {
                    drawLine(tint, Offset(w * 0.34f, h * 0.20f), Offset(w * 0.34f, h * 0.80f), sw, StrokeCap.Round)
                    drawLine(tint, Offset(w * 0.66f, h * 0.20f), Offset(w * 0.66f, h * 0.80f), sw, StrokeCap.Round)
                }
                NpIconSlot.PREV -> {
                    drawLine(tint, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), sw, StrokeCap.Round)
                    val p = Path().apply {
                        moveTo(w * 0.78f, h * 0.24f)
                        lineTo(w * 0.38f, h * 0.50f)
                        lineTo(w * 0.78f, h * 0.76f)
                    }
                    drawPath(p, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round, cap = StrokeCap.Round))
                }
                NpIconSlot.NEXT -> {
                    val p = Path().apply {
                        moveTo(w * 0.22f, h * 0.24f)
                        lineTo(w * 0.62f, h * 0.50f)
                        lineTo(w * 0.22f, h * 0.76f)
                    }
                    drawPath(p, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round, cap = StrokeCap.Round))
                    drawLine(tint, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), sw, StrokeCap.Round)
                }
                else -> {}
            }
        }
        return
    }

    if (iconPack == "pixel_retro") {
        val grid: List<String> = when (slot) {
            NpIconSlot.PLAY -> listOf(
                ".##.....",
                ".####...",
                ".######.",
                ".#######",
                ".#######",
                ".######.",
                ".####...",
                ".##....."
            )
            NpIconSlot.PAUSE -> listOf(
                ".##..##.",
                ".##..##.",
                ".##..##.",
                ".##..##.",
                ".##..##.",
                ".##..##.",
                ".##..##.",
                ".##..##."
            )
            NpIconSlot.PREV -> listOf(
                "##...##.",
                "##..###.",
                "##.####.",
                "#######.",
                "#######.",
                "##.####.",
                "##..###.",
                "##...##."
            )
            NpIconSlot.NEXT -> listOf(
                ".##...##",
                ".###..##",
                ".####.##",
                ".#######",
                ".#######",
                ".####.##",
                ".###..##",
                ".##...##"
            )
            NpIconSlot.SHUFFLE, NpIconSlot.SHUFFLE_SMART -> listOf(
                ".....#..",
                "##..####",
                "..#.#...",
                "...#....",
                "...#....",
                "..#.#...",
                "##..####",
                ".....#.."
            )
            NpIconSlot.REPEAT -> listOf(
                "......#.",
                ".#######",
                ".#....#.",
                ".#......",
                "......#.",
                ".#....#.",
                "#######.",
                ".#......"
            )
            NpIconSlot.REPEAT_ONE -> listOf(
                "......#.",
                ".#######",
                ".#.###..",
                ".#..#...",
                "....#.#.",
                ".#.###..",
                "#######.",
                ".#......"
            )
            NpIconSlot.LYRICS -> listOf(
                "########",
                "#......#",
                "#.####.#",
                "#......#",
                "#.###..#",
                "#......#",
                "###..###",
                "..#....."
            )
            NpIconSlot.QUEUE -> listOf(
                "######..",
                "........",
                "######..",
                "........",
                "####..#.",
                "......##",
                "####..#.",
                ".....##."
            )
            NpIconSlot.EQ -> listOf(
                ".#..#...",
                "###.#.##",
                ".#..####",
                ".#..#.#.",
                "###.#.#.",
                ".#..#.##",
                ".#.###..",
                ".#..#..."
            )
            NpIconSlot.VOLUME_ON -> listOf(
                "...#..#.",
                "..##...#",
                "####.#.#",
                "####.#.#",
                "####.#.#",
                "####...#",
                "..##..#.",
                "...#...."
            )
            NpIconSlot.VOLUME_OFF -> listOf(
                "...#....",
                "..##.#.#",
                "####..#.",
                "####.#.#",
                "####..#.",
                "####.#.#",
                "..##....",
                "...#...."
            )
        }
        Canvas(modifier = Modifier.size(size)) {
            val rows = grid.size
            val cols = grid.firstOrNull()?.length ?: 8
            val cellW = this.size.width / cols
            val cellH = this.size.height / rows
            for (r in 0 until rows) {
                val row = grid[r]
                for (c in 0 until minOf(cols, row.length)) {
                    if (row[c] == '#') {
                        drawRect(
                            color = tint,
                            topLeft = Offset(c * cellW, r * cellH),
                            size = Size(cellW + 0.4f, cellH + 0.4f)
                        )
                    }
                }
            }
        }
        return
    }

    val vec = when (iconPack) {
        "outlined" -> when (slot) {
            NpIconSlot.PLAY -> Icons.Outlined.PlayArrow
            NpIconSlot.PAUSE -> Icons.Outlined.Pause
            NpIconSlot.PREV -> Icons.Outlined.SkipPrevious
            NpIconSlot.NEXT -> Icons.Outlined.SkipNext
            NpIconSlot.SHUFFLE -> Icons.Outlined.Shuffle
            NpIconSlot.SHUFFLE_SMART -> Icons.Outlined.AutoAwesome
            NpIconSlot.REPEAT -> Icons.Outlined.Repeat
            NpIconSlot.REPEAT_ONE -> Icons.Outlined.RepeatOne
            NpIconSlot.LYRICS -> Icons.Outlined.Lyrics
            NpIconSlot.QUEUE -> Icons.AutoMirrored.Outlined.QueueMusic
            NpIconSlot.EQ -> Icons.Outlined.Tune
            NpIconSlot.VOLUME_ON -> Icons.AutoMirrored.Outlined.VolumeUp
            NpIconSlot.VOLUME_OFF -> Icons.AutoMirrored.Outlined.VolumeOff
        }
        "sharp", "tonal_boxes", "pixel_retro" -> when (slot) {
            NpIconSlot.PLAY -> Icons.Sharp.PlayArrow
            NpIconSlot.PAUSE -> Icons.Sharp.Pause
            NpIconSlot.PREV -> Icons.Sharp.SkipPrevious
            NpIconSlot.NEXT -> Icons.Sharp.SkipNext
            NpIconSlot.SHUFFLE -> Icons.Sharp.Shuffle
            NpIconSlot.SHUFFLE_SMART -> Icons.Sharp.AutoAwesome
            NpIconSlot.REPEAT -> Icons.Sharp.Repeat
            NpIconSlot.REPEAT_ONE -> Icons.Sharp.RepeatOne
            NpIconSlot.LYRICS -> Icons.Sharp.Lyrics
            NpIconSlot.QUEUE -> Icons.AutoMirrored.Sharp.QueueMusic
            NpIconSlot.EQ -> Icons.Sharp.Tune
            NpIconSlot.VOLUME_ON -> Icons.AutoMirrored.Sharp.VolumeUp
            NpIconSlot.VOLUME_OFF -> Icons.AutoMirrored.Sharp.VolumeOff
        }
        else -> when (slot) {
            NpIconSlot.PLAY -> Icons.Rounded.PlayArrow
            NpIconSlot.PAUSE -> Icons.Rounded.Pause
            NpIconSlot.PREV -> Icons.Rounded.SkipPrevious
            NpIconSlot.NEXT -> Icons.Rounded.SkipNext
            NpIconSlot.SHUFFLE -> Icons.Rounded.Shuffle
            NpIconSlot.SHUFFLE_SMART -> Icons.Rounded.AutoAwesome
            NpIconSlot.REPEAT -> Icons.Rounded.Repeat
            NpIconSlot.REPEAT_ONE -> Icons.Rounded.RepeatOne
            NpIconSlot.LYRICS -> Icons.Rounded.Lyrics
            NpIconSlot.QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
            NpIconSlot.EQ -> Icons.Rounded.Tune
            NpIconSlot.VOLUME_ON -> Icons.AutoMirrored.Rounded.VolumeUp
            NpIconSlot.VOLUME_OFF -> Icons.AutoMirrored.Rounded.VolumeOff
        }
    }
    Icon(imageVector = vec, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size))
}

/**
 * Portada inmersiva edge-to-edge (0 dp lateral/superior) que se disuelve con máscara alpha GPU
 * directamente sobre la extensión difuminada reactiva inferior.
 */
@Composable
fun FullBleedImmersiveCoverLayer(
    isLiveRadio: Boolean,
    isRemote: Boolean,
    radioFaviconBitmap: Bitmap?,
    remoteArtwork: Bitmap?,
    track: LibraryTrack?,
    controller: PlayerController,
    displayTitle: String,
    artScale: Float,
    coverHeight: Dp,
    parallaxState: State<Offset>? = null,
    parallaxScale: Float = 0f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val targetDecodePx = remember(context) { optimalArtworkDecodePx(context, highRes = true) }
    val cachedHigh = remember(track?.id, targetDecodePx) { controller.getCachedArtwork(track?.id, targetDecodePx) }
    val localHigh by produceState<Bitmap?>(initialValue = cachedHigh, key1 = track?.id, key2 = targetDecodePx) {
        value = cachedHigh
        if (cachedHigh == null && track != null && !isRemote && !isLiveRadio) {
            value = controller.loadArtwork(track, targetDecodePx)
        }
    }
    val smoothMeltMask = remember {
        Brush.verticalGradient(
            0.00f to Color.Black,
            0.38f to Color.Black,
            0.52f to Color(0xE0000000),
            0.65f to Color(0x94000000),
            0.78f to Color(0x42000000),
            0.90f to Color(0x12000000),
            1.00f to Color.Transparent
        )
    }

    // Contenedor estacionario con máscara alfa de 7 paradas (curva S suave sin corte horizontal)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(coverHeight)
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = smoothMeltMask, blendMode = BlendMode.DstIn)
            }
    ) {
        if (isLiveRadio) {
            if (radioFaviconBitmap != null) {
                val rImg = remember(radioFaviconBitmap) { radioFaviconBitmap.asImageBitmap() }
                val isLowRes = minOf(radioFaviconBitmap.width, radioFaviconBitmap.height) < 360
                if (isLowRes) {
                    val softBackdrop = remember(radioFaviconBitmap) {
                        blurBitmapCompat(radioFaviconBitmap, 22).asImageBitmap()
                    }
                    Image(
                        bitmap = softBackdrop,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = parallaxState?.value ?: Offset.Zero
                                scaleX = 1.24f
                                scaleY = 1.24f
                                translationX = (-p.x * 8.dp.toPx() * parallaxScale)
                                translationY = (-p.y * 6.dp.toPx() * parallaxScale)
                            }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.10f),
                                        Color.Black.copy(alpha = 0.48f)
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 56.dp, bottom = 52.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val emblemShape = RoundedCornerShape(24.dp)
                        Box(
                            modifier = Modifier
                                .size((coverHeight * 0.44f).coerceIn(148.dp, 204.dp))
                                .graphicsLayer {
                                    val p = parallaxState?.value ?: Offset.Zero
                                    val s = 0.96f + 0.04f * artScale
                                    scaleX = s
                                    scaleY = s
                                    translationX = (-p.x * 9.dp.toPx() * parallaxScale)
                                    translationY = (-p.y * 6.dp.toPx() * parallaxScale)
                                }
                                .shadow(22.dp, emblemShape, clip = false)
                                .clip(emblemShape)
                                .background(Color(0xD8111318))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), emblemShape)
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = rImg,
                                contentDescription = displayTitle,
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        HiFiColors.AccentNowPlaying.copy(alpha = 0.42f),
                                        HiFiColors.SurfaceElevated.copy(alpha = 0.90f),
                                        HiFiColors.Background
                                    )
                                )
                            )
                    )
                    Image(
                        bitmap = rImg,
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = parallaxState?.value ?: Offset.Zero
                                val s = 1.09f + 0.03f * artScale + 0.04f * parallaxScale
                                val maxX = 16.dp.toPx()
                                val maxY = 12.dp.toPx()
                                scaleX = s
                                scaleY = s
                                translationX = (-p.x * 10.dp.toPx() * parallaxScale).coerceIn(-maxX, maxX)
                                translationY = (-p.y * 7.dp.toPx() * parallaxScale).coerceIn(-maxY, maxY)
                            }
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    HiFiColors.AccentNowPlaying.copy(alpha = 0.62f),
                                    HiFiColors.SurfaceElevated.copy(alpha = 0.85f),
                                    Color(0xFF0A0B0E)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radio,
                        contentDescription = displayTitle,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier
                            .size(120.dp)
                            .graphicsLayer {
                                val p = parallaxState?.value ?: Offset.Zero
                                translationX = -p.x * 8.dp.toPx() * parallaxScale
                                translationY = -p.y * 6.dp.toPx() * parallaxScale
                            }
                    )
                }
            }
        } else {
            val bmp = if (isRemote) remoteArtwork else localHigh
            if (bmp != null) {
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = parallaxState?.value ?: Offset.Zero
                            val s = 1.09f + 0.03f * artScale + 0.04f * parallaxScale
                            val maxX = 16.dp.toPx()
                            val maxY = 12.dp.toPx()
                            scaleX = s
                            scaleY = s
                            translationX = (-p.x * 10.dp.toPx() * parallaxScale).coerceIn(-maxX, maxX)
                            translationY = (-p.y * 7.dp.toPx() * parallaxScale).coerceIn(-maxY, maxY)
                        }
                )
            }
        }
    }
}

/**
 * Escenario de portada con los 10 estilos de reproductor grande.
 */
@Composable
fun NowPlayingArtworkStage(
    design: KairoDesignConfig,
    isLiveRadio: Boolean,
    isRemote: Boolean,
    isPlayingNow: Boolean,
    radioFaviconBitmap: Bitmap?,
    remoteArtwork: Bitmap?,
    track: LibraryTrack?,
    controller: PlayerController,
    displayTitle: String,
    radioStationName: String?,
    signalLabel: String,
    bgTop: Color,
    artScale: Float,
    artBoxSize: Dp,
    parallaxState: State<Offset>,
    displayArtistLabel: String = "",
    outputName: String = "",
    volumePercent: Int = 100,
    fullBleedHandledExternally: Boolean = false,
    fullBleedSpacerHeight: Dp = 280.dp,
    modifier: Modifier = Modifier
) {
    val accent = HiFiColors.AccentNowPlaying
    val layout = design.npLayoutStyle
    val stagePScale = if (design.npParallaxEnabled) design.npParallaxStrength else 0f

    val spinInf = rememberInfiniteTransition(label = "vinylSpin")
    val spinAngle by spinInf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "vinylAngle"
    )
    var frozenAngle by remember { mutableFloatStateOf(0f) }
    val activeAngle = if (isPlayingNow) {
        frozenAngle = spinAngle
        spinAngle
    } else {
        frozenAngle
    }

    @Composable
    fun RenderArtImage(shape: androidx.compose.ui.graphics.Shape, cornerDp: Dp, fillParent: Boolean = true) {
        val m = if (fillParent) Modifier.fillMaxSize() else Modifier.size(artBoxSize)
        if (isLiveRadio) {
            Box(
                modifier = m
                    .clip(shape)
                    .background(HiFiColors.SurfaceElevated)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
                contentAlignment = Alignment.Center
            ) {
                if (radioFaviconBitmap != null) {
                    val rImg = remember(radioFaviconBitmap) { radioFaviconBitmap.asImageBitmap() }
                    val softBg = remember(radioFaviconBitmap) { blurBitmapCompat(radioFaviconBitmap, 18).asImageBitmap() }
                    Image(
                        bitmap = softBg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.36f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize(0.72f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xCC111318))
                            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = rImg,
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Fit,
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(KairoRadii.Artwork))
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radio,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(72.dp)
                        )
                        Text(
                            text = radioStationName ?: displayTitle,
                            color = Color.White,
                            fontFamily = KairoActiveFont,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else if (isRemote && remoteArtwork != null) {
            val remoteImg = remember(remoteArtwork) { remoteArtwork.asImageBitmap() }
            Image(
                bitmap = remoteImg,
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                modifier = m
                    .clip(shape)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            )
        } else {
            val stageContext = LocalContext.current
            val stageDecodePx = remember(stageContext) { optimalArtworkDecodePx(stageContext, highRes = true) }
            TrackArtwork(
                track = track,
                controller = controller,
                size = 330.dp,
                cornerRadius = cornerDp,
                decodePx = stageDecodePx,
                showObi = false,
                modifier = m.clip(shape)
            )
        }
    }

    when (layout) {
        "tonal_poster" -> {
            if (fullBleedHandledExternally) {
                Spacer(modifier = modifier.fillMaxWidth().height(fullBleedSpacerHeight))
            } else {
                val useSoftMask = design.npBackgroundStyle == "blur" || design.npBackgroundStyle == "blur_vivid"
                Box(
                    modifier = modifier
                        .fillMaxWidth()
                        .aspectRatio(0.96f)
                        .graphicsLayer {
                            val s = 0.98f + 0.02f * artScale
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(if (useSoftMask) 16.dp else 0.dp))
                ) {
                    RenderArtImage(RoundedCornerShape(if (useSoftMask) 16.dp else 0.dp), if (useSoftMask) 16.dp else 0.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.16f),
                                    0.22f to Color.Transparent,
                                    0.60f to Color.Transparent,
                                    0.88f to bgTop.copy(alpha = if (useSoftMask) 0.45f else 0.72f),
                                    1.0f to bgTop.copy(alpha = if (useSoftMask) 0.72f else 0.94f)
                                )
                            )
                    )
                }
            }
        }

        "sheet_drawer" -> {
            val cardCorner = KairoRadii.Card.coerceAtLeast(10.dp)
            Box(
                modifier = modifier
                    .size(artBoxSize * 1.02f)
                    .graphicsLayer {
                        val p = parallaxState.value
                        scaleX = artScale
                        scaleY = artScale
                        translationX = -p.x * 3.dp.toPx() * stagePScale
                        translationY = -p.y * 2.dp.toPx() * stagePScale
                    }
                    .shadow(22.dp, RoundedCornerShape(cardCorner), clip = false),
                contentAlignment = Alignment.Center
            ) {
                RenderArtImage(RoundedCornerShape(cardCorner), cardCorner)
            }
        }

        "cassette_deck" -> {
            val deckW = (artBoxSize * 1.08f).coerceAtLeast(260.dp)
            val deckH = (deckW * 0.66f).coerceAtLeast(172.dp)
            val shellCorner = 12.dp
            Column(
                modifier = modifier
                    .width(deckW)
                    .height(deckH)
                    .graphicsLayer {
                        val p = parallaxState.value
                        scaleX = artScale
                        scaleY = artScale
                        translationX = -p.x * 4.dp.toPx() * stagePScale
                        translationY = -p.y * 3.dp.toPx() * stagePScale
                        rotationY = p.x * 2.2f * stagePScale
                        rotationX = -p.y * 1.8f * stagePScale
                        cameraDistance = 18f * density
                    }
                    .shadow(20.dp, RoundedCornerShape(shellCorner), clip = false)
                    .kairoMaterialSurface(
                        shape = RoundedCornerShape(shellCorner),
                        baseColor = Color(0xFF1A1C21),
                        accentTint = accent,
                        borderColor = Color.White.copy(alpha = 0.16f)
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFF1ECE1))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayTitle,
                            color = Color(0xFF141518),
                            fontFamily = KairoActiveFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (displayArtistLabel.isNotBlank()) displayArtistLabel else "SIDE A · HI-RES TAPE",
                            color = Color(0xFF555961),
                            fontFamily = KairoMonoFont,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "A",
                        color = accent,
                        fontFamily = KairoMonoFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0A0B0E))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(2) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1E2026))
                                    .border(2.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                    .graphicsLayer { rotationZ = activeAngle },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val r = size.minDimension / 2f
                                    drawCircle(accent.copy(alpha = 0.28f), radius = r * 0.72f, style = Stroke(width = 4.dp.toPx()))
                                    for (sp in 0 until 6) {
                                        val ang = Math.toRadians(sp * 60.0)
                                        val sx = center.x + (kotlin.math.cos(ang) * r * 0.30f).toFloat()
                                        val sy = center.y + (kotlin.math.sin(ang) * r * 0.30f).toFloat()
                                        val ex = center.x + (kotlin.math.cos(ang) * r * 0.62f).toFloat()
                                        val ey = center.y + (kotlin.math.sin(ang) * r * 0.62f).toFloat()
                                        drawLine(Color.White.copy(alpha = 0.75f), Offset(sx, sy), Offset(ex, ey), strokeWidth = 2.dp.toPx())
                                    }
                                    drawCircle(Color(0xFF0A0B0E), radius = r * 0.26f)
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.56f)
                            .height(6.dp)
                            .background(Color(0xFF231917))
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f)))
                    Text(
                        text = signalLabel.take(26),
                        color = accent,
                        fontFamily = KairoMonoFont,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.28f)))
                }
            }
        }

        "bento_studio" -> {
            val corner = KairoRadii.Card.coerceIn(8.dp, 20.dp)
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = parallaxState.value
                        translationX = -p.x * 3.5.dp.toPx() * stagePScale
                        translationY = -p.y * 2.5.dp.toPx() * stagePScale
                    },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.45f)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            scaleX = artScale
                            scaleY = artScale
                        }
                        .shadow(16.dp, RoundedCornerShape(corner), clip = false)
                ) {
                    RenderArtImage(RoundedCornerShape(corner), corner)
                }
                Column(
                    modifier = Modifier.weight(0.95f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BentoTile(
                        label = "SEÑAL",
                        value = signalLabel.substringBefore(" ·").take(12).ifBlank { "HI-RES" },
                        accent = accent,
                        corner = corner
                    )
                    BentoTile(
                        label = "SALIDA",
                        value = outputName.take(12).ifBlank { "SISTEMA" },
                        accent = HiFiColors.AccentBitPerfect,
                        corner = corner
                    )
                    BentoTile(
                        label = "VOLUMEN",
                        value = "$volumePercent%",
                        accent = HiFiColors.TextPrimary,
                        corner = corner
                    )
                }
            }
        }

        "immersive_bleed" -> {
            if (fullBleedHandledExternally) {
                Spacer(modifier = modifier.fillMaxWidth().height(fullBleedSpacerHeight))
            } else {
                Box(
                    modifier = modifier
                        .fillMaxWidth()
                        .aspectRatio(1.02f)
                        .graphicsLayer {
                            val s = 0.96f + 0.04f * artScale
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(KairoRadii.Card.coerceAtLeast(8.dp)))
                ) {
                    RenderArtImage(RoundedCornerShape(KairoRadii.Card.coerceAtLeast(8.dp)), KairoRadii.Card.coerceAtLeast(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.62f to Color.Transparent,
                                    1.0f to HiFiColors.Background.copy(alpha = 0.92f)
                                )
                            )
                    )
                }
            }
        }

        "vinyl_stage" -> {
            val discSize = artBoxSize * 0.96f
                Box(
                    modifier = modifier
                        .size(discSize)
                        .graphicsLayer {
                            val p = parallaxState.value
                            scaleX = artScale
                            scaleY = artScale
                            translationX = -p.x * 5.dp.toPx() * stagePScale
                            translationY = -p.y * 4.dp.toPx() * stagePScale
                            rotationY = p.x * 2.8f * stagePScale
                            rotationX = -p.y * 2.4f * stagePScale
                            cameraDistance = 18f * density
                        }
                        .shadow(28.dp, CircleShape, ambientColor = bgTop, spotColor = bgTop, clip = false),
                    contentAlignment = Alignment.Center
                ) {
                // Dark outer vinyl ring
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF1F2127), Color(0xFF0A0B0E), Color(0xFF191B20), Color(0xFF08090C))
                            )
                        )
                        .border(1.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .graphicsLayer { rotationZ = activeAngle },
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle groove lines
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxR = size.minDimension / 2f
                        listOf(0.92f, 0.86f, 0.80f, 0.74f).forEach { frac ->
                            drawCircle(
                                color = Color.White.copy(alpha = 0.055f),
                                radius = maxR * frac,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
                    // Center spinning artwork label
                    Box(
                        modifier = Modifier
                            .size(discSize * 0.68f)
                            .clip(CircleShape)
                            .border(2.dp, Color.Black.copy(alpha = 0.55f), CircleShape)
                    ) {
                        RenderArtImage(CircleShape, 200.dp)
                    }
                    // Center spindle hole
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(HiFiColors.Background)
                            .border(2.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                    )
                }
            }
        }

        "compact_deck" -> {
            val deckSize = (artBoxSize * 0.84f).coerceAtLeast(180.dp)
            val corner = KairoRadii.Control.coerceAtMost(6.dp)
            Column(
                modifier = modifier
                    .width(deckSize + 20.dp)
                    .graphicsLayer {
                        val p = parallaxState.value
                        scaleX = artScale
                        scaleY = artScale
                        translationX = -p.x * 4.dp.toPx() * stagePScale
                        translationY = -p.y * 3.dp.toPx() * stagePScale
                        rotationY = p.x * 2.0f * stagePScale
                        rotationX = -p.y * 1.6f * stagePScale
                        cameraDistance = 18f * density
                    }
                    .kairoMaterialSurface(
                        shape = RoundedCornerShape(corner),
                        baseColor = HiFiColors.Surface,
                        accentTint = accent,
                        borderColor = HiFiColors.BorderStrong
                    )
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DECK // 01",
                        color = HiFiColors.TextMuted,
                        fontFamily = KairoMonoFont,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = signalLabel.take(22),
                        color = accent,
                        fontFamily = KairoMonoFont,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(deckSize)
                        .graphicsLayer {
                            scaleX = artScale
                            scaleY = artScale
                        }
                ) {
                    RenderArtImage(RoundedCornerShape(corner), corner)
                }
            }
        }

        "cyber_hud" -> {
            val hudSize = artBoxSize * 0.94f
            Box(
                modifier = modifier
                    .size(hudSize + 18.dp)
                    .graphicsLayer {
                        val p = parallaxState.value
                        scaleX = artScale
                        scaleY = artScale
                        translationX = -p.x * 4.dp.toPx() * stagePScale
                        translationY = -p.y * 3.dp.toPx() * stagePScale
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(hudSize)
                        .shadow(24.dp, RoundedCornerShape(2.dp), ambientColor = accent, spotColor = accent, clip = false)
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(2.dp))
                ) {
                    RenderArtImage(RoundedCornerShape(2.dp), 2.dp)
                }
                // Neon corner HUD brackets
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bLen = 20.dp.toPx()
                    val stroke = 2.6.dp.toPx()
                    val w = size.width
                    val h = size.height
                    // Top-left
                    drawLine(accent, Offset(0f, 0f), Offset(bLen, 0f), stroke)
                    drawLine(accent, Offset(0f, 0f), Offset(0f, bLen), stroke)
                    // Top-right
                    drawLine(accent, Offset(w, 0f), Offset(w - bLen, 0f), stroke)
                    drawLine(accent, Offset(w, 0f), Offset(w, bLen), stroke)
                    // Bottom-left
                    drawLine(accent, Offset(0f, h), Offset(bLen, h), stroke)
                    drawLine(accent, Offset(0f, h), Offset(0f, h - bLen), stroke)
                    // Bottom-right
                    drawLine(accent, Offset(w, h), Offset(w - bLen, h), stroke)
                    drawLine(accent, Offset(w, h), Offset(w, h - bLen), stroke)
                }
                Text(
                    text = "SYS // SIGNAL",
                    color = accent,
                    fontFamily = KairoMonoFont,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(0.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        "pixel_retro" -> {
            val pxSize = artBoxSize * 0.90f
            Box(
                modifier = modifier
                    .size(pxSize + 14.dp)
                    .graphicsLayer {
                        val p = parallaxState.value
                        scaleX = artScale
                        scaleY = artScale
                        translationX = -p.x * 4.dp.toPx() * stagePScale
                        translationY = -p.y * 3.dp.toPx() * stagePScale
                    }
                    .background(Color.Black)
                    .border(3.dp, accent, RoundedCornerShape(0.dp))
                    .padding(4.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(0.dp))
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                RenderArtImage(RoundedCornerShape(0.dp), 0.dp)
            }
        }

        else -> {
            // classic_card (respects npArtworkStyle: rounded | square | glow | circle)
            val isCircleArt = design.npArtworkStyle == "circle"
            val artCorner = when (design.npArtworkStyle) {
                "square" -> 4.dp
                "circle" -> 200.dp
                else -> KairoRadii.Card.coerceAtLeast(12.dp)
            }
            val shape = if (isCircleArt) CircleShape else RoundedCornerShape(artCorner)
            Box(
                modifier = modifier
                    .size(artBoxSize)
                    .graphicsLayer {
                        val p = parallaxState.value
                        scaleX = artScale
                        scaleY = artScale
                        translationX = -p.x * 5.dp.toPx() * stagePScale
                        translationY = -p.y * 4.dp.toPx() * stagePScale
                        rotationY = p.x * 2.4f * stagePScale
                        rotationX = -p.y * 2.0f * stagePScale
                        cameraDistance = 18f * density
                    }
                    .then(
                        if (design.npArtworkStyle == "glow") {
                            Modifier.shadow(34.dp, shape, ambientColor = bgTop, spotColor = bgTop, clip = false)
                        } else {
                            Modifier.shadow(24.dp, shape, clip = false)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                RenderArtImage(shape, artCorner)
            }
        }
    }
}

/**
 * Menú Live de Apariencia del Reproductor Grande (ModalBottomSheet translúcido).
 * Permite probar estilos, barras, íconos, fondos, onda reactiva y tipografías EN VIVO.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingAppearanceSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val design = KairoDesignStore.config
    val accent = HiFiColors.AccentNowPlaying
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        containerColor = HiFiColors.Surface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(topStart = KairoRadii.Dialog, topEnd = KairoRadii.Dialog)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Palette, null, tint = accent, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Apariencia del Reproductor",
                        color = HiFiColors.TextPrimary,
                        fontFamily = KairoActiveFont,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "EN VIVO",
                    color = HiFiColors.AccentOnFill,
                    fontFamily = KairoMonoFont,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(KairoRadii.Control))
                        .background(accent)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            // Quick style shortcuts
            SheetChipSection(
                label = "Atajos de estilo completo",
                options = QUICK_STYLE_SHORTCUTS,
                selected = design.presetId,
                onSelect = { presetId -> KairoDesignStore.applyPreset(context, presetId) }
            )

            HorizontalDivider(color = HiFiColors.BorderSubtle)

            // 1. 6 Now Playing Layouts
            SheetChipSection(
                label = "Estilo de reproductor (10)",
                options = NP_LAYOUT_OPTIONS,
                selected = design.npLayoutStyle,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npLayoutStyle = v) } }
            )

            // 2. 12 Seekbar Styles + Grosor configurable
            SheetChipSection(
                label = "Barra de progreso (12)",
                options = NP_SEEKBAR_OPTIONS,
                selected = design.npSeekbarStyle,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npSeekbarStyle = v) } }
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Grosor de barra", color = HiFiColors.TextSecondary, fontSize = 11.5.sp)
                    Text("${design.npSeekbarThicknessDp.roundToInt()} dp", color = accent, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = design.npSeekbarThicknessDp,
                    onValueChange = { th -> KairoDesignStore.update(context) { it.copy(npSeekbarThicknessDp = th) } },
                    valueRange = 2f..10f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = HiFiColors.SurfaceElevated
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Tamaños y escala de elementos
            Text("Tamaños y escala", color = HiFiColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            SheetScaleSlider("Tamaño de portada", design.npArtworkScale, accent) { v ->
                KairoDesignStore.update(context) { it.copy(npArtworkScale = v) }
            }
            SheetScaleSlider("Tamaño de botones", design.npControlsScale, accent) { v ->
                KairoDesignStore.update(context) { it.copy(npControlsScale = v) }
            }
            SheetScaleSlider("Tamaño de textos", design.npTextScale, accent) { v ->
                KairoDesignStore.update(context) { it.copy(npTextScale = v) }
            }

            // 3. 8 Icon Packs
            SheetChipSection(
                label = "Paquete de íconos (8)",
                options = NP_ICON_PACK_OPTIONS,
                selected = design.npIconPack,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npIconPack = v) } }
            )

            HorizontalDivider(color = HiFiColors.BorderSubtle)

            // 4. Fondo, blur reactivo y Onda reactiva (Waveform)
            SheetToggleRow(
                title = "Blur reactivo a la música",
                subtitle = "El fondo difuminado respira y se mueve al ritmo de la canción",
                checked = design.npBlurReactive,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npBlurReactive = on) } }
            )

            SheetToggleRow(
                title = "Efecto Parallax (sensor)",
                subtitle = "Profundidad sutil en portada, fondo, blur y barra al inclinar el dispositivo",
                checked = design.npParallaxEnabled,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npParallaxEnabled = on) } }
            )

            if (design.npParallaxEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Intensidad de parallax", color = HiFiColors.TextSecondary, fontSize = 11.5.sp)
                        Text(
                            "${(design.npParallaxStrength * 100f).roundToInt()}%",
                            color = accent,
                            fontFamily = KairoMonoFont,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = design.npParallaxStrength,
                        onValueChange = { v -> KairoDesignStore.update(context) { it.copy(npParallaxStrength = v) } },
                        valueRange = 0.20f..1.40f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = HiFiColors.SurfaceElevated
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SheetToggleRow(
                title = "Onda reactiva (Waveform)",
                subtitle = "Muestra el visualizador de audio detrás de la canción",
                checked = design.npWaveformEnabled,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npWaveformEnabled = on) } }
            )

            SheetChipSection(
                label = "Transparencia / Cristal (6)",
                options = SURFACE_MATERIAL_OPTIONS,
                selected = design.surfaceMaterial,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", surfaceMaterial = v) } }
            )

            SheetChipSection(
                label = "Fondo del reproductor (6)",
                options = NP_BACKGROUND_OPTIONS,
                selected = design.npBackgroundStyle,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npBackgroundStyle = v) } }
            )

            if (design.npBackgroundStyle == "blur" || design.npBackgroundStyle == "blur_vivid") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Intensidad de desenfoque", color = HiFiColors.TextSecondary, fontSize = 11.5.sp)
                        Text(
                            "${(design.npBlurIntensity * 100f).roundToInt()}%",
                            color = accent,
                            fontFamily = KairoMonoFont,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = design.npBlurIntensity,
                        onValueChange = { b -> KairoDesignStore.update(context) { it.copy(npBlurIntensity = b) } },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = HiFiColors.SurfaceElevated
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 5. Portada & Botón Play
            SheetChipSection(
                label = "Forma de portada (clásico)",
                options = NP_ARTWORK_OPTIONS,
                selected = design.npArtworkStyle,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npArtworkStyle = v) } }
            )

            SheetChipSection(
                label = "Estilo de botón Play / Pause",
                options = NP_PLAY_STYLE_OPTIONS,
                selected = design.npPlayStyle,
                onSelect = { v -> KairoDesignStore.update(context) { it.copy(presetId = "custom", npPlayStyle = v) } }
            )

            HorizontalDivider(color = HiFiColors.BorderSubtle)

            // 6. Tipografía rápida (9 fuentes reales)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Tipografía (9 estilos reales)",
                    color = HiFiColors.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KairoFontOptions.forEach { (id, label) ->
                        val active = design.fontFamilyId == id
                        val bg by animateColorAsState(if (active) accent else HiFiColors.SurfaceElevated, tween(160), label = "fBg")
                        val fg by animateColorAsState(if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, tween(160), label = "fFg")
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(KairoRadii.Control))
                                .background(bg)
                                .border(1.dp, if (active) accent else HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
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
            }

            // 7. Extras
            SheetToggleRow(
                title = "Mostrar badge de formato",
                subtitle = "Etiqueta PCM / DSD / Hi-Res bajo la barra de progreso",
                checked = design.npShowQualityBadge,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npShowQualityBadge = on) } }
            )
            SheetToggleRow(
                title = "Mostrar Aleatorio / Repetir",
                subtitle = "Controles laterales junto a Anterior y Siguiente",
                checked = design.npShowShuffleRepeat,
                onCheckedChange = { on -> KairoDesignStore.update(context) { it.copy(npShowShuffleRepeat = on) } }
            )
        }
    }
}

@Composable
private fun SheetChipSection(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val accent = HiFiColors.AccentNowPlaying
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = HiFiColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (id, text) ->
                val active = selected == id
                val bg by animateColorAsState(if (active) accent else HiFiColors.SurfaceElevated, tween(150), label = "scBg")
                val fg by animateColorAsState(if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, tween(150), label = "scFg")
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(KairoRadii.Control))
                        .background(bg)
                        .border(1.dp, if (active) accent else HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                        .clickable { onSelect(id) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = text,
                        color = fg,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetToggleRow(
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
private fun BentoTile(
    label: String,
    value: String,
    accent: Color,
    corner: Dp
) {
    val tileShape = RoundedCornerShape(corner.coerceAtMost(14.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .kairoMaterialSurface(
                shape = tileShape,
                baseColor = Color(0xFF1A1C22),
                accentTint = accent,
                borderColor = Color.White.copy(alpha = 0.14f),
                isControl = true
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = HiFiColors.TextMuted,
            fontFamily = KairoMonoFont,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = value,
            color = accent,
            fontFamily = KairoActiveFont,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SheetScaleSlider(
    label: String,
    value: Float,
    accent: Color,
    onChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = HiFiColors.TextSecondary, fontSize = 11.sp)
            Text("${(value * 100f).roundToInt()}%", color = accent, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0.80f..1.25f,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = HiFiColors.SurfaceElevated
            ),
            modifier = Modifier.fillMaxWidth().height(26.dp)
        )
    }
}

/**
 * Barra de volumen horizontal personalizada con el mismo grosor y tallo vertical
 * proporcional que la barra de reproducción.
 */
@Composable
fun NowPlayingInlineVolumeBar(
    volumePercent: Int,
    thicknessDp: Float,
    accentColor: Color,
    onVolumeChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val frac = (volumePercent.coerceIn(0, 100) / 100f)
    val thickScale = (thicknessDp / 4f).coerceIn(0.5f, 2.5f)
    val boxH = (24f + (thicknessDp - 4f).coerceAtLeast(0f) * 1.4f).dp
    Box(
        modifier = modifier
            .height(boxH)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onVolumeChange((f * 100f).roundToInt())
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val f = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onVolumeChange((f * 100f).roundToInt())
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(boxH)) {
            val w = size.width
            val cy = size.height / 2f
            val railH = thicknessDp.coerceIn(2f, 9f).dp.toPx()
            val cr = CornerRadius(railH / 2f, railH / 2f)
            val fillW = w * frac
            drawRoundRect(
                color = Color.White.copy(alpha = 0.18f),
                topLeft = Offset(0f, cy - railH / 2f),
                size = Size(w, railH),
                cornerRadius = cr
            )
            if (fillW > 1f) {
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(0f, cy - railH / 2f),
                    size = Size(fillW, railH),
                    cornerRadius = cr
                )
            }
            val stemW = (4.0f * thickScale.coerceIn(0.75f, 1.85f)).dp.toPx()
            val stemH = (14f + (thicknessDp - 4f) * 1.2f).coerceIn(10f, 24f).dp.toPx()
            val sx = fillW.coerceIn(stemW / 2f, (w - stemW / 2f).coerceAtLeast(stemW / 2f))
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(sx - stemW / 2f, cy - stemH / 2f),
                size = Size(stemW, stemH),
                cornerRadius = CornerRadius(stemW / 2f, stemW / 2f)
            )
        }
    }
}
