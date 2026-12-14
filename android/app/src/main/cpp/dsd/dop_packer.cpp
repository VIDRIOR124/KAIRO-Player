// ═══════════════════════════════════════════════════════════════════════
// dop_packer.cpp — Implementación del empaquetador DoP v1.1
// ═══════════════════════════════════════════════════════════════════════

#include "dop_packer.h"

namespace hifi::dsd {

size_t DopPacker::pack(
    const uint8_t* dsd_pairs_msb,
    uint8_t* dst_usb_subslots,
    size_t dop_frame_count,
    uint8_t channels,
    uint8_t subslot_bytes) noexcept
{
    if (dsd_pairs_msb == nullptr || dst_usb_subslots == nullptr ||
        dop_frame_count == 0 || channels == 0 ||
        (subslot_bytes != 3 && subslot_bytes != 4))
    {
        return 0;
    }

    const uint8_t* src = dsd_pairs_msb;
    uint8_t* dst = dst_usb_subslots;
    uint8_t marker = next_marker_;

    if (subslot_bytes == 4) {
        for (size_t f = 0; f < dop_frame_count; ++f) {
            for (uint8_t ch = 0; ch < channels; ++ch) {
                const uint8_t dsd0 = src[0]; // 8 muestras DSD más tempranas (MSB)
                const uint8_t dsd1 = src[1]; // 8 muestras DSD siguientes
                src += 2;

                dst[0] = 0x00;
                dst[1] = dsd1;
                dst[2] = dsd0;
                dst[3] = marker;
                dst += 4;
            }
            marker = (marker == kMarkerEven) ? kMarkerOdd : kMarkerEven;
        }
    } else {
        // subslot_bytes == 3 (24-bit packed LE)
        for (size_t f = 0; f < dop_frame_count; ++f) {
            for (uint8_t ch = 0; ch < channels; ++ch) {
                const uint8_t dsd0 = src[0];
                const uint8_t dsd1 = src[1];
                src += 2;

                dst[0] = dsd1;
                dst[1] = dsd0;
                dst[2] = marker;
                dst += 3;
            }
            marker = (marker == kMarkerEven) ? kMarkerOdd : kMarkerEven;
        }
    }

    next_marker_ = marker;
    return dop_frame_count;
}

size_t DopPacker::pack_silence(
    uint8_t* dst_usb_subslots,
    size_t dop_frame_count,
    uint8_t channels,
    uint8_t subslot_bytes) noexcept
{
    if (dst_usb_subslots == nullptr || dop_frame_count == 0 || channels == 0 ||
        (subslot_bytes != 3 && subslot_bytes != 4))
    {
        return 0;
    }

    uint8_t* dst = dst_usb_subslots;
    uint8_t marker = next_marker_;

    for (size_t f = 0; f < dop_frame_count; ++f) {
        for (uint8_t ch = 0; ch < channels; ++ch) {
            if (subslot_bytes == 4) {
                dst[0] = 0x00;
                dst[1] = kDsdSilence;
                dst[2] = kDsdSilence;
                dst[3] = marker;
                dst += 4;
            } else {
                dst[0] = kDsdSilence;
                dst[1] = kDsdSilence;
                dst[2] = marker;
                dst += 3;
            }
        }
        marker = (marker == kMarkerEven) ? kMarkerOdd : kMarkerEven;
    }

    next_marker_ = marker;
    return dop_frame_count;
}

} // namespace hifi::dsd
