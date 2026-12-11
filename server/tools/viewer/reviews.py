"""The viewer's review queue (review.json) and the reviewer's marks on it (the service's /api/marks).

    reviews.py list <service url>            each entry with its mark: looks right, reported (the issue) or open
    reviews.py add <set>[/<asset>] <why> [anim]   put a whole set, or one asset of it (an outfit's name, or item:<id>),
                                             up for review at this commit; the next build of the service shows it
"""
import difflib
import json
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

QUEUE = Path(__file__).resolve().parent / 'review.json'


def main(cmd: str, *args: str) -> None:
    queue = json.loads(QUEUE.read_text())
    if cmd == 'list':
        try:
            marks = json.load(urllib.request.urlopen(args[0].rstrip('/') + '/api/marks', timeout=10))
        except urllib.error.URLError as e:
            raise SystemExit(f'reviews: no viewer answers at {args[0]} ({e.reason}): config.yaml\'s viewer runs with just up services')
        for e in queue:
            m = marks.get(e['id'], {})
            state = {'ok': 'looks right', 'reported': f'reported #{m.get("issue", "?")}'}.get(m.get('state'), 'open')
            what = e['set'] + ('/' + e['asset'] if e.get('asset') else '') + (': ' + e['anim'] if e.get('anim') else '')
            print(f'{state:<16} {e["id"]:<28} {what}  ({e.get("commit", "")})  {m.get("time", "")}')
        print(f'{sum(1 for e in queue if e["id"] not in marks)} open of {len(queue)}')
    elif cmd == 'add':
        what, why = args[0], args[1]
        s, _, asset = what.partition('/')
        sets = sorted(p.stem for p in (QUEUE.parent / 'sets').iterdir())
        if s not in sets:
            near = difflib.get_close_matches(s, sets, 1, 0.5)
            raise SystemExit(f'review: no set {s!r} in sets/{f" (did you mean {near[0]}?)" if near else ""}')
        commit = subprocess.run(['git', 'rev-parse', '--short', 'HEAD'], capture_output=True, text=True, check=True).stdout.strip()
        e = {'id': f'{s}-{asset.replace(":", "-") or "set"}-{commit}', 'set': s, **({'asset': asset} if asset else {}),
             **({'anim': args[2]} if len(args) > 2 else {}), 'why': why, 'commit': commit}
        QUEUE.write_text(json.dumps(queue + [e], indent=1) + '\n')
        print('added', e['id'])
    else:
        raise SystemExit(__doc__)


if __name__ == '__main__':
    main(*sys.argv[1:])
