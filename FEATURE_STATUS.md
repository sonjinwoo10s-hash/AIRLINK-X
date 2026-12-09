# AIRLINK X — Feature Status & Platform Honesty Report

| Feature | Status | Notes & Platform Boundary |
|---|---|---|
| Static & Temporal Gesture Classifier (18 gestures, Grabshot, Air Transfer sequence, Swipe, Hand-loss, EMA smoothing, cooldowns) | **IMPLEMENTED AND TESTED** | Verified by `GestureEngineUnitTest`. |
| Action Conflict Resolution, Double-Recognition, Hold/Release & Profile Rules (7 built-in profiles + JSON import/export) | **IMPLEMENTED AND TESTED** | Verified by `GestureEngineUnitTest` and `AirLinkRobolectricIntegrationTest` with Room. |
| Security (Short-lived pairing tokens, 5-attempt rate limit, AES-256-GCM frames + EOF, SHA-256, path sanitization, QR payload) | **IMPLEMENTED AND TESTED** | Verified by `SecurityAndTransferUnitTest`. |
| Encrypted Chunked LAN Transfer (256 KB AES-256-GCM framing, SHA-256 verify) & Embedded HTTP Browser Receiver | **IMPLEMENTED AND TESTED** | Verified over loopback TCP & HTTP sockets in `AirLinkRobolectricIntegrationTest`; physical multi-device Wi-Fi throughput & NSD multicast discovery still require two real devices. |
| Air Pointer (Calibration, Smoothing, Pinch Click, Drag-and-Drop) & Accessibility Service | **IMPLEMENTED WITH PLATFORM LIMITATIONS** | Controller math/click/drag tested in `GestureEngineUnitTest`; external app dispatch requires user opt-in in Android Accessibility Settings and is blocked on protected windows. |
| Bilingual Arabic (RTL) & English (LTR) Adaptive UI (18 screens) | **IMPLEMENTED AND TESTED** | Verified by `AirLinkRobolectricIntegrationTest` (Compose + Robolectric). |
| CameraX + MediaPipe 21-Landmark Live Front Camera Tracking & On-Demand Model Manager | **IMPLEMENTED — PHYSICAL DEVICE TEST REQUIRED** | Missing-model honesty check tested in `AirLinkRobolectricIntegrationTest`; live camera tracking requires physical device hardware and `hand_landmarker.task`. |
| Air Screen (Screenshot & Screen Recording via MediaProjection) | **IMPLEMENTED WITH PLATFORM LIMITATIONS** | Android mandates explicit user consent dialog per session and a visible foreground notification; silent capture is impossible. |
| Wi-Fi Direct & Bluetooth Discovery / Small-File Fallback | **IMPLEMENTED WITH PLATFORM LIMITATIONS** | Subject to device hardware and Android 12+/13+ runtime permissions (`NEARBY_WIFI_DEVICES`, `BLUETOOTH_CONNECT/SCAN`). |
| WebRTC Cross-Network Relay | **IMPLEMENTED WITH PLATFORM LIMITATIONS** | Companion Node.js signaling server generated in `/companion-server/`; full cross-NAT relay requires hosting that server with TLS certificates. |
| Native Huawei Proprietary Air Transfer Protocol Interop | **NOT SUPPORTED BY THE AVAILABLE PLATFORM** | Closed OS-level Huawei protocol is unavailable to third-party apps; replaced by AIRLINK X's open encrypted protocol. |
