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
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` fights Zuk on private seeds, 4,000 ticks at most. A fight's score is the share of
Zuk's hitpoints taken, plus 1 for a kill; on each seed your bot is compared with every bot of a hidden panel (the
higher score wins), and its Bradley-Terry rating against the panel is your score, the task's hand-written baseline at
1000. A bot that is missing, will not load, crashes, takes over 50 ms a fight for a step, or reads files outside its
folder, opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it.
