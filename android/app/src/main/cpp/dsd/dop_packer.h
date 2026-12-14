#pragma once
// ═══════════════════════════════════════════════════════════════════════
// dop_packer.h — Empaquetador DSD over PCM (DoP v1.1)
// ═══════════════════════════════════════════════════════════════════════
//
// Implementa el estándar abierto DoP v1.1:
//  - Cada trama PCM de 24 o 32 bits transporta 16 muestras DSD de 1 bit
//    (2 bytes MSB-first) + 1 byte de marcador de sincronización alternado
//    entre 0x05 y 0xFA en cada trama PCM consecutiva.
//  - DSD64  (2.8224 MHz) -> PCM 176.4 kHz (24/32-bit)
//  - DSD128 (5.6448 MHz) -> PCM 352.8 kHz (24/32-bit)
//  - DSD256 (11.2896 MHz)-> PCM 705.6 kHz (si el DAC lo soporta)
//
// Layout exacto en Little-Endian para UAC2:
//  - subslot_size == 3 (24-bit packed):
//      [0] = dsd_byte_1 (LSBs del payload DSD)
//      [1] = dsd_byte_0 (MSBs del payload DSD, primeros en el tiempo)
//      [2] = marker     (0x05 o 0xFA)
//  - subslot_size == 4 (32-bit MSB-justified):
//      [0] = 0x00       (padding LSB cero)
//      [1] = dsd_byte_1
//      [2] = dsd_byte_0
//      [3] = marker     (0x05 o 0xFA)
// ═══════════════════════════════════════════════════════════════════════

#include <cstddef>
#include <cstdint>

namespace hifi::dsd {

class DopPacker {
public:
    static constexpr uint8_t kMarkerEven   = 0x05;
    static constexpr uint8_t kMarkerOdd    = 0xFA;
    static constexpr uint8_t kDsdSilence   = 0x69; // 01101001b = 0 DC en PDM 1-bit

    DopPacker() = default;

    /** Reinicia el alternador de marcadores a 0x05. */
    void reset() noexcept {
        next_marker_ = kMarkerEven;
    }

    /**
     * Empaqueta `dop_frame_count` frames desde pares DSD MSB-first hacia
     * subslots UAC2 de 3 o 4 bytes (Little-Endian).
     *
     * @param dsd_pairs_msb   Entrada: dop_frame_count * channels * 2 bytes.
     *                        Layout por frame y canal: [dsd_byte_0, dsd_byte_1].
     * @param dst_usb_subslots Salida: dop_frame_count * channels * subslot_bytes.
     * @param dop_frame_count Cantidad de tramas DoP (= tramas PCM).
     * @param channels        Número de canales (típicamente 2).
     * @param subslot_bytes   Tamaño del subslot UAC2 del DAC (3 o 4 bytes).
     * @return Número de frames empaquetados.
     */
    size_t pack(
        const uint8_t* dsd_pairs_msb,
        uint8_t* dst_usb_subslots,
        size_t dop_frame_count,
        uint8_t channels,
        uint8_t subslot_bytes
    ) noexcept;

    /**
     * Genera tramas de silencio DSD válidas en DoP (0x6969 + 0x05/0xFA)
     * para pre-roll / post-roll sin clicks ni pérdida de lock en el DAC.
     */
    size_t pack_silence(
        uint8_t* dst_usb_subslots,
        size_t dop_frame_count,
        uint8_t channels,
        uint8_t subslot_bytes
    ) noexcept;

    [[nodiscard]] uint8_t next_marker() const noexcept { return next_marker_; }

private:
    uint8_t next_marker_ = kMarkerEven;
};

} // namespace hifi::dsd
