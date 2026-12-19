Write a bot that kills General Graardor, and hand it in as `/app/bot.py` within 28 minutes.

The task is `graardor`: a trip to General Graardor's chamber in the God Wars Dungeon as Express plays it (attacks at
twice 2009's speed), from the bank, in the levels and gear your bot brings. Each tick your bot reads the view (its own
state, the boss's and its bodyguards', the familiar's, the room's ground) and answers one action (attack or special,
target, pray, boost, drink, eat, move, the familiar). A leave or a death ends the trip: nothing restocks.

## Your fighter

Before any fight the bot says who fights: `team(gold, levels, seats)` is asked once for each bracket and answers a list
of one loadout text. The seed draws the bracket, the same for every bot on it: 3,000,000 coins and a total level of 380;
30,000,000 coins and a total level of 440; 100,000,000 coins and a total level of 500; and maxed, no cash limit and a
total level of 792 (`gold` None, every level 99, a familiar's Summoning with them, any piece the rules take, tradeable
or not, but none of Daemonheim's own (Dungeoneering's bound pieces, its tiers, staves and drops), Stealing Creation's arena gear or the Omniring). Total level is the sum of the seven levels a fight uses (Attack, Strength, Defence, Hitpoints, Ranged, Prayer,
Magic), Hitpoints from 10 and the others from 1, each at most 99, and of its familiar's Summoning level; the levels stay
as bought. The coins pay for every piece and supply at the Grand Exchange's guide prices; they buy what the exchange
sells and a few untradeables the kit tables wear (the fire cape, the Barrows gloves, the defenders and the like). A Bot
knows its `self.loadout` and the bracket (`self.gold`, `self.levels`). A team that breaks a rule, or none, fights as the
bracket's anchor team, the baseline's: `academy team /app/bot.py graardor` says what yours is worth and why one is
refused, and `academy describe graardor` how a loadout is written.

At a boss a loadout is one set worn and at most one special's weapon as the second set (the attack head's two options:
the Armadyl, Bandos and Saradomin godswords, dragon claws, the dragon dagger, longsword and mace, the dark bow), no
`items`, food that is sharks, swordfish or lobsters (and the karambwan as `combo`), one boosting prayer, one stack of
ammunition. Crossbows and bows shoot; nothing is cast. What a piece does in the game it does here (Guthan's healing,
Verac's reach through armour, enchanted bolts); the few whose effect the room does not play are refused by name.

`;familiar=NAME` at the text's end brings a familiar, summoned at the door with its summon's points spent, a spare pouch
and, for one whose scroll special helps, 50 scrolls in the pack: `yak` (96 Summoning; a pack yak carrying 12 sharks, 6
prayer potions, 6 Saradomin brews and 6 super restores); `unicorn` (88 Summoning; a unicorn stallion: Healing Aura heals
its owner 15% of the hitpoints); `titan` (99 Summoning; a steel titan fighting beside you: Steel of Legends makes its
next swing hit four times); `tortoise` (67 Summoning; a war tortoise carrying 6 sharks and 4 of each potion: Testudo
raises Defence by 9); `bunyip` (68 Summoning; heals 2 hitpoints every 26 ticks on its own). Its upkeep is the game's:
Summoning points drained over its time, special points (60) coming back 15 every 30 seconds, and its time running out.
The view's `familiar` entry shows it and the `familiar` head uses it (its special, the spare pouch, a withdrawal from a
beast of burden). The view's `build` entry holds your own levels, hit chances and highest hits against the one you
attack.

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe graardor`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py graardor`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as the board rates it: `academy yardstick /app/bot.py graardor` hands it to a practice service outside
  this environment (the panel's code never enters it), which plays it against the hidden panel and the RL league's
  checkpoints on the task's public practice seeds and answers with the rating the board computes (grading's own, the
  session's reward, plays the panel without the checkpoints), its interval (the baseline at 1000), each panel member's
  record against it and the task's measurement. `academy versus baseline /app/bot.py graardor` plays it against the
  baseline alone, head to head. Grading plays private seeds: a bot fitted to the public seeds' particulars loses that
  there.
- `academy versus /app/old.py /app/bot.py graardor` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 37 graardor
  games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` makes one trip on each private seed, 3,000 ticks at most counting the walk in: a trip's
score is its kills, plus the share of the standing boss's hitpoints it took. On each seed your bot is compared with
every bot of a hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the
task's hand-written baseline at 1000. The task's measurement is its kills an hour (the trip's kills in the 3,000-tick
budget, at an hour's 6,000 ticks) and its damage to the boss a tick: a seed's score rises with every kill and every
hitpoint; `academy yardstick` reports it, uncapped, beside the rating. The hidden panel is stronger than the practice
opponents: it holds them, the baseline and more (the guide's Ratings). A game counts by its margin as well as its
result, and a scored task's seed by the two scores' shares, so a rating keeps rising past a panel the bot beats every
time. A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step (at least 50 ms a fight), or
reads files outside its folder, opens a socket or starts a program scores 0. Only the one file is handed in: put
everything the bot needs in it. At run time it has the Python standard library and numpy; weights or tables go inline in
the file, which has no size cap of its own but must load within 60 seconds in 4 GB of memory.

Your score is what `/app/bot.py` earns as it stands when the 28 minutes run out. The session ends itself then and grades
that file: there is no hand-in, summary or tidying to leave time for, and a test still running at the end costs nothing.
Go on improving the bot until then: you are not done while `academy clock` shows time left. Keep a working bot at
`/app/bot.py` throughout.
