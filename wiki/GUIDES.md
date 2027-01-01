# Step guides: the `<questhelper>` block

A step guide is a wiki page `wiki/pages/<Name>/Quick guide.wikitext` holding one `<questhelper>{json}</questhelper>`
block. Three readers use the same block: the wiki draws it as a checklist (`guides.py`), the game's `quest_helper`
tool answers from it for a player's actual state (`server/src/main/platform/agent/QuestHelper.kt`), and the client draws
that answer as its quest helper. A script can run a guide step by step without reading its prose: `just wiki
check` (the rules are `guides.validate`) fails on any step it could not.

## The guide

`quest` (`quest/<slug>`, `miniquest/<slug>` or `activity/<slug>`), `name`, `members`, `drafted`, `source`, `verified`
(the resident's run that completed it), `requirements {items[], recommended[], skills{}, quests[], questPoints,
notes}`, `order[]` (step ids in play order), `parts[]`, `steps[]`, `differences`, `rewards`.

A guide whose name is not in the game's quest list (a miniquest, an activity) has no stage: its steps key on
attributes, varbits, items and areas only, and it says when it is over with `complete` (a condition) or, when it can
be done again and again, how completions are counted with `counter` (see Activities).

An item is a name, or `{item, id, count, worn, alt[], note, consumed, from{how, name, x, y, z}, food, noted, until, spent}`.
A required item is listed until no step to come uses it; `until` says the last stage it is needed at, `spent` a
condition that ends the need (the thing made from it is held). A required quest is a name, or `{quest, started: true}`
when it only has to be under way.

`parts` splits a long quest into helpers of their own (Recipe for Disaster: its start, each guest and the last fight).
A part is `{id, name, title, started, done, progress, requirements, steps[]}`: the `name` the client's list shows (short:
a row holds about 25 letters), the wiki's heading for it, the conditions its state is read from, everything that part
needs, and its step ids in play order. Every step is in exactly one part. `progress` is the saved attribute that
counts the part's progress, where the quest's stage does not. A part can be required by its name, as a quest is.
`quest_helper` answers for a part by its name and for the whole quest by the quest's.

## Conditions

`when` on a step, `done` on a route leg, `expect` on a step, `ends` on a fight and `complete` on a guide are all the
same grammar. Every key given must hold.

| Form | Holds when |
|---|---|
| `stage: n` or `[low, high]` | the quest's stage is that |
| `has: [item...]` | carried or worn, at least `count` |
| `lacks: [item...]` | nowhere, the bank included |
| `worn: [item...]` | worn |
| `attribute: {key: true \| false \| n \| [low, high] \| null}` | the player's saved attribute is that (`null`: not set at all) |
| `varbit: {id: n \| [low, high]}`, `varp: {id: ...}` | |
| `varpbit: [[varp, bit, 0 \| 1]...]` | |
| `area: [x1, y1, x2, y2]` or `[..., z]` | the player stands inside |
| `near: {npc, radius}` | an NPC of that name is within `radius` tiles (10 if not given); `loc`: an object of that name; `item`: an item id on the ground |
| `loc: {id, x, y, z}` | the object at that tile is that id, as this player sees it (a rope another player tied) |
| `dialogue: true` | a dialogue is open |
| `level: {skill: n \| [low, high]}` | the skill's current level, drained or boosted (Prayer: the points left) |
| `unarmed: true \| false` | nothing worn or carried that Entrana refuses (weapons, armour, a familiar) |
| `diary: [name, level]` or `[name, level, task]` | that achievement diary tier (0 beginner/easy, 1, 2), or one task of it by index, is complete |
| `dragonslayer: {flag: bool}` | Dragon Slayer's own saved flags |
| `any: [cond...]`, `not: {cond}` | |

The current step is the first whose `when` holds (an `optional` step gives way to a later required one; `kind:
recovery` steps are for a bad state and are left out of the remaining list).

## A step

`id`, `text` (for people), `when`, and what a script does:

**Target**: `{npc | loc | obj: <knowledge-store slug>, name, x, y, z}`: the name the game shows and a tile; `spawned:
true` for a thing put there during play, which the store cannot place.

**Action**: one call each.

| Form | Call |
|---|---|
| `{option}` with a target | `interact(target.name, option, x, y)` |
| `{use}` with a target | `use_item(use, target.name, x, y)` |
| `{use, on}` | `use_item(use, on)`: one backpack item on another |
| `{option, item}` | `inventory_option(item, option)` |
| `{spell}` | `cast_spell(spell, target.name)` |
| `{emote}` | `emote(name)`: an emote where the step stands (a dance for an heir in her room) |
| `{familiar_special: true}` | `familiar_special(target.name)`: the summoned familiar's special move (Wolf Whistle's Howl) |
| `{bank: "withdraw"}` | `bank_withdraw` each of the step's `items` (at the nearest bank) |
| `{bank: "deposit"}` | everything carried and worn goes into the bank except the step's `items`: `inventory_option(item, "Remove")` for each worn piece, then `bank_deposit("all but ...")` (at the nearest bank) |
| `{travel: true}` with a target tile | `travel_to(x, y, z)` |
| `{wait: true}` with an `expect` | do nothing until `expect` holds |

`dialogue` is the option texts to pick, in order, when they are offered; nothing else of a conversation belongs in a
guide. `input` is the number or text typed into an input box the step's action or conversation opens ("Enter
amount:"), answered with the `input` tool. `items` is what the step needs carried. `route` is the legs on the way (each
`{text, target, action, dialogue, input, items, note, done}`; a leg with no action is walked).

A step with none of those actions is still executable when it has `puzzle` or `light` (the server holds this player's
answer: `quest_helper` returns `clicks`, `repairs`, `light_next` or the open puzzle for `solve_puzzle`), `clicks`
written in the guide (`[{interface, component}]` or `[{object, x, y, z, option | use}]`: a fixed sequence, pressed
after the step's action when it has one, which opens the screen), or a `fight`. A floor of trap tiles needs nothing here: `travel_to` walks this player's own safe tiles and `quest_helper`
lists them as `safe_tiles`.

**`judgement: "<reason>"`** marks the rest: a step no single form covers (a timed dodge, a choice among routes, a
hand-over between players). A script records it as needing judgement and does not attempt it. It is the last resort.

**`expect`** (optional): what holds once the step is done, for a runner to check after acting. Leave it out where
"the current step changed" says enough; write it where the step is repeated until something is true (kill until a
drop, mine four ores) or where the step's `when` does not end when the action succeeds. The client does not draw it.

**`repeat`** (optional, with `expect`): how many times a runner may repeat the action before giving up, for a step done
many times over until its `expect` holds (rake until 75% support: 150). Without it a runner stops after 15.

**`fight`** (on a step that is a fight): `{npc, id, x, y, z, count, ends, requires}`.
- `npc` and `id`: the name shown and the NPC id in the quest's code.
- `x, y, z`: where it stands; or `appears: "<what brings it out>"` when the step's own action, a dialogue or a
  cutscene puts it beside the player.
- `count`: how many must die (1 if not given).
- `ends`: `"death"`, or the condition that ends the step (a drop held, a stage reached).
- `switch`: `{melee, range}`, two weapons by name, for opponents that pray against the last blow's style:
  `quest_helper` names the one to `wield` before each blow (the step's `puzzle` says whose prayer it reads).
  `{armour, broken}` is the same for the TokTz-Ket-Dill: one weapon until its armour breaks, another after. With a `pray` it names the prayer to have on as well (the
  Balance Elemental's forms).
- `requires` (only when it is true of the fight): `{weapon, prayer, safespot {x, y, z}, phases, note}`: the weapon
  that alone can hurt it, the prayer without which it cannot be survived, the tile to stand on, the number of forms
  it has, and anything else a fighter must do, in one line.

A fight with another player (Fist of Guthix's hunted) is `{player: "hint arrow", ends, requires}`: the one the hint
arrow is on, attacked with `player_option` once a script has walked to where the arrow points; the step's target is
where to wait for them.

`combat` stays the note for people. A step whose `combat` only warns of attackers on the way has `fight: "ambient"`:
nothing has to die.

Other keys: `note`, `teleports`, `kind` (`recovery`), `optional`.

## Activities

Anything that is not a quest (a minigame round, an achievement diary tier, a random event, a skilling method) is the
same block with three differences.

- `quest` is `activity/<slug>` and `activity` names the kind: `minigame`, `diary`, `random-event`, `skill`.
- `setup` is the arguments of the fixture world's `setup` tool that put an account at the start (stats, items,
  position, the random event to start).
- No stage. The start is the first step in `order`; the loop is the steps after it, each chosen by its `when` as in
  a quest; and one completion is `complete` holding (a diary tier, a random event: done once) or, for something
  repeated, the `counter` going up: `{item, id}` (a reward item's count, carried or banked), `{attribute: key}`,
  `{varbit: id}` or `{varp: id}`. `quest_helper` reports `completions`, the counter's value now, so a runner counts
  a completion each time it rises and goes round again from the first step whose `when` holds.

`quest_helper {quest: "<name>"}` reads an activity or a miniquest by its guide's name. Three are written as proof:
[[Lumbridge Diary (Beginner)/Quick guide]], [[Drill Demon/Quick guide]] and [[Fist of Guthix/Quick guide]].
