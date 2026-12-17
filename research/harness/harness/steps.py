"""From a quest_helper step to tool calls, and the judge. Pure: nothing here talks to a world.

The forms are wiki/GUIDES.md's "Action" table and the paragraph under it; the loop is handoff/sdk-audit.md's
"Proposed harness".
"""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from typing import Any

NEARBY_TILES = 10  # research/agents/agent/episode.py: a target this close is clicked, farther is travelled to
REPEATS = 6  # attempts at a step that does not change
REPEATS_EXPECTED = 15  # ... while its `expect` says the step is not finished yet (kill until a drop, mine four ores)
STEP_SECONDS = 420  # one step's budget, all attempts together
Call = tuple  # (tool, arguments); the tool "click" is one clicks[] entry, resolved against the world by the runner
BOOK_NEXT = {26: 63, 27: 3, 49: 53}  # the book screens and their next-page button (BookInterface.kt)
BOOK_PAGES = 20  # page turns on one reading (a loop guard)
TELEPORT_TICKS = 20  # a teleport spell's wait for its cast to land (Home Teleport's is 18 ticks)


@dataclass
class Plan:
    form: str  # the action form, "judgement" or "none"
    calls: list[Call] = field(default_factory=list)
    target: dict[str, Any] | None = None  # where to be before acting
    exact: bool = False  # stand on the tile itself
    at_bank: bool = False  # act at the nearest bank instead
    dialogue: list[str] = field(default_factory=list)
    fight: dict[str, Any] | None = None
    reason: str = ""  # why a judgement or none step is not attempted
    leg: int = 0  # the route leg this acts on, 0 for the step itself


def _tile(target: dict[str, Any] | None) -> dict[str, Any]:
    return {"x": target["x"], "y": target["y"]} if target and target.get("x") is not None else {}


def _name(target: dict[str, Any] | None) -> str | None:
    return str(target["name"]) if target and target.get("name") else None


def _action_calls(action: dict[str, Any], target: dict[str, Any] | None, items: list[Any]) -> tuple[str, list[Call]]:
    """One action form as its call (GUIDES.md's table), or ("none", []) when the form has nothing to click on."""
    name = _name(target)
    if action.get("bank") == "withdraw":
        calls = []
        for row in items:
            row = row if isinstance(row, dict) else {"item": row}
            short = int(row.get("need") or row.get("count") or 1) - int(row.get("have") or 0)
            if short > 0:
                calls.append(("bank_withdraw", {"item": str(row["item"]), "amount": short}))
        return "bank", calls
    if action.get("bank") == "deposit":  # the runner takes off what is worn, then banks all but the step's items
        keep = [re.sub(r"^Food \((.+?) or better\)$", r"\1", str(row.get("item") if isinstance(row, dict) else row)) for row in items]
        return "bank", [("deposit", {"keep": keep})]
    if action.get("travel"):
        return "travel", []
    if action.get("wait"):  # a number: that many ticks (a sneak timed to the guards), else until something happens
        ticks = action["wait"] if type(action["wait"]) is int else 50
        return "wait", [("wait_event", {"kinds": ["message", "dialogue"], "maxTicks": ticks})]
    if action.get("spell"):
        cast = ("cast_spell", {"spell": action["spell"], **({"target": name} if name else {})})
        if "teleport" in str(action["spell"]).lower():  # its cast runs on after the call (Home Teleport: 18 ticks); a recast restarts it
            return "spell", [cast, ("wait_event", {"kinds": ["died"], "maxTicks": TELEPORT_TICKS})]
        return "spell", [cast]
    if action.get("emote"):
        return "emote", [("emote", {"name": action["emote"]})]
    if action.get("familiar_special"):  # the summoned familiar's special move, on the target when there is one
        return "familiar-special", [("familiar_special", {"target": name} if name else {})]
    if action.get("special"):  # the weapon's special attack switched on for the next hit
        return "special", [("special", {"on": True})]
    use, option, item, on = action.get("use"), action.get("option"), action.get("item"), action.get("on")
    if use and on:
        return "use-on", [("use_item", {"item": use, "target": on})]
    if use and item:  # written both ways round in older guides: one backpack item on another
        return "use-on", [("use_item", {"item": use, "target": item})]
    if option and item:
        return "inventory-option", [("inventory_option", {"item": item, "option": option})]
    if use and name:
        return "use", [("use_item", {"item": use, "target": name, **_tile(target)})]
    if use and option:  # no target: the option on that backpack item
        return "inventory-option", [("inventory_option", {"item": use, "option": option})]
    if option and name:
        return "option", [("interact", {"target": name, "option": option, **_tile(target)})]
    return "none", []


def plan(step: dict[str, Any]) -> Plan:
    """What to do for quest_helper's current step: its route's next leg when there is one, else the step itself."""
    if step.get("judgement"):
        return Plan("judgement", reason=str(step["judgement"]))
    leg = step.get("next") or None
    src = leg or step
    target = src.get("target") or None
    talk = [d for d in (src.get("dialogue") or []) + ((step.get("dialogue") or []) if leg else []) if isinstance(d, str)]
    p = Plan("none", target=target, dialogue=talk, leg=int(leg.get("leg") or 0) if leg else 0)
    action = src.get("action") or {}
    if action:
        p.form, p.calls = _action_calls(action, target, step.get("items") or [])
        p.at_bank = p.form == "bank"
        # an option on a carried item with a place given (dig here, play this there) is done standing on that tile
        p.exact = p.form == "travel" or (p.form == "inventory-option" and bool(_tile(target))) or bool(target and target.get("exact"))
    if leg:
        if p.form == "none" and target and target.get("x") is not None:
            p.form, p.exact = "walk", True  # a leg with no action is walked, onto the tile it names
        elif p.form == "none":  # a leg that only says something (a hint): act on the step, travel_to finds its way
            return plan({k: v for k, v in step.items() if k != "next"})
        return p
    fight = step.get("fight")
    if isinstance(fight, dict) and fight.get("player"):  # another player: the one the hint arrow is on, attacked once in sight
        p.fight = fight
        if p.form == "none":
            p.form, p.calls = "fight", [("hunt", {})]
    elif isinstance(fight, dict):
        p.fight = fight
        if p.form == "none":
            p.form = "fight"
            p.calls = [("interact", {"target": str(fight.get("npc")), "option": "Attack", **_tile(fight)})]
            p.target = p.target or ({"x": fight["x"], "y": fight["y"], "z": fight.get("z", 0)} if fight.get("x") is not None else None)
    elif p.form == "option" and str(action.get("option")).lower() == "attack":
        p.fight = {"npc": _name(target)}  # an Attack with no fight block is still a fight: stay in it, then loot
    for key in ("clicks", "repairs"):  # the server's answer for this player, or a fixed sequence written in the guide
        for entry in step.get(key) or []:
            p.calls.append(("click", entry))
            p.form = key if p.form == "none" else p.form
    for key in ("light_next", "answer"):  # one click the server names: the next pillar, the next object on a trail
        if isinstance(step.get(key), dict):
            p.calls = ([] if key == "answer" else p.calls) + [("click", step[key])]
            p.form = "light" if key == "light_next" else "answer"
    p.dialogue += [str(c[1]["say"]) for c in p.calls if c[0] == "click" and isinstance(c[1], dict) and c[1].get("say")]
    if p.form == "none" and step.get("puzzle"):
        p.form = "puzzle"
        p.calls = [("solve_puzzle", {})]
    if p.form == "none" and target and target.get("x") is not None:
        p.form = "walk"  # a place with no action: go there, and the step changing is the proof
    if p.form == "none":
        p.reason = "no executable action: the step has no target, action, clicks, puzzle or fight"
    return p


def click_call(entry: dict[str, Any], name_at: Any = None, item_name: Any = None) -> Call | None:
    """One clicks[] / repairs[] entry as a call. `name_at(x, y, id)` names the object on a tile when the entry gives
    an id or only a tile; None when the entry is in no shape a script can press."""
    if entry.get("interface") is not None and entry.get("component") is not None:
        args = {"interface": int(entry["interface"]), "component": int(entry["component"])}
        for k in ("option", "slot", "item"):
            if entry.get(k) is not None:
                args[k] = entry[k]
        return ("press_button", args)
    tile = entry.get("tile") if isinstance(entry.get("tile"), dict) else entry
    obj = next((entry[k] for k in ("object", "npc", "loc") if entry.get(k) is not None), None)
    name = obj if isinstance(obj, str) else None
    if name is None and name_at is not None and (tile.get("x") is not None or isinstance(obj, int)):
        name = name_at(tile.get("x"), tile.get("y"), obj if isinstance(obj, int) else None)
    if name is None and isinstance(entry.get("item"), str) and entry.get("option") not in (None, "Use"):  # an option of a carried item
        return ("inventory_option", {"item": entry["item"], "option": entry["option"]})
    if name is None:
        return None
    where = {"x": tile["x"], "y": tile["y"]} if tile.get("x") is not None else {}
    use = entry.get("use") or (entry.get("item") if entry.get("option") == "Use" else None)  # an item Used on the thing
    if use:
        if isinstance(use, int) and item_name is not None:  # the server names a carried item by its id
            use = item_name(use) or use
        # with a tile, the plain name: the shown form of a varbit object (a feeder) has another id than the click's
        return ("use_item", {"item": str(use), "target": re.sub(r" \(\d+\)$", "", name) if where else name, **where})
    option = entry.get("option") or (str(entry["action"]).capitalize() if isinstance(entry.get("action"), str) else None)
    return ("interact", {"target": name, "option": option, **where}) if option else None


SHOP = 620  # the shop screen
GAMES = {"fremisles-jester", "balloon-flight", "kings-ransom-lock"}  # puzzles on a panel of controls, whose next press quest_helper serves as it comes


def waiting_for(step: dict[str, Any]) -> dict[str, int]:
    """What the step is waiting to hold, by name: its expect's `has`, what its fight ends with in hand (a monster's drop,
    which the next step may not name), and its items not yet carried."""
    out: dict[str, int] = {}
    fight = step.get("fight") if isinstance(step.get("fight"), dict) else {}
    ends = fight.get("ends") if isinstance(fight.get("ends"), dict) else {}
    for i in [*((step.get("expect") or {}).get("has") or []), *(ends.get("has") or [])]:
        i = i if isinstance(i, dict) else {"item": i}
        out[str(i.get("item"))] = int(i.get("count") or 1)
    for i in step.get("items") or []:
        if isinstance(i, dict) and i.get("ok") is False:
            out[str(i.get("item"))] = int(i.get("need") or i.get("count") or 1) - int(i.get("have") or 0)
    return out


def needs_room(step: dict[str, Any], inventory: Any) -> bool:
    """The step hands over items (its expect's `has`) not yet carried, and the pack has no slot for them: a slot for
    each one short of its count (twelve willow branches)."""
    rows = [r for r in inventory or [] if isinstance(r, dict)]
    want = [i if isinstance(i, dict) else {"item": i} for i in (step.get("expect") or {}).get("has") or []]

    def held(i: dict[str, Any]) -> int:
        # by id where the step names one: a carried map scrap is not the scrap the step hands over
        same = [r for r in rows if (r.get("id") == i["id"] if i.get("id") else str(r.get("name")).lower() == str(i.get("item")).lower())]
        return sum(int(r.get("count") or 1) for r in same)

    short = sum(max(0, int(i.get("count") or 1) - held(i)) for i in want)
    return short > 0 and len(rows) + short > 28


def pack(inventory: Any) -> dict[str, int]:
    """The backpack as {name: count}."""
    out: dict[str, int] = {}
    for r in inventory or []:
        if isinstance(r, dict) and r.get("name"):
            out[str(r["name"])] = out.get(str(r["name"]), 0) + int(r.get("count") or 1)
    return out


def finds(start: dict[str, int], last: dict[str, int], inventory: Any, keep: Any) -> tuple[bool, list[str]]:
    """While a step is repeated until it holds something (dig until a talisman): whether the last repeat brought
    something into the pack (a find: the repeat is not spent), and, once the pack is full, what came in since the
    step began that nothing waits for (the junk, dropped so the next find has room)."""
    now = pack(inventory)
    wanted = {str(k).lower() for k in keep}
    found = any(c > last.get(n, 0) for n, c in now.items())
    full = len([r for r in inventory or [] if isinstance(r, dict) and r.get("name")]) >= 28
    junk = [n for n in now if n not in start and n.lower() not in wanted] if full else []
    return found, junk


def short_of(inventory: Any, item: str, amount: int) -> int:
    """After a withdrawal: how many of `amount` a full backpack (28 slots) left in the bank, 0 when it is not full."""
    rows = inventory or []
    got = sum(int(r.get("count") or 1) for r in rows if str(r.get("name")).lower() == item.lower())
    return max(0, amount - got) if len(rows) >= 28 else 0


def wants_unarmed(result: dict[str, Any]) -> bool:
    """travel_to stopped because the way (the boat to Entrana) takes nobody with weapons or armour."""
    return "no weapons or armour" in str(result.get("reason") or "")


def appears(plan: Plan) -> bool:
    """The step's own action (mining a rock, opening a coffin) brings its opponent out: it is not the Attack itself."""
    f = plan.fight or {}
    return bool(f.get("npc")) and bool(f.get("appears")) and not any(c[0] == "interact" and c[1].get("option") == "Attack" for c in plan.calls)


def option_arg(pick: str, options: list[str]) -> str:
    """What dialogue_choose is given for an option: its text, or its place when the text is a number (the tool reads a
    number as the place: "36" among "38 / 36" is the second)."""
    return str(options.index(pick) + 1) if pick.strip().isdigit() and pick in options else pick


def nearest(rows: list[dict[str, Any]], name: str) -> dict[str, Any] | None:
    """The closest thing of that name among what observe lists, or None."""
    hits = [r for r in rows if str(r.get("name")).lower() == name.lower() and r.get("x") is not None]
    return min(hits, key=lambda r: r.get("distance") or 0) if hits else None


def page_turn(box: Any) -> Call | None:
    """The next-page press for a book left open: a book's last page is what moves a quest on, not opening it. None while
    the page has something to say or ask: a turn would lose it."""
    screen = box.get("interface") if isinstance(box, dict) and not (box.get("canContinue") or box.get("options")) else None
    return ("press_button", {"interface": screen, "component": BOOK_NEXT[screen]}) if screen in BOOK_NEXT else None


def turns_page(click: dict[str, Any]) -> bool:
    """Whether a step's click is a book's next-page button, which the runner presses itself (page_turn)."""
    return click.get("interface") in BOOK_NEXT and BOOK_NEXT[click["interface"]] == click.get("component")


TAG = re.compile(r"^\s*\[[^\]]{1,12}\]\s*")


def _norm(text: Any) -> str:
    return re.sub(r"[^a-z0-9 ]", "", re.sub(r"<[^>]+>", "", str(text)).lower()).strip()


def choose(dialogue: list[str], options: list[str], picked: Any = ()) -> str | None:
    """The first of the step's dialogue entries that is one of the options offered (exactly, or as its start); an
    option already picked in this conversation only when no other entry matches (a menu that comes round again)."""
    # an entry that spells several of the offered answers out in order (a player's own sequence, filled from an
    # attribute: an incantation's words): the earliest of them not yet said
    for entry in dialogue:
        want = " " + _norm(entry) + " "
        spelt = sorted((want.find(" " + _norm(o) + " "), o) for o in options if _norm(o) and " " + _norm(o) + " " in want)
        if len(spelt) > 1 and any(o not in picked for _, o in spelt):
            return next(o for _, o in spelt if o not in picked)
    offered = [(_norm(o), o) for o in options if o not in picked]
    if picked and offered:
        fresh = choose(dialogue, [o for _, o in offered])
        if fresh is not None:
            return fresh
    offered = [(_norm(o), o) for o in options]
    # an answer shown behind a tag ("[A] ...", whose letter changes; "[Charm] ...") is also offered as its words alone
    offered += [(_norm(TAG.sub("", o)), o) for o in options if TAG.match(o)]
    for entry in dialogue:
        want = _norm(entry)
        if not want:
            continue
        for have, option in offered:
            if have == want:
                return option
        for have, option in offered:
            if have.startswith(want) or want.startswith(have) and have:
                return option
    return None


def step_key(helper: dict[str, Any]) -> str:
    """What the game's quest_step event keys on: stage, step id, route leg (QuestHelper.step)."""
    step = helper.get("step") or {}
    leg = (step.get("next") or {}).get("leg") or 0
    return f"{helper.get('stage', 0)}|{step.get('id', '')}|{leg}|{helper.get('completions', '')}"


def judge(before: str, after: dict[str, Any], expect: bool | None, attempts: int, repeat: int = 0) -> tuple[str, str]:
    """After an attempt: ("pass", "") when the quest is done or the step changed, ("again", "") to repeat the action,
    ("fail", reason) when the repeats are spent. `expect` is the step's own condition, checked from outside; `repeat`
    is a step's own budget for repeating until it holds (rake until 75% support), over REPEATS_EXPECTED."""
    if after.get("state") == "done" or step_key(after) != before:
        return "pass", ""
    if attempts >= ((repeat or REPEATS_EXPECTED) if expect is False else REPEATS):
        return "fail", "the step's expect holds but quest_helper still shows this step" if expect else f"the step did not change after {attempts} attempts"
    return "again", ""


DOSE = re.compile(r"^(.*?) ?\(([1-4])\)$")  # a potion's doses: Serum 207 (3), Prayer potion(4)


def other_dose(name: str, carried: list[str]) -> str | None:
    """Another dose of the potion a step names (its (3) used up, a (2) carried), or None when it names no dose."""
    m = DOSE.match(name)
    if not m:
        return None
    return next((c for c in carried if c != name and (d := DOSE.match(c)) and d.group(1) == m.group(1)), None)


def input_answer(value: Any, n: int) -> Any:
    """The answer to a conversation's n-th input box: the step's input, or the n-th of a list of them (the last repeats)."""
    return value[min(n, len(value) - 1)] if isinstance(value, list) and value else value


def repeat_of(step: dict[str, Any], guide: dict[str, Any]) -> int:
    """A step's own repeat budget: as quest_helper serves it, else as the written guide's step of that id has it."""
    if step.get("repeat"):
        return int(step["repeat"])
    return next((int(s.get("repeat") or 0) for s in guide.get("steps") or [] if s.get("id") == step.get("id")), 0)


def is_game(step: dict[str, Any], guide: dict[str, Any]) -> bool:
    """Whether a step is a game on a panel of controls, as the written guide has it (quest_helper serves no puzzle's name)."""
    return any(s.get("puzzle") in GAMES for s in guide.get("steps") or [] if s.get("id") == step.get("id"))


def leg_dropped(attempts: int) -> bool:
    """Whether this attempt goes for the step's own target instead of its route's leg: a leg that will not pass (a door
    already open) leaves travel_to to plan its own way, every third attempt; in between the leg is tried again, for a
    leg whose action works only by chance (a lock picked one time in three)."""
    return attempts >= 3 and attempts % 3 == 0


ROUND_PASSES = 8  # passes of one step and leg, with no stage change, before its route counts as going round


def goes_round(passed: dict[str, int], key: str) -> bool:
    """Counts a pass of a step and leg (its step_key); True once one has passed ROUND_PASSES times: its legs hand back
    to an earlier one (a done area that misses where an action leaves the player). A step served with no leg has no
    route to go round: it is met again legitimately, once for each item it works on (Rag and Bone Man's pour)."""
    if key.split("|")[2:3] == ["0"]:
        return False
    passed[key] = passed.get(key, 0) + 1
    return passed[key] >= ROUND_PASSES


def step_seconds(step: dict[str, Any]) -> int:
    """One step's time budget, all attempts together: STEP_SECONDS, or longer for a step with its own repeat budget (about
    six seconds an attempt)."""
    return max(STEP_SECONDS, 6 * int(step.get("repeat") or 0))


def travel_answers(result: dict[str, Any], dz: int = 0) -> list[str]:
    """What to answer when travel_to stops at a question of its own crossing (a ship's fare, a staircase's way): the
    answer its reason quotes, the way up or down, then the plain yes."""
    reason = str(result.get("reason") or "")
    quoted = re.findall(r'"([^"]+)"', reason) or re.findall(r"asks for an answer: (.+?); then call travel", reason)  # Travel.kt's own words
    way = ["Climb up", "Climb-up", "Go up"] if dz > 0 else ["Climb down", "Climb-down", "Go down"] if dz < 0 else []
    return quoted + way + ["Yes", "Ok", "Okay", "Can I journey on this ship?", "Search away", "Pay"]


NOTHING_NAMED = re.compile(r'Nothing named "([^"]+)".*?nearby: (.*)$')


def opened_instead(args: dict[str, Any], error: str) -> dict[str, Any] | None:
    """A chest or cupboard someone else left open is "Open <name>" and is searched, not opened: the interact to make
    instead, or None when the error is not that."""
    m = NOTHING_NAMED.search(error)
    if not m:
        return None
    base = re.sub(r"^closed\s+", "", m.group(1), flags=re.I)
    want = f"open {base}".lower()
    hit = next((n.strip() for n in m.group(2).split(",") if n.strip().lower() == want), None)
    if not hit:
        return None
    return {**args, "target": hit, "option": "Search" if str(args.get("option")).lower() == "open" else args.get("option")}
