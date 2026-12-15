// ═══════════════════════════════════════════════════════════════════════
// main_linux.cpp — Host Nativo GTK3 + WebKit2GTK para KAIRO Player (Linux)
//                  Incluye soporte --headless para CI / Raspberry Pi / server
// ═══════════════════════════════════════════════════════════════════════

#include "app_backend.h"
#include "logging.h"

#include <curl/curl.h>
#include <gtk/gtk.h>
#include <webkit2/webkit2.h>

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <csignal>
#include <cstring>
#include <filesystem>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unistd.h>

namespace fs = std::filesystem;

namespace {

std::atomic<bool> g_quit_flag{false};
GtkWidget*        g_window      = nullptr;
WebKitWebView*    g_webview     = nullptr;
bool              g_compact     = false;
bool              g_maximized   = false;
int               g_saved_w     = 1340;
int               g_saved_h     = 860;
int               g_saved_x     = 0;
int               g_saved_y     = 0;
bool              g_has_pos     = false;

void on_sig(int) {
    g_quit_flag.store(true, std::memory_order_release);
}

std::string get_exe_dir() {
    char buf[4096]{};
    ssize_t n = ::readlink("/proc/self/exe", buf, sizeof(buf) - 1);
    if (n > 0) {
        buf[n] = '\0';
        return fs::path(buf).parent_path().string();
    }
    return ".";
}

std::string resolve_ui_dir() {
    std::string exe_dir = get_exe_dir();
    for (const auto& cand : {
             fs::path(exe_dir) / "ui",
             fs::current_path() / "ui",
             fs::path(exe_dir) / ".." / "windows" / "ui",
             fs::path(exe_dir) / ".." / ".." / "windows" / "ui"}) {
        std::error_code ec;
        if (fs::exists(cand / "index.html", ec)) {
            return fs::weakly_canonical(cand, ec).string();
        }
    }
    return (fs::path(exe_dir) / "ui").string();
}

template <typename Fn>
void run_on_gtk_async(Fn&& fn) {
    auto* ptr = new std::decay_t<Fn>(std::forward<Fn>(fn));
    g_idle_add(
        +[](gpointer data) -> gboolean {
            auto* f = static_cast<std::decay_t<Fn>*>(data);
            (*f)();
            delete f;
            return G_SOURCE_REMOVE;
        },
        ptr);
}

template <typename Fn>
auto run_on_gtk_sync(Fn&& fn) -> decltype(fn()) {
    using Ret = decltype(fn());
    struct State {
        explicit State(Fn&& f) : func(std::forward<Fn>(f)) {}
        std::mutex m;
        std::condition_variable cv;
        bool done = false;
        Ret result{};
        std::decay_t<Fn> func;
    };
    auto st = std::make_shared<State>(std::forward<Fn>(fn));
    auto* holder = new std::shared_ptr<State>(st);
    g_idle_add(
        +[](gpointer data) -> gboolean {
            auto* h = static_cast<std::shared_ptr<State>*>(data);
            (*h)->result = (*h)->func();
            {
                std::lock_guard<std::mutex> lk((*h)->m);
                (*h)->done = true;
            }
            (*h)->cv.notify_one();
            delete h;
            return G_SOURCE_REMOVE;
        },
        holder);
    std::unique_lock<std::mutex> lk(st->m);
    st->cv.wait(lk, [&]() { return st->done; });
    return st->result;
}

std::string open_file_dialog_gtk(bool folder) {
    if (!g_window) return {};
    return run_on_gtk_sync([folder]() -> std::string {
        GtkWidget* dlg = gtk_file_chooser_dialog_new(
            folder ? "Seleccionar carpeta de música" : "Abrir archivo Hi-Fi",
            GTK_WINDOW(g_window),
            folder ? GTK_FILE_CHOOSER_ACTION_SELECT_FOLDER : GTK_FILE_CHOOSER_ACTION_OPEN,
            "_Cancelar", GTK_RESPONSE_CANCEL,
            "_Abrir", GTK_RESPONSE_ACCEPT,
            nullptr);

        if (!folder) {
            GtkFileFilter* flt = gtk_file_filter_new();
            gtk_file_filter_set_name(flt, "Audio Hi-Fi (FLAC, DSF, DFF, ISO, WAV, CUE, MP3, M4A, OGG)");
            for (const char* pat : {"*.flac", "*.dsf", "*.dff", "*.iso", "*.wav", "*.cue", "*.mp3", "*.m4a", "*.aac", "*.ogg", "*.opus"}) {
                gtk_file_filter_add_pattern(flt, pat);
            }
            gtk_file_chooser_add_filter(GTK_FILE_CHOOSER(dlg), flt);
        }

        std::string res;
        if (gtk_dialog_run(GTK_DIALOG(dlg)) == GTK_RESPONSE_ACCEPT) {
            char* fn = gtk_file_chooser_get_filename(GTK_FILE_CHOOSER(dlg));
            if (fn) {
                res = fn;
                g_free(fn);
            }
        }
        gtk_widget_destroy(dlg);
        return res;
    });
}

struct CurlInitGuard {
    CurlInitGuard() { curl_global_init(CURL_GLOBAL_DEFAULT); }
    ~CurlInitGuard() { curl_global_cleanup(); }
};

} // namespace

int main(int argc, char** argv) {
    CurlInitGuard curl_guard;
    ::signal(SIGPIPE, SIG_IGN);
    ::signal(SIGINT, on_sig);
    ::signal(SIGTERM, on_sig);

    bool headless = false;
    std::string initial_file;
    for (int i = 1; i < argc; ++i) {
        if (std::strcmp(argv[i], "--headless") == 0) {
            headless = true;
        } else if (argv[i][0] != '-' && initial_file.empty()) {
            initial_file = argv[i];
        }
    }

    hifi::log::init_file_logging();
    std::string ui_dir = resolve_ui_dir();
    LOGI("KAIRO Player Linux starting (ui=%s, headless=%s)", ui_dir.c_str(), headless ? "true" : "false");

    hifi::native::WindowHooks hooks{};
    if (!headless) {
        hooks.on_minimize = []() {
            run_on_gtk_async([]() {
                if (g_window) gtk_window_iconify(GTK_WINDOW(g_window));
            });
        };
        hooks.on_toggle_maximize = []() {
            run_on_gtk_async([]() {
                if (!g_window || g_compact) return;
                if (g_maximized) {
                    gtk_window_unmaximize(GTK_WINDOW(g_window));
                    g_maximized = false;
                } else {
                    gtk_window_maximize(GTK_WINDOW(g_window));
                    g_maximized = true;
                }
            });
        };
        hooks.on_close = []() {
            run_on_gtk_async([]() { gtk_main_quit(); });
        };
        hooks.on_start_drag = []() {
            run_on_gtk_async([]() {
                if (!g_window) return;
                GdkDisplay* disp = gdk_display_get_default();
                GdkSeat* seat = disp ? gdk_display_get_default_seat(disp) : nullptr;
                GdkDevice* ptr = seat ? gdk_seat_get_pointer(seat) : nullptr;
                if (ptr) {
                    gint rx = 0, ry = 0;
                    gdk_device_get_position(ptr, nullptr, &rx, &ry);
                    gtk_window_begin_move_drag(GTK_WINDOW(g_window), 1, rx, ry, GDK_CURRENT_TIME);
                }
            });
        };
        hooks.on_set_compact = [](bool enable) {
            run_on_gtk_async([enable]() {
                if (!g_window) return;
                if (enable && !g_compact) {
                    if (g_maximized) gtk_window_unmaximize(GTK_WINDOW(g_window));
                    gtk_window_get_size(GTK_WINDOW(g_window), &g_saved_w, &g_saved_h);
                    gtk_window_get_position(GTK_WINDOW(g_window), &g_saved_x, &g_saved_y);
                    g_has_pos = true;
                    g_compact = true;
                    gtk_window_set_keep_above(GTK_WINDOW(g_window), TRUE);
                    gtk_window_resize(GTK_WINDOW(g_window), 430, 198);
                } else if (!enable && g_compact) {
                    g_compact = false;
                    gtk_window_set_keep_above(GTK_WINDOW(g_window), FALSE);
                    gtk_window_resize(GTK_WINDOW(g_window), g_saved_w > 430 ? g_saved_w : 1340,
                                      g_saved_h > 300 ? g_saved_h : 860);
                    if (g_has_pos) gtk_window_move(GTK_WINDOW(g_window), g_saved_x, g_saved_y);
                }
            });
        };
        hooks.on_pick_folder = []() { return open_file_dialog_gtk(true); };
        hooks.on_pick_file   = []() { return open_file_dialog_gtk(false); };
    }

    hifi::native::AppBackend backend(ui_dir, hooks);
    if (!backend.start()) {
        LOGE("Failed to start HTTP/Audio backend on port %d", hifi::native::AppBackend::kHttpPort);
        return 1;
    }

    if (!initial_file.empty()) {
        std::thread([&backend, initial_file]() {
            std::this_thread::sleep_for(std::chrono::milliseconds(350));
            backend.open_external_file(initial_file);
        }).detach();
    }

    if (headless) {
        LOGI("Headless mode listening on http://127.0.0.1:%d/", hifi::native::AppBackend::kHttpPort);
        while (!g_quit_flag.load(std::memory_order_acquire)) {
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
        }
        backend.stop();
        return 0;
    }

    gtk_init(&argc, &argv);

    GtkCssProvider* css = gtk_css_provider_new();
    gtk_css_provider_load_from_data(css, "window { background-color: #0d0e11; }", -1, nullptr);
    gtk_style_context_add_provider_for_screen(
        gdk_screen_get_default(), GTK_STYLE_PROVIDER(css), GTK_STYLE_PROVIDER_PRIORITY_APPLICATION);
    g_object_unref(css);

    g_window = gtk_window_new(GTK_WINDOW_TOPLEVEL);
    gtk_window_set_title(GTK_WINDOW(g_window), "KAIRO Player");
    gtk_window_set_default_size(GTK_WINDOW(g_window), 1340, 860);
    gtk_window_set_position(GTK_WINDOW(g_window), GTK_WIN_POS_CENTER);
    gtk_window_set_decorated(GTK_WINDOW(g_window), FALSE);
    g_signal_connect(g_window, "destroy", G_CALLBACK(gtk_main_quit), nullptr);

    g_webview = WEBKIT_WEB_VIEW(webkit_web_view_new());
    GdkRGBA bg{0.051, 0.055, 0.067, 1.0};
    webkit_web_view_set_background_color(g_webview, &bg);
    WebKitSettings* ws = webkit_web_view_get_settings(g_webview);
    webkit_settings_set_enable_developer_extras(ws, FALSE);

    std::string url = "http://127.0.0.1:" + std::to_string(hifi::native::AppBackend::kHttpPort) + "/";
    webkit_web_view_load_uri(g_webview, url.c_str());

    gtk_container_add(GTK_CONTAINER(g_window), GTK_WIDGET(g_webview));
    gtk_widget_show_all(g_window);

    gtk_main();
    backend.stop();
    return 0;
}
