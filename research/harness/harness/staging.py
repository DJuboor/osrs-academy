"""Putting a fresh fixture account at a guide's start, with no model.

From research/agents/agent/questcheck.py (the set-up `one` does before it spawns its model, lines 337-369, and the
functions it calls: prerequisites, prerequisite_chain, quest_points_needed, fill_quest_points, setup_args,
apply_setup, SETUP_ATTRIBUTES), trimmed to what the harness uses.
"""

from __future__ import annotations

import re
from typing import Any

# questcheck's gear, with a chainbody: a rune platebody cannot be worn before Dragon Slayer
GEAR = ["Rune full helm", "Rune chainbody", "Rune platelegs", "Rune kiteshield", "Rune scimitar", "Amulet of power"]
# state a prerequisite leaves that "done" alone does not: Heroes' Quest follows the Shield of Arrav gang
SETUP_ATTRIBUTES = {"Heroes' Quest": {"/save:black-arm-gang": True}}
# items a quest picks per account, so no guide can list them: Fairytale I's Mortifer rolls three of these
# (FairytaleI.MORTIFER_ITEMS) and the helper names the account's own; all are banked for the runner to withdraw
EXTRA_BANK_IDS = {"Fairytale I - Growing Pains": (261, 534, 243, 6034, 1987, 5001, 973, 403, 3367, 259, 247, 3125, 2162, 2120,
                                                   2970, 2974, 2972, 1462, 3138, 223, 3379, 3000, 231, 1617, 1619, 407, 239)}
# a prerequisite outside the quest list, as the varps that say it is done: Enter the Abyss is the Zamorak mage's varp
PREREQUISITE_VARPS = {"Enter the Abyss": {"492": 4}}
SETUP_VARPS = {"The Temple at Senntisten": {"1010": 125}}  # what a start asks for beyond quests and skills: the museum's Kudos
# guides a player walks without armour: The Giant Dwarf's bookcase bears 30 kg, and nothing in it fights; Unferth
# takes no doctor with a weapon or shield in hand (A Tail of Two Cats)
NO_GEAR = {"The Giant Dwarf", "Recruitment Drive", "A Tail of Two Cats"}
# guides begun with nothing carried either: Sir Tiffy tests only an empty-handed recruit (the bank holds it all)
EMPTY_HANDED = {"Recruitment Drive"}
# what a finished prerequisite leaves beyond its stage: Recipe for Disaster's eight guests each freed; The Giant Dwarf's
# visit to Keldagrim, which its carts' conductors ask for
DONE_ATTRIBUTES = {"Recipe for Disaster": {f"/save:rfd:{g}": 100 for g in ("dwarf", "goblins", "pete", "guide", "dave", "skrach", "amik", "awowogei")},
                   "The Giant Dwarf": {"/save:keldagrim-visited": True}}
# guides begun with a cat at the account's heels (setup's `pet`)
PETS = {"Ratcatchers": "Pet cat",  # a grown cat catches over half the rats it chases, a kitten one in five
        "A Tail of Two Cats": "Pet kitten", "Icthlarin's Little Helper": "Pet kitten",
        "Recipe for Disaster": "Pet cat"}  # Doris's spices: the cat chases Evil Dave's hell-rats


def pet_setup(guide: str) -> dict:
    """setup's pet for a guide begun with one, kept at the age it was given: growth off (the petrate attribute 0),
    since a grown cat (Pet cat) becomes an overgrown cat, which hunts nothing, within a long run."""
    return {"pet": PETS[guide], "attributes": {"/save:petrate": 0}} if guide in PETS else {}  # saved: a state load keeps it
INVENTORY_SLOTS = 28
FOOD = 8  # lobsters carried
FREE_SLOTS = 6  # left empty for what the quest hands out
NO_ITEM = re.compile(r'no item named "([^"]+)"')
NOT_WORN = re.compile(r"^(.+) not worn: ")
NO_QUEST = re.compile(r"(?:error: )?(.+?) isn't implemented in this world|no quest \"([^\"]+)\"")


def _items(rows: Any, food: bool = False) -> list[dict[str, Any]]:
    """The rows as setup takes them; with `food`, a "Food (Lobster or better)" row as the food it names, else left out."""
    out = []
    for r in rows or []:
        name = r.get("item") if isinstance(r, dict) else str(r)
        if food:
            name = re.sub(r"^Food \((.+?) or better\)$", r"\1", str(name))
        if name and not str(name).startswith("Food ("):
            out.append({"item": name, "count": int((r.get("need") or r.get("count") or 1) if isinstance(r, dict) else 1)})
            if isinstance(r, dict) and isinstance(r.get("id"), int):  # one name, several items (a lit and an unlit lantern)
                out[-1]["id"] = r["id"]
    return out


def with_ids(rows: Any, written: Any) -> list[Any]:
    """quest_helper's requirement rows carry no item id; the guide as written does. Each row of a name takes the id of
    that name's entry in the same place among the written ones, so two items of one name (the priest gown's top and
    bottom, H.A.M. gloves beside the leather ones) are staged as the items the quest checks."""
    ids: dict[str, list[int]] = {}
    for w in written or []:
        if isinstance(w, dict) and isinstance(w.get("id"), int):
            ids.setdefault(str(w.get("item")), []).append(w["id"])
    seen: dict[str, int] = {}
    out = []
    for r in rows or []:
        if isinstance(r, dict) and not isinstance(r.get("id"), int) and ids.get(str(r.get("item"))):
            k = seen.get(str(r["item"]), 0)
            seen[str(r["item"])] = k + 1
            if k < len(ids[str(r["item"])]):
                r = {**r, "id": ids[str(r["item"])][k]}
        out.append(r)
    return out


def prerequisites(helper: dict[str, Any]) -> list[str]:
    return [
        q if isinstance(q, str) else str(q.get("quest") or q.get("name"))
        for q in (helper.get("requirements") or {}).get("quests") or []
    ]


def prerequisite_chain(helper: dict[str, Any], helper_of: Any, listed: dict[str, list[str]] | None = None) -> dict[str, int]:
    """Every quest the guide's prerequisites need in turn, each at its completion stage. `listed` is each guide's own
    prerequisites as this tree writes them: followed too, so a prerequisite whose quest_helper answer has no
    requirements (no guide served, an error) still brings in the quests its guide lists."""
    listed = listed or {}
    done: dict[str, int] = {}
    todo = prerequisites(helper) + listed.get(str(helper.get("quest")), [])
    while todo:
        pre = todo.pop()
        if pre in done:
            continue
        h = helper_of(pre)
        ok = bool(h) and "error" not in h
        done[pre] = int(h.get("completeAt") or 100) if ok else 100  # one the helper does not know: the usual stage
        todo += (prerequisites(h) if ok else []) + listed.get(pre, [])
    return done


def quest_points_needed(helper: dict[str, Any]) -> int:
    qp = (helper.get("requirements") or {}).get("questPoints") or 0
    return int(qp.get("need") or 0) if isinstance(qp, dict) else int(qp)


def fill_quest_points(quest: str, done: dict[str, int], others: list[dict[str, Any]], need: int, points_of: Any) -> dict[str, int]:
    """Complete other quests (never the one under test) until the quest points reach `need`."""
    done = dict(done)
    for q in others:
        if points_of(done) >= need:
            break
        if q["quest"] != quest and q["quest"] not in done:
            done[q["quest"]] = int(q.get("completeAt") or 100)
    return done


def stacks(items: list[dict[str, Any]], call: Any) -> set[str]:
    """Which of the items wanted more than once stack in one slot: two are put in the backpack and the slots counted.
    `call(tool, **args)` is the account's tool call."""
    out = set()
    for item in items:
        if item["count"] > 1 and "error" not in call("setup", inventory=[{"item": item["item"], "count": 2}]):
            if len(call("observe", radius=0).get("inventory") or []) == 1:
                out.add(item["item"])
    return out


def setup_args(helper: dict[str, Any], skills: list[str], done_stages: dict[str, int], stacked: Any = (), name: str = "") -> dict[str, Any]:
    """What `setup` gets: maxed, the guide's items banked and carried where they fit, prerequisites done, at the
    first step's tile."""
    req = helper.get("requirements") or {}
    bank = _items(req.get("items"), food=True) + _items(req.get("recommended"), food=True) + [{"item": "Coins", "count": 5_000_000}]
    bank += [{"id": i, "count": 1} for i in EXTRA_BANK_IDS.get(name, ())]
    inventory = [{"item": "Coins", "count": 200_000}, {"item": "Lobster", "count": FOOD}]
    free = INVENTORY_SLOTS - 1 - FOOD - FREE_SLOTS
    for item in _items(req.get("items")):
        slots = 1 if item["item"] in stacked else item["count"]  # a stack (tokens, nails, runes) takes one slot
        if slots <= free:
            inventory.append(dict(item))
            free -= slots
    args: dict[str, Any] = {
        "stats": {s: 99 for s in skills},
        "bank": bank,
        "inventory": inventory,
        # what the guide says must be worn (a ghostspeak amulet) goes on after the gear, taking its slot
        "equipment": [{"item": g, "count": 1} for g in GEAR] + [{"item": r["item"], "count": 1} for r in req.get("items") or [] if isinstance(r, dict) and r.get("worn") and not str(r.get("item")).startswith("Food (")],
        "quests": {q: v for q, v in done_stages.items() if q not in PREREQUISITE_VARPS},
    }
    varps = {k: v for q in done_stages if q in PREREQUISITE_VARPS for k, v in PREREQUISITE_VARPS[q].items()}
    varps |= SETUP_VARPS.get(name, {})
    if varps:
        args["varps"] = varps
    step = helper.get("step") or {}
    target = step.get("target") or {}
    if target.get("x") is None:  # a first step placed only by its route: the route's first leg
        target = (step.get("next") or {}).get("target") or {}
    if target.get("x") is not None:
        args.update(x=target["x"], y=target["y"], z=target.get("z", 0))
    return args


def apply_setup(call: Any, args: dict[str, Any]) -> tuple[dict[str, Any], list[str]]:
    """setup, leaving out what the world refuses by name (an unknown item, an unimplemented prerequisite) and
    carrying less when wearing the gear finds no room. `call(**args)` is the setup tool; returns its answer and the
    names dropped."""
    dropped: list[str] = []
    result: dict[str, Any] = {}
    for _ in range(12):
        result = call(**args)
        error = str(result.get("error") or "")
        if not error:
            return result, dropped
        if "no inventory room" in error:
            carried = [i for i in args.get("inventory", []) if i["item"] not in ("Coins", "Lobster")]
            if not carried:
                return result, dropped
            most = max(carried, key=lambda i: i["count"])  # the likeliest to be what filled it: the largest count
            dropped.append(f"carried {most['item']}")
            args["inventory"] = [i for i in args["inventory"] if i is not most]
            continue
        quest = NO_QUEST.search(error)
        if quest:
            name = quest[1] or quest[2]
            dropped.append(name)
            args["quests"] = {q: v for q, v in args.get("quests", {}).items() if q.lower() != name.lower()}
            continue
        bad = NO_ITEM.search(error)
        if not bad:
            return result, dropped
        dropped.append(bad[1])
        for key in ("bank", "inventory", "equipment"):
            args[key] = [i for i in args.get(key, []) if i.get("item") != bad[1]]
    return result, dropped


def unworn(result: dict[str, Any], equipment: list[dict[str, Any]] = ()) -> list[str]:
    """What setup could not put on and left in the backpack (its equip runs before the tick that wears some items):
    the runner wears these as a player does. A piece of the harness's GEAR is left off when the guide names worn items
    of its own (`equipment` beyond GEAR): it was put off by one of them (a ghostspeak amulet over the amulet of power)."""
    guide_worn = any((e.get("item") if isinstance(e, dict) else e) not in GEAR for e in equipment)
    return [m[1] for m in (NOT_WORN.match(str(line)) for line in result.get("set") or []) if m and not (guide_worn and m[1] in GEAR)]


def wear_order(result: dict[str, Any], equipment: list[dict[str, Any]]) -> list[str]:
    """What the runner puts on after setup, in order: what setup left unworn, then what the guide says must be worn
    when a piece of the gear was among those (the gear's amulet would take a ghostspeak amulet's slot back)."""
    left = unworn(result)
    required = [str(e["item"]) for e in equipment if e["item"] not in GEAR]
    return left + [r for r in required if r not in left and any(item in GEAR for item in left)]


def done_attributes(done: dict[str, int]) -> dict[str, Any]:
    """The attributes the finished prerequisites in `done` leave on an account."""
    return {k: v for quest in done for k, v in DONE_ATTRIBUTES.get(quest, {}).items()}
