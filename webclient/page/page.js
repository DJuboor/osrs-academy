// The page under the client: its frame, events, files and connections (academy.web.Main and Wire call these).
"use strict";
const canvas = document.getElementById("game"), say = document.getElementById("say");
const g = canvas.getContext("2d", { alpha: false });
let image = null, frames = 0;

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

function academyFile(name) {
  console.log("file", name);
  return fetch(name).then((r) => {
    if (!r.ok) throw new Error(name + ": " + r.status);
    return r.arrayBuffer();
  }).then((b) => new Int8Array(b));
}

/** A world's game port: config.json's "wire" is the address, with {host} and {port} where they go. */
function academyWire(host, port, event) {
  const s = new WebSocket(wire.replace("{host}", encodeURIComponent(host)).replace("{port}", port).replace("{origin}", location.origin.replace(/^http/, "ws")));
  s.binaryType = "arraybuffer";
  s.onopen = () => event(0, null);
  s.onmessage = (m) => event(1, new Int8Array(m.data));
  s.onclose = s.onerror = () => event(2, null);
  return s;
}
let wire = "";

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
  const key = (e, id) => {
    const code = KEYS[e.keyCode] || e.keyCode, char = e.key.length === 1 ? e.key.charCodeAt(0) : { Enter: 10, Backspace: 8, Tab: 9, Escape: 27, Delete: 127 }[e.key] || 0xffff;
    input(2, id, code, char, mods(e), 0, 0);
    if (id === 401 && char !== 0xffff) input(2, 400, 0, char, mods(e), 0, 0);
    if (!(e.metaKey || e.ctrlKey && e.key !== "Control") && !/^F(5|11|12)$/.test(e.key)) e.preventDefault();
  };
  canvas.addEventListener("keydown", (e) => key(e, 401));
  canvas.addEventListener("keyup", (e) => key(e, 402));
}

(async () => {
  wire = (await (await fetch("config.json")).json()).wire;
  const client = await TeaVM.wasmGC.load("client.wasm");
  canvas.focus();
  await client.exports.main([String(innerWidth), String(innerHeight)]);
})().catch((e) => { console.error(e); say.textContent = "The game did not start: " + e; });
