package com.hifi.dacplayer.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.hifi.dacplayer.nativeaudio.DsdPlaybackStatus
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import com.hifi.dacplayer.util.DiagnosticLog
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Información del dispositivo de salida del sistema (Bluetooth, audífonos, altavoz).
 */
data class SystemOutputInfo(
    val isBluetooth: Boolean,
    val badge: String,
    val deviceName: String
)

/**
 * Resultado de sondear soporte híbrido bit-perfect en Android 14+ (API 34+).
 */
data class Api34BitPerfectProbe(
    val supported: Boolean = false,
    val detail: String = "No disponible",
    val device: AudioDeviceInfo? = null,
    val mixerAttributes: AudioMixerAttributes? = null
)

/**
 * ════════════════════════════════════════════════════════════════════════════
 * SystemAudioPlayer — Reproductor nativo AudioTrack + EQ C++20 ZDF SVF 64-bit
 * ════════════════════════════════════════════════════════════════════════════
 *
 * - Para archivos locales: decodifica con MediaExtractor + MediaCodec hacia
 *   PCM float32, aplica el mismo EQ paramétrico 64-bit ZDF SVF nativo
 *   (sin DynamicsProcessing), genera el waveform interno de 64 bins
 *   (CERO permiso RECORD_AUDIO, CERO Visualizer) y entrega a AudioTrack.
 * - Para DSD/DFF/SACD ISO: decodificación nativa DSD->PCM float32 + EQ 64-bit.
 * - Para streams remotos HTTP/HTTPS LAN: fallback a MediaPlayer sin Visualizer.
 * - Android 14+ (API 34+): modo híbrido opt-in MIXER_BEHAVIOR_BIT_PERFECT.
 */
class SystemAudioPlayer(private val context: Context) {

    companion object {
        private const val TAG = "SystemAudioPlayer"
    }

    private val playerLock = Any()

    private var mediaPlayer: MediaPlayer? = null
    private var exoThread: HandlerThread? = null
    private var exoHandler: Handler? = null
    @Volatile private var exoPlayer: ExoPlayer? = null
    @Volatile private var exoActive: Boolean = false
    @Volatile private var exoState: String = "IDLE"
    @Volatile private var exoLastError: String? = null
    private var flacAudioTrack: AudioTrack? = null
    private var flacHandle: Long = 0L
    private var flacThread: Thread? = null
    private val flacRunning = AtomicBoolean(false)
    private val flacSeekTargetMs = AtomicLong(-1L)
    @Volatile private var flacPositionSeconds: Double = 0.0

    private var pcmAudioTrack: AudioTrack? = null
    private var pcmThread: Thread? = null
    private val pcmRunning = AtomicBoolean(false)
    private val pcmSeekTargetMs = AtomicLong(-1L)
    @Volatile private var pcmPositionSeconds: Double = 0.0
    @Volatile private var negotiatedSampleRate: Int = 0
    @Volatile private var negotiatedEncoding: Int = 0

    private var dsdAudioTrack: AudioTrack? = null
    private var dsdHandle: Long = 0L
    private var dsdThread: Thread? = null
    private val dsdRunning = AtomicBoolean(false)
    @Volatile private var dsdPositionSeconds: Double = 0.0
    @Volatile private var dsdSourceRateHz: Int = 0

    private val liveWaveform = FloatArray(64)
    private var currentEqState: EqState = EqState()
    private var currentContainer: String = "PCM"
    private var currentSampleRate: Int = 0
    private var currentChannels: Int = 2
    private var currentBitsPerSample: Int = 16
    private var durationSeconds: Double = 0.0
    @Volatile private var isPausedState: Boolean = false
    @Volatile private var isEndedState: Boolean = false

    @Volatile private var hybridUsbApi34Enabled: Boolean = false
    private var activeApi34Device: AudioDeviceInfo? = null
    private var activeApi34Attrs: AudioAttributes? = null

    private data class ResilientTrackResult(
        val track: AudioTrack,
        val actualRate: Int,
        val is16Bit: Boolean,
        val isBluetooth: Boolean
    )

    fun getLastError(): String? = exoLastError

    private fun ensureExoHandler(): Handler {
        val existing = exoHandler
        if (existing != null && exoThread?.isAlive == true) return existing
        val t = HandlerThread("KairoRadioExo").apply { start() }
        val h = Handler(t.looper)
        exoThread = t
        exoHandler = h
        return h
    }

    private fun runOnExoThreadSync(timeoutMs: Long = 5000L, block: () -> Unit) {
        val h = exoHandler ?: return
        if (Thread.currentThread() === exoThread) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        h.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    val isActive: Boolean
        get() = synchronized(playerLock) {
            exoActive || ((mediaPlayer != null || flacAudioTrack != null || pcmAudioTrack != null || dsdAudioTrack != null) && !isEndedState)
        }

    fun setHybridUsbApi34Enabled(enabled: Boolean) {
        synchronized(playerLock) {
            hybridUsbApi34Enabled = enabled
            if (!enabled) {
                clearApi34BitPerfectLocked()
            } else if (currentSampleRate > 0) {
                tryApplyApi34BitPerfectLocked(currentSampleRate, currentChannels)
            }
        }
    }

    fun probeApi34BitPerfectUsb(): Api34BitPerfectProbe {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return Api34BitPerfectProbe(
                supported = false,
                detail = "Requiere Android 14+ (API 34)"
            )
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Api34BitPerfectProbe(false, "AudioManager no disponible")
        val usbDevice = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { d ->
            d.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        } ?: return Api34BitPerfectProbe(
            supported = false,
            detail = "Conecta un DAC USB para comprobar soporte bit-perfect API 34+"
        )

        return try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val list = am.getSupportedMixerAttributes(usbDevice)
            val bp = list.firstOrNull {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            }
            if (bp != null) {
                val fmt = bp.format
                Api34BitPerfectProbe(
                    supported = true,
                    detail = "Soportado en ${usbDevice.productName}: ${fmt.sampleRate} Hz · ${fmt.channelCount}ch",
                    device = usbDevice,
                    mixerAttributes = bp
                )
            } else {
                Api34BitPerfectProbe(
                    supported = false,
                    detail = "El fabricante/ROM no expone MIXER_BEHAVIOR_BIT_PERFECT para ${usbDevice.productName} (usa usbdevfs nativo)",
                    device = usbDevice
                )
            }
        } catch (e: Exception) {
            Api34BitPerfectProbe(false, "Error consultando AudioMixerAttributes: ${e.message}")
        }
    }

    private fun tryApplyApi34BitPerfectLocked(sampleRate: Int, channels: Int) {
        if (!hybridUsbApi34Enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val probe = probeApi34BitPerfectUsb()
        val dev = probe.device ?: return
        val list = runCatching { am.getSupportedMixerAttributes(dev) }.getOrNull().orEmpty()
        val match = list.firstOrNull {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                it.format.sampleRate == sampleRate &&
                it.format.channelCount == channels.coerceIn(1, 2)
        } ?: list.firstOrNull {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
        } ?: return

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        runCatching {
            val ok = am.setPreferredMixerAttributes(attrs, dev, match)
            if (ok) {
                activeApi34Device = dev
                activeApi34Attrs = attrs
                DiagnosticLog.i(TAG, "API 34+ MIXER_BEHAVIOR_BIT_PERFECT applied: ${match.format.sampleRate} Hz on ${dev.productName}")
            }
        }.onFailure {
            DiagnosticLog.w(TAG, "setPreferredMixerAttributes failed: ${it.message}")
        }
    }

    private fun clearApi34BitPerfectLocked() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val dev = activeApi34Device ?: return
        val attrs = activeApi34Attrs ?: return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        runCatching { am?.clearPreferredMixerAttributes(attrs, dev) }
        activeApi34Device = null
        activeApi34Attrs = null
    }

    /**
     * Detecta el dispositivo de salida de audio activo en Android
     * (Bluetooth A2DP / BLE Audio, USB híbrido, audífonos cableados o altavoz).
     */
    fun detectActiveOutput(): SystemOutputInfo {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return SystemOutputInfo(false, "SYSTEM OUTPUT", "Phone Speaker")

        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        if (hybridUsbApi34Enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val usb = devices.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    d.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            if (usb != null) {
                val name = usb.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB DAC"
                return SystemOutputInfo(false, "HYBRID USB · API 34+", name)
            }
        }

        val btDevice = devices.firstOrNull { d ->
            d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (d.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        if (btDevice != null) {
            val name = btDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
            return SystemOutputInfo(true, "SYSTEM OUTPUT · BLUETOOTH", name)
        }

        val wired = devices.firstOrNull { d ->
            d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }
        if (wired != null) {
            return SystemOutputInfo(false, "SYSTEM OUTPUT · WIRED", "Wired Headphones")
        }

        return SystemOutputInfo(false, "SYSTEM OUTPUT · SPEAKER", "Phone Speaker")
    }

    private fun openReadablePfd(uri: Uri): ParcelFileDescriptor? {
        return try {
            if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            }
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "openReadablePfd failed for $uri: ${e.message}")
            null
        }
    }

    private fun buildCandidateSampleRates(
        sourceRate: Int,
        isBluetooth: Boolean,
        btSupportedRates: IntArray
    ): List<Int> {
        val sr = sourceRate.coerceIn(8000, 1536000)
        val is48kFamily = (sr % 48000 == 0) || (sr % 8000 == 0)
        val candidates = ArrayList<Int>(6)

        if (isBluetooth) {
            val maxBtReported = btSupportedRates.maxOrNull() ?: 0
            val cap48 = if (maxBtReported in 1..48000) 48000 else 96000
            val cap44 = if (maxBtReported in 1..48000) 44100 else 88200
            if (is48kFamily) {
                if (sr <= cap48) candidates.add(sr)
                if (cap48 == 96000 && sr > 48000) candidates.add(96000)
                candidates.add(48000)
                candidates.add(44100)
            } else {
                if (sr <= cap44) candidates.add(sr)
                if (cap44 == 88200 && sr > 44100) candidates.add(88200)
                candidates.add(44100)
                candidates.add(48000)
            }
        } else {
            val maxHalRate = 192000
            if (is48kFamily) {
                if (sr <= maxHalRate) candidates.add(sr) else candidates.add(192000)
                candidates.add(96000)
                candidates.add(48000)
                candidates.add(44100)
            } else {
                if (sr <= maxHalRate) candidates.add(sr) else candidates.add(176400)
                candidates.add(88200)
                candidates.add(44100)
                candidates.add(48000)
            }
        }

        return candidates.filter { it in 8000..192000 }.distinct()
    }

    private fun createResilientAudioTrack(sourceRate: Int, channels: Int): ResilientTrackResult? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val outDevices = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val btDevice = outDevices.firstOrNull { d ->
            d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (d.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        d.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        val isBt = btDevice != null
        val btRates = runCatching { btDevice?.sampleRates ?: IntArray(0) }.getOrDefault(IntArray(0))
        val candidateRates = buildCandidateSampleRates(sourceRate, isBt, btRates)
        val outCh = channels.coerceIn(1, 2)
        val channelMask = if (outCh == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val encodings = intArrayOf(AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_16BIT)
        for (enc in encodings) {
            val is16 = (enc == AudioFormat.ENCODING_PCM_16BIT)
            for (rate in candidateRates) {
                val minBuf = AudioTrack.getMinBufferSize(rate, channelMask, enc)
                if (minBuf <= 0) continue
                val bufBytes = (minBuf * 3).coerceAtLeast(32768)
                val track = try {
                    AudioTrack.Builder()
                        .setAudioAttributes(attrs)
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(enc)
                                .setSampleRate(rate)
                                .setChannelMask(channelMask)
                                .build()
                        )
                        .setBufferSizeInBytes(bufBytes)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                } catch (e: Exception) {
                    DiagnosticLog.w(TAG, "AudioTrack init failed rate=$rate enc=$enc bt=$isBt: ${e.message}")
                    null
                }
                if (track != null) {
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        val actual = track.sampleRate.takeIf { it > 0 } ?: rate
                        return ResilientTrackResult(track, actual, is16, isBt)
                    } else {
                        runCatching { track.release() }
                    }
                }
            }
        }
        return null
    }

    /**
     * Abre y reproduce un archivo de audio por la salida de audio del sistema.
     */
    fun play(uri: Uri, displayName: String, sacdTrackIndex: Int = 0): DsdPlaybackStatus? = synchronized(playerLock) {
        stopLocked()

        val lower = displayName.lowercase()
        val dsdExt = when {
            lower.endsWith(".dsf") -> "dsf"
            lower.endsWith(".dff") -> "dff"
            lower.endsWith(".iso") -> "iso"
            else -> null
        }
        if (dsdExt != null) {
            return playDsdAsPcmLocked(uri, displayName, dsdExt, sacdTrackIndex)
        }

        val scheme = uri.scheme?.lowercase().orEmpty()
        val isRemoteStream = scheme == "http" || scheme == "https"
        if (isRemoteStream) {
            // Nunca invocar MediaExtractor sobre streams HTTP/HTTPS infinitos (cuelga Icecast/Shoutcast)
            currentContainer = "EN VIVO"
            currentSampleRate = 44100
            currentChannels = 2
            currentBitsPerSample = 16
            exoLastError = null
            return playViaExoPlayerLocked(uri, displayName) ?: playViaMediaPlayerLocked(uri, displayName)
        } else {
            extractTrackMetadata(uri, displayName)
            val isFlac = lower.endsWith(".flac") ||
                uri.toString().lowercase().endsWith(".flac") ||
                currentContainer == "FLAC"
            if (isFlac) {
                val flacOk = playFlacNativeLocked(uri, displayName)
                if (flacOk != null) return flacOk
                DiagnosticLog.w(TAG, "Native dr_flac path failed for $displayName, trying MediaCodec fallback")
            }

            val nativeOk = playDecodedPcmLocked(uri, displayName)
            if (nativeOk != null) return nativeOk
            DiagnosticLog.w(TAG, "Falling back to MediaPlayer for $displayName")
        }

        return playViaMediaPlayerLocked(uri, displayName)
    }

    private fun playFlacNativeLocked(uri: Uri, displayName: String): DsdPlaybackStatus? {
        if (!NativeUsbBridge.isAvailable) return null
        val pfd = openReadablePfd(uri) ?: return null
        val handle = try {
            NativeUsbBridge.flacPcmOpen(pfd.fd)
        } finally {
            runCatching { pfd.close() }
        }
        if (handle == 0L) return null

        val info = NativeUsbBridge.flacPcmGetInfo(handle)
        val srcRate = info.getOrNull(0)?.toInt()?.coerceIn(8000, 1536000) ?: 44100
        val outChannels = info.getOrNull(2)?.toInt()?.coerceIn(1, 2) ?: 2
        val srcBits = info.getOrNull(3)?.toInt()?.coerceIn(4, 32) ?: 24
        val durSec = info.getOrNull(4) ?: 0.0

        tryApplyApi34BitPerfectLocked(srcRate.coerceAtMost(192000), outChannels)

        val res = createResilientAudioTrack(srcRate, outChannels)
        if (res == null) {
            NativeUsbBridge.flacPcmClose(handle)
            DiagnosticLog.e(TAG, "playFlacNativeLocked: failed to create AudioTrack for $displayName ($srcRate Hz)")
            return null
        }

        NativeUsbBridge.flacPcmSetOutputRate(handle, res.actualRate)
        negotiatedSampleRate = res.actualRate
        negotiatedEncoding = res.track.audioFormat
        syncEqToNative(res.actualRate)
        NativeUsbBridge.sysEqReset()

        flacHandle = handle
        flacAudioTrack = res.track
        currentContainer = "FLAC"
        currentSampleRate = srcRate
        currentChannels = outChannels
        currentBitsPerSample = srcBits
        durationSeconds = if (durSec > 0.0) durSec else durationSeconds
        flacPositionSeconds = 0.0
        flacSeekTargetMs.set(-1L)
        isPausedState = false
        isEndedState = false
        flacRunning.set(true)

        res.track.play()

        val worker = Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val chunkFrames = 2048
            val outDirectBuf = java.nio.ByteBuffer
                .allocateDirect(chunkFrames * outChannels * 4)
                .order(ByteOrder.LITTLE_ENDIAN)
            val bytesPerSample = if (res.is16Bit) 2 else 4
            var totalFramesWritten = 0L
            try {
                while (flacRunning.get()) {
                    val seekMs = flacSeekTargetMs.getAndSet(-1L)
                    if (seekMs >= 0L) {
                        val hSeek = flacHandle
                        if (hSeek != 0L) {
                            NativeUsbBridge.flacPcmSeek(hSeek, seekMs / 1000.0)
                            NativeUsbBridge.sysEqReset()
                            runCatching { res.track.flush() }
                            flacPositionSeconds = seekMs / 1000.0
                        }
                    }
                    if (isPausedState) {
                        try { Thread.sleep(20) } catch (_: InterruptedException) { break }
                        continue
                    }
                    val h = flacHandle
                    if (h == 0L) break
                    val frames = NativeUsbBridge.flacPcmReadDirect(
                        h, outDirectBuf, chunkFrames, res.is16Bit, liveWaveform
                    )
                    if (frames <= 0) {
                        isEndedState = true
                        break
                    }
                    val bytesToWrite = frames * outChannels * bytesPerSample
                    outDirectBuf.position(0)
                    outDirectBuf.limit(bytesToWrite)
                    val written = res.track.write(outDirectBuf, bytesToWrite, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) break
                    totalFramesWritten += frames.toLong()
                    // Lectura primitiva cero-asignaciones (evita DoubleArray(6) en cada chunk RT)
                    flacPositionSeconds = NativeUsbBridge.flacPcmGetPositionSec(h)
                }
            } catch (e: Exception) {
                DiagnosticLog.e(TAG, "Native FLAC decode loop error for $displayName", e)
                if (flacRunning.get()) {
                    if (totalFramesWritten == 0L) {
                        recoverWithMediaPlayerFromFailedFlac(uri, displayName, res.track)
                    } else {
                        isEndedState = true
                    }
                }
            }
        }, "HiFi-SysFLAC-DSP")
        flacThread = worker
        worker.start()

        DiagnosticLog.i(
            TAG,
            "Native dr_flac started: $displayName ($srcRate Hz/${srcBits}b/${outChannels}ch -> HAL ${res.actualRate} Hz ${if (res.is16Bit) "PCM16" else "FLOAT"} bt=${res.isBluetooth})"
        )
        return getStatusLocked()
    }

    private fun recoverWithMediaPlayerFromFailedFlac(uri: Uri, displayName: String, failedTrack: AudioTrack) {
        synchronized(playerLock) {
            if (flacAudioTrack !== failedTrack) return
            flacRunning.set(false)
            runCatching { failedTrack.pause(); failedTrack.flush(); failedTrack.stop(); failedTrack.release() }
            flacAudioTrack = null
            if (flacHandle != 0L) {
                NativeUsbBridge.flacPcmClose(flacHandle)
                flacHandle = 0L
            }
            if (playViaMediaPlayerLocked(uri, displayName) == null) {
                isEndedState = true
            }
        }
    }

    private fun recoverWithMediaPlayerFromFailedPcm(uri: Uri, displayName: String, failedTrack: AudioTrack) {
        synchronized(playerLock) {
            if (pcmAudioTrack !== failedTrack) return
            pcmRunning.set(false)
            runCatching { failedTrack.pause(); failedTrack.flush(); failedTrack.stop(); failedTrack.release() }
            pcmAudioTrack = null
            if (playViaMediaPlayerLocked(uri, displayName) == null) {
                isEndedState = true
            }
        }
    }

    private fun playDecodedPcmLocked(uri: Uri, displayName: String): DsdPlaybackStatus? {
        val extractor = MediaExtractor()
        var audioTrackIndex = -1
        var format: MediaFormat? = null
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                runCatching { extractor.release() }
                return null
            }
            extractor.selectTrack(audioTrackIndex)
        } catch (e: Exception) {
            runCatching { extractor.release() }
            DiagnosticLog.w(TAG, "MediaExtractor failed for $displayName: ${e.message}")
            return null
        }

        val mime = format.getString(MediaFormat.KEY_MIME) ?: run {
            runCatching { extractor.release() }
            return null
        }

        // Redirigir siempre FLAC a dr_flac nativo si no venía con extensión .flac
        if (mime.contains("flac", ignoreCase = true) && NativeUsbBridge.isAvailable) {
            runCatching { extractor.release() }
            val flacOk = playFlacNativeLocked(uri, displayName)
            if (flacOk != null) return flacOk
            return null
        }

        val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 384000)
        } else 44100
        val inChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
        } else 2
        val outChannels = inChannels.coerceIn(1, 2)
        val durUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
            format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
        } else 0L

        // Pedimos PCM float si el decodificador lo soporta; de lo contrario manejamos 16-bit LE
        val isRaw = mime == MediaFormat.MIMETYPE_AUDIO_RAW
        var codec: MediaCodec? = null
        if (!isRaw) {
            codec = try {
                val c = MediaCodec.createDecoderByType(mime)
                val existingMax = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    runCatching { format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }.getOrDefault(0)
                } else 0
                val boostedMax = maxOf(existingMax, 262144)
                val configured = try {
                    format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, boostedMax)
                    c.configure(format, null, null, 0)
                    true
                } catch (_: Exception) {
                    false
                }
                if (!configured) {
                    if (existingMax > 0) format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, existingMax)
                    c.configure(format, null, null, 0)
                }
                c.start()
                c
            } catch (e: Exception) {
                runCatching { extractor.release() }
                DiagnosticLog.w(TAG, "MediaCodec init failed for $mime: ${e.message}")
                return null
            }
        }

        tryApplyApi34BitPerfectLocked(sampleRate.coerceAtMost(192000), outChannels)

        val res = createResilientAudioTrack(sampleRate, outChannels)
        if (res == null) {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
            DiagnosticLog.w(TAG, "AudioTrack init failed for all fallback rates (src=$sampleRate Hz)")
            return null
        }

        negotiatedSampleRate = res.actualRate
        negotiatedEncoding = res.track.audioFormat
        NativeUsbBridge.sysResamplerConfigure(sampleRate, res.actualRate, outChannels)
        syncEqToNative(res.actualRate)
        NativeUsbBridge.sysEqReset()

        pcmAudioTrack = res.track
        currentSampleRate = sampleRate
        currentChannels = outChannels
        durationSeconds = durUs / 1_000_000.0
        pcmPositionSeconds = 0.0
        pcmSeekTargetMs.set(-1L)
        isPausedState = false
        isEndedState = false
        pcmRunning.set(true)

        res.track.play()

        val rawPcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else AudioFormat.ENCODING_PCM_16BIT

        val worker = Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val totalWrittenRef = longArrayOf(0L)
            try {
                if (isRaw) {
                    runRawPcmLoop(extractor, res.track, inChannels, outChannels, rawPcmEncoding, res.actualRate, res.is16Bit, totalWrittenRef)
                } else if (codec != null) {
                    runMediaCodecLoop(extractor, codec, res.track, inChannels, outChannels, rawPcmEncoding, res.actualRate, res.is16Bit, totalWrittenRef)
                }
            } catch (e: Exception) {
                DiagnosticLog.e(TAG, "PCM decode loop error for $displayName", e)
                if (pcmRunning.get()) {
                    if (totalWrittenRef[0] == 0L) {
                        recoverWithMediaPlayerFromFailedPcm(uri, displayName, res.track)
                    } else {
                        isEndedState = true
                    }
                }
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
            }
        }, "HiFi-SysPCM-DSP")
        pcmThread = worker
        worker.start()

        DiagnosticLog.i(
            TAG,
            "Native AudioTrack+DSP started: $displayName ($currentContainer ${sampleRate} Hz/${inChannels}ch -> HAL ${res.actualRate} Hz/${outChannels}ch ${if (res.is16Bit) "PCM16" else "FLOAT"} bt=${res.isBluetooth})"
        )
        return getStatusLocked()
    }

    private fun estimateFloatOutBytes(
        inBytes: Int,
        pcmEncoding: Int,
        inChannels: Int,
        outChannels: Int,
        srcRate: Int,
        outRate: Int
    ): Int {
        val bps = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            else -> 2
        }
        val inFrames = inBytes / (inChannels.coerceAtLeast(1) * bps)
        val ratio = if (srcRate > 0 && outRate > 0) (outRate.toDouble() / srcRate.toDouble()) else 1.0
        val outFrames = ceil(inFrames * maxOf(ratio, 1.0)).toInt() + 64
        return (outFrames * outChannels.coerceAtLeast(1) * 4).coerceAtLeast(65536)
    }

    private fun writeFloatAsPcm16(
        track: AudioTrack,
        floatBuf: FloatArray,
        sampleCount: Int,
        shortScratch: ShortArray
    ): Int {
        val dst = if (shortScratch.size >= sampleCount) shortScratch else ShortArray(sampleCount)
        for (i in 0 until sampleCount) {
            val s = floatBuf[i].coerceIn(-1f, 1f)
            dst[i] = if (s.isFinite()) (s * 32767f).roundToInt().toShort() else 0
        }
        return track.write(dst, 0, sampleCount, AudioTrack.WRITE_BLOCKING)
    }

    private fun runRawPcmLoop(
        extractor: MediaExtractor,
        track: AudioTrack,
        inChannels: Int,
        outChannels: Int,
        pcmEncoding: Int,
        outRate: Int,
        outIs16Bit: Boolean,
        totalWrittenRef: LongArray
    ) {
        val byteBuf = java.nio.ByteBuffer.allocateDirect(65536).order(ByteOrder.LITTLE_ENDIAN)
        var outDirectBuf = java.nio.ByteBuffer.allocateDirect(65536).order(ByteOrder.LITTLE_ENDIAN)
        var floatBuf = FloatArray(8192)
        var shortBuf = ShortArray(8192)
        val outBps = if (outIs16Bit) 2 else 4
        while (pcmRunning.get()) {
            val seekMs = pcmSeekTargetMs.getAndSet(-1L)
            if (seekMs >= 0L) {
                extractor.seekTo(seekMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                NativeUsbBridge.sysEqReset()
                runCatching { track.flush() }
                pcmPositionSeconds = seekMs / 1000.0
            }
            if (isPausedState) {
                try { Thread.sleep(20) } catch (_: InterruptedException) { break }
                continue
            }
            byteBuf.clear()
            val n = extractor.readSampleData(byteBuf, 0)
            if (n < 0) {
                isEndedState = true
                break
            }
            if (n > 0) {
                val timeUs = extractor.sampleTime
                if (timeUs >= 0L) pcmPositionSeconds = timeUs / 1_000_000.0
                if (byteBuf.isDirect && NativeUsbBridge.isAvailable) {
                    val neededOut = estimateFloatOutBytes(n, pcmEncoding, inChannels, outChannels, currentSampleRate, outRate)
                    if (outDirectBuf.capacity() < neededOut) {
                        outDirectBuf = java.nio.ByteBuffer.allocateDirect(neededOut).order(ByteOrder.LITTLE_ENDIAN)
                    }
                    val frames = NativeUsbBridge.sysEqProcessDirect(
                        byteBuf, 0, n, pcmEncoding, outDirectBuf, inChannels, outChannels, outIs16Bit, liveWaveform
                    )
                    if (frames > 0) {
                        val outBytes = frames * outChannels * outBps
                        outDirectBuf.position(0)
                        outDirectBuf.limit(outBytes)
                        val written = track.write(outDirectBuf, outBytes, AudioTrack.WRITE_BLOCKING)
                        if (written < 0) break
                        totalWrittenRef[0] += frames.toLong()
                    }
                } else {
                    byteBuf.limit(n)
                    val samples = pcmBytesToFloat(byteBuf, pcmEncoding) { needed ->
                        if (floatBuf.size < needed) floatBuf = FloatArray(needed)
                        floatBuf
                    }
                    if (samples > 0) {
                        val frames = samples / inChannels
                        NativeUsbBridge.sysEqProcessFloat(floatBuf, frames, inChannels)
                        updateInternalWaveform(floatBuf, frames, inChannels)
                        val written = if (outIs16Bit) {
                            val totalS = frames * inChannels
                            if (shortBuf.size < totalS) shortBuf = ShortArray(totalS)
                            writeFloatAsPcm16(track, floatBuf, totalS, shortBuf)
                        } else {
                            track.write(floatBuf, 0, frames * inChannels, AudioTrack.WRITE_BLOCKING)
                        }
                        if (written < 0) break
                        totalWrittenRef[0] += frames.toLong()
                    }
                }
            }
            extractor.advance()
        }
    }

    private fun runMediaCodecLoop(
        extractor: MediaExtractor,
        codec: MediaCodec,
        track: AudioTrack,
        initialInChannels: Int,
        outChannels: Int,
        initialEncoding: Int,
        outRate: Int,
        outIs16Bit: Boolean,
        totalWrittenRef: LongArray
    ) {
        val info = MediaCodec.BufferInfo()
        var sawInputEos = false
        var sawOutputEos = false
        var inChannels = initialInChannels
        var outEncoding = initialEncoding
        var outDirectBuf = java.nio.ByteBuffer.allocateDirect(65536).order(ByteOrder.LITTLE_ENDIAN)
        var floatBuf = FloatArray(16384)
        var shortBuf = ShortArray(16384)
        val outBps = if (outIs16Bit) 2 else 4

        while (pcmRunning.get() && !sawOutputEos) {
            val seekMs = pcmSeekTargetMs.getAndSet(-1L)
            if (seekMs >= 0L) {
                extractor.seekTo(seekMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()
                NativeUsbBridge.sysEqReset()
                runCatching { track.flush() }
                sawInputEos = false
                sawOutputEos = false
                pcmPositionSeconds = seekMs / 1000.0
            }

            if (isPausedState) {
                try { Thread.sleep(20) } catch (_: InterruptedException) { break }
                continue
            }

            if (!sawInputEos) {
                val inIdx = codec.dequeueInputBuffer(5000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        val size = extractor.readSampleData(inBuf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(info, 5000)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val outFmt = codec.outputFormat
                    var formatChanged = false
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        val ch = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        if (ch != inChannels) {
                            inChannels = ch
                            formatChanged = true
                        }
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        outEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        val sr = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (sr > 0 && sr != currentSampleRate) {
                            currentSampleRate = sr
                            formatChanged = true
                        }
                    }
                    if (formatChanged) {
                        NativeUsbBridge.sysResamplerConfigure(currentSampleRate, outRate, outChannels)
                        syncEqToNative(outRate)
                    }
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && inChannels > 0) {
                        val written = if (outBuf.isDirect && NativeUsbBridge.isAvailable) {
                            val neededOut = estimateFloatOutBytes(
                                info.size, outEncoding, inChannels, outChannels, currentSampleRate, outRate
                            )
                            if (outDirectBuf.capacity() < neededOut) {
                                outDirectBuf = java.nio.ByteBuffer.allocateDirect(neededOut).order(ByteOrder.LITTLE_ENDIAN)
                            }
                            val frames = NativeUsbBridge.sysEqProcessDirect(
                                outBuf, info.offset, info.size, outEncoding,
                                outDirectBuf, inChannels, outChannels, outIs16Bit, liveWaveform
                            )
                            if (frames > 0) {
                                totalWrittenRef[0] += frames.toLong()
                                val outBytes = frames * outChannels * outBps
                                outDirectBuf.position(0)
                                outDirectBuf.limit(outBytes)
                                track.write(outDirectBuf, outBytes, AudioTrack.WRITE_BLOCKING)
                            } else 0
                        } else {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            val samples = pcmBytesToFloat(outBuf, outEncoding) { needed ->
                                if (floatBuf.size < needed) floatBuf = FloatArray(needed)
                                floatBuf
                            }
                            if (samples > 0) {
                                val frames = samples / inChannels
                                totalWrittenRef[0] += frames.toLong()
                                NativeUsbBridge.sysEqProcessFloat(floatBuf, frames, inChannels)
                                updateInternalWaveform(floatBuf, frames, inChannels)
                                if (outIs16Bit) {
                                    val totalS = frames * inChannels
                                    if (shortBuf.size < totalS) shortBuf = ShortArray(totalS)
                                    writeFloatAsPcm16(track, floatBuf, totalS, shortBuf)
                                } else {
                                    track.write(floatBuf, 0, frames * inChannels, AudioTrack.WRITE_BLOCKING)
                                }
                            } else 0
                        }
                        if (written < 0) {
                            codec.releaseOutputBuffer(outIdx, false)
                            break
                        }
                        if (info.presentationTimeUs >= 0L) {
                            pcmPositionSeconds = info.presentationTimeUs / 1_000_000.0
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEos = true
                        isEndedState = true
                    }
                }
            }
        }
    }

    private fun pcmBytesToFloat(
        buf: java.nio.ByteBuffer,
        encoding: Int,
        ensureBuf: (Int) -> FloatArray
    ): Int {
        val remaining = buf.remaining()
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val count = remaining / 4
                val dst = ensureBuf(count)
                for (i in 0 until count) {
                    dst[i] = buf.getFloat()
                }
                count
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val count = remaining / 3
                val dst = ensureBuf(count)
                for (i in 0 until count) {
                    val b0 = buf.get().toInt() and 0xFF
                    val b1 = buf.get().toInt() and 0xFF
                    val b2 = buf.get().toInt() // sign-extended MSB
                    val sample = (b2 shl 16) or (b1 shl 8) or b0
                    dst[i] = sample / 8388608f
                }
                count
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                val count = remaining / 4
                val dst = ensureBuf(count)
                for (i in 0 until count) {
                    dst[i] = buf.getInt() / 2147483648f
                }
                count
            }
            else -> {
                val count = remaining / 2
                val dst = ensureBuf(count)
                for (i in 0 until count) {
                    dst[i] = buf.getShort() / 32768f
                }
                count
            }
        }
    }

    private fun updateInternalWaveform(pcm: FloatArray, frames: Int, channels: Int) {
        if (frames <= 0 || channels <= 0) return
        val bins = 64
        for (b in 0 until bins) {
            val f = ((b * frames) / bins).coerceIn(0, frames - 1)
            val base = f * channels
            val s = if (channels >= 2 && base + 1 < pcm.size) {
                (pcm[base] + pcm[base + 1]) * 0.5f
            } else {
                pcm[base.coerceIn(0, pcm.lastIndex)]
            }
            liveWaveform[b] = s.coerceIn(-1f, 1f)
        }
    }

    @OptIn(UnstableApi::class)
    private fun playViaExoPlayerLocked(uri: Uri, displayName: String): DsdPlaybackStatus? {
        val handler = ensureExoHandler()
        val readyLatch = CountDownLatch(1)
        val readyOk = AtomicBoolean(false)
        var created: ExoPlayer? = null

        val posted = handler.post {
            try {
                val httpFactory = DefaultHttpDataSource.Factory()
                    .setUserAgent("KAIROPlayer/0.6.18")
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(10_000)
                    .setReadTimeoutMs(15_000)
                val mediaSourceFactory = DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(httpFactory)
                val player = ExoPlayer.Builder(context)
                    .setLooper(handler.looper)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .setWakeMode(C.WAKE_MODE_NETWORK)
                    .setAudioAttributes(
                        Media3AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .build(),
                        true
                    )
                    .setHandleAudioBecomingNoisy(true)
                    .build()
                created = player

                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_READY -> {
                                exoState = if (player.playWhenReady) "PLAYING" else "PAUSED"
                                readyOk.set(true)
                                readyLatch.countDown()
                            }
                            Player.STATE_BUFFERING -> {
                                if (readyOk.get()) {
                                    exoState = if (player.playWhenReady) "PLAYING" else "PAUSED"
                                }
                            }
                            Player.STATE_ENDED -> {
                                exoState = "ENDED"
                                readyLatch.countDown()
                            }
                            Player.STATE_IDLE -> {
                                if (readyOk.get()) exoState = "IDLE"
                            }
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        exoState = when {
                            isPlaying -> "PLAYING"
                            isPausedState -> "PAUSED"
                            else -> exoState
                        }
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        for (group in tracks.groups) {
                            if (group.type == C.TRACK_TYPE_AUDIO && group.length > 0) {
                                val fmt = group.getTrackFormat(0)
                                if (fmt.sampleRate > 0) currentSampleRate = fmt.sampleRate
                                if (fmt.channelCount in 1..2) currentChannels = fmt.channelCount
                                break
                            }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val msg = "${error.errorCodeName}: ${error.cause?.message ?: error.message ?: "stream error"}"
                        exoLastError = msg
                        exoState = "IDLE"
                        DiagnosticLog.e(TAG, "ExoPlayer radio error for $displayName ($uri): $msg", error)
                        readyLatch.countDown()
                    }
                })

                player.setMediaItem(MediaItem.fromUri(uri))
                player.playWhenReady = true
                player.prepare()
            } catch (e: Exception) {
                exoLastError = e.message ?: "ExoPlayer init failed"
                DiagnosticLog.e(TAG, "ExoPlayer init failed for $displayName", e)
                runCatching { created?.release() }
                created = null
                readyLatch.countDown()
            }
        }
        if (!posted) return null

        val completed = runCatching { readyLatch.await(14_000L, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        if (!completed || !readyOk.get() || created == null) {
            if (!completed && exoLastError == null) exoLastError = "Timeout conectando al stream (14 s)"
            val toRelease = created
            if (toRelease != null) {
                runOnExoThreadSync(2500L) {
                    runCatching { toRelease.stop() }
                    runCatching { toRelease.release() }
                }
            }
            return null
        }

        exoPlayer = created
        exoActive = true
        exoState = "PLAYING"
        durationSeconds = 0.0
        isPausedState = false
        isEndedState = false
        DiagnosticLog.i(TAG, "ExoPlayer live radio started: $displayName ($currentSampleRate Hz / ${currentChannels}ch)")
        return getStatusLocked()
    }

    private fun playViaMediaPlayerLocked(uri: Uri, displayName: String): DsdPlaybackStatus? {
        val scheme = uri.scheme?.lowercase().orEmpty()
        val isRemote = scheme == "http" || scheme == "https"

        fun tryStartMediaPlayer(useHeaders: Boolean): MediaPlayer? {
            var candidate: MediaPlayer? = null
            return try {
                val mp = MediaPlayer()
                candidate = mp
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                if (isRemote) {
                    if (useHeaders) {
                        mp.setDataSource(context, uri, mapOf("User-Agent" to "KAIROPlayer/0.6.18"))
                    } else {
                        mp.setDataSource(uri.toString())
                    }
                    val latch = CountDownLatch(1)
                    val preparedOk = AtomicBoolean(false)
                    mp.setOnPreparedListener {
                        preparedOk.set(true)
                        latch.countDown()
                    }
                    mp.setOnErrorListener { _, what, extra ->
                        DiagnosticLog.e(TAG, "MediaPlayer prepare error (headers=$useHeaders) what=$what extra=$extra uri=$uri")
                        latch.countDown()
                        true
                    }
                    mp.prepareAsync()
                    val finished = latch.await(12_000L, TimeUnit.MILLISECONDS)
                    if (!finished || !preparedOk.get()) {
                        runCatching { mp.reset() }
                        runCatching { mp.release() }
                        return null
                    }
                } else {
                    mp.setDataSource(context, uri)
                    mp.prepare()
                }
                mp
            } catch (e: Exception) {
                DiagnosticLog.e(TAG, "MediaPlayer init failed (headers=$useHeaders) for $displayName", e)
                runCatching { candidate?.reset() }
                runCatching { candidate?.release() }
                null
            }
        }

        val mp: MediaPlayer = (tryStartMediaPlayer(useHeaders = true)
            ?: if (isRemote) tryStartMediaPlayer(useHeaders = false) else null)
            ?: return null

        return try {
            mp.setOnCompletionListener { completed ->
                synchronized(playerLock) {
                    if (mediaPlayer === completed) {
                        isEndedState = true
                        isPausedState = false
                    }
                }
            }
            mp.setOnErrorListener { errored, what, extra ->
                DiagnosticLog.e(TAG, "MediaPlayer error what=$what extra=$extra")
                synchronized(playerLock) {
                    if (mediaPlayer === errored) {
                        isEndedState = true
                        isPausedState = false
                    }
                }
                true
            }
            mp.start()

            mediaPlayer = mp
            val rawDur = runCatching { mp.duration }.getOrDefault(0)
            durationSeconds = if (rawDur > 0) rawDur / 1000.0 else 0.0
            isPausedState = false
            isEndedState = false

            DiagnosticLog.i(
                TAG,
                "MediaPlayer stream started: $displayName ($currentContainer ${currentSampleRate} Hz / ${currentChannels}ch)"
            )
            getStatusLocked()
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "MediaPlayer start failed for $displayName", e)
            runCatching { mp.release() }
            stopLocked()
            null
        }
    }

    private fun playDsdAsPcmLocked(uri: Uri, displayName: String, ext: String, sacdTrackIndex: Int): DsdPlaybackStatus? {
        val pfd = openReadablePfd(uri) ?: return null

        val handle = try {
            NativeUsbBridge.nativeDsdPcmOpen(pfd.fd, ext, sacdTrackIndex)
        } finally {
            runCatching { pfd.close() }
        }
        if (handle == 0L) {
            DiagnosticLog.e(TAG, "nativeDsdPcmOpen failed for $displayName")
            return null
        }

        val info = NativeUsbBridge.nativeDsdPcmGetInfo(handle)
        val outRate = info.getOrNull(0)?.toInt()?.coerceIn(44100, 192000) ?: 88200
        val durSec = info.getOrNull(2) ?: 0.0
        val dsdRate = info.getOrNull(3)?.toInt() ?: 2822400

        tryApplyApi34BitPerfectLocked(outRate, 2)

        val res = createResilientAudioTrack(outRate, 2)
        if (res == null) {
            DiagnosticLog.e(TAG, "AudioTrack init failed for DSD->PCM at $outRate Hz")
            NativeUsbBridge.nativeDsdPcmClose(handle)
            return null
        }

        if (res.actualRate != outRate) {
            NativeUsbBridge.nativeDsdPcmSetOutputRate(handle, res.actualRate)
        }
        val liveInfo = NativeUsbBridge.nativeDsdPcmGetInfo(handle)
        val effectiveRate = liveInfo.getOrNull(0)?.toInt()?.coerceIn(8000, 192000) ?: res.actualRate

        negotiatedSampleRate = effectiveRate
        negotiatedEncoding = res.track.audioFormat
        syncEqToNative(effectiveRate)
        NativeUsbBridge.sysEqReset()

        dsdHandle = handle
        dsdAudioTrack = res.track
        currentContainer = "DSD→PCM (${ext.uppercase()})"
        currentSampleRate = effectiveRate
        currentChannels = 2
        currentBitsPerSample = if (res.is16Bit) 16 else 32
        dsdSourceRateHz = dsdRate
        durationSeconds = durSec
        dsdPositionSeconds = 0.0
        isPausedState = false
        isEndedState = false
        dsdRunning.set(true)

        res.track.play()

        val worker = Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val chunkFrames = 2048
            val pcmBuf = FloatArray(chunkFrames * 2)
            val shortBuf = ShortArray(chunkFrames * 2)
            while (dsdRunning.get()) {
                if (isPausedState) {
                    try { Thread.sleep(25) } catch (_: InterruptedException) { break }
                    continue
                }
                val h = dsdHandle
                if (h == 0L) break
                val got = NativeUsbBridge.nativeDsdPcmReadFloat(h, pcmBuf, chunkFrames)
                if (got <= 0) {
                    isEndedState = true
                    break
                }
                NativeUsbBridge.sysEqProcessFloat(pcmBuf, got, 2)
                val written = if (res.is16Bit) {
                    writeFloatAsPcm16(res.track, pcmBuf, got * 2, shortBuf)
                } else {
                    res.track.write(pcmBuf, 0, got * 2, AudioTrack.WRITE_BLOCKING)
                }
                if (written < 0) break
                updateInternalWaveform(pcmBuf, got, 2)
                val live = NativeUsbBridge.nativeDsdPcmGetInfo(h)
                if (live.size >= 5) dsdPositionSeconds = live[4]
            }
        }, "HiFi-DSD-PCM")
        dsdThread = worker
        worker.start()

        DiagnosticLog.i(TAG, "System DSD->PCM started: $displayName ($dsdRate Hz -> $effectiveRate Hz ${if (res.is16Bit) "PCM16" else "32-bit Float"} bt=${res.isBluetooth})")
        return getStatusLocked()
    }

    fun getSacdAlbumJson(): String = synchronized(playerLock) {
        if (dsdHandle == 0L) "" else NativeUsbBridge.nativeDsdPcmGetSacdJson(dsdHandle)
    }

    fun selectSacdTrack(trackIndex: Int): Boolean = synchronized(playerLock) {
        if (dsdHandle == 0L) return false
        val ok = NativeUsbBridge.nativeDsdPcmSelectSacdTrack(dsdHandle, trackIndex)
        if (ok) {
            val info = NativeUsbBridge.nativeDsdPcmGetInfo(dsdHandle)
            durationSeconds = info.getOrNull(2) ?: durationSeconds
            dsdPositionSeconds = 0.0
            isEndedState = false
            NativeUsbBridge.sysEqReset()
            runCatching { dsdAudioTrack?.flush() }
        }
        ok
    }

    fun setPaused(paused: Boolean) = synchronized(playerLock) {
        if (exoActive) {
            val p = exoPlayer ?: return
            isPausedState = paused
            exoState = if (paused) "PAUSED" else "PLAYING"
            exoHandler?.post { runCatching { p.playWhenReady = !paused } }
            return
        }
        if (flacAudioTrack != null) {
            if (isEndedState) return
            isPausedState = paused
            runCatching {
                if (paused) flacAudioTrack?.pause() else flacAudioTrack?.play()
            }
            return
        }
        if (pcmAudioTrack != null) {
            if (isEndedState) return
            isPausedState = paused
            runCatching {
                if (paused) pcmAudioTrack?.pause() else pcmAudioTrack?.play()
            }
            return
        }
        if (dsdAudioTrack != null) {
            if (isEndedState) return
            isPausedState = paused
            runCatching {
                if (paused) dsdAudioTrack?.pause() else dsdAudioTrack?.play()
            }
            return
        }
        val mp = mediaPlayer ?: return
        if (isEndedState) return
        try {
            if (paused && mp.isPlaying) {
                mp.pause()
                isPausedState = true
            } else if (!paused && !mp.isPlaying) {
                mp.start()
                isPausedState = false
            }
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "setPaused($paused) error", e)
        }
    }

    fun seekTo(seconds: Double) = synchronized(playerLock) {
        if (flacAudioTrack != null) {
            val targetMs = (seconds.coerceIn(0.0, durationSeconds.coerceAtLeast(0.0)) * 1000.0).toLong()
            flacSeekTargetMs.set(targetMs)
            flacPositionSeconds = targetMs / 1000.0
            isEndedState = false
            return
        }
        if (pcmAudioTrack != null) {
            val targetMs = (seconds.coerceIn(0.0, durationSeconds.coerceAtLeast(0.0)) * 1000.0).toLong()
            pcmSeekTargetMs.set(targetMs)
            pcmPositionSeconds = targetMs / 1000.0
            isEndedState = false
            return
        }
        if (dsdHandle != 0L) {
            val target = seconds.coerceIn(0.0, durationSeconds.coerceAtLeast(0.0))
            if (NativeUsbBridge.nativeDsdPcmSeek(dsdHandle, target)) {
                dsdPositionSeconds = target
                isEndedState = false
                NativeUsbBridge.sysEqReset()
                runCatching { dsdAudioTrack?.flush() }
            }
            return
        }
        val mp = mediaPlayer ?: return
        if (isEndedState || durationSeconds <= 0.0) return
        try {
            val dur = runCatching { mp.duration }.getOrDefault(0)
            if (dur <= 0) return
            val ms = (seconds * 1000.0).toInt().coerceIn(0, dur)
            mp.seekTo(ms)
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "seekTo($seconds) error", e)
        }
    }

    fun stop() = synchronized(playerLock) {
        stopLocked()
    }

    private fun stopLocked() {
        flacRunning.set(false)
        flacAudioTrack?.let { at ->
            runCatching { at.pause(); at.flush(); at.stop() }
        }
        flacThread?.let { t ->
            runCatching { t.interrupt() }
            runCatching { t.join(800) }
        }
        flacThread = null
        flacAudioTrack?.let { at ->
            runCatching { at.release() }
        }
        flacAudioTrack = null
        if (flacHandle != 0L) {
            NativeUsbBridge.flacPcmClose(flacHandle)
            flacHandle = 0L
        }
        flacPositionSeconds = 0.0
        flacSeekTargetMs.set(-1L)

        pcmRunning.set(false)
        pcmAudioTrack?.let { at ->
            runCatching { at.pause(); at.flush(); at.stop() }
        }
        pcmThread?.let { t ->
            runCatching { t.interrupt() }
            runCatching { t.join(800) }
        }
        pcmThread = null
        pcmAudioTrack?.let { at ->
            runCatching { at.release() }
        }
        pcmAudioTrack = null
        pcmPositionSeconds = 0.0
        pcmSeekTargetMs.set(-1L)

        dsdRunning.set(false)
        dsdAudioTrack?.let { at ->
            runCatching { at.pause(); at.flush(); at.stop() }
        }
        dsdThread?.let { t ->
            runCatching { t.interrupt() }
            runCatching { t.join(800) }
        }
        dsdThread = null
        dsdAudioTrack?.let { at ->
            runCatching { at.release() }
        }
        dsdAudioTrack = null
        if (dsdHandle != 0L) {
            NativeUsbBridge.nativeDsdPcmClose(dsdHandle)
            dsdHandle = 0L
        }
        dsdPositionSeconds = 0.0
        dsdSourceRateHz = 0

        mediaPlayer?.let { mp ->
            try {
                mp.setOnCompletionListener(null)
                mp.setOnErrorListener(null)
            } catch (_: Exception) {
            }
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: Exception) {
            }
            try {
                mp.release()
            } catch (_: Exception) {
            }
        }
        mediaPlayer = null
        if (exoActive || exoPlayer != null) {
            val p = exoPlayer
            exoActive = false
            exoState = "IDLE"
            exoPlayer = null
            if (p != null) {
                runOnExoThreadSync(2500L) {
                    runCatching { p.stop() }
                    runCatching { p.release() }
                }
            }
        }
        negotiatedSampleRate = 0
        negotiatedEncoding = 0
        liveWaveform.fill(0f)
        isPausedState = false
        isEndedState = false
    }

    fun applyEq(state: EqState) = synchronized(playerLock) {
        currentEqState = state
        val effectiveRate = negotiatedSampleRate.takeIf { it > 0 }
            ?: currentSampleRate.takeIf { it > 0 }
            ?: 48000
        syncEqToNative(effectiveRate)
    }

    private fun syncEqToNative(sampleRate: Int) {
        if (sampleRate > 0) {
            NativeUsbBridge.sysEqSetSampleRate(sampleRate)
        }
        val st = currentEqState
        NativeUsbBridge.sysEqConfigure(
            enabled = st.enabled,
            preampDb = st.preampDb,
            bandTypes = st.bands.map { it.type.code }.toIntArray(),
            bandFreqs = st.bands.map { it.freqHz }.toDoubleArray(),
            bandGains = st.bands.map { it.gainDb }.toDoubleArray(),
            bandQs = st.bands.map { it.q }.toDoubleArray(),
            bandEnabled = st.bands.map { it.enabled }.toBooleanArray()
        )
    }

    fun getWaveform(out: FloatArray): Boolean {
        if (out.size < 64 || isPausedState || isEndedState) return false
        if (flacAudioTrack != null || pcmAudioTrack != null || dsdAudioTrack != null) {
            java.lang.System.arraycopy(liveWaveform, 0, out, 0, 64)
            return true
        }
        return false
    }

    fun getStatus(): DsdPlaybackStatus = synchronized(playerLock) {
        getStatusLocked()
    }

    private fun getStatusLocked(): DsdPlaybackStatus {
        if (exoActive) {
            return DsdPlaybackStatus(
                state = if (isPausedState) "PAUSED" else exoState,
                positionSeconds = 0.0,
                durationSeconds = 0.0,
                container = "EN VIVO",
                pcmSampleRate = currentSampleRate,
                pcmBitsPerSample = currentBitsPerSample,
                channels = currentChannels
            )
        }
        if (flacAudioTrack != null) {
            val st = when {
                isEndedState -> "ENDED"
                isPausedState -> "PAUSED"
                flacRunning.get() -> "PLAYING"
                else -> "IDLE"
            }
            return DsdPlaybackStatus(
                state = st,
                positionSeconds = if (isEndedState) durationSeconds else flacPositionSeconds,
                durationSeconds = durationSeconds,
                container = currentContainer,
                pcmSampleRate = negotiatedSampleRate.takeIf { it > 0 } ?: currentSampleRate,
                pcmBitsPerSample = currentBitsPerSample,
                channels = currentChannels
            )
        }
        if (pcmAudioTrack != null) {
            val st = when {
                isEndedState -> "ENDED"
                isPausedState -> "PAUSED"
                pcmRunning.get() -> "PLAYING"
                else -> "IDLE"
            }
            return DsdPlaybackStatus(
                state = st,
                positionSeconds = if (isEndedState) durationSeconds else pcmPositionSeconds,
                durationSeconds = durationSeconds,
                container = currentContainer,
                pcmSampleRate = negotiatedSampleRate.takeIf { it > 0 } ?: currentSampleRate,
                pcmBitsPerSample = currentBitsPerSample,
                channels = currentChannels
            )
        }
        if (dsdAudioTrack != null) {
            val st = when {
                isEndedState -> "ENDED"
                isPausedState -> "PAUSED"
                dsdRunning.get() -> "PLAYING"
                else -> "IDLE"
            }
            return DsdPlaybackStatus(
                state = st,
                positionSeconds = if (isEndedState) durationSeconds else dsdPositionSeconds,
                durationSeconds = durationSeconds,
                container = currentContainer,
                pcmSampleRate = negotiatedSampleRate.takeIf { it > 0 } ?: currentSampleRate,
                pcmBitsPerSample = currentBitsPerSample,
                channels = currentChannels,
                dsdSampleRate = dsdSourceRateHz
            )
        }
        val mp = mediaPlayer ?: return DsdPlaybackStatus()
        if (isEndedState) {
            return DsdPlaybackStatus(
                state = "ENDED",
                positionSeconds = durationSeconds,
                durationSeconds = durationSeconds,
                container = currentContainer,
                pcmSampleRate = currentSampleRate,
                pcmBitsPerSample = currentBitsPerSample,
                channels = currentChannels
            )
        }
        val state = try {
            when {
                isPausedState -> "PAUSED"
                mp.isPlaying -> "PLAYING"
                else -> "IDLE"
            }
        } catch (_: Exception) {
            "IDLE"
        }
        val posSec = try {
            mp.currentPosition.coerceAtLeast(0) / 1000.0
        } catch (_: Exception) {
            0.0
        }
        return DsdPlaybackStatus(
            state = state,
            positionSeconds = posSec,
            durationSeconds = durationSeconds,
            container = currentContainer,
            pcmSampleRate = currentSampleRate,
            pcmBitsPerSample = currentBitsPerSample,
            channels = currentChannels
        )
    }

    private fun extractTrackMetadata(uri: Uri, displayName: String) {
        val lower = displayName.lowercase()
        currentContainer = when {
            lower.endsWith(".flac") -> "FLAC"
            lower.endsWith(".wav") -> "WAV"
            lower.endsWith(".mp3") -> "MP3"
            lower.endsWith(".m4a") || lower.endsWith(".aac") -> "AAC/ALAC"
            lower.endsWith(".ogg") || lower.endsWith(".opus") -> "OGG"
            else -> "AUDIO"
        }
        currentSampleRate = 44100
        currentChannels = 2
        currentBitsPerSample = if (currentContainer == "FLAC" || currentContainer == "WAV") 24 else 16

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        currentSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        currentChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (mime.contains("flac")) currentContainer = "FLAC"
                    else if (mime.contains("raw") && currentContainer != "FLAC") currentContainer = "WAV"
                    break
                }
            }
        } catch (_: Exception) {
            // Mantener valores por defecto si el extractor no pudo leer metadatos
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
