package com.hifi.dacplayer.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Lee la inclinación física del teléfono con un filtro pasa-bajos suave solo cuando
 * [enabled] es true y la Activity está en primer plano (ON_RESUME), evitando drenar
 * batería y CPU cuando se navega la biblioteca o la app está en segundo plano.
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
                    baseX += (gx - baseX) * 0.015f
                    baseY += (gy - baseY) * 0.015f
                }

                val targetX = (-(gx - baseX) / 4.2f).coerceIn(-1f, 1f)
                val targetY = ((gy - baseY) / 4.2f).coerceIn(-1f, 1f)

                smoothX += (targetX - smoothX) * 0.18f
                smoothY += (targetY - smoothY) * 0.18f

                val cur = parallaxState.value
                if (kotlin.math.abs(smoothX - cur.x) > 0.005f ||
                    kotlin.math.abs(smoothY - cur.y) > 0.005f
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
 * Fondo Tactile Neo-Hardware limpio (sin captura offscreen de Haze ni shader AGSL).
 */
fun Modifier.liquidGlassBackdrop(
    cornerRadius: Dp
): Modifier = composed {
    val hwShape = remember(cornerRadius) { RoundedCornerShape(cornerRadius.coerceAtMost(6.dp)) }
    this
        .clip(hwShape)
        .drawWithContent {
            drawRect(Color(0xFF16181D))
            drawContent()
        }
}

/**
 * Borde mecanizado Tactile Neo-Hardware (hairline 1dp + bisel superior sutil).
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
