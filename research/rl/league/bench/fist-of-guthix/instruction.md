Write a bot that wins Fist of Guthix matches, and hand it in as `/app/bot.py` within 30 minutes.

The task is `fist-of-guthix`: RuneScape 2009's Fist of Guthix as Express plays it (attacks at twice 2009's speed), a
1v1 match of two rounds in the arena north of Varrock, each side the hunted once: the hunted gathers charges with a
wielded stone of power (more nearer the Fist, which drains and hurts it; the houses shelter it), the hunter tries to
kill it. Each side's kit is a draw of the champions' wall without food or potions, with the game's bandages, runes and
tele-orb. Each tick your bot reads the view (its own state, the opponent's, the match's) and answers one action
(attack, pray, move, take or wield a stone, pass a house's barrier, bandage, the orb, run).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe fist-of-guthix`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py fist-of-guthix`.
  The kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as grading rates it: `academy yardstick /app/bot.py fist-of-guthix` hands it to a practice service
  outside this environment (the panel's code never enters it), which plays it against the hidden panel on the task's
  public practice seeds and answers with the rating grading computes, its interval (the baseline at 1000), each panel
  member's record against it and the task's measurement. It is quick by default, with fewer games and a wider interval,
  for iterating; `--full` plays the whole grading schedule, for a decision that is close.
  `academy versus baseline /app/bot.py fist-of-guthix` plays it against the baseline alone, head to head. Grading plays
  private seeds: a bot fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py fist-of-guthix` plays two of your bots on the same public seeds: one's record
  against the other, and each one's measurement.
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 310
  fist-of-guthix games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed played from both
sides: the side with more charges at the match's end wins. Its Bradley-Terry rating against the panel is your score, the
task's hand-written baseline at 1000. The task's measurement is its win rate against the panel, and its charges a match
beside the other side's (the margin); `academy yardstick` reports it, uncapped, beside the rating. The hidden panel is
stronger than the practice opponents: it holds them, the baseline and more (the guide's Ratings). A bot that wins every
game against every member of a panel is at that panel's ceiling, where its rating stops and its measurement still moves.
A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step (at least 50 ms a fight), or reads
files outside its folder, opens a socket or starts a program scores 0. Only the one file is handed in: put everything
the bot needs in it. At run time it has the Python standard library and numpy; weights or tables go inline in the file,
which has no size cap of its own but must load within 60 seconds in 4 GB of memory.

The 30 minutes are the session's to use measuring and improving the bot: the bot at `/app/bot.py` when they run out is
the one graded, so keep a working bot there throughout. Handing in early forfeits the rest of them: keep improving it
until `academy clock` shows little left.
