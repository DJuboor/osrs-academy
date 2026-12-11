"""What a resident is doing, or about to: read from the goal it works toward and the tile it stands on. The gear review
scores items for it (gear.analyse): what protects where a death is likely and costly counts there above any bonus
(antifire at a dragon, a ring of life wherever a death costs), prayer bonus at a boss, a skill's outfit and lighter
gear where it gathers; plain combat elsewhere. Bram's review, blind to this, had him trade his anti-dragon shield for a
rune kiteshield's defence and he died at the King Black Dragon, 40-105k a death.
"""

from __future__ import annotations

import re
from dataclasses import dataclass
from typing import Any

# monsters by name, not items: "dragon scimitar" is a weapon, "green dragons" and "the King Black Dragon" breathe fire
DRAGON = re.compile(
    r"\b(king black dragon|kbd|elvarg|(?:green|blue|red|black|bronze|iron|steel|mithril|adamant|rune|baby|brutal|frost)"
    r" dragons?|dragons)\b",
    re.IGNORECASE,
)
BOSS = re.compile(
    r"\b(general graardor|graardor|k'?ril|tsutsaroth|zilyana|kree'?arra|kalphite queen|dagannoth (?:prime|rex|supreme|"
    r"kings?)|giant mole|chaos elemental|corporeal beast|bosses|boss)\b",
    re.IGNORECASE,
)
SKILLS = {
    "Woodcutting": re.compile(r"\b(woodcutting|chop\w*|logs?)\b", re.IGNORECASE),
    "Mining": re.compile(r"\b(mining|mine|ores?)\b", re.IGNORECASE),
    "Fishing": re.compile(r"\b(fishing|fish)\b", re.IGNORECASE),
}
KBD_LAIR = (2256, 4680, 2287, 4711)  # x0, y0, x1, y1 on floor 0: where bram died 13 times


def in_wilderness(x: Any, y: Any) -> bool:
    """The Wilderness above ground, from its ditch north (the world's travel planner's box, nav/Danger.kt)."""
    return isinstance(x, int) and isinstance(y, int) and 2944 <= x <= 3392 and 3525 <= y <= 3967


@dataclass(frozen=True)
class Activity:
    kind: str = "combat"  # combat, dragon, boss, skill
    what: str = ""  # the dragon or boss named, or the skill
    wilderness: bool = False

    @property
    def deadly(self) -> bool:
        """A death here is likely and costs what is carried: a dragon, a boss, the Wilderness."""
        return self.kind in ("dragon", "boss") or self.wilderness

    def text(self) -> str:
        return f"for {self.what or 'combat'}" + (" in the Wilderness" if self.wilderness else "")


COMBAT = Activity()


def in_lair(x: Any, y: Any, z: Any) -> bool:
    """The King Black Dragon's lair."""
    return (
        isinstance(x, int)
        and isinstance(y, int)
        and z == 0
        and KBD_LAIR[0] <= x <= KBD_LAIR[2]
        and (KBD_LAIR[1] <= y <= KBD_LAIR[3])
    )


def detect(goal: str, at: tuple[Any, Any, Any] | None = None, dragon_lately: bool = False) -> Activity:
    """The activity from the goal's words (what it is about to do) and its tile (what it is doing): a dragon by name
    or in the King Black Dragon's lair, then a gathering skill, then a dragon it was at lately (`dragon_lately`: a goal
    that names only bosses is still a dragon trip when the dragon is the boss it goes back to: bram's "kill every boss"
    read as a boss had him trade his anti-dragon shield for a kiteshield), then a boss, else combat; the
    Wilderness by tile or by name."""
    x, y, z = at or (None, None, None)
    wild = in_wilderness(x, y) or "wilderness" in goal.lower()
    if m := DRAGON.search(goal):
        name = "the King Black Dragon" if m.group(1).lower() in ("kbd", "king black dragon") else m.group(1)
        return Activity("dragon", name, wild)
    if in_lair(x, y, z):
        return Activity("dragon", "the King Black Dragon", wild)
    for skill, pattern in SKILLS.items():
        if pattern.search(goal):
            return Activity("skill", skill, wild)
    if dragon_lately:
        return Activity("dragon", "the King Black Dragon", wild)
    if m := BOSS.search(goal):
        return Activity("boss", m.group(1), wild)
    return Activity("combat", "", wild)
