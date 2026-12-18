"""The entity space: one observation and one action space for every fight (duels, the boss
trips, seats and hours, the survival fights: Jad, the late Fight Cave, the Corporeal Beast), so one policy plays them
all, routed by what it sees rather than by a task label.

An observation is a set of tokens, each with its type: the player itself (`self`), each other fighter (`actor`: the
duel's opponent, a boss and its bodyguards, the Fight Cave's monsters, the beast and his core; slot 0 is the one the
fight is about), each supply it carries (`item`:
food, karambwans, each potion kind), the fight's context (`area`: the duel's kit and opponent model, the boss's
identity) and what it has chosen that has not landed yet (`pending`, under a person's reaction time). A token's
features are the union, by column name, of what each source space says about that kind of thing (a duel's `self` and a
boss fight's `self` share hitpoints, prayer, the clocks, the protections, the incoming hit...), zero where a source has
no such column. Built from the contract's column names, so it follows the server's spaces without a copy.

The actions are the union of both spaces' heads, sampled in this order: attack (none, ice or blood barrage, the
ranged set, the melee set, the godsword's, claws', maul's, dagger's or bow's special; 12-02's arms: the other Ancient
and the standard book's spells, the other specials), target (none, or a pointer to
an actor token), overhead (keep, protect from magic, missiles, melee, Smite, off), boost (keep, on, off), potion by
kind, food (none, food, karambwan, both), move (none, next to, under, farcast, diagonal to the target; the chamber's
corner, away from the boss, the door), farcast's distance, then boss_trip's familiar and inventory, the seat's leave (a
teleport out) and pvm_survival's step (two tiles toward a compass point), then the tile head (R30: one tile; the seat's and the
Fight Cave's, shut unless a run opens it), the set head (R30 (c): keep, the kit's main set, its second set; the seat's,
shut unless a run asks for the switch) and the venge head (R31: none, cast Vengeance; duel_macro's, shut unless a run
opens it), then Stealing Creation's goto, errand and make heads (R21; shut for every other space). A source's masks close what it lacks; an
action maps back to the source's heads one to one, so the worlds serve the spaces they always did (duel_macro,
boss_pvm1, boss_trip, boss_seat, boss_seat_hour, pvm_survival, pvm_inferno). pvm_survival eats or drinks one thing a step: a union
draw of both food and a potion sends the food.

A fighter or a supply is a token, not a block of per-boss columns: a new space whose NPCs and kit name their
stats, styles and max hits as these do lands in the same tokens with no new head (the target is a pointer over the
actor tokens); a column is one kind's only where its source names a kind (the Fight Cave's one-hot).

The union only grows by appending (columns after the old ones, actor tokens after the old slots, heads last), so a net
trained on a narrower union widens into it (rs_rl.moe.widen) and plays as it did until the new inputs move.

The source spaces are mapped here rather than on the server: every column and head they serve is named in the
contract, the mapping is a pure function of those names, and the worlds and jars other runs use stay as they are.
"""
from __future__ import annotations

import numpy as np

# A space's rows hold BASE actor tokens, or one for each other fighter it shows where that is more (the team games show
# every other player: Castle Wars its focus and 49 others); ACTORS is the most any space has, the target head's pointer
# slots. A row is laid out for its own space's count (layout), so a duel or a boss pays for eight; rows of several
# spaces in one batch are padded to the most among them (pad). CAP: the reaction delay's cap (duel-macro-mixed-1's)
BASE, ACTORS, CAP = 8, 50, 3
ITEM_KINDS = ("food", "combo", "brew", "restore", "super_attack", "super_strength", "super_defence", "ranging", "prayer", "antipoison")
# R30 (d) appended the duel's tank (its build's defensive set on, no attack) and the granite maul's special twice in one
# tick; the duel's dark bow special is spec_bow
# 12-02's arms appended duel_macro's mage 3-15 (ice and blood blitz, burst, rush; strike, bolt, blast, wave; bind, snare,
# entangle) and melee 7-13 (the dragon longsword's, Bandos and Saradomin godswords', plain dragon dagger's, dragon mace's,
# dragon scimitar's and whip's specials), each one option here
ARMS_MAGE = ("magic_ice_blitz", "magic_blood_blitz", "magic_ice_burst", "magic_blood_burst", "magic_ice_rush", "magic_blood_rush", "magic_strike",
             "magic_bolt", "magic_blast", "magic_wave", "magic_bind", "magic_snare", "magic_entangle")
ARMS_SPECS = ("spec_longsword", "spec_bandos", "spec_saradomin", "spec_dragon_dagger", "spec_mace", "spec_scimitar", "spec_whip")
# then duel_macro's melee 14-29: the special of gear set 1-4's own weapon, of item 1-12 (each right after ARMS_SPECS, as there)
ARMS_EVERY = tuple(f"spec_set{k}" for k in range(1, 5)) + tuple(f"spec_item{k}" for k in range(1, 13))
ATTACKS = ("none", "magic_ice", "magic_blood", "ranged", "melee", "spec_godsword", "spec_claws", "spec_maul", "spec_dagger", "spec_bow",
           "tank", "spec_maul_twice") + ARMS_MAGE + ARMS_SPECS + ARMS_EVERY
MAGE0, SPEC0 = ATTACKS.index(ARMS_MAGE[0]), ATTACKS.index(ARMS_SPECS[0])  # mage option 3's and melee option 7's
OVERHEADS = ("keep", "magic", "missiles", "melee", "smite", "off")
POTIONS = ("none",) + ITEM_KINDS[2:]
MOVES = ("none", "adjacent", "under", "farcast", "diagonal", "corner", "away", "door")
FAMILIAR = ("none", "special", "summon", "withdraw_shark", "withdraw_prayer", "withdraw_brew", "withdraw_restore")
INVENTORY = ("none", "drop_vial", "take_supply", "take_loot")
STEPS = ("none", "n", "ne", "e", "se", "s", "sw", "w", "nw")  # pvm_survival's move: two tiles that way
TILES = STEPS  # R30's tile head (the seat's and the Fight Cave's): one tile that way, platform.rl.Terrain
SETS = ("keep", "main", "second")  # R30 (c)'s set head (the seat's): the set the attack head's main option wields
VENGE = ("none", "cast")  # R31's venge head (duel_macro's): Vengeance
# R21's Stealing Creation heads (the pvp_xsteal kind's, shut for every other): where to go (the focus, the nearest deposit of a
# class, a kiln, the base's deposit table, its force field's front, clay or arrows on the ground, a fog bank, a rift or wall,
# an altar, a barrier ring, a standing barrier), the game's errand there (the take tables', the fog's Enter, the crossings,
# the altar, a barrier's build, repair, door and attack, pickpocketing among them) and what to shape at a kiln (each a
# source head of its own: rs_rl.fast's tables read a source head off two union heads at most). Each only grows at its end.
GOTO = ("none", "focus", "deposit1", "deposit2", "deposit3", "deposit4", "deposit5", "kiln", "table", "field", "ground",
        "fog", "obstacle", "altar", "ring", "barrier")
ERRAND = ("none", "gather", "deposit_kit", "deposit_all", "eat", "drink", "take", "wear", "pass",
          "deposit_clay", "deposit_tools") + tuple(f"take_{t}" for t in ("clay", "barrier", "tool", "melee_weapon", "melee_armour", "bow", "ranger_armour",
                                                                       "mage_weapon", "mage_armour", "potion", "food")) + \
         ("enter_fog", "cross", "pray", "build", "repair", "go_through", "attack_barrier", "pickpocket") + \
         ("summon", "store", "scroll", "attack_familiar", "withdraw")  # the clay familiars (Sc.SUMMON..): a pouch summoned, its clay stored, its scroll, an enemy's attacked, its load taken back
MAKE = ("none", "scimitar", "warhammer", "dagger", "bow", "arrows", "staff", "elemental", "catalytic", "helm", "platebody", "platelegs", "coif",
        "leather_body", "chaps", "hat", "robe_top", "robe_bottom", "food", "potion", "pickaxe", "hatchet", "harpoon", "net", "barrier", "pouch", "scroll")
# boss_trip's two heads, then the seat's leave and pvm_survival's step come last, so the heads before them (and a net
# trained without them) keep their places
HEADS = [("attack", len(ATTACKS)), ("target", 1 + ACTORS), ("overhead", len(OVERHEADS)), ("boost", 3), ("potion", len(POTIONS)),
         ("food", 4), ("move", len(MOVES)), ("farcast", 7), ("familiar", len(FAMILIAR)), ("inventory", len(INVENTORY)),
         ("leave", 2), ("step", len(STEPS)), ("tile", len(TILES)), ("set", len(SETS)), ("venge", len(VENGE)), ("goto", len(GOTO)), ("errand", len(ERRAND)), ("make", len(MAKE))]
SIZES = [n for _, n in HEADS]
NAMES = [h for h, _ in HEADS]
# Each head's options by name, saved in an ego net's config (Entity.names) so a later union with more heads or options
# widens it by name (rs_rl.ego.widen)
OPTIONS = {"attack": ATTACKS, "target": ("none",) + tuple(f"actor{k}" for k in range(ACTORS)), "overhead": OVERHEADS, "boost": ("keep", "on", "off"),
           "potion": POTIONS, "food": ("none", "food", "karambwan", "both"), "move": MOVES, "farcast": tuple(f"tiles{k}" for k in range(7)),
           "familiar": FAMILIAR, "inventory": INVENTORY, "leave": ("stay", "leave"), "step": STEPS, "tile": TILES, "set": SETS, "venge": VENGE,
           "goto": GOTO, "errand": ERRAND, "make": MAKE}
assert [len(OPTIONS[h]) for h in NAMES] == SIZES
# Dependencies (nets.dependencies' rows: head, option, all (1) or none (0), on head, on option): a target exactly when
# there is an attack; a farcast distance exactly when the move is farcast.
DEPS = sorted([[1, 0, 1, 0, 0]] + [[1, k, 0, 0, 0] for k in range(1, 1 + ACTORS)] + [[7, 0, 0, 6, 3]] + [[7, k, 1, 6, 3] for k in range(1, 7)])
# The acts a walk on the same tick undoes: the kernel acts first and walks after, and a walk stops what the seat was doing
# (Stealing Creation's gather, its barrier bash, a familiar's attack and its fight head's attack or cast, which a walk's
# tick never sends; Castle Wars' door break, its dig or collapse and its barricade hack). STAYS[k][errand, make] and
# STAY_ATTACKS[k][attack] say whether the act the heads resolve to in kind k (STAY_KIND; 0 every other) is one of them
# (staying): on such a tick the walk heads (WALKS) resolve to none and drop out of the policy's log probability and
# entropy (moe.Heads), so the walk that would cancel it is neither sent nor trained. Only a learned policy's draws are
# settled so (its trainer's and its Bench player's); a bot's source actions go as it wrote them.
WALKS = (NAMES.index("step"), NAMES.index("goto"))
STAY_KIND = {"pvp_xsteal": 1, "pvp_xcastle": 2}
STAYS = np.zeros((3, len(ERRAND), len(MAKE)), bool)
STAYS[1, [ERRAND.index(e) for e in ("gather", "attack_barrier", "attack_familiar")]] = True
STAYS[2, 4] = True  # Castle Wars' act 4 (CW_ERRAND), the enemy's large door, whatever the make head says
STAYS[2, 0, [3, 11]] = True  # its acts 11 and 19 (CW_MAKE), a pickaxe's dig and the enemy barricade's hack, the errand head none
# The spaces with a goto head (a walk to a named place, many ticks long): a learned policy's walk there is held while
# it goes on (moe.Hold), its source head that carries the walk shut to none, read by the seat's position and hitpoints
HOLDS = {"pvp_xsteal": ("go", ("self", "x"), ("self", "y"), ("self", "hitpoints")),
         "pvp_xcastle": ("walk", ("castlewars", "x"), ("castlewars", "y"), ("self", "hitpoints"))}
STAY_ATTACKS = np.zeros((3, len(ATTACKS)), bool)
STAY_ATTACKS[1, [ATTACKS.index("melee"), ATTACKS.index("magic_ice")]] = True  # Stealing Creation's fight head (Source.to_source)


def staying(stays, attacks, kinds, a):
    """Whether each row of union actions [a] (numpy or torch) stays in its kind [kinds], by the tables [stays] (STAYS) and
    [attacks] (STAY_ATTACKS) as arrays of [a]'s own library."""
    return stays[kinds, a[:, NAMES.index("errand")], a[:, NAMES.index("make")]] | attacks[kinds, a[:, NAMES.index("attack")]]




def tokens_of(actors: int) -> list[str]:
    """The tokens of a row with [actors] actor tokens, in their order."""
    return ["self"] + ["actor"] * actors + ["item"] * len(ITEM_KINDS) + ["area", "pending"]


TOKENS = tokens_of(ACTORS)  # the most tokens a row has
PENDING = CAP + 1 + CAP * sum(SIZES)


def layout(widths: dict[str, int], actors: int = ACTORS) -> list[tuple[str, int]]:
    """A flat row's parts (rs_rl.unified.to_flat's order) for [actors] actor tokens: each token type's features, then
    which tokens are present."""
    return [("self", widths["self"]), ("actor", actors * widths["actor"]), ("item", len(ITEM_KINDS) * widths["item"]),
            ("area", widths["area"]), ("pending", widths["pending"]), ("present", len(tokens_of(actors)))]


def actors_of(widths: dict[str, int], width: int) -> int:
    """The actor tokens of a flat row [width] wide."""
    rest = sum(w for _, w in layout(widths, 0))
    n, left = divmod(width - rest, widths["actor"] + 1)
    if left or n < 0:
        raise ValueError(f"a flat row of {width} is no layout of {widths}")
    return n


def pad(x, widths: dict[str, int], actors: int):
    """Flat rows [x] (numpy or torch) laid out for [actors] actor tokens: an added slot's columns zero, not present."""
    have = actors_of(widths, x.shape[1])
    if have == actors:
        return x
    if have > actors:
        raise ValueError(f"rows with {have} actor tokens do not fit {actors}")
    s, a, more = widths["self"], widths["actor"], actors - have
    end = sum(w for _, w in layout(widths, have)[:-1])  # the present block's start
    parts = [x[:, :s + have * a], None, x[:, s + have * a:end + 1 + have], None, x[:, end + 1 + have:]]
    if isinstance(x, np.ndarray):
        parts[1], parts[3] = np.zeros((len(x), more * a), x.dtype), np.zeros((len(x), more), x.dtype)
        return np.concatenate(parts, 1)
    import torch
    parts[1], parts[3] = x.new_zeros(len(x), more * a), x.new_zeros(len(x), more)
    return torch.cat(parts, 1)

# Observation entries a source added after the union was first built (R30's terrain view): their columns go after every
# other's in the union, whichever space names them first, so the union only grows at its end (the token network's
# rs_rl.moe.widen goes by place; the ego network's rs_rl.ego.widen by name)
LATE = ("terrain",)
# Kinds whose spaces join a union after the late entries (Fist of Guthix's and Bounty Hunter's: a minigame run's union is
# the union with its space's columns after all of it)
LAST = ("pvp_fog", "pvp_hunter", "pvp_wild", "pvp_pit", "pvp_xcastle", "pvp_xsteal", "pvp_xwar")
# Entries added after the minigames' kinds joined (R31's venge entry, R33's clicks entry, 12-02's gear entry, duel_macro's):
# their columns go after every other's, the minigames' too, in this order, so a union with those kinds also only grows at its end
NEWEST = ("venge", "clicks", "gear")
# Entries every space may end with, their columns after NEWEST's (FINAL's kinds' alone after them): the
# player's own build (area columns), and what each player in view can do, whose slots are the same tokens as the task's
# own list of them (PlayerBuilds: Clan Wars' clanmates are area columns, as in its own entry)
BUILD, BUILDS = "build", "player_builds"
MATES = "mates"  # a boss room's teammates, area columns
# The heads a source names as the union does, its option k the union's k (R30's tile and set, R31's venge)
SAME = ("tile", "set", "venge")

# Names that mean the same thing in the spaces (the duel's and pvm_survival's on the left, the boss's on the right).
ALIAS = {"attacking_you": "attacking_me", "attack_melee": "swing_melee", "attack_ranged": "swing_ranged", "attack_magic": "swing_magic",
         "damage_dealt": "dealt_boss", "damage_taken": "taken", "opponent_ate": "ate", "opponent_drank": "drank", "special": "special_energy",
         "rigour_on": "boost_on", "hurkot": "yt_hurkot"}  # the Inferno's: Rigour is its boost, a Yt-HurKot the cave's
# Each source's supplies: its self column for an item kind (the duel's potion kinds by Build.potions' index).
DUEL_ITEMS = {"food": "food", "combo": "combo_food", "super_attack": "potion_1_doses", "super_strength": "potion_2_doses",
              "prayer": "potion_3_doses", "ranging": "potion_4_doses", "brew": "potion_5_doses", "restore": "potion_6_doses"}
BOSS_ITEMS = {"food": "food", "combo": "combo_food", "super_attack": "super_attack_doses", "super_strength": "super_strength_doses",
              "super_defence": "super_defence_doses", "prayer": "prayer_doses", "brew": "brew_doses", "restore": "restore_doses",
              "ranging": "ranging_doses", "antipoison": "antipoison_doses"}
# The union potion head's options as each source's potion option (duel_macro: brew, restore, super attack, super
# strength, ranging, prayer; boss: super attack, super strength, super defence, prayer, brew, restore, ranging, antipoison).
DUEL_POTION = {0: 0, 1: 1, 2: 2, 3: 3, 4: 4, 6: 5, 7: 6}
BOSS_POTION = {0: 0, 1: 5, 2: 6, 3: 1, 4: 2, 5: 3, 6: 7, 7: 4, 8: 8}
BOSS_MOVE = {0: 0, 5: 1, 6: 2, 2: 3, 7: 4}  # union move: boss move (none, corner, away, under, door)
# pvm_survival: its supplies (its boost doses are ranging with the crossbow kit, super strength with the beast's melee
# kit, set per row), its overheads (keep, melee, missiles, magic, off) under the union's
PVM_ITEMS = {"food": "food", "brew": "brew_doses", "restore": "restore_doses"}
PVM_OVERHEAD = {0: 0, 3: 1, 2: 2, 1: 3, 5: 4}  # union overhead: pvm prayer
PVM_SLOTS = 8
# Clan Wars (the clanwars space, kind pvp_xwar; named to sort after pvp_xsteal): the pit's shape and heads over a war of
# two clans. Its focus is actor 0, its enemies (foe{k}_, nearest first) actors 1.. as the pit's slots, the union target
# choosing the focus as the pit's does; its walk is the pit's (toward the focus, the field's middle, away from it). Its
# own columns and its clanmates' slots (ally{k}_, after the enemies') are area columns.
# Fist of Guthix (the fog space, kind pvp_fog, R21): a duel on the game's ground. Its bandages are its food; its eight
# two-tile steps are pvm_survival's step head; its walks to the Fist, the nearest dispenser and the nearest house's
# barrier are the move head's corner, away and door; its other game acts ride the familiar head, which it has no other
# use for (options 1-6: take a stone, wield it, pass a barrier, warp through a house's portal, the tele-orb, run on: the
# fast loop's tables take a source head from at most two union heads). Its kind sorts after the others, so their
# privileged blocks keep their places in a union with it.
FOG_ITEMS = {"food": "bandages"}
FOG_MOVE = {5: 9, 6: 11, 7: 10}  # union move: fog move (the Fist, the nearest dispenser, the nearest barrier)
FOG_FAMILIAR = {1: 1, 2: 2, 3: 3, 4: 4, 5: 6, 6: 7}  # union familiar option: fog game act (take, wield, pass, warp, orb, run)
# Bounty Hunter (the bounty space, kind pvp_hunter, R21): duel_macro's space with a walk in place of its move and the
# crater's own head. Its walk's eight two-tile steps are pvm_survival's step head; toward the opponent, away from it and
# to the nearest exit portal are the move head's adjacent, away and door; leaving by the portal is the seat's leave;
# Protect Item and run on ride the familiar head (fog's take and run options). Its kind sorts after pvp_fog's, so the
# others' privileged blocks keep their places in a union with it.
HUNTER_MOVE = {1: 9, 6: 11, 7: 10}  # union move: bounty walk (toward the opponent, away from it, the nearest portal)
HUNTER_FAMILIAR = {1: 2, 6: 3}  # union familiar option: bounty act (Protect Item, run on)
# The Wilderness (the wild space, kind pvp_wild, R32): bounty's shape. Its walk south (to a lower level) is the move head's
# door; the tablet's teleport is the seat's leave; Protect Item, Teleblock, a glory's teleport, the log out and run on ride
# the familiar head. Its kind sorts after pvp_hunter's.
WILD_MOVE = {1: 9, 6: 11, 7: 10}  # union move: wild walk (toward the opponent, away from it, south)
WILD_FAMILIAR = {1: 4, 2: 3, 3: 2, 4: 6, 6: 5}  # union familiar option: wild act (Protect Item, Teleblock, glory, log out, run on)
# The TzHaar Fight Pit (the pit space, kind pvp_pit, R21): bounty's shape over several opponents. Its focus (the one
# duel_macro's entries are about) is actor 0, as a duel's opponent; the pit entry's slots for the other players are
# actors 1-7 (their columns named as the opponent's where they mean the same). The union target picks among them: actor
# 0 keeps the focus, actor k + 1 makes the pit's slot k the focus (the pit's target k + 1). Its walk toward the focus,
# to the pit's middle and away from the focus are the move head's adjacent, corner and away; it has no act head.
PIT_MOVE = {1: 9, 5: 10, 6: 11}  # union move: pit walk (toward the focus, the pit's middle, away from the focus)
# Castle Wars (the castlewars space, kind pvp_xcastle, R21; named to sort after pvp_wild, so the privileged blocks of the
# kinds before it keep their offsets in a union with it): the pit's shape over two teams. Its focus is actor 0, the entry's
# slots for the other players (teammates and enemies, a `teammate` column; every one the game has) actors 1.., the union target choosing the
# focus as the pit's does. Its walk's options past the eight steps (toward the focus, away from it, the enemy's standard,
# its own stand, its own standard where it is, the field's middle, its supply room, outside the enemy's large door,
# inside its own, a catapult) are the goto head's ten, so the walk reads two heads (step, goto); its act head's twenty
# options ride the errand head (1-8: the standard, bandages, a door, an attack on the enemy's large door, a toolkit, a
# rock, an explosive potion, a climbing rope) and the make head (9-19: a barricade, a ladder's climb, a pickaxe, a
# tinderbox, a bucket, a teammate's bandage, the standard dropped, an explosive potion dropped, a stepping stone, a floor
# item picked up, a barricade attacked), so the act reads two heads too (the fast loop's tables take two at most); its
# familiar head stays shut. In the tunnels it travels by the steps and the climb.
CW_MOVE: dict[int, int] = {}  # union move: none (the goes ride goto)
CW_GOTO = {k: 8 + k for k in range(1, 11)}  # union goto k: castlewars walk 8 + k
CW_FAMILIAR: dict[int, int] = {}  # union familiar: none (the acts ride errand and make)
CW_ERRAND = {k: k for k in range(1, 9)}  # union errand option: castlewars act 1-8 (the errand head's eight)
CW_MAKE = {k: 8 + k for k in range(1, 12)}  # union make option: castlewars act 9-19
# The minigames on duel_macro's fight with a walk and an act head of their own: kind -> (area entry, move, familiar); the
# act head is the entry's name unless ACT_HEAD names it
MINI = {"pvp_hunter": ("bounty", HUNTER_MOVE, HUNTER_FAMILIAR), "pvp_wild": ("wild", WILD_MOVE, WILD_FAMILIAR), "pvp_pit": ("pit", PIT_MOVE, {}),
        "pvp_xcastle": ("castlewars", CW_MOVE, CW_FAMILIAR), "pvp_xwar": ("clanwars", PIT_MOVE, {})}
ACT_HEAD = {"pvp_xcastle": "act"}
# The kinds whose entry holds a slot for each other player (the pit's foe{k}_, Castle Wars' p{k}_): (entry, slot prefix);
# the slots are contiguous, the entry's own columns before and after them read by name
SLOTTED = {"pvp_pit": ("pit", "foe"), "pvp_xcastle": ("castlewars", "p"), "pvp_xwar": ("clanwars", "foe")}
PVP = ("duel", "pvp_fog", "pvp_hunter", "pvp_wild", "pvp_pit", "pvp_xcastle", "pvp_xwar")  # the kinds whose actor 0 is the duel's opponent entry
MACRO_KINDS = ("duel", "pvp_hunter", "pvp_wild", "pvp_pit", "pvp_xcastle", "pvp_xwar")  # duel_macro's fight heads
# Stealing Creation (the stealingcreation space, kind pvp_xsteal, R21): its own entries, no duel_macro fight. Its other players
# (the players entry's slots, every one the game has) are actors 0.., the union target picks among them (actor k is its target k + 1), its
# fight's attack is the union's melee and its cast the union's ice (a standard spell); its steps are the step head, its
# other walks the goto head, its acts the errand head and the kiln the make head, one to one. Its kind sorts after every
# pvp_ kind, Castle Wars' pvp_xcastle too, so their privileged offsets stay.
STEAL_ITEMS = {"food": "food", "prayer": "potions"}
# The Inferno (the pvm_inferno space, kind zuk, C7: TzKal-Zuk's task, the whole Inferno's too): pvm_survival's shape. Its
# ten monster slots (InfernoRl.npcs: by kind, Zuk, the Jal-MejJak, the Yt-HurKot, Jad, the set's Jal-Zek and Jal-Xil, the
# nearer first in a kind) are actors 0-7 for their first eight, so every older fight's tokens keep their shape; the last two
# fill only with Jad and his three healers up through the MejJaks' four, and are neither seen nor targeted. Its attack k is
# the union's ranged at actor k - 1, its hold (attack 11: the attack stopped where it stands) the union's tank (no attack);
# Evoke readied (special 1) the union's ranged special (spec_bow), whose target is the attack's; its weapon (keep, the
# crossbow, the blowpipe) the set head (keep, main, second); its style (keep, rapid, longrange) the familiar head's options
# 1-2, which it has no other use for; its overheads, Rigour (the boost), doses (a brew, a restore, a ranging dose) and
# two-tile steps as pvm_survival's. Its kind is named to sort after every pvp_ kind, so their privileged offsets stay, and
# its columns go after every other's (FINAL): the union grows at its end.
ZUK_SLOTS = 10
ZUK_ITEMS = {"brew": "brew_doses", "restore": "restore_doses", "ranging": "boost_doses"}
ZUK_ATTACK, ZUK_HOLD, ZUK_SPEC = ATTACKS.index("ranged"), ATTACKS.index("tank"), ATTACKS.index("spec_bow")
FINAL = ("zuk",)  # kinds whose columns go after every other kind's and the NEWEST entries'


def lut(m: dict[int, int], n: int) -> np.ndarray:
    """A mapping as a lookup array over 0..n-1 (0 where it has no entry)."""
    out = np.zeros(n, np.int64)
    for k, v in m.items():
        out[k] = v
    return out


def kind_of(space: dict) -> str:
    """'duel' or 'boss' for a source space (its observation entries' names)."""
    names = {e["name"] for e in space["observation"]}
    if {"self", "opponent", "fight", "kit", "castlewars"} <= names:
        return "pvp_xcastle"
    if {"self", "sc", "players"} <= names:
        return "pvp_xsteal"
    if {"self", "opponent", "fight", "kit", "pit"} <= names:
        return "pvp_pit"
    if {"self", "opponent", "fight", "kit", "bounty"} <= names:
        return "pvp_hunter"
    if {"self", "opponent", "fight", "kit", "wild"} <= names:
        return "pvp_wild"
    if {"self", "opponent", "fight", "kit", "clanwars"} <= names:
        return "pvp_xwar"
    if {"self", "opponent", "fight", "kit"} <= names:
        return "duel"
    if {"self", "opponent", "game", "events"} <= names:
        return "pvp_fog"
    if {"general", "self", "npcs"} <= names:
        return "boss"
    if {"self", "npcs", "telegraph"} <= names:
        return "pvm"
    if {"self", "npcs", "zuk"} <= names:
        return "zuk"
    raise ValueError(f"no entity mapping for a space with {sorted(names)}")


def _cols(space: dict, entry: str) -> list[str]:
    return next(e["columns"] for e in space["observation"] if e["name"] == entry)


def _actor_cols(space: dict) -> list[list[str]]:
    """Each actor slot's columns, prefix stripped (boss_, guard_k_), aliased; the duel's opponent in slot 0."""
    kind = kind_of(space)
    if kind in SLOTTED:  # the focus, then the entry's slots (the pit's foe{k}_, Castle Wars' p{k}_)
        entry, pre = SLOTTED[kind]
        return [[ALIAS.get(c, c) for c in _cols(space, "opponent")]] + [[c[len(f"{pre}{k}_"):] for c in _cols(space, entry) if c.startswith(f"{pre}{k}_")] for k in range(_slots(space, entry, pre))]
    if kind in PVP:
        return [[ALIAS.get(c, c) for c in _cols(space, "opponent")]]
    if kind == "pvp_xsteal":  # the players entry's slots (p{k}_)
        return [[c[len(f"p{k}_"):] for c in _cols(space, "players") if c.startswith(f"p{k}_")] for k in range(_slots(space, "players", "p"))]
    cols = _cols(space, "npcs")
    guards = [f"guard_{k}_" for k in range(1, BASE) if f"guard_{k}_alive" in cols]  # four; boss_team's six (the Six's brothers, the King's marauders)
    prefixes = ["boss_"] + guards if kind == "boss" else [f"npc{k}_" for k in range(1, (BASE if kind == "zuk" else PVM_SLOTS) + 1)]
    return [[ALIAS.get(c[len(p):], c[len(p):]) for c in cols if c.startswith(p)] for p in prefixes]


def _slots(space: dict, entry: str, pre: str) -> int:
    """How many slots [entry] holds for the other players ({pre}{k}_present, k from 0): the team games show them all."""
    cols = set(_cols(space, entry))
    return next(k for k in range(len(cols) + 1) if f"{pre}{k}_present" not in cols)


def _builds(space: dict) -> tuple[list[list[str]], list[str]]:
    """player_builds' columns by actor slot, prefix stripped (none for a space without it; a focus token has none), and
    the ones that are no actor's (Clan Wars' clanmates')."""
    kind = kind_of(space)
    if not any(e["name"] == BUILDS for e in space["observation"]):
        return [], []
    cols, pre = _cols(space, BUILDS), SLOTTED[kind][1] if kind in SLOTTED else "p"
    entry = SLOTTED[kind][0] if kind in SLOTTED else "players"
    slots = [[c[len(f"{pre}{k}_"):] for c in cols if c.startswith(f"{pre}{k}_")] for k in range(_slots(space, entry, pre))]
    return ([[]] if kind in SLOTTED else []) + slots, cols[sum(len(s) for s in slots):]


def _extra_entries(space: dict, known: set[str]) -> list[str]:
    """The observation entries after the ones a kind always maps (boss_seat_hour's hour, bank and risk), in order."""
    return [e["name"] for e in space["observation"] if e["name"] not in known]


BOSS_KNOWN = {"general", "self", "npcs", "events", "familiar"}


def _area_cols(space: dict) -> list[str]:
    kind = kind_of(space)
    own = [f"{BUILD}_{c}" for c in _builds(space)[1]] + [f"{BUILD}_{c}" for c in (_cols(space, BUILD) if any(e["name"] == BUILD for e in space["observation"]) else [])]
    if kind in MACRO_KINDS:
        pre = SLOTTED[kind][1] if kind in SLOTTED else None
        more = [f"{MINI[kind][0]}_{c}" for c in _cols(space, MINI[kind][0]) if not (pre and c.startswith(pre) and c[len(pre):len(pre) + 1].isdigit())] if kind in MINI else []  # the slots are actors
        newest = [f"{e}_{c}" for e in NEWEST if any(x["name"] == e for x in space["observation"]) for c in _cols(space, e)]
        return [f"kit_{c}" for c in _cols(space, "kit")] + [f"fight_{c}" for c in _cols(space, "fight")] + [f"events_{ALIAS.get(c, c)}" for c in _cols(space, "events")] + more + newest + own
    if kind == "pvp_fog":
        return [f"game_{c}" for c in _cols(space, "game")] + [f"events_{ALIAS.get(c, c)}" for c in _cols(space, "events")] + own
    if kind == "pvp_xsteal":
        return [f"sc_{c}" for c in _cols(space, "sc")] + own
    if kind in ("pvm", "zuk"):
        return [f"{e}_{ALIAS.get(c, c)}" for e in _extra_entries(space, {"self", "npcs"}) for c in _cols(space, e)]
    fam = [f"familiar_{c}" for c in _cols(space, "familiar")] if any(e["name"] == "familiar" for e in space["observation"]) else []
    more = [f"{e}_{c}" for e in _extra_entries(space, BOSS_KNOWN) for c in _cols(space, e)]
    return [f"general_{c}" for c in _cols(space, "general")] + [f"events_{c}" for c in _cols(space, "events")] + fam + more


class Entity:
    """The union space over [spaces] (each a task's contract, rs_rl.env.for_task): every token type's columns, and a
    Source for each space that maps its observations, masks and actions into the union and back."""

    def __init__(self, spaces: dict[str, dict], last: tuple[str, ...] = LAST):
        """[last]: the kinds whose columns go after the late entries' (() is the older order, which a fog
        checkpoint saved without its names was trained on)."""
        self.cols: dict[str, list[str]] = {"self": [], "actor": ["present"], "area": [], "item": list(ITEM_KINDS) + ["amount"], "pending": [f"p{i}" for i in range(PENDING)]}
        final = [sp for sp in spaces.values() if kind_of(sp) in FINAL]
        rest = [sp for sp in spaces.values() if kind_of(sp) not in FINAL]
        early = [sp for sp in rest if kind_of(sp) not in last]
        newest, own = tuple(f"{e}_" for e in NEWEST), f"{BUILD}_"
        for group, late_too in ((early, False), ([sp for sp in rest if kind_of(sp) in last], True)):
            for sp in group:
                for c in _cols(sp, "self"):
                    c = ALIAS.get(c, c)
                    if c not in self.cols["self"]:
                        self.cols["self"].append(c)
                for slot in _actor_cols(sp):
                    self.cols["actor"] += [c for c in slot if c not in self.cols["actor"]]
                self.cols["area"] += [c for c in _area_cols(sp) if c not in self.cols["area"] and not c.startswith((*newest, own)) and (late_too or not c.startswith(tuple(f"{e}_" for e in LATE)))]
            if not late_too:
                for sp in group:
                    self.cols["area"] += [c for c in _area_cols(sp) if c not in self.cols["area"] and not c.startswith((*newest, own))]
        for sp in rest:
            self.cols["area"] += [c for c in _area_cols(sp) if c not in self.cols["area"] and not c.startswith(own)]
        for sp in rest:  # the builds, after NEWEST's
            for slot in _builds(sp)[0]:
                self.cols["actor"] += [c for c in slot if c not in self.cols["actor"]]
            self.cols["area"] += [c for c in _area_cols(sp) if c not in self.cols["area"]]
        for sp in final:
            self.cols["self"] += [c for c in dict.fromkeys(ALIAS.get(c, c) for c in _cols(sp, "self")) if c not in self.cols["self"]]
            for slot in _actor_cols(sp):
                self.cols["actor"] += [c for c in slot if c not in self.cols["actor"]]
            self.cols["area"] += [c for c in _area_cols(sp) if c not in self.cols["area"]]
        self.widths = {k: len(v) for k, v in self.cols.items()}
        # each kind's privileged block at its own offset (boss_pvm1, boss_trip and the seats share the boss's; a new kind
        # sorts after the old ones, so their offsets stay)
        widths = {}
        for sp in spaces.values():
            widths[kind_of(sp)] = max(widths.get(kind_of(sp), 0), int(sp["privileged"][0]["shape"][0]))
        self.priv_at = {k: sum(w for j, w in widths.items() if j < k) for k in widths}
        self.priv_w = widths
        self.priv = sum(widths.values())
        self.sources = {name: Source(self, name, sp) for name, sp in spaces.items()}

    def names(self) -> dict:
        """What an ego net's inputs and heads are, by name (saved in its config; rs_rl.ego.widen maps by them): the self,
        actor and area columns, each head's options in order, and each kind's privileged block (offset, width)."""
        return {"self": list(self.cols["self"]), "actor": list(self.cols["actor"]), "area": list(self.cols["area"]),
                "heads": [[h, list(OPTIONS[h])] for h in NAMES], "priv": [[k, self.priv_at[k], self.priv_w[k]] for k in sorted(self.priv_at)]}

    def contract(self) -> dict:
        """The entity space as the contract's other spaces are described: token types and their columns, the heads and
        their dependencies, and the source spaces it maps."""
        deps: dict = {}
        for head, opt, all_, on, on_opt in DEPS:
            deps.setdefault(NAMES[head], {}).setdefault(str(opt), {}).setdefault("require_all" if all_ else "require_none", []).append([NAMES[on], on_opt])
        return {"tokens": [{"type": t, "count": TOKENS.count(t), "columns": self.cols[t]} for t in dict.fromkeys(TOKENS)],
                "privileged": [{"name": "privileged", "shape": [self.priv], "doc": "each source space's privileged block at its offset: " + ", ".join(f"{k} at {v}" for k, v in self.priv_at.items())}],
                "actions": {"heads": [{"name": h, "n": n} for h, n in HEADS], "dependencies": deps,
                            "options": {"attack": list(ATTACKS), "overhead": list(OVERHEADS), "potion": list(POTIONS), "move": list(MOVES)}},
                "sources": sorted(self.sources)}


class Source:
    """One source space's mapping into the entity space: gathers for its columns, its masks and its actions."""

    def __init__(self, ent: Entity, name: str, space: dict):
        self.ent, self.name, self.space, self.kind = ent, name, space, kind_of(space)
        self.entries = {e["name"]: e for e in space["observation"]}
        self.heads = [h["name"] for h in space["actions"]["heads"]]
        sc = _cols(space, "self")
        self.self_dst, self.self_src = np.array([ent.cols["self"].index(ALIAS.get(c, c)) for c in sc]), np.arange(len(sc))
        self.actor_map = [(np.array([ent.cols["actor"].index(c) for c in slot]), np.arange(len(slot))) for slot in _actor_cols(space)]
        self.actors = max(BASE, len(self.actor_map))  # its rows' actor tokens (layout)
        slots, self.mates = _builds(space)  # player_builds: each actor's columns there, then the ones that are no actor's
        at = np.cumsum([0] + [len(s) for s in slots])
        self.build_map = [(k, np.array([ent.cols["actor"].index(c) for c in s]), slice(at[k], at[k + 1])) for k, s in enumerate(slots) if s]
        if self.kind in SLOTTED:  # where its entry's slots start
            entry, pre = SLOTTED[self.kind]
            self.slots_at = next(i for i, c in enumerate(_cols(space, entry)) if c.startswith(f"{pre}0_"))
        if self.actors > ACTORS:
            raise ValueError(f"{name} shows {self.actors} actors: the target head points at {ACTORS} at most")
        ac = _area_cols(space)
        self.area_dst = np.array([ent.cols["area"].index(c) for c in ac])
        items = {"duel": DUEL_ITEMS, "boss": BOSS_ITEMS, "pvm": PVM_ITEMS, "pvp_fog": FOG_ITEMS, "pvp_hunter": DUEL_ITEMS, "pvp_wild": DUEL_ITEMS, "pvp_pit": DUEL_ITEMS, "pvp_xcastle": DUEL_ITEMS, "pvp_xwar": DUEL_ITEMS, "pvp_xsteal": STEAL_ITEMS, "zuk": ZUK_ITEMS}[self.kind]
        self.items = [(ITEM_KINDS.index(k), sc.index(c)) for k, c in items.items() if c in sc]
        self.leave = "leave" in self.heads  # boss_seat, boss_seat_hour: the teleport out
        if self.kind == "pvm":
            self.boost_col = sc.index("boost_doses")
            self.corp_col = _cols(space, "corp").index("corp_present")
            self.npc_width = len(_actor_cols(space)[0])
        if self.kind == "zuk":
            self.npc_width = len(_actor_cols(space)[0])
        if self.kind == "boss":
            self.npc_width = len(_actor_cols(space)[0])
            g = _cols(space, "general")
            self.ranged_col = g.index("kit_ranged")
        # boss_trip: the familiar entry (area features), its mantas counted with the food, and its two heads
        self.familiar = "familiar" in self.entries
        self.mantas_col = _cols(space, "familiar").index("mantas") if self.familiar else None

    # ---- observations ----

    def tokens(self, obs: dict[str, np.ndarray], pending: np.ndarray | None = None) -> dict[str, np.ndarray]:
        """A batch of this space's observations as token features: self (N, S), actor (N, its actors, A), item (N, 10, I),
        area (N, R), pending (N, P), and present (N, its tokens), which tokens exist (in tokens_of's order)."""
        e = self.ent
        n = len(obs["self"])
        out = {k: np.zeros((n, e.widths[k]), np.float32) for k in ("self", "area", "pending")}
        out["self"][:, self.self_dst] = obs["self"][:, self.self_src]
        na = self.actors
        actor = np.zeros((n, na, e.widths["actor"]), np.float32)
        present = np.zeros((n, len(tokens_of(na))), bool)
        present[:, 0] = True
        if self.kind in PVP:
            dst, src = self.actor_map[0]
            actor[:, 0, dst] = obs["opponent"][:, src]
            actor[:, 0, 0] = 1.0  # fog: the token stays while the opponent shelters in a house (its visible column 0)
            mini = [obs[MINI[self.kind][0]]] if self.kind in MINI else []
            if self.kind in SLOTTED:  # the slots to actors 1.. (each its own present column), the game's other columns to the area
                entry, glob = SLOTTED[self.kind][0], self.slots_at
                end = glob + (len(self.actor_map) - 1) * len(self.actor_map[1][1])
                slots = obs[entry][:, glob:end].reshape(n, len(self.actor_map) - 1, -1)
                for k, (dst, src) in enumerate(self.actor_map[1:]):
                    actor[:, 1 + k, dst] = slots[:, k, src]
                mini = [obs[entry][:, :glob], obs[entry][:, end:]]
            area = np.concatenate([obs["game"], obs["events"]] + self.own(obs) if self.kind == "pvp_fog" else [obs["kit"], obs["fight"], obs["events"]] + mini
                                  + [obs[e] for e in NEWEST if e in self.entries] + self.own(obs), 1)
        elif self.kind == "pvp_xsteal":  # the slots to actors 0.. (each its own present column), the arena to the area
            slots = obs["players"].reshape(n, len(self.actor_map), -1)
            for k, (dst, src) in enumerate(self.actor_map):
                actor[:, k, dst] = slots[:, k, src]
            area = np.concatenate([obs["sc"]] + self.own(obs), 1)
        elif self.kind in ("pvm", "zuk"):
            npcs = obs["npcs"].reshape(n, PVM_SLOTS if self.kind == "pvm" else ZUK_SLOTS, self.npc_width)
            for k, (dst, src) in enumerate(self.actor_map):  # the Inferno's first eight slots
                actor[:, k, dst] = npcs[:, k, src]  # its own `present` lands in the token's
            area = np.concatenate([obs[e] for e in _extra_entries(self.space, {"self", "npcs"})], 1)
        else:
            npcs = obs["npcs"].reshape(n, len(self.actor_map), self.npc_width)
            for k, (dst, src) in enumerate(self.actor_map):
                actor[:, k, dst] = npcs[:, k, src]
            alive = e.cols["actor"].index("alive")
            actor[:, :, 0] = (actor[:, :, alive] > 0).astype(np.float32)
            actor[:, 0, 0] = 1.0  # the boss's token stays (its respawn clock), dead or not
            more = [obs[e] for e in _extra_entries(self.space, BOSS_KNOWN)]
            area = np.concatenate([obs["general"], obs["events"]] + ([obs["familiar"]] if self.familiar else []) + more, 1)
        for k, dst, cols in self.build_map:
            actor[:, k, dst] = obs[BUILDS][:, cols]
        out["area"][:, self.area_dst] = area
        out["actor"] = actor
        present[:, 1:1 + na] = actor[:, :, 0] > 0
        item = np.zeros((n, len(ITEM_KINDS), e.widths["item"]), np.float32)
        for k in range(len(ITEM_KINDS)):
            item[:, k, k] = 1.0
        for k, c in self.items:
            item[:, k, -1] = obs["self"][:, c]
            if self.familiar and k == ITEM_KINDS.index("food"):
                item[:, k, -1] += obs["familiar"][:, self.mantas_col]
            present[:, 1 + na + k] = True
        if self.kind == "pvm":  # the boost doses: ranging with the crossbow, super strength with the beast's melee kit
            melee = self.melee(obs)
            for kind, rows in (("ranging", ~melee), ("super_strength", melee)):
                k = ITEM_KINDS.index(kind)
                item[rows, k, -1] = obs["self"][rows, self.boost_col]
                present[rows, 1 + na + k] = True
        out["item"] = item
        if pending is not None:
            out["pending"][:] = pending
        present[:, -2:] = True
        out["present"] = present
        return out

    def own(self, obs: dict[str, np.ndarray]) -> list[np.ndarray]:
        """The area's last parts where the space has them (_area_cols' order): player_builds' columns that are no actor's, build."""
        return ([obs[BUILDS][:, -len(self.mates):]] if self.mates else []) + ([obs[BUILD]] if BUILD in self.entries else [])

    def melee(self, obs: dict[str, np.ndarray]) -> np.ndarray:
        """pvm_survival rows in the melee kit (the Corporeal Beast's lair); the others hold the crossbow."""
        return obs["corp"][:, self.corp_col] > 0.5

    def privileged(self, priv: np.ndarray) -> np.ndarray:
        out = np.zeros((len(priv), self.ent.priv), np.float32)
        at = self.ent.priv_at[self.kind]
        out[:, at:at + priv.shape[1]] = priv
        return out

    # ---- masks and actions ----

    def masks(self, m: dict[str, np.ndarray], obs: dict[str, np.ndarray]) -> np.ndarray:
        """The source's masks as the union heads' (N, sum of SIZES) int8; the dependencies are the net's to apply."""
        n = len(next(iter(m.values())))
        u = {h: np.zeros((n, k), np.int8) for h, k in HEADS}
        if self.kind in MACRO_KINDS:
            a, me, ma = m["attack"], m["melee"], m["mage"]
            u["attack"][:, 0] = a[:, 0]
            u["attack"][:, 1:3] = a[:, 1:2] & ma[:, 1:3]
            u["attack"][:, 3] = a[:, 2]
            u["attack"][:, 4:9] = a[:, 3:4] & me[:, 1:6]
            if a.shape[1] > 4:  # duel_macro's R30 (d) options (Bounty Hunter's space has none)
                u["attack"][:, 9] = a[:, 5]
                u["attack"][:, 10] = a[:, 4]
                u["attack"][:, 11] = a[:, 3] & me[:, 6]
            if ma.shape[1] > 3:  # duel_macro's 12-02 arms (the minigames' spaces stop before them)
                u["attack"][:, MAGE0:MAGE0 + len(ARMS_MAGE)] = a[:, 1:2] & ma[:, 3:]
                u["attack"][:, SPEC0:SPEC0 + me.shape[1] - 7] = a[:, 3:4] & me[:, 7:]  # melee 7-13, then 14-29 where the space has them
            u["target"][:, :2] = 1
            u["overhead"][:, :5] = m["prayer"]
            u["boost"][:, 0] = 1
            for k, s in DUEL_POTION.items():
                u["potion"][:, k] = m["potion"][:, s]
            f, k = m["food"][:, 1], m["karambwan"][:, 1]
            u["food"] = np.stack([np.ones_like(f), f, k, f & k], 1)
            u["familiar"][:, 0] = 1
            u["inventory"][:, 0] = 1
            if self.kind == "duel":
                u["move"][:, :5] = m["move"]
                u["farcast"] = m["farcast"]
            else:
                head, moves, fams = MINI[self.kind]
                w = m["walk"]
                u["move"][:, 0], u["farcast"][:, 0] = 1, 1
                for k, s in moves.items():
                    u["move"][:, k] = w[:, s]
                if self.kind in SLOTTED:  # the target over the slots; Castle Wars' act head on the familiar head, no leave
                    u["leave"][:, 0] = 1
                    u["target"][:, 2:1 + m["target"].shape[1]] = m["target"][:, 1:]
                    for k, s in fams.items():
                        u["familiar"][:, k] = m[ACT_HEAD[self.kind]][:, s]
                    if self.kind == "pvp_xcastle":
                        for k, s in CW_ERRAND.items():
                            u["errand"][:, k] = m["act"][:, s]
                        for k, s in CW_MAKE.items():
                            u["make"][:, k] = m["act"][:, s]
                    if self.kind == "pvp_xcastle":
                        for k, s in CW_GOTO.items():
                            u["goto"][:, k] = w[:, s]
                else:
                    bh = m[head]
                    for k, s in fams.items():
                        u["familiar"][:, k] = bh[:, s]
                    u["leave"][:, 0], u["leave"][:, 1] = 1, bh[:, 1]
                u["step"] = w[:, :9]
        elif self.kind == "pvp_xsteal":
            go, act, f = m["go"], m["act"], m["fight"]
            u["attack"][:, 0], u["attack"][:, ATTACKS.index("melee")], u["attack"][:, ATTACKS.index("magic_ice")] = f[:, 0], f[:, 1], f[:, 2]
            # a blow open on any enemy the target head names: the game takes the new focus before the blow, its fight head
            # reads the old one, and a focus out of sight would leave no way to choose another (a target rides its attack)
            u["attack"][:, ATTACKS.index("melee")] |= m["target"][:, 1:].any(1)
            u["target"][:, :m["target"].shape[1]] = m["target"]
            u["overhead"][:, :4] = m["prayer"][:, :4]
            u["overhead"][:, 5] = m["prayer"][:, 4]
            u["boost"][:, 0], u["farcast"][:, 0], u["inventory"][:, 0], u["leave"][:, 0] = 1, 1, 1, 1
            u["potion"][:, 0], u["food"][:, 0], u["move"][:, 0], u["familiar"][:, 0] = 1, 1, 1, 1
            u["step"] = go[:, :9]
            u["goto"][:, 0] = 1
            u["goto"][:, 1:] = go[:, 9:]
            u["errand"], u["make"] = act, m["make"]
        elif self.kind == "pvp_fog":
            a, me, ma, g, mv = m["attack"], m["melee"], m["mage"], m["fog"], m["move"]
            u["attack"][:, 0] = a[:, 0]
            u["attack"][:, 1:3] = a[:, 1:2] & ma[:, 1:3]
            u["attack"][:, 3] = a[:, 2]
            u["attack"][:, 4:9] = a[:, 3:4] & me[:, 1:6]
            u["target"][:, :2] = 1
            u["overhead"][:, :4] = m["prayer"][:, :4]
            u["overhead"][:, 5] = m["prayer"][:, 4]
            u["boost"][:, 0], u["potion"][:, 0], u["farcast"][:, 0] = 1, 1, 1
            u["food"][:, 0], u["food"][:, 1] = 1, g[:, 5]
            u["move"][:, 0] = 1
            for k, s in FOG_MOVE.items():
                u["move"][:, k] = mv[:, s]
            u["familiar"][:, 0] = 1
            for k, s in FOG_FAMILIAR.items():
                u["familiar"][:, k] = g[:, s]
            u["inventory"][:, 0] = 1
            u["step"] = mv[:, :9]
        elif self.kind == "pvm":
            a, mel = m["attack"], self.melee(obs)
            weapon, blood = a[:, 1:1 + PVM_SLOTS].any(1), a[:, 1 + PVM_SLOTS:].any(1)
            u["attack"][:, 0] = a[:, 0]
            u["attack"][:, 2] = blood
            u["attack"][:, 3] = weapon & ~mel
            u["attack"][:, 4] = weapon & mel
            u["target"][:, 0] = 1
            u["target"][:, 1:1 + PVM_SLOTS] = a[:, 1:1 + PVM_SLOTS] | a[:, 1 + PVM_SLOTS:]
            for k, s in PVM_OVERHEAD.items():
                u["overhead"][:, k] = m["prayer"][:, s]
            u["boost"] = m["boost"]
            c = m["consume"]
            u["potion"][:, 0] = 1
            u["potion"][:, POTIONS.index("brew")] = c[:, 2]
            u["potion"][:, POTIONS.index("restore")] = c[:, 3]
            u["potion"][:, POTIONS.index("ranging")] = c[:, 4] & ~mel
            u["potion"][:, POTIONS.index("super_strength")] = c[:, 4] & mel
            u["food"][:, 0], u["food"][:, 1] = 1, c[:, 1]
            u["step"] = m["move"]
            for h in ("move", "farcast", "familiar", "inventory"):
                u[h][:, 0] = 1
        elif self.kind == "zuk":
            a = m["attack"]
            u["attack"][:, 0] = a[:, 0]
            u["attack"][:, ZUK_ATTACK] = a[:, 1:1 + BASE].any(1)
            u["attack"][:, ZUK_SPEC] = m["special"][:, 1]
            u["attack"][:, ZUK_HOLD] = a[:, ZUK_SLOTS + 1]
            u["target"][:, 0] = 1
            u["target"][:, 1:1 + BASE] = a[:, 1:1 + BASE]
            for k, s in PVM_OVERHEAD.items():
                u["overhead"][:, k] = m["prayer"][:, s]
            u["boost"] = m["boost"]
            c = m["consume"]
            u["potion"][:, 0] = 1
            u["potion"][:, POTIONS.index("brew")], u["potion"][:, POTIONS.index("restore")], u["potion"][:, POTIONS.index("ranging")] = c[:, 1], c[:, 2], c[:, 3]
            u["familiar"][:, :3] = m["style"]
            u["step"] = m["move"]
            for h in ("food", "move", "farcast", "inventory"):
                u[h][:, 0] = 1
        else:
            r = obs["general"][:, self.ranged_col] > 0.5
            a = m["attack"]
            u["attack"][:, 0] = a[:, 0]
            u["attack"][:, 3] = a[:, 1] & r
            u["attack"][:, 4] = a[:, 1] & ~r
            u["attack"][:, 5] = a[:, 2] & ~r
            u["attack"][:, 9] = a[:, 2] & r
            u["target"][:, :m["target"].shape[1]] = m["target"]
            u["overhead"][:, :4] = m["prayer"][:, :4]
            u["overhead"][:, 5] = m["prayer"][:, 4]
            u["boost"] = m["boost"]
            for k, s in BOSS_POTION.items():
                u["potion"][:, k] = m["potion"][:, s]
            u["food"] = m["food"]
            for k, s in BOSS_MOVE.items():
                u["move"][:, k] = m["move"][:, s]
            u["farcast"][:, 0] = 1
            if self.familiar:
                u["familiar"], u["inventory"] = m["familiar"], m["inventory"]
            else:
                u["familiar"][:, 0] = 1
                u["inventory"][:, 0] = 1
        if self.leave:
            u["leave"] = m["leave"]
        elif self.kind not in MINI:
            u["leave"][:, 0] = 1
        if self.kind not in ("pvm", "pvp_fog", "pvp_hunter", "pvp_wild", "pvp_pit", "pvp_xcastle", "pvp_xwar", "pvp_xsteal", "zuk"):
            u["step"][:, 0] = 1
        if self.kind != "pvp_xsteal":
            u["goto"][:, 0], u["errand"][:, 0], u["make"][:, 0] = 1, 1, 1
        for h in SAME:
            if h in m:
                u[h] = m[h]
            else:
                u[h][:, 0] = 1
        if self.kind == "zuk":  # the weapon on the set head
            u["set"] = m["weapon"]
        return np.concatenate([u[h] for h in NAMES], 1)

    def settle(self, a: np.ndarray) -> np.ndarray:
        """A learned policy's union actions as they are sent: the walk heads none where the act stays (STAYS)."""
        stay = staying(STAYS, STAY_ATTACKS, STAY_KIND.get(self.kind, 0), a)
        out = a.copy()
        out[np.ix_(stay, WALKS)] = 0
        return out

    def to_source(self, a: np.ndarray, obs: dict[str, np.ndarray]) -> np.ndarray:
        """Union actions (N, len(HEADS)) as the source's heads (N, its heads), in its head order (a learned policy's
        settled first, by its caller)."""
        n = len(a)
        out = np.zeros((n, len(self.heads)), np.int64)
        col = {h: i for i, h in enumerate(self.heads)}
        att, tgt, ov, bo, po, fo, mv, fc = a.T[:8]
        if self.kind in MACRO_KINDS:
            wide = self.kind == "duel"  # duel_macro's R30 (d) options: the dark bow's special, the tank, the maul twice
            spell, spec = wide & (att >= MAGE0) & (att < SPEC0), wide & (att >= SPEC0)  # 12-02's arms
            out[:, col["attack"]] = np.select([att == 0, att <= 2, att == 3, att <= 8, wide & (att == 9), wide & (att == 10), wide & (att == 11), spell, spec], [0, 1, 2, 3, 5, 4, 3, 1, 3], 0)
            out[:, col["mage"]] = np.where((att == 1) | (att == 2), att, np.where(spell, att - MAGE0 + 3, 0))
            out[:, col["melee"]] = np.where((att >= 4) & (att <= 8), att - 3, np.where(wide & (att == 11), 6, np.where(spec, att - SPEC0 + 7, 0)))
            out[:, col["prayer"]] = np.where(ov <= 4, ov, 0)
            out[:, col["potion"]] = lut(DUEL_POTION, 9)[po]
            out[:, col["food"]] = fo & 1
            out[:, col["karambwan"]] = fo >> 1
            if self.kind == "duel":
                out[:, col["move"]] = np.where(mv <= 4, mv, 0)
                out[:, col["farcast"]] = fc
            else:
                head, moves, fams = MINI[self.kind]
                step = a[:, NAMES.index("step")]
                out[:, col["walk"]] = np.where(step > 0, step, lut(moves, len(MOVES))[mv])
                if self.kind == "pvp_xcastle":
                    gt = a[:, NAMES.index("goto")]
                    out[:, col["walk"]] = np.where((step == 0) & (gt > 0), lut(CW_GOTO, len(GOTO))[gt], out[:, col["walk"]])
                if self.kind in SLOTTED:
                    out[:, col["target"]] = np.where(tgt >= 2, tgt - 1, 0)  # actor 0 (or none) keeps the focus
                    if self.kind in ACT_HEAD:
                        out[:, col[ACT_HEAD[self.kind]]] = lut(fams, len(FAMILIAR))[a[:, NAMES.index("familiar")]]
                        if self.kind == "pvp_xcastle":  # the familiar's act first, else the errand's, else the make head's
                            out[:, col["act"]] = np.where(out[:, col["act"]] > 0, out[:, col["act"]], lut(CW_ERRAND, len(ERRAND))[a[:, NAMES.index("errand")]])
                            out[:, col["act"]] = np.where(out[:, col["act"]] > 0, out[:, col["act"]], lut(CW_MAKE, len(MAKE))[a[:, NAMES.index("make")]])
                else:
                    fam = lut(fams, len(FAMILIAR))[a[:, NAMES.index("familiar")]]
                    out[:, col[head]] = np.where(a[:, NAMES.index("leave")] == 1, 1, fam)  # one act a step: the leave first
        elif self.kind == "pvp_xsteal":
            step, goto = a[:, NAMES.index("step")], a[:, NAMES.index("goto")]
            out[:, col["go"]] = np.where(step > 0, step, np.where(goto > 0, goto + 8, 0))
            out[:, col["act"]] = a[:, NAMES.index("errand")]
            out[:, col["make"]] = a[:, NAMES.index("make")]
            out[:, col["fight"]] = np.select([att == ATTACKS.index("melee"), att == ATTACKS.index("magic_ice")], [1, 2], 0)
            out[:, col["target"]] = np.where(tgt <= len(self.actor_map), tgt, 0)
            out[:, col["prayer"]] = np.select([ov <= 3, ov == 5], [ov, 4], 0)
        elif self.kind == "pvp_fog":
            out[:, col["attack"]] = np.select([att == 0, att <= 2, att == 3, att <= 8], [0, 1, 2, 3], 0)
            out[:, col["mage"]] = np.where((att == 1) | (att == 2), att, 0)
            out[:, col["melee"]] = np.where((att >= 4) & (att <= 8), att - 3, 0)
            out[:, col["prayer"]] = np.select([ov <= 3, ov == 5], [ov, 4], 0)
            step = a[:, NAMES.index("step")]
            out[:, col["move"]] = np.where(step > 0, step, lut(FOG_MOVE, len(MOVES))[mv])
            fam = a[:, NAMES.index("familiar")]
            # one game act a step: the familiar head's, else a bandage
            out[:, col["fog"]] = np.where(fam > 0, lut(FOG_FAMILIAR, len(FAMILIAR))[fam], np.where((fo & 1) == 1, 5, 0))
        elif self.kind == "pvm":
            hit = (tgt >= 1) & (tgt <= PVM_SLOTS)
            out[:, col["attack"]] = np.select([hit & ((att == 3) | (att == 4)), hit & (att == 2)], [tgt, tgt + PVM_SLOTS], 0)
            out[:, col["prayer"]] = lut(PVM_OVERHEAD, len(OVERHEADS))[ov]
            out[:, col["boost"]] = bo
            P = POTIONS.index
            pick = [(fo & 1) == 1, po == P("brew"), (po == P("restore")) | (po == P("prayer")),
                    (po == P("ranging")) | (po == P("super_strength")) | (po == P("super_attack"))]
            out[:, col["consume"]] = np.select(pick, [1, 2, 3, 4], 0)
            out[:, col["move"]] = a[:, NAMES.index("step")]
        elif self.kind == "zuk":
            hit = (tgt >= 1) & (tgt <= BASE) & ((att == ZUK_ATTACK) | (att == ZUK_SPEC))
            out[:, col["attack"]] = np.select([hit, att == ZUK_HOLD], [tgt, ZUK_SLOTS + 1], 0)
            out[:, col["special"]] = (att == ZUK_SPEC).astype(np.int64)
            out[:, col["weapon"]] = a[:, NAMES.index("set")]
            fam = a[:, NAMES.index("familiar")]
            out[:, col["style"]] = np.where(fam <= 2, fam, 0)
            out[:, col["prayer"]] = lut(PVM_OVERHEAD, len(OVERHEADS))[ov]
            out[:, col["boost"]] = bo
            P = POTIONS.index
            out[:, col["consume"]] = np.select([po == P("brew"), (po == P("restore")) | (po == P("prayer")),
                                                (po == P("ranging")) | (po == P("super_strength")) | (po == P("super_attack"))], [1, 2, 3], 0)
            out[:, col["move"]] = a[:, NAMES.index("step")]
        else:
            out[:, col["attack"]] = np.select([att == 0, (att == 3) | (att == 4), (att == 5) | (att == 9)], [0, 1, 2], 0)
            out[:, col["target"]] = np.where(out[:, col["attack"]] > 0, tgt, 0)
            out[:, col["prayer"]] = np.select([ov <= 3, ov == 5], [ov, 4], 0)
            out[:, col["boost"]] = bo
            out[:, col["potion"]] = lut(BOSS_POTION, 9)[po]
            out[:, col["food"]] = fo
            out[:, col["move"]] = lut(BOSS_MOVE, 8)[mv]
            if self.familiar:
                out[:, col["familiar"]], out[:, col["inventory"]] = a[:, 8], a[:, 9]
            if self.leave:
                out[:, col["leave"]] = a[:, NAMES.index("leave")]
        for h in SAME:
            if h in col:
                out[:, col[h]] = a[:, NAMES.index(h)]
        return out

    def from_source(self, s: np.ndarray, obs: dict[str, np.ndarray]) -> np.ndarray:
        """The source's actions (N, its heads) as union actions (N, len(HEADS)): the inverse of to_source on what it can do."""
        n = len(s)
        col = {h: i for i, h in enumerate(self.heads)}
        h = lambda k: s[:, col[k]]  # noqa: E731
        u = np.zeros((n, len(HEADS)), np.int64)
        if self.kind in MACRO_KINDS:
            att, mel, mage = h("attack"), h("melee"), h("mage")
            u[:, 0] = np.select([att == 0, att == 1, att == 2, att == 4, att == 5], [0, np.where(mage >= 3, mage - 3 + MAGE0, np.clip(mage, 1, 2)), 3, 10, 9],
                                np.select([mel <= 1, mel == 6, mel >= 7], [4, 11, mel - 7 + SPEC0], mel + 3))
            u[:, 1] = (att > 0).astype(np.int64)
            u[:, 2] = h("prayer")
            u[:, 4] = lut({v: k for k, v in DUEL_POTION.items()}, 9)[h("potion")]
            u[:, 5] = h("food") + 2 * h("karambwan")
            if self.kind == "duel":
                u[:, 6] = h("move")
                u[:, 7] = np.where(h("move") == 3, h("farcast"), 0)
            else:
                head, moves, fams = MINI[self.kind]
                w = h("walk")
                u[:, 6] = lut({v: k for k, v in moves.items()}, 24)[w]  # the walk head (Castle Wars has 19 options)
                if self.kind == "pvp_xcastle":
                    u[:, NAMES.index("goto")] = lut({v: k for k, v in CW_GOTO.items()}, 24)[w]
                u[:, NAMES.index("step")] = np.where(w <= 8, w, 0)
                if self.kind in SLOTTED:
                    u[:, 1] = np.where(h("target") > 0, h("target") + 1, u[:, 1])  # a new focus: its slot's actor
                    if self.kind in ACT_HEAD:
                        u[:, NAMES.index("familiar")] = lut({v: k for k, v in fams.items()}, 24)[h(ACT_HEAD[self.kind])]
                        if self.kind == "pvp_xcastle":
                            u[:, NAMES.index("errand")] = lut({v: k for k, v in CW_ERRAND.items()}, 24)[h("act")]
                            u[:, NAMES.index("make")] = lut({v: k for k, v in CW_MAKE.items()}, 24)[h("act")]
                else:
                    bh = h(head)
                    u[:, NAMES.index("familiar")] = lut({v: k for k, v in fams.items()}, 8)[bh]
                    u[:, NAMES.index("leave")] = (bh == 1).astype(np.int64)
        elif self.kind == "pvp_xsteal":
            go, act, f = h("go"), h("act"), h("fight")
            u[:, 0] = np.select([f == 1, f == 2], [ATTACKS.index("melee"), ATTACKS.index("magic_ice")], 0)
            u[:, 1] = np.where(f > 0, h("target"), 0)
            u[:, 2] = np.where(h("prayer") == 4, 5, h("prayer"))
            u[:, NAMES.index("step")] = np.where(go <= 8, go, 0)
            u[:, NAMES.index("goto")] = np.where(go >= 9, go - 8, 0)
            u[:, NAMES.index("errand")] = act
            u[:, NAMES.index("make")] = h("make")
        elif self.kind == "pvp_fog":
            att, mv, g = h("attack"), h("move"), h("fog")
            u[:, 0] = np.select([att == 0, att == 1, att == 2], [0, np.clip(h("mage"), 1, 2), 3], np.where(h("melee") <= 1, 4, h("melee") + 3))
            u[:, 1] = (att > 0).astype(np.int64)
            u[:, 2] = np.where(h("prayer") == 4, 5, h("prayer"))
            u[:, 5] = (g == 5).astype(np.int64)
            u[:, 6] = lut({v: k for k, v in FOG_MOVE.items()}, 12)[mv]
            u[:, NAMES.index("step")] = np.where(mv <= 8, mv, 0)
            u[:, NAMES.index("familiar")] = lut({v: k for k, v in FOG_FAMILIAR.items()}, 8)[g]
        elif self.kind == "pvm":
            att, mel = h("attack"), self.melee(obs)
            u[:, 0] = np.select([att > PVM_SLOTS, att > 0], [2, np.where(mel, 4, 3)], 0)
            u[:, 1] = np.where(att > PVM_SLOTS, att - PVM_SLOTS, att)
            u[:, 2] = lut({v: k for k, v in PVM_OVERHEAD.items()}, 5)[h("prayer")]
            u[:, 3] = h("boost")
            c = h("consume")
            boost = np.where(mel, POTIONS.index("super_strength"), POTIONS.index("ranging"))
            u[:, 4] = np.select([c == 2, c == 3, c == 4], [POTIONS.index("brew"), POTIONS.index("restore"), boost], 0)
            u[:, 5] = (c == 1).astype(np.int64)
            u[:, NAMES.index("step")] = h("move")
        elif self.kind == "zuk":
            att, seen = h("attack"), (h("attack") >= 1) & (h("attack") <= BASE)
            u[:, 0] = np.select([att == ZUK_SLOTS + 1, h("special") == 1, seen], [ZUK_HOLD, ZUK_SPEC, ZUK_ATTACK], 0)
            u[:, 1] = np.select([seen, att == ZUK_SLOTS + 1], [att, 1], 0)  # the hold's target is actor 0's, unread
            u[:, 2] = lut({v: k for k, v in PVM_OVERHEAD.items()}, 5)[h("prayer")]
            u[:, 3] = h("boost")
            u[:, 4] = lut({1: POTIONS.index("brew"), 2: POTIONS.index("restore"), 3: POTIONS.index("ranging")}, 4)[h("consume")]
            u[:, NAMES.index("familiar")] = h("style")
            u[:, NAMES.index("step")] = h("move")
            u[:, NAMES.index("set")] = h("weapon")
        else:
            r = obs["general"][:, self.ranged_col] > 0.5
            att = h("attack")
            u[:, 0] = np.select([att == 1, att == 2], [np.where(r, 3, 4), np.where(r, 9, 5)], 0)
            u[:, 1] = np.where(att > 0, h("target"), 0)
            u[:, 2] = np.where(h("prayer") == 4, 5, h("prayer"))
            u[:, 3] = h("boost")
            u[:, 4] = lut({v: k for k, v in BOSS_POTION.items()}, 9)[h("potion")]
            u[:, 5] = h("food")
            u[:, 6] = lut({v: k for k, v in BOSS_MOVE.items()}, 8)[h("move")]
            if self.familiar:
                u[:, 8], u[:, 9] = h("familiar"), h("inventory")
            if self.leave:
                u[:, NAMES.index("leave")] = h("leave")
        for k in SAME:
            if k in col:
                u[:, NAMES.index(k)] = h(k)
        return u


def pending(delays: np.ndarray, queues: list[list[np.ndarray]], cap: int = CAP) -> np.ndarray:
    """The pending token from each row's reaction delay and its union actions on their way (newest first), laid out as
    rs_rl.latency.Reaction.pending lays out a source's: the delay one-hot (cap + 1), then cap slots of one-hot heads."""
    n, A = len(delays), sum(SIZES)
    off = np.concatenate([[0], np.cumsum(SIZES)[:-1]])
    x = np.zeros((n, cap + 1 + cap * A), np.float32)
    x[np.arange(n), np.minimum(delays, cap)] = 1.0
    for r, q in enumerate(queues):
        for slot, a in enumerate(reversed(q[-cap:] if cap else [])):
            x[r, cap + 1 + slot * A + off + a] = 1.0
    return x
