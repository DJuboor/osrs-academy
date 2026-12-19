"""deploy/host/discord_embeds.py: the host check's Discord messages as embeds in plain words (`alerts.discord_embeds`).

monitor.py's message forms are made by its own code here, so a change to them fails this test instead of turning the
embeds back into raw text unseen. Any other address, and the switch off, keep the plain message."""
import importlib.util
import json
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DISCORD = "https://discord.com/api/webhooks/1/not-a-real-token"


def load(name: str, path: str):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


monitor = load("monitor", "deploy/host/monitor.py")
ae = monitor.discord_embeds
CFG = {"name": "example.org", "brand": "Example", "data_dir": "/nowhere", "thresholds": {"discord_embeds": True},
       "worlds": [{"name": "express", "title": "Express", "id": 6, "port": 7796, "tick_ms": 600}]}


def check_embed(e: dict) -> None:
    """Within Discord's limits, with the time, and every text a string."""
    assert e["title"] and len(e["title"]) <= 256 and e["timestamp"].endswith("Z") and isinstance(e["color"], int)
    assert len(e.get("description", "")) <= 4096 and len(e.get("fields", [])) <= 25
    for f in e.get("fields", []):
        assert f["name"] and f["value"] and len(f["name"]) <= 256 and len(f["value"]) <= 1024
    total = len(e["title"]) + len(e.get("description", "")) + sum(len(f["name"]) + len(f["value"]) for f in e.get("fields", []))
    assert total + len(e.get("footer", {}).get("text", "")) < 6000


def test_monitor_finds_the_module_beside_it():
    assert ae is not None and ae.__name__ == "discord_embeds"


def test_only_discords_own_webhooks_get_embeds():
    assert ae.is_discord(DISCORD) and ae.is_discord("https://discordapp.com/api/webhooks/2/x")
    for other in ("http://127.0.0.1:9/hook", "https://discord.example/api/webhooks/1/x", "https://evil.com/discord.com/api/webhooks/1",
                  "http://discord.com/api/webhooks/1/x", "https://discord.com/other", "not a url"):
        assert not ae.is_discord(other), other
    assert ae.message("http://127.0.0.1:9/hook", CFG, "s", "t", b"plain") == b"plain"


def posted(monkeypatch, cfg: dict, subject: str, text: str) -> list:
    sent = []
    monkeypatch.setattr(monitor.urllib.request, "urlopen", lambda req, timeout: sent.append(json.loads(req.data)))
    assert monitor.send({**cfg, "alerts": {"discord_webhook": DISCORD}}, subject, text)
    return sent


def test_off_by_default_the_message_stays_plain(monkeypatch):
    sent = posted(monkeypatch, {**CFG, "thresholds": {}}, "example.org: a test", "A test from box: the alerts of example.org reach you.")
    assert sent == [{"content": "**example.org: a test**\nA test from box: the alerts of example.org reach you."}]


def send_through_monitor(monkeypatch, subject: str, text: str) -> dict:
    """monitor.send with a Discord webhook and the switch on: the embed it posts."""
    sent = posted(monkeypatch, CFG, subject, text)
    assert len(sent) == 1 and "content" not in sent[0] and sent[0]["allowed_mentions"] == {"parse": []}
    e = sent[0]["embeds"][0]
    check_embed(e)
    return e


def test_a_problem_and_its_recovery_in_plain_words(monkeypatch):
    # monitor.py's own changes(): the website's and wiki's containers gone, then back
    state, now = {}, time.time()
    rows = [monitor.row("up.services-web", "alert", "no such container"), monitor.row("http.wiki", "alert", "silent"),
            monitor.row("world.express", "ok", "1 people, 706 bots; tick age 549 ms")]
    told = monitor.changes(rows, state, {})
    assert len(told) == 2
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 2 changes (alert now)", "2026-12-12T17:57Z\n" + "\n".join(told))
    assert e["title"] == "🔴 Problem: Website, Wiki" and e["color"] == ae.RED
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert values["🔴 Website"].startswith("Not running") and values["🔴 Wiki"].startswith("Not answering")
    assert "15 minutes" in values["What to do"]
    assert e["thumbnail"]["url"] == "https://example.org/sprite/item/2347.png"
    assert e["author"]["icon_url"] == "https://example.org/sprite/ui/168.png"
    assert "up.services-web" in e["footer"]["text"]  # the check's own name, for whoever looks into it
    # 10 minutes later both are back
    for k in state["levels"].values():
        k["since"] = now - 600
    rows = [monitor.row("up.services-web", "ok", "running, up 1 min"), monitor.row("http.wiki", "ok", "answers 200", hold=1),
            monitor.row("world.express", "ok", "1 people, 706 bots; tick age 549 ms")]
    told = monitor.changes(rows, state, {})
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 2 changes (ok now)", "2026-12-12T18:07Z\n" + "\n".join(told))
    assert e["title"] == "✅ Working again: Website, Wiki" and e["color"] == ae.GREEN
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert values["✅ Website"] == "Running (started 1 min ago). It was down for 10 min."
    assert values["✅ Wiki"] == "Answering normally. It was down for 10 min."
    assert values["What to do"] == "Nothing to do."
    assert e["thumbnail"]["url"].endswith("/3024.png")


def test_the_game_world_and_a_restart(monkeypatch):
    state = {"levels": {"world.express": {"level": "alert", "since": time.time() - 300, "runs": 0}}}
    told = monitor.changes([monitor.row("world.express", "ok", "0 people, 258 bots; tick age 95 ms")], state, {})
    told.append("restart    academy-express-server-1 was restarted by Docker (out of memory; restart 3)")
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 2 changes (ok now)", "2026-12-13T07:47Z\n" + "\n".join(told))
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert values["✅ The game"] == "Running: 0 players and 258 bots online. It was down for 5 min."
    assert values["🔁 Game server restarted by itself"].startswith("Docker started it again because it ran out of memory")


def test_every_value_monitor_writes_reads_as_a_sentence():
    for key, level, value, want in [
        ("world.express", "alert", "/api/world silent", "Not answering at all"),
        ("world.express", "alert", "last tick 45 s ago", "Frozen: the game has not moved for 45 seconds."),
        ("world.express", "alert", "tick 9 has not advanced since the last check", "Frozen"),
        ("world.express", "ok", "starting (up 1 min)", "Starting up (1 min so far)."),
        ("tick.express", "warn", "mean 350 of 600 ms, worst 900, lag 1; queue 3 (oldest 2000 ms)", "Getting slow"),
        ("up.express-db", "alert", "exited, up 3 min", "Stopped (Docker says: exited)."),
        ("up.services-tls", "warn", "running, unhealthy, up 2 h", "Running, but it says it is unhealthy"),
        ("http.web", "alert", "answers 502", "Answering with an error (502)."),
        ("disk./", "warn", "85% used, 40.0 GB free; inodes 3%", "Getting full: 85% used, 40.0 GB free."),
        ("memory", "alert", "5% available of 32.0 GB", "Almost out: 5% of 32.0 GB free."),
        ("swap", "ok", "64% of 8.6 GB in use; 0 MB written out in 5 min", "Fine: 64% of 8.6 GB swap in use, 0 MB written out"),
        ("swap", "ok", "64% of 8.6 GB in use", "Fine: 64% of 8.6 GB swap in use."),
        ("swap", "warn", "70% of 8.6 GB in use; 150 MB written out in 5 min", "Swapping: 150 MB of memory written out to swap every 5 minutes"),
        ("load", "warn", "9.0 8.0 7.0 on 4 cores", "Busy: average load 8.0 on 4 processor cores."),
        ("backup.express", "alert", "none for 27 h", "None made for 27 h."),
        ("backup.express", "ok", "10 h ago, 300 MB, on this disk only", "Last one 10 h ago (300 MB)."),
        ("tls", "ok", "80 days left at least, 5 names", "Fine: 80 days left"),
    ]:
        assert ae.plainly(key, level, value).startswith(want), (key, ae.plainly(key, level, value))
    assert ae.name_of("up.express-server") == "Game server" and ae.name_of("disk./") == "Disk space" and ae.name_of("odd.x") == "odd.x"


def test_the_daily_summary(monkeypatch):
    # monitor.py's own digest()
    rows = [monitor.row("disk./", "ok", "3% used, 900 GB free; inodes 1%"), monitor.row("backup.express", "ok", "6 h ago, 300 MB, on this disk only"),
            monitor.row("http.web", "alert", "silent")]
    state = {"day": {"people": {"express": 2}, "tick": {"express": 91.0}, "restarts": 0}}
    line = monitor.digest(CFG, rows, state)
    e = send_through_monitor(monkeypatch, f"{CFG['name']} daily: alert", line)
    values = {f["name"]: f["value"] for f in e["fields"]}
    assert e["title"] == "☀️ Daily report: something is wrong" and e["color"] == ae.RED
    assert values["👥 Most players online"] == "2" and values["⏱️ Game speed"].startswith("Smooth all day")
    assert values["💾 Disk space"] == "3% used" and values["🗄️ Backups"] == "✅ 1 of 1 made" and values["🔁 Unplanned restarts"] == "None"
    assert values["🚨 Problems right now"] == "🔴 Website" and "What to do" in values
    ok = monitor.digest(CFG, rows[:2], state)
    e = send_through_monitor(monkeypatch, f"{CFG['name']} daily: ok", ok)
    assert e["title"] == "☀️ Daily report: all good" and e["color"] == ae.GREEN and e["thumbnail"]["url"].endswith("/2575.png")
    assert "What to do" not in {f["name"] for f in e["fields"]}


def test_the_test_message_and_an_unknown_one(monkeypatch):
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: a test", f"A test from box: the alerts of {CFG['name']} reach you.")
    assert e["title"] == "🐔 Test message" and "sent from box" in e["footer"]["text"]
    assert e["author"]["name"] == "Example" and "Example's server alerts" in e["description"]
    e = send_through_monitor(monkeypatch, f"{CFG['name']}: 1 changes (warn now)", "2026-12-13T07:47Z\na line this module does not know")
    assert "a line this module does not know" in json.dumps(e)  # never dropped


def test_an_error_in_the_embed_still_sends_the_plain_message(monkeypatch):
    monkeypatch.setattr(ae, "monitor_embed", lambda *a: 1 / 0)
    assert ae.message(DISCORD, CFG, "s", "t", b"plain") == b"plain"
