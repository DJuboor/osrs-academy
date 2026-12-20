# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's practice service: a session's bot against its task's hidden panel on the public seeds, played outside
the session as the verifier grades it, and the numbers alone handed back.

A Bench session reaches it by `academy yardstick` and `academy versus baseline` (ask): the bot.py goes over a
Unix socket that bench.sh mounts into the session's container alone (harbor run --mounts; the session's network stays
its model's API alone, and the verifier never has the socket). The service runs in a container of its own beside the
session's, as the verifier's: no network, 4 CPUs and 8 GB, the panel under /root (root's alone), the bot in its own
process as nobody (rs_rl.grade.Sandboxed, rs_rl.botrun's hook). It holds the task's panel and its public seeds, never
the private ones, and answers with numbers: grade's rating and interval with the panel's ratings held, each member's
record against the bot and the task's measurement, or versus' record against the baseline. Its panel is the board's
(rs_rl.leagueboard.fit_task): the verifier's (the hand-written bots and the earlier seasons' Bench bots) and the RL
checkpoints reference.json names (rs_rl.grade.Policy) on the CPU, every game the kernel's (a trading task's the market's
port, which no checkpoint plays). Its image (league/bench/Dockerfile.practice) is the verifier's with torch's CPU build
on root's path alone, so a bot there has what it has in grading and the checkpoints play.

What a run costs is bounded: each session's service plays one run at a time (one connection at a time); a run is at most
the public seeds against each panel member once (the default, quick, plays a checkpoint and a 20-a-side game on a few of
them: QUICK), the panel's own games on them played once and kept (grade.panel_games,
under everything that decides them); at most [slots] runs play at once over every session's service (a lock file a
slot, in a folder they share); and a run whose caller hangs up (a command's timeout) is stopped there.

    academy serve castle-wars --socket /run/practice/practice.sock --panel /root/panel --practice /root/practice \\
        --slots /root/slots --cache /root/cache --reference /root/reference.json --runs /root/runs
"""
from __future__ import annotations

import contextlib
import dataclasses
import fcntl
import hashlib
import json
import logging
import os
import pathlib
import select
import signal
import socket
import tempfile
import time
from collections.abc import Callable, Iterator
from typing import Any

import numpy as np

from . import grade as g
from . import meter

log = logging.getLogger("rs_rl.benchpractice")
SOCKET = "/run/practice/practice.sock"  # where a session finds it (ACADEMY_PRACTICE names another)
MOST_SEEDS = 512  # of a head-to-head with the baseline: it holds one of the slots every session shares
MAX_BOT = 256 << 20  # the most bytes of bot.py a call hands over
SLOTS = 4  # runs at once over every session's service (academy serve --slot-count)
# a quick yardstick's games in the match and round tasks (against a panel member, against a checkpoint: grade.beside's
# trim), and the seconds the whole schedule takes on the service's 4 CPUs; the other tasks play the bot alone, quick already
QUICK = {"duel-kits": (128, 32, 10), "duel-byok": (128, 32, 10), "bounty-hunter": (128, 16, 20), "wilderness": (64, 16, 20),
         "fist-of-guthix": (96, 16, 20), "clan-wars": (16, 4, 20), "castle-wars": (2, 1, 270), "stealing-creation": (2, 1, 240),
         "fight-pit": (16, 4, 160), **dict.fromkeys(g.SIZES, (16, 16, 20))}
CEILING = ("took the whole of every game against every member of the panel on every public seed (won, the other side "
           "dealing or scoring nothing): the rating is at the panel's ceiling, and the measurement is what still moves")


class Gone(Exception):
    """The caller hung up."""


# ---- the session's side ----

def ask(op: str, bot_py: str, task: str, first: str = "bot", full: bool = False, **more: int) -> dict:
    """[op] (yardstick, versus) for [bot_py] on [task] by the session's practice service: its answer, what it says
    meanwhile (a wait, how long the [full] schedule takes) told on the log as it comes."""
    left = meter.games_left()
    if left is not None:
        meter.begin(2 * more.get("seeds", 0) if op == "versus" else 1)
        more["left"] = left  # the service plays no more than these
    path, asked = os.environ.get("ACADEMY_PRACTICE", SOCKET), time.time()
    body = pathlib.Path(bot_py).read_bytes()
    s = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    try:
        s.connect(path)
    except OSError as e:
        raise SystemExit(f"academy {op}: no practice service at {path} ({e.strerror}): it serves a Bench session") from None
    with s:
        s.sendall(json.dumps({"op": op, "task": task, "first": first, "full": full, "bytes": len(body), **more}).encode() + b"\n" + body)
        for line in s.makefile("rb"):  # the write half stays open: the service reads its closing as a hang-up
            msg = json.loads(line)
            if "say" in msg:
                log.info("%s", msg["say"])
            elif "error" in msg:
                raise SystemExit(f"academy {op}: {msg['error']}")
            else:
                got = msg["result"]
                if meter.on() and got.get("simulated"):  # played outside the container, on the session's budget
                    meter.add("yardstick" if op == "yardstick" else "versus", *got["simulated"], asked + got.get("waited", 0), time.time())
                return got
    raise SystemExit(f"academy {op}: the practice service hung up")


# ---- the service ----

def references(task: str, reference: pathlib.Path | None, runs: pathlib.Path | None) -> list[g.Player]:
    """The board's RL checkpoints for [task] (reference.json's {name: {policy: /runs/...}}, read under [runs]) on the
    CPU, as the board plays them; none on a trading task, and a checkpoint that does not play the task is left out, as
    the board's fit leaves it."""
    from . import trading
    if reference is None or task in trading.TASKS:
        return []
    out = []
    for name, ref in json.loads(reference.read_text()).items():
        if "policy" in ref:
            ckpt = pathlib.Path(ref["policy"])
            ckpt = runs / ckpt.relative_to("/runs") if runs else ckpt
            p = g.Policy(name, ckpt, task, device="cpu", rosters=g.rosters_of(reference.parent))
            p.checkpoint = ckpt
            if p.failed:
                log.info("%s: %s", name, p.failed)
            else:
                out.append(p)
    return out


def cache_key(task: str, panel: pathlib.Path, seeds_path: pathlib.Path, extra: list[g.Player]) -> str:
    """Everything that decides the panel's own games: the panel's files, the checkpoints, the seeds, the grader, the view
    and the kernel, and with them the teams' rules, prices and anchors or a trading task's market."""
    from .byok import BRACKETS
    from . import trading
    from .kernel import CRATE
    here = pathlib.Path(__file__).resolve().parent
    libs = sorted(here.glob("librs_kernel.*")) or sorted((CRATE / "target" / "release").glob("librs_kernel.*"))
    h = hashlib.sha256()
    for f in [*sorted(p for p in panel.rglob("*") if p.is_file() and "__pycache__" not in p.parts), seeds_path,
              *(here / f for f in ("grade.py", "botrun.py", "botview.py", "kernel.py", "unified.py")), *libs,
              *(here / f for f in ("byok.py", "byok_items.json", "teams.json") if task in BRACKETS),
              *(here / f for f in ("market.py", "market_items.json", "trading.py") if task in trading.TASKS)]:
        h.update(f.read_bytes())
    for p in extra:
        h.update(p.name.encode() + p.checkpoint.read_bytes() + json.dumps(p.roster, sort_keys=True).encode())
    return h.hexdigest()[:16]


@contextlib.contextmanager
def slot(folder: pathlib.Path, n: int, waiting: Callable[[], bool] | None = None) -> Iterator[int]:
    """One of [n] slots shared by every service with [folder], held while the block runs; [waiting] is called each
    second it waits, and False from it (the caller hung up) gives up with Gone."""
    folder.mkdir(parents=True, exist_ok=True)
    while True:
        for k in range(n):
            f = open(folder / f"slot-{k}", "a+")  # noqa: SIM115 (held while the slot is)
            try:
                fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except BlockingIOError:
                f.close()
                continue
            try:
                yield k
            finally:
                f.close()
            return
        if waiting is not None and not waiting():
            raise Gone
        time.sleep(1.0)


def hung_up(conn: socket.socket) -> bool:
    try:
        return conn.recv(1, socket.MSG_PEEK | socket.MSG_DONTWAIT) == b""
    except BlockingIOError:
        return False
    except OSError:
        return True


def in_child(conn: socket.socket, job: Callable[[], dict]) -> dict:
    """[job] in a forked process group of its own, killed with all it started if the caller hangs up first."""
    r, w = os.pipe()
    pid = os.fork()
    if pid == 0:
        os.setpgid(0, 0)
        os.close(r)
        try:
            with tempfile.NamedTemporaryFile() as count:  # what the run simulates for its caller
                os.environ["ACADEMY_METER"] = count.name
                out = {"result": job()}
                played = meter.rows(pathlib.Path(count.name))
                out["result"]["simulated"] = [round(sum(r["games"] for r in played), 2), sum(r["ticks"] for r in played)]
        except BaseException as e:  # noqa: BLE001 (the caller's answer)
            out = {"error": f"{type(e).__name__}: {e}"}
        data = json.dumps(out).encode()
        while data:
            data = data[os.write(w, data):]
        os._exit(0)
    os.close(w)
    with contextlib.suppress(OSError):
        os.setpgid(pid, pid)
    buf = b""
    try:
        while True:
            ready = select.select([r, conn], [], [], 1.0)[0]
            if r in ready:
                chunk = os.read(r, 1 << 16)
                if not chunk:
                    break
                buf += chunk
            elif conn in ready and hung_up(conn):
                with contextlib.suppress(ProcessLookupError):
                    os.killpg(pid, signal.SIGKILL)
                raise Gone
    finally:
        os.close(r)
        os.waitpid(pid, 0)
    return json.loads(buf) if buf else {"error": "the run ended without an answer"}


@dataclasses.dataclass
class Service:
    """A task's practice service: its panel (tests/panel), its public practice folder (seeds.json, opponents/), the
    board's checkpoints beside the panel ([extra]), the slots' folder and count, and the file of the panel's own games."""

    task: str
    panel: pathlib.Path
    practice: pathlib.Path
    slots: pathlib.Path
    games: pathlib.Path
    extra: list[g.Player]
    n_slots: int = SLOTS
    threads: int = 2
    user: str | None = "nobody"

    def yardstick(self, bot_py: pathlib.Path, full: bool = False, seeds: int = 0, left: int | None = None) -> dict:
        """grade's run of [bot_py] against the panel on the public seeds, its numbers alone: every member on QUICK's seeds,
        on [seeds], or [full], the grader's whole schedule; within the [left] games of the session's budget, where it has one."""
        trim = None if full or self.task not in QUICK else QUICK[self.task][:2]
        seeds_path = self.practice / "seeds.json"
        spec = json.loads((self.panel / "panel.json").read_text())
        most, members = g.n_seeds(g.seeds_of(seeds_path)[0]), len(spec["panel"]) + len(spec.get("season", [])) + len(self.extra)
        if g.ARENAS[self.task].kind == "match":
            if seeds and not full:
                trim = (2 * min(seeds, most),) * 2
            if left is not None:
                asked = trim[0] if trim else 2 * most
                if asked * members > left and (seeds or full):
                    raise ValueError(f"{asked * members} games do not fit the session's budget: {left} left (--seeds N plays each of the panel's {members} on N seeds, two games each)")
                if asked * members > left // 4:  # unasked, a quarter of the rest at most
                    trim = (max(1, left // (4 * members)) // 2 * 2 or 1,) * 2
                if trim and trim[0] * members > left:
                    raise ValueError(f"the panel's {members} need a game each, and the session's budget has {left} left")
        with tempfile.TemporaryDirectory() as out:
            g.grade(self.task, str(bot_py), self.panel, seeds_path, out, threads=self.threads, user=self.user, panel_cache=self.games,
                    extra=self.extra, trim=trim)
            doc = json.loads((pathlib.Path(out) / "grade.json").read_text())
        got: dict[str, Any] = {"task": self.task, "seeds": g.n_seeds(g.seeds_of(seeds_path)[0]), "status": doc["status"],
                               "schedule": "quick" if trim else "full", "rating": doc["rating"], "interval": doc["interval"]}
        if doc["status"] == "ok":
            against = {m: dict(zip(("won", "lost", "drawn"), g.record(doc["h2h"], "bot", m))) for m in doc["panel"]}
            arena = g.ARENAS[self.task]
            games = round(sum(map(sum, (x.values() for x in against.values())))) // (arena.seats - 1 if arena.kind == "round" else 1)
            got |= {"games": got["seeds"] if arena.kind == "score" else games, "against": against, "panel": doc["panel"], "win_share": doc["win_share"], "score_share": doc["score_share"],
                    "measurement": doc["measurement"], "step_errors": doc["bot_errors"], "last_error": doc["bot_error"]}
            if "teams" in doc:  # each bracket's team as it fought, and why one was refused
                got["teams"] = [{k: v for k, v in t.items() if k != "team"} for t in doc["teams"]]
            if all(x["lost"] == x["drawn"] == 0 for x in against.values()):
                got["ceiling"] = CEILING
        return got | {"seconds": doc["seconds"]}

    def versus(self, bot_py: pathlib.Path, first: str, n: int = 0, seed: int = 0) -> dict:
        """The bot and the panel's baseline (academy.head_to_head) on [n] fresh seeds drawn by [seed], or the public ones (0);
        [first] the first named, so the other's lead is told."""
        from .academy import head_to_head
        from .botview import load_bot, schema_of
        schema = schema_of(self.task)
        bot = g.Sandboxed("bot", bot_py, self.task, user=self.user)
        if bot.failed:
            return {"task": self.task, "status": bot.failed}
        base = g.Local("baseline", load_bot(self.panel / "baseline.py"), schema)
        a, b = (bot, base) if first == "bot" else (base, bot)
        try:
            drawn = g.draw_seeds(self.task, n, np.random.default_rng(seed)) if n else g.seeds_of(self.practice / "seeds.json")[0]
            got = head_to_head(a, b, self.task, drawn, self.threads,
                               g.local_bots(self.practice / "opponents", schema))
        finally:
            bot.close()
        return {"task": self.task, "status": bot.failed} if bot.failed else {"status": "ok"} | got

    def warm(self) -> None:
        """The panel's own games on the public seeds, played once and kept (grade.panel_games)."""
        if self.games.is_file():
            return
        seeds = g.seeds_of(self.practice / "seeds.json")[0]
        with slot(self.slots, self.n_slots):
            if self.games.is_file():  # another session's service played them while this one waited
                return
            members = g.panel_of(self.task, self.panel, user=self.user) + self.extra
            try:
                g.panel_games(self.task, members, seeds, self.threads, g.kits_for(self.task, seeds), self.games)
            finally:
                for p in members:
                    p.close()

    def answer(self, conn: socket.socket) -> None:
        """One call: its header line ({op, task, bytes, first}) and its bot.py, then waits and the answer, a JSON line each."""
        def say(msg: dict) -> None:
            conn.sendall(json.dumps(msg).encode() + b"\n")
        f = conn.makefile("rb")
        head = json.loads(f.readline(4096))
        op, n, first = head.get("op"), head.get("bytes"), head.get("first", "bot")
        if op not in ("yardstick", "versus") or first not in ("bot", "baseline"):
            return say({"error": "the service answers yardstick and versus"})
        if head.get("task") != self.task:
            return say({"error": f"this session's service plays {self.task}"})
        if not isinstance(n, int) or not 0 < n <= MAX_BOT:
            return say({"error": f"a bot.py of 1 to {MAX_BOT} bytes"})
        body = f.read(n)
        if len(body) != n:
            return None
        full = bool(head.get("full"))
        fresh = [max(0, int(head.get(k) or 0)) for k in ("seeds", "seed")]
        fresh[0] = min(fresh[0], MOST_SEEDS)
        if op == "yardstick" and full and self.task in QUICK:
            say({"say": f"the grading schedule: about {QUICK[self.task][2]} s, and the bot's own steps on top"})
        told = []

        def waiting() -> bool:
            if not told:
                say({"say": f"waiting for a free slot: at most {self.n_slots} practice runs play at once over the sessions"})
                told.append(1)
            return not hung_up(conn)
        t0 = time.monotonic()
        with tempfile.TemporaryDirectory() as tmp:
            bot_py = pathlib.Path(tmp) / "bot.py"
            bot_py.write_bytes(body)
            with slot(self.slots, self.n_slots, waiting):
                waited = round(time.monotonic() - t0, 1)
                got = in_child(conn, (lambda: self.yardstick(bot_py, full, fresh[0], head.get("left"))) if op == "yardstick" else (lambda: self.versus(bot_py, first, *fresh)))
        if "result" in got:
            got["result"]["waited"] = waited
        # Record exactly which submitted bytes were evaluated, without recording source or bot output.
        result = got.get("result", {})
        event = {"op": op, "task": self.task, "sha256": hashlib.sha256(body).hexdigest(),
                 "ok": result.get("status") == "ok", "wait_s": waited, "elapsed_s": round(time.monotonic() - t0, 3),
                 "requested_seeds": fresh[0], "requested_full": full}
        if op == "versus":
            event.update(seed=fresh[1], first=first)
        for key in ("rating", "schedule", "games", "step_errors"):
            if key in result:
                event[key] = result[key]
        if any(result.get("simulated", [])):
            event["simulated"] = result["simulated"]
        log.info("practice_event %s", json.dumps(event))
        log.info("%s: %s after %.1f s waiting", op, got.get("error") or {k: got["result"].get(k) for k in ("status", "rating", "seconds")}, waited)
        return say(got)


def serve(task: str, path: pathlib.Path, panel: pathlib.Path, practice: pathlib.Path, slots: pathlib.Path, cache: pathlib.Path,
          n_slots: int = SLOTS, threads: int = 2, user: str | None = "nobody", reference: pathlib.Path | None = None,
          runs: pathlib.Path | None = None) -> None:
    """The service for [task] on the socket at [path], one call at a time, until it is stopped."""
    os.environ.setdefault("ACADEMY_METER", os.devnull)  # the kernel counts (a call's run names its own file: in_child)
    seeds_path = practice / "seeds.json"
    if g.seeds_of(seeds_path)[0].get("task") != task:
        raise SystemExit(f"academy serve: {seeds_path} holds another task's seeds than {task}'s")
    extra = references(task, reference, runs)
    svc = Service(task, panel, practice, slots, cache / f"{task}-{cache_key(task, panel, seeds_path, extra)}.json", extra, n_slots, threads, user)
    path.unlink(missing_ok=True)
    srv = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    srv.bind(str(path))
    os.chmod(path, 0o666)  # the session's user connects
    srv.listen(16)
    svc.warm()  # the first call waits on the backlog meanwhile
    log.info("%s: serving on %s, the panel %s", task, path, " ".join(json.loads((panel / "panel.json").read_text())["panel"] + [p.name for p in extra]))
    while True:
        conn, _ = srv.accept()
        with conn:
            try:
                svc.answer(conn)
            except (Gone, OSError, ValueError) as e:
                log.info("a call ended early: %s", type(e).__name__)
