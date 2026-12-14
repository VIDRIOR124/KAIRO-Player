// ═══════════════════════════════════════════════════════════════════════
// ring_buffer.cpp — Implementación SPSC Lock-Free Ring Buffer
// ═══════════════════════════════════════════════════════════════════════

#include "ring_buffer.h"
#include "logging.h"

#include <algorithm>
#include <bit>
#include <cstring>

namespace hifi::audio {

bool LockFreeRingBuffer::init(size_t min_frames, size_t frame_bytes) {
    if (min_frames == 0 || frame_bytes == 0) {
        LOGE("LockFreeRingBuffer::init invalid args (frames=%zu, frame_bytes=%zu)",
             min_frames, frame_bytes);
        return false;
    }

    // Asegurar al menos 256 frames y redondear a potencia de 2 (C++20 std::bit_ceil)
    const size_t clamped = std::max<size_t>(min_frames, 256);
    const size_t pow2_frames = std::bit_ceil(clamped);
    const size_t total_bytes = pow2_frames * frame_bytes;

    storage_.assign(total_bytes, 0);
    capacity_frames_ = pow2_frames;
    frame_mask_      = pow2_frames - 1;
    frame_bytes_     = frame_bytes;

    reset();

    LOGI("RingBuffer initialized: %zu frames x %zu B = %zu KB (lock-free SPSC)",
         capacity_frames_, frame_bytes_, total_bytes / 1024);
    return true;
}

void LockFreeRingBuffer::reset() noexcept {
    write_pos_.store(0, std::memory_order_relaxed);
    read_pos_.store(0, std::memory_order_relaxed);
    cached_read_pos_  = 0;
    cached_write_pos_ = 0;
    if (!storage_.empty()) {
        std::memset(storage_.data(), 0, storage_.size());
    }
}

size_t LockFreeRingBuffer::write_frames(const void* src, size_t frame_count) noexcept {
    if (frame_count == 0 || capacity_frames_ == 0 || src == nullptr) {
        return 0;
    }

    const uint64_t w = write_pos_.load(std::memory_order_relaxed);
    uint64_t free_frames = capacity_frames_ - (w - cached_read_pos_);

    if (free_frames < frame_count) {
        // Solo consultamos el atómico del consumidor cuando la caché local no alcanza
        cached_read_pos_ = read_pos_.load(std::memory_order_acquire);
        free_frames = capacity_frames_ - (w - cached_read_pos_);
        if (free_frames == 0) {
            return 0;
        }
    }

    const size_t to_write = std::min<size_t>(frame_count, static_cast<size_t>(free_frames));
    const size_t write_idx = static_cast<size_t>(w) & frame_mask_;
    const size_t first_frames = std::min<size_t>(to_write, capacity_frames_ - write_idx);
    const size_t second_frames = to_write - first_frames;

    const auto* src_bytes = static_cast<const uint8_t*>(src);
    uint8_t* dst_base = storage_.data();

    std::memcpy(
        dst_base + (write_idx * frame_bytes_),
        src_bytes,
        first_frames * frame_bytes_
    );

    if (second_frames > 0) {
        std::memcpy(
            dst_base,
            src_bytes + (first_frames * frame_bytes_),
            second_frames * frame_bytes_
        );
    }

    // Publicar los frames escritos con semántica release
    write_pos_.store(w + to_write, std::memory_order_release);
    return to_write;
}

size_t LockFreeRingBuffer::read_frames(void* dst, size_t frame_count) noexcept {
    if (frame_count == 0 || capacity_frames_ == 0 || dst == nullptr) {
        return 0;
    }

    const uint64_t r = read_pos_.load(std::memory_order_relaxed);
    uint64_t avail_frames = cached_write_pos_ - r;

    if (avail_frames < frame_count) {
        // Solo consultamos el atómico del productor cuando la caché local no alcanza
        cached_write_pos_ = write_pos_.load(std::memory_order_acquire);
        avail_frames = cached_write_pos_ - r;
        if (avail_frames == 0) {
            return 0;
        }
    }

    const size_t to_read = std::min<size_t>(frame_count, static_cast<size_t>(avail_frames));
    const size_t read_idx = static_cast<size_t>(r) & frame_mask_;
    const size_t first_frames = std::min<size_t>(to_read, capacity_frames_ - read_idx);
    const size_t second_frames = to_read - first_frames;

    const uint8_t* src_base = storage_.data();
    auto* dst_bytes = static_cast<uint8_t*>(dst);

    std::memcpy(
        dst_bytes,
        src_base + (read_idx * frame_bytes_),
        first_frames * frame_bytes_
    );

    if (second_frames > 0) {
        std::memcpy(
            dst_bytes + (first_frames * frame_bytes_),
            src_base,
            second_frames * frame_bytes_
        );
    }

    // Publicar consumo con semántica release
    read_pos_.store(r + to_read, std::memory_order_release);
    return to_read;
}

size_t LockFreeRingBuffer::available_to_read() const noexcept {
    const uint64_t w = write_pos_.load(std::memory_order_acquire);
    const uint64_t r = read_pos_.load(std::memory_order_acquire);
    return static_cast<size_t>(w - r);
}

size_t LockFreeRingBuffer::available_to_write() const noexcept {
    return capacity_frames_ - available_to_read();
}

float LockFreeRingBuffer::fill_ratio() const noexcept {
    if (capacity_frames_ == 0) return 0.0f;
    return static_cast<float>(available_to_read()) /
           static_cast<float>(capacity_frames_);
}

} // namespace hifi::audio
