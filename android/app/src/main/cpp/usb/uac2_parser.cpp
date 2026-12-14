// ═══════════════════════════════════════════════════════════════════════
// uac2_parser.cpp — Parser de descriptores USB Audio Class 2.0
// ═══════════════════════════════════════════════════════════════════════
//
// Implementa un walker de descriptores USB que:
// 1. Recorre linealmente el configuration descriptor.
// 2. Mantiene un "contexto" de interfaz actual (AC vs AS, número, alt).
// 3. Despacha cada descriptor class-specific al parser apropiado.
// 4. Realiza control transfers GET_RANGE para sample rates.
//
// El configuration descriptor en USB es una secuencia lineal de
// descriptores de longitud variable. Cada descriptor empieza con
// {bLength, bDescriptorType}. Los descriptores "subordinados" a una
// interfaz aparecen DESPUÉS del interface descriptor padre, hasta
// que se encuentra otro interface descriptor o el final del buffer.
// ═══════════════════════════════════════════════════════════════════════

#include "uac2_parser.h"
#include "logging.h"

#include <algorithm>
#include <cstring>
#include <sstream>

namespace hifi::uac2 {

// ─────────────────────────────────────────────────────────────────
// AudioFormatInfo helpers
// ─────────────────────────────────────────────────────────────────

std::string AudioFormatInfo::format_string() const {
    std::ostringstream ss;

    if (is_dsd_raw) {
        ss << "DSD";
        if (bit_resolution > 0) {
            // DSD64 = 2.8224 MHz, DSD128 = 5.6448 MHz, etc.
            ss << " (raw)";
        }
    } else if (is_pcm) {
        ss << "PCM " << static_cast<int>(bit_resolution) << "-bit";
    } else {
        ss << "Unknown format (0x" << std::hex << formats_bitmask << ")";
    }

    ss << " / " << static_cast<int>(num_channels) << "ch";
    ss << " / subslot=" << static_cast<int>(subslot_size) << "B";

    return ss.str();
}

// ─────────────────────────────────────────────────────────────────
// DeviceCapabilities helpers
// ─────────────────────────────────────────────────────────────────

void DeviceCapabilities::compute_summary() {
    supports_dsd = false;
    supports_hires = false;
    max_sample_rate = 0;
    max_bit_depth = 0;
    max_channels = 0;

    for (const auto& fmt : output_formats) {
        if (fmt.is_dsd_raw) supports_dsd = true;
        if (fmt.bit_resolution > max_bit_depth) max_bit_depth = fmt.bit_resolution;
        if (fmt.num_channels > max_channels) max_channels = fmt.num_channels;
    }

    for (const auto& clk : clock_sources) {
        for (uint32_t rate : clk.discrete_rates) {
            if (rate > max_sample_rate) max_sample_rate = rate;
        }
        if (clk.max_rate > max_sample_rate) max_sample_rate = clk.max_rate;
    }

    supports_hires = max_sample_rate > 48000;
}

std::string DeviceCapabilities::to_json() const {
    std::ostringstream js;
    js << "{\n";
    js << "  \"vendorId\": " << vendor_id << ",\n";
    js << "  \"productId\": " << product_id << ",\n";
    js << "  \"bcdUsb\": \"" << (bcd_usb >> 8) << "."
       << std::hex << (bcd_usb & 0xFF) << std::dec << "\",\n";
    js << "  \"uacVersion\": " << uac_version << ",\n";
    js << "  \"supportsDsd\": " << (supports_dsd ? "true" : "false") << ",\n";
    js << "  \"supportsHiRes\": " << (supports_hires ? "true" : "false") << ",\n";
    js << "  \"maxSampleRate\": " << max_sample_rate << ",\n";
    js << "  \"maxBitDepth\": " << static_cast<int>(max_bit_depth) << ",\n";
    js << "  \"maxChannels\": " << static_cast<int>(max_channels) << ",\n";

    // Output formats
    js << "  \"outputFormats\": [\n";
    for (size_t i = 0; i < output_formats.size(); ++i) {
        const auto& fmt = output_formats[i];
        js << "    {\n";
        js << "      \"interface\": " << static_cast<int>(fmt.interface_num) << ",\n";
        js << "      \"altSetting\": " << static_cast<int>(fmt.alt_setting) << ",\n";
        js << "      \"endpointAddress\": " << static_cast<int>(fmt.endpoint_address) << ",\n";
        js << "      \"channels\": " << static_cast<int>(fmt.num_channels) << ",\n";
        js << "      \"subslotSize\": " << static_cast<int>(fmt.subslot_size) << ",\n";
        js << "      \"bitResolution\": " << static_cast<int>(fmt.bit_resolution) << ",\n";
        js << "      \"isPcm\": " << (fmt.is_pcm ? "true" : "false") << ",\n";
        js << "      \"isDsdRaw\": " << (fmt.is_dsd_raw ? "true" : "false") << ",\n";
        js << "      \"maxPacketSize\": " << fmt.max_packet_size << ",\n";
        js << "      \"description\": \"" << fmt.format_string() << "\"\n";
        js << "    }" << (i + 1 < output_formats.size() ? "," : "") << "\n";
    }
    js << "  ],\n";

    // Clock sources
    js << "  \"clockSources\": [\n";
    for (size_t i = 0; i < clock_sources.size(); ++i) {
        const auto& clk = clock_sources[i];
        js << "    {\n";
        js << "      \"clockId\": " << static_cast<int>(clk.clock_id) << ",\n";
        js << "      \"isInternal\": " << (clk.is_internal ? "true" : "false") << ",\n";
        js << "      \"isProgrammable\": " << (clk.is_programmable ? "true" : "false") << ",\n";
        js << "      \"isContinuous\": " << (clk.is_continuous ? "true" : "false") << ",\n";

        if (clk.is_continuous) {
            js << "      \"minRate\": " << clk.min_rate << ",\n";
            js << "      \"maxRate\": " << clk.max_rate << ",\n";
            js << "      \"rateStep\": " << clk.rate_step << ",\n";
        }

        js << "      \"discreteRates\": [";
        for (size_t j = 0; j < clk.discrete_rates.size(); ++j) {
            js << clk.discrete_rates[j];
            if (j + 1 < clk.discrete_rates.size()) js << ", ";
        }
        js << "]\n";

        js << "    }" << (i + 1 < clock_sources.size() ? "," : "") << "\n";
    }
    js << "  ],\n";

    // Hardware volume capability (UAC Feature Unit)
    js << "  \"hwVolume\": {\n";
    js << "    \"supported\": " << (hw_volume.supported ? "true" : "false") << ",\n";
    js << "    \"unitId\": " << static_cast<int>(hw_volume.feature_unit_id) << ",\n";
    js << "    \"minDb\": " << (hw_volume.min_raw / 256.0) << ",\n";
    js << "    \"maxDb\": " << (hw_volume.max_raw / 256.0) << ",\n";
    js << "    \"stepDb\": " << (hw_volume.res_raw / 256.0) << ",\n";
    js << "    \"curDb\": " << (hw_volume.cur_raw / 256.0) << "\n";
    js << "  }\n";

    js << "}";
    return js.str();
}

// ═══════════════════════════════════════════════════════════════════════
// Parser principal
// ═══════════════════════════════════════════════════════════════════════

bool Uac2Parser::parse(usb::UsbDevice& device, DeviceCapabilities& caps) {
    LOGI("╔══════════════════════════════════════════════╗");
    LOGI("║       UAC2 DESCRIPTOR PARSING START          ║");
    LOGI("╚══════════════════════════════════════════════╝");

    // Extraer info del device descriptor
    const auto* dev_desc = device.device_descriptor();
    if (!dev_desc) {
        LOGE("No device descriptor available");
        return false;
    }

    caps.vendor_id  = dev_desc->idVendor;
    caps.product_id = dev_desc->idProduct;
    caps.bcd_usb    = dev_desc->bcdUSB;
    caps.bcd_device = dev_desc->bcdDevice;

    // Obtener config descriptor raw
    auto config_data = device.config_descriptor_raw();
    if (config_data.empty()) {
        LOGE("No configuration descriptor data");
        return false;
    }

    LOGD("Config descriptor: %zu bytes to parse", config_data.size());

    // Walk the descriptor tree
    walk_config_descriptors(config_data, caps);

    // Ahora, para cada clock source, intentar obtener sample rates
    // vía control transfer GET_RANGE.
    // Necesitamos el número de la interfaz AudioControl.
    uint8_t ac_interface_num = 0;  // Asumimos 0 por defecto

    // Buscar la interfaz AC en los descriptores
    size_t offset = 0;
    while (offset + 2 <= config_data.size()) {
        uint8_t len  = config_data[offset];
        uint8_t type = config_data[offset + 1];

        if (len < 2 || offset + len > config_data.size()) break;

        if (type == usb::USB_DT_INTERFACE && len >= sizeof(usb::InterfaceDescriptor)) {
            const auto* iface = reinterpret_cast<const usb::InterfaceDescriptor*>(
                config_data.data() + offset);
            if (iface->bInterfaceClass == usb::USB_CLASS_AUDIO &&
                iface->bInterfaceSubClass == usb::USB_SUBCLASS_AUDIO_CONTROL) {
                ac_interface_num = iface->bInterfaceNumber;
                break;
            }
        }
        offset += len;
    }

    LOGI("AudioControl interface number: %u", ac_interface_num);
    caps.ac_interface_num = ac_interface_num;

    // Claim la interfaz AC para poder hacer control transfers
    bool claimed_ac = device.claim_interface(ac_interface_num);
    if (!claimed_ac) {
        LOGW("Could not claim AC interface %u — sample rate query may fail",
             ac_interface_num);
    }

    for (auto& clk : caps.clock_sources) {
        LOGI("Querying sample rates for Clock Source ID=%u", clk.clock_id);
        if (!query_clock_sample_rates(device, clk.clock_id,
                                      ac_interface_num, clk)) {
            LOGW("Failed to query sample rates for clock %u", clk.clock_id);
        }
    }

    if (!caps.feature_unit_ids.empty()) {
        query_feature_unit_volume(device, ac_interface_num, caps);
    }

    // Mantener la interfaz AC reclamada para permitir ajustes de volumen hardware en vivo
    (void)claimed_ac;

    // Resolver clock source IDs para cada formato
    for (auto& fmt : caps.output_formats) {
        fmt.clock_source_id = resolve_clock_for_terminal(
            fmt.terminal_link, caps, config_data);
    }

    // Calcular resumen
    caps.compute_summary();

    // Log resultado
    LOGI("╔══════════════════════════════════════════════╗");
    LOGI("║       UAC2 PARSING COMPLETE                  ║");
    LOGI("╠──────────────────────────────────────────────╣");
    LOGI("║  UAC version:     %d.0", caps.uac_version);
    LOGI("║  Output formats:  %zu", caps.output_formats.size());
    LOGI("║  Clock sources:   %zu", caps.clock_sources.size());
    LOGI("║  Max sample rate: %u Hz", caps.max_sample_rate);
    LOGI("║  Max bit depth:   %u bit", caps.max_bit_depth);
    LOGI("║  Max channels:    %u", caps.max_channels);
    LOGI("║  DSD support:     %s", caps.supports_dsd ? "YES" : "no");
    LOGI("║  Hi-Res support:  %s", caps.supports_hires ? "YES" : "no");
    LOGI("╚══════════════════════════════════════════════╝");

    for (const auto& fmt : caps.output_formats) {
        LOGI("  Format: IF%u alt%u — %s",
             fmt.interface_num, fmt.alt_setting, fmt.format_string().c_str());
    }

    for (const auto& clk : caps.clock_sources) {
        if (!clk.discrete_rates.empty()) {
            std::ostringstream rates;
            for (size_t i = 0; i < clk.discrete_rates.size(); ++i) {
                if (i > 0) rates << ", ";
                rates << clk.discrete_rates[i];
            }
            LOGI("  Clock %u rates: [%s]", clk.clock_id, rates.str().c_str());
        } else if (clk.is_continuous) {
            LOGI("  Clock %u range: %u – %u Hz (step %u)",
                 clk.clock_id, clk.min_rate, clk.max_rate, clk.rate_step);
        }
    }

    return !caps.output_formats.empty();
}

// ═══════════════════════════════════════════════════════════════════════
// Descriptor tree walker
// ═══════════════════════════════════════════════════════════════════════

void Uac2Parser::walk_config_descriptors(
    std::span<const uint8_t> config_data,
    DeviceCapabilities& caps)
{
    // Estado del walker: trackea la interfaz "actual"
    enum class Context { NONE, AUDIO_CONTROL, AUDIO_STREAMING, OTHER };

    Context current_context = Context::NONE;
    uint8_t current_iface_num = 0;
    uint8_t current_alt_setting = 0;

    // Formato actual siendo construido (para interfaces AudioStreaming)
    AudioFormatInfo current_format = {};
    bool building_format = false;

    size_t offset = 0;

    while (offset + 2 <= config_data.size()) {
        uint8_t desc_length = config_data[offset];
        uint8_t desc_type   = config_data[offset + 1];

        // Protección contra descriptores con longitud inválida
        if (desc_length < 2) {
            LOGW("Descriptor with bLength=%u at offset %zu, skipping rest",
                 desc_length, offset);
            break;
        }
        if (offset + desc_length > config_data.size()) {
            LOGW("Descriptor at offset %zu extends beyond buffer", offset);
            break;
        }

        const uint8_t* desc_data = config_data.data() + offset;

        switch (desc_type) {

        // ─── Interface Descriptor ────────────────────────────────
        case usb::USB_DT_INTERFACE: {
            if (desc_length < sizeof(usb::InterfaceDescriptor)) break;

            const auto* iface = reinterpret_cast<const usb::InterfaceDescriptor*>(desc_data);

            // Si estábamos construyendo un formato, guardarlo
            if (building_format && current_format.endpoint_address != 0) {
                caps.output_formats.push_back(current_format);
                LOG_TRACE("  → Saved format: %s", current_format.format_string().c_str());
            }
            building_format = false;
            current_format = {};

            current_iface_num = iface->bInterfaceNumber;
            current_alt_setting = iface->bAlternateSetting;

            if (iface->bInterfaceClass == usb::USB_CLASS_AUDIO) {
                if (iface->bInterfaceSubClass == usb::USB_SUBCLASS_AUDIO_CONTROL) {
                    current_context = Context::AUDIO_CONTROL;

                    // Detectar versión UAC por protocol
                    if (iface->bInterfaceProtocol == usb::USB_AUDIO_PROTOCOL_V2) {
                        caps.uac_version = 2;
                    } else if (iface->bInterfaceProtocol == usb::USB_AUDIO_PROTOCOL_V3) {
                        caps.uac_version = 3;
                    } else {
                        caps.uac_version = 1;
                    }

                    LOGD("Interface %u alt %u: AudioControl (UAC%d)",
                         current_iface_num, current_alt_setting, caps.uac_version);

                } else if (iface->bInterfaceSubClass == usb::USB_SUBCLASS_AUDIO_STREAM) {
                    current_context = Context::AUDIO_STREAMING;

                    // Alt setting 0 siempre es "zero bandwidth" (sin endpoints)
                    if (current_alt_setting > 0) {
                        building_format = true;
                        current_format.interface_num = current_iface_num;
                        current_format.alt_setting = current_alt_setting;
                    }

                    LOGD("Interface %u alt %u: AudioStreaming (%u endpoints)",
                         current_iface_num, current_alt_setting, iface->bNumEndpoints);

                } else {
                    current_context = Context::OTHER;
                    LOGD("Interface %u alt %u: Audio subclass 0x%02X",
                         current_iface_num, current_alt_setting,
                         iface->bInterfaceSubClass);
                }
            } else {
                current_context = Context::OTHER;
            }
            break;
        }

        // ─── Endpoint Descriptor ─────────────────────────────────
        case usb::USB_DT_ENDPOINT: {
            if (desc_length < sizeof(usb::EndpointDescriptor)) break;

            const auto* ep = reinterpret_cast<const usb::EndpointDescriptor*>(desc_data);

            if (current_context == Context::AUDIO_STREAMING &&
                building_format && ep->is_isochronous())
            {
                // En UAC2 Async OUT (como FiiO KA13), tras el EP de audio OUT (0x03)
                // aparece un segundo EP isócrono IN de 4 bytes para clock feedback (0x84).
                // NUNCA debemos sobrescribir el EP de audio OUT con el EP de feedback IN.
                if (current_format.endpoint_address == 0 ||
                    (ep->is_output() && !current_format.is_output))
                {
                    current_format.endpoint_address = ep->bEndpointAddress;
                    current_format.max_packet_size  = ep->max_packet();
                    current_format.sync_type        = ep->sync_type();
                    current_format.is_output        = ep->is_output();

                    LOGD("  Endpoint 0x%02X: ISO %s, maxPkt=%u, sync=0x%02X",
                         ep->bEndpointAddress,
                         ep->is_output() ? "OUT" : "IN",
                         ep->max_packet(),
                         ep->sync_type());
                } else {
                    LOGD("  Feedback/Aux Endpoint 0x%02X: ISO %s, maxPkt=%u (preserved primary EP 0x%02X)",
                         ep->bEndpointAddress,
                         ep->is_output() ? "OUT" : "IN",
                         ep->max_packet(),
                         current_format.endpoint_address);
                }
            }
            break;
        }

        // ─── Class-Specific Interface Descriptor ─────────────────
        case usb::USB_DT_CS_INTERFACE: {
            if (desc_length < 3) break;  // Mínimo: length, type, subtype

            uint8_t subtype = desc_data[2];

            if (current_context == Context::AUDIO_CONTROL) {
                // Descriptores de AudioControl
                switch (subtype) {
                    case AC_HEADER:
                        parse_ac_header(desc_data, desc_length, caps);
                        break;
                    case AC_CLOCK_SOURCE:
                        parse_clock_source(desc_data, desc_length, caps);
                        break;
                    case AC_INPUT_TERMINAL:
                        parse_input_terminal(desc_data, desc_length, caps);
                        break;
                    case AC_OUTPUT_TERMINAL:
                        parse_output_terminal(desc_data, desc_length, caps);
                        break;
                    case AC_FEATURE_UNIT:
                        if (desc_length >= 5) {
                            const uint8_t fu_id = desc_data[3];
                            caps.feature_unit_ids.push_back(fu_id);
                            LOGD("  AC Feature Unit (ID=%u)", fu_id);
                        }
                        break;
                    case AC_CLOCK_SELECTOR:
                        LOGD("  AC Clock Selector (ID=%u, pins=%u)",
                             desc_length >= 5 ? desc_data[3] : 0,
                             desc_length >= 5 ? desc_data[4] : 0);
                        break;
                    default:
                        LOG_TRACE("  AC CS_INTERFACE subtype 0x%02X (len=%u)",
                                  subtype, desc_length);
                        break;
                }
            } else if (current_context == Context::AUDIO_STREAMING &&
                       building_format)
            {
                // Descriptores de AudioStreaming
                switch (subtype) {
                    case AS_GENERAL:
                        parse_as_general(desc_data, desc_length, current_format);
                        break;
                    case AS_FORMAT_TYPE:
                        parse_format_type(desc_data, desc_length, current_format);
                        break;
                    default:
                        LOG_TRACE("  AS CS_INTERFACE subtype 0x%02X (len=%u)",
                                  subtype, desc_length);
                        break;
                }
            }
            break;
        }

        // ─── Class-Specific Endpoint Descriptor ──────────────────
        case usb::USB_DT_CS_ENDPOINT: {
            if (current_context == Context::AUDIO_STREAMING &&
                building_format && desc_length >= 3)
            {
                parse_iso_endpoint(desc_data, desc_length, current_format);
            }
            break;
        }

        // ─── Interface Association Descriptor ────────────────────
        case usb::USB_DT_INTERFACE_ASSOC: {
            if (desc_length >= sizeof(usb::InterfaceAssocDescriptor)) {
                const auto* iad = reinterpret_cast<const usb::InterfaceAssocDescriptor*>(desc_data);
                LOGD("IAD: firstIF=%u, count=%u, class=0x%02X",
                     iad->bFirstInterface, iad->bInterfaceCount,
                     iad->bFunctionClass);
            }
            break;
        }

        default:
            LOG_TRACE("Descriptor type 0x%02X, len=%u at offset %zu",
                      desc_type, desc_length, offset);
            break;
        }

        offset += desc_length;
    }

    // Guardar el último formato si estaba en construcción
    if (building_format && current_format.endpoint_address != 0) {
        caps.output_formats.push_back(current_format);
    }

    // Filtrar: solo mantener formatos de OUTPUT
    caps.output_formats.erase(
        std::remove_if(caps.output_formats.begin(), caps.output_formats.end(),
            [](const AudioFormatInfo& f) { return !f.is_output; }),
        caps.output_formats.end()
    );
}

// ═══════════════════════════════════════════════════════════════════════
// Parsers de descriptores individuales
// ═══════════════════════════════════════════════════════════════════════

void Uac2Parser::parse_ac_header(
    const uint8_t* data, size_t length,
    DeviceCapabilities& caps)
{
    if (length < sizeof(AcHeaderDescriptor)) return;

    const auto* hdr = reinterpret_cast<const AcHeaderDescriptor*>(data);
    caps.bcd_adc = hdr->bcdADC;

    LOGI("  AC Header: bcdADC=%X.%02X, category=%u, totalLength=%u",
         hdr->bcdADC >> 8, hdr->bcdADC & 0xFF,
         hdr->bCategory, hdr->wTotalLength);
}

void Uac2Parser::parse_clock_source(
    const uint8_t* data, size_t length,
    DeviceCapabilities& caps)
{
    if (length < sizeof(ClockSourceDescriptor)) return;

    const auto* cs = reinterpret_cast<const ClockSourceDescriptor*>(data);

    ClockSourceInfo info;
    info.clock_id       = cs->bClockID;
    info.attributes     = cs->bmAttributes;
    info.is_internal    = (cs->bmAttributes & 0x03) != CLK_TYPE_EXTERNAL;
    info.is_programmable = (cs->bmAttributes & 0x03) == CLK_TYPE_INTERNAL_PROG;
    info.synced_to_sof  = (cs->bmAttributes & CLK_SYNCED_TO_SOF) != 0;

    LOGI("  Clock Source: ID=%u, attr=0x%02X (%s%s%s)",
         cs->bClockID, cs->bmAttributes,
         info.is_internal ? "internal" : "external",
         info.is_programmable ? ", programmable" : "",
         info.synced_to_sof ? ", SOF-synced" : "");

    caps.clock_sources.push_back(info);
}

void Uac2Parser::parse_input_terminal(
    const uint8_t* data, size_t length,
    DeviceCapabilities& caps)
{
    if (length < sizeof(InputTerminalDescriptor)) return;

    const auto* it = reinterpret_cast<const InputTerminalDescriptor*>(data);

    LOGI("  Input Terminal: ID=%u, type=0x%04X, clockSrc=%u, ch=%u",
         it->bTerminalID, it->wTerminalType,
         it->bCSourceID, it->bNrChannels);
}

void Uac2Parser::parse_output_terminal(
    const uint8_t* data, size_t length,
    DeviceCapabilities& caps)
{
    if (length < sizeof(OutputTerminalDescriptor)) return;

    const auto* ot = reinterpret_cast<const OutputTerminalDescriptor*>(data);

    LOGI("  Output Terminal: ID=%u, type=0x%04X, src=%u, clockSrc=%u",
         ot->bTerminalID, ot->wTerminalType,
         ot->bSourceID, ot->bCSourceID);
}

void Uac2Parser::parse_as_general(
    const uint8_t* data, size_t length,
    AudioFormatInfo& fmt)
{
    if (length >= sizeof(AsGeneralDescriptor)) {
        // UAC 2.0 AS General (16 bytes)
        const auto* as = reinterpret_cast<const AsGeneralDescriptor*>(data);

        fmt.terminal_link   = as->bTerminalLink;
        fmt.format_type     = as->bFormatType;
        fmt.formats_bitmask = as->bmFormats;
        fmt.num_channels    = as->bNrChannels;

        fmt.is_pcm     = (as->bmFormats & FMT_PCM) != 0;
        fmt.is_dsd_raw = (as->bmFormats & FMT_RAW_DATA) != 0;

        LOGD("  AS General (UAC2): termLink=%u, fmtType=%u, bmFormats=0x%08X, ch=%u%s%s",
             as->bTerminalLink, as->bFormatType, as->bmFormats, as->bNrChannels,
             fmt.is_pcm ? " [PCM]" : "",
             fmt.is_dsd_raw ? " [DSD/RAW]" : "");
    } else if (length >= 7) {
        // UAC 1.0 AS General (7 bytes): bTerminalLink[3], bDelay[4], wFormatTag[5..6]
        fmt.terminal_link = data[3];
        const uint16_t format_tag = static_cast<uint16_t>(data[5] | (data[6] << 8));
        fmt.is_pcm = (format_tag == 0x0001);
        LOGD("  AS General (UAC1): termLink=%u, wFormatTag=0x%04X%s",
             fmt.terminal_link, format_tag, fmt.is_pcm ? " [PCM]" : "");
    }
}

void Uac2Parser::parse_format_type(
    const uint8_t* data, size_t length,
    AudioFormatInfo& fmt)
{
    if (length == sizeof(FormatTypeIDescriptor)) {
        // UAC 2.0 Format Type I (exactamente 6 bytes)
        const auto* ft = reinterpret_cast<const FormatTypeIDescriptor*>(data);
        if (ft->bFormatType == FORMAT_TYPE_I) {
            fmt.subslot_size   = ft->bSubslotSize;
            fmt.bit_resolution = ft->bBitResolution;
            LOGD("  Format Type I (UAC2): subslot=%uB, bitRes=%u",
                 ft->bSubslotSize, ft->bBitResolution);
        }
    } else if (length >= 8 && data[3] == FORMAT_TYPE_I) {
        // UAC 1.0 Format Type I (>= 8 bytes): ch[4], subFrame[5], bitRes[6], bSamFreqType[7]
        fmt.num_channels   = data[4];
        fmt.subslot_size   = data[5];
        fmt.bit_resolution = data[6];
        LOGD("  Format Type I (UAC1): ch=%u, subslot=%uB, bitRes=%u",
             fmt.num_channels, fmt.subslot_size, fmt.bit_resolution);
    }
}

void Uac2Parser::parse_iso_endpoint(
    const uint8_t* data, size_t length,
    AudioFormatInfo& /*fmt*/)
{
    if (length < sizeof(IsoEndpointDescriptor)) return;

    const auto* ep = reinterpret_cast<const IsoEndpointDescriptor*>(data);

    LOGD("  ISO EP Descriptor: attr=0x%02X, lockDelay=%u (units=%u)",
         ep->bmAttributes, ep->wLockDelay, ep->bLockDelayUnits);
}

// ═══════════════════════════════════════════════════════════════════════
// Clock Source sample rate query (UAC2 GET_RANGE)
// ═══════════════════════════════════════════════════════════════════════

bool Uac2Parser::query_clock_sample_rates(
    usb::UsbDevice& device,
    uint8_t clock_id,
    uint8_t ac_interface_number,
    ClockSourceInfo& clock_info)
{
    // Paso 1: Enviar GET_RANGE con buffer pequeño para obtener wNumSubRanges
    //
    // UAC2 5.2.5.1.1 — Clock Frequency Control
    //   bmRequestType: 0xA1 = CLASS | INTERFACE | DEVICE_TO_HOST
    //   bRequest:      RANGE (0x02)
    //   wValue:        CS_SAM_FREQ_CONTROL << 8 = 0x0100
    //   wIndex:        (clockID << 8) | interfaceNum

    constexpr uint8_t  bm_request_type = usb::USB_DIR_IN | usb::USB_TYPE_CLASS |
                                          usb::USB_RECIP_INTERFACE;
    constexpr uint8_t  b_request       = UAC2_RANGE;
    constexpr uint16_t w_value         = (CS_SAM_FREQ_CONTROL << 8);
    uint16_t           w_index         = static_cast<uint16_t>(
                                             (clock_id << 8) | ac_interface_number);

    // Primero, leer solo wNumSubRanges (2 bytes)
    uint16_t num_subranges = 0;
    int result = device.control_transfer(
        bm_request_type, b_request, w_value, w_index,
        &num_subranges, sizeof(num_subranges), 2000
    );

    if (result < static_cast<int>(sizeof(num_subranges))) {
        LOGW("GET_RANGE (count only) failed for clock %u: result=%d",
             clock_id, result);
        return false;
    }

    LOGD("Clock %u: %u sample rate subranges", clock_id, num_subranges);

    if (num_subranges == 0 || num_subranges > 256) {
        LOGW("Suspicious subrange count: %u", num_subranges);
        return false;
    }

    // Paso 2: Leer todos los subranges
    // Cada subrange: dMIN(4) + dMAX(4) + dRES(4) = 12 bytes
    size_t total_size = 2 + (num_subranges * 12);
    std::vector<uint8_t> range_data(total_size, 0);

    result = device.control_transfer(
        bm_request_type, b_request, w_value, w_index,
        range_data.data(), static_cast<uint16_t>(total_size), 2000
    );

    if (result < static_cast<int>(total_size)) {
        LOGW("GET_RANGE (full) failed for clock %u: expected %zu, got %d",
             clock_id, total_size, result);
        // Intentar usar lo que recibimos
        if (result < 2 + 12) return false;
        num_subranges = static_cast<uint16_t>(
            (result - 2) / 12);
    }

    // Paso 3: Parsear los subranges
    const uint8_t* ptr = range_data.data() + 2;  // Saltar wNumSubRanges

    for (uint16_t i = 0; i < num_subranges; ++i) {
        uint32_t d_min = 0, d_max = 0, d_res = 0;
        std::memcpy(&d_min, ptr + 0,  4);
        std::memcpy(&d_max, ptr + 4,  4);
        std::memcpy(&d_res, ptr + 8,  4);
        ptr += 12;

        if (d_min == d_max) {
            // Sample rate discreto
            clock_info.discrete_rates.push_back(d_min);
            LOGD("  Rate[%u]: %u Hz (discrete)", i, d_min);
        } else {
            // Rango continuo
            clock_info.is_continuous = true;
            clock_info.min_rate = d_min;
            clock_info.max_rate = d_max;
            clock_info.rate_step = d_res;
            LOGD("  Rate[%u]: %u – %u Hz (step %u)", i, d_min, d_max, d_res);

            // Generar rates discretos comunes dentro del rango
            // para que la UI pueda mostrarlos
            static const uint32_t common_rates[] = {
                44100, 48000, 88200, 96000, 176400, 192000,
                352800, 384000, 705600, 768000
            };
            for (uint32_t rate : common_rates) {
                if (rate >= d_min && rate <= d_max) {
                    clock_info.discrete_rates.push_back(rate);
                }
            }
        }
    }

    // Ordenar rates
    std::sort(clock_info.discrete_rates.begin(), clock_info.discrete_rates.end());

    // Eliminar duplicados
    clock_info.discrete_rates.erase(
        std::unique(clock_info.discrete_rates.begin(), clock_info.discrete_rates.end()),
        clock_info.discrete_rates.end()
    );

    return true;
}

// ═══════════════════════════════════════════════════════════════════════
// Hardware Volume query via AudioControl Feature Unit
// ═══════════════════════════════════════════════════════════════════════

void Uac2Parser::query_feature_unit_volume(
    usb::UsbDevice& device,
    uint8_t ac_interface_number,
    DeviceCapabilities& caps)
{
    constexpr uint8_t bm_in =
        usb::USB_DIR_IN | usb::USB_TYPE_CLASS | usb::USB_RECIP_INTERFACE;

    for (uint8_t fu_id : caps.feature_unit_ids) {
        const uint16_t w_index = static_cast<uint16_t>((fu_id << 8) | ac_interface_number);

        for (uint8_t ch = 0; ch <= 1; ++ch) {
            const uint16_t w_value = static_cast<uint16_t>((FU_VOLUME_CONTROL << 8) | ch);

            if (caps.uac_version >= 2) {
                uint8_t buf[64]{};
                const int rc = device.control_transfer(
                    bm_in, UAC2_RANGE, w_value, w_index,
                    buf, sizeof(buf), 1000
                );
                if (rc >= 8) {
                    uint16_t num_sub = 0;
                    int16_t w_min = 0, w_max = 0, w_res = 0;
                    std::memcpy(&num_sub, buf + 0, 2);
                    std::memcpy(&w_min,   buf + 2, 2);
                    std::memcpy(&w_max,   buf + 4, 2);
                    std::memcpy(&w_res,   buf + 6, 2);

                    if (num_sub >= 1 && w_max > w_min) {
                        caps.hw_volume.supported = true;
                        caps.hw_volume.feature_unit_id = fu_id;
                        caps.hw_volume.use_master_channel = (ch == 0);
                        caps.hw_volume.use_stereo_channels = (ch != 0);
                        caps.hw_volume.min_raw = w_min;
                        caps.hw_volume.max_raw = w_max;
                        caps.hw_volume.res_raw = (w_res > 0) ? w_res : 128;

                        int16_t cur = w_max;
                        if (device.control_transfer(bm_in, UAC2_CUR, w_value, w_index,
                                                    &cur, sizeof(cur), 500) == 2) {
                            caps.hw_volume.cur_raw = cur;
                        } else {
                            caps.hw_volume.cur_raw = w_max;
                        }

                        LOGI("Hardware Volume FU#%u (ch=%u): [%.2f dB .. %.2f dB], step=%.2f dB, cur=%.2f dB",
                             fu_id, ch,
                             caps.hw_volume.min_raw / 256.0,
                             caps.hw_volume.max_raw / 256.0,
                             caps.hw_volume.res_raw / 256.0,
                             caps.hw_volume.cur_raw / 256.0);
                        return;
                    }
                }
            }

            // Fallback UAC1 (GET_MIN / GET_MAX / GET_RES)
            int16_t w_min = 0, w_max = 0, w_res = 128;
            if (device.control_transfer(bm_in, UAC1_GET_MIN, w_value, w_index, &w_min, 2, 500) == 2 &&
                device.control_transfer(bm_in, UAC1_GET_MAX, w_value, w_index, &w_max, 2, 500) == 2 &&
                w_max > w_min)
            {
                (void)device.control_transfer(bm_in, UAC1_GET_RES, w_value, w_index, &w_res, 2, 500);
                caps.hw_volume.supported = true;
                caps.hw_volume.feature_unit_id = fu_id;
                caps.hw_volume.use_master_channel = (ch == 0);
                caps.hw_volume.use_stereo_channels = (ch != 0);
                caps.hw_volume.min_raw = w_min;
                caps.hw_volume.max_raw = w_max;
                caps.hw_volume.res_raw = (w_res > 0) ? w_res : 128;
                int16_t cur = w_max;
                if (device.control_transfer(bm_in, UAC1_GET_CUR, w_value, w_index, &cur, 2, 500) == 2) {
                    caps.hw_volume.cur_raw = cur;
                } else {
                    caps.hw_volume.cur_raw = w_max;
                }
                LOGI("Hardware Volume (UAC1) FU#%u (ch=%u): [%.2f .. %.2f dB]",
                     fu_id, ch, caps.hw_volume.min_raw / 256.0, caps.hw_volume.max_raw / 256.0);
                return;
            }
        }
    }
    LOGD("No UAC Feature Unit volume control reported by DAC (will use 64-bit SW volume for PCM)");
}

// ═══════════════════════════════════════════════════════════════════════
// Resolución de clock source para un terminal
// ═══════════════════════════════════════════════════════════════════════

uint8_t Uac2Parser::resolve_clock_for_terminal(
    uint8_t terminal_id,
    const DeviceCapabilities& caps,
    const std::span<const uint8_t>& config_data)
{
    // Buscar en los descriptores raw el Input Terminal con el ID dado
    // y devolver su bCSourceID.

    size_t offset = 0;
    bool in_audio_control = false;

    uint8_t resolved_id = 0;

    while (offset + 2 <= config_data.size()) {
        uint8_t len  = config_data[offset];
        uint8_t type = config_data[offset + 1];

        if (len < 2 || offset + len > config_data.size()) break;

        if (type == usb::USB_DT_INTERFACE && len >= sizeof(usb::InterfaceDescriptor)) {
            const auto* iface = reinterpret_cast<const usb::InterfaceDescriptor*>(
                config_data.data() + offset);
            in_audio_control = (iface->bInterfaceClass == usb::USB_CLASS_AUDIO &&
                                iface->bInterfaceSubClass == usb::USB_SUBCLASS_AUDIO_CONTROL);
        }

        if (in_audio_control && type == usb::USB_DT_CS_INTERFACE && len >= 4) {
            uint8_t subtype = config_data[offset + 2];
            uint8_t entity_id = config_data[offset + 3];

            if (subtype == AC_INPUT_TERMINAL && entity_id == terminal_id &&
                len >= sizeof(InputTerminalDescriptor))
            {
                const auto* it = reinterpret_cast<const InputTerminalDescriptor*>(
                    config_data.data() + offset);
                resolved_id = it->bCSourceID;
                break;
            }

            if (subtype == AC_OUTPUT_TERMINAL && entity_id == terminal_id &&
                len >= sizeof(OutputTerminalDescriptor))
            {
                const auto* ot = reinterpret_cast<const OutputTerminalDescriptor*>(
                    config_data.data() + offset);
                resolved_id = ot->bCSourceID;
                break;
            }
        }

        offset += len;
    }

    // Si resolved_id apunta a un AC_CLOCK_SELECTOR (muy común en FiiO KA13 / Savitech / XMOS),
    // seguir su primer pin baCSourceID[0] hasta el Clock Source real.
    if (resolved_id != 0) {
        size_t sel_off = 0;
        bool in_ac = false;
        while (sel_off + 2 <= config_data.size()) {
            uint8_t len  = config_data[sel_off];
            uint8_t type = config_data[sel_off + 1];
            if (len < 2 || sel_off + len > config_data.size()) break;

            if (type == usb::USB_DT_INTERFACE && len >= sizeof(usb::InterfaceDescriptor)) {
                const auto* iface = reinterpret_cast<const usb::InterfaceDescriptor*>(
                    config_data.data() + sel_off);
                in_ac = (iface->bInterfaceClass == usb::USB_CLASS_AUDIO &&
                         iface->bInterfaceSubClass == usb::USB_SUBCLASS_AUDIO_CONTROL);
            } else if (in_ac && type == usb::USB_DT_CS_INTERFACE && len >= 6 &&
                       config_data[sel_off + 2] == AC_CLOCK_SELECTOR &&
                       config_data[sel_off + 3] == resolved_id)
            {
                const uint8_t nr_pins = config_data[sel_off + 4];
                if (nr_pins >= 1) {
                    const uint8_t real_clk = config_data[sel_off + 5];
                    LOGI("Resolved Clock Selector ID=%u -> Clock Source ID=%u",
                         resolved_id, real_clk);
                    return real_clk;
                }
            }
            sel_off += len;
        }
        return resolved_id;
    }

    // Si no encontramos, devolver el primer clock source disponible
    if (!caps.clock_sources.empty()) {
        return caps.clock_sources[0].clock_id;
    }

    return 0;
}

} // namespace hifi::uac2
