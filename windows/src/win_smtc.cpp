#include "win_smtc.h"

#include <atomic>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <vector>
#include <objbase.h>

namespace hifi::win32 {

namespace {

using HSTRING = void*;
struct HSTRING_HEADER {
    union {
        void* Reserved1;
        char Reserved2[24];
    } Reserved;
};

using PFN_RoGetActivationFactory = HRESULT(WINAPI*)(HSTRING, REFIID, void**);
using PFN_WindowsCreateStringReference = HRESULT(WINAPI*)(LPCWSTR, UINT32, HSTRING_HEADER*, HSTRING*);
using PFN_WindowsDeleteString = HRESULT(WINAPI*)(HSTRING);

struct IInspectableVtbl {
    HRESULT(STDMETHODCALLTYPE* QueryInterface)(void*, REFIID, void**);
    ULONG(STDMETHODCALLTYPE* AddRef)(void*);
    ULONG(STDMETHODCALLTYPE* Release)(void*);
    HRESULT(STDMETHODCALLTYPE* GetIids)(void*, ULONG*, IID**);
    HRESULT(STDMETHODCALLTYPE* GetRuntimeClassName)(void*, HSTRING*);
    HRESULT(STDMETHODCALLTYPE* GetTrustLevel)(void*, int*);
};

struct ISystemMediaTransportControlsInterop {
    struct Vtbl : IInspectableVtbl {
        HRESULT(STDMETHODCALLTYPE* GetForWindow)(void*, HWND, REFIID, void**);
    };
    Vtbl* lpVtbl;
};

struct IMusicDisplayProperties {
    struct Vtbl : IInspectableVtbl {
        HRESULT(STDMETHODCALLTYPE* get_Title)(void*, HSTRING*);
        HRESULT(STDMETHODCALLTYPE* put_Title)(void*, HSTRING);
        HRESULT(STDMETHODCALLTYPE* get_AlbumArtist)(void*, HSTRING*);
        HRESULT(STDMETHODCALLTYPE* put_AlbumArtist)(void*, HSTRING);
        HRESULT(STDMETHODCALLTYPE* get_Artist)(void*, HSTRING*);
        HRESULT(STDMETHODCALLTYPE* put_Artist)(void*, HSTRING);
    };
    Vtbl* lpVtbl;
};

struct ISystemMediaTransportControlsDisplayUpdater {
    struct Vtbl : IInspectableVtbl {
        HRESULT(STDMETHODCALLTYPE* get_Type)(void*, int*);
        HRESULT(STDMETHODCALLTYPE* put_Type)(void*, int);
        HRESULT(STDMETHODCALLTYPE* get_AppMediaId)(void*, HSTRING*);
        HRESULT(STDMETHODCALLTYPE* put_AppMediaId)(void*, HSTRING);
        HRESULT(STDMETHODCALLTYPE* get_Thumbnail)(void*, void**);
        HRESULT(STDMETHODCALLTYPE* put_Thumbnail)(void*, void*);
        HRESULT(STDMETHODCALLTYPE* get_MusicProperties)(void*, IMusicDisplayProperties**);
        HRESULT(STDMETHODCALLTYPE* get_VideoProperties)(void*, void**);
        HRESULT(STDMETHODCALLTYPE* get_ImageProperties)(void*, void**);
        HRESULT(STDMETHODCALLTYPE* CopyFromFileAsync)(void*, int, void*, void**);
        HRESULT(STDMETHODCALLTYPE* ClearAll)(void*);
        HRESULT(STDMETHODCALLTYPE* Update)(void*);
    };
    Vtbl* lpVtbl;
};

struct ISystemMediaTransportControlsButtonPressedEventArgs {
    struct Vtbl : IInspectableVtbl {
        HRESULT(STDMETHODCALLTYPE* get_Button)(void*, int*);
    };
    Vtbl* lpVtbl;
};

struct ISystemMediaTransportControls {
    struct Vtbl : IInspectableVtbl {
        HRESULT(STDMETHODCALLTYPE* get_PlaybackStatus)(void*, int*);
        HRESULT(STDMETHODCALLTYPE* put_PlaybackStatus)(void*, int);
        HRESULT(STDMETHODCALLTYPE* get_DisplayUpdater)(void*, ISystemMediaTransportControlsDisplayUpdater**);
        HRESULT(STDMETHODCALLTYPE* get_SoundLevel)(void*, int*);
        HRESULT(STDMETHODCALLTYPE* get_IsEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsPlayEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsPlayEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsStopEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsStopEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsPauseEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsPauseEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsRecordEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsRecordEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsFastForwardEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsFastForwardEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsRewindEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsRewindEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsPreviousEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsPreviousEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsNextEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsNextEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsChannelUpEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsChannelUpEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* get_IsChannelDownEnabled)(void*, boolean*);
        HRESULT(STDMETHODCALLTYPE* put_IsChannelDownEnabled)(void*, boolean);
        HRESULT(STDMETHODCALLTYPE* add_ButtonPressed)(void*, void*, int64_t*);
        HRESULT(STDMETHODCALLTYPE* remove_ButtonPressed)(void*, int64_t);
        HRESULT(STDMETHODCALLTYPE* add_PropertyChanged)(void*, void*, int64_t*);
        HRESULT(STDMETHODCALLTYPE* remove_PropertyChanged)(void*, int64_t);
    };
    Vtbl* lpVtbl;
};

constexpr IID IID_ISystemMediaTransportControlsInterop = {0xddb0472d, 0xc911, 0x4a1f, {0x86, 0xd9, 0xdc, 0x3d, 0x71, 0xa9, 0x5f, 0x5a}};
constexpr IID IID_ISystemMediaTransportControls        = {0x99fa3ff4, 0x1742, 0x42a6, {0x90, 0x2e, 0x08, 0x7d, 0x41, 0xf9, 0x65, 0xec}};
constexpr IID IID_ButtonPressedHandler                 = {0x0557e996, 0x7b23, 0x5bae, {0xaa, 0x81, 0xea, 0x0d, 0x67, 0x11, 0x43, 0xa4}};
constexpr IID IID_IAgileObject                         = {0x94ea2b94, 0xe9cc, 0x49e0, {0xc0, 0xff, 0xee, 0x64, 0xca, 0x8f, 0x5b, 0x90}};
constexpr IID IID_IUriRuntimeClassFactory              = {0x44a9796f, 0x723e, 0x4fdf, {0xa2, 0x18, 0x03, 0x3e, 0x75, 0xb0, 0xc0, 0x84}};
constexpr IID IID_IRandomAccessStream                  = {0x905a0fe1, 0xbc53, 0x11df, {0x8c, 0x49, 0x00, 0x1e, 0x4f, 0xc6, 0x86, 0xda}};
constexpr IID IID_IRandomAccessStreamReferenceStatics  = {0x857309dc, 0x3fbf, 0x4e7d, {0x98, 0x6f, 0xef, 0x3b, 0x1a, 0x07, 0xa9, 0x64}};

using PFN_SHCreateMemStream = IStream*(WINAPI*)(const BYTE*, UINT);
using PFN_CreateRandomAccessStreamOverStream = HRESULT(WINAPI*)(IStream*, int, REFIID, void**);

struct IUriRuntimeClassFactory {
    struct Vtbl : IInspectableVtbl {
        HRESULT(STDMETHODCALLTYPE* CreateUri)(void*, HSTRING, void**);
        HRESULT(STDMETHODCALLTYPE* CreateWithRelativeUri)(void*, HSTRING, HSTRING, void**);
    };
    Vtbl* lpVtbl;
};

struct IRandomAccessStreamReferenceStatics {
    struct Vtbl : IInspectableVtbl {
        HRESULT(STDMETHODCALLTYPE* CreateFromFile)(void*, void*, void**);
        HRESULT(STDMETHODCALLTYPE* CreateFromUri)(void*, void*, void**);
        HRESULT(STDMETHODCALLTYPE* CreateFromStream)(void*, void*, void**);
    };
    Vtbl* lpVtbl;
};

std::wstring utf8_to_wide(const std::string& s) {
    if (s.empty()) return {};
    int len = MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, nullptr, 0);
    if (len <= 1) return {};
    std::wstring out(static_cast<size_t>(len - 1), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, out.data(), len);
    return out;
}

struct ButtonHandler {
    struct Vtbl {
        HRESULT(STDMETHODCALLTYPE* QueryInterface)(ButtonHandler*, REFIID, void**);
        ULONG(STDMETHODCALLTYPE* AddRef)(ButtonHandler*);
        ULONG(STDMETHODCALLTYPE* Release)(ButtonHandler*);
        HRESULT(STDMETHODCALLTYPE* Invoke)(ButtonHandler*, void*, ISystemMediaTransportControlsButtonPressedEventArgs*);
    };
    Vtbl* lpVtbl;
    std::atomic<ULONG> ref_count{1};
    std::function<void(const std::string&)> callback;

    static HRESULT STDMETHODCALLTYPE qi(ButtonHandler* self, REFIID riid, void** out) {
        if (!out) return E_POINTER;
        if (IsEqualIID(riid, IID_IUnknown) || IsEqualIID(riid, IID_ButtonPressedHandler) || IsEqualIID(riid, IID_IAgileObject)) {
            *out = self;
            self->ref_count.fetch_add(1, std::memory_order_relaxed);
            return S_OK;
        }
        *out = nullptr;
        return E_NOINTERFACE;
    }
    static ULONG STDMETHODCALLTYPE add_ref(ButtonHandler* self) {
        return self->ref_count.fetch_add(1, std::memory_order_relaxed) + 1;
    }
    static ULONG STDMETHODCALLTYPE release(ButtonHandler* self) {
        ULONG r = self->ref_count.fetch_sub(1, std::memory_order_acq_rel) - 1;
        if (r == 0) delete self;
        return r;
    }
    static HRESULT STDMETHODCALLTYPE invoke(ButtonHandler* self, void*, ISystemMediaTransportControlsButtonPressedEventArgs* args) {
        if (!args || !self->callback) return S_OK;
        int btn = -1;
        if (SUCCEEDED(args->lpVtbl->get_Button(args, &btn))) {
            switch (btn) {
                case 0: self->callback("toggle"); break; // Play
                case 1: self->callback("toggle"); break; // Pause
                case 2: self->callback("stop");   break; // Stop
                case 6: self->callback("next");   break; // Next
                case 7: self->callback("prev");   break; // Previous
                default: break;
            }
        }
        return S_OK;
    }
};

ButtonHandler::Vtbl g_handler_vtbl = {
    ButtonHandler::qi,
    ButtonHandler::add_ref,
    ButtonHandler::release,
    ButtonHandler::invoke
};

} // namespace

struct SmtcController::Impl {
    HMODULE combase = nullptr;
    HMODULE shlwapi = nullptr;
    HMODULE shcore = nullptr;
    PFN_RoGetActivationFactory ro_factory = nullptr;
    PFN_WindowsCreateStringReference create_str_ref = nullptr;
    PFN_SHCreateMemStream sh_create_mem_stream = nullptr;
    PFN_CreateRandomAccessStreamOverStream create_ras_over_stream = nullptr;
    ISystemMediaTransportControls* smtc = nullptr;
    ISystemMediaTransportControlsDisplayUpdater* updater = nullptr;
    ButtonHandler* handler = nullptr;
    int64_t token = 0;

    int last_status = -1;
    std::string last_title;
    std::string last_artist;
    std::string last_album;
    std::string last_art_path;
};

SmtcController::~SmtcController() {
    shutdown();
}

bool SmtcController::init(HWND hwnd, std::function<void(const std::string& action)> on_button) {
    shutdown();
    auto* im = new Impl();
    im->combase = LoadLibraryW(L"combase.dll");
    if (!im->combase) { delete im; return false; }

    auto ro_factory = reinterpret_cast<PFN_RoGetActivationFactory>(GetProcAddress(im->combase, "RoGetActivationFactory"));
    im->ro_factory = ro_factory;
    im->create_str_ref = reinterpret_cast<PFN_WindowsCreateStringReference>(GetProcAddress(im->combase, "WindowsCreateStringReference"));
    if (!ro_factory || !im->create_str_ref) {
        FreeLibrary(im->combase);
        delete im;
        return false;
    }

    const wchar_t* cls = L"Windows.Media.SystemMediaTransportControls";
    HSTRING_HEADER hdr{};
    HSTRING hcls = nullptr;
    if (FAILED(im->create_str_ref(cls, static_cast<UINT32>(wcslen(cls)), &hdr, &hcls))) {
        FreeLibrary(im->combase);
        delete im;
        return false;
    }

    ISystemMediaTransportControlsInterop* interop = nullptr;
    HRESULT hr = ro_factory(hcls, IID_ISystemMediaTransportControlsInterop, reinterpret_cast<void**>(&interop));
    if (FAILED(hr) || !interop) {
        FreeLibrary(im->combase);
        delete im;
        return false;
    }

    hr = interop->lpVtbl->GetForWindow(interop, hwnd, IID_ISystemMediaTransportControls, reinterpret_cast<void**>(&im->smtc));
    interop->lpVtbl->Release(interop);
    if (FAILED(hr) || !im->smtc) {
        FreeLibrary(im->combase);
        delete im;
        return false;
    }

    im->smtc->lpVtbl->put_IsEnabled(im->smtc, TRUE);
    im->smtc->lpVtbl->put_IsPlayEnabled(im->smtc, TRUE);
    im->smtc->lpVtbl->put_IsPauseEnabled(im->smtc, TRUE);
    im->smtc->lpVtbl->put_IsNextEnabled(im->smtc, TRUE);
    im->smtc->lpVtbl->put_IsPreviousEnabled(im->smtc, TRUE);
    im->smtc->lpVtbl->put_IsStopEnabled(im->smtc, TRUE);
    im->smtc->lpVtbl->get_DisplayUpdater(im->smtc, &im->updater);

    im->handler = new ButtonHandler();
    im->handler->lpVtbl = &g_handler_vtbl;
    im->handler->callback = std::move(on_button);
    im->smtc->lpVtbl->add_ButtonPressed(im->smtc, im->handler, &im->token);

    im->shlwapi = LoadLibraryW(L"Shlwapi.dll");
    im->shcore  = LoadLibraryW(L"ShCore.dll");
    if (im->shlwapi) im->sh_create_mem_stream = reinterpret_cast<PFN_SHCreateMemStream>(GetProcAddress(im->shlwapi, "SHCreateMemStream"));
    if (im->shcore)  im->create_ras_over_stream = reinterpret_cast<PFN_CreateRandomAccessStreamOverStream>(GetProcAddress(im->shcore, "CreateRandomAccessStreamOverStream"));

    impl_ = im;
    return true;
}

void SmtcController::shutdown() {
    if (!impl_) return;
    if (impl_->smtc && impl_->token != 0) {
        impl_->smtc->lpVtbl->remove_ButtonPressed(impl_->smtc, impl_->token);
    }
    if (impl_->updater) impl_->updater->lpVtbl->Release(impl_->updater);
    if (impl_->smtc) impl_->smtc->lpVtbl->Release(impl_->smtc);
    if (impl_->handler) impl_->handler->lpVtbl->Release(impl_->handler);
    if (impl_->shcore) FreeLibrary(impl_->shcore);
    if (impl_->shlwapi) FreeLibrary(impl_->shlwapi);
    if (impl_->combase) FreeLibrary(impl_->combase);
    delete impl_;
    impl_ = nullptr;
}

void SmtcController::update_state(bool is_playing, bool is_paused, const std::string& title,
                                  const std::string& artist, const std::string& album,
                                  const std::string& art_path) {
    if (!impl_ || !impl_->smtc) return;
    int status = is_playing ? 3 : (is_paused ? 4 : 2);
    if (status != impl_->last_status) {
        impl_->last_status = status;
        impl_->smtc->lpVtbl->put_PlaybackStatus(impl_->smtc, status);
    }
    if (impl_->updater && (title != impl_->last_title || artist != impl_->last_artist || album != impl_->last_album || art_path != impl_->last_art_path)) {
        impl_->last_title = title;
        impl_->last_artist = artist;
        impl_->last_album = album;
        impl_->last_art_path = art_path;
        impl_->updater->lpVtbl->put_Type(impl_->updater, 1); // Music
        {
            const wchar_t* app_id = L"HiFiDACPlayer.Native";
            HSTRING_HEADER ahdr{}; HSTRING happ = nullptr;
            if (SUCCEEDED(impl_->create_str_ref(app_id, static_cast<UINT32>(wcslen(app_id)), &ahdr, &happ))) {
                impl_->updater->lpVtbl->put_AppMediaId(impl_->updater, happ);
            }
        }
        IMusicDisplayProperties* mp = nullptr;
        if (SUCCEEDED(impl_->updater->lpVtbl->get_MusicProperties(impl_->updater, &mp)) && mp) {
            auto set_prop = [&](auto fn, const std::string& val) {
                std::wstring w = utf8_to_wide(val);
                HSTRING_HEADER hdr{};
                HSTRING hs = nullptr;
                if (SUCCEEDED(impl_->create_str_ref(w.c_str(), static_cast<UINT32>(w.size()), &hdr, &hs))) {
                    fn(mp, hs);
                }
            };
            set_prop(mp->lpVtbl->put_Title, title.empty() ? "KAIRO" : title);
            set_prop(mp->lpVtbl->put_Artist, artist);
            set_prop(mp->lpVtbl->put_AlbumArtist, album);
            mp->lpVtbl->Release(mp);
        }
        if (art_path.empty()) {
            impl_->updater->lpVtbl->put_Thumbnail(impl_->updater, nullptr);
        } else if (impl_->ro_factory && impl_->sh_create_mem_stream && impl_->create_ras_over_stream) {
            std::wstring wpath = utf8_to_wide(art_path);
            std::ifstream af(std::filesystem::path(wpath), std::ios::binary | std::ios::ate);
            std::vector<BYTE> bytes;
            if (af.is_open()) {
                std::streamsize sz = af.tellg();
                if (sz > 0 && sz < 16 * 1024 * 1024) {
                    af.seekg(0, std::ios::beg);
                    bytes.resize(static_cast<size_t>(sz));
                    af.read(reinterpret_cast<char*>(bytes.data()), sz);
                }
            }
            if (!bytes.empty()) {
                IStream* mem_stream = impl_->sh_create_mem_stream(bytes.data(), static_cast<UINT>(bytes.size()));
                if (mem_stream) {
                    void* ras_obj = nullptr;
                    if (SUCCEEDED(impl_->create_ras_over_stream(mem_stream, 0, IID_IRandomAccessStream, &ras_obj)) && ras_obj) {
                        const wchar_t* ras_cls = L"Windows.Storage.Streams.RandomAccessStreamReference";
                        HSTRING_HEADER rh{};
                        HSTRING hras_cls = nullptr;
                        if (SUCCEEDED(impl_->create_str_ref(ras_cls, static_cast<UINT32>(wcslen(ras_cls)), &rh, &hras_cls))) {
                            IRandomAccessStreamReferenceStatics* ras_stat = nullptr;
                            if (SUCCEEDED(impl_->ro_factory(hras_cls, IID_IRandomAccessStreamReferenceStatics, reinterpret_cast<void**>(&ras_stat))) && ras_stat) {
                                void* thumb_ref = nullptr;
                                if (SUCCEEDED(ras_stat->lpVtbl->CreateFromStream(ras_stat, ras_obj, &thumb_ref)) && thumb_ref) {
                                    impl_->updater->lpVtbl->put_Thumbnail(impl_->updater, thumb_ref);
                                    static_cast<IInspectableVtbl**>(thumb_ref)[0]->Release(thumb_ref);
                                }
                                ras_stat->lpVtbl->Release(ras_stat);
                            }
                        }
                        static_cast<IInspectableVtbl**>(ras_obj)[0]->Release(ras_obj);
                    }
                    mem_stream->Release();
                }
            }
        }
        impl_->updater->lpVtbl->Update(impl_->updater);
    }
}

} // namespace hifi::win32
