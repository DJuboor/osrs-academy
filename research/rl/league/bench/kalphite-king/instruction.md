Write a bot for a team that kills the Kalphite King, and hand it in as `/app/bot.py` within 30 minutes.

The task is `kalphite-king`: a team of four in their own copy of the Kalphite King's lair as Express plays it (attacks
at twice 2009's speed), each in the team fights' best kit (the abyssal whip and rune defender, Torva, a Bandos godsword
for the special, prayer potions, brews and sharks). Your bot plays every seat (one `Bot()` a seat's life; a seat that
dies or teleports out walks back in, 400 ticks later, as a new one in a new kit, and so does a team whose King fell).
Each tick a seat reads the view (its own state, the King's and his marauders', the team's, the marks on the floor
round it) and answers one action (attack or special, target, pray, boost, drink, eat, move, a step).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe kalphite-king`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py kalphite-king`. The
  kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` plays 3,000 ticks on each private seed: the score is the team's kills of the King,
plus the share of the standing King's hitpoints taken at the end. On each seed your bot is compared with every bot of a
hidden panel (the higher score wins), and its Bradley-Terry rating against the panel is your score, the task's
hand-written baseline at 1000.
A bot that is missing, will not load, crashes, takes over 50 ms a fight for a step, or reads files outside its folder,
opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it.
