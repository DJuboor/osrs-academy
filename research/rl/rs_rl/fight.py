"""The fight tool's policy server: a resident plans in language and hands a boss fight to a trained policy (B1, R8).

POST /fight {world, player, key, target, policy, max_ticks} seats the player where they stand in a boss's chamber (the
world's env_seat: their own gear and supplies, nothing reset, the general the chamber's), steps them with the policy once
a tick (a real-time world paces a seat's steps: the click goes in on the tick after the observation it was chosen on)
until the trip ends (a death, the trip's budget) or max_ticks have passed, and answers {result, kills, damage_dealt,
damage_taken, ticks} with the rest of the fight's summary. A target naming the Fight Cave ("Fight Cave", "TzTok-Jad") seats the
player in a cave of their own (walked in by its entrance when they stand outside) with fight.json's caves policy, in the
`caves` task, until Jad dies, they die or the run's budget passes; its kills are Jad's. `world` is the resident's MCP URL; `key` its login key (a
world that takes the character from the key wants it for env_seat). One fight a player at a time. A boss's target with no policy
named takes fight.json's per-target table's (`targets`, R41), which GET /targets serves to the worlds' Group Finder. With
fight.json's `model` set (R39's one model), that one checkpoint plays every place: the default, the cave and
every target; each entry's own policy is its old specialist, the rollback.

python -m rs_rl.fight --port 7830 --runs /runs --token 7796=/tokens/express --token 7797=/tokens/dev [--log-dir /live]
(the research token of each world, by port, read from its file; never logged: it reaches only the environment's tools and
the few a fight walks its player with, platform.agent.Mcp.RESEARCH)

Live play as training data (--log-dir, rs_rl.livelog): a fight on a world whose env_info says log_live (world.rl_log_live, on
for the dev world) is written as one episode under <dir>/bosses or <dir>/caves: each step's observation flat, mask, act and the
fate of the act before (policy; start: played at the next tick's start), the policy and its checkpoint, the target, the
player's kit as the seat read it, and the fight's answer as its outcome.
"""
from __future__ import annotations

import argparse
import hashlib
import hmac
import json
import logging
import pathlib
import threading
import urllib.parse
from collections.abc import Callable
from concurrent.futures import Future, ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import numpy as np

from .client import ToolError, World
from .env import Layout, for_task, load_contract, masks, shaped
from .latency import Reaction
from .livelog import Episode, LiveLog, from_args

log = logging.getLogger("rs_rl.fight")
TASK = "boss_pvm1"  # boss-pvm-1's space: the four generals and the Kalphite Queen
# boss-pvm-1 by default: seated in the owner's own kit it took 1.60 kills a trip at Graardor [1.10, 2.10] to boss-trip-2's
# 0.80 [0.40, 1.20], no deaths in 30 to 3 in 29 (the dev world); boss-trip-2 (trained with a familiar, its own
# trip kit) stays selectable by name. The fallback when an asked-for policy does not load.
POLICY = "boss-pvm-1"
FALLBACK = "boss-pvm-1"
DOOR_SIDES = 2  # a door the click could not reach is tried again from its two side tiles farthest from the chamber
SEAT_DELAY = 1  # a real-time seat's click lands on the tick after its observation (Env.paced)
SEAT_TASK = "boss_seat"  # the combat network's seat (an entity checkpoint): a trip on the player's own kit, its own leave head
SEAT_HOUR_TASK = "boss_seat_hour"  # the seat whose space has the bosses past boss_seat's five (Boss.HOUR_MORE)
HOUR_NAMES = ("dagannoth", "dks", "king black dragon", "kbd", "corporeal", "corp", "giant mole", "chaos elemental")
# R42's team fights (platform.rl.Team, space boss_team): a target's name to its task. A seat there sits in the instance its
# player is in already (a Group Finder member goes down after its people); nobody walks into one
TEAM_TASKS = {"kalphite king": "boss_kalphiteking", "rise of the six": "boss_six"}
LIVE = pathlib.Path(__file__).resolve().parent.parent / "league" / "fight.json"
CAVE_TASK = "caves"  # pvm_survival's whole Fight Cave, wave 1 through Jad (Caves.kt): a cave seat's task, whatever the net
CAVE_TICKS = 20000  # the caves task's budget: a whole run (u477 took 8,285 ticks a run on the engine)
CAVE_NAMES = ("fight cave", "jad", "caves")  # a target naming the Fight Cave (Caves.named, the world's `where`)


def table(live: pathlib.Path = LIVE) -> dict:
    """rl/league/fight.json, or nothing where it is missing or broken."""
    try:
        return dict(json.loads(live.read_text()))
    except (OSError, ValueError):
        return {}


def model(live: pathlib.Path = LIVE) -> str | None:
    """R39's one model (fight.json's `model`): the one checkpoint every place of the file
    plays while it is set, and the seat server's `model`; None (empty): each place its own entry's policy, the specialist."""
    return str(table(live).get("model") or "") or None


def verify(path: pathlib.Path, name: str, live: pathlib.Path = LIVE) -> None:
    """Raises unless [path], the checkpoint of policy [name], is the released file where fight.json pins one: the one
    model's `model_sha256`. The release's SHA256SUMS sits on the host that serves the file, so only a sum in the tree
    tells a swapped one (security review R5, R16)."""
    want = str(table(live).get("model_sha256") or "") if name == model(live) else ""
    if want and (got := hashlib.sha256(path.read_bytes()).hexdigest()) != want:
        raise ValueError(f"{path} is not the released {name}: sha256 {got}, fight.json pins {want}")


def default_policy(live: pathlib.Path = LIVE) -> str:
    """The policy a fight gets when none is named: the one model, else rl/league/fight.json's, the PvM policy that passed
    the live check (60 trips through fight() on the dev world at the seat's one-tick delay, kills and deaths a trip within the
    simulation's interval); else POLICY."""
    return model(live) or str(table(live).get("policy") or POLICY)


def targets(live: pathlib.Path = LIVE) -> dict[str, dict]:
    """fight.json's per-target table (R41): each Group Finder activity's best policy (its `policy`), the boss kit tier its
    member fights in (`kit`, Boss.KITS) and its verdict: "checked" (its live check passed, and a group with its member does
    no worse than without), "not checked", or "underperforms". A target's policy is the one a fight there gets when none
    is named; the worlds read the table through GET /targets (content.system.groupfinder.RlMembers). With the one model
    set, every entry plays it (its own policy kept as `specialist`), its verdict, note and check the model's own
    (`model_checks`; none: not checked)."""
    t = table(live)
    out, m, checks = dict(t.get("targets") or {}), model(live), t.get("model_checks") or {}
    if m:
        out = {k: e | {"policy": m, "specialist": e.get("policy"), "verdict": "not checked", "note": "", "check": ""} | checks.get(k, {})
               for k, e in out.items()}
    return out


def target_policy(target: str, live: pathlib.Path = LIVE) -> str | None:
    """The table's policy for a fight's [target] (a key, or the name a target says: "General Graardor", "K'ril"), or None."""
    t = target.strip().lower()
    for key, e in targets(live).items():
        if t and (key == t or key in t.replace("'", "") or str(e.get("name", "")).lower() == t):
            return e.get("policy") or None
    return None


def is_cave(target: str) -> bool:
    """Whether a fight's target names the Fight Cave: its route (the cave seat, the caves policy) rather than a boss's."""
    return any(n in target.lower() for n in CAVE_NAMES)


def caves_policy(live: pathlib.Path = LIVE) -> str | None:
    """The Fight Cave's policy: the one model, else fight.json's caves entry (its own live check through fight(): caves on
    the dev world against the kernel's simulation of the same net at the seat's one-tick delay), or None."""
    return model(live) or (table(live).get("caves") or {}).get("policy") or None


def checkpoint(runs: pathlib.Path, name: str) -> pathlib.Path:
    """A policy's actor checkpoint: <run> is its newest (latest.pt is the trainer's whole state, not an actor),
    <run>/<uNNNNN> that one."""
    run, _, unit = name.partition("/")
    if not run or "." in run or (unit and not unit.startswith("u")):
        raise ValueError(f"policy {name!r}: a run name, or <run>/u<update>")
    if unit:
        return runs / run / "checkpoints" / f"{unit}.pt"
    found = sorted((runs / run / "checkpoints").glob("u*.pt"))
    if not found:
        raise ValueError(f"policy {name!r}: no checkpoints in {runs / run}")
    return found[-1]


def task_of(runs: pathlib.Path, name: str) -> str:
    """A policy's task, from its run's manifest.json (the trainer's own record); boss_pvm1 where it says none, and for
    boss-pvm-1, whose manifest says boss_pvm: that task's space has grown since, and boss_pvm1 keeps the one it trained in.
    The combat network (rs_rl.unified's manifest, or rs_rl.mix's one model over the union) fights a boss in the seat."""
    if name.partition("/")[0] == FALLBACK:
        return TASK
    try:
        man = json.loads((runs / name.partition("/")[0] / "manifest.json").read_text())
    except (OSError, ValueError):
        return TASK
    return SEAT_TASK if "entity" in man or "union" in man else man.get("task") or TASK


def hour_task(runs: pathlib.Path, name: str, target: str) -> str | None:
    """boss_seat_hour for the combat network at a boss past boss_seat's five (the Kings, KBD, Corp, the Mole, the Chaos
    Elemental: R41), which only that seat's space has; the network maps into any seat's space. None: the run's own task."""
    t = target.lower()
    return SEAT_HOUR_TASK if any(n in t for n in HOUR_NAMES) and task_of(runs, name) == SEAT_TASK else None


def team_task(runs: pathlib.Path, name: str, target: str) -> str | None:
    """A team fight's own task for the combat network at the Kalphite King or Rise of the Six (their observation's team
    and hazard entries exist only in boss_team; the network maps into any seat's space). None: the run's own task."""
    return TEAM_TASKS.get(target.strip().lower()) if task_of(runs, name) == SEAT_TASK else None


MAX_BODY = 64 << 10  # a /fight request is a few names


def base(url: str) -> str:
    """A world's base URL from its MCP URL (http://host:7797/mcp -> http://host:7797)."""
    u = urllib.parse.urlparse(url)
    if not u.hostname or not u.port:
        raise ValueError(f"world {url!r}: http://host:port/mcp")
    return f"{u.scheme}://{u.hostname}:{u.port}"


def answer(fight: dict, ended_early: bool = False) -> dict:
    """The tool's answer from a fight's summary (Boss.settle's info.fight, or env_seat end's)."""
    cave = "waves_cleared" in fight  # a Fight Cave run (Caves.kt's info.fight): its kill is Jad's, its kills the monsters'
    kills = int(bool(fight.get("killed"))) if cave else int(fight.get("kills") or 0)
    result = "died" if fight.get("died") else "killed" if kills else "timeout"
    # a boss's damage: the player's own where the world counts it (a seat's chamber is anyone's: dealt_boss is everyone's)
    dealt = fight.get("dealt_goal") if cave else fight.get("dealt_own", fight.get("dealt_boss"))
    out = {"result": result, "kills": kills, "damage_dealt": int(dealt or 0),
           "damage_taken": int(fight.get("taken") or 0), "ticks": int(fight.get("ticks") or 0)}
    if cave:
        out["monsters_killed"] = int(fight.get("kills") or 0)
    keep = ("general", "boss_left", "minion_kills", "food_used", "doses_used", "hitpoints_left", "prayed_right",
            "wave", "waves_cleared", "goal_left", "jad_swings", "jad_met")
    # why it ended: the world's word (the player took control, a logout), else the fight's own end
    ended = fight.get("ended") or ("max_ticks" if ended_early else "death" if fight.get("died")
                                   else f"left by {fight['left_by']}" if fight.get("left_by")  # the world's leave (Boss's WayOut)
                                   else "TzTok-Jad killed" if cave and kills else "the trip's time ran out")
    return out | {k: fight[k] for k in keep if k in fight} | {"ended": ended}


# the opt-in scripted escape for a person's own character (escape_now): it teleports them out before a likely death
HALF = 0.5  # hitpoints share under which a lethal hit on its way is escaped (above it the policy's own play holds)
ESCAPE_BELOW = 0.35  # hitpoints share with no food left (a tab takes a few ticks to break: hits land meanwhile)
# what an eat heals (of 99) and the self column of the ticks until it opens (Boss.observe: ticks / 3): a shark 20, a
# karambwan 18, a Saradomin brew's dose 16 (15% + 2, its drain besides). A lethal hit is escaped only when no eat opens
# before it lands to cover it (escaping with food left took the seat's trips out at 0.8-1.7 kills, 90-96% of them
# escapes with sharks still carried, most right after an eat had shut the next one for its delay, on the dev world)
HEALS = (("food", 1, "food", "ticks_to_next_eat", 20), ("food", 2, "combo_food", "ticks_to_next_combo_eat", 18),
         ("potion", 5, "brew_doses", "ticks_to_next_drink", 16))
TABS = ("Varrock teleport", "Lumbridge teleport", "Falador teleport", "Camelot teleport", "Ardougne teleport",
        "Watchtower teleport", "Teleport to house")
JEWELLERY = ("Ring of dueling(", "Games necklace(", "Amulet of glory(", "Combat bracelet(", "Skills necklace(")
# a standard spellbook teleport: its Magic level and runes (2009's)
SPELLS = (("Varrock Teleport", 25, {"Law rune": 1, "Air rune": 3, "Fire rune": 1}),
          ("Lumbridge Teleport", 31, {"Law rune": 1, "Air rune": 3, "Earth rune": 1}),
          ("Falador Teleport", 37, {"Law rune": 1, "Air rune": 3, "Water rune": 1}),
          ("Camelot Teleport", 45, {"Law rune": 1, "Air rune": 5}))
STAFFS = {"Air rune": "air", "Fire rune": "fire", "Water rune": "water", "Earth rune": "earth"}


def teleport_plan(obs: dict) -> list[tuple[str, dict]] | None:
    """The best way out the player carries or can cast, as the tool calls that use it (a tab breaks at once; a spell needs
    its level and runes, an elemental staff worn standing in for its runes; jewellery is rubbed or operated and its first
    destination taken), or None."""
    pack = {}
    for i in obs.get("inventory") or []:
        pack[str(i.get("name"))] = pack.get(str(i.get("name")), 0) + int(i.get("count") or i.get("amount") or 1)
    for name, n in (obs.get("runePouch") or {}).items():  # a carried rune pouch's runes: spells draw on them too
        pack[str(name)] = pack.get(str(name), 0) + int(n)
    worn = [str(e.get("name")) for e in obs.get("equipment") or []]
    for tab in TABS:
        if pack.get(tab):
            return [("inventory_option", {"item": tab, "option": "Break"})]
    magic = int(((obs.get("skills") or {}).get("Magic") or {}).get("level") or 1)
    staff = " ".join(worn).lower()
    for spell, level, runes in SPELLS:
        if magic >= level and all(pack.get(r, 0) >= n or (STAFFS.get(r) and f"staff of {STAFFS[r]}" in staff) for r, n in runes.items()):
            return [("cast_spell", {"spell": spell})]
    for name in list(pack) + worn:
        if name.startswith(JEWELLERY) and not name.endswith("(0)"):
            option = "Rub" if name in pack else "Operate"
            return [("inventory_option", {"item": name, "option": option}), ("dialogue_choose", {"option": "1"})]
    return None


def escape_now(obs: dict, mask: dict, cols: list[str]) -> bool:
    """The opt-in scripted escape (fight's `escape`): whether to teleport out now, under ESCAPE_BELOW with nothing left to
    eat or drink, or below half with the hit on its way at its max enough to kill (its style unprayed) even after the best
    eat that opens before it lands ([HEALS]; an eat clicked now goes in on the next tick). It eats and prays for nobody:
    the policy does (the safety layer that did cost boss-seat-1 two thirds of its kills and kept its food head from
    learning; the owner's rule)."""
    me = dict(zip(cols, obs["self"]))
    hp, top = me["hitpoints"] * 99, max(me["max_hitpoints"] * 99, 1)
    left = me["food"] > 0 or me["combo_food"] > 0 or me["brew_doses"] > 0
    # the hit on its way, unless the overhead stops its style (a boss's hit through protection, K'ril's slam, is not)
    styles = (("incoming_melee", "protect_melee"), ("incoming_ranged", "protect_missiles"), ("incoming_magic", "protect_magic"))
    prayed = any(me[i] > 0 and me[p] > 0 for i, p in styles) and not me["incoming_through_prayer"] > 0
    lands = me["incoming_ticks"] * 8  # ticks until the hit on its way lands (Boss.observe: ticks / 8)
    # an eat counts open now (its option open) or on its delay (it opens then); shut with no delay, it does not
    heal = max((h for head, k, col, opens, h in HEALS
                if me.get(col, 0) > 0 and (me.get(opens, 0) > 0 or (len(mask[head]) > k and mask[head][k])) and me.get(opens, 0) * 3 + 1 < lands),
               default=0)
    lethal = me["incoming_ticks"] > 0 and not prayed and hp + heal <= me["incoming_max_hit"] * 99 and hp < HALF * top
    # at 0 the death is under way: no teleport outruns it, and its steps end the fight as the death it is (an escape cast
    # then went off at Lumbridge's respawn and called the death an escape, on the dev world)
    return hp > 0 and ((not left and hp < ESCAPE_BELOW * top) or lethal)


TRAVEL_CALLS = 40  # travel_to walks at most about 150 seconds a call
DOOR_TICKS = 10  # a chamber's door: the step to it and through


def enter(where: Callable[[], dict], travel: Callable[..., dict], click: Callable[..., str],
          calls: int = TRAVEL_CALLS) -> str:
    """Into the named chamber, with no turn of the asker's model in between, so the seat starts on arrival: a player
    waiting in a chamber for a model's turn died there within six seconds on the dev world. The player's own
    travel_to walks to the chamber's door (the planner has no crossing for a killcount door) or, with none, its tile; one
    click on the door goes in. Says how it went in; a way that stops, hits on it or a door that does not open (the game says why: its killcount) hands back with the reason.
    Standing on the door's own tile the click cannot reach it ("I can't reach that": a resident had walked onto it, bench
    boss-trip), so a click that leaves the player outside is tried again from the door's side tiles farthest
    from the chamber, the way in being from outside."""
    w = where()
    if w.get("inside"):
        return "already in the chamber"
    door = w.get("door")

    def walk(goal: dict) -> None:
        for _ in range(calls):
            r = travel(x=goal["x"], y=goal["y"], z=goal["z"])
            if r.get("result") == "arrived":
                return
            if r.get("result") != "in_progress":
                raise ValueError(f"not seated: the way into {w.get('general')}'s chamber stopped ({r.get('result')}: "
                                 f"{r.get('reason')})")
        raise ValueError(f"not seated: still on the way into {w.get('general')}'s chamber after {calls} travel calls")
    walk(door or w)
    if not door:
        if not where().get("inside"):
            raise ValueError("not seated: the way did not let you in")
        return "walked in"
    sides = sorted(({"x": door["x"] + dx, "y": door["y"] + dy, "z": door["z"]} for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))),
                   key=lambda t: -((t["x"] - w["x"]) ** 2 + (t["y"] - w["y"]) ** 2))
    for at in [None] + sides[:DOOR_SIDES]:
        if at is not None:
            walk(at)
        said = click(target=door["name"], option=door["option"], x=door["x"], y=door["y"])
        if where().get("inside"):
            return "walked in"
    raise ValueError(f"not seated: the {door['name']} did not let you in: {said[:300]}")


def take_seat(seat: Callable[[], dict], end: Callable[[], dict]) -> dict:
    """The seat, after ending one the world still holds for the player: this server never seats a player it is fighting
    for already (Server.busy), so a seat it finds is one nobody steps, left by a fight cut off mid-way (the server
    restarted under it), and the world keeps it across logouts (on the dev world every later fight was refused)."""
    try:
        return seat()
    except ToolError as e:
        if "(a seat: end it first)" not in str(e):
            raise
    end()
    return seat()


def run(seat: Callable[[], dict], step: Callable[[list[int]], dict], end: Callable[[], dict],
        choose: Callable[[dict, dict], list[int]], max_ticks: int,
        safety: Callable[[dict, dict], bool] | None = None,
        escape: Callable[[], str] | None = None, leave: int | None = None,
        keep: Callable[[dict, dict, list[int], str], None] | None = None) -> dict:
    """One seated fight: the seat's first observation, then a step a tick with the policy's choice, until the world ends
    it (info.fight), the policy picks its leave head's teleport ([leave], the head's index: the seat ended, then the
    teleport, ended "left"; a world whose seat says `world_leaves` takes the leave itself, by the player's own teleport,
    and ends the fight once it lands: the act goes in as any), the opt-in scripted escape calls for one ([safety]: ended
    "escaped"; on a world that takes the leave, the leave head is set and stepped), or max_ticks pass (then
    the seat is ended and its fight so far answered). A failure mid-fight ends the seat too, so the player is never left
    seated. The answer carries the seat's pace: its steps and those that came after the tick end they were meant for
    (info.late, which the world runs at the next tick's start). [keep]: each step's observation, mask, act and the fate of
    the act before it (new, policy, or start: played at the next tick's start), for the live log."""
    r = seat()
    world_leaves = bool(r.get("world_leaves"))
    ticks = late = 0
    did = "new"

    def pace() -> dict:
        return {"steps": ticks, "late_steps": late}
    try:
        while True:
            act = choose(r["obs"], r["mask"])
            if keep is not None:
                keep(r["obs"], r["mask"], act, did)
            why = "left" if leave is not None and act[leave] == 1 and not world_leaves else "escaped" if safety is not None and safety(r["obs"], r["mask"]) else None
            if why == "escaped" and world_leaves and leave is not None:
                act[leave], why = 1, None  # the world's own leave: its teleport, its landing
            if why and escape is not None:
                fight = end().get("fight") or {}
                how = escape()
                return answer(fight | {"ended": why}) | {"escape": how} | pace()
            r = step(act)
            ticks += 1
            late += bool((r.get("info") or {}).get("late"))
            did = "start" if (r.get("info") or {}).get("late") else "policy"
            if r.get("terminated") or r.get("truncated"):
                return answer(r["info"].get("fight") or {}) | pace()
            if ticks >= max_ticks:
                return answer(end().get("fight") or {}, ended_early=True) | pace()
    except Exception:
        try:
            end()
        except Exception:  # noqa: BLE001 - the seat may be gone already (the world ended it)
            pass
        raise


class Batch:
    """Every live fight's step of one policy in one forward pass: a fight hands in its row and waits; one thread takes the
    rows that have come in and runs them as one batch, the next batch gathering while it runs. A step of a fight a thread
    of its own, each through the net alone, made hundreds of small torch calls a step that each let go of the GIL and
    took it back: past ten fights the threads spent their CPU handing the GIL round (a Fight Cave step's 2.5 ms of
    compute took 40 ms of CPU at ten fights, 49 at forty; the public host's fight server plateaued at 1.4 cores, 25-30
    fights). [rows]: a batch's rows to their answers, in order."""

    def __init__(self, rows: Callable[[list], list]):
        self.rows, self.todo, self.cv = rows, [], threading.Condition()
        threading.Thread(target=self.loop, daemon=True, name="batch").start()

    def __call__(self, row):
        done: Future = Future()
        with self.cv:
            self.todo.append((row, done))
            self.cv.notify()
        return done.result()

    def loop(self) -> None:
        while True:
            with self.cv:
                self.cv.wait_for(lambda: self.todo)
                todo, self.todo = self.todo, []
            try:
                for (_, done), out in zip(todo, self.rows([r for r, _ in todo])):
                    done.set_result(out)
            except Exception as e:  # noqa: BLE001 - each fight of the batch answers it (and ends its seat)
                for _, done in todo:
                    if not done.done():
                        done.set_exception(e)


def entity_rows(net) -> Callable[[list], list]:
    """The combat network's batch: rows of (obs, mask, the fight's clicks on their way) to each one's actions."""
    def rows(todo: list) -> list:
        obs = {k: np.stack([o[k] for o, _, _ in todo]) for k in todo[0][0]}
        mask = {k: np.stack([m[k] for _, m, _ in todo]) for k in todo[0][1]}
        return [[int(v) for v in a] for a in net(obs, mask, queues=[q for _, _, q in todo])]
    return rows


def actor_rows(net) -> Callable[[list], list]:
    """A macro actor's batch: rows of (x, mask), flat, to each one's actions."""
    import torch

    def rows(todo: list) -> list:
        with torch.no_grad():
            return list(net.act(torch.from_numpy(np.stack([x for x, _ in todo])), torch.from_numpy(np.stack([m for _, m in todo])))[0].numpy())
    return rows


class Server:
    """The policies (loaded once each), the worlds' contracts, the seats in progress and each policy's batch."""

    def __init__(self, runs: pathlib.Path, tokens: dict[int, str], live: LiveLog | None = None):
        self.runs, self.tokens, self.live = runs, tokens, live
        self.writer = ThreadPoolExecutor(1)  # episodes to disk off the fight's thread
        self.nets: dict[str, object] = {}
        self.contracts: dict[tuple[str, str], dict] = {}
        self.busy: set[str] = set()
        self.batches: dict[int, Batch] = {}
        self.lock = threading.Lock()

    def authorised(self, url: str, token: str | None) -> bool:
        """Whether a request may name the world at [url]: it carries that world's own research token. The server calls a
        world with its token, at whatever address the request gives, so only someone who already holds the token may give
        one: a stranger's request would otherwise have the token sent to a host of their choosing."""
        try:
            want = self.tokens.get(urllib.parse.urlparse(base(url)).port)
        except ValueError:
            return False
        return bool(want) and hmac.compare_digest((token or "").strip().encode(), want.encode())

    def world(self, url: str) -> World:
        b = base(url)
        port = urllib.parse.urlparse(b).port
        if port not in self.tokens:
            raise ValueError(f"no research token for the world at port {port}")
        return World(b, self.tokens[port])

    def net(self, name: str, contract: dict, task: str = ""):
        """[name]'s policy in [contract]'s space, loaded once a policy and task (the combat network maps into each)."""
        import torch

        from .duel import layout, load_actor
        # a step is a batch of small rows through a small net: torch's default threads (the host's 20 cores) under the
        # host's load took 211 ms a step (one thread: 8 ms), so a seat on a 100 ms world stepped every 2-4 ticks (the dev world);
        # oneDNN off, as the seat server's and the trainers' (about 1 ms a linear on a CPU at these sizes)
        torch.set_num_threads(1)
        torch.backends.mkldnn.enabled = False
        key = f"{name}@{task}" if task else name
        with self.lock:
            if key not in self.nets:
                path = checkpoint(self.runs, name)
                verify(path, name)
                ck = torch.load(path, map_location="cpu", weights_only=True)  # tensors and plain data only (R5)
                if ck.get("arch") == "entity":  # the combat network: its own mapping into the seat's space
                    from .unified import entity_policy
                    self.nets[key] = entity_policy(str(path), contract, delay=SEAT_DELAY)
                    return self.nets[key]
                net, k = load_actor(ck, layout(contract))
                if k != 1:
                    raise ValueError(f"{name} reads {k} ticks of history; this server feeds one")
                self.nets[key] = net
            return self.nets[key]

    def batch(self, net) -> Batch:
        """[net]'s batch, made at its first fight."""
        import torch
        with self.lock:
            if id(net) not in self.batches:
                self.batches[id(net)] = Batch(actor_rows(net) if isinstance(net, torch.nn.Module) else entity_rows(net))
            return self.batches[id(net)]

    def contract(self, url: str, world: World, task: str) -> dict:
        with self.lock:
            if (url, task) not in self.contracts:
                self.contracts[url, task] = for_task(load_contract(world), task)
            return self.contracts[url, task]

    def policy(self, name: str, url: str, world: World, task: str | None = None) -> tuple[str, str, dict, object]:
        """The policy asked for with its task (its run's, or [task]: the cave's), contract and net; boss-pvm-1's when it
        does not load (no checkpoint yet, a space the world no longer serves), except at the cave, which no boss policy
        plays."""
        try:
            task = task or task_of(self.runs, name)
            contract = self.contract(url, world, task)
            return name, task, contract, self.net(name, contract, task)
        except Exception as e:  # noqa: BLE001 - any failure to load is the fallback's turn
            if name == FALLBACK or task == CAVE_TASK:
                raise
            log.warning("policy %s did not load (%s): %s instead", name, e, FALLBACK)
            return self.policy(FALLBACK, url, world)

    def fight(self, body: dict) -> dict:
        import torch

        from .duel import flat
        player = str(body.get("player") or "").strip().lower().replace(" ", "_")
        if not player:
            raise ValueError("fight needs a player")
        url = str(body.get("world") or "")
        world = self.world(url)
        asked = str(body.get("policy") or "").strip()
        target = str(body.get("target") or "").strip()
        cave = is_cave(target)
        default = (caves_policy() or POLICY) if cave else (target_policy(target) or default_policy())
        pick = asked if asked and asked != "default" else default
        name, task, contract, net = self.policy(pick, url, world, CAVE_TASK if cave else team_task(self.runs, pick, target) or hour_task(self.runs, pick, target))
        lay = Layout(contract)
        cap = CAVE_TICKS if cave else 3000
        max_ticks = max(1, min(int(body.get("max_ticks") or (CAVE_TICKS if cave else 1000)), cap))
        key = {"key": body["key"]} if body.get("key") else {}
        # live play kept for training, where the world asks for it
        ep = Episode({"game": "caves" if cave else "bosses", "player": player, "target": target, "policy": name, "task": task,
                      "checkpoint": str(checkpoint(self.runs, name)), "opp": "caves" if cave else "boss"}) \
            if self.live is not None and world.call("env_info").get("log_live") else None

        def keep(obs: dict, mask: dict, act: list[int], did: str) -> None:
            x, m = flat(contract, {k: v[None] for k, v in obs.items()}, {k: v[None] for k, v in mask.items()})
            ep.step(x[0], m[0], act, len(act), did)

        def end() -> dict:
            return world.call("env_seat", player=player, end=True, **key)

        def seat() -> dict:
            r = take_seat(lambda: world.call("env_seat", player=player, task=task, **key,
                                             **({"general": target} if target and not cave else {})), end)
            if ep is not None:
                ep.meta |= {"gear": (r.get("info") or {}).get("kit"), "seat": (r.get("info") or {}).get("general") or target}
            # a world that names the seat's way_out takes the leave head itself (Boss's WayOut); where the chamber allows
            # none of the player's ways it shuts the head, and the policy fights on
            return {"obs": shaped(contract, r["obs"]), "mask": masks(contract, r["mask"]),
                    "world_leaves": "way_out" in (r.get("info") or {})}

        def step(act: list[int]) -> dict:
            return lay.unpack(world.step(player=player, act=act, ticks=1))

        mcp = lambda tool, **a: world.call(tool, player=player, **key, **a)  # noqa: E731

        def click(**a) -> str:
            """The door clicked; the game's messages after it (a killcount short says so) are the answer."""
            try:
                # a few ticks: through the door the chamber attacks at once, and interact waits until the player is
                # idle, which a fight never lets them be (on the dev world: dead before the seat)
                mcp("interact", maxTicks=DOOR_TICKS, **a)
            except (ToolError, ValueError) as e:  # a refusal, or an answer that is not JSON: the messages tell
                said = str(e)[:120]
            else:
                said = ""
            return "; ".join(map(str, mcp("observe", radius=0).get("messages") or [])) or said
        heads = [h["name"] for h in contract["actions"]["heads"]]
        # the way out, asked before the walk in (refused only once in the room, and for want of a teleport the
        # character had: a rune pouch's runes, Trollheim's, a max cape). A world that answers `where` with way_out judges it by the
        # game's own rules and takes the leave itself (Boss's WayOut); an older one leaves it to this server's plan
        plan, need = None, body.get("escape") or "leave" in heads
        w = world.call("env_seat", player=player, task=task, where=target, **key) if target and not cave else {}
        if "way_out" in w:
            if need and str(w["way_out"]).startswith("none"):
                # short: the tool's answer keeps 300 characters of it
                raise ValueError("not seated: no teleport for the policy's leave (a spell you can cast, pouch runes counted;"
                                 f" charged jewellery; a cape; a tablet); you have {w.get('has')}")
        elif need:
            plan = teleport_plan(mcp("observe", radius=0))
            if plan is None:
                raise ValueError("not seated: you carry no teleport (a tab, charged jewellery, or the runes and level for a"
                                 " teleport spell) for the way out")
        cols = next(e for e in contract["observation"] if e["name"] == "self")["columns"]

        def escape() -> str:
            said = []
            for tool, args in plan:
                try:
                    said.append(f"{tool} {args}: {str(mcp(tool, **args))[:80]}")
                except Exception as e:  # noqa: BLE001 - what the teleport answered goes back in the fight's answer
                    said.append(f"{tool} {args}: error {str(e)[:80]}")
            return "; ".join(said)

        ask, queue = self.batch(net), []  # queue: the combat network's clicks of this fight on their way (one tick's)
        # a net trained under reaction delays reads its delay and the click on its way: a seat's is one tick (Env.paced
        # clicks on the tick after the observation), so the queue only shows the last choice; the seat itself delays it
        react = Reaction(1, [h["n"] for h in contract["actions"]["heads"]], net.reaction, np.random.default_rng(0), fixed=1) \
            if getattr(net, "reaction", 0) else None

        def choose(obs: dict, mask: dict) -> list[int]:
            if not isinstance(net, torch.nn.Module):  # the combat network's policy: (obs, mask) batches to actions
                return ask((obs, mask, queue))
            x, m = flat(contract, {k: v[None] for k, v in obs.items()}, {k: v[None] for k, v in mask.items()})
            if react is not None:
                x = np.concatenate([x, react.pending(net.reaction)], 1)
            a = ask((x[0], m[0]))
            if react is not None:
                react.send(a[None])
            return [int(v) for v in a]

        with self.lock:
            if player in self.busy:
                raise ValueError(f"{player} is in a fight already")
            self.busy.add(player)
        try:
            # a target named: walked in first when not there, the seat at once on arrival
            how = enter(lambda: world.call("env_seat", player=player, task=task, where=target, **key),
                        lambda **a: mcp("travel_to", **a), click) if target else ""
            out = run(seat, step, end, choose, max_ticks,
                      safety=(lambda o, m: escape_now(o, m, cols)) if body.get("escape") else None, escape=escape,
                      leave=heads.index("leave") if "leave" in heads else None, keep=keep if ep is not None else None)
        except Exception:
            out = None
            raise
        finally:
            with self.lock:
                self.busy.discard(player)
            if ep is not None:  # a fight cut off is kept too, its outcome null
                self.writer.submit(self.live.write, ep.meta["game"], ep, out)
        out["policy"] = name
        if how:
            out["entered"] = how
        log.info("fight %s %s: %s", player, target or "-", out)
        return out


def handler(server: Server) -> type[BaseHTTPRequestHandler]:
    class Handler(BaseHTTPRequestHandler):
        def reply(self, code: int, out: dict) -> None:
            data = json.dumps(out).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self) -> None:  # noqa: N802
            if self.path == "/targets":  # the per-target table, as the worlds' Group Finder reads it
                return self.reply(200, {k: {"policy": e.get("policy"), "verdict": e.get("verdict", "not checked"), "kit": e.get("kit", "bis"),
                                            "note": e.get("note", "")}
                                        for k, e in targets().items() if e.get("policy")})
            self.reply(200, {"ok": True, "policies": sorted(server.nets)}) if self.path == "/health" else self.reply(404, {})

        def do_POST(self) -> None:  # noqa: N802
            if self.path != "/fight":
                return self.reply(404, {"error": "POST /fight"})
            try:
                n = int(self.headers.get("Content-Length") or 0)
                body = json.loads(self.rfile.read(n) or b"{}") if 0 <= n <= MAX_BODY else None
            except ValueError:
                body = None
            if not isinstance(body, dict):
                return self.reply(400, {"error": "a JSON object of at most 64 KB"})
            if not server.authorised(str(body.get("world") or ""), self.headers.get("X-Academy-Token") or self.headers.get("X-Lab-Token")):  # X-Lab-Token: the header's older name, which older worlds send
                return self.reply(401, {"error": "the named world's research token is needed (X-Academy-Token)"})
            try:
                self.reply(200, server.fight(body))
            except Exception as e:  # noqa: BLE001 - the resident reads the error as the tool's answer
                log.warning("fight failed: %s", e)
                self.reply(200, {"result": f"error: {str(e)[:300]}", "kills": 0, "damage_dealt": 0, "damage_taken": 0, "ticks": 0})

        def log_message(self, *a) -> None:
            pass

    return Handler


class Listener(ThreadingHTTPServer):
    # fights asked for at once (a load test's 100, a Group Finder's start) past the default backlog of 5 were reset
    # before the server read them (a local bench: 49 of 100)
    request_queue_size = 1024


def tokens(pairs: list[str]) -> dict[int, str]:
    """--token PORT=FILE pairs as {port: token}, each read from its file."""
    out = {}
    for p in pairs:
        port, _, path = p.partition("=")
        out[int(port)] = pathlib.Path(path).read_text().strip()
    return out


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", type=int, default=7830)
    ap.add_argument("--runs", default="/runs", help="the RL runs' folder: a policy is <runs>/<name>/latest.pt")
    ap.add_argument("--token", action="append", default=[], help="PORT=FILE: a world's research token, by its agent port")
    ap.add_argument("--log-dir", default=None, help="live play's episodes for training (rs_rl.livelog), of the worlds whose env_info "
                    "says log_live; off without it")
    ap.add_argument("--log-cap-gb", type=float, default=20.0, help="the log folder's cap: the oldest episodes go first past it")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    srv = Server(pathlib.Path(args.runs), tokens(args.token), from_args(args.log_dir, args.log_cap_gb))
    # the default policy loaded before the first fight: loading takes seconds, and a player standing in a boss's
    # chamber unprotected that long is dead on a 100 ms world (the dev world)
    first = [(n, task_of(srv.runs, n)) for n in dict.fromkeys((default_policy(), POLICY, FALLBACK, *(e["policy"] for e in targets().values() if e.get("policy") and e.get("kit"))))]
    first += [(n, CAVE_TASK) for n in [caves_policy()] if n]
    for name, task in first:
        try:
            srv.net(name, for_task(load_contract(), task), task)
        except Exception as e:  # noqa: BLE001 - loaded again (or the fallback) at the first fight
            log.warning("%s not loaded at start: %s", name, e)
    log.info("fight server on :%d, worlds at ports %s, %s loaded", args.port, sorted(srv.tokens), sorted(srv.nets))
    Listener(("0.0.0.0", args.port), handler(srv)).serve_forever()


if __name__ == "__main__":
    main()
