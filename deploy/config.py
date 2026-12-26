#!/usr/bin/env -S uv run -q --script
# /// script
# requires-python = ">=3.10"
# dependencies = ["pyyaml"]
# ///
"""The one config: config.yaml (git-ignored; made from config.ai-on.example.yaml by `just setup`) to what the deploy
scripts need. Run from anywhere; it reads the repository's config.yaml, or the example when there is none.

    config.py setup                       make config.yaml from the example; check the game cache is built
    config.py which <public|dev>          the path of the public host's config (config.aws.yaml) or the dev one (config.yaml):
                                          this tree's, else the main checkout's (a worktree has neither); fails when there is none
    config.py get <key>                   dev, dev_worlds, player_worlds, host_cron, host_agent, viewer_unprivileged, services_env_copy, backup_cron, game_feed_worlds, game_feed_channel, host, hosts, test_host, test_cpuset, data_dir, address, bind, owners, orb_url, downloads_url, releases_repo, brand, brand_file, client_icon, client_linux, wiki_port, wiki_url, viewer_port, web_port, worlds, backup_copy_to, backup_s3, reports_s3, login_modulus, client_signing_key, client_update_key, mac_sign_id, registry, build_host, rl_image, rl_runs_from, rl_wall_run, research
    config.py conf <world> [--db-user U --db-password X]   the world's server config: upstream's default.conf, values changed
                                          (--db-password -: the password read from stdin, off the command line)
    config.py env <world>                 the world's compose environment (ports, tick, heap, account home)
    config.py home <world>                the world that runs the database of this world's account group
    config.py client <world>              the client's config.json for that world
    config.py friends                     the downloadable client's config.json (the zips a ship places, the phone's)
    config.py web-client                  the browser client's config.json (config.yaml's web.play: webclient/)
    config.py caddyfile                   the TLS proxy's sites, when config.yaml names a `domain`
    config.py login-key-check             fails when other machines reach the worlds (a `domain`, a bind off loopback) but config has no `login_modulus`
    config.py test-host-check <host>      fails when <host> runs players' worlds or their site: no checkout's server is built there
    config.py monitor [host] [--table]    what deploy/host/monitor.py checks on that machine and where its alerts go (--table: no channels)
    config.py url <world>               the world's agent layer: http://<address>:<7790+id>
    config.py host <world>                the machine the world runs on (ssh name, or local)
    config.py services-env                the wiki, model and agents' compose environment
    config.py services-containers         the containers the services' profiles run, by name (stack.sh up services starts a missing one)
    config.py image <server|wiki|viewer|web|camera> <sha>   that commit's image: the name its host builds, or the registry's
    config.py published <rl|agents>       the research half's published image the deploy runs (`just research publish`):
                                          config.yaml's images.<name>, else academy-<name>:<the commit deploy/published.json
                                          pins> (the registry's, with one); nothing when none is pinned
    config.py stale <rl|agents> <ref>     why the pinned image is behind <ref>'s research/<name> (moved since, or no commit here); nothing when current
    config.py rl-files                    with rl_image: the files the seat and fight servers and the wall (rl_wall) read, under rl-runs
    config.py rl-sha256 <file>            the sha256 research/rl/league/fight.json pins for that file under rl-runs (its one model's checkpoint), or nothing
    config.py wiki-args                   the wiki image's build arguments, as `docker build` takes them
    config.py wiki-worlds                 the wiki's worlds file: id -> name and agent-layer MCP url
    config.py services-worlds             the worlds on the services' own host (inside_url)
    config.py web-config                  the website's config: its listed worlds, the signup world, links, reels and mail sender
    config.py world-add <kind>            the world of that kind (express, normal, quest, beta, dev) into config.yaml; prints its name
    config.py world-remove <name> [--check]   its line commented out of config.yaml (--check: only whether it may go)
    config.py world-list [running...]     every kind of world: in config.yaml, running (the container names given), what it is
    config.py owner-add <name>            the name into config.yaml's owners (`just owner add`: its account made first)
    config.py set rl true|false           the RL services on or off (`just research enable rl`)
    config.py json                        the config file as JSON: the host's copy (<data_dir>/config.json), which the host
                                          agent's config.py reads without PyYAML
    config.py worlds-file                 the worlds the staff portal added that this config merges (worlds_file)

Two configs (deploy/README.md, Hosts): the public host's (config.aws.yaml, which `just ship` targets) and a dev one
(config.yaml at home: the dev world beside the RL services). A config whose every world is a dev world (fixtures on, as
dev) is a dev config: no wiki, website, viewer or co-pilot, and `just ship --dev` is its only ship.

A world is named by its role (express, normal, quest, beta, dev, or any other name) and starts from that role's defaults below;
config.yaml's own keys for it win. Keys every world shares go under `defaults:`. A world runs on `host` at `address`
unless it names its own (`host: box2, address: 192.0.2.12`); the services always run on `host`, and an account
group's worlds share one machine, since they share its database. A world of another name takes a role's defaults with
`role: <role>` (the worlds the staff portal's Capacity page adds: express10, role express).

The worlds the Capacity page adds live on the host in <data_dir>/worlds.json (deploy/host/hostagent.py writes it), merged
here over config.yaml's: from a copy beside this config (config.aws.worlds.json beside config.aws.yaml) that stack.sh
takes from the host at every run, or from ACADEMY_WORLDS's file (the host agent's own). A world it stopped is left out.
"""

from __future__ import annotations

import difflib
import hashlib
import ipaddress
import json
import os
import pathlib
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
import urllib.parse

ROOT = pathlib.Path(__file__).resolve().parents[1]


def config_file(named: str, root: Path) -> Path:
    """RA_CONFIG's file, else config.yaml: a relative name from here, else from the checkout's root, since a folder's
    recipes (`just client ...`) run in that folder (a relative one there read the example, so its host was this machine)."""
    p = Path(named or "config.yaml")
    return p if named and (p.is_absolute() or p.exists()) else root / p


CONFIG = config_file(os.environ.get("RA_CONFIG", ""), ROOT)
EXAMPLE = ROOT / "config.ai-on.example.yaml"
BASE = ROOT / "server/worldprops/default.conf"
PRESETS = ROOT / "server/data/academy/presets.json"

# what every world has unless config.yaml's `defaults:` or the world says otherwise
COMMON = {
    "log_level": "info",
    "use_auth": True,
    "persist_accounts": True,
    "noauth_default_admin": False,
    "auto_register": True,  # the agent layer's first login registers (players use the create window); passwords are checked after
    "bank_booth_quick_open": True,  # a booth's Use opens the bank too
    "daily_accounts_per_ip": 1000,  # a load test's connections all come from one machine (the agent layer's logins are not counted)
    "database_address": "db",
    "msip": "0.0.0.0",
    "members": True,
    "enable_bots": True,
    "max_adv_bots": 100,
    "bots_influence_ge_price": True,
    "enable_doubling_money_scammers": False,  # bots don't lie (DESIGN.md rule A4)
    "debug": False,
    "dev": False,
    "watchdog_enabled": False,
    "connectivity_check_url": "",
    "daily_restart": False,
    "wild_pvp_enabled": True,  # players fight in the Wilderness, within its level of each other's combat
}
# each role's defaults: a world named so starts from these
ROLES = {
    "express": {
        "name": "OSRS Academy", "list_name": "Express", "activity": "Express", "preset": "express",
        "enable_castle_wars": True, "enable_stealing_creation": True, "enable_fist_of_guthix": True,
        "minigames_solo": False,  # off: the minigame bots fill both sides, so one person still gets a game
        "minigame_bots": True, "minigame_bots_cw": 32, "minigame_bots_sw": 50,  # Castle Wars bots: 13 a side when a person waits, Soul Wars' 20 a side; the rest the lobby's crowd
        "rl_arena": True,  # the RL arena's duellists (rl_... names) may be kitted here for real Duel Arena matches, nothing else (platform.rl.Env)
        "ladder": True,  # the Ladder's rated duels: bots, models and players queue at the Duel Arena (platform.live.Ladder)
        "action_buffer": True,  # each player's last 90 s of actions in memory, sent only with their bug report (platform.beta.Recorder)
        "ironman": True,  # the magic tutor offers ironman mode as Tutorial Island ends
        "desert_armour_heat": False,  # armour doesn't make the desert's heat worse
        "questing_prices": True,  # freezes each season's price sheet for the Questing world's Open brackets (content.minigame.questing)
    },
    "dev": {
        "name": "rs09.dev", "list_name": "Testing", "activity": "Agent Testing", "preset": "research", "debug": True, "dev": True,
        "fixtures": True,  # the agent layer's setup, state_save and state_load (platform.agent.Fixtures)
        "enable_castle_wars": True, "enable_fist_of_guthix": True, "minigame_bots": True,
        "unlisted": True,  # the client's world hopper doesn't offer it (bots, harness and test clients)
        "rl_log_live": True,  # its seated bots' and fight()'s play kept for training (rs_rl.livelog, rl-runs/live)
        "ladder": True,  # the Ladder's rated duels, as Express plays them (platform.live.Ladder)
    },
    # Beta, the manual-test world (platform.beta): Express's build and accounts with its own characters,
    # so a test's setup touches only a Beta character, put back after; Express's preset and bots; its activity discloses
    # that tests and reports there are recorded
    "beta": {
        "name": "Beta", "list_name": "Beta", "activity": "Beta (recorded)", "preset": "express", "manual_tests": True,
        "group": "express", "saves": "own", "enable_castle_wars": True, "enable_stealing_creation": True,
        "enable_fist_of_guthix": True, "minigame_bots": True, "minigame_bots_cw": 32, "minigame_bots_sw": 50,
        "desert_armour_heat": False,
        "tester": "beta_tester",  # the owner's test account: takes hits but never dies here (platform.beta.Tester; `just beta-tester`)
    },
    # quest speedruns (content.minigame.questing): Express's accounts, its own characters; Express's
    # rules without the quests done at login; no bots, so a run's spawns and shops are the same for every runner
    "quest": {
        "name": "Questing", "list_name": "Quest", "activity": "Quest Speedruns", "preset": "express", "questing": True,
        "group": "express", "saves": "own", "enable_bots": False, "minigame_bots": False, "desert_armour_heat": False,
        "questing_rl": True,  # RL policies' rl_ characters run quests here, their rows tagged RL (content.minigame.questing)
    },
    # the Normal world: 2009's rates and tick (the authentic preset, quests not done at login) on
    # Express's accounts with its own characters, Express's bots and minigames
    "normal": {
        "name": "Normal", "list_name": "Normal", "activity": "Normal", "preset": "authentic",
        "group": "express", "saves": "own", "enable_castle_wars": True, "enable_stealing_creation": True,
        "enable_fist_of_guthix": True, "minigame_bots": True, "minigame_bots_cw": 32, "minigame_bots_sw": 50, "ironman": True,
    },
}
# by world number, as the hopper sorts them: Normal, Express, Quest, Beta
DEFAULT_IDS = {"normal": 5, "express": 6, "dev": 7, "quest": 8, "beta": 9}
# the number players see for a world (the hopper, "World N" texts, the website, the wiki), apart from its id, which sets
# its ports and names (43594+id, 7790+id, w<id>.play) and so stays put: Normal 1, Express 2, Quest 3, Beta 4, the dev
# world last; any other world takes the next free number after these
DEFAULT_NUMBERS = {"normal": 1, "express": 2, "quest": 3, "beta": 4, "dev": 5}
# the worlds' old names: a config that still says one would start a fresh world beside the old one's data
# (<data_dir>/<name>), so it is refused until the config and the host's folders are renamed
RENAMED = {"live": "express", "questing": "quest", "next": "beta", "scratch": "dev"}
# a world's keys that are not server settings; `saves: own` keeps a world's own save directory in another's account group
META = {"id", "number", "heap", "group", "saves", "open", "unlisted", "host", "address", "cpuset", "bind", "agent_bind", "role", "stopped", "about", "subnet", "bridge"}
# a host the internet reaches (config names a `domain`): accounts one address may play in a day, as the engine's own default
# (the 1000 of a home host let one machine play a farm of accounts on the public worlds)
# and whose X-Forwarded-For and -Proto a world believes: the TLS proxy's. Caddy, on the host's network, reaches a world's
# agent port published on loopback, so the world sees it from its Docker network's gateway (Docker's address pools:
# 172.16.0.0/12); a stranger's request comes from their own address. Without it every visitor is the proxy's one address
# and the per-address limits lock them all out together
PUBLIC = {"daily_accounts_per_ip": 5, "trusted_proxies": "172.16.0.0/12"}
LEAN = {"enable_bots": False, "minigame_bots": False, "random_events": False}  # `lean: true` (RL), unless the world sets them
ACADEMY_KEY_SECTION = {"auto_register": "server", "websocket_origins": "server"}  # academy keys not in upstream's conf go under [world] unless named here
FIGHT_URL = "http://rlfight:7830"  # the fight server (services.yml rlfight), on each world's network on its machine (stack.sh connects it)
FIGHT_PORT = 7830  # its port on the services' host, which a world on another machine is pointed at
SEATS_PORT = 7840  # the seat server's (research/rl/rs_rl/seats.py, the services' `seats` profile)
SEATS_URL = "http://rlseats:7840"  # rl_image's seat server, on each world's network on its machine (stack.sh connects it)
# the minigames' spaces the one model plays for a person's character or a Group Finder member (platform.rl's Live seats)
SEAT_GAMES = ("stealingcreation", "fog", "castlewars", "pit", "bounty", "wild")
RELEASE_URL = "https://osrs-academy.org/research/files"  # the released model (research/rl/README.md): rl_runs_from's default


def raw(path: Path) -> dict:
    """A config file as written: JSON (the host's copy, read where there is no PyYAML) or YAML."""
    if path.suffix == ".json":
        return json.loads(path.read_text() or "{}")
    import yaml
    try:
        return yaml.safe_load(path.read_text()) or {}
    except yaml.YAMLError as e:
        raise SystemExit(f"{path.name}: not valid YAML ({str(e).splitlines()[0]})")


def worlds_file() -> Path:
    """The staff portal's added worlds this config merges: ACADEMY_WORLDS's file (the host agent's <data_dir>/worlds.json),
    else the copy beside the config that stack.sh takes from the host."""
    named = os.environ.get("ACADEMY_WORLDS")
    return Path(named) if named else CONFIG.with_name(CONFIG.stem + ".worlds.json")


def load() -> dict:
    c = raw(CONFIG if CONFIG.is_file() else EXAMPLE)
    c.setdefault("host", "local")
    # the worlds' data beside a clone made at the default's own path, never inside it (stack.sh refuses that)
    here = c["host"] == "local" and Path("~/osrs-academy").expanduser().resolve() == ROOT
    c.setdefault("data_dir", "~/osrs-academy-data" if here else "~/osrs-academy")
    c.setdefault("address", "127.0.0.1")
    c.setdefault("bind", "127.0.0.1")
    c.setdefault("owners", [])
    c.setdefault("orb_url", "")
    c.setdefault("domain", "")
    c.setdefault("backup_copy_to", "")
    # reports_s3: where the worlds' bug reports go from their outbox (platform.live.ReportOutbox, deploy/host/reports.sh); a home
    # host's under reports/home (deploy/aws/aws-setup.sh --reports-host)
    for k in ("backup_s3", "reports_s3"):
        c.setdefault(k, "")
        c[k] = c[k].rstrip("/")
        if c[k] and not re.fullmatch(r"s3://[a-z0-9][a-z0-9.-]+(/[\w./-]+)?", c[k]):
            raise SystemExit(f"config.yaml: {k} is s3://<bucket>/<prefix>, not {c[k]!r}")
    c["alerts"] = dict(c.get("alerts") or {})
    c.setdefault("login_modulus", "")
    # the private key `just ship` signs the client jar with (friends' clients stage only a jar it signed: the client's
    # AcademyUpdate); on the machine that ships, never in the tree or on a host: `just client signing-key` makes it once
    c.setdefault("client_signing_key", "~/.config/osrs-academy/client-signing.pem")
    # the public half the clients a build makes trust (another server's own key, base64 as `just client signing-key` prints
    # it); empty: the committed client/src/main/resources/academy-update-key.txt
    c.setdefault("client_update_key", "")
    # the shipping Mac keychain's "Developer ID Application: ..." identity: a ship signs the Mac app with it and has Apple
    # notarize it (client/friends/mac/notarize.sh, the App Store Connect key from ASC_KEY_ID and ASC_ISSUER_ID); empty, unsigned
    c.setdefault("mac_sign_id", "")
    # a registry (Amazon ECR: <account>.dkr.ecr.<region>.amazonaws.com): no host builds; build_host (an ssh name) builds
    # a commit's images once and pushes them, and the hosts pull them (deploy/stack.sh). Unset: every host builds its own
    c.setdefault("registry", "")
    c.setdefault("build_host", "")
    if c["registry"] and not re.fullmatch(r"\d{12}\.dkr\.ecr\.[a-z0-9-]+\.amazonaws\.com", c["registry"]):
        raise SystemExit(f"config.yaml: registry is <account>.dkr.ecr.<region>.amazonaws.com, not {c['registry']!r}")
    if c["registry"] and c["build_host"] in ("", "local"):
        raise SystemExit("config.yaml: registry needs a build_host, the ssh name of the machine that builds and pushes the images")
    c.setdefault("test_host", c["host"])
    c.setdefault("test_cpuset", "")
    # the gate (`just test`) runs the research half's tests too (`just research test`: torch, the kernel's Rust on the
    # test host); by default where the tests run on a host of their own, so a clone with the example config never
    # installs them
    c.setdefault("research", c["test_host"] != "local")
    # the research half's published images the deploy runs (`just research publish <name>`): rl (the seat, fight and wall
    # servers of rl_image), agents (the residents and the co-pilot)
    c["images"] = dict(c.get("images") or {})
    c.setdefault("defaults", {})
    c.setdefault("worlds", {"express": {"id": 6}})
    f = worlds_file()
    added = {n: w for n, w in (json.loads(f.read_text() or "{}") if f.is_file() else {}).items() if not w.get("stopped")}
    if twice := set(added) & set(c["worlds"]):
        raise SystemExit(f"{f.name}: {', '.join(sorted(twice))} is in {CONFIG.name} too")
    c["worlds"] = {**c["worlds"], **added}
    old = [f"{k} (now {v})" for k, v in RENAMED.items() if k in c["worlds"] or c.get("rl_wall") == k
           or any((w or {}).get("group") == k for w in c["worlds"].values())]
    if old:
        raise SystemExit(f"config.yaml: the worlds' old names: {', '.join(old)}; rename them (express, normal, quest, beta, dev) here and in <data_dir> on the host")
    if c.get("rl") is True:  # one key for the RL services on this host's CPU, from the released model (deploy/README.md)
        c.setdefault("rl_image", True)
        c["seats"] = {"serve": True, "policies": {"default": "model"}, "games": dict.fromkeys(SEAT_GAMES, "model"), **(c.get("seats") or {})}
        c.setdefault("rl_wall", "express" if "express" in c["worlds"] else next(iter(c["worlds"])))
        c["defaults"] = {"rl_members": True, "rl_bots_duel": True, **c["defaults"]}
    c.setdefault("wiki", {}).setdefault("port", 7810)
    c.setdefault("viewer", {}).setdefault("port", 7820)
    c["web"] = dict(c.get("web") or {})
    c["web"].setdefault("port", 7850)
    c["mail"] = dict(c.get("mail") or {})
    c.setdefault("model", {})
    c.setdefault("agents", {})
    c.setdefault("seats", {})
    # the seat and fight servers from the published academy-rl image on the CPU (services.yml rlseats, rlfight), for a host
    # without the RL pool; their checkpoints copied from rl_runs_from (<ssh host>:<its rl-runs>) by deploy/stack.sh
    c.setdefault("rl_image", False)
    c.setdefault("rl_runs_from", RELEASE_URL)  # <ssh host>:<its rl-runs>, or a release's URL (its models/ and SHA256SUMS)
    c.setdefault("rl_wall", "")  # with rl_image: the world whose Duel Arena lobby stands the champions' wall (services.yml rlarena)
    c.setdefault("rl_wall_run", "wall")  # the wall's run folder under rl-runs: its matches, and its wall.json where one was handed over
    c.setdefault("ladder_bots", "")  # with rl_image: the world whose Ladder the house's Bench bots play (services.yml ladderbots)
    # the character the Discord server steers, on a paid API: {character: <name>@<world>, channel, staff_channel, daily, hourly, ceiling}
    c["discord_player"] = dict(c.get("discord_player") or {})
    c.setdefault("friends", {})
    c["ops"] = dict(c.get("ops") or {})  # the host's optional Discord jobs: {game_feed, game_feed_channel}
    presets = json.loads(PRESETS.read_text())["presets"]
    ids = {}
    for name, w in c["worlds"].items():
        w = c["worlds"][name] = dict(w or {})
        w.setdefault("id", DEFAULT_IDS.get(name))
        if not isinstance(w["id"], int):
            raise SystemExit(f"config.yaml: worlds.{name} needs an id (a number: ports are 43594+id and 7790+id)")
        if w["id"] in ids:
            raise SystemExit(f"config.yaml: worlds.{name} and worlds.{ids[w['id']]} have the same id {w['id']}")
        ids[w["id"]] = name
        if "role" in w and w["role"] not in ROLES:
            raise SystemExit(f"config.yaml: worlds.{name}.role must be one of {', '.join(ROLES)}, not {w['role']!r}")
        w.setdefault("number", DEFAULT_NUMBERS.get(name))
        if "host" in w and w["host"] != c["host"] and "address" not in w:
            raise SystemExit(f"config.yaml: worlds.{name} runs on {w['host']}, so it needs that machine's address")
        preset = w.get("preset", ROLES.get(w.get("role", name), {}).get("preset", "express"))
        if preset not in presets:
            raise SystemExit(f"config.yaml: worlds.{name}.preset must be one of {', '.join(presets)}, not {preset!r}")
    numbers = {}
    for name, w in c["worlds"].items():
        if w["number"] is not None:
            if not isinstance(w["number"], int) or w["number"] < 1 or w["number"] > 127:
                raise SystemExit(f"config.yaml: worlds.{name}.number must be a number from 1 to 127 (the world list carries 7 bits)")
            if w["number"] in numbers:
                raise SystemExit(f"config.yaml: worlds.{name} and worlds.{numbers[w['number']]} have the same number {w['number']}")
            numbers[w["number"]] = name
    for name, w in c["worlds"].items():
        if w["number"] is None:
            w["number"] = next(n for n in range(max(DEFAULT_NUMBERS.values()) + 1, 128) if n not in numbers)
            numbers[w["number"]] = name
    for name in c["worlds"]:  # a group's worlds reach its database on the home's Docker network: one machine for all of them
        h = home(c, name)
        if host(c, name) != host(c, h):
            raise SystemExit(f"config.yaml: worlds.{name} shares {h}'s accounts, so it runs where {h} does ({host(c, h)}), not on {host(c, name)}")
    if c["domain"]:  # a public host (deploy/README.md, A public host)
        # the viewer's Report button and the seat server ask nobody who they are: never on every interface there
        wide = [k for k, on in (("viewer", True), ("seats", c["seats"].get("serve"))) if on and c[k].get("bind", c["bind"]) in ("0.0.0.0", "::")]
        if wide:
            raise SystemExit(f"config.yaml: a public host keeps {' and '.join(wide)} off the internet: {', '.join(f'{k}: {{bind: 127.0.0.1}}' for k in wide)}")
        # the residents run model-written code (run_code) with the operator token beside it and read what strangers say
        if c["agents"].get("residents") and not c["agents"].get("residents_on_public"):
            raise SystemExit("config.yaml: a public host runs no residents (agents.residents: false); agents.residents_on_public: true overrides")
    if p := c["discord_player"]:
        if extra := set(p) - {"character", "channel", "staff_channel", "daily", "hourly", "ceiling"}:
            raise SystemExit(f"config.yaml: discord_player has no {', '.join(sorted(extra))}")
        if not re.fullmatch(r"[a-z0-9_ ]{1,12}@[a-z]+", str(p.get("character"))) or p["character"].split("@")[1] not in player_worlds(c):
            raise SystemExit("config.yaml: discord_player.character is <name>@<a players' world of this config>")
        if not c["domain"]:
            raise SystemExit("config.yaml: discord_player plays on a public host (domain) only")
    # a dev world gives every player every ::command and runs fixtures, and the harness logs its characters in there with
    # one shared password ("harness-pw", research/harness): safe on loopback only. Where players reach this config's worlds
    # from other machines (a domain, or a players' world off loopback), its dev worlds stay on loopback
    if c["domain"] or any(exposed(c, w) for w in player_worlds(c)):
        if wide := [w for w in dev_worlds(c) if exposed(c, w)]:
            raise SystemExit(f"config.yaml: players reach this config's worlds, so its dev world keeps to loopback: {', '.join(f'{w}: {{bind: 127.0.0.1}}' for w in wide)}")
    return c


def which(kind: str) -> Path | None:
    """The public config (config.aws.yaml) or the dev one (config.yaml): this tree's, else the main checkout's, since
    both are git-ignored and a worktree has neither."""
    name = {"public": "config.aws.yaml", "dev": "config.yaml"}[kind]
    git = subprocess.run(["git", "-C", str(ROOT), "rev-parse", "--path-format=absolute", "--git-common-dir"], capture_output=True, text=True)
    dirs = [ROOT] + ([Path(git.stdout.strip()).parent] if git.returncode == 0 else [])
    return next((d / name for d in dirs if (d / name).is_file()), None)


def dev_worlds(c: dict) -> list:
    """The dev worlds: fixtures on (the dev role's), never for players."""
    return [w for w in c["worlds"] if table(c, w).get("fixtures")]


def exposed(c: dict, world: str) -> bool:
    """Whether a world's game port answers other machines: published beyond loopback."""
    return not str(bind(c, world)).startswith("127.")


def player_worlds(c: dict) -> list:
    """The worlds players play on, the primary first: Express where there is one (a ship restarts it first and reads its boot)."""
    out = [w for w in c["worlds"] if w not in dev_worlds(c)]
    return sorted(out, key=lambda w: w != "express")


def dev(c: dict) -> bool:
    """A dev config (config.yaml): dev worlds
    only, so no wiki, website, viewer or co-pilot runs beside them, and `just ship --dev` is its only ship."""
    return not player_worlds(c)


def host(c: dict, world: str) -> str:
    """The machine a world runs on: its own `host`, else config's."""
    return c["worlds"][world].get("host", c["host"])


def address(c: dict, world: str) -> str:
    """The address clients and the services reach a world at: its own `address`, else config's."""
    return c["worlds"][world].get("address", c["address"])


def inside_url(c: dict, world: str) -> str:
    """A world's agent layer as the services' containers (the wiki, the website) reach it: on the services' own host by
    the world's container name on the world's network, which stack.sh joins them to (the agent port may listen on
    loopback only there, as on a public host, and a container cannot reach the host's loopback); else at its address."""
    port = 7790 + c["worlds"][world]["id"]
    return f"http://academy-{world}-server-1:{port}" if host(c, world) == c["host"] else f"http://{address(c, world)}:{port}"


def camera_world(c: dict, world: str) -> str:
    """A world's game as the camera's container reaches it (deploy/camera.py CAMERA_WORLD): "<host> <id> <tick ms>"."""
    return f"{urllib.parse.urlsplit(inside_url(c, world)).hostname} {c['worlds'][world]['id']} {tick_ms(c, world)}"


def hosts(c: dict) -> list:
    """Every machine with something to run: config's host (the services) first, then each world's."""
    return list(dict.fromkeys([c["host"], *(host(c, w) for w in c["worlds"])]))


# What of a world's agent layer the TLS proxy passes from the internet: what a player's client, their own AI and the
# website ask of it, each either public by the agent layer's own list (platform/agent/README.md, What is public) or
# guarded by the player's session key (/api/world/staff: an owner's, with its login secret, for the client's owner
# panel). Everything else on that port (/api/signup, /api/update, /metrics, the operator's routes)
# stays on the machine, and a request that carries the operator token (X-Academy-Token, or X-Lab-Token, its old name,
# which the worlds still take) is refused before it reaches a world, and no cookie is passed at all: one an operator's
# browser holds for the name is dropped, not refused (a 403 there was a blank /connect page). The MCP sign-in (platform/accounts/OAuth.kt) is its exact paths, and needs no cookie either: its
# pages carry their state in the form. /api/agents* is a machine's, its manager token the proof (AccountAgents.kt; a run's beat its agent's token: AgentRuns.kt).
OAUTH_PATHS = ("/.well-known/oauth-protected-resource /.well-known/oauth-protected-resource/mcp /.well-known/oauth-authorization-server "
               "/register /authorize /token /revoke /device_authorization /device /api/agents /api/agents/token "
               "/api/agents/beat /api/agents/say /api/agents/stop /api/agents/pause /api/agents/resume /api/agents/lines "
               "/api/agents/mine /api/agents/mine/pause /api/agents/mine/resume /api/agents/mine/stop /api/agents/mine/bank /api/agents/mine/near "
               "/api/agents/mine/quests /api/agents/mine/idle /api/agents/mine/fleet /api/agents/mine/groups /api/agents/mine/order")
PUBLIC_PATHS = ("/mcp /mcp/* /connect /connect/* /api/mcp-token* /api/characters* /api/client/* /api/login-token* /api/player/* /api/quest-helper* /api/route /api/banked-xp /api/questing/run "
                "/api/copilot/panel* /api/copilot/health /api/copilot/spectate /api/copilot/agents /api/devices/approve /api/devices/deny /api/prices* /api/item-stats* /api/places* /api/world /api/hiscores/* /api/bugreport* /api/world/staff "
                + OAUTH_PATHS)
# a request path as sent (decoded, so %2e%2e is ..) with a . or .. element or an empty one (Caddy's CEL; RE2, no backslashes)
UNPLAIN = 'expression `{http.request.orig_uri.path}.matches("(^|/)[.][.]?(/|$)|//")`'
# What the TLS proxy serves from the host's disk, so no download passes through the website's Python or a world's JVM:
# the client's files as a ship places them (deploy/client_files.py: <data_dir>/web/client, at /srv/client in the proxy:
# version.json, and a build's jar and zips under <build>/) and the released models' (web.research_dir, at
# /srv/research/files: /research/files/). Of the client's folder only those files, by name: nothing else a ship or a copy
# leaves there; no folder is listed (file_server without browse); what is not a file there is a 404 (RE2, no backslashes)
FILES = "^/client/(version[.]json|[0-9a-z-]+/(client[.]jar|osrs-academy-[0-9a-z-]+[.]zip))$|^/research/files/."
CLIENT_FILES = "/client"  # under https://<domain>: the downloadable client's update_url, the website's download links
# About how long a world is away over a restart (the world's own answer says the same: platform.agent.Restart.RETRY_S)
RESTART_RETRY_S = 30
# The proxy's answer while a world's port is closed (a ship's restart): 503 with when to call again, as a JSON-RPC error
# whose id is null (the request is not read), in place of a bare 502
DOWN = ("\thandle_errors {\n\t\t@down expression `{err.status_code} >= 502 && {err.status_code} <= 504`\n"
        f"\t\theader @down Retry-After {RESTART_RETRY_S}\n\t\theader @down Content-Type application/json\n"
        "\t\trespond @down `" + json.dumps({"jsonrpc": "2.0", "id": None, "error": {"code": -32000, "data": {"restarting": True, "retry_after": RESTART_RETRY_S},
            "message": f"the world is restarting for an update: call again in {RESTART_RETRY_S} s; your character and task are kept"}}) + "` 503\n\t}\n")


def public_url(c: dict, world: str) -> str:
    """A world's agent layer as a player's client and browser reach it: https://w<id>.play.<domain> through the TLS proxy
    when config names a domain (only PUBLIC_PATHS answer there), else the port itself."""
    wid = c["worlds"][world]["id"]
    return f"https://w{wid}.play.{c['domain']}" if c["domain"] else f"http://{address(c, world)}:{7790 + wid}"


def wiki_public_url(c: dict) -> str:
    """The wiki as players' clients and browsers reach it (the worlds and services use wiki_url, on the machine)."""
    return c["wiki"].get("url") or (f"https://wiki.{c['domain']}" if c["domain"] else f"http://{c['address']}:{c['wiki']['port']}")


# what players' own AIs come in by (the world refuses them too while ai_play is off: platform.agent.AiPlay), and the
# website's pages that are AI play's own: Connect, and the Bench its models enter (with its old names)
AI_PATHS = ("/mcp", "/connect", "/api/mcp-token", "/api/copilot", "/api/devices", "/api/agents", "/.well-known/oauth-",
            "/register", "/authorize", "/token", "/revoke", "/device_authorization", "/device")
AI_PAGES = ["/connect", "/docs", "/docs.txt", "/bench", "/league", "/ladder"]


def ai_play(c: dict) -> bool:
    """Whether players' AIs play here: config.yaml's defaults.ai_play, true unless it says false. Off, the worlds refuse
    every way a player's AI comes in, the proxy passes none of its routes and the website has no word of it; the
    world's own bots stay, called bots."""
    return c["defaults"].get("ai_play", True) is not False


def public_paths(c: dict) -> str:
    """PUBLIC_PATHS, less AI play's (AI_PATHS) while ai_play is off."""
    if ai_play(c):
        return PUBLIC_PATHS
    return " ".join(p for p in PUBLIC_PATHS.split() if not any(p == a or p.startswith(a if a.endswith("-") else a + "/")
                                                               or p.startswith(a + "*") for a in AI_PATHS))


def client_brand(c: dict) -> str:
    """The name the players' client goes by (its window, its zips, the Mac app, its folders): web.name, else ours."""
    return str(c["web"].get("name") or "OSRS Academy")


def brand_file(c: dict) -> str:
    """client_brand as the zips' and folders' file name: lower case, a hyphen between words (osrs-academy)."""
    return re.sub(r"[^a-z0-9]+", "-", client_brand(c).lower()).strip("-") or "osrs-academy"


def client_icon(c: dict) -> str:
    """client_icon: a PNG the client's window and the players' apps show in place of the game's own, as an absolute
    path (a relative one from the config file's folder); empty: the game's own."""
    icon = str(c.get("client_icon") or "")
    return str((CONFIG.parent / Path(icon).expanduser()).resolve()) if icon else ""


def files(c: dict) -> str:
    """FILES with this config's zips' names (brand_file)."""
    return FILES.replace("osrs-academy-", f"{brand_file(c)}-")


def site_name(c: dict) -> str:
    """The name the website, its mail and the client's links go by: web.name, else the Express world's name."""
    return c["web"].get("name") or (table(c, "express")["name"] if "express" in c["worlds"] else ROLES["express"]["name"])


# The browser client's page and its files, from the host's disk (webclient/scripts/place.sh lays them out: the page and its
# config.json, asked for anew each time, and each build's files under its own name, which never change), at
# https://play.<domain>/: an origin apart from the website's, whose scripts can't read the logins the page keeps. The rest
# of that name stays the first world's (/mcp and its sign-in)
# What a script on that page could do with those logins is held to our own hosts: it calls the worlds and the wiki (the
# drop tables) and nothing else.
# TeaVM's runtime makes functions from text ('unsafe-eval'); the page's own styles are inline
PLAY_CSP = ("default-src 'self'; script-src 'self' 'unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
            "connect-src 'self' https://*.play.{domain} wss://*.play.{domain} {wiki}; object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'self'")  # the page runs its game in a frame of its own (webclient/page/page.js academyShell)
PLAY = ("\t@play {\n\t\thost play.{domain}\n\t\tpath_regexp ^/((index[.]html|config[.]json)?|([0-9a-f]{7,40}|cache)/[a-z0-9.-]+)$\n\t}\n"
        "\thandle @play {\n\t\troot * /srv/play\n\t\t@kept {\n\t\t\tpath /*/*\n\t\t\tfile\n\t\t}\n\t\troute {\n"
        "\t\t\theader Cache-Control no-cache\n\t\t\theader @kept Cache-Control \"public, max-age=31536000, immutable\"\n"
        "\t\t\theader X-Content-Type-Options nosniff\n\t\t\theader X-Frame-Options SAMEORIGIN\n\t\t\theader Referrer-Policy same-origin\n"
        "\t\t\theader Content-Security-Policy \"" + PLAY_CSP + "\"\n"
        "\t\t\tfile_server {\n\t\t\t\tprecompressed br gzip\n\t\t\t}\n\t\t}\n\t}\n")


def play_origin(c: dict) -> str:
    """The browser client's page: https://play.<domain>."""
    return f"https://play.{c['domain']}"


def play_routes(c: dict, wid: int) -> str:
    """A world's own routes for the browser client: /wire, the game port over a WebSocket (the server's GameWebSocketServer,
    which checks the page's address and counts the visitor's), and leave for the client's page to read what the world answers
    (">" sets it over the answer's own: sign-in's says *, and a browser refuses two)."""
    origin = f"\t\theader Origin {play_origin(c)}\n"
    return ("\t@page {\n" + origin + "\t}\n\t@asks {\n\t\tmethod OPTIONS\n" + origin + "\t}\n"
            f"\theader @page >Access-Control-Allow-Origin {play_origin(c)}\n\theader >Vary Origin\n"
            "\thandle @asks {\n\t\theader Access-Control-Allow-Methods \"GET, POST, PUT, DELETE\"\n"
            "\t\theader Access-Control-Allow-Headers \"Content-Type, X-Academy-Key, X-Academy-Login\"\n"
            "\t\theader Access-Control-Max-Age 600\n\t\trespond 204\n\t}\n"
            # a reload ends the connections of the sites it replaces unless told to wait: longer than anybody plays on
            f"\thandle /wire {{\n\t\treverse_proxy 127.0.0.1:{53594 + wid} {{\n\t\t\tstream_close_delay 30d\n\t\t}}\n\t}}\n")


def caddyfile(c: dict) -> str:
    """The TLS proxy's sites (the services' `tls` profile, Caddy on the host's network, a certificate a name by ACME):
    <domain> and www. the website, with FILES (the client's and the released models') served from disk in ranges, each
    with its type and how long it may be kept; wiki. the wiki; and play.: each world on this host as w<id>.play.<domain>,
    the first world also as play.<domain> itself, PUBLIC_PATHS only and the preset read-only (per-world names, not
    paths: the routes stay as the world serves them). The game itself is not here: clients dial play.<domain> on the
    game ports."""
    d = c["domain"]
    if not d:
        return ""
    site = "{names} {{\n\treverse_proxy 127.0.0.1:{port}\n}}\n"
    # a build's files are named by the build and kept a day; version.json, which names the build, half a minute. A type
    # is the proxy's own by the name (application/json, application/zip) but for the jar, and for a card, the sums and
    # the weights, which a browser shows as text and saves (as the website served them: the proxy's table has .md as
    # markdown and .pt as a console's page table, and no type for a name without a dot). The matchers by a name's end
    # are named ones: `header *.zip ...` reads *.zip as a header's name, and sets nothing
    web = ("{names} {{\n\t@files path_regexp " + files(c) + "\n\t@jar path */client.jar\n\t@zip path *.zip\n"
           "\t@text path *.md */SHA256SUMS\n\t@weights path *.pt\n\thandle @files {{\n\t\troot * /srv\n\t\troute {{\n"
           "\t\t\theader Cache-Control \"public, max-age=300\"\n\t\t\theader /client/* Cache-Control \"public, max-age=86400\"\n"
           "\t\t\theader /client/version.json Cache-Control \"public, max-age=30\"\n\t\t\theader X-Content-Type-Options nosniff\n"
           "\t\t\theader @jar Content-Type application/java-archive\n\t\t\theader @zip Content-Disposition attachment\n"
           "\t\t\theader @text Content-Type \"text/plain; charset=utf-8\"\n\t\t\theader @weights Content-Type application/octet-stream\n"
           "\t\t\tfile_server\n\t\t\trespond 404\n\t\t}}\n\t}}\n"
           "\thandle {{\n\t\treverse_proxy 127.0.0.1:{port}\n\t}}\n}}\n")
    # the staff portal (/admin and its /api/admin/ calls) answers only from web.admin_networks (CIDR blocks); from anywhere
    # else it is a 404. Caddy's path matcher is case-blind and reads the decoded path, so it covers every spelling the
    # website itself would take for /admin. Unset: from anywhere
    if nets := " ".join(str(ipaddress.ip_network(str(n), strict=False)) for n in (c["web"].get("admin_networks") or [])):
        web = web.replace("\thandle @files", "\t@staff_away {{\n\t\tpath /admin /admin/* /api/admin /api/admin/*\n\t\tnot remote_ip "
                          + nets + "\n\t}}\n\thandle @staff_away {{\n\t\trespond 404\n\t}}\n\thandle @files", 1)
    # the matchers below read the cleaned path and reverse_proxy sends the raw one: `/metrics/../api/world` matched as
    # `/api/world` and reached /metrics, so a `.` or `..` element or an empty one, escaped or not, is refused first
    world = ("{names} {{\n\t@operator header X-Academy-Token *\n\t@operator_old header X-Lab-Token *\n\t@unplain " + UNPLAIN.replace("{", "{{").replace("}", "}}") + "\n"
             "\t@preset {{\n\t\tpath /api/world/preset\n\t\tmethod GET\n\t}}\n\t@public path " + public_paths(c) + "\n"
             "\troute {{\n\t\trespond @unplain 400\n\t\trespond @operator 403\n\t\trespond @operator_old 403\n\t\trequest_header -Cookie\n\t\treverse_proxy @public 127.0.0.1:{port}\n"
             "\t\treverse_proxy @preset 127.0.0.1:{port}\n\t\trespond 404\n\t}}\n}}\n")
    # while a world restarts (a ship) its port is closed: the proxy answers that, not a bare 502, with when to call again
    # as a JSON-RPC error a player's AI reads (/mcp is most of what calls here) and a Retry-After any client honours
    world = world.replace("\troute {{", DOWN.replace("{", "{{").replace("}", "}}") + "\troute {{", 1)
    # a world its own `bind` keeps on loopback (the dev world on a public host: fixtures and dev commands) gets no name
    here = [w["id"] for n, w in c["worlds"].items() if host(c, n) == c["host"] and not str(w.get("bind", "")).startswith("127.")]
    # the wiki gets the safety headers the website sends itself (no CSP: the wiki loads Google's fonts)
    wiki = site.replace("\treverse_proxy", "\theader X-Content-Type-Options nosniff\n\theader X-Frame-Options DENY\n"
                        "\theader Referrer-Policy same-origin\n\treverse_proxy", 1)
    out = web.format(names=f"{d}, www.{d}", port=c["web"]["port"]) + wiki.format(names=f"wiki.{d}", port=c["wiki"]["port"])
    for k, wid in enumerate(here):
        site = world.format(names=f"w{wid}.play.{d}" + (f", play.{d}" if k == 0 else ""), port=7790 + wid)
        if c["web"].get("play"):
            site = site.replace("\troute {", (PLAY.replace("{domain}", d).replace("{wiki}", wiki_public_url(c)) if k == 0 else "") + play_routes(c, wid) + "\troute {", 1)
        out += site
    # Caddy runs on the host's network, so its admin API on a port would let any program on the host rewrite the public
    # sites: it is a socket in the proxy's own container, by which stack.sh (up_proxy) has it read a new Caddyfile
    # web.server_header false: no answer names its server (Caddy's own, or the website's and wiki's "BaseHTTP/... Python/...");
    # a deletion is applied as the answer is written, so it covers what reverse_proxy hands back too
    if c["web"].get("server_header") is False:
        out = re.sub(r"(?m)^([^\s{#][^\n]*) \{\n", lambda m: m.group(0) + "\theader -Server\n", out)
    return "{\n\tadmin unix//run/caddy-admin.sock\n\tpersist_config off\n}\n\n" + out


def monitor(c: dict, h: str, alerts: bool = True) -> dict:
    """What deploy/host/monitor.py checks on machine `h` (the worlds that run there; the services and the TLS names when it
    is config's host), its thresholds (config.yaml's `alerts:` keys over monitor.py's own) and, unless `alerts` is off
    (`just status`: a table only), where its alerts go: `alerts: {discord_webhook, sns_topic, email}` and `mail:` as it is."""
    a, d, here = c["alerts"], c["domain"], h == c["host"] and not dev(c)  # a dev config's services host runs no site
    channels = ("discord_webhook", "sns_topic", "email")
    worlds = [{"name": n, "title": table(c, n).get("list_name") or table(c, n)["name"], "id": w["id"], "port": 7790 + w["id"],
               "tick_ms": tick_ms(c, n)} for n, w in c["worlds"].items() if host(c, n) == h]
    return {
        "name": d or c["address"], "brand": site_name(c), "data_dir": c["data_dir"], "worlds": worlds,
        "http": {"wiki": c["wiki"]["port"], "web": c["web"]["port"]} if here else {},
        "containers": [f"academy-{w['name']}-{s}-1" for w in worlds for s in ("server", "db")]
                      + ([f"academy-services-{s}-1" for s in ("wiki", "web") + (("tls",) if d else ())] if here else []),
        "tls": [d, f"www.{d}", f"wiki.{d}", *(f"w{w['id']}.play.{d}" for w in worlds if not str(c["worlds"][w["name"]].get("bind", "")).startswith("127.")),
                *([f"play.{d}"] if worlds else [])] if d and here else [],
        "backup_s3": c["backup_s3"],
        "thresholds": {k: v for k, v in a.items() if k not in channels},
        **({"alerts": {k: a[k] for k in channels if a.get(k)}, "mail": c.get("mail") or {}} if alerts else {}),
    }


def bind(c: dict, world: str) -> str:
    """The address a world's ports are published on: its own `bind`, else config's."""
    return c["worlds"][world].get("bind", c["bind"])


def toml(v: object) -> str:
    return json.dumps(v)  # TOML's strings, numbers and booleans are JSON's


def web_play(c: dict, world: str) -> bool:
    """Whether the browser client (webclient/) plays this world: config.yaml's web.play on a public host, a world others reach."""
    return bool(c["web"].get("play") and c["domain"]) and not str(c["worlds"][world].get("bind", "")).startswith("127.")


def table(c: dict, world: str) -> dict:
    """A world's settings before rendering: common, its role's, config's defaults, then its own."""
    w = c["worlds"][world]
    role = {k: v for k, v in ROLES.get(w.get("role", world), {}).items() if k not in META}
    values = {**COMMON, **(PUBLIC if c.get("domain") else {}), "owners": c["owners"], **role, **c["defaults"]}
    values.update({k: v for k, v in w.items() if k not in META})
    if values.get("lean"):
        values.update({k: v for k, v in LEAN.items() if k not in w and k not in c["defaults"]})
    values["world_id"] = str(w["id"])
    values.setdefault("name", world)
    values.setdefault("activity", "")
    values["name_ge"] = values["name"]
    # the group's name on a public host (Express's: "OSRS Academy"), which the sign-in pages show on every world of it
    if c.get("domain") and "express" in c["worlds"]:
        values.setdefault("site_name", c["worlds"]["express"].get("name") or ROLES["express"]["name"])
    if w.get("open"):
        values["agent_http_open"] = True  # the agent layer's HTTP answers without the operator token (docs: SECURITY)
    if web_play(c, world):  # the browser client's way in, which the proxy's /wire passes on (caddyfile)
        values.update(websocket_enabled=True, websocket_origins=play_origin(c))
    here = host(c, world) == c["host"]
    if c["seats"].get("serve"):  # the seat server's address; a game's bots use it only with its own rl_bots_<game> on
        values.setdefault("rl_seats_url", SEATS_URL if c["rl_image"] and here else f"http://{c['address']}:{c['seats'].get('port', SEATS_PORT)}")
        # the spaces the server was started with (--game): a person's game is handed over only where it serves the space
        values.setdefault("rl_seats_games", ",".join(c["seats"].get("games") or {}))
    if values.pop("rl_members", False):  # the Group Finder's RL members, through the fight server (services.yml rlfight or fight)
        values.setdefault("rl_fight_url", FIGHT_URL if here else f"http://{c['address']}:{FIGHT_PORT}")
    if values.get("rl_fight_url"):  # a world's own fight server for its Group Finder's RL members, and how it reaches the
        # world: by name on its network where the server is the one there (its agent port may listen on loopback only)
        values.setdefault("rl_fight_world", (inside_url(c, world) if values["rl_fight_url"] == FIGHT_URL and here
                                             else f"http://{address(c, world)}:{7790 + int(w['id'])}") + "/mcp")
    return values


def meta(c: dict, world: str, key: str, default: object = None) -> object:
    """A world's own key, else its role's."""
    w = c["worlds"][world]
    return w.get(key, ROLES.get(w.get("role", world), {}).get(key, default))


def group(c: dict, world: str) -> str:
    return meta(c, world, "group", world)


def saves(c: dict, world: str) -> str:
    """The save directory a world mounts as its data/players: its home's, or its own with `saves: own` (a world that
    logs in against its group's database and keeps its own characters)."""
    h = home(c, world)
    if meta(c, world, "saves") == "own":
        if h == world:
            raise SystemExit(f"config.yaml: worlds.{world} has saves: own, which needs a group whose home is another world")
        return "./data/players"
    return "./data/players" if h == world else f"../{h}/data/players"


def home(c: dict, world: str) -> str:
    """The first world of this world's account group: it runs the group's database and keeps its saves."""
    return next(k for k in c["worlds"] if group(c, k) == group(c, world))


def world_list(c: dict) -> str:
    """Every world's row in the world list, "id|name|ip|activity|group|flags|number"; flags, comma-separated: "unlisted",
    "ownsaves" (its own characters in the group's accounts), "questing" (the speedrun world's tag) and "beta" (the
    manual-test world's). The row's name is the world's list_name (what it is for, in the world hopper), else its name
    (the server's own, which the game speaks: the welcome line, the friends list's title, the default clan). The number is
    the one players see for it (DEFAULT_NUMBERS), its id the one its ports and names follow."""
    rows = []
    for k, w in c["worlds"].items():
        t = table(c, k)
        flags = ",".join(f for f, on in (("unlisted", meta(c, k, "unlisted", False)), ("ownsaves", meta(c, k, "saves") == "own"),
                                         ("questing", t.get("questing", False)), ("beta", t.get("manual_tests", False))) if on)
        rows.append(f'"{w["id"]}|{t.get("list_name") or t["name"]}|{address(c, k)}|{t["activity"]}|{group(c, k)}|{flags}|{w["number"]}"')
    return "[" + ", ".join(rows) + "]"


def world_agents(c: dict, world: str) -> list:
    """The agent layers of the other worlds of `world`'s account group as it reaches them, "id|url" each (platform.accounts
    .Characters): by container name on the home's network, which every world of the group joins (world.group.yml), so
    one MCP endpoint carries a call for a character on another world there."""
    return [f"{w['id']}|http://academy-{k}-server-1:{7790 + w['id']}" for k, w in c["worlds"].items() if k != world and group(c, k) == group(c, world)]


def render(c: dict, world: str, db_password: str = "", db_user: str = "") -> str:
    values = {toml_key: toml(v) for toml_key, v in table(c, world).items() if toml_key not in ("unlisted", "list_name")}
    values.update(database_password=toml(db_password), world_list=world_list(c))
    values["default_clan"] = toml(table(c, home(c, world))["name"])  # the group's worlds share the Global channel (platform.live.GlobalChannel)
    if db_user:  # the worlds' own user (deploy/host/db-user.sh), not upstream's root
        values["database_username"] = toml(db_user)
    if values.get("fixtures") == "true" and "express" in c["worlds"] and world != "express" and group(c, world) == group(c, "express"):
        raise SystemExit(f"config: {world} shares the Express world's accounts, so it can't have fixtures")
    if values.get("tester") and values.get("manual_tests") != "true":
        raise SystemExit(f"config: {world} is not the Beta world (manual_tests), so it can't have a tester that never dies")
    if home(c, world) != world:  # the group's database runs in the home's compose project, reached on its network
        values["database_address"] = toml(f"academy-{home(c, world)}-db-1")
    if world_agents(c, world):  # the group's other worlds' agent layers: an MCP call or a deletion for a character there
        values["world_agents"] = toml(world_agents(c, world))
    out, seen = [], set()
    for line in BASE.read_text().splitlines():
        m = re.match(r"^(\w+)\s*=\s*(.*)$", line)
        if m and m.group(1) in values:
            rest = m.group(2)
            comment = rest[rest.index("#"):] if "#" in rest else ""
            out.append(f"{m.group(1)} = {values[m.group(1)]} {comment}".rstrip())
            seen.add(m.group(1))
        else:
            out.append(line)
    for k in [k for k in values if k not in seen]:  # academy keys go under the section the server reads them from
        section = ACADEMY_KEY_SECTION.get(k, "world")
        i = next(i for i, l in enumerate(out) if l.strip() == f"[{section}]") + 1
        out.insert(i, f"{k} = {values[k]}")
    return "\n".join(out) + "\n"


def tick_ms(c: dict, world: str) -> int:
    t = table(c, world)
    if "tick_ms" in t:
        return int(t["tick_ms"])
    return json.loads(PRESETS.read_text())["presets"][t["preset"]]["dials"]["tick_ms"]


def env(c: dict, world: str) -> dict:
    wid = c["worlds"][world]["id"]
    return {"WORLD_ID": wid, "GAME_PORT": 43594 + wid, "WS_PORT": 53594 + wid, "AGENT_PORT": 7790 + wid,
            "TICK_MS": tick_ms(c, world), "HEAP": c["worlds"][world].get("heap", "6g" if world == "express" else "4g"),
            # where the world's ports are published: its own `bind`, else config's; the agent layer's HTTP its own
            # `agent_bind` (the world's, else config's), else as the game's. A world of fixtures and dev commands (dev)
            # or an agent layer behind a reverse proxy stays off the public address this way
            "BIND": bind(c, world), "AGENT_BIND": c["worlds"][world].get("agent_bind", c.get("agent_bind") or bind(c, world)),
            # a world other machines reach opens no login with 2009scape's published key (platform.accounts.LoginKey)
            "LOGIN_KEY_REQUIRED": "1" if exposed(c, world) else "",
            "ACCOUNT_HOME": home(c, world), "SAVES": saves(c, world),
            "HOME_SAVES": "./data/players" if home(c, world) == world else f"../{home(c, world)}/data/players",
            **({"WEB_PLAY": "1"} if web_play(c, world) else {}),  # deploy/docker/world.web.yml publishes WS_PORT on loopback
            "WALL_RUN": c["rl_wall_run"],  # world.yml: the one run under rl-runs whose match folders it mounts writable
            **({"CPUSET": str(c["worlds"][world]["cpuset"])} if c["worlds"][world].get("cpuset") else {}),
            # the world's network pinned to its `subnet` (CIDR) under its `bridge` name (default br-academy-<id>), for a host's
            # firewall rules to name: deploy/docker/world.subnet.yml. Unset: Docker picks them
            **({"WORLD_SUBNET": str(ipaddress.ip_network(str(c["worlds"][world]["subnet"]))),
                "WORLD_BRIDGE": str(c["worlds"][world].get("bridge") or f"br-academy-{wid}")} if c["worlds"][world].get("subnet") else {})}


def wiki_url(c: dict) -> str:
    """The wiki as the worlds reach it, for the agents' wiki tool and Quest Helper's guides: wiki.world_url where the
    worlds reach it another way than players do (its container by name, where a host's firewall keeps 443 from the
    worlds); else on a public host (a `domain`) its TLS name, since the host's own address on the wiki's port is closed
    from outside and a world's request goes out by that address (else the wiki tool answers "unreachable")."""
    return c["wiki"].get("world_url") or c["wiki"].get("url") or (f"https://wiki.{c['domain']}" if c["domain"] else f"http://{c['address']}:{c['wiki']['port']}")


def client(c: dict, world: str) -> dict:
    """The client's config.json for a world: it dials JS5 on js5_port and login on server_port + world, and its world
    hopper asks each world on server_port + that world's id (rt4.AcademyHop.port), so server_port is the base port, never a
    world's own: as world 0 at 43600 the hopper asked 43605 for world 5 and listed every world OFF."""
    t, wid, a = table(c, world), c["worlds"][world]["id"], address(c, world)
    port = 43594 + wid
    dials = json.loads(PRESETS.read_text())["presets"][t["preset"]]["dials"]
    agent = public_url(c, world)
    return {"ip_address": a, "ip_management": a, "server_port": 43594, "wl_port": port, "js5_port": port, "world": wid,
            "world_number": c["worlds"][world]["number"],
            "world_name": t.get("list_name") or t["name"],
            "tick_ms": tick_ms(c, world), "xp_curve_divisor": t.get("xp_curve_divisor", dials["xp_curve_divisor"]),
            "copilot_url": agent, "orb_url": c["orb_url"] or agent, "wiki_url": wiki_public_url(c),
            "discord_url": c["web"].get("discord", ""), "ai_play": ai_play(c), "brand": c["web"].get("name", ""),
            "mouseWheelZoom": True, "pluginsFolder": "plugins"}


def web_client(c: dict) -> dict:
    """The browser client's config.json: the downloadable client's, and `wire`, where a world's game port answers a
    WebSocket ({world}: the port less 43594)."""
    return {**friends(c), "update_url": "", "wire": f"wss://w{{world}}.play.{c['domain']}/wire"}


def friends(c: dict) -> dict:
    """The downloadable client's config.json (the zips a ship places for players, the phone's app): the Express world's own
    with the update check on (with a `domain`, the public names already), and config.yaml's `friends:` keys over it where
    players reach the worlds at another address than this machine does (a tailnet), with an `invite_note` for the
    Share button."""
    world = "express" if "express" in c["worlds"] else next(iter(c["worlds"]))
    # the Share button copies the website's download page; the update check asks the TLS proxy's files (caddyfile), the
    # world only when they do not serve
    site = {"site_url": f"https://{c['domain']}", "update_url": f"https://{c['domain']}{CLIENT_FILES}"} if c["domain"] else {}
    return {**client(c, world), "update_check": True, **site, **c["friends"]}


def releases_repo(c: dict) -> str:
    """The public repository whose releases carry each client build ("owner/name"), when `web.releases` is on and
    `web.repo` names a GitHub repository; else empty. A ship then makes the build's release (deploy/ship/ship.sh), and the
    website's downloads point at its files."""
    w = c.get("web") or {}
    m = re.fullmatch(r"https://github\.com/([\w.-]+/[\w.-]+?)/?", str(w.get("repo") or ""))
    return m.group(1) if w.get("releases") and m else ""


def downloads_url(c: dict) -> str:
    """Where players download the client, a system's name after it: the website's /download/ behind a `domain` (which
    sends them to the TLS proxy's file), else the agent layer the downloadable client itself reaches."""
    return f"https://{c['domain']}/download/" if c["domain"] else friends(c)["copilot_url"].rstrip("/") + "/api/client/download/"


def services_env(c: dict) -> dict:
    m, a, s = c["model"], c["agents"], c["seats"]
    selfhost = bool(m.get("selfhost"))
    first = next(iter(c["worlds"]))
    away = [w for w in c["worlds"] if host(c, w) != c["host"]]
    image = c["rl_image"]
    fights = fight_ports(c)
    return {
        # a public host's wiki carries the site's name and a way back to it (wiki/site/serve.py); none without a domain
        "SITE_URL": f"https://{c['domain']}" if c["domain"] else "", "SITE_NAME": table(c, "express")["name"] if c["domain"] and "express" in c["worlds"] else "",
        "WIKI_PORT": c["wiki"]["port"], "WEB_PORT": c["web"]["port"], "WIKI_URL": wiki_url(c), "BIND": c["bind"], "VIEWER_PORT": c["viewer"]["port"],
        # the 3D viewer (a review tool: its marks and its Report button ask nobody who they are) and the seat server
        # (no check of its callers) publish where their own `bind` says, else config's
        "VIEWER_BIND": c["viewer"].get("bind", c["bind"]), "SEATS_BIND": s.get("bind", c["bind"]),
        "AGENT_URL": public_url(c, first),  # the wiki's Connect your AI links: the public name with a domain
        "DOWNLOADS_URL": downloads_url(c),  # the wiki's "Playing from another computer" links (wiki/site/render.py)
        "OSRS_WORLD_HOST": c["address"], "OSRS_OWNERS": ",".join(c["owners"]),
        "OSRS_LLM_URL": "http://model:8000/v1" if selfhost else m.get("url", ""),
        "OSRS_LLM_MODEL": m.get("name", "") or ("qwen4-35b-nvfp4" if selfhost else ""),
        "OSRS_LLM_MAX_CONCURRENCY": m.get("max_concurrency", 8),
        # vLLM's share of the GPU's memory (the host's RAM where the GPU shares it), its KV cache and context: smaller while RL
        # trainers share the host (model: {gpu_memory: 0.25, kv_cache_bytes: 4e9, max_len: 32768})
        "OSRS_LLM_GPU_MEMORY": m.get("gpu_memory", 0.37), "OSRS_LLM_KV_BYTES": int(float(m.get("kv_cache_bytes", 15569256448))),
        "OSRS_LLM_MAX_LEN": int(m.get("max_len", 131072)),
        # site: the wiki, the website and the viewer, which a dev config runs nowhere (the public host has them)
        "COMPOSE_PROFILES": ",".join(p for p, on in (("site", not dev(c)), ("residents", a.get("residents")), ("copilot", a.get("copilot") and not dev(c)),
                                                     ("selfhost", selfhost), ("seats", s.get("serve") and not image),
                                                     ("rl-seats", s.get("serve") and image), ("rl-fight", fights),
                                                     ("rl-arena", c["rl_wall"] and image),
                                                     ("ladder-bots", c["ladder_bots"] and image),
                                                     ("discord-player", c["discord_player"]),
                                                     ("bridge", away), ("tls", c["domain"])) if on),
        # the fight server's worlds, each by its agent port, with the host's research token (services.yml rlfight)
        **({"FIGHT_TOKENS": " ".join(f"--token {p}=/tmp/token" for p in fights)} if fights else {}),
        # its fights kept for training (rs_rl.livelog, <data_dir>/rl-runs/live) where one of its worlds asks (rl_log_live)
        **({"FIGHT_LOG": "--log-dir /live"} if any(str(table(c, w).get("rl_log_live")).lower() == "true" for w in c["worlds"]
                                                    if 7790 + c["worlds"][w]["id"] in fights) else {}),
        # the champions' wall (services.yml rlarena): the world it stands in, by name on its network, and its run's folder
        **({"WALL_URL": inside_url(c, c["rl_wall"]), "WALL_RUN": c["rl_wall_run"]} if c["rl_wall"] and image else {}),
        # the house's Bench bots (services.yml ladderbots): the world whose Ladder they play, by name on its network
        **({"LADDER_BOTS_URL": inside_url(c, c["ladder_bots"])} if c["ladder_bots"] and image else {}),
        # the character the Discord server steers (services.yml discordplayer): each key of the block as the agents'
        # config.yaml reads it, and its world by name on its network
        **({**{f"DISCORD_PLAYER_{k.upper()}": v for k, v in c["discord_player"].items()},
            "DISCORD_PLAYER_WORLD": inside_url(c, c["discord_player"]["character"].split("@")[1]),
            "DISCORD_PLAYER_CAMERA": camera_world(c, c["discord_player"]["character"].split("@")[1]),
            "DISCORD_PLAYER_MAP_URL": f"https://{c['domain']}/map?" + urllib.parse.urlencode(
                {"follow": c["discord_player"]["character"].split("@")[0], "world": c["worlds"][c["discord_player"]["character"].split("@")[1]]["id"]}),
            } if c["discord_player"] else {}),
        # only when on (so an unchanged config restarts nothing): the seat server's port, its GPU memory cap (GB of the
        # host's shared RAM), its checkpoints by policy key, each minigame's by its space (games: {stealingcreation:
        # /runs/r21-sc-s1/pool/u650.pt}) and the CPUs it runs on (cpuset: the host's performance cores 5-9,15-19 held its
        # compute's p95 at 34-37 ms beside the trainers, against 60 without them; empty: any)
        **({"SEATS_PORT": s.get("port", SEATS_PORT), "SEATS_MEM_GB": s.get("mem_gb", 4), "SEATS_CPUSET": s.get("cpuset", ""),
            "SEATS_POLICIES": " ".join([f"--policy {k}={v}" for k, v in (s.get("policies") or {}).items()] +
                                       [f"--game {k}={v}" for k, v in (s.get("games") or {}).items()])} if s.get("serve") else {}),
        **{f"OSRS_MCP_URL_{w.upper()}": f"http://{address(c, w)}:{7790 + c['worlds'][w]['id']}/mcp"
           for w in c["worlds"]},
        # the worlds on another machine still answer at this host's address (old clients' configs, a tailnet's or a
        # reverse proxy's names for this host): each one's game, browser and agent ports, forwarded by the bridge
        **({"BRIDGE": " ".join(f"{p}={address(c, w)}:{p}" for w in away for p in
                               (43594 + c["worlds"][w]["id"], 53594 + c["worlds"][w]["id"], 7790 + c["worlds"][w]["id"]))} if away else {}),
        # the residents' fight tool's policy server (the fight server): only when set, so an unset one moves nothing
        **({"OSRS_FIGHT_URL": a["fight_url"]} if a.get("fight_url") else {}),
        # the website's released models (web: {research_dir}); unset, services.yml mounts <data_dir>/web/research
        **({"RESEARCH_DIR": c["web"]["research_dir"]} if c["web"].get("research_dir") else {}),
        # the site's own pages and static files (web.site_dir, a folder under data_dir): services.yml mounts it at /site
        **({"SITE_DIR": site_dir(c)} if site_dir(c) else {}),
    }


IMAGES = {"server": "academy", "wiki": "academy-wiki", "viewer": "academy-viewer", "web": "academy-web", "camera": "academy-camera"}  # deploy/docker/Dockerfile's target: its image
PUBLISHED = ("rl", "agents")  # the research half's images (deploy/publish.sh), each run as academy-<name>
# the commit each was last published from (deploy/publish.sh writes it, the publish's commit carries it): the registry's
# tags are immutable, so an image is named by its commit, never by a tag that moves
PINS = ROOT / "deploy/published.json"


def services_containers(c: dict) -> list[str]:
    """The containers deploy/docker/services.yml runs under this config's profiles (services-env's COMPOSE_PROFILES), by
    name (its container_name, else compose's academy-services-<service>-1): what `stack.sh up services` keeps running."""
    import yaml
    on = set(filter(None, services_env(c)["COMPOSE_PROFILES"].split(",")))
    svc = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]
    return [v.get("container_name") or f"academy-services-{k}-1" for k, v in svc.items() if not v.get("profiles") or on & set(v["profiles"])]


def fight_ports(c: dict) -> list[int]:
    """The fight server's worlds, by agent port: this machine's worlds whose Group Finder fills with RL members through it.
    It is the published academy-rl image's on every host (services.yml rlfight), a dev world's as the public host's, so
    its members play the policy and observations the pinned commit has."""
    return [7790 + w["id"] for n, w in c["worlds"].items() if host(c, n) == c["host"] and table(c, n).get("rl_fight_url") == FIGHT_URL]


def rl_files(c: dict) -> list[str]:
    """The academy-rl image's checkpoints, as paths under rl-runs: each policy the fight server (and with rl_image the seat
    server) loads from research/rl/league/fight.json (its one model while set, else fight()'s default, the Fight Cave's and
    every target's) and, with rl_image, config's seats checkpoints under /runs, each with its run's manifest.json
    (rs_rl.fight.task_of reads a policy's task there). A GPU host's own seats load its own runs: nothing of theirs copied."""
    if not c["rl_image"] and not fight_ports(c):
        return []
    t = json.loads((ROOT / "research/rl/league/fight.json").read_text())
    names = [t["model"]] if t.get("model") else [t.get("policy"), (t.get("caves") or {}).get("policy"),
                                                 *((e or {}).get("policy") for e in (t.get("targets") or {}).values())]
    out = []
    for n in dict.fromkeys(n for n in names if n):
        run, _, unit = n.partition("/")
        if not unit:
            raise SystemExit(f"research/rl/league/fight.json: {n!r} names no checkpoint (<run>/u<update>), which rl_image needs to copy")
        out +=[f"{run}/manifest.json", f"{run}/checkpoints/{unit}.pt"]
    if not c["rl_image"]:
        return out
    s = c["seats"]
    out += [v.removeprefix("/runs/") for v in [*(s.get("policies") or {}).values(), *(s.get("games") or {}).values()] if str(v).startswith("/runs/")]
    if c["rl_wall"]:  # the wall's stretches by run (rs_rl.arena.stretches); it stands fight.json's one model in them
        out.append(f"{c['rl_wall_run']}/wall.json")
    return list(dict.fromkeys(out))


def rl_sha256(f: str) -> str:
    """The sum fight.json pins for [f], a path under rl-runs: its one model's checkpoint's `model_sha256` (a
    release's SHA256SUMS sits on the host that serves the file), else empty."""
    t = json.loads((ROOT / "research/rl/league/fight.json").read_text())
    run, _, unit = str(t.get("model") or "").partition("/")
    return str(t.get("model_sha256") or "") if unit and f == f"{run}/checkpoints/{unit}.pt" else ""


def wiki_args(c: dict) -> dict:
    """The wiki image's build arguments (deploy/docker/Dockerfile): the public addresses its pages' links are written with as
    its database is built, so a wiki image is one config's."""
    e = services_env(c)
    site = {"MAP_URL": f"https://{c['domain']}/map"} if c["domain"] else {}  # the pages' tiles open the website's live map
    no_ai = {} if ai_play(c) else {"AI_PLAY": "0"}  # its pages about AI play left out (wiki/site/build.py without_ai_play)
    # its notes on the holiday rares by where this server's come from (wiki/site/differences.py)
    seasons = {"HOLIDAY_SEASONS": "1"} if c["defaults"].get("holiday_seasons") is True else {}
    # its pages in the server's own terms (wiki/site/edition.py): under its name, and of one world at 2009's rates where that is all it runs
    name = {"SITE_NAME": c["web"]["name"]} if c["web"].get("name") else {}
    one = {"ONE_WORLD": "1"} if [table(c, w).get("preset") for w in c["worlds"]] == ["authentic"] else {}
    return {"AGENT_URL": e["AGENT_URL"], "DOWNLOADS_URL": e["DOWNLOADS_URL"], **site, **no_ai, **seasons, **name, **one}


def image(c: dict, target: str, sha: str) -> str:
    """A commit's image of one of the Dockerfile's targets. Without a registry, the name its host builds it under:
    academy:<sha>, and the services' untagged names (deploy/docker/services.yml). With one, the registry's repository of that
    name at the tag <sha>: the build host pushes it there, and a host pulls it and gives it the local name. The wiki's
    tag also carries eight hex digits of its build arguments, so two configs' wikis of one commit never share a tag. The
    camera has no repository of its own: it is the viewer's at the tag camera-<sha>."""
    name = IMAGES[target]
    if not c["registry"]:
        return f"{name}:{sha}" if target == "server" else name
    if target == "camera":
        return f"{c['registry']}/{IMAGES['viewer']}:camera-{sha}"
    args = "-" + hashlib.sha256(lines(wiki_args(c)).encode()).hexdigest()[:8] if target == "wiki" else ""
    return f"{c['registry']}/{name}:{sha}{args}"


def published(c: dict, name: str) -> str:
    """The research half's image [name] as the deploy pulls it: config.yaml's images.<name>, else the commit
    deploy/published.json pins, as `just research publish <name>` pushed it (the registry's academy-<name>@<digest>, the
    pin's "<commit>@sha256:..."; a pin from before digests by its tag) or built it on the host (academy-<name>:<commit>);
    "" when none is pinned."""
    if c["images"].get(name):
        return str(c["images"][name])
    pin = json.loads(PINS.read_text()).get(name, "") if PINS.is_file() else ""
    if not pin:
        return ""
    # a commit, and the digest the registry gave its push: the ref goes into shell lines over ssh (stack.sh), and a tag
    # alone can be pushed again once a lifecycle rule has expired it, by whoever holds the push key
    m = re.fullmatch(r"([0-9a-f]{7,40})(@sha256:[0-9a-f]{64})?", str(pin))
    if not m:
        raise SystemExit(f"deploy/published.json: {name} is {pin!r}, not a commit (with @sha256:<digest>): just research publish {name}")
    tag, digest = m.groups()
    if not c["registry"]:
        return f"academy-{name}:{tag}"
    return f"{c['registry']}/academy-{name}{digest}" if digest else f"{c['registry']}/academy-{name}:{tag}"



def stale(c: dict, name: str, ref: str = "main") -> str:
    """Why the image deploy/published.json pins for [name] is behind [ref]: research/<name>, its whole build context,
    moved since the pinned commit, or the pin is no commit here; empty when it is current, unpinned, unused by this config,
    or config.yaml names the image itself. `just ship` publishes a stale one from main first, so a ship never runs an older image."""
    pin = json.loads(PINS.read_text()).get(name, "") if PINS.is_file() else ""
    # an image this config runs nothing from (agents: no residents, no co-pilot, no Discord player) waits for a config that does
    if c["images"].get(name) or not pin or (name == "agents" and not (c["agents"].get("residents") or c["agents"].get("copilot") or c["discord_player"])):
        return ""
    commit = str(pin).split("@")[0]
    git = lambda *a: subprocess.run(["git", "-C", str(ROOT), *a], capture_output=True)
    if git("cat-file", "-e", f"{commit}^{{commit}}").returncode:
        return f"its pin {commit} is no commit here"
    return f"research/{name} moved since {commit}" if git("diff", "--quiet", commit, ref, "--", f"research/{name}").returncode else ""

# what a listed world is, in a few words (the website's world list): by its role where the role says it, else its preset
WEB_ABOUT = {"authentic": "2009's rates: about 1,500 hours to max.", "express": "About 30 hours to max, with every quest done.",
             "quest": "Timed quest speedruns with leaderboards.",
             "beta": "For testing new content and reproducing bug reports."}
# the public worlds in the hopper's order, and the boards the website's hiscores keep of each: Beta is a test world (its
# characters are set up and reset for testing) and ranks nobody; Questing's characters are reset for every run, so its
# boards are the speedruns
WEB_WORLDS = ("normal", "express", "quest", "beta")
WEB_BOARDS = {"quest": ["speedruns"], "beta": []}
# the worlds the website's live map shows: the players' worlds; Beta (a test world) and a dev world never
MAP_WORLDS = ("normal", "express", "quest")
MCP_PAGE = "Connect_your_AI"  # the player's MCP setup page in the wiki: the website links this slug


def mail_config(c: dict) -> dict:
    """The website's mail sender (config.yaml `mail:`; web/serve.py Mail), which mails password-reset links. `backend`:
    `smtp` (host, port 587, starttls), `ses` (Amazon SES by its SMTP endpoint in `region`, us-east-1 unless named) or
    `log` (the mail goes to the website's log: development only); none: no mail, and the site says recovery is not
    available. The sender is `from`, else no-reply@<domain>, named as the site (site_name). `style: html` sends each mail
    in the site's look beside its plain text; `caps: {day, month}` keeps a real sender under a service's allowance. The
    SMTP user and password are the host's secrets (MAIL_USER, MAIL_PASSWORD in secrets.env), never here."""
    m = c["mail"]
    backend = m.get("backend") or ""
    if backend not in ("", "log", "smtp", "ses"):
        raise SystemExit(f"config.yaml: mail.backend is {backend!r}; it is smtp, ses or log")
    if not backend:
        return {}
    out = {"backend": backend, "from": m.get("from") or (f"no-reply@{c['domain']}" if c["domain"] else ""), "name": site_name(c)}
    if m.get("style"):  # html: each mail also in the site's look (web/mailstyle.py)
        out["style"] = m["style"]
    if m.get("caps"):  # {day, month}: the most mail a real sender sends (web/mailcaps.py)
        out["caps"] = {"day": int(m["caps"]["day"]), "month": int(m["caps"]["month"])}
    if backend != "log":
        host = m.get("host") or (f"email-smtp.{m.get('region') or 'us-east-1'}.amazonaws.com" if backend == "ses" else "")
        if not host or not out["from"]:
            raise SystemExit("config.yaml: mail needs a host (smtp) and a sender (`from`, or a `domain`)")
        out.update(host=host, port=int(m.get("port") or 587), starttls=bool(m.get("starttls", True)))
    return out


def site_dir(c: dict) -> str:
    """web.site_dir: the folder under data_dir whose pages/ and static/ files take the place of the website's own of the
    same name (another server's home page, terms and film); empty: none."""
    d = str(c["web"].get("site_dir") or "").strip("/")
    if d and (d.startswith("~") or ".." in Path(d).parts):
        raise SystemExit(f"config.yaml: web.site_dir is a folder under data_dir (site), not {d!r}")
    return d


def web_config(c: dict) -> dict:
    """The website's config (web/serve.py): the worlds it lists (web.worlds; by default every public world the config
    names: Normal, Express, Questing and Beta) with their agent layers, the boards each keeps and its public /mcp where
    players' own AIs may play there, the world signups go to (the listed worlds' account home), and config.yaml's `web:` links and reels
    (wiki_url, repo, writeup, contact, reel_player, reel_research: each a URL, empty until there is one; repo_name,
    the repository's name, default osrs-academy).
    `web.research_dir` (the released models' files, default <data_dir>/web/research) goes by the services' environment."""
    w = c["web"]
    listed = w.get("worlds") or [n for n in WEB_WORLDS if n in c["worlds"]] or list(c["worlds"])[:1]
    for n in listed:
        if n not in c["worlds"]:
            raise SystemExit(f"config.yaml: web.worlds names {n!r}, which is not a world")
    url = lambda n: inside_url(c, n)
    first = "express" if "express" in listed else listed[0]
    wiki = (w.get("wiki_url") or wiki_public_url(c)).rstrip("/")
    return {
        "worlds": [{"id": c["worlds"][n]["id"], "number": c["worlds"][n]["number"], "name": table(c, n).get("list_name") or table(c, n)["name"],
                    "about": c["worlds"][n].get("about") or WEB_ABOUT.get(n) or WEB_ABOUT.get(table(c, n).get("preset"), ""), "url": url(n), "home": n == first,
                    "boards": WEB_BOARDS.get(n, ["skills", "wealth"]),
                    "map": n in MAP_WORLDS,
                    # where a player's own AI connects, on a world that lets every account's (copilot_for_all)
                    "mcp": public_url(c, n) + "/mcp" if table(c, n).get("copilot_for_all") and ai_play(c) else ""} for n in listed],
        "signup": url(home(c, first)),
        "site": f"https://{c['domain']}" if c["domain"] else f"http://{c['address']}:{w['port']}",  # where a mailed link leads
        "mail": mail_config(c),
        "links": {"wiki": wiki, "mcp": f"{wiki}/w/{MCP_PAGE}", "repo": w.get("repo", ""), "discord": w.get("discord", ""), "writeup": w.get("writeup", ""),
                  "contact": w.get("contact", ""),
                  "play": play_origin(c) + "/" if w.get("play") and c["domain"] else ""},  # the browser client; the pages have no word of it without one
        "reels": {"player": w.get("reel_player", ""), "research": w.get("reel_research", "")},
        "repo_name": w.get("repo_name", "osrs-academy"),  # the public repository's name: the folder a clone makes
        "name": site_name(c),
        "ai_play": ai_play(c),  # off: the site has no word of AI play (each page's no-AI form) and AI_PAGES answer 404
        "hide": list(dict.fromkeys((w.get("hide") or []) + ([] if ai_play(c) else AI_PAGES))),  # pages this site does not have
        "map_hide_wilderness": bool(c["defaults"].get("map_hide_wilderness")),  # the live map shows nobody in the Wilderness
        **({"site_dir": "/site"} if site_dir(c) else {}),  # the site's own files, where services.yml mounts them
        # where a client zip is, never through the website: the TLS proxy's file of the world's build, else the world's own
        "downloads": (f"https://github.com/{releases_repo(c)}/releases/download/client-{{build}}/{{file}}" if releases_repo(c)
                      else f"{CLIENT_FILES}/{{build}}/{{file}}" if c["domain"] else downloads_url(c) + "{key}"),
    }


def get(c: dict, key: str) -> str:
    if key == "worlds":
        return " ".join(c["worlds"])
    if key == "dev":
        return "true" if dev(c) else ""
    if key == "dev_worlds":
        return " ".join(dev_worlds(c))
    if key == "player_worlds":
        return " ".join(player_worlds(c))
    if key == "hosts":
        return " ".join(hosts(c))
    if key == "owners":
        return ",".join(c["owners"])
    if key == "wiki_port":
        return str(c["wiki"]["port"])
    if key == "viewer_port":
        return str(c["viewer"]["port"])
    if key in ("rl_image", "research"):
        return "true" if c[key] else ""
    if key == "web_play":  # the browser client, at https://play.<domain>/ (webclient/scripts/place.sh)
        return "true" if c["web"].get("play") and c["domain"] else ""
    if key == "web_port":
        return str(c["web"]["port"])
    if key == "wiki_url":
        return services_env(c)["WIKI_URL"]
    if key == "downloads_url":
        return downloads_url(c)
    if key == "host_cron":  # the host's jobs (backups, health, the check) on a `host: local` that runs the worlds for good
        return "true" if c.get("host_cron") else ""
    if key == "game_feed_worlds":  # the worlds whose game feed the host posts to Discord (ops.game_feed, the world's game_feed)
        return " ".join(w for w in c["worlds"] if c["ops"].get("game_feed") and table(c, w).get("game_feed")) if not dev(c) else ""
    if key == "game_feed_channel":
        return str(c["ops"].get("game_feed_channel") or "")
    if key == "releases_repo":
        return releases_repo(c)
    if key == "brand":  # the client's name: its window, zips and apps (client/justfile friends-zips)
        return client_brand(c)
    if key == "brand_file":
        return brand_file(c)
    if key == "client_icon":
        return client_icon(c)
    if key == "client_linux":  # the players' zips include a Linux one (client/justfile friends-zips)
        return "true" if c.get("client_linux") else ""
    if key == "host_agent":  # the staff portal's Capacity page's host agent (deploy/host/hostagent.py); host_agent: false, none
        return "" if c.get("host_agent") is False else "true"
    if key == "viewer_unprivileged":  # the 3D viewer as the host user, with no capabilities (deploy/docker/services.viewer.yml)
        return "true" if c.get("viewer_unprivileged") else ""
    if key == "services_env_copy":  # the services' secrets (secrets.env) kept in each build's .env.services once they are up
        return "" if c.get("services_env_copy") is False else "true"
    if key == "backup_cron":  # the nightly backup's crontab time: backup_at, "HH:MM" in the host's own time, else 04:30
        return backup_cron(c)
    if key not in ("host", "test_host", "test_cpuset", "data_dir", "address", "bind", "orb_url", "backup_copy_to", "backup_s3", "reports_s3", "login_modulus", "client_signing_key", "client_update_key", "mac_sign_id", "domain", "registry", "build_host", "rl_runs_from", "rl_wall_run"):
        raise SystemExit(f"config.py get: no key {key!r}")
    return str(c[key])


def backup_cron(c: dict) -> str:
    """backup_at ("HH:MM", the host's local time; default 04:30) as a crontab's minute and hour."""
    at = str(c.get("backup_at") or "04:30")
    m = re.fullmatch(r"([01]?\d|2[0-3]):([0-5]\d)", at)
    if not m:
        raise SystemExit(f"config.yaml: backup_at is HH:MM, not {at!r}")
    return f"{int(m[2])} {int(m[1])}"


def test_host_check(c: dict, h: str) -> str:
    """Why <h> may not compile or test a checkout's server under this config, or "": a machine that runs players' worlds
    or their site holds their secrets and saves, and a branch's build runs whatever its code and dependencies do
    (security review A6). Its tests and compiles go to another machine, test_host."""
    players = player_worlds(c)
    if h in {host(c, w) for w in players} | ({c["host"]} if players else set()):
        return (f"{h} runs this config's players' worlds ({', '.join(players)}): a checkout's server compiles and tests "
                "on a machine of its own (config: test_host: <ssh name>)")
    return ""


def login_key_check(c: dict) -> str:
    """Why this config's worlds may not start or its players' clients be built, or "": a host other machines reach (a
    `domain`, or a world off loopback) has its own login key and its clients carry it, never the empty one that falls
    back to 2009scape's published key (security review C4, A2)."""
    wide = [w for w in c["worlds"] if exposed(c, w)]
    if (c["domain"] or wide) and not str(c["login_modulus"]).strip():
        why = f"names the domain {c['domain']}" if c["domain"] else f"publishes {', '.join(wide)} beyond loopback"
        return f"config {why} but no login_modulus (deploy/stack.sh login-key): its logins would use 2009scape's published key"
    return ""


def setup() -> None:
    cache = ROOT / "server/data/cache/main_file_cache.dat2"
    if not cache.is_file() or cache.stat().st_size < 1_000_000:
        raise SystemExit("the game cache (server/data/cache) is missing: run server/tools/cache/build.sh")
    if not CONFIG.is_file():
        shutil.copy(EXAMPLE, CONFIG)
        print("config.yaml: made from config.ai-on.example.yaml (edit it, then just up)")


# The kinds of world `just world add` makes, by the names people say them by: each is its role's name in config.yaml, at
# its default id (DEFAULT_IDS), with what it is for (`just world list`)
KINDS = {"express": "express", "normal": "normal", "quest": "quest", "questing": "quest", "beta": "beta", "dev": "dev"}
ABOUT = {"express": "Express: a 400 ms tick and faster rates", "normal": "2009's rates and 600 ms tick, on Express's accounts",
         "quest": "quest speedruns, on Express's accounts", "beta": "Beta, the manual-test world, on Express's accounts",
         "dev": "the dev world: fixtures and dev commands, on loopback only"}


def edit(text: str, key: str, value: object) -> str:
    """config.yaml's text with the top-level `key: value` line set (its comment kept), or added at the end."""
    line = re.compile(rf"^{re.escape(key)}:[^#\n]*?(\s+#.*)?$", re.M)
    flow = json.dumps(value)  # YAML's flow style: a list, a string, true or false
    if line.search(text):
        return line.sub(lambda m: f"{key}: {flow}{m.group(1) or ''}", text, count=1)
    return text.rstrip("\n") + f"\n{key}: {flow}\n"


def edit_world(text: str, name: str, value: str | None) -> str:
    """config.yaml's text with world [name]'s one line under `worlds:` set to [value] (a flow mapping, "{id: 9}") or, with
    None, commented out, so a later add takes it up again; a commented line of that name (the example's) is taken up in
    place, the comment after it kept. A new one goes after the last world's line."""
    out = text.splitlines(keepends=True)
    start = next((i for i, l in enumerate(out) if re.match(r"worlds:\s*(#.*)?$", l)), None)
    if start is None:
        raise SystemExit("config.yaml: no `worlds:` block to edit (one world a line, as config.ai-on.example.yaml has them): edit it by hand")
    end = start + 1
    while end < len(out) and (out[end][:1] in (" ", "\t") or not out[end].strip()):
        end += 1
    pat = re.compile(rf"^(\s+)(#\s*)?{re.escape(name)}:\s*(\{{[^}}]*\}})?(.*?)\n?$")
    found = [(i, pat.match(out[i])) for i in range(start + 1, end) if pat.match(out[i])]
    mine = next((f for f in found if not f[1].group(2)), None) or next(iter(found), None)
    if mine:
        i, m = mine
        rest = m.group(4) if m.group(3) else ""
        out[i] = f"{m.group(1)}{'# ' if value is None else ''}{name}: {value or m.group(3)}{rest}\n"
    elif value is not None:
        last = max((i for i in range(start + 1, end) if re.match(r"^\s+[\w-]+:\s*\{", out[i])), default=start)
        indent = re.match(r"^(\s*)", out[last]).group(1) if last > start else "  "
        out.insert(last + 1, f"{indent}{name}: {value}\n")
    return "".join(out)


def write(text: str, check) -> None:
    """config.yaml rewritten as [text] when the result loads and [check] holds of it; else left as it was."""
    if not CONFIG.is_file():
        raise SystemExit(f"{CONFIG.name}: none yet (just setup makes it)")
    before = CONFIG.read_text()
    CONFIG.write_text(text)
    try:
        c = load()
        for w in c["worlds"]:
            env(c, w)   # a world's account group and saves are checked here
        if not check(c):
            raise SystemExit(f"{CONFIG.name}: the edit did not take (a key or world written over several lines): edit it by hand")
    except BaseException:
        CONFIG.write_text(before)
        raise


def world_kind(kind: str) -> str:
    if kind not in KINDS:
        raise SystemExit(f"world: one of express, normal, quest, beta, dev, not {kind!r}")
    return KINDS[kind]


def world_add(kind: str) -> str:
    """The world of that kind into config.yaml, at its default id; the dev world bound to loopback whatever `bind` says."""
    name, worlds = world_kind(kind), load()["worlds"]
    if name in worlds:
        raise SystemExit(f"world: {name} is in {CONFIG.name} already (just world list)")
    home = ROLES[name].get("group")
    if home and home not in worlds:
        raise SystemExit(f"world: {name} plays on {home}'s accounts: just world add {next(k for k, v in KINDS.items() if v == home)} first")
    value = f"{{id: {DEFAULT_IDS[name]}{', bind: 127.0.0.1' if name == 'dev' else ''}}}"
    write(edit_world(CONFIG.read_text(), name, value), lambda c: name in c["worlds"])
    return name


def world_remove(name: str, dry: bool = False) -> None:
    """The world's line commented out of config.yaml (its data stays in <data_dir>/<name>); the last world stays."""
    worlds = load()["worlds"]
    if name not in worlds:
        raise SystemExit(f"world: no world {name!r} in {CONFIG.name} ({', '.join(worlds)})")
    if len(worlds) == 1:
        raise SystemExit(f"world: {name} is the only world")
    rest = set(worlds) - {name}
    others = [w for w in rest if meta({"worlds": worlds}, w, "group", w) == name]
    if others:
        raise SystemExit(f"world: {' and '.join(others)} {'plays' if len(others) == 1 else 'play'} on {name}'s accounts: remove {' and '.join(others)} first")
    if not dry:
        write(edit_world(CONFIG.read_text(), name, None), lambda c: set(c["worlds"]) == rest)


def worlds_table(running: list[str]) -> str:
    """Each kind of world: in config.yaml or not, running or not, and what it is."""
    c = load()
    rows = [("world", "add as", "id", "in config", "running", "what")]
    names = list(dict.fromkeys([*c["worlds"], *KINDS.values()]))
    for n in names:
        wid = c["worlds"][n]["id"] if n in c["worlds"] else DEFAULT_IDS.get(n, "")
        rows.append((n, n if n in KINDS.values() else "", str(wid), "yes" if n in c["worlds"] else "-",
                     "yes" if f"academy-{n}-server-1" in running else "-", ABOUT.get(n, "")))
    width = [max(len(r[i]) for r in rows) for i in range(5)]
    return "\n".join("  ".join(r[i].ljust(width[i]) for i in range(5)) + "  " + r[5] for r in rows)


def set_key(key: str, value: str) -> None:
    """A top-level switch of config.yaml set (`rl`: `just research enable rl`)."""
    if key != "rl" or value not in ("true", "false"):
        raise SystemExit("config.py set: rl true|false")
    write(edit(CONFIG.read_text(), key, value == "true"), lambda c: c.get(key) is (value == "true"))


def owner_add(name: str) -> None:
    """[name] into config.yaml's owners (its account made on the worlds first: `just owner add`)."""
    owners = list(load()["owners"])
    if name not in owners:
        write(edit(CONFIG.read_text(), "owners", [*owners, name]), lambda c: name in c["owners"])


def lines(d: dict) -> str:
    return "".join(f"{k}={v}\n" for k, v in d.items())


def main(argv: list[str]) -> None:
    if not argv or argv[0] in ("-h", "--help"):
        print(__doc__)
        return
    cmd, args = argv[0], argv[1:]
    if cmd == "setup":
        return setup()
    if cmd in ("world-add", "world-remove", "owner-add", "set") and not args:
        raise SystemExit(f"config.py {cmd}: what to write is missing")
    if cmd == "world-add":
        return print(world_add(args[0]))
    if cmd == "world-remove":
        return world_remove(args[0], dry="--check" in args)
    if cmd == "world-list":
        return print(worlds_table(args))
    if cmd == "owner-add":
        return owner_add(args[0])
    if cmd == "set":
        return set_key(args[0], args[1] if len(args) > 1 else "")
    if cmd == "which":
        if not args or args[0] not in ("public", "dev"):
            raise SystemExit("config.py which: public or dev")
        if not (path := which(args[0])):
            raise SystemExit(f"no {'config.aws.yaml' if args[0] == 'public' else 'config.yaml'} in this tree or the main checkout: "
                             + ("just aws up makes the public host and its config (deploy/README.md)" if args[0] == "public" else "just setup makes one"))
        print(path)
        return
    c = load()
    if cmd in ("conf", "env", "home", "client", "url", "host") and (not args or args[0] not in c["worlds"]):
        asked = f"no world {args[0]!r}" if args else "name a world"
        near = difflib.get_close_matches(args[0], list(c["worlds"]), 1, 0.5) if args else []
        raise SystemExit(f"{asked} in {CONFIG.name if CONFIG.exists() else 'config.yaml (none yet: just setup)'}"
                         f"{f' (did you mean {near[0]}?)' if near else ''}: its worlds are {', '.join(c['worlds'])};"
                         " just world add <kind> adds one")
    if cmd == "get":
        print(get(c, args[0]))
    elif cmd == "conf":
        pw = args[args.index("--db-password") + 1] if "--db-password" in args else ""
        pw = sys.stdin.readline().strip() if pw == "-" else pw
        user = args[args.index("--db-user") + 1] if "--db-user" in args else ""
        print(render(c, args[0], pw, user), end="")
    elif cmd == "env":
        print(lines(env(c, args[0])), end="")
    elif cmd == "home":
        print(home(c, args[0]))
    elif cmd == "url":
        print(f"http://{address(c, args[0])}:{7790 + c['worlds'][args[0]]['id']}")
    elif cmd == "host":
        print(host(c, args[0]))
    elif cmd == "client":
        print(json.dumps(client(c, args[0]), indent=2))
    elif cmd == "friends":
        print(json.dumps(friends(c), indent=2))
    elif cmd == "web-client":
        print(json.dumps(web_client(c), indent=2))
    elif cmd == "login-key-check":
        if why := login_key_check(c):
            raise SystemExit(why)
    elif cmd == "test-host-check":
        if why := test_host_check(c, args[0] if args else c["test_host"]):
            raise SystemExit(why)
    elif cmd == "caddyfile":
        print(caddyfile(c), end="")
    elif cmd == "monitor":
        print(json.dumps(monitor(c, next((a for a in args if not a.startswith("--")), c["host"]), "--table" not in args)))
    elif cmd == "wiki-worlds":
        # `title`: the world as players know it (the world list's name); `hidden`: a world kept on loopback (the dev
        # world on a public host) is served by its ?world= but offered to nobody
        print(json.dumps({str(w["id"]): {"name": n, "number": w["number"], "title": table(c, n).get("list_name") or table(c, n)["name"],
                                         "hidden": str(w.get("bind", "")).startswith("127."), "mcp": inside_url(c, n) + "/mcp"}
                          for n, w in c["worlds"].items()}, indent=2))
    elif cmd == "services-worlds":  # the worlds on the services' host: stack.sh joins the wiki and the website to their networks
        print(" ".join(n for n in c["worlds"] if host(c, n) == c["host"]))
    elif cmd == "json":
        print(json.dumps(raw(CONFIG if CONFIG.is_file() else EXAMPLE)))
    elif cmd == "worlds-file":
        print(worlds_file())
    elif cmd == "web-config":
        print(json.dumps(web_config(c), indent=2))
    elif cmd == "services-env":
        print(lines(services_env(c)), end="")
    elif cmd == "services-containers":
        print("\n".join(services_containers(c)))
    elif cmd == "wiki-args":  # the build host's `docker build` of the wiki (deploy/stack.sh)
        print(" ".join("--build-arg " + shlex.quote(f"{k}={v}") for k, v in wiki_args(c).items()))
    elif cmd == "rl-files":
        print("\n".join(rl_files(c)))
    elif cmd == "published":
        if len(args) != 1 or args[0] not in PUBLISHED:
            raise SystemExit(f"config.py published: one of {', '.join(PUBLISHED)}")
        print(published(c, args[0]))
    elif cmd == "stale":
        if len(args) != 2 or args[0] not in PUBLISHED:
            raise SystemExit(f"config.py stale: one of {', '.join(PUBLISHED)}, then the ref")
        print(stale(c, *args))
    elif cmd == "rl-sha256":
        print(rl_sha256(args[0]) if args else "")
    elif cmd == "image":
        if len(args) != 2 or args[0] not in IMAGES:
            raise SystemExit(f"config.py image: one of {', '.join(IMAGES)}, then the commit")
        print(image(c, args[0], args[1]))
    else:
        raise SystemExit(f"config.py: no command {cmd!r} (config.py --help)")


if __name__ == "__main__":
    main(sys.argv[1:])
