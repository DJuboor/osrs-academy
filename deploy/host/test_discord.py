"""deploy/host/discord.py: what it posts, what it never names, and the forums' posts as reports; no network."""

import importlib.util
import io
import json
import zipfile
from pathlib import Path
from urllib.error import HTTPError

import pytest

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("discord_host", ROOT / "deploy/host/discord.py")
discord = importlib.util.module_from_spec(spec)
spec.loader.exec_module(discord)

SITE, NOW = "https://x.org", 1_800_000_000  # NOW: on the hour


@pytest.fixture
def api(monkeypatch):
    """Discord's API stood in for: `api.answers` by "METHOD path" (an exception is raised), every call that is not a GET in `api.sent`."""
    class Api:
        sent: list = []
        answers = {"GET /users/@me": {"id": "1"}, "GET /users/@me/guilds": [{"id": "9"}], "GET /guilds/9/roles": [{"id": "77", "name": "Update pings"}],
                   "GET /guilds/9/channels": [{"id": "20", "name": "🔧│updates"}, {"id": "21", "name": "bench"},
                       {"id": "30", "name": "🐛│bugs", "available_tags": [{"id": "5", "name": "Express"}, {"id": "6", "name": "Fixed"}, {"id": "7", "name": "Not a bug"}]},
                       {"id": "31", "name": "💡│ideas", "available_tags": []}]}

        def __call__(self, method, path, body=None):
            if method != "GET":
                self.sent.append((method, path, body))
            got = self.answers.get(f"{method} {path}", {})
            if isinstance(got, Exception):
                raise got
            return got
    a = Api()
    a.sent, a.answers = [], dict(Api.answers)
    monkeypatch.setattr(discord, "api", a)
    return a


def update(tmp_path, notes, ping=False, version="", changes="", now=NOW):
    discord.update(notes, ping, version, changes, kept=tmp_path / "discord/updates.json", now=now)


def test_an_update_is_a_bullet_a_line_pings_only_when_asked_and_is_nothing_without_notes(api, tmp_path):
    update(tmp_path, "\n  \n", True)
    assert api.sent == []
    update(tmp_path, "- Graves keep items through a restart\n\nBarrows puzzle stays open")
    update(tmp_path, "One thing", True)
    (_, path, plain), (_, _, pinged) = api.sent
    assert path == "/channels/20/messages" and plain["embeds"][0]["description"] == "• Graves keep items through a restart\n• Barrows puzzle stays open"
    assert "content" not in plain and plain["allowed_mentions"] == {"parse": []}
    assert pinged["content"] == "<@&77>" and pinged["allowed_mentions"] == {"roles": ["77"]}


def test_a_days_updates_are_one_post(api, tmp_path):
    api.answers["POST /channels/20/messages"] = {"id": "42"}
    api.answers["PATCH /channels/20/messages/42"] = {"id": "42"}
    update(tmp_path, "The morning's", version="7")
    update(tmp_path, "The evening's", version="8", now=NOW + 3600)
    update(tmp_path, "The next day's", version="9", now=NOW + 86400)
    assert [(m, p) for m, p, _ in api.sent] == [("POST", "/channels/20/messages"), ("PATCH", "/channels/20/messages/42"), ("POST", "/channels/20/messages")]
    e = api.sent[1][2]["embeds"][0]
    assert (e["title"], e["description"]) == ("Update 8", "• The evening's\n• The morning's") and api.sent[2][2]["embeds"][0]["description"] == "• The next day's"
    # the day's post deleted by hand: the next one is a post again
    api.answers["PATCH /channels/20/messages/42"] = HTTPError("", 404, "", {}, None)
    update(tmp_path, "Later", now=NOW + 86400 + 60)
    assert api.sent[-1][0] == "POST"


def test_release_log_distinguishes_a_skipped_post_from_a_discord_receipt(api, capsys, tmp_path):
    update(tmp_path, "# Headline only")
    assert "skipped" in capsys.readouterr().out and not api.sent
    api.answers["POST /channels/20/messages"] = {"id": "42"}
    update(tmp_path, "A game change")
    assert "https://discord.com/channels/9/20/42" in capsys.readouterr().out


def test_an_update_has_its_version_a_headline_sections_and_a_picture(api, tmp_path):
    notes = "# King's Ransom, start to end\n> The last of it.\n## ⚔️ Quests\n- **King's Ransom**: the cell's lock opens\n**Bork** hits 25\nimage: https://x.org/a.png"
    update(tmp_path, notes, False, "132", "https://x.org/compare")
    (_, _, body), = api.sent
    e = body["embeds"][0]
    assert e["title"] == "Update 132: King's Ransom, start to end" and e["url"] == "https://x.org/compare" and e["image"] == {"url": "https://x.org/a.png"}
    assert e["description"] == "The last of it.\n### ⚔️ Quests\n• **King's Ransom**: the cell's lock opens\n• **Bork** hits 25"


def league(rows, version="0.2.0", tasks=("jad", "corp", "fight-pit")):
    return lambda p: {"bench": version, "tasks": list(tasks), "rows": rows}


def test_the_bench_tells_only_a_new_leader_of_a_field():
    r = lambda title, rank, headline: {"kind": "bench", "model": title.lower().replace(" ", "-"), "title": title, "effort": "max", "rank": rank, "headline": headline, "tasks": {"jad": {"rating": headline + 9}, "corp": {"rating": headline}}}
    old = league([r("Claude Opus 5.5", 1, 1300), r("GPT-6.2 Sol", 2, 1191), r("Baseline", 3, 1000)])
    posts, state = discord.bench(old, None, NOW, SITE)
    assert posts == [] and discord.bench(old, state, NOW, SITE) == ([], state)
    # a board cleared for a rerun says nothing while it fills, and nothing when its leader comes back
    assert discord.bench(league([r("GPT-6.2 Sol", 1, 1191)]), state, NOW, SITE) == ([], state)
    ((channel, body),), state = discord.bench(league([r("Claude Fable 5.2", 1, 1400), r("Claude Opus 5.5", 2, 1300), r("GPT-6.2 Sol", 3, 1191)]), state, NOW, SITE)
    assert channel == "bench" and body["content"] == ("**Claude Fable 5.2 max** leads the Bench with 1,400, ahead of Claude Opus 5.5 max at 1,300. "
                                                      "Its best task is Fight Caves. [Board and replays](<https://x.org/bench>)")


def test_a_release_tells_what_moved_past_the_intervals_and_its_known_failures():
    s = lambda v, w=10: {"value": v, "low": v - w, "high": v + w}
    card = "# b-2\n\nKnown failures:\n\n- **Castle Wars:** its team loses (6-10). More words.\n- **Live play is\n  unmeasured:** the Bench plays the kernel.\n\nAfter."
    site = {"/api/league/releases": {"a/1": "1.9.0"}, "/research/files/benchmark/a-1.json": {"scores": {"corp": s(900), "jad": s(1000), "clan-wars": s(990)}},
            "/research/files/benchmark/b-2.json": {"scores": {"corp": s(1600), "jad": s(1010), "clan-wars": s(860)}}, "/research/files/models/b-2.md": card}
    posts, state = discord.releases(site.__getitem__, None, NOW, SITE)
    assert posts == []
    site["/api/league/releases"] = {"b/2": "1.10.0", "a/1": "1.9.0"}
    posts, state = discord.releases(site.__getitem__, state, NOW, SITE)
    (channel, body), = posts
    e = body["embeds"][0]
    assert channel == "bench" and e["title"] == "🧠 RL v1.10.0: Bench 1,157, up from 963" and e["url"] == "https://x.org/research/view/models/b-2.md"
    assert {f["name"]: f["value"] for f in e["fields"]} == {"Better at": "Corp 900 → 1,600", "Worse at": "Clan Wars 990 → 860",
                                                         "Known failures": "• **Castle Wars:** its team loses (6-10).\n• **Live play is unmeasured:** the Bench plays the kernel."}
    assert discord.releases(site.__getitem__, state, NOW, SITE)[0] == []
    # two more the same day wait, and the next day's post is the newest's alone, against the last one told
    site |= {f"/research/files/benchmark/{n}.json": {"scores": {"corp": s(v)}} for n, v in (("c-3", 1650), ("d-4", 1700))}
    site |= {"/api/league/releases": site["/api/league/releases"] | {"c/3": "1.11.0", "d/4": "1.12.0"}, "/research/files/models/d-4.md": "No list."}
    assert discord.releases(site.__getitem__, state, NOW + 3600, SITE) == ([], state)
    (_, body), = discord.releases(site.__getitem__, state, NOW + 90000, SITE)[0]
    assert body["embeds"][0]["title"] == "🧠 RL v1.12.0: Bench 1,700, up from 1,157" and body["embeds"][0]["fields"][0]["value"] == "Corp 1,600 → 1,700"


def test_a_refused_post_is_dropped_and_one_discord_could_not_take_waits(api):
    state, saves = {"outbox": [["bench", {"n": 1}], ["updates", {"n": 2}]]}, []
    api.answers["POST /channels/21/messages"] = HTTPError("", 400, "", {}, None)
    api.answers["POST /channels/20/messages"] = HTTPError("", 503, "", {}, None)
    with pytest.raises(HTTPError):
        discord.flush(state, lambda: saves.append(1))
    assert state["outbox"] == [["updates", {"n": 2}]] and len(saves) == 1


def thread(api, id, name="It broke", owner="42", forum="30", **message):
    api.answers.setdefault("GET /guilds/9/threads/active", {"threads": []})["threads"].append({"id": str(id), "name": name, "parent_id": forum, "owner_id": owner, "applied_tags": ["5"]})
    api.answers[f"GET /channels/{id}/messages/{id}"] = {"author": {"username": "Zed.Q/../x"}, "content": "The door\nis stuck", "attachments": [], **message}


def test_a_forum_post_becomes_a_report_once_and_the_bots_own_thread_never(api, tmp_path, monkeypatch):
    png = b"\x89PNG\r\n\x1a\n" + b"x" * 50
    monkeypatch.setattr(discord, "image", lambda a: (png, "png") if a["url"] == "good" else None)
    thread(api, 1 << 40, owner="1", name="How to report a bug")
    thread(api, 2 << 40, attachments=[{"url": "bad", "filename": "../../etc/passwd"}, {"url": "good"}])
    thread(api, 3 << 40, name="A pet rock", forum="31")
    thread(api, 4 << 40, forum="20")  # not a forum of reports
    state: dict = {}
    discord.collect(state, tmp_path / "out", NOW, lambda: None)
    files = sorted((tmp_path / "out").iterdir())
    assert len(files) == 2 and all(f.suffix == ".zip" for f in files)
    with zipfile.ZipFile(io.BytesIO(files[0].read_bytes())) as z:
        assert sorted(z.namelist()) == ["report.json", "screen.png"]
        r = json.loads(z.read("report.json"))
    assert r["kind"] == "bug" and r["player"] == "zed_q_x" and r["tags"] == ["Express"] and r["id"] == files[0].stem
    assert r["text"].startswith("It broke\n\nThe door\nis stuck\n\nTags: Express\nhttps://discord.com/channels/9/") and "1 attachment(s) not copied" in r["text"]
    assert json.loads(zipfile.ZipFile(files[1]).read("report.json"))["kind"] == "feature"
    # `just bugs inbox` reads them from the bucket's listing
    spec = importlib.util.spec_from_file_location("bugs", ROOT / "deploy/issues/bugs.py")
    bugs = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(bugs)
    assert bugs.outbox_rows(f"2030-01-01 00:00:00 10 reports/discord/{files[0].name}")[0]["world"] == "discord"
    # And they are taken once
    for f in files:
        f.unlink()
    discord.collect(state, tmp_path / "out", NOW, lambda: None)
    assert list((tmp_path / "out").iterdir()) == [] and api.sent == []


def test_an_image_comes_from_discords_cdn_alone_and_is_one(monkeypatch):
    asked = []

    class Opener:
        def open(self, req, timeout):
            asked.append(req.full_url)
            return io.BytesIO(b"<svg onload=x>" if "svg" in req.full_url else b"\xff\xd8\xff" + b"x" * 9)
    monkeypatch.setattr(discord.urllib.request, "build_opener", lambda *a: Opener())
    url = "https://cdn.discordapp.com/attachments/1/2/a.jpg?ex=1"
    assert discord.image({"url": url, "size": 12})[1] == "jpg"
    for bad in ("http://cdn.discordapp.com/a.jpg", "https://cdn.discordapp.com.evil.org/a.jpg", "https://cdn.discordapp.com@evil.org/a.jpg", "file:///etc/passwd", "https://evil.org/a.jpg"):
        assert discord.image({"url": bad, "size": 12}) is None
    assert discord.image({"url": url, "size": discord.IMAGE_MAX + 1}) is None and asked == [url]
    assert discord.image({"url": "https://cdn.discordapp.com/svg", "size": 12}) is None


def test_an_answer_replies_in_the_reports_thread_and_moves_its_outcome_tag(api):
    api.answers |= {"GET /channels/55": {"parent_id": "30", "applied_tags": ["5", "7"]}, "GET /channels/30": api.answers["GET /guilds/9/channels"][2]}
    state = {"collect": {"threads": {"r-1": "55"}}}
    discord.answer(state, "r-1", "fixed", "fixed: the door opens\n")
    assert api.sent == [("POST", "/channels/55/messages", {"content": "fixed: the door opens", "allowed_mentions": {"parse": []}}), ("PATCH", "/channels/55", {"applied_tags": ["5", "6"]})]
    with pytest.raises(SystemExit):
        discord.answer(state, "r-2", "fixed", "x")


def test_the_watched_repositories_new_commits_go_to_the_staff_once_a_day():
    rows = [{"sha": s * 8, "commit": {"message": m}} for s, m in (("c", "Third @everyone [x](http://e.vil)\n\nbody"), ("b", "Second"), ("a", "First"))]
    # Given the first run: nothing is told, where it stands is kept
    posts, state = discord.upstream(lambda r: rows[1:], ["o/r"], None, NOW)
    assert posts == [] and state["seen"] == {"o/r": ["Second", "First"]}
    # When a commit comes and the rest are rebased (new ids), within the day nothing is asked; after it, the new one
    # alone is told, its words made plain
    rows = [rows[0]] + [c | {"sha": "f" * 8} for c in rows[1:]]
    assert discord.upstream(lambda r: 1 / 0, ["o/r"], state, NOW + 3600) == ([], state)
    (channel, body), = discord.upstream(lambda r: rows, ["o/r"], state, NOW + 90000)[0]
    assert channel == "staff" and body["embeds"][0]["title"] == "o/r: 1 new commits" and body["allowed_mentions"] == {"parse": []}
    assert body["embeds"][0]["description"] == "• `ccccccc` Third  everyone  x (http://e.vil)"
    # And a host that names none asks nothing
    assert discord.upstream(lambda r: 1 / 0, [], None, NOW)[0] == []
