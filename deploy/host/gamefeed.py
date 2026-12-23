#!/usr/bin/env python3
"""What people do in the game, posted to a Discord channel (config.yaml `ops: {game_feed: true}`, for each world whose
own `game_feed` is on: defaults.game_feed).

    gamefeed.py run --data <data_dir> --world <w> --site <url>   the host's job: reads new lines for 55 s, posts them
    gamefeed.py show <file>     what a file of the world's lines would post; nothing sent
    gamefeed.py sample          one made-up post of each kind, printed; --post sends them

The world writes one line of JSON for everything that happens to a person (a level, a million of experience, a quest
finished, a death, every drop and hand-out) to <data_dir>/<world>/data/logs/live/gamefeed.jsonl
(platform.live.GameFeed; no bot is ever written). This keeps the lines the rules below name and posts each as an embed
with the game's own icon as the website serves it (web/icons.py) and the time it happened in the footer:

  - a level: every fifth (5, 10 ... 95), 99 and 120; every skill at 99 says so once more;
  - total level: every 100 up to 1,500, then every 50, and the highest there is;
  - experience in a skill: 25, 50, 75, 100, 150 and 200 million; over all skills: TOTAL_XP;
  - a quest finished, with the quest points it brings the player to; the last quest says so once more;
  - a death, with who or what killed; a safe one (a minigame's, nothing lost) is not told;
  - a drop or hand-out of an item on the lists in deploy/host/gamefeed-drops.txt, with where it came from (the NPC,
    else the collection log's category: a Barrows chest, a clue casket, a minigame) and the chance of it where the
    world could work one out (an NPC's table, the rare drop table, a Barrows piece, a clue casket's reward).

stack.sh puts it in the host's crontab every minute (one at a time: flock) for each world with the feed on. Where it
has read to is kept in <data_dir>/gamefeed-<world>.json; its first run starts at the file's end and posts nothing. A
post Discord does not take is tried again; lines older than MAX_AGE_S (the job was off) are passed over, and of a pile
only the newest MAX_PER_READ are posted, so the channel is never flooded.

The channel's webhook address is a secret: GAMEFEED_DISCORD_WEBHOOK in <data_dir>/secrets.env, never printed and never
in the tree. With --channel (config.yaml `ops: {game_feed_channel: <id>}`) the webhook is asked which channel it posts
to before the first post of a run, and anything else is refused. Python's own library only.
"""

from __future__ import annotations

import argparse
import fnmatch
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

POST_TIERS = ("jackpot", "notable")  # the lists of the drops file that are posted
SAFE_DEATHS = False  # a death in a safe place (a minigame's) is not told
LEVEL_EVERY = 5
LEVEL_TOPS = (99, 120)
TOTAL_STEP, TOTAL_FINE_FROM, TOTAL_FINE_STEP, TOTAL_MAX = 100, 1500, 50, 24 * 99 + 120
SKILL_XP = (25, 50, 75, 100, 150, 200)  # millions
TOTAL_XP = (10, 25, 50, 100, 250, 500, 1000)  # millions; past the last, every TOTAL_XP_THEN
TOTAL_XP_THEN = 500
MAX_AGE_S = 30 * 60
MAX_PER_READ = 30  # embeds of one read at most: the newest
PER_MESSAGE = 10  # Discord's own limit of embeds in a message
NAME = re.compile(r"[A-Za-z0-9_ ]{1,12}")  # a player's name as the world keeps one
MARKDOWN = re.compile(r"([\\`*_~|>#\[\]()<:@-])")
ICONS = {"runecrafting": "runecraft"}  # a skill's name where the website's icon is named otherwise
SKULL, QUEST_CAPE = 964, 9813  # item pictures: a death, the last quest
FOOTER = "Game feed"
DROPS = Path(__file__).resolve().parent / "gamefeed-drops.txt"
GREEN, ORANGE, RED, BLUE, GOLD, PURPLE = 0x2ECC71, 0xE67E22, 0xE74C3C, 0x5865F2, 0xF1C40F, 0x9B59B6
DISCORD_HOSTS = {"discord.com", "discordapp.com", "ptb.discord.com", "canary.discord.com"}


def is_discord(hook: str) -> bool:
    """Whether the address is one of Discord's own webhooks (only those understand embeds)."""
    try:
        u = urllib.parse.urlsplit(hook)
    except ValueError:
        return False
    return u.scheme == "https" and (u.hostname or "") in DISCORD_HOSTS and u.path.startswith("/api/webhooks/")


def payload(*embeds: dict) -> bytes:
    """A message of up to ten embeds that mentions nobody."""
    return json.dumps({"embeds": list(embeds)[:10], "allowed_mentions": {"parse": []}}).encode()


# ---- the rules ---------------------------------------------------------------------------------------------------

def plain(text: object) -> str:
    """Words from the game as Discord shows them: one line, nothing invisible, every markdown sign shown as itself."""
    text = "".join(c if c.isprintable() else " " for c in str(text))
    text = re.sub(r"[​-‏‪-‮⁠-⁩﻿]", "", text)
    return MARKDOWN.sub(r"\\\1", " ".join(text.split()))[:80]


def who(ev: dict) -> str:
    """The player's name as the game shows it (zander -> Zander, iron_bob -> Iron Bob)."""
    name = str(ev.get("player") or "")
    if not NAME.fullmatch(name):
        return "A player"
    return plain(" ".join(w[:1].upper() + w[1:] for w in name.replace("_", " ").split()))


def num(n: object) -> int:
    try:
        return int(n)  # type: ignore[arg-type]
    except (TypeError, ValueError):
        return 0


def highest(before: int, now: int, marks) -> int:
    """The highest of [marks] passed going from [before] to [now]; 0 when none."""
    return max((m for m in marks if before < m <= now), default=0)


def level_mark(before: int, now: int) -> int:
    return highest(before, now, list(range(LEVEL_EVERY, 99, LEVEL_EVERY)) + list(LEVEL_TOPS))


def total_mark(before: int, now: int) -> int:
    marks = list(range(TOTAL_STEP, TOTAL_FINE_FROM + 1, TOTAL_STEP)) + list(range(TOTAL_FINE_FROM, TOTAL_MAX, TOTAL_FINE_STEP)) + [TOTAL_MAX]
    return highest(before, now, marks)


def total_xp_mark(before: int, now: int) -> int:
    """In millions."""
    marks = list(TOTAL_XP) + list(range(TOTAL_XP[-1] + TOTAL_XP_THEN, now // 1_000_000 + 1, TOTAL_XP_THEN))
    return highest(before // 1_000_000, now // 1_000_000, marks)


def millions(m: int) -> str:
    return f"{m // 1000}B" if m >= 1000 and m % 1000 == 0 else f"{m / 1000:g}B" if m >= 1000 else f"{m}M"


def load_drops(path: Path = DROPS) -> list[tuple[str, str]]:
    """drops.txt as (tier, pattern in small letters), in the file's order."""
    out, tier = [], ""
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = " ".join(raw.split())
        if not line or line.startswith("#"):
            continue
        if m := re.fullmatch(r"\[([a-z]+)\]", line):
            tier = m.group(1)
        elif tier:
            out.append((tier, line.lower()))
    return out


def tier_of(name: str, drops: list[tuple[str, str]]) -> str:
    """The list an item's name is on ("" for none); the first that names it."""
    n = " ".join(str(name).lower().split())
    return next((t for t, pat in drops if fnmatch.fnmatchcase(n, pat)), "")


# where a hand-out came from, by the collection log's category that lists the item (the world's `sources`)
SOURCES = {"Barrows Chests": "From a Barrows chest.", "Easy Treasure Trails": "From an easy clue casket.",
           "Medium Treasure Trails": "From a medium clue casket.", "Hard Treasure Trails": "From a hard clue casket.",
           "Shared Treasure Trail Rewards": "From a clue casket.", "The Fight Caves": "For defeating TzTok-Jad in the Fight Caves.",
           "Warriors' Guild": "From the cyclopes of the Warriors' Guild.", "Pyramid Plunder": "Found in Pyramid Plunder.",
           "Barbarian Assault": "A Barbarian Assault reward.", "Castle Wars": "A Castle Wars reward.", "Fist of Guthix": "A Fist of Guthix reward.",
           "Magic Training Arena": "A Magic Training Arena reward.", "Pest Control": "A Pest Control reward.",
           "Stealing Creation": "A Stealing Creation reward.", "Skilling": "A skilling reward.", "Holiday": "A holiday item."}
QUIET_SOURCES = ("Slayer",)  # a category that is no place


def source(ev: dict) -> str:
    """Where a drop came from, as a sentence: the NPC that dropped it, else the collection log's category."""
    if ev.get("from"):
        return f"Dropped by **{plain(ev.get('from'))}**."
    names = [str(n) for n in ev.get("sources") or [] if isinstance(n, str) and n not in QUIET_SOURCES] if isinstance(ev.get("sources"), list) else []
    if not names:
        return ""
    return SOURCES.get(names[0]) or f"From **{plain(names[0])}**."


def chance(ev: dict) -> str:
    """The drop's chance as the world worked it out ("1 in 512"), in a sentence; "" when it gave none."""
    try:
        odds = float(ev.get("odds"))  # type: ignore[arg-type]
    except (TypeError, ValueError):
        return ""
    if not 1.5 <= odds < 1e9:
        return ""
    n = f"{odds:,.0f}" if odds >= 20 else f"{odds:.1f}".rstrip("0").rstrip(".")
    per = ev.get("per")
    if per == "chest":
        b = num(ev.get("brothers"))
        return f"Chance: 1 in {n} per chest for this piece" + (f" ({b} of 6 brothers killed)." if b else ".")
    if per == "casket":
        return f"Chance: 1 in {n} per casket."
    if per == "minute":  # a holiday's rare (the world's Seasons.award)
        return f"Chance: 1 in {n} per minute of training."
    return f"Drop chance: 1 in {n}."


def at(ev: dict) -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(num(ev.get("t")) / 1000))


def card(ev: dict, site: str, title: str, colour: int, icon: str, text: str = "") -> dict:
    """One post: who did what as the title, a line under it, the game's icon, and when it happened in the footer."""
    e: dict = {"title": title[:256], "color": colour, "timestamp": at(ev), "footer": {"text": FOOTER}}
    if text:
        e["description"] = text[:4096]
    if site:
        e["thumbnail"] = {"url": f"{site}/icon/{icon}.png"}
        e["footer"]["icon_url"] = f"{site}/icon/ui/168.png"
    return e


def skill_icon(skill: str) -> str:
    s = re.sub(r"[^a-z]", "", skill.lower())
    return ICONS.get(s, s) or "stats"


def cards(ev: dict, site: str, drops: list[tuple[str, str]]) -> list[dict]:
    """The posts a line of the world makes: none for most lines."""
    kind, name = ev.get("kind"), who(ev)
    out: list[dict] = []
    if kind == "level":
        skill, before, now = plain(ev.get("skill") or "a skill"), num(ev.get("from")), num(ev.get("level"))
        mark = level_mark(before, now)
        if mark:
            top = mark >= 99
            out.append(card(ev, site, f"{'🎉 ' if top else ''}{name} reached level {mark} {skill}{'!' if top else ''}",
                            GOLD if top else GREEN, skill_icon(str(ev.get("skill") or "")),
                            f"Total level {num(ev.get('total')):,} · Combat level {num(ev.get('combat'))}"))
        if ev.get("maxed") is True and before < 99 <= now:
            out.append(card(ev, site, f"🏆 {name} has reached level 99 in every skill!", GOLD, "stats", f"Total level {num(ev.get('total')):,}"))
        total = total_mark(num(ev.get("totalFrom")), num(ev.get("total")))
        if total:
            out.append(card(ev, site, f"{name} reached total level {total:,}", GOLD if total == TOTAL_MAX else BLUE, "stats",
                            "The highest total level there is!" if total == TOTAL_MAX else f"Combat level {num(ev.get('combat'))}"))
    elif kind == "xp":
        mark = highest(num(ev.get("from")) // 1_000_000, num(ev.get("xp")) // 1_000_000, SKILL_XP)
        if mark:
            out.append(card(ev, site, f"{name} reached {millions(mark)} {plain(ev.get('skill') or '')} experience", PURPLE,
                            skill_icon(str(ev.get("skill") or ""))))
    elif kind == "totalxp":
        mark = total_xp_mark(num(ev.get("from")), num(ev.get("xp")))
        if mark:
            out.append(card(ev, site, f"{name} reached {millions(mark)} total experience", PURPLE, "stats"))
    elif kind == "quest":
        gained = num(ev.get("points"))
        text = f"Quest points: {num(ev.get('qp')):,} of {num(ev.get('qpMax')):,}" + (f" (+{gained})" if gained else "")
        if num(ev.get("quests")):
            text += f"\nQuests done: {num(ev.get('done'))} of {num(ev.get('quests'))}"
        out.append(card(ev, site, f"{name} completed {plain(ev.get('quest') or 'a quest')}", BLUE, "quest", text))
        if ev.get("all") is True:
            out.append(card(ev, site, f"🏆 {name} has completed every quest!", GOLD, f"item/{QUEST_CAPE}",
                            f"All {num(ev.get('qp')):,} quest points: the quest point cape is theirs to wear."))
    elif kind == "death":
        if ev.get("safe") is True and not SAFE_DEATHS:
            return out
        by = ev.get("by") if isinstance(ev.get("by"), dict) else None
        if not by or not by.get("name"):
            text = "Nobody dealt the last blow (poison, a trap or the like)."
        elif by.get("kind") in ("player", "bot"):
            text = f"Killed by **{who({'player': by.get('name')})}** (level {num(by.get('combat'))})."
        else:
            level = num(by.get("combat"))
            text = f"Killed by **{plain(by.get('name'))}**" + (f" (level {level})." if level else ".")
        out.append(card(ev, site, f"💀 {name} died", RED, f"item/{SKULL}", text + f"\nCombat level {num(ev.get('combat'))} · Total level {num(ev.get('total')):,}"))
    elif kind == "drop":
        item, tier = str(ev.get("name") or ""), ""
        if item and item != "null":
            tier = tier_of(item, drops)
        if tier in POST_TIERS and num(ev.get("item")) > 0:
            n = num(ev.get("amount"))
            what = (f"{n:,} x " if n > 1 else "") + plain(item)
            lines = [source(ev), chance(ev), "New in their collection log." if ev.get("first") is True else ""]
            text = "\n".join(l for l in lines if l)
            out.append(card(ev, site, f"{'⭐ ' if tier == 'jackpot' else ''}{name} received {what}",
                            GOLD if tier == "jackpot" else ORANGE, f"item/{num(ev.get('item'))}", text))
    return out


# ---- reading the world's file ------------------------------------------------------------------------------------

def read_new(feed: Path, state: dict) -> tuple[list[tuple[dict, dict]], dict]:
    """The whole lines written since [state] ({inode, offset}), each with the state that stands once it is dealt with.
    The world renames the file to gamefeed.1.jsonl when it is large: what was left unread of it comes first."""
    out: list[tuple[dict, dict]] = []
    try:
        st = feed.stat()
    except OSError:
        return out, state
    files = []
    if state.get("inode") not in (None, st.st_ino):
        old = feed.with_name(feed.stem + ".1" + feed.suffix)
        try:
            if old.stat().st_ino == state.get("inode"):
                files.append((old, old.stat().st_ino, num(state.get("offset"))))
        except OSError:
            pass
        files.append((feed, st.st_ino, 0))
    else:
        files.append((feed, st.st_ino, num(state.get("offset")) if st.st_size >= num(state.get("offset")) else 0))
    for path, inode, offset in files:
        try:
            with path.open("rb") as f:
                f.seek(offset)
                data = f.read(4 << 20)
        except OSError:
            continue
        end = data.rfind(b"\n") + 1
        pos = offset
        for raw in data[:end].split(b"\n")[:-1]:
            pos += len(raw) + 1
            try:
                ev = json.loads(raw.decode("utf-8", "replace"))
            except ValueError:
                ev = None
            state = {"inode": inode, "offset": pos}
            out.append((ev if isinstance(ev, dict) else {}, state))
        if not data[:end]:
            state = {"inode": inode, "offset": offset}
    return out, state


def webhook(data: Path) -> str:
    """GAMEFEED_DISCORD_WEBHOOK of the host's secrets.env; "" without one."""
    try:
        lines = (data / "secrets.env").read_text().splitlines()
    except OSError:
        return ""
    return next((l.split("=", 1)[1].strip() for l in lines if l.startswith("GAMEFEED_DISCORD_WEBHOOK=")), "")


def ask(req: urllib.request.Request) -> bytes:
    with urllib.request.urlopen(req, timeout=15) as r:
        return r.read()


def channel_of(hook: str) -> str:
    """The channel a Discord webhook posts to, as Discord says."""
    return str(json.loads(ask(urllib.request.Request(hook, headers={"User-Agent": "rs-monitor"}))).get("channel_id") or "")


def post(hook: str, batch: list[dict]) -> bool:
    """One message of up to ten embeds. True when Discord took it or refuses it for good (so it is not tried for ever);
    False to try again. Never says the address."""
    req = urllib.request.Request(hook + "?wait=true", payload(*batch), {"Content-Type": "application/json", "User-Agent": "rs-monitor"})
    for attempt in (1, 2):
        try:
            ask(req)
            return True
        except urllib.error.HTTPError as e:
            if e.code == 429 and attempt == 1:
                try:
                    wait = float(json.loads(e.read()).get("retry_after") or 2)
                except (ValueError, AttributeError):
                    wait = 2.0
                time.sleep(min(max(wait, 0.5), 10))
                continue
            if e.code == 400:
                print(f"gamefeed: Discord refused a message of {len(batch)} posts (400): passed over")
                return True
            print(f"gamefeed: Discord did not take it ({e.code}): tried again later")
            return False
        except Exception as e:  # noqa: BLE001 - the address is a secret: the kind of failure only
            print(f"gamefeed: Discord did not take it ({type(e).__name__}): tried again later")
            return False
    return False


def save(path: Path, state: dict) -> None:
    tmp = path.with_suffix(".json.new")
    tmp.write_text(json.dumps(state) + "\n")
    tmp.replace(path)


def once(data: Path, world: str, site: str, checked: dict, now: float | None = None, channel: str = "") -> int:
    """One read of the world's file. Returns the posts sent; -1 when something is wrong and the run should end."""
    feed = data / world / "data" / "logs" / "live" / "gamefeed.jsonl"
    state_file = data / f"gamefeed-{world}.json"
    try:
        state = json.loads(state_file.read_text())
    except (OSError, ValueError):
        try:
            st = feed.stat()
        except OSError:
            return 0  # the world has written nothing yet
        save(state_file, {"inode": st.st_ino, "offset": st.st_size})
        print("gamefeed: first run: starts at the end of the world's file, nothing posted")
        return 0
    lines, end = read_new(feed, state)
    if not lines:
        if end != state:
            save(state_file, end)
        return 0
    try:
        drops = load_drops()
    except OSError:
        print("gamefeed: no drops.txt: nothing posted")
        return -1
    now = time.time() if now is None else now
    todo: list[tuple[list[dict], dict]] = []  # a line's posts and the state after it
    stale = 0
    for ev, after in lines:
        try:
            made = cards(ev, site, drops)
        except Exception as e:  # noqa: BLE001 - one odd line never stops the feed
            print(f"gamefeed: a line could not be read ({type(e).__name__}): passed over")
            made = []
        if made and now - num(ev.get("t")) / 1000 > MAX_AGE_S:
            stale += len(made)
            made = []
        todo.append((made[:PER_MESSAGE], after))
    if stale:
        print(f"gamefeed: {stale} posts older than {MAX_AGE_S // 60} minutes passed over")
    count = sum(len(m) for m, _ in todo)
    while count > MAX_PER_READ:  # of a pile, the newest
        i = next(i for i, (m, _) in enumerate(todo) if m)
        count -= len(todo[i][0])
        todo[i] = ([], todo[i][1])
        stale = -1
    if stale == -1:
        print(f"gamefeed: more than {MAX_PER_READ} posts at once: the oldest passed over")
    if count == 0:
        save(state_file, end)
        return 0
    hook = webhook(data)
    if not is_discord(hook):
        print("gamefeed: no GAMEFEED_DISCORD_WEBHOOK in secrets.env: nothing posted")
        return -1
    if channel and not checked.get("ok"):
        try:
            if channel_of(hook) != channel:
                print("gamefeed: the stored webhook does not post to the feed's channel: nothing posted")
                return -1
        except Exception as e:  # noqa: BLE001
            print(f"gamefeed: Discord could not be asked for the webhook's channel ({type(e).__name__}): tried again later")
            return -1
        checked["ok"] = True
    sent, batch, batch_end, reached = 0, [], state, state  # reached: the state once everything before it is posted
    for made, after in todo:
        if batch and len(batch) + len(made) > PER_MESSAGE:
            if not post(hook, batch):
                save(state_file, reached)
                return -1
            sent, batch, reached = sent + len(batch), [], batch_end
            save(state_file, reached)
            time.sleep(1.0)
        batch += made
        batch_end = after
        if not batch:
            reached = after
    if batch:
        if not post(hook, batch):
            save(state_file, reached)
            return -1
        sent += len(batch)
    save(state_file, end)
    print(f"gamefeed: {sent} posted")
    return sent


SAMPLES = [
    {"kind": "level", "player": "zander", "skill": "Woodcutting", "from": 49, "level": 50, "total": 734, "totalFrom": 733, "combat": 61},
    {"kind": "quest", "player": "zander", "quest": "Dragon Slayer", "points": 2, "qp": 34, "qpMax": 300, "done": 21, "quests": 150, "all": False},
    {"kind": "death", "player": "zander", "by": {"kind": "npc", "name": "Hill Giant", "combat": 28}, "safe": False, "combat": 61, "total": 734},
    {"kind": "drop", "player": "zander", "item": 4151, "name": "Abyssal whip", "amount": 1, "from": "Abyssal demon", "odds": 512.0, "per": "kill"},
    {"kind": "drop", "player": "zander", "item": 1249, "name": "Dragon spear", "amount": 1, "from": "Bloodveld", "odds": 16384.0, "per": "kill"},
    {"kind": "drop", "player": "zander", "item": 4716, "name": "Dharok's helm", "amount": 1, "from": None, "first": True,
     "sources": ["Barrows Chests"], "odds": 350.2, "per": "chest", "brothers": 6},
    {"kind": "drop", "player": "zander", "item": 2581, "name": "Robin hood hat", "amount": 1, "from": None, "first": True,
     "sources": ["Hard Treasure Trails"], "odds": 180.0, "per": "casket"},
    {"kind": "drop", "player": "zander", "item": 6570, "name": "Fire cape", "amount": 1, "from": None, "first": True, "sources": ["The Fight Caves"]},
    {"kind": "drop", "player": "zander", "item": 8839, "name": "Void knight top", "amount": 1, "from": None, "first": False, "sources": ["Pest Control"]},
    {"kind": "drop", "player": "zander", "item": 15701, "name": "Tanzanite fang", "amount": 1, "from": "Zulrah", "first": True,
     "sources": ["Zulrah"], "odds": 985.0, "per": "kill"},
    {"kind": "drop", "player": "zander", "item": 1050, "name": "Santa hat", "amount": 1, "from": None, "first": True,
     "sources": ["the Christmas event"], "odds": 200001.0, "per": "minute"},
]


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Post what people do in the game to a Discord channel")
    ap.add_argument("what", choices=("run", "show", "sample"))
    ap.add_argument("file", nargs="?", type=Path, help="show: a file of the world's lines")
    ap.add_argument("--data", type=Path, default=Path(os.environ.get("ACADEMY_REMOTE", "~/osrs-academy")).expanduser(), help="the host's data folder")
    ap.add_argument("--world", default="express")
    ap.add_argument("--site", default="", help="the website, whose /icon/ pictures the posts show")
    ap.add_argument("--channel", default="", help="the channel's id: the webhook must post there")
    ap.add_argument("--for", dest="seconds", type=float, default=55.0, help="run: how long to keep reading")
    ap.add_argument("--every", type=float, default=5.0, help="run: seconds between reads")
    ap.add_argument("--post", action="store_true", help="sample: send the made-up posts to the channel")
    a = ap.parse_args(argv)
    site = a.site.rstrip("/")
    if a.what == "show":
        if not a.file:
            ap.error("show needs a file")
        drops = load_drops()
        for raw in a.file.read_text(encoding="utf-8", errors="replace").splitlines():
            try:
                ev = json.loads(raw)
            except ValueError:
                continue
            for c in cards(ev if isinstance(ev, dict) else {}, site, drops):
                print(f"{c['timestamp']}  {c['title']}" + (f"  |  {c['description']}".replace("\n", " / ") if c.get("description") else ""))
        return 0
    if a.what == "sample":
        drops = load_drops()
        made = [c for ev in SAMPLES for c in cards({**ev, "t": int(time.time() * 1000)}, site, drops)]
        for c in made:
            c["footer"]["text"] = FOOTER + " · a sample, not a real event"
            print(f"{c['title']}" + (f"  |  {c['description']}".replace("\n", " / ") if c.get("description") else ""))
        if not a.post:
            print("gamefeed: shown only, nothing sent (--post sends them)")
            return 0
        hook = webhook(a.data)
        if not is_discord(hook):
            print("gamefeed: no GAMEFEED_DISCORD_WEBHOOK in secrets.env: nothing sent", file=sys.stderr)
            return 1
        try:
            if a.channel and channel_of(hook) != a.channel:
                print("gamefeed: the stored webhook does not post to the feed's channel: nothing sent", file=sys.stderr)
                return 1
        except Exception as e:  # noqa: BLE001
            print(f"gamefeed: Discord could not be asked ({type(e).__name__}): nothing sent", file=sys.stderr)
            return 1
        ok = post(hook, made[:PER_MESSAGE])
        print("gamefeed: the samples are posted" if ok else "gamefeed: not posted")
        return 0 if ok else 1
    until, checked = time.monotonic() + a.seconds, {}
    while True:
        if once(a.data, a.world, site, checked, channel=a.channel) < 0:
            return 1
        if time.monotonic() + a.every >= until:
            return 0
        time.sleep(a.every)


if __name__ == "__main__":
    sys.exit(main())
