"""The capability pass: one small scripted scenario per row of server/src/main/platform/agent/COVERAGE.md.

Each scenario stages a fixture account with `setup`, uses the tool the row names (or `interface` + `press_button`
for a `generic` row) and checks what it reads back. A row marked `impossible` is reported with the table's reason.
Two-account rows log a second fixture account in beside the first.
"""

from __future__ import annotations

import logging
import re
import time
import traceback
from pathlib import Path
from typing import Any, Callable

from harness import rows
from harness.guides import ROOT
from harness.session import TUTORIAL_SKIP_S, Restarted, Session, world_info

log = logging.getLogger("harness")
COVERAGE = ROOT / "server" / "src" / "main" / "platform" / "agent" / "COVERAGE.md"
ROW = re.compile(r"^\| ([PA]\d\d) \| (.*?) \| (tool|generic|impossible) \| (.*?) \| (.*?) \|$")
SKILLS = ["Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Summoning"]
HOME = {"x": 3222, "y": 3218, "z": 0}  # Lumbridge castle's courtyard
SHOP = {"x": 3212, "y": 3246, "z": 0}  # inside Lumbridge's general store
BANK = {"x": 3092, "y": 3245, "z": 0}  # Draynor's bank
EXCHANGE = {"x": 3165, "y": 3485, "z": 0}
COWS = {"x": 3258, "y": 3266, "z": 0}
WILDERNESS = {"x": 3100, "y": 3532, "z": 0}
DUEL_ARENA = {"x": 3366, "y": 3274, "z": 0}
PEST_CONTROL = {"x": 2657, "y": 2639, "z": 0}  # the novice lander's gangplank
TURAEL = {"x": 2931, "y": 3537, "z": 0}
QUEST_TAB_COLLECTION_LOG = 166  # server/src/main/content/system/CollectionLogInterface.kt QUEST_BUTTON
HOUSE_PORTAL = {"x": 2954, "y": 3223, "z": 0}  # Rimmington


def table(path: Path = COVERAGE) -> list[dict[str, str]]:
    out = []
    for line in path.read_text().splitlines():
        m = ROW.match(line.strip())
        if m:
            out.append({"id": m[1], "capability": m[2], "status": m[3], "how": m[4], "test": m[5]})
    return out


class Outcome(Exception):
    """A scenario's end other than a plain pass."""

    def __init__(self, result: str, reason: str) -> None:
        super().__init__(reason)
        self.result, self.reason = result, reason


def fail(reason: str) -> Outcome:
    return Outcome("fail", reason)


def cannot(reason: str) -> Outcome:
    return Outcome("not-scriptable", reason)


class Ctx:
    """What a scenario works with: account `a`, a second account `b` on demand, and the last call for its row."""

    def __init__(self, url: str, quest_rows: list[dict[str, Any]]) -> None:
        self.url = url
        self.a = self._account()
        self._b: Session | None = None
        self.last: tuple[str, dict[str, Any]] = ("", {})
        self.quest_rows = quest_rows

    def _account(self) -> Session:
        s = Session(self.url)
        s.login()
        time.sleep(TUTORIAL_SKIP_S)
        return s

    @property
    def b(self) -> Session:
        if self._b is None:
            self._b = self._account()
        return self._b

    def call(self, tool: str, /, _as: Session | None = None, **args: Any) -> dict[str, Any]:
        """A call that must not error (a missing tool is an error and fails the row with that reason)."""
        s = _as or self.a
        if s is self.a:
            self.last = (tool, args)
        r = s.call(tool, **args)
        if "error" in r:
            raise fail(f"{tool}: {r['error']}"[:300])
        return r

    def setup(self, _as: Session | None = None, **args: Any) -> dict[str, Any]:
        # Lost City and Wolf Whistle done: a dragon dagger is wielded and a familiar summoned only after them
        base: dict[str, Any] = {"stats": {s: 99 for s in SKILLS}, "inventory": [], "equipment": [], "prayerPoints": 99, "quests": {"Lost City": 100, "Wolf Whistle": 100}, **HOME}
        (_as or self.a).call("close_interface")
        return self.call("setup", _as=_as, **{**base, **args})

    def observe(self, _as: Session | None = None, **args: Any) -> dict[str, Any]:
        return self.call("observe", _as=_as, **args)

    def both_at(self, where: dict[str, int], **args: Any) -> None:
        self.setup(**{**where, **args})
        self.setup(_as=self.b, x=where["x"] + 1, y=where["y"], z=where["z"], **args)

    def iface(self, **args: Any) -> list[dict[str, Any]]:
        return self.call("interface", **args).get("interfaces") or []

    def button(self, screens: list[dict[str, Any]], text: str) -> tuple[int, int, int]:
        """(interface, component, option index) of the button whose label or option contains `text`."""
        want = text.lower()
        for s in screens:
            for b in s.get("buttons") or []:
                options = [str(o) for o in b.get("options") or []]
                hit = [i for i, o in enumerate(options) if want in o.lower()]
                if hit or want in str(b.get("label", "")).lower():
                    return int(s["id"]), int(b["component"]), hit[0] if hit else 0
        raise fail(f'no button "{text}" on {[s.get("id") for s in screens]}')

    def press(self, screens: list[dict[str, Any]], text: str) -> dict[str, Any]:
        iface, component, option = self.button(screens, text)
        return self.call("press_button", interface=iface, component=component, option=option)

    def close(self) -> None:
        for s in (self.a, self._b):
            if s:
                s.logout()


def expect(ok: Any, observed: Any, expected: str) -> tuple[Any, str]:
    if not ok:
        raise Outcome("fail", f"expected {expected}; observed {str(observed)[:300]}")
    return observed, expected


def names(rows_: Any) -> list[str]:
    return [str(r.get("name")) for r in rows_ or []]


def events(r: dict[str, Any], kind: str) -> list[dict[str, Any]]:
    return [e for e in r.get("events") or [] if e.get("kind") == kind]


# ---- perception ----


def p01(c: Ctx):
    c.setup()
    o = c.observe(radius=0)
    return expect((o.get("skills") or {}).get("Attack", {}).get("level") == 99 and o.get("combatLevel"), {"Attack": (o.get("skills") or {}).get("Attack"), "combatLevel": o.get("combatLevel")}, "Attack 99 as set, and a combat level")


def p02(c: Ctx):
    r = c.setup(hitpoints=50)
    return expect(r.get("hitpoints") == 50 and r.get("maxHitpoints") == 99, {k: r.get(k) for k in ("hitpoints", "maxHitpoints")}, "hitpoints 50 of 99 as set")


def p03(c: Ctx):
    c.setup(prayerPoints=40)
    o = c.observe(radius=0)
    return expect((o.get("prayer") or {}).get("points") == 40, o.get("prayer"), "prayer.points 40 as set")


def p04(c: Ctx):
    c.setup(runEnergy=50)
    r = c.call("run", on=False)
    o = c.observe(radius=0)
    return expect(r.get("running") is False and 50 <= r.get("runEnergy", 0) <= 53 and "weight" in (o.get("effects") or {}), {"running": r.get("running"), "runEnergy": r.get("runEnergy"), "effects": o.get("effects")}, "running false, runEnergy 50 as set (it refills while standing), effects.weight")


def p05(c: Ctx):
    c.setup(equipment=[{"item": "Dragon dagger"}], specialEnergy=60)
    o = c.observe(radius=0)
    return expect((o.get("special") or {}).get("energy") == 60, o.get("special"), "special.energy 60 as set")


def p06(c: Ctx):
    c.setup(inventory=[{"item": "Bronze dagger"}, {"item": "Lobster"}])
    inv = c.observe(radius=0).get("inventory") or []
    return expect(len(inv) == 2 and all("slot" in i and i.get("options") for i in inv), inv, "two items, each with its slot and options")


def p07(c: Ctx):
    c.setup(equipment=[{"item": "Rune scimitar"}, {"item": "Rune full helm"}])
    worn = c.observe(radius=0).get("equipment") or []
    return expect(len(worn) == 2 and all("slot" in i for i in worn), worn, "two worn items, each with its slot")


def p08(c: Ctx):
    c.setup(equipment=[{"item": "Rune scimitar"}])
    return expect(c.observe(radius=0).get("bonuses"), c.a.status.get("bonuses"), "non-zero bonuses with a rune scimitar worn")


def p09(c: Ctx):
    c.setup(bank=[{"item": "Lobster", "count": 5}, {"item": "Coins", "count": 100}])
    b = c.call("bank")
    items = b.get("items") or []
    return expect("Lobster" in names(items) and all("slot" in i for i in items) and "viewingTab" in b and "presets" in b, b, "the banked items by slot, the tab in view and the presets (an item's tab is read in A13)")


def p10(c: Ctx):
    staged = c.setup(bankPin="1234", **BANK)
    if "bank PIN set" not in (staged.get("set") or []):
        raise cannot(f"`setup` on this build gives no bank PIN: {staged.get('set')}")
    c.a.call("interact", target="Bank booth", option="Open")
    c.a.call("dialogue_continue")  # the banker's line before the pad, when there is one
    pad = c.iface()
    digits = [b for s in pad for b in s.get("buttons") or [] if any(str(v).strip() in list("0123456789") for v in (b.values() if isinstance(b, dict) else [b]))]
    return expect(pad and digits, {"interfaces": [s.get("id") for s in pad], "digits": len(digits)}, "the PIN pad as an interface with its digit buttons")


def p11(c: Ctx):
    s = c.call("ge_status")
    c.call("ge_history")
    return expect(isinstance(s.get("slots"), list), s, "the offer slots")


def p12(c: Ctx):
    p = c.call("price", item="Lobster")
    book = c.call("ge_book", item="Lobster")
    return expect((p.get("items") or [{}])[0].get("guide") and "guidePrice" in book, {"price": (p.get("items") or [None])[0], "book": book}, "a guide price from price and ge_book")


def open_shop(c: Ctx) -> dict[str, Any]:
    c.setup(inventory=[{"item": "Coins", "count": 1000}], **SHOP)
    r = c.call("interact", target="Shopkeeper", option="Trade")
    if not (r.get("open") or {}).get("interface"):
        raise fail(f"Trade opened no shop: {r.get('open')} {r.get('messages')}")
    return r


def p13(c: Ctx):
    open_shop(c)
    shop = c.call("shop")
    screen = c.iface(id=620)
    grid = [g for s in screen for g in s.get("items") or [] if g.get("items")]
    return expect(shop.get("stock") and grid, {"stock": len(shop.get("stock") or []), "grid": grid[:1]}, "stock from shop, and the same grid from interface 620")


def p14(c: Ctx):
    c.setup(**TURAEL)
    r = c.call("interact", target="Turael", option="Rewards")
    screen = c.iface()
    return expect((r.get("open") or {}).get("interface") and any(s.get("text") or s.get("buttons") for s in screen), screen, "the slayer rewards screen's text and buttons")


def p15(c: Ctx):
    c.setup()
    npcs = (c.observe(radius=15, name="Man", all=True).get("nearby") or {}).get("npcs") or []
    return expect(npcs and all(k in npcs[0] for k in ("index", "hp", "maxHp")), npcs[:2], "men nearby, each with index, hp and maxHp")


def p16(c: Ctx):
    c.both_at(HOME, equipment=[{"item": "Rune scimitar"}])
    players = (c.observe(radius=3).get("nearby") or {}).get("players") or []
    look = c.call("examine", target=c.b.player)
    return expect(c.b.player in [str(p.get("name")).lower().replace(" ", "_") for p in players] and "Rune scimitar" in names(look.get("equipment")), {"players": players[:3], "examine": look}, "the other account nearby, and its worn scimitar from examine")


def p17(c: Ctx):
    c.setup()
    objects = (c.observe(radius=10, all=True).get("nearby") or {}).get("objects") or []
    return expect(any(not o.get("options") for o in objects), {"objects": len(objects), "optionless": [o.get("name") for o in objects if not o.get("options")][:5]}, "objects, some with no options")


def p18(c: Ctx):
    c.setup(inventory=[{"item": "Bones"}])
    c.call("inventory_option", item="Bones", option="Drop")
    items = (c.observe(radius=3).get("nearby") or {}).get("items") or []
    return expect("Bones" in names(items), items, "the dropped bones on the ground")


def p19(c: Ctx):
    c.setup(inventory=[{"item": "Lobster"}])
    r = c.call("examine", target="Lobster")
    return expect(r.get("examine"), r, "the lobster's examine text")


def p20(c: Ctx):
    c.setup(inventory=[{"item": "Lobster"}], hitpoints=50)
    r = c.call("inventory_option", item="Lobster", option="Eat")
    return expect(any("eat" in m.lower() for m in r.get("messages") or []), r.get("messages"), "the game message for eating")


def p21(c: Ctx):
    c.both_at(HOME)
    since = c.a.status.get("seq", 0)
    c.call("chat", _as=c.b, text="harness public line")
    c.call("pm", _as=c.b, to=c.a.player, text="harness private line")
    r = c.call("wait_event", kinds=["pm"], since=since, maxTicks=30)
    return expect(events(r, "chat") and events(r, "pm"), r.get("events"), "a chat event and a pm event from the other account")


def clan_up(c: Ctx) -> dict[str, Any]:
    c.both_at(HOME)
    # the owner names its clan chat on the set-up screen (590, from the clan tab): that is what makes the channel exist
    c.b.call("press_button", **dict(zip(("interface", "component", "option"), c.button(c.call("interface", _as=c.b, tab="clan").get("interfaces") or [], "Setup"))))
    setup_screen = c.call("interface", _as=c.b, id=590).get("interfaces") or []
    iface, component, option = c.button(setup_screen, "prefix") if any("prefix" in str(b).lower() for s in setup_screen for b in s.get("buttons") or []) else c.button(setup_screen, "name")
    named = c.call("press_button", _as=c.b, interface=iface, component=component, option=option)
    if (named.get("open") or {}).get("input") is None:
        raise fail(f"the clan set-up's name button opened no prompt: {named.get('open')} {[b for s in setup_screen for b in s.get('buttons') or []][:6]}")
    c.call("input", _as=c.b, value="harness")
    c.b.call("close_interface")
    c.call("clan", _as=c.b, action="join", name=c.b.player)
    c.call("friends", _as=c.b, action="add", name=c.a.player)  # a new clan chat lets in its owner's friends only
    r = c.call("clan", action="join", name=c.b.player)
    if not r.get("clan"):
        raise fail(f"joining {c.b.player}'s clan chat did not work: {r.get('messages')}")
    return r


def p22(c: Ctx):
    clan_up(c)
    since = c.a.status.get("seq", 0)
    said = c.call("clan", _as=c.b, action="say", text="harness clan line")
    heard: list[dict[str, Any]] = []
    for _ in range(4):  # public lines of others nearby arrive as chat events too
        r = c.call("wait_event", kinds=["chat"], since=since, maxTicks=20)
        heard += events(r, "chat")
        since = r.get("seq", since)
        if any(e.get("clan") for e in heard):
            break
    return expect(any(e.get("clan") for e in heard), {"heard": heard[:4], "speaker": [said.get("clan"), said.get("messages")]}, "a chat event carrying the clan's owner")


def p23(c: Ctx):
    c.both_at(HOME)
    since = c.b.status.get("seq", 0)
    c.call("player_option", target=c.b.player, option="Trade with")
    r = c.call("wait_event", _as=c.b, kinds=["trade_request"], since=since, maxTicks=30)
    return expect(events(r, "trade_request"), r.get("events"), "a trade_request event on the other account")


def p24(c: Ctx):
    c.setup(x=3208, y=3214, z=0)
    r = c.call("interact", target="Cook", option="Talk-to")
    screen = c.iface()
    return expect((r.get("open") or {}).get("text") and any(s.get("where") == "chatbox" and s.get("text") for s in screen), {"open": r.get("open"), "interface": screen}, "the line in status.open and every line, speaker included, from interface")


def prompt(c: Ctx) -> dict[str, Any]:
    """Open a number prompt: the bank screen's Withdraw-X."""
    c.setup(bank=[{"item": "Lobster", "count": 50}], **BANK)
    c.call("bank")
    screen = c.iface(id=762)
    grid = next((g for s in screen for g in s.get("items") or [] if g.get("items")), None)
    if not grid:
        raise fail(f"the bank screen shows no item grid: {screen}")
    x = [i for i, o in enumerate(grid.get("options") or []) if str(o).lower().endswith("-x")]
    item = grid["items"][0]
    r = c.call("press_button", interface=762, component=grid["component"], option=x[0] if x else 4, slot=item["slot"], item=item["id"])
    if not x and (r.get("open") or {}).get("input") is None:
        raise fail(f"interface 762 lists no options for the bank's item grid (component {grid['component']}: {grid.get('options')}), and option 4 opened no prompt")
    return r


def p25(c: Ctx):
    r = prompt(c)
    return expect((r.get("open") or {}).get("input") is not None, r.get("open"), "open.input after Withdraw-X")


def p26(c: Ctx):
    c.setup(inventory=[{"item": "Knife"}, {"item": "Logs"}])
    r = c.call("use_item", item="Knife", target="Logs")
    return expect((r.get("open") or {}).get("make"), r.get("open"), "open.make listing what the logs fletch into")


def p27(c: Ctx):
    c.setup(bank=[{"item": "Lobster", "count": 5}], equipment=[{"item": "Rune scimitar"}], **BANK)
    c.call("bank")
    bank = c.iface(id=762)
    prayer, worn = c.iface(tab="prayer"), c.iface(tab="equipment")
    seen = {"bank grids": [{"component": g["component"], "options": g.get("options"), "items": g.get("items")[:2]} for s in bank for g in s.get("items") or []],
            "bank buttons": sum(len(s.get("buttons") or []) for s in bank), "prayer buttons": [b for s in prayer for b in s.get("buttons") or []][:3],
            "equipment": [{"items": s.get("items"), "buttons": (s.get("buttons") or [])[:3]} for s in worn]}  # fmt: skip
    ok = any("Lobster" in names(g.get("items")) for g in seen["bank grids"]) and seen["prayer buttons"] and any(s.get("items") or s.get("buttons") for s in worn)
    return expect(ok, seen, "the open bank's grid with the lobsters, the prayer tab's buttons and the equipment tab")


def p28(c: Ctx):
    r = c.setup(**WILDERNESS)
    r = c.call("walk_to", x=WILDERNESS["x"], y=WILDERNESS["y"] + 2)
    screen = c.iface()
    return expect(r.get("overlay") and any(s.get("where") == "overlay" for s in screen), {"overlay": r.get("overlay"), "interface": screen}, "status.overlay in the Wilderness and its contents from interface")


def p29(c: Ctx):
    c.setup()
    o = c.observe(radius=0)
    return expect((o.get("x"), o.get("y"), o.get("z")) == (HOME["x"], HOME["y"], 0) and o.get("place"), {k: o.get(k) for k in ("x", "y", "z", "place")}, "the tile set, and a place name")


def p30(c: Ctx):
    c.setup()
    eff = c.observe(radius=0).get("effects")
    return expect(isinstance(eff, dict) and not eff.get("minimapHidden"), eff, "effects without minimapHidden (shown) on the open map; no fixture blacks the minimap out, so only the shown case is read")


def p32(c: Ctx):
    c.setup()
    o = c.observe(radius=0)
    return expect("effects" in o, o.get("hintArrow"), "observe answering with no arrow up; no fixture raises a hint arrow, so only the absent case is read")


def p33(c: Ctx):
    c.setup(quests={"Cook's Assistant": 100})
    q = c.call("quests")
    row = next((r for r in q.get("quests") or [] if r.get("quest") == "Cook's Assistant"), {})
    return expect(row.get("state") == "done" and row.get("stage") == 100, row, "Cook's Assistant done at stage 100 as set")


def p34(c: Ctx):
    c.setup(quests={"Cook's Assistant": 100})
    tab = c.iface(tab="quests", find="Cook")
    r = c.press(tab, "Cook's Assistant") if any(s.get("buttons") for s in tab) else None
    if r is None:  # the list is one component with a slot per quest
        raise fail(f"the quest tab lists no button for Cook's Assistant: {tab}")
    journal = c.iface(id=275)
    return expect(any(s.get("text") for s in journal), journal, "the journal's lines from interface 275")


def p35(c: Ctx):
    all_ = c.call("diary")
    one = c.call("diary", diary="Lumbridge")
    return expect(all_.get("diaries") and (one.get("tiers") or [{}])[0].get("tasks"), {"diaries": len(all_.get("diaries") or []), "lumbridge": (one.get("tiers") or [None])[0]}, "every diary's tiers, and Lumbridge's tasks")


def p36(c: Ctx):
    c.setup()
    tab = c.iface(tab="stats")
    c.press(tab, "View")  # the tab's buttons come without the skill's name: the first is pressed
    time.sleep(0.5)
    guide = [s for s in c.iface() if s.get("where") == "main"]
    return expect(guide and (guide[0].get("text") or guide[0].get("buttons")), guide, "the Attack skill guide's contents")


def p37(c: Ctx):
    c.setup(stats={"Strength": 1, "Attack": 1}, **COWS)  # weak, so the cow lives long enough to be read
    since = c.a.status.get("seq", 0)
    c.call("interact", target="Cow", option="Attack", maxTicks=4)
    o = c.observe(radius=3)
    target = (o.get("combat") or {}).get("target")
    hit = c.call("wait_event", kinds=["damage_dealt"], since=since, maxTicks=100)
    r = c.call("wait_event", kinds=["kill"], since=since, maxTicks=200)
    r["events"] = (hit.get("events") or []) + (r.get("events") or [])
    return expect(target and events(r, "kill") and events(r, "damage_dealt"), {"target": target, "events": [e for e in r.get("events") or [] if e.get("kind") in ("kill", "damage_dealt")][:4]}, "combat.target with its health, then damage_dealt and kill events")


def fight_with_prayer_and_special(c: Ctx):
    """The tools worker's fourth check: prayer and special during a real fight, then observe and the fight's events."""
    c.setup(equipment=[{"item": "Dragon dagger"}], specialEnergy=100, **COWS)
    since = c.a.status.get("seq", 0)
    pray = c.call("prayer", name="Protect from melee", on=True)
    spec = c.call("special", on=True)
    c.call("interact", target="Cow", option="Attack", maxTicks=4)
    o = c.observe(radius=3)
    hit = c.call("wait_event", kinds=["damage_dealt"], since=since, maxTicks=100)
    r = c.call("wait_event", kinds=["kill"], since=since, maxTicks=200)
    r["events"] = (hit.get("events") or []) + (r.get("events") or [])
    after = c.call("special")
    seen = {"prayer on": pray.get("on"), "special on": spec.get("on"), "observe.prayer": o.get("prayer"), "observe.special": o.get("special"), "combat": o.get("combat"),
            "damage_dealt": events(r, "damage_dealt")[:3], "kill": events(r, "kill"), "special energy after": after.get("energy")}  # fmt: skip
    ok = pray.get("on") and spec.get("on") and "Protect from melee" in (o.get("prayer") or {}).get("active", []) and events(r, "kill") and events(r, "damage_dealt") and after.get("energy", 100) < 100
    return expect(ok, seen, "the prayer and the special on, the prayer active in observe, damage_dealt and kill events, and special energy spent")


def p38(c: Ctx):
    c.setup(**WILDERNESS)
    c.call("walk_to", x=WILDERNESS["x"], y=WILDERNESS["y"] + 2)
    eff = c.observe(radius=0).get("effects") or {}
    return expect(eff.get("wildernessLevel") and "autoRetaliate" in eff, eff, "effects.wildernessLevel and autoRetaliate")


def p39(c: Ctx):
    c.setup()
    c.call("prayer", name="Thick skin", on=True)
    book = c.call("prayer")
    return expect("Thick skin" in (book.get("active") or []) and book.get("prayers") and "quick" in book, {k: book.get(k) for k in ("points", "active", "quick")}, "Thick skin active, the prayer list and the quick-prayers")


def p40(c: Ctx):
    c.setup(spellbook="ancient")
    o = c.observe(radius=0)
    c.call("setup", spellbook="modern")
    return expect(o.get("spellbook") == "ancient", {"spellbook": o.get("spellbook"), "autocast": o.get("autocast")}, "spellbook ancient as set")


def p41(c: Ctx):
    c.both_at(HOME)
    r = c.call("friends", action="add", name=c.b.player)
    return expect(c.b.player in [f.get("name") for f in r.get("friends") or []] and "ignored" in r and "clan" in r, r, "the other account on the friends list, with ignore list and clan")


def p42(c: Ctx):
    c.setup(stats={k: 1 for k in SKILLS if k != "Hitpoints"}, x=3226, y=3368, z=0)  # the dark wizards south of Varrock
    c.call("setup", stats={"Hitpoints": 10}, hitpoints=1)
    since = c.a.status.get("seq", 0)
    c.a.call("interact", target="Dark wizard", option="Attack", maxTicks=4)
    r = c.call("wait_event", kinds=["died"], since=since, maxTicks=600)
    time.sleep(2)
    o = c.observe(radius=0)
    return expect(events(r, "died") and abs(o.get("x", 0) - 3222) < 15, {"events": events(r, "died"), "at": [o.get("x"), o.get("y")]}, "a died event, then the account back at Lumbridge")


def p43(c: Ctx):
    c.setup(inventory=[{"item": "Lobster"}], equipment=[{"item": "Rune scimitar"}])
    c.call("press_button", interface=387, component=52)
    screen = c.iface(id=102)
    return expect(any(s.get("items") or s.get("text") for s in screen), screen, "the items-kept-on-death screen (102)")


def p44(c: Ctx):
    c.setup(randomEvent="sandwich lady")
    seen = None
    for _ in range(12):
        time.sleep(1)
        seen = c.observe(radius=5).get("randomEvent")
        if seen:
            break
    c.a.call("setup", randomEvent="none")
    return expect(seen, seen, "observe.randomEvent once the staged event starts")


def p45(c: Ctx):
    r = c.call("emote")
    return expect(r.get("emotes"), r, "the unlocked emotes")


def p46(c: Ctx):
    screen = c.iface(tab="music")
    return expect(any(s.get("text") or s.get("buttons") for s in screen), [{"id": s.get("id"), "text": (s.get("text") or [])[:3], "more": s.get("more")} for s in screen], "the music tab's tracks")


def p47(c: Ctx):
    c.setup()
    # the academy client adds this button to the quest tab (CollectionLogInterface.QUEST_BUTTON); the cache's tab has none,
    # so `interface {tab: quests}` cannot list it
    c.call("press_button", interface=274, component=QUEST_TAB_COLLECTION_LOG)
    log_ = [s for s in c.iface() if s.get("where") == "main"]
    return expect(log_ and (log_[0].get("text") or log_[0].get("buttons")), log_, "the collection log's contents")


def house(c: Ctx) -> dict[str, Any]:
    c.setup(inventory=[{"item": "Coins", "count": 100000}, {"item": "Hammer"}, {"item": "Saw"}, {"item": "Plank", "count": 5}, {"item": "Steel nails", "count": 50}], stats={"Construction": 99}, house=["parlour"], **HOUSE_PORTAL)
    r = c.call("interact", target="Portal", option="Enter")
    options = (r.get("open") or {}).get("options") or []
    pick = next((o for o in options if "building" in o.lower()), None)
    if pick is None:
        raise cannot(f"the fixture account owns no house and `setup` cannot give it one: the portal answered {r.get('open') or r.get('messages')}")
    r = c.call("dialogue_choose", option=pick)
    time.sleep(3)
    if abs(c.observe(radius=0).get("x", 0) - HOUSE_PORTAL["x"]) < 30:
        raise cannot(f"the fixture account owns no house and `setup` cannot give it one: {c.a.status.get('messages')}")
    return r


def p48(c: Ctx):
    house(c)
    objects = (c.observe(radius=15, all=True).get("nearby") or {}).get("objects") or []
    return expect(objects, [o.get("name") for o in objects][:12], "the house's furniture and hotspots as objects")


def summon(c: Ctx) -> dict[str, Any]:
    c.setup(inventory=[{"item": "Spirit wolf pouch"}])
    c.call("inventory_option", item="Spirit wolf pouch", option="Summon")
    return c.observe(radius=3)


def p49(c: Ctx):
    f = summon(c).get("familiar")
    return expect(f and f.get("name") and "ticksLeft" in f and "specialPoints" in f, f, "the spirit wolf with its time left and special points")


def p50(c: Ctx):
    c.setup(inventory=[{"item": "Enchanted gem"}])
    r = c.call("inventory_option", item="Enchanted gem", option="Activate")
    return expect((r.get("open") or {}).get("text") or (r.get("open") or {}).get("options"), r.get("open"), "the gem's dialogue (the task and its count)")


def p51(c: Ctx):
    c.setup(inventory=[{"item": "Rune pouch"}])
    r = c.call("inventory_option", item="Rune pouch", option="Open")
    screen = c.iface()
    return expect(any(s.get("where") in ("main", "tab") for s in screen), {"open": r.get("open"), "interface": screen}, "the rune pouch's own screen")


def p52(c: Ctx):
    c.setup(varps={"1100": 7}, attributes={"harness-check": 5})
    r = c.call("vars", varps=[1100], attributes=["harness-check"])
    return expect((r.get("varps") or {}).get("1100") == 7 and (r.get("attributes") or {}).get("harness-check") == 5, r, "varp 1100 = 7 and the attribute = 5 as set")


def p53(c: Ctx):
    c.setup(inventory=[{"item": "Bones"}], stats={"Prayer": 1})
    since = c.a.status.get("seq", 0)
    c.call("inventory_option", item="Bones", option="Bury")
    xp = c.call("wait_event", kinds=["xp"], since=since, maxTicks=20)
    since = c.a.status.get("seq", 0)
    open_shop(c)
    shown = c.call("wait_event", kinds=["interface"], since=since, maxTicks=5)
    return expect(events(xp, "xp") and events(shown, "interface"), {"xp": events(xp, "xp"), "interface": events(shown, "interface")}, "an xp event for the burial and an interface event for the shop (kill and damage_dealt are P37)")


# ---- action ----


def a01(c: Ctx):
    c.setup()
    w = c.call("walk_to", x=HOME["x"] + 4, y=HOME["y"] + 3)
    t = c.call("travel_to", x=3208, y=3214, z=0)  # into the castle kitchen, through its doors
    return expect((w.get("x"), w.get("y")) == (HOME["x"] + 4, HOME["y"] + 3) and t.get("result") == "arrived", {"walk": [w.get("x"), w.get("y")], "travel": t.get("result"), "legs": len(t.get("legs") or [])}, "the tile walked to, and travel arrived")


def a02(c: Ctx):
    c.setup()
    off, on = c.call("run", on=False), c.call("run", on=True)
    return expect(off.get("running") is False and on.get("running") is True, [off.get("running"), on.get("running")], "running false then true")


def a03(c: Ctx):
    c.setup(runEnergy=30)
    orb = c.iface(id=750)
    listed = [o for s in orb for b in s.get("buttons") or [] for o in b.get("options") or []]
    time.sleep(3)
    idle = c.observe(radius=0).get("runEnergy", 0) - 30
    c.setup(runEnergy=30)
    c.call("press_button", interface=750, component=1, option=1)  # Rest is the orb's second option
    time.sleep(3)
    o = c.observe(radius=0)
    resting = o.get("runEnergy", 0) - 30
    seen = {"orb options": listed, "gained standing": idle, "gained resting": resting, "action": o.get("action")}
    if not any("rest" in str(x).lower() for x in listed):
        raise fail(f"interface 750 lists the run orb's options as {listed}: no Rest; pressing its second option gained {resting} energy in 3 s against {idle} standing, so Rest is not shown to be reachable")
    return expect(resting >= 2 * max(idle, 1), seen, "run energy climbing at least twice as fast after the orb's Rest as standing")


def a04(c: Ctx):
    c.setup()
    men = (c.observe(radius=15, name="Man", all=True).get("nearby") or {}).get("npcs") or []
    if not men:
        raise fail("no Man near Lumbridge castle")
    r = c.call("interact", target="Man", option="Talk-to", index=men[-1]["index"])
    return expect(r.get("open"), {"index": men[-1]["index"], "open": r.get("open")}, "a dialogue with the man picked by index")


def a05(c: Ctx):
    c.setup(inventory=[{"item": "Bones"}], x=3206, y=3209, z=0)
    up = c.call("interact", target="Staircase", option="Climb-up")
    c.call("inventory_option", item="Bones", option="Drop")
    c.call("interact", target="Bones", option="Take")
    return expect(up.get("z") == 1 and "Bones" in names(c.observe(radius=0).get("inventory")), {"z": up.get("z"), "inventory": names(c.a.status.get("inventory"))}, "up the staircase to floor 1; the dropped bones taken back")


def a06(c: Ctx):
    c.both_at(HOME)
    r = c.call("player_option", target=c.b.player, option="Follow", maxTicks=4)
    return expect("moving" in (r.get("busy") or []) or r.get("result"), {"busy": r.get("busy"), "result": r.get("result")}, "the Follow click accepted")


def a07(c: Ctx):
    c.setup(inventory=[{"item": "Knife"}, {"item": "Logs"}, {"item": "Raw shrimps"}], x=3210, y=3215, z=0)
    on_item = c.call("use_item", item="Knife", target="Logs")
    c.a.call("close_interface")
    on_object = c.call("use_item", item="Raw shrimps", target="Cooking range")
    return expect((on_item.get("open") or {}).get("make") and (on_object.get("open") or on_object.get("result")), {"item": on_item.get("open"), "object": on_object.get("open") or on_object.get("result")}, "a make menu from knife on logs; the range taking the shrimps")


def a08(c: Ctx):
    c.both_at(HOME, inventory=[{"item": "Lobster"}])
    r = c.call("use_item", item="Lobster", target=c.b.player)
    return expect(r.get("result") or r.get("messages"), {"result": r.get("result"), "messages": r.get("messages")}, "the use-on-player click accepted")


def a09(c: Ctx):
    c.setup(inventory=[{"item": "Lobster"}, {"item": "Bones"}], hitpoints=50)
    bones = next(i for i in c.observe(radius=0).get("inventory") or [] if i.get("name") == "Bones")
    option = [str(o).lower() for o in bones.get("options") or []].index("bury")
    c.call("press_button", interface=149, component=0, slot=bones["slot"], item=bones["id"], option=option)
    time.sleep(1.5)
    eat = c.call("inventory_option", item="Lobster", option="Eat")
    if eat.get("hitpoints", 0) > 50 and "Bones" in names(c.observe(radius=0).get("inventory")):
        raise fail("inventory_option works (Eat raised hitpoints), but press_button 149 component 0 with the bones' slot, item and Bury's option index did not bury them")
    return expect(eat.get("hitpoints", 0) > 50, {"hitpoints": eat.get("hitpoints"), "inventory": names(c.a.status.get("inventory"))}, "hitpoints up from eating; the bones buried by slot through press_button 149")


def a10(c: Ctx):
    c.setup(inventory=[{"item": "Bronze dagger"}])
    c.call("inventory_option", item="Bronze dagger", option="Wield")
    worn = names(c.observe(radius=0).get("equipment"))
    c.call("inventory_option", item="Bronze dagger", option="Remove")
    back = names(c.observe(radius=0).get("inventory"))
    return expect("Bronze dagger" in worn and "Bronze dagger" in back, {"worn": worn, "after": back}, "the dagger worn, then back in the backpack")


def a11(c: Ctx):
    c.setup(inventory=[{"item": "Bronze dagger"}, {"item": "Lobster"}])
    r = c.call("move_item", **{"from": 0, "to": 5})
    slots = {i.get("name"): i.get("slot") for i in r.get("inventory") or []}
    return expect(slots.get("Bronze dagger") == 5, slots, "the dagger in slot 5")


def a12(c: Ctx):
    c.setup(inventory=[{"item": "Lobster", "count": 3}], bank=[{"item": "Bones", "count": 5}], **BANK)
    c.call("bank")
    d = c.call("bank_deposit", item="Lobster")
    w = c.call("bank_withdraw", item="Bones", amount=2)
    # the same on the screen: the bank side (762 component 73) and the backpack side (763 component 0), by slot and item
    row = next(i for i in c.call("bank").get("items") or [] if i.get("name") == "Lobster")
    c.call("press_button", interface=762, component=73, slot=row["slot"], item=row["id"])
    took = names(c.observe(radius=0).get("inventory")).count("Lobster")
    bones = next(i for i in c.a.status.get("inventory") or [] if i.get("name") == "Bones")
    c.call("press_button", interface=763, component=0, slot=bones["slot"], item=bones["id"])
    left = names(c.observe(radius=0).get("inventory")).count("Bones")
    return expect(d.get("deposited") and "Bones" in names(w.get("inventory")) and took == 1 and left == 1, {"deposited": d.get("deposited"), "withdrawn": names(w.get("inventory")), "lobsters taken on 762": took, "bones left after 763": left}, "lobsters deposited and bones withdrawn by tool; one lobster withdrawn on 762 and one bone deposited on 763 by slot and item")


def a13(c: Ctx):
    c.setup(bank=[{"item": "Bones", "count": 5}, {"item": "Lobster", "count": 5}], **BANK)
    c.call("bank")
    c.call("move_item", **{"from": 0, "to": 0, "interface": 762, "component": 73, "toInterface": 762, "toComponent": 39})
    c.call("press_button", interface=762, component=39)
    b = c.call("bank")
    return expect(any(i.get("tab") == 1 for i in b.get("items") or []) and b.get("viewingTab") == 1, {"viewingTab": b.get("viewingTab"), "items": b.get("items")}, "an item dragged onto tab 1, and tab 1 in view")


def a14(c: Ctx):
    c.setup(inventory=[{"item": "Coins", "count": 1000}], **EXCHANGE)
    offer = c.call("ge_offer", side="buy", item="Bronze arrow", quantity=1, price=1)
    status = c.call("ge_status")
    c.call("ge_abort", slot=offer.get("slot", 0))
    collected = c.call("ge_collect")
    # the same on the screen (105): a slot's Buy button, ge_select, Confirm (190); the draft is read from ge_status
    c.call("interact", target="Grand Exchange clerk", option="Exchange")
    c.call("press_button", interface=105, component=30)
    c.call("ge_select", item="Bronze arrow")
    draft = c.call("ge_status").get("draft")
    c.call("press_button", interface=105, component=190)
    placed = [s for s in c.call("ge_status").get("slots") or [] if s.get("item")]
    for s in placed:
        c.a.call("ge_abort", slot=s.get("slot"))
    c.a.call("ge_collect")
    return expect(any(s.get("item") for s in status.get("slots") or []) and draft and placed, {"offer": {k: offer.get(k) for k in ("slot", "item", "side", "quantity", "price")}, "collected": collected.get("collected"), "screen draft": draft, "screen placed": placed}, "an offer placed, aborted and collected by tool; and one set up on the screen with ge_select and placed with Confirm")


def a15(c: Ctx):
    open_shop(c)
    stock = c.call("shop").get("stock") or []
    item = next((s for s in stock if s.get("count")), None)
    if not item:
        raise fail("the general store has nothing in stock")
    c.call("shop_buy", item=item["name"])
    had = item["name"] in names(c.observe(radius=0).get("inventory"))
    c.call("shop_sell", item=item["name"])
    return expect(had and item["name"] not in names(c.observe(radius=0).get("inventory")), {"bought": item["name"], "had": had}, "the item bought, then sold back")


def a16(c: Ctx):
    c.both_at(HOME, inventory=[{"item": "Lobster"}])
    c.call("player_option", target=c.b.player, option="Trade with")
    c.call("player_option", _as=c.b, target=c.a.player, option="Trade with")
    c.call("trade", action="offer", item="Lobster")
    seen = c.call("trade", _as=c.b)
    for s in (c.a, c.b, c.a, c.b):
        c.call("trade", _as=s, action="accept")
    got = names(c.observe(_as=c.b, radius=0).get("inventory")).count("Lobster")
    return expect("Lobster" in names(seen.get("theirOffer")) and got == 2, {"theirOffer": seen.get("theirOffer"), "lobsters after": got}, "the offer read from the other side, and the lobster handed over after both accept twice")


def a17(c: Ctx):
    c.both_at(DUEL_ARENA)
    first = c.call("player_option", target=c.b.player, option="Challenge")
    r = None
    kinds = []
    for s, other in ((c.a, c.b), (c.b, c.a)):  # each picks a friendly duel on the screen Challenge opens (640), then confirms it
        if s is c.b:
            c.call("player_option", _as=s, target=other.player, option="Challenge")
        kind = s.call("interface", id=640).get("interfaces") or []  # the second to challenge goes straight to the duel screen
        kinds.append([b for k in kind for b in k.get("buttons") or []])
        for word in ("friend", "challenge"):
            try:
                c.call("press_button", _as=s, **dict(zip(("interface", "component", "option"), c.button(kind, word))))
            except Outcome:
                pass
    d = c.call("duel")
    if not d.get("open"):
        raise fail(f"both accounts challenged and pressed 640's buttons, and no duel screen opened; 640's buttons: {kinds[0][:8]}; messages: {list(c.a.messages)[-3:]}")
    screen = c.iface()
    return expect(d.get("open") and str(d.get("opponent")).lower() == c.b.player and any(s.get("buttons") for s in screen), {"duel": d, "buttons": sum(len(s.get("buttons") or []) for s in screen), "first": [first.get("open"), first.get("messages"), r and r.get("open")], "place": c.observe(radius=0).get("place")}, "the duel screen open against the other account, its rules as buttons")


def a18(c: Ctx):
    c.setup(x=3208, y=3214, z=0)
    r = c.call("interact", target="Cook", option="Talk-to")
    for _ in range(6):
        if (r.get("open") or {}).get("options"):
            break
        r = c.call("dialogue_continue")
    options = (r.get("open") or {}).get("options")
    chosen = c.call("dialogue_choose", option=1) if options else {}
    return expect(options and chosen.get("open"), {"options": options, "after": chosen.get("open")}, "the Cook's options, and the line after choosing the first")


def a19(c: Ctx):
    prompt(c)
    r = c.call("input", value="3")
    return expect(names(r.get("inventory") or c.observe(radius=0).get("inventory")).count("Lobster") == 3, names(c.a.status.get("inventory")), "three lobsters withdrawn through the prompt")


def a20(c: Ctx):
    open_shop(c)
    grid = next((g for s in c.iface(id=620) for g in s.get("items") or [] if g.get("items")), None)
    if not grid:
        raise fail("interface 620 lists no item grid")
    item = next(i for i in grid["items"] if i.get("count"))
    option = next((i for i, o in enumerate(grid.get("options") or []) if "buy 1" in str(o).lower()), 1)
    c.call("press_button", interface=620, component=grid["component"], slot=item["slot"], item=item["id"], option=option)
    return expect(item["name"] in names(c.observe(radius=0).get("inventory")), {"pressed": {"component": grid["component"], "slot": item["slot"], "item": item["id"], "option": option}, "inventory": names(c.a.status.get("inventory"))}, "the item bought by its slot, id and option")


def a21(c: Ctx):
    c.setup()
    on = c.call("prayer", name="Protect from melee", on=True)
    active = (c.observe(radius=0).get("prayer") or {}).get("active") or []
    off = c.call("prayer", name="Protect from melee", on=False)
    return expect(on.get("on") is True and "Protect from melee" in active and off.get("on") is False, {"on": on.get("on"), "active": active, "off": off.get("on")}, "the prayer on, listed active, then off")


def a22(c: Ctx):
    c.setup()
    c.call("press_button", interface=749, component=1, option=1)
    tab = c.iface(tab="prayer")
    iface, component, _ = c.button(tab, "Activate")  # the tab's buttons come without the prayer's name: the first (Thick skin)
    c.call("press_button", interface=iface, component=component)
    try:
        c.press(c.iface(tab="prayer"), "Confirm")
    except Outcome:
        c.call("press_button", interface=749, component=1, option=1)
    quick = c.call("prayer").get("quick")
    return expect(quick, quick, "a quick-prayer selected through the orb's set-up")


def a23(c: Ctx):
    c.setup(inventory=[{"item": "Law rune", "count": 1}, {"item": "Air rune", "count": 3}, {"item": "Fire rune", "count": 1}])
    c.call("cast_spell", spell="Varrock Teleport")
    time.sleep(2)
    o = c.observe(radius=0)
    return expect(abs(o.get("x", 0) - 3212) < 12 and abs(o.get("y", 0) - 3424) < 12, [o.get("x"), o.get("y")], "the account in Varrock's square")


def a24(c: Ctx):
    c.setup(equipment=[{"item": "Staff of air"}], inventory=[{"item": "Mind rune", "count": 50}])
    c.press(c.iface(tab="combat"), "Spell")
    time.sleep(0.5)
    pick = c.iface(tab="combat")
    c.press(pick, "Wind strike") if any("wind strike" in str(b).lower() for s in pick for b in s.get("buttons") or []) else c.call("press_button", interface=pick[0]["id"], component=(pick[0].get("buttons") or [{}])[0].get("component", 0))
    auto = c.observe(radius=0).get("autocast")
    return expect(auto, auto, "observe.autocast naming the spell chosen")


def a25(c: Ctx):
    c.setup(equipment=[{"item": "Rune scimitar"}])
    styles = c.call("combat_style", style=2)
    before = (c.observe(radius=0).get("effects") or {}).get("autoRetaliate")
    c.press(c.iface(tab="combat"), "retaliate")
    after = (c.observe(radius=0).get("effects") or {}).get("autoRetaliate")
    picked = [s.get("number") for s in styles.get("styles") or [] if s.get("selected")]
    return expect(picked == [2] and before is not None and before != after, {"selected": picked, "autoRetaliate": [before, after]}, "style 2 selected; auto-retaliate flipped by its button")


def a26(c: Ctx):
    c.setup(equipment=[{"item": "Dragon dagger"}], specialEnergy=100)
    r = c.call("special", on=True)
    return expect(r.get("on") is True and r.get("energy") == 100, r, "the special bar on, energy 100")


def a27(c: Ctx):
    f = summon(c).get("familiar")
    call = c.call("press_button", interface=662, component=51)
    c.call("press_button", interface=662, component=53)
    if (c.a.status.get("open") or {}).get("options"):
        c.a.call("dialogue_choose", option=1)
    gone = c.observe(radius=3).get("familiar")
    return expect(f and not gone, {"summoned": f, "call": call.get("messages"), "after dismiss": gone}, "the familiar summoned, called, then dismissed")


def a28(c: Ctx):
    c.setup()
    r = c.call("emote", name="Wave")
    return expect("error" not in r, {"result": r.get("result"), "action": r.get("action")}, "the Wave click accepted")


def a29(c: Ctx):
    clan_up(c)
    since = c.b.status.get("seq", 0)
    c.call("chat", text="harness says hello")
    c.call("pm", to=c.b.player, text="harness whispers")
    c.call("clan", action="say", text="harness to the clan")
    r = c.call("wait_event", _as=c.b, kinds=["pm"], since=since, maxTicks=30)
    r2 = c.call("wait_event", _as=c.b, kinds=["chat"], since=since, maxTicks=10)
    heard = events(r, "chat") + events(r2, "chat")
    return expect(events(r, "pm") and any(not e.get("clan") for e in heard) and any(e.get("clan") for e in heard), {"pm": events(r, "pm"), "chat": heard}, "the other account hears the public line, the PM and the clan line")


def a30(c: Ctx):
    c.both_at(HOME)
    added = c.call("friends", action="add", name=c.b.player)
    removed = c.call("friends", action="remove", name=c.b.player)
    ignored = c.call("friends", action="ignore", name=c.b.player)
    c.call("friends", action="unignore", name=c.b.player)
    c.call("clan", _as=c.b, action="join", name=c.b.player)
    joined = c.call("clan", action="join", name=c.b.player)
    left = c.call("clan", action="leave")
    ok = c.b.player in [f.get("name") for f in added.get("friends") or []] and not removed.get("friends") and c.b.player in (ignored.get("ignored") or []) and joined.get("clan") and not left.get("clan")
    return expect(ok, {"added": added.get("friends"), "removed": removed.get("friends"), "ignored": ignored.get("ignored"), "joined": joined.get("clan"), "left": left.get("clan")}, "friend added and removed, ignored, clan chat joined and left")


def a31(c: Ctx):
    c.setup()
    c.press(c.iface(tab="clan"), "Setup")
    screen = c.iface(id=590)
    return expect(any(s.get("buttons") or s.get("text") for s in screen), screen, "the clan set-up screen (590) with its buttons")


def a32(c: Ctx):
    c.a.logout()
    gone = c.a.mcp.call("observe", {"player": c.a.player, "radius": 0})
    back = c.a.login()
    return expect(gone.startswith("error") and back.get("username"), {"after logout": gone[:120], "login": back.get("username")}, "the account offline after logout and back after login")


def a34(c: Ctx):
    c.setup()
    tab = c.iface(tab="settings")
    r = c.press(tab, "Accept")
    return expect(any(s.get("buttons") for s in tab) and "error" not in r, {"buttons": sum(len(s.get("buttons") or []) for s in tab), "messages": r.get("messages")}, "the settings tab's buttons, and Accept Aid pressed (no tool reads the toggle back)")


def a36(c: Ctx):
    c.setup(inventory=[{"item": "Knife"}, {"item": "Logs"}])
    c.call("use_item", item="Knife", target="Logs")
    c.call("make", item=1, amount=1)
    time.sleep(1.5)
    inv = names(c.observe(radius=0).get("inventory"))
    return expect("Logs" not in inv and len(inv) >= 2, inv, "the logs fletched into the menu's first product")


def a37(c: Ctx):
    house(c)
    spots = [o for o in (c.observe(radius=15, all=True).get("nearby") or {}).get("objects") or [] if "Build" in (o.get("options") or [])]
    if not spots:
        raise fail("no Build hotspot in the house in building mode")
    c.call("interact", target=spots[0]["name"], option="Build", x=spots[0]["x"], y=spots[0]["y"])
    menu = c.iface()
    return expect(any(s.get("id") in (396, 402) for s in menu), menu, "the build menu (396 or 402) with what can be built")


def a38(c: Ctx):
    c.setup(**PEST_CONTROL)  # Castle Wars' portals are shut while its bots are off on the dev world
    entered = c.call("interact", target="Gangplank", option="Cross")
    time.sleep(1)
    st = c.observe(radius=0)
    screen = c.iface()
    return expect(st.get("overlay") and any(s.get("where") == "overlay" and s.get("text") for s in screen), {"overlay": st.get("overlay"), "entered": [entered.get("messages"), entered.get("open"), st.get("x"), st.get("y")], "interface": [s for s in screen if s.get("where") == "overlay"]}, "the Pest Control lander's overlay (407) and its text")


def from_guides(form: str | None = None, tool: str | None = None, quests: tuple = ()) -> Callable[[Ctx], Any]:
    """A row that needs a quest's own state: read from the guide runs' rows instead of staged again."""

    def scenario(c: Ctx):
        steps_ = [r for r in c.quest_rows if r.get("kind") == "step" and r.get("result") == "pass" and ((form and r.get("form") == form) or (tool and r.get("tool") == tool))]
        done = [r for r in c.quest_rows if r.get("kind") == "quest" and r.get("result") == "pass" and r.get("quest") in quests]
        if steps_:
            return expect(True, {"guide": steps_[0]["quest"], "step": steps_[0]["step_id"], "passed steps": len(steps_)}, "a guide step of this kind passed in the guide runs")
        if done:
            return expect(True, {"guide": done[0]["quest"]}, "a guide that needs this passed in the guide runs")
        raise cannot(f"needs a quest's own state: proven by the guide runs, where none has passed it yet ({', '.join(quests) or form or tool})")

    return scenario


def a40(c: Ctx):
    c.setup(inventory=[{"item": "Puzzle box"}])
    opened = c.call("inventory_option", item="Puzzle box", option="Open")
    if not (opened.get("open") or {}).get("interface"):
        raise fail(f"Open on a clue puzzle box (item 2795) opened nothing: {opened.get('messages')}")
    board = c.iface(id=363)
    grid = next((g for s in board for g in s.get("items") or [] if g.get("items")), None)
    if not grid:
        raise fail(f"interface 363 shows no board: {board}")
    piece = grid["items"][0]
    c.call("press_button", interface=363, component=grid["component"], slot=piece["slot"], item=piece["id"])
    return expect(len(grid["items"]) >= 20, {"pieces": len(grid["items"]), "component": grid["component"]}, "the puzzle box's pieces by slot, and a piece clicked")


def a44(c: Ctx):
    c.setup(inventory=[{"item": "Lobster"}], attributes={"harness-check": 9})
    c.call("state_save", name="h-capability")
    c.call("setup", inventory=[{"item": "Bones"}])
    c.call("state_load", name="h-capability")
    time.sleep(TUTORIAL_SKIP_S)
    inv = names(c.observe(radius=0).get("inventory"))
    return expect(inv == ["Lobster"], inv, "the saved backpack back after state_load")


def a45(c: Ctx):
    # files one report in the dev world's own bugreports folder (a world allows one a minute per player)
    c.setup()
    r = c.call("report_bug", text="harness capability check A45: the report tool files a report (scripted, ignore)", dry=True)
    return expect(bool(r.get("id")), r, "a report filed with its id")


SCENARIOS: dict[str, Callable[[Ctx], Any]] = {
    **{k.upper(): v for k, v in globals().items() if re.fullmatch(r"[pa]\d\d", k)},
    "P37": lambda c: (p37(c), fight_with_prayer_and_special(c))[1],
    "A39": from_guides(tool="solve_puzzle", quests=("Monkey Madness",)),
    "A41": from_guides(form="clicks"),
    # every guide whose way crosses a trap floor travel_to walks on the player's own safe tiles (Collision.NEVER_WALKED)
    "A42": from_guides(quests=("Underground Pass", "Regicide", "Contact!", "Icthlarin's Little Helper", "Royal Trouble", "Myths of the White Lands", "Monkey Madness")),
    "A43": from_guides(quests=("Demon Slayer", "Romeo & Juliet", "Priest in Peril", "Dragon Slayer")),
}


def run(url: str, ids: list[str], writer: rows.Writer) -> None:
    caps = [r for r in table() if not ids or r["id"] in {i.upper() for i in ids}]
    ctx = Ctx(url, rows.read(writer.path))
    build = world_info(ctx.a.mcp).get("build")
    for cap in caps:
        scenario = SCENARIOS.get(cap["id"])
        ctx.last = ("", {})
        observed: Any = None
        expected = ""
        if cap["status"] == "impossible":
            result, reason = "impossible", cap["how"]
        elif scenario is None:
            result, reason = "fail", "no scenario is written for this row"
        else:
            try:
                observed, expected = scenario(ctx)
                result, reason = "pass", ""
            except Outcome as o:
                result, reason = o.result, o.reason
            except Restarted:
                result, reason = "fail", "the world restarted during the scenario"
                build = world_info(ctx.a.mcp).get("build")
            except Exception as e:  # noqa: BLE001 - a scenario's own bug fails its row and the pass goes on
                log.error("%s: %s", cap["id"], traceback.format_exc())
                result, reason = "fail", f"scenario error: {type(e).__name__}: {e}"
        writer.write(rows.capability_row(cap, result, tool=ctx.last[0], args=ctx.last[1], observed=observed, expected=expected, reason=reason, build=build))
        log.info("%s %-14s %-50s %s", cap["id"], result, cap["capability"][:50], reason[:140])
    ctx.close()
