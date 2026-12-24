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
import com.hifi.dacplayer.nativeaudio.DsdPlaybackStatus
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import com.hifi.dacplayer.util.DiagnosticLog
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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

    val isActive: Boolean
        get() = synchronized(playerLock) {
            (mediaPlayer != null || pcmAudioTrack != null || dsdAudioTrack != null) && !isEndedState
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

        extractTrackMetadata(uri, displayName)

        val scheme = uri.scheme?.lowercase().orEmpty()
        val isRemoteStream = scheme == "http" || scheme == "https"
        if (!isRemoteStream) {
            val nativeOk = playDecodedPcmLocked(uri, displayName)
            if (nativeOk != null) return nativeOk
            DiagnosticLog.w(TAG, "Falling back to MediaPlayer for $displayName")
        }

        return playViaMediaPlayerLocked(uri, displayName)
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
        val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 384000)
        } else 44100
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
        } else 2
        val durUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
            format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
        } else 0L

        // Pedimos PCM float si el decodificador lo soporta; de lo contrario manejamos 16-bit LE
        val isRaw = mime == MediaFormat.MIMETYPE_AUDIO_RAW
        var codec: MediaCodec? = null
        if (!isRaw) {
            codec = try {
                val c = MediaCodec.createDecoderByType(mime)
                c.configure(format, null, null, 0)
                c.start()
                c
            } catch (e: Exception) {
                runCatching { extractor.release() }
                DiagnosticLog.w(TAG, "MediaCodec init failed for $mime: ${e.message}")
                return null
            }
        }

        tryApplyApi34BitPerfectLocked(sampleRate, channels)

        val channelMask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(16384)
        val bufBytes = (minBuf * 3).coerceAtLeast(32768)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            runCatching { codec?.stop(); codec?.release() }
            runCatching { extractor.release() }
            DiagnosticLog.w(TAG, "AudioTrack init failed at $sampleRate Hz: ${e.message}")
            return null
        }

        negotiatedSampleRate = track.sampleRate
        negotiatedEncoding = track.audioFormat
        syncEqToNative(sampleRate)
        NativeUsbBridge.sysEqReset()

        pcmAudioTrack = track
        currentSampleRate = sampleRate
        currentChannels = channels
        durationSeconds = durUs / 1_000_000.0
        pcmPositionSeconds = 0.0
        pcmSeekTargetMs.set(-1L)
        isPausedState = false
        isEndedState = false
        pcmRunning.set(true)

        track.play()

        val rawPcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else AudioFormat.ENCODING_PCM_16BIT

        val worker = Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            try {
                if (isRaw) {
                    runRawPcmLoop(extractor, track, channels, rawPcmEncoding)
                } else if (codec != null) {
                    runMediaCodecLoop(extractor, codec, track, channels, rawPcmEncoding)
                }
            } catch (e: Exception) {
                DiagnosticLog.e(TAG, "PCM decode loop error for $displayName", e)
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
            "Native AudioTrack+DSP started: $displayName ($currentContainer ${sampleRate} Hz -> HAL ${negotiatedSampleRate} Hz / ${channels}ch, EQ ZDF SVF 64-bit)"
        )
        return getStatusLocked()
    }

    private fun estimateFloatOutBytes(inBytes: Int, pcmEncoding: Int): Int {
        return when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> inBytes
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> ((inBytes + 2) / 3) * 4
            else -> inBytes * 2
        }
    }

    private fun runRawPcmLoop(
        extractor: MediaExtractor,
        track: AudioTrack,
        channels: Int,
        pcmEncoding: Int
    ) {
        val byteBuf = java.nio.ByteBuffer.allocateDirect(32768).order(ByteOrder.LITTLE_ENDIAN)
        var outDirectBuf = java.nio.ByteBuffer.allocateDirect(65536).order(ByteOrder.LITTLE_ENDIAN)
        var floatBuf = FloatArray(8192)
        while (pcmRunning.get()) {
            if (isPausedState) {
                try { Thread.sleep(20) } catch (_: InterruptedException) { break }
                continue
            }
            val seekMs = pcmSeekTargetMs.getAndSet(-1L)
            if (seekMs >= 0L) {
                extractor.seekTo(seekMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                NativeUsbBridge.sysEqReset()
                runCatching { track.flush() }
                pcmPositionSeconds = seekMs / 1000.0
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
                    val neededOut = estimateFloatOutBytes(n, pcmEncoding)
                    if (outDirectBuf.capacity() < neededOut) {
                        outDirectBuf = java.nio.ByteBuffer.allocateDirect(neededOut).order(ByteOrder.LITTLE_ENDIAN)
                    }
                    val frames = NativeUsbBridge.sysEqProcessDirect(
                        byteBuf, 0, n, pcmEncoding, outDirectBuf, channels, liveWaveform
                    )
                    if (frames > 0) {
                        val outBytes = frames * channels * 4
                        outDirectBuf.position(0)
                        outDirectBuf.limit(outBytes)
                        val written = track.write(outDirectBuf, outBytes, AudioTrack.WRITE_BLOCKING)
                        if (written < 0) break
                    }
                } else {
                    byteBuf.limit(n)
                    val samples = pcmBytesToFloat(byteBuf, pcmEncoding) { needed ->
                        if (floatBuf.size < needed) floatBuf = FloatArray(needed)
                        floatBuf
                    }
                    if (samples > 0) {
                        val frames = samples / channels
                        NativeUsbBridge.sysEqProcessFloat(floatBuf, frames, channels)
                        updateInternalWaveform(floatBuf, frames, channels)
                        val written = track.write(floatBuf, 0, frames * channels, AudioTrack.WRITE_BLOCKING)
                        if (written < 0) break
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
        initialChannels: Int,
        initialEncoding: Int
    ) {
        val info = MediaCodec.BufferInfo()
        var sawInputEos = false
        var sawOutputEos = false
        var outChannels = initialChannels
        var outEncoding = initialEncoding
        var outDirectBuf = java.nio.ByteBuffer.allocateDirect(65536).order(ByteOrder.LITTLE_ENDIAN)
        var floatBuf = FloatArray(16384)

        while (pcmRunning.get() && !sawOutputEos) {
            if (isPausedState) {
                try { Thread.sleep(20) } catch (_: InterruptedException) { break }
                continue
            }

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
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        outChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        outEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        val sr = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (sr > 0 && sr != currentSampleRate) {
                            currentSampleRate = sr
                            syncEqToNative(sr)
                        }
                    }
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && outChannels > 0) {
                        val written = if (outBuf.isDirect && NativeUsbBridge.isAvailable) {
                            val neededOut = estimateFloatOutBytes(info.size, outEncoding)
                            if (outDirectBuf.capacity() < neededOut) {
                                outDirectBuf = java.nio.ByteBuffer.allocateDirect(neededOut).order(ByteOrder.LITTLE_ENDIAN)
                            }
                            val frames = NativeUsbBridge.sysEqProcessDirect(
                                outBuf, info.offset, info.size, outEncoding, outDirectBuf, outChannels, liveWaveform
                            )
                            if (frames > 0) {
                                val outBytes = frames * outChannels * 4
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
                                val frames = samples / outChannels
                                NativeUsbBridge.sysEqProcessFloat(floatBuf, frames, outChannels)
                                updateInternalWaveform(floatBuf, frames, outChannels)
                                track.write(floatBuf, 0, frames * outChannels, AudioTrack.WRITE_BLOCKING)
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

    private fun playViaMediaPlayerLocked(uri: Uri, displayName: String): DsdPlaybackStatus? {
        return try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(context, uri)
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
            mp.prepare()
            mp.start()

            mediaPlayer = mp
            durationSeconds = mp.duration.coerceAtLeast(0) / 1000.0
            isPausedState = false
            isEndedState = false

            DiagnosticLog.i(
                TAG,
                "MediaPlayer stream fallback started: $displayName ($currentContainer ${currentSampleRate} Hz / ${currentChannels}ch)"
            )
            getStatusLocked()
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "MediaPlayer fallback failed for $displayName", e)
            stopLocked()
            null
        }
    }

    private fun playDsdAsPcmLocked(uri: Uri, displayName: String, ext: String, sacdTrackIndex: Int): DsdPlaybackStatus? {
        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "Cannot open DSD fd for $displayName", e)
            null
        } ?: return null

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

        val minBuf = AudioTrack.getMinBufferSize(
            outRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(16384)
        val bufBytes = (minBuf * 3).coerceAtLeast(32768)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(outRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "AudioTrack init failed for DSD->PCM at $outRate Hz", e)
            NativeUsbBridge.nativeDsdPcmClose(handle)
            return null
        }

        negotiatedSampleRate = track.sampleRate
        negotiatedEncoding = track.audioFormat
        syncEqToNative(outRate)
        NativeUsbBridge.sysEqReset()

        dsdHandle = handle
        dsdAudioTrack = track
        currentContainer = "DSD→PCM (${ext.uppercase()})"
        currentSampleRate = outRate
        currentChannels = 2
        currentBitsPerSample = 32
        dsdSourceRateHz = dsdRate
        durationSeconds = durSec
        dsdPositionSeconds = 0.0
        isPausedState = false
        isEndedState = false
        dsdRunning.set(true)

        track.play()

        val worker = Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val chunkFrames = 2048
            val pcmBuf = FloatArray(chunkFrames * 2)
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
                val written = track.write(pcmBuf, 0, got * 2, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
                updateInternalWaveform(pcmBuf, got, 2)
                val live = NativeUsbBridge.nativeDsdPcmGetInfo(h)
                if (live.size >= 5) dsdPositionSeconds = live[4]
            }
        }, "HiFi-DSD-PCM")
        dsdThread = worker
        worker.start()

        DiagnosticLog.i(TAG, "System DSD->PCM started: $displayName ($dsdRate Hz -> $outRate Hz 32-bit Float, EQ ZDF SVF 64-bit)")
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
        if (isEndedState) return
        try {
            val ms = (seconds * 1000.0).toInt().coerceIn(0, mp.duration.coerceAtLeast(0))
            mp.seekTo(ms)
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "seekTo($seconds) error", e)
        }
    }

    fun stop() = synchronized(playerLock) {
        stopLocked()
    }

    private fun stopLocked() {
        pcmRunning.set(false)
        pcmThread?.let { t ->
            runCatching { t.interrupt() }
            runCatching { t.join(500) }
        }
        pcmThread = null
        pcmAudioTrack?.let { at ->
            runCatching { at.pause(); at.flush(); at.stop() }
            runCatching { at.release() }
        }
        pcmAudioTrack = null
        pcmPositionSeconds = 0.0
        pcmSeekTargetMs.set(-1L)

        dsdRunning.set(false)
        dsdThread?.let { t ->
            runCatching { t.interrupt() }
            runCatching { t.join(400) }
        }
        dsdThread = null
        dsdAudioTrack?.let { at ->
            runCatching { at.pause(); at.flush(); at.stop() }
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
        liveWaveform.fill(0f)
        isPausedState = false
        isEndedState = false
    }

    fun applyEq(state: EqState) = synchronized(playerLock) {
        currentEqState = state
        syncEqToNative(if (currentSampleRate > 0) currentSampleRate else 48000)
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
        if (pcmAudioTrack != null || dsdAudioTrack != null) {
            java.lang.System.arraycopy(liveWaveform, 0, out, 0, 64)
            return true
        }
        return false
    }

    fun getStatus(): DsdPlaybackStatus = synchronized(playerLock) {
        getStatusLocked()
    }

    private fun getStatusLocked(): DsdPlaybackStatus {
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
