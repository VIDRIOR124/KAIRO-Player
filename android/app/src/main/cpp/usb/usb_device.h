#pragma once
// ═══════════════════════════════════════════════════════════════════════
// usb_device.h — Wrapper de bajo nivel sobre el file descriptor USB
// ═══════════════════════════════════════════════════════════════════════
//
// Encapsula las operaciones ioctl del kernel Linux USB subsystem:
//  - Lectura de descriptores raw desde el fd
//  - Control transfers (GET_DESCRIPTOR, SET_CUR, GET_RANGE)
//  - Claim/Release interface
//  - Set alternate setting
//
// El fd viene de Android UsbDeviceConnection.getFileDescriptor().
// En Linux, apunta a /dev/bus/usb/XXX/YYY y permite acceso directo
// al dispositivo USB sin pasar por drivers de clase.
// ═══════════════════════════════════════════════════════════════════════

#include "usb_types.h"
#include <cstdint>
#include <vector>
#include <span>

namespace hifi::usb {

class UsbDevice {
public:
    UsbDevice() = default;
    ~UsbDevice();

    // No copiable, sí movible
    UsbDevice(const UsbDevice&) = delete;
    UsbDevice& operator=(const UsbDevice&) = delete;
    UsbDevice(UsbDevice&& other) noexcept;
    UsbDevice& operator=(UsbDevice&& other) noexcept;

    // ─────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────────────

    /**
     * Abre el dispositivo USB con el file descriptor de Android.
     * Si `external_raw_descriptors` no está vacío (de UsbDeviceConnection.rawDescriptors),
     * lo usa directamente sin depender de lseek(SEEK_END) sobre usbdevfs.
     */
    bool open(int fd, std::span<const uint8_t> external_raw_descriptors = {});

    /** Cierra y limpia el estado. No cierra el fd (es de Android). */
    void close();

    [[nodiscard]] bool is_open() const { return fd_ >= 0; }
    [[nodiscard]] int fd() const { return fd_; }

    // ─────────────────────────────────────────────────────────────
    // Descriptor access
    // ─────────────────────────────────────────────────────────────

    /** Devuelve los bytes raw del device descriptor (18 bytes) */
    [[nodiscard]] const DeviceDescriptor* device_descriptor() const;

    /**
     * Devuelve los bytes raw del configuration descriptor completo.
     * Incluye TODOS los subordinate descriptors (interfaces, endpoints,
     * class-specific descriptors).
     */
    [[nodiscard]] std::span<const uint8_t> config_descriptor_raw() const;

    /** Devuelve el dump completo de descriptores raw */
    [[nodiscard]] std::span<const uint8_t> raw_descriptors() const;

    // ─────────────────────────────────────────────────────────────
    // USB Control Transfers (via ioctl USBDEVFS_CONTROL)
    // ─────────────────────────────────────────────────────────────

    /**
     * Ejecuta un control transfer al dispositivo USB.
     *
     * @param request_type bmRequestType
     * @param request      bRequest
     * @param value        wValue
     * @param index        wIndex
     * @param data         Buffer para datos (lectura o escritura)
     * @param length       wLength
     * @param timeout_ms   Timeout en milisegundos
     * @return Bytes transferidos, o -1 en error
     */
    int control_transfer(
        uint8_t  request_type,
        uint8_t  request,
        uint16_t value,
        uint16_t index,
        void*    data,
        uint16_t length,
        uint32_t timeout_ms = 1000
    );

    // ─────────────────────────────────────────────────────────────
    // Interface management
    // ─────────────────────────────────────────────────────────────

    /**
     * Reclama una interfaz USB (USBDEVFS_CLAIMINTERFACE).
     * Si detach_kernel_driver es true, desacopla primero snd-usb-audio
     * mediante USBDEVFS_DISCONNECT para garantizar acceso exclusivo.
     */
    bool claim_interface(int interface_number, bool detach_kernel_driver = true);

    /** Libera una interfaz USB (USBDEVFS_RELEASEINTERFACE) */
    bool release_interface(int interface_number);

    /**
     * Selecciona un alternate setting para una interfaz.
     * Esto activa un formato de audio específico en el DAC.
     * (USBDEVFS_SETINTERFACE)
     */
    bool set_interface(int interface_number, int alt_setting);

    /**
     * Consulta la velocidad de conexión USB (USBDEVFS_GET_SPEED).
     * Valores estándar Linux: 2=Full(12M), 3=High(480M), 5=Super(5G).
     * Devuelve 3 (High-Speed) como fallback si el kernel no lo reporta.
     */
    [[nodiscard]] int get_speed() const;

private:
    int fd_ = -1;
    bool owns_fd_ = false;  // Nunca true — Android es dueño del fd

    // Buffer con todos los descriptores raw leídos del dispositivo
    std::vector<uint8_t> raw_desc_buffer_;

    // Offsets dentro del buffer
    size_t config_desc_offset_ = 0;
    size_t config_desc_length_ = 0;

    /** Lee los descriptores raw del fd (read() secuencial sin SEEK_END) */
    bool read_raw_descriptors();

    /** Valida el device descriptor y localiza el configuration descriptor en raw_desc_buffer_ */
    bool validate_and_locate_descriptors();
};

} // namespace hifi::usb
