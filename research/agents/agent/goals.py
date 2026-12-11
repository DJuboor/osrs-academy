"""Goals: what the model is told, and the check that decides success from an `observe` snapshot.

A goal is a pure function of the observation, never of the model's claims, so an episode's score is
something a trainer can trust. Add goals here; `osagent --goal <name>`.
"""

from __future__ import annotations

import hashlib
import json
from collections.abc import Callable
from dataclasses import dataclass, field
from typing import Any

VARP_COOKS_ASSISTANT = 29
COOKS_ASSISTANT_COMPLETE = 2


@dataclass(frozen=True)
class Goal:
    name: str
    prompt: str
    done: Callable[[dict[str, Any]], bool]
    score: Callable[[dict[str, Any]], float]
    varps: list[int] = field(default_factory=list)
    start: dict[str, Any] = field(
        default_factory=dict
    )  # a `setup` fixture applied after login: a fixed start state


def version(goal: Goal) -> str:
    """A sum of what a goal asks and where it starts, recorded with each result (P2): two results compare only when
    their goals' versions agree. The check and the score are code, and code_sum covers them."""
    return hashlib.sha256(
        json.dumps([goal.name, goal.prompt, goal.start, goal.varps], sort_keys=True).encode()
    ).hexdigest()[:12]


def _skill(obs: dict[str, Any], name: str) -> dict[str, Any]:
    return obs.get("skills", {}).get(name, {"level": 1, "max": 1, "xp": 0})


def skill_level(name: str, level: int) -> Goal:
    return Goal(
        name=f"{name.lower()}-{level}",
        prompt=f"Reach {name} level {level} (currently shown in your stats).",
        done=lambda obs: _skill(obs, name)["max"] >= level,
        score=lambda obs: float(_skill(obs, name)["xp"]),
    )


def cooks_assistant() -> Goal:
    def progress(obs: dict[str, Any]) -> int:
        return int(obs.get("varpValues", {}).get(str(VARP_COOKS_ASSISTANT), 0))

    return Goal(
        name="cooks-assistant",
        prompt="Complete the quest Cook's Assistant.",
        done=lambda obs: progress(obs) >= COOKS_ASSISTANT_COMPLETE,
        score=lambda obs: float(progress(obs)),
        varps=[VARP_COOKS_ASSISTANT],
    )


def woodcutting_xp() -> Goal:
    """A throughput task for the bench: Woodcutting XP gained by the horizon, from a fixed fresh start. It never ends
    early, so every arm runs the same clock (the RuneBench task, where a team can only win through a supply chain)."""
    return Goal(
        name="wc-xp",
        prompt="Gain as much Woodcutting XP as you can before the time runs out.",
        done=lambda obs: False,
        score=lambda obs: float(_skill(obs, "Woodcutting")["xp"]),
        start={
            "x": 3222,
            "y": 3218,
            "z": 0,
            "stats": {"Woodcutting": 1},
            "inventory": [{"item": "Bronze axe"}, {"item": "Coins", "count": 25}],
            "equipment": [],
            "bank": [],
        },
    )


GOALS: dict[str, Callable[[], Goal]] = {
    "woodcutting-10": lambda: skill_level("Woodcutting", 10),
    "woodcutting-20": lambda: skill_level("Woodcutting", 20),
    "fishing-10": lambda: skill_level("Fishing", 10),
    "mining-10": lambda: skill_level("Mining", 10),
    "cooks-assistant": cooks_assistant,
    "wc-xp": woodcutting_xp,
}


def get(name: str) -> Goal:
    try:
        return GOALS[name]()
    except KeyError:
        raise SystemExit(f"unknown goal {name!r}; known: {', '.join(sorted(GOALS))}") from None


def copilot(text: str) -> Goal:
    """A co-pilot task is the owner's own words; it ends when they stop it or the agent finishes, never by a check."""
    # one line of at most 500 characters: the text is data in the prompt, and cannot open a section of its own there
    return Goal(
        name="copilot", prompt=" ".join(text.split())[:500], done=lambda obs: False, score=lambda obs: 0.0
    )
