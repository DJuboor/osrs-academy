"""The house's Bench bots on the Ladder: each model's duel bots from its Bench sessions play rated Ladder duels at a
world's Duel Arena (Express), each model an entrant of its own named by its board row ("claude-opus-5-5@max").

    python -m rs_rl.ladderbots stage --jobs ~/osrs-academy/league/jobs --rows claude-opus-5-5_max ... --out DIR [--stamps S ...]
    python -m rs_rl.ladderbots play DIR [--url URL] [--token-file F] [--only ROW ...]

stage takes each row's latest finished session of each Ladder task (duel-kits, duel-byok) into DIR/<row>/<task>/bot.py
with DIR/<row>/bot.json: its board name, model, the house's character that plays it and its code's tag. play runs every
row on its character through the ladder_bench tool (the research token: --token-file, else ACADEMY_TOKEN): it queues on duel-kits and on
each bring-your-own-kit bracket in turn and plays each match through ladder_step (a Duel Tournament's round too: the world
seats the house's Bench bots in a tournament's empty seats, and a round comes to the bot as a match on whichever ladder the
tournament is fought on, while it waits in a queue), the task's bot run as the Bench's
verifier runs it (rs_rl.grade.Sandboxed: its own process as nobody, held to its folder, no network, the Bench's step
clock); a bot that fails there (too slow, a crash, a tamper) is retired, as the Bench scores it nothing. No model plays:
the bots are the code the models wrote in their sessions. The world keeps what they play out of RL training
(platform.live.Ladder.benchPlays). On a host, deploy/docker/services.yml's ladderbots service plays them (config.yaml
ladder_bots: its world) from <data_dir>/ladder-bots, staged where the jobs are and copied there; the bots stay off the
tree, as the Bench publishes its bots only at the season's end.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import logging
import os
import pathlib
import shutil
import threading
import time
from typing import Any

import numpy as np

from .botview import Schema
from .byok import LADDER, seal_kit
from .client import ToolError, World

log = logging.getLogger("rs_rl.ladderbots")
KITS, BYOK = "duel-kits", "duel-byok"
TASKS = (KITS, BYOK)  # the Bench's tasks the Ladder plays
LADDERS = [KITS] + [f"{BYOK}/{b}" for b in LADDER]
HARNESS = "Claude Code"
HARNESSES = {"claude-code": HARNESS, "rs_rl.benchcodex": "Codex", "rs_rl.benchagy": "Antigravity", "rs_rl.benchopencode": "OpenCode"}
POLL_S = 1.0
DOWN_S = 30.0  # a world that does not answer (a ship's restart) is asked again this much later


def character(model: str, taken: set[str] = frozenset(), effort: str = "") -> str:
    """The house's character for a model's bots: its name without the lab's route prefix or Claude's maker, at most 12
    letters (opus_5_5, gpt_61_terra); a name another row has already ends in the effort's initial (deepseek_v_m)."""
    bare = model.split("/")[-1].removeprefix("claude-").replace("-", "_")
    c = bare.replace(".", "_") if len(bare.replace(".", "_")) <= 12 else bare.replace(".", "")[:12]
    return c if c not in taken else c[:10] + "_" + (effort or "x")[0]


def entrant(name: str) -> str:
    """The bot's Ladder entrant name: the board row's without the lab's route prefix (the server takes 1-24 of a-z, 0-9,
    space, . _ @ -), its model cut short before the effort where the two are longer."""
    bare = name.split("/")[-1]
    model, _, effort = bare.partition("@")
    return bare if len(bare) <= 24 else (model[:23 - len(effort)] + "@" + effort if effort else bare[:24])


def session(job: pathlib.Path) -> dict | None:
    """A finished Bench job's session: its trial's bot.py, the board name (model@effort) and the model; None without one."""
    for result in sorted(job.glob("*/result.json")):
        bot = result.parent / "artifacts" / "app" / "bot.py"
        r = json.loads(result.read_text())
        agent = (r.get("config") or {}).get("agent") or {}
        kw = agent.get("kwargs") or {}
        model, effort = agent.get("model_name") or "", kw.get("reasoning_effort") or kw.get("variant") or ""  # as the board names it
        if bot.is_file() and model and "task_name" in r:
            harness = HARNESSES.get((agent.get("name") or "").split(":")[0], agent.get("name") or HARNESS)
            return {"bot": bot, "model": model, "name": model + (f"@{effort}" if effort else ""), "job": job.name, "harness": harness, "effort": effort}
    return None


def stage(jobs: pathlib.Path, rows: list[str], out: pathlib.Path, stamps: list[str] | None = None) -> list[dict]:
    """Each row's latest finished session of each Ladder task (a job <row>-<task>-<stamp>, the stamp starting with one of
    [stamps] when given) into [out]/<row>/: its bots and bot.json."""
    staged, taken = [], {json.loads(b.read_text())["character"] for b in out.glob("*/bot.json") if b.parent.name not in rows}
    for row in rows:
        found: dict[str, dict] = {}
        for task in TASKS:
            for job in sorted(jobs.glob(f"{row}-{task}-2*"), reverse=True):
                stamp = job.name.removeprefix(f"{row}-{task}-")
                if stamps and not any(stamp.startswith(s) for s in stamps):
                    continue
                if s := session(job):
                    found[task] = s
                    break
        if not found:
            log.warning("%s: no finished session of %s", row, " or ".join(TASKS))
            continue
        names = {s["name"] for s in found.values()}
        if len(names) != 1:
            raise SystemExit(f"{row}: its sessions name different rows: {sorted(names)}")
        d = out / row
        shas = {}
        for task, s in found.items():
            (d / task).mkdir(parents=True, exist_ok=True)
            shutil.copy(s["bot"], d / task / "bot.py")
            shas[task] = hashlib.sha256(s["bot"].read_bytes()).hexdigest()[:8]
        first = next(iter(found.values()))
        meta = {"name": entrant(first["name"]), "model": first["model"], "character": character(first["model"], taken, first["effort"]),
                "harness": first["harness"], "code": "bench " + ", ".join(f"{t} {shas[t]}" for t in TASKS if t in shas), "jobs": {t: s["job"] for t, s in found.items()}}
        (d / "bot.json").write_text(json.dumps(meta, indent=1) + "\n")
        taken.add(meta["character"])
        staged.append(meta)
        log.info("%s: %s on %s (%s)", row, meta["name"], meta["character"], meta["code"])
    return staged


def flat(schema: Schema, obs: dict, mask: dict) -> tuple[np.ndarray, np.ndarray]:
    """ladder_step's answer as the row and masks a bot's process reads (rs_rl.botrun): the entries side by side in the
    contract's order, then the masks head by head."""
    return (np.concatenate([np.asarray(obs[n], np.float32).reshape(-1) for n, _, _ in schema.entries]),
            np.concatenate([np.asarray(mask[h], np.int8).reshape(-1) for h, _ in schema.heads]))


def play_match(world: Any, key: str, bot: Any, schema: Schema, max_steps: int = 4000) -> dict:
    """[bot] (a grade.Player: a Bench bot's process) plays its character's side of its Ladder match through ladder_step
    under the character's [key]: a new Bot for the fight, one step a tick until it ends. Returns the last info."""
    r = world.call("ladder_step", key=key)
    while "waiting" in r:
        r = world.call("ladder_step", key=key)
    new = [0]
    for tick in range(max_steps):
        if "obs" not in r:  # the seat is gone under it (the world restarted, the match closed): no fight to play
            log.info("%s: %s", bot.name, r)
            return {}
        row, mask = flat(schema, r["obs"], r["mask"])
        act = bot.act([0], new, row[None], mask[None], tick)[0]
        new = []
        try:
            r = world.call("ladder_step", key=key, act=[int(a) for a in act])
        except ToolError as e:  # the fight is over under it (a death read on the world's side, a forfeit)
            log.info("%s: %s", bot.name, e)
            return {}
        if r.get("terminated") or r.get("truncated"):
            return r.get("info", {})
    return {}


class Row:
    """One model's bots on the Ladder: its board name, its character and a sandboxed process for each task's bot."""

    def __init__(self, folder: pathlib.Path, isolate: bool = True, player: Any = None):
        self.meta = json.loads((folder / "bot.json").read_text())
        self.name, self.character = self.meta["name"], self.meta["character"]
        if player is None:
            from .grade import Sandboxed
            player = lambda task: Sandboxed(self.name, folder / task / "bot.py", task, isolate=isolate)  # noqa: E731
        self.bots = {t: player(t) for t in TASKS if (folder / t / "bot.py").is_file()}
        self.schemas = {t: Schema(t) for t in self.bots}
        self.kits: dict[str, str | None] = {}

    def ladders(self) -> list[str]:
        """The ladders it plays, in turn: those of its tasks whose bot still runs."""
        return [l for l in LADDERS if (KITS if l == KITS else BYOK) in self.bots and not self.bots[KITS if l == KITS else BYOK].failed]

    def kit(self, bracket: str) -> str | None:
        """Its byok bot's kit for a live-Ladder bracket, asked once: its team for the bracket's coins (None: no limit, as the
        Bench's maxed bracket) and its level budget, sealed as the Ladder takes it (rs_rl.byok.seal_kit); None: the bracket's
        anchor kit (the world's)."""
        if bracket not in self.kits:
            budget, levels = LADDER[bracket]
            team = self.bots[BYOK].team(budget, levels, 1)
            got = seal_kit(team[0] if team else None, bracket)
            self.kits[bracket] = got[0] if got else None
        return self.kits[bracket]

    def enter(self, world: Any, ladder: str | None) -> dict:
        """ladder_bench for its character: in the world, entered, and queued on [ladder] (None: where it stands)."""
        args: dict[str, Any] = {"character": self.character}
        if ladder:
            args |= {"bot": self.name, "model": self.meta["model"], "harness": self.meta.get("harness", HARNESS), "code": self.meta["code"]}
        if ladder == KITS:
            args["ladder"] = KITS
        elif ladder:
            bracket = ladder.split("/")[1]
            args |= {"ladder": BYOK, "bracket": bracket}
            if (k := self.kit(bracket)) is not None:
                args["kit"] = k
        for _ in range(60):
            try:
                r = world.call("ladder_bench", **args)
            except ToolError as e:
                if "kit" in args and "kit" in str(e).lower():  # the live check refused it (the exchange's prices move): the anchor kit
                    log.info("%s: %s: %s; the bracket's anchor kit", self.name, ladder, e)
                    args.pop("kit")
                    continue
                raise
            if "logging_in" not in r:
                if "key" not in r:  # a world without the house's Bench bots (ladder_bench) answers otherwise
                    raise ToolError(f"ladder_bench: {r}")
                return r
            time.sleep(POLL_S)
        raise ToolError(f"{self.character} did not come into the world")

    def play(self, world: Any, stop: threading.Event, rounds: int | None = None) -> int:
        """Its ladders in turn until [stop] (or [rounds] matches): queue, wait for the match, play it, wait for its close."""
        played = 0
        i = 0
        while not stop.is_set() and (rounds is None or played < rounds):
            ladders = self.ladders()
            if not ladders:
                log.warning("%s: every bot failed (%s): retired", self.name, {t: b.failed for t, b in self.bots.items()})
                return played
            ladder = ladders[i % len(ladders)]
            i += 1
            try:
                r = self.enter(world, ladder)
                key = r["key"]
                while not stop.is_set() and r.get("queued") and not r.get("match"):
                    time.sleep(POLL_S)
                    r = self.enter(world, None)
                if not r.get("match"):
                    continue
                m = r["match"]
                on = m.get("ladder") or ladder  # a tournament's round may be on another ladder than the one queued on
                task = KITS if on == KITS else BYOK
                log.info("%s: match %s on %s against %s", self.name, m.get("match"), on, m.get("foe_entrant"))
                play_match(world, key, self.bots[task], self.schemas[task])
                played += 1
                while not stop.is_set() and self.enter(world, None).get("match"):
                    time.sleep(POLL_S)
            except (ToolError, OSError) as e:
                log.warning("%s: %s; again in %ds", self.name, e, DOWN_S)
                stop.wait(DOWN_S)
        return played

    def close(self) -> None:
        for b in self.bots.values():
            b.close()


def play(folder: pathlib.Path, url: str, token: str | None, only: list[str] | None = None, rounds: int | None = None) -> None:
    """Every staged row (or [only] those) on the Ladder at once, one thread a row, until interrupted."""
    rows = [Row(d) for d in sorted(folder.iterdir()) if (d / "bot.json").is_file() and (not only or d.name in only)]
    stop = threading.Event()
    threads = [threading.Thread(target=r.play, args=(World(url, token), stop, rounds), name=r.character, daemon=True) for r in rows]
    for t in threads:
        t.start()
    try:
        for t in threads:
            while t.is_alive():
                t.join(1.0)
    except KeyboardInterrupt:
        stop.set()
    finally:
        for r in rows:
            r.close()


def main(argv: list[str] | None = None) -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(threadName)s %(message)s")
    p = argparse.ArgumentParser(prog="python -m rs_rl.ladderbots", description=__doc__.split("\n\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("stage", help="each row's Ladder bots from its Bench jobs")
    s.add_argument("--jobs", type=pathlib.Path, required=True)
    s.add_argument("--rows", nargs="+", required=True, help="the jobs' row prefixes (claude-opus-5-5_max)")
    s.add_argument("--stamps", nargs="*", help="only jobs stamped so (20261213-03)")
    s.add_argument("--out", type=pathlib.Path, required=True)
    q = sub.add_parser("play", help="the staged rows on the Ladder")
    q.add_argument("folder", type=pathlib.Path)
    q.add_argument("--url", default="http://localhost:7796", help="the world's agent HTTP (Express's)")
    q.add_argument("--only", nargs="*")
    q.add_argument("--rounds", type=int, help="stop each row after this many matches")
    q.add_argument("--token-file", type=pathlib.Path, help="the world's research token (else ACADEMY_TOKEN)")
    a = p.parse_args(argv)
    if a.cmd == "stage":
        stage(a.jobs, a.rows, a.out, a.stamps)
    else:
        play(a.folder, a.url, a.token_file.read_text().strip() if a.token_file else os.environ.get("ACADEMY_TOKEN"), a.only, a.rounds)


if __name__ == "__main__":
    main()
