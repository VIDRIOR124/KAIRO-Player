// ═══════════════════════════════════════════════════════════════════════
// discord_rpc.cpp — Implementación nativa Win32 Named Pipe (discord-ipc-N)
// ═══════════════════════════════════════════════════════════════════════

#include "discord_rpc.h"

#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>

#include <chrono>
#include <cstring>
#include <nlohmann/json.hpp>

using json = nlohmann::json;

namespace hifi::native {

namespace {
int64_t now_unix_sec() {
    return std::chrono::duration_cast<std::chrono::seconds>(
               std::chrono::system_clock::now().time_since_epoch()).count();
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
    if (pipe_handle_ && pipe_handle_ != INVALID_HANDLE_VALUE) {
        CloseHandle(static_cast<HANDLE>(pipe_handle_));
    }
    pipe_handle_ = nullptr;
    connected_.store(false, std::memory_order_release);
}

bool DiscordRpcClient::send_frame(uint32_t opcode, const std::string& payload) {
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
}

bool DiscordRpcClient::drain_response() {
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
}

bool DiscordRpcClient::try_connect() {
    if (pipe_handle_) return true;
    std::string cid;
    { std::lock_guard<std::mutex> lk(mutex_); cid = client_id_; }
    if (cid.empty()) return false;

    for (int i = 0; i < 10; ++i) {
        std::string pname = "\\\\.\\pipe\\discord-ipc-" + std::to_string(i);
        HANDLE h = CreateFileA(pname.c_str(), GENERIC_READ | GENERIC_WRITE, 0, nullptr, OPEN_EXISTING, 0, nullptr);
        if (h != INVALID_HANDLE_VALUE) {
            pipe_handle_ = h;
            json hs = {{"v", 1}, {"client_id", cid}};
            if (send_frame(0, hs.dump())) {
                Sleep(80);
                drain_response();
                connected_.store(true, std::memory_order_release);
                return true;
            }
            close_pipe();
        }
    }
    return false;
}

void DiscordRpcClient::worker_loop() {
    int retry_ticks = 0;
    while (running_.load(std::memory_order_acquire)) {
        if (!enabled_.load(std::memory_order_acquire)) {
            if (pipe_handle_) close_pipe();
            Sleep(500);
            continue;
        }

        if (!pipe_handle_) {
            if (retry_ticks++ % 10 == 0) {
                if (try_connect()) dirty_.store(true, std::memory_order_release);
            }
            Sleep(500);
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
                    {"pid", static_cast<int>(GetCurrentProcessId())},
                    {"activity", activity}
                }},
                {"nonce", std::to_string(++nonce_)}
            };
            try {
                send_frame(1, cmd.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace));
            } catch (...) {}
        }

        Sleep(400);
    }
}

} // namespace hifi::native
