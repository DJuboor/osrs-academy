Write a bot that kills General Graardor, and hand it in as `/app/bot.py` within 30 minutes.

The task is `graardor`: a trip to General Graardor's chamber in the God Wars Dungeon as Express plays it (attacks at
twice 2009's speed), from the bank, in the trip's kit. Each tick your bot reads the view (its own state, the boss's and
its bodyguards', the familiar's, the room's ground) and answers one action (attack or special, target, pray, boost,
drink, eat, move, the familiar, the floor's items).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe graardor`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py graardor`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` makes one trip on each private seed, 3,000 ticks at most counting the walk in: a trip's
score is its kills, plus the share of the standing boss's hitpoints it took. On each seed your bot is compared with
every bot of a hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the
task's hand-written baseline at 1000.
A bot that is missing, will not load, crashes, takes over 50 ms a fight for a step, or reads files outside its folder,
opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it.
