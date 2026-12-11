"""rl-runs as one summary for the orb's Arena (orb/web/runs.js): rl-runs/board.json, read by one fetch.

    python3 -m rs_rl.board [--root DIR] [--every SECONDS]     write board.json once, or again every SECONDS
    python3 -m rs_rl.board eval <track> <out-dir>             a league eval's record (the launchers call it)

Standard library only, on the worlds' host (`nohup python3 -m rs_rl.board --every 300 &` keeps it current). What the page shows comes from here
and from nowhere else:

  tracks     rl/league/<track>.json, each naming its headline number, up to two more, a guardrail, its samples axis
             and its reference (the champion, with the lineage that led to it); an episode's score is the league's own
             scorer's (rs_rl.league.SCALARS); a new file is a new tile, chart and column
  arms       the training runs, a run's seeds as one arm (`arm` in its start record, else its name without a seed suffix,
             kept apart where their settings differ); each with its change and baseline (the start record's, else
             rl/experiments.jsonl's row of that id), its scored points on every track and its verdict against its baseline
  points     a scored checkpoint: a league-<track>-<run>-uNNNNN folder, counted once every episode of its eval is in,
             at the run's samples on that track with its parents' (and its lineage's) counted, carrying the eval that
             made it (eval.json beside the episodes, inferred from them for older folders and marked so)
  runs       for a run of the unified trainer: its stages with their passes, the current stage's parts against what they
             need, its training curves cut where a stage changes, its starts, its skills (skills.json beside its metrics,
             R17's diagnosis; SKILLS names them)
  comparisons  a row of rl/experiments.jsonl with `arms` whose arms have runs: its arms (each with its change, seeds,
             samples and samples a second), its baseline and, once rs_rl.compare has played them, each arm's score
             share against the baseline at equal clock and at every 5M mark, with the behaviour measures of the same
             fights (rl-runs/<comparison>/compare.json); check and bench runs are in none and in no table

A file that grows is streamed and only its end is read past CAP bytes; an unreadable run is left out with a note; what a
file gave is kept by its size and time (board.cache.json), so a pass re-reads only what moved. The summary is written
beside its temporary file and renamed, so the page never reads half of one.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import logging
import math
import os
import pathlib
import random
import re
import sys
import time

RL = pathlib.Path(__file__).resolve().parent.parent
HOUR = 6000  # Boss.HOUR: an hour's game ticks
CAP = 64 << 20  # a file larger than this is read from this far before its end
GAP = 900  # seconds between two updates that count as the trainer being down
ROWS = 8  # the table's default rows
CHECK = re.compile(r"check|bench|smoke")  # a run that tries the machinery, not a change
T95 = {1: 12.706, 2: 4.303, 3: 3.182, 4: 2.776, 5: 2.571, 6: 2.447, 7: 2.365, 8: 2.306, 9: 2.262}  # Student's t, 95% two-sided, by degrees of freedom
# The skills an arm's page shows, in order; the bars are the skill-gap study's (its section 9, a drill's pass mark), `key`
# rs_rl.skills' name for the measure. R17's diagnosis writes a run's values to <run>/skills.json:
#   {"skills": {"<id>": {"points": [{"u", "x": own samples, "v", "lo", "hi"}, ...],     the measure at each diagnosis
#                        "sees": {"fact", "acc", "chance", "ok"},                     the probe on what the heads read
#                        "acts": {"ok", "shift"},                                     the edit test (null: not run)
#                        "remedy": "auxiliary loss" | "drill" | "more of the task",   what the router chose (null: none)
#                        "bar": a number to override the one here}}}
# an id not here also carries "name", "sprite", "measure", "better"; a field it lacks is drawn dashed.
SKILLS = [
    {"id": "eat_hp", "name": "Eat on hitpoints", "sprite": "item/385", "measure": "eats at 80% hitpoints or more", "key": "overeat", "better": "lower", "bar": 0.10},
    {"id": "spec_low", "name": "Special on a low target", "sprite": "item/5698", "measure": "target's hitpoints at a special", "key": "spec_target_hp", "better": "lower", "bar": 0.50},
    {"id": "freeze_step", "name": "Freeze and step off", "sprite": "item/4675", "measure": "ticks out of a frozen target's reach", "key": "kite_frozen", "better": "higher", "bar": 0.45},
    {"id": "style_off", "name": "Style off the overhead", "sprite": "item/9185", "measure": "attacks into the overhead, another style open", "key": "into_overhead", "better": "lower", "bar": 0.20},
    {"id": "combo_eat", "name": "Combo eat under a burst", "sprite": "item/3144", "measure": "eats under 40% that are combo eats", "key": "combo_when_low", "better": "higher", "bar": 0.35},
    {"id": "overhead", "name": "Overhead met", "sprite": "ui/149", "measure": "overhead right as a swing goes out", "key": "prayed_right", "better": "higher", "bar": None},
    {"id": "uptime", "name": "Attack uptime", "sprite": "item/4151", "measure": "ticks the attack timer runs", "key": "attack_uptime", "better": "higher", "bar": None},
]
PX = ("eats_at_80", "specs_at_80", "attack_uptime", "hp_wasted_a_fight")  # rs_rl.compare's behaviour measures, a side of a matchup
GROUPS = ("duel", "boss", "surv")  # the unified trainer's task groups, as its samples_by names them
NAME = re.compile(r"^[A-Za-z0-9._-]{1,64}$")
# what a unified run's training curve of each group measures (its metrics rows' duel.scripted win, boss kills, surv goal_dealt)
CURVES = {"duel": {"name": "wins against the scripted baseline", "percent": True}, "boss": {"name": "kills an episode"}, "surv": {"name": "the goal's hitpoints dealt", "percent": True}}
log = logging.getLogger("rs_rl.board")


# ---- reading ----
def lines(path: pathlib.Path, cap: int = CAP):
    """A jsonl file's rows, streamed; only its last [cap] bytes when it is larger (a grown log is never read whole)."""
    with open(path, "rb") as f:
        size = os.fstat(f.fileno()).st_size
        if size > cap:
            f.seek(size - cap)
            f.readline()
        for line in f:
            try:
                yield json.loads(line)
            except ValueError:
                continue


def sig(path: pathlib.Path) -> list[int]:
    s = path.stat()
    return [s.st_mtime_ns, s.st_size]


def thin(pts: list, n: int = 120) -> list:
    return pts if len(pts) <= n else [pts[int(i * len(pts) / n)] for i in range(n)] + [pts[-1]]


def boot(xs: list[float], reps: int = 300) -> list[float]:
    """The mean with its 95% percentile bootstrap interval (rs_rl.league.interval's, without numpy)."""
    n, rng = len(xs), random.Random(0)
    bs = sorted(sum(rng.choices(xs, k=n)) / n for _ in range(reps))
    return [round(sum(xs) / n, 4), round(bs[int(0.025 * reps)], 4), round(bs[int(0.975 * reps) - 1], 4)]


def paired(a: dict[str, float], b: dict[str, float], reps: int = 300) -> list[float]:
    """b - a over the episodes both played (rs_rl.league.difference's rule): mean, lo, hi, pairs."""
    both = sorted(a.keys() & b.keys())
    if both:
        return boot([b[k] - a[k] for k in both], reps) + [len(both)]
    rng, xa, xb = random.Random(0), list(a.values()), list(b.values())
    ds = sorted(sum(rng.choices(xb, k=len(xb))) / len(xb) - sum(rng.choices(xa, k=len(xa))) / len(xa) for _ in range(reps))
    return [round(sum(xb) / len(xb) - sum(xa) / len(xa), 4), round(ds[int(0.025 * reps)], 4), round(ds[int(0.975 * reps) - 1], 4), 0]


# ---- an eval's episodes ----
# What an episode is worth on a track is the league's to say: `score` is rs_rl.league.SCALARS[<the track file's scalar>],
# which also names the episode for pairing, so the page follows whatever the league promotes on. What else a track
# shows of an episode (its secondaries, its guardrail) is read here, by track.
def _pvm(r: dict) -> dict:
    sc = HOUR / max(r["ticks"], HOUR)
    return {"deaths": r.get("deaths", 0) * sc, "net_gp": (r["kills"] * r["drop_gp"] - r["gp_lost"]) * sc, "net_eq": (r["kills"] - r["gp_lost"] / r["drop_gp"]) * sc}


def _jad(r: dict) -> dict:
    return {"dealt": 1.0 - r["goal_left"]}


MORE = {"pvm": _pvm, "jad": _jad}
CKPT = re.compile(r"^/runs/(?:archive/)?([^/]+)/(?:checkpoints/)?u0*(\d+)\.pt$")


def league_scorer(t: dict):
    """The league's scorer of this track's episodes: (row) -> (pairing key, score). THE SEAM: whatever rs_rl.league
    scores a track by is what the page shows; a scorer of another shape is adapted here and nowhere else."""
    try:
        from rs_rl import league  # numpy: on the worlds' host and in the trainer's image; without it the track is left out
    except ImportError:
        return None
    try:
        return league.scalar(t)  # the track's own scalar, pvm_norm with the track file's frozen reference table
    except KeyError:
        return None


def boss_rates(d: pathlib.Path) -> dict[str, float]:
    """A league folder's mean kills an hour on each boss."""
    by: dict[str, list] = {}
    for r in lines(d / "fights.jsonl"):
        try:
            by.setdefault(r["boss"], []).append(r["kills"] * HOUR / max(r["ticks"], HOUR))
        except (KeyError, TypeError):
            continue
    return {k: round(sum(v) / len(v), 6) for k, v in by.items()}


EVAL_KEYS = ("JAR", "POOL", "TASK", "SEED", "SEEDS", "AGENTS", "BOSSES", "ACCOUNTS", "SPEED", "DELAY")


def eval_id(env: dict) -> str:
    """What makes two scores comparable, as one short name: the eval's settings."""
    return hashlib.sha256(json.dumps({k: str(env[k]) for k in sorted(env) if k in EVAL_KEYS}, sort_keys=True).encode()).hexdigest()[:10]


def expected(env: dict) -> int | None:
    """How many episodes the eval set holds, where its settings say."""
    try:
        if "BOSSES" in env:
            return len(str(env["BOSSES"]).split(",")) * len(str(env["ACCOUNTS"]).split()) * int(env["AGENTS"])
        if "SEEDS" in env:
            return len(str(env["SEEDS"]).split()) * int(env["AGENTS"])
    except (KeyError, ValueError):
        pass
    return None


def record_eval(track: str, out: pathlib.Path, rl: pathlib.Path = RL, env: dict | None = None) -> dict:
    """Writes <out>/eval.json: the eval that makes this folder's score (the track file's settings as the launcher got them
    in its environment, the track file's hash, the pool's, the tree's commit). The league's launchers call it."""
    env = os.environ if env is None else env
    file = rl / "league" / f"{track}.json"
    t = json.loads(file.read_text())
    used = {k: str(env[k]) for k in EVAL_KEYS if k in env} or {k: str(v) for k, v in t["eval"]["env"].items()}
    rec = {"track": track, "id": eval_id(used), "env": used, "track_file": hashlib.sha256(json.dumps(t["eval"], sort_keys=True).encode()).hexdigest()[:10],
           "commit": (rl / "COMMIT").read_text().strip() if (rl / "COMMIT").exists() else None, "time": round(time.time())}
    out.mkdir(parents=True, exist_ok=True)
    (out / "eval.json").write_text(json.dumps(rec, indent=1) + "\n")
    return rec


def league_folder(d: pathlib.Path, t: dict, value) -> dict:
    """One league folder: its episodes' worth by key, its eval (recorded, or inferred from the episodes), whether it is whole."""
    f = d / "fights.jsonl"
    eps: dict[str, dict] = {}
    seen: dict[str, set] = {"BOSSES": set(), "ACCOUNTS": set(), "SEEDS": set()}
    order: dict[str, list] = {k: [] for k in seen}
    rows = 0
    if f.is_file():
        for r in lines(f):
            try:
                k, v = value(r)
            except (KeyError, TypeError, ZeroDivisionError):
                continue
            eps[k] = v
            rows = max(rows, int(r.get("row", 0)) + 1)
            for name, key in (("BOSSES", "boss"), ("ACCOUNTS", "account"), ("SEEDS", "seed")):
                if key in r and r[key] not in seen[name]:
                    seen[name].add(r[key])
                    order[name].append(str(r[key]))
    out: dict = {"n": len(eps), "time": int(f.stat().st_mtime) if f.is_file() else int(d.stat().st_mtime)}
    ev = None
    if (d / "eval.json").is_file():
        try:
            ev = json.loads((d / "eval.json").read_text())
        except ValueError:
            ev = None
    if ev is None:  # an older folder: the track's settings now, unless its episodes show another set
        env = {k: str(v) for k, v in t["eval"]["env"].items()}
        shown = {"BOSSES": order["BOSSES"], "ACCOUNTS": order["ACCOUNTS"], "SEEDS": order["SEEDS"]}
        # more rows a cell than the set has now, or a name it does not have: another eval, read off the episodes
        # (fewer of its names or rows is the same eval, still being played)
        other = ("AGENTS" in env and rows > int(env["AGENTS"])) or any(k in env and set(v) - set(re.split(r"[ ,]", env[k])) for k, v in shown.items())
        if other:
            env.update({k: (",".join(v) if k == "BOSSES" else " ".join(v)) for k, v in shown.items() if k in env and v})
            if "AGENTS" in env:
                env["AGENTS"] = str(rows)
            if "JAR" in env:
                env["JAR"] = "unknown"
        ev = {"track": t["track"], "id": eval_id(env), "env": env, "inferred": True}
    out["eval"] = ev
    if (d / "elo.json").is_file():
        try:
            e = json.loads((d / "elo.json").read_text())
            out["elo"] = [e["elo"], e["ci"][0], e["ci"][1]]
            pool = str(e.get("pool") or "").removeprefix("/runs/")
            if ev.get("inferred") and pool and pool != ev["env"].get("POOL"):  # scored against another pool
                ev["env"].update(POOL=pool, JAR="unknown")
                ev["id"] = eval_id(ev["env"])
        except (ValueError, KeyError, IndexError, TypeError):
            pass
    want = expected(ev["env"])
    out["of"] = want
    out["whole"] = bool(eps) and (len(eps) >= want if want else t["headline"]["key"] != "elo" or "elo" in out)
    if eps:
        keys = sorted(next(iter(eps.values())))
        out["v"] = {k: boot(xs) for k in keys if (xs := [e[k] for e in eps.values() if e[k] is not None])}
    for c in t.get("columns") or []:  # a column's own eval set beside the scalar (rs_rl.league column): its score as written
        try:
            doc = json.loads((d / f"{c['key']}.json").read_text())
            if doc.get("eval") == c["eval"]:
                out.setdefault("v", {})[c["key"]] = doc["score"]
        except (OSError, ValueError, KeyError, TypeError):
            pass
    return out


def episodes(d: pathlib.Path, value, key: str) -> dict[str, float]:
    out = {}
    for r in lines(d / "fights.jsonl"):
        try:
            k, v = value(r)
            if v[key] is not None:
                out[k] = v[key]
        except (KeyError, TypeError, ZeroDivisionError):
            continue
    return out


# ---- a run ----
def read_run(d: pathlib.Path) -> dict | None:
    """A run's metrics.jsonl, streamed into what the summary needs (a resumed trainer repeats update numbers: the later
    copy counts), and its start records."""
    by: dict[int, tuple] = {}
    unified = False
    for r in lines(d / "metrics.jsonl"):
        u = r.get("update")
        if u is None:
            continue
        sb = r.get("samples_by")
        unified = unified or sb is not None
        duel, boss, surv = r.get("duel") or {}, r.get("boss") or {}, (r.get("surv") or {}).get("all") or {}
        if not isinstance(boss, dict) or "all" not in boss and "by" not in boss:
            boss = {}
        sk = next((k for k in duel if k.startswith("scripted")), None) if sb is not None else None
        lb, ball = r.get("lesson_bosses") or {}, boss.get("all") or {}
        parts = {k: [v.get("kills"), v.get("episodes"), v.get("share")] for k, v in lb.items()} or {k: [v.get("kills"), v.get("episodes"), None] for k, v in (boss.get("by") or {}).items()}
        by[u] = (r.get("time"), r.get("samples", 0), r.get("samples_total"), [sb.get(g) for g in GROUPS] if sb else None, duel[sk]["win"] if sk else None,
                 ball.get("kills"), ball.get("episodes"), surv.get("goal_dealt"), r.get("stage"), r.get("lesson"), parts if sb is not None and "stage" in r else None,
                 r.get("steps_per_s_all") or r.get("steps_per_s"), r.get("lesson_passed"), bool(lb), r.get("clock_used"))
    if not by:
        return None
    us = sorted(by)
    cum, marks, gaps, active, prev = 0, {}, [], 0, None
    for u in us:
        t_, s, tot, sb = by[u][:4]
        cum += s or 0
        marks[u] = [tot if tot is not None else cum] + (sb or [None, None, None])
        if prev and t_ and prev[0]:
            dt = t_ - prev[0]
            if dt > GAP:
                gaps.append([prev[0], t_, u])
            elif dt > 0:
                active += dt
        prev = by[u]
    last = by[us[-1]]
    out = {"updates": us[-1], "first": by[us[0]][0], "last": last[0], "active": active, "gaps": gaps[-6:], "unified": unified, "own": marks[us[-1]][0],
           "by": dict(zip(GROUPS, last[3])) if last[3] else None, "steps_s": last[11], "stage": last[8], "lesson": last[9], "marks": marks, "clock": last[14]}
    out["args"], starts, out["lessons"] = start_records(d)
    out["starts"] = starts[-8:]
    if unified:
        out["detail"] = detail(by, us, out["lessons"], out["args"].get("lesson_floor"))
    return out


def start_records(d: pathlib.Path) -> tuple[dict, list[dict], list | None]:
    """A run's start records: its trainer's arguments (the last start's), its starts, its lesson plan."""
    args, starts, lessons = {}, [], None
    if (d / "manifest.jsonl").is_file():
        for m in lines(d / "manifest.jsonl", 4 << 20):
            starts.append({"time": m.get("time"), "start": m.get("start"), "commit": m.get("commit"), "dirty": m.get("dirty"),
                           "builds": sorted({str(b) for b in (m.get("builds") or {}).values() if b})})
            args = m.get("args") or args
            lessons = m.get("lessons") or lessons
    if not args and (d / "manifest.json").is_file() and (d / "manifest.json").stat().st_size < (4 << 20):
        try:
            args = json.loads((d / "manifest.json").read_text()).get("args") or {}
        except ValueError:
            args = {}
    return {k: v for k, v in args.items() if isinstance(v, (str, int, float, bool, list)) or v is None}, starts, lessons


def detail(by: dict, us: list[int], lessons: list | None, part_floor: float | None = None) -> dict:
    """A unified run's page: the training curve of each task group, cut where the stage changes (a fresh window holds
    only the quick deaths, so a stage's line starts once every part's window is half full), each part's own curve, the
    passes, and where the current stage stands."""
    segs: dict = {g: {} for g in GROUPS}
    psegs: dict = {}
    passes = []
    for u in us:
        t_, _, _, sb, win, kills, eps, dealt, stage, _, parts, _, passed, lessoned = by[u][:14]
        if passed:
            passes.append({"update": passed.get("update", u), "stage": passed.get("stage"), "x": passed.get("samples_boss"), "v": passed.get("kills")})
        if not sb:
            continue
        st = stage or 0
        if sb[0] is not None and win is not None:
            segs["duel"].setdefault(0, []).append([sb[0], round(win, 4)])
        if sb[2] is not None and dealt is not None:
            segs["surv"].setdefault(0, []).append([sb[2], round(dealt, 4)])
        if sb[1] is None:
            continue
        full = [p for p in (parts or {}).values() if p[0] is not None]
        ready = (min(p[1] or 0 for p in full) >= 40) if lessoned and full else (eps or 0) >= 150 if stage is not None else kills is not None
        if not ready:
            continue
        mean = sum(p[0] for p in full) / len(full) if lessoned and full else kills
        if mean is not None:
            segs["boss"].setdefault(st, []).append([sb[1], round(mean, 4)])
        if stage is not None:
            for k, p in (parts or {}).items():
                if p[0] is not None:
                    psegs.setdefault(k, {}).setdefault(st, []).append([sb[1], round(p[0], 4)])
    out = {"curves": {g: [thin(v[k], 90) for k in sorted(v)] for g, v in segs.items() if v}, "parts_curves": {k: [thin(v[s], 60) for s in sorted(v)] for k, v in psegs.items()}, "passes": passes, "units": CURVES}
    last = by[us[-1]]
    if lessons and last[8] is not None and last[8] < len(lessons):
        now = lessons[last[8]]
        bar, parts = now.get("bar"), {k: p for k, p in (last[10] or {}).items() if p[0] is not None}
        floor = round(part_floor * bar, 4) if bar and part_floor else None  # the trainer's --lesson-floor: each part at this share of the bar
        out["stages"] = [{"name": l["name"], "needs": l.get("bar"), "pass": next((p["update"] for p in passes if p["stage"] == i + 1), None)} for i, l in enumerate(lessons)]
        out["stage"] = last[8]
        out["parts"] = [{"id": k, "v": round(p[0], 3), "n": p[1], "needs": floor, "share": p[2], "holds": bool(floor and p[0] < floor)} for k, p in parts.items()]
        if parts:
            mean = sum(p[0] for p in parts.values()) / len(parts)
            out["overall"] = {"v": round(mean, 3), "needs": bar, "holds": bool(bar and mean < bar)}
    return out


# ---- the summary ----
def seedless(name: str) -> str:
    return re.sub(r"(?<=.)-?s\d+$", "", name)


def parent_of(args: dict) -> tuple[str, int] | None:
    m = CKPT.match(str(args.get("init") or ""))
    return (m.group(1), int(m.group(2))) if m else None


def words(text: str, n: int = 6) -> str:
    w = str(text).split()
    return " ".join(w) if len(w) <= n else " ".join(w[:n]) + " …"


# ---- comparisons ----
def records(rows: list[dict], arms: dict[str, dict]) -> list[dict]:
    """The comparisons in rl/experiments.jsonl: a row with `arms` ({key: what that arm changes}, or a list of keys) at
    least two of whose keys name an arm with runs. A key is an arm's name (a run's --arm, else its name without the seed
    suffix) as it is, or after the longest dash-prefix of the row's id that makes one (r16-c1-entropy's `flat` is the arm
    r16-c1-flat). The baseline: the row's `baseline`, else the arm the others' start records name, else the first. An
    arm's change: the row's words for it where they are six or fewer, else its start record's, else the row's cut to
    six. [arms]: {name: {"change", "baseline"}} of the arms that have runs."""
    out = []
    for e in rows:
        spec = e.get("arms")
        if not e.get("id") or not isinstance(spec, (dict, list)):
            continue
        spec = spec if isinstance(spec, dict) else {k: None for k in spec}
        parts = str(e["id"]).split("-")
        prefixes = ["-".join(parts[:k]) for k in range(len(parts), 0, -1)]
        named = []
        for key, about in spec.items():
            name = key if key in arms else next((f"{p}-{key}" for p in prefixes if f"{p}-{key}" in arms), None)
            if name and name not in [n for n, _, _ in named]:
                named.append((name, str(key), about if isinstance(about, str) else (about or {}).get("change") if isinstance(about, dict) else None))
        if len(named) < 2:
            continue
        names = [n for n, _, _ in named]
        split, cut = [n.split("-") for n in names], 0  # an arm's short name: its key, else its name past the dashed words all share
        while all(len(p) > cut + 1 for p in split) and len({p[cut] for p in split}) == 1:
            cut += 1
        want = str(e.get("baseline") or "")
        base = next((n for n, k, _ in named if want in (n, k)), None) or next((arms[n]["baseline"] for n in names if arms[n].get("baseline") in names), None) or names[0]
        out.append({"id": str(e["id"]), "name": str(e.get("name") or e["id"]), "date": e.get("date"), "box": e.get("box_s"), "about": e.get("hypothesis") or e.get("note") or e.get("metric"),
                    "baseline": base, "arms": [{"name": n, "short": k if n != k else "-".join(n.split("-")[cut:]),
                                               "change": about if about and len(about.split()) <= 6 else arms[n].get("change") or (words(about) if about else None),
                                               "change_full": about or arms[n].get("change")} for n, k, about in named]})
    return out


def interval(shares: list[tuple[float, list[float]]]) -> tuple[float, float, float]:
    """A score share with its 95% interval: one seed's from its fights, several seeds' over the seeds (Student's t)."""
    if len(shares) == 1:
        return shares[0][0], shares[0][1][0], shares[0][1][1]
    n = len(shares)
    m = sum(v for v, _ in shares) / n
    h = T95.get(n - 1, 1.96) * math.sqrt(sum((v - m) ** 2 for v, _ in shares) / (n - 1) / n)
    return m, m - h, m + h


def verdict(v: float, lo: float, hi: float, seeds: int, bar: float) -> tuple[str, str | None]:
    """▲ ▼ or ?: clear of even, and over the track's bar where there is one seed (as an arm's verdict on a track)."""
    clear = lo > 0.5 or hi < 0.5
    if clear and (abs(v - 0.5) >= bar or seeds > 1):
        return ("up" if v > 0.5 else "down"), None
    return "unk", "the interval holds even" if not clear else "one seed and under the bar"


def scored(cj: dict, bar: float) -> dict:
    """rs_rl.compare's compare.json as each arm's cells: at equal clock (its final checkpoints against the baseline's)
    and at each mark (against the baseline's checkpoints at the same mark), each over the arm's seeds, with the behaviour
    measures of its equal-clock fights (the baseline's from its side of them) and the marks saved but not scored."""
    groups: dict = {}
    for m in cj.get("matches") or []:
        groups.setdefault((m["arm"], m["kind"], m.get("mark") or 0), []).append(m)
    arms: dict = {}
    base: list = []
    mean = lambda xs: round(sum(xs) / len(xs), 4) if xs else None  # noqa: E731
    for (arm, kind, mark), ms in sorted(groups.items()):
        v, lo, hi = interval([(m["share"], m["ci"]) for m in ms])
        g, why = verdict(v, lo, hi, len(ms), bar)
        cell = {"v": round(v, 4), "lo": round(lo, 4), "hi": round(hi, 4), "seeds": len(ms), "fights": sum(m["fights"] for m in ms), "verdict": g, "why": why,
                "range": [min(m["share"] for m in ms), max(m["share"] for m in ms)],
                "x": mean([m["x"] for m in ms]), "t": mean([m["t"] for m in ms if m.get("t") is not None]), "u": [m["u"] for m in ms],
                "vs": {"x": mean([m["vs"]["x"] for m in ms]), "t": mean([m["vs"]["t"] for m in ms if m["vs"].get("t") is not None]), "u": [m["vs"]["u"] for m in ms]}}
        a = arms.setdefault(arm, {"clock": None, "samples": [], "px": None, "saved": []})
        if kind == "clock":
            a["clock"] = cell
            a["px"] = {k: mean([m["proxies"]["a"][k] for m in ms if k in m["proxies"]["a"]]) for k in PX}
            base += [m["proxies"]["b"] for m in ms]
        else:
            a["samples"].append(dict(cell, mark=mark))
    saved: dict = {}
    for s in cj.get("saved") or []:
        saved.setdefault((s["arm"], s["mark"]), []).append(s)
    for (arm, mark), ss in sorted(saved.items()):
        a = arms.setdefault(arm, {"clock": None, "samples": [], "px": None, "saved": []})
        if not any(c["mark"] == mark for c in a["samples"]):
            a["saved"].append({"mark": mark, "x": mean([s["x"] for s in ss]), "t": mean([s["t"] for s in ss if s.get("t") is not None])})
    return {"done": len(cj.get("matches") or []), "planned": cj.get("planned"), "pairs": (cj.get("protocol") or {}).get("pairs"), "arms": arms,
            "base_px": {k: mean([p[k] for p in base if k in p]) for k in PX} if base else None}


class Board:
    def __init__(self, root: pathlib.Path, rl: pathlib.Path = RL, now: float | None = None, out: pathlib.Path | None = None):
        self.root, self.rl, self.now, self.out = root, rl, now or time.time(), out or root
        self.notes: list[str] = []
        # what was kept holds only while the code that made it does: this file and the league's scorers
        code = hashlib.sha256(b"".join(f.read_bytes() for f in (pathlib.Path(__file__), pathlib.Path(__file__).with_name("league.py")) if f.is_file())).hexdigest()[:12]
        try:
            self.cache = json.loads((self.out / "board.cache.json").read_text())
        except (OSError, ValueError):
            self.cache = {}
        if self.cache.get("code") != code:
            self.cache = {}
        self.fresh: dict = {"code": code}
        self.values: dict = {}  # a track's episode reader, and what its numbers hang on beside the folders (the cache's stamp)
        self.marks: dict = {}

    def cached(self, key: str, stamp, make):
        """[make]'s result for [key], made again only when [stamp] (the files' sizes and times) moved."""
        hit = self.cache.get(key)
        if hit and hit[0] == stamp:
            self.fresh[key] = hit
            return hit[1]
        self.fresh[key] = [stamp, make()]
        return self.fresh[key][1]

    def mock_norm(self, t: dict):
        """MOCK, until the league's normalised PvM scorer lands: an episode's kills an hour over its boss's reference
        rate, the reference here the champion's own mean rate on that boss (so the champion is 1.00 on each). The league's
        branch freezes the per-boss table as pvm.json's `reference` and scores by it; from then this returns None and the
        score is league_scorer's."""
        champ = CKPT.match(str((t.get("champion") or {}).get("ckpt") or ""))
        if t.get("scalar") != "pvm" or isinstance(t.get("reference"), dict) or not champ:
            return None
        d = self.root / f"league-{t['track']}-{champ.group(1)}-u{int(champ.group(2)):05d}"
        if not (d / "fights.jsonl").is_file():
            return None
        ref = self.cached("mock-norm:" + d.name, [sig(d / "fights.jsonl")], lambda: boss_rates(d))
        self.marks[t["track"]].append(ref)
        # a boss the reference never kills has no rate to stand over: its episodes carry no score (None) and stay out of the mean
        return lambda r: (f"{r.get('account', '')}/{r['boss']}/{r['row']}", r["kills"] * HOUR / max(r["ticks"], HOUR) / ref[r["boss"]] if ref[r["boss"]] else None)

    def value_of(self, t: dict):
        """A track's episode reader, (row) -> (pairing key, {score, and what else the track shows}); None without a scorer."""
        tid = t["track"]
        if tid not in self.values:
            self.marks[tid] = [sig(self.rl / "league" / f"{tid}.json")]
            score, more = self.mock_norm(t) or league_scorer(t), MORE.get(tid, lambda r: {})
            uncapped = None
            if t.get("scalar") == "pvm_norm" and score:  # the headline is capped (rs_rl.league.CAP); the uncapped rate beside it
                from rs_rl import league
                ref = {b: v["kills_h"] for b, v in t["reference"]["bosses"].items()}
                uncapped = lambda r: {"uncapped": league.pvm_norm(r, ref, None)[1]}  # noqa: E731

            def value(r: dict) -> tuple[str, dict]:
                k, v = score(r)
                return k, {"score": v, **more(r), **(uncapped(r) if uncapped else {})}
            self.values[tid] = value if score else None
        return self.values[tid]

    def tracks(self) -> list[dict]:
        out = []
        for f in sorted((self.rl / "league").glob("*.json")):
            try:
                t = json.loads(f.read_text())
            except ValueError:
                self.notes.append(f"{f.name}: unreadable track file")
                continue
            if "headline" not in t:
                continue
            if self.value_of(t):
                out.append(t)
            else:
                self.notes.append(f"{f.name}: no scorer for {t.get('scalar')} (rs_rl.league)")
        return sorted(out, key=lambda t: (t.get("order", 99), t["track"]))

    def runs(self) -> dict[str, dict]:
        out = {}
        for base, archived in ((self.root, False), (self.root / "archive", True)):
            if not base.is_dir():
                continue
            for d in sorted(base.iterdir()):
                m = d / "metrics.jsonl"
                if not d.is_dir() or not NAME.match(d.name) or not m.is_file() or d.name in out:
                    continue
                try:
                    stamp = [sig(m)] + [sig(d / f) for f in ("manifest.jsonl", "manifest.json") if (d / f).is_file()]
                    r = self.cached(("archive/" if archived else "") + "run:" + d.name, stamp, lambda d=d: read_run(d))
                except (OSError, ValueError, KeyError, TypeError, AttributeError, IndexError) as e:
                    self.notes.append(f"{d.name}: left out ({type(e).__name__})")
                    continue
                if r is None:
                    self.notes.append(f"{d.name}: no readable row")
                    continue
                out[d.name] = dict(r, archived=archived, mtime=int(m.stat().st_mtime),
                                   old=(d / "ladder.json").is_file() or (d / "reel").is_dir() or (d / "matches").is_dir())
                sk = d / "skills.json"
                if sk.is_file() and sk.stat().st_size < (4 << 20):
                    try:
                        out[d.name]["skills"] = self.cached("skills:" + d.name, [sig(sk)], lambda sk=sk: json.loads(sk.read_text()).get("skills"))
                    except (OSError, ValueError, AttributeError):
                        self.notes.append(f"{d.name}: unreadable skills.json")
        return out

    def points(self, tracks: list[dict], runs: dict) -> tuple[dict, int]:
        """Every league folder as a point of its run on its track, or as one being scored; and how many folders are evals."""
        pts: dict = {}
        n = 0
        for d in sorted(self.root.iterdir()):
            if not d.is_dir():
                continue
            for t in tracks:
                m = re.match(rf"^league-{re.escape(t['track'])}-(.+)-u(\d+)$", d.name)
                if not m:
                    continue
                n += 1
                run = m.group(1)[8:] if m.group(1).startswith("archive-") else m.group(1)
                try:
                    files = ("fights.jsonl", "elo.json", "eval.json", *(f"{c['key']}.json" for c in t.get("columns") or []))
                    stamp = [sig(d / f) for f in files if (d / f).is_file()] + self.marks[t["track"]]
                    p = self.cached("league:" + d.name, stamp, lambda d=d, t=t: league_folder(d, t, self.value_of(t)))
                except (OSError, ValueError, KeyError, TypeError) as e:
                    self.notes.append(f"{d.name}: left out ({type(e).__name__})")
                    continue
                pts.setdefault(t["track"], {}).setdefault(run, []).append(dict(p, u=int(m.group(2)), dir=d.name))
        return pts, n

    def build(self) -> dict:
        tracks, runs = self.tracks(), self.runs()
        pts, evals = self.points(tracks, runs)
        exps = {}
        if (self.rl / "experiments.jsonl").is_file():
            for e in lines(self.rl / "experiments.jsonl", 16 << 20):
                if isinstance(e, dict) and e.get("id"):
                    exps[str(e["id"])] = e
        # hand-written parents (rl/provenance.jsonl): a run started from a copied file has no run and update in its init
        hand = {str(e["run"]): (str(e["parent"][0]), int(e["parent"][1])) for e in lines(self.rl / "provenance.jsonl", 4 << 20)
                if isinstance(e, dict) and e.get("run") and e.get("parent")} if (self.rl / "provenance.jsonl").is_file() else {}

        def training(r: dict) -> bool:
            return self.now - r["mtime"] < max(300, 3 * ((r["last"] or 0) - (r["first"] or 0)) / max(1, r["updates"]))

        def own(run: str, u: int, col: int) -> float | None:
            """A run's own samples at an update (col 0: all, 1..: a task group), the nearest update at or under it."""
            marks = runs[run]["marks"]
            m = marks.get(str(u)) or marks.get(u)
            if m is None:
                ks = [int(k) for k in marks if int(k) <= u]
                m = marks.get(str(max(ks))) or marks.get(max(ks)) if ks else None
            return None if m is None else m[col] if m[col] is not None else (m[0] if col and not runs[run]["unified"] else None)

        def x_of(run: str, u: int, t: dict, depth: int = 0) -> float | None:
            """Samples on the track's axis: the run's own with its parents', or with those before it in the reference's lineage."""
            if run not in runs or depth > 12:
                return None
            col = GROUPS.index(t["group"]) + 1 if t.get("group") in GROUPS else 0
            x = own(run, u, col)
            if x is None:
                return None
            chain = [(a, int(b)) for a, b in t.get("lineage") or []]
            names = [a for a, _ in chain]
            if run in names:
                return x + sum(own(a, b, col) or 0 for a, b in chain[:names.index(run)] if a in runs)
            p = hand.get(run) or parent_of(runs[run]["args"])
            return x + (x_of(p[0], p[1], t, depth + 1) or 0) if p else x

        # arms: seeds of one run under one name, apart where their settings differ
        skip = {"seed", "init", "resume", "player", "out", "arm", "change", "baseline", "duel_urls", "boss_urls", "surv_urls", "urls"}
        arms: dict[str, dict] = {}
        for name in sorted(runs):
            r = runs[name]
            a = str(r["args"].get("arm") or seedless(name))
            key = json.dumps({k: v for k, v in r["args"].items() if k not in skip}, sort_keys=True, default=str)
            arm = arms.get(a)
            if arm and arm["key"] != key and not r["args"].get("arm"):
                a = name
                arm = arms.get(a)
            if not arm:
                arm = arms[a] = {"name": a, "key": key, "runs": []}
            arm["runs"].append(name)

        def change_of(arm: dict) -> tuple[str | None, str | None, str | None]:
            for n in arm["runs"] + [arm["name"]]:
                a = runs[n]["args"] if n in runs else {}
                if a.get("change"):
                    return words(a["change"]), str(a["change"]), a.get("baseline")
            for n in [arm["name"]] + arm["runs"]:
                e = exps.get(n)
                if e and e.get("change"):
                    base = re.match(r"[A-Za-z0-9._-]+", str(e.get("baseline") or ""))
                    return e.get("line") or words(e["change"]), str(e["change"]), base.group(0) if base else None
            return None, None, None

        out_tracks, ref_pts = [], {}
        for t in tracks:
            tid, hk = t["track"], t["headline"]["key"]
            cur = eval_id({k: str(v) for k, v in t["eval"]["env"].items()})
            chain, gk = [a for a, _ in t.get("lineage") or []], (t.get("guardrail") or {}).get("key")
            champ = CKPT.match(str((t.get("champion") or {}).get("ckpt") or ""))
            lin = []
            for run in chain:
                for p in sorted(pts.get(tid, {}).get(run, []), key=lambda p: p["u"]):
                    v = self.value(p, hk)
                    x = x_of(run, p["u"], t)
                    if p["whole"] and v and x is not None:
                        lin.append({"run": run, "u": p["u"], "x": x, "v": v, "g": (self.value(p, gk) or [None])[0], "eval": p["eval"]["id"], "champion": bool(champ and (run, p["u"]) == (champ.group(1), int(champ.group(2)))),
                                    "cols": self.cols(t, p)})
            lin.sort(key=lambda p: p["x"])
            ref_pts[tid] = lin
            out_tracks.append({"id": tid, "name": t.get("name", tid), "icon": t.get("icon"), "x": t.get("x", "samples"), "group": t.get("group"), "headline": t["headline"],
                               "columns": [{k: v for k, v in c.items() if k != "eval"} for c in t.get("columns") or []],
                               "secondary": t.get("secondary") or [], "guardrail": t.get("guardrail"), "reference": {"kind": t.get("reference_kind", "none"), "points": lin,
                                                                                       "champion": next((p for p in lin if p["champion"]), None)},
                               "eval": {"id": cur, "env": t["eval"]["env"]}, "about": t.get("about")})

        # each arm: its runs' points on every track, its place in the table
        out_arms = {}
        for a in arms.values():
            rs = [runs[n] for n in a["runs"]]
            short, full, base = change_of(a)
            lead = max(a["runs"], key=lambda n: runs[n]["own"])
            p = hand.get(lead) or parent_of(runs[lead]["args"])
            arm = {"name": a["name"], "runs": a["runs"], "seeds": len(a["runs"]), "change": short, "change_full": full, "baseline": base,
                   "from": f"{p[0]} u{p[1]}" if p else ("random init" if runs[lead]["unified"] and not runs[lead]["args"].get("init") else None),
                   "training": any(training(r) for r in rs), "archived": all(r["archived"] for r in rs), "old": any(r["old"] for r in rs) and not any(r["unified"] for r in rs),
                   "unified": any(r["unified"] for r in rs), "own": max(r["own"] for r in rs), "mtime": max(r["mtime"] for r in rs),
                   "hours": round(sum(r["active"] for r in rs) / 3600, 2), "tracks": [t["track"] for t in tracks if any((r["by"] or {}).get(t.get("group")) is not None for r in rs)],
                   "stage": runs[lead]["stage"], "lesson": runs[lead]["lesson"], "stages": len(runs[lead].get("lessons") or []) or None, "points": {}, "scoring": [],
                   "check": bool(CHECK.search(a["name"]))}
            for t in tracks:
                tid, hk = t["track"], t["headline"]["key"]
                seeds = []
                for n in a["runs"]:
                    line = []
                    for q in sorted(pts.get(tid, {}).get(n, []), key=lambda q: q["u"]):
                        if not q["whole"]:
                            if q["n"] and self.now - q["time"] < 6 * 3600:
                                arm["scoring"].append({"track": tid, "run": n, "u": q["u"], "n": q["n"], "of": q["of"]})
                            continue
                        x = x_of(n, q["u"], t)
                        if x is None or not self.value(q, hk):
                            continue
                        line.append({"u": q["u"], "x": x, "v": {k: self.value(q, k) for k in [hk] + [s["key"] for s in (t.get("secondary") or []) + (t.get("columns") or []) + [t.get("guardrail") or {"key": hk}]] if self.value(q, k)},
                                     "eval": q["eval"]["id"], "inferred": bool(q["eval"].get("inferred")), "time": q["time"], "dir": q["dir"]})
                    if line:
                        seeds.append({"run": n, "points": line})
                if seeds:
                    arm["points"][tid] = seeds
            out_arms[a["name"]] = arm

        # the verdict of an arm's latest score on a track: against its baseline's nearest mark in samples, else the reference's
        for arm in out_arms.values():
            arm["cells"] = {}
            for t in tracks:
                tid, hk, seeds = t["track"], t["headline"]["key"], arm["points"].get(t["track"])
                if not seeds:
                    continue
                lasts = [s["points"][-1] for s in seeds]
                vals = [q["v"][hk][0] for q in lasts]
                cell = {"v": sum(vals) / len(vals), "u": max(q["u"] for q in lasts), "seeds": len(lasts)}
                if len(lasts) > 1:
                    cell["range"] = [min(vals), max(vals)]
                top = max(lasts, key=lambda q: q["x"])
                mine = next(s["run"] for s in seeds if s["points"][-1] is top)
                base = out_arms.get(arm["baseline"] or "")
                cands = [(s["run"], q) for s in (base or {}).get("points", {}).get(tid, []) for q in s["points"] if q["eval"] == top["eval"]] if base and base is not arm else []
                ref = not cands
                if ref:
                    cands = [(q["run"], q) for q in ref_pts[tid] if q["eval"] == top["eval"] and (q["run"], q["u"]) != (mine, top["u"])]
                near = lambda c: abs(math.log(max(c[1]["x"], 1) / max(top["x"], 1)))  # noqa: E731
                cands = [c for c in cands if near(c) <= math.log(2)]  # equal samples: within a factor of two
                if cands and t.get("verdict"):
                    brun, bq = min(cands, key=near)
                    vk, bar = t["verdict"]["key"], t["verdict"].get("bar", 0)
                    da, db = self.root / f"league-{tid}-{brun}-u{bq['u']:05d}", self.root / top["dir"]
                    if not da.is_dir():
                        da = self.root / f"league-{tid}-archive-{brun}-u{bq['u']:05d}"
                    try:
                        eff = self.cached(f"effect:{da.name}:{db.name}:{vk}", [sig(da / "fights.jsonl"), sig(db / "fights.jsonl")] + self.marks[tid],
                                          lambda da=da, db=db, t=t, vk=vk: paired(episodes(da, self.value_of(t), vk), episodes(db, self.value_of(t), vk)))
                    except (OSError, ValueError, ZeroDivisionError, IndexError):
                        eff = None
                    if eff:
                        clear = eff[1] > 0 or eff[2] < 0
                        better = (eff[0] > 0) == (t["headline"].get("better", "higher") == "higher")
                        one = len(lasts) == 1
                        cell.update(verdict=("up" if better else "down") if clear and (abs(eff[0]) >= bar or not one) else "unk", effect=eff[:3], pairs=eff[3], key=vk, bar=bar,
                                    against={"run": brun, "u": bq["u"], "x": bq["x"], "reference": ref}, x=top["x"],
                                    why=None if clear and (abs(eff[0]) >= bar or not one) else "the interval holds zero" if not clear else "one seed and under the bar")
                arm["cells"][tid] = cell

        # each track's best arm and how it got there; standings
        standings = []
        for t, ot in zip(tracks, out_tracks):
            tid, hk, gk = t["track"], t["headline"]["key"], (t.get("guardrail") or {}).get("key")
            sign = 1 if t["headline"].get("better", "higher") == "higher" else -1
            g = lambda q: (q["v"].get(gk) or [None])[0]  # noqa: E731
            net = [(q["time"], sign * q["v"][hk][0], arm["name"], s["run"], q) for arm in out_arms.values() if arm["unified"] and not arm["archived"]
                   for s in arm["points"].get(tid, []) for q in s["points"] if q["eval"] == ot["eval"]["id"]]
            net.sort(key=lambda z: z[0])
            trend, top = [], None
            for z in net:
                top = z if top is None or z[1] > top[1] else top
                trend.append(round(sign * top[1], 4))
            ot["best"] = {"arm": top[2], "run": top[3], "u": top[4]["u"], "v": top[4]["v"][hk], "g": g(top[4])} if top else None
            ot["trend"] = trend[-40:]
            rows = [{"name": f"{p['run']} u{p['u']}", "run": p["run"], "kind": "champion", "v": p["v"], "g": p["g"], "cols": p["cols"]} for p in ref_pts[tid] if p["champion"]]
            if hk == "elo" and "POOL" in t["eval"]["env"]:  # the pool's own members, rated when it was frozen
                try:
                    pool = json.loads((self.root / t["eval"]["env"]["POOL"] / "pool.json").read_text())["entrants"]
                    rows += [{"name": {"baseline": "scripted baseline", "maxed": "scripted maxed main"}.get(k, k), "kind": "scripted" if "file" not in v else "specialist",
                              "v": [v["elo"], v["ci"][0], v["ci"][1]]} for k, v in pool.items()]
                except (OSError, ValueError, KeyError, TypeError):
                    pass
            best: dict = {}
            for z in net:
                if z[2] not in best or z[1] > best[z[2]][1]:
                    best[z[2]] = z
            champs = {(p["run"], p["u"]) for p in ref_pts[tid] if p["champion"]}  # a trained champion stands once, as the champion
            rows += [{"name": f"{z[3]} u{z[4]['u']}", "run": z[3], "kind": "network", "v": z[4]["v"][hk], "g": g(z[4]), "cols": self.cols(t, {"v": z[4]["v"]})} for z in sorted(best.values(), key=lambda z: -z[1])[:3]
                     if (z[3], z[4]["u"]) not in champs]
            others = {}
            for run, ps in pts.get(tid, {}).items():
                arm = next((a for a in out_arms.values() if run in a["runs"]), None)
                if run not in runs or (arm and arm["unified"] and not arm["archived"]):
                    continue
                for q in ps:
                    v = self.value(q, hk)
                    if q["whole"] and v and q["eval"]["id"] == ot["eval"]["id"] and not any(r.get("run") == run and r["kind"] == "champion" and r["name"].endswith(f"u{q['u']}") for r in rows):
                        if run not in others or sign * v[0] > sign * others[run]["v"][0]:
                            others[run] = {"name": f"{run} u{q['u']}", "run": run, "kind": "specialist", "v": v, "g": (self.value(q, gk) or [None])[0], "cols": self.cols(t, q)}
            rows += sorted(others.values(), key=lambda r: -sign * r["v"][0])[:max(0, ROWS - len(rows))]
            rows.sort(key=lambda r: -sign * r["v"][0])
            standings.append({"track": tid, "rows": rows})

        comps = self.comparisons(exps, out_arms, runs, tracks, training)
        # Standings: where a track's best-scoring network lost a comparison to arms the league has not scored, its row says so
        for t, s in zip(tracks, standings):
            top = next((r for r in s["rows"] if r["kind"] == "network"), None)
            arm = next((a for a in out_arms.values() if top and top["run"] in a["runs"]), None)
            for c in comps if arm else []:
                mine = next((x for x in c["arms"] if x["name"] == arm["name"]), None)
                if not mine:
                    continue
                if arm["name"] == c["baseline"]:
                    won = [x for x in c["arms"] if x["name"] != c["baseline"] and ((x.get("scored") or {}).get("clock") or {}).get("verdict") == "up"]
                else:
                    won = [x for x in c["arms"] if x["name"] == c["baseline"]] if ((mine.get("scored") or {}).get("clock") or {}).get("verdict") == "down" else []
                won = [x for x in won if not out_arms[x["name"]]["points"].get(t["track"])]
                if won:
                    top["lost"] = {"comparison": c["id"], "name": c["name"], "by": [x["short"] for x in won]}
                    break

        # the table: the runs training now, then the unified trainer's others, the latest first: those with a score or a
        # change line ahead of the smoke runs
        rest = sorted((a for a in out_arms.values() if a["unified"] and not a["archived"] and not a["training"] and not a["check"]), key=lambda a: (not (a["points"] or a["change"]), -a["mtime"]))
        live = sorted((a for a in out_arms.values() if a["training"] and a["unified"] and not a["check"]), key=lambda a: -a["own"])
        rows = [a["name"] for a in (live + rest)[:ROWS]]
        detail_of = {}
        for name, r in runs.items():
            if r["unified"] and "detail" in r:
                arm = next(a for a in out_arms.values() if name in a["runs"])
                detail_of[name] = dict(r["detail"], arm=arm["name"], own=r["own"], updates=r["updates"], training=training(r), starts=r["starts"], gaps=r["gaps"],
                                       hours=round(r["active"] / 3600, 2), steps_s=r["steps_s"], archived=r["archived"], old=r["old"], skills=r.get("skills"))
        folders = sum(1 for d in self.root.iterdir() if d.is_dir())
        return {"at": round(self.now), "tracks": out_tracks, "arms": out_arms, "rows": rows, "standings": standings, "runs": detail_of, "comparisons": comps, "skills": SKILLS,
                "counts": {"runs": len(runs), "arms": len(out_arms), "evals": evals, "folders": folders}, "notes": self.notes[:40]}

    def comparisons(self, exps: dict, out_arms: dict, runs: dict, tracks: list[dict], training) -> list[dict]:
        """The comparisons with their arms' runs, samples, rates and league scores, and what rs_rl.compare has played of
        them; the newest first."""
        have = {n: {"change": a["change"], "baseline": a["baseline"]} for n, a in out_arms.items() if not a["check"]}
        out = []
        for c in records(list(exps.values()), have):
            lead = runs[out_arms[c["baseline"]]["runs"][0]]
            group = next((g for g in GROUPS if (lead["by"] or {}).get(g) is not None), "duel")
            t = next((t for t in tracks if t.get("group") == group), None)
            args = lead["args"]
            task = {"duel": "duels", "boss": "bosses", "surv": "Jad"}[group] + (" in the kernel" if args.get("duel_kernel") and group == "duel" else "")
            box = c["box"] or args.get("train_seconds")
            c |= {"task": task, "box": box, "from": out_arms[c["baseline"]]["from"], "track": t and t["track"], "mtime": max(out_arms[x["name"]]["mtime"] for x in c["arms"])}
            for x in c["arms"]:
                a = out_arms[x["name"]]
                rs = [runs[n] for n in a["runs"]]
                rates = [r["own"] / r["clock"] for r in rs if r.get("clock")]
                lg = None
                if t and a["points"].get(t["track"]):
                    q = max((s["points"][-1] for s in a["points"][t["track"]]), key=lambda q: q["x"])
                    lg = {"v": q["v"][t["headline"]["key"]], "u": q["u"], "unit": t["headline"]["unit"]}
                x |= {"runs": a["runs"], "seeds": a["seeds"], "own": round(sum(r["own"] for r in rs) / len(rs)), "rate": round(sum(rates) / len(rates)) if rates else None,
                      "clock": round(sum(r["clock"] for r in rs if r.get("clock")) / max(1, len(rates)), 1) if rates else None, "training": any(training(r) for r in rs), "league": lg}
            cj = self.root / c["id"] / "compare.json"
            if cj.is_file() and cj.stat().st_size < (16 << 20):
                bar = ((t or {}).get("verdict") or {}).get("bar", 0)
                try:
                    s = self.cached("compare:" + c["id"], [sig(cj), bar], lambda cj=cj, bar=bar: scored(json.loads(cj.read_text()), bar))
                except (OSError, ValueError, KeyError, TypeError, IndexError, ZeroDivisionError) as e:
                    self.notes.append(f"{c['id']}/compare.json: left out ({type(e).__name__})")
                    s = None
                if s:
                    for x in c["arms"]:
                        x["scored"] = s["arms"].get(x["name"])
                    c["scored"] = {k: s[k] for k in ("done", "planned", "pairs", "base_px")}
            out.append(c)
        return sorted(out, key=lambda c: (str(c["date"] or ""), c["mtime"]), reverse=True)

    def cols(self, t: dict, p: dict) -> dict[str, list[float]]:
        """A point's scores on the track's columns (rs_rl.league column), those it has."""
        return {c["key"]: v for c in t.get("columns") or [] if (v := self.value(p, c["key"]))}

    @staticmethod
    def value(p: dict, key: str) -> list[float] | None:
        """A point's number by key: its Elo from elo.json, anything else from its episodes."""
        if key == "elo":
            return p.get("elo")
        return (p.get("v") or {}).get(key)

    def write(self) -> dict:
        b = self.build()
        for name, text in (("board.json", json.dumps(b, separators=(",", ":"), default=str)), ("board.cache.json", json.dumps(self.fresh, separators=(",", ":"), default=str))):
            tmp = self.out / (name + ".tmp")
            tmp.write_text(text)
            os.replace(tmp, self.out / name)
        return b


def main() -> None:
    if len(sys.argv) > 1 and sys.argv[1] == "eval":
        logging.basicConfig(level=logging.INFO, format="%(message)s")
        log.info("%s: eval %s", sys.argv[3], record_eval(sys.argv[2], pathlib.Path(sys.argv[3]))["id"])
        return
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default=str(pathlib.Path(os.environ.get("ACADEMY_REMOTE", pathlib.Path.home() / "osrs-academy")) / "rl-runs"))
    ap.add_argument("--every", type=float, default=0, help="write again every this many seconds (0: once)")
    ap.add_argument("--out", help="write board.json and its cache here, not in --root (another tree's summary beside the live one)")
    a = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    said = None
    while True:
        t0 = time.time()
        try:
            b = Board(pathlib.Path(a.root), out=pathlib.Path(a.out) if a.out else None).write()
            now = (len(b["arms"]), b["counts"]["evals"], len(b["notes"]))
            if now != said:  # a line when something was added, not one a pass: the log stays small
                said = now
                log.info("board.json: %d arms, %d evals, %d notes, %.1f s", *now, time.time() - t0)
        except (OSError, ValueError, KeyError, TypeError, IndexError, AttributeError, ZeroDivisionError) as e:  # a folder moved mid-pass, a file half written: the next pass tries again
            log.warning("no summary this pass: %s: %s", type(e).__name__, e)
        if not a.every:
            return
        time.sleep(a.every)


if __name__ == "__main__":
    main()
