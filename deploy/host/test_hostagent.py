"""deploy/host/hostagent.py: the Capacity page's host side, on a made-up data_dir with docker, rsync and crontab stood
in for; deploy/config.py runs for real, without PyYAML, as on a host."""

import importlib.util
import json
import os
import socket
import stat
import subprocess
import sys
import tempfile
import threading
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("hostagent", ROOT / "deploy/host/hostagent.py")
hostagent = importlib.util.module_from_spec(spec)
spec.loader.exec_module(hostagent)
SHA = "abc1234"
TOKEN = "t0ken" * 8


class Host:
    """The host's commands: config.py run for real (python -S: no site packages), the rest noted and answered."""

    def __init__(self, data: Path):
        self.data, self.calls, self.cron, self.running = data, [], "0 5 * * * prune.sh\n", {"express"}
        self.backup_ok = True

    def __call__(self, argv, **kw):
        assert isinstance(argv, list) and all(isinstance(a, str) for a in argv) and not kw.get("shell")
        if argv[1].endswith("deploy/config.py"):
            return subprocess.run([sys.executable, "-S", *argv[1:]], **kw)
        self.calls.append(argv)
        out, code = "", 0
        if argv[:3] == ["docker", "ps", "-a"]:
            added = json.loads((self.data / "worlds.json").read_text()) if (self.data / "worlds.json").exists() else {}
            out = "".join(f"academy-{w}-server-1 {'running' if w in self.running else 'exited'}\n" for w in ["express", *added])
        elif argv[:2] == ["docker", "inspect"]:
            out = "2026-12-11T10:00:00.5Z\n"
        elif argv[:2] == ["docker", "stop"]:
            self.running.discard(argv[-1].removeprefix("academy-").removesuffix("-server-1"))
        elif argv[:2] == ["crontab", "-l"]:
            out = self.cron
        elif argv[:2] == ["crontab", "-"]:
            self.cron = kw["input"]
        elif argv[0] == "bash" and argv[1].endswith("backup.sh"):
            (self.data / "backups" / argv[2]).mkdir(parents=True, exist_ok=True)
            (self.data / "backups" / argv[2] / "status").write_text(f"at=1796983300\nok={int(self.backup_ok)}\narchive={argv[2]}-x.tar.gz\nnote=\n")
        return subprocess.CompletedProcess(argv, code, out, "")


@pytest.fixture
def host(tmp_path):
    """A host with Express running on build abc1234, its secrets and its config.json, and the agent over it."""
    data = tmp_path / "data"
    b = data / "builds" / SHA
    for d in ("deploy/host", "deploy/docker", "server/data/academy", "server/worldprops"):
        (b / d).mkdir(parents=True)
    (b / "deploy/config.py").symlink_to(ROOT / "deploy/config.py")
    (b / "server/data/academy/presets.json").symlink_to(ROOT / "server/data/academy/presets.json")
    (b / "server/worldprops/default.conf").symlink_to(ROOT / "server/worldprops/default.conf")
    for f in ("world.yml", "world.group.yml", "global.sql"):
        (b / "deploy/docker" / f).write_text((ROOT / "deploy/docker" / f).read_text())
    (data / "current-express").symlink_to(f"builds/{SHA}")
    (data / "secrets.env").write_text(f"DB_PASSWORD=root1\nDB_APP_PASSWORD=app1\nOPERATOR_TOKEN=op1\nSIGNUP_TOKEN=su1\nHOSTAGENT_TOKEN={TOKEN}\n")
    (data / "config.json").write_text(json.dumps({"host": "box", "data_dir": str(data), "worlds": {"express": {"id": 6}, "dev": {"id": 7, "bind": "127.0.0.1"}}}))
    run = Host(data)
    return hostagent.Agent(data, run=run), run, data


def ask(agent, **req):
    return agent.handle({"token": TOKEN, **req})


def test_every_request_needs_the_agents_own_token(host):
    agent, run, data = host
    for req in ({}, {"token": "x" * 40}, {"token": TOKEN[:-1]}, {"token": 7}, {"token": None}):
        assert agent.handle({**req, "op": "list"}) == {"ok": False, "error": "token"}
    # and with no token in secrets.env none is right, an empty one included
    (data / "secrets.env").write_text("DB_PASSWORD=root1\n")
    assert agent.handle({"token": "", "op": "list"}) == {"ok": False, "error": "token"}
    assert run.calls == []


def test_a_world_role_or_preset_with_shell_or_path_characters_is_refused_before_anything_runs(host):
    agent, run, data = host
    (data / "worlds.json").write_text(json.dumps({"express10": {"id": 10, "role": "express", "preset": "express"}}))
    for req in ({"op": "add", "role": "express; rm -rf /", "preset": "express"}, {"op": "add", "role": "express", "preset": "../../etc"},
                {"op": "add", "role": "express", "preset": "$(id)"}, {"op": "add", "role": "king", "preset": "express"},
                {"op": "add", "role": ["express"], "preset": "express"},
                {"op": "stop", "world": "express10 x"}, {"op": "stop", "world": "../express10"}, {"op": "remove", "world": "express10/.."},
                {"op": "start", "world": "express10`id`"}, {"op": "stop", "world": "express"}, {"op": "remove", "world": "dev"},
                {"op": "stop", "world": {"a": 1}}, {"op": "shell", "world": "express10"}, {"op": "rm -rf"}):
        answer = ask(agent, **req)
        assert answer["ok"] is False and answer["why"], req
    # an unknown preset is refused before any change; nothing reached docker, rsync or the crontab
    assert ask(agent, op="add", role="express", preset="fast")["why"] == "No preset 'fast'."
    assert run.calls == [] and json.loads((data / "worlds.json").read_text()) == {"express10": {"id": 10, "role": "express", "preset": "express"}}


def test_add_takes_the_next_id_with_its_roles_defaults_and_starts_it_from_the_image_on_the_host(host):
    agent, run, data = host
    answer = ask(agent, op="add", role="normal", preset="classic")
    assert answer["ok"] and answer["world"] == "normal8", answer
    # Then worlds.json has it at the id after the config's highest, and the config merges it with its role's defaults
    assert json.loads((data / "worlds.json").read_text()) == {"normal8": {"id": 8, "role": "normal", "preset": "classic"}}
    d = data / "normal8"
    conf = (d / "config/default.conf").read_text()
    assert 'world_id = "8"' in conf and 'preset = "classic"' in conf and 'database_password = "app1"' in conf and 'database_username = "game"' in conf
    assert stat.S_IMODE((d / "config/default.conf").stat().st_mode) == 0o600 and (d / "data/academy/operator.token").read_text() == "op1\n"
    assert stat.S_IMODE((d / "data/academy/signup.token").stat().st_mode) == 0o600
    assert os.readlink(data / "current-normal8") == f"builds/{SHA}"
    # started by compose from that build's image, pulling nothing, on Express's database (Normal plays on its accounts)
    up = [c for c in run.calls if c[:2] == ["docker", "compose"]]
    assert up == [["docker", "compose", "-p", "academy-normal8", "up", "-d", "--pull", "never", "db"],
                  ["docker", "compose", "-p", "academy-normal8", "up", "-d", "--pull", "never"]]
    assert ["docker", "image", "inspect", f"academy:{SHA}"] in run.calls
    assert ["bash", str(data / f"builds/{SHA}/deploy/host/db-user.sh"), "academy-express-db-1", str(data / "secrets.env")] in run.calls
    assert not any("build" in c or "pull" in c[:3] for c in run.calls)
    # with its nightly backup and health check beside the crontab's other lines
    assert run.cron.startswith("0 5 * * * prune.sh\n") and f"{data}/current-normal8/deploy/host/backup.sh normal8 >> " in run.cron
    assert f"{data}/current-normal8/deploy/host/health.sh normal8\n" in run.cron
    # and the next add takes the id after it; a dev world keeps to loopback
    assert ask(agent, op="add", role="dev", preset="research")["world"] == "dev9"
    assert json.loads((data / "worlds.json").read_text())["dev9"]["bind"] == "127.0.0.1"


def test_a_failed_add_leaves_nothing_behind(host):
    agent, run, data = host
    (data / "config.json").write_text(json.dumps({"host": "box", "data_dir": str(data), "worlds": {"dev": {"id": 7}}}))
    # Given no Express, a Quest world (on Express's accounts) cannot be made
    answer = ask(agent, op="add", role="quest", preset="express")
    assert answer["ok"] is False and "saves: own" in answer["why"]
    assert json.loads((data / "worlds.json").read_text()) == {} and not (data / "quest8").exists()


def test_stop_and_start_take_an_added_world_out_of_the_config_and_back(host):
    agent, run, data = host
    ask(agent, op="add", role="express", preset="express")
    assert ask(agent, op="stop", world="express8")["ok"]
    assert ["docker", "stop", "-t", "90", "academy-express8-server-1"] in run.calls
    env = {**os.environ, "RA_CONFIG": str(data / "config.json"), "ACADEMY_WORLDS": str(data / "worlds.json")}
    worlds = lambda: subprocess.run([sys.executable, "-S", str(ROOT / "deploy/config.py"), "get", "worlds"], env=env, capture_output=True, text=True).stdout.split()
    assert worlds() == ["express", "dev"]
    rows = {r["world"]: r for r in ask(agent, op="list")["worlds"]}
    assert rows["express8"] == {"world": "express8", "id": 8, "added": True, "state": "stopped", "role": "express", "preset": "express"}
    assert rows["express"]["added"] is False and rows["dev"]["state"] == "absent"
    assert ask(agent, op="start", world="express8")["ok"] and worlds() == ["express", "dev", "express8"]
    assert ["docker", "start", "academy-express8-server-1"] in run.calls
    assert ask(agent, op="start", world="express8")["ok"] is False


def test_remove_waits_for_a_whole_backup_taken_after_the_stop(host):
    agent, run, data = host
    ask(agent, op="add", role="express", preset="express")
    # a running world is not removed
    assert "Stop express8 first" in ask(agent, op="remove", world="express8")["why"]
    ask(agent, op="stop", world="express8")
    # a backup from before the stop does not count, and one that fails keeps the world
    (data / "backups/express8").mkdir(parents=True)
    (data / "backups/express8/status").write_text("at=1765440000\nok=1\narchive=old.tar.gz\n")
    run.backup_ok = False
    assert "its backup did not run whole" in ask(agent, op="remove", world="express8")["why"]
    assert (data / "express8").is_dir() and "express8" in json.loads((data / "worlds.json").read_text())
    # When the backup runs whole, Then the world goes: its containers, link, cron lines and entry; its folder kept aside
    run.backup_ok = True
    answer = ask(agent, op="remove", world="express8")
    assert answer["ok"], answer
    assert ["bash", str(data / "current-express8/deploy/host/backup.sh"), "express8"] in run.calls
    assert ["docker", "compose", "-p", "academy-express8", "down"] in run.calls
    assert not (data / "express8").exists() and len(list((data / "removed").glob("express8-*"))) == 1
    assert not (data / "current-express8").exists() and "express8" not in run.cron and json.loads((data / "worlds.json").read_text()) == {}


def test_the_roles_are_config_pys():
    config_spec = importlib.util.spec_from_file_location("config", ROOT / "deploy/config.py")
    config = importlib.util.module_from_spec(config_spec)
    config_spec.loader.exec_module(config)
    assert set(hostagent.ROLES) == set(config.ROLES)


def test_the_socket_is_the_users_and_its_groups_only_and_answers_a_line_of_json(host):
    agent, run, _ = host
    data = Path(tempfile.mkdtemp())   # a short path: a unix socket's is at most 104 bytes
    s = hostagent.server(data, agent)
    try:
        path = data / "hostagent/hostagent.sock"
        assert stat.S_IMODE(path.stat().st_mode) == 0o660 and stat.S_IMODE((data / "hostagent").stat().st_mode) == 0o710
        t = threading.Thread(target=s.handle_request)
        t.start()
        with socket.socket(socket.AF_UNIX) as c:
            c.connect(str(path))
            c.sendall(json.dumps({"token": "wrong", "op": "list"}).encode() + b"\n")
            assert json.loads(c.makefile().readline()) == {"ok": False, "error": "token"}
        t.join()
        t = threading.Thread(target=s.handle_request)
        t.start()
        with socket.socket(socket.AF_UNIX) as c:
            c.connect(str(path))
            c.sendall(b"[1, 2]\n")
            assert json.loads(c.makefile().readline()) == {"ok": False, "error": "bad request"}
        t.join()
    finally:
        s.server_close()


def test_the_unit_runs_the_agent_from_data_dir():
    unit = subprocess.run([sys.executable, str(ROOT / "deploy/host/hostagent.py"), "unit", "/home/u/rs"], capture_output=True, text=True).stdout
    assert f"ExecStart={sys.executable} /home/u/rs/hostagent.py /home/u/rs\n" in unit and "Restart=always" in unit
