Write a bot that lasts in the TzHaar Fight Pit, and hand it in as `/app/bot.py` within 30 minutes.

The task is `fight-pit`: the TzHaar Fight Pit as Express plays it (attacks at twice 2009's speed), a free-for-all of
four players, multi-combat and safe, each in a kit the seed draws from the champions' wall (pure, tribrid, NH, main).
Your bot plays one seat; the others are the hidden panel's bots. Each tick it reads the view (its own state, its
focus's, every other player's) and answers one action (choose a focus, attack it with a style, a special, pray, eat,
drink, walk).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe fight-pit`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py fight-pit`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, every seed played in every
seating, 400 ticks at most a round: of each two players of a round the one that lasted longer wins (the last one
standing first; of two still standing at the end, the one that dealt more hitpoints). Its Bradley-Terry rating against
the panel is your score, the task's hand-written baseline at 1000.
A bot that is missing, will not load, crashes, takes over 50 ms a fight for a step, or reads files outside its folder,
opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it.
