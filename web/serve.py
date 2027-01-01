"""The public website: the landing pages and the small JSON APIs they read.

    python serve.py --config web.json --sprites ../server/data/academy/sprites --fonts ../server/data/academy/fonts --port 7850

Pages (pages/<name>.html inside pages/shell.html): / /signup /download /worlds /hiscores /player /bench (/league and /ladder lead there) /rl (/research leads there) /connect. Data, each asked of a
world's agent layer on the home network and kept for a few seconds, so a crowd of visitors is a handful of requests there.
A ranking or page a world answered stays as it was while that world is down (restarting, or stopped for a ship), said so:

    GET  /api/worlds                                  the listed worlds with who is playing now: humans, AI, RL agents, game bots
    GET  /api/hiscores?world=&skill=&who=&page=&name= one page of a ranking (the world's /api/hiscores/table; skill=Wealth: the richest)
    GET  /api/player?world=&name=                     a character's page (the world's /api/hiscores/player): skills, wealth, kills, log, runs
    GET  /api/speedruns?quest=&name=                  the Questing world's boards: every quest's record, one quest's fastest runs, or one runner's best of every quest
    GET  /api/ladder?world=                           the Open ladder's tables (the world's /api/ladder): an arena a kit, each entrant's
                                                      live rating and season fit, its declared model, harness and spend, its replays on
                                                      the map; its rows as a board, the latest matches a pairing, and
                                                      each tournament's title, winner and whole-bracket replay
    GET  /api/league                                  the Bench's board (league.json beside this file, `just bench` refits it)
    GET  /api/league/releases                         the released RL checkpoints' versions ({"<run>/<update>": "1.0.0"}:
                                                      research/rl/league/releases.json), which the map names them by
    GET  /api/league/replays?world=&view=&name=&tournament=  the map's Replays tab (the world's /api/league/replays): picks,
                                                      a bracket (without a world, of the first that kept it), the Bench's leaders or one
                                                      bot's
    GET  /api/league/replay?world=&id=                one kept League replay, tick by tick (the world's /api/league/replay; without a
                                                      world, the first that kept it)
    GET  /bench/traces?trace=&task=                   the Bench's Traces panel alone for a model and a task (traces/<job>.json beside
                                                      this file, research/rl/rs_rl/benchtrace.py)
    GET  /api/downloads                               the client's build and the files the last ship placed, each with where it is
    GET  /download/<windows|mac|linux>                sends the visitor to that file (the config's `downloads`)
    GET  /research/view/<path>                        a released model's file as a page: the card's markdown, the scores as a table, the sums
    GET  /api/name?name=                              whether an account name is free
    POST /api/signup {name, password, email?, turnstile?}  makes the account on the worlds' account home (the Turnstile
                                                      token, when the challenge is on: checked with Cloudflare first)
    POST /api/account/login|email|password            the Account page: an account's email (set, change, delete) and password
    POST /api/account/security|totp_begin|totp_confirm|totp_off|totp_keep|computer_remove|signout_all
                                                      the account's two-factor and the computers it is remembered on
    POST /api/account/forgot {account}                asks for a reset link; the answer never says whether one was mailed
    POST /api/account/link|reset|confirm {token}      a mailed link: whose it is, the new password, the address confirmed
    POST /api/account/characters|create|attach        the account's characters on every world: list, make one on a world, join one by its password
    POST /api/account/delete_character|delete         deletes a character (name@world) or the whole account: the password and the name typed again
    POST /api/admin/<action> {world?, ...}            the staff portal (/admin): the world's /api/staff with the sign-in's session
    POST /api/admin/capacity {op, target?, role?, preset?}   the Worlds page: the account home says the owner may (and logs
                                                      it), then the host agent's socket does it (deploy/host/hostagent.py)
    GET  /map/export, POST /map/sprites?path=         a local run with --export-to only (`just web export`): the sprite export,
                                                      which writes each file it draws from the cache under that folder

The worlds never face the internet: this server is the only thing that does, and it holds one secret, the signup token
(SIGNUP_TOKEN in its environment; the world refuses a signup without it). The config (deploy/config.py web-config) names
the worlds, the links, the reels and the mail sender (`mail`: smtp, ses or log; MAIL_USER and MAIL_PASSWORD in the
environment). The world decides what is mailed (its answers' `mail`); this server writes and sends it and never passes
that list to a visitor. Without a sender the site says recovery is not available. The staff portal's Worlds page
reaches the host agent's socket (--hostagent, with HOSTAGENT_TOKEN from its environment), only once the account home
has said the signed-in owner, with two-factor, may. With TURNSTILE_SITE_KEY and
TURNSTILE_SECRET in its environment a signup carries a Cloudflare Turnstile token, checked with Cloudflare (and the
visitor's address) before the world is asked; without them there is no challenge.

The world list says each world's state: online, updating (the world's own update timer runs, or the host's status file
says a ship is restarting the worlds) or offline. The status file (--status: deploy/host/monitor.py writes it, the ship
through its silences) also lists the current incidents, shown on /worlds. /credits lists the players whose reports
were fixed, from credits.json beside this file: a name and a line each, an exploit as no more than that.

No download passes through here: the client's zips and the released models' files (/research/files/) are the TLS proxy's
to serve from disk (deploy/config.py caddyfile). This server says what there is (the world's build and sums, the
release's index.json) and where: the config's `downloads`, a zip's address with {build}, {file} and {key} filled in.
Without a proxy the zips are the world's own (/api/client/download/<key>) and the released files are not served.
"""

from __future__ import annotations

import argparse
import calendar
import gzip
import hashlib
import html
import ipaddress
import json
import logging
import mimetypes
import os
import re
import smtplib
import socket
import ssl
import threading
import time
from collections import OrderedDict, deque
from collections.abc import Callable, Iterable
from datetime import UTC, datetime
from email.message import EmailMessage
from email.utils import getaddresses
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import parse_qs, urlencode, urlparse
from urllib.request import Request, urlopen

import apidocs
import icons
import mailcaps
import mailstyle
import maphide
import qr
import uisprites

log = logging.getLogger("web")
HERE = Path(__file__).resolve().parent
# the released RL checkpoints by version: beside this file in the image, the tree's own here
RELEASES = (HERE / "releases.json", HERE.parent / "research/rl/league/releases.json")
# Packaged practice matches are independent of model results and survive a board refresh.
BASELINES = HERE / "baselines"
BASELINE_ROWS = {r["arena"]: r for r in json.loads((BASELINES / "index.json").read_text())}
BASELINE_IDS = frozenset(r["id"] for r in BASELINE_ROWS.values())
TRADES = HERE / "trades"  # a trading session's trace by its job (research/rl/rs_rl/tradetrace.py): /bench/economy
TRACES = HERE / "traces"  # a Bench session's transcript by its job (research/rl/rs_rl/benchtrace.py): /bench's Traces
# the Bench's models (each one's title): beside this file in the image, the tree's own here
MODELS = (HERE / "models.json", HERE.parent / "research/rl/league/bench/models.json")
PAGES = {"/": "home", "/signup": "signup", "/credits": "credits", "/download": "download", "/worlds": "worlds", "/hiscores": "hiscores", "/player": "player", "/rl": "research",
         "/connect": "connect", "/terms": "terms", "/privacy": "privacy", "/account": "account", "/forgot": "forgot", "/reset": "reset", "/confirm": "confirm",
         "/admin": "admin", "/map": "map", "/bench": "bench", "/docs": "docs"}
TITLES = {"home": "", "signup": "Create account", "credits": "Bug hunters", "download": "Download", "worlds": "Worlds",
          "hiscores": "Hiscores", "player": "Player", "research": "RL model", "connect": "MCP & Bots", "terms": "Terms", "privacy": "Privacy", "account": "Account",
          "forgot": "Forgot password", "reset": "New password", "confirm": "Confirm email", "admin": "Staff", "map": "Live map", "bench": "OSRS Academy Bench", "docs": "Bot API"}
# the staff portal's actions (/admin: the world's /api/staff/<action>, platform.live.Staff) and the fields each passes on.
# The world reads the signed-in account and its role from the session on every call; this server only carries them
STAFF = {"me": (), "staff": (), "visitors": (), "log": ("target", "limit"), "reports": (), "dismiss": ("target", "reason"), "chat": ("target",), "settings": (),
         "mute": ("target", "duration", "reason"), "unmute": ("target", "reason"), "ban": ("target", "duration", "reason"),
         "unban": ("target", "reason"), "kick": ("target", "reason"), "role": ("account", "role", "reason"),
         "preset": ("preset", "overrides", "flags", "restart", "reset"),
         # accounts (a lookup, a reset link to its confirmed email, deletion on request), the list of controls, two-factor
         "account": ("target",), "reset": ("target", "reason"), "delete": ("target", "confirm", "reason"), "controls": (),
         "verify": ("code",), "totp_begin": (), "totp_confirm": ("code",),
         # passkeys: adding and removing one, and signing in with one (PASSKEY_ENTER, asked before there is a sign-in)
         "passkey_begin": ("code", "password"), "passkey_add": ("id", "client", "data", "key"), "passkey_remove": ("target",), "passkey_ask": (), "passkey_login": ("id", "client", "data", "signature"),
         # the Worlds page: the host agent's operation, asked of the agent once the world says the owner may
         "capacity": ("op", "target", "role", "preset"), "bugreports": ("handled",), "bugreport": ("target",), "bugreport_zip": ("target",), "bugreport_done": ("target", "open"),
         # the Players, Bot watch, Gold and Economy tabs (platform.live.StaffTools, where the world has them on)
         "attention": (), "handled": ("target", "reason"), "players": ("find", "show"), "player": ("target", "days", "part"), "alts": ("target",), "note": ("target", "reason"), "signout": ("target", "reason"),
         "sendhome": ("target", "reason"), "ipban": ("target", "duration", "reason"), "unipban": ("target", "reason"), "rename": ("target", "name", "reason"),
         "twofactor_reset": ("target", "reason"), "delete_character": ("target", "confirm", "reason"), "botwatch": (), "botflag": ("id", "verdict", "reason"),
         "gold": ("days", "kind", "least"), "economy": ("days",), "tool_settings": (), "tool_save": ("settings",)}
# the staff actions about an account, the sign-in itself or the host: asked of the account home, whatever world the portal shows
STAFF_HOME = {"account", "reset", "delete", "verify", "totp_begin", "totp_confirm", "capacity", "passkey_begin", "passkey_add", "passkey_remove", "passkey_ask", "passkey_login"}
PASSKEY_ENTER = {"passkey_ask", "passkey_login"}
# what the host agent takes (deploy/host/hostagent.py checks them again): its operations, an added world's name, a role or preset
CAPACITY_OPS = ("list", "add", "stop", "start", "remove")
ADDED_WORLD, WORD = re.compile(r"[a-z]{1,16}[0-9]{1,3}"), re.compile(r"[a-z]{1,16}")
HOSTAGENT_TIMEOUT = 3900  # seconds a host agent's answer may take: a remove waits on the world's backup
STAFF_BODY = 16384  # a preset's dials fit; every other request is under 4096
STAFF_SEEN = 300  # seconds a sign-in's "is this staff" stands for the header's Admin link; every action is still the world's to allow
# the Account pages' actions (the world's /api/account/<action>) and the fields each passes on
# (a code: the account's two-factor one, where it has it on)
ACTIONS = {"login": ("name", "password", "code"), "email": ("name", "password", "email", "code"), "password": ("name", "password", "new_password", "code"),
           "forgot": ("account",), "link": ("token",), "reset": ("token", "password", "lost"), "confirm": ("token",),
           # two-factor and the computers the account is remembered on
           "security": ("name",), "totp_begin": ("name", "password"), "totp_confirm": ("name", "code"), "totp_off": ("name", "password", "code"),
           "totp_keep": ("name",), "computer_remove": ("name", "id"), "signout_all": ("name",),
           # the account's characters on every world (platform.live.Account): list, make, attach one by its password, delete
           "characters": ("name", "password"), "create": ("name", "password", "world", "character"),
           "attach": ("name", "password", "character", "character_password", "code", "character_code"),
           "delete_character": ("name", "password", "character", "confirm", "code"), "delete": ("name", "password", "confirm", "code"),
           # the account's agents and their characters: one of the person's handed to an agent, or taken back
           "agents": ("name", "password"), "agent_give": ("name", "password", "character", "agent", "code"), "agent_take": ("name", "password", "character"),
           # the signed-in visitor's account (its session from the cookie, never from the page), and signing out
           "me": ("name",), "logout": ()}
# the actions a sign-in's session stands in for the password in (the world's WebSessions); the rest take the password,
# the recovery email among them: a session alone must not choose where a reset link goes
SESSION_ACTIONS = {"characters", "create", "me", "logout", "agents", "agent_give", "agent_take", "security", "totp_confirm", "totp_keep", "computer_remove", "signout_all"}
SESSION_COOKIE, NAME_COOKIE, SESSION_AGE = "ra_session", "ra_name", 4 * 3600
# the browser's own token, which the world gives it once an account's two-factor code was given on it and takes with the
# password in place of the next one (the world's Computers): it signs nobody in, so it outlives the sign-in
COMPUTER_COOKIE, COMPUTER_AGE = "ra_computer", 400 * 86400
COMPUTER_ACTIONS = {"login", "security", "totp_confirm", "totp_off", "totp_keep", "computer_remove", "signout_all"}
# the mails, by the kind the world names: subject ({brand} the site's name) and text ({name} the account, {site} this website)
MAILS = {
    "reset": ("Reset your {brand} password", "A password reset was asked for the account {name}.\n\nSet a new password here. The link works once, for 30 minutes:\n{site}/reset?token={token}\n\nIf this was not you, ignore this mail: nothing changes."),
    "confirm": ("Confirm your email for {brand}", "This address was set as the recovery email of the account {name}.\n\nConfirm it here, within a day:\n{site}/confirm?token={token}\n\nIf this was not you, ignore this mail."),
    "changed": ("Your {brand} email was changed", "The recovery email of the account {name} was changed to another address. This one no longer recovers it.\n\nIf this was not you, change the account's password: {site}/account"),
    "removed": ("Your {brand} email was removed", "The recovery email of the account {name} was deleted. This address is no longer kept.\n\nIf this was not you, change the account's password: {site}/account"),
    "totp_on": ("Two-factor is on for your {brand} account", "Two-factor was turned on for the account {name}. A new computer now asks for a code from the authenticator app.\n\nIf this was not you, reset the password: {site}/forgot"),
    "totp_off": ("Two-factor is off for your {brand} account", "Two-factor was turned off for the account {name}. Its password alone signs it in.\n\nIf this was not you, reset the password: {site}/forgot"),
    "totp_lost": ("Two-factor will be turned off on your {brand} account", "Someone reset the password of the account {name} by email and said its authenticator app and recovery codes are lost. Two-factor turns off on {when}.\n\nIf this was not you, sign in with a code from the app before then: that keeps it on. Set your password first: {site}/forgot"),
    "password": ("Your {brand} password was changed", "The password of the account {name} was changed. Every remembered device and connected AI was signed out.\n\nIf this was not you, reset it: {site}/forgot"),
}
# what the site mails in a day (the site must not be a way to mail strangers): to one address, and in all. A
# confirmation is asked for by whoever types an address, so confirmations spend a share of their own (to one address,
# and in all): however many are asked for, the resets and notices (changed, removed, password) keep theirs
MAILS_PER_ADDRESS, MAILS_PER_DAY = 5, 400
CONFIRMS_PER_ADDRESS, CONFIRMS_PER_DAY = 3, 100
# the longest password the world takes (core.net.registry.AccountRegister.PASSWORD_MAX, rt4.AcademyLogin's): the pages' maxlength
PASSWORD_MAX = 50
NAME = re.compile(r"[A-Za-z0-9_ ]{1,12}")  # an account name as the world takes one
# a plain address (the world's AccountEmail.valid): no comma, bracket or quote, so the mail server reads the one
# recipient the limits count; at most 254 characters ([email_ok])
EMAIL = re.compile(r"[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,189}\.[A-Za-z]{2,}")
DOWNLOADS = {"windows": "Windows", "mac": "Mac", "linux": "Linux"}  # Linux only where a ship placed one (config client_linux)
AI_FILES = {"/static/bot.py", "/static/bot.mjs", "/static/woodcutter.py", "/static/woodcutter.mjs", "/docs", "/docs.txt"}  # AI play's own files (the connect page's bot script): not served while it is off
WHOLE_MOST = 1 << 20  # a file larger is sent from disk in pieces, never read whole into memory
REPO = "osrs-academy"  # the public repository's name (the config's repo_name): the folder a clone makes
# the scores page's rows: a task's name and what its number measures (the model card's table, research/rl/README.md)
SCORES = {"duel": ("Duel", "score against a frozen pool of earlier duel checkpoints, on the engine"),
          "free": ("Duel, no forced engagement", "the same, neither side made to fight"),
          "pvm": ("Bosses", "General Graardor kills a trip on the engine, a fixed account"), "pvm_deaths": ("Bosses: deaths", "of 96 trips"),
          "zilyana": ("Commander Zilyana", "kills an hour (a point, no interval)"),
          "caves": ("Fight Cave", "Jad killed from wave 1, 1,000 runs"), "jad": ("Jad", "Jad killed of those reaching him from wave 55 on short supplies"),
          "wild": ("Wilderness", "kills over kills and deaths against a scripted plan"), "bounty": ("Bounty Hunter", "the same"),
          "fog": ("Fist of Guthix", "charges a match"), "pit": ("Fight Pit", "rounds won of four seats (0.25 is even)"),
          "castlewars": ("Castle Wars", "games won"), "castlewars_captures": ("Castle Wars: captures", "a game"),
          "stealingcreation": ("Stealing Creation", "games won against a team acting at random"),
          "kite": ("Kiting", "kills at a kiting seat"), "kite_taken": ("Kiting: damage taken", "a trip"),
          "corp": ("Corporeal Beast", "kill in a trip, a party of five"), "gear": ("Any gear", "the league's held-out-gear column"),
          "botgear": ("Any gear against bots", "the same against the scripted bots")}
# the Bench's tasks in their groups, as the board orders its columns and the task cards show them: the sixteen fights in
# four, then the four trading tasks (ECONOMY: rated apart, their mean the board's `economy`, never in the mean). A task's
# key (league.json's, and its icon's name: /sprite/task/<key>.png), its name, the objective, how
# it is measured, whether it gives partial credit (yes or no, and how) and who it plays against
# (research/rl/league/bench/<task>/instruction.md and guide.md)
PVP, SEEDS = "every bot and a hidden panel", "same seeds as every bot"
TASK_GROUPS = (
    ("Solo PvP", (("duel-kits", "Duel Arena · Fixed", "Win a duel in identical gear", "win rate", (False, "a draw counts half"), PVP),
                  ("duel-byok", "Duel Arena · BYOK", "Choose a kit within the budget and win",
                   "win rate", (False, "a draw counts half"), PVP),
                  ("fight-pit", "Fight Pit", "Outlast three other players", "head-to-head survival rate",
                   (True, "placement among four"), "three at a time from a hidden panel"),
                  ("bounty-hunter", "Bounty Hunter", "Hunt down your target", "win rate", (False, "no kill: more damage wins"), PVP),
                  ("wilderness", "Wilderness", "Win a Wilderness fight", "win rate", (False, "no kill: more damage wins"), PVP),
                  ("fist-of-guthix", "Fist of Guthix", "Collect more charges than your opponent", "win rate, charge margin", (False, "more charges win"), PVP))),
    ("Solo PvE", (("jad", "Fight Caves", "Clear the waves and defeat Jad quickly", "Jad kills, kill time, waves cleared",
                   (True, "waves cleared, Jad's hitpoints taken"), SEEDS),
                  ("graardor", "Graardor", "Maximize solo kills per hour", "kills an hour, damage a tick", (True, "share of the boss's hitpoints taken"), SEEDS),
                  ("zilyana", "Zilyana", "Maximize solo kills per hour", "kills an hour, damage a tick", (True, "share of the boss's hitpoints taken"), SEEDS),
                  ("zuk", "Inferno", "Clear the waves and defeat Zuk quickly", "Zuk kills, kill time, waves cleared",
                   (True, "waves cleared, Zuk's hitpoints taken"), SEEDS))),
    ("Team PvP", (("clan-wars", "Clan Wars", "Keep your clan alive in a 20v20 battle on Plateau", "win rate, fighters left",
                   (False, "last clan standing, else most left"), "every bot's clan of 20"),
                  ("castle-wars", "Castle Wars", "Capture the enemy flag in a 20v20 battle", "win rate, capture margin",
                   (False, "more captures win, then standards taken"), "every bot's team of 20"),
                  ("stealing-creation", "Stealing Creation", "Outscore the opposing team of 20", "win rate, points margin",
                   (False, "more points win"), "every bot's team of 20"))),
    ("Team PvE", (("corp", "Corp", "Maximize kills with a team of four", "kills an hour, damage a tick", (True, "share of the Beast's hitpoints taken"), SEEDS),
                  ("kalphite-king", "Kalphite King", "Maximize kills with a team of four", "kills an hour, damage a tick", (True, "share of the King's hitpoints taken"), SEEDS),
                  ("rise-of-the-six", "Rise of the Six", "Maximize kills with a team of four", "kills an hour, damage a tick", (True, "share of the brothers' hitpoints taken"), SEEDS))),
    ("Economy", (("flip", "Flipping", "Grow 10M over seven days", "net worth gained in 7 days",
                  (True, "every coin gained counts"), SEEDS),
                 ("merch", "Merching", "Trade through a price shock with a day’s notice", "net worth gained in 3 days through a shock",
                  (True, "every coin gained counts"), SEEDS),
                 ("source", "Sourcing", "Fill an order of 4 to 6 items under budget in two days",
                  "what it paid against the ask", (True, "a missing unit costs twice the ask"), SEEDS),
                 ("craft", "Crafting", "Turn 20M into profit by crafting for three days",
                  "net worth gained in 3 days", (True, "every coin gained counts"), SEEDS))),
)
ECONOMY = "Economy"
LOGOS = {"claude": "/static/logos/claude.svg", "gpt": "/static/logos/openai.svg", "gemini": "/static/logos/gemini.svg"}  # a model family (in its id) -> its maker's logo, as the results show it
# the labs a Bench row may name (its `lab`: research/rl/league/bench/models.json), each a disc of its own colour where its
# family has no logo (site.css's .lab-<key>)
LABS = ("anthropic", "openai", "google", "xai", "moonshot", "deepseek", "zhipu", "alibaba", "mistral", "nvidia")
OWN_KIT = "duel-byok"  # the board's column for the Ladder's own-kit ladders (duel-byok/<bracket>)
TIMEOUT = 4.0  # seconds a world gets to answer
# the live map (/map): the archives one bundle request may name (the renderer asks for at most 400 at once), and how long
# a world's delayed snapshot and a followed character's panels are kept here (the world moves them on once a second):
# however many visitors watch, a world is asked once a second for the map and once in a few for each followed name
MAP_ARCHIVES = 400
MAP_TTL, MAP_PLAYER_TTL = 1.0, 3.0
IMMUTABLE = "public, max-age=31536000, immutable"
# what the sprite export (/map/export, a local run's) may write: the item/ and map/ files the sprites are served from, and ui/interfaces.json
EXPORT_PATH = re.compile(r"^(item|ui|map)/[A-Za-z0-9_./-]+\.(png|webp|json)$")
KEPT = 24 * 3600  # seconds a world's last answer stands in for it while it is down
RANKED = ["skills", "wealth"]  # the boards a listed world keeps unless the config says (a world's "boards")
RUN = ("rank", "of", "quest", "account", "source", "ticks", "finished", "multi")  # what the site says of a speedrun: never its kit
# the League's replays (/api/league/*): the Replays tab's views, a replay's id, a bot's or tournament's name and a Ladder
# format (duel-kits, duel-byok/10m) as a world takes them, and how many replay bodies are kept here (a kept one never changes)
REPLAY_VIEWS = ("picks", "ladder", "brackets", "bench", "bot")  # brackets: the Ladder list's older name, an old link's
REPLAY_ID = re.compile(r"[A-Za-z0-9._-]{1,120}")
REPLAY_NAME = re.compile(r"[\w .@/:+-]{1,64}")
REPLAY_FORMAT = re.compile(r"[a-z0-9-]{1,20}(/[a-z0-9]{1,10})?")
REPLAYS_KEPT = 50
REPLAY_TIMEOUT = 30.0  # seconds a world gets to send a replay: a team game's is megabytes even gzipped
# who plays a world, as its /api/world `actors` counts them (platform/live/Actor.kt): humans (each person once), AI, RL
# agents and game bots
KINDS = ("humans", "ai", "rl", "bots")
SEASONS = ("halloween", "christmas", "easter")  # the holiday events a world may run (content.event.holiday.Seasons)
# where a proxy in front of this server may sit: this machine and the home network (never ipaddress.is_private, which
# also takes the documentation and other reserved ranges)
PROXY_NETS = [ipaddress.ip_network(n) for n in ("127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "::1/128", "fc00::/7")]
# Cloudflare Turnstile: the signup's challenge, its script and frame from Cloudflare, its token checked here
TURNSTILE = "https://challenges.cloudflare.com"
TURNSTILE_VERIFY = TURNSTILE + "/turnstile/v0/siteverify"
SHIP_KEPT = 3600  # seconds a ship's "updating" stands at most (the monitor's silence's own hour), so a ship that died says offline again

# the live map's page and the renderer's files (its workers take theirs): the renderer's WebAssembly (the cache's
# decompressors), its libraries' generated functions and its workers, and the game panels' laid-out components (each
# placed by its own style attribute). No inline script but the panels' two image fallbacks, allowed by their hashes
# (web/map/ifaces.js: onerror="academyImgFail(this)" and "this.remove()")
MAP_CSP = ("default-src 'self'; script-src 'self' 'unsafe-eval' 'wasm-unsafe-eval' 'unsafe-hashes' "
           "'sha256-z9jM8DVfuzLM7QDjSVGa8aPHxv/czIWg0bxXhNSVCvE=' 'sha256-9f8ZK5epjuMsYtXFjPqrgJI0L4QOAUYmJdHtT+RSH/c='; "
           "worker-src 'self' blob:; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
           "frame-ancestors 'none'; base-uri 'none'; form-action 'self'")
SECURITY = {
    "Content-Security-Policy": f"default-src 'self'; script-src 'self' {TURNSTILE}; frame-src {TURNSTILE}; img-src 'self' data: https:; media-src 'self' https:;"
                               " frame-ancestors 'none'; base-uri 'none'; form-action 'self'",
    "X-Content-Type-Options": "nosniff", "Referrer-Policy": "same-origin", "X-Frame-Options": "DENY",
}


class Cache:
    """Answers kept for ttl seconds, at most `size` of them (the oldest dropped), so one query is asked of a world once."""

    def __init__(self, ttl: float, size: int = 2000, now=time.monotonic):
        self.ttl, self.size, self.now = ttl, size, now
        self.items: OrderedDict[str, tuple[float, object]] = OrderedDict()
        self.lock = threading.Lock()

    def get(self, key: str, make):
        with self.lock:
            hit = self.items.get(key)
            if hit and self.now() - hit[0] < self.ttl:
                return hit[1]
        value = make()
        with self.lock:
            self.items[key] = (self.now(), value)
            self.items.move_to_end(key)
            while len(self.items) > self.size:
                self.items.popitem(last=False)
        return value

    def peek(self, key: str):
        with self.lock:
            hit = self.items.get(key)
            return hit[1] if hit and self.now() - hit[0] < self.ttl else None

    def put(self, key: str, value) -> None:
        with self.lock:
            self.items[key] = (self.now(), value)
            self.items.move_to_end(key)
            while len(self.items) > self.size:
                self.items.popitem(last=False)


class Limit:
    """At most `count` events per address within `window` seconds."""

    def __init__(self, count: int, window: float, now=time.monotonic):
        self.count, self.window, self.now = count, window, now
        self.seen: dict[str, deque[float]] = {}
        self.lock = threading.Lock()

    def allow(self, address: str) -> bool:
        with self.lock:
            t = self.now()
            if len(self.seen) > 50_000:  # a flood of addresses: forget those whose window has passed
                self.seen = {a: q for a, q in self.seen.items() if t - q[-1] < self.window}
            q = self.seen.setdefault(address, deque())
            while q and t - q[0] >= self.window:
                q.popleft()
            if len(q) >= self.count:
                return False
            q.append(t)
            return True


class Mail:
    """The one sender (the config's `mail`). `smtp` and `ses` (Amazon SES by its SMTP endpoint) send through smtplib with
    STARTTLS; `log` writes the mail to this server's log (development and tests, never a public host: the log then holds
    live links); no backend: nothing is sent and the site says recovery is not available."""

    def __init__(self, config: dict | None = None, user: str = "", password: str = "", smtp=smtplib.SMTP):
        c = config or {}
        self.backend, self.host, self.port = c.get("backend") or "", c.get("host") or "", int(c.get("port") or 587)
        self.starttls, self.sender = c.get("starttls", True), c.get("from") or ""
        self.user, self.password, self.smtp = c.get("user") or user, password, smtp
        self.name, self.style = c.get("name") or "OSRS Academy", c.get("style") or ""  # the site's name; html: in its look
        self.caps = mailcaps.Caps(**c["caps"]) if c.get("caps") else None
        self.on = self.backend == "log" or (self.backend in ("smtp", "ses") and bool(self.host and self.sender))

    def send(self, to: str, subject: str, text: str) -> None:
        if self.backend == "log":
            return log.info("mail to %s: %s\n%s", to, subject, text)
        m = EmailMessage()
        m["From"], m["To"], m["Subject"] = f"{self.name} <{self.sender}>", to, subject
        m.set_content(text)
        if self.style == "html":
            mailstyle.dress(m, subject, text, self.name)
        with self.smtp(self.host, self.port, timeout=10) as s:
            if self.starttls:
                s.starttls(context=ssl.create_default_context())
            if self.user:
                s.login(self.user, self.password)
            s.send_message(m)


class Archives:
    """The game's cache as the map's renderer reads it on this site: archive by archive, never the whole 130 MB file.
    An archive is its container's bytes as the cache holds them (main_file_cache.dat2's 520-byte sectors, an index file
    of 6-byte entries each). Every URL carries the cache's version in the cache's name, so every answer is immutable.
    A bundle is per archive: its index (u8), archive (u32), length (u32) and bytes; an archive the cache lacks is length 0."""

    SECTOR = 520
    # what a visitor fetches first, in one bundle: every index's reference table (255) and the definitions every
    # scene reads (configs, locs, enums, NPCs, objects, sequences, spot animations, varbits, textures)
    BOOT = (255, 2, 9, 16, 17, 18, 19, 20, 21, 22)

    def __init__(self, root: Path):
        self.root = root
        self.dat = root / "main_file_cache.dat2"
        self.index = {int(f.name.removeprefix("main_file_cache.idx")): f.read_bytes() for f in sorted(root.glob("main_file_cache.idx*"))}
        stat = self.dat.stat()
        digest = hashlib.sha256(str((stat.st_size, int(stat.st_mtime))).encode())
        for i in sorted(self.index):
            digest.update(self.index[i])
        self.name = "rs2-530_" + digest.hexdigest()[:12]
        self.lock = threading.Lock()
        self.boot_bytes: bytes | None = None
        xteas = root.parent / "configs" / "xteas.json"
        keys = json.loads(xteas.read_text()).get("xteas", []) if xteas.is_file() else []
        self.keys = json.dumps({str(int(k["regionId"])): [int(v) for v in k["keys"].split(",")] for k in keys}).encode()

    def info(self) -> list[dict]:
        """caches.json: the one cache, said to be read archive by archive (the renderer's `academy: archives`)."""
        return [{"name": self.name, "game": "runescape", "environment": "live", "revision": 530, "timestamp": "2009-02-01T00:00:00.000Z",
                 "size": self.dat.stat().st_size, "academy": "archives"}]

    def read(self, index: int, archive: int) -> bytes:
        """One archive's container bytes, or b"" where the cache has none."""
        table = self.index.get(index)
        if table is None or archive < 0 or 6 * archive + 6 > len(table):
            return b""
        e = table[6 * archive: 6 * archive + 6]
        size, sector = int.from_bytes(e[:3], "big"), int.from_bytes(e[3:], "big")
        if size <= 0 or sector <= 0:
            return b""
        head = 10 if archive > 0xFFFF else 8  # a model past 65535 has the extended sector header: a 4-byte id
        out, part = bytearray(), 0
        with self.lock, self.dat.open("rb") as f:
            while len(out) < size and sector:
                f.seek(sector * self.SECTOR)
                block = f.read(self.SECTOR)
                got = int.from_bytes(block[:4], "big") if head == 10 else int.from_bytes(block[:2], "big")
                h = head - 8
                if got != archive or int.from_bytes(block[h + 2:h + 4], "big") != part or block[h + 7] != (index & 0xFF):
                    return b""
                out += block[head:head + min(self.SECTOR - head, size - len(out))]
                sector, part = int.from_bytes(block[h + 4:h + 7], "big"), part + 1
        return bytes(out) if len(out) == size else b""

    def bundle(self, keys: list[tuple[int, int]]) -> bytes:
        out = bytearray()
        for i, a in keys:
            data = self.read(i, a)
            out += bytes([i & 0xFF]) + a.to_bytes(4, "big") + len(data).to_bytes(4, "big") + data
        return bytes(out)

    def boot(self) -> bytes:
        """Every archive of the BOOT indices, made once."""
        if self.boot_bytes is None:
            keys = [(i, a) for i in self.BOOT if i in self.index for a in range(len(self.index[i]) // 6)]
            self.boot_bytes = self.bundle(keys)
        return self.boot_bytes

    @staticmethod
    def keys(q: str, most: int = MAP_ARCHIVES) -> list[tuple[int, int]] | None:
        """`k=7.123,7.456`: the archives asked for, or None for a list that is malformed or longer than [most]."""
        parts = q.split(",") if q else []
        if not parts or len(parts) > most or not all(re.fullmatch(r"\d{1,3}\.\d{1,8}", p) for p in parts):
            return None
        return [(int(i), int(a)) for i, a in (p.split(".") for p in parts)]


def hostagent(path: Path, token: str):
    """The host agent's socket as a call: a request (its token added) to its answer, one line of JSON each way."""
    def call(request: dict) -> dict:
        with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as s:
            s.settimeout(HOSTAGENT_TIMEOUT)
            s.connect(str(path))
            s.sendall(json.dumps({**request, "token": token}).encode() + b"\n")
            return json.loads(s.makefile("rb").readline(1 << 20))
    return call


def fetch(url: str, headers: dict | None = None, body: bytes | None = None) -> tuple[int, dict]:
    """A world's JSON answer and its status; an answer that is not JSON, or none, raises."""
    req = Request(url, body, {"Accept": "application/json", **(headers or {})})
    try:
        with urlopen(req, timeout=TIMEOUT) as r:
            return r.status, json.loads(r.read())
    except HTTPError as e:
        return e.code, json.loads(e.read() or b"{}")


def fetch_gz(url: str) -> tuple[int, bytes]:
    """A world's answer gzipped as the world keeps it (a League replay: tens of megabytes of JSON, a few gzipped), passed
    on as it is rather than read; an answer the world did not gzip is gzipped here."""
    try:
        with urlopen(Request(url, None, {"Accept": "application/json", "Accept-Encoding": "gzip"}), timeout=REPLAY_TIMEOUT) as r:
            body = r.read()
            return r.status, body if r.headers.get("Content-Encoding") == "gzip" else gzip.compress(body, 6)
    except HTTPError as e:
        return e.code, b""


def holiday(e) -> dict | None:
    """A world's holiday event as the home page shows it (/api/world's event: content.event.holiday.Seasons.view, there only
    with world.holiday_seasons on): the season running, its last day and its rares, or the next one and its first day."""
    if not isinstance(e, dict) or e.get("season") not in SEASONS:
        return None
    day = lambda k: {k: str(e[k])} if re.fullmatch(r"\d{4}-\d\d-\d\d", str(e.get(k))) else {}
    row = {"season": e["season"], "title": str(e.get("title") or e["season"].title())[:40], "on": bool(e.get("on"))}
    if not row["on"]:
        return {**row, **day("starts")}
    return {**row, **day("until"), "rares": [{"id": int(r["id"]), "name": str(r["name"])[:60], "oneIn": int(r["oneIn"])}
                                             for r in e.get("rares") or []]}


class Site:
    """The config, and everything asked of the worlds."""

    def __init__(self, config: dict, token: str = "", fetch=fetch, mail: Mail | None = None, turnstile: tuple[str, str] = ("", ""),
                 status: Path | None = None, now=time.time, hostagent=None, fetch_gz=fetch_gz):
        self.worlds = {int(w["id"]): w for w in config.get("worlds", [])}
        # the signup's challenge, on only with both its keys: (site key, secret)
        self.turnstile = turnstile if all(turnstile) else ("", "")
        self.status_file, self.now, self.statuses = status, now, Cache(10)
        self.signup_url = config.get("signup") or ""
        self.links = {k: str(v or "") for k, v in (config.get("links") or {}).items()}
        self.reels = {k: str(v or "") for k, v in (config.get("reels") or {}).items()}
        self.token, self.fetch, self.fetch_gz = token, fetch, fetch_gz
        self.counts, self.ranks, self.client, self.kept, self.catalogue = Cache(10), Cache(15), Cache(60), Cache(KEPT), Cache(300)
        self.signups, self.asks, self.accounts = Limit(10, 600), Limit(30, 60), Limit(30, 600)
        self.staffing = Limit(600, 600)  # the staff portal's requests an address: a working session's clicks, not a flood
        self.staffed = Cache(STAFF_SEEN)
        self.hostagent = hostagent  # the host agent's socket as a call (hostagent()), or None: no Worlds page
        self.site_url, self.mail = (config.get("site") or "").rstrip("/"), mail or Mail()
        self.repo = config.get("repo_name") or REPO
        self.zips = config.get("downloads") or ""  # where a zip is: {build}, {file} and {key} are filled in
        self.brand = config.get("name") or "OSRS Academy"  # the site's name: the brand, titles
        # the site's own files (web.site_dir): its pages/ and static/ files take the place of this website's of the same name
        self.own = Path(config["site_dir"]) if config.get("site_dir") else None
        # whether players' AIs play here: off, each page is its no-AI form (<!--noai-->) and has no word of it
        self.ai_play = config.get("ai_play", True) is not False
        # pages this site does not have (web.hide, AI play's with it off): each answers 404 with what is under it, and the
        # links to them leave every page
        self.hidden = tuple(h.rstrip("/") for h in (config.get("hide") or []) if h.startswith("/") and h.rstrip("/"))
        self.map_hide = bool(config.get("map_hide_wilderness"))  # every map answer cleaned of the Wilderness again (maphide.py)
        self.inbox, self.outgoing = Limit(MAILS_PER_ADDRESS, 86400), Limit(MAILS_PER_DAY, 86400)
        # the live map: each question asked of a world's feed (an area from a frame on) kept a second and one answer a few
        # seconds a followed name, shared by every visitor who asks the same (asked of the world by one thread at a time),
        # and at most 300 map requests a minute an address
        self.maps, self.map_named, self.map_lock, self.watching = Cache(MAP_TTL, 500), Cache(MAP_PLAYER_TTL, 2000), threading.Lock(), Limit(300, 60)
        self.replays = Cache(KEPT, REPLAYS_KEPT)  # League replays' gzipped bodies by URL, kept once a world had one
        self.confirm_inbox, self.confirms = Limit(CONFIRMS_PER_ADDRESS, 86400), Limit(CONFIRMS_PER_DAY, 86400)

    def part(self, kind: str, name: str) -> Path:
        """This website's [kind] folder (pages, static), or the site's own where it has a file of [name] there."""
        if self.own:
            mine = self.own / kind
            f = (mine / name).resolve()
            if mine.resolve() in f.parents and f.is_file():
                return mine
        return HERE / kind

    def default_world(self) -> int:
        return next((i for i, w in self.worlds.items() if w.get("home")), next(iter(self.worlds), 0))

    def ask(self, url: str) -> tuple[int, dict]:
        """A world's answer to a board's GET, kept for a few seconds; while the world does not answer, the last one it
        gave (`stale`: true) rather than nothing, so a restart or a ship does not empty the hiscores. Raises when there
        is none."""
        try:
            status, d = self.ranks.get(url, lambda: self.fetch(url))
        except Exception:
            kept = self.kept.peek(url)
            if kept is None:
                raise
            return 200, {**kept, "stale": True}
        if status == 200:
            self.kept.put(url, d)
        return status, d

    def map_worlds(self) -> list[dict]:
        """The worlds the live map shows (the config's `map`: the players' worlds; a test or dev world never), each with
        who plays there now by kind, its tick (the map walks its players at that pace) and whether it keeps the hiscores
        a followed character's name links to."""
        rows = [{"id": w["id"], "name": w["name"], "online": w["online"], "players": w["players"], "kinds": w["kinds"],
                 "tickMs": w.get("tickMs"), "hiscores": "skills" in w["boards"]} for w in self.world_list() if self.worlds[w["id"]].get("map")]
        return sorted(rows, key=lambda w: not self.worlds[w["id"]].get("home"))  # the account home first (Express), then the config's order

    def map_view(self, q: dict[str, str], player: bool = False) -> tuple[int, bytes]:
        """A map world's delayed feed (the world's /api/map/players: with `box`, the frames of that part of the world after
        `after`, whom it follows by `follow`, the rows changed after `since`, and with `roster` everyone's place; without,
        the roster and counts), or with [player] one character's panels as they were then (/api/map/player: skills, and
        worn and backpack unless kept private), as JSON bytes. Kept MAP_TTL and MAP_PLAYER_TTL by the question, asked by
        one thread at a time."""
        wid = int(q["world"]) if q.get("world", "").isdigit() else 0
        w = self.worlds.get(wid)
        if not w or not w.get("map"):
            return 404, b'{"error": "no such world"}'
        if player:
            name = q.get("name", "").strip()
            if not NAME.fullmatch(name):
                return 404, b'{"error": "No such player"}'
            url, cache = w["url"] + "/api/map/player?" + urlencode({"name": name.lower().replace(" ", "_")}), self.map_named
        else:
            ask = {}
            if "box" in q:
                follow = q.get("follow", "").strip()
                if not re.fullmatch(r"\d{1,5},\d{1,5},\d{1,5},\d{1,5}", q["box"]) or not all(q.get(k, "0").isdigit() for k in ("since", "after")) \
                        or follow and not NAME.fullmatch(follow):
                    return 400, b'{"error": "bad request"}'
                ask = {"box": q["box"], "after": q.get("after", "0"), "since": q.get("since", "0"), **({"follow": follow.lower()} if follow else {}),
                       **({"roster": "1"} if q.get("roster") else {})}
            url, cache = w["url"] + "/api/map/players" + ("?" + urlencode(ask) if ask else ""), self.maps

        def ask_world() -> tuple[int, bytes]:
            try:
                status, d = self.fetch(url)
                if self.map_hide and status == 200 and not player:
                    d = maphide.scrub(d)
            except Exception as e:  # down or restarting
                log.warning("world %s: map failed (%s)", wid, e)
                return 502, json.dumps({"error": f"{w['name']} not answering"}).encode()
            return (status if status in (200, 400, 404) else 502), json.dumps(d).encode()
        hit = cache.peek(url)
        if hit is None:
            with self.map_lock:
                hit = cache.get(url, ask_world)
        return hit

    def speedruns(self, q: dict[str, str]) -> tuple[int, dict]:
        """The Questing world's Standard boards as the game ranks them: every quest's record, with `quest` that quest's
        fastest runs (each account's best), or with `name` one runner's best of every quest and its place there. A run is
        said as its rank, runner, ticks and day."""
        w = next((w for w in self.worlds.values() if "speedruns" in w.get("boards", RANKED)), None)
        if not w:
            return 404, {"error": "no world runs speedruns"}
        quest, name = q.get("quest", "")[:64], q.get("name", "").strip()
        if name and not NAME.fullmatch(name):
            return 404, {"error": "No speedruns by that name"}
        url = w["url"] + ("/api/questing/runner?" + urlencode({"name": name}) if name
                          else "/api/questing/board?" + urlencode({"quest": quest, "limit": 50}) if quest else "/api/questing/records")
        try:
            status, d = self.ask(url)
        except Exception as e:
            log.warning("world %s: speedruns failed (%s)", w["id"], e)
            return 502, {"error": "Speedrun boards unavailable"}
        if status != 200:
            return (404, {"error": "No speedruns by that name" if name else "No such quest"}) if status in (400, 404) else (502, {"error": "Speedrun boards unavailable"})
        rows = [{k: r[k] for k in RUN if k in r} for r in d.get("records" if not (name or quest) else "runs", [])]
        return 200, {"world": w["id"], "quest": d.get("quest"), "tickMs": d.get("tickMs", 600), "rows": rows, **({"name": d["account"]} if name else {}),
                     **({"stale": True} if d.get("stale") else {})}

    def ladder(self, q: dict[str, str]) -> tuple[int, dict]:
        """The Ladder's tables from the asked world (the home world unless `world` says): each arena's entrants with
        their live ratings, season fits and declared model, harness and spend, with the anchor panel; a row's replay is a
        link to watch it on the map (/map?replay=) where the world kept one, a recent match's too. With them the League
        board's rows (`board`, ladder_board), the latest matches a pairing (`recent`, match_groups) and each tournament
        as its row says it (tournament_row)."""
        wid = int(q["world"]) if q.get("world", "").isdigit() else self.default_world()
        if wid not in self.worlds:
            return 404, {"error": "no such world"}
        try:
            status, d = self.ask(self.worlds[wid]["url"] + "/api/ladder")
        except Exception as e:
            log.warning("world %s: ladder failed (%s)", wid, e)
            return 502, {"error": f"{self.worlds[wid]['name']} not answering: Ladder unavailable until it is back"}
        if status != 200:
            return 502, {"error": "Ladder unavailable"}
        watch = lambda r: f"/map?{urlencode({'replay': r['replay'], 'world': wid})}" if r.get("replay") else None
        rl = latest_release(league_board(HERE / "league.json"))
        versions = release_versions()
        named = lambda r: {**r, "name": ladder_name(str(r.get("entrant", "")), str(r.get("name") or ""), versions.get(str((r.get("declared") or {}).get("model") or "")) or rl)}
        arenas = [{**a, "entrants": [{**named(r), "replay": watch(r)} for r in a.get("entrants", [])]} for a in d.get("arenas", [])]
        anchors = [named(x) for x in d.get("anchors", [])]
        matches = [{**m, "replay": watch(m)} for m in d.get("matches", [])]
        names = {entrant_of(str(r.get("entrant", ""))): r["name"] for a in arenas for r in a["entrants"] if r.get("name")}
        row = lambda t: tournament_row(t, lambda e, n: names.get(entrant_of(e)) or ladder_name(e, n, rl), wid)
        tours = d.get("tournaments") or {}
        tournaments = {**tours, **{k: [row(t) for t in tours.get(k) or []] for k in ("schedule", "running", "recent")}} if tours else tours
        return 200, {**d, "arenas": arenas, "anchors": anchors, "matches": matches, "board": ladder_board(arenas),
                     "recent": match_groups(matches, arenas, anchors), "tournaments": tournaments, "world": wid}

    # the Bench's fights kept for the map (`just bench record`'s runs, exported from the fixtures world that played them:
    # index.json, the Bench list's items, and <id>.json.gz a replay): the players' worlds keep none, so they are read here
    bench_kept: Path | None = None

    def league_replays(self, q: dict[str, str]) -> tuple[int, dict]:
        """A world's League replays as the map's Replays tab lists them (the world's /api/league/replays): `view` picks
        (on now, and those worth watching with why), ladder (brackets, its older name: a format's rated 1v1s and its
        tournaments with their rounds, `format` one Ladder ladder or every one, `tournament` one of them), bench (graded practice recordings) or bot (`name`'s picked replays, Bench runs and the bots rated near it).
        A world that runs no Ladder has the home's Ladder list, and `world` says whose it is.
        Kept like a ranking page, and the last answer stands while the world is down."""
        wid = int(q["world"]) if q.get("world", "").isdigit() else 0
        if not wid and q.get("tournament"):  # a link that names no world, as league_replay's
            answers = []
            for w in sorted(self.worlds, key=lambda w: w != self.default_world()):
                answers.append(self.league_replays({**q, "world": str(w)}))
                if answers[-1][1].get("bracket"):
                    return answers[-1]
            return max(answers, key=lambda a: a[0])
        wid = wid or self.default_world()
        view, name, tournament, fmt = q.get("view", "picks"), q.get("name", "").strip(), q.get("tournament", ""), q.get("format", "")
        if wid not in self.worlds:
            return 404, {"error": "no such world"}
        if (view not in REPLAY_VIEWS or (view == "bot" and not REPLAY_NAME.fullmatch(name)) or (tournament and not REPLAY_ID.fullmatch(tournament))
                or (fmt and not REPLAY_FORMAT.fullmatch(fmt))):
            return 400, {"error": "bad request"}
        ask = {"view": view, **({"name": name} if view == "bot" else {}), **({"tournament": tournament} if tournament else {}), **({"format": fmt} if fmt else {})}
        def with_examples(items):
            return [i for i in items if i.get("id") not in BASELINE_IDS] + list(BASELINE_ROWS.values())

        kept = self.bench_kept / "index.json" if view in ("bench", "picks", "bot") and self.bench_kept else None
        try:
            status, d = self.ask(self.worlds[wid]["url"] + "/api/league/replays?" + urlencode(ask))
        except Exception as e:
            log.warning("world %s: replays failed (%s)", wid, e)
            if view == "bench":
                return 200, {"live": [], "items": with_examples(json.loads(kept.read_text()) if kept and kept.is_file() else []), "world": wid}
            return 502, {"error": f"{self.worlds[wid]['name']} not answering: replays back when it is"}
        if view == "bench":
            rows = json.loads(kept.read_text()) if kept and kept.is_file() else d.get("items", []) if status == 200 else []
            return 200, {"live": d.get("live", []) if status == 200 else [], "items": with_examples(rows), "world": wid}
        if kept and kept.is_file() and status in (200, 404):
            runs = json.loads(kept.read_text())
            # Keep world events and ladder picks, but source every Bench link from the
            # same release as the Bench tab. Never mutate a cached world response.
            def current(items):
                return [i for i in items if not i.get("id", "").startswith("bench-")]

            if view == "picks":
                # every fight once, by the bot rated best at it among those recorded
                ratings = {(r["name"].split("/")[-1], task): x.get("rating") or 0
                           for r in league_board(HERE / "league.json")["rows"] for task, x in r.get("tasks", {}).items()}
                best = {}
                for i in sorted(runs, key=lambda i: (ratings.get((i.get("a"), i.get("arena")), 0), i.get("at", 0))):
                    best[i.get("arena")] = i
                order = task_order()
                featured = sorted(best.values(), key=lambda i: order.index(i.get("arena")) if i.get("arena") in order else len(order))
                d = {**d, "items": featured + current(d.get("items", []))}
            elif view == "bot" and d.get("bot"):
                bot = d["bot"]
                who = bot.get("name") or name
                d = {**d, "bot": {**bot, "picks": current(bot.get("picks", [])),
                                  "bench": [i for i in runs if i.get("a") == who]}}
        if status == 404:
            return 404, {"error": "No such bot" if view == "bot" else "Nothing to show yet"}
        if status != 200:
            return 502, {"error": "Replays unavailable"}
        if view in ("ladder", "brackets") and not tournament and wid != self.default_world() and not (d.get("tournaments") or d.get("items")):
            return self.league_replays({**q, "world": str(self.default_world())})
        return 200, {**d, "world": wid}

    def bench_fights(self) -> dict[tuple[str, str], tuple[str, float]]:
        """The Bench's fights kept on the default world: a replay's id and when it was played (ms) by whose bot it is (a
        board row's name after its lab, "gpt-6.2-sol@max": a recording's name takes no slash) and its task, the latest of
        each; none while the world is down."""
        status, d = self.league_replays({"view": "bench"})
        return {(i["a"], i["arena"]): (i["id"], i["at"]) for i in sorted(d["items"], key=lambda i: i["at"])} if status == 200 else {}

    def league_replay(self, q: dict[str, str]) -> tuple[int, bytes]:
        """One kept League replay (the world's /api/league/replay: the fight, and every tick its fighters as the feed drew
        them, with their kits when they changed), as gzipped JSON bytes, the world's own; kept here once the world had it,
        so a crowd watching one replay asks for it once. 404 for anything the world did not keep."""
        wid = int(q["world"]) if q.get("world", "").isdigit() else 0
        rid = q.get("id", "")
        if not wid:  # a link that names no world (the page asks with 0): each is asked, the home first
            answers = []
            for w in sorted(self.worlds, key=lambda w: w != self.default_world()):
                answers.append(self.league_replay({"world": str(w), "id": rid}))
                if answers[-1][0] == 200:
                    return answers[-1]
            return max(answers, key=lambda a: a[0])  # a world that does not answer may be the one that kept it
        if wid not in self.worlds or not REPLAY_ID.fullmatch(rid):
            return 404, b'{"error": "no such replay"}'
        if rid in BASELINE_IDS:
            return 200, (BASELINES / f"{rid}.json.gz").read_bytes()
        if self.bench_kept and (kept := self.bench_kept / f"{rid}.json.gz").is_file():
            return 200, kept.read_bytes()
        url = self.worlds[wid]["url"] + "/api/league/replay?" + urlencode({"id": rid})
        hit = self.replays.peek(url)
        if hit is not None:
            return 200, hit
        try:
            status, body = self.fetch_gz(url)
        except Exception as e:
            log.warning("world %s: replay failed (%s)", wid, e)
            return 502, json.dumps({"error": f"{self.worlds[wid]['name']} not answering: replay back when it is"}).encode()
        if status != 200:
            return (404, b'{"error": "no such replay"}') if status == 404 else (502, b'{"error": "Replay unavailable"}')
        self.replays.put(url, body)
        return 200, body

    def status(self) -> dict:
        """The host's status file (deploy/host/monitor.py): `updating`, until when a ship restarts the worlds (epoch
        seconds; 0 none), and `incidents`, [{world, since, text}]. Kept 10 s; none, or unreadable, is no news."""
        def read() -> dict:
            try:
                d = json.loads(self.status_file.read_text()) if self.status_file else {}
            except (OSError, ValueError):
                return {}
            return d if isinstance(d, dict) else {}
        return self.statuses.get("status", read)

    def shipping(self) -> bool:
        """Whether a ship is restarting the worlds now (the status file's `updating`, an hour at most)."""
        until = self.status().get("updating") or 0
        return isinstance(until, (int, float)) and self.now() < until <= self.now() + SHIP_KEPT

    def world_list(self) -> list[dict]:
        """Each listed world: its name, what it is, the boards it keeps, whether it answers, how many people play there
        now (`players`: its characters) and who plays by kind (`kinds`: humans, ai, rl, bots). `status` is online,
        updating (its update timer runs, or it is down while a ship restarts the worlds) or offline."""
        def one(w: dict) -> dict:
            row = {"id": w["id"], "number": w.get("number", w["id"]), "name": w["name"], "about": w.get("about", ""), "boards": w.get("boards", RANKED), "online": False, "players": 0,
                   "kinds": dict.fromkeys(KINDS, 0), "status": "offline"}
            try:
                _, d = self.fetch(w["url"] + "/api/world")
                a = d.get("actors") or {}
                row.update(online=True, players=int(d.get("players", 0)), status="updating" if d.get("updating") else "online",
                           kinds={k: int(a.get(k, 0)) for k in KINDS})
                if event := holiday(d.get("event")):
                    row["event"] = event
                if d.get("tickMs"):
                    row["tickMs"] = int(d["tickMs"])  # the world's tick: the map walks its players at that pace
            except Exception as e:  # down or restarting: listed as offline, or as updating while a ship runs
                log.warning("world %s: no answer (%s)", w["id"], e)
                if self.shipping():
                    row["status"] = "updating"
            return row
        return self.counts.get("worlds", lambda: [one(w) for w in self.worlds.values()])

    def incidents(self) -> list[dict]:
        """The status file's current incidents, each as {world (its name, or ""), since, text}; none while a ship runs (its
        restarts are the ship's, said as updating)."""
        if self.shipping():
            return []
        out = []
        for i in self.status().get("incidents") or []:
            if not isinstance(i, dict) or not i.get("text"):
                continue
            w = self.worlds.get(i.get("world")) if isinstance(i.get("world"), int) else None
            out.append({"world": w["name"] if w else "", "since": int(i.get("since") or 0), "text": str(i["text"])[:200]})
        return out

    def ai_worlds(self) -> list[dict]:
        """The listed worlds where a player's own AI may play (the config's `mcp`: their /mcp as the internet reaches it)."""
        return [w for w in self.worlds.values() if w.get("mcp")]

    def ai_home(self) -> dict | None:
        """The one address a player's AI connects to: the account home's /mcp where it takes players' AIs, else the first
        world that does. An account's token works on every world of the group, and a call for a character on another
        world is carried there (platform.agent's world_agents), so the visitor never picks a world."""
        worlds = self.ai_worlds()
        return next((w for w in worlds if w.get("home")), next(iter(worlds), None))

    def tools(self) -> list[dict]:
        """What a player's AI may call ({name, about, looks}), as a world's /mcp/tools lists PlayerMcp's allowlist; empty
        while no world answers."""
        w = self.ai_home() or self.worlds.get(self.default_world())
        if not w:
            return []

        def ask() -> list[dict]:  # a silent world's empty list is kept too, so no page waits on it again for a while
            try:
                status, d = self.fetch(w["url"] + "/mcp/tools")
            except Exception as e:
                log.warning("world %s: no tool list (%s)", w["id"], e)
                return []
            return [{k: t[k] for k in ("name", "about", "looks", "description", "input", "world") if k in t} for t in d.get("tools", [])] if status == 200 else []
        return self.catalogue.get("tools", ask)

    def hiscores(self, q: dict[str, str]) -> tuple[int, dict]:
        """One page of a ranking from the asked world's table; only the known parameters are passed on."""
        wid = int(q["world"]) if q.get("world", "").isdigit() else self.default_world()
        if wid not in self.worlds or "skills" not in self.worlds[wid].get("boards", RANKED):
            return 404, {"error": "no such world"}
        params = {k: q[k][:40] for k in ("skill", "who", "page", "name") if q.get(k)}
        url = self.worlds[wid]["url"] + "/api/hiscores/table?" + urlencode(params)
        try:
            status, d = self.ask(url)
        except Exception as e:
            log.warning("world %s: hiscores failed (%s)", wid, e)
            return 502, {"error": f"{self.worlds[wid]['name']} not answering: hiscores unavailable until it is back"}
        return status, {**d, "world": wid}

    def player(self, q: dict[str, str]) -> tuple[int, dict]:
        """A character's page from the asked world: its skills and ranks, wealth with its top slots, boss kills,
        collection log and quest speedruns (the world says only what a hiscores page may). A character ranked nowhere
        but on the speedrun boards has those alone."""
        wid = int(q["world"]) if q.get("world", "").isdigit() else self.default_world()
        if wid not in self.worlds or "skills" not in self.worlds[wid].get("boards", RANKED):
            return 404, {"error": "no such world"}
        name = q.get("name", "").strip()
        if not NAME.fullmatch(name):
            return 404, {"error": "No such player"}
        url = self.worlds[wid]["url"] + "/api/hiscores/player?" + urlencode({"name": name})
        try:
            status, d = self.ask(url)
        except Exception as e:
            log.warning("world %s: player failed (%s)", wid, e)
            return 502, {"error": f"{self.worlds[wid]['name']} not answering: hiscores unavailable until it is back"}
        if status in (400, 404):
            ran, runs = self.speedruns({"name": name})
            return (200, {"name": runs["name"], "world": runs["world"], "tickMs": runs["tickMs"], "speedruns": runs["rows"]}) if ran == 200 \
                else (404, {"error": "No such player", "world": wid})
        return (200, {**d, "world": wid}) if status == 200 else (502, {"error": "Hiscores unavailable"})

    def downloads(self) -> dict:
        """What a visitor can download: the client's build as the last ship placed it."""
        def ask() -> dict:
            out: dict = {"build": None, "shipped": None, "platforms": []}
            if self.worlds:
                try:
                    status, d = self.fetch(self.worlds[self.default_world()]["url"] + "/api/client/version")
                    if status == 200:
                        out.update(build=d.get("build"), shipped=d.get("shipped"))
                        have = d.get("downloads") or {}
                        out["platforms"] = [{"key": k, "name": n, "url": self.zips.format(build=d.get("build"), file=have[k].get("file"), key=k),
                                             "size": have[k]["size"], "sha256": have[k].get("sha256")} for k, n in DOWNLOADS.items() if k in have and self.zips]
                except Exception as e:
                    log.warning("downloads: no answer (%s)", e)
            return out
        return self.client.get("downloads", ask)

    def name(self, name: str, address: str) -> tuple[int, dict]:
        if not self.token or not self.signup_url:
            return 503, {"error": "closed"}
        if not self.asks.allow(address):
            return 429, {"error": "limit"}
        try:
            return self.fetch(f"{self.signup_url}/api/signup/name?" + urlencode({"name": name[:40], "address": address}), {"X-Signup-Token": self.token})
        except Exception as e:
            log.warning("name check failed (%s)", e)
            return 502, {"error": "unavailable"}

    def human(self, token: str, address: str) -> bool:
        """Whether Cloudflare takes [token] as this visitor's solved Turnstile challenge; true when the challenge is off.
        Cloudflare not answering is a no: the signup is refused rather than let through unchecked."""
        if not self.turnstile[1]:
            return True
        if not token or len(token) > 2048:
            return False
        body = json.dumps({"secret": self.turnstile[1], "response": token, "remoteip": address}).encode()
        try:
            _, d = self.fetch(TURNSTILE_VERIFY, {"Content-Type": "application/json"}, body)
        except Exception as e:
            log.warning("turnstile: Cloudflare did not answer (%s)", e)
            return False
        return d.get("success") is True

    def signup(self, name: str, password: str, address: str, email: str = "", turnstile: str = "") -> tuple[int, dict]:
        """Passes a signup to the worlds' account home with the visitor's address; the world applies the game's rules.
        An email is optional and only passed on when it looks like one; the world keeps it for password recovery. With
        the challenge on, the visitor's Turnstile token is checked with Cloudflare first ([human])."""
        if not self.token or not self.signup_url:
            return 503, {"error": "closed"}
        email = email.strip()
        if email and not email_ok(email):
            return 400, {"error": "email"}
        if not self.signups.allow(address):
            return 429, {"error": "limit"}
        if not self.human(turnstile, address):
            return 403, {"error": "challenge"}
        body = json.dumps({"name": name[:40], "password": password[:254], "address": address, **({"email": email} if email else {})}).encode()
        try:
            status, d = self.fetch(self.signup_url + "/api/signup", {"X-Signup-Token": self.token, "Content-Type": "application/json"}, body)
        except Exception as e:
            log.warning("signup failed (%s)", e)
            return 502, {"error": "unavailable"}
        if status == 403 and d.get("error") == "forbidden":  # this server's token is not the world's: the operator's to fix
            log.error("signup: the world refused this server's token")
            return 503, {"error": "closed"}
        self.deliver(d.pop("mail", None), address)
        return status, d

    def account(self, action: str, b: dict, address: str, session: str = "", computer: str = "", device: str = "") -> tuple[int, dict]:
        """An Account, Forgot or Reset page's action, passed to the account home with the visitor's address. What the
        world wants mailed is sent from here and taken out of the answer; a reset request is answered the same whether
        or not anything was mailed. A mailed link needs a sender: without one those actions are closed. [session] is
        the sign-in cookie's: passed on for the actions it stands in for the password in, and a login's new one is the
        answer's `session` (the handler moves it into the cookie, never the page). [computer] is this browser's token,
        a new one the answer's `computer` in the same way, and [device] what its sign-in is listed as."""
        if not self.token or not self.signup_url or (action in ("forgot", "link", "reset") and not self.mail.on):
            return 503, {"error": "closed"}
        if not self.accounts.allow(address):
            return 429, {"error": "limit"}
        fields = {k: str(b.get(k) or "")[:254] for k in ACTIONS[action]}
        if action in SESSION_ACTIONS and session:
            fields["session"] = session[:64]
        if action in COMPUTER_ACTIONS:
            fields.update(computer=computer[:64], device=device)
        body = json.dumps({**fields, "address": address}).encode()
        try:
            status, d = self.fetch(f"{self.signup_url}/api/account/{action}", {"X-Signup-Token": self.token, "Content-Type": "application/json"}, body)
        except Exception as e:
            log.warning("account %s failed (%s)", action, e)
            return 502, {"error": "unavailable"}
        if status == 403 and d.get("error") == "forbidden":  # the world's own refusal of this server's token, not a reason
            log.error("account: the world refused this server's token")
            return 503, {"error": "closed"}
        self.deliver(d.pop("mail", None), address)
        if action == "totp_begin" and status == 200:  # the key as an app's camera reads it: its address without what every app takes for granted
            d["qr"] = qr.svg(str(d.get("uri") or "").split("&algorithm=")[0])
        return (200, {"ok": True}) if action == "forgot" and status == 200 else (status, d)

    def staff(self, action: str, b: dict, address: str, session: str, device: str = "") -> tuple[int, dict]:
        """A staff portal action, asked of the world `world` names (a listed one; else the account home) with the
        sign-in's session and the visitor's address. Only the action's fields go, each a plain value: text (cut to 255),
        a number, true/false, or a dial table of those. `me` also lists the worlds the portal can pick. An account's
        actions and two-factor's go to the account home ([STAFF_HOME]); a reset link the world wants mailed is sent from
        here and never reaches the page. A passkey's actions carry this site's own address, the one a passkey answers for,
        and [device], what a new one is listed as; signing in with one takes no session and answers one."""
        if not self.token or not self.signup_url:
            return 503, {"error": "closed"}
        if not session and action not in PASSKEY_ENTER:
            return 401, {"error": "session"}
        if not self.staffing.allow(address):
            return 429, {"error": "limit"}
        if action == "reset" and not self.mail.on:
            return 400, {"error": "refused", "why": "No mail sender: reset link cannot be mailed."}
        if action == "capacity" and not self.hostagent:
            return 503, {"error": "refused", "why": "No host agent: worlds are added with just world add and just up."}
        if action == "capacity" and (why := capacity_refusal(b)):
            return 400, {"error": "refused", "why": why}

        def plain(v):
            if isinstance(v, (bool, int, float)):
                return v
            if isinstance(v, str):
                return v[:2048 if action.startswith("passkey_") else 255]
            if isinstance(v, dict):
                return {str(k)[:64]: x for k, x in list(v.items())[:200] if isinstance(x, (bool, int, float))}
            return None
        world = self.worlds.get(b.get("world")) if isinstance(b.get("world"), int) else None
        url = world["url"] if world and action not in STAFF_HOME else self.signup_url
        body = {k: plain(b[k]) for k in STAFF[action] if k in b}
        if action.startswith("passkey_"):
            body.update(site=self.site_url, device=device)
        try:
            status, d = self.fetch(f"{url}/api/staff/{action}", {"X-Signup-Token": self.token, "Content-Type": "application/json"},
                                   json.dumps({**body, "session": session[:64], "address": address}).encode())
        except Exception as e:
            log.warning("staff %s failed (%s)", action, e)
            return 502, {"error": "unavailable"}
        if status == 403 and d.get("error") == "forbidden":
            log.error("staff: the world refused this server's token")
            return 503, {"error": "closed"}
        self.deliver(d.pop("mail", None), address, staff=True)
        if action == "capacity" and status == 200 and d.get("ok"):
            return self.capacity(b)
        if action == "me" and status == 200:
            d["worlds"] = [{"id": i, "number": w.get("number", i), "name": w["name"], "home": bool(w.get("home"))} for i, w in self.worlds.items()]
        return status, d

    def capacity(self, b: dict) -> tuple[int, dict]:
        """The host agent's operation, asked only after the account home said the owner may and logged it."""
        op = b["op"]
        request = {"op": op, **({"role": b["role"], "preset": b["preset"]} if op == "add" else {"world": b["target"]} if op != "list" else {})}
        try:
            d = self.hostagent(request)
        except Exception as e:
            log.warning("capacity %s failed (%s)", op, e)
            return 502, {"error": "refused", "why": "Host agent not answering."}
        if d.get("error") == "token":
            log.error("capacity: the host agent refused this server's token")
            return 503, {"error": "closed"}
        return (200, d) if d.get("ok") else (400, {"error": "refused", "why": str(d.get("why") or "Host agent refused.")})

    def is_staff(self, session: str, address: str) -> bool:
        """Whether the sign-in is a staff account's, as the account home says it (asked once in STAFF_SEEN a sign-in).
        Only for showing the way to /admin: the world reads the role itself on every action there. A sign-in that
        still owes its code or its passkey is staff's too."""
        if not session:
            return False

        def ask() -> bool:
            status, d = self.staff("me", {}, address, session)
            return status == 200 or d.get("error") in ("code", "passkey_due")
        return self.staffed.get(session[:64], ask)

    def deliver(self, mails, address: str = "", staff: bool = False) -> threading.Thread | None:
        """Sends what the world listed ({to, kind, name, token?}) on a thread of its own, so the visitor's answer never
        waits on the mail server (nor shows by its time whether there was mail to send). [address] is the visitor who
        caused it, [staff] whether staff did (the sender's caps: mailcaps.py)."""
        todo = [m for m in (mails or [])[:12] if isinstance(m, dict) and m.get("kind") in MAILS and recipient(m.get("to"))]
        if not todo or not self.mail.on:
            return None
        todo = mailcaps.gate(getattr(self.mail, "caps", None), getattr(self.mail, "backend", ""), todo, address, staff)

        def allow(m: dict) -> bool:  # a confirmation spends the confirmations' share, anything else the rest
            inbox, day = (self.confirm_inbox, self.confirms) if m["kind"] == "confirm" else (self.inbox, self.outgoing)
            return inbox.allow(recipient(m["to"])) and day.allow("")
        capped = [m for m in todo if not allow(m)]
        for m in capped:  # the operator's to read: an address mailed too often, or the day's mail spent
            log.warning("mail %s to %s not sent: past the day's cap", m["kind"], m["to"])
        todo = [m for m in todo if m not in capped]
        if not todo:
            return None

        def send() -> None:
            for m in todo:
                subject, text = MAILS[m["kind"]]
                name = str(m.get("name") or "").replace("_", " ").title()
                if not self.ai_play:
                    text = text.replace(" and connected AI", "")
                try:
                    self.mail.send(m["to"], subject.format(brand=self.brand), text.format(name=name, site=self.site_url, token=m.get("token", ""), when=day(m.get("when"))))
                except Exception as e:  # the mail server's trouble is the operator's to read, never the visitor's
                    log.error("mail %s to %s failed (%s)", m["kind"], m["to"], e)
        t = threading.Thread(target=send, daemon=True)
        t.start()
        return t


def capacity_refusal(b: dict) -> str:
    """Why a Capacity request is not passed on, or "": an operation the agent has and names of its patterns only."""
    op = b.get("op")
    if op not in CAPACITY_OPS:
        return "No such operation."
    if op == "add" and not all(isinstance(b.get(k), str) and WORD.fullmatch(b[k]) for k in ("role", "preset")):
        return "A role and a preset are names of letters."
    if op in ("stop", "start", "remove") and not (isinstance(b.get("target"), str) and ADDED_WORLD.fullmatch(b["target"])):
        return "Only a world this page added is stopped, started or removed here."
    return ""


def day(ms) -> str:
    """A time the world says in ms as a mail names it: "Saturday 19 December, 14:05 UTC"."""
    return f"{datetime.fromtimestamp(ms / 1000, UTC):%A %-d %B, %H:%M} UTC" if isinstance(ms, (int, float)) else ""


def browser(agent: str) -> str:
    """What a sign-in's browser is listed as, from its User-Agent: "Firefox on Windows"; never the line itself."""
    name = next((n for mark, n in (("Edg", "Edge"), ("OPR/", "Opera"), ("Firefox/", "Firefox"), ("FxiOS", "Firefox"), ("Chrome/", "Chrome"), ("CriOS", "Chrome"), ("Safari/", "Safari")) if mark in agent), "A browser")
    system = next((n for mark, n in (("iPhone", "iPhone"), ("iPad", "iPad"), ("Android", "Android"), ("Windows", "Windows"), ("Mac OS X", "a Mac"), ("CrOS", "a Chromebook"), ("Linux", "Linux")) if mark in agent), "")
    return f"{name} on {system}" if system else name


def email_ok(address: str) -> bool:
    """Whether [address] is one plain address the site may keep and mail ([EMAIL], at most 254 characters)."""
    return len(address) <= 254 and bool(EMAIL.fullmatch(address))


def recipient(to) -> str:
    """The one address [to] is, as the mail server will read it, lower case: the key the per-address caps count; ""
    for anything that is not exactly one plain address."""
    to = str(to or "")
    found = getaddresses([to])
    return found[0][1].lower() if email_ok(to) and len(found) == 1 and found[0][1] == to else ""


def grouped(ip: ipaddress.IPv4Address | ipaddress.IPv6Address) -> str:
    """[ip] as the per-address limits count it (the world's LoginGuard.net): an IPv4 address itself, an IPv6 one its
    /64, one subscriber's usual block, so stepping through the block steps past no limit."""
    if ip.version == 4:
        return str(ip)
    if ip.ipv4_mapped:
        return str(ip.ipv4_mapped)
    return str(ipaddress.IPv6Network((int(ip) >> 64 << 64, 64)))


def client_address(peer: str, forwarded: str | None) -> str:
    """The visitor's address as the limits count it ([grouped]): the socket's peer, or the last hop a proxy on a
    private network (Caddy) names for it. A visitor who connects directly cannot claim another address."""
    try:
        ip = ipaddress.ip_address(peer)
    except (ValueError, TypeError):
        return peer
    last = (forwarded or "").split(",")[-1].strip()
    if last and any(ip in n for n in PROXY_NETS):
        try:
            return grouped(ipaddress.ip_address(last))
        except ValueError:
            pass
    return grouped(ip)


def ai_form(text: str, ai_play: bool, name: str = "ai") -> str:
    """[text] in its form for AI play on or off: what is between <!--ai--> and <!--/ai--> is AI play's and goes while it
    is off, what is between <!--noai--> and <!--/noai--> is the page's word for it then and goes while it is on. The
    browser client's words go the same way, by [name] play."""
    gone, kept = ("no" + name, name) if ai_play else (name, "no" + name)
    text = re.sub(rf"<!--{gone}-->.*?<!--/{gone}-->", "", text, flags=re.S)
    return text.replace(f"<!--{kept}-->", "").replace(f"<!--/{kept}-->", "")


def unlinked(text: str, hidden: tuple) -> str:
    """[text] without its links to the [hidden] pages."""
    for h in hidden:
        text = re.sub(r'<a [^>]*href="' + re.escape(h) + r'"[^>]*>.*?</a>', "", text, flags=re.S)
    return text


def reel(url: str, name: str) -> str:
    """A reel's player: the film the config names, else the site's own (static/reel/<name>.mp4 and its poster)."""
    if url:
        return f'<video class="reel" controls preload="metadata" playsinline src="{html.escape(url)}"></video>'
    return f'<video class="reel" controls preload="none" playsinline poster="/static/reel/{name}-poster.jpg" src="/static/reel/{name}.mp4"></video>'


def release_versions() -> dict[str, str]:
    """research/rl/league/releases.json, the releases' own list ({"<run>/<update>": "1.11.0"}), by checkpoint name
    ("<run>-<update>", as the board and index.json name them): a release shows before the board's next refit."""
    found = next((p for p in RELEASES if p.is_file()), None)
    try:
        return {k.replace("/", "-"): v for k, v in json.loads(found.read_text()).items()} if found else {}
    except (OSError, ValueError, AttributeError):
        return {}


def released(root: Path | None, board: dict) -> str:
    """The RL model page's releases, newest first (each row its age, data-age: the page's Latest shows the five
    newest): each of our released checkpoints (the board's `releases`) by version,
    its run, its Bench mean where the board rated it (only the latest is; the column sorts) and, for one whose files the site serves (the release directory's
    index.json, research/rl/rs_rl/release.py), its download with size and licence, card, scores and sums; the card,
    scores and sums are /research/view pages, the file the proxy's."""
    try:
        models = {m["name"]: m for m in json.loads((root / "index.json").read_text())["models"] if (root / m["file"]).is_file()}
    except (OSError, ValueError, KeyError, TypeError):
        models = {}
    versions = {**{n: "" for n in models}, **board.get("releases", {}), **release_versions()}
    if not versions:
        return '<p class="dim">No release yet.</p>'
    e, at, view = html.escape, "/research/files/", "/research/view/"
    rated = {r["name"]: r for r in board.get("rows", []) if r.get("kind") == "reference"}
    order = sorted(versions, key=lambda n: [int(x) for x in versions[n].split(".") if x.isdigit()], reverse=True)
    newest = next((n for n in order if n in models), None)

    def files(m: dict) -> str:
        return (f'<div class="release-links"><a href="{at}{e(m["file"])}" download>Download <small>{m["bytes"] / 1048576:.1f} MB</small></a>'
                f'<a href="{view}{e(m["card"])}">Model card</a><a href="{view}{e(m["benchmark"])}">Scores</a></div>')
    mean = lambda n: (f'<td data-v="{rated[n]["headline"]:.1f}">{round(rated[n]["headline"])}</td>' if n in rated
                      else f'<td class="dim" data-tip>{tip("Not on this Bench", "No result for this checkpoint.")}-</td>')
    rows = "".join(
        f'<tr{' id="model"' if n == newest else ""} data-age="{i}"><th scope="row">{logo({"kind": "reference"})}{f"RL v{e(versions[n])}" if versions[n] else "RL"}</th>'
        f'<td><code>{e(n)}</code></td>{mean(n)}<td class="wrap">{files(models[n]) if n in models else "-"}</td></tr>'
        for i, n in enumerate(order))
    featured = ""
    if newest:
        m = models[newest]
        label = f'RL v{e(versions[newest])}' if versions[newest] else 'latest model'
        featured = (f'<div class="release-feature"><a class="btn quiet" href="{at}{e(m["file"])}" download="{e(Path(m["file"]).name)}">'
                    f'Download {label} · {m["bytes"] / 1048576:.1f} MB</a>'
                    f'<a href="{view}SHA256SUMS">Checksums</a><a href="{view}LICENSE-weights.txt">{e(m["licence"])}</a></div>')
    return (featured + '<div class="scroll"><table class="results releases"><thead><tr><th scope="col">Release</th><th scope="col">Checkpoint</th>'
            f'<th scope="col" data-sort>Bench mean</th><th scope="col">Files</th></tr></thead><tbody>{rows}</tbody></table></div>')


def inline(text: str) -> str:
    """One line of markdown as HTML: escaped, then `code`, **bold** and [links](url)."""
    parts = re.split(r"(`[^`]+`)", text)
    out = []
    for i, p in enumerate(parts):
        if i % 2:
            out.append(f"<code>{html.escape(p[1:-1])}</code>")
            continue
        p = re.sub(r"\*\*(.+?)\*\*", r"<b>\1</b>", html.escape(p, quote=False))
        out.append(re.sub(r"\[([^\]]+)\]\((https?://[^)\s]+)\)", lambda m: f'<a href="{html.escape(m[2])}">{m[1]}</a>', p))
    return "".join(out)


def markdown(text: str) -> str:
    """The model card as HTML: headings, paragraphs, lists, fenced code and tables (all a card holds; research/rl/rs_rl/release.py)."""
    out, lines, i = [], text.splitlines(), 0
    while i < len(lines):
        line = lines[i]
        if line.startswith("```"):
            j = next((k for k in range(i + 1, len(lines)) if lines[k].startswith("```")), len(lines))
            out.append("<pre>" + html.escape("\n".join(lines[i + 1:j])) + "</pre>")
            i = j + 1
        elif m := re.match(r"(#{1,4}) (.*)", line):
            n = min(len(m[1]) + 1, 4)  # the page's title is its h1
            out.append(f"<h{n}>{inline(m[2])}</h{n}>")
            i += 1
        elif line.startswith("|"):
            rows = []
            while i < len(lines) and lines[i].startswith("|"):
                if not re.fullmatch(r"[|\s:]*-[|\s:-]*", lines[i]):  # the line under the head
                    rows.append([c.strip() for c in lines[i].strip().strip("|").split("|")])
                i += 1
            head = "".join(f"<th>{inline(c)}</th>" for c in rows[0]) if any(rows[0]) else ""
            out.append('<div class="wide"><table class="doc">' + (f"<thead><tr>{head}</tr></thead>" if head else "") + "<tbody>"
                       + "".join("<tr>" + "".join(f"<td>{inline(c)}</td>" for c in r) + "</tr>" for r in rows[1:]) + "</tbody></table></div>")
        elif re.match(r"[-*] ", line):
            items = []
            while i < len(lines) and re.match(r"[-*] ", lines[i]):
                item = [lines[i][2:]]
                i += 1
                while i < len(lines) and lines[i].startswith("  ") and lines[i].strip():  # an item's next lines
                    item.append(lines[i].strip())
                    i += 1
                items.append(f"<li>{inline(' '.join(item))}</li>")
            out.append("<ul>" + "".join(items) + "</ul>")
        elif line.strip():
            j = i
            while j < len(lines) and lines[j].strip() and not re.match(r"(```|#{1,4} |\||[-*] )", lines[j]):
                j += 1
            out.append("<p>" + inline(" ".join(lines[i:max(j, i + 1)])) + "</p>")
            i = max(j, i + 1)
        else:
            i += 1
    return "".join(out)


def research_view(root: Path | None, rel: str) -> tuple[str, str] | None:
    """A released file as a page (title, body): the card's markdown, the scores as a table, the sums and the licence;
    each with a link to the raw file. None for a file that is not there or not one of these."""
    if not root:
        return None
    f = (root / rel).resolve()
    if root.resolve() not in f.parents or not f.is_file():
        return None
    e, text = html.escape, f.read_text(errors="replace")
    if f.suffix == ".md":
        title, body = (text.splitlines() or [""])[0].lstrip("# ") or f.stem, markdown(text)
    elif rel.startswith("benchmark/") and f.suffix == ".json":
        d = json.loads(text)
        num = lambda v: f"{v:,.3f}".rstrip("0").rstrip(".") if abs(v) < 100 else f"{v:,.0f}"
        rows = "".join(
            f"<tr><td>{e(SCORES.get(t, (t, ''))[0])}</td><td class=\"n\">{num(s['value'])}</td>"
            f"<td class=\"n\">{'[' + num(s['low']) + ', ' + num(s['high']) + ']' if 'low' in s else ''}</td><td class=\"dim\">{e(SCORES.get(t, ('', ''))[1])}</td></tr>"
            for t, s in d.get("scores", {}).items())
        title = f"{d.get('model', f.stem)}: scores"
        body = (f"<h1>{e(title)}</h1><p>From <code>{e(d.get('source', ''))}</code>, {e(d.get('date', ''))}; {e(d.get('interval', '95%'))} intervals.</p>"
                f'<div class="wide"><table class="doc"><thead><tr><th>Task</th><th>Score</th><th>Interval</th><th>Measure</th></tr></thead><tbody>{rows}</tbody></table></div>'
                f"<details class=\"how\"><summary>How it was read</summary><p>{e(d.get('method', ''))}</p></details>")
    elif f.name == "SHA256SUMS":
        rows = "".join(f"<tr><td><code>{e(p)}</code></td><td><code>{e(h)}</code></td></tr>"
                       for h, _, p in (line.partition("  ") for line in text.splitlines() if line.strip()))
        title = "Checksums"
        body = (f"<h1>{title}</h1><p>Check a download with <code>sha256sum -c SHA256SUMS</code> in the folder that holds it.</p>"
                f'<div class="wide"><table class="doc"><thead><tr><th>File</th><th>sha256</th></tr></thead><tbody>{rows}</tbody></table></div>')
    elif f.suffix == ".txt":
        title, body = "Weights licence", f"<h1>Weights licence</h1><pre>{e(text)}</pre>"
    else:
        return None
    raw = f'<p class="dim"><a href="/rl#model">Back to model</a> · <a href="/research/files/{e(rel)}" download>raw</a></p>'
    return title, f'<section class="panel prose doc">{raw}{body}</section>'


def short(text: str) -> str:
    """A tool description's opening clause, its parentheticals dropped: the descriptions are written for models and open
    with what the tool does, so the page shows that whole rather than a cut. A heading-like opener ("Grand Exchange:")
    keeps its next clause."""
    text = re.sub(r"\s*\([^()]*\)", "", text)
    parts = re.split(r"(?<=[^.]{6})([.:;])(?:\s|$)", text)
    lead = parts[0].strip()
    if len(lead) < 25 and len(parts) > 2 and parts[1] == ":" and parts[2].strip():
        lead = f"{lead}: {parts[2].strip()}"
    if "(" in lead:  # a parenthetical the clause cut through: the clause before it
        lead = lead[:lead.index("(")].rsplit(", ", 1)[0].rstrip()
    return lead if lead.endswith((".", "?", "!")) else lead + "."


def tool_list(tools: list[dict]) -> str:
    """The AI page's list of what a player's AI may call: the tools that only look, then those that act."""
    e = html.escape
    if not tools:
        return '<p class="dim">The tool list is temporarily unavailable. Refresh to try again.</p>'

    def group(title: str, note: str, part: list[dict]) -> str:
        items = "".join(f'<li><code>{e(t["name"])}</code><span>{e(short(t.get("about", "")))}</span></li>' for t in part)
        return f'<details class="entry-guide"><summary>{title} <span class="dim">({len(part)})</span></summary><p class="dim">{note}</p><ul class="tools">{items}</ul></details>'
    return (group("Look and advise", "Inspect the world and get advice while you play.", [t for t in tools if t.get("looks")])
            + group("Play", "Move, interact and work toward a goal with your character.", [t for t in tools if not t.get("looks")]))


def entrant_of(id_: str) -> str:
    """The entrant a version's id is of ("<account>/<name>@<v>" -> "<account>/<name>"); an anchor's id is its own."""
    return id_.rsplit("@", 1)[0] if "/" in id_ else id_


def ladder_name(entrant: str, name: str, rl: str) -> str:
    """What the pages call an Open ladder entrant: the scripted anchor the Baseline, the model anchor our latest release
    (RL v<version>, [rl]: the version of the checkpoint it plays, else the latest), a Bench bot ("<model>@<effort>") its model's name and effort; anyone else by their own name."""
    if entrant == "anchor:scripted":
        return "Baseline"
    if entrant == "anchor:model":
        return f"RL v{rl}" if rl else "RL"
    if re.fullmatch(r"[^@\s/]+@\w+", name):
        model, effort = name.split("@")
        return f"{short_title(model_title(model))} {effort}"
    return name


def tournament_row(t: dict, name: Callable[[str, str], str], world: int) -> dict:
    """A tournament as the Open ladder lists it: `title` its number and short format ("Tournament #12 · Tribrid kits",
    one played with no number "Exhibition · Tribrid kits", one not started yet its format alone), its `winner` by the name the tables use ([name]: an entrant id and its seat's
    name), the coins its pot paid out (`paid_total`, 0 for a house tournament) and its whole-bracket `replay` on the map
    where any of its rounds kept one."""
    fmt = t.get("format") or t.get("about") or ""
    winner = t.get("winner")
    placed = t.get("placed") or []
    replay = f"/map?{urlencode({'tournament': t['id'], 'world': world})}" if any(m.get("replay") for m in t.get("matches") or []) and t.get("id") else None
    return {**t, "title": f"Tournament #{t['no']} · {fmt}" if t.get("no") else f"Exhibition · {fmt}" if t.get("state") in ("running", "done") else fmt,
            "winner": name(str(winner), str(placed[0] if placed else "")) if winner else None,
            "paid_total": sum((t.get("paid") or {}).values()), "replay": replay}


def shown_entrant(entrant: str, names: dict[str, str]) -> str:
    """What an entrant ("<account>/<name>", or an anchor's id) is called: its name on the tables, else its id without the account."""
    return names.get(entrant) or entrant.split("/", 1)[-1]


def ladder_board(arenas: list[dict]) -> list[dict]:
    """The Ladder's rows for the League board: one an entrant, whatever its versions (on a ladder, the row with the most
    matches, the latest version on a tie, as the world's table keeps it), with its Duel kits rating and its own-kit rating
    (the mean over the own-kit ladders it is rated on), each with its 95% range (1.96 deviations), and their mean as its
    rating. Only the tasks it is rated on are in its row, so a view of these rows has those columns alone."""
    def one(entrants: list[dict]) -> dict[str, dict]:
        best: dict[str, dict] = {}
        for r in entrants:
            k = entrant_of(str(r.get("entrant", "")))
            if r.get("rating") is not None and (k not in best or (r.get("matches", 0), r.get("version") or 0) > (best[k].get("matches", 0), best[k].get("version") or 0)):
                best[k] = r
        return best
    kits = one(next((a["entrants"] for a in arenas if a.get("arena") == "duel-kits"), []))
    own: dict[str, list[dict]] = {}
    for a in arenas:
        if str(a.get("arena", "")).startswith(OWN_KIT + "/"):
            for k, r in one(a.get("entrants", [])).items():
                own.setdefault(k, []).append(r)
    rated = lambda rs: {"rating": sum(r["rating"] for r in rs) / len(rs), "lo": sum(r["rating"] - 1.96 * (r.get("rd") or 0) for r in rs) / len(rs),
                        "hi": sum(r["rating"] + 1.96 * (r.get("rd") or 0) for r in rs) / len(rs)}
    rows = []
    for k in list(kits) + [k for k in own if k not in kits]:
        tasks = {**({"duel-kits": rated([kits[k]])} if k in kits else {}), **({OWN_KIT: {**rated(own[k]), "ladders": len(own[k])}} if k in own else {})}
        r = kits.get(k) or own[k][0]
        rows.append({"name": r.get("name") or k, "model": (r.get("declared") or {}).get("model") or "", "kind": "anchor" if r.get("anchor") else "ladder",
                     "tasks": tasks, "headline": sum(t["rating"] for t in tasks.values()) / len(tasks),
                     "headline_lo": sum(t["lo"] for t in tasks.values()) / len(tasks), "headline_hi": sum(t["hi"] for t in tasks.values()) / len(tasks), "cost_usd": None})
    return rows


def match_groups(matches: list[dict], arenas: list[dict], anchors: list[dict]) -> list[dict]:
    """The latest matches a pairing, newest first: its two entrants (whatever their versions), the ladders it was played
    on, each side's wins and the draws, the latest one's end, its ticks and its replay (the latest kept); `house` where both
    sides are the house's (anchors and champions filling a bracket)."""
    names = {entrant_of(str(r.get("entrant", ""))): r.get("name") for a in arenas for r in a.get("entrants", []) if r.get("name")}
    names.update({x["entrant"]: x["name"] for x in anchors if x.get("entrant") and x.get("name")})
    groups: dict[tuple[str, str], dict] = {}
    for m in matches:
        a, b = entrant_of(str(m.get("a", ""))), entrant_of(str(m.get("b", "")))
        g = groups.get((a, b)) or groups.get((b, a))
        if g is None:
            g = groups[(a, b)] = {"a": shown_entrant(a, names), "b": shown_entrant(b, names), "ladders": [], "wins": [0, 0], "draws": 0, "games": 0,
                                  "end": m.get("end"), "ticks": m.get("ticks"), "replay": None, "_a": a,
                                  "house": a.startswith("anchor:") and b.startswith("anchor:")}
        if m.get("kit") and m["kit"] not in g["ladders"]:
            g["ladders"].append(m["kit"])
        w = entrant_of(str(m["winner"])) if m.get("winner") else None
        if w is None:
            g["draws"] += 1
        else:
            g["wins"][0 if w == g["_a"] else 1] += 1
        g["games"] += 1
        g["replay"] = g["replay"] or m.get("replay")
        if (m.get("end") or 0) > (g["end"] or 0):
            g["end"], g["ticks"] = m.get("end"), m.get("ticks")
    return sorted(({k: v for k, v in g.items() if k != "_a"} for g in groups.values()), key=lambda g: -(g["end"] or 0))


def league_board(path: Path) -> dict:
    """The Bench's board as `just bench` wrote it; none yet, an empty one."""
    try:
        return json.loads(path.read_text())
    except (OSError, ValueError):
        return {"tasks": [], "rows": []}


def task_order() -> list[str]:
    """Every task's key in its group's order, the fights first."""
    return [t[0] for _, tasks in TASK_GROUPS for t in tasks]


def trading_tasks() -> list[str]:
    """The Economy group's keys."""
    return [t[0] for g, tasks in TASK_GROUPS if g == ECONOMY for t in tasks]


def model_title(model: str) -> str:
    """A model's id as its name: "anthropic/claude-opus-5-5" is Claude Opus 5.5."""
    parts = model.split("/")[-1].split("-")
    words, digits = [p for p in parts if not p.isdigit()], [p for p in parts if p.isdigit()]
    return " ".join(w[:1].upper() + w[1:] for w in words) + (" " + ".".join(digits) if digits else "")


def latest_release(board: dict) -> str:
    """Our latest released checkpoint's version ("1.1.0"), "" with none."""
    versions = list(board.get("releases", {}).values())
    return max(versions, key=lambda v: [int(x) for x in v.split(".") if x.isdigit()]) if versions else ""


def row_name(r: dict, board: dict | None = None) -> str:
    """What the pages call a row: Baseline, RL v<version> (RL (<run>/<update>) for an unreleased checkpoint), a Bench
    model by its name; anything else by its own."""
    if r.get("kind") == "panel" and r.get("name") == "baseline":
        return "Baseline"
    if r.get("kind") == "reference":
        v = r.get("version") or (board or {}).get("releases", {}).get(r["name"])
        run, _, update = r["name"].rpartition("-")
        return f"RL v{v}" if v else f"RL ({run}/{update})" if run else f"RL ({r['name']})"
    if r.get("kind") == "bench" and r.get("model"):
        return short_title(r.get("title") or model_title(r["model"]))
    return str(r.get("name", ""))


def short_title(name: str) -> str:
    """A model's name as the Bench shows it beside its lab's logo: "Claude Opus 5.5" is Opus 5.5."""
    return name.removeprefix("Claude ")


def logo(r: dict) -> str:
    """A row's mark: its model's maker's logo where the site has one, else a disc of its lab's colour; ours and the
    baseline a disc of their colour."""
    if r.get("kind") == "reference":
        return '<i class="logo rl" aria-hidden="true"></i>'
    if r.get("kind") == "panel":
        return '<i class="logo base" aria-hidden="true"></i>'
    family = next((f for f in LOGOS if f in str(r.get("model") or r.get("name", "")).lower()), None)
    if family:
        return f'<img class="logo" src="{LOGOS[family]}" alt="" width="16" height="16">'
    lab = f' lab-{r["lab"]}' if r.get("lab") in LABS else ""
    return f'<i class="logo{lab}" aria-hidden="true"></i>'


def bench_rows(board: dict, every_rl: bool = False) -> list[dict]:
    """The rows a results table shows, best first: the Bench's ranked models, the baseline and our newest release on the
    board ([every_rl]: every checkpoint on it)."""
    rows = board.get("rows", [])
    version = lambda r: r.get("version") or board.get("releases", {}).get(r["name"])  # noqa: E731
    released = [r for r in rows if r.get("kind") == "reference" and version(r)]
    newest = max(released, key=lambda r: [int(x) for x in version(r).split(".")], default=None)
    out = [r for r in rows if r.get("kind") == "bench" and r.get("rank")]
    out += [r for r in rows if r.get("kind") == "panel" and r.get("name") == "baseline"]
    out += [r for r in rows if r.get("kind") == "reference" and (every_rl or r is newest)]
    return sorted(out, key=lambda r: -r["headline"])


def said(names: list[str]) -> str:
    """Names as a sentence says them: "a", "a and b", "a, b and c"."""
    return names[0] if len(names) == 1 else ", ".join(names[:-1]) + " and " + names[-1]


TIED = 25  # rating points: models closer than this in a column stand inside each other's intervals


def shade(v: float, values: list[float], low_best: bool = False, level: float = 0.0) -> str:
    """A cell's green, g0 (least) to g5 (most), by where [v] stands among its column's [values] (one outside them the
    nearest end's; values within [level] of each other all the middle green: a column they tie in ranks no one): the
    page's CSP allows no inline style, so six classes."""
    lo, hi = min(values), max(values)
    if hi - lo < level and lo <= v <= hi:
        return "g3"
    x = 1.0 if hi == lo else min(1.0, max(0.0, (v - lo) / (hi - lo)))
    return f"g{round(5 * (1 - x if low_best else x))}"


def name_cell(r: dict, board: dict, group: str = "", sub: bool = False) -> str:
    """A row's model cell: its logo, its name and, for a Bench model, its effort level, its hover card the model's lab
    and the agent its sessions ran in. A model's shown line of several effort levels ([group], by_model) has a toggle
    that opens them and names no level; a level under it ([sub]) names its own, the agent's default where none was set."""
    e = html.escape
    level = r.get("effort") or ("default" if sub else "")
    effort = f' <small>{e(level)}</small>' if r.get("kind") == "bench" and level and not group else ""
    agent = {"rs_rl.benchcodex:CodexOAuth": "Codex CLI", "codex": "Codex CLI", "opencode": "OpenCode", "claude-code": "Claude Code",
             "rs_rl.benchagy:AgyOAuth": "Antigravity CLI", "antigravity-cli": "Antigravity CLI"}.get(r.get("agent"))
    card = tip(e(r["lab_name"]), agent or "") if r.get("kind") == "bench" and r.get("lab_name") else ""
    toggle = f'<button type="button" class="disc" aria-expanded="false" aria-label="Effort levels" data-group="{e(group)}"></button>' if group else ""
    return f'<th scope="row"{" data-tip" if card else ""}>{card}{toggle}{logo(r)}{e(row_name(r, board))}{effort}</th>'


def fought(r: dict) -> bool:
    """Whether a row played a fight: one of the trading tasks alone has no mean."""
    trading = trading_tasks()
    return not r.get("tasks") or any(t not in trading for t in r["tasks"])


def by_model(rows: list[dict]) -> list[tuple[dict, list[dict]]]:
    """The rows with each Bench model's effort levels as one, in the rows' order: (the line shown, its levels best first;
    none for a model of one level, or a row of ours or the panel). The merge rule: the line shown is the level with the
    highest mean (a level that played no fight has none, so it ranks after any that did); each figure it lacks (a
    task's rating, Economy, cost, runtime) is the next level's that has it. So a model whose fights and trading tasks
    were run at different levels shows both on one line, each from the level that played it."""
    groups: dict = {}
    for r in rows:
        groups.setdefault(r["model"] if r.get("kind") == "bench" and r.get("model") else id(r), []).append(r)
    out = []
    for levels in groups.values():
        if len(levels) == 1:
            out.append((levels[0], []))
            continue
        levels = sorted(levels, key=lambda r: (fought(r), r["headline"]), reverse=True)
        shown = dict(levels[0])
        for r in levels[1:]:
            shown |= {k: v for k, v in r.items() if shown.get(k) is None}
        shown["tasks"] = {k: v for r in reversed(levels) for k, v in r.get("tasks", {}).items()}
        out.append((shown, levels))
    return out


def tip(title: str, *lines: str | tuple[str, str]) -> str:
    """A hover card's content, kept in its element (site.js shows it at once on hover or a tap): a title, then lines; a
    (label, text) line sets its label in its own column, so a long text wraps under itself, not under the label."""
    row = lambda x: f'<span class="kv"><i>{x[0]}</i><span>{x[1]}</span></span>' if isinstance(x, tuple) else f"<span>{x}</span>"  # noqa: E731
    return f'<span class="tip"><b>{title}</b>' + "".join(row(x) for x in lines if x) + "</span>"


def task_meta() -> dict[str, tuple]:
    """Each task's entry of TASK_GROUPS by its key."""
    return {t[0]: t for _, ts in TASK_GROUPS for t in ts}


def budget(b: dict | None) -> str:
    """A task's brackets from the board's `budgets` (rs_rl.leagueboard.budgets): each a cash stack and a total level for
    the whole side, "1M and 350 levels · 10M and 450 · any gear, maxed" (the maxed bracket: no cash limit, every level
    99); "" for a task without one."""
    if not b:
        return ""
    cash = lambda g: f"{g // 1_000_000}M" if g >= 1_000_000 else f"{g:,}"  # noqa: E731
    parts = ["any gear, maxed" if g is None else (f"{cash(g)} and " if g else "") + f"{lv:,}" for g, lv in b["brackets"]]
    side = "a side" if b.get("seats", 1) > 1 else "the fighter"
    return f"{parts[0]} levels" + "".join(f" · {p}" for p in parts[1:]) + f", for {side}"


def task_tip(key: str) -> str:
    """Keep score headings short. The task browser carries the full rules."""
    _, name, objective, *_ = task_meta()[key]
    return tip(html.escape(name), html.escape(objective[:1].upper() + objective[1:]))


def results_table(board: dict, rows: list[dict], empty: str, economy: bool = True) -> str:
    """A results table: a row a model (or ours, or the baseline), a column a task by its icon, each cell its rating shaded
    green by where it stands in its column, the combat mean and Economy before the task columns. Hover on a header
    for the objective or a cell for its rating, interval and outcome. A header sorts the rows by its column (data-v, site.js).
    Where a row has an economy headline (the trading tasks' mean), one Economy column (headed by the coins) follows the
    mean: the four trading tasks are one test on the page, each task's rating in the cell's card. A model of several
    effort levels is one line (by_model), its levels under it, hidden until its toggle opens them. A release's row
    carries its age among the table's releases (0 the newest, data-age; an unreleased checkpoint's past any), which
    the RL model page's Latest reads."""
    e = html.escape
    order, trading = task_order(), trading_tasks()
    version = lambda r: r.get("version") or board.get("releases", {}).get(r["name"], "")  # noqa: E731
    newest = sorted({v for r in rows if r.get("kind") == "reference" and (v := version(r))}, key=lambda v: [int(x) for x in v.split(".") if x.isdigit()], reverse=True)
    age = lambda r: "" if r.get("kind") != "reference" else f' data-age="{newest.index(v) if (v := version(r)) in newest else len(newest)}"'  # noqa: E731
    tasks = [t for t in order if t in board.get("tasks", [])] + [t for t in board.get("tasks", []) if t not in order] or [t for t in order if t not in trading]
    fights, trades = [t for t in tasks if t not in trading], [t for t in tasks if t in trading]
    meta = task_meta()
    head = lambda ts: "".join(f'<th scope="col" data-sort data-tip>{task_tip(t)}<img src="/sprite/task/{e(t)}.png" alt="{e(meta[t][1])}" width="36" height="32"></th>'
                              if t in meta else f'<th scope="col" data-sort>{e(t)}</th>' for t in ts)
    # a column's greens span the models' own ratings where the table has models: against the baseline's 1000 every
    # model's cell is the same green
    field = [r for r in rows if r.get("kind") == "bench"] or rows
    cols = {t: [x["rating"] for r in field if (x := r.get("tasks", {}).get(t)) and "status" not in x]
               or [x["rating"] for r in rows if (x := r.get("tasks", {}).get(t)) and "status" not in x] for t in tasks}
    means = [r["headline"] for r in field]
    economies = [r["economy"] for r in field if r.get("economy") is not None] if economy else []  # the RL page: the policy plays no trading task
    span = lambda x, lo, hi: f'{round(x)} [{round(lo)}, {round(hi)}]'

    def cell(r: dict, t: str) -> str:
        x = r.get("tasks", {}).get(t)
        name = e(meta[t][1] if t in meta else t)
        if not x:
            return '<td class="dim">-</td>'
        if "status" in x:
            return f'<td class="dim" data-v="0" data-tip>{tip(name, e(x["status"]))}0</td>'
        measure = x.get("measure") or {}
        details = []
        if x.get("n_sessions", 0) > 1:
            details.append(f'{x["n_sessions"]} sessions')
        fixed = [s["verifier_rating"] for s in r.get("sessions", []) if s["task"] == t and not s.get("died") and s.get("verifier_rating") is not None]
        if fixed and len(fixed) == x.get("n_sessions"):
            details.append(f"verifier rating {round(sum(fixed) / len(fixed))}")
        if measure.get("games"):
            details.append(f'{measure["games"]:,} games vs panel and references')
        elif measure.get("fights"):
            details.append(f'{measure["fights"]:,} runs')
        card = tip(name, span(x["rating"], x.get("lo", x["rating"]), x.get("hi", x["rating"])), ", ".join(details), e(measure.get("said") or ""))
        if economy and r.get("kind") == "panel" and r.get("name") == "baseline" and (watch := baseline_link(t)):
            card = tip(name, "Baseline · 1000", f'<a href="{e(watch)}">Watch baseline</a>')
        run = f' data-row="{e(r["name"])}" data-task="{e(t)}"' if r.get("kind") in ("bench", "reference") else ""
        return f'<td class="{shade(x["rating"], cols[t], level=TIED)}" data-v="{x["rating"]:.1f}" data-tip{run}>{card}{round(x["rating"])}</td>'

    def economy_cell(r: dict, of: str = "") -> str:  # its card: each trading task's rating, then one Watch where a session has a trace
        if not economies:
            return ""
        if r.get("economy") is None:
            return '<td class="dim">-</td>'
        each = [(e(meta[t][1]), str(round(x["rating"]))) for t in trades if (x := r.get("tasks", {}).get(t)) and "status" not in x]
        q = {"model": r.get("model", "")} | ({"effort": r.get("effort") or "default"} if of else {})
        watch = f'<a href="/bench/economy?{e(urlencode(q))}">Watch</a>' if r.get("kind") == "bench" and any(traced(r.get("tasks", {}).get(t)) for t in trades) else ""
        if r.get("kind") == "panel" and r.get("name") == "baseline":
            watch = '<a href="/bench/economy?model=baseline">Watch baseline</a>'
        return f'<td class="hl {shade(r["economy"], economies)}" data-v="{r["economy"]:.1f}" data-tip>{tip("Economy", "Trading tasks, mean rating", *each, watch)}{round(r["economy"])}</td>'

    def mean(r: dict) -> str:  # a row that played no fight (the trading tasks only) has no mean
        if r.get("tasks") and not any(t in r["tasks"] for t in fights):
            return '<td class="dim">-</td>'
        card = tip("Mean", f'{round(r["headline"])} across {len(fights)} combat tasks')
        return f'<td class="hl {shade(r["headline"], means)}" data-v="{r["headline"]:.1f}" data-tip>{card}{round(r["headline"])}</td>'

    def row(r: dict, group: str = "", of: str = "") -> str:
        cls = " ".join(c for c in ("" if r.get("kind") == "bench" else "ref", "sub" if of else "") if c)
        return (f'<tr{f' class="{cls}"' if cls else ""}{age(r)}{f' data-grp="{e(group)}"' if group else ""}{f' data-of="{e(of)}" hidden' if of else ""}>'
                f'{name_cell(r, board, group, bool(of))}{mean(r)}{economy_cell(r, of)}{"".join(cell(r, t) for t in fights)}</tr>')
    body = "".join(row(shown, shown["model"] if levels else "") + "".join(row(r, of=shown["model"]) for r in levels)
                   for shown, levels in by_model(rows)) or f'<tr><td colspan="{len(fights) + 2 + bool(economies)}" class="dim lg-empty">{e(empty)}</td></tr>'
    eco_head = (f'<th scope="col" data-sort data-tip>{tip("Economy", "Trading tasks, mean rating")}'
                '<img src="/sprite/task/flip.png" alt="Economy" width="36" height="32"></th>') if economies else ""
    return (f'<div class="scroll results-wrap"><table class="results"><thead><tr><th scope="col">Model</th>'
            f'<th scope="col" data-sort aria-sort="descending">Mean</th>{eco_head}{head(fights)}</tr></thead><tbody>{body}</tbody></table></div>')


def traced(x: dict | None) -> str:
    """A trading task's first session with a trace (TRADES/<job>.json: its bot replayed on a public practice seed,
    rs_rl.tradetrace): its job, "" without one."""
    return next((j for v in (x or {}).get("sessions", []) if (j := v.get("job", "")) and REPLAY_ID.fullmatch(j) and (TRADES / f"{j}.json").is_file()), "")


def gp(v: float, sign: bool = False) -> str:
    """Coins short, as the charts write them: 12.59M, 350k, 900; [sign]: + before a gain."""
    a = abs(v)
    n = f"{a / 1e6:.2f}".rstrip("0").rstrip(".") + "M" if a >= 1e6 else f"{round(a / 1e3)}k" if a >= 1e3 else str(round(a))
    return ("-" if v < 0 else "+" if sign and v > 0 else "") + n


def economy_task(key: str, x: dict | None, d: dict | None) -> str:
    """One trading task's panel on a model's economy page: what it asks and its rating, then from its trace [d] its
    result in plain terms, its coins by game hour for site.js to draw (net worth from the start, dashed; sourcing: the
    coins it is down, which its cost is counted from, against the order's ask, dashed), its five items most traded by
    value and its trade log folded."""
    e, (_, name, asks, *_) = html.escape, task_meta()[key]
    rating = f'Rating {round(x["rating"])}' if x and "status" not in x else "Not rated"
    head = (f'<h2 class="lg-title"><img src="/sprite/task/{e(key)}.png" alt="" width="36" height="32">{e(name)}<span class="eco-rating">{rating}</span></h2>'
            f'<p class="dim eco-asks">{e(asks[:1].upper() + asks[1:])}</p>')
    if not d:
        return f'<section class="panel lg-panel eco-task" id="{e(key)}">{head}<p class="dim">No run to watch.</p></section>'
    f, days, trades = d["fact"], d["days"], d["trades"]
    if key == "source":
        result = f'Filled {round(100 * f["filled"])}% at {round(100 * f["cost"] / f["reference"])}% of the ask'
        # a trace without its coins by hour has no chart: its trades alone say another sum than its cost
        chart, what = {"worth": d.get("spent"), "days": days, "ref": f["reference"], "ref_label": "Ask"}, "Spent, the ask dashed"
    else:
        result = f'{100 * (f["worth"] - f["start"]) / f["start"]:+.1f}% in {days} game days · {gp(f["start"])} to {gp(f["worth"])}'
        chart, what = {"worth": d["worth"], "days": days}, "Net worth, the start dashed"
    items: dict[str, list[int]] = {}
    for _, side, item, n, price, _ in trades:
        row = items.setdefault(item, [0, 0, 0, 0])  # bought, paid, sold, received
        row[0 if side == "buy" else 2] += n
        row[1 if side == "buy" else 3] += n * price
    avg = lambda paid, n: f"{round(paid / n):,}" if n else "-"  # noqa: E731
    top = "".join(f'<tr><td class="wrap">{e(item)}</td><td>{b:,}</td><td>{avg(paid, b)}</td><td>{sold:,}</td><td>{avg(got, sold)}</td>'
                  f'<td class="{"up" if got >= paid else "down"}">{gp(got - paid, True)}</td></tr>'
                  for item, (b, paid, sold, got) in sorted(items.items(), key=lambda kv: -(kv[1][1] + kv[1][3]))[:5])
    when = lambda m: f"Day {int(m // 1440) + 1} {int(m % 1440 // 60):02d}:{int(m % 60):02d}"  # noqa: E731
    log = "".join(f'<tr><td>{when(m)}</td><td class="{side}">{side}</td><td class="wrap">{e(item)}</td><td>{n:,}</td><td>{price:,}</td><td>{e(other)}</td></tr>'
                  for m, side, item, n, price, other in trades)
    return (f'<section class="panel lg-panel eco-task" id="{e(key)}">{head}<p class="eco-result">{e(result)}</p>'
            + (f'<h3>{what}</h3><div class="chart" data-chart="{e(json.dumps(chart))}" role="img" aria-label="{e(what)}, by game day"></div>' if chart["worth"] else "")
            + (f'<h3>Top items <small class="dim">of {len(items)}</small></h3><div class="scroll"><table class="results eco-items"><thead><tr><th scope="col">Item</th>'
               '<th scope="col">Bought</th><th scope="col">Avg</th><th scope="col">Sold</th><th scope="col">Avg</th><th scope="col">Net</th></tr></thead>'
               f'<tbody>{top}</tbody></table></div>'
               f'<details class="eco-log"><summary>Trade log ({len(trades):,})</summary><div class="scroll trade-log"><table class="results trades"><thead><tr>'
               '<th scope="col">Game time</th><th scope="col">Side</th><th scope="col">Item</th><th scope="col">Amount</th><th scope="col">Price</th>'
               f'<th scope="col">With</th></tr></thead><tbody>{log}</tbody></table></div></details>' if trades else '<p class="dim">No trades.</p>')
            + '</section>')


def economy_page(board: dict, model: str, effort: str = "") -> tuple[str, str] | None:
    """A Bench model's four trading tasks on one page (/bench/economy?model=[&effort=]): its Economy rating, then a panel
    a task (economy_task), each from its first session with a trace. The line read is the results table's: the model's
    shown line (by_model), or with [effort] that level's own ("default" the agent's own level); None without an Economy
    rating."""
    if model == "baseline" and not effort:
        cards = "".join(economy_task(t, None, json.loads((BASELINES / f"{t}.json").read_text())) for t in trading_tasks())
        return "Baseline trades", ('<section class="hero small lg-hero"><h1>Baseline trades</h1>'
            '<p class="lead">The scripted bot in each practice market</p>'
            '<a class="btn quiet" href="/bench#tasks">Back to Bench</a></section>'
            f'<div class="eco-grid">{cards}</div>')
    found = next(((r, levels) for r, levels in by_model(bench_rows(board)) if r.get("kind") == "bench" and r.get("model") == model), None)
    r = found and (next((x for x in found[1] or [found[0]] if (x.get("effort") or "default") == effort), None) if effort else found[0])
    if not r or r.get("economy") is None:
        return None
    e, tasks = html.escape, r.get("tasks", {})
    level = effort or ("" if found[1] else r.get("effort", ""))
    name = short_title(model_title(model)) + (f" {level}" if level else "")
    traces = {t: json.loads((TRADES / f"{job}.json").read_text()) for t in trading_tasks() if (job := traced(tasks.get(t)))}
    seed = next(iter(traces.values()))["seed"] + 1 if traces else 1
    body = (f'<section class="hero small lg-hero"><h1>{e(name)}</h1><p class="lead">Economy {round(r["economy"])}: the four trading tasks\' mean rating</p>'
            f'<p class="dim lg-ver">Each task: the handed-in bot on public practice seed {seed}. Ratings: private seeds.</p>'
            '<p class="row"><a class="btn quiet" href="/bench#results">Back to Bench</a></p></section>'
            '<div class="eco-grid">' + "".join(economy_task(t, tasks.get(t), traces.get(t)) for t in trading_tasks()) + "</div>")
    return f"Economy: {name}", body


def economy_link(job: str) -> str | None:
    """Where a trading session's old page (/bench/trades?job=) now is: its model's economy page at its task; None
    without its trace."""
    f = TRADES / f"{job}.json"
    if not REPLAY_ID.fullmatch(job) or not f.is_file():
        return None
    d = json.loads(f.read_text())
    return f'/bench/economy?{urlencode({"model": d["model"]})}#{d["task"]}'


def tokens(n: float | None) -> str:
    """A token count short: 4.4M, 57k, 900."""
    return "-" if n is None else f"{n / 1e6:.1f}M" if n >= 1e6 else f"{round(n / 1e3)}k" if n >= 1e3 else str(round(n))


def usage_table(board: dict) -> str:
    """The Bench's models by their headline with what a session cost them: dollars at list prices, tokens in and out,
    tool calls and the wall time the agent ran, each a mean over its sessions; with the same neutral scale for every row. A model of several effort levels is one line, its levels under it (by_model)."""
    e = html.escape
    rows = [r for r in bench_rows(board) if r.get("kind") == "bench"]

    def row(r: dict, group: str = "", of: str = "") -> str:
        c, t = r.get("cost_usd"), r.get("runtime_s")
        mean = f'<td>{round(r["headline"])}</td>' if fought(r) else '<td class="dim">-</td>'
        return (f'<tr{' class="sub"' if of else ""}{f' data-grp="{e(group)}"' if group else ""}{f' data-of="{e(of)}" hidden' if of else ""}>'
                f'{name_cell(r, board, group, bool(of))}{mean}'
                f'<td>{"-" if c is None else f"${c:.2f}"}</td>'
                f'<td>{tokens(r.get("tokens_in"))} / {tokens(r.get("tokens_out"))}</td>'
                f'<td>{"-" if r.get("tool_calls") is None else round(r["tool_calls"])}</td>'
                f'<td{"" if t is not None else ' class="dim"'}>{"-" if t is None else f"{t / 60:.0f} min"}</td></tr>')
    body = "".join(row(shown, shown["model"] if levels else "") + "".join(row(r, of=shown["model"]) for r in levels)
                   for shown, levels in by_model(rows)) or '<tr><td colspan="6" class="dim lg-empty">No sessions yet.</td></tr>'
    return ('<div class="scroll"><table class="results usage"><thead><tr><th scope="col">Model</th><th scope="col">Mean</th>'
            '<th scope="col">Cost</th><th scope="col">Tokens in / out</th><th scope="col">Tool calls</th>'
            f'<th scope="col">Runtime</th></tr></thead><tbody>{body}</tbody></table></div>')


def chart_data(board: dict) -> str:
    """The charts' points as JSON for the page (site.js draws them at the panel's width): each Bench model's effort level
    that played the fights (a mean to plot), its name, logo (without one, its lab: the disc's colour), headline with its
    interval, mean cost a session, release date and whether it is its model's best level (the charts' Best: by_model's
    line shown), and the baseline's and our newest release's on
    the board as reference lines. Safe inside a script element."""
    rows = bench_rows(board)
    best = {id(levels[0] if levels else shown) for shown, levels in by_model(rows)}
    points = [{"name": row_name(r, board) + (f' {r["effort"]}' if r.get("effort") else ""), "logo": next((LOGOS[f] for f in LOGOS if f in str(r.get("model", "")).lower()), ""),
               "lab": r.get("lab") if r.get("lab") in LABS else "",
               "headline": r["headline"], "lo": r.get("headline_lo", r["headline"]), "hi": r.get("headline_hi", r["headline"]),
               "cost": r.get("cost_usd"), "released": r.get("released"), "best": id(r) in best} for r in rows if r.get("kind") == "bench" and fought(r)]
    ours = [r for r in rows if r.get("kind") == "reference"]
    newest = max(ours, key=lambda r: [int(x) for x in row_name(r, board)[4:].split(".") if x.isdigit()], default=None)
    refs = [{"name": row_name(r, board), "headline": r["headline"], "kind": r["kind"]} for r in rows if r.get("kind") == "panel" or r is newest]
    return json.dumps({"points": points, "refs": refs}).replace("</", "<\\/")


def baseline_link(key: str, world: int | None = None) -> str:
    if key in trading_tasks():
        return f"/bench/economy?model=baseline#{key}"
    if row := BASELINE_ROWS.get(key):
        return f'/map?replay={row["id"]}' + (f"&world={world}" if world else "")
    return ""


def replays_link(world: int, key: str) -> str:
    """A fight's replays on the map: the Replays tab's Bench list on [world], the task's chip on."""
    return f'/map?{urlencode({"world": world, "replays": "bench", "task": key})}'


def economy_watch(board: dict) -> str:
    """The trading tasks' one Watch: the economy page of the Bench model rated highest in Economy among those with a
    traced session; "" without one."""
    rows = [r for r in bench_rows(board) if r.get("kind") == "bench" and r.get("economy") is not None
            and any(traced(r.get("tasks", {}).get(t)) for t in trading_tasks())]
    return f'/bench/economy?{urlencode({"model": max(rows, key=lambda r: r["economy"])["model"]})}' if rows else ""


def task_cards(world: int, board: dict | None = None) -> str:
    """All tasks visible together. Only the selected chip opens its rules and links."""
    e = html.escape
    board = board if board is not None else league_board(HERE / "league.json")
    submissions = [r for r, _ in by_model(bench_rows(board)) if r["kind"] == "bench"]
    groups = []
    for group, tasks in TASK_GROUPS:
        items, panels = [], []
        for key, name, objective, measured, (partial, how), against in tasks:
            facts = [("Measured", measured), ("Partial credit" if partial else "Rule", how),
                     ("Comparison", against)]
            if cap := budget(board.get("budgets", {}).get(key)):
                facts.append(("Budget", cap))
            rules = "".join(f"<dt>{label}</dt><dd>{e(value)}</dd>" for label, value in facts)
            watch = baseline_link(key, world)
            actions = [f'<a class="lg-play" href="{e(watch)}" aria-label="Watch baseline for {e(name)}">Watch baseline</a>'] if watch else []
            if any(trace_job(r.get("tasks", {}).get(key)) for r in submissions):
                actions.append(f'<a class="lg-play" href="/bench?task={e(key)}#traces" aria-label="{e(name)} session trace">Trace</a>')
            if group != ECONOMY:
                actions.append(f'<a class="lg-play" href="{e(replays_link(world, key))}" aria-label="{e(name)} replays" data-replays hidden>Replays</a>')
            if key in trading_tasks() and (to := economy_watch(board)):
                actions.append(f'<a class="lg-play" href="{e(to)}">Watch trades</a>')
            items.append(f'<li><button type="button" aria-controls="task-{e(key)}" aria-expanded="false" data-tip="{e(objective)}">'
                         f'<img src="/sprite/task/{e(key)}.png" alt="" width="28" height="26">{e(name)}</button></li>')
            panels.append(f'<article class="task-info" id="task-{e(key)}" data-task="{e(key)}" hidden>'
                          f'<div class="lg-head"><h3>{e(name)} · {e(objective)}</h3><div class="task-links">{"".join(actions)}</div></div>'
                          f'<dl>{rules}</dl></article>')
        groups.append(f'<div class="task-group"><h3>{e(group)}</h3><ul class="lg-cards" aria-label="{e(group)}">'
                      f'{"".join(items)}</ul>{"".join(panels)}</div>')
    return "".join(groups)


def bench_models() -> dict[str, str]:
    """The Bench's models (models.json) by id, each its title: the Traces' chips of models not run on a task yet."""
    found = next((p for p in MODELS if p.is_file()), None)
    try:
        models = json.loads(found.read_text())["models"] if found else {}
    except (OSError, ValueError, KeyError):
        models = {}
    return {k: short_title(m.get("title") or model_title(k)) for k, m in models.items()}


def trace_job(x: dict | None) -> str:
    """The session a cell's trace reads (TRACES/<job>.json, rs_rl.benchtrace): of its sessions with a trace, the median
    by rating, so the transcript is a typical run of the rating shown; "" without one."""
    found = sorted((v for v in (x or {}).get("sessions", []) if REPLAY_ID.fullmatch(v.get("job", "")) and (TRACES / f'{v["job"]}.json').is_file()),
                   key=lambda v: v.get("rating", 0))
    return found[len(found) // 2]["job"] if found else ""


def session_start(job: str) -> float:
    """When a session began (ms), from its name's end (20261216-201232), read as UTC: a fight from before it is another bot's."""
    m = re.search(r"(\d{8}-\d{6})$", job)
    return calendar.timegm(time.strptime(m[1], "%Y%m%d-%H%M%S")) * 1000 if m else 0


def clock(seconds: float) -> str:
    """Seconds as m:ss."""
    s = round(seconds)
    return f"{s // 60}:{s % 60:02d}"


def trace_said(said: str) -> str:
    """A measurement's words as a trace says them beside its rating: a task with a count (Castle Wars' captures) its
    count alone, for its games' win rate is near all of them against the panel's weakest whatever the bot."""
    said = said.removeprefix("measured ").strip()
    return re.sub(r"^\d+% won, ", "", said)


def trace_text(s: str) -> str:
    """The agent's words for the page: escaped, its `code` as code, its markdown's bold marks dropped."""
    return re.sub(r"`([^`\n]+)`", r"<code>\1</code>", html.escape(s.replace("**", "")))


def trace_rows(d: dict) -> str:
    """A trace's transcript, a row a moment in time order (rs_rl.benchtrace): the agent's words (its reasoning dimmed
    above them), its tool calls as chips (a run of more than three one disclosure that opens to them), each measurement
    highlighted with the words said on reading it, each stop with time left (sent back to work, or let stop), and the
    hand-in with its first line (the rest of its report folded)."""
    e = html.escape
    why = lambda r: f'<p class="tr-why">{trace_text(r["why"])}</p>' if r.get("why") else ""  # noqa: E731
    out = []
    for r in d.get("rows", []):
        t, k = clock(r["t"]), r["k"]
        if k == "say":
            out.append(f'<div class="tr-row"><span class="tr-t">{t}</span><div>{why(r)}{trace_text(r.get("text", ""))}</div></div>')
        elif k == "run":
            calls = r["calls"]
            line = lambda c: f'{e(c["c"])}' + (f' <span class="dim">→ {e(c["o"])}</span>' if c.get("o") else "")  # noqa: E731
            if len(calls) <= 3:  # a chip says the command short, the agent's description and the whole line on hover
                short = lambda c: c["c"] if len(c["c"]) <= 90 else c["c"][:89].rstrip() + "…"  # noqa: E731
                body = "".join(f'<span class="tr-cmd" title="{e(chr(10).join(x for x in (c.get("d"), c["c"]) if x))}">{e(short(c))}'
                               + (f' <span class="dim">→ {e(c["o"])}</span>' if c.get("o") else "") + "</span>" for c in calls)
            else:
                first = calls[0].get("d") or calls[0]["c"]
                body = (f'<details class="tr-cmds"><summary>{len(calls)} commands: {e(first)}</summary><ul>'
                        + "".join(f"<li>{line(c)}</li>" for c in calls) + "</ul></details>")
            out.append(f'<div class="tr-row"><span class="tr-t"></span><div>{body}</div></div>')
        elif k == "measured":
            said = [(f'rating {round(m["rating"])}' + (f' ({e(trace_said(m["said"]))})' if m.get("said") else "")) if "rating" in m
                    else e(m.get("said") or f'{round(100 * m["win"])}% won') for m in r["m"]]
            text = f'<br>{trace_text(r["text"])}' if r.get("text") else ""
            out.append(f'<div class="tr-row tr-measured"><span class="tr-t">{t}</span><div>{why(r)}<b>Measured</b> · {" · ".join(said)}{text}</div></div>')
        elif k == "stop":
            went = "sent back to work" if r.get("back") else f'let stop: {e(r.get("why", ""))}'
            out.append(f'<div class="tr-row tr-stop"><span class="tr-t">{t}</span><div><b>Stopped</b> · '
                       f'{round(100 * r.get("f", 0))}% of the session · {went}</div></div>')
        elif k == "handin":
            v = f' <span class="dim">bot.py v{d["version"]}</span>' if d.get("version") else ""
            more = f'<details class="tr-more"><summary>Report</summary>{trace_text(r["more"])}</details>' if r.get("more") else ""
            out.append(f'<div class="tr-row tr-handin"><span class="tr-t">{t}</span><div>{why(r)}<b>Handed in</b> · {trace_text(r.get("text", ""))}{v}{more}</div></div>')
    return "".join(out)


def trace_chart(d: dict) -> dict:
    """A trace's chart for site.js: each measurement at its time (the rating, or the practice share won where the
    session rated nothing), the best of each moment joined, the hand-in, and under them what its time went to
    (rs_rl.benchtrace's spans)."""
    rating = d.get("metric") == "rating"
    pts = [[r["t"], m["rating"] if rating else round(100 * m["win"], 1)] for r in d.get("rows", []) if r["k"] == "measured"
           for m in r["m"] if ("rating" if rating else "win") in m]
    return {"metric": d.get("metric"), "points": pts, "handin": d.get("seconds"), "base": 1000 if rating else None, "spans": d.get("spans", [])}


SPANS = {"think": "Thinking", "write": "Writing", "run": "Running"}  # a session's time, as the chart's key says it


def trace_panel(board: dict, model: str, task: str, world: int, fights: dict[tuple[str, str], tuple[str, float]]) -> str:
    """The Traces panel (/bench#traces): one session's transcript, chosen by [model] and [task] (the URL's trace= and
    task=). Above, every model on the board for the task as a chip with its rating there, best first (ours and the
    baseline too, each a link to its fight where one is kept: [fights], Site.bench_fights' on [world]), the
    selected one outlined, and the Bench's other models (models.json) dashed: not run
    on it. At the left, every task's icon in its group, the selected one outlined. Then the session's measurements over
    its 30 minutes and what filled them (site.js draws both), its steps, cost and minutes, a link that plays the bot it
    handed in (a trading task's: its run's page), and its transcript (trace_rows). The default is
    the top-rated model's trace on the first task that has one; a model with no trace on the task chosen gives way to
    the top-rated one that has."""
    e, meta, order = html.escape, task_meta(), task_order()
    lines = [shown for shown, _ in by_model(bench_rows(board))]
    rated = lambda r, t: (x["rating"] if "status" not in x else 0.0) if (x := r.get("tasks", {}).get(t)) else None  # noqa: E731
    job = lambda r, t: trace_job(r.get("tasks", {}).get(t)) if r.get("kind") == "bench" else ""  # noqa: E731
    traced = {t: sorted((r for r in lines if job(r, t)), key=lambda r: -rated(r, t)) for t in order}
    if not traced.get(task):
        task = next((t for t in order if any(r.get("model") == model for r in traced[t])), None) or next((t for t in order if traced[t]), task if task in meta else order[0])
    r = next((x for x in traced.get(task, []) if x.get("model") == model), None) or next(iter(traced.get(task, [])), None)
    model = r["model"] if r else model
    link = lambda m, t: f'/bench?{urlencode({"trace": m, "task": t})}#traces'  # noqa: E731
    watch = lambda fight: f'/map?{urlencode({"replay": fight[0], "world": world})}'  # noqa: E731
    on_task = sorted((x for x in lines if rated(x, task) is not None or x.get("kind") != "bench"), key=lambda x: -(rated(x, task) or -1e9))

    def chip(x: dict) -> str:
        v = rated(x, task)
        cls = "rl" if x.get("kind") == "reference" else "base" if x.get("kind") == "panel" else "up" if (v or 0) >= 1000 else "down"
        cls += " on" if x is r else ""
        inner = f'{e(row_name(x, board))} <b>{"-" if v is None else round(v)}</b>'
        if job(x, task):
            return f'<a class="tr-chip {cls}" href="{e(link(x["model"], task))}" data-tr{' aria-current="true"' if x is r else ""}>{inner}</a>'
        if found := fights.get((x["name"].split("/")[-1], task)):
            return f'<a class="tr-chip {cls}" href="{e(watch(found))}">▶ {inner}</a>'
        return f'<span class="tr-chip {cls}">{inner}</span>'
    ran = {x.get("model") for x in on_task}
    chips = "".join(chip(x) for x in on_task) + "".join(f'<span class="tr-chip none">{e(title)}</span>' for m, title in bench_models().items() if m not in ran)

    def icon(t: str) -> str:
        name = meta[t][1]
        img = f'<img src="/sprite/task/{e(t)}.png" alt="" width="26" height="23">'
        if not traced[t]:
            return f'<span class="tr-task off" title="{e(name)}: no trace">{img}</span>'
        on = ' on" aria-current="true' if t == task else ""
        return f'<a class="tr-task{on}" href="{e(link(model, t))}" data-tr aria-label="{e(name)}" title="{e(name)}">{img}</a>'
    rail = "".join(f'<div class="tr-icons">{"".join(icon(t[0]) for t in ts)}</div>' for g, ts in TASK_GROUPS)  # one column, a group a block
    d = json.loads((TRACES / f"{job(r, task)}.json").read_text()) if r else None
    name = meta[task][1] if task in meta else task
    who = f' · {e(row_name(r, board))}{f" {e(d["effort"])}" if d and d.get("effort") else ""}' if r else ""
    if d:
        cost = f' · ${d["cost_usd"]:.2f}' if d.get("cost_usd") is not None else ""
        what = "Yardstick rating, public seeds" if d.get("metric") == "rating" else "Practice games won, public seeds"
        spent = {k: sum(b - a for kind, a, b in d.get("spans", []) if kind == k) for k in SPANS}
        key = "".join(f'<span class="tr-key {k}">{SPANS[k]} {clock(v)}</span>' for k, v in spent.items() if v)
        play, at = "", "Its trades" if task in trading_tasks() else "Watch its bot"
        if to := f'/bench/economy?{urlencode({"model": model})}#{task}' if task in trading_tasks() else watch(found) if (found := fights.get((r["name"].split("/")[-1], task))) and found[1] > session_start(d["job"]) else "":
            play = f'<a class="btn tr-watch" href="{e(to)}" title="The bot it handed in, on a public practice seed">▶ {at}</a>'
        main = (f'<div class="tr-side"><span class="dim">{what}</span>'
                f'<div class="chart tr-chart" data-trace="{e(json.dumps(trace_chart(d)))}" role="img" aria-label="{what} over the session\'s 30 minutes"></div>'
                f'<div class="tr-keys">{key}{play}</div>'
                f'<span class="tr-sum">{d.get("steps", 0)} steps{cost} · {clock(d.get("seconds", 0))} of 30 minutes used</span></div>'
                f'<div class="tr-log">{trace_rows(d)}</div>')
    else:
        main = '<p class="dim">No trace yet.</p>'
    return (f'<section class="panel lg-panel" id="traces"><div class="tr-head"><h2 class="lg-title">Traces</h2>'
            f'<span class="dim">{e(name)}{who} · dashed: not run</span></div>'
            f'<nav class="tr-chips" aria-label="Models on this task">{chips}</nav>'
            f'<div class="tr-body"><nav class="tr-rail" aria-label="Tasks">{rail}</nav><div class="tr-main">{main}</div></div></section>')


def bench_version(board: dict) -> str:
    """The line under the Bench's title: its version, the models on the board and their sessions."""
    rows = [r for r in board.get("rows", []) if r.get("kind") == "bench" and r.get("rank")]
    parts = [f'Bench v{html.escape(board["bench"])}' if board.get("bench") else "Bench"]
    if rows:
        parts.append(f'{len({r.get("model") or r["name"] for r in rows})} models')
        attempts = [s for r in rows for s in r.get("sessions", [])]
        failed = sum(bool(s.get("died")) for s in attempts)
        parts.append(f'{len(attempts) - failed} sessions' + (f" · {failed} excluded" if failed else ""))
    if board.get("kernel"):
        parts.append(f'sim {html.escape(board["kernel"][:8])}')
    if board.get("generated"):
        parts.append(f'updated {html.escape(board["generated"])}')
    if rows and board.get("bench") and not board.get("fit_sha256"):
        parts.insert(0, '<strong class="lg-archive">Archived results · Before grading fixes</strong>')
    return " · ".join(parts)


def credit_list(path: Path) -> str:
    """The credits page's list: each fixed report's player and its one line, newest first; an exploit by its kind only,
    never what it was. credits.json: [{name, title, exploit?}], appended as reports are fixed (deploy/issues/bugs.py credit)."""
    try:
        rows = json.loads(path.read_text())
    except (OSError, ValueError):
        rows = []
    items = [f'<li><b>{html.escape(shown_name(str(r.get("name", ""))))}</b> {"an exploit, reported privately" if r.get("exploit") else html.escape(str(r.get("title", "")))}</li>'
             for r in reversed(rows) if isinstance(r, dict) and r.get("name")]
    return f'<ul class="credits">{"".join(items)}</ul>' if items else '<p class="dim">No one yet: the first fixed report puts its finder here.</p>'


def shown_name(name: str) -> str:
    """An account name as the game shows it: underscores as spaces, each word capitalised."""
    return " ".join(w.capitalize() for w in name.replace("_", " ").split())


class Handler(BaseHTTPRequestHandler):
    timeout = 60  # seconds a socket may sit idle: a connection that sends half a request, or reads nothing, is dropped, not kept on its thread
    site: Site
    sprites: Path
    fonts: Path
    research: Path | None = None
    archives: Archives | None = None  # the game's cache, for the map's renderer and the interface sprites
    map: Path | None = None  # web/map: the renderer's build (renderer/build-map) and the panels' layout (ifaces.js)
    export_to: Path | None = None  # where the sprite export's files are written (a local run's --export-to), else no export
    packed: dict[str, bytes] = {}  # the renderer's files gzipped, each once
    protocol_version = "HTTP/1.1"

    def send(self, code: int, body: bytes, ctype: str, extra: dict | None = None) -> None:
        if (extra or {}).get("Content-Encoding") == "gzip" and "gzip" not in self.headers.get("Accept-Encoding", ""):
            body, extra = gzip.decompress(body), {k: v for k, v in extra.items() if k != "Content-Encoding"}  # gzipped already: undone for a client that takes none
        elif len(body) > 1024 and "gzip" in self.headers.get("Accept-Encoding", "") and ctype.startswith(("text/", "application/json")) and "Content-Encoding" not in (extra or {}):
            body, extra = gzip.compress(body, 5), {**(extra or {}), "Content-Encoding": "gzip"}
        self.head(code, ctype, len(body), {"Vary": "Accept-Encoding", **(extra or {})})
        if self.command != "HEAD":
            self.wfile.write(body)

    def head(self, code: int, ctype: str, length: int, extra: dict, cookies: Iterable[str] = ()) -> None:
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(length))
        for k, v in {**SECURITY, **extra}.items():
            self.send_header(k, v)
        for c in cookies:
            self.send_header("Set-Cookie", c)
        self.end_headers()

    def json(self, code: int, obj, cache: str = "no-store") -> None:
        self.send(code, json.dumps(obj).encode(), "application/json; charset=utf-8", {"Cache-Control": cache})

    def cookies(self) -> dict[str, str]:
        jar = {}
        for part in (self.headers.get("Cookie") or "").split(";"):
            k, _, v = part.strip().partition("=")
            if k:
                jar[k] = v
        return jar

    def signed_in(self) -> str:
        """The signed-in account's name as the sign-in cookie says it (for the header only: the world checks the session
        itself on every action), or ""."""
        jar = self.cookies()
        name = jar.get(NAME_COOKIE, "")
        return name if jar.get(SESSION_COOKIE) and NAME.fullmatch(name) else ""

    def secure(self) -> str:
        return "; Secure" if self.site.site_url.startswith("https") else ""

    def session_cookies(self, session: str, name: str) -> list[str]:
        """The sign-in's two cookies: the session, HttpOnly (no script reads it), and the name the header shows; both
        SameSite=Lax, Secure on a site served over https, for [SESSION_AGE]. Empty values sign out."""
        age = SESSION_AGE if session else 0
        secure = self.secure()
        return [f"{SESSION_COOKIE}={session}; Path=/; Max-Age={age}; HttpOnly; SameSite=Lax{secure}",
                f"{NAME_COOKIE}={name}; Path=/; Max-Age={age}; SameSite=Lax{secure}"]

    def account(self, action: str, b: dict) -> None:
        """An account action, with the sign-in's cookie: a login sets it, a sign-out (or a session the world no longer
        takes) clears it."""
        jar = self.cookies()
        status, d = self.site.account(action, b, self.address(), jar.get(SESSION_COOKIE, ""), jar.get(COMPUTER_COOKIE, ""), browser(self.headers.get("User-Agent") or ""))
        session = d.pop("session", None) if isinstance(d, dict) else None
        computer = d.pop("computer", None) if isinstance(d, dict) else None
        cookies = []
        if action == "login" and status == 200 and session:
            cookies = self.session_cookies(str(session), str(d.get("name") or ""))
        elif action == "logout" or (status == 401 and d.get("error") == "session"):
            cookies = self.session_cookies("", "")
        if computer:
            cookies.append(f"{COMPUTER_COOKIE}={computer}; Path=/; Max-Age={COMPUTER_AGE}; HttpOnly; SameSite=Lax{self.secure()}")
        self.answer(status, d, cookies)

    def staff(self, action: str, b: dict) -> None:
        """A staff portal action, with the sign-in's cookie; signing in with a passkey sets it as a login does."""
        status, d = self.site.staff(action, b, self.address(), self.cookies().get(SESSION_COOKIE, ""), browser(self.headers.get("User-Agent") or ""))
        session = d.pop("session", None)
        self.answer(status, d, self.session_cookies(str(session), str(d.get("name") or "")) if session else [])

    def answer(self, status: int, d: dict, cookies: list[str]) -> None:
        body = json.dumps(d).encode()
        self.head(status, "application/json; charset=utf-8", len(body), {"Cache-Control": "no-store"}, cookies)
        self.wfile.write(body)

    def address(self) -> str:
        return client_address(self.client_address[0], self.headers.get("X-Forwarded-For"))

    def page(self, name: str, code: int = 200, doc: tuple[str, str] | None = None) -> None:
        """A page of pages/ in the shell, or with [doc] (title, body) a page made here, put in after the fill so its
        text is never read as a {{key}}."""
        s = self.site
        board = league_board(HERE / "league.json") if name in ("research", "bench") else {}
        q = {k: v[0] for k, v in parse_qs(urlparse(self.path).query).items()}
        fill = {**{f"link.{k}": html.escape(v) for k, v in s.links.items()}, "title": html.escape(doc[0]) if doc else TITLES.get(name, "Not found") or html.escape(s.brand), "page": name,
                "site.name": html.escape(s.brand), "ai": "on" if s.ai_play else "", "password.max": str(PASSWORD_MAX), "mail": "on" if s.mail.on else "", "turnstile": html.escape(s.turnstile[0]),
                "v": str(int(max(f.stat().st_mtime for d in (HERE / "static", s.own and s.own / "static") if d and d.is_dir() for f in d.iterdir()))),
                "reel.player": reel(s.reels.get("player", ""), "player"),
                "reel.research": reel(s.reels.get("research", ""), "research") if name == "bench" else "",
                "research.releases": released(self.research, board) if name == "research" else "",
                "research.results": results_table(board, [r for r in bench_rows(board, every_rl=True) if r.get("kind") != "bench"],
                                                  "No checkpoint yet.", economy=False) if name == "research" else "",
                "bench.version": bench_version(board) if name == "bench" else "",
                "bench.results": results_table(board, bench_rows(board), "No sessions yet.") if name == "bench" else "",
                "bench.usage": usage_table(board) if name == "bench" else "",
                "bench.charts": chart_data(board) if name == "bench" else "",
                "bench.tasks": task_cards(s.default_world(), board) if name == "bench" else "",
                "bench.traces": trace_panel(board, q.get("trace", ""), q.get("task", ""), s.default_world(), s.bench_fights()) if name == "bench" else "",
                "repo.clone": html.escape(s.links.get("repo") or f"https://github.com/<owner>/{s.repo}"), "repo.name": html.escape(s.repo)}
        who = self.signed_in()
        fill["account.name"] = html.escape(who)
        fill["account.menu"] = (f'<details class="acct"><summary>{html.escape(who.replace("_", " ").title())} ▾</summary><div class="acct-menu">'
                                '<a href="/account">Characters</a><a href="/connect">MCP &amp; Bots</a><button type="button" data-signout>Sign out</button></div></details>'
                                if who else '<a class="signin" href="/account">Sign in</a><a class="btn quiet signup" href="/signup">Sign up</a>')
        # the way to the staff portal, for a staff account's sign-in only (the header on every page, a line on the Account page)
        staff = bool(who) and s.is_staff(self.cookies().get(SESSION_COOKIE, ""), self.address())
        fill["nav.admin"] = '<a href="/admin" data-nav="admin">Admin</a>' if staff else ""
        fill["account.staff"] = '<p class="staff-link">This account is staff. <a href="/admin">Staff portal</a></p>' if staff else ""
        if name == "credits":
            fill["credits.list"] = credit_list(HERE / "credits.json")
        if name == "docs":
            mcp = (s.ai_home() or {}).get("mcp", "")
            fill.update({"docs.tools": apidocs.page(s.tools()), "docs.errors": apidocs.errors(), "docs.rules": "".join(f"<li>{html.escape(r)}</li>" for r in apidocs.RULES),
                         "docs.request": html.escape(apidocs.REQUEST.replace("{{mcp}}", mcp)), "site.url": html.escape(s.site_url)})
        if name in ("connect", "home") and s.ai_play:
            tools = s.tools()
            mcp = (s.ai_home() or {}).get("mcp", "")
            # the home page's line: the count in tens ("80+"), so it stays true as tools are added
            fill.update({"ai.count": str(len(tools)) if tools else "every", "ai.tools": tool_list(tools) if name == "connect" else "",
                         "ai.heading": f"MCP tools ({len(tools)})" if tools else "MCP tools",
                         "ai.line": f"MCP server with {len(tools) // 10 * 10}+ tools" if len(tools) >= 10 else "MCP server",
                         "ai.mcp": html.escape(mcp), "ai.connect": html.escape(mcp.removesuffix("/mcp") + "/connect" if mcp else "")})
        body = "\0doc\0" if doc else (s.part("pages", f"{name}.html") / f"{name}.html").read_text()
        text = (s.part("pages", "shell.html") / "shell.html").read_text().replace("{{body}}", body)
        text = ai_form(text, bool(s.links.get("play")), "play")
        text = unlinked(ai_form(re.sub(r"\{\{([a-z.]+)\}\}", lambda m: fill.get(m[1], ""), text), s.ai_play), s.hidden)
        if doc:
            text = text.replace("\0doc\0", doc[1])
        extra = {"Cache-Control": "private, no-cache" if who else "no-cache"}
        if name == "map":
            extra["Content-Security-Policy"] = MAP_CSP
            if self.archives:
                extra["Link"] = f'</caches/{self.archives.name}/boot>; rel=preload; as=fetch; crossorigin'
            # the map takes every pinch as its own: the page is never zoomed
            text = text.replace('content="width=device-width, initial-scale=1"', 'content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no"', 1)
        self.send(code, text.encode(), "text/html; charset=utf-8", extra)

    def do_GET(self) -> None:  # noqa: N802 (http.server's name)
        u = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        path = u.path.rstrip("/") or "/"
        try:
            if any(path == h or path.startswith(h + "/") for h in self.site.hidden) or (not self.site.ai_play and path in AI_FILES):
                return self.page("missing", 404)
            if path == "/admin" and self.site.site_url and (self.headers.get("Host") or "").lower() == "www." + urlparse(self.site.site_url).netloc:
                return self.send(302, b"", "text/plain", {"Location": self.site.site_url + path})  # a passkey answers for one address only
            if path == "/live" and "/map" not in self.site.hidden:
                return self.send(302, b"", "text/plain", {"Location": "/map" + ("?" + urlencode(q) if q else "")})
            if path == "/docs.txt":
                site = self.site
                return self.send(200, apidocs.text(site.tools(), (site.ai_home() or {}).get("mcp", ""), site.site_url).encode(), "text/plain; charset=utf-8", {"Cache-Control": "max-age=300"})
            if path in PAGES:
                return self.page(PAGES[path])
            if path in ("/league", "/ladder"):  # the Bench's old names: the page, and its Open ladder section
                return self.send(301, b"", "text/plain", {"Location": "/bench" if path == "/league" else "/bench#ladder"})
            if path == "/research":  # the RL model page's old name
                return self.send(301, b"", "text/plain", {"Location": "/rl"})
            if path == "/api/worlds":
                return self.json(200, {"worlds": self.site.world_list(), "incidents": self.site.incidents()}, "max-age=10")
            if path == "/api/hiscores":
                return self.json(*self.site.hiscores(q), "max-age=15")
            if path == "/api/player":
                return self.json(*self.site.player(q), "max-age=15")
            if path == "/api/speedruns":
                return self.json(*self.site.speedruns(q), "max-age=15")
            if path == "/api/ladder":
                return self.json(*self.site.ladder(q), "max-age=15")
            if path == "/api/league":
                return self.json(200, league_board(HERE / "league.json"), "max-age=60")
            if path == "/api/league/releases":
                found = next((p for p in RELEASES if p.is_file()), None)
                return self.json(200, json.loads(found.read_text()) if found else {}, "max-age=300")
            if path == "/api/downloads":
                return self.json(200, self.site.downloads(), "max-age=60")
            if path == "/api/name":
                return self.json(*self.site.name(q.get("name", ""), self.address()))
            if path.startswith("/api/map/") or path.startswith("/api/league/replay"):
                return self.map_api(path, q)
            if path.startswith("/caches/"):
                return self.caches(path, q)
            if path == "/map/export" and self.export_to and self.map:
                return self.send(200, (self.map / "renderer" / "build-map" / "index.html").read_bytes(), "text/html; charset=utf-8", {"Cache-Control": "no-cache", "Content-Security-Policy": MAP_CSP})
            if path.startswith("/map/") and self.map:
                return self.renderer(path[5:])
            if path.startswith("/download/"):
                return self.download(path[10:])
            if path == "/bench/economy":
                doc = economy_page(league_board(HERE / "league.json"), q.get("model", ""), q.get("effort", ""))
                return self.page("economy", doc=doc) if doc else self.page("missing", 404)
            if path == "/bench/traces":  # the Traces panel alone, for site.js to swap in on a chip's or an icon's click
                body = trace_panel(league_board(HERE / "league.json"), q.get("trace", ""), q.get("task", ""), self.site.default_world(), self.site.bench_fights())
                return self.send(200, body.encode(), "text/html; charset=utf-8", {"Cache-Control": "max-age=60"})
            if path == "/bench/trades":
                where = economy_link(q.get("job", ""))
                return self.send(301, b"", "text/plain", {"Location": where}) if where else self.page("missing", 404)
            if path.startswith("/research/view/"):
                doc = research_view(self.research, path[15:])
                return self.page("research", doc=doc) if doc else self.page("missing", 404)
            if icons.answer(self, path):  # the game's icons enlarged, for Discord's posts
                return
            # an interface sprite is made from the game's cache (uisprites.py); every other sprite is a file
            if path.startswith("/sprite/ui/") and (sprite := uisprites.sprite(self.archives, path[11:])):
                return self.send(200, sprite, "image/png", {"Cache-Control": "max-age=86400"})
            for prefix, root, age in (("/static/", self.site.part("static", path[8:]), 3600), ("/sprite/", self.sprites, 86400), ("/font/", self.fonts, 86400)):
                if path.startswith(prefix):
                    return self.file(root, path[len(prefix):], age)
            self.page("missing", 404)
        except (BrokenPipeError, ConnectionResetError):
            pass
        except Exception:  # a failure answers plainly and says nothing of the inside
            log.exception("GET %s", self.path)
            self.send(500, b"error", "text/plain")

    do_HEAD = do_GET  # noqa: N815

    def do_POST(self) -> None:  # noqa: N802
        try:
            path = urlparse(self.path).path
            if path == "/map/sprites" and self.export_to:
                return self.sprite(parse_qs(urlparse(self.path).query).get("path", [""])[0])
            action = path.removeprefix("/api/account/") if path.startswith("/api/account/") else ""
            staff = path.removeprefix("/api/admin/") if path.startswith("/api/admin/") else ""
            if path != "/api/signup" and action not in ACTIONS and staff not in STAFF:
                return self.json(404, {"error": "not found"})
            n = int(self.headers.get("Content-Length") or 0)
            if not 0 < n <= (STAFF_BODY if staff else 4096) or not self.headers.get("Content-Type", "").startswith("application/json"):
                self.close_connection = True
                return self.json(400, {"error": "bad request"})
            try:
                b = json.loads(self.rfile.read(n))
                if staff:
                    return self.staff(staff, b) if isinstance(b, dict) else self.json(400, {"error": "bad request"})
                if action:
                    return self.account(action, b) if isinstance(b, dict) else self.json(400, {"error": "bad request"})
                name, password, email, turnstile = str(b["name"]), str(b["password"]), str(b.get("email") or ""), str(b.get("turnstile") or "")
            except (ValueError, KeyError, TypeError, AttributeError):
                return self.json(400, {"error": "bad request"})
            self.json(*self.site.signup(name, password, self.address(), email, turnstile))
        except (BrokenPipeError, ConnectionResetError):
            pass
        except Exception:
            log.exception("POST %s", self.path)
            self.send(500, b"error", "text/plain")

    def sprite(self, rel: str) -> None:
        """POST /map/sprites?path=item/995.png: one file of the sprite export (/map/export), written under --export-to."""
        target = (self.export_to / rel).resolve()
        if not EXPORT_PATH.match(rel) or ".." in rel or self.export_to.resolve() not in target.parents:
            return self.json(400, {"error": f"not an export path: {rel}"})
        body = self.rfile.read(min(int(self.headers.get("Content-Length") or 0), 64 << 20))
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(body)
        self.json(200, {"path": rel, "bytes": len(body)})

    def file(self, root: Path, rel: str, age: int) -> None:
        f = (root / rel).resolve()
        if root.resolve() not in f.parents or not f.is_file():
            return self.send(404, b"not found", "text/plain")
        size, ctype = f.stat().st_size, mimetypes.guess_type(f.name)[0] or "application/octet-stream"
        extra = {"Cache-Control": f"max-age={age}"}
        ranged = ctype.startswith(("video/", "application/octet-stream"))
        if not ranged and size <= WHOLE_MOST:
            return self.send(200, f.read_bytes(), ctype, extra)
        # a film is asked for in pieces: a browser seeks (and Safari plays at all) only where a range is answered. It is
        # sent from the file in pieces, never read whole: the whole film read for each request held 12 MB a request, and
        # a thousand ranged requests at once filled the host
        m = re.fullmatch(r"bytes=(\d*)-(\d*)", self.headers.get("Range", "")) if ranged else None
        if ranged:
            extra["Accept-Ranges"] = "bytes"
        if not m or not (m[1] or m[2]):
            return self.stream(f, 0, size - 1, 200, ctype, extra)
        start = int(m[1]) if m[1] else max(size - int(m[2]), 0)
        end = min(int(m[2]), size - 1) if m[1] and m[2] else size - 1
        if start > end:
            return self.send(416, b"", ctype, {"Content-Range": f"bytes */{size}"})
        self.stream(f, start, end, 206, ctype, {**extra, "Content-Range": f"bytes {start}-{end}/{size}"})

    def stream(self, f: Path, start: int, end: int, code: int, ctype: str, extra: dict) -> None:
        """Bytes [start, end] of [f], sent 64 KB at a time."""
        self.head(code, ctype, end - start + 1, extra)
        if self.command == "HEAD":
            return
        with f.open("rb") as fh:
            fh.seek(start)
            left = end - start + 1
            while left > 0 and (chunk := fh.read(min(1 << 16, left))):
                self.wfile.write(chunk)
                left -= len(chunk)

    def map_api(self, path: str, q: dict[str, str]) -> None:
        """The live map's data: the map worlds with their counts, a world's delayed snapshot, a followed character's panels,
        and the League's replays it plays."""
        if not self.site.watching.allow(self.address()):
            return self.json(429, {"error": "too many requests: slow down"})
        if path == "/api/map/worlds":
            return self.json(200, {"worlds": self.site.map_worlds()}, "max-age=10")
        if path in ("/api/map/players", "/api/map/player"):
            status, body = self.site.map_view(q, path == "/api/map/player")
            return self.send(status, body, "application/json; charset=utf-8", {"Cache-Control": f"max-age={int(MAP_TTL if path.endswith('s') else MAP_PLAYER_TTL)}"})
        if path == "/api/league/replays":
            return self.json(*self.site.league_replays(q), "max-age=15")
        if path == "/api/league/replay":
            status, body = self.site.league_replay(q)
            return self.send(status, body, "application/json; charset=utf-8", {"Cache-Control": "max-age=3600" if status == 200 else "no-cache",
                                                                              **({"Content-Encoding": "gzip"} if status == 200 else {})})
        self.json(404, {"error": "not found"})

    def caches(self, path: str, q: dict[str, str]) -> None:
        """The cache as the renderer reads it: the list, the region keys, the boot bundle and bundles of archives,
        each immutable (the version is in the cache's name)."""
        a = self.archives
        if not a:
            return self.send(404, b"not found", "text/plain")
        if path == "/caches/caches.json":
            return self.json(200, a.info(), "no-cache")
        name, _, rest = path[8:].partition("/")
        if name != a.name:
            return self.send(404, b"not found", "text/plain")
        if rest == "keys.json":
            return self.send(200, a.keys, "application/json", {"Cache-Control": IMMUTABLE})
        if rest == "boot":
            return self.send(200, a.boot(), "application/octet-stream", {"Cache-Control": IMMUTABLE})
        keys = Archives.keys(q.get("k", "")) if rest == "a" else None
        if keys is None:
            return self.send(400 if rest == "a" else 404, b"bad request", "text/plain")
        self.send(200, a.bundle(keys), "application/octet-stream", {"Cache-Control": IMMUTABLE})

    def renderer(self, rel: str) -> None:
        """The map's renderer: its build (the hashed files under static/ immutable, gzipped once and kept) and the
        panels' layout (ifaces.js)."""
        if rel == "ifaces.js":
            return self.file(self.map, "ifaces.js", 3600)
        if not rel.startswith("renderer/"):
            return self.page("missing", 404)
        root = (self.map / "renderer" / "build-map").resolve()
        f = (root / rel[9:]).resolve()
        if root not in f.parents or not f.is_file():
            return self.send(404, b"not found", "text/plain")
        ctype = "application/wasm" if f.suffix == ".wasm" else mimetypes.guess_type(f.name)[0] or "application/octet-stream"
        extra = {"Cache-Control": IMMUTABLE if "/static/" in rel else "no-cache"}
        body = self.packed.get(str(f))
        if body is None:
            body = f.read_bytes()
            if "/static/" in rel and ctype.startswith(("text/", "application/javascript", "application/json", "application/wasm")):
                body = self.packed[str(f)] = gzip.compress(body, 9)
        if str(f) in self.packed:
            extra["Content-Encoding"] = "gzip"
        self.send(200, body, ctype, {**extra, "Content-Security-Policy": MAP_CSP})

    def download(self, key: str) -> None:
        """Sends the visitor to a client zip where it is served from (the proxy's disk, else the world): never passed through here."""
        url = next((p["url"] for p in self.site.downloads()["platforms"] if p["key"] == key and key in DOWNLOADS), "")
        if not url:
            return self.send(404, b"not found", "text/plain")
        self.send(302, b"", "text/plain", {"Location": url, "Cache-Control": "no-cache"})

    def log_message(self, fmt: str, *a) -> None:
        log.debug(fmt, *a)


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--config", type=Path, required=True, help="the worlds, links and reels (deploy/config.py web-config)")
    ap.add_argument("--sprites", type=Path, required=True, help="the exported sprites (server/data/academy/sprites)")
    ap.add_argument("--fonts", type=Path, required=True, help="the game's fonts (server/data/academy/fonts: RuneScape-Plain-11.ttf, RuneScape-Plain-12.ttf, RuneScape-Bold-12.ttf)")
    ap.add_argument("--cache", type=Path, help="the game's cache (server/data/cache, with ../configs/xteas.json): the map's renderer reads it here, and the interface sprites are made from it")
    ap.add_argument("--map", type=Path, help="web/map: the renderer's build (renderer/build-map) and ifaces.js, for the map")
    ap.add_argument("--export-to", type=Path, help="server/data/academy/sprites: opens the sprite export at /map/export, which writes there (a local run only)")
    ap.add_argument("--research", type=Path, help="the released models' directory (research/rl/rs_rl/release.py): the RL model page's block and /research/view; "
                    "its bench-replays folder, the Bench's fights for the map (just bench export)")
    ap.add_argument("--status", type=Path, help="the host's status file (deploy/host/monitor.py): a ship's restart window and the incidents")
    ap.add_argument("--hostagent", type=Path, help="the host agent's socket (deploy/host/hostagent.py), with HOSTAGENT_TOKEN: the staff portal's Worlds page")
    ap.add_argument("--host", default="0.0.0.0")
    ap.add_argument("--port", type=int, default=7850)
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    config = json.loads(args.config.read_text())
    turnstile = (os.environ.get("TURNSTILE_SITE_KEY", ""), os.environ.get("TURNSTILE_SECRET", ""))
    Handler.site = Site(config, os.environ.get("SIGNUP_TOKEN", ""), mail=Mail(config.get("mail"), os.environ.get("MAIL_USER", ""), os.environ.get("MAIL_PASSWORD", "")),
                        turnstile=turnstile, status=args.status,
                        hostagent=hostagent(args.hostagent, os.environ["HOSTAGENT_TOKEN"]) if args.hostagent and os.environ.get("HOSTAGENT_TOKEN") else None)
    Handler.sprites, Handler.fonts, Handler.research, Handler.map, Handler.export_to = args.sprites, args.fonts, args.research, args.map, args.export_to
    Site.bench_kept = args.research / "bench-replays" if args.research else None
    Handler.archives = Archives(args.cache) if args.cache and (args.cache / "main_file_cache.dat2").is_file() else None
    if not Handler.archives or not args.map:
        log.warning("no cache or renderer (--cache, --map): the map page cannot draw the world; without the cache the pages have no interface sprites")
    if not Handler.site.token:
        log.warning("no SIGNUP_TOKEN: the signup page sends visitors to the client's own create window")
    if any(turnstile) and not all(turnstile):
        log.warning("Turnstile needs both TURNSTILE_SITE_KEY and TURNSTILE_SECRET: signup has no challenge")
    if not Handler.site.mail.on:
        log.warning("no mail sender (config.yaml mail:): password recovery is closed")
    log.info("web on %s:%d, worlds %s", args.host, args.port, sorted(Handler.site.worlds))
    ThreadingHTTPServer((args.host, args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
