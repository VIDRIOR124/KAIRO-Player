<div align="center">

<img src="docs/images/kairo-hero.png" alt="KAIRO Player — Native Bit-Perfect Audiophile Music Player" width="100%" />

# KAIRO Player

**Native Bit-Perfect Hi-Res Music Player for Windows, Linux & Android**

[![Platform: Windows](https://img.shields.io/badge/Windows-x64%20%7C%20ARM64-0078D6?style=for-the-badge&logo=windows&logoColor=white)](windows/README.md)
[![Platform: Linux](https://img.shields.io/badge/Linux-x64%20%7C%20ARM64-FCC624?style=for-the-badge&logo=linux&logoColor=black)](#linux-x64--arm64)
[![Platform: Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](android/README.md)
[![C++20](https://img.shields.io/badge/C%2B%2B-20-00599C?style=for-the-badge&logo=cplusplus&logoColor=white)](#architecture)
[![Kotlin & Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](android/README.md)
[![Latest Release](https://img.shields.io/github/v/release/VIDRIOR124/KAIRO-Player?style=for-the-badge&label=Latest&color=F26B3A)](https://github.com/VIDRIOR124/KAIRO-Player/releases/latest)
[![Build Status](https://img.shields.io/github/actions/workflow/status/VIDRIOR124/KAIRO-Player/build.yml?branch=main&style=for-the-badge&label=CI%20Builds)](https://github.com/VIDRIOR124/KAIRO-Player/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-F59E0B?style=for-the-badge)](LICENSE)

[**Download Latest Release**](https://github.com/VIDRIOR124/KAIRO-Player/releases/latest) · [**Screenshots**](#screenshots) · [**Features**](#features) · [**Design Studio**](#android-live-design-studio) · [**Architecture**](#architecture) · [**Building from Source**](#building-from-source) · [**Windows Guide**](windows/README.md) · [**Android Guide**](android/README.md)

</div>

---

## Overview

**KAIRO Player** is a cross-platform, local-first **Bit-Perfect** audiophile music player engineered for external USB DACs, Hi-Res lossless collections, and DSD / SACD libraries. It pairs a shared **C++20** real-time audio engine with dedicated interfaces on **Android** (Kotlin + Jetpack Compose 1.7 with real GPU Liquid Glass blur, sensor parallax & Live Design Studio), **Windows** (Win32 + WebView2, x64 & ARM64), and **Linux** (GTK3 + WebKit2GTK / ALSA, x64 & ARM64, plus `--headless` mode).

Beyond local playback, KAIRO integrates **Global Live Radio** (with FLAC/Hi-Res streams and an interactive tactile tuner dial), a **Unified Music Hub** (local library, open music discovery, NAS/Subsonic/WebDAV, JSON catalogs & smart `✓ LOCAL` duplicate detection), **KAIRO Connect** (Phone ↔ PC remote control, Handoff, remote library streaming/download over Wi-Fi LAN or Offline Direct without internet), and optional **Telegram** integrations (remote-control bot + user-configured MTProto/TDLib client).

> *Why "KAIRO"?* From Ancient Greek ***Kairós*** (*καιρός*, "the exact, supreme moment in time") and Japanese ***Kairo*** (*回路*, "circuit") — reflecting precision clock timing, jitter-free Bit-Perfect hardware paths, and pure focus on the music.

---

## Screenshots

*Captured directly from the live applications running a copyright-free synthetic test library (16-bit/44.1 kHz to 24-bit/192 kHz WAV):*

### Desktop (Windows & Linux)

<div align="center">

<img src="docs/images/kairo-home.png" alt="KAIRO Player — Main 3-Column Library & Signal Path UI" width="94%" />

*Main 3-column interface featuring the live hardware signal path (`SRC → DSP → OUT → DAC`), Hi-Res library grid, floating playback pill, and synced lyrics panel.*

<br />

<img src="docs/images/kairo-dac-eq.png" alt="KAIRO Player — DAC Bit-Perfect, Output Modes & DSP Settings" width="94%" />

*`DAC Bit-Perfect & EQ 64-bit` view with device selection, Gapless playback, DSD → PCM conversion, ReplayGain, and Bauer/Meier Crossfeed.*

<br />

<img src="docs/images/kairo-now-playing.png" alt="KAIRO Player — Full-Screen Now Playing with Dynamic Cover Aura" width="94%" />

*Full-screen **Now Playing** overlay with dynamic cover aura, real-time audio waveform visualizer, precision scrubber, and active output telemetry.*

</div>

### Android (`v0.6.16-alpha` — Live GPU Glass & Design Studio)

<p align="center">
  <img src="docs/images/kairo-android-home.png" alt="KAIRO Player Android — Hi-Res Library (Liquid Glass)" width="30%" />
  &nbsp;&nbsp;
  <img src="docs/images/kairo-android-now-playing.png" alt="KAIRO Player Android — Full-Bleed Now Playing (Liquid Glass)" width="30%" />
  &nbsp;&nbsp;
  <img src="docs/images/kairo-android-eq.png" alt="KAIRO Player Android — 10-Band Parametric EQ & AutoEQ (Liquid Glass)" width="30%" />
</p>

<p align="center">
  <em>Jetpack Compose 1.7 UI with real GPU backdrop blur (<code>Liquid Glass</code>), feathered top header blur, smooth fade-to-black dock, full-bleed cover melt with squiggly seekbar &amp; split glass controls, and 64-bit 10-band Parametric EQ with AutoEQ lookup.</em>
</p>

#### Live Design Studio — 3 Glass Styles Showcase (5 Views Each)

**1. Liquid Glass *(Refractive GPU Blur · Cyan)***
<p align="center">
  <img src="docs/images/styles/cristal-liquido/design.jpg" alt="Liquid Glass — Design Studio" width="19%" />
  <img src="docs/images/styles/cristal-liquido/home.jpg" alt="Liquid Glass — Library" width="19%" />
  <img src="docs/images/styles/cristal-liquido/now-playing.jpg" alt="Liquid Glass — Now Playing" width="19%" />
  <img src="docs/images/styles/cristal-liquido/eq.jpg" alt="Liquid Glass — 64-bit EQ" width="19%" />
  <img src="docs/images/styles/cristal-liquido/radio.jpg" alt="Liquid Glass — Radio & Tuner Dial" width="19%" />
</p>

**2. 2000s Gloss *(Mirror Specular · Sky Blue)***
<p align="center">
  <img src="docs/images/styles/cristal-2000s/design.jpg" alt="2000s Gloss — Design Studio" width="19%" />
  <img src="docs/images/styles/cristal-2000s/home.jpg" alt="2000s Gloss — Library" width="19%" />
  <img src="docs/images/styles/cristal-2000s/now-playing.jpg" alt="2000s Gloss — Now Playing" width="19%" />
  <img src="docs/images/styles/cristal-2000s/eq.jpg" alt="2000s Gloss — 64-bit EQ" width="19%" />
  <img src="docs/images/styles/cristal-2000s/radio.jpg" alt="2000s Gloss — Radio & Tuner Dial" width="19%" />
</p>

**3. Iridescent Prism *(Spectral Rim · Violet)***
<p align="center">
  <img src="docs/images/styles/prisma-iridescente/design.jpg" alt="Iridescent Prism — Design Studio" width="19%" />
  <img src="docs/images/styles/prisma-iridescente/home.jpg" alt="Iridescent Prism — Library" width="19%" />
  <img src="docs/images/styles/prisma-iridescente/now-playing.jpg" alt="Iridescent Prism — Now Playing" width="19%" />
  <img src="docs/images/styles/prisma-iridescente/eq.jpg" alt="Iridescent Prism — 64-bit EQ" width="19%" />
  <img src="docs/images/styles/prisma-iridescente/radio.jpg" alt="Iridescent Prism — Radio & Tuner Dial" width="19%" />
</p>

<p align="center">
  <em>Each row: <strong>Design Studio</strong> · <strong>Library</strong> · <strong>Now Playing</strong> · <strong>64-bit EQ &amp; AutoEQ</strong> · <strong>Live Radio + Interactive Tuner Dial</strong>.</em>
</p>

---

## Features

| Feature | Windows (`windows/`) | Linux (`linux/`) | Android (`android/`) |
| :--- | :---: | :---: | :---: |
| **Bit-Perfect Output** | WASAPI Exclusive & ASIO Native | ALSA Direct `hw:` Exclusive & Shared | Direct USB OTG UAC2 Isochronous |
| **DSD & SACD `.iso`** | `.dsf`, `.dff`, SACD ISO (auto-split tracks) | `.dsf`, `.dff`, SACD ISO (auto-split tracks) | `.dsf`, `.dff`, SACD ISO (auto-split tracks) |
| **Native DSD / DoP** | Native DSD, DoP & DSD-to-PCM fallback | DoP & DSD-to-PCM fallback | Native DSD, DoP v1.1 & DSD-to-PCM fallback |
| **Hi-Res Lossless** | FLAC, WAV, ALAC, MP3, AAC, OGG + Gapless | FLAC, WAV, ALAC, MP3, AAC, OGG (FFmpeg) + Gapless | FLAC, WAV, ALAC, Opus, MP3, AAC, OGG |
| **Parametric EQ & AutoEQ** | 10-band 64-bit EQ + AutoEQ DB + ReplayGain + ABX | 10-band 64-bit EQ + AutoEQ DB + ReplayGain | 10-band 64-bit Cytomic ZDF SVF EQ + AutoEQ + APO `.txt` export |
| **Live Radio** | Global stations, FLAC/Hi-Res & custom URLs | Global stations, FLAC/Hi-Res & custom URLs | Global stations, FLAC/Hi-Res, **interactive tactile tuner dial**, in-player browser & custom URLs |
| **Unified Explore & Discovery** | Local catalog, NAS & JSON repos | Local catalog, NAS & JSON repos | **Unified Hub** (Local + Open Discovery + Masters DSD/HR + Artists + Albums + Radio + `✓ LOCAL` detection) |
| **NAS & Remote Catalogs** | Navidrome / Subsonic / WebDAV / JSON repos | Navidrome / Subsonic / WebDAV / JSON repos | Streaming-style browser for Free Catalogs, Navidrome / Subsonic / WebDAV & JSON repos |
| **KAIRO Connect (LAN & Offline)** | Remote control, Handoff, trusted PIN & library server | Remote control & saved devices | Remote control, Handoff, **trusted remembered PIN**, PC library browse/download & **Offline Direct P2P** |
| **Telegram Integrations** | — | — | Optional remote-control bot + **MTProto/TDLib client** for user-configured chats/bots (Hi-Res play & save) |
| **Synced Lyrics** | LRCLIB + word-level timing + sync offset | LRCLIB + word-level timing + sync offset | LRCLIB + word-level karaoke timing + manual search |
| **Adaptive & Responsive UI** | Always-on-top Mini-Player (`Ctrl+M`) + Fullscreen | Mini-Player + `--headless` mode (Raspberry Pi / Server) | **Live Design Studio**, real GPU blur headers/docks, Tablet `NavigationRail` & Split *Now Playing* |
| **Updates & Ecosystem** | In-app GitHub Release updater, SMTC, Discord RPC, Last.fm | Discord RPC, Last.fm | **One-tap Release updater** (`Audio → DAC`), **Android Auto**, Lock Screen, Widget & 7-step Tutorial |
| **Languages** | English, Spanish, Portuguese, French | English, Spanish, Portuguese, French | English, Spanish, Portuguese, French |

---

## Android Live Design Studio

Available in **`Audio → Design`** (and directly inside *Now Playing* via the palette button):

- **33 Visual Presets** across 6 categories (*Inspiration*, *Modern*, *Pro Studio*, *Atmosphere*, *Cyber & Brutal*, *8/16-Bit & Retro*)
- **15 Cohesive Dark Surface Worlds** (Obsidian, Pure OLED, Graphite, Midnight, Frosted, Mica, Slate, Espresso, Plum, Cyber, Forest, Indigo, Neon Void, Arcade Navy, CRT Phosphor)
- **6 Transparency & Glass Materials** — *Normal*, *Liquid Glass*, *2000s Gloss*, *Frosted Acrylic*, *Smoked Glass* and *Prism* — with **real-time GPU backdrop blur** (`GraphicsLayer` + `BlurEffect`) on Android 12+ and calibrated frosted fallbacks on Android 8–11
- **Feathered Blurred Top Header & Smooth Fade-to-Black Dock** across every tab (*Library*, *Explore*, *Radio*, *Network*, *Audio*)
- **9 Bundled Font Families** (`IBM Plex Sans`, `Poppins`, `PT Serif`, `JetBrains Mono`, `Chakra Petch`, `Russo One`, `Silkscreen`, `Press Start 2P`, `VT323`)
- **Deep Now Playing Customization:** 10 layouts (including full-bleed 7-stop S-curve melt, vinyl stage, analog cassette, modular bento, HUD & retro cartridge), 12 progress bar styles with adjustable thickness (`2–10 dp`), 8 icon packs, 6 backgrounds with bass-reactive breathing blur, configurable **gyroscope parallax**, independent artwork/control/text scales (`0.80×–1.25×`), and Japanese Showa **Obi strips**

---

## Download

Grab the latest prebuilt binaries from [**GitHub Releases**](https://github.com/VIDRIOR124/KAIRO-Player/releases/latest):

- **Android (Release, R8-optimized — Android 8.0+ / API 26+):**
  - `KAIROPlayer-vX.Y.Z-android-arm64-v8a.apk` *(recommended for modern Android phones & tablets)*
  - `KAIROPlayer-vX.Y.Z-android-x86_64.apk` *(x86_64 emulators / Chromebooks)*
  - `KAIROPlayer-vX.Y.Z-android-universal.apk` *(all ABIs combined)*
- **Windows x64 / ARM64:** `KAIROPlayer-Setup-{x64,arm64}.exe` (Installer) or `KAIROPlayer-Windows-{x64,arm64}.zip` (Portable)
- **Linux x64 / ARM64:** `KAIROPlayer-Linux-{x64,arm64}.tar.gz` (extract and run `./KAIROPlayer` or `./install_linux.sh`; supports `--headless`)

> **Android Auto note:** When sideloading an APK outside Google Play, enable **Unknown sources** in *Android Auto → Developer settings* on your phone for KAIRO Player to appear on your car display.

---

## Architecture

```text
KAIRO-Player/
├── android/      # Kotlin + Jetpack Compose 1.7 UI, Live Design Studio, Live Radio, Unified Explore,
│                 # Offline Direct & LAN Connect, Telegram Bot & MTProto/TDLib client,
│                 # Android Auto MediaBrowserService, and C++20/JNI UAC2 + DSD + 64-bit EQ engine
├── docs/images/  # Copyright-free visual assets for documentation
├── linux/        # C++20 GTK3 + WebKit2GTK host, ALSA Bit-Perfect/DoP output, FFmpeg decoder & --headless mode
├── windows/      # C++20 Win32 + WebView2 desktop app, WASAPI/ASIO engine, SMTC, Discord RPC, Last.fm
├── LICENSE
└── README.md
```

---

## Building from Source

### Android
Requires Android SDK (API 35), Android NDK, CMake `3.22.1`, and JDK 17+:
```bash
cd android
./gradlew :app:assembleRelease
```
*(Optional: for built-in Telegram MTProto credentials, add `TELEGRAM_API_ID` and `TELEGRAM_API_HASH` to `android/local.properties`, or enter your own credentials directly in the app UI.)*

### Windows
Requires Windows 10/11 and MinGW-w64 (`g++` / `gcc` with C++20):
```powershell
cd windows
powershell -ExecutionPolicy Bypass -File .\build_native_app.ps1 -Arch x64
```

### Linux (x64 & ARM64)
Requires CMake, Ninja, GTK3, WebKit2GTK 4.1, ALSA, libcurl, and FFmpeg development packages (Ubuntu 24.04 / Debian 12+):
```bash
sudo apt-get install -y cmake ninja-build pkg-config libgtk-3-dev libwebkit2gtk-4.1-dev libasound2-dev libcurl4-openssl-dev libavformat-dev libavcodec-dev libswresample-dev libavutil-dev
cmake -S linux -B linux/build -G Ninja
cmake --build linux/build -j"$(nproc)"
```

---

## License & Third-Party Notices

This project is licensed under the [**MIT License**](LICENSE).  
Third-party libraries and notices (including `dr_flac`, `nlohmann/json`, TDLib, Microsoft WebView2, AndroidX, and the ISO/IEC 14496 `dstdec` reference module) are documented in [`android/THIRD_PARTY_NOTICES.md`](android/THIRD_PARTY_NOTICES.md) and [`windows/THIRD_PARTY_NOTICES.md`](windows/THIRD_PARTY_NOTICES.md).
