"""The arena service for a duel run (the orb's #arena view; platform/live/Arena.kt serves what it writes).

Two jobs, on the worlds' host beside the pool:

- The ladder: every checkpoint the trainer saved (checkpoints/u*.pt) and the scripted baseline fight each other on a
  lockstep pool world, 32 fights at a time, until each has played `--games`; ratings are a Bradley-Terry fit with the
  baseline at 1000 (record.elo), written to ladder.json with the head-to-head counts. New checkpoints join as they land.
  Ladder fights are not kept, only their results. With --engage the ladder's fights force engagement, as a run trained
  with --engage fought (env_reset engage); a ladder holds fights of one kind only (ladder.json's `engage`). With
  --reaction-delay N every entrant's clicks land N ticks after the observation they were chosen on (a person's
  reaction: rs_rl.latency), so a checkpoint is rated as it would play people (ladder.json's `reaction`).
  A mixed-build run's ladder (the observation's `kit` entry says each side's build) also rates every entrant in each
  kit it fought in (ladder.json's rows' `kits`), the wall's labels for its champions in one kit.
- Matches: a request the page queued (matches/queue/<id>.json: two entrants) is fought as a real friendly duel at the
  Duel Arena on the live world (env_reset duel_arena, world=false; the characters are rl_r<entrant> and rl_b<entrant>,
  bots to the orb), so the orb's Fights view shows it in the game. Its trace is written as it goes (matches/<id>.json,
  status live, then done); the last KEEP matches are kept. With --gallery-kits each is fought in one of those kits
  (the request's `kit`, else the next in turn), both sides in it.
- Champions (--champion, --gallery N): checkpoints standing in the live world's Duel Tournament lobby taking challenges;
  with --gallery-kits a mixed-build run puts up N in each kit's stretch of the wall, each fixed to that kit. A stretch
  belongs to one run: <run>/wall.json (rs_rl.handover --apply) moves one to the run that won it ([stretches]), read
  again every minute, so the old holder's champions leave and the new holder's stand without a restart.
  Champions and matches play at --reaction-delay, the delay the ladder rated them at.
  With --league <track> the league's champion (rl/league/<track>.json, an ego checkpoint loaded as rs_rl.pvp loads it)
  is a ladder entrant <run>/u<N> and stands at the strongest place of every held stretch whose gate it passes.
  With --tiers (a player or agent picks a less skilled checkpoint to fight and works
  up the ranks) a stretch's four places are difficulty tiers by the kit's ladder rating ([tiers]), each
  champion's label led by its tier; --tier-pool enters weaker checkpoints of other runs on the ladder to fill them.
  With --model (R39: one model, its Elo tiers by click budget, levels and gear choice) the one model
  (`model`: rl/league/fight.json's, as rs_rl.seats reads it) stands at every place instead, each place its tier of the
  kit by TIER_KNOBS (env_reset's kit "<kit>;levels=..;down=..;clicks=..", Duel.tier; the kernel's rsk_tier), the knobs
  picked so each tier lands in its band over the baseline ([tier_check] over rs_rl.livecheck --tier's rows, a kit's four places against the baseline).

Run: uv run --group train python -m rs_rl.arena --run-dir /runs/duel-pure-1 --ladder-url http://rlw5:7895 \
        --match-url http://192.0.2.11:7796 --token-file /token
"""
from __future__ import annotations

import argparse
import contextlib
import faulthandler
import hashlib
import json
import logging
import math
import pathlib
import re
import signal
import threading
import time
from types import SimpleNamespace

import numpy as np
import torch

from .client import ToolError, World
from .duel import History, Net, flat, layout, load_actor
from .env import Layout, RsSharedVectorEnv, for_task, load_contract
from .latency import Reaction
from .model import Model
from .policies import DuelBaseline, MacroBaseline
from .record import COLS, Fight, eats, elo, elo_ci, specs
from .written import Written

log = logging.getLogger("rs_rl.arena")
KEEP = 30


def archived(ck: pathlib.Path) -> pathlib.Path:
    """A checkpoint file where it is, else where a promotion moved its run (rs_rl.league archive: rl-runs/archive/<run>,
    or <run>-<date> when that name was taken), so a --tier-pool entry outlives its run's archiving (R34)."""
    if ck.exists():
        return ck
    run = ck.parents[1]
    moved = [d for d in (run.parent / "archive").glob(f"{run.name}*") if re.fullmatch(rf"{re.escape(run.name)}(-\d{{12}})?", d.name)]
    found = [d / ck.parent.name / ck.name for d in sorted(moved, key=lambda d: (d.name != run.name, d.name))]
    return next((f for f in found if f.exists()), ck)


class Entrants:
    """The run's checkpoints as policies, and the baseline."""

    def __init__(self, run: pathlib.Path, contract: dict, rivals: list[str] | None = None, rival_every: int = 100, run_name: str = "",
                 reference: str | None = None, league: pathlib.Path | None = None, pool: list[str] | None = None,
                 model: str | None = None, runs: pathlib.Path | None = None):
        self.run, self.contract = run, contract
        # --model: the one model (R39), "model" for rl/league/fight.json's (read again at every refresh, so
        # one value there swaps the wall too) or a checkpoint file; its entrant [one]
        self.model, self.runs, self.one = model, runs or pathlib.Path("/runs"), None
        # --tier-pool: checkpoint files of any run (a macro net or the combat network), each an entrant <run>/u<N>
        self.pool = [pathlib.Path(p) for p in pool or []]
        self.named: set[str] = set()  # entrants loaded from a file by path (the pool's, the league's): named <run>/u<N> as they are
        self.paths: dict[str, pathlib.Path] = {}  # each checkpoint's file by entrant name (wall_tiers: the seat server's policies)
        # --league: a league track's file (rl/league/<track>.json); its champion is an entrant <run>/u<N>, read again at
        # every refresh, so a promotion reaches the wall without a restart
        self.league, self.champ, self.champ_dir = league, None, None
        self.entity: set[str] = set()  # entrants that are the combat network (an ego/entity checkpoint), not a macro net
        # the frozen reference set (rs_rl.reference): its checkpoints are entrants ref/<name> on every ladder that
        # carries it, and its ratings are held in the ladder's fit
        self.reference = pathlib.Path(reference) if reference else None
        self.fixed: dict[str, float] = {}
        if self.reference:
            self.fixed = {n: e["elo"] for n, e in json.loads((self.reference / "reference.json").read_text())["entrants"].items()}
        self.run_name = run_name
        # another run's checkpoints, every [rival_every] updates, as entrants <prefix>/u<update>: two runs on one ladder
        self.rivals = [(pathlib.Path(r.rsplit(":", 1)[0]), r.rsplit(":", 1)[1]) for r in rivals or []]
        self.rival_every = rival_every
        self.nets: dict[str, Net] = {}
        self.k: dict[str, int] = {}  # the ticks of history each checkpoint was trained to see (1: none)
        self.baseline = MacroBaseline() if contract.get("task", {}).get("space") in ("duel_macro", "duel_step") else DuelBaseline()
        self.written: dict[str, Written] = {}  # bots/<name>.py: w:<name>
        self.models: dict[str, Model] = {}  # models/<name>.json: m:<name>, a live model asked every tick
        self.humans: dict[str, tuple[Net, int]] = {}  # humans/<person>.pt: h:<person>, a clone of a person's play (P5), never a champion
        self.heads = [h["n"] for h in contract["actions"]["heads"]]
        self.names = [h.get("name", "") for h in contract["actions"]["heads"]]
        self.lay = layout(contract)  # a checkpoint from a narrower contract is widened to it

    def refresh(self) -> list[str]:
        for f in sorted((self.reference / "checkpoints").glob("*.pt")) if self.reference else []:
            if f"ref/{f.stem}" in self.fixed and f"ref/{f.stem}" not in self.nets:
                self.nets[f"ref/{f.stem}"], self.k[f"ref/{f.stem}"] = load_actor(torch.load(f, map_location="cpu", weights_only=True), self.lay)
        found = [(f, "") for f in sorted((self.run / "checkpoints").glob("*.pt"))]
        for d, prefix in self.rivals:
            found += [(f, f"{prefix}/") for f in sorted((d / "checkpoints").glob("u*.pt")) if int(f.stem[1:]) % self.rival_every == 0]
        for f, prefix in found:
            m = re.fullmatch(r"(x\d+)?u0*(\d+)", f.stem)  # u01400: the main policy's; x0u01400: an exploiter's
            if not m:
                continue
            name = f"{prefix}{m[1] or ''}u{m[2]}"
            if name in self.nets:
                continue
            self.nets[name], self.k[name] = load_actor(torch.load(f, map_location="cpu", weights_only=True), self.lay)
            self.paths[name] = f
        for ck in self.pool:
            try:
                self.load(ck)
            except (OSError, ValueError, KeyError, RuntimeError):
                log.exception("tier pool %s", ck)
        if self.league:
            self.league_champion()
        if self.model:
            self.one_model()
        for f in sorted((self.run / "bots").glob("*.py")):
            self.written.setdefault(f"w:{f.stem}", Written(f, len(self.heads)))
        for f in sorted((self.run / "models").glob("*.json")):
            if f"m:{f.stem}" not in self.models:
                self.models[f"m:{f.stem}"] = Model(f, self.contract)
        for f in sorted((self.run / "humans").glob("*.pt")):
            if f"h:{f.stem}" not in self.humans:
                self.humans[f"h:{f.stem}"] = load_actor(torch.load(f, map_location="cpu", weights_only=True), self.lay)
        searched = [f"{n}+search" for n in getattr(self, "search", ()) if n in self.nets]  # --search: the checkpoint with the look-ahead
        return ["baseline"] + sorted(self.written) + sorted(self.models) + sorted(self.humans) + sorted(self.nets, key=lambda n: (update_of(n), n)) + searched

    def load(self, ck: pathlib.Path) -> str:
        """A checkpoint file as an entrant <run>/u<N>: an entity checkpoint (the combat network) through unified's
        loader, as rs_rl.pvp scores it; a macro one as any checkpoint. Its name."""
        name = f"{ck.parents[1].name}/u{int(ck.stem.lstrip('u'))}"
        if name not in self.nets:
            saved = torch.load(archived(ck), map_location="cpu", weights_only=True)  # tensors and plain data only (R5)
            if saved.get("arch") == "entity":
                from .unified import entity_policy
                self.nets[name], self.k[name] = entity_policy(str(ck), self.contract), 1
                self.entity.add(name)
            else:
                self.nets[name], self.k[name] = load_actor(saved, self.lay)
            self.named.add(name)
            self.paths[name] = archived(ck)
            log.info("entrant %s from %s", name, ck)
        return name

    def one_model(self) -> None:
        """--model's checkpoint as an entrant <run>/u<N> ([load]) into [one], `model` read from fight.json as rs_rl.seats
        reads it (seats.named). One that cannot be read, or fight.json's cleared, keeps the last."""
        from .seats import named
        try:
            ck = named(pathlib.Path(self.model), self.runs)
            if ck is not None:
                self.one = self.load(ck)
        except (OSError, ValueError, KeyError, RuntimeError):
            log.exception("the one model %s", self.model)

    def league_champion(self) -> None:
        """The league track's champion as an entrant <run>/u<N> ([load]). A file that cannot be read keeps the last."""
        try:
            ck = pathlib.Path(json.loads(self.league.read_text())["champion"]["ckpt"])
            self.champ, self.champ_dir = self.load(ck), ck.parents[1]
        except (OSError, ValueError, KeyError, TypeError, IndexError):
            log.exception("league champion from %s", self.league)

    def label(self, name: str) -> str:
        """What a fighter plays as in the world (Fights' "plays"): a checkpoint with its run (duel-league-1/u550), so the
        page can name it by experiment and generation; the baseline as itself."""
        if name in self.named:
            return name
        if name == "baseline" or name.startswith(("w:", "m:", "h:")):
            return name
        prefix, _, ck = name.rpartition("/")
        run = next((d.name for d, p in self.rivals if p == prefix), None) if prefix else self.run_name
        return f"{run}/{ck}" if run else ck

    def history(self, x: np.ndarray) -> History:
        """A history for these rows, wide enough for every checkpoint."""
        return History(len(x), x.shape[1], self.heads)

    def act(self, name: str, hist: History, m: np.ndarray, obs: dict, mask: dict, rows: list[int], react: Reaction | None = None) -> np.ndarray:
        if name == "baseline":
            return np.stack([self.baseline({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in mask.items()}) for r in rows])
        if name in self.written or name in self.models:
            o = [{k: np.asarray(v[r]).tolist() for k, v in obs.items()} for r in rows]
            m = [{k: np.asarray(v[r]).tolist() for k, v in mask.items()} for r in rows]
            return self.models[name].act(o, m, list(rows)) if name in self.models else self.written[name].act(o, m)
        name = name.removesuffix("+search")  # the policy's own draw; the ladder puts search's choice on its triggered rows
        if name in self.entity:  # the combat network: its own mapping, reading [react]'s delay and clicks on their way (rs_rl.pvp's)
            view = SimpleNamespace(d=react.d[rows], queue=[react.queue[r] for r in rows]) if react else None
            return self.nets[name]({k: v[rows] for k, v in obs.items()}, {k: v[rows] for k, v in mask.items()}, view)
        net, k =self.humans[name] if name in self.humans else (self.nets[name], self.k[name])
        x = hist.view(k, rows)
        if getattr(net, "reaction", 0):  # trained under reaction delays: it reads its actions on their way (none without [react])
            p = react.pending(net.reaction)[rows] if react else Reaction(len(rows), self.heads, net.reaction, np.random.default_rng(0)).pending()
            x = np.concatenate([x, p], 1)
        a, _ = net.act(torch.from_numpy(x), torch.from_numpy(m[rows]))
        return a.numpy()


def update_of(name: str) -> int:
    """The update a checkpoint's name was saved at (u1400, x0u1400), 0 for the baseline."""
    m = re.search(r"u(\d+)$", name)
    return int(m[1]) if m else 0


TRACED = 60  # the last ticks of a fight kept for whoever wrote the entrant
RULE = "timeout-loses"  # how a ladder fight is decided ([decide]); older ladders' were "halfwin" and "more-left". A ladder's rows are its rule's
TIMEOUT = "timeout"  # the entrant both sides of a fight that ran out its ticks lose to


def provenance(contract: dict, engage: bool = False, reaction: int = 0, attack_speed: float = 0) -> dict:
    """What a ladder's numbers were made under, written into ladder.json: the rule a fight is decided by, the duel
    space (a sum of the contract's shapes: a stage of it) and the code's commit (rl/COMMIT on the worlds' host). Rows
    from two ladders belong in one table only when these agree (P2). [reaction]: the fixed delay every entrant's clicks
    landed with (--reaction-delay); [attack_speed]: the duels' own attack speed (--attack-speed; 0: the world's dial)."""
    shapes = {"obs": [(e["name"], e["shape"]) for e in contract.get("observation", [])], "heads": [(h["name"], h["n"]) for h in contract["actions"]["heads"]]}
    stamp = pathlib.Path(__file__).resolve().parents[1] / "COMMIT"
    return {"rule": RULE, "space": hashlib.sha256(json.dumps(shapes, sort_keys=True).encode()).hexdigest()[:12],
            "commit": stamp.read_text().split()[0] if stamp.exists() and stamp.read_text().split() else None} | ({"engage": True} if engage else {}) | ({"reaction": reaction} if reaction else {}) | ({"attack_speed": attack_speed} if attack_speed else {})


def decide(won: tuple[bool, bool], died: tuple[bool, bool], left: tuple[float, float]) -> str | None:
    """A ladder fight's result: "a" or "b", the survivor; "both", a loss for each, when the ticks ran out with both
    alive; None for a double death. A duel is won by a kill: a timeout counts as a loss for both. A timeout as a
    draw, half a win each, rated a written bot that stepped every tick 1115 (it drew all 32 of its fights); a timeout
    to whoever had more left made getting ahead and holding off a winning plan: tribrid-5's self-play timeouts rose
    from 39% to 56% in 30 updates under it."""
    if won[0] or won[1]:
        return "a" if won[0] else "b"
    if died[0] or died[1]:
        return None
    return "both"


def record(h2h: dict[str, dict[str, list[int]]], a: str, b: str, winner: str | None) -> None:
    """[decide]'s result into a head-to-head table."""
    if winner == "both":  # each loses to the clock: a pairwise rating has no loss for both against each other
        for n in (a, b):
            h2h.setdefault(TIMEOUT, {}).setdefault(n, [0, 0, 0])[0] += 1
        return
    row = h2h.setdefault(a, {}).setdefault(b, [0, 0, 0])
    row[0 if winner == "a" else 1 if winner == "b" else 2] += 1


KITS = ("pure", "tribrid", "nh", "main")  # the mixed builds, in the kit entry's order (build_pure, ...) and the wall's names
KIT_GAMES = 10  # fights in a kit before a checkpoint's rating in it puts it on that kit's stretch of the wall
WALL = "wall.json"  # a run's stretches handed over ({kit: {holder, from, ...the handover's result}}: rs_rl.handover)


def stretches(args: argparse.Namespace) -> list[str | None]:
    """The stretches of the wall this arena's gallery stands in: a mixed-build run's --gallery-kits, a one-build run's
    own task's (None); a handover in <run>/wall.json overrides either way, a kit it won added, one it lost dropped."""
    own = getattr(args, "run_name", "") or pathlib.Path(args.run_dir).name
    try:
        held = {k: v["holder"] for k, v in json.loads((pathlib.Path(args.run_dir) / WALL).read_text()).items()}
    except (OSError, ValueError, KeyError, TypeError, AttributeError):
        held = {}
    if getattr(args, "gallery_kits", None):
        return [k for k in KITS if held.get(k, own if k in args.gallery_kits else None) == own]
    return [None] if held.get(args.task.removeprefix("duel_"), own) == own else []


def kit_of(contract: dict, obs: dict, row: int) -> str | None:
    """The build [row]'s side fights in, from the observation's `kit` entry (a mixed-build macro task's); None without one."""
    cols = next((e.get("columns", []) for e in contract["observation"] if e["name"] == "kit"), [])
    if "kit" not in obs or cols[:4] != [f"build_{k}" for k in KITS]:
        return None
    v = np.asarray(obs["kit"][row])[:4]
    return KITS[int(v.argmax())] if v.max() > 0 else None


def kit_ratings(h2h_kit: dict[str, dict[str, list[int]]]) -> dict[str, dict[str, dict]]:
    """Each entrant's rating in each kit ({entrant: {kit: {elo, games}}}): one Bradley-Terry fit over the ladder's fights
    with every side counted as "<entrant>@<kit>" (an entrant as a pure is one player, as a main another), on the run's
    scale: the baseline's kits average 1000, as the baseline over all kits is 1000 on the ladder."""
    if not h2h_kit:
        return {}
    nodes = sorted(set(h2h_kit) | {b for r in h2h_kit.values() for b in r})
    base = [n for n in nodes if n.startswith("baseline@")]
    r = elo(h2h_kit, anchor=base[0] if base else nodes[0])
    shift = 1000 - float(np.mean([r[n] for n in base])) if base else 0.0
    games = {n: 0 for n in nodes}
    for a, row in h2h_kit.items():
        for b, res in row.items():
            games[a] += sum(res); games[b] += sum(res)
    out: dict[str, dict[str, dict]] = {}
    for n in nodes:
        if "@" in n:
            name, kit = n.rsplit("@", 1)
            out.setdefault(name, {})[kit] = {"elo": round(r[n] + shift, 1), "games": games[n]}
    return out


def traced(contract: dict, own, opp, events, act) -> dict:
    """One tick of a fight as its player saw it, by the contract's column names: its hitpoints and supplies, what the
    opponent showed, what it played (the heads that were not 0) and the damage that followed."""
    col = {e["name"]: {n: i for i, n in enumerate(e.get("columns", []))} for e in contract["observation"]}
    s, o, ev = col.get("self", {}), col.get("opponent", {}), col.get("events", {})
    if not s or not o or not ev:
        return {}
    def first(names, row, table):
        return next((n.split("_", 1)[1] for n in names if n in table and row[table[n]] > 0), None)
    return {"hp": round(float(own[s["hitpoints"]]) * 99), "prayer": round(float(own[s["prayer"]]) * 99), "food": round(float(own[s["food"]] + own[s["combo_food"]]) * 28),
            "frozen": round(float(own[s["frozen_ticks"]]) * 32), "weapon": first(("weapon_melee", "weapon_ranged", "weapon_magic"), own, s),
            "praying": first(("protect_melee", "protect_missiles", "protect_magic"), own, s),
            "played": {h["name"]: int(a) for h, a in zip(contract["actions"]["heads"], act) if a},
            "dealt": round(float(events[ev["damage_dealt"]]) * 50), "taken": round(float(events[ev["damage_taken"]]) * 50),
            "opp": {"hp": round(float(opp[o["hitpoints"]]), 2), "weapon": first(("weapon_melee", "weapon_ranged", "weapon_magic"), opp, o),
                    "praying": first(("protect_melee", "protect_missiles", "protect_magic"), opp, o), "distance": round(float(opp[o["distance"]]) * 10),
                    "frozen": round(float(opp[o["frozen_ticks"]]) * 32), "ate": int(events[ev["opponent_ate"]]), "drank": int(events[ev["opponent_drank"]])}}


def write_json(path: pathlib.Path, data) -> None:
    """Written whole or not at all: the page may read it at any moment."""
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(data, separators=(",", ":")))
    tmp.replace(path)


class Ladder:
    def __init__(self, args: argparse.Namespace, entrants: Entrants, rng: np.random.Generator):
        self.args, self.ent, self.rng = args, entrants, rng
        self.path = pathlib.Path(args.run_dir) / "ladder.json"
        old = json.loads(self.path.read_text()) if self.path.exists() else {}
        if old and bool(old.get("engage")) != bool(args.engage):  # its fights were fought under the other masks
            raise SystemExit(f"{self.path} was made {'with' if old.get('engage') else 'without'} --engage: move it aside to start this ladder")
        if old and old.get("reaction", 0) != getattr(args, "reaction_delay", 0):  # nor under another reaction delay
            raise SystemExit(f"{self.path} was made at reaction delay {old.get('reaction', 0)}: move it aside to start this ladder")
        if old and old.get("attack_speed", 0) != getattr(args, "attack_speed", 0):  # nor at another attack speed
            raise SystemExit(f"{self.path} was made at attack speed {old.get('attack_speed', 0) or 'the world dial'}: move it aside to start this ladder")
        self.h2h: dict[str, dict[str, list[int]]] = old.get("h2h", {})
        self.h2h_kit: dict[str, dict[str, list[int]]] = old.get("h2h_kit", {})  # the same fights by "<entrant>@<kit>" (kit_ratings)
        self.ratings: dict[str, float] = {}
        self.beh: dict[str, dict[str, float]] = old.get("behaviour", {})
        self.trace: dict[int, list[dict]] = {}  # a row's fight so far, tick by tick, for a written bot or a model

    def games(self, name: str) -> int:
        return sum(sum(v) for v in self.h2h.get(name, {}).values()) + sum(sum(r.get(name, [0, 0, 0])) for a, r in self.h2h.items() if a != name)

    def pick(self, names: list[str], bouts: list[tuple[str, str] | None] = ()) -> tuple[str, str] | None:
        """The entrant with the fewest games against one near its rating (a little random): None when all have enough.
        A model entrant (every tick of its fights a request) plays only the fights it is short of, [at_once] of them
        in [bouts] at a time, and is never drawn as another's opponent."""
        models = self.ent.models
        short = [n for n in names if self.games(n) < (min(self.args.games, models[n].games) if n in models else self.args.games)
                 and (n not in models or sum(b is not None and n in b for b in bouts) < models[n].at_once)]
        if not short or len(names) < 2:
            return None
        g = min(self.games(n) for n in short)
        a = str(self.rng.choice([n for n in short if self.games(n) == g]))
        others = [n for n in names if n != a and n not in models]
        if not others:
            return None
        ra = self.ratings.get(a, 1000.0)
        w = np.exp(-np.abs(np.array([self.ratings.get(o, 1000.0) for o in others]) - ra) / 300.0)
        b = str(self.rng.choice(others, p=w / w.sum()))
        return (a, b) if self.rng.random() < 0.5 else (b, a)  # seats drawn: neither side's edge lands on one entrant

    def watch(self, name: str, own: np.ndarray, act: np.ndarray, hits: list, events: np.ndarray | None = None) -> None:
        """One tick of [name]'s play: eats, specs, whether it played nothing at all, of the hits it took how many
        landed under a protection prayer, and ([events]: the step's own) the damage it dealt and took."""
        b = self.beh.setdefault(name, {"ticks": 0, "eats": 0, "specs": 0, "hits": 0, "hits_prot": 0, "deaths": 0, "food_dead": 0, "fights": 0})
        b["ticks"] += 1; b["eats"] += int(eats(act, self.ent.names)[0]); b["specs"] += int(specs(act, self.ent.names)[0])
        b["idle"] = b.get("idle", 0) + int(not np.any(act))
        if events is not None:
            b["dealt"] = b.get("dealt", 0) + float(events[0]) * 50; b["taken"] = b.get("taken", 0) + float(events[1]) * 50
        n = len(hits); b["hits"] += n; b["hits_prot"] += n * int(own[10:13].max() > 0)

    def ended(self, name: str, own: np.ndarray, died: bool, nobody_died: bool = False) -> None:
        b = self.beh.setdefault(name, {"ticks": 0, "eats": 0, "specs": 0, "hits": 0, "hits_prot": 0, "deaths": 0, "food_dead": 0, "fights": 0})
        b["fights"] += 1
        b["timeouts"] = b.get("timeouts", 0) + int(nobody_died)
        if died:
            b["deaths"] += 1; b["food_dead"] += round(float(own[18] + own[19]) * 28)

    def behaviour(self, name: str) -> dict | None:
        """[name]'s play over its ladder fights: eats and specs a fight, the share of hits taken under protection, food
        left at death, and the share of its ticks it played nothing on any head (a bot that swallows its own errors
        shows here: its failures count stays 0)."""
        b = self.beh.get(name)
        if not b or not b["fights"]:
            return None
        return {"eats": round(b["eats"] / b["fights"], 1), "specs": round(b["specs"] / b["fights"], 1),
                "protected": round(b["hits_prot"] / b["hits"], 2) if b["hits"] else None,
                "food_at_death": round(b["food_dead"] / b["deaths"], 1) if b["deaths"] else None,
                "idle": round(b["idle"] / b["ticks"], 2) if "idle" in b and b["ticks"] else None,
                # an entrant watched before it was counted has none
                "dealt": round(b["dealt"] / b["fights"]) if "dealt" in b else None,
                "taken": round(b["taken"] / b["fights"]) if "taken" in b else None,
                "timeouts": round(b["timeouts"] / b["fights"], 2) if "timeouts" in b else None,
                "ticks": round(b["ticks"] / b["fights"])}

    def keep(self, name: str, result: str, against: str, ticks: list[dict]) -> None:
        """The latest fight [name] lost, drew and won, each as its last [TRACED] ticks, in <run>/traces/<name>.json:
        what the entrant's author is shown of how a fight went (agents/agent/pkbot.py)."""
        f = pathlib.Path(self.args.run_dir) / "traces" / f"{name.replace(':', '_')}.json"
        f.parent.mkdir(exist_ok=True)
        try:
            kept = json.loads(f.read_text())
        except (OSError, ValueError):
            kept = {}
        kept[result] = {"against": against, "length": len(ticks), "from": max(0, len(ticks) - TRACED), "ticks": ticks[-TRACED:]}
        write_json(f, kept)

    def result(self, a: str, b: str, winner: str | None, kits: tuple[str, str] | None = None) -> None:
        """A fight's result; with [kits] (each side's build in a mixed-build run) also into the per-kit table."""
        record(self.h2h, a, b, winner)
        if kits:
            record(self.h2h_kit, f"{a}@{kits[0]}", f"{b}@{kits[1]}", winner)

    def save(self, names: list[str]) -> None:
        fixed = self.ent.fixed or None
        self.ratings = elo(self.h2h, fixed=fixed)
        ci = elo_ci(self.h2h, rng=self.rng, fixed=fixed)
        by_kit = kit_ratings(self.h2h_kit)
        rows = []
        for n in names:
            w = sum(r[0] for r in self.h2h.get(n, {}).values()) + sum(r.get(n, [0, 0, 0])[1] for a, r in self.h2h.items() if a != n)
            l = sum(r[1] for r in self.h2h.get(n, {}).values()) + sum(r.get(n, [0, 0, 0])[0] for a, r in self.h2h.items() if a != n)
            lo, hi = ci.get(n, (None, None))
            rows.append({"name": n, "update": update_of(n), "elo": self.ratings.get(n, 1000.0), "lo": lo, "hi": hi,
                         "games": self.games(n), "wins": w, "losses": l, "behaviour": self.behaviour(n)})
            if kits := {k: v for k, v in by_kit.get(n, {}).items() if v["games"] >= KIT_GAMES}:  # a kit's rating once it means something
                rows[-1]["kits"] = kits
            if who := self.ent.written.get(n) or self.ent.models.get(n):  # a written bot's or a model's failed ticks and last error
                rows[-1] |= {"failures": who.failures, "error": who.error}
            if who := self.ent.models.get(n):  # what a live model's play cost, and the clock it played under
                rows[-1] |= {"asks": who.asks, "tokens": who.tokens, "tokens_per_tick": who.rate, "plan": who.plan}
        write_json(self.path, {"updated": int(time.time()), **provenance(self.ent.contract, self.args.engage, getattr(self.args, "reaction_delay", 0),
                                                                         getattr(self.args, "attack_speed", 0)), "anchor": "reference" if fixed else "baseline", "reference": sorted(fixed or []),
                               "entrants": rows, "h2h": self.h2h, "behaviour": self.beh} | ({"h2h_kit": self.h2h_kit} if self.h2h_kit else {}))
        log.info("ladder: %s", ", ".join(f"{r['name']} {r['elo']:.0f} ({r['games']})" for r in rows))

    def run(self, stop: threading.Event) -> None:
        a = self.args
        env = RsSharedVectorEnv([a.ladder_url], a.agents, a.task, ticks=1, contract=load_contract(), player="ladder", adapt=True,
                                reset_args=({"engage": True} if a.engage else {}) | ({"attack_speed": a.attack_speed} if a.attack_speed else {}))
        contract = env.contract
        self.ent.search = a.search
        names = self.ent.refresh()
        obs, info = env.reset(seed=a.seed)
        pairs = a.agents // 2
        look = None
        if a.search:
            from .search import Ladder as Look
            look = Look(env.worlds[0], contract, "ladder", a.engage, a.search_rows, a.search_critic, k=a.search_k, horizon=a.search_horizon,
                        samples=a.search_samples, seed=a.seed)
        bout: list[tuple[str, str] | None] = [None] * pairs
        for p in range(pairs):
            bout[p] = self.pick(names, bout)
        prev_done = np.zeros(a.agents, bool)
        hist: History | None = None
        last_save = 0.0
        # every entrant's clicks land --reaction-delay ticks after the observation they were chosen on (0: the same tick)
        react = Reaction(a.agents, self.ent.heads, max(3, a.reaction_delay), self.rng, fixed=a.reaction_delay)
        kits: list[str | None] = [None] * a.agents  # each row's build in its fight (a mixed-build run's; None otherwise)
        while not stop.is_set():
            if all(b is None for b in bout):  # everyone has enough games: wait for a new checkpoint
                if last_save >= 0:
                    self.save(names)
                    log.info("ladder: every entrant has its %d games; no more ladder lines until a new checkpoint joins", a.games)
                    last_save = -1.0  # saved: nothing changes while idle
                time.sleep(30)
                names = self.ent.refresh()
                for p in range(pairs):
                    bout[p] = self.pick(names, bout)
                continue
            x, m = flat(contract, obs, info["mask"])
            hist = hist or self.ent.history(x)
            hist.see(x, prev_done)
            acts = np.zeros((a.agents, len(contract["actions"]["heads"])), np.int64)
            by: dict[str, list[int]] = {}
            for p, b in enumerate(bout):
                if b is not None:
                    by.setdefault(b[0], []).append(2 * p); by.setdefault(b[1], []).append(2 * p + 1)
            for name, rows in by.items():
                acts[rows] = self.ent.act(name, hist, m, obs, info["mask"], rows, react)
            if look is not None:
                look.apply(env.players[0], x, m, acts, by, lambda n: self.ent.nets[n])
            hist.did(acts)
            own, opp = obs["self"], obs["opponent"]
            for r in np.flatnonzero(~prev_done):  # a fight's own observation (a row that just ended shows its last)
                kits[r] = kit_of(contract, obs, r)
            sent = react.send(acts)
            react.reset(np.flatnonzero(prev_done))  # a row starting over: nothing on its way
            obs, _, term, trunc, info = env.step(sent)
            last_save = max(last_save, 0.0)
            for p, b in enumerate(bout):
                if b is not None and not prev_done[2 * p]:
                    for r, name in ((2 * p, b[0]), (2 * p + 1, b[1])):
                        self.watch(name, own[r], acts[r], info["hits"][r], obs["events"][r])
                        if name.startswith(("w:", "m:")):
                            self.trace.setdefault(r, []).append(traced(contract, own[r], opp[r], obs["events"][r], acts[r]))
            for p in np.flatnonzero((term | trunc)[0::2] & ~prev_done[0::2]):
                if bout[p] is not None:
                    winner = decide((bool(info["success"][2 * p]), bool(info["success"][2 * p + 1])), (bool(info["died"][2 * p]), bool(info["died"][2 * p + 1])),
                                    (float(info["left"][2 * p]), float(info["left"][2 * p + 1])))
                    ka, kb = kits[2 * p], kits[2 * p + 1]
                    self.result(*bout[p], winner, (ka, kb) if ka and kb else None)
                    for r, name in ((2 * p, bout[p][0]), (2 * p + 1, bout[p][1])):
                        self.ended(name, obs["self"][r], bool(info["died"][r]), not info["died"][2 * p] and not info["died"][2 * p + 1])
                        if ticks := self.trace.pop(r, None):
                            self.keep(name, "drew" if winner is None else "lost" if winner == "both" else "won" if (winner == "a") == (r == 2 * p) else "lost", bout[p][1 - (r - 2 * p)], ticks)
                bout[p] = None
                bout[p] = self.pick(names, bout)
            prev_done = term | trunc
            if time.time() - last_save > 20:
                names = self.ent.refresh()
                self.save(names)
                last_save = time.time()
        env.close()


class Matches:
    """Requests from the page, fought live at the live world's Duel Arena."""

    def __init__(self, args: argparse.Namespace, entrants: Entrants):
        self.args, self.ent = args, entrants
        self.RED, self.BLUE = args.match_names  # one pair of characters an arena: two arenas on a world must differ
        self.dir = pathlib.Path(args.run_dir) / "matches"
        (self.dir / "queue").mkdir(parents=True, exist_ok=True)
        self.index_path = self.dir / "index.json"
        self.index: list[dict] = json.loads(self.index_path.read_text()) if self.index_path.exists() else []
        self.env: RsSharedVectorEnv | None = None
        self.armed = False
        self.kits = list(getattr(args, "gallery_kits", None) or [])  # a wall run's matches: each in one kit, in turn
        self.turn = 0
        for e in self.index:  # a fight the last run of this service was in the middle of ended with it
            if e.get("status") == "live":
                e["status"] = "stopped"
        self.lock = threading.Lock()

    def leaders(self) -> tuple[str, str] | None:
        """The ladder's two best rated entrants (baseline included), each with enough games to trust its rating."""
        try:
            rows = json.loads((pathlib.Path(self.args.run_dir) / "ladder.json").read_text())["entrants"]
        except (OSError, ValueError, KeyError):
            return None
        names = set(self.ent.refresh())
        top = sorted((r for r in rows if r["name"] in names and r["games"] >= 40), key=lambda r: -r["elo"])[:2]
        return (top[0]["name"], top[1]["name"]) if len(top) == 2 else None

    def run(self, stop: threading.Event) -> None:
        idle_since = time.time()
        while not stop.is_set():
            reqs = sorted(self.dir.glob("queue/*.json"))
            if not reqs:
                # the exhibition: with nothing asked for, the two leaders fight at the Duel Arena again and again (the
                # ladder's newest ratings pick them each time), so there is always a fight to watch in the game
                if self.args.exhibition and time.time() - idle_since > self.args.exhibition_pause and (pair := self.leaders()):
                    try:
                        self.fight({"id": f"x{int(time.time() * 1000)}", "a": pair[0], "b": pair[1], "kind": "exhibition"}, keep_trace=False)
                    except Exception:  # noqa: BLE001 - the world went away: wait and go on
                        log.exception("exhibition")
                        time.sleep(30)
                    idle_since = time.time()
                time.sleep(2)
                continue
            req = json.loads(reqs[0].read_text())
            reqs[0].unlink()
            try:
                self.fight(req)
                idle_since = time.time()
                self.again(req)
            except Exception as e:  # noqa: BLE001 - a bad request or a world that went away: say so on the page and go on
                log.exception("match %s", req.get("id"))
                if not any(m["id"] == req["id"] and m.get("status") == "done" for m in self.index):  # a fought match stays as fought
                    self.publish({**req, "status": "failed", "error": str(e)}, None)

    def again(self, req: dict) -> None:
        """A series' next fight (repeat: fights left, 0 until stopped), queued behind whatever else is waiting, unless the
        page stopped the series (matches/stop/<series>)."""
        series, left = req.get("series", req["id"]), req.get("repeat", 1)
        stop = self.dir / "stop" / series
        if stop.exists():
            stop.unlink()
            return
        if left == 1:
            return
        nid = f"m{int(time.time() * 1000)}"
        write_json(self.dir / "queue" / f"{nid}.json", {**req, "id": nid, "repeat": left - 1 if left > 1 else 0, "series": series, "at": int(time.time() * 1000)})

    def publish(self, meta: dict, fight: Fight | None, keep_trace: bool = True) -> None:
        with self.lock:  # the champion's challenges are published from their own thread
            self._publish(meta, fight if keep_trace else None)

    def _publish(self, meta: dict, fight: Fight | None) -> None:
        body = {**meta, "cols": COLS, "ticks": fight.ticks if fight else []}
        write_json(self.dir / f"{meta['id']}.json", body)
        entry = {k: v for k, v in meta.items() if k not in ("ticks",)}
        self.index = [e for e in self.index if e["id"] != meta["id"]] + [entry]
        for old in self.index[:-KEEP]:
            (self.dir / f"{old['id']}.json").unlink(missing_ok=True)
        self.index = self.index[-KEEP:]
        write_json(self.index_path, self.index)

    def fight(self, req: dict, keep_trace: bool = True) -> None:
        """One fight between two entrants, played by the same two characters every time (rl_red, rl_blue): they stand
        in the Duel Tournament lobby between fights and are kitted again there (env_reset rearm), so the orb's views of
        them stay put. Each says at the start who plays it."""
        a, names = self.args, self.ent.refresh()
        red, blue = req["a"], req["b"]
        if red not in names or blue not in names:
            raise ValueError(f"no entrant {red if red not in names else blue}")
        if self.env is None:
            token = pathlib.Path(a.token_file).read_text().strip() if a.token_file else None
            self.env = RsSharedVectorEnv([a.match_url], 2, a.task, ticks=1, contract=load_contract(), token=token, keep_world=True, adapt=True)
            self.env.players = [[self.RED, self.BLUE]]
            self.armed = False
        env = self.env
        if self.kits:  # a wall run's: the kits it holds now
            self.kits = [k for k in stretches(a) if k] or self.kits
        kit = req.get("kit") or (self.kits[self.turn % len(self.kits)] if self.kits else None)
        if kit and not req.get("kit"):
            self.turn += 1
        env.reset_args = {"duel_arena": True, "rearm": self.armed, "labels": [self.ent.label(red), self.ent.label(blue)]} | ({"kit": kit} if kit else {})
        meta = {"id": req["id"], "a": red, "b": blue, "status": "live", "world": "live", "players": [self.RED, self.BLUE], "started": int(time.time()),
                "kind": req.get("kind", "match")} | ({"kit": kit} if kit else {})
        fight = Fight("match", blue, 0, 0.0)
        # both sides' clicks land --reaction-delay ticks after the observation they were chosen on, as on the ladder
        react = reaction(a, 2, self.ent.heads)
        try:
            obs, info = env.reset()
            self.armed = True
            hist: History | None = None
            paced = False  # a real-time world steps a Duel Arena pair paced (Env.pacedPairs): its clicks need no delay added
            for t in range(4000):
                x, m = flat(env.contract, obs, info["mask"])
                hist = hist or self.ent.history(x)
                hist.see(x)
                acts = np.concatenate([self.ent.act(red, hist, m, obs, info["mask"], [0], react), self.ent.act(blue, hist, m, obs, info["mask"], [1], react)])
                hist.did(acts)
                obs, _, term, trunc, info = env.step(landing(react, acts, paced))
                paced = paced or bool(info["infos"][0].get("paced"))
                fight.add(obs["self"][0], obs["self"][1], info["hits"][0], info["hits"][1], acts[0], acts[1])
                if term[0] or trunc[0]:
                    meta["winner"] = "a" if info["success"][0] else "b" if info["success"][1] else None
                    meta["status"] = "done"
                    break
                if t % 5 == 0:
                    self.publish(meta, fight, keep_trace)
        except Exception:
            self.armed = False  # stand them up anew next time
            raise
        finally:
            meta["ticks_n"] = len(fight.ticks)
            if meta["status"] == "live":
                meta["status"] = "stopped"
            self.publish(meta, fight, keep_trace)
            time.sleep(2)  # the loser's fall, for whoever watches; the next match starts in the same ring (Duel.ringOut)


def reaction(args: argparse.Namespace, n: int, heads: list[int]) -> Reaction:
    """[n] sides whose clicks land --reaction-delay ticks after the observation they were chosen on: a live fight
    played at the delay its ladder rated it at (0: the same tick, as before stage 7)."""
    d = getattr(args, "reaction_delay", 0)
    return Reaction(n, heads, max(3, d), np.random.default_rng(), fixed=d)


def landing(react: Reaction, chosen: np.ndarray, paced: bool) -> np.ndarray:
    """What a champion (or a match's two sides, a row each) sends this step so each click goes in --reaction-delay ticks
    after the observation it was chosen on: what [react] releases, or on a paced world (Env.paced, Env.pacedPairs: the
    click goes in on the next tick by itself) the choice one step newer, the queue still holding what the net reads as on
    its way."""
    out = react.send(chosen)
    if not paced:
        return out
    for r, q in enumerate(react.queue):  # each row's d newest choices, oldest first
        if d := int(react.d[r]):
            out[r] = q[0] if len(q) >= d else 0
    return out


def seen(o: np.ndarray) -> np.ndarray:
    """What the champion sees of a challenger (Duel.kt's `opponent`) as a `self` row for the trace: its hitpoints as a
    share of 90, its protection prayers and its weapon set; its supplies are not seen (0)."""
    s = np.zeros(26, np.float32)
    s[0], s[1] = o[0] * 90 / 99, 90 / 99
    s[10:13], s[14:18] = o[1:4], o[4:8]
    return s


def leader(rows: list[dict], nets: list[str], games: int = 20) -> str | None:
    """The best-rated of [nets] (checkpoints, any run's) among the ladder's [rows] with [games] fights."""
    best = max((r for r in rows if r["name"] in nets and r["games"] >= games), key=lambda r: r["elo"], default=None)
    return best["name"] if best else None


def gallery(rows: list[dict], nets: list[str], n: int, games: int = 20, floor: float | None = None) -> list[str]:
    """[n] of [nets] with [games] fights on the ladder, weakest to strongest: the one nearest each of n ratings evenly
    spaced from the weakest's to the best's, the best first, so the best is always there (all of them when there are no
    more than n). With [floor] none rated under it stands: a wall's floor is the scripted baseline in that kit, a
    hand-written bot, so no champion plays worse than one (the weakest Pure, u25 of 2,400 updates, all but
    random, fought 21 of the macro run's 29 live matches, the residents choosing the lowest label)."""
    rated = sorted((r for r in rows if r["name"] in nets and r["games"] >= games and (floor is None or r["elo"] >= floor)), key=lambda r: r["elo"])
    if len(rated) <= n:
        return [r["name"] for r in rated]
    lo, hi = rated[0]["elo"], rated[-1]["elo"]
    chosen: list[dict] = []
    for t in np.linspace(hi, lo, n):
        chosen.append(min((r for r in rated if r not in chosen), key=lambda r: abs(r["elo"] - t)))
    return [r["name"] for r in sorted(chosen, key=lambda r: r["elo"])]


class Champion:
    """The ladder's best checkpoint, standing in the live world's Duel Tournament lobby as rl_champ: a player's Challenge starts
    a friendly melee duel at once (Env.challenged), fought by the policy tick by tick. Each challenge is a match on the
    page (kind challenge). Between fights it is re-armed with a full kit; while it waits, a better checkpoint takes over.

    With [place] (--gallery), it is one of the gallery's champions: the checkpoint at that place of [Gallery.picks],
    standing on that place of its task's row in the lobby, under a name the world picks for its version (Gallery.kt
    on the server: the same checkpoint keeps its name across restarts); a new checkpoint at its place stands under its own.
    With [kit] (--gallery-kits, a mixed-build run) it stands in that kit's stretch, its build fixed to it (env_reset kit):
    the checkpoint at its place by its rating in that kit, labelled with that rating, named per checkpoint and kit.
    It plays at --reaction-delay, the delay its ladder rated it at."""

    def __init__(self, args: argparse.Namespace, entrants: Entrants, matches: Matches, place: int | None = None, picks: "Gallery | None" = None,
                 kit: str | None = None):
        self.args, self.ent, self.matches = args, entrants, matches
        self.place, self.picks, self.kit = place, picks, kit
        self.NAME = args.champion_name if place is None else None
        self.ladder = pathlib.Path(args.run_dir) / "ladder.json"

    def best(self) -> str | None:
        """The best-rated RL checkpoint on the ladder with 20 fights, this run's or a rival run's (never a written bot
        or the baseline): a new leader of any run stands in its place the next time the champion waits. A gallery's
        champion: the checkpoint at its place, None while the ladder has fewer."""
        if self.picks is not None:
            return self.picks.at(self.place, self.kit)
        nets = [n for n in self.ent.refresh() if n in self.ent.nets]
        try:
            return leader(json.loads(self.ladder.read_text())["entrants"], nets) or nets[-1]
        except (OSError, ValueError, KeyError):
            return nets[-1]

    def run(self, stop: threading.Event) -> None:
        a = self.args
        token = pathlib.Path(a.token_file).read_text().strip() if a.token_file else None
        world = World(a.match_url, token)
        contract = self.ent.contract
        layout = Layout(contract)
        heads = len(contract["actions"]["heads"])
        armed, stood = False, None
        while not stop.is_set():
            who = self.best()
            try:
                if who is None:  # the ladder has fewer checkpoints than places now: nobody stands here
                    if self.place is not None and self.NAME:
                        self.leave(world)
                        armed, stood = False, None
                    time.sleep(30)
                    continue
                if self.place is not None and stood not in (None, who):
                    # another checkpoint at this place: the last one's character goes, the new one stands under its own name
                    self.leave(world)
                    armed = False
                # a one-name players list: a single player would want that character's login key on the live world
                # rearm after the first: it is kitted again where it stands, not logged out and made anew
                # ladder: where the world reads its rating for "<Kit> · <rating>" over its head
                # kit: its build fixed, its stretch of the wall, its rating in that kit ("<entrant>@<kit>": Gallery.rating)
                # tier: its place's difficulty tier (--tiers), leading its label ("Novice NH · 912")
                # the run by its name (--run-name: its folder under rl-runs, where the world reads ladder.json), not the
                # container's /run (with that, every wall label went without its rating)
                run = getattr(a, "run_name", "") or pathlib.Path(a.run_dir).name
                # the one model (--model): its place's tier is its kit as TIER_KNOBS makes it (levels, gear, clicks),
                # labelled by tier and kit alone (no ladder rates a tier)
                one = bool(getattr(a, "model", None)) and self.place is not None and bool(self.kit)
                at = ({} if one else {"ladder": f"{run}:{who}" + (f"@{self.kit}" if self.kit else "")}) | \
                    ({} if self.place is None else {"gallery": self.place}) | ({"kit": self.kit} if self.kit else {}) | \
                    ({"tier": TIERS[self.place]} if self.place is not None and getattr(a, "tiers", False) else {})
                named = {"players": [self.NAME]} if self.NAME else {}
                # R33: its tier's click budget (--tier-clicks), a 600 ms tick's scaled to the match world's
                if one:
                    at["kit"] = tier_kit(self.kit, self.place, world.call("env_info").get("tick_ms", 600))
                elif getattr(a, "tier_clicks", None) and self.place is not None:
                    tick_ms = world.call("env_info").get("tick_ms", 600)
                    at["clicks"] = scaled_clicks(a.tier_clicks[self.place], tick_ms)
                # a gallery's champions stand one at a time: the world names one as it stands it, and two at once could
                # both take the first free name (the NH Champion and the tribrid Expert both stood as igor)
                with self.picks.standing if isinstance(self.picks, Gallery) else contextlib.nullcontext():
                    r = world.call("env_reset", **named, task=a.task, world=False, champion=True, label=self.ent.label(who), rearm=armed, **at)
                self.NAME = self.NAME or r["agents"][0]["info"]["player"]
                if self.kit and (r["agents"][0]["info"].get("build") or {}).get("build") != self.kit:
                    world.call("env_logout", players=[self.NAME])  # a world older than env_reset's kit drew it a build
                    self.NAME = None
                    raise RuntimeError(f"the world did not fix the champion's kit to {self.kit}: it needs a build with env_reset kit")
                if not armed:  # newly stood (a re-arm between its fights is not): the log's only sign of a standing wall
                    log.info("champion %s stands: %s", self.NAME, " ".join(filter(None, [at.get("tier"), self.kit, who] +
                                                                                    ([f"at {at['clicks']} clicks a tick"] if "clicks" in at else []) +
                                                                                    ([f"as {at['kit']}"] if one else []))))
                armed, stood = True, who
                self.fight(world, layout, contract, heads, who, stop)
            except Exception:  # noqa: BLE001 - a world restart or a refused reset: wait and stand again
                log.exception("champion %s", self.NAME or f"{self.kit or ''}{self.place}")
                armed = False
                time.sleep(30)

    def leave(self, world: World) -> None:
        """The standing character logs out. A world that restarted since holds no such character of its environment and
        refuses the name: it is gone all the same (after a ship's restart a place's new checkpoint never
        stood, the old name's logout refused every 30 s for nine hours)."""
        try:
            world.call("env_logout", players=[self.NAME])
        except ToolError as e:
            if "not the environment's characters" not in str(e):
                raise
        self.NAME = None

    def fight(self, world: World, layout: Layout, contract: dict, heads: int, who: str, stop: threading.Event) -> None:
        act = [0] * heads
        meta, fight, waited = None, None, 0
        hist: History | None = None
        react = reaction(self.args, 1, self.ent.heads)
        paced = False
        while not stop.is_set():
            r = layout.unpack(world.step(player=self.NAME, act=act, ticks=1))
            paced = paced or bool(r["info"].get("paced"))  # a world that observes, then clicks, in one job (Env.paced)
            if r["info"].get("waiting"):
                waited += 1
                if waited % 500 == 0 and self.best() != who:
                    return  # a better checkpoint stands instead
                act = [0] * heads
                continue
            obs = {k: v[None] for k, v in r["obs"].items()}
            mask = {k: v[None] for k, v in r["mask"].items()}
            if meta is None:
                them = str(r["info"].get("opponent") or "challenger")
                meta = {"id": f"c{int(time.time() * 1000)}", "kind": "challenge", "a": who, "b": them, "status": "live", "world": "live",
                        "players": [self.NAME, them.lower().replace(" ", "_")], "started": int(time.time())}
                fight = Fight("challenge", them, 0, 0.0)
            x, m = flat(contract, obs, mask)
            hist = hist or self.ent.history(x)
            hist.see(x)
            chosen = self.ent.act(who, hist, m, obs, mask, [0], react)
            hist.did(chosen)
            act = [int(v) for v in landing(react, chosen, paced)[0]]  # chosen --reaction-delay ticks before it goes in
            fight.add(r["obs"]["self"], seen(r["obs"]["opponent"]), r["info"].get("hits", []), [], chosen[0], np.zeros(heads, np.int64))
            if r["terminated"] or r["truncated"]:
                meta["winner"] = "a" if r["info"].get("success") else "b" if r["info"].get("died") else None
                meta["status"], meta["ticks_n"] = "done", len(fight.ticks)
                self.matches.publish(meta, fight)
                time.sleep(6)
                return
            if len(fight.ticks) % 10 == 1:
                self.matches.publish(meta, fight)


class Gallery:
    """The checkpoints a gallery puts up (--gallery N): [gallery]'s pick from the ladder, read again at most every
    minute, shared by the gallery's champions; each stands at its own place, weakest to strongest. With kits
    (--gallery-kits) a pick a kit, by the checkpoints' ratings in it ([kit_rows])."""

    def __init__(self, args: argparse.Namespace, entrants: Entrants):
        self.args, self.ent = args, entrants
        self.ladder = pathlib.Path(args.run_dir) / "ladder.json"
        self.lock = threading.Lock()
        self.standing = threading.Lock()  # held by a champion while the world stands it (Champion.run)
        self.picked: dict[str | None, list[str]] = {}
        self.held: list[str | None] = []
        self.read = 0.0

    def at(self, place: int, kit: str | None = None) -> str | None:
        with self.lock:
            if time.time() - self.read > 60:
                nets = [n for n in self.ent.refresh() if n in self.ent.nets]
                self.held = stretches(self.args)
                if getattr(self.args, "model", None):  # the one model at every place, each place a tier by its knobs
                    self.picked = {k: [getattr(self.ent, "one", None)] * self.args.gallery for k in self.held}
                else:
                    self.pick(nets)
                self.read = time.time()
            picked = self.picked.get(kit, []) if kit in self.held else []  # a stretch another run holds: nobody here
            return picked[place] if place < len(picked) else None

    def pick(self, nets: list[str]) -> None:
        """Each held stretch's places from the ladder, its gate lines and the league ([tiers] or [standing])."""
        try:
            rows = json.loads(self.ladder.read_text())["entrants"]
            verdicts, live = self.verdicts()
            champ = getattr(self.ent, "champ", None) if getattr(self.ent, "champ", None) in nets else None
            tiered = getattr(self.args, "tiers", False)
            self.picked = {k: tiers(kit_rows(rows, k), nets, KIT_GAMES if k else 20, verdicts.get(k), champ, live.get(k)) if tiered else
                           standing(kit_rows(rows, k), nets, self.args.gallery, KIT_GAMES if k else 20, verdicts.get(k), champ) for k in self.held}
        except (OSError, ValueError, KeyError):
            pass

    def verdicts(self) -> tuple[dict[str, tuple[float, dict[str, tuple[float, int]]]], dict[str, dict[str, tuple[float, int]]]]:
        """The live-style gate's verdicts (--gate: rs_rl.livecheck's lines, and each rival run's own <dir>/livestyle.jsonl)
        and, from the same lines, each kit's checkpoints against the baseline without forced engagement ([against_baseline]:
        what --tiers orders by); none without a gate file."""
        path = getattr(self.args, "gate", None)
        if not path:
            return {}, {}
        rivals = {pathlib.Path(r.rsplit(":", 1)[0]): r.rsplit(":", 1)[1] for r in getattr(self.args, "rivals", None) or []}
        if getattr(self.ent, "champ_dir", None):  # the league champion is gated by its run's own lines, as a rival's, under its entrant name
            rivals[self.ent.champ_dir] = self.ent.champ.split("/")[0]
        lines: list[dict] = []
        for f in [pathlib.Path(path)] + [d / "livestyle.jsonl" for d in rivals]:
            try:
                lines += [json.loads(line) for line in f.read_text().splitlines() if line.strip()]
            except OSError:
                continue
        at = (getattr(self.args, "run_name", "") or pathlib.Path(self.args.run_dir).name, getattr(self.args, "attack_speed", 0) or 2.0,
              {d.name: p for d, p in rivals.items()}, getattr(self.args, "gate_clicks", 0) or 0)
        return gate(lines, *at), against_baseline(lines, *at)


def against_baseline(lines: list[dict], run: str, attack_speed: float = 2.0, rivals: dict[str, str] | None = None,
                     clicks: int = 0) -> dict[str, dict[str, tuple[float, int]]]:
    """R34: each kit's checkpoints' win rate and fights against the scripted baseline (MacroBaseline in the same kit)
    without forced engagement, pooled over rs_rl.livecheck's lines (--opponent baseline) at [attack_speed], a step a tick
    and [clicks]: the Duel Arena's fight, which the ladder, fought with --engage, does not rate (rl/experiments.jsonl
    r34-engage-read: mixed-2's u250 won 0.05 of these, 0.84 engaged). A checkpoint of [run] by its name, a rival's
    ([rivals]: its run -> its prefix) by <prefix>/u<N>, any other run's (the tier pool's, the league's) by <run>/u<N>, as
    Entrants.load names it."""
    won: dict[str, dict[str, list[float]]] = {}
    for line in lines:
        if line.get("opponent") != "baseline" or line.get("checkpoint") == "baseline" or float(line.get("attack_speed", 0)) != attack_speed \
                or line.get("pace", "trained") != "trained" or int(line.get("clicks", 0)) != clicks or line.get("engage") or line.get("tier"):
            continue
        r, ck = line.get("run"), line["checkpoint"]
        w = won.setdefault(line["kit"], {}).setdefault(ck if r == run else f"{(rivals or {}).get(r, r)}/{ck}", [0.0, 0])
        w[0] += line["win"] * line["fights"]; w[1] += line["fights"]
    return {kit: {n: (w / f, int(f)) for n, (w, f) in by.items() if f} for kit, by in won.items()}


def tier_check(lines: list[dict], attack_speed: float = 2.0, clicks: int = 5) -> dict[str, dict[str, dict]]:
    """The one model's tiers against their bands: each kit's tier lines (rs_rl.livecheck --tier,
    against the baseline in the kit itself at [clicks], unengaged, at [attack_speed]) pooled by tier entry, as the Elo over
    the baseline their win share gives ([over_baseline]) and its 95% interval (Wilson's), each named by the place
    TIER_KNOBS gives that entry on a 400 ms world and read against its band: Novice and Adept theirs, Expert from 200 to
    the Champion's own Elo; the Champion over the Expert."""
    won: dict[tuple[str, str], list[float]] = {}
    for line in lines:
        if line.get("opponent") != "baseline" or not line.get("tier") or float(line.get("attack_speed", 0)) != attack_speed \
                or int(line.get("clicks", 0)) != clicks or line.get("engage") or line.get("pace", "trained") != "trained":
            continue
        w = won.setdefault((line["kit"], line["tier"]), [0.0, 0])
        w[0] += line["win"] * line["fights"]; w[1] += line["fights"]
    out: dict[str, dict[str, dict]] = {}
    for (kit, entry), (w, n) in won.items():
        place = next((i for i in range(len(TIERS)) if kit in TIER_KNOBS and tier_kit(kit, i, 400) == entry), None)
        if place is None or not n:
            continue
        lo, hi = wilson(w, int(n))
        out.setdefault(kit, {})[TIERS[place]] = {"entry": entry, "fights": int(n), "win": round(w / n, 3),
                                                 "elo": round(over_baseline(w / n, int(n))),
                                                 "ci": [round(over_baseline(max(lo, 0.5 / n), int(n))), round(over_baseline(min(hi, 1 - 0.5 / n), int(n)))]}
    for kit, by in out.items():
        champ = by.get("Champion", {}).get("elo", math.inf)
        bands = {"Novice": NOVICE[:2], "Adept": ADEPT[:2], "Expert": (EXPERT, champ), "Champion": (by.get("Expert", {}).get("elo", EXPERT), math.inf)}
        for tier, row in by.items():
            lo, hi = bands[tier]
            row["band"] = [lo, None if hi == math.inf else hi]
            row["in_band"] = lo <= row["elo"] < hi
    return out


def over_baseline(win: float, fights: int) -> float:
    """The Elo over the baseline that a win share [win] of [fights] against it gives (Bradley-Terry's), the share held
    half a fight off 0 and 1."""
    p = min(max(win, 0.5 / fights), 1 - 0.5 / fights)
    return 400 * math.log10(p / (1 - p))


def gate(lines: list[dict], run: str, attack_speed: float = 2.0, rivals: dict[str, str] | None = None,
         clicks: int = 0) -> dict[str, tuple[float, dict[str, tuple[float, int]]]]:
    """The live-style check's verdicts a kit, from rs_rl.livecheck's lines against a maxed scripted main (the residents'
    fight) at [attack_speed]: the scripted baseline's win rate in that kit and each of [run]'s checkpoints' win rate and
    fights, pooled over their lines; a rival run's ([rivals]: its run name -> its prefix on this ladder) by its
    entrant name here (<prefix>/u<N>). A kit without a baseline line has no verdict. (The pure stretch's two
    strongest by the ladder won 0.15 and 0.23 of these fights, the baseline 0.35: a pure against a pure on the ladder
    does not show it.) [clicks]: only the lines at that click budget a tick (rs_rl.livecheck --clicks, R33: the wall's
    Champion's), 0 those without one."""
    won: dict[tuple[str, str], list[float]] = {}
    for line in lines:
        if line.get("opponent") != "maxed" or float(line.get("attack_speed", 0)) != attack_speed or line.get("pace", "trained") != "trained" \
                or int(line.get("clicks", 0)) != clicks or line.get("engage") or line.get("tier"):
            continue  # the live world's fight only: its attack speed, a step a tick, the wall's click budget, no forced engagement
        name = line["checkpoint"]
        if name != "baseline" and line.get("run") != run:
            if line.get("run") not in (rivals or {}):
                continue
            name = f"{rivals[line['run']]}/{name}"
        w = won.setdefault((line["kit"], name), [0.0, 0])
        w[0] += line["win"] * line["fights"]; w[1] += line["fights"]
    out: dict[str, tuple[float, dict[str, tuple[float, int]]]] = {kit: (w / n, {}) for (kit, name), (w, n) in won.items() if name == "baseline" and n}
    for (kit, name), (w, n) in won.items():
        if name != "baseline" and kit in out and n:
            out[kit][1][name] = (w / n, int(n))
    return out


def wilson(k: float, n: int, z: float = 1.96) -> tuple[float, float]:
    """The 95% Wilson interval of a share k of n."""
    if n == 0:
        return 0.0, 1.0
    p = k / n
    mid, half = (p + z * z / (2 * n)) / (1 + z * z / n), z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / (1 + z * z / n)
    return round(mid - half, 3), round(mid + half, 3)


def passes(verdict: tuple[float, dict[str, tuple[float, int]]], name: str) -> bool:
    """Whether the gate lets [name] stand in a kit with [verdict]: checked, and the 95% upper bound of its win rate
    against the maxed main at least the baseline's share there (the intervals, not the point, so a
    main at 198 of 200 against a baseline at 0.995 is not kept off by one fight)."""
    base, checked = verdict
    if name not in checked:
        return False
    win, n = checked[name]
    return wilson(win * n, n)[1] >= base


def lower(verdict: tuple[float, dict[str, tuple[float, int]]], name: str) -> float:
    """The 95% lower bound of [name]'s live-style win rate: what the stretch ranks by (the
    intervals, not the point: among some sixty checkpoints of 200 fights each the best point was a
    lucky draw, p1/u1575 0.635 on its first 200 fights and 0.53 on the next)."""
    win, n = verdict[1][name]
    return wilson(win * n, n)[0]


def gated(rows: list[dict], games: int, verdict: tuple[float, dict[str, tuple[float, int]]]) -> list[str]:
    """[rows]' checkpoints that may stand: rated in enough games, over the ladder's floor and through the gate."""
    fl = floor(rows)
    return [r["name"] for r in rows if r["games"] >= games and (fl is None or r["elo"] >= fl) and passes(verdict, r["name"])]


def leaders(names: list[str], verdict: tuple[float, dict[str, tuple[float, int]]], k: int = 6, fights: int = 400) -> list[str]:
    """Of [names], the top [k] by lower bound that have fewer than [fights] live-style fights: those to top up before
    the stretch is computed, so the leaders stand on equal, larger counts."""
    top = sorted(names, key=lambda c: -lower(verdict, c))[:k]
    return [c for c in top if verdict[1][c][1] < fights]


def stretch(rows: list[dict], nets: list[str], n: int, games: int, verdict: tuple[float, dict[str, tuple[float, int]]] | None) -> list[str]:
    """A kit's [n] champions from its ladder [rows]: over the ladder's floor and, in a kit with a live-style [verdict],
    through the gate and ranked by the 95% lower bound of the live-style win rate (the fight the residents bring)
    rather than the ladder's rating, weakest to strongest as [gallery] spreads them; without a verdict as the ladder
    has them."""
    if verdict is None:
        return gallery(rows, nets, n, games, floor(rows))
    ok = set(gated(rows, games, verdict))
    scored = [{"name": c, "elo": lower(verdict, c), "games": games} for c in nets if c in ok]
    return gallery(scored, nets, n, games)


def standing(rows: list[dict], nets: list[str], n: int, games: int, verdict: tuple[float, dict[str, tuple[float, int]]] | None,
             champ: str | None) -> list[str]:
    """A kit's [n] champions with the league's champion ([champ], --league) at the strongest place when it passes the
    kit's gate ([passes]; a kit without a verdict lets it stand), the other places [stretch]'s from the rest; without it,
    or where it does not pass, [stretch]'s alone."""
    if champ is None or (verdict is not None and not passes(verdict, champ)):
        return stretch(rows, [c for c in nets if c != champ], n, games, verdict)
    return stretch(rows, [c for c in nets if c != champ], n - 1, games, verdict) + [champ]


TIERS = ("Novice", "Adept", "Expert", "Champion")  # a stretch's four places with --tiers, weakest first
# R33 (the owner's numbers): each tier's clicks a 600 ms tick (--tier-clicks), easy to challenger
TIER_CLICKS = (3, 4, 6, 8)


def scaled_clicks(per_600: int, tick_ms: float) -> int:
    """A click budget a 600 ms tick as a world of `tick_ms` ticks gives it: x tick_ms / 600, rounded half up, at least 1
    (Express, 400 ms: 3, 4, 6, 8 -> 2, 3, 4, 5)."""
    return max(1, math.floor(per_600 * tick_ms / 600 + 0.5))


# The one model's tiers (click budget, levels and gear choice, set so each lands at its Elo):
# each kit's Novice to Champion as (levels each trained stat goes lower, held at its floor; a tier down;
# clicks a 600 ms tick), picked by measurement so each lands in its band over the scripted baseline (rl/experiments.jsonl
# r39-wall-tiers; the kernel's Elo at 400 ms in each comment). The clicks are the tiers' own (3, 4, 6, 8: 2-5 at 400 ms);
# the lower tiers a tier down where that still lands (the main's down is a cliff: -697 at Novice's clicks).
TIER_KNOBS: dict[str, tuple[tuple[int, bool, int], ...]] = {
    "pure": ((12, True, 3), (3, True, 4), (2, False, 6), (0, False, 8)),          # -149, 108, 242, 267
    "tribrid": ((30, True, 3), (25, True, 4), (15, False, 6), (0, False, 8)),     # -150, 96, 440, 791
    "nh": ((15, True, 3), (15, True, 4), (5, False, 6), (0, False, 8)),           # -122, 100, 347, 490
    "main": ((0, False, 3), (0, False, 4), (0, False, 6), (0, False, 8)),         # -233, 125, 255, 353
}


def tier_kit(kit: str, place: int, tick_ms: float) -> str:
    """The kit entry (env_reset kit, the kernel's rsk_tier: Duel.tier) of the one model's [place] in [kit]'s stretch on a
    world of [tick_ms] ticks: "<kit>;levels=<n>;down=<0|1>;clicks=<n>", its clicks scaled to the tick ([scaled_clicks])."""
    levels, down, clicks = TIER_KNOBS[kit][place]
    return f"{kit};levels={levels};down={int(down)};clicks={scaled_clicks(clicks, tick_ms)}"
TIER_GAMES = 30  # fights in the kit before a checkpoint takes a tier under the Champion: its rating then about +-125 (95%)
# Each lower tier's band and mark in Elo over the kit's scripted baseline (its floor); the one nearest the mark stands.
# Novice loses to the baseline (wins 9-50% against it, about 30% at its mark): a new player can beat it. Adept beats it
# up to 76% (64% at its mark). Expert runs from 200 over it to the Champion's own rating, its mark the middle of that.
NOVICE, ADEPT, EXPERT = (-400.0, 0.0, -150.0), (0.0, 200.0, 100.0), 200.0


def tiers(rows: list[dict], nets: list[str], games: int, verdict: tuple[float, dict[str, tuple[float, int]]] | None,
          champ: str | None, live: dict[str, tuple[float, int]] | None = None) -> list[str | None]:
    """A kit's four places by difficulty tier ([TIERS]) from its ladder [rows] (a few different Elos,
    so a player or agent picks a less skilled checkpoint to fight and works up the ranks):
    the Champion is [standing]'s strongest (the league's champion where it passes the kit's gate, else the gated
    stretch's best), and under it Novice, Adept and Expert, each the checkpoint with [TIER_GAMES] fights in the kit
    nearest its mark within its band ([NOVICE], [ADEPT], [EXPERT]), none rated over the Champion. The gate and the floor
    hold for the Champion only: the tiers under it are weaker by design and say their ratings. A tier with nobody in
    its band stands empty (None), so each tier keeps its place on the wall. With [live] (the kit's [against_baseline]:
    R34, the Duel Arena's fight, no forced engagement) the tiers under the Champion are read from those fights alone,
    each checkpoint with [TIER_GAMES] of them at the Elo over the baseline its win share gives ([over_baseline]), the
    Champion's own share there its ceiling; the ladder's ratings, fought engaged, are not read for them."""
    top = (standing(rows, nets, 1, games, verdict, champ) or [None])[-1]
    if live:
        ceiling = over_baseline(*live[top]) if top in live else math.inf
        rated = {n: over_baseline(w, f) for n, (w, f) in live.items() if n in nets and n != top and f >= TIER_GAMES}
    elif (base := floor(rows)) is None:
        return [None, None, None, top]
    else:
        elo = {r["name"]: r["elo"] for r in rows}
        ceiling = elo[top] - base if top in elo else math.inf
        rated = {r["name"]: r["elo"] - base for r in rows if r["name"] in nets and r["name"] != top and r["games"] >= TIER_GAMES}

    def near(lo: float, hi: float, mark: float) -> str | None:
        band = [n for n, d in rated.items() if lo <= d < min(hi, ceiling)]
        return min(band, key=lambda n: abs(rated[n] - mark), default=None)
    return [near(*NOVICE), near(*ADEPT), near(EXPERT, math.inf, (EXPERT + ceiling) / 2 if ceiling < math.inf else EXPERT + 100), top]


def floor(rows: list[dict]) -> float | None:
    """The wall's floor in [rows] (one kit's, [kit_rows]): the scripted baseline's rating there, None if it has none."""
    return next((r["elo"] for r in rows if r["name"] == "baseline"), None)


def kit_rows(rows: list[dict], kit: str | None) -> list[dict]:
    """The ladder's rows as [kit]'s: each entrant's rating and fights in that kit (a mixed-build run's ladder writes one
    once it has KIT_GAMES there), else its run's rating with 20 fights or more, as the wall's label falls back to it
    (Gallery.rating on the server: a checkpoint rated before the ladder counted kits has none); the rows for no kit."""
    if not kit:
        return rows
    return [{"name": r["name"], **r["kits"][kit]} if kit in r.get("kits", {}) else r for r in rows
            if kit in r.get("kits", {}) or r["games"] >= 20]


def wall(args: argparse.Namespace, matches: Matches, picks: Gallery) -> list[Champion]:
    """The gallery's champions: --gallery N places, in each kit's stretch for a mixed-build run with --gallery-kits (one
    champion a kit and place, its build fixed to the kit; one in a stretch the run does not hold waits: [stretches]),
    else in the task's own."""
    return [Champion(args, picks.ent, matches, i, picks, kit) for kit in (KITS if args.gallery_kits else [None]) for i in range(args.gallery)]


def kit_list(s: str) -> list[str]:
    """--gallery-kits' value: kits by name, comma-separated."""
    kits = [k for k in s.split(",") if k]
    if bad := [k for k in kits if k not in KITS]:
        raise argparse.ArgumentTypeError(f"not a kit: {', '.join(bad)} (one of {', '.join(KITS)})")
    return kits


def wall_tiers(args: argparse.Namespace) -> dict[str, list[pathlib.Path | None]]:
    """R40: the checkpoint files a wall's gallery stands in each kit it holds, place by place (with --tiers Novice to
    Champion; None where it stands nobody), picked as the wall picks them ([Gallery.at] over the same ladder, gate lines,
    league and tier pool): the seat server's bots fight with whatever the wall [args] (its own arena arguments) stands."""
    contract = for_task(load_contract(), args.task)
    league = pathlib.Path(__file__).resolve().parents[1] / "league" / f"{args.league}.json" if args.league else None
    ent = Entrants(pathlib.Path(args.run_dir), contract, args.rivals, args.rival_every, args.run_name, league=league, pool=args.tier_pool,
                   model=args.model, runs=pathlib.Path(args.runs))
    picks = Gallery(args, ent)
    return {k: [ent.paths.get(n) if (n := picks.at(i, k)) else None for i in range(args.gallery)] for k in stretches(args) if k}


def parser() -> argparse.ArgumentParser:
    """The arena's arguments (rs_rl.seats --wall reads a wall's own with it)."""
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--run-dir", required=True)
    ap.add_argument("--task", default="duel_pure")
    ap.add_argument("--ladder-url", help="a lockstep pool world for the ladder; none: no ladder, only the matches and the champions "
                    "(a host without the RL pool standing the one model's wall: --model needs no ratings)")
    ap.add_argument("--agents", type=int, default=64)
    ap.add_argument("--games", type=int, default=100, help="ladder games an entrant plays")
    ap.add_argument("--match-url", help="the world matches are fought on, at its Duel Arena (the live world: world.rl_arena)")
    ap.add_argument("--token-file", help="the match world's research token (its operator token also serves)")
    ap.add_argument("--champion", action="store_true", help="keep the best checkpoint in the match world's Duel Tournament lobby, taking challenges")
    ap.add_argument("--match-names", nargs=2, default=["rl_red", "rl_blue"], help="the two characters this arena's matches are fought by")
    ap.add_argument("--champion-name", default="rl_champ", help="the champion's character (rl_ and up to 9 more): one a kind of duel")
    ap.add_argument("--gallery", type=int, default=0, help="N (at most 4: a kit's stretch of the row) champions of the task in a row across the Duel Tournament lobby, weakest to strongest, each its own character")
    ap.add_argument("--gallery-kits", type=kit_list, default=[], help="a mixed-build run's wall (comma-separated: pure,tribrid,nh,main): "
                    "--gallery N champions in each kit's stretch, each fixed to that kit, picked and labelled by their ratings in it; "
                    "the live matches are fought in these kits in turn")
    ap.add_argument("--gate", default=None, help="the wall's live-style gate: rs_rl.livecheck's lines (--out); in a kit with the baseline's "
                    "line, a checkpoint stands only once the 95%% upper bound of its win rate against the maxed main reaches the "
                    "baseline's share, and the stretch is ranked by that win rate")
    ap.add_argument("--league", default=None, help="a league track (pvp: rl/league/pvp.json): its champion is an entrant on the ladder and "
                    "stands at the strongest place of every stretch the wall holds whose gate it passes (its run's own livestyle.jsonl), "
                    "read again every minute, so a promotion moves it without a restart")
    ap.add_argument("--tiers", action="store_true", help="the gallery's four places a stretch are difficulty tiers by the kit's rating "
                    "(Novice, Adept, Expert, Champion: arena.tiers), each label led by its tier; the gate and the league hold for the Champion")
    ap.add_argument("--gate-clicks", type=int, default=0, help="R34: the gate reads only the live-style lines at this click budget a tick "
                    "(rs_rl.livecheck --clicks: the Champion's on the match world, 5 at 400 ms); 0 the lines without one")
    ap.add_argument("--tier-clicks", type=lambda s: [int(x) for x in s.split(",")], nargs="?", const=list(TIER_CLICKS), default=None,
                    help="R33: each tier's champion takes a human click budget (env_reset clicks), its clicks a 600 ms tick by tier, Novice to Champion "
                         f"(bare: {','.join(map(str, TIER_CLICKS))}), scaled by the match world's tick (Express: x2/3, rounded, at least 1). Off without it")
    ap.add_argument("--tier-pool", nargs="*", default=[], help="checkpoint files of any run (macro or the combat network) entered on the "
                    "ladder as <run>/u<N>: weaker ones to fill the lower tiers")
    ap.add_argument("--model", default=None, help="R39: the one model at every place of every stretch the wall holds, each "
                    "place its tier by TIER_KNOBS (levels, gear, clicks; env_reset's kit as Duel.tier makes it); `model`: "
                    "rl/league/fight.json's, read again every minute as rs_rl.seats reads it, so one value there swaps the wall")
    ap.add_argument("--runs", default="/runs", help="the RL runs' folder, where --model's checkpoint is found")
    ap.add_argument("--exhibition", action="store_true", help="when nothing is asked for, the ladder's two leaders fight at the Duel Arena again and again")
    ap.add_argument("--exhibition-pause", type=float, default=10.0, help="seconds between exhibition fights")
    ap.add_argument("--run-name", default="", help="the run's name, carried with each checkpoint into the world (pool.sh passes it)")
    ap.add_argument("--rivals", nargs="*", default=[], help="other runs on this ladder, as <run dir>:<prefix> (their checkpoints every --rival-every)")
    ap.add_argument("--rival-every", type=int, default=100)
    ap.add_argument("--reference", default=None, help="a frozen reference set's folder (rs_rl.reference): its entrants play on this ladder at their held ratings")
    ap.add_argument("--engage", action="store_true", help="the ladder's fights force engagement (env_reset engage), for a run trained "
                    "with --engage; the live world's matches and champions are not affected")
    ap.add_argument("--search", nargs="*", default=[], help="checkpoints (u100 ...) also entered as <checkpoint>+search: the look-ahead "
                    "(rs_rl.search) on their triggered rows, with sandbox pairs on the ladder's world (the macro space, --history 1)")
    ap.add_argument("--search-critic", default=None, help="a latest.pt whose critic scores the +search entrants' branches (none: what they paid)")
    ap.add_argument("--search-rows", type=int, default=4, help="rows searched in one batch")
    ap.add_argument("--search-k", type=int, default=4)
    ap.add_argument("--search-horizon", type=int, default=8)
    ap.add_argument("--search-samples", type=int, default=4)
    ap.add_argument("--reaction-delay", type=int, default=0, help="rate at a fixed reaction delay: every entrant's clicks land this many ticks "
                    "after the observation they were chosen on (a person's is mostly 1: rs_rl.latency.HUMAN); a ladder holds fights at "
                    "one delay only (ladder.json's `reaction`). The live world's matches and champions play at it too")
    ap.add_argument("--attack-speed", type=float, default=0, help="the ladder's duels at this attack speed (env_reset attack_speed: 2 is the "
                    "live world's Express dial, where the champions fight; 0: the ladder world's own dial); a ladder holds one (ladder.json's `attack_speed`)")
    ap.add_argument("--seed", type=int, default=7)
    ap.add_argument("--threads", type=int, default=2)
    return ap


def main() -> None:
    torch.backends.mkldnn.enabled = False  # as the trainer's: oneDNN costs this host's cpu about 1 ms a linear (duel.main)
    ap = parser()
    args = ap.parse_args()
    if args.gallery_kits and (not args.gallery or "mixed" not in args.task):
        ap.error("--gallery-kits: a mixed-build task's run (duel_macro_mixed) with --gallery N")
    if args.tiers and args.gallery != len(TIERS):
        ap.error(f"--tiers: --gallery {len(TIERS)}, a place a tier")
    if not args.ladder_url and not args.match_url:
        ap.error("--ladder-url, --match-url or both")
    if args.model and (not args.tiers or not args.gallery_kits):
        ap.error("--model: with --tiers and --gallery-kits (the one model's tiers are kits' places)")
    if args.tier_clicks and (not args.tiers or len(args.tier_clicks) != len(TIERS) or min(args.tier_clicks) < 1):
        ap.error(f"--tier-clicks: with --tiers, {len(TIERS)} budgets of at least 1, Novice to Champion")
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    faulthandler.register(signal.SIGUSR1, all_threads=True)  # kill -USR1 <pid>: every thread's stack in the log
    torch.set_num_threads(args.threads)
    contract = for_task(load_contract(), args.task)
    rng = np.random.default_rng(args.seed)
    league = pathlib.Path(__file__).resolve().parents[1] / "league" / f"{args.league}.json" if args.league else None
    stop = threading.Event()
    # docker stop's SIGTERM ends the arena with its champions logged out (pool.sh arena stops the old container so): a
    # container removed with them standing left eleven nobody stepped beside their successors
    signal.signal(signal.SIGTERM, lambda *_: stop.set())
    champs: list[Champion] = []
    jobs = [threading.Thread(target=Ladder(args, Entrants(pathlib.Path(args.run_dir), contract, args.rivals, args.rival_every, args.run_name, args.reference, league,
                                                          args.tier_pool), rng).run, args=(stop,), daemon=True)] if args.ladder_url else []
    if args.match_url:
        matches = Matches(args, Entrants(pathlib.Path(args.run_dir), contract, run_name=args.run_name))
        jobs.append(threading.Thread(target=matches.run, args=(stop,), daemon=True))
        if args.champion:
            champs.append(Champion(args, Entrants(pathlib.Path(args.run_dir), contract, args.rivals, args.rival_every, args.run_name), matches))
        if args.gallery:
            picks = Gallery(args, Entrants(pathlib.Path(args.run_dir), contract, args.rivals, args.rival_every, args.run_name, league=league, pool=args.tier_pool,
                                           model=args.model, runs=pathlib.Path(args.runs)))
            champs += wall(args, matches, picks)
        jobs += [threading.Thread(target=c.run, args=(stop,), daemon=True) for c in champs]
    for j in jobs:
        j.start()
    try:
        while not stop.is_set() and all(j.is_alive() for j in jobs):
            time.sleep(5)
    finally:
        stop.set()
        leave(args, champs)


def leave(args: argparse.Namespace, champs: list["Champion"]) -> None:
    """The standing champions log out of the match world as the arena stops; one that will not is logged and passed."""
    if not champs:
        return
    world = World(args.match_url, pathlib.Path(args.token_file).read_text().strip() if args.token_file else None)
    for c in champs:
        if c.NAME:
            try:
                name = c.NAME
                c.leave(world)
                log.info("left: %s", name)
            except Exception:  # noqa: BLE001 - the others still go
                log.exception("leaving %s", c.NAME)

if __name__ == "__main__":
    main()
