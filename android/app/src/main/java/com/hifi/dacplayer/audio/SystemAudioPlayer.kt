package com.hifi.dacplayer.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.hifi.dacplayer.nativeaudio.DsdPlaybackStatus
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import com.hifi.dacplayer.util.DiagnosticLog
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Información del dispositivo de salida del sistema (Bluetooth, audífonos, altavoz).
 */
data class SystemOutputInfo(
    val isBluetooth: Boolean,
    val badge: String,
    val deviceName: String
)

/**
 * ════════════════════════════════════════════════════════════════════════════
 * SystemAudioPlayer — Reproductor estándar para Bluetooth / Bocinas / Jack
 * ════════════════════════════════════════════════════════════════════════════
 *
 * Se utiliza ÚNICAMENTE cuando NO hay un DAC USB externo en modo exclusivo.
 * Permite reproducir archivos .flac, .wav, .mp3, .m4a, .ogg a través de
 * audífonos Bluetooth (LDAC/aptX/AAC) o la salida del teléfono.
 */
class SystemAudioPlayer(private val context: Context) {

    companion object {
        private const val TAG = "SystemAudioPlayer"
    }

    private val playerLock = Any()

    private var mediaPlayer: MediaPlayer? = null
    private var dsdAudioTrack: AudioTrack? = null
    private var dsdHandle: Long = 0L
    private var dsdThread: Thread? = null
    private val dsdRunning = AtomicBoolean(false)
    @Volatile private var dsdPositionSeconds: Double = 0.0
    @Volatile private var dsdSourceRateHz: Int = 0
    private val liveWaveform = FloatArray(64)
    private var visualizer: Visualizer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var currentEqState: EqState = EqState()
    private var currentContainer: String = "PCM"
    private var currentSampleRate: Int = 0
    private var currentChannels: Int = 2
    private var currentBitsPerSample: Int = 16
    private var durationSeconds: Double = 0.0
    @Volatile private var isPausedState: Boolean = false
    @Volatile private var isEndedState: Boolean = false

    val isActive: Boolean
        get() = synchronized(playerLock) { (mediaPlayer != null || dsdAudioTrack != null) && !isEndedState }

    /**
     * Detecta el dispositivo de salida de audio activo en Android
     * (Bluetooth A2DP / BLE Audio, audífonos cableados o altavoz).
     */
    fun detectActiveOutput(): SystemOutputInfo {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return SystemOutputInfo(false, "SYSTEM OUTPUT", "Phone Speaker")

        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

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
     * Abre y reproduce un archivo de audio (FLAC, WAV, MP3, M4A, OGG) por la
     * salida de audio del sistema (Bluetooth / audífonos / altavoz).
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

            attachAndApplyEq(mp.audioSessionId)
            attachVisualizerLocked(mp.audioSessionId)

            DiagnosticLog.i(
                TAG,
                "System playback started: $displayName ($currentContainer ${currentSampleRate} Hz / ${currentChannels}ch)"
            )
            getStatusLocked()
        } catch (e: Exception) {
            DiagnosticLog.e(TAG, "SystemAudioPlayer failed for $displayName", e)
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
        attachAndApplyEq(track.audioSessionId)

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
                val written = track.write(pcmBuf, 0, got * 2, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
                val bins = 64
                for (b in 0 until bins) {
                    val idx = ((b * got) / bins).coerceIn(0, got - 1)
                    val s = (pcmBuf[idx * 2] + pcmBuf[idx * 2 + 1]) * 0.5f
                    liveWaveform[b] = s.coerceIn(-1f, 1f)
                }
                val live = NativeUsbBridge.nativeDsdPcmGetInfo(h)
                if (live.size >= 5) dsdPositionSeconds = live[4]
            }
        }, "HiFi-DSD-PCM")
        dsdThread = worker
        worker.start()

        DiagnosticLog.i(TAG, "System DSD->PCM started: $displayName ($dsdRate Hz -> $outRate Hz 32-bit Float)")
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
            runCatching { dsdAudioTrack?.flush() }
        }
        ok
    }

    fun setPaused(paused: Boolean) = synchronized(playerLock) {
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
        if (dsdHandle != 0L) {
            val target = seconds.coerceIn(0.0, durationSeconds.coerceAtLeast(0.0))
            if (NativeUsbBridge.nativeDsdPcmSeek(dsdHandle, target)) {
                dsdPositionSeconds = target
                isEndedState = false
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
        releaseVisualizerLocked()
        releaseEq()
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
        isPausedState = false
        isEndedState = false
    }

    fun applyEq(state: EqState) = synchronized(playerLock) {
        currentEqState = state
        val sessionId = mediaPlayer?.audioSessionId ?: dsdAudioTrack?.audioSessionId ?: return
        if (isEndedState) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!state.enabled) {
                releaseEq()
                return
            }
            if (dynamicsProcessing == null) {
                attachAndApplyEq(sessionId)
            } else {
                updateDynamicsProcessing(state)
            }
        }
    }

    private fun attachAndApplyEq(audioSessionId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !currentEqState.enabled) return
        try {
            releaseEq()
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                1,
                true, 10,   // preEq 10 bandas
                false, 0,   // mbc
                false, 0,   // postEq
                false       // limiter
            ).build()
            val dp = DynamicsProcessing(0, audioSessionId, cfg)
            dp.enabled = true
            dynamicsProcessing = dp
            updateDynamicsProcessing(currentEqState)
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "System DynamicsProcessing EQ unavailable: ${e.message}")
        }
    }

    private fun updateDynamicsProcessing(state: EqState) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val dp = dynamicsProcessing ?: return
        try {
            dp.setInputGainAllChannelsTo(state.preampDb.toFloat())
            val eq = DynamicsProcessing.Eq(true, true, 10)
            for (i in 0 until 10) {
                val b = state.bands[i]
                val bandGain = if (b.enabled) b.gainDb.toFloat() else 0f
                val cutoff = when (i) {
                    0 -> 45f
                    9 -> 20000f
                    else -> (b.freqHz * 1.35).toFloat().coerceIn(50f, 19500f)
                }
                val eqBand = DynamicsProcessing.EqBand(b.enabled, cutoff, bandGain)
                eq.setBand(i, eqBand)
            }
            dp.setPreEqAllChannelsTo(eq)
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "updateDynamicsProcessing failed: ${e.message}")
        }
    }

    private fun releaseEq() {
        try {
            dynamicsProcessing?.release()
        } catch (_: Exception) {
        }
        dynamicsProcessing = null
    }

    fun ensureVisualizerAttached() = synchronized(playerLock) {
        val mp = mediaPlayer ?: return
        if (isEndedState || visualizer != null) return
        attachVisualizerLocked(mp.audioSessionId)
    }

    private fun attachVisualizerLocked(audioSessionId: Int) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            releaseVisualizerLocked()
            val minSize = Visualizer.getCaptureSizeRange()[0].coerceAtLeast(128)
            val vis = Visualizer(audioSessionId).apply {
                captureSize = minSize
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (waveform == null || waveform.isEmpty()) return
                            val step = (waveform.size / 64).coerceAtLeast(1)
                            for (i in 0 until 64) {
                                val idx = (i * step).coerceAtMost(waveform.lastIndex)
                                val signed = (waveform[idx].toInt() and 0xFF) - 128
                                liveWaveform[i] = (signed / 128f).coerceIn(-1f, 1f)
                            }
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) = Unit
                    },
                    (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(10000),
                    true,
                    false
                )
                enabled = true
            }
            visualizer = vis
        } catch (e: Exception) {
            DiagnosticLog.w(TAG, "Visualizer unavailable: ${e.message}")
            releaseVisualizerLocked()
        }
    }

    private fun releaseVisualizerLocked() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
        }
        visualizer = null
    }

    fun getWaveform(out: FloatArray): Boolean {
        if (out.size < 64 || isPausedState || isEndedState) return false
        if (dsdAudioTrack != null || visualizer != null) {
            java.lang.System.arraycopy(liveWaveform, 0, out, 0, 64)
            return true
        }
        return false
    }

    fun getStatus(): DsdPlaybackStatus = synchronized(playerLock) {
        getStatusLocked()
    }

    private fun getStatusLocked(): DsdPlaybackStatus {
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
                pcmSampleRate = currentSampleRate,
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
