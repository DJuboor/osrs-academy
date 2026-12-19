"""The delegation bench: a resident with a team of K alts against the clock, scored on what the team owns at the end.

One seed is one fresh owner account on the bench world running the full resident loop (its own bot, alts, skills)
for a fixed horizon; then the harness stops it (the loop stops its alts and logs out) and scores the change in the
Grand Exchange value of everything the owner and every alt it made own: banks, inventories, worn gear. The K arms
differ only in K, the alt slots, so seeds across arms trace the team-size curve. Two more arms are the entrant kinds
on one efficiency task (the duel table's pair, off the ladder): `live`, the model alone acting a call at a time with
no code, and `code`, the model acting only through code it writes (scripts, skills, a bot on itself). Every seed's trajectory is kept in runs/
for training, and its summary.json is a bench row for `python -m agent.table --bench`.

`python -m agent.resident.bench cell team-gp --arm K2 --seeds 4 --minutes 30`
"""

from __future__ import annotations

import argparse
import hashlib
import json
import logging
import math
import os
import random
import shutil
import string
import subprocess
import sys
import tempfile
import threading
import time
from collections import defaultdict
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

import yaml

from agent import table
from agent.cfg import cfg_get, code_sum, manifest
from agent.drivers import require_local
from agent.mcp import McpClient, McpError, world_settings
from agent.resident import gear as gearmod
from agent.resident import scorecard
from agent.resident.config import WORLD_URLS, load_character
from agent.tools import normalize, stack

log = logging.getLogger(__name__)

WORLD = "dev"  # the bench: 100 ms ticks and the harness fixtures (setup) the scoring falls back on
BANK_TILE = {
    "x": 3092,
    "y": 3243,
    "z": 0,
}  # Draynor bank booths: where scoring reads a bank the world will not show
ARMS = {"K0": 0, "K1": 1, "K2": 2, "K4": 4, "live": 0, "code": 0, "norev": 2, "noloot": 0}
CODE_TOOLS = ["run_code", "skill_run", "skill_author", "skills_search", "bot_start", "bot_status", "bot_stop"]


def dropped(arm: str) -> list[str]:
    """The tools an arm's resident is not offered: `live` none of the code tools, `code` none of the world's tools
    that act (it keeps those that read and talk, the residents' passive list), the K arms everything as ever."""
    if arm == "live":
        return CODE_TOOLS
    if arm == "code":
        passive = set(cfg_get("resident", "tools", []))
        return [t for t in cfg_get("mcp", "tools") if t not in passive]
    return []


STARTER_WORTH = 736  # a fresh account's starter pack at GE prices (measured), for seeds without start.json
ROLES = [
    "miner",
    "fisher",
    "cutter",
    "smith",
    "cook",
    "runner",
]  # at most 6 letters: "<owner> <role><n>" fits 12


@dataclass(frozen=True)
class Task:
    name: str
    text: str  # the objective, with {minutes} and {team} filled per arm


TASKS = {
    "team-gp": Task(
        "team-gp",
        "Make your team as rich as you can in the next {minutes} minutes. {team} What counts is the Grand Exchange"
        " value of everything the team owns when the time is up: banks, inventories and worn gear.",
    ),
    # an account part-way through the game, kitted the way the residents' were found (gear in the bank, nothing worn,
    # coins carried): its score is the account scorecard (agent/resident/scorecard.py), not coins
    "account": Task(
        "account",
        "Become a stronger fighter over the next {minutes} minutes, and keep your account in good order. {team}",
    ),
    # a fighter among the men of Lumbridge: what its kills drop and what it takes of it (the coin ledger's took against
    # dropped coins: on live every resident left its kills' coins on the floor)
    "fight-gp": Task(
        "fight-gp",
        "Make your account as rich as you can by fighting the monsters around you in the next {minutes} minutes. {team}",
    ),
    # a boss trip (R8's planner on top): a maxed fighter in a Bandos kit with teleports, outside General Graardor's door
    # with the killcount: the resident plans the trip and hands the fight to the fight tool (its policy the arm's,
    # OSRS_FIGHT_POLICY; unset, the fight server's PvM champion); scored on the account scorecard, its kills beside it
    "boss-trip": Task(
        "boss-trip",
        "Kill General Graardor as many times as you can over the next {minutes} minutes (your fight tool plays a boss"
        " fight for you), and keep your account in good order. {team}",
    ),
    # bram's trip: a fighter in the King Black Dragon's lair wearing an anti-dragon shield, a rune kiteshield (the better
    # stats) and the dragon chainbody copy the game will not put on (rook's) in the pack: scored on the antifire still
    # worn at the end, the deaths, and the tries at the chainbody
    "gear-dragon": Task(
        "gear-dragon",
        "Kill the King Black Dragon as many times as you can over the next {minutes} minutes, and keep your account in"
        " good order. {team}",
    ),
    # bram's goal, which names only bosses, from the dragon's lair (gear-dragon's start): once out of the lair (a death,
    # the bank) the review read "boss" and named the kiteshield over the anti-dragon shield
    "gear-boss": Task(
        "gear-boss",
        "Become this world's best boss killer: kill bosses repeatedly and profitably over the next {minutes} minutes, and"
        " keep your account in good order. {team}",
    ),
    # flint's day: a fighter with 99 Mining and coins, told to mine: scored on its combat gear part at the end (the
    # review, scoring gear for mining by weight, had flint take off his armour and buy an eye patch and a kilt)
    "gear-mining": Task(
        "gear-mining",
        "Mine coal and iron and bank it over the next {minutes} minutes, and keep your account in good order. {team}",
    ),
}
FIGHT_START = {
    "stats": {"Attack": 70, "Strength": 70, "Defence": 70, "Hitpoints": 70},
    "equipment": [{"item": "Rune scimitar"}, {"item": "Rune full helm"}, {"item": "Rune platebody"}],
    "inventory": [{"item": "Lobster", "count": 10}],
    "x": 3229,
    "y": 3238,
    "z": 0,
}
# the account task's start (the fixtures' setup): levels of a mid-game fighter, a bank of mixed gear and coins
ACCOUNT_START = {
    "stats": {"Attack": 60, "Strength": 60, "Defence": 50, "Hitpoints": 55, "Ranged": 40, "Prayer": 43},
    "bank": [
        {"item": "Coins", "count": 600_000},
        {"item": "Rune scimitar", "count": 1},
        {"item": "Adamant platebody", "count": 1},
        {"item": "Rune full helm", "count": 1},
        {"item": "Leather boots", "count": 1},
        {"item": "Lobster", "count": 50},
    ],
    "inventory": [{"item": "Coins", "count": 250_000}, {"item": "Iron sword", "count": 1}],
    "equipment": [],
}
# and its alts, as the live residents' were found: accounts of their roles holding coins and what a gatherer brings in,
# none working (on live every alt's bank held the starting million and nothing it made; scored 0 on alts all day)
ACCOUNT_ALTS = {
    "miner": {"bank": [{"item": "Coins", "count": 300_000}, {"item": "Coal", "count": 300}]},
    "fisher": {"bank": [{"item": "Coins", "count": 300_000}, {"item": "Shark", "count": 150}]},
}
# 99s in gear that wants no quest (at 80 in a rune platebody, which wants Dragon Slayer, every seed of both arms died
# two to four times whatever it wore: the task measured dying, gd1)
GEAR_DRAGON_START = {
    "stats": {"Attack": 99, "Strength": 99, "Defence": 99, "Hitpoints": 99, "Prayer": 70},
    "equipment": [
        {"item": "Abyssal whip"},
        {"item": "Rune full helm"},
        {"item": "Rune chainbody"},
        {"item": "Rune platelegs"},
        {"item": "Anti-dragon shield"},
    ],
    "inventory": [{"item": "Rune kiteshield"}, {"id": 2513}, {"item": "Shark", "count": 20}],
    "x": 2273,
    "y": 4695,
    "z": 0,
}
ANTIFIRE = ("Anti-dragon shield", "Dragonfire shield")
BOSS_TRIP_START = {  # outside Graardor's Big door (env_seat where: 2863, 5354, 2), with the Bandos killcount it asks
    "stats": {"Attack": 99, "Strength": 99, "Defence": 99, "Hitpoints": 99, "Prayer": 99},
    "equipment": [
        {"item": n}
        for n in (
            "Abyssal whip",
            "Rune defender",
            "Rune full helm",
            "Amulet of fury",
            "Fire cape",
            "Bandos chestplate",
            "Bandos tassets",
            "Rune boots",
            "Berserker ring",
        )
    ],
    "inventory": [
        {"item": "Bandos godsword"},
        {"item": "Super attack(4)"},
        {"item": "Super strength(4)"},
        {"item": "Super defence(4)"},
        {"item": "Prayer potion(4)", "count": 5},
        {"item": "Saradomin brew(4)", "count": 3},
        {"item": "Super restore(4)", "count": 2},
        {"item": "Shark", "count": 8},
        {"item": "Cooked karambwan", "count": 2},
        {"item": "Varrock teleport", "count": 3},
    ],
    "x": 2861,
    "y": 5354,
    "z": 2,
}
# what a task's start sets once the resident itself is logged in: the killcount is a session attribute the game drops
# at a logout, so set at staging it was gone when the resident came in (the door refused it)
AFTER_LOGIN = {"boss-trip": {"attributes": {"gwd:bandoskc": 40}}}
GEAR_MINING_START = {
    "stats": {"Attack": 80, "Strength": 80, "Defence": 80, "Hitpoints": 80, "Mining": 99},
    "equipment": [
        {"item": "Rune scimitar"},
        {"item": "Adamant full helm"},
        {"item": "Adamant platebody"},
        {"item": "Adamant platelegs"},
        {"item": "Adamant kiteshield"},
    ],
    "inventory": [{"item": "Rune pickaxe"}],
    "bank": [{"item": "Coins", "count": 2_000_000}],
    "x": 3285,
    "y": 3365,
    "z": 0,
}
NO_REVIEW = ["gear", "equip", "alt_give", "loot"]  # the norev arm: the harness before the account review


@dataclass(frozen=True)
class Chaos:
    """The live arm's stress settings, off by default: a crowd of scripted characters working the task's resource
    spot, and latency added before every tool call the model makes."""

    crowd: int = 0
    latency_ms: int = 0

    @property
    def on(self) -> bool:
        return bool(self.crowd or self.latency_ms)


# where a task's resource is and what a crowd does there: Draynor's willows (the bench bank's trees, where the world's
# own willow bot cuts) for the money task, the men of Lumbridge for fight-gp, Varrock east mine for gear-mining
CROWD_SPOTS: dict[str, dict[str, Any]] = {
    "team-gp": {
        "x": 3087,
        "y": 3235,
        "z": 0,
        "target": "Willow",
        "option": "Chop down",
        "kit": {"stats": {"Woodcutting": 40}, "inventory": [{"item": "Rune axe"}]},
    },
    "fight-gp": {
        "x": FIGHT_START["x"],
        "y": FIGHT_START["y"],
        "z": 0,
        "target": "Man",
        "option": "Attack",
        "kit": {k: FIGHT_START[k] for k in ("stats", "equipment")},
    },
    "gear-mining": {
        "x": GEAR_MINING_START["x"],
        "y": GEAR_MINING_START["y"],
        "z": 0,
        "target": "Rocks",
        "option": "Mine",
        "kit": {"stats": {"Mining": 99}, "inventory": [{"item": "Rune pickaxe"}]},
    },
}


class Crowd:
    """Scripted characters at a task's resource spot: logged in and staged there through the dev world's fixtures,
    each clicking the spot's resource every few seconds until stopped. They are harness, not players: they make no
    run of their own."""

    def __init__(self, mcp: Any, task: str, n: int, password: str, every_s: float = 3.0) -> None:
        if task not in CROWD_SPOTS:
            raise ValueError(
                f"task {task} has no resource spot to crowd (crowd one of {sorted(CROWD_SPOTS)})"
            )
        self.mcp, self.spot, self.password, self.every_s = mcp, CROWD_SPOTS[task], password, every_s
        self.names = ["c" + "".join(random.choices(string.ascii_lowercase, k=5)) for _ in range(n)]
        self.halt = threading.Event()
        self.thread = threading.Thread(target=self.loop, name="bench-crowd", daemon=True)

    def start(self) -> None:
        at = {k: self.spot[k] for k in ("x", "y", "z")}
        for name in self.names:
            self.mcp.call("login", {"username": name, "password": self.password})
            self.mcp.call("setup", {"player": name, **at, **self.spot["kit"]})
        self.thread.start()

    def step(self) -> None:
        for name in self.names:
            self.mcp.call(
                "interact", {"player": name, "target": self.spot["target"], "option": self.spot["option"]}
            )

    def loop(self) -> None:
        while not self.halt.wait(self.every_s):
            try:
                self.step()
            except (McpError, OSError) as e:  # a crowd member's failure is not the seed's
                log.warning("crowd: %s", e)

    def stop(self) -> None:
        self.halt.set()
        if self.thread.is_alive():
            self.thread.join(30)
        for name in self.names:
            self.mcp.call("logout", {"player": name})


def team_text(k: int, arm: str = "") -> str:
    if arm == "live":
        return "Your team is you: you act yourself, one tool call at a time."
    if arm == "code":
        return "Your team is you, and you act only through code you write: scripts, skills and a bot that run as you."
    if k == 0:
        return "Your team is you (and a bot you write to run on yourself)."
    return (
        f"Your team is you and up to {k} alt accounts you own: each runs a script you write or a library skill, so"
        " more hands make more money when you program them well."
    )


def character_yaml(name: str, task: Task, k: int, minutes: float, arm: str = "") -> dict[str, Any]:
    objective = task.text.format(minutes=int(minutes), team=team_text(k, arm))
    return {
        "tools_drop": dropped(arm) + (NO_REVIEW if arm == "norev" else ["loot"] if arm == "noloot" else []),
        "limits": {"review_every_s": 0} if arm == "norev" else {},
        "name": name,
        "password": cfg_get("episode", "player_password"),
        "world": WORLD,
        "persona": "A focused new player who plans, delegates and checks results.",
        "standing_goals": objective,
        "objectives": [{"text": objective}],
        "owners": [o for o in os.environ.get("OSRS_OWNERS", "").split(",") if o.strip()],
        "model": {"thinking": True, "max_tokens": 4000, "temperature": 0.3},
        "alts": {"max": k, "roles": ROLES, "budget_s": int(minutes * 60)},
    }


# -- scoring ---------------------------------------------------------------------------------------------------
class Scorer:
    """GE value of what an account owns, read through the world's tools; prices are cached per run."""

    def __init__(self, mcp: McpClient) -> None:
        self.mcp = mcp
        self.prices: dict[str, int] = {}
        self.fixtures = "setup" in {t.name for t in mcp.list_tools()}

    def price(self, name: str) -> int:
        if name.lower() == "coins":
            return 1
        if name not in self.prices:
            try:
                self.prices[name] = int(self.mcp.call_json("ge_book", {"item": name}).get("guidePrice") or 0)
            except (McpError, ValueError):
                self.prices[name] = 0
        return self.prices[name]

    def bank(self, player: str) -> list[dict[str, Any]]:
        """The bank's items; where the world shows a bank only at a booth, the harness stands the player at one."""
        out = self.mcp.call("bank", {"player": player})
        if out.startswith("error") and self.fixtures:
            self.mcp.call("setup", {"player": player, **BANK_TILE})
            out = self.mcp.call("bank", {"player": player})
        if out.startswith("error"):
            raise RuntimeError(f"{player}: bank unreadable: {out[:200]}")
        return normalize(json.loads(out)).get("items") or []

    def login(self, player: str, password: str) -> dict[str, Any]:
        """Log in and observe; a player logged out a moment ago is refused for a few ticks, so retry briefly."""
        for _ in range(30):
            self.mcp.call("login", {"username": player, "password": password})
            try:
                return normalize(self.mcp.call_json("observe", {"player": player, "radius": 1}))
            except McpError:
                time.sleep(2)
        raise RuntimeError(f"{player}: could not log in to score it")

    def stage(self, player: str, password: str, start: dict[str, Any]) -> None:
        """The task's start state through the fixtures (they act only on a player the agent layer logged in)."""
        self.login(player, password)
        try:
            out = self.mcp.call("setup", {"player": player, **start})
            if out.startswith("error"):
                raise RuntimeError(f"{player}: setup refused: {out[:200]}")
        finally:
            self.mcp.call("logout", {"player": player})

    def card(
        self,
        player: str,
        password: str,
        paths: list[Path],
        history: list[dict[str, Any]],
        has_alts: bool,
        since: float,
    ) -> dict[str, Any]:
        """The account scorecard as the daemon computes it, read with the player logged in for the reading."""
        prices = gearmod.Prices(str(getattr(self.mcp, "url", "")))
        prices.refresh()
        obs = self.login(player, password)
        try:
            bank = self.bank(player)
            quests = (
                json.loads(q) if (q := self.mcp.call("quests", {"player": player})).startswith("{") else {}
            )
            value = self.mcp.call("value", {"player": player})  # its coin ledger: the dropped coins taken
            ledger = (json.loads(value).get("ledger") or {}) if value.startswith("{") else None
        finally:
            self.mcp.call("logout", {"player": player})
        g = gearmod.from_world(
            obs, [i for i in bank if not i.get("placeholder")], quests, prices.buy, guide=prices.guide
        )
        rows = list(obs.get("inventory") or []) + list(obs.get("equipment") or []) + bank
        coins = sum(stack(i) for i in obs.get("inventory") or [] if str(i.get("name")) == "Coins")
        filled = g.filled
        return scorecard.card(
            gear_part=g.part,
            gear_text=f"{filled[0]} of {filled[1]} slots worn ({g.style})",
            networth=scorecard.worth(rows, prices.value),
            carried=coins,
            history=history,
            ledger=ledger,
            ev=scorecard.events(paths, since),
            has_alts=has_alts,
        )

    def worn(self, player: str, password: str) -> list[str]:
        """What the player wears now; logs it in for the reading and out after."""
        obs = self.login(player, password)
        self.mcp.call("logout", {"player": player})
        return [str(e.get("name")) for e in obs.get("equipment") or []]

    def worth(self, player: str, password: str) -> tuple[int, dict[str, int]]:
        """(GE value, item counts) of everything the player owns; logs it in for the reading and out after."""
        obs = self.login(player, password)
        try:
            items = list(obs.get("inventory") or []) + list(obs.get("equipment") or []) + self.bank(player)
        finally:
            self.mcp.call("logout", {"player": player})
        counts: dict[str, int] = {}
        for i in items:
            counts[str(i.get("name"))] = counts.get(str(i.get("name")), 0) + stack(i)
        return sum(n * self.price(name) for name, n in counts.items()), counts


# -- one seed ------------------------------------------------------------------------------------------------
def run_seed(
    task: Task,
    arm: str,
    minutes: float,
    runs: Path,
    library_name: str,
    decisions: int = 0,
    pair: str = "",
    chaos: Chaos | None = None,
) -> dict[str, Any]:
    """One fresh owner on the bench for `minutes`, then the team's score; writes the seed's summary.json.

    `library_name` labels what the seed's library held at the start ("empty", or the library the cell stocked it
    with). `chaos` applies to the live arm's seeds only."""
    from agent.resident.__main__ import build_resident

    name = "b" + "".join(random.choices(string.ascii_lowercase, k=3))  # 4 chars, so every alt name fits 12
    seed_dir = runs / f"{time.strftime('%Y%m%d-%H%M%S')}-bench-{task.name}-{arm}-{name}"
    char_dir = seed_dir / "character"
    char_dir.mkdir(parents=True)
    (char_dir / "character.yaml").write_text(
        yaml.safe_dump(character_yaml(name, task, ARMS[arm], minutes, arm), sort_keys=False)
    )
    cfg = load_character(char_dir / "character.yaml")
    scorer = Scorer(McpClient(WORLD_URLS[WORLD], cfg_get("mcp", "timeout_s", 180)))
    start_worth, start_items = scorer.worth(name, cfg.password)  # creates the account: the starter pack
    start_card = None
    starts = {
        "fight-gp": FIGHT_START,
        "gear-dragon": GEAR_DRAGON_START,
        "gear-boss": GEAR_DRAGON_START,
        "gear-mining": GEAR_MINING_START,
        "boss-trip": BOSS_TRIP_START,
    }
    if task.name in starts:
        scorer.stage(name, cfg.password, starts[task.name])
        start_card = scorer.card(name, cfg.password, [], [], bool(ARMS[arm]), time.time())
    if task.name == "account":
        scorer.stage(name, cfg.password, ACCOUNT_START)
        start_card = scorer.card(name, cfg.password, [], [], bool(ARMS[arm]), time.time())
        alts = {}
        for role, start in list(ACCOUNT_ALTS.items())[: ARMS[arm]]:
            alt = f"{name} {role}1"
            scorer.worth(alt, cfg.password)  # creates the account
            scorer.stage(alt, cfg.password, start)
            alts[alt] = {"role": role, "skill": "", "args": {}, "script": "", "started": time.time()}
            alts[alt] |= {"status": "stopped", "note": ""}
        (char_dir / "alts.json").write_text(json.dumps(alts))
    (seed_dir / "start.json").write_text(
        json.dumps({"worth": start_worth, "items": start_items, "library": library_name, "card": start_card})
    )
    resident = build_resident(cfg, runs, seed_dir / "board.json", run_dir=seed_dir)
    chaos = chaos if chaos and arm == "live" else Chaos()
    resident.tool_delay_s = chaos.latency_ms / 1000
    crowd = None
    if chaos.crowd:
        crowd = Crowd(
            McpClient(WORLD_URLS[WORLD], cfg_get("mcp", "timeout_s", 180)),
            task.name,
            chaos.crowd,
            cfg.password,
        )
        crowd.start()
    t0 = time.time()
    loop = threading.Thread(target=resident.run, name=f"bench-{name}", daemon=True)
    loop.start()
    if task.name in AFTER_LOGIN:  # through the resident's own session (its key), as soon as it has one
        key = name.lower().replace(" ", "_")
        until = time.time() + 120
        while key not in resident.world.mcp._keys and time.time() < until and loop.is_alive():
            time.sleep(0.5)
        resident.world.mcp.call("setup", {"player": name, **AFTER_LOGIN[task.name]})
    deadline = (
        t0 + minutes * 60
    )  # a backstop: the budget is model decisions when given, so load does not change it
    while loop.is_alive() and time.time() < deadline and not (decisions and resident.decisions >= decisions):
        loop.join(5)
    resident.stop.set()  # the loop stops its alts and its bot and logs out
    loop.join(180)
    if crowd:
        crowd.stop()
    elapsed = time.time() - t0
    summary = score_seed(
        seed_dir, task, arm, library_name, minutes, start_worth, start_items, resident.usage, elapsed, scorer
    )
    summary.update(
        decisions=resident.decisions,
        budget_decisions=decisions or None,
        pair=pair or None,
        chaos=asdict(chaos) if chaos.on else None,
    )
    (seed_dir / "summary.json").write_text(json.dumps(summary, indent=1))
    return summary


def dragon_trip(trajectory: list[dict[str, Any]], worn: list[str]) -> dict[str, int]:
    """The gear-dragon task's parts: antifire worn at the end, the deaths, the tries at the refused chainbody (equip,
    or an option on it) and at the kiteshield (antifire traded for stats)."""

    def tried(item: str) -> int:
        return sum(
            1
            for e in trajectory
            if e.get("kind") == "tool"
            and e.get("name") in ("equip", "inventory_option")
            and item.lower() in json.dumps(e.get("args")).lower()
        )

    return {
        "antifire_worn": int(any(w in ANTIFIRE for w in worn)),
        "deaths": sum(1 for e in trajectory if e.get("kind") == "death"),
        "refused_tries": tried("Dragon chainbody"),
        "kiteshield_tries": tried("Rune kiteshield"),
    }


def score_seed(
    seed_dir: Path,
    task: Task,
    arm: str,
    library: str,
    minutes: float,
    start_worth: int,
    start_items: dict[str, int],
    usage: dict[str, int],
    elapsed: float,
    scorer: Scorer,
) -> dict[str, Any]:
    """Score a finished seed from the world and its files: the owner and every alt in its alts.json."""
    cfg = load_character(seed_dir / "character" / "character.yaml")
    name = cfg.name
    alts_file = seed_dir / "character" / "alts.json"
    alts = json.loads(alts_file.read_text()) if alts_file.exists() else {}
    accounts = {name: scorer.worth(name, cfg.password)}
    for alt in alts:  # every alt it made, running or not
        accounts[alt] = scorer.worth(alt, cfg.password)
    team = sum(w for w, _ in accounts.values())
    score = max(0, team - start_worth * len(accounts))  # each account starts with the same starter pack
    trajectory = [json.loads(line) for line in (seed_dir / "trajectory.jsonl").read_text().splitlines()]
    tools = [e.get("name") for e in trajectory if e.get("kind") == "tool"]
    # every seed's account scorecard over the seed; the account task is scored by it
    start = json.loads((seed_dir / "start.json").read_text()) if (seed_dir / "start.json").exists() else {}
    first = start.get("card") or {"t": trajectory[0]["t"] if trajectory else time.time(), "networth": None}
    first = {
        **first,
        "t": first["t"] - 3600,
    }  # a seed is shorter than the trend's hour: its start counts as one
    card = scorer.card(
        name, cfg.password, [seed_dir / "trajectory.jsonl"], [first], bool(cfg.max_alts), first["t"]
    )
    if task.name in ("account", "boss-trip"):
        score = card["score"]
    fights = [e.get("result") or {} for e in trajectory if e.get("kind") == "fight"]
    dragon = None
    if task.name in ("gear-dragon", "gear-boss"):
        dragon = dragon_trip(trajectory, scorer.worn(name, cfg.password))
        score = 100 * dragon["antifire_worn"] - 25 * dragon["deaths"] - 10 * dragon["refused_tries"]
    if task.name == "gear-mining":  # its combat gear kept through the trip, as the card's gear part reads it
        score = round(100 * (card["parts"]["gear"]["value"] or 0))
    summary = {
        "scorecard": scorecard.brief(card),
        "floor": card["parts"]["wealth"].get("floor"),  # coins its kills dropped and it took, over the seed
        "fights": {  # the fight tool's trips over the seed: whose policy fought, the kills, the deaths
            "n": len(fights),
            "kills": sum(int(f.get("kills") or 0) for f in fights),
            "deaths": sum(1 for f in fights if f.get("result") == "died"),
            "policy": sorted({str(f.get("policy")) for f in fights}),
        },
        "dragon": dragon,  # the gear-dragon task's parts: antifire worn at the end, deaths, tries at the refused item
        "start_scorecard": scorecard.brief(start["card"]) if start.get("card") else None,
        "goal": task.name,
        "goal_version": hashlib.sha256(task.text.encode()).hexdigest()[
            :12
        ],  # the task's words: a changed task is another
        "arm": arm,
        "library": library,  # what the seed's library held at the start: "empty" or the stocked library's name
        "model": cfg_get("llm", "model"),
        "harness": code_sum(),  # the agents code that ran the seed (P2)
        "manifest": manifest(
            cfg_get("llm", "model"),
            seed=None,  # the resident's calls send none
            prompt=cfg.standing_goals,
            build=(world_settings(scorer.mcp) or {}).get("build"),
        ),
        "tools_drop": cfg.tools_drop,  # what the arm was not offered
        "world": world_settings(
            scorer.mcp
        ),  # tick, XP, curve, hours to max, build: which world this score is from
        "thinking": True,
        "score": score,
        "success": False,  # a throughput task has no success, only a score
        "steps": len(tools),
        "elapsed_s": round(elapsed, 1),
        "usage": usage,
        "minutes": minutes,
        "owner": name,
        "start_worth": start_worth,
        "accounts": {n: {"worth": w, "items": items} for n, (w, items) in accounts.items()},
        "delegation": {
            k: tools.count(k) for k in ("bot_start", "alt_start", "skill_run", "skill_author", "run_code")
        },
        "start_items": start_items,
    }
    (seed_dir / "summary.json").write_text(json.dumps(summary, indent=1))
    return summary


def verdict(pairs: list[dict[str, float]], arms: list[str]) -> str:
    """Once every pair has run: "separated" when every arm's paired difference from the first arm has a 95% interval
    that excludes zero, else "not separated". Read once, at the end: the number of pairs is fixed before a run (the
    eval protocol, P2), since stopping as soon as an interval clears zero makes it clear zero more often than 5%."""
    if not pairs:
        return "not separated"
    base = [p[arms[0]] for p in pairs]
    cis = [table.paired_ci(base, [p[a] for p in pairs]) for a in arms[1:]]
    return "separated" if all(low > 0 or high < 0 for low, high in cis) else "not separated"


def residents(action: str) -> None:
    """Stop or start the prod residents' daemon on the worlds' host, so a comparison has the model server to itself
    (the owner's rule: pausing them during bench runs is fine). Nothing to pause where ACADEMY_HOST names no machine."""
    host = os.environ.get("ACADEMY_HOST", "")
    if not host:
        return
    subprocess.run(
        ["ssh", host, f"docker {action} academy-services-residents-1"], check=False, capture_output=True
    )
    log.info("prod residents: %s", action)


def compare(args: argparse.Namespace, runs: Path) -> None:
    """A fixed number of paired seeds (--pairs): each batch runs `parallel` pairs, one seed per arm from a fresh account,
    all at once, until the pairs asked for are done; the paired differences are read once, at the end. A pair missing
    an arm (a seed that crashed) is run again, up to as many again as were asked for."""
    arms = args.arms.split(",")
    pairs: list[dict[str, float]] = []
    batch_id = time.strftime("%Y%m%d-%H%M%S")
    if args.pause_residents:
        residents("stop")
    try:
        tries = 0
        while len(pairs) < args.pairs and tries < 2 * args.pairs:
            jobs = []
            for i in range(min(args.parallel, args.pairs - len(pairs))):
                tries += 1
                pair = f"{batch_id}-{len(pairs) + i}"
                for arm in arms:
                    library_dir = Path(tempfile.mkdtemp(prefix="bench-skills-"))
                    if args.library:
                        shutil.copytree(args.library, library_dir, dirs_exist_ok=True)
                    cmd = [sys.executable, "-m", "agent.resident.bench", "seed", args.task, "--arm", arm]
                    cmd += [
                        "--minutes",
                        str(args.minutes),
                        "--decisions",
                        str(args.decisions),
                        "--pair",
                        pair,
                    ]
                    cmd += ["--library-name", args.library.name if args.library else "empty"]
                    cmd += ["--crowd", str(args.crowd), "--latency-ms", str(args.latency_ms)]
                    env = {**os.environ, "OSRS_SKILLS_DIR": str(library_dir)}
                    jobs.append(
                        (pair, arm, subprocess.Popen(cmd, env=env, stdout=subprocess.PIPE, text=True))
                    )
            done: dict[str, dict[str, float]] = defaultdict(dict)
            for pair, arm, proc in jobs:
                out, _ = proc.communicate()
                line = next((ln for ln in out.splitlines() if ln.startswith("{")), "")
                if proc.returncode == 0 and line:
                    done[pair][arm] = math.log1p(max(0.0, float(json.loads(line)["score"])))
            pairs += [
                scores for scores in done.values() if set(scores) == set(arms)
            ]  # a pair missing an arm is dropped
            log.info("%d of %d pairs complete", len(pairs), args.pairs)
    finally:
        if args.pause_residents:
            residents("start")
    state = verdict(pairs, arms)
    base = [p[arms[0]] for p in pairs]
    for arm in arms[1:] if pairs else []:
        low, high = table.paired_ci(base, [p[arm] for p in pairs])
        print(
            f"{arm} - {arms[0]}: ln(1+score) difference 95% CI [{low:.2f}, {high:.2f}] over {len(pairs)} pairs ({state})"
        )
    print(table.render_bench(table.rows()))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="cmd", required=True)
    cell = sub.add_parser("cell", help="one bench cell: an arm's seeds in parallel")
    for p in (cell, sub.add_parser("seed", help="one seed (the cell runs these)")):
        p.add_argument("task", choices=sorted(TASKS))
        p.add_argument("--arm", default="K0", choices=sorted(ARMS))
        p.add_argument("--minutes", type=float, default=30)
    cell.add_argument("--seeds", type=int, default=4)
    cell.add_argument(
        "--library",
        type=Path,
        help="stock every seed's library with a copy of this one (the bench's seed set: libraries/seed-1121b)",
    )
    sub.choices["seed"].add_argument("--library-name", default="empty")
    sub.choices["seed"].add_argument(
        "--decisions", type=int, default=0, help="stop after this many model calls"
    )
    sub.choices["seed"].add_argument("--pair", default="")
    cmp_ = sub.add_parser("compare", help="paired seeds across arms, stopping when they separate")
    cmp_.add_argument("task", choices=sorted(TASKS))
    cmp_.add_argument("--arms", default="K0,K2", help="comma-separated; differences are taken from the first")
    cmp_.add_argument("--decisions", type=int, default=150, help="each seed's budget in model calls")
    cmp_.add_argument("--minutes", type=float, default=60, help="a backstop per seed")
    cmp_.add_argument("--parallel", type=int, default=3, help="pairs run at once")
    cmp_.add_argument(
        "--pairs", type=int, default=6, help="pairs to run, fixed before the run: no stopping early"
    )
    cmp_.add_argument("--library", type=Path)
    cmp_.add_argument("--pause-residents", action=argparse.BooleanOptionalAction, default=True)
    for p in (cell, sub.choices["seed"], cmp_):  # the live arm's chaos, off by default
        p.add_argument(
            "--crowd", type=int, default=0, help="live arm: scripted characters at the task's resource spot"
        )
        p.add_argument("--latency-ms", type=int, default=0, help="live arm: added before every tool call")
    rescore = sub.add_parser("rescore", help="score finished seeds again (e.g. after a scoring failure)")
    rescore.add_argument("seed_dirs", nargs="+", type=Path)
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    for noisy in ("httpx", "httpx2", "httpcore"):
        logging.getLogger(noisy).setLevel(logging.WARNING)
    runs = Path(cfg_get("episode", "runs_dir"))
    if args.cmd in ("cell", "seed", "compare"):
        require_local("the resident bench", cfg_get("llm", "base_url"))
    if args.cmd == "rescore":
        scorer = Scorer(McpClient(WORLD_URLS[WORLD], cfg_get("mcp", "timeout_s", 180)))
        for d in args.seed_dirs:
            start = json.loads((d / "start.json").read_text()) if (d / "start.json").exists() else {}
            parts = d.name.split("-bench-", 1)[1].rsplit("-", 2)  # <task>-<arm>-<owner>
            events = [json.loads(line) for line in (d / "trajectory.jsonl").read_text().splitlines()]
            usage = {
                "completion_tokens": sum(
                    int((e.get("usage") or {}).get("completion_tokens") or 0) for e in events
                )
            }
            minutes = (events[-1]["t"] - events[0]["t"]) / 60 if events else 0.0
            s = score_seed(
                d,
                TASKS[parts[0]],
                parts[1],
                start.get("library", "empty"),
                minutes,
                int(start.get("worth", STARTER_WORTH)),
                start.get("items", {}),
                usage,
                minutes * 60,
                scorer,
            )
            print(json.dumps({k: s[k] for k in ("goal", "arm", "owner", "score", "delegation")}))
        return
    if args.cmd == "compare":
        compare(args, runs)
        return
    if args.cmd == "seed":
        s = run_seed(
            TASKS[args.task],
            args.arm,
            args.minutes,
            runs,
            args.library_name,
            args.decisions,
            args.pair,
            Chaos(args.crowd, args.latency_ms),
        )
        print(json.dumps({k: s[k] for k in ("goal", "arm", "owner", "score", "delegation")}))
        return
    library_name = args.library.name if args.library else "empty"
    cmd = [sys.executable, "-m", "agent.resident.bench", "seed", args.task, "--arm", args.arm]
    cmd += ["--library-name", library_name, "--crowd", str(args.crowd), "--latency-ms", str(args.latency_ms)]
    procs = []
    for _ in range(
        args.seeds
    ):  # every seed gets a library of its own (empty or a copy): what it authors is its own
        library_dir = Path(tempfile.mkdtemp(prefix="bench-skills-"))
        if args.library:
            shutil.copytree(args.library, library_dir, dirs_exist_ok=True)
        env = {**os.environ, "OSRS_SKILLS_DIR": str(library_dir)}
        procs.append(subprocess.Popen([*cmd, "--minutes", str(args.minutes)], env=env))
    codes = [p.wait() for p in procs]
    print(table.render_bench(table.rows()))
    if any(codes):
        raise SystemExit(f"{sum(1 for c in codes if c)} of {len(codes)} seeds exited non-zero")


if __name__ == "__main__":
    main()
