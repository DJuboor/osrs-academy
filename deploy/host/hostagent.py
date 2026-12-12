#!/usr/bin/env python3
"""The host agent: the staff portal's Capacity page on the machine that runs the services (deploy/README.md, Capacity).
Standard library only; a systemd user unit that stack.sh installs and restarts when this file changes.

    hostagent.py <data_dir>          answer on <data_dir>/hostagent/hostagent.sock
    hostagent.py unit <data_dir>     print that unit

The socket is the host user's and its group's (0660, in a folder of 0710): the website's container joins that group
and has the folder mounted; no other container has it. A request is one line of JSON and its answer another:
{token, op, world?, role?, preset?}. The token is HOSTAGENT_TOKEN of <data_dir>/secrets.env (stack.sh makes it),
compared in constant time on every request. The website asks only after the account home's world has checked the
signed-in owner (role, two-factor) and logged the action (platform.live.Staff's capacity).

    list                    every world: id, state (running, stopped, absent), whether the portal added it; the roles
                            and presets an add takes
    add {role, preset}      the next free id as <role><id> (express10) with that role's defaults and that preset, into
                            <data_dir>/worlds.json (deploy/config.py merges it), laid out as stack.sh lays a world out
                            and started by `docker compose up` from the image the newest world runs: nothing is built
                            or pulled. Its nightly backup and health check go into the crontab
    stop {world}            an added world's server stopped (its database stays up, for the backup), and left out of
                            the config until it starts: no ship, check or world list takes it up
    start {world}           it started again
    remove {world}          a stopped added world, once its backup (deploy/host/backup.sh) has run since it stopped:
                            run here and waited for when it has not. Its containers go, its folder moves to
                            <data_dir>/removed/<world>-<time>, and its entry and cron lines go

Nothing is passed through a shell: every command is an argument list, and a world, role or preset is checked against a
fixed pattern and the known ones before it is used.
"""

from __future__ import annotations

import datetime
import hmac
import json
import logging
import os
import re
import shutil
import socketserver
import subprocess
import sys
import time
from pathlib import Path

log = logging.getLogger("hostagent")
OPS = ("list", "add", "stop", "start", "remove")
ROLES = ("express", "normal", "quest", "beta", "dev")  # deploy/config.py's ROLES (test_hostagent holds them alike)
WORD = re.compile(r"[a-z]{1,16}")  # a role or a preset
ADDED = re.compile(r"[a-z]{1,16}[0-9]{1,3}")  # an added world: its role and id
MOST_ID = 255  # 43594 + id stays a game port host-setup.sh opens
REQUEST_MOST = 4096
RL = ("rlfight", "rlseats", "rlarena")  # the RL services a world's network is joined to (stack.sh up_world)
TOKENS = {"operator.token": "OPERATOR_TOKEN", "research.token": "RESEARCH_TOKEN", "update.token": "UPDATE_TOKEN", "signup.token": "SIGNUP_TOKEN"}
STATE = ("players", "eco", "playerstats", "serverstore", "logs")  # a world's own data, never the build's
UNIT = """[Unit]
Description=osrs-academy host agent: the staff portal's Capacity page (deploy/host/hostagent.py)

[Service]
ExecStart={python} {data}/hostagent.py {data}
Restart=always
RestartSec=5

[Install]
WantedBy=default.target
"""


class Refused(Exception):
    """Why a request was not done, said to the owner."""


class Agent:
    def __init__(self, data: Path, run=subprocess.run, now=time.time):
        self.data, self.run, self.now = data, run, now
        self.worlds_json, self.secrets = data / "worlds.json", data / "secrets.env"

    def secret(self, name: str) -> str:
        lines = self.secrets.read_text().splitlines() if self.secrets.is_file() else []
        return next((l.split("=", 1)[1] for l in lines if l.startswith(name + "=")), "")

    def added(self) -> dict:
        return json.loads(self.worlds_json.read_text() or "{}") if self.worlds_json.is_file() else {}

    def save(self, worlds: dict) -> None:
        tmp = self.worlds_json.with_suffix(".tmp")
        tmp.write_text(json.dumps(worlds, indent=2) + "\n")
        os.replace(tmp, self.worlds_json)

    def sh(self, *argv, check: bool = True, timeout: float = 300, **kw) -> str:
        r = self.run([str(a) for a in argv], capture_output=True, text=True, timeout=timeout, **kw)
        if check and r.returncode != 0:
            what = Path(str(argv[1])).name if argv[0] == sys.executable else " ".join(map(str, argv[:2]))
            raise Refused(f"{what} failed: {(r.stderr or r.stdout).strip()[-300:]}")
        return r.stdout

    def build(self) -> Path:
        """The build the newest world runs (its current-<world> link): its image is on this host, and prune keeps it."""
        links = [l for l in self.data.glob("current-*") if l.is_symlink() and l.resolve().is_dir()]
        if not links:
            raise Refused("No world runs on this host yet: the first comes with a ship.")
        return max(links, key=lambda l: l.lstat().st_mtime).resolve()

    def config(self, build: Path, *args: str, stdin: str | None = None) -> str:
        """deploy/config.py of that build on the host's copy of the config, with the added worlds merged."""
        if not (self.data / "config.json").is_file():
            raise Refused("This host has no config.json yet: the next ship puts it here.")
        env = {**os.environ, "RA_CONFIG": str(self.data / "config.json"), "ACADEMY_WORLDS": str(self.worlds_json)}
        return self.sh(sys.executable, build / "deploy/config.py", *args, env=env, input=stdin)

    def states(self) -> dict:
        out = self.sh("docker", "ps", "-a", "--filter", "label=com.docker.compose.service=server", "--format", "{{.Names}} {{.State}}")
        names = (l.split() for l in out.splitlines() if l.count(" ") == 1)
        # a ship's standby beside a world's server (stack.sh standby) is no world of its own
        return {n.removeprefix("academy-").removesuffix("-server-1"): "running" if s == "running" else "stopped" for n, s in names if n.endswith("-server-1")}

    def handle(self, req: dict) -> dict:
        token = self.secret("HOSTAGENT_TOKEN")
        given = req.get("token")
        if not token or not isinstance(given, str) or not hmac.compare_digest(given.encode(), token.encode()):
            return {"ok": False, "error": "token"}
        op, world, role, preset = (req.get(k) for k in ("op", "world", "role", "preset"))
        try:
            if op not in OPS:
                raise Refused(f"No operation {str(op)[:20]!r}: {', '.join(OPS)}.")
            if op == "list":
                return self.list()
            if op == "add":
                if not (isinstance(role, str) and WORD.fullmatch(role) and role in ROLES):
                    raise Refused(f"A role is one of {', '.join(ROLES)}.")
                if not (isinstance(preset, str) and WORD.fullmatch(preset)):
                    raise Refused("A preset is a name of server/data/academy/presets.json.")
                return self.add(role, preset)
            if not (isinstance(world, str) and ADDED.fullmatch(world) and world in self.added()):
                raise Refused("Only a world this page added is stopped, started or removed here; the config's are the ship's.")
            return getattr(self, op)(world)
        except Refused as e:
            return {"ok": False, "why": str(e)}

    def list(self) -> dict:
        b, added, states = self.build(), self.added(), self.states()
        known = {v["name"]: int(i) for i, v in json.loads(self.config(b, "wiki-worlds")).items()}
        known.update({n: w["id"] for n, w in added.items()})
        presets = json.loads((b / "server/data/academy/presets.json").read_text())["presets"]
        rows = [{"world": n, "id": i, "added": n in added, "state": states.get(n, "absent"),
                 **({"role": added[n]["role"], "preset": added[n]["preset"]} if n in added else {})} for n, i in known.items()]
        return {"ok": True, "worlds": sorted(rows, key=lambda r: r["id"]), "roles": list(ROLES),
                "presets": [{"name": k, "label": p.get("label", k)} for k, p in presets.items()]}

    def add(self, role: str, preset: str) -> dict:
        b, added = self.build(), self.added()
        if preset not in json.loads((b / "server/data/academy/presets.json").read_text())["presets"]:
            raise Refused(f"No preset {preset!r}.")
        image = f"academy:{b.name}"
        if self.run(["docker", "image", "inspect", image], capture_output=True, text=True).returncode != 0:
            raise Refused(f"{image} is not on this host (the newest world's build): a ship brings it.")
        ids = {int(i) for i in json.loads(self.config(b, "wiki-worlds"))} | {w["id"] for w in added.values()}
        wid = max(ids, default=0) + 1
        name = f"{role}{wid}"
        if wid > MOST_ID or (self.data / name).exists():
            raise Refused(f"No room for {name}: its id is past {MOST_ID} or its folder is there already.")
        self.save({**added, name: {"id": wid, "role": role, "preset": preset, **({"bind": "127.0.0.1"} if role == "dev" else {})}})
        try:
            conf = self.config(b, "conf", name, "--db-user", "game", "--db-password", "-", stdin=self.secret("DB_APP_PASSWORD") + "\n")
            env = dict(l.split("=", 1) for l in self.config(b, "env", name).splitlines() if "=" in l)
            home, wiki = self.config(b, "home", name).strip(), self.config(b, "get", "wiki_url").strip()
            self.lay_out(b, name, conf, env.get("WALL_RUN", "wall"))
            compose = {**os.environ, **env, "IMAGE": image, "WIKI_URL": wiki, "DB_PASSWORD": self.secret("DB_PASSWORD"),
                       "COMPOSE_FILE": "world.yml" if home == name else "world.yml:world.group.yml"}
            d = self.data / name
            self.sh("docker", "compose", "-p", f"academy-{name}", "up", "-d", "--pull", "never", "db", cwd=d, env=compose)
            self.sh("bash", b / "deploy/host/db-user.sh", f"academy-{home}-db-1", self.secrets, timeout=180)
            self.sh("docker", "compose", "-p", f"academy-{name}", "up", "-d", "--pull", "never", cwd=d, env=compose)
            for s in RL:
                self.sh("docker", "network", "connect", f"academy-{name}_default", s, check=False)
            self.cron(name, b)
        except Refused:
            self.drop(name)
            raise
        log.info("added %s (id %d, role %s, preset %s) on %s", name, wid, role, preset, image)
        return {"ok": True, "world": name, "message": f"{name} (id {wid}) is starting: {role}'s defaults, the {preset} preset, build {b.name}."}

    def lay_out(self, b: Path, name: str, conf: str, wall: str) -> None:
        """The world's folder as stack.sh's up_world makes it: the build's data, the host's tokens, its config, compose files."""
        d = self.data / name
        for sub in ("config", "data/players", "data/eco", "data/logs", "data/academy", "db"):
            (d / sub).mkdir(parents=True, exist_ok=True)
        self.sh("rsync", "-a", *(f"--exclude={x}" for x in (*STATE, "academy/world-preset.json", "academy/login-rsa.pem", *(f"academy/{t}" for t in TOKENS))),
                f"{b}/server/data/", f"{d}/data/")
        private = {f"data/academy/{f}": self.secret(k) + "\n" for f, k in TOKENS.items()} | {"config/default.conf": conf}
        if (self.data / "login-rsa.pem").is_file():
            private["data/academy/login-rsa.pem"] = (self.data / "login-rsa.pem").read_text()
        for rel, text in private.items():
            f = d / rel
            f.touch(mode=0o600)
            f.chmod(0o600)
            f.write_text(text)
        if (b / "wiki/knowledge/out/knowledge.json").is_file():
            (d / "data/wiki").mkdir(exist_ok=True)
            shutil.copy(b / "wiki/knowledge/out/knowledge.json", d / "data/wiki/knowledge.json")
        for f in ("world.yml", "world.group.yml", "global.sql"):
            shutil.copy(b / "deploy/docker" / f, d / f)
        for sub in ("queue", "stop"):
            (self.data / "rl-runs" / wall / "matches" / sub).mkdir(parents=True, exist_ok=True)
        link = self.data / f"current-{name}"
        link.unlink(missing_ok=True)
        link.symlink_to(f"builds/{b.name}")

    def cron(self, name: str, b: Path | None) -> None:
        """The world's nightly backup and health check in the crontab (stack.sh's lines), or with no build, none of its lines."""
        lines = [l for l in self.sh("crontab", "-l", check=False).splitlines()
                 if not re.search(rf"/deploy/host/(backup|health|reports)\.sh {name}( |$)", l)]
        if b:
            env = self.backup_env(b)
            lines += [f"30 4 * * * {' '.join(f'{k}={v}' for k, v in env.items())} {self.data}/current-{name}/deploy/host/backup.sh {name} >> {self.data}/backup.log 2>&1",
                      f"*/5 * * * * ACADEMY_REMOTE={self.data} {self.data}/current-{name}/deploy/host/health.sh {name}"]
        self.sh("crontab", "-", input="".join(l + "\n" for l in lines))

    def backup_env(self, b: Path) -> dict:
        copy, s3 = self.config(b, "get", "backup_copy_to").strip(), self.config(b, "get", "backup_s3").strip()
        return {"ACADEMY_REMOTE": str(self.data), **({"ACADEMY_BACKUP_COPY_TO": copy} if copy else {}), **({"ACADEMY_BACKUP_S3": s3} if s3 else {})}

    def stop(self, name: str) -> dict:
        added = self.added()
        self.sh("docker", "stop", "-t", "90", f"academy-{name}-server-1", timeout=150)
        added[name]["stopped"] = True
        self.save(added)
        log.info("stopped %s", name)
        return {"ok": True, "message": f"{name} is stopped. Its database stays up for its backup."}

    def start(self, name: str) -> dict:
        added = self.added()
        if not added[name].get("stopped"):
            raise Refused(f"{name} is not stopped.")
        self.sh("docker", "start", f"academy-{name}-server-1")
        added[name].pop("stopped")
        self.save(added)
        log.info("started %s", name)
        return {"ok": True, "message": f"{name} is starting."}

    def backed_up(self, name: str) -> tuple[bool, dict]:
        """Whether the world's last backup ran whole after its server stopped, and that backup's status file."""
        status = self.data / "backups" / name / "status"
        s = dict(l.split("=", 1) for l in status.read_text().splitlines() if "=" in l) if status.is_file() else {}
        at = self.sh("docker", "inspect", "-f", "{{.State.FinishedAt}}", f"academy-{name}-server-1", check=False).strip()
        stopped = datetime.datetime.fromisoformat(at[:19]).replace(tzinfo=datetime.timezone.utc).timestamp() if at[:4].isdigit() else 0
        return s.get("ok") == "1" and int(s.get("at") or 0) >= stopped, s

    def remove(self, name: str) -> dict:
        added = self.added()
        if not added[name].get("stopped"):
            raise Refused(f"Stop {name} first: it is removed only after its backup, taken while it is stopped.")
        done, status = self.backed_up(name)
        if not done:
            log.info("backing %s up before its removal", name)
            self.sh("bash", self.data / f"current-{name}/deploy/host/backup.sh", name, check=False, timeout=3600,
                    env={**os.environ, **self.backup_env(self.data / f"current-{name}")})
            done, status = self.backed_up(name)
        if not done:
            raise Refused(f"{name} stays: its backup did not run whole ({status.get('note') or 'no status'}).")
        self.drop(name)
        log.info("removed %s after its backup %s", name, status.get("archive"))
        return {"ok": True, "message": f"{name} is removed. Its backup: backups/{name}/{status.get('archive')}; its folder: removed/."}

    def drop(self, name: str) -> None:
        """The world's containers, link, cron lines and entry gone, its folder moved under removed/."""
        for s in RL:
            self.sh("docker", "network", "disconnect", f"academy-{name}_default", s, check=False)
        self.sh("docker", "compose", "-p", f"academy-{name}", "down", check=False, timeout=180)
        if (self.data / name).exists():
            (self.data / "removed").mkdir(exist_ok=True)
            (self.data / name).rename(self.data / "removed" / f"{name}-{int(self.now())}")
        (self.data / f"current-{name}").unlink(missing_ok=True)
        self.cron(name, None)
        self.save({k: v for k, v in self.added().items() if k != name})


class Handler(socketserver.StreamRequestHandler):
    timeout = 10  # to send the request; the work itself has no limit here

    def handle(self) -> None:
        line = self.rfile.readline(REQUEST_MOST + 1)
        self.connection.settimeout(None)
        try:
            req = json.loads(line) if len(line) <= REQUEST_MOST else None
        except ValueError:
            req = None
        r = req if isinstance(req, dict) else {}
        answer = self.server.agent.handle(r) if r else {"ok": False, "error": "bad request"}
        log.info("%.20s %.20s: %s", r.get("op"), r.get("world") or r.get("role") or "", answer.get("why") or answer.get("error") or "ok")
        self.wfile.write(json.dumps(answer).encode() + b"\n")


def server(data: Path, agent: Agent | None = None) -> socketserver.UnixStreamServer:
    """The socket at <data>/hostagent/hostagent.sock: the user's and its group's (the website's container), nobody else's."""
    folder = data / "hostagent"
    folder.mkdir(exist_ok=True)
    folder.chmod(0o710)
    path = folder / "hostagent.sock"
    path.unlink(missing_ok=True)
    old = os.umask(0o177)
    try:
        s = socketserver.UnixStreamServer(str(path), Handler)
    finally:
        os.umask(old)
    path.chmod(0o660)
    s.agent = agent or Agent(data)
    return s


def main(argv: list[str]) -> None:
    if len(argv) == 2 and argv[0] == "unit":
        return print(UNIT.format(python=sys.executable, data=Path(argv[1]).expanduser().absolute()), end="")
    if len(argv) != 1:
        raise SystemExit(__doc__)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    data = Path(argv[0]).expanduser().absolute()
    log.info("host agent on %s", data / "hostagent/hostagent.sock")
    server(data).serve_forever()


if __name__ == "__main__":
    main(sys.argv[1:])
