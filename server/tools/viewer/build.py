"""The viewer's site from the committed sets: build.py <sets dir> <out dir> <commit>

Each sets/<name>.json is exported by rsexport.py into <out>/<name>/ (its pictures from sets/<name>/), in its own process,
so a set whose content is not on this tree yet (an id the cache lacks) is left out and named, and the rest still build.
Then <out>/catalog.json: the commit, each set (built or why not) and every asset in them for the home page's search
(kind: npc, outfit, item, animation, loc, room or effect; the ids it carries: npc, seq, model, obj), the home page
(home.html as index.html), report.js and the review queue (review.json)."""
import json
import os
import re
import shutil
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

HERE = Path(__file__).resolve().parent


def kind(o: dict) -> str:
    """an outfit's kind: the spec's own, else a player's gear (kits or worn objs) or an NPC (models with anims) or a loc"""
    if 'kind' in o: return o['kind']
    if o.get('room'): return 'room'
    if o.get('kits') or o.get('items'): return 'outfit'
    return 'npc' if o.get('anims') or o.get('bas') else 'loc'


def assets(name: str, spec: dict, index: dict) -> list[dict]:
    """the set's searchable assets: each outfit, each of its animations, each item"""
    out, specs = [], {o['name']: o for o in spec.get('outfits', [])}
    for o in index['outfits']:
        s = specs.get(o['name'], {})
        npc = re.findall(r'\d{3,}', o['name'] + ' ' + o['label'])[:1]  # npc9100, n11600, "Nomad (9100)"
        ids = npc + [str(m) for m in s.get('models', [])] + [str(i) for i in o.get('items', [])]
        k = kind(s)
        out.append({'set': name, 'kind': k, 'name': o['label'], 'key': o['name'], 'ids': ids, 'href': f'{name}/#outfit={o["name"]}'})
        seqs = {a['name']: a['seq'] for a in s.get('anims', [])}
        for a in o['anims']:
            if a == 'still': continue
            out.append({'set': name, 'kind': 'animation', 'name': f'{o["label"]}: {a}', 'key': o['name'],
                        'ids': [str(seqs[a])] if a in seqs else [], 'href': f'{name}/#outfit={o["name"]}&anim={a}'})
    for it in index['items']:
        out.append({'set': name, 'kind': 'item', 'name': it['name'], 'key': f'item:{it["id"]}', 'ids': [str(it['id'])],
                    'href': f'{name}/#item={it["id"]}'})
    return out


def export(path: Path, out: Path) -> tuple[Path, subprocess.CompletedProcess]:
    """one set through rsexport.py into <out>/<name>/, its pictures from sets/<name>/"""
    env = {**os.environ, 'VIEWER_PICTURES': str(path.with_suffix(''))}
    return path, subprocess.run([sys.executable, str(HERE / 'rsexport.py'), str(path), str(out / path.stem)], capture_output=True,
                                text=True, env=env)


def main(sets: Path, out: Path, commit: str) -> None:
    out.mkdir(parents=True, exist_ok=True)
    catalog = {'commit': commit, 'sets': [], 'assets': []}
    with ThreadPoolExecutor(4) as pool:  # the sets export side by side
        done = list(pool.map(lambda p: export(p, out), sorted(sets.glob('*.json'))))
    for path, p in done:
        name, spec = path.stem, json.loads(path.read_text())
        title = spec.get('extra', {}).get('title', name)
        if p.returncode != 0:
            why = (p.stderr.strip().splitlines() or ['failed'])[-1]
            print(f'{name}: not built ({why})', flush=True)
            shutil.rmtree(out / name, ignore_errors=True)
            catalog['sets'].append({'name': name, 'title': title, 'built': False, 'why': why})
            continue
        index = json.loads((out / name / 'data' / 'index.js').read_text().split('=', 1)[1].rstrip().rstrip(';'))
        found = assets(name, spec, index)
        catalog['assets'] += found
        catalog['sets'].append({'name': name, 'title': title, 'built': True, 'outfits': len(index['outfits']),
                                'items': len(index['items'])})
        print(f'{name}: {len(found)} assets', flush=True)
    (out / 'catalog.json').write_text(json.dumps(catalog, separators=(',', ':')))
    shutil.copy(HERE / 'home.html', out / 'index.html')
    shutil.copy(HERE / 'report.js', out / 'report.js')
    shutil.copy(HERE / 'review.json', out / 'review.json')


if __name__ == '__main__':
    main(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3])
