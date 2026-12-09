const http = require("http");
const https = require("https");
const fs = require("fs");
const path = require("path");
const { WebSocketServer } = require("ws");

const PORT = Number(process.env.PORT || 8443);
const TLS_KEY = process.env.TLS_KEY_PATH;
const TLS_CERT = process.env.TLS_CERT_PATH;

const requestHandler = (req, res) => {
  if (req.url === "/health") {
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ ok: true, rooms: rooms.size }));
    return;
  }
  const htmlPath = path.join(__dirname, "public", "index.html");
  fs.readFile(htmlPath, (err, data) => {
    if (err) {
      res.writeHead(500);
      res.end("Receiver UI missing");
      return;
    }
    res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
    res.end(data);
  });
};

const server =
  TLS_KEY && TLS_CERT && fs.existsSync(TLS_KEY) && fs.existsSync(TLS_CERT)
    ? https.createServer(
        { key: fs.readFileSync(TLS_KEY), cert: fs.readFileSync(TLS_CERT) },
        requestHandler
      )
    : http.createServer(requestHandler);

const wss = new WebSocketServer({ server });
const rooms = new Map(); // roomId -> Set<WebSocket>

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
      joinedRoom = msg.room.slice(0, 64);
      if (!rooms.has(joinedRoom)) rooms.set(joinedRoom, new Set());
      rooms.get(joinedRoom).add(ws);
      ws.send(JSON.stringify({ type: "joined", room: joinedRoom }));
      return;
    }
    if (joinedRoom && rooms.has(joinedRoom)) {
      for (const peer of rooms.get(joinedRoom)) {
        if (peer !== ws && peer.readyState === 1) {
          peer.send(JSON.stringify(msg));
        }
      }
    }
  });

  ws.on("close", () => {
    if (joinedRoom && rooms.has(joinedRoom)) {
      const set = rooms.get(joinedRoom);
      set.delete(ws);
      if (set.size === 0) rooms.delete(joinedRoom);
    }
  });
});

server.listen(PORT, () => {
  const proto = TLS_KEY && TLS_CERT ? "https" : "http";
  console.log(`AIRLINK X Companion Server listening on ${proto}://0.0.0.0:${PORT}`);
});
