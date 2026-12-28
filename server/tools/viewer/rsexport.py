"""Export 530 models and baked animations from a 530 cache for the three.js viewer (../index.html).

usage: rsexport.py <spec.json> <out dir>      (env R530=<cache dir>, default server/data/cache;
                                               env VIEWER_PICTURES=<dir of the source pictures named in "extra">)

spec.json:
{
 "outfits": [ {"name": "dual-rapiers", "label": "Malevolent + dual rapiers",
               "kits": [0,10,18,26,33,36,42],      # identikits (default male); items hide kits as the server does
               "items": [16309,16310,16311,16300,16303],   # objs worn (male models, recolours, opcode 125 offset)
               "models": [],                       # raw model ids added as they are (NPCs: the npc's model list)
               "region": 12613, "planes": [0, 1],  # a map square's floors and scenery (scene.py) standing on
               "centre": [29, 31], "room": true,   # that corner of its tiles, "models" there too, on the first
               "pose": 12020,                      # frame of this seq; "room": no grid
               "turn": 3,                          # optional: "models" turned in quarters from south (3: east)
               "modelScale": 128,                  # optional: "models" resized in the room (128 = 1)
               "recol": {"src": dst},              # extra recolour over everything (NPC recolours)
               "scaleXZ": 128, "scaleY": 128,      # optional: an NPC's resize (opcodes 97, 98; 128 = 1), applied after animating
               "bas": 1,                           # stand/walk/run from this BAS (render anim) ...
               "view": {"dist": 1500, "pitch": 10, "y": 300},   # optional: the camera it opens with (a big NPC)
               "anims": [{"name": "dual swing", "seq": 11360,
                          "spot": {"model": 54045, "seq": 11363, "scale": 128, "height": 0, "recol": {"31871": 8804}}}]
                                                   # (or "scaleX" and "scaleY" in place of "scale", as the spot's own)
             } ],                                  # ... added in front of "anims" as stand, walk, run
 "items": [16300, ...],                            # each alone: its inventory model for a spin and its icon
 "glow": [10192, ...],                             # optional: faces of these colours (530 HSL) draw unlit
 "iconCull": 1,                                     # optional: icons drop back faces, as the client does
 "extra": {"title": "...",                         # optional: copied into the index as is; "src/<name>" pictures
           "sources": {"16300": {"inv": "src/drygore_rapier_inv.png"}},   # are $VIEWER_PICTURES/<name>
           "outfitSources": {"dual-rapiers": ["src/x.png"]}}
}
Writes <out>/data/<outfit>.<anim>.js and <out>/data/item.<id>.js (each calls VIEWER.add(key, payload)),
<out>/data/index.js (VIEWER.index = the outfits, anims and items), the pictures into <out>/src and the page as
<out>/index.html; pack.py makes the three publishable files of it. Payload arrays are gzip + base64:
 mesh: v (Int16 x,y,z per vertex, the client's axes: y down), f (Uint16 a,b,c per face), c (Uint8 r,g,b per face),
       gl (Uint16 faces that glow, when any), al (Uint8 alpha per face, 0 solid, when any is not), f32 (f and gl are Uint32: past 65535), pr (Uint8 priority per face, when
       they differ), tx (Uint16 texture per face, 65535 none) and uv (Float32 u,v per corner), when any face is textured
 anim: frames (Int16, unique frames x vertices x 3), seq (frame index per step), lens (client ticks of 20 ms per step)
Frames are applied as the RT4 client applies them (AnimFrame decode, SoftwareModel.transformBone over the merged
model's labels), so a mis-rigged part shows exactly as in game."""
import sys, os, json, base64, gzip, struct, shutil
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import rsmodel as rm, osrs_cache as oc, bases, anim, obj530, bas as basmod, scene

CFG = os.path.join(HERE, '..', '..', 'data', 'configs', 'item_configs.json')
_ITEMCFG = None
GLOW = set()  # the spec's glow colours
# The 530 textures the viewer draws as images, by the sprite their op graph (archive 9) draws: 40 the fire cape's lava,
# 680 the infernal cape's (server/tools/cache Inferno.kt). A texture not here draws as its face colour, as before.
TEXTURE_ART = {40: 485, 680: 4000}


def texture_scroll(t):
    """A texture's scroll (u, v) a client cycle, as rt4's GlTexture.scrollAnimation moves it: its group's last nine bytes
    hold its speeds (signed, a texel a cycle) at the sixth and seventh; a texture is 128 texels on a side."""
    rm._use(rm.R530_ROOT); g = oc.container(9, t)
    s8 = lambda v: v - 256 if v > 127 else v
    return s8(g[-4]) / 128, s8(g[-3]) / 128
USED = set()  # the textures the exported meshes draw


def itemcfg(oid):
    global _ITEMCFG
    if _ITEMCFG is None:
        _ITEMCFG = {e['id']: e for e in json.load(open(CFG))}
    return _ITEMCFG.get(str(oid), {})


def b64(data, fmt):
    return base64.b64encode(gzip.compress(struct.pack('<%d%s' % (len(data), fmt), *data), 9, mtime=0)).decode()


def s8(v): return v - 256 if v > 127 else v


def worn(oid):
    """an obj's male worn model as the client builds it: m0 (+ m1, m2), recoloured, moved by opcode 125"""
    d = obj530.obj530(oid)
    ms = [rm.load('530', d[k]) for k in ('m0', 'm1', 'm2') if k in d]
    m = rm.merge(*ms)
    rec = dict(d.get('recol', []))
    if rec: m = rm.recolour(m, lambda i, c: rec.get(c, c))
    if 'o125' in d:
        dx, dy, dz = (s8(v) for v in d['o125'])
        m = rm.translate(m, dx, dy, dz)
    return m


SLOT_KITS = {0: [0], 4: [18], 7: [36], 9: [33], 10: [42]}  # equipment slot -> the kits it always hides


def compose(o):
    kits = list(o.get('kits', []))
    parts = []
    for oid in o.get('items', []):
        c = itemcfg(oid)
        slot = int(c.get('equipment_slot', -1))
        hide = list(SLOT_KITS.get(slot, []))
        if slot == 0 and c.get('remove_head') != 'true': hide = []
        if c.get('remove_beard') == 'true': hide.append(10)
        if c.get('remove_sleeves') == 'true': hide.append(26)
        kits = [k for k in kits if k not in hide]
        parts.append(worn(oid))
    body = [rm.load('530', m) for k in kits for m in anim.idk(k)]
    raw = [rm.load('530', mid) for mid in o.get('models', [])]
    if 'pose' in o: raw = [posed(rm.merge(*raw), o['pose'])]
    if 'turn' in o: raw = [scene.quarter(rm.merge(*raw), o['turn'])]
    if 'modelScale' in o: n = o['modelScale'] / 128; raw = [rm.xform(rm.merge(*raw), lambda x, y, z: (x * n, y * n, z * n))]
    if 'region' in o: raw.append(scene.region(o['region'], o.get('planes', [0]), o.get('centre', (32, 32))))
    m = rm.merge(*(body + parts + raw))
    rec = {int(k): v for k, v in o.get('recol', {}).items()}
    if rec: m = rm.recolour(m, lambda i, c: rec.get(c, c))
    keep = [i for i in range(len(m.f)) if m.alpha[i] < 250]
    return m, keep


_TEXAVG = None


def tex_colour(t):
    """a texture's average colour (530 HSL) from the cache's texture table (archive 26), as the cache tool's Textures"""
    global _TEXAVG
    if _TEXAVG is None:
        b = oc.files(26, 0)[0]
        n = (b[0] << 8) | b[1]
        defined = [b[2 + i] == 1 for i in range(n)]
        k = sum(defined); at = 2 + n + 8 * k
        avg = [(b[at + 2 * i] << 8) | b[at + 2 * i + 1] for i in range(k)]
        j = 0; _TEXAVG = {}
        for i in range(n):
            if defined[i]: _TEXAVG[i] = avg[j]; j += 1
    return _TEXAVG.get(t, 127)


def mesh(m, keep):
    v = [int(round(c)) for p in m.v for c in p]
    f = [i for k in keep for i in m.f[k]]
    # an old-format textured face carries no colour (127): it takes its texture's average, as the client draws it plain
    c = [ch for k in keep for ch in rm.hsl_rgb(tex_colour(m.tex[k]) if m.tex[k] >= 0 and m.col[k] == 127 else m.col[k])]
    wide = len(m.v) > 0xFFFF or len(keep) > 0xFFFF  # a room: 32-bit indices
    out = {'nv': len(m.v), 'v': b64(v, 'h'), 'f': b64(f, 'I' if wide else 'H'), 'c': b64(c, 'B'), **({'f32': 1} if wide else {})}
    if len({m.pri[k] for k in keep}) > 1: out['pr'] = b64([m.pri[k] for k in keep], 'B')  # the client paints by priority
    if any(m.alpha[k] for k in keep): out['al'] = b64([m.alpha[k] for k in keep], 'B')  # see-through faces
    gl = [i for i, k in enumerate(keep) if m.col[k] in GLOW]
    if gl: out['gl'] = b64(gl, 'I' if wide else 'H')
    # textured faces: their texture (65535 none) and its (u, v) at each corner, white under the image
    muv = rm.uvs(m)
    tx = [m.tex[k] if muv[k] and m.tex[k] in TEXTURE_ART else 65535 for k in keep]
    if any(t != 65535 for t in tx):
        out['tx'] = b64(tx, 'H')
        out['uv'] = b64([x for k, t in zip(keep, tx) for x in (muv[k] if t != 65535 else (0.0,) * 6)], 'f')
        USED.update(t for t in tx if t != 65535)
    return out


def posed(m, seq):
    """m on seq's first frame, still"""
    d, bid, b = bases.base_of_seq(rm.R530_ROOT, seq)
    types, groups = bases.parse_base(b, True)
    f = d['frames'][0]
    return anim.apply(m, anim.frame(oc.files(0, f >> 16)[f & 0xffff], types), types, groups)


def bake(m, seq):
    d, bid, b = bases.base_of_seq(rm.R530_ROOT, seq)
    types, groups = bases.parse_base(b, True)
    uniq, idx, order = {}, [], []
    for f in d['frames']:
        if f not in uniq:
            data = oc.files(0, f >> 16)[f & 0xffff]
            am = anim.apply(m, anim.frame(data, types), types, groups)
            uniq[f] = len(order); order.append([int(round(c)) for p in am.v for c in p])
        idx.append(uniq[f])
    flat = [c for fr in order for c in fr]
    return {'nframes': len(order), 'frames': b64(flat, 'h'), 'seq': idx, 'lens': d['lens']}


def spot(sp):
    m = rm.load('530', sp['model'])
    rec = {int(k): v for k, v in sp.get('recol', {}).items()}
    if rec: m = rm.recolour(m, lambda i, c: rec.get(c, c))
    keep = [i for i in range(len(m.f)) if m.alpha[i] < 250]
    out = mesh(m, keep); out.pop('al', None)  # a spot is drawn at one alpha, its faces' middle
    out['alpha'] = sum(m.alpha[i] for i in keep) / max(1, len(keep))  # 0 opaque .. 255 clear
    # the client animates the spot's model, then scales it (128 = 1) and lifts it by the graphic's height
    out['scale'] = sp.get('scaleX', sp.get('scale', 128)) / 128; out['scaleY'] = sp.get('scaleY', sp.get('scale', 128)) / 128
    out['height'] = sp.get('height', 0)
    if 'seq' in sp: out['anim'] = bake(m, sp['seq'])
    return out


def write(out, key, payload):
    with open(os.path.join(out, 'data', key + '.js'), 'w') as fh:
        fh.write('VIEWER.add(%s,%s);\n' % (json.dumps(key), json.dumps(payload, separators=(',', ':'))))


def icon_png(oid, path):
    d = obj530.obj530(oid)
    m = rm.load('530', d['model'])
    textured_colours(m)
    icon_img(m, [d.get(k, 0) for k in ('zoom', 'xan', 'yan', 'zan', 'xoff', 'yoff')], dict(d.get('recol', []))).save(path)
    return d


def textured_colours(m):
    """a textured face takes its texture's pixel under the face's middle: the offline icon draws colours only"""
    import colorsys
    muv, art = rm.uvs(m), {}
    for k, t in enumerate(m.tex):
        if t not in TEXTURE_ART or not muv[k]: continue
        w, h, px = art.setdefault(t, rm.sprite('530', TEXTURE_ART[t]))
        u, v = sum(muv[k][0::2]) / 3 % 1, sum(muv[k][1::2]) / 3 % 1
        i = (int(v * h) * w + int(u * w)) * 4
        hh, l, s = colorsys.rgb_to_hls(*(c / 255 for c in px[i:i + 3]))
        m.col[k] = rm.hsl(int(hh * 63), int(s * 7), int(l * 127))


def icon_img(m, view, rec=None):
    """the client's 36 x 32 inventory sprite of model m from (zoom, xan, yan, zan, xoff, yoff), outlined and shadowed"""
    im = rm.icon(m, *view, scale=1, recol=rec or {}).convert('RGBA')
    px = im.load(); W, H = im.size
    for y in range(H):
        for x in range(W):
            if px[x, y][:3] == (62, 53, 41): px[x, y] = (0, 0, 0, 0)
    # the client's outline (1: black round the sprite) and shadow (0x302020 down-right of it)
    solid = [[px[x, y][3] > 0 for x in range(W)] for y in range(H)]
    for y in range(H):
        for x in range(W):
            if not solid[y][x] and any(0 <= x + dx < W and 0 <= y + dy < H and solid[y + dy][x + dx]
                                       for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                px[x, y] = (0, 0, 0, 255)
    edge = [[px[x, y][3] > 0 for x in range(W)] for y in range(H)]
    for y in range(H - 1, 0, -1):
        for x in range(W - 1, 0, -1):
            if not edge[y][x] and edge[y - 1][x - 1]: px[x, y] = (0x30, 0x20, 0x20, 255)
    return im


def main(spec_path, out):
    spec = json.load(open(spec_path))
    GLOW.update(spec.get('glow', []))
    rm.ICONCULL = spec.get('iconCull', rm.ICONCULL)  # 1: icons drop back faces, as the client does
    os.makedirs(os.path.join(out, 'data'), exist_ok=True)
    index = {'outfits': [], 'items': []}
    for o in spec.get('outfits', []):
        m, keep = compose(o)
        anims = list(o.get('anims', []))
        if 'bas' in o:
            b = basmod.bas(o['bas'])
            anims = [{'name': 'stand', 'seq': b['idle']}, {'name': 'walk', 'seq': b['walk']}] + \
                    ([{'name': 'run', 'seq': b[6]}] if 6 in b else []) + anims  # a creature's BAS may name no run
        body = mesh(m, keep)
        if 'scaleXZ' in o or 'scaleY' in o:
            body['scale'] = o.get('scaleXZ', 128) / 128; body['scaleY'] = o.get('scaleY', 128) / 128
        write(out, o['name'], body)
        names = []
        for a in anims:
            p = bake(m, a['seq'])
            if 'spot' in a: p['spot'] = spot(a['spot'])
            p['seqid'] = a['seq']
            write(out, o['name'] + '.' + a['name'].replace(' ', '_'), p)
            names.append(a['name'])
        if not names:  # an npc with no seq (a puzzle statue): its model as it stands, one frame
            write(out, o['name'] + '.still', {'nframes': 1, 'frames': b64([int(round(c)) for p in m.v for c in p], 'h'),
                                              'seq': [0], 'lens': [50], 'seqid': -1})
            names.append('still')
        index['outfits'].append({'name': o['name'], 'label': o.get('label', o['name']), 'anims': names,
                                 'items': o.get('items', []), **{k: o[k] for k in ('view', 'room') if k in o}})
        print(o['name'], len(m.v), 'verts', names, flush=True)
    for oid in spec.get('items', []):
        d = icon_png(oid, os.path.join(out, 'data', f'icon.{oid}.png'))
        m = rm.load('530', d['model'])
        rec = dict(d.get('recol', []))
        if rec: m = rm.recolour(m, lambda i, c: rec.get(c, c))
        keep = [i for i in range(len(m.f)) if m.alpha[i] < 250]
        write(out, f'item.{oid}', mesh(m, keep))
        index['items'].append({'id': oid, 'name': d.get('s2', str(oid)),
                               'icon': {k: d.get(k, 0) for k in ('zoom', 'xan', 'yan', 'zan', 'xoff', 'yoff')}})
    if USED:
        from PIL import Image
        index['textures'] = {}
        for t in sorted(USED):
            du, dv = texture_scroll(t)
            w, h, px = rm.sprite('530', TEXTURE_ART[t])
            Image.frombytes('RGBA', (w, h), px).save(os.path.join(out, 'data', f'tex.{t}.png'))
            index['textures'][t] = {'img': f'data/tex.{t}.png', 'du': du, 'dv': dv}
    for k, v in spec.get('extra', {}).items(): index[k] = v
    pics = [p for k in ('sources', 'outfitSources') for v in spec.get('extra', {}).get(k, {}).values()
            for p in (v.values() if isinstance(v, dict) else [v] if isinstance(v, str) else v)]
    os.makedirs(os.path.join(out, 'src'), exist_ok=True)
    pdir = os.environ.get('VIEWER_PICTURES', '')
    for p in pics:
        f = os.path.join(pdir, p.split('/', 1)[1])
        if os.path.exists(f): shutil.copy(f, os.path.join(out, p))
        else: print('no picture', f)
    shutil.copy(os.path.join(HERE, 'index.html'), os.path.join(out, 'index.html'))
    with open(os.path.join(out, 'data', 'index.js'), 'w') as fh:
        fh.write('VIEWER.index=%s;\n' % json.dumps(index, indent=1))


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
