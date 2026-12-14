#pragma once
// ═══════════════════════════════════════════════════════════════════════
// dsd_types.h — Tipos comunes para decodificación DSD (.dsf / .dff) y DoP
// ═══════════════════════════════════════════════════════════════════════

#include <array>
#include <cstddef>
#include <cstdint>
#include <sstream>
#include <string>

namespace hifi::dsd {

enum class DsdContainerType : uint8_t {
    UNKNOWN  = 0,
    DSF      = 1, // Sony DSD Stream File (block-interleaved, LSB-first)
    DFF      = 2, // Philips DSDIFF (byte-interleaved, MSB-first, big-endian)
    SACD_ISO = 3  // Super Audio CD Scarlet Book ISO (Plain DSD / DST Lossless)
};

/**
 * Tabla LUT de 256 bytes para invertir el orden de bits (LSB-first -> MSB-first)
 * en tiempo constante O(1), generada en tiempo de compilación (C++20 constexpr).
 */
constexpr std::array<uint8_t, 256> make_bit_reverse_lut() noexcept {
    std::array<uint8_t, 256> lut{};
    for (size_t i = 0; i < 256; ++i) {
        uint8_t b = static_cast<uint8_t>(i);
        uint8_t r = 0;
        for (int bit = 0; bit < 8; ++bit) {
            r = static_cast<uint8_t>((r << 1) | (b & 1u));
            b >>= 1;
        }
        lut[i] = r;
    }
    return lut;
}

inline constexpr std::array<uint8_t, 256> kBitReverseLut = make_bit_reverse_lut();

/** Metadatos técnicos extraídos de la cabecera del archivo DSD. */
struct DsdTrackInfo {
    DsdContainerType container              = DsdContainerType::UNKNOWN;
    uint32_t         dsd_sample_rate        = 0;     // 2822400 (DSD64), 5644800 (DSD128)...
    uint32_t         channels               = 0;     // Típicamente 2 (estéreo)
    uint32_t         bits_per_sample        = 1;     // 1 = LSB-first (DSF), 8 = MSB-first
    bool             lsb_first              = false;
    uint32_t         block_size_per_channel = 0;     // 4096 en DSF, 0 en DFF
    uint64_t         data_offset            = 0;     // Offset en bytes del payload DSD
    uint64_t         data_size_bytes        = 0;     // Tamaño total del payload DSD
    uint64_t         total_samples_per_ch   = 0;     // Muestras de 1 bit por canal
    bool             is_compressed_dst      = false;

    /** Frecuencia PCM requerida para transportar este stream en DoP v1.1 (fs / 16). */
    [[nodiscard]] uint32_t dop_pcm_rate() const noexcept {
        return dsd_sample_rate / 16u;
    }

    /** Duración total en segundos. */
    [[nodiscard]] double duration_seconds() const noexcept {
        if (dsd_sample_rate == 0) return 0.0;
        return static_cast<double>(total_samples_per_ch) /
               static_cast<double>(dsd_sample_rate);
    }

    /** Etiqueta legible: "DSD64", "DSD128", "DSD256", etc. */
    [[nodiscard]] std::string dsd_label() const {
        if (dsd_sample_rate == 0) return "DSD";
        const uint32_t mult = (dsd_sample_rate % 44100u == 0)
            ? (dsd_sample_rate / 44100u)
            : (dsd_sample_rate / 48000u);
        return "DSD" + std::to_string(mult);
    }

    [[nodiscard]] const char* container_name() const noexcept {
        switch (container) {
            case DsdContainerType::DSF:      return "DSF";
            case DsdContainerType::DFF:      return "DFF";
            case DsdContainerType::SACD_ISO: return "SACD ISO";
            default:                         return "UNKNOWN";
        }
    }

    [[nodiscard]] std::string to_json() const {
        std::ostringstream js;
        js << "{\n";
        js << "  \"container\": \"" << container_name() << "\",\n";
        js << "  \"dsdLabel\": \"" << dsd_label() << "\",\n";
        js << "  \"dsdSampleRate\": " << dsd_sample_rate << ",\n";
        js << "  \"dopPcmRate\": " << dop_pcm_rate() << ",\n";
        js << "  \"channels\": " << channels << ",\n";
        js << "  \"lsbFirst\": " << (lsb_first ? "true" : "false") << ",\n";
        js << "  \"durationSeconds\": " << duration_seconds() << ",\n";
        js << "  \"totalSamplesPerChannel\": " << total_samples_per_ch << "\n";
        js << "}";
        return js.str();
    }
};

/**
 * Interfaz común para lectores de archivos DSD (.dsf y .dff).
 *
 * Entrega pares de bytes DSD ya normalizados en orden MSB-first:
 * Por cada DoP frame (16 bits DSD por canal) y cada canal `ch`:
 *   dst[(frame * channels + ch) * 2 + 0] = dsd_byte_0 (primeras 8 muestras, MSB primero)
 *   dst[(frame * channels + ch) * 2 + 1] = dsd_byte_1 (siguientes 8 muestras, MSB primero)
 */
class DsdReader {
public:
    virtual ~DsdReader() = default;

    /** Abre y valida el archivo a partir de un file descriptor POSIX (duplicado internamente). */
    virtual bool open(int fd) = 0;

    /** Cierra el file descriptor interno. */
    virtual void close() = 0;

    /**
     * Lee hasta `dop_frames_requested` frames DoP (cada frame = 2 bytes * channels)
     * en orden MSB-first listo para DopPacker.
     *
     * @return Número de DoP frames leídos (0 indica EOF o error).
     */
    virtual size_t read_dop_pairs_msb(uint8_t* dst, size_t dop_frames_requested) = 0;

    /** Posiciona el cursor en `seconds` (alineado a frontera de frame DoP). */
    virtual bool seek_seconds(double seconds) = 0;

    /** Posición actual de lectura en segundos. */
    [[nodiscard]] virtual double current_position_seconds() const noexcept = 0;

    [[nodiscard]] virtual const DsdTrackInfo& track_info() const noexcept = 0;
};

} // namespace hifi::dsd
