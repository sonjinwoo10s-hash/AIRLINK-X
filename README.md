# AIRLINK X — Android Air Gesture & Universal Encrypted Transfer Platform

AIRLINK X is a Kotlin & Jetpack Compose Android application engineered for tablets (including Huawei MatePad 11.5) and phones, unifying six integrated subsystems with full English (LTR) + Arabic (RTL) support and System / Dark / Light Material 3 themes:

1. **AIR VISION**: CameraX + MediaPipe `HandLandmarker` (21 hand landmarks), EMA smoothing, multi-frame confirmation, cooldowns, hand-loss recovery, thermal/low-battery adaptive throttling, and live diagnostics.
2. **AIR CONTROL, SMART ROUTINES & AIR ACTION**: Configurable gesture-to-action engine with 7 built-in profiles (starting with **HUAWEI GESTURE EXPERIENCE**), conflict resolution, JSON profile export/import, and multi-step **Smart Routines** triggered by gestures, voice phrases, or peer connections.
3. **AIR SCREEN**: Transparent `MediaProjection` screenshot capture & foreground-service screen recording (`foregroundServiceType="mediaProjection"`), plus crop, 90° rotate, freehand annotation, MediaStore gallery save, and FileProvider system share.
4. **AIR POINTER**: Smoothed virtual cursor inside AIRLINK X with pinch-to-click, long-press, drag-and-drop, calibration, and optional user-activated `AccessibilityService` (`GestureResultCallback` verified) for external scroll/tap where Android permits.
5. **AIR TRANSFER & AIR CONNECT**: Streaming 256 KB chunked transfer, AES-256-GCM encrypted LAN TCP frames, SHA-256 verification before completion, resumable interrupted transfers, NSD LAN discovery, ZXing QR pairing, Wi-Fi Direct peer connect/disconnect, Bluetooth RFCOMM discovery & transfer, an embedded **Universal Browser Receiver** HTTP server (`BrowserReceiverServer`), and **Companion WebSocket Relay** client (`CompanionRelayClient`) pairing with `/companion-server/`.
6. **LINO AI VOICE ASSISTANT (`"LINO"` / `"لينو"`)**: Opt-in bilingual Arabic (MSA + Egyptian dialect + Arabic phonetic English-app matching) and English voice assistant unified with Air Control & Smart Routines—featuring a modulated RMS speech wake gate + `AudioRecord` + foreground `microphone` service, persistent notification controls (`Talk` / `Pause` / `Resume` / `Stop`), configurable **Voice Styles / Pitch / Rate / System TTS Voice Picker**, conversational follow-up & last-app recall, sensitive-action confirmation, audio focus handling, capture/TTS watchdogs, and a dedicated **Privacy & Security Center** with one-tap local database wipe.

## Build & Verification Instructions

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

Debug APK artifact output path:
- `app/build/outputs/apk/debug/app-debug.apk`

> **MediaPipe Model (`hand_landmarker.task`)**:
> Place Google's `hand_landmarker.task` in `app/src/main/assets/hand_landmarker.task` for offline bundling, or tap **Download Hand Model** inside the app's Dashboard / Live Gesture Studio to fetch it directly from Google MediaPipe storage into app-private files.

## Huawei Compatibility Boundary

Huawei's native OS-level Air Transfer protocol is proprietary and closed to third-party Android applications. AIRLINK X does **not** claim compatibility with Huawei's proprietary protocol; instead, it delivers a comparable workflow (`Open Palm -> Closed Fist -> Move -> Open Palm`) over AIRLINK X's independent AES-256-GCM encrypted LAN protocol and Universal Browser Receiver.
