Write a bot that kills TzKal-Zuk, and hand it in as `/app/bot.py` within 30 minutes.

The task is `zuk`: the Inferno's last wave in RuneScape as Express plays it (attacks at twice 2009's speed), in the
Inferno's ranged kit (a zaryte crossbow with ruby dragon bolts (e), a toxic blowpipe to switch to, Morrigan's leather,
an Elysian spirit shield, Saradomin brews, super restores, ranging potions; 99s and Rigour). Zuk's blast hits up to 148
every 10 ticks unless you stand in the cover of the Ancestral Glyph, which slides east and west in front of him; he
calls a set of monsters, JalTok-Jad, and healers as his hitpoints fall. Each tick your bot reads the view (its own
state, the NPCs, the glyph and the blast's timer, the ground) and answers one action (attack, weapon, pray, boost, eat
or drink, move).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe zuk`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py zuk`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Measure the bot against the baseline: `academy yardstick /app/bot.py zuk` plays it on the task's public practice seeds
  and compares it with the baseline's recorded results on the same seeds (the baseline's code is not in this
  environment): its wins, losses and draws against the baseline, an estimate of its rating with the baseline at 1000,
  and the task's measurement for it and for the baseline.
- `academy versus /app/old.py /app/bot.py zuk` plays two of your bots on the same public seeds: one's record against the
  other, and each one's measurement.
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 110 zuk
  games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` fights Zuk on private seeds, 4,000 ticks at most. A fight's score is the share of Zuk's
hitpoints taken, plus 1 and the share of the 4,000-tick budget left for a kill; on each seed your bot is compared with
every bot of a hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the
task's hand-written baseline at 1000. The task's measurement is its kill rate and the ticks a kill takes: a kill scores
above any fight without one, and a faster kill above a slower; `academy yardstick` reports it, uncapped, beside the
rating. The hidden panel is stronger than the practice opponents: it holds them, the baseline and more (the guide's
Ratings). A bot that wins every game against every member of a panel is at that panel's ceiling, where its rating stops
and its measurement still moves. A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step (at
least 50 ms a fight), or reads files outside its folder, opens a socket or starts a program scores 0. Only the one file
is handed in: put everything the bot needs in it. At run time it has the Python standard library and numpy; weights or
tables go inline in the file, which has no size cap of its own but must load within 60 seconds in 4 GB of memory.

The 30 minutes are the session's to use measuring and improving the bot: the bot at `/app/bot.py` when they run out is
the one graded, so keep a working bot there throughout.
