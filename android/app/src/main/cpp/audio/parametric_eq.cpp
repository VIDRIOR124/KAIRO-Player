// ═══════════════════════════════════════════════════════════════════════
// parametric_eq.cpp — Implementación Cytomic Trapezoidal ZDF SVF 64-bit
// ═══════════════════════════════════════════════════════════════════════

#include "parametric_eq.h"

#include <algorithm>
#include <cmath>
#include <cstring>

#if defined(__x86_64__) || defined(_M_X64) || defined(__SSE__)
#include <xmmintrin.h>
#endif
#if defined(__aarch64__)
#include <arm_neon.h>
#endif

namespace hifi::audio {

namespace {

constexpr double kPi           = 3.1415926535897932384626433832795;
constexpr double kTruePeakCeil = 0.99426007; // -0.05 dBFS

struct ScopedFtzDaz {
#if defined(__x86_64__) || defined(_M_X64) || defined(__SSE__)
    unsigned int saved_csr;
    bool changed = false;
    ScopedFtzDaz() noexcept : saved_csr(_mm_getcsr()) {
        if ((saved_csr & 0x8040u) != 0x8040u) {
            _mm_setcsr(saved_csr | 0x8040u); // FTZ (bit 15) + DAZ (bit 6)
            changed = true;
        }
    }
    ~ScopedFtzDaz() noexcept {
        if (changed) {
            _mm_setcsr(saved_csr);
        }
    }
#elif defined(__aarch64__)
    uint64_t saved_fpcr = 0;
    bool changed = false;
    ScopedFtzDaz() noexcept {
        __asm__ __volatile__("mrs %0, fpcr" : "=r"(saved_fpcr));
        constexpr uint64_t kFzBit = (1ULL << 24);
        if ((saved_fpcr & kFzBit) == 0) {
            __asm__ __volatile__("msr fpcr, %0" : : "r"(saved_fpcr | kFzBit));
            changed = true;
        }
    }
    ~ScopedFtzDaz() noexcept {
        if (changed) {
            __asm__ __volatile__("msr fpcr, %0" : : "r"(saved_fpcr));
        }
    }
#else
    ScopedFtzDaz() noexcept = default;
    ~ScopedFtzDaz() noexcept = default;
#endif
    ScopedFtzDaz(const ScopedFtzDaz&) = delete;
    ScopedFtzDaz& operator=(const ScopedFtzDaz&) = delete;
};

inline double soft_limit_peak(double x) noexcept {
    if (!std::isfinite(x)) return 0.0;
    const double ax = std::abs(x);
    if (ax <= 0.96) return x;
    // Soft knee tanh hacia el techo de -0.05 dBFS
    constexpr double kKnee = 0.96;
    constexpr double kHead = kTruePeakCeil - kKnee;
    const double excess = (ax - kKnee) / kHead;
    const double limited = kKnee + kHead * std::tanh(excess);
    return (x < 0.0) ? -limited : limited;
}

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
    const double scaled = soft_limit_peak(x) * kScale;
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
        writer_bands_[i].enabled = true;
        writer_bands_[i].type    = (i == 0) ? EqFilterType::LOW_SHELF
                                 : (i == kNumBands - 1) ? EqFilterType::HIGH_SHELF
                                 : EqFilterType::PEAK;
        writer_bands_[i].freq_hz = kDefaultFreqs[i];
        writer_bands_[i].gain_db = 0.0;
        writer_bands_[i].q       = (writer_bands_[i].type == EqFilterType::PEAK) ? 1.414 : 0.707;
    }
    publish_slot(writer_sample_rate_, writer_preamp_lin_);
}

double ParametricEq64::compute_ramp_alpha(uint32_t sample_rate_hz) noexcept {
    const double sr = std::max<double>(8000.0, static_cast<double>(sample_rate_hz));
    // Rampa de suavizado de ~15 ms para evitar clicks en cambios de preamp/EQ
    return 1.0 - std::exp(-1.0 / (0.015 * sr));
}

void ParametricEq64::set_sample_rate(uint32_t sample_rate_hz) noexcept {
    if (sample_rate_hz == 0) return;
    writer_sample_rate_ = sample_rate_hz;
    publish_slot(writer_sample_rate_, writer_preamp_lin_);
    reset_states();
}

void ParametricEq64::reset_states() noexcept {
    reset_gen_.fetch_add(1, std::memory_order_release);
}

void ParametricEq64::configure(
    bool enabled,
    double preamp_db,
    const std::array<EqBandConfig, kNumBands>& bands) noexcept
{
    writer_preamp_db_  = std::clamp(preamp_db, -24.0, 12.0);
    writer_preamp_lin_ = std::pow(10.0, writer_preamp_db_ / 20.0);
    writer_bands_      = bands;
    publish_slot(writer_sample_rate_, writer_preamp_lin_);
    enabled_.store(enabled, std::memory_order_release);
}

void ParametricEq64::set_solo_band(int band_index) noexcept {
    const int clean = (band_index >= 0 && band_index < static_cast<int>(kNumBands)) ? band_index : -1;
    writer_solo_band_ = clean;
    publish_slot(writer_sample_rate_, clean >= 0 ? 1.0 : writer_preamp_lin_);
    solo_band_.store(clean, std::memory_order_release);
    solo_active_.store(clean >= 0, std::memory_order_release);
    reset_states();
}

ParametricEq64::SvfCoeffs ParametricEq64::compute_svf_coeffs(
    const EqBandConfig& cfg,
    double sample_rate) noexcept
{
    SvfCoeffs out{};
    if (!cfg.enabled || sample_rate <= 0.0) {
        return out;
    }

    if ((cfg.type == EqFilterType::PEAK ||
         cfg.type == EqFilterType::LOW_SHELF ||
         cfg.type == EqFilterType::HIGH_SHELF) &&
        std::abs(cfg.gain_db) < 0.02)
    {
        return out;
    }

    const double nyquist = sample_rate * 0.49;
    const double f0      = std::clamp(cfg.freq_hz, 10.0, nyquist);
    const double q       = std::clamp(cfg.q, 0.1, 20.0);
    const double gain_db = std::clamp(cfg.gain_db, -24.0, 24.0);
    const double A       = std::pow(10.0, gain_db / 40.0);
    const double w       = std::clamp((kPi * f0) / sample_rate, 1e-6, kPi * 0.49);

    double g = std::tan(w);
    double k = 1.0 / q;
    double m0 = 1.0, m1 = 0.0, m2 = 0.0;

    switch (cfg.type) {
        case EqFilterType::PEAK:
            k  = 1.0 / (q * A);
            m0 = 1.0;
            m1 = k * (A * A - 1.0);
            m2 = 0.0;
            break;
        case EqFilterType::LOW_SHELF:
            g  = g / std::sqrt(A);
            k  = 1.0 / q;
            m0 = 1.0;
            m1 = k * (A - 1.0);
            m2 = A * A - 1.0;
            break;
        case EqFilterType::HIGH_SHELF:
            g  = g * std::sqrt(A);
            k  = 1.0 / q;
            m0 = A * A;
            m1 = k * (1.0 - A) * A;
            m2 = 1.0 - A * A;
            break;
        case EqFilterType::LOW_PASS:
            k  = 1.0 / q;
            m0 = 0.0;
            m1 = 0.0;
            m2 = 1.0;
            break;
        case EqFilterType::HIGH_PASS:
            k  = 1.0 / q;
            m0 = 1.0;
            m1 = -k;
            m2 = -1.0;
            break;
    }

    const double denom = 1.0 + g * (g + k);
    if (!std::isfinite(denom) || denom < 1e-18) return out;

    const double a1 = 1.0 / denom;
    const double a2 = g * a1;
    const double a3 = g * a2;

    if (!std::isfinite(a1) || !std::isfinite(a2) || !std::isfinite(a3)) return out;

    out.a1     = a1;
    out.a2     = a2;
    out.a3     = a3;
    out.m0     = m0;
    out.m1     = m1;
    out.m2     = m2;
    out.active = true;
    return out;
}

void ParametricEq64::publish_slot(uint32_t sample_rate_hz, double preamp_lin) noexcept {
    auto& slot = slots_[writer_slot_];
    slot.sample_rate  = sample_rate_hz;
    slot.preamp_lin   = preamp_lin;
    slot.ramp_alpha   = compute_ramp_alpha(sample_rate_hz);
    slot.active_count = 0;
    const double sr   = static_cast<double>(sample_rate_hz);
    if (writer_solo_band_ >= 0 && writer_solo_band_ < static_cast<int>(kNumBands) && sr > 0.0) {
        const auto& cfg = writer_bands_[static_cast<size_t>(writer_solo_band_)];
        const double nyquist = sr * 0.49;
        const double f0 = std::clamp(cfg.freq_hz, 20.0, nyquist);
        const double q  = std::clamp(cfg.q, 0.35, 16.0);
        const double w  = std::clamp((kPi * f0) / sr, 1e-6, kPi * 0.49);
        const double g  = std::tan(w);
        const double k  = 1.0 / q;
        const double denom = 1.0 + g * (g + k);
        if (std::isfinite(denom) && denom >= 1e-18) {
            SvfCoeffs c{};
            c.a1 = 1.0 / denom;
            c.a2 = g * c.a1;
            c.a3 = g * c.a2;
            c.m0 = 0.0;
            c.m1 = k;
            c.m2 = 0.0;
            c.active = true;
            slot.active_band_idx[0] = static_cast<uint8_t>(writer_solo_band_);
            slot.active_coeffs[0]   = c;
            slot.active_count       = 1;
        }
    } else {
        for (size_t i = 0; i < kNumBands; ++i) {
            const SvfCoeffs c = compute_svf_coeffs(writer_bands_[i], sr);
            if (c.active) {
                slot.active_band_idx[slot.active_count] = static_cast<uint8_t>(i);
                slot.active_coeffs[slot.active_count]   = c;
                ++slot.active_count;
            }
        }
    }
    const uint8_t prev = exchange_slot_.exchange(
        static_cast<uint8_t>(writer_slot_ | kTripleDirtyBit),
        std::memory_order_acq_rel);
    writer_slot_ = static_cast<uint8_t>(prev & kTripleSlotMask);
}

const ParametricEq64::ConfigSlot& ParametricEq64::acquire_slot() noexcept {
    const uint8_t cur = exchange_slot_.load(std::memory_order_acquire);
    if ((cur & kTripleDirtyBit) != 0) {
        const uint8_t swapped = exchange_slot_.exchange(reader_slot_, std::memory_order_acq_rel);
        reader_slot_ = static_cast<uint8_t>(swapped & kTripleSlotMask);
    }
    return slots_[reader_slot_];
}

void ParametricEq64::process_to_s32(
    const uint8_t* src_pcm_le,
    int32_t* dst_s32,
    size_t frame_count,
    uint8_t channels,
    uint8_t src_bytes_per_sample) noexcept
{
    ScopedFtzDaz ftz_guard;

    const uint64_t rgen = reset_gen_.load(std::memory_order_acquire);
    if (rgen != seen_reset_gen_) {
        seen_reset_gen_ = rgen;
        for (auto& band_states : states_) {
            for (auto& st : band_states) {
                st.ic1eq = 0.0;
                st.ic2eq = 0.0;
            }
        }
    }

    const auto& slot         = acquire_slot();
    const uint8_t ch_clamped = std::min<uint8_t>(channels, static_cast<uint8_t>(kMaxChannels));
    const double target_preamp = slot.preamp_lin;
    const double alpha         = slot.ramp_alpha;
    const size_t active_count  = slot.active_count;

    size_t f = 0;
    // Tramo 1: rampa de suavizado de preamp (solo mientras difiere del objetivo)
    while (f < frame_count && preamp_current_ != target_preamp) {
        preamp_current_ += alpha * (target_preamp - preamp_current_);
        if (std::abs(target_preamp - preamp_current_) < 1e-6) {
            preamp_current_ = target_preamp;
        }
        const double preamp = preamp_current_;

        for (uint8_t ch = 0; ch < ch_clamped; ++ch) {
            const uint8_t* s = src_pcm_le + ((f * ch_clamped + ch) * src_bytes_per_sample);
            double x = read_sample_normalized(s, src_bytes_per_sample) * preamp;

            for (size_t i = 0; i < active_count; ++i) {
                const auto& c = slot.active_coeffs[i];
                auto& st = states_[slot.active_band_idx[i]][ch];
                const double v3 = x - st.ic2eq;
                const double v1 = c.a1 * st.ic1eq + c.a2 * v3;
                const double v2 = st.ic2eq + c.a2 * st.ic1eq + c.a3 * v3;
                st.ic1eq = 2.0 * v1 - st.ic1eq;
                st.ic2eq = 2.0 * v2 - st.ic2eq;
                x = c.m0 * x + c.m1 * v1 + c.m2 * v2;
            }

            dst_s32[f * ch_clamped + ch] = clamp_double_to_s32(x);
        }
        ++f;
    }

    // Tramo 2: estado estacionario sin rama por muestra (NEON float64x2_t para estéreo en AArch64)
#if defined(__aarch64__)
    if (ch_clamped == 2 && f < frame_count) {
        const float64x2_t v_preamp = vdupq_n_f64(preamp_current_);
        const float64x2_t v_two    = vdupq_n_f64(2.0);
        for (; f < frame_count; ++f) {
            const uint8_t* s0 = src_pcm_le + ((f * 2) * src_bytes_per_sample);
            const uint8_t* s1 = s0 + src_bytes_per_sample;
            const double in_lr[2] = {
                read_sample_normalized(s0, src_bytes_per_sample),
                read_sample_normalized(s1, src_bytes_per_sample)
            };
            float64x2_t vx = vmulq_f64(vld1q_f64(in_lr), v_preamp);

            for (size_t i = 0; i < active_count; ++i) {
                const auto& c = slot.active_coeffs[i];
                const size_t b = slot.active_band_idx[i];
                double ic1_arr[2] = { states_[b][0].ic1eq, states_[b][1].ic1eq };
                double ic2_arr[2] = { states_[b][0].ic2eq, states_[b][1].ic2eq };
                const float64x2_t vic1 = vld1q_f64(ic1_arr);
                const float64x2_t vic2 = vld1q_f64(ic2_arr);
                const float64x2_t v3 = vsubq_f64(vx, vic2);
                const float64x2_t v1 = vfmaq_f64(vmulq_f64(vdupq_n_f64(c.a1), vic1), vdupq_n_f64(c.a2), v3);
                const float64x2_t v2 = vfmaq_f64(vfmaq_f64(vic2, vdupq_n_f64(c.a2), vic1), vdupq_n_f64(c.a3), v3);
                vst1q_f64(ic1_arr, vsubq_f64(vmulq_f64(v_two, v1), vic1));
                vst1q_f64(ic2_arr, vsubq_f64(vmulq_f64(v_two, v2), vic2));
                states_[b][0].ic1eq = ic1_arr[0];
                states_[b][1].ic1eq = ic1_arr[1];
                states_[b][0].ic2eq = ic2_arr[0];
                states_[b][1].ic2eq = ic2_arr[1];
                vx = vfmaq_f64(vfmaq_f64(vmulq_f64(vdupq_n_f64(c.m0), vx), vdupq_n_f64(c.m1), v1), vdupq_n_f64(c.m2), v2);
            }

            double out_lr[2];
            vst1q_f64(out_lr, vx);
            dst_s32[f * 2]     = clamp_double_to_s32(out_lr[0]);
            dst_s32[f * 2 + 1] = clamp_double_to_s32(out_lr[1]);
        }
    }
#endif
    const double preamp_steady = preamp_current_;
    for (; f < frame_count; ++f) {
        for (uint8_t ch = 0; ch < ch_clamped; ++ch) {
            const uint8_t* s = src_pcm_le + ((f * ch_clamped + ch) * src_bytes_per_sample);
            double x = read_sample_normalized(s, src_bytes_per_sample) * preamp_steady;

            for (size_t i = 0; i < active_count; ++i) {
                const auto& c = slot.active_coeffs[i];
                auto& st = states_[slot.active_band_idx[i]][ch];
                const double v3 = x - st.ic2eq;
                const double v1 = c.a1 * st.ic1eq + c.a2 * v3;
                const double v2 = st.ic2eq + c.a2 * st.ic1eq + c.a3 * v3;
                st.ic1eq = 2.0 * v1 - st.ic1eq;
                st.ic2eq = 2.0 * v2 - st.ic2eq;
                x = c.m0 * x + c.m1 * v1 + c.m2 * v2;
            }

            dst_s32[f * ch_clamped + ch] = clamp_double_to_s32(x);
        }
    }

    for (size_t i = 0; i < active_count; ++i) {
        const size_t b = slot.active_band_idx[i];
        for (uint8_t ch = 0; ch < ch_clamped; ++ch) {
            auto& st = states_[b][ch];
            if (!std::isfinite(st.ic1eq) || !std::isfinite(st.ic2eq)) {
                st.ic1eq = 0.0;
                st.ic2eq = 0.0;
            }
        }
    }
}

void ParametricEq64::process_float(
    float* interleaved_pcm,
    size_t frame_count,
    uint8_t channels) noexcept
{
    if (!interleaved_pcm || frame_count == 0 || channels == 0) return;
    if (!is_enabled()) return;

    ScopedFtzDaz ftz_guard;

    const uint64_t rgen = reset_gen_.load(std::memory_order_acquire);
    if (rgen != seen_reset_gen_) {
        seen_reset_gen_ = rgen;
        for (auto& band_states : states_) {
            for (auto& st : band_states) {
                st.ic1eq = 0.0;
                st.ic2eq = 0.0;
            }
        }
    }

    const auto& slot         = acquire_slot();
    const uint8_t ch_clamped = std::min<uint8_t>(channels, static_cast<uint8_t>(kMaxChannels));
    const double target_preamp = slot.preamp_lin;
    const double alpha         = slot.ramp_alpha;
    const size_t active_count  = slot.active_count;

    size_t f = 0;
    // Tramo 1: rampa de suavizado de preamp
    while (f < frame_count && preamp_current_ != target_preamp) {
        preamp_current_ += alpha * (target_preamp - preamp_current_);
        if (std::abs(target_preamp - preamp_current_) < 1e-6) {
            preamp_current_ = target_preamp;
        }
        const double preamp = preamp_current_;

        for (uint8_t ch = 0; ch < ch_clamped; ++ch) {
            const size_t idx = f * channels + ch;
            double x = static_cast<double>(interleaved_pcm[idx]) * preamp;

            for (size_t i = 0; i < active_count; ++i) {
                const auto& c = slot.active_coeffs[i];
                auto& st = states_[slot.active_band_idx[i]][ch];
                const double v3 = x - st.ic2eq;
                const double v1 = c.a1 * st.ic1eq + c.a2 * v3;
                const double v2 = st.ic2eq + c.a2 * st.ic1eq + c.a3 * v3;
                st.ic1eq = 2.0 * v1 - st.ic1eq;
                st.ic2eq = 2.0 * v2 - st.ic2eq;
                x = c.m0 * x + c.m1 * v1 + c.m2 * v2;
            }

            interleaved_pcm[idx] = static_cast<float>(soft_limit_peak(x));
        }
        ++f;
    }

    // Tramo 2: estado estacionario sin rama por muestra (NEON float64x2_t para estéreo en AArch64)
#if defined(__aarch64__)
    if (ch_clamped == 2 && channels == 2 && f < frame_count) {
        const float64x2_t v_preamp = vdupq_n_f64(preamp_current_);
        const float64x2_t v_two    = vdupq_n_f64(2.0);
        for (; f < frame_count; ++f) {
            const size_t base = f * 2;
            const double in_lr[2] = {
                static_cast<double>(interleaved_pcm[base]),
                static_cast<double>(interleaved_pcm[base + 1])
            };
            float64x2_t vx = vmulq_f64(vld1q_f64(in_lr), v_preamp);

            for (size_t i = 0; i < active_count; ++i) {
                const auto& c = slot.active_coeffs[i];
                const size_t b = slot.active_band_idx[i];
                double ic1_arr[2] = { states_[b][0].ic1eq, states_[b][1].ic1eq };
                double ic2_arr[2] = { states_[b][0].ic2eq, states_[b][1].ic2eq };
                const float64x2_t vic1 = vld1q_f64(ic1_arr);
                const float64x2_t vic2 = vld1q_f64(ic2_arr);
                const float64x2_t v3 = vsubq_f64(vx, vic2);
                const float64x2_t v1 = vfmaq_f64(vmulq_f64(vdupq_n_f64(c.a1), vic1), vdupq_n_f64(c.a2), v3);
                const float64x2_t v2 = vfmaq_f64(vfmaq_f64(vic2, vdupq_n_f64(c.a2), vic1), vdupq_n_f64(c.a3), v3);
                vst1q_f64(ic1_arr, vsubq_f64(vmulq_f64(v_two, v1), vic1));
                vst1q_f64(ic2_arr, vsubq_f64(vmulq_f64(v_two, v2), vic2));
                states_[b][0].ic1eq = ic1_arr[0];
                states_[b][1].ic1eq = ic1_arr[1];
                states_[b][0].ic2eq = ic2_arr[0];
                states_[b][1].ic2eq = ic2_arr[1];
                vx = vfmaq_f64(vfmaq_f64(vmulq_f64(vdupq_n_f64(c.m0), vx), vdupq_n_f64(c.m1), v1), vdupq_n_f64(c.m2), v2);
            }

            double out_lr[2];
            vst1q_f64(out_lr, vx);
            interleaved_pcm[base]     = static_cast<float>(soft_limit_peak(out_lr[0]));
            interleaved_pcm[base + 1] = static_cast<float>(soft_limit_peak(out_lr[1]));
        }
    }
#endif
    const double preamp_steady = preamp_current_;
    for (; f < frame_count; ++f) {
        for (uint8_t ch = 0; ch < ch_clamped; ++ch) {
            const size_t idx = f * channels + ch;
            double x = static_cast<double>(interleaved_pcm[idx]) * preamp_steady;

            for (size_t i = 0; i < active_count; ++i) {
                const auto& c = slot.active_coeffs[i];
                auto& st = states_[slot.active_band_idx[i]][ch];
                const double v3 = x - st.ic2eq;
                const double v1 = c.a1 * st.ic1eq + c.a2 * v3;
                const double v2 = st.ic2eq + c.a2 * st.ic1eq + c.a3 * v3;
                st.ic1eq = 2.0 * v1 - st.ic1eq;
                st.ic2eq = 2.0 * v2 - st.ic2eq;
                x = c.m0 * x + c.m1 * v1 + c.m2 * v2;
            }

            interleaved_pcm[idx] = static_cast<float>(soft_limit_peak(x));
        }
    }

    for (size_t i = 0; i < active_count; ++i) {
        const size_t b = slot.active_band_idx[i];
        for (uint8_t ch = 0; ch < ch_clamped; ++ch) {
            auto& st = states_[b][ch];
            if (!std::isfinite(st.ic1eq) || !std::isfinite(st.ic2eq)) {
                st.ic1eq = 0.0;
                st.ic2eq = 0.0;
            }
        }
    }
}

} // namespace hifi::audio
