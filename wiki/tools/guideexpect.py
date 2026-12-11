"""Fill each step's `expect` from the next step's condition: `uv run tools/guideexpect.py` rewrites the guide pages in place.
A step that already has an `expect` keeps it; a step whose successor's `when` says nothing new gets none."""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

PAGES = Path(__file__).resolve().parents[1] / "pages"
BLOCK = re.compile(r"(<questhelper>\s*)(\{.*?\})(\s*</questhelper>)", re.S)
STATE = ("attribute", "varbit", "varp")


def _low(stage) -> int:
    return stage[0] if isinstance(stage, list) else stage


def _high(stage) -> int:
    return stage[1] if isinstance(stage, list) else stage


def implied(when: dict, after: dict) -> dict | None:
    """What the step after this one waits for that this step's own condition does not already say: a later stage,
    or at the same stage the items, attributes, varbits and area the next step names."""
    a, b = when.get("stage"), after.get("stage")
    if a is not None and b is not None and _low(b) > _high(a):
        return {"stage": b if isinstance(b, int) or _high(b) >= 100 else [_low(b), 100]}
    if a != b:
        return None
    out: dict = {}
    held = when.get("has", [])
    new = [i for i in after.get("has", []) if i not in held]
    if new:
        out["has"] = new
    for k in STATE:
        changed = {name: v for name, v in after.get(k, {}).items() if when.get(k, {}).get(name) != v}
        if changed:
            out[k] = changed
    if "area" in after and after["area"] != when.get("area"):
        out["area"] = after["area"]
    return out or None


def fill(g: dict) -> int:
    """Adds `expect` to the guide's steps in play order; returns how many it added."""
    by_id = {s["id"]: s for s in g.get("steps", [])}
    seq = [by_id[i] for i in g.get("order", []) if i in by_id] or g.get("steps", [])
    main = [s for s in seq if s.get("kind") != "recovery" and not s.get("optional")]
    added = 0
    for s, nxt in zip(main, main[1:] + [None]):
        if "expect" in s:
            continue
        stage = s.get("when", {}).get("stage")
        e = implied(s.get("when", {}), nxt.get("when", {})) if nxt else {"stage": 100} if stage is not None and _high(stage) < 100 else None
        if e:
            s["expect"] = e
            added += 1
    return added


def main() -> int:
    total = 0
    for f in sorted(PAGES.glob("*/Quick guide.wikitext")):
        text = f.read_text()
        m = BLOCK.search(text)
        g = json.loads(m.group(2))
        n = fill(g)
        if n:
            ascii_only = m.group(2).isascii()
            indent = 2 if '\n  "' in m.group(2) else 1
            f.write_text(text[:m.start(2)] + json.dumps(g, indent=indent, ensure_ascii=ascii_only) + text[m.end(2):])
        total += n
        print(f"{f.parent.name}: {n} expect added")
    print(f"{total} added")
    return 0


if __name__ == "__main__":
    sys.exit(main())
