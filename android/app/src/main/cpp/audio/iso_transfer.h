#pragma once
// ═══════════════════════════════════════════════════════════════════════
// iso_transfer.h — Motor de Transferencias USB Isócronas UAC2 (usbdevfs)
// ═══════════════════════════════════════════════════════════════════════
//
// Envía tramas de audio Bit-Perfect directamente a un endpoint isócrono
// OUT del DAC USB mediante ioctl(USBDEVFS_SUBMITURB / USBDEVFS_REAPURB),
// saltándose completamente AudioFlinger, AAudio y ALSA.
//
// Características clave:
//  - Pipeline de URBs pre-alocados (cero malloc/new en el hilo RT).
//  - Packetizer fraccionario exacto (soporta familias 44.1 kHz y 48 kHz
//    sobre microframes USB High-Speed de 125 µs sin deriva de reloj).
//  - Soporte para UAC2 Asynchronous Feedback Endpoint (formato Q16.16
//    en High-Speed / Q10.14 en Full-Speed) para esclavizar el envío al
//    oscilador de cristal maestro del DAC.
//  - Relleno de silencio inteligente en underruns: 0x00 para PCM, o
//    patrón DSD neutro (0x69) + marcadores DoP 0x05/0xFA alternados
//    para no perder el lock DSD en el DAC.
// ═══════════════════════════════════════════════════════════════════════

#include "ring_buffer.h"
#include "usb/usb_device.h"
#include "usb/uac2_types.h"

#include <atomic>
#include <cstdint>
#include <memory>
#include <thread>
#include <vector>

struct usbdevfs_urb;

namespace hifi::audio {

struct IsoStreamConfig {
    uint8_t  interface_num    = 0;
    uint8_t  alt_setting      = 1;
    uint8_t  endpoint_address = 0;     // EP isócrono OUT (ej. 0x01)
    uint16_t max_packet_size  = 0;     // wMaxPacketSize efectivo
    uint8_t  sync_type        = 0;     // USB_ISO_SYNC_ASYNC / ADAPTIVE / SYNC
    uint8_t  channels         = 2;
    uint8_t  subslot_size     = 4;     // Bytes por canal en el bus USB (2, 3, 4)
    uint32_t sample_rate      = 44100; // Tasa de frames en el bus USB
    bool     is_dop_stream    = false; // Si true, silencio de underrun preserva DoP
    bool     is_dsd_raw_stream = false; // Si true, silencio de underrun usa 0x69 (DSD PDM)
};

class IsoTransferEngine {
public:
    // 8 URBs x 8 paquetes (en High-Speed = 8 x 1 ms = 8 ms en vuelo)
    static constexpr size_t kNumOutUrbs      = 8;
    static constexpr size_t kPacketsPerUrb   = 8;
    static constexpr size_t kNumFeedbackUrbs = 2;

    IsoTransferEngine() = default;
    ~IsoTransferEngine();

    IsoTransferEngine(const IsoTransferEngine&) = delete;
    IsoTransferEngine& operator=(const IsoTransferEngine&) = delete;

    /**
     * Prepara los URBs e inicia el hilo de tiempo real de bombeo USB.
     * La interfaz AudioStreaming ya debe estar reclamada y configurada
     * en `config.alt_setting` antes de llamar a start().
     */
    bool start(
        usb::UsbDevice& device,
        LockFreeRingBuffer& ring_buffer,
        const IsoStreamConfig& config
    );

    /**
     * Cancela los URBs activos, espera al hilo RT y limpia estado.
     */
    void stop();

    [[nodiscard]] bool is_running() const noexcept {
        return running_.load(std::memory_order_acquire);
    }

    // Telemetría atómica lock-free
    [[nodiscard]] uint64_t frames_transmitted() const noexcept {
        return frames_transmitted_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] uint64_t urbs_completed() const noexcept {
        return urbs_completed_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] uint64_t underrun_events() const noexcept {
        return underrun_events_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] uint32_t measured_feedback_rate() const noexcept {
        return measured_rate_hz_.load(std::memory_order_relaxed);
    }

private:
    enum class UrbKind : uint8_t { AUDIO_OUT, FEEDBACK_IN };

    struct UrbSlot {
        UrbKind  kind      = UrbKind::AUDIO_OUT;
        size_t   index     = 0;
        bool     in_flight = false;
        std::vector<uint8_t> urb_storage;   // usbdevfs_urb + iso_frame_desc[]
        std::vector<uint8_t> data_buffer;   // Payload contiguo del URB

        usbdevfs_urb* urb_ptr() noexcept;
    };

    void inspect_streaming_descriptors(const usb::UsbDevice& device);
    bool allocate_urbs();
    bool fill_and_submit_out_urb(UrbSlot& slot);
    bool submit_feedback_urb(UrbSlot& slot);
    void handle_feedback_urb(const UrbSlot& slot) noexcept;
    uint32_t next_packet_frames() noexcept;
    void write_silence_frames(uint8_t* dst, size_t frames) noexcept;
    void iso_thread_loop();
    void discard_all_urbs() noexcept;

    int fd_ = -1;
    LockFreeRingBuffer* ring_buffer_ = nullptr;
    IsoStreamConfig config_{};

    // Parámetros derivados del bus y descriptores
    bool     is_high_speed_       = true;
    uint32_t packets_per_sec_     = 8000;
    size_t   frame_bytes_         = 8;
    uint32_t max_frames_per_pkt_  = 0;

    // Endpoint opcional de feedback explícito (UAC2 Async OUT)
    uint8_t  feedback_ep_addr_    = 0;
    uint16_t feedback_max_pkt_    = 0;

    // Generación de tamaños de paquete (exact rational + async feedback Q16)
    uint64_t rational_rem_        = 0;
    uint64_t phase_q16_           = 0;
    std::atomic<uint32_t> feedback_step_q16_{0}; // 0 = usar acumulador racional nominal
    uint8_t  dop_silence_marker_  = 0x05;

    // Pools pre-alocados
    std::vector<UrbSlot> out_urbs_;
    std::vector<UrbSlot> feedback_urbs_;

    // Control de hilo RT
    std::atomic<bool> running_{false};
    std::thread iso_thread_;

    // Contadores de diagnóstico
    std::atomic<uint64_t> frames_transmitted_{0};
    std::atomic<uint64_t> urbs_completed_{0};
    std::atomic<uint64_t> underrun_events_{0};
    std::atomic<uint32_t> measured_rate_hz_{0};
};

} // namespace hifi::audio
