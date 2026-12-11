"""Decode OSRS/530 models (old, type1, type2, type3), edit them, write 530's old format, render previews."""
import math, os, struct, copy
import osrs_cache as oc

OSRS_ROOT = os.path.expanduser('~/.runelite/jagexcache/oldschool/LIVE')
R530_ROOT = os.environ.get('R530', os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'data', 'cache'))


def _use(root):
    if oc.ROOT != root:
        oc.ROOT = root
        oc._dat = None
        oc._cfg.clear()
        oc._refs.clear()


def raw_osrs(mid):
    _use(OSRS_ROOT); return oc.container(7, mid)


def raw_530(mid):
    _use(R530_ROOT); return oc.container(7, mid)


class R:
    def __init__(s, b, p=0): s.b = b; s.p = p
    def u8(s): v = s.b[s.p]; s.p += 1; return v
    def s8(s): v = s.b[s.p]; s.p += 1; return v - 256 if v > 127 else v
    def u16(s): v = (s.b[s.p] << 8) | s.b[s.p + 1]; s.p += 2; return v
    def ss(s):
        if s.b[s.p] < 128: return s.u8() - 64
        return s.u16() - 0xC000


class Model:
    def __init__(s):
        s.v = []      # [x, y, z]
        s.vl = []     # vertex label
        s.f = []      # (a, b, c)
        s.col = []    # hsl16
        s.rt = []     # render type (0 gouraud, 1 flat)
        s.pri = []    # priority per face
        s.alpha = []  # 0 opaque
        s.fl = []     # face label
        s.tex = []    # -1 or texture id (dropped on write)
        s.uv = []     # per face: None, or (u0, v0, u1, v1, u2, v2), its texture at each corner (new format only)

    def copy(s): return copy.deepcopy(s)

    def __repr__(s): return f'Model({len(s.v)}v {len(s.f)}f)'


def decode(b):
    b = bytes(b)
    if b[-2] == 0xff and b[-1] == 0xfd: return _type3(b)
    if b[-2] == 0xff and b[-1] == 0xfe: return _type2(b)
    if b[-2] == 0xff and b[-1] == 0xff: return _type1(b)
    return _old(b)


def _faces(m, b, idx_off, type_off, F):
    a = r = c = last = 0
    s = R(b, idx_off); t = R(b, type_off)
    for i in range(F):
        k = t.u8()
        if k == 1:
            a = s.ss() + last; r = s.ss() + a; c = s.ss() + r; last = c
        elif k == 2:
            r = c; c = s.ss() + last; last = c
        elif k == 3:
            a = c; c = s.ss() + last; last = c
        elif k == 4:
            a, r = r, a; c = s.ss() + last; last = c
        m.f.append((a, r, c))


def _verts(m, b, flag_off, xo, yo, zo, lab_off, V, haslab):
    fl = R(b, flag_off); X = R(b, xo); Y = R(b, yo); Z = R(b, zo); L = R(b, lab_off)
    x = y = z = 0
    for i in range(V):
        f = fl.u8()
        if f & 1: x += X.ss()
        if f & 2: y += Y.ss()
        if f & 4: z += Z.ss()
        m.v.append([x, y, z])
        m.vl.append(L.u8() if haslab else 0)


def _old(b):
    f = R(b, len(b) - 18)
    V, F, T, tex, pri, alp, flab, vlab = f.u16(), f.u16(), f.u8(), f.u8(), f.u8(), f.u8(), f.u8(), f.u8()
    xl, yl, zl, il = f.u16(), f.u16(), f.u16(), f.u16()
    return _old_body(b, V, F, T, tex, pri, alp, flab, vlab, xl, yl, zl, il, 0, False)


def _old_body(b, V, F, T, tex, pri, alp, flab, vlab, xl, yl, zl, il, labbytes, type2):
    m = Model()
    o = 0; vflags = o; o += V
    ftypes = o; o += F
    pri_o = o
    if pri == 255: o += F
    fl_o = o
    if flab == 1: o += F
    tex_o = o
    if tex == 1: o += F
    vl_o = o
    o += labbytes if type2 else (V if vlab == 1 else 0)
    al_o = o
    if alp == 1: o += F
    idx_o = o; o += il
    col_o = o; o += F * 2
    o += T * 6
    x_o = o; o += xl; y_o = o; o += yl; z_o = o
    _verts(m, b, vflags, x_o, y_o, z_o, vl_o, V, vlab == 1)
    C = R(b, col_o); TX = R(b, tex_o); P = R(b, pri_o); A = R(b, al_o); FL = R(b, fl_o)
    for i in range(F):
        c = C.u16(); t = -1; rt = 0
        if tex == 1:
            k = TX.u8(); rt = k & 1
            if k & 2: t = c; c = 127
        m.col.append(c); m.tex.append(t); m.rt.append(rt)
        m.pri.append(P.u8() if pri == 255 else pri)
        m.alpha.append(A.u8() if alp == 1 else 0)
        m.fl.append(FL.u8() if flab == 1 else 0)
    _faces(m, b, idx_o, ftypes, F)
    return m


def _type2(b):
    f = R(b, len(b) - 23)
    V, F, T, tex, pri, alp, flab, vlab, ani = f.u16(), f.u16(), f.u8(), f.u8(), f.u8(), f.u8(), f.u8(), f.u8(), f.u8()
    xl, yl, zl, il, lb = f.u16(), f.u16(), f.u16(), f.u16(), f.u16()
    assert ani == 0, 'animaya'
    return _old_body(b, V, F, T, tex, pri, alp, flab, vlab, xl, yl, zl, il, lb, True)


def _new_body(b, V, F, T, rtf, pri, alp, flab, texf, vlab, xl, yl, zl, il, tcl, lab_extra, ani):
    m = Model()
    p = R(b, 0)
    types = [p.u8() for _ in range(T)]
    n0 = sum(1 for t in types if t == 0); n13 = sum(1 for t in types if 1 <= t <= 3); n2 = sum(1 for t in types if t == 2)
    o = T + V
    vflags = T
    rt_o = o
    if rtf == 1: o += F
    ftypes = o; o += F
    pri_o = o
    if pri == 255: o += F
    fl_o = o
    if flab == 1: o += F
    vl_o = o
    o += lab_extra
    al_o = o
    if alp == 1: o += F
    idx_o = o; o += il
    ftex_o = o
    if texf == 1: o += F * 2
    tc_o = o; o += tcl
    col_o = o; o += F * 2
    x_o = o; o += xl; y_o = o; o += yl; z_o = o
    _verts(m, b, vflags, x_o, y_o, z_o, vl_o, V, vlab == 1)
    C = R(b, col_o); RT = R(b, rt_o); P = R(b, pri_o); A = R(b, al_o); FL = R(b, fl_o); FT = R(b, ftex_o)
    for i in range(F):
        m.col.append(C.u16())
        m.rt.append((RT.u8() & 1) if rtf == 1 else 0)
        m.pri.append(P.u8() if pri == 255 else pri)
        m.alpha.append(A.u8() if alp == 1 else 0)
        m.fl.append(FL.u8() if flab == 1 else 0)
        m.tex.append(FT.u16() - 1 if texf == 1 else -1)
    # render type 2 on an untextured face (601's particle-emitter helpers) is one the client never draws: drop it as unseen
    RT = R(b, rt_o)
    for i in range(F):
        if rtf == 1 and RT.u8() & 3 == 2 and m.tex[i] < 0: m.alpha[i] = 255
    _faces(m, b, idx_o, ftypes, F)
    _uvs(m, b, types, tc_o if texf == 1 and T > 0 else None, z_o + zl)
    return m


def _uvs(m, b, types, tc_o, tri_o):
    """Each textured face's (u, v) at its corners, as the client maps them (RuneLite's ModelDefinition
    .computeTextureUVCoordinates): by its texture triangle (P, M, N; type 0, read after the vertices) or, with none, its
    own corners (u 0 1 0, v 0 0 1). From the rest pose, which animation then moves."""
    T = R(b, tri_o); pmn = [(T.u16(), T.u16(), T.u16()) if t == 0 else None for t in types]
    tc = R(b, tc_o) if tc_o is not None else None
    for i, (a, bb, c) in enumerate(m.f):
        if m.tex[i] < 0: m.uv.append(None); continue
        k = tc.u8() - 1 if tc else -1
        if k < 0 or pmn[k] is None: m.uv.append((0.0, 0.0, 1.0, 0.0, 0.0, 1.0)); continue
        P, M, N = (m.v[j] for j in pmn[k])
        sub = lambda q: [q[0] - P[0], q[1] - P[1], q[2] - P[2]]
        cross = lambda p, q: [p[1] * q[2] - p[2] * q[1], p[2] * q[0] - p[0] * q[2], p[0] * q[1] - p[1] * q[0]]
        dot = lambda p, q: p[0] * q[0] + p[1] * q[1] + p[2] * q[2]
        v2, v3 = sub(M), sub(N); corners = [sub(m.v[a]), sub(m.v[bb]), sub(m.v[c])]
        v7 = cross(v2, v3); v8 = cross(v3, v7); v9 = cross(v2, v7)
        du, dv = dot(v8, v2), dot(v9, v3)
        if not du or not dv: m.uv.append((0.0, 0.0, 1.0, 0.0, 0.0, 1.0)); continue
        us = [dot(v8, q) / du for q in corners]; vs = [dot(v9, q) / dv for q in corners]
        m.uv.append((us[0], vs[0], us[1], vs[1], us[2], vs[2]))


def uvs(m):
    """m.uv, or no texture mapping for a face of a model decoded without one"""
    return m.uv if len(m.uv) == len(m.f) else [None] * len(m.f)


def sprite(src, gid):
    """A sprite group's first image (index 8: the client's palette format) as (width, height, RGBA bytes)"""
    _use(R530_ROOT if src == '530' else OSRS_ROOT); d = oc.container(8, gid)
    n = (d[-2] << 8) | d[-1]
    q = R(d, len(d) - 7 - n * 8); W, H = q.u16(), q.u16(); pal_n = q.u8() + 1
    ox = [q.u16() for _ in range(n)]; oy = [q.u16() for _ in range(n)]; sw = [q.u16() for _ in range(n)]; sh = [q.u16() for _ in range(n)]
    pr = R(d, len(d) - 7 - n * 8 - (pal_n - 1) * 3); pal = [0] + [(pr.u8() << 16) | (pr.u8() << 8) | pr.u8() for _ in range(pal_n - 1)]
    px = R(d, 0); w, h = sw[0], sh[0]; flags = px.u8(); idx = [0] * (w * h)
    if flags & 1:
        for x in range(w):
            for y in range(h): idx[y * w + x] = px.u8()
    else:
        for i in range(w * h): idx[i] = px.u8()
    out = bytearray()
    for i in idx:
        c = pal[i]; out += bytes([(c >> 16) & 255, (c >> 8) & 255, c & 255, 0 if i == 0 else 255])
    return w, h, bytes(out)


def _type1(b):
    f = R(b, len(b) - 23)
    V, F, T, rtf, pri, alp, flab, texf, vlab = [f.u16(), f.u16()] + [f.u8() for _ in range(7)]
    xl, yl, zl, il, tcl = f.u16(), f.u16(), f.u16(), f.u16(), f.u16()
    return _new_body(b, V, F, T, rtf, pri, alp, flab, texf, vlab, xl, yl, zl, il, tcl, V if vlab == 1 else 0, 0)


def _type3(b):
    f = R(b, len(b) - 26)
    V, F, T, rtf, pri, alp, flab, texf, vlab, ani = [f.u16(), f.u16()] + [f.u8() for _ in range(8)]
    xl, yl, zl, il, tcl, lb = f.u16(), f.u16(), f.u16(), f.u16(), f.u16(), f.u16()
    assert ani == 0, 'animaya'
    return _new_body(b, V, F, T, rtf, pri, alp, flab, texf, vlab, xl, yl, zl, il, tcl, lb, 0)


def load(src, mid):
    return decode(raw_osrs(mid) if src == 'osrs' else raw_530(mid))


# ---- writing (530 old format) ----

def _ws(out, v):
    assert -16384 <= v < 16384, v
    if -64 <= v < 64: out.append(v + 64)
    else:
        v += 0xC000; out += bytes([v >> 8, v & 0xff])


def encode(m, texcolour=None):
    """530 old format, untextured: a textured face takes texcolour.get(tex, its colour)."""
    texcolour = texcolour or {}
    V, F = len(m.v), len(m.f)
    vflags = bytearray(); xs = bytearray(); ys = bytearray(); zs = bytearray()
    px = py = pz = 0
    for x, y, z in m.v:
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        fl = 0
        if x != px: fl |= 1; _ws(xs, x - px)
        if y != py: fl |= 2; _ws(ys, y - py)
        if z != pz: fl |= 4; _ws(zs, z - pz)
        vflags.append(fl); px, py, pz = x, y, z
    ftypes = bytearray(); idx = bytearray(); last = 0
    for a, b2, c in m.f:
        ftypes.append(1)
        _ws(idx, a - last); _ws(idx, b2 - a); _ws(idx, c - b2); last = c
    pris = set(m.pri)
    pri = 255 if len(pris) > 1 else (pris.pop() if pris else 0)
    hasalpha = any(m.alpha)
    hasfl = any(m.fl)
    hasvl = True
    hasrt = any(m.rt)
    out = bytearray()
    out += vflags; out += ftypes
    if pri == 255: out += bytes(p & 0xff for p in m.pri)
    if hasfl: out += bytes(m.fl)
    if hasrt: out += bytes(r & 1 for r in m.rt)
    out += bytes(l & 0xff for l in m.vl)
    if hasalpha: out += bytes(a & 0xff for a in m.alpha)
    out += idx
    for i, c in enumerate(m.col):
        t = m.tex[i]
        if t >= 0: c = texcolour.get(t, c if c != 127 else 0x2a)
        out += bytes([(c >> 8) & 0xff, c & 0xff])
    out += xs; out += ys; out += zs
    out += struct.pack('>HHBBBBBBHHHH', V, F, 0, 1 if hasrt else 0, pri, 1 if hasalpha else 0, 1 if hasfl else 0, 1 if hasvl else 0,
                       len(xs), len(ys), len(zs), len(idx))
    return bytes(out)


def encode_new(m):
    """530's new format (ends ff ff, RawModel.decodeNew), untextured, every vertex labelled"""
    V, F = len(m.v), len(m.f)
    vflags = bytearray(); xs = bytearray(); ys = bytearray(); zs = bytearray()
    px = py = pz = 0
    for x, y, z in m.v:
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        fl = 0
        if x != px: fl |= 1; _ws(xs, x - px)
        if y != py: fl |= 2; _ws(ys, y - py)
        if z != pz: fl |= 4; _ws(zs, z - pz)
        vflags.append(fl); px, py, pz = x, y, z
    ftypes = bytearray(); idx = bytearray(); last = 0
    for a, b2, c in m.f:
        ftypes.append(1)
        _ws(idx, a - last); _ws(idx, b2 - a); _ws(idx, c - b2); last = c
    pris = set(m.pri)
    pri = 255 if len(pris) > 1 else (pris.pop() if pris else 0)
    hasalpha = any(m.alpha); hasfl = any(m.fl); hasrt = any(m.rt)
    out = bytearray()
    out += vflags
    if hasrt: out += bytes(r & 1 for r in m.rt)
    out += ftypes
    if pri == 255: out += bytes(p & 0xff for p in m.pri)
    if hasfl: out += bytes(m.fl)
    out += bytes(l & 0xff for l in m.vl)
    if hasalpha: out += bytes(a & 0xff for a in m.alpha)
    out += idx
    for c in m.col: out += bytes([(c >> 8) & 0xff, c & 0xff])
    out += xs; out += ys; out += zs
    out += struct.pack('>HHBBBBBBBHHHHH', V, F, 0, 1 if hasrt else 0, pri, 1 if hasalpha else 0, 1 if hasfl else 0, 0, 1,
                       len(xs), len(ys), len(zs), len(idx), 0)
    out += b'\xff\xff'
    return bytes(out)


# ---- editing ----

def merge(*ms):
    out = Model()
    for m in ms:
        base = len(out.v)
        out.v += [list(p) for p in m.v]; out.vl += list(m.vl)
        out.f += [(a + base, b + base, c + base) for a, b, c in m.f]
        for k in ('col', 'rt', 'pri', 'alpha', 'fl', 'tex'): getattr(out, k).extend(getattr(m, k))
        out.uv.extend(uvs(m))
    return out


def xform(m, fn):
    m = m.copy()
    m.v = [list(fn(*p)) for p in m.v]
    return m


def translate(m, dx=0, dy=0, dz=0): return xform(m, lambda x, y, z: (x + dx, y + dy, z + dz))


def scale(m, sx, sy=None, sz=None):
    sy = sx if sy is None else sy; sz = sx if sz is None else sz
    return xform(m, lambda x, y, z: (x * sx, y * sy, z * sz))


def rot(m, axis, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    if axis == 'x': fn = lambda x, y, z: (x, y * c - z * s, y * s + z * c)
    elif axis == 'y': fn = lambda x, y, z: (x * c + z * s, y, -x * s + z * c)
    else: fn = lambda x, y, z: (x * c - y * s, x * s + y * c, z)
    return xform(m, fn)


def mirror_x(m):
    m = xform(m, lambda x, y, z: (-x, y, z))
    m.f = [(a, c, b) for a, b, c in m.f]
    m.uv = [uv and (uv[0], uv[1], uv[4], uv[5], uv[2], uv[3]) for uv in uvs(m)]
    return m


def recolour(m, fn):
    """fn(face index, colour) -> colour"""
    m = m.copy()
    m.col = [fn(i, c) for i, c in enumerate(m.col)]
    return m


def relabel(m, lab):
    m = m.copy(); m.vl = [lab(l) if callable(lab) else lab for l in m.vl]; return m


def bounds(m):
    xs = [p[0] for p in m.v]; ys = [p[1] for p in m.v]; zs = [p[2] for p in m.v]
    return (min(xs), max(xs)), (min(ys), max(ys)), (min(zs), max(zs))


def subset(m, keep):
    """faces where keep(i) is true; vertices compacted"""
    out = Model(); remap = {}; muv = uvs(m)
    for i, fc in enumerate(m.f):
        if not keep(i): continue
        nf = []
        for v in fc:
            if v not in remap:
                remap[v] = len(out.v); out.v.append(list(m.v[v])); out.vl.append(m.vl[v])
            nf.append(remap[v])
        out.f.append(tuple(nf))
        for k in ('col', 'rt', 'pri', 'alpha', 'fl', 'tex'): getattr(out, k).append(getattr(m, k)[i])
        out.uv.append(muv[i])
    return out


def hsl(h, s, l): return (h << 10) | (s << 7) | l


def unhsl(c): return (c >> 10) & 63, (c >> 7) & 7, c & 127


# ---- rendering ----
CULL = 0
ICONCULL = 0

def hsl_rgb(c, bright=0.8):
    h, s, l = unhsl(c)
    H = h / 64 + 1 / 128; S = s / 8 + 1 / 16; L = l / 128
    r = g = b = L
    if S != 0:
        q = L * (1 + S) if L < 0.5 else L + S - L * S
        p = 2 * L - q
        def ch(t):
            t %= 1
            if 6 * t < 1: return p + (q - p) * 6 * t
            if 2 * t < 1: return q
            if 3 * t < 2: return p + (q - p) * (2 / 3 - t) * 6
            return p
        r, g, b = ch(H + 1 / 3), ch(H), ch(H - 1 / 3)
    return tuple(int(255 * (v ** bright)) for v in (r, g, b))


def render(m, path, size=400, yaw=0, pitch=0, roll=0, bg=(40, 40, 48), texcolour=None, light=(-0.5, -0.7, -0.5)):
    from PIL import Image, ImageDraw
    texcolour = texcolour or {}
    mm = rot(rot(rot(m, 'y', yaw), 'x', pitch), 'z', roll)
    (x0, x1), (y0, y1), (z0, z1) = bounds(mm)
    sc = (size * 0.9) / max(x1 - x0, y1 - y0, 1)
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    im = Image.new('RGB', (size, size), bg); d = ImageDraw.Draw(im)
    L = light; ln = math.sqrt(sum(a * a for a in L)); L = [a / ln for a in L]
    order = []
    for i, (a, b, c) in enumerate(mm.f):
        if mm.alpha[i] >= 250: continue
        pa, pb, pc = mm.v[a], mm.v[b], mm.v[c]
        z = (pa[2] + pb[2] + pc[2]) / 3
        order.append((z, i))
    order.sort(key=lambda t: -t[0])  # far (big z) first: camera looks along +z? choose -z toward viewer
    for z, i in order:
        a, b, c = mm.f[i]
        pa, pb, pc = mm.v[a], mm.v[b], mm.v[c]
        u = [pb[k] - pa[k] for k in range(3)]; w = [pc[k] - pa[k] for k in range(3)]
        n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]
        if CULL and n[2] * CULL < 0: continue
        nl = math.sqrt(sum(k * k for k in n)) or 1
        n = [k / nl for k in n]
        sh = abs(sum(n[k] * L[k] for k in range(3)))
        col = mm.col[i]
        if mm.tex[i] >= 0: col = texcolour.get(mm.tex[i], 0x2a)
        r, g, bl = hsl_rgb(col)
        f = 0.45 + 0.75 * sh
        rgb = tuple(min(255, int(v * f)) for v in (r, g, bl))
        pts = [((p[0] - cx) * sc + size / 2, (p[1] - cy) * sc + size / 2) for p in (pa, pb, pc)]
        d.polygon(pts, fill=rgb)
    im.save(path)
    return im


def icon(m, zoom, xan, yan, zan=0, xoff=0, yoff=0, scale=4, path=None, recol=None):
    """the client's inventory sprite (36 x 32): rotate z (zan), y (yan), x (xan), push back by the zoom, project at 512"""
    from PIL import Image, ImageDraw
    recol = recol or {}
    def sc(a): return math.sin(a * 2 * math.pi / 2048), math.cos(a * 2 * math.pi / 2048)
    sz, cz = sc(zan); sy, cy = sc(yan); sx, cx = sc(xan)
    height = max(-p[1] for p in m.v)
    s_ = int(sx * zoom); c_ = int(cx * zoom)
    oy = height / 2 + s_ + yoff; oz = c_ + yoff
    pts = []
    for x, y, z in m.v:
        if zan: x, y = y * sz + x * cz, y * cz - x * sz
        if yan: x, z = z * sy + x * cy, z * cy - x * sy
        x, y, z = x + xoff, y + oy, z + oz
        if xan: y, z = y * cx - z * sx, y * sx + z * cx
        pts.append((x, y, z))
    im = Image.new('RGBA', (36 * scale, 32 * scale), (62, 53, 41, 255)); d = ImageDraw.Draw(im)
    L = [-0.4, -0.6, -0.7]
    order = []
    for i, (a, b, c) in enumerate(m.f):
        if m.alpha[i] >= 250: continue
        pa, pb, pc = pts[a], pts[b], pts[c]
        if min(pa[2], pb[2], pc[2]) <= 50: continue
        u = [pb[k] - pa[k] for k in range(3)]; w = [pc[k] - pa[k] for k in range(3)]
        n = [u[1] * w[2] - u[2] * w[1], u[2] * w[0] - u[0] * w[2], u[0] * w[1] - u[1] * w[0]]
        cen = [(pa[k] + pb[k] + pc[k]) / 3 for k in range(3)]
        if ICONCULL and sum(n[k] * cen[k] for k in range(3)) * ICONCULL > 0: continue
        order.append((cen[2], i, n))
    order.sort(key=lambda t: -t[0])
    for z, i, n in order:
        nl = math.sqrt(sum(k * k for k in n)) or 1
        sh = max(0.0, -sum(n[k] / nl * L[k] for k in range(3)))
        col = recol.get(m.col[i], m.col[i])
        r, g, bl = hsl_rgb(col)
        f = 0.55 + 0.6 * sh
        poly = [((pts[v][0] * 512 / pts[v][2] + 16) * scale, (pts[v][1] * 512 / pts[v][2] + 16) * scale) for v in m.f[i]]
        fill = tuple(min(255, int(k * f)) for k in (r, g, bl))
        a = m.alpha[i] if m.alpha else 0
        if a:  # translucent faces blend as the client's (alpha 0 opaque .. 255 clear)
            layer = Image.new('RGBA', im.size, (0, 0, 0, 0))
            ImageDraw.Draw(layer).polygon(poly, fill=fill + (255 - a,))
            im.alpha_composite(layer); d = ImageDraw.Draw(im)
        else:
            d.polygon(poly, fill=fill)
    if path: im.save(path)
    return im


def views(m, path, size=300, **kw):
    """front, side, top, three-quarter"""
    from PIL import Image
    ims = [render(m, '/dev/null.png' if False else path + f'.{i}.png', size=size, yaw=y, pitch=p, **kw) for i, (y, p) in enumerate([(0, 0), (90, 0), (0, 90), (35, 20)])]
    out = Image.new('RGB', (size * 4, size))
    for i, im in enumerate(ims): out.paste(im, (i * size, 0)); os.remove(path + f'.{i}.png')
    out.save(path)


def colours(m):
    from collections import Counter
    return Counter(m.col)


def labels(m):
    from collections import Counter
    return Counter(m.vl)
