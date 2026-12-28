package com.hifi.dacplayer.connect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * ════════════════════════════════════════════════════════════════════════════
 * HiFiConnectService (Android) — Control Bidireccional LAN tipo Spotify Connect
 * ════════════════════════════════════════════════════════════════════════════
 *
 * Protocolo HIFI_CONNECT_V1 idéntico al de HiFiDACPlayer Desktop (Windows):
 *  - UDP Broadcast discovery en puerto 47820
 *  - Servidor HTTP/JSON local en puerto 47821
 */

data class ConnectPeer(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val ip: String,
    val port: Int,
    val dacName: String,
    val isPlaying: Boolean,
    val trackTitle: String,
    val trackArtist: String,
    val lastSeenMs: Long
)

data class SavedPeer(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val ip: String,
    val port: Int = 47821,
    val dacName: String = ""
)

data class RemoteLibraryItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val quality: String,
    val durationMs: Long,
    val extension: String = "",
    val fileName: String = "",
    val sampleRateHz: Int = 0
)

data class OpenedTrackStream(
    val inputStream: java.io.InputStream,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String,
    val fileName: String
)

data class DownloadedStreamResult(
    val ok: Boolean,
    val extension: String = "",
    val contentType: String = "",
    val sizeBytes: Long = 0L,
    val error: String = ""
)

data class RemoteQueueItem(
    val index: Int,
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val quality: String,
    val isCurrent: Boolean
)

data class RemoteLyricLine(
    val timestampMs: Long,
    val text: String
)

data class RemoteDeviceSnapshot(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val isPlaying: Boolean,
    val isActive: Boolean,
    val title: String,
    val artist: String,
    val album: String,
    val trackId: String,
    val positionMs: Long,
    val durationMs: Long,
    val volumePercent: Int,
    val volumeDb: Double,
    val volumeMode: String,
    val muted: Boolean,
    val shuffleMode: String,
    val repeatMode: String,
    val isBitPerfect: Boolean,
    val isDsd: Boolean,
    val qualityLabel: String,
    val transportLabel: String,
    val dacName: String,
    val queue: List<RemoteQueueItem>,
    val lyrics: List<RemoteLyricLine>,
    val lyricsSynced: Boolean,
    val requiresPairing: Boolean = false
)

interface ConnectHostBridge {
    fun getDeviceName(): String
    fun getDacSummary(): String
    fun buildStateJson(): JSONObject
    fun getCurrentArtworkJpeg(): ByteArray?
    fun getTrackArtworkJpeg(trackId: String): ByteArray?
    fun buildLibraryJson(query: String, limit: Int): JSONArray
    fun handleRemoteCommand(action: String, payload: JSONObject)
    fun openTrackStream(trackId: String): OpenedTrackStream? = null
    fun buildSyncCollectionsJson(): JSONObject = JSONObject()
    fun mergeSyncCollections(payload: JSONObject): Int = 0
}

class HiFiConnectService(
    private val context: Context,
    private val hostBridge: ConnectHostBridge,
    private val scope: CoroutineScope
) {
    companion object {
        const val DISCOVERY_PORT = 47820
        const val HTTP_PORT = 47821
        const val MDNS_SERVICE_TYPE = "_kairo._tcp."
        private const val PEER_TIMEOUT_MS = 18_000L
    }

    private val authPrefs = context.getSharedPreferences("hifi_connect_auth", Context.MODE_PRIVATE)

    val localDeviceId: String = authPrefs.getString("local_device_id", null) ?: run {
        val gen = "hifi_android_${UUID.randomUUID().toString().take(8)}"
        authPrefs.edit().putString("local_device_id", gen).apply()
        gen
    }

    @Volatile
    private var connectPin: String = authPrefs.getString("connect_pin", null) ?: run {
        val gen = (100000 + java.security.SecureRandom().nextInt(900000)).toString()
        authPrefs.edit().putString("connect_pin", gen).apply()
        gen
    }

    // deviceId -> Pair(deviceName, token)
    private val trustedIncoming = ConcurrentHashMap<String, Pair<String, String>>()
    // deviceId -> token (and ip -> token cache)
    private val savedPeerTokens = ConcurrentHashMap<String, String>()
    private val savedIpTokens = ConcurrentHashMap<String, String>()
    private val savedPeersMap = ConcurrentHashMap<String, SavedPeer>()

    init {
        loadAuthState()
    }

    private fun loadAuthState() {
        runCatching {
            val tJson = JSONObject(authPrefs.getString("trusted_incoming", "{}") ?: "{}")
            tJson.keys().forEach { k ->
                val o = tJson.optJSONObject(k)
                if (o != null) {
                    val tok = o.optString("token", "")
                    if (tok.isNotBlank()) trustedIncoming[k] = o.optString("deviceName", k) to tok
                }
            }
        }
        runCatching {
            val pJson = JSONObject(authPrefs.getString("saved_peer_tokens", "{}") ?: "{}")
            pJson.keys().forEach { k ->
                val tok = pJson.optString(k, "")
                if (tok.isNotBlank()) savedPeerTokens[k] = tok
            }
        }
        runCatching {
            val sJson = JSONObject(authPrefs.getString("saved_peers", "{}") ?: "{}")
            sJson.keys().forEach { k ->
                val o = sJson.optJSONObject(k) ?: return@forEach
                val ip = o.optString("ip", "")
                if (ip.isNotBlank()) {
                    val sp = SavedPeer(
                        deviceId = o.optString("deviceId", k),
                        deviceName = o.optString("deviceName", k),
                        platform = o.optString("platform", "WINDOWS"),
                        ip = ip,
                        port = o.optInt("port", HTTP_PORT),
                        dacName = o.optString("dacName", "")
                    )
                    savedPeersMap[sp.deviceId] = sp
                    savedPeerTokens[sp.deviceId]?.let { tok -> savedIpTokens[ip] = tok }
                }
            }
        }
        runCatching {
            val ipJson = JSONObject(authPrefs.getString("saved_ip_tokens", "{}") ?: "{}")
            ipJson.keys().forEach { ip ->
                val tok = ipJson.optString(ip, "")
                if (tok.isNotBlank()) savedIpTokens[ip] = tok
            }
        }
    }

    private fun saveAuthState() {
        val tJson = JSONObject()
        trustedIncoming.forEach { (id, pair) ->
            tJson.put(id, JSONObject().put("deviceName", pair.first).put("token", pair.second))
        }
        val pJson = JSONObject()
        savedPeerTokens.forEach { (id, tok) -> pJson.put(id, tok) }
        val ipJson = JSONObject()
        savedIpTokens.forEach { (ip, tok) -> ipJson.put(ip, tok) }
        val sJson = JSONObject()
        savedPeersMap.forEach { (id, sp) ->
            sJson.put(
                id,
                JSONObject()
                    .put("deviceId", sp.deviceId)
                    .put("deviceName", sp.deviceName)
                    .put("platform", sp.platform)
                    .put("ip", sp.ip)
                    .put("port", sp.port)
                    .put("dacName", sp.dacName)
            )
        }
        authPrefs.edit()
            .putString("connect_pin", connectPin)
            .putString("trusted_incoming", tJson.toString())
            .putString("saved_peer_tokens", pJson.toString())
            .putString("saved_ip_tokens", ipJson.toString())
            .putString("saved_peers", sJson.toString())
            .commit()
    }

    fun getConnectPin(): String = connectPin

    fun regeneratePin(): String {
        connectPin = (100000 + java.security.SecureRandom().nextInt(900000)).toString()
        saveAuthState()
        return connectPin
    }

    fun getTrustedDevices(): List<Pair<String, String>> =
        trustedIncoming.entries.map { it.key to it.value.first }

    fun revokeTrustedDevice(deviceId: String) {
        trustedIncoming.remove(deviceId)
        saveAuthState()
    }

    fun getSavedPeers(): List<SavedPeer> =
        savedPeersMap.values.sortedBy { it.deviceName.lowercase() }

    fun savePeer(peer: ConnectPeer) {
        savedPeersMap[peer.deviceId] = SavedPeer(
            deviceId = peer.deviceId,
            deviceName = peer.deviceName,
            platform = peer.platform,
            ip = peer.ip,
            port = peer.port,
            dacName = peer.dacName
        )
        saveAuthState()
    }

    fun forgetSavedPeer(deviceId: String) {
        val removed = savedPeersMap.remove(deviceId)
        savedPeerTokens.remove(deviceId)
        trustedIncoming.remove(deviceId)
        removed?.ip?.let { savedIpTokens.remove(it) }
        peersMap[deviceId]?.ip?.let { savedIpTokens.remove(it) }
        saveAuthState()
    }

    suspend fun resolveSavedPeer(saved: SavedPeer): ConnectPeer? = withContext(Dispatchers.IO) {
        peersMap[saved.deviceId]?.let { return@withContext it }
        val snap = fetchRemoteState(saved.ip, saved.port) ?: return@withContext null
        val peer = ConnectPeer(
            deviceId = snap.deviceId.ifBlank { saved.deviceId },
            deviceName = snap.deviceName.ifBlank { saved.deviceName },
            platform = snap.platform.ifBlank { saved.platform },
            ip = saved.ip,
            port = saved.port,
            dacName = snap.dacName.ifBlank { saved.dacName },
            isPlaying = snap.isPlaying,
            trackTitle = snap.title,
            trackArtist = snap.artist,
            lastSeenMs = System.currentTimeMillis() + 120_000L
        )
        peersMap[peer.deviceId] = peer
        publishPeers()
        peer
    }

    fun isValidIncomingToken(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        return trustedIncoming.values.any { it.second == token }
    }

    fun getTokenForPeer(deviceId: String?, ip: String): String? {
        if (!deviceId.isNullOrBlank()) {
            savedPeerTokens[deviceId]?.let {
                savedIpTokens[ip] = it
                return it
            }
        }
        peersMap.values.firstOrNull { it.ip == ip }?.let { p ->
            savedPeerTokens[p.deviceId]?.let {
                savedIpTokens[ip] = it
                return it
            }
        }
        savedPeersMap.values.firstOrNull { it.ip == ip }?.let { sp ->
            savedPeerTokens[sp.deviceId]?.let {
                savedIpTokens[ip] = it
                return it
            }
        }
        return savedIpTokens[ip]
    }

    private fun reconcileDiscoveredPeer(peer: ConnectPeer) {
        var changed = false
        val saved = savedPeersMap[peer.deviceId]
        if (saved != null) {
            savedPeerTokens[peer.deviceId]?.let { tok ->
                if (savedIpTokens[peer.ip] != tok) {
                    savedIpTokens[peer.ip] = tok
                    changed = true
                }
            }
            if (saved.ip != peer.ip || saved.port != peer.port ||
                saved.deviceName != peer.deviceName ||
                (peer.dacName.isNotBlank() && saved.dacName != peer.dacName)
            ) {
                savedPeersMap[peer.deviceId] = saved.copy(
                    ip = peer.ip,
                    port = peer.port,
                    deviceName = peer.deviceName,
                    dacName = peer.dacName.ifBlank { saved.dacName }
                )
                changed = true
            }
        } else {
            // Auto-migración si el PC/peer cambió su deviceId antiguo (antes de v0.3.3-alpha)
            val legacy = savedPeersMap.values.firstOrNull {
                it.deviceName.equals(peer.deviceName, ignoreCase = true) &&
                    it.platform.equals(peer.platform, ignoreCase = true)
            }
            if (legacy != null) {
                val oldId = legacy.deviceId
                savedPeerTokens[oldId]?.let { tok ->
                    savedPeerTokens[peer.deviceId] = tok
                    savedIpTokens[peer.ip] = tok
                }
                trustedIncoming[oldId]?.let { entry ->
                    trustedIncoming[peer.deviceId] = peer.deviceName to entry.second
                }
                savedPeersMap.remove(oldId)
                savedPeersMap[peer.deviceId] = legacy.copy(
                    deviceId = peer.deviceId,
                    deviceName = peer.deviceName,
                    ip = peer.ip,
                    port = peer.port,
                    dacName = peer.dacName.ifBlank { legacy.dacName }
                )
                changed = true
            }
        }
        if (changed) saveAuthState()
    }

    fun isPeerPaired(deviceId: String): Boolean =
        savedPeerTokens.containsKey(deviceId) ||
            peersMap[deviceId]?.let { savedIpTokens.containsKey(it.ip) } == true ||
            savedPeersMap[deviceId]?.let { savedIpTokens.containsKey(it.ip) } == true

    private fun attachAuth(conn: HttpURLConnection, ip: String, deviceId: String? = null) {
        getTokenForPeer(deviceId, ip)?.let { tok ->
            conn.setRequestProperty("X-HiFi-Token", tok)
        }
    }

    suspend fun pairWithPeer(peer: ConnectPeer, pin: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val returnTok = trustedIncoming[peer.deviceId]?.second
                ?: UUID.randomUUID().toString().replace("-", "")
            trustedIncoming[peer.deviceId] = peer.deviceName to returnTok

            val conn = openLocalHttpConnection(URL("http://${peer.ip}:${peer.port}/api/connect/pair")).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val payload = JSONObject().apply {
                put("deviceId", localDeviceId)
                put("deviceName", hostBridge.getDeviceName())
                put("platform", "ANDROID")
                put("port", HTTP_PORT)
                put("returnToken", returnTok)
                put("pin", pin.trim())
            }.toString().toByteArray(Charsets.UTF_8)
            try {
                conn.outputStream.use { it.write(payload) }
                val code = conn.responseCode
                if (code == 403) return@withContext Result.failure(IllegalStateException("PIN incorrecto"))
                if (code != 200) return@withContext Result.failure(IllegalStateException("Error HTTP $code"))
                val obj = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
                val tok = obj.optString("token", "")
                val realId = obj.optString("deviceId", peer.deviceId).ifBlank { peer.deviceId }
                if (tok.isBlank()) return@withContext Result.failure(IllegalStateException("Token vacío"))
                savedPeerTokens[peer.deviceId] = tok
                savedPeerTokens[realId] = tok
                savedIpTokens[peer.ip] = tok
                trustedIncoming[realId] = peer.deviceName to returnTok
                savePeer(peer.copy(deviceId = realId))
                Result.success(tok)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private val peersMap = ConcurrentHashMap<String, ConnectPeer>()
    private val _peers = MutableStateFlow<List<ConnectPeer>>(emptyList())
    val peers: StateFlow<List<ConnectPeer>> = _peers.asStateFlow()

    @Volatile
    private var running = false
    @Volatile
    private var foregroundActive = true
    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdManager: NsdManager? = null
    private var nsdRegListener: NsdManager.RegistrationListener? = null
    private var nsdDiscListener: NsdManager.DiscoveryListener? = null
    private var nsdServiceName: String = ""
    private var nsdExecutor: java.util.concurrent.ExecutorService? = null
    private val nsdInfoCallbacks = ConcurrentHashMap<String, Any>()

    fun setForegroundActive(active: Boolean) {
        foregroundActive = active
    }

    private fun ensureNsdExecutor(): java.util.concurrent.ExecutorService {
        val cur = nsdExecutor
        if (cur != null && !cur.isShutdown) return cur
        return java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "KairoNsdCallback").apply { isDaemon = true }
        }.also { nsdExecutor = it }
    }

    fun defaultDeviceName(): String {
        val m = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        return if (model.startsWith(m, ignoreCase = true)) model else "$m $model"
    }

    fun start() {
        if (running) return
        running = true
        // En Android 13+ (API 33+) NsdManager gestiona multicast en primer plano sin MulticastLock permanente
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wm?.createMulticastLock("HiFiConnectLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        startHttpServer()
        startUdpListener()
        startUdpBroadcaster()
        startMdns()
    }

    fun stop() {
        running = false
        stopMdns()
        runCatching { nsdExecutor?.shutdownNow() }
        nsdExecutor = null
        runCatching { serverSocket?.close() }
        runCatching { udpSocket?.close() }
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
    }

    private fun startMdns() {
        val mgr = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = mgr
        val info = NsdServiceInfo().apply {
            serviceName = "KAIRO-${localDeviceId.takeLast(8)}"
            serviceType = MDNS_SERVICE_TYPE
            port = HTTP_PORT
            runCatching {
                setAttribute("deviceId", localDeviceId)
                setAttribute("deviceName", hostBridge.getDeviceName().take(48))
                setAttribute("platform", "ANDROID")
                setAttribute("dacName", hostBridge.getDacSummary().take(48))
            }
        }
        val regListener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) {
                nsdServiceName = serviceInfo?.serviceName.orEmpty()
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) = Unit
        }
        nsdRegListener = regListener
        runCatching { mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, regListener) }

        val discListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String?) = Unit
            override fun onDiscoveryStopped(serviceType: String?) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                val found = serviceInfo ?: return
                if (!running) return
                if (found.serviceName == nsdServiceName && nsdServiceName.isNotBlank()) return
                resolveMdnsService(mgr, found)
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo?) = Unit
        }
        nsdDiscListener = discListener
        runCatching { mgr.discoverServices(MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discListener) }
    }

    private fun resolveMdnsService(mgr: NsdManager, found: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val key = found.serviceName ?: return
            val existing = nsdInfoCallbacks.remove(key) as? NsdManager.ServiceInfoCallback
            if (existing != null) runCatching { mgr.unregisterServiceInfoCallback(existing) }
            val cb = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                    ingestMdnsService(serviceInfo)
                }
                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            nsdInfoCallbacks[key] = cb
            runCatching {
                mgr.registerServiceInfoCallback(found, ensureNsdExecutor(), cb)
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                mgr.resolveService(found, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
                    override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                        serviceInfo?.let { ingestMdnsService(it) }
                    }
                })
            }
        }
    }

    private fun ingestMdnsService(serviceInfo: NsdServiceInfo) {
        val attrs = serviceInfo.attributes
        val id = attrs["deviceId"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
            .ifBlank { "mdns_${serviceInfo.serviceName}" }
        if (id == localDeviceId) return
        val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            serviceInfo.hostAddresses.firstOrNull { it is Inet4Address } ?: serviceInfo.hostAddresses.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            serviceInfo.host
        } ?: return
        val ip = host.hostAddress ?: return
        val name = attrs["deviceName"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
            .ifBlank { serviceInfo.serviceName }
        val platform = attrs["platform"]?.let { String(it, Charsets.UTF_8) }.orEmpty().ifBlank { "WINDOWS" }
        val dac = attrs["dacName"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
        val existing = peersMap[id]
        val discovered = ConnectPeer(
            deviceId = id,
            deviceName = name,
            platform = platform,
            ip = ip,
            port = if (serviceInfo.port > 0) serviceInfo.port else HTTP_PORT,
            dacName = dac.ifBlank { existing?.dacName.orEmpty() },
            isPlaying = existing?.isPlaying ?: false,
            trackTitle = existing?.trackTitle.orEmpty(),
            trackArtist = existing?.trackArtist.orEmpty(),
            lastSeenMs = System.currentTimeMillis()
        )
        peersMap[id] = discovered
        reconcileDiscoveredPeer(discovered)
        publishPeers()
    }

    private fun stopMdns() {
        val mgr = nsdManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nsdInfoCallbacks.values.forEach { cb ->
                (cb as? NsdManager.ServiceInfoCallback)?.let {
                    runCatching { mgr.unregisterServiceInfoCallback(it) }
                }
            }
            nsdInfoCallbacks.clear()
        }
        nsdDiscListener?.let { runCatching { mgr.stopServiceDiscovery(it) } }
        nsdRegListener?.let { runCatching { mgr.unregisterService(it) } }
        nsdDiscListener = null
        nsdRegListener = null
        nsdManager = null
    }

    fun getAllLocalIpAddresses(): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val n = nif.name.lowercase()
                if (n.startsWith("tun") || n.startsWith("ppp") || n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("dummy")) continue
                val label = when {
                    n.startsWith("p2p") -> "Wi-Fi Direct"
                    n.startsWith("ap") || n.startsWith("swlan") -> "Hotspot"
                    n.startsWith("wlan") -> "Wi-Fi"
                    n.startsWith("rndis") || n.startsWith("usb") -> "USB"
                    n.startsWith("eth") -> "Ethernet"
                    else -> nif.name
                }
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        out.add(label to ip)
                    }
                }
            }
        }
        return out.sortedBy { (lbl, _) ->
            when (lbl) {
                "Wi-Fi Direct" -> 0
                "Hotspot" -> 1
                "Wi-Fi" -> 2
                "USB" -> 3
                else -> 4
            }
        }
    }

    fun getLocalIpAddress(): String {
        val list = getAllLocalIpAddresses()
        return list.firstOrNull()?.second ?: "127.0.0.1"
    }

    /**
     * Abre conexiones HTTP hacia IPs privadas (LAN / Hotspot / Wi-Fi Direct) forzando la red Wi-Fi
     * cuando está disponible, evitando que Android desvíe el tráfico local por datos móviles
     * si la red Wi-Fi no tiene salida a internet.
     */
    private fun openLocalHttpConnection(url: URL): HttpURLConnection {
        val host = url.host.orEmpty()
        val isPrivate = host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")
        if (isPrivate) {
            runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                if (cm != null) {
                    @Suppress("DEPRECATION")
                    val net = cm.allNetworks.firstOrNull { n ->
                        val caps = cm.getNetworkCapabilities(n)
                        caps != null && (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))
                    }
                    if (net != null) {
                        return net.openConnection(url) as HttpURLConnection
                    }
                }
            }
        }
        return url.openConnection() as HttpURLConnection
    }

    fun scanOfflineSubnets(onFound: (ConnectPeer) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val candidates = linkedSetOf<String>()
            // Common offline gateways: Wi-Fi Direct, Android Hotspot, Windows Mobile Hotspot
            candidates.add("192.168.49.1")
            candidates.add("192.168.43.1")
            candidates.add("192.168.137.1")
            // Also include .1 gateway of every active local subnet + saved peers
            getAllLocalIpAddresses().forEach { (_, ip) ->
                val prefix = ip.substringBeforeLast('.', "")
                if (prefix.isNotBlank()) {
                    candidates.add("$prefix.1")
                }
            }
            savedPeersMap.values.forEach { sp -> if (sp.ip.isNotBlank()) candidates.add(sp.ip) }
            val myIps = getAllLocalIpAddresses().map { it.second }.toSet()
            candidates.removeAll(myIps)

            // Burst UDP beacon across every broadcast address first
            runCatching {
                val sock = DatagramSocket().apply { broadcast = true }
                try {
                    val st = hostBridge.buildStateJson()
                    val beacon = JSONObject().apply {
                        put("magic", "HIFI_CONNECT_V1")
                        put("deviceId", localDeviceId)
                        put("deviceName", hostBridge.getDeviceName())
                        put("platform", "ANDROID")
                        put("port", HTTP_PORT)
                        put("dacName", hostBridge.getDacSummary())
                        put("isPlaying", st.optBoolean("isPlaying", false))
                        put("trackTitle", st.optString("title", ""))
                        put("trackArtist", st.optString("artist", ""))
                    }.toString().toByteArray(Charsets.UTF_8)
                    val targets = mutableSetOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
                    val ifaces = NetworkInterface.getNetworkInterfaces()
                    while (ifaces.hasMoreElements()) {
                        val nif = ifaces.nextElement()
                        if (!nif.isUp || nif.isLoopback) continue
                        nif.interfaceAddresses.forEach { ia -> ia.broadcast?.let { targets.add(it) } }
                    }
                    repeat(2) {
                        targets.forEach { addr ->
                            runCatching { sock.send(DatagramPacket(beacon, beacon.size, addr, DISCOVERY_PORT)) }
                        }
                        delay(160L)
                    }
                } finally {
                    runCatching { sock.close() }
                }
            }

            // Probe likely offline gateways and saved peers in parallel
            candidates.map { ip ->
                launch {
                    val snap = fetchRemoteState(ip, HTTP_PORT)
                    if (snap != null && snap.deviceId != localDeviceId) {
                        val peer = ConnectPeer(
                            deviceId = snap.deviceId,
                            deviceName = snap.deviceName,
                            platform = snap.platform,
                            ip = ip,
                            port = HTTP_PORT,
                            dacName = snap.dacName,
                            isPlaying = snap.isPlaying,
                            trackTitle = snap.title,
                            trackArtist = snap.artist,
                            lastSeenMs = System.currentTimeMillis() + 120_000L
                        )
                        peersMap[peer.deviceId] = peer
                        publishPeers()
                        onFound(peer)
                    }
                }
            }.joinAll()
        }
    }

    fun addManualPeer(ip: String, port: Int = HTTP_PORT, onFound: ((ConnectPeer) -> Unit)? = null) {
        val cleanIp = ip.trim()
        if (cleanIp.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val snap = fetchRemoteState(cleanIp, port)
            if (snap != null) {
                val peer = ConnectPeer(
                    deviceId = snap.deviceId,
                    deviceName = snap.deviceName,
                    platform = snap.platform,
                    ip = cleanIp,
                    port = port,
                    dacName = snap.dacName,
                    isPlaying = snap.isPlaying,
                    trackTitle = snap.title,
                    trackArtist = snap.artist,
                    lastSeenMs = System.currentTimeMillis() + 120_000L
                )
                peersMap[peer.deviceId] = peer
                publishPeers()
                onFound?.invoke(peer)
            }
        }
    }

    private fun startUdpBroadcaster() {
        scope.launch(Dispatchers.IO) {
            val sock = runCatching { DatagramSocket().apply { broadcast = true } }.getOrNull() ?: return@launch
            try {
                while (running) {
                    val now = System.currentTimeMillis()
                    var changed = false
                    val it = peersMap.entries.iterator()
                    while (it.hasNext()) {
                        val entry = it.next()
                        if ((now - entry.value.lastSeenMs) > PEER_TIMEOUT_MS) {
                            it.remove()
                            changed = true
                        }
                    }
                    if (changed) publishPeers()

                    // En segundo plano no emitimos ráfagas UDP para dejar dormir el radio Wi-Fi
                    if (!foregroundActive) {
                        delay(20_000L)
                        continue
                    }

                    runCatching {
                        val st = hostBridge.buildStateJson()
                        val beacon = JSONObject().apply {
                            put("magic", "HIFI_CONNECT_V1")
                            put("deviceId", localDeviceId)
                            put("deviceName", hostBridge.getDeviceName())
                            put("platform", "ANDROID")
                            put("port", HTTP_PORT)
                            put("dacName", hostBridge.getDacSummary())
                            put("isPlaying", st.optBoolean("isPlaying", false))
                            put("trackTitle", st.optString("title", ""))
                            put("trackArtist", st.optString("artist", ""))
                        }.toString().toByteArray(Charsets.UTF_8)

                        val targets = mutableSetOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
                        runCatching {
                            val ifaces = NetworkInterface.getNetworkInterfaces()
                            while (ifaces.hasMoreElements()) {
                                val nif = ifaces.nextElement()
                                if (!nif.isUp || nif.isLoopback) continue
                                nif.interfaceAddresses.forEach { ia ->
                                    ia.broadcast?.let { targets.add(it) }
                                }
                            }
                        }
                        targets.forEach { addr ->
                            runCatching { sock.send(DatagramPacket(beacon, beacon.size, addr, DISCOVERY_PORT)) }
                        }
                    }

                    delay(if (peersMap.isEmpty()) 12_000L else 6_000L)
                }
            } finally {
                runCatching { sock.close() }
            }
        }
    }

    private fun startUdpListener() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(DISCOVERY_PORT))
                }
                udpSocket = sock
                val buf = ByteArray(4096)
                while (running) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(pkt)
                    } catch (_: SocketException) {
                        break
                    }
                    val txt = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    runCatching {
                        val o = JSONObject(txt)
                        if (o.optString("magic") != "HIFI_CONNECT_V1") return@runCatching
                        val id = o.optString("deviceId")
                        if (id.isBlank() || id == localDeviceId) return@runCatching
                        val ip = pkt.address.hostAddress ?: return@runCatching
                        val discovered = ConnectPeer(
                            deviceId = id,
                            deviceName = o.optString("deviceName", "HiFi Device"),
                            platform = o.optString("platform", "WINDOWS"),
                            ip = ip,
                            port = o.optInt("port", HTTP_PORT),
                            dacName = o.optString("dacName", ""),
                            isPlaying = o.optBoolean("isPlaying", false),
                            trackTitle = o.optString("trackTitle", ""),
                            trackArtist = o.optString("trackArtist", ""),
                            lastSeenMs = System.currentTimeMillis()
                        )
                        peersMap[id] = discovered
                        reconcileDiscoveredPeer(discovered)
                        publishPeers()
                    }
                }
            }
        }
    }

    private fun publishPeers() {
        _peers.value = peersMap.values.sortedBy { it.deviceName.lowercase() }
    }

    private fun startHttpServer() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val srv = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(HTTP_PORT))
                }
                serverSocket = srv
                while (running) {
                    val client = try { srv.accept() } catch (_: SocketException) { break }
                    launch(Dispatchers.IO) { handleHttpClient(client) }
                }
            }
        }
    }

    private fun handleHttpClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 15_000
            val input = BufferedInputStream(sock.getInputStream())
            val out = sock.getOutputStream()
            var reqCount = 0

            while (running && reqCount < 200) {
                val closeAfter = !handleSingleHttpRequest(sock, input, out)
                reqCount++
                if (closeAfter) return
            }
        }
    }

    private fun handleSingleHttpRequest(sock: Socket, input: BufferedInputStream, out: OutputStream): Boolean {
            val headerBytes = ByteArrayOutputStream()
            var prev3 = 0; var prev2 = 0; var prev1 = 0
            while (headerBytes.size() < 16384) {
                val b = try { input.read() } catch (_: java.net.SocketTimeoutException) { return false }
                if (b == -1) return false
                headerBytes.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                prev3 = prev2; prev2 = prev1; prev1 = b
            }

            val headerText = headerBytes.toString("UTF-8")
            val lines = headerText.split("\r\n")
            val reqLine = lines.firstOrNull()?.split(" ") ?: return false
            if (reqLine.size < 2) return false
            val method = reqLine[0].uppercase()
            val fullPath = reqLine[1]
            val httpVersion = reqLine.getOrNull(2).orEmpty().uppercase()
            val path = fullPath.substringBefore('?')
            val queryStr = fullPath.substringAfter('?', "")

            var contentLength = 0
            var reqToken = ""
            var reqRange = ""
            var connHdr = ""
            lines.drop(1).forEach { l ->
                val idx = l.indexOf(':')
                if (idx > 0) {
                    val k = l.substring(0, idx)
                    val v = l.substring(idx + 1).trim()
                    if (k.equals("Content-Length", ignoreCase = true)) {
                        contentLength = v.toIntOrNull() ?: 0
                    } else if (k.equals("X-HiFi-Token", ignoreCase = true)) {
                        reqToken = v
                    } else if (k.equals("Range", ignoreCase = true)) {
                        reqRange = v
                    } else if (k.equals("Connection", ignoreCase = true)) {
                        connHdr = v
                    }
                }
            }
            val keepAlive = if (connHdr.isNotBlank()) {
                !connHdr.equals("close", ignoreCase = true)
            } else {
                httpVersion.contains("1.1")
            }
            if (reqToken.isBlank()) reqToken = parseQueryParams(queryStr)["token"].orEmpty()

            val body = if (contentLength > 0 && contentLength < 1024 * 1024) {
                val buf = ByteArray(contentLength)
                var off = 0
                while (off < contentLength) {
                    val n = input.read(buf, off, contentLength - off)
                    if (n <= 0) break
                    off += n
                }
                String(buf, 0, off, Charsets.UTF_8)
            } else ""

            if (method == "POST" && path == "/api/connect/pair") {
                val p = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
                val pin = p.optString("pin", "").trim()
                val devId = p.optString("deviceId", "").trim()
                val devName = p.optString("deviceName", "PC").ifBlank { "PC" }
                val returnTok = p.optString("returnToken", "").trim()
                val devPlatform = p.optString("platform", "WINDOWS").ifBlank { "WINDOWS" }
                val devPort = p.optInt("port", HTTP_PORT).let { if (it in 1..65535) it else HTTP_PORT }
                val remoteIp = sock.inetAddress?.hostAddress.orEmpty()
                if (pin == connectPin && devId.isNotBlank()) {
                    val existing = trustedIncoming[devId]?.second
                    val tok = existing ?: UUID.randomUUID().toString().replace("-", "")
                    trustedIncoming[devId] = devName to tok
                    if (returnTok.isNotBlank()) {
                        savedPeerTokens[devId] = returnTok
                        if (remoteIp.isNotBlank()) savedIpTokens[remoteIp] = returnTok
                    }
                    if (remoteIp.isNotBlank()) {
                        savedPeersMap[devId] = SavedPeer(
                            deviceId = devId,
                            deviceName = devName,
                            platform = devPlatform,
                            ip = remoteIp,
                            port = devPort,
                            dacName = savedPeersMap[devId]?.dacName.orEmpty()
                        )
                    }
                    saveAuthState()
                    val resp = JSONObject().apply {
                        put("ok", true)
                        put("token", tok)
                        put("deviceId", localDeviceId)
                        put("deviceName", hostBridge.getDeviceName())
                    }
                    sendResponse(out, 200, "application/json; charset=utf-8", resp.toString().toByteArray(Charsets.UTF_8), keepAlive)
                } else {
                    sendResponse(out, 403, "application/json; charset=utf-8", """{"ok":false,"error":"PIN incorrecto"}""".toByteArray(Charsets.UTF_8), false)
                    return false
                }
                return keepAlive
            }

            if (path != "/api/state" && !isValidIncomingToken(reqToken)) {
                sendResponse(out, 401, "application/json; charset=utf-8", """{"ok":false,"error":"PAIRING_REQUIRED"}""".toByteArray(Charsets.UTF_8), keepAlive)
                return keepAlive
            }

            when {
                method == "GET" && path == "/api/state" -> {
                    val json = hostBridge.buildStateJson().apply {
                        put("deviceId", localDeviceId)
                        put("deviceName", hostBridge.getDeviceName())
                        put("platform", "ANDROID")
                        put("requiresPairing", !isValidIncomingToken(reqToken))
                    }
                    sendResponse(out, 200, "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8), keepAlive)
                    return keepAlive
                }
                method == "GET" && path == "/api/artwork" -> {
                    val bytes = hostBridge.getCurrentArtworkJpeg()
                    if (bytes != null && bytes.isNotEmpty()) {
                        sendResponse(out, 200, "image/jpeg", bytes, keepAlive)
                    } else {
                        sendResponse(out, 404, "text/plain", ByteArray(0), keepAlive)
                    }
                    return keepAlive
                }
                method == "GET" && path == "/api/track-art" -> {
                    val params = parseQueryParams(queryStr)
                    val tid = params["id"].orEmpty()
                    val bytes = if (tid.isNotBlank()) hostBridge.getTrackArtworkJpeg(tid) else null
                    if (bytes != null && bytes.isNotEmpty()) {
                        sendResponse(out, 200, "image/jpeg", bytes, keepAlive)
                    } else {
                        sendResponse(out, 404, "text/plain", ByteArray(0), keepAlive)
                    }
                    return keepAlive
                }
                method == "GET" && path == "/api/library" -> {
                    val params = parseQueryParams(queryStr)
                    val q = params["q"].orEmpty()
                    val limit = params["limit"]?.toIntOrNull() ?: 150
                    val arr = hostBridge.buildLibraryJson(q, limit)
                    sendResponse(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(Charsets.UTF_8), keepAlive)
                    return keepAlive
                }
                (method == "GET" || method == "HEAD") && path == "/api/stream" -> {
                    val params = parseQueryParams(queryStr)
                    val tid = params["id"].orEmpty()
                    val opened = if (tid.isNotBlank()) hostBridge.openTrackStream(tid) else null
                    if (opened != null) {
                        val totalLen = opened.sizeBytes
                        val safeExt = opened.extension.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "flac" }
                        val safeDisp = opened.fileName.replace(Regex("""[^\x20-\x7E]|["\\/]"""), "_").ifBlank { "track.$safeExt" }
                        var hasRange = false
                        var rangeStart = 0L
                        var rangeEnd = if (totalLen > 0L) totalLen - 1L else -1L
                        var rangeInvalid = false

                        if (reqRange.startsWith("bytes=", ignoreCase = true) && totalLen > 0L) {
                            val spec = reqRange.substring(6).substringBefore(',').trim()
                            val dash = spec.indexOf('-')
                            if (dash >= 0) {
                                val sPart = spec.substring(0, dash).trim()
                                val ePart = spec.substring(dash + 1).trim()
                                if (sPart.isEmpty() && ePart.isNotEmpty()) {
                                    val suffix = ePart.toLongOrNull() ?: 0L
                                    if (suffix > 0L) {
                                        rangeStart = (totalLen - suffix).coerceAtLeast(0L)
                                        rangeEnd = totalLen - 1L
                                        hasRange = true
                                    } else rangeInvalid = true
                                } else if (sPart.isNotEmpty()) {
                                    val st = sPart.toLongOrNull()
                                    val en = if (ePart.isEmpty()) totalLen - 1L else ePart.toLongOrNull()
                                    if (st == null || en == null || st < 0L || st >= totalLen || st > en) {
                                        rangeInvalid = true
                                    } else {
                                        rangeStart = st
                                        rangeEnd = en.coerceAtMost(totalLen - 1L)
                                        hasRange = true
                                    }
                                }
                            }
                        }

                        opened.inputStream.use { inp ->
                            if (rangeInvalid) {
                                val hdr = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                                    "Content-Range: bytes */$totalLen\r\n" +
                                    "Accept-Ranges: bytes\r\n" +
                                    "Content-Length: 0\r\n" +
                                    "Connection: close\r\n\r\n"
                                out.write(hdr.toByteArray(Charsets.US_ASCII))
                                out.flush()
                            } else {
                                var sendStart = rangeStart
                                var usePartial = hasRange
                                if (method == "GET" && hasRange && rangeStart > 0L) {
                                    var skipped = 0L
                                    while (skipped < rangeStart) {
                                        val s = inp.skip(rangeStart - skipped)
                                        if (s > 0L) {
                                            skipped += s
                                        } else {
                                            val b = inp.read()
                                            if (b == -1) break
                                            skipped++
                                        }
                                    }
                                    if (skipped != rangeStart) {
                                        usePartial = false
                                        sendStart = 0L
                                    }
                                }
                                val contentLen = when {
                                    usePartial -> (rangeEnd - sendStart + 1L)
                                    totalLen > 0L -> totalLen
                                    else -> -1L
                                }
                                val hdr = buildString {
                                    append(if (usePartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                                    append("Content-Type: ${opened.mimeType}\r\n")
                                    append("Accept-Ranges: bytes\r\n")
                                    append("X-Track-Extension: $safeExt\r\n")
                                    append("Content-Disposition: inline; filename=\"$safeDisp\"\r\n")
                                    if (contentLen >= 0L) append("Content-Length: $contentLen\r\n")
                                    if (usePartial) append("Content-Range: bytes $sendStart-$rangeEnd/$totalLen\r\n")
                                    append("Connection: close\r\n\r\n")
                                }
                                out.write(hdr.toByteArray(Charsets.US_ASCII))
                                if (method == "GET") {
                                    val chunk = ByteArray(65536)
                                    var remaining = if (usePartial) contentLen else Long.MAX_VALUE
                                    while (remaining > 0L) {
                                        val toRead = minOf(chunk.size.toLong(), remaining).toInt()
                                        val n = inp.read(chunk, 0, toRead)
                                        if (n <= 0) break
                                        out.write(chunk, 0, n)
                                        if (usePartial) remaining -= n.toLong()
                                    }
                                }
                                out.flush()
                            }
                        }
                    } else {
                        sendResponse(out, 404, "text/plain", ByteArray(0), false)
                    }
                    return false
                }
                method == "GET" && path == "/api/sync/collections" -> {
                    val payload = hostBridge.buildSyncCollectionsJson()
                    sendResponse(out, 200, "application/json; charset=utf-8", payload.toString().toByteArray(Charsets.UTF_8), keepAlive)
                    return keepAlive
                }
                method == "POST" && path == "/api/sync/collections" -> {
                    val merged = runCatching {
                        hostBridge.mergeSyncCollections(JSONObject(body.ifBlank { "{}" }))
                    }.getOrDefault(0)
                    sendResponse(out, 200, "application/json", """{"ok":true,"merged":$merged}""".toByteArray(Charsets.UTF_8), keepAlive)
                    return keepAlive
                }
                method == "POST" && path == "/api/command" -> {
                    runCatching {
                        val payload = JSONObject(body.ifBlank { "{}" })
                        val action = payload.optString("action")
                        if (action.isNotBlank()) {
                            hostBridge.handleRemoteCommand(action, payload)
                        }
                    }
                    sendResponse(out, 200, "application/json", """{"ok":true}""".toByteArray(Charsets.UTF_8), keepAlive)
                    return keepAlive
                }
                else -> {
                    sendResponse(out, 404, "text/plain", "Not Found".toByteArray(Charsets.UTF_8), keepAlive)
                    return keepAlive
                }
            }
    }

    private fun sendResponse(out: OutputStream, status: Int, contentType: String, body: ByteArray, keepAlive: Boolean = false) {
        val statusText = when (status) {
            200 -> "OK"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            else -> "Not Found"
        }
        val connLine = if (keepAlive) "Connection: keep-alive\r\nKeep-Alive: timeout=15, max=200\r\n\r\n" else "Connection: close\r\n\r\n"
        val hdr = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            connLine
        out.write(hdr.toByteArray(Charsets.US_ASCII))
        if (body.isNotEmpty()) out.write(body)
        out.flush()
    }

    private fun parseQueryParams(q: String): Map<String, String> {
        if (q.isBlank()) return emptyMap()
        return q.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else URLDecoder.decode(part.substring(0, idx), "UTF-8") to URLDecoder.decode(part.substring(idx + 1), "UTF-8")
        }.toMap()
    }

    // ── Cliente Remoto (Android controlando PC Windows) ──────────────────

    suspend fun fetchRemoteState(ip: String, port: Int, deviceId: String? = null): RemoteDeviceSnapshot? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openLocalHttpConnection(URL("http://$ip:$port/api/state")).apply {
                connectTimeout = 2500
                readTimeout = 2500
                attachAuth(this, ip, deviceId)
            }
            try {
                if (conn.responseCode != 200) return@withContext null
                val o = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
                val qArr = o.optJSONArray("queue") ?: JSONArray()
                val queue = List(qArr.length()) { i ->
                    val qo = qArr.getJSONObject(i)
                    RemoteQueueItem(
                        index = qo.optInt("index", i),
                        trackId = qo.optString("trackId", ""),
                        title = qo.optString("title", ""),
                        artist = qo.optString("artist", ""),
                        album = qo.optString("album", ""),
                        quality = qo.optString("quality", ""),
                        isCurrent = qo.optBoolean("isCurrent", false)
                    )
                }
                val lArr = o.optJSONArray("lyrics") ?: JSONArray()
                val lyrics = List(lArr.length()) { i ->
                    val lo = lArr.getJSONObject(i)
                    RemoteLyricLine(lo.optLong("t", 0L), lo.optString("text", ""))
                }
                RemoteDeviceSnapshot(
                    deviceId = o.optString("deviceId", ip),
                    deviceName = o.optString("deviceName", "PC"),
                    platform = o.optString("platform", "WINDOWS"),
                    isPlaying = o.optBoolean("isPlaying", false),
                    isActive = o.optBoolean("isActive", false),
                    title = o.optString("title", "Not Playing"),
                    artist = o.optString("artist", ""),
                    album = o.optString("album", ""),
                    trackId = o.optString("trackId", ""),
                    positionMs = o.optLong("positionMs", 0L),
                    durationMs = o.optLong("durationMs", 0L),
                    volumePercent = o.optInt("volumePercent", 100),
                    volumeDb = o.optDouble("volumeDb", 0.0),
                    volumeMode = o.optString("volumeMode", "REMOTE"),
                    muted = o.optBoolean("muted", false),
                    shuffleMode = o.optString("shuffleMode", "OFF"),
                    repeatMode = o.optString("repeatMode", "OFF"),
                    isBitPerfect = o.optBoolean("isBitPerfect", false),
                    isDsd = o.optBoolean("isDsd", false),
                    qualityLabel = o.optString("qualityLabel", ""),
                    transportLabel = o.optString("transportLabel", ""),
                    dacName = o.optString("dacName", ""),
                    queue = queue,
                    lyrics = lyrics,
                    lyricsSynced = o.optBoolean("lyricsSynced", false),
                    requiresPairing = o.optBoolean("requiresPairing", false)
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun decodeBoundedBitmap(bytes: ByteArray, maxDimPx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxOrig = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxOrig <= 0) return null
        var sample = 1
        while ((maxOrig / sample) > maxDimPx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    suspend fun fetchRemoteArtwork(ip: String, port: Int, deviceId: String? = null): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openLocalHttpConnection(URL("http://$ip:$port/api/artwork")).apply {
                connectTimeout = 2500
                readTimeout = 3000
                attachAuth(this, ip, deviceId)
            }
            try {
                if (conn.responseCode != 200) null
                else {
                    val bytes = conn.inputStream.readBytes()
                    decodeBoundedBitmap(bytes, 640)
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun fetchRemoteTrackArtwork(ip: String, port: Int, trackId: String, deviceId: String? = null): Bitmap? = withContext(Dispatchers.IO) {
        if (trackId.isBlank()) return@withContext null
        runCatching {
            val enc = URLEncoder.encode(trackId, "UTF-8")
            val conn = openLocalHttpConnection(URL("http://$ip:$port/api/track-art?id=$enc")).apply {
                connectTimeout = 2500
                readTimeout = 3000
                attachAuth(this, ip, deviceId)
            }
            try {
                if (conn.responseCode != 200) null
                else {
                    val bytes = conn.inputStream.readBytes()
                    decodeBoundedBitmap(bytes, 256)
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun fetchRemoteLibrary(
        ip: String,
        port: Int,
        query: String = "",
        limit: Int = 500,
        deviceId: String? = null
    ): List<RemoteLibraryItem> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val safeLimit = limit.coerceIn(1, 1000)
            val conn = openLocalHttpConnection(URL("http://$ip:$port/api/library?q=$enc&limit=$safeLimit")).apply {
                connectTimeout = 3500
                readTimeout = 5000
                attachAuth(this, ip, deviceId)
            }
            try {
                if (conn.responseCode != 200) return@withContext emptyList()
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
                val arr = if (raw.startsWith("{")) {
                    JSONObject(raw).optJSONArray("items") ?: JSONArray()
                } else {
                    JSONArray(raw)
                }
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    val ext = o.optString("extension").lowercase().trim()
                    val q = o.optString("quality")
                        .ifBlank { o.optString("qualityBadge") }
                        .ifBlank { o.optString("qualityTier") }
                        .ifBlank { ext.uppercase() }
                    RemoteLibraryItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        quality = q,
                        durationMs = o.optLong("durationMs", 0L),
                        extension = ext,
                        fileName = o.optString("fileName"),
                        sampleRateHz = o.optInt("sampleRateHz", 0)
                    )
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    suspend fun sendCommand(peer: ConnectPeer, action: String, extras: Map<String, Any> = emptyMap()): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openLocalHttpConnection(URL("http://${peer.ip}:${peer.port}/api/command")).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                attachAuth(this, peer.ip, peer.deviceId)
            }
            val payload = JSONObject().apply {
                put("action", action)
                extras.forEach { (k, v) -> put(k, v) }
            }.toString().toByteArray(Charsets.UTF_8)
            try {
                conn.outputStream.use { it.write(payload) }
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    suspend fun fetchRemoteCollectionsSync(ip: String, port: Int, deviceId: String? = null): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openLocalHttpConnection(URL("http://$ip:$port/api/sync/collections")).apply {
                connectTimeout = 3500
                readTimeout = 4500
                attachAuth(this, ip, deviceId)
            }
            try {
                if (conn.responseCode != 200) null
                else JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun pushCollectionsSync(ip: String, port: Int, payload: JSONObject, deviceId: String? = null): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openLocalHttpConnection(URL("http://$ip:$port/api/sync/collections")).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3500
                readTimeout = 4500
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                attachAuth(this, ip, deviceId)
            }
            try {
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                conn.responseCode == 200
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun detectAudioExtension(head: ByteArray, headLen: Int, headerExt: String, contentType: String): String {
        if (headLen >= 4) {
            val b0 = head[0].toInt() and 0xFF
            val b1 = head[1].toInt() and 0xFF
            val b2 = head[2].toInt() and 0xFF
            val b3 = head[3].toInt() and 0xFF
            when {
                b0 == 'f'.code && b1 == 'L'.code && b2 == 'a'.code && b3 == 'C'.code -> return "flac"
                b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && b3 == 'F'.code -> return "wav"
                b0 == 'D'.code && b1 == 'S'.code && b2 == 'D'.code && b3 == ' '.code -> return "dsf"
                b0 == 'F'.code && b1 == 'R'.code && b2 == 'M'.code && b3 == '8'.code -> return "dff"
                b0 == 'O'.code && b1 == 'g'.code && b2 == 'g'.code && b3 == 'S'.code -> return "ogg"
                (b0 == 'I'.code && b1 == 'D'.code && b2 == '3'.code) || (b0 == 0xFF && (b1 and 0xE0) == 0xE0) -> return "mp3"
            }
        }
        if (headLen >= 8 &&
            head[4].toInt() == 'f'.code && head[5].toInt() == 't'.code &&
            head[6].toInt() == 'y'.code && head[7].toInt() == 'p'.code
        ) return "m4a"

        val h = headerExt.lowercase().filter { it.isLetterOrDigit() }
        if (h in setOf("flac", "wav", "dsf", "dff", "mp3", "m4a", "alac", "aac", "ogg", "opus", "wma")) return h

        val ct = contentType.lowercase()
        return when {
            "flac" in ct -> "flac"
            "wav" in ct -> "wav"
            "dsf" in ct -> "dsf"
            "dff" in ct -> "dff"
            "mpeg" in ct || "mp3" in ct -> "mp3"
            "mp4" in ct || "m4a" in ct -> "m4a"
            "ogg" in ct -> "ogg"
            "aac" in ct -> "aac"
            else -> "flac"
        }
    }

    suspend fun downloadRemoteStreamToFile(
        ip: String,
        port: Int,
        trackId: String,
        destFile: java.io.File,
        deviceId: String? = null,
        onProgress: ((Float) -> Unit)? = null
    ): DownloadedStreamResult =
        withContext(Dispatchers.IO) {
            try {
                val enc = URLEncoder.encode(trackId, "UTF-8")
                val conn = openLocalHttpConnection(URL("http://$ip:$port/api/stream?id=$enc")).apply {
                    connectTimeout = 8000
                    readTimeout = 180_000
                    attachAuth(this, ip, deviceId)
                }
                try {
                    val code = conn.responseCode
                    if (code == 401) {
                        return@withContext DownloadedStreamResult(ok = false, error = "Requiere emparejar (HTTP 401)")
                    }
                    if (code != 200 && code != 206) {
                        return@withContext DownloadedStreamResult(ok = false, error = "HTTP $code")
                    }
                    val total = conn.contentLengthLong
                    val headerExt = conn.getHeaderField("X-Track-Extension").orEmpty()
                    val cType = conn.contentType.orEmpty()
                    val head = ByteArray(16)
                    var headLen = 0
                    var written = 0L
                    var lastProg = -1f
                    conn.inputStream.use { inp ->
                        destFile.outputStream().use { out ->
                            val buf = ByteArray(65536)
                            while (true) {
                                val n = inp.read(buf)
                                if (n <= 0) break
                                if (headLen < head.size) {
                                    val copy = minOf(n, head.size - headLen)
                                    System.arraycopy(buf, 0, head, headLen, copy)
                                    headLen += copy
                                }
                                out.write(buf, 0, n)
                                written += n
                                if (onProgress != null && total > 0L) {
                                    val p = (written.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    if (p - lastProg >= 0.02f || p >= 1f) {
                                        lastProg = p
                                        onProgress(p)
                                    }
                                }
                            }
                        }
                    }
                    if (written <= 256L) {
                        DownloadedStreamResult(ok = false, error = "Archivo vacío o truncado")
                    } else {
                        val ext = detectAudioExtension(head, headLen, headerExt, cType)
                        DownloadedStreamResult(ok = true, extension = ext, contentType = cType, sizeBytes = written)
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                DownloadedStreamResult(ok = false, error = e.message ?: "Error de red")
            }
        }
}
