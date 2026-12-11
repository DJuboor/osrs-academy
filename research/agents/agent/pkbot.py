"""A local model writes a duel bot, and revises it from how it fights (the arena's written bots, rl/rs_rl/written.py).

The model gets the duel contract (each observation column and action option, in order, from rl/contract.json), the bot's
interface and the task; never the scripted baseline's code. Each version it writes enters an RL run's ladder as its own
entrant (`<run>/bots/<name>-r<k>.py`, rated `w:<name>-r<k>` beside the run's checkpoints and the baseline). Once a
version has played enough rated fights, the model gets back its rating and range, its record against each opponent
and how it played (eats and specs a fight, the share of hits taken under protection, food left at death), and writes
the next. Every round goes to <runs_dir>/pkbot/<name>.jsonl.

    uv run python -m agent.pkbot --run ~/osrs-academy/rl-runs/duel-tribrid-2 --name pk1 --rounds 6
"""

from __future__ import annotations

import argparse
import hashlib
import json
import logging
import re
import subprocess
import sys
import time
from pathlib import Path
from typing import Any

from openai import OpenAI

from agent.cfg import cfg_get, code_sum

log = logging.getLogger("agent.pkbot")

TASK = """You write a bot that fights a 1v1 PvP duel in RuneScape 2009 (build 530) against another fighter (the task says
each side's kit). It wins only by killing the opponent; a fight that runs out its tick budget is a loss for both.
The game ticks every 0.6 s and your bot decides every tick.

The task: {task}
Your kit: {kit}

Write one Python file defining:

    def act(obs: dict, mask: dict) -> dict

obs: {{"self": [...], "opponent": [...], "events": [...]}}, numbers laid out as documented below.
mask: a dict keyed by head name, {{"attack": [1, 1, ...], ...}}: mask["attack"][1] is 1 when option 1 of the
attack head can be taken this tick. Never index obs or mask by number at the top level.
Return a dict with one integer a head, by name: {answer}. A head you leave out plays 0.
The heads: {heads}. Option 0 of every head is
"do nothing"; never return an option whose mask is 0. Use only the standard library and keep any state you need in module globals (one bot plays several
fights at once, one call a row, so key state on nothing you cannot read from obs). You have 0.5 s a tick for all
rows; an exception or a late answer plays nothing that tick. Let an error raise: one that escapes act comes back to
you with its message, and one you catch and answer zeros for is a tick lost that nobody can report.

The observation:
{observation}

The actions:
{actions}

Answer with the whole file in one ```python block, then one paragraph saying what it does and what you changed."""

BOSS_TASK = """You write a bot that fights a boss in RuneScape 2009 (build 530) alone: kill it as many times an hour as you
can without dying (a death ends the fight and costs the hour). A fight ends at a kill, a death, or its tick budget.
The game ticks every 0.6 s and your bot decides every tick, one row a fight.

The task: {task}
Your kit: {kit}

Write one Python file defining:

    def act(obs: dict, mask: dict) -> dict

obs: {{"self": [...], "npcs": [...], ...}}, numbers laid out as documented below.
mask: a dict keyed by head name: mask["attack"][1] is 1 when option 1 of the attack head can be taken this tick.
Never index obs or mask by number at the top level.
Return a dict with one integer a head, by name: {answer}. A head you leave out plays 0.
The heads: {heads}. Option 0 of every head is "do nothing"; never return an option whose mask is 0. Use only the
standard library and keep any state you need in module globals (one bot plays many fights at once, one call a row,
so key state on nothing you cannot read from obs). You have 0.5 s a tick for all rows; an exception or a late answer
plays nothing that tick. Let an error raise: one that escapes act comes back to you with its message.

The observation:
{observation}

The actions:
{actions}

Answer with the whole file in one ```python block, then one paragraph saying what it does and what you changed."""

BOSS_FEEDBACK = """Your version {k} has fought {fights} fights.
Kills an hour of fight time {kills_h:.1f}; kill rate {kill:.2f}; deaths a fight {death:.2f}; timeouts a fight
{timeout:.2f}; ticks a kill {ticks_kill}; food and doses a kill {supplies:.1f}; the share of the boss's swings met under
the right protection prayer {prayed:.2f}. Damage taken by its source over all fights: {taken_by}.
Ticks it failed on (an exception or a late answer plays nothing that tick): {failures}{error}
{replay}
Write version {next} as a whole file: keep what worked, change what lost."""

FEEDBACK = """Your version {k} has played {games} rated fights.
Rating {elo:.0f} (95% range {lo:.0f} to {hi:.0f}); the scripted baseline is 1000, the run's checkpoints range {ckpts}.
Record against each opponent (wins-losses-draws): {record}
How it played (eats and specs a fight; protected: the share of hits taken under a protection prayer; food left at
death; idle: the share of its ticks it played nothing on any head; dealt and taken: damage a fight; timeouts: the
share of its fights that ran out the tick budget with nobody dead; ticks: a fight's length): {behaviour}
Ticks it failed on (an exception or a late answer plays nothing that tick): {failures}{error}
{replay}
Write version {next} as a whole file: keep what worked, change what lost."""


def columns(entry: dict) -> str:
    """An observation entry's numbers by index and name, where the contract names them."""
    names = entry.get("columns") or []
    return "\n  By index: " + ", ".join(f"{i} {n}" for i, n in enumerate(names)) if names else ""


def space(contract: dict, task: str) -> dict:
    """The duel space [task] is fought in (duel, or duel_macro's macro heads)."""
    entry = next(t for t in contract["tasks"] if t["name"] == task)
    return contract["spaces"][entry.get("space", "duel")]


def heads(duel: dict) -> str:
    """Each action head by name with its options, and (the macro space's) which heads are read only after another's choice."""
    out = ", ".join(f"{h['name']} (0 to {h['n'] - 1})" for h in duel["actions"]["heads"])
    deps = []
    for head, opts in (duel["actions"].get("dependencies") or {}).items():
        deps += [
            f"{head} is 0 unless {o} is {k}, and then not 0"
            for o, k in opts.get("1", {}).get("require_all", [])
        ]
    return out + ("; " + "; ".join(deps) if deps else "")


def brief(contract: dict, task: str = "duel_tribrid") -> str:
    duel = space(contract, task)
    entry = next(t for t in contract["tasks"] if t["name"] == task)
    obs = "\n".join(
        f"- {e['name']} ({e['shape'][0]} numbers): {e.get('doc', '')}" + columns(e)
        for e in duel["observation"]
    )
    return (BOSS_TASK if task.startswith("boss") else TASK).format(
        answer="{" + ", ".join(f'"{h["name"]}": 0' for h in duel["actions"]["heads"]) + "}",
        heads=heads(duel),
        task=entry.get("doc", ""),
        kit=entry.get("kit", ""),
        observation=obs,
        actions=duel["actions"].get("doc", ""),
    )


def replay(traces: dict) -> str:
    """One fight tick by tick for the bot's author: the latest it lost (else drew, else won), its last ticks as the
    arena kept them (rl/rs_rl/arena.py `traced`). Four rounds of pk5 on totals alone did not move its rating."""
    result = next((r for r in ("lost", "drew", "won") if r in traces), None)
    if result is None:
        return "No fight of it was kept tick by tick."
    f = traces[result]
    lines = []
    for i, t in enumerate(f["ticks"]):
        o = t.get("opp", {})
        played = ", ".join(f"{h} {k}" for h, k in t.get("played", {}).items()) or "nothing"
        lines.append(
            f"t{f['from'] + i}: hp {t.get('hp')} prayer {t.get('prayer')} food {t.get('food')} {t.get('weapon') or 'no'} weapon"
            f"{' praying ' + t['praying'] if t.get('praying') else ''}{' frozen' if t.get('frozen') else ''} | played {played}"
            f" | dealt {t.get('dealt')} taken {t.get('taken')} | opponent {o.get('hp')} hp, {o.get('weapon') or 'no'} weapon"
            f"{', praying ' + o['praying'] if o.get('praying') else ''}, {o.get('distance')} away"
            f"{', frozen' if o.get('frozen') else ''}{', ate' if o.get('ate') else ''}{', drank' if o.get('drank') else ''}"
        )
    return (
        f"A fight it {result} against {f['against']}, {f['length']} ticks long, tick by tick from tick {f['from']} (your hitpoints, "
        "prayer points and food left, your weapon's style and protection prayer | the heads you played, by option | damage "
        "dealt and taken since the tick before | the opponent's share of hitpoints, weapon style, overhead prayer and distance):\n"
        + "\n".join(lines)
    )


TICKS_AN_HOUR = 6000  # 0.6 s a game tick, as rs_rl.boss counts an hour of fight time


def boss_standing(out: Path, entrant: str) -> dict[str, Any] | None:
    """A written boss bot's fights from rs_rl.boss --eval's folder (fights.jsonl, written.jsonl): its measures, or None
    before it has fought."""

    def lines(name: str) -> list[dict[str, Any]]:
        f = out / name
        rows = [json.loads(ln) for ln in f.read_text().splitlines() if ln.strip()] if f.exists() else []
        return [r for r in rows if r.get("entrant") == entrant]

    rs = lines("fights.jsonl")
    if not rs:
        return None
    kills = sum(int(r.get("kills", int(bool(r.get("killed"))))) for r in rs)
    ticks = sum(int(r.get("ticks") or 0) for r in rs)
    taken: dict[str, int] = {}
    for r in rs:
        for src, v in (r.get("taken_by") or {}).items():
            taken[src] = taken.get(src, 0) + int(v[0] if isinstance(v, list) else v)
    written = (lines("written.jsonl") or [{}])[-1]
    n = len(rs)
    return {
        "fights": n,
        "kills_h": TICKS_AN_HOUR * kills / max(ticks, 1),
        "kill": sum(1 for r in rs if r.get("killed")) / n,
        "death": sum(1 for r in rs if r.get("died")) / n,
        "timeout": sum(1 for r in rs if r.get("timeout")) / n,
        "ticks_kill": round(ticks / kills) if kills else "no kill",
        "supplies": sum(int(r.get("food_used") or 0) + int(r.get("doses_used") or 0) for r in rs)
        / max(kills, 1),
        "prayed": sum(float(r.get("prayed_right") or 0) for r in rs) / n,
        "taken_by": taken,
        "failures": int(written.get("failures") or 0),
        "error": written.get("error"),
    }


def boss_replay(out: Path, entrant: str, last: int = 30) -> str:
    """The last ticks of the first traced fight (rs_rl.boss --trace), for the bot's author."""
    f = out / "trace.jsonl"
    rows = [json.loads(ln) for ln in f.read_text().splitlines() if ln.strip()] if f.exists() else []
    rows = [r for r in rows if r.get("entrant") == entrant and r.get("row") == 0]
    if not rows:
        return "No fight of it was kept tick by tick."
    keep = lambda r: {k: v for k, v in r.items() if k not in ("entrant", "boss", "row")}
    return f"Its first fight's last {min(last, len(rows))} ticks:\n" + "\n".join(
        json.dumps(keep(r), separators=(",", ":")) for r in rows[-last:]
    )


def code(reply: str) -> str | None:
    m = re.search(r"```python\n(.*?)```", reply, re.DOTALL)
    if not m:
        return None
    src = m.group(1)
    try:
        compile(src, "bot.py", "exec")
    except SyntaxError:
        return None
    return src if "def act" in src else None


TRIAL = """
import importlib.util, json, random, sys
spec = importlib.util.spec_from_file_location("bot", sys.argv[1])
bot = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bot)
shape = json.loads(sys.argv[2])
random.seed(0)
played = 0
for tick in range(40):
    obs = {k: [random.random() if tick else 0.0 for _ in range(n)] for k, n in shape["obs"].items()}
    mask = {k: [1] + [random.randint(0, 1) if tick > 1 else tick for _ in range(n - 1)] for k, n in shape["heads"].items()}
    a = bot.act(obs, mask)
    assert isinstance(a, dict) and all(h in shape["heads"] for h in a), f"act returned {a!r}: a dict with one integer a head, by name ({', '.join(shape['heads'])})"
    a = [a.get(h, 0) for h in shape["heads"]]
    for (h, n), x in zip(shape["heads"].items(), a):
        assert isinstance(x, int) and 0 <= x < n, f"head {h}: {x!r} is not one of its {n} options"
        assert mask[h][x] == 1, f"head {h}: option {x} was masked (mask {mask[h]})"
    played += any(a)
assert played, "act answered nothing (every head 0) on all 40 sample ticks, most of them with options open: if it catches its own exceptions, the error is hidden there; let it raise"
"""


def trial(src: str, contract: dict, folder: Path, task: str = "duel_tribrid") -> str | None:
    """Runs a written file's act on 40 sample ticks (zeros, everything open, then random values and masks) in a child
    Python: None when every answer is one open option a head and it played something on at least one tick, else the
    last line of what went wrong. (pk3's six versions all hid a crash on every tick behind `except Exception: return
    zeros`: 0 failures reported, 0 wins.)"""
    duel = space(contract, task)
    shape = {
        "obs": {e["name"]: e["shape"][0] for e in duel["observation"]},
        "heads": {h["name"]: h["n"] for h in duel["actions"]["heads"]},
    }
    f = folder / "trial.py"
    f.write_text(src)
    try:
        done = subprocess.run(
            [sys.executable, "-I", "-c", TRIAL, str(f), json.dumps(shape)],
            capture_output=True,
            text=True,
            timeout=60,
            check=False,
        )
    except subprocess.TimeoutExpired:
        return "it did not answer 40 sample ticks in 60 s"
    lines = done.stderr.strip().splitlines()
    return None if done.returncode == 0 else "\n".join(lines[-6:])[-800:]


def traces(run: Path, entrant: str) -> dict:
    """What the arena kept of [entrant]'s fights tick by tick (<run>/traces/w_<entrant>.json), or nothing."""
    try:
        return json.loads((run / "traces" / f"w_{entrant}.json").read_text())
    except (OSError, ValueError):
        return {}


def standing(ladder: dict, name: str) -> dict | None:
    row = next((r for r in ladder.get("entrants", []) if r["name"] == name), None)
    if not row:
        return None
    h2h = ladder.get("h2h", {})
    rec = {}
    for b, (w, l, d) in h2h.get(name, {}).items():
        rec[b] = [w, l, d]
    for a, opp in h2h.items():
        if name in opp and a != name:
            w, l, d = opp[name]
            prev = rec.get(a, [0, 0, 0])
            rec[a] = [prev[0] + l, prev[1] + w, prev[2] + d]
    ckpts = [r["elo"] for r in ladder["entrants"] if re.fullmatch(r"u\d+", r["name"])]
    return {**row, "record": rec, "ckpts": f"{min(ckpts):.0f} to {max(ckpts):.0f}" if ckpts else "none yet"}


def boss_round(args: argparse.Namespace, file: Path, entrant: str, k: int) -> dict[str, Any]:
    """Fights version k of a boss bot through the --score command and words what came of it for the next version."""
    out = args.run / "boss-eval" / entrant.removeprefix("w:")
    out.mkdir(parents=True, exist_ok=True)
    cmd = args.score.format(entrant=entrant, file=file, out=out)
    done = subprocess.run(cmd, shell=True, capture_output=True, text=True, check=False)
    got = boss_standing(out, entrant)
    if got is None:
        why = (done.stderr.strip().splitlines() or ["no output"])[-1][:300]
        log.info("%s fought nothing (%s)", entrant, why)
        return {"feedback": f"Version {k} fought no fights ({why}); write version {k + 1}."}
    log.info("%s: %.1f kills an hour over %d fights", entrant, got["kills_h"], got["fights"])
    error = f"; the last error: {got['error']}" if got.get("error") else ""
    fields = {key: v for key, v in got.items() if key != "error"}
    text = BOSS_FEEDBACK.format(k=k, next=k + 1, error=error, replay=boss_replay(out, entrant), **fields)
    return {**got, "feedback": text}


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--run", type=Path, required=True, help="the RL run whose ladder the bot joins")
    ap.add_argument("--name", required=True)
    ap.add_argument(
        "--rounds",
        type=int,
        default=6,
        help="versions that fight (a file that fails its sample ticks is not one)",
    )
    ap.add_argument(
        "--fixes",
        type=int,
        default=4,
        help="times a version that fails its sample ticks may be written again",
    )
    ap.add_argument("--games", type=int, default=40, help="rated fights a version plays before its feedback")
    ap.add_argument("--wait", type=float, default=7200, help="seconds to wait for those fights")
    ap.add_argument(
        "--contract", type=Path, default=Path(__file__).resolve().parents[2] / "rl" / "contract.json"
    )
    ap.add_argument(
        "--task",
        default="duel_tribrid",
        help="the duel task the run's ladder fights (its kit goes into the brief)",
    )
    ap.add_argument("--model", default=cfg_get("llm", "model"))
    ap.add_argument("--max-tokens", type=int, default=8000, help="a reply's budget, its reasoning included")
    ap.add_argument(
        "--thinking", action="store_true", help="let the model reason first (it shares the budget)"
    )
    ap.add_argument("--timeout", type=float, default=1500, help="seconds a reply may take")
    ap.add_argument(
        "--score",
        default="",
        help="a boss task's fights for each version: a shell command with {entrant}, {file} and {out}, which runs"
        " rs_rl.boss --eval {entrant}=w:{file} --kernel --trace 1 --out {out} (in the rlpool-train image on the host)",
    )
    args = ap.parse_args()
    if args.task.startswith("boss") and not args.score:
        ap.error("a boss task needs --score: the command that fights a version")
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    llm = OpenAI(
        base_url=cfg_get("llm", "base_url"),
        api_key=cfg_get("llm", "api_key"),
        timeout=cfg_get("llm", "timeout_s"),
    )
    out = Path(cfg_get("episode", "runs_dir")) / "pkbot" / f"{args.name}.jsonl"
    out.parent.mkdir(parents=True, exist_ok=True)
    bots = args.run / "bots"
    bots.mkdir(exist_ok=True)
    contract = json.loads(args.contract.read_text())
    messages: list[dict[str, Any]] = [{"role": "user", "content": brief(contract, args.task)}]
    for k in range(1, args.rounds + 1):
        # a file that does not run on sample ticks never reaches the ladder: its error goes straight back, and it is
        # written again (up to --fixes times) without the round being spent (pk4 spent all six this way and never fought)
        src, broke = None, ""
        for _ in range(args.fixes + 1):
            # a whole file in one reply, and a longer wait than an agent's turn gets; thinking off unless asked (with
            # it on the reasoning spent a 12,000-token budget and no file came)
            done = llm.chat.completions.create(
                model=args.model,
                messages=messages,
                max_tokens=args.max_tokens,
                timeout=args.timeout,
                extra_body={"chat_template_kwargs": {"enable_thinking": args.thinking}},
            )
            reply = done.choices[0].message.content or ""
            messages.append({"role": "assistant", "content": reply})
            src = code(reply)
            row: dict[str, Any] = {
                "round": k,
                "t": round(time.time()),
                "model": args.model,
                "harness": code_sum(),
                "brief": hashlib.sha256(messages[0]["content"].encode()).hexdigest()[:12],
                "reply": reply,
            }
            broke = (
                "it had no complete, valid ```python file defining act"
                if src is None
                else trial(src, contract, out.parent, args.task)
            )
            if not broke:
                break
            messages.append(
                {
                    "role": "user",
                    "content": f"That file failed on sample ticks before any fight:\n{broke}\nFix it and write the whole file again.",
                }
            )
            row["error"] = broke
            with out.open("a") as f:
                f.write(json.dumps(row) + "\n")
        if broke or src is None:
            log.info("version %d never passed its sample ticks", k)
            continue
        entrant = f"{args.name}-r{k}"
        (bots / f"{entrant}.py").write_text(src)
        if args.task.startswith(
            "boss"
        ):  # no ladder: the version fights the boss through --score, and hears how
            fought = boss_round(args, bots / f"{entrant}.py", f"w:{entrant}", k)
            row["standing"] = fought
            messages.append({"role": "user", "content": fought["feedback"]})
            with out.open("a") as f:
                f.write(json.dumps(row) + "\n")
            continue
        log.info("%s written; waiting for %d rated fights", entrant, args.games)
        got, until = None, time.time() + args.wait
        while time.time() < until:
            time.sleep(30)
            try:
                got = standing(json.loads((args.run / "ladder.json").read_text()), f"w:{entrant}")
            except (OSError, ValueError):
                got = None
            if got and got["games"] >= args.games:
                break
        row["standing"] = got
        if not got:
            messages.append(
                {
                    "role": "user",
                    "content": f"Version {k} played no rated fights in time; write version {k + 1}.",
                }
            )
        else:
            messages.append(
                {
                    "role": "user",
                    "content": FEEDBACK.format(
                        k=k,
                        next=k + 1,
                        games=got["games"],
                        elo=got["elo"],
                        lo=got.get("lo") or got["elo"],
                        hi=got.get("hi") or got["elo"],
                        ckpts=got["ckpts"],
                        record=json.dumps(got["record"]),
                        behaviour=json.dumps(got.get("behaviour")),
                        failures=got.get("failures", 0),
                        error=f"; the last error: {got['error']}" if got.get("error") else "",
                        replay=replay(traces(args.run, entrant)),
                    ),
                }
            )
            log.info("%s: %.0f over %d fights", entrant, got["elo"], got["games"])
        with out.open("a") as f:
            f.write(json.dumps(row) + "\n")


if __name__ == "__main__":
    main()
