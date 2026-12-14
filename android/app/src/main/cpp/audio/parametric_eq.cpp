// ═══════════════════════════════════════════════════════════════════════
// parametric_eq.cpp — Implementación Biquad 64-bit RBJ
// ═══════════════════════════════════════════════════════════════════════

#include "parametric_eq.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace hifi::audio {

namespace {

constexpr double kTwoPi = 6.2831853071795864769252867665590;

inline double read_sample_normalized(const uint8_t* s, uint8_t bytes_per_sample) noexcept {
    constexpr double kInvS32 = 1.0 / 2147483648.0;
    int32_t v = 0;
    if (bytes_per_sample == 2) {
        const auto s16 = static_cast<int16_t>(
            static_cast<uint16_t>(s[0]) | (static_cast<uint16_t>(s[1]) << 8));
        v = static_cast<int32_t>(s16) << 16;
    } else if (bytes_per_sample == 3) {
        const uint32_t u = (static_cast<uint32_t>(s[0]) << 8)  |
                           (static_cast<uint32_t>(s[1]) << 16) |
                           (static_cast<uint32_t>(s[2]) << 24);
        v = static_cast<int32_t>(u);
    } else {
        std::memcpy(&v, s, 4);
    }
    return static_cast<double>(v) * kInvS32;
}

inline int32_t clamp_double_to_s32(double x) noexcept {
    constexpr double kScale = 2147483647.0;
    const double scaled = x * kScale;
    if (scaled >= 2147483647.0) return INT32_MAX;
    if (scaled <= -2147483648.0) return INT32_MIN;
    return static_cast<int32_t>(std::llround(scaled));
}

} // anonymous namespace

ParametricEq64::ParametricEq64() {
    static constexpr double kDefaultFreqs[kNumBands] = {
        31.5, 63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0
    };
    for (size_t i = 0; i < kNumBands; ++i) {
        bands_[i].enabled = true;
        bands_[i].type    = (i == 0) ? EqFilterType::LOW_SHELF
                          : (i == kNumBands - 1) ? EqFilterType::HIGH_SHELF
                          : EqFilterType::PEAK;
        bands_[i].freq_hz = kDefaultFreqs[i];
        bands_[i].gain_db = 0.0;
        bands_[i].q       = (bands_[i].type == EqFilterType::PEAK) ? 1.414 : 0.707;
    }
    recompute_all_coeffs();
}

void ParametricEq64::set_sample_rate(uint32_t sample_rate_hz) {
    std::lock_guard<std::mutex> lock(config_mutex_);
    if (sample_rate_hz == 0) return;
    sample_rate_ = sample_rate_hz;
    recompute_all_coeffs();
    reset_states();
}

void ParametricEq64::reset_states() noexcept {
    for (auto& band_states : states_) {
        for (auto& st : band_states) {
            st.z1 = 0.0;
            st.z2 = 0.0;
        }
    }
}

void ParametricEq64::configure(
    bool enabled,
    double preamp_db,
    const std::array<EqBandConfig, kNumBands>& bands)
{
    std::lock_guard<std::mutex> lock(config_mutex_);
    enabled_.store(enabled, std::memory_order_release);
    preamp_db_  = std::clamp(preamp_db, -24.0, 12.0);
    preamp_lin_ = std::pow(10.0, preamp_db_ / 20.0);
    bands_      = bands;
    recompute_all_coeffs();
}

ParametricEq64::BiquadCoeffs ParametricEq64::compute_rbj_coeffs(
    const EqBandConfig& cfg,
    double sample_rate) noexcept
{
    BiquadCoeffs out{};
    if (!cfg.enabled || sample_rate <= 0.0) {
        return out;
    }

    // Evitar procesamiento innecesario para bandas planas en Peak / Shelf
    if ((cfg.type == EqFilterType::PEAK ||
         cfg.type == EqFilterType::LOW_SHELF ||
         cfg.type == EqFilterType::HIGH_SHELF) &&
        std::abs(cfg.gain_db) < 0.02)
    {
        return out;
    }

    const double nyquist = sample_rate * 0.49;
    const double f0 = std::clamp(cfg.freq_hz, 10.0, nyquist);
    const double q  = std::clamp(cfg.q, 0.1, 20.0);
    const double gain_db = std::clamp(cfg.gain_db, -24.0, 24.0);

    const double w0    = (kTwoPi * f0) / sample_rate;
    const double cosw0 = std::cos(w0);
    const double sinw0 = std::sin(w0);
    const double alpha = sinw0 / (2.0 * q);
    const double A     = std::pow(10.0, gain_db / 40.0);

    double b0 = 1.0, b1 = 0.0, b2 = 0.0;
    double a0 = 1.0, a1 = 0.0, a2 = 0.0;

    switch (cfg.type) {
        case EqFilterType::PEAK: {
            b0 = 1.0 + alpha * A;
            b1 = -2.0 * cosw0;
            b2 = 1.0 - alpha * A;
            a0 = 1.0 + alpha / A;
            a1 = -2.0 * cosw0;
            a2 = 1.0 - alpha / A;
            break;
        }
        case EqFilterType::LOW_SHELF: {
            const double two_sqrt_a_alpha = 2.0 * std::sqrt(A) * alpha;
            b0 =      A * ((A + 1.0) - (A - 1.0) * cosw0 + two_sqrt_a_alpha);
            b1 =  2.0 * A * ((A - 1.0) - (A + 1.0) * cosw0);
            b2 =      A * ((A + 1.0) - (A - 1.0) * cosw0 - two_sqrt_a_alpha);
            a0 =           (A + 1.0) + (A - 1.0) * cosw0 + two_sqrt_a_alpha;
            a1 =     -2.0 * ((A - 1.0) + (A + 1.0) * cosw0);
            a2 =           (A + 1.0) + (A - 1.0) * cosw0 - two_sqrt_a_alpha;
            break;
        }
        case EqFilterType::HIGH_SHELF: {
            const double two_sqrt_a_alpha = 2.0 * std::sqrt(A) * alpha;
            b0 =      A * ((A + 1.0) + (A - 1.0) * cosw0 + two_sqrt_a_alpha);
            b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosw0);
            b2 =      A * ((A + 1.0) + (A - 1.0) * cosw0 - two_sqrt_a_alpha);
            a0 =           (A + 1.0) - (A - 1.0) * cosw0 + two_sqrt_a_alpha;
            a1 =      2.0 * ((A - 1.0) - (A + 1.0) * cosw0);
            a2 =           (A + 1.0) - (A - 1.0) * cosw0 - two_sqrt_a_alpha;
            break;
        }
        case EqFilterType::LOW_PASS: {
            b0 = (1.0 - cosw0) * 0.5;
            b1 =  1.0 - cosw0;
            b2 = (1.0 - cosw0) * 0.5;
            a0 =  1.0 + alpha;
            a1 = -2.0 * cosw0;
            a2 =  1.0 - alpha;
            break;
        }
        case EqFilterType::HIGH_PASS: {
            b0 =  (1.0 + cosw0) * 0.5;
            b1 = -(1.0 + cosw0);
            b2 =  (1.0 + cosw0) * 0.5;
            a0 =   1.0 + alpha;
            a1 =  -2.0 * cosw0;
            a2 =   1.0 - alpha;
            break;
        }
    }

    if (std::abs(a0) < 1e-18) return out;
    const double inv_a0 = 1.0 / a0;
    out.b0     = b0 * inv_a0;
    out.b1     = b1 * inv_a0;
    out.b2     = b2 * inv_a0;
    out.a1     = a1 * inv_a0;
    out.a2     = a2 * inv_a0;
    out.active = true;
    return out;
}

void ParametricEq64::recompute_all_coeffs() {
    const double sr = static_cast<double>(sample_rate_);
    for (size_t i = 0; i < kNumBands; ++i) {
        coeffs_[i] = compute_rbj_coeffs(bands_[i], sr);
    }
}

void ParametricEq64::process_to_s32(
    const uint8_t* src_pcm_le,
    int32_t* dst_s32,
    size_t frame_count,
    uint8_t channels,
    uint8_t src_bytes_per_sample)
{
    std::lock_guard<std::mutex> lock(config_mutex_);

    const uint8_t ch_clamped = std::min<uint8_t>(channels, static_cast<uint8_t>(kMaxChannels));
    const double preamp = preamp_lin_;

    for (size_t f = 0; f < frame_count; ++f) {
        for (uint8_t ch = 0; ch < ch_clamped; ++ch) {
            const uint8_t* s = src_pcm_le + ((f * ch_clamped + ch) * src_bytes_per_sample);
            double x = read_sample_normalized(s, src_bytes_per_sample) * preamp;

            for (size_t b = 0; b < kNumBands; ++b) {
                const auto& c = coeffs_[b];
                if (!c.active) continue;

                auto& st = states_[b][ch];
                // Transposed Direct Form II en 64-bit double (mínimo ruido de redondeo)
                const double y = c.b0 * x + st.z1;
                st.z1          = c.b1 * x - c.a1 * y + st.z2;
                st.z2          = c.b2 * x - c.a2 * y;
                x = y;
            }

            dst_s32[f * ch_clamped + ch] = clamp_double_to_s32(x);
        }
    }
}

} // namespace hifi::audio
