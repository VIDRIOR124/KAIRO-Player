# KODA Player

Native **Bit-Perfect** audiophile music player for **Android** and **Windows**.

## Structure
- [`android/`](android/README.md) — Kotlin, Jetpack Compose, C++20/JNI USB UAC2 Bit-Perfect engine, DSD/SACD ISO, Android Auto, Tablet UI.
- [`windows/`](windows/README.md) — C++20, Win32 + WebView2, WASAPI Exclusive & ASIO Native engine, DSD/SACD ISO, Compact Mini-Player, SMTC, Discord RPC, Last.fm.

## Key Features
- **Bit-Perfect Audio:** USB OTG UAC2 Exclusive on Android; WASAPI Exclusive & ASIO Native on Windows.
- **DSD & SACD ISO:** `.dsf`, `.dff`, and **SACD `.iso`** (automatically expanded into individual tracks).
- **10-Band 64-bit Parametric EQ & AutoEQ**
- **Synced Lyrics (LRCLIB) & Real-Time Waveform**
- **HiFi Connect:** LAN remote control & playback handoff between Windows and Android.

## License
MIT License — see [LICENSE](LICENSE) and third-party notices in [`android/THIRD_PARTY_NOTICES.md`](android/THIRD_PARTY_NOTICES.md) and [`windows/THIRD_PARTY_NOTICES.md`](windows/THIRD_PARTY_NOTICES.md).
