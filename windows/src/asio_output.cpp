// ═══════════════════════════════════════════════════════════════════════
// asio_output.cpp — Loader dinámico COM/ASIO 2.3 (Bit-Perfect PCM + DSD)
//                   con hilo COM STA dedicado + HWND propio y cierre seguro
// ═══════════════════════════════════════════════════════════════════════

#include "asio_output.h"
#include "logging.h"

#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <objbase.h>

#include <algorithm>
#include <cstring>

namespace hifi::win {

namespace {

// Constantes del estándar abierto Steinberg ASIO 2.3 (ABI Windows x64)
constexpr long kAsioOk                  = 0;
constexpr long kAsioSuccess             = 0x3F4847A0L;
constexpr long kAsioFutureSetIoFormat   = 0x23111961L;
constexpr long kAsioFutureGetIoFormat   = 0x23111983L;
constexpr long kAsioFutureCanDoIoFormat = 0x23112004L;

constexpr long kAsioIoFormatPcm = 0;
constexpr long kAsioIoFormatDsd = 1;

constexpr long kAsioStInt16Lsb    = 16;
constexpr long kAsioStInt24Lsb    = 17;
constexpr long kAsioStInt32Lsb    = 18;
constexpr long kAsioStFloat32Lsb  = 19;
constexpr long kAsioStFloat64Lsb  = 20;
constexpr long kAsioStInt32Lsb16  = 21;
constexpr long kAsioStInt32Lsb18  = 22;
constexpr long kAsioStInt32Lsb20  = 23;
constexpr long kAsioStInt32Lsb24  = 24;
constexpr long kAsioStDsdInt8Lsb1 = 32;
constexpr long kAsioStDsdInt8Msb1 = 33;

constexpr long kAsioSelectorSupported    = 1;
constexpr long kAsioEngineVersion        = 2;
constexpr long kAsioResetRequest         = 3;
constexpr long kAsioBufferSizeChange     = 4;
constexpr long kAsioResyncRequest        = 5;
constexpr long kAsioLatenciesChanged     = 6;
constexpr long kAsioSupportsTimeInfo     = 7;
constexpr long kAsioSupportsTimeCode     = 8;

#pragma pack(push, 4)
struct AsioChannelInfo {
    long channel;
    long isInput;
    long isActive;
    long channelGroup;
    long type;
    char name[32];
};

struct AsioBufferInfo {
    long  isInput;
    long  channelNum;
    void* buffers[2];
};

struct AsioIoFormat {
    long formatType;
    char future[512 - sizeof(long)];
};

struct AsioCallbacks {
    void (*bufferSwitch)(long doubleBufferIndex, long directProcess);
    void (*sampleRateDidChange)(double sRate);
    long (*asioMessage)(long selector, long value, void* message, double* opt);
    void* (*bufferSwitchTimeInfo)(void* params, long doubleBufferIndex, long directProcess);
};
#pragma pack(pop)

// Interfaz COM vtable C explícita de IASIO en Windows x64
// (inmune a -fdevirtualize de GCC -O2 sobre interfaces puras en namespace anónimo)
struct IAsioObj;
struct IAsioVtbl {
    HRESULT (STDMETHODCALLTYPE* QueryInterface)(IAsioObj*, REFIID, void**);
    ULONG   (STDMETHODCALLTYPE* AddRef)(IAsioObj*);
    ULONG   (STDMETHODCALLTYPE* Release)(IAsioObj*);
    long    (*init)(IAsioObj*, void* sysHandle);
    void    (*getDriverName)(IAsioObj*, char* name);
    long    (*getDriverVersion)(IAsioObj*);
    void    (*getErrorMessage)(IAsioObj*, char* string);
    long    (*start)(IAsioObj*);
    long    (*stop)(IAsioObj*);
    long    (*getChannels)(IAsioObj*, long* numInputChannels, long* numOutputChannels);
    long    (*getLatencies)(IAsioObj*, long* inputLatency, long* outputLatency);
    long    (*getBufferSize)(IAsioObj*, long* minSize, long* maxSize, long* preferredSize, long* granularity);
    long    (*canSampleRate)(IAsioObj*, double sampleRate);
    long    (*getSampleRate)(IAsioObj*, double* sampleRate);
    long    (*setSampleRate)(IAsioObj*, double sampleRate);
    long    (*getClockSources)(IAsioObj*, void* clocks, long* numSources);
    long    (*setClockSource)(IAsioObj*, long reference);
    long    (*getSamplePosition)(IAsioObj*, void* sPos, void* tStamp);
    long    (*getChannelInfo)(IAsioObj*, AsioChannelInfo* info);
    long    (*createBuffers)(IAsioObj*, AsioBufferInfo* bufferInfos, long numChannels, long bufferSize, AsioCallbacks* callbacks);
    long    (*disposeBuffers)(IAsioObj*);
    long    (*controlPanel)(IAsioObj*);
    long    (*future)(IAsioObj*, long selector, void* opt);
    long    (*outputReady)(IAsioObj*);
};
struct IAsioObj {
    const IAsioVtbl* lpVtbl;
};

size_t asio_buffer_byte_size(int32_t sample_type, uint32_t frames) {
    switch (sample_type) {
        case kAsioStInt16Lsb:
            return static_cast<size_t>(frames) * 2;
        case kAsioStInt24Lsb:
            return static_cast<size_t>(frames) * 3;
        case kAsioStInt32Lsb:
        case kAsioStFloat32Lsb:
        case kAsioStInt32Lsb16:
        case kAsioStInt32Lsb18:
        case kAsioStInt32Lsb20:
        case kAsioStInt32Lsb24:
            return static_cast<size_t>(frames) * 4;
        case kAsioStFloat64Lsb:
            return static_cast<size_t>(frames) * 8;
        case kAsioStDsdInt8Lsb1:
        case kAsioStDsdInt8Msb1:
            return static_cast<size_t>(frames) / 8;
        default:
            return static_cast<size_t>(frames) * 2; // Conservador si tipo desconocido
    }
}

void zero_asio_buffer(void* buf, int32_t sample_type, uint32_t frames) {
    if (!buf || frames == 0) return;
    bool is_dsd = (sample_type == kAsioStDsdInt8Lsb1 || sample_type == kAsioStDsdInt8Msb1);
    std::memset(buf, is_dsd ? 0x69 : 0x00, asio_buffer_byte_size(sample_type, frames));
}

std::atomic<AsioOutput*> g_active_asio_instance{nullptr};

void asio_cb_buffer_switch(long doubleBufferIndex, long /*directProcess*/) {
    auto* inst = g_active_asio_instance.load(std::memory_order_acquire);
    if (inst) {
        inst->on_buffer_switch(doubleBufferIndex);
    }
}

void asio_cb_sample_rate_changed(double sRate) {
    LOGI("ASIO: sample rate changed to %.1f Hz", sRate);
}

long asio_cb_message(long selector, long value, void* /*message*/, double* /*opt*/) {
    switch (selector) {
        case kAsioSelectorSupported:
            return (value == kAsioEngineVersion || value == kAsioResetRequest ||
                    value == kAsioResyncRequest || value == kAsioLatenciesChanged) ? 1 : 0;
        case kAsioEngineVersion:
            return 2;
        case kAsioResetRequest:
        case kAsioBufferSizeChange:
        case kAsioResyncRequest:
        case kAsioLatenciesChanged:
            return 1;
        case kAsioSupportsTimeInfo:
        case kAsioSupportsTimeCode:
            return 0;
        default:
            return 0;
    }
}

void* asio_cb_buffer_switch_time_info(void* params, long doubleBufferIndex, long directProcess) {
    asio_cb_buffer_switch(doubleBufferIndex, directProcess);
    return params;
}

bool lookup_asio_clsid(const std::string& driver_name, CLSID& out_clsid) {
    std::string subkey = "SOFTWARE\\ASIO\\" + driver_name;
    HKEY key = nullptr;
    if (RegOpenKeyExA(HKEY_LOCAL_MACHINE, subkey.c_str(), 0, KEY_READ, &key) != ERROR_SUCCESS) {
        return false;
    }
    char clsid_str[128]{};
    DWORD size = sizeof(clsid_str);
    DWORD type = 0;
    bool ok = false;
    if (RegQueryValueExA(key, "CLSID", nullptr, &type, reinterpret_cast<LPBYTE>(clsid_str), &size) == ERROR_SUCCESS &&
        type == REG_SZ)
    {
        wchar_t wclsid[128]{};
        MultiByteToWideChar(CP_UTF8, 0, clsid_str, -1, wclsid, 128);
        ok = SUCCEEDED(CLSIDFromString(wclsid, &out_clsid));
    }
    RegCloseKey(key);
    return ok;
}

} // namespace

AsioOutput::AsioOutput() = default;

AsioOutput::~AsioOutput() {
    stop();
    std::lock_guard<std::mutex> call_lk(call_mutex_);
    if (sta_started_) {
        StaRequest req{};
        req.cmd = StaCmdType::QUIT;
        {
            std::unique_lock<std::mutex> lk(sta_mutex_);
            pending_req_ = &req;
            if (sta_thread_id_ != 0) PostThreadMessageW(sta_thread_id_, WM_APP + 1, 0, 0);
            sta_cv_.notify_one();
            sta_cv_.wait(lk, [&]() { return req.done; });
        }
        if (sta_thread_.joinable()) sta_thread_.join();
        sta_started_ = false;
        sta_thread_id_ = 0;
    }
}

std::vector<AudioDeviceDescriptor> AsioOutput::enumerate_drivers() {
    std::vector<AudioDeviceDescriptor> out;
    HKEY root = nullptr;
    if (RegOpenKeyExA(HKEY_LOCAL_MACHINE, "SOFTWARE\\ASIO", 0, KEY_READ, &root) != ERROR_SUCCESS) {
        return out;
    }

    char name[256];
    DWORD idx = 0;
    while (true) {
        DWORD name_len = sizeof(name);
        LONG res = RegEnumKeyExA(root, idx++, name, &name_len, nullptr, nullptr, nullptr, nullptr);
        if (res != ERROR_SUCCESS) break;

        CLSID clsid{};
        if (lookup_asio_clsid(name, clsid)) {
            AudioDeviceDescriptor desc{};
            desc.id            = std::string("asio:") + name;
            desc.name          = std::string(name) + " (ASIO)";
            desc.backend       = "ASIO";
            desc.supports_asio = true;
            desc.supports_dsd  = true;
            desc.max_rate_hz   = 768000;
            out.push_back(std::move(desc));
        }
    }

    RegCloseKey(root);
    return out;
}

void AsioOutput::ensure_sta_thread_locked() {
    if (sta_started_) return;
    sta_thread_ = std::thread(&AsioOutput::sta_thread_main, this);
    std::unique_lock<std::mutex> lk(sta_mutex_);
    sta_cv_.wait(lk, [&]() { return sta_started_; });
}

void AsioOutput::sta_thread_main() {
    // Hilo COM STA persistente dedicado al ciclo de vida del driver ASIO
    HRESULT hr = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
    bool com_ok = (hr == S_OK || hr == S_FALSE);

    // Crear ventana oculta propia de este hilo STA para drv->init(hwnd)
    HWND hwnd = CreateWindowExW(
        0, L"STATIC", L"HiFiDACPlayer_ASIO_Host",
        0, 0, 0, 0, 0, HWND_MESSAGE, nullptr, GetModuleHandleW(nullptr), nullptr
    );
    host_hwnd_ = hwnd;

    // Forzar creación de la cola de mensajes Win32 de este hilo
    MSG msg{};
    PeekMessageW(&msg, nullptr, 0, 0, PM_NOREMOVE);

    {
        std::lock_guard<std::mutex> lk(sta_mutex_);
        sta_thread_id_ = GetCurrentThreadId();
        sta_started_ = true;
    }
    sta_cv_.notify_all();

    bool keep_running = true;
    while (keep_running) {
        // Bombear mensajes Win32 (muchos drivers ASIO USB/Thesycon usan mensajes COM/STA)
        while (PeekMessageW(&msg, nullptr, 0, 0, PM_REMOVE)) {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }

        StaRequest* req = nullptr;
        {
            std::lock_guard<std::mutex> lk(sta_mutex_);
            req = pending_req_;
            pending_req_ = nullptr;
        }

        if (req) {
            if (req->cmd == StaCmdType::START) {
                req->ok = start_on_sta_thread(
                    req->driver_id, req->sample_rate_hz, req->native_dsd,
                    std::move(req->callback), req->error
                );
            } else if (req->cmd == StaCmdType::STOP) {
                stop_on_sta_thread();
                req->ok = true;
            } else if (req->cmd == StaCmdType::QUIT) {
                stop_on_sta_thread();
                req->ok = true;
                keep_running = false;
            }

            {
                std::lock_guard<std::mutex> lk(sta_mutex_);
                req->done = true;
            }
            sta_cv_.notify_all();
            continue;
        }

        // Esperar mensajes Win32 o wakeups sin quemar CPU
        MsgWaitForMultipleObjects(0, nullptr, FALSE, 25, QS_ALLINPUT);
    }

    if (hwnd) {
        DestroyWindow(hwnd);
        host_hwnd_ = nullptr;
    }
    if (com_ok) CoUninitialize();
}

bool AsioOutput::start(
    const std::string& driver_id,
    uint32_t sample_rate_hz,
    bool native_dsd,
    AsioRenderCallback callback,
    std::string& out_error
) {
    std::lock_guard<std::mutex> call_lk(call_mutex_);
    ensure_sta_thread_locked();

    StaRequest req{};
    req.cmd            = StaCmdType::START;
    req.driver_id      = driver_id;
    req.sample_rate_hz = sample_rate_hz;
    req.native_dsd     = native_dsd;
    req.callback       = std::move(callback);

    {
        std::unique_lock<std::mutex> lk(sta_mutex_);
        pending_req_ = &req;
        if (sta_thread_id_ != 0) PostThreadMessageW(sta_thread_id_, WM_APP + 1, 0, 0);
        sta_cv_.notify_one();
        sta_cv_.wait(lk, [&]() { return req.done; });
    }

    out_error = req.error;
    return req.ok;
}

void AsioOutput::stop() {
    std::lock_guard<std::mutex> call_lk(call_mutex_);
    if (!sta_started_) return;
    if (!running_.load(std::memory_order_acquire) && driver_iface_ == nullptr) return;

    StaRequest req{};
    req.cmd = StaCmdType::STOP;

    {
        std::unique_lock<std::mutex> lk(sta_mutex_);
        pending_req_ = &req;
        if (sta_thread_id_ != 0) PostThreadMessageW(sta_thread_id_, WM_APP + 1, 0, 0);
        sta_cv_.notify_one();
        sta_cv_.wait(lk, [&]() { return req.done; });
    }
}

bool AsioOutput::start_on_sta_thread(
    const std::string& driver_id,
    uint32_t sample_rate_hz,
    bool native_dsd,
    AsioRenderCallback callback,
    std::string& out_error
) {
    stop_on_sta_thread();

    std::string driver_name = driver_id;
    if (driver_name.rfind("asio:", 0) == 0) {
        driver_name = driver_name.substr(5);
    }

    CLSID clsid{};
    if (!lookup_asio_clsid(driver_name, clsid)) {
        out_error = "ASIO driver not registered: " + driver_name;
        return false;
    }

    IAsioObj* drv = nullptr;
    HRESULT hr = CoCreateInstance(clsid, nullptr, CLSCTX_INPROC_SERVER, clsid, reinterpret_cast<void**>(&drv));
    if (FAILED(hr) || !drv || !drv->lpVtbl) {
        out_error = "Failed to instantiate ASIO driver COM object: " + driver_name;
        return false;
    }

    const IAsioVtbl* vt = drv->lpVtbl;
    void* sys_hwnd = host_hwnd_ ? host_hwnd_ : static_cast<void*>(GetDesktopWindow());
    if (!vt->init(drv, sys_hwnd)) {
        char err_msg[256]{};
        vt->getErrorMessage(drv, err_msg);
        vt->Release(drv);
        out_error = std::string("ASIO init failed: ") + (err_msg[0] ? err_msg : "device not connected");
        return false;
    }

    char drv_name_buf[64]{};
    vt->getDriverName(drv, drv_name_buf);
    long drv_ver = vt->getDriverVersion(drv);
    LOGI("ASIO init OK: '%s' (ver=%ld)", drv_name_buf[0] ? drv_name_buf : driver_name.c_str(), drv_ver);

    long in_ch = 0, out_ch = 0;
    if (vt->getChannels(drv, &in_ch, &out_ch) != kAsioOk || out_ch < 2) {
        vt->Release(drv);
        out_error = "ASIO driver has fewer than 2 output channels";
        return false;
    }

    // Intentar formato Native DSD o PCM de forma segura (consultando CanDo primero)
    bool dsd_active = false;
    if (native_dsd) {
        AsioIoFormat fmt{};
        fmt.formatType = kAsioIoFormatDsd;
        if (vt->future(drv, kAsioFutureCanDoIoFormat, &fmt) == kAsioSuccess &&
            vt->future(drv, kAsioFutureSetIoFormat, &fmt) == kAsioSuccess)
        {
            dsd_active = true;
            LOGI("ASIO '%s': Native DSD IO format activated!", driver_name.c_str());
        } else {
            LOGW("ASIO '%s': Native DSD IO format not supported, using PCM/DoP", driver_name.c_str());
            AsioIoFormat pfmt{};
            pfmt.formatType = kAsioIoFormatPcm;
            if (vt->future(drv, kAsioFutureCanDoIoFormat, &pfmt) == kAsioSuccess) {
                vt->future(drv, kAsioFutureSetIoFormat, &pfmt);
            }
        }
    } else {
        AsioIoFormat pfmt{};
        pfmt.formatType = kAsioIoFormatPcm;
        if (vt->future(drv, kAsioFutureCanDoIoFormat, &pfmt) == kAsioSuccess) {
            vt->future(drv, kAsioFutureSetIoFormat, &pfmt);
        }
    }

    // Si se pidió native_dsd pero el driver NO activó DSD nativo, el sample_rate_hz de DSD (ej 2822400)
    // no es un rate PCM válido: en ese caso debemos fallar limpio para que DesktopAudioEngine use DoP/WASAPI.
    if (native_dsd && !dsd_active && sample_rate_hz > 768000) {
        vt->Release(drv);
        out_error = "ASIO driver rejected Native DSD at " + std::to_string(sample_rate_hz) + " Hz";
        return false;
    }

    double cur_rate = 0.0;
    vt->getSampleRate(drv, &cur_rate);
    if (vt->canSampleRate(drv, static_cast<double>(sample_rate_hz)) != kAsioOk) {
        vt->Release(drv);
        out_error = "ASIO driver does not support rate " + std::to_string(sample_rate_hz) + " Hz";
        return false;
    }
    if (static_cast<uint32_t>(cur_rate + 0.5) != sample_rate_hz) {
        if (vt->setSampleRate(drv, static_cast<double>(sample_rate_hz)) != kAsioOk) {
            vt->Release(drv);
            out_error = "ASIO setSampleRate failed for " + std::to_string(sample_rate_hz) + " Hz";
            return false;
        }
    }

    long min_sz = 0, max_sz = 0, pref_sz = 512, gran = 0;
    if (vt->getBufferSize(drv, &min_sz, &max_sz, &pref_sz, &gran) != kAsioOk || pref_sz <= 0) {
        pref_sz = (min_sz > 0) ? min_sz : 512;
    }
    if (min_sz > 0 && pref_sz < min_sz) pref_sz = min_sz;
    if (max_sz > 0 && pref_sz > max_sz) pref_sz = max_sz;

    static AsioCallbacks cbs{};
    cbs.bufferSwitch         = &asio_cb_buffer_switch;
    cbs.sampleRateDidChange  = &asio_cb_sample_rate_changed;
    cbs.asioMessage          = &asio_cb_message;
    cbs.bufferSwitchTimeInfo = &asio_cb_buffer_switch_time_info;

    AsioBufferInfo infos[2]{};
    infos[0].isInput = 0; infos[0].channelNum = 0;
    infos[1].isInput = 0; infos[1].channelNum = 1;

    if (vt->createBuffers(drv, infos, 2, pref_sz, &cbs) != kAsioOk) {
        vt->Release(drv);
        out_error = "ASIO createBuffers failed (size=" + std::to_string(pref_sz) + ")";
        return false;
    }

    if (!infos[0].buffers[0] || !infos[0].buffers[1] || !infos[1].buffers[0] || !infos[1].buffers[1]) {
        vt->disposeBuffers(drv);
        vt->Release(drv);
        out_error = "ASIO driver returned null audio buffers";
        return false;
    }

    // Consultar getChannelInfo DESPUÉS de setSampleRate + createBuffers (especificación ASIO 2.3)
    AsioChannelInfo ch_info{};
    ch_info.channel = 0;
    ch_info.isInput = 0;
    if (vt->getChannelInfo(drv, &ch_info) != kAsioOk) {
        ch_info.type = dsd_active ? kAsioStDsdInt8Msb1 : kAsioStInt32Lsb;
    }

    // Pre-llenar todos los búferes con silencio del ancho exacto del sample_type
    zero_asio_buffer(infos[0].buffers[0], ch_info.type, static_cast<uint32_t>(pref_sz));
    zero_asio_buffer(infos[0].buffers[1], ch_info.type, static_cast<uint32_t>(pref_sz));
    zero_asio_buffer(infos[1].buffers[0], ch_info.type, static_cast<uint32_t>(pref_sz));
    zero_asio_buffer(infos[1].buffers[1], ch_info.type, static_cast<uint32_t>(pref_sz));

    // Detectar si el driver soporta optimización ASIOOutputReady()
    bool post_out = (vt->outputReady(drv) == kAsioOk);

    {
        std::lock_guard<std::mutex> lock(data_mutex_);
        driver_iface_ = drv;
        post_output_  = post_out;
        active_name_  = driver_name;
        callback_     = std::move(callback);
        ch0_bufs_[0]  = infos[0].buffers[0];
        ch0_bufs_[1]  = infos[0].buffers[1];
        ch1_bufs_[0]  = infos[1].buffers[0];
        ch1_bufs_[1]  = infos[1].buffers[1];

        active_fmt_.sample_rate_hz = sample_rate_hz;
        active_fmt_.channels       = 2;
        active_fmt_.sample_type    = ch_info.type;
        active_fmt_.buffer_frames  = static_cast<uint32_t>(pref_sz);
        active_fmt_.is_native_dsd  = dsd_active ||
            (ch_info.type == kAsioStDsdInt8Lsb1 || ch_info.type == kAsioStDsdInt8Msb1);
        active_fmt_.dsd_lsb_first  = (ch_info.type == kAsioStDsdInt8Lsb1);
    }

    callbacks_.store(0, std::memory_order_relaxed);
    running_.store(true, std::memory_order_release);
    g_active_asio_instance.store(this, std::memory_order_release);

    if (vt->start(drv) != kAsioOk) {
        running_.store(false, std::memory_order_release);
        g_active_asio_instance.store(nullptr, std::memory_order_release);
        vt->disposeBuffers(drv);
        vt->Release(drv);
        {
            std::lock_guard<std::mutex> lock(data_mutex_);
            driver_iface_ = nullptr;
            callback_ = nullptr;
            ch0_bufs_[0] = ch0_bufs_[1] = nullptr;
            ch1_bufs_[0] = ch1_bufs_[1] = nullptr;
        }
        out_error = "ASIO start() failed";
        return false;
    }

    LOGI("ASIO '%s' started: %u Hz, type=%d, buf=%u, nativeDSD=%d, postOut=%d",
         driver_name.c_str(), sample_rate_hz, active_fmt_.sample_type,
         active_fmt_.buffer_frames, active_fmt_.is_native_dsd ? 1 : 0, post_out ? 1 : 0);
    return true;
}

void AsioOutput::on_buffer_switch(long double_buffer_index) {
    if (!running_.load(std::memory_order_acquire)) return;
    in_callback_.store(true, std::memory_order_release);

    int idx = (double_buffer_index & 1);
    void* bufs[2] = {ch0_bufs_[idx], ch1_bufs_[idx]};
    if (bufs[0] && bufs[1] && callback_) {
        callback_(bufs, active_fmt_.buffer_frames, active_fmt_);
        callbacks_.fetch_add(1, std::memory_order_relaxed);
    }
    if (post_output_) {
        auto* drv = static_cast<IAsioObj*>(driver_iface_);
        if (drv && drv->lpVtbl) drv->lpVtbl->outputReady(drv);
    }

    in_callback_.store(false, std::memory_order_release);
}

void AsioOutput::stop_on_sta_thread() {
    running_.store(false, std::memory_order_release);

    auto* drv = static_cast<IAsioObj*>(driver_iface_);
    if (drv && drv->lpVtbl) {
        const IAsioVtbl* vt = drv->lpVtbl;
        // Primero detener el driver para que termine por completo su hilo de audio
        vt->stop(drv);
        // Esperar brevemente si un callback estaba saliendo justo en ese instante
        for (int i = 0; i < 50 && in_callback_.load(std::memory_order_acquire); ++i) {
            Sleep(1);
        }
        g_active_asio_instance.store(nullptr, std::memory_order_release);
        vt->disposeBuffers(drv);
        vt->Release(drv);
    } else {
        g_active_asio_instance.store(nullptr, std::memory_order_release);
    }

    std::lock_guard<std::mutex> lock(data_mutex_);
    driver_iface_ = nullptr;
    post_output_  = false;
    callback_     = nullptr;
    ch0_bufs_[0]  = ch0_bufs_[1] = nullptr;
    ch1_bufs_[0]  = ch1_bufs_[1] = nullptr;
}

AsioStreamFormat AsioOutput::active_format() const noexcept {
    std::lock_guard<std::mutex> lock(data_mutex_);
    return active_fmt_;
}

std::string AsioOutput::active_driver_name() const {
    std::lock_guard<std::mutex> lock(data_mutex_);
    return active_name_;
}

} // namespace hifi::win
