package com.hifi.dacplayer.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoGlassLevel
import com.hifi.dacplayer.ui.theme.KairoGlassTokens

/**
 * Estado compartido de inclinación del dispositivo para que todos los planos
 * (fondo, portadas, brillos de cristal, controles y mini-player) respondan
 * con parallax coherente sin pasar props manualmente por cada pantalla.
 */
val LocalKairoParallax = staticCompositionLocalOf<State<Offset>> { mutableStateOf(Offset.Zero) }

/**
 * Captura real en GPU del contenido desplazable (Android 12+ / Compose 1.7
 * GraphicsLayer + BlurEffect) para aplicar desenfoque de fondo real debajo de
 * mini-player, barra inferior y controles translúcidos — cero dependencias extra.
 */
class KairoBackdropState(val sourceLayer: GraphicsLayer) {
    var sourceWindowPos by mutableStateOf(Offset.Zero)
    var hasRecorded by mutableStateOf(false)
    @Volatile var recordVersion: Int = 0
}

val LocalKairoBackdrop = staticCompositionLocalOf<KairoBackdropState?> { null }
val LocalKairoTopBarInset = staticCompositionLocalOf { 0.dp }

@Composable
fun rememberKairoBackdropState(): KairoBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { KairoBackdropState(layer) }
}

/**
 * Marca el contenedor de contenido cuyo renderizado se captura para el blur
 * real de las superficies de cristal superpuestas. Sin costo cuando [active]
 * es false o en Android < 12.
 */
fun Modifier.kairoBackdropSource(
    state: KairoBackdropState,
    active: Boolean
): Modifier {
    if (!active || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    return this
        .onGloballyPositioned { coords ->
            state.sourceWindowPos = coords.positionInWindow()
        }
        .drawWithContent {
            state.sourceLayer.record {
                this@drawWithContent.drawContent()
            }
            state.hasRecorded = true
            state.recordVersion++
            drawLayer(state.sourceLayer)
        }
}

/**
 * 6 materiales de transparencia / cristal disponibles en toda la app.
 */
val SURFACE_MATERIAL_OPTIONS: List<Pair<String, String>> = listOf(
    "normal" to "Normal",
    "liquid_glass" to "Cristal Líquido",
    "glossy_2000s" to "Cristal 2000s",
    "frosted_acrylic" to "Acrílico",
    "smoked_glass" to "Vidrio Ahumado",
    "holo_prism" to "Prisma"
)

/**
 * Lee la inclinación física del teléfono con un filtro pasa-bajos suave solo cuando
 * [enabled] es true y la Activity está en primer plano (ON_RESUME), evitando drenar
 * batería y CPU cuando la app está en segundo plano.
 */
@Composable
fun rememberDeviceParallax(enabled: Boolean = true): State<Offset> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val parallaxState = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(context, lifecycleOwner, enabled) {
        if (!enabled) {
            parallaxState.value = Offset.Zero
            return@DisposableEffect onDispose {}
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var initialized = false
        var baseX = 0f
        var baseY = 0f
        var smoothX = 0f
        var smoothY = 0f
        var registered = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = event.values.getOrNull(0) ?: return
                val gy = event.values.getOrNull(1) ?: return

                if (!initialized) {
                    baseX = gx
                    baseY = gy
                    initialized = true
                } else {
                    baseX += (gx - baseX) * 0.008f
                    baseY += (gy - baseY) * 0.008f
                }

                val targetX = (-(gx - baseX) / 2.7f).coerceIn(-1f, 1f)
                val targetY = ((gy - baseY) / 2.7f).coerceIn(-1f, 1f)

                smoothX += (targetX - smoothX) * 0.22f
                smoothY += (targetY - smoothY) * 0.22f

                val cur = parallaxState.value
                if (kotlin.math.abs(smoothX - cur.x) > 0.012f ||
                    kotlin.math.abs(smoothY - cur.y) > 0.012f
                ) {
                    parallaxState.value = Offset(smoothX, smoothY)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun register() {
            if (!registered) {
                sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                registered = true
            }
        }

        fun unregister() {
            if (registered) {
                sensorManager.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    return parallaxState
}

/**
 * Superficie unificada que aplica el material de transparencia seleccionado
 * (Normal, Cristal Líquido, Cristal 2000s, Acrílico, Vidrio Ahumado o Prisma)
 * con brillos especulares reactivos al parallax y desenfoque GPU real de fondo
 * cuando [useLiveBackdropBlur] es true (Android 12+), o velo esmerilado de
 * alta legibilidad en Android 8–11 para que el texto de atrás nunca se encime.
 */
@Composable
fun Modifier.kairoMaterialSurface(
    shape: Shape,
    baseColor: Color = HiFiColors.Surface,
    accentTint: Color = HiFiColors.AccentNowPlaying,
    elevated: Boolean = false,
    borderColor: Color = HiFiColors.BorderSubtle,
    isControl: Boolean = false,
    useLiveBackdropBlur: Boolean = false,
    backdropLuminanceOverride: Float? = null
): Modifier {
    val design = KairoDesignStore.config
    val material = design.surfaceMaterial
    val isGlassSurface = design.isGlass || material != "normal"
    val gLevel = design.glassLevel
    val pScale = if (design.npParallaxEnabled) design.npParallaxStrength else 0f
    val borderMul = when (design.borderStrength) {
        "none" -> 0f
        "strong" -> 1.35f
        else -> 1f
    }
    val parallaxState = LocalKairoParallax.current
    val backdropState = LocalKairoBackdrop.current
    val effectiveGlass = KairoGlassTokens.rememberEffectiveGlassLevel()
    val effectiveGlassSpec = KairoGlassTokens.specFor(effectiveGlass)
    val canLiveBlur = useLiveBackdropBlur &&
        isGlassSurface &&
        effectiveGlass != KairoGlassLevel.Flat &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        backdropState != null
    val blurLayer = if (canLiveBlur) rememberGraphicsLayer() else null
    var overlayPos by remember { mutableStateOf(Offset.Zero) }
    val blurCache = remember { intArrayOf(-1, 0, 0, 0, 0) } // [version, x, y, w, h]

    val positionedMod = if (canLiveBlur) {
        this.onGloballyPositioned { coords ->
            overlayPos = coords.positionInWindow()
        }
    } else {
        this
    }

    return positionedMod
        .clip(shape)
        .drawBehind {
            val w = size.width
            val h = size.height
            val px = parallaxState.value.x * pScale
            val py = parallaxState.value.y * pScale

            val drewLiveBlur = if (
                canLiveBlur &&
                blurLayer != null &&
                backdropState != null &&
                backdropState.hasRecorded &&
                w >= 4f &&
                h >= 4f
            ) {
                val blurDp = when {
                    effectiveGlass == KairoGlassLevel.Liquid || effectiveGlass == KairoGlassLevel.Frosted -> effectiveGlassSpec.blurDp
                    material == "liquid_glass" -> 22.dp
                    material == "glossy_2000s" -> 18.dp
                    material == "frosted_acrylic" -> 26.dp
                    material == "smoked_glass" -> 16.dp
                    material == "holo_prism" -> 20.dp
                    else -> 0.dp
                }
                // Downsampling 1/4: 16× menos píxeles difuminados en GPU sin perder calidad visual en radios 16–26 dp
                val ds = 0.25f
                val rw = (w * ds).toInt().coerceAtLeast(1)
                val rh = (h * ds).toInt().coerceAtLeast(1)
                val ox = overlayPos.x.toInt()
                val oy = overlayPos.y.toInt()
                val curVer = backdropState.recordVersion
                // Regraba solo cuando cambia contenido, tamaño o posición (desacoplado del sensor parallax)
                if (blurCache[0] != curVer || blurCache[1] != ox || blurCache[2] != oy ||
                    blurCache[3] != rw || blurCache[4] != rh
                ) {
                    val blurPx = (blurDp.toPx() * ds).coerceAtLeast(1f)
                    blurLayer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                    val dx = backdropState.sourceWindowPos.x - overlayPos.x
                    val dy = backdropState.sourceWindowPos.y - overlayPos.y
                    blurLayer.record(size = IntSize(rw, rh)) {
                        scale(scaleX = ds, scaleY = ds, pivot = Offset.Zero) {
                            drawRect(HiFiColors.Background)
                            translate(left = dx, top = dy) {
                                drawLayer(backdropState.sourceLayer)
                            }
                        }
                    }
                    blurCache[0] = curVer; blurCache[1] = ox; blurCache[2] = oy
                    blurCache[3] = rw; blurCache[4] = rh
                }
                scale(scaleX = 1f / ds, scaleY = 1f / ds, pivot = Offset.Zero) {
                    drawLayer(blurLayer)
                }
                true
            } else {
                false
            }

            val yb = (backdropLuminanceOverride ?: HiFiColors.activeArtworkLuminance).coerceIn(0f, 1f)
            val tintShift = (design.glassTintLevel - 0.5f) * 0.18f
            val adaptiveScrim = (0.58f + 0.28f * Math.pow(yb.toDouble(), 0.6).toFloat() + tintShift).coerceIn(0.56f, 0.90f)
            val useAdaptive = drewLiveBlur || backdropLuminanceOverride != null

            when (material) {
                "liquid_glass" -> {
                    val alpha = when {
                        useAdaptive -> adaptiveScrim
                        useLiveBackdropBlur -> 0.88f // Fallback legible en Android 8–11 o primer frame
                        isControl -> (adaptiveScrim - 0.14f).coerceAtLeast(0.42f)
                        elevated -> (adaptiveScrim - 0.06f).coerceAtLeast(0.48f)
                        else -> (adaptiveScrim - 0.06f).coerceAtLeast(0.48f)
                    }
                    drawRect(baseColor.copy(alpha = alpha))
                    // Brillo refractivo diagonal que acompaña la inclinación del teléfono
                    val sheenStart = Offset(w * (0.08f + px * 0.26f), h * (-0.1f + py * 0.18f))
                    val sheenEnd = Offset(w * (0.92f + px * 0.14f), h * (1.05f + py * 0.14f))
                    drawRect(
                        brush = Brush.linearGradient(
                            0.0f to Color.White.copy(alpha = if (isControl) 0.14f else 0.09f),
                            0.36f to Color.White.copy(alpha = 0.03f),
                            0.68f to Color.Transparent,
                            1.0f to accentTint.copy(alpha = 0.14f),
                            start = sheenStart,
                            end = sheenEnd
                        )
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                            startY = 0f,
                            endY = (h * 0.32f).coerceAtLeast(1f)
                        )
                    )
                }

                "glossy_2000s" -> {
                    val bodyAlpha = when {
                        useAdaptive -> (adaptiveScrim + 0.06f).coerceIn(0.64f, 0.92f)
                        useLiveBackdropBlur -> 0.90f
                        isControl -> (adaptiveScrim - 0.06f).coerceAtLeast(0.50f)
                        elevated -> (adaptiveScrim + 0.02f).coerceAtLeast(0.58f)
                        else -> adaptiveScrim
                    }
                    drawRect(baseColor.copy(alpha = bodyAlpha))
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.12f),
                            0.52f to Color.Transparent,
                            1.0f to accentTint.copy(alpha = 0.22f)
                        )
                    )
                    // Reflejo especular confinado al bisel superior (28%) para no cruzar títulos/subtítulos
                    val glossSplit = (0.28f + py * 0.03f).coerceIn(0.22f, 0.34f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = if (isControl) 0.26f else 0.22f),
                            (glossSplit * 0.72f) to Color.White.copy(alpha = 0.06f),
                            glossSplit to Color.Transparent,
                            1.0f to Color.Transparent
                        )
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.09f), Color.Transparent),
                            center = Offset(w * (0.28f + px * 0.28f), h * 0.10f),
                            radius = (maxOf(w, h) * 0.50f).coerceAtLeast(1f)
                        )
                    )
                }

                "frosted_acrylic" -> {
                    val alpha = when {
                        useAdaptive -> (adaptiveScrim + 0.10f).coerceIn(0.68f, 0.94f)
                        useLiveBackdropBlur -> 0.92f
                        isControl -> (adaptiveScrim - 0.08f).coerceAtLeast(0.48f)
                        elevated -> (adaptiveScrim + 0.04f).coerceAtLeast(0.62f)
                        else -> (adaptiveScrim + 0.02f).coerceAtLeast(0.60f)
                    }
                    drawRect(baseColor.copy(alpha = alpha))
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.09f),
                            0.50f to Color.White.copy(alpha = 0.02f),
                            1.0f to Color.Black.copy(alpha = 0.08f)
                        )
                    )
                }

                "smoked_glass" -> {
                    val alpha = when {
                        useAdaptive -> (adaptiveScrim + 0.14f).coerceIn(0.74f, 0.95f)
                        useLiveBackdropBlur -> 0.93f
                        isControl -> (adaptiveScrim + 0.02f).coerceAtLeast(0.60f)
                        elevated -> (adaptiveScrim + 0.12f).coerceAtLeast(0.74f)
                        else -> (adaptiveScrim + 0.10f).coerceAtLeast(0.72f)
                    }
                    drawRect(Color(0xFF0A0C10).copy(alpha = alpha))
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.07f),
                            0.55f to Color.Transparent,
                            1.0f to accentTint.copy(alpha = 0.14f)
                        )
                    )
                }

                "holo_prism" -> {
                    val alpha = when {
                        useAdaptive -> (adaptiveScrim + 0.02f).coerceIn(0.58f, 0.90f)
                        useLiveBackdropBlur -> 0.88f
                        isControl -> (adaptiveScrim - 0.10f).coerceAtLeast(0.44f)
                        elevated -> (adaptiveScrim - 0.02f).coerceAtLeast(0.52f)
                        else -> (adaptiveScrim - 0.02f).coerceAtLeast(0.52f)
                    }
                    drawRect(baseColor.copy(alpha = alpha))
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF60EFFF).copy(alpha = 0.10f),
                                Color(0xFFB388FF).copy(alpha = 0.09f),
                                Color(0xFFFF7EB6).copy(alpha = 0.08f),
                                Color(0xFFFFD166).copy(alpha = 0.07f)
                            ),
                            start = Offset(w * (-0.1f + px * 0.35f), h * (0.0f + py * 0.25f)),
                            end = Offset(w * (1.1f + px * 0.25f), h * (1.0f - py * 0.25f))
                        )
                    )
                }

                else -> {
                    drawRect(baseColor)
                }
            }
        }
        .drawWithContent {
            drawContent()
            val w = size.width
            val h = size.height
            val px = parallaxState.value.x * pScale
            val py = parallaxState.value.y * pScale
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokePx = when {
                design.tonalContainment && (!isGlassSurface || gLevel == "flat") -> 0f
                material == "normal" -> (1.dp.toPx() * borderMul)
                gLevel == "flat" -> 0f
                material == "glossy_2000s" -> 1.15.dp.toPx()
                material == "liquid_glass" || material == "holo_prism" -> 1.dp.toPx()
                else -> (1.dp.toPx() * borderMul.coerceAtLeast(0.75f))
            }
            if (strokePx <= 0.05f) return@drawWithContent

            // Trazo perimetral oscuro (edgeOutline) en superficies de cristal para preservar la silueta sobre portadas claras
            if (isGlassSurface && gLevel != "flat") {
                drawOutline(
                    outline = outline,
                    color = Color.Black.copy(alpha = 0.38f),
                    style = Stroke(width = strokePx + 1.1.dp.toPx())
                )
            }

            when (material) {
                "liquid_glass" -> {
                    drawOutline(
                        outline = outline,
                        brush = Brush.linearGradient(
                            0.0f to Color.White.copy(alpha = 0.50f),
                            0.45f to Color.White.copy(alpha = 0.12f),
                            1.0f to accentTint.copy(alpha = 0.32f),
                            start = Offset(w * (0.0f + px * 0.25f), h * (0.0f + py * 0.2f)),
                            end = Offset(w * (1.0f - px * 0.25f), h * (1.0f - py * 0.2f))
                        ),
                        style = Stroke(width = strokePx)
                    )
                }

                "glossy_2000s" -> {
                    drawOutline(
                        outline = outline,
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.56f),
                            0.50f to Color.White.copy(alpha = 0.22f),
                            1.0f to accentTint.copy(alpha = 0.38f)
                        ),
                        style = Stroke(width = strokePx)
                    )
                }

                "frosted_acrylic" -> {
                    drawOutline(
                        outline = outline,
                        color = Color.White.copy(alpha = 0.20f),
                        style = Stroke(width = strokePx)
                    )
                }

                "smoked_glass" -> {
                    drawOutline(
                        outline = outline,
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.26f),
                            0.60f to Color.White.copy(alpha = 0.08f),
                            1.0f to accentTint.copy(alpha = 0.18f)
                        ),
                        style = Stroke(width = strokePx)
                    )
                }

                "holo_prism" -> {
                    drawOutline(
                        outline = outline,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF60EFFF).copy(alpha = 0.65f),
                                Color(0xFFB388FF).copy(alpha = 0.55f),
                                Color(0xFFFF7EB6).copy(alpha = 0.55f),
                                Color(0xFFFFD166).copy(alpha = 0.50f),
                                accentTint.copy(alpha = 0.60f)
                            ),
                            start = Offset(w * (0.0f + px * 0.45f), h * (0.0f + py * 0.35f)),
                            end = Offset(w * (1.0f + px * 0.30f), h * (1.0f - py * 0.35f))
                        ),
                        style = Stroke(width = strokePx)
                    )
                }

                else -> {
                    drawOutline(
                        outline = outline,
                        color = borderColor,
                        style = Stroke(width = strokePx)
                    )
                }
            }
        }
}

/**
 * Fondo Tactile Neo-Hardware limpio (compatibilidad con llamadas existentes).
 */
fun Modifier.liquidGlassBackdrop(
    cornerRadius: Dp
): Modifier = composed {
    val hwShape = remember(cornerRadius) { RoundedCornerShape(cornerRadius.coerceAtMost(6.dp)) }
    this.kairoMaterialSurface(shape = hwShape, baseColor = Color(0xFF16181D))
}

/**
 * Desenfoque real en GPU para el encabezado superior flotante en todas las pestañas.
 * En Android 12+ toma el contenido desplazable capturado por [kairoBackdropSource],
 * le aplica [BlurEffect] y lo funde suavemente hacia transparente en la zona inferior
 * (sin corte horizontal brusco) dejando los títulos y controles nítidos por encima.
 * En Android 8–11 aplica un degradado atmosférico esmerilado suave sin corte abrupto.
 */
@Composable
fun Modifier.kairoTopHeaderBlur(
    featherBottomDp: Dp = 14.dp
): Modifier {
    val backdropState = LocalKairoBackdrop.current
    val isGlassActive = KairoDesignStore.config.surfaceMaterial != "normal"
    val canLiveBlur = isGlassActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backdropState != null
    val blurLayer = if (canLiveBlur) rememberGraphicsLayer() else null
    var overlayPos by remember { mutableStateOf(Offset.Zero) }
    val blurCache = remember { intArrayOf(-1, 0, 0, 0, 0) }
    val bgCol = HiFiColors.Background

    val posMod = if (canLiveBlur) {
        this.onGloballyPositioned { coords ->
            overlayPos = coords.positionInWindow()
        }
    } else {
        this
    }

    return posMod.drawBehind {
        val w = size.width
        val h = size.height
        if (w < 2f || h < 2f) return@drawBehind
        val featherPx = featherBottomDp.toPx().coerceAtMost(h * 0.45f)
        val fadeStart = ((h - featherPx) / h).coerceIn(0.45f, 0.88f)
        val fadeMid = ((fadeStart + 1f) * 0.5f).coerceIn(fadeStart, 0.96f)

        val drewLiveBlur = if (
            canLiveBlur &&
            blurLayer != null &&
            backdropState != null &&
            backdropState.hasRecorded
        ) {
            // Downsampling 1/4 sin saveLayer 1:1 en el canvas principal (16× menos tráfico GPU)
            val ds = 0.25f
            val rw = (w * ds).toInt().coerceAtLeast(1)
            val rh = (h * ds).toInt().coerceAtLeast(1)
            val ox = overlayPos.x.toInt()
            val oy = overlayPos.y.toInt()
            val curVer = backdropState.recordVersion
            if (blurCache[0] != curVer || blurCache[1] != ox || blurCache[2] != oy ||
                blurCache[3] != rw || blurCache[4] != rh
            ) {
                val blurPx = (20.dp.toPx() * ds).coerceAtLeast(1f)
                blurLayer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                val dx = backdropState.sourceWindowPos.x - overlayPos.x
                val dy = backdropState.sourceWindowPos.y - overlayPos.y
                blurLayer.record(size = IntSize(rw, rh)) {
                    scale(scaleX = ds, scaleY = ds, pivot = Offset.Zero) {
                        drawRect(bgCol)
                        translate(left = dx, top = dy) {
                            drawLayer(backdropState.sourceLayer)
                        }
                    }
                }
                blurCache[0] = curVer; blurCache[1] = ox; blurCache[2] = oy
                blurCache[3] = rw; blurCache[4] = rh
            }
            scale(scaleX = 1f / ds, scaleY = 1f / ds, pivot = Offset.Zero) {
                drawLayer(blurLayer)
            }
            true
        } else {
            false
        }

        // Degradado suave que funde el borde inferior hacia transparente (sin corte brusco ni saveLayer DstIn)
        drawRect(
            brush = Brush.verticalGradient(
                0.00f to bgCol.copy(alpha = if (drewLiveBlur) 0.56f else 0.96f),
                fadeStart to bgCol.copy(alpha = if (drewLiveBlur) 0.36f else 0.88f),
                fadeMid to bgCol.copy(alpha = if (drewLiveBlur) 0.52f else 0.48f),
                1.00f to if (drewLiveBlur) bgCol.copy(alpha = 0.0f) else Color.Transparent
            )
        )
    }
}

/**
 * Borde mecanizado Tactile Neo-Hardware (compatibilidad con llamadas existentes).
 */
fun Modifier.liquidGlassSpecularRim(
    cornerRadius: Dp
): Modifier = this.drawWithContent {
    drawContent()
    val radiusPx = cornerRadius.coerceAtMost(6.dp).toPx()
    val cr = CornerRadius(radiusPx, radiusPx)

    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.06f),
                Color.Transparent
            ),
            startY = 0f,
            endY = size.height * 0.35f
        ),
        cornerRadius = cr
    )

    drawRoundRect(
        color = Color(0xFF2D313B),
        cornerRadius = cr,
        style = Stroke(width = 1.dp.toPx())
    )
}
