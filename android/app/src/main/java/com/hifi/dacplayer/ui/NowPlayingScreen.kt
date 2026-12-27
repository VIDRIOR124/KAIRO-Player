package com.hifi.dacplayer.ui

import android.graphics.Bitmap
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.library.LyricLine
import com.hifi.dacplayer.library.RepeatMode
import com.hifi.dacplayer.library.ShuffleMode
import com.hifi.dacplayer.library.TrackLyrics
import com.hifi.dacplayer.nativeaudio.Uac2Capabilities
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoDesignStore
import com.hifi.dacplayer.ui.theme.KairoFontScale
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import android.os.Build
import com.hifi.dacplayer.usb.DacConnectionState
import androidx.compose.material.icons.rounded.Palette
import kotlin.math.max

private enum class NowPlayingCenterMode { ARTWORK, LYRICS, QUEUE }

private data class WordTiming(
    val text: String,
    val t0: Long,
    val t1: Long
)

private data class LyricTimelineItem(
    val timeMs: Long?,
    val endMs: Long?,
    val text: String,
    val isBreak: Boolean,
    val words: List<WordTiming> = emptyList()
)

private val FAST_LINK_WORDS = setOf(
    "a", "i", "an", "the", "and", "of", "to", "in", "on", "at", "by", "or", "is", "it", "my", "so", "no", "up",
    "el", "la", "de", "y", "o", "en", "un", "se", "me", "te", "lo", "le", "que", "mi", "tu", "su", "al", "del"
)

private fun countSyllables(word: String): Float {
    val clean = word.lowercase().replace(Regex("[^a-záéíóúüñ]"), "")
    if (clean.isEmpty()) return 1f
    var syl = Regex("[aeiouáéíóúü]+").findAll(clean).count().toFloat().coerceAtLeast(1f)
    if (clean.length > 3 && clean.endsWith("e") && !Regex("[aeiou]e$").containsMatchIn(clean) && syl > 1f) {
        syl -= 1f
    }
    if (Regex("(.)\\1{2,}").containsMatchIn(clean)) syl += 1.2f
    return syl.coerceAtLeast(1f)
}

private fun buildWordTimings(rawText: String, lineStart: Long, lineEnd: Long): List<WordTiming> {
    val tagRx = Regex("<(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    val matches = tagRx.findAll(rawText).toList()
    if (matches.isNotEmpty()) {
        val segs = mutableListOf<WordTiming>()
        for (i in matches.indices) {
            val m = matches[i]
            val min = m.groupValues[1].toLongOrNull() ?: 0L
            val sec = m.groupValues[2].toLongOrNull() ?: 0L
            val f = m.groupValues[3]
            val ms = when (f.length) {
                1 -> (f.toLongOrNull() ?: 0L) * 100L
                2 -> (f.toLongOrNull() ?: 0L) * 10L
                3 -> f.toLongOrNull() ?: 0L
                else -> 0L
            }
            val t0 = min * 60000L + sec * 1000L + ms
            val startIdx = m.range.last + 1
            val endIdx = if (i + 1 < matches.size) matches[i + 1].range.first else rawText.length
            val chunk = rawText.substring(startIdx, endIdx).trim()
            if (chunk.isEmpty()) continue
            val t1 = if (i + 1 < matches.size) {
                val nm = matches[i + 1]
                val nmin = nm.groupValues[1].toLongOrNull() ?: 0L
                val nsec = nm.groupValues[2].toLongOrNull() ?: 0L
                val nf = nm.groupValues[3]
                val nms = when (nf.length) {
                    1 -> (nf.toLongOrNull() ?: 0L) * 100L
                    2 -> (nf.toLongOrNull() ?: 0L) * 10L
                    3 -> nf.toLongOrNull() ?: 0L
                    else -> 0L
                }
                (nmin * 60000L + nsec * 1000L + nms).coerceAtLeast(t0 + 100L)
            } else lineEnd.coerceAtLeast(t0 + 350L)
            val sub = chunk.split(Regex("\\s+")).filter { it.isNotEmpty() }
            val weights = sub.map { countSyllables(it) }
            val totalW = weights.sum().coerceAtLeast(1f)
            var acc = t0
            for (si in sub.indices) {
                val dur = (((t1 - t0) * weights[si]) / totalW).toLong().coerceAtLeast(60L)
                segs.add(WordTiming(sub[si], acc, acc + dur))
                acc += dur
            }
        }
        if (segs.isNotEmpty()) return segs
    }

    val words = rawText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val speechSpan = (lineEnd - lineStart).coerceAtLeast(320L)
    val lastIdx = words.lastIndex
    val weights = words.mapIndexed { idx, w ->
        val clean = w.lowercase().replace(Regex("[^a-záéíóúüñ0-9]"), "")
        var wt = countSyllables(w) + clean.length.coerceAtMost(4) * 0.18f
        if (clean in FAST_LINK_WORDS && idx < lastIdx) wt *= 0.72f
        if (w.endsWith(",") || w.endsWith(";") || w.endsWith(":")) wt += 0.9f
        else if (w.endsWith(".") || w.endsWith("!") || w.endsWith("?")) wt += 1.3f
        if (idx == lastIdx) wt *= if (words.size <= 3) 1.55f else 1.36f
        wt.coerceAtLeast(0.55f)
    }
    val totalW = weights.sum().coerceAtLeast(1f)
    var cur = lineStart
    return words.mapIndexed { idx, w ->
        val dur = ((speechSpan * weights[idx]) / totalW).toLong().coerceAtLeast(60L)
        val seg = WordTiming(w, cur, cur + dur)
        cur += dur
        seg
    }
}

@Composable
fun RemoteQueueArtwork(
    trackId: String,
    controller: PlayerController,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    cornerRadius: androidx.compose.ui.unit.Dp = 8.dp
) {
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = trackId) {
        value = controller.loadRemoteTrackArtwork(trackId)
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color.White.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp!!.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.size(size * 0.45f)
            )
        }
    }
}

/**
 * ════════════════════════════════════════════════════════════════════════════
 * NowPlayingScreen — Pantalla Completa Edge-to-Edge estilo Apple Music + HIG
 *                    Soporta reproducción local Y remota vía HiFi Connect
 * ════════════════════════════════════════════════════════════════════════════
 */
@Composable
fun NowPlayingScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    parallaxState: State<Offset>,
    onCollapse: () -> Unit,
    onOpenConnect: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEq: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRemote = uiState.isControllingRemote
    val snap = uiState.remoteSnapshot
    val dsd = uiState.dsdStatus
    val stats = uiState.engineStats
    val track = uiState.currentTrack
    val activeIsoTrack = uiState.sacdAlbum?.tracks?.getOrNull(uiState.sacdAlbum.activeTrackIndex)

    val isLiveRadio = !isRemote && uiState.isLiveRadio
    val design = KairoDesignStore.config
    val activeRadioFavUrl = if (isLiveRadio) uiState.activeRadioStation?.favicon.orEmpty() else ""
    val radioFaviconBitmap by produceState<Bitmap?>(
        initialValue = if (activeRadioFavUrl.isNotBlank()) controller.getCachedRadioFavicon(activeRadioFavUrl) else null,
        key1 = activeRadioFavUrl
    ) {
        value = if (activeRadioFavUrl.isNotBlank()) controller.getCachedRadioFavicon(activeRadioFavUrl) else null
        if (activeRadioFavUrl.isNotBlank() && value == null) {
            value = controller.loadRadioFavicon(activeRadioFavUrl)
        }
    }

    // Extraer colores dominantes + fondo blur GPU ligero (96px procesa ~7x menos píxeles)
    val cachedAmbientBmp = remember(track?.id) { controller.getCachedArtwork(track?.id, 96) }
    val localArtBitmap by produceState<Bitmap?>(initialValue = cachedAmbientBmp, key1 = track?.id) {
        value = cachedAmbientBmp
        if (cachedAmbientBmp == null && track != null) {
            value = controller.loadArtwork(track, 96)
        }
    }
    val artBitmap = when {
        isLiveRadio -> radioFaviconBitmap
        isRemote -> uiState.remoteArtwork
        else -> localArtBitmap
    }
    val (rawTop, rawMid) = remember(artBitmap) { extractAmbientColors(artBitmap) }
    val bgTop by animateColorAsState(rawTop, animationSpec = tween(700), label = "ambientTop")
    val bgMid by animateColorAsState(rawMid, animationSpec = tween(700), label = "ambientMid")

    val isSysActive = !isRemote && uiState.usingSystemOutput && dsd.isActive
    val isDsdActive = !isRemote && !isSysActive && !isLiveRadio && stats.running && (stats.isDop || stats.isDsdRaw || (dsd.isActive && !dsd.isPcmContainer))

    val losslessBadgeText = when {
        isLiveRadio -> {
            val st = uiState.activeRadioStation
            val meta = buildString {
                if (!st?.codec.isNullOrBlank()) append(st!!.codec.uppercase(java.util.Locale.US))
                if ((st?.bitrate ?: 0) > 0) append(" ${st!!.bitrate}k")
            }
            if (meta.isNotBlank()) "LIVE · $meta" else "LIVE RADIO"
        }
        isRemote -> snap?.transportLabel?.ifBlank { snap.qualityLabel }?.ifBlank { "HiFi Connect · PC" } ?: "HiFi Connect · PC"
        isSysActive -> {
            val rate = Uac2Capabilities.formatSampleRate(dsd.pcmSampleRate)
            "${dsd.container} · $rate"
        }
        isDsdActive && (stats.isDsdRaw || dsd.nativeDsd) -> {
            val mhz = if (dsd.dsdSampleRate > 0) String.format("%.4f MHz", dsd.dsdSampleRate / 1_000_000.0) else "DSD"
            "${dsd.dsdLabel.ifBlank { "DSD64" }} Native · $mhz"
        }
        isDsdActive -> {
            "${dsd.dsdLabel.ifBlank { "DSD" }} DoP · ${Uac2Capabilities.formatSampleRate(dsd.dopPcmRate)}"
        }
        stats.running -> {
            val rate = Uac2Capabilities.formatSampleRate(stats.targetSampleRate)
            val prefix = if (stats.targetSampleRate >= 88200) "Hi-Res Lossless" else "Lossless"
            "$prefix · $rate / ${stats.sourceBitDepth}-bit"
        }
        else -> "Bit-Perfect Ready"
    }

    val outputName = when {
        isRemote -> uiState.activeRemotePeer?.deviceName ?: "PC"
        uiState.connectionState is DacConnectionState.Connected -> uiState.connectionState.info.productName
        else -> uiState.systemOutput.deviceName
    }

    val displayTitle = when {
        isRemote -> snap?.title?.ifBlank { uiState.activeRemotePeer?.deviceName } ?: "HiFi Connect"
        isLiveRadio -> uiState.activeRadioStation?.name?.ifBlank { track?.title } ?: track?.title ?: "Radio en vivo"
        else -> activeIsoTrack?.title ?: track?.title ?: "Not Playing"
    }
    val displayArtist = when {
        isRemote -> snap?.artist?.ifBlank { uiState.activeRemotePeer?.deviceName } ?: "PC"
        isLiveRadio -> {
            val st = uiState.activeRadioStation
            buildString {
                if (!st?.country.isNullOrBlank()) append(st!!.country)
                val tags = st?.tags?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.take(2)?.joinToString(" · ")
                if (!tags.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(tags)
                }
            }.ifBlank { track?.artist?.ifBlank { "Radio en vivo" } ?: "Radio en vivo" }
        }
        activeIsoTrack != null && activeIsoTrack.performer.isNotBlank() -> activeIsoTrack.performer
        uiState.sacdAlbum != null && uiState.sacdAlbum.albumArtist.isNotBlank() -> uiState.sacdAlbum.albumArtist
        else -> track?.artist ?: "KAIRO Player"
    }

    val isPlayingNow = if (isRemote) snap?.isPlaying == true else dsd.isPlaying

    var showAppearanceSheet by remember { mutableStateOf(false) }
    val localPosSec by controller.playbackPositionSec.collectAsState()
    val duration = if (isRemote) max((snap?.durationMs ?: 0L) / 1000.0, 0.0) else max(dsd.durationSeconds, 0.0)
    val rawPos = if (isRemote) (snap?.positionMs ?: 0L) / 1000.0 else localPosSec
    var isDragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }
    var centerMode by remember { mutableStateOf(NowPlayingCenterMode.ARTWORK) }
    var showLyricsSearchDialog by remember { mutableStateOf(false) }
    val displayPos = if (isDragging) dragPos.toDouble() else rawPos.coerceIn(0.0, max(duration, 0.001))
    val isFavorite = !isRemote && track != null && track.id in uiState.favoriteTrackIds
    val favScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.15f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "favScale"
    )

    // Si Letras o Cola están abiertas, Atrás vuelve a la portada antes de minimizar
    BackHandler(enabled = centerMode != NowPlayingCenterMode.ARTWORK) {
        centerMode = NowPlayingCenterMode.ARTWORK
    }

    if (showLyricsSearchDialog) {
        val cleanDefaultArtist = displayArtist.replace(Regex("""^[\s:;\-–—]+|[\s:;\-–—]+$"""), "").trim()
        val defaultQuery = listOf(cleanDefaultArtist, displayTitle)
            .filter { it.isNotBlank() && it != "Local File" && it != "KAIRO Player" }
            .joinToString(" ")
        LyricsSearchDialog(
            initialQuery = defaultQuery,
            uiState = uiState,
            onDismiss = { showLyricsSearchDialog = false },
            onSearch = { q -> controller.searchLyricsCandidates(q) },
            onSelectCandidate = { cand ->
                controller.selectLyricsCandidate(cand)
                showLyricsSearchDialog = false
            },
            onClearSaved = {
                controller.clearCurrentTrackLyrics()
                showLyricsSearchDialog = false
            }
        )
    }

    if (showAppearanceSheet) {
        NowPlayingAppearanceSheet(onDismiss = { showAppearanceSheet = false })
    }

    // Animación de escala de portada estilo Apple Music (se expande al sonar, se encoge al pausar)
    val artScale by animateFloatAsState(
        targetValue = if (isPlayingNow) 1.0f else 0.94f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "artScale"
    )

    val cfg = LocalConfiguration.current
    val screenW = cfg.screenWidthDp.dp
    val screenH = cfg.screenHeightDp.dp
    val windowMetrics = rememberKairoWindowMetrics()
    val isWideTablet = windowMetrics.useTwoColumnNowPlaying
    val isShortLandscape = windowMetrics.isCompactHeight && windowMetrics.isLandscape
    val isCompact = !isWideTablet && (screenH < 700.dp || screenW < 365.dp)
    val npPScale = if (design.npParallaxEnabled) design.npParallaxStrength else 0f
    val useFullBleedEdgeCover = (design.npLayoutStyle == "tonal_poster" || design.npLayoutStyle == "immersive_bleed") && centerMode == NowPlayingCenterMode.ARTWORK && !isWideTablet

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060608))
    ) {
        NowPlayingBackgroundLayer(
            design = design,
            controller = controller,
            isPlaying = isPlayingNow,
            artBitmap = artBitmap,
            parallaxState = parallaxState,
            bgTop = bgTop,
            bgMid = bgMid,
            waveformContent = {
                AmbientWaveformLayer(
                    controller = controller,
                    isPlaying = isPlayingNow,
                    primaryColor = bgTop,
                    secondaryColor = bgMid,
                    modifier = Modifier.fillMaxSize()
                )
            },
            modifier = Modifier.fillMaxSize()
        )

        if (useFullBleedEdgeCover) {
            FullBleedImmersiveCoverLayer(
                isLiveRadio = isLiveRadio,
                isRemote = isRemote,
                radioFaviconBitmap = radioFaviconBitmap,
                remoteArtwork = uiState.remoteArtwork,
                track = track,
                controller = controller,
                displayTitle = displayTitle,
                artScale = artScale,
                coverHeight = (screenH * 0.62f * design.npArtworkScale).coerceIn(300.dp, 660.dp),
                parallaxState = parallaxState,
                parallaxScale = npPScale,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        val isImmersiveBleed = useFullBleedEdgeCover
        val isTonalPoster = design.npLayoutStyle == "tonal_poster" && centerMode == NowPlayingCenterMode.ARTWORK && !isWideTablet
        val isSheetDrawer = design.npLayoutStyle == "sheet_drawer" && centerMode == NowPlayingCenterMode.ARTWORK && !isWideTablet
        val hPad = when {
            isShortLandscape -> 16.dp
            windowMetrics.isNarrowPhone -> 14.dp
            isTonalPoster -> 18.dp
            isImmersiveBleed -> 16.dp
            isCompact -> 18.dp
            else -> 28.dp
        }
        val baseArtBoxSize = when {
            isShortLandscape -> minOf(screenW * 0.34f, screenH * 0.56f, 220.dp).coerceAtLeast(130.dp)
            isWideTablet -> minOf(screenW * 0.36f, screenH * 0.52f, 380.dp).coerceAtLeast(200.dp)
            else -> minOf(screenW - hPad * 2, screenH * (if (isCompact) 0.36f else 0.42f), 360.dp).coerceAtLeast(170.dp)
        }
        val maxArtCap = if (isWideTablet) (screenW * 0.44f).coerceAtLeast(160.dp) else (screenW - hPad).coerceAtLeast(160.dp)
        val artBoxSize = (baseArtBoxSize * design.npArtworkScale).coerceIn(130.dp, maxArtCap)
        val lyricsPanelHeight = if (isWideTablet) {
            (screenH - 130.dp).coerceIn(210.dp, 540.dp)
        } else {
            (screenH * 0.45f).coerceIn(240.dp, 480.dp)
        }
        val queuePanelHeight = if (isWideTablet) {
            (screenH - 160.dp).coerceIn(190.dp, 500.dp)
        } else {
            (screenH * 0.40f).coerceIn(220.dp, 440.dp)
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = if (isWideTablet) 1120.dp else 520.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = hPad),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(if (isCompact) 4.dp else 8.dp))

            // Barra superior limpia (sin duplicar botones de Letras/Cola que ya están abajo)
            val topBtnShape = if (design.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .kairoMaterialSurface(
                            shape = topBtnShape,
                            baseColor = if (useFullBleedEdgeCover) Color(0xFF0E1015).copy(alpha = 0.55f) else Color(0xFF1A1C22),
                            accentTint = HiFiColors.AccentNowPlaying,
                            borderColor = Color.White.copy(alpha = if (useFullBleedEdgeCover) 0.24f else 0.14f),
                            isControl = true
                        )
                        .clickable { onCollapse() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimizar reproductor",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Indicador táctil minimalista o contexto en Tarjeta & Letras
                if (isSheetDrawer) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { centerMode = NowPlayingCenterMode.ARTWORK }
                    ) {
                        Text(
                            text = "Reproduciendo",
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 10.sp
                        )
                        Text(
                            text = if (isLiveRadio) "Radio en vivo" else track?.album?.ifBlank { "Biblioteca Hi-Res" } ?: "KAIRO Player",
                            color = Color.White,
                            fontFamily = KairoActiveFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.24f))
                            .clickable { centerMode = NowPlayingCenterMode.ARTWORK }
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .kairoMaterialSurface(
                            shape = topBtnShape,
                            baseColor = when {
                                showAppearanceSheet -> HiFiColors.AccentNowPlaying.copy(alpha = 0.35f)
                                useFullBleedEdgeCover -> Color(0xFF0E1015).copy(alpha = 0.55f)
                                else -> Color(0xFF1A1C22)
                            },
                            accentTint = HiFiColors.AccentNowPlaying,
                            borderColor = when {
                                showAppearanceSheet -> HiFiColors.AccentNowPlaying.copy(alpha = 0.80f)
                                useFullBleedEdgeCover -> Color.White.copy(alpha = 0.24f)
                                else -> Color.White.copy(alpha = 0.14f)
                            },
                            isControl = true
                        )
                        .clickable { showAppearanceSheet = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "Apariencia del reproductor",
                        tint = if (showAppearanceSheet) Color.White else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val renderCenterStage: @Composable (NowPlayingCenterMode) -> Unit = { mode ->
                when (mode) {
                    NowPlayingCenterMode.LYRICS -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { centerMode = NowPlayingCenterMode.ARTWORK }
                                    .padding(bottom = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isRemote && uiState.remoteArtwork != null) {
                                    Image(
                                        bitmap = uiState.remoteArtwork.asImageBitmap(),
                                        contentDescription = displayTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    TrackArtwork(
                                        track = track,
                                        controller = controller,
                                        size = 52.dp,
                                        cornerRadius = 10.dp,
                                        decodePx = 180
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayTitle,
                                        color = Color.White,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = displayArtist,
                                        color = Color.White.copy(alpha = 0.68f),
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!isRemote && track != null) {
                                    IconButton(onClick = { showLyricsSearchDialog = true }) {
                                        Icon(
                                            imageVector = Icons.Rounded.ManageSearch,
                                            contentDescription = "Search / Fix Lyrics",
                                            tint = Color.White.copy(alpha = 0.80f),
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    IconButton(onClick = { controller.toggleFavorite(track.id) }) {
                                        Icon(
                                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = "Favorite",
                                            tint = if (isFavorite) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.72f),
                                            modifier = Modifier.size(24.dp).scale(favScale)
                                        )
                                    }
                                }
                            }

                            AppleMusicLyricsPanel(
                                uiState = uiState,
                                currentPosMs = (displayPos * 1000.0).toLong(),
                                onSeekMs = { ms -> controller.seekTo(ms / 1000.0) },
                                onFetchOnlineLyrics = { controller.fetchOnlineLyricsForCurrentTrack() },
                                onOpenManualSearch = { showLyricsSearchDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(lyricsPanelHeight)
                            )
                        }
                    }

                    NowPlayingCenterMode.QUEUE -> {
                        var queueSearchQuery by remember { mutableStateOf("") }
                        var radioFilterMode by remember { mutableStateOf("all") }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { centerMode = NowPlayingCenterMode.ARTWORK }
                                    .padding(bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isLiveRadio) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(KairoRadii.Artwork))
                                            .background(HiFiColors.SurfaceElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val curRadioBmp = radioFaviconBitmap
                                        if (curRadioBmp != null) {
                                            Image(
                                                bitmap = curRadioBmp.asImageBitmap(),
                                                contentDescription = displayTitle,
                                                contentScale = ContentScale.Crop,
                                                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Rounded.Radio, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(22.dp))
                                        }
                                    }
                                } else if (isRemote && uiState.remoteArtwork != null) {
                                    Image(
                                        bitmap = uiState.remoteArtwork.asImageBitmap(),
                                        contentDescription = displayTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    TrackArtwork(
                                        track = track,
                                        controller = controller,
                                        size = 48.dp,
                                        cornerRadius = 10.dp,
                                        decodePx = 160
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            isLiveRadio -> "Emisoras de Radio"
                                            isRemote -> "A continuación en $outputName"
                                            else -> "A continuación"
                                        },
                                        color = when {
                                            isLiveRadio -> HiFiColors.AccentNowPlaying
                                            isRemote -> HiFiColors.AccentBitPerfect
                                            else -> Color.White.copy(alpha = 0.7f)
                                        },
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isLiveRadio) (uiState.activeRadioStation?.name ?: displayTitle) else displayTitle,
                                        color = Color.White,
                                        fontFamily = KairoActiveFont,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (isLiveRadio) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "all" to "Todas",
                                        "fav" to "Favoritas (${uiState.radioFavorites.size})",
                                        "flac" to "FLAC / Hi-Res"
                                    ).forEach { (key, label) ->
                                        val active = radioFilterMode == key
                                        val chipShape = if (design.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape
                                        Box(
                                            modifier = Modifier
                                                .kairoMaterialSurface(
                                                    shape = chipShape,
                                                    baseColor = if (active) HiFiColors.AccentNowPlaying else Color(0xFF1A1C22),
                                                    accentTint = HiFiColors.AccentNowPlaying,
                                                    borderColor = if (active) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.16f),
                                                    isControl = true
                                                )
                                                .clickable { radioFilterMode = key }
                                                .padding(horizontal = 11.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                color = if (active) HiFiColors.AccentOnFill else Color.White.copy(alpha = 0.85f),
                                                fontFamily = KairoActiveFont,
                                                fontSize = 11.sp,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            // Buscador rápido en la cola o emisoras de radio
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .kairoMaterialSurface(
                                        shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                        baseColor = Color(0xFF1A1C22),
                                        accentTint = HiFiColors.AccentNowPlaying,
                                        borderColor = Color.White.copy(alpha = 0.18f),
                                        isControl = true
                                    )
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Buscar",
                                    tint = Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (queueSearchQuery.isEmpty()) {
                                        Text(
                                            text = when {
                                                isLiveRadio -> "Buscar emisora..."
                                                isRemote -> "Buscar en la cola de $outputName..."
                                                else -> "Buscar en la cola..."
                                            },
                                            color = Color.White.copy(alpha = 0.48f),
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = queueSearchQuery,
                                        onValueChange = { queueSearchQuery = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                        cursorBrush = SolidColor(HiFiColors.AccentNowPlaying),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (queueSearchQuery.isNotEmpty()) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Limpiar búsqueda",
                                        tint = Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable { queueSearchQuery = "" }
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(queuePanelHeight)
                            ) {
                                val qNorm = queueSearchQuery.trim().lowercase()
                                if (isLiveRadio) {
                                    val favUrls = remember(uiState.radioFavorites) { uiState.radioFavorites.map { it.url }.toSet() }
                                    val favIds = remember(uiState.radioFavorites) { uiState.radioFavorites.map { it.uuid }.toSet() }
                                    val baseStations = when (radioFilterMode) {
                                        "fav" -> uiState.radioFavorites
                                        "flac" -> uiState.radioStations.filter {
                                            it.codec.equals("FLAC", true) || it.bitrate >= 256
                                        }.ifEmpty { uiState.radioFavorites.filter { it.codec.equals("FLAC", true) } }
                                        else -> uiState.radioStations.ifEmpty { uiState.radioFavorites }
                                    }
                                    val filteredStations = if (qNorm.isEmpty()) baseStations else baseStations.filter { st ->
                                        st.name.lowercase().contains(qNorm) ||
                                            st.country.lowercase().contains(qNorm) ||
                                            st.codec.lowercase().contains(qNorm) ||
                                            st.tags.lowercase().contains(qNorm)
                                    }
                                    if (filteredStations.isEmpty()) {
                                        Text(
                                            text = when {
                                                qNorm.isNotEmpty() -> "Sin emisoras para \"$queueSearchQuery\""
                                                radioFilterMode == "fav" -> "Aún no tienes favoritas"
                                                else -> "Cargando emisoras..."
                                            },
                                            color = Color.White.copy(alpha = 0.55f),
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            itemsIndexed(filteredStations, key = { i, st -> "np_rad_${i}_${st.uuid}_${st.url}" }) { _, st ->
                                                val isActiveSt = uiState.activeRadioStation?.url == st.url
                                                val isFavSt = st.url in favUrls || st.uuid in favIds
                                                val stBmp by produceState<Bitmap?>(
                                                    initialValue = controller.getCachedRadioFavicon(st.favicon),
                                                    key1 = st.favicon
                                                ) {
                                                    val cached = controller.getCachedRadioFavicon(st.favicon)
                                                    value = cached
                                                    if (cached == null && st.favicon.isNotBlank()) {
                                                        value = controller.loadRadioFavicon(st.favicon)
                                                    }
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .kairoMaterialSurface(
                                                            shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                                            baseColor = if (isActiveSt) HiFiColors.AccentNowPlaying.copy(alpha = 0.28f) else Color(0xFF1A1C22),
                                                            accentTint = HiFiColors.AccentNowPlaying,
                                                            borderColor = if (isActiveSt) HiFiColors.AccentNowPlaying.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.12f),
                                                            isControl = true
                                                        )
                                                        .clickable { controller.playRadioStation(st) }
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(44.dp)
                                                            .clip(RoundedCornerShape(KairoRadii.Artwork))
                                                            .background(HiFiColors.SurfaceElevated),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (stBmp != null) {
                                                            Image(
                                                                bitmap = stBmp!!.asImageBitmap(),
                                                                contentDescription = st.name,
                                                                contentScale = ContentScale.Crop,
                                                                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        } else {
                                                            Icon(Icons.Rounded.Radio, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(20.dp))
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = st.name,
                                                            color = if (isActiveSt) HiFiColors.AccentNowPlaying else Color.White,
                                                            fontFamily = KairoActiveFont,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = if (isActiveSt) FontWeight.Bold else FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        val metaText = buildString {
                                                            if (isActiveSt) append("● EN VIVO · ")
                                                            if (st.country.isNotBlank()) append(st.country)
                                                            if (st.codec.isNotBlank()) {
                                                                if (st.country.isNotBlank()) append(" · ")
                                                                append(st.codec.uppercase())
                                                                if (st.bitrate > 0) append(" ${st.bitrate}k")
                                                            }
                                                        }.ifBlank { "Radio en vivo" }
                                                        Text(
                                                            text = metaText,
                                                            color = if (isActiveSt) HiFiColors.AccentError else Color.White.copy(alpha = 0.62f),
                                                            fontFamily = FontFamily.Monospace,
                                                            fontSize = 10.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { controller.toggleRadioFavorite(st) },
                                                        modifier = Modifier.size(34.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isFavSt) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                            contentDescription = "Favorita",
                                                            tint = if (isFavSt) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.60f),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else if (isRemote) {
                                    val rQueue = snap?.queue.orEmpty()
                                    val curIdx = rQueue.indexOfFirst { it.isCurrent }.coerceAtLeast(0)
                                    val ordered = if (rQueue.isNotEmpty()) rQueue.drop(curIdx) + rQueue.take(curIdx) else emptyList()
                                    val filtered = if (qNorm.isEmpty()) ordered else ordered.filter {
                                        it.title.lowercase().contains(qNorm) ||
                                            it.artist.lowercase().contains(qNorm) ||
                                            it.album.lowercase().contains(qNorm)
                                    }
                                    if (filtered.isEmpty()) {
                                        Text(
                                            if (qNorm.isNotEmpty()) "Sin coincidencias para \"$queueSearchQuery\"" else "No hay canciones en cola",
                                            color = Color.White.copy(alpha = 0.5f),
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            itemsIndexed(filtered, key = { i, item -> "np_rq_${i}_${item.index}_${item.trackId}" }) { _, item ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (item.isCurrent) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
                                                        .clickable { controller.jumpRemoteQueueIndex(item.index) }
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    RemoteQueueArtwork(trackId = item.trackId, controller = controller, size = 46.dp, cornerRadius = 8.dp)
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = item.title,
                                                            color = if (item.isCurrent) HiFiColors.AccentBitPerfect else Color.White,
                                                            fontSize = 14.sp,
                                                            fontWeight = if (item.isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = item.artist,
                                                            color = Color.White.copy(alpha = 0.65f),
                                                            fontSize = 12.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    val q = uiState.queue
                                    val upNext = uiState.upNextQueue
                                    val curIdx = uiState.queueIndex
                                    val curTrack = q.getOrNull(curIdx)
                                    val upcoming = if (curIdx in q.indices) {
                                        q.mapIndexed { idx, t -> idx to t }.drop(curIdx + 1)
                                    } else {
                                        q.mapIndexed { idx, t -> idx to t }
                                    }
                                    val upFiltered = if (qNorm.isEmpty()) upNext.mapIndexed { i, t -> i to t }
                                    else upNext.mapIndexed { i, t -> i to t }.filter { (_, t) ->
                                        t.title.lowercase().contains(qNorm) || t.artist.lowercase().contains(qNorm) || t.album.lowercase().contains(qNorm)
                                    }
                                    val ctxFiltered = if (qNorm.isEmpty()) upcoming
                                    else upcoming.filter { (_, t) ->
                                        t.title.lowercase().contains(qNorm) || t.artist.lowercase().contains(qNorm) || t.album.lowercase().contains(qNorm)
                                    }

                                    if (curTrack == null && upFiltered.isEmpty() && ctxFiltered.isEmpty()) {
                                        Text(
                                            if (qNorm.isNotEmpty()) "\"$queueSearchQuery\" — 0" else AppI18n.tr("queue_empty"),
                                            color = Color.White.copy(alpha = 0.5f),
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (curTrack != null && qNorm.isEmpty()) {
                                                item(key = "np_hdr_cur") {
                                                    Text(AppI18n.tr("queue_now_playing"), color = HiFiColors.AccentNowPlaying, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 2.dp, bottom = 2.dp))
                                                }
                                                item(key = "np_cur_${curTrack.id}") {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(Color.White.copy(alpha = 0.14f))
                                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        TrackArtwork(track = curTrack, controller = controller, size = 44.dp, cornerRadius = 8.dp, decodePx = 140)
                                                        Spacer(modifier = Modifier.width(12.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(curTrack.title, color = HiFiColors.AccentNowPlaying, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(curTrack.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                }
                                            }
                                            if (upFiltered.isNotEmpty()) {
                                                item(key = "np_hdr_upnext") {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(AppI18n.trf("queue_in_queue", upNext.size), color = HiFiColors.AccentBitPerfect, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                                        Text(
                                                            AppI18n.tr("common_clear"),
                                                            color = Color.White.copy(alpha = 0.72f),
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.clickable { controller.clearUpNext() }.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                itemsIndexed(upFiltered, key = { i, (_, t) -> "np_un_${if (qNorm.isEmpty()) t.id else "${i}_${t.id}"}" }) { _, (upIdx, qTrack) ->
                                                    val currentUpIdx by rememberUpdatedState(upIdx)
                                                    val currentUpMax by rememberUpdatedState(upNext.lastIndex)
                                                    var dragOffsetY by remember { mutableFloatStateOf(0f) }
                                                    var isDragging by remember { mutableStateOf(false) }
                                                    val rowStepPx = with(LocalDensity.current) { 58.dp.toPx() }
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .zIndex(if (isDragging) 1f else 0f)
                                                            .graphicsLayer { translationY = if (isDragging) dragOffsetY else 0f }
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(HiFiColors.AccentBitPerfect.copy(alpha = if (isDragging) 0.22f else 0.10f))
                                                            .clickable { controller.playUpNextIndex(currentUpIdx) }
                                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (qNorm.isEmpty()) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.DragHandle,
                                                                contentDescription = "Arrastrar",
                                                                tint = Color.White.copy(alpha = if (isDragging) 0.95f else 0.48f),
                                                                modifier = Modifier
                                                                    .size(22.dp)
                                                                    .padding(end = 4.dp)
                                                                    .pointerInput(qTrack.id) {
                                                                        detectVerticalDragGestures(
                                                                            onDragStart = { isDragging = true; dragOffsetY = 0f },
                                                                            onDragEnd = { isDragging = false; dragOffsetY = 0f },
                                                                            onDragCancel = { isDragging = false; dragOffsetY = 0f },
                                                                            onVerticalDrag = { change, dragAmount ->
                                                                                change.consume()
                                                                                dragOffsetY += dragAmount
                                                                                if (dragOffsetY > rowStepPx * 0.65f && currentUpIdx < currentUpMax) {
                                                                                    controller.moveUpNext(currentUpIdx, currentUpIdx + 1)
                                                                                    dragOffsetY -= rowStepPx
                                                                                } else if (dragOffsetY < -rowStepPx * 0.65f && currentUpIdx > 0) {
                                                                                    controller.moveUpNext(currentUpIdx, currentUpIdx - 1)
                                                                                    dragOffsetY += rowStepPx
                                                                                }
                                                                            }
                                                                        )
                                                                    }
                                                            )
                                                        }
                                                        TrackArtwork(track = qTrack, controller = controller, size = 42.dp, cornerRadius = 8.dp, decodePx = 140)
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(qTrack.title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(qTrack.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                        if (upIdx > 0) {
                                                            Text("↑", color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, modifier = Modifier.clickable { controller.moveUpNext(upIdx, upIdx - 1) }.padding(horizontal = 6.dp, vertical = 4.dp))
                                                        }
                                                        if (upIdx < upNext.lastIndex) {
                                                            Text("↓", color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, modifier = Modifier.clickable { controller.moveUpNext(upIdx, upIdx + 1) }.padding(horizontal = 6.dp, vertical = 4.dp))
                                                        }
                                                        Text("✕", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp, modifier = Modifier.clickable { controller.removeFromUpNext(upIdx) }.padding(horizontal = 6.dp, vertical = 4.dp))
                                                    }
                                                }
                                            }
                                            if (ctxFiltered.isNotEmpty()) {
                                                item(key = "np_hdr_ctx") {
                                                    Text(AppI18n.trf("queue_up_next_count", upcoming.size), color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                                                }
                                                itemsIndexed(ctxFiltered, key = { i, (_, t) -> "np_lq_${if (qNorm.isEmpty()) t.id else "${i}_${t.id}"}" }) { _, (origIdx, qTrack) ->
                                                    val currentOrigIdx by rememberUpdatedState(origIdx)
                                                    val currentMinIdx by rememberUpdatedState(curIdx + 1)
                                                    val currentMaxIdx by rememberUpdatedState(q.lastIndex)
                                                    var dragOffsetY by remember { mutableFloatStateOf(0f) }
                                                    var isDragging by remember { mutableStateOf(false) }
                                                    val rowStepPx = with(LocalDensity.current) { 58.dp.toPx() }
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .zIndex(if (isDragging) 1f else 0f)
                                                            .graphicsLayer { translationY = if (isDragging) dragOffsetY else 0f }
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(Color.White.copy(alpha = if (isDragging) 0.14f else 0.04f))
                                                            .clickable { controller.playQueueIndex(currentOrigIdx) }
                                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (qNorm.isEmpty()) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.DragHandle,
                                                                contentDescription = "Arrastrar",
                                                                tint = Color.White.copy(alpha = if (isDragging) 0.95f else 0.45f),
                                                                modifier = Modifier
                                                                    .size(22.dp)
                                                                    .padding(end = 4.dp)
                                                                    .pointerInput(qTrack.id) {
                                                                        detectVerticalDragGestures(
                                                                            onDragStart = { isDragging = true; dragOffsetY = 0f },
                                                                            onDragEnd = { isDragging = false; dragOffsetY = 0f },
                                                                            onDragCancel = { isDragging = false; dragOffsetY = 0f },
                                                                            onVerticalDrag = { change, dragAmount ->
                                                                                change.consume()
                                                                                dragOffsetY += dragAmount
                                                                                if (dragOffsetY > rowStepPx * 0.65f && currentOrigIdx < currentMaxIdx) {
                                                                                    controller.moveInQueue(currentOrigIdx, currentOrigIdx + 1)
                                                                                    dragOffsetY -= rowStepPx
                                                                                } else if (dragOffsetY < -rowStepPx * 0.65f && currentOrigIdx > currentMinIdx) {
                                                                                    controller.moveInQueue(currentOrigIdx, currentOrigIdx - 1)
                                                                                    dragOffsetY += rowStepPx
                                                                                }
                                                                            }
                                                                        )
                                                                    }
                                                            )
                                                        }
                                                        TrackArtwork(track = qTrack, controller = controller, size = 42.dp, cornerRadius = 8.dp, decodePx = 140)
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(qTrack.title, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(qTrack.artist, color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                        if (origIdx > curIdx + 1) {
                                                            Text("↑", color = Color.White.copy(alpha = 0.68f), fontSize = 15.sp, modifier = Modifier.clickable { controller.moveInQueue(origIdx, origIdx - 1) }.padding(horizontal = 6.dp, vertical = 4.dp))
                                                        }
                                                        if (origIdx < q.lastIndex) {
                                                            Text("↓", color = Color.White.copy(alpha = 0.68f), fontSize = 15.sp, modifier = Modifier.clickable { controller.moveInQueue(origIdx, origIdx + 1) }.padding(horizontal = 6.dp, vertical = 4.dp))
                                                        }
                                                        Text("✕", color = Color.White.copy(alpha = 0.60f), fontSize = 13.sp, modifier = Modifier.clickable { controller.removeFromQueue(origIdx) }.padding(horizontal = 6.dp, vertical = 4.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    NowPlayingCenterMode.ARTWORK -> {
                        NowPlayingArtworkStage(
                            design = design,
                            isLiveRadio = isLiveRadio,
                            isRemote = isRemote,
                            isPlayingNow = isPlayingNow,
                            radioFaviconBitmap = radioFaviconBitmap,
                            remoteArtwork = uiState.remoteArtwork,
                            track = track,
                            controller = controller,
                            displayTitle = displayTitle,
                            radioStationName = uiState.activeRadioStation?.name,
                            signalLabel = losslessBadgeText,
                            bgTop = bgTop,
                            artScale = artScale,
                            artBoxSize = artBoxSize,
                            parallaxState = parallaxState,
                            displayArtistLabel = displayArtist,
                            outputName = outputName,
                            volumePercent = uiState.volumePercent,
                            fullBleedHandledExternally = useFullBleedEdgeCover,
                            fullBleedSpacerHeight = (screenH * 0.36f * design.npArtworkScale).coerceIn(175.dp, 440.dp)
                        )
                    }
                }
            }

            val renderControls: @Composable () -> Unit = {
            // Título y Artista estilo Apple Music (siempre visibles en tablet; ocultos en móvil en modo Lyrics/Queue)
            AnimatedVisibility(
                visible = isWideTablet || centerMode == NowPlayingCenterMode.ARTWORK,
                enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
            ) {
                val centerHeader = design.npLayoutStyle == "immersive_bleed" || design.npLayoutStyle == "vinyl_stage"
                val titleScale = (KairoFontScale * design.npTextScale).coerceIn(0.62f, 1.38f)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(if (design.npLayoutStyle == "immersive_bleed") 18.dp else 26.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = if (centerHeader) Alignment.CenterHorizontally else Alignment.Start
                        ) {
                            Text(
                                text = if (isLiveRadio) (uiState.activeRadioStation?.name ?: displayTitle) else displayTitle,
                                color = Color.White,
                                fontFamily = KairoActiveFont,
                                fontSize = ((if (isLiveRadio) 24f else 22f) * titleScale).sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = if (isLiveRadio) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = if (centerHeader) TextAlign.Center else TextAlign.Start,
                                lineHeight = (28f * titleScale).sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = displayArtist,
                                color = Color.White.copy(alpha = 0.68f),
                                fontFamily = KairoActiveFont,
                                fontSize = (17f * titleScale).sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = if (centerHeader) TextAlign.Center else TextAlign.Start
                            )
                        }
                        val activeRadio = uiState.activeRadioStation
                        val isRadioFav = isLiveRadio && activeRadio != null && (
                            uiState.radioFavorites.any { it.url == activeRadio.url || it.uuid == activeRadio.uuid }
                        )
                        if (isLiveRadio && activeRadio != null) {
                            IconButton(onClick = { controller.toggleRadioFavorite(activeRadio) }) {
                                Icon(
                                    imageVector = if (isRadioFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Radio favorite",
                                    tint = if (isRadioFav) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        } else if (track != null) {
                            IconButton(onClick = { controller.toggleFavorite(track.id) }) {
                                Icon(
                                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (isFavorite) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier.size(26.dp).scale(favScale)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Scrubber redondeado o indicador EN VIVO (oculta seek bar y tiempos en Radio en vivo)
            val livePulseInf = rememberInfiniteTransition(label = "npLivePulse")
            val livePulseAlpha by livePulseInf.animateFloat(
                initialValue = 0.35f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
                label = "npLiveAlpha"
            )
            AnimatedContent(
                targetState = isLiveRadio,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                label = "seekOrLive"
            ) { live ->
                if (live) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val livePillShape = if (design.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape
                        Row(
                            modifier = Modifier
                                .graphicsLayer {
                                    if (npPScale > 0f) {
                                        val p = parallaxState.value
                                        translationX = -p.x * 4.5.dp.toPx() * npPScale
                                        translationY = -p.y * 2.2.dp.toPx() * npPScale
                                    }
                                }
                                .kairoMaterialSurface(
                                    shape = livePillShape,
                                    baseColor = HiFiColors.AccentError.copy(alpha = 0.24f),
                                    accentTint = HiFiColors.AccentError,
                                    borderColor = HiFiColors.AccentError.copy(alpha = 0.58f),
                                    isControl = true
                                )
                                .clickable {
                                    centerMode = if (centerMode == NowPlayingCenterMode.QUEUE) NowPlayingCenterMode.ARTWORK else NowPlayingCenterMode.QUEUE
                                }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .graphicsLayer { alpha = livePulseAlpha }
                                    .clip(CircleShape)
                                    .background(HiFiColors.AccentError)
                            )
                            Text(
                                text = if (isPlayingNow) "En vivo" else "Conectando...",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "· $losslessBadgeText",
                                color = Color.White.copy(alpha = 0.72f),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val progressFrac = if (duration > 0.0) (displayPos / duration).toFloat().coerceIn(0f, 1f) else 0f
                        val canSeek = (isRemote || dsd.isActive) && duration > 0.0
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    if (npPScale > 0f) {
                                        val p = parallaxState.value
                                        translationX = -p.x * 3.5.dp.toPx() * npPScale
                                        translationY = -p.y * 1.8.dp.toPx() * npPScale
                                    }
                                }
                        ) {
                        NowPlayingCustomSeekbar(
                            style = design.npSeekbarStyle,
                            progressFrac = progressFrac,
                            isPlaying = isPlayingNow,
                            isDragging = isDragging,
                            canSeek = canSeek,
                            durationSec = duration,
                            accentColor = if (isRemote) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                            onSeekTo = { sec -> controller.seekTo(sec) },
                            onDragStart = { sec ->
                                isDragging = true
                                dragPos = sec.toFloat()
                            },
                            onDragUpdate = { sec -> dragPos = sec.toFloat() },
                            onDragEnd = {
                                isDragging = false
                                controller.seekTo(dragPos.toDouble())
                            },
                            onDragCancel = { isDragging = false },
                            thicknessDp = design.npSeekbarThicknessDp
                        )
                        }

                        // Tiempos + Cápsula técnica Lossless / DSD
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDurationSeconds(displayPos),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.60f)
                            )

                            if (design.npShowQualityBadge) {
                                val badgeShape = if (design.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape
                                Row(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            if (npPScale > 0f) {
                                                val p = parallaxState.value
                                                translationX = -p.x * 4.5.dp.toPx() * npPScale
                                                translationY = -p.y * 2.2.dp.toPx() * npPScale
                                            }
                                        }
                                        .kairoMaterialSurface(
                                            shape = badgeShape,
                                            baseColor = Color(0xFF1A1C22),
                                            accentTint = if (isDsdActive) HiFiColors.AccentDsd else HiFiColors.AccentBitPerfect,
                                            borderColor = if (isDsdActive) HiFiColors.AccentDsd.copy(alpha = 0.48f) else HiFiColors.AccentBitPerfect.copy(alpha = 0.42f),
                                            isControl = true
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = if (isDsdActive) HiFiColors.AccentDsd else HiFiColors.AccentBitPerfect,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = losslessBadgeText,
                                        color = if (isDsdActive) HiFiColors.AccentDsd else HiFiColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            Text(
                                text = "-${formatDurationSeconds((duration - displayPos).coerceAtLeast(0.0))}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.60f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Controles expresivos (oculta Shuffle/Repeat en Radio en vivo o según preferencia)
            val playPillCorner by animateDpAsState(
                targetValue = if (isPlayingNow) 18.dp else 29.dp,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                label = "npPlayPillCorner"
            )
            val iconPack = design.npIconPack
            val isSplitCapsule = iconPack == "split_capsule" || isTonalPoster
            val isTonalBoxes = iconPack == "tonal_boxes"
            val tonalBoxShape = RoundedCornerShape(KairoRadii.Control.coerceAtMost(8.dp))
            val btnBoxModifier: (Dp) -> Modifier = { sz ->
                if (isTonalBoxes) {
                    Modifier
                        .size(sz)
                        .clip(tonalBoxShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, HiFiColors.BorderStrong, tonalBoxShape)
                } else {
                    Modifier.size(sz)
                }
            }
            val ctrlScale = design.npControlsScale.coerceIn(0.80f, 1.25f)
            if (isSplitCapsule) {
                // Chunky 3-pill tonal transport row (signature expressive style)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            if (npPScale > 0f) {
                                val p = parallaxState.value
                                translationX = -p.x * 2.5.dp.toPx() * npPScale
                                translationY = -p.y * 1.2.dp.toPx() * npPScale
                            }
                        },
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val sideBtnShape = RoundedCornerShape(if (design.cornerRadiusDp <= 4f) KairoRadii.Control else 22.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((64f * ctrlScale).dp)
                            .kairoMaterialSurface(
                                shape = sideBtnShape,
                                baseColor = Color(0xFF282B34),
                                accentTint = HiFiColors.AccentNowPlaying,
                                borderColor = Color.White.copy(alpha = 0.14f),
                                isControl = true
                            )
                            .clickable { controller.skipPrevious() },
                        contentAlignment = Alignment.Center
                    ) {
                        NowPlayingTransportIcon(
                            slot = NpIconSlot.PREV,
                            iconPack = iconPack,
                            tint = Color.White,
                            size = (28f * ctrlScale).dp,
                            contentDescription = "Previous"
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.42f)
                            .height((64f * ctrlScale).dp)
                            .clip(RoundedCornerShape(if (design.cornerRadiusDp <= 4f) KairoRadii.Control else if (isPlayingNow) 22.dp else 32.dp))
                            .background(
                                if (isRemote || dsd.isActive || track != null) HiFiColors.AccentNowPlaying
                                else HiFiColors.SurfaceElevated
                            )
                            .clickable(enabled = isRemote || dsd.isActive || track != null) { controller.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        NowPlayingTransportIcon(
                            slot = if (isPlayingNow) NpIconSlot.PAUSE else NpIconSlot.PLAY,
                            iconPack = iconPack,
                            tint = HiFiColors.AccentOnFill,
                            size = (32f * ctrlScale).dp,
                            contentDescription = if (isPlayingNow) "Pause" else "Play"
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((64f * ctrlScale).dp)
                            .kairoMaterialSurface(
                                shape = sideBtnShape,
                                baseColor = Color(0xFF282B34),
                                accentTint = HiFiColors.AccentNowPlaying,
                                borderColor = Color.White.copy(alpha = 0.14f),
                                isControl = true
                            )
                            .clickable { controller.skipNext() },
                        contentAlignment = Alignment.Center
                    ) {
                        NowPlayingTransportIcon(
                            slot = NpIconSlot.NEXT,
                            iconPack = iconPack,
                            tint = Color.White,
                            size = (28f * ctrlScale).dp,
                            contentDescription = "Next"
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                // Inline volume slider directly beneath transport pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clickable { controller.toggleMute(showHud = false) },
                        contentAlignment = Alignment.Center
                    ) {
                        NowPlayingTransportIcon(
                            slot = NpIconSlot.VOLUME_OFF,
                            iconPack = iconPack,
                            tint = Color.White.copy(alpha = 0.72f),
                            size = 16.dp
                        )
                    }
                    NowPlayingInlineVolumeBar(
                        volumePercent = uiState.volumePercent,
                        thicknessDp = design.npSeekbarThicknessDp,
                        accentColor = HiFiColors.AccentNowPlaying,
                        onVolumeChange = { pct -> controller.setVolumePercent(pct, showHud = false) },
                        modifier = Modifier.weight(1f)
                    )
                    NowPlayingTransportIcon(
                        slot = NpIconSlot.VOLUME_ON,
                        iconPack = iconPack,
                        tint = Color.White.copy(alpha = 0.72f),
                        size = 16.dp
                    )
                }
            } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (npPScale > 0f) {
                            val p = parallaxState.value
                            translationX = -p.x * 2.5.dp.toPx() * npPScale
                            translationY = -p.y * 1.2.dp.toPx() * npPScale
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLiveRadio) {
                    val activeRadio = uiState.activeRadioStation
                    Box(
                        modifier = btnBoxModifier(46.dp).clickable(enabled = activeRadio != null) {
                            controller.reconnectRadioStation()
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reconectar radio",
                            tint = Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else if (!design.npShowShuffleRepeat) {
                    Spacer(modifier = Modifier.size(48.dp))
                } else {
                    Box(
                        modifier = btnBoxModifier(46.dp).clickable { controller.cycleShuffleMode() },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            NowPlayingTransportIcon(
                                slot = if (uiState.shuffleMode == ShuffleMode.SMART) NpIconSlot.SHUFFLE_SMART else NpIconSlot.SHUFFLE,
                                iconPack = iconPack,
                                tint = when (uiState.shuffleMode) {
                                    ShuffleMode.OFF -> Color.White.copy(alpha = 0.42f)
                                    ShuffleMode.NORMAL -> HiFiColors.AccentNowPlaying
                                    ShuffleMode.SMART -> HiFiColors.AccentBitPerfect
                                },
                                size = if (iconPack == "pixel_retro") 20.dp else 22.dp,
                                contentDescription = "Shuffle mode"
                            )
                            if (uiState.shuffleMode == ShuffleMode.SMART) {
                                Text(
                                    text = "SMART",
                                    color = HiFiColors.AccentBitPerfect,
                                    fontSize = 7.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = btnBoxModifier((54f * ctrlScale).dp).clickable { controller.skipPrevious() },
                    contentAlignment = Alignment.Center
                ) {
                    NowPlayingTransportIcon(
                        slot = NpIconSlot.PREV,
                        iconPack = iconPack,
                        tint = Color.White,
                        size = ((if (iconPack == "pixel_retro") 28f else 34f) * ctrlScale).dp,
                        contentDescription = "Previous"
                    )
                }

                val isMinimalPlay = design.npPlayStyle == "minimal_icon"
                val isCirclePlay = design.npPlayStyle == "circle" || isSheetDrawer
                val isBlockPlay = design.npPlayStyle == "block"
                val resolvedCorner = when {
                    isBlockPlay -> KairoRadii.Control.coerceAtMost(4.dp)
                    isCirclePlay -> (34f * ctrlScale).dp
                    else -> playPillCorner
                }
                Box(
                    modifier = Modifier
                        .width(((if (isBlockPlay) 76f else if (isCirclePlay) 68f else if (isMinimalPlay) 68f else 82f) * ctrlScale).dp)
                        .height(((if (isCirclePlay) 68f else 58f) * ctrlScale).dp)
                        .clip(RoundedCornerShape(resolvedCorner))
                        .background(
                            when {
                                isMinimalPlay -> Color.Transparent
                                isSheetDrawer -> Color.White
                                isRemote || dsd.isActive || track != null -> HiFiColors.AccentNowPlaying
                                else -> HiFiColors.SurfaceElevated
                            }
                        )
                        .then(
                            if (isBlockPlay) {
                                Modifier.border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(resolvedCorner))
                            } else Modifier
                        )
                        .clickable(enabled = isRemote || dsd.isActive || track != null) { controller.togglePlayPause() },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlayingNow,
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(
                                initialScale = 0.78f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )) togetherWith (fadeOut(tween(120)) + scaleOut(targetScale = 0.78f))
                        },
                        label = "playPauseIcon"
                    ) { playing ->
                        NowPlayingTransportIcon(
                            slot = if (playing) NpIconSlot.PAUSE else NpIconSlot.PLAY,
                            iconPack = iconPack,
                            tint = when {
                                isSheetDrawer -> Color(0xFF0D0E11)
                                isMinimalPlay -> Color.White
                                else -> HiFiColors.AccentOnFill
                            },
                            size = (when {
                                iconPack == "pixel_retro" -> if (isMinimalPlay) 36f else 28f
                                isMinimalPlay -> 50f
                                else -> 36f
                            } * ctrlScale).dp,
                            contentDescription = if (playing) "Pause" else "Play"
                        )
                    }
                }

                Box(
                    modifier = btnBoxModifier((54f * ctrlScale).dp).clickable { controller.skipNext() },
                    contentAlignment = Alignment.Center
                ) {
                    NowPlayingTransportIcon(
                        slot = NpIconSlot.NEXT,
                        iconPack = iconPack,
                        tint = Color.White,
                        size = ((if (iconPack == "pixel_retro") 28f else 34f) * ctrlScale).dp,
                        contentDescription = "Next"
                    )
                }

                if (isLiveRadio) {
                    val activeRadio = uiState.activeRadioStation
                    val isRadioFavBtn = activeRadio != null && uiState.radioFavorites.any {
                        it.url == activeRadio.url || it.uuid == activeRadio.uuid
                    }
                    Box(
                        modifier = btnBoxModifier(46.dp).clickable(enabled = activeRadio != null) {
                            if (activeRadio != null) controller.toggleRadioFavorite(activeRadio)
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isRadioFavBtn) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Guardar emisora",
                            tint = if (isRadioFavBtn) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else if (!design.npShowShuffleRepeat) {
                    Spacer(modifier = Modifier.size(48.dp))
                } else {
                    Box(
                        modifier = btnBoxModifier(46.dp).clickable { controller.cycleRepeatMode() },
                        contentAlignment = Alignment.Center
                    ) {
                        NowPlayingTransportIcon(
                            slot = if (uiState.repeatMode == RepeatMode.ONE) NpIconSlot.REPEAT_ONE else NpIconSlot.REPEAT,
                            iconPack = iconPack,
                            tint = if (uiState.repeatMode == RepeatMode.OFF) {
                                Color.White.copy(alpha = 0.42f)
                            } else {
                                HiFiColors.AccentNowPlaying
                            },
                            size = if (iconPack == "pixel_retro") 20.dp else 22.dp,
                            contentDescription = "Repeat mode"
                        )
                    }
                }
            }
            }

            Spacer(modifier = Modifier.height(if (isSplitCapsule) 16.dp else 24.dp))

            // Barra inferior de utilidades
            if (isSplitCapsule) {
                val activeRadio = uiState.activeRadioStation
                val isRadioFavPill = isLiveRadio && activeRadio != null && uiState.radioFavorites.any {
                    it.url == activeRadio.url || it.uuid == activeRadio.uuid
                }
                val utilShape = if (design.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isLiveRadio) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .kairoMaterialSurface(shape = utilShape, baseColor = Color(0xFF22252E), borderColor = Color.White.copy(alpha = 0.12f), isControl = true)
                                .clickable(enabled = activeRadio != null) { controller.reconnectRadioStation() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reconectar", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .kairoMaterialSurface(
                                    shape = utilShape,
                                    baseColor = if (isRadioFavPill) HiFiColors.AccentNowPlaying.copy(alpha = 0.34f) else Color(0xFF22252E),
                                    accentTint = HiFiColors.AccentNowPlaying,
                                    borderColor = if (isRadioFavPill) HiFiColors.AccentNowPlaying.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                                    isControl = true
                                )
                                .clickable(enabled = activeRadio != null) {
                                    if (activeRadio != null) controller.toggleRadioFavorite(activeRadio)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (isRadioFavPill) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favorita",
                                tint = if (isRadioFavPill) HiFiColors.AccentNowPlaying else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .kairoMaterialSurface(
                                    shape = utilShape,
                                    baseColor = if (centerMode == NowPlayingCenterMode.LYRICS) Color(0xFF3A3E4A) else Color(0xFF22252E),
                                    borderColor = Color.White.copy(alpha = 0.12f),
                                    isControl = true
                                )
                                .clickable {
                                    centerMode = if (centerMode == NowPlayingCenterMode.LYRICS) NowPlayingCenterMode.ARTWORK else NowPlayingCenterMode.LYRICS
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            NowPlayingTransportIcon(slot = NpIconSlot.LYRICS, iconPack = iconPack, tint = Color.White, size = 20.dp, contentDescription = "Lyrics")
                        }
                    }

                    // Joined split-pill Shuffle | Repeat
                    if (!isLiveRadio && design.npShowShuffleRepeat) {
                        val spOuter = if (design.cornerRadiusDp <= 4f) KairoRadii.Control else 22.dp
                        val spInner = if (design.cornerRadiusDp <= 4f) 1.dp else 6.dp
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(50.dp)
                                    .height(44.dp)
                                    .kairoMaterialSurface(
                                        shape = RoundedCornerShape(topStart = spOuter, bottomStart = spOuter, topEnd = spInner, bottomEnd = spInner),
                                        baseColor = if (uiState.shuffleMode != ShuffleMode.OFF) Color(0xFF3A3E4A) else Color(0xFF22252E),
                                        borderColor = Color.White.copy(alpha = 0.12f),
                                        isControl = true
                                    )
                                    .clickable { controller.cycleShuffleMode() },
                                contentAlignment = Alignment.Center
                            ) {
                                NowPlayingTransportIcon(
                                    slot = if (uiState.shuffleMode == ShuffleMode.SMART) NpIconSlot.SHUFFLE_SMART else NpIconSlot.SHUFFLE,
                                    iconPack = iconPack,
                                    tint = if (uiState.shuffleMode == ShuffleMode.OFF) Color.White.copy(alpha = 0.72f) else HiFiColors.AccentNowPlaying,
                                    size = 19.dp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(50.dp)
                                    .height(44.dp)
                                    .kairoMaterialSurface(
                                        shape = RoundedCornerShape(topStart = spInner, bottomStart = spInner, topEnd = spOuter, bottomEnd = spOuter),
                                        baseColor = if (uiState.repeatMode != RepeatMode.OFF) Color(0xFF3A3E4A) else Color(0xFF22252E),
                                        borderColor = Color.White.copy(alpha = 0.12f),
                                        isControl = true
                                    )
                                    .clickable { controller.cycleRepeatMode() },
                                contentAlignment = Alignment.Center
                            ) {
                                NowPlayingTransportIcon(
                                    slot = if (uiState.repeatMode == RepeatMode.ONE) NpIconSlot.REPEAT_ONE else NpIconSlot.REPEAT,
                                    iconPack = iconPack,
                                    tint = if (uiState.repeatMode == RepeatMode.OFF) Color.White.copy(alpha = 0.72f) else HiFiColors.AccentNowPlaying,
                                    size = 19.dp
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .kairoMaterialSurface(shape = utilShape, baseColor = Color(0xFF22252E), borderColor = Color.White.copy(alpha = 0.12f), isControl = true)
                            .clickable { onOpenEq() },
                        contentAlignment = Alignment.Center
                    ) {
                        NowPlayingTransportIcon(
                            slot = NpIconSlot.EQ,
                            iconPack = iconPack,
                            tint = if (uiState.eqState.enabled) HiFiColors.AccentNowPlaying else Color.White,
                            size = 19.dp,
                            contentDescription = "64-bit EQ"
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .kairoMaterialSurface(
                                    shape = utilShape,
                                    baseColor = Color(0xFF22252E),
                                    accentTint = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                                    borderColor = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f),
                                    isControl = true
                                )
                                .clickable { onOpenConnect() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when {
                                    isRemote -> Icons.Rounded.Devices
                                    uiState.isDacConnected -> Icons.Rounded.Usb
                                    uiState.systemOutput.isBluetooth -> Icons.Rounded.BluetoothAudio
                                    else -> Icons.Rounded.Headphones
                                },
                                contentDescription = outputName,
                                tint = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect else Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .kairoMaterialSurface(
                                    shape = utilShape,
                                    baseColor = if (centerMode == NowPlayingCenterMode.QUEUE) HiFiColors.AccentNowPlaying.copy(alpha = 0.34f) else Color(0xFF22252E),
                                    borderColor = if (centerMode == NowPlayingCenterMode.QUEUE) HiFiColors.AccentNowPlaying.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.12f),
                                    isControl = true
                                )
                                .clickable {
                                    centerMode = if (centerMode == NowPlayingCenterMode.QUEUE) NowPlayingCenterMode.ARTWORK else NowPlayingCenterMode.QUEUE
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isLiveRadio) {
                                Icon(
                                    imageVector = Icons.Rounded.Radio,
                                    contentDescription = "Emisoras de radio",
                                    tint = if (centerMode == NowPlayingCenterMode.QUEUE) HiFiColors.AccentNowPlaying else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                NowPlayingTransportIcon(slot = NpIconSlot.QUEUE, iconPack = iconPack, tint = Color.White, size = 19.dp, contentDescription = "Queue")
                            }
                        }
                    }
                }
            } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (npPScale > 0f) {
                            val p = parallaxState.value
                            translationX = -p.x * 2.5.dp.toPx() * npPScale
                            translationY = -p.y * 1.2.dp.toPx() * npPScale
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    centerMode = if (centerMode == NowPlayingCenterMode.LYRICS) NowPlayingCenterMode.ARTWORK else NowPlayingCenterMode.LYRICS
                }) {
                    NowPlayingTransportIcon(
                        slot = NpIconSlot.LYRICS,
                        iconPack = iconPack,
                        tint = when {
                            centerMode == NowPlayingCenterMode.LYRICS -> Color.White
                            uiState.currentLyrics != null || (isRemote && !snap?.lyrics.isNullOrEmpty()) -> Color.White.copy(alpha = 0.85f)
                            else -> Color.White.copy(alpha = 0.42f)
                        },
                        size = 22.dp,
                        contentDescription = "Lyrics"
                    )
                }

                // Output / HiFi Connect pill
                val outPillShape = if (design.cornerRadiusDp <= 4f) RoundedCornerShape(KairoRadii.Control) else CircleShape
                Row(
                    modifier = Modifier
                        .kairoMaterialSurface(
                            shape = outPillShape,
                            baseColor = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect.copy(alpha = 0.24f) else Color(0xFF1A1C22),
                            accentTint = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                            borderColor = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f),
                            isControl = true
                        )
                        .clickable { onOpenConnect() }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            isRemote -> Icons.Rounded.Devices
                            uiState.isDacConnected -> Icons.Rounded.Usb
                            uiState.systemOutput.isBluetooth -> Icons.Rounded.BluetoothAudio
                            else -> Icons.Rounded.Headphones
                        },
                        contentDescription = null,
                        tint = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = outputName,
                        color = if (isRemote || uiState.isDacConnected) HiFiColors.AccentBitPerfect else HiFiColors.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = { controller.openVolumeOverlay() }) {
                    NowPlayingTransportIcon(
                        slot = if (uiState.volumeMuted || uiState.volumePercent == 0) NpIconSlot.VOLUME_OFF else NpIconSlot.VOLUME_ON,
                        iconPack = iconPack,
                        tint = if (uiState.volumeMuted) HiFiColors.AccentError else Color.White.copy(alpha = 0.72f),
                        size = 21.dp,
                        contentDescription = "Volume"
                    )
                }

                IconButton(onClick = onOpenEq) {
                    NowPlayingTransportIcon(
                        slot = NpIconSlot.EQ,
                        iconPack = iconPack,
                        tint = if (uiState.eqState.enabled) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.65f),
                        size = 22.dp,
                        contentDescription = "64-bit EQ"
                    )
                }

                IconButton(onClick = {
                    centerMode = if (centerMode == NowPlayingCenterMode.QUEUE) NowPlayingCenterMode.ARTWORK else NowPlayingCenterMode.QUEUE
                }) {
                    if (isLiveRadio) {
                        Icon(
                            imageVector = Icons.Rounded.Radio,
                            contentDescription = "Emisoras de radio",
                            tint = if (centerMode == NowPlayingCenterMode.QUEUE) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        NowPlayingTransportIcon(
                            slot = NpIconSlot.QUEUE,
                            iconPack = iconPack,
                            tint = if (centerMode == NowPlayingCenterMode.QUEUE) Color.White else Color.White.copy(alpha = 0.72f),
                            size = 22.dp,
                            contentDescription = "Up Next Queue"
                        )
                    }
                }
            }
            }

            if (isSheetDrawer) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .kairoMaterialSurface(
                            shape = RoundedCornerShape(KairoRadii.Card.coerceAtLeast(6.dp)),
                            baseColor = bgTop.copy(alpha = 0.65f),
                            accentTint = HiFiColors.AccentNowPlaying,
                            borderColor = Color.White.copy(alpha = 0.16f)
                        )
                        .clickable { centerMode = if (isLiveRadio) NowPlayingCenterMode.QUEUE else NowPlayingCenterMode.LYRICS }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Letras",
                            color = Color.White,
                            fontFamily = KairoActiveFont,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (uiState.currentLyrics != null) "Toca para ver letras sincronizadas" else "Toca para abrir o buscar letras",
                            color = Color.White.copy(alpha = 0.70f),
                            fontSize = 11.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Tracklist del SACD ISO si está activo (nunca durante Radio en vivo o modo remoto)
            val sacdAlbum = uiState.sacdAlbum
            if (!isLiveRadio && !isRemote && sacdAlbum != null && sacdAlbum.tracks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "SACD DISC · ${sacdAlbum.albumTitle}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = HiFiColors.AccentDsd
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f), thickness = 0.5.dp)
                        Spacer(modifier = Modifier.height(6.dp))
                        sacdAlbum.tracks.forEach { trk ->
                            val active = trk.index == sacdAlbum.activeTrackIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { controller.selectSacdTrack(trk.index) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = String.format("%02d", trk.number),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = if (active) HiFiColors.AccentNowPlaying else Color.White.copy(alpha = 0.5f)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = trk.title,
                                    fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatDurationSeconds(trk.durationSeconds),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }
            }

            if (isWideTablet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(0.46f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        renderCenterStage(NowPlayingCenterMode.ARTWORK)
                        renderControls()
                    }
                    Column(
                        modifier = Modifier.weight(0.54f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val rightMode = when {
                            isLiveRadio -> NowPlayingCenterMode.QUEUE
                            centerMode == NowPlayingCenterMode.QUEUE -> NowPlayingCenterMode.QUEUE
                            else -> NowPlayingCenterMode.LYRICS
                        }
                        if (!isLiveRadio) {
                            Row(
                                modifier = Modifier
                                    .padding(bottom = 12.dp)
                                    .kairoMaterialSurface(
                                        shape = RoundedCornerShape(KairoRadii.Control.coerceAtLeast(6.dp)),
                                        baseColor = Color(0xFF1A1C22),
                                        borderColor = Color.White.copy(alpha = 0.14f),
                                        isControl = true
                                    )
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    NowPlayingCenterMode.LYRICS to AppI18n.tr("np_lyrics"),
                                    NowPlayingCenterMode.QUEUE to AppI18n.tr("tab_queue")
                                ).forEach { (m, label) ->
                                    val active = rightMode == m
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (active) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                                            .clickable { centerMode = m }
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (active) Color.White else Color.White.copy(alpha = 0.62f),
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                        renderCenterStage(rightMode)
                    }
                }
            } else {
                AnimatedContent(
                    targetState = centerMode,
                    transitionSpec = {
                        (fadeIn(tween(280)) + scaleIn(
                            initialScale = 0.94f,
                            animationSpec = spring(
                                dampingRatio = 0.86f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )) togetherWith (fadeOut(tween(200)) + scaleOut(
                            targetScale = 0.96f,
                            animationSpec = tween(180)
                        ))
                    },
                    label = "centerStageMode"
                ) { mode ->
                    renderCenterStage(mode)
                }
                renderControls()
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppleMusicLyricsPanel(
    uiState: PlayerUiState,
    currentPosMs: Long,
    onSeekMs: (Long) -> Unit,
    onFetchOnlineLyrics: () -> Unit,
    onOpenManualSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lyrics = remember(uiState.isControllingRemote, uiState.remoteSnapshot?.lyrics, uiState.currentLyrics) {
        if (uiState.isControllingRemote) {
            val snap = uiState.remoteSnapshot
            val rLines = snap?.lyrics.orEmpty()
            if (rLines.isEmpty()) null
            else TrackLyrics(
                isSynced = snap?.lyricsSynced == true,
                sourceLabel = "HiFi Connect",
                lines = rLines.map { LyricLine(if (snap?.lyricsSynced == true) it.timestampMs else null, it.text) }
            )
        } else {
            uiState.currentLyrics
        }
    }
    val listState = rememberLazyListState()

    val isPlayingNow = if (uiState.isControllingRemote) {
        uiState.remoteSnapshot?.isPlaying == true
    } else {
        uiState.dsdStatus.isPlaying
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val syncPrefs = remember(ctx) { ctx.getSharedPreferences("hifi_dac_ui", android.content.Context.MODE_PRIVATE) }
    val trackKey = uiState.currentTrack?.id ?: uiState.remoteSnapshot?.trackId ?: ""
    var lyricOffsetMs by remember(trackKey, uiState.currentLyrics) {
        mutableLongStateOf(if (trackKey.isNotEmpty()) syncPrefs.getLong("lyric_off_$trackKey", 0L) else 0L)
    }
    DisposableEffect(syncPrefs, trackKey) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "lyric_off_$trackKey") {
                lyricOffsetMs = syncPrefs.getLong(key, 0L)
            }
        }
        syncPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { syncPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val latestPosMs by rememberUpdatedState(currentPosMs)
    var anchorPosMs by remember { mutableLongStateOf(currentPosMs) }
    var anchorWallMs by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    var livePosMs by remember { mutableLongStateOf(currentPosMs) }

    LaunchedEffect(currentPosMs, isPlayingNow) {
        anchorPosMs = currentPosMs
        anchorWallMs = android.os.SystemClock.elapsedRealtime()
        livePosMs = currentPosMs
    }
    val lyricsLifecycle = LocalLifecycleOwner.current
    LaunchedEffect(isPlayingNow, lyrics?.isSynced, lyricsLifecycle) {
        if (isPlayingNow && lyrics?.isSynced == true) {
            lyricsLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    withFrameMillis { }
                    val elapsed = (android.os.SystemClock.elapsedRealtime() - anchorWallMs).coerceIn(0L, 1200L)
                    livePosMs = anchorPosMs + elapsed
                }
            }
        } else {
            livePosMs = latestPosMs
        }
    }

    val timeline = remember(lyrics) {
        if (lyrics == null) emptyList()
        else if (!lyrics.isSynced) lyrics.lines.map { LyricTimelineItem(it.timeMs, null, it.text, false) }
        else {
            val out = mutableListOf<LyricTimelineItem>()
            val raw = lyrics.lines
            val rates = mutableListOf<Float>()
            for (i in 0 until raw.lastIndex) {
                val txt = raw[i].text.trim()
                if (txt.isEmpty() || Regex("^[•.\\s♪♫\\-~]+$").matches(txt)) continue
                val g = (raw[i + 1].timeMs ?: 0L) - (raw[i].timeMs ?: 0L)
                if (g in 500L..8500L) {
                    val syls = txt.split(Regex("\\s+")).sumOf { countSyllables(it).toDouble() }.toFloat().coerceAtLeast(1f)
                    rates.add(g / syls)
                }
            }
            rates.sort()
            val songMsPerSyl = if (rates.isNotEmpty()) rates[rates.size / 2].coerceIn(115f, 440f) else 220f

            val firstNonEmpty = raw.firstOrNull { it.text.trim().isNotEmpty() }
            val firstT = firstNonEmpty?.timeMs ?: 0L
            if (firstT > 3200L) {
                out.add(LyricTimelineItem(0L, firstT, "•••", true))
            }
            for (i in raw.indices) {
                val cur = raw[i]
                val curT = cur.timeMs ?: 0L
                val nextT = raw.getOrNull(i + 1)?.timeMs ?: (curT + 4800L)
                val clean = cur.text.trim()
                val isEmptyMarker = clean.isEmpty() ||
                    Regex("^[•.\\s♪♫\\-~]+$").matches(clean) ||
                    Regex("^\\[?instrumental\\]?$", RegexOption.IGNORE_CASE).matches(clean)
                if (isEmptyMarker) {
                    if (nextT - curT >= 2000L && out.lastOrNull()?.isBreak != true) {
                        out.add(LyricTimelineItem(curT, nextT, "•••", true))
                    }
                    continue
                }
                val gap = (nextT - curT).coerceAtLeast(350L)
                val lineSyls = clean.split(Regex("\\s+")).sumOf { countSyllables(it).toDouble() }.toFloat().coerceAtLeast(1f)
                val expectedSing = (lineSyls * songMsPerSyl * 1.18f + 260f).toLong().coerceIn(700L, 7200L)
                val hasBreakAfter = i + 1 < raw.size && gap >= expectedSing + 3100L
                val lineEnd = if (hasBreakAfter) curT + expectedSing else curT + (gap * 0.94f).toLong()
                out.add(LyricTimelineItem(curT, lineEnd, cur.text, false, buildWordTimings(cur.text, curT, lineEnd)))
                if (hasBreakAfter) {
                    out.add(LyricTimelineItem(curT + expectedSing, nextT, "•••", true))
                }
            }
            out
        }
    }

    val effPosMs = livePosMs + lyricOffsetMs
    val activeIndex = remember(timeline, lyrics, effPosMs) {
        if (lyrics == null || !lyrics.isSynced) -1
        else timeline.indexOfLast { (it.timeMs ?: Long.MAX_VALUE) <= effPosMs + 140L }
    }

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            val vpH = listState.layoutInfo.viewportSize.height
            val centerOffset = if (vpH > 0) -(vpH * 0.28f).toInt() else -240
            listState.animateScrollToItem(index = activeIndex, scrollOffset = centerOffset)
        }
    }

    Box(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        if (lyrics == null || lyrics.lines.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = AppI18n.tr("lyrics_unavailable"),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = AppI18n.tr("lyrics_unavailable_sub"),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                if (uiState.isFetchingLyrics) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Button(
                        onClick = onFetchOnlineLyrics,
                        enabled = uiState.currentTrack != null,
                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Outlined.CloudDownload, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = AppI18n.tr("lyrics_download_lrclib"),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onOpenManualSearch, enabled = uiState.currentTrack != null) {
                        Text(
                            text = AppI18n.tr("lyrics_search_manual"),
                            color = Color.White.copy(alpha = 0.78f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }
                if (!uiState.lyricsStatusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.lyricsStatusMessage,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!lyrics.isSynced) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppI18n.trf("lyrics_unsynced", lyrics.sourceLabel),
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (uiState.isFetchingLyrics) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            OutlinedButton(
                                onClick = onFetchOnlineLyrics,
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.35f)),
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Text(
                                    text = AppI18n.tr("lyrics_try_synced"),
                                    color = Color.White,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 10.dp, end = 14.dp, top = 56.dp, bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.12f to Color.Black,
                                    0.88f to Color.Black,
                                    1f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    itemsIndexed(
                        items = timeline,
                        key = { idx, line -> "${idx}_${line.timeMs}_${line.isBreak}" }
                    ) { idx, line ->
                        val isCurrent = idx == activeIndex
                        val distance = if (!lyrics.isSynced || activeIndex < 0) 0 else kotlin.math.abs(idx - activeIndex)
                        val staggerMs = if (isCurrent) 0 else (distance * 48).coerceAtMost(240)

                        val lineBlur by animateDpAsState(
                            targetValue = when {
                                !lyrics.isSynced || activeIndex < 0 -> 0.dp
                                distance == 0 -> 0.dp
                                idx < activeIndex -> 1.2.dp
                                distance == 1 -> 0.9.dp
                                else -> 2.0.dp
                            },
                            animationSpec = tween(durationMillis = 420, delayMillis = staggerMs),
                            label = "lyricBlur"
                        )
                        val lineScale by animateFloatAsState(
                            targetValue = when {
                                !lyrics.isSynced || activeIndex < 0 -> 1.0f
                                isCurrent -> 1.0f
                                distance == 1 -> 0.965f
                                else -> 0.94f
                            },
                            animationSpec = tween(durationMillis = 520, delayMillis = staggerMs, easing = FastOutSlowInEasing),
                            label = "lyricScale"
                        )
                        val lineAlpha by animateFloatAsState(
                            targetValue = when {
                                !lyrics.isSynced -> 0.90f
                                isCurrent -> 1.0f
                                idx < activeIndex -> 0.30f
                                distance == 1 -> 0.62f
                                else -> 0.30f
                            },
                            animationSpec = tween(durationMillis = 460, delayMillis = staggerMs, easing = FastOutSlowInEasing),
                            label = "lyricAlpha"
                        )
                        val lineOffsetY by animateFloatAsState(
                            targetValue = when {
                                !lyrics.isSynced || activeIndex < 0 -> 0f
                                isCurrent -> -4f
                                idx < activeIndex -> -10f
                                distance == 1 -> 6f
                                else -> 16f
                            },
                            animationSpec = tween(durationMillis = 520, delayMillis = staggerMs, easing = FastOutSlowInEasing),
                            label = "lyricOffset"
                        )

                        if (line.isBreak) {
                            val t0 = line.timeMs ?: 0L
                            val t1 = line.endMs ?: (t0 + 4000L)
                            val span = (t1 - t0).coerceAtLeast(1000L)
                            val prog = if (isCurrent) ((livePosMs + 140L - t0).toFloat() / span.toFloat()).coerceIn(0f, 1f) else 0f
                            val breathe = if (isCurrent) 1.03f + 0.03f * kotlin.math.sin((livePosMs / 240.0).toFloat()) else 0.90f
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color.White.copy(alpha = if (isCurrent) 0.14f else 0.05f))
                                    .clickable(enabled = line.timeMs != null) {
                                        line.timeMs?.let { onSeekMs(it) }
                                    }
                                    .graphicsLayer {
                                        scaleX = breathe
                                        scaleY = breathe
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        alpha = if (isCurrent) 1f else 0.25f
                                        translationY = lineOffsetY
                                    }
                                    .padding(horizontal = 18.dp, vertical = 12.dp)
                            ) {
                                repeat(3) { di ->
                                    val segStart = di / 3f
                                    val segEnd = (di + 1f) / 3f
                                    val localP = if (isCurrent) ((prog - segStart) / (segEnd - segStart)).coerceIn(0f, 1f) else 0f
                                    val bounce = if (localP > 0f && localP < 1f) kotlin.math.sin(localP * kotlin.math.PI.toFloat()) else 0f
                                    val dotScale = 0.78f + 0.30f * localP + 0.22f * bounce
                                    val dotAlpha = 0.24f + 0.76f * localP
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .graphicsLayer {
                                                scaleX = dotScale
                                                scaleY = dotScale
                                                translationY = -4f * bounce
                                                alpha = dotAlpha
                                            }
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                }
                            }
                        } else if (isCurrent && lyrics.isSynced && line.words.isNotEmpty() && uiState.lyricsStyle != "basic") {
                            val curClock = effPosMs + 140L
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = line.timeMs != null) {
                                        line.timeMs?.let { onSeekMs(it) }
                                    }
                                    .padding(top = 8.dp, bottom = 4.dp, end = 8.dp)
                                    .graphicsLayer {
                                        scaleX = lineScale
                                        scaleY = lineScale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        alpha = lineAlpha
                                        translationY = lineOffsetY
                                    }
                            ) {
                                line.words.forEach { seg ->
                                    val wp = ((curClock - seg.t0).toFloat() / (seg.t1 - seg.t0).coerceAtLeast(60L).toFloat()).coerceIn(0f, 1f)
                                    val arc = if (wp > 0f && wp < 1f) kotlin.math.sin(wp * kotlin.math.PI.toFloat()) else 0f
                                    val wScale = 1f + 0.062f * arc + (if (wp >= 1f) 0.01f else 0f)
                                    val dimWhite = Color.White.copy(alpha = 0.34f)
                                    val wordBrush = when {
                                        wp <= 0f -> Brush.horizontalGradient(listOf(dimWhite, dimWhite))
                                        wp >= 1f -> Brush.horizontalGradient(listOf(Color.White, Color.White))
                                        else -> {
                                            val s1 = wp.coerceIn(0.001f, 0.998f)
                                            val s2 = (wp + 0.18f).coerceIn(s1 + 0.001f, 1f)
                                            Brush.horizontalGradient(
                                                0f to Color.White,
                                                s1 to Color.White,
                                                s2 to dimWhite,
                                                1f to dimWhite
                                            )
                                        }
                                    }
                                    Text(
                                        text = seg.text,
                                        fontSize = 20.sp,
                                        lineHeight = 28.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = androidx.compose.ui.text.TextStyle(
                                            brush = wordBrush,
                                            shadow = if (wp > 0.05f) Shadow(
                                                color = Color.White.copy(alpha = (0.62f * arc + 0.24f * wp).coerceIn(0f, 0.80f)),
                                                blurRadius = 14f * arc + 4f * wp
                                            ) else null
                                        ),
                                        modifier = Modifier.graphicsLayer {
                                            scaleX = wScale
                                            scaleY = wScale
                                            translationY = (-2.2f * arc - 0.4f * wp) * density
                                        }
                                    )
                                }
                            }
                        } else {
                            val plainText = if (line.words.isNotEmpty()) line.words.joinToString(" ") { it.text } else line.text
                            Text(
                                text = plainText,
                                fontSize = 20.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = line.timeMs != null) {
                                        line.timeMs?.let { onSeekMs(it) }
                                    }
                                    .graphicsLayer {
                                        scaleX = lineScale
                                        scaleY = lineScale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            lineAlpha
                                        } else {
                                            (lineAlpha * 0.85f).coerceIn(0.18f, 1f)
                                        }
                                        translationY = lineOffsetY
                                    }
                                    .then(
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            Modifier.blur(radius = lineBlur, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsSearchDialog(
    initialQuery: String,
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectCandidate: (com.hifi.dacplayer.library.LrclibCandidate) -> Unit,
    onClearSaved: () -> Unit
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            onSearch(initialQuery)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HiFiColors.SurfaceElevated,
        title = {
            Text(
                text = AppI18n.tr("lyrics_search_title"),
                color = HiFiColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val dlgCtx = androidx.compose.ui.platform.LocalContext.current
                val dlgPrefs = remember(dlgCtx) { dlgCtx.getSharedPreferences("hifi_dac_ui", android.content.Context.MODE_PRIVATE) }
                val dlgTrackKey = uiState.currentTrack?.id ?: uiState.remoteSnapshot?.trackId ?: ""
                var dlgOffsetMs by remember(dlgTrackKey) {
                    mutableLongStateOf(if (dlgTrackKey.isNotEmpty()) dlgPrefs.getLong("lyric_off_$dlgTrackKey", 0L) else 0L)
                }
                val saveDlgOff = { next: Long ->
                    dlgOffsetMs = next
                    if (dlgTrackKey.isNotEmpty()) dlgPrefs.edit().putLong("lyric_off_$dlgTrackKey", next).apply()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(AppI18n.tr("lyrics_sync_offset"), color = HiFiColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "-0.5s" to { saveDlgOff(dlgOffsetMs - 500L) },
                            "${if (dlgOffsetMs > 0) "+" else ""}${String.format("%.1f", dlgOffsetMs / 1000f)}s" to { saveDlgOff(0L) },
                            "+0.5s" to { saveDlgOff(dlgOffsetMs + 500L) }
                        ).forEach { (lbl, act) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF15171C))
                                    .border(1.dp, Color(0xFF2A2E38), RoundedCornerShape(4.dp))
                                    .clickable { act() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(lbl, color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(AppI18n.tr("lyrics_search_hint"), color = HiFiColors.TextMuted, fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HiFiColors.AccentNowPlaying,
                            unfocusedBorderColor = HiFiColors.BorderSubtle,
                            focusedTextColor = HiFiColors.TextPrimary,
                            unfocusedTextColor = HiFiColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSearch(query) },
                        colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                    ) {
                        Text(AppI18n.tr("common_go"), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }

                if (uiState.isSearchingLyricsCandidates) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = HiFiColors.AccentNowPlaying, modifier = Modifier.size(26.dp))
                    }
                } else if (uiState.lyricsCandidates.isEmpty()) {
                    Text(
                        text = AppI18n.tr("lyrics_no_results"),
                        color = HiFiColors.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(250.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(uiState.lyricsCandidates, key = { idx, c -> "${c.id}_$idx" }) { _, cand ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(HiFiColors.Surface)
                                    .clickable { onSelectCandidate(cand) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cand.trackName.ifBlank { "Untitled" },
                                        color = HiFiColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${cand.artistName} · ${formatDurationSeconds(cand.durationSec.toDouble())}",
                                        color = HiFiColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (cand.isSynced) HiFiColors.AccentBitPerfect.copy(alpha = 0.16f)
                                            else Color.White.copy(alpha = 0.08f)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (cand.isSynced) "SYNCED" else "PLAIN",
                                        color = if (cand.isSynced) HiFiColors.AccentBitPerfect else HiFiColors.TextMuted,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClearSaved) {
                Text(AppI18n.tr("lyrics_clear_saved"), color = HiFiColors.AccentError, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(AppI18n.tr("common_close"), color = HiFiColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        }
    )
}

@Composable
private fun AmbientWaveformLayer(
    controller: PlayerController,
    isPlaying: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier
) {
    val targetBins = remember { FloatArray(64) }
    val smoothBins = remember { FloatArray(64) }
    var hasLiveSignal by remember { mutableStateOf(false) }
    var frameTick by remember { mutableFloatStateOf(0f) }

    val activeAmp by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.14f,
        animationSpec = tween(450),
        label = "waveAmp"
    )

    // Realzar los colores de la portada para que brillen detrás de la canción igual que en PC
    val glow1 = remember(primaryColor) {
        val maxC = maxOf(primaryColor.red, primaryColor.green, primaryColor.blue, 0.01f)
        val boost = (0.92f / maxC).coerceIn(1.1f, 2.2f)
        Color(
            red = (primaryColor.red * boost).coerceIn(0.15f, 1f),
            green = (primaryColor.green * boost).coerceIn(0.12f, 1f),
            blue = (primaryColor.blue * boost).coerceIn(0.18f, 1f),
            alpha = 1f
        )
    }
    val glow2 = remember(secondaryColor) {
        val maxC = maxOf(secondaryColor.red, secondaryColor.green, secondaryColor.blue, 0.01f)
        val boost = (0.88f / maxC).coerceIn(1.1f, 2.2f)
        Color(
            red = (secondaryColor.red * boost).coerceIn(0.14f, 1f),
            green = (secondaryColor.green * boost).coerceIn(0.12f, 1f),
            blue = (secondaryColor.blue * boost).coerceIn(0.20f, 1f),
            alpha = 1f
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val fillPath = remember { Path() }
    val linePath = remember { Path() }
    val magBuf = remember { FloatArray(64) }
    val signedBuf = remember { FloatArray(64) }
    val envLut = remember { FloatArray(64) { i -> kotlin.math.sin((i.toFloat() / 63f) * Math.PI).toFloat() } }

    val ribbonBrush1 = remember(glow1, glow2) {
        Brush.horizontalGradient(listOf(Color.Transparent, glow1.copy(alpha = 0.42f), glow2.copy(alpha = 0.525f), glow1.copy(alpha = 0.42f), Color.Transparent))
    }
    val ribbonBrush2 = remember(glow1, glow2) {
        Brush.horizontalGradient(listOf(Color.Transparent, glow1.copy(alpha = 0.48f), glow2.copy(alpha = 0.60f), glow1.copy(alpha = 0.48f), Color.Transparent))
    }
    val ribbonBrush3 = remember(glow1, glow2) {
        Brush.horizontalGradient(listOf(Color.Transparent, glow1.copy(alpha = 0.38f), glow2.copy(alpha = 0.475f), glow1.copy(alpha = 0.38f), Color.Transparent))
    }

    LaunchedEffect(isPlaying, lifecycleOwner) {
        if (!isPlaying) {
            targetBins.fill(0f)
            hasLiveSignal = false
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                hasLiveSignal = controller.sampleLiveWaveform(targetBins)
                kotlinx.coroutines.delay(55L)
            }
        }
    }

    LaunchedEffect(isPlaying, lifecycleOwner) {
        if (!isPlaying) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                kotlinx.coroutines.delay(33L) // ~30 FPS suave, pausado en segundo plano
                for (i in 0 until 64) {
                    smoothBins[i] += (targetBins[i] - smoothBins[i]) * 0.30f
                }
                frameTick += 0.095f
                if (frameTick > 628.318f) frameTick -= 628.318f
            }
        }
    }

    val supportsNativeBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Canvas(
        modifier = modifier.then(
            if (supportsNativeBlur) {
                Modifier.blur(14.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            } else {
                Modifier
            }
        )
    ) {
        val w = size.width
        val h = size.height
        val pts = 64
        val invPts = 1f / (pts - 1)
        val phase = frameTick
        val strokePx = 3.5.dp.toPx()

        fun drawRibbon(centerY: Float, ampH: Float, bandPhase: Float, brush: Brush, alphaStroke: Float) {
            fillPath.rewind()
            linePath.rewind()
            for (i in 0 until pts) {
                val frac = i * invPts
                val env = envLut[i]
                val mag: Float
                val signed: Float
                if (hasLiveSignal) {
                    val live = smoothBins[i] * 1.65f * activeAmp * env
                    mag = kotlin.math.abs(live).coerceIn(0.008f, 1.15f)
                    signed = live
                } else {
                    val organic = (kotlin.math.sin(frac * 11.0 + phase + bandPhase) * 0.45 +
                        kotlin.math.sin(frac * 23.0 - phase * 1.65 + bandPhase) * 0.35 +
                        kotlin.math.cos(frac * 5.5 + phase * 0.85) * 0.28).toFloat()
                    val v = organic * 0.55f
                    mag = ((kotlin.math.abs(v) + 0.04f) * activeAmp * env).coerceIn(0.01f, 1.0f)
                    signed = v * activeAmp * env
                }
                magBuf[i] = mag
                signedBuf[i] = signed
                val x = frac * w
                val yTop = centerY - mag * ampH
                val yLine = centerY + signed * ampH * 0.85f
                if (i == 0) {
                    fillPath.moveTo(x, yTop)
                    linePath.moveTo(x, yLine)
                } else {
                    fillPath.lineTo(x, yTop)
                    linePath.lineTo(x, yLine)
                }
            }
            for (i in pts - 1 downTo 0) {
                fillPath.lineTo((i * invPts) * w, centerY + magBuf[i] * ampH)
            }
            fillPath.close()

            drawPath(path = fillPath, brush = brush)
            if (!supportsNativeBlur) {
                // Halo suave de 2 pasadas en Android 8–11 donde Modifier.blur no aplica
                drawPath(
                    path = linePath,
                    color = glow1.copy(alpha = (alphaStroke * 0.22f).coerceIn(0f, 1f)),
                    style = Stroke(width = strokePx * 3.8f)
                )
                drawPath(
                    path = linePath,
                    color = glow2.copy(alpha = (alphaStroke * 0.42f).coerceIn(0f, 1f)),
                    style = Stroke(width = strokePx * 2.0f)
                )
            }
            drawPath(
                path = linePath,
                color = glow1.copy(alpha = alphaStroke),
                style = Stroke(width = strokePx)
            )
        }

        // 3 bandas bien repartidas verticalmente en la pantalla del teléfono (arriba, centro y controles)
        drawRibbon(h * 0.24f, h * 0.14f, 0.0f, ribbonBrush1, 0.30f)
        drawRibbon(h * 0.48f, h * 0.18f, 1.5f, ribbonBrush2, 0.36f)
        drawRibbon(h * 0.74f, h * 0.13f, 3.1f, ribbonBrush3, 0.28f)
    }
}
