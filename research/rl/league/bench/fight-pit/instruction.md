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
- Measure the bot against the baseline: `academy yardstick /app/bot.py fight-pit` plays it on the task's public practice
  seeds and compares it with the baseline's recorded results on the same seeds (the baseline's code is not in this
  environment): its wins, losses and draws against the baseline, and an estimate of its rating with the baseline at
  1000.
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, every seed played in every
seating, 400 ticks at most a round: of each two players of a round the one that lasted longer wins (the last one
standing first; of two still standing at the end, the one that dealt more hitpoints). Its Bradley-Terry rating against
the panel is your score, the task's hand-written baseline at 1000. The panel's strongest bot is that baseline; a
stronger bot scores higher, with no ceiling. A bot that is missing, will not load, crashes, takes over 10 ms a seat for
a step (at least 50 ms a fight), or reads files outside its folder, opens a socket or starts a program scores 0. Only
the one file is handed in: put everything the bot needs in it.

The 30 minutes are the session's to use measuring and improving the bot: the bot at `/app/bot.py` when they run out is
the one graded, so keep a working bot there throughout.
