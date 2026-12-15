// ═══════════════════════════════════════════════════════════════════════
// wasapi_output.cpp — Motor WASAPI Exclusive (Event-Driven Bit-Perfect)
//                     + WASAPI Shared + Endpoint Hardware Volume
// ═══════════════════════════════════════════════════════════════════════

#include "wasapi_output.h"
#include "logging.h"

#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <mmdeviceapi.h>
#include <audioclient.h>
#include <endpointvolume.h>
#include <functiondiscoverykeys_devpkey.h>
#include <ks.h>
#include <ksmedia.h>

#include <algorithm>
#include <cmath>
#include <cstring>

namespace hifi::win {

namespace {

// GUIDs locales para máxima portabilidad con MinGW-w64 sin depender de uuid quirks
const CLSID kClsidMMDeviceEnumerator = {
    0xBCDE0395, 0xE52F, 0x467C, {0x8E, 0x3D, 0xC4, 0x57, 0x92, 0x91, 0x69, 0x2E}
};
const IID kIidIMMDeviceEnumerator = {
    0xA95664D2, 0x9614, 0x4F35, {0xA7, 0x46, 0xDE, 0x8D, 0xB6, 0x36, 0x17, 0xE6}
};
const IID kIidIAudioClient = {
    0x1CB9AD4C, 0xDBFA, 0x4C32, {0xB1, 0x78, 0xC2, 0xF5, 0x68, 0xA7, 0x03, 0xB2}
};
const IID kIidIAudioRenderClient = {
    0xF294ACFC, 0x3146, 0x4483, {0xA7, 0xBF, 0xAD, 0xDC, 0xA7, 0xC2, 0x60, 0xE2}
};
const IID kIidIAudioEndpointVolume = {
    0x5CDF2C82, 0x841E, 0x4546, {0x97, 0x22, 0x0C, 0xF7, 0x40, 0x78, 0x22, 0x9A}
};
const GUID kSubFormatPcm = {
    0x00000001, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71}
};
const GUID kSubFormatFloat = {
    0x00000003, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71}
};

// PKEY_Device_FriendlyName = {a45c254e-df1c-4efd-8020-67d146a850e0}, pid 14
const PROPERTYKEY kPkeyFriendlyName = {
    {0xA45C254E, 0xDF1C, 0x4EFD, {0x80, 0x20, 0x67, 0xD1, 0x46, 0xA8, 0x50, 0xE0}},
    14
};

std::string wide_to_utf8(const wchar_t* wstr) {
    if (!wstr || wstr[0] == L'\0') return {};
    int needed = WideCharToMultiByte(CP_UTF8, 0, wstr, -1, nullptr, 0, nullptr, nullptr);
    if (needed <= 1) return {};
    std::string out(static_cast<size_t>(needed - 1), '\0');
    WideCharToMultiByte(CP_UTF8, 0, wstr, -1, out.data(), needed, nullptr, nullptr);
    return out;
}

std::wstring utf8_to_wide(const std::string& str) {
    if (str.empty()) return {};
    int needed = MultiByteToWideChar(CP_UTF8, 0, str.c_str(), -1, nullptr, 0);
    if (needed <= 1) return {};
    std::wstring out(static_cast<size_t>(needed - 1), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, str.c_str(), -1, out.data(), needed);
    return out;
}

std::string get_device_friendly_name(IMMDevice* dev) {
    if (!dev) return "Unknown Device";
    IPropertyStore* store = nullptr;
    if (FAILED(dev->OpenPropertyStore(STGM_READ, &store)) || !store) {
        return "Audio Output";
    }
    PROPVARIANT pv;
    PropVariantInit(&pv);
    std::string name = "Audio Output";
    if (SUCCEEDED(store->GetValue(kPkeyFriendlyName, &pv)) && pv.vt == VT_LPWSTR && pv.pwszVal) {
        name = wide_to_utf8(pv.pwszVal);
    }
    PropVariantClear(&pv);
    store->Release();
    return name;
}

WAVEFORMATEXTENSIBLE make_pcm_format(uint32_t rate, uint16_t channels, uint16_t container_bits, uint16_t valid_bits, bool is_float = false) {
    WAVEFORMATEXTENSIBLE wf{};
    wf.Format.wFormatTag      = WAVE_FORMAT_EXTENSIBLE;
    wf.Format.nChannels       = channels;
    wf.Format.nSamplesPerSec  = rate;
    wf.Format.wBitsPerSample  = container_bits;
    wf.Format.nBlockAlign     = static_cast<WORD>(channels * (container_bits / 8));
    wf.Format.nAvgBytesPerSec = rate * wf.Format.nBlockAlign;
    wf.Format.cbSize          = sizeof(WAVEFORMATEXTENSIBLE) - sizeof(WAVEFORMATEX);
    wf.Samples.wValidBitsPerSample = valid_bits;
    wf.dwChannelMask          = (channels == 1) ? SPEAKER_FRONT_CENTER : (SPEAKER_FRONT_LEFT | SPEAKER_FRONT_RIGHT);
    wf.SubFormat              = is_float ? kSubFormatFloat : kSubFormatPcm;
    return wf;
}

bool probe_exclusive_rate(IAudioClient* client, uint32_t rate) {
    const std::pair<uint16_t, uint16_t> candidates[] = {
        {32, 24}, {32, 32}, {24, 24}, {16, 16}
    };
    for (auto [cb, vb] : candidates) {
        auto wf = make_pcm_format(rate, 2, cb, vb, false);
        HRESULT hr = client->IsFormatSupported(AUDCLNT_SHAREMODE_EXCLUSIVE, &wf.Format, nullptr);
        if (hr == S_OK) return true;
    }
    return false;
}

struct ScopedComInit {
    bool initialized = false;
    explicit ScopedComInit(DWORD flags = COINIT_MULTITHREADED) {
        HRESULT hr = CoInitializeEx(nullptr, flags);
        initialized = (hr == S_OK || hr == S_FALSE);
    }
    ~ScopedComInit() {
        if (initialized) CoUninitialize();
    }
};

using AvSetMmThreadCharacteristicsWFn = HANDLE(WINAPI*)(LPCWSTR, LPDWORD);
using AvRevertMmThreadCharacteristicsFn = BOOL(WINAPI*)(HANDLE);

struct ScopedMmcss {
    HMODULE dll = nullptr;
    HANDLE  task = nullptr;
    AvRevertMmThreadCharacteristicsFn revert_fn = nullptr;

    ScopedMmcss() {
        dll = LoadLibraryW(L"avrt.dll");
        if (dll) {
            auto set_fn = reinterpret_cast<AvSetMmThreadCharacteristicsWFn>(
                GetProcAddress(dll, "AvSetMmThreadCharacteristicsW"));
            revert_fn = reinterpret_cast<AvRevertMmThreadCharacteristicsFn>(
                GetProcAddress(dll, "AvRevertMmThreadCharacteristics"));
            if (set_fn) {
                DWORD idx = 0;
                task = set_fn(L"Pro Audio", &idx);
            }
        }
    }
    ~ScopedMmcss() {
        if (task && revert_fn) revert_fn(task);
        if (dll) FreeLibrary(dll);
    }
};

IMMDevice* resolve_device(IMMDeviceEnumerator* enumerator, const std::string& device_id) {
    IMMDevice* dev = nullptr;
    if (!device_id.empty() && device_id != "default") {
        std::wstring wid = utf8_to_wide(device_id);
        if (SUCCEEDED(enumerator->GetDevice(wid.c_str(), &dev)) && dev) {
            return dev;
        }
    }
    if (SUCCEEDED(enumerator->GetDefaultAudioEndpoint(eRender, eConsole, &dev)) && dev) {
        return dev;
    }
    return nullptr;
}

} // namespace

WasapiOutput::WasapiOutput() = default;

WasapiOutput::~WasapiOutput() {
    stop();
}

std::vector<AudioDeviceDescriptor> WasapiOutput::enumerate_devices() {
    std::vector<AudioDeviceDescriptor> result;
    ScopedComInit com;

    IMMDeviceEnumerator* enumerator = nullptr;
    if (FAILED(CoCreateInstance(kClsidMMDeviceEnumerator, nullptr, CLSCTX_ALL,
                                kIidIMMDeviceEnumerator, reinterpret_cast<void**>(&enumerator))) ||
        !enumerator)
    {
        LOGE("WASAPI: CoCreateInstance(MMDeviceEnumerator) failed");
        return result;
    }

    std::string default_id;
    IMMDevice* def_dev = nullptr;
    if (SUCCEEDED(enumerator->GetDefaultAudioEndpoint(eRender, eConsole, &def_dev)) && def_dev) {
        LPWSTR wid = nullptr;
        if (SUCCEEDED(def_dev->GetId(&wid)) && wid) {
            default_id = wide_to_utf8(wid);
            CoTaskMemFree(wid);
        }
        def_dev->Release();
    }

    IMMDeviceCollection* collection = nullptr;
    if (SUCCEEDED(enumerator->EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE, &collection)) && collection) {
        UINT count = 0;
        collection->GetCount(&count);
        for (UINT i = 0; i < count; ++i) {
            IMMDevice* dev = nullptr;
            if (FAILED(collection->Item(i, &dev)) || !dev) continue;

            LPWSTR wid = nullptr;
            std::string id;
            if (SUCCEEDED(dev->GetId(&wid)) && wid) {
                id = wide_to_utf8(wid);
                CoTaskMemFree(wid);
            }

            AudioDeviceDescriptor desc{};
            desc.id         = id;
            desc.name       = get_device_friendly_name(dev);
            desc.backend    = "WASAPI";
            desc.is_default = (!default_id.empty() && id == default_id);

            // Sondear frecuencias máximas y soporte DoP (176.4k / 352.8k) en modo Exclusive
            IAudioClient* client = nullptr;
            if (SUCCEEDED(dev->Activate(kIidIAudioClient, CLSCTX_ALL, nullptr,
                                        reinterpret_cast<void**>(&client))) && client)
            {
                const uint32_t rates[] = {384000, 352800, 192000, 176400, 96000, 88200, 48000, 44100};
                for (uint32_t r : rates) {
                    if (probe_exclusive_rate(client, r)) {
                        desc.max_rate_hz = r;
                        break;
                    }
                }
                if (probe_exclusive_rate(client, 176400)) {
                    desc.supports_dsd = true; // Capaz de DSD64/128 via DoP v1.1 Bit-Perfect
                }
                client->Release();
            }

            result.push_back(std::move(desc));
            dev->Release();
        }
        collection->Release();
    }

    enumerator->Release();
    return result;
}

bool WasapiOutput::start(
    const std::string& device_id,
    uint32_t sample_rate_hz,
    uint16_t channels,
    uint16_t preferred_bits,
    bool exclusive,
    AudioRenderCallback callback,
    std::string& out_error
) {
    stop();

    stop_requested_.store(false, std::memory_order_release);
    init_result_.store(0, std::memory_order_release);
    callbacks_completed_.store(0, std::memory_order_relaxed);
    underrun_count_.store(0, std::memory_order_relaxed);
    {
        std::lock_guard<std::mutex> lock(state_mutex_);
        init_error_.clear();
    }

    render_thread_ = std::thread(
        &WasapiOutput::render_thread_proc,
        this,
        device_id,
        sample_rate_hz,
        channels,
        preferred_bits,
        exclusive,
        std::move(callback)
    );

    // Esperar a que el hilo WASAPI termine la inicialización COM/endpoint (máx 4s)
    for (int i = 0; i < 400; ++i) {
        int res = init_result_.load(std::memory_order_acquire);
        if (res != 0) break;
        Sleep(10);
    }

    if (init_result_.load(std::memory_order_acquire) != 1) {
        {
            std::lock_guard<std::mutex> lock(state_mutex_);
            out_error = init_error_.empty() ? "WASAPI initialization failed" : init_error_;
        }
        stop();
        return false;
    }

    return true;
}

void WasapiOutput::stop() {
    stop_requested_.store(true, std::memory_order_release);
    if (render_thread_.joinable()) {
        render_thread_.join();
    }
    running_.store(false, std::memory_order_release);
}

WasapiStreamFormat WasapiOutput::active_format() const noexcept {
    std::lock_guard<std::mutex> lock(state_mutex_);
    return active_fmt_;
}

std::string WasapiOutput::active_device_name() const {
    std::lock_guard<std::mutex> lock(state_mutex_);
    return active_device_name_;
}

void WasapiOutput::render_thread_proc(
    std::string device_id,
    uint32_t sample_rate_hz,
    uint16_t channels,
    uint16_t preferred_bits,
    bool exclusive,
    AudioRenderCallback callback
) {
    ScopedComInit com;
    ScopedMmcss mmcss;

    auto fail = [&](const std::string& msg) {
        LOGE("WASAPI: %s", msg.c_str());
        {
            std::lock_guard<std::mutex> lock(state_mutex_);
            init_error_ = msg;
        }
        init_result_.store(-1, std::memory_order_release);
    };

    IMMDeviceEnumerator* enumerator = nullptr;
    if (FAILED(CoCreateInstance(kClsidMMDeviceEnumerator, nullptr, CLSCTX_ALL,
                                kIidIMMDeviceEnumerator, reinterpret_cast<void**>(&enumerator))) ||
        !enumerator)
    {
        fail("Failed to create IMMDeviceEnumerator");
        return;
    }

    IMMDevice* device = resolve_device(enumerator, device_id);
    if (!device) {
        enumerator->Release();
        fail("No active audio output device found");
        return;
    }

    std::string friendly = get_device_friendly_name(device);
    LPWSTR resolved_wid = nullptr;
    std::string resolved_id = device_id;
    if (SUCCEEDED(device->GetId(&resolved_wid)) && resolved_wid) {
        resolved_id = wide_to_utf8(resolved_wid);
        CoTaskMemFree(resolved_wid);
    }

    IAudioClient* client = nullptr;
    HRESULT hr = device->Activate(kIidIAudioClient, CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&client));
    if (FAILED(hr) || !client) {
        device->Release();
        enumerator->Release();
        fail("IMMDevice::Activate(IAudioClient) failed");
        return;
    }

    WAVEFORMATEXTENSIBLE chosen_wf{};
    WasapiStreamFormat fmt{};
    fmt.is_exclusive = exclusive;
    bool format_found = false;

    if (exclusive) {
        // Negociar contenedor Bit-Perfect exacto para la frecuencia del track
        std::vector<std::pair<uint16_t, uint16_t>> bit_candidates;
        if (preferred_bits >= 32) {
            bit_candidates = {{32, 32}, {32, 24}, {24, 24}, {16, 16}};
        } else if (preferred_bits >= 24) {
            bit_candidates = {{32, 24}, {24, 24}, {32, 32}, {16, 16}};
        } else {
            bit_candidates = {{16, 16}, {32, 24}, {24, 24}, {32, 32}};
        }

        for (auto [cb, vb] : bit_candidates) {
            auto wf = make_pcm_format(sample_rate_hz, channels, cb, vb, false);
            if (client->IsFormatSupported(AUDCLNT_SHAREMODE_EXCLUSIVE, &wf.Format, nullptr) == S_OK) {
                chosen_wf          = wf;
                fmt.sample_rate_hz = sample_rate_hz;
                fmt.channels       = channels;
                fmt.container_bits = cb;
                fmt.valid_bits     = vb;
                fmt.is_float       = false;
                format_found       = true;
                break;
            }
        }
        if (!format_found) {
            client->Release();
            device->Release();
            enumerator->Release();
            fail("WASAPI Exclusive: device does not support " + std::to_string(sample_rate_hz) +
                 " Hz (" + friendly + ")");
            return;
        }
    } else {
        // WASAPI Shared: usar mix format nativo del endpoint (32-bit float generalmente)
        WAVEFORMATEX* mix = nullptr;
        hr = client->GetMixFormat(&mix);
        if (FAILED(hr) || !mix) {
            client->Release();
            device->Release();
            enumerator->Release();
            fail("WASAPI Shared: GetMixFormat failed");
            return;
        }
        if (mix->wFormatTag == WAVE_FORMAT_EXTENSIBLE && mix->cbSize >= 22) {
            std::memcpy(&chosen_wf, mix, sizeof(WAVEFORMATEXTENSIBLE));
            fmt.is_float   = (std::memcmp(&chosen_wf.SubFormat, &kSubFormatFloat, sizeof(GUID)) == 0);
            fmt.valid_bits = chosen_wf.Samples.wValidBitsPerSample;
        } else {
            chosen_wf = make_pcm_format(mix->nSamplesPerSec, mix->nChannels, mix->wBitsPerSample,
                                        mix->wBitsPerSample, mix->wFormatTag == WAVE_FORMAT_IEEE_FLOAT);
            fmt.is_float   = (mix->wFormatTag == WAVE_FORMAT_IEEE_FLOAT);
            fmt.valid_bits = mix->wBitsPerSample;
        }
        fmt.sample_rate_hz = chosen_wf.Format.nSamplesPerSec;
        fmt.channels       = chosen_wf.Format.nChannels;
        fmt.container_bits = chosen_wf.Format.wBitsPerSample;
        CoTaskMemFree(mix);
        format_found = true;
    }

    REFERENCE_TIME def_period = 0;
    REFERENCE_TIME min_period = 0;
    client->GetDevicePeriod(&def_period, &min_period);

    // 40 ms de buffer en Exclusive (estable sin glitches en USB DACs), o período mínimo alineado
    REFERENCE_TIME requested_duration = exclusive
        ? std::max<REFERENCE_TIME>(def_period * 2, 400000) // 40 ms en unidades de 100ns
        : std::max<REFERENCE_TIME>(def_period * 4, 600000);

    AUDCLNT_SHAREMODE share_mode = exclusive ? AUDCLNT_SHAREMODE_EXCLUSIVE : AUDCLNT_SHAREMODE_SHARED;
    DWORD stream_flags = AUDCLNT_STREAMFLAGS_EVENTCALLBACK;

    hr = client->Initialize(
        share_mode,
        stream_flags,
        requested_duration,
        exclusive ? requested_duration : 0,
        &chosen_wf.Format,
        nullptr
    );

    // Manejo oficial de AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED (muy común en XMOS / FiiO KA13)
    if (hr == AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED && exclusive) {
        UINT32 aligned_frames = 0;
        if (SUCCEEDED(client->GetBufferSize(&aligned_frames)) && aligned_frames > 0) {
            requested_duration = static_cast<REFERENCE_TIME>(
                (10000.0 * 1000.0 / static_cast<double>(chosen_wf.Format.nSamplesPerSec) *
                 static_cast<double>(aligned_frames)) + 0.5);
            client->Release();
            client = nullptr;

            hr = device->Activate(kIidIAudioClient, CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&client));
            if (SUCCEEDED(hr) && client) {
                hr = client->Initialize(
                    share_mode,
                    stream_flags,
                    requested_duration,
                    requested_duration,
                    &chosen_wf.Format,
                    nullptr
                );
            }
        }
    }

    if (FAILED(hr) || !client) {
        if (client) client->Release();
        device->Release();
        enumerator->Release();
        char hex[32];
        std::snprintf(hex, sizeof(hex), "0x%08lX", static_cast<unsigned long>(hr));
        fail(std::string("IAudioClient::Initialize failed (") + hex + ") on " + friendly);
        return;
    }

    HANDLE event_handle = CreateEventW(nullptr, FALSE, FALSE, nullptr);
    if (!event_handle || FAILED(client->SetEventHandle(event_handle))) {
        if (event_handle) CloseHandle(event_handle);
        client->Release();
        device->Release();
        enumerator->Release();
        fail("Failed to bind WASAPI event handle");
        return;
    }

    UINT32 buffer_frames = 0;
    client->GetBufferSize(&buffer_frames);
    fmt.buffer_frames = buffer_frames;

    IAudioRenderClient* render_client = nullptr;
    hr = client->GetService(kIidIAudioRenderClient, reinterpret_cast<void**>(&render_client));
    if (FAILED(hr) || !render_client) {
        CloseHandle(event_handle);
        client->Release();
        device->Release();
        enumerator->Release();
        fail("Failed to acquire IAudioRenderClient");
        return;
    }

    {
        std::lock_guard<std::mutex> lock(state_mutex_);
        active_fmt_         = fmt;
        active_device_id_   = resolved_id;
        active_device_name_ = friendly;
    }

    // Pre-llenar buffer inicial con silencio para arrancar inmediatamente sin
    // invocar el callback del decodificador durante wasapi_.start() (cero deadlocks)
    BYTE* data = nullptr;
    if (SUCCEEDED(render_client->GetBuffer(buffer_frames, &data)) && data) {
        std::memset(data, 0, static_cast<size_t>(buffer_frames) * chosen_wf.Format.nBlockAlign);
        render_client->ReleaseBuffer(buffer_frames, AUDCLNT_BUFFERFLAGS_SILENT);
    }

    hr = client->Start();
    if (FAILED(hr)) {
        render_client->Release();
        CloseHandle(event_handle);
        client->Release();
        device->Release();
        enumerator->Release();
        fail("IAudioClient::Start failed");
        return;
    }

    LOGI("WASAPI %s started on '%s': %u Hz, %u ch, %u/%u-bit %s, buf=%u frames",
         exclusive ? "EXCLUSIVE (Bit-Perfect)" : "SHARED",
         friendly.c_str(),
         fmt.sample_rate_hz,
         fmt.channels,
         fmt.valid_bits,
         fmt.container_bits,
         fmt.is_float ? "float" : "PCM",
         buffer_frames);

    running_.store(true, std::memory_order_release);
    init_result_.store(1, std::memory_order_release);

    while (!stop_requested_.load(std::memory_order_acquire)) {
        DWORD wait_res = WaitForSingleObject(event_handle, 250);
        if (stop_requested_.load(std::memory_order_acquire)) break;
        if (wait_res != WAIT_OBJECT_0) {
            underrun_count_.fetch_add(1, std::memory_order_relaxed);
            continue;
        }

        UINT32 frames_to_write = buffer_frames;
        if (!exclusive) {
            UINT32 padding = 0;
            if (SUCCEEDED(client->GetCurrentPadding(&padding))) {
                frames_to_write = (buffer_frames > padding) ? (buffer_frames - padding) : 0;
            }
        }
        if (frames_to_write == 0) continue;

        BYTE* dst = nullptr;
        hr = render_client->GetBuffer(frames_to_write, &dst);
        if (hr == AUDCLNT_E_DEVICE_INVALIDATED) {
            LOGW("WASAPI: audio device invalidated (unplugged?)");
            break;
        }
        if (FAILED(hr) || !dst) continue;

        bool produced = callback ? callback(dst, frames_to_write, fmt) : false;
        render_client->ReleaseBuffer(frames_to_write, produced ? 0 : AUDCLNT_BUFFERFLAGS_SILENT);
        callbacks_completed_.fetch_add(1, std::memory_order_relaxed);
    }

    client->Stop();
    client->Reset();
    render_client->Release();
    CloseHandle(event_handle);
    client->Release();
    device->Release();
    enumerator->Release();
    running_.store(false, std::memory_order_release);
    LOGI("WASAPI stream stopped cleanly");
}

bool WasapiOutput::set_endpoint_volume(float scalar_0_to_1) {
    ScopedComInit com;
    std::string target_id;
    {
        std::lock_guard<std::mutex> lock(state_mutex_);
        target_id = active_device_id_;
    }

    IMMDeviceEnumerator* enumerator = nullptr;
    if (FAILED(CoCreateInstance(kClsidMMDeviceEnumerator, nullptr, CLSCTX_ALL,
                                kIidIMMDeviceEnumerator, reinterpret_cast<void**>(&enumerator))) ||
        !enumerator) return false;

    IMMDevice* dev = resolve_device(enumerator, target_id);
    bool ok = false;
    if (dev) {
        IAudioEndpointVolume* ep = nullptr;
        if (SUCCEEDED(dev->Activate(kIidIAudioEndpointVolume, CLSCTX_ALL, nullptr,
                                    reinterpret_cast<void**>(&ep))) && ep)
        {
            float clamped = std::clamp(scalar_0_to_1, 0.0f, 1.0f);
            ok = SUCCEEDED(ep->SetMasterVolumeLevelScalar(clamped, nullptr));
            ep->Release();
        }
        dev->Release();
    }
    enumerator->Release();
    return ok;
}

bool WasapiOutput::set_endpoint_mute(bool muted) {
    ScopedComInit com;
    std::string target_id;
    {
        std::lock_guard<std::mutex> lock(state_mutex_);
        target_id = active_device_id_;
    }

    IMMDeviceEnumerator* enumerator = nullptr;
    if (FAILED(CoCreateInstance(kClsidMMDeviceEnumerator, nullptr, CLSCTX_ALL,
                                kIidIMMDeviceEnumerator, reinterpret_cast<void**>(&enumerator))) ||
        !enumerator) return false;

    IMMDevice* dev = resolve_device(enumerator, target_id);
    bool ok = false;
    if (dev) {
        IAudioEndpointVolume* ep = nullptr;
        if (SUCCEEDED(dev->Activate(kIidIAudioEndpointVolume, CLSCTX_ALL, nullptr,
                                    reinterpret_cast<void**>(&ep))) && ep)
        {
            ok = SUCCEEDED(ep->SetMute(muted ? TRUE : FALSE, nullptr));
            ep->Release();
        }
        dev->Release();
    }
    enumerator->Release();
    return ok;
}

bool WasapiOutput::get_endpoint_volume(float& out_scalar, float& out_db, bool& out_muted) const {
    ScopedComInit com;
    std::string target_id;
    {
        std::lock_guard<std::mutex> lock(state_mutex_);
        target_id = active_device_id_;
    }

    IMMDeviceEnumerator* enumerator = nullptr;
    if (FAILED(CoCreateInstance(kClsidMMDeviceEnumerator, nullptr, CLSCTX_ALL,
                                kIidIMMDeviceEnumerator, reinterpret_cast<void**>(&enumerator))) ||
        !enumerator) return false;

    IMMDevice* dev = resolve_device(enumerator, target_id);
    bool ok = false;
    if (dev) {
        IAudioEndpointVolume* ep = nullptr;
        if (SUCCEEDED(dev->Activate(kIidIAudioEndpointVolume, CLSCTX_ALL, nullptr,
                                    reinterpret_cast<void**>(&ep))) && ep)
        {
            float s = 1.0f, db = 0.0f;
            BOOL m = FALSE;
            if (SUCCEEDED(ep->GetMasterVolumeLevelScalar(&s))) {
                ep->GetMasterVolumeLevel(&db);
                ep->GetMute(&m);
                out_scalar = s;
                out_db     = db;
                out_muted  = (m != FALSE);
                ok = true;
            }
            ep->Release();
        }
        dev->Release();
    }
    enumerator->Release();
    return ok;
}

} // namespace hifi::win
