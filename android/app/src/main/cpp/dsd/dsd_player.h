#pragma once
// ═══════════════════════════════════════════════════════════════════════
// dsd_player.h — Reproductor DSD (DoP v1.1) sobre AudioEngine UAC2
// ═══════════════════════════════════════════════════════════════════════
//
// Conecta DsfReader / DffReader + DopPacker -> AudioEngine (RingBuffer
// lock-free + URBs isócronos UAC2).
//
// - Auto-detección por firma mágica ("DSD " = DSF, "FRM8" = DFF).
// - Pre-roll y post-roll de silencio DoP (0x6969 + 0x05/0xFA) para
//   evitar pops y clicks de relé al enganchar/soltar modo DSD en el DAC.
// - Pausa sin pérdida de lock DoP y seek exacto por segundos.
// ═══════════════════════════════════════════════════════════════════════

#include "audio/audio_engine.h"
#include "dop_packer.h"
#include "dsd_types.h"
#include "usb/uac2_types.h"
#include "usb/usb_device.h"

#include <atomic>
#include <memory>
#include <mutex>
#include <string>
#include <thread>

namespace hifi::dsd {

enum class PlaybackState : uint8_t {
    IDLE    = 0,
    PLAYING = 1,
    PAUSED  = 2,
    ENDED   = 3,
    ERROR   = 4
};

class DsdPlayer {
public:
    DsdPlayer() = default;
    ~DsdPlayer();

    DsdPlayer(const DsdPlayer&) = delete;
    DsdPlayer& operator=(const DsdPlayer&) = delete;

    /**
     * Abre un archivo .dsf o .dff desde un file descriptor POSIX (dup interno),
     * configura el DAC UAC2 en modo DoP v1.1 y comienza la reproducción.
     */
    bool play(
        int file_fd,
        usb::UsbDevice& device,
        const uac2::DeviceCapabilities& caps,
        uint8_t ac_interface_num,
        audio::AudioEngine& engine,
        int track_index = 0
    );

    /** Pausa o reanuda manteniendo el lock DoP en el DAC. */
    void set_paused(bool paused) noexcept;

    /** Solicita un seek exacto en segundos (procesado por el hilo productor). */
    bool seek(double seconds) noexcept;

    /** Detiene la reproducción DSD y el stream USB isócrono. */
    void stop();

    [[nodiscard]] bool is_active() const noexcept {
        const auto s = state_.load(std::memory_order_acquire);
        return s == PlaybackState::PLAYING || s == PlaybackState::PAUSED;
    }

    /** Metadatos del track cargado (vacío si no hay track). */
    [[nodiscard]] DsdTrackInfo current_track_info() const;

    /** Estado completo en JSON (estado, posición, duración, formato DSD/DoP). */
    [[nodiscard]] std::string status_json() const;

    /** Si el archivo abierto es un SACD ISO, devuelve la lista de pistas en JSON (o vacío si no). */
    [[nodiscard]] std::string sacd_album_json() const;

private:
    static std::unique_ptr<DsdReader> create_reader_for_fd(int file_fd);
    void decode_loop();

    audio::AudioEngine* engine_ = nullptr;
    std::unique_ptr<DsdReader> reader_;
    DopPacker dop_packer_;
    DsdTrackInfo track_info_{};
    mutable std::mutex info_mutex_;

    std::atomic<bool>          using_native_dsd_{false};
    std::atomic<bool>          stop_requested_{false};
    std::atomic<bool>          paused_{false};
    std::atomic<bool>          seek_pending_{false};
    std::atomic<double>        seek_target_sec_{0.0};
    std::atomic<double>        position_sec_{0.0};
    std::atomic<PlaybackState> state_{PlaybackState::IDLE};

    std::thread decode_thread_;
};

} // namespace hifi::dsd
