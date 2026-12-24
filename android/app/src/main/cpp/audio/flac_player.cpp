// ═══════════════════════════════════════════════════════════════════════
// flac_player.cpp — Implementación FLAC Bit-Perfect con dr_flac
// ═══════════════════════════════════════════════════════════════════════

#define DR_FLAC_IMPLEMENTATION
#define DR_FLAC_NO_STDIO
#include "third_party/dr_flac.h"

#include "flac_player.h"
#include "logging.h"

#include <algorithm>
#include <cerrno>
#include <chrono>
#include <cstring>
#include <pthread.h>
#include <sstream>
#include <unistd.h>
#include <vector>

namespace hifi::audio {

namespace {

constexpr size_t kFlacChunkFrames = 2048;

const char* state_str(FlacPlayer::State s) noexcept {
    switch (s) {
        case FlacPlayer::State::IDLE:    return "IDLE";
        case FlacPlayer::State::PLAYING: return "PLAYING";
        case FlacPlayer::State::PAUSED:  return "PAUSED";
        case FlacPlayer::State::ENDED:   return "ENDED";
        case FlacPlayer::State::ERROR:   return "ERROR";
        default:                         return "IDLE";
    }
}

} // anonymous namespace

std::string FlacTrackInfo::to_json() const {
    std::ostringstream js;
    js << "{\n";
    js << "  \"container\": \"FLAC\",\n";
    js << "  \"sampleRate\": " << sample_rate << ",\n";
    js << "  \"channels\": " << static_cast<int>(channels) << ",\n";
    js << "  \"bitsPerSample\": " << static_cast<int>(bits_per_sample) << ",\n";
    js << "  \"durationSeconds\": " << duration_seconds() << ",\n";
    js << "  \"totalFrames\": " << total_frames << "\n";
    js << "}";
    return js.str();
}

FlacPlayer::~FlacPlayer() {
    stop();
}

bool FlacPlayer::play(
    int file_fd,
    usb::UsbDevice& device,
    const uac2::DeviceCapabilities& caps,
    uint8_t ac_interface_num,
    AudioEngine& engine)
{
    stop();

    if (file_fd < 0) return false;
    const int dup_fd = dup(file_fd);
    if (dup_fd < 0) {
        LOGE("FlacPlayer: dup(fd=%d) failed: %s", file_fd, strerror(errno));
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    const off_t end_off = lseek(dup_fd, 0, SEEK_END);
    if (end_off <= 0) {
        LOGE("FlacPlayer: empty or non-seekable fd");
        ::close(dup_fd);
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    stream_ctx_.fd   = dup_fd;
    stream_ctx_.size = static_cast<uint64_t>(end_off);
    stream_ctx_.pos  = 0;

    auto on_read = [](void* pUserData, void* pBufferOut, size_t bytesToRead) -> size_t {
        auto* ctx = static_cast<FdStreamContext*>(pUserData);
        if (ctx->pos >= ctx->size || bytesToRead == 0) return 0;

        const size_t max_avail = static_cast<size_t>(
            std::min<uint64_t>(bytesToRead, ctx->size - ctx->pos));
        auto* dst = static_cast<uint8_t*>(pBufferOut);
        size_t total = 0;

        while (total < max_avail) {
            const ssize_t n = pread(
                ctx->fd,
                dst + total,
                max_avail - total,
                static_cast<off_t>(ctx->pos + total)
            );
            if (n < 0) {
                if (errno == EINTR) continue;
                break;
            }
            if (n == 0) break;
            total += static_cast<size_t>(n);
        }
        ctx->pos += total;
        return total;
    };

    auto on_seek = [](void* pUserData, int offset, drflac_seek_origin origin) -> drflac_bool32 {
        auto* ctx = static_cast<FdStreamContext*>(pUserData);
        int64_t target = 0;
        switch (origin) {
            case DRFLAC_SEEK_SET:
                target = offset;
                break;
            case DRFLAC_SEEK_CUR:
                target = static_cast<int64_t>(ctx->pos) + offset;
                break;
            case DRFLAC_SEEK_END:
                target = static_cast<int64_t>(ctx->size) + offset;
                break;
            default:
                return DRFLAC_FALSE;
        }
        if (target < 0 || static_cast<uint64_t>(target) > ctx->size) {
            return DRFLAC_FALSE;
        }
        ctx->pos = static_cast<uint64_t>(target);
        return DRFLAC_TRUE;
    };

    auto on_tell = [](void* pUserData, drflac_int64* pCursor) -> drflac_bool32 {
        auto* ctx = static_cast<FdStreamContext*>(pUserData);
        *pCursor = static_cast<drflac_int64>(ctx->pos);
        return DRFLAC_TRUE;
    };

    drflac* flac = drflac_open(on_read, on_seek, on_tell, &stream_ctx_, nullptr);
    if (flac == nullptr) {
        LOGE("FlacPlayer: drflac_open failed (not a valid FLAC or Ogg-FLAC stream)");
        ::close(stream_ctx_.fd);
        stream_ctx_ = {};
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    if (flac->channels == 0 || flac->channels > 8 ||
        flac->sampleRate == 0 || flac->sampleRate > 1536000 ||
        flac->bitsPerSample < 4 || flac->bitsPerSample > 32 ||
        flac->totalPCMFrameCount > (1ULL << 40)) {
        LOGE("FlacPlayer: invalid/unsupported FLAC header (ch=%u, sr=%u, bits=%u, frames=%llu)",
             flac->channels, flac->sampleRate, flac->bitsPerSample,
             static_cast<unsigned long long>(flac->totalPCMFrameCount));
        drflac_close(flac);
        ::close(stream_ctx_.fd);
        stream_ctx_ = {};
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    FlacTrackInfo parsed{};
    parsed.sample_rate     = flac->sampleRate;
    parsed.channels        = flac->channels;
    parsed.bits_per_sample = flac->bitsPerSample;
    parsed.total_frames    = flac->totalPCMFrameCount;

    StreamRequest req{};
    req.sample_rate = parsed.sample_rate;
    req.bit_depth   = parsed.bits_per_sample;
    req.channels    = parsed.channels;
    req.is_dop      = false;
    req.is_dsd_raw  = false;

    if (!engine.start_stream(device, caps, ac_interface_num, req)) {
        LOGE("FlacPlayer: AudioEngine failed to start PCM stream at %u Hz / %u-bit",
             parsed.sample_rate, parsed.bits_per_sample);
        drflac_close(flac);
        ::close(stream_ctx_.fd);
        stream_ctx_ = {};
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    flac_handle_ = flac;

    {
        std::lock_guard<std::mutex> lock(info_mutex_);
        info_ = parsed;
    }

    engine_ = &engine;
    stop_requested_.store(false, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    seek_pending_.store(false, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_relaxed);
    state_.store(State::PLAYING, std::memory_order_release);

    LOGI("FLAC opened: %u Hz / %u-bit / %u ch, duration=%.2f s",
         parsed.sample_rate, parsed.bits_per_sample, parsed.channels,
         parsed.duration_seconds());

    decode_thread_ = std::thread(&FlacPlayer::decode_loop, this);
    return true;
}

void FlacPlayer::set_paused(bool paused) noexcept {
    const auto cur = state_.load(std::memory_order_acquire);
    if (cur != State::PLAYING && cur != State::PAUSED) return;
    paused_.store(paused, std::memory_order_release);
    state_.store(paused ? State::PAUSED : State::PLAYING, std::memory_order_release);
}

bool FlacPlayer::seek(double seconds) noexcept {
    if (!is_active()) return false;
    seek_target_sec_.store(seconds, std::memory_order_relaxed);
    seek_pending_.store(true, std::memory_order_release);
    return true;
}

void FlacPlayer::stop() {
    stop_requested_.store(true, std::memory_order_release);
    paused_.store(false, std::memory_order_release);

    if (decode_thread_.joinable()) {
        decode_thread_.join();
    }

    if (engine_ != nullptr) {
        engine_->stop_stream();
        engine_ = nullptr;
    }

    if (flac_handle_ != nullptr) {
        drflac_close(static_cast<drflac*>(flac_handle_));
        flac_handle_ = nullptr;
    }

    if (stream_ctx_.fd >= 0) {
        ::close(stream_ctx_.fd);
        stream_ctx_ = {};
    }

    position_sec_.store(0.0, std::memory_order_relaxed);
    state_.store(State::IDLE, std::memory_order_release);
}

void FlacPlayer::decode_loop() {
    pthread_setname_np(pthread_self(), "HiFiFlacDecode");
    auto* flac = static_cast<drflac*>(flac_handle_);

    const uint8_t channels = info_.channels;
    std::vector<drflac_int32> pcm_s32(kFlacChunkFrames * channels, 0);
    std::vector<drflac_int32> silence_s32(512 * channels, 0);

    uint64_t rendered_frames = 0;

    auto push_s32 = [&](const drflac_int32* data, size_t frames) -> bool {
        size_t sent = 0;
        while (sent < frames &&
               !stop_requested_.load(std::memory_order_acquire) &&
               engine_->is_running())
        {
            const size_t n = engine_->write_pcm_frames(
                data + (sent * channels),
                frames - sent,
                sizeof(drflac_int32)
            );
            sent += n;
            if (sent < frames) {
                std::this_thread::sleep_for(std::chrono::milliseconds(3));
            }
        }
        return sent == frames;
    };

    while (!stop_requested_.load(std::memory_order_acquire) && engine_->is_running()) {
        if (seek_pending_.exchange(false, std::memory_order_acq_rel)) {
            const double target = std::max(0.0, seek_target_sec_.load(std::memory_order_relaxed));
            uint64_t target_frame = static_cast<uint64_t>(
                target * static_cast<double>(info_.sample_rate));
            if (info_.total_frames > 0) {
                target_frame = std::min<uint64_t>(target_frame, info_.total_frames);
            }
            if (drflac_seek_to_pcm_frame(flac, target_frame)) {
                rendered_frames = target_frame;
                position_sec_.store(
                    static_cast<double>(rendered_frames) / static_cast<double>(info_.sample_rate),
                    std::memory_order_relaxed);
            }
        }

        if (paused_.load(std::memory_order_acquire)) {
            (void)push_s32(silence_s32.data(), 512);
            continue;
        }

        const drflac_uint64 decoded = drflac_read_pcm_frames_s32(
            flac, kFlacChunkFrames, pcm_s32.data());

        if (decoded == 0) {
            if (!stop_requested_.load(std::memory_order_acquire)) {
                if (info_.total_frames > 0) {
                    position_sec_.store(info_.duration_seconds(), std::memory_order_relaxed);
                }
                state_.store(State::ENDED, std::memory_order_release);
                LOGI("FlacPlayer reached EOF cleanly");
            }
            break;
        }

        if (!push_s32(pcm_s32.data(), static_cast<size_t>(decoded))) {
            break;
        }

        rendered_frames += decoded;
        position_sec_.store(
            static_cast<double>(rendered_frames) / static_cast<double>(info_.sample_rate),
            std::memory_order_relaxed);
    }
}

FlacTrackInfo FlacPlayer::current_track_info() const {
    std::lock_guard<std::mutex> lock(info_mutex_);
    return info_;
}

std::string FlacPlayer::status_json() const {
    const FlacTrackInfo info = current_track_info();
    const State st = state_.load(std::memory_order_acquire);
    const double pos = position_sec_.load(std::memory_order_relaxed);

    std::ostringstream js;
    js << "{\n";
    js << "  \"state\": \"" << state_str(st) << "\",\n";
    js << "  \"positionSeconds\": " << pos << ",\n";
    js << "  \"durationSeconds\": " << info.duration_seconds() << ",\n";
    js << "  \"container\": \"FLAC\",\n";
    js << "  \"sampleRate\": " << info.sample_rate << ",\n";
    js << "  \"bitsPerSample\": " << static_cast<int>(info.bits_per_sample) << ",\n";
    js << "  \"channels\": " << static_cast<int>(info.channels) << "\n";
    js << "}";
    return js.str();
}

} // namespace hifi::audio
