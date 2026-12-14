<div align="center">

# KAIRO Player

**Native Bit-Perfect Audiophile Music Player for Windows & Android**

[![Platform: Windows](https://img.shields.io/badge/Windows-10%2F11-0078D6?style=for-the-badge&logo=windows&logoColor=white)](windows/README.md)
[![Platform: Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](android/README.md)
[![C++20](https://img.shields.io/badge/C%2B%2B-20-00599C?style=for-the-badge&logo=cplusplus&logoColor=white)](#architecture)
[![Kotlin & Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](android/README.md)
[![License: MIT](https://img.shields.io/badge/License-MIT-F59E0B?style=for-the-badge)](LICENSE)

[**Download Latest Release**](https://github.com/VIDRIOR124/KAIRO-Player/releases/latest) · [**Windows Guide**](windows/README.md) · [**Android Guide**](android/README.md)

</div>

---

## Overview

**KAIRO Player** is a cross-platform, native **Bit-Perfect** music player designed for external USB DACs, Hi-Res lossless libraries, and DSD / SACD collections. It combines a custom **C++20** audio engine with modern interfaces on **Windows** (Win32 + WebView2) and **Android** (Kotlin + Jetpack Compose), connected over LAN via **KAIRO Connect**.

> *Why "KAIRO"?* From Ancient Greek ***Kairós*** (*καιρός*, "the exact, supreme moment in time") and Japanese ***Kairo*** (*回路*, "circuit") — reflecting precision clock timing, jitter-free Bit-Perfect hardware paths, and pure focus on the music.

## Features

| Feature | Windows (`windows/`) | Android (`android/`) |
| :--- | :---: | :---: |
| **Bit-Perfect Output** | WASAPI Exclusive & ASIO Native | Direct USB OTG UAC2 Isochronous |
| **DSD & SACD `.iso`** | `.dsf`, `.dff`, SACD ISO (auto-split tracks) | `.dsf`, `.dff`, SACD ISO (auto-split tracks) |
| **Native DSD / DoP** | Native DSD, DoP & DSD-to-PCM fallback | Native DSD, DoP v1.1 & DSD-to-PCM fallback |
| **Hi-Res Lossless** | FLAC, WAV, MP3, AAC, OGG + Gapless | FLAC, WAV, MP3, AAC, OGG |
| **Parametric EQ & AutoEQ** | 10-band 64-bit EQ + AutoEQ DB + ReplayGain | 10-band 64-bit EQ (USB) + DynamicsProcessing |
| **Synced Lyrics** | LRCLIB + word-level timing + sync offset | LRCLIB + word-level timing + manual search |
| **Real-Time Waveform** | Live audio waveform overlay | Live waveform (USB DAC, DSD & System Visualizer) |
| **KAIRO Connect (LAN)** | Remote control & saved devices | Remote control & saved devices |
| **Compact / Adaptive UI** | Always-on-top Mini-Player (`Ctrl+M`) | Tablet `NavigationRail` & Split *Now Playing* |
| **Car & Ecosystem** | Windows SMTC, Discord RPC, Last.fm | **Android Auto**, Lock Screen & Home Widget |
| **Languages** | English, Spanish, Portuguese, French | English, Spanish, Portuguese, French |

## Download

Grab the latest prebuilt binaries from [**GitHub Releases**](https://github.com/VIDRIOR124/KAIRO-Player/releases/latest):

- **Windows (Portable):** `KAIROPlayer-Windows-x64.zip` (unzip and run `KAIROPlayer.exe`)
- **Android:** `KAIROPlayer-debug.apk` (Android 8.0+ / API 26+)

> **Android Auto note:** When sideloading an APK outside Google Play, enable **Unknown sources** in *Android Auto → Developer settings* on your phone for KAIRO Player to appear on your car display.

## Architecture

```text
KAIRO-Player/
├── android/   # Kotlin + Jetpack Compose UI, Android Auto MediaBrowserService, C++20/JNI UAC2 & DSD engine
├── windows/   # C++20 Win32 + WebView2 desktop app, WASAPI/ASIO engine, SMTC, Discord RPC, Last.fm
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
powershell -ExecutionPolicy Bypass -File .\build_native_app.ps1
```

## License & Third-Party Notices

This project is licensed under the [**MIT License**](LICENSE).  
Third-party libraries and notices (including `dr_flac`, `nlohmann/json`, Microsoft WebView2, AndroidX, and the ISO/IEC 14496 `dstdec` reference module) are documented in [`android/THIRD_PARTY_NOTICES.md`](android/THIRD_PARTY_NOTICES.md) and [`windows/THIRD_PARTY_NOTICES.md`](windows/THIRD_PARTY_NOTICES.md).
