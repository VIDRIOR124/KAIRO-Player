// ═══════════════════════════════════════════════════════════════════════
// dsd_player.cpp — Implementación del Reproductor DSD (DoP v1.1)
// ═══════════════════════════════════════════════════════════════════════

#include "dsd_player.h"
#include "dff_reader.h"
#include "dsf_reader.h"
#include "sacd_iso_reader.h"
#include "logging.h"

#include <chrono>
#include <cstring>
#include <pthread.h>
#include <sstream>
#include <unistd.h>
#include <vector>

namespace hifi::dsd {

namespace {

constexpr size_t kDecodeChunkDopFrames = 2048;

const char* state_to_string(PlaybackState s) noexcept {
    switch (s) {
        case PlaybackState::IDLE:    return "IDLE";
        case PlaybackState::PLAYING: return "PLAYING";
        case PlaybackState::PAUSED:  return "PAUSED";
        case PlaybackState::ENDED:   return "ENDED";
        case PlaybackState::ERROR:   return "ERROR";
        default:                     return "IDLE";
    }
}

} // anonymous namespace

DsdPlayer::~DsdPlayer() {
    stop();
}

std::unique_ptr<DsdReader> DsdPlayer::create_reader_for_fd(int file_fd) {
    char magic[4]{};
    const ssize_t n = pread(file_fd, magic, 4, 0);
    if (n != 4) {
        LOGE("DsdPlayer: failed to read 4-byte magic header from fd=%d", file_fd);
        return nullptr;
    }

    if (std::memcmp(magic, "DSD ", 4) == 0) {
        LOGI("DsdPlayer: detected Sony DSF container");
        return std::make_unique<DsfReader>();
    }
    if (std::memcmp(magic, "FRM8", 4) == 0) {
        LOGI("DsdPlayer: detected Philips DSDIFF (.dff) container");
        return std::make_unique<DffReader>();
    }
    if (SacdIsoReader::probe_is_sacd_iso(file_fd)) {
        LOGI("DsdPlayer: detected Scarlet Book SACD ISO image");
        return std::make_unique<SacdIsoReader>();
    }

    LOGE("DsdPlayer: unrecognized DSD magic bytes: 0x%02X 0x%02X 0x%02X 0x%02X",
         static_cast<uint8_t>(magic[0]), static_cast<uint8_t>(magic[1]),
         static_cast<uint8_t>(magic[2]), static_cast<uint8_t>(magic[3]));
    return nullptr;
}

bool DsdPlayer::play(
    int file_fd,
    usb::UsbDevice& device,
    const uac2::DeviceCapabilities& caps,
    uint8_t ac_interface_num,
    audio::AudioEngine& engine,
    int track_index)
{
    stop();

    auto reader = create_reader_for_fd(file_fd);
    if (!reader || !reader->open(file_fd)) {
        state_.store(PlaybackState::ERROR, std::memory_order_release);
        return false;
    }

    if (reader->track_info().container == DsdContainerType::SACD_ISO && track_index > 0) {
        auto* iso_reader = static_cast<SacdIsoReader*>(reader.get());
        if (!iso_reader->select_track(track_index)) {
            LOGE("DsdPlayer: invalid SACD track index %d", track_index);
            state_.store(PlaybackState::ERROR, std::memory_order_release);
            return false;
        }
    }

    const DsdTrackInfo info = reader->track_info();
    const uint32_t dop_rate = info.dop_pcm_rate();
    const uint32_t raw_rate = info.dsd_sample_rate / 32u;
    if (dop_rate == 0 || info.channels == 0) {
        LOGE("DsdPlayer: invalid DoP PCM rate (%u) or channels (%u)",
             dop_rate, info.channels);
        state_.store(PlaybackState::ERROR, std::memory_order_release);
        return false;
    }

    // Preferir DSD Nativo Raw (UAC2 FMT_RAW_DATA 32-bit, tasa fs/32) si el DAC
    // lo declara; de lo contrario fallback automático a DoP v1.1 (tasa fs/16).
    bool started = false;
    bool native_raw = false;

    if (caps.supports_dsd && raw_rate > 0) {
        audio::StreamRequest raw_req{};
        raw_req.sample_rate = raw_rate;
        raw_req.bit_depth   = 32;
        raw_req.channels    = static_cast<uint8_t>(info.channels);
        raw_req.is_dop      = false;
        raw_req.is_dsd_raw  = true;

        if (engine.start_stream(device, caps, ac_interface_num, raw_req)) {
            started    = true;
            native_raw = true;
            LOGI("DsdPlayer: using NATIVE DSD RAW (32-bit @ %u Hz USB)", raw_rate);
        }
    }

    if (!started) {
        audio::StreamRequest dop_req{};
        dop_req.sample_rate = dop_rate;
        dop_req.bit_depth   = 24;
        dop_req.channels    = static_cast<uint8_t>(info.channels);
        dop_req.is_dop      = true;
        dop_req.is_dsd_raw  = false;

        if (!engine.start_stream(device, caps, ac_interface_num, dop_req)) {
            LOGE("DsdPlayer: AudioEngine failed to start DoP stream at %u Hz (%s)",
                 dop_rate, info.dsd_label().c_str());
            state_.store(PlaybackState::ERROR, std::memory_order_release);
            return false;
        }
    }

    const uint8_t subslot = engine.active_subslot_size();
    if ((!native_raw && subslot != 3 && subslot != 4) || (native_raw && subslot != 4)) {
        LOGE("DsdPlayer: incompatible DAC subslot size %u B (native_raw=%d)",
             subslot, native_raw);
        engine.stop_stream();
        state_.store(PlaybackState::ERROR, std::memory_order_release);
        return false;
    }

    {
        std::lock_guard<std::mutex> lock(info_mutex_);
        track_info_ = info;
    }

    engine_ = &engine;
    reader_ = std::move(reader);
    dop_packer_.reset();

    using_native_dsd_.store(native_raw, std::memory_order_release);
    stop_requested_.store(false, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    seek_pending_.store(false, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_relaxed);
    state_.store(PlaybackState::PLAYING, std::memory_order_release);

    LOGI("DsdPlayer started: %s (%s) -> %s (%u-byte subslots)",
         info.container_name(), info.dsd_label().c_str(),
         native_raw ? "NATIVE DSD RAW" : "DoP v1.1", subslot);

    decode_thread_ = std::thread(&DsdPlayer::decode_loop, this);
    return true;
}

void DsdPlayer::set_paused(bool paused) noexcept {
    const auto cur = state_.load(std::memory_order_acquire);
    if (cur != PlaybackState::PLAYING && cur != PlaybackState::PAUSED) {
        return;
    }
    paused_.store(paused, std::memory_order_release);
    state_.store(paused ? PlaybackState::PAUSED : PlaybackState::PLAYING,
                 std::memory_order_release);
}

bool DsdPlayer::seek(double seconds) noexcept {
    if (!is_active()) return false;
    seek_target_sec_.store(seconds, std::memory_order_relaxed);
    seek_pending_.store(true, std::memory_order_release);
    return true;
}

void DsdPlayer::stop() {
    stop_requested_.store(true, std::memory_order_release);
    paused_.store(false, std::memory_order_release);

    if (decode_thread_.joinable()) {
        decode_thread_.join();
    }

    if (engine_ != nullptr) {
        engine_->stop_stream();
        engine_ = nullptr;
    }

    if (reader_) {
        std::lock_guard<std::mutex> lock(info_mutex_);
        reader_->close();
        reader_.reset();
    }

    position_sec_.store(0.0, std::memory_order_relaxed);
    state_.store(PlaybackState::IDLE, std::memory_order_release);
}

void DsdPlayer::decode_loop() {
    pthread_setname_np(pthread_self(), "HiFiDsdDecode");

    const uint8_t channels = static_cast<uint8_t>(track_info_.channels);
    const uint8_t subslot  = engine_->active_subslot_size();
    const bool native_raw  = using_native_dsd_.load(std::memory_order_acquire);

    std::vector<uint8_t> dsd_pairs_buf(kDecodeChunkDopFrames * channels * 2u, 0);
    std::vector<uint8_t> usb_out_buf(kDecodeChunkDopFrames * channels * subslot, 0);

    // Helper para empujar frames ya empaquetados al RingBuffer sin busy-spin
    auto push_all_frames = [&](const uint8_t* data, size_t total_frames) -> bool {
        size_t sent = 0;
        const size_t frame_bytes = static_cast<size_t>(channels) * subslot;
        while (sent < total_frames &&
               !stop_requested_.load(std::memory_order_acquire) &&
               engine_->is_running())
        {
            const size_t n = engine_->write_raw_subslot_frames(
                data + (sent * frame_bytes),
                total_frames - sent
            );
            sent += n;
            if (sent < total_frames) {
                std::this_thread::sleep_for(std::chrono::milliseconds(3));
            }
        }
        return sent == total_frames;
    };

    auto emit_silence = [&](size_t frames) {
        if (native_raw) {
            std::memset(usb_out_buf.data(), DopPacker::kDsdSilence, frames * channels * 4u);
        } else {
            dop_packer_.pack_silence(usb_out_buf.data(), frames, channels, subslot);
        }
        (void)push_all_frames(usb_out_buf.data(), frames);
    };

    // Pre-roll: ~35 ms de silencio DSD para que el DAC enganche sin pop
    const uint32_t usb_rate = native_raw
        ? (track_info_.dsd_sample_rate / 32u)
        : track_info_.dop_pcm_rate();
    const size_t preroll_frames = std::min<size_t>(
        kDecodeChunkDopFrames / 2u,
        std::max<size_t>(usb_rate / 30u, 256u)
    );
    emit_silence(preroll_frames);

    while (!stop_requested_.load(std::memory_order_acquire) && engine_->is_running()) {
        // Procesar seek pendiente
        if (seek_pending_.exchange(false, std::memory_order_acq_rel)) {
            const double target = seek_target_sec_.load(std::memory_order_relaxed);
            if (reader_->seek_seconds(target)) {
                position_sec_.store(reader_->current_position_seconds(),
                                    std::memory_order_relaxed);
                LOGI("DsdPlayer seeked to %.2f s", target);
            }
        }

        // Si está en pausa, emitir bloques cortos de silencio DSD para mantener el lock
        if (paused_.load(std::memory_order_acquire)) {
            emit_silence(256);
            continue;
        }

        // Leer siguiente bloque DSD normalizado en MSB-first (siempre par en native_raw)
        const size_t read_dop_frames = reader_->read_dop_pairs_msb(
            dsd_pairs_buf.data(), kDecodeChunkDopFrames);

        if (read_dop_frames == 0) {
            emit_silence(preroll_frames);
            if (!stop_requested_.load(std::memory_order_acquire)) {
                position_sec_.store(track_info_.duration_seconds(), std::memory_order_relaxed);
                state_.store(PlaybackState::ENDED, std::memory_order_release);
                LOGI("DsdPlayer reached EOF cleanly");
            }
            break;
        }

        size_t frames_to_push = 0;
        if (native_raw) {
            // DSD_U32_BE (estándar FiiO KA13 / Savitech / XMOS / ALSA UAC2 Native DSD):
            // 2 DoP pairs (4 bytes MSB-first por canal) en orden temporal cronológico directo
            // [b0, b1, b2, b3] sobre el bus USB (evita ruptura del noise-shaping DSD).
            const size_t raw_frames = read_dop_frames / 2u;
            uint8_t* dst = usb_out_buf.data();
            for (size_t f = 0; f < raw_frames; ++f) {
                const uint8_t* p0 = dsd_pairs_buf.data() + ((f * 2u) * channels * 2u);
                const uint8_t* p1 = dsd_pairs_buf.data() + ((f * 2u + 1u) * channels * 2u);
                for (uint8_t ch = 0; ch < channels; ++ch) {
                    dst[0] = p0[ch * 2u + 0u]; // b0 (primeras 8 muestras DSD, MSB-first)
                    dst[1] = p0[ch * 2u + 1u]; // b1
                    dst[2] = p1[ch * 2u + 0u]; // b2
                    dst[3] = p1[ch * 2u + 1u]; // b3 (últimas 8 muestras DSD)
                    dst += 4;
                }
            }
            frames_to_push = raw_frames;
        } else {
            // Empaquetar DoP v1.1 (0x05 / 0xFA alternados + 16 bits DSD por canal)
            dop_packer_.pack(
                dsd_pairs_buf.data(),
                usb_out_buf.data(),
                read_dop_frames,
                channels,
                subslot
            );
            frames_to_push = read_dop_frames;
        }

        if (frames_to_push > 0 && !push_all_frames(usb_out_buf.data(), frames_to_push)) {
            break;
        }

        position_sec_.store(reader_->current_position_seconds(), std::memory_order_relaxed);
    }

    LOGI("DsdPlayer decode thread exited");
}

DsdTrackInfo DsdPlayer::current_track_info() const {
    std::lock_guard<std::mutex> lock(info_mutex_);
    return track_info_;
}

std::string DsdPlayer::status_json() const {
    const DsdTrackInfo info = current_track_info();
    const PlaybackState st = state_.load(std::memory_order_acquire);
    const double pos = position_sec_.load(std::memory_order_relaxed);

    std::ostringstream js;
    js << "{\n";
    js << "  \"state\": \"" << state_to_string(st) << "\",\n";
    js << "  \"positionSeconds\": " << pos << ",\n";
    js << "  \"durationSeconds\": " << info.duration_seconds() << ",\n";
    js << "  \"container\": \"" << info.container_name() << "\",\n";
    js << "  \"dsdLabel\": \"" << info.dsd_label() << "\",\n";
    js << "  \"dsdSampleRate\": " << info.dsd_sample_rate << ",\n";
    js << "  \"dopPcmRate\": " << info.dop_pcm_rate() << ",\n";
    js << "  \"nativeDsd\": " << (using_native_dsd_.load(std::memory_order_relaxed) ? "true" : "false") << ",\n";
    js << "  \"channels\": " << info.channels << "\n";
    js << "}";
    return js.str();
}

std::string DsdPlayer::sacd_album_json() const {
    std::lock_guard<std::mutex> lock(info_mutex_);
    if (!reader_ || track_info_.container != DsdContainerType::SACD_ISO) {
        return "";
    }
    const auto* iso = static_cast<const SacdIsoReader*>(reader_.get());
    return iso->album_metadata().to_json(iso->active_track_index());
}

} // namespace hifi::dsd
