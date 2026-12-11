"""The planner's data (data.json) from the knowledge store and the quest guides, and A4's yardstick in references.json.

    python -m agent.planner.build [--knowledge PATH] [--pages DIR]

data.json: each quest's requirements (its guide's, else the knowledge store's), quest points and XP rewards (quest_xp);
the gathering methods the planner models (level, XP, the store's first SITES sites with their bank walks) and the making
methods (making: recipes and bones, their inputs priced); each item's sources (shops, ground
spawns, monsters that drop it, its first recipe); each monster's hitpoints. The residents' image holds only agents/, so
the planner reads this file rather than the 22 MB store. Re-run it after the store is rebuilt (`just wiki knowledge`).

references.json: each reference quest's `optimum_ticks`, the planner's total from questcheck's staged start (every
skill 99, the prerequisites done, the guide's items held, standing at its first step), beside the harness's ticks.
"""

from __future__ import annotations

import argparse
import json
import logging
import re
import time
from pathlib import Path
from typing import Any

from agent.planner import model

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).with_name("data.json")
REFERENCES = Path(__file__).parents[1] / "references.json"
log = logging.getLogger("planner.build")
SOURCES = 3  # sources kept per item and kind: the nearest few are what a plan picks from
SITES = 4  # sites kept per training method: the plan takes the best one the character can get to


def guides_from_pages(pages: Path) -> dict[str, dict[str, Any]]:
    """Every quest guide's <questhelper> JSON in the wiki's pages, by quest name."""
    out = {}
    for f in sorted(pages.glob("*/Quick guide.wikitext")):
        m = re.search(r"<questhelper>(.*?)</questhelper>", f.read_text(), re.DOTALL)
        if m:
            g = json.loads(m.group(1))
            out[g["name"]] = g
    return out


def _tile(w: dict[str, Any]) -> list[int]:
    return [int(w["x"]), int(w["y"]), int(w.get("z") or 0)]


def build(knowledge: dict[str, Any], guides: dict[str, dict[str, Any]]) -> dict[str, Any]:
    pages = knowledge["pages"]
    by_slug = {p["slug"]: p for p in pages}
    quests: dict[str, Any] = {}
    for p in pages:
        if p["kind"] != "quest" or not p["facts"].get("implemented"):
            continue
        r = p["facts"].get("requirements") or {}
        quests[p["title"]] = {"qp": int(p["facts"].get("questPoints") or 0), **_req(r)}
    for (
        name,
        g,
    ) in guides.items():  # a guide's requirements are the ones quest_helper shows (Recipe for Disaster's)
        if g.get("miniquest") or g.get("activity"):
            continue
        r = g.get("requirements") or {}
        q = quests.setdefault(name, {"qp": 0})
        q.update(_req(r))
        q["items"] = [
            [
                i["item"],
                int(i.get("count") or 1),
                [a if isinstance(a, str) else a["item"] for a in i.get("alt") or []],
            ]
            for i in r.get("items") or []
            if i.get("item")
        ]
    skilling = knowledge["skilling"]
    methods = []
    for skill in ("Mining", "Woodcutting", "Fishing"):
        for m in skilling.get(skill, []):
            for fish in m.get("fish") or [m]:
                item = fish["item"]
                if model.success(skill, item, 99, fish["level"], model.Dials()) is None or not m.get("sites"):
                    continue
                if any(k[:3] == [skill, item, fish["level"]] for k in methods):
                    continue  # one method an item and level: the first the store lists (a second "Logs" pays 100 XP)
                # the store's first few sites: the plan takes the best one the character can get to (the first net
                # spots for shrimps are in the Fishing Guild, behind its 68 Fishing door)
                for s in m["sites"][:SITES]:
                    bank = (s.get("bank") or {}).get("walk")
                    methods.append(
                        [skill, item, fish["level"], fish["xp"], *_tile(s), s.get("near") or "", bank]
                    )
    methods += making(pages, by_slug, skilling)
    hp = {m["name"]: m.get("hitpoints") or 1 for m in skilling.get("Combat", [])}
    npc_at = {
        m["slug"]: (_tile(m["sites"][0]), m["name"]) for m in skilling.get("Combat", []) if m.get("sites")
    }
    items: dict[str, Any] = {}
    for p in pages:
        if p["kind"] != "item":
            continue
        src: dict[str, Any] = {}
        shops = [
            by_slug[l["to"]]
            for l in p["links"]
            if l["rel"] == "sold_at" and l.get("stock") and l["to"] in by_slug
        ]
        shops = [[s["title"], *_tile(s["where"][0])] for s in shops if s.get("where")][:SOURCES]
        if shops:
            src["shops"] = shops
        spawns = [_tile(w) for w in p.get("where") or [] if not w.get("underground")][:SOURCES]
        if spawns:
            src["spawns"] = spawns
        drops = []
        for l in p["links"]:
            if l["rel"] == "dropped_by" and l["to"] in npc_at:
                at, name = npc_at[l["to"]]
                drops.append([name, l.get("rate") or "always", *at])
        drops.sort(key=lambda d: -_chance(d[1]))
        if drops[:SOURCES]:
            src["drops"] = drops[:SOURCES]
        made = (p["facts"].get("made") or [None])[0]
        if made and made.get("inputs"):
            inputs = [
                [by_slug[i["item"]]["title"], int(i.get("amount") or 1)]
                for i in made["inputs"]
                if i["item"] in by_slug
            ]
            src["made"] = [
                made["skill"],
                int(made.get("level") or 1),
                inputs,
                bool(p["facts"].get("batched")),
            ]
        if src:
            items[p["title"]] = {"value": int(p["facts"].get("value") or 0), **src}
    return {
        "equipment": equipment(pages),
        "about": "agent.planner's data: python -m agent.planner.build (sources in its docstring)",
        "made": time.strftime("%Y-%m-%d"),
        "quests": quests,
        "methods": methods,
        "items": items,
        "hitpoints": hp,
    }


def making(
    pages: list[dict[str, Any]], by_slug: dict[str, dict[str, Any]], skilling: dict[str, Any]
) -> list[list[Any]]:
    """The making methods: each recipe of the skills model.MAKE_TICKS times, at the store's stations of its kind with
    the shortest bank walks (anywhere where it needs none), its inputs bought at their value; a recipe with an input
    that cannot be bought (untradeable, a quest item, no value in the store) is left out. Each bone buried, anywhere."""
    stations = {
        kind: sorted(
            (s for s in sites if (s.get("bank") or {}).get("walk")), key=lambda s: s["bank"]["walk"]
        )[:SITES]
        for kind, sites in (skilling.get("stations") or {}).items()
    }
    facts = lambda slug: (by_slug.get(slug) or {}).get("facts", {})
    value = lambda slug: int(facts(slug).get("value") or 0) if facts(slug).get("tradeable") else 0
    out: list[list[Any]] = []
    for p in pages:
        made = (p["facts"].get("made") or [None])[0] if p["kind"] == "item" else None
        if (
            not made
            or made.get("skill") not in model.MAKE_TICKS
            or not made.get("inputs")
            or not made.get("xp")
        ):
            continue
        inputs = [value(i["item"]) * int(i.get("amount") or 1) for i in made["inputs"]]
        if not all(inputs):
            continue
        skill, station = made["skill"], made.get("station")
        ticks = model.STATION_TICKS.get((skill, station), model.MAKE_TICKS[skill])
        each = sum(inputs) / int(made.get("amount") or 1)
        row = [skill, p["title"], int(made.get("level") or 1), float(made["xp"])]
        tail = [ticks, round(each, 2), bool(p["facts"].get("batched"))]
        if station:
            for s in stations.get(station) or []:
                out.append([*row, *_tile(s), s.get("near") or "", s["bank"]["walk"], *tail])
        else:
            out.append([*row, None, None, None, "", None, *tail])
    for b in skilling.get("Prayer") or []:
        if b.get("xp") and value(b["slug"]):
            out.append(
                [
                    "Prayer",
                    b["item"],
                    1,
                    float(b["xp"]),
                    None,
                    None,
                    None,
                    "",
                    None,
                    2,
                    value(b["slug"]),
                    False,
                ]
            )
    return out


BONUSES = (
    "astab",
    "aslash",
    "acrush",
    "amagic",
    "arange",
    "dstab",
    "dslash",
    "dcrush",
    "dmagic",
    "drange",
    "dsummon",
)
BONUSES += ("str", "prayer", "mdmg", "rstr")  # the store's names, in item_configs' order


def equipment(pages: list[dict[str, Any]]) -> dict[str, list[Any]]:
    """Every wearable item by name: [slot, bonuses in BONUSES order, skill requirements, the quest that must be done
    to wear it, two-handed, tradeable, its ids, a weapon's attack speed in ticks, its weight in kg], as the wiki's equipment tables show them (the gear tool reads it, and
    prices it by id from the world's /api/prices)."""
    out: dict[str, list[Any]] = {}
    for p in pages:
        f = p["facts"]
        if p["kind"] != "item" or f.get("equipSlot") is None or p["name"] in out:
            continue
        bonuses = [int(f.get("bonuses", {}).get(b, 0)) for b in BONUSES]
        out[p["name"]] = [
            int(f["equipSlot"]),
            bonuses,
            f.get("requires") or {},
            f.get("equipQuest") or "",
            int(bool(f.get("twoHanded"))),
            int(bool(f.get("tradeable"))),
            [int(i) for i in p["ids"]],
            int(f.get("attackSpeed") or 0),
            float(f.get("weight") or 0),
        ]
    return out


def _req(r: dict[str, Any]) -> dict[str, Any]:
    out: dict[str, Any] = {}
    qs = [q if isinstance(q, str) else q.get("quest") for q in r.get("quests") or []]
    if qs:
        out["quests"] = qs
    if r.get("skills"):
        out["skills"] = {k: int(v) for k, v in r["skills"].items()}
    if r.get("questPoints"):
        out["questPoints"] = int(r["questPoints"])
    return out


_QUEST_CLASS = re.compile(r"(?::\s*Quest|\bsuper)\(\s*Quests\.(\w+)")  # Kotlin's `: Quest(`, Java's `super(`
_XP_CALL = re.compile(
    r"(?:rewardXP\(\s*\w+\s*,|addExperience(?:AsListed)?\()\s*Skills\.(\w+)\s*,\s*([\d_.]+)"
)
# a skill the code works out (the player's choice): rewardXP(player, skill, 600.0), addExperienceAsListed(focus1, ...)
_CHOICE_CALL = re.compile(
    r"(?:rewardXP\(\s*\w+\s*,|addExperience(?:AsListed)?\()\s*([a-z]\w*)\s*,\s*([\d_.]+)"
)
_LAMP = re.compile(r'drawReward\(\s*\w+\s*,\s*"([^"]*lamp[^"]*)"', re.IGNORECASE)
COUNTS = {"a": 1, "an": 1, "one": 1, "two": 2, "three": 3, "four": 4}
REWARD_MIN = (
    100  # an XP call in a quest's other files counts as its reward from this much (an action pays less)
)


def quest_xp(server: Path) -> dict[str, dict[str, Any]]:
    """Each quest's XP rewards from the engine's source: {"xp": {skill: XP}, "choice_xp": [XP, ...]}. Literal
    rewardXP and addExperience calls in the file that declares the quest (its finish(), any stage reward there), and
    those of REWARD_MIN or more in the other files of its folder (a reward one of its dialogues or listeners pays; an
    optional path's counts as paid); a call whose skill the code works out (one the player chooses) and each lamp on
    its reward scroll are XP of the player's choosing. A sum the code works out is left out."""
    names = dict(re.findall(r'(\w+)\("([^"]+)"\)', (server / "content/data/Quests.kt").read_text()))
    skills = {s.upper(): s for s in model.SKILLS}
    files = sorted(p for p in (server / "content/quest").rglob("*") if p.suffix in (".kt", ".java"))
    declares = {f: names[m[1]] for f in files if (m := _QUEST_CLASS.search(f.read_text())) and m[1] in names}
    by_folder: dict[Path, set[str]] = {}
    for f, quest in declares.items():
        by_folder.setdefault(f.parent, set()).add(quest)
    out: dict[str, dict[str, Any]] = {}
    for f in files:
        text = f.read_text()
        own = f in declares
        folder = next((d for d in (f.parent, *f.parents) if d in by_folder), None)
        quest = declares.get(f) or (
            next(iter(by_folder[folder])) if folder and len(by_folder[folder]) == 1 else None
        )
        if quest is None:
            continue
        q = out.setdefault(quest, {"xp": {}, "choice_xp": []})
        for skill, amount in _XP_CALL.findall(text):
            xp = float(amount.replace("_", ""))
            if skill in skills and (own or xp >= REWARD_MIN):
                q["xp"][skills[skill]] = q["xp"].get(skills[skill], 0) + xp
        q["choice_xp"] += [
            x for _, a in _CHOICE_CALL.findall(text) if (x := float(a.replace("_", ""))) >= REWARD_MIN
        ]
        if own:
            for line in _LAMP.findall(text):
                amount = re.search(r"([\d,]+)\s*XP", line)
                count = COUNTS.get(line.split()[0].lower(), 1)
                if amount:
                    q["choice_xp"] += [float(amount[1].replace(",", ""))] * count
    return {k: {kk: v for kk, v in q.items() if v} for k, q in out.items() if q["xp"] or q["choice_xp"]}


def _chance(rate: str) -> float:
    if rate == "always":
        return 1.0
    try:
        a, b = str(rate).split("/")
        return float(a) / float(b)
    except (ValueError, ZeroDivisionError):
        return 0.0


def yardstick(guides: dict[str, dict[str, Any]]) -> dict[str, int]:
    """The planner's optimum for each reference quest from questcheck's staged start, on the preset its route ran on
    (the skills are maxed there, so the dials do not enter)."""
    from agent.planner import Data, State, plan

    data = Data.load(guides=guides.get)
    refs = json.loads(REFERENCES.read_text())["quests"]
    out = {}
    for quest in refs:
        g = guides[quest]
        req = g.get("requirements") or {}
        items = {
            i["item"]: int(i.get("count") or 1)
            for i in (req.get("items") or []) + (req.get("recommended") or [])
        }
        state = State(
            xp={s: model.xp_for_level(10, 99) for s in model.SKILLS},
            quests=dict.fromkeys(data.prerequisites(quest), 100),
            items={**items, "Coins": 5_200_000, "Lobster": 8},
            at=None,  # standing at the guide's first step
        )
        out[quest] = plan(state, [{"quest": quest}], data, model.Dials(xp_curve_divisor=10))["total_ticks"]
    return out


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--knowledge", type=Path, default=ROOT / "wiki/knowledge/out/knowledge.json")
    parser.add_argument("--pages", type=Path, default=ROOT / "wiki/pages")
    parser.add_argument("--server", type=Path, default=ROOT / "server/src/main")
    args = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(message)s")
    guides = guides_from_pages(args.pages)
    data = build(json.loads(args.knowledge.read_text()), guides)
    for quest, rewards in quest_xp(args.server).items():
        if quest in data["quests"]:
            data["quests"][quest].update(rewards)
    HERE.write_text(json.dumps(data, separators=(",", ":"), sort_keys=True) + "\n")
    log.info(
        "%s: %d quests, %d methods, %d items",
        HERE,
        len(data["quests"]),
        len(data["methods"]),
        len(data["items"]),
    )
    refs = json.loads(REFERENCES.read_text())
    for quest, ticks in yardstick(guides).items():
        refs["quests"][quest]["optimum_ticks"] = ticks
        log.info("%-22s harness %5d  optimum %5d", quest, refs["quests"][quest]["ticks"], ticks)
    REFERENCES.write_text(json.dumps(refs, indent=1, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
