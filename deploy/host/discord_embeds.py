"""The host check's Discord messages as embeds in plain words: `alerts: {discord_embeds: true}` (off: the plain text).

What happened, whether it is all right now, and what (if anything) to do, with a coloured bar, an item picture from
the website (/sprite/item/<id>.png) and the time. monitor.py's send() hands its plain message to message() for a
Discord webhook: a change of level, the daily summary (with recap.py's counts when `alerts.recap_counts` is on) and the
test message.

Only Discord's own webhook addresses get embeds (is_discord); any other address keeps the plain message. Anything this
module cannot read is shown as it came, never dropped, and an error here falls back to the plain message: an alert
must always go out. Python's own library only (the host's python3).
"""

from __future__ import annotations

import json
import re
import time
import urllib.parse

GREEN, ORANGE, RED, BLUE, GREY, GOLD, PURPLE = 0x2ECC71, 0xE67E22, 0xE74C3C, 0x5865F2, 0x95A5A6, 0xF1C40F, 0x9B59B6
COLOUR = {"ok": GREEN, "warn": ORANGE, "alert": RED}
DOT = {"ok": "✅", "warn": "🟠", "alert": "🔴"}
# item pictures the website serves (/sprite/item/<id>.png, the game's own icons)
ITEM = {"problem": 2347, "fixed": 3024, "daily": 2575, "test": 4566}
ICON = "/sprite/ui/168.png"  # the website's own icon
DISCORD_HOSTS = {"discord.com", "discordapp.com", "ptb.discord.com", "canary.discord.com"}
NO_MENTIONS = {"parse": []}


def is_discord(hook: str) -> bool:
    """Whether the address is one of Discord's own webhooks (only those understand embeds)."""
    try:
        u = urllib.parse.urlsplit(hook)
    except ValueError:
        return False
    return u.scheme == "https" and (u.hostname or "") in DISCORD_HOSTS and u.path.startswith("/api/webhooks/")


def site_of(name: str) -> str:
    """The website's address from the monitor's name (its domain); "" for a bare address (no pictures then)."""
    if not name or not re.fullmatch(r"[a-z0-9.-]+\.[a-z]{2,}", name.lower()):
        return ""
    return f"https://{name.lower()}"


def brand(cfg: dict) -> str:
    """The name the messages go by: the site's (`brand`, config.py's site_name), else the monitor's own name."""
    return str(cfg.get("brand") or cfg.get("name") or "Server check")


def now_iso() -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())


def embed(title: str, colour: int, site: str = "", description: str = "", fields: list | None = None, picture: str = "",
          footer: str = "", author: str = "Server check") -> dict:
    """One embed within Discord's limits (title 256, description 4096, 25 fields of 256/1024, footer 2048)."""
    e: dict = {"title": title[:256], "color": colour, "timestamp": now_iso()}
    if description:
        e["description"] = description[:4096]
    if fields:
        e["fields"] = [{"name": (f[0] or "\u200b")[:256], "value": (f[1] or "\u200b")[:1024], "inline": bool(f[2]) if len(f) > 2 else False}
                       for f in fields[:25]]
    if site:
        e["author"] = {"name": author, "url": site, "icon_url": site + ICON}
        if picture:
            e["thumbnail"] = {"url": f"{site}/sprite/item/{ITEM[picture]}.png"}
    else:
        e["author"] = {"name": author}
    if footer:
        e["footer"] = {"text": footer[:2048]}
    return e


def payload(*embeds: dict, content: str = "") -> bytes:
    body: dict = {"embeds": list(embeds)[:10], "allowed_mentions": NO_MENTIONS}
    if content:
        body["content"] = content[:2000]
    return json.dumps(body).encode()


# ---- the host check's messages ----------------------------------------------------------------------

SERVICE = {"server": "Game server", "db": "Game database", "web": "Website", "wiki": "Wiki", "tls": "Web gateway (HTTPS)",
           "viewer": "Item viewer"}
WHAT = {"world": "The game", "tick": "Game speed", "tls": "Website certificates", "memory": "Memory", "swap": "Swap memory",
        "load": "Processor load", "backup": "Nightly backup", "prune": "Nightly clean-up"}


def name_of(key: str) -> str:
    """A check's key (world.express, up.services-web, disk./) in plain words."""
    kind, _, rest = key.partition(".")
    if kind == "up":
        return SERVICE.get(rest.rsplit("-", 1)[-1], rest)
    if kind == "http":
        return {"web": "Website", "wiki": "Wiki"}.get(rest, rest.title())
    if kind == "disk":
        return "Disk space" if rest == "/" else f"Disk space ({rest})"
    return WHAT.get(kind, key)


def n_of(n: int | str, one: str, many: str) -> str:
    return f"{n} {one if str(n) == '1' else many}"


def plainly(key: str, level: str, value: str) -> str:
    """A check's value (as monitor.py writes it) in a sentence; the value itself when its form is not known."""
    kind = key.partition(".")[0]
    v = value.strip()
    m = None
    if kind == "world":
        if m := re.fullmatch(r"(\d+) people, (\d+) bots; tick age (\d+) ms", v):
            return f"Running: {n_of(m[1], 'player', 'players')} and {n_of(m[2], 'bot', 'bots')} online."
        if m := re.fullmatch(r"starting \(up (.+)\)", v):
            return f"Starting up ({m[1]} so far)."
        if v == "/api/world silent":
            return "Not answering at all. Players most likely cannot play."
        if m := re.fullmatch(r"/api/world answers (\d+)", v):
            return f"Answering with an error ({m[1]}). Players most likely cannot play."
        if m := re.fullmatch(r"last tick (\d+) s ago", v):
            return f"Frozen: the game has not moved for {m[1]} seconds."
        if re.fullmatch(r"tick \d+ has not advanced since the last check", v):
            return "Frozen: the game has not moved since the last check, 5 minutes ago."
    elif kind == "tick":
        if m := re.match(r"mean (\d+) of (\d+) ms.*?queue (\d+) \(oldest (\d+) ms\)", v):
            mean, length, oldest = int(m[1]), int(m[2]), int(m[4])
            s = {"ok": f"Smooth: each game tick takes about {mean} ms of its {length} ms.",
                 "warn": f"Getting slow: each game tick takes about {mean} ms of its {length} ms. Players may notice lag.",
                 "alert": f"Laggy: each game tick takes about {mean} ms, as long as or longer than its {length} ms. Players will feel lag."}[level]
            return s + (f" Game actions are waiting up to {oldest / 1000:.0f} s." if oldest >= 1000 else "")
    elif kind == "up":
        if v == "no such container":
            return "Not running: it is missing (no container)."
        if m := re.fullmatch(r"(\w+)(?:, (\w+))?, up (.+)", v):
            status, health, up = m[1], m[2], m[3]
            if status == "running":
                return {"unhealthy": f"Running, but it says it is unhealthy (started {up} ago).",
                        "healthy": f"Running and healthy (started {up} ago)."}.get(health or "", f"Running (started {up} ago).")
            return f"Stopped (Docker says: {status})."
    elif kind == "http":
        if v == "silent":
            return "Not answering. Nobody can open it right now."
        if m := re.fullmatch(r"answers (\d+)", v):
            return "Answering normally." if int(m[1]) < 500 else f"Answering with an error ({m[1]})."
    elif kind == "disk":
        if m := re.fullmatch(r"(\d+)% used, ([\d.]+ [MG]B) free; inodes (\d+)%", v):
            lead = {"ok": "Fine", "warn": "Getting full", "alert": "Almost full"}[level]
            return f"{lead}: {m[1]}% used, {m[2]} free."
    elif kind == "memory":
        if m := re.fullmatch(r"(\d+)% available of (.+)", v):
            lead = {"ok": "Fine", "warn": "Running low", "alert": "Almost out"}[level]
            return f"{lead}: {m[1]}% of {m[2]} free."
    elif kind == "swap":
        if m := re.fullmatch(r"(\d+)% of (.+) in use(?:; (.+) written out in 5 min)?", v):
            if level == "ok" or not m[3]:
                return f"Fine: {m[1]}% of {m[2]} swap in use" + (f", {m[3]} written out in the last 5 minutes." if m[3] else ".")
            return (f"Swapping: {m[3]} of memory written out to swap every 5 minutes ({m[1]}% of {m[2]} swap in use). "
                    "The server is short of memory.")
    elif kind == "load":
        if m := re.fullmatch(r"([\d.]+) ([\d.]+) ([\d.]+) on (\d+) cores", v):
            lead = {"ok": "Fine", "warn": "Busy", "alert": "Overloaded"}[level]
            return f"{lead}: average load {m[2]} on {m[4]} processor cores."
    elif kind == "tls":
        if level == "ok" and (m := re.match(r"(\d+) days left", v)):
            return f"Fine: {m[1]} days left at least (they renew themselves)."
        return f"Problem: {v}."
    elif kind in ("backup", "prune"):
        if v.startswith("no ") and v.endswith(" yet"):
            return "None made yet."
        if m := re.fullmatch(r"none for (.+)", v):
            return f"None made for {m[1]}."
        if m := re.fullmatch(r"(.+?) ago(?:, ([\d.]+ [MG]B))?(.*)", v):
            return f"Last one {m[1]} ago" + (f" ({m[2]})" if m[2] else "") + "."
        return v[0].upper() + v[1:] + ("" if v.endswith(".") else ".")
    return v[0].upper() + v[1:] if v else v


TIPS = {
    "disk": "Free some space soon: when the disk is full the game cannot save and backups stop.",
    "backup": "Last night's backup is missing or failed: look at the backup's log (deploy/README.md, Backups).",
    "prune": "The nightly clean-up did not run: old builds pile up on the disk. Not urgent.",
    "tls": "The website's certificate is not renewing: look at the web gateway's (tls container's) log.",
    "memory": "The server is short of memory: see what uses it.",
    "swap": "The server is short of memory: see what uses it.",
}


def todo(level: str, keys: list) -> str:
    tips = list(dict.fromkeys(TIPS[k.partition(".")[0]] for k in keys if k.partition(".")[0] in TIPS))
    if level == "alert":
        return " ".join(tips) or ("Often this fixes itself within a few minutes (a restart or an update). If no green ✅ message "
                                  "follows within 15 minutes, check the server.")
    if level == "warn":
        return " ".join(tips) or "Nothing urgent. If it is still like this tomorrow, look into it."
    return "Nothing to do."


LINE_PROBLEM = re.compile(r"(ALERT|WARN)\s+(\S+?): (.*)")
LINE_FIXED = re.compile(r"recovered\s+(\S+?): (.*) \(was (\w+) for ([^)]+)\)")
LINE_RESTART = re.compile(r"restart\s+(.*)")
STAMP = re.compile(r"\d{4}-\d\d-\d\dT\d\d:\d\dZ")


def restart_field(event: str) -> tuple:
    if m := re.fullmatch(r"(\S+) was restarted by Docker \((.+?); restart (\d+)\)", event):
        who = name_of("up." + m[1].removeprefix("academy-").removesuffix("-1"))
        why = "it ran out of memory" if m[2] == "out of memory" else "it stopped by itself"
        return (f"🔁 {who} restarted by itself", f"Docker started it again because {why} (restart number {m[3]}).", "up." + m[1])
    if m := re.match(r"\S+ (\S+): (.+), for (\d+) checks; restarting the server", event):
        return ("🔁 Game server restarted by the health check", f"The game was {m[2]} for {m[3]} checks in a row, so it was restarted.",
                f"world.{m[1].rstrip(':')}")
    if m := re.match(r"\S+ (\S+): the server exited with (\d+) and nothing restarted it; starting it", event):
        return ("🔁 Game server started again by the health check", f"The game had stopped with an error (code {m[2]}) and stayed down, so it was started again.",
                f"world.{m[1].rstrip(':')}")
    return ("🔁 Restart", event, "restart")


def changes_embed(cfg: dict, subject: str, text: str, site: str) -> dict:
    """A change of level (monitor.py's `<name>: <what> (<worst> now)` and its lines) as one embed."""
    now = (re.search(r"\((ok|warn|alert) now\)$", subject) or [None, "alert"])[1]
    problems, fixed, restarts, other, keys, stamps = [], [], [], [], [], 0
    for line in text.splitlines():
        line = line.strip()
        if not line:
            continue
        if STAMP.fullmatch(line):
            stamps += 1
        elif m := LINE_PROBLEM.fullmatch(line):
            level = m[1].lower()
            problems.append((f"{DOT[level]} {name_of(m[2])}", plainly(m[2], level, m[3]), level))
            keys.append(m[2])
        elif m := LINE_FIXED.fullmatch(line):
            was = "down" if m[3] == "alert" else "flagged"
            fixed.append((f"✅ {name_of(m[1])}", f"{plainly(m[1], 'ok', m[2])} It was {was} for {m[4]}."))
            keys.append(m[1])
        elif m := LINE_RESTART.fullmatch(line):
            f = restart_field(m[1])
            restarts.append(f[:2])
            keys.append(f[2])
        else:
            other.append(line)
    names = lambda fs: ", ".join(dict.fromkeys(f[0].split(" ", 1)[1] for f in fs))  # noqa: E731
    if problems:
        worst = "alert" if any(p[2] == "alert" for p in problems) else "warn"
        title = f"{DOT[worst]} {'Problem' if worst == 'alert' else 'Needs a look'}: {names(problems)}"
        desc = ("Something on the server stopped working." if worst == "alert" else "Something on the server is not quite right.")
    elif fixed:
        title = f"✅ Working again: {names(fixed)}"
        desc = "Everything is working again." if now == "ok" else "These are working again, but something else is still not right (see the last 🔴 or 🟠 message)."
    elif restarts:
        title = "🔁 " + (restarts[0][0][2:] if len(restarts) == 1 else f"{len(restarts)} restarts")
        desc = "Something restarted by itself." + (" It is running again." if now == "ok" else "")
    else:
        title, desc = f"{DOT.get(now, '🔴')} Server check", ""
    fields = [p[:2] for p in problems] + fixed + restarts + ([("Other", "\n".join(other))] if other else [])
    level = max([p[2] for p in problems] + [now], key=["ok", "warn", "alert"].index) if problems else now
    problem_keys = [m[2] for l in text.splitlines() if (m := LINE_PROBLEM.fullmatch(l.strip()))]
    fields.append(("What to do", todo(level, problem_keys)))
    late = f" · includes {stamps - 1} earlier check{'s' if stamps > 2 else ''} that could not be sent then" if stamps > 1 else ""
    return embed(title, COLOUR.get(level, RED), site, desc, fields, "problem" if problems else "fixed",
                 f"Server check · {', '.join(dict.fromkeys(keys)) or 'this host'}{late}", brand(cfg))


def daily_embed(cfg: dict, subject: str, text: str, site: str) -> dict:
    """The daily summary (monitor.py's digest: `people peak ...; worst tick mean ...; disk ...; backups a/b ok; restarts n; open: ...`)."""
    level = (re.search(r"daily: (ok|warn|alert)$", subject) or [None, "alert"])[1]
    parts = {}
    for p in text.split("; "):
        for k in ("people peak ", "worst tick mean ", "disk ", "backups ", "restarts ", "open: "):
            if p.startswith(k):
                parts[k.strip(" :")] = p[len(k):]
    if len(parts) < 6:  # a digest this does not know: as it came
        return embed(f"{DOT.get(level, '🔴')} Daily report", COLOUR.get(level, RED), site, text, picture="daily", footer="Server check", author=brand(cfg))
    titles = [w.get("title", w.get("name", "")) for w in cfg.get("worlds", [])]
    tick_ms = max([float(w.get("tick_ms") or 600) for w in cfg.get("worlds", [])] or [600])
    strip = lambda s: re.sub(r"^(" + "|".join(map(re.escape, titles)) + r") ", "", s) if titles else s  # noqa: E731
    people = "None" if parts["people peak"] == "none" else ", ".join(strip(x) for x in parts["people peak"].split(", "))
    ms = [float(x) for x in re.findall(r"([\d.]+) ms", parts["worst tick mean"])]
    worst = max(ms) if ms else 0
    speed = ("No data" if not ms else "Smooth all day" if worst < tick_ms * 0.5 else "A bit slow at times" if worst < tick_ms else "Laggy at times")
    speed += f"\n(slowest average tick {worst:.0f} ms; lag starts at {tick_ms:.0f} ms)" if ms else ""
    disk = ", ".join(re.sub(r"^/ ", "", d) for d in parts["disk"].split(", ")) or "No data"
    b = re.match(r"(\d+)/(\d+) ok", parts["backups"])
    backups = (f"{'✅' if b[1] == b[2] else '❌'} {b[1]} of {b[2]} made" + (" (copied to S3)" if "in S3" in parts["backups"] else "")) if b else parts["backups"]
    restarts = "None" if parts["restarts"] == "0" else f"⚠️ {parts['restarts']}"
    open_ = [] if parts["open"] == "nothing" else re.findall(r"(\S+) \((warn|alert)\)", parts["open"])
    problems = "\n".join(f"{DOT[lv]} {name_of(k)}" for k, lv in dict.fromkeys(open_)) or "None"
    names = ", ".join(dict.fromkeys(name_of(k) for k, _ in open_))
    if isinstance(cfg.get("recap"), dict):  # the counts recap.py kept since the last summary
        return recap_embed(cfg, cfg["recap"], level, site, people, worst if ms else None, tick_ms, disk, b, problems, names, open_)
    title = f"☀️ Daily report: {'all good' if level == 'ok' else ('something needs a look' if level == 'warn' else 'something is wrong')}"
    desc = (f"{brand(cfg)} ran fine over the last day. Nothing to do." if level == "ok" else f"Still not right: {names}.")
    fields = [("👥 Most players online", people, True), ("⏱️ Game speed", speed, True), ("💾 Disk space", disk, True),
              ("🗄️ Backups", backups, True), ("🔁 Unplanned restarts", restarts, True), ("🚨 Problems right now", problems, True)]
    if level != "ok":
        fields.append(("What to do", todo(level, [k for k, _ in open_])))
    return embed(title, COLOUR.get(level, RED), site, desc, fields, "daily", "Server check · once a day", brand(cfg))


def mins(n: int) -> str:
    return f"{n} min" if n < 90 else f"{n / 60:.1f} h"


def recap_embed(cfg: dict, x: dict, level: str, site: str, people: str, mean: float | None, tick_ms: float, disk: str, b, problems: str,
                names: str, open_: list) -> dict:
    """The daily summary with its counts: the digest (people, the busiest minute, disk, backups, what is open now) and what
    recap.py counted from the last summary to this one."""
    speed = x.get("speed")
    slow = (mean is not None and mean >= tick_ms * 0.5) or (speed is not None and speed < 99)
    bad = (mean is not None and mean >= tick_ms) or (speed is not None and speed < 95)
    lines = ["No data" if mean is None and speed is None else "Laggy at times" if bad else "A bit slow at times" if slow else "Smooth all day"]
    if speed is not None:
        lines.append(f"ran at {speed:.1f}% of full speed")
    if mean is not None:
        lines.append(f"busiest minute averaged {mean:.0f} ms a tick")
    if x.get("worst") is not None:
        lines.append(f"slowest single tick seen {x['worst']} ms")
    lines.append(f"(lag starts at {tick_ms:.0f} ms)")
    planned, unplanned = int(x.get("planned", 0)), int(x.get("unplanned", 0))
    restarts = (f"{planned} planned" if planned else "None planned") + "\n" + (f"⚠️ {unplanned} unplanned" if unplanned else "None unplanned")
    dp, du = int(x.get("down_planned", 0)), int(x.get("down_unplanned", 0))
    offline = "None" if not dp + du else "\n".join(
        ([f"about {mins(dp)} in planned restarts"] if dp else []) + ([f"⚠️ about {mins(du)} unplanned"] if du else []))
    made = x.get("backups") or []
    if b and made and b[1] == b[2] and all(m.get("ok") for m in made):
        backups = "✅ " + ", ".join(f"made {m['at']} ({m['bytes'] / 1e6:.0f} MB)" for m in made)
    else:
        backups = (f"{'✅' if b[1] == b[2] else '❌'} {b[1]} of {b[2]} made") if b else "No data"
    machine = ", ".join(([f"memory never under {x['mem_low']}% free"] if x.get("mem_low") is not None else [])
                        + [f"busiest load {x.get('load_peak', 0)}% of the processor"]) + f"\ndisk {disk}"
    alerts = int(x.get("alerts", 0))
    title = f"🌙 Today's recap: {'all good' if level == 'ok' else ('something needs a look' if level == 'warn' else 'something is wrong')}"
    desc = f"**{x.get('day', '')}**: " + (f"{brand(cfg)} ran fine. Nothing to do." if level == "ok" else f"still not right: {names}.")
    fields = [("👥 Most players online", people, True), ("⏱️ Game speed", "\n".join(lines), True), ("🔁 Restarts", restarts, True),
              ("⏳ Time offline", offline, True), ("🖥️ Machine", machine, True), ("🗄️ Backups", backups, True),
              ("🔔 Alerts sent", "None" if not alerts else str(alerts), True), ("🚨 Problems right now", problems, True)]
    if level != "ok":
        fields.append(("What to do", todo(level, [k for k, _ in open_])))
    return embed(title, COLOUR.get(level, RED), site, desc, fields, "daily",
                 f"Server check · covers {x.get('since', '?')} to {x.get('until', '?')} ({x.get('hours', '?')} h)", brand(cfg))


def test_embed(cfg: dict, subject: str, text: str, site: str) -> dict:
    host = (re.match(r"A test from (\S+?):", text) or [None, "the server"])[1]
    return embed("🐔 Test message", BLUE, site, f"If you can read this, {brand(cfg)}'s server alerts reach this channel. Nothing to do.",
                 picture="test", footer=f"Server check · sent from {host}", author=brand(cfg))


def monitor_embed(cfg: dict, subject: str, text: str) -> dict:
    """monitor.py's message (its subject and text) as an embed."""
    site, name = site_of(str(cfg.get("name", ""))), str(cfg.get("name", ""))
    rest = subject[len(name):] if subject.startswith(name) else subject
    if rest == ": a test":
        return test_embed(cfg, subject, text, site)
    if re.fullmatch(r" daily: (ok|warn|alert)", rest):
        return daily_embed(cfg, subject, text, site)
    return changes_embed(cfg, subject, text, site)


def message(hook: str, cfg: dict, subject: str, text: str, body: bytes) -> bytes:
    """monitor.py's send(): for a Discord webhook, its message as an embed; otherwise, or on any error, its own body."""
    try:
        return payload(monitor_embed(cfg, subject, text)) if is_discord(hook) else body
    except Exception as e:  # an alert must go out, plain if need be
        print(f"monitor: the embed failed ({type(e).__name__}); sent plain")
        return body
