#pragma once
// ═══════════════════════════════════════════════════════════════════════
// usb_types.h — Estructuras de descriptores USB estándar (USB 2.0 spec)
// ═══════════════════════════════════════════════════════════════════════
//
// Definiciones propias en lugar de depender de <linux/usb/ch9.h>
// para portabilidad entre versiones de NDK.
//
// Todas las estructuras usan __attribute__((packed)) para garantizar
// alineación exacta con los bytes leídos del bus USB.
// ═══════════════════════════════════════════════════════════════════════

#include <cstdint>

namespace hifi::usb {

// ─────────────────────────────────────────────────────────────────
// Descriptor type constants (bDescriptorType)
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t USB_DT_DEVICE          = 0x01;
constexpr uint8_t USB_DT_CONFIG          = 0x02;
constexpr uint8_t USB_DT_STRING          = 0x03;
constexpr uint8_t USB_DT_INTERFACE       = 0x04;
constexpr uint8_t USB_DT_ENDPOINT        = 0x05;
constexpr uint8_t USB_DT_DEVICE_QUALIFIER = 0x06;
constexpr uint8_t USB_DT_INTERFACE_ASSOC = 0x0B;
constexpr uint8_t USB_DT_CS_INTERFACE    = 0x24;  // Class-specific interface
constexpr uint8_t USB_DT_CS_ENDPOINT     = 0x25;  // Class-specific endpoint

// ─────────────────────────────────────────────────────────────────
// Interface class / subclass
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t USB_CLASS_AUDIO            = 0x01;
constexpr uint8_t USB_SUBCLASS_AUDIO_CONTROL = 0x01;
constexpr uint8_t USB_SUBCLASS_AUDIO_STREAM  = 0x02;
constexpr uint8_t USB_SUBCLASS_MIDI_STREAM   = 0x03;

// Interface protocol (para detección de versión UAC)
constexpr uint8_t USB_AUDIO_PROTOCOL_NONE    = 0x00;  // UAC1
constexpr uint8_t USB_AUDIO_PROTOCOL_V2      = 0x20;  // UAC2
constexpr uint8_t USB_AUDIO_PROTOCOL_V3      = 0x30;  // UAC3

// ─────────────────────────────────────────────────────────────────
// Endpoint transfer types (bmAttributes bits 1:0)
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t USB_ENDPOINT_XFER_CONTROL = 0x00;
constexpr uint8_t USB_ENDPOINT_XFER_ISOC    = 0x01;
constexpr uint8_t USB_ENDPOINT_XFER_BULK    = 0x02;
constexpr uint8_t USB_ENDPOINT_XFER_INT     = 0x03;
constexpr uint8_t USB_ENDPOINT_XFER_MASK    = 0x03;

// Endpoint direction (bEndpointAddress bit 7)
constexpr uint8_t USB_ENDPOINT_DIR_OUT      = 0x00;
constexpr uint8_t USB_ENDPOINT_DIR_IN       = 0x80;
constexpr uint8_t USB_ENDPOINT_DIR_MASK     = 0x80;
constexpr uint8_t USB_ENDPOINT_ADDR_MASK    = 0x0F;

// Isochronous sync type (bmAttributes bits 3:2)
constexpr uint8_t USB_ISO_SYNC_NONE         = 0x00;
constexpr uint8_t USB_ISO_SYNC_ASYNC        = 0x04;
constexpr uint8_t USB_ISO_SYNC_ADAPTIVE     = 0x08;
constexpr uint8_t USB_ISO_SYNC_SYNC         = 0x0C;
constexpr uint8_t USB_ISO_SYNC_MASK         = 0x0C;

// ─────────────────────────────────────────────────────────────────
// Control transfer constants
// ─────────────────────────────────────────────────────────────────
constexpr uint8_t USB_REQ_GET_DESCRIPTOR    = 0x06;
constexpr uint8_t USB_DIR_IN                = 0x80;
constexpr uint8_t USB_DIR_OUT               = 0x00;
constexpr uint8_t USB_TYPE_STANDARD         = 0x00;
constexpr uint8_t USB_TYPE_CLASS            = 0x20;
constexpr uint8_t USB_TYPE_VENDOR           = 0x40;
constexpr uint8_t USB_RECIP_DEVICE          = 0x00;
constexpr uint8_t USB_RECIP_INTERFACE       = 0x01;
constexpr uint8_t USB_RECIP_ENDPOINT        = 0x02;

// ─────────────────────────────────────────────────────────────────
// Standard USB Descriptor Structures (packed, little-endian)
// ─────────────────────────────────────────────────────────────────

/** USB Device Descriptor — 18 bytes (USB 2.0 spec Table 9-8) */
struct __attribute__((packed)) DeviceDescriptor {
    uint8_t  bLength;            // 18
    uint8_t  bDescriptorType;    // USB_DT_DEVICE (0x01)
    uint16_t bcdUSB;             // USB spec release (0x0200 = USB 2.0)
    uint8_t  bDeviceClass;
    uint8_t  bDeviceSubClass;
    uint8_t  bDeviceProtocol;
    uint8_t  bMaxPacketSize0;    // EP0 max packet size (8, 16, 32, 64)
    uint16_t idVendor;
    uint16_t idProduct;
    uint16_t bcdDevice;          // Device release number
    uint8_t  iManufacturer;      // String descriptor index
    uint8_t  iProduct;           // String descriptor index
    uint8_t  iSerialNumber;      // String descriptor index
    uint8_t  bNumConfigurations;
};
static_assert(sizeof(DeviceDescriptor) == 18);

/** USB Configuration Descriptor header — 9 bytes (Table 9-10) */
struct __attribute__((packed)) ConfigDescriptor {
    uint8_t  bLength;            // 9
    uint8_t  bDescriptorType;    // USB_DT_CONFIG (0x02)
    uint16_t wTotalLength;       // Total length of all descriptors
    uint8_t  bNumInterfaces;
    uint8_t  bConfigurationValue;
    uint8_t  iConfiguration;
    uint8_t  bmAttributes;
    uint8_t  bMaxPower;          // In 2mA units
};
static_assert(sizeof(ConfigDescriptor) == 9);

/** USB Interface Descriptor — 9 bytes (Table 9-12) */
struct __attribute__((packed)) InterfaceDescriptor {
    uint8_t  bLength;            // 9
    uint8_t  bDescriptorType;    // USB_DT_INTERFACE (0x04)
    uint8_t  bInterfaceNumber;
    uint8_t  bAlternateSetting;
    uint8_t  bNumEndpoints;
    uint8_t  bInterfaceClass;
    uint8_t  bInterfaceSubClass;
    uint8_t  bInterfaceProtocol;
    uint8_t  iInterface;
};
static_assert(sizeof(InterfaceDescriptor) == 9);

/** USB Endpoint Descriptor — 7 bytes (Table 9-13) */
struct __attribute__((packed)) EndpointDescriptor {
    uint8_t  bLength;            // 7 (o 9 para audio)
    uint8_t  bDescriptorType;    // USB_DT_ENDPOINT (0x05)
    uint8_t  bEndpointAddress;
    uint8_t  bmAttributes;
    uint16_t wMaxPacketSize;
    uint8_t  bInterval;

    [[nodiscard]] bool is_isochronous() const {
        return (bmAttributes & USB_ENDPOINT_XFER_MASK) == USB_ENDPOINT_XFER_ISOC;
    }

    [[nodiscard]] bool is_output() const {
        return (bEndpointAddress & USB_ENDPOINT_DIR_MASK) == USB_ENDPOINT_DIR_OUT;
    }

    [[nodiscard]] bool is_input() const {
        return (bEndpointAddress & USB_ENDPOINT_DIR_MASK) == USB_ENDPOINT_DIR_IN;
    }

    [[nodiscard]] uint8_t address() const {
        return bEndpointAddress & USB_ENDPOINT_ADDR_MASK;
    }

    /** Sync type for isochronous endpoints */
    [[nodiscard]] uint8_t sync_type() const {
        return bmAttributes & USB_ISO_SYNC_MASK;
    }

    /** Effective max packet size (bits 10:0 of wMaxPacketSize) */
    [[nodiscard]] uint16_t max_packet() const {
        return wMaxPacketSize & 0x07FF;
    }

    /** Transactions per microframe (bits 12:11) — for high-bandwidth ISO */
    [[nodiscard]] uint8_t transactions_per_microframe() const {
        return ((wMaxPacketSize >> 11) & 0x03) + 1;
    }
};
static_assert(sizeof(EndpointDescriptor) == 7);

/** Interface Association Descriptor — 8 bytes (ECN) */
struct __attribute__((packed)) InterfaceAssocDescriptor {
    uint8_t  bLength;            // 8
    uint8_t  bDescriptorType;    // USB_DT_INTERFACE_ASSOC (0x0B)
    uint8_t  bFirstInterface;
    uint8_t  bInterfaceCount;
    uint8_t  bFunctionClass;
    uint8_t  bFunctionSubClass;
    uint8_t  bFunctionProtocol;
    uint8_t  iFunction;
};
static_assert(sizeof(InterfaceAssocDescriptor) == 8);

// ─────────────────────────────────────────────────────────────────
// Generic descriptor header — para walking del descriptor tree
// ─────────────────────────────────────────────────────────────────

/** Cabecera genérica: los primeros 2 bytes de CUALQUIER descriptor USB */
struct __attribute__((packed)) DescriptorHeader {
    uint8_t bLength;
    uint8_t bDescriptorType;
};
static_assert(sizeof(DescriptorHeader) == 2);

} // namespace hifi::usb
