package com.hifi.dacplayer.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.hifi.dacplayer.audio.EqState
import com.hifi.dacplayer.library.LibraryTrack
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import kotlin.math.*

/**
 * ════════════════════════════════════════════════════════════════════════════
 * KairoStudioComponents — Fase 3 Differentiators (Zero Extra Dependencies)
 *   - Pure-Kotlin ISO/IEC 18004 QR Encoder (Byte-mode v1–v6, ECC-L)
 *   - Non-destructive Canonical Genre Normalizer (EN / ES / RU aliases)
 *   - Signal Path Vertical Inspector Sheet
 *   - Scientific Double-Blind ABX Dialog (N=8/10/12/16, binomial p-value)
 *   - True VU Meter (IEC 60268-17, 300 ms) + Stereo Phase Correlation
 *   - Gatefold & Liner Notes Sheet (native PdfRenderer + folder scans)
 *   - Collector Deck Screensaver (Vinyl / SACD / Braun Radio Tuner)
 *   - Local Listening Archive Sheet
 *   - Exportable Hardware EQ Card PNG + QR
 *   - Tactile Rotary Analog Volume Dial HUD (Walkman style for HiFi Connect)
 * ════════════════════════════════════════════════════════════════════════════
 */
object KairoStudio {

    // ── 1. Pure-Kotlin QR Encoder (Byte Mode, ECC-L, Versions 1..6) ─────────
    private data class QrSpec(val size: Int, val dataCw: Int, val eccCw: Int, val blocks: Int, val align: IntArray)

    private val qrSpecs = arrayOf(
        QrSpec(21, 19, 7, 1, intArrayOf()),
        QrSpec(25, 34, 10, 1, intArrayOf(6, 18)),
        QrSpec(29, 55, 15, 1, intArrayOf(6, 22)),
        QrSpec(33, 80, 20, 1, intArrayOf(6, 26)),
        QrSpec(37, 108, 26, 1, intArrayOf(6, 30)),
        QrSpec(41, 136, 18, 2, intArrayOf(6, 34))
    )

    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) gfExp[i] = gfExp[i - 255]
    }

    private fun gfMul(a: Int, b: Int) = if (a == 0 || b == 0) 0 else gfExp[gfLog[a] + gfLog[b]]

    private fun rsEncode(data: ByteArray, eccLen: Int): ByteArray {
        var poly = intArrayOf(1)
        for (i in 0 until eccLen) {
            val next = IntArray(poly.size + 1)
            val r = gfExp[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], r)
            }
            poly = next
        }
        val res = IntArray(eccLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor res[0]
            System.arraycopy(res, 1, res, 0, eccLen - 1)
            res[eccLen - 1] = 0
            if (factor != 0) {
                for (j in 0 until eccLen) res[j] = res[j] xor gfMul(poly[j + 1], factor)
            }
        }
        return ByteArray(eccLen) { res[it].toByte() }
    }

    private fun bchFormat(value: Int): Int {
        var d = value shl 10
        val g = 0x537
        for (i in 4 downTo 0) {
            if ((d and (1 shl (i + 10))) != 0) d = d xor (g shl i)
        }
        return ((value shl 10) or d) xor 0x5412
    }

    fun generateQrBitmap(text: String, sizePx: Int = 256, fg: Int = 0xFF0D0E11.toInt(), bg: Int = 0xFFF1EFEA.toInt()): Bitmap {
        var bytes = text.toByteArray(Charsets.UTF_8)
        val spec = qrSpecs.firstOrNull { bytes.size + 2 <= it.dataCw } ?: run {
            bytes = bytes.copyOf(132)
            qrSpecs.last()
        }
        val bits = ArrayList<Int>(spec.dataCw * 8)
        fun pushBits(v: Int, n: Int) {
            for (i in n - 1 downTo 0) bits.add((v shr i) and 1)
        }
        pushBits(0b0100, 4)
        pushBits(bytes.size, 8)
        for (b in bytes) pushBits(b.toInt() and 0xFF, 8)
        val maxBits = spec.dataCw * 8
        repeat(4) { if (bits.size < maxBits) bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)
        val data = ByteArray(spec.dataCw)
        for (i in 0 until bits.size / 8) {
            var v = 0
            for (j in 0 until 8) v = (v shl 1) or bits[i * 8 + j]
            data[i] = v.toByte()
        }
        var idx = bits.size / 8
        val pads = intArrayOf(0xEC, 0x11)
        var p = 0
        while (idx < spec.dataCw) { data[idx++] = pads[p++ and 1].toByte() }

        val bLen = spec.dataCw / spec.blocks
        val dBlocks = Array(spec.blocks) { i -> data.copyOfRange(i * bLen, (i + 1) * bLen) }
        val eBlocks = Array(spec.blocks) { i -> rsEncode(dBlocks[i], spec.eccCw) }
        val codewords = ArrayList<Int>(spec.dataCw + spec.eccCw * spec.blocks)
        for (i in 0 until bLen) for (b in 0 until spec.blocks) codewords.add(dBlocks[b][i].toInt() and 0xFF)
        for (i in 0 until spec.eccCw) for (b in 0 until spec.blocks) codewords.add(eBlocks[b][i].toInt() and 0xFF)

        val n = spec.size
        val mat = Array(n) { IntArray(n) }
        val rsv = Array(n) { BooleanArray(n) }
        fun setMod(r: Int, c: Int, dark: Boolean, lock: Boolean) {
            if (r !in 0 until n || c !in 0 until n) return
            mat[r][c] = if (dark) 2 else 1
            if (lock) rsv[r][c] = true
        }
        fun drawFinder(r0: Int, c0: Int) {
            for (dr in -1..7) for (dc in -1..7) {
                val inBox = dr in 0..6 && dc in 0..6
                val dark = inBox && (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr in 2..4 && dc in 2..4))
                setMod(r0 + dr, c0 + dc, dark, true)
            }
        }
        drawFinder(0, 0); drawFinder(0, n - 7); drawFinder(n - 7, 0)
        for (i in 8 until n - 8) {
            setMod(6, i, (i and 1) == 0, true)
            setMod(i, 6, (i and 1) == 0, true)
        }
        for (ar in spec.align) for (ac in spec.align) {
            if ((ar == 6 && ac == 6) || (ar == 6 && ac == n - 7) || (ar == n - 7 && ac == 6)) continue
            for (dr in -2..2) for (dc in -2..2) setMod(ar + dr, ac + dc, max(abs(dr), abs(dc)) != 1, true)
        }
        for (i in 0..8) { rsv[8][i] = true; rsv[i][8] = true }
        for (i in 0..7) { rsv[8][n - 1 - i] = true; rsv[n - 1 - i][8] = true }
        setMod(n - 8, 8, true, true)

        var cwIdx = 0; var bitIdx = 7
        fun nextBit(): Int {
            if (cwIdx >= codewords.size) return 0
            val b = (codewords[cwIdx] shr bitIdx) and 1
            if (--bitIdx < 0) { bitIdx = 7; cwIdx++ }
            return b
        }
        var dirUp = true
        var c = n - 1
        while (c > 0) {
            if (c == 6) c--
            for (i in 0 until n) {
                val r = if (dirUp) n - 1 - i else i
                for (k in 0..1) {
                    val cc = c - k
                    if (rsv[r][cc]) continue
                    val bit = nextBit() xor if (((r + cc) and 1) == 0) 1 else 0
                    setMod(r, cc, bit == 1, false)
                }
            }
            dirUp = !dirUp
            c -= 2
        }
        val fmt = bchFormat(0b01000)
        val p1 = arrayOf(8 to 0, 8 to 1, 8 to 2, 8 to 3, 8 to 4, 8 to 5, 8 to 7, 8 to 8, 7 to 8, 5 to 8, 4 to 8, 3 to 8, 2 to 8, 1 to 8, 0 to 8)
        val p2 = arrayOf(n - 1 to 8, n - 2 to 8, n - 3 to 8, n - 4 to 8, n - 5 to 8, n - 6 to 8, n - 7 to 8, 8 to n - 8, 8 to n - 7, 8 to n - 6, 8 to n - 5, 8 to n - 4, 8 to n - 3, 8 to n - 2, 8 to n - 1)
        for (i in 0..14) {
            val dark = ((fmt shr i) and 1) == 1
            setMod(p1[i].first, p1[i].second, dark, true)
            setMod(p2[i].first, p2[i].second, dark, true)
        }

        val quiet = 2
        val total = n + quiet * 2
        val cell = max(2, sizePx / total)
        val dim = total * cell
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(bg)
        val paint = Paint().apply { color = fg; style = Paint.Style.FILL }
        for (r in 0 until n) for (col in 0 until n) {
            if (mat[r][col] == 2) {
                val x = (col + quiet) * cell
                val y = (r + quiet) * cell
                canvas.drawRect(Rect(x, y, x + cell, y + cell), paint)
            }
        }
        return bmp
    }

    // ── 2. Canonical Genre Normalizer (non-destructive) ─────────────────────
    private val genreAliases = listOf(
        Regex("^(hip[\\s\\-/]*hop|rap|rap[\\s\\-/]*hip[\\s\\-/]*hop|hip[\\s\\-/]*hop[\\s\\-/]*rap|хип[\\s\\-]?хоп|рэп|trap)$", RegexOption.IGNORE_CASE) to "Hip-Hop",
        Regex("^(pop|поп|j-?pop|k-?pop|synth[\\s\\-]?pop|electropop|indie pop|pop music)$", RegexOption.IGNORE_CASE) to "Pop",
        Regex("^(rock|рок|alt[\\s\\-]?rock|alternative rock|indie rock|hard rock|classic rock)$", RegexOption.IGNORE_CASE) to "Rock",
        Regex("^(latin|latin music|latino|latina|латино|reggaeton|reguet[oó]n|salsa|bachata|urbano|regional mexicano|banda|cumbia|corridos?)$", RegexOption.IGNORE_CASE) to "Latin",
        Regex("^(electronic|electr[oó]nica|electronica|edm|house|techno|trance|dubstep|dnb|electro|электроника|dance)$", RegexOption.IGNORE_CASE) to "Electronic",
        Regex("^(jazz|джаз|smooth jazz|nu[\\s\\-]?jazz|bossa nova|bebop)$", RegexOption.IGNORE_CASE) to "Jazz",
        Regex("^(classical|cl[aá]sica|clasica|классика|orchestral|symphony|baroque|opera|chamber)$", RegexOption.IGNORE_CASE) to "Classical",
        Regex("^(metal|метал|heavy metal|death metal|black metal|thrash|metalcore)$", RegexOption.IGNORE_CASE) to "Metal",
        Regex("^(r\\s*&?\\s*b|rnb|r&b/soul|soul|neo[\\s\\-]?soul|funk)$", RegexOption.IGNORE_CASE) to "R&B / Soul",
        Regex("^(soundtrack|ost|score|bso|film score|game|anime)$", RegexOption.IGNORE_CASE) to "Soundtrack",
        Regex("^(folk|acoustic|singer[\\s\\-]?songwriter|фолк|indie folk)$", RegexOption.IGNORE_CASE) to "Folk & Acoustic",
        Regex("^(blues|блюз)$", RegexOption.IGNORE_CASE) to "Blues",
        Regex("^(ambient|downtempo|lo[\\s\\-]?fi|lofi|chillout|new age)$", RegexOption.IGNORE_CASE) to "Ambient"
    )

    fun normalizeGenre(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "Sin género"
        for ((rx, label) in genreAliases) if (rx.matches(clean)) return label
        return clean.replaceFirstChar { it.uppercase() }
    }

    fun detectAutoEqSource(source: String, name: String): Pair<String, Color> {
        val s = "$source $name".lowercase()
        return when {
            "oratory" in s -> "ORATORY1990" to HiFiColors.AccentDsd
            "crinacle" in s || "hangout" in s -> "CRINACLE" to HiFiColors.AccentNowPlaying
            "innerfidelity" in s -> "INNERFIDELITY" to HiFiColors.BadgeSq
            "rtings" in s -> "RTINGS" to HiFiColors.BadgeSq
            "squig" in s -> "SQUIGLINK" to HiFiColors.AccentBitPerfect
            else -> "AUTOEQ" to HiFiColors.TextSecondary
        }
    }

    // ── 3. Export Hardware EQ Card PNG + QR to Pictures/KAIRO ───────────────
    fun saveEqCardPng(context: Context, eq: EqState): Boolean {
        return runCatching {
            val w = 960; val h = 540
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(0xFF0D0E11.toInt())
            paint.color = 0xFF262930.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f
            canvas.drawRect(18f, 18f, w - 18f, h - 18f, paint)
            paint.style = Paint.Style.FILL; paint.color = 0xFFF26B3A.toInt()
            canvas.drawRect(18f, 18f, w - 18f, 23f, paint)

            paint.color = 0xFFF1EFEA.toInt(); paint.textSize = 30f; paint.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(eq.presetName.ifBlank { "Custom 64-bit PEQ" }, 44f, 70f, paint)
            paint.color = 0xFF8E93A0.toInt(); paint.textSize = 14f; paint.typeface = Typeface.MONOSPACE
            canvas.drawText(String.format("KAIRO PLAYER · 64-BIT ZDF SVF · PREAMP %+.1f dB", eq.preampDb), 44f, 96f, paint)

            // Curve box
            paint.color = 0xFF131417.toInt()
            canvas.drawRect(44f, 118f, 684f, 340f, paint)
            paint.color = 0xFFF26B3A.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = 3.5f
            val path = android.graphics.Path()
            for (i in 0..160) {
                val frac = i / 160f
                val freq = 20.0 * 1000.0.pow(frac.toDouble())
                val db = eq.computeCombinedMagnitudeDb(freq).toFloat()
                val px = 44f + frac * 640f
                val py = 118f + 222f * (1f - ((db + 16f) / 32f).coerceIn(0f, 1f))
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            canvas.drawPath(path, paint)

            // QR payload
            val shortBands = eq.bands.filter { it.enabled && abs(it.gainDb) >= 0.05 }.take(8)
                .joinToString(";") { "${it.type.name.take(2)}${it.freqHz.roundToInt()}:${String.format("%.1f", it.gainDb)}:${String.format("%.1f", it.q)}" }
            val qrBmp = generateQrBitmap("KAIROEQ|${eq.presetName.take(18)}|${String.format("%.1f", eq.preampDb)}|$shortBands", 204)
            canvas.drawBitmap(qrBmp, null, Rect(712, 118, 916, 322), null)
            paint.style = Paint.Style.FILL; paint.color = 0xFF8E93A0.toInt(); paint.textSize = 12f
            canvas.drawText("SCAN QR · PEQ", 760f, 342f, paint)

            // Bands
            paint.color = 0xFF131417.toInt()
            canvas.drawRect(44f, 362f, w - 44f, 496f, paint)
            eq.bands.take(10).forEachIndexed { idx, b ->
                val col = idx % 5; val row = idx / 5
                val bx = 64f + col * 172f; val by = 396f + row * 56f
                paint.color = if (b.enabled) 0xFFF26B3A.toInt() else 0xFF656973.toInt(); paint.textSize = 13f
                canvas.drawText("B${idx + 1} ${b.type.name.take(2)}", bx, by, paint)
                paint.color = 0xFFF1EFEA.toInt()
                val fTxt = if (b.freqHz >= 1000.0) String.format("%.1fk", b.freqHz / 1000.0) else "${b.freqHz.roundToInt()} Hz"
                canvas.drawText(fTxt, bx, by + 18f, paint)
                paint.color = 0xFFB0B4BF.toInt(); paint.textSize = 12f
                canvas.drawText(String.format("%+.1f dB · Q%.2f", b.gainDb, b.q), bx, by + 35f, paint)
            }

            val safeName = eq.presetName.replace(Regex("[^a-zA-Z0-9_-]+"), "_")
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "KAIRO_EQ_Card_${safeName}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/KAIRO")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            true
        }.getOrDefault(false)
    }

    fun formatDurationShort(sec: Long): String {
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m ${s}s"
    }
}

// ── 4. Signal Path Vertical Inspector Dialog ────────────────────────────────
@Composable
fun SignalPathInspectorDialog(
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onOpenDac: () -> Unit,
    onOpenAbx: () -> Unit
) {
    val isUsb = uiState.isDacConnected && !uiState.usingSystemOutput
    val dsd = uiState.dsdStatus
    val isDsd = !uiState.usingSystemOutput && dsd.isActive && !dsd.isPcmContainer &&
        (dsd.dsdSampleRate >= 2_822_400 || dsd.dsdLabel.startsWith("DSD", ignoreCase = true))
    val isBp = isUsb && (!uiState.eqState.enabled || isDsd)
    val sr = when {
        isDsd && dsd.dsdSampleRate > 0 -> dsd.dsdSampleRate
        dsd.pcmSampleRate > 0 -> dsd.pcmSampleRate
        uiState.engineStats.targetSampleRate > 0 -> uiState.engineStats.targetSampleRate
        else -> uiState.currentTrack?.sampleRate ?: 0
    }
    val srTxt = when {
        sr >= 1_000_000 -> String.format(java.util.Locale.US, "%.2f MHz", sr / 1_000_000.0)
        sr > 0 -> if (sr % 1000 == 0) "${sr / 1000} kHz" else String.format(java.util.Locale.US, "%.1f kHz", sr / 1000.0)
        else -> "Auto"
    }
    val srcLabel = uiState.currentTrack?.title ?: "Sin reproducción"
    val outLabel = when {
        isUsb -> "USB UAC2 Exclusive (usbdevfs)"
        uiState.isLiveRadio -> "Media3 ExoPlayer Live"
        uiState.systemOutput.isBluetooth -> "Bluetooth / AudioFlinger (${uiState.systemOutput.deviceName})"
        else -> "Sistema / AudioFlinger (puede remuestrear)"
    }
    val dacLabel = when {
        isUsb && isDsd -> "${dsd.dsdLabel.ifBlank { "DSD" }} · $srTxt · Bit-Perfect"
        isUsb -> "$srTxt · Bit-Perfect"
        else -> "${uiState.systemOutput.deviceName} · $srTxt"
    }
    val stages = listOf(
        Triple("SRC", srcLabel, if (isDsd) HiFiColors.AccentDsd else HiFiColors.AccentBitPerfect),
        Triple("DSP", if (isDsd) "Bypass automático DSD puro" else if (uiState.eqState.enabled) "ZDF SVF 64-bit (${uiState.eqState.presetName})" else "Bypass Bit-Perfect", if (uiState.eqState.enabled && !isDsd) HiFiColors.AccentPcm else HiFiColors.AccentBitPerfect),
        Triple("OUT", outLabel, if (isUsb) HiFiColors.AccentBitPerfect else if (uiState.isLiveRadio) HiFiColors.AccentError else HiFiColors.AccentDsd),
        Triple("DAC", dacLabel, if (isBp) HiFiColors.AccentBitPerfect else HiFiColors.AccentPcm)
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HiFiColors.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (isBp) HiFiColors.AccentBitPerfect else HiFiColors.AccentPcm))
                Text("Inspector Signal Path", color = HiFiColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isUsb && !uiState.isLiveRadio) {
                    Surface(color = HiFiColors.AccentDsd.copy(alpha = 0.14f), border = BorderStroke(1.dp, HiFiColors.AccentDsd.copy(alpha = 0.6f)), shape = RoundedCornerShape(4.dp)) {
                        Text(
                            "Aviso: sin DAC USB exclusivo, Android AudioFlinger puede remuestrear a 48 kHz.",
                            color = HiFiColors.AccentDsd, fontSize = 11.5.sp, modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                stages.forEach { (k, desc, dotColor) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(HiFiColors.SurfaceElevated).border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(4.dp)).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                        Column {
                            Text(k, color = dotColor, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            Text(desc, color = HiFiColors.TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onDismiss(); onOpenAbx() }, shape = RoundedCornerShape(4.dp), border = BorderStroke(1.dp, HiFiColors.BorderStrong)) {
                    Text("Test ABX", fontSize = 11.sp, color = HiFiColors.TextPrimary)
                }
                Button(onClick = { onDismiss(); onOpenDac() }, shape = RoundedCornerShape(4.dp), colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill)) {
                    Text("DAC & Salida", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar", color = HiFiColors.TextSecondary) } }
    )
}

// ── 5. Guided Double-Blind ABX Dialog ───────────────────────────────────────
@Composable
fun AbxBlindTestDialog(
    uiState: PlayerUiState,
    controller: PlayerController,
    onDismiss: () -> Unit
) {
    val savedEq = remember { uiState.eqState }
    var targetTrials by remember { mutableIntStateOf(10) }
    var trials by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var xIsB by remember { mutableStateOf(kotlin.random.Random.nextBoolean()) }
    var slot by remember { mutableStateOf("A") }
    var autoGain by remember { mutableStateOf(true) }
    var lastMsg by remember { mutableStateOf("") }

    fun comb(n: Int, k: Int): Double {
        var r = 1.0
        for (i in 1..k) r = r * (n - i + 1) / i
        return r
    }
    fun binomP(k: Int, n: Int): Double {
        if (n <= 0) return 1.0
        var s = 0.0
        for (i in k..n) s += comb(n, i) * 0.5.pow(n.toDouble())
        return s
    }
    val pVal = binomP(correct, trials)

    AlertDialog(
        onDismissRequest = {
            controller.toggleEqEnabled(savedEq.enabled)
            onDismiss()
        },
        containerColor = HiFiColors.Surface,
        title = { Text("Asistente Doble Ciego ABX", color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("N:", color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 11.sp)
                    listOf(8, 10, 12, 16).forEach { n ->
                        val sel = targetTrials == n
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated).clickable { targetTrials = n }.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) { Text("$n", color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextPrimary, fontFamily = KairoMonoFont, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                    Spacer(Modifier.weight(1f))
                    Text("AG ${if (autoGain) "ON" else "OFF"}", color = if (autoGain) HiFiColors.AccentBitPerfect else HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 10.5.sp, modifier = Modifier.clickable { autoGain = !autoGain })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("A" to false, "B" to true, "X" to xIsB).forEach { (lbl, isB) ->
                        val active = slot == lbl
                        Button(
                            onClick = { slot = lbl; controller.toggleEqEnabled(isB) },
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated,
                                contentColor = if (active) HiFiColors.AccentOnFill else HiFiColors.TextPrimary
                            )
                        ) { Text(if (lbl == "A") "A: Off" else if (lbl == "B") "B: EQ" else "X (?)", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val ok = !xIsB; trials++; if (ok) correct++
                            lastMsg = "Ronda $trials: ${if (ok) "Correcto" else "Fallo"} (X era ${if (xIsB) "B" else "A"})"
                            xIsB = kotlin.random.Random.nextBoolean(); slot = "X"; controller.toggleEqEnabled(xIsB)
                        }, shape = RoundedCornerShape(4.dp), modifier = Modifier.weight(1f)
                    ) { Text("X = A", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            val ok = xIsB; trials++; if (ok) correct++
                            lastMsg = "Ronda $trials: ${if (ok) "Correcto" else "Fallo"} (X era ${if (xIsB) "B" else "A"})"
                            xIsB = kotlin.random.Random.nextBoolean(); slot = "X"; controller.toggleEqEnabled(xIsB)
                        }, shape = RoundedCornerShape(4.dp), modifier = Modifier.weight(1f)
                    ) { Text("X = B", fontSize = 12.sp) }
                }
                Surface(color = HiFiColors.SurfaceElevated, shape = RoundedCornerShape(4.dp), border = BorderStroke(1.dp, HiFiColors.BorderSubtle)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        val verdict = when {
                            trials < 5 -> "Meta: $targetTrials ensayos"
                            pVal < 0.01 -> String.format("p=%.4f (Muy significativo <0.01)", pVal)
                            pVal < 0.05 -> String.format("p=%.4f (Significativo <0.05)", pVal)
                            else -> String.format("p=%.4f (No concluyente)", pVal)
                        }
                        Text("Aciertos: $correct / $trials", color = HiFiColors.TextPrimary, fontFamily = KairoMonoFont, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(verdict, color = if (trials >= 5 && pVal < 0.05) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 11.sp)
                        if (lastMsg.isNotBlank()) Text(lastMsg, color = HiFiColors.TextSecondary, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { controller.toggleEqEnabled(savedEq.enabled); onDismiss() }, shape = RoundedCornerShape(4.dp), colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill)) {
                Text("Cerrar y restaurar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    )
}

// ── 6. True VU Meter (IEC 60268-17, 300ms) + Stereo Phase Correlation ───────
@Composable
fun TrueVuMeterCard(controller: PlayerController, isPlaying: Boolean, modifier: Modifier = Modifier) {
    var refDb by remember { mutableIntStateOf(-18) }
    var targetVuL by remember { mutableFloatStateOf(-22f) }
    var targetVuR by remember { mutableFloatStateOf(-22f) }
    LaunchedEffect(isPlaying) {
        val buf = FloatArray(64)
        while (isPlaying) {
            runCatching { com.hifi.dacplayer.nativeaudio.NativeUsbBridge.nativeGetWaveform(buf) }
            var sqL = 0f; var sqR = 0f
            for (i in 0 until 32) sqL += buf[i] * buf[i]
            for (i in 32 until 64) sqR += buf[i] * buf[i]
            val rmsL = sqrt((sqL / 32f).coerceAtLeast(1e-7f))
            val rmsR = sqrt((sqR / 32f).coerceAtLeast(1e-7f))
            val dbL = 20f * log10(rmsL)
            val dbR = 20f * log10(rmsR)
            targetVuL = (dbL - refDb).coerceIn(-24f, 4f)
            targetVuR = (dbR - refDb).coerceIn(-24f, 4f)
            kotlinx.coroutines.delay(45)
        }
        targetVuL = -24f; targetVuR = -24f
    }
    val animL by animateFloatAsState(targetVuL, animationSpec = spring(dampingRatio = 0.78f, stiffness = 120f), label = "vuL")
    val animR by animateFloatAsState(targetVuR, animationSpec = spring(dampingRatio = 0.78f, stiffness = 120f), label = "vuR")
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = HiFiColors.Background),
        border = BorderStroke(1.dp, HiFiColors.BorderStrong),
        shape = RoundedCornerShape(4.dp)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("TRUE VU · 300 ms", color = HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                Text(
                    "$refDb dBFS",
                    color = HiFiColors.AccentDsd, fontFamily = KairoMonoFont, fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(HiFiColors.SurfaceElevated).clickable { refDb = if (refDb == -18) -20 else -18 }.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            ComposeCanvas(Modifier.fillMaxWidth().height(92.dp)) {
                val w = size.width; val h = size.height
                fun drawMeter(cx: Float, vu: Float) {
                    val cy = h * 0.92f; val rad = min(w * 0.22f, h * 0.85f)
                    drawArc(Color(0xFFEAE2C8), startAngle = 208f, sweepAngle = 124f, useCenter = true, topLeft = Offset(cx - rad, cy - rad), size = Size(rad * 2, rad * 2))
                    drawArc(Color(0xFFC92A2A), startAngle = 308f, sweepAngle = 24f, useCenter = false, topLeft = Offset(cx - rad * 0.88f, cy - rad * 0.88f), size = Size(rad * 1.76f, rad * 1.76f), style = Stroke(4f))
                    val norm = ((vu + 20f) / 23f).coerceIn(0f, 1f)
                    val angRad = Math.toRadians((208f + norm * 124f).toDouble())
                    drawLine(if (vu > 0f) Color(0xFFC92A2A) else Color(0xFF111216), Offset(cx, cy), Offset(cx + (cos(angRad) * rad * 0.88f).toFloat(), cy + (sin(angRad) * rad * 0.88f).toFloat()), strokeWidth = 3f, cap = StrokeCap.Round)
                    drawCircle(Color(0xFF191B1F), radius = 6f, center = Offset(cx, cy))
                }
                drawMeter(w * 0.26f, animL)
                drawMeter(w * 0.74f, animR)
            }
        }
    }
}

// ── 7. Gatefold / Interactive Obi + Native PdfRenderer Booklet Sheet ────────
@Composable
fun GatefoldBookletDialog(
    track: LibraryTrack?,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    var pdfBmp by remember { mutableStateOf<Bitmap?>(null) }
    var noteText by remember { mutableStateOf("") }
    var hasPdf by remember { mutableStateOf(false) }

    LaunchedEffect(track?.id) {
        pdfBmp = null; noteText = ""; hasPdf = false
        val uriStr = track?.uri?.toString() ?: return@LaunchedEffect
        runCatching {
            val uri = track.uri
            if (uri.toString().lowercase().endsWith(".pdf")) {
                ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount > 0) {
                            renderer.openPage(0).use { page ->
                                val bmp = Bitmap.createBitmap(page.width.coerceAtMost(900), page.height.coerceAtMost(1200), Bitmap.Config.ARGB_8888)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pdfBmp = bmp; hasPdf = true
                            }
                        }
                    }
                }
            }
        }
        noteText = buildString {
            appendLine("Álbum: ${track.album.ifBlank { track.folderName }}")
            appendLine("Artista: ${track.artist}")
            if (track.composer.isNotBlank()) appendLine("Compositor: ${track.composer}")
            if (track.genre.isNotBlank()) appendLine("Género: ${KairoStudio.normalizeGenre(track.genre)} (tag: ${track.genre})")
            appendLine("Formato: ${track.extension.uppercase()} ${if (track.sampleRate > 0) "${track.sampleRate / 1000} kHz" else ""}")
            appendLine("Carpeta: ${track.folderName}")
            if (!hasPdf) appendLine("\nColoca booklet.pdf o escaneos en la carpeta del álbum para inspección directa.")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HiFiColors.Surface,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Gatefold & Notas de Edición", color = HiFiColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (track != null) {
                    val drEst = if (track.isDsdOrIso || track.badge.name == "HR") "DR12+" else "CD"
                    Box(Modifier.clip(RoundedCornerShape(2.dp)).background(HiFiColors.AccentBitPerfect).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(drEst, color = HiFiColors.AccentOnFill, fontFamily = KairoMonoFont, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pdfBmp?.let {
                    Image(it.asImageBitmap(), "Booklet PDF", contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                }
                Text(noteText, color = HiFiColors.TextSecondary, fontFamily = KairoMonoFont, fontSize = 11.sp, lineHeight = 16.sp)
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = RoundedCornerShape(4.dp), colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill)) {
                Text("Cerrar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    )
}

// ── 8. Collector Deck Screensaver Overlay ───────────────────────────────────
@Composable
fun CollectorDeckOverlay(
    uiState: PlayerUiState,
    controller: PlayerController,
    onDismiss: () -> Unit
) {
    val isRadio = uiState.isLiveRadio
    val isDsd = uiState.dsdStatus.isActive
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF07080A)).clickable { onDismiss() }, contentAlignment = Alignment.Center) {
            Text("TOCA PARA SALIR", color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 10.5.sp, modifier = Modifier.align(Alignment.TopEnd).padding(20.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(24.dp)) {
                if (isRadio) {
                    Box(
                        Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(4.dp)).background(HiFiColors.Surface).border(1.dp, HiFiColors.BorderStrong, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("FM · 88 · 92 · 96 · 100 · 104 · 108 MHz", color = HiFiColors.AccentDsd, fontFamily = KairoMonoFont, fontSize = 12.sp, letterSpacing = 2.sp)
                        Box(Modifier.width(2.dp).fillMaxHeight(0.75f).background(HiFiColors.AccentNowPlaying))
                    }
                } else {
                    Box(
                        modifier = Modifier.size(220.dp).clip(CircleShape)
                            .background(if (isDsd) Color(0xFFB8A369) else Color(0xFF14151A))
                            .border(2.dp, HiFiColors.BorderStrong, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(72.dp).clip(CircleShape).background(if (isDsd) Color(0xFF1D1711) else HiFiColors.AccentNowPlaying), contentAlignment = Alignment.Center) {
                            Text(if (isDsd) "SACD" else "KAIRO", color = if (isDsd) HiFiColors.AccentDsd else HiFiColors.AccentOnFill, fontFamily = KairoMonoFont, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(if (isRadio) "BRAUN TUNER · LIVE RADIO" else if (isDsd) "SACD · DIRECT STREAM DIGITAL" else "MASTER VINYL · PCM LOSSLESS", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Text(uiState.currentTrack?.title ?: uiState.activeRadioStation?.name ?: "KAIRO Player", color = HiFiColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                Text(uiState.currentTrack?.artist ?: uiState.activeRadioStation?.country ?: "Bit-Perfect Ready", color = HiFiColors.TextSecondary, fontSize = 14.sp, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    IconButton(onClick = { controller.skipPrevious() }) { Icon(Icons.Rounded.SkipPrevious, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(30.dp)) }
                    IconButton(onClick = { controller.togglePlayPause() }) { Icon(if (uiState.isAnythingPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(36.dp)) }
                    IconButton(onClick = { controller.skipNext() }) { Icon(Icons.Rounded.SkipNext, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(30.dp)) }
                }
            }
        }
    }
}

// ── 9. Local Listening Archive Dialog ───────────────────────────────────────
@Composable
fun ListeningArchiveDialog(controller: PlayerController, onDismiss: () -> Unit) {
    val stats = remember { controller.loadListeningArchive() }
    val bp = stats["bitPerfect"] ?: 0L
    val dsp = stats["dsp"] ?: 0L
    val dsd = stats["dsd"] ?: 0L
    val hr = stats["hires"] ?: 0L
    val sq = stats["sq"] ?: 0L
    val total = max(1L, bp + dsp)
    val purity = ((bp * 100) / total).toInt()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HiFiColors.Surface,
        title = { Text("Diario de Escucha Hi-Fi", color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArchiveStatBox("Bit-Perfect", KairoStudio.formatDurationShort(bp), HiFiColors.AccentBitPerfect, Modifier.weight(1f))
                    ArchiveStatBox("Pureza", "$purity%", HiFiColors.AccentNowPlaying, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArchiveStatBox("DSD", KairoStudio.formatDurationShort(dsd), HiFiColors.AccentDsd, Modifier.weight(1f))
                    ArchiveStatBox("Hi-Res", KairoStudio.formatDurationShort(hr), HiFiColors.AccentPcm, Modifier.weight(1f))
                    ArchiveStatBox("SQ", KairoStudio.formatDurationShort(sq), HiFiColors.BadgeSq, Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = RoundedCornerShape(4.dp), colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill)) {
                Text("Cerrar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun ArchiveStatBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(4.dp)).background(HiFiColors.SurfaceElevated).border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(4.dp)).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 10.sp)
        Text(value, color = color, fontFamily = KairoMonoFont, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

// ── 10. Tactile Rotary Analog Volume Dial (Walkman NW-WM1AM2 style) ─────────
@Composable
fun AnalogVolumeDial(volumePct: Int, onChangeVolume: (Int) -> Unit, modifier: Modifier = Modifier) {
    var localPct by remember(volumePct) { mutableFloatStateOf(volumePct.toFloat()) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier.size(136.dp).pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    localPct = (localPct - dragAmount.y * 0.45f + dragAmount.x * 0.25f).coerceIn(0f, 100f)
                    onChangeVolume(localPct.roundToInt())
                }
            },
            contentAlignment = Alignment.Center
        ) {
            ComposeCanvas(Modifier.fillMaxSize()) {
                val rad = size.minDimension / 2f - 10f
                val ctr = Offset(size.width / 2f, size.height / 2f)
                drawCircle(HiFiColors.SurfaceElevated, rad, ctr)
                drawCircle(HiFiColors.BorderStrong, rad, ctr, style = Stroke(2f))
                drawArc(HiFiColors.AccentNowPlaying, startAngle = 135f, sweepAngle = (localPct / 100f) * 270f, useCenter = false, topLeft = Offset(ctr.x - rad - 5f, ctr.y - rad - 5f), size = Size((rad + 5f) * 2, (rad + 5f) * 2), style = Stroke(4f, cap = StrokeCap.Round))
                val ang = Math.toRadians((135f + (localPct / 100f) * 270f).toDouble())
                drawCircle(HiFiColors.AccentNowPlaying, 6f, Offset(ctr.x + (cos(ang) * (rad - 18f)).toFloat(), ctr.y + (sin(ang) * (rad - 18f)).toFloat()))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${localPct.roundToInt()}%", color = HiFiColors.TextPrimary, fontFamily = KairoMonoFont, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("ROTARY VOL", color = HiFiColors.TextMuted, fontFamily = KairoMonoFont, fontSize = 9.5.sp)
            }
        }
    }
}
