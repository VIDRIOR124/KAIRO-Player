#pragma once
// ═══════════════════════════════════════════════════════════════════════
// logging.h — Macros de logging para Android NDK + Ring Buffer diagnóstico
// ═══════════════════════════════════════════════════════════════════════

#include <android/log.h>
#include <string>

#define HIFI_TAG "HiFiNative"

namespace hifi::log {

/** Escribe a Android logcat Y al buffer circular en memoria para diagnóstico en UI. */
void write_log(int prio, const char* fmt, ...) __attribute__((format(printf, 2, 3)));

/** Devuelve todo el historial reciente de logs nativos como texto plano. */
std::string dump_recent_logs();

/** Limpia el buffer de logs en memoria. */
void clear_logs();

} // namespace hifi::log

#define LOGI(...) ::hifi::log::write_log(ANDROID_LOG_INFO,    __VA_ARGS__)
#define LOGD(...) ::hifi::log::write_log(ANDROID_LOG_DEBUG,   __VA_ARGS__)
#define LOGW(...) ::hifi::log::write_log(ANDROID_LOG_WARN,    __VA_ARGS__)
#define LOGE(...) ::hifi::log::write_log(ANDROID_LOG_ERROR,   __VA_ARGS__)
#define LOGV(...) ::hifi::log::write_log(ANDROID_LOG_VERBOSE, __VA_ARGS__)

#if HIFI_DEBUG
    #define LOG_TRACE(...) __android_log_print(ANDROID_LOG_VERBOSE, HIFI_TAG, __VA_ARGS__)
#else
    #define LOG_TRACE(...) ((void)0)
#endif
