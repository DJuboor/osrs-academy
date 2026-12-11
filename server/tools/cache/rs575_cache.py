"""RuneScape build 575's cache (OpenRS2 cache 2269, 9 December 2009) over OpenRS2's HTTP API, and the exports the cache
tool's 575 ports (src/Rs575.kt) read from server/tools/cache/rs575/:

  texture.dat                                                        the texture table (archive 26)
  loc/<id>.dat npc/<id>.dat obj/<id>.dat seq/<id>.dat spot/<id>.dat   definitions as 575's cache holds them
  model/<id>.dat                                                     models
  frames/<group>/<file>.dat base/<id>.dat                            a frameset's frames and their framebase
  bas/<id>.dat                                                       an NPC's render animation (config group 32)
  varbit/<id>.dat                                                    the varbits a multiloc or multinpc names
  sprite/<group>.dat                                                 a sprite group
  map/<region>.terrain.dat map/<region>.locs.dat                     a map square (its locs decrypted)
  floor/under/<id>.dat floor/over/<id>.dat                           the floors a map square uses

usage (network: run with the sandbox off; python needs lzma):
  uv run -q --python 3.12 python server/tools/cache/rs575_cache.py <what> <ids...>
  what: loc npc obj seq spot model bas sprite region  (seq pulls its frames and base; loc, npc, obj and spot pull their
  models, seqs and children; region pulls its locs' definitions and floors)
  also: find <loc|npc|obj> <name substring>   575 definitions whose name holds the substring
        regions                           every map square 575 has (region id, x, y)
Raw groups are kept under out/rs575raw/ (git-ignored), so a rerun fetches nothing.

RS601=1 reads build 601 instead (OpenRS2 cache 263, 14 April 2010: the strykewyrms' update, still 530's formats and
units) into server/tools/cache/rs601/ and out/rs601raw/, for src/Rs575.kt's 601 lists. RS634=1 reads build 634 (OpenRS2
cache 283, 9 December 2010) into rs634/ for its 634 list: seqs, each with just its own frames, whose leading
version byte (634's, 530's frames have none) is dropped, and objs (the Dungeoneering master cape)."""
import bz2, json, lzma, os, struct, sys, urllib.request, zlib

BUILD = 'rs634' if os.environ.get('RS634') else 'rs601' if os.environ.get('RS601') else 'rs575'
CACHE = {'rs634': 283, 'rs601': 263}.get(BUILD, 2269)
HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.normpath(os.path.join(HERE, '..', '..', '..'))
RAW = os.path.join(REPO, 'out', BUILD + 'raw')
OUT = os.path.join(HERE, BUILD)
URL = 'https://archive.openrs2.org/caches/runescape/%d/archives/%d/groups/%d.dat'
KEYS_URL = 'https://archive.openrs2.org/caches/runescape/%d/keys.json'


def fetch(url, path):
    if not os.path.exists(path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        req = urllib.request.Request(url, headers={'User-Agent': 'cache-research'})
        data = urllib.request.urlopen(req, timeout=120).read()
        with open(path + '.part', 'wb') as f: f.write(data)
        os.replace(path + '.part', path)
    return open(path, 'rb').read()


def raw(a, g): return fetch(URL % (CACHE, a, g), f'{RAW}/{a}/{g}.dat')


_keys = None


def key(region):
    global _keys
    if _keys is None:
        _keys = {k['mapsquare']: k['key'] for k in json.loads(fetch(KEYS_URL % CACHE, f'{RAW}/keys.json'))}
    return _keys.get(region)


def xtea(data, k):
    """XTEA-decipher [data] (whole 8-byte blocks; a tail is left as it is) with key [k] (four signed ints)."""
    k = [x & 0xffffffff for x in k]
    out = bytearray(data)
    for i in range(0, len(data) - len(data) % 8, 8):
        v0, v1 = struct.unpack('>II', data[i:i + 8])
        s = (0x9E3779B9 * 32) & 0xffffffff
        for _ in range(32):
            v1 = (v1 - ((((v0 << 4) ^ (v0 >> 5)) + v0) ^ (s + k[(s >> 11) & 3]))) & 0xffffffff
            s = (s - 0x9E3779B9) & 0xffffffff
            v0 = (v0 - ((((v1 << 4) ^ (v1 >> 5)) + v1) ^ (s + k[s & 3]))) & 0xffffffff
        out[i:i + 8] = struct.pack('>II', v0, v1)
    return bytes(out)


def unpack(b, k=None):
    t = b[0]; n = struct.unpack('>I', b[1:5])[0]
    if k is not None and any(k):
        body_len = n + (0 if t == 0 else 4)
        b = b[:5] + xtea(b[5:5 + body_len], k) + b[5 + body_len:]
    if t == 0: return b[5:5 + n]
    un = struct.unpack('>I', b[5:9])[0]; d = b[9:9 + n]
    if t == 1: return bz2.decompress(b'BZh1' + d)
    if t == 2: return zlib.decompress(d[10:], -15)
    if t == 3:
        props = d[:5]; body = d[5:]
        lc = props[0] % 9; r = props[0] // 9; lp = r % 5; pb = r // 5; ds = struct.unpack('<I', props[1:5])[0]
        dec = lzma.LZMADecompressor(lzma.FORMAT_RAW, filters=[{'id': lzma.FILTER_LZMA1, 'dict_size': ds, 'lc': lc, 'lp': lp, 'pb': pb}])
        return dec.decompress(body, un)
    raise ValueError(t)


class Buf:
    def __init__(s, b, p=0): s.b = b; s.p = p
    def u8(s): v = s.b[s.p]; s.p += 1; return v
    def u16(s): v = (s.b[s.p] << 8) | s.b[s.p + 1]; s.p += 2; return v
    def i32(s): v = struct.unpack('>i', s.b[s.p:s.p + 4])[0]; s.p += 4; return v
    def big(s): return s.i32() & 0x7fffffff if s.b[s.p] & 0x80 else s.u16()
    def skip(s, n): s.p += n
    def str(s): e = s.b.index(0, s.p); v = s.b[s.p:e].decode('cp1252'); s.p = e + 1; return v


_idx = {}


def index(a):
    """archive [a]'s reference table: {group: (name hash or None, [file ids])}"""
    if a in _idx: return _idx[a]
    b = Buf(unpack(raw(255, a)))
    fmt = b.u8()
    if fmt >= 6: b.i32()
    flags = b.u8()
    rd = b.big if fmt >= 7 else b.u16
    n = rd(); ids = []; x = 0
    for _ in range(n): x += rd(); ids.append(x)
    names = [b.i32() for _ in ids] if flags & 1 else [None] * n
    b.p += 4 * n  # crc
    if flags & 8: b.p += 4 * n
    if flags & 2: b.p += 64 * n
    if flags & 4: b.p += 8 * n
    b.p += 4 * n  # version
    cnt = [rd() for _ in ids]
    out = {}
    for g, nm, c in zip(ids, names, cnt):
        f = []; x = 0
        for _ in range(c): x += rd(); f.append(x)
        out[g] = (nm, f)
    _idx[a] = out
    return out


def name_hash(s):
    h = 0
    for ch in s.encode('cp1252'): h = (h * 31 + ch) & 0xffffffff
    return h - (1 << 32) if h & 0x80000000 else h


def group_by_name(a, name):
    h = name_hash(name)
    return next((g for g, (nm, _) in index(a).items() if nm == h), None)


def group(a, g, k=None):
    """{file id: bytes} of group [g] of archive [a]"""
    fileids = index(a)[g][1]
    d = unpack(raw(a, g), k)
    if len(fileids) == 1: return {fileids[0]: d}
    n = len(fileids); chunks = d[-1]; b = Buf(d, len(d) - 1 - chunks * n * 4)
    sizes = [[0] * n for _ in range(chunks)]
    for c in range(chunks):
        s = 0
        for i in range(n): s += b.i32(); sizes[c][i] = s
    out = [bytearray() for _ in range(n)]; q = 0
    for c in range(chunks):
        for i in range(n): out[i] += d[q:q + sizes[c][i]]; q += sizes[c][i]
    return {fid: bytes(o) for fid, o in zip(fileids, out)}


# definitions: archive and how many files to a group
ARCHIVES = {'loc': (16, 8), 'npc': (18, 7), 'obj': (19, 8), 'seq': (20, 7), 'spot': (21, 8), 'varbit': (22, 10)}
_groups = {}


def defn(kind, i):
    a, shift = ARCHIVES[kind]
    g = i >> shift
    if (a, g) not in _groups:
        _groups[(a, g)] = group(a, g) if g in index(a) else {}
    return _groups[(a, g)].get(i & ((1 << shift) - 1))


def save(rel, data):
    p = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    if not (os.path.exists(p) and open(p, 'rb').read() == data):
        with open(p, 'wb') as f: f.write(data)


# --- 575's definition opcodes: each definition split into (opcode, payload), and the ids its payloads name. Every 575
# loc, npc, obj and spot parses to its exact end with these lengths (checked over the whole cache); src/Rs575.kt
# carries the same tables. ---

def _params(b):
    for _ in range(b.u8()):
        s = b.u8(); b.skip(3)
        b.str() if s else b.i32()


def _multi(b, op, default_op, refs):
    vb = b.u16(); b.u16()
    if vb != 0xffff: refs['varbit'].append(vb)
    if op == default_op:
        v = b.u16()
        if v != 0xffff: refs['child'].append(v)
    for _ in range(b.u8() + 1):
        v = b.u16()
        if v != 0xffff: refs['child'].append(v)


def _loc(b, op, refs):
    if op == 1 and BUILD == 'rs601':  # 601's layout: per shape, its models
        for _ in range(b.u8()):
            b.u8()
            for _ in range(b.u8()): refs['model'].append(b.u16())
    elif op in (1, 5):
        for _ in range(b.u8()):
            refs['model'].append(b.u16())
            if op == 1: b.u8()
    elif op == 2 or 30 <= op < 35 or 150 <= op < 155: b.str()
    elif op in (14, 15, 19, 28, 29, 39, 69, 75, 81, 101, 104): b.u8()
    elif op in (17, 18, 21, 22, 23, 27, 62, 64, 73, 74, 82, 88, 89, 90, 91, 94, 95, 96, 97, 98, 103, 105): pass
    elif op == 24:
        v = b.u16()
        if v != 0xffff: refs['seq'].append(v)
    elif op in (40, 41): b.skip(4 * b.u8())
    elif op == 42: b.skip(b.u8())
    elif op in (60, 65, 66, 67, 70, 71, 72, 93, 102, 107): b.u16()
    elif op in (77, 92): _multi(b, op, 92, refs)
    elif op == 78: b.u16(); b.u8()
    elif op == 79: b.u16(); b.u16(); b.u8(); b.skip(2 * b.u8())
    elif op in (99, 100): b.u8(); b.u16()
    elif op == 106:
        for _ in range(b.u8()):
            refs['seq'].append(b.u16()); b.u8()
    elif op == 160: b.skip(2 * b.u8())
    elif op == 249: _params(b)
    else: raise ValueError(f'575 loc opcode {op}')


def _npc(b, op, refs):
    if op in (1, 60):
        for _ in range(b.u8()): refs['model'].append(b.u16())
    elif op == 2 or 30 <= op < 35 or 150 <= op < 155: b.str()
    elif op in (12, 100, 101, 119, 125, 128, 140): b.u8()
    elif op in (40, 41): b.skip(4 * b.u8())
    elif op == 42: b.skip(b.u8())
    elif op in (93, 99, 107, 109, 111, 141, 143): pass
    elif op in (95, 97, 98, 102, 103, 122, 123, 126, 137, 138, 142): b.u16()
    elif op == 127: refs['bas'].append(b.u16())
    elif op in (106, 118): _multi(b, op, 118, refs)
    elif op == 113: b.u16(); b.u16()
    elif op in (114, 115): b.u8(); b.u8()
    elif op == 121: b.skip(4 * b.u8())
    elif op == 134: b.u16(); b.u16(); b.u16(); b.u16(); b.u8()
    elif op in (135, 136): b.u8(); b.u16()
    elif op in (158, 159, 162): pass
    elif op in (163, 165, 168): b.u8()
    elif op in (155, 164): b.u16(); b.u16()
    elif op == 160: b.skip(2 * b.u8())
    elif op == 249: _params(b)
    else: raise ValueError(f'575 npc opcode {op}')


def _obj(b, op, refs):
    if op in (1, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93):
        v = b.u16()
        if v != 0xffff: refs['model'].append(v)
    elif op == 2 or 30 <= op < 40: b.str()
    elif op in (4, 5, 6, 7, 8, 95, 97, 98, 110, 111, 112, 121, 122): b.u16()
    elif op in (11, 16, 65): pass
    elif op == 12: b.i32()
    elif op in (40, 41): b.skip(4 * b.u8())
    elif op == 42: b.skip(b.u8())
    elif op in (96, 113, 114, 115): b.u8()
    elif 100 <= op < 110: refs['child'].append(b.u16()); b.u16()  # a stack's look, exported with it
    elif op in (125, 126): b.skip(3)
    elif op in (127, 128, 129, 130): b.u8(); b.u16()
    elif op == 132: b.skip(2 * b.u8())
    elif op == 249: _params(b)
    else: raise ValueError(f'575 obj opcode {op}')


def _spot(b, op, refs):
    if op == 1: refs['model'].append(b.u16())
    elif op == 2:
        v = b.u16()
        if v != 0xffff: refs['seq'].append(v)
    elif op in (4, 5, 6): b.u16()
    elif op in (7, 8): b.u8()
    elif op in (9, 10): pass
    elif op in (40, 41): b.skip(4 * b.u8())
    else: raise ValueError(f'575 spot opcode {op}')


READERS = {'loc': _loc, 'npc': _npc, 'obj': _obj, 'spot': _spot}


def split(kind, d):
    """575 definition [d] of [kind]: ([(opcode, payload bytes)], {'model'|'seq'|'child'|'varbit'|'bas': [ids]})"""
    b = Buf(d); ops = []; refs = {k: [] for k in ('model', 'seq', 'child', 'varbit', 'bas')}
    while True:
        op = b.u8()
        if op == 0:
            assert b.p == len(d), f'575 {kind}: {len(d) - b.p} bytes past its end'
            return ops, refs
        at = b.p
        READERS[kind](b, op, refs)
        ops.append((op, d[at:b.p]))


def refs_of(kind, d): return split(kind, d)[1]


def seq_ops(d):
    """575 seq: {opcode: value} (530's SeqType opcodes, which 575 still uses: 1 frames, 12 chathead frames, 13 sounds)"""
    b = Buf(d); o = {}
    while True:
        op = b.u8()
        if op == 0: return o
        if op == 1:
            n = b.u16(); delays = [b.u16() for _ in range(n)]; files = [b.u16() for _ in range(n)]
            o[1] = (delays, [(b.u16() << 16) | f for f in files])
        elif op in (2, 6, 7): o[op] = b.u16()
        elif op == 3: o[op] = [b.u8() for _ in range(b.u8())]
        elif op in (4, 14, 15, 16): o[op] = True
        elif op in (5, 8, 9, 10, 11): o[op] = b.u8()
        elif op == 12:
            n = b.u8(); fs = [b.u16() for _ in range(n)]
            o[op] = [(b.u16() << 16) | f for f in fs]
        elif op == 13:
            sounds = []
            for _ in range(b.u16()):
                k = b.u8()
                sounds.append([(b.u8() << 16) | b.u16()] + [b.u16() for _ in range(k - 1)] if k else None)
            o[op] = sounds
        elif op == 17: o[op] = b.u8()  # 17-20: 601's, which the port drops
        elif op == 18: o[op] = True
        elif op == 19: o[op] = b.u16()
        elif op == 20: b.skip(5)
        else: raise ValueError(f'575 seq opcode {op}')


def seq_framesets(d):
    """575 seq: the framesets its frames (and chathead frames) are in"""
    o = seq_ops(d)
    return {f >> 16 for f in o.get(1, ([], []))[1] + o.get(12, [])}


def export_model(m):
    save(f'model/{m}.dat', unpack(raw(7, m)))
    save('texture.dat', unpack(raw(26, 0)))  # the texture table, to tell which of a model's textures 530 has alike


def export_seq(i):
    d = defn('seq', i)
    assert d is not None, f'575 has no seq {i}'
    save(f'seq/{i}.dat', d)
    for fs in sorted(seq_framesets(d)):
        frames = group(0, fs)
        if CACHE == 283:  # 634's (RS634=1, or rs601_cache.py's 634 exports)
            own = {f & 0xffff for f in seq_ops(d)[1][1] if f >> 16 == fs}
            frames = {f: data[1:] for f, data in frames.items() if f in own and data[0] == 1}
            assert len(frames) == len(own), f'634 frameset {fs}: a frame without its version byte'
        for f, data in frames.items(): save(f'frames/{fs}/{f}.dat', data)
        for base in {(data[0] << 8) | data[1] for data in frames.values()}:
            save(f'base/{base}.dat', unpack(raw(1, base)))


def bas_seqs(d):
    """575 BAS (config group 32): the seqs it names (530's BasType opcodes; any other stops the export)"""
    b = Buf(d); seqs = []
    def seq(v):
        if v != 0xffff: seqs.append(v)
    while True:
        op = b.u8()
        if op == 0:
            assert b.p == len(d), f'575 bas: {len(d) - b.p} bytes past its end'
            return seqs
        if op == 1: seq(b.u16()); seq(b.u16())
        elif op in (2, 3, 4, 5, 6, 7, 8, 9, 38, 39, 40, 41, 42): seq(b.u16())
        elif op == 26: b.skip(2)
        elif op == 27: b.skip(1 + 12)
        elif op in (29, 31, 34, 37): b.u8()
        elif op in (30, 32, 33, 35, 36, 43, 44, 45, 54): b.u16()
        elif op == 52: b.skip(3 * b.u8())  # 601's random stands (seq, weight): the port drops them
        else: raise ValueError(f'575 bas opcode {op}')


def export_bas(i):
    d = group(2, 32).get(i)
    assert d is not None, f'575 has no bas {i}'
    save(f'bas/{i}.dat', d)
    for s in bas_seqs(d): export_seq(s)


def export_varbit(i):
    d = defn('varbit', i)
    assert d is not None, f'575 has no varbit {i}'
    save(f'varbit/{i}.dat', d)


def export_def(kind, i, seen=None):
    """575 [kind] [i] and everything it names: models, seqs (with frames and bases), BAS, varbits, multi children"""
    seen = set() if seen is None else seen
    if (kind, i) in seen: return
    seen.add((kind, i))
    d = defn(kind, i)
    assert d is not None, f'575 has no {kind} {i}'
    save(f'{kind}/{i}.dat', d)
    refs = refs_of(kind, d)
    for m in refs['model']: export_model(m)
    for s in refs['seq']: export_seq(s)
    for v in refs['varbit']: export_varbit(v)
    for b in refs['bas']: export_bas(b)
    for c in refs['child']: export_def(kind, c, seen)


def export_sprite(g):
    save(f'sprite/{g}.dat', unpack(raw(8, g)))


def region_locs(b):
    p = 0; out = []
    def usmart():
        nonlocal p
        if b[p] < 128: v = b[p]; p += 1; return v
        v = ((b[p] << 8) | b[p + 1]) - 32768; p += 2; return v
    lid = -1
    while True:
        d = usmart()
        while d == 32767: d = 32767 + usmart()
        if d == 0: break
        lid += d; pos = 0
        while True:
            q = usmart()
            if q == 0: break
            pos += q - 1; a = b[p]; p += 1
            out.append((lid, (pos >> 12) & 3, (pos >> 6) & 63, pos & 63, a >> 2, a & 3))
    return out


def region_floors(t):
    """underlays and overlays (definition ids) a 575 terrain file (u8 opcodes, as 530's) uses"""
    p = 0; under = set(); over = set()
    for _ in range(4 * 64 * 64):
        while True:
            op = t[p]; p += 1
            if op == 0: break
            if op == 1: p += 1; break
            if op <= 49: over.add(t[p] - 1); p += 1
            elif op > 81: under.add(op - 82)
    return sorted(under), sorted(over)


def region_groups(region):
    x, y = region >> 8, region & 0xff
    return group_by_name(5, f'm{x}_{y}'), group_by_name(5, f'l{x}_{y}')


def region_terrain(region):
    mg, _ = region_groups(region)
    return None if mg is None else unpack(raw(5, mg))


def region_loc_file(region):
    _, lg = region_groups(region)
    return b'' if lg is None else unpack(raw(5, lg), key(region))


def export_region(region):
    terrain = region_terrain(region)
    assert terrain is not None, f'575 has no map square {region}'
    locs = region_loc_file(region)
    save(f'map/{region}.terrain.dat', terrain)
    save(f'map/{region}.locs.dat', locs)
    seen = set()
    for lid in sorted({l[0] for l in region_locs(locs)}): export_def('loc', lid, seen)
    under, over = region_floors(terrain)
    for u in under: save(f'floor/under/{u}.dat', group(2, 1)[u])
    for o in over: save(f'floor/over/{o}.dat', group(2, 4)[o])
    return {'locs': len(seen), 'under': under, 'over': over}


def find(kind, text):
    a, shift = ARCHIVES[kind]
    for g in sorted(index(a)):
        for f, d in group(a, g).items():
            ops, _ = split(kind, d)
            name = next((p[:-1].decode('cp1252') for op, p in ops if op == 2), None)
            if name and text.lower() in name.lower(): print((g << shift) | f, name)


def main(what, args):
    if what == 'find': find(args[0], ' '.join(args[1:]))
    elif what == 'regions':
        for x in range(256):
            for y in range(256):
                if group_by_name(5, f'm{x}_{y}') is not None: print((x << 8) | y, x * 64, y * 64)
    elif what == 'region':
        for r in map(int, args): print(r, export_region(r))
    elif what == 'model':
        for m in map(int, args): export_model(m)
    elif what == 'seq':
        for s in map(int, args): export_seq(s)
    elif what == 'bas':
        for s in map(int, args): export_bas(s)
    elif what == 'sprite':
        for g in map(int, args): export_sprite(g)
    elif what in READERS:
        for i in map(int, args): export_def(what, i)
    else: sys.exit(__doc__)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2:])
