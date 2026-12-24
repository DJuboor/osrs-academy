# The Inferno and TzKal-Zuk

OSRS's Inferno (Mor Ul Rek, wave 69's TzKal-Zuk, the infernal cape), its mechanics written from the OSRS wiki's pages
(The Inferno, TzKal-Zuk and each Jal monster's), its models, animations and textures ported from OSRS's cache by
`server/tools/cache`. `Inferno.kt` is the arena, entry and the run; `InfernoWaves.kt` the wiki's wave table; `Jal.kt`
and `JalSwing.kt` the monsters; `Zuk.kt` the last wave.

- **Multicombat.** Every player's copy of the arena is a multicombat area, as OSRS's is ("The Inferno is a multicombat
  area", https://oldschool.runescape.wiki/w/The_Inferno): a wave's monsters all attack the player at once, and the
  player can hit any of them while others are on him (at Zuk, a Jal-Zek on the glyph while a Jal-Xil is on the player).
- **Difficulty is OSRS's, not its raw numbers.** This world's best gear and prayers roll 88-94% of
  OSRS's Inferno kits' attack, so OSRS's stats would make every monster harder to hit here. Instead each monster's
  bonuses in `npc_configs.json` (9000-9017) are set so that this engine's rolls give OSRS's hit chances, both ways;
  levels and max hits stay OSRS's. Method:
  1. Four kits, OSRS's from its wiki's Inferno/Strategies first-cape gear and ours as near as this world has it (both
     listed in `InfernoHitChanceTest`): ZCB (zaryte crossbow, ruby dragon bolts (e), longrange, Rigour; ours Morrigan's,
     fury, Ava's, zaryte vambraces, ranger boots, archers' ring, elysian), blowpipe (the same on rapid, no shield),
     melee (whip on accurate slash, Piety, Bandos, defender) and magic (trident, Augury, Ancestral). 99s, with 112
     Ranged and 118 Attack from potions.
  2. OSRS's chance from its own formulas (wiki: Damage per second/Ranged, /Melee, /Magic; Defence for magic defence's
     70% Magic, 30% Defence) on its wiki's monster infoboxes and item bonuses.
  3. Each defence bonus scaled by one factor per style, so that `(def+9)(bonus+64)` keeps the same ratio to our attack
     roll as OSRS's has to its own: x0.924 ranged (fitted to the ZCB and blowpipe together), x0.891 melee, x0.884 magic.
     Each attack bonus a monster uses is scaled the same way against the ZCB kit's defence rolls (stab 0.975, slash
     0.978, crush 0.993, ranged 0.986, magic 0.928). Zuk's attacks are typeless (the glyph or nothing) and keep OSRS's.
     Yt-HurKot's Magic and Ranged levels are OSRS's 150.
  4. Monsters attack with the bonus of the style they use (`JalSwing.aim`), not as the engine's default does, which
     reads an NPC's ranged attack with its best melee bonus, against the player's melee defence.

  OSRS's chance (%) to hit each monster, ours in brackets (`InfernoHitChanceTest` holds ours within 2 points):

  | Monster | ZCB | Blowpipe | Melee | Magic | Its attacks on the ZCB kit |
  |---|---|---|---|---|---|
  | Jal-Nib | 98.8 (98.8) | 98.4 (98.3) | 98.4 (98.4) | 98.3 (98.3) | crush 0.8 (0.8) |
  | Jal-MejRah | 92.0 (92.1) | 89.3 (89.2) | 91.0 (91.0) | 91.0 (90.9) | range 16.3 (16.3) |
  | Jal-Ak | 89.5 (89.6) | 85.8 (85.7) | 86.2 (86.2) | 76.1 (76.0) | crush 13.5 (13.5), magic 31.9 (31.8), range 24.7 (24.6) |
  | Jal-AkRek-Mej | 92.4 (92.5) | 89.8 (89.7) | 90.0 (90.0) | 81.7 (81.6) | magic 19.9 (20.0) |
  | Jal-AkRek-Xil | 89.5 (89.6) | 85.8 (85.7) | 90.0 (90.0) | 99.0 (99.0) | range 15.4 (15.5) |
  | Jal-AkRek-Ket | 92.4 (92.5) | 89.8 (89.7) | 86.2 (86.2) | 99.0 (99.0) | crush 10.3 (10.3) |
  | Jal-ImKot | 83.2 (83.6) | 77.4 (77.3) | 75.1 (75.1) | 80.7 (80.7) | slash 19.4 (19.6) |
  | Jal-Xil | 95.0 (95.1) | 93.2 (93.2) | 93.4 (93.4) | 89.9 (89.8) | crush 11.9 (11.9), range 36.2 (36.3) |
  | Jal-Zek | 80.4 (80.7) | 73.5 (73.4) | 74.3 (74.3) | 68.5 (68.3) | magic 67.6 (67.6), stab 32.7 (32.5) |
  | JalTok-Jad | 64.3 (65.0) | 51.9 (51.6) | 53.2 (53.2) | 47.3 (46.9) | magic 83.0 (83.0), range 87.4 (87.4), stab 61.8 (61.6) |
  | Yt-HurKot | 75.9 (76.3) | 67.5 (67.3) | 89.6 (89.6) | 50.9 (51.0) | crush 13.9 (13.9) |
  | TzKal-Zuk | 49.7 (50.4) | 36.9 (36.5) | 74.3 (74.3) | 23.9 (23.9) | - |
  | Jal-MejJak | 92.0 (92.2) | 89.3 (89.2) | 89.6 (89.6) | 99.0 (99.0) | - |

  Not matched: the monsters' chance to hit the melee and magic kits, whose defence is this world's weaker one (Jal-Ak's
  magic on the magic kit 36.6% against OSRS's 44.8%, Jad's 85.2% against 87.9%; ranged attacks on either kit 1-10
  points under OSRS's). A player's max hits are this world's gear's, not OSRS's.
- **The zaryte crossbow reaches 8 tiles, 10 on longrange** (OSRS wiki, Inferno/Strategies), a tile past other
  crossbows: the west-corner safespot needs 10 to reach Jad.
- **Where Zuk's monsters come** (OSRS wiki, Inferno/Strategies "Attack ranges", and its Zuk safespot tile markers):
  the set's mager 6 tiles from the west corner safespot (2260,5358), its ranger 5 from the east one (2282,5358), Jad
  10 from the west and 8 from the east (`ZukFight.ZEK_AT`, `XIL_AT`, `JAD_AT`). Jad's healers
  come along his north edge ("always spawn north of it"); the four Jal-MejJak stand on the lava in front of Zuk where
  every tile of the northern rows sees them (`MEJJAKS`). A set's monster, and Jad, stand 7-9 ticks before they act. The
  first set comes 72 ticks in, the next every 350; the wave puts the player in front of Zuk (`START`).
- **Where the wiki gives no number the timings and tiles are the Inferno Trainer's**
  (https://github.com/OldSchoolSDK/InfernoTrainer): the spawn tiles, the ray below, the first set, the holds, the glyph's
  first way at random, Jal-Zek's 1 in 10 raise with its tiles and its 8 ticks, a Jal-ImKot's 6 ticks under and where it
  comes up, the healers' three lava sparks. Where the two disagree the wiki's stands.
- **Sight is one ray** (`Inferno.sees`): from the player's tile to the monster's nearest, a tile at a time along its longer
  axis, whichever of the two attacks. A support so hides the player from every monster whose ray crosses it, and those
  from the player. Distance is edge to edge: a Jal-MejRah swings from 4 tiles, the others from 15. From under a monster
  neither attacks. The player's own shots at the Inferno's monsters go by it (`CombatSwingHandler.isProjectileClipped`);
  nowhere else does.
- **No two monsters share a tile** but the Jal-Nibs (`Jal.step`), so a support or another monster holds one where it stands.
- **Chosen, where no source has a number**: a Jal-MejRah's hit drains the combat levels 1 time in 4 (`Jal.BAT_DRAIN`; "a
  chance"), a healer goes back to its Jad once the player is over 15 tiles off (`HEALER_LEASH`; "too far"), a Jal-MejJak
  takes no harm for 5 ticks once first hit (`ZukFight.UNTOUCHED`; "a few seconds").
- **A Jad's ranged and magic are read for prayer 3 ticks after he starts them** (`Jal.JAD_READS`), as his rock falls or his
  fireball leaves him, and land a tick later (Inferno Trainer). This world's Fight Cave reads its Jad as the hit lands, 4 ticks on. Both
  count 600 ms ticks: a world of shorter ones waits as many more (`Scaling.realTicks`), since the animation plays in real time.
- **An attack is drawn in one place** (`JalAttack.draw`), for a fight and for its replay (`platform/rl/Playback`). A
  projectile leaves as its monster's animation throws it: a tick on for most, 2 for a Jal-Zek and Zuk, 3 for a Jal-Xil and a
  Jad; it ends as its hit lands. A Jal-Xil throws two spines, one from each shoulder, and they land 2 ticks later than the
  wiki's ranged delay (Inferno Trainer). Chosen by eye: the 4 client cycles between the parts of a Jad's fire, and the heights
  projectiles leave from (`Jal.height`).
- **The set timer at 600 stands still until Jad** (OSRS wiki, TzKal-Zuk): it gains 175 ticks at 600 and runs again
  only once Jad comes.
- **The scripted fight** (`InfernoTest`, ZCB kit with a toxic blowpipe for the ranger and the healers) plays OSRS's
  guide: behind the glyph for every blast, out of its cover only for a tag that fits between two blasts; tag whatever
  is on the glyph first; healers that are healing before the set, and
  those tagged killed when in reach (Jad's go back to him once the glyph has taken the player off, Zuk's rain lava); the set's mager kept tagged on Protect from Magic
  and killed only before Jad (480) or the healers (240); Zuk not pushed under 240 while a set is up, nor across 600
  unless Jad then has 330 ticks before the next set. It won 20 of 30 fights; a player who stands and
  shoots Zuk never wins. Its losses are the brews run out: Jad still up when the next set comes, or the healers' lava.
- **Magic and ranged land as OSRS's do** (wiki, Hit delay): 1 + (1 + distance) / 3 ticks after the cast, the distance edge to
  edge in tiles; ranged 1 + (3 + distance) / 6 (`JalSwing.swing`).

## Open notes

- **A Zuk fight does not replay exactly from its seed in a JVM's first fights.** `InfernoTest` seeds each
  fight (`platform.rl.Seed`), yet over six runs of the whole class, with no code change between two of them, fights
  1-6 changed outcome from run to run (23 of 36 won) while 7-12 replayed tick for tick (36 of 36). The run alone (one
  test method) did replay. Likely a draw from a shared generator outside the seed early in a JVM (another thread, or a
  class's first use), the case `Seed`'s init already guards twice. It matters for RL replay; the Zuk test's bar (half
  of 12 fights won) leaves room for it. On a player's own rolls (`platform.rl.Rolls`: the arena's monsters through
  `Rolls.area`, the run's pulse, lava and digs through `Rolls.with`) a fight does replay, in a JVM's first fight too and
  from one JVM to the next: `KernelInfernoGoldenTest` plays three twice and holds them against the kernel's `zuk.txt`.
