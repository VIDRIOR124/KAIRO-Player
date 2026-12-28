package com.hifi.dacplayer.ui.theme

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Fuente única de verdad para física de movimiento en KAIRO Android.
 * Ninguna transición física debe usar duraciones fijas en ms fuera de este objeto.
 */
object KairoMotionTokens {
    const val LongPressTriggerMs: Long = 380L
    const val LongPressScale: Float = 0.96f
    const val FadeInMs: Int = 180
    const val FadeOutMs: Int = 150

    val Snappy: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    val Expressive: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessMediumLow
    )

    val FadeIn: TweenSpec<Float> = tween(durationMillis = FadeInMs, easing = FastOutSlowInEasing)
    val FadeOut: TweenSpec<Float> = tween(durationMillis = FadeOutMs, easing = FastOutSlowInEasing)

    fun isReduced(): Boolean = KairoDesignStore.config.animationsMode == "reduced"

    fun <T> snappySpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> =
        if (isReduced()) tween(durationMillis = 0)
        else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

    fun <T> expressiveSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> =
        if (isReduced()) tween(durationMillis = 0)
        else spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow)

    fun snappyFloat(): androidx.compose.animation.core.FiniteAnimationSpec<Float> = snappySpec()
    fun snappyDp(): androidx.compose.animation.core.FiniteAnimationSpec<Dp> = snappySpec()
    fun snappyIntOffset(): androidx.compose.animation.core.FiniteAnimationSpec<IntOffset> = snappySpec()
    fun expressiveFloat(): androidx.compose.animation.core.FiniteAnimationSpec<Float> = expressiveSpec()
    fun expressiveDp(): androidx.compose.animation.core.FiniteAnimationSpec<Dp> = expressiveSpec()

    fun fadeEasing(): Easing = FastOutSlowInEasing
}

/**
 * Niveles cerrados de material de cristal con degradación automática por
 * hardware (Android < 12) y ahorro de batería (PowerSaveMode).
 */
enum class KairoGlassLevel {
    Flat,
    Frosted,
    Liquid
}

@Immutable
data class KairoGlassSpec(
    val blurDp: Dp,
    val borderWidthDp: Dp,
    val specularAlpha: Float,
    val tintAlpha: Float
)

object KairoGlassTokens {
    fun fromConfigKey(key: String): KairoGlassLevel = when (key) {
        "liquid" -> KairoGlassLevel.Liquid
        "frosted" -> KairoGlassLevel.Frosted
        else -> KairoGlassLevel.Flat
    }

    fun specFor(level: KairoGlassLevel): KairoGlassSpec = when (level) {
        KairoGlassLevel.Flat -> KairoGlassSpec(
            blurDp = 0.dp,
            borderWidthDp = 0.5.dp,
            specularAlpha = 0.08f,
            tintAlpha = 0.96f
        )
        KairoGlassLevel.Frosted -> KairoGlassSpec(
            blurDp = 18.dp,
            borderWidthDp = 0.75.dp,
            specularAlpha = 0.22f,
            tintAlpha = 0.72f
        )
        KairoGlassLevel.Liquid -> KairoGlassSpec(
            blurDp = 24.dp,
            borderWidthDp = 1.dp,
            specularAlpha = 0.34f,
            tintAlpha = 0.62f
        )
    }

    fun isPowerSaveActive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isPowerSaveMode
    }

    @Composable
    fun rememberEffectiveGlassLevel(): KairoGlassLevel {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val design = KairoDesignStore.config
        var powerSave by remember { mutableStateOf(isPowerSaveActive(context)) }

        DisposableEffect(context, lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    powerSave = isPowerSaveActive(context)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val wantsGlass = design.isGlass || design.surfaceMaterial != "normal"
        if (!wantsGlass || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || powerSave) {
            return KairoGlassLevel.Flat
        }
        return fromConfigKey(design.glassLevel)
    }
}

/**
 * Helpers centralizados de respuesta háptica diferenciada.
 */
object KairoHapticTokens {
    fun tick(view: View) {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CLOCK_TICK
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(flag)
    }

    fun longPress(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun confirm(view: View) {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(flag)
    }
}

/**
 * Catálogo semántico único (familia Icons.Rounded.* + AutoMirrored.Rounded.*).
 * Todo ícono declara descripción accesible obligatoria.
 */
@Immutable
data class KairoSemanticIcon(
    val vector: ImageVector,
    val defaultDescription: String
)

object KairoIcons {
    val Play = KairoSemanticIcon(Icons.Rounded.PlayArrow, "Reproducir")
    val Pause = KairoSemanticIcon(Icons.Rounded.Pause, "Pausar")
    val SkipPrevious = KairoSemanticIcon(Icons.Rounded.SkipPrevious, "Anterior")
    val SkipNext = KairoSemanticIcon(Icons.Rounded.SkipNext, "Siguiente")
    val Queue = KairoSemanticIcon(Icons.AutoMirrored.Rounded.QueueMusic, "Cola de reproducción")
    val Radio = KairoSemanticIcon(Icons.Rounded.Radio, "Radio en vivo")
    val Close = KairoSemanticIcon(Icons.Rounded.Close, "Cerrar")
    val Reset = KairoSemanticIcon(Icons.Rounded.RestartAlt, "Restablecer sección")
    val Customize = KairoSemanticIcon(Icons.Rounded.Tune, "Personalizar sección")
    val Check = KairoSemanticIcon(Icons.Rounded.Check, "Seleccionado")
    val Codec = KairoSemanticIcon(Icons.Rounded.GraphicEq, "Formato de audio")
    val BitDepth = KairoSemanticIcon(Icons.Rounded.HighQuality, "Profundidad de bits")
    val SampleRate = KairoSemanticIcon(Icons.Rounded.Speed, "Frecuencia de muestreo")
    val Dac = KairoSemanticIcon(Icons.Rounded.Headphones, "Salida DAC")
    val Seekbar = KairoSemanticIcon(Icons.Rounded.LinearScale, "Barra de progreso")
    val Engine = KairoSemanticIcon(Icons.Rounded.Memory, "Motor de audio")
}

@Composable
fun KairoIconView(
    icon: KairoSemanticIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescriptionOverride: String? = null
) {
    Icon(
        imageVector = icon.vector,
        contentDescription = contentDescriptionOverride ?: icon.defaultDescription,
        tint = tint,
        modifier = modifier
    )
}
