// The OpenGL the client's HD was written for (1.4 with vertex buffers and one ARB vertex program), on WebGL 2: its state is
// kept here and a shader is made for each combination of it that is drawn with. com.jogamp.opengl.Web calls academyGl.
"use strict";
let glCanvas = document.getElementById("hd"); // another in its place once its context is lost
let academyGl = null; // null until the client asks for HD; while a display list is being written, what writes it down

function academyGlOpen(samples) {
  academyGl?.close();
  const open = () => glCanvas.getContext("webgl2", { alpha: false, antialias: false, depth: false, powerPreference: "high-performance" });
  let c = open();
  if (c?.isContextLost()) { // a canvas has but one context, and a lost one may never come back
    const anew = glCanvas.cloneNode();
    glCanvas.replaceWith(anew);
    glCanvas = anew;
    c = open();
  }
  if (!c || c.isContextLost()) return false;
  glCanvas.addEventListener("webglcontextlost", academyGlLost);
  academyGl = academyGlOn(c);
  academyGl.samples(samples);
  return true;
}

/** The browser took HD's context away, as a phone does from a page in the background: once the page is seen, the client starts HD anew (page.js
 * academyHdAnew). Until then what it draws goes nowhere, and nothing it asks for may fail. */
function academyGlLost(e) {
  if (!academyGl || e.target !== glCanvas) return; // HD is off: its next start finds the context lost
  if (document.hidden) document.addEventListener("visibilitychange", () => academyGlLost(e), { once: true });
  else window.academyHdAnew();
}

// The client's calls come together (Web.java's CALLS): each a number, then what it is given.
let glInts = new Int32Array(0), glFloats = null;
function academyGlCalls(memory, at, size) { glInts = new Int32Array(memory, at, size / 4); glFloats = new Float32Array(memory, at, size / 4); }
/** Does the first [n] numbers of them; false: they are not here (yet, or any more). */
function academyGlRun(n) {
  const I = glInts, F = glFloats;
  if (!I.length) return false;
  let g = academyGl;
  for (let i = 0; i < n;) {
    switch (I[i]) {
      case 0: g.ambient(F[i + 1], F[i + 2], F[i + 3]); i += 4; break;
      case 1: g.activeTexture(I[i + 1]); i += 2; break;
      case 2: g.alphaRef(F[i + 1]); i += 2; break;
      case 3: g.begin(I[i + 1]); i += 2; break;
      case 4: g.bindBuffer(I[i + 1], I[i + 2]); i += 3; break;
      case 5: g.bindTexture(I[i + 1], I[i + 2]); i += 3; break;
      case 6: g.blendFunc(I[i + 1], I[i + 2]); i += 3; break;
      case 7: g.callList(I[i + 1]); i += 2; break;
      case 8: g.clear(I[i + 1]); i += 2; break;
      case 9: g.clearColor(F[i + 1], F[i + 2], F[i + 3], F[i + 4]); i += 5; break;
      case 10: g.clearDepth(F[i + 1]); i += 2; break;
      case 11: g.clientUnit(I[i + 1]); i += 2; break;
      case 12: g.cullFace(I[i + 1]); i += 2; break;
      case 13: g.deleteList(I[i + 1], I[i + 2]); i += 3; break;
      case 14: g.depthFunc(I[i + 1]); i += 2; break;
      case 15: g.depthMask(I[i + 1] !== 0); i += 2; break;
      case 16: g.end(); i += 1; break;
      case 17: g.endList(); g = academyGl; i += 1; break;
      case 18: g.fog(I[i + 1], F[i + 2], F[i + 3], F[i + 4]); i += 5; break;
      case 19: g.generateMipmap(I[i + 1]); i += 2; break;
      case 20: g.light(I[i + 1], I[i + 2], F[i + 3], F[i + 4], F[i + 5], F[i + 6]); i += 7; break;
      case 21: g.lineWidth(F[i + 1]); i += 2; break;
      case 22: g.identity(); i += 1; break;
      case 23: g.matrixMode(I[i + 1]); i += 2; break;
      case 24: g.newList(I[i + 1]); g = academyGl; i += 2; break;
      case 25: g.texCoord(I[i + 1], F[i + 2], F[i + 3]); i += 4; break;
      case 26: g.ortho(F[i + 1], F[i + 2], F[i + 3], F[i + 4], F[i + 5], F[i + 6]); i += 7; break;
      case 27: g.pixelZoom(F[i + 1], F[i + 2]); i += 3; break;
      case 28: g.pop(); i += 1; break;
      case 29: g.popMatrix(); i += 1; break;
      case 30: g.push(I[i + 1]); i += 2; break;
      case 31: g.pushMatrix(); i += 1; break;
      case 32: g.local(I[i + 1], F[i + 2], F[i + 3], F[i + 4], F[i + 5]); i += 6; break;
      case 33: g.rasterPos(I[i + 1], I[i + 2]); i += 3; break;
      case 34: g.rotate(F[i + 1], F[i + 2], F[i + 3], F[i + 4]); i += 5; break;
      case 35: g.scale(F[i + 1], F[i + 2], F[i + 3]); i += 4; break;
      case 36: g.scissor(I[i + 1], I[i + 2], I[i + 3], I[i + 4]); i += 5; break;
      case 37: g.texEnv(I[i + 1], F[i + 2]); i += 3; break;
      case 38: g.texEnvColor(F[i + 1], F[i + 2], F[i + 3], F[i + 4]); i += 5; break;
      case 39: g.texGen(I[i + 1], I[i + 2]); i += 3; break;
      case 40: g.texGenPlane(I[i + 1], I[i + 2], F[i + 3], F[i + 4], F[i + 5], F[i + 6]); i += 7; break;
      case 41: g.texParameter(I[i + 1], I[i + 2], I[i + 3]); i += 4; break;
      case 42: g.texStorage(I[i + 1], I[i + 2], I[i + 3], I[i + 4]); i += 5; break;
      case 43: g.translate(F[i + 1], F[i + 2], F[i + 3]); i += 4; break;
      case 44: g.vertex(F[i + 1], F[i + 2]); i += 3; break;
      case 45: g.viewport(I[i + 1], I[i + 2], I[i + 3], I[i + 4]); i += 5; break;
      case 46: g.color(F[i + 1], F[i + 2], F[i + 3], F[i + 4]); i += 5; break;
      case 47: g.enable(I[i + 1], I[i + 2] !== 0); i += 3; break;
      case 48: g.clientState(I[i + 1], I[i + 2] !== 0); i += 3; break;
      case 49: g.pointer(I[i + 1], I[i + 2], I[i + 3], I[i + 4], I[i + 5]); i += 6; break;
      case 50: g.interleaved(I[i + 1], I[i + 2], I[i + 3]); i += 4; break;
      case 51: g.drawElements(I[i + 1], I[i + 2], I[i + 3], I[i + 4]); i += 5; break;
      case 52: g.deleteTexture(I[i + 1]); i += 2; break;
      case 53: g.deleteBuffer(I[i + 1]); i += 2; break;
      case 54: g.load(F[i + 1], F[i + 2], F[i + 3], F[i + 4], F[i + 5], F[i + 6], F[i + 7], F[i + 8], F[i + 9], F[i + 10], F[i + 11], F[i + 12], F[i + 13], F[i + 14], F[i + 15], F[i + 16]); i += 17; break;
      default: throw new Error("HD: no call " + I[i]);
    }
  }
  return true;
}

function academyGlOn(c) {
  const UNITS = 3, LIGHTS = 8;
  const I = () => new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]);
  const T1D = 0x0DE0, T2D = 0x0DE1, T3D = 0x806F, CUBE = 0x8513;
  const TEXTURE = 0x1702, PREVIOUS = 0x8578, CONSTANT = 0x8576, PRIMARY = 0x8577, MODULATE = 0x2100, REPLACE = 0x1E01, ADD = 0x0104;
  let clock = 1; // each change of a uniform's value takes the next number; a program knows the number it last sent
  // a frame puts some 3,000 matrices aside: each depth's stays, to be written over
  const copy = (to, from) => { for (let i = 0; i < 16; i++) to[i] = from[i]; };
  const stack = (first = I()) => ({ at: [first], top: 0, m: first, v: ++clock,
    push() { const m = this.at[++this.top] || (this.at[this.top] = I()); copy(m, this.m); this.m = m; }, pop() { if (this.top) { this.m = this.at[--this.top]; this.v = ++clock; } } });
  const units = [], view = stack(), project = stack();
  for (let i = 0; i < UNITS; i++) units.push({
    bound: { [T1D]: 0, [T2D]: 0, [T3D]: 0, [CUBE]: 0 }, on: { [T1D]: false, [T2D]: false, [T3D]: false, [CUBE]: false }, real: { [T2D]: 0, [T3D]: 0, [CUBE]: 0 }, m: stack(),
    env: { 0x2200: MODULATE, 0x8571: MODULATE, 0x8572: MODULATE, 0x8580: TEXTURE, 0x8581: PREVIOUS, 0x8582: CONSTANT, 0x8588: TEXTURE, 0x8589: PREVIOUS, 0x858A: CONSTANT,
      0x8590: 0x300, 0x8591: 0x300, 0x8592: 0x302, 0x8598: 0x302, 0x8599: 0x302, 0x859A: 0x302, 0x8573: 1, 0x0D1C: 1 },
    color: [0, 0, 0, 0], colorV: ++clock, gen: [false, false, false, false], genMode: [0x2400, 0x2400, 0x2400, 0x2400], genV: ++clock,
    state: null, object: new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]), eye: new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]),
  });
  const lights = [];
  for (let i = 0; i < LIGHTS; i++) lights.push({ on: false, pos: [0, 0, 1, 0], diffuse: i ? [0, 0, 0] : [1, 1, 1], fade: [1, 0, 0] });
  let lightV = ++clock, fogV = ++clock, localV = ++clock, keyOld = true, program = null;
  const on = { alpha: false, fog: false, light: false, program: false }, ambient = [0.2, 0.2, 0.2], fog = { color: [0, 0, 0], start: 0, end: 1 };
  const locals = new Float32Array(67 * 4);
  let unit = 0, clientUnit = 0, mode = 0x1700, lineWidth = 1;

  // ---- what is drawn to: a picture of our own, so that a frame stays when the page has taken it, and with it the samples asked for
  let W = 1, H = 1, samples = 0;
  const target = c.createFramebuffer(), colour = c.createRenderbuffer(), depth = c.createRenderbuffer();
  const plain = c.createFramebuffer(), plainColour = c.createRenderbuffer(); // the samples made one: WebGL copies samples only to a picture of the same format, which the canvas is not
  function size(w, h, s) {
    if (w === W && h === H && s === samples) return;
    [W, H, samples] = [w, h, s];
    c.bindRenderbuffer(c.RENDERBUFFER, colour);
    c.renderbufferStorageMultisample(c.RENDERBUFFER, s, c.RGBA8, w, h);
    c.bindRenderbuffer(c.RENDERBUFFER, depth);
    c.renderbufferStorageMultisample(c.RENDERBUFFER, s, c.DEPTH_COMPONENT24, w, h);
    c.bindFramebuffer(c.FRAMEBUFFER, target);
    c.framebufferRenderbuffer(c.FRAMEBUFFER, c.COLOR_ATTACHMENT0, c.RENDERBUFFER, colour);
    c.framebufferRenderbuffer(c.FRAMEBUFFER, c.DEPTH_ATTACHMENT, c.RENDERBUFFER, depth);
    if (!s) return;
    c.bindRenderbuffer(c.RENDERBUFFER, plainColour);
    c.renderbufferStorage(c.RENDERBUFFER, c.RGBA8, w, h);
    c.bindFramebuffer(c.FRAMEBUFFER, plain);
    c.framebufferRenderbuffer(c.FRAMEBUFFER, c.COLOR_ATTACHMENT0, c.RENDERBUFFER, plainColour);
    c.bindFramebuffer(c.FRAMEBUFFER, target);
  }
  function resolve() { // READ_FRAMEBUFFER: a picture without samples
    c.bindFramebuffer(c.READ_FRAMEBUFFER, target);
    if (!samples) return;
    c.bindFramebuffer(c.DRAW_FRAMEBUFFER, plain);
    if (caps.get(c.SCISSOR_TEST)) c.disable(c.SCISSOR_TEST);
    c.blitFramebuffer(0, 0, W, H, 0, 0, W, H, c.COLOR_BUFFER_BIT, c.NEAREST);
    if (caps.get(c.SCISSOR_TEST)) c.enable(c.SCISSOR_TEST);
    c.bindFramebuffer(c.READ_FRAMEBUFFER, plain);
  }
  function show() {
    flush();
    if (glCanvas.width !== W || glCanvas.height !== H) { glCanvas.width = W; glCanvas.height = H; }
    resolve();
    c.bindFramebuffer(c.DRAW_FRAMEBUFFER, null);
    if (caps.get(c.SCISSOR_TEST)) c.disable(c.SCISSOR_TEST);
    c.blitFramebuffer(0, 0, W, H, 0, 0, W, H, c.COLOR_BUFFER_BIT, c.NEAREST);
    if (caps.get(c.SCISSOR_TEST)) c.enable(c.SCISSOR_TEST);
    c.bindFramebuffer(c.FRAMEBUFFER, target);
  }

  // ---- shaders
  const ARG = (u, src, op, alpha) => {
    const s = src === TEXTURE ? `x${u}` : src === CONSTANT ? `C[${u}]` : src === PRIMARY ? "vc" : "r";
    const a = op === 0x302 || op === 0x303, no = op === 0x301 || op === 0x303;
    const v = alpha ? `${s}.a` : a ? `vec3(${s}.a)` : `${s}.rgb`;
    return no ? `(1.-${v})` : v;
  };
  const COMBINE = (f, a, b, d) => f === REPLACE ? a : f === MODULATE ? `${a}*${b}` : f === ADD ? `${a}+${b}` : f === 0x8574 ? `${a}+${b}-.5` : f === 0x8575 ? `mix(${b},${a},${d})` : f === 0x84E7 ? `${a}-${b}` : a;
  const target1 = (u) => { for (const t of [CUBE, T3D, T2D, T1D]) if (u.on[t] && u.bound[t]) return t; return 0; };
  const programs = new Map();
  // A frame changes how the textures are combined some 1,400 times, back and forth between the same few ways: each way a unit can
  // be is one object with a number, which knows the way each change of it leads to, so the program is found without a text made.
  const states = new Map(), found = new Map();
  function state(u) {
    const key = `${target1(u)},${[T1D, T2D, T3D, CUBE].map((t) => `${u.on[t] | 0}${u.bound[t] ? 1 : 0}`)},${u.gen},${u.genMode},${Object.values(u.env)}`;
    let s = states.get(key);
    if (!s) states.set(key, s = { n: states.size, next: new Map() });
    return s;
  }
  /** Unit [u] changed: what [k] names is now [v]. */
  function changed(u, k, v) {
    keyOld = true;
    const was = u.state;
    if (!was) return;
    const step = k * 0x10000 + v;
    let s = was.next.get(step);
    if (!s) was.next.set(step, s = state(u));
    u.state = s;
  }
  function make(key, targets, nl) {
    const S = { [T1D]: "sampler2D", [T2D]: "sampler2D", [T3D]: "sampler3D", [CUBE]: "samplerCube" };
    let v = `#version 300 es
precision highp float; precision highp int;
layout(location=0) in vec4 p; layout(location=1) in vec3 n; layout(location=2) in vec4 k;
layout(location=3) in vec4 t0; layout(location=4) in vec4 t1; layout(location=5) in vec4 t2;
uniform mat4 M, P, T[3]; uniform vec3 A; uniform vec4 L[${Math.max(1, nl * 3)}], O[12], E[12], Z[67];
out vec4 vc, v0, v1, v2; out float z; invariant gl_Position;
void main() {
  vec4 e = M * p;
  gl_Position = P * e;
`, f = "";
    if (on.program) { // the one the client has (LiquidMaterialRenderer): the ground's surface stirred by its table of noise
      v += `  vec4 w = T[1] * e;
  vec2 a = floor(fract(vec2(w.x + w.z, w.z - w.x) * 0.0001220703125) * 64.);
  a = vec2(Z[int(a.x)].x, Z[int(a.y)].y) * Z[64].x;
  v0 = vec4(w.xz * 0.0078125 + a, 0, 1);
  v1 = vec4(w.xz * 0.0009765625, Z[65].x, Z[65].w);
  v2 = vec4(0, 0, 0, 1);
  vc = clamp(vec4(k.rgb * Z[66].rgb, 1), 0., 1.);
  z = gl_Position.z;
`;
    } else {
      v += "  z = abs(e.z);\n";
      if (on.light) {
        v += "  vec3 m = mat3(M) * n, s = A * k.rgb;\n";
        for (let i = 0; i < nl; i++) v += `  { vec4 l = L[${i * 3}]; vec3 d = l.xyz - e.xyz * l.w; float q = length(d); vec3 g = L[${i * 3 + 2}].xyz;
    s += k.rgb * L[${i * 3 + 1}].rgb * max(dot(m, d / max(q, 1e-6)), 0.) * (l.w == 0. ? 1. : 1. / max(g.x + g.y * q + g.z * q * q, 1e-9)); }\n`;
        v += "  vc = clamp(vec4(s, k.a), 0., 1.);\n";
      } else v += "  vc = clamp(k, 0., 1.);\n";
      units.forEach((u, i) => {
        if (!targets[i]) { v += `  v${i} = vec4(0, 0, 0, 1);\n`; return; }
        v += `  { vec4 q = t${i};\n`;
        if (u.gen.includes(true) && u.genMode.includes(0x8511)) v += "    vec3 m = mat3(M) * n;\n";
        u.gen.forEach((g, j) => { if (g) v += `    q.${"xyzw"[j]} = ${u.genMode[j] === 0x2400 ? `dot(e, E[${i * 4 + j}])` : u.genMode[j] === 0x2401 ? `dot(p, O[${i * 4 + j}])` : `m.${"xyz"[j]}`};\n`; });
        v += `    v${i} = T[${i}] * q; }\n`;
      });
    }
    v += "}";
    f = `#version 300 es
precision highp float; precision highp sampler3D;
in vec4 vc, v0, v1, v2; in float z; uniform vec4 C[3], F; uniform vec2 R; uniform float Q; out vec4 o;
${targets.map((t, i) => t ? `uniform ${S[t]} s${i};` : "").join(" ")}
void main() {
  vec4 r = vc;
`;
    units.forEach((u, i) => {
      const t = targets[i], e = u.env;
      if (!t) return;
      f += `  vec4 x${i} = ${t === CUBE ? `texture(s${i}, v${i}.xyz)` : t === T1D ? `texture(s${i}, vec2(v${i}.x / v${i}.w, .5))` : t === T3D ? `texture(s${i}, v${i}.xyz / v${i}.w)` : `texture(s${i}, v${i}.xy / v${i}.w)`};\n`;
      if (e[0x2200] !== 0x8570) { f += `  r = ${e[0x2200] === REPLACE ? `x${i}` : `r * x${i}`};\n`; return; }
      const g = (a, k) => a ? ARG(i, e[0x8588 + k], e[0x8598 + k], true) : ARG(i, e[0x8580 + k], e[0x8590 + k], false);
      f += `  r = clamp(vec4((${COMBINE(e[0x8571], g(0, 0), g(0, 1), g(0, 2))}) * ${e[0x8573].toFixed(1)}, (${COMBINE(e[0x8572], g(1, 0), g(1, 1), g(1, 2))}) * ${e[0x0D1C].toFixed(1)}), 0., 1.);\n`;
    });
    if (on.alpha) f += "  if (r.a <= Q) discard;\n";
    if (on.fog) f += "  r.rgb = mix(F.rgb, r.rgb, clamp((R.y - z) / (R.y - R.x), 0., 1.));\n";
    f += "  o = r;\n}";
    const p = compile(v, f), at = (n) => c.getUniformLocation(p, n);
    const made = { p, targets, sent: unsent(), at: Object.fromEntries(["M", "P", "T", "A", "L", "O", "E", "Z", "C", "F", "R", "Q"].map((n) => [n, at(n)])) };
    c.useProgram(p);
    targets.forEach((t, i) => t && c.uniform1i(at("s" + i), i));
    programs.set(key, made);
    return made;
  }
  /** What a program has been sent: its matrices as they were, and the number each other uniform had. */
  const unsent = () => ({ m: new Float32Array(16), p: new Float32Array(16), t: new Float32Array(48) });
  function compile(v, f) {
    const p = c.createProgram();
    for (const [t, s] of [[c.VERTEX_SHADER, v], [c.FRAGMENT_SHADER, f]]) { const o = c.createShader(t); c.shaderSource(o, s); c.compileShader(o); c.attachShader(p, o); }
    c.linkProgram(p);
    if (!c.getProgramParameter(p, c.LINK_STATUS) && !c.isContextLost()) {
      const why = c.getAttachedShaders(p).map((o) => c.getShaderInfoLog(o)).join("\n");
      throw new Error("a shader of the HD's: " + why + c.getProgramInfoLog(p) + "\n" + v + "\n" + f);
    }
    return p;
  }

  // A fragment shader of the client's own (AcademyGlUi), in the GLSL of its OpenGL: the names WebGL's has no more are this page's here,
  // and what takes the flat vertices to it is written for it. While one is in use, it draws them.
  const theirs = new Map(), uniforms = [];
  let their = null;
  function theirProgram(source) {
    const p = compile(`#version 300 es
layout(location=0) in vec4 place; layout(location=3) in vec4 coord; uniform mat4 M, P, T[3]; out vec4 tex0;
void main() { tex0 = T[0] * coord; gl_Position = P * M * place; }`, `#version 300 es
precision highp float; in vec4 tex0; out vec4 shown;
` + source.replaceAll("gl_TexCoord[0]", "tex0").replaceAll("gl_FragColor", "shown").replaceAll("texture2D", "texture"));
    return { p, targets: [T2D, 0, 0], sent: unsent(), at: Object.fromEntries(["M", "P", "T"].map((n) => [n, c.getUniformLocation(p, n)])) };
  }

  let used = null, alphaRef = 0, alphaV = ++clock;
  /** Sends the matrices [m] where they are not what the program has [had] already: most changes put one back as it was. */
  function matrices(at, had, m) {
    let i = 0;
    while (i < m.length && had[i] === m[i]) i++;
    if (i === m.length) return;
    for (; i < m.length; i++) had[i] = m[i];
    c.uniformMatrix4fv(at, false, m);
  }
  const T = new Float32Array(48), O = new Float32Array(48), E = new Float32Array(48), C = new Float32Array(12);
  /** The program for the state as it is, its uniforms sent. Immediate vertices ([flat]) are already where the view puts them. */
  function ready(flat) {
    if (their) program = their;
    else if (keyOld) {
      let nl = 0;
      if (on.light && !on.program) for (const l of lights) if (l.on) nl++;
      let n = nl * 16 + (on.alpha ? 8 : 0) + (on.fog ? 4 : 0) + (on.light ? 2 : 0) + (on.program ? 1 : 0);
      for (const u of units) n = n * 4096 + (u.state || (u.state = state(u))).n;
      program = found.get(n);
      if (!program) {
        const targets = units.map(target1);
        let key = `${on.alpha | 0}${on.fog | 0}${on.light | 0}${on.program | 0}${nl}`;
        units.forEach((u, i) => { if (targets[i]) key += `|${targets[i]},${u.gen},${u.gen.includes(true) ? u.genMode : ""},${Object.values(u.env)}`; else key += "|"; });
        found.set(n, program = programs.get(key) || make(key, targets, nl));
      }
      program.nl = nl;
      keyOld = false;
    }
    const p = program, s = p.sent, at = p.at;
    if (used !== p.p) c.useProgram(used = p.p);
    for (let i = 0; i < UNITS; i++) if (p.targets[i]) hold(i, p.targets[i]);
    const m = flat ? -1 : view.v;
    if (s.M !== m) { s.M = m; matrices(at.M, s.m, flat ? ONE : view.m); }
    if (s.P !== project.v) { s.P = project.v; matrices(at.P, s.p, project.m); }
    let v = Math.max(units[0].m.v, units[1].m.v, units[2].m.v);
    if (at.T && s.T !== v) { s.T = v; for (let i = 0; i < UNITS; i++) T.set(units[i].m.m, i * 16); matrices(at.T, s.t, T); }
    v = Math.max(units[0].genV, units[1].genV, units[2].genV);
    if ((at.O || at.E) && s.G !== v) {
      s.G = v;
      units.forEach((u, i) => { O.set(u.object, i * 16); E.set(u.eye, i * 16); });
      if (at.O) c.uniform4fv(at.O, O);
      if (at.E) c.uniform4fv(at.E, E);
    }
    v = Math.max(units[0].colorV, units[1].colorV, units[2].colorV);
    if (at.C && s.C !== v) { s.C = v; units.forEach((u, i) => C.set(u.color, i * 4)); c.uniform4fv(at.C, C); }
    if ((at.A || at.L) && s.L !== lightV) {
      s.L = lightV;
      c.uniform3fv(at.A, ambient);
      if (p.nl) c.uniform4fv(at.L, lights.filter((l) => l.on).flatMap((l) => [...l.pos, ...l.diffuse, 0, ...l.fade, 0]));
    }
    if (at.F && s.F !== fogV) { s.F = fogV; c.uniform4f(at.F, ...fog.color, 1); c.uniform2f(at.R, fog.start, fog.end); }
    if (at.Q && s.Q !== alphaV) { s.Q = alphaV; c.uniform1f(at.Q, alphaRef); }
    if (at.Z && s.Z !== localV) { s.Z = localV; c.uniform4fv(at.Z, locals); }
  }
  const ONE = I();

  // ---- textures
  const textures = new Map(), names = { next: 1 };
  let realUnit = 0;
  const real = (t) => t === T1D ? T2D : t; // a texture of one row is one of two dimensions here
  /** Puts unit [i]'s texture of kind [t] where WebGL draws from (and, [edit], where it changes one). */
  function hold(i, t, edit) {
    const u = units[i], id = u.bound[t], k = real(t);
    if (u.real[k] === id && !edit) return;
    if (realUnit !== i) c.activeTexture(c.TEXTURE0 + (realUnit = i));
    if (u.real[k] === id) return;
    u.real[k] = id;
    let o = null;
    if (id && !(o = textures.get(id))) textures.set(id, o = c.createTexture());
    c.bindTexture(k, o);
  }
  /** One and two channels become four: WebGL's own kinds of them are not in every shape of texture. */
  function rgba(b, format) {
    if (!b || format === c.RGBA) return b;
    const n = format === c.ALPHA ? 1 : 2, out = new Uint8Array(b.length / n * 4);
    for (let i = 0, o = 0; o < out.length; i += n, o += 4) {
      if (n === 1) out[o + 3] = b[i]; else { out[o] = out[o + 1] = out[o + 2] = b[i]; out[o + 3] = b[i + 1]; }
    }
    return out;
  }
  const texel = (format) => format === c.ALPHA ? 1 : format === c.LUMINANCE_ALPHA ? 2 : 4;
  function unbound(id) { for (const u of units) for (const t of [T1D, T2D, T3D, CUBE]) { if (u.bound[t] === id) { u.bound[t] = 0; changed(u, t, 0); } if (u.real[t] === id) u.real[t] = -1; } }

  // ---- arrays: 0 place, 1 normal, 2 colour, 3 to 5 the units' texture places
  const buffers = new Map(), arrays = [], caps = new Map([[c.SCISSOR_TEST, false]]);
  for (let i = 0; i < 6; i++) arrays.push({ on: false, buffer: 0, size: 4, type: c.FLOAT, stride: 0, at: 0, set: { on: false, key: "" } });
  const arrayVao = c.createVertexArray(), flatVao = c.createVertexArray(), stream = c.createBuffer(), flatBuffer = c.createBuffer();
  let arrayBuffer = 0, elementBuffer = 0, elementSet = undefined, color = [1, 1, 1, 1], colorSent = "";
  let vaoNow = flatVao;
  /** The set of arrays drawn from and changed from here on. */
  function vao(v) { if (vaoNow !== v) c.bindVertexArray(vaoNow = v); }
  c.bindVertexArray(flatVao);
  c.bindBuffer(c.ARRAY_BUFFER, flatBuffer);
  for (const [i, n, t, norm, o] of [[0, 3, c.FLOAT, false, 0], [2, 4, c.UNSIGNED_BYTE, true, 12], [3, 2, c.FLOAT, false, 16], [4, 2, c.FLOAT, false, 24]]) { c.enableVertexAttribArray(i); c.vertexAttribPointer(i, n, t, norm, 32, o); }
  vao(arrayVao);
  c.vertexAttrib3f(1, 0, 0, 1);
  function pointer(i, size, type, stride, at) {
    const a = arrays[i];
    a.size = size; a.type = type; a.stride = stride; a.at = at; a.buffer = arrayBuffer;
  }
  /** Buffer [id], filled when it is first drawn from: the client gives a model's indices as an array's, and WebGL holds a buffer to the kind it was first. */
  const waiting = new Map();
  function filled(id, t) {
    let o = buffers.get(id);
    if (o) { c.bindBuffer(t, o); return; }
    buffers.set(id, o = c.createBuffer());
    c.bindBuffer(t, o);
    const w = waiting.get(id);
    if (w) { c.bufferData(t, w[0], w[1]); waiting.delete(id); }
  }
  /** Vertices the client keeps to itself: its calls for the places, colours and so on of one model name one stretch of memory, sent once. */
  const LOOSE = -1;
  let looseAt = -1, looseSize = 0;
  function loose(b) {
    arrayBuffer = LOOSE;
    if (looseAt === b.byteOffset && looseSize === b.length) return;
    flush();
    looseAt = b.byteOffset; looseSize = b.length;
    filled(LOOSE, c.ARRAY_BUFFER);
    c.bufferData(c.ARRAY_BUFFER, b, c.STREAM_DRAW);
  }
  // A frame draws some 7,000 pieces of models that stay as they are: a piece's arrays, set once and kept (a vertex array of WebGL's),
  // are one call instead of six. Kept from the third time the same arrays are drawn: a model that moves has new ones each frame.
  const KEEP = 3, kept = new Map(), pieces = new Map(); // by the places' buffer, then the indices'; and every piece a buffer is in
  const same = (k) => { for (let i = 0; i < 6; i++) { const a = arrays[i], b = k.arrays[i]; if (a.on !== b.on || a.on && (a.buffer !== b.buffer || a.at !== b.at || a.stride !== b.stride || a.size !== b.size || a.type !== b.type)) return false; } return true; };
  /** The arrays and indices as they are now, bound as a piece of their own; false: they are not kept (yet). */
  function piece() {
    if (!arrays[0].on || !elementBuffer) return false;
    for (let i = 0; i < 6; i++) if (arrays[i].on && arrays[i].buffer <= 0) return false;
    let of = kept.get(arrays[0].buffer);
    if (!of) kept.set(arrays[0].buffer, of = new Map());
    let list = of.get(elementBuffer);
    if (!list) of.set(elementBuffer, list = []);
    let k = null;
    for (let n = list.length, i = 0, j = list.next || 0; i < n; i++, j++) { // from the one after the last found: they come in the same order each frame
      if (j >= n) j = 0;
      if (same(list[j])) { k = list[j]; list.next = j + 1; break; }
    }
    if (!k) {
      k = { seen: 0, vao: null, element: elementBuffer, arrays: arrays.map((a) => ({ on: a.on, buffer: a.buffer, size: a.size, type: a.type, stride: a.stride, at: a.at })), list };
      list.push(k);
      for (const id of new Set([elementBuffer, ...k.arrays.filter((a) => a.on).map((a) => a.buffer)])) { if (!pieces.has(id)) pieces.set(id, new Set()); pieces.get(id).add(k); }
    }
    if (!k.vao) {
      if (++k.seen < KEEP) return false;
      vao(k.vao = c.createVertexArray());
      k.arrays.forEach((a, i) => { if (!a.on) return; filled(a.buffer, c.ARRAY_BUFFER); c.enableVertexAttribArray(i); c.vertexAttribPointer(i, a.size, a.type, a.type === c.UNSIGNED_BYTE, a.stride, a.at); });
      filled(elementBuffer, c.ELEMENT_ARRAY_BUFFER);
    }
    vao(k.vao);
    looseAt = -1;
    if (!arrays[2].on) c.vertexAttrib4f(2, color[0], color[1], color[2], color[3]);
    return true;
  }
  /** Buffer [id] goes: so do the pieces drawn from it. */
  function unkept(id) {
    for (const k of pieces.get(id) || []) {
      if (k.vao) { if (vaoNow === k.vao) vao(arrayVao); c.deleteVertexArray(k.vao); }
      k.list.splice(k.list.indexOf(k), 1);
      for (const other of [k.element, ...k.arrays.map((a) => a.buffer)]) if (other !== id) pieces.get(other)?.delete(k);
      if (!k.list.length) kept.get(k.arrays[0].buffer)?.delete(k.element);
    }
    pieces.delete(id);
    kept.delete(id);
  }
  function applyArrays() {
    vao(arrayVao);
    looseAt = -1;
    for (let i = 0; i < 6; i++) {
      const a = arrays[i], s = a.set;
      if (a.on !== s.on) { (s.on = a.on) ? c.enableVertexAttribArray(i) : c.disableVertexAttribArray(i); }
      if (a.on && (s.buffer !== a.buffer || s.at !== a.at || s.stride !== a.stride || s.size !== a.size || s.type !== a.type)) {
        filled(a.buffer, c.ARRAY_BUFFER);
        c.vertexAttribPointer(i, a.size, a.type, a.type === c.UNSIGNED_BYTE, a.stride, a.at);
        s.buffer = a.buffer; s.at = a.at; s.stride = a.stride; s.size = a.size; s.type = a.type;
      }
    }
    if (!arrays[2].on) c.vertexAttrib4f(2, color[0], color[1], color[2], color[3]);
  }

  // ---- immediate vertices: moved by the view as they come, and drawn together until something else changes
  const FLAT = 4096, floats = new Float32Array(FLAT * 8), bytes = new Uint8Array(floats.buffer);
  let count = 0, kind = 0, begun = 0, first = 0, s0 = 0, r0 = 0, s1 = 0, r1 = 0;
  const rgb = new Uint8Array([255, 255, 255, 255]);
  function flush() {
    if (!count) return;
    const n = count;
    count = 0;
    ready(true);
    vao(flatVao);
    c.bindBuffer(c.ARRAY_BUFFER, flatBuffer);
    c.bufferData(c.ARRAY_BUFFER, floats.subarray(0, n * 8), c.STREAM_DRAW);
    c.drawArrays(kind, 0, n);
  }
  /** The shape that ends here, from vertex [first] on, as separate triangles or lines. */
  function finish() {
    const n = count - first;
    if (begun === 6) { // a fan: 0 1 2, 0 2 3...
      if (n === 4) { count++; floats.copyWithin((first + 5) * 8, (first + 3) * 8, (first + 4) * 8); floats.copyWithin((first + 3) * 8, first * 8, (first + 1) * 8); floats.copyWithin((first + 4) * 8, (first + 2) * 8, (first + 3) * 8); count++; return; }
      const v = floats.slice(first * 8, count * 8);
      count = first;
      for (let i = 2; i < n; i++) for (const j of [0, i - 1, i]) { floats.set(v.subarray(j * 8, j * 8 + 8), count * 8); count++; }
    } else if (begun === 2 || begun === 3 || begun === 1) {
      const v = floats.slice(first * 8, count * 8), pairs = [];
      count = first;
      if (begun === 1) for (let i = 0; i + 1 < n; i += 2) pairs.push([i, i + 1]); else for (let i = 0; i + 1 < n + (begun === 2 ? 1 : 0); i++) pairs.push([i, (i + 1) % n]);
      for (const [a, b] of pairs) {
        if (lineWidth === 1) { for (const j of [a, b]) { floats.set(v.subarray(j * 8, j * 8 + 8), count * 8); count++; } continue; }
        // a wider line is a long box: WebGL's are one pixel
        const w = lineWidth / 2 / (project.m[0] * (vw / 2) || 1), dx = v[b * 8] - v[a * 8], dy = v[b * 8 + 1] - v[a * 8 + 1], flat = Math.abs(dx) > Math.abs(dy);
        for (const [j, s] of [[a, -1], [a, 1], [b, 1], [a, -1], [b, 1], [b, -1]]) {
          floats.set(v.subarray(j * 8, j * 8 + 8), count * 8);
          floats[count * 8 + (flat ? 1 : 0)] += s * w;
          count++;
        }
      }
    }
  }
  let vw = 1;

  // ---- pixels laid straight on the frame (glDrawPixels)
  const blit = { raster: [0, 0], zoom: [1, 1], p: null, texture: c.createTexture(), vao: c.createVertexArray(), w: 0, h: 0 };
  function drawPixels(w, h, b) {
    flush();
    if (!blit.p) {
      blit.p = compile(`#version 300 es
uniform vec4 B; uniform vec2 S; out vec2 v;
void main() { vec2 q = vec2(gl_VertexID & 1, gl_VertexID >> 1); v = q * S; gl_Position = vec4(B.xy + q * B.zw, 0, 1); }`, `#version 300 es
precision highp float; in vec2 v; uniform sampler2D s; uniform float Q; out vec4 o;
void main() { o = texelFetch(s, ivec2(v), 0).bgra; if (o.a <= Q) discard; }`);
      blit.at = Object.fromEntries(["B", "S", "Q"].map((n) => [n, c.getUniformLocation(blit.p, n)]));
    }
    c.useProgram(used = blit.p);
    if (realUnit !== 0) c.activeTexture(c.TEXTURE0 + (realUnit = 0));
    c.bindTexture(T2D, blit.texture);
    if (blit.w < w || blit.h < h) {
      [blit.w, blit.h] = [Math.max(blit.w, w), Math.max(blit.h, h)];
      c.texImage2D(T2D, 0, c.RGBA8, blit.w, blit.h, 0, c.RGBA, c.UNSIGNED_BYTE, null);
      c.texParameteri(T2D, c.TEXTURE_MIN_FILTER, c.NEAREST);
    }
    c.texSubImage2D(T2D, 0, 0, 0, w, h, c.RGBA, c.UNSIGNED_BYTE, b);
    c.uniform4f(blit.at.B, blit.raster[0], blit.raster[1], w * blit.zoom[0] * 2 / vw, h * blit.zoom[1] * 2 / vh);
    c.uniform2f(blit.at.S, w, h);
    c.uniform1f(blit.at.Q, on.alpha ? alphaRef : -1);
    const cull = caps.get(c.CULL_FACE), test = caps.get(c.DEPTH_TEST);
    if (cull) c.disable(c.CULL_FACE);
    if (test) c.disable(c.DEPTH_TEST);
    vao(blit.vao);
    c.drawArrays(c.TRIANGLE_STRIP, 0, 4);
    if (cull) c.enable(c.CULL_FACE);
    if (test) c.enable(c.DEPTH_TEST);
    units[0].real[T2D] = -1;
  }
  let vh = 1;

  // ---- matrices
  const current = () => mode === 0x1700 ? view : mode === 0x1701 ? project : units[unit].m;
  function changing(s) { if (s !== view) flush(); s.v = ++clock; return s.m; }
  const before = I(), by = new Float64Array(16);
  function multiply(s, b) {
    const m = changing(s), a = before;
    copy(a, m);
    for (let i = 0; i < 4; i++) for (let j = 0; j < 4; j++) m[i * 4 + j] = a[j] * b[i * 4] + a[4 + j] * b[i * 4 + 1] + a[8 + j] * b[i * 4 + 2] + a[12 + j] * b[i * 4 + 3];
  }
  /** Row vector [p] times the inverse of the view (a turn, a scale and a move). */
  function eyePlane(p, out, o) {
    const m = view.m, a = m[0], b = m[4], d = m[8], e = m[1], f = m[5], g = m[9], h = m[2], i = m[6], j = m[10];
    const A = f * j - g * i, B = d * i - b * j, D = b * g - d * f, det = a * A + e * B + h * D || 1;
    const x = (p[0] * A + p[1] * (g * h - e * j) + p[2] * (e * i - f * h)) / det;
    const y = (p[0] * B + p[1] * (a * j - d * h) + p[2] * (b * h - a * i)) / det;
    const z = (p[0] * D + p[1] * (d * e - a * g) + p[2] * (a * f - b * e)) / det;
    out[o] = x; out[o + 1] = y; out[o + 2] = z;
    out[o + 3] = p[3] - x * m[12] - y * m[13] - z * m[14];
  }

  // ---- pictures the client draws to in place of the frame (AcademyGlUi), by its numbers; 0 is the frame
  const frames = new Map(), stores = new Map();
  function made(all, id, make) { let o = all.get(id); if (!o) all.set(id, o = make()); return o; }

  const saved = [], lists = new Map();
  let list = null;
  const gl = {
    canvas(w, h) { flush(); size(w, h, samples); },
    samples(n) { flush(); size(W, H, Math.min(n, c.getParameter(c.MAX_SAMPLES))); },
    show,
    // the bottom left [w] x [h] of the frame: the one a resize falls in is drawn at the client's new size on a picture that takes it after the swap
    read(b, w, h) {
      show();
      c.bindFramebuffer(c.READ_FRAMEBUFFER, null);
      c.readPixels(0, 0, w, h, c.RGBA, c.UNSIGNED_BYTE, b);
      for (let i = 0; i < b.length; i += 4) { const r = b[i]; b[i] = b[i + 2]; b[i + 2] = r; }
      c.bindFramebuffer(c.FRAMEBUFFER, target);
    },
    enable(k, is) {
      const u = units[unit];
      if (k in u.on) { if (u.on[k] === is) return; flush(); u.on[k] = is; changed(u, k, is ? 3 : 2); return; }
      if (k >= 0x0C60 && k <= 0x0C63) { if (u.gen[k - 0x0C60] === is) return; flush(); u.gen[k - 0x0C60] = is; changed(u, k, is ? 1 : 0); return; }
      if (k >= 0x4000 && k < 0x4000 + LIGHTS) { const l = lights[k - 0x4000]; if (l.on === is) return; flush(); l.on = is; lightV = ++clock; keyOld = true; return; }
      const mine = { 0x0BC0: "alpha", 0x0B60: "fog", 0x0B50: "light", 0x8620: "program" }[k];
      if (mine) { if (on[mine] === is) return; flush(); on[mine] = is; keyOld = true; return; }
      if (k === c.BLEND || k === c.DEPTH_TEST || k === c.CULL_FACE || k === c.SCISSOR_TEST) {
        if (caps.get(k) === is) return;
        flush();
        caps.set(k, is);
        is ? c.enable(k) : c.disable(k);
      }
    },
    isEnabled(k) { return !!caps.get(k); },
    push(bits) { // GL_ENABLE_BIT: every switch; GL_FOG_BIT: the fog's switch and its numbers
      const every = !!(bits & 0x2000);
      saved.push({ fogOn: on.fog, fog: bits & 0x80 ? { ...fog } : {}, on: every ? { ...on } : {}, caps: every ? [...caps] : [], lights: every ? lights.map((l) => l.on) : [], units: every ? units.map((u) => ({ on: { ...u.on }, gen: [...u.gen] })) : [] });
    },
    pop() {
      const s = saved.pop();
      flush();
      on.fog = s.fogOn;
      Object.assign(on, s.on);
      Object.assign(fog, s.fog);
      for (const [k, is] of s.caps) gl.enable(k, is);
      s.lights.forEach((is, i) => { lights[i].on = is; });
      s.units.forEach((u, i) => { Object.assign(units[i].on, u.on); units[i].gen = u.gen; units[i].state = null; });
      fogV = lightV = ++clock;
      keyOld = true;
    },
    // the frame
    clear(bits) { flush(); c.clear(bits); },
    clearColor(r, g, b, a) { flush(); c.clearColor(r, g, b, a); },
    clearDepth(d) { c.clearDepth(d); },
    viewport(x, y, w, h) { flush(); vw = w; vh = h; c.viewport(x, y, w, h); },
    scissor(x, y, w, h) { flush(); c.scissor(x, y, w, h); },
    blendFunc(a, b) { flush(); c.blendFunc(a, b); },
    blendFuncSeparate(a, b, d, e) { flush(); c.blendFuncSeparate(a, b, d, e); },
    depthMask(is) { flush(); c.depthMask(is); },
    depthFunc(f) { flush(); c.depthFunc(f); },
    cullFace(f) { flush(); c.cullFace(f); },
    alphaRef(r) { flush(); alphaRef = r; alphaV = ++clock; },
    lineWidth(w) { flush(); lineWidth = w; },
    // the client's own pictures and shader
    bindFramebuffer(t, id) { flush(); c.bindFramebuffer(t, id ? made(frames, id, () => c.createFramebuffer()) : target); },
    framebufferTexture(t, at, id) { c.framebufferTexture2D(t, at, T2D, textures.get(id), 0); },
    framebufferRenderbuffer(t, at, id) { c.framebufferRenderbuffer(t, at, c.RENDERBUFFER, stores.get(id)); },
    framebufferStatus(t) { return c.isContextLost() ? c.FRAMEBUFFER_COMPLETE : c.checkFramebufferStatus(t); },
    bindRenderbuffer(id) { c.bindRenderbuffer(c.RENDERBUFFER, made(stores, id, () => c.createRenderbuffer())); },
    renderbufferStorage(n, format, w, h) { c.renderbufferStorageMultisample(c.RENDERBUFFER, n, format, w, h); },
    blitFramebuffer(...a) { flush(); c.blitFramebuffer(...a); },
    deleteFramebuffer(id) { flush(); c.deleteFramebuffer(frames.get(id) || null); frames.delete(id); },
    deleteRenderbuffer(id) { flush(); c.deleteRenderbuffer(stores.get(id) || null); stores.delete(id); },
    maxSamples() { return c.getParameter(c.MAX_SAMPLES); },
    linkProgram(id, source) {
      try { theirs.set(id, theirProgram(source)); return true; } catch (e) { console.error(e.message); return false; }
    },
    deleteProgram(id) { const p = theirs.get(id); if (p) { flush(); c.deleteProgram(p.p); theirs.delete(id); } },
    useProgram(id) { flush(); their = theirs.get(id) || null; if (their) c.useProgram(used = their.p); keyOld = true; },
    uniformAt(id, name) { return uniforms.push(c.getUniformLocation(theirs.get(id).p, name)) - 1; },
    uniform1f(at, x) { flush(); c.uniform1f(uniforms[at], x); },
    uniform2f(at, x, y) { flush(); c.uniform2f(uniforms[at], x, y); },
    // matrices
    matrixMode(m) { mode = m; },
    identity() { copy(changing(current()), ONE); },
    load(a, b, d, e, f, g, h, i, j, k, l, n, o, p, q, r) {
      const m = changing(current());
      m[0] = a; m[1] = b; m[2] = d; m[3] = e; m[4] = f; m[5] = g; m[6] = h; m[7] = i; m[8] = j; m[9] = k; m[10] = l; m[11] = n; m[12] = o; m[13] = p; m[14] = q; m[15] = r;
    },
    pushMatrix() { current().push(); },
    popMatrix() { if (current() !== view) flush(); current().pop(); },
    translate(x, y, z) { const m = changing(current()); for (let i = 0; i < 4; i++) m[12 + i] += m[i] * x + m[4 + i] * y + m[8 + i] * z; },
    scale(x, y, z) { const m = changing(current()); for (let i = 0; i < 4; i++) { m[i] *= x; m[4 + i] *= y; m[8 + i] *= z; } },
    rotate(a, x, y, z) {
      if (a === 0) return; // four of five
      const l = x * x + y * y + z * z === 1 ? 1 : Math.hypot(x, y, z), r = a * Math.PI / 180, s = Math.sin(r), k = Math.cos(r), n = 1 - k, b = by;
      if (!l) return;
      x /= l; y /= l; z /= l;
      b[0] = x * x * n + k; b[1] = y * x * n + z * s; b[2] = x * z * n - y * s; b[4] = x * y * n - z * s; b[5] = y * y * n + k; b[6] = y * z * n + x * s;
      b[8] = x * z * n + y * s; b[9] = y * z * n - x * s; b[10] = z * z * n + k; b[15] = 1;
      multiply(current(), b);
    },
    ortho(l, r, b, t, n, f) { multiply(current(), [2 / (r - l), 0, 0, 0, 0, 2 / (t - b), 0, 0, 0, 0, -2 / (f - n), 0, -(r + l) / (r - l), -(t + b) / (t - b), -(f + n) / (f - n), 1]); },
    // light and fog
    ambient(r, g, b) { flush(); ambient[0] = r; ambient[1] = g; ambient[2] = b; lightV = ++clock; },
    light(i, what, a, b, d, e) {
      const l = lights[i - 0x4000];
      if (!l) return;
      flush();
      if (what === 0x1203) { const m = view.m; l.pos = [0, 1, 2, 3].map((j) => m[j] * a + m[4 + j] * b + m[8 + j] * d + m[12 + j] * e); }
      else if (what === 0x1201) l.diffuse = [a, b, d];
      else if (what >= 0x1207 && what <= 0x1209) l.fade[what - 0x1207] = a;
      lightV = ++clock;
    },
    fog(what, a, b, d) {
      flush();
      if (what === 0x0B66) fog.color = [a, b, d]; else if (what === 0x0B63) fog.start = a; else if (what === 0x0B64) fog.end = a;
      fogV = ++clock;
    },
    // textures
    activeTexture(u) { unit = u - 0x84C0; },
    bindTexture(t, id) {
      const u = units[unit];
      if (u.bound[t] === id) return;
      flush();
      const other = !u.bound[t] !== !id;
      u.bound[t] = id;
      if (other) changed(u, t, id ? 1 : 0);
    },
    deleteTexture(id) { flush(); const o = textures.get(id); if (o) { unbound(id); textures.delete(id); c.deleteTexture(o); } },
    texImage(t, level, w, h, d, format, b) {
      flush();
      const data = b && rgba(b.subarray(0, w * h * d * texel(format)), format);
      hold(unit, t >= 0x8515 && t <= 0x851A ? CUBE : t, true);
      if (t === T3D) c.texImage3D(t, level, c.RGBA8, w, h, d, 0, c.RGBA, c.UNSIGNED_BYTE, data);
      else c.texImage2D(real(t), level, c.RGBA8, w, h, 0, c.RGBA, c.UNSIGNED_BYTE, data);
    },
    texStorage(t, levels, w, h) { flush(); hold(unit, t, true); c.texStorage2D(t, levels, c.RGBA8, w, h); },
    texSubImage(t, level, x, y, w, h, b) { flush(); hold(unit, t, true); c.texSubImage2D(t, level, x, y, w, h, c.RGBA, c.UNSIGNED_BYTE, b); },
    generateMipmap(t) { flush(); hold(unit, t, true); c.generateMipmap(t); },
    texParameter(t, k, v) { flush(); hold(unit, t, true); c.texParameteri(real(t), k, v); },
    texEnv(k, v) { const e = units[unit].env; if (e[k] === v) return; flush(); e[k] = v; changed(units[unit], k, v); },
    texEnvColor(r, g, b, a) { flush(); const u = units[unit]; u.color = [r, g, b, a]; u.colorV = ++clock; },
    texGen(coord, v) { const u = units[unit], i = coord - 0x2000; if (u.genMode[i] === v) return; flush(); u.genMode[i] = v; changed(u, coord, v); },
    texGenPlane(coord, k, a, b, d, e) {
      flush();
      const u = units[unit], o = (coord - 0x2000) * 4;
      if (k === 0x2501) u.object.set([a, b, d, e], o); else eyePlane([a, b, d, e], u.eye, o);
      u.genV = ++clock;
    },
    // buffers and arrays
    bindBuffer(t, id) { if (t === c.ARRAY_BUFFER) arrayBuffer = id; else elementBuffer = id; },
    bufferData(t, b, use) {
      flush();
      if (t !== c.ARRAY_BUFFER) vao(arrayVao); // a piece keeps the indices bound while it is
      const id = t === c.ARRAY_BUFFER ? arrayBuffer : elementBuffer, o = buffers.get(id);
      if (o) { c.bindBuffer(t, o); c.bufferData(t, b, use); if (t !== c.ARRAY_BUFFER) elementSet = id; } else waiting.set(id, [b.slice(), use]);
    },
    deleteBuffer(id) {
      waiting.delete(id);
      unkept(id);
      const b = buffers.get(id);
      if (!b) return;
      buffers.delete(id);
      c.deleteBuffer(b);
      if (arrayBuffer === id) arrayBuffer = 0;
      if (elementBuffer === id) elementBuffer = 0;
      if (elementSet === id) elementSet = undefined;
      for (const a of arrays) if (a.set.buffer === id) a.set.buffer = 0;
    },
    clientUnit(u) { clientUnit = u - 0x84C0; },
    clientState(k, is) { arrays[k === 0x8074 ? 0 : k === 0x8075 ? 1 : k === 0x8076 ? 2 : 3 + clientUnit].on = is; },
    pointer(what, size, type, stride, at) { pointer(what === 3 ? 3 + clientUnit : what, size, type, stride, at); },
    pointerTo(what, size, type, stride, at, b) { const was = arrayBuffer; loose(b); gl.pointer(what, size, type, stride, at); arrayBuffer = was; },
    interleaved(format, stride, at) {
      const t = arrays[3 + clientUnit];
      arrays[0].on = true;
      arrays[1].on = false;
      if (format === 0x2A27) { t.on = true; arrays[2].on = false; pointer(3 + clientUnit, 2, c.FLOAT, stride, at); pointer(0, 3, c.FLOAT, stride, at + 8); } // T2F_V3F
      else { t.on = false; arrays[2].on = true; pointer(2, 4, c.UNSIGNED_BYTE, stride, at); pointer(0, 3, c.FLOAT, stride, at + 4); } // C4UB_V3F
    },
    drawElements(m, n, type, at) {
      flush();
      if (n <= 0) return;
      ready(false);
      if (piece()) { c.drawElements(m, n, type, at); return; }
      applyArrays();
      if (elementSet !== elementBuffer) { filled(elementBuffer, c.ELEMENT_ARRAY_BUFFER); elementSet = elementBuffer; }
      c.drawElements(m, n, type, at);
    },
    drawIndices(m, n, type, b) {
      flush();
      if (n <= 0) return;
      ready(false);
      applyArrays();
      c.bindBuffer(c.ELEMENT_ARRAY_BUFFER, stream);
      elementSet = -1;
      c.bufferData(c.ELEMENT_ARRAY_BUFFER, b, c.STREAM_DRAW);
      c.drawElements(m, n, type, 0);
    },
    // immediate vertices
    color(r, g, b, a) { color = [r / 255, g / 255, b / 255, a / 255]; rgb[0] = r; rgb[1] = g; rgb[2] = b; rgb[3] = a; },
    texCoord(u, s, t) { if (u === 0) { s0 = s; r0 = t; } else { s1 = s; r1 = t; } },
    begin(m) {
      const k = m === 1 || m === 2 || m === 3 ? (lineWidth === 1 ? c.LINES : c.TRIANGLES) : c.TRIANGLES;
      if (k !== kind || count > FLAT - 512) flush();
      kind = k; begun = m; first = count;
    },
    vertex(x, y) {
      const m = view.m, o = count * 8;
      floats[o] = m[0] * x + m[4] * y + m[12];
      floats[o + 1] = m[1] * x + m[5] * y + m[13];
      floats[o + 2] = m[2] * x + m[6] * y + m[14];
      bytes[o * 4 + 12] = rgb[0]; bytes[o * 4 + 13] = rgb[1]; bytes[o * 4 + 14] = rgb[2]; bytes[o * 4 + 15] = rgb[3];
      floats[o + 4] = s0; floats[o + 5] = r0; floats[o + 6] = s1; floats[o + 7] = r1;
      count++;
    },
    end() { finish(); },
    // pixels
    pixelZoom(x, y) { blit.zoom = [x, y]; },
    rasterPos(x, y) {
      const m = view.m, p = project.m, e = [0, 1, 2, 3].map((i) => m[i] * x + m[4 + i] * y + m[12 + i]), q = (i) => p[i] * e[0] + p[4 + i] * e[1] + p[8 + i] * e[2] + p[12 + i] * e[3];
      blit.raster = [q(0) / q(3), q(1) / q(3)];
    },
    drawPixels,
    // the vertex program's own numbers
    local(i, a, b, d, e) { flush(); locals[i * 4] = a; locals[i * 4 + 1] = b; locals[i * 4 + 2] = d; locals[i * 4 + 3] = e; localV = ++clock; },
    close() {
      for (const t of textures.values()) c.deleteTexture(t);
      for (const b of buffers.values()) c.deleteBuffer(b);
      for (const p of programs.values()) c.deleteProgram(p.p);
      for (const p of theirs.values()) c.deleteProgram(p.p);
      for (const f of frames.values()) c.deleteFramebuffer(f);
      for (const s of stores.values()) c.deleteRenderbuffer(s);
      if (blit.p) c.deleteProgram(blit.p);
      for (const of of kept.values()) for (const l of of.values()) for (const k of l) if (k.vao) c.deleteVertexArray(k.vao);
      for (const a of [arrayVao, flatVao, blit.vao]) c.deleteVertexArray(a);
      for (const b of [stream, flatBuffer]) c.deleteBuffer(b);
      c.deleteTexture(blit.texture);
      c.deleteFramebuffer(target);
      c.deleteFramebuffer(plain);
      c.deleteRenderbuffer(plainColour);
      c.deleteRenderbuffer(colour);
      c.deleteRenderbuffer(depth);
      for (const [k, is] of caps) if (is) c.disable(k);
      c.activeTexture(c.TEXTURE0);
      academyGl = null;
    },
    // names and lists
    name(n) { const id = names.next; names.next += n; return id; },
    newList(id) { list = []; list.id = id; academyGl = writer; },
    callList(id) { const l = lists.get(id); if (l) for (let i = 0; i < l.length; i += 2) l[i](...l[i + 1]); },
    deleteList(id, n) { for (let i = 0; i < n; i++) lists.delete(id + i); },
  };
  const writer = { endList() { lists.set(list.id, list); list = null; academyGl = gl; } };
  for (const [k, f] of Object.entries(gl)) writer[k] = (...a) => { list.push(f, a); };
  size(2, 2, 0);
  c.bindFramebuffer(c.FRAMEBUFFER, target);
  return gl;
}
