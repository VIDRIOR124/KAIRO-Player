#pragma once
// ═══════════════════════════════════════════════════════════════════════
// audio_engine.h — Motor Principal Bit-Perfect UAC2 (C++20)
// ═══════════════════════════════════════════════════════════════════════
//
// Coordina:
//  1. Selección óptima de interfaz/alt-setting UAC2 para PCM o DoP.
//  2. Configuración del Clock Source UAC2 (SET_CUR CS_SAM_FREQ_CONTROL).
//  3. Empaquetado Bit-Perfect MSB-aligned (16/24/32-bit -> subslot UAC2
//     sin resampling, sin conversión float ni atenuación digital).
//  4. Alimentación del LockFreeRingBuffer hacia IsoTransferEngine.
//  5. Generador de tono senoidal puro opcional para validación de bus USB.
// ═══════════════════════════════════════════════════════════════════════

#include "iso_transfer.h"
#include "parametric_eq.h"
#include "ring_buffer.h"
#include "usb/uac2_types.h"
#include "usb/usb_device.h"

#include <atomic>
#include <cstdint>
#include <string>
#include <thread>
#include <vector>

namespace hifi::audio {

struct StreamRequest {
    uint32_t sample_rate    = 44100;
    uint8_t  bit_depth      = 24;     // 16, 24 o 32 bits
    uint8_t  channels       = 2;
    bool     is_dop         = false;  // true para DSD over PCM v1.1
    bool     is_dsd_raw     = false;  // true para DSD Nativo Raw (UAC2 FMT_RAW_DATA)
};

struct EngineStats {
    bool     running            = false;
    bool     test_tone_active   = false;
    bool     is_dop             = false;
    bool     is_dsd_raw         = false;
    uint32_t target_sample_rate = 0;
    uint32_t feedback_rate_hz   = 0;
    uint8_t  source_bit_depth   = 0;
    uint8_t  dac_bit_resolution = 0;
    uint8_t  dac_subslot_bytes  = 0;
    uint8_t  channels           = 0;
    uint8_t  active_interface   = 0;
    uint8_t  active_alt_setting = 0;
    uint8_t  endpoint_address   = 0;
    float    buffer_fill_ratio  = 0.0f;
    uint64_t frames_transmitted = 0;
    uint64_t urbs_completed     = 0;
    uint64_t underrun_events    = 0;

    [[nodiscard]] std::string to_json() const;
};

class AudioEngine {
public:
    AudioEngine() = default;
    ~AudioEngine();

    AudioEngine(const AudioEngine&) = delete;
    AudioEngine& operator=(const AudioEngine&) = delete;

    /**
     * Configura el DAC UAC2 (reloj + interfaz AudioStreaming) e inicia el
     * motor de transferencias isócronas.
     */
    bool start_stream(
        usb::UsbDevice& device,
        const uac2::DeviceCapabilities& caps,
        uint8_t ac_interface_num,
        const StreamRequest& request
    );

    /**
     * Detiene cualquier productor interno, cancela URBs isócronos y
     * restaura la interfaz AudioStreaming a alt_setting = 0 (Zero-Bandwidth).
     */
    void stop_stream();

    [[nodiscard]] bool is_running() const noexcept {
        return iso_engine_.is_running();
    }

    /**
     * [PRODUCTOR] Escribe frames PCM interleaved little-endian al RingBuffer,
     * alineándolos de forma Bit-Perfect al subslot UAC2 del DAC (MSB-justified).
     *
     * @param pcm_le_data          Buffer de muestras PCM interleaved LE.
     * @param frame_count          Cantidad de frames a escribir.
     * @param src_bytes_per_sample Bytes por muestra en `pcm_le_data` (2, 3 o 4).
     * @return Frames realmente aceptados por el RingBuffer (wait-free).
     */
    size_t write_pcm_frames(
        const void* pcm_le_data,
        size_t frame_count,
        uint8_t src_bytes_per_sample
    ) noexcept;

    /**
     * [PRODUCTOR] Escribe frames cuyos subslots ya coinciden byte-a-byte
     * con `active_format_.subslot_size` (usado por el DoP Packer en Fase 4).
     */
    size_t write_raw_subslot_frames(
        const void* raw_frames,
        size_t frame_count
    ) noexcept;

    [[nodiscard]] uint8_t active_subslot_size() const noexcept {
        return active_format_.subslot_size;
    }

    [[nodiscard]] size_t available_write_frames() const noexcept {
        return ring_buffer_.available_to_write();
    }

    /**
     * Inicia una reproducción completa con un tono senoidal puro generado
     * en C++ (-12 dBFS) para validar el enlace USB isócrono con el DAC.
     */
    bool start_test_tone(
        usb::UsbDevice& device,
        const uac2::DeviceCapabilities& caps,
        uint8_t ac_interface_num,
        uint32_t sample_rate,
        uint8_t bit_depth,
        double frequency_hz = 440.0
    );

    /** Snapshot instantáneo y sin bloqueos de las métricas del motor. */
    [[nodiscard]] EngineStats get_stats() const noexcept;
    void get_waveform(float* out64) const noexcept;

    /** Configura el ecualizador paramétrico 64-bit (bypass automático en DSD/DoP). */
    void configure_eq(
        bool enabled,
        double preamp_db,
        const std::array<EqBandConfig, ParametricEq64::kNumBands>& bands
    );

    void set_eq_solo_band(int band_idx) noexcept;

    [[nodiscard]] bool is_eq_enabled() const noexcept {
        return eq_.is_enabled();
    }

    /** Ajusta volumen de precisión 64-bit en dominio PCM (bypass automático en DSD/DoP). */
    void set_software_volume(double linear_gain, bool muted) noexcept;

    /** Registra el estado deseado de volumen/mute HW para reaplicarlo tras reset/apertura de stream. */
    void notify_hw_volume_state(int16_t raw_val, bool muted) noexcept;

private:
    static const uac2::AudioFormatInfo* select_best_format(
        const uac2::DeviceCapabilities& caps,
        const StreamRequest& req
    ) noexcept;

    static bool configure_uac2_clock(
        usb::UsbDevice& device,
        uint8_t ac_interface_num,
        uint8_t clock_id,
        uint32_t sample_rate
    );

    void stop_test_tone_producer();
    void test_tone_producer_loop(double frequency_hz);

    usb::UsbDevice* active_device_ = nullptr;
    uac2::AudioFormatInfo active_format_{};
    StreamRequest active_request_{};
    bool interface_claimed_ = false;

    LockFreeRingBuffer ring_buffer_;
    IsoTransferEngine  iso_engine_;
    ParametricEq64     eq_;

    std::atomic<double>  sw_gain_{1.0};
    std::atomic<bool>    sw_muted_{false};
    std::atomic<bool>    hw_muted_{false};
    std::atomic<bool>    has_custom_hw_vol_{false};
    std::atomic<int16_t> custom_hw_vol_raw_{0};

    // Buffer temporal del hilo productor para alineación MSB / EQ sin malloc en vuelo
    std::vector<uint8_t> pack_scratch_;
    std::vector<int32_t> eq_scratch_s32_;
    std::array<std::atomic<float>, 64> wave_bins_{};

    void update_waveform_pcm(const void* pcm_le, size_t frames, uint8_t bps, uint8_t ch) noexcept;
    void update_waveform_dsd_raw(const void* raw_frames, size_t frames, uint8_t subslot, uint8_t ch) noexcept;

    // Hilo productor opcional para tono de diagnóstico
    std::atomic<bool> tone_running_{false};
    std::thread tone_thread_;
};

} // namespace hifi::audio
