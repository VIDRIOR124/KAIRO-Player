// ═══════════════════════════════════════════════════════════════════════
// app_backend.cpp — Servidor HTTP/UDP + HiFi Connect + LRCLIB + Repos
// ═══════════════════════════════════════════════════════════════════════

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
#include <iphlpapi.h>
#include <winhttp.h>
#include <windows.h>
#include <bcrypt.h>
#else
#include <arpa/inet.h>
#include <curl/curl.h>
#include <cerrno>
#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <unistd.h>
#endif

#include "app_backend.h"
#include "logging.h"
#include "win_posix_compat.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <random>
#include <regex>
#include <sstream>
#include <unordered_set>

namespace fs = std::filesystem;
using json = nlohmann::json;

namespace hifi::native {

namespace {

#ifndef _WIN32
using SOCKET = int;
constexpr SOCKET INVALID_SOCKET = -1;
constexpr int SOCKET_ERROR = -1;
using u_short = uint16_t;
inline int closesocket(int fd) { return ::close(fd); }
constexpr int kSendFlags = MSG_NOSIGNAL;
#else
constexpr int kSendFlags = 0;
#endif

int64_t now_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
               std::chrono::system_clock::now().time_since_epoch())
        .count();
}

std::string url_encode(const std::string& s) {
    std::ostringstream out;
    for (unsigned char c : s) {
        if (std::isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~') {
            out << static_cast<char>(c);
        } else {
            char buf[4];
            std::snprintf(buf, sizeof(buf), "%%%02X", c);
            out << buf;
        }
    }
    return out.str();
}

std::string url_decode(const std::string& s) {
    std::string out;
    out.reserve(s.size());
    for (size_t i = 0; i < s.size(); ++i) {
        if (s[i] == '+') out.push_back(' ');
        else if (s[i] == '%' && i + 2 < s.size()) {
            unsigned int v = 0;
            if (std::sscanf(s.substr(i + 1, 2).c_str(), "%x", &v) == 1) {
                out.push_back(static_cast<char>(v));
                i += 2;
            }
        } else out.push_back(s[i]);
    }
    return out;
}

std::unordered_map<std::string, std::string> parse_query(const std::string& q) {
    std::unordered_map<std::string, std::string> m;
    size_t start = 0;
    while (start < q.size()) {
        size_t amp = q.find('&', start);
        std::string part = (amp == std::string::npos) ? q.substr(start) : q.substr(start, amp - start);
        size_t eq = part.find('=');
        if (eq != std::string::npos) {
            m[url_decode(part.substr(0, eq))] = url_decode(part.substr(eq + 1));
        }
        if (amp == std::string::npos) break;
        start = amp + 1;
    }
    return m;
}

std::string get_hostname_utf8() {
#ifdef _WIN32
    char buf[256]{};
    DWORD sz = sizeof(buf);
    if (GetComputerNameA(buf, &sz) && sz > 0) return std::string(buf);
    return "Windows-PC";
#else
    char buf[256]{};
    if (::gethostname(buf, sizeof(buf) - 1) == 0 && buf[0]) return std::string(buf);
    return "Linux-PC";
#endif
}

std::string detect_lan_ip() {
#ifdef _WIN32
    ULONG buflen = 16384;
    std::vector<uint8_t> buf(buflen);
    auto* addrs = reinterpret_cast<PIP_ADAPTER_ADDRESSES>(buf.data());
    if (GetAdaptersAddresses(AF_INET, GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_MULTICAST, nullptr, addrs, &buflen) == ERROR_BUFFER_OVERFLOW) {
        buf.resize(buflen);
        addrs = reinterpret_cast<PIP_ADAPTER_ADDRESSES>(buf.data());
    }
    if (GetAdaptersAddresses(AF_INET, GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_MULTICAST, nullptr, addrs, &buflen) == NO_ERROR) {
        for (auto* a = addrs; a; a = a->Next) {
            if (a->OperStatus != IfOperStatusUp) continue;
            if (a->IfType == IF_TYPE_SOFTWARE_LOOPBACK) continue;
            for (auto* ua = a->FirstUnicastAddress; ua; ua = ua->Next) {
                if (ua->Address.lpSockaddr && ua->Address.lpSockaddr->sa_family == AF_INET) {
                    char ip[64]{};
                    auto* sin = reinterpret_cast<sockaddr_in*>(ua->Address.lpSockaddr);
                    inet_ntop(AF_INET, &sin->sin_addr, ip, sizeof(ip));
                    std::string s(ip);
                    if (s.rfind("192.168.", 0) == 0 || s.rfind("10.", 0) == 0 || s.rfind("172.", 0) == 0) {
                        return s;
                    }
                }
            }
        }
    }
#else
    struct ifaddrs* ifa_list = nullptr;
    if (::getifaddrs(&ifa_list) == 0 && ifa_list) {
        std::string found;
        for (auto* ifa = ifa_list; ifa; ifa = ifa->ifa_next) {
            if (!ifa->ifa_addr || ifa->ifa_addr->sa_family != AF_INET) continue;
            if (!(ifa->ifa_flags & IFF_UP) || (ifa->ifa_flags & IFF_LOOPBACK)) continue;
            char ip[64]{};
            auto* sin = reinterpret_cast<sockaddr_in*>(ifa->ifa_addr);
            if (::inet_ntop(AF_INET, &sin->sin_addr, ip, sizeof(ip))) {
                std::string s(ip);
                if (s.rfind("192.168.", 0) == 0 || s.rfind("10.", 0) == 0 || s.rfind("172.", 0) == 0) {
                    found = s;
                    break;
                }
            }
        }
        ::freeifaddrs(ifa_list);
        if (!found.empty()) return found;
    }
#endif
    return "127.0.0.1";
}

std::string clean_lyrics_query(std::string s) {
    static const std::regex paren_rx(R"(\([^)]*(?:remaster|live|feat|dsd|flac|24bit|sacd)[^)]*\))", std::regex::icase);
    static const std::regex brack_rx(R"(\[[^\]]*\])");
    s = std::regex_replace(s, paren_rx, "");
    s = std::regex_replace(s, brack_rx, "");
    while (!s.empty() && (s.back() == ' ' || s.back() == ':' || s.back() == '-')) s.pop_back();
    while (!s.empty() && s.front() == ' ') s.erase(s.begin());
    return s;
}

std::string normalize_cmp(std::string s) {
    std::string out;
    for (unsigned char c : s) {
        if (std::isalnum(c)) out.push_back(static_cast<char>(std::tolower(c)));
        else if (c == ' ' && !out.empty() && out.back() != ' ') out.push_back(' ');
    }
    while (!out.empty() && out.back() == ' ') out.pop_back();
    return out;
}

std::string safe_cache_filename(const std::string& key) {
    std::string out;
    for (unsigned char c : key) {
        if (std::isalnum(c) || c == '.' || c == '_' || c == '-') out.push_back(static_cast<char>(c));
        else out.push_back('_');
        if (out.size() >= 80) break;
    }
    return out;
}

thread_local bool t_http_keep_alive = false;
thread_local std::string t_http_cors_origin;

bool is_rfc1918_or_local_ipv4(const std::string& ip) {
    unsigned a = 0, b = 0, c = 0, d = 0;
    char extra = 0;
    if (std::sscanf(ip.c_str(), "%u.%u.%u.%u%c", &a, &b, &c, &d, &extra) != 4) return false;
    if (a > 255 || b > 255 || c > 255 || d > 255) return false;
    if (a == 127) return true;
    if (a == 10) return true;
    if (a == 192 && b == 168) return true;
    if (a == 172 && b >= 16 && b <= 31) return true;
    if (a == 169 && b == 254) return true;
    return false;
}

std::string strip_host_port(std::string h) {
    while (!h.empty() && (h.front() == ' ' || h.front() == '\t')) h.erase(h.begin());
    while (!h.empty() && (h.back() == ' ' || h.back() == '\t' || h.back() == '\r')) h.pop_back();
    if (!h.empty() && h.front() == '[') {
        auto rb = h.find(']');
        if (rb != std::string::npos) h = h.substr(1, rb - 1);
    } else {
        auto colon = h.rfind(':');
        if (colon != std::string::npos && h.find(':') == colon) h = h.substr(0, colon);
    }
    for (char& ch : h) ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    return h;
}

std::string extract_origin_host(const std::string& origin) {
    auto scheme_end = origin.find("://");
    if (scheme_end == std::string::npos) return "";
    std::string rest = origin.substr(scheme_end + 3);
    auto slash = rest.find('/');
    if (slash != std::string::npos) rest = rest.substr(0, slash);
    return strip_host_port(rest);
}

const char* http_status_text(int code) {
    switch (code) {
        case 200: return "OK";
        case 206: return "Partial Content";
        case 400: return "Bad Request";
        case 401: return "Unauthorized";
        case 403: return "Forbidden";
        case 404: return "Not Found";
        case 416: return "Range Not Satisfiable";
        case 429: return "Too Many Requests";
        case 500: return "Internal Server Error";
        case 503: return "Service Unavailable";
        default:  return "OK";
    }
}

bool send_all(SOCKET s, const char* p, size_t len) {
    size_t sent = 0;
    while (sent < len) {
        int chunk = static_cast<int>(std::min<size_t>(65536, len - sent));
        int n = send(s, p + sent, chunk, kSendFlags);
        if (n <= 0) return false;
        sent += static_cast<size_t>(n);
    }
    return true;
}

void send_http(SOCKET s, int code, const std::string& mime, const void* data, size_t len, const std::string& extra_hdr = "") {
    const bool ka = t_http_keep_alive && (code < 400 || code == 401 || code == 404 || code == 429);
    std::ostringstream hdr;
    hdr << "HTTP/1.1 " << code << " " << http_status_text(code) << "\r\n"
        << "Content-Type: " << mime << "\r\n"
        << "Content-Length: " << len << "\r\n";
    if (!t_http_cors_origin.empty()) {
        hdr << "Access-Control-Allow-Origin: " << t_http_cors_origin << "\r\n"
            << "Vary: Origin\r\n";
    }
    hdr << extra_hdr;
    if (ka) {
        hdr << "Connection: keep-alive\r\nKeep-Alive: timeout=15, max=1000\r\n\r\n";
    } else {
        hdr << "Connection: close\r\n\r\n";
    }
    std::string h = hdr.str();
    if (!send_all(s, h.data(), h.size())) return;
    if (len > 0 && data) {
        send_all(s, static_cast<const char*>(data), len);
    }
}

void send_json(SOCKET s, const json& j, int code = 200) {
    std::string body = j.dump(-1, ' ', false, json::error_handler_t::replace);
    send_http(s, code, "application/json; charset=utf-8", body.data(), body.size());
}

} // namespace

AppBackend::AppBackend(std::string ui_dir, WindowHooks hooks)
    : ui_dir_(std::move(ui_dir)),
      hooks_(std::move(hooks)),
      library_([this](const std::string& path) { return engine_.probe_sacd_iso_json(path); }),
      autoeq_db_(library_.data_dir())
{
    local_device_name_ = get_hostname_utf8() + " (PC)";
    std::random_device rd;
    char idbuf[32];
    std::snprintf(idbuf, sizeof(idbuf), "hifi_win_%08x", rd());
    local_device_id_ = idbuf;

    // Bandas por defecto del EQ Paramétrico 64-bit
    static constexpr double kFreqs[10] = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    for (size_t i = 0; i < 10; ++i) {
        eq_bands_[i].enabled = true;
        eq_bands_[i].type    = (i == 0) ? hifi::audio::EqFilterType::LOW_SHELF
                                        : (i == 9 ? hifi::audio::EqFilterType::HIGH_SHELF : hifi::audio::EqFilterType::PEAK);
        eq_bands_[i].freq_hz = kFreqs[i];
        eq_bands_[i].gain_db = 0.0;
        eq_bands_[i].q       = 1.414;
    }
}

AppBackend::~AppBackend() {
    stop();
}

bool AppBackend::start(bool allow_no_network_fallback) {
#ifdef _WIN32
    WSADATA wsa{};
    WSAStartup(MAKEWORD(2, 2), &wsa);
#endif

    local_ip_ = detect_lan_ip();
    library_.load_cache_and_collections();
    load_integrations_config();
    engine_.set_gapless_enabled(gapless_enabled_);
    if (hooks_.on_set_hotkeys) hooks_.on_set_hotkeys(hotkeys_);

    // Restaurar dispositivo guardado (si existe en el sistema), o predeterminado si no
    auto devs = engine_.list_output_devices();
    bool saved_found = false;
    if (!selected_device_id_.empty() && selected_device_id_ != "default") {
        for (const auto& d : devs) {
            if (d.id == selected_device_id_) { saved_found = true; break; }
        }
    }
    if (!saved_found) {
        for (const auto& d : devs) {
            if (d.is_default) {
                selected_device_id_ = d.id;
                break;
            }
        }
    }
    engine_.set_output_config(selected_device_id_, static_cast<hifi::win::OutputMode>(selected_output_mode_));
    engine_.set_eq_config(eq_enabled_, eq_preamp_db_, eq_bands_);

    // Crear socket HTTP (puerto 47821)
    bool net_ok = false;
    SOCKET ls = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP);
    if (ls != INVALID_SOCKET) {
        int yes = 1;
        setsockopt(ls, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&yes), sizeof(yes));

        sockaddr_in addr{};
        addr.sin_family      = AF_INET;
        addr.sin_addr.s_addr = INADDR_ANY;
        addr.sin_port        = htons(static_cast<u_short>(kHttpPort));
        if (bind(ls, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != SOCKET_ERROR &&
            listen(ls, SOMAXCONN) != SOCKET_ERROR)
        {
            listen_sock_ = static_cast<uintptr_t>(ls);
            net_ok = true;
        } else {
            closesocket(ls);
        }
    }
    if (!net_ok && !allow_no_network_fallback) {
        return false;
    }

    running_.store(true, std::memory_order_release);
    if (net_ok) {
        http_workers_.reserve(kHttpWorkerCount);
        for (size_t i = 0; i < kHttpWorkerCount; ++i) {
            http_workers_.emplace_back(&AppBackend::http_worker_loop, this);
        }
        http_thread_    = std::thread(&AppBackend::http_server_loop, this);
        udp_rx_thread_  = std::thread(&AppBackend::udp_listener_loop, this);
        udp_tx_thread_  = std::thread(&AppBackend::udp_broadcaster_loop, this);
    }
    monitor_thread_ = std::thread(&AppBackend::monitor_loop, this);

    // Escaneo incremental en segundo plano si la biblioteca está vacía o para detectar archivos nuevos
    std::thread([this]() {
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            is_scanning_ = true;
            scan_progress_ = "Actualizando biblioteca...";
        }
        library_.scan_all_folders([this](int done, int total) {
            std::lock_guard<std::mutex> lk(state_mutex_);
            scan_progress_ = "Escaneando " + std::to_string(done) + " / " + std::to_string(total);
        });
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            is_scanning_ = false;
            scan_progress_.clear();
        }
        library_version_.fetch_add(1, std::memory_order_release);
    }).detach();

    return true;
}

void AppBackend::stop() {
    if (!running_.exchange(false, std::memory_order_acq_rel)) return;
    discord_rpc_.stop();
    engine_.stop();
    if (listen_sock_ != static_cast<uintptr_t>(~0ULL)) {
        SOCKET ls = static_cast<SOCKET>(listen_sock_);
#ifndef _WIN32
        ::shutdown(ls, SHUT_RDWR);
#endif
        closesocket(ls);
        listen_sock_ = static_cast<uintptr_t>(~0ULL);
    }
    if (udp_sock_ != static_cast<uintptr_t>(~0ULL)) {
        SOCKET us = static_cast<SOCKET>(udp_sock_);
#ifndef _WIN32
        ::shutdown(us, SHUT_RDWR);
#endif
        closesocket(us);
        udp_sock_ = static_cast<uintptr_t>(~0ULL);
    }
    if (http_thread_.joinable()) http_thread_.join();
    {
        std::lock_guard<std::mutex> qlk(http_queue_mtx_);
        http_queue_cv_.notify_all();
    }
    for (auto& w : http_workers_) {
        if (w.joinable()) w.join();
    }
    http_workers_.clear();
    {
        std::lock_guard<std::mutex> qlk(http_queue_mtx_);
        while (!http_queue_.empty()) {
            closesocket(static_cast<SOCKET>(http_queue_.front()));
            http_queue_.pop_front();
        }
    }
    if (udp_rx_thread_.joinable()) udp_rx_thread_.join();
    if (udp_tx_thread_.joinable()) udp_tx_thread_.join();
    if (monitor_thread_.joinable()) monitor_thread_.join();
#ifdef _WIN32
    WSACleanup();
#endif
}

void AppBackend::handle_media_key(const std::string& action) {
    if (action == "toggle") toggle_play_pause();
    else if (action == "next") skip_next();
    else if (action == "prev") skip_previous();
    else if (action == "stop") { engine_.stop(); update_discord_presence_now(); }
    else if (action == "vol_up") set_volume(engine_.get_status().volume_percent + 4);
    else if (action == "vol_down") set_volume(engine_.get_status().volume_percent - 4);
}

bool AppBackend::open_external_file(const std::string& utf8_path) {
    if (utf8_path.empty()) return false;
    auto parsed = library_.parse_file_tracks(utf8_path);
    if (parsed.empty()) return false;
    std::vector<std::string> qids;
    qids.reserve(parsed.size());
    for (const auto& t : parsed) {
        library_.upsert_track(t);
        qids.push_back(t.id);
    }
    library_version_.fetch_add(1, std::memory_order_release);
    return play_track_by_id(parsed[0].id, qids);
}

std::string AppBackend::get_tray_tooltip() const {
    auto st = engine_.get_status();
    std::lock_guard<std::mutex> lk(state_mutex_);
    if (!has_current_track_) return "KAIRO Player — Bit-Perfect Ready";
    std::string prefix = (st.state == hifi::win::PlaybackState::PLAYING) ? "Reproduciendo: " : "En pausa: ";
    std::string s = prefix + current_track_.title + " — " + current_track_.artist;
    if (s.size() > 120) s.resize(120);
    return s;
}

void AppBackend::load_integrations_config() {
    fs::path p = hifi_fs_path(library_.data_dir()) / "integrations.json";
    std::ifstream f(p);
    bool disc_en = false;
    std::string disc_cid;
    if (f.is_open()) {
        try {
            json j = json::parse(f);
            gapless_enabled_  = j.value("gapless", true);
            dsd_pcm_forced_   = j.value("dsdPcmForced", false);
            smart_rewind_enabled_ = j.value("smartRewind", true);
            if (j.contains("savedPositions") && j["savedPositions"].is_object()) {
                for (auto it = j["savedPositions"].begin(); it != j["savedPositions"].end(); ++it) {
                    if (it.value().is_number()) saved_positions_[it.key()] = it.value().get<double>();
                }
            }
            {
                std::lock_guard<std::mutex> ck(connect_mutex_);
                std::string saved_id = j.value("localDeviceId", std::string(""));
                if (!saved_id.empty()) {
                    local_device_id_ = saved_id;
                }
                connect_pin_ = j.value("connectPin", std::string(""));
                if (j.contains("trustedIncoming") && j["trustedIncoming"].is_object()) {
                    for (auto it = j["trustedIncoming"].begin(); it != j["trustedIncoming"].end(); ++it) {
                        const auto& o = it.value();
                        if (o.is_object()) {
                            TrustedDeviceEntry td;
                            td.deviceId = o.value("deviceId", it.key());
                            td.deviceName = o.value("deviceName", td.deviceId);
                            td.token = o.value("token", "");
                            if (!td.token.empty()) {
                                // Deduplicate trusted devices by deviceName when deviceId changed across reinstalls
                                for (auto dup = trusted_incoming_.begin(); dup != trusted_incoming_.end(); ) {
                                    if (dup->second.deviceName == td.deviceName && dup->first != td.deviceId) {
                                        dup = trusted_incoming_.erase(dup);
                                    } else {
                                        ++dup;
                                    }
                                }
                                trusted_incoming_[td.deviceId] = std::move(td);
                            }
                        }
                    }
                }
                if (j.contains("savedPeerTokens") && j["savedPeerTokens"].is_object()) {
                    for (auto it = j["savedPeerTokens"].begin(); it != j["savedPeerTokens"].end(); ++it) {
                        if (it.value().is_string()) saved_peer_tokens_[it.key()] = it.value().get<std::string>();
                    }
                }
                if (j.contains("savedPeers") && j["savedPeers"].is_object()) {
                    for (auto it = j["savedPeers"].begin(); it != j["savedPeers"].end(); ++it) {
                        const auto& o = it.value();
                        if (o.is_object()) {
                            SavedPeerEntry sp;
                            sp.deviceId   = o.value("deviceId", it.key());
                            sp.deviceName = o.value("deviceName", sp.deviceId);
                            sp.platform   = o.value("platform", "ANDROID");
                            sp.ip         = o.value("ip", "");
                            sp.port       = o.value("port", kHttpPort);
                            sp.dacName    = o.value("dacName", "");
                            if (!sp.deviceId.empty() && !sp.ip.empty()) saved_peers_[sp.deviceId] = std::move(sp);
                        }
                    }
                }
            }
            if (j.contains("radioFavorites") && j["radioFavorites"].is_array()) {
                std::lock_guard<std::mutex> rk(radio_mutex_);
                radio_favorites_.clear();
                for (const auto& ro : j["radioFavorites"]) {
                    if (!ro.is_object()) continue;
                    RadioStationEntry rs;
                    rs.uuid     = ro.value("uuid", "");
                    rs.name     = ro.value("name", "");
                    rs.url      = ro.value("url", "");
                    rs.favicon  = ro.value("favicon", "");
                    rs.country  = ro.value("country", "");
                    rs.tags     = ro.value("tags", "");
                    rs.codec    = ro.value("codec", "");
                    rs.bitrate  = ro.value("bitrate", 0);
                    rs.isCustom = ro.value("isCustom", false);
                    if (!rs.url.empty() && !rs.name.empty()) radio_favorites_.push_back(std::move(rs));
                }
            }
            replay_gain_mode_ = j.value("replayGainMode", "OFF");
            crossfeed_mode_   = j.value("crossfeedMode", "OFF");
            resample_mode_    = j.value("resampleMode", "NATIVE");
            pcm_to_dsd_mode_  = j.value("pcmToDsdMode", "OFF");
            selected_device_id_   = j.value("selectedDeviceId", std::string("default"));
            selected_output_mode_ = j.value("selectedOutputMode", 0);
            if (j.contains("eq") && j["eq"].is_object()) {
                const auto& eqj = j["eq"];
                eq_enabled_   = eqj.value("enabled", false);
                eq_preamp_db_ = eqj.value("preampDb", 0.0);
                eq_preset_    = eqj.value("presetName", std::string("Flat (Bit-Perfect)"));
                if (eqj.contains("bands") && eqj["bands"].is_array()) {
                    for (size_t i = 0; i < std::min<size_t>(10, eqj["bands"].size()); ++i) {
                        eq_bands_[i].enabled = eqj["bands"][i].value("enabled", true);
                        int t = std::clamp(eqj["bands"][i].value("type", static_cast<int>(eq_bands_[i].type)), 0, 4);
                        eq_bands_[i].type    = static_cast<hifi::audio::EqFilterType>(t);
                        eq_bands_[i].gain_db = eqj["bands"][i].value("gainDb", 0.0);
                        eq_bands_[i].freq_hz = eqj["bands"][i].value("freqHz", eq_bands_[i].freq_hz);
                        eq_bands_[i].q       = eqj["bands"][i].value("q", 1.414);
                    }
                }
            }
            if (j.contains("folderImages") && j["folderImages"].is_object()) {
                for (auto it = j["folderImages"].begin(); it != j["folderImages"].end(); ++it) {
                    if (it.value().is_string()) folder_images_[it.key()] = it.value().get<std::string>();
                }
            }
            engine_.set_dsd_pcm_forced(dsd_pcm_forced_);
            engine_.set_crossfeed_mode(crossfeed_mode_);
            engine_.set_resample_mode(resample_mode_);
            engine_.set_pcm_to_dsd_mode(pcm_to_dsd_mode_);
            engine_.set_eq_config(eq_enabled_, eq_preamp_db_, eq_bands_);
            if (j.contains("discord") && j["discord"].is_object()) {
                disc_en  = j["discord"].value("enabled", false);
                disc_cid = j["discord"].value("clientId", "");
            }
            if (j.contains("lastfm") && j["lastfm"].is_object()) {
                lastfm_.load_json(j["lastfm"]);
            }
            if (j.contains("hotkeys") && j["hotkeys"].is_object()) {
                for (auto it = j["hotkeys"].begin(); it != j["hotkeys"].end(); ++it) {
                    if (it.value().is_string()) hotkeys_[it.key()] = it.value().get<std::string>();
                }
            }
            if (j.contains("gearProfiles") && j["gearProfiles"].is_object()) {
                for (auto it = j["gearProfiles"].begin(); it != j["gearProfiles"].end(); ++it) {
                    const auto& o = it.value();
                    if (!o.is_object()) continue;
                    GearProfile gp;
                    gp.deviceId      = o.value("deviceId", it.key());
                    gp.deviceName    = o.value("deviceName", gp.deviceId);
                    gp.outputMode    = o.value("outputMode", 1);
                    gp.eqEnabled     = o.value("eqEnabled", false);
                    gp.eqPreampDb    = o.value("eqPreampDb", 0.0);
                    gp.eqPresetName  = o.value("eqPresetName", std::string("Flat (Bit-Perfect)"));
                    gp.crossfeedMode = o.value("crossfeedMode", std::string("OFF"));
                    gp.resampleMode  = o.value("resampleMode", std::string("NATIVE"));
                    gp.iemName       = o.value("iemName", std::string(""));
                    gp.safeVolume    = o.value("safeVolume", -1);
                    if (o.contains("eqGains") && o["eqGains"].is_array()) {
                        for (const auto& g : o["eqGains"]) if (g.is_number()) gp.eqGains.push_back(g.get<double>());
                    }
                    gear_profiles_[gp.deviceId] = std::move(gp);
                }
            }
        } catch (...) {}
    }
    bool generated_pin = false;
    bool need_persist_id = true;
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (connect_pin_.empty()) {
            std::mt19937 rng(static_cast<uint32_t>(now_ms() ^ hifi_get_pid()));
            connect_pin_ = std::to_string(100000 + (rng() % 900000));
            generated_pin = true;
        }
    }
    if (f.is_open()) {
        try {
            std::ifstream f2(p);
            if (f2.is_open()) {
                json j2 = json::parse(f2);
                if (!j2.value("localDeviceId", std::string("")).empty()) need_persist_id = false;
            }
        } catch (...) {}
    }
    if (generated_pin || need_persist_id) save_integrations_config();
    discord_rpc_.start(disc_cid, disc_en);
}

void AppBackend::save_integrations_config() {
    json eq_bands_j = json::array();
    for (const auto& b : eq_bands_) {
        eq_bands_j.push_back({{"enabled", b.enabled}, {"type", static_cast<int>(b.type)}, {"freqHz", b.freq_hz}, {"gainDb", b.gain_db}, {"q", b.q}});
    }
    json j = {
        {"gapless", gapless_enabled_},
        {"dsdPcmForced", dsd_pcm_forced_},
        {"smartRewind", smart_rewind_enabled_},
        {"savedPositions", saved_positions_},
        {"localDeviceId", local_device_id_},
        {"connectPin", [&]() { std::lock_guard<std::mutex> ck(connect_mutex_); return connect_pin_; }()},
        {"radioFavorites", build_radio_favorites_json()},
        {"trustedIncoming", [&]() {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            json tm = json::object();
            for (const auto& [id, td] : trusted_incoming_) {
                tm[id] = {{"deviceId", td.deviceId}, {"deviceName", td.deviceName}, {"token", td.token}};
            }
            return tm;
        }()},
        {"savedPeerTokens", [&]() { std::lock_guard<std::mutex> ck(connect_mutex_); return saved_peer_tokens_; }()},
        {"savedPeers", [&]() {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            json sm = json::object();
            for (const auto& [id, sp] : saved_peers_) {
                sm[id] = {
                    {"deviceId", sp.deviceId}, {"deviceName", sp.deviceName},
                    {"platform", sp.platform}, {"ip", sp.ip},
                    {"port", sp.port}, {"dacName", sp.dacName}
                };
            }
            return sm;
        }()},
        {"replayGainMode", replay_gain_mode_},
        {"crossfeedMode", crossfeed_mode_},
        {"resampleMode", resample_mode_},
        {"pcmToDsdMode", pcm_to_dsd_mode_},
        {"selectedDeviceId", selected_device_id_},
        {"selectedOutputMode", selected_output_mode_},
        {"eq", {{"enabled", eq_enabled_}, {"preampDb", eq_preamp_db_}, {"presetName", eq_preset_}, {"bands", eq_bands_j}}},
        {"folderImages", folder_images_},
        {"discord", {{"enabled", discord_rpc_.is_enabled()}, {"clientId", discord_rpc_.client_id()}}},
        {"lastfm", lastfm_.save_json()},
        {"hotkeys", hotkeys_},
        {"gearProfiles", [&]() {
            json gmap = json::object();
            for (const auto& [id, gp] : gear_profiles_) {
                gmap[id] = {
                    {"deviceId", gp.deviceId}, {"deviceName", gp.deviceName},
                    {"outputMode", gp.outputMode}, {"eqEnabled", gp.eqEnabled},
                    {"eqPreampDb", gp.eqPreampDb}, {"eqPresetName", gp.eqPresetName},
                    {"eqGains", gp.eqGains}, {"crossfeedMode", gp.crossfeedMode},
                    {"resampleMode", gp.resampleMode}, {"iemName", gp.iemName}, {"safeVolume", gp.safeVolume}
                };
            }
            return gmap;
        }()}
    };
    fs::path p = hifi_fs_path(library_.data_dir()) / "integrations.json";
    std::ofstream of(p);
    if (of.is_open()) of << j.dump(2, ' ', false, json::error_handler_t::replace);
}

void AppBackend::apply_replay_gain_for_track(const TrackRecord& track) {
    double db = 0.0;
    if (replay_gain_mode_ == "TRACK") {
        db = track.hasRgTrack ? track.rgTrackDb : (track.hasRgAlbum ? track.rgAlbumDb : 0.0);
    } else if (replay_gain_mode_ == "ALBUM") {
        db = track.hasRgAlbum ? track.rgAlbumDb : (track.hasRgTrack ? track.rgTrackDb : 0.0);
    }
    engine_.set_replay_gain_db(db);
}

void AppBackend::update_discord_presence_now() {
    auto st = engine_.get_status();
    DiscordPresenceData d{};
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        if (has_current_track_) {
            d.title = LibraryManager::sanitize_utf8(current_track_.title);
            d.artist = LibraryManager::sanitize_utf8(current_track_.artist);
            d.album = LibraryManager::sanitize_utf8(current_track_.album);
            if (has_active_cue_ && active_cue_index_ >= 0 && active_cue_index_ < static_cast<int>(active_cue_.tracks.size())) {
                d.title  = LibraryManager::sanitize_utf8(active_cue_.tracks[active_cue_index_].title);
                d.artist = LibraryManager::sanitize_utf8(active_cue_.tracks[active_cue_index_].performer);
            }
        }
    }
    d.isPlaying    = (st.state == hifi::win::PlaybackState::PLAYING);
    d.qualityBadge = st.transport_label.empty() ? st.format_label : (st.transport_label + " · " + st.format_label);
    d.positionMs   = static_cast<int64_t>(st.position_seconds * 1000.0);
    d.durationMs   = static_cast<int64_t>(st.duration_seconds * 1000.0);
    discord_rpc_.update_presence(d);
    if (hooks_.on_smtc_update) {
        std::string cur_id;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (has_current_track_) cur_id = current_track_.id;
        }
        static std::string s_last_art_id;
        static std::string s_last_art_path;
        if (cur_id != s_last_art_id) {
            s_last_art_id = cur_id;
            s_last_art_path.clear();
            if (!cur_id.empty()) {
                std::vector<uint8_t> bytes;
                std::string mime;
                if (library_.get_artwork_bytes(cur_id, bytes, mime) && !bytes.empty()) {
                    std::string ext = (mime.find("png") != std::string::npos) ? ".png" : ".jpg";
                    fs::path out_p = hifi_fs_path(library_.data_dir()) / ("smtc_cover" + ext);
                    std::ofstream of(out_p, std::ios::binary);
                    if (of.is_open()) {
                        of.write(reinterpret_cast<const char*>(bytes.data()), static_cast<std::streamsize>(bytes.size()));
                        s_last_art_path = hifi_path_to_utf8(out_p);
                    }
                }
            }
        }
        hooks_.on_smtc_update(d.isPlaying, st.state == hifi::win::PlaybackState::PAUSED, d.title, d.artist, d.album, s_last_art_path);
    }
}

// ── HTTP Client (WinHTTP en Windows / libcurl en Linux) ──

bool AppBackend::winhttp_request(
    const std::string& method,
    const std::string& full_url,
    const std::string& body,
    const std::string& content_type,
    std::vector<uint8_t>& out_resp,
    int& out_status,
    int timeout_ms,
    const std::string& extra_headers
) {
    out_resp.clear();
    out_status = 0;

#ifdef _WIN32
    std::wstring wurl = hifi_utf8_to_wide(full_url);
    URL_COMPONENTS uc{};
    uc.dwStructSize = sizeof(uc);
    wchar_t host[256]{};
    wchar_t path[2048]{};
    uc.lpszHostName     = host;
    uc.dwHostNameLength = 256;
    uc.lpszUrlPath      = path;
    uc.dwUrlPathLength  = 2048;
    if (!WinHttpCrackUrl(wurl.c_str(), 0, 0, &uc)) return false;

    HINTERNET hSession = WinHttpOpen(L"KAIROPlayer/0.6.0", WINHTTP_ACCESS_TYPE_DEFAULT_PROXY,
                                     WINHTTP_NO_PROXY_NAME, WINHTTP_NO_PROXY_BYPASS, 0);
    if (!hSession) return false;
    WinHttpSetTimeouts(hSession, timeout_ms, timeout_ms, timeout_ms, timeout_ms);

    HINTERNET hConnect = WinHttpConnect(hSession, host, uc.nPort, 0);
    if (!hConnect) { WinHttpCloseHandle(hSession); return false; }

    DWORD flags = (uc.nScheme == INTERNET_SCHEME_HTTPS) ? WINHTTP_FLAG_SECURE : 0;
    std::wstring wmethod = hifi_utf8_to_wide(method);
    HINTERNET hRequest = WinHttpOpenRequest(hConnect, wmethod.c_str(), path, nullptr,
                                            WINHTTP_NO_REFERER, WINHTTP_DEFAULT_ACCEPT_TYPES, flags);
    if (!hRequest) { WinHttpCloseHandle(hConnect); WinHttpCloseHandle(hSession); return false; }

    if (!content_type.empty()) {
        std::wstring hdr = L"Content-Type: " + hifi_utf8_to_wide(content_type);
        WinHttpAddRequestHeaders(hRequest, hdr.c_str(), static_cast<DWORD>(-1), WINHTTP_ADDREQ_FLAG_ADD);
    }
    if (!extra_headers.empty()) {
        std::wstring ehdr = hifi_utf8_to_wide(extra_headers);
        WinHttpAddRequestHeaders(hRequest, ehdr.c_str(), static_cast<DWORD>(-1), WINHTTP_ADDREQ_FLAG_ADD);
    }

    BOOL ok = WinHttpSendRequest(
        hRequest, WINHTTP_NO_ADDITIONAL_HEADERS, 0,
        body.empty() ? WINHTTP_NO_REQUEST_DATA : const_cast<char*>(body.data()),
        static_cast<DWORD>(body.size()), static_cast<DWORD>(body.size()), 0);
    if (ok) ok = WinHttpReceiveResponse(hRequest, nullptr);

    if (ok) {
        DWORD status = 0, slen = sizeof(status);
        WinHttpQueryHeaders(hRequest, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                            WINHTTP_HEADER_NAME_BY_INDEX, &status, &slen, WINHTTP_NO_HEADER_INDEX);
        out_status = static_cast<int>(status);

        DWORD avail = 0;
        while (WinHttpQueryDataAvailable(hRequest, &avail) && avail > 0) {
            size_t old_sz = out_resp.size();
            out_resp.resize(old_sz + avail);
            DWORD rd = 0;
            if (!WinHttpReadData(hRequest, out_resp.data() + old_sz, avail, &rd)) break;
            out_resp.resize(old_sz + rd);
            if (out_resp.size() > 256 * 1024 * 1024) break;
        }
    }

    WinHttpCloseHandle(hRequest);
    WinHttpCloseHandle(hConnect);
    WinHttpCloseHandle(hSession);
    return ok != FALSE;
#else
    CURL* curl = curl_easy_init();
    if (!curl) return false;

    auto write_cb = +[](char* ptr, size_t size, size_t nmemb, void* userdata) -> size_t {
        auto* buf = static_cast<std::vector<uint8_t>*>(userdata);
        size_t bytes = size * nmemb;
        if (buf->size() + bytes > 256 * 1024 * 1024) return 0;
        buf->insert(buf->end(), reinterpret_cast<const uint8_t*>(ptr), reinterpret_cast<const uint8_t*>(ptr) + bytes);
        return bytes;
    };

    curl_easy_setopt(curl, CURLOPT_URL, full_url.c_str());
    curl_easy_setopt(curl, CURLOPT_USERAGENT, "KAIROPlayer/0.6.0");
    curl_easy_setopt(curl, CURLOPT_FOLLOWLOCATION, 1L);
    curl_easy_setopt(curl, CURLOPT_TIMEOUT_MS, static_cast<long>(timeout_ms));
    curl_easy_setopt(curl, CURLOPT_CONNECTTIMEOUT_MS, static_cast<long>(std::min(timeout_ms, 5000)));
    curl_easy_setopt(curl, CURLOPT_NOSIGNAL, 1L);
    curl_easy_setopt(curl, CURLOPT_WRITEFUNCTION, write_cb);
    curl_easy_setopt(curl, CURLOPT_WRITEDATA, &out_resp);

    if (method == "POST") {
        curl_easy_setopt(curl, CURLOPT_POST, 1L);
        curl_easy_setopt(curl, CURLOPT_POSTFIELDS, body.data());
        curl_easy_setopt(curl, CURLOPT_POSTFIELDSIZE, static_cast<long>(body.size()));
    } else if (method != "GET") {
        curl_easy_setopt(curl, CURLOPT_CUSTOMREQUEST, method.c_str());
        if (!body.empty()) {
            curl_easy_setopt(curl, CURLOPT_POSTFIELDS, body.data());
            curl_easy_setopt(curl, CURLOPT_POSTFIELDSIZE, static_cast<long>(body.size()));
        }
    }

    struct curl_slist* hdrs = nullptr;
    if (!content_type.empty()) {
        std::string ct = "Content-Type: " + content_type;
        hdrs = curl_slist_append(hdrs, ct.c_str());
    }
    if (!extra_headers.empty()) {
        std::istringstream iss(extra_headers);
        std::string ln;
        while (std::getline(iss, ln)) {
            if (!ln.empty() && ln.back() == '\r') ln.pop_back();
            if (!ln.empty()) hdrs = curl_slist_append(hdrs, ln.c_str());
        }
    }
    if (hdrs) curl_easy_setopt(curl, CURLOPT_HTTPHEADER, hdrs);

    CURLcode res = curl_easy_perform(curl);
    long code = 0;
    if (res == CURLE_OK) {
        curl_easy_getinfo(curl, CURLINFO_RESPONSE_CODE, &code);
        out_status = static_cast<int>(code);
    }
    if (hdrs) curl_slist_free_all(hdrs);
    curl_easy_cleanup(curl);
    return res == CURLE_OK;
#endif
}

namespace {

struct ParsedSemver {
    int major = 0;
    int minor = 0;
    int patch = 0;
    std::string pre;
};

ParsedSemver parse_semver(std::string raw) {
    while (!raw.empty() && (raw.front() == 'v' || raw.front() == 'V' || raw.front() == ' ')) {
        raw.erase(raw.begin());
    }
    ParsedSemver p;
    auto dash = raw.find('-');
    std::string core = (dash == std::string::npos) ? raw : raw.substr(0, dash);
    if (dash != std::string::npos) p.pre = raw.substr(dash + 1);
    std::stringstream ss(core);
    std::string part;
    int idx = 0;
    while (std::getline(ss, part, '.') && idx < 3) {
        int val = 0;
        try { val = std::stoi(part); } catch (...) { val = 0; }
        if (idx == 0) p.major = val;
        else if (idx == 1) p.minor = val;
        else if (idx == 2) p.patch = val;
        idx++;
    }
    return p;
}

bool is_newer_semver(const std::string& latest, const std::string& current) {
    if (latest.empty()) return false;
    auto l = parse_semver(latest);
    auto c = parse_semver(current);
    if (l.major != c.major) return l.major > c.major;
    if (l.minor != c.minor) return l.minor > c.minor;
    if (l.patch != c.patch) return l.patch > c.patch;
    if (l.pre.empty() && !c.pre.empty()) return true;
    if (!l.pre.empty() && c.pre.empty()) return false;
    return l.pre > c.pre;
}

std::string to_lower_ascii(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return s;
}

std::string expected_platform_asset_name() {
#ifdef _WIN32
#if defined(_M_ARM64) || defined(__aarch64__)
    return "KAIROPlayer-Setup-arm64.exe";
#else
    return "KAIROPlayer-Setup-x64.exe";
#endif
#else
#if defined(__aarch64__)
    return "KAIROPlayer-Linux-arm64.tar.gz";
#else
    return "KAIROPlayer-Linux-x64.tar.gz";
#endif
#endif
}

} // namespace

bool AppBackend::download_url_to_file(
    const std::string& full_url,
    const std::string& dest_path,
    std::string& out_sha256,
    std::string& out_error,
    const std::function<void(int64_t, int64_t)>& progress_cb
) {
    out_sha256.clear();
    out_error.clear();

#ifdef _WIN32
    std::string cur_url = full_url;
    const std::wstring wdest = hifi_utf8_to_wide(dest_path);
    std::ofstream ofs(fs::path(wdest), std::ios::binary | std::ios::trunc);
    if (!ofs.is_open()) {
        out_error = "No se pudo crear archivo temporal";
        return false;
    }

    BCRYPT_ALG_HANDLE hAlg = nullptr;
    BCRYPT_HASH_HANDLE hHash = nullptr;
    bool hash_ok = (BCryptOpenAlgorithmProvider(&hAlg, BCRYPT_SHA256_ALGORITHM, nullptr, 0) == 0);
    if (hash_ok) {
        hash_ok = (BCryptCreateHash(hAlg, &hHash, nullptr, 0, nullptr, 0, 0) == 0);
    }

    auto cleanup_hash = [&]() {
        if (hHash) { BCryptDestroyHash(hHash); hHash = nullptr; }
        if (hAlg) { BCryptCloseAlgorithmProvider(hAlg, 0); hAlg = nullptr; }
    };

    HINTERNET hSession = WinHttpOpen(L"KAIROPlayer/0.2.0-alpha", WINHTTP_ACCESS_TYPE_DEFAULT_PROXY,
                                     WINHTTP_NO_PROXY_NAME, WINHTTP_NO_PROXY_BYPASS, 0);
    if (!hSession) {
        cleanup_hash();
        out_error = "WinHttpOpen fallo";
        return false;
    }
    WinHttpSetTimeouts(hSession, 10000, 10000, 15000, 60000);

    bool success = false;
    for (int hop = 0; hop < 6; ++hop) {
        std::wstring wurl = hifi_utf8_to_wide(cur_url);
        URL_COMPONENTS uc{};
        uc.dwStructSize = sizeof(uc);
        wchar_t host[256]{};
        wchar_t path[4096]{};
        uc.lpszHostName     = host;
        uc.dwHostNameLength = 256;
        uc.lpszUrlPath      = path;
        uc.dwUrlPathLength  = 4096;
        if (!WinHttpCrackUrl(wurl.c_str(), 0, 0, &uc)) {
            out_error = "URL invalida";
            break;
        }

        HINTERNET hConnect = WinHttpConnect(hSession, host, uc.nPort, 0);
        if (!hConnect) { out_error = "No se pudo conectar"; break; }

        DWORD flags = (uc.nScheme == INTERNET_SCHEME_HTTPS) ? WINHTTP_FLAG_SECURE : 0;
        HINTERNET hRequest = WinHttpOpenRequest(hConnect, L"GET", path, nullptr,
                                                WINHTTP_NO_REFERER, WINHTTP_DEFAULT_ACCEPT_TYPES, flags);
        if (!hRequest) { WinHttpCloseHandle(hConnect); out_error = "WinHttpOpenRequest fallo"; break; }

        DWORD disable_redir = WINHTTP_DISABLE_REDIRECTS;
        WinHttpSetOption(hRequest, WINHTTP_OPTION_DISABLE_FEATURE, &disable_redir, sizeof(disable_redir));

        BOOL ok = WinHttpSendRequest(hRequest, WINHTTP_NO_ADDITIONAL_HEADERS, 0, WINHTTP_NO_REQUEST_DATA, 0, 0, 0);
        if (ok) ok = WinHttpReceiveResponse(hRequest, nullptr);
        if (!ok) {
            WinHttpCloseHandle(hRequest);
            WinHttpCloseHandle(hConnect);
            out_error = "Error de red descargando actualizacion";
            break;
        }

        DWORD status = 0, slen = sizeof(status);
        WinHttpQueryHeaders(hRequest, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                            WINHTTP_HEADER_NAME_BY_INDEX, &status, &slen, WINHTTP_NO_HEADER_INDEX);

        if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
            DWORD llen = 0;
            WinHttpQueryHeaders(hRequest, WINHTTP_QUERY_LOCATION, WINHTTP_HEADER_NAME_BY_INDEX, nullptr, &llen, WINHTTP_NO_HEADER_INDEX);
            std::wstring wloc(llen / sizeof(wchar_t), L'\0');
            if (llen > 0 && WinHttpQueryHeaders(hRequest, WINHTTP_QUERY_LOCATION, WINHTTP_HEADER_NAME_BY_INDEX, &wloc[0], &llen, WINHTTP_NO_HEADER_INDEX)) {
                while (!wloc.empty() && wloc.back() == L'\0') wloc.pop_back();
                cur_url = hifi_wide_to_utf8(wloc);
                WinHttpCloseHandle(hRequest);
                WinHttpCloseHandle(hConnect);
                continue;
            }
            WinHttpCloseHandle(hRequest);
            WinHttpCloseHandle(hConnect);
            out_error = "Redireccion sin Location";
            break;
        }

        if (status != 200) {
            WinHttpCloseHandle(hRequest);
            WinHttpCloseHandle(hConnect);
            out_error = "HTTP " + std::to_string(status);
            break;
        }

        DWORD content_len = 0, cl_sz = sizeof(content_len);
        WinHttpQueryHeaders(hRequest, WINHTTP_QUERY_CONTENT_LENGTH | WINHTTP_QUERY_FLAG_NUMBER,
                            WINHTTP_HEADER_NAME_BY_INDEX, &content_len, &cl_sz, WINHTTP_NO_HEADER_INDEX);

        int64_t total = static_cast<int64_t>(content_len);
        int64_t got = 0;
        std::vector<uint8_t> buf(32768);
        DWORD rd = 0;
        while (WinHttpReadData(hRequest, buf.data(), static_cast<DWORD>(buf.size()), &rd) && rd > 0) {
            ofs.write(reinterpret_cast<const char*>(buf.data()), rd);
            if (hash_ok) {
                BCryptHashData(hHash, buf.data(), rd, 0);
            }
            got += static_cast<int64_t>(rd);
            if (progress_cb) progress_cb(got, total);
        }
        ofs.close();
        success = (got > 0);
        WinHttpCloseHandle(hRequest);
        WinHttpCloseHandle(hConnect);
        break;
    }

    WinHttpCloseHandle(hSession);
    if (success && hash_ok) {
        uint8_t digest[32]{};
        if (BCryptFinishHash(hHash, digest, sizeof(digest), 0) == 0) {
            char hex[65]{};
            for (int i = 0; i < 32; ++i) std::snprintf(hex + i * 2, 3, "%02x", digest[i]);
            out_sha256 = hex;
        }
    }
    cleanup_hash();
    if (!success) {
        std::error_code ec;
        fs::remove(dest_path, ec);
        if (out_error.empty()) out_error = "Descarga vacia o interrumpida";
    }
    return success;
#else
    CURL* curl = curl_easy_init();
    if (!curl) { out_error = "curl_easy_init fallo"; return false; }
    FILE* fp = std::fopen(dest_path.c_str(), "wb");
    if (!fp) { curl_easy_cleanup(curl); out_error = "No se pudo abrir archivo destino"; return false; }
    struct WriteCtx {
        FILE* fp;
        int64_t got;
        const std::function<void(int64_t, int64_t)>* cb;
    } wctx{fp, 0, &progress_cb};
    auto wcb = +[](char* ptr, size_t size, size_t nmemb, void* ud) -> size_t {
        auto* c = static_cast<WriteCtx*>(ud);
        size_t n = std::fwrite(ptr, size, nmemb, c->fp);
        c->got += static_cast<int64_t>(n * size);
        if (c->cb && *c->cb) (*c->cb)(c->got, 0);
        return n * size;
    };
    curl_easy_setopt(curl, CURLOPT_URL, full_url.c_str());
    curl_easy_setopt(curl, CURLOPT_USERAGENT, "KAIROPlayer/0.2.0-alpha");
    curl_easy_setopt(curl, CURLOPT_FOLLOWLOCATION, 1L);
    curl_easy_setopt(curl, CURLOPT_TIMEOUT_MS, 120000L);
    curl_easy_setopt(curl, CURLOPT_NOSIGNAL, 1L);
    curl_easy_setopt(curl, CURLOPT_WRITEFUNCTION, wcb);
    curl_easy_setopt(curl, CURLOPT_WRITEDATA, &wctx);
    CURLcode res = curl_easy_perform(curl);
    long code = 0;
    curl_easy_getinfo(curl, CURLINFO_RESPONSE_CODE, &code);
    std::fclose(fp);
    curl_easy_cleanup(curl);
    if (res != CURLE_OK || code != 200 || wctx.got <= 0) {
        std::error_code ec;
        fs::remove(dest_path, ec);
        out_error = (res != CURLE_OK) ? curl_easy_strerror(res) : ("HTTP " + std::to_string(code));
        return false;
    }
    return true;
#endif
}

json AppBackend::build_update_status_json() const {
    std::lock_guard<std::mutex> lk(update_mutex_);
    double progress = 0.0;
    if (update_state_.assetSizeBytes > 0) {
        progress = std::clamp(static_cast<double>(update_state_.downloadedBytes) / static_cast<double>(update_state_.assetSizeBytes), 0.0, 1.0);
    }
    return {
        {"currentVersion", update_state_.currentVersion},
        {"latestVersion", update_state_.latestVersion},
        {"hasUpdate", update_state_.hasUpdate},
        {"checking", update_state_.checking},
        {"downloading", update_state_.downloading},
        {"progress", progress},
        {"assetName", update_state_.assetName},
        {"assetUrl", update_state_.assetUrl},
        {"expectedSha256", update_state_.expectedSha256},
        {"assetSizeBytes", update_state_.assetSizeBytes},
        {"downloadedBytes", update_state_.downloadedBytes},
        {"downloadedPath", update_state_.downloadedPath},
        {"releasePageUrl", update_state_.releasePageUrl},
        {"statusMessage", update_state_.statusMessage},
        {"error", update_state_.error}
    };
}

void AppBackend::start_update_check() {
    {
        std::lock_guard<std::mutex> lk(update_mutex_);
        if (update_state_.checking || update_state_.downloading) return;
        update_state_.checking = true;
        update_state_.error.clear();
        update_state_.statusMessage = "Comprobando GitHub Releases...";
    }

    std::thread([this]() {
        const std::string latest_url = std::string("https://api.github.com/repos/") + kGithubRepo + "/releases/latest";
        const std::string list_url   = std::string("https://api.github.com/repos/") + kGithubRepo + "/releases?per_page=3";
        std::vector<uint8_t> resp;
        int status = 0;
        const std::string hdr = "Accept: application/vnd.github+json\r\n";
        bool ok = winhttp_request("GET", latest_url, "", "", resp, status, 8000, hdr);
        json rel;
        if (ok && status == 200) {
            rel = json::parse(resp.begin(), resp.end(), nullptr, false);
        }
        if (rel.is_discarded() || !rel.is_object() || !rel.contains("tag_name")) {
            resp.clear(); status = 0;
            ok = winhttp_request("GET", list_url, "", "", resp, status, 8000, hdr);
            if (ok && status == 200) {
                json arr = json::parse(resp.begin(), resp.end(), nullptr, false);
                if (arr.is_array() && !arr.empty() && arr[0].is_object()) {
                    rel = arr[0];
                }
            }
        }

        std::lock_guard<std::mutex> lk(update_mutex_);
        update_state_.checking = false;
        if (!rel.is_object() || !rel.contains("tag_name")) {
            update_state_.error = "No se pudo consultar GitHub Releases (HTTP " + std::to_string(status) + ")";
            update_state_.statusMessage = "Error comprobando actualizaciones";
            return;
        }

        std::string tag = rel.value("tag_name", "");
        std::string latest = tag;
        if (!latest.empty() && (latest[0] == 'v' || latest[0] == 'V')) latest.erase(latest.begin());
        update_state_.latestVersion = latest;
        update_state_.releasePageUrl = rel.value("html_url", std::string("https://github.com/") + kGithubRepo + "/releases");

        const std::string wanted = expected_platform_asset_name();
        std::string found_name, found_url, found_sha;
        int64_t found_size = 0;
        if (rel.contains("assets") && rel["assets"].is_array()) {
            for (const auto& a : rel["assets"]) {
                std::string nm = a.value("name", "");
                if (to_lower_ascii(nm) == to_lower_ascii(wanted)) {
                    found_name = nm;
                    found_url  = a.value("browser_download_url", "");
                    found_size = a.value("size", int64_t(0));
                    std::string digest = a.value("digest", "");
                    if (digest.rfind("sha256:", 0) == 0) {
                        found_sha = to_lower_ascii(digest.substr(7));
                    }
                    break;
                }
            }
        }

        update_state_.assetName = found_name;
        update_state_.assetUrl = found_url;
        update_state_.assetSizeBytes = found_size;
        update_state_.expectedSha256 = found_sha;
        update_state_.hasUpdate = is_newer_semver(latest, kAppVersion) && !found_url.empty();

        if (update_state_.hasUpdate) {
            update_state_.statusMessage = "Nueva version disponible: v" + latest + " (" + found_name + ")";
        } else if (!latest.empty()) {
            update_state_.statusMessage = "Estas al dia (v" + std::string(kAppVersion) + ")";
        } else {
            update_state_.statusMessage = "No hay paquete para esta plataforma en la release";
        }
    }).detach();
}

void AppBackend::start_update_install() {
    std::string url, name, expected_sha;
    {
        std::lock_guard<std::mutex> lk(update_mutex_);
        if (update_state_.downloading || update_state_.assetUrl.empty() || update_state_.assetName.empty()) return;
        url = update_state_.assetUrl;
        name = update_state_.assetName;
        expected_sha = update_state_.expectedSha256;
        update_state_.downloading = true;
        update_state_.downloadedBytes = 0;
        update_state_.error.clear();
        update_state_.statusMessage = "Descargando " + name + "...";
    }

    std::thread([this, url, name, expected_sha]() {
#ifdef _WIN32
        fs::path dir = fs::temp_directory_path() / "kairo_updates";
#else
        const char* home = std::getenv("HOME");
        fs::path dir = fs::path(home ? home : "/tmp") / "Downloads";
#endif
        std::error_code ec;
        fs::create_directories(dir, ec);
        std::string safe = safe_cache_filename(name);
        if (safe.empty()) safe = "KAIROPlayer-update";
        fs::path dest = dir / safe;

        std::string actual_sha, err;
        bool ok = download_url_to_file(
            url, dest.string(), actual_sha, err,
            [this](int64_t got, int64_t total) {
                std::lock_guard<std::mutex> lk(update_mutex_);
                update_state_.downloadedBytes = got;
                if (total > 0) update_state_.assetSizeBytes = total;
                update_state_.statusMessage = "Descargando... " + std::to_string(got / 1024) + " KB";
            }
        );

        bool sha_mismatch = false;
        if (ok && !expected_sha.empty() && !actual_sha.empty() && to_lower_ascii(actual_sha) != to_lower_ascii(expected_sha)) {
            sha_mismatch = true;
            ok = false;
            err = "SHA-256 invalido (archivo descartado por seguridad)";
            fs::remove(dest, ec);
        }

        std::string path_str = dest.string();
        bool launched = false;
        if (ok) {
#ifdef _WIN32
            if (hooks_.on_launch_installer) {
                launched = hooks_.on_launch_installer(path_str, "/SILENT /CLOSEAPPLICATIONS /RESTARTAPPLICATIONS");
            }
#endif
        }

        std::lock_guard<std::mutex> lk(update_mutex_);
        update_state_.downloading = false;
        if (!ok) {
            update_state_.error = err.empty() ? (sha_mismatch ? "SHA-256 invalido" : "Error descargando") : err;
            update_state_.statusMessage = "Fallo en la actualizacion";
            return;
        }
        update_state_.downloadedPath = path_str;
#ifdef _WIN32
        update_state_.statusMessage = launched
            ? "Instalador verificado (SHA-256 OK). Actualizando..."
            : "Descarga verificada en: " + path_str;
#else
        update_state_.statusMessage = "Descargado en " + path_str + " (extrae el .tar.gz para actualizar)";
#endif
    }).detach();
}

// ── Reproducción local + delegación HiFi Connect ──────────────────────

bool AppBackend::play_track_by_id(const std::string& track_id, const std::vector<std::string>& queue_ids) {
    TrackRecord tr;
    if (!library_.find_track_by_id(track_id, tr)) return false;

    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        controlling_remote_ = false;
    }

    std::vector<TrackRecord> new_q;
    if (!queue_ids.empty()) {
        for (const auto& qid : queue_ids) {
            TrackRecord qt;
            if (library_.find_track_by_id(qid, qt)) new_q.push_back(std::move(qt));
        }
    } else {
        new_q = library_.get_tracks_snapshot();
    }
    int idx = 0;
    bool found = false;
    for (size_t i = 0; i < new_q.size(); ++i) {
        if (new_q[i].id == tr.id) { idx = static_cast<int>(i); found = true; break; }
    }
    if (!found) { new_q.insert(new_q.begin(), tr); idx = 0; }

    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        original_queue_ = new_q;
        queue_ = std::move(new_q);
        queue_index_ = idx;
        if (shuffle_mode_ != "OFF" && queue_.size() > 1) {
            rebuild_shuffled_queue_locked(tr.id, shuffle_mode_ == "SMART", false);
        }
    }
    return play_local_track(tr, 0);
}

bool AppBackend::play_local_track(const TrackRecord& track, int sacd_idx, bool seamless, int cue_idx) {
    hifi::log::set_crash_context(track.filePath);
    LOGI("Playing track: '%s' [%s] (%s)",
         LibraryManager::sanitize_utf8(track.title).c_str(),
         track.extension.c_str(),
         LibraryManager::sanitize_utf8(track.filePath).c_str());
    library_.record_track_played(track.id);
    apply_replay_gain_for_track(track);

    std::string audio_path = track.filePath;
    CueSheetInfo parsed_cue{};
    bool is_cue = false;
    double cue_seek_sec = 0.0;
    if (track.isCueSheet || track.extension == "cue") {
        if (LibraryManager::parse_cue_sheet(track.filePath, parsed_cue)) {
            is_cue = true;
            audio_path = parsed_cue.audioPath;
            cue_idx = std::clamp(cue_idx, 0, static_cast<int>(parsed_cue.tracks.size()) - 1);
            cue_seek_sec = parsed_cue.tracks[cue_idx].startSeconds;
        }
    }

    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        current_track_ = track;
        has_current_track_ = true;
        is_live_radio_ = false;
        radio_favicon_url_.clear();
        last_handled_ended_id_.clear();
        staged_gapless_id_.clear();
        has_active_cue_ = is_cue;
        active_cue_ = parsed_cue;
        active_cue_index_ = cue_idx;
    }

    if (sacd_idx == 0 && track.sacdTrackIndex > 0) {
        sacd_idx = track.sacdTrackIndex;
    }
    bool ok = engine_.play_file(audio_path, sacd_idx, seamless && !is_cue);
    if (ok) {
        if (is_cue && cue_seek_sec > 0.1) engine_.seek_seconds(cue_seek_sec);
        std::string title = track.title;
        std::string artist = track.artist;
        double dur = track.durationMs / 1000.0;
        std::string cache_key = track.id;

        if (is_cue && cue_idx < static_cast<int>(parsed_cue.tracks.size())) {
            title  = parsed_cue.tracks[cue_idx].title;
            artist = parsed_cue.tracks[cue_idx].performer;
            dur    = parsed_cue.tracks[cue_idx].durationSeconds;
            cache_key = track.id + "#cue_" + std::to_string(cue_idx);
        } else if (track.isSacdIso) {
            std::string sj_raw = engine_.get_sacd_album_json();
            if (!sj_raw.empty()) {
                try {
                    json sj = json::parse(sj_raw);
                    int aidx = sj.value("activeTrackIndex", 0);
                    if (sj.contains("tracks") && aidx < static_cast<int>(sj["tracks"].size())) {
                        auto& st = sj["tracks"][aidx];
                        if (!st.value("title", "").empty()) title = st.value("title", "");
                        if (!st.value("performer", "").empty()) artist = st.value("performer", "");
                        else if (!sj.value("albumArtist", "").empty()) artist = sj.value("albumArtist", "");
                        dur = st.value("durationSeconds", dur);
                        cache_key = track.id + "#sacd_" + std::to_string(aidx);
                    }
                } catch (...) {}
            }
        }
        if (!seamless && !track.isCueSheet && !track.isSacdIso && dur >= 600.0) {
            double resume_sec = 0.0;
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                auto it = saved_positions_.find(track.id);
                if (it != saved_positions_.end() && it->second > 5.0 && it->second < dur - 10.0) {
                    resume_sec = std::max(0.0, it->second - 3.0);
                }
            }
            if (resume_sec > 0.0) engine_.seek_seconds(resume_sec);
        }
        load_lyrics_async(track, title, artist, dur, cache_key);
        update_discord_presence_now();
        std::thread([this, tid = track.id, title, artist, alb = track.album, dur]() {
            try {
                lastfm_.on_track_started(tid, title, artist, alb, static_cast<int64_t>(dur),
                    [](const std::string& url, const std::string& form, std::string& resp_str) {
                        std::vector<uint8_t> r; int sc = 0;
                        bool ok2 = AppBackend::winhttp_request("POST", url, form, "application/x-www-form-urlencoded", r, sc, 4500);
                        resp_str.assign(r.begin(), r.end());
                        return ok2 && sc == 200;
                    });
            } catch (...) {}
        }).detach();
    }
    return ok;
}

bool AppBackend::select_cue_track(int cue_idx) {
    CueSheetInfo cue;
    TrackRecord cur;
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        if (!has_active_cue_ || cue_idx < 0 || cue_idx >= static_cast<int>(active_cue_.tracks.size())) return false;
        active_cue_index_ = cue_idx;
        cue = active_cue_;
        cur = current_track_;
    }
    bool ok = engine_.seek_seconds(cue.tracks[cue_idx].startSeconds);
    if (ok) {
        load_lyrics_async(cur, cue.tracks[cue_idx].title, cue.tracks[cue_idx].performer,
                          cue.tracks[cue_idx].durationSeconds, cur.id + "#cue_" + std::to_string(cue_idx));
        update_discord_presence_now();
    }
    return ok;
}

void AppBackend::toggle_play_pause() {
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            std::thread([this, peer]() { send_remote_command(peer, "toggle"); poll_remote_peer(); }).detach();
            return;
        }
    }
    auto st = engine_.get_status();
    if (st.state == hifi::win::PlaybackState::PLAYING) {
        engine_.set_paused(true);
        bool persist_pos = false;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            paused_at_ms_ = now_ms();
            if (has_current_track_ && st.duration_seconds >= 600.0 && st.position_seconds > 5.0) {
                saved_positions_[current_track_.id] = st.position_seconds;
                persist_pos = true;
            }
        }
        if (persist_pos) save_integrations_config();
        update_discord_presence_now();
    } else if (st.state == hifi::win::PlaybackState::PAUSED) {
        double rewind_to = -1.0;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (smart_rewind_enabled_ && paused_at_ms_ > 0 && (now_ms() - paused_at_ms_) >= 15000 && st.position_seconds > 2.0) {
                rewind_to = std::max(0.0, st.position_seconds - 5.0);
            }
            paused_at_ms_ = 0;
        }
        if (rewind_to >= 0.0) engine_.seek_seconds(rewind_to);
        engine_.set_paused(false);
        update_discord_presence_now();
    } else {
        TrackRecord tr;
        bool has = false;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (has_current_track_) { tr = current_track_; has = true; }
        }
        if (has) play_local_track(tr, 0);
        else {
            auto all = library_.get_tracks_snapshot();
            if (!all.empty()) play_track_by_id(all.front().id);
        }
    }
}

void AppBackend::skip_next() {
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            std::thread([this, peer]() { send_remote_command(peer, "next"); hifi_sleep_ms(160); poll_remote_peer(); }).detach();
            return;
        }
    }
    // Revisar si es SACD ISO legacy (no expandido en biblioteca) con más pistas
    bool cur_is_expanded_sacd = false;
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        cur_is_expanded_sacd = has_current_track_ && current_track_.sacdTrackIndex >= 0;
    }
    if (!cur_is_expanded_sacd) {
        std::string sj_raw = engine_.get_sacd_album_json();
        if (!sj_raw.empty()) {
            try {
                json sj = json::parse(sj_raw);
                int aidx = sj.value("activeTrackIndex", 0);
                int total = static_cast<int>(sj["tracks"].size());
                if (aidx + 1 < total && engine_.select_sacd_track(aidx + 1)) {
                    TrackRecord cur;
                    { std::lock_guard<std::mutex> lk(state_mutex_); cur = current_track_; }
                    auto& st = sj["tracks"][aidx + 1];
                    load_lyrics_async(cur, st.value("title", cur.title),
                                      st.value("performer", sj.value("albumArtist", cur.artist)),
                                      st.value("durationSeconds", 0.0),
                                      cur.id + "#sacd_" + std::to_string(aidx + 1));
                    return;
                }
            } catch (...) {}
        }
    }

    TrackRecord next_tr;
    bool has_next = false;
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        if (!up_next_queue_.empty()) {
            next_tr = up_next_queue_.front();
            up_next_queue_.erase(up_next_queue_.begin());
            int insert_pos = std::clamp(queue_index_ + 1, 0, static_cast<int>(queue_.size()));
            queue_.insert(queue_.begin() + insert_pos, next_tr);
            queue_index_ = insert_pos;
            has_next = true;
        } else if (!queue_.empty()) {
            int n = static_cast<int>(queue_.size());
            int next_idx = queue_index_;
            if (queue_index_ + 1 < n) {
                next_idx = queue_index_ + 1;
            } else if (repeat_mode_ == "ALL") {
                next_idx = 0;
            } else {
                return;
            }
            queue_index_ = next_idx;
            next_tr = queue_[next_idx];
            has_next = true;
        }
    }
    if (has_next) play_local_track(next_tr, 0);
}

void AppBackend::skip_previous() {
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            std::thread([this, peer]() { send_remote_command(peer, "prev"); hifi_sleep_ms(160); poll_remote_peer(); }).detach();
            return;
        }
    }
    if (engine_.get_status().position_seconds > 4.0) {
        engine_.seek_seconds(0.0);
        return;
    }
    TrackRecord prev_tr;
    bool has_prev = false;
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        if (!queue_.empty()) {
            if (queue_index_ > 0) {
                queue_index_ -= 1;
                prev_tr = queue_[queue_index_];
                has_prev = true;
            } else if (repeat_mode_ == "ALL") {
                queue_index_ = static_cast<int>(queue_.size()) - 1;
                prev_tr = queue_[queue_index_];
                has_prev = true;
            }
        }
    }
    if (has_prev) play_local_track(prev_tr, 0);
    else engine_.seek_seconds(0.0);
}

void AppBackend::seek_seconds(double sec) {
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            int64_t ms = static_cast<int64_t>(std::max(0.0, sec) * 1000.0);
            if (remote_snapshot_.is_object()) {
                remote_snapshot_["positionMs"] = ms;
            }
            std::thread([this, peer, ms]() {
                send_remote_command(peer, "seek", {{"positionMs", ms}});
                hifi_sleep_ms(150);
                poll_remote_peer();
            }).detach();
            return;
        }
    }
    engine_.seek_seconds(sec);
    update_discord_presence_now();
}

void AppBackend::set_volume(int pct) {
    int c = std::clamp(pct, 0, 100);
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            if (remote_snapshot_.is_object()) {
                remote_snapshot_["volumePercent"] = c;
                remote_snapshot_["muted"] = (c == 0);
            }
            std::thread([this, peer, c]() { send_remote_command(peer, "setVolume", {{"percent", c}}); }).detach();
            return;
        }
    }
    engine_.set_volume_percent(c);
}

void AppBackend::toggle_mute() {
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            std::thread([this, peer]() { send_remote_command(peer, "toggleMute"); poll_remote_peer(); }).detach();
            return;
        }
    }
    engine_.set_muted(!engine_.get_status().muted);
}

void AppBackend::rebuild_shuffled_queue_locked(const std::string& current_id, bool smart, bool preserve_history) {
    if (queue_.size() <= 1) return;
    static thread_local std::mt19937 rng{std::random_device{}()};

    auto smart_spread = [&](std::vector<TrackRecord>& pool, const std::string& prev_artist) {
        std::shuffle(pool.begin(), pool.end(), rng);
        if (!smart || pool.size() <= 2) return;
        std::string last_art = prev_artist;
        for (size_t i = 0; i < pool.size(); ++i) {
            if (!last_art.empty() && pool[i].artist == last_art) {
                for (size_t j = i + 1; j < pool.size(); ++j) {
                    if (pool[j].artist != last_art) {
                        std::swap(pool[i], pool[j]);
                        break;
                    }
                }
            }
            last_art = pool[i].artist;
        }
    };

    if (preserve_history && queue_index_ >= 0 && queue_index_ < static_cast<int>(queue_.size())) {
        std::vector<TrackRecord> tail(queue_.begin() + queue_index_ + 1, queue_.end());
        smart_spread(tail, queue_[queue_index_].artist);
        queue_.erase(queue_.begin() + queue_index_ + 1, queue_.end());
        queue_.insert(queue_.end(), tail.begin(), tail.end());
        return;
    }

    std::vector<TrackRecord> base = !original_queue_.empty() ? original_queue_ : queue_;
    TrackRecord cur{};
    bool has_cur = false;
    std::vector<TrackRecord> rest;
    rest.reserve(base.size());
    for (const auto& t : base) {
        if (!has_cur && !current_id.empty() && t.id == current_id) {
            cur = t;
            has_cur = true;
        } else {
            rest.push_back(t);
        }
    }
    smart_spread(rest, has_cur ? cur.artist : "");
    queue_.clear();
    queue_.reserve(base.size());
    if (has_cur) {
        queue_.push_back(std::move(cur));
        queue_index_ = 0;
    } else {
        queue_index_ = rest.empty() ? -1 : 0;
    }
    queue_.insert(queue_.end(), rest.begin(), rest.end());
}

void AppBackend::cycle_shuffle() {
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            std::thread([this, peer]() { send_remote_command(peer, "cycleShuffle"); poll_remote_peer(); }).detach();
            return;
        }
    }
    std::lock_guard<std::mutex> lk(state_mutex_);
    std::string cur_id = has_current_track_ ? current_track_.id : "";
    if (shuffle_mode_ == "OFF") {
        shuffle_mode_ = "NORMAL";
        if (original_queue_.empty()) original_queue_ = queue_;
        rebuild_shuffled_queue_locked(cur_id, false, false);
    } else if (shuffle_mode_ == "NORMAL") {
        shuffle_mode_ = "SMART";
        rebuild_shuffled_queue_locked(cur_id, true, true);
    } else {
        shuffle_mode_ = "OFF";
        if (!original_queue_.empty()) {
            queue_ = original_queue_;
            int found_idx = 0;
            for (size_t i = 0; i < queue_.size(); ++i) {
                if (queue_[i].id == cur_id) { found_idx = static_cast<int>(i); break; }
            }
            queue_index_ = queue_.empty() ? -1 : found_idx;
        }
    }
}

void AppBackend::cycle_repeat() {
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) {
            auto peer = active_remote_;
            std::thread([this, peer]() { send_remote_command(peer, "cycleRepeat"); poll_remote_peer(); }).detach();
            return;
        }
    }
    std::lock_guard<std::mutex> lk(state_mutex_);
    if (repeat_mode_ == "OFF") repeat_mode_ = "ALL";
    else if (repeat_mode_ == "ALL") repeat_mode_ = "ONE";
    else repeat_mode_ = "OFF";
}

// ── Letras Sincronizadas LRCLIB + .lrc local ──────────────────────────

bool AppBackend::parse_lrc(const std::string& raw, std::vector<LyricLineItem>& out) {
    out.clear();
    static const std::regex rx(R"(\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\])");
    static const std::regex offset_rx(R"(\[offset\s*:\s*([+-]?\d+)\])", std::regex::icase);
    int64_t lrc_offset_ms = 0;
    std::smatch om;
    if (std::regex_search(raw, om, offset_rx)) {
        try { lrc_offset_ms = std::stoll(om[1].str()); } catch (...) {}
    }
    std::istringstream iss(raw);
    std::string line;
    while (std::getline(iss, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        std::vector<int64_t> times;
        auto begin = std::sregex_iterator(line.begin(), line.end(), rx);
        auto end   = std::sregex_iterator();
        for (auto it = begin; it != end; ++it) {
            int64_t m = std::stoll((*it)[1].str());
            int64_t s = std::stoll((*it)[2].str());
            int64_t ms = 0;
            if ((*it)[3].matched) {
                std::string f = (*it)[3].str();
                if (f.size() == 1) ms = std::stoll(f) * 100;
                else if (f.size() == 2) ms = std::stoll(f) * 10;
                else ms = std::stoll(f.substr(0, 3));
            }
            times.push_back(m * 60000 + s * 1000 + ms);
        }
        if (times.empty()) continue;
        std::string text = std::regex_replace(line, rx, "");
        while (!text.empty() && text.front() == ' ') text.erase(text.begin());
        while (!text.empty() && text.back() == ' ') text.pop_back();
        // Conservar timestamps vacíos como marcadores de pausa instrumental (evitando duplicados al inicio)
        if (text.empty() && out.empty()) continue;
        for (int64_t t : times) out.push_back({std::max<int64_t>(0, t + lrc_offset_ms), text});
    }
    std::sort(out.begin(), out.end(), [](const auto& a, const auto& b) { return a.t < b.t; });
    return !out.empty();
}

json AppBackend::search_lrclib(const std::string& title, const std::string& artist) {
    std::string q = clean_lyrics_query(title);
    std::string a = clean_lyrics_query(artist);
    if (!a.empty() && normalize_cmp(a) != "unknown artist") {
        if (!q.empty()) q += " ";
        q += a;
    }
    if (q.empty()) return json::array();

    std::vector<uint8_t> resp;
    int status = 0;
    if (!winhttp_request("GET", "https://lrclib.net/api/search?q=" + url_encode(q), "", "", resp, status, 6000) || status != 200) {
        return json::array();
    }
    try {
        return json::parse(resp.begin(), resp.end());
    } catch (...) {
        return json::array();
    }
}

void AppBackend::load_lyrics_async(const TrackRecord& track, const std::string& title, const std::string& artist, double dur_sec, const std::string& cache_key) {
    uint64_t gen = ++lyrics_gen_;
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        lyrics_lines_.clear();
        lyrics_synced_ = false;
        lyrics_loading_ = true;
        lyrics_cache_key_ = cache_key;
        lyrics_source_.clear();
    }

    std::thread([this, gen, track, title, artist, dur_sec, cache_key]() {
        try {
        std::vector<LyricLineItem> lines;
        bool synced = false;
        std::string source;

        // 1. Archivo .lrc local junto a la canción
        if (!track.isSacdIso) {
            fs::path lrc_path = hifi_fs_path(track.filePath).replace_extension(".lrc");
            if (std::ifstream f(lrc_path); f.is_open()) {
                std::string raw((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
                if (parse_lrc(raw, lines)) { synced = true; source = "Local .lrc"; }
            }
        }

        // 2. Caché persistente en ~/.hifi_dac_player/lyrics_cache
        fs::path cdir = hifi_fs_path(library_.data_dir()) / "lyrics_cache";
        std::error_code ec;
        fs::create_directories(cdir, ec);
        fs::path cfile = cdir / hifi_fs_path(safe_cache_filename(cache_key) + ".json");
        if (lines.empty()) {
            if (std::ifstream f(cfile); f.is_open()) {
                try {
                    json o = json::parse(f);
                    if (o.value("v", 0) >= 3) {
                        std::string sy = o.value("syncedLyrics", "");
                        std::string pl = o.value("plainLyrics", "");
                        if (!sy.empty() && parse_lrc(sy, lines)) { synced = true; source = "LRCLIB (Cached)"; }
                        else if (!pl.empty()) {
                            std::istringstream iss(pl);
                            std::string ln; int64_t idx = 0;
                            while (std::getline(iss, ln)) {
                                if (!ln.empty() && ln.back() == '\r') ln.pop_back();
                                if (!ln.empty()) lines.push_back({idx++, ln});
                            }
                            synced = false; source = "LRCLIB (Cached)";
                        }
                    }
                } catch (...) {}
            }
        }

        // 3. Búsqueda automática inteligente en LRCLIB (1ro exacto /api/get con álbum+duración, 2do /api/search multi-señal)
        if (lines.empty()) {
            std::string ct_q = clean_lyrics_query(title);
            std::string ca_q = clean_lyrics_query(artist);
            std::string calb_q = clean_lyrics_query(track.album);
            if (!ct_q.empty() && !ca_q.empty() && normalize_cmp(ca_q) != "unknown artist") {
                std::string gurl = "https://lrclib.net/api/get?track_name=" + url_encode(ct_q) + "&artist_name=" + url_encode(ca_q);
                if (!calb_q.empty()) gurl += "&album_name=" + url_encode(calb_q);
                if (dur_sec > 5.0) gurl += "&duration=" + std::to_string(static_cast<int>(std::lround(dur_sec)));
                std::vector<uint8_t> gresp; int gsc = 0;
                if (winhttp_request("GET", gurl, "", "", gresp, gsc, 5000) && gsc == 200) {
                    try {
                        json obj = json::parse(gresp.begin(), gresp.end());
                        std::string sy = obj.contains("syncedLyrics") && obj["syncedLyrics"].is_string() ? obj["syncedLyrics"].get<std::string>() : "";
                        if (!sy.empty() && parse_lrc(sy, lines)) {
                            synced = true; source = "LRCLIB Exact";
                            json to_save = {{"v", 3}, {"syncedLyrics", sy}, {"plainLyrics", obj.value("plainLyrics", "")}, {"source", "LRCLIB"}};
                            if (std::ofstream of(cfile); of.is_open()) of << to_save.dump(-1, ' ', false, json::error_handler_t::replace);
                        }
                    } catch (...) {}
                }
            }
        }
        if (lines.empty()) {
            json arr = search_lrclib(title, artist);
            if (arr.is_array() && !arr.empty()) {
                std::string tn = normalize_cmp(clean_lyrics_query(title));
                std::string an = normalize_cmp(clean_lyrics_query(artist));
                std::string albn = normalize_cmp(clean_lyrics_query(track.album));
                std::string local_raw = normalize_cmp(title + " " + track.album);
                static const char* kEditions[] = {
                    "live", "acoustic", "remix", "radio edit", "single edit",
                    "instrumental", "orchestral", "demo", "karaoke", "tribute", "cover"
                };
                double best_score = -1e9;
                const json* best = nullptr;
                for (const auto& c : arr) {
                    if (!c.is_object()) continue;
                    std::string sy = c.contains("syncedLyrics") && c["syncedLyrics"].is_string() ? c["syncedLyrics"].get<std::string>() : "";
                    std::string pl = c.contains("plainLyrics") && c["plainLyrics"].is_string() ? c["plainLyrics"].get<std::string>() : "";
                    if (sy.empty() && pl.empty()) continue;
                    double sc = sy.empty() ? 0.0 : 35.0;
                    std::string ct_raw = (c.contains("trackName") && c["trackName"].is_string()) ? c["trackName"].get<std::string>() : "";
                    std::string ca_raw = (c.contains("artistName") && c["artistName"].is_string()) ? c["artistName"].get<std::string>() : "";
                    std::string calb_raw = (c.contains("albumName") && c["albumName"].is_string()) ? c["albumName"].get<std::string>() : "";
                    std::string ct = normalize_cmp(ct_raw);
                    std::string ca = normalize_cmp(ca_raw);
                    std::string calb = normalize_cmp(calb_raw);
                    bool title_hit = false;
                    if (ct == tn) { sc += 50.0; title_hit = true; }
                    else if (!tn.empty() && (ct.find(tn) != std::string::npos || tn.find(ct) != std::string::npos)) { sc += 28.0; title_hit = true; }
                    if (!title_hit) continue;

                    // Artista
                    if (!an.empty() && an != "unknown artist") {
                        if (ca == an) sc += 35.0;
                        else if (ca.find(an) != std::string::npos || an.find(ca) != std::string::npos) sc += 18.0;
                        else sc -= 30.0;
                    }

                    // Álbum (desempata edición original vs Greatest Hits / Remaster)
                    if (!albn.empty() && !calb.empty()) {
                        if (calb == albn) sc += 26.0;
                        else if (calb.find(albn) != std::string::npos || albn.find(calb) != std::string::npos) sc += 14.0;
                        else sc -= 8.0;
                    }

                    // Duración continua (máximo +45 con 0s de diferencia)
                    double cdur = (c.contains("duration") && c["duration"].is_number()) ? c["duration"].get<double>() : 0.0;
                    if (dur_sec > 5.0 && cdur > 5.0) {
                        double d = std::abs(dur_sec - cdur);
                        sc += std::clamp(45.0 - d * 3.5, -75.0, 45.0);
                    }

                    // Palabras clave de edición (Live, Acoustic, Tribute, Radio Edit, etc.)
                    std::string cand_raw = normalize_cmp(ct_raw + " " + ca_raw + " " + calb_raw);
                    for (const char* kw : kEditions) {
                        bool in_local = (local_raw.find(kw) != std::string::npos);
                        bool in_cand  = (cand_raw.find(kw) != std::string::npos);
                        if (in_cand && !in_local) sc -= 55.0;
                        else if (in_cand && in_local) sc += 22.0;
                    }

                    // Sanidad de timestamps en syncedLyrics
                    if (!sy.empty()) {
                        std::vector<LyricLineItem> tmp_l;
                        if (parse_lrc(sy, tmp_l)) {
                            if (tmp_l.size() < 6) sc -= 40.0;
                            if (dur_sec > 5.0 && !tmp_l.empty() && (tmp_l.back().t / 1000.0) > dur_sec + 6.0) {
                                sc -= 80.0;
                            }
                        }
                    }

                    if (sc > best_score) { best_score = sc; best = &c; }
                }
                if (best && best_score >= 45.0) {
                    std::string sy = best->contains("syncedLyrics") && (*best)["syncedLyrics"].is_string() ? (*best)["syncedLyrics"].get<std::string>() : "";
                    std::string pl = best->contains("plainLyrics") && (*best)["plainLyrics"].is_string() ? (*best)["plainLyrics"].get<std::string>() : "";
                    json to_save = {{"v", 3}, {"syncedLyrics", sy}, {"plainLyrics", pl}, {"source", "LRCLIB"}};
                    if (std::ofstream of(cfile); of.is_open()) of << to_save.dump(-1, ' ', false, json::error_handler_t::replace);
                    if (!sy.empty() && parse_lrc(sy, lines)) { synced = true; source = "LRCLIB"; }
                    else if (!pl.empty()) {
                        std::istringstream iss(pl);
                        std::string ln; int64_t idx = 0;
                        while (std::getline(iss, ln)) {
                            if (!ln.empty() && ln.back() == '\r') ln.pop_back();
                            if (!ln.empty()) lines.push_back({idx++, ln});
                        }
                        synced = false; source = "LRCLIB";
                    }
                }
            }
        }

        if (lyrics_gen_.load() != gen) return;
        std::lock_guard<std::mutex> lk(state_mutex_);
        lyrics_lines_ = std::move(lines);
        lyrics_synced_ = synced;
        lyrics_source_ = source;
        lyrics_loading_ = false;
        } catch (const std::exception& e) {
            LOGE("load_lyrics_async exception: %s", e.what());
            if (lyrics_gen_.load() == gen) {
                std::lock_guard<std::mutex> lk(state_mutex_);
                lyrics_loading_ = false;
            }
        } catch (...) {
            if (lyrics_gen_.load() == gen) {
                std::lock_guard<std::mutex> lk(state_mutex_);
                lyrics_loading_ = false;
            }
        }
    }).detach();
}

// ── Repositorios Lossless (Archive.org + JSON custom) ─────────────────

json AppBackend::search_archive_lossless(const std::string& query) {
    std::string q = query.empty() ? "flac 24bit lossless" : query;
    std::string url = "https://archive.org/advancedsearch.php?q=" +
                      url_encode("(" + q + ") AND (format:Flac OR format:\"24bit Flac\") AND mediatype:audio") +
                      "&fl[]=identifier&fl[]=title&fl[]=creator&rows=8&page=1&output=json";
    std::vector<uint8_t> resp; int status = 0;
    if (!winhttp_request("GET", url, "", "", resp, status, 7000) || status != 200) return json::array();

    json out = json::array();
    try {
        json root = json::parse(resp.begin(), resp.end());
        auto& docs = root["response"]["docs"];
        for (size_t i = 0; i < std::min<size_t>(docs.size(), 6); ++i) {
            std::string id = docs[i].value("identifier", "");
            std::string album = docs[i].value("title", id);
            std::string artist = docs[i].contains("creator") && docs[i]["creator"].is_string()
                ? docs[i]["creator"].get<std::string>() : "Internet Archive";
            if (id.empty()) continue;

            std::vector<uint8_t> mresp; int mstatus = 0;
            if (!winhttp_request("GET", "https://archive.org/metadata/" + id, "", "", mresp, mstatus, 6000) || mstatus != 200) continue;
            json meta = json::parse(mresp.begin(), mresp.end());
            if (!meta.contains("files") || !meta["files"].is_array()) continue;
            int added = 0;
            for (const auto& f : meta["files"]) {
                if (added >= 4) break;
                std::string name = f.value("name", "");
                std::string low = name;
                for (char& c : low) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
                if (low.size() < 5 || (low.substr(low.size() - 5) != ".flac" && low.substr(low.size() - 4) != ".wav")) continue;
                std::string fmt = f.value("format", "FLAC");
                std::string title = f.value("title", "");
                if (title.empty()) {
                    auto sl = name.find_last_of('/');
                    title = (sl == std::string::npos) ? name : name.substr(sl + 1);
                    auto dt = title.find_last_of('.');
                    if (dt != std::string::npos) title = title.substr(0, dt);
                }
                std::string fname = name.substr(name.find_last_of('/') + 1);
                out.push_back({
                    {"id", id + "_" + name},
                    {"title", title},
                    {"artist", artist},
                    {"album", album},
                    {"quality", fmt.find("24") != std::string::npos ? "24-bit FLAC" : "Lossless FLAC"},
                    {"downloadUrl", "https://archive.org/download/" + id + "/" + url_encode(name)},
                    {"fileName", fname}
                });
                ++added;
            }
        }
    } catch (...) {}
    return out;
}

json AppBackend::fetch_custom_repo(const std::string& url) {
    std::vector<uint8_t> resp; int status = 0;
    if (!winhttp_request("GET", url, "", "", resp, status, 7000) || status != 200) return json::array();
    json out = json::array();
    try {
        json parsed = json::parse(resp.begin(), resp.end());
        const json& arr = parsed.is_array() ? parsed : parsed["tracks"];
        for (size_t i = 0; i < arr.size(); ++i) {
            const auto& o = arr[i];
            std::string durl = o.value("url", o.value("downloadUrl", ""));
            if (durl.empty()) continue;
            std::string title = o.value("title", "Track " + std::to_string(i + 1));
            std::string fmt = o.value("format", "FLAC");
            out.push_back({
                {"id", o.value("id", url + "_" + std::to_string(i))},
                {"title", title},
                {"artist", o.value("artist", "Unknown")},
                {"album", o.value("album", "Repository")},
                {"quality", o.value("quality", fmt)},
                {"downloadUrl", durl},
                {"fileName", o.value("fileName", title + "." + fmt)}
            });
        }
    } catch (...) {}
    return out;
}

static std::string base64_encode_str(const std::string& in) {
    static const char* kTbl = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    std::string out;
    int val = 0, valb = -6;
    for (unsigned char c : in) {
        val = (val << 8) + c;
        valb += 8;
        while (valb >= 0) { out.push_back(kTbl[(val >> valb) & 0x3F]); valb -= 6; }
    }
    if (valb > -6) out.push_back(kTbl[((val << 8) >> (valb + 8)) & 0x3F]);
    while (out.size() % 4) out.push_back('=');
    return out;
}

json AppBackend::fetch_subsonic_repo(const std::string& base_url, const std::string& user, const std::string& pass, const std::string& query) {
    std::string base = base_url;
    while (!base.empty() && base.back() == '/') base.pop_back();
    if (base.empty()) return json::array();
    std::string auth = "u=" + url_encode(user) + "&p=" + url_encode(pass) + "&v=1.16.1&c=KAIROPlayer&f=json";
    std::string endpoint = query.empty()
        ? (base + "/rest/getRandomSongs?" + auth + "&size=40")
        : (base + "/rest/search3?" + auth + "&query=" + url_encode(query) + "&songCount=50&albumCount=0&artistCount=0");
    std::vector<uint8_t> resp; int status = 0;
    if (!winhttp_request("GET", endpoint, "", "", resp, status, 9000) || status != 200) return json::array();
    json out = json::array();
    try {
        json parsed = json::parse(resp.begin(), resp.end());
        const json& sr = parsed["subsonic-response"];
        const json* songs = nullptr;
        if (sr.contains("searchResult3") && sr["searchResult3"].contains("song")) songs = &sr["searchResult3"]["song"];
        else if (sr.contains("randomSongs") && sr["randomSongs"].contains("song")) songs = &sr["randomSongs"]["song"];
        if (songs && songs->is_array()) {
            for (const auto& s : *songs) {
                std::string sid = s.value("id", "");
                if (sid.empty()) continue;
                std::string title = s.value("title", "Track");
                std::string suf = s.value("suffix", "flac");
                std::string durl = base + "/rest/download?" + auth + "&id=" + url_encode(sid);
                std::string qstr = suf;
                for (char& c : qstr) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
                int sr_hz = s.value("samplingRate", 0);
                int bd = s.value("bitDepth", 0);
                if (sr_hz >= 88200 || bd >= 24) qstr += " Hi-Res";
                out.push_back({
                    {"id", "sub_" + sid},
                    {"title", title},
                    {"artist", s.value("artist", "Unknown")},
                    {"album", s.value("album", "NAS")},
                    {"quality", qstr},
                    {"downloadUrl", durl},
                    {"fileName", title + "." + suf}
                });
            }
        }
    } catch (...) {}
    return out;
}

json AppBackend::fetch_webdav_repo(const std::string& folder_url, const std::string& user, const std::string& pass) {
    if (folder_url.empty()) return json::array();
    std::string hdrs = "Depth: 1\r\n";
    std::string auth_hdr;
    if (!user.empty()) {
        auth_hdr = "Authorization: Basic " + base64_encode_str(user + ":" + pass);
        hdrs += auth_hdr + "\r\n";
    }
    std::vector<uint8_t> resp; int status = 0;
    if (!winhttp_request("PROPFIND", folder_url, "", "application/xml", resp, status, 9000, hdrs) || (status != 207 && status != 200)) {
        return json::array();
    }
    std::string xml(resp.begin(), resp.end());
    // Extract scheme+host origin from folder_url for relative hrefs
    std::string origin;
    auto ppos = folder_url.find("://");
    if (ppos != std::string::npos) {
        auto slash = folder_url.find('/', ppos + 3);
        origin = (slash == std::string::npos) ? folder_url : folder_url.substr(0, slash);
    }
    json out = json::array();
    size_t pos = 0;
    while (pos < xml.size() && out.size() < 200) {
        auto open = xml.find("href>", pos);
        if (open == std::string::npos) open = xml.find("HREF>", pos);
        if (open == std::string::npos) break;
        open += 5;
        auto close = xml.find('<', open);
        if (close == std::string::npos) break;
        std::string href = xml.substr(open, close - open);
        pos = close + 1;
        std::string lower = href;
        for (char& c : lower) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
        auto dot = lower.rfind('.');
        if (dot == std::string::npos) continue;
        std::string ext = lower.substr(dot + 1);
        if (ext != "flac" && ext != "wav" && ext != "dsf" && ext != "dff" && ext != "mp3" && ext != "m4a" && ext != "ogg" && ext != "opus" && ext != "iso") continue;
        std::string full = (href.rfind("http://", 0) == 0 || href.rfind("https://", 0) == 0) ? href : (origin + href);
        std::string fname = url_decode(href.substr(href.rfind('/') == std::string::npos ? 0 : href.rfind('/') + 1));
        std::string title = fname;
        auto tdot = title.rfind('.');
        if (tdot != std::string::npos) title = title.substr(0, tdot);
        std::string q = ext;
        for (char& c : q) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
        out.push_back({
            {"id", "dav_" + std::to_string(out.size())},
            {"title", title},
            {"artist", "WebDAV NAS"},
            {"album", folder_url},
            {"quality", q},
            {"downloadUrl", full},
            {"fileName", fname},
            {"authHeader", auth_hdr}
        });
    }
    return out;
}

bool AppBackend::download_repo_track(const std::string& url, const std::string& file_name, std::string& out_path, const std::string& auth_header) {
    std::vector<uint8_t> data; int status = 0;
    std::string extra = auth_header.empty() ? "" : (auth_header + "\r\n");
    if (!winhttp_request("GET", url, "", "", data, status, 45000, extra) || status != 200 || data.empty()) return false;
    std::string dir = library_.default_downloads_dir();
    std::string clean = file_name;
    for (char& c : clean) {
        if (c == '\\' || c == '/' || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') c = '_';
    }
    if (clean.empty()) clean = "download_" + std::to_string(now_ms()) + ".flac";
    fs::path out_fs = hifi_fs_path(dir) / clean;
    out_path = hifi_path_to_utf8(out_fs);
    std::ofstream of(out_fs, std::ios::binary);
    if (!of.is_open()) return false;
    of.write(reinterpret_cast<const char*>(data.data()), static_cast<std::streamsize>(data.size()));
    of.close();
    library_.add_folder(dir);
    auto tr = library_.parse_single_file(out_path);
    library_.upsert_track(tr);
    library_version_.fetch_add(1, std::memory_order_release);
    return true;
}

// ── HiFi Connect Remote (Android <-> PC) ──────────────────────────────

static std::string random_hex_token() {
    static const char* kHex = "0123456789abcdef";
    std::mt19937_64 rng(static_cast<uint64_t>(now_ms()) ^ (hifi_get_pid() << 32) ^ reinterpret_cast<uintptr_t>(&kHex));
    std::string out;
    out.reserve(32);
    for (int i = 0; i < 32; ++i) out.push_back(kHex[rng() & 0xF]);
    return out;
}

std::string AppBackend::peer_auth_header(const std::string& device_id) const {
    std::lock_guard<std::mutex> ck(connect_mutex_);
    auto it = saved_peer_tokens_.find(device_id);
    if (it != saved_peer_tokens_.end() && !it->second.empty()) {
        return "X-HiFi-Token: " + it->second + "\r\n";
    }
    // Lookup resiliente por IP o nombre+plataforma si un peer migró de deviceId
    std::string target_ip, target_name, target_plat;
    if (auto pit = peers_.find(device_id); pit != peers_.end()) {
        target_ip = pit->second.ip;
        target_name = pit->second.deviceName;
        target_plat = pit->second.platform;
    } else if (auto sit = saved_peers_.find(device_id); sit != saved_peers_.end()) {
        target_ip = sit->second.ip;
        target_name = sit->second.deviceName;
        target_plat = sit->second.platform;
    }
    for (const auto& [sid, sp] : saved_peers_) {
        auto tit = saved_peer_tokens_.find(sid);
        if (tit == saved_peer_tokens_.end() || tit->second.empty()) continue;
        bool ip_match = (!target_ip.empty() && sp.ip == target_ip);
        bool name_match = (!target_name.empty() && sp.deviceName == target_name && sp.platform == target_plat);
        if (ip_match || name_match) {
            return "X-HiFi-Token: " + tit->second + "\r\n";
        }
    }
    return "";
}

bool AppBackend::is_valid_incoming_token(const std::string& token) const {
    if (token.empty()) return false;
    std::lock_guard<std::mutex> ck(connect_mutex_);
    for (const auto& [_, td] : trusted_incoming_) {
        if (td.token == token) return true;
    }
    return false;
}

bool AppBackend::poll_remote_peer() {
    ConnectPeerInfo peer;
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (!controlling_remote_) return false;
        peer = active_remote_;
    }
    std::vector<uint8_t> resp; int status = 0;
    std::string base = "http://" + peer.ip + ":" + std::to_string(peer.port);
    std::string auth = peer_auth_header(peer.deviceId);
    if (!winhttp_request("GET", base + "/api/state", "", "", resp, status, 2200, auth) || status != 200) return false;

    try {
        json snap = json::parse(resp.begin(), resp.end());
        std::string key = snap.value("trackId", "") + "|" + snap.value("title", "");
        bool need_art = false;
        {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            remote_snapshot_ = snap;
            if (key != last_remote_art_key_) {
                last_remote_art_key_ = key;
                need_art = true;
            }
        }
        if (need_art) {
            std::vector<uint8_t> art; int astatus = 0;
            if (winhttp_request("GET", base + "/api/artwork", "", "", art, astatus, 2500, auth) && astatus == 200) {
                std::lock_guard<std::mutex> ck(connect_mutex_);
                remote_art_bytes_ = std::move(art);
            } else {
                std::lock_guard<std::mutex> ck(connect_mutex_);
                remote_art_bytes_.clear();
            }
        }
        return true;
    } catch (...) {
        return false;
    }
}

bool AppBackend::send_remote_command(const ConnectPeerInfo& peer, const std::string& action, const json& extra) {
    json payload = extra.is_object() ? extra : json::object();
    payload["action"] = action;
    std::vector<uint8_t> resp; int status = 0;
    std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port) + "/api/command";
    return winhttp_request("POST", url, payload.dump(), "application/json; charset=utf-8", resp, status, 2500, peer_auth_header(peer.deviceId)) && status == 200;
}

// ── Serialización JSON ────────────────────────────────────────────────

json AppBackend::build_connect_state_json() {
    auto st = engine_.get_status();
    std::lock_guard<std::mutex> lk(state_mutex_);

    std::string title = has_current_track_ ? current_track_.title : "Not Playing";
    std::string artist = has_current_track_ ? current_track_.artist : "";
    std::string album = has_current_track_ ? current_track_.album : "";

    std::string sacd_raw = engine_.get_sacd_album_json();
    if (!sacd_raw.empty()) {
        try {
            json sj = json::parse(sacd_raw);
            int aidx = sj.value("activeTrackIndex", 0);
            if (sj.contains("tracks") && aidx < static_cast<int>(sj["tracks"].size())) {
                title  = sj["tracks"][aidx].value("title", title);
                artist = sj["tracks"][aidx].value("performer", sj.value("albumArtist", artist));
                album  = sj.value("albumTitle", album);
            }
        } catch (...) {}
    }

    json qarr = json::array();
    for (size_t i = 0; i < std::min<size_t>(queue_.size(), 500); ++i) {
        qarr.push_back({
            {"index", static_cast<int>(i)},
            {"trackId", queue_[i].id},
            {"title", queue_[i].title},
            {"artist", queue_[i].artist},
            {"album", queue_[i].album},
            {"quality", queue_[i].qualityBadge()},
            {"durationMs", queue_[i].durationMs},
            {"isCurrent", static_cast<int>(i) == queue_index_}
        });
    }
    json unarr = json::array();
    for (size_t i = 0; i < up_next_queue_.size(); ++i) {
        unarr.push_back({
            {"index", static_cast<int>(i)},
            {"trackId", up_next_queue_[i].id},
            {"title", up_next_queue_[i].title},
            {"artist", up_next_queue_[i].artist},
            {"album", up_next_queue_[i].album},
            {"quality", up_next_queue_[i].qualityBadge()},
            {"durationMs", up_next_queue_[i].durationMs}
        });
    }
    json larr = json::array();
    for (const auto& l : lyrics_lines_) larr.push_back({{"t", l.t}, {"text", l.text}});

    return {
        {"deviceId", local_device_id_},
        {"deviceName", local_device_name_},
#ifdef _WIN32
        {"platform", "WINDOWS"},
#else
        {"platform", "LINUX"},
#endif
        {"isPlaying", st.state == hifi::win::PlaybackState::PLAYING},
        {"isActive", st.state == hifi::win::PlaybackState::PLAYING || st.state == hifi::win::PlaybackState::PAUSED},
        {"title", title}, {"artist", artist}, {"album", album},
        {"trackId", has_current_track_ ? current_track_.id : ""},
        {"positionMs", static_cast<int64_t>(st.position_seconds * 1000.0)},
        {"durationMs", static_cast<int64_t>(st.duration_seconds * 1000.0)},
        {"volumePercent", st.volume_percent},
        {"volumeDb", st.volume_db},
        {"volumeMode", st.volume_mode},
        {"muted", st.muted},
        {"shuffleMode", shuffle_mode_},
        {"repeatMode", repeat_mode_},
        {"isBitPerfect", st.is_bit_perfect},
        {"isDsd", st.is_dsd},
        {"qualityLabel", st.format_label.empty() && has_current_track_ ? current_track_.qualityBadge() : st.format_label},
        {"transportLabel", st.transport_label},
#ifdef _WIN32
        {"dacName", st.device_name.empty() ? "Windows Audio" : st.device_name},
#else
        {"dacName", st.device_name.empty() ? "ALSA Audio" : st.device_name},
#endif
        {"queue", qarr},
        {"upNextQueue", unarr},
        {"lyrics", larr},
        {"lyricsSynced", lyrics_synced_}
    };
}

json AppBackend::build_ui_status_json() {
    auto st = engine_.get_status();
    json state = build_connect_state_json();

    json sacd_obj = nullptr;
    std::string sacd_raw = engine_.get_sacd_album_json();
    if (!sacd_raw.empty()) {
        try { sacd_obj = json::parse(sacd_raw); } catch (...) {}
    }

    json peers_arr = json::array();
    json trusted_arr = json::array();
    json saved_peers_arr = json::array();
    std::string my_pin;
    bool ctrl_rem = false;
    json rem_snap = nullptr;
    json rem_peer = nullptr;
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        my_pin = connect_pin_;
        for (const auto& [_, p] : peers_) {
            peers_arr.push_back({
                {"deviceId", p.deviceId}, {"deviceName", p.deviceName}, {"platform", p.platform},
                {"ip", p.ip}, {"port", p.port}, {"dacName", p.dacName},
                {"isPlaying", p.isPlaying}, {"trackTitle", p.trackTitle}, {"trackArtist", p.trackArtist},
                {"paired", saved_peer_tokens_.count(p.deviceId) > 0},
                {"saved", saved_peers_.count(p.deviceId) > 0}
            });
        }
        for (const auto& [_, td] : trusted_incoming_) {
            trusted_arr.push_back({{"deviceId", td.deviceId}, {"deviceName", td.deviceName}});
        }
        for (const auto& [_, sp] : saved_peers_) {
            bool online = peers_.count(sp.deviceId) > 0;
            saved_peers_arr.push_back({
                {"deviceId", sp.deviceId}, {"deviceName", sp.deviceName},
                {"platform", sp.platform}, {"ip", sp.ip}, {"port", sp.port},
                {"dacName", sp.dacName},
                {"paired", saved_peer_tokens_.count(sp.deviceId) > 0},
                {"online", online}
            });
        }
        ctrl_rem = controlling_remote_;
        if (ctrl_rem) {
            rem_snap = remote_snapshot_;
            rem_peer = {{"deviceId", active_remote_.deviceId}, {"deviceName", active_remote_.deviceName},
                        {"platform", active_remote_.platform}, {"ip", active_remote_.ip}, {"port", active_remote_.port}};
        }
    }

    bool has_cue = false;
    json cue_obj = nullptr;
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        if (has_active_cue_) {
            has_cue = true;
            cue_obj = active_cue_.to_json(active_cue_index_);
        }
    }

    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        state["sourceRateHz"]  = st.source_rate_hz;
        state["sourceBits"]    = st.source_bits;
        state["outputRateHz"]  = st.output_rate_hz;
        state["outputBits"]    = st.output_bits;
        state["isExclusive"]   = st.is_exclusive;
        state["isDop"]         = st.is_dop;
        state["isNativeDsd"]   = st.is_native_dsd;
        state["callbacks"]     = st.callbacks;
        state["underruns"]     = st.underruns;
        state["lastError"]     = st.last_error;
        state["sacdAlbum"]     = sacd_obj;
        state["cueSheet"]      = has_cue ? cue_obj : nullptr;
        int sleep_rem_sec = 0;
        if (sleep_timer_end_ms_ > 0) {
            int64_t diff = sleep_timer_end_ms_ - now_ms();
            sleep_rem_sec = diff > 0 ? static_cast<int>((diff + 999) / 1000) : 0;
        }
        state["gapless"]       = gapless_enabled_;
        state["smartRewind"]   = smart_rewind_enabled_;
        state["sleepTimerRemainingSec"] = sleep_rem_sec;
        state["sleepTimerEndOfTrack"]   = sleep_timer_end_of_track_;
        state["replayGainMode"] = replay_gain_mode_;
        state["eqEnabled"]     = eq_enabled_;
        state["crossfeedMode"] = crossfeed_mode_;
        state["resampleMode"]  = resample_mode_;
        state["lyricsLoading"]= lyrics_loading_;
        state["lyricsSource"] = lyrics_source_;
        state["isScanning"]   = is_scanning_;
        state["scanProgress"] = scan_progress_;
        state["libraryVersion"] = library_version_.load(std::memory_order_acquire);
        state["isLiveRadio"]  = is_live_radio_ || st.is_live_stream;
        state["radioFaviconUrl"] = radio_favicon_url_;
        state["peers"]        = peers_arr;
        state["connectPin"]   = my_pin;
        state["trustedDevices"] = trusted_arr;
        state["savedPeers"]   = saved_peers_arr;
        state["controllingRemote"] = ctrl_rem;
        state["activeRemotePeer"]  = rem_peer;
        state["remoteSnapshot"]    = rem_snap;
    }
    return state;
}

json AppBackend::build_bootstrap_json() {
    auto devs = engine_.list_output_devices();
    json darr = json::array();
    for (const auto& d : devs) {
        darr.push_back({
            {"id", d.id}, {"name", d.name}, {"backend", d.backend},
            {"isDefault", d.is_default}, {"supportsAsio", d.supports_asio},
            {"supportsDsd", d.supports_dsd}, {"maxRateHz", d.max_rate_hz}
        });
    }
    json eq_bands = json::array();
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        for (const auto& b : eq_bands_) {
            eq_bands.push_back({{"enabled", b.enabled}, {"type", static_cast<int>(b.type)},
                                {"freqHz", b.freq_hz}, {"gainDb", b.gain_db}, {"q", b.q}});
        }
    }
    return {
        {"localIp", local_ip_},
        {"localDeviceName", local_device_name_},
        {"devices", darr},
        {"selectedDeviceId", selected_device_id_},
        {"selectedOutputMode", selected_output_mode_},
        {"collections", library_.get_collections_json()},
        {"eq", {{"enabled", eq_enabled_}, {"preampDb", eq_preamp_db_}, {"presetName", eq_preset_}, {"bands", eq_bands}}},
        {"audioPrefs", {{"gapless", gapless_enabled_}, {"dsdPcmForced", dsd_pcm_forced_}, {"replayGainMode", replay_gain_mode_}, {"crossfeedMode", crossfeed_mode_}, {"resampleMode", resample_mode_}, {"pcmToDsdMode", pcm_to_dsd_mode_}}},
        {"folderImages", folder_images_},
        {"discord", {{"enabled", discord_rpc_.is_enabled()}, {"connected", discord_rpc_.is_connected()}, {"clientId", discord_rpc_.client_id()}}},
        {"lastfm", lastfm_.status_json()},
        {"hotkeys", hotkeys_},
        {"gearProfiles", [&]() {
            json gmap = json::object();
            std::lock_guard<std::mutex> lk(state_mutex_);
            for (const auto& [id, gp] : gear_profiles_) {
                gmap[id] = {
                    {"deviceId", gp.deviceId}, {"deviceName", gp.deviceName},
                    {"outputMode", gp.outputMode}, {"eqEnabled", gp.eqEnabled},
                    {"eqPreampDb", gp.eqPreampDb}, {"eqPresetName", gp.eqPresetName},
                    {"eqGains", gp.eqGains}, {"crossfeedMode", gp.crossfeedMode},
                    {"resampleMode", gp.resampleMode}, {"iemName", gp.iemName}, {"safeVolume", gp.safeVolume}
                };
            }
            return gmap;
        }()}
    };
}

// ── HiFi Connect 2.0: Handoff, Streaming Lossless y Sync ──────────────

bool AppBackend::resolve_connect_peer(const std::string& peer_id, ConnectPeerInfo& out_peer) const {
    std::lock_guard<std::mutex> ck(connect_mutex_);
    if (peer_id.empty()) {
        if (!controlling_remote_) return false;
        out_peer = active_remote_;
        return !out_peer.ip.empty();
    }
    if (controlling_remote_ && active_remote_.deviceId == peer_id && !active_remote_.ip.empty()) {
        out_peer = active_remote_;
        return true;
    }
    auto pit = peers_.find(peer_id);
    if (pit != peers_.end() && !pit->second.ip.empty()) {
        out_peer = pit->second;
        return true;
    }
    auto sit = saved_peers_.find(peer_id);
    if (sit != saved_peers_.end() && !sit->second.ip.empty()) {
        out_peer.deviceId   = sit->second.deviceId;
        out_peer.deviceName = sit->second.deviceName;
        out_peer.platform   = sit->second.platform;
        out_peer.ip         = sit->second.ip;
        out_peer.port       = sit->second.port > 0 ? sit->second.port : kHttpPort;
        out_peer.dacName    = sit->second.dacName;
        return true;
    }
    return false;
}

std::string AppBackend::detect_audio_ext(const std::vector<uint8_t>& bytes, const std::string& hint) {
    if (bytes.size() >= 4) {
        if (std::memcmp(bytes.data(), "fLaC", 4) == 0) return ".flac";
        if (std::memcmp(bytes.data(), "RIFF", 4) == 0) return ".wav";
        if (std::memcmp(bytes.data(), "DSD ", 4) == 0) return ".dsf";
        if (std::memcmp(bytes.data(), "FRM8", 4) == 0) return ".dff";
        if (std::memcmp(bytes.data(), "OggS", 4) == 0) return ".ogg";
        if (std::memcmp(bytes.data(), "ID3", 3) == 0 ||
            (bytes[0] == 0xFF && (bytes[1] & 0xE0) == 0xE0)) return ".mp3";
    }
    if (bytes.size() >= 8 && std::memcmp(bytes.data() + 4, "ftyp", 4) == 0) {
        return ".m4a";
    }
    std::string h;
    for (char c : hint) {
        unsigned char uc = static_cast<unsigned char>(c);
        if (uc == '.') continue;
        if (std::isalnum(uc)) h.push_back(static_cast<char>(std::tolower(uc)));
    }
    if (h == "flac" || h == "wav" || h == "dsf" || h == "dff" ||
        h == "mp3" || h == "m4a" || h == "alac" || h == "aac" ||
        h == "ogg" || h == "opus" || h == "wma" || h == "wv" || h == "ape") {
        return "." + h;
    }
    return ".flac";
}

void AppBackend::prune_handoff_cache(const std::string& dir, const std::string& keep_path, uint64_t max_bytes) {
    std::error_code ec;
    fs::path root = hifi_fs_path(dir);
    if (!fs::is_directory(root, ec)) return;
    struct Entry { fs::path p; uint64_t size; fs::file_time_type mtime; };
    std::vector<Entry> files;
    uint64_t total = 0;
    for (const auto& de : fs::directory_iterator(root, fs::directory_options::skip_permission_denied, ec)) {
        if (!de.is_regular_file(ec)) continue;
        uint64_t sz = static_cast<uint64_t>(de.file_size(ec));
        total += sz;
        files.push_back({de.path(), sz, de.last_write_time(ec)});
    }
    if (total <= max_bytes) return;
    std::sort(files.begin(), files.end(), [](const Entry& a, const Entry& b) { return a.mtime < b.mtime; });
    fs::path keep = hifi_fs_path(keep_path);
    for (const auto& f : files) {
        if (total <= max_bytes) break;
        if (f.p == keep) continue;
        std::error_code rec;
        if (fs::remove(f.p, rec)) total = (total > f.size) ? (total - f.size) : 0;
    }
}

static std::string fnv1a_cache_hex(const std::string& s) {
    uint64_t h = 14695981039346656037ULL;
    for (unsigned char c : s) { h ^= c; h *= 1099511628211ULL; }
    char buf[24];
    std::snprintf(buf, sizeof(buf), "%016llx", static_cast<unsigned long long>(h));
    return std::string(buf);
}

static std::string sanitize_download_filename(const std::string& raw, const std::string& ext_dot) {
    std::string clean = raw;
    for (char& c : clean) {
        if (c == '\\' || c == '/' || c == ':' || c == '*' || c == '?' ||
            c == '"' || c == '<' || c == '>' || c == '|' || static_cast<unsigned char>(c) < 0x20) {
            c = '_';
        }
    }
    while (!clean.empty() && (clean.back() == ' ' || clean.back() == '.')) clean.pop_back();
    while (!clean.empty() && clean.front() == ' ') clean.erase(clean.begin());
    if (clean.empty()) clean = "KAIRO_Track_" + std::to_string(now_ms());
    if (!ext_dot.empty()) {
        std::string low_clean = clean;
        for (char& c : low_clean) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
        std::string low_ext = ext_dot;
        for (char& c : low_ext) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
        if (low_clean.size() < low_ext.size() ||
            low_clean.compare(low_clean.size() - low_ext.size(), low_ext.size(), low_ext) != 0) {
            auto dot = clean.rfind('.');
            if (dot != std::string::npos && dot > 0 && clean.size() - dot <= 5) {
                clean = clean.substr(0, dot);
            }
            clean += ext_dot;
        }
    }
    return clean;
}

bool AppBackend::download_remote_track(const ConnectPeerInfo& peer, const std::string& remote_track_id,
                                       const std::string& title, const std::string& artist,
                                       const std::string& ext_hint, const std::string& file_name_hint,
                                       std::string& out_path, TrackRecord& out_track) {
    if (peer.ip.empty() || remote_track_id.empty()) return false;
    std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port > 0 ? peer.port : kHttpPort) +
                      "/api/stream?id=" + url_encode(remote_track_id);
    std::vector<uint8_t> data;
    int status = 0;
    if (!winhttp_request("GET", url, "", "", data, status, 90000, peer_auth_header(peer.deviceId)) ||
        status != 200 || data.size() < 256) {
        return false;
    }

    const std::string ext_dot = detect_audio_ext(data, ext_hint);
    std::string base_name = file_name_hint;
    if (base_name.empty()) {
        if (!artist.empty() && !title.empty()) base_name = artist + " - " + title;
        else if (!title.empty()) base_name = title;
        else base_name = "kairo_" + remote_track_id;
    }
    const std::string clean_name = sanitize_download_filename(base_name, ext_dot);
    const std::string dir = library_.default_downloads_dir();
    fs::path out_fs = hifi_fs_path(dir) / hifi_fs_path(clean_name);
    fs::path tmp_fs = hifi_fs_path(hifi_path_to_utf8(out_fs) + ".tmp");
    {
        std::ofstream of(tmp_fs, std::ios::binary | std::ios::trunc);
        if (!of.is_open()) return false;
        of.write(reinterpret_cast<const char*>(data.data()), static_cast<std::streamsize>(data.size()));
    }
    std::error_code ec;
    fs::rename(tmp_fs, out_fs, ec);
    if (ec) {
        ec.clear();
        fs::remove(out_fs, ec);
        ec.clear();
        fs::rename(tmp_fs, out_fs, ec);
        if (ec) { fs::remove(tmp_fs, ec); return false; }
    }

    out_path = hifi_path_to_utf8(out_fs);
    library_.add_folder(dir);
    out_track = library_.parse_single_file(out_path);
    if (out_track.title.empty() && !title.empty()) out_track.title = title;
    if ((out_track.artist.empty() || out_track.artist == "Unknown Artist") && !artist.empty()) out_track.artist = artist;
    library_.upsert_track(out_track);
    library_version_.fetch_add(1, std::memory_order_release);
    return true;
}

bool AppBackend::play_from_remote_stream(const ConnectPeerInfo& peer, const std::string& remote_track_id,
                                         const std::string& title, const std::string& artist,
                                         const std::string& album, int64_t seek_ms,
                                         const std::string& ext_hint) {
    // 1. Si tenemos la canción exacta en la biblioteca local de PC, usarla directo Bit-Perfect!
    TrackRecord local_match;
    if (!title.empty() && library_.find_track_by_meta(title, artist, local_match)) {
        { std::lock_guard<std::mutex> ck(connect_mutex_); controlling_remote_ = false; }
        bool ok = play_track_by_id(local_match.id, {local_match.id});
        if (ok && seek_ms > 500) engine_.seek_seconds(seek_ms / 1000.0);
        return ok;
    }

    // 2. Reutilizar caché determinista en handoff_cache/ si ya se transmitió antes
    if (remote_track_id.empty()) return false;
    fs::path hdir = hifi_fs_path(library_.data_dir()) / "handoff_cache";
    std::error_code ec;
    fs::create_directories(hdir, ec);
    const std::string cache_key = fnv1a_cache_hex(peer.deviceId + "|" + remote_track_id);

    fs::path fpath;
    for (const char* cand_ext : {".flac", ".wav", ".dsf", ".dff", ".mp3", ".m4a", ".ogg", ".opus", ".aac"}) {
        fs::path cand = hdir / hifi_fs_path("lan_" + cache_key + cand_ext);
        if (fs::is_regular_file(cand, ec) && fs::file_size(cand, ec) > 256) {
            fpath = cand;
            break;
        }
    }

    if (fpath.empty()) {
        std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port > 0 ? peer.port : kHttpPort) +
                          "/api/stream?id=" + url_encode(remote_track_id);
        std::vector<uint8_t> audio_bytes;
        int status = 0;
        if (!winhttp_request("GET", url, "", "", audio_bytes, status, 90000, peer_auth_header(peer.deviceId)) ||
            status != 200 || audio_bytes.size() < 256) {
            return false;
        }

        const std::string ext = detect_audio_ext(audio_bytes, ext_hint);
        fpath = hdir / hifi_fs_path("lan_" + cache_key + ext);
        fs::path tmp_path = hifi_fs_path(hifi_path_to_utf8(fpath) + ".tmp");
        {
            std::ofstream of(tmp_path, std::ios::binary | std::ios::trunc);
            if (!of.is_open()) return false;
            of.write(reinterpret_cast<const char*>(audio_bytes.data()), static_cast<std::streamsize>(audio_bytes.size()));
        }
        fs::rename(tmp_path, fpath, ec);
        if (ec) {
            ec.clear();
            fs::remove(fpath, ec);
            ec.clear();
            fs::rename(tmp_path, fpath, ec);
            if (ec) { fs::remove(tmp_path, ec); return false; }
        }
        prune_handoff_cache(hifi_path_to_utf8(hdir), hifi_path_to_utf8(fpath));
    }

    std::string utf8_fpath = hifi_path_to_utf8(fpath);
    TrackRecord tr = library_.parse_single_file(utf8_fpath);
    if (!title.empty()) tr.title = title;
    if (!artist.empty()) tr.artist = artist;
    if (!album.empty()) tr.album = album;
    { std::lock_guard<std::mutex> ck(connect_mutex_); controlling_remote_ = false; }
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        queue_ = {tr};
        original_queue_ = {tr};
        queue_index_ = 0;
    }
    bool ok = play_local_track(tr, 0, false, 0);
    if (ok && seek_ms > 500) engine_.seek_seconds(seek_ms / 1000.0);
    return ok;
}

bool AppBackend::handoff_pull_from_peer(std::string& out_msg) {
    ConnectPeerInfo peer;
    json snap;
    bool need_fetch = false;
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_ && remote_snapshot_.is_object()) {
            peer = active_remote_;
            snap = remote_snapshot_;
        } else if (!peers_.empty()) {
            peer = peers_.begin()->second;
            need_fetch = true;
        } else {
            out_msg = "No se detectó tu celular Android en la red Wi-Fi.";
            return false;
        }
    }
    if (need_fetch) {
        std::vector<uint8_t> resp; int sc = 0;
        std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port) + "/api/state";
        if (winhttp_request("GET", url, "", "", resp, sc, 4000) && sc == 200) {
            try { snap = json::parse(resp.begin(), resp.end()); } catch (...) {}
        }
        if (!snap.is_object()) {
            out_msg = "No se pudo leer el estado de " + peer.deviceName;
            return false;
        }
    }
    std::string tid    = snap.value("trackId", "");
    std::string title  = snap.value("title", "");
    std::string artist = snap.value("artist", "");
    std::string album  = snap.value("album", "");
    int64_t pos_ms     = snap.value("positionMs", 0LL);

    send_remote_command(peer, "pause");
    if (play_from_remote_stream(peer, tid, title, artist, album, pos_ms)) {
        out_msg = "Continuando \"" + title + "\" en este PC";
        return true;
    }
    out_msg = "No se pudo transferir la pista desde " + peer.deviceName;
    return false;
}

bool AppBackend::handoff_push_to_peer(std::string& out_msg) {
    ConnectPeerInfo peer;
    bool has_peer = false;
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) { peer = active_remote_; has_peer = true; }
        else if (!peers_.empty()) { peer = peers_.begin()->second; has_peer = true; }
    }
    if (!has_peer) {
        out_msg = "No se detectó ningún dispositivo Android en la red Wi-Fi.";
        return false;
    }
    auto st = engine_.get_status();
    TrackRecord cur;
    bool has_cur = false;
    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        if (has_current_track_) { cur = current_track_; has_cur = true; }
    }
    if (!has_cur) {
        out_msg = "No hay ninguna canción activa en este PC.";
        return false;
    }

    engine_.set_paused(true);
    update_discord_presence_now();
    bool ok = send_remote_command(peer, "handoffFrom", {
        {"sourceIp", local_ip_},
        {"sourcePort", kHttpPort},
        {"trackId", cur.id},
        {"title", cur.title},
        {"artist", cur.artist},
        {"album", cur.album},
        {"positionMs", static_cast<int64_t>(st.position_seconds * 1000.0)}
    });
    if (ok) {
        out_msg = "Reproducción enviada a " + peer.deviceName;
        return true;
    }
    out_msg = peer.deviceName + " no respondió al Handoff.";
    return false;
}

bool AppBackend::sync_collections_with_peer(int& out_merged) {
    out_merged = 0;
    ConnectPeerInfo peer;
    bool has_peer = false;
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        if (controlling_remote_) { peer = active_remote_; has_peer = true; }
        else if (!peers_.empty()) { peer = peers_.begin()->second; has_peer = true; }
    }
    if (!has_peer) return false;

    std::string base = "http://" + peer.ip + ":" + std::to_string(peer.port);
    std::string auth = peer_auth_header(peer.deviceId);
    // 1. Pull colecciones de Android -> PC
    std::vector<uint8_t> resp; int sc = 0;
    if (winhttp_request("GET", base + "/api/sync/collections", "", "", resp, sc, 4500, auth) && sc == 200) {
        try {
            out_merged += library_.merge_synced_collections(json::parse(resp.begin(), resp.end()));
        } catch (...) {}
    }
    // 2. Push colecciones de PC -> Android
    json mine = library_.get_sync_payload_json();
    resp.clear(); sc = 0;
    winhttp_request("POST", base + "/api/sync/collections", mine.dump(), "application/json; charset=utf-8", resp, sc, 4500, auth);
    return true;
}

// ── Hilos de red y monitoreo ──────────────────────────────────────────

void AppBackend::monitor_loop() {
    int tick = 0;
    while (running_.load(std::memory_order_acquire)) {
        auto st = engine_.get_status();

        // 0. Temporizador de apagado (Sleep Timer) y auto-guardado de posición para pistas largas (>=10 min)
        if (st.state == hifi::win::PlaybackState::PLAYING) {
            bool trigger_sleep = false;
            bool save_pos_now = false;
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                if (sleep_timer_end_ms_ > 0 && now_ms() >= sleep_timer_end_ms_) {
                    sleep_timer_end_ms_ = 0;
                    sleep_timer_end_of_track_ = false;
                    trigger_sleep = true;
                }
                if (tick % 25 == 0 && has_current_track_ && st.duration_seconds >= 600.0 && st.position_seconds > 5.0) {
                    saved_positions_[current_track_.id] = st.position_seconds;
                    if (saved_positions_.size() > 100) saved_positions_.erase(saved_positions_.begin());
                    save_pos_now = true;
                }
            }
            if (trigger_sleep) {
                engine_.set_paused(true);
                update_discord_presence_now();
            } else if (save_pos_now) {
                save_integrations_config();
            }
        }

        // 1. Detectar transición Gapless de 0.00 ms ejecutada dentro del hilo de audio
        uint64_t gt = engine_.gapless_transitions();
        if (gt != last_seen_gapless_transitions_) {
            last_seen_gapless_transitions_ = gt;
            TrackRecord transitioned{};
            bool matched = false;
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                if (!up_next_queue_.empty() && up_next_queue_.front().id == staged_gapless_id_) {
                    TrackRecord tr = up_next_queue_.front();
                    up_next_queue_.erase(up_next_queue_.begin());
                    int insert_pos = std::clamp(queue_index_ + 1, 0, static_cast<int>(queue_.size()));
                    queue_.insert(queue_.begin() + insert_pos, tr);
                    queue_index_ = insert_pos;
                    current_track_ = tr;
                    transitioned = tr;
                    has_current_track_ = true;
                    staged_gapless_id_.clear();
                    last_handled_ended_id_.clear();
                    matched = true;
                } else if (queue_index_ + 1 < static_cast<int>(queue_.size())) {
                    queue_index_ += 1;
                    current_track_ = queue_[queue_index_];
                    transitioned = current_track_;
                    has_current_track_ = true;
                    staged_gapless_id_.clear();
                    last_handled_ended_id_.clear();
                    matched = true;
                }
            }
            if (matched) {
                library_.record_track_played(transitioned.id);
                apply_replay_gain_for_track(transitioned);
                load_lyrics_async(transitioned, transitioned.title, transitioned.artist,
                                  transitioned.durationMs / 1000.0, transitioned.id);
                update_discord_presence_now();
                std::thread([this, tr = transitioned]() {
                    lastfm_.on_track_started(tr.id, tr.title, tr.artist, tr.album, tr.durationMs / 1000,
                        [](const std::string& url, const std::string& form, std::string& resp_str) {
                            std::vector<uint8_t> r; int sc = 0;
                            bool ok2 = AppBackend::winhttp_request("POST", url, form, "application/x-www-form-urlencoded", r, sc, 4500);
                            resp_str.assign(r.begin(), r.end());
                            return ok2 && sc == 200;
                        });
                }).detach();
            }
        }

        // 2. Pre-cargar siguiente pista Gapless cuando faltan < 3.5 segundos
        if (st.state == hifi::win::PlaybackState::PLAYING && gapless_enabled_ && st.duration_seconds > 5.0 &&
            (st.duration_seconds - st.position_seconds) < 3.5)
        {
            std::string next_path, next_id;
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                if (!has_active_cue_ && repeat_mode_ != "ONE" && !sleep_timer_end_of_track_) {
                    const TrackRecord* nt = nullptr;
                    if (!up_next_queue_.empty()) nt = &up_next_queue_.front();
                    else if (queue_index_ + 1 < static_cast<int>(queue_.size())) nt = &queue_[queue_index_ + 1];
                    if (nt && nt->id != staged_gapless_id_ && !nt->isDsd && !nt->isCueSheet) {
                        next_path = nt->filePath;
                        next_id   = nt->id;
                        staged_gapless_id_ = next_id;
                    }
                }
            }
            if (!next_path.empty()) {
                engine_.prepare_next_gapless(next_path);
            }
        }

        // 3. Actualizar pista activa en hojas .CUE al avanzar en el tiempo
        if (st.state == hifi::win::PlaybackState::PLAYING) {
            bool cue_changed = false;
            CueTrackEntry ct{};
            TrackRecord cur_tr{};
            int new_cidx = 0;
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                if (has_active_cue_ && !active_cue_.tracks.empty()) {
                    int idx = 0;
                    for (size_t i = 0; i < active_cue_.tracks.size(); ++i) {
                        if (st.position_seconds + 0.15 >= active_cue_.tracks[i].startSeconds) idx = static_cast<int>(i);
                    }
                    if (idx != active_cue_index_) {
                        active_cue_index_ = idx;
                        ct = active_cue_.tracks[idx];
                        cur_tr = current_track_;
                        new_cidx = idx;
                        cue_changed = true;
                    }
                }
            }
            if (cue_changed) {
                load_lyrics_async(cur_tr, ct.title, ct.performer, ct.durationSeconds,
                                  cur_tr.id + "#cue_" + std::to_string(new_cidx));
                update_discord_presence_now();
            }
        }

        // 4. Scrobble automático a Last.fm al cruzar 50% o 4 minutos (no aplica a radio en vivo)
        if (tick % 10 == 0 && st.state == hifi::win::PlaybackState::PLAYING) {
            std::string cid;
            { std::lock_guard<std::mutex> lk(state_mutex_); if (has_current_track_ && !is_live_radio_) cid = current_track_.id; }
            if (!cid.empty()) {
                lastfm_.on_playback_progress(cid, st.position_seconds, st.duration_seconds,
                    [](const std::string& url, const std::string& form, std::string& resp_str) {
                        std::vector<uint8_t> r; int sc = 0;
                        bool ok2 = AppBackend::winhttp_request("POST", url, form, "application/x-www-form-urlencoded", r, sc, 4500);
                        resp_str.assign(r.begin(), r.end());
                        return ok2 && sc == 200;
                    });
            }
        }

        // 5. Fallback de avance normal si la transición no fue gapless (ej. cambio de sample rate / DSD)
        if (st.state == hifi::win::PlaybackState::ENDED) {
            bool should_advance = false;
            bool repeat_one = false;
            bool stop_for_sleep = false;
            bool cleared_pos = false;
            TrackRecord cur;
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                if (has_current_track_ && !is_live_radio_ && last_handled_ended_id_ != current_track_.id) {
                    last_handled_ended_id_ = current_track_.id;
                    if (saved_positions_.erase(current_track_.id) > 0) cleared_pos = true;
                    if (sleep_timer_end_of_track_) {
                        sleep_timer_end_of_track_ = false;
                        sleep_timer_end_ms_ = 0;
                        stop_for_sleep = true;
                    } else {
                        should_advance = true;
                        repeat_one = (repeat_mode_ == "ONE");
                        cur = current_track_;
                    }
                }
            }
            if (cleared_pos) save_integrations_config();
            if (stop_for_sleep) {
                engine_.stop();
                update_discord_presence_now();
            } else if (should_advance) {
                if (repeat_one) play_local_track(cur, 0, true, 0);
                else skip_next();
            }
        }
        if (tick % 3 == 0) {
            poll_remote_peer();
        }
        ++tick;
        hifi_sleep_ms(200);
    }
}

void AppBackend::udp_broadcaster_loop() {
    SOCKET s = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    if (s == INVALID_SOCKET) return;
    int yes = 1;
    setsockopt(s, SOL_SOCKET, SO_BROADCAST, reinterpret_cast<const char*>(&yes), sizeof(yes));

    sockaddr_in dst{};
    dst.sin_family      = AF_INET;
    dst.sin_port        = htons(static_cast<u_short>(kDiscoveryPort));
    dst.sin_addr.s_addr = INADDR_BROADCAST;

    while (running_.load(std::memory_order_acquire)) {
        auto st = build_connect_state_json();
        json beacon = {
            {"magic", "HIFI_CONNECT_V1"},
            {"deviceId", local_device_id_},
            {"deviceName", local_device_name_},
#ifdef _WIN32
            {"platform", "WINDOWS"},
            {"port", kHttpPort},
            {"dacName", st.value("dacName", "Windows Audio")},
#else
            {"platform", "LINUX"},
            {"port", kHttpPort},
            {"dacName", st.value("dacName", "Linux ALSA")},
#endif
            {"isPlaying", st.value("isPlaying", false)},
            {"trackTitle", st.value("title", "")},
            {"trackArtist", st.value("artist", "")}
        };
        std::string msg = beacon.dump();
        sendto(s, msg.data(), static_cast<int>(msg.size()), kSendFlags, reinterpret_cast<sockaddr*>(&dst), sizeof(dst));

        int64_t now = now_ms();
        {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            for (auto it = peers_.begin(); it != peers_.end();) {
                if ((now - it->second.lastSeenMs) > 10000) it = peers_.erase(it);
                else ++it;
            }
        }
        for (int s_i = 0; s_i < 10 && running_.load(std::memory_order_acquire); ++s_i) {
            hifi_sleep_ms(200);
        }
    }
    closesocket(s);
}

void AppBackend::udp_listener_loop() {
    SOCKET s = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    if (s == INVALID_SOCKET) return;
    int yes = 1;
    setsockopt(s, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&yes), sizeof(yes));
    setsockopt(s, SOL_SOCKET, SO_BROADCAST, reinterpret_cast<const char*>(&yes), sizeof(yes));

    sockaddr_in addr{};
    addr.sin_family      = AF_INET;
    addr.sin_port        = htons(static_cast<u_short>(kDiscoveryPort));
    addr.sin_addr.s_addr = INADDR_ANY;
    if (bind(s, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) == SOCKET_ERROR) {
        closesocket(s);
        return;
    }
    udp_sock_ = static_cast<uintptr_t>(s);

    char buf[4096];
    while (running_.load(std::memory_order_acquire)) {
#ifndef _WIN32
        struct pollfd pfd{s, POLLIN, 0};
        int pr = ::poll(&pfd, 1, 250);
        if (pr == 0) continue;
        if (pr < 0) {
            if (errno == EINTR) continue;
            break;
        }
        if (pfd.revents & (POLLERR | POLLNVAL)) break;
#endif
        sockaddr_in from{};
        socklen_t fromlen = sizeof(from);
        int n = recvfrom(s, buf, sizeof(buf) - 1, 0, reinterpret_cast<sockaddr*>(&from), &fromlen);
        if (n <= 0) break;
        buf[n] = '\0';
        try {
            json o = json::parse(buf);
            if (o.value("magic", "") != "HIFI_CONNECT_V1") continue;
            std::string id = o.value("deviceId", "");
            if (id.empty() || id == local_device_id_) continue;
            char ipstr[64]{};
            inet_ntop(AF_INET, &from.sin_addr, ipstr, sizeof(ipstr));
            ConnectPeerInfo p;
            p.deviceId    = id;
            p.deviceName  = o.value("deviceName", "Android");
            p.platform    = o.value("platform", "ANDROID");
            p.ip          = ipstr;
            p.port        = o.value("port", kHttpPort);
            p.dacName     = o.value("dacName", "");
            p.isPlaying   = o.value("isPlaying", false);
            p.trackTitle  = o.value("trackTitle", "");
            p.trackArtist = o.value("trackArtist", "");
            p.lastSeenMs  = now_ms();
            bool should_save_peer = false;
            {
                std::lock_guard<std::mutex> ck(connect_mutex_);
                auto sit = saved_peers_.find(id);
                if (sit != saved_peers_.end()) {
                    if (sit->second.ip != p.ip || sit->second.port != p.port ||
                        (!p.dacName.empty() && sit->second.dacName != p.dacName)) {
                        sit->second.ip = p.ip;
                        sit->second.port = p.port;
                        sit->second.deviceName = p.deviceName;
                        if (!p.dacName.empty()) sit->second.dacName = p.dacName;
                        should_save_peer = true;
                    }
                } else {
                    // Migración automática si el dispositivo ya estaba guardado con un deviceId antiguo
                    for (auto it = saved_peers_.begin(); it != saved_peers_.end(); ++it) {
                        if (it->second.deviceName == p.deviceName && it->second.platform == p.platform) {
                            const std::string old_id = it->first;
                            if (saved_peer_tokens_.count(old_id) && !saved_peer_tokens_.count(id)) {
                                saved_peer_tokens_[id] = saved_peer_tokens_[old_id];
                            }
                            if (trusted_incoming_.count(old_id) && !trusted_incoming_.count(id)) {
                                TrustedDeviceEntry td = trusted_incoming_[old_id];
                                td.deviceId = id;
                                trusted_incoming_[id] = td;
                            }
                            SavedPeerEntry nsp = it->second;
                            nsp.deviceId = id;
                            nsp.ip = p.ip;
                            nsp.port = p.port;
                            if (!p.dacName.empty()) nsp.dacName = p.dacName;
                            saved_peers_[id] = nsp;
                            saved_peers_.erase(it);
                            should_save_peer = true;
                            break;
                        }
                    }
                }
                peers_[id] = std::move(p);
            }
            if (should_save_peer) save_integrations_config();
        } catch (...) {}
    }
    closesocket(s);
}

bool AppBackend::is_allowed_host(const std::string& host_header) const {
    if (host_header.empty()) return true; // HTTP/1.0 sin Host (clientes locales simples)
    std::string h = strip_host_port(host_header);
    if (h == "127.0.0.1" || h == "localhost" || h == "::1") return true;
    if (!local_ip_.empty() && h == strip_host_port(local_ip_)) return true;
    if (is_rfc1918_or_local_ipv4(h)) return true;
    return false;
}

void AppBackend::http_server_loop() {
    SOCKET ls = static_cast<SOCKET>(listen_sock_);
    while (running_.load(std::memory_order_acquire)) {
#ifndef _WIN32
        struct pollfd pfd{ls, POLLIN, 0};
        int pr = ::poll(&pfd, 1, 250);
        if (pr == 0) continue;
        if (pr < 0) {
            if (errno == EINTR) continue;
            break;
        }
        if (pfd.revents & (POLLERR | POLLNVAL)) break;
#endif
        SOCKET c = accept(ls, nullptr, nullptr);
        if (c == INVALID_SOCKET) break;
        {
            std::lock_guard<std::mutex> qlk(http_queue_mtx_);
            if (http_queue_.size() >= 128) {
                closesocket(c);
                continue;
            }
            http_queue_.push_back(static_cast<uintptr_t>(c));
        }
        http_queue_cv_.notify_one();
    }
}

void AppBackend::http_worker_loop() {
    while (true) {
        uintptr_t sock_raw = static_cast<uintptr_t>(INVALID_SOCKET);
        {
            std::unique_lock<std::mutex> ulk(http_queue_mtx_);
            http_queue_cv_.wait(ulk, [this]() {
                return !http_queue_.empty() || !running_.load(std::memory_order_acquire);
            });
            if (http_queue_.empty() && !running_.load(std::memory_order_acquire)) {
                break;
            }
            sock_raw = http_queue_.front();
            http_queue_.pop_front();
        }
        if (sock_raw != static_cast<uintptr_t>(INVALID_SOCKET)) {
            handle_client_socket(sock_raw);
        }
    }
}

void AppBackend::handle_sse_stream(uintptr_t sock_raw, const std::string& cors_origin) {
    SOCKET s = static_cast<SOCKET>(sock_raw);
    struct SseGuard {
        std::atomic<int>& counter;
        explicit SseGuard(std::atomic<int>& c) : counter(c) { counter.fetch_add(1, std::memory_order_relaxed); }
        ~SseGuard() { counter.fetch_sub(1, std::memory_order_relaxed); }
    } guard(active_sse_clients_);

    std::ostringstream hdr;
    hdr << "HTTP/1.1 200 OK\r\n"
        << "Content-Type: text/event-stream; charset=utf-8\r\n"
        << "Cache-Control: no-cache\r\n"
        << "X-Accel-Buffering: no\r\n";
    if (!cors_origin.empty()) {
        hdr << "Access-Control-Allow-Origin: " << cors_origin << "\r\n"
            << "Vary: Origin\r\n";
    }
    hdr << "Connection: keep-alive\r\n\r\n";
    std::string hs = hdr.str();
    if (!send_all(s, hs.data(), hs.size())) return;

    std::string last_status_dump;
    bool last_wave_active = false;
    int status_tick = 0;
    int keepalive_tick = 0;

    // Empujar estado inicial de inmediato
    {
        json stj = build_ui_status_json();
        last_status_dump = stj.dump(-1, ' ', false, json::error_handler_t::replace);
        std::string ev = "event: status\ndata: " + last_status_dump + "\n\n";
        if (!send_all(s, ev.data(), ev.size())) return;
    }

    while (running_.load(std::memory_order_acquire)) {
        std::this_thread::sleep_for(std::chrono::milliseconds(40));
        bool sent_anything = false;

        // 1. Waveform compacto a ~25 Hz solo mientras reproduce y la UI lo pide
        auto est = engine_.get_status();
        bool playing = (est.state == hifi::win::PlaybackState::PLAYING);
        bool want_wave = sse_wave_wanted_.load(std::memory_order_acquire) && playing;
        if (want_wave) {
            auto wf = engine_.get_waveform();
            auto mt = engine_.get_meters();
            std::ostringstream ws;
            ws << "event: wave\ndata: {\"active\":true,\"samples\":[";
            for (size_t i = 0; i < wf.size(); ++i) {
                if (i > 0) ws << ',';
                ws << (std::round(wf[i] * 1000.0f) / 1000.0f);
            }
            ws << "],\"meters\":{\"rmsL\":" << (std::round(mt.rms_l * 10000.0f) / 10000.0f)
               << ",\"rmsR\":" << (std::round(mt.rms_r * 10000.0f) / 10000.0f)
               << ",\"peakL\":" << (std::round(mt.peak_l * 10000.0f) / 10000.0f)
               << ",\"peakR\":" << (std::round(mt.peak_r * 10000.0f) / 10000.0f)
               << ",\"phase\":" << (std::round(mt.phase_corr * 1000.0f) / 1000.0f)
               << "}}\n\n";
            std::string ev = ws.str();
            if (!send_all(s, ev.data(), ev.size())) return;
            last_wave_active = true;
            sent_anything = true;
        } else if (last_wave_active) {
            static const char kInactive[] = "event: wave\ndata: {\"active\":false}\n\n";
            if (!send_all(s, kInactive, sizeof(kInactive) - 1)) return;
            last_wave_active = false;
            sent_anything = true;
        }

        // 2. Estado JSON cada ~240 ms solo cuando cambia (cero tráfico en pausa)
        if (++status_tick >= 6) {
            status_tick = 0;
            json stj = build_ui_status_json();
            std::string dump = stj.dump(-1, ' ', false, json::error_handler_t::replace);
            if (dump != last_status_dump) {
                last_status_dump = std::move(dump);
                std::string ev = "event: status\ndata: " + last_status_dump + "\n\n";
                if (!send_all(s, ev.data(), ev.size())) return;
                sent_anything = true;
            }
        }

        // 3. Heartbeat cada 10 s para detectar cierres silenciosos
        if (sent_anything) {
            keepalive_tick = 0;
        } else if (++keepalive_tick >= 250) {
            keepalive_tick = 0;
            static const char kKa[] = ": keepalive\n\n";
            if (!send_all(s, kKa, sizeof(kKa) - 1)) return;
        }
    }
}

void AppBackend::handle_client_socket(uintptr_t sock_raw) {
    SOCKET s = static_cast<SOCKET>(sock_raw);
    int nodelay = 1;
    setsockopt(s, IPPROTO_TCP, TCP_NODELAY, reinterpret_cast<const char*>(&nodelay), sizeof(nodelay));
#ifdef _WIN32
    DWORD timeout = 8000;
    setsockopt(s, SOL_SOCKET, SO_RCVTIMEO, reinterpret_cast<const char*>(&timeout), sizeof(timeout));
#else
    struct timeval tv{8, 0};
    setsockopt(s, SOL_SOCKET, SO_RCVTIMEO, reinterpret_cast<const char*>(&tv), sizeof(tv));
#endif

    bool is_local_client = false;
    std::string peer_ip;
    {
        sockaddr_in sa{};
        socklen_t slen = sizeof(sa);
        if (getpeername(s, reinterpret_cast<sockaddr*>(&sa), &slen) == 0) {
            char ipbuf[64]{};
            inet_ntop(AF_INET, &sa.sin_addr, ipbuf, sizeof(ipbuf));
            peer_ip = ipbuf;
            if (peer_ip == "127.0.0.1") is_local_client = true;
        }
    }

    std::string rx_buf;
    rx_buf.reserve(4096);
    char tmp[4096];

    for (int req_idx = 0; req_idx < 1000 && running_.load(std::memory_order_acquire); ++req_idx) {
        size_t hdr_end = rx_buf.find("\r\n\r\n");
        while (hdr_end == std::string::npos && rx_buf.size() < 32768) {
#ifdef _WIN32
            WSAPOLLFD pfd{};
            pfd.fd = s;
            pfd.events = POLLIN;
            int pr = WSAPoll(&pfd, 1, 15000);
#else
            struct pollfd pfd{s, POLLIN, 0};
            int pr = ::poll(&pfd, 1, 15000);
#endif
            if (pr <= 0 || (pfd.revents & (POLLERR | POLLHUP | POLLNVAL))) {
                closesocket(s);
                return;
            }
            int n = recv(s, tmp, sizeof(tmp), 0);
            if (n <= 0) {
                closesocket(s);
                return;
            }
            rx_buf.append(tmp, static_cast<size_t>(n));
            hdr_end = rx_buf.find("\r\n\r\n");
        }
        if (hdr_end == std::string::npos) { closesocket(s); return; }

        std::string headers = rx_buf.substr(0, hdr_end);
        size_t body_offset = hdr_end + 4;

        size_t content_len = 0;
        std::string req_token;
        std::string req_range;
        std::string req_host;
        std::string req_origin;
        std::string req_conn;
        {
            std::istringstream iss(headers);
            std::string ln;
            while (std::getline(iss, ln)) {
                if (!ln.empty() && ln.back() == '\r') ln.pop_back();
                std::string low = ln;
                for (char& c : low) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
                if (low.rfind("content-length:", 0) == 0) {
                    try { content_len = std::stoull(ln.substr(15)); } catch (...) { content_len = 0; }
                } else if (low.rfind("x-hifi-token:", 0) == 0) {
                    req_token = ln.substr(13);
                    while (!req_token.empty() && (req_token.front() == ' ' || req_token.front() == '\t')) req_token.erase(req_token.begin());
                } else if (low.rfind("range:", 0) == 0) {
                    req_range = ln.substr(6);
                    while (!req_range.empty() && (req_range.front() == ' ' || req_range.front() == '\t')) req_range.erase(req_range.begin());
                } else if (low.rfind("host:", 0) == 0) {
                    req_host = ln.substr(5);
                } else if (low.rfind("origin:", 0) == 0) {
                    req_origin = ln.substr(7);
                    while (!req_origin.empty() && (req_origin.front() == ' ' || req_origin.front() == '\t')) req_origin.erase(req_origin.begin());
                } else if (low.rfind("connection:", 0) == 0) {
                    req_conn = low.substr(11);
                }
            }
        }

        if (content_len > 4 * 1024 * 1024) {
            t_http_keep_alive = false;
            t_http_cors_origin.clear();
            send_http(s, 400, "text/plain", "Payload too large", 17);
            closesocket(s);
            return;
        }

        while (rx_buf.size() - body_offset < content_len) {
            int n = recv(s, tmp, sizeof(tmp), 0);
            if (n <= 0) { closesocket(s); return; }
            rx_buf.append(tmp, static_cast<size_t>(n));
        }

        std::string body = (content_len > 0) ? rx_buf.substr(body_offset, content_len) : std::string();
        rx_buf.erase(0, body_offset + content_len);

        // Parse request line
        size_t sp1 = headers.find(' ');
        size_t sp2 = (sp1 != std::string::npos) ? headers.find(' ', sp1 + 1) : std::string::npos;
        size_t line_end = headers.find("\r\n");
        if (sp1 == std::string::npos || sp2 == std::string::npos) { closesocket(s); return; }

        std::string method   = headers.substr(0, sp1);
        std::string fullpath = headers.substr(sp1 + 1, sp2 - sp1 - 1);
        std::string version  = (line_end != std::string::npos) ? headers.substr(sp2 + 1, line_end - sp2 - 1) : headers.substr(sp2 + 1);
        std::string path     = fullpath.substr(0, fullpath.find('?'));
        std::string qstr     = (fullpath.find('?') != std::string::npos) ? fullpath.substr(fullpath.find('?') + 1) : "";
        auto qparams         = parse_query(qstr);

        const bool is_http10 = (version.find("1.0") != std::string::npos);
        const bool client_wants_close = (req_conn.find("close") != std::string::npos);
        const bool client_wants_ka = (req_conn.find("keep-alive") != std::string::npos);
        bool keep_alive = (!client_wants_close) && (!is_http10 || client_wants_ka);

        // ── Defensa Anti-DNS Rebinding y Anti-CSRF ─────────────────────
        t_http_keep_alive = false;
        t_http_cors_origin.clear();
        if (!is_allowed_host(req_host)) {
            send_http(s, 403, "text/plain", "Forbidden Host", 14);
            closesocket(s);
            return;
        }
        std::string validated_origin;
        if (!req_origin.empty()) {
            std::string ohost = extract_origin_host(req_origin);
            if (!ohost.empty() && is_allowed_host(ohost)) {
                validated_origin = req_origin;
            } else {
                send_http(s, 403, "text/plain", "Forbidden Origin", 16);
                closesocket(s);
                return;
            }
        }
        t_http_cors_origin = validated_origin;
        t_http_keep_alive = keep_alive && (path != "/api/stream") && (path != "/api/events");

        auto parse_body = [&]() -> json {
            if (body.empty()) return json::object();
            try { return json::parse(body); } catch (...) { return json::object(); }
        };

        if (method == "OPTIONS") {
            send_http(s, 200, "text/plain", "", 0, "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type, X-HiFi-Token\r\n");
            if (!keep_alive) { closesocket(s); return; }
            continue;
        }

        if (req_token.empty() && qparams.count("token")) req_token = qparams["token"];

        // ── SSE push para UI (cero polling HTTP) ───────────────────────
        if (method == "GET" && path == "/api/events") {
            if (!is_local_client && !is_valid_incoming_token(req_token)) {
                t_http_keep_alive = false;
                send_json(s, {{"ok", false}, {"error", "PAIRING_REQUIRED"}}, 401);
                closesocket(s);
                return;
            }
            if (active_sse_clients_.load(std::memory_order_relaxed) >= kMaxSseClients) {
                t_http_keep_alive = false;
                send_http(s, 503, "text/plain", "Too many event streams", 22);
                closesocket(s);
                return;
            }
            handle_sse_stream(static_cast<uintptr_t>(s), validated_origin);
            closesocket(s);
            return;
        }

        try {
        // ── Emparejamiento LAN por PIN con rate limiting (5 / 60s) ─────
        if (method == "POST" && path == "/api/connect/pair") {
            const int64_t now = now_ms();
            {
                std::lock_guard<std::mutex> rk(pair_rate_mtx_);
                auto it = pair_failures_.find(peer_ip);
                if (it != pair_failures_.end()) {
                    if (now - it->second.second > 60000) {
                        pair_failures_.erase(it);
                    } else if (it->second.first >= 5) {
                        send_json(s, {{"ok", false}, {"error", "RATE_LIMITED"}}, 429);
                        if (!t_http_keep_alive) { closesocket(s); return; }
                        continue;
                    }
                }
            }
            json p = parse_body();
            std::string pin = p.value("pin", "");
            std::string dev_id = p.value("deviceId", "");
            std::string dev_name = p.value("deviceName", "Dispositivo");
            std::string return_tok = p.value("returnToken", "");
            std::string dev_plat = p.value("platform", "ANDROID");
            int dev_port = p.value("port", kHttpPort);
            if (dev_port <= 0 || dev_port > 65535) dev_port = kHttpPort;
            bool ok = false;
            std::string issued_token;
            {
                std::lock_guard<std::mutex> ck(connect_mutex_);
                if (!pin.empty() && pin == connect_pin_ && !dev_id.empty()) {
                    auto it = trusted_incoming_.find(dev_id);
                    if (it != trusted_incoming_.end() && !it->second.token.empty()) {
                        issued_token = it->second.token;
                        it->second.deviceName = dev_name;
                    } else {
                        issued_token = random_hex_token();
                        trusted_incoming_[dev_id] = TrustedDeviceEntry{dev_id, dev_name, issued_token};
                    }
                    if (!return_tok.empty()) {
                        saved_peer_tokens_[dev_id] = return_tok;
                    }
                    if (!peer_ip.empty() && peer_ip != "127.0.0.1") {
                        saved_peers_[dev_id] = SavedPeerEntry{dev_id, dev_name, dev_plat, peer_ip, dev_port, ""};
                    }
                    ok = true;
                }
            }
            if (ok) {
                {
                    std::lock_guard<std::mutex> rk(pair_rate_mtx_);
                    pair_failures_.erase(peer_ip);
                }
                save_integrations_config();
                send_json(s, {{"ok", true}, {"token", issued_token}, {"deviceId", local_device_id_}, {"deviceName", local_device_name_}});
            } else {
                {
                    std::lock_guard<std::mutex> rk(pair_rate_mtx_);
                    auto& e = pair_failures_[peer_ip];
                    if (now - e.second > 60000) { e = {1, now}; }
                    else { e.first++; }
                }
                send_json(s, {{"ok", false}, {"error", "PIN incorrecto"}}, 403);
            }
            if (!t_http_keep_alive) { closesocket(s); return; }
            continue;
        }

        // ── Bloqueo de seguridad para IPs externas sin emparejar ───────
        if (!is_local_client && path != "/api/state" && !is_valid_incoming_token(req_token)) {
            send_json(s, {{"ok", false}, {"error", "PAIRING_REQUIRED"}}, 401);
            if (!t_http_keep_alive) { closesocket(s); return; }
            continue;
        }

        // ── Archivos estáticos de la UI (WebView2) ─────────────────────
        if (method == "GET" && (path == "/" || path == "/index.html" || path == "/style.css" || path == "/app.js" || path == "/i18n.js" || path == "/kairo_studio.js")) {
            std::string fname = (path == "/") ? "index.html" : path.substr(1);
            std::string mime = "text/html; charset=utf-8";
            if (fname.ends_with(".css")) mime = "text/css; charset=utf-8";
            else if (fname.ends_with(".js")) mime = "application/javascript; charset=utf-8";

            std::ifstream f(hifi_fs_path(ui_dir_) / hifi_fs_path(fname), std::ios::binary);
            if (f.is_open()) {
                std::string data((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
                send_http(s, 200, mime, data.data(), data.size(), "Cache-Control: no-cache\r\n");
            } else {
                send_http(s, 404, "text/plain", "UI file missing", 15);
            }
            if (!t_http_keep_alive) { closesocket(s); return; }
            continue;
        }

    // ── Endpoints HiFi Connect (100% compatibles con Android) ──────────
    if (method == "GET" && path == "/api/state") {
        json stj = build_connect_state_json();
        if (!is_local_client) stj["requiresPairing"] = !is_valid_incoming_token(req_token);
        send_json(s, stj);
    } else if (method == "GET" && path == "/api/artwork") {
        std::string cur_id;
        { std::lock_guard<std::mutex> lk(state_mutex_); if (has_current_track_) cur_id = current_track_.id; }
        std::vector<uint8_t> bytes; std::string mime;
        if (!cur_id.empty() && library_.get_artwork_bytes(cur_id, bytes, mime)) {
            send_http(s, 200, mime, bytes.data(), bytes.size(), "Cache-Control: no-cache\r\n");
        } else send_http(s, 404, "text/plain", "", 0);
    } else if (method == "GET" && path == "/api/library") {
        auto parse_int = [](const std::string& v, int def) -> int {
            if (v.empty()) return def;
            try { return std::max(0, std::stoi(v)); } catch (...) { return def; }
        };
        const bool paged = qparams.count("paged") && qparams["paged"] == "1";
        const int limit  = parse_int(qparams["limit"], paged ? 200 : 0);
        const int offset = parse_int(qparams["offset"], 0);
        const std::string sort = qparams.count("sort") ? qparams["sort"] : "default";
        const std::string q    = qparams.count("q") ? qparams["q"] : "";
        auto page = library_.query_library_page(q, limit, offset, sort);
        if (paged) {
            send_json(s, {
                {"items", page.items},
                {"total", page.total},
                {"offset", page.offset},
                {"limit", page.limit},
                {"hasMore", page.hasMore}
            });
        } else {
            const std::string body = page.items.dump(-1, ' ', false, json::error_handler_t::replace);
            const std::string hdr  = "X-Total-Count: " + std::to_string(page.total) + "\r\n";
            send_http(s, 200, "application/json; charset=utf-8", body.data(), body.size(), hdr);
        }
    } else if (method == "POST" && path == "/api/command") {
        json p = parse_body();
        std::string act = p.value("action", "");
        if (act == "toggle") toggle_play_pause();
        else if (act == "play") engine_.set_paused(false);
        else if (act == "pause") engine_.set_paused(true);
        else if (act == "next") skip_next();
        else if (act == "prev") skip_previous();
        else if (act == "seek") engine_.seek_seconds(p.value("positionMs", 0LL) / 1000.0);
        else if (act == "setVolume") engine_.set_volume_percent(p.value("percent", 100));
        else if (act == "stepVolume") engine_.set_volume_percent(engine_.get_status().volume_percent + p.value("delta", 0));
        else if (act == "toggleMute") engine_.set_muted(!engine_.get_status().muted);
        else if (act == "cycleShuffle") cycle_shuffle();
        else if (act == "cycleRepeat") cycle_repeat();
        else if (act == "playTrack") play_track_by_id(p.value("trackId", ""));
        else if (act == "addToQueue") {
            TrackRecord tr;
            if (library_.find_track_by_id(p.value("trackId", ""), tr)) {
                std::lock_guard<std::mutex> lk(state_mutex_);
                queue_.push_back(tr);
            }
        } else if (act == "jumpQueue") {
            int idx = p.value("index", -1);
            TrackRecord tr; bool ok = false;
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                if (idx >= 0 && idx < static_cast<int>(queue_.size())) {
                    queue_index_ = idx;
                    tr = queue_[idx];
                    ok = true;
                }
            }
            if (ok) play_local_track(tr, 0);
        } else if (act == "selectSacdTrack") {
            engine_.select_sacd_track(p.value("index", 0));
        } else if (act == "selectCueTrack") {
            select_cue_track(p.value("index", 0));
        } else if (act == "handoffFrom") {
            std::string sock_ip;
            sockaddr_in peer_sa{};
            socklen_t slen = sizeof(peer_sa);
            if (getpeername(s, reinterpret_cast<sockaddr*>(&peer_sa), &slen) == 0) {
                char ipbuf[64]{};
                if (inet_ntop(AF_INET, &peer_sa.sin_addr, ipbuf, sizeof(ipbuf))) sock_ip = ipbuf;
            }
            ConnectPeerInfo src{};
            src.ip     = p.value("sourceIp", "");
            if (src.ip.empty() || src.ip == "127.0.0.1" || src.ip == "0.0.0.0") src.ip = sock_ip;
            src.port   = p.value("sourcePort", kHttpPort);
            std::string tid    = p.value("trackId", "");
            std::string title  = p.value("title", "");
            std::string artist = p.value("artist", "");
            std::string album  = p.value("album", "");
            int64_t pos_ms     = p.value("positionMs", 0LL);
            if (!src.ip.empty()) {
                std::thread([this, src, sock_ip, tid, title, artist, album, pos_ms]() {
                    if (!play_from_remote_stream(src, tid, title, artist, album, pos_ms) &&
                        !sock_ip.empty() && sock_ip != src.ip) {
                        ConnectPeerInfo alt = src;
                        alt.ip = sock_ip;
                        play_from_remote_stream(alt, tid, title, artist, album, pos_ms);
                    }
                }).detach();
            }
        }
        send_json(s, {{"ok", true}});
    } else if ((method == "GET" || method == "HEAD") && path == "/api/stream") {
        TrackRecord tr;
        if (qparams.count("id") && library_.find_track_by_id(qparams["id"], tr)) {
            std::string target_file = tr.filePath;
            if (tr.isCueSheet) {
                CueSheetInfo cue;
                if (LibraryManager::parse_cue_sheet(tr.filePath, cue)) target_file = cue.audioPath;
            }
            FILE* fp = hifi_fopen_utf8(target_file, "rb");
            if (fp) {
                _fseeki64(fp, 0, SEEK_END);
                int64_t total_len = _ftelli64(fp);
                _fseeki64(fp, 0, SEEK_SET);
                std::string mime = "application/octet-stream";
                if (tr.extension == "flac") mime = "audio/flac";
                else if (tr.extension == "wav") mime = "audio/wav";
                else if (tr.extension == "mp3") mime = "audio/mpeg";
                else if (tr.extension == "m4a" || tr.extension == "alac") mime = "audio/mp4";
                else if (tr.extension == "ogg" || tr.extension == "opus") mime = "audio/ogg";
                else if (tr.extension == "aac") mime = "audio/aac";
                else if (tr.extension == "dsf") mime = "audio/x-dsf";
                else if (tr.extension == "dff") mime = "audio/x-dff";

                std::string stream_ext = tr.extension;
                if (tr.isCueSheet) {
                    auto dot = target_file.rfind('.');
                    if (dot != std::string::npos) {
                        stream_ext = target_file.substr(dot + 1);
                        for (char& c : stream_ext) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
                    }
                }
                std::string safe_disp_name = tr.fileName.empty() ? ("track." + (stream_ext.empty() ? "flac" : stream_ext)) : tr.fileName;
                for (char& c : safe_disp_name) {
                    unsigned char uc = static_cast<unsigned char>(c);
                    if (uc < 0x20 || uc > 0x7E || c == '"' || c == '\\' || c == '/') c = '_';
                }

                bool has_range = false;
                bool range_invalid = false;
                int64_t range_start = 0;
                int64_t range_end = (total_len > 0) ? (total_len - 1) : 0;

                if (!req_range.empty() && total_len > 0) {
                    std::string rlow = req_range;
                    for (char& c : rlow) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
                    if (rlow.rfind("bytes=", 0) == 0) {
                        std::string spec = req_range.substr(6);
                        size_t comma = spec.find(',');
                        if (comma != std::string::npos) spec = spec.substr(0, comma);
                        size_t dash = spec.find('-');
                        if (dash != std::string::npos) {
                            std::string s_part = spec.substr(0, dash);
                            std::string e_part = spec.substr(dash + 1);
                            try {
                                if (s_part.empty() && !e_part.empty()) {
                                    int64_t suffix = std::stoll(e_part);
                                    if (suffix > 0) {
                                        range_start = (suffix >= total_len) ? 0 : (total_len - suffix);
                                        range_end = total_len - 1;
                                        has_range = true;
                                    } else {
                                        range_invalid = true;
                                    }
                                } else if (!s_part.empty()) {
                                    range_start = std::stoll(s_part);
                                    range_end = e_part.empty() ? (total_len - 1) : std::stoll(e_part);
                                    if (range_end >= total_len) range_end = total_len - 1;
                                    if (range_start < 0 || range_start >= total_len || range_start > range_end) {
                                        range_invalid = true;
                                    } else {
                                        has_range = true;
                                    }
                                }
                            } catch (...) {
                                has_range = false;
                            }
                        }
                    }
                }

                if (range_invalid) {
                    std::ostringstream hdr;
                    hdr << "HTTP/1.1 416 Range Not Satisfiable\r\n"
                        << "Content-Range: bytes */" << total_len << "\r\n"
                        << "Accept-Ranges: bytes\r\n"
                        << "Content-Length: 0\r\n"
                        << "Access-Control-Allow-Origin: *\r\n"
                        << "Connection: close\r\n\r\n";
                    std::string hs = hdr.str();
                    send(s, hs.data(), static_cast<int>(hs.size()), kSendFlags);
                } else {
                    int64_t content_length = has_range ? (range_end - range_start + 1) : total_len;
                    std::ostringstream hdr;
                    hdr << (has_range ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n")
                        << "Content-Type: " << mime << "\r\n"
                        << "Accept-Ranges: bytes\r\n"
                        << "Content-Length: " << content_length << "\r\n";
                    if (has_range) {
                        hdr << "Content-Range: bytes " << range_start << "-" << range_end << "/" << total_len << "\r\n";
                    }
                    if (!stream_ext.empty()) {
                        hdr << "X-Track-Extension: " << stream_ext << "\r\n";
                    }
                    hdr << "Content-Disposition: inline; filename=\"" << safe_disp_name << "\"\r\n"
                        << "Access-Control-Allow-Origin: *\r\n"
                        << "Connection: close\r\n\r\n";
                    std::string hs = hdr.str();
                    send(s, hs.data(), static_cast<int>(hs.size()), kSendFlags);

                    if (method == "GET" && content_length > 0) {
#ifdef _WIN32
                        DWORD snd_to = 30000;
                        setsockopt(s, SOL_SOCKET, SO_SNDTIMEO, reinterpret_cast<const char*>(&snd_to), sizeof(snd_to));
#else
                        struct timeval stv{30, 0};
                        setsockopt(s, SOL_SOCKET, SO_SNDTIMEO, reinterpret_cast<const char*>(&stv), sizeof(stv));
#endif
                        if (has_range && range_start > 0) _fseeki64(fp, range_start, SEEK_SET);
                        char chunk[65536];
                        int64_t remaining = content_length;
                        while (remaining > 0) {
                            size_t to_read = static_cast<size_t>(std::min<int64_t>(sizeof(chunk), remaining));
                            size_t n = std::fread(chunk, 1, to_read, fp);
                            if (n == 0) break;
                            size_t sent = 0;
                            while (sent < n) {
                                int k = send(s, chunk + sent, static_cast<int>(n - sent), kSendFlags);
                                if (k < 0) {
#ifndef _WIN32
                                    if (errno == EINTR) continue;
#endif
                                    sent = n; remaining = 0; break;
                                }
                                if (k == 0) { sent = n; remaining = 0; break; }
                                sent += static_cast<size_t>(k);
                            }
                            if (remaining == 0) break;
                            remaining -= static_cast<int64_t>(n);
                        }
                    }
                }
                std::fclose(fp);
            } else send_http(s, 404, "text/plain", "File unavailable", 16);
        } else send_http(s, 404, "text/plain", "Track not found", 15);
    } else if (method == "GET" && path == "/api/sync/collections") {
        send_json(s, library_.get_sync_payload_json());
    } else if (method == "POST" && path == "/api/sync/collections") {
        int merged = library_.merge_synced_collections(parse_body());
        if (merged > 0) library_version_.fetch_add(1, std::memory_order_release);
        send_json(s, {{"ok", true}, {"merged", merged}, {"collections", library_.get_collections_json()}});
    }
    // ── Endpoints locales de la UI WebView2 ────────────────────────────
    else if (method == "GET" && path == "/api/bootstrap") {
        send_json(s, build_bootstrap_json());
    } else if (method == "GET" && path == "/api/status") {
        send_json(s, build_ui_status_json());
    } else if (method == "GET" && path == "/api/waveform") {
        auto wf = engine_.get_waveform();
        auto mt = engine_.get_meters();
        auto st = engine_.get_status();
        json arr = json::array();
        for (float v : wf) arr.push_back(std::round(v * 1000.0f) / 1000.0f);
        send_json(s, {
            {"active", st.state == hifi::win::PlaybackState::PLAYING},
            {"samples", arr},
            {"meters", {
                {"rmsL", std::round(mt.rms_l * 10000.0f) / 10000.0f},
                {"rmsR", std::round(mt.rms_r * 10000.0f) / 10000.0f},
                {"peakL", std::round(mt.peak_l * 10000.0f) / 10000.0f},
                {"peakR", std::round(mt.peak_r * 10000.0f) / 10000.0f},
                {"phase", std::round(mt.phase_corr * 1000.0f) / 1000.0f}
            }}
        });
    } else if (method == "POST" && path == "/api/events/wave") {
        json p = parse_body();
        sse_wave_wanted_.store(p.value("enabled", false), std::memory_order_release);
        send_json(s, {{"ok", true}});
    } else if (method == "GET" && path == "/api/track-art") {
        std::vector<uint8_t> bytes; std::string mime;
        const bool thumb = qparams.count("thumb") && qparams["thumb"] == "1";
        if (qparams.count("id") && library_.get_artwork_bytes(qparams["id"], bytes, mime, thumb)) {
            send_http(s, 200, mime, bytes.data(), bytes.size(), "Cache-Control: public, max-age=86400\r\n");
        } else send_http(s, 404, "text/plain", "", 0);
    } else if (method == "GET" && path == "/api/connect/remote-art") {
        std::vector<uint8_t> bytes;
        { std::lock_guard<std::mutex> ck(connect_mutex_); bytes = remote_art_bytes_; }
        if (!bytes.empty()) send_http(s, 200, "image/jpeg", bytes.data(), bytes.size(), "Cache-Control: no-cache\r\n");
        else send_http(s, 404, "text/plain", "", 0);
    } else if (method == "GET" && path == "/api/connect/remote-track-art") {
        ConnectPeerInfo peer;
        const std::string req_pid = qparams.count("peerId") ? qparams["peerId"] : "";
        bool active = resolve_connect_peer(req_pid, peer);
        std::vector<uint8_t> bytes; int stcode = 0;
        if (active && qparams.count("id") && !qparams["id"].empty() &&
            winhttp_request("GET", "http://" + peer.ip + ":" + std::to_string(peer.port) + "/api/track-art?id=" + url_encode(qparams["id"]),
                            "", "", bytes, stcode, 2500, peer_auth_header(peer.deviceId)) && stcode == 200 && !bytes.empty())
        {
            send_http(s, 200, "image/jpeg", bytes.data(), bytes.size(), "Cache-Control: public, max-age=3600\r\n");
        } else send_http(s, 404, "text/plain", "", 0);
    } else if (method == "POST" && path == "/api/play") {
        json p = parse_body();
        std::string tid = (p.contains("trackId") && p["trackId"].is_string()) ? p["trackId"].get<std::string>() : "";
        std::vector<std::string> qids;
        if (p.contains("queueIds") && p["queueIds"].is_array()) {
            for (const auto& item : p["queueIds"]) {
                if (item.is_string()) qids.push_back(item.get<std::string>());
            }
        }
        bool ok = !tid.empty() && play_track_by_id(tid, qids);
        send_json(s, {{"ok", ok}, {"status", build_ui_status_json()}});
    } else if (method == "POST" && path == "/api/toggle") {
        toggle_play_pause();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/next") {
        skip_next();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/prev") {
        skip_previous();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/seek") {
        seek_seconds(parse_body().value("seconds", 0.0));
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/volume") {
        set_volume(parse_body().value("percent", 100));
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/mute") {
        toggle_mute();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/shuffle") {
        cycle_shuffle();
        send_json(s, {{"ok", true}, {"shuffleMode", shuffle_mode_}});
    } else if (method == "POST" && path == "/api/repeat") {
        cycle_repeat();
        send_json(s, {{"ok", true}, {"repeatMode", repeat_mode_}});
    } else if (method == "POST" && path == "/api/sacd-track") {
        int idx = parse_body().value("index", 0);
        bool ok = engine_.select_sacd_track(idx);
        if (ok) {
            std::string sj_raw = engine_.get_sacd_album_json();
            TrackRecord cur;
            { std::lock_guard<std::mutex> lk(state_mutex_); cur = current_track_; }
            try {
                json sj = json::parse(sj_raw);
                auto& st = sj["tracks"][idx];
                load_lyrics_async(cur, st.value("title", cur.title),
                                  st.value("performer", sj.value("albumArtist", cur.artist)),
                                  st.value("durationSeconds", 0.0),
                                  cur.id + "#sacd_" + std::to_string(idx));
            } catch (...) {}
        }
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/output") {
        json p = parse_body();
        std::string dev_id = p.value("deviceId", selected_device_id_);
        int mode = p.value("mode", selected_output_mode_);
        if (dev_id.rfind("asio:", 0) == 0) mode = 2;
        std::string applied_profile;
        int safe_vol = -1;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            selected_device_id_ = dev_id;
            selected_output_mode_ = mode;
            auto it = gear_profiles_.find(dev_id);
            if (it != gear_profiles_.end() && !p.contains("skipProfile")) {
                const auto& gp = it->second;
                if (dev_id.rfind("asio:", 0) != 0 && !p.contains("modeExplicit")) {
                    mode = gp.outputMode;
                    selected_output_mode_ = mode;
                }
                eq_enabled_ = gp.eqEnabled;
                eq_preamp_db_ = gp.eqPreampDb;
                eq_preset_ = gp.eqPresetName;
                for (size_t i = 0; i < eq_bands_.size() && i < gp.eqGains.size(); ++i) {
                    eq_bands_[i].gain_db = gp.eqGains[i];
                }
                engine_.set_eq_config(eq_enabled_, eq_preamp_db_, eq_bands_);
                crossfeed_mode_ = gp.crossfeedMode;
                engine_.set_crossfeed_mode(crossfeed_mode_);
                resample_mode_ = gp.resampleMode;
                engine_.set_resample_mode(resample_mode_);
                safe_vol = gp.safeVolume;
                applied_profile = gp.deviceName;
            }
        }
        if (safe_vol >= 0) {
            int cur_v = engine_.get_status().volume_percent;
            if (cur_v > safe_vol) engine_.set_volume_percent(safe_vol);
        }
        engine_.set_output_config(dev_id, static_cast<hifi::win::OutputMode>(mode));
        auto st = engine_.get_status();
        if (st.state == hifi::win::PlaybackState::PLAYING || st.state == hifi::win::PlaybackState::PAUSED) {
            double pos = st.position_seconds;
            bool paused = (st.state == hifi::win::PlaybackState::PAUSED);
            TrackRecord cur;
            { std::lock_guard<std::mutex> lk(state_mutex_); cur = current_track_; }
            if (engine_.play_file(cur.filePath, 0)) {
                if (pos > 0.5) engine_.seek_seconds(pos);
                if (paused) engine_.set_paused(true);
            }
        }
        save_integrations_config();
        send_json(s, {{"ok", true}, {"appliedProfile", applied_profile}, {"bootstrap", build_bootstrap_json()}});
    } else if (method == "POST" && path == "/api/gear-profile/save") {
        json p = parse_body();
        std::string dev_id = p.value("deviceId", selected_device_id_);
        std::string dev_name = p.value("deviceName", dev_id);
        bool save_vol = p.value("saveVolume", true);
        int cur_vol = engine_.get_status().volume_percent;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            GearProfile gp;
            gp.deviceId      = dev_id;
            gp.deviceName    = dev_name;
            gp.outputMode    = selected_output_mode_;
            gp.eqEnabled     = eq_enabled_;
            gp.eqPreampDb    = eq_preamp_db_;
            gp.eqPresetName  = eq_preset_;
            for (const auto& b : eq_bands_) gp.eqGains.push_back(b.gain_db);
            gp.crossfeedMode = crossfeed_mode_;
            gp.resampleMode  = resample_mode_;
            gp.iemName       = p.value("iemName", std::string(""));
            if (p.contains("safeVolume") && p["safeVolume"].is_number()) {
                gp.safeVolume = std::clamp(p["safeVolume"].get<int>(), -1, 100);
            } else {
                gp.safeVolume = save_vol ? cur_vol : -1;
            }
            gear_profiles_[dev_id] = std::move(gp);
        }
        save_integrations_config();
        send_json(s, {{"ok", true}, {"bootstrap", build_bootstrap_json()}});
    } else if (method == "POST" && path == "/api/gear-profile/delete") {
        std::string dev_id = parse_body().value("deviceId", "");
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            gear_profiles_.erase(dev_id);
        }
        save_integrations_config();
        send_json(s, {{"ok", true}, {"bootstrap", build_bootstrap_json()}});
    } else if (method == "POST" && path == "/api/eq") {
        json p = parse_body();
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            eq_enabled_   = p.value("enabled", eq_enabled_);
            eq_preamp_db_ = p.value("preampDb", eq_preamp_db_);
            eq_preset_    = p.value("presetName", eq_preset_);
            if (p.contains("bands") && p["bands"].is_array()) {
                for (size_t i = 0; i < std::min<size_t>(10, p["bands"].size()); ++i) {
                    eq_bands_[i].enabled = p["bands"][i].value("enabled", true);
                    int t = std::clamp(p["bands"][i].value("type", static_cast<int>(eq_bands_[i].type)), 0, 4);
                    eq_bands_[i].type    = static_cast<hifi::audio::EqFilterType>(t);
                    eq_bands_[i].gain_db = std::clamp(p["bands"][i].value("gainDb", 0.0), -20.0, 20.0);
                    eq_bands_[i].freq_hz = std::clamp(p["bands"][i].value("freqHz", eq_bands_[i].freq_hz), 20.0, 20000.0);
                    eq_bands_[i].q       = std::clamp(p["bands"][i].value("q", 1.414), 0.1, 18.0);
                }
            }
            engine_.set_eq_config(eq_enabled_, eq_preamp_db_, eq_bands_);
        }
        save_integrations_config();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/eq/solo") {
        int band = parse_body().value("band", -1);
        engine_.set_eq_solo_band(band);
        send_json(s, {{"ok", true}, {"band", band}});
    } else if (method == "GET" && path == "/api/track/analysis") {
        std::string id = qparams.count("id") ? qparams["id"] : "";
        TrackRecord tr;
        if (id.empty() || !library_.find_track_by_id(id, tr)) {
            send_json(s, {{"ok", false}}, 404);
        } else {
            hifi::win::TrackAnalysis ta;
            bool cached = false;
            {
                std::lock_guard<std::mutex> lk(analysis_mutex_);
                auto it = analysis_cache_.find(id);
                if (it != analysis_cache_.end()) { ta = it->second; cached = true; }
            }
            if (!cached) {
                ta = hifi::win::DesktopAudioEngine::analyze_track_file(tr.filePath);
                std::lock_guard<std::mutex> lk(analysis_mutex_);
                if (analysis_cache_.size() >= 128) analysis_cache_.clear();
                analysis_cache_[id] = ta;
            }
            json env = json::array();
            for (float v : ta.envelope) env.push_back(std::round(v * 1000.0f) / 1000.0f);
            send_json(s, {
                {"ok", ta.ok},
                {"dr", ta.dr_score},
                {"truePeakDb", ta.true_peak_db},
                {"rmsDb", ta.rms_db},
                {"envelope", env}
            });
        }
    } else if (method == "GET" && path == "/api/album/booklet") {
        std::string tid = qparams.count("trackId") ? qparams["trackId"] : "";
        TrackRecord tr;
        if (tid.empty() || !library_.find_track_by_id(tid, tr)) {
            send_json(s, {{"ok", false}, {"files", json::array()}}, 404);
        } else {
            fs::path base = hifi_fs_path(tr.filePath).parent_path();
            json files = json::array();
            auto is_allowed = [](const std::string& ext) {
                return ext == ".pdf" || ext == ".jpg" || ext == ".jpeg" || ext == ".png" ||
                       ext == ".webp" || ext == ".txt" || ext == ".log" || ext == ".nfo";
            };
            auto scan_dir = [&](const fs::path& dir, const std::string& prefix) {
                std::error_code ec;
                if (!fs::exists(dir, ec) || !fs::is_directory(dir, ec)) return;
                for (const auto& entry : fs::directory_iterator(dir, ec)) {
                    if (files.size() >= 40) break;
                    if (!entry.is_regular_file(ec)) continue;
                    std::string name = hifi_path_to_utf8(entry.path().filename());
                    std::string ext = hifi_path_to_utf8(entry.path().extension());
                    std::transform(ext.begin(), ext.end(), ext.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
                    if (!is_allowed(ext)) continue;
                    std::string rel = prefix.empty() ? name : (prefix + "/" + name);
                    std::string kind = (ext == ".pdf") ? "pdf" : ((ext == ".txt" || ext == ".log" || ext == ".nfo") ? "text" : "image");
                    files.push_back({
                        {"name", name},
                        {"rel", rel},
                        {"kind", kind},
                        {"size", static_cast<int64_t>(entry.file_size(ec))}
                    });
                }
            };
            scan_dir(base, "");
            std::error_code ec2;
            if (fs::exists(base, ec2) && fs::is_directory(base, ec2)) {
                for (const auto& sub : fs::directory_iterator(base, ec2)) {
                    if (files.size() >= 40) break;
                    if (!sub.is_directory(ec2)) continue;
                    std::string sn = hifi_path_to_utf8(sub.path().filename());
                    std::string sl = sn;
                    std::transform(sl.begin(), sl.end(), sl.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
                    if (sl.find("scan") != std::string::npos || sl.find("booklet") != std::string::npos ||
                        sl.find("artwork") != std::string::npos || sl.find("cover") != std::string::npos ||
                        sl.find("note") != std::string::npos) {
                        scan_dir(sub.path(), sn);
                    }
                }
            }
            send_json(s, {{"ok", true}, {"folder", hifi_path_to_utf8(base)}, {"files", files}});
        }
    } else if (method == "GET" && path == "/api/album/booklet-file") {
        std::string tid = qparams.count("trackId") ? qparams["trackId"] : "";
        std::string rel = qparams.count("rel") ? qparams["rel"] : "";
        TrackRecord tr;
        bool bad_rel = rel.empty() || rel.find("..") != std::string::npos ||
                       rel.find(':') != std::string::npos ||
                       rel.front() == '/' || rel.front() == '\\' ||
                       rel.find('\0') != std::string::npos;
        if (bad_rel || tid.empty() || !library_.find_track_by_id(tid, tr)) {
            send_http(s, 403, "text/plain", "Forbidden", 9);
        } else {
            std::error_code ec;
            fs::path base_canon = fs::weakly_canonical(hifi_fs_path(tr.filePath).parent_path(), ec);
            fs::path target_canon = fs::weakly_canonical(base_canon / hifi_fs_path(rel), ec);
            std::string b_str = hifi_path_to_utf8(base_canon);
            std::string t_str = hifi_path_to_utf8(target_canon);
            if (!b_str.empty() && b_str.back() != '/' && b_str.back() != '\\') {
                b_str += static_cast<char>(fs::path::preferred_separator);
            }
            if (ec || b_str.empty() || t_str.rfind(b_str, 0) != 0 || !fs::is_regular_file(target_canon, ec)) {
                send_http(s, 403, "text/plain", "Forbidden", 9);
            } else {
                std::string ext = hifi_path_to_utf8(target_canon.extension());
                std::transform(ext.begin(), ext.end(), ext.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
                std::string mime;
                if (ext == ".pdf") mime = "application/pdf";
                else if (ext == ".jpg" || ext == ".jpeg") mime = "image/jpeg";
                else if (ext == ".png") mime = "image/png";
                else if (ext == ".webp") mime = "image/webp";
                else if (ext == ".txt" || ext == ".log" || ext == ".nfo") mime = "text/plain; charset=utf-8";
                if (mime.empty()) {
                    send_http(s, 403, "text/plain", "Unsupported file type", 21);
                } else {
                    std::ifstream bf(target_canon, std::ios::binary);
                    if (!bf.is_open()) {
                        send_http(s, 404, "text/plain", "Not Found", 9);
                    } else {
                        std::string bytes((std::istreambuf_iterator<char>(bf)), std::istreambuf_iterator<char>());
                        send_http(s, 200, mime, bytes.data(), bytes.size(), "Cache-Control: private, max-age=300\r\n");
                    }
                }
            }
        }
    } else if (method == "POST" && path == "/api/queue/add") {
        TrackRecord tr;
        if (library_.find_track_by_id(parse_body().value("trackId", ""), tr)) {
            std::lock_guard<std::mutex> lk(state_mutex_);
            up_next_queue_.push_back(tr);
            staged_gapless_id_.clear();
            engine_.clear_next_gapless();
        }
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/queue/remove") {
        json p = parse_body();
        std::string sec = p.value("section", "upNext");
        int idx = p.value("index", -1);
        bool ok = false;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (sec == "upNext" && idx >= 0 && idx < static_cast<int>(up_next_queue_.size())) {
                up_next_queue_.erase(up_next_queue_.begin() + idx);
                staged_gapless_id_.clear();
                engine_.clear_next_gapless();
                ok = true;
            } else if (sec == "context" && idx >= 0 && idx < static_cast<int>(queue_.size()) && idx != queue_index_) {
                queue_.erase(queue_.begin() + idx);
                if (idx < queue_index_) queue_index_ -= 1;
                staged_gapless_id_.clear();
                engine_.clear_next_gapless();
                ok = true;
            }
        }
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/queue/move") {
        json p = parse_body();
        std::string sec = p.value("section", "upNext");
        int from = p.value("from", -1);
        int to   = p.value("to", -1);
        bool ok = false;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (sec == "upNext" && from >= 0 && to >= 0 &&
                from < static_cast<int>(up_next_queue_.size()) && to < static_cast<int>(up_next_queue_.size()) && from != to) {
                TrackRecord item = std::move(up_next_queue_[from]);
                up_next_queue_.erase(up_next_queue_.begin() + from);
                up_next_queue_.insert(up_next_queue_.begin() + to, std::move(item));
                staged_gapless_id_.clear();
                engine_.clear_next_gapless();
                ok = true;
            } else if (sec == "context" && from > queue_index_ && to > queue_index_ &&
                       from < static_cast<int>(queue_.size()) && to < static_cast<int>(queue_.size()) && from != to) {
                TrackRecord item = std::move(queue_[from]);
                queue_.erase(queue_.begin() + from);
                queue_.insert(queue_.begin() + to, std::move(item));
                staged_gapless_id_.clear();
                engine_.clear_next_gapless();
                ok = true;
            }
        }
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/queue/clear-upnext") {
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            up_next_queue_.clear();
            staged_gapless_id_.clear();
            engine_.clear_next_gapless();
        }
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/queue/jump") {
        json p = parse_body();
        std::string sec = p.value("section", "context");
        int idx = p.value("index", -1);
        TrackRecord tr; bool ok = false;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (sec == "upNext" && idx >= 0 && idx < static_cast<int>(up_next_queue_.size())) {
                tr = up_next_queue_[idx];
                up_next_queue_.erase(up_next_queue_.begin() + idx);
                int insert_pos = std::clamp(queue_index_ + 1, 0, static_cast<int>(queue_.size()));
                queue_.insert(queue_.begin() + insert_pos, tr);
                queue_index_ = insert_pos;
                ok = true;
            } else if (sec != "upNext" && idx >= 0 && idx < static_cast<int>(queue_.size())) {
                queue_index_ = idx;
                tr = queue_[idx];
                ok = true;
            }
        }
        if (ok) play_local_track(tr, 0);
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/favorite") {
        bool added = library_.toggle_favorite(parse_body().value("trackId", ""));
        send_json(s, {{"added", added}, {"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/playlist/create") {
        json p = parse_body();
        auto pl = library_.create_playlist(p.value("name", "Playlist"), p.value("trackId", ""));
        send_json(s, {{"id", pl.id}, {"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/playlist/add") {
        json p = parse_body();
        library_.add_track_to_playlist(p.value("playlistId", ""), p.value("trackId", ""));
        send_json(s, {{"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/playlist/delete") {
        library_.delete_playlist(parse_body().value("playlistId", ""));
        send_json(s, {{"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/pick-folder") {
        std::string folder = hooks_.on_pick_folder ? hooks_.on_pick_folder() : "";
        bool added = false;
        if (!folder.empty()) {
            added = library_.add_folder(folder);
            std::thread([this]() {
                { std::lock_guard<std::mutex> lk(state_mutex_); is_scanning_ = true; scan_progress_ = "Escaneando carpeta..."; }
                library_.scan_all_folders([this](int d, int t) {
                    std::lock_guard<std::mutex> lk(state_mutex_);
                    scan_progress_ = "Escaneando " + std::to_string(d) + " / " + std::to_string(t);
                });
                { std::lock_guard<std::mutex> lk(state_mutex_); is_scanning_ = false; scan_progress_.clear(); }
                library_version_.fetch_add(1, std::memory_order_release);
            }).detach();
        }
        send_json(s, {{"folder", folder}, {"added", added}, {"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/pick-file") {
        std::string fp = hooks_.on_pick_file ? hooks_.on_pick_file() : "";
        if (!fp.empty()) {
            auto parsed = library_.parse_file_tracks(fp);
            if (!parsed.empty()) {
                std::vector<std::string> qids;
                qids.reserve(parsed.size());
                for (const auto& t : parsed) {
                    library_.upsert_track(t);
                    qids.push_back(t.id);
                }
                library_version_.fetch_add(1, std::memory_order_release);
                play_track_by_id(parsed[0].id, qids);
                send_json(s, {{"ok", true}, {"track", parsed[0].to_json()}});
            } else send_json(s, {{"ok", false}});
        } else send_json(s, {{"ok", false}});
    } else if (method == "POST" && path == "/api/folders/remove") {
        library_.remove_folder(parse_body().value("path", ""));
        std::thread([this]() {
            library_.scan_all_folders();
            library_version_.fetch_add(1, std::memory_order_release);
        }).detach();
        send_json(s, {{"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/rescan") {
        std::thread([this]() {
            { std::lock_guard<std::mutex> lk(state_mutex_); is_scanning_ = true; scan_progress_ = "Reescaneando..."; }
            library_.scan_all_folders([this](int d, int t) {
                std::lock_guard<std::mutex> lk(state_mutex_);
                scan_progress_ = "Escaneando " + std::to_string(d) + " / " + std::to_string(t);
            });
            { std::lock_guard<std::mutex> lk(state_mutex_); is_scanning_ = false; scan_progress_.clear(); }
            library_version_.fetch_add(1, std::memory_order_release);
        }).detach();
        send_json(s, {{"ok", true}});
    } else if (method == "GET" && path == "/api/lyrics/search") {
        send_json(s, search_lrclib(qparams["title"], qparams["artist"]));
    } else if (method == "POST" && path == "/api/lyrics/select") {
        json p = parse_body();
        std::string sy = p.value("syncedLyrics", "");
        std::string pl = p.value("plainLyrics", "");
        std::vector<LyricLineItem> lines; bool synced = false;
        if (!sy.empty() && parse_lrc(sy, lines)) synced = true;
        else if (!pl.empty()) {
            std::istringstream iss(pl); std::string ln; int64_t idx = 0;
            while (std::getline(iss, ln)) { if (!ln.empty()) lines.push_back({idx++, ln}); }
        }
        std::string key;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            lyrics_lines_ = lines;
            lyrics_synced_ = synced;
            lyrics_source_ = "LRCLIB";
            key = lyrics_cache_key_;
        }
        if (!key.empty()) {
            fs::path cdir = hifi_fs_path(library_.data_dir()) / "lyrics_cache";
            std::error_code ec; fs::create_directories(cdir, ec);
            std::ofstream of(cdir / hifi_fs_path(safe_cache_filename(key) + ".json"));
            if (of.is_open()) of << json({{"v", 3}, {"syncedLyrics", sy}, {"plainLyrics", pl}, {"source", "LRCLIB"}}).dump();
        }
        send_json(s, {{"ok", true}});
    } else if (method == "GET" && path == "/api/repos/archive") {
        send_json(s, search_archive_lossless(qparams["q"]));
    } else if (method == "GET" && path == "/api/repos/custom") {
        send_json(s, fetch_custom_repo(qparams["url"]));
    } else if (method == "POST" && path == "/api/repos/add") {
        json p = parse_body();
        library_.add_repo(p.value("name", ""), p.value("url", ""));
        send_json(s, {{"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/repos/subsonic") {
        json p = parse_body();
        send_json(s, fetch_subsonic_repo(p.value("url", ""), p.value("username", ""), p.value("password", ""), p.value("query", "")));
    } else if (method == "POST" && path == "/api/repos/webdav") {
        json p = parse_body();
        send_json(s, fetch_webdav_repo(p.value("url", ""), p.value("username", ""), p.value("password", "")));
    } else if (method == "POST" && path == "/api/repos/download") {
        json p = parse_body();
        std::string out_path;
        std::string auth = p.value("authHeader", "");
        std::string peer_dev = p.value("peerDeviceId", "");
        if (auth.empty() && !peer_dev.empty()) {
            auth = peer_auth_header(peer_dev);
            while (!auth.empty() && (auth.back() == '\r' || auth.back() == '\n')) auth.pop_back();
        }
        bool ok = download_repo_track(p.value("downloadUrl", ""), p.value("fileName", ""), out_path, auth);
        send_json(s, {{"ok", ok}, {"path", out_path}});
    } else if (method == "POST" && path == "/api/connect/select") {
        std::string dev_id = parse_body().value("deviceId", "");
        if (dev_id.empty()) {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            controlling_remote_ = false;
            remote_snapshot_ = nullptr;
            remote_art_bytes_.clear();
            send_json(s, {{"ok", true}});
        } else {
            bool found = false;
            SavedPeerEntry fallback_sp{};
            bool has_saved = false;
            {
                std::lock_guard<std::mutex> ck(connect_mutex_);
                auto it = peers_.find(dev_id);
                if (it != peers_.end()) {
                    active_remote_ = it->second;
                    controlling_remote_ = true;
                    last_remote_art_key_.clear();
                    found = true;
                } else {
                    auto sit = saved_peers_.find(dev_id);
                    if (sit != saved_peers_.end()) {
                        fallback_sp = sit->second;
                        has_saved = true;
                    }
                }
            }
            if (!found && has_saved && !fallback_sp.ip.empty()) {
                std::vector<uint8_t> resp; int stc = 0;
                std::string url = "http://" + fallback_sp.ip + ":" + std::to_string(fallback_sp.port) + "/api/state";
                if (winhttp_request("GET", url, "", "", resp, stc, 2500, peer_auth_header(fallback_sp.deviceId)) && stc == 200) {
                    try {
                        json snap = json::parse(resp.begin(), resp.end());
                        ConnectPeerInfo p;
                        p.deviceId   = fallback_sp.deviceId;
                        p.deviceName = snap.value("deviceName", fallback_sp.deviceName);
                        p.platform   = snap.value("platform", fallback_sp.platform);
                        p.ip         = fallback_sp.ip;
                        p.port       = fallback_sp.port;
                        p.dacName    = snap.value("dacName", fallback_sp.dacName);
                        p.isPlaying  = snap.value("isPlaying", false);
                        p.trackTitle = snap.value("title", "");
                        p.lastSeenMs = now_ms() + 120000;
                        std::lock_guard<std::mutex> ck(connect_mutex_);
                        peers_[p.deviceId] = p;
                        active_remote_ = p;
                        controlling_remote_ = true;
                        remote_snapshot_ = snap;
                        last_remote_art_key_.clear();
                        found = true;
                    } catch (...) {}
                }
            }
            if (found) {
                poll_remote_peer();
                bool req_pair = false;
                ConnectPeerInfo connected_peer{};
                {
                    std::lock_guard<std::mutex> ck(connect_mutex_);
                    if (remote_snapshot_.is_object() && remote_snapshot_.value("requiresPairing", false)) {
                        req_pair = true;
                        controlling_remote_ = false;
                    } else if (controlling_remote_) {
                        connected_peer = active_remote_;
                        saved_peers_[connected_peer.deviceId] = SavedPeerEntry{
                            connected_peer.deviceId, connected_peer.deviceName,
                            connected_peer.platform, connected_peer.ip,
                            connected_peer.port, connected_peer.dacName
                        };
                    }
                }
                if (!req_pair) save_integrations_config();
                send_json(s, {{"ok", !req_pair}, {"requiresPairing", req_pair}, {"deviceId", dev_id}});
            } else {
                send_json(s, {{"ok", false}, {"error", "Dispositivo sin conexión en la red"}});
            }
        }
    } else if (method == "POST" && path == "/api/connect/pair-peer") {
        json p = parse_body();
        std::string dev_id = p.value("deviceId", "");
        std::string pin = p.value("pin", "");
        ConnectPeerInfo peer;
        bool found = false;
        {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            auto it = peers_.find(dev_id);
            if (it != peers_.end()) { peer = it->second; found = true; }
        }
        if (!found) { send_json(s, {{"ok", false}, {"error", "Dispositivo no encontrado"}}); }
        else {
            std::string return_tok;
            {
                std::lock_guard<std::mutex> ck(connect_mutex_);
                auto tit = trusted_incoming_.find(peer.deviceId);
                if (tit != trusted_incoming_.end() && !tit->second.token.empty()) {
                    return_tok = tit->second.token;
                } else {
                    return_tok = random_hex_token();
                    trusted_incoming_[peer.deviceId] = TrustedDeviceEntry{peer.deviceId, peer.deviceName, return_tok};
                }
            }
            json req_body = {
                {"deviceId", local_device_id_},
                {"deviceName", local_device_name_},
                {"platform", "WINDOWS"},
                {"port", kHttpPort},
                {"returnToken", return_tok},
                {"pin", pin}
            };
            std::vector<uint8_t> resp; int stc = 0;
            std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port) + "/api/connect/pair";
            if (winhttp_request("POST", url, req_body.dump(), "application/json; charset=utf-8", resp, stc, 3500) && stc == 200) {
                try {
                    json rj = json::parse(resp.begin(), resp.end());
                    std::string tok = rj.value("token", "");
                    std::string real_id = rj.value("deviceId", peer.deviceId);
                    if (real_id.empty()) real_id = peer.deviceId;
                    if (!tok.empty()) {
                        {
                            std::lock_guard<std::mutex> ck(connect_mutex_);
                            saved_peer_tokens_[peer.deviceId] = tok;
                            saved_peer_tokens_[real_id] = tok;
                            trusted_incoming_[real_id] = TrustedDeviceEntry{real_id, peer.deviceName, return_tok};
                            saved_peers_[real_id] = SavedPeerEntry{
                                real_id, peer.deviceName, peer.platform, peer.ip, peer.port, peer.dacName
                            };
                            peer.deviceId = real_id;
                            active_remote_ = peer;
                            controlling_remote_ = true;
                            last_remote_art_key_.clear();
                        }
                        save_integrations_config();
                        poll_remote_peer();
                        send_json(s, {{"ok", true}});
                    } else send_json(s, {{"ok", false}, {"error", "Token vacío"}});
                } catch (...) { send_json(s, {{"ok", false}, {"error", "Respuesta inválida"}}); }
            } else {
                send_json(s, {{"ok", false}, {"error", stc == 403 ? "PIN incorrecto" : "No se pudo emparejar"}});
            }
        }
    } else if (method == "POST" && path == "/api/connect/pin") {
        json p = parse_body();
        std::string new_pin = p.value("pin", "");
        if (new_pin.empty()) {
            std::mt19937 rng(static_cast<uint32_t>(now_ms() ^ hifi_get_pid()));
            new_pin = std::to_string(100000 + (rng() % 900000));
        }
        {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            connect_pin_ = new_pin;
        }
        save_integrations_config();
        send_json(s, {{"ok", true}, {"connectPin", new_pin}});
    } else if (method == "POST" && path == "/api/connect/revoke") {
        std::string dev_id = parse_body().value("deviceId", "");
        {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            trusted_incoming_.erase(dev_id);
        }
        save_integrations_config();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/connect/save-peer") {
        std::string dev_id = parse_body().value("deviceId", "");
        bool saved = false;
        {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            auto it = peers_.find(dev_id);
            if (it != peers_.end()) {
                const auto& p = it->second;
                saved_peers_[p.deviceId] = SavedPeerEntry{p.deviceId, p.deviceName, p.platform, p.ip, p.port, p.dacName};
                saved = true;
            } else if (controlling_remote_ && active_remote_.deviceId == dev_id) {
                const auto& p = active_remote_;
                saved_peers_[p.deviceId] = SavedPeerEntry{p.deviceId, p.deviceName, p.platform, p.ip, p.port, p.dacName};
                saved = true;
            }
        }
        if (saved) save_integrations_config();
        send_json(s, {{"ok", saved}});
    } else if (method == "POST" && path == "/api/connect/forget-peer") {
        std::string dev_id = parse_body().value("deviceId", "");
        {
            std::lock_guard<std::mutex> ck(connect_mutex_);
            saved_peers_.erase(dev_id);
            saved_peer_tokens_.erase(dev_id);
            trusted_incoming_.erase(dev_id);
            if (controlling_remote_ && active_remote_.deviceId == dev_id) {
                controlling_remote_ = false;
                remote_snapshot_ = nullptr;
                remote_art_bytes_.clear();
            }
        }
        save_integrations_config();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/connect/manual") {
        std::string ip = parse_body().value("ip", "");
        std::vector<uint8_t> resp; int status = 0;
        bool ok = false;
        bool req_pair = false;
        std::string out_id, out_name;
        if (!ip.empty() && winhttp_request("GET", "http://" + ip + ":" + std::to_string(kHttpPort) + "/api/state", "", "", resp, status, 2500) && status == 200) {
            try {
                json snap = json::parse(resp.begin(), resp.end());
                ConnectPeerInfo p;
                p.deviceId   = snap.value("deviceId", ip);
                p.deviceName = snap.value("deviceName", "Android");
                p.platform   = snap.value("platform", "ANDROID");
                p.ip         = ip;
                p.port       = kHttpPort;
                p.dacName    = snap.value("dacName", "");
                p.isPlaying  = snap.value("isPlaying", false);
                p.trackTitle = snap.value("title", "");
                p.lastSeenMs = now_ms() + 120000;
                out_id = p.deviceId;
                out_name = p.deviceName;

                bool need_pair = snap.value("requiresPairing", false);
                std::string auth_hdr = peer_auth_header(p.deviceId);
                if (need_pair && !auth_hdr.empty()) {
                    // Reintentar con el token guardado si ya existía
                    resp.clear(); status = 0;
                    if (winhttp_request("GET", "http://" + ip + ":" + std::to_string(kHttpPort) + "/api/state", "", "", resp, status, 2500, auth_hdr) && status == 200) {
                        snap = json::parse(resp.begin(), resp.end());
                        need_pair = snap.value("requiresPairing", false);
                    }
                }
                {
                    std::lock_guard<std::mutex> ck(connect_mutex_);
                    peers_[p.deviceId] = p;
                    if (!need_pair) {
                        active_remote_ = p;
                        controlling_remote_ = true;
                        remote_snapshot_ = snap;
                        last_remote_art_key_.clear();
                        saved_peers_[p.deviceId] = SavedPeerEntry{p.deviceId, p.deviceName, p.platform, p.ip, p.port, p.dacName};
                    } else {
                        req_pair = true;
                    }
                }
                if (!need_pair) save_integrations_config();
                ok = !req_pair;
            } catch (...) {}
        }
        send_json(s, {{"ok", ok}, {"requiresPairing", req_pair}, {"deviceId", out_id}, {"deviceName", out_name}});
    } else if (method == "GET" && path == "/api/connect/remote-library") {
        ConnectPeerInfo peer;
        const std::string req_pid = qparams.count("peerId") ? qparams["peerId"] : "";
        bool active = resolve_connect_peer(req_pid, peer);
        int limit = 400;
        if (qparams.count("limit")) {
            try { limit = std::clamp(std::stoi(qparams["limit"]), 1, 1000); } catch (...) { limit = 400; }
        }
        if (!active) { send_json(s, json::array()); }
        else {
            std::vector<uint8_t> resp; int status = 0;
            std::string url = "http://" + peer.ip + ":" + std::to_string(peer.port) +
                              "/api/library?q=" + url_encode(qparams["q"]) + "&limit=" + std::to_string(limit);
            if (winhttp_request("GET", url, "", "", resp, status, 4500, peer_auth_header(peer.deviceId)) && status == 200) {
                send_http(s, 200, "application/json; charset=utf-8", resp.data(), resp.size());
            } else send_json(s, json::array());
        }
    } else if (method == "POST" && path == "/api/connect/remote-play") {
        ConnectPeerInfo peer; bool active = false;
        { std::lock_guard<std::mutex> ck(connect_mutex_); active = controlling_remote_; peer = active_remote_; }
        bool ok = active && send_remote_command(peer, "playTrack", {{"trackId", parse_body().value("trackId", "")}});
        if (ok) { hifi_sleep_ms(200); poll_remote_peer(); }
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/connect/remote-queue") {
        ConnectPeerInfo peer; bool active = false;
        { std::lock_guard<std::mutex> ck(connect_mutex_); active = controlling_remote_; peer = active_remote_; }
        bool ok = active && send_remote_command(peer, "addToQueue", {{"trackId", parse_body().value("trackId", "")}});
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/connect/remote-jump") {
        ConnectPeerInfo peer; bool active = false;
        { std::lock_guard<std::mutex> ck(connect_mutex_); active = controlling_remote_; peer = active_remote_; }
        bool ok = active && send_remote_command(peer, "jumpQueue", {{"index", parse_body().value("index", 0)}});
        if (ok) { hifi_sleep_ms(200); poll_remote_peer(); }
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/connect/handoff") {
        std::string dir = parse_body().value("direction", "pull");
        std::string msg;
        bool ok = (dir == "push") ? handoff_push_to_peer(msg) : handoff_pull_from_peer(msg);
        send_json(s, {{"ok", ok}, {"message", msg}});
    } else if (method == "POST" && path == "/api/connect/sync-now") {
        int merged = 0;
        bool ok = sync_collections_with_peer(merged);
        if (merged > 0) library_version_.fetch_add(1, std::memory_order_release);
        send_json(s, {{"ok", ok}, {"merged", merged}, {"collections", library_.get_collections_json()}});
    } else if (method == "POST" && path == "/api/connect/play-remote-locally") {
        json p = parse_body();
        ConnectPeerInfo peer;
        bool active = resolve_connect_peer(p.value("peerId", ""), peer);
        if (!active) {
            send_json(s, {{"ok", false}, {"error", "Dispositivo no disponible"}});
        } else {
            bool ok = play_from_remote_stream(
                peer, p.value("trackId", ""), p.value("title", ""),
                p.value("artist", ""), p.value("album", ""), 0,
                p.value("extension", ""));
            send_json(s, {{"ok", ok}, {"error", ok ? "" : "No se pudo transmitir la pista desde " + peer.deviceName}});
        }
    } else if (method == "POST" && path == "/api/connect/download-remote") {
        json p = parse_body();
        ConnectPeerInfo peer;
        bool active = resolve_connect_peer(p.value("peerId", ""), peer);
        if (!active) {
            send_json(s, {{"ok", false}, {"error", "Dispositivo no disponible"}});
        } else {
            std::string out_path;
            TrackRecord out_track;
            bool ok = download_remote_track(
                peer,
                p.value("trackId", ""),
                p.value("title", ""),
                p.value("artist", ""),
                p.value("extension", ""),
                p.value("fileName", ""),
                out_path,
                out_track);
            if (ok) {
                send_json(s, {{"ok", true}, {"path", out_path}, {"fileName", out_track.fileName}, {"track", out_track.to_json()}});
            } else {
                send_json(s, {{"ok", false}, {"error", "No se pudo descargar desde " + peer.deviceName}});
            }
        }
    } else if (method == "GET" && path == "/api/radio/stations") {
        int limit = 80;
        if (qparams.count("limit")) {
            try { limit = std::clamp(std::stoi(qparams["limit"]), 1, 200); } catch (...) { limit = 80; }
        }
        send_json(s, fetch_radio_stations(qparams["country"], qparams["tag"], qparams["q"], limit));
    } else if (method == "GET" && path == "/api/radio/favorites") {
        send_json(s, build_radio_favorites_json());
    } else if (method == "POST" && path == "/api/radio/favorite/toggle") {
        json p = parse_body();
        std::string url = p.value("url", "");
        std::string uuid = p.value("uuid", "");
        bool added = false;
        if (!url.empty()) {
            std::lock_guard<std::mutex> rk(radio_mutex_);
            auto it = std::find_if(radio_favorites_.begin(), radio_favorites_.end(), [&](const RadioStationEntry& e) {
                return (!uuid.empty() && e.uuid == uuid) || e.url == url;
            });
            if (it != radio_favorites_.end()) {
                radio_favorites_.erase(it);
                added = false;
            } else {
                RadioStationEntry rs;
                rs.uuid     = uuid.empty() ? ("fav_" + fnv1a_cache_hex(url)) : uuid;
                rs.name     = p.value("name", "Radio");
                rs.url      = url;
                rs.favicon  = p.value("favicon", "");
                rs.country  = p.value("country", "");
                rs.tags     = p.value("tags", "");
                rs.codec    = p.value("codec", "");
                rs.bitrate  = p.value("bitrate", 0);
                rs.isCustom = p.value("isCustom", false);
                radio_favorites_.push_back(std::move(rs));
                added = true;
            }
        }
        save_integrations_config();
        send_json(s, {{"ok", true}, {"isFavorite", added}, {"favorites", build_radio_favorites_json()}});
    } else if (method == "POST" && path == "/api/radio/custom") {
        json p = parse_body();
        std::string name = p.value("name", "");
        std::string url  = p.value("url", "");
        if (url.rfind("http://", 0) != 0 && url.rfind("https://", 0) != 0) {
            send_json(s, {{"ok", false}, {"error", "La URL debe empezar con http:// o https://"}});
        } else {
            if (name.empty()) name = url;
            {
                std::lock_guard<std::mutex> rk(radio_mutex_);
                RadioStationEntry rs;
                rs.uuid     = "custom_" + fnv1a_cache_hex(url);
                rs.name     = name;
                rs.url      = url;
                rs.country  = p.value("country", "Custom");
                rs.tags     = p.value("tags", "online");
                rs.isCustom = true;
                radio_favorites_.erase(
                    std::remove_if(radio_favorites_.begin(), radio_favorites_.end(),
                                   [&](const RadioStationEntry& e) { return e.url == url; }),
                    radio_favorites_.end());
                radio_favorites_.push_back(std::move(rs));
            }
            save_integrations_config();
            send_json(s, {{"ok", true}, {"favorites", build_radio_favorites_json()}});
        }
    } else if (method == "POST" && path == "/api/radio/play") {
        json p = parse_body();
        RadioStationEntry rs;
        rs.uuid    = p.value("uuid", "");
        rs.name    = p.value("name", "Radio en vivo");
        rs.url     = p.value("url", "");
        rs.favicon = p.value("favicon", "");
        rs.country = p.value("country", "");
        rs.tags    = p.value("tags", "");
        rs.codec   = p.value("codec", "");
        rs.bitrate = p.value("bitrate", 0);
        if (rs.uuid.empty()) rs.uuid = fnv1a_cache_hex(rs.url);
        std::string resolved_url, err;
        bool ok = play_radio_station(rs, resolved_url, err);
        send_json(s, {{"ok", ok}, {"error", err}, {"streamUrl", resolved_url}, {"allowBrowserFallback", !ok && !resolved_url.empty()}});
    } else if (method == "GET" && path == "/api/autoeq/search") {
        auto http_get = [](const std::string& url, std::string& body_out) -> bool {
            std::vector<uint8_t> r; int sc = 0;
            if (!AppBackend::winhttp_request("GET", url, "", "", r, sc, 7000) || sc != 200) return false;
            body_out.assign(r.begin(), r.end());
            return true;
        };
        send_json(s, autoeq_db_.search(qparams["q"], http_get, 30));
    } else if (method == "POST" && path == "/api/autoeq/apply") {
        json p = parse_body();
        std::string txt = (p.contains("txt") && p["txt"].is_string()) ? p["txt"].get<std::string>() : "";
        std::string name = p.value("name", "AutoEQ Profile");
        AutoEqProfile prof{};
        bool ok = false;
        if (!txt.empty()) {
            ok = AutoEqDatabase::parse_parametric_eq_txt(txt, prof.preampDb, prof.bands);
            prof.name = name;
        } else {
            auto http_get = [](const std::string& url, std::string& body_out) -> bool {
                std::vector<uint8_t> r; int sc = 0;
                if (!AppBackend::winhttp_request("GET", url, "", "", r, sc, 7000) || sc != 200) return false;
                body_out.assign(r.begin(), r.end());
                return true;
            };
            ok = autoeq_db_.resolve_profile(p.value("id", ""), p.value("rawUrl", ""), http_get, prof);
            if (!prof.name.empty()) name = prof.name;
        }
        if (ok) {
            {
                std::lock_guard<std::mutex> lk(state_mutex_);
                eq_enabled_   = true;
                eq_preamp_db_ = prof.preampDb;
                eq_preset_    = "AutoEQ: " + name;
                eq_bands_     = prof.bands;
                engine_.set_eq_config(eq_enabled_, eq_preamp_db_, eq_bands_);
            }
            save_integrations_config();
        }
        send_json(s, {{"ok", ok}, {"bootstrap", build_bootstrap_json()}});
    } else if (method == "POST" && path == "/api/audio-prefs") {
        json p = parse_body();
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (p.contains("gapless") && p["gapless"].is_boolean()) {
                gapless_enabled_ = p["gapless"].get<bool>();
                engine_.set_gapless_enabled(gapless_enabled_);
            }
            if (p.contains("dsdPcmForced") && p["dsdPcmForced"].is_boolean()) {
                dsd_pcm_forced_ = p["dsdPcmForced"].get<bool>();
                engine_.set_dsd_pcm_forced(dsd_pcm_forced_);
            }
            if (p.contains("replayGainMode") && p["replayGainMode"].is_string()) {
                replay_gain_mode_ = p["replayGainMode"].get<std::string>();
                if (has_current_track_) apply_replay_gain_for_track(current_track_);
            }
            if (p.contains("crossfeedMode") && p["crossfeedMode"].is_string()) {
                crossfeed_mode_ = p["crossfeedMode"].get<std::string>();
                engine_.set_crossfeed_mode(crossfeed_mode_);
            }
            if (p.contains("resampleMode") && p["resampleMode"].is_string()) {
                resample_mode_ = p["resampleMode"].get<std::string>();
                engine_.set_resample_mode(resample_mode_);
            }
            if (p.contains("pcmToDsdMode") && p["pcmToDsdMode"].is_string()) {
                pcm_to_dsd_mode_ = p["pcmToDsdMode"].get<std::string>();
                engine_.set_pcm_to_dsd_mode(pcm_to_dsd_mode_);
            }
        }
        save_integrations_config();
        send_json(s, {{"ok", true}, {"gapless", gapless_enabled_}, {"dsdPcmForced", dsd_pcm_forced_}, {"replayGainMode", replay_gain_mode_}, {"crossfeedMode", crossfeed_mode_}, {"resampleMode", resample_mode_}, {"pcmToDsdMode", pcm_to_dsd_mode_}});
    } else if (method == "GET" && path == "/api/folder-art") {
        std::string folder = qparams.count("folder") ? qparams["folder"] : "";
        std::string img_path;
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            auto it = folder_images_.find(folder);
            if (it != folder_images_.end()) img_path = it->second;
        }
        if (!img_path.empty()) {
            std::ifstream f(hifi_fs_path(img_path), std::ios::binary);
            if (f.is_open()) {
                std::string bytes((std::istreambuf_iterator<char>(f)), std::istreambuf_iterator<char>());
                std::string lo = img_path;
                for (char& c : lo) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
                std::string mime = lo.ends_with(".png") ? "image/png" : (lo.ends_with(".webp") ? "image/webp" : "image/jpeg");
                send_http(s, 200, mime, bytes.data(), bytes.size(), "Cache-Control: no-cache\r\n");
            } else {
                send_http(s, 404, "text/plain", "Not Found", 9);
            }
        } else {
            send_http(s, 404, "text/plain", "Not Found", 9);
        }
    } else if (method == "POST" && path == "/api/folder-art") {
        json p = parse_body();
        std::string folder = p.value("folder", "");
        bool clear = p.value("clear", false);
        bool ok = false;
        if (!folder.empty()) {
            if (clear) {
                std::lock_guard<std::mutex> lk(state_mutex_);
                folder_images_.erase(folder);
                ok = true;
            } else if (hooks_.on_pick_file) {
                std::string picked = hooks_.on_pick_file();
                if (!picked.empty()) {
                    std::lock_guard<std::mutex> lk(state_mutex_);
                    folder_images_[folder] = picked;
                    ok = true;
                }
            }
            if (ok) save_integrations_config();
        }
        send_json(s, {{"ok", ok}, {"folderImages", folder_images_}});
    } else if (method == "POST" && path == "/api/cue-track") {
        bool ok = select_cue_track(parse_body().value("index", 0));
        send_json(s, {{"ok", ok}});
    } else if (method == "POST" && path == "/api/integrations/discord") {
        json p = parse_body();
        discord_rpc_.set_config(p.value("clientId", ""), p.value("enabled", false));
        save_integrations_config();
        update_discord_presence_now();
        send_json(s, {{"ok", true}, {"connected", discord_rpc_.is_connected()}});
    } else if (method == "POST" && path == "/api/integrations/lastfm-auth") {
        json p = parse_body();
        std::string err;
        bool ok = lastfm_.authenticate(
            p.value("apiKey", ""), p.value("apiSecret", ""),
            p.value("username", ""), p.value("password", ""),
            [](const std::string& url, const std::string& form, std::string& resp_str) {
                std::vector<uint8_t> r; int sc = 0;
                bool ok2 = AppBackend::winhttp_request("POST", url, form, "application/x-www-form-urlencoded", r, sc, 6000);
                resp_str.assign(r.begin(), r.end());
                return ok2 && sc == 200;
            }, err);
        if (ok) save_integrations_config();
        send_json(s, {{"ok", ok}, {"error", err}, {"lastfm", lastfm_.status_json()}});
    } else if (method == "GET" && path == "/api/logs") {
        send_json(s, {{"ok", true}, {"logFile", hifi::log::log_file_path()}, {"logs", LibraryManager::sanitize_utf8(hifi::log::dump_recent_logs())}});
    } else if (method == "GET" && path == "/api/update/status") {
        send_json(s, build_update_status_json());
    } else if (method == "POST" && path == "/api/update/check") {
        start_update_check();
        send_json(s, build_update_status_json());
    } else if (method == "POST" && path == "/api/update/install") {
        start_update_install();
        send_json(s, build_update_status_json());
    } else if (method == "POST" && path == "/api/integrations/lastfm-config") {
        json p = parse_body();
        lastfm_.configure(p.value("enabled", false), "", "", "", "");
        save_integrations_config();
        send_json(s, {{"ok", true}, {"lastfm", lastfm_.status_json()}});
    }
    // ── Controles de ventana nativa Win32 ──────────────────────────────
    else if (method == "POST" && path == "/api/window/minimize") {
        if (hooks_.on_minimize) hooks_.on_minimize();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/window/maximize") {
        if (hooks_.on_toggle_maximize) hooks_.on_toggle_maximize();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/window/fullscreen") {
        if (hooks_.on_toggle_fullscreen) hooks_.on_toggle_fullscreen();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/window/close") {
        if (hooks_.on_close) hooks_.on_close();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/window/drag") {
        if (hooks_.on_start_drag) hooks_.on_start_drag();
        send_json(s, {{"ok", true}});
    } else if (method == "POST" && path == "/api/hotkeys") {
        json p = parse_body();
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (p.contains("hotkeys") && p["hotkeys"].is_object()) {
                for (auto it = p["hotkeys"].begin(); it != p["hotkeys"].end(); ++it) {
                    if (it.value().is_string()) hotkeys_[it.key()] = it.value().get<std::string>();
                }
            }
        }
        if (hooks_.on_set_hotkeys) hooks_.on_set_hotkeys(hotkeys_);
        save_integrations_config();
        send_json(s, {{"ok", true}, {"hotkeys", hotkeys_}});
    } else if (method == "POST" && path == "/api/sleep_timer") {
        json p = parse_body();
        int minutes = p.value("minutes", 0);
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            if (minutes < 0) {
                sleep_timer_end_of_track_ = true;
                sleep_timer_end_ms_ = 0;
            } else if (minutes == 0) {
                sleep_timer_end_of_track_ = false;
                sleep_timer_end_ms_ = 0;
            } else {
                sleep_timer_end_of_track_ = false;
                sleep_timer_end_ms_ = now_ms() + static_cast<int64_t>(minutes) * 60000LL;
            }
        }
        send_json(s, {{"ok", true}, {"status", build_ui_status_json()}});
    } else if (method == "POST" && path == "/api/smart_rewind") {
        json p = parse_body();
        {
            std::lock_guard<std::mutex> lk(state_mutex_);
            smart_rewind_enabled_ = p.value("enabled", true);
        }
        save_integrations_config();
        send_json(s, {{"ok", true}, {"smartRewind", smart_rewind_enabled_}});
    } else if (method == "POST" && path == "/api/window/compact") {
        json p = parse_body();
        bool compact = p.value("compact", false);
        if (hooks_.on_set_compact) hooks_.on_set_compact(compact);
        send_json(s, {{"ok", true}, {"compact", compact}});
    } else {
        send_http(s, 404, "text/plain", "Not Found", 9);
    }
        } catch (const std::exception& e) {
            t_http_keep_alive = false;
            send_json(s, {{"ok", false}, {"error", e.what()}}, 500);
        } catch (...) {
            t_http_keep_alive = false;
            send_json(s, {{"ok", false}, {"error", "internal error"}}, 500);
        }

        if (!t_http_keep_alive) {
            closesocket(s);
            return;
        }
    }

    closesocket(s);
}

// ── Radio por internet (Radio Browser API, solo reproducción directa) ────

json AppBackend::build_radio_favorites_json() const {
    std::lock_guard<std::mutex> rk(radio_mutex_);
    json arr = json::array();
    for (const auto& rs : radio_favorites_) {
        arr.push_back({
            {"uuid", rs.uuid},
            {"name", rs.name},
            {"url", rs.url},
            {"favicon", rs.favicon},
            {"country", rs.country},
            {"tags", rs.tags},
            {"codec", rs.codec},
            {"bitrate", rs.bitrate},
            {"isCustom", rs.isCustom},
            {"isFavorite", true}
        });
    }
    return arr;
}

std::string AppBackend::resolve_playlist_url(const std::string& raw_url) {
    if (raw_url.empty()) return "";
    std::string low = raw_url;
    auto qpos = low.find('?');
    if (qpos != std::string::npos) low = low.substr(0, qpos);
    for (char& c : low) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));

    const bool is_m3u = low.ends_with(".m3u") || low.ends_with(".m3u8");
    const bool is_pls = low.ends_with(".pls");
    if (!is_m3u && !is_pls) return raw_url;

    std::vector<uint8_t> resp;
    int sc = 0;
    if (!winhttp_request("GET", raw_url, "", "", resp, sc, 4500, "") || sc != 200) {
        return raw_url;
    }
    std::string body(resp.begin(), resp.end());
    std::istringstream iss(body);
    std::string line;
    while (std::getline(iss, line)) {
        while (!line.empty() && (line.back() == '\r' || line.back() == '\n' || line.back() == ' ' || line.back() == '\t')) {
            line.pop_back();
        }
        size_t s = 0;
        while (s < line.size() && (line[s] == ' ' || line[s] == '\t')) ++s;
        line = line.substr(s);
        if (line.empty() || line[0] == '#') continue;
        if (is_pls) {
            std::string llow = line;
            for (char& c : llow) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
            if (llow.rfind("file1=", 0) == 0 || llow.rfind("file2=", 0) == 0) {
                std::string candidate = line.substr(6);
                if (candidate.rfind("http://", 0) == 0 || candidate.rfind("https://", 0) == 0) return candidate;
            }
        } else {
            if (line.rfind("http://", 0) == 0 || line.rfind("https://", 0) == 0) {
                // Evitar romper HLS (.m3u8 maestro con segmentos .ts/.m4s relativos o variantes)
                if (low.ends_with(".m3u8") && (body.find("#EXT-X-TARGETDURATION") != std::string::npos || body.find("#EXT-X-STREAM-INF") != std::string::npos)) return raw_url;
                return line;
            }
        }
    }
    return raw_url;
}

json AppBackend::fetch_radio_stations(const std::string& country, const std::string& tag, const std::string& query, int limit) {
    if (tag == "favorites") {
        return build_radio_favorites_json();
    }

    const int safe_limit = std::clamp(limit, 1, 200);
    std::string c_key = country;
    std::string t_key = tag;
    std::string q_key = query;
    const std::string cache_key = c_key + "|" + t_key + "|" + q_key + "|" + std::to_string(safe_limit);
    const int64_t now = now_ms();

    {
        std::lock_guard<std::mutex> rk(radio_mutex_);
        auto it = radio_cache_.find(cache_key);
        if (it != radio_cache_.end() && (now - it->second.first) < 60000) {
            json cached = it->second.second;
            for (auto& item : cached) {
                std::string u = item.value("url", "");
                std::string id = item.value("uuid", "");
                bool is_fav = std::any_of(radio_favorites_.begin(), radio_favorites_.end(), [&](const RadioStationEntry& f) {
                    return (!id.empty() && f.uuid == id) || f.url == u;
                });
                item["isFavorite"] = is_fav;
            }
            return cached;
        }
    }

    std::ostringstream path;
    path << "/json/stations/search?limit=" << safe_limit
         << "&hidebroken=true&order=clickcount&reverse=true";
    if (!c_key.empty() && c_key != "ALL" && c_key != "world" && c_key != "Todo el mundo") {
        path << "&country=" << url_encode(c_key);
    }
    if (!q_key.empty()) {
        path << "&name=" << url_encode(q_key);
    }
    std::string t_low = t_key;
    for (char& ch : t_low) ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    if (t_low == "flac" || t_low == "hires") {
        path << "&codec=FLAC";
    } else if (!t_low.empty() && t_low != "all" && t_low != "todo") {
        path << "&tag=" << url_encode(t_key);
    }

    static const char* kMirrors[] = {
        "https://de1.api.radio-browser.info",
        "https://fi1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info"
    };

    std::vector<uint8_t> resp;
    int sc = 0;
    bool got = false;
    for (const char* mirror : kMirrors) {
        resp.clear();
        sc = 0;
        const std::string full_url = std::string(mirror) + path.str();
        if (winhttp_request("GET", full_url, "", "", resp, sc, 6000, "") && sc == 200) {
            got = true;
            break;
        }
    }

    json out = json::array();
    if (!got) return out;

    json arr = json::parse(resp.begin(), resp.end(), nullptr, false);
    if (!arr.is_array()) return out;

    std::unordered_set<std::string> seen_urls;
    std::lock_guard<std::mutex> rk(radio_mutex_);
    for (const auto& o : arr) {
        if (!o.is_object()) continue;
        std::string url = o.value("url_resolved", "");
        if (url.empty()) url = o.value("url", "");
        if (url.rfind("http://", 0) != 0 && url.rfind("https://", 0) != 0) continue;
        if (!seen_urls.insert(url).second) continue;

        std::string uuid = o.value("stationuuid", fnv1a_cache_hex(url));
        std::string name = o.value("name", "Radio");
        while (!name.empty() && (name.front() == ' ' || name.front() == '\t' || name.front() == '\n' || name.front() == '\r')) name.erase(name.begin());
        while (!name.empty() && (name.back() == ' ' || name.back() == '\t' || name.back() == '\n' || name.back() == '\r')) name.pop_back();
        if (name.empty()) continue;

        std::string favicon = o.value("favicon", "");
        if (!favicon.empty() && favicon.rfind("http://", 0) != 0 && favicon.rfind("https://", 0) != 0) favicon.clear();

        bool is_fav = std::any_of(radio_favorites_.begin(), radio_favorites_.end(), [&](const RadioStationEntry& f) {
            return f.uuid == uuid || f.url == url;
        });

        out.push_back({
            {"uuid", uuid},
            {"name", name},
            {"url", url},
            {"favicon", favicon},
            {"country", o.value("country", "")},
            {"tags", o.value("tags", "")},
            {"codec", o.value("codec", "")},
            {"bitrate", o.value("bitrate", 0)},
            {"isFavorite", is_fav},
            {"isCustom", false}
        });
    }

    if (radio_cache_.size() > 32) radio_cache_.clear();
    radio_cache_[cache_key] = {now, out};
    return out;
}

bool AppBackend::play_radio_station(const RadioStationEntry& station, std::string& out_resolved_url, std::string& out_err) {
    out_resolved_url.clear();
    out_err.clear();
    if (station.url.rfind("http://", 0) != 0 && station.url.rfind("https://", 0) != 0) {
        out_err = "URL de radio inválida";
        return false;
    }

    out_resolved_url = resolve_playlist_url(station.url);
    std::string fmt_hint = "RADIO LIVE";
    if (!station.codec.empty()) {
        fmt_hint = station.codec;
        if (station.bitrate > 0) fmt_hint += " " + std::to_string(station.bitrate) + "k";
        fmt_hint += " · LIVE";
    }

    bool ok = engine_.play_url(out_resolved_url, fmt_hint);
    if (!ok) {
        out_err = "El motor nativo no pudo abrir este stream en vivo";
        return false;
    }

    TrackRecord tr;
    tr.id        = "radio_" + (station.uuid.empty() ? fnv1a_cache_hex(out_resolved_url) : station.uuid);
    tr.title     = station.name.empty() ? "Radio en vivo" : station.name;
    tr.artist    = station.country;
    if (!station.codec.empty()) {
        if (!tr.artist.empty()) tr.artist += " · ";
        tr.artist += station.codec;
        if (station.bitrate > 0) tr.artist += " " + std::to_string(station.bitrate) + "k";
    }
    if (tr.artist.empty()) tr.artist = "Radio en vivo";
    tr.album     = "Radio en vivo";
    tr.extension = station.codec.empty() ? "stream" : station.codec;
    tr.durationMs = 0;

    {
        std::lock_guard<std::mutex> lk(state_mutex_);
        current_track_ = tr;
        has_current_track_ = true;
        is_live_radio_ = true;
        radio_favicon_url_ = station.favicon;
        lyrics_lines_.clear();
        lyrics_synced_ = false;
        lyrics_loading_ = false;
        lyrics_source_.clear();
        has_active_cue_ = false;
        staged_gapless_id_.clear();
        last_handled_ended_id_.clear();
    }
    {
        std::lock_guard<std::mutex> ck(connect_mutex_);
        controlling_remote_ = false;
    }

    if (hooks_.on_smtc_update) {
        hooks_.on_smtc_update(true, false, tr.title, tr.artist, tr.album, "");
    }
    update_discord_presence_now();
    return true;
}

} // namespace hifi::native
