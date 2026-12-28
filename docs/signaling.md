# Web bridge: signaling contract

The web bridge (`engine/server-web`) is the server side for browser clients. The real web frontend is a
separate project; the developer page under `/` (`vox.js`) is the reference client for this contract.

## Getting a session

1. An admin runs `/vox web` in game (or on the console). Vox replies with `https://host:port/#token=<token>`.
   Tokens are random 192-bit, single-use, valid for `web.tokenTtlSeconds` (default 300 s) and carry a snapshot
   of the issuer's Vox permissions.
2. The page opens `wss://host:port/ws` (or `ws://` when the bridge runs without TLS; browsers only allow
   microphone access on `https` or `localhost`).

## WebSocket frames

* **Text frames** are JSON signaling objects with a `type` field.
* **Binary frames** are control messages exactly as in [protocol.md](protocol.md) (one message per frame),
  in both directions. The page sends `ClientHello` right after `welcome`; the server answers `ServerInfo` with
  the session id and AES key used for the DataChannel datagrams.

### Client to server (JSON)

| type | fields | notes |
|---|---|---|
| `auth` | `token` | must be the first message |
| `offer` | `sdp` | after `welcome`; the browser owns the offer and creates the DataChannel |
| `ice` | `candidate`, `sdpMid`, `sdpMLineIndex` | trickle ICE |

### Server to client (JSON)

| type | fields | notes |
|---|---|---|
| `welcome` | `participant`, `name`, `permissions[]` | authenticated |
| `answer` | `sdp` | |
| `ice` | `candidate`, `sdpMid`, `sdpMLineIndex` | |
| `state` | `connection` | peer-connection state (`CONNECTED`, `FAILED`, ...) |
| `error` | `message` | |

## DataChannel

Label `vox`, `{ ordered: false, maxRetransmits: 0 }`, binary messages = Vox datagrams (AES-GCM sealed, see
protocol.md). The browser sends `Hello` once the channel opens and gets `HelloAck`; from then on it is a normal
participant: `VoiceUp` frames are routed like any player's, `VoiceDown` frames arrive with gain/position metadata.

## Web-only control messages

`WebSpectate(uuid)` hear exactly what that player hears plus their own voice (category SPECTATE, needs
`vox.admin.spectate`); `WebVirtualPosition(world, x, y, z)` stand somewhere in the world as a positional
participant; `WebBroadcast(true)` talk to everyone (category GLOBAL, needs `vox.global`).

## Server configuration (`vox-server.json` → `web`)

```json
"web": {
  "enabled": true,
  "bindAddress": "0.0.0.0",
  "port": 24455,
  "publicHost": "play.example.org",
  "tlsCertChainPem": "/etc/letsencrypt/live/play.example.org/fullchain.pem",
  "tlsPrivateKeyPem": "/etc/letsencrypt/live/play.example.org/privkey.pem",
  "stunServers": [],
  "udpPortMin": 24460,
  "udpPortMax": 24480,
  "devPage": true,
  "tokenTtlSeconds": 300
}
```

Open TCP `port` and UDP `udpPortMin..udpPortMax` on the firewall. On first enable the server downloads
`webrtc-java` and the natives for its platform (~10 MB) from Maven Central into `vox-web-libs/` (mods) or
`plugins/Vox/web-libs/` (Paper), verifying SHA-256 checksums.
