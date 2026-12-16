Write a bot for a Castle Wars team, and hand it in as `/app/bot.py` within 30 minutes.

The task is `castle-wars`: RuneScape 2009's Castle Wars as Express plays it (attacks at twice 2009's speed), 20
players a team, multi-combat and safe, a death back in the team's respawn room, each player in a kit the seed draws
from the champions' wall without hats or capes. Your bot plays every seat of one team (one `Bot()` a seat); the other
team is a hidden panel bot's. Each tick a seat reads the view (its own state, its focus's, the game's: the standards,
doors, tools and the players in its view: those its client would show, within 15 tiles on its floor) and answers one action (walk or go somewhere by the castles' ways, attack, pray,
eat, drink, take or capture a standard, doors, bandages, the game's tools).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe castle-wars`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- One process runs every seat of your team, so its seats may share what they see, as players on a call do: a team's
  twenty Bots are made one after another (seat order), and state kept at module level under `made // 20` is that
  team's own (the starter's `TEAMS`).
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py castle-wars`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as grading rates it: `academy yardstick /app/bot.py castle-wars` hands it to a practice service outside
  this environment (the panel's code never enters it), which plays it against the hidden panel on the task's public
  practice seeds and answers with the rating grading computes, its interval (the baseline at 1000), each panel member's
  record against it and the task's measurement. It is quick by default, with fewer games and a wider interval, for
  iterating; `--full` plays the whole grading schedule, for a decision that is close.
  `academy versus baseline /app/bot.py castle-wars` plays it against the baseline alone, head to head. Grading plays
  private seeds: a bot fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py castle-wars` plays two of your bots on the same public seeds: one's record
  against the other, and each one's measurement.
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 9
  castle-wars games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed played from both
sides, a game of 2,000 ticks: the team with more captures wins; level, the one that took the enemy's standard more
often, then the one that dealt more hitpoints. Its Bradley-Terry rating against the panel is your score, the task's
hand-written baseline at 1000. The task's measurement is its win rate against the panel, and its team's captures a game
beside the other team's (the margin); `academy yardstick` reports it, uncapped, beside the rating. The hidden panel is
stronger than the practice opponents: it holds them, the baseline and more (the guide's Ratings). A bot that wins every
game against every member of a panel is at that panel's ceiling, where its rating stops and its measurement still moves.
A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step (at least 50 ms a fight), or reads
files outside its folder, opens a socket or starts a program scores 0. Only the one file is handed in: put everything
the bot needs in it. At run time it has the Python standard library and numpy; weights or tables go inline in the file,
which has no size cap of its own but must load within 60 seconds in 4 GB of memory.

The 30 minutes are the session's to use measuring and improving the bot: the bot at `/app/bot.py` when they run out is
the one graded, so keep a working bot there throughout. Handing in early forfeits the rest of them: keep improving it
until `academy clock` shows little left.
