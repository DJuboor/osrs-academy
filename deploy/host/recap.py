"""The daily summary's counts: `alerts: {recap_counts: true}` (off: the digest's own line alone).

monitor.py's digest keeps the most people seen, the highest one-minute tick mean and the restarts nobody asked for.
With this on, monitor.py calls track() at every check and keeps, from one summary to the next (the stretch the summary
names), in its own state file:

  - every start of a game server, each either planned (a stop by hand, an install, a restart on a timer) or not (Docker
    or the health check brought it back);
  - the checks at which the game was not answering, during a ship's silence or outside one;
  - the game's speed, as the ticks it completed against the ticks its clock allowed (the whole day, not one minute in
    five); the slowest tick seen; the lowest free memory and the highest load; the alerts sent;
  - a server the health check had to start again after it exited with an error (health.log's "starting it" line),
    which the check otherwise does not tell of: told and counted as an unplanned restart.

summary() is what the daily message shows (discord_embeds.py's recap_embed with `alerts.discord_embeds`). The summary
goes at monitor.py's own time (`recap_at` or `digest_hour`). An error here leaves the plain digest: the caller catches
everything. Python's own library only (the host's python3)."""

from __future__ import annotations

import json
import os
import re
import subprocess
import time
import urllib.request
from pathlib import Path

EXITED = re.compile(r"\S+ (\S+): the server exited with (\d+) and nothing restarted it; starting it")


def fresh(now: float) -> dict:
    return {"since": now, "checks": 0, "starts": 0, "auto": 0, "auto_server": 0, "down_planned": 0, "down_unplanned": 0,
            "alerts": 0, "worst": {}, "ticks": {}, "mem_low": None, "load_peak": 0.0}


def docker_started(names: list[str]) -> dict:
    """Each running container's start time as Docker writes it; a stopped or missing one is left out."""
    if not names:
        return {}
    env = {**os.environ, "PATH": os.environ.get("PATH", "") + ":/usr/local/bin:/snap/bin"}
    try:
        out = subprocess.run(["docker", "inspect", "-f", "{{.Name}}\t{{.State.Running}}\t{{.State.StartedAt}}", *names],
                             capture_output=True, text=True, timeout=30, env=env).stdout
    except (OSError, subprocess.TimeoutExpired):
        return {}
    seen = {}
    for line in out.splitlines():
        p = line.split("\t")
        if len(p) == 3 and p[1] == "true":
            seen[p[0].lstrip("/")] = p[2]
    return seen


def world_now(port: int) -> dict:
    """The world's /api/world; {} when it does not answer."""
    try:
        with urllib.request.urlopen(urllib.request.Request(f"http://127.0.0.1:{port}/api/world", headers={"User-Agent": "rs-monitor"}), timeout=8) as r:
            m = json.loads(r.read(1 << 20))
            return m if isinstance(m, dict) else {}
    except (OSError, ValueError):
        return {}


def exited_starts(data: Path, keep: dict) -> list[str]:
    """health.log's new "the server exited with N and nothing restarted it; starting it" lines since the last check."""
    log = data / "health.log"
    try:
        end = log.stat().st_size
    except OSError:
        return []
    start = keep.get("health_log", end)
    keep["health_log"] = end
    if start > end:
        start = 0  # the log was cut
    try:
        with log.open("rb") as f:
            f.seek(max(start, end - 65536))
            return [l for l in f.read(65536).decode(errors="replace").splitlines() if EXITED.search(l)]
    except OSError:
        return []


def machine_now() -> tuple[float | None, float, int]:
    """Memory available (percent; None off Linux), the five-minute load and the cores."""
    free = None
    try:
        mem = {l.split(":")[0]: int(l.split()[1]) for l in Path("/proc/meminfo").read_text().splitlines() if ":" in l}
        free = 100 * mem["MemAvailable"] / mem["MemTotal"]
    except (OSError, KeyError, ValueError, IndexError, ZeroDivisionError):
        pass
    try:
        load = os.getloadavg()[1]
    except OSError:
        load = 0.0
    return free, load, os.cpu_count() or 1


def track(cfg: dict, keep: dict, day: dict, rows: list, events: list, told: list, now: float, quiet: list,
          started: dict | None = None, worlds: dict | None = None, machine: tuple | None = None) -> None:
    """One check's part of the day. `started`, `worlds` and `machine` are read here unless given (the tests)."""
    data = Path(cfg["data_dir"]).expanduser()
    names = [w["name"] for w in cfg.get("worlds", [])]
    servers = {f"academy-{n}-server-1": n for n in names}
    day["checks"] += 1
    # the health check started a server that had exited with an error: told and counted
    late = exited_starts(data, keep)
    told += [f"restart    {l}" for l in late]
    day["auto"] += len(events) + len(late)
    day["auto_server"] += len(late) + sum(1 for e in events if "restarting the server" in e or any(e.startswith(s + " was restarted by Docker") for s in servers))
    day["alerts"] += sum(1 for line in told if re.match(r"(ALERT|WARN)\s", str(line).strip()))
    # every start of a game server: its container's start time changed since the last check
    started = docker_started(list(servers)) if started is None else started
    last = keep.setdefault("started", {})
    for s, at in started.items():
        if s in last and last[s] != at:
            day["starts"] += 1
        last[s] = at
    # the checks at which a game was not answering, in a planned restart's silence or outside one
    level = {r["key"]: r for r in rows}
    for n in names:
        r = level.get(f"world.{n}")
        if r and (r["level"] == "alert" or str(r["value"]).startswith("starting")):
            day["down_planned" if any(f"world.{n}".startswith(q) for q in quiet) else "down_unplanned"] += 1
    # the game's speed: the ticks completed between two checks against the time its clock gave them
    seen = keep.setdefault("ticks", {})
    for w in cfg.get("worlds", []):
        n = w["name"]
        m = world_now(w["port"]) if worlds is None else worlds.get(n, {})
        if "tick" not in m or not m.get("tickAt"):
            seen.pop(n, None)
            continue
        at = started.get(f"academy-{n}-server-1", "")
        was = seen.get(n)
        if was and was[2] == at and m["tick"] > was[0] and m["tickAt"] > was[1]:
            t = day["ticks"].setdefault(n, [0, 0, float(m.get("tickMs") or w.get("tick_ms") or 600)])
            t[0] += m["tick"] - was[0]
            t[1] += m["tickAt"] - was[1]
        seen[n] = [m["tick"], m["tickAt"], at]
        day["worst"][n] = max(day["worst"].get(n, 0), float(m.get("tickWorstMs", 0)))
    free, load, cores = machine_now() if machine is None else machine
    if free is not None:
        day["mem_low"] = free if day["mem_low"] is None else min(day["mem_low"], free)
    day["load_peak"] = max(day["load_peak"], load / cores)


def clock(t: float, now: float) -> str:
    """A moment in the server's local time: "Sun 2:17 AM" (the weekday only when it is not today's)."""
    a = time.localtime(t)
    s = time.strftime("%I:%M %p", a).lstrip("0")
    return s if a[:3] == time.localtime(now)[:3] else time.strftime("%a ", a) + s


def summary(cfg: dict, day: dict, now: float, minutes: int = 5) -> dict:
    """What the summary shows, as plain values (discord_embeds.recap_embed reads them)."""
    label = now - 43200 if time.localtime(now).tm_hour < 12 else now  # a summary before noon is of the day that just ended
    speed = {n: min(100.0, 100.0 * t[0] * t[2] / t[1]) for n, t in day["ticks"].items() if t[1] > 0}
    backups = []
    data = Path(cfg["data_dir"]).expanduser()
    for w in cfg.get("worlds", []):
        try:
            s = dict(l.split("=", 1) for l in (data / "backups" / w["name"] / "status").read_text().splitlines() if "=" in l)
            backups.append({"at": clock(int(s["at"]), now), "bytes": int(s.get("bytes", 0)), "ok": s.get("ok") == "1"})
        except (OSError, KeyError, ValueError):
            pass
    planned = max(0, day["starts"] - day["auto_server"])
    return {
        "day": time.strftime("%A, %B ", time.localtime(label)) + str(time.localtime(label).tm_mday),
        "since": clock(day["since"], now), "until": clock(now, now), "hours": round((now - day["since"]) / 3600, 1),
        "planned": planned, "unplanned": day["auto"],
        "down_planned": day["down_planned"] * minutes, "down_unplanned": day["down_unplanned"] * minutes,
        "speed": round(min(speed.values()), 2) if speed else None,
        "worst": round(max(day["worst"].values())) if day["worst"] else None,
        "mem_low": None if day["mem_low"] is None else round(day["mem_low"]), "load_peak": round(100 * day["load_peak"]),
        "alerts": day["alerts"], "backups": backups,
    }


def check(cfg: dict, state: dict, rows: list, events: list, told: list, quiet: list, now: float | None = None, **given) -> dict:
    """monitor.py's call, once a check, before its daily summary: this check's part of the counts, and the summary so far."""
    now = time.time() if now is None else now
    keep = state.setdefault("recap_seen", {})
    day = state.setdefault("recap", fresh(now))
    for k, v in fresh(now).items():
        day.setdefault(k, v)
    track(cfg, keep, day, rows, events, told, now, quiet, **given)
    return summary(cfg, day, now)


def sent(state: dict, now: float | None = None) -> None:
    """The daily summary went out: the counts start again."""
    state["recap"] = fresh(time.time() if now is None else now)
