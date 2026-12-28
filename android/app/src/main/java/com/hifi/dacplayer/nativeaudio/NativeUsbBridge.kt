package com.hifi.dacplayer.nativeaudio

import android.util.Log
import org.json.JSONObject

/**
 * ════════════════════════════════════════════════════════════════════════════
 * Modelos tipados de capacidades UAC2 parseadas en C++
 * ════════════════════════════════════════════════════════════════════════════
 */

data class Uac2OutputFormat(
    val interfaceNumber: Int,
    val altSetting: Int,
    val endpointAddress: Int,
    val channels: Int,
    val subslotSize: Int,
    val bitResolution: Int,
    val isPcm: Boolean,
    val isDsdRaw: Boolean,
    val maxPacketSize: Int,
    val description: String
)

data class Uac2ClockSource(
    val clockId: Int,
    val isInternal: Boolean,
    val isProgrammable: Boolean,
    val isContinuous: Boolean,
    val minRate: Int = 0,
    val maxRate: Int = 0,
    val rateStep: Int = 0,
    val discreteRates: List<Int> = emptyList()
)

data class Uac2HwVolumeInfo(
    val supported: Boolean = false,
    val unitId: Int = 0,
    val minDb: Double = -60.0,
    val maxDb: Double = 0.0,
    val stepDb: Double = 0.5,
    val curDb: Double = 0.0
)

data class Uac2Capabilities(
    val vendorId: Int,
    val productId: Int,
    val bcdUsb: String,
    val uacVersion: Int,
    val supportsDsd: Boolean,
    val supportsHiRes: Boolean,
    val maxSampleRate: Int,
    val maxBitDepth: Int,
    val maxChannels: Int,
    val outputFormats: List<Uac2OutputFormat>,
    val clockSources: List<Uac2ClockSource>,
    val hwVolume: Uac2HwVolumeInfo = Uac2HwVolumeInfo()
) {
    /** Lista consolidada y ordenada de todos los sample rates reportados. */
    val allSampleRates: List<Int>
        get() = clockSources.flatMap { it.discreteRates }.distinct().sorted()

    /** Sample rate máximo formateado (ej: "384 kHz" o "44.1 kHz"). */
    val formattedMaxSampleRate: String
        get() = formatSampleRate(maxSampleRate)

    companion object {
        fun formatSampleRate(hz: Int): String {
            if (hz <= 0) return "Unknown"
            return if (hz % 1000 == 0) {
                "${hz / 1000} kHz"
            } else {
                String.format("%.1f kHz", hz / 1000.0)
            }
        }
    }
}

/**
 * Snapshot en tiempo real de las métricas del motor USB isócrono (Fase 3).
 */
data class AudioEngineStats(
    val running: Boolean = false,
    val testToneActive: Boolean = false,
    val isDop: Boolean = false,
    val isDsdRaw: Boolean = false,
    val targetSampleRate: Int = 0,
    val feedbackRateHz: Int = 0,
    val sourceBitDepth: Int = 0,
    val dacBitResolution: Int = 0,
    val dacSubslotBytes: Int = 0,
    val channels: Int = 0,
    val activeInterface: Int = 0,
    val activeAltSetting: Int = 0,
    val endpointAddress: Int = 0,
    val bufferFillRatio: Float = 0f,
    val framesTransmitted: Long = 0L,
    val urbsCompleted: Long = 0L,
    val underrunEvents: Long = 0L
)

/** Metadatos de un archivo DSD (.dsf / .dff) parseado en C++ (Fase 4). */
data class DsdTrackInfo(
    val container: String,
    val dsdLabel: String,
    val dsdSampleRate: Int,
    val dopPcmRate: Int,
    val channels: Int,
    val lsbFirst: Boolean,
    val durationSeconds: Double,
    val totalSamplesPerChannel: Long
) {
    val formattedDsdRate: String
        get() = String.format("%.4f MHz", dsdSampleRate / 1_000_000.0)
}

/** Estado vivo de reproducción DSD (DoP / Nativo Raw) o WAV PCM (Fase 4 & 6). */
data class DsdPlaybackStatus(
    val state: String = "IDLE",
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val container: String = "",
    val dsdLabel: String = "",
    val dsdSampleRate: Int = 0,
    val dopPcmRate: Int = 0,
    val nativeDsd: Boolean = false,
    val pcmSampleRate: Int = 0,
    val pcmBitsPerSample: Int = 0,
    val channels: Int = 0
) {
    val isPlaying: Boolean get() = state == "PLAYING"
    val isPaused: Boolean get() = state == "PAUSED"
    val isActive: Boolean get() = isPlaying || isPaused
    val isWav: Boolean get() = container == "WAV"
    val isFlac: Boolean get() = container == "FLAC"
    val isPcmContainer: Boolean get() = isWav || isFlac
    val isSacdIso: Boolean get() = container == "SACD ISO"
}

/** Pista individual dentro de una imagen SACD ISO (Fase 7). */
data class SacdTrackItem(
    val index: Int,
    val number: Int,
    val title: String,
    val performer: String,
    val durationSeconds: Double
)

/** Metadatos y tracklist completa de un disco SACD ISO (Fase 7). */
data class SacdAlbumInfo(
    val albumTitle: String,
    val albumArtist: String,
    val isDst: Boolean,
    val activeTrackIndex: Int,
    val tracks: List<SacdTrackItem>
)

/**
 * ════════════════════════════════════════════════════════════════════════════
 * NativeUsbBridge — Wrapper Kotlin sobre libhifi_native.so (JNI / C++20)
 * ════════════════════════════════════════════════════════════════════════════
 *
 * Responsabilidades:
 *  - Cargar la librería nativa `hifi_native`.
 *  - Enviar el `fd` USB a C++ para abrir el dispositivo y parsear
 *    descriptores UAC2 (AudioControl, AudioStreaming, Clock Sources).
 *  - Deserializar el JSON de capacidades UAC2 devuelto por C++.
 *  - Exponer lectura/escritura de sample rate (GET_CUR / SET_CUR).
 */
object NativeUsbBridge {

    private const val TAG = "NativeUsbBridge"

    @Volatile
    private var libraryLoaded = false

    init {
        try {
            System.loadLibrary("hifi_native")
            libraryLoaded = true
            Log.i(TAG, "Loaded native library: hifi_native")
        } catch (e: UnsatisfiedLinkError) {
            libraryLoaded = false
            Log.e(TAG, "Failed to load native library hifi_native", e)
        }
    }

    val isAvailable: Boolean
        get() = libraryLoaded

    // ─────────────────────────────────────────────────────────────────────
    // Declaraciones JNI (implementadas en app/src/main/cpp/jni_bridge.cpp)
    // ─────────────────────────────────────────────────────────────────────

    private external fun nativeOpenDevice(fd: Int, rawDescriptors: ByteArray?): Boolean
    private external fun nativeGetCapabilitiesJson(): String?
    private external fun nativeCloseDevice()
    private external fun nativeSetSampleRate(clockId: Int, sampleRate: Int): Boolean
    private external fun nativeGetSampleRate(clockId: Int): Int
    private external fun nativeGetDiagnosticLog(): String?

    // Fase 3: Motor de audio USB isócrono + RingBuffer lock-free
    private external fun nativeStartStream(
        sampleRate: Int,
        bitDepth: Int,
        channels: Int,
        isDop: Boolean
    ): Boolean

    private external fun nativeStopStream()

    private external fun nativeWritePcm(
        pcmBuffer: ByteArray,
        byteOffset: Int,
        frameCount: Int,
        bytesPerSample: Int,
        channels: Int
    ): Int

    private external fun nativeStartTestTone(
        sampleRate: Int,
        bitDepth: Int,
        frequencyHz: Double
    ): Boolean

    private external fun nativeGetEngineStatsJson(): String?
    private external fun nativeConfigureEq(
        enabled: Boolean,
        preampDb: Double,
        bandTypes: IntArray,
        bandFreqs: DoubleArray,
        bandGains: DoubleArray,
        bandQs: DoubleArray,
        bandEnabled: BooleanArray
    )

    // Fase 4, 6 & 7: Decodificación DSD (.dsf / .dff / SACD .iso), WAV y FLAC
    private external fun nativePlayDsdFile(fileFd: Int): String?
    private external fun nativePlayAudioFile(fileFd: Int): String?
    private external fun nativePlayAudioFileTrack(fileFd: Int, trackIndex: Int): String?
    private external fun nativeGetSacdAlbumJson(): String?
    private external fun nativeSetDsdPaused(paused: Boolean)
    private external fun nativeSeekDsd(positionSeconds: Double): Boolean
    private external fun nativeStopDsd()
    private external fun nativeGetDsdStatusJson(): String?
    private external fun nativeSetHardwareVolume(volumePercent: Int, muted: Boolean): Double
    private external fun nativeSetSoftwareVolume(linearGain: Double, muted: Boolean)

    // ─────────────────────────────────────────────────────────────────────
    // API pública segura para Kotlin
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Abre el dispositivo USB en la capa nativa usando el file descriptor
     * de Android y parsea sus capacidades UAC2.
     *
     * @param fd File descriptor de UsbDeviceConnection.fileDescriptor
     * @return [Uac2Capabilities] parseadas, o null si falló la carga/parseo
     */
    fun openAndInspect(fd: Int, rawDescriptors: ByteArray? = null): Uac2Capabilities? {
        if (!libraryLoaded) {
            Log.e(TAG, "Native library not loaded; skipping UAC2 inspection")
            return null
        }
        if (fd < 0) {
            Log.e(TAG, "Invalid fd ($fd)")
            return null
        }

        val opened = nativeOpenDevice(fd, rawDescriptors)
        val json = nativeGetCapabilitiesJson()

        if (!opened) {
            Log.w(TAG, "nativeOpenDevice(fd=$fd) returned false (partial JSON=${json != null})")
        }

        if (json.isNullOrBlank()) {
            return null
        }

        return try {
            parseCapabilitiesJson(json)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse UAC2 capabilities JSON", e)
            null
        }
    }

    /**
     * Libera la sesión nativa. Llamar ANTES de UsbDeviceConnection.close().
     */
    fun closeDevice() {
        if (!libraryLoaded) return
        nativeCloseDevice()
    }

    fun getDiagnosticLog(): String {
        if (!libraryLoaded) return "(libhifi_native.so not loaded)"
        return nativeGetDiagnosticLog().orEmpty()
    }

    fun configureEq(
        enabled: Boolean,
        preampDb: Double,
        bandTypes: IntArray,
        bandFreqs: DoubleArray,
        bandGains: DoubleArray,
        bandQs: DoubleArray,
        bandEnabled: BooleanArray
    ) {
        if (!libraryLoaded) return
        nativeConfigureEq(enabled, preampDb, bandTypes, bandFreqs, bandGains, bandQs, bandEnabled)
    }

    /**
     * Cambia el sample rate del DAC mediante UAC2 SET_CUR.
     */
    fun setSampleRate(clockId: Int, sampleRateHz: Int): Boolean {
        if (!libraryLoaded) return false
        return nativeSetSampleRate(clockId, sampleRateHz)
    }

    /**
     * Consulta el sample rate actual del DAC mediante UAC2 GET_CUR.
     * @return Frecuencia en Hz o -1 si falla.
     */
    fun getSampleRate(clockId: Int): Int {
        if (!libraryLoaded) return -1
        return nativeGetSampleRate(clockId)
    }

    // ─────────────────────────────────────────────────────────────────────
    // API pública Fase 3 — Motor de Streaming Isócrono UAC2
    // ─────────────────────────────────────────────────────────────────────

    fun startStream(
        sampleRate: Int,
        bitDepth: Int,
        channels: Int = 2,
        isDop: Boolean = false
    ): Boolean {
        if (!libraryLoaded) return false
        return nativeStartStream(sampleRate, bitDepth, channels, isDop)
    }

    fun stopStream() {
        if (!libraryLoaded) return
        nativeStopStream()
    }

    fun writePcm(
        pcmBuffer: ByteArray,
        frameCount: Int,
        bytesPerSample: Int,
        channels: Int = 2,
        byteOffset: Int = 0
    ): Int {
        if (!libraryLoaded) return 0
        return nativeWritePcm(pcmBuffer, byteOffset, frameCount, bytesPerSample, channels)
    }

    fun startTestTone(
        sampleRate: Int,
        bitDepth: Int = 24,
        frequencyHz: Double = 440.0
    ): Boolean {
        if (!libraryLoaded) return false
        return nativeStartTestTone(sampleRate, bitDepth, frequencyHz)
    }

    private val statsScratch = LongArray(17)
    private external fun nativeFillEngineStats(outArr: LongArray): Boolean

    fun getEngineStats(): AudioEngineStats? {
        if (!libraryLoaded) return null
        synchronized(statsScratch) {
            if (!nativeFillEngineStats(statsScratch)) return null
            return AudioEngineStats(
                running = statsScratch[0] != 0L,
                testToneActive = statsScratch[1] != 0L,
                isDop = statsScratch[2] != 0L,
                isDsdRaw = statsScratch[3] != 0L,
                targetSampleRate = statsScratch[4].toInt(),
                feedbackRateHz = statsScratch[5].toInt(),
                sourceBitDepth = statsScratch[6].toInt(),
                dacBitResolution = statsScratch[7].toInt(),
                dacSubslotBytes = statsScratch[8].toInt(),
                channels = statsScratch[9].toInt(),
                activeInterface = statsScratch[10].toInt(),
                activeAltSetting = statsScratch[11].toInt(),
                endpointAddress = statsScratch[12].toInt(),
                bufferFillRatio = (statsScratch[13] / 1_000_000f).coerceIn(0f, 1f),
                framesTransmitted = statsScratch[14],
                urbsCompleted = statsScratch[15],
                underrunEvents = statsScratch[16]
            )
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // API pública Fase 4 — Reproducción DSD (.dsf / .dff) vía DoP v1.1
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Inicia la reproducción DoP v1.1 de un archivo .dsf o .dff a partir de
     * su file descriptor POSIX (ej. ParcelFileDescriptor.fd). C++ duplica
     * internamente el fd, por lo que Kotlin puede cerrar su ParcelFileDescriptor
     * al retornar de esta llamada.
     */
    fun playDsdFile(fileFd: Int): DsdTrackInfo? {
        if (!libraryLoaded || fileFd < 0) return null
        val json = nativePlayDsdFile(fileFd) ?: return null
        return try {
            val obj = JSONObject(json)
            DsdTrackInfo(
                container = obj.optString("container"),
                dsdLabel = obj.optString("dsdLabel"),
                dsdSampleRate = obj.optInt("dsdSampleRate"),
                dopPcmRate = obj.optInt("dopPcmRate"),
                channels = obj.optInt("channels"),
                lsbFirst = obj.optBoolean("lsbFirst"),
                durationSeconds = obj.optDouble("durationSeconds", 0.0),
                totalSamplesPerChannel = obj.optLong("totalSamplesPerChannel")
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse DsdTrackInfo JSON", e)
            null
        }
    }

    fun setDsdPaused(paused: Boolean) {
        if (!libraryLoaded) return
        nativeSetDsdPaused(paused)
    }

    fun seekDsd(positionSeconds: Double): Boolean {
        if (!libraryLoaded) return false
        return nativeSeekDsd(positionSeconds)
    }

    fun stopDsd() {
        if (!libraryLoaded) return
        nativeStopDsd()
    }

    /**
     * Auto-detecta y reproduce .dsf / .dff / SACD .iso / .flac / .wav.
     * Si es SACD .iso, [trackIndex] selecciona la pista 0-based del disco.
     */
    fun playAudioFile(fileFd: Int, trackIndex: Int = 0): DsdPlaybackStatus? {
        if (!libraryLoaded || fileFd < 0) return null
        val json = nativePlayAudioFileTrack(fileFd, trackIndex) ?: return null
        return parsePlaybackStatusJson(json)
    }

    /**
     * Devuelve la lista de pistas del SACD ISO actualmente cargado (o null si no es un ISO).
     */
    fun getSacdAlbum(): SacdAlbumInfo? {
        if (!libraryLoaded) return null
        val json = nativeGetSacdAlbumJson() ?: return null
        return try {
            val root = JSONObject(json)
            val arr = root.optJSONArray("tracks")
            val tracks = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val t = arr.getJSONObject(i)
                        add(
                            SacdTrackItem(
                                index = t.optInt("index", i),
                                number = t.optInt("number", i + 1),
                                title = t.optString("title", "Track ${i + 1}"),
                                performer = t.optString("performer", ""),
                                durationSeconds = t.optDouble("durationSeconds", 0.0)
                            )
                        )
                    }
                }
            }
            SacdAlbumInfo(
                albumTitle = root.optString("albumTitle", "SACD ISO"),
                albumArtist = root.optString("albumArtist", ""),
                isDst = root.optBoolean("isDst", false),
                activeTrackIndex = root.optInt("activeTrackIndex", 0),
                tracks = tracks
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse SacdAlbumInfo JSON", e)
            null
        }
    }

    fun getDsdStatus(): DsdPlaybackStatus? {
        if (!libraryLoaded) return null
        val json = nativeGetDsdStatusJson() ?: return null
        return parsePlaybackStatusJson(json)
    }

    fun setHardwareVolume(volumePercent: Int, muted: Boolean): Double {
        if (!libraryLoaded) return -999.0
        return nativeSetHardwareVolume(volumePercent, muted)
    }

    fun setSoftwareVolume(linearGain: Double, muted: Boolean) {
        if (!libraryLoaded) return
        nativeSetSoftwareVolume(linearGain, muted)
    }

    private fun parsePlaybackStatusJson(json: String): DsdPlaybackStatus? {
        return try {
            val obj = JSONObject(json)
            DsdPlaybackStatus(
                state = obj.optString("state", "IDLE"),
                positionSeconds = obj.optDouble("positionSeconds", 0.0),
                durationSeconds = obj.optDouble("durationSeconds", 0.0),
                container = obj.optString("container"),
                dsdLabel = obj.optString("dsdLabel"),
                dsdSampleRate = obj.optInt("dsdSampleRate"),
                dopPcmRate = obj.optInt("dopPcmRate"),
                nativeDsd = obj.optBoolean("nativeDsd", false),
                pcmSampleRate = obj.optInt("sampleRate"),
                pcmBitsPerSample = obj.optInt("bitsPerSample"),
                channels = obj.optInt("channels")
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse DsdPlaybackStatus JSON", e)
            null
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Deserialización JSON (sin dependencias externas)
    // ─────────────────────────────────────────────────────────────────────

    private fun parseCapabilitiesJson(rawJson: String): Uac2Capabilities {
        val root = JSONObject(rawJson)

        val formatsJson = root.optJSONArray("outputFormats")
        val formats = buildList {
            if (formatsJson != null) {
                for (i in 0 until formatsJson.length()) {
                    val f = formatsJson.getJSONObject(i)
                    add(
                        Uac2OutputFormat(
                            interfaceNumber = f.optInt("interface"),
                            altSetting = f.optInt("altSetting"),
                            endpointAddress = f.optInt("endpointAddress"),
                            channels = f.optInt("channels"),
                            subslotSize = f.optInt("subslotSize"),
                            bitResolution = f.optInt("bitResolution"),
                            isPcm = f.optBoolean("isPcm"),
                            isDsdRaw = f.optBoolean("isDsdRaw"),
                            maxPacketSize = f.optInt("maxPacketSize"),
                            description = f.optString("description")
                        )
                    )
                }
            }
        }

        val clocksJson = root.optJSONArray("clockSources")
        val clocks = buildList {
            if (clocksJson != null) {
                for (i in 0 until clocksJson.length()) {
                    val c = clocksJson.getJSONObject(i)
                    val ratesJson = c.optJSONArray("discreteRates")
                    val discreteRates = buildList {
                        if (ratesJson != null) {
                            for (j in 0 until ratesJson.length()) {
                                add(ratesJson.getInt(j))
                            }
                        }
                    }
                    add(
                        Uac2ClockSource(
                            clockId = c.optInt("clockId"),
                            isInternal = c.optBoolean("isInternal"),
                            isProgrammable = c.optBoolean("isProgrammable"),
                            isContinuous = c.optBoolean("isContinuous"),
                            minRate = c.optInt("minRate", 0),
                            maxRate = c.optInt("maxRate", 0),
                            rateStep = c.optInt("rateStep", 0),
                            discreteRates = discreteRates
                        )
                    )
                }
            }
        }

        val hwObj = root.optJSONObject("hwVolume")
        val hwVol = if (hwObj != null) {
            Uac2HwVolumeInfo(
                supported = hwObj.optBoolean("supported", false),
                unitId = hwObj.optInt("unitId", 0),
                minDb = hwObj.optDouble("minDb", -60.0),
                maxDb = hwObj.optDouble("maxDb", 0.0),
                stepDb = hwObj.optDouble("stepDb", 0.5),
                curDb = hwObj.optDouble("curDb", 0.0)
            )
        } else {
            Uac2HwVolumeInfo()
        }

        return Uac2Capabilities(
            vendorId = root.optInt("vendorId"),
            productId = root.optInt("productId"),
            bcdUsb = root.optString("bcdUsb", "2.0"),
            uacVersion = root.optInt("uacVersion", 0),
            supportsDsd = root.optBoolean("supportsDsd"),
            supportsHiRes = root.optBoolean("supportsHiRes"),
            maxSampleRate = root.optInt("maxSampleRate"),
            maxBitDepth = root.optInt("maxBitDepth"),
            maxChannels = root.optInt("maxChannels"),
            outputFormats = formats,
            clockSources = clocks,
            hwVolume = hwVol
        )
    }

    // ── Decodificador nativo DSD -> PCM Float (Bluetooth / Bocinas / DAC sin DSD) ──
    fun probeSacdIso(fileFd: Int): String? {
        if (!libraryLoaded || fileFd < 0) return null
        return nativeProbeSacdIso(fileFd)
    }

    private external fun nativeProbeSacdIso(fileFd: Int): String?
    external fun nativeDsdPcmOpen(fd: Int, formatHint: String, sacdTrackIndex: Int): Long
    external fun nativeDsdPcmGetInfo(handle: Long): DoubleArray
    external fun nativeDsdPcmReadFloat(handle: Long, outBuffer: FloatArray, maxFrames: Int): Int
    external fun nativeDsdPcmSeek(handle: Long, seconds: Double): Boolean
    external fun nativeDsdPcmGetSacdJson(handle: Long): String
    external fun nativeDsdPcmSelectSacdTrack(handle: Long, trackIndex: Int): Boolean
    external fun nativeDsdPcmSetOutputRate(handle: Long, targetRate: Int)
    external fun nativeDsdPcmClose(handle: Long)
    external fun nativeGetWaveform(outBuffer: FloatArray)

    // ── Decodificador nativo FLAC -> PCM Float/16-bit (dr_flac + Resampler + EQ) ──
    private external fun nativeFlacPcmOpen(fd: Int): Long
    private external fun nativeFlacPcmGetInfo(handle: Long): DoubleArray
    private external fun nativeFlacPcmGetPositionSec(handle: Long): Double
    private external fun nativeFlacPcmSetOutputRate(handle: Long, targetRate: Int)
    private external fun nativeFlacPcmReadDirect(
        handle: Long,
        outBuffer: java.nio.ByteBuffer,
        maxOutFrames: Int,
        outIs16Bit: Boolean,
        outWave64: FloatArray?
    ): Int
    private external fun nativeFlacPcmSeek(handle: Long, seconds: Double): Boolean
    private external fun nativeFlacPcmClose(handle: Long)

    fun flacPcmOpen(fd: Int): Long {
        if (!libraryLoaded || fd < 0) return 0L
        return nativeFlacPcmOpen(fd)
    }

    fun flacPcmGetInfo(handle: Long): DoubleArray {
        if (!libraryLoaded || handle == 0L) return DoubleArray(6)
        return nativeFlacPcmGetInfo(handle)
    }

    fun flacPcmGetPositionSec(handle: Long): Double {
        if (!libraryLoaded || handle == 0L) return 0.0
        return nativeFlacPcmGetPositionSec(handle)
    }

    fun flacPcmSetOutputRate(handle: Long, targetRate: Int) {
        if (!libraryLoaded || handle == 0L || targetRate <= 0) return
        nativeFlacPcmSetOutputRate(handle, targetRate)
    }

    fun flacPcmReadDirect(
        handle: Long,
        outBuffer: java.nio.ByteBuffer,
        maxOutFrames: Int,
        outIs16Bit: Boolean,
        outWave64: FloatArray?
    ): Int {
        if (!libraryLoaded || handle == 0L || !outBuffer.isDirect || maxOutFrames <= 0) return 0
        return nativeFlacPcmReadDirect(handle, outBuffer, maxOutFrames, outIs16Bit, outWave64)
    }

    fun flacPcmSeek(handle: Long, seconds: Double): Boolean {
        if (!libraryLoaded || handle == 0L) return false
        return nativeFlacPcmSeek(handle, seconds)
    }

    fun flacPcmClose(handle: Long) {
        if (!libraryLoaded || handle == 0L) return
        nativeFlacPcmClose(handle)
    }

    // ── EQ Paramétrico 64-bit ZDF SVF + Resampler para ruta Sistema / Bluetooth ──
    private external fun nativeSetEqSoloBand(bandIdx: Int)
    private external fun nativeSysEqSetSoloBand(bandIdx: Int)
    private external fun nativeSysEqSetSampleRate(sampleRate: Int)
    private external fun nativeSysEqReset()
    private external fun nativeSysResamplerConfigure(srcRate: Int, outRate: Int, outChannels: Int)
    private external fun nativeSysEqConfigure(
        enabled: Boolean,
        preampDb: Double,
        bandTypes: IntArray,
        bandFreqs: DoubleArray,
        bandGains: DoubleArray,
        bandQs: DoubleArray,
        bandEnabled: BooleanArray
    )
    private external fun nativeSysEqProcessFloat(
        pcmBuffer: FloatArray,
        frameCount: Int,
        channels: Int
    )
    private external fun nativeSysEqProcessDirect(
        inBuffer: java.nio.ByteBuffer,
        inOffset: Int,
        inSizeBytes: Int,
        pcmEncoding: Int,
        outFloatBuffer: java.nio.ByteBuffer,
        inChannels: Int,
        outChannels: Int,
        outIs16Bit: Boolean,
        outWave64: FloatArray?
    ): Int

    fun setEqSoloBand(bandIdx: Int) {
        if (!libraryLoaded) return
        nativeSetEqSoloBand(bandIdx)
        nativeSysEqSetSoloBand(bandIdx)
    }

    fun sysEqSetSampleRate(sampleRate: Int) {
        if (!libraryLoaded || sampleRate <= 0) return
        nativeSysEqSetSampleRate(sampleRate)
    }

    fun sysEqReset() {
        if (!libraryLoaded) return
        nativeSysEqReset()
    }

    fun sysResamplerConfigure(srcRate: Int, outRate: Int, outChannels: Int) {
        if (!libraryLoaded || srcRate <= 0 || outRate <= 0 || outChannels <= 0) return
        nativeSysResamplerConfigure(srcRate, outRate, outChannels)
    }

    fun sysEqConfigure(
        enabled: Boolean,
        preampDb: Double,
        bandTypes: IntArray,
        bandFreqs: DoubleArray,
        bandGains: DoubleArray,
        bandQs: DoubleArray,
        bandEnabled: BooleanArray
    ) {
        if (!libraryLoaded) return
        nativeSysEqConfigure(enabled, preampDb, bandTypes, bandFreqs, bandGains, bandQs, bandEnabled)
    }

    fun sysEqProcessFloat(pcmBuffer: FloatArray, frameCount: Int, channels: Int) {
        if (!libraryLoaded || frameCount <= 0 || channels <= 0) return
        nativeSysEqProcessFloat(pcmBuffer, frameCount, channels)
    }

    fun sysEqProcessDirect(
        inBuffer: java.nio.ByteBuffer,
        inOffset: Int,
        inSizeBytes: Int,
        pcmEncoding: Int,
        outFloatBuffer: java.nio.ByteBuffer,
        inChannels: Int,
        outChannels: Int,
        outIs16Bit: Boolean,
        outWave64: FloatArray?
    ): Int {
        if (!libraryLoaded || !inBuffer.isDirect || !outFloatBuffer.isDirect ||
            inSizeBytes <= 0 || inChannels <= 0 || outChannels <= 0) {
            return 0
        }
        return nativeSysEqProcessDirect(
            inBuffer, inOffset, inSizeBytes, pcmEncoding, outFloatBuffer,
            inChannels, outChannels, outIs16Bit, outWave64
        )
    }
}
