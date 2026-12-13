Write a bot that kills TzTok-Jad, and hand it in as `/app/bot.py` within 30 minutes.

The task is `jad`: the Fight Cave's last wave in RuneScape 2009 as Express plays it (attacks at twice 2009's speed),
in the 2009 ranged kit (rune crossbow, diamond bolts (e), black d'hide, a ranging potion, Saradomin brews, super
restores). Jad telegraphs each attack (magic, ranged or melee); four healers come at half his hitpoints. Each tick your bot reads the view (its
own state, the NPCs, the telegraph, the ground) and answers one action (attack, pray, boost, eat or drink, move).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe jad`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py jad`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Measure the bot against the baseline: `academy yardstick /app/bot.py jad` plays it on the task's public practice seeds
  and compares it with the baseline's recorded results on the same seeds (the baseline's code is not in this
  environment): its wins, losses and draws against the baseline, and an estimate of its rating with the baseline at
  1000.
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` fights Jad on private seeds. A fight's score is the share of Jad's hitpoints taken,
plus 1 and the share of the 1,500-tick budget left for a kill; on each seed your bot is compared with every bot of a
hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the task's
hand-written baseline at 1000. The panel's strongest bot is that baseline; a stronger bot scores higher, with no
ceiling. A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step (at least 50 ms a fight), or
reads files outside its folder, opens a socket or starts a program scores 0. Only the one file is handed in: put
everything the bot needs in it.

The 30 minutes are the session's to use measuring and improving the bot: the bot at `/app/bot.py` when they run out is
the one graded, so keep a working bot there throughout.
