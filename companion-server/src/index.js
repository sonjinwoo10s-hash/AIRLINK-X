const http = require("http");
const https = require("https");
const fs = require("fs");
const path = require("path");
const crypto = require("crypto");
const { WebSocketServer } = require("ws");

const PORT = Number(process.env.COMPANION_PORT || process.env.PORT || 8443);
const TLS_KEY = process.env.TLS_KEY_PATH || "";
const TLS_CERT = process.env.TLS_CERT_PATH || "";
const CORS_ORIGIN = process.env.CORS_ORIGIN || "*";
const MAX_ROOM_PEERS = Math.max(2, Number(process.env.MAX_ROOM_PEERS || 8));
const SHARED_SECRET = (process.env.COMPANION_SHARED_SECRET || "").trim();

const rooms = new Map(); // roomId -> Set<WebSocket>
const publicDir = path.join(__dirname, "..", "public");

function safeEqual(a, b) {
  const bufA = Buffer.from(String(a), "utf8");
  const bufB = Buffer.from(String(b), "utf8");
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

const requestHandler = (req, res) => {
  res.setHeader("Access-Control-Allow-Origin", CORS_ORIGIN);
  res.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");

  if (req.method === "OPTIONS") {
    res.writeHead(204);
    res.end();
    return;
  }

  if (req.url === "/health") {
    res.writeHead(200, { "Content-Type": "application/json; charset=utf-8" });
    res.end(
      JSON.stringify({
        ok: true,
        service: "airlinkx-companion-server",
        rooms: rooms.size,
        tlsEnabled: Boolean(TLS_KEY && TLS_CERT && fs.existsSync(TLS_KEY) && fs.existsSync(TLS_CERT)),
      })
    );
    return;
  }

  const htmlPath = path.join(publicDir, "index.html");
  fs.readFile(htmlPath, (err, data) => {
    if (err) {
      res.writeHead(500, { "Content-Type": "text/plain; charset=utf-8" });
      res.end("Companion Receiver UI missing");
      return;
    }
    res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
    res.end(data);
  });
};

const useTls = TLS_KEY && TLS_CERT && fs.existsSync(TLS_KEY) && fs.existsSync(TLS_CERT);
const server = useTls
  ? https.createServer(
      { key: fs.readFileSync(TLS_KEY), cert: fs.readFileSync(TLS_CERT) },
      requestHandler
    )
  : http.createServer(requestHandler);

const wss = new WebSocketServer({ server });

wss.on("connection", (ws) => {
  let joinedRoom = null;

  ws.on("message", (raw) => {
    let msg;
    try {
      msg = JSON.parse(raw.toString());
    } catch {
      return;
    }

    if (msg.type === "join" && typeof msg.room === "string") {
      if (SHARED_SECRET && !safeEqual(msg.secret || "", SHARED_SECRET)) {
        ws.send(JSON.stringify({ type: "error", code: "UNAUTHORIZED", message: "Invalid companion secret" }));
        ws.close(4001, "Unauthorized");
        return;
      }

      const roomId = msg.room.trim().slice(0, 64);
      if (!roomId) return;

      if (!rooms.has(roomId)) {
        rooms.set(roomId, new Set());
      }
      const peers = rooms.get(roomId);
      if (peers.size >= MAX_ROOM_PEERS && !peers.has(ws)) {
        ws.send(JSON.stringify({ type: "error", code: "ROOM_FULL", message: "Room capacity reached" }));
        return;
      }

      joinedRoom = roomId;
      peers.add(ws);
      ws.send(JSON.stringify({ type: "joined", room: joinedRoom, peerCount: peers.size }));
      return;
    }

    if (joinedRoom && rooms.has(joinedRoom)) {
      const payload = JSON.stringify(msg);
      for (const peer of rooms.get(joinedRoom)) {
        if (peer !== ws && peer.readyState === 1) {
          peer.send(payload);
        }
      }
    }
  });

  ws.on("close", () => {
    if (joinedRoom && rooms.has(joinedRoom)) {
      const peers = rooms.get(joinedRoom);
      peers.delete(ws);
      if (peers.size === 0) {
        rooms.delete(joinedRoom);
      }
    }
  });
});

server.listen(PORT, () => {
  const proto = useTls ? "https" : "http";
  console.log(`AIRLINK-X Companion Server listening on ${proto}://0.0.0.0:${PORT}`);
});

module.exports = { server, wss };
