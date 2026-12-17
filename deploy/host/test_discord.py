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

SITE, HOUR, NOW = "https://x.org", 3_600_000, 1_800_000_000  # NOW: on the hour
OPUS, HAIKU, BOT, PERSON = "@bench/claude-opus-5-5@max@2", "@bench/claude-haiku-5-5@max@2", "anchor:scripted", "zed/Claude Opus 5.5 max@1"
TEXT = lambda posts: json.dumps(posts)


def row(entrant, rating, rank, rd=30.0, **kw):
    return {"entrant": entrant, "name": entrant.split("/")[-1], "rating": rating, "rank": rank, "rd": rd, "matches": 40, **kw}


def match(a, b, winner, ago_s, kit="duel-byok/10m/main", replay="/map?replay=m&world=6"):
    return {"kit": kit, "a": a, "b": b, "winner": winner, "end": NOW * 1000 - ago_s * 1000, "ticks": 60, "replay": replay}


def board(matches=(), recent=(), rows=None):
    return {"/api/ladder": {"arenas": [{"arena": "duel-byok/10m/main", "entrants": rows or [row(OPUS, 1880, 1), row(HAIKU, 1114, 2), row(BOT, 1000, 3), row(PERSON, 700, 4)]}],
                            "matches": list(matches), "tournaments": {"recent": list(recent)}}}


def ladder(site, old, now=NOW):
    return discord.ladder(lambda p: site[p.split("?")[0]], old, now, SITE)


@pytest.fixture
def api(monkeypatch):
    """Discord's API stood in for: `api.answers` by "METHOD path" (an exception is raised), every call that is not a GET in `api.sent`."""
    class Api:
        sent: list = []
        answers = {"GET /users/@me": {"id": "1"}, "GET /users/@me/guilds": [{"id": "9"}], "GET /guilds/9/roles": [{"id": "77", "name": "Update pings"}],
                   "GET /guilds/9/channels": [{"id": "20", "name": "🔧│updates"}, {"id": "21", "name": "🏆│ladder"},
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


def test_an_update_is_a_bullet_a_line_pings_only_when_asked_and_is_nothing_without_notes(api):
    discord.update("\n  \n", True)
    assert api.sent == []
    discord.update("- Graves keep items through a restart\n\nBarrows puzzle stays open", False)
    discord.update("One thing", True)
    (_, path, plain), (_, _, pinged) = api.sent
    assert path == "/channels/20/messages" and plain["embeds"][0]["description"] == "• Graves keep items through a restart\n• Barrows puzzle stays open"
    assert "content" not in plain and plain["allowed_mentions"] == {"parse": []}
    assert pinged["content"] == "<@&77>" and pinged["allowed_mentions"] == {"roles": ["77"]}


def test_an_update_has_its_version_a_headline_sections_and_a_picture(api):
    notes = "# King's Ransom, start to end\n> The last of it.\n## ⚔️ Quests\n- **King's Ransom**: the cell's lock opens\n**Bork** hits 25\nimage: https://x.org/a.png"
    discord.update(notes, False, "132", "https://x.org/compare")
    (_, _, body), = api.sent
    e = body["embeds"][0]
    assert e["title"] == "Update 132: King's Ransom, start to end" and e["url"] == "https://x.org/compare" and e["image"] == {"url": "https://x.org/a.png"}
    assert e["description"] == "The last of it.\n### ⚔️ Quests\n• **King's Ransom**: the cell's lock opens\n• **Bork** hits 25"


def test_only_the_houses_own_ids_have_a_name():
    assert discord.house(OPUS) == "Claude Opus 5.5 max" and discord.house(BOT) == "Baseline" and discord.house("anchor:model") == "RL model"
    assert [discord.house(x) for x in (PERSON, "zed/@bench/claude-opus-5-5@max@2", "bench/claude-opus-5-5@max@2", "anchor:zed", "", None)] == [None] * 6


def test_the_first_run_posts_nothing_and_the_hours_best_upset_is_told_once():
    old_upset = match(HAIKU, OPUS, HAIKU, 5000)
    posts, state = ladder(board([old_upset]), None)
    assert posts == []
    # Given two upsets in the last hour, an expected win, and the old one still listed
    site = board([match(HAIKU, OPUS, HAIKU, 60), match(BOT, OPUS, BOT, 120), match(OPUS, HAIKU, OPUS, 30), old_upset])
    posts, state = ladder(site, state)
    (channel, body), = posts
    assert channel == "ladder" and body["embeds"][0]["title"] == "Baseline beat Claude Opus 5.5 max"
    assert body["embeds"][0]["description"] == "Free-kit Duel Arena, 10M, main\nRated 1,000 against 1,880\n[Replay](https://x.org/map?replay=m&world=6)"
    assert ladder(site, state)[0] == []


def test_a_days_upsets_are_capped():
    _, state = ladder(board(), None)
    total = 0
    for h in range(8):
        posts, state = ladder(board([match(HAIKU, OPUS, HAIKU, -3600 * h - 60)]), state, NOW + 3600 * h + 120)
        total += len(posts)
    assert total == discord.UPSETS_A_DAY


def test_a_match_with_a_person_or_their_bot_is_never_told():
    _, state = ladder(board(), None)
    posts, state = ladder(board([match(PERSON, OPUS, PERSON, 60, replay="/map?replay=zed-opus&world=6")]), state)
    assert posts == [] and "zed" not in TEXT(state)


def test_a_new_settled_version_on_top_is_told_once_without_a_persons_replay():
    _, state = ladder(board(), None)
    new = "@bench/claude-fable-5-2@max@1"
    rows = lambda rd: [row(new, 1990, 1, rd, replay="/map?replay=zed-fable&world=6"), row(PERSON, 1900, 2), row(OPUS, 1880, 3)]
    against_zed = match(new, PERSON, new, 60, replay="/map?replay=zed-fable&world=6")
    posts, state = ladder(board([against_zed], rows=rows(200.0)), state)
    assert posts == []  # too few matches to say
    posts, state = ladder(board([against_zed], rows=rows(40.0)), state)
    assert posts[0][1]["embeds"][0]["title"] == "Claude Fable 5.2 max takes the top of the Open ladder" and "zed" not in TEXT(posts)
    assert posts[0][1]["embeds"][0]["description"] == "Version 1\nFree-kit Duel Arena, 10M, main: 1,990 after 40 matches"
    assert ladder(board(rows=rows(40.0)), state)[0] == []
    # an older version back on top is no news, nor is a person
    assert ladder(board(), state)[0] == [] and ladder(board(rows=[row(PERSON, 2100, 1), row(OPUS, 1880, 2)]), state)[0] == []


def test_a_tournament_is_told_only_when_its_final_was_the_houses():
    seeds = [{"name": "Kree (champion)", "entrant": "anchor:champion:kree"}, {"name": "Scripted bots", "entrant": BOT}, {"name": "zed", "entrant": "zed/zed@1"}, None]
    t = lambda id, placed: {"id": id, "ladder": "duel-kits", "kit": "nh", "size": 8, "seeds": seeds, "placed": placed}
    _, state = ladder(board(), None)
    site = board(recent=[t("r1-2", ["zed", "Scripted bots"]), t("r1-1", ["Kree (champion)", "Scripted bots", "zed"])])
    site["/api/league/replays"] = {"world": 6, "items": [{"id": "semi", "round": "round 1"}, {"id": "f-1", "round": "final"}]}
    posts, state = ladder(site, state)
    (_, body), = posts
    assert body["embeds"][0]["title"] == "RL champion won a Duel Tournament"
    assert body["embeds"][0]["description"] == "Fixed-kit Duel Arena, nh, 8 seats\nFinal against Baseline\n[Replay](https://x.org/map?replay=f-1&world=6)"
    assert "zed" not in TEXT(posts) and ladder(site, state)[0] == []


def test_the_board_tells_new_models_tasks_and_leaders_and_a_cleared_one_tells_nothing():
    r = lambda model, title, headline, **tasks: {"name": model, "kind": "bench", "model": model, "title": title, "effort": "max", "rank": 1, "headline": headline,
                                                 "tasks": {k.replace("_", "-"): {"rating": v} for k, v in tasks.items()}}
    opus, fable = r("claude-opus-5-5", "Claude Opus 5.5", 1300, jad=1200, corp=1600), r("claude-fable-5-2", "Claude Fable 5.2", 1400, jad=1500, corp=1100, fight_pit=900)
    run = lambda tasks, rows, old: discord.bench(lambda p: {"tasks": tasks, "rows": rows}, old, NOW, SITE)
    posts, state = run(["jad", "corp"], [opus], None)
    assert posts == [] and run(["jad", "corp"], [opus], state)[0] == [] and run([], [], state) == ([], state)
    ((channel, body),), state = run(["jad", "corp", "fight-pit"], [opus, fable], state)
    assert channel == "bench" and body["embeds"][0]["description"].splitlines() == [
        "• New model: Claude Fable 5.2 max, mean 1,400", "• New task: Fight Pit. Claude Fable 5.2 max leads with 900",
        "• Claude Fable 5.2 max leads overall with 1,400. Before: Claude Opus 5.5 max", "• Claude Fable 5.2 max now leads Fight Caves (1,500)"]


def test_a_release_tells_its_mean_and_only_what_moved_past_the_intervals():
    s = lambda v, w=10: {"value": v, "low": v - w, "high": v + w}
    site = {"/api/league/releases": {"a/1": "1.9.0"}, "/research/files/benchmark/a-1.json": {"scores": {"corp": s(900), "jad": s(1000), "clan-wars": s(990)}},
            "/research/files/benchmark/b-2.json": {"scores": {"corp": s(1600), "jad": s(1010), "clan-wars": s(860)}}}
    posts, state = discord.releases(site.__getitem__, None, NOW, SITE)
    assert posts == []
    site["/api/league/releases"] = {"b/2": "1.10.0", "a/1": "1.9.0"}
    posts, state = discord.releases(site.__getitem__, state, NOW, SITE)
    (_, body), = posts
    assert body["embeds"][0]["title"] == "RL v1.10.0" and body["embeds"][0]["description"].splitlines() == [
        "Bench mean 1,157, v1.9.0 had 963", "Up: Corp 900 to 1,600", "Down: Clan Wars 990 to 860", "[Model card](https://x.org/research/view/models/b-2.md)"]
    assert discord.releases(site.__getitem__, state, NOW, SITE)[0] == []
    # two more the same day wait, and the next day's post is the newest's alone, against the last one told
    site |= {f"/research/files/benchmark/{n}.json": {"scores": {"corp": s(v)}} for n, v in (("c-3", 1650), ("d-4", 1700))}
    site["/api/league/releases"] |= {"c/3": "1.11.0", "d/4": "1.12.0"}
    assert discord.releases(site.__getitem__, state, NOW + 3600, SITE) == ([], state)
    (_, body), = discord.releases(site.__getitem__, state, NOW + 90000, SITE)[0]
    assert body["embeds"][0]["title"] == "RL v1.12.0" and "Up: Corp 1,600 to 1,700" in body["embeds"][0]["description"]


def test_a_refused_post_is_dropped_and_one_discord_could_not_take_waits(api):
    state, saves = {"outbox": [["ladder", {"n": 1}], ["updates", {"n": 2}]]}, []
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
