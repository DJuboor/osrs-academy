"""Minimal OSRS jagex disk-store reader (~/.runelite/jagexcache): raw archives, containers, reference tables, group files, and the obj, npc, seq and spot decoders the cache tool's OSRS ports need (server/tools/cache/osrs/). Set ROOT to read the 530 cache instead."""
import bz2, gzip, os, struct, sys, zlib

ROOT = os.path.expanduser('~/.runelite/jagexcache/oldschool/LIVE')
_dat = None


def raw(index, archive):
    global _dat
    if _dat is None:
        _dat = open(f'{ROOT}/main_file_cache.dat2', 'rb')
    with open(f'{ROOT}/main_file_cache.idx{index}', 'rb') as f:
        f.seek(archive * 6)
        e = f.read(6)
    if len(e) < 6:
        return None
    size = int.from_bytes(e[0:3], 'big'); sector = int.from_bytes(e[3:6], 'big')
    if size == 0 or sector == 0:
        return None
    out = bytearray(); chunk = 0
    big = archive > 0xffff
    hdr = 10 if big else 8
    while len(out) < size:
        _dat.seek(sector * 520)
        b = _dat.read(520)
        if big:
            aid, ch, nxt, idx = struct.unpack('>IH', b[:6]) + (int.from_bytes(b[6:9], 'big'), b[9])
        else:
            aid, ch = struct.unpack('>HH', b[:4]); nxt = int.from_bytes(b[4:7], 'big'); idx = b[7]
        n = min(size - len(out), 520 - hdr)
        out += b[hdr:hdr + n]
        sector = nxt; chunk += 1
    return bytes(out)


def unlock(data, key):
    """a container whose body is under an XTEA [key] (a map square's locs), in the clear"""
    size = struct.unpack('>I', data[1:5])[0] + (4 if data[0] else 0)
    out = bytearray(data)
    for at in range(5, 5 + size // 8 * 8, 8):
        a, b = struct.unpack('>II', data[at:at + 8]); total = 0x9e3779b9 * 32 & 0xffffffff
        for _ in range(32):
            b = b - (((a << 4 ^ a >> 5) + a) ^ (total + key[total >> 11 & 3])) & 0xffffffff
            total = total - 0x9e3779b9 & 0xffffffff
            a = a - (((b << 4 ^ b >> 5) + b) ^ (total + key[total & 3])) & 0xffffffff
        out[at:at + 8] = struct.pack('>II', a, b)
    return bytes(out)


def unpack(data):
    comp = data[0]; clen = struct.unpack('>I', data[1:5])[0]
    if comp == 0:
        return data[5:5 + clen]
    ulen = struct.unpack('>I', data[5:9])[0]
    body = data[9:9 + clen]
    if comp == 1:
        return bz2.decompress(b'BZh1' + body)
    if comp == 2:
        return gzip.decompress(body)
    raise ValueError(comp)


def container(index, archive, key=None):
    r = raw(index, archive)
    return None if r is None else unpack(unlock(r, key) if key else r)


class Buf:
    def __init__(s, b, p=0): s.b = b; s.p = p
    def u8(s): v = s.b[s.p]; s.p += 1; return v
    def s8(s): v = struct.unpack('>b', s.b[s.p:s.p + 1])[0]; s.p += 1; return v
    def u16(s): v = struct.unpack('>H', s.b[s.p:s.p + 2])[0]; s.p += 2; return v
    def s16(s): v = struct.unpack('>h', s.b[s.p:s.p + 2])[0]; s.p += 2; return v
    def u24(s): v = int.from_bytes(s.b[s.p:s.p + 3], 'big'); s.p += 3; return v
    def i32(s): v = struct.unpack('>i', s.b[s.p:s.p + 4])[0]; s.p += 4; return v
    def smart32(s): return s.i32() & 0x7fffffff if s.b[s.p] & 0x80 else s.u16()
    def str(s):
        e = s.b.index(0, s.p); v = s.b[s.p:e].decode('latin-1'); s.p = e + 1; return v
    def params(s):
        out = {}
        for _ in range(s.u8()):
            isstr = s.u8(); k = s.u24(); out[k] = s.str() if isstr else s.i32()
        return out


_refs = {}


def ref(index):
    """index -> {archive: [file ids]}"""
    if index in _refs:
        return _refs[index]
    b = Buf(container(255, index))
    fmt = b.u8()
    if fmt >= 6: b.i32()
    flags = b.u8()
    rd = b.smart32 if fmt >= 7 else b.u16
    n = rd(); ids = []; last = 0
    for _ in range(n): last += rd(); ids.append(last)
    if flags & 1: [b.i32() for _ in ids]
    [b.i32() for _ in ids]  # crc
    if flags & 8: [b.i32() for _ in ids]
    if flags & 2: b.p += 64 * len(ids)
    if flags & 4: [(b.i32(), b.i32()) for _ in ids]
    [b.i32() for _ in ids]  # version
    counts = [rd() for _ in ids]
    out = {}
    for a, c in zip(ids, counts):
        fl = []; last = 0
        for _ in range(c): last += rd(); fl.append(last)
        out[a] = fl
    _refs[index] = out
    return out


def files(index, archive):
    """archive's files {file id: bytes}"""
    fl = ref(index)[archive]
    data = container(index, archive)
    if len(fl) == 1:
        return {fl[0]: data}
    chunks = data[-1]
    p = len(data) - 1 - chunks * len(fl) * 4
    sizes = [[0] * len(fl) for _ in range(chunks)]
    tab = Buf(data, p)
    for c in range(chunks):
        acc = 0
        for f in range(len(fl)):
            acc += tab.i32(); sizes[c][f] = acc
    out = {f: bytearray() for f in fl}
    off = 0
    for c in range(chunks):
        for i, f in enumerate(fl):
            out[f] += data[off:off + sizes[c][i]]; off += sizes[c][i]
    return {k: bytes(v) for k, v in out.items()}


_cfg = {}


def config(group, fid):
    if group not in _cfg:
        _cfg[group] = files(2, group)
    return _cfg[group].get(fid)


def item(fid):
    b = Buf(config(10, fid)); d = {'id': fid}
    while True:
        o = b.u8()
        if o == 0: return d
        if o == 1: d['model'] = b.u16()
        elif o == 2: d['name'] = b.str()
        elif o == 3: d['examine'] = b.str()
        elif o in (4, 5, 6, 95): d[{4: 'zoom', 5: 'xan', 6: 'yan', 95: 'zan'}[o]] = b.u16()
        elif o in (7, 8):
            v = b.u16(); d['xoff' if o == 7 else 'yoff'] = v - 65536 if v > 32767 else v
        elif o == 9: b.str()
        elif o == 11: d['stackable'] = 1
        elif o == 12: d['cost'] = b.i32()
        elif o in (13, 14, 27): d[f'wear{o}'] = b.s8()
        elif o in (15, 16, 65, 160, 251): d[f'flag{o}'] = 1
        elif o in (23, 25): d['m0' if o == 23 else 'f0'] = b.u16(); d[f'off{o}'] = b.u8()
        elif o in (24, 26, 78, 79, 90, 91, 92, 93): d[{24: 'm1', 26: 'f1', 78: 'm2', 79: 'f2', 90: 'mh', 91: 'fh', 92: 'mh2', 93: 'fh2'}[o]] = b.u16()
        elif 30 <= o < 35: d[f'gop{o - 30}'] = b.str()
        elif 35 <= o < 40: d[f'iop{o - 35}'] = b.str()
        elif o in (40, 41):
            n = b.u8(); d['recol' if o == 40 else 'retex'] = [(b.u16(), b.u16()) for _ in range(n)]
        elif o == 42: b.s8()
        elif o == 43:
            b.u8()
            while b.u8(): b.str()
        elif o == 44: d['model'] = b.i32()
        elif o in (45, 48): d['m0' if o == 45 else 'f0'] = b.i32(); b.u8()
        elif o in (46, 47, 49, 50, 51, 52, 53, 54):
            d[{46: 'm1', 47: 'm2', 49: 'f1', 50: 'f2', 51: 'mh', 52: 'mh2', 53: 'fh', 54: 'fh2'}[o]] = b.i32()
        elif o == 75: b.s16()
        elif o in (94, 97, 98, 99, 139, 140, 148, 149): d[f'o{o}'] = b.u16()
        elif 100 <= o < 110: b.u16(); b.u16()
        elif o in (110, 111, 112): d[f'resize{o}'] = b.u16()
        elif o in (113, 114): b.s8()
        elif o == 115: b.u8()
        elif o == 161: [b.u16() for _ in range(b.u16())]
        elif o == 249: d['params'] = b.params()
        else: raise ValueError(f'item {fid} opcode {o}')


if __name__ == '__main__':
    print(ref(2).keys())


def npc(fid):
    b = Buf(config(9, fid)); d = {'id': fid}
    while True:
        o = b.u8()
        if o == 0: return d
        if o == 1: d['models'] = [b.u16() for _ in range(b.u8())]
        elif o == 2: d['name'] = b.str()
        elif o == 12: d['size'] = b.u8()
        elif o in (13, 14, 15, 16, 18, 95, 97, 98, 103, 114, 116, 124, 126, 146): d[f'o{o}'] = b.u16()
        elif o == 17: d['walk4'] = [b.u16() for _ in range(4)]
        elif o in (115, 117): d[f'o{o}'] = [b.u16() for _ in range(4)]
        elif 30 <= o < 35: d[f'op{o - 30}'] = b.str()
        elif o in (40, 41):
            n = b.u8(); d['recol' if o == 40 else 'retex'] = [(b.u16(), b.u16()) for _ in range(n)]
        elif o == 42: b.u16()
        elif o == 60: d['heads'] = [b.u16() for _ in range(b.u8())]
        elif o == 61: d['models'] = [b.i32() for _ in range(b.u8())]
        elif o == 62: d['heads'] = [b.i32() for _ in range(b.u8())]
        elif 74 <= o <= 79: d[f'stat{o - 74}'] = b.u16()
        elif o in (93, 99, 107, 109, 111, 122, 123, 129, 130, 145, 147): d[f'f{o}'] = 1
        elif o in (100, 101): b.s8()
        elif o == 102:
            bits = b.u8(); i = 0
            while bits >> i:
                if bits >> i & 1:
                    if b.b[b.p] & 0x80: b.i32()
                    else: b.u16()
                    b.u8() if b.b[b.p] < 128 else b.u16()
                i += 1
        elif o in (106, 118):
            b.u16(); b.u16()
            if o == 118: b.u16()
            [b.u16() for _ in range(b.u8() + 1)]
        elif o == 249: d['params'] = b.params()
        else: raise ValueError(f'npc {fid} opcode {o}')


def seq(fid):
    b = Buf(config(12, fid)); d = {'id': fid}
    while True:
        o = b.u8()
        if o == 0: return d
        if o == 1:
            n = b.u16(); d['lens'] = [b.u16() for _ in range(n)]; lo = [b.u16() for _ in range(n)]; hi = [b.u16() for _ in range(n)]
            d['frames'] = [(h << 16) | l for h, l in zip(hi, lo)]
        elif o in (2, 6, 7): d[f'o{o}'] = b.u16()
        elif o == 3: d['o3'] = [b.u8() for _ in range(b.u8())]
        elif o in (4, 19): d[f'f{o}'] = 1
        elif o in (5, 8, 9, 10, 11): d[f'o{o}'] = b.u8()
        elif o == 12:
            n = b.u8(); [b.u16() for _ in range(2 * n)]
        elif o == 13: d['maya'] = b.i32()
        elif o == 14:
            d['sounds'] = [(b.u16(), b.u16(), b.u8(), b.u8(), b.u8(), b.u8()) for _ in range(b.u16())]
        elif o == 15: d['mayarange'] = (b.u16(), b.u16())
        elif o == 16: b.s8()
        elif o == 17: [b.u8() for _ in range(b.u8())]
        elif o == 18: d['debug'] = b.str()
        else: raise ValueError(f'seq {fid} opcode {o}')


def seq_frames(fid):
    d = seq(fid); return d.get('lens', []), d.get('frames', [])


def export_seq(fid, out):
    """OSRS seq [fid] into [out]/seq<fid>/ as the cache tool's OsrsAnim reads it: its definition (seq.dat), its frames
    (<file>.dat, one frame group) and their framebase (base.dat)."""
    frames = seq_frames(fid)[1]
    groups = {f >> 16 for f in frames}
    assert len(groups) == 1, f'seq {fid}: frames in groups {groups}'
    fs = files(0, groups.pop())
    d = f'{out}/seq{fid}'
    os.makedirs(d, exist_ok=True)
    open(f'{d}/seq.dat', 'wb').write(config(12, fid))
    bases = set()
    for f in sorted({f & 0xffff for f in frames}):
        bases.add((fs[f][0] << 8) | fs[f][1])
        open(f'{d}/{f}.dat', 'wb').write(fs[f])
    assert len(bases) == 1, f'seq {fid}: framebases {bases}'
    open(f'{d}/base.dat', 'wb').write(container(1, bases.pop()))


def spot(fid):
    b = Buf(config(13, fid)); d = {'id': fid}
    while True:
        o = b.u8()
        if o == 0: return d
        if o == 1: d['model'] = b.u16()
        elif o == 2: d['anim'] = b.u16()
        elif o in (4, 5, 6): d[f'o{o}'] = b.u16()
        elif o in (7, 8): d[f'o{o}'] = b.u8()
        elif o == 3: d['model'] = b.i32()
        elif o == 9: d['debug'] = b.str()
        elif o == 10: d['f10'] = 1
        elif o == 42: d['full'] = b.u16()
        elif o in (40, 41):
            n = b.u8(); d['recol' if o == 40 else 'retex'] = [(b.u16(), b.u16()) for _ in range(n)]
        else: raise ValueError(f'spot {fid} opcode {o}')


def _str(b, p):
    e = b.index(0, p); return e + 1


def loc_refs(data):
    """An OSRS loc definition's model ids and multiloc children (RuneLite's ObjectLoader opcodes)."""
    b = data; p = 0; models = []; children = []
    def u8():
        nonlocal p; v = b[p]; p += 1; return v
    def u16():
        nonlocal p; v = (b[p] << 8) | b[p + 1]; p += 2; return v
    def i32():
        nonlocal p; v = int.from_bytes(b[p:p + 4], 'big'); p += 4; return v
    def s24():
        nonlocal p; v = int.from_bytes(b[p:p + 3], 'big', signed=True); p += 3; return v
    def skip_str():
        nonlocal p; p = _str(b, p)
    while True:
        op = u8()
        if op == 0: break
        if op in (1, 6):
            for _ in range(u8()): models.append(u16() if op == 1 else i32()); u8()
        elif op in (5, 7):
            for _ in range(u8()): models.append(u16() if op == 5 else i32())
        elif op == 2 or 30 <= op < 35: skip_str()
        elif op in (14, 15, 19, 28, 29, 39, 69, 75, 81, 91, 95, 96): u8()
        elif op in (17, 18, 21, 22, 23, 27, 62, 64, 73, 74, 89, 90, 94): pass
        elif op in (24, 42, 61, 65, 66, 67, 68, 70, 71, 72, 82): u16()
        elif op in (40, 41):
            n = u8(); p += 4 * n
        elif op == 78: u16(); u8(); u8()
        elif op == 79:
            u16(); u16(); u8(); u8(); n = u8(); p += 2 * n
        elif op == 93: u8(); u16(); u8(); u16()
        elif op in (77, 92):
            u16(); u16()
            if op == 92: u16()
            n = u8(); children += [c for c in (u16() for _ in range(n + 1)) if c != 0xffff]
        elif op in (97, 98):
            u16(); u16()
            if op == 98: s24()
            n = u8(); children += [c for c in (s24() for _ in range(n + 1)) if c >= 0]
        elif op == 100: u8(); u8(); skip_str()
        elif op == 101: u8(); u16(); u16(); i32(); i32(); skip_str()
        elif op == 102: u8(); u16(); u16(); u16(); i32(); i32(); skip_str()
        elif op == 249:
            for _ in range(u8()):
                s = u8(); p += 3
                if s: skip_str()
                else: i32()
        else: raise ValueError(f'loc opcode {op}')
    return models, children


def region_locs(locs_bytes):
    """An OSRS map square's locs file: (id, plane, x, y, type, rotation) per placement."""
    b = locs_bytes; p = 0; out = []
    def usmart():
        nonlocal p
        if b[p] < 128: v = b[p]; p += 1; return v
        v = ((b[p] << 8) | b[p + 1]) - 32768; p += 2; return v
    def bigsmart():
        total = 0; v = usmart()
        while v == 32767: total += 32767; v = usmart()
        return total + v
    lid = -1
    while True:
        d = bigsmart()
        if d == 0: break
        lid += d; pos = 0
        while True:
            q = usmart()
            if q == 0: break
            pos += q - 1; a = b[p]; p += 1
            out.append((lid, (pos >> 12) & 3, (pos >> 6) & 63, pos & 63, a >> 2, a & 3))
    return out


def region_floors(terrain):
    """The underlay and overlay ids (as the map file holds them, definition id + 1) an OSRS map square uses."""
    p = 0; under = set(); over = set()
    for _ in range(4 * 64 * 64):
        while True:
            op = (terrain[p] << 8) | terrain[p + 1]; p += 2
            if op == 0: break
            if op == 1: p += 1; break
            if op <= 49: over.add((terrain[p] << 8) | terrain[p + 1]); p += 2
            elif op > 81: under.add(op - 81)
    return sorted(under), sorted(over)


def export_region(region, out):
    """OSRS map square [region] into [out] (server/tools/cache/osrs): its terrain and locs as the cache holds them
    (map/<region>.terrain.dat, .locs.dat), every loc definition placed there and their multiloc children
    (loc/<id>.dat), the floors it uses (floor/under/<id>.dat, floor/over/<id>.dat, by definition id) and every model
    those locs draw (<model>.dat, as the other OSRS ports). Returns what it wrote."""
    fs = files(5, region)
    os.makedirs(f'{out}/map', exist_ok=True)
    open(f'{out}/map/{region}.terrain.dat', 'wb').write(fs[0])
    open(f'{out}/map/{region}.locs.dat', 'wb').write(fs[1])
    todo = sorted({l[0] for l in region_locs(fs[1])}); seen = set(); models = set()
    os.makedirs(f'{out}/loc', exist_ok=True)
    while todo:
        i = todo.pop()
        if i in seen: continue
        seen.add(i); d = config(6, i)
        open(f'{out}/loc/{i}.dat', 'wb').write(d)
        m, c = loc_refs(d); models.update(m); todo += [x for x in c if x not in seen]
    under, over = region_floors(fs[0])
    for kind, group, ids in (('under', 1, under), ('over', 4, over)):
        os.makedirs(f'{out}/floor/{kind}', exist_ok=True)
        for raw in ids:
            open(f'{out}/floor/{kind}/{raw - 1}.dat', 'wb').write(config(group, raw - 1))
    for m in sorted(models):
        open(f'{out}/{m}.dat', 'wb').write(container(7, m))
    return {'locs': len(seen), 'models': len(models), 'underlays': under, 'overlays': over}
