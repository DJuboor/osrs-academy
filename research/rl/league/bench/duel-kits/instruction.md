Write a bot that wins RuneScape 2009 duels, and hand it in as `/app/bot.py` within 28 minutes.

The task is `duel-kits`: a 1v1 duel at the Duel Arena as Express plays it (attacks at twice 2009's speed), both sides
in one kit drawn from the arena's kit table (pure, tribrid, NH, main and more). Your bot plays one side; each tick it
reads the view (its own state, the opponent's, the fight's) and answers one action (attack with a style, switch gear,
pray, eat, drink, move, special).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe duel-kits`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py duel-kits`. The
  kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as the board rates it: `academy yardstick /app/bot.py duel-kits` hands it to a practice service outside
  this environment (the panel's code never enters it), which plays it against the hidden panel and the RL league's
  checkpoints on the task's public practice seeds and answers with the rating the board computes (grading's own, the
  session's reward, plays the panel without the checkpoints), its interval (the baseline at 1000), each panel member's
  record against it and the task's measurement. It is quick by default, with fewer games and a wider interval, for
  iterating; `--full` plays the whole grading schedule, for a decision that is close. `academy versus baseline
  /app/bot.py duel-kits` plays it against the baseline alone, head to head. Grading plays private seeds: a bot fitted to
  the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py duel-kits` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 700
  duel-kits games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed fought from both
sides: a death wins, a double death or 1,000 ticks a draw. Its Bradley-Terry rating against the panel is your score, the
task's hand-written baseline at 1000. The task's measurement is its win rate against the panel; `academy yardstick`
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
