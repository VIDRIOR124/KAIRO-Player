package com.hifi.dacplayer.connect

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class DirectPeerInfo(
    val deviceName: String,
    val deviceAddress: String,
    val statusLabel: String
)

/**
 * Gestor nativo de Wi-Fi Direct (P2P) para conectar dispositivos KAIRO sin internet ni router.
 * Una vez formado el grupo P2P, el Group Owner obtiene 192.168.49.1 y HiFiConnectService
 * enlaza automáticamente ambos reproductores vía HTTP/UDP local.
 */
object OfflineDirectConnectManager {
    private var appContext: Context? = null
    private var p2pManager: WifiP2pManager? = null
    private var channel: WifiP2pManager.Channel? = null
    private var receiver: BroadcastReceiver? = null
    private var registered = false
    private var onGroupReady: ((groupOwnerIp: String, isGroupOwner: Boolean) -> Unit)? = null

    var isSupported by mutableStateOf(false)
        private set
    var isDiscovering by mutableStateOf(false)
        private set
    var isConnected by mutableStateOf(false)
        private set
    var isGroupOwner by mutableStateOf(false)
        private set
    var groupOwnerIp by mutableStateOf("")
        private set
    var statusText by mutableStateOf("Listo para conexión sin internet")
        private set
    var p2pPeers by mutableStateOf<List<DirectPeerInfo>>(emptyList())
        private set

    fun init(context: Context, onGroupConnected: (groupOwnerIp: String, isGroupOwner: Boolean) -> Unit) {
        val ctx = context.applicationContext
        appContext = ctx
        onGroupReady = onGroupConnected
        if (p2pManager != null) return

        val mgr = ctx.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
        if (mgr == null) {
            isSupported = false
            statusText = "Este equipo no soporta Wi-Fi Direct"
            return
        }
        p2pManager = mgr
        channel = mgr.initialize(ctx, Looper.getMainLooper()) {
            statusText = "Canal P2P reiniciado"
        }
        isSupported = channel != null

        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        val br = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                        val st = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                        if (st != WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                            statusText = "Activa Wi-Fi para usar conexión directa"
                        }
                    }
                    WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> requestPeersInternal()
                    WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> requestConnectionInfoInternal()
                }
            }
        }
        receiver = br
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(br, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                ctx.registerReceiver(br, filter)
            }
            registered = true
        }
        requestConnectionInfoInternal()
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(onToast: (String) -> Unit) {
        val mgr = p2pManager ?: run {
            onToast("Wi-Fi Direct no disponible")
            return
        }
        val ch = channel ?: return
        isDiscovering = true
        statusText = "Buscando dispositivos cercanos..."
        runCatching {
            mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    statusText = "Buscando por Wi-Fi Direct..."
                    requestPeersInternal()
                }
                override fun onFailure(reason: Int) {
                    isDiscovering = false
                    val msg = reasonLabel(reason)
                    statusText = "No se pudo buscar ($msg)"
                    onToast("Wi-Fi Direct: $msg")
                }
            })
        }.onFailure {
            isDiscovering = false
            statusText = "Falta permiso de dispositivos cercanos / Wi-Fi"
            onToast("Concede el permiso para buscar sin internet")
        }
    }

    @SuppressLint("MissingPermission")
    fun createOfflineGroup(onToast: (String) -> Unit) {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        statusText = "Creando grupo directo..."
        runCatching {
            mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    statusText = "Grupo directo activo (esperando dispositivo)"
                    onToast("Grupo Wi-Fi Direct creado (192.168.49.1)")
                    requestConnectionInfoInternal()
                }
                override fun onFailure(reason: Int) {
                    val msg = reasonLabel(reason)
                    statusText = "No se pudo crear grupo ($msg)"
                    onToast("Error grupo P2P: $msg")
                }
            })
        }.onFailure {
            statusText = "Falta permiso para crear grupo directo"
            onToast("Concede el permiso de Wi-Fi cercano")
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(deviceAddress: String, deviceName: String, onToast: (String) -> Unit) {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        val cfg = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            wps.setup = WpsInfo.PBC
        }
        statusText = "Conectando con $deviceName..."
        runCatching {
            mgr.connect(ch, cfg, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    onToast("Solicitud enviada a $deviceName")
                }
                override fun onFailure(reason: Int) {
                    val msg = reasonLabel(reason)
                    statusText = "Error al conectar ($msg)"
                    onToast("Wi-Fi Direct: $msg")
                }
            })
        }.onFailure {
            onToast("Falta permiso para conectar")
        }
    }

    fun disconnect(onToast: (String) -> Unit) {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    isConnected = false
                    isGroupOwner = false
                    groupOwnerIp = ""
                    isDiscovering = false
                    statusText = "Grupo P2P desconectado"
                    onToast("Wi-Fi Direct desconectado")
                }
                override fun onFailure(reason: Int) {
                    isConnected = false
                    groupOwnerIp = ""
                    statusText = "Desconectado"
                }
            })
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestPeersInternal() {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.requestPeers(ch) { list ->
                p2pPeers = list.deviceList.map { d ->
                    DirectPeerInfo(
                        deviceName = d.deviceName.ifBlank { d.deviceAddress },
                        deviceAddress = d.deviceAddress,
                        statusLabel = deviceStatusLabel(d.status)
                    )
                }
                if (p2pPeers.isNotEmpty() && !isConnected) {
                    statusText = "${p2pPeers.size} equipo(s) cercano(s) encontrado(s)"
                }
            }
        }
    }

    private fun requestConnectionInfoInternal() {
        val mgr = p2pManager ?: return
        val ch = channel ?: return
        runCatching {
            mgr.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
                if (info != null && info.groupFormed) {
                    val ip = info.groupOwnerAddress?.hostAddress.orEmpty().ifBlank { "192.168.49.1" }
                    isConnected = true
                    isGroupOwner = info.isGroupOwner
                    groupOwnerIp = ip
                    isDiscovering = false
                    statusText = if (info.isGroupOwner) {
                        "Anfitrión activo · $ip"
                    } else {
                        "Conectado directo · Anfitrión $ip"
                    }
                    onGroupReady?.invoke(ip, info.isGroupOwner)
                } else {
                    isConnected = false
                    isGroupOwner = false
                    groupOwnerIp = ""
                }
            }
        }
    }

    fun release() {
        val ctx = appContext
        val br = receiver
        if (registered && ctx != null && br != null) {
            runCatching { ctx.unregisterReceiver(br) }
        }
        registered = false
        receiver = null
        onGroupReady = null
    }

    private fun deviceStatusLabel(st: Int): String = when (st) {
        WifiP2pDevice.CONNECTED -> "Conectado"
        WifiP2pDevice.INVITED -> "Invitado"
        WifiP2pDevice.AVAILABLE -> "Disponible"
        WifiP2pDevice.UNAVAILABLE -> "No disponible"
        else -> "Cercano"
    }

    private fun reasonLabel(reason: Int): String = when (reason) {
        WifiP2pManager.P2P_UNSUPPORTED -> "No soportado"
        WifiP2pManager.BUSY -> "Ocupado, reintenta"
        else -> "Código $reason"
    }
}
