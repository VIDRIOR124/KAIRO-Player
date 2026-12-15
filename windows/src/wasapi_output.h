#pragma once
// ═══════════════════════════════════════════════════════════════════════
// wasapi_output.h — Salida Bit-Perfect WASAPI Exclusive (Event-Driven)
//                   + WASAPI Shared fallback + Hardware Endpoint Volume
// ═══════════════════════════════════════════════════════════════════════

#include <atomic>
#include <cstdint>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace hifi::win {

enum class OutputMode : int {
    WASAPI_EXCLUSIVE = 0, // Bit-Perfect puro, bypass total del mezclador de Windows
    WASAPI_SHARED    = 1, // Modo compartido (Bluetooth / mezcla con otras apps)
    ASIO_NATIVE      = 2  // Driver ASIO directo (PCM Bit-Perfect + Native DSD)
};

struct AudioDeviceDescriptor {
    std::string id;            // WASAPI endpoint ID o "asio:<DriverName>"
    std::string name;          // Nombre legible (ej. "FiiO KA13 (USB Audio 2.0)")
    std::string backend;       // "WASAPI" o "ASIO"
    bool        is_default     = false;
    bool        supports_asio  = false;
    bool        supports_dsd   = false; // True si soporta DoP 176.4k+ o ASIO DSD
    uint32_t    max_rate_hz    = 48000;
};

struct WasapiStreamFormat {
    uint32_t sample_rate_hz     = 44100;
    uint16_t channels           = 2;
    uint16_t container_bits     = 32; // 16, 24 o 32
    uint16_t valid_bits         = 24; // 16, 24 o 32
    bool     is_float           = false;
    bool     is_exclusive       = true;
    uint32_t buffer_frames      = 0;
};

/**
 * Callback invocado por el hilo MMCSS de alta prioridad para rellenar `dst`
 * con `frame_count` frames en el formato exacto negociado (`fmt`).
 * Devuelve true si produjo audio válido; false si terminó (se rellena silencio).
 */
using AudioRenderCallback = std::function<bool(uint8_t* dst, uint32_t frame_count, const WasapiStreamFormat& fmt)>;

class WasapiOutput {
public:
    WasapiOutput();
    ~WasapiOutput();

    /** Enumera todos los dispositivos de salida WASAPI activos en Windows. */
    static std::vector<AudioDeviceDescriptor> enumerate_devices();

    /**
     * Abre y arranca un stream WASAPI Exclusive (o Shared si exclusive=false).
     * Negocia automáticamente el mejor contenedor Bit-Perfect (32-bit / 24-bit / 16-bit)
     * para la frecuencia exacta solicitada.
     */
    bool start(
        const std::string& device_id,
        uint32_t sample_rate_hz,
        uint16_t channels,
        uint16_t preferred_bits,
        bool exclusive,
        AudioRenderCallback callback,
        std::string& out_error
    );

    void stop();
    [[nodiscard]] bool is_running() const noexcept { return running_.load(std::memory_order_acquire); }
    [[nodiscard]] WasapiStreamFormat active_format() const noexcept;
    [[nodiscard]] std::string active_device_name() const;

    // Control de volumen hardware del endpoint WASAPI (IAudioEndpointVolume)
    bool set_endpoint_volume(float scalar_0_to_1);
    bool set_endpoint_mute(bool muted);
    bool get_endpoint_volume(float& out_scalar, float& out_db, bool& out_muted) const;

    [[nodiscard]] uint64_t callbacks_completed() const noexcept {
        return callbacks_completed_.load(std::memory_order_relaxed);
    }
    [[nodiscard]] uint32_t underrun_count() const noexcept {
        return underrun_count_.load(std::memory_order_relaxed);
    }

private:
    void render_thread_proc(
        std::string device_id,
        uint32_t sample_rate_hz,
        uint16_t channels,
        uint16_t preferred_bits,
        bool exclusive,
        AudioRenderCallback callback
    );

    std::atomic<bool>     running_{false};
    std::atomic<bool>     stop_requested_{false};
    std::atomic<uint64_t> callbacks_completed_{0};
    std::atomic<uint32_t> underrun_count_{0};

    std::thread render_thread_;
    mutable std::mutex state_mutex_;
    WasapiStreamFormat active_fmt_{};
    std::string active_device_id_;
    std::string active_device_name_;

    // Sincronización de arranque
    std::atomic<int> init_result_{0}; // 0=pending, 1=ok, -1=failed
    std::string init_error_;
};

} // namespace hifi::win
