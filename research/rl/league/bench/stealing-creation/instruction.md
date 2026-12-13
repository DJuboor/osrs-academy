Write a bot for a Stealing Creation team, and hand it in as `/app/bot.py` within 30 minutes.

The task is `stealing-creation`: RuneScape 2009's Stealing Creation as Express plays it (attacks at twice 2009's
speed), twenty players a team in an arena generated each game: gather sacred clay by skill and class, shape it at the
kilns, deposit it at the base for points, fight the other team in clay gear. Your bot plays every seat of one team (one
`Bot()` a seat); the other team is a hidden panel bot's. Each tick a seat reads the view (its own state, the arena's,
the players near it) and answers one action (go somewhere, gather, deposit, make at a kiln, take from the team's store,
fight, pray, barriers, familiars).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe stealing-creation`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py stealing-creation`.
  The kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed played from both
sides, a game of 2,000 ticks: the team with more points wins; level, the one that dealt more hitpoints. Its
Bradley-Terry rating against the panel is your score, the task's hand-written baseline at 1000.
A bot that is missing, will not load, crashes, takes over 10 ms a seat (200 ms for its team) for a step, or reads files
outside its folder, opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it.
