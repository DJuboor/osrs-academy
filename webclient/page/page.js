// The page under the client: its frame, events, files and connections (academy.web.Main and Wire call these).
"use strict";
const canvas = document.getElementById("game"), say = document.getElementById("say");
const g = canvas.getContext("2d");
let image = null, frames = 0; // in HD (gl.js) this canvas lies over the game's and has the panels alone
/** This build's own files are beside this script; config.json, asked for anew each time, is beside the page. */
const beside = document.currentScript.src.replace(/[^/]*$/, "");

/** The client's frame: 0xRRGGBB ints, low byte first, so the bytes are B G R 0 and the canvas wants R G B 255. */
function academyFrame(bytes, w, h) {
  if (!image || image.width !== w || image.height !== h) {
    canvas.width = w;
    canvas.height = h;
    image = g.createImageData(w, h);
    image.ints = new Uint32Array(image.data.buffer);
    say.remove();
  }
  const from = new Uint32Array(bytes.buffer, bytes.byteOffset, w * h), to = image.ints;
  for (let i = 0; i < to.length; i++) {
    const p = from[i];
    to[i] = 0xff000000 | (p & 0xff) << 16 | (p & 0xff00) | (p >> 16 & 0xff);
  }
  g.putImageData(image, 0, 0);
  frames++;
}

/** HD has shown a frame at [x], [y] of a window of [w] by [h]; [stale]: the panels over it are to be drawn again. */
function academyHd(x, y, w, h, stale) {
  if (glCanvas.academyAt !== x + "," + y) { glCanvas.academyAt = x + "," + y; glCanvas.style.left = x + "px"; glCanvas.style.top = y + "px"; }
  if (stale) {
    if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; }
    g.clearRect(0, 0, w, h);
    image = null;
  }
  frames++;
}

/** A panel over HD's frame: opaque 0xRRGGBB ints. */
function academyPanel(bytes, x, y, w, h) {
  const from = new Uint32Array(bytes.buffer, bytes.byteOffset, w * h), to = g.createImageData(w, h), ints = new Uint32Array(to.data.buffer);
  for (let i = 0; i < ints.length; i++) { const p = from[i]; ints[i] = 0xff000000 | (p & 0xff) << 16 | (p & 0xff00) | (p >> 16 & 0xff); }
  g.putImageData(to, x, y);
}

function academyFile(name) {
  return fetch(name === "config.json" ? name : beside + name).then((r) => {
    if (!r.ok) throw new Error(name + ": " + r.status);
    return r.arrayBuffer();
  }).then((b) => new Int8Array(b));
}

/** A world's game port: config.json's "wire" is the address, with {host}, {port} or {world} (the port less 43594) where they go. */
function academyWire(host, port, event) {
  const s = new WebSocket(wire.replace("{host}", encodeURIComponent(host)).replace("{port}", port).replace("{world}", port - 43594).replace("{origin}", location.origin.replace(/^http/, "ws")));
  s.binaryType = "arraybuffer";
  s.onopen = () => event(0, null);
  s.onmessage = (m) => event(1, new Int8Array(m.data));
  s.onclose = s.onerror = () => event(2, null);
  return s;
}
let wire = "";

/** What the client keeps between visits (academy.web.Store): "k" holds its small files by path and its cache's blocks by
 * path#number, "n" the length of each file in blocks. The first tab writes; another opened beside it only reads. */
const academyStore = {
  db: null, writes: false, puts: [], lengths: [], gone: [],
  async open() {
    navigator.locks?.request("academy-store", { ifAvailable: true }, (lock) => { this.writes = !!lock; return lock && new Promise(() => {}); });
    this.db = await new Promise((yes, no) => {
      const r = indexedDB.open("academy", 1);
      r.onupgradeneeded = () => { r.result.createObjectStore("k"); r.result.createObjectStore("n"); };
      r.onsuccess = () => yes(r.result);
      r.onerror = () => no(r.error);
    });
    navigator.storage?.persist?.();
    const t = this.db.transaction(["k", "n"]), ask = (r) => new Promise((yes, no) => { r.onsuccess = () => yes(r.result); r.onerror = () => no(r.error); });
    const [keys, paths, sizes] = await Promise.all([ask(t.objectStore("k").getAllKeys()), ask(t.objectStore("n").getAllKeys()), ask(t.objectStore("n").getAll())]);
    const blocks = new Map(paths.map((p) => [p, []])), lines = [];
    for (const k of keys) {
      const at = k.lastIndexOf("#"), of = blocks.get(k.slice(0, at));
      if (at > 0 && of) of.push(k.slice(at + 1)); else lines.push(k + "\t\t");
    }
    paths.forEach((p, i) => lines.push(p + "\t" + sizes[i] + "\t" + blocks.get(p).join(",")));
    return lines.join("\n");
  },
  read(key) {
    return new Promise((yes, no) => { const r = this.db.transaction("k").objectStore("k").get(key); r.onsuccess = () => yes(r.result ?? null); r.onerror = () => no(r.error); });
  },
  put(key, bytes) { this.puts.push([key, bytes.slice()]); },
  length(path, n) { this.lengths.push([path, n]); },
  remove(path) { this.gone.push(path); },
  commit() {
    const { puts, lengths, gone } = this;
    this.puts = []; this.lengths = []; this.gone = [];
    if (!this.db || !this.writes || !(puts.length + lengths.length + gone.length)) return;
    const t = this.db.transaction(["k", "n"], "readwrite"), k = t.objectStore("k"), n = t.objectStore("n");
    for (const [key, b] of puts) k.put(b, key);
    for (const [path, l] of lengths) n.put(l, path);
    for (const path of gone) k.delete(path);
    t.onabort = () => { this.writes = false; console.warn("the browser keeps no more: " + t.error); };
  },
};

/** Text in the fonts the client has no pictures of. */
const academyText = {
  g: new OffscreenCanvas(1, 1).getContext("2d", { willReadFrequently: true }),
  font(family, style, size) {
    const generic = { Dialog: "sans-serif", DialogInput: "monospace", SansSerif: "sans-serif", Serif: "serif", Monospaced: "monospace" }[family];
    return (style & 2 ? "italic " : "") + (style & 1 ? "bold " : "") + size + "px " + (generic || JSON.stringify(family) + ", Arial, sans-serif");
  },
  metric(family, style, size, what) {
    this.g.font = this.font(family, style, size);
    const m = this.g.measureText("Mg");
    return Math.ceil(what ? m.fontBoundingBoxDescent : m.fontBoundingBoxAscent);
  },
  width(family, style, size, s) { this.g.font = this.font(family, style, size); return Math.ceil(this.g.measureText(s).width); },
  mask(family, style, size, s, w, h, ascent) {
    const c = this.g.canvas;
    if (c.width < w || c.height < h) { c.width = Math.max(c.width, w); c.height = Math.max(c.height, h); }
    this.g.clearRect(0, 0, w, h);
    this.g.font = this.font(family, style, size);
    this.g.fillStyle = "#fff";
    this.g.fillText(s, 0, ascent);
    const from = this.g.getImageData(0, 0, w, h).data, to = new Int8Array(w * h);
    for (let i = 0; i < to.length; i++) to[i] = from[i * 4 + 3];
    return to;
  },
};

/** A line of the client's sound: each write is a buffer played right after the one before. A browser starts no sound
 * before the first click or key: until then the line drinks what it is given at the rate it would play. */
let academySpeaker = null;
function academySound(rate, channels, bytes) {
  academySpeaker ??= new AudioContext({ sampleRate: rate, latencyHint: "interactive" });
  const out = academySpeaker, most = bytes / (2 * channels), wall = () => performance.now() / 1000;
  let end = 0, live = false, playing = new Set();
  const now = () => {
    if ((out.state === "running") !== live) { live = !live; end = 0; }
    return live ? out.currentTime : wall();
  };
  return {
    write(b) {
      const t = now(), n = b.length / (2 * channels), from = new Int16Array(b.slice().buffer);
      const at = Math.max(end, t + 0.005);
      end = at + n / rate;
      if (!live) return;
      const buffer = out.createBuffer(channels, n, rate), s = out.createBufferSource();
      for (let c = 0; c < channels; c++) {
        const to = buffer.getChannelData(c);
        for (let i = 0; i < n; i++) to[i] = from[i * channels + c] / 32768;
      }
      s.buffer = buffer;
      s.connect(out.destination);
      s.onended = () => playing.delete(s);
      playing.add(s);
      s.start(at);
    },
    available() { const t = now(); return Math.max(0, Math.floor(most - Math.max(0, end - t) * rate)) * 2 * channels; },
    flush() { for (const s of playing) s.stop(); playing.clear(); end = 0; },
  };
}
for (const e of ["pointerdown", "keydown"]) addEventListener(e, () => academySpeaker?.state === "suspended" && academySpeaker.resume());

const academyClipboard = { text: null, copy(t) { this.text = t; navigator.clipboard?.writeText(t).catch(() => {}); } };

const MOUSE = { mousedown: 501, mouseup: 502, mousemove: 503, mouseenter: 504, mouseleave: 505, drag: 506, click: 500 };
/** java.awt's key codes, where they are not the page's own keyCode. */
const KEYS = { 13: 10, 46: 127, 45: 155, 91: 157, 93: 157, 186: 59, 187: 61, 188: 44, 189: 45, 190: 46, 191: 47, 192: 192, 219: 91, 220: 92, 221: 93, 222: 222 };

function academyInput(input) {
  const mods = (e) => (e.shiftKey ? 64 : 0) | (e.ctrlKey ? 128 : 0) | (e.metaKey ? 256 : 0) | (e.altKey ? 512 : 0)
    | (e.buttons & 1 ? 1024 : 0) | (e.buttons & 4 ? 2048 : 0) | (e.buttons & 2 ? 4096 : 0);
  const at = (e) => { const r = canvas.getBoundingClientRect(); return [Math.round((e.clientX - r.left) * canvas.width / r.width), Math.round((e.clientY - r.top) * canvas.height / r.height)]; };
  const mouse = (e, id) => { const [x, y] = at(e); input(0, id, x, y, e.type === "mousemove" ? 0 : e.button + 1, mods(e), e.detail | 0); };
  canvas.addEventListener("mousedown", (e) => { canvas.focus(); e.preventDefault(); mouse(e, MOUSE.mousedown); });
  addEventListener("mouseup", (e) => mouse(e, MOUSE.mouseup));
  addEventListener("mousemove", (e) => mouse(e, e.buttons ? MOUSE.drag : MOUSE.mousemove));
  canvas.addEventListener("mouseleave", (e) => mouse(e, MOUSE.mouseleave));
  canvas.addEventListener("contextmenu", (e) => e.preventDefault());
  canvas.addEventListener("wheel", (e) => { e.preventDefault(); const [x, y] = at(e); input(1, x, y, Math.sign(e.deltaY), mods(e), 0, 0); }, { passive: false });
  const size = () => input(3, innerWidth, innerHeight, 0, 0, 0, 0);
  addEventListener("resize", size);
  window.academyHdSwitch = (on) => input(5, on ? 1 : 0, 0, 0, 0, 0, 0); // no player's switch: the desktop client has none either
  addEventListener("focus", () => input(4, 1, 0, 0, 0, 0, 0));
  addEventListener("blur", () => input(4, 0, 0, 0, 0, 0, 0));
  let paste = null; // Ctrl+V waits for the page's paste event, which alone may see the clipboard
  addEventListener("paste", (e) => { academyClipboard.text = e.clipboardData.getData("text/plain"); if (paste) { const p = paste; paste = null; key(p, 401, true); } });
  const key = (e, id, waited) => {
    if (!waited && id === 401 && e.type === "keydown" && (e.ctrlKey || e.metaKey) && e.code === "KeyV" && !paste) { paste = e; setTimeout(() => { if (paste === e) { paste = null; key(e, 401, true); } }, 100); return; }
    const code = KEYS[e.keyCode] || e.keyCode, control = (e.ctrlKey || e.metaKey) && !e.altKey && /^[a-z]$/i.test(e.key); // Ctrl+V types the control character 22, as Java has it
    const char = control ? e.key.toUpperCase().charCodeAt(0) - 64 : e.key.length === 1 ? e.key.charCodeAt(0) : { Enter: 10, Backspace: 8, Tab: 9, Escape: 27, Delete: 127 }[e.key] || 0xffff;
    input(2, id, code, char, mods(e), 0, 0);
    if (id === 401 && char !== 0xffff) input(2, 400, 0, char, mods(e), 0, 0);
    if (!(e.metaKey || e.ctrlKey && e.key !== "Control") && !/^F(5|11|12)$/.test(e.key)) e.preventDefault();
  };
  canvas.addEventListener("keydown", (e) => key(e, 401));
  canvas.addEventListener("keyup", (e) => key(e, 402));
}

(async () => {
  wire = (await (await fetch("config.json")).json()).wire;
  const client = await TeaVM.wasmGC.load(beside + "client.wasm");
  canvas.focus();
  await client.exports.main([String(innerWidth), String(innerHeight)]);
})().catch((e) => { console.error(e); say.textContent = "The game did not start: " + e; });
