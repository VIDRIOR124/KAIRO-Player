// ═══════════════════════════════════════════════════════════════════════
// wav_player.cpp — Implementación del Reproductor WAV PCM Bit-Perfect
// ═══════════════════════════════════════════════════════════════════════

#include "wav_player.h"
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

constexpr size_t kWavChunkFrames = 2048;

// GUID estándar KSDATAFORMAT_SUBTYPE_PCM (00000001-0000-0010-8000-00aa00389b71)
constexpr uint8_t kPcmSubformatGuid[16] = {
    0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x10, 0x00,
    0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71
};

bool pread_exact(int fd, void* dst, size_t len, uint64_t offset) {
    auto* ptr = static_cast<uint8_t*>(dst);
    size_t remaining = len;
    uint64_t pos = offset;

    while (remaining > 0) {
        const ssize_t n = pread(fd, ptr, remaining, static_cast<off_t>(pos));
        if (n < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (n == 0) return false;
        ptr       += n;
        pos       += static_cast<uint64_t>(n);
        remaining -= static_cast<size_t>(n);
    }
    return true;
}

uint16_t read_le16(const uint8_t* p) noexcept {
    return static_cast<uint16_t>(p[0] | (static_cast<uint16_t>(p[1]) << 8));
}

uint32_t read_le32(const uint8_t* p) noexcept {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

const char* state_str(WavPlayer::State s) noexcept {
    switch (s) {
        case WavPlayer::State::IDLE:    return "IDLE";
        case WavPlayer::State::PLAYING: return "PLAYING";
        case WavPlayer::State::PAUSED:  return "PAUSED";
        case WavPlayer::State::ENDED:   return "ENDED";
        case WavPlayer::State::ERROR:   return "ERROR";
        default:                        return "IDLE";
    }
}

} // anonymous namespace

std::string WavTrackInfo::to_json() const {
    std::ostringstream js;
    js << "{\n";
    js << "  \"container\": \"WAV\",\n";
    js << "  \"sampleRate\": " << sample_rate << ",\n";
    js << "  \"channels\": " << channels << ",\n";
    js << "  \"bitsPerSample\": " << bits_per_sample << ",\n";
    js << "  \"durationSeconds\": " << duration_seconds() << ",\n";
    js << "  \"totalFrames\": " << total_frames << "\n";
    js << "}";
    return js.str();
}

WavPlayer::~WavPlayer() {
    stop();
}

bool WavPlayer::parse_wav_headers(int fd, WavTrackInfo& out) {
    uint8_t riff_hdr[12]{};
    if (!pread_exact(fd, riff_hdr, sizeof(riff_hdr), 0)) {
        LOGE("WavPlayer: failed to read RIFF header");
        return false;
    }

    if (std::memcmp(riff_hdr, "RIFF", 4) != 0 || std::memcmp(riff_hdr + 8, "WAVE", 4) != 0) {
        LOGE("WavPlayer: not a valid RIFF/WAVE file");
        return false;
    }

    const off_t file_size_off = lseek(fd, 0, SEEK_END);
    const uint64_t file_size = (file_size_off > 0) ? static_cast<uint64_t>(file_size_off) : 0;

    uint64_t cursor = 12;
    bool found_fmt = false;
    bool found_data = false;
    out = {};

    while (cursor + 8 <= file_size) {
        uint8_t ch_hdr[8]{};
        if (!pread_exact(fd, ch_hdr, 8, cursor)) break;

        const uint32_t ch_size = read_le32(ch_hdr + 4);
        const uint64_t data_pos = cursor + 8;

        if (std::memcmp(ch_hdr, "fmt ", 4) == 0 && ch_size >= 16) {
            std::vector<uint8_t> fmt(std::min<uint32_t>(ch_size, 64), 0);
            if (!pread_exact(fd, fmt.data(), fmt.size(), data_pos)) {
                return false;
            }

            const uint16_t audio_format = read_le16(fmt.data() + 0);
            const uint16_t channels     = read_le16(fmt.data() + 2);
            const uint32_t sample_rate  = read_le32(fmt.data() + 4);
            const uint16_t block_align  = read_le16(fmt.data() + 12);
            const uint16_t bits_per_smp = read_le16(fmt.data() + 14);

            bool is_pcm = (audio_format == 1);
            if (audio_format == 0xFFFE && fmt.size() >= 40) {
                is_pcm = (std::memcmp(fmt.data() + 24, kPcmSubformatGuid, 16) == 0);
            }

            if (!is_pcm) {
                LOGE("WavPlayer: unsupported WAV format code 0x%04X (only integer PCM)", audio_format);
                return false;
            }

            const uint8_t bytes_per_sample = (channels > 0)
                ? static_cast<uint8_t>(block_align / channels)
                : static_cast<uint8_t>((bits_per_smp + 7) / 8);

            if (channels == 0 || channels > 8 || sample_rate == 0 ||
                bytes_per_sample < 2 || bytes_per_sample > 4)
            {
                LOGE("WavPlayer: invalid PCM params (ch=%u, sr=%u, bps=%u, Bps=%u)",
                     channels, sample_rate, bits_per_smp, bytes_per_sample);
                return false;
            }

            out.sample_rate      = sample_rate;
            out.channels         = channels;
            out.bits_per_sample  = bits_per_smp;
            out.bytes_per_sample = bytes_per_sample;
            found_fmt = true;
        } else if (std::memcmp(ch_hdr, "data", 4) == 0) {
            out.data_offset     = data_pos;
            out.data_size_bytes = std::min<uint64_t>(ch_size, file_size - data_pos);
            found_data = true;
            break;
        }

        const uint64_t padded = static_cast<uint64_t>(ch_size) + (ch_size & 1u);
        if (data_pos + padded <= cursor) break;
        cursor = data_pos + padded;
    }

    if (!found_fmt || !found_data) {
        LOGE("WavPlayer: missing fmt or data chunk");
        return false;
    }

    const uint64_t frame_bytes = static_cast<uint64_t>(out.channels) * out.bytes_per_sample;
    out.total_frames = (frame_bytes > 0) ? (out.data_size_bytes / frame_bytes) : 0;

    LOGI("WAV opened: %u Hz / %u-bit (%uB) / %u ch, duration=%.2f s",
         out.sample_rate, out.bits_per_sample, out.bytes_per_sample,
         out.channels, out.duration_seconds());

    return out.total_frames > 0;
}

bool WavPlayer::play(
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
        LOGE("WavPlayer: dup(fd=%d) failed: %s", file_fd, strerror(errno));
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    WavTrackInfo parsed{};
    if (!parse_wav_headers(dup_fd, parsed)) {
        ::close(dup_fd);
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    StreamRequest req{};
    req.sample_rate = parsed.sample_rate;
    req.bit_depth   = static_cast<uint8_t>(parsed.bits_per_sample);
    req.channels    = static_cast<uint8_t>(parsed.channels);
    req.is_dop      = false;
    req.is_dsd_raw  = false;

    if (!engine.start_stream(device, caps, ac_interface_num, req)) {
        LOGE("WavPlayer: AudioEngine failed to start PCM stream at %u Hz", parsed.sample_rate);
        ::close(dup_fd);
        state_.store(State::ERROR, std::memory_order_release);
        return false;
    }

    {
        std::lock_guard<std::mutex> lock(info_mutex_);
        info_ = parsed;
    }

    file_fd_ = dup_fd;
    engine_  = &engine;
    stop_requested_.store(false, std::memory_order_release);
    paused_.store(false, std::memory_order_release);
    seek_pending_.store(false, std::memory_order_release);
    position_sec_.store(0.0, std::memory_order_relaxed);
    state_.store(State::PLAYING, std::memory_order_release);

    decode_thread_ = std::thread(&WavPlayer::decode_loop, this);
    return true;
}

void WavPlayer::set_paused(bool paused) noexcept {
    const auto cur = state_.load(std::memory_order_acquire);
    if (cur != State::PLAYING && cur != State::PAUSED) return;
    paused_.store(paused, std::memory_order_release);
    state_.store(paused ? State::PAUSED : State::PLAYING, std::memory_order_release);
}

bool WavPlayer::seek(double seconds) noexcept {
    if (!is_active()) return false;
    seek_target_sec_.store(seconds, std::memory_order_relaxed);
    seek_pending_.store(true, std::memory_order_release);
    return true;
}

void WavPlayer::stop() {
    stop_requested_.store(true, std::memory_order_release);
    paused_.store(false, std::memory_order_release);

    if (decode_thread_.joinable()) {
        decode_thread_.join();
    }

    if (engine_ != nullptr) {
        engine_->stop_stream();
        engine_ = nullptr;
    }

    if (file_fd_ >= 0) {
        ::close(file_fd_);
        file_fd_ = -1;
    }

    position_sec_.store(0.0, std::memory_order_relaxed);
    state_.store(State::IDLE, std::memory_order_release);
}

void WavPlayer::decode_loop() {
    pthread_setname_np(pthread_self(), "HiFiWavDecode");

    const size_t frame_bytes = static_cast<size_t>(info_.channels) * info_.bytes_per_sample;
    std::vector<uint8_t> pcm_buf(kWavChunkFrames * frame_bytes, 0);
    std::vector<uint8_t> silence_buf(512 * frame_bytes, 0);

    uint64_t current_frame = 0;

    auto push_pcm = [&](const uint8_t* data, size_t frames) -> bool {
        size_t sent = 0;
        while (sent < frames &&
               !stop_requested_.load(std::memory_order_acquire) &&
               engine_->is_running())
        {
            const size_t n = engine_->write_pcm_frames(
                data + (sent * frame_bytes),
                frames - sent,
                info_.bytes_per_sample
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
            const double target = std::clamp(
                seek_target_sec_.load(std::memory_order_relaxed),
                0.0, info_.duration_seconds());
            current_frame = std::min<uint64_t>(
                static_cast<uint64_t>(target * static_cast<double>(info_.sample_rate)),
                info_.total_frames);
            position_sec_.store(
                static_cast<double>(current_frame) / static_cast<double>(info_.sample_rate),
                std::memory_order_relaxed);
        }

        if (paused_.load(std::memory_order_acquire)) {
            (void)push_pcm(silence_buf.data(), 512);
            continue;
        }

        if (current_frame >= info_.total_frames) {
            if (!stop_requested_.load(std::memory_order_acquire)) {
                position_sec_.store(info_.duration_seconds(), std::memory_order_relaxed);
                state_.store(State::ENDED, std::memory_order_release);
            }
            break;
        }

        const size_t to_read_frames = static_cast<size_t>(
            std::min<uint64_t>(kWavChunkFrames, info_.total_frames - current_frame));
        const uint64_t file_off = info_.data_offset + (current_frame * frame_bytes);

        if (!pread_exact(file_fd_, pcm_buf.data(), to_read_frames * frame_bytes, file_off)) {
            state_.store(State::ERROR, std::memory_order_release);
            break;
        }

        if (!push_pcm(pcm_buf.data(), to_read_frames)) {
            break;
        }

        current_frame += to_read_frames;
        position_sec_.store(
            static_cast<double>(current_frame) / static_cast<double>(info_.sample_rate),
            std::memory_order_relaxed);
    }
}

WavTrackInfo WavPlayer::current_track_info() const {
    std::lock_guard<std::mutex> lock(info_mutex_);
    return info_;
}

std::string WavPlayer::status_json() const {
    const WavTrackInfo info = current_track_info();
    const State st = state_.load(std::memory_order_acquire);
    const double pos = position_sec_.load(std::memory_order_relaxed);

    std::ostringstream js;
    js << "{\n";
    js << "  \"state\": \"" << state_str(st) << "\",\n";
    js << "  \"positionSeconds\": " << pos << ",\n";
    js << "  \"durationSeconds\": " << info.duration_seconds() << ",\n";
    js << "  \"container\": \"WAV\",\n";
    js << "  \"sampleRate\": " << info.sample_rate << ",\n";
    js << "  \"bitsPerSample\": " << info.bits_per_sample << ",\n";
    js << "  \"channels\": " << info.channels << "\n";
    js << "}";
    return js.str();
}

} // namespace hifi::audio
