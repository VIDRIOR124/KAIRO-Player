#pragma once
// ═══════════════════════════════════════════════════════════════════════
// flac_player.h — Decodificador y Reproductor FLAC Bit-Perfect (C++20)
// ═══════════════════════════════════════════════════════════════════════
//
// Utiliza dr_flac (single-header lossless decoder) operando directamente
// sobre el file descriptor POSIX de Android SAF vía pread():
//  - Soporta FLAC 16 / 20 / 24 / 32-bit, de 44.1 kHz hasta 768 kHz.
//  - Decodificación entera pura (s32 MSB-justified) sin paso por float.
//  - Seek exacto a nivel de muestra PCM.
// ═══════════════════════════════════════════════════════════════════════

#include "audio_engine.h"
#include "usb/uac2_types.h"
#include "usb/usb_device.h"

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <thread>

namespace hifi::audio {

struct FlacTrackInfo {
    uint32_t sample_rate     = 0;
    uint8_t  channels        = 0;
    uint8_t  bits_per_sample = 0;
    uint64_t total_frames    = 0;

    [[nodiscard]] double duration_seconds() const noexcept {
        if (sample_rate == 0) return 0.0;
        return static_cast<double>(total_frames) / static_cast<double>(sample_rate);
    }

    [[nodiscard]] std::string to_json() const;
};

class FlacPlayer {
public:
    enum class State : uint8_t {
        IDLE = 0, PLAYING = 1, PAUSED = 2, ENDED = 3, ERROR = 4
    };

    FlacPlayer() = default;
    ~FlacPlayer();

    FlacPlayer(const FlacPlayer&) = delete;
    FlacPlayer& operator=(const FlacPlayer&) = delete;

    bool play(
        int file_fd,
        usb::UsbDevice& device,
        const uac2::DeviceCapabilities& caps,
        uint8_t ac_interface_num,
        AudioEngine& engine
    );

    void set_paused(bool paused) noexcept;
    bool seek(double seconds) noexcept;
    void stop();

    [[nodiscard]] bool is_active() const noexcept {
        const auto s = state_.load(std::memory_order_acquire);
        return s == State::PLAYING || s == State::PAUSED;
    }

    [[nodiscard]] FlacTrackInfo current_track_info() const;
    [[nodiscard]] std::string status_json() const;

private:
    struct FdStreamContext {
        int      fd   = -1;
        uint64_t size = 0;
        uint64_t pos  = 0;
    };

    void decode_loop();

    FdStreamContext stream_ctx_{};
    void* flac_handle_ = nullptr;
    AudioEngine* engine_ = nullptr;
    FlacTrackInfo info_{};
    mutable std::mutex info_mutex_;

    std::atomic<bool>   stop_requested_{false};
    std::atomic<bool>   paused_{false};
    std::atomic<bool>   seek_pending_{false};
    std::atomic<double> seek_target_sec_{0.0};
    std::atomic<double> position_sec_{0.0};
    std::atomic<State>  state_{State::IDLE};

    std::thread decode_thread_;
};

} // namespace hifi::audio
