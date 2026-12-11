"""RuneScape build 699's cache (OpenRS2 cache 1610, 21 January 2012: the Polypore Dungeon) and the exports the cache
tool's 699 ports (src/Rs699.kt) read from server/tools/cache/rs699/, in rs575_cache.py's layout and with its commands:

  uv run -q --python 3.12 python server/tools/cache/rs699_cache.py <what> <ids...>

  scan    reads every loc, npc, obj, spot, seq and BAS of 699 and counts those that do not parse to their exact end
  part    <region> <x0> <x1> <y0> <y1>: 699's terrain of a square and build 712's placements on it, with the locs
          inside the rectangle (the River Salve's west bank and bridge to the Polypore island)

699 is 634's reader (rs601_cache.py) with these differences:
  - model ids are big smarts (a u16, or with the top bit set a u32 & 0x7fffffff) everywhere a definition names one:
    loc 1 and 5, npc 1 and 60, obj 1, 23-26, 78, 79 and 90-93, spot 1; so are seq ids in loc 24 and 106 and spot 2,
    a loc multi's children (77, 92) and npc 138 and 139;
  - new loc opcodes 173 (two u16s), 177 and 189 (none), 178 and 186 (a byte); obj 139 and 140 (a u16 each);
  - a BAS names no seq by 32767;
  - a frame starts with a version byte (1), which the export drops, as 530's frames have none.
src/Rs699.kt rewrites the exports into 634's layout for the porter. An obj's noted and lent forms (97, 121) are exported
with it. Raw groups are kept under out/rs699raw/ (git-ignored), so a rerun fetches nothing."""
import os
import sys
from collections import Counter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rs575_cache as rs  # noqa: E402

rs.CACHE = 1610
rs.RAW = os.path.join(rs.REPO, 'out', 'rs699raw')
rs.OUT = os.path.join(rs.HERE, 'rs699')


def big(b: rs.Buf) -> int:
    """a big smart: a u16, or with its top bit set a u32 & 0x7fffffff; 32767 is none (-1)"""
    if b.b[b.p] & 0x80: return b.i32() & 0x7fffffff
    v = b.u16()
    return -1 if v == 32767 else v


def _models(b: rs.Buf, refs: dict) -> None:
    for _ in range(b.u8()):
        m = big(b)
        if m >= 0: refs['model'].append(m)


def _shapes(b: rs.Buf, refs: dict) -> None:
    for _ in range(b.u8()):
        b.u8()
        _models(b, refs)


def _params(b: rs.Buf) -> None:
    for _ in range(b.u8()):
        s = b.u8(); b.skip(3)
        b.str() if s else b.i32()


def _multi(b: rs.Buf, op: int, default_op: int, refs: dict, kid=None) -> None:
    kid = kid or rs.Buf.u16
    vb = b.u16(); b.u16()
    if vb != 0xffff: refs['varbit'].append(vb)
    kids = ([kid(b)] if op == default_op else []) + [kid(b) for _ in range(b.u8() + 1)]
    refs['child'].extend(k for k in kids if k not in (0xffff, -1))


def _loc(b: rs.Buf, op: int, refs: dict) -> None:
    if op == 1: _shapes(b, refs)
    elif op == 5: _shapes(b, refs); _shapes(b, refs)
    elif op == 2 or 30 <= op < 35 or 150 <= op < 155: b.str()
    elif op in (14, 15, 19, 28, 29, 39, 69, 75, 81, 101, 104): b.u8()
    elif op in (17, 18, 21, 22, 23, 27, 62, 64, 73, 74, 82, 88, 89, 90, 91, 94, 96, 97, 98, 103, 105, 168, 169, 177, 189): pass
    elif op in (178, 186): b.u8()
    elif op == 173: b.u16(); b.u16()
    elif op == 24:
        v = big(b)
        if v >= 0: refs['seq'].append(v)
    elif op in (40, 41): b.skip(4 * b.u8())
    elif op == 42: b.skip(b.u8())
    elif op in (60, 65, 66, 67, 70, 71, 72, 93, 95, 102, 107, 167): b.u16()
    elif op in (77, 92): _multi(b, op, 92, refs, big)
    elif op == 78: b.u16(); b.u8()
    elif op == 79: b.u16(); b.u16(); b.u8(); b.skip(2 * b.u8())
    elif op in (99, 100): b.u8(); b.u16()
    elif op == 106:
        for _ in range(b.u8()):
            refs['seq'].append(big(b)); b.u8()
    elif op == 160: b.skip(2 * b.u8())
    elif op == 163: b.skip(4)
    elif op in (170, 171): b.u8() if b.b[b.p] < 128 else b.u16()
    elif op == 249: _params(b)
    else: raise ValueError(f'699 loc opcode {op}')


def _npc(b: rs.Buf, op: int, refs: dict) -> None:
    if op in (1, 60): _models(b, refs)
    elif op == 2 or 30 <= op < 35 or 150 <= op < 155: b.str()
    elif op in (12, 100, 101, 119, 125, 128, 140, 163, 165, 168): b.u8()
    elif op in (40, 41): b.skip(4 * b.u8())
    elif op == 42: b.skip(b.u8())
    elif op in (93, 99, 107, 109, 111, 141, 143, 158, 159, 162): pass
    elif op in (95, 97, 98, 102, 103, 122, 123, 126, 137, 142): b.u16()
    elif op == 127: refs['bas'].append(b.u16())
    elif op in (106, 118): _multi(b, op, 118, refs)
    elif op == 113: b.u16(); b.u16()
    elif op in (114, 115): b.u8(); b.u8()
    elif op == 121: b.skip(4 * b.u8())
    elif op == 134: b.skip(9)
    elif op in (135, 136): b.u8(); b.u16()
    elif op in (138, 139): big(b)
    elif op in (155, 164): b.skip(4)
    elif op == 160: b.skip(2 * b.u8())
    elif op == 249: _params(b)
    else: raise ValueError(f'699 npc opcode {op}')


def _obj(b: rs.Buf, op: int, refs: dict) -> None:
    if op in (1, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93):
        v = big(b)
        if v >= 0: refs['model'].append(v)
    elif op == 2 or 30 <= op < 40: b.str()
    elif op in (97, 121): refs['child'].append(b.u16())  # its noted or lent form, exported with it
    elif op in (4, 5, 6, 7, 8, 95, 98, 110, 111, 112, 122, 139, 140): b.u16()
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
    else: raise ValueError(f'699 obj opcode {op}')


def _spot(b: rs.Buf, op: int, refs: dict) -> None:
    if op == 1:
        v = big(b)
        if v >= 0: refs['model'].append(v)
    elif op == 2:
        v = big(b)
        if v >= 0: refs['seq'].append(v)
    elif op in (4, 5, 6): b.u16()
    elif op in (7, 8): b.u8()
    elif op in (9, 10): pass
    elif op in (40, 41): b.skip(4 * b.u8())
    else: raise ValueError(f'699 spot opcode {op}')


rs.READERS.update(loc=_loc, npc=_npc, obj=_obj, spot=_spot)


def _seq_span(b: rs.Buf, op: int) -> None:
    if op == 1: n = b.u16(); b.skip(6 * n)
    elif op in (2, 6, 7, 19): b.skip(2)
    elif op == 3: b.skip(b.u8())
    elif op in (4, 14, 15, 16, 18): pass
    elif op in (5, 8, 9, 10, 11, 17): b.skip(1)
    elif op == 12: b.skip(4 * b.u8())
    elif op == 13:
        for _ in range(b.u16()):
            k = b.u8()
            if k: b.skip(3 + 2 * (k - 1))
    elif op == 20: b.skip(5)
    else: raise ValueError(f'699 seq opcode {op}')


def seq_span_all(d: bytes) -> list:
    """699 seq [d] as [(opcode, payload)], to its exact end"""
    b = rs.Buf(d); out = []
    while True:
        op = b.u8()
        if op == 0:
            assert b.p == len(d), f'699 seq: {len(d) - b.p} bytes past its end'
            return out
        at = b.p; _seq_span(b, op); out.append((op, d[at:b.p]))


def bas_seqs(d: bytes) -> list:
    """699 BAS: 601's opcodes (rs601_cache.py); the seqs 575's opcodes name"""
    b = rs.Buf(d); seqs = []
    while True:
        op = b.u8()
        if op == 0:
            assert b.p == len(d), f'699 bas: {len(d) - b.p} bytes past its end'
            return [s for s in seqs if s != 0xffff]
        if op == 1: seqs += [b.u16(), b.u16()]
        elif op in (2, 3, 4, 5, 6, 7, 8, 9, 38, 39, 40, 41, 42): seqs.append(b.u16())
        elif op == 27: b.skip(13)
        elif op in (29, 31, 34, 37): b.u8()
        elif op in (26, 30, 32, 33, 35, 36, 43, 44, 45, 46, 47, 48, 49, 50, 51, 54): b.skip(2)
        elif op == 52: b.skip(3 * b.u8())
        elif op == 53: pass
        elif op == 55: b.skip(3)
        elif op == 56: b.skip(7)
        else: raise ValueError(f'699 bas opcode {op}')


def seq_framesets(d: bytes) -> set:
    """the framesets a 699 seq's frames (opcode 1) and chathead frames (12) are in"""
    ops = dict(seq_span_all(d)); out = set()
    if 1 in ops:
        p = ops[1]; n = (p[0] << 8) | p[1]
        out |= {(p[2 + 4 * n + 2 * i] << 8) | p[3 + 4 * n + 2 * i] for i in range(n)}
    if 12 in ops:
        p = ops[12]; n = p[0]
        out |= {(p[1 + 2 * n + 2 * i] << 8) | p[2 + 2 * n + 2 * i] for i in range(n)}
    return out


def export_seq(i: int) -> None:
    """699 seq [i], its framesets whole (each frame's leading version byte, 1, dropped: 530's frames have none) and their
    framebases"""
    d = rs.defn('seq', i)
    assert d is not None, f'699 has no seq {i}'
    rs.save(f'seq/{i}.dat', d)
    for fs in sorted(seq_framesets(d)):
        frames = rs.group(0, fs)
        assert all(f[0] == 1 for f in frames.values()), f'699 frameset {fs}: a frame without version byte 1'
        for f, data in frames.items(): rs.save(f'frames/{fs}/{f}.dat', data[1:])
        for base in {(data[1] << 8) | data[2] for data in frames.values()}:
            rs.save(f'base/{base}.dat', rs.unpack(rs.raw(1, base)))


def _bas_seqs(d: bytes) -> list:
    return [s for s in bas_seqs(d) if s != 32767]  # 699's none


rs.export_seq, rs.seq_framesets, rs.bas_seqs = export_seq, seq_framesets, _bas_seqs


PLACEMENTS = 299  # build 712 (14 April 2012): the first after 699 whose keys open the River Salve's west bank


def export_part(region: int, xs: range, ys: range) -> dict:
    """699 square [region]'s terrain with build 712's placements on it (699's own have no key on OpenRS2), and the
    definitions of the locs inside world x [xs], y [ys]: the part Polypore699.kt merges into our square"""
    terrain = rs.region_terrain(region)
    rs.CACHE, rs.RAW, rs._keys, rs._idx = PLACEMENTS, os.path.join(rs.REPO, 'out', 'rs712raw'), None, {}
    try: locs = rs.region_loc_file(region)
    finally: rs.CACHE, rs.RAW, rs._keys, rs._idx = 1610, os.path.join(rs.REPO, 'out', 'rs699raw'), None, {}
    rs.save(f'map/{region}.terrain.dat', terrain)
    rs.save(f'map/{region}.locs.dat', locs)
    rx, ry = (region >> 8) << 6, (region & 0xff) << 6
    inside = sorted({l[0] for l in rs.region_locs(locs) if rx + l[2] in xs and ry + l[3] in ys})
    seen = set()
    for lid in inside: rs.export_def('loc', lid, seen)
    under, over = rs.region_floors(terrain)
    for u in under: rs.save(f'floor/under/{u}.dat', rs.group(2, 1)[u])
    for o in over: rs.save(f'floor/over/{o}.dat', rs.group(2, 4)[o])
    return {'locs': len(inside), 'under': len(under), 'over': len(over)}


def scan() -> None:
    """every definition of each kind: how many parse to their end, and the opcodes the others stop at"""
    for kind in ('npc', 'obj', 'loc', 'spot'):
        a, shift = rs.ARCHIVES[kind]
        ok = 0; bad = Counter(); short = Counter()
        for g in sorted(rs.index(a)):
            for f, d in rs.group(a, g).items():
                try:
                    rs.split(kind, d); ok += 1
                except ValueError as e: bad[str(e)] += 1
                except (AssertionError, IndexError) as e: short[str(e)[:40]] += 1
        print(kind, ok, 'parse;', sum(bad.values()), 'stop at', bad.most_common(12), ';', sum(short.values()), 'misread', short.most_common(4))


if __name__ == '__main__':
    what, args = sys.argv[1], sys.argv[2:]
    if what == 'scan': scan()
    elif what == 'part':  # part <region> <x0> <x1> <y0> <y1>
        r, x0, x1, y0, y1 = map(int, args)
        print(r, export_part(r, range(x0, x1 + 1), range(y0, y1 + 1)))
    else: rs.main(what, args)
