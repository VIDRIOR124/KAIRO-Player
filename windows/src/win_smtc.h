#pragma once
#include <windows.h>
#include <functional>
#include <string>

namespace hifi::win32 {

class SmtcController {
public:
    SmtcController() = default;
    ~SmtcController();

    bool init(HWND hwnd, std::function<void(const std::string& action)> on_button);
    void shutdown();

    void update_state(bool is_playing, bool is_paused, const std::string& title,
                      const std::string& artist, const std::string& album,
                      const std::string& art_path = "");

private:
    struct Impl;
    Impl* impl_ = nullptr;
};

} // namespace hifi::win32
