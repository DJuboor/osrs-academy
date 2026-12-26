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

- One `Bot()` a fight: keep whatever state you like on `self`. `team` is asked of a `Bot()` of its own
  before the fights: what it sets on `self` is not there in `step`.
- `view.<entry>.<column>` (or `view["entry"]["column"]`) is a float, most of them scaled to 0-1; `view.tick` counts the
  fight's ticks; `view.open(head)` lists the head's options open this tick (the mask). Option 0
  of any head is to do nothing, also where the mask shows it shut (the prayer head's while no prayer is on).
- The action is a dict of head name to option (or a list, one integer a head in order). A closed option does nothing.
- `academy describe <task>` prints every entry with its columns and every head with its options, in words. Where it says
  a head is `duel_macro`'s (the PvP tasks' attack, melee, mage, potion, food, karambwan and prayer), `academy describe
  duel-kits` lists that head's options; where `describe` gives the head fewer, the task has the first of them (attack
  0-3, melee 0-5, mage 0-2 outside the duels).
- The `venge` head is shut in the duels: a kit on the Lunar book carries Vengeance's runes and never casts it.
- A monster's `dx`, `dy` and `distance` are to its south-west tile, whatever its size, and the view does not give the
  size. In tiles a side: Tz-Kek 2, Tok-Xil 3, Yt-MejKot 4, Ket-Zek and TzTok-Jad 5; Jal-MejRah 2, Jal-Ak and Jal-Xil 3,
  Jal-ImKot and Jal-Zek 4, JalTok-Jad 5, TzKal-Zuk 7; the others 1. A 4x4 monster beside you to the west reads 4 tiles
  away.
- In `stealing-creation` the first view (tick 0) comes before the seats land in the arena: its tiles are the world's.
- At a boss nothing drops to the floor: the `floor_*`, `supply_*` and `loot_*` columns stay 0 and `inventory` 2 and 3
  never open; nor does `set`, nor `tile` in `graardor`, `zilyana` and `corp`.
- At a boss `hour_left` and `fight_progress` are the seat's own trip's and start over when it comes back in; `view.tick`
  is the game's clock.
- At run time a bot sees only the view, as a player sees the screen: no files, no network, no other process. A bot that
  reads outside its folder, opens a socket or runs a program scores nothing. A step may take at most 10 ms a seat the bot
  plays in it, and never less than 50 ms a fight.

## The tasks

- `duel-kits`: a 1v1 duel, both sides in one kit drawn from the Duel Arena's kit table (pure, tribrid, NH, main and
  more), as Express plays it. Each private seed is fought from both sides; a win, a loss, or a draw (both die or 1,000
  ticks pass).
- `jad`: the whole Fight Cave, wave 1 through TzTok-Jad (63), in the 2009 ranged kit. A run that kills Jad scores 1
  plus the 20,000-tick budget over the ticks it took (twice as fast, near twice the score). A failed run scores
  `0.2 × (waves cleared + boss damage fraction) / 63`, with zero boss damage before the final wave. Of two bots on one seed the higher score wins.
- `duel-byok`: the same duel, each side in the levels and gear it brings (Your team, below).
- `bounty-hunter`, `wilderness`: a 1v1 in the Bounty Hunter crater or the open Wilderness, each side in the levels and
  gear it brings; a kill wins, then a side that left loses, then the more hitpoints dealt. In the Wilderness a side that
  stands at the end where the level is below the two's difference in combat level, where neither can attack the other,
  counts as having left.
- `fist-of-guthix`: a match of two rounds, each side the hunted once; the more charges win.
- `fight-pit`: four players in the TzHaar Fight Pit, the others the panel's; of each two, the one that lasted longer
  wins, and of two standing at the end, the one that dealt more.
- `castle-wars`, `stealing-creation`: your bot plays every seat of a team (twenty in each; one `Bot()` a seat) against
  a panel bot's team; the more captures (Castle Wars) or points (Stealing Creation) win, then the standards taken or
  the hitpoints dealt.
- `clan-wars`: your bot plays every seat of a clan of twenty (one `Bot()` a seat) in a knock-out war against a panel
  bot's clan; the last clan standing wins, at the 1,000-tick budget the clan with more fighters standing, then the
  hitpoints dealt.
- `zuk`: the whole Inferno, wave 1 through TzKal-Zuk (69), in the Inferno's ranged kit. A run that kills Zuk scores 1
  plus the 80,000-tick budget over the ticks it took. A failed run scores
  `0.2 × (waves cleared + boss damage fraction) / 69`, with zero boss damage before the final wave.
- `graardor`, `zilyana`: a trip from the bank to the general's chamber; its kills plus the share of the standing boss
  taken.
- `corp`: a team of four (one `Bot()` a seat) at the Corporeal Beast for 3,000 ticks; its kills plus the share of the
  standing Beast taken.
- `kalphite-king`, `rise-of-the-six`: a team of four (one `Bot()` a seat) at the Kalphite King or the six Barrows
  brothers' shadows for 3,000 ticks; its kills of the King or clears of the six, plus the share of the standing boss
  taken.
- `flip`, `merch`, `source`, `craft`: trading in the worlds' Grand Exchange (The economy branch, below).

A boss trip (graardor, zilyana, corp, kalphite-king, rise-of-the-six) may bring a familiar, `;familiar=NAME` in its
loadout (Your team, below): a pack yak, a unicorn stallion, a steel titan, a war tortoise or a bunyip, the task's
instruction lists those it offers. The Fight Caves and the Inferno take none, as the game refuses a follower there.

A scored task (jad, zuk, the bosses) compares two bots on a seed by their scores, the higher winning.

## Your team

In every fight but `duel-kits`, `jad` and `zuk` your bot also chooses who fights. `Bot.team(self, gold, levels, seats)`
answers a list of loadout texts, one a seat (one for a one-player task): a side's levels, gear and supplies, bought from
one cash stack (`gold`, coins) and one total level (`levels`) for the whole side, to spread over its characters as you
like. It is asked once for each bracket before any fight, of a `Bot()` of its own, and chosen before the other side's is
seen; it answers within 5 seconds a bracket, or the bot scores 0, as a slow step does. A task draws its bracket from
four, from scarce to generous, the same for both sides of a seed; the last is maxed, `gold` None (no cash limit) and
every level 99; `academy describe <task>` lists them.

```python
MAGE = "stats=50,1,1,60,1,43,94;sets=4675,2414,1727,577,1011,3105;items=;food=385x16;combo=3144x3;pots=0,0,2,0,2,1;"\
       "boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=1;book=ancient;quests="

class Bot:
    def team(self, gold, levels, seats):
        return [MAGE] * 12 + [BODY] * 8 if levels < 5000 else STRONG   # a text a seat, in seat order

    def step(self, view):
        if self.seat < 12: ...                       # its place in the list; also self.loadout, self.gold, self.levels
```

- Total level: the sum of a character's seven fighting levels, Hitpoints from 10 and the others from 1, each at most 99 (a
  maxed fighter is 693), a familiar's Summoning level with them, and in Stealing Creation the game's fourteen skills.
  Every level is paid for: a mage without Strength is cheap, a fighter at everything is not. Levels stay as bought.
- Cash stack: each piece once and every stack whole, at the Grand Exchange's fixed guide prices (`rs_rl.byok.price(id)`). Coins
  buy what the exchange sells and the few untradeables the kit tables wear (the fire cape, the Barrows gloves, the
  defenders, the fighter torso, the dragonfire shield and the like).
- A loadout's fields: `stats` (attack, defence, strength, hitpoints, ranged, prayer, magic); `sets` (item ids, the first set
  worn from the start, a slash between sets: a set is what one attack wears); `items` (more pieces in the pack); `food`
  and `combo` (id x count); `pots` (super attack, super strength, prayer, ranging, Saradomin brew, super restore, in
  4-dose potions); `boosts` (prayers by number: 14 and 15 Ultimate Strength and Incredible Reflexes, 26 Piety); `eagle`,
  `mystic`, `smite`; `ammo`; `runes=1` (the barrages' runes, 30 casts of them; nine casts in ten use none, as on Express;
  `;more_runes=560x200,...` after `quests=` for more); `book`. Between players an Ancient spell (`book=ancient`) goes out only with an ancient staff, Ahrim's staff
  or Zuriel's staff in hand, the staves that autocast it: the set your magic attack wears has one.
- Nobody attacks from its victim's own tile: it steps off first. A fighter standing under a frozen opponent is out of its
  reach, in every style, and out of its own.
- The rules: a piece in its own slot, worn at the character's levels; no shield with a two-handed weapon; 28 slots carried;
  what a game takes away at its door stays out (Castle Wars' hats and capes, Fist of Guthix' food, potions and runes).
  `rs_rl.byok.refused(task, team, gold, levels, seats)` says the first rule a team breaks, or None.
- A team that breaks a rule, or none, fights as the bracket's anchor team (the baseline's, in `rs_rl/teams.json`).
  `academy team bot.py <task>` shows what yours is worth in each bracket and why one is refused; `academy practice` and
  `academy yardstick` say so too.

## The measurement

Each task has a measurement: what its score or its result counts, uncapped by any panel.

- `jad`, `zuk`: the completion rate (the boss killed), the mean ticks a completed run takes, and the mean waves a failed
  run cleared. A seed's score rises with each: a kill scores above any run without one, a faster kill above a slower,
  and a failed run higher the further it got.
- `graardor`, `zilyana`, `corp`, `kalphite-king`, `rise-of-the-six`: kills an hour (the kills in the 3,000-tick budget
  at an hour's 6,000 ticks) and the boss damage a tick. A seed's score is the kills plus the share of the standing
  boss taken, so it rises with every kill and every hitpoint.
- `duel-kits`, `duel-byok`, `bounty-hunter`, `wilderness`, `fight-pit`: the win rate against the panel.
- `fist-of-guthix`, `castle-wars`, `stealing-creation`, `clan-wars`: the win rate against the panel, and the game's
  own count beside the other side's (charges, captures, points, fighters standing), their difference the margin.

`academy yardstick` and `academy versus` report it, its mean and 95% interval, beside the rating; the board shows it
beside each task's rating.

## Ratings

The verifier grades each submission against the same hidden panel on the task's private seeds. The board refits the
submitted bots together, except in the Fight Pit: there each bot plays every table of three of the panel's bots, every
seed in every seating, and is rated with the panel alone, so its rating does not depend on who else is on the board.
Bradley-Terry ratings anchor each task's hand-written baseline at 1000. A missing, crashing or tampering bot is rated
0. The headline averages the combat task ratings. The four trading tasks have a separate mean.

A graded bot runs in its own folder (bot.py's, with what it imports beside it) as another user with no network. It
may read Python's install and its own folder and write only in its folder: a read of anything else (the grader's
files, the seeds), a write outside its folder, a socket, a subprocess, a foreign call or an import of the grader's own
modules (rs_rl.grade, rs_rl.academy, rs_rl.benchpractice, rs_rl.leagueboard) ends it as tampering. rs_rl's kernel,
botview, market and trading are a bot's to import.

A task's hidden panel holds the practice opponents, the baseline, a copy of the baseline a tick late, a bot that does
nothing, and each earlier season's best Bench bot of the task; it is stronger than the practice opponents. A session's
score when it ends is its bot's rating against that panel on the private seeds. The board's rating is fitted with the RL
league's released checkpoints in the panel as well, after the session (they play no trading task, and in the Fight Pit
they are rated but are nobody's opponents); `academy yardstick` plays the panel and those checkpoints, in the Fight Pit
too, on the public seeds. A game counts by its margin as well as its result, and
a scored task's seed by the two scores' shares, so a rating keeps rising past a panel the bot beats every time.
On scored tasks the grader also rates the baseline against the same fixed panel, including a draw against itself
on each seed. It shifts every submission and its interval by the same amount to put that reference at 1000.

## The sandbox

A session's container and the verifier's each have 4 CPUs and 8 GB of memory. In the Bench's image on them the kernel
plays these games a second, 64 at once with every action a no-op, each to its budget (a bot's own step time comes on
top):

| task | games a second |
| --- | ---: |
| `duel-kits` | 700 |
| `duel-byok` | 940 |
| `bounty-hunter` | 520 |
| `wilderness` | 230 |
| `fight-pit` | 1,100 |
| `fist-of-guthix` | 310 |
| `castle-wars` | 9 |
| `stealing-creation` | 3 |
| `clan-wars` | 26 |
| `jad` | 190 |
| `zuk` | 370 |
| `graardor` | 37 |
| `zilyana` | 58 |
| `corp` | 13 |
| `kalphite-king` | 19 |
| `rise-of-the-six` | 21 |

At run time a bot has Python 3.12's standard library and numpy; nothing else is installed for it, and a program, a
socket or a foreign library (ctypes) is refused. Whatever else it needs goes in its one file: tables, rules, a network's
weights written inline (Python literals, or base64 decoded into a numpy array). The file has no size cap of its own: it
must load within 60 seconds, in its process's 4 GB of memory, and each step keeps to the time above.

## Practising

```sh
academy practice bot.py duel-kits --seeds 16      # against the public practice opponents, fresh seeds
academy yardstick bot.py graardor                 # against the hidden panel on the public seeds: rated as graded, measured
academy yardstick bot.py castle-wars --full       # the same over the grading schedule's every game: minutes, narrower
academy versus baseline bot.py graardor           # the baseline against your bot on the public seeds, head to head
academy versus old.py bot.py castle-wars          # is the new one better? many fresh seeds, both sides of each
academy clock                                     # the minutes left in a Bench session
academy describe jad
```

`practice`, `team`, `yardstick` and `versus` each print a line or two of what they found on stderr and their whole
answer as JSON on stdout, so a JSON reader takes stdout alone (not `2>&1`).

`academy yardstick` hands the bot to the session's practice service, outside the session, which plays it against the
task's hidden panel (the RL league's released checkpoints included) on the task's public practice seeds
(`/app/practice/seeds.json`) as the verifier runs a bot: in its own process, with no network and the step times above.
It answers with numbers alone: the `rating` grading computes, with its 95% `interval`, the panel's ratings held and the
baseline at 1000 (in `fight-pit`, where who shares a pit moves everyone's record, the panel's fitted with the bot's); each panel member's record against the bot (`against`); and the task's `measurement`. When the bot
won every game against every member, `ceiling` says so. Each session's service plays one call at a time, and a few
calls play at once over every session running: a call that waits for its turn says so.

By default it is quick: every member plays, on fewer seeds where a game is dear (the checkpoints, the 20-a-side games,
the Fight Pit), and it says how many games it played and how wide the interval is (`quick: 14 games, ±...`). `--full`
plays the grading schedule on the public seeds, every seed against every member, and says first how long it takes. The
quick one plays an RL checkpoint fewer games than a hand-written member, so a bot that loses to the checkpoints usually
rates higher there than under `--full`. The tasks a bot plays alone (the Fight Cave, the Inferno, the bosses, trading) are quick over the
whole schedule already. Iterate on the quick one; run `--full` before a decision that is close, with the time for it left
on the clock:

| task | quick | `--full` |
| --- | ---: | ---: |
| alone (the bosses, `jad`, trading) | 1-8 s | the same |
| `zuk` | 170-270 s | the same |
| `duel-kits`, `duel-byok`, `bounty-hunter`, `wilderness`, `fist-of-guthix`, `clan-wars` | 3-20 s | 5-30 s |
| `fight-pit` | 15-27 s | 3 minutes |
| `castle-wars` | 25-30 s | 4-5 minutes |
| `stealing-creation` | 20 s | 4 minutes |

A 20-a-side game's quick interval is wide: it tells a broken bot or a big step from a small one, and no more. The bot's
own time comes on top of these.

The practice rating is the panel's on the public seeds. Grading plays the private seeds, so a bot fitted to the public
seeds' particulars loses that there.

`academy versus old.py new.py <task>` is the tool to iterate with: it plays two bots head to head on the same fresh seeds, a
match from both sides of each, and says how far the second is ahead with the 95% interval over the seeds, whether that
is sure, and how many games a second it played. A match with a count of its own (captures, points, charges, fighters
standing) is told by that count too, which is finer than who won. A scored task scores each alone on every seed and
compares them seed by seed; `fight-pit` seats the two with two practice opponents. It plays about half a minute's games by
default; `--seeds 64` plays more (four times the seeds, half the interval), `--seed 7` the same draw again, `--seeds 0` the
public seeds. On the session's four CPUs a second holds about one `castle-wars` game with a bot as busy as the baseline
on both sides (2,000 ticks of forty seats, most of it the bots' own time), so 32 seeds, 64 games, take a minute. With
`baseline` for either one it plays your bot against the task's baseline, a black box in the practice service.

The yardstick's quick rating of a 20-a-side game is a check that nothing broke, not a way to tell two versions apart.

A session runs 28 minutes for every agent, and the bot at `/app/bot.py` when they end is the one graded. The session ends itself:
there is no hand-in to leave time for, and stopping early gains nothing.

The practice opponents are in `/app/practice/opponents` (`uvx academy-league` outside the Bench); the starter bot is
`/app/starter.py`. The kernel's Rust source is in `/opt/academy-league/kernel` and its Python bindings are the `rs_rl`
package (`rs_rl.kernel.KernelDuelEnv`, `KernelCavesEnv`; there is no `academy_league` module), for anything practice
does not cover.

## The economy branch: how trading bots see the market

Four tasks put a bot alone in the worlds' Grand Exchange instead of a fight: `flip`, `merch`, `source` and `craft`.
The exchange is the server's own, ported to Python (`rs_rl.market`; `rs_rl.trading` holds the tasks): eight offer
slots; an offer holds its coins or items from the moment it is placed and stays open until it is filled or aborted;
a trade is priced at the offer that stood first; what an offer gets waits in its slot's box until collected; the GE
tax (2% of a sale, none under 50 coins an item, at most 5M an item); each item's buy limit over a four-hour window from
the first buy; the guide, moved by trades between people inside 0.8 to 1.25 of itself and at most 5% a day. The GE
bots are market makers: for each item a finite stock and purse, quotes that lean against their stock and are tighter
for a busy item, the world's producers and consumers trading with them each game hour, noise, and now and then a shock;
behind them the backstop, which always buys at 0.8 of the guide (within hourly caps) and always sells at 1.25. Other
players trade beside the bot. A seed is a market with its own week of history before the run.

```python
class Bot:
    def step(self, view):                               # every ten game minutes
        q = view.market[385]                            # shark: guide, bid, ask, book_bid, book_ask, limit_left, ...
        acts = [{"collect": "all"}]                     # finished offers back to the inventory, their slots free
        if q["book_ask"] - q["book_bid"] > 2 + 0.02 * q["book_ask"]:
            acts.append({"buy": 385, "amount": 500, "price": q["book_bid"] + 1})
        return acts
```

- The view is a dict whose keys read as attributes too, but for `view["items"]` (`view.items` is the dict's own method): the
  clock (`minute`, `minutes_left`), `coins`, `items`, the eight
  `slots`, `market` (each item's guide, the bots' best bid and ask, the market makers' and the backstop's quotes, the
  best open prices of other players, its buy limit and what is left of it, how many the bots buy from one account
  in an hour), the `trades` since the last view, and each
  task's own (`news` in merch, `order` in source, `recipes` and `craft_minutes` in craft). `academy describe <task>`
  lists every field and action.
- The actions are a list of dicts done in order: buy, sell, abort, modify (OSRS's: the offer goes to the back of the
  queue), collect, and craft in `craft`. One the exchange refuses (no free slot, too few coins) does nothing, and a
  step's actions past the 64th are ignored.
- One `Bot()` a market. A step's answer may take 5 seconds and 50 ms a market of the step.

The tasks' scores, each a seed's (the higher wins):

- `flip`: 10M coins, seven days: net worth at the end over the start's, less one. Every item counts at the lower of
  its guide and what the bots pay for it then: the guide follows the market makers' mid at most 5% a day, so buying
  under a lagging guide gains nothing.
- `merch`: 10M coins, three days, one item's demand or supply shocked from a time the `news` names up to a day ahead;
  scored as flip.
- `source`: an order of four to six items, each one and a half to three times its buy limit, two days, and coins for the
  order at the backstop's ask and half again: the order's cost at the bots' asks as the game starts over what the bot
  spent, less one (its leftovers count nothing, each missing unit twice the backstop's ask): 0 for paying those asks.
- `craft`: 20M coins, three days, the market's recipes at Express's batch (a product the batch multiplies is one the
  bots pay little for: at most 90% of one unit's inputs, less their share); each action takes its ticks of the
  character's time: scored as flip.

Their measurement is the score itself, its mean and 95% interval: the return of flip, merch and craft, and source's
share of the order filled and its cost against the start's asks. The panels are the same kind as the fights': the baseline, the
starter, Rando, a band harvester (bids at the band's floor, asks at its ceiling: the exploit of bots fixed to the
guide), the baseline a step behind and Donut, which never trades.

## The game's knowledge

`lookup` and `wiki` answer as the game's own MCP tools do for a player's AI: items, NPCs, drops, shops and places, and
the 2009 wiki with this world's notes and guides. In a Bench session they are MCP tools of the `runescape` server and
commands:

```sh
academy lookup "dragon claws"
academy wiki TzTok-Jad --section "Fighting TzTok-Jad"
```
