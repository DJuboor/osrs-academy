#!/usr/bin/env python3
"""The RuneScape Wiki's Grand Exchange prices as they stood at a date: every Exchange: page's revision at or before
the date, reduced to item id, name, price and the date the price was recorded.

The 2009 wiki kept each tradeable item's guide price on its own Exchange:<item> page (an {{ExchangeItem}} template
with ItemId and Price); the snapshot (snapshot.py) holds main articles only. One request per page at most once a
second, resumable from --out/progress.json.

    uv run exchange.py --out ~/wiki-2009-exchange                       # fetch
    uv run tools/exchange.py --out ~/wiki-2009-exchange --pack data/ge-prices-2009.json   # write the prices file
"""

from __future__ import annotations

import argparse
import json
import logging
import re
import urllib.parse
from pathlib import Path

from snapshot import Client  # the snapshot's polite client: rate limited, maxlag-aware, backoff

log = logging.getLogger("exchange")
NS_EXCHANGE = 112


def field(text: str, name: str) -> str | None:
    m = re.search(rf"\|\s*{name}\s*=\s*([^\n|}}]*)", text)
    return m.group(1).strip() if m else None


def record(title: str, rev: dict) -> dict | None:
    """One price from an Exchange page's revision, or None if it holds no numeric item id and price."""
    main = rev.get("slots", {}).get("main", {})
    text = main.get("content") or main.get("*") or rev.get("*") or ""
    item_id, price = field(text, "ItemId"), field(text, "Price")
    if not (item_id and item_id.isdigit() and price and re.fullmatch(r"[\d,]+", price)):
        return None
    return {"id": int(item_id), "name": field(text, "Item") or title.split(":", 1)[1], "price": int(price.replace(",", "")),
            "recorded": field(text, "Date"), "revid": rev.get("revid"), "timestamp": rev.get("timestamp"),
            "source_url": "https://runescape.wiki/w/" + urllib.parse.quote(title.replace(" ", "_")) + f"?oldid={rev.get('revid')}"}


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--date", default="2009-02-01T00:00:00Z")
    ap.add_argument("--out", type=Path, default=Path("~/wiki-2009-exchange"))
    ap.add_argument("--pack", type=Path, help="write the prices file from --out and stop")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    out = args.out.expanduser()
    out.mkdir(parents=True, exist_ok=True)
    prog_file = out / "progress.json"
    prog = json.loads(prog_file.read_text()) if prog_file.exists() else {"titles": None, "done": {}}
    if args.pack:
        items = sorted((r for r in prog["done"].values() if r), key=lambda r: r["id"])
        args.pack.write_text(json.dumps({
            "source": f"RuneScape Wiki Exchange: pages as they stood at {args.date} (runescape.wiki, CC BY-NC-SA 3.0): "
                      "each item's Grand Exchange guide price, with the date the wiki recorded it. id is the item id, "
                      "the same id this engine uses.", "date": args.date, "items": items}, indent=0))
        log.info("%d prices -> %s", len(items), args.pack)
        return
    api = Client()
    if prog["titles"] is None:
        titles, cont = [], {}
        while True:
            d = api.get(action="query", list="allpages", apnamespace=NS_EXCHANGE, aplimit="max", **cont)
            titles += [p["title"] for p in d["query"]["allpages"]]
            if "continue" not in d:
                break
            cont = d["continue"]
        prog["titles"] = titles
        prog_file.write_text(json.dumps(prog))
        log.info("%d Exchange pages", len(titles))
    for i, t in enumerate(prog["titles"]):
        if t in prog["done"]:
            continue
        d = api.get(action="query", prop="revisions", titles=t, rvstart=args.date, rvdir="older", rvlimit=1,
                    rvprop="ids|timestamp|content", rvslots="main")
        pages = d["query"]["pages"]
        page = pages[0] if isinstance(pages, list) else next(iter(pages.values()))
        revs = page.get("revisions") or []
        prog["done"][t] = record(t, revs[0]) if revs else None
        if i % 50 == 0:
            prog_file.write_text(json.dumps(prog))
            log.info("%d/%d", i, len(prog["titles"]))
    prog_file.write_text(json.dumps(prog))
    log.info("done: %d with a 2009 price", sum(1 for r in prog["done"].values() if r))


if __name__ == "__main__":
    main()
