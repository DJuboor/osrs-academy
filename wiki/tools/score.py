"""Score the wiki on a fixed question set, asking the API the way a resident's `wiki` tool does.

    uv run tools/score.py                                  # the live wiki (WIKI_URL, else http://localhost:7810)
    uv run tools/score.py --url http://127.0.0.1:7813 -v   # a local serve.py, every failure with what came back

Each question in score-questions.jsonl names the `query` an agent would type. The walk follows academy/agent's Knowledge.wiki:
/api/page/<query>; no page by that title means /api/search and the first hit's page (the tool's noPage hint). A page of
at most 5,500 characters comes whole; a longer one comes as its 2,500-character lead and its section headings, and the
agent reads one section (5,500 characters): the question's `section` if it names one, else the heading sharing the most
words with the question. A guide question (`guide`) reads /api/guide/<slug> as quest_helper does.

A question passes when the page is one of `title` (if given) and every string of `facts` and every pattern of `regex`
appears in what the agent saw (case and spacing folded). A failure is put down to its first cause: no page, the wrong page first (the right one
lower in the search, or not found), the answer on the page but past what the agent saw (buried), the answer only in
the page's infobox or this world's facts (the API has them; the tool's text leaves them out), or not on the page.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
TEXT, LEAD = 5500, 2500  # Knowledge.kt's WIKI_TEXT and WIKI_LEAD
STOP = set("a an the of to in on at for and or is are do does i my me how what where which who can with from by it "
           "near nearest best get make there this that you your".split())


def get(base: str, path: str) -> dict | None:
    try:
        with urllib.request.urlopen(base + path, timeout=10) as r:
            return json.load(r)
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise
    except urllib.error.URLError as e:
        raise SystemExit(f"score: no wiki answers at {base} ({e.reason}): just wiki serve, or --url <a served wiki>")


def enc(title: str) -> str:
    return urllib.parse.quote(title.strip().replace(" ", "_"), safe="/")


def words(s: str) -> set[str]:
    return {w.rstrip("s") for w in re.findall(r"[a-z0-9]+", s.lower()) if w not in STOP}


def overlap(heading: str, qw: set[str]) -> int:
    """Words a heading shares with the question, a shared start of 3+ letters counting (drop/dropped, max/maximum)."""
    return sum(1 for h in words(heading) if any(len(min(h, w, key=len)) >= 3 and (h.startswith(w) or w.startswith(h)) for w in qw))


def fold(s: str) -> str:
    return re.sub(r"\s+", " ", s.replace("’", "'")).strip().lower()


def ask(base: str, q: dict) -> dict:
    """What the agent saw: page title, the visible text, the whole page text, the search's titles."""
    if q.get("guide"):
        g = get(base, "/api/guide/" + enc(q["guide"]))
        seen = json.dumps(g, ensure_ascii=False) if g else ""
        return {"title": g and g.get("page"), "seen": seen, "full": seen, "boxes": "", "hits": []}
    hits: list[str] = []
    page = get(base, "/api/page/" + enc(q["query"]))
    if page is None:
        res = get(base, "/api/search?q=" + urllib.parse.quote(q["query"]))
        hits = [r["title"] for r in res["results"]]
        page = get(base, "/api/page/" + enc(hits[0])) if hits else None
    if page is None:
        return {"title": None, "seen": "", "full": "", "boxes": "", "hits": hits}
    text, secs = page["text"], page["sections"]
    boxes = json.dumps([page.get("infobox"), page.get("world")], ensure_ascii=False)
    if len(text) <= TEXT or len(secs) <= 1:
        seen = text[:TEXT]
    else:
        lead = secs[0]["text"][:LEAD] if not secs[0]["heading"] else ""
        named = [s for s in secs if s["heading"] and s["text"]]
        want = q.get("section")
        if want:
            pick = next((s for s in named if s["heading"].lower() == want.lower()), None) or \
                next((s for s in named if want.lower() in s["heading"].lower()), None)
        else:
            qw = words(q["q"] + " " + q["query"]) - words(page["title"])
            pick = max(named, key=lambda s: overlap(s["heading"], qw), default=None)
            pick = pick if pick and overlap(pick["heading"], qw) else None
        seen = lead + "\n" + "\n".join(s["heading"] for s in named) + ("\n" + pick["text"][:TEXT] if pick else "")
    return {"title": page["title"], "seen": seen, "full": text, "boxes": boxes, "hits": hits}


def judge(q: dict, got: dict) -> str | None:
    """None when the question passes, else its cause."""
    titles = q.get("title")
    titles = [titles] if isinstance(titles, str) else titles or []
    if got["title"] is None:
        return "no page"
    if titles and got["title"] not in titles:
        return "wrong page first (right one lower)" if set(titles) & set(got["hits"][:10]) else "wrong page first"
    facts = [fold(f) for f in q.get("facts", [])]

    def has(text: str) -> bool:
        t = fold(text)
        return all(f in t for f in facts) and all(re.search(r, t) for r in q.get("regex", []))
    if has(got["seen"]):
        return None
    if has(got["full"]):
        return "buried past what the agent saw"
    if has(got["full"] + got["boxes"]):
        return "only in the infobox or facts JSON, not the text"
    return "answer not on the page"


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--url", default=os.environ.get("WIKI_URL", "http://localhost:7810"))
    ap.add_argument("--questions", type=Path, default=HERE / "score-questions.jsonl")
    ap.add_argument("-v", "--verbose", action="store_true", help="show what came back for each failure")
    args = ap.parse_args()
    qs = [json.loads(line) for line in args.questions.read_text().splitlines() if line.strip()]
    by_cat: dict[str, list[bool]] = defaultdict(list)
    causes: Counter = Counter()
    fails = []
    for q in qs:
        got = ask(args.url.rstrip("/"), q)
        why = judge(q, got)
        by_cat[q["cat"]].append(why is None)
        if why:
            causes[why] += 1
            fails.append((q, got, why))
    ok = sum(sum(v) for v in by_cat.values())
    print(f"score: {ok}/{len(qs)} = {100 * ok / len(qs):.0f}%")
    for c, v in sorted(by_cat.items()):
        print(f"  {c:<10} {sum(v)}/{len(v)}")
    print("causes: " + ", ".join(f"{c} {n}" for c, n in causes.most_common()))
    for q, got, why in fails:
        print(f"\nFAIL {q['id']} [{q['cat']}] {why}: {q['q']}\n  query {q['query'] if 'query' in q else q.get('guide')!r} -> {got['title']!r}"
              f" (want {q.get('title') or '-'}; facts {q.get('facts', [])})")
        if args.verbose:
            if got["hits"]:
                print(f"  search: {got['hits'][:5]}")
            print("  saw: " + re.sub(r"\s+", " ", got["seen"])[:400])
    sys.exit(0)


if __name__ == "__main__":
    main()
