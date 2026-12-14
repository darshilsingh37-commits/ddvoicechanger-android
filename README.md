# ddvoicechanger-android

Lightweight (~2–4 MB), zero-bloat Jetpack Compose + real-time 48 kHz Kotlin DSP voice changer for Android (`minSdk 26`).

## Features
- **4 Studio Voice Modes:**
  - **Indian Female (`Crystal HD`)**: Bright pitch (`+6.2 st`) + formant clarity EQ (`+2.2 st`) with sibilance smoothing and soft limiting.
  - **Deep Bass Male (`DSP · <15ms`)**: Energy-normalized WSOLA (`-3.4 st`) + throat warmth tilt + mud cut without saturation.
  - **Broadcast Studio (`DSP · <10ms`)**: Warm podcast voice EQ + soft-knee dynamics.
  - **Clean Mic (`Bypass`)**: Transparent passthrough + soft noise gate.
- **Voice Tuning & Reset to Defaults:** Live sliders for **Pitch Shift**, **Formant / Tilt**, and **Noise Gate** plus a 1-tap `Reset to Defaults` button.
- **Live Audio Monitor & 16-Band Spectrum Visualizer:** Real-time Mic In / Voice Out dB meters and frequency spectrum bars inside a dark Material 3 UI.
- **1-Tap WhatsApp / Telegram / Discord Voice Notes:** Record transformed `.wav` clips in cache (previous clips auto-cleaned to save storage), preview playback, and share directly to any chat app.
- **Call-Aware Prompt & Clean Mic Auto-Restore:** Optional `PhoneState` call prompt notification and automatic `AudioManager.MODE_NORMAL` + mic release whenever a call ends or you stop the engine.

> **Android OS Note:** Unrooted Android prevents third-party apps from creating a virtual HAL microphone inside mobile WhatsApp/Phone calls. Use **Record Voice Note -> Share to WhatsApp** natively on any phone, or connect a **USB-C / TRRS audio loopback adapter** / **Speakerphone mode** for external real-time calls. For automatic internal call switching on desktop WhatsApp/Discord/Phone Link, see [ddvoicechanger](https://github.com/darshilsingh37-commits/ddvoicechanger).

## Build APK & Run Tests
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```
