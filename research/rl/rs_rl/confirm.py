"""A Bench confirmation run: a bot played on the real engine (a fixtures world: the dev world) on one of a task's seeds and
kept there as a League replay, which the website's live map plays (/api/league/replays?view=bench).

    python -m rs_rl.confirm BOT.py TASK [--seed J] [--seeds FILE] [--against PANEL.py ...] [--name NAME]
        [--which median|best|practice] [--model WHO] [--scripted] [--url URL] [--player PREFIX] [--graded]

The task's seats are env_reset's own characters (rc1234560_0, ...: a prefix of the run's own, so runs at once on one
world never share a name). In a match the bot plays side a's seats and the opponent (--against, default the task's
baseline) side b's; in a round (fight-pit) the bot seat 0 and the --against bots the rest
in turn; in a score task (jad, zuk, the bosses, corp's, the King's and the Six's whole teams) the bot every seat. With
--seeds (rs_rl.grade.draw_seeds' format: a task's public practice seeds, environment/practice/seeds.json) seed J's draw is
the grader's (rs_rl.grade.kits_of: duel-kits' kit; a bracket, each side in the team it brings for it, sealed as the grader
seals it) and the engine's generator and the fight's own rolls (env_reset's rolls)
start from the seeds' master seed plus J, so on a lockstep world a seed plays the same each time; the engine's rolls are
not the kernel's, so a run shows the bot's play on the engine, not the kernel's fight again. The private seeds
are the season's test set: a seeds file whose hash is a task's published one (tests/seeds.sha256) is refused. The world
keeps every player and NPC within reach of the seats each tick from the reset to the end (league_bench). The bot is code:
no model plays; a hand-written bot is tagged scripted (--scripted, or any bot under research/rl/league) and runs here, any
other as the Bench's verifier runs it (rs_rl.grade.Sandboxed: its own process as nobody, no network, the step clock),
and the world keeps a model's bot's play out of RL training (platform.live.Ladder.benchPlays). A checkpoint (a .pt, the
board's reference row) plays as the board plays it: rs_rl.grade.Policy on the GPU (--device, a capped share of its memory).

With --graded the replay is the graded fight itself: the grader plays the bot on the kernel as it grades it (seed J of
--seeds, the bot's side a's), its record (rs_rl.tape) goes to the world, which draws it on env_reset's characters
(env_playback: no roll of the world's), and the replay's result is the grade's.

The operator token is read from ACADEMY_TOKEN (run it on the host beside the world).
"""
from __future__ import annotations

import argparse
import json
import os
import pathlib
import secrets
import signal
import sys
import time

import numpy as np

from . import byok, replaycheck, tape
from .botview import TASKS, Schema, load_bot
from .client import ToolError, World
from .env import RsSharedVectorEnv
from .grade import (ARENAS, ATTACK_SPEED, CW_TICKS, DUEL_ARGS, GAME_ARGS, JAD_ARGS, SC_TICKS, SEAT_ARGS, TEAM_ARGS, WALK_IN, Local, Player, Policy,
                    Sandboxed, Teams, dungeon_score, kits_of, rosters_of, seeds_of)

LEAGUE = pathlib.Path(__file__).resolve().parents[1] / "league"
# env_reset's arguments for each task on the engine, as the grader's kernel arenas set them (rs_rl.grade.ARENAS): Express's
# attack speed whatever the world's dial, and the games' clocks in ticks (the kernel's), not the world's twenty minutes
# Express's dials as the grader plays them: rune saving for a spell loadout's casts, bolt effects for a ranged one's
BOSS = {k: SEAT_ARGS[k] for k in ("attack_speed", "rune_saving", "bolt_effects", "one_trip")}
FIGHT = {k: v for k, v in GAME_ARGS.items() if k != "staves"}  # the kernel's own: the engine casts from any weapon
SIX_DAY = 1_233_489_600_000 // 86_400_000  # the kernel's Six rises on launch day's sides (six.rs LOCKSTEP_DAY); the world's on its own day
RESET: dict[str, dict] = {
    "duel-kits": {"arms": True, "engage": False, "attack_speed": ATTACK_SPEED, "rune_saving": DUEL_ARGS["rune_saving"]},
    "duel-byok": {"arms": True, "engage": False, "attack_speed": ATTACK_SPEED, "rune_saving": DUEL_ARGS["rune_saving"]},
    "bounty-hunter": FIGHT, "wilderness": FIGHT, "fist-of-guthix": FIGHT, "castle-wars": {**FIGHT, "cw_ticks": CW_TICKS},
    "stealing-creation": {**FIGHT, "sc_ticks": SC_TICKS}, "clan-wars": FIGHT, "fight-pit": FIGHT,
    "jad": {**JAD_ARGS, "wave": 1}, "zuk": {**JAD_ARGS, "wave": 1},  # the whole dungeon at Express's attack speed and bolt effects, as the kernel grades it
    "graardor": {**BOSS, "general": "graardor"}, "zilyana": {**BOSS, "general": "zilyana"}, "corp": {**BOSS, "general": "corp", "room": 4, "walk_back": True},
    "kalphite-king": dict(TEAM_ARGS), "rise-of-the-six": {**TEAM_ARGS, "six_day": SIX_DAY},
}
DUELS = ("duel-kits", "duel-byok", "bounty-hunter", "wilderness")  # a death decides


def private(task: str, seeds_path: pathlib.Path) -> bool:
    """Whether [seeds_path] is [task]'s private seeds: its hash the one the task publishes (tests/seeds.sha256)."""
    published = LEAGUE / "bench" / task / "tests" / "seeds.sha256"
    return published.is_file() and seeds_of(seeds_path)[1] == published.read_text().split()[0].strip()


def brought(task: str, seeds: dict, j: int, players: list[Player], who: list[int], teams: Teams | None = None) -> tuple[list[str] | None, str | None]:
    """The loadout a seat the players bring for seed j's bracket, each side's team sealed as the grader seals it
    (rs_rl.grade.Teams), each Bot told its place; and the run's note: "10,000,000 coins, total level 550: 9,782,460 and 548 v
    ...". None where the seeds give the kits."""
    if "brackets" not in seeds:
        return None, None
    teams = teams or Teams(task, seeds)
    kits, nth = [], {}
    for i, w in enumerate(who):
        k = nth[w] = nth.get(w, -1) + 1
        kits.append(teams.of(players[w], j)[k])
        players[w].sit(i, k, kits[-1], seeds["brackets"][j])
    gold, levels = seeds["brackets"][j]
    spent = [[byok.parse(t) for t, w in zip(kits, who) if w == side] for side in sorted(set(who))]
    return kits, f"{byok.cash(gold)}, total level {levels:,}: " + " v ".join(f"{sum(map(byok.worth, ks)):,} and {sum(map(byok.total_level, ks)):,}" for ks in spent)


def bracket(task: str, seeds: dict, j: int) -> tuple[str | None, int | None]:
    """Seed j's bracket as the replay list shows it ("<10M", Stealing Creation's "8,000 lv", the maxed "Max") and its
    place among the task's brackets, the scarcest 0; (None, None) for a task with none."""
    if "brackets" not in seeds:
        return None, None
    gold, levels = seeds["brackets"][j]
    tiers = [tuple(b) for b in byok.BRACKETS.get(task, ())]
    tier = tiers.index((gold, levels)) if (gold, levels) in tiers else None
    if gold is None:
        return "Max", tier
    if not gold:
        return f"{levels:,} lv", tier
    return "<" + (f"{gold // 1_000_000}M" if gold % 1_000_000 == 0 else f"{gold // 1000}k"), tier


def sides(task: str, seats: int) -> list[int]:
    """Who plays each seat: 0 the bot, k > 0 the k-th opponent (a round's seats one each; a match's side b all the first)."""
    kind = ARENAS[task].kind
    if kind == "score":
        return [0] * seats
    if kind == "round":
        return list(range(seats))
    if task == "stealing-creation":  # the engine's first half is blue
        return [0] * (seats // 2) + [1] * (seats // 2)
    return [s % 2 for s in range(seats)]  # Castle Wars' and the duels' seats alternate


def winner(task: str, who: list[int], infos: list[dict], names: list[str]) -> str | None:
    """The winner's name where a death decides it (a duel, Bounty Hunter, the Wilderness: the side still standing; a
    Fight Pit round: the one seat not dead); a team game's (Castle Wars, Stealing Creation, Clan Wars, Fist of Guthix)
    the side the game says won (a seat's info success); else None, a draw or a score task."""
    died = [bool(i.get("died")) for i in infos]
    if task in DUELS:
        a, b = any(d for d, w in zip(died, who) if w == 0), any(d for d, w in zip(died, who) if w != 0)
        return None if a == b else names[1] if a else names[0]
    if task == "fight-pit":
        standing = [w for d, w in zip(died, who) if not d]
        return names[standing[0]] if len(standing) == 1 else None
    if ARENAS[task].kind == "match":
        won = {w for i, w in zip(infos, who) if i.get("success")}
        return names[won.pop()] if len(won) == 1 else None
    return None


def start(env: RsSharedVectorEnv, seed: int, wait: float = 1800.0):
    """[env]'s reset, once the world lets it: a chamber, pit or game another set holds is refused till that set ends, so
    sets that share one run one after another."""
    until = time.monotonic() + wait
    while True:
        try:
            return env.reset(seed=seed)
        except ToolError as e:
            if "start the set once it ends" not in str(e) or time.monotonic() > until:
                raise
            time.sleep(5)


def score(task: str, infos: list[dict], kills: float = 0.0) -> float | None:
    """A score task's score as the grader scores the kernel's fight (rs_rl.grade.score_of), from the engine's last infos
    (a boss's and a dungeon's in info.fight): a dungeon's kill and time, or its waves cleared and the boss's share dealt;
    a general's kills plus the share dealt of the one standing; a team's [kills] in the trip plus that."""
    if ARENAS[task].kind != "score":
        return None
    f = [i.get("fight") or {} for i in infos]
    # the boss's share left at the end: a seat's fight's at its episode's end, else its last step's (a team's trip ends
    # with its seats' episodes still going, as the grader reads info[10] of a seat still in it)
    left = [float((x or i).get("boss_left", 0.0)) for x, i in zip(f, infos)]
    standing = [1.0 - x for x in left if 0.0 < x <= 1.0]
    if task in ("jad", "zuk"):
        x = f[0]
        return dungeon_score(task, float(bool(x.get("killed"))), float(x.get("ticks", 0)), float(x.get("waves_cleared", 0)),
                             float(x.get("goal_left" if task == "jad" else "zuk_left", 1.0)))
    if ARENAS[task].seats == 1:
        return float(f[0].get("kills", 0)) + (standing[0] if standing else 0.0)
    return kills + (standing[0] if standing else 0.0)


def labels(who: list[int], names: list[str]) -> list[str]:
    """Each seat's name in the replay: its side's bot, numbered where the side holds more than one seat."""
    count = {k: who.count(k) for k in who}
    nth = {k: 0 for k in who}
    out = []
    for k in who:
        nth[k] += 1
        out.append(names[k] + (f" {nth[k]}" if count[k] > 1 else ""))
    return out


def prefix() -> str:
    """A run's own prefix for its seats' names: two runs at once on one world log in different characters (a name is at
    most 12 characters: rc, six digits, the world and the seat)."""
    return f"rc{secrets.randbelow(10**6):06d}"


def run(bot_py: str, task: str, url: str, token: str | None, seed: int = 0, seeds: dict | None = None, against: list[str] | None = None,
        name: str | None = None, which: str | None = None, model: str | None = None, scripted: bool | None = None, player: str | None = None,
        isolate: bool = True, device: str = "cuda", cap: float = 0.05, record: bool = True) -> dict:
    """Plays [bot_py] on [task] on the world at [url] and returns the run (its replay's id unless not [record]: a parity check
    (tests/test_bench_parity.py) plays without one), the score the grader would give it and the last infos."""
    if task not in RESET:
        raise SystemExit(f"{task}: no engine run here yet (one of {', '.join(RESET)})")
    arena = ARENAS[task]
    seats = arena.seats
    who = sides(task, seats)
    against = against or [str(LEAGUE / "bench" / task / "tests" / "panel" / "baseline.py")]
    paths = [bot_py] + [against[(k - 1) % len(against)] for k in range(1, max(who) + 1)]
    names = [name or pathlib.Path(bot_py).stem] + [pathlib.Path(p).stem for p in paths[1:]]
    if scripted is None:
        scripted = LEAGUE in pathlib.Path(bot_py).resolve().parents
    schema = Schema(task)
    # the bot: in this process when it is ours, else as the verifier runs a handed-in one; the opponents are the panel's
    if bot_py.endswith(".pt"):
        players: list[Player] = [Policy(names[0], bot_py, task, device, cap, rosters_of(LEAGUE / "bench"))]
    else:
        players = [Local(names[0], load_bot(bot_py), schema) if scripted else Sandboxed(names[0], bot_py, task, isolate=isolate)]
    players += [Local(n, load_bot(p), schema) for n, p in zip(names[1:], paths[1:])]
    if players[0].failed:
        raise SystemExit(f"{names[0]}: {players[0].failed}")
    at = int(seeds["master"]) + seed if seeds is not None else seed
    reset = {**RESET[task], "rolls": at}  # the fight's own generators from the seed, whatever else the world runs
    env = RsSharedVectorEnv([url], seats, TASKS[task], ticks=1, token=token, player=player or prefix(), reset_args=reset)
    note = None
    if seeds is not None:
        own, note = brought(task, seeds, seed, players, who)
        env.kits = own or kits_of(task, seeds, seed)
    world = World(url, token)
    obs, info = start(env, at)
    players_at = env.players[0]
    rec = None if not record else world.call("league_bench", start=True, players=players_at, task=task, bot=names[0], opponent=names[1] if len(names) > 1 else None,
                     seed=seed, which=which, model=model, scripted=scripted, names=labels(who, names), note=note,
                     **dict(zip(("bracket", "tier"), bracket(task, seeds, seed) if seeds is not None else (None, None))))["id"]
    done, last = np.zeros(seats, bool), [{} for _ in range(seats)]
    mask = info["mask"]
    new = set(range(seats))  # one Bot a seat, as the grader makes one a fight
    # a team's trip runs the whole budget, a member that fell coming back in (a new Bot) and each step a seat's kill
    # counted once, as the grader runs it (rs_rl.grade.scored)
    team, kills = arena.kind == "score" and seats > 1, 0.0
    steps, dealt = 0, 0.0  # the steps the fight ran and the hitpoints every seat dealt in them (a parity check's measures)
    try:
        for t in range(arena.ticks - WALK_IN.get(task, 0) if team else arena.ticks + 10):
            back = [i for i in range(seats) if team and done[i]]
            live = [i for i in range(seats) if team or not done[i]]
            if not live:
                break
            new.update(back)
            acts = np.zeros((seats, len(schema.heads)), np.int32)
            for k, p in enumerate(players):
                rows = [i for i in live if who[i] == k and i not in back]
                if not rows:
                    continue
                o = np.stack([np.concatenate([np.asarray(obs[n][i], np.float32).reshape(-1) for n, _, _ in schema.entries]) for i in rows])
                m = np.stack([np.concatenate([np.asarray(mask[h][i], np.int8).reshape(-1) for h, _ in schema.heads]) for i in rows])
                acts[rows] = p.act(rows, [i for i in rows if i in new], o, m, t)
            new.difference_update(i for i in live if i not in back)
            meta, o, _, m = env.layout.unpack_all(world.step(players=[players_at[i] for i in live], ticks=1, delay=0,
                                                             acts=[None if i in back else [int(a) for a in acts[i]] for i in live]))
            kills += any(meta[j].get("info", {}).get("success") for j, i in enumerate(live) if i not in back)
            fell = [max(0.0, float(m.get("info", {}).get("dealt") or 0)) for m in meta]
            steps, dealt = t + 1, dealt + (max(fell) if team else sum(fell))  # a team's seats each see the boss's whole fall (rs_rl.grade.scored)
            for j, i in enumerate(live):
                for k in obs:
                    obs[k][i] = o[k][j]
                for h in mask:
                    mask[h][i] = m[h][j]
                if i in back:
                    done[i] = False
                elif team:
                    done[i], last[i] = bool(meta[j]["terminated"] or meta[j]["truncated"]), meta[j].get("info", {})
                elif meta[j]["terminated"] or meta[j]["truncated"]:
                    done[i], last[i] = True, meta[j].get("info", {})
    finally:
        result = {"score": score(task, last, kills), "info": last}
        if record:
            result |= world.call("league_bench", finish=rec, winner=winner(task, who, last, names) or "", score=result["score"], info=last)
        world.call("env_logout", players=players_at)
        for p in players:
            p.close()
    return {**result, "errors": players[0].errors, "error": players[0].error, "failed": players[0].failed, "ended": int(done.sum()), "seats": seats,
            "steps": steps, "dealt": dealt}


def graded(bot_py: str, task: str, url: str, token: str | None, seeds: dict, seed: int = 0, against: list[str] | None = None,
           name: str | None = None, which: str | None = None, model: str | None = None, scripted: bool | None = None, player: str | None = None,
           isolate: bool = True, device: str = "cuda", cap: float = 0.05, chunk: int = 100) -> dict:
    """[bot_py]'s graded fight on [task]'s seed [seed] (the grader's own, on the kernel) drawn on the world at [url] and
    kept as its replay: the run's result is the grade's row, and the world's last hitpoints and deaths a seat each."""
    if task not in RESET:
        raise SystemExit(f"{task}: no engine run here yet (one of {', '.join(RESET)})")
    arena = ARENAS[task]
    against = against or [str(LEAGUE / "bench" / task / "tests" / "panel" / "baseline.py")]
    names = [name or pathlib.Path(bot_py).stem, *(pathlib.Path(p).stem for p in against)]
    if scripted is None:
        scripted = LEAGUE in pathlib.Path(bot_py).resolve().parents
    schema = Schema(task)
    if bot_py.endswith(".pt"):
        bot: Player = Policy(names[0], bot_py, task, device, cap, rosters_of(LEAGUE / "bench"))
    else:
        bot = Local(names[0], load_bot(bot_py), schema) if scripted else Sandboxed(names[0], bot_py, task, isolate=isolate)
    others = [Local(n, load_bot(p), schema) for n, p in zip(names[1:], against)]
    if arena.kind == "round":
        others = tape.opponents(others, arena.seats - 1)
    names = [names[0], *(p.name for p in others)]
    try:
        if bot.failed:
            raise SystemExit(f"{names[0]}: {bot.failed}")
        teams = Teams(task, seeds) if "brackets" in seeds else None
        rec = tape.graded(task, bot, others if arena.kind == "round" else others[0], seeds, seed, teams=teams)
        for player_bot in (bot, *others):
            # the bot's own errors are steps it stood still, as in its grade; a panel bot's are a fault of ours
            if player_bot.failed or player_bot.errors and player_bot is not bot:
                raise RuntimeError(f"{task}: {player_bot.name} failed during recording: {player_bot.failed or player_bot.error}")
        # the teams the graded fight was fought with, not ones the world draws
        kits, note = brought(task, seeds, seed, [bot, *others], rec["sides"], teams)
    finally:
        for p in (bot, *others):
            p.close()
    reset = dict(RESET[task])
    if task == "stealing-creation":
        reset["sc_plan"] = rec["frames"][0]["s"]["plan"]
    env = RsSharedVectorEnv([url], arena.seats, TASKS[task], ticks=1, token=token, player=player or prefix(), reset_args=reset)
    env.kits = kits or kits_of(task, seeds, seed)
    world = World(url, token)
    start(env, int(seeds["master"]) + seed)
    players_at = env.players[0]
    who = rec["sides"]
    row = rec["result"]
    rec_id = world.call("league_bench", start=True, tape=True, players=players_at, task=task, bot=names[0], opponent=names[1] if arena.kind != "score" else None,
                        seed=seed, which=which, model=model, scripted=scripted, names=labels(who, names[:max(who) + 1]), note=note,
                        **dict(zip(("bracket", "tier"), bracket(task, seeds, seed))))["id"]
    try:
        out = world.call("env_playback", record=rec, players=players_at)
        while not out["done"]:
            # its own run (another Bench run on the world plays its own), and a resent call plays nothing twice
            before = out["at"]
            out = world.call("env_playback", ticks=chunk, players=players_at, **{"from": before})
            if out["at"] <= before:
                raise RuntimeError(f"{task}: playback made no progress at frame {before}")
        if out["at"] != len(rec["frames"]):
            raise RuntimeError(f"{task}: playback stopped at {out['at']} of {len(rec['frames'])} frames")
        won = {"win": names[0], "loss": names[1]}.get(row.get("result")) if arena.kind != "score" else None
        if arena.kind == "round":  # the last one standing
            won = next((names[w] for w, place in zip(who, row["places"]) if place == arena.seats - 1), None)
        result = world.call("league_bench", finish=rec_id, stage=True, expected_frames=len(rec["frames"]),
                            winner=won or "", score=row.get("score"), info=rec["info"])
        replaycheck.verify_export(result.pop("gzip"), rec_id, rec)
        world.call("league_bench", accept=rec_id)
    except BaseException:
        world.call("league_bench", discard=rec_id)
        raise
    finally:
        try:
            world.call("env_playback", end=True, players=players_at)
        finally:
            world.call("env_logout", players=players_at)
    if task == "castle-wars":
        length, first, tile = replaycheck.longest_standoff(rec["frames"])
        result["longest_standoff"] = {"ticks": length, "frame": first, "tile": tile}
    return {**result, "verified_frames": len(rec["frames"]), "graded": row, "played": {k: out[k] for k in ("hp", "deaths", "score")}, "last": rec["frames"][-1]["a"], "seats": arena.seats}


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(prog="python -m rs_rl.confirm", description=__doc__.split("\n\n")[0])
    p.add_argument("bot")
    p.add_argument("task", choices=sorted(RESET))
    p.add_argument("--seed", type=int, default=0, help="the seed's index in --seeds, else the engine's seed itself")
    p.add_argument("--seeds", help="the task's seeds file (rs_rl.grade.draw_seeds)")
    p.add_argument("--against", action="append", help="the opponent's bot.py (repeat for a round's other seats); default the task's baseline")
    p.add_argument("--name", help="the bot's name on the board (default its file's)")
    p.add_argument("--which", choices=["median", "best", "practice"])
    p.add_argument("--model", help="who wrote the bot, as declared")
    p.add_argument("--scripted", action="store_true", default=None, help="a hand-written bot (default: any under research/rl/league)")
    p.add_argument("--url", default="http://localhost:7797", help="the world's agent HTTP (the dev world's)")
    p.add_argument("--player", help="the seats' names' prefix (default: one of the run's own)")
    p.add_argument("--device", default="cuda", help="a checkpoint's device")
    p.add_argument("--cap", type=float, default=0.05, help="a checkpoint's share of the GPU's memory")
    p.add_argument("--graded", action="store_true", help="the replay is the graded fight itself (needs --seeds)")
    a = p.parse_args(argv)
    signal.signal(signal.SIGTERM, lambda *_: sys.exit(143))  # a stopped run still finishes its recording (run's finally)
    if a.seeds and private(a.task, pathlib.Path(a.seeds)):
        raise SystemExit(f"{a.seeds}: {a.task}'s private seeds, the season's test set: never replayed (a practice seed: environment/practice/seeds.json)")
    seeds = json.loads(pathlib.Path(a.seeds).read_text()) if a.seeds else None
    if a.graded:
        if seeds is None:
            raise SystemExit("--graded plays a seed of --seeds")
        print(json.dumps(graded(a.bot, a.task, a.url, os.environ.get("ACADEMY_TOKEN"), seeds, a.seed, a.against, a.name, a.which, a.model, a.scripted,
                                a.player, device=a.device, cap=a.cap)))
        return
    print(json.dumps(run(a.bot, a.task, a.url, os.environ.get("ACADEMY_TOKEN"), a.seed, seeds, a.against, a.name, a.which, a.model, a.scripted, a.player,
                         device=a.device, cap=a.cap), indent=1))


if __name__ == "__main__":
    main()
