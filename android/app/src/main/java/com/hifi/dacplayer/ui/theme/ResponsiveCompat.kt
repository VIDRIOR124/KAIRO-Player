package com.hifi.dacplayer.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Métricas de ventana adaptativas para teléfonos compactos, foldables,
 * orientación horizontal y tabletas de distintos tamaños.
 */
@Immutable
data class KairoWindowMetrics(
    val widthDp: Int,
    val heightDp: Int
) {
    val isSmallPhone: Boolean get() = widthDp < 360 || heightDp < 640
    val isNarrowPhone: Boolean get() = widthDp < 360
    val isCompactHeight: Boolean get() = heightDp < 500
    val isLandscape: Boolean get() = widthDp > heightDp
    val isTablet: Boolean get() = widthDp >= 600
    val isExpandedTablet: Boolean get() = widthDp >= 840
    val useTwoColumnNowPlaying: Boolean
        get() = (widthDp >= 720 && widthDp > heightDp * 0.9f) ||
            (widthDp >= 560 && widthDp > heightDp * 1.15f)
    val contentMaxWidth: Dp
        get() = if (widthDp >= 840) 900.dp else 760.dp
}

@Composable
fun rememberKairoWindowMetrics(): KairoWindowMetrics {
    val config = LocalConfiguration.current
    val w = config.screenWidthDp
    val h = config.screenHeightDp
    return remember(w, h) { KairoWindowMetrics(widthDp = w, heightDp = h) }
}

/**
 * Detecta dispositivos Android 8–9 o con poca RAM para ajustar el tamaño de
 * decodificación de portadas sin sacrificar nitidez en equipos modernos.
 */
fun isOlderOrLowRamDevice(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    return am?.isLowRamDevice == true
}

fun optimalArtworkDecodePx(context: Context, highRes: Boolean): Int {
    val constrained = isOlderOrLowRamDevice(context)
    return if (constrained) {
        if (highRes) 768 else 360
    } else {
        if (highRes) 1440 else 720
    }
}

/**
 * Desenfoque rápido por CPU (3 pasadas de box blur separable) para Android 8–11
 * (API < 31), donde Modifier.blur() no tiene efecto.
 */
fun blurBitmapCompat(src: Bitmap, radius: Int): Bitmap {
    val safeRadius = radius.coerceIn(2, 14)
    val maxDim = 72
    val srcW = src.width.coerceAtLeast(1)
    val srcH = src.height.coerceAtLeast(1)
    val scale = if (maxOf(srcW, srcH) > maxDim) {
        maxDim.toFloat() / maxOf(srcW, srcH).toFloat()
    } else 1f
    val dstW = (srcW * scale).toInt().coerceAtLeast(1)
    val dstH = (srcH * scale).toInt().coerceAtLeast(1)

    val softSrc = if (src.config == Bitmap.Config.HARDWARE) {
        src.copy(Bitmap.Config.ARGB_8888, false) ?: return src
    } else {
        src
    }
    val working = if (dstW != softSrc.width || dstH != softSrc.height) {
        Bitmap.createScaledBitmap(softSrc, dstW, dstH, true)
    } else {
        softSrc.copy(Bitmap.Config.ARGB_8888, true) ?: return src
    }
    if (softSrc !== src && softSrc !== working) {
        softSrc.recycle()
    }

    val w = working.width
    val h = working.height
    val pixels = IntArray(w * h)
    val tmp = IntArray(w * h)
    working.getPixels(pixels, 0, w, 0, 0, w, h)

    val r = safeRadius.coerceAtMost((minOf(w, h) - 1).coerceAtLeast(1))
    val div = 2 * r + 1

    repeat(3) {
        // Pasada horizontal
        for (y in 0 until h) {
            val rowOff = y * w
            var aSum = 0
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val cx = i.coerceIn(0, w - 1)
                val p = pixels[rowOff + cx]
                aSum += (p ushr 24) and 0xFF
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[rowOff + x] =
                    ((aSum / div) shl 24) or
                    ((rSum / div) shl 16) or
                    ((gSum / div) shl 8) or
                    (bSum / div)

                val removeX = (x - r).coerceIn(0, w - 1)
                val addX = (x + r + 1).coerceIn(0, w - 1)
                val pRem = pixels[rowOff + removeX]
                val pAdd = pixels[rowOff + addX]
                aSum += ((pAdd ushr 24) and 0xFF) - ((pRem ushr 24) and 0xFF)
                rSum += ((pAdd ushr 16) and 0xFF) - ((pRem ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRem ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRem and 0xFF)
            }
        }
        // Pasada vertical
        for (x in 0 until w) {
            var aSum = 0
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val cy = i.coerceIn(0, h - 1)
                val p = tmp[cy * w + x]
                aSum += (p ushr 24) and 0xFF
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                pixels[y * w + x] =
                    ((aSum / div) shl 24) or
                    ((rSum / div) shl 16) or
                    ((gSum / div) shl 8) or
                    (bSum / div)

                val removeY = (y - r).coerceIn(0, h - 1)
                val addY = (y + r + 1).coerceIn(0, h - 1)
                val pRem = tmp[removeY * w + x]
                val pAdd = tmp[addY * w + x]
                aSum += ((pAdd ushr 24) and 0xFF) - ((pRem ushr 24) and 0xFF)
                rSum += ((pAdd ushr 16) and 0xFF) - ((pRem ushr 16) and 0xFF)
                gSum += ((pAdd ushr 8) and 0xFF) - ((pRem ushr 8) and 0xFF)
                bSum += (pAdd and 0xFF) - (pRem and 0xFF)
            }
        }
    }

    working.setPixels(pixels, 0, w, 0, 0, w, h)
    return working
}
