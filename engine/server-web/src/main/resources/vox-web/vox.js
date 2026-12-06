// Vox web bridge developer page. Implements the Vox wire protocol in the browser:
//   - JSON signaling + binary control messages over the WebSocket (see docs/signaling.md)
//   - Vox datagrams (AES-GCM sealed, see docs/protocol.md) over an unordered/unreliable DataChannel
//   - Opus via WebCodecs, spatial playback via WebAudio PannerNodes
// Chrome/Edge (WebCodecs + MediaStreamTrackProcessor). Not a product UI; the real frontend lives elsewhere.
'use strict';

const $ = (id) => document.getElementById(id);
const log = (...a) => { const el = $('log'); el.textContent += a.join(' ') + '\n'; el.scrollTop = el.scrollHeight; };
const enc = new TextEncoder(), dec = new TextDecoder();

// ---- binary helpers ------------------------------------------------------------------------------------------
class Writer {
  constructor(size = 4096) { this.buf = new ArrayBuffer(size); this.dv = new DataView(this.buf); this.pos = 0; }
  u8(v) { this.dv.setUint8(this.pos, v); this.pos += 1; return this; }
  u16(v) { this.dv.setUint16(this.pos, v); this.pos += 2; return this; }
  i32(v) { this.dv.setInt32(this.pos, v); this.pos += 4; return this; }
  i64(v) { this.dv.setBigInt64(this.pos, BigInt(v)); this.pos += 8; return this; }
  f32(v) { this.dv.setFloat32(this.pos, v); this.pos += 4; return this; }
  f64(v) { this.dv.setFloat64(this.pos, v); this.pos += 8; return this; }
  bytes(b) { new Uint8Array(this.buf, this.pos, b.length).set(b); this.pos += b.length; return this; }
  str(s) { const b = enc.encode(s); return this.u16(b.length).bytes(b); }
  opt(v, f) { if (v == null) return this.u8(0); this.u8(1); f(v); return this; }
  uuid(u) { const h = u.replace(/-/g, ''); for (let i = 0; i < 16; i++) this.u8(parseInt(h.substr(i * 2, 2), 16)); return this; }
  done() { return new Uint8Array(this.buf, 0, this.pos); }
}
class Reader {
  constructor(u8) { this.u8a = u8; this.dv = new DataView(u8.buffer, u8.byteOffset, u8.byteLength); this.pos = 0; }
  get remaining() { return this.u8a.length - this.pos; }
  u8() { return this.dv.getUint8(this.pos++); }
  u16() { const v = this.dv.getUint16(this.pos); this.pos += 2; return v; }
  i32() { const v = this.dv.getInt32(this.pos); this.pos += 4; return v; }
  i64() { const v = this.dv.getBigInt64(this.pos); this.pos += 8; return v; }
  f32() { const v = this.dv.getFloat32(this.pos); this.pos += 4; return v; }
  bytes(n) { const v = this.u8a.subarray(this.pos, this.pos + n); this.pos += n; return v; }
  str() { return dec.decode(this.bytes(this.u16())); }
  bool() { return this.u8() !== 0; }
  opt(f) { return this.u8() === 0 ? null : f(); }
  uuid() { const b = this.bytes(16); const h = [...b].map((x) => x.toString(16).padStart(2, '0')).join(''); return `${h.substr(0, 8)}-${h.substr(8, 4)}-${h.substr(12, 4)}-${h.substr(16, 4)}-${h.substr(20)}`; }
}

// ---- control messages (ControlCodec) --------------------------------------------------------------------------
const Control = {
  clientHello: (version) => new Writer().u8(32).u16(1).str(version).done(),
  groupLeave: () => new Writer().u8(35).done(),
  webSpectate: (uuid) => { const w = new Writer().u8(64); if (uuid) w.u8(1).uuid(uuid); else w.u8(0); return w.done(); },
  webVirtualPosition: (world, x, y, z) => new Writer().u8(65).str(world).f64(x).f64(y).f64(z).done(),
  webBroadcast: (on) => new Writer().u8(66).u8(on ? 1 : 0).done(),
  decode(u8) {
    const r = new Reader(u8);
    const id = r.u8();
    switch (id) {
      case 1: return { type: 'ServerInfo', sessionId: r.i32(), secret: r.bytes(r.u8()).slice(), voiceHost: r.str(), voicePort: r.u16(), participant: r.i32(),
        maxDistance: r.f32(), whisperDistance: r.f32(), keepaliveMs: r.i32(), timeoutMs: r.i32(), groups: r.bool(), occlusion: r.bool(), showSpeakers: r.bool(), serverVersion: r.str() };
      case 2: return { type: 'ParticipantInfo', participant: r.i32(), uuid: r.opt(() => r.uuid()), name: r.str(), muted: r.bool(), group: r.opt(() => r.i32()) };
      case 3: return { type: 'ParticipantRemoved', participant: r.i32() };
      case 6: return { type: 'SelfState', group: r.opt(() => r.i32()), channels: Array.from({ length: r.u16() }, () => r.str()), muted: r.bool(), canTalk: r.bool(), canWhisper: r.bool(), canCreateGroups: r.bool(), isAdmin: r.bool() };
      case 8: return { type: 'Notice', level: r.u8(), text: r.str() };
      case 9: return { type: 'Disconnect', reason: r.str() };
      default: return { type: 'Other', id };
    }
  },
};
// ---- datagrams (PacketCodec) ----------------------------------------------------------------------------------
const MAGIC = 0x5658, VERSION = 1, HEADER = 12;
const T = { HELLO: 1, HELLO_ACK: 2, PING: 3, PONG: 4, KEEPALIVE: 5, VOICE_UP: 6, VOICE_DOWN: 7, BYE: 8 };

class SessionCrypto {
  constructor(sessionId, secret) { this.sessionId = sessionId; this.seq = 0; this.keyPromise = crypto.subtle.importKey('raw', secret, 'AES-GCM', false, ['encrypt', 'decrypt']); }
  nonce(seq, direction, type) { return new Writer(12).i32(this.sessionId).i32(seq).u8(direction).u8(type).u16(0).done(); }
  header(type, seq) { return new Writer(HEADER).u16(MAGIC).u8(VERSION).u8(type).i32(this.sessionId).i32(seq).done(); }
  async seal(type, body) {
    const key = await this.keyPromise;
    const seq = this.seq++;
    const header = this.header(type, seq);
    const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv: this.nonce(seq, 0, type), additionalData: header, tagLength: 128 }, key, body));
    const out = new Uint8Array(HEADER + ct.length); out.set(header); out.set(ct, HEADER);
    return out;
  }
  async open(u8) {
    if (u8.length < HEADER + 16) return null;
    const r = new Reader(u8);
    if (r.u16() !== MAGIC || r.u8() !== VERSION) return null;
    const type = r.u8(), sessionId = r.i32(), seq = r.i32();
    if (sessionId !== this.sessionId) return null;
    const key = await this.keyPromise;
    try {
      const body = new Uint8Array(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: this.nonce(seq, 1, type), additionalData: u8.subarray(0, HEADER), tagLength: 128 }, key, u8.subarray(HEADER)));
      return { type, seq, body: new Reader(body) };
    } catch (e) { return null; }
  }
}

// ---- audio output ----------------------------------------------------------------------------------------------
// Gapless playback: each speaker owns an AudioWorklet node with a ring buffer. Starting one AudioBufferSourceNode
// per 20 ms frame (the naive approach) produces a 50 Hz click train from sub-sample start-time rounding.
const WORKLET_SRC = `
class VoxPlayer extends AudioWorkletProcessor {
  constructor() {
    super();
    this.queue = []; this.offset = 0; this.queued = 0; this.started = false; this.prime = 960 * 2;
    this.port.onmessage = (e) => {
      if (e.data === 'reset') { this.queue = []; this.offset = 0; this.queued = 0; this.started = false; return; }
      this.queue.push(e.data); this.queued += e.data.length;
      if (this.queued > 960 * 12) { const drop = this.queue.shift(); this.queued -= drop.length; this.offset = 0; } // cap latency
    };
  }
  process(inputs, outputs) {
    const out = outputs[0][0];
    if (!this.started) { if (this.queued < this.prime) { out.fill(0); return true; } this.started = true; }
    let i = 0;
    while (i < out.length) {
      const head = this.queue[0];
      if (!head) { out.fill(0, i); this.started = false; break; }
      const n = Math.min(out.length - i, head.length - this.offset);
      out.set(head.subarray(this.offset, this.offset + n), i);
      i += n; this.offset += n; this.queued -= n;
      if (this.offset >= head.length) { this.queue.shift(); this.offset = 0; }
    }
    return true;
  }
}
registerProcessor('vox-player', VoxPlayer);
`;
let workletReady = null;
function ensureWorklet(ctx) {
  if (!workletReady) workletReady = ctx.audioWorklet.addModule(URL.createObjectURL(new Blob([WORKLET_SRC], { type: 'application/javascript' })));
  return workletReady;
}

class SpeakerOut {
  constructor(ctx, id) {
    this.ctx = ctx; this.id = id; this.lastAt = 0;
    this.gain = ctx.createGain();
    this.panner = ctx.createPanner();
    this.panner.panningModel = 'HRTF'; this.panner.distanceModel = 'linear'; this.panner.refDistance = 1e6; this.panner.maxDistance = 1e7; // server supplies the gain
    this.gain.connect(this.panner).connect(ctx.destination);
    this.node = new AudioWorkletNode(ctx, 'vox-player', { numberOfInputs: 0, numberOfOutputs: 1, outputChannelCount: [1] });
    this.node.connect(this.gain);
    this.decoder = new AudioDecoder({ output: (d) => this.play(d), error: (e) => log('decoder', this.id, e.message) });
    this.decoder.configure({ codec: 'opus', sampleRate: 48000, numberOfChannels: 1 });
  }
  push(pkt) {
    this.gain.gain.setTargetAtTime(pkt.gain, this.ctx.currentTime, 0.02);
    const p = this.panner;
    if (pkt.positional) { p.positionX.value = pkt.x; p.positionY.value = pkt.y; p.positionZ.value = pkt.z; }
    else { const l = this.ctx.listener; p.positionX.value = l.positionX.value; p.positionY.value = l.positionY.value; p.positionZ.value = l.positionZ.value; }
    if (performance.now() - this.lastAt > 300) this.node.port.postMessage('reset'); // new talk burst: re-prime
    this.decoder.decode(new EncodedAudioChunk({ type: 'key', timestamp: pkt.seq * 20000, duration: 20000, data: pkt.opus }));
    this.lastAt = performance.now();
  }
  play(audio) {
    const f32 = new Float32Array(audio.numberOfFrames);
    audio.copyTo(f32, { planeIndex: 0, format: 'f32-planar' });
    audio.close();
    this.node.port.postMessage(f32, [f32.buffer]);
  }
  close() { try { this.decoder.close(); } catch (e) { /* */ } this.node.disconnect(); this.gain.disconnect(); }
}

// ---- session ---------------------------------------------------------------------------------------------------
class VoxWeb {
  constructor() {
    this.participants = new Map(); this.speakers = new Map(); this.self = null; this.info = null; this.crypto = null; this.dc = null; this.pc = null;
    this.talking = false; this.voiceSeq = 0; this.timers = [];
  }
  async connect() {
    const token = new URLSearchParams(location.hash.slice(1)).get('token');
    if (!token) { log('no #token=... in the URL'); return; }
    this.ctx = new AudioContext({ sampleRate: 48000 });
    await ensureWorklet(this.ctx);
    const url = `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`;
    this.ws = new WebSocket(url); this.ws.binaryType = 'arraybuffer';
    this.ws.onopen = () => { $('status').textContent = 'authenticating'; this.ws.send(JSON.stringify({ type: 'auth', token })); };
    this.ws.onclose = () => this.teardown('websocket closed');
    this.ws.onmessage = (ev) => (typeof ev.data === 'string' ? this.onSignal(JSON.parse(ev.data)) : this.onControl(new Uint8Array(ev.data)));
    this.setButtons(true);
  }
  setButtons(connected) {
    $('connect').disabled = connected; $('disconnect').disabled = !connected;
    for (const id of ['spectateBtn', 'stopSpectateBtn', 'posBtn', 'ptt', 'broadcast']) $(id).disabled = !connected;
  }
  async onSignal(m) {
    switch (m.type) {
      case 'welcome': log('welcome', m.name, 'permissions', m.permissions.join(',')); $('status').textContent = `authenticated as ${m.name}`; this.ws.send(Control.clientHello('vox-web-dev')); break;
      case 'answer': await this.pc.setRemoteDescription({ type: 'answer', sdp: m.sdp }); break;
      case 'ice': await this.pc.addIceCandidate({ candidate: m.candidate, sdpMid: m.sdpMid, sdpMLineIndex: m.sdpMLineIndex }); break;
      case 'state': log('peer connection', m.connection); break;
      case 'error': log('error:', m.message); break;
    }
  }
  async onControl(u8) {
    const m = Control.decode(u8);
    switch (m.type) {
      case 'ServerInfo': this.info = m; this.crypto = new SessionCrypto(m.sessionId, m.secret); log('session', m.sessionId, 'participant', m.participant, 'server', m.serverVersion); await this.openRtc(); break;
      case 'ParticipantInfo': this.participants.set(m.participant, m); this.renderParticipants(); break;
      case 'ParticipantRemoved': this.participants.delete(m.participant); this.renderParticipants(); break;
      case 'SelfState': this.self = m; log('self: talk', m.canTalk, 'admin', m.isAdmin); break;
      case 'Notice': log(['info', 'warn', 'error'][m.level] + ':', m.text); break;
      case 'Disconnect': log('server closed session:', m.reason); this.teardown(m.reason); break;
    }
  }
  renderParticipants() {
    $('participants').textContent = [...this.participants.values()].map((p) => `${p.name}${p.muted ? ' (muted)' : ''}`).join(', ') || '-';
  }
  async openRtc() {
    this.pc = new RTCPeerConnection({});
    this.pc.onicecandidate = (e) => e.candidate && this.ws.send(JSON.stringify({ type: 'ice', candidate: e.candidate.candidate, sdpMid: e.candidate.sdpMid, sdpMLineIndex: e.candidate.sdpMLineIndex }));
    this.dc = this.pc.createDataChannel('vox', { ordered: false, maxRetransmits: 0 });
    this.dc.binaryType = 'arraybuffer';
    this.dc.onopen = () => this.onChannelOpen();
    this.dc.onmessage = (e) => this.onDatagram(new Uint8Array(e.data));
    const offer = await this.pc.createOffer();
    await this.pc.setLocalDescription(offer);
    this.ws.send(JSON.stringify({ type: 'offer', sdp: offer.sdp }));
  }
  async send(type, body) { if (this.dc && this.dc.readyState === 'open') this.dc.send(await this.crypto.seal(type, body)); }
  async onChannelOpen() {
    log('datachannel open, sending Hello');
    $('status').textContent = 'voice connecting';
    this.send(T.HELLO, new Writer().u16(1).i64(Date.now()).done());
    this.timers.push(setInterval(() => this.send(T.KEEPALIVE, new Uint8Array(0)), this.info.keepaliveMs));
    this.timers.push(setInterval(() => this.send(T.PING, new Writer().i64(Date.now()).done()), 2000));
    this.timers.push(setInterval(() => this.renderSpeakers(), 250));
    await this.openMicrophone();
  }
  async onDatagram(u8) {
    const p = await this.crypto.open(u8); if (!p) return;
    switch (p.type) {
      case T.HELLO_ACK: $('status').textContent = 'voice connected'; log('voice connected'); break;
      case T.PONG: this.rtt = Date.now() - Number(p.body.i64()); break;
      case T.VOICE_DOWN: {
        const speaker = p.body.i32(), seq = p.body.i32(), cat = p.body.u8(), gain = p.body.f32();
        const positional = (cat & 0x80) !== 0; // top bit = positional, low 7 bits = category id
        const x = positional ? p.body.f32() : 0, y = positional ? p.body.f32() : 0, z = positional ? p.body.f32() : 0;
        const opus = p.body.bytes(p.body.u16()).slice();
        let out = this.speakers.get(speaker);
        if (!out) { out = new SpeakerOut(this.ctx, speaker); this.speakers.set(speaker, out); }
        out.push({ seq, gain, positional, x, y, z, opus });
        break;
      }
      case T.BYE: this.teardown('server bye'); break;
    }
  }
  renderSpeakers() {
    const now = performance.now();
    $('speakers').innerHTML = [...this.speakers.entries()].filter(([, s]) => now - s.lastAt < 300).map(([id]) => `<span>${this.name(id)}</span>`).join('');
    if (this.rtt != null) $('status').textContent = `voice connected, rtt ${this.rtt} ms`;
  }
  name(id) { const p = this.participants.get(id); return p ? p.name : `#${id}`; }
  async openMicrophone() {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, sampleRate: 48000, echoCancellation: true, noiseSuppression: true } });
      const track = stream.getAudioTracks()[0];
      this.encoder = new AudioEncoder({ output: (chunk) => this.onEncoded(chunk), error: (e) => log('encoder', e.message) });
      this.encoder.configure({ codec: 'opus', sampleRate: 48000, numberOfChannels: 1, bitrate: 40000, opus: { frameDuration: 20000, usedtx: false, useinbandfec: true, application: 'voip' } });
      const reader = new MediaStreamTrackProcessor({ track }).readable.getReader();
      this.micTrack = track;
      (async () => {
        for (;;) {
          const { value, done } = await reader.read(); if (done) break;
          if (this.talking && this.encoder.state === 'configured') this.encoder.encode(value);
          value.close();
        }
      })();
      log('microphone open');
    } catch (e) { log('microphone unavailable:', e.message, '(needs https or localhost, Chrome/Edge)'); }
  }
  onEncoded(chunk) {
    const opus = new Uint8Array(chunk.byteLength); chunk.copyTo(opus);
    const flags = $('whisper').checked ? 1 : 0;
    this.send(T.VOICE_UP, new Writer(opus.length + 16).i32(this.voiceSeq++).u8(flags).u16(opus.length).bytes(opus).done());
  }
  setTalking(on) { if (this.talking === on) return; this.talking = on; $('ptt').classList.toggle('on', on); if (on && this.ctx) this.ctx.resume(); }
  control(u8) { if (this.ws && this.ws.readyState === 1) this.ws.send(u8); }
  spectate(target) {
    const byName = [...this.participants.values()].find((p) => p.name.toLowerCase() === target.toLowerCase());
    const uuid = byName ? byName.uuid : target;
    this.control(Control.webSpectate(uuid || null));
  }
  virtualPosition(world, x, y, z) {
    this.control(Control.webVirtualPosition(world, x, y, z));
    if (this.ctx) { this.ctx.listener.positionX.value = x; this.ctx.listener.positionY.value = y; this.ctx.listener.positionZ.value = z; }
  }
  teardown(reason) {
    log('disconnected:', reason);
    this.timers.forEach(clearInterval); this.timers = [];
    this.send(T.BYE, new Uint8Array([0]));
    try { this.dc && this.dc.close(); this.pc && this.pc.close(); this.ws && this.ws.close(); } catch (e) { /* */ }
    this.speakers.forEach((s) => s.close()); this.speakers.clear();
    if (this.micTrack) this.micTrack.stop();
    if (this.encoder) try { this.encoder.close(); } catch (e) { /* */ }
    $('status').textContent = 'disconnected'; this.setButtons(false);
  }
}

const vox = new VoxWeb();
$('connect').onclick = () => vox.connect();
$('disconnect').onclick = () => vox.teardown('user');
$('spectateBtn').onclick = () => vox.spectate($('spectate').value.trim());
$('stopSpectateBtn').onclick = () => vox.control(Control.webSpectate(null));
$('posBtn').onclick = () => vox.virtualPosition($('world').value, +$('px').value, +$('py').value, +$('pz').value);
let broadcasting = false;
$('broadcast').onclick = () => { broadcasting = !broadcasting; $('broadcast').classList.toggle('on', broadcasting); vox.control(Control.webBroadcast(broadcasting)); };
$('ptt').onmousedown = () => vox.setTalking(true);
$('ptt').onmouseup = $('ptt').onmouseleave = () => vox.setTalking(false);
document.addEventListener('keydown', (e) => { if (e.key === 't' && !e.repeat && e.target.tagName !== 'INPUT') vox.setTalking(true); });
document.addEventListener('keyup', (e) => { if (e.key === 't') vox.setTalking(false); });
log('ready. Open with #token=... from /vox web, then Connect.');
