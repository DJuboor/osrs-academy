"""The viewer's server: serve.py <site dir> <data dir> <port>

The built site (build.py) as static files, and three endpoints:
  GET  /api/marks    the review marks, {id: {state, time, issue, url}}, kept in <data>/marks.json across rebuilds
  POST /api/marks    {id, state: ok | reported | clear}: the reviewer's mark on a review entry
  POST /api/report   {png (a data URL), comment, state, link, review}: kept as a bug report's zip in
                     <data>/data/reports/<id>.zip (report.json, screen.png, view.json), as the worlds keep theirs
                     (server platform.live.ReportOutbox): `deploy/host/reports.sh viewer` moves them to the bucket, where
                     `just bugs inbox` lists them. A review entry it names is marked reported. Nothing goes to GitHub
                     from here and no key is held."""
import base64
import http.server
import json
import sys
import threading
import time
import zipfile
from pathlib import Path

MAX_BYTES = 12 << 20
LOCK = threading.Lock()


class Handler(http.server.SimpleHTTPRequestHandler):
    site: Path
    data: Path

    def __init__(self, *a, **k):
        super().__init__(*a, directory=str(self.site), **k)

    def answer(self, code: int, obj: object) -> None:
        b = json.dumps(obj).encode()
        self.send_response(code); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(b)))
        self.end_headers(); self.wfile.write(b)

    def end_headers(self) -> None:
        self.send_header('Cache-Control', 'no-cache')  # a rebuild's files are seen at once (each answer revalidated)
        super().end_headers()

    def marks(self) -> dict:
        f = self.data / 'marks.json'
        return json.loads(f.read_text()) if f.exists() else {}

    def mark(self, rid: str, m: dict | None) -> None:
        with LOCK:
            ms = self.marks()
            if m is None: ms.pop(rid, None)
            else: ms[rid] = {**m, 'time': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())}
            tmp = self.data / 'marks.json.tmp'
            tmp.write_text(json.dumps(ms, indent=1)); tmp.replace(self.data / 'marks.json')

    def do_GET(self) -> None:
        if self.path.split('?')[0] == '/api/marks': return self.answer(200, self.marks())
        super().do_GET()

    def do_POST(self) -> None:
        n = int(self.headers.get('Content-Length') or 0)
        if not 0 <= n <= MAX_BYTES: return self.answer(413, {'error': 'too big'})  # a negative length read until the peer hung up
        try: body = json.loads(self.rfile.read(n))
        except ValueError: return self.answer(400, {'error': 'not JSON'})
        if self.path == '/api/marks':
            if body.get('state') not in ('ok', 'reported', 'clear') or not body.get('id'): return self.answer(400, {'error': 'id and state'})
            self.mark(str(body['id']), None if body['state'] == 'clear' else {'state': body['state']})
            return self.answer(200, {'ok': True})
        if self.path == '/api/report':
            try: return self.answer(200, self.report(body))
            except (KeyError, ValueError, OSError) as e:
                self.log_message('report not kept: %s', e)
                return self.answer(500, {'error': type(e).__name__})
        self.answer(404, {'error': 'no such endpoint'})

    def report(self, r: dict) -> dict:
        commit = json.loads((self.site / 'catalog.json').read_text())['commit']
        rid = time.strftime('%Y%m%d-%H%M%S', time.gmtime()) + '-viewer'
        png = base64.b64decode(r['png'].split(',', 1)[1])
        view = {'id': rid, 'build': commit, 'comment': r.get('comment', ''), 'state': r['state'], 'link': r['link'], 'review': r.get('review')}
        s = r['state']
        text = r.get('comment', '').strip() or f'Viewer: {s["setTitle"]} / {s["label"]}'
        report = {'id': rid, 'player': 'viewer', 'kind': 'bug', 'text': text, 'source': 'viewer', 'developer': True,
                  'time': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()), 'world': {'world_id': 'viewer', 'build': commit},
                  'link': r['link'], 'files': ['report.json', 'screen.png', 'view.json']}
        out = self.data / 'data' / 'reports'
        out.mkdir(parents=True, exist_ok=True)
        part = out / f'.{rid}.zip.part'
        with zipfile.ZipFile(part, 'w') as z:
            z.writestr('report.json', json.dumps(report))
            z.writestr('screen.png', png)
            z.writestr('view.json', json.dumps(view, indent=1))
        part.replace(out / f'{rid}.zip')
        self.log_message('report %s kept', rid)
        if r.get('review'): self.mark(str(r['review']), {'state': 'reported', 'report': rid})
        return {'id': rid}


def main(site: str, data: str, port: str) -> None:
    Handler.site, Handler.data = Path(site), Path(data)
    Handler.data.mkdir(parents=True, exist_ok=True)
    http.server.ThreadingHTTPServer(('0.0.0.0', int(port)), Handler).serve_forever()


if __name__ == '__main__':
    main(*sys.argv[1:4])
