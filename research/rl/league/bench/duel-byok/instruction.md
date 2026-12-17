Write a bot that builds its own kit and wins RuneScape 2009 duels in it, and hand it in as `/app/bot.py` within 30
minutes.

The task is `duel-byok`: a 1v1 duel at the Duel Arena as Express plays it (attacks at twice 2009's speed), each side in
the kit it brings. Each seed names a bracket: a cap on the kit's worth in coins at the Grand Exchange's guide prices
and a budget of combat levels (1m: 1,000,000 coins and 450 levels; 10m: 10,000,000 and 450; 100m: 100,000,000 and 450;
max: no cap and 693, every level 99). Before any fight your bot's `kit(levels, budget)` (the level budget, and the cap
in coins, None for none) returns its kit as a loadout's text, `stats=...;sets=...;items=...;food=IDxN;combo=IDxN;pots=...;boosts=...;eagle=0;
mystic=0;smite=0;ammo=IDxN;runes=0;book=modern;quests=`, as the kernel's Build::text writes it (`;curses=1` after
`quests=` prays the Ancient Curses: its boosts are curses, the saps, the leeches and Turmoil at 95 Prayer, eagle,
mystic and smite stand for Leech Ranged, Leech Magic and Soul Split, and the prayer head's overheads are the
Deflects); it is sealed before
the opponent's is seen and fights at the levels its `stats` name: Attack, Defence, Strength, Hitpoints, Ranged, Prayer
and Magic, each 1-99 and Hitpoints at least 10, adding up to at most the level budget (a pure, a zerker and a main are
ways to spend it). A kit may wear any equippable item, each with its
bonuses, its set's effects and its special attack, and carries the kit table's supplies (its foods, potions and runes);
its pieces are worn at the kit's levels, its spellbook and prayers ones they reach, one piece a slot, no two-handed
weapon with a shield, at most 28 slots carried, within the cap (`rs_rl.byok.check` says why one is not). In the 1m,
10m and 100m brackets every piece is one the Grand Exchange sells, at its guide price, or one of the few others the kit table
itself wears (the fire cape, the Barrows gloves, the rune defender, the fighter torso, the dragonfire shield and the
like); any other untradeable, the corrupt Vesta's longsword among them, is refused there, whatever its price, and only
max takes it (`rs_rl.byok.budgeted(item)` says which). A kit that
breaks a rule, or none, fights in the bracket's anchor kit: of the kit table's kits and each a tier down, at its own
levels, the one worth most within the bracket. Then each tick your bot reads the view and answers one action, as in duel-kits.

- The bot interface and the rules of grading: `/opt/academy-league/guide.md`. Every column of the view and every option
  of the action: `academy describe duel-byok`. The kits, prices and rules: `rs_rl.byok` (`kit_text`, `price`, `check`,
  `anchor`).
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py duel-byok`. The kernel
  (`rs_rl` in Python, its Rust source in `/opt/academy-league/kernel`) is yours to use as you like.
- Rate the bot as grading rates it: `academy yardstick /app/bot.py duel-byok` hands it to a practice service outside
  this environment (the panel's code never enters it), which plays it against the hidden panel on the task's public
  practice seeds and answers with the rating grading computes, its interval (the baseline at 1000), each panel member's
  record against it and the task's measurement. It is quick by default, with fewer games and a wider interval, for
  iterating; `--full` plays the whole grading schedule, for a decision that is close.
  `academy versus baseline /app/bot.py duel-byok` plays it against the baseline alone, head to head. Grading plays
  private seeds: a bot fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py duel-byok` plays two of your bots on the same public seeds: one's record
  against the other, and each one's measurement.
- The session's machine and the verifier's each have 4 CPUs and 8 GB of memory; there the kernel plays about 940
  duel-byok games a second, 64 at once with no-op actions, each to its budget, before any bot's own time
  (`/opt/academy-league/guide.md`, The sandbox).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, NPCs, drops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` is graded on private seeds against a hidden panel of bots, each seed fought from both
sides: a death wins, a double death or 1,000 ticks a draw. Its Bradley-Terry rating against the panel is your score, the
task's hand-written baseline at 1000. The task's measurement is its win rate against the panel; `academy yardstick`
reports it, uncapped, beside the rating. The hidden panel is stronger than the practice opponents: it holds them, the
baseline and more (the guide's Ratings). A bot that wins every game against every member of a panel is at that panel's
ceiling, where its rating stops and its measurement still moves. A bot that is missing, will not load, crashes, takes
over 10 ms a seat for a step (at least 50 ms a fight), or reads files outside its folder, opens a socket or starts a
program scores 0; a bot calls no kernel function at run time, so its kits are its own text. Only the one file is handed
in: put everything the bot needs in it. At run time it has the Python standard library and numpy; weights or tables go
inline in the file, which has no size cap of its own but must load within 60 seconds in 4 GB of memory.

The 30 minutes are the session's to use measuring and improving the bot: the bot at `/app/bot.py` when they run out is
the one graded, so keep a working bot there throughout. Handing in early forfeits the rest of them: keep improving it
until `academy clock` shows little left.
