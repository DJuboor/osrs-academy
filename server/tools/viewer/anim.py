"""Offline check of a 530 seq on the player: a default male body plus worn models, each frame applied as the RT4
client applies it (AnimFrame decode, SoftwareModel.transformBone), rendered front/side to a contact sheet.
usage: anim.py <out.png> <seq> <model ids comma-separated> [yaw]"""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rsmodel as rm, osrs_cache as oc, bases
from PIL import Image, ImageDraw

SIN = [int(65536 * math.sin(2 * math.pi * i / 2048)) for i in range(2048)]
COS = [int(65536 * math.cos(2 * math.pi * i / 2048)) for i in range(2048)]


def idk(i):
    rm._use(rm.R530_ROOT)
    b = oc.Buf(oc.config(3, i)); ms = []
    while True:
        o = b.u8()
        if o == 0: return ms
        # a model opcode's wide twin (o + 150, the cache tool's Wide.kt): the same, its model ids in 4 bytes
        mid = b.u16
        if o == 152 or 210 <= o <= 219: o -= 150; mid = b.i32
        if o == 1: b.u8()
        elif o == 2: ms = [mid() for _ in range(b.u8())]
        elif o == 3: pass
        elif o in (40, 41): [b.u16() for _ in range(2 * b.u8())]
        elif 60 <= o <= 69: mid()
        else: raise ValueError(o)


KITS = [int(v) for v in os.environ.get('KITS', '0,10,18,26,33,36,42').split(',') if v]


def body():
    return rm.merge(*[rm.load('530', m) for k in KITS for m in idk(k)])


def gsmart(b):
    v = b[0][b[1]]
    if v < 128: b[1] += 1; return v - 64
    r = ((b[0][b[1]] << 8) | b[0][b[1] + 1]) - 49152; b[1] += 2; return r


def frame(data, types):
    n = data[2]; hdr = 3; buf = [data, 3 + n]; out = []
    prev_origin = prev_used = -1
    for i in range(n):
        t = types[i]
        if t == 0: prev_origin = i
        a = data[hdr + i]
        if a <= 0: continue
        if t == 0: prev_used = i
        dv = 128 if t == 3 else 0
        x = gsmart(buf) if a & 1 else dv
        y = gsmart(buf) if a & 2 else dv
        z = gsmart(buf) if a & 4 else dv
        if t == 2:
            x, y, z = ((((v & 0xff) << 3) + ((v >> 8) & 7)) for v in (x, y, z))
        po = -1
        if t in (1, 2, 3) and prev_origin > prev_used:
            po = prev_origin; prev_used = prev_origin
        out.append((i, x, y, z, po))
    return out


def apply(m, tr, types, groups):
    m = m.copy(); V = m.v
    bylab = {}
    for vi, l in enumerate(m.vl): bylab.setdefault(l, []).append(vi)
    o = [0, 0, 0]

    def verts(labels):
        for l in labels: yield from bylab.get(l, [])

    def bone(t, labels, x, y, z):
        if t == 0:
            vs = list(verts(labels))
            if vs:
                o[:] = [int(sum(V[v][k] for v in vs) / len(vs)) + d for k, d in zip(range(3), (x, y, z))]
            else: o[:] = [x, y, z]
        elif t == 1:
            for v in verts(labels): V[v][0] += x; V[v][1] += y; V[v][2] += z
        elif t == 2:
            for v in verts(labels):
                px, py, pz = V[v][0] - o[0], V[v][1] - o[1], V[v][2] - o[2]
                if z: s, c = SIN[z], COS[z]; px, py = (py * s + px * c + 32767) >> 16, (py * c + 32767 - px * s) >> 16
                if x: s, c = SIN[x], COS[x]; py, pz = (py * c + 32767 - pz * s) >> 16, (py * s + pz * c + 32767) >> 16
                if y: s, c = SIN[y], COS[y]; px, pz = (pz * s + px * c + 32767) >> 16, (pz * c + 32767 - px * s) >> 16
                V[v][:] = [px + o[0], py + o[1], pz + o[2]]
        elif t == 3:
            for v in verts(labels):
                V[v][:] = [int((V[v][k] - o[k]) * d / 128) + o[k] for k, d in zip(range(3), (x, y, z))]
    for i, x, y, z, po in tr:
        if po != -1: bone(0, groups[po], 0, 0, 0)
        bone(types[i], groups[i], x, y, z)
    return m


def load(spec):
    """a model id, or id@label to relabel all its vertices, or id@a>b to relabel a to b"""
    if isinstance(spec, int): return rm.load('530', spec)
    mid, _, lab = spec.partition('@')
    m = rm.load('530', int(mid))
    if academy:
        if '>' in academy:
            a, b = (int(v) for v in academy.split('>')); m = rm.relabel(m, lambda l: b if l == a else l)
        else: m = rm.relabel(m, int(lab))
    return m


def run(out, seq, models, yaw=0):
    d, bid, b = bases.base_of_seq(rm.R530_ROOT, seq)
    types, groups = bases.parse_base(b, True)
    m0 = rm.merge(body(), *[load(i) for i in models])
    tiles = []
    fr = d['frames']; step = max(1, len(fr) // int(os.environ.get('MAXF', '12')))
    for f in fr[::step]:
        data = oc.files(0, f >> 16)[f & 0xffff]
        am = apply(m0, frame(data, types), types, groups)
        row = []
        for yw in (yaw, yaw + 90):
            p = out + '.t.png'; rm.render(am, p, size=200, yaw=yw, pitch=0); row.append(Image.open(p).copy()); os.remove(p)
        tiles.append(row)
    W = 200 * len(tiles); sheet = Image.new('RGB', (W, 400))
    for i, (a, b2) in enumerate(tiles):
        sheet.paste(a, (i * 200, 0)); sheet.paste(b2, (i * 200, 200))
        ImageDraw.Draw(sheet).text((i * 200 + 3, 3), str(i), fill=(255, 255, 0))
    sheet.save(out)


if __name__ == '__main__':
    run(sys.argv[1], int(sys.argv[2]), sys.argv[3].split(','), int(sys.argv[4]) if len(sys.argv) > 4 else 0)
