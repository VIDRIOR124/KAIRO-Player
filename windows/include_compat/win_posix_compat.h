#pragma once
// ═══════════════════════════════════════════════════════════════════════
// win_posix_compat.h — Compatibilidad multiplataforma Windows / POSIX (Linux)
// ═══════════════════════════════════════════════════════════════════════

#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <ctime>
#include <filesystem>
#include <string>
#include <thread>

#ifdef _WIN32

#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <io.h>
#include <fcntl.h>
#include <cerrno>
#include <sys/types.h>

// Asegurar pread 64-bit atómico (soporta SACD ISO > 4 GB sin mover cursor CRT)
static inline ssize_t pread(int fd, void* buf, size_t count, int64_t offset) {
    if (fd < 0 || buf == nullptr) {
        errno = EBADF;
        return -1;
    }
    if (count == 0) return 0;

    intptr_t osf = _get_osfhandle(fd);
    if (osf == -1) {
        errno = EBADF;
        return -1;
    }
    HANDLE h = reinterpret_cast<HANDLE>(osf);

    OVERLAPPED ov{};
    ov.Offset     = static_cast<DWORD>(static_cast<uint64_t>(offset) & 0xFFFFFFFFULL);
    ov.OffsetHigh = static_cast<DWORD>((static_cast<uint64_t>(offset) >> 32) & 0xFFFFFFFFULL);

    DWORD to_read = (count > 0x7FFFFFFFU) ? 0x7FFFFFFFU : static_cast<DWORD>(count);
    DWORD bytes_read = 0;
    if (!ReadFile(h, buf, to_read, &bytes_read, &ov)) {
        DWORD err = GetLastError();
        if (err == ERROR_HANDLE_EOF) {
            return 0;
        }
        errno = EIO;
        return -1;
    }
    return static_cast<ssize_t>(bytes_read);
}

static inline std::wstring hifi_utf8_to_wide(const std::string& s) {
    if (s.empty()) return {};
    int len = MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, nullptr, 0);
    if (len <= 1) return {};
    std::wstring out(static_cast<size_t>(len - 1), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.c_str(), -1, out.data(), len);
    return out;
}

static inline std::string hifi_wide_to_utf8(const std::wstring& w) {
    if (w.empty()) return {};
    int len = WideCharToMultiByte(CP_UTF8, 0, w.c_str(), -1, nullptr, 0, nullptr, nullptr);
    if (len <= 1) return {};
    std::string out(static_cast<size_t>(len - 1), '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.c_str(), -1, out.data(), len, nullptr, nullptr);
    return out;
}

static inline std::filesystem::path hifi_fs_path(const std::string& utf8) {
    return std::filesystem::path(hifi_utf8_to_wide(utf8));
}

static inline std::string hifi_path_to_utf8(const std::filesystem::path& p) {
    return hifi_wide_to_utf8(p.wstring());
}

static inline FILE* hifi_fopen_utf8(const std::string& utf8, const char* mode) {
    return _wfopen(hifi_utf8_to_wide(utf8).c_str(), hifi_utf8_to_wide(mode ? mode : "rb").c_str());
}

static inline int hifi_open_rdonly_utf8(const std::string& utf8) {
    return _wopen(hifi_utf8_to_wide(utf8).c_str(), _O_RDONLY | _O_BINARY);
}

static inline int hifi_close_fd(int fd) {
    return _close(fd);
}

static inline uint64_t hifi_get_pid() {
    return static_cast<uint64_t>(GetCurrentProcessId());
}

static inline void hifi_localtime(const std::time_t* t, std::tm* out) {
    localtime_s(out, t);
}

#else // POSIX / Linux

#include <unistd.h>
#include <fcntl.h>
#include <sys/types.h>

#ifndef _fseeki64
#define _fseeki64 fseeko
#endif
#ifndef _ftelli64
#define _ftelli64 ftello
#endif
#ifndef _O_RDONLY
#define _O_RDONLY O_RDONLY
#endif
#ifndef _O_BINARY
#define _O_BINARY 0
#endif

static inline std::filesystem::path hifi_fs_path(const std::string& utf8) {
    return std::filesystem::path(utf8);
}

static inline std::string hifi_path_to_utf8(const std::filesystem::path& p) {
    return p.string();
}

static inline FILE* hifi_fopen_utf8(const std::string& utf8, const char* mode) {
    return std::fopen(utf8.c_str(), mode ? mode : "rb");
}

static inline int hifi_open_rdonly_utf8(const std::string& utf8) {
    return ::open(utf8.c_str(), O_RDONLY);
}

static inline int hifi_close_fd(int fd) {
    return ::close(fd);
}

static inline uint64_t hifi_get_pid() {
    return static_cast<uint64_t>(::getpid());
}

static inline void hifi_localtime(const std::time_t* t, std::tm* out) {
    localtime_r(t, out);
}

#endif // _WIN32

static inline void hifi_sleep_ms(uint32_t ms) {
    std::this_thread::sleep_for(std::chrono::milliseconds(ms));
}
