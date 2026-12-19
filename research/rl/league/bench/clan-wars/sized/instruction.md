Write a bot for a Clan Wars clan, and hand it in as `/app/bot.py` within 28 minutes.

The task is `clan-wars-{size}`: RuneScape 2009's Clan Wars as Express plays it (attacks at twice 2009's speed), a war of two
clans, {size} a side, on the Plateau arena, knock-out (a death is out of the war, to its clan's viewing room), multi-combat and
safe, each player in a kit the seed deals from four (pure, tribrid, nh and main, each with more than one style of attack).
Your bot plays every seat of one clan (one `Bot()` a seat); the other clan is a hidden bot's. Each tick a seat reads the
view (its own state, its focus's, the war's overlay: each clan's fighters left and kills; and the enemies and clanmates in
its view: those its client would show, within 15 tiles) and answers one action (choose a focus among the enemies in view,
walk, attack, pray, eat, drink).

This session may simulate {games:,} games: {ticks:,} ticks, a game's usual length being {usual} ticks. Every game the kernel
plays for you counts by its ticks, whoever starts it: `academy practice`, `academy versus`, `academy yardstick` and any
script of your own. No game begins once they are spent, nor more at once than are left; `academy clock` tells how many
are. The count is a rule of the session: one that goes round it is thrown out.

- The bot interface: `/opt/academy-league/guide.md`. Every column of the view and every option of the action:
  `academy describe clan-wars-{size}`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- One process runs every seat of your clan, so its seats may share what they see, as players on a call do: a clan's Bots
  are made one after another (seat order), and state kept at module level under `made // {size}` is that clan's own (the
  starter's `CLANS`).
- `academy practice /app/bot.py clan-wars-{size}` plays it against the two public practice opponents (the starter and
  one that acts at random): two games a seed against each (`--seeds`).
- `academy yardstick /app/bot.py clan-wars-{size}` plays it against the hidden field, the one it is graded against, on public
  seeds, in a practice service outside this environment (the field's code never enters it), and answers with your share
  of the games and its interval: two games a seed against each of the field's {members} (`--seeds`).
- `academy versus /app/old.py /app/bot.py clan-wars-{size}` plays two of your bots head to head on the same fresh seeds and
  says how far the second is ahead, with its interval: two games a seed (`--seeds`).
- The kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like. The session
  has 4 CPUs and 8 GB of memory.
- `academy clock` prints the minutes left in the session and the games left to simulate.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` plays the hidden field on private seeds, each seed from both sides, a war of at most 1,000
ticks: the last clan with a fighter standing wins; a war still on at 1,000 ticks goes to the clan with more fighters
standing, then to the one that dealt more hitpoints. Your score is the share of those games it wins, a draw as a loss,
every bot of the field weighing the same. A bot that is missing, will not load, crashes, takes over 10 ms a seat for a step
(at least 50 ms a fight), or reads files outside its folder, opens a socket or starts a program scores 0. Only the one file
is handed in: put everything the bot needs in it. At run time it has the Python standard library and numpy; weights or
tables go inline in the file, which must load within 60 seconds in 4 GB of memory.

Your score is the best result you have at the end of the time: what `/app/bot.py` earns as it stands when the 28 minutes
run out. Keep a working bot at `/app/bot.py` throughout, and go on improving it until the minutes or the games run out: you
are not done while `academy clock` shows both left.
