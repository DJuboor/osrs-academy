# Writing a skill

A skill is one Python module (`skills/<library>/<name>.py`, kebab-case name) that plays the game through `ctx` and
is judged by its own `verify` over two observations taken by the runner, one before `run` and one after. The runner
logs the player in, runs the module in its own process with a time budget, and records the result in the registry.
Your words about what happened are not the verdict; `verify(before, after)` is. (A resident's throwaway
`run_code` script is the body of a `run(ctx)` with this same `ctx`; nothing of it is kept.)

## Module shape (all six names required)

```python
NAME = "walk-east"  # kebab-case; also the file name
DESCRIPTION = "Walk a few tiles east of the current position."
ARGS = {"tiles": "how many tiles east to walk (default 3)"}
TAGS = ["walk", "movement"]
PRECONDITIONS = "Standing on open ground on floor 0; nothing blocks the way east."


def run(ctx, tiles=3):
    obs = ctx.observe(radius=2)
    x, y = obs["x"], obs["y"]
    ctx.log(f"at {x},{y}; walking {tiles} east")
    ctx.tool("walk_to", x=x + tiles, y=y)
    here = ctx.observe(radius=2)
    return f"now at {here['x']},{here['y']}"


def verify(before, after, tiles=3):
    return after["x"] - before["x"] >= 1 and after["y"] == before["y"]
```

- `run(ctx, **args) -> str`: do the work; return a one-line note. Every key of `ARGS` is a keyword argument
  with a default. Raise to report a failure you cannot recover from; the traceback comes back to the author.
- `verify(before, after, **args) -> bool`: decide success from the two `observe` snapshots only (position,
  `skills`, `inventory`, `equipment`, ...). Never from a flag `run` set. The same `**args` are passed.
- Plain Python, standard library only. No threads, no files, no network of your own: the game is `ctx`.

## ctx

| Call | What it does |
| --- | --- |
| `ctx.tool(name, **args)` | Call one game tool as this player (`player` is filled in for you). Returns the parsed JSON answer (a `dict` or `list`) or plain text. If the game refuses, raises `ToolError` whose message is the game's own ("Nothing named ... within 10 tiles", "You need an axe to chop down this tree"); catch it when you want to react, let it propagate when the skill cannot continue. |
| `ctx.skill(name, **args)` | Run another skill from the library (the character's own, then the commons) inside this one (same player, deadline and log) and get its note back. Reuse verified skills instead of re-writing their steps: a "fish and bank" skill calls the banking skill. The library and each skill's args are listed in the task. Its own verify does not run; yours judges the whole. |
| `ctx.observe(radius=10)` | Snapshot of the player (see below). Smaller radius is cheaper. |
| `ctx.sleep_ticks(n)` | Wait n game ticks; returns the last wait's `{x, y, busy, dialogue, messages}`. A tick is the world's tick (100 ms on the bench, 400 ms on the human world). |
| `ctx.log(line)` | Append a line to the skill log the author reads afterwards. `print` works too. |
| `ctx.deadline` / `ctx.time_left()` | Unix time the budget ends / seconds left. Loops must check `ctx.time_left()` and stop before it hits zero; at zero the runner interrupts `run` and counts it as an error. |
| `ctx.player` | The player's name. |

Not available to skills: `login`, `logout`, `copilot_*`, `library_*`. The caller owns the account.

## The observation

`observe` returns one dict: `x`, `y`, `z` (floor), `hitpoints`, `runEnergy`, `busy` (list of reasons; empty when
idle), `dialogue` (`null` or the open dialogue with its text and options), `skills` (`{"Woodcutting": {"level",
"max", "xp"}, ...}`), `inventory` (`[{"id", "name", "amount"}, ...]`, 28 slots; `count` is the same number), `equipment`, `npcs`,
`objects`, `items` (ground items) and `players` nearby, each with `name`, `x`, `y`, `distance` and `options`, then
`messages` (game chat since the last look) and `events`. Count an item with a helper (unstackable items take one
slot each, so sum the slots; name the helper so no argument of `run` shadows it):

```python
def n_items(obs, item):
    return sum(i["amount"] for i in obs["inventory"] if i["name"] == item)
```

## The tools

The exact list, with argument names, is given to you with the task. The ones most skills use:

- `interact(target, option, radius=10, maxTicks=50)`: click an option on the nearest NPC, object or ground item
  by its in-world name, then wait until the player is idle or a dialogue opens. Returns what happened, including
  the game messages, which say why something failed.
- `inventory_option(item, option)`: "Drop", "Eat", "Wield", ...; `use_item(item, target)`.
- `walk_to(x, y)` for short hops; `travel_to(x, y)` for anything far or through doors.
- `find(name, kind=None, limit=8)`: the nearest things with that name anywhere in the world, as lists by kind:
  `{"objects": [...], "npcs": [...], "items": [...]}`, each entry `{"name", "x", "y", "z", "distance", "options",
  "desc", "reachable"}`. A word of the name is enough, and `desc` (the examine text) tells generic names apart.
  Always index the kind: `hits = ctx.tool("find", name="Oak"); tree = hits["objects"][0]`.
- `ctx.sleep_ticks(n)`, `dialogue_continue`, `dialogue_choose(option)`.
- Shops and banks: `shop`, `shop_buy`, `shop_sell`, `bank`, `bank_deposit`, `bank_withdraw`.

Only tools in the list given with the task exist in this world; a name from another game (or another version of
this one) fails as an unknown tool. Actions already wait for the player to go idle; a repeating action (chop, fish, mine) usually needs a loop that
acts, then checks progress in a fresh observation, until the target or the deadline.

Never guess coordinates or names from memory of RuneScape: this world's map and names differ. `interact` only sees
`radius` tiles around the player, so when it answers "Nothing named X within N tiles", the thing is elsewhere:
`find` it by name (read the `options` of what comes back to learn the right target and option), `travel_to` its
`x, y`, then interact. The starting observation shows what is already in reach.

## What the library keeps

A library holds general routines, not errands. A draft is saved only when it passes all three rules:

1. **Parameterized**: `ARGS` names at least one argument, each is a keyword parameter of `run` with a default and
   `run` reads it, and no call passes a literal number as `x=` or `y=`. What varies between uses (which target, how
   many, where) is an argument; a destination comes from an argument, `find`, `places` or the observation. This is
   checked before the draft runs.
2. **Verified twice from different start states**: it runs from the start state, then again at once from the
   state its first run left, and `verify` must say yes both times. A skill that only works from one tile or one
   inventory is not general; a `verify` that says yes when the first run changed nothing does not measure the goal.
3. **Not a near-duplicate** of a skill already kept (by the words of name, description, tags and argument names).
   A duplicate is not saved: the existing skill is improved instead. A skill that calls the existing one with
   `ctx.skill` builds on it and is not a duplicate.

## What makes a skill good

- It states in `PRECONDITIONS` what must already hold (tools in the inventory, a place, a level); it does not
  silently assume them. Checking them at the top of `run` and raising a clear error is better than wandering.
- `verify` measures the goal itself (ten more logs, a level, a position), with the before snapshot as the baseline.
- Arguments make it reusable (which tree, how many, how far) instead of fixing one case.
- It stops on its own before the deadline and returns a note that says how far it got.
