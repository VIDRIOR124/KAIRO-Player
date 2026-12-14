// ═══════════════════════════════════════════════════════════════════════
// logging.cpp — Buffer circular de diagnóstico en memoria + logcat
// ═══════════════════════════════════════════════════════════════════════

#include "logging.h"

#include <chrono>
#include <cstdarg>
#include <cstdio>
#include <deque>
#include <mutex>
#include <sstream>

namespace hifi::log {

namespace {

constexpr size_t kMaxLogLines = 250;

std::mutex g_log_mutex;
std::deque<std::string> g_log_lines;
const auto g_start_time = std::chrono::steady_clock::now();

char prio_char(int prio) noexcept {
    switch (prio) {
        case ANDROID_LOG_ERROR:   return 'E';
        case ANDROID_LOG_WARN:    return 'W';
        case ANDROID_LOG_INFO:    return 'I';
        case ANDROID_LOG_DEBUG:   return 'D';
        case ANDROID_LOG_VERBOSE: return 'V';
        default:                  return '?';
    }
}

} // anonymous namespace

void write_log(int prio, const char* fmt, ...) {
    char msg_buf[1024];

    va_list args;
    va_start(args, fmt);
    std::vsnprintf(msg_buf, sizeof(msg_buf), fmt, args);
    va_end(args);

    // 1. Enviar a Android logcat
    __android_log_print(prio, HIFI_TAG, "%s", msg_buf);

    // 2. Guardar en buffer circular para diagnóstico copiable desde la UI
    const auto elapsed_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - g_start_time).count();

    char line_buf[1120];
    std::snprintf(
        line_buf, sizeof(line_buf),
        "[+%lld.%03llds][C++/%c] %s",
        static_cast<long long>(elapsed_ms / 1000),
        static_cast<long long>(elapsed_ms % 1000),
        prio_char(prio),
        msg_buf
    );

    std::lock_guard<std::mutex> lock(g_log_mutex);
    g_log_lines.emplace_back(line_buf);
    while (g_log_lines.size() > kMaxLogLines) {
        g_log_lines.pop_front();
    }
}

std::string dump_recent_logs() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    std::ostringstream ss;
    for (const auto& line : g_log_lines) {
        ss << line << '\n';
    }
    return ss.str();
}

void clear_logs() {
    std::lock_guard<std::mutex> lock(g_log_mutex);
    g_log_lines.clear();
}

} // namespace hifi::log
