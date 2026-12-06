# Testing

## Automated (no Minecraft needed)

```bash
./gradlew -p engine check
```

* `core`: protocol/codec round trips, replay window, jitter buffer, VAD, resampler, router (proximity,
  whisper, groups, channels, broadcast, spectate, mute/deafen, volumes, occlusion), DDA raycasts + occlusion
  service, group manager.
* `codec-jvm` / `codec-opus4j`: Opus round trips, PLC/FEC, native/JVM interoperability (native tests skip
  where the opus4j natives do not load).
* `server`: `EndToEndTest` / `OcclusionAndSpectateTest` run whole servers + clients in-process on a fake clock
  and a simulated lossy/jittery network; `UdpLoopbackTest` uses real sockets and threads.
* `server-web`: `WebBridgeTest` runs Netty + real WebRTC on loopback with a webrtc-java peer as the browser.
* detekt (incl. the project rule *one class per file*) runs as part of `check` in every build.

Mods and plugin: `cd mod && ./gradlew buildAll` and `cd paper && ./gradlew buildAll` compile every
version/loader and run detekt on the shared sources.

## Manual smoke test

Dev run dirs are pre-configured: peaceful, no monsters, client master volume 0 (`mod/run/*`).

1. Server: `cd mod && ./gradlew :26.2.x-fabric:runServer` (or `:26.2.x-neoforge:runServer`), or drop
   `paper/versions/26.2/build/libs/vox-paper-26.2-*.jar` into a Paper/Folia `plugins/` folder.
2. Client(s): `./gradlew :26.2.x-fabric:runClient -PvoxQuickPlay=127.0.0.1:25599` (NeoForge:
   `:26.2.x-neoforge:runClient`). Expected in the client log: `Voice connection: CONNECTED`.
3. Two clients within 48 blocks: hold **V**, the other side hears you positionally; the HUD lists speakers.
4. Whisper: hold **B** with **V**; range shrinks to 12 blocks. **M** toggles mute, **G** toggles group-only talk.
5. Wall: put 2+ stone blocks between the players; voice muffles within ~150 ms. `/vox occlusion set stone 1`
   then re-sample makes it silent; `/vox occlusion list` shows the table.
6. `/vox mute <player>` silences that player for everyone; `/vox status` shows counts.
7. Web: set `web.enabled` in `vox-server.json`, restart, `/vox web`, open the link in Chrome/Edge, Connect.
   Type a player name in *Spectate* to hear through their ears; *Stand here* places you in the world; hold **T**
   to talk (microphone needs https or localhost).

Verified 2026-09-13 on this workstation: Fabric 26.2 client ↔ Paper 26.2 plugin, Fabric client ↔ Fabric
dedicated server, NeoForge 26.2 client ↔ Fabric server (voice CONNECTED over real UDP), browser dev page ↔ Paper
web bridge (DataChannel + AES-GCM handshake, control messages).
