"""pack.py <exported dir> <out dir>: an export (rsexport.py) as three files (index.html, bundle.js, img.js) to publish."""
import sys, pathlib, base64, json
src, out = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
for f in out.iterdir():
    if f.is_file(): f.unlink()
data = sorted((src / 'data').glob('*.js'), key=lambda p: (p.name != 'index.js', p.name))
(out / 'bundle.js').write_text('\n'.join(p.read_text() for p in data))
img = {}
for d in ('data', 'src'):
    for p in sorted((src / d).glob('*.png')):
        img[f'{d}/{p.name}'] = 'data:image/png;base64,' + base64.b64encode(p.read_bytes()).decode()
(out / 'img.js').write_text('VIEWER.img=' + json.dumps(img) + ';\n'
    'for(const m of [VIEWER.index.sources||{},VIEWER.index.outfitSources||{}])for(const k in m){const v=m[k];'
    'if(typeof v==="string")m[k]=VIEWER.img[v]||v;else for(const j in v)v[j]=VIEWER.img[v[j]]||v[j];}\n')
h = (src / 'index.html').read_text()
a = '<script src="data/index.js"></script>'
assert a in h
h = h.replace(a, '<script src="bundle.js"></script>\n<script src="img.js"></script>')
b = '<img src="data/icon.${it.id}.png" alt="">'
assert b in h
h = h.replace(b, '<img src="${VIEWER.img[\'data/icon.\' + it.id + \'.png\'] || \'\'}" alt="">')
(out / 'index.html').write_text(h)
print({p.name: p.stat().st_size // 1024 for p in out.iterdir()})
