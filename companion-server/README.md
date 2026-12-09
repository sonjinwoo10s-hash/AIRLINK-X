# AIRLINK X Companion Server (WebRTC Signaling & HTTPS Relay)

This optional Node.js server complements AIRLINK X's built-in LAN HTTP Browser Receiver when sender and receiver are on **different networks** or when browsers require **HTTPS** (`https://` / `wss://`).

## Quick Start

```bash
cd companion-server
npm install
PORT=8443 npm start
```

For HTTPS/WSS (recommended for production and mobile camera/WebRTC permissions):

```bash
TLS_KEY_PATH=/path/to/privkey.pem TLS_CERT_PATH=/path/to/fullchain.pem PORT=8443 npm start
```

## Notes
- For same-Wi-Fi / hotspot transfers, **no companion server is required** — AIRLINK X's embedded `BrowserReceiverServer` runs directly inside the Android app.
- Never hardcode production TLS keys or private credentials in the Android repository.
