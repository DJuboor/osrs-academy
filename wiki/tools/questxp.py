#!/usr/bin/env python3
"""Writes wiki/site/quest_xp.json: the experience each quest pays as it finishes, by skill, read from the quest code.

    python3 wiki/tools/questxp.py

tests/test_training.py fails when the file and the code differ. Experience the player puts in a skill of their choice isn't in it.
"""

from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
QUESTS = ROOT / "server/src/main/content/quest"
OUT = ROOT / "wiki/site/quest_xp.json"
OWNER = re.compile(r":\s*Quest\s*\(\s*Quests\.(\w+)|super\(\s*Quests\.(\w+)")
FUNCTION = re.compile(r"\bfun\s+(?:\w+\.)?(\w+)\s*\(|\bvoid\s+(\w+)\s*\(")
PAID = re.compile(r"(?:rewardXP|addExperienceAsListed|addExperience)\((?:\w+,\s*)?(?:Skills\.)(\w+),\s*([\d_.]+)")


def read() -> dict[str, dict[str, float]]:
    out: dict[str, dict[str, float]] = {}
    for f in sorted([*QUESTS.rglob("*.kt"), *QUESTS.rglob("*.java")]):
        text = f.read_text(errors="ignore")
        owner, function = OWNER.search(text), ""
        if not owner:
            continue
        quest = owner.group(1) or owner.group(2)
        for line in text.splitlines():
            if m := FUNCTION.search(line):
                function = m.group(1) or m.group(2)
            for skill, xp in PAID.findall(line) if function == "finish" else []:
                skill = {"RANGE": "Ranged"}.get(skill, skill.capitalize())
                row = out.setdefault(skill, {})
                row[quest] = row.get(quest, 0) + float(xp)
    return {s: dict(sorted(q.items())) for s, q in sorted(out.items())}


if __name__ == "__main__":
    OUT.write_text(json.dumps(read(), indent=1) + "\n")
