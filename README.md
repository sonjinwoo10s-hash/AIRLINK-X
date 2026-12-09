# AIRLINK X — Android Air Gesture & Universal Encrypted Transfer Platform

AIRLINK X is a Kotlin & Jetpack Compose Android application engineered for tablets (including Huawei MatePad 11.5) and phones, unifying five integrated subsystems:

1. **AIR VISION**: CameraX + MediaPipe `HandLandmarker` (21 hand landmarks), EMA smoothing, multi-frame confirmation, cooldowns, hand-loss recovery, and live diagnostics.
2. **AIR CONTROL / AIR ACTION**: Configurable gesture-to-action engine with 7 built-in profiles (starting with **HUAWEI GESTURE EXPERIENCE**), conflict resolution, and JSON profile export/import.
3. **AIR SCREEN**: Transparent `MediaProjection` screenshot capture & foreground-service screen recording (`foregroundServiceType="mediaProjection"`), plus crop, 90° rotate, freehand annotation, MediaStore gallery save, and FileProvider share.
4. **AIR POINTER**: Smoothed virtual cursor inside AIRLINK X with pinch-to-click, drag-and-drop, calibration, and optional user-activated `AccessibilityService` for external scroll/tap where Android permits.
5. **AIR TRANSFER & AIR CONNECT**: Streaming 256 KB chunked transfer, AES-256-GCM encrypted LAN TCP frames, SHA-256 verification before completion, resumable interrupted transfers, NSD LAN discovery, ZXing QR pairing, Wi-Fi Direct, Bluetooth fallback, and an embedded **Universal Browser Receiver** HTTP server (`BrowserReceiverServer`) + optional Node.js companion server (`/companion-server/`).
6. **LINO AI VOICE ASSISTANT (`"LINO"` / `"لينو"`)**: Opt-in bilingual Arabic (MSA + Egyptian/Gulf/Levantine dialects) and English voice assistant unified with Air Control & gestures—featuring a low-power `AudioRecord` RMS VAD + foreground `microphone` service, persistent notification controls (`Talk` / `Pause` / `Resume` / `Stop`), `TextToSpeech` replies, conversational follow-up context, sensitive-action confirmation, battery optimization guidance, and honest OS-verified controls (Wi-Fi Settings Panel on Android 10+, Accessibility-gated lock screen, and Room voice history).


## Build Instructions (Tablet-Only / Termux / Gradle CLI)

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

> **MediaPipe Model (`hand_landmarker.task`)**:
> Place Google's `hand_landmarker.task` in `app/src/main/assets/hand_landmarker.task` for offline bundling, or tap **Download Hand Model** inside the app's Dashboard / Live Gesture Studio to fetch it directly from Google MediaPipe storage into app-private files.

## Huawei Compatibility Boundary

Huawei's native OS-level Air Transfer protocol is proprietary and closed to third-party Android applications. AIRLINK X does **not** claim compatibility with Huawei's proprietary protocol; instead, it delivers a comparable workflow (`Open Palm -> Closed Fist -> Move -> Open Palm`) over AIRLINK X's independent AES-256-GCM encrypted LAN protocol and Universal Browser Receiver.
