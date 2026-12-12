"""characters/<name>/character.yaml: who a character is. Its owner edits this; the daemon only reads it."""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

import yaml

from agent.cfg import _substitute, cfg_get

# the agent layer's port per world (7790 + world id): dev is world 7, the bench; express is world 6, the human world;
# beta is Beta, world 9 (no residents)
WORLD_PORTS = {"dev": 7797, "express": 7796, "beta": 7799}


def world_url(world: str) -> str:
    """A world's agent layer: its own address if config.yaml gives one (worlds.urls, OSRS_MCP_URL_<WORLD>), else its
    port on the machine config.yaml names (worlds.host, OSRS_WORLD_HOST)."""
    own = (cfg_get("worlds", "urls", None) or {}).get(world)
    return own or f"http://{cfg_get('worlds', 'host', 'localhost')}:{WORLD_PORTS[world]}/mcp"


WORLD_URLS = {w: world_url(w) for w in ("dev", "express")}  # where a resident can live
# seconds per game tick: the dev world 100 ms and Express 400 ms (its TICK_MS)
WORLD_TICK_S = {"dev": 0.1, "express": 0.4}
NAME_RE = re.compile(r"^[a-z0-9][a-z0-9 ]{0,11}$")
ROLE_RE = re.compile(r"^[a-z]{1,8}$")
MAX_OWNER_WITH_ALTS = 5


def _own_password(name: str) -> str | None:
    """A character's own password from resident.passwords ("bram:secret1,pip:secret2"; OSRS_PASSWORDS), kept out of the repo."""
    pairs = str(cfg_get("resident", "passwords", "") or "").split(",")
    return dict(p.split(":", 1) for p in pairs if ":" in p).get(name)


class ConfigError(ValueError):
    pass


def check_alts(name: str, max_alts: int, roles: list[str]) -> None:
    """Alts are named '<owner> <role><n>' within the game's 12 characters: an owner with alts has a short name, and each
    role is a word of letters that fits beside it. The account's own limits (50 characters, 15 new a day) are the
    world's, which refuses the login that would make one more."""
    if not max_alts:
        return
    if len(name) > MAX_OWNER_WITH_ALTS:
        raise ConfigError(
            f"{name!r}: a character with alts needs a name of at most {MAX_OWNER_WITH_ALTS} chars "
            f"(alts are named '<owner> <role><n>' within 12 chars)"
        )
    for role in roles:
        if not ROLE_RE.match(role) or not NAME_RE.match(f"{name} {role}{max_alts}"):
            room = 12 - len(name) - 1 - len(str(max_alts))
            raise ConfigError(
                f"{name!r}: alt role {role!r} must be 1-{min(8, room)} letters (alts are '{name} <role><n>')"
            )


@dataclass
class CharacterConfig:
    name: str
    password: str
    world: str
    persona: str
    standing_goals: str
    owners: list[str] = field(default_factory=list)
    thinking: bool = False
    # the compact prompt for small local models: each call a fresh prompt (the goal step, the state as text, notes
    # recalled for the moment, the last steps) instead of the rolling conversation
    compact: bool = False
    # this character's own model endpoint and name; empty: config.yaml's llm.base_url and llm.model
    llm_url: str = ""
    llm_model: str = ""
    max_tokens: int = 1200
    temperature: float = 0.3
    max_alts: int = 0
    tools_drop: list[str] = field(
        default_factory=list
    )  # tools this character is not offered (the bench's arms)
    alt_roles: list[str] = field(default_factory=list)
    alt_budget_s: int = 3600
    tokens_per_hour: int = 300_000
    check_every_s: int = 600
    review_every_s: int = 1800  # the account review (gaps, the scorecard); 0 turns it off
    stall_checks: int = 3  # progress checks without measured progress before a goal is re-planned
    max_replans: int = 3  # plans of one goal-tree node before it fails
    step_max_minutes: int = (
        30  # a step open this long is closed for now and its parent re-plans: keep on, or do something new
    )
    idle_wait_s: int = 90
    max_steps_per_turn: int = 40
    # the conversation the model sees, in characters: a resident runs for hours, so this is far below the episode
    # runner's; it is what the input tokens per call (and so the cost and the worlds' host's capacity) scale with
    context_max_chars: int = 160_000
    # long objectives the owner set (text, optional check): seeded once into the goal tree as owner roots
    objectives: list[dict[str, Any]] = field(default_factory=list)
    traits: dict[str, str] = field(
        default_factory=dict
    )  # temperament, talkativeness, risk, humour, cares about ...
    dir: Path = Path(".")
    # a world that is not one of the stack's (a player's own agent: osrs-agent): its MCP and its tick
    url: str = ""
    tick: float = 0.0

    @property
    def mcp_url(self) -> str:
        return self.url or WORLD_URLS[self.world]

    @property
    def tick_s(self) -> float:
        return self.tick or WORLD_TICK_S[self.world]


def load_character(path: Path) -> CharacterConfig:
    """Parse one character.yaml; `${VAR:-default}` reads the environment (for passwords)."""
    raw: dict[str, Any] = yaml.safe_load(_substitute(path.read_text())) or {}
    name = str(raw.get("name", "")).strip().lower()
    if not NAME_RE.match(name):
        raise ConfigError(f"{path}: name {name!r} must be 1-12 chars of a-z, 0-9 and space")
    world = str(raw.get("world", "dev")).strip()
    if world not in WORLD_URLS:
        raise ConfigError(f"{path}: world must be one of {sorted(WORLD_URLS)}, not {world!r}")
    model = raw.get("model") or {}
    alts = raw.get("alts") or {}
    limits = raw.get("limits") or {}
    max_alts = int(alts.get("max", 0))
    roles = [str(r).strip().lower() for r in (alts.get("roles") or [])]
    try:
        check_alts(name, max_alts, roles)
    except ConfigError as e:
        raise ConfigError(f"{path}: {e}") from None
    return CharacterConfig(
        name=name,
        password=str(raw.get("password") or _own_password(name) or cfg_get("episode", "player_password")),
        world=world,
        persona=str(raw.get("persona", "")).strip(),
        traits={str(k): str(v).strip() for k, v in (raw.get("traits") or {}).items()},
        standing_goals=str(raw.get("standing_goals", "")).strip(),
        tools_drop=[str(t) for t in raw.get("tools_drop") or []],
        owners=[str(o).strip().lower() for o in (raw.get("owners") or [])],
        thinking=bool(model.get("thinking", False)),
        compact=bool(model.get("compact", False)),
        llm_url=str(model.get("url") or ""),
        llm_model=str(model.get("model") or ""),
        max_tokens=int(model.get("max_tokens", 1200)),
        temperature=float(model.get("temperature", 0.3)),
        max_alts=max_alts,
        alt_roles=roles,
        alt_budget_s=int(alts.get("budget_s", 3600)),
        tokens_per_hour=int(limits.get("tokens_per_hour", 300_000)),
        check_every_s=int(limits.get("check_every_s", 600)),
        review_every_s=int(limits.get("review_every_s", 1800)),
        stall_checks=int(limits.get("stall_checks", 3)),
        step_max_minutes=int(limits.get("step_max_minutes", 30)),
        max_replans=int(limits.get("max_replans", 3)),
        idle_wait_s=int(limits.get("idle_wait_s", 90)),
        max_steps_per_turn=int(limits.get("max_steps_per_turn", 40)),
        context_max_chars=int(limits.get("context_max_chars", 160_000)),
        objectives=[o if isinstance(o, dict) else {"text": str(o)} for o in (raw.get("objectives") or [])],
        dir=path.parent,
    )


def discover(characters_dir: Path) -> list[CharacterConfig]:
    """Every characters/*/character.yaml. Two with the same name is a configuration error, not a race."""
    found: list[CharacterConfig] = []
    for path in sorted(characters_dir.glob("*/character.yaml")):
        found.append(load_character(path))
    seen: dict[str, Path] = {}
    for c in found:
        if c.name in seen:
            raise ConfigError(f"two characters named {c.name!r}: {seen[c.name]} and {c.dir}")
        seen[c.name] = c.dir
    return found
