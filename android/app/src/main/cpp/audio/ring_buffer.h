#pragma once
// ═══════════════════════════════════════════════════════════════════════
// ring_buffer.h — Ring Buffer Circular SPSC Lock-Free (Wait-Free)
// ═══════════════════════════════════════════════════════════════════════
//
// Diseñado específicamente para audio en tiempo real Bit-Perfect / DSD:
//  - Single-Producer (decodificador de archivo / DoP packer)
//  - Single-Consumer (hilo USB isócrono de tiempo real)
//  - Cero locks, cero syscalls, cero allocaciones dinámicas en operación.
//  - Indexado en FRAMES con capacidad potencia de 2 (std::bit_ceil):
//      * Evita divisiones enteras (ej. / 6 en 24-bit estéreo) en el hot path.
//      * Garantiza que ningún frame L/R o trama DoP se parta a la mitad.
//  - Índices atómicos monotónicos de 64 bits alineados a líneas de caché
//    separadas (64 bytes) con caché local de posición para eliminar
//    false sharing y minimizar tráfico de coherencia entre núcleos.
// ═══════════════════════════════════════════════════════════════════════

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace hifi::audio {

class LockFreeRingBuffer {
public:
#if defined(__aarch64__)
    static constexpr size_t kCacheLineSize = 128;
#else
    static constexpr size_t kCacheLineSize = 64;
#endif

    static_assert(std::atomic<uint64_t>::is_always_lock_free,
                  "64-bit atomics must be lock-free on target architecture");

    LockFreeRingBuffer() = default;
    ~LockFreeRingBuffer() = default;

    LockFreeRingBuffer(const LockFreeRingBuffer&) = delete;
    LockFreeRingBuffer& operator=(const LockFreeRingBuffer&) = delete;

    /**
     * Pre-asigna el buffer para un formato de frame específico.
     * Debe llamarse ANTES de iniciar los hilos productor/consumidor.
     *
     * @param min_frames  Capacidad mínima deseada en frames (se redondea a
     *                    la siguiente potencia de 2).
     * @param frame_bytes Tamaño exacto de 1 frame en bytes
     *                    (ej: 2ch * 4B subslot = 8 bytes/frame).
     * @return true si la memoria se reservó correctamente.
     */
    bool init(size_t min_frames, size_t frame_bytes);

    /**
     * Reinicia los punteros a cero. Llamar solo cuando ambos hilos
     * estén detenidos.
     */
    void reset() noexcept;

    /**
     * [PRODUCTOR] Escribe hasta `frame_count` frames desde `src`.
     * Wait-free: nunca bloquea; devuelve cuántos frames cupieron realmente.
     */
    size_t write_frames(const void* src, size_t frame_count) noexcept;

    /**
     * [CONSUMIDOR - RT THREAD] Lee hasta `frame_count` frames hacia `dst`.
     * Wait-free: nunca bloquea; devuelve cuántos frames había disponibles.
     */
    size_t read_frames(void* dst, size_t frame_count) noexcept;

    /** Frames disponibles para leer actualmente (aproximado/instantáneo). */
    [[nodiscard]] size_t available_to_read() const noexcept;

    /** Espacio libre en frames para escribir actualmente. */
    [[nodiscard]] size_t available_to_write() const noexcept;

    /** Nivel de llenado [0.0f .. 1.0f] para telemetría UI. */
    [[nodiscard]] float fill_ratio() const noexcept;

    [[nodiscard]] size_t capacity_frames() const noexcept { return capacity_frames_; }
    [[nodiscard]] size_t frame_bytes() const noexcept { return frame_bytes_; }

private:
    size_t capacity_frames_ = 0;
    size_t frame_mask_      = 0;
    size_t frame_bytes_     = 0;
    std::vector<uint8_t> storage_;

    // Línea de caché exclusiva del PRODUCTOR
    alignas(kCacheLineSize) std::atomic<uint64_t> write_pos_{0};
    uint64_t cached_read_pos_ = 0;

    // Línea de caché exclusiva del CONSUMIDOR
    alignas(kCacheLineSize) std::atomic<uint64_t> read_pos_{0};
    uint64_t cached_write_pos_ = 0;
};

} // namespace hifi::audio
