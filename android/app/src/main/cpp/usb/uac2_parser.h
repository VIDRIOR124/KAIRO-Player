#pragma once
// ═══════════════════════════════════════════════════════════════════════
// uac2_parser.h — Parser de descriptores USB Audio Class 2.0
// ═══════════════════════════════════════════════════════════════════════
//
// Camina el árbol de descriptores raw del configuration descriptor,
// identifica las interfaces de audio, y extrae:
//  - Fuentes de reloj (clock sources) y sus sample rates
//  - Formatos de audio (PCM, DSD, bit depth, channels)
//  - Terminales de entrada/salida
//  - Endpoints isócronos
//
// Para los sample rates, realiza control transfers UAC2 GET_RANGE
// al Clock Source entity del dispositivo.
// ═══════════════════════════════════════════════════════════════════════

#include "usb_device.h"
#include "uac2_types.h"
#include <span>
#include <cstdint>

namespace hifi::uac2 {

class Uac2Parser {
public:
    /**
     * Parsea los descriptores del dispositivo USB y extrae las
     * capacidades de audio.
     *
     * @param device   Dispositivo USB abierto (para acceso a descriptores
     *                 y control transfers)
     * @param caps_out Capacidades parseadas (salida)
     * @return true si se encontraron interfaces de audio válidas
     */
    static bool parse(usb::UsbDevice& device, DeviceCapabilities& caps_out);

private:
    // ─────────────────────────────────────────────────────────────
    // Walking del descriptor tree
    // ─────────────────────────────────────────────────────────────

    /**
     * Camina el configuration descriptor completo y parsea
     * cada descriptor encontrado según su tipo y contexto.
     */
    static void walk_config_descriptors(
        std::span<const uint8_t> config_data,
        DeviceCapabilities& caps
    );

    // ─────────────────────────────────────────────────────────────
    // Parseo de descriptores AudioControl (AC)
    // ─────────────────────────────────────────────────────────────

    static void parse_ac_header(
        const uint8_t* data, size_t length,
        DeviceCapabilities& caps
    );

    static void parse_clock_source(
        const uint8_t* data, size_t length,
        DeviceCapabilities& caps
    );

    static void parse_input_terminal(
        const uint8_t* data, size_t length,
        DeviceCapabilities& caps
    );

    static void parse_output_terminal(
        const uint8_t* data, size_t length,
        DeviceCapabilities& caps
    );

    // ─────────────────────────────────────────────────────────────
    // Parseo de descriptores AudioStreaming (AS)
    // ─────────────────────────────────────────────────────────────

    static void parse_as_general(
        const uint8_t* data, size_t length,
        AudioFormatInfo& current_format
    );

    static void parse_format_type(
        const uint8_t* data, size_t length,
        AudioFormatInfo& current_format
    );

    static void parse_iso_endpoint(
        const uint8_t* data, size_t length,
        AudioFormatInfo& current_format
    );

    // ─────────────────────────────────────────────────────────────
    // Queries de Clock Source (UAC2 control transfers)
    // ─────────────────────────────────────────────────────────────

    /**
     * Envía GET_RANGE al Clock Source para obtener los sample rates
     * soportados por el DAC.
     *
     * UAC2 spec 5.2.5.1.1:
     *   bmRequestType: 0xA1 (class, interface, device-to-host)
     *   bRequest:      RANGE (0x02)
     *   wValue:        CS_SAM_FREQ_CONTROL << 8 (0x0100)
     *   wIndex:        (clockID << 8) | interfaceNumber
     *
     * Respuesta:
     *   wNumSubRanges (2 bytes)
     *   Per subrange: dMIN(4), dMAX(4), dRES(4)
     */
    static bool query_clock_sample_rates(
        usb::UsbDevice& device,
        uint8_t clock_id,
        uint8_t ac_interface_number,
        ClockSourceInfo& clock_info
    );

    /**
     * Consulta los Feature Units detectados para descubrir si el DAC soporta
     * control de volumen por hardware (en 1/256 dB vía GET_RANGE / GET_MIN..RES).
     */
    static void query_feature_unit_volume(
        usb::UsbDevice& device,
        uint8_t ac_interface_number,
        DeviceCapabilities& caps
    );

    // ─────────────────────────────────────────────────────────────
    // Resolución de relaciones entre entidades
    // ─────────────────────────────────────────────────────────────

    /**
     * Dado un terminal link de un AS interface, encuentra el
     * clock source ID asociado siguiendo la cadena:
     *   AS → Input/Output Terminal → Clock Source
     */
    static uint8_t resolve_clock_for_terminal(
        uint8_t terminal_id,
        const DeviceCapabilities& caps,
        const std::span<const uint8_t>& config_data
    );
};

} // namespace hifi::uac2
