"""The guides in this tree (wiki/pages/<Name>/Quick guide.wikitext): which exist, and what the lanes need of each.

The steps a run follows always come from the world's quest_helper; the files give the list of guides, an activity's
`setup` block (quest_helper does not pass it on) and where each guide plays, for lane assignment.
"""

from __future__ import annotations

import json
import re
from collections import Counter
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[3]  # the repository
PAGES = ROOT / "wiki" / "pages"
BLOCK = re.compile(r"<questhelper>\s*(\{.*?\})\s*</questhelper>", re.S)  # as wiki/site/guides.py reads it


@dataclass
class Guide:
    name: str
    slug: str  # quest/<slug>, miniquest/<slug> or activity/<slug>
    steps: int = 0
    start: tuple[int, int] | None = None  # the first step's tile
    home: tuple[int, int] | None = None  # the 64-tile square most of its targets are in
    setup: dict[str, Any] | None = None  # an activity's own setup block
    counter: bool = False  # an activity counted by completions
    raw: dict[str, Any] = field(default_factory=dict, repr=False)

    @property
    def kind(self) -> str:
        return self.slug.split("/")[0]


def read(guide: dict[str, Any]) -> Guide:
    steps = guide.get("steps") or []
    by_id = {s.get("id"): s for s in steps}
    ordered = [by_id[i] for i in guide.get("order") or [] if i in by_id] or steps
    tiles = [(t["x"], t["y"]) for s in ordered for t in [s.get("target") or {}] if t.get("x") is not None]
    squares = Counter((x // 64, y // 64) for x, y in tiles)
    return Guide(
        name=str(guide.get("name")),
        slug=str(guide.get("quest")),
        steps=len(steps),
        start=tiles[0] if tiles else None,
        home=squares.most_common(1)[0][0] if squares else None,
        setup=guide.get("setup"),
        counter=bool(guide.get("counter")),
        raw=guide,
    )


def draft_args(g: Guide) -> dict[str, Any]:
    """guide_draft's arguments for this tree's version of a guide: quest_helper then serves it to that account."""
    return {"quest": g.name, "guide": g.raw}


def load(pages: Path = PAGES) -> list[Guide]:
    out = []
    for page in sorted(pages.glob("*/Quick guide.wikitext")):
        m = BLOCK.search(page.read_text())
        if m:
            out.append(read(json.loads(m.group(1))))
    return out


def pick(guides: list[Guide], names: list[str]) -> list[Guide]:
    """The guides named (by name or slug, case and punctuation ignored); every guide when none is named."""
    if not names:
        return guides
    key = lambda s: re.sub(r"[^a-z0-9]", "", s.lower())  # noqa: E731
    out = []
    for n in names:
        hit = [g for g in guides if key(g.name) == key(n) or key(g.slug.split("/")[-1]) == key(n)]
        hit = hit or [g for g in guides if key(n) in key(g.name)]
        if not hit:
            raise SystemExit(f'no guide named "{n}"')
        out += [g for g in hit if g not in out]
    return out


def prerequisites(pages: Path = PAGES) -> dict[str, list[str]]:
    """Each guide's prerequisite quests as this tree writes them, by guide name."""
    out = {}
    for g in load(pages):
        quests = (g.raw.get("requirements") or {}).get("quests") or []
        out[g.name] = [q if isinstance(q, str) else str(q.get("quest") or q.get("name")) for q in quests]
    return out
