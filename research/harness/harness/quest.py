"""The quest runner: one guide, one fresh fixture account, step by step through the tools, no model.

handoff/sdk-audit.md "Proposed harness": set-up, the step loop (missing items, move, act by form, dialogue, fight,
judge), rows. The dialogue paging is research/agents/agent/episode.py page_dialogue, with the choice made from the step's
own `dialogue` list instead of by a model.
"""

from __future__ import annotations

import hashlib
from collections import deque
import re
import time
from typing import Any

from harness import conditions, guides, rows, staging, steps
from harness.guides import Guide, draft_args
from harness.session import TUTORIAL_SKIP_S, Restarted, Session

QUEST_MINUTES = 40  # one guide's budget
DIALOGUE_PAGES = 80  # lines and choices one conversation may take (a loop guard)
TRAVEL_CALLS = 8  # travel_to is called again while it answers in_progress
FULL_PACK = ("not enough space in your inventory", "enough inventory space", "free spaces", "inventory is too full")  # the game's words for a full pack
DEATH_RELOADS = 3  # deaths at one step, each answered by loading the step's saved start, before the step fails
FIGHT_ROUNDS = 12  # waits of up to 150 ticks each on one fight
SWITCHES = 240  # looks in a fight of two styles or of changing forms
GLANCE = 2  # ticks between looks at an opponent whose form names the prayer: it may change at any blow
SWING = 5  # ticks an attack is given to begin: the wait after it wakes to eat
FOE_RADIUS = 8  # how far round the player an opponent the step brought out is looked for
GAME_QUIET = 25  # looks, two ticks apart, with no control asked for before a game on a panel counts as over
LOCKED_FORMS = ("familiar-special", "inventory-option")  # acted on in a scene that holds the player still


OTHER_OPTIONS = re.compile(r'No nearby "(.+?)" has an? "\w[^"]*" option; its options: (.+)$')


class Stop(Exception):
    """The run ends here: (result, reason), result being fail or not-scriptable."""

    def __init__(self, result: str, reason: str) -> None:
        super().__init__(reason)
        self.result, self.reason = result, reason


def state_name(prefix: str, slug: str) -> str:
    """A fixture state's name (1-40 of a-z 0-9 _ -), the same for every run of a guide so reruns overwrite it."""
    tail = re.sub(r"[^a-z0-9-]", "-", slug.split("/")[-1].lower())
    if len(tail) > 30:
        tail = tail[:22] + "-" + hashlib.sha1(tail.encode()).hexdigest()[:6]
    return f"{prefix}-{tail}"


def by_id(counts: dict[str, int], rows_: list[dict[str, Any]]) -> dict[str, int]:
    """Counts by name, and by "#id" for the rows that give one: a condition naming an id counts that item only."""
    for r in rows_:
        if isinstance(r.get("id"), int):
            counts[f"#{r['id']}"] = counts.get(f"#{r['id']}", 0) + int(r.get("count") or 1)
    return counts


class QuestRun:
    def __init__(self, session: Session, guide: Guide, writer: rows.Writer, world: dict[str, Any], minutes: float = QUEST_MINUTES, draft: bool = False, hold: str = "hl", start: str | None = None, questing: bool = False) -> None:
        self.s, self.guide, self.w, self.world = session, guide, writer, world
        self.questing = questing  # the Questing world: a Standard speedrun (questing_start) in place of the fixtures' staging
        self.draft = draft  # serve this tree's guide to the account, not the deployed wiki's
        self.hold = hold  # what the state saved as each step begins is named after (state_name(hold, slug))
        self.start = start  # a state saved before a step: the run starts there instead of a fresh, staged account
        self.start_instance = False  # whether that state put the account in a game's own copy
        self.minutes = minutes
        self.tick_ms = int(world.get("tick_ms") or 100)
        self.dropped: list[str] = []
        self.problem = ""  # why the last attempt may not have worked, for a failed row
        self.foods = ["Lobster", "Shark", "Monkfish", "Swordfish", "Tuna", "Trout", "Cooked meat"]  # eaten as carried, in this order
        self.sheathed: list[str] = []  # the weapon and shield taken off for a step that needs both hands
        self.kept: str | None = None  # the prayer the fight under way is not survived without
        self.kept_heard = 0  # messages seen when it was last put on
        self.worn: set[str] = set()  # what the account wore at the step's start: a death that kept it all was a safe one
        self.held: dict[str, int] = {}  # and what its pack held: a safe death keeps that too
        self.last_call: tuple[str, dict[str, Any]] = ("", {})
        self.steps_passed = 0
        self.said: deque[str] = deque(maxlen=4)  # the last lines of conversation, for a failed row
        self.spoken: list[str] = []  # and every line of it the attempt went through
        self.current: tuple[list[str], dict[str, Any]] = ([], {})  # the step being attempted: its dialogue, itself

    # ---- set-up ----

    def helper(self, quest: str | None = None) -> dict[str, Any]:
        h = self.s.call("quest_helper", quest=quest or self.guide.name)
        if self.questing and quest is None and h.get("state") != "done":
            # the Questing world puts the quest's stage back as a run ends: a recorded run is the quest done
            st = self.s.call("questing_status")
            if not st.get("run") and (st.get("last") or {}).get("run"):
                return {**h, "state": "done", "questing": st["last"]}
        return h

    def stage(self) -> dict[str, Any]:
        """A fresh account at the guide's start, saved as the guide's start state."""
        s, g = self.s, self.guide
        first = s.login()
        if "error" in first:
            raise Stop("fail", f"login: {first['error']}")
        time.sleep(TUTORIAL_SKIP_S)
        if self.questing:  # the run's own setup; rows from it are scripted and on no board
            started = s.call("questing_start", quest=g.name, category="standard", source="scripted")
            if "error" in started:
                raise Stop("fail", f"questing_start: {started['error']}")
            s.call("run", on=True)
            return self.helper()
        if self.start:
            loaded = s.call("state_load", name=self.start)
            if "error" in loaded:
                raise Stop("fail", f"state_load: {loaded['error']}")
            s.call("observe", radius=0)
            self.start_instance = bool(s.status.get("instance"))
        if self.draft:
            written = s.call("guide_draft", **draft_args(g))
            if "error" in written:
                raise Stop("fail", f"guide_draft: {written['error']}")
        helper = self.helper()
        if self.start:
            return helper
        if "error" in helper:
            raise Stop("not-scriptable", f"quest_helper: {helper['error']}")
        if "not implemented" in str(helper.get("note", "")):
            raise Stop("not-scriptable", "the quest is not implemented on this world")
        if helper.get("helper", "") is None or "step" not in helper and helper.get("state") != "done":
            raise Stop("not-scriptable", "quest_helper has no step guide for it on this build")
        skills = list((s.call("observe", radius=0).get("skills") or {}).keys())
        if g.setup:  # an activity's own setup block
            args = dict(g.setup)
        else:
            done = staging.prerequisite_chain(helper, self.helper, guides.prerequisites())
            # the tree's own guide too: a requirement added there reaches quest_helper only with the next wiki deploy
            need = max(staging.quest_points_needed(helper), int((g.raw.get("requirements") or {}).get("questPoints") or 0))
            if need:
                listing = [q for q in s.call("quests").get("quests") or [] if q.get("implemented")]

                def points_of(d: dict[str, int]) -> int:
                    staging.apply_setup(lambda **a: s.call("setup", **a), {"quests": dict(d)})
                    return int(s.call("quests").get("questPoints") or 0)

                done = staging.fill_quest_points(g.name, done, listing, need, points_of)
            done.pop(g.name, None)
            if isinstance(helper.get("requirements"), dict):  # quest_helper's rows have no ids: the written guide's
                helper["requirements"]["items"] = staging.with_ids(helper["requirements"].get("items"), (g.raw.get("requirements") or {}).get("items"))
            stacked = staging.stacks(staging._items((helper.get("requirements") or {}).get("items")), s.call)
            args = staging.setup_args(helper, skills, done, stacked, g.name)
            if g.name in staging.NO_GEAR:
                args["equipment"] = [e for e in args["equipment"] if e["item"] not in staging.GEAR]
            pet = staging.pet_setup(g.name)
            if pet:
                args["pet"] = pet["pet"]
            if g.name in staging.EMPTY_HANDED:
                args["bank"], args["inventory"], args["equipment"] = args["bank"] + args["inventory"], [], []
            attributes = {**staging.done_attributes(done), **staging.SETUP_ATTRIBUTES.get(g.name, {}), **(pet.get("attributes") or {})}
            if attributes:
                args["attributes"] = attributes
        result, self.dropped = staging.apply_setup(lambda **a: s.call("setup", **a), args)
        if "error" in result:
            raise Stop("fail", f"setup: {result['error']}")
        equipment = args.get("equipment") or []
        for item in staging.wear_order(result, equipment):
            if "error" in s.call("inventory_option", item=item, option="Wear"):
                s.call("inventory_option", item=item, option="Wield")
        forced = [item for item in staging.unworn(result, equipment) if item not in staging.GEAR]  # the gear gives way to what the guide wants worn
        if forced:  # a reward of a quest the guide does not ask for (a ring of visibility): placed in its slot
            s.call("setup", worn=[{"item": item, "count": 1} for item in forced])
        s.call("run", on=True)
        s.save(state_name("hs", g.slug))
        s.call("state_load", name=state_name("hs", g.slug))  # setup leaves the combat level stale; a load reckons it again
        return self.helper()

    # ---- the pieces of an attempt ----

    def do(self, tool: str, /, **args: Any) -> dict[str, Any]:
        self.last_call = (tool, args)
        r = self.s.call(tool, **args)
        for _ in range(8):  # a cutscene or an animation: wait it out, going through each line it speaks, then once more
            if "locked" not in str(r.get("error", "")):
                break
            spoken = self.s.call("wait_event", kinds=["dialogue"], until={"idle": True}, maxTicks=100)
            if isinstance(spoken.get("open"), dict) and tool != "dialogue_continue":
                self.talk(spoken, *self.current)
            r = self.s.call(tool, **args)
        if tool == "use_item" and "error" in r and "in your inventory" in str(r["error"]):  # a potion's other dose
            carried = [str(i.get("name")) for i in self.s.call("observe", radius=0).get("inventory") or []]
            dose = steps.other_dose(str(args.get("item")), carried)
            if dose:
                r = self.s.call(tool, **{**args, "item": dose})
        if tool == "interact" and "error" in r:
            instead = steps.opened_instead(args, str(r["error"]))
            if instead:
                r = self.s.call(tool, **instead)
        if tool in ("interact", "use_item") and any("can't reach that" in str(m) for m in r.get("messages") or []):
            # a door shut between the two, behind which the NPC walks: travel_to opens it on the way to the NPC's own tile
            near = self.s.call("observe", radius=15).get("nearby") or {}
            spot = steps.nearest(near.get("npcs") or [], str(args.get("target")))
            if spot and self.s.call("travel_to", x=spot["x"], y=spot["y"], z=self.s.pos[2], exact=True).get("result") == "arrived":
                r = self.s.call(tool, **args)
        if "error" in r:
            self.note(f"{tool}: {r['error']}")
        return r

    def item_name(self, item_id: int) -> str | None:
        """A carried item's name, by its id."""
        for i in self.s.call("observe", radius=0).get("inventory") or []:
            if isinstance(i, dict) and i.get("id") == item_id:
                return str(i.get("name"))
        return None

    def note(self, problem: str) -> None:
        """Why an attempt may not have worked; each distinct reason is kept for the failed row."""
        if problem[:300] not in self.problem:
            self.problem = "; ".join(x for x in [self.problem, problem[:300]] if x)[-900:]

    def eat(self) -> bool:
        """Up to three bites while under half hitpoints, of the food that is carried; False when there is none left."""
        for _ in range(3):
            st = self.s.status
            if st.get("hitpoints", 99) * 2 >= st.get("maxHitpoints", 1):
                return True
            food = next((f for f in self.foods if "error" not in self.s.call("inventory_option", item=f, option="Eat")), None)
            if food is None:
                return False
            self.foods.sort(key=lambda f: f != food)  # the kind that was there is asked for first next time
        return True

    def restock(self, plan: steps.Plan, step: dict[str, Any]) -> bool:
        """A step begun under half hitpoints with no food left to eat (it went to the bank to make room; Wanted!'s Flames
        of Zamorak leave 3%): the food comes back out of the bank before the walk. Whether it was needed."""
        st = self.s.status
        if st.get("hitpoints", 99) * 2 >= st.get("maxHitpoints", 1):
            return False
        self.to_bank(plan, step)
        self.s.call("bank_withdraw", item="Lobster", amount=staging.FOOD)
        if self.eat():  # healed at the bank: as many again for the way
            self.s.call("bank_withdraw", item="Lobster", amount=staging.FOOD)
        return True

    def talk(self, r: dict[str, Any], dialogue: list[str], step: dict[str, Any]) -> dict[str, Any]:
        """Through what the last call opened: continue lines, pick the step's scripted choice, answer a make menu,
        play a server-solved puzzle. Stops, with self.problem set, at a choice or prompt the step does not script."""
        picked: dict[str, int] = {}
        typed = 0  # input boxes answered so far in this conversation
        for _ in range(DIALOGUE_PAGES):
            box = r.get("open") if isinstance(r, dict) else None
            if not isinstance(box, dict) and isinstance(r, dict) and r.get("result") == "dialogue":  # between two lines: the next is a tick away
                r = self.s.call("wait_event", kinds=["dialogue"], maxTicks=10)
                box = r.get("open")
            if not isinstance(box, dict):
                return r
            if box.get("puzzle") and self.s.has("solve_puzzle"):
                r = self.do("solve_puzzle")
            elif box.get("input") is not None:
                answer = step.get("answer") if isinstance(step.get("answer"), (str, int)) else steps.input_answer(step.get("input"), typed)
                typed += 1
                if answer is None:
                    self.note(f"an input prompt with no scripted value: {box.get('input')}")
                    return r
                r = self.do("input", value=str(answer))
            elif box.get("options"):
                options = [str(o) for o in box["options"]]
                pick = steps.choose(dialogue, options, picked)
                if pick is None:
                    self.note(f"unscripted choice: {options}; the step's dialogue: {dialogue}")
                    return r
                picked[pick] = picked.get(pick, 0) + 1
                if picked[pick] > 3:
                    self.note(f"the dialogue loops on the choice {pick!r}")
                    return r
                r = self.do("dialogue_choose", option=steps.option_arg(pick, options))
            elif box.get("make"):  # the product the step's dialogue names (a pot lid at the wheel), else the first
                named = [str(p) for p in box["make"] if any(str(d).strip().lower() == str(p).lower() for d in dialogue)]
                r = self.do("make", item=named[0] if named else 1, amount="all")
            elif box.get("canContinue"):
                self.said.append(str(box.get("text"))[:160])
                self.spoken.append(str(box.get("text")))
                r = self.do("dialogue_continue")
            else:
                return r  # an interface with nothing a dialogue rule covers
            if "error" in r:
                return r
        self.note(f"a conversation ran past {DIALOGUE_PAGES} pages")
        return r

    def clear(self, plan: steps.Plan, step: dict[str, Any]) -> None:
        """Before acting: finish a conversation left open, close a screen left open."""
        for _ in range(6):  # in a cutscene: its lines come with pauses between them; go through each as it opens
            # a scene that holds the player still and waits for a familiar (Wolf Whistle's summon and howl) is acted in
            if plan.form in LOCKED_FORMS or "locked" not in (self.s.status.get("busy") or []) or isinstance(self.s.status.get("open"), dict):
                break
            self.talk(self.s.call("wait_event", kinds=["dialogue"], until={"idle": True}, maxTicks=100), plan.dialogue, step)
        box = self.s.status.get("open")
        if not isinstance(box, dict):
            return
        if box.get("canContinue") or box.get("options"):
            self.talk(self.s.status, plan.dialogue, step)
            box = self.s.status.get("open")
        pressed = {args["interface"] for tool, args in plan.calls if tool == "click" and args.get("interface") is not None}
        if isinstance(box, dict) and box.get("interface") not in pressed:  # the runedoku lock its clicks place runes in stays open
            r = self.s.call("close_interface")
            under = r.get("open") if isinstance(r, dict) else None
            if isinstance(under, dict) and (under.get("canContinue") or under.get("options")):  # a scene's screen over its lines (the Lady Lumbridge's voyage)
                self.talk(r, plan.dialogue, step)

    def go(self, x: int, y: int, z: int, exact: bool, plan: steps.Plan, step: dict[str, Any], near_enough: bool = True) -> None:
        pos = self.s.pos
        if pos and near_enough and not exact and pos[2] == z and max(abs(pos[0] - x), abs(pos[1] - y)) <= steps.NEARBY_TILES:
            return
        disarmed = False
        for _ in range(TRAVEL_CALLS):
            was = self.s.pos
            r = self.do("travel_to", x=x, y=y, z=z, **({"exact": True} if exact else {}))
            result = r.get("result")
            if was == self.s.pos and "I can't reach that." in (r.get("messages") or []):  # across lava or a chasm: as near as it gets
                return
            if result == "arrived":
                return
            if "error" in r:
                return
            if isinstance(r.get("open"), dict):  # a guard, a toll or a ship on the way asks something
                self.talk(r, plan.dialogue + steps.travel_answers(r, z - (self.s.pos or (0, 0, z))[2]), step)
                if isinstance(self.s.status.get("open"), dict):
                    self.s.call("close_interface")
            if result == "in_danger":
                self.eat()
            elif result in ("no_route", "stuck", "blocked"):
                if steps.wants_unarmed(r) and not disarmed:  # Entrana's monks: the runner's own gear goes into the bank
                    disarmed = True
                    self.disarm(plan, step)
                    continue
                self.note(f"travel_to {x},{y},{z}: {result}: {r.get('reason')}")
                if result == "blocked" and "needs " in str(r.get("reason")):  # what the way asks for: asking again finds the same way
                    return
                if result == "no_route" and exact:  # the tile itself cannot be stood on: beside it, then
                    exact = False
                    continue
                if result == "no_route":
                    here = self.s.pos or (0, 0, -1)
                    # the planner ran out of search with the place in sight (a sea bed, a wreck): the game's own walk finds it
                    if "its cap" in str(r.get("reason")) and here[2] == z and max(abs(here[0] - x), abs(here[1] - y)) <= 32:
                        self.do("walk_to", x=x, y=y)
                    return
        self.note(f"travel_to {x},{y},{z} did not arrive")

    def disarm(self, plan: steps.Plan, step: dict[str, Any]) -> None:
        """Take off what is worn but the step's own items and amulets, and bank whatever is carried but the step's own
        items (the set-up's rune gear, armour a guide's earlier step put on or left in the pack, a pickaxe); the step
        fetches its items back if it needs them."""
        self.to_bank(plan, step)
        own = {str(i.get("item")).lower() for i in step.get("items") or [] if isinstance(i, dict)}
        worn = [str(e.get("name")) for e in self.s.call("observe", radius=0).get("equipment") or []]
        for item in worn:  # an amulet stays: it is neither weapon nor armour
            if item.lower() not in own and "amulet" not in item.lower():
                self.s.call("inventory_option", item=item, option="Remove")
        # the guide's requirements go too: the monks refuse the armour and pickaxe a guide lists (Heroes' Quest)
        self.bank_all_but(step.get("items") or [])

    def bank_for_room(self, plan: steps.Plan, step: dict[str, Any]) -> None:
        """Bank all but the step's own items, the kind it hands over and the guide's requirements (a toll's tokens), so
        what the step hands over does not drop to the floor."""
        self.to_bank(plan, step)
        given = (step.get("expect") or {}).get("has") or []
        needed = (self.guide.raw.get("requirements") or {}).get("items") or []
        self.bank_all_but([*(step.get("items") or []), *given, *needed])

    def bank_all_but(self, keep: list[Any]) -> None:
        _, deposit = steps._action_calls({"bank": "deposit"}, None, [*keep, "Coins"])
        self.s.call("bank_deposit", item="all but " + ", ".join(deposit[0][1]["keep"]))

    def to_bank(self, plan: steps.Plan, step: dict[str, Any]) -> None:
        if self.s.call("bank").get("open"):
            return
        # places lists deposit boxes among the banks: nothing can be withdrawn at one
        near = [b for b in self.s.call("places", kind="bank", limit=6).get("bank") or [] if "deposit" not in str(b.get("name")).lower()]
        for place in near[:3]:  # the nearest first; one whose tile cannot be reached (behind its own counter) gives way to the next
            x, y = place["x"], place["y"]
            self.go(x, y, place.get("z", 0), False, plan, step, near_enough=False)
            if not self.s.pos or max(abs(self.s.pos[0] - x), abs(self.s.pos[1] - y)) > steps.NEARBY_TILES:
                continue
            # the tile places gives is not always one the bank tools count as a booth within 3 tiles: click what is there
            for target, option in ((str(place.get("name")), "Use-quickly"), ("Bank booth", "Use-quickly"), ("Banker", "Bank"), (str(place.get("name")), "Use"), (str(place.get("name")), "Open")):
                if self.s.call("bank").get("open"):
                    return
                self.s.call("interact", target=target, option=option, x=x, y=y)
            if self.s.call("bank").get("open"):
                return
        if near:
            self.note(f"no bank opened at {near[0].get('name')} {near[0]['x']},{near[0]['y']} or the two after it")

    def withdraw(self, item: str, amount: int, have: int = 0) -> dict[str, Any]:
        """bank_withdraw; when the backpack is full, the runner's own food goes into the bank first, then all but the
        step's own items."""
        r = self.do("bank_withdraw", item=item, amount=amount)
        short = steps.short_of(r.get("inventory"), item, have + amount)
        if short and "error" not in self.s.call("bank_deposit", item="Lobster"):
            r = self.do("bank_withdraw", item=item, amount=short)
            short = steps.short_of(r.get("inventory"), item, have + amount)
        if short:
            _, deposit = steps._action_calls({"bank": "deposit"}, None, [*(self.current[1].get("items") or []), "Coins"])
            self.s.call("bank_deposit", item="all but " + ", ".join(deposit[0][1]["keep"]))
            r = self.do("bank_withdraw", item=item, amount=short)
        return r

    def name_at(self, x: int | None, y: int | None, ident: int | None) -> str | None:
        """The object (or NPC) on a tile, for a click the server gives by id or tile alone."""
        seen = self.s.call("observe", radius=20, **({"all": True} if self.s.has("examine") else {}))
        near = seen.get("nearby") or {}
        rows_ = [r for kind in ("objects", "npcs") for r in near.get(kind) or []]
        hit = [r for r in rows_ if ident is not None and r.get("id") == ident] or [r for r in rows_ if (r.get("x"), r.get("y")) == (x, y)]
        if x is not None and y is not None:
            hit.sort(key=lambda r: max(abs(r.get("x", 0) - x), abs(r.get("y", 0) - y)))
        return f"{hit[0]['name']} ({hit[0]['id']})" if hit else None

    def fight(self, plan: steps.Plan, step: dict[str, Any]) -> None:
        """Stay in the fight until it is over: eat by rule, attack again while more must die."""
        while self.sheathed:
            self.s.call("inventory_option", item=self.sheathed.pop(0), option="Wield")
        f = plan.fight or {}
        if f.get("switch"):
            return self.switch(step)
        spell = next((args for tool, args in plan.calls if tool == "cast_spell"), None)
        if spell and f.get("npc"):
            return self.cast_until(spell, int(f.get("count") or 1), step)
        kills = 0
        if steps.appears(plan) and "combat" not in (self.s.status.get("busy") or []):
            self.s.call("interact", target=str(f["npc"]), option="Attack", maxTicks=SWING)  # what the step's action brought out is fought
        round_, fed = 0, True
        while round_ < FIGHT_ROUNDS:
            fighting = "combat" in (self.s.status.get("busy") or [])
            kinds = ["died", "kill", "dialogue"] if self.s.has("examine") else ["died", "dialogue"]
            # the click that starts a fight answers before the first swing: idle then is not the fight's end
            to_come = round_ == 0 and not fighting and self.s.has("examine")
            until = {} if to_come else {"until": {"idle": True}}
            waking = fed and (fighting or to_come)
            if waking:  # wake to eat, not only at the fight's end
                kinds, until = kinds + ["idle"], {"until": {"hitpoints_at_most": max(1, (self.s.status.get("maxHitpoints", 10) - 1) // 2)}}
            r = self.s.call("wait_event", kinds=kinds, maxTicks=150, **until)
            self.keep_praying()
            kills += sum(1 for e in r.get("events") or [] if e.get("kind") == "kill")
            hungry = waking and r.get("reason") == "condition"
            fed = self.eat()
            round_ += not (hungry and fed)  # a bite is no round of the fight
            if isinstance(r.get("open"), dict):
                self.talk(r, plan.dialogue, step)
            if "combat" in (self.s.status.get("busy") or []):
                continue
            more = kills and kills < int(f.get("count") or 1) and f.get("ends", "death") == "death"
            # what the step's action brought out may rise a few ticks after it (Swan Song's trolls): fought while any is near
            if f.get("npc") and (more or (steps.appears(plan) and self.foe_near(str(f["npc"])))):
                again = self.s.call("interact", target=str(f["npc"]), option="Attack", maxTicks=SWING)
                if "error" in again:
                    return
                continue
            return

    def cast_until(self, spell: dict[str, Any], count: int, step: dict[str, Any]) -> None:
        """A fight only spells win: the step's spell again and again (the first is cast), until the opponent is dead."""
        for _ in range(SWITCHES):
            r = self.s.call("wait_event", kinds=["died", "kill", "dialogue"], maxTicks=GLANCE)
            self.keep_praying()
            count -= sum(1 for e in r.get("events") or [] if e.get("kind") == "kill")
            if isinstance(r.get("open"), dict):
                self.talk(r, [], step)
            if count <= 0 or r.get("reason") == "event" and any(e.get("kind") == "died" for e in r.get("events") or []):
                return
            self.eat()
            if "error" in self.s.call("cast_spell", **spell):
                return

    def switch(self, step: dict[str, Any]) -> None:
        """A fight whose opponent turns its prayer to the last blow's style, or changes form: before each blow, the
        weapon, the prayer and the opponent quest_helper names."""
        held = praying = None
        for _ in range(SWITCHES):
            now = self.helper().get("step") or {}
            foe = now.get("fight") or {}
            if now.get("id") != step.get("id") or not foe.get("wield"):
                if praying:
                    self.s.call("prayer", name=praying, on=False)
                return
            self.eat()
            if foe.get("pray") != praying:
                praying = self.pray(foe["pray"]) if foe.get("pray") else None
            if foe["wield"] != held:  # an error says it is in hand already
                self.s.call("inventory_option", item=foe["wield"], option="Wield")
                held = foe["wield"]
            pause = GLANCE if foe.get("pray") else SWING
            if not foe.get("pray") or "combat" not in (self.s.status.get("busy") or []):
                self.s.call("interact", target=foe["npc"], option="Attack", maxTicks=pause, **{k: foe[k] for k in ("x", "y") if k in foe})
            r = self.s.call("wait_event", kinds=["died", "dialogue"], maxTicks=pause)
            if isinstance(r.get("open"), dict):
                self.talk(r, [], step)

    def pray(self, name: str) -> str | None:
        """The prayer on, a dose drunk first when no points are left for it; None when it stayed off."""
        for dose in (None, 4, 3, 2, 1):
            if dose and "error" in self.s.call("inventory_option", item=f"Super restore({dose})", option="Drink"):
                continue
            r = self.s.call("prayer", name=name, on=True)
            if r.get("on") and r.get("points", 1):  # on with no points left goes off at the next tick
                return name
        return None

    def keep_praying(self) -> None:
        """The fight's prayer, which the game turns off when its points run out, back on with a dose drunk."""
        if not self.kept or self.s.heard <= self.kept_heard:
            return
        new = list(self.s.messages)[-min(len(self.s.messages), self.s.heard - self.kept_heard):]
        self.kept_heard = self.s.heard
        if any("run out of prayer points" in m for m in new):
            self.kept = self.pray(self.kept)
            self.kept_heard = self.s.heard

    def foe_near(self, name: str) -> bool:
        npcs = (self.s.call("observe", radius=FOE_RADIUS).get("nearby") or {}).get("npcs") or []
        return any(str(n.get("name")).lower() == name.lower() for n in npcs)

    def loot(self, step: dict[str, Any]) -> None:
        """After a fight: pick up what the step is waiting to hold (its expect's `has`, its items not yet carried), as many
        as it waits for: an earlier kill's drop lying beside this one's is left where it lies."""
        want = {name.lower(): count for name, count in steps.waiting_for(step).items()}
        if not want:
            return
        self.s.call("wait_event", kinds=["died"], maxTicks=8)  # a drop lands when the death animation ends
        for item in ((self.s.call("observe", radius=6).get("nearby") or {}).get("items") or [])[:8]:
            name = str(item.get("name")).lower()
            if want.get(name, 0) > 0:
                want[name] -= int(item.get("count") or 1)
                self.s.call("interact", target=str(item["name"]), option="Take", x=item.get("x"), y=item.get("y"))

    def facts(self, cond: Any, helper: dict[str, Any]) -> dict[str, Any]:
        """What conditions.holds needs for this condition, from the tools the build has."""
        seen = self.s.call("observe", radius=15)
        facts: dict[str, Any] = {"stage": helper.get("stage"), "pos": self.s.pos, "dialogue": bool((seen.get("open") or {}).get("chatbox"))}
        if "error" not in seen:
            count = lambda rows_: by_id({n: sum(int(r.get("count") or 1) for r in rows_ if str(r.get("name")).lower() == n) for n in {str(r.get("name")).lower() for r in rows_}}, rows_)  # noqa: E731
            facts["worn"] = count(seen.get("equipment") or [])
            facts["carried"] = count((seen.get("inventory") or []) + (seen.get("equipment") or []))
            facts["npcs"] = [(str(n.get("name")), int(n.get("distance") or 0)) for n in (seen.get("nearby") or {}).get("npcs") or []]
        if conditions.reads(cond, "lacks"):
            bank = self.s.call("bank")
            if "error" not in bank:
                facts["bank"] = by_id({str(i.get("name")).lower(): int(i.get("count") or 1) for i in bank.get("items") or []}, bank.get("items") or [])
        want = conditions.wanted(cond)
        if any(want.values()) and self.s.has("vars"):
            got = self.s.call("vars", varbits=[int(v) for v in want["varbits"]], varps=[int(v) for v in want["varps"]], attributes=sorted(want["attributes"]))
            if "error" not in got:
                facts["vars"] = got
        return facts

    def make_room(self, messages: list[str]) -> None:
        """A pack the game says is full (a chest's map scrap) gets room: one of the lobsters the harness brought is dropped."""
        if any(words in m.lower() for m in messages for words in FULL_PACK):
            self.s.call("inventory_option", item="Lobster", option="Drop")

    def free_hands(self, messages: list[str]) -> None:
        """Something that needs both hands (Juna's tear-bowl, a nose to crawl through): weapon and shield go in the pack,
        and back on for the next fight."""
        if any("hands free" in m.lower() or "both of your hands" in m.lower() for m in messages):
            for e in self.s.call("observe", radius=0).get("equipment") or []:
                if e.get("slot") in (3, 5):
                    self.s.call("inventory_option", item=str(e["name"]), option="Remove")
                    self.sheathed.append(str(e["name"]))

    def restore_prayer(self, messages: list[str]) -> None:
        """Prayer the game says is too low for what the step does (a druidic spell): one carried prayer potion is drunk."""
        if any("enough prayer points" in m for m in messages):
            for dose in (4, 3, 2, 1):
                if "error" not in self.s.call("inventory_option", item=f"Prayer potion({dose})", option="Drink"):
                    return

    def after_death(self, before: int, now: int, died: int) -> str:
        """After an attempt: an account that died in it (`now` deaths past `before`) is put back at the step's saved start,
        what it carried with it, and tries again; `died` is the step's deaths so far. The reason the step fails, or ""."""
        if now <= before:
            return ""
        heard = list(self.s.messages)
        last = "; ".join(heard[:next((i for i, m in enumerate(heard) if "you are dead" in m), len(heard))][-2:]) or "no message before it"
        if died > DEATH_RELOADS:
            return f"the account died {died} times at this step (the last after: {last})"
        self.s.call("wait_event", kinds=["dialogue"], until={"idle": True}, maxTicks=20)  # the respawn lands first
        # a game's own safe death (a Fist of Guthix hunter sent to the arena's rim) keeps every worn piece; a real one keeps
        # three at most. Reloading after a safe one would log out of the game, which forfeits it: the step goes on instead
        now = self.s.call("observe", radius=0)
        pack = steps.pack(now.get("inventory"))
        if (self.worn and self.worn <= {str(e.get("item")) for e in now.get("equipment") or []}
                and all(pack.get(n, 0) >= c for n, c in self.held.items())):
            self.note(f"the account died ({last}) and kept all it wore; the step goes on from where it stands")
            return ""
        self.note(f"the account died ({last}); the step's start was loaded again")
        self.s.call("state_load", name=self.s.checkpoint)
        return ""

    def recheck(self, key: Any, after: dict[str, Any], expect: bool | None) -> tuple[dict[str, Any], bool | None]:
        """An expect read back as holding while quest_helper still showed the step: the change can land between the
        two reads (a game starting, a drop), so quest_helper is asked once more before the step is failed for it."""
        if expect is not True:
            return after, expect
        again = self.helper()
        return (again, None) if "error" not in again and steps.step_key(again) != key else (after, expect)

    def wear(self, step: dict[str, Any]) -> None:
        """The pieces the step wants worn that lie in the pack (quest_helper: `unworn`)."""
        for i in step.get("items") or []:
            if isinstance(i, dict) and i.get("status") == "unworn" and "error" in self.do("inventory_option", item=str(i["item"]), option="Wear"):
                self.do("inventory_option", item=str(i["item"]), option="Wield")

    def attempt(self, helper: dict[str, Any], step: dict[str, Any], plan: steps.Plan, again: bool = False) -> None:
        self.problem, self.spoken = "", []
        self.current = (plan.dialogue, step)
        if steps.is_game(step, self.guide.raw) and step.get("clicks"):  # on its panel already: the action would leave it
            return self.play(step)
        self.clear(plan, step)
        self.eat()
        self.wear(step)  # before any walk for food: a disguise is what keeps the guards off (the Black Knights' catacombs)
        if self.restock(plan, step):  # the step's own food may be among what came out: counted again, not fetched twice
            now = self.helper().get("step") or {}
            step = now if now.get("id") == step.get("id") else step
        banked = [i for i in step.get("items") or [] if i.get("status") == "bank"]
        if step.get("approximate"):  # no step names this state: what the guide's steps wait for may be in the bank
            banked += [i for i in (helper.get("requirements") or {}).get("items") or [] if i.get("status") == "bank"]
        if plan.at_bank or banked:  # audit step 1: an item in the bank is a withdrawal
            self.to_bank(plan, step)
            for i in banked if not plan.at_bank else []:
                self.withdraw(str(i["item"]), int(i.get("need") or 1) - int(i.get("have") or 0), int(i.get("have") or 0))
            self.wear(self.helper().get("step") or {})
        t = plan.target if plan.form != "familiar-special" else None  # the familiar goes to its target itself
        if t and t.get("x") is not None and not plan.at_bank:
            # a second try plans the walk even when the target is close: a wall may stand between ("I can't reach that")
            self.go(int(t["x"]), int(t["y"]), int(t.get("z") or 0), plan.exact, plan, step, near_enough=not again and bool(plan.calls))
        elif t and t.get("name") and plan.calls and not plan.at_bank:  # a thing with no tile (put there in play): look for it
            near = (self.s.call("observe", radius=40, **({"all": True} if self.s.has("examine") else {})).get("nearby") or {})
            spot = steps.nearest([r for kind in ("objects", "npcs", "items") for r in near.get(kind) or []], str(t["name"]))
            if spot and (spot.get("distance") or 99) > 3:
                self.go(int(spot["x"]), int(spot["y"]), int(spot.get("z", (self.s.pos or (0, 0, 0))[2])), False, plan, step, near_enough=False)
        r: dict[str, Any] = self.s.status
        prayer = ((plan.fight or {}).get("requires") or {}).get("prayer")  # the one the guide says the fight is not survived without
        if prayer:
            self.kept = self.pray(prayer) or prayer
            self.kept_heard = self.s.heard
        for tool, args in plan.calls:
            if tool == "click":
                if steps.turns_page(args):  # the book was read to its last page as it opened: a turn past it loses what it asks
                    continue
                if isinstance(args.get("tile"), list):  # [x, y, z], as the server names one in a game's own copy
                    args = {**args, "tile": dict(zip("xyz", args["tile"]))}
                if isinstance(args.get("from"), list):  # a stone is pushed away from where the account stands
                    self.go(*args["from"], True, plan, step)
                tile = args.get("tile") if isinstance(args.get("tile"), dict) else args
                if tile.get("x") is not None and self.s.pos:  # be there before naming what is on the tile
                    self.go(int(tile["x"]), int(tile["y"]), int(tile.get("z", self.s.pos[2])), False, plan, step)
                made = steps.click_call(args, self.name_at, self.item_name)
                if made is None:
                    self.note(f"a click the runner has no call for: {args}")
                    continue
                tool, args = made
                if args.get("x") is not None and self.s.pos:  # a click on something farther off than a click reaches
                    self.go(int(args["x"]), int(args["y"]), self.s.pos[2], False, plan, step)
            if tool == "hunt":  # the player the hint arrow is on
                hint = self.s.call("observe", radius=0).get("hintArrow") or {}
                if not hint.get("on"):
                    self.note("no hint arrow on a player to attack")
                    continue
                if hint.get("x") is not None:  # out of sight is out of reach: first to where the arrow points
                    self.go(int(hint["x"]), int(hint["y"]), int(hint.get("z") or 0), False, plan, step)
                tool, args = "player_option", {"target": str(hint["on"]), "option": "Attack"}
            if tool == "deposit":
                for worn in self.s.call("observe", radius=0).get("equipment") or []:
                    if str(worn.get("name")) not in args["keep"]:
                        self.do("inventory_option", item=str(worn["name"]), option="Remove")
                tool, args = "bank_deposit", {"item": "all but " + ", ".join(args["keep"]) if args["keep"] else "all"}
            r = self.withdraw(args["item"], args["amount"]) if tool == "bank_withdraw" else self.do(tool, **args)
            other = OTHER_OPTIONS.search(str(r.get("error", "")))
            if other and tool == "interact":  # a cupboard someone left open, or one still shut: the click that is there
                have, want = [o.strip() for o in other[2].split(",") if o.strip() != "Close"], str(args.get("option"))
                if want == "Search" and "Open" in have:
                    self.s.call("interact", **{**args, "option": "Open"})
                    r = self.do(tool, **args)
                elif want == "Open" and "Search" in have:
                    r = self.do(tool, **{**args, "option": "Search"})
                elif want == "Open" and len(have) == 1:  # opened already (a manhole, a trapdoor): its one way in
                    r = self.do(tool, **{**args, "option": have[0]})
                elif "Open" in have:  # a shut trapdoor or gate: its own option comes once it is open
                    self.s.call("interact", **{**args, "option": "Open"})
                    r = self.do(tool, **args)
            r = self.talk(r, plan.dialogue, step)
            for _ in range(steps.BOOK_PAGES):  # a book: read to its last page
                turn = steps.page_turn(r.get("open"))
                if turn is None or "error" in r:
                    break
                r = self.s.call(turn[0], **turn[1])
        if (r.get("open") or {}).get("interface") == steps.SHOP:  # a shop the step opened: buy what it is waiting to hold
            for item, count in steps.waiting_for(step).items():
                self.do("shop_buy", item=item, amount=count)
        if plan.fight or "combat" in (self.s.status.get("busy") or []):
            self.fight(plan, step)
            if prayer:
                self.s.call("prayer", name=prayer, on=False)
            self.kept = None
            self.loot(step)
        elif isinstance(r.get("open"), dict) and not self.problem:
            self.talk(r, plan.dialogue, step)
        if steps.is_game(step, self.guide.raw):
            self.play(step)

    def play(self, step: dict[str, Any]) -> None:
        """A game played on its own panel: press what quest_helper names next, until the step is past or nothing more is
        asked for (the panel opens, and its calls come, some ticks apart)."""
        quiet = 0
        while quiet < GAME_QUIET:
            now = self.helper().get("step") or {}
            if now.get("id") != step.get("id"):
                return
            clicks = now.get("clicks") or []
            for click in clicks:
                self.do("press_button", interface=click["interface"], component=click["component"])
            quiet = 0 if clicks else quiet + 1
            if not clicks:
                self.s.call("wait_event", kinds=["dialogue"], maxTicks=2)

    # ---- the loop ----

    def run(self) -> dict[str, Any]:
        t0 = time.time()
        helper: dict[str, Any] = {}
        result, reason = "fail", ""
        for _ in range(3):
            try:
                helper = self.stage()
                result, reason = self.loop(helper, helper.get("completions"), t0)
            except Stop as stop:
                result, reason = stop.result, stop.reason
            except Restarted:  # during set-up, where there is no saved state yet: stage the account again
                result, reason = "fail", "the world restarted during set-up, three times"
                continue
            break
        try:
            final = self.helper()
        except Restarted:
            final = {}
        self.s.logout()
        step = final.get("step") or {}
        row = rows.quest_row(
            self.guide.name, self.guide.slug, result, state=final.get("state"), stage=final.get("stage"), reason=reason,
            stalled_at=None if result == "pass" else {"id": step.get("id"), "n": step.get("n"), "of": step.get("of"), "stage": final.get("stage"), "text": step.get("text")},
            deaths=self.s.deaths, minutes=round((time.time() - t0) / 60, 1), ticks=self.ticks(t0), calls=self.s.calls,
            steps_passed=self.steps_passed, setup_dropped=self.dropped, player=self.s.player, **self.build(),
        )  # fmt: skip
        self.w.write(row)
        return row

    def build(self) -> dict[str, Any]:
        return {"build": self.world.get("build"), "preset": self.world.get("preset")}

    def ticks(self, since: float) -> int:
        return int((time.time() - since) * 1000 / self.tick_ms)

    def step_row(self, step: dict[str, Any], plan: steps.Plan, result: str, reason: str, stage_before: Any, stage_after: Any, attempts: int, since: float, calls_before: int, failed: bool = False) -> None:
        pos = self.s.pos or (None, None, None)
        tool, args = self.last_call if plan.form not in ("judgement", "none") else ("", {})
        self.w.write(rows.step_row(
            self.guide.name, step, stage_before=stage_before, stage_after=stage_after, form=plan.form, tool=tool, args=args,
            result=result, reason=reason, attempts=attempts, last_messages=list(self.s.messages)[-8:] + [f"said: {line}" for line in self.said] if failed else list(self.s.messages)[-3:],
            open=self.s.screen() if failed else self.s.status.get("open"), x=pos[0], y=pos[1], z=pos[2],
            ticks=self.ticks(since), calls=self.s.calls - calls_before, player=self.s.player, **self.build(),
        ))  # fmt: skip

    def loop(self, helper: dict[str, Any], base: Any, t0: float) -> tuple[str, str]:
        counted = self.guide.counter
        self.passed: dict[str, int] = {}
        while True:
            if helper.get("state") == "done" or (counted and base is not None and (helper.get("completions") or 0) > base):
                return "pass", ""
            step = helper.get("step")
            if not step:
                return "fail", f"quest_helper shows no step at stage {helper.get('stage')} (state {helper.get('state')})"
            key, stage_before = steps.step_key(helper), helper.get("stage")
            plan = steps.plan(step)
            since, calls_before, attempts, died = time.time(), self.s.calls, 0, 0
            self.last_call = ("", {})
            if plan.form in ("judgement", "none"):
                self.step_row(step, plan, "needs-judgement", plan.reason, stage_before, stage_before, 0, since, calls_before)
                return "not-scriptable", f"step {step.get('id')} ({step.get('n')}/{step.get('of')}): {plan.reason}"
            self.s.save(state_name(self.hold, self.guide.slug))
            seen = self.s.call("observe", radius=0)
            start = last = steps.pack(seen.get("inventory")) if step.get("expect") else {}
            self.worn = {str(i.get("item")) for i in seen.get("equipment") or []}
            self.held = steps.pack(seen.get("inventory"))
            if steps.needs_room(step, seen.get("inventory")):
                self.bank_for_room(plan, step)
            while True:
                attempts += 1
                deaths, heard = self.s.deaths, self.s.heard
                try:
                    self.attempt(helper, step, plan, again=attempts > 1)
                    new = list(self.s.messages)[-min(len(self.s.messages), self.s.heard - heard):] if self.s.heard > heard else []
                    self.make_room(new)
                    self.free_hands(new + self.spoken)
                    self.restore_prayer(new)
                    if self.s.deaths > deaths:
                        died += 1
                        lost = self.after_death(deaths, self.s.deaths, died)
                        if lost:
                            lost = "; ".join(x for x in [lost, self.problem] if x)
                            self.step_row(step, plan, "fail", lost, stage_before, stage_before, attempts, since, calls_before, failed=True)
                            return "fail", f"step {step.get('id')} ({step.get('n')}/{step.get('of')}): {lost}"
                    if "locked" in (self.s.status.get("busy") or []):  # a door walking the account through: judge it once it is free
                        self.s.call("wait_event", kinds=["dialogue"], until={"idle": True}, maxTicks=50)
                    after = self.helper()
                    if "error" in after:
                        return "fail", f"quest_helper: {after['error']}"
                    expect = conditions.holds(step["expect"], self.facts(step["expect"], after)) if step.get("expect") and steps.step_key(after) == key and after.get("state") != "done" else None
                    after, expect = self.recheck(key, after, expect)
                except Restarted:
                    attempts -= 1  # the account is back at this step's start: the attempt did not count
                    after = self.helper()
                    if steps.step_key(after) != key:
                        helper = after
                        break
                    continue
                if expect is False:  # dig until a talisman: a find does not spend a repeat; a full pack drops the junk
                    inventory = self.s.call("observe", radius=0).get("inventory")
                    found, junk = steps.finds(start, last, inventory, [*steps.waiting_for(step), *(str(i.get("item")) for i in step.get("items") or [] if isinstance(i, dict))])
                    attempts -= found
                    for item in junk:
                        self.s.call("inventory_option", item=item, option="Drop")
                    last = steps.pack(inventory)
                if counted and base is not None and (after.get("completions") or 0) > base:
                    verdict, why = "pass", ""
                else:
                    verdict, why = steps.judge(key, after, expect, attempts, steps.repeat_of(step, self.guide.raw))
                budget = steps.step_seconds({"repeat": steps.repeat_of(step, self.guide.raw)})
                if verdict == "again" and time.time() - since > budget:
                    verdict, why = "fail", f"the step did not change within {budget} s ({attempts} attempts)"
                if verdict == "again" and time.time() - t0 > self.minutes * 60:
                    verdict, why = "fail", f"the guide's {self.minutes:g} minute budget ran out"
                if verdict == "again":
                    # the step as served now: its clicks change as a puzzle is played, and its {attr:...} answers fill in
                    # once the quest draws them (Scabaras' sums: blank before the first talk)
                    step = after.get("step") or step
                    plan = steps.plan(step)
                    if steps.leg_dropped(attempts) and plan.leg:  # a leg that will not pass (a door already open): the route
                        # is a hint, and travel_to plans its own way to the step's target
                        plan = steps.plan({k: v for k, v in (after.get("step") or step).items() if k != "next"})
                    continue
                if verdict == "pass" and after.get("stage") != stage_before:
                    self.passed.clear()  # the quest moved on: a step met again is not the route going round
                if verdict == "pass" and not steps.repeat_of(step, self.guide.raw) and steps.goes_round(self.passed, key):  # a step written to repeat is not going round
                    verdict, why = "fail", f"the route goes round: this step and leg passed {steps.ROUND_PASSES} times with no stage change"
                if verdict == "pass":
                    self.steps_passed += 1
                    self.step_row(step, plan, "pass", "", stage_before, after.get("stage"), attempts, since, calls_before)
                    helper = after
                    break
                missing = [f"{i.get('item')} ({i.get('status')})" for i in step.get("items") or [] if i.get("ok") is False]
                why = "; ".join(x for x in [why, self.problem, f"items not carried: {missing}" if missing else ""] if x)
                self.step_row(step, plan, "fail", why, stage_before, after.get("stage"), attempts, since, calls_before, failed=True)
                return "fail", f"step {step.get('id')} ({step.get('n')}/{step.get('of')}): {why}"
            if time.time() - t0 > self.minutes * 60:
                return "fail", f"the guide's {self.minutes:g} minute budget ran out at step {(helper.get('step') or {}).get('id')}"
