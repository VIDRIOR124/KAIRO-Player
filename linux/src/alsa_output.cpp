// ═══════════════════════════════════════════════════════════════════════
// alsa_output.cpp — Salida Bit-Perfect ALSA para Linux (x64 & ARM64)
//                   Implementa hifi::win::WasapiOutput + stub AsioOutput
// ═══════════════════════════════════════════════════════════════════════

#include "wasapi_output.h"
#include "asio_output.h"
#include "logging.h"

#include <alsa/asoundlib.h>

#include <algorithm>
#include <chrono>
#include <cstring>
#include <vector>

namespace hifi::win {

namespace {

struct PcmFormatChoice {
    snd_pcm_format_t alsa_fmt;
    uint16_t         container_bits;
    uint16_t         valid_bits;
    bool             is_float;
};

} // namespace

WasapiOutput::WasapiOutput() = default;

WasapiOutput::~WasapiOutput() {
    stop();
}

std::vector<AudioDeviceDescriptor> WasapiOutput::enumerate_devices() {
    std::vector<AudioDeviceDescriptor> out;

    {
        AudioDeviceDescriptor def{};
        def.id            = "default";
        def.name          = "System Default (PipeWire / PulseAudio / ALSA)";
        def.backend       = "ALSA";
        def.is_default    = true;
        def.supports_asio = false;
        def.supports_dsd  = false;
        def.max_rate_hz   = 192000;
        out.push_back(std::move(def));
    }

    int card = -1;
    while (snd_card_next(&card) >= 0 && card >= 0) {
        std::string ctl_name = "hw:" + std::to_string(card);
        snd_ctl_t* ctl = nullptr;
        if (snd_ctl_open(&ctl, ctl_name.c_str(), 0) < 0 || !ctl) {
            continue;
        }

        snd_ctl_card_info_t* card_info = nullptr;
        snd_ctl_card_info_alloca(&card_info);
        std::string card_label = "Audio Card " + std::to_string(card);
        if (snd_ctl_card_info(ctl, card_info) >= 0) {
            const char* ln = snd_ctl_card_info_get_longname(card_info);
            const char* nm = snd_ctl_card_info_get_name(card_info);
            if (nm && nm[0]) card_label = nm;
            else if (ln && ln[0]) card_label = ln;
        }

        int dev = -1;
        while (snd_ctl_pcm_next_device(ctl, &dev) >= 0 && dev >= 0) {
            snd_pcm_info_t* pcm_info = nullptr;
            snd_pcm_info_alloca(&pcm_info);
            snd_pcm_info_set_device(pcm_info, static_cast<unsigned int>(dev));
            snd_pcm_info_set_subdevice(pcm_info, 0);
            snd_pcm_info_set_stream(pcm_info, SND_PCM_STREAM_PLAYBACK);

            if (snd_ctl_pcm_info(ctl, pcm_info) < 0) continue;

            const char* pcm_name = snd_pcm_info_get_name(pcm_info);
            std::string dev_id = "hw:" + std::to_string(card) + "," + std::to_string(dev);
            std::string full_name = card_label;
            if (pcm_name && pcm_name[0]) {
                full_name += std::string(" — ") + pcm_name;
            }
            full_name += " (" + dev_id + ")";

            AudioDeviceDescriptor d{};
            d.id            = dev_id;
            d.name          = full_name;
            d.backend       = "ALSA";
            d.is_default    = false;
            d.supports_asio = false;
            d.supports_dsd  = true;
            d.max_rate_hz   = 384000;
            out.push_back(std::move(d));
        }

        snd_ctl_close(ctl);
    }

    return out;
}

bool WasapiOutput::start(
    const std::string& device_id,
    uint32_t sample_rate_hz,
    uint16_t channels,
    uint16_t preferred_bits,
    bool exclusive,
    AudioRenderCallback callback,
    std::string& out_error
) {
    stop();

    stop_requested_.store(false, std::memory_order_release);
    init_result_.store(0, std::memory_order_release);
    callbacks_completed_.store(0, std::memory_order_relaxed);
    underrun_count_.store(0, std::memory_order_relaxed);
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        init_error_.clear();
    }

    render_thread_ = std::thread(
        &WasapiOutput::render_thread_proc,
        this,
        device_id.empty() ? std::string("default") : device_id,
        sample_rate_hz,
        channels,
        preferred_bits,
        exclusive,
        std::move(callback)
    );

    while (init_result_.load(std::memory_order_acquire) == 0) {
        std::this_thread::sleep_for(std::chrono::milliseconds(4));
    }

    if (init_result_.load(std::memory_order_acquire) < 0) {
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            out_error = init_error_.empty() ? "ALSA output open failed" : init_error_;
        }
        if (render_thread_.joinable()) render_thread_.join();
        return false;
    }

    return true;
}

void WasapiOutput::stop() {
    stop_requested_.store(true, std::memory_order_release);
    if (render_thread_.joinable()) {
        render_thread_.join();
    }
    running_.store(false, std::memory_order_release);
}

WasapiStreamFormat WasapiOutput::active_format() const noexcept {
    std::lock_guard<std::mutex> lk(state_mutex_);
    return active_fmt_;
}

std::string WasapiOutput::active_device_name() const {
    std::lock_guard<std::mutex> lk(state_mutex_);
    return active_device_name_;
}

bool WasapiOutput::set_endpoint_volume(float /*scalar_0_to_1*/) {
    return false;
}

bool WasapiOutput::set_endpoint_mute(bool /*muted*/) {
    return false;
}

bool WasapiOutput::get_endpoint_volume(float& /*out_scalar*/, float& /*out_db*/, bool& /*out_muted*/) const {
    return false;
}

void WasapiOutput::render_thread_proc(
    std::string device_id,
    uint32_t sample_rate_hz,
    uint16_t channels,
    uint16_t preferred_bits,
    bool exclusive,
    AudioRenderCallback callback
) {
    auto fail = [&](const std::string& msg) {
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            init_error_ = msg;
        }
        running_.store(false, std::memory_order_release);
        init_result_.store(-1, std::memory_order_release);
    };

    std::string alsa_dev = device_id;
    bool is_hw = (device_id.rfind("hw:", 0) == 0);
    if (is_hw && !exclusive) {
        alsa_dev = "plug" + device_id;
    } else if (alsa_dev.empty()) {
        alsa_dev = "default";
    }

    snd_pcm_t* pcm = nullptr;
    int err = snd_pcm_open(&pcm, alsa_dev.c_str(), SND_PCM_STREAM_PLAYBACK, 0);
    if (err < 0 && alsa_dev != "default" && !exclusive) {
        alsa_dev = "default";
        err = snd_pcm_open(&pcm, alsa_dev.c_str(), SND_PCM_STREAM_PLAYBACK, 0);
    }
    if (err < 0 || !pcm) {
        fail(std::string("snd_pcm_open(") + alsa_dev + "): " + snd_strerror(err));
        return;
    }

    snd_pcm_hw_params_t* hw = nullptr;
    snd_pcm_hw_params_alloca(&hw);
    if ((err = snd_pcm_hw_params_any(pcm, hw)) < 0) {
        snd_pcm_close(pcm);
        fail(std::string("snd_pcm_hw_params_any: ") + snd_strerror(err));
        return;
    }

    if ((err = snd_pcm_hw_params_set_access(pcm, hw, SND_PCM_ACCESS_RW_INTERLEAVED)) < 0) {
        snd_pcm_close(pcm);
        fail(std::string("snd_pcm_hw_params_set_access: ") + snd_strerror(err));
        return;
    }

    std::vector<PcmFormatChoice> candidates;
    if (preferred_bits >= 24) {
        candidates.push_back({SND_PCM_FORMAT_S32_LE, 32, static_cast<uint16_t>(preferred_bits >= 32 ? 32 : 24), false});
        candidates.push_back({SND_PCM_FORMAT_S24_3LE, 24, 24, false});
        candidates.push_back({SND_PCM_FORMAT_FLOAT_LE, 32, 32, true});
        candidates.push_back({SND_PCM_FORMAT_S16_LE, 16, 16, false});
    } else {
        candidates.push_back({SND_PCM_FORMAT_S32_LE, 32, 24, false});
        candidates.push_back({SND_PCM_FORMAT_S16_LE, 16, 16, false});
        candidates.push_back({SND_PCM_FORMAT_S24_3LE, 24, 24, false});
        candidates.push_back({SND_PCM_FORMAT_FLOAT_LE, 32, 32, true});
    }

    PcmFormatChoice chosen{};
    bool fmt_ok = false;
    for (const auto& c : candidates) {
        if (snd_pcm_hw_params_set_format(pcm, hw, c.alsa_fmt) >= 0) {
            chosen = c;
            fmt_ok = true;
            break;
        }
    }
    if (!fmt_ok) {
        snd_pcm_close(pcm);
        fail("No compatible ALSA sample format");
        return;
    }

    unsigned int ch = std::max<uint16_t>(1, channels);
    if (snd_pcm_hw_params_set_channels_near(pcm, hw, &ch) < 0) {
        snd_pcm_close(pcm);
        fail("snd_pcm_hw_params_set_channels_near failed");
        return;
    }

    unsigned int rate = sample_rate_hz ? sample_rate_hz : 44100u;
    int dir = 0;
    if (snd_pcm_hw_params_set_rate_near(pcm, hw, &rate, &dir) < 0) {
        snd_pcm_close(pcm);
        fail("snd_pcm_hw_params_set_rate_near failed");
        return;
    }

    if (exclusive && is_hw && rate != sample_rate_hz) {
        snd_pcm_close(pcm);
        fail("Hardware does not support exact sample rate " + std::to_string(sample_rate_hz));
        return;
    }

    snd_pcm_uframes_t period_frames = std::max<snd_pcm_uframes_t>(512, rate / 50);
    snd_pcm_uframes_t buffer_frames = period_frames * 4;
    snd_pcm_hw_params_set_period_size_near(pcm, hw, &period_frames, &dir);
    snd_pcm_hw_params_set_buffer_size_near(pcm, hw, &buffer_frames);

    if ((err = snd_pcm_hw_params(pcm, hw)) < 0) {
        snd_pcm_close(pcm);
        fail(std::string("snd_pcm_hw_params: ") + snd_strerror(err));
        return;
    }

    snd_pcm_uframes_t actual_period = period_frames;
    snd_pcm_uframes_t actual_buf = buffer_frames;
    snd_pcm_hw_params_get_period_size(hw, &actual_period, &dir);
    snd_pcm_hw_params_get_buffer_size(hw, &actual_buf);
    if (actual_period == 0) actual_period = 1024;

    if ((err = snd_pcm_prepare(pcm)) < 0) {
        snd_pcm_close(pcm);
        fail(std::string("snd_pcm_prepare: ") + snd_strerror(err));
        return;
    }

    WasapiStreamFormat fmt{};
    fmt.sample_rate_hz = rate;
    fmt.channels       = static_cast<uint16_t>(ch);
    fmt.container_bits = chosen.container_bits;
    fmt.valid_bits     = chosen.valid_bits;
    fmt.is_float       = chosen.is_float;
    fmt.is_exclusive   = exclusive && is_hw;
    fmt.buffer_frames  = static_cast<uint32_t>(actual_period);

    std::string friendly = (alsa_dev == "default")
        ? "Linux Default Output"
        : ("ALSA (" + alsa_dev + ")");
    for (const auto& d : enumerate_devices()) {
        if (d.id == device_id) { friendly = d.name; break; }
    }

    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        active_fmt_         = fmt;
        active_device_id_   = device_id;
        active_device_name_ = friendly;
    }

    running_.store(true, std::memory_order_release);
    init_result_.store(1, std::memory_order_release);

    const size_t frame_bytes = static_cast<size_t>(fmt.channels) * (fmt.container_bits / 8);
    std::vector<uint8_t> buf(static_cast<size_t>(actual_period) * frame_bytes, 0);

    while (!stop_requested_.load(std::memory_order_acquire)) {
        std::fill(buf.begin(), buf.end(), 0);
        if (callback) {
            callback(buf.data(), static_cast<uint32_t>(actual_period), fmt);
        }

        const uint8_t* ptr = buf.data();
        snd_pcm_uframes_t rem = actual_period;
        while (rem > 0 && !stop_requested_.load(std::memory_order_acquire)) {
            snd_pcm_sframes_t wrote = snd_pcm_writei(pcm, ptr, rem);
            if (wrote == -EAGAIN) {
                snd_pcm_wait(pcm, 20);
                continue;
            }
            if (wrote == -EPIPE) {
                underrun_count_.fetch_add(1, std::memory_order_relaxed);
                snd_pcm_prepare(pcm);
                continue;
            }
            if (wrote == -ESTRPIPE) {
                while ((err = snd_pcm_resume(pcm)) == -EAGAIN &&
                       !stop_requested_.load(std::memory_order_acquire)) {
                    std::this_thread::sleep_for(std::chrono::milliseconds(10));
                }
                if (err < 0) snd_pcm_prepare(pcm);
                continue;
            }
            if (wrote < 0) {
                if (snd_pcm_recover(pcm, static_cast<int>(wrote), 1) < 0) {
                    stop_requested_.store(true, std::memory_order_release);
                    break;
                }
                continue;
            }
            ptr += static_cast<size_t>(wrote) * frame_bytes;
            rem -= static_cast<snd_pcm_uframes_t>(wrote);
        }

        callbacks_completed_.fetch_add(1, std::memory_order_relaxed);
    }

    snd_pcm_drop(pcm);
    snd_pcm_close(pcm);
    running_.store(false, std::memory_order_release);
}

// ── AsioOutput Linux Stub (ASIO es exclusivo de Windows) ─────────────────

AsioOutput::AsioOutput() = default;
AsioOutput::~AsioOutput() { stop(); }

std::vector<AudioDeviceDescriptor> AsioOutput::enumerate_drivers() {
    return {};
}

bool AsioOutput::start(
    const std::string& /*driver_id*/,
    uint32_t /*sample_rate_hz*/,
    bool /*native_dsd*/,
    AsioRenderCallback /*callback*/,
    std::string& out_error
) {
    out_error = "ASIO is only supported on Windows";
    return false;
}

void AsioOutput::stop() {
    running_.store(false, std::memory_order_release);
}

AsioStreamFormat AsioOutput::active_format() const noexcept {
    std::lock_guard<std::mutex> lk(data_mutex_);
    return active_fmt_;
}

std::string AsioOutput::active_driver_name() const {
    std::lock_guard<std::mutex> lk(data_mutex_);
    return active_name_;
}

void AsioOutput::on_buffer_switch(long /*double_buffer_index*/) {}

} // namespace hifi::win
