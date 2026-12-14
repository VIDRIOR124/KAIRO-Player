// ═══════════════════════════════════════════════════════════════════════
// usb_device.cpp — Implementación de operaciones USB de bajo nivel
// ═══════════════════════════════════════════════════════════════════════

#include "usb_device.h"
#include "logging.h"

#include <unistd.h>
#include <cerrno>
#include <cstring>
#include <sys/ioctl.h>
#include <linux/usbdevice_fs.h>

namespace hifi::usb {

// ─────────────────────────────────────────────────────────────────
// Lifecycle
// ─────────────────────────────────────────────────────────────────

UsbDevice::~UsbDevice() {
    close();
}

UsbDevice::UsbDevice(UsbDevice&& other) noexcept
    : fd_(other.fd_),
      owns_fd_(other.owns_fd_),
      raw_desc_buffer_(std::move(other.raw_desc_buffer_)),
      config_desc_offset_(other.config_desc_offset_),
      config_desc_length_(other.config_desc_length_)
{
    other.fd_ = -1;
    other.owns_fd_ = false;
}

UsbDevice& UsbDevice::operator=(UsbDevice&& other) noexcept {
    if (this != &other) {
        close();
        fd_ = other.fd_;
        owns_fd_ = other.owns_fd_;
        raw_desc_buffer_ = std::move(other.raw_desc_buffer_);
        config_desc_offset_ = other.config_desc_offset_;
        config_desc_length_ = other.config_desc_length_;
        other.fd_ = -1;
        other.owns_fd_ = false;
    }
    return *this;
}

bool UsbDevice::open(int fd, std::span<const uint8_t> external_raw_descriptors) {
    if (fd < 0) {
        LOGE("open(): invalid fd=%d", fd);
        return false;
    }

    close();
    fd_ = fd;
    owns_fd_ = false;  // Android es dueño del fd, NUNCA lo cerramos nosotros

    LOGI("Opening USB device with fd=%d (external_raw=%zu bytes)",
         fd_, external_raw_descriptors.size());

    if (!external_raw_descriptors.empty()) {
        raw_desc_buffer_.assign(
            external_raw_descriptors.begin(),
            external_raw_descriptors.end()
        );
        if (!validate_and_locate_descriptors()) {
            LOGW("External raw descriptors failed validation; trying direct fd read");
            raw_desc_buffer_.clear();
            if (!read_raw_descriptors()) {
                LOGE("Failed to read raw descriptors from fd=%d", fd_);
                fd_ = -1;
                return false;
            }
        }
    } else if (!read_raw_descriptors()) {
        LOGE("Failed to read raw descriptors from fd=%d", fd_);
        fd_ = -1;
        return false;
    }

    LOGI("USB device opened successfully. Descriptors=%zu bytes (config=%zu bytes)",
         raw_desc_buffer_.size(), config_desc_length_);

    return true;
}

void UsbDevice::close() {
    if (fd_ >= 0) {
        LOGI("Closing USB device wrapper (fd=%d, owns_fd=%s)",
             fd_, owns_fd_ ? "true" : "false");

        // NUNCA cerramos el fd — es propiedad de Android UsbDeviceConnection.
        // Si lo cerráramos, Android crashearía al intentar usarlo después.
        fd_ = -1;
    }

    raw_desc_buffer_.clear();
    config_desc_offset_ = 0;
    config_desc_length_ = 0;
}

// ─────────────────────────────────────────────────────────────────
// Lectura de descriptores raw
// ─────────────────────────────────────────────────────────────────

bool UsbDevice::read_raw_descriptors() {
    // En Linux/Android usbdevfs, lseek(SEEK_END) suele fallar con EINVAL/ESPIPE.
    // Leemos secuencialmente desde offset 0 en bloques hasta EOF.
    (void)lseek(fd_, 0, SEEK_SET);

    raw_desc_buffer_.clear();
    uint8_t chunk[4096];

    while (raw_desc_buffer_.size() < 65536) {
        const ssize_t n = read(fd_, chunk, sizeof(chunk));
        if (n < 0) {
            if (errno == EINTR) continue;
            LOGE("read(fd=%d) descriptors failed: %s (errno=%d)",
                 fd_, strerror(errno), errno);
            break;
        }
        if (n == 0) break;
        raw_desc_buffer_.insert(raw_desc_buffer_.end(), chunk, chunk + n);
    }

    LOGD("Read %zu bytes directly from USB device node", raw_desc_buffer_.size());
    return validate_and_locate_descriptors();
}

bool UsbDevice::validate_and_locate_descriptors() {
    if (raw_desc_buffer_.size() < sizeof(DeviceDescriptor)) {
        LOGE("Descriptor buffer too small: %zu bytes (need at least %zu)",
             raw_desc_buffer_.size(), sizeof(DeviceDescriptor));
        raw_desc_buffer_.clear();
        return false;
    }

    const auto* dev_desc = device_descriptor();
    if (dev_desc->bLength != sizeof(DeviceDescriptor) ||
        dev_desc->bDescriptorType != USB_DT_DEVICE) {
        LOGE("Invalid device descriptor: bLength=%u, bDescriptorType=0x%02X",
             dev_desc->bLength, dev_desc->bDescriptorType);
        raw_desc_buffer_.clear();
        return false;
    }

    LOGI("Device Descriptor: USB %X.%02X, VID=0x%04X, PID=0x%04X, numCfg=%u",
         dev_desc->bcdUSB >> 8, dev_desc->bcdUSB & 0xFF,
         dev_desc->idVendor, dev_desc->idProduct, dev_desc->bNumConfigurations);

    config_desc_offset_ = sizeof(DeviceDescriptor);

    if (raw_desc_buffer_.size() >= config_desc_offset_ + sizeof(ConfigDescriptor)) {
        const auto* cfg = reinterpret_cast<const ConfigDescriptor*>(
            raw_desc_buffer_.data() + config_desc_offset_);

        if (cfg->bDescriptorType == USB_DT_CONFIG) {
            config_desc_length_ = cfg->wTotalLength;

            if (config_desc_offset_ + config_desc_length_ > raw_desc_buffer_.size()) {
                LOGW("Config descriptor wTotalLength (%u) exceeds buffer. "
                     "Clamping to available data (%zu)",
                     cfg->wTotalLength,
                     raw_desc_buffer_.size() - config_desc_offset_);
                config_desc_length_ = raw_desc_buffer_.size() - config_desc_offset_;
            }

            LOGI("Config Descriptor: wTotalLength=%u, bNumInterfaces=%u",
                 cfg->wTotalLength, cfg->bNumInterfaces);
        } else {
            LOGW("Expected Config Descriptor at offset %zu, got type 0x%02X",
                 config_desc_offset_, cfg->bDescriptorType);
            config_desc_length_ = raw_desc_buffer_.size() - config_desc_offset_;
        }
    }

    return true;
}

// ─────────────────────────────────────────────────────────────────
// Descriptor access
// ─────────────────────────────────────────────────────────────────

const DeviceDescriptor* UsbDevice::device_descriptor() const {
    if (raw_desc_buffer_.size() < sizeof(DeviceDescriptor)) {
        return nullptr;
    }
    return reinterpret_cast<const DeviceDescriptor*>(raw_desc_buffer_.data());
}

std::span<const uint8_t> UsbDevice::config_descriptor_raw() const {
    if (config_desc_length_ == 0 ||
        config_desc_offset_ + config_desc_length_ > raw_desc_buffer_.size()) {
        return {};
    }
    return {raw_desc_buffer_.data() + config_desc_offset_, config_desc_length_};
}

std::span<const uint8_t> UsbDevice::raw_descriptors() const {
    return {raw_desc_buffer_.data(), raw_desc_buffer_.size()};
}

// ─────────────────────────────────────────────────────────────────
// USB Control Transfer
// ─────────────────────────────────────────────────────────────────

int UsbDevice::control_transfer(
    uint8_t  request_type,
    uint8_t  request,
    uint16_t value,
    uint16_t index,
    void*    data,
    uint16_t length,
    uint32_t timeout_ms)
{
    if (fd_ < 0) {
        LOGE("control_transfer: device not open");
        return -1;
    }

    struct usbdevfs_ctrltransfer ctrl = {};
    ctrl.bRequestType = request_type;
    ctrl.bRequest     = request;
    ctrl.wValue       = value;
    ctrl.wIndex       = index;
    ctrl.wLength      = length;
    ctrl.timeout      = timeout_ms;
    ctrl.data         = data;

    LOG_TRACE("control_transfer: type=0x%02X req=0x%02X val=0x%04X idx=0x%04X len=%u",
              request_type, request, value, index, length);

    int result = ioctl(fd_, USBDEVFS_CONTROL, &ctrl);

    if (result < 0) {
        LOGW("control_transfer failed: %s (errno=%d)", strerror(errno), errno);
        return -1;
    }

    LOG_TRACE("control_transfer: %d bytes transferred", result);
    return result;
}

// ─────────────────────────────────────────────────────────────────
// Interface management
// ─────────────────────────────────────────────────────────────────

bool UsbDevice::claim_interface(int interface_number, bool detach_kernel_driver) {
    if (fd_ < 0) {
        LOGE("claim_interface: device not open");
        return false;
    }

    if (detach_kernel_driver) {
#ifdef USBDEVFS_DISCONNECT_CLAIM
        // Operación atómica del kernel Linux: desacopla snd-usb-audio y reclama en 1 paso
        struct usbdevfs_disconnect_claim dc = {};
        dc.interface = static_cast<unsigned int>(interface_number);
        dc.flags     = 0; // Desconectar cualquier driver del kernel
        if (ioctl(fd_, USBDEVFS_DISCONNECT_CLAIM, &dc) == 0) {
            LOGI("Claimed interface %d via DISCONNECT_CLAIM (exclusive)", interface_number);
            return true;
        }
        LOGD("DISCONNECT_CLAIM(%d) returned %s (errno=%d); trying 2-step disconnect+claim",
             interface_number, strerror(errno), errno);
#endif
        struct usbdevfs_ioctl command = {};
        command.ifno       = interface_number;
        command.ioctl_code = USBDEVFS_DISCONNECT;
        command.data       = nullptr;

        int detach_res = ioctl(fd_, USBDEVFS_IOCTL, &command);
        if (detach_res == 0) {
            LOGI("Detached kernel driver (snd-usb-audio) from interface %d",
                 interface_number);
        } else if (errno != ENODATA && errno != ENOTTY && errno != EINVAL) {
            LOGD("Kernel driver detach on interface %d returned: %s (errno=%d)",
                 interface_number, strerror(errno), errno);
        }
    }

    unsigned int ifnum = static_cast<unsigned int>(interface_number);
    int result = ioctl(fd_, USBDEVFS_CLAIMINTERFACE, &ifnum);

    if (result < 0) {
        LOGE("CLAIMINTERFACE(%d) failed: %s (errno=%d)",
             interface_number, strerror(errno), errno);
        return false;
    }

    LOGI("Claimed interface %d (exclusive)", interface_number);
    return true;
}

bool UsbDevice::release_interface(int interface_number) {
    if (fd_ < 0) {
        LOGE("release_interface: device not open");
        return false;
    }

    unsigned int ifnum = static_cast<unsigned int>(interface_number);
    int result = ioctl(fd_, USBDEVFS_RELEASEINTERFACE, &ifnum);

    if (result < 0) {
        LOGW("RELEASEINTERFACE(%d) failed: %s", interface_number, strerror(errno));
        return false;
    }

    LOGI("Released interface %d", interface_number);
    return true;
}

bool UsbDevice::set_interface(int interface_number, int alt_setting) {
    if (fd_ < 0) {
        LOGE("set_interface: device not open");
        return false;
    }

    struct usbdevfs_setinterface si = {};
    si.interface  = static_cast<unsigned int>(interface_number);
    si.altsetting = static_cast<unsigned int>(alt_setting);

    int result = ioctl(fd_, USBDEVFS_SETINTERFACE, &si);

    if (result < 0) {
        LOGE("SETINTERFACE(%d, alt=%d) failed: %s",
             interface_number, alt_setting, strerror(errno));
        return false;
    }

    LOGI("Set interface %d to alternate setting %d", interface_number, alt_setting);
    return true;
}

int UsbDevice::get_speed() const {
    if (fd_ < 0) return 3; // Default High-Speed

#ifdef USBDEVFS_GET_SPEED
    int speed = ioctl(fd_, USBDEVFS_GET_SPEED, nullptr);
    if (speed > 0) {
        LOGD("USB bus speed reported by kernel: %d", speed);
        return speed;
    }
#endif
    // Fallback por bcdUSB: >= 0x0200 en UAC2 suele operar en High-Speed
    const auto* desc = device_descriptor();
    if (desc && desc->bcdUSB < 0x0200) {
        return 2; // USB_SPEED_FULL (12 Mbps, 1 ms frames)
    }
    return 3; // USB_SPEED_HIGH (480 Mbps, 125 us microframes)
}

} // namespace hifi::usb
