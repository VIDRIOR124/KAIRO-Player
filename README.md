<div align="center">

<img src="docs/images/kairo-hero.png" alt="KAIRO Player — Native Bit-Perfect Audiophile Music Player" width="100%" />

# KAIRO Player

**Native Bit-Perfect Audiophile Music Player for Windows, Linux & Android**

[![Platform: Windows](https://img.shields.io/badge/Windows-x64%20%7C%20ARM64-0078D6?style=for-the-badge&logo=windows&logoColor=white)](windows/README.md)
[![Platform: Linux](https://img.shields.io/badge/Linux-x64%20%7C%20ARM64-FCC624?style=for-the-badge&logo=linux&logoColor=black)](#linux-x64--arm64)
[![Platform: Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](android/README.md)
[![C++20](https://img.shields.io/badge/C%2B%2B-20-00599C?style=for-the-badge&logo=cplusplus&logoColor=white)](#architecture)
[![Kotlin & Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](android/README.md)
[![Build Status](https://img.shields.io/github/actions/workflow/status/VIDRIOR124/KAIRO-Player/build.yml?branch=main&style=for-the-badge&label=CI%20Builds)](https://github.com/VIDRIOR124/KAIRO-Player/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-F59E0B?style=for-the-badge)](LICENSE)

[**Download Latest Release**](https://github.com/VIDRIOR124/KAIRO-Player/releases/latest) · [**Screenshots**](#screenshots) · [**Features**](#features) · [**Architecture**](#architecture) · [**Building from Source**](#building-from-source) · [**Windows Guide**](windows/README.md) · [**Android Guide**](android/README.md)

</div>

---

## Overview

**KAIRO Player** is a cross-platform, native **Bit-Perfect** music player designed for external USB DACs, Hi-Res lossless libraries, and DSD / SACD collections. It combines a custom **C++20** audio engine with modern interfaces on **Windows** (Win32 + WebView2, x64 & ARM64), **Linux** (GTK3 + WebKit2GTK / ALSA, x64 & ARM64, plus `--headless` mode), and **Android** (Kotlin + Jetpack Compose), connected over LAN via **KAIRO Connect**.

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

### Android

<p align="center">
  <img src="docs/images/kairo-android-home.png" alt="KAIRO Player Android — Hi-Res Library" width="30%" />
  &nbsp;&nbsp;
  <img src="docs/images/kairo-android-now-playing.png" alt="KAIRO Player Android — Now Playing" width="30%" />
  &nbsp;&nbsp;
  <img src="docs/images/kairo-android-eq.png" alt="KAIRO Player Android — 10-Band Parametric EQ & AutoEQ" width="30%" />
</p>

<p align="center">
  <em>Jetpack Compose UI on Android: Hi-Res library browser with <code>HR</code>/<code>SQ</code> format badges, full-screen Now Playing with dynamic cover aura and telemetry pill, and 64-bit 10-band Parametric EQ with AutoEQ headphone/IEM lookup.</em>
</p>

---

## Features

| Feature | Windows (`windows/`) | Linux (`linux/`) | Android (`android/`) |
| :--- | :---: | :---: | :---: |
| **Bit-Perfect Output** | WASAPI Exclusive & ASIO Native | ALSA Direct `hw:` Exclusive & Shared | Direct USB OTG UAC2 Isochronous |
| **DSD & SACD `.iso`** | `.dsf`, `.dff`, SACD ISO (auto-split tracks) | `.dsf`, `.dff`, SACD ISO (auto-split tracks) | `.dsf`, `.dff`, SACD ISO (auto-split tracks) |
| **Native DSD / DoP** | Native DSD, DoP & DSD-to-PCM fallback | DoP & DSD-to-PCM fallback | Native DSD, DoP v1.1 & DSD-to-PCM fallback |
| **Hi-Res Lossless** | FLAC, WAV, MP3, AAC, OGG + Gapless | FLAC, WAV, MP3, AAC, OGG (FFmpeg) + Gapless | FLAC, WAV, MP3, AAC, OGG |
| **Parametric EQ & AutoEQ** | 10-band 64-bit EQ + AutoEQ DB + ReplayGain | 10-band 64-bit EQ + AutoEQ DB + ReplayGain | 10-band 64-bit EQ (USB) + DynamicsProcessing |
| **Synced Lyrics** | LRCLIB + word-level timing + sync offset | LRCLIB + word-level timing + sync offset | LRCLIB + word-level timing + manual search |
| **Real-Time Waveform** | Live audio waveform overlay | Live audio waveform overlay | Live waveform (USB DAC, DSD & System Visualizer) |
| **KAIRO Connect (LAN)** | Remote control & saved devices | Remote control & saved devices | Remote control & saved devices |
| **Compact / Adaptive UI** | Always-on-top Mini-Player (`Ctrl+M`) | Mini-Player + `--headless` mode (Raspberry Pi / Server) | Tablet `NavigationRail` & Split *Now Playing* |
| **Car & Ecosystem** | Windows SMTC, Discord RPC, Last.fm | Discord RPC, Last.fm | **Android Auto**, Lock Screen & Home Widget |
| **Languages** | English, Spanish, Portuguese, French | English, Spanish, Portuguese, French | English, Spanish, Portuguese, French |

## Download

Grab the latest prebuilt binaries from [**GitHub Releases**](https://github.com/VIDRIOR124/KAIRO-Player/releases/latest):

- **Windows x64 Installer:** `KAIROPlayer-Setup-x64.exe` (recommended for desktop PCs)
- **Windows x64 (Portable):** `KAIROPlayer-Windows-x64.zip` (unzip and run `KAIROPlayer.exe`)
- **Windows ARM64 Installer:** `KAIROPlayer-Setup-arm64.exe` (recommended for Snapdragon X / Windows on ARM)
- **Windows ARM64 (Portable):** `KAIROPlayer-Windows-arm64.zip` (unzip and run `KAIROPlayer.exe`)
- **Linux x64:** `KAIROPlayer-Linux-x64.tar.gz` (extract and run `./KAIROPlayer` or `./install_linux.sh`)
- **Linux ARM64:** `KAIROPlayer-Linux-arm64.tar.gz` (Raspberry Pi 4/5 64-bit & ARM64 desktops; supports `--headless`)
- **Android:** `KAIROPlayer-debug.apk` (Android 8.0+ / API 26+)

> **Android Auto note:** When sideloading an APK outside Google Play, enable **Unknown sources** in *Android Auto → Developer settings* on your phone for KAIRO Player to appear on your car display.

## Architecture

```text
KAIRO-Player/
├── android/      # Kotlin + Jetpack Compose UI, Android Auto MediaBrowserService, C++20/JNI UAC2 & DSD engine
├── docs/images/  # Copyright-free Neo-Hardware visual assets for documentation
├── linux/        # C++20 GTK3 + WebKit2GTK host, ALSA Bit-Perfect/DoP output, FFmpeg decoder & --headless mode
├── windows/      # C++20 Win32 + WebView2 desktop app, WASAPI/ASIO engine, SMTC, Discord RPC, Last.fm
├── LICENSE
└── README.md
```

## Building from Source

### Android
Requires Android SDK (API 35), Android NDK, CMake `3.22.1`, and JDK 17+:
```bash
cd android
./gradlew assembleDebug
```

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

## License & Third-Party Notices

This project is licensed under the [**MIT License**](LICENSE).  
Third-party libraries and notices (including `dr_flac`, `nlohmann/json`, Microsoft WebView2, AndroidX, and the ISO/IEC 14496 `dstdec` reference module) are documented in [`android/THIRD_PARTY_NOTICES.md`](android/THIRD_PARTY_NOTICES.md) and [`windows/THIRD_PARTY_NOTICES.md`](windows/THIRD_PARTY_NOTICES.md).
