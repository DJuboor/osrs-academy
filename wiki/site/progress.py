"""The content progress board: wiki/progress.jsonl (its README says what a line is) as /progress and /api/progress.

The file is read on every request, so a line edited, committed and pushed to the worlds' host with `just progress` shows at once,
with no wiki rebuild. load() refuses a file that two sessions' edits have broken (a duplicate id, an unknown status), naming
the line, so the board never silently drops an item.
"""

from __future__ import annotations

import html
import json
import re
from collections import Counter
from pathlib import Path

STATUSES = ("proposed", "approved", "in progress", "done", "released", "denied")
KINDS = {"quest": "Quests", "miniquest": "Miniquests", "minigame": "Minigames and D&Ds", "skill": "Skills",
         "diary": "Achievement Diaries", "random": "Random events", "bug": "Bugs in shipped content", "area": "Areas"}
GITLAB = "https://gitlab.com/2009scape/2009scape/-/"
SUB = ("What this world still lacks of 2009, and how far each piece has got. An item is done when it is built and a scripted "
       "player has completed it by following its guide; released when it is on the live world.")
PILL = {"proposed": "pill quiet", "denied": "pill quiet", "approved": "pill", "in progress": "pill warn", "done": "pill", "released": "pill"}


def load(path: Path) -> list[dict]:
    """The board's items, in file order; a ValueError names the first line that isn't one."""
    items, seen = [], set()
    for n, line in enumerate(path.read_text().splitlines(), 1):
        if not line.strip():
            continue
        try:
            it = json.loads(line)
        except json.JSONDecodeError as e:
            raise ValueError(f"{path.name}:{n}: not JSON ({e.msg})") from e
        for k in ("id", "title", "kind", "status"):
            if not it.get(k):
                raise ValueError(f"{path.name}:{n}: no {k}")
        if it["id"] in seen:
            raise ValueError(f"{path.name}:{n}: id {it['id']!r} is already on the board")
        if it["status"] not in STATUSES:
            raise ValueError(f"{path.name}:{n}: status {it['status']!r} is not one of {', '.join(STATUSES)}")
        if it["kind"] not in KINDS:
            raise ValueError(f"{path.name}:{n}: kind {it['kind']!r} is not one of {', '.join(KINDS)}")
        seen.add(it["id"])
        items.append(it)
    return items


def ref_link(ref: str) -> str:
    """'MR !2556' links upstream's merge request, 'RFI #1373' or '#1373' its issue; anything else is text."""
    if m := re.fullmatch(r"(MR\s*)!(\d+)", ref):
        return f'<a href="{GITLAB}merge_requests/{m[2]}" rel="nofollow">MR !{m[2]}</a>'
    if m := re.fullmatch(r"((?:RFI\s*)?)#(\d+)", ref):
        return f'<a href="{GITLAB}issues/{m[2]}" rel="nofollow">{html.escape(ref)}</a>'
    return html.escape(ref)


def _pass(p) -> str:
    if not p:
        return ""
    if isinstance(p, str):
        return "✓ " + html.escape(p)
    return "✓ " + html.escape(" ".join(str(p[k]) for k in ("on", "by") if p.get(k)))


def _row(it: dict) -> str:
    cls = PILL[it["status"]]
    pri = f'<small>{it["priority"]}</small> ' if it.get("priority") is not None else ""
    notes = html.escape(it.get("note", ""))
    if it.get("blocked_by"):
        notes += (" " if notes else "") + "<small>after " + ", ".join(html.escape(b) for b in it["blocked_by"]) + "</small>"
    return (f'<tr id="{html.escape(it["id"])}"><td><code>{html.escape(it["id"])}</code></td><td>{pri}<b>{html.escape(it["title"])}</b>'
            f'{"<br><small>" + html.escape(it["unlocks"]) + "</small>" if it.get("unlocks") else ""}</td>'
            f'<td>{html.escape(it.get("group", ""))}</td><td><span class="{cls}">{it["status"]}</span></td>'
            f'<td>{_pass(it.get("agent"))}</td><td>{_pass(it.get("human"))}</td>'
            f'<td>{" ".join(ref_link(r) for r in it.get("refs", []))}</td><td><small>{notes}</small></td></tr>')


def page(items: list[dict]) -> str:
    """The board as HTML: the counts, then one table per kind, each ordered by priority (unranked last), group and title."""
    counts = Counter(it["status"] for it in items)
    head = " · ".join(f'<span class="{PILL[s]}">{s}</span> {counts[s]}' for s in STATUSES if counts[s])
    out = [f"<p>{len(items)} items: {head}</p>"]
    for kind, label in KINDS.items():
        rows = [it for it in items if it["kind"] == kind]
        if not rows:
            continue
        rows.sort(key=lambda it: (it.get("priority") is None, it.get("priority") or 0, it.get("group", ""), it["title"]))
        out.append(f'<h2 id="{kind}">{label} <small>({len(rows)})</small></h2>')
        out.append('<div class="table-wrap"><table class="wikitable"><tr><th>Id</th><th>Content</th><th>Group</th><th>Status</th>'
                   '<th>Agent run</th><th>Human run</th><th>Upstream</th><th>Notes</th></tr>' + "".join(_row(it) for it in rows) + "</table></div>")
    return "".join(out)


def api(items: list[dict]) -> dict:
    return {"statuses": list(STATUSES), "kinds": KINDS, "counts": dict(Counter(it["status"] for it in items)), "items": items}
