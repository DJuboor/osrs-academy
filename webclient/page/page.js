// The page under the client: its frame, events, files and connections (academy.web.Main and Wire call these).
"use strict";
/** A browser slows the timers of a tab nobody sees to one a second, which the music does not survive; a worker's keep time. */
{
  const waiting = new Map(), own = window.setTimeout.bind(window);
  const clock = new Worker(document.currentScript.src.replace(/[^/]*$/, "") + "clock.js");
  const send = (id, at) => clock.postMessage([id, Math.max(0, at - performance.now())]);
  let last = 0;
  clock.onmessage = (e) => waiting.get(e.data)?.run();
  window.setTimeout = (f, ms = 0, ...args) => {
    const id = ++last, at = performance.now() + ms, run = () => { if (waiting.delete(id)) f(...args); };
    waiting.set(id, { run, at });
    own(run, ms);
    if (document.hidden) send(id, at);
    return id;
  };
  window.clearTimeout = (id) => { waiting.delete(id); };
  document.addEventListener("visibilitychange", () => { if (document.hidden) for (const [id, t] of waiting) send(id, t.at); });
}
const canvas = document.getElementById("game"), say = document.getElementById("say");
const g = canvas.getContext("2d");
let image = null, frames = 0; // in HD (gl.js) this canvas lies over the game's and has the panels alone
/** This build's own files are beside this script; config.json, asked for anew each time, is beside the page. */
const beside = document.currentScript.src.replace(/[^/]*$/, "");

/** A new build of the page while someone plays: the page loads itself anew when the world has restarted for an update (rt4.AcademyRejoin),
 * the one moment nobody plays. What the game showed goes with it and lies over the client until the character is back, logged in by
 * Remember me's token; a click or Escape on it ends that at the title screen. The token is not in it: the client's own store has that. */
const academyAnew = {
  was: null, picture: null, dismissed() {}, own: document.currentScript.getAttribute("src"),
  /** The build the host has now: its page.js, as index.html names it. */
  async newest() {
    const page = await fetch("index.html", { cache: "no-store", signal: AbortSignal.timeout(3000) }).then((r) => r.ok ? r.text() : "").catch(() => "");
    return page.match(/src="([^"]*page\.js)"/)?.[1];
  },
  /** Loads the page anew if there is a new build and all of this can go with it; else false, and this page plays on. */
  async go(who) {
    if (document.fullscreenElement) return false; // a browser gives the whole screen only to a click
    const now = await this.newest();
    if (!now || now === this.own) return false;
    const keep = (picture) => { try { sessionStorage.setItem("academy-anew", JSON.stringify({ ...who, at: Date.now(), picture })); return true; } catch { return false; } };
    if (!keep(academyPicture("image/png")) && !keep(academyPicture("image/jpeg", 0.9))) return false;
    location.reload();
    return new Promise(() => {});
  },
  start() {
    let was = null;
    try { was = JSON.parse(sessionStorage.getItem("academy-anew")); sessionStorage.removeItem("academy-anew"); } catch {}
    if (!was || Date.now() - was.at > 60000) return;
    this.was = was;
    this.picture = new Image();
    this.picture.src = was.picture;
    this.picture.style.cssText = "position:fixed;left:0;top:0;z-index:1;" + (academyPhone.on ? "height:100%" : "width:100%;height:100%");
    document.body.append(this.picture);
    this.picture.addEventListener("pointerdown", (e) => { e.preventDefault(); this.dismiss(); });
    this.key = (e) => { if (!/^F\d+$/.test(e.key) && !e.ctrlKey && !e.metaKey) { e.preventDefault(); e.stopPropagation(); } if (e.key === "Escape") this.dismiss(); };
    addEventListener("keydown", this.key, true);
  },
  dismiss() { this.end(); this.was = null; this.dismissed(); },
  end() { this.picture?.remove(); this.picture = null; removeEventListener("keydown", this.key, true); },
};

/** On a computer the page runs its game in a frame, so that a new build can take a running game over with nobody noticing: it is
 * loaded in a second frame behind the first, logs in by a ticket the first one asked the world for (rt4.AcademyHandover), and is
 * shown once it has drawn the game. If anything fails before that, it goes and the first plays on. A phone has no room for two:
 * its page is the game itself, and a new build comes by academyAnew. The outer page stays as long as the tab does, whatever
 * builds its frames are of, so what it asks of them ([academyGame]) keeps its shape. */
const academyShell = {
  on: self === top && !matchMedia("(hover: none) and (pointer: coarse)").matches,
  frame: null, next: null, tried: new Map(), EVERY: 60000, LONGEST: 90000, TRIES: 3,
  start() {
    say.remove();
    this.frame = this.add();
    this.frame.style.zIndex = 1;
    this.frame.addEventListener("load", () => this.frame.contentWindow.focus(), { once: true });
    addEventListener("focus", () => this.frame.contentWindow.focus());
    setInterval(() => this.look(), this.EVERY);
  },
  add() {
    const f = document.createElement("iframe");
    f.allow = "autoplay; clipboard-read; clipboard-write; fullscreen";
    f.style.cssText = "position:fixed;inset:0;width:100%;height:100%;border:0;background:#000";
    f.src = "index.html";
    document.body.append(f);
    return f;
  },
  game(f) { return f?.contentWindow?.academyGame; },
  /** A new build beside a game that is being played: loaded behind it. */
  async look() {
    const old = this.game(this.frame);
    if (this.next || !old?.playing) return;
    const now = await academyAnew.newest();
    if (!now || now === old.own || (this.tried.get(now) ?? 0) >= this.TRIES || this.next) return;
    this.tried.set(now, (this.tried.get(now) ?? 0) + 1);
    this.next = this.add();
    this.late = setTimeout(() => this.took(false), this.LONGEST);
  },
  /** The frame behind has the game and has drawn it, or never will. */
  took(yes) {
    if (!this.next) return;
    clearTimeout(this.late);
    const gone = yes ? this.frame : this.next;
    if (yes) { this.frame = this.next; this.frame.style.zIndex = 1; }
    this.next = null;
    gone.remove();
    this.frame.contentWindow.focus();
    if (yes) this.game(this.frame).shown();
  },
};
/** The game in this page, as the page around it knows it. */
const academyGame = window.academyGame = {
  own: document.currentScript.getAttribute("src"), playing: false, world: null, give: null,
  /** The game this one was loaded to take over, or null. */
  from: self !== top && parent.academyShellOf?.(self) || null,
  took(yes) { parent.academyShellTook(self, yes); },
  shown() { this.from = null; canvas.focus(); },
};
window.academyShellOf = (w) => academyShell.next?.contentWindow === w ? academyShell.game(academyShell.frame) : null;
window.academyShellTook = (w, yes) => { if (academyShell.next?.contentWindow === w) academyShell.took(yes); };

/** The game's software frame on the graphics card, on a canvas of its own under the panels' (as HD's is): the client hands the
 * frame over at the game's own size and the card enlarges it to the screen's pixels, where Stretched Mode in software took a
 * third of every frame. Enlarged as the desktop does it ("sharp bilinear"): a pixel keeps a solid middle, and only the thin
 * border between two is blended; by a whole number, hard pixels. Without WebGL 2, or once its context is lost, the client
 * enlarges for itself again and its frames go to academyFrame. */
const academySoft = {
  canvas: document.getElementById("soft"), gl: null, at: null, size: "", shown: false,
  start() {
    this.canvas.style.visibility = "hidden";
    if (academyPhone.on) return false; // a phone fits the game to its screen itself
    const c = this.canvas, gl = c.getContext("webgl2", { alpha: false, antialias: false, depth: false, stencil: false, powerPreference: "high-performance",
      failIfMajorPerformanceCaveat: !/[?&]card\b/.test(location.search) }); // WebGL drawn by the processor is slower than the client's own enlarging; ?card: all the same, for a test
    if (!gl) return false;
    const card = gl.getExtension("WEBGL_debug_renderer_info"), name = card ? String(gl.getParameter(card.UNMASKED_RENDERER_WEBGL)) : "";
    if (/swiftshader|llvmpipe|softpipe|software|basic render/i.test(name) && !/[?&]card\b/.test(location.search)) return false; // no card behind it: slower than the client's own
    const shader = (kind, text) => { const s = gl.createShader(kind); gl.shaderSource(s, text); gl.compileShader(s); return s; };
    const p = gl.createProgram();
    gl.attachShader(p, shader(gl.VERTEX_SHADER, `#version 300 es
out vec2 uv;
void main() { vec2 v = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0); uv = vec2(v.x, -v.y) * 0.5 + 0.5; gl_Position = vec4(v, 0.0, 1.0); }`));
    gl.attachShader(p, shader(gl.FRAGMENT_SHADER, `#version 300 es
precision highp float;
uniform sampler2D frame;
uniform vec2 size, k;
in vec2 uv;
out vec4 colour;
void main() {
  vec2 p = uv * size, middle = floor(p) + 0.5, off = p - middle, solid = 0.5 - 0.5 / k;
  colour = vec4(texture(frame, (middle + (off - clamp(off, -solid, solid)) * k) / size).bgr, 1.0);
}`));
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) { console.error("academySoft:", gl.getProgramInfoLog(p)); return false; }
    gl.useProgram(p);
    this.sizeAt = gl.getUniformLocation(p, "size"); this.kAt = gl.getUniformLocation(p, "k");
    gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
    for (const [name, value] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, name, value);
    c.addEventListener("webglcontextlost", (e) => { e.preventDefault(); this.gl = null; this.hide(); });
    this.gl = gl;
    return true;
  },
  /** The canvas over the game's place in the window, in the screen's own pixels. */
  place() {
    if (!this.at) return;
    const [x, y, w, h] = this.at, each = academyWindow.each(), c = this.canvas;
    c.style.left = x * each + "px"; c.style.top = y * each + "px"; c.style.width = w * each + "px"; c.style.height = h * each + "px";
    const W = Math.max(1, Math.round(w * each * devicePixelRatio)), H = Math.max(1, Math.round(h * each * devicePixelRatio));
    if (c.width !== W || c.height !== H) { c.width = W; c.height = H; }
  },
  /** A frame of [gw] by [gh] (0xRRGGBB ints, low byte first), shown as [w] by [h] of the window's pixels at [x], [y]; false: not here. */
  show(bytes, gw, gh, x, y, w, h) {
    const gl = this.gl, c = this.canvas;
    if (!gl || gl.isContextLost()) return false;
    if (!this.at || this.at[0] !== x || this.at[1] !== y || this.at[2] !== w || this.at[3] !== h) { this.at = [x, y, w, h]; this.place(); }
    const pixels = new Uint8Array(bytes.buffer, bytes.byteOffset, gw * gh * 4);
    if (this.size !== gw + "x" + gh) { this.size = gw + "x" + gh; gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gw, gh, 0, gl.RGBA, gl.UNSIGNED_BYTE, pixels); }
    else gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, gw, gh, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
    gl.viewport(0, 0, c.width, c.height);
    gl.uniform2f(this.sizeAt, gw, gh);
    gl.uniform2f(this.kAt, Math.max(1, Math.ceil(c.width / gw - 1e-3)), Math.max(1, Math.ceil(c.height / gh - 1e-3)));
    this.draw();
    if (!this.shown) { this.shown = true; c.style.visibility = ""; glCanvas.style.visibility = "hidden"; }
    return true;
  },
  draw() { this.gl?.drawArrays(this.gl.TRIANGLES, 0, 3); },
  hide() { if (this.shown) { this.shown = false; this.canvas.style.visibility = "hidden"; glCanvas.style.visibility = ""; } },
};

/** The game's software frame for the graphics card (academySoft) in a window of [w] by [h]; [stale]: the panels over it are to be drawn again. False: the card is not to be had. */
function academySoftFrame(bytes, gw, gh, x, y, sw, sh, w, h, stale) {
  if (!academySoft.show(bytes, gw, gh, x, y, sw, sh)) return false;
  if (stale) {
    if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; }
    academyWindow.fit();
    g.clearRect(0, 0, w, h);
    image = null;
    say.remove();
  }
  frames++;
  return true;
}

/** What the page shows, as one picture: the game's canvas where it has one of its own (not HD's, whose frame is gone once shown), and the panels'. */
function academyPicture(type, quality) {
  if (!academySoft.shown) return canvas.toDataURL(type, quality);
  const all = document.createElement("canvas"), to = all.getContext("2d"), [x, y, w, h] = academySoft.at;
  all.width = canvas.width; all.height = canvas.height;
  academySoft.draw(); // a canvas of the card's keeps its picture only until the page has shown it
  to.drawImage(academySoft.canvas, x, y, w, h);
  to.drawImage(canvas, 0, 0);
  return all.toDataURL(type, quality);
}

/** The client's frame: 0xRRGGBB ints, low byte first, so the bytes are B G R 0 and the canvas wants R G B 255. */
function academyFrame(bytes, w, h) {
  academySoft.hide();
  if (!image || image.width !== w || image.height !== h) {
    canvas.width = w;
    canvas.height = h;
    image = g.createImageData(w, h);
    image.ints = new Uint32Array(image.data.buffer);
    academyPhone.on ? academyPhone.fit() : academyWindow.fit();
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

/** The game's size on a computer: a pixel of it to one of the page's, as in the desktop client. A page zoomed out would only
 * make the game's fixed-size panels small and give it more to draw, so that zoom is taken back; zoomed in, it is larger.
 * The client says how small its window may be (its panels lie over one another below that): a smaller page shows all of
 * that window, scaled down. */
const academyWindow = {
  least: [1, 1], resize() {},
  atLeast(w, h) { this.least = [w, h]; this.resize(); },
  zoom() { const z = outerWidth / innerWidth; return z > 0.3 && z < 0.97 ? z : 1; },
  size() {
    const z = this.zoom(), w = innerWidth * z, h = innerHeight * z, k = Math.max(1, this.least[0] / w, this.least[1] / h);
    return [Math.round(w * k), Math.round(h * k)];
  },
  /** How many of the page's pixels one of the game's takes; until the next frame comes, the last is stretched over the page. */
  each() { return innerWidth / this.size()[0]; },
  fit() {
    const each = this.each(), ratio = devicePixelRatio * each, whole = (r) => Math.abs(r - Math.round(r)) < 0.03;
    canvas.style.width = innerWidth + "px"; canvas.style.height = innerHeight + "px";
    glCanvas.style.width = glCanvas.width * each + "px"; glCanvas.style.height = glCanvas.height * each + "px";
    academySoft.place();
    canvas.style.imageRendering = whole(ratio) || whole(ratio * this.zoom()) ? "pixelated" : ""; // Safari's ratio leaves the zoom out
  },
};

/** Calls [done] once the browser has its turn to show what was drawn; a page nobody sees gets none, and ten frames a second do. */
function academyShown(done) {
  let told = false;
  const tell = () => { if (!told) { told = true; done(); } };
  if (document.hidden) setTimeout(tell, 100); else { requestAnimationFrame(tell); setTimeout(tell, 250); }
}

/** HD has shown a frame at [x], [y] of a window of [w] by [h]; [stale]: the panels over it are to be drawn again. */
function academyHd(x, y, w, h, stale) {
  academySoft.hide();
  if (glCanvas.academyAt !== x + "," + y) { glCanvas.academyAt = x + "," + y; const z = academyWindow.each(); glCanvas.style.left = x * z + "px"; glCanvas.style.top = y * z + "px"; }
  if (stale) {
    if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; }
    if (!academyPhone.on) academyWindow.fit();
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
    // one that takes a game over waits for the frame it takes it from to go
    navigator.locks?.request("academy-store", { ifAvailable: !academyGame.from }, (lock) => { this.writes = !!lock; return lock && new Promise(() => {}); });
    this.db = await new Promise((yes, no) => {
      const r = indexedDB.open("academy", 2);
      r.onupgradeneeded = () => { for (const n of ["k", "n"]) { if (r.result.objectStoreNames.contains(n)) r.result.deleteObjectStore(n); r.result.createObjectStore(n); } };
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

/** The game's cache (tools/cachepack.py): its indexes at once, its data in pieces of 1 MiB, named by what is in them, which the
 * browser keeps from build to build. A piece the game asks for goes first; the rest follow in their order, off its thread. */
const academyCache = {
  names: [], kept: null, asked: 0,
  async open() {
    const list = await fetch(beside + "cache.json");
    if (!list.ok) return null;
    this.names = await list.json();
    this.kept = await globalThis.caches?.open("academy-cache").catch(() => null);
    const first = new Int8Array(await (await this.get(this.names.shift())).arrayBuffer());
    return first;
  },
  async get(name) {
    const url = new URL(beside + "../cache/" + name, location.href).href, kept = await this.kept?.match(url);
    if (kept) return kept;
    const quiet = new AbortController(), parts = []; // a connection that died says nothing: ten seconds of that fail the fetch, and the game asks again
    let timer;
    const heard = () => { clearTimeout(timer); timer = setTimeout(() => quiet.abort(new Error(name + ": nothing came")), 10000); };
    heard();
    try {
      const r = await fetch(url, { signal: quiet.signal });
      if (!r.ok) throw new Error(name + ": " + r.status);
      for (let from = r.body.getReader(), got; !(got = await from.read()).done; heard()) parts.push(got.value);
    } finally { clearTimeout(timer); }
    const all = new Blob(parts);
    await this.kept?.put(url, new Response(all)).catch(() => { this.kept = null; }); // no room: this visit fetches as it goes
    return new Response(all);
  },
  async piece(n) {
    this.asked++;
    try { return new Int8Array(await (await this.get(this.names[n])).arrayBuffer()); } finally { this.asked--; }
  },
  async rest() { // once in the game (Main)
    academyGame.playing = true;
    if (!this.kept) return;
    const have = new Set((await this.kept.keys()).map((r) => r.url.replace(/.*\//, ""))), want = this.names.filter((n) => !have.has(n));
    const one = async () => {
      while (want.length && this.kept) {
        if (this.asked) { await new Promise((r) => setTimeout(r, 50)); continue; } // the others go on meanwhile
        const r = await this.get(want.shift()).catch(() => null);
        await r?.body?.cancel().catch(() => {});
      }
    };
    await Promise.all([one(), one(), one(), one()]);
    for (const r of await this.kept?.keys() ?? []) if (!this.names.includes(r.url.replace(/.*\//, "")) && !r.url.endsWith(".idx")) this.kept.delete(r); // an older build's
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

/** The clipboard. A browser may refuse a copy that does not come from a click (Safari always: a setup's code comes from the
 * world a moment after it): it is then owed, made at the next click or key here, and what a paste in the game gives. */
const academyClipboard = {
  text: null, owed: null,
  copy(t) { this.text = this.owed = t; this.pay(); },
  pay() { const t = this.owed; if (t !== null) navigator.clipboard?.writeText(t).then(() => { if (this.owed === t) this.owed = null; }, () => {}); },
  pasted(t) { this.text = this.owed ?? t; },
};
/** A link the game opens, a moment after the click that asked: a browser that will not have that opens it at the next click. */
const academyLink = {
  owed: null,
  open(url) { this.owed = null; const w = window.open(url, "_blank"); if (w) w.opener = null; else this.owed = url; },
};
for (const e of ["mousedown", "mouseup", "touchend", "keydown"]) addEventListener(e, () => { academyClipboard.pay(); if (academyLink.owed) academyLink.open(academyLink.owed); }, true);
addEventListener("blur", () => { academyClipboard.owed = academyLink.owed = null; }); // away: what is copied there is newer

const MOUSE = { mousedown: 501, mouseup: 502, mousemove: 503, mouseenter: 504, mouseleave: 505, drag: 506, click: 500 };
/** java.awt's key codes, where they are not the page's own keyCode. */
const KEYS = { 13: 10, 46: 127, 45: 155, 91: 157, 93: 157, 186: 59, 187: 61, 188: 44, 189: 45, 190: 46, 191: 47, 192: 192, 219: 91, 220: 92, 221: 93, 222: 222 };

/** A phone or a tablet: the client's touch layout (academy.web.Touch), with a strip of buttons, a keyboard
 * and a report sheet of the page's own. The game is at least 503 of its pixels high, as OSRS's phone app draws it. */
const academyPhone = {
  on: matchMedia("(hover: none) and (pointer: coarse)").matches,
  scale: 1, input: null, ask: null, send: null,
  keys: document.getElementById("keys"), sheet: document.getElementById("report"),
  safe(side) { const d = document.createElement("div"); d.style.cssText = "position:fixed;width:env(safe-area-inset-" + side + ",0px)"; document.body.append(d); const w = d.offsetWidth; d.remove(); return w; },
  /** The game's size in its own pixels. Held upright a phone is not asked: the page says to turn it. */
  size() {
    const w = innerWidth - this.safe("right"), h = innerHeight;
    this.scale = Math.max(1, 503 / h);
    return [Math.round(w * this.scale), Math.round(h * this.scale)];
  },
  upright() { return innerWidth < innerHeight && innerWidth <= 700; },
  fit() { for (const c of [canvas, glCanvas]) { c.style.width = canvas.width / this.scale + "px"; c.style.height = canvas.height / this.scale + "px"; } },
  async sideways() { while (this.upright()) await new Promise((r) => addEventListener("resize", r, { once: true })); },
  args() {
    const [w, h] = this.size(), left = this.safe("left");
    return [w, h, this.scale, Math.ceil(Math.max(left, 42) * this.scale), left ? Math.ceil(17 * this.scale) : 0].map(String); // a round corner of 50: 0.293 of it, and 2
  },
  chat(shown) { this.chatButton.classList.toggle("off", !shown); },
  keyboard(up) { if (up) this.keys.focus({ preventScroll: true }); else this.keys.blur(); },
  report() { this.sheet.classList.add("open"); this.said("The game's screen and its recent log go with it."); this.sheet.querySelector("textarea").focus(); },
  said(line) { if (line) this.sheet.lastElementChild.textContent = line; else { this.sheet.classList.remove("open"); this.sheet.querySelector("textarea").value = ""; } },
  start(input, ask, send) {
    this.input = input; this.ask = ask;
    const at = (t) => [Math.round(t.clientX * this.scale), Math.round((t.clientY + this.up) * this.scale)];
    const pair = (l) => { const [a, b] = [at(l[0]), at(l[1])]; return [(a[0] + b[0]) >> 1, (a[1] + b[1]) >> 1, Math.round(Math.hypot(a[0] - b[0], a[1] - b[1]))]; };
    const finger = (what, x, y, apart = 0) => input(6, what, x, y, apart, 0, 0);
    let many = false, from = null;
    canvas.addEventListener("touchstart", (e) => {
      e.preventDefault();
      if (e.touches.length >= 2) { many = true; finger(4, ...pair(e.touches)); } else { many = false; from = at(e.touches[0]); finger(0, ...from); }
    }, { passive: false });
    canvas.addEventListener("touchmove", (e) => { e.preventDefault(); if (!many) finger(1, ...at(e.touches[0])); else if (e.touches.length >= 2) finger(5, ...pair(e.touches)); }, { passive: false });
    canvas.addEventListener("touchend", (e) => {
      e.preventDefault();
      if (many) { if (!e.touches.length) finger(6, 0, 0); return; }
      const to = at(e.changedTouches[0]);
      if (Math.hypot(to[0] - from[0], to[1] - from[1]) <= 8 * this.scale && ask(0, ...from)) this.keyboard(true); // here: a browser opens its keyboard only in the finger's own event
      finger(2, ...to);
    }, { passive: false });
    canvas.addEventListener("touchcancel", () => finger(3, 0, 0));
    canvas.addEventListener("contextmenu", (e) => e.preventDefault());
    // the keyboard: what changed in a field nobody sees goes to the game as keys; a keyboard that still composes a word keeps it there
    const keys = this.keys, rest = "  ";
    let was = keys.value = rest;
    const key = (code, char) => input(9, code, char, 0, 0, 0, 0);
    keys.addEventListener("input", (e) => {
      const now = keys.value;
      let same = 0;
      while (same < was.length && same < now.length && was[same] === now[same]) same++;
      for (let i = same; i < was.length; i++) key(8, 8);
      for (const c of now.slice(same)) { const n = c.charCodeAt(0); key(/[a-z]/.test(c) ? n - 32 : n, n); }
      was = now;
      if (!e.isComposing) was = keys.value = rest;
    });
    keys.addEventListener("compositionend", () => setTimeout(() => { was = keys.value = rest; }));
    keys.addEventListener("keydown", (e) => { if (e.key === "Enter") { e.preventDefault(); key(10, 10); was = keys.value = rest; } });
    const view = window.visualViewport, shift = () => {
      const covered = document.activeElement === keys && view ? innerHeight - view.height : 0, up = covered > 100;
      const box = up ? ask(1, 0, 0) : -1;
      let to = box < 0 ? 0 : Math.max(0, box / this.scale + 6 - view.height);
      // a phone held sideways with its browser's bar on may leave less than the box's height: then the typed line is in the middle of what is left
      const line = up ? ask(2, 0, 0) / this.scale : -1, at = line - to;
      if (line >= 0 && (at < 14 || at > view.height - 14)) to = Math.max(0, line - view.height / 2);
      this.up = Math.min(covered, to);
      for (const c of [canvas, glCanvas]) c.style.transform = this.up ? "translateY(" + -this.up + "px)" : "";
      if (up !== this.shown) { this.shown = up; input(8, up ? 1 : 0, 0, 0, 0, 0, 0); }
      scrollTo(0, 0);
      clearTimeout(again);
      if (up) again = setTimeout(shift, 200); // the next field (a tap, Enter) is another line
    };
    let again = 0;
    view?.addEventListener("resize", shift); view?.addEventListener("scroll", shift);
    keys.addEventListener("focus", shift); keys.addEventListener("blur", shift);
    // the strip: the keyboard, the chat, the plugins; the worlds and a report; the whole screen where a browser gives it
    const strip = document.getElementById("strip"), stone = (name, d, place, press) => {
      const b = document.createElement("button");
      b.ariaLabel = name; b.style.cssText = place; b.innerHTML = '<svg viewBox="0 0 24 24"><path d="' + d + '"/></svg>';
      b.addEventListener("pointerdown", (e) => e.preventDefault()); // the keyboard's field keeps the focus
      b.addEventListener("click", press); strip.append(b); return b;
    };
    const press = (n) => () => input(7, n, 0, 0, 0, 0, 0);
    stone("Keyboard", "M2 6h20v12H2zM6 10h.01M10 10h.01M14 10h.01M18 10h.01M7 14h10", "top:4px", () => this.keyboard(document.activeElement !== keys));
    this.chatButton = stone("Chat", "M4 4h16v12H10l-5 4v-4H4z", "top:42px", press(0));
    stone("Plugins", "M14 7a4 4 0 0 1 5-4l-2.500 2.500 2 2L21 5a4 4 0 0 1-5 5L7 19l-2-2z", "top:80px", press(1));
    if (document.documentElement.requestFullscreen) stone("Full screen", "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5", "bottom:80px", () => {
      if (document.fullscreenElement) document.exitFullscreen(); else document.documentElement.requestFullscreen({ navigationUI: "hide" }).then(() => screen.orientation.lock?.("landscape")).catch(() => {});
    });
    stone("Worlds", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M3 12h18M12 3c5 5 5 13 0 18c-5-5-5-13 0-18", "bottom:42px", press(2));
    stone("Report", "M8 9a4 4 0 0 1 8 0v6a4 4 0 0 1-8 0zM8 11H3M8 15l-4 3M16 11h5M16 15l4 3M9 5L7 3M15 5l2-2", "bottom:4px", () => this.report());
    const [, cancel] = this.sheet.querySelectorAll("button");
    cancel.addEventListener("click", () => this.said(""));
    this.sheet.addEventListener("submit", (e) => { e.preventDefault(); this.said("Sending..."); send(this.sheet.querySelector("select").value, this.sheet.querySelector("textarea").value); });
  },
  up: 0, shown: false,
};
if (academyPhone.on) document.documentElement.classList.add("phone");

function academyInput(input, ask, said) {
  academyAnew.dismissed = () => input(10, 0, 0, 0, 0, 0, 0);
  if (academyPhone.on) academyPhone.start(input, ask, said);
  const mods = (e) => (e.shiftKey ? 64 : 0) | (e.ctrlKey ? 128 : 0) | (e.metaKey ? 256 : 0) | (e.altKey ? 512 : 0)
    | (e.buttons & 1 ? 1024 : 0) | (e.buttons & 4 ? 2048 : 0) | (e.buttons & 2 ? 4096 : 0);
  const at = (e) => { const r = canvas.getBoundingClientRect(); return [Math.round((e.clientX - r.left) * canvas.width / r.width), Math.round((e.clientY - r.top) * canvas.height / r.height)]; };
  const mouse = (e, id) => {
    if (academyPhone.on && e.sourceCapabilities?.firesTouchEvents) return;
     const [x, y] = at(e); input(0, id, x, y, e.type === "mousemove" ? 0 : e.button + 1, mods(e), e.detail | 0); };
  canvas.addEventListener("mousedown", (e) => { canvas.focus(); e.preventDefault(); mouse(e, MOUSE.mousedown); });
  addEventListener("mouseup", (e) => mouse(e, MOUSE.mouseup));
  addEventListener("mousemove", (e) => mouse(e, e.buttons ? MOUSE.drag : MOUSE.mousemove));
  canvas.addEventListener("mouseleave", (e) => mouse(e, MOUSE.mouseleave));
  canvas.addEventListener("contextmenu", (e) => e.preventDefault());
  canvas.addEventListener("wheel", (e) => { e.preventDefault(); const [x, y] = at(e); input(1, x, y, Math.sign(e.deltaY), mods(e), 0, 0); }, { passive: false });
  const size = () => {
    if (!academyPhone.on) { academyWindow.fit(); return input(3, ...academyWindow.size(), 0, 0, 0, 0); }
    if (academyPhone.upright()) return;
    input(3, ...academyPhone.size(), 0, 0, 0, 0);
    academyPhone.fit();
  };
  addEventListener("resize", size);
  academyWindow.resize = size;
  window.academyHdSwitch = (on) => input(5, on ? 1 : 0, 0, 0, 0, 0, 0); // for a test: a player's switch is the HD plugin
  window.academyHdAnew = () => input(11, 0, 0, 0, 0, 0, 0);
  addEventListener("focus", () => input(4, 1, 0, 0, 0, 0, 0));
  addEventListener("blur", () => input(4, 0, 0, 0, 0, 0, 0));
  let paste = null; // Ctrl+V waits for the page's paste event, which alone may see the clipboard
  addEventListener("paste", (e) => { academyClipboard.pasted(e.clipboardData.getData("text/plain")); if (paste) { const p = paste; paste = null; key(p, 401, true); } });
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

if (academyShell.on) academyShell.start(); else (async () => {
  if (!academyGame.from) academyAnew.start();
  wire = (await (await fetch("config.json")).json()).wire;
  const client = await TeaVM.wasmGC.load(beside + "client.wasm");
  if (!academyGame.from) canvas.focus();
  if (academyPhone.on) await academyPhone.sideways();
  await client.exports.main(academyPhone.on ? academyPhone.args() : academyWindow.size().map(String));
})().catch((e) => { console.error(e); academyAnew.end(); say.textContent = "The game did not start: " + e; });
