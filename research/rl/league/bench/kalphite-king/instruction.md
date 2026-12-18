Write a bot for a team that kills the Kalphite King, and hand it in as `/app/bot.py` within 30 minutes.

The task is `kalphite-king`: a team of four in their own copy of the Kalphite King's lair as Express plays it (attacks
at twice 2009's speed), each in the team fights' best kit (the abyssal whip and rune defender, Torva, a Bandos godsword
for the special, prayer potions, brews and sharks). Your bot plays every seat (one `Bot()` a seat's life; a seat that
dies or teleports out walks back in, 400 ticks later, as a new one in a new kit, and so does a team whose King fell).
Each tick a seat reads the view (its own state, the King's and his marauders', the team's, the marks on the floor
round it) and answers one action (attack or special, target, pray, boost, drink, eat, move, a step).

- The familiar is part of every seat's kit: `Bot.familiar(self)` returns the one each seat brings, or None for none (a
  name the task does not offer is none). It is summoned outside at 99 Summoning, its summon's points spent, with a spare
  pouch packed in a shark's place and, for one whose scroll special helps, 50 scrolls in another: `"yak"` (a pack yak
  carrying 12 sharks, 6 prayer potions, 6 Saradomin brews and 6 super restores), `"unicorn"` (a unicorn stallion:
  Healing Aura heals 15% of the hitpoints), `"tortoise"` (a war tortoise carrying 6 sharks and 4 of each potion: Testudo
  raises Defence by 9) or `"bunyip"` (heals 2 hitpoints every 26 ticks on its own). Its upkeep is the game's: Summoning
  points drained over its time, special points (60) coming back 15 every 30 seconds, and its time running out. The
  view's `familiar` entry shows it and the `familiar` head uses it. The steel titan is not offered here: in the kernel
  it fights only beside one player in a room.
- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe kalphite-king`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py kalphite-king`. The
  kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as grading rates it: `academy yardstick /app/bot.py kalphite-king` hands it to a practice service outside
  this environment (the panel's code never enters it), which plays it against the hidden panel on the task's public
  practice seeds and answers with the rating grading computes, its interval (the baseline at 1000), each panel member's
  record against it and the task's measurement. `academy versus baseline /app/bot.py kalphite-king` plays it against the
  baseline alone, head to head. Grading plays private seeds: a bot fitted to the public seeds' particulars loses that
  there.
- `academy versus /app/old.py /app/bot.py kalphite-king` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 19
  kalphite-king games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` plays 3,000 ticks on each private seed: the score is the team's kills of the King, plus
the share of the standing King's hitpoints taken at the end. On each seed your bot is compared with every bot of a
hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the task's
hand-written baseline at 1000. The task's measurement is the team's kills an hour (its kills in the 3,000 ticks, at an
hour's 6,000) and its damage to the King a tick: a seed's score rises with every kill and every hitpoint; `academy
yardstick` reports it, uncapped, beside the rating. The hidden panel is stronger than the practice opponents: it holds
them, the baseline and more (the guide's Ratings). A bot that wins every game against every member of a panel is at that
panel's ceiling, where its rating stops and its measurement still moves. A bot that is missing, will not load, crashes,
takes over 10 ms a seat for a step (at least 50 ms a fight), or reads files outside its folder, opens a socket or starts
a program scores 0. Only the one file is handed in: put everything the bot needs in it. At run time it has the Python
standard library and numpy; weights or tables go inline in the file, which has no size cap of its own but must load
within 60 seconds in 4 GB of memory.

Your score is the best result you have at the end of the time: what `/app/bot.py` earns as it stands when the 30 minutes
run out. Go on improving it until then: you are not done while `academy clock` shows time left. `academy clock` tells how long is left; keep a working bot at `/app/bot.py`
throughout.
