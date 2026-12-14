#pragma once
// ═══════════════════════════════════════════════════════════════════════
// dsf_reader.h — Parser y lector de archivos Sony DSF (.dsf)
// ═══════════════════════════════════════════════════════════════════════
//
// Referencia: Sony DSF File Format Specification Version 1.01
//  - Little-Endian
//  - Bloques intercalados por canal (típicamente 4096 bytes/canal)
//  - Muestras de 1 bit almacenadas LSB-first (normalizadas a MSB-first
//    mediante kBitReverseLut en O(1) para DoP v1.1)
// ═══════════════════════════════════════════════════════════════════════

#include "dsd_types.h"
#include <vector>

namespace hifi::dsd {

class DsfReader final : public DsdReader {
public:
    DsfReader() = default;
    ~DsfReader() override;

    bool open(int fd) override;
    void close() override;

    size_t read_dop_pairs_msb(uint8_t* dst, size_t dop_frames_requested) override;
    bool seek_seconds(double seconds) override;

    [[nodiscard]] double current_position_seconds() const noexcept override;
    [[nodiscard]] const DsdTrackInfo& track_info() const noexcept override { return info_; }

private:
    bool load_block(uint64_t block_index);

    int fd_ = -1;
    DsdTrackInfo info_{};

    uint64_t total_dop_frames_   = 0;
    uint64_t current_dop_frame_  = 0;

    // Cache del super-bloque actual (channels * block_size_per_channel bytes)
    std::vector<uint8_t> block_buffer_;
    uint64_t loaded_block_index_ = UINT64_MAX;
    size_t   block_byte_cursor_  = 0; // Offset en bytes dentro de cada canal [0..block_size)
};

} // namespace hifi::dsd
