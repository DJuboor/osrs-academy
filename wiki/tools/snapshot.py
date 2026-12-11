#!/usr/bin/env python3
"""Resumable snapshot of the RuneScape Wiki as it stood at a given date.

Three phases, each checkpointed in progress.json so a rerun resumes where it stopped:

1. allpages: every current title in the main and Update namespaces.
2. allrevisions: every revision in those namespaces up to the snapshot date, keeping the
   latest per page. This is the same revision `rvstart=<date>&rvdir=older&rvlimit=1` returns
   per title, at 500 revisions per request instead of one request per title.
3. content: wikitext of those revisions, fetched by revid in batches of up to 50.

Pages with no revision at or before the date are listed in skipped.txt. Content is
CC BY-NC-SA 3.0; index.jsonl keeps per-page attribution (title, revid, timestamp, source URL).

Usage: python3 wiki/tools/snapshot.py --date 2009-02-01 --out ~/wiki-2009 [--limit N]
       python3 wiki/tools/snapshot.py --out ~/wiki-2009 --pack wiki/data/snapshot-2009-02-01.jsonl.gz

--out is the fetch's working directory (resumable). --pack writes it as one gzipped JSON-lines file: meta.json's
content on the first line, then one line per page (the index.jsonl record plus its wikitext as "text"). The
2009-02-01 snapshot (22,227 pages) is committed packed, under Git LFS; the knowledge store and the hosted wiki read
that file.
"""

from __future__ import annotations

import argparse
import gzip
import json
import logging
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

API = "https://runescape.wiki/api.php"
SITE = "https://runescape.wiki"
USER_AGENT = "osrs-academy-2009-wiki-snapshot/1.0 (self-hosted lab; non-commercial)"
NAMESPACES = (0, 100)  # main, Update
MIN_INTERVAL = 0.5  # seconds between request starts: at most 2 requests per second
MAX_RETRIES = 8  # consecutive failures before giving up on the wiki
BATCH_REVIDS = 50
BATCH_BYTES = 4_000_000  # keep content responses well under MediaWiki's 8 MiB result cap
CHECKPOINT_EVERY = 25  # requests between progress.json writes during enumeration
REDIRECT_RE = re.compile(r"^\s*#redirect\s*:?\s*\[\[([^\]|#]+)", re.IGNORECASE)

log = logging.getLogger("snapshot")


class WikiUnavailable(RuntimeError):
    """The wiki blocked us or kept failing; the run stops instead of working around it."""


class Client:
    """Sequential MediaWiki API client: rate limited, maxlag-aware, with backoff."""

    def __init__(self) -> None:
        self.last = 0.0
        self.requests = 0

    def get(self, **params: Any) -> dict[str, Any]:
        """GET api.php with params; retries 429/5xx/maxlag with exponential backoff."""
        params = {"format": "json", "formatversion": "2", "maxlag": "5", **params}
        url = API + "?" + urllib.parse.urlencode(params)
        for attempt in range(MAX_RETRIES):
            wait = MIN_INTERVAL - (time.monotonic() - self.last)
            if wait > 0:
                time.sleep(wait)
            self.last = time.monotonic()
            self.requests += 1
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept-Encoding": "gzip"})
            retry_after: str | None = None
            try:
                with urllib.request.urlopen(req, timeout=120) as resp:
                    body = resp.read()
                    if resp.headers.get("Content-Encoding") == "gzip":
                        body = gzip.decompress(body)
                    retry_after = resp.headers.get("Retry-After")
                data = json.loads(body)
                err = data.get("error")
                if not err:
                    return data
                if err.get("code") != "maxlag":
                    raise RuntimeError(f"API error {err.get('code')}: {err.get('info')} ({url})")
                reason = f"maxlag ({err.get('info')})"
            except urllib.error.HTTPError as e:
                if e.code in (401, 403):
                    raise WikiUnavailable(f"HTTP {e.code}: the wiki refused the request; stopping") from e
                if e.code != 429 and e.code < 500:
                    raise
                retry_after = e.headers.get("Retry-After")
                reason = f"HTTP {e.code}"
            except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
                reason = f"network: {e}"
            delay = min(2.0 ** (attempt + 1), 300.0)
            if retry_after and retry_after.isdigit():
                delay = max(delay, float(retry_after))
            log.warning("%s; retry %d/%d in %.0fs", reason, attempt + 1, MAX_RETRIES, delay)
            time.sleep(delay)
        raise WikiUnavailable(f"{MAX_RETRIES} consecutive failures on {url}; stopping")


def safe_name(title: str) -> str:
    """Filesystem-safe, reversible file stem for a title (spaces become underscores)."""
    return urllib.parse.quote(title.replace(" ", "_"), safe="()',!-_.~")


def write_atomic(path: Path, text: str) -> None:
    """Write text to path via a temp file and rename, so a crash never leaves half a file."""
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_text(text, encoding="utf-8")
    tmp.replace(path)


class Snapshot:
    """Snapshot state on disk: progress.json (enumeration) and index.jsonl (stored pages)."""

    def __init__(self, out: Path, date: str) -> None:
        self.out = out
        self.date = date
        self.pages_dir = out / "pages"
        self.pages_dir.mkdir(parents=True, exist_ok=True)
        self.progress_path = out / "progress.json"
        self.index_path = out / "index.jsonl"
        self.client = Client()
        if self.progress_path.exists():
            self.progress = json.loads(self.progress_path.read_text())
            if self.progress["snapshot_date"] != date:
                sys.exit(f"{out} holds a snapshot for {self.progress['snapshot_date']}, not {date}; use another --out")
        else:
            self.progress = {
                "snapshot_date": date,
                "allpages": {str(ns): {"continue": None, "done": False} for ns in NAMESPACES},
                "allrevisions": {"continue": None, "done": False},
                "pages": {},  # pageid -> [ns, title], every current page
                "latest": {},  # pageid -> [revid, timestamp, size, title], latest revision <= date
            }
        self.stored: set[str] = set()
        if self.index_path.exists():
            for line in self.index_path.read_text(encoding="utf-8").splitlines():
                try:
                    self.stored.add(str(json.loads(line)["pageid"]))
                except (ValueError, KeyError):
                    log.warning("ignoring malformed index line: %.80s", line)

    def save_progress(self) -> None:
        """Checkpoint enumeration state."""
        write_atomic(self.progress_path, json.dumps(self.progress, ensure_ascii=False))

    def write_meta(self, started: str) -> None:
        """Record the snapshot date, this run's start time, and (once) the API's siteinfo."""
        path = self.out / "meta.json"
        meta = json.loads(path.read_text()) if path.exists() else {}
        if "siteinfo" not in meta:
            meta = {
                "snapshot_date": self.date,
                "source": SITE,
                "license": "CC BY-NC-SA 3.0 (https://creativecommons.org/licenses/by-nc-sa/3.0/)",
                "user_agent": USER_AGENT,
                "method": "list=allrevisions up to the date (latest per page), then prop=revisions by revid",
                "runs": [],
                "siteinfo": self.client.get(
                    action="query", meta="siteinfo", siprop="general|namespaces|statistics"
                )["query"],
            }
        meta["runs"].append(started)
        write_atomic(path, json.dumps(meta, indent=1, ensure_ascii=False))

    def enumerate_pages(self) -> None:
        """Phase 1: list every current page in NAMESPACES."""
        for ns in NAMESPACES:
            state = self.progress["allpages"][str(ns)]
            n = 0
            while not state["done"]:
                params = {"action": "query", "list": "allpages", "apnamespace": ns, "aplimit": "max"}
                data = self.client.get(**params, **(state["continue"] or {}))
                for p in data["query"]["allpages"]:
                    self.progress["pages"][str(p["pageid"])] = [ns, p["title"]]
                state["continue"] = data.get("continue")
                state["done"] = state["continue"] is None
                n += 1
                if n % CHECKPOINT_EVERY == 0 or state["done"]:
                    self.save_progress()
                    log.info("allpages ns%d: %d pages listed so far", ns, len(self.progress["pages"]))

    def enumerate_revisions(self) -> None:
        """Phase 2: walk all revisions up to the date, keeping the latest per page."""
        state = self.progress["allrevisions"]
        latest = self.progress["latest"]
        n = 0
        while not state["done"]:
            params = {
                "action": "query",
                "list": "allrevisions",
                "arvnamespace": "|".join(map(str, NAMESPACES)),
                "arvdir": "newer",
                "arvend": self.date,
                "arvlimit": "max",
                "arvprop": "ids|timestamp|size",
            }
            data = self.client.get(**params, **(state["continue"] or {}))
            for page in data["query"]["allrevisions"]:
                pid = str(page["pageid"])
                for r in page["revisions"]:
                    cur = latest.get(pid)
                    if cur is None or (r["timestamp"], r["revid"]) > (cur[1], cur[0]):
                        latest[pid] = [r["revid"], r["timestamp"], r.get("size", 0), page["title"]]
            state["continue"] = data.get("continue")
            state["done"] = state["continue"] is None
            n += 1
            if n % CHECKPOINT_EVERY == 0 or state["done"]:
                self.save_progress()
                revs = data["query"]["allrevisions"]
                log.info("allrevisions: %d pages seen, at %s", len(latest),
                         revs[-1]["revisions"][-1]["timestamp"] if revs else "-")

    def file_names(self) -> dict[str, str]:
        """pageid -> file name, unique even on a case-insensitive filesystem."""
        stems = {pid: safe_name(v[3]) for pid, v in self.progress["latest"].items()}
        folded: dict[str, int] = {}
        for stem in stems.values():
            folded[stem.casefold()] = folded.get(stem.casefold(), 0) + 1
        names = {}
        for pid, stem in stems.items():
            if folded[stem.casefold()] > 1 or len(stem.encode()) > 200:
                stem = f"{stem[:150]}~{pid}"
            names[pid] = stem + ".wikitext"
        return names

    def fetch_content(self, todo: list[str]) -> int:
        """Phase 3: store wikitext for the given pageids; returns pages stored."""
        latest = self.progress["latest"]
        names = self.file_names()
        stored = 0
        batches: list[list[str]] = [[]]
        size = 0
        for pid in todo:
            if batches[-1] and (len(batches[-1]) >= BATCH_REVIDS or size + latest[pid][2] > BATCH_BYTES):
                batches.append([])
                size = 0
            batches[-1].append(pid)
            size += latest[pid][2]
        by_revid = {latest[pid][0]: pid for pid in todo}
        with self.index_path.open("a", encoding="utf-8") as index:
            for i, batch in enumerate(b for b in batches if b):
                cont: dict[str, Any] = {}
                while True:
                    data = self.client.get(
                        action="query",
                        prop="revisions",
                        revids="|".join(str(latest[pid][0]) for pid in batch),
                        rvprop="ids|timestamp|size|content|comment",
                        rvslots="main",
                        **cont,
                    )
                    for page in data["query"].get("pages", []):
                        for rev in page.get("revisions", []):
                            pid = by_revid.get(rev["revid"])
                            content = rev.get("slots", {}).get("main", {}).get("content")
                            if pid is None or pid in self.stored or content is None:
                                continue
                            title = page["title"]
                            m = REDIRECT_RE.match(content)
                            entry = {
                                "title": title,
                                "pageid": page["pageid"],
                                "ns": page["ns"],
                                "revid": rev["revid"],
                                "timestamp": rev["timestamp"],
                                "size": rev.get("size"),
                                "redirect_to_or_null": m.group(1).strip() if m else None,
                                "comment": rev.get("comment"),
                                "file": names[pid],
                                "source_url": f"{SITE}/w/index.php?"
                                + urllib.parse.urlencode({"title": title.replace(" ", "_"), "oldid": rev["revid"]}),
                            }
                            write_atomic(self.pages_dir / names[pid], content)
                            index.write(json.dumps(entry, ensure_ascii=False) + "\n")
                            index.flush()
                            self.stored.add(pid)
                            stored += 1
                    if "continue" not in data:
                        break
                    cont = data["continue"]
                missing = [pid for pid in batch if pid not in self.stored]
                if missing:
                    log.warning("no content for %d revisions (hidden or deleted): %s", len(missing),
                                ", ".join(latest[p][3] for p in missing[:5]))
                if (i + 1) % 10 == 0:
                    log.info("content: %d stored this run, %d total", stored, len(self.stored))
        return stored

    def write_skipped(self) -> int:
        """List current pages that had no revision at or before the date; returns the count."""
        latest = self.progress["latest"]
        titles = sorted(t for pid, (_, t) in self.progress["pages"].items() if pid not in latest)
        write_atomic(self.out / "skipped.txt", "".join(t + "\n" for t in titles))
        return len(titles)


def pack(src: Path, dest: Path) -> None:
    """The working directory as one gzipped JSON-lines file, byte-for-byte reproducible (no gzip timestamp)."""
    with dest.open("wb") as raw, gzip.GzipFile(filename="", fileobj=raw, mode="wb", compresslevel=9, mtime=0) as g:
        g.write((json.dumps({"meta": json.loads((src / "meta.json").read_text())}, ensure_ascii=False) + "\n").encode())
        for line in (src / "index.jsonl").read_text().splitlines():
            r = json.loads(line)
            r["text"] = (src / "pages" / r["file"]).read_text(errors="replace")
            g.write((json.dumps(r, ensure_ascii=False) + "\n").encode())


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--date", default="2009-02-01T00:00:00Z", help="snapshot date (ISO 8601; a bare date means 00:00Z)")
    ap.add_argument("--out", type=Path, default=Path("~/wiki-2009"), help="working directory of the fetch")
    ap.add_argument("--pack", type=Path, help="write --out as one .jsonl.gz file and stop (no fetching)")
    ap.add_argument("--limit", type=int, help="only the first N pages (by title) that existed at the date")
    ap.add_argument("--titles", help="only these titles, '|'-separated (smoke tests)")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stderr)
    if args.pack:
        pack(args.out.expanduser(), args.pack)
        return

    date = args.date if "T" in args.date else args.date + "T00:00:00Z"
    datetime.strptime(date, "%Y-%m-%dT%H:%M:%SZ")
    started = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    snap = Snapshot(args.out.expanduser(), date)
    log.info("snapshot of %s as of %s into %s", SITE, date, snap.out)
    try:
        snap.write_meta(started)
        snap.enumerate_pages()
        snap.enumerate_revisions()
        latest = snap.progress["latest"]
        selected = sorted(latest, key=lambda pid: latest[pid][3])
        if args.titles:
            wanted = set(args.titles.split("|"))
            selected = [pid for pid in selected if latest[pid][3] in wanted]
            for t in wanted - {latest[pid][3] for pid in selected}:
                log.warning("not stored: %r had no revision at or before %s (or is not a current title)", t, date)
        if args.limit is not None:
            selected = selected[: args.limit]
        todo = [pid for pid in selected if pid not in snap.stored]
        log.info("%d pages existed at the date; %d selected, %d to fetch", len(latest), len(selected), len(todo))
        new = snap.fetch_content(todo)
    except WikiUnavailable as e:
        log.error("%s", e)
        sys.exit(2)
    finally:
        snap.save_progress()
    skipped = snap.write_skipped()
    nbytes = sum(f.stat().st_size for f in snap.pages_dir.glob("*.wikitext"))
    log.info(
        "done: %d stored this run, %d stored in total, %d skipped (created after %s), %.1f MB of wikitext, %d requests",
        new, len(snap.stored), skipped, date, nbytes / 1e6, snap.client.requests,
    )


if __name__ == "__main__":
    main()
