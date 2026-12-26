package com.hifi.dacplayer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.library.AudioQualityBadge
import com.hifi.dacplayer.library.LibraryTrack
import com.hifi.dacplayer.ui.theme.HiFiColors

/**
 * Muestra la portada real de la pista (embebida o cover.jpg) con carga
 * asíncrona cacheada en LRU y placeholder minimalista OLED.
 */
@Composable
fun TrackArtwork(
    track: LibraryTrack?,
    controller: PlayerController,
    size: Dp,
    modifier: Modifier = Modifier,
    isCircle: Boolean = false,
    cornerRadius: Dp = 3.dp,
    decodePx: Int = 256,
    showObi: Boolean = true,
    onObiClick: (() -> Unit)? = null
) {
    val cachedBmp = remember(track?.id, decodePx) {
        controller.getCachedArtwork(track, decodePx)
    }
    val bitmap by produceState<Bitmap?>(initialValue = cachedBmp, key1 = track?.id, key2 = decodePx) {
        value = cachedBmp
        if (cachedBmp == null && track != null) {
            value = controller.loadArtwork(track, decodePx)
        }
    }

    val effectiveRadius = if (isCircle) cornerRadius else cornerRadius.coerceAtMost(4.dp)
    val shape = remember(isCircle, effectiveRadius) {
        if (isCircle) CircleShape else RoundedCornerShape(effectiveRadius)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(HiFiColors.SurfaceElevated)
            .border(BorderStroke(1.dp, HiFiColors.BorderSubtle), shape),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = track?.album ?: "Album artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        } else {
            Icon(
                imageVector = if (track?.isDsdOrIso == true) Icons.Rounded.Album else Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = if (track?.isDsdOrIso == true) HiFiColors.AccentDsd.copy(alpha = 0.6f) else HiFiColors.TextMuted,
                modifier = Modifier.size(size * 0.45f)
            )
        }

        // Auténtica banda Obi japonesa Showa (1970s) — 3 modos: masters (DSD/HR), all (DSD/HR/SQ), off
        val canShowObi = showObi && !isCircle && size >= 84.dp && track != null && track.badge != AudioQualityBadge.STD
        if (canShowObi) {
            val obiMode by controller.obiMode.collectAsState()
            val showForBadge = when (obiMode) {
                "all" -> true
                "masters" -> track!!.badge == AudioQualityBadge.DSD || track.badge == AudioQualityBadge.HR
                else -> false
            }
            if (showForBadge) {
                val badge = track!!.badge
                val isDsd = badge == AudioQualityBadge.DSD
                val isHr = badge == AudioQualityBadge.HR
                val capLabel = when (badge) {
                    AudioQualityBadge.DSD -> "SACD"
                    AudioQualityBadge.HR  -> "24B"
                    AudioQualityBadge.SQ  -> "PCM"
                    AudioQualityBadge.STD -> ""
                }
                val obiLabel = when (badge) {
                    AudioQualityBadge.DSD -> "DSD"
                    AudioQualityBadge.HR  -> "HR"
                    AudioQualityBadge.SQ  -> "SQ"
                    AudioQualityBadge.STD -> ""
                }
                val jpChars = when (badge) {
                    AudioQualityBadge.DSD -> listOf("超", "高", "音", "質")
                    AudioQualityBadge.HR  -> listOf("高", "音", "質", "録")
                    AudioQualityBadge.SQ  -> listOf("原", "盤", "忠", "実")
                    AudioQualityBadge.STD -> emptyList()
                }
                val paperColors = when {
                    isDsd -> listOf(Color(0xFFDFC78F), Color(0xFFD4B87C), Color(0xFFBC9E60))
                    isHr  -> listOf(Color(0xFFF0E7D4), Color(0xFFE9DFC9), Color(0xFFD2C3A7))
                    else  -> listOf(Color(0xFFE5DEC9), Color(0xFFDDD4C1), Color(0xFFC4B9A3))
                }
                val capBg = when {
                    isDsd -> Color(0xFF1D1711)
                    isHr  -> Color(0xFF94261E)
                    else  -> Color(0xFF1E2F44)
                }
                val capFg = if (isDsd) Color(0xFFE6CB8E) else Color(0xFFF3EAD6)
                val inkColor = if (isHr) Color(0xFF1C232D) else Color(0xFF1D1813)
                val sealColor = if (isHr) Color(0xFF1C2D42) else Color(0xFF9B261D)

                if (obiLabel.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(24.dp)
                            .then(if (onObiClick != null) Modifier.clickable { onObiClick() } else Modifier)
                            .background(Brush.horizontalGradient(paperColors))
                            .drawBehind {
                                // Pliegue de lomo izquierdo + grano de papel washi + sombra proyectada sobre carátula
                                drawLine(Color(0x66FFFAEE), Offset(1f, 0f), Offset(1f, this.size.height), strokeWidth = 2f)
                                drawLine(Color(0x282D2214), Offset(3.5f, 0f), Offset(3.5f, this.size.height), strokeWidth = 1.5f)
                                val grain = Color(0x16261B0E)
                                var y = 3f
                                var idx = 0
                                while (y < this.size.height) {
                                    val x1 = ((idx * 7) % 14).toFloat() + 3f
                                    drawLine(grain, Offset(x1, y), Offset((x1 + 5f).coerceAtMost(this.size.width - 2f), y + 1.5f), strokeWidth = 0.9f)
                                    y += 5.5f
                                    idx++
                                }
                                drawLine(Color(0x8C1E160C), Offset(this.size.width - 0.8f, 0f), Offset(this.size.width - 0.8f, this.size.height), strokeWidth = 1.5f)
                            }
                            .padding(bottom = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(capBg)
                                .padding(vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = capLabel,
                                color = capFg,
                                fontSize = 6.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Serif,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            jpChars.forEach { ch ->
                                Text(
                                    text = ch,
                                    color = inkColor,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Serif,
                                    lineHeight = 9.sp,
                                    maxLines = 1
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .border(1.dp, sealColor, RoundedCornerShape(1.dp))
                                .background(sealColor.copy(alpha = 0.08f))
                                .padding(horizontal = 2.5.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = obiLabel,
                                color = sealColor,
                                fontSize = 6.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Serif,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Badge compacto de calidad audiófila idéntico al estilo HiBy/FiiO Music:
 * [HR] dorado, [SQ] morado, [DSD] ámbar.
 */
@Composable
fun QualityBadge(badge: AudioQualityBadge, modifier: Modifier = Modifier) {
    if (badge == AudioQualityBadge.STD) return

    val (label, color) = when (badge) {
        AudioQualityBadge.DSD -> "DSD" to HiFiColors.AccentDsd
        AudioQualityBadge.HR  -> "HR"  to HiFiColors.BadgeHr
        AudioQualityBadge.SQ  -> "SQ"  to HiFiColors.BadgeSq
        AudioQualityBadge.STD -> return
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .border(1.dp, color, RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp, vertical = 0.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

fun formatDurationSeconds(seconds: Double): String {
    if (seconds <= 0.0 || seconds.isNaN() || seconds.isInfinite()) return "00:00"
    val totalSec = seconds.toLong()
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format("%02d:%02d", mins, secs)
}

/**
 * Extrae dos colores atmosféricos dominantes de la portada del álbum para el
 * fondo degradado inmersivo estilo Apple Music (sin dependencias externas).
 */
fun extractAmbientColors(bitmap: Bitmap?): Pair<Color, Color> {
    if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) {
        return Color(0xFF23192D) to Color(0xFF14111D)
    }

    val stepX = (bitmap.width / 12).coerceAtLeast(1)
    val stepY = (bitmap.height / 12).coerceAtLeast(1)
    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var count = 0L
    var bestSat = -1f
    var accentPixel = 0xFF3A1822.toInt()
    val hsv = FloatArray(3)

    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val px = bitmap.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            if (hsv[2] > 0.14f && hsv[2] < 0.92f) {
                sumR += r; sumG += g; sumB += b; count++
                val score = hsv[1] * 0.7f + hsv[2] * 0.3f
                if (score > bestSat) {
                    bestSat = score
                    accentPixel = px
                }
            }
            x += stepX
        }
        y += stepY
    }

    val topColor = if (bestSat > 0.25f) {
        val r = (((accentPixel shr 16) and 0xFF) * 0.55f).toInt().coerceIn(22, 145)
        val g = (((accentPixel shr 8) and 0xFF) * 0.55f).toInt().coerceIn(18, 130)
        val b = ((accentPixel and 0xFF) * 0.55f).toInt().coerceIn(24, 145)
        Color(r, g, b)
    } else if (count > 0) {
        Color(
            ((sumR / count) * 0.45f).toInt().coerceIn(24, 110),
            ((sumG / count) * 0.45f).toInt().coerceIn(22, 110),
            ((sumB / count) * 0.45f).toInt().coerceIn(28, 120)
        )
    } else {
        Color(0xFF281118)
    }

    val midColor = Color(
        (topColor.red * 0.42f).coerceIn(0.04f, 0.25f),
        (topColor.green * 0.42f).coerceIn(0.04f, 0.25f),
        (topColor.blue * 0.42f).coerceIn(0.05f, 0.28f)
    )
    return topColor to midColor
}
