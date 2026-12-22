#!/usr/bin/env python3
"""academy: the gate's check on the knowledge store: it was built, every page kind is there, slugs are unique and every
link resolves to a page.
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
    for t in data["dungeonDrops"]:
        errors += [f"{t['name']} in Daemonheim: drops {slug}, which does not resolve" for _, slug, _, _ in t["drops"] if slug not in slugs]
    if len(data["dungeonDrops"]) < 200:
        errors.append(f"only {len(data['dungeonDrops'])} drop tables of Daemonheim's monsters (expected at least 200)")
    for p in pages:
        errors += [f"{p['slug']}: rolls shared table {r[0]}, which is not there" for r in p.get("sharedRolls", []) if str(r[0]) not in data["sharedTables"]]
    for t in data["sharedTables"].values():
        errors += [f"{t['name']}: drops {slug}, which does not resolve" for _, slug, _, _ in t["rows"] if slug and slug not in slugs]
    for e in errors[:20]:
        print(f"knowledge check: {e}", file=sys.stderr)
    if errors:
        sys.exit(f"knowledge check: {len(errors)} problems in {path}")
    print(f"knowledge check: {len(pages)} pages, {sum(len(p['links']) for p in pages)} links, all resolve")


if __name__ == "__main__":
    main(sys.argv[1])
