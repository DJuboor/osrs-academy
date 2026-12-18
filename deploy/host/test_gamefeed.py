"""deploy/host/gamefeed.py: which levels, totals, experience, quests, deaths and drops a Discord game feed tells, its
lists against the game's own items, and the reading of the world's file (each line once, through its rename, never a
flood, a failed post tried again, the webhook's channel checked)."""
import fnmatch
import importlib.util
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "deploy/host/gamefeed.py"
HOOK = "https://discord.com/api/webhooks/123456789012345678/" + "a" * 60
SITE = "https://example.org"
NOW = 1_800_000_000


def load():
    spec = importlib.util.spec_from_file_location("gamefeed", SCRIPT)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    m.time.sleep = lambda s: None
    return m


def ev(kind, t=NOW, **more):
    return {"t": t * 1000, "kind": kind, "player": "iron_bob", "rights": 0, **more}


def titles(m, e):
    return [c["title"] for c in m.cards(e, SITE, m.load_drops())]


def test_levels_totals_experience_quests_and_deaths_are_told_at_their_marks():
    m = load()
    assert [n for n in range(1, 121) if m.level_mark(n - 1, n)] == list(range(5, 100, 5)) + [99, 120]
    assert titles(m, ev("level", skill="Woodcutting", **{"from": 49}, level=50, total=734, totalFrom=733, combat=61)) == ["Iron Bob reached level 50 Woodcutting"]
    assert titles(m, ev("level", skill="Woodcutting", **{"from": 50}, level=51, total=735, totalFrom=734, combat=61)) == []
    c = m.cards(ev("level", skill="Runecrafting", **{"from": 98}, level=99, total=1750, totalFrom=1749, combat=100), SITE, [])
    assert c[0]["title"] == "🎉 Iron Bob reached level 99 Runecrafting!" and c[0]["thumbnail"]["url"] == SITE + "/icon/runecraft.png"
    assert titles(m, ev("xp", skill="Fishing", **{"from": 24_999_999}, xp=25_000_001)) == ["Iron Bob reached 25M Fishing experience"]
    c = m.cards(ev("quest", quest="Dragon Slayer", points=2, qp=34, qpMax=300, done=21, quests=150, all=False), SITE, [])
    assert c[0]["description"] == "Quest points: 34 of 300 (+2)\nQuests done: 21 of 150"
    assert m.cards(ev("death", by={"kind": "npc", "name": "Hill Giant", "combat": 28}, safe=False, combat=61, total=734), SITE, [])[0]["description"].startswith("Killed by **Hill Giant** (level 28).")
    assert m.cards(ev("death", by={"kind": "npc", "name": "Barricade"}, safe=True), SITE, []) == []


def test_only_listed_drops_are_told_with_where_they_came_from_and_their_chance():
    m = load()
    c = m.cards(ev("drop", item=4151, name="Abyssal whip", amount=1, **{"from": "Abyssal demon"}, odds=512.0, per="kill"), SITE, m.load_drops())
    assert c[0]["title"] == "⭐ Iron Bob received Abyssal whip" and c[0]["description"] == "Dropped by **Abyssal demon**.\nDrop chance: 1 in 512."
    assert c[0]["thumbnail"]["url"] == SITE + "/icon/item/4151.png" and c[0]["color"] == m.GOLD
    for junk in ("Bones", "Coins", "Rune platebody", "null", ""):
        assert titles(m, ev("drop", item=1, name=junk, amount=30, **{"from": "Goblin"})) == [], junk
    # a mention in a name is shown as text, and the message mentions nobody
    c = m.cards({**ev("death", by={"kind": "npc", "name": "[x](http://e.example) @everyone"}, safe=False), "player": "<@1>"}, SITE, [])[0]
    assert c["title"] == "💀 A player died" and "\\@everyone" in c["description"]
    assert json.loads(m.payload(c))["allowed_mentions"] == {"parse": []}


def test_every_line_of_the_lists_names_an_item_of_the_game():
    m = load()
    names = {" ".join(str(x.get("name", "")).lower().split()) for x in json.loads((ROOT / "server/data/configs/item_configs.json").read_text())}
    drops = m.load_drops()
    assert {t for t, _ in drops} == {"jackpot", "notable"}
    for tier, pat in drops:
        assert any(fnmatch.fnmatchcase(n, pat) for n in names), f"[{tier}] {pat}: no such item in the game"
    assert not re.search(r"\bAIs?\b|co-?pilot|\bagents?\b", SCRIPT.read_text() + (ROOT / "deploy/host/gamefeed-drops.txt").read_text())


def setup(tmp_path, m, monkeypatch, sent, fail=None):
    data = tmp_path / "data"
    live = data / "express/data/logs/live"
    live.mkdir(parents=True)
    (data / "secrets.env").write_text(f"OTHER=1\nGAMEFEED_DISCORD_WEBHOOK={HOOK}\n")
    monkeypatch.setattr(m, "channel_of", lambda hook: "42")

    def post(hook, batch):
        assert hook == HOOK and 0 < len(batch) <= 10
        if fail and fail[0]:
            return False
        sent.append([c["title"] for c in batch])
        return True
    monkeypatch.setattr(m, "post", post)
    return data, live / "gamefeed.jsonl"


def write(feed, *events):
    with feed.open("a") as f:
        for e in events:
            f.write(json.dumps(e) + "\n")


def whip(n=0, t=NOW):
    return ev("drop", t=t, item=4151, name="Abyssal whip", amount=1 + n, **{"from": "Abyssal demon"})


def test_each_line_is_posted_once_through_a_rename_and_a_failed_post_is_tried_again(tmp_path, monkeypatch, capsys):
    m, sent, fail = load(), [], [False]
    data, feed = setup(tmp_path, m, monkeypatch, sent, fail)
    # Given the first run, which starts at the file's end
    write(feed, whip())
    assert m.once(data, "express", SITE, {}, NOW) == 0 and sent == []
    # When a listed drop, an unlisted one, a level and half a line come, then the listed and the level are posted once
    write(feed, whip(), ev("drop", item=526, name="Bones", amount=1), ev("level", skill="Attack", **{"from": 4}, level=5, total=40, totalFrom=39, combat=4))
    with feed.open("a") as f:
        f.write('{"t": 1, "kind": "dro')
    assert m.once(data, "express", SITE, {}, NOW) == 2 and sent == [["⭐ Iron Bob received Abyssal whip", "Iron Bob reached level 5 Attack"]]
    # And a post Discord does not take is tried again; the world's rename of its file loses nothing
    feed.write_text(feed.read_text().rsplit("\n", 1)[0] + "\n")
    m.once(data, "express", SITE, {}, NOW)
    write(feed, whip(1))
    fail[0] = True
    assert m.once(data, "express", SITE, {}, NOW) == -1
    fail[0] = False
    feed.rename(feed.with_name("gamefeed.1.jsonl"))
    write(feed, whip(2))
    assert m.once(data, "express", SITE, {}, NOW) == 2 and sent[-1] == ["⭐ Iron Bob received 2 x Abyssal whip", "⭐ Iron Bob received 3 x Abyssal whip"]
    # And a webhook of another channel than the one named posts nothing; the address is never printed
    write(feed, whip())
    assert m.once(data, "express", SITE, {}, NOW, channel="7") == -1
    assert HOOK not in capsys.readouterr().out
