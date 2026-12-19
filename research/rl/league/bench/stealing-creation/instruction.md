Write a bot for a Stealing Creation team, and hand it in as `/app/bot.py` within 30 minutes.

The task is `stealing-creation`: RuneScape 2009's Stealing Creation as Express plays it (attacks at twice 2009's speed),
twenty players a team in an arena generated each game: gather sacred clay by skill and class, shape it at the kilns,
deposit it at the base for points, fight the other team in clay gear. Nothing is brought into the arena but each
player's levels, which its team chooses. Your bot plays every seat of one team (one `Bot()` a seat); the other team is a
hidden panel bot's. Each tick a seat reads the view (its own state, the arena's, the players in its view: those its
client would show, within 15 tiles, none while it or they stand in fog) and answers one action (go somewhere, gather,
deposit, make at a kiln, take from the team's store, fight, pray, barriers, familiars).

## Your team

Before any fight the bot says who fights: `team(gold, levels, seats)` is asked once for each bracket and answers a list
of 20 loadout texts, one a seat, sealed before the other side's is seen. The seed draws the bracket, the same for both
sides: a total level of 6,000; a total level of 8,000; a total level of 10,000; and maxed, a total level of 41,580
(every level 99, the fourteen skills with the seven). Total level is the sum over the twenty of the seven combat levels
(Attack, Strength, Defence, Hitpoints, Ranged, Prayer, Magic) and the game's fourteen skills, Hitpoints from 10 and the
others from 1, each at most 99; spread it as you like. `gold` is 0: gear, food and runes stay outside, so a seat's text
is its levels alone, `stats=` and after `;skills=` its fourteen skills in the order `academy describe stealing-creation`
gives (the starter's `GATHERER`). Both are the whole team's, to spread over its players as you like: alike, or each for
a role. A Bot knows its `self.seat`, its `self.loadout` and the bracket (`self.gold`, `self.levels`). A team that breaks
a rule, or none, fights as the bracket's anchor team, the baseline's: `academy team /app/bot.py stealing-creation` says
what yours is worth and why one is refused, and `academy describe stealing-creation` how a loadout is written.

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe stealing-creation`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- One process runs every seat of your team, so its seats may share what they see, as players on a call do: a team's
  twenty Bots are made one after another (seat order), and state kept at module level under `made // 20` is that
  team's own (the starter's `TEAMS`).
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py stealing-creation`.
  The kernel (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as the board rates it: `academy yardstick /app/bot.py stealing-creation` hands it to a practice service
  outside this environment (the panel's code never enters it), which plays it against the hidden panel and the RL
  league's checkpoints on the task's public practice seeds and answers with the rating the board computes (grading's
  own, the session's reward, plays the panel without the checkpoints), its interval (the baseline at 1000), each panel
  member's record against it and the task's measurement. It is quick by default, with fewer games and a wider interval,
  for iterating; `--full` plays the whole grading schedule, for a decision that is close. `academy versus baseline
  /app/bot.py stealing-creation` plays it against the baseline alone, head to head. Grading plays private seeds: a bot
  fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py stealing-creation` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 3
  stealing-creation games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed played from both
sides, a game of 2,000 ticks: the team with more points wins; level, the one that dealt more hitpoints. Its
Bradley-Terry rating against the panel is your score, the task's hand-written baseline at 1000. The task's measurement
is its win rate against the panel, and its team's points a game beside the other team's (the margin); `academy
yardstick` reports it, uncapped, beside the rating. The hidden panel is stronger than the practice opponents: it holds
them, the baseline and more (the guide's Ratings). A game counts by its margin as well as its result, and a scored
task's seed by the two scores' shares, so a rating keeps rising past a panel the bot beats every time. A bot that is
missing, will not load, crashes, takes over 10 ms a seat (200 ms for its team) for a step, or reads files outside its
folder, opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it.
At run time it has the Python standard library and numpy; weights or tables go inline in the file, which has no size cap
of its own but must load within 60 seconds in 4 GB of memory.

Your score is what `/app/bot.py` earns as it stands when the 30 minutes run out. The session ends itself then and grades
that file: there is no hand-in, summary or tidying to leave time for, and a test still running at the end costs nothing.
Go on improving the bot until then: you are not done while `academy clock` shows time left. Keep a working bot at
`/app/bot.py` throughout.
