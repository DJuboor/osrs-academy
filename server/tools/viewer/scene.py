"""A map square of the 530 cache as one model for the viewer: its floors and the locs placed on it, as the RT4 client
places them (LocType's model, turn, resize and offset; a tile's height from the terrain file). Floors are flat colours
(an underlay's blended over the 11 x 11 tiles round it, as the client's), a floor's texture its colour; a partly covered
tile is drawn covered whole. The square stands on [centre], a corner of its tiles, at that corner's height."""
import colorsys, json, os
import osrs_cache as oc, rsmodel as rm

MAGENTA = 0xff00ff  # a floor's colour for none


def _named(name):
    """an archive of the maps index by its name (the reference table's hashes)"""
    b = oc.Buf(oc.container(255, 5)); fmt = b.u8()
    if fmt >= 6: b.i32()
    flags = b.u8(); rd = b.smart32 if fmt >= 7 else b.u16
    ids, last = [], 0
    for _ in range(rd()): last += rd(); ids.append(last)
    h = 0
    for c in name: h = (h * 31 + ord(c)) & 0xffffffff
    assert flags & 1, 'the maps index has no names'
    return next(i for i in ids if b.i32() & 0xffffffff == h)


def _key(rid):
    """the key [rid]'s locs are under (server/data/configs/xteas.json), or None where they are in the clear"""
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'data', 'configs', 'xteas.json')
    at = {k['regionId']: k['keys'] for k in json.load(open(path))['xteas']}.get(str(rid))
    return [int(k) & 0xffffffff for k in at.split(',')] if at else None


def tiles(data):
    """[plane][x][y]: (height or None, underlay, overlay, settings) of a 530 terrain file"""
    b = oc.Buf(data); out = []
    for i in range(4 * 64 * 64):
        h, under, over, flags = None, 0, 0, 0
        while True:
            op = b.u8()
            if op == 0: break
            if op == 1: h = b.u8(); break
            if op <= 49: over = b.u8()
            elif op <= 81: flags = op - 49
            else: under = op - 81
        out.append((h, under, over, flags))
    return [[out[(p << 12) + (x << 6):(p << 12) + (x << 6) + 64] for x in range(64)] for p in range(4)]


def heights(t):
    """[plane][x][y] of each tile's south-west corner, up negative (a tile that leaves it out: 0, or 240 over the plane below)"""
    out = []
    for p in range(4):
        out.append([[(0 if p == 0 else out[p - 1][x][y]) - (0 if h == 1 else h * 8) if (h := t[p][x][y][0]) is not None
                     else (0 if p == 0 else out[p - 1][x][y] - 240) for y in range(64)] for x in range(64)])
    return out


def floor_rgb(group, fid):
    """a floor definition's colour, what it shows when textured (7) first; None for a hidden one"""
    d = oc.config(group, fid); b = oc.Buf(d); first = second = None
    while True:
        op = b.u8() if b.p < len(d) else 0
        if op == 0: break
        if op == 1: first = b.u24()
        elif group == 4 and op == 7: second = b.u24()
        elif group == 4 and op == 13: b.u24()
        elif group == 4 and op in (2, 11, 14, 16): b.u8()
        elif op in (2, 3, 9, 15): b.u16()
    c = second if second is not None else first
    return None if c == MAGENTA else c


def hsl16(rgb):
    h, l, s = colorsys.rgb_to_hls(*(((rgb >> k) & 255) / 255 for k in (16, 8, 0)))
    return rm.hsl(min(63, int(h * 64)), min(7, int(s * 8)), max(2, min(126, int(l * 128))))


def loc(fid):
    """what draws a loc: its models by type (None: any), size, turn, recolours, resize, offset"""
    d = oc.files(16, fid >> 8)[fid & 255]; b = oc.Buf(d)
    o = {'models': [], 'w': 1, 'l': 1, 'recol': {}, 'scale': [128, 128, 128], 'move': [0, 0, 0], 'mirror': False}
    while True:
        op = b.u8()
        if op == 0: return o
        if op in (1, 151): o['models'] = [(b.u16() if op == 1 else b.i32(), b.u8()) for _ in range(b.u8())]  # 151, 155: wide ids
        elif op in (5, 155): o['models'] = [(b.u16() if op == 5 else b.i32(), None) for _ in range(b.u8())]
        elif op == 2 or 30 <= op <= 34: b.str()
        elif op == 14: o['w'] = b.u8()
        elif op == 15: o['l'] = b.u8()
        elif op == 62: o['mirror'] = True
        elif 65 <= op <= 67: o['scale'][op - 65] = b.u16()
        elif 70 <= op <= 72: o['move'][op - 70] = b.s16()
        elif op == 40:
            for _ in range(b.u8()): f = b.u16(); o['recol'][f] = b.u16()
        elif op == 41:
            for _ in range(b.u8()): b.u16(); b.u16()
        elif op in (19, 28, 29, 39, 69, 75, 81): b.u8()
        elif op in (24, 102): b.u16()
        elif op in (17, 18, 21, 22, 23, 27, 64, 73, 74): pass
        else: raise ValueError(f'loc {fid}: opcode {op}')


def quarter(m, n):
    for _ in range(n & 3): m = rm.xform(m, lambda x, y, z: (z, y, -x))
    return m


def drawn(d, kind, turn):
    """loc [d]'s model as a [kind] turned [turn] (4 more: mirrored), or None"""
    ids = [m for m, k in d['models'] if k == kind or (k is None and kind == 10)]
    if not ids: return None
    m = rm.merge(*(rm.load('530', i) for i in ids))
    if d['mirror'] != (turn > 3): m = mirror_z(m)
    m = quarter(m, turn)
    if d['recol']: m = rm.recolour(m, lambda i, c: d['recol'].get(c, c))
    sx, sy, sz = d['scale']; mx, my, mz = d['move']
    return rm.xform(m, lambda x, y, z: (x * sx / 128 + mx, y * sy / 128 + my, z * sz / 128 + mz))


def mirror_z(m):
    m = rm.xform(m, lambda x, y, z: (x, y, -z))
    m.uv = [uv and (uv[0], uv[1], uv[4], uv[5], uv[2], uv[3]) for uv in rm.uvs(m)]
    m.f = [(a, c, b) for a, b, c in m.f]
    return m


def region(rid, planes, centre=(32, 32)):
    """map square [rid]'s [planes] as one model"""
    rm._use(rm.R530_ROOT)
    name = f'{rid >> 8}_{rid & 255}'
    t = tiles(oc.container(5, _named('m' + name))); hs = heights(t)
    placed = oc.region_locs(oc.container(5, _named('l' + name), _key(rid)))
    at = lambda p, x, y: hs[p][min(x, 63)][min(y, 63)]
    parts, ground, under = [], rm.Model(), {}
    for p in planes:
        for x in range(64):
            for y in range(64):
                _, u, o, _ = t[p][x][y]
                rgb = floor_rgb(4, o - 1) if o else None
                if rgb is None and u:
                    near = [t[p][i][j][1] for i in range(max(0, x - 5), min(64, x + 6)) for j in range(max(0, y - 5), min(64, y + 6)) if t[p][i][j][1]]
                    for n in near: under.setdefault(n, floor_rgb(1, n - 1) or 0)
                    rgb = sum(sum((under[n] >> k) & 255 for n in near) // len(near) << k for k in (16, 8, 0))
                if rgb is None: continue
                n = len(ground.v)
                ground.v += [[(x + i) * 128, at(p, x + i, y + j), (y + j) * 128] for i, j in ((0, 0), (1, 0), (1, 1), (0, 1))]
                ground.vl += [0] * 4; ground.f += [(n, n + 1, n + 2), (n, n + 2, n + 3)]
                for k, v in (('col', hsl16(rgb)), ('rt', 0), ('pri', 0), ('alpha', 0), ('fl', 0), ('tex', -1), ('uv', None)): getattr(ground, k).extend([v] * 2)
    defs, models, missing = {}, {}, set()
    for i, p, x, y, kind, turn in placed:
        if p not in planes: continue
        if i not in defs: defs[i] = loc(i)
        d = defs[i]
        # a corner is two walls, a diagonal object an object an eighth round, wall decorations hang on type 4's model
        shape = {11: 10}.get(kind, 4 if 5 <= kind <= 8 else kind)
        for k in ([turn + 4, (turn + 1) & 3] if kind == 2 else [turn]):
            key = (i, shape, k, kind == 11)
            if key not in models:
                m = drawn(d, shape, k)
                models[key] = rm.rot(m, 'y', 45) if m and kind == 11 else m
            m = models[key]
            if m is None: missing.add((i, kind)); continue
            w, l = (d['l'], d['w']) if turn & 1 else (d['w'], d['l'])
            if kind not in (10, 11, 22) and not 9 <= kind <= 21: w = l = 1
            a, b2 = x + (w >> 1), y + (l >> 1); c, e = x + (w + 1 >> 1), y + (l + 1 >> 1)
            h = (at(p, a, b2) + at(p, c, b2) + at(p, a, e) + at(p, c, e)) >> 2
            parts.append(rm.translate(m, x * 128 + w * 64, h, y * 128 + l * 64))
    print(f'square {rid}: {len(ground.f) // 2} floor tiles, {len(parts)} pieces of scenery, not drawn {sorted(missing)}')
    return rm.translate(rm.merge(ground, *parts), -centre[0] * 128, -at(planes[0], *centre), -centre[1] * 128)
