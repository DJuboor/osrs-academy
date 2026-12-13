Write a bot for a team that defeats the Rise of the Six, and hand it in as `/app/bot.py` within 30 minutes.

The task is `rise-of-the-six`: a team of four against the six Barrows brothers' shadows, three either side of a rift
with a portal across, as Express plays it (attacks at twice 2009's speed), each in the team fights' best kit (the
abyssal whip and rune defender, Torva, a Bandos godsword for the special, prayer potions, brews and sharks). Each seat
has one life in a fight: a seat that dies waits outside until the fight ends and comes back in 400 ticks after its
death at the earliest, as a new `Bot()` in a new kit; a team that downs all six starts a new fight. Each tick a seat
reads the view (its own state, the six brothers', the team's, the marks on the floor round it, the specials holding it)
and answers one action (attack or special, target, pray, boost, drink, eat, move, a step).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe rise-of-the-six`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py rise-of-the-six`. The
  kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Measure the bot against the baseline: `academy yardstick /app/bot.py rise-of-the-six` plays it on the task's public
  practice seeds and compares it with the baseline's recorded results on the same seeds (the baseline's code is not in
  this environment): its wins, losses and draws against the baseline, and an estimate of its rating with the baseline at
  1000.
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` plays 3,000 ticks on each private seed: the score is the team's clears of the six, plus
the share of the standing brothers' hitpoints taken at the end. On each seed your bot is compared with every bot of a
hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the task's
hand-written baseline at 1000. The panel's strongest bot is that baseline; a stronger bot scores higher, with no
ceiling. A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step (at least 50 ms a fight), or
reads files outside its folder, opens a socket or starts a program scores 0. Only the one file is handed in: put
everything the bot needs in it.

The 30 minutes are the session's to use measuring and improving the bot: the bot at `/app/bot.py` when they run out is
the one graded, so keep a working bot there throughout.
