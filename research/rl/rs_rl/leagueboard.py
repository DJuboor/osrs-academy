# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's board: every Bench bot rated per task, and each row's headline and cost.

Every session's handed-in bot (Harbor's jobs: a trial's artifacts/app/bot.py) meets every other bot and the task's
panel on the season's private seeds (a match each seed from either side, a scored task's higher score on a seed the
winner), and one Bradley-Terry fit per task rates them all with the task's baseline at 1000; in a round (the Fight Pit)
it plays every table of the panel's bots instead, each seed in every seating, and is rated with the panel alone (rounds),
so who else is on the board moves nothing. A row is a model at an effort level. Every session it finished of a task is
its own bot in that task's fit, and its task rating is the mean of its sessions' (combined: the interval the fit's
widened by the sessions' spread); its headline is the mean of its task ratings over every combat task (a task it has no session of counts 0), the interval
the mean of the task intervals' ends; the economy branch's trading tasks (rs_rl.trading) have their own, `economy`, the
mean of its ratings there. Cost is a session's token counts at list prices (models.json beside the tasks), the
mean over the row's sessions, as are its tokens in and out and its tool calls (the calls in its ATIF trajectory). A row
names its model's lab, title and release date (models.json) and a released checkpoint its version (releases.json
beside the Bench). The panel's bots and reference.json's
are rows too, unranked: they show where the Bench bots stand. A reference is a bot.py a task ({task: bot.py}, played as
a handed-in bot) or one of our RL checkpoints ({"policy": checkpoint}, rs_rl.grade.Policy: every task, on [device]
with [cap] of its memory; a task it does not play shows why). A run of some tasks refits only those, the other tasks'
rows kept from the board as it stands. A session is ranked only while its task is as the session saw it (fingerprint:
the instruction, the environment, the guide, the schema and the kernel); an older one stays on the board, marked stale
with the fingerprint it had, below the ranked rows.

Each task cell also holds the bot's measurement on the private seeds (grade.measure: a scored task's kill rate and
time or kills an hour, a match's or round's win rate against the panel and a team game's margin), which keeps moving
where the rating has met the panel's ceiling.

`score` is the climb's scalar for one checkpoint without the Bench's bots or private seeds: its row against each
task's hand-written panel alone (grade.panel_of with graded=False: never a season's model-written bot) on the task's
public practice seeds, rated as the verifier rates a bot (the panel's ratings held).
"""
from __future__ import annotations

import datetime
import hashlib
import json
import logging
import pathlib
import time
from itertools import combinations
from typing import Any

import numpy as np

from . import benchcheck, grade as g
from .botview import TASKS, bench_tasks, load_bot, schema_of
from .trading import TASKS as MARKET

log = logging.getLogger("rs_rl.leagueboard")


T975 = (12.706, 4.303, 3.182, 2.776, 2.571, 2.447, 2.365, 2.306, 2.262, 2.228)  # Student's t, 97.5%, 1-10 degrees of freedom
FINGERPRINT = "fingerprint.json"  # beside a job's trials: {"task", "fingerprint"} of the session it ran (bench.sh writes it)


def fingerprint(task: str, bench: pathlib.Path) -> str:
    """The sha256 of everything a [task] session sees and plays in: its instruction, its environment (the starter, the
    practice opponents, the public seeds), the bot writer's guide, `academy describe`'s schema and the kernel with its
    bot view (rs_rl's kernel.py and botview.py, contract.json). The hidden panel, the private seeds and the grader are
    left out: a refit replays those."""
    from . import botview
    bench = bench.resolve()
    rl = bench.parent.parent
    env = bench / task / "environment"
    files = [bench / task / "instruction.md", bench / "guide.md", rl / "contract.json", rl / "rs_rl" / "kernel.py",
             rl / "rs_rl" / "botview.py", rl / "kernel" / "Cargo.toml", rl / "kernel" / "Cargo.lock"]
    if task in MARKET:  # a trading task plays in the market's port, not the kernel
        files = [bench / task / "instruction.md", bench / "guide.md", *(rl / "rs_rl" / f for f in ("market.py", "market_items.json", "trading.py", "botview.py"))]
    files += sorted(p for p in env.rglob("*") if p.is_file() and "__pycache__" not in p.parts
                    and p.relative_to(env).parts[0] != "snapshot")
    if task not in MARKET:
        files += [rl / "rs_rl" / f for f in ("byok.py", "byok_items.json", "teams.json")]
        files += sorted(p for p in (rl / "kernel" / "src").rglob("*") if p.is_file())
    h = hashlib.sha256()
    for f in files:
        for part in (str(f.relative_to(rl)).encode(), f.read_bytes()):
            h.update(len(part).to_bytes(8, "little") + part)
    described = botview.schema_of(task).describe().encode()
    h.update(len(described).to_bytes(8, "little") + described)
    return h.hexdigest()


def versions(bench: pathlib.Path) -> dict[str, str]:
    """What the board is played on, as its page says it: the Bench's version (the academy-league wheel's, pyproject.toml
    beside the tasks) and the kernel's fingerprint (the sha256 of its Rust source, Cargo.lock and contract.json); either
    left out where its files are not there."""
    out = {}
    if (project := bench / "pyproject.toml").is_file():
        import tomllib
        out["bench"] = tomllib.loads(project.read_text())["project"]["version"]
    rl = bench.resolve().parent.parent
    if (rl / "kernel" / "src").is_dir():
        h = hashlib.sha256()
        for f in [rl / "contract.json", rl / "kernel" / "Cargo.lock", *sorted(p for p in (rl / "kernel" / "src").rglob("*") if p.is_file())]:
            for part in (str(f.relative_to(rl)).encode(), f.read_bytes()):
                h.update(len(part).to_bytes(8, "little") + part)
        out["kernel"] = h.hexdigest()
    return out


# cache writes in an ATIF trajectory, which each agent keeps its own way: the totals' extra (claude-code, grok-build,
# kimi-code; codex), else each step's metrics' extra (codex; opencode; kimi-cli)
TOTAL_WRITES = ("total_cache_creation_input_tokens", "total_cache_write_input_tokens")
STEP_WRITES = ("cache_creation_input_tokens", "cache_write_input_tokens", "cache_write_tokens", "input_cache_creation")
WRITES_APART = {"opencode", "rs_rl.benchopencode:OpenCodeKeep"}  # an agent whose prompt tokens leave its cache writes out (the rest count them in)


def trajectory(trial: pathlib.Path) -> dict | None:
    """A trial's ATIF trajectory (agent/trajectory.json), None without one."""
    path = trial / "agent" / "trajectory.json"
    return json.loads(path.read_text()) if path.is_file() else None


def tool_calls(trial: pathlib.Path) -> int | None:
    """The tool calls of a trial's session: every step's in its ATIF trajectory; None without one."""
    t = trajectory(trial)
    return None if t is None else sum(len(step.get("tool_calls") or []) for step in t.get("steps", []))


def runtime(result: dict) -> float | None:
    """The wall seconds a trial's agent ran (Harbor's agent_execution), None without both ends: an agent that hands
    back early shows here."""
    run = result.get("agent_execution") or {}
    try:
        return round((datetime.datetime.fromisoformat(run["finished_at"]) - datetime.datetime.fromisoformat(run["started_at"])).total_seconds(), 1)
    except (KeyError, TypeError, ValueError):
        return None


def claude_requests(trial: pathlib.Path) -> list[dict]:
    """Claude Code's API requests in a trial, from its own session logs (agent/sessions/projects/*/*.jsonl, a request a
    message id however many lines repeat it): each its model, prompt tokens (input, cached reads, five-minute and
    one-hour cache writes) and output. Its logs, not Harbor's sums of them, which count a repeated message again. After
    RuneBench's shared/claude-usage.ts (MIT, NOTICE.md)."""
    out: dict[str, dict] = {}
    for f in sorted((trial / "agent" / "sessions" / "projects").glob("*/*.jsonl")):
        for line in f.read_text(errors="replace").splitlines():
            try:
                e = json.loads(line)
            except ValueError:
                continue
            m = e.get("message") if isinstance(e, dict) and e.get("type") == "assistant" else None
            u = (m or {}).get("usage")
            if not u:
                continue
            w1h = (u.get("cache_creation") or {}).get("ephemeral_1h_input_tokens") or 0
            r = {"model": m.get("model") or "", "input": u.get("input_tokens") or 0, "cached": u.get("cache_read_input_tokens") or 0,
                 "write_5m": max(0, (u.get("cache_creation_input_tokens") or 0) - w1h), "write_1h": w1h, "output": u.get("output_tokens") or 0}
            key = m.get("id") or e.get("uuid") or str(len(out))
            out[key] = r | {"output": max(r["output"], out.get(key, {}).get("output", 0))}
    return list(out.values())


def tokens(trial: pathlib.Path, agent: str, ran: dict) -> dict:
    """A session's tokens: input (every prompt token, cached and cache writes in it), cached (cache reads), cache_write
    and output, from Harbor's agent result ([ran]), its trajectory's totals where the result has none; the cache writes
    from the trajectory (0 where the agent keeps none). Claude Code's from its own logs where it kept them
    (claude_requests; cache_write_1h the one-hour writes among cache_write)."""
    if agent == "claude-code" and (reqs := claude_requests(trial)):
        add = lambda k: sum(r[k] for r in reqs)  # noqa: E731
        return {"input": add("input") + add("cached") + add("write_5m") + add("write_1h"), "cached": add("cached"),
                "cache_write": add("write_5m") + add("write_1h"), "cache_write_1h": add("write_1h"), "output": add("output")}
    t = trajectory(trial) or {}
    total = t.get("final_metrics") or {}
    extra = total.get("extra") or {}
    writes = next((extra[k] for k in TOTAL_WRITES if extra.get(k)), None)
    if writes is None:
        steps = [(step.get("metrics") or {}).get("extra") or {} for step in t.get("steps", [])]
        writes = sum(next((x[k] for k in STEP_WRITES if x.get(k)), 0) for x in steps)
    got = {"input": ran.get("n_input_tokens") or total.get("total_prompt_tokens") or 0,
           "cached": ran.get("n_cache_tokens") or total.get("total_cached_tokens") or 0,
           "output": ran.get("n_output_tokens") or total.get("total_completion_tokens") or 0}
    if writes:
        got |= {"cache_write": writes, "input": got["input"] + (writes if agent in WRITES_APART else 0)}
    return got


def accepted(bench: pathlib.Path) -> dict[str, list[str]]:
    """accepted.json beside the tasks: the fingerprints of sessions that still stand on a task as it is now, because what
    changed since asks nothing else of a bot (its interface and rules the same): their bots are played again, on the
    task's present panel, kernel and seeds."""
    f = bench / "accepted.json"
    return json.loads(f.read_text()) if f.is_file() else {}


def practice_summary(path: pathlib.Path, bot: pathlib.Path, task: str) -> dict:
    """Completed service calls only. Old logs and sessions with no events have no coverage estimate."""
    if not path.is_file():
        return {}
    events = []
    for line in path.read_text(errors="replace").splitlines():
        _, marker, body = line.partition("practice_event ")
        if marker:
            try:
                event = json.loads(body)
            except ValueError:
                continue
            if (isinstance(event, dict) and event.get("task") == task and event.get("op") in ("yardstick", "versus")
                    and isinstance(event.get("sha256"), str) and isinstance(event.get("wait_s"), (float, int))):
                events.append(event)
    if not events:
        return {}
    tested = {e["sha256"] for e in events if e.get("ok") is True}
    summary = {"calls": len(events), "successful": sum(e.get("ok") is True for e in events),
               "distinct_tested": len(tested), "wait_s": round(sum(e["wait_s"] for e in events), 1)}
    if bot.is_file():
        summary["submission_tested"] = hashlib.sha256(bot.read_bytes()).hexdigest() in tested
    return summary


def sessions(jobs: pathlib.Path, current: dict[str, str] | None = None, also: dict[str, list[str]] | None = None) -> dict[tuple[str, str], list[dict]]:
    """Each (row, task)'s finished trials, oldest first: each its row's name, model, effort and agent, its bot.py and
    its tokens. A trial whose agent never ran (its environment never came up: no agent result) is no session. With the
    tasks' [current] fingerprints, a session run on another that is none of the task's [also] (accepted), or before
    fingerprints were kept, is stale: a row of its own (its name marked stale), shown but never ranked."""
    found: dict[tuple[str, str], list[dict]] = {}
    for result in sorted(jobs.glob("*/*/result.json"), key=lambda p: (p.stat().st_mtime, str(p))):
        r = json.loads(result.read_text())
        if "task_name" not in r or r.get("task_name") not in bench_tasks() or r.get("agent_result") is None:
            continue
        trial = result.parent
        cfg = r.get("config", {}).get("agent", {})
        agent = cfg.get("name") or (r.get("agent_info") or {}).get("name") or "agent"
        model = cfg.get("model_name") or ""
        kw = cfg.get("kwargs") or {}
        effort = kw.get("reasoning_effort") or kw.get("variant") or ""  # opencode's effort is its variant
        name = (model or agent) + (f"@{effort}" if effort else "")
        mark = trial.parent / FINGERPRINT
        fp = json.loads(mark.read_text())["fingerprint"] if mark.is_file() else None
        stale = current is not None and r["task_name"] in current and fp != current[r["task_name"]] and fp not in (also or {}).get(r["task_name"], [])
        if stale:
            name += f" (stale {fp[:8]})" if fp else " (stale)"
        ctx = r["agent_result"]
        try:
            _, reward = benchcheck.verified(trial, r)
            died = None
        except (OSError, ValueError, TypeError, KeyError) as error:
            # Keep the attempt and its cost even when the verifier never finished.
            died = str(error) if isinstance(error, ValueError) else "missing or invalid verifier files"
            reward = {"reward": None}
        bot = trial / "artifacts" / "app" / "bot.py"
        found.setdefault((name, r["task_name"]), []).append({
            "name": name, "model": model, "effort": effort, "agent": agent, "trial": str(trial), "job": trial.parent.name,
            "fingerprint": fp, "stale": stale,
            "bot": bot, "practice": practice_summary(trial.parent / "practice.log", bot, r["task_name"]),
            "tokens": tokens(trial, agent, ctx), "requests": claude_requests(trial) if agent == "claude-code" else [],
            "died": died, "stops": stops(trial),
            "reward": reward["reward"],
            "tool_calls": tool_calls(trial),
            "runtime_s": runtime(r),
        })
    return found


def stops(trial: pathlib.Path) -> dict:
    """A session's stops with time left (rs_rl.benchkeep's agent/stops.jsonl): how many, how many sent back to work, and
    the first one's fraction of the session (None without one)."""
    f = trial / "agent" / "stops.jsonl"
    rows = [json.loads(x) for x in f.read_text().splitlines() if x.strip()] if f.is_file() else []
    return {"n": len(rows), "sent_back": sum(bool(r.get("sent_back")) for r in rows), "first": rows[0]["fraction"] if rows else None}


def card(model: str, prices: dict) -> dict | None:
    """A model's prices: its own, else the priced model its id starts with (a dated id)."""
    name = model.split("/")[-1]
    if name in prices:
        return prices[name]
    return next((prices[k] for k in sorted(prices, key=len, reverse=True) if name.startswith(k)), None)


def cost(tokens: dict, model: str, prices: dict, requests: list[dict] | None = None) -> float | None:
    """A session's dollars at list prices ($ per million tokens: input, cached input read, cache write, one-hour cache
    write, output; a cached read or a five-minute write without its own price pays input, a one-hour write twice input),
    None unpriced. With its [requests] (claude_requests), each priced on its own: by the model that served it, and at
    the model's long-context prices once its prompt is over their threshold."""
    p = card(model, prices)
    if p is None or "input" not in p:
        return None
    if requests:
        total = 0.0
        for r in requests:
            q = card(r["model"], prices) or p
            prompt = r["input"] + r["cached"] + r["write_5m"] + r["write_1h"]
            if (lc := q.get("long_context")) and prompt > lc["above"]:
                q = q | lc
            total += (r["input"] * q["input"] + r["cached"] * q.get("cached", q["input"]) + r["write_5m"] * q.get("cache_write", q["input"])
                      + r["write_1h"] * q.get("cache_write_1h", 2 * q["input"]) + r["output"] * q["output"])
        return round(total / 1e6, 4)
    writes = tokens.get("cache_write", 0)
    fresh = max(0, tokens["input"] - tokens["cached"] - writes)
    return round((fresh * p["input"] + tokens["cached"] * p.get("cached", p["input"]) + writes * p.get("cache_write", p["input"])
                  + tokens["output"] * p["output"]) / 1e6, 4)


def sha_of(*parts: str | bytes | pathlib.Path) -> str:
    """The sha256 of [parts] in order, a path's bytes for a path, each length-prefixed."""
    h = hashlib.sha256()
    for p in parts:
        b = p.read_bytes() if isinstance(p, pathlib.Path) else p.encode() if isinstance(p, str) else p
        h.update(len(b).to_bytes(8, "little") + b)
    return h.hexdigest()


def combined(task: str, cells: list[dict]) -> dict:
    """A model's [task] cell from its sessions' (each its own bot's in the fit, with its job; a session that failed counts
    0): the rating their mean, with n_sessions and each session's rating. The interval adds the sessions' spread to the
    fit's: on each side the fit's half-width (the mean of the sessions' ends, as if their fit errors moved together, as
    they partly do: one fit, the same opponents) in quadrature with the spread's t interval, t at n-1 degrees of freedom
    times the sessions' standard deviation over sqrt(n), each end moved out by what the spread adds (a fit's interval
    may leave out its own rating at a task's ceiling; it stands as given). The spread already holds some of the fit's
    own noise, so the interval leans wide, never narrower than either part; one session's is its fit's. Games are summed, win and score
    shares and the measurement (each figure and its interval's ends) the rated sessions' means."""
    n = len(cells)
    r = np.array([c["rating"] for c in cells], float)
    mean = float(r.mean())
    spread = (T975[n - 2] if n <= len(T975) + 1 else 1.96) * float(r.std(ddof=1)) / np.sqrt(n) if n > 1 else 0.0
    lo, hi = float(np.mean([c["lo"] for c in cells])), float(np.mean([c["hi"] for c in cells]))
    out: dict[str, Any] = {"rating": round(mean, 1), "lo": round(lo - float(np.hypot(mean - lo, spread)) + abs(mean - lo), 1),
                           "hi": round(hi + float(np.hypot(hi - mean, spread)) - abs(hi - mean), 1), "n_sessions": n,
                           "sessions": [{k: c[k] for k in ("job", "rating", "lo", "hi", "status") if k in c} for c in cells]}
    rated = [c for c in cells if "status" not in c]
    if not rated:
        return out | {"status": cells[-1]["status"]}
    out["games"] = sum(c.get("games", 0) for c in rated)
    for k in ("win_share", "score_share"):
        if got := [c[k] for c in rated if k in c]:
            out[k] = round(float(np.mean(got)), 4)
    ms = [c["measure"] for c in rated if c.get("measure")]
    if ms:
        m: dict[str, Any] = {}
        for k in dict.fromkeys(k for x in ms for k in x if k != "said"):
            got = [x[k] for x in ms if x.get(k) is not None]
            m[k] = (None if not got else [round(float(v), 4) for v in np.mean(got, axis=0)] if isinstance(got[0], list)
                    else sum(got) if isinstance(got[0], (int, float)) else got[0])
        out["measure"] = m | {"said": g.said(task, m)}
    return out


def flipped(row: dict) -> dict:
    """A match game's row from the other player's side."""
    return row | {"a": row["b"], "b": row["a"], "result": {"win": "loss", "loss": "win"}.get(row["result"], row["result"])} \
        | ({"share": round(1 - row["share"], 4)} if "share" in row else {}) \
        | ({"for": row["against"], "against": row["for"]} if "for" in row else {})


class Redrawn(g.Teams):
    """A round's fighters: a bot's asked once a bracket, the [panel]'s before every round. The baseline draws one of its
    builds each time it is asked, from the round's seed: one draw a bracket would rate everyone by how good it was."""

    def __init__(self, task: str, seeds: dict, panel: set[str]):
        super().__init__(task, seeds)
        self.panel = panel

    def of(self, player: g.Player, j: int) -> list[str]:
        if player.name in self.panel:
            self.sealed.pop((player.name, *self.seeds["brackets"][j]), None)
        return super().of(player, j)


def rounds(task: str, players: list[g.Player], ids: dict[str, str], seeds: dict, threads: int, panel: set[str], kept: dict) -> dict[str, list[dict]]:
    """A round's games by whose they are: under "" the [panel]'s own (every table of its bots), under every other player's
    name its own, with every table of the panel's bots, as the verifier plays it (grade.play_against); each table on
    every seed in every seating. Those not in [kept] (under the player's id and the panel's) are played and added to it."""
    hosts = [p for p in players if p.name in panel]
    house = sha_of(*(ids[p.name] for p in hosts))[:16]
    key = {"": house} | {p.name: f"{ids[p.name]} {house}" for p in players if p.name not in panel}
    todo = [p for p in players if p.name in key and key[p.name] not in kept]
    seats = g.ARENAS[task].seats
    tables = [("", [*c]) for c in combinations(hosts, seats) if house not in kept] + \
        [(p.name, [p, *c]) for p in todo for c in combinations(hosts, seats - 1)]
    kits = Redrawn(task, seeds, panel) if "brackets" in seeds else None
    if kits:  # before any round, and before a shard asks for itself
        kits.ask(todo)
    js = list(range(g.n_seeds(seeds)))
    got: dict[str, list[dict]] = {n: list(kept[k]) for n, k in key.items() if k in kept}
    for part in g.sharded(lambda part, th: [(n, g.rounds(task, [(table, js)], seeds, th, kits)) for n, table in part], tables, lambda t: t[1],
                          threads, gpu_shards=g.GPU_SHARDS, what=task):
        for n, rows in part:
            got.setdefault(n, []).extend(rows)
    if not any(p.failed or p.errors for p in hosts):
        failed = {p.name for p in players if p.failed or p.errors}
        kept |= {k: got[n] for n, k in key.items() if n in got and n not in failed}
    log.info("%s: %d of %d players played, the rest kept", task, len(todo), len(key) - 1)
    return got


def rate_rounds(got: dict[str, list[dict]], keep: set[str], reps: int = 200) -> tuple[dict[str, float], dict[str, tuple[float, float]]]:
    """[keep]'s ratings from their [rounds], each with its 95% interval over [reps] resamples of the seeds: a player's from
    its own games and the panel's together (grade.rate_beside's fit), a panel bot's from the panel's alone."""
    r: dict[str, float] = {}
    ci: dict[str, tuple[float, float]] = {}
    for name in got:
        mine = [name] if name else sorted({n for x in got[""] for n in (x["a"], x["b"])})
        by: dict[int, list[dict]] = {}
        for x in got[name] + (got[""] if name else []):
            by.setdefault(x["seed"], []).append(x)
        seeds = {j: g.h2h_games(xs) for j, xs in by.items()}

        def fit(js: Any) -> dict[str, float]:
            return g.elo(g.merge(*(seeds[j] for j in js)), anchor=g.BASELINE)
        at, rng = np.array(sorted(seeds)), np.random.default_rng(0)
        point, again = fit(at), [fit(rng.choice(at, len(at))) for _ in range(reps)]
        for n in keep.intersection(mine):
            r[n] = point[n]
            ci[n] = tuple(round(float(np.percentile([x[n] for x in again], q)), 1) for q in (2.5, 97.5))
    return r, ci


def play(task: str, players: list[g.Player], ids: dict[str, str], seeds: dict, threads: int, path: pathlib.Path | None = None,
         panel: set[str] | None = None) -> tuple[dict, dict[str, dict], dict]:
    """Every pair of players on the seeds, or in a round every player and the [panel] (rounds): the head-to-head record,
    each player's measurement (grade.measure: a match's or round's in its games against the [panel]'s players), and the
    games by seed for the intervals (grade.robin_interval: {"scores"} or {"fights"}; rate_rounds: {"rounds"}). With [path],
    the games of a pair (a match's) or of a player alone (a score's, a round's) are kept there under the players' [ids] (a
    name and what it plays), and only those not yet kept are played: a row added to the board plays its own games alone.
    A player that fails keeps none of its games."""
    kind = g.ARENAS[task].kind
    kept = json.loads(path.read_text()) if path and path.is_file() else {}

    def measured(rows: list[dict]) -> dict[str, dict]:
        return {p.name: g.measure(task, g.games_of(rows, p.name, None if panel is None else panel - {p.name})) for p in players}

    if kind == "round":
        assert panel is not None
        got = rounds(task, players, ids, seeds, threads, panel, kept)
        if path:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps(kept) + "\n")
        own = {n: [x for x in rows if n in ("", x["a"], x["b"])] for n, rows in got.items()}  # a player's own games, the panel's among itself
        rows = [x for xs in own.values() for x in xs]
        return g.h2h_games(rows), measured(rows), {"rounds": got}
    if path is None:
        got, raw = g.play(task, players, seeds, threads, kits=g.kits_for(task, seeds))
        if kind == "score":
            return g.h2h_scores(got, g.pairs([p.name for p in players])), {n: g.measure(task, f) for n, f in raw["facts"].items()}, {"scores": got}
        return got, measured(raw["fights"]), {"fights": raw["fights"]}
    if kind == "score":
        todo = [p for p in players if ids[p.name] not in kept]
        got, raw = g.play(task, todo, seeds, threads) if todo else ({}, {"facts": {}})
        failed = {p.name for p in todo if p.failed or p.errors}
        kept |= {ids[n]: {"scores": v, "facts": raw["facts"][n]} for n, v in got.items() if n not in failed}
        done = {p.name: {"scores": got[p.name], "facts": raw["facts"][p.name]} if p.name in got else kept[ids[p.name]] for p in players}
        out = g.h2h_scores({n: d["scores"] for n, d in done.items()}, g.pairs([p.name for p in players]))
        measures = {n: g.measure(task, d["facts"]) for n, d in done.items()}
        by_seed = {"scores": {n: d["scores"] for n, d in done.items()}}
    else:
        games: dict[tuple[str, str], list[dict]] = {}
        todo = []
        for a, b in g.pairs(players):
            ab, ba = f"{ids[a.name]} {ids[b.name]}", f"{ids[b.name]} {ids[a.name]}"
            if ab in kept or ba in kept:
                games[a.name, b.name] = kept[ab] if ab in kept else [flipped(r) for r in kept[ba]]
            else:
                todo.append((a, b))
        kits = g.kits_for(task, seeds)
        for part in g.sharded(lambda part, th: g.match(task, part, seeds, th, kits), todo, list, threads,
                              gpu_shards=g.GPU_SHARDS, what=task):
            for r in part:
                games.setdefault((r["a"], r["b"]), []).append(r)
        failed = {p.name for p in players if p.failed or p.errors}
        kept |= {f"{ids[a.name]} {ids[b.name]}": games[a.name, b.name] for a, b in todo
                 if (a.name, b.name) in games and not {a.name, b.name} & failed}
        rows = [r for rs in games.values() for r in rs]
        out, measures = g.h2h_games(rows), measured(rows)
        by_seed = {"fights": rows}
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(kept) + "\n")
    log.info("%s: %d of %d %s played, the rest kept", task, len(todo), len(players) if kind == "score" else len(g.pairs(players)),
             "players" if kind == "score" else "pairs")
    return out, measures, by_seed


def fit_task(task: str, rows: dict[str, dict], found: dict, tasks_dir: pathlib.Path, seeds_dir: pathlib.Path, refs: dict,
             prices: dict, threads: int, user: str | None, device: str, cap: float, cache: pathlib.Path | None = None) -> str:
    """Every bot of [task] in one round robin on its private seeds, rated into [rows]: the seeds' sha256. With [cache],
    the games already played on the task as it stands (its fingerprint, the seeds, the grader and the bots' runners)
    are kept there and not played again (play)."""
    seeds, sha = g.seeds_of(seeds_dir / f"{task}.json")
    panel_dir = tasks_dir / task / "tests" / "panel"
    published = tasks_dir / task / "tests/seeds.sha256"
    if published.is_file() and sha != published.read_text().strip():
        raise ValueError(f"{task}: board seeds differ from the published hash")
    players: list[g.Player] = g.panel_of(task, panel_dir, user=user)  # its hand-written bots and earlier seasons' best
    kind = {p.name: "panel" for p in players}
    season = set(json.loads((panel_dir / "panel.json").read_text()).get("season", []))
    plays = {p.name: panel_dir / ("season" if p.name in season else "") / f"{p.name}.py" for p in players}  # what each bot plays: its file, a checkpoint for ours
    for name, ref in refs.items():
        if "policy" in ref and task in MARKET:  # a combat checkpoint trades nothing
            continue
        if "policy" in ref:  # one of our checkpoints, on every task (a task it does not play: its status says why)
            players.append(g.Policy(name, ref["policy"], task, device, cap, g.rosters_of(tasks_dir)))
            plays[name] = pathlib.Path(ref["policy"])
        elif task in ref:
            players.append(g.Sandboxed(name, ref[task], task, user=user))
            plays[name] = pathlib.Path(ref[task])
        else:
            continue
        kind[name] = "reference"
    died = {name: [s for s in ss if s["died"]] for (name, t), ss in found.items() if t == task}
    found = {k: alive for k, ss in found.items() if k[1] == task and (alive := [s for s in ss if not s["died"]])}  # a died session is no entrant
    entrants = {name: [name if i == 0 else f"{name} #{i + 1}" for i in range(len(ss))] for (name, t), ss in found.items() if t == task}
    mine = {e: s for (name, t), ss in found.items() if t == task for e, s in zip(entrants[name], ss)}  # each session its own bot
    for name, s in mine.items():
        players.append(g.Sandboxed(name, s["bot"], task, user=user) if s["bot"].is_file() else g.Absent(name, "no bot handed in"))
        kind[name] = "check" if s["agent"] in ("oracle", "nop") else "bench"  # Harbor's self-checks: shown, never ranked
        plays[name] = s["bot"]
    log.info("%s: %d bots on %s seeds", task, len(players), sha[:12])
    ok = [p for p in players if not p.failed]
    path = None
    if cache:
        here = pathlib.Path(g.__file__).parent
        path = cache / f"{task}-{sha_of('checked', fingerprint(task, tasks_dir), sha, *(here / f for f in ('grade.py', 'botrun.py', 'unified.py')))[:16]}.json"
    in_rounds = g.ARENAS[task].kind == "round"
    h2h, measured, by_seed = play(task, ok, {p.name: sha_of(p.name, plays[p.name])[:16] for p in ok}, seeds, threads, path,
                         {n for n, k in kind.items() if k == "panel" or k == "reference" and not in_rounds})
    for p in players:
        p.close()
    g.check_panel(task, [p for p in players if kind[p.name] == "panel"])
    rated = [p for p in ok if not p.failed]  # a bot that failed during play is out of the fit
    keep = {p.name for p in rated}
    h2h = {a: {b: v for b, v in row.items() if b in keep} for a, row in h2h.items() if a in keep}
    if in_rounds:
        r, ci = rate_rounds(by_seed["rounds"], keep)
    else:
        r, ci = g.rate(h2h)
        ci |= g.robin_interval(by_seed, keep)
    cells = {}
    for p in players:
        if p.name in keep:
            m = measured[p.name]
            cells[p.name] = {"rating": round(r[p.name], 1), "lo": round(ci[p.name][0], 1), "hi": round(ci[p.name][1], 1),
                             **{k: v for k, v in g.tally(h2h, p.name).items() if k in ("games", "win_share", "score_share")},
                             "measure": m | {"said": g.said(task, m)}}
        else:
            cells[p.name] = {"rating": 0.0, "lo": 0.0, "hi": 0.0, "status": p.failed or "failed"}
        if p.name not in mine:
            rows.setdefault(p.name, {"name": p.name, "kind": kind[p.name], "tasks": {}})["tasks"][task] = cells[p.name]
    for name in sorted(set(entrants) | {n for n, ss in died.items() if ss}):
        es = entrants.get(name, [])
        row = rows.setdefault(name, {"name": name, "kind": kind.get(name, "bench"), "tasks": {}})
        for s in [mine[e] for e in es] + died.get(name, []):
            row |= {"model": s["model"], "effort": s["effort"], "agent": s["agent"]} | ({"stale": True} if s["stale"] else {})
            row.setdefault("sessions", []).append({"task": task, "job": s["job"], "verifier_rating": s["reward"], "fingerprint": s["fingerprint"], "tokens": s["tokens"],
                                                   "cost_usd": cost(s["tokens"], s["model"], prices, s.get("requests")),
                                                   "tool_calls": s["tool_calls"], "runtime_s": s["runtime_s"], "stops": s.get("stops")}
                                                  | ({"practice": s["practice"]} if s.get("practice") else {})
                                                  | ({"died": s["died"]} if s["died"] else {}))
        if es:  # a task whose every session died is not run: no cell
            row["tasks"][task] = combined(task, [cells[e] | {"job": mine[e]["job"]} for e in es])
    return sha


def fit_identity(task: str, tasks_dir: pathlib.Path, current: dict, refs: dict, found: dict) -> str:
    """Inputs to a carried column, in addition to its separately checked seed digest."""
    here = pathlib.Path(__file__).parent
    parts = [task, current.get(task, ""), *(here / name for name in
             ("grade.py", "botrun.py", "unified.py", "leagueboard.py", "benchcheck.py"))]
    for path in (tasks_dir / "rosters.json", tasks_dir / "accepted.json"):
        if path.is_file():
            parts.append(path)
    panel = tasks_dir / task / "tests/panel"
    for path in sorted(panel.rglob("*")):
        if path.is_file() and path.suffix in (".py", ".json"):
            parts.extend((str(path.relative_to(panel)), path))
    for name, ref in sorted(refs.items()):
        path = ref.get(task) or (ref.get("policy") if task not in MARKET else None)
        if path:
            parts.extend((name, pathlib.Path(path)))
    for (name, key), attempts in sorted(found.items()):
        if key == task:
            for s in attempts:
                parts.extend((name, s["job"], str(s["died"]), str(s["reward"]), s["fingerprint"] or ""))
                if not s["died"]:
                    parts.append(s["bot"] if s["bot"].is_file() else "missing")
    return sha_of(*parts)


def kept(task: str, rows: dict[str, dict], previous: dict) -> str:
    """[task]'s rows from a [previous] board, unrefitted, into [rows]: the seeds' sha256 it was fitted on."""
    for old in previous["rows"]:
        if task not in old["tasks"]:
            continue
        row = rows.setdefault(old["name"], {"name": old["name"], "kind": old["kind"], "tasks": {}})
        row |= {k: old[k] for k in ("model", "effort", "agent", "stale") if k in old}
        row["tasks"][task] = old["tasks"][task]
        sessions = [s for s in old.get("sessions", []) if s["task"] == task]
        if sessions:
            row.setdefault("sessions", []).extend(sessions)
    return previous["seeds_sha256"][task]


def board(jobs: pathlib.Path, tasks_dir: pathlib.Path, seeds_dir: pathlib.Path, reference: pathlib.Path | None = None,
          threads: int = 4, user: str | None = "nobody", device: str = "cuda", cap: float = 0.1,
          only: list[str] | None = None, previous: dict | None = None, current: dict[str, str] | None = None,
          cache: pathlib.Path | None = None) -> dict:
    """The board: every task with private seeds refitted, or [only] those, the rest of the tasks' rows kept from the
    [previous] board as they stand. The headlines and ranks cover every task on the board. A session is ranked only
    on its task's [current] fingerprint (by default the tasks' as they are under [tasks_dir]); a stale one sits below
    the ranked rows. The games played are kept in [cache] (fit_task)."""
    every = bench_tasks()
    refit = [t for t in every if (only is None or t in only) and (seeds_dir / f"{t}.json").exists()]
    included = set(refit) | set((previous or {}).get("seeds_sha256", {}))
    current = current if current is not None else {t: fingerprint(t, tasks_dir) for t in every if t in included}
    found = sessions(jobs, current, accepted(tasks_dir))
    models_path = tasks_dir / "models.json"
    prices = json.loads(models_path.read_text())["models"] if models_path.exists() else {}
    refs = json.loads(reference.read_text()) if reference and reference.exists() else {}
    rows: dict[str, dict[str, Any]] = {}
    seeds_hash = {}
    identities = {t: fit_identity(t, tasks_dir, current, refs, found) for t in every if t in included}
    for task in every:
        if task in refit:
            seeds_hash[task] = fit_task(task, rows, found, tasks_dir, seeds_dir, refs, prices, threads, user, device, cap, cache)
        elif previous and task in previous.get("seeds_sha256", {}):
            sha = previous["seeds_sha256"][task]
            seeds = seeds_dir / f"{task}.json"
            published = tasks_dir / task / "tests/seeds.sha256"
            if (seeds.is_file() and g.seeds_of(seeds)[1] != sha) or (published.is_file() and published.read_text().strip() != sha):
                raise ValueError(f"{task}: previous board used different seeds, refit this task")
            if previous.get("fit_sha256", {}).get(task) != identities[task]:
                raise ValueError(f"{task}: previous board has different or unknown scoring inputs, refit this task")
            seeds_hash[task] = kept(task, rows, previous)
    names = list(seeds_hash)
    combat = [t for t in names if t not in MARKET]
    economy = [t for t in names if t in MARKET]
    for row in rows.values():
        got = [row["tasks"].get(t, {"rating": 0.0, "lo": 0.0, "hi": 0.0}) for t in combat]
        row["headline"] = round(float(np.mean([x["rating"] for x in got])), 1) if got else 0.0
        row["headline_lo"] = round(float(np.mean([x["lo"] for x in got])), 1) if got else 0.0
        row["headline_hi"] = round(float(np.mean([x["hi"] for x in got])), 1) if got else 0.0
        if economy and any(t in row["tasks"] for t in economy):  # the economy branch: its own headline, the trading tasks' mean
            eco = [row["tasks"].get(t, {"rating": 0.0}) for t in economy]
            row["economy"] = round(float(np.mean([x["rating"] for x in eco])), 1)
    named(list(rows.values()), tasks_dir)
    ordered = sorted(rows.values(), key=lambda x: (x.get("stale", False), -x["headline"]))
    rank = 0
    for row in ordered:
        # Infrastructure failures leave no cell. A submitted bot that failed has an explicit zero and still counts.
        if row["kind"] == "bench" and not row.get("stale") and all(t in row["tasks"] for t in names):
            rank += 1
            row["rank"] = rank
    return {"benchmark": "academy-league", "season": 1, **versions(tasks_dir), "generated": datetime.datetime.now(datetime.UTC).strftime("%Y-%m-%d"),
            "tasks": names, "budgets": budgets(names), "seeds_sha256": seeds_hash, "fit_sha256": identities, "releases": released(tasks_dir), "rows": ordered}


def budgets(tasks: list[str]) -> dict[str, dict]:
    """What a side chooses its fighters from in each of [tasks] that lets it (rs_rl.byok.BRACKETS), for the page's cards:
    its characters, and each bracket's cash stack and total level."""
    from .byok import BRACKETS
    return {t: {"seats": g.ARENAS[t].team, "brackets": [list(b) for b in BRACKETS[t]]} for t in tasks if t in BRACKETS}


def released(bench: pathlib.Path) -> dict[str, str]:
    """Our released checkpoints by board name ("<run>-<update>") with their versions (releases.json beside the Bench)."""
    path = bench.parent / "releases.json"
    return {k.replace("/", "-"): v for k, v in json.loads(path.read_text()).items()} if path.is_file() else {}


def named(rows: list[dict], bench: pathlib.Path) -> None:
    """Each row's usage and names as the site shows them, in place: its sessions' mean cost, tokens in and out, tool
    calls and runtime (None where no session has one); a Bench row's model's lab, title and release date (models.json); a
    checkpoint's release version (releases.json beside the Bench: "<run>/<update>" for the row "<run>-<update>")."""
    path = bench / "models.json"
    doc = json.loads(path.read_text()) if path.is_file() else {"models": {}, "labs": {}}
    models = doc["models"]
    versions = released(bench)

    def mean(values: list, digits: int) -> float | None:
        got = [v for v in values if v is not None]
        return (round(float(np.mean(got)), digits) if digits else round(float(np.mean(got)))) if got else None
    for row in rows:
        ss = row.get("sessions", [])
        row["cost_usd"] = mean([s.get("cost_usd") for s in ss], 2)
        row["tokens_in"] = mean([(s.get("tokens") or {}).get("input") for s in ss], 0)
        row["tokens_out"] = mean([(s.get("tokens") or {}).get("output") for s in ss], 0)
        row["tool_calls"] = mean([s.get("tool_calls") for s in ss], 1)
        row["runtime_s"] = mean([s.get("runtime_s") for s in ss], 0)
        entry = models.get(str(row.get("model") or "").split("/")[-1]) if row.get("kind") == "bench" else None
        if entry:
            row |= {"lab": entry["lab"], "lab_name": doc["labs"][entry["lab"]]["name"]} | {k: entry[k] for k in ("title", "released") if k in entry}
        if row["kind"] == "reference" and row["name"] in versions:
            row["version"] = versions[row["name"]]


# ---- the next season's panel ----

def season_panel(board_doc: dict, jobs: pathlib.Path, tasks_dir: pathlib.Path) -> dict[str, str]:
    """Each task's best Bench bot of the season [board_doc] holds (its ranked rows' highest task rating) into the task's
    panel for the next season: its handed-in bot.py, unchanged, as tests/panel/season/s<season>-<row>.py, named in
    panel.json's `season`. Returns task -> the member's name. The panel grades only: grade.panel_of keeps season bots out
    of every RL path."""
    season = board_doc["season"]
    out = {}
    for task in board_doc["tasks"]:
        rows = [r for r in board_doc["rows"] if r["kind"] == "bench" and not r.get("stale") and r["tasks"].get(task, {}).get("rating", 0) > 0
                and any(x["task"] == task for x in r.get("sessions", []))]
        if not rows:
            continue
        best = max(rows, key=lambda r: r["tasks"][task]["rating"])
        cell = best["tasks"][task]  # of a model's sessions, its best's bot
        job = (max(cell["sessions"], key=lambda x: x["rating"])["job"] if cell.get("sessions")
               else next(x["job"] for x in best["sessions"] if x["task"] == task))
        bots = sorted((jobs / job).glob("*/artifacts/app/bot.py"))
        if not bots:
            log.warning("%s: %s's session %s has no bot.py", task, best["name"], job)
            continue
        name = f"s{season}-" + "".join(c if c.isalnum() or c in "-_" else "-" for c in best["name"])
        panel_dir = tasks_dir / task / "tests" / "panel"
        (panel_dir / "season").mkdir(exist_ok=True)
        (panel_dir / "season" / f"{name}.py").write_bytes(bots[0].read_bytes())
        spec = json.loads((panel_dir / "panel.json").read_text())
        spec["season"] = [*[n for n in spec.get("season", []) if n != name], name]
        (panel_dir / "panel.json").write_text(json.dumps(spec) + "\n")
        out[task] = name
    return out


# ---- a checkpoint's row on the public seeds (the climb's scalar) ----

def panel_key(task: str, tasks_dir: pathlib.Path, sha: str) -> str:
    """What decides [task]'s panel games on the seeds of [sha]: the task's fingerprint, the seeds, the panel's files, the
    grader and, where its sides bring teams, the brackets' rules, prices and anchors. Two checkpoints' cells rate on one
    scale only where their keys agree."""
    from . import byok
    panel_dir = tasks_dir / task / "tests" / "panel"
    h = hashlib.sha256(("checked:" + fingerprint(task, tasks_dir) + sha).encode())
    teams = [pathlib.Path(byok.__file__), byok.ITEMS_PATH, byok.TEAMS_PATH] if task in byok.BRACKETS else []
    for f in [*sorted(p for p in panel_dir.iterdir() if p.is_file()), pathlib.Path(g.__file__), *teams]:
        h.update(f.read_bytes())
    return h.hexdigest()[:16]


def panel_games(task: str, tasks_dir: pathlib.Path, seeds: dict, sha: str, threads: int, cache: pathlib.Path | None) -> tuple[list[g.Player], dict]:
    """[task]'s panel and its games among itself on [seeds]: the head-to-head and a scored task's scores a seed, kept in
    [cache] under everything that decides them (the task's fingerprint, the seeds, the panel's files, the grader): the
    panel's bots draw the same each fight, so a second checkpoint replays none of them."""
    panel = g.panel_of(task, tasks_dir / task / "tests" / "panel", graded=False)
    path = cache / f"{task}-{panel_key(task, tasks_dir, sha)}.json" if cache else None
    if path and path.is_file():
        return panel, json.loads(path.read_text())
    h2h, raw = g.play_panel(task, panel, seeds, threads, g.kits_for(task, seeds))
    g.check_panel(task, panel)
    doc = {"h2h": h2h, "scores": raw.get("scores")}
    if path:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(doc) + "\n")
    return panel, doc


def late(policy: g.Policy, delay: int) -> g.Policy:
    """[policy] with each choice landing [delay] ticks after the one it was made on, as a live seat's lands on the next
    (rs_rl.seats); it reads its choices on their way, as it trained, each row's kept by the row."""
    act, net = policy.act, policy.policy
    net.delay = delay
    queues: dict[int, list] = {}
    sent: dict[int, list] = {}

    def step(rows, new, obs, masks, tick):
        for row in new:
            queues[row], sent[row] = [], []
        net.queues = [queues[row] for row in rows]
        out = act(rows, new, obs, masks, tick)
        for i, row in enumerate(rows):
            sent[row].append(out[i].copy())
            out[i] = sent[row].pop(0) if len(sent[row]) > delay else 0
        return out
    policy.act = step
    return policy


def score_task(task: str, checkpoint: str, tasks_dir: pathlib.Path, seeds_path: pathlib.Path, threads: int = 4, device: str = "cuda",
               cap: float = 0.1, cache: pathlib.Path | None = None, delay: int = 0) -> dict:
    """[checkpoint] against [task]'s panel on the seeds at [seeds_path]: its rating with a 95% interval, the panel's
    ratings held (grade's fit), 0 where it does not play the task. A bot.py in its place (one of our scripted teachers)
    is played as a trusted bot and rated on the same scale. [delay]: late's, 1 as the live game plays it."""
    t0 = time.monotonic()
    seeds, sha = g.seeds_of(seeds_path)
    cell: dict[str, Any] = {"checkpoint": str(checkpoint), "seeds": g.n_seeds(seeds), "seeds_sha256": sha,
                            "panel": panel_key(task, tasks_dir.resolve(), sha)}
    policy = g.Local("policy", load_bot(checkpoint), schema_of(task)) if str(checkpoint).endswith(".py") else g.Policy("policy", checkpoint, task, device, cap, g.rosters_of(tasks_dir))
    if delay and not policy.failed:
        policy = late(policy, delay)
    if policy.failed:
        return cell | {"rating": 0.0, "lo": 0.0, "hi": 0.0, "status": policy.failed, "seconds": round(time.monotonic() - t0, 1)}
    panel, games = panel_games(task, tasks_dir.resolve(), seeds, sha, threads, cache)
    mine, raw = g.play_against(task, policy, panel, seeds, threads, {"scores": games["scores"]}, g.kits_for(task, seeds))
    g.check_panel(task, panel)
    r, ci = g.rate_beside(task, mine, games["h2h"], raw, games["scores"], name="policy")
    cell |= {"rating": round(r["policy"], 1), "lo": round(ci["policy"][0], 1), "hi": round(ci["policy"][1], 1),
             **{k: v for k, v in g.tally(mine, "policy").items() if k in ("games", "wins", "losses", "draws", "score_share")},
             "h2h": mine}  # its games by opponent: with the panel's cache, the fit again without a replay
    if games["scores"]:
        cell["mean_score"] = {n: round(float(np.mean(v)), 3) for n, v in {**games["scores"], **raw["scores"]}.items()}
    return cell | {"seconds": round(time.monotonic() - t0, 1)}


def score(checkpoint: str, tasks_dir: pathlib.Path, out: pathlib.Path, tasks: list[str] | None = None, seeds_dir: pathlib.Path | None = None,
          threads: int = 4, device: str = "cuda", cap: float = 0.1, cache: pathlib.Path | None = None, delay: int = 0) -> dict:
    """[checkpoint]'s Bench row against the panels alone: each of [tasks] (every task by default) on its public practice
    seeds (environment/practice/seeds.json; [seeds_dir]'s <task>.json in their place), out/<task>.json as each lands,
    then headline's over out. Runs of a few tasks each into one [out] make one row."""
    out.mkdir(parents=True, exist_ok=True)
    for task in tasks or list(TASKS):
        seeds_path = seeds_dir / f"{task}.json" if seeds_dir else tasks_dir / task / "environment" / "practice" / "seeds.json"
        cell = score_task(task, checkpoint, tasks_dir, seeds_path, threads, device, cap, cache, delay)
        (out / f"{task}.json").write_text(json.dumps(cell) + "\n")
        log.info("%s: %.1f [%.1f, %.1f] in %.0f s%s", task, cell["rating"], cell["lo"], cell["hi"], cell["seconds"],
                 f" ({cell['status']})" if "status" in cell else "")
    return headline(out)


def headline(out: pathlib.Path) -> dict:
    """The row in [out]: every task's cell, the headline the mean of their ratings over every Bench task (0 for a task
    with no cell yet, as for one it does not play), its interval the mean of the ends; written to out/headline.json."""
    cells = {t: json.loads((out / f"{t}.json").read_text()) for t in TASKS if (out / f"{t}.json").is_file()}
    got = [cells.get(t, {"rating": 0.0, "lo": 0.0, "hi": 0.0}) for t in TASKS]
    doc = {"headline": round(float(np.mean([x["rating"] for x in got])), 1), "headline_lo": round(float(np.mean([x["lo"] for x in got])), 1),
           "headline_hi": round(float(np.mean([x["hi"] for x in got])), 1), "missing": [t for t in TASKS if t not in cells], "tasks": cells}
    (out / "headline.json").write_text(json.dumps(doc, indent=1) + "\n")
    return doc
