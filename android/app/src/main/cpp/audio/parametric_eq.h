#pragma once
// ═══════════════════════════════════════════════════════════════════════
// parametric_eq.h — Ecualizador Paramétrico 64-bit (double) tipo Neutron
// ═══════════════════════════════════════════════════════════════════════
//
// Procesamiento interno en doble precisión IEEE-754 (64 bits) con
// topología Biquad Transposed Direct Form II (RBJ Audio EQ Cookbook):
//  - 10 bandas paramétricas independientes (Peak, LowShelf, HighShelf,
//    LowPass, HighPass).
//  - Preamp global anti-clipping + saturación limpia sin wrap-around.
//  - Bypass total (zero-overhead) cuando está desactivado o en DSD/DoP.
// ═══════════════════════════════════════════════════════════════════════

#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <mutex>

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
    void set_sample_rate(uint32_t sample_rate_hz);

    /** Limpia las líneas de retardo (z1, z2) para evitar clicks al iniciar/seek. */
    void reset_states() noexcept;

    /**
     * Configura el EQ completo de forma thread-safe (llamado desde UI/JNI).
     */
    void configure(
        bool enabled,
        double preamp_db,
        const std::array<EqBandConfig, kNumBands>& bands
    );

    [[nodiscard]] bool is_enabled() const noexcept {
        return enabled_.load(std::memory_order_acquire);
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
    );

private:
    struct BiquadCoeffs {
        double b0 = 1.0;
        double b1 = 0.0;
        double b2 = 0.0;
        double a1 = 0.0;
        double a2 = 0.0;
        bool   active = false;
    };

    struct BiquadState {
        double z1 = 0.0;
        double z2 = 0.0;
    };

    static BiquadCoeffs compute_rbj_coeffs(
        const EqBandConfig& cfg,
        double sample_rate
    ) noexcept;

    void recompute_all_coeffs();

    std::atomic<bool> enabled_{false};
    std::mutex config_mutex_;

    uint32_t sample_rate_ = 48000;
    double   preamp_db_   = 0.0;
    double   preamp_lin_  = 1.0;

    std::array<EqBandConfig, kNumBands> bands_{};
    std::array<BiquadCoeffs, kNumBands> coeffs_{};
    std::array<std::array<BiquadState, kMaxChannels>, kNumBands> states_{};
};

} // namespace hifi::audio
