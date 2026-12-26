#pragma once
// ═══════════════════════════════════════════════════════════════════════
// parametric_eq.h — Ecualizador Paramétrico 64-bit (double) tipo Neutron
// ═══════════════════════════════════════════════════════════════════════
//
// Procesamiento interno en doble precisión IEEE-754 (64 bits) con
// topología Cytomic Trapezoidal ZDF SVF (Linear SVF):
//  - 10 bandas paramétricas independientes (Peak, LowShelf, HighShelf,
//    LowPass, HighPass).
//  - Lock-free triple-buffered config (cero mutex / cero bloqueo RT).
//  - Scoped RAII FTZ/DAZ + guarda anti-NaN/Inf al final del bloque + rampa (~15 ms).
//  - Limitador true-peak suave a -0.05 dBFS sin wrap-around.
//  - Bypass total (zero-overhead) cuando está desactivado o en DSD/DoP.
// ═══════════════════════════════════════════════════════════════════════

#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>

namespace hifi::audio {

enum class EqFilterType : uint8_t {
    PEAK       = 0,
    LOW_SHELF  = 1,
    HIGH_SHELF = 2,
    LOW_PASS   = 3,
    HIGH_PASS  = 4
};

struct EqBandConfig {
    bool         enabled = true;
    EqFilterType type    = EqFilterType::PEAK;
    double       freq_hz = 1000.0;
    double       gain_db = 0.0;
    double       q       = 1.414;
};

class ParametricEq64 {
public:
    static constexpr size_t kNumBands    = 10;
    static constexpr size_t kMaxChannels = 8;

    ParametricEq64();

    /** Actualiza el sample rate y recalcula coeficientes de todas las bandas. */
    void set_sample_rate(uint32_t sample_rate_hz) noexcept;

    /** Limpia los integradores de estado (ic1eq, ic2eq) para evitar clicks al iniciar/seek. */
    void reset_states() noexcept;

    /**
     * Configura el EQ completo de forma lock-free (llamado desde UI/JNI).
     */
    void configure(
        bool enabled,
        double preamp_db,
        const std::array<EqBandConfig, kNumBands>& bands
    ) noexcept;

    /** Aísla una banda (0..9) en modo bandpass 0 dB constante, o -1 para volver a normal. */
    void set_solo_band(int band_index) noexcept;

    [[nodiscard]] int solo_band() const noexcept {
        return solo_band_.load(std::memory_order_acquire);
    }

    [[nodiscard]] bool is_enabled() const noexcept {
        return enabled_.load(std::memory_order_acquire) || solo_active_.load(std::memory_order_acquire);
    }

    /**
     * Procesa un bloque de muestras PCM de entrada (16/24/32-bit LE interleaved)
     * en 64-bit double y escribe muestras `int32_t` MSB-aligned en `dst_s32`.
     */
    void process_to_s32(
        const uint8_t* src_pcm_le,
        int32_t* dst_s32,
        size_t frame_count,
        uint8_t channels,
        uint8_t src_bytes_per_sample
    ) noexcept;

    /**
     * Procesa in-place un bloque de muestras PCM float32 interleaved en
     * 64-bit double (para la ruta nativa AAudio/AudioTrack en Android).
     */
    void process_float(
        float* interleaved_pcm,
        size_t frame_count,
        uint8_t channels
    ) noexcept;

private:
    struct SvfCoeffs {
        double a1 = 0.0;
        double a2 = 0.0;
        double a3 = 0.0;
        double m0 = 1.0;
        double m1 = 0.0;
        double m2 = 0.0;
        bool   active = false;
    };

    struct ConfigSlot {
        uint32_t sample_rate = 48000;
        double   preamp_lin  = 1.0;
        double   ramp_alpha  = 0.00138;
        size_t   active_count = 0;
        std::array<uint8_t, kNumBands>   active_band_idx{};
        std::array<SvfCoeffs, kNumBands> active_coeffs{};
    };

    struct SvfState {
        double ic1eq = 0.0;
        double ic2eq = 0.0;
    };

    static SvfCoeffs compute_svf_coeffs(
        const EqBandConfig& cfg,
        double sample_rate
    ) noexcept;

    static double compute_ramp_alpha(uint32_t sample_rate_hz) noexcept;

    void publish_slot(uint32_t sample_rate_hz, double preamp_lin) noexcept;
    const ConfigSlot& acquire_slot() noexcept;

    static constexpr uint8_t kTripleDirtyBit = 0x80u;
    static constexpr uint8_t kTripleSlotMask = 0x03u;

    std::atomic<bool>     enabled_{false};
    std::atomic<bool>     solo_active_{false};
    std::atomic<int>      solo_band_{-1};
    std::atomic<uint8_t>  exchange_slot_{2};
    std::atomic<uint64_t> reset_gen_{0};

    // Estado del hilo escritor (UI / JNI)
    uint8_t  writer_slot_        = 0;
    uint32_t writer_sample_rate_ = 48000;
    double   writer_preamp_db_   = 0.0;
    double   writer_preamp_lin_  = 1.0;
    int      writer_solo_band_   = -1;
    std::array<EqBandConfig, kNumBands> writer_bands_{};

    // Triple buffer lock-free de coeficientes (sin mutex / wait-free SPSC)
    std::array<ConfigSlot, 3> slots_{};

    // Estado exclusivo del hilo de audio RT
    uint8_t  reader_slot_    = 1;
    uint64_t seen_reset_gen_ = 0;
    double   preamp_current_ = 1.0;
    std::array<std::array<SvfState, kMaxChannels>, kNumBands> states_{};
};

} // namespace hifi::audio
