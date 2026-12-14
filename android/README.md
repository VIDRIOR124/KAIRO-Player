# KAIRO Player (Android)

Native **Bit-Perfect USB DAC** & audiophile music player for Android built with **Kotlin**, **Jetpack Compose**, and a custom **C++20 / JNI** audio engine.

## Features
- **Bit-Perfect USB Audio (UAC2):** Direct USB OTG isochronous playback bypassing Android's system resampler, with hardware clock source switching and UAC2 hardware volume control.
- **DSD & SACD ISO:** Native DSD / DoP v1.1 playback for `.dsf`, `.dff`, and **SACD `.iso`** images (automatically expanded into individual tracks), plus DSD-to-PCM fallback for Bluetooth and phone speakers.
- **Hi-Res Lossless:** Native C++ decoding for FLAC and WAV, plus standard formats (MP3, M4A/AAC, OGG/Opus).
- **10-Band Parametric EQ & AutoEQ:** Built-in 64-bit floating-point EQ for USB DACs and `DynamicsProcessing` for system output, with AutoEQ profile support.
- **Synced Lyrics & Live Waveform:** LRCLIB synced lyrics with word-level timing and ambient waveform visualizer.
- **HiFi Connect:** LAN remote control & playback handoff between PC and Android with persistent saved devices.
- **Android Auto & Tablet UI:** Full `MediaBrowserServiceCompat` support for Android Auto plus adaptive `NavigationRail` and split *Now Playing* layout for tablets.
- **Multilingual:** English (default), Spanish, Portuguese, and French.

## Build Requirements
- Android Studio / Android SDK (API 35, `minSdk 26`)
- Android NDK + CMake `3.22.1`
- JDK 17+

```bash
./gradlew assembleDebug
```

## License
Released under the [MIT License](LICENSE). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party component notices.
