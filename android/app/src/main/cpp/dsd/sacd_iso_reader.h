#pragma once
// ═══════════════════════════════════════════════════════════════════════
// sacd_iso_reader.h — Parser Scarlet Book y Lector SACD ISO (.iso) + DST
// ═══════════════════════════════════════════════════════════════════════
//
// Implementa lectura directa de imágenes de Super Audio CD (.iso):
//  - Auto-detección de sectores 2048 B (plain ISO) y 2064 B (raw sector).
//  - Parseo de Master TOC (SACDMTOC + SACDText) y Area TOC (TWOCHTOC /
//    MULCHTOC + SACDTRL1 + SACDTRL2 + SACDTTxt).
//  - Extracción de metadatos UTF-8 sanitizados y lista completa de pistas.
//  - Demultiplexador Scarlet Book de paquetes DSD por sector.
//  - Soporte transparente tanto para Plain DSD como para pistas comprimidas
//    con DST (ISO/IEC 14496-3 Direct Stream Transfer).
// ═══════════════════════════════════════════════════════════════════════

#include "dsd_types.h"
#include "dst_decoder_wrapper.h"

#include <cstdint>
#include <string>
#include <vector>

namespace hifi::dsd {

struct SacdTrackEntry {
    int         index            = 0; // 0-based
    int         track_number     = 1; // 1-based
    std::string title;
    std::string performer;
    uint32_t    start_lsn        = 0;
    uint32_t    length_lsn       = 0;
    double      duration_seconds = 0.0;
    bool        is_dst_encoded   = false;
};

struct SacdAlbumMetadata {
    std::string album_title;
    std::string album_artist;
    bool        is_dst_area = false;
    uint8_t     area_channels = 2;
    std::vector<SacdTrackEntry> tracks;

    [[nodiscard]] std::string to_json(int active_track_index) const;
};

class SacdIsoReader final : public DsdReader {
public:
    SacdIsoReader() = default;
    ~SacdIsoReader() override;

    /** Verifica rápidamente si un fd corresponde a una imagen SACD ISO válida. */
    static bool probe_is_sacd_iso(int fd) noexcept;

    bool open(int fd) override;
    void close() override;

    /** Selecciona la pista 0-based dentro del ISO para reproducir. */
    bool select_track(int track_index);

    size_t read_dop_pairs_msb(uint8_t* dst, size_t dop_frames_requested) override;
    bool seek_seconds(double seconds) override;

    [[nodiscard]] double current_position_seconds() const noexcept override;
    [[nodiscard]] const DsdTrackInfo& track_info() const noexcept override { return info_; }

    [[nodiscard]] const SacdAlbumMetadata& album_metadata() const noexcept { return album_; }
    [[nodiscard]] int active_track_index() const noexcept { return active_track_idx_; }

private:
    bool read_lsn_sectors(uint32_t lsn, uint32_t count, uint8_t* dst) const;
    bool parse_master_and_area_toc();
    bool parse_area_toc(uint32_t toc_start_lsn, uint16_t toc_size_lsn, bool prefer_stereo);
    bool decode_next_sacd_frame();
    void commit_completed_sacd_frame();

    int      fd_               = -1;
    uint64_t file_size_        = 0;
    uint32_t raw_sector_size_  = 2048; // 2048 o 2064
    uint32_t sector_lead_in_   = 0;    // 0 o 12

    DsdTrackInfo      info_{};
    SacdAlbumMetadata album_{};
    int               active_track_idx_ = 0;

    // Estado de demultiplexado Scarlet Book de la pista activa
    uint32_t current_lsn_       = 0;
    uint32_t track_start_lsn_   = 0;
    uint32_t track_end_lsn_     = 0;
    uint64_t total_dop_frames_  = 0;
    uint64_t played_dop_frames_ = 0;

    struct AssembledFrame {
        std::vector<uint8_t> data;
        size_t   size          = 0;
        bool     started       = false;
        bool     dst_encoded   = false;
        int      sector_count  = 0;
        uint8_t  channel_count = 2;
    } asm_frame_;

    DstFrameDecoder dst_decoder_;
    std::vector<uint8_t> sector_buf_;
    std::vector<uint8_t> muxed_dsd_buf_;

    // FIFO de pares DoP estéreo [L0, L1, R0, R1] ya decodificados del último frame SACD
    std::vector<uint8_t> decoded_pairs_buf_;
    size_t decoded_pairs_avail_frames_ = 0;
    size_t decoded_pairs_read_frame_   = 0;
    bool   frame_ready_in_this_step_   = false;
};

} // namespace hifi::dsd
