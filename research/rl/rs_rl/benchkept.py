"""The Bench's fights kept for the website: a fixtures world's Bench confirmation runs (rs_rl.confirm) exported to the
folder the site serves them from (web/serve.py's bench-replays: index.json, the Bench list's items, and <id>.json.gz a
replay). The players' worlds record none (league_bench is a fixtures world's), so the map's Bench list is this folder.

    python -m rs_rl.benchkept --url http://localhost:7797 --board league.json --out DIR
    python -m rs_rl.benchkept --baseline zuk jad --out DIR      the baseline's own recordings of these tasks instead

`just bench export` runs both. Only the runs of the board's Bench rows and of our newest release on it are taken (a run's
bot is its row's name after its lab, "gpt-6.2-sol@max": rs_rl.confirm --name takes no slash), as the world lists them:
each row's latest of a task. A replay already in the folder is not asked for again; one no longer listed is removed.
"""
from __future__ import annotations

import argparse
import gzip
import json
import pathlib
import time
import urllib.error
import urllib.request
from typing import Callable, Container


TICK_MS = 600  # the game's tick, which the page plays at: the recording world's own is faster, and shots timed by it chase the dead


def fetch(url: str) -> bytes:
    """[url]'s body; a world that answers "too many requests" is asked again for a minute and a half."""
    for left in reversed(range(30)):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"Accept-Encoding": "gzip"}), timeout=120) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code != 429 or not left:
                raise
            time.sleep(3)
    raise AssertionError


def export(url: str, rows: set[str], out: pathlib.Path, get: Callable[[str], bytes] = fetch,
           tasks: Container[str] | None = None) -> list[dict]:
    """The world at [url]'s latest Bench run of each of [rows] on each task (of [tasks]) into [out]; returns the items kept."""
    unzip = lambda b: gzip.decompress(b) if b[:2] == b"\x1f\x8b" else b  # noqa: E731
    items = [i for i in json.loads(unzip(get(f"{url}/api/league/replays?view=bench")))["items"]
             if i.get("a") in rows and (tasks is None or i["arena"] in tasks)]
    latest = {(i["a"], i["arena"]): i["id"] for i in sorted(items, key=lambda i: i["at"])}
    items = [i for i in items if i["id"] == latest[i["a"], i["arena"]]]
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


def shown(board: dict) -> set[str]:
    """The rows of [board] whose fights are kept: every Bench row, and the newest of our released checkpoints (the one /bench shows)."""
    released = [r for r in board["rows"] if r.get("kind") == "reference" and r.get("version")]
    newest = sorted(released, key=lambda r: [int(x) for x in r["version"].split(".")])[-1:]
    return {r["name"].split("/")[-1] for r in [r for r in board["rows"] if r.get("kind") == "bench"] + newest}


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--url", default="http://localhost:7797", help="the fixtures world's agent HTTP (the dev world's)")
    of = ap.add_mutually_exclusive_group(required=True)
    of.add_argument("--board", type=pathlib.Path, help="the board the site shows (league.json)")
    of.add_argument("--baseline", nargs="+", metavar="TASK", help="the baseline against itself on these tasks")
    ap.add_argument("--out", type=pathlib.Path, required=True)
    a = ap.parse_args()
    # the baseline's side a: "baseline-blue" where it meets itself, "baseline" where it plays alone
    rows = {"baseline", "baseline-blue"} if a.baseline else shown(json.loads(a.board.read_text()))
    items = export(a.url, rows, a.out, tasks=a.baseline)
    print(f"{len(items)} fights of {len({i['a'] for i in items})} rows in {a.out}")


if __name__ == "__main__":
    main()
