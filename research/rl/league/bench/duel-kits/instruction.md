Write a bot that wins RuneScape 2009 duels, and hand it in as `/app/bot.py` within 30 minutes.

The task is `duel-kits`: a 1v1 duel at the Duel Arena as Express plays it (attacks at twice 2009's speed), both sides
in one kit drawn from the arena's kit table (pure, tribrid, NH, main and more). Your bot plays one side; each tick it
reads the view (its own state, the opponent's, the fight's) and answers one action (attack with a style, switch gear,
pray, eat, drink, move, special).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy-league describe duel-kits`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy-league practice /app/bot.py duel-kits`. The
  kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy-league lookup ...` and
  `academy-league wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed fought from both
sides; its Bradley-Terry rating against the panel is your score, the task's hand-written baseline at 1000. A bot that
is missing, will not load, crashes, takes over 50 ms a fight for a step, or reads files outside its folder, opens a
socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it.
