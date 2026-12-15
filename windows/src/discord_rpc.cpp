// ═══════════════════════════════════════════════════════════════════════
// discord_rpc.cpp — Discord Rich Presence multiplataforma:
//                   Win32 Named Pipe / Linux POSIX Unix Domain Socket
// ═══════════════════════════════════════════════════════════════════════

#include "discord_rpc.h"
#include "win_posix_compat.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#else
#include <poll.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>
#endif

#include <chrono>
#include <cstdlib>
#include <cstring>
#include <nlohmann/json.hpp>

using json = nlohmann::json;

namespace hifi::native {

namespace {
int64_t now_unix_sec() {
    return std::chrono::duration_cast<std::chrono::seconds>(
               std::chrono::system_clock::now().time_since_epoch()).count();
}

int get_pid_compat() {
#ifdef _WIN32
    return static_cast<int>(GetCurrentProcessId());
#else
    return static_cast<int>(::getpid());
#endif
}
} // namespace

DiscordRpcClient::DiscordRpcClient() = default;
DiscordRpcClient::~DiscordRpcClient() { stop(); }

void DiscordRpcClient::start(const std::string& client_id, bool enabled) {
    {
        std::lock_guard<std::mutex> lk(mutex_);
        if (!client_id.empty()) client_id_ = client_id;
    }
    enabled_.store(enabled, std::memory_order_release);
    if (running_.exchange(true)) return;
    worker_ = std::thread(&DiscordRpcClient::worker_loop, this);
}

void DiscordRpcClient::stop() {
    running_.store(false, std::memory_order_release);
    if (worker_.joinable()) worker_.join();
    close_pipe();
}

void DiscordRpcClient::set_config(const std::string& client_id, bool enabled) {
    bool cid_changed = false;
    {
        std::lock_guard<std::mutex> lk(mutex_);
        if (!client_id.empty() && client_id != client_id_) {
            client_id_ = client_id;
            cid_changed = true;
        }
    }
    enabled_.store(enabled, std::memory_order_release);
    if (!enabled || cid_changed) close_pipe();
    dirty_.store(true, std::memory_order_release);
}

std::string DiscordRpcClient::client_id() const {
    std::lock_guard<std::mutex> lk(mutex_);
    return client_id_;
}

void DiscordRpcClient::update_presence(const DiscordPresenceData& data) {
    {
        std::lock_guard<std::mutex> lk(mutex_);
        pending_ = data;
    }
    dirty_.store(true, std::memory_order_release);
}

void DiscordRpcClient::close_pipe() {
#ifdef _WIN32
    if (pipe_handle_ && pipe_handle_ != INVALID_HANDLE_VALUE) {
        CloseHandle(static_cast<HANDLE>(pipe_handle_));
    }
#else
    if (pipe_handle_ != nullptr) {
        int fd = static_cast<int>(reinterpret_cast<intptr_t>(pipe_handle_)) - 1;
        if (fd >= 0) ::close(fd);
    }
#endif
    pipe_handle_ = nullptr;
    connected_.store(false, std::memory_order_release);
}

bool DiscordRpcClient::send_frame(uint32_t opcode, const std::string& payload) {
#ifdef _WIN32
    if (!pipe_handle_ || pipe_handle_ == INVALID_HANDLE_VALUE) return false;
    uint32_t hdr[2] = {opcode, static_cast<uint32_t>(payload.size())};
    DWORD written = 0;
    if (!WriteFile(static_cast<HANDLE>(pipe_handle_), hdr, sizeof(hdr), &written, nullptr) || written != sizeof(hdr)) {
        close_pipe();
        return false;
    }
    if (!payload.empty()) {
        if (!WriteFile(static_cast<HANDLE>(pipe_handle_), payload.data(), static_cast<DWORD>(payload.size()), &written, nullptr) ||
            written != payload.size())
        {
            close_pipe();
            return false;
        }
    }
    return true;
#else
    if (!pipe_handle_) return false;
    int fd = static_cast<int>(reinterpret_cast<intptr_t>(pipe_handle_)) - 1;
    if (fd < 0) return false;
    uint32_t hdr[2] = {opcode, static_cast<uint32_t>(payload.size())};
    if (::send(fd, hdr, sizeof(hdr), MSG_NOSIGNAL) != static_cast<ssize_t>(sizeof(hdr))) {
        close_pipe();
        return false;
    }
    if (!payload.empty()) {
        ssize_t sent = ::send(fd, payload.data(), payload.size(), MSG_NOSIGNAL);
        if (sent != static_cast<ssize_t>(payload.size())) {
            close_pipe();
            return false;
        }
    }
    return true;
#endif
}

bool DiscordRpcClient::drain_response() {
#ifdef _WIN32
    if (!pipe_handle_ || pipe_handle_ == INVALID_HANDLE_VALUE) return false;
    DWORD avail = 0;
    if (!PeekNamedPipe(static_cast<HANDLE>(pipe_handle_), nullptr, 0, nullptr, &avail, nullptr)) {
        close_pipe();
        return false;
    }
    if (avail >= 8) {
        uint32_t hdr[2]{};
        DWORD rd = 0;
        if (ReadFile(static_cast<HANDLE>(pipe_handle_), hdr, 8, &rd, nullptr) && rd == 8 && hdr[1] < 65536) {
            std::string tmp(hdr[1], '\0');
            if (hdr[1] > 0) ReadFile(static_cast<HANDLE>(pipe_handle_), tmp.data(), hdr[1], &rd, nullptr);
        }
    }
    return true;
#else
    if (!pipe_handle_) return false;
    int fd = static_cast<int>(reinterpret_cast<intptr_t>(pipe_handle_)) - 1;
    if (fd < 0) return false;
    struct pollfd pfd{fd, POLLIN, 0};
    int pr = ::poll(&pfd, 1, 0);
    if (pr > 0) {
        if (pfd.revents & (POLLERR | POLLHUP)) {
            close_pipe();
            return false;
        }
        if (pfd.revents & POLLIN) {
            uint32_t hdr[2]{};
            ssize_t rd = ::recv(fd, hdr, sizeof(hdr), 0);
            if (rd <= 0) {
                close_pipe();
                return false;
            }
            if (rd == 8 && hdr[1] > 0 && hdr[1] < 65536) {
                std::string tmp(hdr[1], '\0');
                ::recv(fd, tmp.data(), hdr[1], 0);
            }
        }
    }
    return true;
#endif
}

bool DiscordRpcClient::try_connect() {
    if (pipe_handle_) return true;
    std::string cid;
    { std::lock_guard<std::mutex> lk(mutex_); cid = client_id_; }
    if (cid.empty()) return false;

#ifdef _WIN32
    for (int i = 0; i < 10; ++i) {
        std::string pname = "\\\\.\\pipe\\discord-ipc-" + std::to_string(i);
        HANDLE h = CreateFileA(pname.c_str(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, OPEN_EXISTING, 0, nullptr);
        if (h != INVALID_HANDLE_VALUE) {
            pipe_handle_ = h;
            json hs = {{"v", 1}, {"client_id", cid}};
            if (send_frame(0, hs.dump())) {
                hifi_sleep_ms(80);
                drain_response();
                connected_.store(true, std::memory_order_release);
                return true;
            }
            close_pipe();
        }
    }
#else
    const char* xdg_rt = std::getenv("XDG_RUNTIME_DIR");
    const char* bases[] = {xdg_rt ? xdg_rt : "", "/tmp"};
    for (const char* base : bases) {
        if (!base || !base[0]) continue;
        for (int i = 0; i < 10; ++i) {
            std::string sock_path = std::string(base) + "/discord-ipc-" + std::to_string(i);
            if (sock_path.size() >= sizeof(sockaddr_un::sun_path)) continue;
            int fd = ::socket(AF_UNIX, SOCK_STREAM, 0);
            if (fd < 0) continue;
            sockaddr_un addr{};
            addr.sun_family = AF_UNIX;
            std::strncpy(addr.sun_path, sock_path.c_str(), sizeof(addr.sun_path) - 1);
            if (::connect(fd, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) == 0) {
                pipe_handle_ = reinterpret_cast<void*>(static_cast<intptr_t>(fd) + 1);
                json hs = {{"v", 1}, {"client_id", cid}};
                if (send_frame(0, hs.dump())) {
                    hifi_sleep_ms(80);
                    drain_response();
                    connected_.store(true, std::memory_order_release);
                    return true;
                }
                close_pipe();
            } else {
                ::close(fd);
            }
        }
    }
#endif
    return false;
}

void DiscordRpcClient::worker_loop() {
    int retry_ticks = 0;
    while (running_.load(std::memory_order_acquire)) {
        if (!enabled_.load(std::memory_order_acquire)) {
            if (pipe_handle_) close_pipe();
            hifi_sleep_ms(500);
            continue;
        }

        if (!pipe_handle_) {
            if (retry_ticks++ % 10 == 0) {
                if (try_connect()) dirty_.store(true, std::memory_order_release);
            }
            hifi_sleep_ms(500);
            continue;
        }

        drain_response();

        if (dirty_.exchange(false, std::memory_order_acq_rel)) {
            DiscordPresenceData d;
            { std::lock_guard<std::mutex> lk(mutex_); d = pending_; }

            json activity = nullptr;
            if (!d.title.empty()) {
                auto truncate_utf8 = [](std::string s, size_t max_bytes) {
                    if (s.size() <= max_bytes) return s;
                    size_t n = max_bytes;
                    while (n > 0 && (static_cast<unsigned char>(s[n]) & 0xC0) == 0x80) --n;
                    s.resize(n);
                    return s;
                };
                std::string details = truncate_utf8(d.title, 120);
                std::string st_line = d.artist.empty() ? "KAIRO Player" : d.artist;
                if (!d.qualityBadge.empty()) st_line += " · " + d.qualityBadge;
                st_line = truncate_utf8(st_line, 120);

                activity = {
                    {"type", 2}, // Listening
                    {"details", details},
                    {"state", st_line},
                    {"assets", {
                        {"large_text", d.album.empty() ? "KAIRO Player Bit-Perfect" : d.album},
                        {"small_text", d.isPlaying ? "Reproduciendo" : "En pausa"}
                    }}
                };
                if (d.isPlaying && d.durationMs > 1000) {
                    int64_t now = now_unix_sec();
                    int64_t start_ts = now - (d.positionMs / 1000);
                    int64_t end_ts   = start_ts + (d.durationMs / 1000);
                    activity["timestamps"] = {{"start", start_ts}, {"end", end_ts}};
                }
            }

            json cmd = {
                {"cmd", "SET_ACTIVITY"},
                {"args", {
                    {"pid", get_pid_compat()},
                    {"activity", activity}
                }},
                {"nonce", std::to_string(++nonce_)}
            };
            try {
                send_frame(1, cmd.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace));
            } catch (...) {}
        }

        hifi_sleep_ms(400);
    }
}

} // namespace hifi::native
