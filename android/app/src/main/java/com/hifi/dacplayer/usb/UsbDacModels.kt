package com.hifi.dacplayer.usb

import android.hardware.usb.UsbDevice
import com.hifi.dacplayer.nativeaudio.Uac2Capabilities

/**
 * ════════════════════════════════════════════════════════════════════════════
 * Modelos de datos para la capa USB del DAC
 * ════════════════════════════════════════════════════════════════════════════
 */

// ─────────────────────────────────────────────────────────────────────────
// Estado de conexión — Sealed class para máquina de estados finita
// ─────────────────────────────────────────────────────────────────────────

/**
 * Representa los estados posibles de la conexión USB del DAC.
 * Diseñado como sealed class para exhaustive when-matching en Compose.
 *
 * Diagrama de estados:
 * ```
 *  Disconnected ──► Detected ──► PermissionRequested ──► Connected
 *       ▲                │               │                    │
 *       │                ▼               ▼                    │
 *       └──────────── Error ◄────────────┘                    │
 *       │                                                     │
 *       └─────────────────────────────────────────────────────┘
 *                        (USB_DEVICE_DETACHED)
 * ```
 */
sealed class DacConnectionState {

    /** No hay DAC USB de audio conectado. */
    data object Disconnected : DacConnectionState()

    /** Se detectó un dispositivo USB Audio Class, pendiente de verificar permisos. */
    data class Detected(val device: UsbDevice) : DacConnectionState()

    /** Se ha solicitado permiso al usuario. Esperando respuesta del diálogo del sistema. */
    data class PermissionRequested(val device: UsbDevice) : DacConnectionState()

    /** DAC conectado y listo. File descriptor disponible para la capa nativa. */
    data class Connected(val info: DacDeviceInfo) : DacConnectionState()

    /** Error en cualquier punto del flujo. */
    data class Error(val message: String) : DacConnectionState()
}

// ─────────────────────────────────────────────────────────────────────────
// Información del DAC conectado
// ─────────────────────────────────────────────────────────────────────────

/**
 * Información completa del DAC USB de audio conectado.
 * Encapsula todo lo necesario para que la UI muestre el estado
 * y para que la capa JNI inicie las transferencias USB.
 *
 * @property vendorId     USB Vendor ID (idVendor)
 * @property productId    USB Product ID (idProduct)
 * @property deviceName   Ruta del bus USB (ej: "/dev/bus/usb/001/003")
 * @property manufacturerName  String descriptor del fabricante
 * @property productName  String descriptor del producto
 * @property uacVersion   Versión de USB Audio Class detectada (1, 2 o 3)
 * @property fileDescriptor  File descriptor nativo para JNI (-1 si no disponible)
 * @property isPermissionGranted  true si el usuario concedió acceso USB
 * @property streamingInterfaces  Lista de endpoints isócronos OUT (playback)
 */
data class DacDeviceInfo(
    val vendorId: Int,
    val productId: Int,
    val deviceName: String,
    val manufacturerName: String,
    val productName: String,
    val uacVersion: Int,
    val fileDescriptor: Int = -1,
    val isPermissionGranted: Boolean = false,
    val streamingInterfaces: List<AudioStreamingInterface> = emptyList(),
    val uac2Capabilities: Uac2Capabilities? = null
) {
    /** VID:PID formateado como hexadecimal (ej: "0x1234:0x5678") */
    val formattedVidPid: String
        get() = String.format("0x%04X:0x%04X", vendorId, productId)

    /** Versión UAC legible (ej: "UAC 2.0") */
    val uacVersionString: String
        get() = "UAC $uacVersion.0"

    /** true si el fd nativo es válido y se puede pasar a JNI */
    val hasValidFileDescriptor: Boolean
        get() = fileDescriptor >= 0
}

// ─────────────────────────────────────────────────────────────────────────
// Interfaz de streaming de audio USB
// ─────────────────────────────────────────────────────────────────────────

/**
 * Representa un endpoint isócrono de una interfaz AudioStreaming USB.
 *
 * En USB Audio Class, cada alternate setting de una interfaz AudioStreaming
 * define un formato de audio específico (sample rate, bit depth, channels).
 * Los descriptores detallados se parsearán en C++ (Fase 2) leyendo los
 * raw descriptors via libusb/ioctl.
 *
 * @property interfaceId       bInterfaceNumber
 * @property alternateSetting  bAlternateSetting
 * @property endpointAddress   bEndpointAddress (ej: 0x01 para EP1 OUT)
 * @property direction         Dirección del endpoint
 * @property maxPacketSize     wMaxPacketSize en bytes
 * @property isOutput          true si es endpoint de salida (playback)
 */
data class AudioStreamingInterface(
    val interfaceId: Int,
    val alternateSetting: Int,
    val endpointAddress: Int,
    val direction: EndpointDirection,
    val maxPacketSize: Int,
    val isOutput: Boolean
) {
    /** Dirección del endpoint formateada (ej: "EP 0x01 OUT") */
    val formattedEndpoint: String
        get() = "EP 0x${String.format("%02X", endpointAddress)} ${direction.label}"
}

/**
 * Dirección de un endpoint USB.
 */
enum class EndpointDirection(val label: String) {
    /** Endpoint de salida — del host al dispositivo (playback) */
    OUTPUT("OUT ▶"),

    /** Endpoint de entrada — del dispositivo al host (recording) */
    INPUT("IN  ◀")
}
