// ═══════════════════════════════════════════════════════════════════════
// audio_engine.cpp — Implementación del Motor Bit-Perfect UAC2
// ═══════════════════════════════════════════════════════════════════════

#include "audio_engine.h"
#include "logging.h"
#include "usb/usb_types.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <sstream>

namespace hifi::audio {

namespace {
constexpr size_t kPackChunkFrames = 2048;
constexpr double kTwoPi = 6.283185307179586476925286766559;
} // anonymous namespace

std::string EngineStats::to_json() const {
    std::ostringstream js;
    js << "{\n";
    js << "  \"running\": " << (running ? "true" : "false") << ",\n";
    js << "  \"testToneActive\": " << (test_tone_active ? "true" : "false") << ",\n";
    js << "  \"isDop\": " << (is_dop ? "true" : "false") << ",\n";
    js << "  \"isDsdRaw\": " << (is_dsd_raw ? "true" : "false") << ",\n";
    js << "  \"targetSampleRate\": " << target_sample_rate << ",\n";
    js << "  \"feedbackRateHz\": " << feedback_rate_hz << ",\n";
    js << "  \"sourceBitDepth\": " << static_cast<int>(source_bit_depth) << ",\n";
    js << "  \"dacBitResolution\": " << static_cast<int>(dac_bit_resolution) << ",\n";
    js << "  \"dacSubslotBytes\": " << static_cast<int>(dac_subslot_bytes) << ",\n";
    js << "  \"channels\": " << static_cast<int>(channels) << ",\n";
    js << "  \"activeInterface\": " << static_cast<int>(active_interface) << ",\n";
    js << "  \"activeAltSetting\": " << static_cast<int>(active_alt_setting) << ",\n";
    js << "  \"endpointAddress\": " << static_cast<int>(endpoint_address) << ",\n";
    js << "  \"bufferFillRatio\": " << buffer_fill_ratio << ",\n";
    js << "  \"framesTransmitted\": " << frames_transmitted << ",\n";
    js << "  \"urbsCompleted\": " << urbs_completed << ",\n";
    js << "  \"underrunEvents\": " << underrun_events << "\n";
    js << "}";
    return js.str();
}

AudioEngine::~AudioEngine() {
    stop_stream();
}

// ═══════════════════════════════════════════════════════════════════════
// Selección de formato UAC2 Bit-Perfect
// ═══════════════════════════════════════════════════════════════════════

const uac2::AudioFormatInfo* AudioEngine::select_best_format(
    const uac2::DeviceCapabilities& caps,
    const StreamRequest& req) noexcept
{
    const uac2::AudioFormatInfo* best = nullptr;
    int best_score = -1;

    // Para DoP v1.1 necesitamos un contenedor PCM de al menos 24 bits (subslot 3 o 4)
    const uint8_t min_bits = req.is_dop ? std::max<uint8_t>(req.bit_depth, 24) : req.bit_depth;

    for (const auto& fmt : caps.output_formats) {
        if (!fmt.is_output) continue;

        if (req.is_dsd_raw) {
            if (!fmt.is_dsd_raw || fmt.subslot_size != 4) continue;
        } else {
            if (!fmt.is_pcm) continue;
        }

        if (fmt.subslot_size < 2 || fmt.subslot_size > 4) continue;

        if (req.is_dop && (fmt.bit_resolution < 24 || fmt.subslot_size < 3)) {
            continue;
        }

        int score = 0;

        // Coincidencia exacta de canales es prioritaria
        if (fmt.num_channels == req.channels) {
            score += 1000;
        } else if (fmt.num_channels > req.channels) {
            score += 200;
        } else {
            continue;
        }

        // Preferir resolución >= fuente para nunca truncar bits (Bit-Perfect)
        if (fmt.bit_resolution == min_bits) {
            score += 500; // Match exacto
        } else if (fmt.bit_resolution > min_bits) {
            // Penalización leve por cada byte extra de zero-padding LSB
            score += 400 - static_cast<int>(fmt.bit_resolution - min_bits);
        } else if (!req.is_dop) {
            // Solo usar menor profundidad como último recurso
            score += static_cast<int>(fmt.bit_resolution);
        }

        // En DoP muchos DACs XMOS prefieren 32-bit subslot (4B) o 24-bit (3B)
        if (req.is_dop && fmt.subslot_size == 4) {
            score += 25;
        }

        if (score > best_score) {
            best_score = score;
            best = &fmt;
        }
    }

    return best;
}

// ═══════════════════════════════════════════════════════════════════════
// Configuración de Clock Source UAC2
// ═══════════════════════════════════════════════════════════════════════

bool AudioEngine::configure_uac2_clock(
    usb::UsbDevice& device,
    uint8_t ac_interface_num,
    uint8_t clock_id,
    uint32_t sample_rate)
{
    if (clock_id == 0) {
        LOGW("Clock ID is 0 (UAC1 or fixed clock); skipping UAC2 SET_CUR clock");
        return true;
    }

    const bool claimed_ac = device.claim_interface(ac_interface_num, true);

    constexpr uint8_t bm_out =
        usb::USB_DIR_OUT | usb::USB_TYPE_CLASS | usb::USB_RECIP_INTERFACE;
    constexpr uint16_t w_value_freq = (uac2::CS_SAM_FREQ_CONTROL << 8);
    const uint16_t w_index = static_cast<uint16_t>((clock_id << 8) | ac_interface_num);

    uint32_t rate_le = sample_rate;
    const int rc = device.control_transfer(
        bm_out,
        uac2::UAC2_CUR,
        w_value_freq,
        w_index,
        &rate_le,
        sizeof(rate_le),
        2000
    );

    if (rc < static_cast<int>(sizeof(rate_le))) {
        LOGW("UAC2 SET_CUR sample rate (%u Hz) on clock %u returned %d "
             "(clock may be fixed/non-programmable)",
             sample_rate, clock_id, rc);
    } else {
        LOGI("UAC2 Clock %u configured to %u Hz", clock_id, sample_rate);
    }

    // Pequeña espera para que el PLL del DAC estabilice el nuevo cristal (45.1584 / 49.152 MHz)
    std::this_thread::sleep_for(std::chrono::milliseconds(15));

    // Verificar validez del clock (CS_CLK_VALID_CONTROL) si el DAC lo soporta
    constexpr uint8_t bm_in =
        usb::USB_DIR_IN | usb::USB_TYPE_CLASS | usb::USB_RECIP_INTERFACE;
    constexpr uint16_t w_value_valid = (uac2::CS_CLK_VALID_CONTROL << 8);
    uint8_t clk_valid = 1;
    if (device.control_transfer(bm_in, uac2::UAC2_CUR, w_value_valid, w_index,
                                &clk_valid, sizeof(clk_valid), 500) == 1)
    {
        LOGD("Clock %u validity flag: %u", clock_id, clk_valid);
    }

    // Mantener la interfaz AC reclamada para permitir control de volumen hardware durante el stream
    (void)claimed_ac;
    return true;
}

// ═══════════════════════════════════════════════════════════════════════
// Start / Stop Stream
// ═══════════════════════════════════════════════════════════════════════

bool AudioEngine::start_stream(
    usb::UsbDevice& device,
    const uac2::DeviceCapabilities& caps,
    uint8_t ac_interface_num,
    const StreamRequest& request)
{
    stop_stream();

    if (!device.is_open()) {
        LOGE("AudioEngine::start_stream: USB device is not open");
        return false;
    }

    const uac2::AudioFormatInfo* fmt = select_best_format(caps, request);
    if (fmt == nullptr) {
        LOGE("No compatible UAC2 output format found for %u Hz / %u-bit / %u ch (DoP=%d)",
             request.sample_rate, request.bit_depth, request.channels, request.is_dop);
        return false;
    }

    LOGI("Selected UAC2 format: IF%u alt%u EP=0x%02X (%s) for stream %u Hz / %u-bit%s",
         fmt->interface_num, fmt->alt_setting, fmt->endpoint_address,
         fmt->format_string().c_str(), request.sample_rate, request.bit_depth,
         request.is_dop ? " [DoP]" : "");

    // 1. Configurar el reloj del DAC antes de activar el streaming endpoint
    uint8_t clock_id = fmt->clock_source_id;
    if (clock_id == 0 && !caps.clock_sources.empty()) {
        clock_id = caps.clock_sources.front().clock_id;
    }
    configure_uac2_clock(device, ac_interface_num, clock_id, request.sample_rate);

    // 1b. Desmutear/sincronizar Feature Units UAC2 (ej. FiiO KA13 / Savitech pueden quedar en MUTE al tomar control)
    if (!caps.feature_unit_ids.empty()) {
        const bool claimed_ac = device.claim_interface(ac_interface_num, true);
        constexpr uint8_t bm_out =
            usb::USB_DIR_OUT | usb::USB_TYPE_CLASS | usb::USB_RECIP_INTERFACE;
        const uint8_t mute_byte = hw_muted_.load(std::memory_order_relaxed) ? 0x01 : 0x00;
        for (uint8_t fu_id : caps.feature_unit_ids) {
            const uint16_t w_index = static_cast<uint16_t>((fu_id << 8) | ac_interface_num);
            for (uint8_t ch = 0; ch <= 2; ++ch) {
                uint8_t val = mute_byte;
                const uint16_t w_value = static_cast<uint16_t>((uac2::FU_MUTE_CONTROL << 8) | ch);
                (void)device.control_transfer(bm_out, uac2::UAC2_CUR, w_value, w_index,
                                              &val, sizeof(val), 500);
            }
        }
        if (caps.hw_volume.supported && has_custom_hw_vol_.load(std::memory_order_relaxed)) {
            int16_t target_raw = custom_hw_vol_raw_.load(std::memory_order_relaxed);
            const uint16_t w_index = static_cast<uint16_t>((caps.hw_volume.feature_unit_id << 8) | ac_interface_num);
            if (caps.hw_volume.use_master_channel) {
                const uint16_t w_value = static_cast<uint16_t>((uac2::FU_VOLUME_CONTROL << 8) | 0);
                (void)device.control_transfer(bm_out, uac2::UAC2_CUR, w_value, w_index,
                                              &target_raw, sizeof(target_raw), 500);
            } else {
                for (uint8_t ch = 1; ch <= 2; ++ch) {
                    const uint16_t w_value = static_cast<uint16_t>((uac2::FU_VOLUME_CONTROL << 8) | ch);
                    (void)device.control_transfer(bm_out, uac2::UAC2_CUR, w_value, w_index,
                                                  &target_raw, sizeof(target_raw), 500);
                }
            }
        }
        (void)claimed_ac;
    }

    // 2. Reclamar interfaz AudioStreaming en modo exclusivo (desacopla snd-usb-audio)
    if (!device.claim_interface(fmt->interface_num, true)) {
        LOGE("Failed to claim AudioStreaming interface %u", fmt->interface_num);
        return false;
    }
    interface_claimed_ = true;
    active_device_     = &device;
    active_format_     = *fmt;
    active_request_    = request;

    // 3. Reset a alt_setting 0 y activación del alt_setting objetivo
    (void)device.set_interface(fmt->interface_num, 0);
    if (!device.set_interface(fmt->interface_num, fmt->alt_setting)) {
        LOGE("Failed to activate IF%u alt_setting %u",
             fmt->interface_num, fmt->alt_setting);
        device.release_interface(fmt->interface_num);
        interface_claimed_ = false;
        active_device_     = nullptr;
        return false;
    }

    // 4. Inicializar RingBuffer (~500 ms de margen, redondeado a potencia de 2)
    const size_t frame_bytes = static_cast<size_t>(fmt->num_channels) *
                               static_cast<size_t>(fmt->subslot_size);
    const size_t target_buffer_frames = std::max<size_t>(request.sample_rate / 2, 16384);

    if (!ring_buffer_.init(target_buffer_frames, frame_bytes)) {
        (void)device.set_interface(fmt->interface_num, 0);
        device.release_interface(fmt->interface_num);
        interface_claimed_ = false;
        active_device_     = nullptr;
        return false;
    }

    pack_scratch_.assign(kPackChunkFrames * frame_bytes, 0);
    eq_scratch_s32_.assign(kPackChunkFrames * fmt->num_channels, 0);
    eq_.set_sample_rate(request.sample_rate);

    // 5. Arrancar el motor de URBs isócronos
    IsoStreamConfig iso_cfg{};
    iso_cfg.interface_num    = fmt->interface_num;
    iso_cfg.alt_setting      = fmt->alt_setting;
    iso_cfg.endpoint_address = fmt->endpoint_address;
    iso_cfg.max_packet_size  = fmt->max_packet_size;
    iso_cfg.sync_type        = fmt->sync_type;
    iso_cfg.channels         = fmt->num_channels;
    iso_cfg.subslot_size     = fmt->subslot_size;
    iso_cfg.sample_rate       = request.sample_rate;
    iso_cfg.is_dop_stream     = request.is_dop;
    iso_cfg.is_dsd_raw_stream = request.is_dsd_raw;

    if (!iso_engine_.start(device, ring_buffer_, iso_cfg)) {
        LOGE("Failed to start IsoTransferEngine");
        (void)device.set_interface(fmt->interface_num, 0);
        device.release_interface(fmt->interface_num);
        interface_claimed_ = false;
        active_device_     = nullptr;
        return false;
    }

    return true;
}

void AudioEngine::stop_stream() {
    stop_test_tone_producer();
    iso_engine_.stop();

    if (interface_claimed_ && active_device_ != nullptr && active_device_->is_open()) {
        // Regresar la interfaz a Zero-Bandwidth (alt 0) apaga limpiamente el DAC
        (void)active_device_->set_interface(active_format_.interface_num, 0);
        active_device_->release_interface(active_format_.interface_num);
    }

    interface_claimed_ = false;
    active_device_     = nullptr;
    active_format_     = {};
    active_request_    = {};
}

// ═══════════════════════════════════════════════════════════════════════
// Escritura Bit-Perfect (MSB-Aligned Subslot Packing)
// ═══════════════════════════════════════════════════════════════════════

size_t AudioEngine::write_raw_subslot_frames(
    const void* raw_frames,
    size_t frame_count) noexcept
{
    if (!iso_engine_.is_running() || raw_frames == nullptr || frame_count == 0) {
        return 0;
    }
    update_waveform_dsd_raw(raw_frames, frame_count, active_format_.subslot_size, active_format_.num_channels);
    return ring_buffer_.write_frames(raw_frames, frame_count);
}

size_t AudioEngine::write_pcm_frames(
    const void* pcm_le_data,
    size_t frame_count,
    uint8_t src_bytes_per_sample) noexcept
{
    if (!iso_engine_.is_running() || pcm_le_data == nullptr || frame_count == 0) {
        return 0;
    }

    const uint8_t dst_subslot = active_format_.subslot_size;
    const uint8_t channels    = active_format_.num_channels;

    const bool apply_eq = !active_request_.is_dop && !active_request_.is_dsd_raw && eq_.is_enabled();
    const bool sw_muted = sw_muted_.load(std::memory_order_relaxed);
    const double sw_gain = sw_muted ? 0.0 : sw_gain_.load(std::memory_order_relaxed);
    const bool apply_sw_vol = !active_request_.is_dop && !active_request_.is_dsd_raw &&
                              (sw_muted || sw_gain < 0.9995);

    // Fast-path Bit-Perfect: sin EQ, sin atenuación digital SW y formato idéntico al subslot USB
    if (!apply_eq && !apply_sw_vol && src_bytes_per_sample == dst_subslot && channels == active_request_.channels) {
        update_waveform_pcm(pcm_le_data, frame_count, src_bytes_per_sample, channels);
        return ring_buffer_.write_frames(pcm_le_data, frame_count);
    }

    update_waveform_pcm(pcm_le_data, frame_count, src_bytes_per_sample, active_request_.channels);

    if (src_bytes_per_sample < 2 || src_bytes_per_sample > 4 || pack_scratch_.empty()) {
        return 0;
    }

    const size_t free_in_ring = ring_buffer_.available_to_write();
    const size_t max_to_process = std::min<size_t>(frame_count, free_in_ring);
    if (max_to_process == 0) return 0;

    const auto* src = static_cast<const uint8_t*>(pcm_le_data);
    const uint8_t src_ch = active_request_.channels;
    const size_t src_frame_bytes = static_cast<size_t>(src_ch) * src_bytes_per_sample;
    const size_t dst_frame_bytes = static_cast<size_t>(channels) * dst_subslot;

    size_t total_written = 0;

    while (total_written < max_to_process) {
        const size_t chunk = std::min<size_t>(
            max_to_process - total_written, kPackChunkFrames);

        const uint8_t* chunk_src = src;
        uint8_t chunk_src_bps = src_bytes_per_sample;
        size_t chunk_src_frame_bytes = src_frame_bytes;

        if ((apply_eq || apply_sw_vol) && eq_scratch_s32_.size() >= chunk * src_ch) {
            if (apply_eq) {
                eq_.process_to_s32(src, eq_scratch_s32_.data(), chunk, src_ch, src_bytes_per_sample);
            } else {
                const size_t total_samples = chunk * src_ch;
                for (size_t s_idx = 0; s_idx < total_samples; ++s_idx) {
                    const uint8_t* sp = src + (s_idx * src_bytes_per_sample);
                    int32_t s32 = 0;
                    if (src_bytes_per_sample == 2) {
                        const int16_t s16 = static_cast<int16_t>(
                            static_cast<uint16_t>(sp[0]) | (static_cast<uint16_t>(sp[1]) << 8));
                        s32 = static_cast<int32_t>(s16) << 16;
                    } else if (src_bytes_per_sample == 3) {
                        const uint32_t u = static_cast<uint32_t>(sp[0]) |
                                           (static_cast<uint32_t>(sp[1]) << 8) |
                                           (static_cast<uint32_t>(sp[2]) << 16);
                        s32 = static_cast<int32_t>(u << 8);
                    } else {
                        std::memcpy(&s32, sp, sizeof(int32_t));
                    }
                    eq_scratch_s32_[s_idx] = s32;
                }
            }

            if (apply_sw_vol) {
                const size_t total_samples = chunk * src_ch;
                for (size_t s_idx = 0; s_idx < total_samples; ++s_idx) {
                    const double scaled = static_cast<double>(eq_scratch_s32_[s_idx]) * sw_gain;
                    const double clamped = std::clamp(scaled, -2147483648.0, 2147483647.0);
                    eq_scratch_s32_[s_idx] = static_cast<int32_t>(std::llround(clamped));
                }
            }

            if (dst_subslot == 4 && channels == src_ch) {
                const size_t written = ring_buffer_.write_frames(eq_scratch_s32_.data(), chunk);
                total_written += written;
                src += written * src_frame_bytes;
                if (written < chunk) break;
                continue;
            }
            chunk_src = reinterpret_cast<const uint8_t*>(eq_scratch_s32_.data());
            chunk_src_bps = sizeof(int32_t);
            chunk_src_frame_bytes = static_cast<size_t>(src_ch) * sizeof(int32_t);
        }

        uint8_t* dst = pack_scratch_.data();

        for (size_t f = 0; f < chunk; ++f) {
            const uint8_t* f_src = chunk_src + (f * chunk_src_frame_bytes);
            for (uint8_t ch = 0; ch < channels; ++ch) {
                if (ch >= src_ch) {
                    std::memset(dst, 0, dst_subslot);
                    dst += dst_subslot;
                    continue;
                }

                const uint8_t* s = f_src + (ch * chunk_src_bps);

                if (dst_subslot == 4) {
                    if (chunk_src_bps == 2) {
                        dst[0] = 0x00;
                        dst[1] = 0x00;
                        dst[2] = s[0];
                        dst[3] = s[1];
                    } else if (chunk_src_bps == 3) {
                        dst[0] = 0x00;
                        dst[1] = s[0];
                        dst[2] = s[1];
                        dst[3] = s[2];
                    } else {
                        std::memcpy(dst, s, 4);
                    }
                } else if (dst_subslot == 3) {
                    if (chunk_src_bps == 2) {
                        dst[0] = 0x00;
                        dst[1] = s[0];
                        dst[2] = s[1];
                    } else if (chunk_src_bps == 3) {
                        std::memcpy(dst, s, 3);
                    } else {
                        dst[0] = s[1];
                        dst[1] = s[2];
                        dst[2] = s[3];
                    }
                } else if (dst_subslot == 2) {
                    if (chunk_src_bps == 2) {
                        std::memcpy(dst, s, 2);
                    } else if (chunk_src_bps == 3) {
                        dst[0] = s[1];
                        dst[1] = s[2];
                    } else {
                        dst[0] = s[2];
                        dst[1] = s[3];
                    }
                }

                dst += dst_subslot;
            }
        }

        const size_t written = ring_buffer_.write_frames(pack_scratch_.data(), chunk);
        total_written += written;
        src += written * src_frame_bytes;
        if (written < chunk) {
            break;
        }
        (void)dst_frame_bytes;
    }

    return total_written;
}

void AudioEngine::update_waveform_pcm(const void* pcm_le, size_t frames, uint8_t bps, uint8_t ch) noexcept {
    if (!pcm_le || frames == 0 || ch == 0 || bps < 2 || bps > 4) return;
    constexpr int kBins = 64;
    const auto* raw = static_cast<const uint8_t*>(pcm_le);
    const size_t fbytes = static_cast<size_t>(ch) * bps;
    const size_t step = std::max<size_t>(1, frames / kBins);
    for (int b = 0; b < kBins; ++b) {
        size_t idx = std::min(frames - 1, (static_cast<size_t>(b) * frames) / kBins);
        double acc = 0.0;
        double peak = 0.0;
        size_t count = 0;
        for (size_t s = 0; s < step && (idx + s) < frames; ++s) {
            const uint8_t* p = raw + (idx + s) * fbytes;
            int32_t v = 0;
            if (bps == 2) {
                v = static_cast<int32_t>(static_cast<int16_t>(p[0] | (p[1] << 8))) << 16;
            } else if (bps == 3) {
                v = (static_cast<int32_t>(p[0]) << 8) | (static_cast<int32_t>(p[1]) << 16) | (static_cast<int32_t>(p[2]) << 24);
            } else {
                std::memcpy(&v, p, 4);
            }
            double norm = static_cast<double>(v) / 2147483648.0;
            acc += norm;
            double a = std::abs(norm);
            if (a > peak) peak = a;
            ++count;
        }
        double mean = (count > 0) ? (acc / static_cast<double>(count)) : 0.0;
        double val = (mean >= 0.0 ? 1.0 : -1.0) * (0.35 * std::abs(mean) + 0.65 * peak);
        wave_bins_[b].store(static_cast<float>(std::clamp(val, -1.0, 1.0)), std::memory_order_relaxed);
    }
}

void AudioEngine::update_waveform_dsd_raw(const void* raw_frames, size_t frames, uint8_t subslot, uint8_t ch) noexcept {
    if (!raw_frames || frames == 0 || subslot == 0 || ch == 0) return;
    constexpr int kBins = 64;
    const auto* raw = static_cast<const uint8_t*>(raw_frames);
    const size_t fbytes = static_cast<size_t>(ch) * subslot;
    for (int b = 0; b < kBins; ++b) {
        size_t idx = std::min(frames - 1, (static_cast<size_t>(b) * frames) / kBins);
        const uint8_t* p = raw + idx * fbytes;
        int acc = 0;
        int total_bits = 0;
        // Tomar los bytes de payload (en DoP 3/4 bytes LE el MSB es marker; los 2 bytes medios son DSD)
        size_t start_byte = (subslot >= 3) ? (subslot - 3) : 0;
        size_t end_byte   = (subslot >= 3) ? (subslot - 1) : subslot;
        for (size_t k = start_byte; k < end_byte; ++k) {
            uint8_t byte_val = p[k];
            for (int bit = 0; bit < 8; ++bit) {
                acc += ((byte_val >> bit) & 1) ? 1 : -1;
                ++total_bits;
            }
        }
        float val = (total_bits > 0) ? (static_cast<float>(acc) / static_cast<float>(total_bits)) : 0.0f;
        wave_bins_[b].store(std::clamp(val * 1.6f, -1.0f, 1.0f), std::memory_order_relaxed);
    }
}

void AudioEngine::get_waveform(float* out64) const noexcept {
    if (!out64) return;
    if (!iso_engine_.is_running()) {
        std::memset(out64, 0, 64 * sizeof(float));
        return;
    }
    for (int i = 0; i < 64; ++i) {
        out64[i] = wave_bins_[i].load(std::memory_order_relaxed);
    }
}

void AudioEngine::configure_eq(
    bool enabled,
    double preamp_db,
    const std::array<EqBandConfig, ParametricEq64::kNumBands>& bands)
{
    eq_.configure(enabled, preamp_db, bands);
}

void AudioEngine::set_eq_solo_band(int band_idx) noexcept {
    eq_.set_solo_band(band_idx);
}

void AudioEngine::set_software_volume(double linear_gain, bool muted) noexcept {
    sw_gain_.store(std::clamp(linear_gain, 0.0, 1.0), std::memory_order_relaxed);
    sw_muted_.store(muted, std::memory_order_relaxed);
}

void AudioEngine::notify_hw_volume_state(int16_t raw_val, bool muted) noexcept {
    custom_hw_vol_raw_.store(raw_val, std::memory_order_relaxed);
    has_custom_hw_vol_.store(true, std::memory_order_relaxed);
    hw_muted_.store(muted, std::memory_order_relaxed);
}

// ═══════════════════════════════════════════════════════════════════════
// Generador de Tono Senoidal Bit-Perfect (Validación Hardware Fase 3)
// ═══════════════════════════════════════════════════════════════════════

bool AudioEngine::start_test_tone(
    usb::UsbDevice& device,
    const uac2::DeviceCapabilities& caps,
    uint8_t ac_interface_num,
    uint32_t sample_rate,
    uint8_t bit_depth,
    double frequency_hz)
{
    StreamRequest req{};
    req.sample_rate = sample_rate;
    req.bit_depth   = bit_depth;
    req.channels    = 2;
    req.is_dop      = false;

    if (!start_stream(device, caps, ac_interface_num, req)) {
        return false;
    }

    tone_running_.store(true, std::memory_order_release);
    tone_thread_ = std::thread(&AudioEngine::test_tone_producer_loop, this, frequency_hz);
    LOGI("Started Bit-Perfect test tone: %.1f Hz @ %u Hz / %u-bit",
         frequency_hz, sample_rate, bit_depth);
    return true;
}

void AudioEngine::stop_test_tone_producer() {
    tone_running_.store(false, std::memory_order_release);
    if (tone_thread_.joinable()) {
        tone_thread_.join();
    }
}

void AudioEngine::test_tone_producer_loop(double frequency_hz) {
    constexpr size_t kBlockFrames = 1024;
    std::vector<int32_t> stereo_block(kBlockFrames * 2, 0);

    const double sr = static_cast<double>(active_request_.sample_rate);
    const double phase_inc = (kTwoPi * frequency_hz) / sr;
    // -12 dBFS (~0.25 de escala completa) para proteger los oídos del usuario
    constexpr double kAmplitude = 0.25 * 2147483647.0;
    double phase = 0.0;

    while (tone_running_.load(std::memory_order_acquire) && iso_engine_.is_running()) {
        if (ring_buffer_.available_to_write() < kBlockFrames) {
            std::this_thread::sleep_for(std::chrono::milliseconds(4));
            continue;
        }

        for (size_t i = 0; i < kBlockFrames; ++i) {
            const auto sample = static_cast<int32_t>(std::sin(phase) * kAmplitude);
            stereo_block[i * 2 + 0] = sample; // Left
            stereo_block[i * 2 + 1] = sample; // Right
            phase += phase_inc;
            if (phase >= kTwoPi) phase -= kTwoPi;
        }

        (void)write_pcm_frames(stereo_block.data(), kBlockFrames, sizeof(int32_t));
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Telemetría sin bloqueos
// ═══════════════════════════════════════════════════════════════════════

EngineStats AudioEngine::get_stats() const noexcept {
    EngineStats s{};
    s.running            = iso_engine_.is_running();
    s.test_tone_active   = tone_running_.load(std::memory_order_relaxed);
    s.is_dop             = active_request_.is_dop;
    s.is_dsd_raw         = active_request_.is_dsd_raw;
    s.target_sample_rate = active_request_.sample_rate;
    s.feedback_rate_hz   = iso_engine_.measured_feedback_rate();
    s.source_bit_depth   = active_request_.bit_depth;
    s.dac_bit_resolution = active_format_.bit_resolution;
    s.dac_subslot_bytes  = active_format_.subslot_size;
    s.channels           = active_format_.num_channels;
    s.active_interface   = active_format_.interface_num;
    s.active_alt_setting = active_format_.alt_setting;
    s.endpoint_address   = active_format_.endpoint_address;
    s.buffer_fill_ratio  = ring_buffer_.fill_ratio();
    s.frames_transmitted = iso_engine_.frames_transmitted();
    s.urbs_completed     = iso_engine_.urbs_completed();
    s.underrun_events    = iso_engine_.underrun_events();
    return s;
}

} // namespace hifi::audio
