#!/usr/bin/env python3
"""academy: the gate's check on the knowledge store: it was built, every page kind is there, slugs are unique, every
link resolves to a page and the engine's batched prices (platform.scaling.Batching) reached the items.
Usage: check.py knowledge.json"""

import json
import re
import sys
from collections import Counter

# well under what the world has (the counts in counts.json); a broken dump or parse drops far below these
MINIMUM = {"item": 5000, "npc": 1500, "loc": 1000, "shop": 200, "quest": 100}


def main(path):
    data = json.load(open(path))
    pages = data["pages"]
    errors = []
    slugs = Counter(p["slug"] for p in pages)
    errors += [f"duplicate slug {s}" for s, n in slugs.items() if n > 1]
    kinds = Counter(p["kind"] for p in pages)
    errors += [f"only {kinds[k]} {k} pages (expected at least {n})" for k, n in MINIMUM.items() if kinds[k] < n]
    for p in pages:
        if not re.fullmatch(r"(item|npc|loc|shop|quest)/[a-z0-9-]+", p["slug"]) or not p["slug"].startswith(p["kind"] + "/"):
            errors.append(f"bad slug {p['slug']}")
        for l in p["links"]:
            if l["to"] not in slugs:
                errors.append(f"{p['slug']}: {l['rel']} -> {l['to']} does not resolve")
        for w in p.get("where", []):
            if not (isinstance(w.get("x"), int) and isinstance(w.get("y"), int) and w.get("near")):
                errors.append(f"{p['slug']}: bad place {w}")
    bar = next((p["facts"] for p in pages if p["slug"] == "item/steel-bar"), {})
    if not (bar.get("batchPriced") and bar.get("batched")):
        errors.append("item/steel-bar is not marked batchPriced and batched (Batching.priced, Batching.products)")
    for e in errors[:20]:
        print(f"knowledge check: {e}", file=sys.stderr)
    if errors:
        sys.exit(f"knowledge check: {len(errors)} problems in {path}")
    print(f"knowledge check: {len(pages)} pages, {sum(len(p['links']) for p in pages)} links, all resolve")


if __name__ == "__main__":
    main(sys.argv[1])
