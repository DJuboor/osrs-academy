# Practice challengers

Compare a candidate with the corresponding bot from the benchmark. Run from the research/rl directory with the kernel installed.

```sh
academy versus league/bench/fight-pit/solution/bot.py league/practice/fight-pit.py fight-pit --seeds 0
```

The Fight Pit challenger uses the same four gear brackets as the reference. Watch the first contact, then the moment a second attacker joins. The challenger holds the edge briefly when unopposed, times short escape steps for attack cooldowns and keeps its target in reach. Incoming hits take priority over the weapons other players are showing. A nearby opponent below a quarter of their health can draw focus away from an attacker.

Keep changes here separate from the published opponent panel. Use both initial orders and fresh seeds to check how consistently a challenger lasts against different opponents.
