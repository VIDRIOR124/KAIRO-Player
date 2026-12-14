#pragma once
// ═══════════════════════════════════════════════════════════════════════
// uac2_types.h — USB Audio Class 2.0 descriptor structures
// ═══════════════════════════════════════════════════════════════════════
//
// Referencia: USB Device Class Definition for Audio Devices
//             Release 2.0, May 31, 2006
//
// Estas estructuras mapean byte-a-byte los descriptores class-specific
// que el DAC reporta dentro de las interfaces AudioControl y
// AudioStreaming.
// ═══════════════════════════════════════════════════════════════════════

#include <cstdint>
#include <cstddef>
#include <vector>
#include <string>

namespace hifi::uac2 {

// ─────────────────────────────────────────────────────────────────
// AudioControl (AC) Interface descriptor subtypes
// (bDescriptorSubtype cuando bDescriptorType == CS_INTERFACE y
//  la interfaz padre es AudioControl)
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t AC_HEADER           = 0x01;
constexpr uint8_t AC_INPUT_TERMINAL   = 0x02;
constexpr uint8_t AC_OUTPUT_TERMINAL  = 0x03;
constexpr uint8_t AC_MIXER_UNIT       = 0x04;
constexpr uint8_t AC_SELECTOR_UNIT    = 0x05;
constexpr uint8_t AC_FEATURE_UNIT     = 0x06;
constexpr uint8_t AC_EFFECT_UNIT      = 0x07;
constexpr uint8_t AC_PROCESSING_UNIT  = 0x08;
constexpr uint8_t AC_EXTENSION_UNIT   = 0x09;
constexpr uint8_t AC_CLOCK_SOURCE     = 0x0A;
constexpr uint8_t AC_CLOCK_SELECTOR   = 0x0B;
constexpr uint8_t AC_CLOCK_MULTIPLIER = 0x0C;
constexpr uint8_t AC_SAMPLE_RATE_CONV = 0x0D;

// ─────────────────────────────────────────────────────────────────
// AudioStreaming (AS) Interface descriptor subtypes
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t AS_GENERAL          = 0x01;
constexpr uint8_t AS_FORMAT_TYPE      = 0x02;
constexpr uint8_t AS_ENCODER          = 0x03;
constexpr uint8_t AS_DECODER          = 0x04;

// ─────────────────────────────────────────────────────────────────
// Endpoint descriptor subtypes (bDescriptorSubtype para CS_ENDPOINT)
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t EP_GENERAL          = 0x01;

// ─────────────────────────────────────────────────────────────────
// Format Type codes (bFormatType en AS Format Type descriptor)
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t FORMAT_TYPE_I       = 0x01;
constexpr uint8_t FORMAT_TYPE_II      = 0x02;
constexpr uint8_t FORMAT_TYPE_III     = 0x03;
constexpr uint8_t FORMAT_TYPE_IV      = 0x04;

// ─────────────────────────────────────────────────────────────────
// Audio Data Format bit flags (bmFormats en AS General descriptor)
// UAC2 Table 4-2
// ─────────────────────────────────────────────────────────────────
constexpr uint32_t FMT_PCM            = 0x00000001;
constexpr uint32_t FMT_PCM8           = 0x00000002;
constexpr uint32_t FMT_IEEE_FLOAT     = 0x00000004;
constexpr uint32_t FMT_ALAW           = 0x00000008;
constexpr uint32_t FMT_MULAW          = 0x00000010;
constexpr uint32_t FMT_RAW_DATA       = 0x80000000;  // Incluye DSD raw

// ─────────────────────────────────────────────────────────────────
// Terminal Type codes (wTerminalType)
// ─────────────────────────────────────────────────────────────────
constexpr uint16_t TT_USB_STREAMING   = 0x0101;
constexpr uint16_t TT_SPEAKER         = 0x0301;
constexpr uint16_t TT_HEADPHONES      = 0x0302;

// ─────────────────────────────────────────────────────────────────
// Clock Source attributes (bmAttributes)
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t CLK_TYPE_EXTERNAL   = 0x00;
constexpr uint8_t CLK_TYPE_INTERNAL_FIXED = 0x01;
constexpr uint8_t CLK_TYPE_INTERNAL_VAR   = 0x02;
constexpr uint8_t CLK_TYPE_INTERNAL_PROG  = 0x03;
constexpr uint8_t CLK_SYNCED_TO_SOF   = 0x04;

// ─────────────────────────────────────────────────────────────────
// UAC2 Control Request codes
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t UAC2_CUR            = 0x01;  // Current setting
constexpr uint8_t UAC2_RANGE          = 0x02;  // Range (min/max/res)

// Clock source control selectors
constexpr uint8_t CS_SAM_FREQ_CONTROL = 0x01;
constexpr uint8_t CS_CLK_VALID_CONTROL = 0x02;

// Feature Unit control selectors (UAC1 & UAC2)
constexpr uint8_t FU_MUTE_CONTROL     = 0x01;
constexpr uint8_t FU_VOLUME_CONTROL   = 0x02;

// UAC1 control request codes (fallback para DACs UAC1)
constexpr uint8_t UAC1_SET_CUR        = 0x01;
constexpr uint8_t UAC1_GET_CUR        = 0x81;
constexpr uint8_t UAC1_GET_MIN        = 0x82;
constexpr uint8_t UAC1_GET_MAX        = 0x83;
constexpr uint8_t UAC1_GET_RES        = 0x84;

// ─────────────────────────────────────────────────────────────────
// UAC2 Class-Specific Descriptor Structures (packed)
// ─────────────────────────────────────────────────────────────────

/** AC Interface Header Descriptor (UAC2 4.7.2) */
struct __attribute__((packed)) AcHeaderDescriptor {
    uint8_t  bLength;
    uint8_t  bDescriptorType;       // CS_INTERFACE (0x24)
    uint8_t  bDescriptorSubtype;    // HEADER (0x01)
    uint16_t bcdADC;                // 0x0200 para UAC2
    uint8_t  bCategory;             // Categoría funcional
    uint16_t wTotalLength;          // Total bytes de descriptores AC
    uint8_t  bmControls;            // D1..0: Latency Control
};

/** Clock Source Descriptor (UAC2 4.7.2.1) */
struct __attribute__((packed)) ClockSourceDescriptor {
    uint8_t  bLength;
    uint8_t  bDescriptorType;       // CS_INTERFACE
    uint8_t  bDescriptorSubtype;    // CLOCK_SOURCE (0x0A)
    uint8_t  bClockID;              // ID único del clock
    uint8_t  bmAttributes;          // Tipo de clock
    uint8_t  bmControls;            // D3..2: Clock validity
    uint8_t  bAssocTerminal;
    uint8_t  iClockSource;          // String descriptor index
};

/** Clock Selector Descriptor (UAC2 4.7.2.2) — tamaño variable */
struct __attribute__((packed)) ClockSelectorDescriptorHeader {
    uint8_t  bLength;
    uint8_t  bDescriptorType;       // CS_INTERFACE
    uint8_t  bDescriptorSubtype;    // CLOCK_SELECTOR (0x0B)
    uint8_t  bClockID;
    uint8_t  bNrInPins;             // Número de clock inputs
    // Seguido por: uint8_t baCSourceID[bNrInPins]
    //              uint8_t bmControls
    //              uint8_t iClockSelector
};

/** Input Terminal Descriptor (UAC2 4.7.2.4) */
struct __attribute__((packed)) InputTerminalDescriptor {
    uint8_t  bLength;
    uint8_t  bDescriptorType;       // CS_INTERFACE
    uint8_t  bDescriptorSubtype;    // INPUT_TERMINAL (0x02)
    uint8_t  bTerminalID;
    uint16_t wTerminalType;
    uint8_t  bAssocTerminal;
    uint8_t  bCSourceID;            // Clock Source entity
    uint8_t  bNrChannels;
    uint32_t bmChannelConfig;       // Spatial locations
    uint8_t  iChannelNames;
    uint16_t bmControls;
    uint8_t  iTerminal;
};

/** Output Terminal Descriptor (UAC2 4.7.2.5) */
struct __attribute__((packed)) OutputTerminalDescriptor {
    uint8_t  bLength;
    uint8_t  bDescriptorType;       // CS_INTERFACE
    uint8_t  bDescriptorSubtype;    // OUTPUT_TERMINAL (0x03)
    uint8_t  bTerminalID;
    uint16_t wTerminalType;
    uint8_t  bAssocTerminal;
    uint8_t  bSourceID;
    uint8_t  bCSourceID;            // Clock Source entity
    uint16_t bmControls;
    uint8_t  iTerminal;
};

/** Feature Unit Descriptor header (UAC2 4.7.2.8) — tamaño variable */
struct __attribute__((packed)) FeatureUnitDescriptorHeader {
    uint8_t  bLength;
    uint8_t  bDescriptorType;       // CS_INTERFACE
    uint8_t  bDescriptorSubtype;    // FEATURE_UNIT (0x06)
    uint8_t  bUnitID;
    uint8_t  bSourceID;
    // Seguido por: uint32_t bmaControls[ch+1]
    //              uint8_t  iFeature
};

/** AS Interface Descriptor — General (UAC2 4.9.2) */
struct __attribute__((packed)) AsGeneralDescriptor {
    uint8_t  bLength;
    uint8_t  bDescriptorType;       // CS_INTERFACE
    uint8_t  bDescriptorSubtype;    // AS_GENERAL (0x01)
    uint8_t  bTerminalLink;         // Terminal al que conecta
    uint8_t  bmControls;
    uint8_t  bFormatType;           // FORMAT_TYPE_I, II, III, IV
    uint32_t bmFormats;             // Bit field de formatos soportados
    uint8_t  bNrChannels;
    uint32_t bmChannelConfig;
    uint8_t  iChannelNames;
};

/** Format Type I Descriptor (UAC2 2.3.1.6) */
struct __attribute__((packed)) FormatTypeIDescriptor {
    uint8_t  bLength;               // 6
    uint8_t  bDescriptorType;       // CS_INTERFACE
    uint8_t  bDescriptorSubtype;    // FORMAT_TYPE (0x02)
    uint8_t  bFormatType;           // FORMAT_TYPE_I (0x01)
    uint8_t  bSubslotSize;          // Bytes por subslot (2, 3, 4)
    uint8_t  bBitResolution;        // Bits efectivos por sample
};

/** Isochronous Audio Data Endpoint Descriptor (UAC2 4.10.1.2) */
struct __attribute__((packed)) IsoEndpointDescriptor {
    uint8_t  bLength;               // 8
    uint8_t  bDescriptorType;       // CS_ENDPOINT (0x25)
    uint8_t  bDescriptorSubtype;    // EP_GENERAL (0x01)
    uint8_t  bmAttributes;          // D7: MaxPacketsOnly
    uint8_t  bmControls;
    uint8_t  bLockDelayUnits;       // 0=undef, 1=ms, 2=decoded PCM samples
    uint16_t wLockDelay;
};

// ─────────────────────────────────────────────────────────────────
// Parsed high-level structures (no packed — uso interno)
// ─────────────────────────────────────────────────────────────────

/** Información de una fuente de reloj UAC2 parseada */
struct ClockSourceInfo {
    uint8_t  clock_id       = 0;
    uint8_t  attributes     = 0;
    bool     is_internal    = false;
    bool     is_programmable = false;
    bool     synced_to_sof  = false;

    // Sample rates obtenidos vía GET_RANGE
    std::vector<uint32_t> discrete_rates;   // Si son discretos
    uint32_t min_rate       = 0;            // Si es rango continuo
    uint32_t max_rate       = 0;
    uint32_t rate_step      = 0;
    bool     is_continuous  = false;
};

/** Información de un formato de audio parseado */
struct AudioFormatInfo {
    uint8_t  interface_num    = 0;
    uint8_t  alt_setting      = 0;
    uint8_t  endpoint_address = 0;
    uint16_t max_packet_size  = 0;
    uint8_t  sync_type        = 0;     // async, adaptive, sync

    // Del AS General descriptor
    uint8_t  terminal_link    = 0;
    uint8_t  format_type      = 0;
    uint32_t formats_bitmask  = 0;     // bmFormats
    uint8_t  num_channels     = 0;

    // Del Format Type I descriptor
    uint8_t  subslot_size     = 0;     // Bytes (2=16bit, 3=24bit, 4=32bit)
    uint8_t  bit_resolution   = 0;     // Bits efectivos

    // Clock source asociado
    uint8_t  clock_source_id  = 0;

    // Flags derivados
    bool     is_pcm           = false;
    bool     is_dsd_raw       = false;
    bool     is_output        = false;

    /** Descripción legible del formato */
    [[nodiscard]] std::string format_string() const;
};

/** Información de control de volumen por hardware vía Feature Unit UAC1/UAC2 */
struct HardwareVolumeInfo {
    bool    supported           = false;
    uint8_t feature_unit_id     = 0;
    bool    use_master_channel  = true;    // ch=0
    bool    use_stereo_channels = false;   // ch=1,2
    int16_t min_raw             = -15360;  // 1/256 dB (-60 dB)
    int16_t max_raw             = 0;       // 1/256 dB (0 dB)
    int16_t res_raw             = 128;     // 1/256 dB (0.5 dB)
    int16_t cur_raw             = 0;
};

/** Capacidades completas del dispositivo UAC2 */
struct DeviceCapabilities {
    // Identificación USB
    uint16_t vendor_id        = 0;
    uint16_t product_id       = 0;
    uint16_t bcd_usb          = 0;
    uint16_t bcd_device       = 0;

    // UAC
    int      uac_version      = 0;     // 1, 2, o 3
    uint16_t bcd_adc          = 0;     // Audio Device Class version

    // Formatos de audio disponibles (solo OUTPUT)
    std::vector<AudioFormatInfo> output_formats;

    // Fuentes de reloj
    std::vector<ClockSourceInfo> clock_sources;

    // Feature Units (para UNMUTE y control de volumen por hardware)
    std::vector<uint8_t> feature_unit_ids;
    uint8_t ac_interface_num = 0;
    HardwareVolumeInfo hw_volume{};

    // Resumen derivado
    bool     supports_dsd     = false;
    bool     supports_hires   = false;  // > 48 kHz
    uint32_t max_sample_rate  = 0;
    uint8_t  max_bit_depth    = 0;
    uint8_t  max_channels     = 0;

    /** Serializa a JSON para enviar a Kotlin vía JNI */
    [[nodiscard]] std::string to_json() const;

    /** Calcula los campos de resumen a partir de formats y clocks */
    void compute_summary();
};

} // namespace hifi::uac2
