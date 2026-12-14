#pragma once
// ═══════════════════════════════════════════════════════════════════════
// discord_rpc.h — Cliente nativo ligero de Discord Rich Presence (Win32 IPC)
//                 Cero dependencias externas, reconexión silenciosa.
// ═══════════════════════════════════════════════════════════════════════

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <thread>

namespace hifi::native {

struct DiscordPresenceData {
    bool        isPlaying    = false;
    std::string title;
    std::string artist;
    std::string album;
    std::string qualityBadge; // ej. "ASIO Native DSD • 2.8 MHz"
    int64_t     positionMs   = 0;
    int64_t     durationMs   = 0;
};

class DiscordRpcClient {
public:
    DiscordRpcClient();
    ~DiscordRpcClient();

    void start(const std::string& client_id, bool enabled);
    void stop();
    void set_config(const std::string& client_id, bool enabled);
    void update_presence(const DiscordPresenceData& data);

    [[nodiscard]] bool is_enabled() const { return enabled_.load(std::memory_order_acquire); }
    [[nodiscard]] bool is_connected() const { return connected_.load(std::memory_order_acquire); }
    [[nodiscard]] std::string client_id() const;

private:
    void worker_loop();
    bool try_connect();
    void close_pipe();
    bool send_frame(uint32_t opcode, const std::string& json_payload);
    bool drain_response();

    std::atomic<bool> running_{false};
    std::atomic<bool> enabled_{false};
    std::atomic<bool> connected_{false};
    std::atomic<bool> dirty_{false};

    mutable std::mutex mutex_;
    std::string client_id_ = "1358195284599668796"; // ID por defecto (configurable por usuario)
    DiscordPresenceData pending_{};

    void* pipe_handle_ = nullptr; // HANDLE
    std::thread worker_;
    int nonce_ = 1;
};

} // namespace hifi::native
