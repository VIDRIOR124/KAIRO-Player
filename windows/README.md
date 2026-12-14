# KAIRO Player (Windows)

Native **Bit-Perfect** audiophile desktop music player for Windows built with **C++20**, **Win32 + WebView2**, and a custom **WASAPI Exclusive / ASIO** audio engine.

## Features
- **Bit-Perfect Output:** WASAPI Shared, WASAPI Exclusive (Event-Driven), and native **ASIO** driver support with automatic sample-rate switching and gapless playback.
- **DSD & SACD ISO:** Native DSD / DoP playback for `.dsf`, `.dff`, and **SACD `.iso`** images (automatically expanded into individual tracks), with real-time DSD-to-PCM conversion when needed.
- **10-Band 64-bit Parametric EQ & AutoEQ:** Integrated AutoEQ headphone database + ReplayGain support.
- **Synced Lyrics & Live Waveform:** LRCLIB synced lyrics with word-level timing, manual sync offset, and real-time audio waveform.
- **Mini-Player (Compact Mode):** Always-on-top compact window (`Ctrl+M`) with scrubbing seekbar, Shuffle, Repeat, Favorite, and transport controls.
- **Integrations:** Windows SMTC media controls, Discord Rich Presence, Last.fm Scrobbling, Navidrome/Subsonic/WebDAV repositories, and **HiFi Connect** LAN remote control with Android.
- **Multilingual:** English (default), Spanish, Portuguese, and French.

## Build Requirements
- Windows 10/11
- MSYS2 (`mingw-w64-x86_64-gcc`) + PowerShell

```powershell
powershell -ExecutionPolicy Bypass -File .\build_native_app.ps1
```

## License
Released under the [MIT License](LICENSE). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party component notices.
