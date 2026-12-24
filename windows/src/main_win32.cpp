// ═══════════════════════════════════════════════════════════════════════
// main_win32.cpp — Host Nativo Win32 + Microsoft Edge WebView2 (C++20)
//                  Cero JVM • Cero Electron • ~3.5 MB • Arranque <300ms
// ═══════════════════════════════════════════════════════════════════════

#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <dwmapi.h>
#include <objbase.h>
#include <shellapi.h>
#include <shobjidl.h>
#include <windows.h>
#include <windowsx.h>

#include "WebView2.h"
#include "app_backend.h"
#include "logging.h"
#include "win_smtc.h"

#include <atomic>
#include <cstdlib>
#include <exception>
#include <filesystem>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>

namespace fs = std::filesystem;

namespace {

constexpr UINT WM_APP_MINIMIZE = WM_APP + 1;
constexpr UINT WM_APP_MAXIMIZE = WM_APP + 2;
constexpr UINT WM_APP_CLOSE = WM_APP + 3;
constexpr UINT WM_APP_DRAG = WM_APP + 4;
constexpr UINT WM_APP_PICK_DIR = WM_APP + 5;
constexpr UINT WM_APP_PICK_FILE = WM_APP + 6;
constexpr UINT WM_APP_SET_COMPACT = WM_APP + 7;
constexpr UINT WM_APP_SET_HOTKEYS = WM_APP + 8;
constexpr UINT WM_APP_SMTC_UPDATE = WM_APP + 9;
constexpr UINT WM_APP_TRAY = WM_APP + 10;
constexpr UINT WM_APP_FULLSCREEN = WM_APP + 11;
constexpr UINT WM_APP_LAUNCH_INSTALLER = WM_APP + 12;

struct PendingInstaller {
  std::string path;
  std::string args;
  bool launched = false;
};

constexpr UINT_PTR kTrayTimerId = 1001;
constexpr UINT_PTR kSuspendCloseTimerId = 1002;
constexpr UINT_PTR kRecreateFallbackTimerId = 1003;
constexpr UINT kSuspendCloseDelayMs = 60000;
constexpr UINT kRecreateFallbackDelayMs = 4000;
constexpr ULONG_PTR kCopyDataOpen = 0x48494649; // "HIFI"

constexpr int kHotKeyPlayPause = 1;
constexpr int kHotKeyNext = 2;
constexpr int kHotKeyPrev = 3;
constexpr int kHotKeyStop = 4;
constexpr int kHotKeyVolUp = 5;
constexpr int kHotKeyVolDown = 6;
constexpr int kHotKeyCompact = 7;

constexpr UINT kTrayCmdToggleShow = 2001;
constexpr UINT kTrayCmdPlayPause = 2002;
constexpr UINT kTrayCmdNext = 2003;
constexpr UINT kTrayCmdPrev = 2004;
constexpr UINT kTrayCmdExit = 2005;

HWND g_hwnd = nullptr;
ICoreWebView2Environment *g_wv_env = nullptr;
ICoreWebView2Controller *g_wv_controller = nullptr;
ICoreWebView2 *g_webview = nullptr;
EventRegistrationToken g_browser_exit_token{};
bool g_browser_exit_subscribed = false;
bool g_wv_creating = false;
bool g_wv_closing = false;
bool g_recreate_after_exit = false;
bool g_wv_suspended = false;
std::unique_ptr<hifi::native::AppBackend> g_backend;
NOTIFYICONDATAW g_nid{};
bool g_tray_added = false;
bool g_compact_mode = false;
RECT g_saved_normal_rect{};
bool g_saved_was_maximized = false;
bool g_fullscreen_mode = false;
RECT g_saved_fs_rect{};
bool g_saved_fs_maximized = false;

void update_webview_bounds(HWND hwnd) {
  if (!g_wv_controller)
    return;
  RECT rc{};
  GetClientRect(hwnd, &rc);
  if (!IsZoomed(hwnd) && !g_fullscreen_mode) {
    // Seamless 4px border matching #0d0e11 so Windows delivers WM_NCHITTEST to
    // g_hwnd on all 4 edges/corners instead of WebView2 swallowing mouse hits.
    constexpr int kResizeGrip = 4;
    if (rc.right - rc.left > kResizeGrip * 2) {
      rc.left += kResizeGrip;
      rc.right -= kResizeGrip;
    }
    if (rc.bottom - rc.top > kResizeGrip * 2) {
      rc.top += kResizeGrip;
      rc.bottom -= kResizeGrip;
    }
  }
  g_wv_controller->put_Bounds(rc);
}

void set_fullscreen_mode(HWND hwnd, bool enable) {
  if (enable == g_fullscreen_mode)
    return;
  if (enable) {
    if (g_compact_mode) {
      g_compact_mode = false;
    }
    g_saved_fs_maximized = (IsZoomed(hwnd) != FALSE);
    if (g_saved_fs_maximized) {
      WINDOWPLACEMENT wp{};
      wp.length = sizeof(wp);
      if (GetWindowPlacement(hwnd, &wp))
        g_saved_fs_rect = wp.rcNormalPosition;
    } else {
      GetWindowRect(hwnd, &g_saved_fs_rect);
    }

    HMONITOR mon = MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST);
    MONITORINFO mi{};
    mi.cbSize = sizeof(mi);
    if (!GetMonitorInfoW(mon, &mi))
      return;

    g_fullscreen_mode = true;
    SetWindowLongPtrW(hwnd, GWL_STYLE, WS_POPUP | WS_VISIBLE);
    SetWindowPos(hwnd, HWND_TOP, mi.rcMonitor.left, mi.rcMonitor.top,
                 mi.rcMonitor.right - mi.rcMonitor.left,
                 mi.rcMonitor.bottom - mi.rcMonitor.top,
                 SWP_FRAMECHANGED | SWP_SHOWWINDOW);
  } else {
    g_fullscreen_mode = false;
    SetWindowLongPtrW(hwnd, GWL_STYLE, WS_OVERLAPPEDWINDOW | WS_VISIBLE);
    BOOL dark = TRUE;
    DwmSetWindowAttribute(hwnd, 20 /*DWMWA_USE_IMMERSIVE_DARK_MODE*/, &dark,
                          sizeof(dark));
    DWORD corner = 2 /*DWMWCP_ROUND*/;
    DwmSetWindowAttribute(hwnd, 33 /*DWMWA_WINDOW_CORNER_PREFERENCE*/, &corner,
                          sizeof(corner));
    MARGINS margins{0, 0, 1, 0};
    DwmExtendFrameIntoClientArea(hwnd, &margins);

    const int nw = (g_saved_fs_rect.right > g_saved_fs_rect.left)
                       ? (g_saved_fs_rect.right - g_saved_fs_rect.left)
                       : 1340;
    const int nh = (g_saved_fs_rect.bottom > g_saved_fs_rect.top)
                       ? (g_saved_fs_rect.bottom - g_saved_fs_rect.top)
                       : 820;
    SetWindowPos(hwnd, HWND_NOTOPMOST, g_saved_fs_rect.left,
                 g_saved_fs_rect.top, nw, nh,
                 SWP_FRAMECHANGED | SWP_SHOWWINDOW);
    if (g_saved_fs_maximized)
      ShowWindow(hwnd, SW_MAXIMIZE);
  }
  update_webview_bounds(hwnd);
  if (g_webview) {
    g_webview->ExecuteScript(
        g_fullscreen_mode
            ? L"if(window.onFullscreenChanged)window.onFullscreenChanged(true);"
            : L"if(window.onFullscreenChanged)window.onFullscreenChanged(false);",
        nullptr);
  }
}

hifi::win32::SmtcController g_smtc;
std::mutex g_smtc_mtx;
struct PendingSmtc {
  bool is_playing = false;
  bool is_paused = false;
  std::string title, artist, album, art_path;
} g_pending_smtc;

std::mutex g_hk_mtx;
std::unordered_map<std::string, std::string> g_pending_hotkeys;

bool parse_hotkey_spec(const std::string &spec, UINT &mods, UINT &vk) {
  mods = MOD_NOREPEAT;
  vk = 0;
  if (spec.empty())
    return false;
  size_t start = 0;
  while (start < spec.size()) {
    size_t plus = spec.find('+', start);
    std::string tok = (plus == std::string::npos)
                          ? spec.substr(start)
                          : spec.substr(start, plus - start);
    if (tok == "Ctrl" || tok == "Control")
      mods |= MOD_CONTROL;
    else if (tok == "Alt")
      mods |= MOD_ALT;
    else if (tok == "Shift")
      mods |= MOD_SHIFT;
    else if (tok == "Win" || tok == "Meta")
      mods |= MOD_WIN;
    else if (tok == "MediaPlayPause")
      vk = VK_MEDIA_PLAY_PAUSE;
    else if (tok == "MediaNext")
      vk = VK_MEDIA_NEXT_TRACK;
    else if (tok == "MediaPrev")
      vk = VK_MEDIA_PREV_TRACK;
    else if (tok == "MediaStop")
      vk = VK_MEDIA_STOP;
    else if (tok == "Space")
      vk = VK_SPACE;
    else if (tok == "Up")
      vk = VK_UP;
    else if (tok == "Down")
      vk = VK_DOWN;
    else if (tok == "Left")
      vk = VK_LEFT;
    else if (tok == "Right")
      vk = VK_RIGHT;
    else if (tok.size() == 1 && tok[0] >= 'A' && tok[0] <= 'Z')
      vk = static_cast<UINT>(tok[0]);
    else if (tok.size() == 1 && tok[0] >= 'a' && tok[0] <= 'z')
      vk = static_cast<UINT>(tok[0] - 'a' + 'A');
    else if (tok.size() == 1 && tok[0] >= '0' && tok[0] <= '9')
      vk = static_cast<UINT>(tok[0]);
    else if (tok.size() >= 2 && (tok[0] == 'F' || tok[0] == 'f')) {
      int fn = std::atoi(tok.c_str() + 1);
      if (fn >= 1 && fn <= 12)
        vk = VK_F1 + (fn - 1);
    }
    if (plus == std::string::npos)
      break;
    start = plus + 1;
  }
  return vk != 0;
}

void apply_global_hotkeys(HWND hwnd) {
  for (int id = 1; id <= 7; ++id)
    UnregisterHotKey(hwnd, id);
  std::unordered_map<std::string, std::string> copy;
  {
    std::lock_guard<std::mutex> lk(g_hk_mtx);
    copy = g_pending_hotkeys;
  }
  auto reg = [&](int id, const char *key) {
    auto it = copy.find(key);
    if (it == copy.end())
      return;
    UINT mods = 0, vk = 0;
    if (parse_hotkey_spec(it->second, mods, vk))
      RegisterHotKey(hwnd, id, mods, vk);
  };
  reg(kHotKeyPlayPause, "toggle");
  reg(kHotKeyNext, "next");
  reg(kHotKeyPrev, "prev");
  reg(kHotKeyStop, "stop");
  reg(kHotKeyVolUp, "vol_up");
  reg(kHotKeyVolDown, "vol_down");
  reg(kHotKeyCompact, "compact");
}

std::wstring utf8_to_wide_local(const std::string &s) {
  if (s.empty())
    return {};
  int len = MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, nullptr, 0);
  if (len <= 1)
    return {};
  std::wstring out(static_cast<size_t>(len - 1), L'\0');
  MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, out.data(), len);
  return out;
}

void update_tray_tooltip() {
  if (!g_tray_added || !g_backend)
    return;
  std::wstring tip = utf8_to_wide_local(g_backend->get_tray_tooltip());
  wcsncpy(g_nid.szTip, tip.c_str(), 127);
  g_nid.szTip[127] = L'\0';
  Shell_NotifyIconW(NIM_MODIFY, &g_nid);
}

void show_tray_menu(HWND hwnd) {
  HMENU menu = CreatePopupMenu();
  if (!menu)
    return;
  bool vis = IsWindowVisible(hwnd) != FALSE;
  AppendMenuW(menu, MF_STRING, kTrayCmdToggleShow,
              vis ? L"Ocultar en bandeja" : L"Mostrar KAIRO Player");
  AppendMenuW(menu, MF_SEPARATOR, 0, nullptr);
  AppendMenuW(menu, MF_STRING, kTrayCmdPlayPause, L"Reproducir / Pausar");
  AppendMenuW(menu, MF_STRING, kTrayCmdNext, L"Siguiente pista");
  AppendMenuW(menu, MF_STRING, kTrayCmdPrev, L"Pista anterior");
  AppendMenuW(menu, MF_SEPARATOR, 0, nullptr);
  AppendMenuW(menu, MF_STRING, kTrayCmdExit, L"Salir");

  POINT pt{};
  GetCursorPos(&pt);
  SetForegroundWindow(hwnd);
  UINT cmd = TrackPopupMenu(menu, TPM_RETURNCMD | TPM_RIGHTBUTTON, pt.x, pt.y,
                            0, hwnd, nullptr);
  DestroyMenu(menu);

  if (cmd == kTrayCmdToggleShow) {
    if (vis) {
      ShowWindow(hwnd, SW_HIDE);
    } else {
      ShowWindow(hwnd, SW_SHOW);
      ShowWindow(hwnd, SW_RESTORE);
      SetForegroundWindow(hwnd);
    }
  } else if (cmd == kTrayCmdPlayPause && g_backend) {
    g_backend->handle_media_key("toggle");
  } else if (cmd == kTrayCmdNext && g_backend) {
    g_backend->handle_media_key("next");
  } else if (cmd == kTrayCmdPrev && g_backend) {
    g_backend->handle_media_key("prev");
  } else if (cmd == kTrayCmdExit) {
    PostMessageW(hwnd, WM_CLOSE, 0, 0);
  }
}

std::string wide_to_utf8(const std::wstring &w) {
  if (w.empty())
    return {};
  int len = WideCharToMultiByte(CP_UTF8, 0, w.c_str(), -1, nullptr, 0, nullptr,
                                nullptr);
  if (len <= 1)
    return {};
  std::string out(static_cast<size_t>(len - 1), '\0');
  WideCharToMultiByte(CP_UTF8, 0, w.c_str(), -1, out.data(), len, nullptr,
                      nullptr);
  return out;
}

std::wstring get_exe_dir() {
  wchar_t buf[MAX_PATH]{};
  GetModuleFileNameW(nullptr, buf, MAX_PATH);
  return fs::path(buf).parent_path().wstring();
}

std::string open_native_dialog(HWND owner, bool pick_folder) {
  std::string result;
  IFileOpenDialog *dlg = nullptr;
  HRESULT hr = CoCreateInstance(CLSID_FileOpenDialog, nullptr,
                                CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&dlg));
  if (FAILED(hr) || !dlg)
    return result;

  DWORD opts = 0;
  dlg->GetOptions(&opts);
  if (pick_folder) {
    dlg->SetOptions(opts | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM |
                    FOS_PATHMUSTEXIST);
    dlg->SetTitle(L"Seleccionar carpeta de música Hi-Fi");
  } else {
    dlg->SetOptions(opts | FOS_FORCEFILESYSTEM | FOS_FILEMUSTEXIST);
    dlg->SetTitle(L"Abrir archivo de audio Hi-Fi");
    COMDLG_FILTERSPEC filters[] = {{L"Hi-Fi Audio (*.dsf, *.dff, *.iso, *.cue, "
                                    L"*.flac, *.wav, *.mp3, *.m4a)",
                                    L"*.dsf;*.dff;*.iso;*.cue;*.flac;*.wav;*."
                                    L"mp3;*.m4a;*.aac;*.alac;*.ogg;*.wma"},
                                   {L"Imágenes (*.jpg, *.png, *.webp)",
                                    L"*.jpg;*.jpeg;*.png;*.webp"},
                                   {L"Todos los archivos", L"*.*"}};
    dlg->SetFileTypes(3, filters);
  }

  if (SUCCEEDED(dlg->Show(owner))) {
    IShellItem *item = nullptr;
    if (SUCCEEDED(dlg->GetResult(&item)) && item) {
      PWSTR path = nullptr;
      if (SUCCEEDED(item->GetDisplayName(SIGDN_FILESYSPATH, &path)) && path) {
        result = wide_to_utf8(path);
        CoTaskMemFree(path);
      }
      item->Release();
    }
  }
  dlg->Release();
  return result;
}

// ── COM Handlers minimalistas para WebView2 (cero dependencia ATL/WRL) ──

void init_webview2(HWND hwnd);
void enter_background_mode(HWND hwnd);

class TrySuspendHandler final
    : public ICoreWebView2TrySuspendCompletedHandler {
public:
  ULONG STDMETHODCALLTYPE AddRef() override { return ++ref_; }
  ULONG STDMETHODCALLTYPE Release() override {
    ULONG r = --ref_;
    if (r == 0)
      delete this;
    return r;
  }
  HRESULT STDMETHODCALLTYPE QueryInterface(REFIID riid, void **ppv) override {
    if (!ppv)
      return E_POINTER;
    if (riid == IID_IUnknown ||
        riid == IID_ICoreWebView2TrySuspendCompletedHandler) {
      *ppv = this;
      AddRef();
      return S_OK;
    }
    *ppv = nullptr;
    return E_NOINTERFACE;
  }
  HRESULT STDMETHODCALLTYPE Invoke(HRESULT errorCode,
                                   BOOL isSuccessful) override {
    g_wv_suspended = (SUCCEEDED(errorCode) && isSuccessful);
    return S_OK;
  }

private:
  std::atomic<ULONG> ref_{1};
};

class BrowserExitHandler final
    : public ICoreWebView2BrowserProcessExitedEventHandler {
public:
  explicit BrowserExitHandler(HWND hwnd) : hwnd_(hwnd) {}
  ULONG STDMETHODCALLTYPE AddRef() override { return ++ref_; }
  ULONG STDMETHODCALLTYPE Release() override {
    ULONG r = --ref_;
    if (r == 0)
      delete this;
    return r;
  }
  HRESULT STDMETHODCALLTYPE QueryInterface(REFIID riid, void **ppv) override {
    if (!ppv)
      return E_POINTER;
    if (riid == IID_IUnknown ||
        riid == IID_ICoreWebView2BrowserProcessExitedEventHandler) {
      *ppv = this;
      AddRef();
      return S_OK;
    }
    *ppv = nullptr;
    return E_NOINTERFACE;
  }
  HRESULT STDMETHODCALLTYPE Invoke(
      ICoreWebView2Environment *sender,
      ICoreWebView2BrowserProcessExitedEventArgs *args) override {
    (void)args;
    KillTimer(hwnd_, kRecreateFallbackTimerId);
    if (g_browser_exit_subscribed && sender) {
      ICoreWebView2Environment5 *env5 = nullptr;
      if (SUCCEEDED(sender->QueryInterface(
              IID_ICoreWebView2Environment5,
              reinterpret_cast<void **>(&env5))) &&
          env5) {
        env5->remove_BrowserProcessExited(g_browser_exit_token);
        env5->Release();
      }
      g_browser_exit_subscribed = false;
    }
    if (g_wv_env) {
      g_wv_env->Release();
      g_wv_env = nullptr;
    }
    g_wv_closing = false;
    g_wv_creating = false;
    g_wv_suspended = false;
    if (g_recreate_after_exit) {
      g_recreate_after_exit = false;
      if (IsWindowVisible(hwnd_) && !IsIconic(hwnd_) && !g_wv_controller) {
        init_webview2(hwnd_);
      }
    }
    return S_OK;
  }

private:
  HWND hwnd_;
  std::atomic<ULONG> ref_{1};
};

class ControllerHandler final
    : public ICoreWebView2CreateCoreWebView2ControllerCompletedHandler {
public:
  explicit ControllerHandler(HWND hwnd) : hwnd_(hwnd) {}
  ULONG STDMETHODCALLTYPE AddRef() override { return ++ref_; }
  ULONG STDMETHODCALLTYPE Release() override {
    ULONG r = --ref_;
    if (r == 0)
      delete this;
    return r;
  }
  HRESULT STDMETHODCALLTYPE QueryInterface(REFIID riid, void **ppv) override {
    if (!ppv)
      return E_POINTER;
    if (riid == IID_IUnknown ||
        riid == IID_ICoreWebView2CreateCoreWebView2ControllerCompletedHandler) {
      *ppv = this;
      AddRef();
      return S_OK;
    }
    *ppv = nullptr;
    return E_NOINTERFACE;
  }
  HRESULT STDMETHODCALLTYPE
  Invoke(HRESULT result, ICoreWebView2Controller *controller) override {
    g_wv_creating = false;
    if (FAILED(result) || !controller)
      return result;
    g_wv_controller = controller;
    g_wv_controller->AddRef();
    g_wv_controller->get_CoreWebView2(&g_webview);
    g_wv_suspended = false;

    // Configurar WebView2 moderno (fondo oscuro inmediato sin flash blanco)
    ICoreWebView2Controller2 *ctrl2 = nullptr;
    if (SUCCEEDED(g_wv_controller->QueryInterface(
            IID_ICoreWebView2Controller2, reinterpret_cast<void **>(&ctrl2))) &&
        ctrl2) {
      COREWEBVIEW2_COLOR bg{255, 22, 22, 24};
      ctrl2->put_DefaultBackgroundColor(bg);
      ctrl2->Release();
    }
    if (g_webview) {
      ICoreWebView2Settings *settings = nullptr;
      if (SUCCEEDED(g_webview->get_Settings(&settings)) && settings) {
        settings->put_AreDefaultContextMenusEnabled(FALSE);
        settings->put_AreDevToolsEnabled(FALSE);
        settings->put_IsStatusBarEnabled(FALSE);
        settings->put_IsZoomControlEnabled(FALSE);
        settings->Release();
      }
      update_webview_bounds(hwnd_);
      g_webview->Navigate(L"http://127.0.0.1:47821/");
      if (IsIconic(hwnd_) || !IsWindowVisible(hwnd_)) {
        enter_background_mode(hwnd_);
      } else {
        g_wv_controller->put_IsVisible(TRUE);
      }
    }
    return S_OK;
  }

private:
  HWND hwnd_;
  std::atomic<ULONG> ref_{1};
};

class EnvHandler final
    : public ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler {
public:
  explicit EnvHandler(HWND hwnd) : hwnd_(hwnd) {}
  ULONG STDMETHODCALLTYPE AddRef() override { return ++ref_; }
  ULONG STDMETHODCALLTYPE Release() override {
    ULONG r = --ref_;
    if (r == 0)
      delete this;
    return r;
  }
  HRESULT STDMETHODCALLTYPE QueryInterface(REFIID riid, void **ppv) override {
    if (!ppv)
      return E_POINTER;
    if (riid == IID_IUnknown ||
        riid ==
            IID_ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler) {
      *ppv = this;
      AddRef();
      return S_OK;
    }
    *ppv = nullptr;
    return E_NOINTERFACE;
  }
  HRESULT STDMETHODCALLTYPE Invoke(HRESULT result,
                                   ICoreWebView2Environment *env) override {
    if (FAILED(result) || !env) {
      g_wv_creating = false;
      return result;
    }
    if (g_wv_env) {
      g_wv_env->Release();
      g_wv_env = nullptr;
    }
    g_wv_env = env;
    g_wv_env->AddRef();
    g_browser_exit_subscribed = false;
    ICoreWebView2Environment5 *env5 = nullptr;
    if (SUCCEEDED(g_wv_env->QueryInterface(
            IID_ICoreWebView2Environment5,
            reinterpret_cast<void **>(&env5))) &&
        env5) {
      auto *beh = new BrowserExitHandler(hwnd_);
      if (SUCCEEDED(env5->add_BrowserProcessExited(beh, &g_browser_exit_token))) {
        g_browser_exit_subscribed = true;
      }
      beh->Release();
      env5->Release();
    }
    auto *ch = new ControllerHandler(hwnd_);
    env->CreateCoreWebView2Controller(hwnd_, ch);
    ch->Release();
    return S_OK;
  }

private:
  HWND hwnd_;
  std::atomic<ULONG> ref_{1};
};

using CreateWv2EnvFn = HRESULT(STDAPICALLTYPE *)(
    PCWSTR browserExecutableFolder, PCWSTR userDataFolder,
    ICoreWebView2EnvironmentOptions *environmentOptions,
    ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler
        *environmentCreatedHandler);

CreateWv2EnvFn g_create_wv2_env_fn = nullptr;

void init_webview2(HWND hwnd) {
  if (g_wv_creating || g_wv_controller || g_wv_closing)
    return;
  if (!g_create_wv2_env_fn) {
    std::wstring dll_path =
        (fs::path(get_exe_dir()) / L"WebView2Loader.dll").wstring();
    HMODULE mod = LoadLibraryW(dll_path.c_str());
    if (!mod)
      mod = LoadLibraryW(L"WebView2Loader.dll");
    if (!mod) {
      MessageBoxW(hwnd,
                  L"No se encontró WebView2Loader.dll junto a KAIROPlayer.exe",
                  L"KAIRO", MB_ICONERROR);
      return;
    }
    g_create_wv2_env_fn = reinterpret_cast<CreateWv2EnvFn>(
        GetProcAddress(mod, "CreateCoreWebView2EnvironmentWithOptions"));
    if (!g_create_wv2_env_fn)
      return;
  }

  wchar_t prof[MAX_PATH]{};
  GetEnvironmentVariableW(L"USERPROFILE", prof, MAX_PATH);
  std::wstring user_data =
      std::wstring(prof) + L"\\.hifi_dac_player\\webview2_data";

  g_wv_creating = true;
  auto *eh = new EnvHandler(hwnd);
  HRESULT hr = g_create_wv2_env_fn(nullptr, user_data.c_str(), nullptr, eh);
  eh->Release();
  if (FAILED(hr))
    g_wv_creating = false;
}

void enter_background_mode(HWND hwnd) {
  if (!g_wv_controller)
    return;
  g_wv_controller->put_IsVisible(FALSE);
  if (g_webview && !g_wv_suspended) {
    ICoreWebView2_3 *wv3 = nullptr;
    if (SUCCEEDED(g_webview->QueryInterface(
            IID_ICoreWebView2_3, reinterpret_cast<void **>(&wv3))) &&
        wv3) {
      auto *sh = new TrySuspendHandler();
      wv3->TrySuspend(sh);
      sh->Release();
      wv3->Release();
    }
  }
  SetTimer(hwnd, kSuspendCloseTimerId, kSuspendCloseDelayMs, nullptr);
}

void teardown_webview2(HWND hwnd, bool keep_env_for_exit_event) {
  KillTimer(hwnd, kSuspendCloseTimerId);
  g_wv_suspended = false;
  if (g_webview) {
    g_webview->Release();
    g_webview = nullptr;
  }
  if (g_wv_controller) {
    g_wv_controller->Close();
    g_wv_controller->Release();
    g_wv_controller = nullptr;
  }
  if (keep_env_for_exit_event && g_wv_env && g_browser_exit_subscribed) {
    g_wv_closing = true;
  } else {
    KillTimer(hwnd, kRecreateFallbackTimerId);
    if (g_browser_exit_subscribed && g_wv_env) {
      ICoreWebView2Environment5 *env5 = nullptr;
      if (SUCCEEDED(g_wv_env->QueryInterface(
              IID_ICoreWebView2Environment5,
              reinterpret_cast<void **>(&env5))) &&
          env5) {
        env5->remove_BrowserProcessExited(g_browser_exit_token);
        env5->Release();
      }
      g_browser_exit_subscribed = false;
    }
    if (g_wv_env) {
      g_wv_env->Release();
      g_wv_env = nullptr;
    }
    g_wv_closing = false;
    g_recreate_after_exit = false;
  }
}

void enter_foreground_mode(HWND hwnd) {
  KillTimer(hwnd, kSuspendCloseTimerId);
  if (g_wv_controller) {
    g_wv_controller->put_IsVisible(TRUE);
    if (g_webview && g_wv_suspended) {
      ICoreWebView2_3 *wv3 = nullptr;
      if (SUCCEEDED(g_webview->QueryInterface(
              IID_ICoreWebView2_3, reinterpret_cast<void **>(&wv3))) &&
          wv3) {
        wv3->Resume();
        wv3->Release();
      }
      g_wv_suspended = false;
    }
    update_webview_bounds(hwnd);
  } else if (g_wv_closing) {
    g_recreate_after_exit = true;
    SetTimer(hwnd, kRecreateFallbackTimerId, kRecreateFallbackDelayMs, nullptr);
  } else if (!g_wv_creating) {
    init_webview2(hwnd);
  }
}

LRESULT CALLBACK wnd_proc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
  switch (msg) {
  case WM_NCCALCSIZE:
    // Ventana WS_OVERLAPPEDWINDOW sin barra blanca: respeta la barra de tareas
    // al maximizar (nunca se mete detrás de la taskbar) y conserva bordes
    // nativos.
    if (wp == TRUE) {
      if (g_fullscreen_mode)
        return 0;
      auto *params = reinterpret_cast<NCCALCSIZE_PARAMS *>(lp);
      if (IsZoomed(hwnd)) {
        const int frameX = GetSystemMetrics(SM_CXSIZEFRAME) +
                           GetSystemMetrics(SM_CXPADDEDBORDER);
        const int frameY = GetSystemMetrics(SM_CYSIZEFRAME) +
                           GetSystemMetrics(SM_CXPADDEDBORDER);
        params->rgrc[0].left += frameX;
        params->rgrc[0].right -= frameX;
        params->rgrc[0].top += frameY;
        params->rgrc[0].bottom -= frameY;
      }
      return 0;
    }
    break;

  case WM_NCHITTEST: {
    POINT pt{GET_X_LPARAM(lp), GET_Y_LPARAM(lp)};
    RECT rc{};
    GetWindowRect(hwnd, &rc);
    const int border = 8;
    bool left = pt.x < rc.left + border;
    bool right = pt.x >= rc.right - border;
    bool top = pt.y < rc.top + border;
    bool bottom = pt.y >= rc.bottom - border;
    if (!IsZoomed(hwnd) && !g_fullscreen_mode) {
      if (top && left)
        return HTTOPLEFT;
      if (top && right)
        return HTTOPRIGHT;
      if (bottom && left)
        return HTBOTTOMLEFT;
      if (bottom && right)
        return HTBOTTOMRIGHT;
      if (left)
        return HTLEFT;
      if (right)
        return HTRIGHT;
      if (top)
        return HTTOP;
      if (bottom)
        return HTBOTTOM;
    }
    return HTCLIENT;
  }

  case WM_GETMINMAXINFO: {
    auto *mmi = reinterpret_cast<MINMAXINFO *>(lp);
    if (g_compact_mode) {
      mmi->ptMinTrackSize.x = 340;
      mmi->ptMinTrackSize.y = 148;
    } else {
      mmi->ptMinTrackSize.x = 720;
      mmi->ptMinTrackSize.y = 480;
    }
    return 0;
  }

  case WM_SIZE:
    if (wp == SIZE_MINIMIZED) {
      enter_background_mode(hwnd);
    } else {
      enter_foreground_mode(hwnd);
      update_webview_bounds(hwnd);
    }
    return 0;

  case WM_SHOWWINDOW:
    if (wp == FALSE) {
      enter_background_mode(hwnd);
    } else if (!IsIconic(hwnd)) {
      enter_foreground_mode(hwnd);
    }
    return 0;

  case WM_HOTKEY:
    if (g_backend) {
      if (wp == kHotKeyPlayPause)
        g_backend->handle_media_key("toggle");
      else if (wp == kHotKeyNext)
        g_backend->handle_media_key("next");
      else if (wp == kHotKeyPrev)
        g_backend->handle_media_key("prev");
      else if (wp == kHotKeyStop)
        g_backend->handle_media_key("stop");
      else if (wp == kHotKeyVolUp)
        g_backend->handle_media_key("vol_up");
      else if (wp == kHotKeyVolDown)
        g_backend->handle_media_key("vol_down");
      else if (wp == kHotKeyCompact && g_webview) {
        g_webview->ExecuteScript(
            L"if(window.toggleCompactMode)window.toggleCompactMode();",
            nullptr);
      }
    }
    return 0;

  case WM_APPCOMMAND: {
    int cmd = GET_APPCOMMAND_LPARAM(lp);
    if (g_backend) {
      if (cmd == APPCOMMAND_MEDIA_PLAY_PAUSE || cmd == APPCOMMAND_MEDIA_PLAY ||
          cmd == APPCOMMAND_MEDIA_PAUSE)
        g_backend->handle_media_key("toggle");
      else if (cmd == APPCOMMAND_MEDIA_NEXTTRACK)
        g_backend->handle_media_key("next");
      else if (cmd == APPCOMMAND_MEDIA_PREVIOUSTRACK)
        g_backend->handle_media_key("prev");
      else if (cmd == APPCOMMAND_MEDIA_STOP)
        g_backend->handle_media_key("stop");
    }
    return TRUE;
  }

  case WM_COPYDATA: {
    auto *cds = reinterpret_cast<COPYDATASTRUCT *>(lp);
    if (cds && cds->dwData == kCopyDataOpen && cds->lpData && cds->cbData > 0 &&
        g_backend) {
      std::string fpath(static_cast<const char *>(cds->lpData), cds->cbData);
      while (!fpath.empty() && fpath.back() == '\0')
        fpath.pop_back();
      g_backend->open_external_file(fpath);
      ShowWindow(hwnd, SW_SHOW);
      ShowWindow(hwnd, SW_RESTORE);
      SetForegroundWindow(hwnd);
      return TRUE;
    }
    return FALSE;
  }

  case WM_APP_TRAY:
    if (lp == WM_LBUTTONDBLCLK || lp == WM_LBUTTONUP) {
      ShowWindow(hwnd, SW_SHOW);
      ShowWindow(hwnd, SW_RESTORE);
      SetForegroundWindow(hwnd);
    } else if (lp == WM_RBUTTONUP || lp == WM_CONTEXTMENU) {
      show_tray_menu(hwnd);
    }
    return 0;

  case WM_TIMER:
    if (wp == kTrayTimerId) {
      update_tray_tooltip();
    } else if (wp == kSuspendCloseTimerId) {
      KillTimer(hwnd, kSuspendCloseTimerId);
      if (IsIconic(hwnd) || !IsWindowVisible(hwnd)) {
        teardown_webview2(hwnd, true);
      }
    } else if (wp == kRecreateFallbackTimerId) {
      KillTimer(hwnd, kRecreateFallbackTimerId);
      g_wv_closing = false;
      if (g_wv_env) {
        g_wv_env->Release();
        g_wv_env = nullptr;
      }
      g_browser_exit_subscribed = false;
      if (g_recreate_after_exit) {
        g_recreate_after_exit = false;
        if (IsWindowVisible(hwnd) && !IsIconic(hwnd) && !g_wv_controller) {
          init_webview2(hwnd);
        }
      }
    }
    return 0;

  case WM_APP_MINIMIZE:
    ShowWindow(hwnd, SW_MINIMIZE);
    return 0;
  case WM_APP_MAXIMIZE:
    if (g_fullscreen_mode)
      set_fullscreen_mode(hwnd, false);
    else
      ShowWindow(hwnd, IsZoomed(hwnd) ? SW_RESTORE : SW_MAXIMIZE);
    return 0;
  case WM_APP_FULLSCREEN:
    set_fullscreen_mode(hwnd, (wp == 0) ? !g_fullscreen_mode : (lp != 0));
    return 0;
  case WM_APP_LAUNCH_INSTALLER: {
    auto *pi = reinterpret_cast<PendingInstaller *>(lp);
    if (pi) {
      int wlen = MultiByteToWideChar(CP_UTF8, 0, pi->path.c_str(), -1, nullptr, 0);
      std::wstring wpath(wlen > 0 ? wlen - 1 : 0, L'\0');
      if (wlen > 1) MultiByteToWideChar(CP_UTF8, 0, pi->path.c_str(), -1, &wpath[0], wlen);
      int alen = MultiByteToWideChar(CP_UTF8, 0, pi->args.c_str(), -1, nullptr, 0);
      std::wstring wargs(alen > 0 ? alen - 1 : 0, L'\0');
      if (alen > 1) MultiByteToWideChar(CP_UTF8, 0, pi->args.c_str(), -1, &wargs[0], alen);
      HINSTANCE res = ShellExecuteW(nullptr, L"open", wpath.c_str(),
                                    wargs.empty() ? nullptr : wargs.c_str(),
                                    nullptr, SW_SHOWNORMAL);
      pi->launched = reinterpret_cast<INT_PTR>(res) > 32;
      if (pi->launched) {
        PostMessageW(hwnd, WM_APP_CLOSE, 0, 0);
      }
    }
    return 0;
  }
  case WM_APP_CLOSE:
    PostMessageW(hwnd, WM_CLOSE, 0, 0);
    return 0;
  case WM_APP_DRAG:
    ReleaseCapture();
    SendMessageW(hwnd, WM_NCLBUTTONDOWN, HTCAPTION, 0);
    return 0;
  case WM_APP_PICK_DIR: {
    auto *out = reinterpret_cast<std::string *>(lp);
    if (out)
      *out = open_native_dialog(hwnd, true);
    return 0;
  }
  case WM_APP_PICK_FILE: {
    auto *out = reinterpret_cast<std::string *>(lp);
    if (out)
      *out = open_native_dialog(hwnd, false);
    return 0;
  }
  case WM_APP_SET_COMPACT: {
    bool enable = (wp != 0);
    if (enable && g_fullscreen_mode)
      set_fullscreen_mode(hwnd, false);
    if (enable && !g_compact_mode) {
      g_saved_was_maximized = (IsZoomed(hwnd) != FALSE);
      if (g_saved_was_maximized)
        ShowWindow(hwnd, SW_RESTORE);
      GetWindowRect(hwnd, &g_saved_normal_rect);
      g_compact_mode = true;
      RECT wa{};
      SystemParametersInfoW(SPI_GETWORKAREA, 0, &wa, 0);
      const int cw = 430;
      const int ch = 198;
      const int cx = wa.right - cw - 20;
      const int cy = wa.bottom - ch - 20;
      SetWindowPos(hwnd, HWND_TOPMOST, cx, cy, cw, ch, SWP_SHOWWINDOW);
    } else if (!enable && g_compact_mode) {
      g_compact_mode = false;
      const int nw =
          (g_saved_normal_rect.right > g_saved_normal_rect.left)
              ? (g_saved_normal_rect.right - g_saved_normal_rect.left)
              : 1340;
      const int nh =
          (g_saved_normal_rect.bottom > g_saved_normal_rect.top)
              ? (g_saved_normal_rect.bottom - g_saved_normal_rect.top)
              : 820;
      SetWindowPos(hwnd, HWND_NOTOPMOST, g_saved_normal_rect.left,
                   g_saved_normal_rect.top, nw, nh, SWP_SHOWWINDOW);
      if (g_saved_was_maximized)
        ShowWindow(hwnd, SW_MAXIMIZE);
    }
    update_webview_bounds(hwnd);
    return 0;
  }
  case WM_APP_SET_HOTKEYS:
    apply_global_hotkeys(hwnd);
    return 0;
  case WM_APP_SMTC_UPDATE: {
    PendingSmtc snap;
    {
      std::lock_guard<std::mutex> lk(g_smtc_mtx);
      snap = g_pending_smtc;
    }
    g_smtc.update_state(snap.is_playing, snap.is_paused, snap.title,
                        snap.artist, snap.album, snap.art_path);
    return 0;
  }

  case WM_DESTROY:
    KillTimer(hwnd, kTrayTimerId);
    KillTimer(hwnd, kSuspendCloseTimerId);
    KillTimer(hwnd, kRecreateFallbackTimerId);
    for (int id = 1; id <= 7; ++id)
      UnregisterHotKey(hwnd, id);
    g_smtc.shutdown();
    if (g_tray_added) {
      Shell_NotifyIconW(NIM_DELETE, &g_nid);
      g_tray_added = false;
    }
    teardown_webview2(hwnd, false);
    if (g_backend) {
      g_backend->stop();
      g_backend.reset();
    }
    PostQuitMessage(0);
    return 0;
  }
  return DefWindowProcW(hwnd, msg, wp, lp);
}

LONG WINAPI hifi_unhandled_exception_filter(EXCEPTION_POINTERS *ep) {
  DWORD code =
      (ep && ep->ExceptionRecord) ? ep->ExceptionRecord->ExceptionCode : 0;
  void *addr = (ep && ep->ExceptionRecord)
                   ? ep->ExceptionRecord->ExceptionAddress
                   : nullptr;
  char mod_name[MAX_PATH] = "unknown";
  uintptr_t offset = 0;
  if (addr) {
    HMODULE hm = nullptr;
    if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS |
                               GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                           reinterpret_cast<LPCSTR>(addr), &hm) &&
        hm) {
      GetModuleFileNameA(hm, mod_name, MAX_PATH);
      offset =
          reinterpret_cast<uintptr_t>(addr) - reinterpret_cast<uintptr_t>(hm);
    }
  }
  LOGE("FATAL CRASH: code=0x%08lX addr=%p mod=%s +0x%llX tid=%lu",
       static_cast<unsigned long>(code), addr, mod_name,
       static_cast<unsigned long long>(offset),
       static_cast<unsigned long>(GetCurrentThreadId()));
  return EXCEPTION_EXECUTE_HANDLER;
}

void hifi_terminate_handler() {
  try {
    if (auto eptr = std::current_exception()) {
      std::rethrow_exception(eptr);
    }
    LOGE("FATAL TERMINATE: std::terminate called without active exception "
         "(tid=%lu)",
         static_cast<unsigned long>(GetCurrentThreadId()));
  } catch (const std::exception &ex) {
    LOGE("FATAL UNHANDLED EXCEPTION: %s (tid=%lu)", ex.what(),
         static_cast<unsigned long>(GetCurrentThreadId()));
  } catch (...) {
    LOGE("FATAL UNHANDLED UNKNOWN EXCEPTION (tid=%lu)",
         static_cast<unsigned long>(GetCurrentThreadId()));
  }
  std::abort();
}

} // namespace

int WINAPI wWinMain(HINSTANCE hInst, HINSTANCE, PWSTR, int nCmdShow) {
  // Parsear argumento CLI (ej. doble clic en .flac / .dsf / .iso / .cue en
  // Explorador)
  std::string cli_open_file;
  int argc = 0;
  LPWSTR *argv = CommandLineToArgvW(GetCommandLineW(), &argc);
  if (argv) {
    if (argc >= 2 && argv[1] && argv[1][0] != L'-') {
      cli_open_file = wide_to_utf8(argv[1]);
    }
    LocalFree(argv);
  }

  // Registrar AppUserModelId para que Windows 11 SMTC muestre "HiFi DAC Player" e icono real
  SetCurrentProcessExplicitAppUserModelID(L"HiFiDACPlayer.Native");
  {
    wchar_t exe_path[MAX_PATH]{};
    GetModuleFileNameW(nullptr, exe_path, MAX_PATH);
    HKEY hkey = nullptr;
    if (RegCreateKeyExW(HKEY_CURRENT_USER, L"Software\\Classes\\AppUserModelId\\HiFiDACPlayer.Native",
                        0, nullptr, 0, KEY_WRITE, nullptr, &hkey, nullptr) == ERROR_SUCCESS) {
      const wchar_t* disp = L"KAIRO Player";
      RegSetValueExW(hkey, L"DisplayName", 0, REG_SZ, reinterpret_cast<const BYTE*>(disp), static_cast<DWORD>((wcslen(disp) + 1) * sizeof(wchar_t)));
      RegSetValueExW(hkey, L"IconUri", 0, REG_SZ, reinterpret_cast<const BYTE*>(exe_path), static_cast<DWORD>((wcslen(exe_path) + 1) * sizeof(wchar_t)));
      RegCloseKey(hkey);
    }
  }

  // Instancia única: si ya está abierta, enviar el archivo CLI y enfocarla
  if (HWND existing = FindWindowW(L"HiFiDACPlayerNativeWnd", nullptr)) {
    if (!cli_open_file.empty()) {
      COPYDATASTRUCT cds{};
      cds.dwData = kCopyDataOpen;
      cds.cbData = static_cast<DWORD>(cli_open_file.size() + 1);
      cds.lpData = const_cast<char *>(cli_open_file.c_str());
      SendMessageW(existing, WM_COPYDATA, 0, reinterpret_cast<LPARAM>(&cds));
    } else {
      ShowWindow(existing, SW_SHOW);
      ShowWindow(existing, SW_RESTORE);
      SetForegroundWindow(existing);
    }
    return 0;
  }

  hifi::log::init_file_logging();
  SetUnhandledExceptionFilter(hifi_unhandled_exception_filter);
  std::set_terminate(hifi_terminate_handler);
  LOGI("HiFiDACPlayerNative starting (log: %s)",
       hifi::log::log_file_path().c_str());

  // Per-Monitor DPI Awareness V2 (dinámico para máxima compatibilidad
  // MinGW/Win10/11)
  if (HMODULE u32 = GetModuleHandleW(L"user32.dll")) {
    using SetDpiCtxFn = BOOL(WINAPI *)(HANDLE);
    if (auto fn = reinterpret_cast<SetDpiCtxFn>(
            GetProcAddress(u32, "SetProcessDpiAwarenessContext"))) {
      fn(reinterpret_cast<HANDLE>(static_cast<intptr_t>(
          -4))); // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2
    } else {
      SetProcessDPIAware();
    }
  }
  CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);

  std::wstring exe_dir = get_exe_dir();
  std::string ui_dir = wide_to_utf8((fs::path(exe_dir) / L"ui").wstring());

  HICON app_icon = LoadIconW(hInst, MAKEINTRESOURCEW(101));
  WNDCLASSEXW wc{};
  wc.cbSize = sizeof(wc);
  wc.lpfnWndProc = wnd_proc;
  wc.hInstance = hInst;
  wc.hIcon = app_icon;
  wc.hIconSm = app_icon;
  wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
  wc.hbrBackground = CreateSolidBrush(RGB(13, 14, 17));
  wc.lpszClassName = L"HiFiDACPlayerNativeWnd";
  RegisterClassExW(&wc);

  int sw = GetSystemMetrics(SM_CXSCREEN);
  int sh = GetSystemMetrics(SM_CYSCREEN);
  int w = 1340;
  int h = 820;
  int x = (sw - w) / 2;
  int y = (sh - h) / 2;

  g_hwnd = CreateWindowExW(0, wc.lpszClassName, L"KAIRO Player",
                           WS_OVERLAPPEDWINDOW, x, y, w, h, nullptr, nullptr,
                           hInst, nullptr);
  if (!g_hwnd)
    return 1;

  // Modo oscuro + sombra y esquinas redondeadas nativas de Windows 11
  BOOL dark = TRUE;
  DwmSetWindowAttribute(g_hwnd, 20 /*DWMWA_USE_IMMERSIVE_DARK_MODE*/, &dark,
                        sizeof(dark));
  DWORD corner = 2 /*DWMWCP_ROUND*/;
  DwmSetWindowAttribute(g_hwnd, 33 /*DWMWA_WINDOW_CORNER_PREFERENCE*/, &corner,
                        sizeof(corner));
  MARGINS margins{0, 0, 1, 0};
  DwmExtendFrameIntoClientArea(g_hwnd, &margins);
  SetWindowPos(g_hwnd, nullptr, 0, 0, 0, 0,
               SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_FRAMECHANGED);

  hifi::native::WindowHooks hooks;
  hooks.on_minimize = []() { PostMessageW(g_hwnd, WM_APP_MINIMIZE, 0, 0); };
  hooks.on_toggle_maximize = []() {
    PostMessageW(g_hwnd, WM_APP_MAXIMIZE, 0, 0);
  };
  hooks.on_toggle_fullscreen = []() {
    PostMessageW(g_hwnd, WM_APP_FULLSCREEN, 0, 0);
  };
  hooks.on_close = []() { PostMessageW(g_hwnd, WM_APP_CLOSE, 0, 0); };
  hooks.on_start_drag = []() { PostMessageW(g_hwnd, WM_APP_DRAG, 0, 0); };
  hooks.on_set_compact = [](bool compact) {
    PostMessageW(g_hwnd, WM_APP_SET_COMPACT, compact ? 1 : 0, 0);
  };
  hooks.on_set_hotkeys =
      [](const std::unordered_map<std::string, std::string> &hk) {
        {
          std::lock_guard<std::mutex> lk(g_hk_mtx);
          g_pending_hotkeys = hk;
        }
        PostMessageW(g_hwnd, WM_APP_SET_HOTKEYS, 0, 0);
      };
  hooks.on_smtc_update = [](bool playing, bool paused, const std::string &t,
                            const std::string &a, const std::string &alb, const std::string &art) {
    {
      std::lock_guard<std::mutex> lk(g_smtc_mtx);
      g_pending_smtc = {playing, paused, t, a, alb, art};
    }
    PostMessageW(g_hwnd, WM_APP_SMTC_UPDATE, 0, 0);
  };
  hooks.on_pick_folder = []() {
    std::string res;
    SendMessageW(g_hwnd, WM_APP_PICK_DIR, 0, reinterpret_cast<LPARAM>(&res));
    return res;
  };
  hooks.on_pick_file = []() {
    std::string res;
    SendMessageW(g_hwnd, WM_APP_PICK_FILE, 0, reinterpret_cast<LPARAM>(&res));
    return res;
  };
  hooks.on_launch_installer = [](const std::string &path, const std::string &args) {
    PendingInstaller pi{path, args, false};
    SendMessageW(g_hwnd, WM_APP_LAUNCH_INSTALLER, 0, reinterpret_cast<LPARAM>(&pi));
    return pi.launched;
  };

  g_backend =
      std::make_unique<hifi::native::AppBackend>(ui_dir, std::move(hooks));
  if (!g_backend->start()) {
    MessageBoxW(g_hwnd,
                L"No se pudo iniciar el servidor local en el puerto 47821 (¿ya "
                L"está abierta la app?).",
                L"KAIRO", MB_ICONWARNING);
  }

  g_smtc.init(g_hwnd, [](const std::string &act) {
    if (g_backend)
      g_backend->handle_media_key(act);
  });

  // Registrar icono en la bandeja del sistema (System Tray)
  g_nid.cbSize = sizeof(g_nid);
  g_nid.hWnd = g_hwnd;
  g_nid.uID = 1;
  g_nid.uFlags = NIF_ICON | NIF_MESSAGE | NIF_TIP;
  g_nid.uCallbackMessage = WM_APP_TRAY;
  g_nid.hIcon = app_icon ? app_icon : LoadIconW(nullptr, IDI_APPLICATION);
  wcsncpy(g_nid.szTip, L"KAIRO Player — Reference Bit-Perfect Audio", 127);
  g_tray_added = (Shell_NotifyIconW(NIM_ADD, &g_nid) != FALSE);
  SetTimer(g_hwnd, kTrayTimerId, 3000, nullptr);

  if (!cli_open_file.empty()) {
    g_backend->open_external_file(cli_open_file);
  }

  ShowWindow(g_hwnd, nCmdShow);
  UpdateWindow(g_hwnd);
  init_webview2(g_hwnd);

  MSG msg{};
  while (GetMessageW(&msg, nullptr, 0, 0)) {
    TranslateMessage(&msg);
    DispatchMessageW(&msg);
  }

  CoUninitialize();
  return 0;
}
