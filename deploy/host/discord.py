#!/usr/bin/env python3
"""The project's Discord: `discord.py [--dry-run] [--state <file>] [--site <https://domain>] [--ping] <job> ...`.

    update [--ping] [--version N] [--changes <url>]   the notes on stdin as one post in #updates (--ping: the Update pings
                         role told), under "Update N", which links to <url>; no notes, no post. A line is a bullet, "# " the
                         post's headline, "## " a section, "> " a plain sentence, "image: <url>" its picture; **bold** stays.
                         `NOTES=... just ship` runs it when the ship is done
    feed                 what is new on the site since the last run: in #ladder the day before, once a day, and a Duel
                         Tournament a player entered; in #bench each model new to the board; in #lab a release. The
                         first run posts nothing: it records where things stand
    collect              each new post in the bugs and ideas forums as a report in the outbox
                         <data_dir>/discord/data/reports/, which reports.sh moves to the bucket beside the worlds'
                         (`just bugs inbox`, world "discord"). The bot's own threads are no reports
    answer <report> <fixed|no|none>   the line on stdin as a reply in that report's thread, tagged Fixed or Done, Not a bug
                         or Not planned, or not at all (`just bugs dismiss`, and the ship for a fix)

Runs on the host whose <data_dir> (ACADEMY_REMOTE) holds discord.env (DISCORD_BOT_TOKEN); on any other it does nothing.
stack.sh installs `feed collect` in its crontab. --dry-run prints every payload and report, and writes nothing.

The feed names the house's own only: an entrant is told by what `house` makes of its id, never by the name it carries, and
a match with anyone else on a side is left out. What people write in the forums is untrusted data: it goes into a
report's JSON and nowhere else, and an image is taken from Discord's CDN alone, capped, under a name of ours.
Python's own library only: it runs on the host's python3.
"""

from __future__ import annotations

import argparse
import fcntl
import io
import json
import os
import re
import subprocess
import sys
import time
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path
from urllib.error import HTTPError

UPSET = 500         # how much higher the loser is rated: about one win in eighteen by the ratings
SETTLED = 60        # a rating's deviation at most: a new version starts far above it
TOURNAMENTS_A_DAY = 6  # posts in #ladder of tournaments players entered; the day's summary is one more
GOLD, PURPLE, GREEN = 0xF1C40F, 0x9B59B6, 0x2ECC71
WHIP, ORB = 4151, 1704  # item pictures: the Duel Arena's whip for #ladder, an amulet of glory for #bench
MEDALS = ("🥇", "🥈", "🥉")
KEPT = 500          # ids the state file keeps of a kind
IMAGES, IMAGE_MAX = 4, 4 << 20     # a report's
REPORTS_A_RUN, REPORTS_A_DAY = 10, 100
TEXT_MAX = 4000     # a report's text (server platform.live.BugReports)
BLUE = 0x2B5CFF  # the bar beside an update, as the partyhat
CDN = {"cdn.discordapp.com", "media.discordapp.net"}
FORUMS = {"bugs": "bug", "ideas": "feature"}
TAGS = {"fixed": ("Fixed", "Done"), "no": ("Not a bug", "Not planned"), "none": ()}
MAGIC = ((b"\x89PNG\r\n\x1a\n", "png"), (b"\xff\xd8\xff", "jpg"), (b"GIF8", "gif"))
# the Bench's tasks whose names are not their keys' words (web/serve.py TASK_GROUPS)
TASKS = {"duel-kits": "Fixed-kit Duel Arena", "duel-byok": "Free-kit Duel Arena", "jad": "Fight Caves", "zuk": "Inferno",
         "flip": "Flipping", "merch": "Merching", "source": "Sourcing", "craft": "Crafting"}
ERRORS = (OSError, ValueError, KeyError, TypeError, AttributeError, IndexError)
DRY, TOKEN = False, ""


# ---- Discord ----

def api(method: str, path: str, body: dict | None = None):
    """One call of Discord's API as the bot, waiting out its rate limit; a dry run prints what it would send."""
    if DRY and method != "GET":
        print(f"{method} {path}\n{json.dumps(body, indent=1, ensure_ascii=False)}")
        return {}
    req = urllib.request.Request("https://discord.com/api/v10" + path, None if body is None else json.dumps(body).encode(), method=method, headers={
        "Authorization": "Bot " + TOKEN, "Content-Type": "application/json", "User-Agent": "DiscordBot (https://osrs-academy.org, 1.0)"})
    for last in (False, False, True):
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                return json.loads(r.read() or b"{}")
        except HTTPError as e:
            if e.code != 429 or last:
                raise
            time.sleep(min(10.0, float(e.headers.get("Retry-After") or 1)))


def key(name: str) -> str:
    """A channel's name without its icon ("🐛│bugs")."""
    return name.split("│")[-1]


def guild() -> tuple[str, dict[str, dict]]:
    """The bot's server and its channels by name."""
    g = api("GET", "/users/@me/guilds")[0]["id"]
    return g, {key(c["name"]): c for c in api("GET", f"/guilds/{g}/channels")}


def embed(title: str, lines: list[str], url: str = "", **more) -> dict:
    """One embed that pings nobody; [more] is the rest of it (color, fields, thumbnail, footer)."""
    return {"embeds": [{"title": title[:256], "description": "\n".join(lines)[:4096], **({"url": url} if url else {}), **more}], "allowed_mentions": {"parse": []}}


def fields(*rows: tuple[str, str]) -> list[dict]:
    """Embed fields side by side, an empty value left out."""
    return [{"name": n[:256], "value": v[:1024], "inline": True} for n, v in rows if v]


def update(notes: str, ping: bool, version: str = "", changes: str = "") -> None:
    title, image, lines = f"Update {version}".strip(), "", []
    for l in filter(None, map(str.strip, notes.splitlines())):
        if l.startswith("# "):
            title += f": {l[2:]}"
        elif l.startswith("## "):
            lines.append(f"### {l[3:]}")
        elif l.startswith("> "):
            lines.append(l[2:])
        elif l.startswith("image: https://"):
            image = l[7:]
        else:
            lines.append("• " + re.sub(r"^(?:[-•]|\*(?!\*)) *", "", l))
    if not lines:
        print("Discord #updates skipped (no note text)")
        return
    body = embed(title, lines, changes)
    body["embeds"][0] |= {"color": BLUE, **({"image": {"url": image}} if image else {})}
    g, channels = guild()
    if ping:
        role = next(r["id"] for r in api("GET", f"/guilds/{g}/roles") if r["name"] == "Update pings")
        body |= {"content": f"<@&{role}>", "allowed_mentions": {"roles": [role]}}
    channel = channels["updates"]["id"]
    sent = api("POST", f"/channels/{channel}/messages", body)
    if not DRY and sent.get("id"):
        print(f"Discord #updates posted https://discord.com/channels/{g}/{channel}/{sent['id']}")


# ---- the feed: each section takes get (a path of the site's, parsed), what it kept last run (None: the first) and the time ----

def model_title(model: str, effort: str = "") -> str:
    """"claude-opus-5-5", "max" is Claude Opus 5.5 max."""
    parts = model.split("/")[-1].split("-")
    words, digits = [p[:1].upper() + p[1:] for p in parts if not p.isdigit()], [p for p in parts if p.isdigit()]
    return " ".join(words + ([".".join(digits)] if digits else []) + ([effort] if effort else []))


def house(entrant: object) -> str | None:
    """What a house entrant of the Open ladder is called, from its id alone (server platform.live.Ladder: an anchor's, or a
    Bench bot's under the account "@bench", which no player's account can be called); None for anyone else."""
    if entrant in ("anchor:scripted", "anchor:model"):
        return "Baseline" if entrant == "anchor:scripted" else "RL model"
    if m := re.fullmatch(r"anchor:champion:([a-z]{1,12})", str(entrant)):
        return f"{m[1].capitalize()} (champion)"
    m = re.fullmatch(r"@bench/([a-z0-9.-]+)(?:@([a-z]+))?@\d+", str(entrant))
    return model_title(m[1], m[2] or "") if m else None


def task(k: str) -> str:
    return TASKS.get(k) or " ".join(w if w in ("of", "the") else w.capitalize() for w in k.split("-"))


def arena(k: str) -> str:
    """"duel-byok/10m" is Free-kit Duel Arena, 10M."""
    name, *rest = k.split("/")
    return ", ".join([task(name)] + [r.upper() if r[:1].isdigit() else r for r in rest])


def num(v: float) -> str:
    return f"{v:,.0f}"


def watch(site: str, link: str | None) -> list[str]:
    return [f"[Replay]({site}{link})"] if link else []


def final_replay(t: dict, world: object) -> str | None:
    """The map's link to a tournament's final, its bracket's last match; None when that one was not fought."""
    rid = ((t.get("matches") or [{}])[-1] or {}).get("replay")
    return "/map?" + urllib.parse.urlencode({"replay": rid, "world": world}) if rid else None


def ladder(get, old: dict | None, now: float, site: str) -> tuple[list, dict]:
    """The Open ladder in #ladder: once a day the day before it (each ladder's top three, its tournaments' winners, its
    biggest upset and a final to watch), and at once a tournament a player entered. Players are counted, never named."""
    d = get("/api/ladder")
    tables = {a["arena"]: sorted(a["entrants"], key=lambda r: r.get("rank") or 1e9) for a in d["arenas"]}
    rows = {r["entrant"]: r for t in tables.values() for r in t}

    def name(e: object) -> str | None:  # the RL anchor by its release, as its row names it
        n = str((rows.get(e) or {}).get("name") or "")
        return n if e == "anchor:model" and re.fullmatch(r"RL v[\d.]+", n) else house(e)
    played = sum(r.get("matches") or 0 for t in tables.values() for r in t) // 2
    tops = {a: [r["entrant"] for r in t[:3]] for a, t in tables.items()}
    recent = d["tournaments"]["recent"]
    today = time.strftime("%Y-%m-%d", time.gmtime(now))
    fresh = lambda: {"tournaments": 0, "wins": {}, "players": 0, "upset": None, "final": None, "posts": 0}
    new = {"end": max([m["end"] for m in d["matches"]] + [(old or {}).get("end", 0)]), "date": today,
           "brackets": ((old or {}).get("brackets", []) + [t["id"] for t in recent if t["id"] not in (old or {}).get("brackets", [])])[-KEPT:],
           "played": played, "tops": tops, "day": fresh()}
    if not old or "date" not in old:
        return [], new
    day, posts = old["day"], []
    # the day's biggest upset among settled ratings, of the house's own matches
    for m in d["matches"]:
        if m["end"] <= old["end"] or m["winner"] not in (m["a"], m["b"]) or not (name(m["a"]) and name(m["b"])):
            continue
        rated = {r["entrant"]: r["rating"] for r in tables.get(m["kit"], []) if r.get("rating") is not None and r["rd"] <= SETTLED}
        loser = m["a"] if m["winner"] == m["b"] else m["b"]
        if m["winner"] in rated and loser in rated and rated[loser] - rated[m["winner"]] >= UPSET and rated[loser] - rated[m["winner"]] > (day["upset"] or {}).get("gap", 0):
            day["upset"] = {"gap": rated[loser] - rated[m["winner"]], "replay": m.get("replay"),
                            "line": f"{name(m['winner'])} ({num(rated[m['winner']])}) beat {name(loser)} ({num(rated[loser])}), {arena(m['kit'])}"}
    # each tournament once: counted, its winner tallied, and told at once when a player entered it
    for t in reversed(recent):
        if t["id"] in old["brackets"] or len(t.get("placed") or []) < 2:
            continue
        seats = {s["name"]: s["entrant"] for s in t.get("seeds") or [] if s}
        players = sum(1 for e in seats.values() if not name(e))
        won, second = (name(seats.get(n)) for n in t["placed"][:2])
        day["tournaments"] += 1
        day["players"] += players
        day["wins"][won or "Players"] = day["wins"].get(won or "Players", 0) + 1
        if won and second and t.get("registrar", 0) >= (day["final"] or {}).get("registrar", 0):
            day["final"] = {"registrar": t.get("registrar", 0), "replay": final_replay(t, d.get("world")), "line": f"{won} beat {second}, {t.get('about') or arena(t['ladder'])}"}
        if players and day["posts"] < TOURNAMENTS_A_DAY:
            day["posts"] += 1
            best = next(i for i, n in enumerate(t["placed"]) if not name(seats.get(n))) + 1
            lines = [f"{t.get('about') or arena(t['ladder'])}, {t['size']} seats" + (f", rated {t['band']}" if t.get("band") else ""),
                     f"{players} player{'s' * (players > 1)} entered; the best placed {('1st', '2nd', '3rd')[best - 1] if best <= 3 else f'{best}th'}",
                     *([f"Final against {second}"] if won and second else []),
                     *watch(site, final_replay(t, d.get("world")) if won and second else None)]
            posts.append(["ladder", embed(f"🏆 {won or 'A player'} won a Duel Tournament", lines, f"{site}/bench#ladder", color=GOLD,
                                          thumbnail={"url": f"{site}/icon/item/{WHIP}.png"})])
    if today == old["date"]:
        return posts, new | {"date": old["date"], "played": old["played"], "tops": old["tops"], "day": day}
    # a new day: the one before it, in one post
    board = []
    for a, t in tables.items():
        top = [f"{MEDALS[i]} {name(r['entrant']) or 'A player'} {num(r['rating'])}" for i, r in enumerate(t[:3]) if r.get("rating") is not None]
        if top and t[0]["entrant"] != (old["tops"].get(a) or [None])[0] and name(t[0]["entrant"]):
            top[0] += " (new #1)"
        board.append((arena(a), "\n".join(top)))
    wins = sorted(day["wins"].items(), key=lambda x: -x[1])
    final = day["final"] and watch(site, day["final"]["replay"])
    lines = [f"**{num(played - old['played'] if played >= old['played'] else played)}** rated duels and **{day['tournaments']}** tournaments"
             + (f"; players took {day['players']} seats" if day["players"] else "") + "."]
    posts.append(["ladder", embed(f"⚔️ The Open Ladder, {time.strftime('%-d %B', time.gmtime(now - 86400))}", lines, f"{site}/bench#ladder", color=GOLD,
                                  thumbnail={"url": f"{site}/icon/item/{WHIP}.png"}, footer={"text": f"Season {d.get('season', 1)} · once a day"},
                                  fields=fields(*board, ("Tournaments won", " · ".join(f"{n} {c}" for n, c in wins[:5])),
                                                ("Upset of the day", day["upset"] and " ".join([day["upset"]["line"], *watch(site, day["upset"]["replay"])])),
                                                ("Final to watch", final and f"{day['final']['line']} {final[0]}")))])
    return posts, new


def ordinal(n: int) -> str:
    return f"{n}{'th' if 10 <= n % 100 < 20 else {1: 'st', 2: 'nd', 3: 'rd'}.get(n % 10, 'th')}"


def bench(get, old: dict | None, now: float, site: str) -> tuple[list, dict]:
    """A model new to the board in #bench, one post each: where it ranks, what it is best and worst at, and what a run
    cost. A board cleared for a rerun, or of a new Bench version, starts over: each model is told again as it comes back."""
    b = get("/api/league")
    version = str(b.get("bench") or "")
    rows = {" ".join(filter(None, [r.get("title") or model_title(r["model"]), r.get("effort")])): r
            for r in b["rows"] if r["kind"] == "bench" and r.get("rank") and r.get("model")}
    if not rows:
        return [], old and old | {"models": []}
    first = min(rows, key=lambda n: rows[n]["rank"])
    if not old:
        return [], {"version": version, "models": list(rows), "first": first}
    known = old["models"] if old.get("version", version) == version else []
    posts = []
    for n in sorted((n for n in rows if n not in known), key=lambda n: rows[n]["rank"]):
        r = rows[n]
        lead = {t for t in b["tasks"] if t in r["tasks"] and all(r["tasks"][t]["rating"] >= o["tasks"][t]["rating"] for o in rows.values() if t in o["tasks"])}
        mine = sorted(r["tasks"], key=lambda t: -r["tasks"][t]["rating"])
        say = lambda t: f"{task(t)} {num(r['tasks'][t]['rating'])}" + (f" ({r['tasks'][t]['measure']['said']})" if (r["tasks"][t].get("measure") or {}).get("said") else "")
        rating = (f"Rating **{num(r['headline'])}**" + (f" ({num(r['headline_lo'])} to {num(r['headline_hi'])})" if r.get("headline_lo") is not None else "")
                  if r["headline"] or "economy" not in r else f"Trading rating **{num(r['economy'])}**")
        top = f", the new #1 ahead of {old['first']}" if n == first and old["first"] != n and old["first"] in rows else ""
        per = [f"${r['cost_usd']:,.2f}" if r.get("cost_usd") is not None else "", f"{r['runtime_s'] / 60:.0f} min" if r.get("runtime_s") else "",
               f"{r['tool_calls']:.0f} tool calls" if r.get("tool_calls") else ""]
        posts.append(["bench", embed(f"📊 {n}: {ordinal(r['rank'])} of {len(rows)} on the Bench", [rating + top + "."], f"{site}/bench", color=PURPLE,
                                     thumbnail={"url": f"{site}/icon/item/{ORB}.png"},
                                     footer={"text": " · ".join(filter(None, [f"Bench v{version}" if version else "", model_title(r.get("agent") or "")]))},
                                     fields=fields(("Best at", "\n".join(("👑 " if t in lead else "") + say(t) for t in mine[:3])),
                                                   ("Weakest at", "\n".join(say(t) for t in mine[-2:] if t not in lead)),
                                                   (f"Leads {len(lead)} of {len(b['tasks'])} tasks", ", ".join([task(t) for t in mine if t in lead][:6]) + (", ..." if len(lead) > 6 else "")),
                                                   ("A task's run", ", ".join(filter(None, per)))))])
    return posts, {"version": version, "models": (known + [n for n in rows if n not in known])[-KEPT:], "first": first}


def failures(card: str) -> list[str]:
    """A model card's known failures (the list after "Known failures:"), each the first sentence of its item."""
    items = card.split("Known failures:", 1)[1].strip().split("\n\n")[0].split("\n- ") if "Known failures:" in card else []
    return [re.match(r".+?[.!?](?=\s|$)|.+", " ".join(i.removeprefix("- ").split()))[0] for i in items if i.strip()]


def releases(get, old: dict | None, now: float, site: str) -> tuple[list, dict | None]:
    """The newest release in #lab, against the last one told: one post a day, however many came out in it. It says what
    moved on the Bench past the intervals and where the model card says it still loses."""
    versions = {n: v for n, v in ((k.replace("/", "-"), v) for k, v in get("/api/league/releases").items()) if re.fullmatch(r"[\w.-]+", n) and re.fullmatch(r"\d+(\.\d+)*", v)}
    if not versions:
        return [], old  # the site could not read its list
    order = sorted(versions, key=lambda n: [int(x) for x in versions[n].split(".")])

    def scores(n: str) -> dict:
        try:
            return get(f"/research/files/benchmark/{n}.json")["scores"]
        except HTTPError:
            return {}

    n = order[-1]
    if old is None or n == old["told"] or now - old["at"] < 86400:
        return [], old or {"told": n, "at": 0}
    before = old["told"] if old["told"] in versions else None
    s, p = scores(n), scores(before) if before else {}
    mean = lambda d: sum(x["value"] for x in d.values()) / len(d)
    both = sorted((t for t in s if t in p), key=lambda t: -abs(s[t]["value"] - p[t]["value"]))
    # what moved: the tasks whose 95% intervals are apart
    part = lambda ts: "\n".join(f"{task(t)} {num(p[t]['value'])} → {num(s[t]['value'])}" for t in ts[:6])
    up, down = [t for t in both if s[t]["low"] > p[t]["high"]], [t for t in both if s[t]["high"] < p[t]["low"]]
    try:
        lost = failures(get(f"/research/files/models/{n}.md"))
    except HTTPError:
        lost = []
    title = f"🧠 RL v{versions[n]}" + (f": Bench {num(mean(s))}" + (f", up from {num(mean(p))}" if p and mean(s) > mean(p) else f", v{versions[before]} had {num(mean(p))}" if p else "") if s else "")
    post = ["lab", embed(title, [f"[Model card]({site}/research/view/models/{n}.md) · [Weights]({site}/research/files/models/{n}.pt) · [The RL model]({site}/rl)"],
                         f"{site}/research/view/models/{n}.md", color=GREEN, footer={"text": f"{n} · Bench ratings, 95% intervals"},
                         fields=fields(("Better at", part(up)), ("Worse at", part(down)))
                         + [{"name": "Known failures", "value": "\n".join(f"• {x}" for x in lost[:3])[:1024], "inline": False}] * bool(lost))]
    return [post], {"told": n, "at": now}


def upstream(commits, repos: list[str], old: dict | None, now: float) -> tuple[list, dict]:
    """Once a day, the new commits of the other public repositories discord.env names (WATCH_REPOS, "<owner>/<name>"),
    for the staff alone. [commits] gives a repository's newest hundred, newest first. A commit is known by its subject:
    a fork rebased on us gives every one a new id. A subject is its author's words, shown as text, never a link or a mention."""
    old, posts = old or {"at": 0, "seen": {}}, []
    if not repos or now - old["at"] < 86400:
        return [], old
    seen = dict(old["seen"])
    for repo in repos:
        rows = [(c["sha"], str(c["commit"]["message"]).splitlines()[0] if c["commit"]["message"] else "") for c in commits(repo)]
        if not rows:
            continue
        new = [r for r in rows if r[1] not in seen[repo]] if repo in seen else []
        if new:
            lines = [f"• `{s[:7]}` " + re.sub(r"[^\w .,;:()'/+%-]", " ", m)[:110] for s, m in new]
            posts.append(["staff", embed(f"{repo}: {len(new)}{'+' if len(new) == len(rows) else ''} new commits", lines[:30] + ([f"and {len(lines) - 30} more"] if len(lines) > 30 else []),
                                         f"https://github.com/{repo}/commits")])
        seen[repo] = ([m for _, m in rows] + [m for m in seen.get(repo, []) if m not in {x for _, x in rows}])[:KEPT]
    return posts, {"at": now, "seen": seen}


def feed(get, state: dict, now: float, site: str) -> None:
    """What is new, into the state's outbox; a section the site did not answer for keeps its place."""
    for name, section in (("ladder", ladder), ("bench", bench), ("releases", releases)):
        try:
            posts, state[name] = section(get, state.get(name), now, site)
        except ERRORS as e:
            print(f"discord: {name}: {type(e).__name__}: {e}")
            continue
        state["outbox"] = (state.get("outbox", []) + posts)[-20:]


def flush(state: dict, save) -> None:
    """The outbox posted, each post once; what Discord refuses is dropped, what it could not take waits for the next run."""
    if not state.get("outbox"):
        return
    channels = guild()[1]
    while state["outbox"]:
        name, body = state["outbox"][0]
        try:
            if DRY:
                print(f"#{name}")
            api("POST", f"/channels/{channels[name]['id']}/messages", body)
        except HTTPError as e:
            if e.code == 429 or e.code >= 500:
                raise
            print(f"discord: #{name} refused a post ({e.code}): dropped")
        state["outbox"].pop(0)
        save()


# ---- the forums' posts as reports ----

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a):
        return None


def image(a: dict) -> tuple[bytes, str] | None:
    """An attachment's bytes and type, from Discord's CDN alone and by what the bytes are; None for anything else or too big."""
    u = urllib.parse.urlsplit(str(a.get("url")))
    if u.scheme != "https" or u.netloc not in CDN or not 0 < int(a.get("size") or 0) <= IMAGE_MAX:
        return None
    try:
        with urllib.request.build_opener(NoRedirect).open(urllib.request.Request(u.geturl(), headers={"User-Agent": "rs-discord"}), timeout=20) as r:
            b = r.read(IMAGE_MAX + 1)
    except OSError:
        return None
    kind = next((k for m, k in MAGIC if b.startswith(m)), "webp" if b[:4] == b"RIFF" and b[8:12] == b"WEBP" else None)
    return (b, kind) if kind and len(b) <= IMAGE_MAX else None


def report(g: str, forum: dict, t: dict, m: dict) -> tuple[str, dict[str, bytes]]:
    """A thread and its first message as a report: its id and files, as the worlds write theirs (server platform.live.BugReports)."""
    at = time.gmtime(((int(t["id"]) >> 22) + 1_420_070_400_000) / 1000)
    author = m.get("author") or {}
    player = re.sub(r"[^a-z0-9]+", "_", str(author.get("username", "")).lower()).strip("_")[:32] or "someone"
    rid = time.strftime("%Y%m%d-%H%M%S", at) + "-" + player
    names = {x["id"]: x["name"] for x in forum.get("available_tags", [])}
    tags = [names[x] for x in t.get("applied_tags") or [] if x in names]
    link = f"https://discord.com/channels/{int(g)}/{int(t['id'])}"
    files: dict[str, bytes] = {}
    attached = m.get("attachments") or []
    for a in attached[:IMAGES]:
        got = image(a)
        if got:
            first = got[1] in ("png", "jpg") and not any(f.startswith("screen.") for f in files)
            files[f"screen.{got[1]}" if first else f"image-{len(files) + 1}.{got[1]}"] = got[0]
    left = len(attached) - len(files)
    text = f"{t['name']}\n\n{m.get('content') or ''}".strip()[:TEXT_MAX]
    text += (f"\n\nTags: {', '.join(tags)}" if tags else "") + f"\n{link}" + (f"\n{left} attachment(s) not copied" if left else "")
    body = {"id": rid, "player": player, "kind": FORUMS[key(forum["name"])], "text": text, "source": "discord", "time": time.strftime("%Y-%m-%dT%H:%M:%SZ", at),
            "developer": False, "world": {"world_id": "discord"}, "thread": link, "tags": tags, "files": list(files)}
    return rid, {"report.json": json.dumps(body, indent=1, ensure_ascii=False).encode(), **files}


def collect(state: dict, out: Path, now: float, save) -> None:
    """Each thread of the forums newer than the last one taken, oldest first, into the outbox [out]."""
    me = api("GET", "/users/@me")["id"]
    g, channels = guild()
    forums = {channels[n]["id"]: channels[n] for n in FORUMS if n in channels}
    s = state.setdefault("collect", {"after": 0, "threads": {}, "day": ["", 0]})
    today = time.strftime("%Y-%m-%d", time.gmtime(now))
    if s["day"][0] != today:
        s["day"] = [today, 0]
    new = [t for t in api("GET", f"/guilds/{g}/threads/active")["threads"] if t.get("parent_id") in forums and t.get("owner_id") != me and int(t["id"]) > s["after"]]
    for t in sorted(new, key=lambda t: int(t["id"]))[:min(REPORTS_A_RUN, REPORTS_A_DAY - s["day"][1])]:
        try:
            m = api("GET", f"/channels/{int(t['id'])}/messages/{int(t['id'])}")  # a forum post's first message has its thread's id
        except HTTPError as e:
            if e.code != 404:
                raise
            m = None  # deleted: nothing to take
        if m:
            rid, files = report(g, forums[t["parent_id"]], t, m)
            if DRY:
                print(f"{out / rid}.zip\n{files['report.json'].decode()}\n" + "\n".join(f"  {n}  {len(b)} bytes" for n, b in files.items()))
            else:
                z = io.BytesIO()
                with zipfile.ZipFile(z, "w", zipfile.ZIP_DEFLATED) as f:
                    for n, b in files.items():
                        f.writestr(n, b)
                out.mkdir(parents=True, exist_ok=True)
                part = out / f".{rid}.part"
                part.write_bytes(z.getvalue())
                part.replace(out / f"{rid}.zip")
            s["threads"] = dict([*s["threads"].items(), (rid, t["id"])][-KEPT:])
            s["day"][1] += 1
        s["after"] = int(t["id"])
        save()


def answer(state: dict, rid: str, outcome: str, line: str) -> None:
    """[line] in report [rid]'s thread, then its outcome's tag in place of another outcome's."""
    thread = state.get("collect", {}).get("threads", {}).get(rid)
    if not thread or not line.strip():
        raise SystemExit(f"discord: no thread for {rid}" if line.strip() else "discord: no line to answer with")
    api("POST", f"/channels/{thread}/messages", {"content": line.strip()[:2000], "allowed_mentions": {"parse": []}})
    t = api("GET", f"/channels/{thread}")
    ids = {x["name"]: x["id"] for x in api("GET", f"/channels/{t['parent_id']}").get("available_tags", [])}
    tag = next((ids[n] for n in TAGS[outcome] if n in ids), None)
    if tag:
        others = {ids[n] for ns in TAGS.values() for n in ns if n in ids}
        api("PATCH", f"/channels/{thread}", {"applied_tags": ([x for x in t.get("applied_tags") or [] if x not in others] + [tag])[-5:]})


def main() -> int:
    global DRY, TOKEN
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("job", nargs="+", help="update, feed, collect (one or both of the last two), or answer <report> <fixed|no|none>")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--ping", action="store_true")
    ap.add_argument("--version", default="")
    ap.add_argument("--changes", default="")
    ap.add_argument("--state", type=Path)
    ap.add_argument("--site", default="https://osrs-academy.org")
    o = ap.parse_args()
    data = Path(os.environ.get("ACADEMY_REMOTE", "~/osrs-academy")).expanduser()
    try:
        TOKEN = next(l.split("=", 1)[1].strip() for l in (data / "discord.env").read_text().splitlines() if l.startswith("DISCORD_BOT_TOKEN="))
    except (OSError, StopIteration):
        if o.job[0] in ("update", "answer"):
            print("discord: no bot on this host: nothing posted")
        return 0
    DRY, path = o.dry_run, o.state or data / "discord/state.json"
    if o.job == ["update"]:
        update(sys.stdin.read(), o.ping, o.version, o.changes)
        return 0
    if not (o.job[0] == "answer" and len(o.job) == 3 and o.job[2] in TAGS or set(o.job) <= {"feed", "collect"}):
        ap.error("update, feed, collect or answer <report> <fixed|no|none>")
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.with_suffix(".lock").open("w") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | (fcntl.LOCK_NB if o.job[0] != "answer" else 0))
        except BlockingIOError:
            return 0  # the last run still goes
        repos = [r for l in (data / "discord.env").read_text().splitlines() if l.startswith("WATCH_REPOS=") for r in l.split("=", 1)[1].split() if re.fullmatch(r"[\w.-]+/[\w.-]+", r)]
        try:
            state = json.loads(path.read_text())
        except (OSError, ValueError):
            state = {}

        def save() -> None:
            if not DRY:
                tmp = path.with_suffix(".tmp")
                tmp.write_text(json.dumps(state))
                tmp.replace(path)

        def get(p: str):
            """A path of the site's, parsed; a markdown file as its text."""
            with urllib.request.urlopen(urllib.request.Request(o.site + p, headers={"User-Agent": "rs-discord"}), timeout=20) as r:
                body = r.read(16 << 20)
            return body.decode() if p.endswith(".md") else json.loads(body)

        def commits(repo: str) -> list:
            with urllib.request.urlopen(urllib.request.Request(f"https://api.github.com/repos/{repo}/commits?per_page=100", headers={"User-Agent": "rs-discord"}), timeout=20) as r:
                return json.loads(r.read(16 << 20))
        if o.job[0] == "answer":
            answer(state, o.job[1], o.job[2], sys.stdin.read())
            return 0
        bad = 0
        for job in o.job:
            try:
                if job == "feed":
                    feed(get, state, time.time(), o.site)
                    try:
                        posts, state["watch"] = upstream(commits, repos, state.get("watch"), time.time())
                        state["outbox"] = (state.get("outbox", []) + posts)[-20:]
                    except ERRORS as e:
                        print(f"discord: watch: {type(e).__name__}: {e}")
                    save()
                    flush(state, save)
                else:
                    out = data / "discord/data/reports"
                    collect(state, out, time.time(), save)
                    if not DRY and any(out.glob("*.zip")):
                        subprocess.run(["bash", str(Path(__file__).resolve().parent / "reports.sh"), "discord"], timeout=240)
            except (*ERRORS, subprocess.TimeoutExpired) as e:
                print(f"discord: {job}: {type(e).__name__}: {e}")
                bad = 1
        return bad


if __name__ == "__main__":
    raise SystemExit(main())
