Write a bot that wins Fist of Guthix matches, and hand it in as `/app/bot.py` within 28 minutes.

The task is `fist-of-guthix`: RuneScape 2009's Fist of Guthix as Express plays it (attacks at twice 2009's speed), a 1v1
match of two rounds in the arena north of Varrock, each side the hunted once: the hunted gathers charges with a wielded
stone of power (more nearer the Fist, which drains and hurts it; the houses shelter it), the hunter tries to kill it.
Each side brings its levels and gear, without food, potions or runes: the game hands out its bandages, runes and tele-
orb. Each tick your bot reads the view (its own state, the opponent's, the match's) and answers one action (attack,
pray, move, take or wield a stone, pass a house's barrier, bandage, the orb, run).

## Your fighter

Before any fight the bot says who fights: `team(gold, levels, seats)` is asked once for each bracket and answers a list
of one loadout text, chosen before the other side's is seen. The seed draws the bracket, the same for both sides:
1,000,000 coins and a total level of 450; 10,000,000 coins and a total level of 450; 100,000,000 coins and a total level
of 450; and maxed, no cash limit and a total level of 693 (`gold` None, every level 99, any piece the rules take,
tradeable or not, but none of Daemonheim's own (Dungeoneering's bound pieces, its tiers, staves and drops), Stealing Creation's arena gear or the Omniring). Total level is the sum of the seven levels a fight uses (Attack, Strength, Defence, Hitpoints,
Ranged, Prayer, Magic), Hitpoints from 10 and the others from 1, each at most 99: a maxed fighter is 693. The coins pay
for every piece and supply at the Grand Exchange's guide prices; they buy what the exchange sells and a few untradeables
the kit tables wear (the fire cape, the Barrows gloves, the defenders and the like). A Bot knows its `self.loadout` and
the bracket (`self.gold`, `self.levels`). A team that breaks a rule, or none, fights as the bracket's anchor team, the
baseline's: `academy team /app/bot.py fist-of-guthix` says what yours is worth and why one is refused, and `academy
describe fist-of-guthix` how a loadout is written.

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe fist-of-guthix`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py fist-of-guthix`.
  The kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as the board rates it: `academy yardstick /app/bot.py fist-of-guthix` hands it to a practice service
  outside this environment (the panel's code never enters it), which plays it against the hidden panel and the RL
  league's checkpoints on the task's public practice seeds and answers with the rating the board computes (grading's
  own, the session's reward, plays the panel without the checkpoints), its interval (the baseline at 1000), each panel
  member's record against it and the task's measurement. It is quick by default, with fewer games and a wider interval,
  for iterating; `--full` plays the whole grading schedule, for a decision that is close. `academy versus baseline
  /app/bot.py fist-of-guthix` plays it against the baseline alone, head to head. Grading plays private seeds: a bot
  fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py fist-of-guthix` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 310
  fist-of-guthix games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed played from both
sides: the side with more charges at the match's end wins (two rounds of 1,000 ticks); equal charges, a draw. Its
Bradley-Terry rating against the panel is your score, the task's hand-written baseline at 1000. The task's measurement
is its win rate against the panel, and its charges a match beside the other side's (the margin); `academy yardstick`
reports it, uncapped, beside the rating. The hidden panel is stronger than the practice opponents: it holds them, the
baseline and more (the guide's Ratings). A game counts by its margin as well as its result, and a scored task's seed by
the two scores' shares, so a rating keeps rising past a panel the bot beats every time. A bot that is missing, will not
load, crashes, takes over 10 ms a seat for a step (at least 50 ms a fight), or reads files outside its folder, opens a
socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it. At run time it
has the Python standard library and numpy; weights or tables go inline in the file, which has no size cap of its own but
must load within 60 seconds in 4 GB of memory.

Your score is what `/app/bot.py` earns as it stands when the 28 minutes run out. The session ends itself then and grades
that file: there is no hand-in, summary or tidying to leave time for, and a test still running at the end costs nothing.
Go on improving the bot until then: you are not done while `academy clock` shows time left. Keep a working bot at
`/app/bot.py` throughout.
