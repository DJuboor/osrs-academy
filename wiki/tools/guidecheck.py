"""Check every shipped step guide for a script's use: `uv run tools/guidecheck.py` prints each guide's counts and what is
wrong, and exits 1 when anything is. The rules are guides.validate (the format is wiki/GUIDES.md). With `--facts
knowledge/out/knowledge.json` (after `just knowledge`) it also checks every guide's names, places and items against
the knowledge store, as the wiki build does."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

WIKI = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(WIKI / "site"))
import guides  # noqa: E402

PAGES = WIKI / "pages"


def shipped() -> dict[str, tuple[dict | None, str]]:
    """Each guide page's title with its guide, or with why its block does not parse."""
    out = {}
    for f in sorted(PAGES.glob("*/Quick guide.wikitext")):
        try:
            out[f.parent.name] = (guides.extract(f.read_text())[1], "")
        except ValueError as e:
            out[f.parent.name] = (None, f"the block is not JSON: {e}")
    return out


def fact_errors(facts: Path, shipped_guides: dict[str, tuple[dict | None, str]]) -> list[str]:
    """Each guide's references the knowledge store does not know, as `<title> | <error>`."""
    k = json.loads(facts.read_text())
    pages = k["pages"] if isinstance(k, dict) else k
    slugs = {p["slug"] for p in pages}
    places = {p["slug"]: p.get("where", []) for p in pages}
    item_ids: dict[str, set[int]] = {}
    for p in pages:
        if p["kind"] == "item":
            item_ids.setdefault(p["name"].lower(), set()).update(int(i) for i in p["ids"])
    return [f"{t} | {e}" for t, (g, _) in shipped_guides.items() if g for e in guides.check(g, slugs, places, item_ids)]


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--facts", type=Path, help="also check against this knowledge store")
    a = ap.parse_args(argv)
    total = dict.fromkeys(guides.COUNTS, 0)
    failed = 0
    found = shipped()
    for title, (g, broken) in found.items():
        errors, n = guides.validate(g) if g else ([broken], dict.fromkeys(guides.COUNTS, 0))
        for k in total:
            total[k] += n[k]
        failed += bool(errors)
        print(f"{title}: " + ", ".join(f"{n[k]} {k}" for k in guides.COUNTS) + "".join(f"\n  {e}" for e in errors))
    print(f"{failed} guides fail. Total: " + ", ".join(f"{total[k]} {k}" for k in guides.COUNTS))
    if a.facts:
        bad = fact_errors(a.facts, found)
        print("\n".join(e[:260] for e in bad) + f"\n{len(bad)} references the knowledge store does not know")
        failed += bool(bad)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
