#!/usr/bin/env python3
"""Resumable fetch of the 2009scape community wiki (DokuWiki) as raw page source, packed for build.py.

1. index: every page id, from the wiki's index (doku.php?do=index&idx=<namespace>, each namespace in turn).
2. content: each page's raw DokuWiki source (doku.php?id=<id>&do=export_raw), one file per page.

Both are checkpointed in --out (index.json, pages/), so a rerun resumes. At most one request a second, with backoff on
429/5xx/network errors; a 401/403 (the site refusing us, a Cloudflare challenge included) stops the run instead of
working around it. Content is CC BY-SA 4.0 (the wiki's footer); each record keeps its source URL and fetch time.

    uv run dokuwiki.py --out ~/2009scape-wiki
    uv run tools/dokuwiki.py --out ~/2009scape-wiki --pack data/2009scape-wiki.jsonl.gz
    uv run tools/dokuwiki.py --from-dir <dokuwiki>/data/pages --pack data/2009scape-wiki.jsonl.gz   # a dump from the wiki's admins

The pack is one gzipped JSON-lines file: {"meta": {...}} first, then {id, title, text, fetched, source_url} per page.
"""

from __future__ import annotations

import argparse
import gzip
import html
import json
import logging
import re
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

BASE = "https://cdn.2009scape.org/wiki/doku.php"
USER_AGENT = "osrs-academy-2009scape-wiki-import/1.0 (self-hosted lab; non-commercial)"
LICENSE = "CC BY-SA 4.0"
LICENSE_URL = "https://creativecommons.org/licenses/by-sa/4.0/"
MIN_INTERVAL = 1.0  # seconds between request starts
MAX_RETRIES = 6

log = logging.getLogger("dokuwiki")


class WikiUnavailable(RuntimeError):
    """The wiki refused us or kept failing; the run stops."""


class Client:
    def __init__(self) -> None:
        self.last = 0.0

    def get(self, params: dict[str, str]) -> str:
        url = BASE + "?" + urllib.parse.urlencode(params)
        for attempt in range(MAX_RETRIES):
            wait = MIN_INTERVAL - (time.monotonic() - self.last)
            if wait > 0:
                time.sleep(wait)
            self.last = time.monotonic()
            try:
                req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept-Encoding": "gzip"})
                with urllib.request.urlopen(req, timeout=60) as resp:
                    body = resp.read()
                    if resp.headers.get("Content-Encoding") == "gzip":
                        body = gzip.decompress(body)
                text = body.decode("utf-8", errors="replace")
                if "<title>Just a moment...</title>" in text[:2000]:
                    raise WikiUnavailable(f"a Cloudflare challenge answered {url}; stopping")
                return text
            except urllib.error.HTTPError as e:
                if e.code in (401, 403):
                    raise WikiUnavailable(f"HTTP {e.code} on {url}: the wiki refused the request; stopping") from e
                if e.code != 429 and e.code < 500:
                    raise
                reason = f"HTTP {e.code}"
            except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
                reason = f"network: {e}"
            delay = min(2.0 ** (attempt + 1), 120.0)
            log.warning("%s; retry %d/%d in %.0fs", reason, attempt + 1, MAX_RETRIES, delay)
            time.sleep(delay)
        raise WikiUnavailable(f"{MAX_RETRIES} consecutive failures on {url}; stopping")


def index_links(page: str) -> tuple[set[str], set[str]]:
    """(page ids, namespaces) an index page links to."""
    ids, spaces = set(), set()
    for a in re.findall(r"<a\s[^>]*>", page):
        href = html.unescape(re.search(r'href="([^"]*)"', a).group(1)) if 'href="' in a else ""
        q = urllib.parse.parse_qs(urllib.parse.urlparse(href).query)
        if "idx" in q:
            spaces.add(q["idx"][0])
        elif "wikilink1" in a and "id" in q:
            ids.add(q["id"][0])
    return ids, spaces


def source_url(pid: str) -> str:
    return BASE + "?id=" + urllib.parse.quote(pid, safe=":")


def title_of(pid: str, text: str) -> str:
    m = re.search(r"^\s*={2,6}\s*(.+?)\s*={2,6}\s*$", text, re.M)
    return m.group(1) if m else pid.split(":")[-1].replace("_", " ").capitalize()


def fetch(out: Path) -> None:
    client = Client()
    (out / "pages").mkdir(parents=True, exist_ok=True)
    state_path = out / "index.json"
    state = json.loads(state_path.read_text()) if state_path.exists() else {"ids": [], "todo": [""], "seen": []}
    ids, todo, seen = set(state["ids"]), list(state["todo"]), set(state["seen"])
    while todo:
        ns = todo.pop()
        found, spaces = index_links(client.get({"id": "start", "do": "index", "idx": ns} if ns else {"do": "index"}))
        seen.add(ns)
        ids |= found
        todo += sorted(s for s in spaces if s not in seen and s not in todo)
        state_path.write_text(json.dumps({"ids": sorted(ids), "todo": todo, "seen": sorted(seen)}))
    log.info("%d pages in the index", len(ids))
    for i, pid in enumerate(sorted(ids)):
        dest = out / "pages" / (urllib.parse.quote(pid, safe="") + ".json")
        if dest.exists():
            continue
        text = client.get({"id": pid, "do": "export_raw"})
        record = {"id": pid, "title": title_of(pid, text), "text": text,
                  "fetched": datetime.now(timezone.utc).isoformat(timespec="seconds"), "source_url": source_url(pid)}
        dest.write_text(json.dumps(record, ensure_ascii=False))
        if i % 25 == 0:
            log.info("%d/%d %s", i, len(ids), pid)


def from_dir(root: Path) -> list[dict]:
    """A DokuWiki data/pages tree (quest_guides/dragon_slayer.txt is quest_guides:dragon_slayer) as records."""
    out = []
    for p in sorted(root.rglob("*.txt")):
        pid = ":".join(p.relative_to(root).with_suffix("").parts)
        text = p.read_text(encoding="utf-8")
        out.append({"id": pid, "title": title_of(pid, text), "text": text, "source_url": source_url(pid),
                    "fetched": datetime.fromtimestamp(p.stat().st_mtime, timezone.utc).isoformat(timespec="seconds")})
    return out


def pack(records: list[dict], dest: Path, how: str) -> None:
    meta = {"source": "2009scape community wiki", "base": BASE, "license": LICENSE, "license_url": LICENSE_URL,
            "fetched": max((r["fetched"] for r in records), default=""), "pages": len(records), "how": how}
    with gzip.open(dest, "wt", encoding="utf-8") as f:
        f.write(json.dumps({"meta": meta}) + "\n")
        for r in sorted(records, key=lambda r: r["id"]):
            f.write(json.dumps(r, ensure_ascii=False) + "\n")
    log.info("%d pages -> %s", len(records), dest)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--out", type=Path, help="the fetch's working directory (resumable)")
    ap.add_argument("--from-dir", type=Path, help="pack a DokuWiki data/pages tree instead of fetching")
    ap.add_argument("--pack", type=Path, help="write the pages as one .jsonl.gz file")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    if args.from_dir:
        pack(from_dir(args.from_dir.expanduser()), args.pack, f"data/pages dump ({args.from_dir.name})")
        return
    out = args.out.expanduser()
    if args.pack:
        pack([json.loads(p.read_text()) for p in sorted((out / "pages").glob("*.json"))], args.pack, "export_raw fetch")
        return
    try:
        fetch(out)
    except WikiUnavailable as e:
        raise SystemExit(f"dokuwiki: {e}") from e


if __name__ == "__main__":
    main()
