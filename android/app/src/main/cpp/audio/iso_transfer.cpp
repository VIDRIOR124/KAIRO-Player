// ═══════════════════════════════════════════════════════════════════════
// iso_transfer.cpp — Implementación de URBs Isócronos UAC2 (usbdevfs)
// ═══════════════════════════════════════════════════════════════════════

#include "iso_transfer.h"
#include "logging.h"
#include "usb/usb_types.h"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <dlfcn.h>
#include <linux/usbdevice_fs.h>
#include <pthread.h>
#include <sys/ioctl.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>

namespace hifi::audio {

namespace {

/** Eleva la prioridad del hilo consumidor USB al nivel de audio en tiempo real. */
void elevate_realtime_thread_priority() {
    pthread_setname_np(pthread_self(), "HiFiUsbIsoRT");

    // Intentar SCHED_FIFO primero (funciona en algunos kernels/perfiles OEM)
    sched_param param{};
    param.sched_priority = 3;
    if (pthread_setschedparam(pthread_self(), SCHED_FIFO, &param) == 0) {
        LOGI("USB ISO thread running with SCHED_FIFO priority");
        return;
    }

    // Fallback estándar en Android NDK sin permisos root: nice -19 (URGENT_AUDIO)
    if (setpriority(PRIO_PROCESS, 0, -19) == 0) {
        LOGI("USB ISO thread priority elevated to nice=-19 (URGENT_AUDIO)");
    } else {
        LOGW("Could not set nice=-19 on USB ISO thread: %s", strerror(errno));
    }
}

// Guard RAII para ADPF (APerformanceHintSession, Android API 33+) resuelto en runtime con dlsym
// para mantener compatibilidad limpia con minSdk = 26 sin enlazar símbolos nuevos.
struct ScopedAdpfSession {
    using GetManagerFn = void* (*)();
    using CreateSessionFn = void* (*)(void*, const int32_t*, size_t, int64_t);
    using ReportActualFn = int (*)(void*, int64_t);
    using CloseSessionFn = void (*)(void*);

    void* lib = nullptr;
    void* session = nullptr;
    ReportActualFn report_fn = nullptr;
    CloseSessionFn close_fn = nullptr;

    explicit ScopedAdpfSession(int64_t target_duration_ns) noexcept {
        if (target_duration_ns <= 0) return;
        lib = dlopen("libandroid.so", RTLD_NOW);
        if (!lib) return;
        auto get_mgr = reinterpret_cast<GetManagerFn>(dlsym(lib, "APerformanceHint_getManager"));
        auto create  = reinterpret_cast<CreateSessionFn>(dlsym(lib, "APerformanceHint_createSession"));
        report_fn    = reinterpret_cast<ReportActualFn>(dlsym(lib, "APerformanceHint_reportActualWorkDuration"));
        close_fn     = reinterpret_cast<CloseSessionFn>(dlsym(lib, "APerformanceHint_closeSession"));
        if (!get_mgr || !create || !report_fn || !close_fn) return;
        void* mgr = get_mgr();
        if (!mgr) return;
        const int32_t tid = static_cast<int32_t>(syscall(SYS_gettid));
        session = create(mgr, &tid, 1, target_duration_ns);
        if (session) {
            LOGI("ADPF APerformanceHintSession active (tid=%d, target=%lld ns)",
                 tid, static_cast<long long>(target_duration_ns));
        }
    }

    void report_work(int64_t actual_ns) const noexcept {
        if (session && report_fn && actual_ns > 0) {
            (void)report_fn(session, actual_ns);
        }
    }

    ~ScopedAdpfSession() noexcept {
        if (session && close_fn) close_fn(session);
        if (lib) dlclose(lib);
    }

    ScopedAdpfSession(const ScopedAdpfSession&) = delete;
    ScopedAdpfSession& operator=(const ScopedAdpfSession&) = delete;
};

static inline int64_t monotonic_ns() noexcept {
    timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000000000LL + static_cast<int64_t>(ts.tv_nsec);
}

} // anonymous namespace

usbdevfs_urb* IsoTransferEngine::UrbSlot::urb_ptr() noexcept {
    if (urb_storage.empty()) return nullptr;
    return reinterpret_cast<usbdevfs_urb*>(urb_storage.data());
}

IsoTransferEngine::~IsoTransferEngine() {
    stop();
}

// ═══════════════════════════════════════════════════════════════════════
// Start / Stop
// ═══════════════════════════════════════════════════════════════════════

bool IsoTransferEngine::start(
    usb::UsbDevice& device,
    LockFreeRingBuffer& ring_buffer,
    const IsoStreamConfig& config)
{
    stop();

    if (!device.is_open()) {
        LOGE("IsoTransferEngine::start: USB device is not open");
        return false;
    }

    frame_bytes_ = static_cast<size_t>(config.channels) *
                   static_cast<size_t>(config.subslot_size);
    if (frame_bytes_ == 0 || config.max_packet_size < frame_bytes_ || config.sample_rate == 0) {
        LOGE("IsoTransferEngine::start: invalid stream config (frame=%zu, maxPkt=%u, rate=%u)",
             frame_bytes_, config.max_packet_size, config.sample_rate);
        return false;
    }

    fd_          = device.fd();
    ring_buffer_ = &ring_buffer;
    config_      = config;

    // Determinar velocidad del bus USB (3=High 480M, 5=Super 5G, 2=Full 12M)
    const int speed = device.get_speed();
    is_high_speed_  = (speed >= 3);
    packets_per_sec_ = is_high_speed_ ? 8000u : 1000u;

    // Inspeccionar descriptores raw para obtener bInterval exacto y feedback EP (si existe)
    inspect_streaming_descriptors(device);

    max_frames_per_pkt_ = static_cast<uint32_t>(config_.max_packet_size / frame_bytes_);
    rational_rem_       = 0;
    phase_q16_          = 0;
    dop_silence_marker_ = 0x05;

    feedback_step_q16_.store(0, std::memory_order_relaxed);
    frames_transmitted_.store(0, std::memory_order_relaxed);
    urbs_completed_.store(0, std::memory_order_relaxed);
    underrun_events_.store(0, std::memory_order_relaxed);
    measured_rate_hz_.store(config_.sample_rate, std::memory_order_relaxed);

    if (!allocate_urbs()) {
        LOGE("IsoTransferEngine::start: failed to allocate URB pools");
        return false;
    }

    LOGI("Starting ISO Engine: EP=0x%02X, %s (%u pkt/s), rate=%u Hz, frame=%zu B, maxPkt=%u B, feedbackEP=0x%02X",
         config_.endpoint_address,
         is_high_speed_ ? "High-Speed" : "Full-Speed",
         packets_per_sec_,
         config_.sample_rate,
         frame_bytes_,
         config_.max_packet_size,
         feedback_ep_addr_);

    running_.store(true, std::memory_order_release);

    // Encolar URBs opcionales de feedback asíncrono IN
    if (feedback_ep_addr_ != 0) {
        for (auto& fb_slot : feedback_urbs_) {
            if (!submit_feedback_urb(fb_slot)) {
                LOGW("Feedback EP 0x%02X rejected URB; falling back to nominal clock pacing",
                     feedback_ep_addr_);
                feedback_ep_addr_ = 0;
                break;
            }
        }
    }

    // Encolar todos los URBs iniciales de salida para llenar la cola del controlador xHCI
    size_t submitted_count = 0;
    for (auto& slot : out_urbs_) {
        if (fill_and_submit_out_urb(slot)) {
            ++submitted_count;
        } else {
            LOGE("Initial SUBMITURB failed on slot %zu", slot.index);
            break;
        }
    }

    if (submitted_count == 0) {
        running_.store(false, std::memory_order_release);
        discard_all_urbs();
        return false;
    }

    iso_thread_ = std::thread(&IsoTransferEngine::iso_thread_loop, this);
    return true;
}

void IsoTransferEngine::stop() {
    const bool was_running = running_.exchange(false, std::memory_order_acq_rel);
    if (was_running && fd_ >= 0) {
        // Despierta cualquier ioctl(USBDEVFS_REAPURB) bloqueado inmediatamente
        discard_all_urbs();
    }

    if (iso_thread_.joinable()) {
        iso_thread_.join();
    }

    // Drenar cualquier URB remanente en el kernel de forma no bloqueante
    if (fd_ >= 0) {
        void* reaped = nullptr;
        while (ioctl(fd_, USBDEVFS_REAPURBNDELAY, &reaped) == 0 && reaped != nullptr) {
            // Drenado limpio
        }
    }

    out_urbs_.clear();
    feedback_urbs_.clear();
    fd_ = -1;
    ring_buffer_ = nullptr;
}

// ═══════════════════════════════════════════════════════════════════════
// Inspección de bInterval y Feedback Endpoint en descriptores raw
// ═══════════════════════════════════════════════════════════════════════

void IsoTransferEngine::inspect_streaming_descriptors(const usb::UsbDevice& device) {
    feedback_ep_addr_ = 0;
    feedback_max_pkt_ = 0;

    auto cfg = device.config_descriptor_raw();
    size_t offset = 0;
    bool in_target_alt = false;

    while (offset + 2 <= cfg.size()) {
        const uint8_t len  = cfg[offset];
        const uint8_t type = cfg[offset + 1];
        if (len < 2 || offset + len > cfg.size()) break;

        if (type == usb::USB_DT_INTERFACE && len >= sizeof(usb::InterfaceDescriptor)) {
            const auto* iface = reinterpret_cast<const usb::InterfaceDescriptor*>(
                cfg.data() + offset);
            in_target_alt = (iface->bInterfaceNumber == config_.interface_num &&
                             iface->bAlternateSetting == config_.alt_setting);
        } else if (in_target_alt && type == usb::USB_DT_ENDPOINT &&
                   len >= sizeof(usb::EndpointDescriptor))
        {
            const auto* ep = reinterpret_cast<const usb::EndpointDescriptor*>(
                cfg.data() + offset);

            if (ep->bEndpointAddress == config_.endpoint_address) {
                // Calcular tasa de paquetes exacta según bInterval
                const uint8_t b_interval = std::clamp<uint8_t>(ep->bInterval, 1, 16);
                if (is_high_speed_) {
                    const uint32_t uframe_step = 1u << (b_interval - 1);
                    packets_per_sec_ = std::max<uint32_t>(125u, 8000u / uframe_step);
                } else {
                    packets_per_sec_ = 1000u;
                }
            } else if (ep->is_isochronous() && ep->is_input() &&
                       (config_.sync_type == usb::USB_ISO_SYNC_ASYNC) &&
                       ep->max_packet() >= 3 && ep->max_packet() <= 8)
            {
                feedback_ep_addr_ = ep->bEndpointAddress;
                feedback_max_pkt_ = ep->max_packet();
                LOGI("Detected UAC2 Async Feedback IN endpoint: 0x%02X (maxPkt=%u)",
                     feedback_ep_addr_, feedback_max_pkt_);
            }
        }

        offset += len;
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Pre-alocación de URBs (Zero-Allocation durante reproducción)
// ═══════════════════════════════════════════════════════════════════════

bool IsoTransferEngine::allocate_urbs() {
    const size_t out_urb_struct_bytes =
        sizeof(usbdevfs_urb) + kPacketsPerUrb * sizeof(usbdevfs_iso_packet_desc);
    const size_t out_payload_bytes =
        kPacketsPerUrb * static_cast<size_t>(config_.max_packet_size);

    out_urbs_.resize(kNumOutUrbs);
    for (size_t i = 0; i < kNumOutUrbs; ++i) {
        auto& slot = out_urbs_[i];
        slot.kind      = UrbKind::AUDIO_OUT;
        slot.index     = i;
        slot.in_flight = false;
        slot.urb_storage.assign(out_urb_struct_bytes, 0);
        slot.data_buffer.assign(out_payload_bytes, 0);
    }

    if (feedback_ep_addr_ != 0 && feedback_max_pkt_ > 0) {
        // 1 paquete por URB de feedback es suficiente (bInterval suele ser 4..8 en HS)
        const size_t fb_urb_struct_bytes =
            sizeof(usbdevfs_urb) + 1 * sizeof(usbdevfs_iso_packet_desc);
        feedback_urbs_.resize(kNumFeedbackUrbs);
        for (size_t i = 0; i < kNumFeedbackUrbs; ++i) {
            auto& slot = feedback_urbs_[i];
            slot.kind      = UrbKind::FEEDBACK_IN;
            slot.index     = i;
            slot.in_flight = false;
            slot.urb_storage.assign(fb_urb_struct_bytes, 0);
            slot.data_buffer.assign(feedback_max_pkt_, 0);
        }
    }

    return true;
}

// ═══════════════════════════════════════════════════════════════════════
// Cálculo exacto de frames por paquete + Feedback Asíncrono
// ═══════════════════════════════════════════════════════════════════════

uint32_t IsoTransferEngine::next_packet_frames() noexcept {
    const uint32_t fb_step = feedback_step_q16_.load(std::memory_order_relaxed);

    uint32_t frames = 0;
    if (fb_step > 0) {
        // Modo esclavo del cristal del DAC (UAC2 Asynchronous Feedback Q16.16)
        phase_q16_ += fb_step;
        frames = static_cast<uint32_t>(phase_q16_ >> 16);
        phase_q16_ &= 0xFFFFu;
    } else {
        // Acumulador racional exacto sin error de coma flotante:
        // Ej: 44100 / 8000 alterna 5 y 6 frames con promedio exacto 5.5125
        rational_rem_ += config_.sample_rate;
        frames = static_cast<uint32_t>(rational_rem_ / packets_per_sec_);
        rational_rem_ %= packets_per_sec_;
    }

    return std::min<uint32_t>(frames, max_frames_per_pkt_);
}

void IsoTransferEngine::write_silence_frames(uint8_t* dst, size_t frames) noexcept {
    if (frames == 0) return;

    if (config_.is_dsd_raw_stream) {
        // Silencio DSD nativo: patrón 0x69 (01101001b = 0 DC en 1-bit PDM)
        std::memset(dst, 0x69, frames * frame_bytes_);
        return;
    }

    if (!config_.is_dop_stream) {
        std::memset(dst, 0, frames * frame_bytes_);
        return;
    }

    // Silencio DoP v1.1: mantiene el DAC enganchado en DSD sin pops audibles.
    // Cada canal lleva: 16 bits de silencio DSD (0x6969) + 8 bits de marcador
    // alternado 0x05 / 0xFA en el MSB del subslot (24-bit o 32-bit little-endian).
    uint8_t* ptr = dst;
    for (size_t f = 0; f < frames; ++f) {
        const uint8_t marker = dop_silence_marker_;
        dop_silence_marker_ = (marker == 0x05) ? 0xFA : 0x05;

        for (uint8_t ch = 0; ch < config_.channels; ++ch) {
            if (config_.subslot_size == 4) {
                ptr[0] = 0x00;
                ptr[1] = 0x69;
                ptr[2] = 0x69;
                ptr[3] = marker;
                ptr += 4;
            } else if (config_.subslot_size == 3) {
                ptr[0] = 0x69;
                ptr[1] = 0x69;
                ptr[2] = marker;
                ptr += 3;
            } else {
                std::memset(ptr, 0, config_.subslot_size);
                ptr += config_.subslot_size;
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Empaquetado y envío de URBs
// ═══════════════════════════════════════════════════════════════════════

bool IsoTransferEngine::fill_and_submit_out_urb(UrbSlot& slot) {
    usbdevfs_urb* urb = slot.urb_ptr();
    uint8_t* dst = slot.data_buffer.data();
    size_t total_bytes = 0;
    uint64_t total_frames_in_urb = 0;
    bool had_underrun = false;

    for (size_t p = 0; p < kPacketsPerUrb; ++p) {
        const uint32_t pkt_frames = next_packet_frames();
        const size_t pkt_bytes    = static_cast<size_t>(pkt_frames) * frame_bytes_;

        if (pkt_frames > 0) {
            const size_t got_frames = ring_buffer_->read_frames(dst, pkt_frames);
            if (got_frames < pkt_frames) {
                const size_t missing = pkt_frames - got_frames;
                write_silence_frames(
                    dst + (got_frames * frame_bytes_),
                    missing
                );
                had_underrun = true;
            }
            dst += pkt_bytes;
            total_bytes += pkt_bytes;
            total_frames_in_urb += pkt_frames;
        }

        urb->iso_frame_desc[p].length        = static_cast<unsigned int>(pkt_bytes);
        urb->iso_frame_desc[p].actual_length = 0;
        urb->iso_frame_desc[p].status        = 0;
    }

    if (had_underrun) {
        underrun_events_.fetch_add(1, std::memory_order_relaxed);
    }

    urb->type              = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint          = config_.endpoint_address;
    urb->status            = 0;
    urb->flags             = USBDEVFS_URB_ISO_ASAP;
    urb->buffer            = slot.data_buffer.data();
    urb->buffer_length     = static_cast<int>(total_bytes);
    urb->actual_length     = 0;
    urb->start_frame       = 0;
    urb->number_of_packets = static_cast<int>(kPacketsPerUrb);
    urb->error_count       = 0;
    urb->signr             = 0;
    urb->usercontext       = &slot;

    if (ioctl(fd_, USBDEVFS_SUBMITURB, urb) < 0) {
        LOGE("SUBMITURB (OUT) failed: %s (errno=%d)", strerror(errno), errno);
        slot.in_flight = false;
        return false;
    }

    slot.in_flight = true;
    frames_transmitted_.fetch_add(total_frames_in_urb, std::memory_order_relaxed);
    return true;
}

bool IsoTransferEngine::submit_feedback_urb(UrbSlot& slot) {
    usbdevfs_urb* urb = slot.urb_ptr();

    urb->type              = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint          = feedback_ep_addr_;
    urb->status            = 0;
    urb->flags             = USBDEVFS_URB_ISO_ASAP;
    urb->buffer            = slot.data_buffer.data();
    urb->buffer_length     = static_cast<int>(feedback_max_pkt_);
    urb->actual_length     = 0;
    urb->start_frame       = 0;
    urb->number_of_packets = 1;
    urb->error_count       = 0;
    urb->signr             = 0;
    urb->usercontext       = &slot;

    urb->iso_frame_desc[0].length        = feedback_max_pkt_;
    urb->iso_frame_desc[0].actual_length = 0;
    urb->iso_frame_desc[0].status        = 0;

    if (ioctl(fd_, USBDEVFS_SUBMITURB, urb) < 0) {
        slot.in_flight = false;
        return false;
    }

    slot.in_flight = true;
    return true;
}

void IsoTransferEngine::handle_feedback_urb(const UrbSlot& slot) noexcept {
    const usbdevfs_urb* urb =
        reinterpret_cast<const usbdevfs_urb*>(slot.urb_storage.data());
    if (urb->iso_frame_desc[0].status != 0) return;

    const unsigned int actual = urb->iso_frame_desc[0].actual_length;
    const uint8_t* b = slot.data_buffer.data();

    uint32_t candidate_q16 = 0;
    if (is_high_speed_ && actual >= 4) {
        // UAC2 High-Speed: 16.16 fixed-point (samples por microframe)
        std::memcpy(&candidate_q16, b, 4);
    } else if (actual == 3) {
        // UAC1 / Full-Speed: 10.14 fixed-point -> convertir a 16.16 (<< 2)
        const uint32_t raw24 = static_cast<uint32_t>(b[0]) |
                               (static_cast<uint32_t>(b[1]) << 8) |
                               (static_cast<uint32_t>(b[2]) << 16);
        candidate_q16 = raw24 << 2;
    } else {
        return;
    }

    if (candidate_q16 == 0) return;

    // Validar que el feedback esté dentro de ±3% del nominal para ignorar basura inicial
    const uint64_t nominal_q16 =
        (static_cast<uint64_t>(config_.sample_rate) << 16) / packets_per_sec_;
    const uint64_t min_valid = (nominal_q16 * 97u) / 100u;
    const uint64_t max_valid = (nominal_q16 * 103u) / 100u;

    if (candidate_q16 >= min_valid && candidate_q16 <= max_valid) {
        feedback_step_q16_.store(candidate_q16, std::memory_order_relaxed);
        const uint32_t hz = static_cast<uint32_t>(
            (static_cast<uint64_t>(candidate_q16) * packets_per_sec_) >> 16);
        measured_rate_hz_.store(hz, std::memory_order_relaxed);
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Bucle de tiempo real (Consumer Thread)
// ═══════════════════════════════════════════════════════════════════════

void IsoTransferEngine::iso_thread_loop() {
    elevate_realtime_thread_priority();
    const int64_t urb_period_ns =
        (1000000000LL * static_cast<int64_t>(kPacketsPerUrb)) /
        static_cast<int64_t>(std::max<uint32_t>(1u, packets_per_sec_));
    ScopedAdpfSession adpf(urb_period_ns);
    uint32_t adpf_counter = 0;
    LOGI("USB Isochronous RT thread entered");

    while (running_.load(std::memory_order_acquire)) {
        usbdevfs_urb* reaped = nullptr;
        const int rc = ioctl(fd_, USBDEVFS_REAPURB, &reaped);

        if (rc < 0) {
            if (errno == EINTR || errno == EAGAIN) {
                continue;
            }
            if (!running_.load(std::memory_order_acquire)) {
                break;
            }
            // ENODEV = desconexión física del cable USB
            LOGE("USBDEVFS_REAPURB error: %s (errno=%d), stopping ISO loop",
                 strerror(errno), errno);
            running_.store(false, std::memory_order_release);
            break;
        }

        if (reaped == nullptr || reaped->usercontext == nullptr) {
            continue;
        }

        auto* slot = static_cast<UrbSlot*>(reaped->usercontext);
        slot->in_flight = false;

        if (!running_.load(std::memory_order_acquire)) {
            break;
        }

        if (slot->kind == UrbKind::AUDIO_OUT) {
            urbs_completed_.fetch_add(1, std::memory_order_relaxed);
            const bool sample_adpf = (adpf.session != nullptr) && ((++adpf_counter & 0x0Fu) == 0u);
            const int64_t t0 = sample_adpf ? monotonic_ns() : 0;
            const bool submitted = fill_and_submit_out_urb(*slot);
            if (sample_adpf) {
                adpf.report_work(monotonic_ns() - t0);
            }
            if (!submitted) {
                LOGE("Failed to resubmit audio OUT URB, stopping ISO loop");
                running_.store(false, std::memory_order_release);
                break;
            }
        } else if (slot->kind == UrbKind::FEEDBACK_IN) {
            handle_feedback_urb(*slot);
            // Si el re-submit de feedback falla, no abortamos el audio OUT
            (void)submit_feedback_urb(*slot);
        }
    }

    LOGI("USB Isochronous RT thread exited cleanly");
}

void IsoTransferEngine::discard_all_urbs() noexcept {
    if (fd_ < 0) return;

    for (auto& slot : out_urbs_) {
        if (slot.in_flight && slot.urb_ptr() != nullptr) {
            (void)ioctl(fd_, USBDEVFS_DISCARDURB, slot.urb_ptr());
        }
    }
    for (auto& slot : feedback_urbs_) {
        if (slot.in_flight && slot.urb_ptr() != nullptr) {
            (void)ioctl(fd_, USBDEVFS_DISCARDURB, slot.urb_ptr());
        }
    }
}

} // namespace hifi::audio
