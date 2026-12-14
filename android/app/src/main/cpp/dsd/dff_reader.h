#pragma once
// ═══════════════════════════════════════════════════════════════════════
// dff_reader.h — Parser y lector de archivos Philips DSDIFF (.dff)
// ═══════════════════════════════════════════════════════════════════════
//
// Referencia: Philips DSDIFF Specification Version 1.5
//  - Big-Endian (FRM8 / PROP / SND / FS / CHNL / CMPR / DSD)
//  - Payload sin comprimir byte-interleaved (L0, R0, L1, R1, ...)
//  - Orden de bits MSB-first nativo (sin inversión de bits)
//  - Detecta compresión DST ("DST ") y la reporta limpiamente
// ═══════════════════════════════════════════════════════════════════════

#include "dsd_types.h"
#include <vector>

namespace hifi::dsd {

class DffReader final : public DsdReader {
public:
    DffReader() = default;
    ~DffReader() override;

    bool open(int fd) override;
    void close() override;

    size_t read_dop_pairs_msb(uint8_t* dst, size_t dop_frames_requested) override;
    bool seek_seconds(double seconds) override;

    [[nodiscard]] double current_position_seconds() const noexcept override;
    [[nodiscard]] const DsdTrackInfo& track_info() const noexcept override { return info_; }

private:
    bool parse_prop_chunk(uint64_t prop_data_offset, uint64_t prop_data_size);

    int fd_ = -1;
    DsdTrackInfo info_{};

    uint64_t total_dop_frames_  = 0;
    uint64_t current_dop_frame_ = 0;

    // Buffer de lectura temporal para de-interleaving eficiente
    std::vector<uint8_t> read_scratch_;
};

} // namespace hifi::dsd
