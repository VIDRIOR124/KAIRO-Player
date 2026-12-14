#pragma once
// ═══════════════════════════════════════════════════════════════════════
// wav_player.h — Lector y Reproductor Bit-Perfect de archivos WAV PCM
// ═══════════════════════════════════════════════════════════════════════
//
// Soporta contenedores RIFF/WAVE sin compresión:
//  - WAVE_FORMAT_PCM (1) y WAVE_FORMAT_EXTENSIBLE (0xFFFE, subformat PCM)
//  - 16-bit, 24-bit packed y 32-bit entero Little-Endian
//  - Cualquier sample rate soportado por el DAC (44.1 kHz .. 768 kHz)
//  - Streaming directo desde POSIX fd (dup interno + pread) hacia
//    AudioEngine::write_pcm_frames() (cero resampling, cero AudioFlinger).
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

struct WavTrackInfo {
    uint32_t sample_rate      = 0;
    uint16_t channels         = 0;
    uint16_t bits_per_sample  = 0;   // 16, 24 o 32
    uint8_t  bytes_per_sample = 0;   // 2, 3 o 4
    uint64_t data_offset      = 0;
    uint64_t data_size_bytes  = 0;
    uint64_t total_frames     = 0;

    [[nodiscard]] double duration_seconds() const noexcept {
        if (sample_rate == 0) return 0.0;
        return static_cast<double>(total_frames) / static_cast<double>(sample_rate);
    }

    [[nodiscard]] std::string to_json() const;
};

class WavPlayer {
public:
    enum class State : uint8_t {
        IDLE = 0, PLAYING = 1, PAUSED = 2, ENDED = 3, ERROR = 4
    };

    WavPlayer() = default;
    ~WavPlayer();

    WavPlayer(const WavPlayer&) = delete;
    WavPlayer& operator=(const WavPlayer&) = delete;

    /**
     * Abre un archivo .wav desde `file_fd` (duplicado internamente),
     * configura el reloj UAC2 del DAC al sample rate exacto del archivo
     * y comienza el streaming Bit-Perfect.
     */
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

    [[nodiscard]] WavTrackInfo current_track_info() const;
    [[nodiscard]] std::string status_json() const;

private:
    bool parse_wav_headers(int fd, WavTrackInfo& out);
    void decode_loop();

    int file_fd_ = -1;
    AudioEngine* engine_ = nullptr;
    WavTrackInfo info_{};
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
