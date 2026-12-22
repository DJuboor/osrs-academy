"""The Bench's fights kept for the website: a fixtures world's Bench confirmation runs (rs_rl.confirm) exported to the
folder the site serves them from (web/serve.py's bench-replays: index.json, the Bench list's items, and <id>.json.gz a
replay). The players' worlds record none (league_bench is a fixtures world's), so the map's Bench list is this folder.

    python -m rs_rl.benchkept --url http://localhost:7797 --board league.json --out DIR

Only the board's Bench rows' runs are taken (a run's bot is its row's name after its lab, "gpt-6.2-sol@max": rs_rl.confirm
--name takes no slash), as the world lists them:
each row's latest of a task. A replay already in the folder is not asked for again; one no longer listed is removed.
"""
from __future__ import annotations

import argparse
import gzip
import json
import pathlib
import urllib.request
from typing import Callable


TICK_MS = 600  # the game's tick, which the page plays at: the recording world's own is faster, and shots timed by it chase the dead


def fetch(url: str) -> bytes:
    with urllib.request.urlopen(urllib.request.Request(url, headers={"Accept-Encoding": "gzip"}), timeout=120) as r:
        return r.read()


def export(url: str, rows: set[str], out: pathlib.Path, get: Callable[[str], bytes] = fetch) -> list[dict]:
    """The world at [url]'s Bench runs of [rows] into [out]; returns the items kept."""
    unzip = lambda b: gzip.decompress(b) if b[:2] == b"\x1f\x8b" else b  # noqa: E731
    items = [i for i in json.loads(unzip(get(f"{url}/api/league/replays?view=bench")))["items"] if i.get("a") in rows]
    out.mkdir(parents=True, exist_ok=True)
    for i in items:
        f = out / f"{i['id']}.json.gz"
        if not f.is_file():
            body = json.loads(unzip(get(f"{url}/api/league/replay?id={i['id']}")))
            f.write_bytes(gzip.compress(json.dumps(body | {"tickMs": TICK_MS}, separators=(",", ":")).encode()))
    for f in out.glob("*.json.gz"):
        if f.name.removesuffix(".json.gz") not in {i["id"] for i in items}:
            f.unlink()
    (out / "index.json").write_text(json.dumps(items, separators=(",", ":")) + "\n")
    return items


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--url", default="http://localhost:7797", help="the fixtures world's agent HTTP (the dev world's)")
    ap.add_argument("--board", type=pathlib.Path, required=True, help="the board the site shows (league.json)")
    ap.add_argument("--out", type=pathlib.Path, required=True)
    a = ap.parse_args()
    rows = {r["name"].split("/")[-1] for r in json.loads(a.board.read_text())["rows"] if r.get("kind") == "bench"}
    items = export(a.url, rows, a.out)
    print(f"{len(items)} fights of {len({i['a'] for i in items})} rows in {a.out}")


if __name__ == "__main__":
    main()
