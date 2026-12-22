#!/usr/bin/env python3
"""The host's check: `monitor.py <monitor.json | -> [check|table|digest|test|silence <check> [hours]|unsilence <check>]`.

On a machine that runs worlds, every five minutes from cron (installed by stack.sh, which writes
<data_dir>/monitor.json from `config.py monitor`); `just status` runs `table` from a checkout, the config in
MONITOR_CONFIG (base64) when the path is `-`. Python's own library only: it runs on the host's python3.

Checked (deploy/README.md, Monitoring, has the thresholds): each world's /api/world (answering, the tick's age and
that it advances, its mean against the tick's length, the game queue, people and bots online); every container the
config expects, and one Docker restarted by itself; a restart by health.sh (health.log); disk and inodes on / and the
data directory; memory, swap and load; each world's nightly backup and the nightly prune (ran within 26 hours,
succeeded, uploaded when `backup_s3` is set); the TLS certificates' days left; the wiki and the website.

A check's level (ok, warn, alert) is kept in <data_dir>/monitor/state.json: a message goes out when a level changes
and when it is ok again, never every five minutes; a noisy check must hold its new level for two runs first. Once a
day (`digest_hour`, UTC; or `recap_at`, "HH:MM" in the host's own time, which does not move with summer time) one line sums
the day. Channels, each optional: a Discord webhook, an SNS topic (the AWS CLI
with the instance's role) and email through config.yaml's `mail:`. A message no channel took is sent again next run.
With `alerts: {discord_embeds: true}` a Discord webhook gets each message as an embed in plain words (discord_embeds.py);
with `recap_counts: true` the daily summary also counts restarts, time offline, speed and alerts since the last one (recap.py).

Each run, and each silence, also writes the website's status file (<data_dir>/web/status/status.json, web/serve.py's
--status): until when a ship restarts the worlds (the `world.` checks' silence, which `just ship` sets and lifts) and the
worlds down outside one, each since when.
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import re
import smtplib
import socket
import ssl
import subprocess
import sys
import time
import urllib.request
from email.message import EmailMessage
from pathlib import Path

try:  # beside this file: the embeds and the summary's counts (`alerts: {discord_embeds, recap_counts}`); run from stdin
    # (`just status test`, `table`) they are not there, and the plain messages go
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import discord_embeds
    import recap
except Exception:
    discord_embeds = recap = None

DEFAULTS = {
    "disk_warn": 80, "disk_alert": 90,      # percent used, of space and of inodes
    "mem_warn": 15, "mem_alert": 7,         # percent of memory still available
    "swapout_warn_mb": 100,                 # MB written out to swap in five minutes, two runs in a row (how full is not judged)
    "swap_stall_warn": 1,                   # and only while programs wait for memory this percent of those five minutes
    "load_warn": 1.5, "load_alert": 3.0,    # the five-minute load for each core
    "tick_warn": 0.5, "tick_alert": 1.0,    # a tick's mean work as a share of the tick's length
    "queue_warn_ms": 5000,                  # the oldest call waiting for the game thread
    "tick_age_s": 30,                       # the last completed tick (health.sh's limit)
    "cert_warn": 14, "cert_alert": 7,       # days a certificate has left (Caddy renews with 30 left)
    "job_hours": 26,                        # the nightly backup and prune
    "boot_s": 300,                          # a world this young may still be starting
    "digest_hour": 14,                      # UTC; -1: no digest
    "recap_at": "",                         # "HH:MM", the host's local time: the digest then, in place of digest_hour
    "discord_embeds": False,                # a Discord webhook's messages as embeds in plain words (discord_embeds.py)
    "recap_counts": False,                  # the daily summary also counts restarts, time offline, speed, alerts (recap.py)
}
RANK = {"ok": 0, "warn": 1, "alert": 2}
try:
    PAGE = os.sysconf("SC_PAGE_SIZE")  # /proc/vmstat counts pages
except (AttributeError, OSError, ValueError):
    PAGE = 4096
PRESSURE = Path("/proc/pressure/memory")
Row = dict  # key, level, value, and `hold`: the runs a new level must last before it is told


def digest_day(t: dict, state: dict, now: float) -> str:
    """The day the digest is due for, when it is due and not yet sent: at `recap_at` (the host's local time) where it is
    set, else at `digest_hour` UTC; "" when not due."""
    at = str(t.get("recap_at") or "").split(":")
    if len(at) == 2 and all(x.isdigit() for x in at):
        lt = time.localtime(now)
        day = time.strftime("%Y-%m-%d", lt)
        return day if (lt.tm_hour, lt.tm_min) >= (int(at[0]), int(at[1])) and state.get("digest") != day else ""
    day = time.strftime("%Y-%m-%d", time.gmtime(now))
    return day if 0 <= t["digest_hour"] <= time.gmtime(now).tm_hour and state.get("digest") != day else ""


def row(key: str, level: str, value: str, hold: int = 1) -> Row:
    return {"key": key, "level": level, "value": value, "hold": hold}


def grade(v: float, warn: float, alert: float | None = None) -> str:
    """ok, warn or alert for a value that is worse when larger."""
    return "alert" if alert is not None and v >= alert else "warn" if v >= warn else "ok"


def run(*cmd: str, timeout: int = 30) -> tuple[int, str]:
    env = {**os.environ, "PATH": os.environ.get("PATH", "") + ":/usr/local/bin:/snap/bin"}
    try:
        p = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, env=env)
        return p.returncode, (p.stdout + p.stderr).strip()
    except (OSError, subprocess.TimeoutExpired) as e:
        return 1, str(e)


def fetch(url: str, timeout: int = 8) -> tuple[int, bytes]:
    """An HTTP GET's status and body; status 0 when nothing answered."""
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "rs-monitor"}), timeout=timeout) as r:
            return r.status, r.read(1 << 20)
    except urllib.error.HTTPError as e:
        return e.code, b""
    except (OSError, ValueError):
        return 0, b""


def age(seconds: float) -> str:
    return f"{seconds / 60:.0f} min" if seconds < 5400 else f"{seconds / 3600:.0f} h" if seconds < 172800 else f"{seconds / 86400:.0f} d"


def size(n: float) -> str:
    return f"{n / 1e6:.0f} MB" if n < 1e9 else f"{n / 1e9:.1f} GB"


def containers(cfg: dict, state: dict, events: list) -> tuple[list[Row], dict]:
    """A row for every container the config expects, and each one's start time (epoch seconds)."""
    names = cfg.get("containers", [])
    rc, out = run("docker", "inspect", "-f", "{{.Name}}\t{{.State.Status}}\t{{.RestartCount}}\t{{.State.StartedAt}}\t{{.State.OOMKilled}}"
                                             "\t{{if .State.Health}}{{.State.Health.Status}}{{end}}", *names) if names else (0, "")
    # the last line's empty health is stripped with its tab: pad it back
    seen = {l.split("\t")[0].lstrip("/"): (l.split("\t") + [""])[:6] for l in out.splitlines() if l.count("\t") >= 4}
    rows, started, counts = [], {}, state.setdefault("restarts", {})
    for n in names:
        short = n.removeprefix("academy-").removesuffix("-1")
        if n not in seen:
            rows.append(row(f"up.{short}", "alert", "no such container"))
            continue
        _, status, restarts, at, oom, health = seen[n]
        try:
            started[n] = time.mktime(time.strptime(at[:19], "%Y-%m-%dT%H:%M:%S")) - time.timezone
        except ValueError:
            started[n] = 0
        if int(restarts) > counts.get(n, int(restarts)):
            events.append(f"{n} was restarted by Docker ({'out of memory' if oom == 'true' else 'its process exited'}; restart {restarts})")
        counts[n] = int(restarts)
        level = "alert" if status != "running" else "warn" if health == "unhealthy" else "ok"
        rows.append(row(f"up.{short}", level, status + (f", {health}" if health else "") + f", up {age(max(0, time.time() - started[n]))}"))
    return rows, started


def world(w: dict, t: dict, started: float, state: dict, day: dict) -> list[Row]:
    """A world's /api/world: answering and ticking; the tick's mean and the game queue."""
    name, now = w["name"], time.time()
    status, body = fetch(f"http://127.0.0.1:{w['port']}/api/world")
    try:
        m = json.loads(body) if status == 200 else {}
    except ValueError:
        m = {}
    ticks = state.setdefault("ticks", {})
    if "tick" not in m:
        ticks.pop(name, None)
        if now - started < t["boot_s"]:
            return [row(f"world.{name}", "ok", f"starting (up {age(now - started)})")]
        return [row(f"world.{name}", "alert", f"/api/world {'silent' if not status else f'answers {status}'}")]
    last, ticks[name] = ticks.get(name), [m["tick"], started]
    people, bots = int(m.get("people", 0)), int(m.get("bots", 0))
    day["people"][name] = max(day["people"].get(name, 0), people)
    day["tick"][name] = max(day["tick"].get(name, 0), float(m.get("tickMeanMs", 0)))
    if m.get("tickAgeMs", 0) > t["tick_age_s"] * 1000:
        live = row(f"world.{name}", "alert", f"last tick {m['tickAgeMs'] / 1000:.0f} s ago")
    elif last == [m["tick"], started]:
        live = row(f"world.{name}", "alert", f"tick {m['tick']} has not advanced since the last check")
    else:
        live = row(f"world.{name}", "ok", f"{people} people, {bots} bots; tick age {m.get('tickAgeMs', 0)} ms")
    length = float(m.get("tickMs") or w["tick_ms"])
    mean, oldest = float(m.get("tickMeanMs", 0)), float(m.get("gameQueueOldestMs", 0))
    level = max(grade(mean / length, t["tick_warn"], t["tick_alert"]), grade(oldest, t["queue_warn_ms"]), key=RANK.get)
    return [live, row(f"tick.{name}", level, f"mean {mean:.0f} of {length:.0f} ms, worst {m.get('tickWorstMs', 0)}, lag {m.get('tickLagTicks', 0)}; "
                                              f"queue {m.get('gameQueue', 0)} (oldest {oldest:.0f} ms)", hold=2)]


def swapped_out() -> int | None:
    """The pages written out to swap since boot (/proc/vmstat pswpout); None off Linux."""
    try:
        return next(int(l.split()[1]) for l in Path("/proc/vmstat").read_text().splitlines() if l.startswith("pswpout "))
    except (OSError, StopIteration, ValueError, IndexError):
        return None


def stalled() -> float | None:
    """The percent of the last five minutes in which a program waited for memory (/proc/pressure/memory, some avg300);
    None where the kernel does not tell."""
    try:
        m = re.search(r"^some .*avg300=([\d.]+)", PRESSURE.read_text(), re.M)
        return float(m[1]) if m else None
    except OSError:
        return None


def swapping(mem: dict, pages: int | None, t: dict, state: dict, now: float | None = None, stall: float | None = None) -> Row:
    """Swap, judged by what is written out to it, never by how full it is: Linux parks idle pages in swap and leaves them
    there until they are needed, so a full swap on a machine with memory to spare says nothing. Pages pushed out run after
    run while programs wait for memory (`stall`) do: the kernel is short of it. Without the wait it is a big build whose
    file cache pushes idle pages out, which costs nobody anything; where the kernel does not tell the wait, the pages alone
    are judged. The MB written out since the last run, as five minutes' worth; a warning holds for two runs. The first
    run, a reboot (the count starts again) and a long gap only show how full it is."""
    now = time.time() if now is None else now
    used = 100 * (mem["SwapTotal"] - mem["SwapFree"]) / mem["SwapTotal"]
    full = f"{used:.0f}% of {size(mem['SwapTotal'] * 1024)} in use"
    if pages is None:
        return row("swap", "ok", full)
    last, state["swapout"] = state.get("swapout"), [pages, now]
    if not last or pages < last[0] or not 60 <= now - last[1] <= 1800:
        return row("swap", "ok", full)
    out = (pages - last[0]) * PAGE * 300 / (now - last[1])
    level = "ok" if stall is not None and stall < t["swap_stall_warn"] else grade(out / 1e6, t["swapout_warn_mb"])
    return row("swap", level, f"{full}; {size(out)} written out in 5 min", hold=2)


def machine(data: Path, t: dict, state: dict) -> list[Row]:
    """Disk and inodes on / and the data directory; memory, swap and load."""
    rows, seen = [], set()
    for label, path in (("/", Path("/")), ("data", data)):
        try:
            s = os.statvfs(path)
        except OSError:
            continue
        if os.stat(path).st_dev in seen:
            continue
        seen.add(os.stat(path).st_dev)
        used = 100 * (s.f_blocks - s.f_bfree) / max(1, s.f_blocks - s.f_bfree + s.f_bavail)
        inodes = 100 * (s.f_files - s.f_ffree) / s.f_files if s.f_files else 0
        rows.append(row(f"disk.{label}", grade(max(used, inodes), t["disk_warn"], t["disk_alert"]),
                        f"{used:.0f}% used, {size(s.f_bavail * s.f_frsize)} free; inodes {inodes:.0f}%"))
    try:
        mem = {l.split(":")[0]: int(l.split()[1]) for l in Path("/proc/meminfo").read_text().splitlines() if ":" in l}
        free = 100 * mem["MemAvailable"] / mem["MemTotal"]
        rows.append(row("memory", "alert" if free < t["mem_alert"] else "warn" if free < t["mem_warn"] else "ok",
                        f"{free:.0f}% available of {size(mem['MemTotal'] * 1024)}", hold=2))
        if mem.get("SwapTotal"):
            rows.append(swapping(mem, swapped_out(), t, state, stall=stalled()))
    except (OSError, KeyError, ValueError):
        pass  # not Linux: a checkout's own machine
    load, cores = os.getloadavg(), os.cpu_count() or 1
    rows.append(row("load", grade(load[1] / cores, t["load_warn"], t["load_alert"]),
                    f"{load[0]:.1f} {load[1]:.1f} {load[2]:.1f} on {cores} cores", hold=2))
    return rows


def kv(path: Path) -> dict:
    """A status file's `key=value` lines (backup.sh's and prune.sh's); empty when there is none."""
    try:
        return dict(l.split("=", 1) for l in path.read_text().splitlines() if "=" in l)
    except OSError:
        return {}


def jobs(cfg: dict, data: Path, t: dict, first: float) -> list[Row]:
    """Each world's nightly backup and the host's nightly prune: ran within `job_hours`, and succeeded."""
    rows, now, limit = [], time.time(), t["job_hours"] * 3600
    young = now - first < limit  # the monitor is newer than a night: a job that has not run yet is no failure
    for w in cfg["worlds"]:
        d, key = data / "backups" / w["name"], f"backup.{w['name']}"
        s = kv(d / "status")
        if not s:  # an archive of a backup.sh older than the status file
            newest = max(d.glob("*.tar.gz"), key=lambda p: p.stat().st_mtime, default=None) if d.is_dir() else None
            if newest:
                s = {"at": str(int(newest.stat().st_mtime)), "ok": "1", "bytes": str(newest.stat().st_size)}
        if not s:
            rows.append(row(key, "ok" if young else "alert", "no backup yet"))
            continue
        old = now - int(s["at"])
        where = {"uploaded": ", in S3", "failed": ", NOT in S3"}.get(s.get("s3", ""), ", on this disk only")
        why = ("failed: " + s.get("note", "see backup.log") if s.get("ok") != "1" else "the upload to S3 failed: see backup.log" if s.get("s3") == "failed"
               else "not uploaded, though backup_s3 is set (just up)" if cfg.get("backup_s3") and s.get("s3") == "none"
               else f"none for {age(old)}" if old > limit else "")
        rows.append(row(key, "alert" if why else "ok", why or f"{age(old)} ago, {size(int(s.get('bytes', 0)))}{where}"))
    p = kv(data / "prune.status")
    if not p:
        rows.append(row("prune", "ok" if young else "warn", "no prune yet"))
    else:
        old = now - int(p["at"])
        why = f"failed (exit {p.get('exit')}): see prune.log" if p.get("exit") != "0" else f"none for {age(old)}" if old > limit else ""
        rows.append(row("prune", "alert" if why else "ok", why or f"{age(old)} ago"))
    return rows


def certificates(names: list[str], t: dict) -> list[Row]:
    """The days left on the certificate the TLS proxy on this machine serves for each name, checked against the system's roots."""
    if not names:
        return []
    ctx, least, bad = ssl.create_default_context(), None, []
    for n in names:
        try:
            with socket.create_connection(("127.0.0.1", 443), timeout=8) as s, ctx.wrap_socket(s, server_hostname=n) as tls:
                days = (ssl.cert_time_to_seconds(tls.getpeercert()["notAfter"]) - time.time()) / 86400
        except (OSError, ssl.SSLError, KeyError, ValueError) as e:
            bad.append(f"{n}: {str(e)[:80]}")
            continue
        least = days if least is None else min(least, days)
        if days < t["cert_warn"]:
            bad.append(f"{n}: {days:.0f} days left")
    level = "alert" if least is None or least < t["cert_alert"] or any("days left" not in b for b in bad) else "warn" if bad else "ok"
    return [row("tls", level, "; ".join(bad) if bad else f"{least:.0f} days left at least, {len(names)} names", hold=2)]


def health_restarts(data: Path, state: dict, events: list) -> None:
    """health.sh's restarts since the last run: the new lines of health.log (never the whole file)."""
    log = data / "health.log"
    try:
        end = log.stat().st_size
    except OSError:
        return
    start = state.get("health_log", end)
    state["health_log"] = end
    if start > end:
        start = 0  # the log was cut
    with log.open("rb") as f:
        f.seek(max(start, end - 65536))
        events += [l for l in f.read(65536).decode(errors="replace").splitlines() if "restarting the server" in l]


def collect(cfg: dict, state: dict) -> tuple[list[Row], list[str]]:
    """Every check's row, and what happened since the last run (restarts)."""
    t = {**DEFAULTS, **cfg.get("thresholds", {})}
    data, events = Path(cfg["data_dir"]).expanduser(), []
    today = time.strftime("%Y-%m-%d", time.gmtime())
    day = state.setdefault("day", {"people": {}, "tick": {}, "restarts": 0})
    state.setdefault("first", time.time())
    ups, started = containers(cfg, state, events)
    rows = []
    for w in cfg["worlds"]:
        rows += world(w, t, started.get(f"academy-{w['name']}-server-1", 0), state, day)
    rows += ups
    for name, port in cfg.get("http", {}).items():
        status, _ = fetch(f"http://127.0.0.1:{port}/")
        rows.append(row(f"http.{name}", "ok" if 200 <= status < 500 else "alert", f"answers {status}" if status else "silent", hold=2))
    rows += certificates(cfg.get("tls", []), t) + machine(data, t, state) + jobs(cfg, data, t, state["first"])
    health_restarts(data, state, events)
    day["restarts"] += len(events)
    state["today"] = today
    return rows, events


def silenced(data: Path) -> dict:
    """The checks told to keep quiet (<data_dir>/monitor/silence: `<check or its prefix> <until, epoch>`), those still in force."""
    try:
        pairs = [l.split() for l in (data / "monitor/silence").read_text().splitlines()]
    except OSError:
        return {}
    return {p[0]: float(p[1]) for p in pairs if len(p) == 2 and float(p[1]) > time.time()}


def publish(cfg: dict, data: Path, state: dict, quiet: dict, incidents: bool = True) -> None:
    """The website's status file: `updating` (epoch seconds; 0 none), the `world.` silence a ship holds while it restarts
    the worlds, and `incidents`, each world whose check is at alert (down, or its tick stalled) and not silenced, as
    {world (its id), since, text}. Written whole and swapped in, so the website never reads half of it."""
    ids = {w["name"]: w["id"] for w in cfg["worlds"]}
    down = [{"world": ids[k[6:]], "since": int(v["since"]), "text": "not answering"} for k, v in state.get("levels", {}).items()
            if incidents and k[6:] in ids and k.startswith("world.") and v["level"] == "alert" and not any(k.startswith(q) for q in quiet)]
    path = data / "web/status/status.json"
    try:
        path.parent.mkdir(parents=True, exist_ok=True)
        tmp = path.with_suffix(".tmp")
        tmp.write_text(json.dumps({"at": int(time.time()), "updating": int(quiet.get("world.", 0)), "incidents": down}))
        tmp.replace(path)
    except OSError:
        pass  # a host without the website: nothing reads it


def changes(rows: list[Row], state: dict, quiet: dict) -> list[str]:
    """What to tell: each check whose level changed (and held for its `hold` runs), once."""
    levels, out, now = state.setdefault("levels", {}), [], time.time()
    for r in rows:
        s = levels.setdefault(r["key"], {"level": "ok", "since": now, "runs": 0})
        if r["level"] == s["level"]:
            s["runs"] = 0
            continue
        s["runs"] += 1
        if s["runs"] < r["hold"]:
            continue
        was, since = s["level"], s["since"]
        s.update(level=r["level"], since=now, runs=0)
        if any(r["key"].startswith(k) for k in quiet):
            continue
        if r["level"] == "ok":
            out.append(f"recovered  {r['key']}: {r['value']} (was {was} for {age(now - since)})")
        else:
            out.append(f"{r['level'].upper():<5}      {r['key']}: {r['value']}")
    for k in [k for k in levels if k not in {r["key"] for r in rows}]:
        del levels[k]  # a world or service that left the config
    return out


def secret(data: Path, key: str) -> str:
    try:
        return next((l.split("=", 1)[1].strip() for l in (data / "secrets.env").read_text().splitlines() if l.startswith(key + "=")), "")
    except OSError:
        return ""


def send(cfg: dict, subject: str, text: str) -> bool:
    """The message to every channel the config names; whether any took it (or none is named)."""
    a, data = cfg.get("alerts", {}), Path(cfg["data_dir"]).expanduser()
    tried, took = 0, 0
    hook = a.get("discord_webhook") or secret(data, "ALERT_DISCORD_WEBHOOK")
    if hook:
        tried += 1
        body = json.dumps({"content": f"**{subject}**\n{text}"[:1900]}).encode()
        if discord_embeds and cfg.get("thresholds", {}).get("discord_embeds"):
            body = discord_embeds.message(hook, cfg, subject, text, body)
        try:  # Discord refuses urllib's own User-Agent
            urllib.request.urlopen(urllib.request.Request(hook, body, {"Content-Type": "application/json", "User-Agent": "rs-monitor"}), timeout=10)
            took += 1
        except (OSError, ValueError) as e:
            print(f"monitor: the webhook did not take it: {e}")
    if a.get("sns_topic"):
        tried += 1
        rc, out = run("aws", "sns", "publish", "--region", a["sns_topic"].split(":")[3], "--topic-arn", a["sns_topic"],
                      "--subject", subject[:99], "--message", text)
        took += rc == 0
        if rc:
            print(f"monitor: SNS did not take it: {out[-200:]}")
    m, to = cfg.get("mail") or {}, a.get("email")
    smtp = m.get("host") or m.get("smtp_host")
    if to and smtp:
        tried += 1
        msg = EmailMessage()
        user = m.get("user") or m.get("username") or ""
        msg["Subject"], msg["From"], msg["To"] = subject, m.get("from") or m.get("sender") or user, ", ".join([to] if isinstance(to, str) else to)
        msg.set_content(text)
        try:
            port = int(m.get("port", 587))
            with (smtplib.SMTP_SSL(smtp, port, timeout=15) if port == 465 else smtplib.SMTP(smtp, port, timeout=15)) as s:
                if port != 465 and m.get("starttls", True):
                    s.starttls()
                password = m.get("password") or secret(data, "MAIL_PASSWORD") or secret(data, "SMTP_PASSWORD")
                if user and password:
                    s.login(user, password)
                s.send_message(msg)
            took += 1
        except (OSError, smtplib.SMTPException) as e:
            print(f"monitor: mail did not take it: {e}")
    return took > 0 or tried == 0


def digest(cfg: dict, rows: list[Row], state: dict) -> str:
    """The day in one line: people's peak, the worst tick mean, disk, backups, restarts, what is open."""
    day, titles = state["day"], {w["name"]: w["title"] for w in cfg["worlds"]}
    people = ", ".join(f"{titles.get(n, n)} {v}" for n, v in day["people"].items())
    ticks = ", ".join(f"{titles.get(n, n)} {v:.0f} ms" for n, v in day["tick"].items())
    disk = ", ".join(f"{r['key'][5:]} {r['value'].split(',')[0]}" for r in rows if r["key"].startswith("disk."))
    backups = [r for r in rows if r["key"].startswith("backup.")]
    good = sum(r["level"] == "ok" for r in backups)
    s3 = " in S3" if backups and all("in S3" in r["value"] and "NOT" not in r["value"] for r in backups) else ""
    bad = [f"{r['key']} ({r['level']})" for r in rows if r["level"] != "ok"]
    return (f"people peak {people or 'none'}; worst tick mean {ticks or 'none'}; disk {disk}; backups {good}/{len(backups)} ok{s3}; "
            f"restarts {day['restarts']}; open: {', '.join(bad) or 'nothing'}")


def table(rows: list[Row], state: dict, quiet: dict) -> str:
    now, out = time.time(), [f"{'CHECK':<26}{'LEVEL':<7}VALUE"]
    for r in rows:
        s = state.get("levels", {}).get(r["key"], {})
        note = f"  [{age(now - s['since'])}]" if r["level"] != "ok" and s.get("level") == r["level"] else ""
        note += "  [silenced]" if any(r["key"].startswith(k) for k in quiet) else ""
        out.append(f"{r['key']:<26}{r['level']:<7}{r['value']}{note}")
    return "\n".join(out)


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("config", help="monitor.json, or - for MONITOR_CONFIG (base64)")
    ap.add_argument("mode", nargs="?", default="check", choices=["check", "table", "digest", "test", "silence", "unsilence"])
    ap.add_argument("args", nargs="*")
    ap.add_argument("--state", help="the state file (default <data_dir>/monitor/state.json)")
    ap.add_argument("--dry", action="store_true", help="print what would be sent; send nothing")
    o = ap.parse_args()
    cfg = json.loads(base64.b64decode(os.environ["MONITOR_CONFIG"]) if o.config == "-" else Path(o.config).read_text())
    data = Path(cfg["data_dir"]).expanduser()
    path = Path(o.state) if o.state else data / "monitor/state.json"
    stamp = time.strftime("%Y-%m-%dT%H:%MZ", time.gmtime())
    if o.mode in ("silence", "unsilence"):
        if not o.args:
            ap.error(f"{o.mode} <check, or the start of its name> [hours]")
        keep = {k: v for k, v in silenced(data).items() if k != o.args[0]}
        if o.mode == "silence":
            keep[o.args[0]] = time.time() + 3600 * float(o.args[1] if len(o.args) > 1 else 24)
        (data / "monitor").mkdir(parents=True, exist_ok=True)
        (data / "monitor/silence").write_text("".join(f"{k} {v:.0f}\n" for k, v in keep.items()))
        print("\n".join(f"silenced: {k} until {time.strftime('%Y-%m-%d %H:%MZ', time.gmtime(v))}" for k, v in keep.items()) or "nothing is silenced")
        # the website hears of a ship at once; a ship's end lists no incident until the next run has looked again (the
        # levels a run took mid-restart are the ship's)
        try:
            levels = json.loads(path.read_text())
        except (OSError, ValueError):
            levels = {}
        publish(cfg, data, levels, keep, incidents=o.mode == "silence")
        return 0
    if o.mode == "test":
        ok = send(cfg, f"{cfg['name']}: a test", f"A test from {socket.gethostname()}: the alerts of {cfg['name']} reach you.")
        print("sent" if ok else "no channel took it")
        return 0 if ok else 1
    try:
        state = json.loads(path.read_text())
    except (OSError, ValueError):
        state = {}
    rows, events = collect(cfg, state)
    quiet = silenced(data)
    if o.mode == "table":  # read-only: the levels as the last cron run left them
        print(table(rows, state, quiet))
        return 0
    told = changes(rows, state, quiet) + [f"restart    {e}" for e in events]
    if recap and cfg.get("thresholds", {}).get("recap_counts"):
        try:  # this check's part of the summary's counts (it may add a restart health.log told of to `told`)
            cfg["recap"] = recap.check(cfg, state, rows, events, told, list(quiet))
        except Exception as e:  # the check itself must go on: the digest's own line then
            print(f"monitor: the summary's counts failed ({type(e).__name__}: {e})")
    outbox = state.pop("unsent", []) + ([f"{stamp}\n" + "\n".join(told)] if told else [])
    worst = max((r["level"] for r in rows), key=RANK.get)
    if outbox:
        print("\n".join(outbox))
        if not o.dry and not send(cfg, f"{cfg['name']}: {told[0].strip() if len(told) == 1 else f'{len(told) or len(outbox)} changes'} ({worst} now)", "\n".join(outbox)):
            state["unsent"] = outbox[-10:]
    due = digest_day({**DEFAULTS, **cfg.get("thresholds", {})}, state, time.time())
    if o.mode == "digest" or due:
        line = digest(cfg, rows, state)
        print(f"{stamp} digest: {line}")
        if o.dry or send(cfg, f"{cfg['name']} daily: {worst}", line):
            state["digest"], state["day"] = due or state["today"], {"people": {}, "tick": {}, "restarts": 0}
            if "recap" in cfg:
                recap.sent(state)
    publish(cfg, data, state, quiet)
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(state))
    tmp.replace(path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
