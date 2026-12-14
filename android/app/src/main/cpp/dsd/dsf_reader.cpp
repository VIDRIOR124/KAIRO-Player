// ═══════════════════════════════════════════════════════════════════════
// dsf_reader.cpp — Implementación del lector Sony DSF (.dsf)
// ═══════════════════════════════════════════════════════════════════════

#include "dsf_reader.h"
#include "logging.h"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <unistd.h>

namespace hifi::dsd {

namespace {

// Estructuras packed de cabecera DSF (Little-Endian)
struct __attribute__((packed)) DsfDsdChunk {
    char     id[4];             // "DSD "
    uint64_t chunk_size;        // 28
    uint64_t total_file_size;
    uint64_t metadata_offset;   // Offset ID3v2 (0 si no hay)
};
static_assert(sizeof(DsfDsdChunk) == 28);

struct __attribute__((packed)) DsfFmtChunk {
    char     id[4];                  // "fmt "
    uint64_t chunk_size;             // 52
    uint32_t format_version;         // 1
    uint32_t format_id;              // 0 = DSD raw
    uint32_t channel_type;           // 1=mono, 2=stereo, ...
    uint32_t channel_num;            // 1..6
    uint32_t sampling_frequency;     // 2822400, 5644800, ...
    uint32_t bits_per_sample;        // 1 (LSB-first) o 8 (MSB-first)
    uint64_t sample_count;           // Muestras de 1 bit por canal
    uint32_t block_size_per_channel; // 4096
    uint32_t reserved;               // 0
};
static_assert(sizeof(DsfFmtChunk) == 52);

struct __attribute__((packed)) DsfDataHeader {
    char     id[4];       // "data"
    uint64_t chunk_size;  // 12 + payload_bytes
};
static_assert(sizeof(DsfDataHeader) == 12);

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
        if (n == 0) {
            return false;
        }
        ptr       += n;
        pos       += static_cast<uint64_t>(n);
        remaining -= static_cast<size_t>(n);
    }
    return true;
}

} // anonymous namespace

DsfReader::~DsfReader() {
    close();
}

bool DsfReader::open(int fd) {
    close();

    if (fd < 0) {
        LOGE("DsfReader::open: invalid fd=%d", fd);
        return false;
    }

    fd_ = dup(fd);
    if (fd_ < 0) {
        LOGE("DsfReader::open: dup(fd=%d) failed: %s", fd, strerror(errno));
        return false;
    }

    // 1. Leer DSD chunk (offset 0)
    DsfDsdChunk dsd_chunk{};
    if (!pread_exact(fd_, &dsd_chunk, sizeof(dsd_chunk), 0)) {
        LOGE("DsfReader: failed to read DSD chunk");
        close();
        return false;
    }

    if (std::memcmp(dsd_chunk.id, "DSD ", 4) != 0 || dsd_chunk.chunk_size < sizeof(DsfDsdChunk)) {
        LOGE("DsfReader: invalid DSD chunk signature or size (%llu)",
             static_cast<unsigned long long>(dsd_chunk.chunk_size));
        close();
        return false;
    }

    // 2. Leer fmt chunk
    const uint64_t fmt_offset = dsd_chunk.chunk_size;
    DsfFmtChunk fmt_chunk{};
    if (!pread_exact(fd_, &fmt_chunk, sizeof(fmt_chunk), fmt_offset)) {
        LOGE("DsfReader: failed to read fmt chunk");
        close();
        return false;
    }

    if (std::memcmp(fmt_chunk.id, "fmt ", 4) != 0 || fmt_chunk.chunk_size < sizeof(DsfFmtChunk)) {
        LOGE("DsfReader: invalid fmt chunk");
        close();
        return false;
    }

    if (fmt_chunk.format_version != 1 || fmt_chunk.format_id != 0) {
        LOGE("DsfReader: unsupported DSF format version=%u id=%u",
             fmt_chunk.format_version, fmt_chunk.format_id);
        close();
        return false;
    }

    if (fmt_chunk.channel_num == 0 || fmt_chunk.channel_num > 8 ||
        fmt_chunk.block_size_per_channel == 0 ||
        (fmt_chunk.block_size_per_channel % 2) != 0 ||
        fmt_chunk.sampling_frequency == 0)
    {
        LOGE("DsfReader: invalid stream parameters (ch=%u, block=%u, rate=%u)",
             fmt_chunk.channel_num, fmt_chunk.block_size_per_channel,
             fmt_chunk.sampling_frequency);
        close();
        return false;
    }

    // 3. Leer data chunk header
    const uint64_t data_hdr_offset = fmt_offset + fmt_chunk.chunk_size;
    DsfDataHeader data_hdr{};
    if (!pread_exact(fd_, &data_hdr, sizeof(data_hdr), data_hdr_offset)) {
        LOGE("DsfReader: failed to read data chunk header");
        close();
        return false;
    }

    if (std::memcmp(data_hdr.id, "data", 4) != 0 || data_hdr.chunk_size <= sizeof(DsfDataHeader)) {
        LOGE("DsfReader: invalid data chunk header");
        close();
        return false;
    }

    info_ = {};
    info_.container              = DsdContainerType::DSF;
    info_.dsd_sample_rate        = fmt_chunk.sampling_frequency;
    info_.channels               = fmt_chunk.channel_num;
    info_.bits_per_sample        = fmt_chunk.bits_per_sample;
    info_.lsb_first              = (fmt_chunk.bits_per_sample == 1);
    info_.block_size_per_channel = fmt_chunk.block_size_per_channel;
    info_.data_offset            = data_hdr_offset + sizeof(DsfDataHeader);
    info_.data_size_bytes        = data_hdr.chunk_size - sizeof(DsfDataHeader);
    info_.total_samples_per_ch   = fmt_chunk.sample_count;
    info_.is_compressed_dst      = false;

    total_dop_frames_   = info_.total_samples_per_ch / 16u;
    current_dop_frame_  = 0;
    loaded_block_index_ = UINT64_MAX;
    block_byte_cursor_  = 0;

    const size_t super_block_bytes =
        static_cast<size_t>(info_.block_size_per_channel) * info_.channels;
    block_buffer_.assign(super_block_bytes, 0);

    LOGI("DSF opened: %s (%u Hz -> DoP %u Hz), %u ch, %s, block=%u B, duration=%.2f s",
         info_.dsd_label().c_str(),
         info_.dsd_sample_rate,
         info_.dop_pcm_rate(),
         info_.channels,
         info_.lsb_first ? "LSB-first" : "MSB-first",
         info_.block_size_per_channel,
         info_.duration_seconds());

    return true;
}

void DsfReader::close() {
    if (fd_ >= 0) {
        ::close(fd_);
        fd_ = -1;
    }
    block_buffer_.clear();
    loaded_block_index_ = UINT64_MAX;
    current_dop_frame_  = 0;
    total_dop_frames_   = 0;
    block_byte_cursor_  = 0;
}

bool DsfReader::load_block(uint64_t block_index) {
    if (fd_ < 0) return false;
    if (loaded_block_index_ == block_index) return true;

    const uint64_t super_block_bytes =
        static_cast<uint64_t>(info_.block_size_per_channel) * info_.channels;
    const uint64_t byte_offset = block_index * super_block_bytes;

    if (byte_offset >= info_.data_size_bytes) {
        return false;
    }

    const size_t to_read = static_cast<size_t>(
        std::min<uint64_t>(super_block_bytes, info_.data_size_bytes - byte_offset));

    if (!pread_exact(fd_, block_buffer_.data(), to_read, info_.data_offset + byte_offset)) {
        LOGW("DsfReader::load_block(%llu) failed", static_cast<unsigned long long>(block_index));
        return false;
    }

    if (to_read < super_block_bytes) {
        std::memset(block_buffer_.data() + to_read, 0x69,
                    static_cast<size_t>(super_block_bytes) - to_read);
    }

    loaded_block_index_ = block_index;
    return true;
}

size_t DsfReader::read_dop_pairs_msb(uint8_t* dst, size_t dop_frames_requested) {
    if (fd_ < 0 || dst == nullptr || dop_frames_requested == 0 ||
        current_dop_frame_ >= total_dop_frames_)
    {
        return 0;
    }

    const uint32_t ch_count    = info_.channels;
    const uint32_t blk_size    = info_.block_size_per_channel;
    const bool     reverse_bit = info_.lsb_first;

    const uint64_t remaining_frames = total_dop_frames_ - current_dop_frame_;
    const size_t   target_frames    = static_cast<size_t>(
        std::min<uint64_t>(dop_frames_requested, remaining_frames));

    size_t produced = 0;
    uint8_t* out = dst;

    while (produced < target_frames) {
        const uint64_t byte_pos_per_ch = current_dop_frame_ * 2u;
        const uint64_t block_idx       = byte_pos_per_ch / blk_size;
        const size_t   in_block_offset = static_cast<size_t>(byte_pos_per_ch % blk_size);

        if (!load_block(block_idx)) {
            break;
        }

        const size_t frames_left_in_block = (blk_size - in_block_offset) / 2u;
        const size_t chunk_frames = std::min<size_t>(
            target_frames - produced, frames_left_in_block);

        for (size_t f = 0; f < chunk_frames; ++f) {
            const size_t byte_off = in_block_offset + (f * 2u);
            for (uint32_t ch = 0; ch < ch_count; ++ch) {
                const uint8_t* ch_base = block_buffer_.data() + (static_cast<size_t>(ch) * blk_size);
                const uint8_t raw0 = ch_base[byte_off + 0];
                const uint8_t raw1 = ch_base[byte_off + 1];

                if (reverse_bit) {
                    out[0] = kBitReverseLut[raw0];
                    out[1] = kBitReverseLut[raw1];
                } else {
                    out[0] = raw0;
                    out[1] = raw1;
                }
                out += 2;
            }
        }

        produced           += chunk_frames;
        current_dop_frame_ += chunk_frames;
    }

    return produced;
}

bool DsfReader::seek_seconds(double seconds) {
    if (fd_ < 0 || info_.dsd_sample_rate == 0) return false;

    const double clamped = std::clamp(seconds, 0.0, info_.duration_seconds());
    const uint64_t target_frame = static_cast<uint64_t>(
        clamped * static_cast<double>(info_.dop_pcm_rate()));

    current_dop_frame_ = std::min<uint64_t>(target_frame, total_dop_frames_);
    block_byte_cursor_ = static_cast<size_t>(
        (current_dop_frame_ * 2u) % info_.block_size_per_channel);
    return true;
}

double DsfReader::current_position_seconds() const noexcept {
    if (info_.dop_pcm_rate() == 0) return 0.0;
    return static_cast<double>(current_dop_frame_) /
           static_cast<double>(info_.dop_pcm_rate());
}

} // namespace hifi::dsd
