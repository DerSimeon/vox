# Vox

Proximity voice chat for Minecraft with groups, channels, block dampening, moderation and a browser bridge for
admins. Fabric + NeoForge mods, a Paper/Folia plugin for unmodded servers, and a platform-independent voice engine
that is tested without Minecraft.

| Part | What | Targets |
|---|---|---|
| `engine/` | Voice engine: protocol, Opus, jitter/VAD, routing (SFU), occlusion, groups, UDP server/client, web bridge | pure JVM, Java 21 bytecode |
| `mod/` | Client + server mod (Architectury API for events, loader-native networking) | Fabric & NeoForge, Minecraft 1.21.11, 26.2 and 26.3 |
| `paper/` | Server-side plugin (players still need the client mod), Folia-safe, commands via Polyglot | Paper/Folia 1.21.11, 26.2 and 26.3 |

## Build

```bash
./gradlew -p engine check        # engine tests + detekt
cd mod && ./gradlew buildAll     # mod jars -> mod/build/libs/0.1.0/
cd paper && ./gradlew buildAll   # plugin jars -> paper/versions/*/build/libs/
```

JDK 21 and 25 are needed (Foojay toolchains download them). Kotlin stdlib is shaded, so players do not need
Fabric Language Kotlin / Kotlin for Forge.

## Features

* Positional proximity voice (48 blocks, whisper 12), configurable falloff curves.
* Ad-hoc groups (password, isolated) and admin channels with permission gates.
* Block dampening computed server-side from a material table (`/vox occlusion …`), Paper-controllable.
* Moderation: server mutes, per-pair volumes, admin spectate, events + `VoxApi` for addons (recording, custom
  audio sources such as radios).
* Web bridge: `/vox web` hands out a one-time link; a browser can listen through any player, stand at a virtual
  position or broadcast — WebRTC DataChannel carrying the same encrypted packet protocol. Linux servers need the
  PulseAudio client library installed (`apt install libpulse0`); no sound server has to run.
* Everything on the wire is AES-128-GCM sealed with a per-session key exchanged over the game connection.

Docs: [protocol](docs/protocol.md), [web signaling](docs/signaling.md), [testing](docs/testing.md).
Configuration lives in `config/vox-server.json` (mods) / `plugins/Vox/vox-server.json` (Paper) and
`config/vox-client.json`.

## Addon API

`lol.simeon.vox:vox-api` on Maven Central. Use it as `compileOnly` and do not shade it: at runtime the classes come
from Vox itself.

```kotlin
compileOnly("lol.simeon.vox:vox-api:0.1.0")
```

Paper: add `depend: [Vox]` (`plugin.yml`) or a `Vox` server dependency (`paper-plugin.yml`), then
`server.servicesManager.load(VoxApi::class.java)`. Client mods that want a talk key (e.g. a radio) use
`lol.simeon.vox.mod.api.VoxClientApi.addTalkTrigger`.

## Keys (client)

`V` push to talk · `B` whisper · `M` mute microphone · `G` group-only talk. Rebind under *Vox Voice Chat*.

## License

MIT.
