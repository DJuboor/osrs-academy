#!/usr/bin/env python3
"""Redirects from 2009 titles to the titles the snapshot stores those pages under (wiki/data/moves-2009.json).

The snapshot keeps each page under its current title, but 2009 articles link to the title it had then. This reads
runescape.wiki's move log, follows each title the snapshot links to (and does not have) through its moves after the
snapshot date, and keeps the ones that end on a page the snapshot has, as long as each move is of the same page (a title
another page took over after 2009 does not count). A title with no such moves that was moved away before the date was, in
2009, the redirect that move left: it goes where its target went. Same client as snapshot.py: its User-Agent, at most 2
requests per second, maxlag and backoff.

    uv run tools/moves.py [--snapshot data/snapshot-2009-02-01.jsonl.gz] [--out data/moves-2009.json]
"""

from __future__ import annotations

import argparse
import bisect
import json
import logging
import re
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "site"))  # build.py, render.py
from build import load_snapshot  # noqa: E402
from render import norm  # noqa: E402
from snapshot import NAMESPACES, Client  # noqa: E402

log = logging.getLogger("moves")
HERE = Path(__file__).resolve().parent
DATA = HERE.parent / "data"
LINK_RE = re.compile(r"\[\[\s*:?\s*([^\]|#\n{}]+)")
MAX_HOPS = 20


def move_log(client: Client) -> dict[str, list[tuple[str, str, int]]]:
    """old title -> [(timestamp, new title, page id)] sorted by time, for every move in NAMESPACES."""
    moves: dict[str, list[tuple[str, str, int]]] = defaultdict(list)
    for ns in NAMESPACES:
        cont: dict = {}
        while True:
            data = client.get(action="query", list="logevents", letype="move", lenamespace=ns, ledir="newer", lelimit="max", leprop="title|timestamp|details|ids", **cont)
            for e in data["query"]["logevents"]:
                target = (e.get("params") or {}).get("target_title")
                if target and "title" in e:
                    moves[norm(e["title"])].append((e["timestamp"], norm(target), e.get("logpage", 0)))
            cont = data.get("continue") or {}
            if not cont:
                break
        log.info("move log ns%d: %d titles moved so far", ns, len(moves))
    for v in moves.values():
        v.sort()
    return moves


def follow(title: str, since: str, moves: dict[str, list[tuple[str, str, int]]], into: dict[str, list[str]],
           have: dict[str, int]) -> str | None:
    """The last title in title's chain of moves after since that the snapshot has, or None. A hop counts only if it moves
    the same page: the log's page id where it has one (old entries have 0), and no other page moved onto the title first."""
    t, ts, page, found = title, since, 0, None
    for _ in range(MAX_HOPS):
        later = moves.get(t, [])
        i = bisect.bisect_right(later, ts, key=lambda m: m[0])
        if i == len(later):
            break
        out_ts, dest, pid = later[i]
        if (page and pid and pid != page) or any(ts < m < out_ts for m in into.get(t, [])):
            break
        ts, t, page = out_ts, dest, pid or page
        if t in have and (not page or have[t] == page):
            found = t
    return found


def resolve(title: str, since: str, moves: dict[str, list[tuple[str, str, int]]], into: dict[str, list[str]],
            have: dict[str, int]) -> str | None:
    """Where the page title named on the snapshot date is in the snapshot: its own later moves, else the target of the
    redirect an earlier move left there (if no page was moved onto the title in between)."""
    found = follow(title, since, moves, into, have)
    earlier = [m for m in moves.get(title, []) if m[0] <= since]
    if found or not earlier or any(earlier[-1][0] < m <= since for m in into.get(title, [])):
        return found
    target = earlier[-1][1]
    return target if target in have else follow(target, since, moves, into, have)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--snapshot", type=Path, default=DATA / "snapshot-2009-02-01.jsonl.gz")
    ap.add_argument("--out", type=Path, default=DATA / "moves-2009.json")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stderr)
    meta, snap = load_snapshot(args.snapshot)
    have = {norm(t): r["pageid"] for t, r in snap.items()}
    linked = {norm(m.group(1)) for r in snap.values() for m in LINK_RE.finditer(r["text"])} - have.keys()
    client = Client()
    moves = move_log(client)
    into: dict[str, list[str]] = defaultdict(list)  # title -> times a page was moved onto it
    for v in moves.values():
        for ts, dest, _ in v:
            into[dest].append(ts)
    out = {t: dest for t in sorted(linked) if (dest := resolve(t, meta["snapshot_date"], moves, into, have))}
    args.out.write_text(json.dumps(out, indent=0, ensure_ascii=False, sort_keys=True) + "\n")
    log.info("%d linked titles missing from the snapshot, %d found through moves, %d requests -> %s",
             len(linked), len(out), client.requests, args.out)


if __name__ == "__main__":
    main()
