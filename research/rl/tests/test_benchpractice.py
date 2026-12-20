"""The practice service: a session's bot against the hidden panel on the public seeds, numbers alone handed back."""
import contextlib
import json
import pathlib
import shutil
import socket
import subprocess
import sys
import threading
import time

import numpy as np
import pytest

from rs_rl import benchpractice as bp
from rs_rl import grade as g

BENCH = pathlib.Path(__file__).resolve().parent.parent / "league" / "bench"
RL = BENCH.parent.parent
TASK = "source"  # a trading task: the market's port, no kernel
SECRET = "# the panel's own line, never handed out\n"


def bench(tmp_path: pathlib.Path) -> tuple[pathlib.Path, pathlib.Path]:
    """A small panel of the task's bots (each file marked with SECRET) and its public practice folder, one seed."""
    panel, practice = tmp_path / "panel", tmp_path / "practice"
    panel.mkdir()
    for n in ("baseline", "starter", "donut"):
        (panel / f"{n}.py").write_text(SECRET + (BENCH / TASK / "tests" / "panel" / f"{n}.py").read_text())
    (panel / "panel.json").write_text(json.dumps({"panel": ["baseline", "starter", "donut"]}))
    shutil.copytree(BENCH / TASK / "environment" / "practice" / "opponents", practice / "opponents")
    (practice / "seeds.json").write_text(json.dumps(g.draw_seeds(TASK, 1, np.random.default_rng(7))))
    return panel, practice


def start(tmp_path: pathlib.Path, panel: pathlib.Path, practice: pathlib.Path, name: str = "s", slots: int = 4) -> subprocess.Popen:
    """A service on tmp_path/<name>.sock (bound by its name in tmp_path: a Unix socket's path is short), once it serves."""
    proc = subprocess.Popen([sys.executable, "-m", "rs_rl.academy", "serve", TASK, "--socket", f"{name}.sock", "--panel", str(panel),
                             "--practice", str(practice), "--slots", str(tmp_path / "slots"), "--slot-count", str(slots),
                             "--cache", str(tmp_path / "cache"), "--user", ""], cwd=tmp_path, stderr=subprocess.PIPE, text=True,
                            env={"PATH": "/usr/bin:/bin", "PYTHONPATH": str(RL)})
    said = []
    for line in proc.stderr:
        said.append(line)
        if "serving on" in line:
            threading.Thread(target=lambda: [None for _ in proc.stderr], daemon=True).start()
            return proc
    raise AssertionError(f"the service did not start (exit {proc.wait()}): {''.join(said)}")


@pytest.fixture
def service(tmp_path, monkeypatch):
    panel, practice = bench(tmp_path)
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv("ACADEMY_PRACTICE", "s.sock")
    procs = [start(tmp_path, panel, practice)]
    yield tmp_path, panel, practice, procs
    for p in procs:
        p.kill()
        p.wait()


def raw(path: str, head: dict, body: bytes) -> bytes:
    """A call's whole answer, as bytes."""
    with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as s:
        s.connect(path)
        s.sendall(json.dumps(head).encode() + b"\n" + body)
        got = b""
        while chunk := s.recv(1 << 16):
            got += chunk
            if got.endswith(b"\n") and b'"say"' not in got.splitlines()[-1]:
                return got
    return got


def bot(tmp_path: pathlib.Path, name: str, text: str) -> str:
    (tmp_path / name).write_text(text)
    return str(tmp_path / name)


def test_the_yardstick_is_the_graders_rating_of_the_bot_on_the_same_seeds(service):
    tmp_path, panel, practice, _ = service
    starter = str(BENCH / TASK / "environment" / "starter.py")
    # When the session's yardstick rates the starter, and the grader grades it on the same seeds
    got = bp.ask("yardstick", starter, TASK)
    g.grade(TASK, starter, panel, practice / "seeds.json", tmp_path / "graded", user=None)
    doc = json.loads((tmp_path / "graded" / "grade.json").read_text())
    # Then the rating and its interval are the grader's, with each panel member's record against it
    assert got["status"] == "ok" and got["rating"] == doc["rating"] and got["interval"] == doc["interval"]
    assert got["panel"] == doc["panel"] and set(got["against"]) == {"baseline", "starter", "donut"}
    assert got["measurement"] == doc["measurement"]
    # And versus plays it against the baseline: each one's wins by its name, whichever is named first
    mine, theirs = bp.ask("versus", starter, TASK), bp.ask("versus", starter, TASK, first="baseline")
    assert mine["record"] == theirs["record"] and set(mine["record"]) == {"bot", "baseline", "drawn"}


def test_the_service_never_hands_out_the_panels_files(service):
    tmp_path, panel, _, _ = service
    planted = {  # a bot that reads a panel file and puts it in its error, lists the panel, or reads it at import
        "reader.py": f"class Bot:\n    def step(self, view):\n        raise ValueError(open({str(panel / 'baseline.py')!r}).read())\n",
        "lister.py": f"import os\nclass Bot:\n    def step(self, view):\n        raise ValueError(os.listdir({str(panel)!r}))\n",
        "loader.py": f"TEXT = open({str(panel / 'donut.py')!r}).read()\nclass Bot:\n    def step(self, view):\n        return []\n",
    }
    answers = []
    for name, text in planted.items():
        body = text.encode()
        for op, first in (("yardstick", "bot"), ("versus", "baseline")):
            answers.append(raw("s.sock", {"op": op, "task": TASK, "first": first, "bytes": len(body)}, body))
    # And calls the service does not answer: another op, another task
    answers.append(raw("s.sock", {"op": "panel", "task": TASK, "bytes": 1}, b"x"))
    answers.append(raw("s.sock", {"op": "yardstick", "task": "jad", "bytes": 1}, b"x"))
    # Then no answer holds a line of the panel, and each planted bot is stopped as tampering, rated 0
    assert not [a for a in answers if SECRET.strip().encode() in a or b"class Bot" in a]
    for a in answers[:6]:
        msg = json.loads(a.splitlines()[-1])["result"]
        assert msg["status"].startswith("tamper") and msg.get("rating", 0.0) == 0.0, msg
    assert [json.loads(a)["error"] for a in answers[6:]] == ["the service answers yardstick and versus", f"this session's service plays {TASK}"]


def test_a_planted_bot_reaches_no_network_and_not_the_service_itself(service):
    tmp_path, _, _, _ = service
    for name, text in (("net.py", "import socket\nsocket.create_connection(('1.1.1.1', 443), timeout=1)\nclass Bot: pass\n"),
                       ("back.py", f"import socket\ns = socket.socket(socket.AF_UNIX)\ns.connect({str(tmp_path / 's.sock')!r})\nclass Bot: pass\n")):
        got = bp.ask("yardstick", bot(tmp_path, name, text), TASK)
        assert got["status"].startswith("tamper: socket") and got["rating"] == 0.0, got


def test_runs_wait_for_a_slot_play_one_at_a_time_and_stop_when_the_caller_hangs_up(service):
    tmp_path, panel, practice, procs = service
    starter = str(BENCH / TASK / "environment" / "starter.py")
    slow = bot(tmp_path, "slow.py", "import time\nclass Bot:\n    def step(self, view):\n        time.sleep(0.5)\n        return []\n")
    # Given two more sessions' services sharing a single slot
    procs.append(start(tmp_path, panel, practice, "t", slots=1))
    procs.append(start(tmp_path, panel, practice, "u", slots=1))
    # When the slow bot holds the one slot from one service while the other's caller asks
    body = pathlib.Path(slow).read_bytes()
    hog = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    hog.connect("t.sock")
    hog.sendall(json.dumps({"op": "yardstick", "task": TASK, "bytes": len(body)}).encode() + b"\n" + body)
    time.sleep(2.0)
    waits: list[str] = []
    done: dict = {}
    other = pathlib.Path(starter).read_bytes()

    def ask_u() -> None:
        done["answer"] = raw("u.sock", {"op": "yardstick", "task": TASK, "bytes": len(other)}, other)
    th = threading.Thread(target=ask_u)
    th.start()
    time.sleep(3.0)
    # Then the other waits, told so, and is not served while the slot is held
    assert "answer" not in done
    # And when the slow call's caller hangs up its run is stopped, and the other's plays at once
    hog.close()
    th.join(60)
    lines = [json.loads(x) for x in done["answer"].splitlines()]
    waits = [x["say"] for x in lines if "say" in x]
    assert waits and "at most 1 practice runs" in waits[0], lines
    assert lines[-1]["result"]["status"] == "ok" and lines[-1]["result"]["waited"] >= 3.0
    # And a bot over the size a call may hand over is refused before anything plays
    assert json.loads(raw("u.sock", {"op": "yardstick", "task": TASK, "bytes": bp.MAX_BOT + 1}, b""))["error"].startswith("a bot.py of 1 to")


def test_practice_events_identify_the_tested_submission_without_logging_its_code(tmp_path, monkeypatch, caplog):
    from rs_rl.leagueboard import practice_summary

    service = bp.Service(TASK, tmp_path, tmp_path, tmp_path, tmp_path, [], user=None)
    monkeypatch.setattr(bp, "in_child", lambda *args: {"result": {"status": "ok", "rating": 1001, "simulated": [5, 111]}})
    log = tmp_path / "practice.log"
    bot = tmp_path / "bot.py"
    bot.write_bytes(b"# candidate one")
    assert practice_summary(log, bot, TASK) == {}

    def request(body):
        with contextlib.ExitStack() as stack:
            client, server = map(stack.enter_context, socket.socketpair())
            head = {"op": "yardstick", "task": TASK, "bytes": len(body)}
            client.sendall(json.dumps(head).encode() + b"\n" + body)
            service.answer(server)
            return json.loads(client.recv(4096))

    caplog.set_level("INFO", logger=bp.log.name)
    assert "sha256" not in request(bot.read_bytes())["result"]
    request(bot.read_bytes())
    monkeypatch.setattr(bp, "in_child", lambda *args: {"error": "failed"})
    request(b"# candidate two")
    assert "candidate one" not in caplog.text
    log.write_text(caplog.text)
    assert practice_summary(log, bot, TASK) == dict(calls=3, successful=2, distinct_tested=1, submission_tested=True, wait_s=0)
    bot.write_bytes(b"# candidate two")
    assert practice_summary(log, bot, TASK)["submission_tested"] is False
