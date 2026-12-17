#!/usr/bin/env python3
"""The project's Discord: `discord.py [--dry-run] [--state <file>] [--site <https://domain>] [--ping] <job> ...`.

    update [--ping] [--version N] [--changes <url>]   the notes on stdin as one post in #updates (--ping: the Update pings
                         role told), under "Update N", which links to <url>; no notes, no post. A line is a bullet, "# " the
                         post's headline, "## " a section, "> " a plain sentence, "image: <url>" its picture; **bold** stays.
                         `NOTES=... just ship` runs it when the ship is done
    feed                 what is new on the site since the last run: in #ladder an upset, a new version's first
                         time on top of a ladder, a finished Duel Tournament; in #bench the board's new models, tasks and leaders; in
                         #lab a release. The first run posts nothing: it records where things stand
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
UPSETS_A_DAY, LADDER_A_DAY = 3, 6  # posts in #ladder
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


def embed(title: str, lines: list[str], url: str = "") -> dict:
    return {"embeds": [{"title": title[:256], "description": "\n".join(lines)[:4096], **({"url": url} if url else {})}], "allowed_mentions": {"parse": []}}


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
        return
    body = embed(title, lines, changes)
    body["embeds"][0] |= {"color": BLUE, **({"image": {"url": image}} if image else {})}
    g, channels = guild()
    if ping:
        role = next(r["id"] for r in api("GET", f"/guilds/{g}/roles") if r["name"] == "Update pings")
        body |= {"content": f"<@&{role}>", "allowed_mentions": {"roles": [role]}}
    api("POST", f"/channels/{channels['updates']['id']}/messages", body)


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
    if str(entrant).startswith("anchor:champion:"):
        return "RL champion"
    m = re.fullmatch(r"@bench/([a-z0-9.-]+)(?:@([a-z]+))?@\d+", str(entrant))
    return model_title(m[1], m[2] or "") if m else None


def task(k: str) -> str:
    return TASKS.get(k) or " ".join(w if w in ("of", "the") else w.capitalize() for w in k.split("-"))


def arena(k: str) -> str:
    """"duel-byok/10m/main" is Free-kit Duel Arena, 10M, main."""
    name, *rest = k.split("/")
    return ", ".join([task(name)] + [r.upper() if r[:1].isdigit() else r for r in rest])


def num(v: float) -> str:
    return f"{v:,.0f}"


def said(names: list[str]) -> str:
    return names[0] if len(names) == 1 else ", ".join(names[:-1]) + " and " + names[-1]


def watch(site: str, link: str | None) -> list[str]:
    return [f"[Replay]({site}{link})"] if link else []


def ladder(get, old: dict | None, now: float, site: str) -> tuple[list, dict]:
    d = get("/api/ladder")
    tables = {a["arena"]: a["entrants"] for a in d["arenas"]}
    matches = [m for m in d["matches"] if house(m["a"]) and house(m["b"])]
    new = {"end": max([m["end"] for m in d["matches"]] + [(old or {}).get("end", 0)]), "known": (old or {}).get("known", []),
           "brackets": ((old or {}).get("brackets", []) + [t["id"] for t in d["tournaments"]["recent"] if t["id"] not in (old or {}).get("brackets", [])])[-KEPT:],
           "best": (old or {}).get("best"), "day": (old or {}).get("day")}
    today = time.strftime("%Y-%m-%d", time.gmtime(now))
    if not new["day"] or new["day"][0] != today:
        new["day"] = [today, 0, 0]  # the day, its upsets and its posts
    posts: list = []

    def post(title: str, lines: list[str], upset: bool = False) -> None:
        day = new["day"]
        if day[2] < LADDER_A_DAY and (not upset or day[1] < UPSETS_A_DAY):
            posts.append(["ladder", embed(title, lines, f"{site}/bench#ladder")])
            new["day"] = [today, day[1] + upset, day[2] + 1]

    # the best upset an hour, told once its hour is over
    def tell() -> None:
        if new["best"]:
            post(new["best"]["title"], new["best"]["lines"], upset=True)
            new["best"] = None
    for m in sorted(matches, key=lambda m: m["end"]) if old else []:
        if m["end"] <= old["end"] or m["winner"] not in (m["a"], m["b"]):
            continue
        rows = {r["entrant"]: r for r in tables.get(m["kit"], []) if r.get("rating") is not None and r["rd"] <= SETTLED}
        loser = m["a"] if m["winner"] == m["b"] else m["b"]
        if m["winner"] not in rows or loser not in rows:
            continue
        w, l, hour = rows[m["winner"]]["rating"], rows[loser]["rating"], int(m["end"] // 3_600_000)
        if l - w < UPSET:
            continue
        if new["best"] and new["best"]["hour"] != hour:
            tell()
        if not new["best"] or l - w > new["best"]["gap"]:
            new["best"] = {"hour": hour, "gap": l - w, "title": f"{house(m['winner'])} beat {house(loser)}",
                           "lines": [arena(m["kit"]), f"Rated {num(w)} against {num(l)}", *watch(site, m.get("replay"))]}
    if new["best"] and new["best"]["hour"] < int(now // 3600):
        tell()

    # a version's first time on top of any ladder; one there at the first run is no news
    if not old:
        new["known"] = sorted({r["entrant"] for rows in tables.values() for r in rows if house(r["entrant"])})
    leads: dict[str, list[str]] = {}
    for a, rows in tables.items():
        top = next((r for r in rows if r.get("rank") == 1), None)
        if top and house(top["entrant"]) and top["entrant"] not in new["known"] and top["rd"] <= SETTLED:
            leads.setdefault(top["entrant"], []).append(f"{arena(a)}: {num(top['rating'])} after {top['matches']} matches")
    for e, lines in leads.items():
        new["known"] = (new["known"] + [e])[-KEPT:]
        # its latest replay where both sides are the house's (a row's own may be of a match against a player)
        replay = next((m["replay"] for m in matches if e in (m["a"], m["b"]) and m.get("replay")), None)
        post(f"{house(e)} takes the top of the Open ladder", [f"Version {e.rsplit('@', 1)[1]}"] * ("@" in e) + lines + watch(site, replay))

    # a tournament whose final was the house's on both sides
    for t in reversed(d["tournaments"]["recent"]) if old else []:
        if t["id"] in old["brackets"] or len(t.get("placed") or []) < 2:
            continue
        final = []
        for name in t["placed"][:2]:
            who = {house(s["entrant"]) for s in t["seeds"] if s and s["name"] == name}
            final.append(who.pop() if len(who) == 1 else None)
        if None in final:
            continue
        items = get("/api/league/replays?" + urllib.parse.urlencode({"view": "brackets", "tournament": t["id"]}))
        rid = next((i["id"] for i in items.get("items", []) if i.get("round") == "final"), None)
        link = "/map?" + urllib.parse.urlencode({"replay": rid, "world": items["world"]}) if rid else None
        post(f"{final[0]} won a Duel Tournament", [arena(t["ladder"]) + (f", {t['kit']}" if t.get("kit") else "") + f", {t['size']} seats", f"Final against {final[1]}", *watch(site, link)])
    return posts, new


def bench(get, old: dict | None, now: float, site: str) -> tuple[list, dict]:
    b = get("/api/league")
    rows = {}
    for r in b["rows"]:
        if r["kind"] == "bench" and r.get("rank") and r.get("model"):
            rows[" ".join(filter(None, [r.get("title") or model_title(r["model"]), r.get("effort")]))] = r
        elif r["kind"] == "reference" and r.get("version"):
            rows[f"RL v{r['version']}"] = r
        elif r["kind"] == "panel" and r["name"] == "baseline":
            rows["Baseline"] = r
    models = [n for n, r in rows.items() if r["kind"] == "bench"]
    if not models:
        return [], old  # a board cleared for a rerun: what comes back is told against the one before it
    best = lambda t: max((n for n in rows if t in rows[n]["tasks"]), key=lambda n: rows[n]["tasks"][t]["rating"], default=None)
    leaders = {t: n for t in b["tasks"] if (n := best(t))}
    first = max(rows, key=lambda n: rows[n]["headline"])
    was = old or {"models": [], "leaders": {}, "first": first}
    new = {"models": (was["models"] + [n for n in models if n not in was["models"]])[-KEPT:], "leaders": {**was["leaders"], **leaders}, "first": first}
    if not old:
        return [], new
    lines = []
    for n in models:
        if n not in old["models"]:
            r = rows[n]
            lines.append(f"• New model: {n}, " + (f"mean {num(r['headline'])}" if r["headline"] or "economy" not in r else f"trading mean {num(r['economy'])}"))
    lines += [f"• New task: {task(t)}. {n} leads with {num(rows[n]['tasks'][t]['rating'])}" for t, n in leaders.items() if t not in old["leaders"]]
    if first != old["first"]:
        lines.append(f"• {first} leads overall with {num(rows[first]['headline'])}. Before: {old['first']}")
    moved: dict[str, list[str]] = {}
    for t, n in leaders.items():
        if old["leaders"].get(t, n) != n:
            moved.setdefault(n, []).append(f"{task(t)} ({num(rows[n]['tasks'][t]['rating'])})")
    lines += [f"• {n} now leads {said(ts)}" for n, ts in moved.items()]
    return [["bench", embed("Bench results", lines, f"{site}/bench")]] if lines else [], new


def releases(get, old: dict | None, now: float, site: str) -> tuple[list, dict | None]:
    """The newest release, against the last one told: one post a day, however many came out in it."""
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
    part = lambda ts: ", ".join(f"{task(t)} {num(p[t]['value'])} to {num(s[t]['value'])}" for t in ts[:6])
    up, down = [t for t in both if s[t]["low"] > p[t]["high"]], [t for t in both if s[t]["high"] < p[t]["low"]]
    post = ["lab", embed(f"RL v{versions[n]}", [
        *([f"Bench mean {num(mean(s))}" + (f", v{versions[before]} had {num(mean(p))}" if p else "")] if s else []),
        *([f"Up: {part(up)}"] if up else []), *([f"Down: {part(down)}"] if down else []),
        f"[Model card]({site}/research/view/models/{n}.md)"], f"{site}/rl")]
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
            with urllib.request.urlopen(urllib.request.Request(o.site + p, headers={"User-Agent": "rs-discord"}), timeout=20) as r:
                return json.loads(r.read(16 << 20))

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
