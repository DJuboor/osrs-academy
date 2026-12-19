"""deploy/host/recap.py: the daily summary's counts (`alerts.recap_counts`), kept from one summary to the next.

monitor.py's own main() is run here as it is, so a change of how it decides on, sends or resets its summary fails
this test: planned and unplanned starts of the game server, the checks the game was down, its speed over the whole day."""
import importlib.util
import json
import sys
import time
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
DISCORD = "https://discord.com/api/webhooks/1/not-a-real-token"
spec = importlib.util.spec_from_file_location("monitor", ROOT / "deploy/host/monitor.py")
monitor = importlib.util.module_from_spec(spec)
spec.loader.exec_module(monitor)
rc, de = monitor.recap, monitor.discord_embeds
SERVER = "academy-express-server-1"


@pytest.fixture(autouse=True)
def local_zone(monkeypatch):
    monkeypatch.setenv("TZ", "Europe/Paris")
    time.tzset()
    yield
    monkeypatch.undo()
    time.tzset()


def at(text: str) -> float:
    """A local (Paris) time, "2026-12-14 02:17", as epoch seconds."""
    return time.mktime(time.strptime(text, "%Y-%m-%d %H:%M"))


def cfg_of(tmp_path, **thresholds) -> dict:
    return {"name": "example.org", "brand": "Example", "data_dir": str(tmp_path),
            "thresholds": {"discord_embeds": True, "recap_counts": True, **thresholds},
            "worlds": [{"name": "express", "title": "Express", "id": 6, "port": 7796, "tick_ms": 600}]}


def up(tick: int = 0, tick_at: float = 0, worst: int = 40) -> dict:
    return {"express": {"tick": tick, "tickAt": int(tick_at * 1000), "tickMs": 600, "tickWorstMs": worst}}


OK_ROW = [{"key": "world.express", "level": "ok", "value": "1 people, 700 bots; tick age 90 ms", "hold": 1}]
DOWN_ROW = [{"key": "world.express", "level": "alert", "value": "/api/world silent", "hold": 1}]


def check(cfg, state, now, rows=OK_ROW, events=(), told=None, started="A", worlds=None, quiet=()):
    told = [] if told is None else told
    cfg["recap"] = rc.check(cfg, state, list(rows), list(events), told, list(quiet), now=now,
                            started={SERVER: started} if started else {}, worlds=up() if worlds is None else worlds, machine=(60.0, 1.6, 8))
    return told


def test_monitor_finds_the_module_beside_it():
    assert rc is not None and rc.__name__ == "recap"


def test_planned_and_unplanned_restarts_and_time_down(tmp_path):
    cfg, state, t = cfg_of(tmp_path), {}, at("2026-12-14 09:02")
    check(cfg, state, t, started="A")
    # a stop by hand under a ship's silence: two checks down, then up in a new container
    ship = ["world.", "up."]
    check(cfg, state, t + 300, rows=DOWN_ROW, started=None, worlds={}, quiet=ship)
    check(cfg, state, t + 600, rows=[{**OK_ROW[0], "value": "starting (up 1 min)"}], started="B", worlds={}, quiet=ship)
    check(cfg, state, t + 900, started="B", quiet=ship)
    # Docker brought the server back by itself, and the wiki too; one check down outside any silence
    told = check(cfg, state, t + 1200, rows=DOWN_ROW, started="C", worlds={}, told=["ALERT      world.express: /api/world silent"],
                 events=[f"{SERVER} was restarted by Docker (its process exited; restart 1)", "academy-services-wiki-1 was restarted by Docker (out of memory; restart 1)"])
    assert told == ["ALERT      world.express: /api/world silent"]
    # the health check restarted a frozen game
    check(cfg, state, t + 1500, started="D", events=["2026-12-14T14:27:00Z express: last tick 95 s ago, for 3 checks; restarting the server"])
    # a restart on a timer
    check(cfg, state, t + 1800, started="E")
    x = rc.summary(cfg, state["recap"], t + 1800)
    assert (x["planned"], x["unplanned"]) == (2, 3), x
    assert (x["down_planned"], x["down_unplanned"], x["alerts"]) == (10, 5, 1), x
    assert x["mem_low"] == 60 and x["load_peak"] == 20


def test_a_server_the_health_check_started_again_is_told_and_counted(tmp_path):
    cfg, state, t = cfg_of(tmp_path), {}, at("2026-12-14 09:02")
    log = tmp_path / "health.log"
    log.write_text("2026-12-13T10:00:00Z express: the server exited with 1 and nothing restarted it; starting it\n")
    assert check(cfg, state, t) == [], "an old line is not told again"
    with log.open("a") as f:
        f.write("2026-12-14T14:05:00Z express: check 1 of 3 failed: /api/world silent\n"
                "2026-12-14T14:05:00Z express: the server exited with 1 and nothing restarted it; starting it\n")
    told = check(cfg, state, t + 300, started="B")
    assert told == ["restart    2026-12-14T14:05:00Z express: the server exited with 1 and nothing restarted it; starting it"]
    assert check(cfg, state, t + 600, started="B") == []
    x = rc.summary(cfg, state["recap"], t + 600)
    assert (x["planned"], x["unplanned"]) == (0, 1)
    # the line is health.sh's own, and the embed reads it
    assert 'the server exited with $code and nothing restarted it; starting it' in (ROOT / "deploy/host/health.sh").read_text()
    f = de.restart_field(told[0].split(None, 1)[1])
    assert f[0] == "🔁 Game server started again by the health check" and "code 1" in f[1] and f[2] == "world.express"


def test_the_games_speed_is_the_whole_days(tmp_path):
    cfg, state, t = cfg_of(tmp_path), {}, at("2026-12-14 09:02")
    check(cfg, state, t, worlds=up(1000, t, 40))
    check(cfg, state, t + 300, worlds=up(1500, t + 300, 80))          # 500 ticks in 300 s: full speed
    check(cfg, state, t + 600, worlds=up(1950, t + 600, 700))         # 450: a tenth lost
    check(cfg, state, t + 900, started="B", worlds=up(20, t + 900))   # a restart: that stretch is not speed
    check(cfg, state, t + 1200, started="B", worlds=up(520, t + 1200))
    x = rc.summary(cfg, state["recap"], t + 1200)
    assert x["speed"] == pytest.approx(100 * 1450 / 1500, abs=0.01) and x["worst"] == 700
    assert x["since"] == "9:02 AM" and x["until"] == "9:22 AM" and x["hours"] == 0.3


def test_the_summary_with_its_counts_as_an_embed(tmp_path):
    cfg, t = cfg_of(tmp_path), at("2026-12-14 02:17")
    state = {"day": {"people": {"express": 2}, "tick": {"express": 54.0}, "restarts": 0}}
    (tmp_path / "backups/express").mkdir(parents=True)
    (tmp_path / "backups/express/status").write_text(f"at={at('2026-12-15 01:45'):.0f}\nok=1\nbytes=292076774\ns3=none\n")
    check(cfg, state, t, started="A", worlds=up(1000, t))
    check(cfg, state, at("2026-12-14 02:47"), started="B", worlds=up(10, at("2026-12-14 02:47")))
    check(cfg, state, at("2026-12-15 02:12"), started="B", worlds=up(10 + 140500, at("2026-12-15 02:12"), 210))
    check(cfg, state, at("2026-12-15 02:17"), started="B", worlds=up(10 + 141000, at("2026-12-15 02:17"), 90))
    rows = [monitor.row("disk./", "ok", "4% used, 2.6 TB free; inodes 1%"), monitor.row("backup.express", "ok", "32 min ago, 292 MB, on this disk only")]
    line = monitor.digest(cfg, rows, state)
    e = json.loads(de.message(DISCORD, cfg, f"{cfg['name']} daily: ok", line, b""))["embeds"][0]
    v = {f["name"]: f["value"] for f in e["fields"]}
    assert e["title"] == "🌙 Today's recap: all good" and e["color"] == de.GREEN
    assert e["description"] == "**Monday, December 14**: Example ran fine. Nothing to do."
    assert v["👥 Most players online"] == "2" and v["🔁 Restarts"] == "1 planned\nNone unplanned" and v["⏳ Time offline"] == "None"
    assert v["⏱️ Game speed"] == "Smooth all day\nran at 100.0% of full speed\nbusiest minute averaged 54 ms a tick\nslowest single tick seen 210 ms\n(lag starts at 600 ms)"
    assert v["🗄️ Backups"] == "✅ made 1:45 AM (292 MB)" and v["🔔 Alerts sent"] == "None" and v["🚨 Problems right now"] == "None"
    assert v["🖥️ Machine"] == "memory never under 60% free, busiest load 20% of the processor\ndisk 4% used"
    assert e["footer"]["text"] == "Server check · covers Mon 2:17 AM to 2:17 AM (24.0 h)"
    assert len(e["fields"]) == 8 and all(f["value"] for f in e["fields"])
    # a bad day
    state["recap"].update(auto=1, auto_server=1, starts=3, down_planned=4, down_unplanned=20, alerts=2)
    state["recap"]["ticks"]["express"][0] -= 20000
    cfg["recap"] = rc.summary(cfg, state["recap"], at("2026-12-15 02:17"))
    line = monitor.digest(cfg, rows + [monitor.row("http.web", "alert", "silent")], state)
    e = json.loads(de.message(DISCORD, cfg, f"{cfg['name']} daily: alert", line, b""))["embeds"][0]
    v = {f["name"]: f["value"] for f in e["fields"]}
    assert e["title"] == "🌙 Today's recap: something is wrong" and e["description"].endswith("still not right: Website.")
    assert v["🔁 Restarts"] == "2 planned\n⚠️ 1 unplanned" and v["⏳ Time offline"] == "about 20 min in planned restarts\n⚠️ about 1.7 h unplanned"
    assert v["⏱️ Game speed"].startswith("Laggy at times\nran at 85.8% of full speed") and v["🔔 Alerts sent"] == "2" and "What to do" in v
    # without the counts: the daily report as the digest has it
    del cfg["recap"]
    e = json.loads(de.message(DISCORD, cfg, f"{cfg['name']} daily: ok", monitor.digest(cfg, rows, state), b""))["embeds"][0]
    assert e["title"] == "☀️ Daily report: all good"


def test_monitors_main_sends_the_summary_at_recap_at_with_the_days_counts(tmp_path, monkeypatch):
    """monitor.py's own main(), check after check, with recap_at 02:15: one summary a day, sent again if no channel
    took it, and the counts start again from the one that was sent."""
    cfg = cfg_of(tmp_path, recap_at="02:15")
    (tmp_path / "monitor.json").write_text(json.dumps(cfg))
    sent, clock, takes = [], [0.0], [True]
    rows = [monitor.row("world.express", "ok", "2 people, 700 bots; tick age 90 ms"), monitor.row("disk./", "ok", "4% used, 2.6 TB free; inodes 1%"),
            monitor.row("backup.express", "ok", "32 min ago, 292 MB, on this disk only")]

    def collect(c, state):
        state.setdefault("day", {"people": {}, "tick": {}, "restarts": 0})
        state["day"]["people"]["express"], state["day"]["tick"]["express"] = 2, 54.0
        state["today"] = time.strftime("%Y-%m-%d", time.gmtime())
        return list(rows), []

    def send(c, subject, text):
        if takes[0]:
            sent.append((subject, text, json.loads(de.message(DISCORD, c, subject, text, b""))["embeds"][0]))
        return takes[0]

    real = rc.check
    monkeypatch.setattr(monitor, "collect", collect)
    monkeypatch.setattr(monitor, "send", send)
    monkeypatch.setattr(rc, "check", lambda c, s, r, e, t, q: real(c, s, r, e, t, q, now=clock[0], started={SERVER: "A"},
                                                                     worlds=up(int(clock[0] / 0.6), clock[0]), machine=(60.0, 1.6, 8)))
    monkeypatch.setattr(sys, "argv", ["monitor.py", str(tmp_path / "monitor.json")])
    monkeypatch.setattr(time, "time", lambda: clock[0])
    real_gmtime, real_localtime = time.gmtime, time.localtime
    monkeypatch.setattr(time, "gmtime", lambda *a: real_gmtime(*(a or (clock[0],))))
    monkeypatch.setattr(time, "localtime", lambda *a: real_localtime(*(a or (clock[0],))))

    def run(text):
        clock[0] = at(text)
        assert monitor.main() == 0
        return json.loads((tmp_path / "monitor/state.json").read_text())

    state = run("2026-12-14 01:57")
    state = run("2026-12-14 02:02")
    assert sent == [] and state["recap"]["checks"] == 2
    takes[0] = False
    state = run("2026-12-14 02:17")
    assert sent == [] and state["recap"]["checks"] == 3, "no channel took it: the counts go on"
    takes[0] = True
    state = run("2026-12-14 02:22")
    assert len(sent) == 1 and sent[0][0] == "example.org daily: ok" and state["digest"] == "2026-12-14"
    e = sent[0][2]
    assert e["title"] == "🌙 Today's recap: all good" and e["description"].startswith("**Sunday, December 13**")
    assert e["footer"]["text"] == "Server check · covers 1:57 AM to 2:22 AM (0.4 h)"
    assert {f["name"]: f["value"] for f in e["fields"]}["⏱️ Game speed"].startswith("Smooth all day\nran at 100.0% of full speed")
    assert state["recap"]["checks"] == 0 and state["recap"]["since"] == at("2026-12-14 02:22"), "the counts start again"
    run("2026-12-14 09:02")   # 14:02 UTC: digest_hour is not used with recap_at
    run("2026-12-15 02:12")
    assert len(sent) == 1
    run("2026-12-15 02:17")
    assert len(sent) == 2 and sent[1][2]["footer"]["text"] == "Server check · covers Mon 2:22 AM to 2:17 AM (23.9 h)"


def test_an_error_in_the_counts_leaves_the_check_running(tmp_path, monkeypatch, capsys):
    cfg = cfg_of(tmp_path, digest_hour=-1)
    (tmp_path / "monitor.json").write_text(json.dumps(cfg))
    monkeypatch.setattr(monitor, "collect", lambda c, s: ([monitor.row("disk./", "ok", "4% used")], []))
    monkeypatch.setattr(rc, "check", lambda *a, **k: 1 / 0)
    monkeypatch.setattr(sys, "argv", ["monitor.py", str(tmp_path / "monitor.json")])
    assert monitor.main() == 0
    assert "the summary's counts failed (ZeroDivisionError" in capsys.readouterr().out


def test_off_by_default_nothing_is_counted(tmp_path, monkeypatch):
    cfg = {**cfg_of(tmp_path), "thresholds": {"digest_hour": -1}}
    (tmp_path / "monitor.json").write_text(json.dumps(cfg))
    monkeypatch.setattr(monitor, "collect", lambda c, s: ([monitor.row("disk./", "ok", "4% used")], []))
    monkeypatch.setattr(rc, "check", lambda *a, **k: 1 / 0)
    monkeypatch.setattr(sys, "argv", ["monitor.py", str(tmp_path / "monitor.json")])
    assert monitor.main() == 0
    assert "recap" not in json.loads((tmp_path / "monitor/state.json").read_text())
