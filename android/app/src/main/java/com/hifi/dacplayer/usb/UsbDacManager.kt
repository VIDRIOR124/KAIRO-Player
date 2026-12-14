package com.hifi.dacplayer.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import com.hifi.dacplayer.nativeaudio.NativeUsbBridge
import com.hifi.dacplayer.util.DiagnosticLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ════════════════════════════════════════════════════════════════════════════
 * UsbDacManager — Capa de detección y permisos USB para DACs de audio
 * ════════════════════════════════════════════════════════════════════════════
 *
 * Responsabilidades:
 *  1. Detectar conexión/desconexión de dispositivos USB Audio Class.
 *  2. Filtrar interfaces de audio (AudioControl, AudioStreaming).
 *  3. Solicitar permiso explícito al usuario vía [UsbManager.requestPermission].
 *  4. Abrir el dispositivo y exponer el File Descriptor nativo (fd) que
 *     será pasado a la capa C++ vía JNI para acceso USB directo.
 *  5. Detectar la versión UAC (1.0 / 2.0) del dispositivo.
 *  6. Enumerar endpoints isócronos de salida (playback).
 *
 * Esta clase NO realiza I/O de audio. El fd se pasa al motor nativo (Fase 2+).
 *
 * Ciclo de vida:
 *  - Llamar [register] en onCreate() de la Activity/Application.
 *  - Llamar [unregister] en onDestroy().
 *  - Llamar [handleIntent] desde onNewIntent() para USB_DEVICE_ATTACHED.
 */
class UsbDacManager(private val context: Context) {

    // ════════════════════════════════════════════════════════════════════
    // Constantes
    // ════════════════════════════════════════════════════════════════════

    companion object {
        private const val TAG = "UsbDacManager"
        private const val ACTION_USB_PERMISSION =
            "com.hifi.dacplayer.action.USB_PERMISSION"

        // USB Audio Class descriptors (bInterfaceClass / bInterfaceSubclass)
        const val USB_CLASS_AUDIO = 1
        const val USB_SUBCLASS_AUDIO_CONTROL = 1
        const val USB_SUBCLASS_AUDIO_STREAMING = 2
        const val USB_SUBCLASS_MIDI_STREAMING = 3

        // bInterfaceProtocol para detección de versión UAC
        private const val UAC_PROTOCOL_UNDEFINED = 0x00   // UAC1 (o no especificado)
        private const val UAC2_PROTOCOL_VERSION = 0x20     // IP version 02.00 → UAC2
        private const val UAC3_PROTOCOL_VERSION = 0x30     // IP version 03.00 → UAC3
    }

    // ════════════════════════════════════════════════════════════════════
    // Estado observable
    // ════════════════════════════════════════════════════════════════════

    private val _connectionState =
        MutableStateFlow<DacConnectionState>(DacConnectionState.Disconnected)

    /** Estado reactivo de la conexión del DAC. Observar desde UI vía Compose. */
    val connectionState: StateFlow<DacConnectionState> = _connectionState.asStateFlow()

    // ════════════════════════════════════════════════════════════════════
    // Internals
    // ════════════════════════════════════════════════════════════════════

    private val usbManager: UsbManager =
        context.getSystemService(Context.USB_SERVICE) as UsbManager

    /** Conexión abierta al dispositivo USB. Se mantiene mientras el DAC esté activo. */
    private var activeConnection: UsbDeviceConnection? = null

    /** Dispositivo USB actualmente gestionado. */
    private var activeDevice: UsbDevice? = null

    // ════════════════════════════════════════════════════════════════════
    // BroadcastReceiver — Permisos y desconexión
    // ════════════════════════════════════════════════════════════════════

    /**
     * Receiver registrado en runtime para:
     *  - ACTION_USB_PERMISSION: resultado de requestPermission()
     *  - ACTION_USB_DEVICE_DETACHED: desconexión física del DAC
     *
     * NOTA: USB_DEVICE_ATTACHED se recibe vía intent-filter en el Manifest
     * (Activity), NO por broadcast de runtime. Es una excepción documentada
     * a la restricción de broadcasts implícitos de Android 8+.
     */
    private val usbBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {

                ACTION_USB_PERMISSION -> handlePermissionResult(intent)

                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val device = extractUsbDevice(intent)
                    if (device != null && device.deviceId == activeDevice?.deviceId) {
                        handleDeviceDetached(device)
                    }
                }
            }
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Lifecycle
    // ════════════════════════════════════════════════════════════════════

    /**
     * Registra el BroadcastReceiver y escanea dispositivos ya conectados.
     * Llamar desde Activity.onCreate() o Application.onCreate().
     */
    fun register() {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }

        // Android 13+ requiere flag RECEIVER_NOT_EXPORTED para receivers
        // que NO deben recibir broadcasts de otras apps.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(
                usbBroadcastReceiver, filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            context.registerReceiver(usbBroadcastReceiver, filter)
        }

        Log.i(TAG, "USB BroadcastReceiver registered")

        // Escanear dispositivos que ya estaban conectados antes del launch
        scanConnectedDevices()
    }

    /**
     * Desregistra el receiver y cierra cualquier conexión activa.
     * Llamar desde Activity.onDestroy().
     */
    fun unregister() {
        try {
            context.unregisterReceiver(usbBroadcastReceiver)
            Log.i(TAG, "USB BroadcastReceiver unregistered")
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Receiver was already unregistered", e)
        }
        releaseDevice()
    }

    // ════════════════════════════════════════════════════════════════════
    // Detección de dispositivos
    // ════════════════════════════════════════════════════════════════════

    /**
     * Escanea todos los dispositivos USB actualmente conectados.
     * Busca el primer dispositivo con al menos una interfaz Audio Class.
     */
    fun scanConnectedDevices() {
        val deviceList = usbManager.deviceList
        DiagnosticLog.i(TAG, "Scanning USB bus: ${deviceList.size} device(s) found")

        for ((_, device) in deviceList) {
            val ifSummary = (0 until device.interfaceCount).joinToString(", ") { idx ->
                val itf = device.getInterface(idx)
                "IF#${itf.id}(cls=${itf.interfaceClass},sub=${itf.interfaceSubclass},proto=${itf.interfaceProtocol},alt=${itf.alternateSetting},eps=${itf.endpointCount})"
            }
            DiagnosticLog.i(TAG, "Bus device: ${formatDeviceId(device)} devClass=${device.deviceClass} | $ifSummary")

            if (isUsbAudioDevice(device)) {
                DiagnosticLog.i(TAG, "USB Audio device matched: ${formatDeviceId(device)}")
                initiateConnection(device)
                return // Solo gestionamos un DAC a la vez
            }
        }

        DiagnosticLog.w(TAG, "No USB Audio devices found on bus")
    }

    /**
     * Procesa un intent USB_DEVICE_ATTACHED recibido por la Activity.
     * Llamar desde Activity.onNewIntent() y Activity.onCreate().
     */
    fun handleIntent(intent: Intent) {
        if (intent.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return

        val device = extractUsbDevice(intent)
        if (device == null) {
            Log.w(TAG, "USB_DEVICE_ATTACHED intent without device extra")
            return
        }

        Log.i(TAG, "USB_DEVICE_ATTACHED via intent: ${formatDeviceId(device)}")

        if (isUsbAudioDevice(device)) {
            initiateConnection(device)
        } else {
            Log.d(TAG, "Attached device is not USB Audio Class, ignoring")
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Flujo de conexión
    // ════════════════════════════════════════════════════════════════════

    /**
     * Inicia el flujo de conexión para un dispositivo de audio USB:
     *  1. Si ya tenemos permiso → abrir directamente.
     *  2. Si no → solicitar permiso al usuario.
     */
    private fun initiateConnection(device: UsbDevice) {
        // Si ya estamos conectados al mismo dispositivo, no hacer nada
        if (activeDevice?.deviceId == device.deviceId &&
            _connectionState.value is DacConnectionState.Connected
        ) {
            Log.d(TAG, "Already connected to this device, skipping")
            return
        }

        // Si estábamos conectados a otro dispositivo, liberar primero
        if (activeDevice != null && activeDevice?.deviceId != device.deviceId) {
            Log.i(TAG, "Switching from ${formatDeviceId(activeDevice!!)} to ${formatDeviceId(device)}")
            releaseDevice()
        }

        activeDevice = device
        _connectionState.value = DacConnectionState.Detected(device)

        if (usbManager.hasPermission(device)) {
            Log.d(TAG, "Permission already granted for ${formatDeviceId(device)}")
            openDevice(device)
        } else {
            requestPermission(device)
        }
    }

    /**
     * Solicita permiso USB al usuario mediante un diálogo del sistema.
     * El resultado llega al [usbBroadcastReceiver] con ACTION_USB_PERMISSION.
     */
    private fun requestPermission(device: UsbDevice) {
        Log.i(TAG, "Requesting USB permission for ${formatDeviceId(device)}")
        _connectionState.value = DacConnectionState.PermissionRequested(device)

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+: PendingIntent DEBE ser MUTABLE para que el sistema
            // pueda adjuntar el extra EXTRA_PERMISSION_GRANTED.
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val permissionIntent = PendingIntent.getBroadcast(
            context,
            device.deviceId, // requestCode único por dispositivo
            Intent(ACTION_USB_PERMISSION).apply {
                setPackage(context.packageName)
            },
            flags
        )

        usbManager.requestPermission(device, permissionIntent)
    }

    /**
     * Procesa el resultado del diálogo de permiso USB.
     */
    private fun handlePermissionResult(intent: Intent) {
        val device = extractUsbDevice(intent) ?: run {
            Log.e(TAG, "Permission result without device extra")
            _connectionState.value = DacConnectionState.Error(
                "Internal error: permission result missing device"
            )
            return
        }

        val granted = intent.getBooleanExtra(
            UsbManager.EXTRA_PERMISSION_GRANTED, false
        )

        if (granted) {
            DiagnosticLog.i(TAG, "USB permission GRANTED for ${formatDeviceId(device)}")
            openDevice(device)
        } else {
            DiagnosticLog.w(TAG, "USB permission DENIED for ${formatDeviceId(device)}")
            activeDevice = null
            _connectionState.value = DacConnectionState.Error(
                "USB permission denied. Grant access to use the DAC."
            )
        }
    }

    // ════════════════════════════════════════════════════════════════════
    // Apertura del dispositivo y extracción de info
    // ════════════════════════════════════════════════════════════════════

    /**
     * Abre la conexión USB, extrae el file descriptor nativo y enumera
     * las interfaces de audio del dispositivo.
     */
    private fun openDevice(device: UsbDevice) {
        val connection = usbManager.openDevice(device)
        if (connection == null) {
            DiagnosticLog.e(TAG, "usbManager.openDevice() returned NULL for ${formatDeviceId(device)}")
            _connectionState.value = DacConnectionState.Error(
                "Failed to open USB device. It may be in use by another app."
            )
            return
        }

        activeConnection = connection
        val fd = connection.fileDescriptor
        val rawDescriptors = connection.rawDescriptors

        DiagnosticLog.i(
            TAG,
            "Device opened: ${formatDeviceId(device)} | fd=$fd | rawDescriptors=${rawDescriptors?.size ?: -1} B"
        )

        // Forzar detach del driver del kernel (snd-usb-audio) desde Android API antes del parseo nativo
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == USB_CLASS_AUDIO) {
                val claimed = connection.claimInterface(iface, true)
                DiagnosticLog.i(
                    TAG,
                    "Android claimInterface(IF#${iface.id}, sub=${iface.interfaceSubclass}, force=true) = $claimed"
                )
            }
        }

        // Enumerar interfaces y construir info del dispositivo
        val audioInterfaces = enumerateAudioInterfaces(device)
        val uacVersion = detectUacVersion(device)

        // Fase 2 & 8: Inspección nativa de descriptores UAC2 pasando rawDescriptors de Android
        val nativeCaps = NativeUsbBridge.openAndInspect(fd, rawDescriptors)
        if (nativeCaps == null) {
            DiagnosticLog.e(TAG, "NativeUsbBridge.openAndInspect(fd=$fd) returned NULL")
        } else {
            DiagnosticLog.i(
                TAG,
                "Native UAC${nativeCaps.uacVersion} parsed OK: maxRate=${nativeCaps.maxSampleRate} Hz, " +
                    "maxDepth=${nativeCaps.maxBitDepth}-bit, dsd=${nativeCaps.supportsDsd}, " +
                    "formats=${nativeCaps.outputFormats.size}, clocks=${nativeCaps.clockSources.size}"
            )
        }
        val resolvedUacVersion = nativeCaps?.uacVersion?.takeIf { it > 0 } ?: uacVersion

        val deviceInfo = DacDeviceInfo(
            vendorId = device.vendorId,
            productId = device.productId,
            deviceName = device.deviceName,
            manufacturerName = resolveManufacturerName(device),
            productName = resolveProductName(device),
            uacVersion = resolvedUacVersion,
            fileDescriptor = fd,
            isPermissionGranted = true,
            streamingInterfaces = audioInterfaces.filter { it.isOutput },
            uac2Capabilities = nativeCaps
        )

        logDeviceInfo(deviceInfo, audioInterfaces)

        if (deviceInfo.streamingInterfaces.isEmpty()) {
            Log.w(TAG, "No output streaming endpoints found! Device may be input-only.")
            _connectionState.value = DacConnectionState.Error(
                "No audio output endpoints found on this device."
            )
            return
        }

        _connectionState.value = DacConnectionState.Connected(deviceInfo)
    }

    // ════════════════════════════════════════════════════════════════════
    // Enumeración de interfaces USB Audio
    // ════════════════════════════════════════════════════════════════════

    /**
     * Enumera TODAS las interfaces AudioStreaming del dispositivo y sus
     * endpoints isócronos (tanto entrada como salida).
     */
    private fun enumerateAudioInterfaces(
        device: UsbDevice
    ): List<AudioStreamingInterface> {
        val result = mutableListOf<AudioStreamingInterface>()

        for (ifaceIdx in 0 until device.interfaceCount) {
            val iface = device.getInterface(ifaceIdx)

            // Solo nos interesan interfaces AudioStreaming
            if (iface.interfaceClass != USB_CLASS_AUDIO ||
                iface.interfaceSubclass != USB_SUBCLASS_AUDIO_STREAMING
            ) continue

            for (epIdx in 0 until iface.endpointCount) {
                val endpoint = iface.getEndpoint(epIdx)

                // Solo endpoints isócronos (el tipo usado para audio en tiempo real)
                if (endpoint.type != UsbConstants.USB_ENDPOINT_XFER_ISOC) continue

                val isOutput = endpoint.direction == UsbConstants.USB_DIR_OUT

                result.add(
                    AudioStreamingInterface(
                        interfaceId = iface.id,
                        alternateSetting = iface.alternateSetting,
                        endpointAddress = endpoint.address,
                        direction = if (isOutput) {
                            EndpointDirection.OUTPUT
                        } else {
                            EndpointDirection.INPUT
                        },
                        maxPacketSize = endpoint.maxPacketSize,
                        isOutput = isOutput
                    )
                )
            }
        }

        return result
    }

    /**
     * Detecta la versión de USB Audio Class examinando el bInterfaceProtocol
     * de la interfaz AudioControl.
     *
     * Según USB Audio Class spec:
     *  - 0x00 → UAC 1.0 (o protocolo no definido)
     *  - 0x20 → UAC 2.0 (IP version 02.00)
     *  - 0x30 → UAC 3.0 (IP version 03.00)
     */
    private fun detectUacVersion(device: UsbDevice): Int {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == USB_CLASS_AUDIO &&
                iface.interfaceSubclass == USB_SUBCLASS_AUDIO_CONTROL
            ) {
                return when (iface.interfaceProtocol) {
                    UAC2_PROTOCOL_VERSION -> 2
                    UAC3_PROTOCOL_VERSION -> 3
                    else -> 1
                }
            }
        }
        // Si no encontramos AudioControl, asumir UAC1
        return 1
    }

    // ════════════════════════════════════════════════════════════════════
    // Desconexión y liberación
    // ════════════════════════════════════════════════════════════════════

    private fun handleDeviceDetached(device: UsbDevice) {
        Log.i(TAG, "USB device detached: ${formatDeviceId(device)}")
        releaseDevice()
        _connectionState.value = DacConnectionState.Disconnected
    }

    /**
     * Cierra la conexión USB y limpia el estado interno.
     * Seguro de llamar múltiples veces.
     */
    private fun releaseDevice() {
        // Cerrar sesión nativa ANTES de cerrar el fd en Android
        NativeUsbBridge.closeDevice()

        activeConnection?.let { conn ->
            try {
                conn.close()
                Log.d(TAG, "USB connection closed")
            } catch (e: Exception) {
                Log.w(TAG, "Error closing USB connection", e)
            }
        }
        activeConnection = null
        activeDevice = null
    }

    // ════════════════════════════════════════════════════════════════════
    // API pública — Para la capa JNI (Fase 2)
    // ════════════════════════════════════════════════════════════════════

    /**
     * Devuelve el file descriptor nativo de la conexión USB activa.
     * Este fd será pasado a la capa C++ vía JNI para operaciones
     * USB de bajo nivel (transferencias isócronas, control requests).
     *
     * @return fd >= 0 si hay conexión activa, -1 si no hay dispositivo.
     */
    fun getNativeFileDescriptor(): Int {
        return activeConnection?.fileDescriptor ?: -1
    }

    /**
     * Devuelve la info del DAC conectado, o null si no hay conexión.
     */
    fun getConnectedDeviceInfo(): DacDeviceInfo? {
        val state = _connectionState.value
        return if (state is DacConnectionState.Connected) state.info else null
    }

    // ════════════════════════════════════════════════════════════════════
    // Utilidades
    // ════════════════════════════════════════════════════════════════════

    /**
     * Verifica si un dispositivo USB tiene al menos una interfaz Audio Class.
     */
    private fun isUsbAudioDevice(device: UsbDevice): Boolean {
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == USB_CLASS_AUDIO) {
                return true
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    private fun resolveManufacturerName(device: UsbDevice): String {
        return device.manufacturerName ?: "Unknown Manufacturer"
    }

    private fun resolveProductName(device: UsbDevice): String {
        return device.productName ?: "USB Audio Device"
    }

    private fun formatDeviceId(device: UsbDevice): String {
        return "${device.productName ?: device.deviceName} " +
                "[VID=${String.format("0x%04X", device.vendorId)}, " +
                "PID=${String.format("0x%04X", device.productId)}]"
    }

    /**
     * Log completo de la información del dispositivo para debugging.
     */
    private fun logDeviceInfo(
        info: DacDeviceInfo,
        allInterfaces: List<AudioStreamingInterface>
    ) {
        Log.i(TAG, buildString {
            appendLine()
            appendLine("╔══════════════════════════════════════════════════╗")
            appendLine("║         USB DAC CONNECTION ESTABLISHED          ║")
            appendLine("╠══════════════════════════════════════════════════╣")
            appendLine("║  Product:      ${info.productName}")
            appendLine("║  Manufacturer: ${info.manufacturerName}")
            appendLine("║  VID:PID:      ${String.format("0x%04X:0x%04X", info.vendorId, info.productId)}")
            appendLine("║  UAC Version:  ${info.uacVersion}.0")
            appendLine("║  Native fd:    ${info.fileDescriptor}")
            appendLine("║  Bus path:     ${info.deviceName}")
            appendLine("╠──────────────────────────────────────────────────╣")
            appendLine("║  Audio Streaming Endpoints:")

            if (allInterfaces.isEmpty()) {
                appendLine("║    (none found)")
            } else {
                for (si in allInterfaces) {
                    val dir = if (si.isOutput) "OUT ▶" else "IN  ◀"
                    appendLine(
                        "║    IF#${si.interfaceId} alt=${si.alternateSetting}  " +
                                "EP 0x${String.format("%02X", si.endpointAddress)}  " +
                                "$dir  maxPkt=${si.maxPacketSize}"
                    )
                }
            }

            appendLine("╠──────────────────────────────────────────────────╣")
            appendLine("║  Output endpoints for playback: ${info.streamingInterfaces.size}")
            appendLine("╚══════════════════════════════════════════════════╝")
        })
    }
}
