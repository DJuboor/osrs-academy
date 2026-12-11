"""A guide condition (wiki/GUIDES.md "Conditions": `when`, `done`, `expect`, `ends`) checked from outside the game.

quest_helper evaluates `when` itself; `expect` and a fight's `ends` come back as written, so the runner checks them
against what the tools report. An answer is True, False, or None when the tools at hand cannot tell (no `vars` tool
on the build, a Dragon Slayer flag): the judge then falls back to "the step changed".
"""

from __future__ import annotations

from typing import Any


def wanted(cond: Any) -> dict[str, set[str]]:
    """The varbits, varps and attributes a condition reads, for one `vars` call."""
    out: dict[str, set[str]] = {"varbits": set(), "varps": set(), "attributes": set()}
    if not isinstance(cond, dict):
        return out
    out["varbits"] |= {str(k) for k in (cond.get("varbit") or {})}
    out["varps"] |= {str(k) for k in (cond.get("varp") or {})} | {str(r[0]) for r in cond.get("varpbit") or []}
    out["attributes"] |= {str(k) for k in (cond.get("attribute") or {})}
    for sub in list(cond.get("any") or []) + [cond.get("not")]:
        for k, v in wanted(sub).items():
            out[k] |= v
    return out


def reads(cond: Any, key: str) -> bool:
    """Whether a condition, at any depth, uses `key`."""
    if not isinstance(cond, dict):
        return False
    return key in cond or any(reads(sub, key) for sub in list(cond.get("any") or []) + [cond.get("not")])


def _in_range(value: int, want: Any) -> bool:
    if isinstance(want, list):
        return want[0] <= value <= want[1]
    return value == int(want)


def _count(spec: Any, held: dict[str, int]) -> tuple[int, int]:
    """(how many of the item are in `held`, how many are wanted); alternates count too."""
    spec = {"item": spec} if isinstance(spec, str) else spec
    names = [spec.get("item")] + [a if isinstance(a, str) else a.get("item") for a in spec.get("alt") or []]
    if isinstance(spec.get("id"), int) and any(k.startswith("#") for k in held):  # one name, several items (Pages 4572, 4573)
        names[0] = f"#{spec['id']}"
    return sum(held.get(str(n).lower(), 0) for n in names), int(spec.get("count") or 1)


def _all(parts: list[bool | None]) -> bool | None:
    if any(p is False for p in parts):
        return False
    return None if any(p is None for p in parts) else True


def holds(cond: Any, facts: dict[str, Any]) -> bool | None:
    """facts: stage, carried {name: n} (backpack and worn), worn {name: n}, bank {name: n}, vars {varbits, varps,
    attributes}, pos (x, y, z), npcs [(name, distance)], dialogue. A fact that is absent makes its part unknown."""
    if not isinstance(cond, dict):
        return True
    parts: list[bool | None] = []
    for key, want in cond.items():
        if key == "stage":
            parts.append(None if facts.get("stage") is None else _in_range(facts["stage"], want))
        elif key in ("has", "worn"):
            held = facts.get("carried" if key == "has" else "worn")
            parts.append(None if held is None else all(have >= need for have, need in (_count(s, held) for s in want)))
        elif key == "lacks":
            if facts.get("carried") is None or facts.get("bank") is None:
                parts.append(None)
            else:
                everywhere = {k: facts["carried"].get(k, 0) + facts["bank"].get(k, 0) for k in {*facts["carried"], *facts["bank"]}}
                parts.append(all(_count(s, everywhere)[0] == 0 for s in want))
        elif key in ("varbit", "varp", "attribute"):
            got = (facts.get("vars") or {}).get(key + "s")
            if got is None:
                parts.append(None)
                continue
            for k, w in want.items():
                v = got.get(str(k))
                if w is None:  # an attribute not set at all
                    parts.append(v is None)
                elif isinstance(w, bool):
                    parts.append((v is True or (isinstance(v, (int, float)) and not isinstance(v, bool) and v != 0)) == w)
                else:
                    n = 1 if v is True else int(v) if isinstance(v, (int, float)) else 0
                    parts.append(_in_range(n, w))
        elif key == "varpbit":
            got = (facts.get("vars") or {}).get("varps")
            parts.append(None if got is None else all(((int(got.get(str(v)) or 0) >> b) & 1) == on for v, b, on in want))
        elif key == "area":
            pos = facts.get("pos")
            if pos is None:
                parts.append(None)
            else:
                inside = want[0] <= pos[0] <= want[2] and want[1] <= pos[1] <= want[3]
                parts.append(inside and (len(want) < 5 or pos[2] == want[4]))
        elif key == "near":
            npcs = facts.get("npcs")
            name, radius = str(want.get("npc", "")).lower(), int(want.get("radius") or 10)
            parts.append(None if npcs is None else any(n.lower() == name and d <= radius for n, d in npcs))
        elif key == "dialogue":
            parts.append(None if facts.get("dialogue") is None else bool(facts["dialogue"]) == bool(want))
        elif key == "any":
            subs = [holds(c, facts) for c in want]
            parts.append(True if any(s is True for s in subs) else None if any(s is None for s in subs) else False)
        elif key == "not":
            sub = holds(want, facts)
            parts.append(None if sub is None else not sub)
        else:  # diary, dragonslayer, swamp_rope, weight, follower: only the game can say
            parts.append(None)
    return _all(parts)
