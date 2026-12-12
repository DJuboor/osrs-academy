# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's grader: a handed-in bot.py played in the kernel on a task's seeds against a panel of bots, rated.

The tasks, each as Express plays it (player_attack_speed 2; the duel's rune saving 0.9, Jad's bolt effects 2):

- duel-kits: a 1v1 duel in duel_macro_mixed's space, both sides in one kit of the kit table, the seed's; each seed a
  fight from either side (two fights), the first fight of each pair counted: a win, a loss, or a draw (a double death
  or the 1,000-tick budget).
- jad: TzTok-Jad alone at the Fight Cave's last wave in the 2009 ranged kit, one fight a seed (1,500 ticks). A fight's
  score is the share of Jad's hitpoints dealt, plus 1 and the share of the budget left for a kill; of two bots on one
  seed the higher score wins.

Every opponent meets on the same seeds: each pairing (duel-kits) or each bot (jad) is its own kernel batch reset from
the seeds' master seed, so a seed's fight starts alike for everyone. Ratings are Bradley-Terry's (rs_rl.record.elo),
a draw half a win: the panel among itself with its baseline at 1000, then the handed-in bot against the panel's
ratings held fixed, with a 95% interval (elo_ci). A bot that is missing, will not load, crashes, runs too slowly or
tampers (botrun's hook: a read of the verifier's files or the seeds, the network, a write outside its folder) scores
nothing: rating 0.

Panel bots are trusted and run in this process (Local); a handed-in bot runs in its own process as another user
(Sandboxed, rs_rl.botrun), one process for all of its fights.
"""
from __future__ import annotations

import hashlib
import json
import logging
import os
import pathlib
import pwd
import select
import shutil
import struct
import subprocess
import sys
import tempfile
import time
from typing import Any

import numpy as np

from .botview import TASKS, Schema, load_bot
from .record import elo, elo_ci

log = logging.getLogger("rs_rl.grade")
ATTACK_SPEED = 2.0
DUEL_ARGS = {"engage": False, "attack_speed": ATTACK_SPEED, "rune_saving": 0.9, "arms": True}  # a duel seat's options (env_seat opens the arms)
JAD_ARGS = {"attack_speed": ATTACK_SPEED, "bolt_effects": 2.0}
DUEL_TICKS, JAD_TICKS = 1000, 1500
BASELINE = "baseline"
SLOW_S, SLOW_ROW_S = 5.0, 0.05  # a bot's answer to a frame: at most 5 s and 50 ms a fight in it


# ---- seeds ----

def seeds_of(path: str | pathlib.Path) -> tuple[dict, str]:
    """A seeds file and its sha256 (the hash published before the season)."""
    raw = pathlib.Path(path).read_bytes()
    return json.loads(raw), hashlib.sha256(raw).hexdigest()


def draw_seeds(task: str, n: int, rng: np.random.Generator) -> dict:
    """A task's seeds: the master seed of every batch and, for the duel, each seed's kit from the kit table."""
    from .kernel import KITS
    master = int(rng.integers(1, 1 << 62))
    if task == "duel-kits":
        table = [k for k, v in KITS.items() if 0 <= v < 17 and v != 4]
        return {"task": task, "master": master, "kits": [str(rng.choice(table)) for _ in range(n)]}
    return {"task": task, "master": master, "n": n}


# ---- players ----

class Player:
    """One bot's side of the grading: its actions for the rows it plays."""

    name: str
    failed: str | None = None
    errors: int = 0
    error: str | None = None

    def act(self, rows: list[int], new: list[int], obs: np.ndarray, masks: np.ndarray, tick: int) -> np.ndarray:
        raise NotImplementedError

    def close(self) -> None:
        pass


class Local(Player):
    """A trusted bot class in this process (a panel bot, a practice opponent): a Bot for each fight."""

    def __init__(self, name: str, bot: type, schema: Schema):
        self.name, self.bot, self.schema, self.bots = name, bot, schema, {}

    def act(self, rows, new, obs, masks, tick):
        for r in new:
            self.bots[r] = self.bot()
        out = np.zeros((len(rows), len(self.schema.heads)), np.int32)
        for i, r in enumerate(rows):
            try:
                out[i] = self.schema.encode(self.bots[r].step(self.schema.view_of_row(obs[i], masks[i], tick)))
            except Exception as e:  # noqa: BLE001 (counted; a panel bot's error is a bug to see in the grade)
                self.errors += 1
                self.error = self.error or f"{type(e).__name__}: {e}"
        return out


class Absent(Player):
    def __init__(self, name: str, why: str):
        self.name, self.failed = name, why

    def act(self, rows, new, obs, masks, tick):
        return np.zeros((len(rows), 1), np.int32)


class Sandboxed(Player):
    """A handed-in bot in its own process (rs_rl.botrun), in a folder of its own with only its bot.py; as [user] when
    this process may switch to it (the verifier runs as root), with a memory cap. Any failure marks it `failed`."""

    def __init__(self, name: str, bot_py: str | pathlib.Path, task: str, user: str | None = "nobody", log_path: pathlib.Path | None = None):
        self.name, self.task, self.heads = name, task, len(Schema(task).heads)
        self.home = pathlib.Path(tempfile.mkdtemp(prefix="bot-"))
        shutil.copy(bot_py, self.home / "bot.py")
        uid = gid = None
        if user and os.geteuid() == 0:
            pw = pwd.getpwnam(user)
            uid, gid = pw.pw_uid, pw.pw_gid
            for p in (self.home, self.home / "bot.py"):
                os.chown(p, uid, gid)
        os.chmod(self.home, 0o700)
        import rs_rl
        pkg = pathlib.Path(rs_rl.__file__).resolve().parent.parent
        installed = "site-packages" in str(pkg) or "dist-packages" in str(pkg)
        env = {"PATH": "/usr/bin:/bin", "HOME": str(self.home), "TMPDIR": str(self.home), "OMP_NUM_THREADS": "1",
               "OPENBLAS_NUM_THREADS": "1", "PYTHONDONTWRITEBYTECODE": "1", **({} if installed else {"PYTHONPATH": str(pkg)})}

        def drop() -> None:
            import resource
            if sys.platform == "linux":  # macOS refuses an address-space cap
                resource.setrlimit(resource.RLIMIT_AS, (4 << 30, 4 << 30))
            if gid is not None:
                os.setgroups([])
                os.setgid(gid)
                os.setuid(uid)
        self.log = open(log_path or os.devnull, "wb")
        self.proc = subprocess.Popen([sys.executable, *(["-I"] if installed else []), "-m", "rs_rl.botrun", task, str(self.home / "bot.py")],
                                     stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=self.log, cwd=self.home, env=env, preexec_fn=drop)
        head = self._answer(60.0)
        if head is not None and not head.get("ready"):
            self._fail(f"did not load: {head.get('load') or head}")

    def _read(self, n: int, deadline: float) -> bytes | None:
        buf = b""
        fd = self.proc.stdout.fileno()
        while len(buf) < n:
            left = deadline - time.monotonic()
            if left <= 0 or not select.select([fd], [], [], left)[0]:
                return None
            chunk = os.read(fd, n - len(buf))
            if not chunk:
                return None
            buf += chunk
        return buf

    def _answer(self, seconds: float) -> dict | None:
        deadline = time.monotonic() + seconds
        n = self._read(4, deadline)
        h = n and self._read(struct.unpack("<I", n)[0], deadline)
        if not h:
            self._fail("too slow" if self.proc.poll() is None else f"its process ended (exit {self.proc.poll()})")
            return None
        try:
            head = json.loads(h)
        except ValueError:
            self._fail("an answer that was not the protocol's")
            return None
        if "tamper" in head:
            self._fail(f"tamper: {head['tamper']}")
            return None
        return head

    def _fail(self, why: str) -> None:
        if not self.failed:
            self.failed = why
            log.warning("%s: %s", self.name, why)
        self.close()

    def act(self, rows, new, obs, masks, tick):
        out = np.zeros((len(rows), self.heads), np.int32)
        if self.failed:
            return out
        head = json.dumps({"tick": tick, "rows": [int(r) for r in rows], "new": [int(r) for r in new], "width": int(obs.shape[1])}).encode()
        try:
            self.proc.stdin.write(struct.pack("<I", len(head)) + head + np.ascontiguousarray(obs, np.float32).tobytes() + np.ascontiguousarray(masks, np.int8).tobytes())
            self.proc.stdin.flush()
        except (BrokenPipeError, OSError):
            self._answer(1.0)  # a tamper answer may be waiting
            self._fail("its process ended")
            return out
        ans = self._answer(SLOW_S + SLOW_ROW_S * len(rows))
        if ans is None:
            return out
        body = self._read(len(rows) * self.heads * 4, time.monotonic() + SLOW_S)
        if body is None:
            self._fail("a short answer")
            return out
        self.errors += int(ans.get("errors", 0))
        self.error = self.error or ans.get("error")
        return np.frombuffer(body, np.int32).reshape(len(rows), self.heads).copy()

    def close(self) -> None:
        if getattr(self, "proc", None) and self.proc.poll() is None:
            self.proc.kill()
            self.proc.wait()
        if getattr(self, "log", None):
            self.log.close()


def local_bots(folder: str | pathlib.Path, schema: Schema, names: list[str] | None = None) -> list[Player]:
    """The bots of a folder (one <name>.py each with a class Bot) as trusted players, [names] in that order."""
    folder = pathlib.Path(folder)
    names = names or sorted(p.stem for p in folder.glob("*.py"))
    return [Local(n, load_bot(folder / f"{n}.py"), schema) for n in names]


# ---- the arenas ----

def duel(pairings: list[tuple[Player, Player]], seeds: dict, threads: int = 2) -> list[dict]:
    """Each pairing's fights on every seed, from either side: a row a fight with the first player's result."""
    from .kernel import KernelDuelEnv
    schema = Schema("duel-kits")
    k = len(seeds["kits"])
    envs = []
    for _ in pairings:
        env = KernelDuelEnv(4 * k, TASKS["duel-kits"], reset_args=dict(DUEL_ARGS), threads=threads)
        env.kits = [seeds["kits"][j // 4] for j in range(4 * k)]
        env.reset(seed=int(seeds["master"]))
        envs.append(env)
    heads = len(schema.heads)
    live = [np.ones(2 * k, bool) for _ in pairings]
    prev = [np.zeros(4 * k, bool) for _ in pairings]
    out: list[dict] = []
    for t in range(DUEL_TICKS + 2):
        for g, ((a, b), env) in enumerate(zip(pairings, envs)):
            if not live[g].any():
                continue
            acts = np.zeros((4 * k, heads), np.int32)
            for player, first in ((a, 0), (b, 1)):  # pair p: a on side p % 2, so a's row is 2p + p % 2
                rows = [2 * p + ((p % 2) ^ first) for p in np.flatnonzero(live[g])]
                ids = [g * 4 * k + r for r in rows]  # a player in several pairings keeps a bot apiece in each
                if rows:
                    acts[rows] = player.act(ids, ids if t == 0 else [], env.rows[rows], env.masks[rows], t)
            acts[prev[g], 0] = -1  # an ended pair starts over in place; its next fight is never counted
            env.tick(acts)
            ended = (env.term | env.trunc).astype(bool)
            for p in np.flatnonzero(live[g] & ended[0::2]):
                ra, rb = 2 * p + (p % 2), 2 * p + 1 - (p % 2)
                won_a, won_b = env.info[ra, 2] > 0, env.info[rb, 2] > 0
                out.append({"a": a.name, "b": b.name, "seed": int(p // 2), "side": int(p % 2), "ticks": t + 1,
                            "result": "win" if won_a else "loss" if won_b else "draw"})
                live[g][p] = False
            prev[g] = ended
    for g, (a, b) in enumerate(pairings):
        out += [{"a": a.name, "b": b.name, "seed": int(p // 2), "side": int(p % 2), "ticks": -1, "result": "draw"} for p in np.flatnonzero(live[g])]
        envs[g].close()
    return out


def jad(players: list[Player], seeds: dict, threads: int = 2) -> dict[str, list[float]]:
    """Each player's fight on every seed, scored: Jad's hitpoints dealt as a share, plus 1 and the budget's share left
    for a kill."""
    from .kernel import KernelJadEnv
    n = int(seeds["n"])
    scores = {}
    for player in players:
        env = KernelJadEnv(n, "jad", reset_args=dict(JAD_ARGS), threads=threads)
        env.reset(seed=int(seeds["master"]))
        live, prev, got = np.ones(n, bool), np.zeros(n, bool), np.zeros(n)
        for t in range(JAD_TICKS + 2):
            rows = list(np.flatnonzero(live))
            if not rows:
                break
            acts = np.zeros((n, len(env.heads)), np.int32)
            acts[rows] = player.act(rows, rows if t == 0 else [], env.rows[rows], env.masks[rows], t)
            acts[prev, 0] = -1
            env.lib.rsj_step(env.k, *_acts(env, acts), *env._out())
            ended = (env.term | env.trunc).astype(bool)
            for r in np.flatnonzero(live & ended):
                killed, left, ticks = env.info[r, 2] > 0, float(env.info[r, 11]), float(env.info[r, 10])
                got[r] = (1.0 - left) + (1.0 + max(0.0, 1.0 - ticks / JAD_TICKS) if killed else 0.0)
                live[r] = False
            prev = ended
        scores[player.name] = [round(float(x), 6) for x in got]
        env.close()
    return scores


def _acts(env, acts: np.ndarray) -> tuple:
    from .kernel import _acts as kernel_acts
    return kernel_acts(env, acts)


# ---- results to head-to-head records and ratings ----

def h2h_duel(rows: list[dict]) -> dict[str, dict[str, list[int]]]:
    """{a: {b: [wins, losses, draws]}} from duel rows."""
    h: dict[str, dict[str, list[int]]] = {}
    for r in rows:
        w = h.setdefault(r["a"], {}).setdefault(r["b"], [0, 0, 0])
        w[{"win": 0, "loss": 1, "draw": 2}[r["result"]]] += 1
    return h


def h2h_scores(scores: dict[str, list[float]], pairs: list[tuple[str, str]]) -> dict[str, dict[str, list[int]]]:
    """{a: {b: [w, l, d]}} for each pair from per-seed scores: the higher score on a seed wins, equal is a draw."""
    h: dict[str, dict[str, list[int]]] = {}
    for a, b in pairs:
        x, y = np.array(scores[a]), np.array(scores[b])
        h.setdefault(a, {})[b] = [int((x > y).sum()), int((x < y).sum()), int((x == y).sum())]
    return h


def merge(*hs: dict) -> dict[str, dict[str, list[int]]]:
    out: dict[str, dict[str, list[int]]] = {}
    for h in hs:
        for a, row in h.items():
            for b, v in row.items():
                w = out.setdefault(a, {}).setdefault(b, [0, 0, 0])
                for i in range(3):
                    w[i] += v[i]
    return out


def rate(h2h: dict, fixed: dict[str, float] | None = None, anchor: str = BASELINE) -> tuple[dict[str, float], dict[str, tuple[float, float]]]:
    """Bradley-Terry ratings with 95% intervals, [anchor] at 1000 (or [fixed]'s held)."""
    r = elo(h2h, anchor=anchor, fixed=fixed)
    ci = elo_ci(h2h, anchor=anchor, fixed=fixed, rng=np.random.default_rng(0))
    return r, ci


def tally(h2h: dict, name: str) -> dict[str, float]:
    """[name]'s games, win share and score share (a draw half) in a head-to-head record, both directions counted."""
    w = l = d = 0
    for a, row in h2h.items():
        for b, (x, y, z) in row.items():
            if a == name:
                w, l, d = w + x, l + y, d + z
            elif b == name:
                w, l, d = w + y, l + x, d + z
    g = max(w + l + d, 1)
    return {"games": w + l + d, "wins": w, "losses": l, "draws": d, "win_share": round(w / g, 4), "score_share": round((w + d / 2) / g, 4)}


# ---- grading one bot ----

def play_panel(task: str, panel: list[Player], seeds: dict, threads: int) -> tuple[dict, dict]:
    """The panel among itself: its head-to-head record and the raw rows (duel) or scores (jad)."""
    names = [p.name for p in panel]
    if task == "duel-kits":
        rows = duel([(a, b) for i, a in enumerate(panel) for b in panel[i + 1:]], seeds, threads)
        return h2h_duel(rows), {"fights": rows}
    scores = jad(panel, seeds, threads)
    return h2h_scores(scores, [(a, b) for i, a in enumerate(names) for b in names[i + 1:]]), {"scores": scores}


def play_against(task: str, bot: Player, panel: list[Player], seeds: dict, threads: int, panel_raw: dict) -> tuple[dict, dict]:
    """[bot] against every panel member on the seeds: its head-to-head record and its raw rows or scores."""
    if task == "duel-kits":
        rows = duel([(bot, p) for p in panel], seeds, threads)
        return h2h_duel(rows), {"fights": rows}
    scores = jad([bot], seeds, threads) | panel_raw["scores"]
    return h2h_scores(scores, [(bot.name, p.name) for p in panel]), {"scores": {bot.name: scores[bot.name]}}


def grade(task: str, bot_py: str | None, panel_dir: str | pathlib.Path, seeds_path: str | pathlib.Path, out: str | pathlib.Path,
          published: str | None = None, threads: int = 2, user: str | None = "nobody") -> dict:
    """Grade [bot_py] (None: no bot handed in) on [task]; writes out/grade.json and out/reward.json and returns the
    reward. The panel is panel_dir's bots, panel_dir/panel.json naming them in order (the baseline first)."""
    out = pathlib.Path(out)
    out.mkdir(parents=True, exist_ok=True)
    seeds, sha = seeds_of(seeds_path)
    schema = Schema(task)
    doc: dict[str, Any] = {"task": task, "seeds_sha256": sha, "seeds_published": published, "seeds_match": published in (None, sha)}
    bot: Player
    if not bot_py or not pathlib.Path(bot_py).is_file():
        bot = Absent("bot", "no bot handed in")
    else:
        bot = Sandboxed("bot", bot_py, task, user=user, log_path=out / "bot.log")
    t0 = time.monotonic()
    if not bot.failed:
        names = json.loads((pathlib.Path(panel_dir) / "panel.json").read_text())["panel"]
        panel = local_bots(panel_dir, schema, names)
        panel_h2h, panel_raw = play_panel(task, panel, seeds, threads)
        ratings, _ = rate(panel_h2h)
        mine, raw = play_against(task, bot, panel, seeds, threads, panel_raw)
        bot.close()
        doc |= {"panel": {n: ratings[n] for n in names}, "panel_errors": {p.name: p.errors for p in panel if p.errors}, "h2h": mine, "results": raw}
    if bot.failed:
        doc |= {"status": bot.failed, "rating": 0.0, "interval": [0.0, 0.0], "win_share": 0.0, "score_share": 0.0}
    else:
        fixed = doc["panel"]
        r, ci = rate(merge(mine, panel_h2h), fixed=fixed)
        doc |= {"status": "ok", "rating": r["bot"], "interval": list(ci["bot"]), **tally(mine, "bot"), "bot_errors": bot.errors, "bot_error": bot.error}
    doc["seconds"] = round(time.monotonic() - t0, 1)
    (out / "grade.json").write_text(json.dumps(doc, indent=1) + "\n")
    reward = {"reward": doc["rating"], "rating": doc["rating"], "rating_lo": doc["interval"][0], "rating_hi": doc["interval"][1],
              "win_share": doc["win_share"], "score_share": doc["score_share"], "seeds": int(sha[:12], 16)}
    (out / "reward.json").write_text(json.dumps(reward) + "\n")
    return reward
