#pragma once
// ═══════════════════════════════════════════════════════════════════════
// asio_output.h — Descubrimiento dinámico de drivers ASIO en Windows
//                 (HKLM\SOFTWARE\ASIO) + salida Bit-Perfect / Native DSD
//                 con hilo dedicado COM STA + HWND propio (Thesycon/FiiO)
// ═══════════════════════════════════════════════════════════════════════

#include "wasapi_output.h"

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace hifi::win {

struct AsioStreamFormat {
    uint32_t sample_rate_hz = 44100;
    uint16_t channels       = 2;
    int32_t  sample_type    = 18;    // ASIOSampleType (18 = ASIOSTInt32LSB)
    uint32_t buffer_frames  = 512;
    bool     is_native_dsd  = false;
    bool     dsd_lsb_first  = false;
};

using AsioRenderCallback = std::function<bool(
    void* const* channel_buffers,
    uint32_t frame_count,
    const AsioStreamFormat& fmt
)>;

class AsioOutput {
public:
    AsioOutput();
    ~AsioOutput();

    /** Enumera drivers ASIO registrados en HKLM\SOFTWARE\ASIO (ej. FiiO ASIO Driver). */
    static std::vector<AudioDeviceDescriptor> enumerate_drivers();

    bool start(
        const std::string& driver_id, // "asio:<Name>"
        uint32_t sample_rate_hz,
        bool native_dsd,
        AsioRenderCallback callback,
        std::string& out_error
    );

    void stop();
    [[nodiscard]] bool is_running() const noexcept { return running_.load(std::memory_order_acquire); }
    [[nodiscard]] uint64_t callbacks_completed() const noexcept { return callbacks_.load(std::memory_order_relaxed); }
    [[nodiscard]] AsioStreamFormat active_format() const noexcept;
    [[nodiscard]] std::string active_driver_name() const;

    // Llamado internamente por los callbacks C estáticos de ASIO
    void on_buffer_switch(long double_buffer_index);

private:
    enum class StaCmdType { NONE, START, STOP, QUIT };

    struct StaRequest {
        StaCmdType cmd = StaCmdType::NONE;
        std::string driver_id;
        uint32_t sample_rate_hz = 44100;
        bool native_dsd = false;
        AsioRenderCallback callback;
        bool ok = false;
        std::string error;
        bool done = false;
    };

    void ensure_sta_thread_locked();
    void sta_thread_main();
    bool start_on_sta_thread(
        const std::string& driver_id,
        uint32_t sample_rate_hz,
        bool native_dsd,
        AsioRenderCallback callback,
        std::string& out_error
    );
    void stop_on_sta_thread();

    std::atomic<bool>     running_{false};
    std::atomic<bool>     in_callback_{false};
    std::atomic<uint64_t> callbacks_{0};

    // Sincronización de comandos hacia el hilo COM STA persistente
    std::mutex              call_mutex_;      // Serializa llamadas externas a start()/stop()
    std::mutex              sta_mutex_;
    std::condition_variable sta_cv_;
    std::thread             sta_thread_;
    bool                    sta_started_ = false;
    uint32_t                sta_thread_id_ = 0;
    StaRequest*             pending_req_ = nullptr;

    // Estado interno manipulado solo desde el hilo STA (o leído bajo data_mutex_)
    mutable std::mutex data_mutex_;
    void* driver_iface_ = nullptr; // IASIO*
    void* host_hwnd_    = nullptr; // HWND invisible propio del hilo STA
    bool  post_output_  = false;
    std::string active_name_;
    AsioStreamFormat active_fmt_{};
    AsioRenderCallback callback_;

    void* ch0_bufs_[2] = {nullptr, nullptr};
    void* ch1_bufs_[2] = {nullptr, nullptr};
};

} // namespace hifi::win
