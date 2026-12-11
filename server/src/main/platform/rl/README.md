# platform/rl

The world as an RL environment, served on the agent layer's port. The Python side is `research/rl/` (`research/rl/README.md`).

| File | What |
|---|---|
| `Env.kt` | `env_step` (an action, a lockstep tick, the observation in one call) and `env_info` |
| `Lockstep.kt`, `Lean.kt` | `lockstep = true`: a tick only when a step asks; `lean = true`: one learning agent's world, without what a watched one needs |
| `Episodes.kt`, `Seed.kt`, `Rolls.kt` | the tasks, a fresh episode without a restart, rewards; one seed for every generator; a duel pair's own rolls |
| `Space.kt`, `Terrain.kt` | the fixed-shape observation and action spaces and their contract; the one-tile step and terrain view |
| `Duel.kt`, `DuelMacro.kt`, `Fork.kt`, `Scripted.kt` | the duel task, its macro action space, an exact fork of a pair's state, a server-played opponent |
| `Boss.kt`, `Caves.kt`, `InfernoRl.kt`, `Wild.kt`, `Bounty.kt`, `Fog.kt` | PvM and minigame tasks: the God Wars generals and other bosses, Jad, the Fight Cave and Corp, the Inferno and TzKal-Zuk (`pvm_inferno`), a wilderness 1v1, Bounty Hunter, Fist of Guthix |
| `Team.kt` | the team fights as boss tasks in `boss_team` (the Kalphite King, Rise of the Six): each staged by its own content, read from outside; a team is env_reset's `room` |
| `Gallery.kt`, `Seat.kt`, `People.kt` | the arena's champions in the Duel Arena lobby, a person's seat in a champion's kit, and their fight recorded for training |
| `PlayArea.kt` | worlds that hold only parts of the map (below) |
| `Seats.kt` | minigame bots fighting through the batched seat server (`research/rl/rs_rl/seats.py`), a game at a time by its dial `rl_bots_<game>`; `rl_seats_shadow` seats every engaging bot without applying its acts, to measure a crowd's load. A minigame's whole play is a `Seats.Play` over its space, each space's own `Live` (`Sc`, `Fog`, `Castle`, `Pit`, `Bounty`, `Wild`): a Group Finder's RL member, or a person's character its own AI handed over (`platform.agent.Fights`), where `rl_seats_games` names the space |

## Play areas

A world started with `play_area: <name>` (or a list of names) in its config.yaml entry holds only those parts of the
map: spawns outside them are never made, players cannot walk or teleport out (a way out the fence cannot stop, such as
a door, marks the player and ends a click task's episode), and only the TickListeners an area needs run
(`PlayArea.KEEP`: the agent layer, its travel, the live layer's health watch, graves). Everything inside runs the
engine's own code, so training there is play in the full game. The duel tasks put each pair in its own copy of
`duel` when the world has it, boss_graardor each player in its own copy of `gwd-bandos`, the other generals' tasks in
their own chamber's (`gwd-saradomin`, `gwd-armadyl`, `gwd-zamorak`), and boss_gwd, in a world holding all four
(`play_area: [gwd-bandos, gwd-saradomin, gwd-armadyl, gwd-zamorak]`), a copy of each chamber an agent, fighting in the one drawn;
boss_kq a copy of `kq-lair` each, boss_dks of `dk-lair`, boss_mole of `mole-lair`, boss_chaos of `chaos-elemental`, and
boss_pvm, in a world holding the eight, a copy of each. The survival fights (`Caves`: jad, caves_late, corp) have no
area yet and run in a full world: each Fight Cave run is the engine's own copy, and corp fights the real lair, one
player a world. The Inferno's (`InfernoRl`: inferno, zuk) likewise: each run is an arena copy of its own.

```yaml
worlds:
  dev: {id: 121, name: rlarea1, lean: true, lockstep: true, fixtures: true, play_area: duel, ...}
```

### Adding one

1. An entry in `server/data/academy/play-areas.json`: `rects` (each `[x1, y1, x2, y2, plane]`, inclusive), `note` (what
   it is and why its edges are where they are), `copies` and, if it needs a TickListener beyond `KEEP`, `keep` (simple
   class names, e.g. `"CastleWarsClock"`).
2. The rectangles cover every tile a player may stand on in the activity, and the spawns that belong to it (an NPC's
   spawn tile must lie inside or it is not made).
3. `copies: true` only when the content inside reads no absolute tiles: a copy is the engine's own instancing
   (`DynamicRegion`, as Pest Control uses), and the area's NPC spawns are made in each copy (its ground item spawns are
   not); a rectangle wholly in the source's multi-combat is multi-combat in the copy. Content that names tiles must read
   them from where its NPC stands: a God Wars boss's chamber and its minions' spawns move with it in a copy
   (GodwarsBossNPC: the offset of its region's copy from the source), and Graardor's ranged slam, Kree'arra's attacks and
   knock-back and Zilyana's magic read the boss's chamber.
   Each copy costs its regions' memory: the duel's four regions are about 6 MB of heap a pair (256 agents fill 1.7 of a
   2 GB heap; 512 do not fit there, and use 2.15 of a 3 GB one).
4. A task that uses copies asks `PlayArea.copy(<name>, k)` for copy k (the duel: k = pair index) and anchors its
   fixture with `copy.at(...)`.
5. Check it: a test that the area's NPCs are made and fight, that a walk out stops at the fence
   (`PlayAreaTest`'s boss room), and for a task, that a seeded episode in the area ends as in the full world.

An episode's reset in a play-area world makes the NPCs a full world's reset makes, in the same order (the task's area,
the login spot), a copied area's in its copies instead: it draws from the generators as the full world's reset does,
which is what makes a seeded episode in a copy end as in the full world. Those NPCs stand frozen unless a player comes
near; between resets nothing outside the areas is made.
