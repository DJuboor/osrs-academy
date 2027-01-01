"""Nobody in the Wilderness on the website's live map, checked a second time here (config.yaml defaults.map_hide_wilderness).

The world leaves them out of its map feed itself (platform.live.LiveMap: the zone, and with the option whom the game
flags as there). This is the website's second lock on the same door: every snapshot the site gets from a world
(/api/map/players) is cleaned here before it is kept or served, by the Wilderness zone's borders as the game has them
(server/src/main/core/game/world/map/zone/impl/WildernessZone.java; test_maphide.py fails when the two differ). So even
a world on an older build shows nobody there."""

# (x0, y0, x1, y1) inclusive, any floor: the Wilderness above ground, its dungeon under Edgeville, and regions 12192,
# 12193, 11937 (the deep Wilderness dungeons) and 12961 (Scorpia's cave), as WildernessZone's INSTANCE lists them.
BORDERS = ((2944, 3525, 3400, 3975), (3070, 9924, 3135, 10002))
REGIONS = (12192, 12193, 11937, 12961)


def wild(x, y) -> bool:
    """Whether the tile (x, y) is in the Wilderness by the zone's borders (any floor; a bad tile counts as wild)."""
    try:
        x, y = int(x), int(y)
    except (TypeError, ValueError):
        return True
    return any(x0 <= x <= x1 and y0 <= y <= y1 for x0, y0, x1, y1 in BORDERS) or ((x >> 6) << 8 | (y >> 6)) in REGIONS


def scrub(d):
    """A world's map answer (/api/map/players) without anything standing in the Wilderness: players (`e`) and NPCs (`n`)
    out of every frame, an entity that steps in named in that frame's `gone` so the page drops it where it was last
    shown outside, projectiles (`p`) that start or land there out, and the roster without them; a row (name, kind,
    combat, look) only for a character still in a frame or the roster. The counts are the world's (it already leaves
    the Wilderness out of them)."""
    if not isinstance(d, dict):
        return d
    out, changed = dict(d), False
    if isinstance(d.get("frames"), list):
        frames = []
        for f in d["frames"]:
            if not isinstance(f, dict):
                frames.append(f)
                continue
            g, gone = dict(f), list(f.get("gone") or [])
            for k in ("e", "n"):
                if isinstance(f.get(k), list):
                    keep = []
                    for e in f[k]:
                        if isinstance(e, dict) and not wild(e.get("x"), e.get("y")):
                            keep.append(e)
                        elif isinstance(e, dict) and e.get("n") not in gone:
                            gone.append(e.get("n"))
                    g[k] = keep
            if isinstance(f.get("p"), list):
                g["p"] = [s for s in f["p"] if isinstance(s, dict) and not wild(s.get("x"), s.get("y"))
                          and (s.get("toX") is None or not wild(s.get("toX"), s.get("toY")))]
                if not g["p"]:
                    del g["p"]
            if gone:
                g["gone"] = gone
            changed |= g != f
            frames.append(g)
        out["frames"] = frames
    if isinstance(d.get("roster"), list):
        out["roster"] = [e for e in d["roster"] if isinstance(e, list) and len(e) >= 3 and not wild(e[1], e[2])]
        changed |= out["roster"] != d["roster"]
    if not changed:
        return d  # nothing there: the answer as the world sent it
    if isinstance(d.get("players"), list):
        seen = {e.get("n") for f in out.get("frames") or [] if isinstance(f, dict) for e in f.get("e") or []}
        seen |= {e[0] for e in out.get("roster") or []}
        out["players"] = [r for r in d["players"] if isinstance(r, dict) and r.get("n") in seen]
    return out
