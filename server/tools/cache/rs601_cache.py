"""RuneScape build 601's cache (OpenRS2 cache 263, 14 April 2010: Dungeoneering's launch) and the exports the cache
tool's 601 ports read from server/tools/cache/rs601/, in rs575_cache.py's layout and with its commands (see there):

  uv run -q --python 3.12 python server/tools/cache/rs601_cache.py <what> <ids...>

601 is 575's reader with these differences; with them every one of 601's 52,253 locs, 11,258 npcs, 18,634 objs and
2,617 spots parses to its exact end:
  - loc opcode 1: a count, then for each shape its type, a count and that many u16 models (575: model, type pairs);
  - loc opcode 5: two such lists back to back, the second the low-detail one (575: one list of bare models);
  - loc opcode 95: a u16 (575: none); loc 163 and npc 155: four bytes (a tint); npc 159: none;
  - npc 160 and obj 132: a count and that many u16s.
Cache MAPS (283, build 634) adds loc opcodes 167 (a u16), 168 and 169 (none), 170 and 171 (a smart); with them every
one of its 57,203 locs parses too. A template square's loc that 601 lacks is exported from MAPS, with all it names,
under rs601/634/ in the same layout.
A shape with more than one model is merged into one model when ported (530's LocType holds one per shape).
  rooms   writes server/data/dungeoneering/rooms.json: every room template's theme, kind, south-west tile and doorways,
          from cache 283's map squares (MAPS; 465's locs where 283 has no key)
  squares <theme...>  exports a theme's template squares to rs601/map/: 283's terrain and locs (465's where 283 has
          no key), 601's definitions (283's for a loc 601 lacks)
  634 <what> <ids...>  exports from cache MAPS instead, to rs601/634/ (npcs, objs and interfaces only 634 has: npc opcode 163,
          a byte, is 634's), for Rs601.kt's 634 ports
  textures  exports 601's textures past 530's to rs601/texture/ in 530's layout, with the sprites they name (Rs601Textures.kt)
  spellbook  exports 634's Dungeoneering spellbook (interface 950) and the sprite groups it shows that 530 lacks to rs634/
          (iface/950/, sprite/), apart from rs601/634/, whose every sprite Rs601.kt's 634 port places (DgSpellbook634.kt)
  iface <id...>  exports an interface's components to rs601/iface/<id>/<component>.dat as 601 wrote them (if3; the
          cache tool converts them to 530's, Rs601.kt's DG_IFACES), every sprite group they show to rs601/sprite/ and
          every font's metrics to rs601/font/
  endscreen  exports 634's end-of-floor screen to rs634/endscreen/: its interface (933) with its event handlers, every
          clientscript those reach but the ones 530 has alike (38, 40, 44 and theirs), its titles' enums, the sprites
          only its scripts show and its sounds (DgEndScreen634.kt)
  script <id...>, enum <id...>  a clientscript or an enum as 601 wrote it, to rs601/script/ or rs601/enum/ (the skills
          tab's, Rs601.kt's DG_SCRIPTS and DG_ENUMS)
Raw groups are kept under out/rs601raw/ (git-ignored), so a rerun fetches nothing."""
import contextlib
import functools
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rs575_cache as rs  # noqa: E402

rs.CACHE = 263
rs.RAW = os.path.join(rs.REPO, 'out', 'rs601raw')
rs.OUT = os.path.join(rs.HERE, 'rs601')


def shapes(b, refs):
    """one of 601's model lists: [(shape, [models])]"""
    out = []
    for _ in range(b.u8()):
        shape = b.u8()
        models = [b.u16() for _ in range(b.u8())]
        refs['model'].extend(models)
        out.append((shape, models))
    return out


def _loc(b, op, refs):
    if op == 1: shapes(b, refs)
    elif op == 5: shapes(b, refs); shapes(b, refs)
    elif op == 95: b.u16()  # 575's has no payload
    elif op == 163: b.skip(4)
    elif op == 167: b.u16()  # 634's (cache MAPS'), as are 168-171
    elif op in (168, 169): pass
    elif op in (170, 171): b.u8() if b.b[b.p] < 128 else b.u16()
    else: rs575_loc(b, op, refs)


def _npc(b, op, refs):
    if op == 159: pass
    elif op == 155: b.skip(4)
    elif op == 160: b.skip(2 * b.u8())
    else: rs575_npc(b, op, refs)


def bas_seqs(d):
    """601 BAS: 575's opcodes, and 46-51 (a seq each), 52 (a count of seq, weight pairs), 53 (none), 54 (2 bytes), 55
    (3), 56 (7): with these every one of 601's BAS parses to its end. The port drops 46-56 (530's BasType lacks them),
    so 575's seqs are exported, and the likeliest random stand of a BAS without a stand of its own, which the port
    makes its stand (Rs575Porter.bas)."""
    b = rs.Buf(d); seqs = []; stand = None; randoms = []
    while True:
        op = b.u8()
        if op == 0:
            assert b.p == len(d), f'601 bas: {len(d) - b.p} bytes past its end'
            if stand == 0xffff and randoms: seqs.append(max(randoms, key=lambda r: r[1])[0])
            return [s for s in seqs if s != 0xffff]
        if op == 1: stand = b.u16(); seqs += [stand, b.u16()]
        elif op in (2, 3, 4, 5, 6, 7, 8, 9, 38, 39, 40, 41, 42): seqs.append(b.u16())
        elif op == 27: b.skip(13)
        elif op in (29, 31, 34, 37): b.u8()
        elif op in (26, 30, 32, 33, 35, 36, 43, 44, 45, 46, 47, 48, 49, 50, 51, 54): b.skip(2)
        elif op == 52: randoms = [(b.u16(), b.u8()) for _ in range(b.u8())]
        elif op == 53: pass
        elif op == 55: b.skip(3)
        elif op == 56: b.skip(7)
        else: raise ValueError(f'601 bas opcode {op}')


rs.bas_seqs = bas_seqs
_seq_ops_575 = rs.seq_ops


def seq_ops(d):
    """601 seq: 575's opcodes and 17 (a byte) and 18 (none), which the port drops; every one of 601's 13,799 seqs parses
    with them. 634's (cache MAPS') add 19 (a frame and a byte) and 20 (a frame and two u16s: a sound's delays), dropped
    alike. Read by stripping 17-20 out and handing the rest to 575's reader."""
    b = rs.Buf(d); out = bytearray()
    while True:
        at = b.p; op = b.u8()
        if op == 0: out.append(0); return _seq_ops_575(bytes(out))
        if op == 17: b.skip(1); continue
        if op == 18: continue
        if op == 19: b.skip(2); continue
        if op == 20: b.skip(5); continue
        _span(b, op)
        out += d[at:b.p]


def _span(b, op):
    if op == 1: n = b.u16(); b.skip(6 * n)
    elif op in (2, 6, 7): b.skip(2)
    elif op == 3: b.skip(b.u8())
    elif op in (4, 14, 15, 16): pass
    elif op in (5, 8, 9, 10, 11): b.skip(1)
    elif op == 12: b.skip(4 * b.u8())
    elif op == 13:
        for _ in range(b.u16()):
            k = b.u8()
            if k: b.skip(3 + 2 * (k - 1))
    else: raise ValueError(f'601 seq opcode {op}')


rs.seq_ops = seq_ops


def _obj(b, op, refs):
    if op == 132: b.skip(2 * b.u8())
    else: rs575_obj(b, op, refs)


rs575_loc, rs575_npc, rs575_obj = rs.READERS['loc'], rs.READERS['npc'], rs.READERS['obj']
rs.READERS.update(loc=_loc, npc=_npc, obj=_obj)


def loc_shapes(d):
    """601 loc [d]: {opcode 1 or 5: its list(s) of (shape, [models])}"""
    out = {}
    for op, p in rs.split('loc', d)[0]:
        if op in (1, 5):
            b = rs.Buf(p); refs = {'model': []}
            out[op] = [shapes(b, refs) for _ in range(1 if op == 1 else 2)]
    return out


# --- Daemonheim's room templates: map squares x 0-11, y 30-87, each four by four rooms of 16 tiles (planes 0 and 1). A
# room's doorways hold a Barricade (25636) and a Door (50342) at an edge's middle. The squares come from cache MAPS,
# which holds keys for 201 of them (263 holds 71); their Frozen, Abandoned and Furnished locs are all 601's. For 16
# more, every theme's puzzle square x 6 among them (Frozen's hoardstalker, flower roots, poltergeist and keystone bridge
# rooms), no key OpenRS2 has opens 283 or any other cache it holds from 2010-2012: their locs come from cache LATE,
# whose maps are unencrypted, their terrain from MAPS (unencrypted). Of the 201 both read, LATE has 165 loc for loc as
# MAPS has them, and the rest differ only in nameless wall trim, but for the start rooms' furniture. ---
MAPS = 283  # OpenRS2 cache 283, build 634, 9 December 2010
LATE = 465  # OpenRS2 cache 465, build 788, December 2013: a map square is group x | y << 7, its file 0 the locs
THEMES = ('frozen', 'abandoned', 'furnished', 'occult', 'warped')
# a room's doorway on each side is its door's tile (601's doors are 1 x 2, the south-west tile here)
DOORWAY_TILES = {(7, 0): 'S', (7, 15): 'N', (0, 7): 'W', (15, 7): 'E'}


def template(rx, ry):
    """(theme, kind) of template square rx, ry, or None: a theme's normal rooms are 4 rows from y 30 (6 apart), its
    puzzle rooms 2 rows from y 66, its start rooms x 1 and boss rooms x 3 at y 78 (2 apart, start's next row too)"""
    for t, theme in enumerate(THEMES):
        if 30 + 6 * t <= ry < 34 + 6 * t: return theme, 'normal'
        if ry in (66 + 2 * t, 67 + 2 * t): return theme, 'puzzle'
        if rx == 1 and ry in (78 + 2 * t, 79 + 2 * t): return theme, 'start'
        if rx == 3 and ry == 78 + 2 * t: return theme, 'boss'
    return None


@contextlib.contextmanager
def maps():
    """reads inside come from cache MAPS (raw groups under out/rs634raw/), not 263, and exports go to rs601/634/ (its
    own models, seqs and texture table, whose ids are MAPS')"""
    saved = rs.CACHE, rs.RAW, rs._keys, rs._idx, rs._groups, rs.OUT
    rs.CACHE, rs.RAW, rs._keys, rs._idx, rs._groups = MAPS, os.path.join(rs.REPO, 'out', 'rs634raw'), None, {}, {}
    rs.OUT = os.path.join(saved[5], '634')
    try: yield
    finally: rs.CACHE, rs.RAW, rs._keys, rs._idx, rs._groups, rs.OUT = saved


@contextlib.contextmanager
def late():
    """reads inside come from cache LATE (raw groups under out/rs465raw/)"""
    saved = rs.CACHE, rs.RAW, rs._keys, rs._idx, rs._groups
    rs.CACHE, rs.RAW, rs._keys, rs._idx, rs._groups = LATE, os.path.join(rs.REPO, 'out', 'rs465raw'), None, {}, {}
    try: yield
    finally: rs.CACHE, rs.RAW, rs._keys, rs._idx, rs._groups = saved


def square_locs(rx, ry):
    """a template square's loc file: MAPS's, or LATE's where MAPS has no key for it"""
    with maps():
        if rs.key(rx << 8 | ry) is not None: return rs.region_loc_file(rx << 8 | ry)
    with late(): return rs.group(5, rx | ry << 7)[0]


def squares():
    """every template square MAPS has that holds locs: (rx, ry, theme, kind)"""
    with maps():
        have = [(rx, ry) for ry in range(30, 88) for rx in range(12) if template(rx, ry) and rs.group_by_name(5, f'l{rx}_{ry}') is not None]
    return [(rx, ry, *template(rx, ry)) for rx, ry in have if len(square_locs(rx, ry)) > 1]


@functools.cache
def enters(lid):
    """whether loc [lid] is a door: Enter (a plain door, a puzzle's) or Unlock (a puzzle's challenge door, its other doors);
    the rest on a doorway's tile are furniture (a Runecrafting altar's Imbue, or no option)"""
    with maps(): d = rs.defn('loc', lid)
    return d is not None and any(30 <= op < 35 and p.rstrip(b'\0') in (b'Enter', b'Unlock') for op, p in rs.split('loc', d)[0])


def rooms():
    """every template room: theme, kind, south-west tile, doorways. A doorway is a door (a centrepiece with Enter) on
    its tile, not a Barricade (25636): some doors have none, and the start rooms' ladder has two"""
    out = []
    for rx, ry, theme, kind in squares():
        locs = rs.region_locs(square_locs(rx, ry))
        for cx in range(4):
            for cy in range(4):
                x0, y0 = cx * 16, cy * 16
                sides = {DOORWAY_TILES[(x - x0, y - y0)] for (lid, z, x, y, t, _) in locs
                         if z == 0 and t == 10 and (x - x0, y - y0) in DOORWAY_TILES and enters(lid)}
                # a boss room's one way in is its south doorway (the fan server's BossRoom: SOUTH_DOOR alone)
                if kind == 'boss' and 'S' in sides: sides = {'S'}
                if sides: out.append({'theme': theme, 'kind': kind, 'x': rx * 64 + x0, 'y': ry * 64 + y0,
                                      'doors': ''.join(s for s in 'NESW' if s in sides)})
    return out


def export_squares(theme):
    """[theme]'s template squares into rs601/map/: terrain and locs from cache MAPS, the locs' definitions (and all
    they name) and the floors from 601's"""
    seen = set()
    for rx, ry, t, _ in squares():
        if t != theme: continue
        region = rx << 8 | ry
        with maps(): terrain = rs.region_terrain(region)
        locs = square_locs(rx, ry)
        rs.save(f'map/{region}.terrain.dat', terrain)
        rs.save(f'map/{region}.locs.dat', locs)
        for lid in sorted({l[0] for l in rs.region_locs(locs)}):
            if rs.defn('loc', lid) is not None: rs.export_def('loc', lid, seen)
            else:
                with maps(): rs.export_def('loc', lid, set())
        under, over = rs.region_floors(terrain)
        for u in under: rs.save(f'floor/under/{u}.dat', rs.group(2, 1)[u])
        for o in over:  # 601's, or MAPS's for those 601 lacks (Occult's 227-230: textures of 634's own)
            d = rs.group(2, 4).get(o)
            if d is None:
                with maps(): d = rs.group(2, 4)[o]
            rs.save(f'floor/over/{o}.dat', d)
        print(region, f'{rx}_{ry}', len(locs), 'bytes of locs')


def export_iface(i):
    """interface [i]'s components, the sprite groups they show and their fonts' metrics (see iface above)"""
    for f, d in rs.group(3, i).items():
        rs.save(f'iface/{i}/{f}.dat', d)
        p = 2 + (d[2:].index(0) + 1 if d[1] & 0x80 else 0) + 17  # past the 17 bytes every if3 component starts with
        if d[1] & 0x7f == 5:  # a sprite: its group a u32
            s = int.from_bytes(d[p:p + 4], 'big')
            if s != 0xffffffff: rs.export_sprite(s)
        if d[1] & 0x7f == 4:  # a text: its font a u16, a sprite group and a metrics group (archive 13) alike
            s = int.from_bytes(d[p:p + 2], 'big')
            if s != 0xffff: rs.export_sprite(s); rs.save(f'font/{s}.dat', rs.unpack(rs.raw(13, s)))
    print(i, 'components exported')


# --- textures (archive 9: one group a texture, its ops; rt4's Texture and TextureOp*.decode read the same ops) ---
def _curve(b): b.skip(1); b.skip(4 * b.u8())
def _gradient(b):
    if b.u8() == 0: b.skip(5 * b.u8())
def _shapes(b):
    for _ in range(b.u8()): b.skip({0: 12, 1: 20, 2: 15, 3: 15}[b.u8()])


# an op type's inputs, and each opcode's payload (bytes, or a reader for a variable one); a missing opcode has none
OP_INPUTS = [0, 0, 0, 0, 0, 1, 1, 2, 1, 1, 1, 1, 0, 0, 0, 0, 0, 1, 0, 3, 1, 3, 1, 1, 1, 1, 1, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0, 0, 0]
OP_PAYLOAD = {
    0: {0: 1}, 1: {0: 3}, 4: {0: 1, 1: 1, 2: 2, 3: 2, 4: 2, 5: 2, 6: 2, 7: 2}, 5: {0: 1, 1: 1, 2: 1}, 6: {0: 2, 1: 2, 2: 1},
    7: {0: 1, 1: 1}, 8: {0: _curve}, 9: {0: 1, 1: 1, 2: 1}, 10: {0: _gradient}, 11: {0: 2, 1: 2, 2: 2}, 12: {0: 1, 1: 1, 3: 1},
    14: {0: 2}, 15: {0: 1, 1: 1, 2: 2, 3: 1, 4: 1, 5: 1, 6: 1}, 16: {0: 1, 1: 1, 2: 2}, 17: {0: 2, 1: 1, 2: 1}, 18: {0: 2},
    19: {0: 2, 1: 1}, 20: {0: 1, 1: 1}, 21: {0: 1}, 22: {0: 1}, 23: {0: 1}, 25: {0: 2, 1: 2, 2: 2, 3: 2, 4: 3}, 26: {0: 2, 1: 2},
    27: {0: 1, 1: 2, 2: 1}, 28: {0: 1, 1: 2, 2: 2, 3: 2, 4: 2, 5: 2, 6: 1, 7: 2, 8: 2}, 29: {0: _shapes, 1: 1},
    30: {0: 2, 1: 2, 2: 1}, 31: {0: 2, 1: 2, 2: 2, 3: 2}, 32: {0: 2, 1: 2, 2: 2}, 33: {0: 2, 1: 1}, 35: {0: 2}, 36: {0: 2},
    37: {k: 2 for k in range(7)}, 38: {0: 1, 1: 2, 2: 1, 3: 2, 4: 2}, 39: {0: 2},
}
SPRITE_OPS = (18, 39)  # a sprite's (tiled or not): opcode 0 its sprite group


def texture530(d):
    """601's texture def [d] as 530 reads it, and the (offset, sprite group) of each sprite it names. 601 adds an op 530's
    textures don't use (a third output, its index after the two 530 reads) and a last byte: both are dropped, the ops
    kept (530 builds a texture only from the ops its two outputs reach)."""
    b = rs.Buf(d); sprites = []
    for _ in range(b.u8()):
        b.skip(1); kind = b.u8(); b.skip(1)
        octaves = 4
        for _ in range(b.u8()):
            op = b.u8()
            if kind in SPRITE_OPS and op == 0: sprites.append((b.p, b.u16())); continue
            if kind == 34:  # perlin noise: its amplitudes follow a negative persistence, one an octave
                if op == 1: octaves = b.u8()
                elif op == 2: b.skip(2 * octaves if b.u16() >= 0x8000 else 0)
                elif op in (0, 3, 4, 5, 6): b.skip(1)
                continue
            n = OP_PAYLOAD[kind].get(op, 0)
            n(b) if callable(n) else b.skip(n)
        b.skip(OP_INPUTS[kind])
    b.skip(2)  # the colour and alpha outputs
    assert len(d) == b.p + 11, f'texture: {len(d) - b.p} bytes after the outputs, not 11'
    return d[:b.p] + d[b.p + 1:b.p + 10], sprites


def export_textures():
    """601's textures past 530's (681 on: 680 is 530's own, unlike 601's) to texture/<id>.dat in 530's layout, the
    sprite groups they name to texture/sprite/ (not sprite/, the interfaces'), and texture/sprites.txt: each (texture,
    offset of a sprite group, group); then, alike under 634/ with MAPS's table as texture.dat, MAPS's (634's) that 601
    lacks (Occult's and Warped's walls and floors)"""
    def defined(t): return {g for g in range((t[0] << 8) | t[1]) if t[2 + g] == 1}
    have = defined(rs.unpack(rs.raw(26, 0)))
    with maps(): t634 = rs.unpack(rs.raw(26, 0))
    for build, ids in ((contextlib.nullcontext, sorted(g for g in have if g >= 681)), (maps, sorted(defined(t634) - have))):
        with build():
            lines = []
            for g in ids:
                d, sprites = texture530(rs.group(9, g)[0])
                rs.save(f'texture/{g}.dat', d)
                for at, s in sprites:
                    rs.save(f'texture/sprite/{s}.dat', rs.unpack(rs.raw(8, s))); lines.append(f'{g} {at} {s}')
            rs.save('texture/sprites.txt', ('\n'.join(lines) + '\n').encode())
            if build is maps: rs.save('texture.dat', t634)
            print(len(ids), 'textures,', len(lines), 'sprite ops')


# the end screen's scripts: its window's load, click and timer, its members' boxes (each one's box, name and six titles) and
# the numbered boxes' colours; what they call follows. 38, 40 and 44 (a tooltip's and a sprite's) are 530's alike.
END_SCRIPTS = [2275, 3267, 3276, 3272, 2277, 2279, 2280, 2281, 2282, 2285, 2286, 2287, 2288, 2939, 2942, 2965, 2966, 3021, 3033,
               3034, 3162, *range(3240, 3248), *range(3249, 3257), *range(3258, 3265), 950, 951, 952, 953, 1199]


def script_calls(d):
    """the clientscripts a clientscript calls (opcode 40)"""
    end = len(d) - 2 - int.from_bytes(d[-2:], 'big') - 12
    b = rs.Buf(d); b.str(); out = []
    while b.p < end:
        op = b.u16()
        if op == 3: b.str()
        elif op < 100 and op not in (21, 38, 39):
            v = b.i32()
            if op == 40: out.append(v)
        else: b.u8()
    return out


def export_endscreen():
    with maps():
        rs.OUT = os.path.join(rs.HERE, 'rs634', 'endscreen')
        for f, d in rs.group(3, 933).items(): rs.save(f'iface/{f}.dat', d)
        todo, seen = list(END_SCRIPTS), set()
        while todo:
            i = todo.pop()
            if i in seen: continue
            seen.add(i); d = rs.unpack(rs.raw(12, i))
            rs.save(f'script/{i}.dat', d); todo += script_calls(d)
        for i in (2857, 2858, 2859): rs.save(f'enum/{i}.dat', rs.group(17, i >> 8)[i & 0xff])
        for i in (1732, 2852, *range(3893, 3903)): rs.save(f'sprite/{i}.dat', rs.unpack(rs.raw(8, i)))
        for i in (8800, 8802, 8806, 9240, 9241, 9243): rs.save(f'synth/{i}.dat', rs.unpack(rs.raw(4, i)))
        print('end screen:', len(seen), 'scripts')


if __name__ == '__main__':
    what, args = sys.argv[1], sys.argv[2:]
    if what == 'textures':
        export_textures()
    elif what == 'squares':
        for theme in args: export_squares(theme)
    elif what == 'shapes':
        for i in map(int, args): print(i, loc_shapes(rs.defn('loc', i)))
    elif what == 'iface':
        for i in map(int, args): export_iface(i)
    elif what in ('script', 'enum'):
        for i in map(int, args):
            rs.save(f'{what}/{i}.dat', rs.unpack(rs.raw(12, i)) if what == 'script' else rs.group(17, i >> 8)[i & 0xff])
    elif what == 'rooms':
        p = os.path.join(rs.REPO, 'server', 'data', 'dungeoneering', 'rooms.json')
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, 'w') as f: f.write('[\n' + ',\n'.join(json.dumps(r) for r in rooms()) + '\n]\n')
    elif what == 'endscreen':
        export_endscreen()
    elif what == 'spellbook':
        with maps():
            rs.OUT = os.path.join(rs.HERE, 'rs634')
            for f, d in rs.group(3, 950).items(): rs.save(f'iface/950/{f}.dat', d)
            for g in (*range(2191, 2198), 500, 501, 811, *range(814, 819), *range(3056, 3060)): rs.export_sprite(g)
    elif what == '634':
        with maps():
            if args[0] == 'iface':
                for i in map(int, args[1:]): export_iface(i)
            else: rs.main(args[0], args[1:])
    else:
        rs.main(what, args)
