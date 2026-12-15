// ═══════════════════════════════════════════════════════════════════════
// desktop_logging.cpp — Ring buffer diagnóstico + archivo persistente hifi.log
// ═══════════════════════════════════════════════════════════════════════

#include "logging.h"
#include "win_posix_compat.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#endif

#include <chrono>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <ctime>
#include <deque>
#include <filesystem>
#include <mutex>
#include <sstream>

namespace hifi::log {

namespace {
std::mutex g_log_mutex;
std::deque<std::string> g_log_lines;
constexpr size_t kMaxLogLines = 500;
FILE* g_log_fp = nullptr;
std::string g_log_path;
std::string g_crash_ctx;

const char* prio_tag(int prio) {
    switch (prio) {
        case ANDROID_LOG_ERROR:   return "E";
        case ANDROID_LOG_WARN:    return "W";
        case ANDROID_LOG_INFO:    return "I";
        case ANDROID_LOG_DEBUG:   return "D";
        default:                  return "V";
    }
}

void ensure_log_file_locked() {
    if (g_log_fp) return;
#ifdef _WIN32
    wchar_t appdata[MAX_PATH]{};
    DWORD n = GetEnvironmentVariableW(L"LOCALAPPDATA", appdata, MAX_PATH);
    std::filesystem::path dir = (n > 0 && n < MAX_PATH)
        ? (std::filesystem::path(appdata) / L"HiFiDACPlayer")
        : std::filesystem::temp_directory_path();
#else
    const char* xdg = std::getenv("XDG_DATA_HOME");
    const char* home = std::getenv("HOME");
    std::filesystem::path dir = (xdg && xdg[0])
        ? (std::filesystem::path(xdg) / "KAIROPlayer")
        : ((home && home[0]) ? (std::filesystem::path(home) / ".local/share/KAIROPlayer")
                             : (std::filesystem::temp_directory_path() / "KAIROPlayer"));
#endif
    std::error_code ec;
    std::filesystem::create_directories(dir, ec);

    std::filesystem::path logp = dir / "hifi.log";
    if (std::filesystem::exists(logp, ec) && std::filesystem::file_size(logp, ec) > 2 * 1024 * 1024) {
        std::filesystem::path prev = dir / "hifi.prev.log";
        std::filesystem::remove(prev, ec);
        std::filesystem::rename(logp, prev, ec);
    }
#ifdef _WIN32
    g_log_fp = _wfopen(logp.c_str(), L"a");
#else
    g_log_fp = std::fopen(logp.c_str(), "a");
#endif
    g_log_path = logp.string();
    if (g_log_fp) {
        std::time_t now = std::time(nullptr);
        std::tm tmv{};
        hifi_localtime(&now, &tmv);
        char tbuf[64]{};
        std::strftime(tbuf, sizeof(tbuf), "%Y-%m-%d %H:%M:%S", &tmv);
        std::fprintf(g_log_fp, "\n=== KAIROPlayer session %s ===\n", tbuf);
        std::fflush(g_log_fp);
    }
}
} // namespace

void init_file_logging() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    ensure_log_file_locked();
}

std::string log_file_path() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    ensure_log_file_locked();
    return g_log_path;
}

void set_crash_context(const std::string& ctx) {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    g_crash_ctx = ctx;
}

void write_log(int prio, const char* fmt, ...) {
    char buf[1024];
    va_list args;
    va_start(args, fmt);
    std::vsnprintf(buf, sizeof(buf), fmt, args);
    va_end(args);

    std::time_t now_t = std::time(nullptr);
    std::tm tmv{};
    hifi_localtime(&now_t, &tmv);
    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::system_clock::now().time_since_epoch()).count() % 1000;

    char line[1150];
    std::snprintf(line, sizeof(line), "[%02d:%02d:%02d.%03lld][%s] %s",
                  tmv.tm_hour, tmv.tm_min, tmv.tm_sec,
                  static_cast<long long>(ms), prio_tag(prio), buf);

    std::lock_guard<std::mutex> lock(g_log_mutex);
    ensure_log_file_locked();
    if (g_log_lines.size() >= kMaxLogLines) {
        g_log_lines.pop_front();
    }
    g_log_lines.emplace_back(line);

    if (g_log_fp) {
        std::fprintf(g_log_fp, "%s\n", line);
        std::fflush(g_log_fp);
    }

    if (prio >= ANDROID_LOG_WARN) {
        std::fprintf(stderr, "HiFiNative %s\n", line);
        std::fflush(stderr);
    }
}

std::string dump_recent_logs() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    std::ostringstream oss;
    for (const auto& s : g_log_lines) {
        oss << s << '\n';
    }
    return oss.str();
}

void clear_logs() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    g_log_lines.clear();
}

} // namespace hifi::log
