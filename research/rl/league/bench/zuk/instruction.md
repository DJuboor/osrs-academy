Write a bot that clears the Inferno and kills TzKal-Zuk, and hand it in as `/app/bot.py` within 28 minutes.

The task is `zuk`: the whole Inferno, wave 1 through TzKal-Zuk at wave 69, in RuneScape as Express plays it (attacks at
twice 2009's speed), in the Inferno's ranged kit (a zaryte crossbow with ruby dragon bolts (e), a toxic blowpipe to
switch to, Morrigan's leather, an Elysian spirit shield, Saradomin brews, super restores, ranging potions; 99s and
Rigour) carried through every wave. Three supports stand in the arena until wave 67: Jal-Nibs chew them, and a
falling support hurts everyone beside it. A monster attacks along one straight ray to you, as you do to it, and a support
on that ray stops both. Jal-MejRah drain, a Jal-Ak looks at your overhead, attacks past it three ticks later and splits in
three, Jal-ImKot dig to your side, Jal-Xil range, Jal-Zek cast and raise the fallen, JalTok-Jad call healers. On Zuk's wave
his blast hits up to 148 every 10 ticks unless you stand in the cover of the Ancestral Glyph, which slides east and west
in front of him; a set of monsters comes 72 ticks in and every 350 after, JalTok-Jad and healers as his hitpoints
fall. Each tick your bot reads
the view (its own state, the NPCs, the supports, the wave, the glyph and the blast's timer, the ground) and answers one
action (attack, weapon, pray, boost, eat or drink, move).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe zuk`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py zuk`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as the board rates it: `academy yardstick /app/bot.py zuk` hands it to a practice service outside this
  environment (the panel's code never enters it), which plays it against the hidden panel and the RL league's
  checkpoints on the task's public practice seeds and answers with the rating the board computes (grading's own, the
  session's reward, plays the panel without the checkpoints), its interval (the baseline at 1000), each panel member's
  record against it and the task's measurement. `academy versus baseline /app/bot.py zuk` plays it against the baseline
  alone, head to head. Grading plays private seeds: a bot fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py zuk` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 370 zuk
  games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` plays the Inferno from wave 1 on private seeds, 80,000 ticks at most. A run that kills
Zuk scores 1 plus the 80,000-tick budget over the ticks it took (twice as fast, near twice the score). A failed run scores
`0.2 × (waves cleared + boss damage fraction) / 69`. The fraction is the share of Zuk's hitpoints taken
on the final wave, or zero if you never reached him. On each seed your bot is compared with every bot of a
hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the task's
hand-written baseline at 1000. The task's measurement is its completion rate, the ticks a completed run takes and the
waves a failed run cleared: a kill scores above any run without one, a faster kill above a slower, and a failed run
higher the further it got; `academy yardstick` reports it, uncapped, beside the rating. The hidden panel is stronger
than the practice opponents: it holds them, the baseline and more (the guide's Ratings). A game counts by its margin as
well as its result, and a scored task's seed by the two scores' shares, so a rating keeps rising past a panel the bot
beats every time. A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step (at least 50 ms a
fight), or reads files outside its folder, opens a socket or starts a program scores 0. Only the one file is handed in:
put everything the bot needs in it. At run time it has the Python standard library and numpy; weights or tables go
inline in the file, which has no size cap of its own but must load within 60 seconds in 4 GB of memory.

Your score is what `/app/bot.py` earns as it stands when the 28 minutes run out. The session ends itself then and grades
that file: there is no hand-in, summary or tidying to leave time for, and a test still running at the end costs nothing.
Go on improving the bot until then: you are not done while `academy clock` shows time left. Keep a working bot at
`/app/bot.py` throughout.
