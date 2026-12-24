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
    val durationMs: Long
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
    fun openTrackStream(trackId: String): Triple<java.io.InputStream, Long, String>? = null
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
                }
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
            .putString("saved_peers", sJson.toString())
            .apply()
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
        return savedIpTokens[ip]
    }

    fun isPeerPaired(deviceId: String): Boolean = savedPeerTokens.containsKey(deviceId)

    private fun attachAuth(conn: HttpURLConnection, ip: String, deviceId: String? = null) {
        getTokenForPeer(deviceId, ip)?.let { tok ->
            conn.setRequestProperty("X-HiFi-Token", tok)
        }
    }

    suspend fun pairWithPeer(peer: ConnectPeer, pin: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val conn = (URL("http://${peer.ip}:${peer.port}/api/connect/pair").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val payload = JSONObject().apply {
                put("deviceId", localDeviceId)
                put("deviceName", hostBridge.getDeviceName())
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
    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdManager: NsdManager? = null
    private var nsdRegListener: NsdManager.RegistrationListener? = null
    private var nsdDiscListener: NsdManager.DiscoveryListener? = null
    private var nsdServiceName: String = ""
    private val nsdInfoCallbacks = ConcurrentHashMap<String, Any>()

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
                mgr.registerServiceInfoCallback(found, java.util.concurrent.Executors.newSingleThreadExecutor(), cb)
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
        peersMap[id] = ConnectPeer(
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

    fun getLocalIpAddress(): String {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        }.getOrDefault("127.0.0.1")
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
                    delay(5000L)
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
                        peersMap[id] = ConnectPeer(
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
            sock.soTimeout = 5000
            val input = BufferedInputStream(sock.getInputStream())
            val out = sock.getOutputStream()

            val headerBytes = ByteArrayOutputStream()
            var prev3 = 0; var prev2 = 0; var prev1 = 0
            while (headerBytes.size() < 16384) {
                val b = input.read()
                if (b == -1) return
                headerBytes.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                prev3 = prev2; prev2 = prev1; prev1 = b
            }

            val headerText = headerBytes.toString("UTF-8")
            val lines = headerText.split("\r\n")
            val reqLine = lines.firstOrNull()?.split(" ") ?: return
            if (reqLine.size < 2) return
            val method = reqLine[0].uppercase()
            val fullPath = reqLine[1]
            val path = fullPath.substringBefore('?')
            val queryStr = fullPath.substringAfter('?', "")

            var contentLength = 0
            var reqToken = ""
            lines.drop(1).forEach { l ->
                val idx = l.indexOf(':')
                if (idx > 0) {
                    val k = l.substring(0, idx)
                    val v = l.substring(idx + 1).trim()
                    if (k.equals("Content-Length", ignoreCase = true)) {
                        contentLength = v.toIntOrNull() ?: 0
                    } else if (k.equals("X-HiFi-Token", ignoreCase = true)) {
                        reqToken = v
                    }
                }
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
                if (pin == connectPin && devId.isNotBlank()) {
                    val existing = trustedIncoming[devId]?.second
                    val tok = existing ?: UUID.randomUUID().toString().replace("-", "")
                    trustedIncoming[devId] = devName to tok
                    saveAuthState()
                    val resp = JSONObject().apply {
                        put("ok", true)
                        put("token", tok)
                        put("deviceId", localDeviceId)
                        put("deviceName", hostBridge.getDeviceName())
                    }
                    sendResponse(out, 200, "application/json; charset=utf-8", resp.toString().toByteArray(Charsets.UTF_8))
                } else {
                    sendResponse(out, 403, "application/json; charset=utf-8", """{"ok":false,"error":"PIN incorrecto"}""".toByteArray(Charsets.UTF_8))
                }
                return
            }

            if (path != "/api/state" && !isValidIncomingToken(reqToken)) {
                sendResponse(out, 401, "application/json; charset=utf-8", """{"ok":false,"error":"PAIRING_REQUIRED"}""".toByteArray(Charsets.UTF_8))
                return
            }

            when {
                method == "GET" && path == "/api/state" -> {
                    val json = hostBridge.buildStateJson().apply {
                        put("deviceId", localDeviceId)
                        put("deviceName", hostBridge.getDeviceName())
                        put("platform", "ANDROID")
                        put("requiresPairing", !isValidIncomingToken(reqToken))
                    }
                    sendResponse(out, 200, "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8))
                }
                method == "GET" && path == "/api/artwork" -> {
                    val bytes = hostBridge.getCurrentArtworkJpeg()
                    if (bytes != null && bytes.isNotEmpty()) {
                        sendResponse(out, 200, "image/jpeg", bytes)
                    } else {
                        sendResponse(out, 404, "text/plain", ByteArray(0))
                    }
                }
                method == "GET" && path == "/api/track-art" -> {
                    val params = parseQueryParams(queryStr)
                    val tid = params["id"].orEmpty()
                    val bytes = if (tid.isNotBlank()) hostBridge.getTrackArtworkJpeg(tid) else null
                    if (bytes != null && bytes.isNotEmpty()) {
                        sendResponse(out, 200, "image/jpeg", bytes)
                    } else {
                        sendResponse(out, 404, "text/plain", ByteArray(0))
                    }
                }
                method == "GET" && path == "/api/library" -> {
                    val params = parseQueryParams(queryStr)
                    val q = params["q"].orEmpty()
                    val limit = params["limit"]?.toIntOrNull() ?: 150
                    val arr = hostBridge.buildLibraryJson(q, limit)
                    sendResponse(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(Charsets.UTF_8))
                }
                method == "GET" && path == "/api/stream" -> {
                    val params = parseQueryParams(queryStr)
                    val tid = params["id"].orEmpty()
                    val opened = if (tid.isNotBlank()) hostBridge.openTrackStream(tid) else null
                    if (opened != null) {
                        val (stream, size, mime) = opened
                        stream.use { inp ->
                            val hdr = buildString {
                                append("HTTP/1.1 200 OK\r\n")
                                append("Content-Type: $mime\r\n")
                                if (size > 0) append("Content-Length: $size\r\n")
                                append("Connection: close\r\n\r\n")
                            }
                            out.write(hdr.toByteArray(Charsets.US_ASCII))
                            val chunk = ByteArray(65536)
                            while (true) {
                                val n = inp.read(chunk)
                                if (n <= 0) break
                                out.write(chunk, 0, n)
                            }
                            out.flush()
                        }
                    } else {
                        sendResponse(out, 404, "text/plain", ByteArray(0))
                    }
                }
                method == "GET" && path == "/api/sync/collections" -> {
                    val payload = hostBridge.buildSyncCollectionsJson()
                    sendResponse(out, 200, "application/json; charset=utf-8", payload.toString().toByteArray(Charsets.UTF_8))
                }
                method == "POST" && path == "/api/sync/collections" -> {
                    val merged = runCatching {
                        hostBridge.mergeSyncCollections(JSONObject(body.ifBlank { "{}" }))
                    }.getOrDefault(0)
                    sendResponse(out, 200, "application/json", """{"ok":true,"merged":$merged}""".toByteArray(Charsets.UTF_8))
                }
                method == "POST" && path == "/api/command" -> {
                    runCatching {
                        val payload = JSONObject(body.ifBlank { "{}" })
                        val action = payload.optString("action")
                        if (action.isNotBlank()) {
                            hostBridge.handleRemoteCommand(action, payload)
                        }
                    }
                    sendResponse(out, 200, "application/json", """{"ok":true}""".toByteArray(Charsets.UTF_8))
                }
                else -> sendResponse(out, 404, "text/plain", "Not Found".toByteArray(Charsets.UTF_8))
            }
        }
    }

    private fun sendResponse(out: OutputStream, status: Int, contentType: String, body: ByteArray) {
        val statusText = if (status == 200) "OK" else "Not Found"
        val hdr = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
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

    suspend fun fetchRemoteState(ip: String, port: Int): RemoteDeviceSnapshot? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("http://$ip:$port/api/state").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
                attachAuth(this, ip)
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

    suspend fun fetchRemoteArtwork(ip: String, port: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("http://$ip:$port/api/artwork").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 3000
                attachAuth(this, ip)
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

    suspend fun fetchRemoteTrackArtwork(ip: String, port: Int, trackId: String): Bitmap? = withContext(Dispatchers.IO) {
        if (trackId.isBlank()) return@withContext null
        runCatching {
            val enc = URLEncoder.encode(trackId, "UTF-8")
            val conn = (URL("http://$ip:$port/api/track-art?id=$enc").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 3000
                attachAuth(this, ip)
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

    suspend fun fetchRemoteLibrary(ip: String, port: Int, query: String = ""): List<RemoteLibraryItem> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val conn = (URL("http://$ip:$port/api/library?q=$enc&limit=200").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 4000
                attachAuth(this, ip)
            }
            try {
                if (conn.responseCode != 200) return@withContext emptyList()
                val arr = JSONArray(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    RemoteLibraryItem(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        quality = o.optString("quality"),
                        durationMs = o.optLong("durationMs", 0L)
                    )
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    suspend fun sendCommand(peer: ConnectPeer, action: String, extras: Map<String, Any> = emptyMap()): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("http://${peer.ip}:${peer.port}/api/command").openConnection() as HttpURLConnection).apply {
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

    suspend fun fetchRemoteCollectionsSync(ip: String, port: Int): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("http://$ip:$port/api/sync/collections").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 4500
                attachAuth(this, ip)
            }
            try {
                if (conn.responseCode != 200) null
                else JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun pushCollectionsSync(ip: String, port: Int, payload: JSONObject): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("http://$ip:$port/api/sync/collections").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3500
                readTimeout = 4500
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                attachAuth(this, ip)
            }
            try {
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                conn.responseCode == 200
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    suspend fun downloadRemoteStreamToFile(ip: String, port: Int, trackId: String, destFile: java.io.File): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val enc = URLEncoder.encode(trackId, "UTF-8")
                val conn = (URL("http://$ip:$port/api/stream?id=$enc").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 30000
                    attachAuth(this, ip)
                }
                try {
                    if (conn.responseCode != 200) return@withContext false
                    conn.inputStream.use { inp ->
                        destFile.outputStream().use { out ->
                            inp.copyTo(out, 65536)
                        }
                    }
                    destFile.length() > 256L
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
        }
}
