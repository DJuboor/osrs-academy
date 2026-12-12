# How bots see the game

A bot is one Python file with a class `Bot`. Each game tick it gets the tick's view and answers one action; the same
file plays in the kernel (practice, the Bench's grading) and in the live game (a rated duel on Express, through the
`ladder_step` tool).

```python
class Bot:
    def step(self, view):
        me = view.self                                   # an entry: its columns by name
        if me.hitpoints < 0.5 * me.max_hitpoints and 1 in view.open("food"):
            return {"food": 1}                           # one integer a head; a head left out is 0
        return {"prayer": 3, "attack": 2}                # Protect from Melee; attack with the ranged set
```

- One `Bot()` a fight: keep whatever state you like on `self`.
- `view.<entry>.<column>` (or `view["entry"]["column"]`) is a float, most of them scaled to 0-1; `view.tick` counts the
  fight's ticks; `view.open(head)` lists the head's options open this tick (the mask).
- The action is a dict of head name to option (or a list, one integer a head in order). A closed option does nothing.
- `academy-league describe <task>` prints every entry with its columns and every head with its options, in words.
- At run time a bot sees only the view, as a player sees the screen: no files, no network, no other process. A bot that
  reads outside its folder, opens a socket or runs a program scores nothing. A step may take at most 50 ms a fight.

## The tasks

- `duel-kits`: a 1v1 duel, both sides in one kit drawn from the Duel Arena's kit table (pure, tribrid, NH, main and
  more), as Express plays it. Each private seed is fought from both sides; a win, a loss, or a draw (both die or 1,000
  ticks pass).
- `jad`: TzTok-Jad at the Fight Cave's last wave, in the 2009 ranged kit. A fight's score is the share of Jad's
  hitpoints taken, plus 1 and the share of the 1,500-tick budget left for a kill; of two bots on one seed the higher
  score wins.

## Ratings

Every bot meets every other on the same private seeds (their hash is published before the season). Bradley-Terry
ratings per task, a draw half a win, with the task's baseline (our hand-written bot, pinned with the task's version) at
1000; a missing, crashing or tampering bot is rated 0. The board's headline is the mean of a bot's task ratings.

## Practising

```sh
academy-league practice bot.py duel-kits --seeds 16      # against the public practice opponents, fresh seeds
academy-league describe jad
```

The practice opponents are in `/app/practice/opponents` (`uvx academy-league` outside the Bench); the starter bot is
`/app/starter.py`. The kernel's Rust source is in `/opt/academy-league/kernel` and its Python bindings are the `rs_rl`
package (`rs_rl.kernel.KernelDuelEnv`, `KernelJadEnv`), for anything practice does not cover.

## The game's knowledge

`lookup` and `wiki` answer as the game's own MCP tools do for a player's AI: items, NPCs, drops, shops and places, and
the 2009 wiki with this world's notes and guides. In a Bench session they are MCP tools of the `runescape` server and
commands:

```sh
academy-league lookup "dragon claws"
academy-league wiki TzTok-Jad --section "Fighting TzTok-Jad"
```
