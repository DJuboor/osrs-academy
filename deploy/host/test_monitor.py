"""deploy/host/monitor.py: the host's check, its levels kept between runs, and where an alert goes."""

import http.server
import importlib.util
import json
import threading
import time
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("monitor", ROOT / "deploy/host/monitor.py")
monitor = importlib.util.module_from_spec(spec)
spec.loader.exec_module(monitor)
T = monitor.DEFAULTS


@pytest.fixture
def server():
    """A local HTTP server: GETs answer `server.body` (or 500 when it is None), POSTs are kept in `server.posts`."""
    class H(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(200 if srv.body is not None else 500)
            self.end_headers()
            self.wfile.write(json.dumps(srv.body or {}).encode())

        def do_POST(self):
            srv.posts.append((self.headers["User-Agent"], json.loads(self.rfile.read(int(self.headers["Content-Length"])))))
            self.send_response(204)
            self.end_headers()

        def log_message(self, *a):
            pass

    srv = http.server.HTTPServer(("127.0.0.1", 0), H)
    srv.body, srv.posts = {}, []
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    yield srv
    srv.shutdown()


def test_a_level_is_told_once_when_it_changes_and_once_when_it_recovers():
    # Given a disk that fills, stays full for two more runs, then is freed
    state, told = {}, []
    for level in ("ok", "alert", "alert", "alert", "ok", "ok"):
        told.append(monitor.changes([monitor.row("disk./", level, "91% used")], state, {}))
    # Then one message when it filled and one when it recovered, none in between
    assert [len(t) for t in told] == [0, 1, 0, 0, 1, 0]
    assert told[1][0].startswith("ALERT") and "disk./: 91% used" in told[1][0] and told[4][0].startswith("recovered") and "was alert" in told[4][0]


def test_a_noisy_check_must_hold_its_level_for_two_runs_and_a_silenced_one_says_nothing():
    # Given a load that spikes for one run, then for two in a row
    state, told = {}, []
    for level in ("warn", "ok", "warn", "warn"):
        told.append(monitor.changes([monitor.row("load", level, "20 on 8 cores", hold=2)], state, {}))
    assert [len(t) for t in told] == [0, 0, 0, 1]
    # and a silenced check changes its level without a message
    assert monitor.changes([monitor.row("disk./", "alert", "95%")], state, {"disk": time.time() + 60}) == []
    assert state["levels"]["disk./"]["level"] == "alert"


def test_a_world_is_read_from_its_api_and_a_silent_one_is_an_alert_unless_it_just_started(server):
    w, day = {"name": "express", "port": server.server_port, "tick_ms": 400}, {"people": {}, "tick": {}}
    # Given a world that ticks, with a slow tick
    server.body = {"tick": 10, "tickAgeMs": 120, "tickMs": 400, "tickMeanMs": 450.0, "people": 3, "bots": 20, "gameQueueOldestMs": 0}
    state = {}
    express, tick = monitor.world(w, T, time.time() - 3600, state, day)
    assert express["level"] == "ok" and "3 people, 20 bots" in express["value"] and tick["level"] == "alert" and tick["hold"] == 2
    assert day["people"]["express"] == 3
    # When its tick does not advance between two checks of the same process
    started = time.time() - 3600
    monitor.world(w, T, started, state, day)
    assert "has not advanced" in monitor.world(w, T, started, state, day)[0]["value"]
    # When it does not answer: an alert, unless its container is young
    server.body = None
    assert monitor.world(w, T, time.time() - 3600, state, day)[0]["level"] == "alert"
    assert "starting" in monitor.world(w, T, time.time() - 30, state, day)[0]["value"]


def test_a_backup_that_failed_was_not_uploaded_or_is_old_is_an_alert(tmp_path):
    cfg = {"worlds": [{"name": "express"}], "backup_s3": "s3://b/backups"}
    d = tmp_path / "backups/express"
    d.mkdir(parents=True)
    status = lambda **kw: (d / "status").write_text("".join(f"{k}={v}\n" for k, v in {"at": int(time.time()), "ok": 1, "bytes": 140000000, "s3": "uploaded", "note": "", **kw}.items()))
    (tmp_path / "prune.status").write_text(f"at={int(time.time())}\nexit=0\n")
    row = lambda: {r["key"]: r for r in monitor.jobs(cfg, tmp_path, T, time.time() - 10 * 86400)}
    status()
    assert row()["backup.express"]["level"] == "ok" and "140 MB, in S3" in row()["backup.express"]["value"] and row()["prune"]["level"] == "ok"
    status(ok=0, s3="failed", note="could not upload the archive to s3://b/backups/daily/express/x.tar.gz")
    assert row()["backup.express"]["level"] == "alert" and "could not upload" in row()["backup.express"]["value"]
    status(s3="none")
    assert "not uploaded" in row()["backup.express"]["value"]
    status(at=int(time.time()) - 27 * 3600)
    assert row()["backup.express"]["level"] == "alert" and "none for 27 h" in row()["backup.express"]["value"]
    # a prune that failed, and a host whose jobs never ran: told only once the monitor is older than a night
    (tmp_path / "prune.status").write_text(f"at={int(time.time())}\nexit=1\n")
    assert row()["prune"]["level"] == "alert"
    (d / "status").unlink()
    (tmp_path / "prune.status").unlink()
    assert row()["backup.express"]["level"] == "alert" and row()["prune"]["level"] == "warn"
    assert {r["level"] for r in monitor.jobs(cfg, tmp_path, T, time.time())} == {"ok"}


def test_swap_is_judged_by_what_is_written_out_to_it_never_by_how_full_it_is():
    # Given a swap 64% full of idle pages (the false alarm of a machine with two thirds of its memory free)
    mem, state, mb = {"SwapTotal": 8_388_608, "SwapFree": 3_019_899}, {}, lambda n: int(n * 1e6 / monitor.PAGE)
    look = lambda pages, at: monitor.swapping(mem, pages, T, state, at)
    # Then the first run only shows how full it is, and nothing written out stays ok however full
    first = look(1000, 0)
    assert first["level"] == "ok" and first["value"] == "64% of 8.6 GB in use"
    assert look(1000, 300)["level"] == "ok" and look(1000 + mb(10), 600)["value"].endswith("; 10 MB written out in 5 min")
    # When 150 MB a run is pushed out, run after run: a warning, told once it held for two runs
    told, pages = [], 1000 + mb(10)
    for at in (900, 1200, 1500):
        pages += mb(150)
        told.append(monitor.changes([look(pages, at)], state, {}))
    assert [len(t) for t in told] == [0, 1, 0] and told[1][0].startswith("WARN") and "150 MB written out" in told[1][0]
    # and a run's worth is measured as five minutes, whatever the gap
    assert look(pages + mb(100), 1650)["value"].endswith("200 MB written out in 5 min")
    # a reboot (the count starts again) and a gap of hours only show how full it is
    assert look(5, 1950)["level"] == "ok" and look(5 + mb(500), 9999)["level"] == "ok"
    # and off Linux (no /proc/vmstat) it says how full it is
    assert monitor.swapping(mem, None, T, {})["value"] == "64% of 8.6 GB in use"


def test_the_wait_for_memory_is_read_from_the_kernel_or_unknown(tmp_path, monkeypatch):
    monkeypatch.setattr(monitor, "PRESSURE", tmp_path / "memory")
    assert monitor.stalled() is None
    (tmp_path / "memory").write_text("some avg10=9.00 avg60=4.00 avg300=1.25 total=77\nfull avg10=0.00 avg60=0.00 avg300=0.50 total=5\n")
    assert monitor.stalled() == 1.25


def test_swap_written_out_while_nothing_waits_for_memory_is_no_warning():
    # Given a build that pushes 1.2 GB of idle pages out in five minutes, run after run
    mem, mb = {"SwapTotal": 8_388_608, "SwapFree": 6_800_000}, lambda n: int(n * 1e6 / monitor.PAGE)

    def told(stall):
        state, out = {}, []
        for i in range(4):
            out += monitor.changes([monitor.swapping(mem, mb(1200) * i, T, state, 300 * i, stall)], state, {})
        return out
    # Then it is told only while programs wait for memory, or where the kernel does not say whether they do
    assert told(0.0) == told(0.24) == []
    assert len(told(1.0)) == len(told(12.5)) == len(told(None)) == 1


def test_an_alert_reaches_the_webhook_and_one_nothing_took_is_kept_for_the_next_run(tmp_path, server, monkeypatch, capsys):
    # Given a host with a full disk threshold of 0 (every disk is "full"), a load, memory and swap no machine reaches (the
    # test runs on a real one: a busy Mac's load was a second alert, a Linux box's swap in use another), and a webhook
    cfg = {"name": "example.org", "data_dir": str(tmp_path), "worlds": [],
           "thresholds": {"disk_warn": 0, "disk_alert": 0, "load_warn": 1e9, "load_alert": 1e9, "mem_warn": -1, "mem_alert": -1, "swapout_warn_mb": 1e9, "digest_hour": -1},
           "alerts": {"discord_webhook": f"http://127.0.0.1:{server.server_port}/hook"}}
    (tmp_path / "monitor.json").write_text(json.dumps(cfg))
    run = lambda *a: (monkeypatch.setattr("sys.argv", ["monitor.py", str(tmp_path / "monitor.json"), *a]), monitor.main())
    # When the check runs twice
    run()
    run()
    # Then the webhook got one message, naming the host and the check, under a User-Agent of ours
    assert len(server.posts) == 1
    agent, body = server.posts[0]
    assert agent == "rs-monitor" and "example.org" in body["content"] and "ALERT" in body["content"] and "disk./" in body["content"]
    # When the webhook is gone and the disk recovers: the message waits in the state, and goes out once a channel is back
    cfg["thresholds"].update(disk_warn=101, disk_alert=101)
    good = cfg["alerts"]["discord_webhook"]
    cfg["alerts"]["discord_webhook"] = "http://127.0.0.1:9/none"
    (tmp_path / "monitor.json").write_text(json.dumps(cfg))
    run()
    assert len(json.loads((tmp_path / "monitor/state.json").read_text())["unsent"]) == 1
    cfg["alerts"]["discord_webhook"] = good
    (tmp_path / "monitor.json").write_text(json.dumps(cfg))
    run()
    assert len(server.posts) == 2 and "recovered" in server.posts[1][1]["content"]
    assert "unsent" not in json.loads((tmp_path / "monitor/state.json").read_text())
    # and the digest is one line with the day's numbers
    run("digest")
    assert "people peak" in server.posts[2][1]["content"] and "backups 0/0 ok" in server.posts[2][1]["content"]
    # the table changes nothing and sends nothing
    before = (tmp_path / "monitor/state.json").read_text()
    run("table")
    assert "CHECK" in capsys.readouterr().out and (tmp_path / "monitor/state.json").read_text() == before and len(server.posts) == 3
    # a silenced check is marked in it
    run("silence", "disk", "2")
    run("table")
    assert "[silenced]" in capsys.readouterr().out


def test_the_websites_status_file_says_a_ships_window_and_the_worlds_down_outside_one(tmp_path):
    cfg = {"data_dir": str(tmp_path), "worlds": [{"name": "express", "id": 6}, {"name": "normal", "id": 5}]}
    state = {"levels": {"world.express": {"level": "alert", "since": 1000.0, "runs": 0}, "world.normal": {"level": "ok", "since": 0, "runs": 0},
                        "disk./": {"level": "alert", "since": 5.0, "runs": 0}}}
    read = lambda: json.loads((tmp_path / "web/status/status.json").read_text())
    # Given Express down and no ship, Then it is the one incident (the disk is no player's business)
    monitor.publish(cfg, tmp_path, state, {})
    assert read()["updating"] == 0 and read()["incidents"] == [{"world": 6, "since": 1000, "text": "not answering"}]
    # Given a ship's silence on the worlds' checks, Then the window is said and its restarts are no incident
    monitor.publish(cfg, tmp_path, state, {"world.": 5000.0, "up.": 5000.0})
    assert read() == {"at": read()["at"], "updating": 5000, "incidents": []}


def test_the_digest_goes_at_recap_at_in_the_hosts_own_time_else_at_digest_hour_utc():
    # Given a moment and its local day
    now = time.mktime((2026, 12, 17, 9, 30, 0, 0, 0, -1))
    day = time.strftime("%Y-%m-%d", time.localtime(now))
    # Then with recap_at it is due from that local time on, once a day
    assert monitor.digest_day({"digest_hour": 14, "recap_at": "09:00"}, {}, now) == day
    assert monitor.digest_day({"digest_hour": 14, "recap_at": "10:00"}, {}, now) == ""
    assert monitor.digest_day({"digest_hour": 14, "recap_at": "09:00"}, {"digest": day}, now) == ""
    # And without it, at digest_hour UTC as before; -1 never
    utc = time.gmtime(now)
    assert monitor.digest_day({"digest_hour": utc.tm_hour, "recap_at": ""}, {}, now) == time.strftime("%Y-%m-%d", utc)
    assert monitor.digest_day({"digest_hour": -1, "recap_at": ""}, {}, now) == ""
