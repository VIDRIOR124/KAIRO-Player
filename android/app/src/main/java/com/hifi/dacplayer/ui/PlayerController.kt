package com.hifi.dacplayer.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import com.hifi.dacplayer.audio.EqBand
import com.hifi.dacplayer.audio.EqPreferencesStore
import com.hifi.dacplayer.audio.EqPresets
import com.hifi.dacplayer.audio.EqState
import com.hifi.dacplayer.audio.SystemAudioPlayer
import com.hifi.dacplayer.audio.SystemOutputInfo
import com.hifi.dacplayer.connect.ConnectHostBridge
import com.hifi.dacplayer.connect.ConnectPeer
import com.hifi.dacplayer.connect.HiFiConnectService
import com.hifi.dacplayer.connect.LastFmScrobbler
import com.hifi.dacplayer.connect.LastFmStatus
import com.hifi.dacplayer.connect.OpenedTrackStream
import com.hifi.dacplayer.connect.RemoteDeviceSnapshot
import com.hifi.dacplayer.connect.RemoteLibraryItem
import com.hifi.dacplayer.connect.SavedPeer
import com.hifi.dacplayer.dsp.AutoEqRepository
import com.hifi.dacplayer.dsp.AutoEqSearchResult
import com.hifi.dacplayer.library.AudioQualityBadge
import com.hifi.dacplayer.library.CueSheetAlbum
import com.hifi.dacplayer.library.CueSheetParser
import com.hifi.dacplayer.library.LibraryTrack
import com.hifi.dacplayer.widget.HiFiWidgetProvider
import com.hifi.dacplayer.library.LrclibCandidate
import com.hifi.dacplayer.library.LyricsLoader
import com.hifi.dacplayer.library.LyricsRequest
import com.hifi.dacplayer.library.MusicLibraryManager
import com.hifi.dacplayer.library.RepeatMode
import com.hifi.dacplayer.library.SavedFolder
import com.hifi.dacplayer.library.ShuffleMode
import com.hifi.dacplayer.library.TrackLyrics
import com.hifi.dacplayer.library.TrackPlayStats
import com.hifi.dacplayer.library.UserCollectionsStore
import com.hifi.dacplayer.library.UserPlaylist
import com.hifi.dacplayer.nativeaudio.AudioEngineStats
import com.hifi.dacplayer.nativeaudio.DsdPlaybackStatus
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import com.hifi.dacplayer.nativeaudio.SacdAlbumInfo
import com.hifi.dacplayer.nativeaudio.Uac2Capabilities
import com.hifi.dacplayer.radio.RadioRepository
import com.hifi.dacplayer.radio.RadioStation
import com.hifi.dacplayer.repo.DownloadStatus
import com.hifi.dacplayer.repo.MusicRepoManager
import com.hifi.dacplayer.repo.MusicRepository
import com.hifi.dacplayer.repo.RemoteTrack
import com.hifi.dacplayer.repo.TrackDownloadState
import com.hifi.dacplayer.service.HiFiPlaybackService
import com.hifi.dacplayer.update.AppUpdateManager
import com.hifi.dacplayer.update.AppUpdateState
import com.hifi.dacplayer.usb.DacConnectionState
import com.hifi.dacplayer.usb.UsbDacManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.min
import kotlin.random.Random

/**
 * Estado consolidado de toda la aplicación Hi-Fi (Biblioteca, Cola, DAC USB, Bluetooth).
 */
data class PlayerUiState(
    val connectionState: DacConnectionState = DacConnectionState.Disconnected,
    val systemOutput: SystemOutputInfo = SystemOutputInfo(false, "SYSTEM OUTPUT · SPEAKER", "Phone Speaker"),
    val usingSystemOutput: Boolean = false,

    // Biblioteca persistente
    val savedFolders: List<SavedFolder> = emptyList(),
    val libraryTracks: List<LibraryTrack> = emptyList(),
    val isScanningLibrary: Boolean = false,

    // Cola de reproducción y modos
    val queue: List<LibraryTrack> = emptyList(),
    val upNextQueue: List<LibraryTrack> = emptyList(),
    val queueIndex: Int = -1,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF,

    // Colecciones personales y estadísticas (Favoritos, Playlists, Smart Shuffle)
    val favoriteTrackIds: Set<String> = emptySet(),
    val playlists: List<UserPlaylist> = emptyList(),
    val playStats: Map<String, TrackPlayStats> = emptyMap(),

    // Ecualizador Paramétrico 64-bit (Neutron-style) + AutoEQ + ReplayGain / Gapless
    val eqState: EqState = EqState(),
    val autoEqQuery: String = "",
    val autoEqResults: List<AutoEqSearchResult> = emptyList(),
    val isSearchingAutoEq: Boolean = false,
    val replayGainMode: String = "OFF", // OFF, TRACK, ALBUM
    val gaplessEnabled: Boolean = true,
    val cueAlbum: CueSheetAlbum? = null,
    val lastFmStatus: LastFmStatus = LastFmStatus(),

    // Repositorios de catálogo JSON y Archivo Público Lossless
    val repositories: List<MusicRepository> = emptyList(),
    val remoteTracks: List<RemoteTrack> = emptyList(),
    val isRefreshingRepos: Boolean = false,
    val downloads: Map<String, TrackDownloadState> = emptyMap(),
    val archiveTracks: List<RemoteTrack> = emptyList(),
    val isSearchingArchive: Boolean = false,
    val archiveError: String? = null,
    val discoveryTracks: List<RemoteTrack> = emptyList(),
    val discoveryLoading: Boolean = false,
    val discoveryGenre: String = "",
    val discoveryError: String? = null,
    val nasTracks: List<RemoteTrack> = emptyList(),
    val isBrowsingNas: Boolean = false,
    val nasError: String? = null,

    // Reproducción activa y letras LRCLIB
    val currentTrack: LibraryTrack? = null,
    val currentLyrics: TrackLyrics? = null,
    val isFetchingLyrics: Boolean = false,
    val lyricsStatusMessage: String? = null,
    val lyricsCandidates: List<LrclibCandidate> = emptyList(),
    val isSearchingLyricsCandidates: Boolean = false,
    val toastMessage: String? = null,
    val sacdAlbum: SacdAlbumInfo? = null,
    val dsdStatus: DsdPlaybackStatus = DsdPlaybackStatus(),
    val engineStats: AudioEngineStats = AudioEngineStats(),
    val lastError: String? = null,

    // Control de volumen audiófilo (Hardware UAC2 / Software 64-bit / Sistema)
    val volumePercent: Int = 85,
    val volumeDb: Double = -4.5,
    val volumeMuted: Boolean = false,
    val volumeModeLabel: String = "SYS VOL",
    val showVolumeHud: Boolean = false,

    // HiFi Connect (Control bidireccional tipo Spotify Connect Android <-> PC)
    val localIp: String = "127.0.0.1",
    val connectPeers: List<ConnectPeer> = emptyList(),
    val activeRemotePeer: ConnectPeer? = null,
    val browsedRemotePeer: ConnectPeer? = null,
    val isBrowsingRemoteLibraryFullScreen: Boolean = false,
    val remoteLibraryLoading: Boolean = false,
    val remoteSnapshot: RemoteDeviceSnapshot? = null,
    val remoteLibrary: List<RemoteLibraryItem> = emptyList(),
    val remoteArtwork: Bitmap? = null,
    val streamingRemoteTrackId: String? = null,
    val lanDownloads: Map<String, TrackDownloadState> = emptyMap(),
    val sleepTimerRemainingSec: Int = 0,
    val sleepTimerEndOfTrack: Boolean = false,
    val smartRewindEnabled: Boolean = true,
    val bulkSyncStatus: String? = null,
    val bulkSyncProgress: Float = 0f,
    val connectPin: String = "",
    val trustedDevices: List<Pair<String, String>> = emptyList(),
    val savedPeers: List<SavedPeer> = emptyList(),
    val pendingPairPeer: ConnectPeer? = null,
    val lyricsStyle: String = "dynamic",
    val showObiStrips: Boolean = true,
    val obiMode: String = "masters",
    val dynamicAccentEnabled: Boolean = false,
    val safeVolumeCapEnabled: Boolean = true,
    val safeVolumeCapPct: Int = 50,
    val eqSoloBand: Int = -1,
    val studioLockEnabled: Boolean = false,
    val showOnboarding: Boolean = false,
    val hybridUsbApi34Enabled: Boolean = false,
    val hybridUsbApi34Supported: Boolean = false,
    val hybridUsbApi34Detail: String = "",
    val updateState: AppUpdateState = AppUpdateState(),
    // Radio por internet (Radio Browser API, solo reproducción directa)
    val radioStations: List<RadioStation> = emptyList(),
    val radioFavorites: List<RadioStation> = emptyList(),
    val radioCountry: String = "Mexico",
    val radioTag: String = "all",
    val radioQuery: String = "",
    val radioLoading: Boolean = false,
    val activeRadioStation: RadioStation? = null,
    val isLiveRadio: Boolean = false
) {
    val isControllingRemote: Boolean
        get() = activeRemotePeer != null

    val isDacConnected: Boolean
        get() = connectionState is DacConnectionState.Connected

    val isAnythingPlaying: Boolean
        get() = dsdStatus.isActive || engineStats.running

    val hasNextInQueue: Boolean
        get() = upNextQueue.isNotEmpty() || (queue.isNotEmpty() && (
            queueIndex in 0 until queue.lastIndex ||
                repeatMode != RepeatMode.OFF ||
                shuffleMode != ShuffleMode.OFF
            ))

    val hasPrevInQueue: Boolean
        get() = queue.isNotEmpty() && queueIndex > 0
}

/**
 * ════════════════════════════════════════════════════════════════════════════
 * PlayerController — Cerebro unificado de Biblioteca, Cola, USB DAC y Bluetooth
 * ════════════════════════════════════════════════════════════════════════════
 */
class PlayerController(
    private val context: Context,
    private val dacManager: UsbDacManager
) {
    companion object {
        private const val TAG = "PlayerController"
        private const val VOL_PREFS = "hifi_volume_prefs"
        private const val KEY_VOL_PCT = "volume_percent"
        private const val KEY_VOL_MUTED = "volume_muted"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val volumePrefs = context.getSharedPreferences(VOL_PREFS, Context.MODE_PRIVATE)
    private var pausedAtMs: Long = 0L
    private var lanStreamPeer: ConnectPeer? = null
    private var lanStreamList: List<RemoteLibraryItem> = emptyList()
    private var lanStreamIndex: Int = -1
    private var remoteSearchJob: Job? = null
    private var sleepTimerEndMs: Long = 0L
    private var sleepTimerEndOfTrackFlag: Boolean = false
    private var smartRewindFlag: Boolean = volumePrefs.getBoolean("smart_rewind_enabled", true)

    fun setSleepTimer(minutes: Int) {
        when {
            minutes < 0 -> {
                sleepTimerEndOfTrackFlag = true
                sleepTimerEndMs = 0L
                _uiState.update { it.copy(sleepTimerEndOfTrack = true, sleepTimerRemainingSec = 0) }
                showToast("Sleep Timer: al terminar pista")
            }
            minutes == 0 -> {
                sleepTimerEndOfTrackFlag = false
                sleepTimerEndMs = 0L
                _uiState.update { it.copy(sleepTimerEndOfTrack = false, sleepTimerRemainingSec = 0) }
                showToast("Sleep Timer desactivado")
            }
            else -> {
                sleepTimerEndOfTrackFlag = false
                sleepTimerEndMs = System.currentTimeMillis() + minutes * 60_000L
                _uiState.update { it.copy(sleepTimerEndOfTrack = false, sleepTimerRemainingSec = minutes * 60) }
                showToast("Sleep Timer: ${minutes} min")
            }
        }
    }

    fun setSmartRewindEnabled(enabled: Boolean) {
        smartRewindFlag = enabled
        volumePrefs.edit().putBoolean("smart_rewind_enabled", enabled).apply()
        _uiState.update { it.copy(smartRewindEnabled = enabled) }
        showToast(if (enabled) "Rebobinado inteligente activado (-5 s)" else "Rebobinado inteligente desactivado")
    }

    fun setLyricsStyle(style: String) {
        val clean = if (style == "basic") "basic" else "dynamic"
        volumePrefs.edit().putString("lyrics_style", clean).apply()
        _uiState.update { it.copy(lyricsStyle = clean) }
        showToast(if (clean == "basic") "Letras: Estilo Básico" else "Letras: Estilo Dinámico")
    }

    fun setObiMode(mode: String) {
        val clean = when (mode) {
            "all", "off", "masters" -> mode
            else -> "masters"
        }
        val showAny = clean != "off"
        volumePrefs.edit()
            .putString("obi_mode", clean)
            .putBoolean("show_obi_strips", showAny)
            .apply()
        _obiMode.value = clean
        _showObiStrips.value = showAny
        _uiState.update { it.copy(obiMode = clean, showObiStrips = showAny) }
        showToast(
            when (clean) {
                "masters" -> "Bandas Obi: Masters DSD/Hi-Res"
                "all" -> "Bandas Obi: Todas las lossless"
                else -> "Bandas Obi ocultadas"
            }
        )
    }

    fun setShowObiStrips(show: Boolean) {
        setObiMode(if (show) "all" else "off")
    }

    fun setDynamicAccentEnabled(enabled: Boolean) {
        volumePrefs.edit().putBoolean("dynamic_accent_enabled", enabled).apply()
        com.hifi.dacplayer.ui.theme.HiFiColors.setDynamicAccentEnabled(enabled)
        _uiState.update { it.copy(dynamicAccentEnabled = enabled) }
        showToast(if (enabled) "Acento dinámico activado" else "Acento Signal Orange fijo")
    }

    fun setSafeVolumeCap(enabled: Boolean, capPct: Int = _uiState.value.safeVolumeCapPct) {
        val clean = capPct.coerceIn(15, 100)
        volumePrefs.edit()
            .putBoolean("safe_vol_cap_enabled", enabled)
            .putInt("safe_vol_cap_pct", clean)
            .apply()
        _uiState.update { it.copy(safeVolumeCapEnabled = enabled, safeVolumeCapPct = clean) }
        showToast(if (enabled) "Tope seguro USB DAC: $clean%" else "Tope seguro USB DAC desactivado")
    }

    fun setEqSoloBand(bandIdx: Int) {
        val clean = if (bandIdx in 0..9) bandIdx else -1
        com.hifi.dacplayer.nativeaudio.NativeUsbBridge.setEqSoloBand(clean)
        _uiState.update { it.copy(eqSoloBand = clean) }
        showToast(if (clean >= 0) "Band Solo: B${clean + 1}" else "Band Solo desactivado")
    }

    fun toggleStudioLock() {
        val next = !_uiState.value.studioLockEnabled
        _uiState.update { it.copy(studioLockEnabled = next) }
        showToast(if (next) "Studio / Bit-Perfect Lock activado" else "Studio Lock desactivado")
    }

    // Acumuladores en RAM para evitar 3,600 reescrituras XML/hora de SharedPreferences (IO-1)
    private val pendingBpSec = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingDspSec = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingRadioSec = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingDsdSec = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingHrSec = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingSqSec = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingTotalTicks = java.util.concurrent.atomic.AtomicInteger(0)

    fun flushListeningArchive() {
        val bp = pendingBpSec.getAndSet(0L)
        val dsp = pendingDspSec.getAndSet(0L)
        val rad = pendingRadioSec.getAndSet(0L)
        val dsd = pendingDsdSec.getAndSet(0L)
        val hr = pendingHrSec.getAndSet(0L)
        val sq = pendingSqSec.getAndSet(0L)
        pendingTotalTicks.set(0)
        if (bp == 0L && dsp == 0L && rad == 0L && dsd == 0L && hr == 0L && sq == 0L) return
        val ed = volumePrefs.edit()
        if (bp > 0L) ed.putLong("arch_bp_sec", volumePrefs.getLong("arch_bp_sec", 0L) + bp)
        if (dsp > 0L) ed.putLong("arch_dsp_sec", volumePrefs.getLong("arch_dsp_sec", 0L) + dsp)
        if (rad > 0L) ed.putLong("arch_radio_sec", volumePrefs.getLong("arch_radio_sec", 0L) + rad)
        if (dsd > 0L) ed.putLong("arch_dsd_sec", volumePrefs.getLong("arch_dsd_sec", 0L) + dsd)
        if (hr > 0L) ed.putLong("arch_hr_sec", volumePrefs.getLong("arch_hr_sec", 0L) + hr)
        if (sq > 0L) ed.putLong("arch_sq_sec", volumePrefs.getLong("arch_sq_sec", 0L) + sq)
        ed.apply()
    }

    fun recordListeningTick() {
        val st = _uiState.value
        if (!st.isAnythingPlaying) return
        val bp = st.isDacConnected && (!st.eqState.enabled || st.dsdStatus.isActive)
        if (bp) pendingBpSec.incrementAndGet() else pendingDspSec.incrementAndGet()
        when {
            st.isLiveRadio -> pendingRadioSec.incrementAndGet()
            st.dsdStatus.isActive -> pendingDsdSec.incrementAndGet()
            st.currentTrack?.badge == AudioQualityBadge.HR -> pendingHrSec.incrementAndGet()
            else -> pendingSqSec.incrementAndGet()
        }
        if (pendingTotalTicks.incrementAndGet() >= 60) {
            flushListeningArchive()
        }
    }

    fun loadListeningArchive(): Map<String, Long> = mapOf(
        "bitPerfect" to (volumePrefs.getLong("arch_bp_sec", 0L) + pendingBpSec.get()),
        "dsp" to (volumePrefs.getLong("arch_dsp_sec", 0L) + pendingDspSec.get()),
        "dsd" to (volumePrefs.getLong("arch_dsd_sec", 0L) + pendingDsdSec.get()),
        "hires" to (volumePrefs.getLong("arch_hr_sec", 0L) + pendingHrSec.get()),
        "sq" to (volumePrefs.getLong("arch_sq_sec", 0L) + pendingSqSec.get()),
        "radio" to (volumePrefs.getLong("arch_radio_sec", 0L) + pendingRadioSec.get())
    )

    fun pairFromQrUri(rawUri: String): Boolean {
        return runCatching {
            val uri = android.net.Uri.parse(rawUri.trim())
            if (uri.scheme != "kairo") return@runCatching false
            val ip = uri.getQueryParameter("ip").orEmpty()
            val pin = uri.getQueryParameter("pin").orEmpty()
            val name = uri.getQueryParameter("name").orEmpty().ifBlank { ip }
            val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 47821
            if (ip.isBlank() || pin.isBlank()) return@runCatching false
            val peer = ConnectPeer(
                deviceId = "qr_$ip",
                deviceName = name,
                platform = "windows",
                ip = ip,
                port = port,
                dacName = "",
                isPlaying = false,
                trackTitle = "",
                trackArtist = "",
                lastSeenMs = System.currentTimeMillis()
            )
            pairWithPeer(peer, pin)
            showToast("Emparejando con $name vía QR...")
            true
        }.getOrDefault(false)
    }

    fun completeOnboarding() {
        volumePrefs.edit().putBoolean("onboarding_done", true).apply()
        _uiState.update { it.copy(showOnboarding = false) }
    }

    fun reopenOnboarding() {
        _uiState.update { it.copy(showOnboarding = true) }
    }

    private fun saveLongTrackPosition(trackId: String, posSec: Double, durSec: Double) {
        if (durSec >= 600.0 && posSec > 5.0 && posSec < durSec - 10.0) {
            volumePrefs.edit().putFloat("saved_pos_$trackId", posSec.toFloat()).apply()
        }
    }

    private fun consumeSavedLongTrackPosition(trackId: String, durSec: Double): Double? {
        if (durSec < 600.0) return null
        val saved = volumePrefs.getFloat("saved_pos_$trackId", -1f).toDouble()
        return if (saved > 5.0 && saved < durSec - 10.0) (saved - 3.0).coerceAtLeast(0.0) else null
    }

    private fun clearSavedLongTrackPosition(trackId: String) {
        volumePrefs.edit().remove("saved_pos_$trackId").apply()
    }
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val systemPlayer = SystemAudioPlayer(context)
    private val libraryManager = MusicLibraryManager(context)
    private val lyricsLoader = LyricsLoader(context)
    private val collectionsStore = UserCollectionsStore(context)
    private val eqStore = EqPreferencesStore(context)
    private val autoEqRepo = AutoEqRepository(context)
    private val lastFmScrobbler = LastFmScrobbler(context)
    private val updateManager = AppUpdateManager(context)
    private val radioRepo = RadioRepository(context)
    private val repoManager = MusicRepoManager(context)
    private var radioSearchJob: Job? = null
    @Volatile private var bulkSyncCancelRequested = false
    private var telemetryJob: Job? = null
    private var playJob: Job? = null
    private var lyricsJob: Job? = null
    private var scanJob: Job? = null
    private var toastJob: Job? = null
    private var volumeHudJob: Job? = null
    private var volumeApplyJob: Job? = null
    private val recentPlayedIds = ArrayDeque<String>()
    private var originalQueue: List<LibraryTrack> = emptyList()
    private var autoAdvancing = false
    private var handledQueueEnd = false
    private var lastRemoteArtworkKey: String? = null
    @Volatile
    private var cachedLocalArtTrackId: String? = null
    @Volatile
    private var cachedLocalArtJpeg: ByteArray? = null
    @Volatile private var isUiForeground: Boolean = true
    private val remoteTrackArtCacheMaxKb: Int =
        ((Runtime.getRuntime().maxMemory() / 1024L) / 16L).toInt().coerceIn(4096, 8192)
    private val remoteTrackArtCache = object : android.util.LruCache<String, Bitmap>(remoteTrackArtCacheMaxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refreshSystemOutputAsync()
        }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refreshSystemOutputAsync()
        }
    }

    private fun refreshSystemOutputAsync() {
        scope.launch(Dispatchers.IO) {
            val sysOut = systemPlayer.detectActiveOutput()
            if (sysOut != _uiState.value.systemOutput) {
                _uiState.update { it.copy(systemOutput = sysOut) }
            }
        }
    }

    fun onAppForegrounded() {
        isUiForeground = true
        connectService.setForegroundActive(true)
        refreshSystemOutputAsync()
    }

    fun onAppBackgrounded() {
        isUiForeground = false
        connectService.setForegroundActive(false)
        flushListeningArchive()
        // Android 14+ no envía TRIM_MEMORY_BACKGROUND con FGS activo: evacuar cachés al ocultarse la UI
        evictNonEssentialBitmaps(evictAll = true)
    }

    private fun evictNonEssentialBitmaps(evictAll: Boolean) {
        if (evictAll) {
            remoteTrackArtCache.evictAll()
            remoteCoverUrlCache.evictAll()
        } else {
            remoteTrackArtCache.trimToSize(remoteTrackArtCacheMaxKb / 2)
            remoteCoverUrlCache.trimToSize(remoteCoverUrlCache.maxSize() / 2)
        }
        radioRepo.trimMemory(evictAll)
        com.hifi.dacplayer.telegram.mtproto.TelegramTdClient.trimMemory(evictAll)
        libraryManager.trimArtworkMemory(
            if (evictAll) android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN else 0
        )
    }

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            evictNonEssentialBitmaps(evictAll = true)
        }
    }

    private val connectService: HiFiConnectService = HiFiConnectService(
        context = context,
        hostBridge = object : ConnectHostBridge {
            override fun getDeviceName(): String = connectService.defaultDeviceName()
            override fun getDacSummary(): String {
                val st = _uiState.value
                return (st.connectionState as? DacConnectionState.Connected)?.info?.productName
                    ?: st.systemOutput.deviceName
            }
            override fun buildStateJson(): JSONObject = buildLocalConnectStateJson()
            override fun getCurrentArtworkJpeg(): ByteArray? = getCachedOrEncodeCurrentArtwork()
            override fun getTrackArtworkJpeg(trackId: String): ByteArray? = encodeTrackArtworkJpeg(trackId)
            override fun buildLibraryJson(query: String, limit: Int): JSONArray = buildLocalLibraryJson(query, limit)
            override fun handleRemoteCommand(action: String, payload: JSONObject) = handleConnectCommand(action, payload)
            override fun openTrackStream(trackId: String): OpenedTrackStream? = openLocalTrackStream(trackId)
            override fun buildSyncCollectionsJson(): JSONObject = buildLocalSyncCollectionsJson()
            override fun mergeSyncCollections(payload: JSONObject): Int = mergeIncomingSyncCollections(payload)
        },
        scope = scope
    )

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            systemOutput = systemPlayer.detectActiveOutput(),
            savedFolders = libraryManager.getSavedFolders(),
            repeatMode = collectionsStore.loadRepeatMode(),
            shuffleMode = collectionsStore.loadShuffleMode(),
            favoriteTrackIds = collectionsStore.loadFavorites(),
            playlists = collectionsStore.loadPlaylists(),
            playStats = collectionsStore.loadPlayStats(),
            eqState = eqStore.load(),
            replayGainMode = volumePrefs.getString("rg_mode", "OFF") ?: "OFF",
            gaplessEnabled = volumePrefs.getBoolean("gapless_enabled", true),
            lastFmStatus = lastFmScrobbler.getStatus(),
            repositories = repoManager.loadSavedRepos(),
            volumePercent = volumePrefs.getInt(KEY_VOL_PCT, 85).coerceIn(0, 100),
            volumeMuted = volumePrefs.getBoolean(KEY_VOL_MUTED, false)
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    // Flujos aislados de alta frecuencia para evitar recomponer toda la biblioteca cada 450 ms
    private val _playbackPositionSec = MutableStateFlow(0.0)
    val playbackPositionSec: StateFlow<Double> = _playbackPositionSec.asStateFlow()

    private val _liveEngineStats = MutableStateFlow(AudioEngineStats())
    val liveEngineStats: StateFlow<AudioEngineStats> = _liveEngineStats.asStateFlow()

    private val initialObiMode: String = volumePrefs.getString("obi_mode", null)
        ?: if (volumePrefs.getBoolean("show_obi_strips", false)) "all" else "masters"
    private val _obiMode = MutableStateFlow(initialObiMode)
    val obiMode: StateFlow<String> = _obiMode.asStateFlow()
    private val _showObiStrips = MutableStateFlow(initialObiMode != "off")
    val showObiStrips: StateFlow<Boolean> = _showObiStrips.asStateFlow()

    private fun DsdPlaybackStatus.stableForUi(): DsdPlaybackStatus = copy(positionSeconds = 0.0)
    private fun AudioEngineStats.stableForUi(): AudioEngineStats = copy(
        feedbackRateHz = 0,
        bufferFillRatio = 0f,
        framesTransmitted = 0L,
        urbsCompleted = 0L
    )

    init {
        val loadedEq = _uiState.value.eqState
        loadedEq.applyToNativeEngine()
        systemPlayer.applyEq(loadedEq)
        observeDacConnection()
        syncSystemVolume(showHud = false)
        startTelemetryPolling()
        connectService.start()
        refreshConnectAuthUi()
        com.hifi.dacplayer.connect.OfflineDirectConnectManager.init(context) { ownerIp, isOwner ->
            refreshLocalIp()
            if (!isOwner && ownerIp.isNotBlank()) {
                connectService.addManualPeer(ownerIp) { peer ->
                    showToast("Conectado sin internet con ${peer.deviceName}")
                }
            }
            connectService.scanOfflineSubnets { peer ->
                showToast("Detectado offline: ${peer.deviceName}")
            }
        }
        com.hifi.dacplayer.telegram.TelegramBotManager.attach(
            context = context,
            togglePlayPause = { togglePlayPause() },
            skipNext = { skipNext() },
            skipPrevious = { skipPrevious() },
            setVolume = { pct -> setVolumePercent(pct, showHud = false) },
            toggleMute = { toggleMute(showHud = false) },
            getNowPlaying = {
                val st = _uiState.value
                val t = st.currentTrack?.title ?: st.activeRadioStation?.name ?: "Sin reproducción"
                val a = st.currentTrack?.artist ?: if (st.isLiveRadio) "Radio en vivo" else ""
                val stateWord = if (st.dsdStatus.isPlaying) "Reproduciendo" else "Pausado"
                val q = if (st.isLiveRadio) "LIVE" else if (st.dsdStatus.isActive) "${st.dsdStatus.container} · ${Uac2Capabilities.formatSampleRate(st.dsdStatus.pcmSampleRate)}" else ""
                buildString {
                    append("$stateWord: $t")
                    if (a.isNotBlank()) append(" — $a")
                    if (q.isNotBlank()) append("\n[$q]")
                    append("\nVol: ${st.volumePercent}%")
                }
            }
        )
        scope.launch {
            _uiState.collect { st ->
                val tr = st.currentTrack
                if (tr != null && st.dsdStatus.isPlaying) {
                    val badge = if (st.dsdStatus.isActive) "${st.dsdStatus.container} · ${Uac2Capabilities.formatSampleRate(st.dsdStatus.pcmSampleRate)}" else ""
                    com.hifi.dacplayer.telegram.TelegramBotManager.notifyTrackChanged(tr.title, tr.artist, badge)
                } else if (st.isLiveRadio && st.activeRadioStation != null && st.dsdStatus.isPlaying) {
                    com.hifi.dacplayer.telegram.TelegramBotManager.notifyTrackChanged(st.activeRadioStation.name, "Radio en vivo", "LIVE")
                }
            }
        }
        val hybridPref = volumePrefs.getBoolean("hybrid_usb_api34", false)
        val dynAccentPref = volumePrefs.getBoolean("dynamic_accent_enabled", false)
        val safeCapOn = volumePrefs.getBoolean("safe_vol_cap_enabled", true)
        val safeCapPct = volumePrefs.getInt("safe_vol_cap_pct", 50).coerceIn(15, 100)
        com.hifi.dacplayer.ui.theme.HiFiColors.setDynamicAccentEnabled(dynAccentPref)
        systemPlayer.setHybridUsbApi34Enabled(hybridPref)
        val probe = systemPlayer.probeApi34BitPerfectUsb()
        _uiState.update {
            it.copy(
                localIp = connectService.getLocalIpAddress(),
                lyricsStyle = volumePrefs.getString("lyrics_style", "dynamic") ?: "dynamic",
                showObiStrips = initialObiMode != "off",
                obiMode = initialObiMode,
                dynamicAccentEnabled = dynAccentPref,
                safeVolumeCapEnabled = safeCapOn,
                safeVolumeCapPct = safeCapPct,
                showOnboarding = !volumePrefs.getBoolean("onboarding_done", false),
                hybridUsbApi34Enabled = hybridPref,
                hybridUsbApi34Supported = probe.supported,
                hybridUsbApi34Detail = probe.detail
            )
        }
        scope.launch {
            connectService.peers.collect { peers ->
                _uiState.update { st ->
                    val active = st.activeRemotePeer?.let { cur ->
                        peers.firstOrNull { it.deviceId == cur.deviceId } ?: cur
                    }
                    st.copy(connectPeers = peers, activeRemotePeer = active)
                }
            }
        }
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.registerAudioDeviceCallback(audioDeviceCallback, null)
        }
        loadLibraryFromCacheOrScan()
        if (_uiState.value.repositories.isNotEmpty()) {
            refreshAllRepositories()
        }
    }

    private fun loadLibraryFromCacheOrScan() {
        scope.launch {
            val cached = libraryManager.loadCachedTracks()
            val folders = libraryManager.getSavedFolders()
            _uiState.update {
                it.copy(
                    savedFolders = folders,
                    libraryTracks = cached,
                    isScanningLibrary = false
                )
            }
            // Solo escanear automáticamente si nunca se ha completado/guardado un escaneo aún
            if (cached.isEmpty() && !libraryManager.hasCompletedScanOrCache() && folders.isNotEmpty()) {
                rescanLibrary()
            }
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Repositorios JSON y Descargas (estilo Mornye)
    // ════════════════════════════════════════════════════════════════════

    fun addRepositoryUrl(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            _uiState.update { it.copy(lastError = "Enter a valid http:// or https:// registry.json URL.") }
            return
        }
        val current = _uiState.value.repositories
        if (current.any { it.url.equals(url, ignoreCase = true) }) {
            refreshAllRepositories()
            return
        }
        val newRepo = MusicRepository(
            url = url,
            name = url.substringAfter("://").substringBefore('/'),
            enabled = true
        )
        val updated = current + newRepo
        repoManager.saveRepos(updated)
        _uiState.update { it.copy(repositories = updated, lastError = null) }
        refreshAllRepositories()
    }

    fun toggleRepository(url: String, enabled: Boolean) {
        val updated = _uiState.value.repositories.map {
            if (it.url == url) it.copy(enabled = enabled) else it
        }
        repoManager.saveRepos(updated)
        _uiState.update { it.copy(repositories = updated) }
        refreshAllRepositories()
    }

    fun removeRepository(url: String) {
        val updated = _uiState.value.repositories.filterNot { it.url == url }
        repoManager.saveRepos(updated)
        _uiState.update { state ->
            state.copy(
                repositories = updated,
                remoteTracks = state.remoteTracks.filterNot { it.repoUrl == url }
            )
        }
    }

    fun refreshAllRepositories() {
        val repos = _uiState.value.repositories
        if (repos.isEmpty()) {
            _uiState.update { it.copy(remoteTracks = emptyList(), isRefreshingRepos = false) }
            return
        }
        scope.launch {
            _uiState.update { it.copy(isRefreshingRepos = true) }
            val updatedRepos = mutableListOf<MusicRepository>()
            val allTracks = mutableListOf<RemoteTrack>()

            for (repo in repos) {
                if (!repo.enabled) {
                    updatedRepos.add(repo)
                    continue
                }
                val (refreshed, tracks) = repoManager.fetchRepository(repo)
                updatedRepos.add(refreshed)
                allTracks.addAll(tracks)
            }

            repoManager.saveRepos(updatedRepos)
            _uiState.update {
                it.copy(
                    repositories = updatedRepos,
                    remoteTracks = allTracks,
                    isRefreshingRepos = false
                )
            }
        }
    }

    fun loadNasConfig(): Triple<String, String, String> = repoManager.loadNasConfig()

    fun browseNasServer(type: String, url: String, username: String, password: String, query: String) {
        repoManager.saveNasConfig(type, url.trim(), username.trim())
        _uiState.update { it.copy(isBrowsingNas = true, nasError = null) }
        scope.launch {
            val res = if (type == "webdav") {
                repoManager.listWebDavFolder(url, username, password)
            } else {
                repoManager.searchSubsonicServer(url, username, password, query)
            }
            res.onSuccess { list ->
                _uiState.update { it.copy(nasTracks = list, isBrowsingNas = false, nasError = if (list.isEmpty()) "Sin pistas encontradas" else null) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBrowsingNas = false, nasError = err.message ?: "Error conectando al NAS") }
            }
        }
    }

    fun downloadRemotePeerTrack(item: RemoteLibraryItem) {
        val peer = _uiState.value.activeRemotePeer ?: _uiState.value.browsedRemotePeer
        if (peer == null) {
            showToast("Conecta primero un dispositivo en el mismo Wi-Fi")
            return
        }
        val curDl = _uiState.value.lanDownloads[item.id]
        if (curDl?.status == DownloadStatus.DOWNLOADING) return

        scope.launch {
            _uiState.update { st ->
                val map = st.lanDownloads.toMutableMap()
                map[item.id] = TrackDownloadState(item.id, DownloadStatus.DOWNLOADING, 0f)
                st.copy(lanDownloads = map)
            }
            val (savedTrack, errMsg) = saveRemotePeerItemToDevice(peer, item) { prog ->
                _uiState.update { st ->
                    val map = st.lanDownloads.toMutableMap()
                    map[item.id] = TrackDownloadState(item.id, DownloadStatus.DOWNLOADING, prog)
                    st.copy(lanDownloads = map)
                }
            }
            if (savedTrack != null) {
                libraryManager.upsertTrack(savedTrack)
                _uiState.update { st ->
                    val map = st.lanDownloads.toMutableMap()
                    map[item.id] = TrackDownloadState(item.id, DownloadStatus.COMPLETED, 1f)
                    val updatedLib = if (st.libraryTracks.any { it.uri == savedTrack.uri || it.id == savedTrack.id }) {
                        st.libraryTracks
                    } else {
                        st.libraryTracks + savedTrack
                    }
                    st.copy(lanDownloads = map, libraryTracks = updatedLib)
                }
                showToast("Guardada: ${savedTrack.title}")
            } else {
                _uiState.update { st ->
                    val map = st.lanDownloads.toMutableMap()
                    map[item.id] = TrackDownloadState(item.id, DownloadStatus.FAILED, 0f, errMsg.ifBlank { "Error de red" })
                    st.copy(lanDownloads = map)
                }
                showToast(if (errMsg.isNotBlank()) "Error: $errMsg" else "No se pudo descargar ${item.title}")
            }
        }
    }

    private fun mimeForAudioExt(ext: String): String = when (ext.lowercase()) {
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "dsf" -> "audio/x-dsf"
        "dff" -> "audio/x-dff"
        "mp3" -> "audio/mpeg"
        "m4a", "alac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "aac" -> "audio/aac"
        else -> "application/octet-stream"
    }

    private fun badgeFromRemoteItem(item: RemoteLibraryItem, ext: String): AudioQualityBadge {
        val q = item.quality.uppercase()
        return when {
            "DSD" in q || "SACD" in q || ext == "dsf" || ext == "dff" -> AudioQualityBadge.DSD
            "HR" in q || "HI_RES" in q || "HI-RES" in q || item.sampleRateHz >= 88200 -> AudioQualityBadge.HR
            "SQ" in q || ext == "flac" || ext == "wav" || ext == "alac" -> AudioQualityBadge.SQ
            else -> AudioQualityBadge.STD
        }
    }

    private suspend fun saveRemotePeerItemToDevice(
        peer: ConnectPeer,
        item: RemoteLibraryItem,
        onProgress: ((Float) -> Unit)? = null
    ): Pair<LibraryTrack?, String> = withContext(Dispatchers.IO) {
        val tmpDir = java.io.File(context.cacheDir, "lan_dl_tmp").apply { mkdirs() }
        val tmpFile = java.io.File(tmpDir, "dl_${item.id.hashCode().toUInt().toString(16)}_${System.currentTimeMillis()}.bin")
        try {
            val res = connectService.downloadRemoteStreamToFile(
                ip = peer.ip,
                port = peer.port,
                trackId = item.id,
                destFile = tmpFile,
                deviceId = peer.deviceId,
                onProgress = onProgress
            )
            if (!res.ok || !tmpFile.exists() || tmpFile.length() <= 256L) {
                return@withContext null to res.error.ifBlank { "No se recibió el archivo" }
            }

            val ext = res.extension.ifBlank { item.extension }.lowercase().ifBlank { "flac" }
            val mime = mimeForAudioExt(ext)
            val isDsdOrIso = ext == "dsf" || ext == "dff" || ext == "iso"
            val baseRaw = item.fileName.ifBlank {
                "${item.artist.ifBlank { "Unknown" }} - ${item.title.ifBlank { "Track" }}"
            }.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
            val cleanName = if (baseRaw.lowercase().endsWith(".$ext")) {
                baseRaw
            } else {
                baseRaw.replace(Regex("""\.[A-Za-z0-9]{2,4}$"""), "") + ".$ext"
            }

            var outUri: Uri? = null
            var folderLabel = "KAIRO_Downloads"
            val safFolder = _uiState.value.savedFolders.firstOrNull()
            if (safFolder != null) {
                runCatching {
                    val rootDocId = DocumentsContract.getTreeDocumentId(safFolder.treeUri)
                    val parentUri = DocumentsContract.buildDocumentUriUsingTree(safFolder.treeUri, rootDocId)
                    val created = DocumentsContract.createDocument(context.contentResolver, parentUri, mime, cleanName)
                    if (created != null) {
                        var copied = 0L
                        context.contentResolver.openOutputStream(created, "w")?.use { out ->
                            tmpFile.inputStream().use { inp -> copied = inp.copyTo(out, 65536) }
                        }
                        if (copied > 256L) {
                            outUri = created
                            folderLabel = safFolder.displayName
                        } else {
                            runCatching { DocumentsContract.deleteDocument(context.contentResolver, created) }
                        }
                    }
                }
            }

            if (outUri == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val baseNoExt = cleanName.substringBeforeLast('.')
                val candidates = listOf(cleanName, "${baseNoExt}_${System.currentTimeMillis() % 10000}.$ext")
                for (candName in candidates) {
                    if (outUri != null) break
                    runCatching {
                        val (col, relPath, effMime) = if (isDsdOrIso) {
                            Triple(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                "${Environment.DIRECTORY_DOWNLOADS}/KAIRO_Downloads",
                                "application/octet-stream"
                            )
                        } else {
                            Triple(
                                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                                "${Environment.DIRECTORY_MUSIC}/KAIRO_Downloads",
                                mime
                            )
                        }
                        val cv = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, candName)
                            put(MediaStore.MediaColumns.MIME_TYPE, effMime)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                        val inserted = context.contentResolver.insert(col, cv)
                        if (inserted != null) {
                            var copied = 0L
                            val copyOk = runCatching {
                                context.contentResolver.openOutputStream(inserted, "w")?.use { out ->
                                    tmpFile.inputStream().use { inp -> copied = inp.copyTo(out, 65536) }
                                }
                                copied > 256L
                            }.getOrDefault(false)
                            if (copyOk) {
                                val doneCv = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                                context.contentResolver.update(inserted, doneCv, null, null)
                                outUri = inserted
                                folderLabel = "KAIRO_Downloads"
                            } else {
                                runCatching { context.contentResolver.delete(inserted, null, null) }
                            }
                        }
                    }
                }
            }

            // Fallback garantizado en todas las versiones de Android (8-16): carpeta interna KAIRO_Downloads
            if (outUri == null) {
                runCatching {
                    val dir = java.io.File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "KAIRO_Downloads").apply { mkdirs() }
                    val dst = java.io.File(dir, cleanName)
                    tmpFile.inputStream().use { inp -> dst.outputStream().use { out -> inp.copyTo(out, 65536) } }
                    if (dst.length() > 256L) {
                        outUri = Uri.fromFile(dst)
                        folderLabel = "KAIRO_Downloads"
                    }
                }
            }

            val finalUri = outUri ?: return@withContext null to "No se pudo guardar en almacenamiento"
            LibraryTrack(
                id = "dl_${finalUri.toString().hashCode().toUInt().toString(16)}",
                uri = finalUri,
                folderName = folderLabel,
                displayName = cleanName,
                title = item.title.ifBlank { cleanName.substringBeforeLast('.') },
                artist = item.artist.ifBlank { "Unknown Artist" },
                album = item.album,
                extension = ext,
                sampleRate = item.sampleRateHz,
                durationMs = item.durationMs,
                badge = badgeFromRemoteItem(item, ext)
            ) to ""
        } catch (e: Exception) {
            Log.w(TAG, "LAN download failed for ${item.title}: ${e.message}")
            null to (e.message ?: "Error al descargar")
        } finally {
            runCatching { tmpFile.delete() }
        }
    }

    fun cancelBulkSync() {
        bulkSyncCancelRequested = true
    }

    fun syncBulkFromRemotePeer(items: List<RemoteLibraryItem>) {
        val peer = _uiState.value.activeRemotePeer ?: _uiState.value.browsedRemotePeer ?: return
        if (items.isEmpty()) return
        if (_uiState.value.bulkSyncStatus != null) return

        bulkSyncCancelRequested = false
        scope.launch {
            val localKeys = _uiState.value.libraryTracks.map {
                "${it.title.lowercase().trim()}|${it.artist.lowercase().trim()}"
            }.toSet()
            val missing = items.filter {
                "${it.title.lowercase().trim()}|${it.artist.lowercase().trim()}" !in localKeys
            }
            if (missing.isEmpty()) {
                showToast("Todas las pistas (${items.size}) ya existen en este dispositivo")
                return@launch
            }
            var synced = 0
            var failed = 0
            var lastErr = ""
            val newTracks = mutableListOf<LibraryTrack>()
            for ((idx, item) in missing.withIndex()) {
                if (bulkSyncCancelRequested) break
                _uiState.update {
                    it.copy(
                        bulkSyncStatus = "Descargando ${idx + 1}/${missing.size}: ${item.title}",
                        bulkSyncProgress = idx.toFloat() / missing.size.toFloat()
                    )
                }
                val (saved, err) = saveRemotePeerItemToDevice(peer, item) { p ->
                    val overall = (idx.toFloat() + p) / missing.size.toFloat()
                    _uiState.update { it.copy(bulkSyncProgress = overall.coerceIn(0f, 1f)) }
                }
                if (saved != null) {
                    libraryManager.upsertTrack(saved)
                    synced++
                    newTracks.add(saved)
                    _uiState.update { st ->
                        val map = st.lanDownloads.toMutableMap()
                        map[item.id] = TrackDownloadState(item.id, DownloadStatus.COMPLETED, 1f)
                        st.copy(lanDownloads = map)
                    }
                } else {
                    failed++
                    if (err.isNotBlank()) lastErr = err
                }
            }
            val cancelled = bulkSyncCancelRequested
            _uiState.update { st ->
                st.copy(
                    bulkSyncStatus = null,
                    bulkSyncProgress = 0f,
                    libraryTracks = if (newTracks.isNotEmpty()) st.libraryTracks + newTracks else st.libraryTracks
                )
            }
            if (synced > 0) {
                showToast(
                    (if (cancelled) "Cancelado: " else "Descarga LAN: ") +
                        "$synced guardadas" + if (failed > 0) " ($failed con error)" else ""
                )
            } else if (!cancelled) {
                showToast(if (lastErr.isNotBlank()) "Error descarga: $lastErr" else "No se pudieron descargar las pistas")
            }
        }
    }

    fun downloadRemoteTrack(track: RemoteTrack) {
        val currentDl = _uiState.value.downloads[track.id]
        if (currentDl?.status == DownloadStatus.DOWNLOADING) return

        val targetFolder = _uiState.value.savedFolders.firstOrNull()
        scope.launch {
            _uiState.update { state ->
                val map = state.downloads.toMutableMap()
                map[track.id] = TrackDownloadState(track.id, DownloadStatus.DOWNLOADING, 0f)
                state.copy(downloads = map, lastError = null)
            }

            if (targetFolder != null) {
                val result = repoManager.downloadTrackToFolder(
                    track = track,
                    targetFolderTreeUri = targetFolder.treeUri,
                    onProgress = { pct ->
                        _uiState.update { state ->
                            val map = state.downloads.toMutableMap()
                            map[track.id] = TrackDownloadState(track.id, DownloadStatus.DOWNLOADING, pct)
                            state.copy(downloads = map)
                        }
                    }
                )
                if (result.isSuccess) {
                    _uiState.update { state ->
                        val map = state.downloads.toMutableMap()
                        map[track.id] = TrackDownloadState(track.id, DownloadStatus.COMPLETED, 1f)
                        state.copy(downloads = map)
                    }
                    showToast("Descargada: ${track.title}")
                    rescanLibrary()
                } else {
                    val msg = result.exceptionOrNull()?.localizedMessage ?: "Download failed"
                    _uiState.update { state ->
                        val map = state.downloads.toMutableMap()
                        map[track.id] = TrackDownloadState(track.id, DownloadStatus.FAILED, 0f, msg)
                        state.copy(downloads = map, lastError = "Download failed (${track.title}): $msg")
                    }
                }
            } else {
                // Sin permiso de carpeta SAF: descarga temporal y guarda vía MediaStore en KAIRO_Downloads
                val tmpDir = java.io.File(context.cacheDir, "catalog_dl_tmp").apply { mkdirs() }
                val safeName = track.fileName.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "${track.id.hashCode()}.flac" }
                val tmpFile = java.io.File(tmpDir, safeName)
                val dl = repoManager.downloadTrackToFile(track, tmpFile) { pct ->
                    _uiState.update { state ->
                        val map = state.downloads.toMutableMap()
                        map[track.id] = TrackDownloadState(track.id, DownloadStatus.DOWNLOADING, pct)
                        state.copy(downloads = map)
                    }
                }
                if (dl.isSuccess) {
                    saveLocalAudioToLibrary(
                        sourceFile = tmpFile,
                        displayName = safeName,
                        titleHint = track.title,
                        artistHint = track.artist
                    ) { ok, msg ->
                        runCatching { tmpFile.delete() }
                        _uiState.update { state ->
                            val map = state.downloads.toMutableMap()
                            map[track.id] = if (ok) {
                                TrackDownloadState(track.id, DownloadStatus.COMPLETED, 1f)
                            } else {
                                TrackDownloadState(track.id, DownloadStatus.FAILED, 0f, msg)
                            }
                            state.copy(downloads = map, lastError = if (ok) null else msg)
                        }
                        showToast(msg)
                    }
                } else {
                    runCatching { tmpFile.delete() }
                    val msg = dl.exceptionOrNull()?.localizedMessage ?: "Error de descarga"
                    _uiState.update { state ->
                        val map = state.downloads.toMutableMap()
                        map[track.id] = TrackDownloadState(track.id, DownloadStatus.FAILED, 0f, msg)
                        state.copy(downloads = map, lastError = "Descarga fallida (${track.title}): $msg")
                    }
                }
            }
        }
    }

    // Caché en KiB (máx 6 MiB) por allocationByteCount real
    private val remoteCoverUrlCache = object : android.util.LruCache<String, Bitmap>(6 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    fun getCachedRemoteCoverUrl(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return remoteCoverUrlCache.get(url)
    }

    suspend fun loadRemoteCoverUrl(url: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank()) return@withContext null
        remoteCoverUrlCache.get(url)?.let { return@withContext it }
        runCatching {
            val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "KAIROPlayer/0.6.18")
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.isEmpty()) return@withContext null
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 480 || bounds.outHeight / sample > 480) sample *= 2
                val opts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (bmp != null) remoteCoverUrlCache.put(url, bmp)
                bmp
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private var discoveryAutoLoaded = false

    fun loadDiscoveryIfNeeded() {
        if (discoveryAutoLoaded || _uiState.value.discoveryLoading) return
        if (_uiState.value.discoveryTracks.isNotEmpty()) {
            discoveryAutoLoaded = true
            return
        }
        discoveryAutoLoaded = true
        loadDiscoveryCatalog(genre = "", query = "")
        if (_uiState.value.archiveTracks.isEmpty() && !_uiState.value.isSearchingArchive) {
            searchOpenLosslessArchive("24bit Jazz")
        }
    }

    fun loadDiscoveryCatalog(genre: String = "", query: String = "") {
        scope.launch {
            _uiState.update { it.copy(discoveryLoading = true, discoveryGenre = genre, discoveryError = null) }
            val res = repoManager.fetchOpenDiscoveryTracks(genre = genre.ifBlank { null }, query = query, limit = 30)
            res.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        discoveryTracks = list,
                        discoveryLoading = false,
                        discoveryError = if (list.isEmpty()) "No se encontraron canciones para esta búsqueda" else null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        discoveryLoading = false,
                        discoveryError = err.localizedMessage ?: "Sin conexión al catálogo abierto"
                    )
                }
            }
        }
    }

    /**
     * Reproduce un archivo local/temporal preservando título, artista, álbum y portada
     * real (usado por Telegram y por streaming cacheado de Música Libre / NAS).
     * Si ya existe coincidencia en la biblioteca local, reproduce la copia local.
     */
    fun playLocalFileWithMetadata(
        file: java.io.File,
        title: String,
        artist: String,
        album: String = "",
        coverFile: java.io.File? = null,
        sampleRate: Int = 0
    ) {
        val localMatch = com.hifi.dacplayer.library.LocalLibraryIndex(_uiState.value.libraryTracks)
            .findMatch(title = title, artist = artist, fileName = file.name)
        if (localMatch != null) {
            playTrackFromList(localMatch, _uiState.value.libraryTracks)
            showToast("Reproduciendo desde tu biblioteca: ${localMatch.title}")
            return
        }
        val ext = file.name.substringAfterLast('.', "").lowercase().ifBlank { "flac" }
        val virtualTrack = LibraryTrack(
            id = "ext_${file.absolutePath.hashCode().toUInt().toString(16)}",
            uri = Uri.fromFile(file),
            folderName = album.ifBlank { "Descargas" },
            displayName = file.name,
            title = title.ifBlank { file.name.substringBeforeLast('.') },
            artist = artist.ifBlank { "Artista" },
            album = album,
            extension = ext,
            sampleRate = sampleRate,
            coverFileUri = coverFile?.takeIf { it.exists() && it.length() > 64L }?.let { Uri.fromFile(it) },
            badge = when (ext) {
                "dsf", "dff", "iso" -> AudioQualityBadge.DSD
                "flac", "wav", "alac" -> AudioQualityBadge.SQ
                else -> AudioQualityBadge.STD
            }
        )
        _uiState.update {
            it.copy(
                isLiveRadio = false,
                activeRadioStation = null,
                activeRemotePeer = null,
                remoteSnapshot = null
            )
        }
        playTrackFromList(virtualTrack, listOf(virtualTrack))
    }

    /**
     * Reproduce directamente una pista de Catálogo Abierto, Música Libre (Internet Archive),
     * NAS o Repos JSON con caché local (máx. 180 MB) y detección inteligente si ya existe local.
     */
    fun playRemoteCatalogTrack(track: RemoteTrack, catalog: List<RemoteTrack> = emptyList()) {
        val localMatch = com.hifi.dacplayer.library.LocalLibraryIndex(_uiState.value.libraryTracks)
            .findMatch(title = track.title, artist = track.artist, fileName = track.fileName)
        if (localMatch != null) {
            playTrackFromList(localMatch, _uiState.value.libraryTracks)
            showToast("En tu biblioteca: ${localMatch.title}")
            return
        }

        scope.launch {
            val cacheDir = java.io.File(context.cacheDir, "catalog_streams").apply { mkdirs() }
            val ext = track.fileName.substringAfterLast('.', "").lowercase()
                .ifBlank { track.format.lowercase().replace(Regex("[^a-z0-9]"), "") }
                .ifBlank { "mp3" }
            val safeKey = track.id.hashCode().toUInt().toString(16) + "_" + track.downloadUrl.length
            val dstFile = java.io.File(cacheDir, "cat_${safeKey}.$ext")
            val coverFile = java.io.File(cacheDir, "cover_${safeKey}.jpg")

            // Guardar portada en caché local para que Mini-Player y Now Playing la muestren al instante
            if (!track.coverUrl.isNullOrBlank() && (!coverFile.exists() || coverFile.length() < 64L)) {
                runCatching {
                    val bmp = loadRemoteCoverUrl(track.coverUrl)
                    if (bmp != null) {
                        coverFile.outputStream().use { out ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                        }
                    }
                }
            }

            if (!dstFile.exists() || dstFile.length() < 512L) {
                showToast("Cargando ${track.title}...")
                val res = repoManager.downloadTrackToFile(track, dstFile) { pct ->
                    _uiState.update { state ->
                        val map = state.downloads.toMutableMap()
                        map[track.id] = TrackDownloadState(track.id, DownloadStatus.DOWNLOADING, pct)
                        state.copy(downloads = map)
                    }
                }
                if (res.isFailure) {
                    val err = res.exceptionOrNull()?.localizedMessage ?: "Error al cargar"
                    _uiState.update { state ->
                        val map = state.downloads.toMutableMap()
                        map[track.id] = TrackDownloadState(track.id, DownloadStatus.FAILED, 0f, err)
                        state.copy(downloads = map)
                    }
                    showToast("No se pudo reproducir: $err")
                    return@launch
                }
                _uiState.update { state ->
                    val map = state.downloads.toMutableMap()
                    map.remove(track.id)
                    state.copy(downloads = map)
                }
                runCatching {
                    val files = cacheDir.listFiles()?.filter { it.name.startsWith("cat_") }?.sortedBy { it.lastModified() }.orEmpty()
                    var total = files.sumOf { it.length() }
                    val maxBytes = 180L * 1024L * 1024L
                    for (f in files) {
                        if (total <= maxBytes) break
                        if (f == dstFile) continue
                        val sz = f.length()
                        if (f.delete()) total -= sz
                    }
                }
            } else {
                runCatching { dstFile.setLastModified(System.currentTimeMillis()) }
            }

            playLocalFileWithMetadata(
                file = dstFile,
                title = track.title.ifBlank { track.fileName.substringBeforeLast('.') },
                artist = track.artist.ifBlank { track.repoName },
                album = track.album,
                coverFile = coverFile.takeIf { it.exists() && it.length() > 64L },
                sampleRate = track.sampleRate
            )
            showToast("Reproduciendo: ${track.title}")
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Ecualizador Paramétrico 64-bit (Bit-Perfect Bypass / Live DSP)
    // ════════════════════════════════════════════════════════════════════

    fun updateEqState(newState: EqState) {
        eqStore.save(newState)
        newState.applyToNativeEngine()
        systemPlayer.applyEq(newState)
        _uiState.update { it.copy(eqState = newState) }
    }

    fun toggleEqEnabled(enabled: Boolean) {
        val cur = _uiState.value.eqState
        updateEqState(
            cur.copy(
                enabled = enabled,
                presetName = if (!enabled) "Flat (Bypass)" else cur.presetName
            )
        )
    }

    fun applyEqPreset(presetName: String) {
        val preset = EqPresets.all.firstOrNull { it.first == presetName }?.second ?: return
        updateEqState(preset)
    }

    fun updateEqBand(updatedBand: EqBand) {
        val cur = _uiState.value.eqState
        val newBands = cur.bands.map { if (it.index == updatedBand.index) updatedBand else it }
        updateEqState(cur.copy(enabled = true, presetName = "Custom", bands = newBands))
    }

    fun updateEqPreamp(preampDb: Double) {
        val cur = _uiState.value.eqState
        updateEqState(cur.copy(preampDb = preampDb, presetName = "Custom"))
    }

    // ════════════════════════════════════════════════════════════════════
    // Biblioteca por carpetas persistentes
    // ════════════════════════════════════════════════════════════════════

    fun addMusicFolder(treeUri: Uri) {
        val updated = libraryManager.saveFolder(treeUri)
        _uiState.update { it.copy(savedFolders = updated, lastError = null) }
        rescanLibrary()
    }

    fun removeMusicFolder(treeUri: Uri) {
        val updated = libraryManager.removeFolder(treeUri)
        _uiState.update { it.copy(savedFolders = updated) }
        if (updated.isEmpty()) {
            scanJob?.cancel()
            libraryManager.clearCache()
            _uiState.update { it.copy(libraryTracks = emptyList(), isScanningLibrary = false) }
        } else {
            rescanLibrary()
        }
    }

    fun rescanLibrary() {
        if (scanJob?.isActive == true) return
        scanJob = scope.launch {
            _uiState.update { it.copy(isScanningLibrary = true) }
            val tracks = libraryManager.scanAllFolders(
                onPartialProgress = { partial ->
                    _uiState.update { it.copy(libraryTracks = partial) }
                }
            )
            _uiState.update {
                it.copy(
                    savedFolders = libraryManager.getSavedFolders(),
                    libraryTracks = tracks,
                    isScanningLibrary = false
                )
            }
        }
    }

    fun getCachedArtwork(trackId: String?, maxSizePx: Int = 256): Bitmap? {
        if (trackId.isNullOrEmpty()) return null
        return libraryManager.getCachedArtwork(trackId, maxSizePx)
    }

    fun getCachedArtwork(track: LibraryTrack?, maxSizePx: Int = 256): Bitmap? {
        if (track == null) return null
        return libraryManager.getCachedArtwork(track, maxSizePx)
    }

    suspend fun loadArtwork(track: LibraryTrack, maxSizePx: Int = 512): Bitmap? {
        return libraryManager.loadArtwork(track, maxSizePx)
    }

    // ════════════════════════════════════════════════════════════════════
    // Cola de reproducción (Queue)
    // ════════════════════════════════════════════════════════════════════

    fun playTrackFromList(track: LibraryTrack, list: List<LibraryTrack>) {
        if (_uiState.value.activeRemotePeer != null) {
            _uiState.update { it.copy(activeRemotePeer = null, remoteSnapshot = null, remoteArtwork = null) }
        }
        val queueList = if (list.isNotEmpty()) list else listOf(track)
        originalQueue = queueList
        val st = _uiState.value
        if (st.shuffleMode != ShuffleMode.OFF && queueList.size > 1) {
            val shuffled = buildShuffledList(queueList, track.id, st.shuffleMode == ShuffleMode.SMART, st)
            _uiState.update { it.copy(queue = shuffled, queueIndex = 0) }
        } else {
            val idx = queueList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
            _uiState.update { it.copy(queue = queueList, queueIndex = idx) }
        }
        playTrackInternal(track, sacdTrackIndex = track.sacdTrackIndex.coerceAtLeast(0))
    }

    fun playAll(tracks: List<LibraryTrack> = _uiState.value.libraryTracks) {
        if (tracks.isEmpty()) return
        playTrackFromList(tracks.first(), tracks)
    }

    fun playNextInQueue(track: LibraryTrack) {
        _uiState.update { state ->
            val mutable = state.upNextQueue.toMutableList()
            mutable.add(0, track)
            state.copy(upNextQueue = mutable)
        }
        showToast("Siguiente en cola: ${track.title}")
    }

    fun addToQueue(track: LibraryTrack) {
        _uiState.update { state ->
            val mutable = state.upNextQueue.toMutableList()
            mutable.add(track)
            state.copy(upNextQueue = mutable)
        }
        showToast("Agregada a la cola: ${track.title}")
    }

    fun removeFromUpNext(index: Int) {
        _uiState.update { state ->
            if (index !in state.upNextQueue.indices) return@update state
            val mutable = state.upNextQueue.toMutableList()
            mutable.removeAt(index)
            state.copy(upNextQueue = mutable)
        }
    }

    fun moveUpNext(from: Int, to: Int) {
        _uiState.update { state ->
            if (from !in state.upNextQueue.indices || to !in state.upNextQueue.indices || from == to) return@update state
            val mutable = state.upNextQueue.toMutableList()
            val item = mutable.removeAt(from)
            mutable.add(to, item)
            state.copy(upNextQueue = mutable)
        }
    }

    fun clearUpNext() {
        _uiState.update { it.copy(upNextQueue = emptyList()) }
        showToast("Cola vaciada")
    }

    fun playUpNextIndex(index: Int) {
        val st = _uiState.value
        if (index !in st.upNextQueue.indices) return
        val track = st.upNextQueue[index]
        val newUpNext = st.upNextQueue.toMutableList().apply { removeAt(index) }
        val newQueue = st.queue.toMutableList()
        val insertAt = (st.queueIndex + 1).coerceIn(0, newQueue.size)
        newQueue.add(insertAt, track)
        _uiState.update { it.copy(upNextQueue = newUpNext, queue = newQueue, queueIndex = insertAt) }
        playTrackInternal(track, sacdTrackIndex = track.sacdTrackIndex.coerceAtLeast(0))
    }

    fun moveInQueue(from: Int, to: Int) {
        _uiState.update { state ->
            if (from !in state.queue.indices || to !in state.queue.indices || from == to) return@update state
            if (from <= state.queueIndex || to <= state.queueIndex) return@update state
            val mutable = state.queue.toMutableList()
            val item = mutable.removeAt(from)
            mutable.add(to, item)
            state.copy(queue = mutable)
        }
    }

    fun removeFromQueue(index: Int) {
        _uiState.update { state ->
            if (index !in state.queue.indices || index == state.queueIndex) return@update state
            val mutable = state.queue.toMutableList()
            mutable.removeAt(index)
            val newIdx = when {
                mutable.isEmpty() -> -1
                index < state.queueIndex -> state.queueIndex - 1
                else -> state.queueIndex
            }
            state.copy(queue = mutable, queueIndex = newIdx)
        }
    }

    fun clearQueue() {
        val current = _uiState.value.currentTrack
        _uiState.update {
            if (current != null && it.isAnythingPlaying) {
                it.copy(queue = listOf(current), upNextQueue = emptyList(), queueIndex = 0)
            } else {
                it.copy(queue = emptyList(), upNextQueue = emptyList(), queueIndex = -1)
            }
        }
    }

    fun playQueueIndex(index: Int) {
        val q = _uiState.value.queue
        if (index !in q.indices) return
        _uiState.update { it.copy(queueIndex = index) }
        playTrackInternal(q[index], sacdTrackIndex = q[index].sacdTrackIndex.coerceAtLeast(0))
    }

    fun skipNext() {
        val remote = _uiState.value.activeRemotePeer
        if (remote != null) {
            scope.launch {
                connectService.sendCommand(remote, "next")
                delay(180L)
                pollActiveRemotePeer()
            }
            return
        }
        val state = _uiState.value
        if (state.isLiveRadio) {
            skipNextRadioStation()
            return
        }
        // Solo avanzar internamente si es un SACD ISO antiguo no expandido
        val album = state.sacdAlbum
        if ((state.currentTrack?.sacdTrackIndex ?: -1) < 0 &&
            album != null && album.activeTrackIndex + 1 < album.tracks.size
        ) {
            selectSacdTrack(album.activeTrackIndex + 1)
            return
        }
        if (state.upNextQueue.isNotEmpty()) {
            playUpNextIndex(0)
            return
        }
        if (state.currentTrack?.id?.startsWith("lan_") == true && lanStreamPeer != null && lanStreamList.size > 1) {
            val nextIdx = (lanStreamIndex + 1).let { if (it < lanStreamList.size) it else if (state.repeatMode == RepeatMode.ALL) 0 else -1 }
            if (nextIdx >= 0) {
                playRemoteTrackLocally(lanStreamList[nextIdx], lanStreamList)
                return
            }
        }
        val nextIdx = pickNextQueueIndex(isManualSkip = true)
        if (nextIdx >= 0) {
            playQueueIndex(nextIdx)
        }
    }

    fun skipPrevious() {
        val remote = _uiState.value.activeRemotePeer
        if (remote != null) {
            scope.launch {
                connectService.sendCommand(remote, "prev")
                delay(180L)
                pollActiveRemotePeer()
            }
            return
        }
        val state = _uiState.value
        if (state.isLiveRadio) {
            skipPreviousRadioStation()
            return
        }
        // Si llevamos > 4 segundos de canción, volver al inicio de la canción actual
        if (state.dsdStatus.isActive && _playbackPositionSec.value > 4.0) {
            seekTo(0.0)
            return
        }
        val album = state.sacdAlbum
        if ((state.currentTrack?.sacdTrackIndex ?: -1) < 0 &&
            album != null && album.activeTrackIndex > 0
        ) {
            selectSacdTrack(album.activeTrackIndex - 1)
            return
        }
        if (state.currentTrack?.id?.startsWith("lan_") == true && lanStreamPeer != null && lanStreamList.size > 1) {
            val prevIdx = if (lanStreamIndex > 0) lanStreamIndex - 1 else if (state.repeatMode == RepeatMode.ALL) lanStreamList.lastIndex else -1
            if (prevIdx >= 0) {
                playRemoteTrackLocally(lanStreamList[prevIdx], lanStreamList)
                return
            }
        }
        if (state.hasPrevInQueue) {
            playQueueIndex(state.queueIndex - 1)
        } else if (state.repeatMode == RepeatMode.ALL && state.queue.isNotEmpty()) {
            playQueueIndex(state.queue.lastIndex)
        } else if (state.dsdStatus.isActive) {
            seekTo(0.0)
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Modos de Reproducción (Shuffle / Smart Shuffle / Repeat), Favoritos, Playlists, LRCLIB & Archive
    // ════════════════════════════════════════════════════════════════════

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = scope.launch {
            delay(2200L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    fun cycleRepeatMode() {
        val remote = _uiState.value.activeRemotePeer
        if (remote != null) {
            scope.launch {
                connectService.sendCommand(remote, "cycleRepeat")
                delay(120L)
                pollActiveRemotePeer()
            }
            return
        }
        val next = when (_uiState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        collectionsStore.saveRepeatMode(next)
        _uiState.update { it.copy(repeatMode = next) }
        val stNow = _uiState.value
        stNow.currentTrack?.let { trk ->
            if (stNow.dsdStatus.isActive) {
                updateMediaNotificationSession(trk, stNow.sacdAlbum, stNow.dsdStatus, buildSubtitleForStatus(stNow.dsdStatus, stNow), loadArt = false)
            }
        }
        val label = when (next) {
            RepeatMode.OFF -> "Repeat: Off"
            RepeatMode.ALL -> "Repeat: Queue"
            RepeatMode.ONE -> "Repeat: Current Song"
        }
        showToast(label)
    }

    private fun buildShuffledList(
        base: List<LibraryTrack>,
        currentId: String?,
        smart: Boolean,
        state: PlayerUiState
    ): List<LibraryTrack> {
        if (base.size <= 1) return base
        val cur = currentId?.let { id -> base.firstOrNull { it.id == id } }
        val rest = if (cur != null) base.filterNot { it.id == cur.id }.toMutableList() else base.toMutableList()

        if (smart && rest.size > 2) {
            // Smart Shuffle: prioriza favoritos/reproducidos + evita repetir artista consecutivo
            val scored = rest.map { t ->
                val plays = state.playStats[t.id]?.playCount ?: 0
                val favBonus = if (t.id in state.favoriteTrackIds) 1.6 else 0.0
                val key = Random.nextDouble() * (1.0 + ln(1.0 + plays) * 0.45 + favBonus)
                t to key
            }.sortedByDescending { it.second }.map { it.first }.toMutableList()

            var lastArtist = cur?.artist?.trim()?.lowercase().orEmpty()
            for (i in scored.indices) {
                val art = scored[i].artist.trim().lowercase()
                if (lastArtist.isNotEmpty() && art == lastArtist) {
                    val swapIdx = (i + 1 until scored.size).firstOrNull {
                        scored[it].artist.trim().lowercase() != lastArtist
                    }
                    if (swapIdx != null) {
                        val tmp = scored[i]
                        scored[i] = scored[swapIdx]
                        scored[swapIdx] = tmp
                    }
                }
                lastArtist = scored[i].artist.trim().lowercase()
            }
            rest.clear()
            rest.addAll(scored)
        } else {
            rest.shuffle()
        }

        return if (cur != null) listOf(cur) + rest else rest
    }

    fun cycleShuffleMode() {
        val remote = _uiState.value.activeRemotePeer
        if (remote != null) {
            scope.launch {
                connectService.sendCommand(remote, "cycleShuffle")
                delay(140L)
                pollActiveRemotePeer()
            }
            return
        }
        applyLocalCycleShuffle(showFeedback = true)
        val stNow = _uiState.value
        stNow.currentTrack?.let { trk ->
            if (stNow.dsdStatus.isActive) {
                updateMediaNotificationSession(trk, stNow.sacdAlbum, stNow.dsdStatus, buildSubtitleForStatus(stNow.dsdStatus, stNow), loadArt = false)
            }
        }
    }

    private fun applyLocalCycleShuffle(showFeedback: Boolean) {
        val state = _uiState.value
        val next = when (state.shuffleMode) {
            ShuffleMode.OFF -> ShuffleMode.NORMAL
            ShuffleMode.NORMAL -> ShuffleMode.SMART
            ShuffleMode.SMART -> ShuffleMode.OFF
        }
        collectionsStore.saveShuffleMode(next)

        val curId = state.currentTrack?.id ?: state.queue.getOrNull(state.queueIndex)?.id
        when (next) {
            ShuffleMode.NORMAL -> {
                if (originalQueue.isEmpty() && state.queue.isNotEmpty()) {
                    originalQueue = state.queue
                }
                val base = if (originalQueue.isNotEmpty()) originalQueue else state.queue
                val shuffled = buildShuffledList(base, curId, smart = false, state = state)
                val newIdx = if (shuffled.isEmpty()) -1 else 0
                _uiState.update { it.copy(shuffleMode = next, queue = shuffled, queueIndex = newIdx) }
            }
            ShuffleMode.SMART -> {
                if (state.queue.size > 1 && state.queueIndex in state.queue.indices) {
                    val head = state.queue.take(state.queueIndex + 1)
                    val tail = state.queue.drop(state.queueIndex + 1)
                    val smartTail = buildShuffledList(tail, null, smart = true, state = state)
                    _uiState.update { it.copy(shuffleMode = next, queue = head + smartTail) }
                } else {
                    _uiState.update { it.copy(shuffleMode = next) }
                }
            }
            ShuffleMode.OFF -> {
                val restored = if (originalQueue.isNotEmpty()) originalQueue else state.queue
                val newIdx = if (restored.isEmpty()) -1 else restored.indexOfFirst { it.id == curId }.coerceAtLeast(0)
                _uiState.update { it.copy(shuffleMode = next, queue = restored, queueIndex = newIdx) }
            }
        }
        if (showFeedback) {
            val label = when (next) {
                ShuffleMode.OFF -> "Shuffle: Off"
                ShuffleMode.NORMAL -> "Shuffle: On"
                ShuffleMode.SMART -> "Smart Shuffle: Based on your favorites & plays"
            }
            showToast(label)
        }
    }

    fun toggleFavorite(trackId: String) {
        val cur = _uiState.value.favoriteTrackIds.toMutableSet()
        val added = if (cur.contains(trackId)) {
            cur.remove(trackId)
            false
        } else {
            cur.add(trackId)
            true
        }
        collectionsStore.saveFavorites(cur)
        _uiState.update { it.copy(favoriteTrackIds = cur) }
        showToast(if (added) "Added to Favorites" else "Removed from Favorites")
    }

    fun createPlaylist(name: String, initialTrackId: String? = null) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val newPl = UserPlaylist(
            id = UUID.randomUUID().toString(),
            name = clean,
            trackIds = listOfNotNull(initialTrackId)
        )
        val updated = _uiState.value.playlists + newPl
        collectionsStore.savePlaylists(updated)
        _uiState.update { it.copy(playlists = updated) }
        showToast("Playlist \"$clean\" created")
    }

    fun deletePlaylist(playlistId: String) {
        val updated = _uiState.value.playlists.filterNot { it.id == playlistId }
        collectionsStore.savePlaylists(updated)
        _uiState.update { it.copy(playlists = updated) }
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        var plName = "Playlist"
        val updated = _uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                plName = pl.name
                if (trackId in pl.trackIds) pl else pl.copy(trackIds = pl.trackIds + trackId)
            } else pl
        }
        collectionsStore.savePlaylists(updated)
        _uiState.update { it.copy(playlists = updated) }
        showToast("Added to \"$plName\"")
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        val updated = _uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds.filterNot { it == trackId }) else pl
        }
        collectionsStore.savePlaylists(updated)
        _uiState.update { it.copy(playlists = updated) }
    }

    private fun buildActiveLyricsRequest(
        track: LibraryTrack,
        sacdAlbum: SacdAlbumInfo?
    ): LyricsRequest {
        val activeIso = sacdAlbum?.tracks?.getOrNull(sacdAlbum.activeTrackIndex)
        return if (activeIso != null && sacdAlbum != null) {
            LyricsRequest(
                cacheKey = "${track.id}#sacd_${sacdAlbum.activeTrackIndex}",
                trackUri = track.uri,
                displayName = track.displayName,
                extension = track.extension,
                title = activeIso.title.ifBlank { track.title },
                artist = activeIso.performer.ifBlank { sacdAlbum.albumArtist }.ifBlank { track.artist },
                album = sacdAlbum.albumTitle.ifBlank { track.album },
                folderName = track.folderName,
                durationMs = (activeIso.durationSeconds * 1000.0).toLong(),
                isSacdTrack = true
            )
        } else {
            LyricsRequest(
                cacheKey = track.id,
                trackUri = track.uri,
                displayName = track.displayName,
                extension = track.extension,
                title = track.title,
                artist = track.artist,
                album = track.album,
                folderName = track.folderName,
                durationMs = track.durationMs,
                isSacdTrack = track.extension == "iso"
            )
        }
    }

    fun fetchOnlineLyricsForCurrentTrack() {
        val state = _uiState.value
        val track = state.currentTrack ?: return
        if (state.isFetchingLyrics) return
        val req = buildActiveLyricsRequest(track, state.sacdAlbum)
        scope.launch {
            _uiState.update { it.copy(isFetchingLyrics = true, lyricsStatusMessage = null) }
            val result = lyricsLoader.fetchAndSaveOnlineLyrics(req, _uiState.value.savedFolders)
            if (_uiState.value.currentTrack?.id == track.id &&
                _uiState.value.sacdAlbum?.activeTrackIndex == state.sacdAlbum?.activeTrackIndex
            ) {
                result.onSuccess { lyrics ->
                    _uiState.update {
                        it.copy(
                            currentLyrics = lyrics,
                            isFetchingLyrics = false,
                            lyricsStatusMessage = if (lyrics.isSynced) "Synced lyrics saved" else "Plain lyrics saved"
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isFetchingLyrics = false,
                            lyricsStatusMessage = err.localizedMessage ?: "No lyrics found on LRCLIB"
                        )
                    }
                }
            } else {
                _uiState.update { it.copy(isFetchingLyrics = false) }
            }
        }
    }

    fun searchLyricsCandidates(customQuery: String) {
        scope.launch {
            _uiState.update { it.copy(isSearchingLyricsCandidates = true, lyricsCandidates = emptyList()) }
            val res = lyricsLoader.searchLyricsCandidates(customQuery)
            _uiState.update {
                it.copy(
                    lyricsCandidates = res.getOrDefault(emptyList()),
                    isSearchingLyricsCandidates = false
                )
            }
        }
    }

    fun selectLyricsCandidate(candidate: LrclibCandidate) {
        val state = _uiState.value
        val track = state.currentTrack ?: return
        val req = buildActiveLyricsRequest(track, state.sacdAlbum)
        scope.launch {
            val saved = lyricsLoader.saveSelectedCandidate(req, candidate, state.savedFolders)
            _uiState.update {
                it.copy(
                    currentLyrics = saved,
                    lyricsStatusMessage = if (saved.isSynced) "Synced lyrics applied" else "Plain lyrics applied"
                )
            }
            showToast("Lyrics updated: ${candidate.trackName}")
        }
    }

    fun clearCurrentTrackLyrics() {
        val state = _uiState.value
        val track = state.currentTrack ?: return
        val req = buildActiveLyricsRequest(track, state.sacdAlbum)
        lyricsLoader.clearCachedLyrics(req.cacheKey)
        _uiState.update {
            it.copy(
                currentLyrics = null,
                lyricsStatusMessage = "Saved lyrics cleared"
            )
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Control de Volumen Audiófilo (Hardware DAC UAC2 / SW 64-bit / Sistema)
    // ════════════════════════════════════════════════════════════════════

    fun setVolumePercent(percent: Int, showHud: Boolean = false) {
        val clamped = percent.coerceIn(0, 100)
        val remote = _uiState.value.activeRemotePeer
        if (remote != null) {
            _uiState.update { st ->
                st.copy(
                    volumePercent = clamped,
                    volumeDb = systemFractionToDb(clamped, clamped == 0),
                    volumeMuted = clamped == 0,
                    volumeModeLabel = "PC VOL",
                    remoteSnapshot = st.remoteSnapshot?.copy(volumePercent = clamped, muted = clamped == 0)
                )
            }
            if (showHud) triggerVolumeHud()
            scope.launch { connectService.sendCommand(remote, "setVolume", mapOf("percent" to clamped)) }
            return
        }
        val muted = clamped == 0
        volumePrefs.edit()
            .putInt(KEY_VOL_PCT, clamped)
            .putBoolean(KEY_VOL_MUTED, muted)
            .apply()
        applyVolumeInternal(clamped, muted, applyToSystemAudioManager = true, showHud = showHud)
    }

    fun stepVolume(delta: Int, fromHardwareKey: Boolean = false) {
        val cur = _uiState.value
        if (cur.activeRemotePeer != null) {
            val base = cur.remoteSnapshot?.volumePercent ?: cur.volumePercent
            setVolumePercent((base + delta).coerceIn(0, 100), showHud = true)
            return
        }
        if (!cur.isDacConnected && fromHardwareKey) {
            val am = audioManager
            if (am != null) {
                val dir = if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                // flags = 0 evita que Android muestre su barra de volumen del sistema
                runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0) }
                syncSystemVolume(showHud = true)
                return
            }
        }
        val base = if (cur.volumeMuted && delta > 0) 0 else cur.volumePercent
        val next = (base + delta).coerceIn(0, 100)
        setVolumePercent(next, showHud = fromHardwareKey)
    }

    fun toggleMute(showHud: Boolean = true) {
        val cur = _uiState.value
        val remote = cur.activeRemotePeer
        if (remote != null) {
            scope.launch {
                connectService.sendCommand(remote, "toggleMute")
                delay(120L)
                pollActiveRemotePeer()
            }
            if (showHud) triggerVolumeHud()
            return
        }
        val nextMuted = !cur.volumeMuted
        volumePrefs.edit().putBoolean(KEY_VOL_MUTED, nextMuted).apply()
        applyVolumeInternal(cur.volumePercent, nextMuted, applyToSystemAudioManager = true, showHud = showHud)
    }

    fun openVolumeOverlay() {
        triggerVolumeHud()
    }

    fun syncSystemVolume(showHud: Boolean = false) {
        val state = _uiState.value
        if (state.isDacConnected) {
            applyVolumeInternal(state.volumePercent, state.volumeMuted, applyToSystemAudioManager = false, showHud = showHud)
            return
        }
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val pct = ((cur.toDouble() / max.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        val db = systemFractionToDb(pct, cur == 0)
        _uiState.update {
            it.copy(
                volumePercent = pct,
                volumeDb = db,
                volumeMuted = (cur == 0),
                volumeModeLabel = "SYS VOL"
            )
        }
        if (showHud) triggerVolumeHud()
    }

    private fun applyVolumeInternal(
        percent: Int,
        muted: Boolean,
        applyToSystemAudioManager: Boolean,
        showHud: Boolean
    ) {
        val state = _uiState.value
        val conn = state.connectionState as? DacConnectionState.Connected

        if (conn == null) {
            val am = audioManager
            if (applyToSystemAudioManager && am != null) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val targetIdx = if (muted || percent <= 0) 0 else kotlin.math.round((percent / 100.0) * max).toInt().coerceIn(0, max)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetIdx, 0) }
            }
            val db = systemFractionToDb(percent, muted)
            _uiState.update {
                it.copy(
                    volumePercent = percent,
                    volumeDb = db,
                    volumeMuted = muted,
                    volumeModeLabel = "SYS VOL"
                )
            }
            if (showHud) triggerVolumeHud()
            return
        }

        val caps = conn.info.uac2Capabilities
        if (caps != null && caps.hwVolume.supported) {
            val minDb = maxOf(caps.hwVolume.minDb, -60.0)
            val maxDb = caps.hwVolume.maxDb
            val approxDb = when {
                muted || percent <= 0 -> -120.0
                percent >= 100 -> maxDb
                else -> minDb + (maxDb - minDb) * Math.pow(percent / 100.0, 0.58)
            }
            _uiState.update {
                it.copy(
                    volumePercent = percent,
                    volumeDb = approxDb,
                    volumeMuted = muted,
                    volumeModeLabel = "HW DAC VOL"
                )
            }
            if (showHud) triggerVolumeHud()

            volumeApplyJob?.cancel()
            volumeApplyJob = scope.launch(Dispatchers.IO) {
                NativeUsbBridge.setSoftwareVolume(1.0, false) // Bypass digital para mantener bit-perfect
                val appliedDb = NativeUsbBridge.setHardwareVolume(percent, muted)
                if (appliedDb > -500.0) {
                    _uiState.update { it.copy(volumeDb = appliedDb, volumeModeLabel = "HW DAC VOL") }
                } else {
                    // Fallback automático a 64-bit SW si el DAC rechazó SET_CUR de volumen
                    val swDb = systemFractionToDb(percent, muted)
                    val swGain = if (muted || percent <= 0) 0.0 else Math.pow(10.0, swDb / 20.0)
                    NativeUsbBridge.setSoftwareVolume(swGain, muted)
                    _uiState.update { it.copy(volumeDb = swDb, volumeModeLabel = "SW 64-BIT") }
                }
            }
        } else {
            val swDb = systemFractionToDb(percent, muted)
            val swGain = if (muted || percent <= 0) 0.0 else Math.pow(10.0, swDb / 20.0)
            NativeUsbBridge.setSoftwareVolume(swGain, muted)
            _uiState.update {
                it.copy(
                    volumePercent = percent,
                    volumeDb = swDb,
                    volumeMuted = muted,
                    volumeModeLabel = "SW 64-BIT"
                )
            }
            if (showHud) triggerVolumeHud()
        }
    }

    private fun systemFractionToDb(percent: Int, muted: Boolean): Double {
        if (muted || percent <= 0) return -90.0
        if (percent >= 100) return 0.0
        return -50.0 * (1.0 - Math.pow(percent / 100.0, 0.6))
    }

    private fun triggerVolumeHud() {
        volumeHudJob?.cancel()
        _uiState.update { it.copy(showVolumeHud = true) }
        volumeHudJob = scope.launch {
            delay(2300L)
            _uiState.update { it.copy(showVolumeHud = false) }
        }
    }

    fun searchOpenLosslessArchive(query: String) {
        if (_uiState.value.isSearchingArchive) return
        scope.launch {
            _uiState.update { it.copy(isSearchingArchive = true, archiveError = null) }
            val result = repoManager.searchInternetArchiveLossless(query)
            result.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        archiveTracks = list,
                        isSearchingArchive = false,
                        archiveError = if (list.isEmpty()) "No lossless FLAC items found for \"$query\"." else null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearchingArchive = false,
                        archiveError = err.localizedMessage ?: "Search error"
                    )
                }
            }
        }
    }

    private fun pickNextQueueIndex(isManualSkip: Boolean): Int {
        val state = _uiState.value
        val queue = state.queue
        if (queue.isEmpty()) return -1
        if (!isManualSkip && state.repeatMode == RepeatMode.ONE && state.queueIndex in queue.indices) {
            return state.queueIndex
        }
        if (queue.size == 1) {
            return if (state.repeatMode != RepeatMode.OFF) 0 else -1
        }
        // La cola ya está barajada en orden real cuando Shuffle está activo,
        // así que avanzar es lineal y Anterior siempre vuelve a la canción exacta previa.
        val next = state.queueIndex + 1
        return when {
            next in queue.indices -> next
            state.repeatMode == RepeatMode.ALL -> 0
            else -> -1
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Apertura directa de archivo suelto (SAF OpenDocument)
    // ════════════════════════════════════════════════════════════════════

    fun openAndPlayUri(uri: Uri, sacdTrackIndex: Int = 0) {
        val displayName = resolveDisplayName(uri)
        val ext = displayName.substringAfterLast('.', "").lowercase()
        if (ext == "iso") {
            scope.launch {
                val existingExpanded = _uiState.value.libraryTracks.filter { it.uri == uri && it.sacdTrackIndex >= 0 }
                val expanded = if (existingExpanded.isNotEmpty()) {
                    existingExpanded
                } else {
                    withContext(Dispatchers.IO) {
                        libraryManager.expandSacdIsoUri(
                            uri = uri,
                            displayName = displayName,
                            folderName = "SACD ISO",
                            coverFileUri = null
                        )
                    }
                }
                if (expanded.isNotEmpty()) {
                    val idx = sacdTrackIndex.coerceIn(0, expanded.lastIndex)
                    val target = expanded[idx]
                    originalQueue = expanded
                    _uiState.update { it.copy(queue = expanded, queueIndex = idx) }
                    playTrackInternal(target, target.sacdTrackIndex.coerceAtLeast(0))
                }
            }
            return
        }
        val existing = _uiState.value.libraryTracks.firstOrNull { it.uri == uri }
        val track = existing ?: LibraryTrack(
            id = uri.toString(),
            uri = uri,
            folderName = "Single File",
            displayName = displayName,
            title = displayName.substringBeforeLast('.'),
            artist = if (ext == "dsf" || ext == "dff" || ext == "iso") "DSD Audio" else "Local File",
            album = "",
            extension = ext,
            badge = when (ext) {
                "dsf", "dff", "iso" -> AudioQualityBadge.DSD
                "flac", "wav" -> AudioQualityBadge.SQ
                else -> AudioQualityBadge.STD
            }
        )
        val currentQueue = _uiState.value.queue
        val idxInQueue = currentQueue.indexOfFirst { it.id == track.id }
        if (idxInQueue >= 0) {
            _uiState.update { it.copy(queueIndex = idxInQueue) }
        } else {
            _uiState.update { it.copy(queue = listOf(track), queueIndex = 0) }
        }
        playTrackInternal(track, sacdTrackIndex)
    }

    fun selectSacdTrack(trackIndex: Int) {
        val st = _uiState.value
        val current = st.currentTrack ?: return
        if (st.usingSystemOutput && systemPlayer.selectSacdTrack(trackIndex)) {
            val status = systemPlayer.getStatus()
            val album = parseSacdJsonSafe(systemPlayer.getSacdAlbumJson())
            _playbackPositionSec.value = status.positionSeconds
            _uiState.update { it.copy(dsdStatus = status.stableForUi(), sacdAlbum = album) }
            return
        }
        playTrackInternal(current, sacdTrackIndex = trackIndex)
    }

    private fun parseSacdJsonSafe(raw: String): SacdAlbumInfo? {
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val tracksArr = root.optJSONArray("tracks") ?: JSONArray()
            val tracks = (0 until tracksArr.length()).mapNotNull { i ->
                val o = tracksArr.optJSONObject(i) ?: return@mapNotNull null
                com.hifi.dacplayer.nativeaudio.SacdTrackItem(
                    index = o.optInt("index", i),
                    number = o.optInt("trackNumber", o.optInt("number", i + 1)),
                    title = o.optString("title", "Track ${i + 1}"),
                    performer = o.optString("performer", ""),
                    durationSeconds = o.optDouble("durationSeconds", 0.0)
                )
            }
            SacdAlbumInfo(
                albumTitle = root.optString("albumTitle", "SACD Album"),
                albumArtist = root.optString("albumArtist", "Unknown Artist"),
                isDst = root.optBoolean("isDst", false),
                activeTrackIndex = root.optInt("activeTrackIndex", 0),
                tracks = tracks
            )
        }.getOrNull()
    }

    // ════════════════════════════════════════════════════════════════════
    // Motor de reproducción Dual (USB Exclusive C++20 <-> Bluetooth/Sistema)
    // ════════════════════════════════════════════════════════════════════

    private fun playTrackInternal(track: LibraryTrack, sacdTrackIndex: Int) {
        val conn = _uiState.value.connectionState

        // Cancelar cualquier cambio de canción previo en curso para evitar crashes de concurrencia
        playJob?.cancel()
        lyricsJob?.cancel()

        playJob = scope.launch {
            autoAdvancing = false
            handledQueueEnd = false
            recentPlayedIds.addLast(track.id)
            while (recentPlayedIds.size > 15) recentPlayedIds.removeFirst()

            _uiState.update {
                it.copy(
                    currentTrack = track,
                    currentLyrics = null,
                    isFetchingLyrics = false,
                    lyricsStatusMessage = null,
                    lyricsCandidates = emptyList(),
                    isLiveRadio = false,
                    activeRadioStation = null,
                    lastError = null
                )
            }

            // Si es una hoja .CUE, resolver archivo de audio y lista de pistas
            var effectiveTrack = track
            if (track.extension.equals("cue", ignoreCase = true)) {
                val cue = withContext(Dispatchers.IO) {
                    CueSheetParser.parse(context, track.uri, _uiState.value.savedFolders.map { it.treeUri })
                }
                if (cue != null) {
                    _uiState.update { it.copy(cueAlbum = cue) }
                    effectiveTrack = track.copy(
                        uri = cue.audioUri,
                        title = cue.albumTitle,
                        artist = cue.albumArtist,
                        extension = "flac"
                    )
                } else {
                    _uiState.update { it.copy(cueAlbum = null, lastError = "No se encontró el archivo de audio del .CUE") }
                    return@launch
                }
            } else {
                _uiState.update { it.copy(cueAlbum = null) }
            }

            launch(Dispatchers.IO) {
                val updatedStats = collectionsStore.recordPlay(track.id)
                _uiState.update { it.copy(playStats = updatedStats) }
                lastFmScrobbler.onTrackStarted(track.id, track.title, track.artist, track.album, track.durationMs / 1000L)
                _uiState.update { it.copy(lastFmStatus = lastFmScrobbler.getStatus()) }
            }

            // En SACD .iso cargamos las letras después de obtener la pista activa real del disco
            if (track.extension != "iso") {
                lyricsJob = scope.launch {
                    val req = buildActiveLyricsRequest(track, null)
                    val lyrics = lyricsLoader.loadLyricsForRequest(req, _uiState.value.savedFolders)
                    if (_uiState.value.currentTrack?.id == track.id) {
                        _uiState.update { it.copy(currentLyrics = lyrics) }
                    }
                }
            }

            // ── MODO SALIDA DEL SISTEMA (Bluetooth / Audífonos / Altavoz) ──
            if (conn !is DacConnectionState.Connected) {
                val status = withContext(Dispatchers.IO) {
                    systemPlayer.play(effectiveTrack.uri, effectiveTrack.displayName, sacdTrackIndex)
                }
                if (status != null) {
                    consumeSavedLongTrackPosition(track.id, status.durationSeconds)?.let { resumeSec ->
                        withContext(Dispatchers.IO) { systemPlayer.seekTo(resumeSec) }
                    }
                    val outInfo = systemPlayer.detectActiveOutput()
                    val sacdAlbum = if (track.extension.equals("iso", ignoreCase = true)) {
                        withContext(Dispatchers.IO) { parseSacdJsonSafe(systemPlayer.getSacdAlbumJson()) }
                    } else null
                    val rateStr = Uac2Capabilities.formatSampleRate(status.pcmSampleRate)
                    val subtitle = "${status.container} $rateStr · ${outInfo.deviceName}"
                    _playbackPositionSec.value = status.positionSeconds
                    _liveEngineStats.value = AudioEngineStats()
                    _uiState.update {
                        it.copy(
                            usingSystemOutput = true,
                            systemOutput = outInfo,
                            sacdAlbum = sacdAlbum,
                            dsdStatus = status.stableForUi(),
                            engineStats = AudioEngineStats(),
                            lastError = null
                        )
                    }
                    if (track.isDsdOrIso) {
                        showToast("DSD → PCM $rateStr (${outInfo.deviceName})")
                    }
                    syncSystemVolume(showHud = false)
                    updateMediaNotificationSession(
                        track = track,
                        sacdAlbum = sacdAlbum,
                        status = status,
                        subtitle = subtitle,
                        loadArt = true
                    )
                } else {
                    _uiState.update {
                        it.copy(
                            usingSystemOutput = false,
                            lastError = "Unable to play ${track.title} via Bluetooth/System output."
                        )
                    }
                }
                return@launch
            }

            // ── MODO DAC USB EXCLUSIVO BIT-PERFECT (C++20 usbdevfs) ──
            systemPlayer.stop()

            val result: Triple<DsdPlaybackStatus?, SacdAlbumInfo?, String?> = withContext(Dispatchers.IO) {
                try {
                    val pfd = context.contentResolver.openFileDescriptor(effectiveTrack.uri, "r")
                        ?: return@withContext Triple(null, null, "Unable to open file descriptor for ${effectiveTrack.displayName}")

                    pfd.use { descriptor ->
                        val status = NativeUsbBridge.playAudioFile(descriptor.fd, sacdTrackIndex)
                        if (status == null) {
                            val caps = conn.info.uac2Capabilities
                            val hint = if (caps != null && caps.maxSampleRate < 176400 && track.isDsdOrIso) {
                                "DAC max rate (${caps.formattedMaxSampleRate}) is below required sample rate."
                            } else {
                                "Unsupported format or DAC rejected stream for ${track.displayName}."
                            }
                            Triple(null, null, hint)
                        } else {
                            val album = if (status.isSacdIso) NativeUsbBridge.getSacdAlbum() else null
                            Triple(status, album, null)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error opening audio file ${track.displayName}", e)
                    Triple(null, null, e.localizedMessage ?: "Failed to read file")
                }
            }

            val (status, sacdAlbum, errorMsg) = result

            // Fallback automático a DSD -> PCM si el DAC USB conectado no soporta DSD/DoP
            if (status == null && track.isDsdOrIso) {
                val pcmStatus = withContext(Dispatchers.IO) {
                    systemPlayer.play(effectiveTrack.uri, effectiveTrack.displayName, sacdTrackIndex)
                }
                if (pcmStatus != null) {
                    val outInfo = systemPlayer.detectActiveOutput()
                    val fallbackSacd = if (track.extension.equals("iso", ignoreCase = true)) {
                        withContext(Dispatchers.IO) { parseSacdJsonSafe(systemPlayer.getSacdAlbumJson()) }
                    } else null
                    val rateStr = Uac2Capabilities.formatSampleRate(pcmStatus.pcmSampleRate)
                    _playbackPositionSec.value = pcmStatus.positionSeconds
                    _liveEngineStats.value = AudioEngineStats()
                    _uiState.update {
                        it.copy(
                            usingSystemOutput = true,
                            systemOutput = outInfo,
                            sacdAlbum = fallbackSacd,
                            dsdStatus = pcmStatus.stableForUi(),
                            engineStats = AudioEngineStats(),
                            lastError = null
                        )
                    }
                    showToast("DAC sin soporte DSD: convirtiendo a PCM $rateStr")
                    updateMediaNotificationSession(
                        track = track,
                        sacdAlbum = fallbackSacd,
                        status = pcmStatus,
                        subtitle = "${pcmStatus.container} $rateStr",
                        loadArt = true
                    )
                    return@launch
                }
            }
            val stats = withContext(Dispatchers.IO) { NativeUsbBridge.getEngineStats() } ?: AudioEngineStats()
            val dsd = status ?: withContext(Dispatchers.IO) { NativeUsbBridge.getDsdStatus() } ?: DsdPlaybackStatus()

            _playbackPositionSec.value = dsd.positionSeconds
            _liveEngineStats.value = stats
            _uiState.update {
                it.copy(
                    usingSystemOutput = false,
                    sacdAlbum = sacdAlbum,
                    engineStats = stats.stableForUi(),
                    dsdStatus = dsd.stableForUi(),
                    lastError = errorMsg
                )
            }

            if (track.extension == "iso" || sacdAlbum != null) {
                lyricsJob = scope.launch {
                    val req = buildActiveLyricsRequest(track, sacdAlbum)
                    val lyrics = lyricsLoader.loadLyricsForRequest(req, _uiState.value.savedFolders)
                    if (_uiState.value.currentTrack?.id == track.id) {
                        _uiState.update { it.copy(currentLyrics = lyrics) }
                    }
                }
            }

            if (status != null) {
                consumeSavedLongTrackPosition(track.id, dsd.durationSeconds)?.let { resumeSec ->
                    withContext(Dispatchers.IO) { NativeUsbBridge.seekDsd(resumeSec) }
                }
                val formatDesc = when {
                    status.isPcmContainer ->
                        "${status.container} ${Uac2Capabilities.formatSampleRate(status.pcmSampleRate)} / ${status.pcmBitsPerSample}-bit Bit-Perfect"
                    status.nativeDsd ->
                        "${status.container} · ${status.dsdLabel} Native Raw"
                    else ->
                        "${status.container} · ${status.dsdLabel} DoP v1.1 (${Uac2Capabilities.formatSampleRate(status.dopPcmRate)})"
                }
                updateMediaNotificationSession(
                    track = track,
                    sacdAlbum = sacdAlbum,
                    status = dsd,
                    subtitle = formatDesc,
                    loadArt = true
                )
            }
        }
    }

    fun setPlaybackPaused(paused: Boolean) {
        val state = _uiState.value
        val curPos = _playbackPositionSec.value
        if (paused) {
            flushListeningArchive()
            pausedAtMs = System.currentTimeMillis()
            state.currentTrack?.let { trk ->
                saveLongTrackPosition(trk.id, curPos, state.dsdStatus.durationSeconds)
            }
        } else {
            val pausedDur = if (pausedAtMs > 0L) System.currentTimeMillis() - pausedAtMs else 0L
            pausedAtMs = 0L
            if (smartRewindFlag && pausedDur >= 15_000L && curPos > 2.0) {
                val rew = (curPos - 5.0).coerceAtLeast(0.0)
                if (state.usingSystemOutput) systemPlayer.seekTo(rew) else NativeUsbBridge.seekDsd(rew)
                _playbackPositionSec.value = rew
            }
        }
        if (state.usingSystemOutput) {
            systemPlayer.setPaused(paused)
            val newStatus = systemPlayer.getStatus()
            _playbackPositionSec.value = newStatus.positionSeconds
            _uiState.update { it.copy(dsdStatus = newStatus.stableForUi()) }
            state.currentTrack?.let { trk ->
                updateMediaNotificationSession(
                    track = trk,
                    sacdAlbum = state.sacdAlbum,
                    status = newStatus,
                    subtitle = buildSubtitleForStatus(newStatus, state),
                    loadArt = false
                )
            }
            return
        }

        if (state.dsdStatus.isActive) {
            NativeUsbBridge.setDsdPaused(paused)
            val updatedDsd = state.dsdStatus.copy(state = if (paused) "PAUSED" else "PLAYING")
            _uiState.update { it.copy(dsdStatus = updatedDsd.stableForUi()) }
            state.currentTrack?.let { trk ->
                updateMediaNotificationSession(
                    track = trk,
                    sacdAlbum = state.sacdAlbum,
                    status = updatedDsd.copy(positionSeconds = _playbackPositionSec.value),
                    subtitle = buildSubtitleForStatus(updatedDsd, state),
                    loadArt = false
                )
            }
        } else if (!paused && state.currentTrack != null) {
            val trackIdx = if (state.currentTrack.sacdTrackIndex >= 0) state.currentTrack.sacdTrackIndex else (state.sacdAlbum?.activeTrackIndex ?: 0)
            playTrackInternal(state.currentTrack, trackIdx)
        }
    }

    fun togglePlayPause() {
        val remote = _uiState.value.activeRemotePeer
        if (remote != null) {
            scope.launch {
                connectService.sendCommand(remote, "toggle")
                delay(140L)
                pollActiveRemotePeer()
            }
            return
        }
        val state = _uiState.value
        if (state.dsdStatus.isActive) {
            setPlaybackPaused(state.dsdStatus.isPlaying)
        } else if (state.isLiveRadio && state.activeRadioStation != null) {
            playRadioStation(state.activeRadioStation)
        } else if (state.currentTrack != null) {
            val trackIdx = if (state.currentTrack.sacdTrackIndex >= 0) state.currentTrack.sacdTrackIndex else (state.sacdAlbum?.activeTrackIndex ?: 0)
            playTrackInternal(state.currentTrack, trackIdx)
        }
    }

    fun seekTo(seconds: Double) {
        val remote = _uiState.value.activeRemotePeer
        if (remote != null) {
            val targetMs = (seconds * 1000.0).toLong().coerceAtLeast(0L)
            _uiState.update { st ->
                st.copy(remoteSnapshot = st.remoteSnapshot?.copy(positionMs = targetMs))
            }
            scope.launch {
                connectService.sendCommand(remote, "seek", mapOf("positionMs" to targetMs))
                delay(180L)
                pollActiveRemotePeer()
            }
            return
        }
        val state = _uiState.value
        if (!state.dsdStatus.isActive) return
        if (state.usingSystemOutput) {
            systemPlayer.seekTo(seconds)
        } else {
            NativeUsbBridge.seekDsd(seconds)
        }
        val updatedDsd = state.dsdStatus.copy(positionSeconds = seconds)
        _playbackPositionSec.value = seconds
        state.currentTrack?.let { trk ->
            updateMediaNotificationSession(
                track = trk,
                sacdAlbum = state.sacdAlbum,
                status = updatedDsd,
                subtitle = buildSubtitleForStatus(updatedDsd, state),
                loadArt = false
            )
        }
    }

    private fun buildSubtitleForStatus(status: DsdPlaybackStatus, state: PlayerUiState): String {
        return when {
            state.usingSystemOutput -> {
                val rateStr = Uac2Capabilities.formatSampleRate(status.pcmSampleRate)
                "${status.container} $rateStr · ${state.systemOutput.deviceName}"
            }
            status.isPcmContainer ->
                "${status.container} ${Uac2Capabilities.formatSampleRate(status.pcmSampleRate)} / ${status.pcmBitsPerSample}-bit Bit-Perfect"
            status.nativeDsd ->
                "${status.container} · ${status.dsdLabel} Native Raw"
            else ->
                "${status.container} · ${status.dsdLabel} DoP v1.1"
        }
    }

    private fun updateMediaNotificationSession(
        track: LibraryTrack,
        sacdAlbum: SacdAlbumInfo?,
        status: DsdPlaybackStatus,
        subtitle: String,
        loadArt: Boolean
    ) {
        val activeIso = sacdAlbum?.tracks?.getOrNull(sacdAlbum.activeTrackIndex)
        val title = activeIso?.title?.ifBlank { track.title } ?: track.title
        val artist = activeIso?.performer?.ifBlank { sacdAlbum?.albumArtist.orEmpty() }?.ifBlank { track.artist } ?: track.artist
        val album = sacdAlbum?.albumTitle?.ifBlank { track.album } ?: track.album
        val posMs = (status.positionSeconds * 1000.0).toLong().coerceAtLeast(0L)
        val durMs = (status.durationSeconds * 1000.0).toLong().coerceAtLeast(0L)

        runCatching {
            HiFiPlaybackService.startOrUpdate(
                context = context,
                title = title,
                subtitle = subtitle,
                artist = artist,
                album = album,
                isPlaying = status.isPlaying,
                positionMs = posMs,
                durationMs = durMs
            )
            HiFiWidgetProvider.updateAllWidgets(
                context = context,
                title = title,
                subtitle = artist.ifBlank { subtitle },
                isPlaying = status.isPlaying,
                isRemote = false,
                artwork = null
            )
        }

        if (loadArt) {
            scope.launch {
                val bmp = libraryManager.loadArtwork(track, 320)
                if (_uiState.value.currentTrack?.id == track.id && bmp != null) {
                    val cur = _uiState.value
                    runCatching {
                        HiFiPlaybackService.startOrUpdate(
                            context = context,
                            title = title,
                            subtitle = subtitle,
                            artist = artist,
                            album = album,
                            isPlaying = cur.dsdStatus.isPlaying,
                            positionMs = (_playbackPositionSec.value * 1000.0).toLong().coerceAtLeast(0L),
                            durationMs = (cur.dsdStatus.durationSeconds * 1000.0).toLong().coerceAtLeast(0L),
                            artwork = bmp
                        )
                        HiFiWidgetProvider.updateAllWidgets(
                            context = context,
                            title = title,
                            subtitle = artist.ifBlank { subtitle },
                            isPlaying = cur.dsdStatus.isPlaying,
                            isRemote = false,
                            artwork = bmp
                        )
                    }
                }
            }
        }
    }

    fun stopPlayback() {
        flushListeningArchive()
        playJob?.cancel()
        lyricsJob?.cancel()
        scope.launch {
            withContext(Dispatchers.IO) {
                systemPlayer.stop()
                NativeUsbBridge.stopDsd()
                NativeUsbBridge.stopStream()
            }
            runCatching { HiFiPlaybackService.stop(context) }
            _playbackPositionSec.value = 0.0
            _liveEngineStats.value = AudioEngineStats()
            _uiState.update {
                it.copy(
                    usingSystemOutput = false,
                    dsdStatus = DsdPlaybackStatus(),
                    engineStats = AudioEngineStats(),
                    lastError = null
                )
            }
        }
    }

    fun startTestTone() {
        val conn = _uiState.value.connectionState as? DacConnectionState.Connected ?: return
        val caps = conn.info.uac2Capabilities
        val preferredRate = caps?.allSampleRates?.firstOrNull { it == 96000 || it == 48000 || it == 44100 }
            ?: caps?.allSampleRates?.firstOrNull()
            ?: 48000
        val preferredDepth = (caps?.maxBitDepth ?: 24).coerceIn(16, 32)

        scope.launch {
            systemPlayer.stop()
            val ok = withContext(Dispatchers.IO) {
                NativeUsbBridge.startTestTone(
                    sampleRate = preferredRate,
                    bitDepth = preferredDepth,
                    frequencyHz = 440.0
                )
            }
            _uiState.update {
                it.copy(
                    usingSystemOutput = false,
                    sacdAlbum = null,
                    lastError = if (ok) null else "Failed to start USB isochronous test tone."
                )
            }
        }
    }

    fun rescanUsb() {
        _uiState.update { it.copy(lastError = null) }
        dacManager.scanConnectedDevices()
    }

    fun dismissError() {
        _uiState.update { it.copy(lastError = null) }
    }

    /**
     * Guarda un archivo de audio local temporal (p. ej. descargado vía MTProto/TDLib)
     * en la carpeta KAIRO_Downloads del almacenamiento (MediaStore o fallback interno)
     * y lo indexa inmediatamente en la biblioteca.
     */
    fun saveLocalAudioToLibrary(
        sourceFile: java.io.File,
        displayName: String,
        titleHint: String = "",
        artistHint: String = "",
        onDone: (Boolean, String) -> Unit
    ) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                if (!sourceFile.exists() || sourceFile.length() < 128L) {
                    return@withContext null to "Archivo temporal no disponible"
                }
                val safeName = displayName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { sourceFile.name }
                val ext = safeName.substringAfterLast('.', "").lowercase()
                val mime = when (ext) {
                    "flac" -> "audio/flac"
                    "wav" -> "audio/wav"
                    "mp3" -> "audio/mpeg"
                    "m4a", "alac", "aac" -> "audio/mp4"
                    "ogg" -> "audio/ogg"
                    "opus" -> "audio/opus"
                    "dsf", "dff", "iso" -> "application/octet-stream"
                    else -> "audio/*"
                }
                var outUri: Uri? = null
                var folderLabel = "KAIRO_Downloads"
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    runCatching {
                        val (col, relPath, effMime) = if (ext in setOf("dsf", "dff", "iso", "wv", "ape")) {
                            Triple(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                "${Environment.DIRECTORY_DOWNLOADS}/KAIRO_Downloads",
                                "application/octet-stream"
                            )
                        } else {
                            Triple(
                                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                                "${Environment.DIRECTORY_MUSIC}/KAIRO_Downloads",
                                mime
                            )
                        }
                        val cv = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                            put(MediaStore.MediaColumns.MIME_TYPE, effMime)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                        val inserted = context.contentResolver.insert(col, cv)
                        if (inserted != null) {
                            var copied = 0L
                            val copyOk = runCatching {
                                context.contentResolver.openOutputStream(inserted, "w")?.use { out ->
                                    sourceFile.inputStream().use { inp -> copied = inp.copyTo(out, 65536) }
                                }
                                copied > 128L
                            }.getOrDefault(false)
                            if (copyOk) {
                                context.contentResolver.update(inserted, ContentValues().apply {
                                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                                }, null, null)
                                outUri = inserted
                            } else {
                                runCatching { context.contentResolver.delete(inserted, null, null) }
                            }
                        }
                    }
                }
                if (outUri == null) {
                    runCatching {
                        val dir = java.io.File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "KAIRO_Downloads").apply { mkdirs() }
                        val dst = java.io.File(dir, safeName)
                        sourceFile.inputStream().use { inp -> dst.outputStream().use { out -> inp.copyTo(out, 65536) } }
                        if (dst.length() > 128L) {
                            outUri = Uri.fromFile(dst)
                            folderLabel = "KAIRO_Downloads"
                        }
                    }
                }
                val finalUri = outUri ?: return@withContext null to "No se pudo guardar en almacenamiento"
                LibraryTrack(
                    id = "tg_${finalUri.toString().hashCode().toUInt().toString(16)}",
                    uri = finalUri,
                    folderName = folderLabel,
                    displayName = safeName,
                    title = titleHint.ifBlank { safeName.substringBeforeLast('.') },
                    artist = artistHint.ifBlank { "Telegram" },
                    album = "KAIRO_Downloads",
                    extension = ext,
                    badge = when (ext) {
                        "dsf", "dff", "iso" -> AudioQualityBadge.DSD
                        "flac", "wav", "alac", "wv", "ape", "aiff" -> AudioQualityBadge.SQ
                        else -> AudioQualityBadge.STD
                    }
                ) to "Guardado en biblioteca: $safeName"
            }
            val (track, msg) = result
            if (track != null) {
                _uiState.update { st ->
                    val merged = if (st.libraryTracks.any { it.id == track.id }) st.libraryTracks else listOf(track) + st.libraryTracks
                    st.copy(libraryTracks = merged)
                }
                onDone(true, msg)
            } else {
                onDone(false, msg)
            }
        }
    }

    fun getLocalIpAddresses(): List<Pair<String, String>> = connectService.getAllLocalIpAddresses()

    fun refreshLocalIp() {
        _uiState.update { it.copy(localIp = connectService.getLocalIpAddress()) }
    }

    fun scanOfflineConnect() {
        refreshLocalIp()
        showToast("Escaneando Hotspot / LAN / Wi-Fi Direct...")
        connectService.scanOfflineSubnets { peer ->
            showToast("Encontrado: ${peer.deviceName} (${peer.ip})")
        }
    }

    fun release() {
        flushListeningArchive()
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.unregisterAudioDeviceCallback(audioDeviceCallback)
        }
        com.hifi.dacplayer.connect.OfflineDirectConnectManager.release()
        com.hifi.dacplayer.telegram.mtproto.TelegramTdClient.shutdown()
        com.hifi.dacplayer.telegram.TelegramBotManager.detach()
        connectService.stop()
        stopTelemetryPolling()
        systemPlayer.stop()
        scope.cancel()
    }

    // ════════════════════════════════════════════════════════════════════
    // HiFi Connect (Control bidireccional Android <-> Windows PC)
    // ════════════════════════════════════════════════════════════════════

    fun refreshConnectAuthUi() {
        _uiState.update {
            it.copy(
                connectPin = connectService.getConnectPin(),
                trustedDevices = connectService.getTrustedDevices(),
                savedPeers = connectService.getSavedPeers()
            )
        }
    }

    fun saveConnectPeer(peer: ConnectPeer) {
        connectService.savePeer(peer)
        refreshConnectAuthUi()
        showToast("Saved: ${peer.deviceName}")
    }

    fun forgetSavedPeer(deviceId: String) {
        connectService.forgetSavedPeer(deviceId)
        val isActive = _uiState.value.activeRemotePeer?.deviceId == deviceId
        if (isActive) {
            _uiState.update {
                it.copy(
                    activeRemotePeer = null,
                    remoteSnapshot = null,
                    remoteLibrary = emptyList(),
                    remoteArtwork = null,
                    pendingPairPeer = null
                )
            }
            syncSystemVolume(showHud = false)
        }
        refreshConnectAuthUi()
        showToast("Device forgotten")
    }

    fun connectSavedPeer(saved: SavedPeer) {
        scope.launch {
            showToast("Connecting to ${saved.deviceName}...")
            val peer = connectService.resolveSavedPeer(saved)
            if (peer == null) {
                showToast("${saved.deviceName} (${saved.ip}) offline")
            } else {
                selectConnectPeer(peer)
            }
        }
    }

    fun regenerateConnectPin() {
        val pin = connectService.regeneratePin()
        _uiState.update { it.copy(connectPin = pin) }
        showToast("Nuevo PIN generado: $pin")
    }

    fun revokeTrustedDevice(deviceId: String) {
        connectService.revokeTrustedDevice(deviceId)
        refreshConnectAuthUi()
        showToast("Dispositivo eliminado de confianza")
    }

    fun cancelPendingPair() {
        _uiState.update { it.copy(pendingPairPeer = null) }
    }

    fun pairWithPeer(peer: ConnectPeer, pin: String) {
        scope.launch {
            val res = connectService.pairWithPeer(peer, pin)
            res.onSuccess {
                _uiState.update { it.copy(pendingPairPeer = null) }
                refreshConnectAuthUi()
                showToast("Emparejado y guardado: ${peer.deviceName}")
                selectConnectPeer(peer)
            }.onFailure { err ->
                showToast(err.message ?: "PIN incorrecto")
            }
        }
    }

    fun selectConnectPeer(peer: ConnectPeer?) {
        lastRemoteArtworkKey = null
        refreshConnectAuthUi()
        if (peer == null) {
            _uiState.update {
                it.copy(
                    activeRemotePeer = null,
                    browsedRemotePeer = null,
                    remoteSnapshot = null,
                    remoteLibrary = emptyList(),
                    remoteArtwork = null,
                    pendingPairPeer = null
                )
            }
            syncSystemVolume(showHud = false)
            showToast("Playing locally on this phone")
            return
        }
        scope.launch {
            val probe = connectService.fetchRemoteState(peer.ip, peer.port, peer.deviceId)
            if (probe != null && probe.requiresPairing) {
                _uiState.update { it.copy(pendingPairPeer = peer) }
                showToast("Ingresa el PIN de ${peer.deviceName} para emparejar")
                return@launch
            }
            connectService.savePeer(peer)
            refreshConnectAuthUi()
            _uiState.update {
                it.copy(
                    activeRemotePeer = peer,
                    browsedRemotePeer = peer,
                    remoteSnapshot = probe,
                    remoteLibrary = emptyList(),
                    remoteArtwork = null,
                    pendingPairPeer = null
                )
            }
            showToast("Connected to ${peer.deviceName}")
            pollActiveRemotePeer()
            val lib = connectService.fetchRemoteLibrary(peer.ip, peer.port, "", 1000, peer.deviceId)
            _uiState.update { it.copy(remoteLibrary = lib) }
        }
    }

    fun addManualPeerIp(ip: String) {
        showToast("Connecting to $ip...")
        connectService.addManualPeer(ip) { peer ->
            scope.launch {
                selectConnectPeer(peer)
            }
        }
    }

    fun playRemoteTrack(trackId: String) {
        val peer = _uiState.value.activeRemotePeer ?: return
        scope.launch {
            connectService.sendCommand(peer, "playTrack", mapOf("trackId" to trackId))
            delay(250L)
            pollActiveRemotePeer()
        }
    }

    fun addRemoteTrackToQueue(trackId: String) {
        val peer = _uiState.value.activeRemotePeer ?: return
        scope.launch {
            connectService.sendCommand(peer, "addToQueue", mapOf("trackId" to trackId))
            showToast("Added to queue on ${peer.deviceName}")
        }
    }

    fun jumpRemoteQueueIndex(index: Int) {
        val peer = _uiState.value.activeRemotePeer ?: return
        scope.launch {
            connectService.sendCommand(peer, "jumpQueue", mapOf("index" to index))
            delay(200L)
            pollActiveRemotePeer()
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // AutoEQ Headphone Finder, Gapless, ReplayGain, CUE, Connect 2.0 & Last.fm
    // ════════════════════════════════════════════════════════════════════

    fun searchAutoEq(query: String) {
        _uiState.update { it.copy(autoEqQuery = query, isSearchingAutoEq = true) }
        scope.launch {
            val res = autoEqRepo.search(query, 25)
            _uiState.update { it.copy(autoEqResults = res, isSearchingAutoEq = false) }
        }
    }

    fun applyAutoEqProfile(item: AutoEqSearchResult) {
        showToast("Cargando perfil AutoEQ: ${item.name}...")
        scope.launch {
            val eq = autoEqRepo.resolveProfile(item)
            if (eq != null) {
                eqStore.save(eq)
                eq.applyToNativeEngine()
                systemPlayer.applyEq(eq)
                _uiState.update { it.copy(eqState = eq) }
                showToast("AutoEQ aplicado: ${item.name}")
            } else {
                showToast("No se pudo descargar el perfil ParametricEQ.txt")
            }
        }
    }

    fun importAutoEqTxt(name: String, txt: String) {
        val eq = AutoEqRepository.parseParametricEqTxt(txt, "AutoEQ: ${name.ifBlank { "Importado" }}")
        if (eq != null) {
            eqStore.save(eq)
            eq.applyToNativeEngine()
            systemPlayer.applyEq(eq)
            _uiState.update { it.copy(eqState = eq) }
            showToast("Perfil importado en EQ 64-bit")
        } else {
            showToast("Formato ParametricEQ.txt no válido")
        }
    }

    fun setReplayGainMode(mode: String) {
        volumePrefs.edit().putString("rg_mode", mode).apply()
        _uiState.update { it.copy(replayGainMode = mode) }
        showToast("ReplayGain: $mode")
    }

    fun setGaplessEnabled(enabled: Boolean) {
        volumePrefs.edit().putBoolean("gapless_enabled", enabled).apply()
        _uiState.update { it.copy(gaplessEnabled = enabled) }
        showToast(if (enabled) "Gapless activado" else "Gapless desactivado")
    }

    fun selectCueTrack(index: Int) {
        val cue = _uiState.value.cueAlbum ?: return
        val entry = cue.tracks.getOrNull(index) ?: return
        _uiState.update { it.copy(cueAlbum = cue.copy(activeTrackIndex = index)) }
        seekTo(entry.startSeconds)
    }

    fun authenticateLastFm(apiKey: String, apiSecret: String, username: String, password: String) {
        scope.launch {
            showToast("Conectando a Last.fm...")
            val (ok, msg) = lastFmScrobbler.authenticate(apiKey, apiSecret, username, password)
            _uiState.update { it.copy(lastFmStatus = lastFmScrobbler.getStatus()) }
            showToast(msg)
        }
    }

    fun setLastFmEnabled(enabled: Boolean) {
        val st = lastFmScrobbler.setEnabled(enabled)
        _uiState.update { it.copy(lastFmStatus = st) }
        showToast(if (enabled) "Last.fm Scrobbling activado" else "Last.fm Scrobbling pausado")
    }

    fun handoffPullFromPc() {
        val peer = _uiState.value.activeRemotePeer ?: return
        val snap = _uiState.value.remoteSnapshot ?: return
        scope.launch {
            showToast("Trayendo \"${snap.title}\" a este celular...")
            connectService.sendCommand(peer, "pause")
            playRemoteStreamOnPhone(peer.ip, peer.port, snap.trackId, snap.title, snap.artist, snap.album, snap.positionMs)
        }
    }

    fun handoffPushToPc() {
        val state = _uiState.value
        val peer = state.activeRemotePeer ?: state.connectPeers.firstOrNull()
        val track = state.currentTrack
        if (peer == null) { showToast("No se detectó tu PC en la red Wi-Fi"); return }
        if (track == null) { showToast("No hay canción activa en el celular"); return }
        scope.launch {
            setPlaybackPaused(true)
            val posMs = (_playbackPositionSec.value * 1000.0).toLong().coerceAtLeast(0L)
            val liveIp = connectService.getLocalIpAddress().ifBlank { state.localIp }
            val ok = connectService.sendCommand(
                peer, "handoffFrom",
                mapOf(
                    "sourceIp" to liveIp,
                    "sourcePort" to HiFiConnectService.HTTP_PORT,
                    "trackId" to track.id,
                    "title" to track.title,
                    "artist" to track.artist,
                    "album" to track.album,
                    "positionMs" to posMs
                )
            )
            if (ok) {
                selectConnectPeer(peer)
                showToast("Reproducción transferida a ${peer.deviceName}")
            } else {
                showToast("No se pudo conectar con ${peer.deviceName}")
            }
        }
    }

    fun openRemoteLibraryFullScreen(peer: ConnectPeer) {
        scope.launch {
            val probe = connectService.fetchRemoteState(peer.ip, peer.port, peer.deviceId)
            if (probe != null && probe.requiresPairing) {
                _uiState.update { it.copy(pendingPairPeer = peer) }
                showToast("Empareja ${peer.deviceName} primero con el PIN")
                return@launch
            }
            _uiState.update {
                it.copy(
                    browsedRemotePeer = peer,
                    isBrowsingRemoteLibraryFullScreen = true,
                    remoteLibraryLoading = true
                )
            }
            val lib = connectService.fetchRemoteLibrary(peer.ip, peer.port, "", 1000, peer.deviceId)
            _uiState.update { it.copy(remoteLibrary = lib, remoteLibraryLoading = false) }
        }
    }

    fun closeRemoteLibraryFullScreen() {
        _uiState.update { it.copy(isBrowsingRemoteLibraryFullScreen = false) }
    }

    fun searchRemoteLibrary(query: String) {
        val peer = _uiState.value.browsedRemotePeer ?: _uiState.value.activeRemotePeer ?: return
        remoteSearchJob?.cancel()
        remoteSearchJob = scope.launch {
            delay(220L)
            _uiState.update { it.copy(remoteLibraryLoading = true) }
            val lib = connectService.fetchRemoteLibrary(peer.ip, peer.port, query.trim(), 1000, peer.deviceId)
            _uiState.update { it.copy(remoteLibrary = lib, remoteLibraryLoading = false) }
        }
    }

    // ── Radio por internet (Radio Browser API, solo reproducción directa) ──

    fun loadRadioStations(
        country: String = _uiState.value.radioCountry,
        tag: String = _uiState.value.radioTag,
        query: String = _uiState.value.radioQuery
    ) {
        radioSearchJob?.cancel()
        val favs = radioRepo.getFavorites()
        _uiState.update {
            it.copy(
                radioCountry = country,
                radioTag = tag,
                radioQuery = query,
                radioFavorites = favs,
                radioLoading = true
            )
        }
        radioSearchJob = scope.launch {
            if (query.isNotBlank()) delay(220L)
            val list = radioRepo.searchStations(country, tag, query, 90)
            _uiState.update { it.copy(radioStations = list, radioLoading = false) }
        }
    }

    fun toggleRadioFavorite(station: RadioStation) {
        val (added, favs) = radioRepo.toggleFavorite(station)
        _uiState.update { st ->
            st.copy(
                radioFavorites = favs,
                radioStations = if (st.radioTag == "favorites") favs else st.radioStations
            )
        }
        showToast(if (added) "Añadida a Tus estaciones" else "Quitada de Tus estaciones")
    }

    fun addCustomRadioStation(name: String, url: String) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            showToast("La URL debe empezar con http:// o https://")
            return
        }
        val favs = radioRepo.addCustomStation(name, cleanUrl)
        _uiState.update { st ->
            st.copy(
                radioFavorites = favs,
                radioStations = if (st.radioTag == "favorites") favs else st.radioStations
            )
        }
        showToast("Estación añadida")
    }

    suspend fun loadRadioFavicon(url: String): Bitmap? = radioRepo.loadFavicon(url)

    fun getCachedRadioFavicon(url: String): Bitmap? = radioRepo.getCachedFavicon(url)

    fun skipNextRadioStation() {
        val st = _uiState.value
        val list = if (st.radioStations.isNotEmpty()) st.radioStations else st.radioFavorites
        if (list.isEmpty()) return
        val curUrl = st.activeRadioStation?.url
        val idx = list.indexOfFirst { it.url == curUrl }
        val next = list[(idx + 1).mod(list.size)]
        playRadioStation(next)
    }

    fun skipPreviousRadioStation() {
        val st = _uiState.value
        val list = if (st.radioStations.isNotEmpty()) st.radioStations else st.radioFavorites
        if (list.isEmpty()) return
        val curUrl = st.activeRadioStation?.url
        val idx = list.indexOfFirst { it.url == curUrl }
        val prev = if (idx <= 0) list.last() else list[idx - 1]
        playRadioStation(prev)
    }

    fun reconnectRadioStation() {
        val st = _uiState.value.activeRadioStation ?: return
        showToast("Reconectando ${st.name}...")
        playRadioStation(st)
    }

    fun playRadioStation(station: RadioStation) {
        playJob?.cancel()
        lyricsJob?.cancel()
        playJob = scope.launch {
            showToast("Conectando radio: ${station.name}...")
            val resolved = radioRepo.resolveStreamUrl(station.url)
            val radioTrack = LibraryTrack(
                id = "radio_${station.uuid}",
                uri = Uri.parse(resolved),
                folderName = "Radio en vivo",
                displayName = "${station.name}.stream",
                title = station.name,
                artist = buildString {
                    if (station.country.isNotBlank()) append(station.country)
                    if (station.codec.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(station.codec.uppercase())
                        if (station.bitrate > 0) append(" ${station.bitrate}k")
                    }
                    if (isEmpty()) append("Radio en vivo")
                },
                album = "Radio en vivo",
                extension = station.codec.ifBlank { "stream" },
                badge = if (station.codec.equals("FLAC", ignoreCase = true)) AudioQualityBadge.SQ else AudioQualityBadge.STD
            )
            _uiState.update {
                it.copy(
                    currentTrack = radioTrack,
                    activeRadioStation = station,
                    isLiveRadio = true,
                    sacdAlbum = null,
                    currentLyrics = null,
                    isFetchingLyrics = false,
                    activeRemotePeer = null,
                    remoteSnapshot = null,
                    lastError = null
                )
            }
            NativeUsbBridge.stopDsd()
            NativeUsbBridge.stopStream()
            val status = withContext(Dispatchers.IO) {
                systemPlayer.play(Uri.parse(resolved), "${station.name}.stream", 0)
            }
            if (status != null) {
                val outInfo = systemPlayer.detectActiveOutput()
                val liveStatus = status.copy(container = "EN VIVO").stableForUi()
                _playbackPositionSec.value = 0.0
                _uiState.update {
                    it.copy(
                        usingSystemOutput = true,
                        systemOutput = outInfo,
                        dsdStatus = liveStatus,
                        lastError = null
                    )
                }
                updateMediaNotificationSession(
                    track = radioTrack,
                    sacdAlbum = null,
                    status = liveStatus,
                    subtitle = "EN VIVO · ${station.country.ifBlank { "Radio" }}",
                    loadArt = false
                )
                showToast("EN VIVO: ${station.name}")
            } else {
                val detail = systemPlayer.getLastError()?.take(90)
                val msg = "No se pudo abrir ${station.name}${if (!detail.isNullOrBlank()) " ($detail)" else ""}"
                _uiState.update { it.copy(isLiveRadio = false, lastError = msg) }
                showToast(msg)
            }
        }
    }

    fun playRemoteTrackLocally(item: RemoteLibraryItem, list: List<RemoteLibraryItem> = _uiState.value.remoteLibrary) {
        val peer = _uiState.value.activeRemotePeer ?: _uiState.value.browsedRemotePeer ?: return
        lanStreamPeer = peer
        lanStreamList = if (list.isNotEmpty()) list else listOf(item)
        lanStreamIndex = lanStreamList.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        scope.launch {
            _uiState.update { it.copy(streamingRemoteTrackId = item.id) }
            showToast("Streaming Lossless: ${item.title}...")
            try {
                playRemoteStreamOnPhone(
                    peer.ip, peer.port, item.id, item.title, item.artist, item.album, 0L,
                    extHint = item.extension, qualityHint = item.quality, sampleRateHint = item.sampleRateHz,
                    peerForBrowse = peer
                )
            } finally {
                _uiState.update { it.copy(streamingRemoteTrackId = null) }
            }
        }
    }

    private fun pruneLanStreamCache(cacheDir: java.io.File, keepFile: java.io.File, maxBytes: Long = 400L * 1024L * 1024L) {
        runCatching {
            val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxBytes) return
            for (f in files.sortedBy { it.lastModified() }) {
                if (total <= maxBytes) break
                if (f.absolutePath == keepFile.absolutePath) continue
                val sz = f.length()
                if (f.delete()) total -= sz
            }
        }
    }

    private suspend fun playRemoteStreamOnPhone(
        srcIp: String, srcPort: Int, remoteTrackId: String,
        title: String, artist: String, album: String, seekMs: Long,
        extHint: String = "", qualityHint: String = "", sampleRateHint: Int = 0,
        peerForBrowse: ConnectPeer? = null
    ) {
        // 1. Buscar coincidencia local primero para evitar descargar si ya la tienes en el teléfono
        val tl = title.trim().lowercase()
        val al = artist.trim().lowercase()
        val localMatch = _uiState.value.libraryTracks.firstOrNull {
            it.title.trim().lowercase() == tl && (al.isEmpty() || it.artist.trim().lowercase() == al)
        } ?: _uiState.value.libraryTracks.firstOrNull { it.title.trim().lowercase() == tl }

        if (localMatch != null) {
            _uiState.update {
                it.copy(
                    activeRemotePeer = null,
                    browsedRemotePeer = peerForBrowse ?: it.browsedRemotePeer,
                    remoteSnapshot = null,
                    remoteArtwork = null
                )
            }
            playTrackFromList(localMatch, _uiState.value.libraryTracks)
            if (seekMs > 500L) {
                delay(450L)
                seekTo(seekMs / 1000.0)
            }
            showToast("Continuando local: ${localMatch.title}")
            return
        }

        // 2. Caché reutilizable en LAN + extensión real + portada remota
        if (remoteTrackId.isBlank()) {
            showToast("No se pudo localizar la pista remota")
            return
        }
        val cacheDir = java.io.File(context.cacheDir, "handoff_streams").apply { mkdirs() }
        val safeKey = "${srcIp}|$remoteTrackId".hashCode().toUInt().toString(16) + "_${remoteTrackId.length}"
        var cachedFile: java.io.File? = listOf("flac", "wav", "dsf", "dff", "mp3", "m4a", "ogg", "opus", "aac")
            .map { java.io.File(cacheDir, "lan_${safeKey}.$it") }
            .firstOrNull { it.exists() && it.length() > 256L }

        var realExt = cachedFile?.extension?.lowercase().orEmpty()
        if (cachedFile == null) {
            val tmpFile = java.io.File(cacheDir, "lan_${safeKey}.tmp")
            val res = connectService.downloadRemoteStreamToFile(srcIp, srcPort, remoteTrackId, tmpFile, peerForBrowse?.deviceId)
            if (!res.ok) {
                runCatching { tmpFile.delete() }
                showToast("Error recibiendo stream lossless desde $srcIp")
                return
            }
            realExt = res.extension.ifBlank { extHint }.lowercase().ifBlank { "flac" }
            val finalFile = java.io.File(cacheDir, "lan_${safeKey}.$realExt")
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            cachedFile = finalFile
            pruneLanStreamCache(cacheDir, finalFile)
        }

        val coverFile = java.io.File(cacheDir, "cover_${safeKey}.jpg")
        if (!coverFile.exists()) {
            val bmp = connectService.fetchRemoteTrackArtwork(srcIp, srcPort, remoteTrackId, peerForBrowse?.deviceId)
            if (bmp != null) {
                runCatching {
                    coverFile.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 86, out) }
                }
            }
        }

        val itemMeta = RemoteLibraryItem(remoteTrackId, title, artist, album, qualityHint, 0L, realExt, "", sampleRateHint)
        val streamTrack = LibraryTrack(
            id = "lan_$remoteTrackId",
            uri = Uri.fromFile(cachedFile),
            folderName = "HiFi Connect LAN",
            displayName = cachedFile.name,
            title = title.ifBlank { "Stream Lossless" },
            artist = artist.ifBlank { "LAN Stream" },
            album = album,
            extension = realExt,
            sampleRate = sampleRateHint,
            badge = badgeFromRemoteItem(itemMeta, realExt),
            coverFileUri = if (coverFile.exists() && coverFile.length() > 100L) Uri.fromFile(coverFile) else null
        )
        _uiState.update {
            it.copy(
                activeRemotePeer = null,
                browsedRemotePeer = peerForBrowse ?: it.browsedRemotePeer,
                remoteSnapshot = null,
                remoteArtwork = null
            )
        }
        playTrackFromList(streamTrack, listOf(streamTrack))
        if (seekMs > 500L) {
            delay(450L)
            seekTo(seekMs / 1000.0)
        }
        showToast("Streaming ${realExt.uppercase()} en tu celular")
    }

    fun syncCollectionsWithRemote() {
        val peer = _uiState.value.activeRemotePeer ?: _uiState.value.connectPeers.firstOrNull()
        if (peer == null) { showToast("Conecta tu PC en el mismo Wi-Fi para sincronizar"); return }
        scope.launch {
            showToast("Sincronizando Favoritos y Playlists con ${peer.deviceName}...")
            var merged = 0
            val incoming = connectService.fetchRemoteCollectionsSync(peer.ip, peer.port, peer.deviceId)
            if (incoming != null) merged += mergeIncomingSyncCollections(incoming)
            connectService.pushCollectionsSync(peer.ip, peer.port, buildLocalSyncCollectionsJson(), peer.deviceId)
            showToast("Sincronización completada ($merged elementos fusionados)")
        }
    }

    private fun openLocalTrackStream(trackId: String): OpenedTrackStream? {
        val track = _uiState.value.libraryTracks.firstOrNull { it.id == trackId } ?: return null
        val inp = runCatching { context.contentResolver.openInputStream(track.uri) }.getOrNull() ?: return null
        val ext = track.extension.lowercase().ifBlank { "flac" }
        val mime = mimeForAudioExt(ext)
        val fileSize = runCatching {
            context.contentResolver.openAssetFileDescriptor(track.uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        return OpenedTrackStream(
            inputStream = inp,
            sizeBytes = fileSize,
            mimeType = mime,
            extension = ext,
            fileName = track.displayName.ifBlank { "${track.artist} - ${track.title}.$ext" }
        )
    }

    private fun buildLocalSyncCollectionsJson(): JSONObject {
        val st = _uiState.value
        val byId = st.libraryTracks.associateBy { it.id }
        fun meta(id: String): JSONObject? = byId[id]?.let { t ->
            JSONObject().apply {
                put("id", t.id); put("title", t.title); put("artist", t.artist); put("album", t.album)
            }
        }
        val favs = JSONArray()
        st.favoriteTrackIds.forEach { id -> meta(id)?.let { favs.put(it) } }

        val pls = JSONArray()
        st.playlists.forEach { pl ->
            val tArr = JSONArray()
            pl.trackIds.forEach { tid -> meta(tid)?.let { tArr.put(it) } }
            pls.put(JSONObject().apply {
                put("id", pl.id); put("name", pl.name); put("tracks", tArr)
            })
        }

        val stats = JSONArray()
        st.playStats.forEach { (tid, ps) ->
            meta(tid)?.let { m ->
                m.put("playCount", ps.playCount)
                m.put("lastPlayedMs", ps.lastPlayedAtMs)
                stats.put(m)
            }
        }
        return JSONObject().apply {
            put("favorites", favs)
            put("playlists", pls)
            put("playStats", stats)
        }
    }

    private fun mergeIncomingSyncCollections(payload: JSONObject): Int {
        val st = _uiState.value
        val tracks = st.libraryTracks
        fun resolveId(o: JSONObject): String? {
            val id = o.optString("id")
            if (id.isNotBlank() && tracks.any { it.id == id }) return id
            val tl = o.optString("title").trim().lowercase()
            val al = o.optString("artist").trim().lowercase()
            if (tl.isEmpty()) return null
            return tracks.firstOrNull {
                it.title.trim().lowercase() == tl && (al.isEmpty() || it.artist.trim().lowercase() == al)
            }?.id ?: tracks.firstOrNull { it.title.trim().lowercase() == tl }?.id
        }

        var merged = 0
        val newFavs = st.favoriteTrackIds.toMutableSet()
        val fArr = payload.optJSONArray("favorites")
        if (fArr != null) {
            for (i in 0 until fArr.length()) {
                val lid = resolveId(fArr.getJSONObject(i))
                if (lid != null && newFavs.add(lid)) merged++
            }
        }

        val newPlaylists = st.playlists.toMutableList()
        val pArr = payload.optJSONArray("playlists")
        if (pArr != null) {
            for (i in 0 until pArr.length()) {
                val po = pArr.getJSONObject(i)
                val pname = po.optString("name").trim()
                if (pname.isEmpty()) continue
                val existingIdx = newPlaylists.indexOfFirst { it.name.equals(pname, ignoreCase = true) }
                val baseIds = if (existingIdx >= 0) newPlaylists[existingIdx].trackIds.toMutableList() else mutableListOf()
                val tArr = po.optJSONArray("tracks")
                if (tArr != null) {
                    for (j in 0 until tArr.length()) {
                        val lid = resolveId(tArr.getJSONObject(j))
                        if (lid != null && lid !in baseIds) {
                            baseIds.add(lid)
                            merged++
                        }
                    }
                }
                if (existingIdx >= 0) {
                    newPlaylists[existingIdx] = newPlaylists[existingIdx].copy(trackIds = baseIds)
                } else {
                    newPlaylists.add(UserPlaylist(id = po.optString("id").ifBlank { UUID.randomUUID().toString() }, name = pname, trackIds = baseIds))
                    merged++
                }
            }
        }

        if (merged > 0) {
            collectionsStore.saveFavorites(newFavs)
            collectionsStore.savePlaylists(newPlaylists)
            _uiState.update { it.copy(favoriteTrackIds = newFavs, playlists = newPlaylists) }
        }
        return merged
    }

    suspend fun loadRemoteTrackArtwork(trackId: String): Bitmap? {
        if (trackId.isBlank()) return null
        val peer = _uiState.value.browsedRemotePeer ?: _uiState.value.activeRemotePeer ?: return null
        val key = "${peer.deviceId}_$trackId"
        remoteTrackArtCache.get(key)?.let { return it }
        val bmp = connectService.fetchRemoteTrackArtwork(peer.ip, peer.port, trackId, peer.deviceId)
        if (bmp != null) remoteTrackArtCache.put(key, bmp)
        return bmp
    }

    private fun encodeTrackArtworkJpeg(trackId: String): ByteArray? {
        val track = _uiState.value.libraryTracks.firstOrNull { it.id == trackId } ?: return null
        val bmp = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
            libraryManager.loadArtwork(track, 256)
        } ?: return null
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        return baos.toByteArray()
    }

    private suspend fun pollActiveRemotePeer() {
        val peer = _uiState.value.activeRemotePeer ?: return
        val snap = connectService.fetchRemoteState(peer.ip, peer.port, peer.deviceId) ?: return
        _uiState.update {
            it.copy(
                remoteSnapshot = snap,
                volumePercent = snap.volumePercent,
                volumeDb = snap.volumeDb,
                volumeMuted = snap.muted,
                volumeModeLabel = "PC VOL"
            )
        }
        val key = "${snap.trackId}|${snap.title}|${snap.artist}"
        if (key != lastRemoteArtworkKey) {
            lastRemoteArtworkKey = key
            val bmp = connectService.fetchRemoteArtwork(peer.ip, peer.port, peer.deviceId)
            _uiState.update { it.copy(remoteArtwork = bmp) }
        }
    }

    private fun getCachedOrEncodeCurrentArtwork(): ByteArray? {
        val track = _uiState.value.currentTrack ?: return null
        if (cachedLocalArtTrackId == track.id && cachedLocalArtJpeg != null) {
            return cachedLocalArtJpeg
        }
        val bmp = kotlinx.coroutines.runBlocking(Dispatchers.IO) {
            libraryManager.loadArtwork(track, 512)
        } ?: return null
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 86, baos)
        val bytes = baos.toByteArray()
        cachedLocalArtTrackId = track.id
        cachedLocalArtJpeg = bytes
        return bytes
    }

    private fun buildLocalConnectStateJson(): JSONObject {
        val st = _uiState.value
        val dsd = st.dsdStatus
        val cur = st.currentTrack
        val activeIso = st.sacdAlbum?.tracks?.getOrNull(st.sacdAlbum.activeTrackIndex)

        val queueArr = JSONArray()
        st.queue.take(80).forEachIndexed { idx, t ->
            queueArr.put(JSONObject().apply {
                put("index", idx)
                put("trackId", t.id)
                put("title", t.title)
                put("artist", t.artist)
                put("quality", t.badge.name)
                put("isCurrent", idx == st.queueIndex)
            })
        }

        val lyricsArr = JSONArray()
        st.currentLyrics?.lines?.forEach { line ->
            lyricsArr.put(JSONObject().apply {
                put("t", line.timeMs ?: 0L)
                put("text", line.text)
            })
        }

        val dacName = (st.connectionState as? DacConnectionState.Connected)?.info?.productName
            ?: st.systemOutput.deviceName

        return JSONObject().apply {
            put("isPlaying", dsd.isPlaying)
            put("isActive", dsd.isActive)
            put("title", activeIso?.title?.ifBlank { cur?.title } ?: cur?.title ?: "Not Playing")
            put("artist", activeIso?.performer?.ifBlank { st.sacdAlbum?.albumArtist } ?: cur?.artist ?: "")
            put("album", st.sacdAlbum?.albumTitle?.ifBlank { cur?.album } ?: cur?.album ?: "")
            put("trackId", cur?.id ?: "")
            put("positionMs", (_playbackPositionSec.value * 1000.0).toLong())
            put("durationMs", (dsd.durationSeconds * 1000.0).toLong())
            put("volumePercent", st.volumePercent)
            put("volumeDb", st.volumeDb)
            put("volumeMode", st.volumeModeLabel)
            put("muted", st.volumeMuted)
            put("shuffleMode", st.shuffleMode.name)
            put("repeatMode", st.repeatMode.name)
            put("isBitPerfect", st.isDacConnected && !st.usingSystemOutput)
            put("isDsd", !dsd.isPcmContainer && dsd.isActive)
            put("qualityLabel", if (dsd.isActive) dsd.dsdLabel.ifBlank { dsd.container } else cur?.badge?.name ?: "")
            put("transportLabel", if (st.isDacConnected) "USB Exclusive • $dacName" else st.systemOutput.deviceName)
            put("dacName", dacName)
            put("queue", queueArr)
            put("lyrics", lyricsArr)
            put("lyricsSynced", st.currentLyrics?.isSynced ?: false)
        }
    }

    private fun buildLocalLibraryJson(query: String, limit: Int): JSONArray {
        val q = query.trim().lowercase()
        val list = _uiState.value.libraryTracks.filter {
            q.isBlank() || it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
        }.take(limit.coerceIn(1, 1000))

        val arr = JSONArray()
        list.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("artist", t.artist)
                put("album", t.album)
                put("quality", t.badge.name)
                put("qualityBadge", t.badge.name)
                put("extension", t.extension.lowercase())
                put("fileName", t.displayName)
                put("sampleRateHz", t.sampleRate)
                put("durationMs", t.durationMs)
            })
        }
        return arr
    }

    private fun handleConnectCommand(action: String, payload: JSONObject) {
        scope.launch {
            when (action) {
                "toggle" -> {
                    val st = _uiState.value
                    if (st.dsdStatus.isActive) setPlaybackPaused(st.dsdStatus.isPlaying)
                    else st.currentTrack?.let {
                        val idx = if (it.sacdTrackIndex >= 0) it.sacdTrackIndex else (st.sacdAlbum?.activeTrackIndex ?: 0)
                        playTrackInternal(it, idx)
                    }
                        ?: st.libraryTracks.firstOrNull()?.let { playTrackFromList(it, st.libraryTracks) }
                }
                "play" -> setPlaybackPaused(false)
                "pause" -> setPlaybackPaused(true)
                "next" -> {
                    val st = _uiState.value
                    val album = st.sacdAlbum
                    if ((st.currentTrack?.sacdTrackIndex ?: -1) < 0 &&
                        album != null && album.activeTrackIndex + 1 < album.tracks.size
                    ) {
                        selectSacdTrack(album.activeTrackIndex + 1)
                    } else if (st.currentTrack?.id?.startsWith("lan_") == true && lanStreamPeer != null && lanStreamList.size > 1) {
                        val nextIdx = (lanStreamIndex + 1).let { if (it < lanStreamList.size) it else if (st.repeatMode == RepeatMode.ALL) 0 else -1 }
                        if (nextIdx >= 0) playRemoteTrackLocally(lanStreamList[nextIdx], lanStreamList)
                    } else {
                        val nextIdx = pickNextQueueIndex(isManualSkip = true)
                        if (nextIdx >= 0) playQueueIndex(nextIdx)
                    }
                }
                "prev" -> {
                    val st = _uiState.value
                    if (st.dsdStatus.isActive && _playbackPositionSec.value > 4.0) {
                        val s = 0.0
                        if (st.usingSystemOutput) systemPlayer.seekTo(s) else NativeUsbBridge.seekDsd(s)
                        _playbackPositionSec.value = s
                    } else if (st.hasPrevInQueue) {
                        playQueueIndex(st.queueIndex - 1)
                    }
                }
                "seek" -> {
                    val sec = payload.optLong("positionMs", 0L) / 1000.0
                    val st = _uiState.value
                    if (st.dsdStatus.isActive) {
                        if (st.usingSystemOutput) systemPlayer.seekTo(sec) else NativeUsbBridge.seekDsd(sec)
                        _playbackPositionSec.value = sec
                    }
                }
                "setVolume" -> {
                    val pct = payload.optInt("percent", 85).coerceIn(0, 100)
                    applyVolumeInternal(pct, pct == 0, applyToSystemAudioManager = true, showHud = true)
                }
                "stepVolume" -> {
                    val delta = payload.optInt("delta", 0)
                    val next = (_uiState.value.volumePercent + delta).coerceIn(0, 100)
                    applyVolumeInternal(next, next == 0, applyToSystemAudioManager = true, showHud = true)
                }
                "toggleMute" -> {
                    val nextM = !_uiState.value.volumeMuted
                    applyVolumeInternal(_uiState.value.volumePercent, nextM, applyToSystemAudioManager = true, showHud = true)
                }
                "cycleShuffle" -> applyLocalCycleShuffle(showFeedback = false)
                "cycleRepeat" -> {
                    val next = when (_uiState.value.repeatMode) {
                        RepeatMode.OFF -> RepeatMode.ALL
                        RepeatMode.ALL -> RepeatMode.ONE
                        RepeatMode.ONE -> RepeatMode.OFF
                    }
                    collectionsStore.saveRepeatMode(next)
                    _uiState.update { it.copy(repeatMode = next) }
                }
                "playTrack" -> {
                    val tid = payload.optString("trackId")
                    val all = _uiState.value.libraryTracks
                    val found = all.firstOrNull { it.id == tid }
                    if (found != null) {
                        playTrackFromList(found, all)
                    }
                }
                "addToQueue" -> {
                    val tid = payload.optString("trackId")
                    val found = _uiState.value.libraryTracks.firstOrNull { it.id == tid }
                    if (found != null) addToQueue(found)
                }
                "jumpQueue" -> {
                    val idx = payload.optInt("index", -1)
                    if (idx >= 0) playQueueIndex(idx)
                }
                "selectSacdTrack" -> selectSacdTrack(payload.optInt("index", 0))
                "handoffFrom" -> {
                    val srcIp = payload.optString("sourceIp")
                    val srcPort = payload.optInt("sourcePort", HiFiConnectService.HTTP_PORT)
                    val tid = payload.optString("trackId")
                    val title = payload.optString("title")
                    val artist = payload.optString("artist")
                    val album = payload.optString("album")
                    val posMs = payload.optLong("positionMs", 0L)
                    if (srcIp.isNotBlank()) {
                        playRemoteStreamOnPhone(srcIp, srcPort, tid, title, artist, album, posMs)
                    }
                }
            }
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Observación USB + Polling de progreso y auto-avance de cola
    // ════════════════════════════════════════════════════════════════════

    private fun observeDacConnection() {
        scope.launch {
            dacManager.connectionState.collect { connState ->
                if (connState is DacConnectionState.Connected && systemPlayer.isActive) {
                    systemPlayer.stop()
                }
                _uiState.update { current ->
                    val switchedOffDac = connState !is DacConnectionState.Connected && !current.usingSystemOutput
                    current.copy(
                        connectionState = connState,
                        usingSystemOutput = if (connState is DacConnectionState.Connected) false else current.usingSystemOutput,
                        dsdStatus = if (switchedOffDac) DsdPlaybackStatus() else current.dsdStatus,
                        engineStats = if (connState !is DacConnectionState.Connected) AudioEngineStats() else current.engineStats,
                        sacdAlbum = if (switchedOffDac) null else current.sacdAlbum,
                        lastError = if (connState is DacConnectionState.Error) connState.message else current.lastError
                    )
                }

                if (connState is DacConnectionState.Connected) {
                    val cur = _uiState.value
                    val targetVol = if (cur.safeVolumeCapEnabled && cur.volumePercent > cur.safeVolumeCapPct) {
                        showToast("Tope seguro aplicado: ${cur.safeVolumeCapPct}%")
                        cur.safeVolumeCapPct
                    } else cur.volumePercent
                    applyVolumeInternal(targetVol, cur.volumeMuted, applyToSystemAudioManager = false, showHud = false)
                } else {
                    syncSystemVolume(showHud = false)
                }

                if (connState !is DacConnectionState.Connected && !systemPlayer.isActive) {
                    runCatching { HiFiPlaybackService.stop(context) }
                }
            }
        }
    }

    private fun startTelemetryPolling() {
        if (telemetryJob?.isActive == true) return
        telemetryJob = scope.launch {
            var tickCount = 0
            while (isActive) {
                val cur = _uiState.value
                val fg = isUiForeground

                // En segundo plano sin reproducción ni peer activo, dormir largo (0 IPC / 0 JNI)
                if (!fg && !cur.isAnythingPlaying && cur.activeRemotePeer == null) {
                    delay(2500L)
                    continue
                }
                tickCount++

                if (cur.isDacConnected && !cur.usingSystemOutput) {
                    if (cur.isAnythingPlaying || (fg && cur.currentTrack != null)) {
                        val stats = withContext(Dispatchers.IO) {
                            NativeUsbBridge.getEngineStats()
                        } ?: AudioEngineStats()
                        val dsd = withContext(Dispatchers.IO) {
                            NativeUsbBridge.getDsdStatus()
                        } ?: DsdPlaybackStatus()

                        _playbackPositionSec.value = dsd.positionSeconds
                        _liveEngineStats.value = stats

                        val stableStats = stats.stableForUi()
                        val stableDsd = dsd.stableForUi()
                        if (stableStats != cur.engineStats || stableDsd != cur.dsdStatus) {
                            _uiState.update {
                                it.copy(engineStats = stableStats, dsdStatus = stableDsd)
                            }
                        }

                        if (dsd.state == "ENDED" && !autoAdvancing && !handledQueueEnd) {
                            handleTrackEnded()
                        }
                    }
                } else if (cur.usingSystemOutput && (cur.isAnythingPlaying || fg)) {
                    val sysStatus = systemPlayer.getStatus()
                    _playbackPositionSec.value = sysStatus.positionSeconds
                    val stableDsd = if (cur.isLiveRadio) sysStatus.copy(container = "EN VIVO").stableForUi() else sysStatus.stableForUi()
                    if (stableDsd != cur.dsdStatus) {
                        _uiState.update {
                            it.copy(dsdStatus = stableDsd)
                        }
                    }
                    if (!cur.isLiveRadio && sysStatus.state == "ENDED" && !autoAdvancing && !handledQueueEnd) {
                        handleTrackEnded()
                    }
                }
                if (_uiState.value.activeRemotePeer != null && (fg || _uiState.value.remoteSnapshot?.isPlaying == true)) {
                    pollActiveRemotePeer()
                    val rSnap = _uiState.value.remoteSnapshot
                    if (tickCount % 3 == 0 && rSnap != null) {
                        HiFiWidgetProvider.updateAllWidgets(
                            context = context,
                            title = rSnap.title,
                            subtitle = "CONNECT · ${rSnap.deviceName}",
                            isPlaying = rSnap.isPlaying,
                            isRemote = true,
                            artwork = _uiState.value.remoteArtwork
                        )
                    }
                }
                // Sleep Timer countdown & auto-save long track position (~30s en vez de 5.4s)
                if (sleepTimerEndMs > 0L) {
                    val remMs = sleepTimerEndMs - System.currentTimeMillis()
                    if (remMs <= 0L) {
                        sleepTimerEndMs = 0L
                        sleepTimerEndOfTrackFlag = false
                        _uiState.update { it.copy(sleepTimerRemainingSec = 0, sleepTimerEndOfTrack = false) }
                        if (_uiState.value.dsdStatus.isPlaying) setPlaybackPaused(true)
                    } else {
                        val remSec = ((remMs + 999L) / 1000L).toInt()
                        if (remSec != _uiState.value.sleepTimerRemainingSec) {
                            _uiState.update { it.copy(sleepTimerRemainingSec = remSec) }
                        }
                    }
                }
                if (tickCount % 66 == 0) {
                    val stNow = _uiState.value
                    val tNow = stNow.currentTrack
                    if (tNow != null && stNow.dsdStatus.isPlaying) {
                        saveLongTrackPosition(tNow.id, _playbackPositionSec.value, stNow.dsdStatus.durationSeconds)
                    }
                }
                if (tickCount % 8 == 0) {
                    val stNow = _uiState.value
                    val tNow = stNow.currentTrack
                    if (tNow != null && stNow.dsdStatus.isPlaying) {
                        val posSnap = _playbackPositionSec.value
                        launch(Dispatchers.IO) {
                            lastFmScrobbler.onPlaybackProgress(tNow.id, posSnap, stNow.dsdStatus.durationSeconds)
                            val newLf = lastFmScrobbler.getStatus()
                            if (newLf != _uiState.value.lastFmStatus) {
                                _uiState.update { it.copy(lastFmStatus = newLf) }
                            }
                        }
                    }
                }
                delay(450L)
            }
        }
    }

    private fun handleTrackEnded() {
        val state = _uiState.value
        state.currentTrack?.let { clearSavedLongTrackPosition(it.id) }
        if (sleepTimerEndOfTrackFlag) {
            sleepTimerEndOfTrackFlag = false
            sleepTimerEndMs = 0L
            handledQueueEnd = true
            _uiState.update { it.copy(sleepTimerEndOfTrack = false, sleepTimerRemainingSec = 0) }
            scope.launch {
                withContext(Dispatchers.IO) {
                    systemPlayer.stop()
                    NativeUsbBridge.stopDsd()
                    NativeUsbBridge.stopStream()
                }
                runCatching { HiFiPlaybackService.stop(context) }
            }
            return
        }
        val album = state.sacdAlbum
        if ((state.currentTrack?.sacdTrackIndex ?: -1) < 0 &&
            album != null && album.activeTrackIndex + 1 < album.tracks.size
        ) {
            autoAdvancing = true
            selectSacdTrack(album.activeTrackIndex + 1)
            return
        }
        if (state.repeatMode != RepeatMode.ONE && state.upNextQueue.isNotEmpty()) {
            autoAdvancing = true
            playUpNextIndex(0)
            return
        }
        if (_uiState.value.currentTrack?.id?.startsWith("lan_") == true && lanStreamPeer != null && lanStreamList.size > 1) {
            val nextIdx = (lanStreamIndex + 1).let { if (it < lanStreamList.size) it else if (_uiState.value.repeatMode == RepeatMode.ALL) 0 else -1 }
            if (nextIdx >= 0) {
                autoAdvancing = true
                playRemoteTrackLocally(lanStreamList[nextIdx], lanStreamList)
                return
            }
        }
        val nextIdx = pickNextQueueIndex(isManualSkip = false)
        if (nextIdx >= 0) {
            autoAdvancing = true
            playQueueIndex(nextIdx)
            return
        }
        // Fin limpio de la cola de reproducción: detener sin crashear ni ciclar
        handledQueueEnd = true
        scope.launch {
            withContext(Dispatchers.IO) {
                systemPlayer.stop()
                NativeUsbBridge.stopDsd()
                NativeUsbBridge.stopStream()
            }
            runCatching { HiFiPlaybackService.stop(context) }
            _playbackPositionSec.value = 0.0
            _liveEngineStats.value = AudioEngineStats()
            _uiState.update {
                it.copy(
                    usingSystemOutput = false,
                    dsdStatus = it.dsdStatus.copy(state = "IDLE", positionSeconds = 0.0),
                    engineStats = AudioEngineStats()
                )
            }
        }
    }

    fun setHybridUsbApi34Enabled(enabled: Boolean) {
        volumePrefs.edit().putBoolean("hybrid_usb_api34", enabled).apply()
        systemPlayer.setHybridUsbApi34Enabled(enabled)
        val probe = systemPlayer.probeApi34BitPerfectUsb()
        _uiState.update {
            it.copy(
                hybridUsbApi34Enabled = enabled,
                hybridUsbApi34Supported = probe.supported,
                hybridUsbApi34Detail = probe.detail,
                systemOutput = systemPlayer.detectActiveOutput()
            )
        }
        showToast(if (enabled) "USB Híbrido API 34+ activado (fallback a usbdevfs para DSD)" else "USB Híbrido desactivado (usbdevfs exclusivo)")
    }

    fun probeHybridUsbApi34() {
        val probe = systemPlayer.probeApi34BitPerfectUsb()
        _uiState.update {
            it.copy(
                hybridUsbApi34Supported = probe.supported,
                hybridUsbApi34Detail = probe.detail
            )
        }
    }

    fun checkForAppUpdate() {
        if (_uiState.value.updateState.checking || _uiState.value.updateState.downloading) return
        _uiState.update {
            it.copy(updateState = it.updateState.copy(checking = true, error = "", statusMessage = "Comprobando GitHub Releases…"))
        }
        scope.launch {
            val result = updateManager.checkForUpdate()
            _uiState.update { it.copy(updateState = result) }
        }
    }

    fun downloadAndInstallUpdate() {
        val cur = _uiState.value.updateState
        if (cur.downloading) return
        if (cur.downloadedFilePath.isNotBlank()) {
            val existing = java.io.File(cur.downloadedFilePath)
            if (existing.isFile) {
                val started = runCatching { updateManager.launchInstaller(existing) }.getOrDefault(false)
                if (!started) {
                    showToast("Autoriza \"Instalar apps desconocidas\" y pulsa Instalar de nuevo")
                }
                return
            }
        }
        if (!cur.hasUpdate || cur.assetUrl.isBlank()) {
            checkForAppUpdate()
            return
        }
        _uiState.update {
            it.copy(updateState = cur.copy(downloading = true, downloadProgress = 0f, error = "", statusMessage = "Descargando APK…"))
        }
        scope.launch {
            val res = updateManager.downloadAndVerifyApk(cur) { pct, msg ->
                _uiState.update {
                    it.copy(updateState = it.updateState.copy(downloading = true, downloadProgress = pct, statusMessage = msg))
                }
            }
            res.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            downloading = false,
                            downloadProgress = 1f,
                            downloadedFilePath = file.absolutePath,
                            statusMessage = "APK verificado (SHA-256 OK). Abriendo instalador…",
                            error = ""
                        )
                    )
                }
                val started = runCatching { updateManager.launchInstaller(file) }.getOrDefault(false)
                if (!started) {
                    _uiState.update {
                        it.copy(updateState = it.updateState.copy(statusMessage = "Concede permiso de instalación y pulsa Instalar APK"))
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            downloading = false,
                            error = err.message ?: "Error descargando actualización",
                            statusMessage = "Fallo en la actualización"
                        )
                    )
                }
            }
        }
    }

    suspend fun sampleLiveWaveform(out: FloatArray): Boolean {
        if (out.size < 64) return false
        val st = _uiState.value
        val remote = st.activeRemotePeer
        if (remote != null) {
            return withContext(Dispatchers.IO) {
                runCatching {
                    val url = java.net.URL("http://${remote.ip}:${remote.port}/api/waveform")
                    val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 600
                        readTimeout = 600
                    }
                    try {
                        if (conn.responseCode != 200) return@runCatching false
                        val raw = conn.inputStream.bufferedReader().readText()
                        val j = JSONObject(raw)
                        if (!j.optBoolean("active", false)) {
                            out.fill(0f)
                            return@runCatching true
                        }
                        val arr = j.optJSONArray("samples") ?: return@runCatching false
                        val n = minOf(64, arr.length())
                        for (i in 0 until n) out[i] = arr.optDouble(i, 0.0).toFloat()
                        true
                    } finally {
                        conn.disconnect()
                    }
                }.getOrDefault(false)
            }
        }
        if (st.usingSystemOutput) {
            return systemPlayer.getWaveform(out)
        }
        if (st.engineStats.running && st.dsdStatus.isPlaying) {
            NativeUsbBridge.nativeGetWaveform(out)
            return true
        }
        return false
    }

    private fun stopTelemetryPolling() {
        telemetryJob?.cancel()
        telemetryJob = null
    }

    private fun resolveDisplayName(uri: Uri): String {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: uri.lastPathSegment ?: "Unknown Audio"
        } catch (_: Exception) {
            uri.lastPathSegment ?: "Unknown Audio"
        }
    }
}
