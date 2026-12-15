#pragma once
// ═══════════════════════════════════════════════════════════════════════
// logging.h — Reemplazo de logging Android para Windows Desktop Native DLL
// ═══════════════════════════════════════════════════════════════════════

#include <string>

#ifndef ANDROID_LOG_VERBOSE
#define ANDROID_LOG_VERBOSE 2
#define ANDROID_LOG_DEBUG   3
#define ANDROID_LOG_INFO    4
#define ANDROID_LOG_WARN    5
#define ANDROID_LOG_ERROR   6
#endif

namespace hifi::log {

void init_file_logging();
std::string log_file_path();
void set_crash_context(const std::string& ctx);
void write_log(int prio, const char* fmt, ...) __attribute__((format(printf, 2, 3)));
std::string dump_recent_logs();
void clear_logs();

} // namespace hifi::log

#define LOGI(...) ::hifi::log::write_log(ANDROID_LOG_INFO,    __VA_ARGS__)
#define LOGD(...) ::hifi::log::write_log(ANDROID_LOG_DEBUG,   __VA_ARGS__)
#define LOGW(...) ::hifi::log::write_log(ANDROID_LOG_WARN,    __VA_ARGS__)
#define LOGE(...) ::hifi::log::write_log(ANDROID_LOG_ERROR,   __VA_ARGS__)
#define LOGV(...) ::hifi::log::write_log(ANDROID_LOG_VERBOSE, __VA_ARGS__)
#define LOG_TRACE(...) ((void)0)
