# Vox wire protocol (version 1)

Two layers, both platform-independent:

| Layer | Carried by | Reliability |
|---|---|---|
| **Control messages** | Minecraft custom payload `vox:ctrl` (mods), plugin messaging `vox:ctrl` (Paper), WebSocket binary frames (web) | reliable, ordered |
| **Voice datagrams** | UDP (mods), WebRTC DataChannel `vox` unordered / `maxRetransmits: 0` (web) | unreliable |

All integers are big-endian. Strings are `u16 length + UTF-8`. Optionals are `u8 present` followed by the value. Lists are `u16 count + items`. UUIDs are 16 raw bytes.

Reference implementations: `engine/core/.../protocol/ControlCodec.kt`, `PacketCodec.kt`; browser side in `engine/server-web/src/main/resources/vox-web/vox.js`.

## Audio format

Opus, 48 kHz, mono, 20 ms frames (960 samples), VOIP mode, in-band FEC enabled. One Opus frame per datagram.

## Control messages

The body of every control payload is exactly one message: `id (u8)` followed by the fields. The mods use the loader's raw custom-payload API (no extra framing), so the Paper plugin sees identical bytes.

### Server to client

| id | Message | Fields |
|---|---|---|
| 1 | ServerInfo | `sessionId i32`, `secret u8 len + bytes` (16-byte AES key), `voiceHost str` (empty = same host as the game connection), `voicePort u16`, `participantId i32`, `maxDistance f32`, `whisperDistance f32`, `keepaliveMs i32`, `timeoutMs i32`, `groupsEnabled bool`, `occlusionEnabled bool`, `serverVersion str` |
| 2 | ParticipantInfo | `participant i32`, `player uuid?`, `name str`, `muted bool`, `group i32?` |
| 3 | ParticipantRemoved | `participant i32` |
| 4 | GroupState | `group i32`, `name str`, `owner i32?`, `isolated bool`, `hasPassword bool`, `members list<i32>` |
| 5 | GroupRemoved | `group i32` |
| 6 | SelfState | `group i32?`, `channels list<str>`, `muted bool`, `canTalk bool`, `canWhisper bool`, `canCreateGroups bool`, `isAdmin bool` |
| 7 | ChannelList | list of (`channel str`, `displayName str`, `positional bool`, `joinable bool`) |
| 8 | Notice | `level u8` (0 info, 1 warn, 2 error), `text str` |
| 9 | Disconnect | `reason str` |
| 10 | CategoryList | `u16 count`, then per category `id u8`, `name str` (stable key), `displayName str`. Sent after ChannelList on connect and again when an addon registers a category |
| 11 | CallState | `phase u8` (0 idle, 1 outgoing, 2 incoming, 3 active), `peer i32?`. Only ever sent to the two people in the call |
| 12 | CallAvatar | `headYaw f32`, `pitch f32`, `walkSpeed f32`, `crouching bool`, `skyColor i32`, `fogColor i32` (RGB), `equipment list<str>` (up to 6 item ids: head, chest, legs, feet, main hand, off hand; empty = nothing). Sent by a client in an active call about 10 times per second and relayed unchanged to the peer |

### Client to server

| id | Message | Fields |
|---|---|---|
| 32 | ClientHello | `protocolVersion u16`, `clientVersion str` |
| 33 | GroupCreate | `name str`, `password str?`, `isolated bool` |
| 34 | GroupJoin | `group i32`, `password str?` |
| 35 | GroupLeave | – |
| 36 | ChannelJoin | `channel str` |
| 37 | ChannelLeave | `channel str` |
| 38 | SetLocalVolume | `speaker i32`, `gain f32` |
| 39 | ChannelSelect | `channel str?` (target of frames flagged CHANNEL) |
| 40 | CallStart | `target i32` |
| 41 | CallAccept | – |
| 42 | CallEnd | – (hang up, cancel or decline) |
| 64 | WebSpectate | `target uuid?` (null = stop) |
| 65 | WebVirtualPosition | `world str`, `x f64`, `y f64`, `z f64` |
| 66 | WebBroadcast | `enabled bool` |

Session flow: client sends `ClientHello` once it is in-game; the server answers with `ServerInfo` (a fresh session id + key each time), then the roster (`ParticipantInfo` for everyone, `GroupState` for every group), `ChannelList` and `SelfState`.

## Voice datagrams

```
magic u16 = 0x5658 ("VX")   version u8 = 1   type u8   sessionId i32   seq i32   | AES-128-GCM(body) + 16-byte tag
```

* The 12-byte header is the GCM additional authenticated data.
* Nonce (12 bytes): `sessionId i32 | seq i32 | direction u8 | type u8 | 0x0000`, direction `0` = client to server, `1` = server to client. `seq` is a per-direction monotonic counter, so nonces never repeat within a session.
* Receivers keep a 128-packet anti-replay window per session.

| type | Name | Body |
|---|---|---|
| 1 | Hello | `protocolVersion u16`, `clientTime i64` – first packet; a valid tag proves possession of the key and binds the sender address |
| 2 | HelloAck | `serverTime i64` |
| 3 | Ping | `clientTime i64` |
| 4 | Pong | `clientTime i64`, `serverTime i64` |
| 5 | Keepalive | – (client sends one every `keepaliveMs` of silence; `timeoutMs` without packets drops the datagram path) |
| 6 | VoiceUp | `sequence i32` (speaker frame counter), `flags u8`, `opus u16 len + bytes` |
| 7 | VoiceDown | `speaker i32`, `sequence i32`, `category u8` (low 7 bits = category id, top bit `0x80` = positional), `gain f32`, `[x f32, y f32, z f32]` only when positional, `opus u16 len + bytes` |
| 8 | Bye | `reason u8` (0 normal, 1 timeout, 2 kicked, 3 server stopping, 4 protocol error) |

`VoiceUp.flags`: `0x01` whisper (reduced range), `0x02` group only (no proximity), `0x04` channel (send to the selected channel).

`VoiceDown.category`: `0` PROXIMITY, `1` GROUP, `2` CHANNEL, `3` GLOBAL, `4` SPECTATE; `16`-`127` are addon categories announced by `CategoryList`. Clients keep one volume slider per category, keyed by its name. Gain already includes distance falloff, block occlusion and server-side volume; clients apply only panning (OpenAL / WebAudio) and local per-speaker volume.

The server never decodes audio (SFU): a frame is forwarded to every listener once, with per-listener metadata.
