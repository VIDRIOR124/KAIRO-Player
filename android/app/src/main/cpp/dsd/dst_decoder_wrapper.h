#pragma once
// ═══════════════════════════════════════════════════════════════════════
// dst_decoder_wrapper.h — Wrapper RAII C++20 sobre ISO/IEC 14496-3 DST
// ═══════════════════════════════════════════════════════════════════════

#include <cstddef>
#include <cstdint>

extern "C" {
#include "third_party/dstdec/types.h"
#include "third_party/dstdec/dst_init.h"
#include "third_party/dstdec/dst_fram.h"
}

namespace hifi::dsd {

class DstFrameDecoder {
public:
    DstFrameDecoder() = default;
    ~DstFrameDecoder() { close(); }

    DstFrameDecoder(const DstFrameDecoder&) = delete;
    DstFrameDecoder& operator=(const DstFrameDecoder&) = delete;

    /**
     * Inicializa el decodificador DST.
     * @param channels       Número de canales (2 para estéreo SACD).
     * @param fs_multiplier  Multiplicador de 44.1 kHz (64 para SACD DSD64).
     */
    bool init(int channels, int fs_multiplier = 64) {
        close();
        if (DST_InitDecoder(&ctx_, channels, fs_multiplier) != 0) {
            return false;
        }
        initialized_ = true;
        frame_nr_ = 0;
        return true;
    }

    void close() {
        if (initialized_) {
            DST_CloseDecoder(&ctx_);
            initialized_ = false;
            frame_nr_ = 0;
        }
    }

    /**
     * Decodifica 1 frame DST comprimido hacia bytes DSD intercalados MSB-first
     * (L0, R0, L1, R1, ..., tamaño de salida = channels * 588 * (fs_mult / 8),
     * que en SACD estéreo DSD64 son 2 * 4704 = 9408 bytes = 2352 DoP frames).
     */
    bool decode_frame(
        const uint8_t* dst_packet,
        size_t dst_bytes,
        uint8_t* out_muxed_dsd)
    {
        if (!initialized_ || dst_packet == nullptr || out_muxed_dsd == nullptr || dst_bytes == 0) {
            return false;
        }
        const int rc = DST_FramDSTDecode(
            const_cast<uint8_t*>(dst_packet),
            out_muxed_dsd,
            static_cast<int>(dst_bytes),
            frame_nr_++,
            &ctx_
        );
        return rc == 0;
    }

    [[nodiscard]] bool is_initialized() const noexcept { return initialized_; }

private:
    ebunch ctx_{};
    bool initialized_ = false;
    int frame_nr_ = 0;
};

} // namespace hifi::dsd
