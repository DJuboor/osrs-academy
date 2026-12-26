# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""What a bot sees and does: one view and action schema for the kernel and the live world's `ladder_step`.

A bot is a Python class:

    class Bot:
        def step(self, view):            # each tick of its fight: the view in, an action out
            return {"attack": 3, "prayer": 1}
        def team(self, gold, levels, seats):  # its side for a bracket: a loadout text a seat (rs_rl.byok), or None
            return None

One Bot is made for each seat of each fight, so whatever it keeps on itself is that fight's. Before its first step it is
given its place: `self.seat` (0 up, its side's), `self.loadout` (the text it fights in), `self.gold` and `self.levels`
(its side's bracket; None in a task that gives the kit). The view is the task's space in the
contract (research/rl/contract.json) by name: `view.self["hitpoints"]` (or `view.self.hitpoints`), `view.opponent`,
`view.npcs`, ... one entry each, every column named; `view.open("attack")` the options open on a head this tick, and
`view.mask` all of them. An action is a dict of head name to option (a head left out is 0, which does nothing) or one
integer per head in the contract's order. An option the mask shuts is ignored by the game.

The kernel (rs_rl.kernel's environments) and `ladder_step` (server/src/main/platform/live/Ladder.kt, through env_step)
answer the same obs and mask entries, so `Schema.view` makes the same View from either: a bot runs unchanged on both.
`play_ladder` steps a bot through a live match.
"""
from __future__ import annotations

import importlib.util
import json
import pathlib
import sys
from collections.abc import Iterator, Mapping, Sequence
from types import ModuleType
from typing import Any

import numpy as np

# the Bench's tasks: the contract's task each plays and its space
TASKS = {"duel-kits": "duel_macro_mixed", "jad": "caves", "duel-byok": "duel_macro_mixed", "fight-pit": "pit", "bounty-hunter": "bounty",
         "wilderness": "wild", "castle-wars": "castlewars", "fist-of-guthix": "fog", "stealing-creation": "stealingcreation",
         "graardor": "boss_seat_hour", "zilyana": "boss_seat_hour", "corp": "boss_seat_hour", "zuk": "inferno",
         "kalphite-king": "boss_kalphiteking", "rise-of-the-six": "boss_six", "clan-wars": "clanwars"}
# Clan Wars by the size of a side (2009's challenge menu: ClanWarSettings.SIZES), a task each: clan-wars' rules and view, every
# seat in a kit of the wall's four that the seed draws, so that only the number of characters changes. They are no tasks of the board's.
SIZES = {f"clan-wars-{n}": n for n in (1, 5, 10, 20)}


def played_in(task: str) -> str:
    """The contract's task that [task] is played in."""
    return TASKS["clan-wars" if task in SIZES else task]


def contract_path() -> pathlib.Path:
    """The contract: beside the package when it is installed (the academy-league wheel), else research/rl's."""
    here = pathlib.Path(__file__).resolve().parent
    return here / "contract.json" if (here / "contract.json").exists() else here.parent / "contract.json"


class Entry(Mapping):
    """One observation entry: its columns by name (`e["hitpoints"]`, `e.hitpoints`) over the row's floats (`e.array`)."""

    __slots__ = ("name", "array", "_ix")

    def __init__(self, name: str, array: np.ndarray, ix: dict[str, int]):
        self.name, self.array, self._ix = name, array, ix

    def __getitem__(self, col: str) -> float:
        return float(self.array[self._ix[col]])

    def __getattr__(self, col: str) -> float:
        try:
            return float(self.array[self._ix[col]])
        except KeyError:
            raise AttributeError(f"{self.name} has no column {col!r}") from None

    def __iter__(self) -> Iterator[str]:
        return iter(self._ix)

    def __len__(self) -> int:
        return len(self._ix)

    def __repr__(self) -> str:
        return f"Entry({self.name}: {len(self)} columns)"


class View:
    """A bot's view of one tick: the task, the tick, each entry by name and the mask by head."""

    def __init__(self, task: str, tick: int, entries: dict[str, Entry], mask: dict[str, np.ndarray]):
        self.task, self.tick, self.entries, self.mask = task, tick, entries, mask

    def __getattr__(self, name: str) -> Entry:
        try:
            return self.__dict__["entries"][name]
        except KeyError:
            raise AttributeError(f"the view has no entry {name!r}") from None

    def __getitem__(self, name: str) -> Entry:
        return self.entries[name]

    def open(self, head: str) -> list[int]:
        """The options open on [head] this tick (the mask's; 0 is to do nothing, also where the mask shows it shut)."""
        return [int(k) for k in np.flatnonzero(self.mask[head])]

    def to_dict(self) -> dict[str, Any]:
        """The view as plain data: what a golden file holds and what two sources compare by."""
        return {"task": self.task, "tick": self.tick,
                "entries": {n: {c: round(float(e.array[i]), 6) for c, i in e._ix.items()} for n, e in self.entries.items()},
                "open": {h: self.open(h) for h in self.mask}}


class Schema:
    """A task's space from the contract: its entries and their columns, its heads and their options."""

    def __init__(self, task: str, contract: dict | None = None):
        if task not in TASKS and task not in SIZES:
            raise ValueError(f"no task {task!r}: {', '.join([*TASKS, *SIZES])}")
        contract = contract or json.loads(contract_path().read_text())
        entry = next(t for t in contract["tasks"] if t["name"] == played_in(task))
        space = contract["spaces"][entry["space"]]
        self.task, self.space, self.doc = task, entry["space"], entry["doc"]
        self.entries = [(e["name"], {c: i for i, c in enumerate(e["columns"])}, int(np.prod(e["shape"]))) for e in space["observation"]]
        self.entry_docs = {e["name"]: e.get("doc", "") for e in space["observation"]}
        self.heads = [(h["name"], int(h["n"])) for h in space["actions"]["heads"]]
        self.head_at = {h: i for i, (h, _) in enumerate(self.heads)}
        self.actions_doc = space["actions"].get("doc", "")
        self.width = sum(n for _, _, n in self.entries)
        self.mask_width = sum(n for _, n in self.heads)

    def view(self, obs: Mapping[str, Sequence[float]], mask: Mapping[str, Sequence[int]], tick: int = 0) -> View:
        """A View from an observation and mask keyed by entry and head (a kernel row's, or ladder_step's JSON)."""
        entries = {n: Entry(n, np.asarray(obs[n], np.float32).reshape(-1), ix) for n, ix, _ in self.entries}
        return View(self.task, tick, entries, {h: np.asarray(mask[h], np.int8).reshape(-1) for h, _ in self.heads})

    def view_of_row(self, row: np.ndarray, masks: np.ndarray, tick: int = 0) -> View:
        """A View from a kernel row (the entries side by side, the privileged block after them never read) and its masks."""
        entries, at = {}, 0
        for n, ix, w in self.entries:
            entries[n] = Entry(n, row[at:at + w], ix)
            at += w
        mask, m = {}, 0
        for h, w in self.heads:
            mask[h] = masks[m:m + w]
            m += w
        return View(self.task, tick, entries, mask)

    def encode(self, action: Any) -> np.ndarray:
        """A bot's action as one int32 a head: a dict by head name (a head left out is 0), or a sequence in head order.
        An unknown head or an option out of range is refused (ValueError)."""
        out = [0] * len(self.heads)
        if isinstance(action, Mapping):
            for k, v in action.items():
                if k not in self.head_at:
                    raise ValueError(f"no head {k!r}: {', '.join(self.head_at)}")
                out[self.head_at[k]] = int(v)
        elif action is not None:
            out = [int(v) for v in action]
            if len(out) != len(self.heads):
                raise ValueError(f"an action is {len(self.heads)} integers, one a head, not {len(out)}")
        for v, (h, n) in zip(out, self.heads):
            if not 0 <= v < n:
                raise ValueError(f"{h} {v}: its options are 0-{n - 1}")
        return np.array(out, np.int32)

    def describe(self) -> str:
        """The space in words: each entry with its doc and columns, each head with its options' count, the actions' doc."""
        lines = [f"# {self.task} ({played_in(self.task)}, the {self.space} space)", "", self.doc, "", BENCH_NOTE, "", "## The view's entries"]
        for n, ix, _ in self.entries:
            lines += ["", f"### view.{n}", self.entry_docs[n], "", "columns: " + ", ".join(ix)]
        lines += ["", "## The action's heads", ", ".join(f"{h} (0-{n - 1})" for h, n in self.heads), "", self.actions_doc]
        from .byok import describe
        return "\n".join(lines + describe(self.task))


# the space's own words are the RL environment's, where kits are drawn and seats paid
BENCH_NOTE = ("On the Bench each side fights in the levels and gear its task gives or its team() brings, not a draw, and what wins "
              "and how it is scored is the task's instruction's, not the pay above.")


class MarketSchema:
    """A trading task's schema (rs_rl.trading): no heads, its view and actions in words."""

    heads: list = []
    mask_width = 0

    def __init__(self, task: str):
        from .trading import TASKS as MARKET
        if task not in MARKET:
            raise ValueError(f"no trading task {task!r}: {', '.join(MARKET)}")
        self.task = task

    def describe(self) -> str:
        from .trading import describe
        return describe(self.task)


def schema_of(task: str) -> "Schema | MarketSchema":
    """A task's schema: a combat task's space (Schema), or a trading task's (MarketSchema)."""
    from .trading import TASKS as MARKET
    return MarketSchema(task) if task in MARKET else Schema(task)


def bench_tasks() -> list[str]:
    """Every Bench task: the combat tasks, then the trading tasks (rs_rl.trading)."""
    from .trading import TASKS as MARKET
    return [*TASKS, *MARKET]


def load_bot(path: str | pathlib.Path) -> type:
    """The Bot class of a bot.py, imported as a module of its own."""
    path = pathlib.Path(path)
    spec = importlib.util.spec_from_file_location(f"bot_{abs(hash(str(path.resolve())))}", path)
    if spec is None or spec.loader is None:
        raise ImportError(f"{path}: not a Python file")
    mod: ModuleType = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = mod
    spec.loader.exec_module(mod)
    bot = getattr(mod, "Bot", None)
    if not isinstance(bot, type) or not callable(getattr(bot, "step", None)):
        raise ImportError(f"{path}: no class Bot with a step(self, view) method")
    return bot


def seated(bot: Any, place: Mapping[str, Any]) -> Any:
    """[bot] told its place: its seat, loadout and side's bracket as attributes."""
    for k in ("seat", "loadout", "gold", "levels"):
        setattr(bot, k, place.get(k, 0 if k == "seat" else None))
    return bot


def asked(bot: type, question: str, *args: Any) -> Any:
    """A Bot's answer to [question] (its team, ...) before any fight, None where it has no such method: asked of a copy of
    its file made for the question, so that what a file keeps across its Bots (the count its seats find their side by)
    is as the fights expect it, and called on the class, as a Bot may keep a `team` of its own on self."""
    mod = sys.modules.get(bot.__module__)  # its file's, or another load's of the same file (a panel's baseline and its lagged copy)
    if hasattr(mod, "Bot") and getattr(mod, "__file__", None):
        try:
            bot = load_bot(mod.__file__)
        finally:
            sys.modules[mod.__name__] = mod
    return getattr(bot, question)(bot(), *args) if hasattr(bot, question) else None


def play_ladder(bot: Any, world: Any, character: str, task: str = "duel-kits", max_steps: int = 3000) -> dict:
    """[bot] (a Bot instance) plays [character]'s side of its Ladder match on a live world through `ladder_step`
    ([world]: rs_rl.client.World on the world's agent layer, with a token that may play the character). Waits out the
    duel's countdown, then steps until the fight ends; returns the last step's info."""
    schema = Schema(task)
    r = world.call("ladder_step", player=character)
    while "waiting" in r:
        r = world.call("ladder_step", player=character)
    tick = 0
    for _ in range(max_steps):
        act = schema.encode(bot.step(schema.view(r["obs"], r["mask"], tick)))
        r = world.call("ladder_step", player=character, act=[int(a) for a in act])
        tick += 1
        if r.get("terminated") or r.get("truncated"):
            break
    return r.get("info", {})
