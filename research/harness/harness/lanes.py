"""Which guides run side by side. Accounts on one world share its spawns, so each guide runs once at a time, and
guides that play in the same small area (the Lumbridge kitchen, Draynor Manor) queue in one lane."""

from __future__ import annotations

from typing import Any

START_SQUARE = 32  # two guides starting within one such square of tiles share an area


def groups(guides: list[Any]) -> list[list[Any]]:
    """Guides joined when they start in the same 32-tile square or do most of their steps in the same 64-tile one."""
    parent = list(range(len(guides)))

    def find(i: int) -> int:
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    seen: dict[tuple, int] = {}
    for i, g in enumerate(guides):
        keys = []
        if g.start:
            keys.append(("start", g.start[0] // START_SQUARE, g.start[1] // START_SQUARE))
        if g.home:
            keys.append(("home", *g.home))
        for k in keys:
            if k in seen:
                parent[find(i)] = find(seen[k])
            else:
                seen[k] = i
    out: dict[int, list[Any]] = {}
    for i, g in enumerate(guides):
        out.setdefault(find(i), []).append(g)
    return list(out.values())


def assign(guides: list[Any], lanes: int) -> list[list[Any]]:
    """`lanes` queues: whole groups, the longest first, each to the lane with the fewest steps so far."""
    queues: list[list[Any]] = [[] for _ in range(max(1, lanes))]
    load = [0] * len(queues)
    for group in sorted(groups(guides), key=lambda g: -sum(x.steps for x in g)):
        i = load.index(min(load))
        queues[i] += group
        load[i] += sum(x.steps for x in group) or 1
    return [q for q in queues if q]
