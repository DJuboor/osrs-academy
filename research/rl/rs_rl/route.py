"""The legs of a bank-start boss loop timed on a world with the whole map: what a 2009 player's trip costs
outside the fight, walked by the agent tools (travel_to's planner, cast_spell, interact, the bank tools) on a fixtures
world reached by its /mcp endpoint, each leg's game ticks read from the world's tick counter.

Legs, for a God Wars general (rs_rl.hour charges them): `in` (the bank's kit on, Trollheim Teleport, the walk to the
dungeon, the rope, the walk to the general's stronghold: Zilyana's down the two roped rocks, Kree'arra's across the
pillar on a mithril grapple), `kc` (the killcount: the stronghold's followers killed until the door opens, Scaling's
count at the world's preset; ticks a kill are kept so another count can be charged), `door` (through the boss door),
`out` (a teleport to the bank's town and the walk to its booth) and `bank` (the kit withdrawn: one withdrawal a tick, as
a player clicks). The Kalphite Queen's way in is a ring of dueling to the Duel Arena, the run to the
Kalphite Lair's entrance west of the Shantay Pass, and its two tunnels each roped and climbed down (the 2009 wiki's
route; no killcount).

Run on the worlds' host (the endpoint and its token are there): python -m rs_rl.route --url http://localhost:7797/mcp
--token-file ~/osrs-academy/dev/data/academy/operator.token --boss graardor --out <dir>
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
import time
import urllib.request

log = logging.getLogger("rs_rl.route")


class Mcp:
    """The agent tools on a world, by JSON-RPC to its /mcp endpoint (the operator's token)."""

    def __init__(self, url: str, token: str):
        self.url, self.token, self.n, self.key = url, token, 0, None

    def call(self, tool: str, **args) -> dict:
        self.n += 1
        if self.key is not None:
            args.setdefault("key", self.key)
        body = json.dumps({"jsonrpc": "2.0", "id": self.n, "method": "tools/call", "params": {"name": tool, "arguments": args}}).encode()
        req = urllib.request.Request(self.url, body, {"Content-Type": "application/json", "Accept": "application/json, text/event-stream",
                                                       "X-Academy-Token": self.token})
        with urllib.request.urlopen(req, timeout=600) as r:
            text = r.read().decode()
        line = next(ln for ln in text.splitlines() if ln.startswith("data:")) if "data:" in text else text
        msg = json.loads(line.removeprefix("data:").strip())
        if "error" in msg:
            raise RuntimeError(f"{tool}: {msg['error']}")
        content = msg["result"]["content"][0]["text"]
        try:
            out = json.loads(content)
        except json.JSONDecodeError:
            out = {"text": content}
        if msg["result"].get("isError"):
            raise RuntimeError(f"{tool}: {content}")
        if tool not in ("world_info", "observe"):
            log.info("%s %s -> at %s,%s,%s hp %s %s %s", tool, {k: v for k, v in args.items() if k not in ("key", "player", "bank", "worn", "stats")},
                     out.get("x"), out.get("y"), out.get("z"), out.get("hitpoints"), out.get("result", ""), (out.get("messages") or [])[-2:])
        return out

    def tick(self) -> int:
        return int(self.call("world_info")["tick"])


# Where things are (2009 tiles): Castle Wars' bank chest (a ring of dueling's arrival); the God Wars Dungeon's hole
# north of Trollheim; outside each general's boss door; each general's followers (GodwarsMapzone.GodWarsFaction's ids).
CASTLE_WARS = (2443, 3083, 0)
HOLE = (2916, 3746, 0)
KC_TIMED = 10
KC_SPOT = {"graardor": (2852, 5332, 2), "kril": (2894, 5328, 2), "zilyana": (2915, 5268, 0), "kreearra": (2850, 5290, 2)}  # among each god's followers
DOOR_TICKS = 2  # through the boss door (handleAutowalkDoor)
LUMBRIDGE = (3222, 3218, 0)  # a death's respawn
LUMBRIDGE_BANK = (3208, 3220, 2)
WEAR_TICKS = 10  # the kit worn again after a death: a click an item
DOORS = {"graardor": (2862, 5357, 2), "kril": (2925, 5334, 2), "zilyana": (2909, 5265, 0), "kreearra": (2839, 5294, 2)}
FOLLOWERS = {"graardor": range(6268, 6284), "kril": range(6210, 6222), "zilyana": range(6254, 6260), "kreearra": range(6229, 6247)}
# Zilyana's way down: the two rocks a rope is tied to once an account (GodwarsMapzone's rope varbits; 70 Agility), each
# stood beside and climbed down
SARADOMIN_ROCKS = [(2912, 5300, 2), (2920, 5276, 1)]
# Kree'arra's way across: the pillar's north side (the eyrie is south of it), the mithril grapple fired from a crossbow (70 Ranged), the bolts back on
PILLAR = (2872, 5279, 2)
GRAPPLE = "9419"
# The Kalphite Lair: the entrance west of the Shantay Pass, the upper lair's tunnel down to the Queen, her lair's foot
KQ_ENTRANCE = (3229, 3109, 0)
KQ_TUNNEL = (3508, 9497, 2)
KQ_LAIR = (3508, 9493, 0)
# The Giant Mole: Falador Teleport, a molehill in Falador Park dug with a spade (a lit light source carried; the warning's
# go-on button), the drop into her lair and the walk to her central hole, where the fight starts
MOLEHILL = (2989, 3378, 0)
MOLE_LAIR = (1759, 5191, 0)
# The Chaos Elemental and the King Black Dragon: Ardougne Teleport and the deep-Wilderness lever behind Ardougne's castle
# (the 2009 wiki's way to the elemental) to the Deserted Keep; the elemental's ground, or the Lava Maze's ladder down to the
# poison spiders and their lever into the dragon's lair. Out is the walk to level 30 (WildernessZone: a glory reaches from
# there) and an amulet of glory to Edgeville and its bank; the dragon's lair is outside the Wilderness: the glory at once
ARDOUGNE_LEVER = (2561, 3311, 0)
CHAOS = (3263, 3915, 0)
CHAOS_GATE = (3225, 3905, 0)
KBD_LADDER = (3017, 3849, 0)
KBD_LEVER = (3067, 10253, 0)
KBD_LAIR = (2272, 4680, 0)
GLORY_LINE = 3755
EDGEVILLE_BANK = (3094, 3491, 0)
# The Corporeal Beast: a games necklace to his cave and its two passages (Summer's End done), each through its warning
CORP_PASSAGES = [(2917, 4382, 2), (2970, 4382, 2)]
CORP_LAIR = (2974, 4382, 2)
CORP_OUT = (2969, 4382, 2)  # the way out starts outside his passage: from inside, the real beast fought the walk (632, 881 ticks)
# The keep's way out north is a web, slashed (it can take a few tries) and walked through: the planner's own try gives up
# after 21 ticks and goes round by Ardougne, 900 ticks
KEEP_WEB = (3158, 3949, 0)
PAST_WEB = (3158, 3953, 0)
# The Dagannoth Kings: Camelot Teleport and the run to Rellekka's dock, Jarvald's boat (The Fremennik Trials done; his
# dialogue, its first options), the island's cave and the dungeon's first floor to its pressure-pad door, a pet rock on one
# pad and the player on the other (the 2009 solo way), the walk to the door-supports round the iron ladder down, the lower
# floors to the ladder down to the kings. The door-supports (a thrown axe or an arrow from outside) the tools do not get
# through: crossed by setup, counted as a weapon swap, a throw and the swap back (SUPPORT_TICKS)
JARVALD = (2620, 3685, 0)
WATERBIRTH_CAVE = (2523, 3740, 0)
PAD_ROCK = (2490, 10148, 0)
PAD = (2490, 10146, 0)
PAST_PAD = (2494, 10146, 0)
SUPPORTS = (2540, 10143, 0)
IRON_LADDER = (2545, 10143, 0)
KINGS_LADDER = (1912, 4367, 0)
DKS_LAIR = (2899, 4450, 0)
SUPPORT_TICKS = 6
STARTS = {"kq": KQ_LAIR, "mole": MOLE_LAIR, "chaos": CHAOS, "kbd": KBD_LAIR, "corp": CORP_LAIR, "dks": DKS_LAIR}
BOSSES = sorted([*DOORS, *STARTS])
# The kit a trip takes from the bank (Boss.kt's melee kit and a pack yak's pouches) by item id and count: the Bandos
# godsword, super attack, strength and defence, prayer potions, Saradomin brews, super restores, sharks, karambwans,
# pack yak pouches; and what is worn (Boss.MELEE_WORN)
KIT = [("11696", 1), ("2436", 1), ("2440", 1), ("2442", 1), ("2434", 5), ("6685", 3), ("3024", 2), ("385", 8), ("3144", 3), ("12093", 2)]
WORN = ["4151", "8850", "10828", "6585", "6570", "11724", "11726", "7462", "11732", "6737"]
# Kree'arra's: Boss.ARMADYL's worn set and its diamond bolts (e)
ARMADYL_WORN = ["9185", "11283", "11718", "6585", "10499", "11720", "11722", "7462", "2577", "6733"]
BOLTS = "9243"
# A god item of each faction the kit does not already carry (GodWarsFaction.isProtected: worn), as a 2009 tripper wears
# them so the other gods' followers leave the walk and the killcount alone: Zilyana's a Saradomin cape, Zamorak bracers
# and an Armadyl pendant (the Bandos armour covers Bandos); Kree'arra's a Saradomin cape, Zamorak bracers, Bandos boots
GODS = {"zilyana": {"6570": "2412", "7462": "10368", "6585": "87"}, "kreearra": {"10499": "2412", "7462": "10368", "2577": "11728"}}


class Leg:
    """A leg's game ticks, from the world's tick counter."""

    def __init__(self, m: Mcp, name: str, legs: dict):
        self.m, self.name, self.legs = m, name, legs

    def __enter__(self) -> "Leg":
        self.t = self.m.tick()
        return self

    def __exit__(self, *exc) -> None:
        self.legs[self.name] = self.m.tick() - self.t
        log.info("leg %s: %d ticks", self.name, self.legs[self.name])


def through_dialogue(m: Mcp, p: dict, r: dict, choose: str = "1", most: int = 20) -> dict:
    """A dialogue the last call opened answered: its first option where it asks (a warning's yes), else continued."""
    for _ in range(most):
        if r.get("result") == "budget" or "open" not in r:  # the call's budget ran out under attack: look again
            r = m.call("observe", **p, radius=1, kinds=["npcs"])
        o = r.get("open")
        if not isinstance(o, dict) or not (o.get("text") or o.get("options")):
            return r
        log.info("dialogue: %s", json.dumps(o)[:300])
        try:
            r = m.call("dialogue_choose", **p, option=choose) if o.get("options") else m.call("dialogue_continue", **p)
        except RuntimeError as x:  # it closed on its own (an item message's last page)
            if "no dialogue" not in str(x):
                raise
            return r
    return r


def eat(m: Mcp, p: dict) -> bool:
    """Eat the first carried item the game offers Eat on (observe's inventory with its options), whatever food it is."""
    food = next((i for i in m.call("observe", **p, radius=0, kinds=[]).get("inventory") or [] if "Eat" in (i.get("options") or [])), None)
    if food:
        m.call("inventory_option", **p, item=food["name"], option="Eat")
    return food is not None


def go(m: Mcp, p: dict, d: tuple[int, int, int], most: int = 30, exact: bool = False) -> dict:
    """travel_to [d], food eaten whenever a leg ends in danger (under half hitpoints), until it arrives."""
    r: dict = {}
    for _ in range(most):
        try:
            r = m.call("travel_to", **p, x=d[0], y=d[1], z=d[2], run=True, budgetTicks=2000, exact=exact)
        except RuntimeError as x:  # a teleport's arrival still locks the player
            if "locked" not in str(x):
                raise
            m.call("wait_event", **p, kinds=["arrived"], maxTicks=3)
            continue
        log.info("travel: %s %s", r.get("result"), r.get("reason"))
        if r.get("result") in ("arrived", "no_route"):
            return r
        if r.get("result") == "in_danger":
            eat(m, p)
    return r


def latency(m: Mcp, n: int = 6) -> float:
    """Game ticks one tool call's round trip takes on this world (back-to-back world_info calls): on a fast-ticking world
    a call's wait is ticks a player clicking at once would not lose."""
    ts = [m.tick() for _ in range(n)]
    return (ts[-1] - ts[0]) / (n - 1)


def kill_count(m: Mcp, p: dict, ids: range, want: int, max_ticks: int = 20000) -> tuple[int, float]:
    """Followers of [ids] not already fighting attacked one after another, nearest first, until [want] die to this player:
    the kills and the ticks a kill, each from the attack's click to its kill event less the tool calls' round trips (a
    player clicks the next at once)."""
    lag, t_start, kills, spent = latency(m), m.tick(), 0, 0.0
    while kills < want and m.tick() - t_start < max_ticks:
        near = m.call("observe", **p, radius=15, kinds=["npcs"])
        seen = near.get("seq")
        foes = [n for n in (near.get("nearby") or {}).get("npcs", []) if n.get("id") in ids and "Attack" in (n.get("options") or [])
                and not n.get("inCombat")]
        if not foes:
            m.call("wait_event", **p, kinds=["kill"], maxTicks=10)
            continue
        f = foes[0]
        t = m.tick()
        m.call("interact", **p, target=f"{f['name']} ({f['id']})", option="Attack", index=f.get("index"), maxTicks=5)
        r = m.call("wait_event", **p, kinds=["kill", "died"], since=seen, maxTicks=60)
        got = sum(1 for e in r.get("events", []) if e.get("kind") == "kill" and e.get("id") in ids)
        if got:
            kills += got
            spent += max(0.0, m.tick() - t - 3 * lag)  # the click (tick), interact's and wait_event's returns
        if any(e.get("kind") == "died" for e in r.get("events", [])):
            raise RuntimeError("died in the killcount")
        if near.get("hitpoints", 99) < 60:
            eat(m, p)
        if (near.get("prayer") or {}).get("points", 99) < 20:
            for dose in (1, 2, 3, 4):  # the emptiest potion first
                try:
                    m.call("inventory_option", **p, item=f"Prayer potion({dose})", option="Drink")
                    break
                except RuntimeError as x:
                    if "no \"Prayer potion" not in str(x):
                        raise
    log.info("killcount: %d kills, %.1f ticks a kill (a call's round trip %.1f ticks)", kills, spent / max(kills, 1), lag)
    return kills, spent / max(kills, 1)


def tie(m: Mcp, p: dict, target: str) -> None:
    """A rope tied to [target], unless this account's rope is on it already (its option is Climb-down then)."""
    try:
        m.call("interact", **p, target=target, option="Tie-rope")
    except RuntimeError as x:
        if "Climb-down" not in str(x):
            raise


def gwd_dungeon(m: Mcp, p: dict, boss: str) -> None:
    """From the dungeon's rope to outside [boss]'s door: the planner's crossings (Bandos' big door, the ice bridge), and
    Zilyana's two roped rocks and Kree'arra's grappled pillar, which the planner does not cross, clicked as a player does."""
    m.call("prayer", **p, name="Protect from melee")  # the followers' melee on the floors, as a tripper prays it
    if boss == "zilyana":
        for rock in SARADOMIN_ROCKS:
            go(m, p, rock)
            m.call("interact", **p, target="Rock", option="Climb-down")
            m.call("wait_event", **p, kinds=["arrived"], maxTicks=4)
    if boss == "kreearra":
        go(m, p, PILLAR)
        m.call("inventory_option", **p, item="Mith grapple", option="Wield")
        m.call("interact", **p, target="Pillar", option="Grapple")
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=8)
        m.call("inventory_option", **p, item="Diamond bolts (e)", option="Wield")
    go(m, p, DOORS[boss])


def kq_inbound(m: Mcp, p: dict, out: dict) -> None:
    """The Kalphite Queen's way in: a ring of dueling to the Duel Arena and the run to the lair's entrance (`surface`),
    then each of its two tunnels roped and climbed down, the upper lair walked between (`lair`)."""
    with Leg(m, "surface", out):
        through_dialogue(m, p, m.call("inventory_option", **p, item="Ring of duelling(8)", option="Rub"), choose="Al Kharid")
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=6)
        go(m, p, KQ_ENTRANCE)
    with Leg(m, "lair", out):
        m.call("prayer", **p, name="Protect from melee")  # the workers' and soldiers' melee in the upper lair
        for spot in (KQ_ENTRANCE, KQ_TUNNEL):
            go(m, p, spot)
            m.call("use_item", **p, item="Rope", target="Tunnel entrance")
            m.call("interact", **p, target="Tunnel entrance", option="Climb-down")
            m.call("wait_event", **p, kinds=["arrived"], maxTicks=4)
    out["inbound"] = out["surface"] + out["lair"]


def mole_inbound(m: Mcp, p: dict, out: dict) -> None:
    """The Giant Mole's way in: Falador Teleport and the run to a molehill (`surface`), the dig, the warning's button and
    the walk from where the hole drops to her central hole (`lair`)."""
    with Leg(m, "surface", out):
        m.call("cast_spell", **p, spell="Falador Teleport")
        go(m, p, MOLEHILL, exact=True)
    with Leg(m, "lair", out):
        m.call("inventory_option", **p, item="Spade", option="Dig")
        m.call("press_button", **p, interface=568, component=17)
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=4)
        go(m, p, MOLE_LAIR)
    out["inbound"] = out["surface"] + out["lair"]


def lever(m: Mcp, p: dict, out: dict) -> None:
    """Ardougne Teleport, the run to the Wilderness lever and its pull to the Deserted Keep (`surface`)."""
    with Leg(m, "surface", out):
        m.call("cast_spell", **p, spell="Ardougne Teleport")
        go(m, p, ARDOUGNE_LEVER)
        through_dialogue(m, p, m.call("interact", **p, target="Lever", option="Pull"))
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=8)


def web(m: Mcp, p: dict) -> None:
    """Out of the Deserted Keep north: its web slashed until it parts, then walked through."""
    go(m, p, KEEP_WEB)
    for _ in range(10):
        try:
            r = m.call("interact", **p, target="Web", option="Slash")
        except RuntimeError as x:  # slashed already (a web grows back in a while)
            if "Nothing named" not in str(x):
                raise
            break
        if any("slash the web apart" in t for t in r.get("messages") or []):
            break
    m.call("walk_to", **p, x=PAST_WEB[0], y=PAST_WEB[1], z=PAST_WEB[2])


def dks_inbound(m: Mcp, p: dict, out: dict) -> None:
    """The Dagannoth Kings' way in: Camelot Teleport and the run to Jarvald, his boat (`surface`); the island's cave, the
    first floor to the pressure-pad door and through it to the door-supports (`island`); the supports (counted), the iron
    ladder, the lower floors and the ladder down to the kings (`dungeon`)."""
    with Leg(m, "surface", out):
        m.call("cast_spell", **p, spell="Camelot Teleport")
        go(m, p, JARVALD)
        through_dialogue(m, p, m.call("interact", **p, target="Jarvald", option="Talk-to"), most=30)
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=10)
        through_dialogue(m, p, m.call("observe", **p, radius=1, kinds=["npcs"]))  # "The ship arrives at Waterbirth Island."
    with Leg(m, "island", out):
        go(m, p, WATERBIRTH_CAVE)
        m.call("interact", **p, target="Cave entrance", option="Enter", x=2519, y=3738)
        m.call("press_button", **p, interface=574, component=17)
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=4)
        m.call("prayer", **p, name="Protect from melee")
        go(m, p, PAD_ROCK, exact=True)
        m.call("inventory_option", **p, item="Pet rock", option="Drop")
        go(m, p, PAD, exact=True)
        m.call("interact", **p, target="Door", option="Open", x=PAD[0] + 1, y=PAD[1])
        m.call("walk_to", **p, x=PAST_PAD[0], y=PAST_PAD[1], z=PAST_PAD[2])
        go(m, p, SUPPORTS)
    m.call("setup", **p, x=IRON_LADDER[0], y=IRON_LADDER[1], z=IRON_LADDER[2])
    with Leg(m, "dungeon", out):
        m.call("interact", **p, target="Iron ladder", option="Climb-down")
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=4)
        go(m, p, KINGS_LADDER)
        m.call("interact", **p, target="Ladder", option="Climb-down", x=KINGS_LADDER[0] - 1, y=KINGS_LADDER[1])
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=4)
    out["supports"] = SUPPORT_TICKS
    out["inbound"] = out["surface"] + out["island"] + SUPPORT_TICKS + out["dungeon"]


def chaos_inbound(m: Mcp, p: dict, out: dict) -> None:
    """The Chaos Elemental's way in: the lever to the Deserted Keep, the walk east to its ground (`wild`)."""
    lever(m, p, out)
    with Leg(m, "wild", out):
        m.call("prayer", **p, name="Protect from melee")
        web(m, p)
        go(m, p, CHAOS)
    out["inbound"] = out["surface"] + out["wild"]


def kbd_inbound(m: Mcp, p: dict, out: dict) -> None:
    """The King Black Dragon's way in: the lever to the Deserted Keep, the walk through the Lava Maze to its ladder
    (`wild`), the ladder down, the poison spiders' room and its lever into the lair (`lair`)."""
    lever(m, p, out)
    with Leg(m, "wild", out):
        m.call("prayer", **p, name="Protect from melee")
        web(m, p)
        go(m, p, KBD_LADDER)
    with Leg(m, "lair", out):
        m.call("interact", **p, target="Ladder", option="Climb-down", x=KBD_LADDER[0], y=KBD_LADDER[1])
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=4)
        go(m, p, KBD_LEVER)
        m.call("interact", **p, target="Lever", option="Pull")
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=8)
    out["inbound"] = out["surface"] + out["wild"] + out["lair"]


def corp_inbound(m: Mcp, p: dict, out: dict) -> None:
    """The Corporeal Beast's way in: a games necklace to his cave (`surface`), the walk through its two passages, each
    warning's go-on button pressed (`cave`)."""
    with Leg(m, "surface", out):
        m.call("inventory_option", **p, item="Games necklace(8)", option="Rub")
        through_dialogue(m, p, m.call("dialogue_choose", **p, option="More"), choose="Corporeal")  # its second page
        m.call("wait_event", **p, kinds=["arrived"], maxTicks=6)
    with Leg(m, "cave", out):
        for spot in CORP_PASSAGES:
            go(m, p, spot)
            m.call("interact", **p, target="Passage", option="Go-through", x=spot[0] + 1, y=spot[1])
            m.call("press_button", **p, interface=650, component=17)
    out["inbound"] = out["surface"] + out["cave"]


INBOUND = {"kq": kq_inbound, "mole": mole_inbound, "chaos": chaos_inbound, "kbd": kbd_inbound, "corp": corp_inbound, "dks": dks_inbound}


def legs(m: Mcp, boss: str, player: str) -> dict:
    """One trip's legs outside the fight for [boss], each in game ticks: walked where travel_to's planner reaches (the
    bank, Trollheim to the dungeon's hole, its floors from the rope to the general's door, the Kalphite Lair, the way out,
    a death's way to a bank), the killcount at the rate its followers die in the stronghold."""
    r = m.call("login", username=player, password=player + "pw")
    m.key = r.get("key")
    p = {"player": player}
    stats = {s: 99 for s in ["Attack", "Strength", "Defence", "Hitpoints", "Prayer", "Ranged", "Magic", "Agility", "Summoning", "Slayer"]}
    gods = GODS.get(boss, {})
    worn = [{"item": gods.get(w, w)} for w in (ARMADYL_WORN if boss == "kreearra" else WORN)]
    worn += [{"item": BOLTS, "count": 300}] if boss == "kreearra" else []
    gwd = boss in DOORS
    m.call("setup", **p, stats=stats, quests={"Eadgar's Ruse": 100, "Death Plateau": 100, "Troll Stronghold": 100, "Plague City": 100,
                                              "Summer's End": 100, "The Fremennik Trials": 100}, worn=worn, attributes={"/save:Ardougne:teleport": True},
           inventory=[{"item": "Rope", "count": 3}],
           bank=[{"item": n, "count": c * 4} for n, c in KIT] + [{"item": "Law rune", "count": 40}, {"item": "Fire rune", "count": 40}],
           x=HOLE[0] - 1, y=HOLE[1], z=HOLE[2], runEnergy=100)
    if boss == "dks":  # untimed, once an account: Jarvald told of the hunt (his varp), the boat's first trip sailed
        m.call("setup", **p, x=JARVALD[0], y=JARVALD[1], z=JARVALD[2])
        through_dialogue(m, p, m.call("interact", **p, target="Jarvald", option="Talk-to"), most=40)
    if gwd:
        # untimed, once an account (a regular tripper has done it): the dying knight's scroll and the rope tied at the hole
        # (the thrower trolls' hits close his dialogue: talked to until its varbit is set), and Zilyana's two rocks roped
        m.call("prayer", **p, name="Protect from missiles")
        for _ in range(6):
            if m.call("vars", **p, varbits=[3936]).get("varbits", {}).get("3936"):
                break
            m.call("interact", **p, target="Knight", option="Talk-to")
            for _ in range(5):  # his four pages, continued whatever the reply shows
                try:
                    m.call("dialogue_continue", **p)
                except RuntimeError:
                    break
        tie(m, p, "Hole")
        log.info("knight and rope: %s", m.call("vars", **p, varbits=[3932, 3936]).get("varbits"))
        if boss == "zilyana":
            for rock in SARADOMIN_ROCKS:
                m.call("setup", **p, x=rock[0], y=rock[1], z=rock[2])
                tie(m, p, "Rock")
    pack = [{"item": "Law rune", "count": 2}, {"item": "Fire rune", "count": 2}, {"item": "Ring of duelling(8)", "count": 1}, {"item": "2347", "count": 1}]
    if boss == "kreearra":
        pack.append({"item": GRAPPLE, "count": 1})
    if boss == "kq":
        pack += [{"item": "Rope", "count": 2}, {"item": "Shantay pass", "count": 1}, {"item": "Coins", "count": 100}]
    if boss == "mole":
        pack += [{"item": "Spade", "count": 1}, {"item": "Lit torch", "count": 1}, {"item": "Air rune", "count": 3}, {"item": "Water rune", "count": 1}]
    if boss in ("chaos", "kbd"):
        pack += [{"item": "Water rune", "count": 2}, {"item": "Amulet of glory(4)", "count": 1}]
    if boss == "corp":
        pack.append({"item": "Games necklace(8)", "count": 1})
    if boss == "dks":
        pack += [{"item": "Air rune", "count": 5}, {"item": "Pet rock", "count": 1}]
    m.call("setup", **p, x=CASTLE_WARS[0], y=CASTLE_WARS[1], z=CASTLE_WARS[2], runEnergy=100, hitpoints=99, prayerPoints=99, inventory=pack)
    out: dict = {"boss": boss}
    with Leg(m, "bank", out):
        for n, c in KIT:
            m.call("bank_withdraw", **p, item=n, amount=c)
        m.call("close_interface", **p)
    if not gwd:
        INBOUND[boss](m, p, out)
        out.setdefault("door", 0)  # the fight starts where the way in ends
        # the way out from the Chaos Elemental starts inside its ground's gate: from beside the real one, its disarm and
        # teleports drove the timed walk (452 ticks, the glory knocked out of the pack)
        there = {"chaos": CHAOS_GATE, "corp": CORP_OUT}.get(boss, STARTS[boss])
    else:
        with Leg(m, "surface", out):
            m.call("cast_spell", **p, spell="Trollheim Teleport")
            m.call("prayer", **p, name="Protect from missiles")
            go(m, p, HOLE)
            m.call("prayer", **p, name="Protect from missiles", on=False)
            for _ in range(3):  # the knight's call can open on the climb (his dialogue cut short by the trolls): climbed again
                through_dialogue(m, p, m.call("interact", **p, target="Hole", option="Climb-down"))
                if m.call("wait_event", **p, kinds=["arrived"], maxTicks=4).get("z") == 2:
                    break
        with Leg(m, "dungeon", out):
            gwd_dungeon(m, p, boss)
        # the killcount: [KC_TIMED] followers killed among them and timed; a 2009 door asks 40 (rs_rl.hour charges 40 at this rate)
        m.call("setup", **p, x=KC_SPOT[boss][0], y=KC_SPOT[boss][1], z=KC_SPOT[boss][2], hitpoints=99, prayerPoints=99,
               inventory=[{"item": "385", "count": 20}, {"item": "2434", "count": 4}])
        m.call("prayer", **p, name="Protect from missiles" if boss == "kreearra" else "Protect from melee")  # the aviansies range
        kills, a_kill = kill_count(m, p, FOLLOWERS[boss], KC_TIMED)
        out |= {"kc_kills": kills, "kc_ticks_a_kill": round(a_kill, 1)}
        out["door"] = DOOR_TICKS
        out["inbound"] = out["surface"] + out["dungeon"] + round(40 * out["kc_ticks_a_kill"]) + out["door"]
        there = (DOORS[boss][0] + 3, DOORS[boss][1], DOORS[boss][2])
    m.call("setup", **p, x=there[0], y=there[1], z=there[2],
           inventory=[{"item": "Ring of duelling(8)", "count": 1}, {"item": "Amulet of glory(4)", "count": 1}])
    with Leg(m, "out", out):
        if boss in ("chaos", "kbd"):
            if boss == "chaos":
                go(m, p, (there[0], GLORY_LINE, 0))
            through_dialogue(m, p, m.call("inventory_option", **p, item="Amulet of glory(4)", option="Rub"), choose="Edgeville")
            m.call("wait_event", **p, kinds=["arrived"], maxTicks=6)
            go(m, p, EDGEVILLE_BANK)
        else:
            through_dialogue(m, p, m.call("inventory_option", **p, item="Ring of duelling(8)", option="Rub"), choose="Castle Wars")
            m.call("wait_event", **p, kinds=["arrived"], maxTicks=6)
            go(m, p, CASTLE_WARS)
    m.call("setup", **p, x=LUMBRIDGE[0], y=LUMBRIDGE[1], z=LUMBRIDGE[2])
    with Leg(m, "respawn", out):
        go(m, p, LUMBRIDGE_BANK)
    out["death"] = out["respawn"] + out["bank"] + WEAR_TICKS
    m.call("logout", **p)
    return out


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--url", default="http://localhost:7797/mcp")
    ap.add_argument("--token-file", type=pathlib.Path, required=True)
    ap.add_argument("--player", default="rlroute")
    ap.add_argument("--boss", default="graardor", choices=BOSSES)
    ap.add_argument("--out", type=pathlib.Path, default=pathlib.Path("out"))
    ap.add_argument("--step", default=None, help="one probe: a tool name and its JSON arguments (TOOL:{...}); prints the reply")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    m = Mcp(args.url, args.token_file.expanduser().read_text().strip())
    if args.step:
        tool, _, a = args.step.partition(":")
        print(json.dumps(m.call(tool, **(json.loads(a) if a else {})), indent=1)[:4000])
        return
    t0 = time.perf_counter()
    out = legs(m, args.boss, args.player)
    args.out.mkdir(parents=True, exist_ok=True)
    with open(args.out / "legs.jsonl", "a") as f:
        f.write(json.dumps(out | {"wall_s": round(time.perf_counter() - t0)}) + "\n")
    print(json.dumps(out))


if __name__ == "__main__":
    main()
