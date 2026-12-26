# Dungeoneering

Daemonheim's dungeons as the RuneScape Wiki recorded them from **April 2010 to mid-2011**, built from the 601 cache's own rooms.
Binds, hard mode, Sagittarian gear, the blood necklace and the Daemonheim aura are **2013's**, without off-hands or dual wield.
Each part below says what the wiki gives and what is ours.

---

## 🗂️ Where things live

| What | File |
|---|---|
| The way in, parties, waiting rooms | `Dungeoneering.kt`, `Parties.kt`, `WaitingRooms.kt` |
| A floor in play: its rules, layout, rooms and doors | `Floors.kt`, `DungeonLayout.kt`, `DungeonMap.kt`, `Dungeon.kt`, `DungeonListeners.kt` |
| Monsters, bosses and drops | `Monsters.kt`, `Bosses.kt` (Frozen) and `<Theme>Bosses.kt`, `DungeonDrops.kt` |
| Puzzle rooms | `Puzzles.kt`, `Guardians.kt`, `Bridges.kt`, `Critters.kt`, and a file each for the larger ones |
| Skills and gear | `Resources.kt`, `Crafts.kt`, `Provisions.kt`, `Supplies.kt`, `Binds.kt`, `DgSpellbook.kt`, `DgFamiliars.kt` |
| The end and what it pays | `FloorEnd.kt`, `EndScreen.kt`, `Rewards.kt`, `RewardItems.kt`, `DaemonheimTasks.kt` |
| Ids, named as 601 numbers them | `Dg.kt`, `server/data/dungeoneering/*.txt` |
| Tests | `DungeonTest`, `Dungeon<part>Test`, `Daemonheim<part>Test`: `just server test 'DungeonTest,DungeonPuzzlesTest'` |

<details>
<summary>📚 Sources</summary>

- The wiki, from web.archive.org captures of runescape.wikia.com: the Dungeoneering page (2010-09-07, 2011-06-26),
  Complexity (2010-04-19), Floor (2010-04-27), Dungeoneering/Rooms (2010-07-08), Doors, Keys, the skill-door table
  (2010-04 and 2010-09), Dungeoneering/Bosses (2010-09), Prestige (2010-04-22), the "Maximising Dungeoneering experience
  guide" (2010-04-29), Dungeoneering/winterface (2011-04-03), Dungeoneering/Equipment (2010-06-09), Dungeoneering/Monsters
  (2010-04-30); for 2013's pieces the Dungeoneering page (2013-05-01, 2013-10-29), Dungeoneering/Hard mode (2013-10-22)
  and the Smuggler (2014-11-12, the first capture after the 13 November 2012 binds update). Where a page has a later
  capture only, the code says so.
- The cache: 601 (OpenRS2) for the template squares, locs, npcs, objs and their models; 634 for a loc 601 lacks. The
  cache tool ports them (`server/tools/cache/src/Rs601.kt`): npcs and objs keep 601's ids shifted (npc + 289, obj + 1400,
  `Dg.npc`, `Dg.obj`); locs, seqs and spots are allocated and listed in `server/data/dungeoneering/*.txt` as "601 ours"
  pairs (`Dg.loc`).
- A fan server's (darkan) ids for monster attack, block and death seqs, the Frozen bosses' spots, rooms and spawn tiles,
  read for ids only; the wiki wins on behaviour.
- A forgotten warrior's weapon, told by its worn model (`ForgottenWeapon.kt`): a sword's and a maul's swing is
  Daemonheim's own in 601, which carries Jagex's sounds; an axe's, hammer's, dagger's and spear's sound is Jagex's 2004 one.

</details>

---

## 🏰 Floors, rooms and doors

| | The wiki | Ours |
|---|---|---|
| Room templates | the cache's template squares; rooms stand apart in black, the doors in the gaps (the wiki's 2011 floor shot, "Dungeoneering Pic Another Slice Of HAM6": the templates' walls stand inside their outer ring of tiles, as ours) | how a floor picks and turns them (`Rooms.kt`) |
| Furnished | its floors (18-29), templates, monsters (the 2011 Monsters page's Furnished column: guard dogs, dungeon spiders, brutes, iron dragons, bats, giant bats), all fifteen skill doors | as Abandoned's; its puzzle-state twins by the next id of each family (`Rs601.kt`'s `THEME_STATES`) |
| Coloured bookcases | Occult's room in the icy pads' chunk: four rotating bookcases, four flying books, each to its colour's bookcase, told by examining the wall bookcase; facing bookcases throw their books to each other, a book home stays (Puzzles page, 2011) | a bookcase's colour is the wall bookcase's in its row (634's rooms put one in each); a bookcase faces north or south; books fly every four ticks, start one to a bookcase and none home (`ColouredBookcases.kt`) |
| Sleeping guards | Furnished's room in the icy pads' chunk: four sleeping brutes with keys; take one (Thieving helps), or wake them by running over the bottles, a failed take, or a door tried with no key, then kill one for its key (Puzzles page, 2011) | one guard room key in the cache, so any guard's opens the doors; walking over a bottle wakes them one time in twenty; the guards' beds (`SleepingGuards.kt`) |
| Seeker sentinel | Abandoned's room in the icy pads' chunk: the sentinel turning, four spawns patrolling with long breaks, spotted means hurt and put behind a stone wall, subdue a spawn when it and the sentinel face away, reach another door (Puzzles page, 2011) | the patrol (a square, six-tick rests), sight (three tiles ahead), the sentinel's quarter turn every three ticks, a tenth of life points when spotted, fifteen ticks subdued, the spawn's "Intruder!" (`SeekerSentinel.kt`) |

<details>
<summary>Floors</summary>

**The wiki**: Floors, themes, levels (2N - 1), sizes (small 4 x 4 "up to 16 rooms", medium 4 x 8 up to 32, large 8 x 8 up to 64; solo small or medium, large from a party of three: 2010-09-07), complexity skills and penalties, prestige and reset, tokens (XP / 10)

</details>

<details>
<summary>Layout</summary>

**The wiki**

- rooms "usually fewer" than cells, one to three locked doors, puzzle rooms from complexity 3
- templates "expand or contract according to complexity and party size"

**Ours**

- the counts (`Floors.rules`), the same at every size: rooms are the cells x (0.65 + 0.05 x complexity) (11 to 15 of 16, 22 to 30 of 32, 44 to 60 of 64), a quarter behind key doors, a fifth behind guardian doors, a sixth skill doors from complexity 5, puzzles one from complexity 3 and a sixth at 6
- party size picks the sizes on offer, not the room count (`DungeonSizesTest`)

</details>

<details>
<summary>Keys</summary>

**The wiki**

- "one or two keys" a room (Rooms page, 2010-04-26), the start room too (Jagex, 2013-10-15: the Smuggler "will no longer spawn on top of Dungeoneering keys")
- a key taken goes to the party, not the taker's pack, and any member opens its door anywhere on the floor
- "Your party found a key: ..." to every member (11 April 2012's key bag, the later keys page; 2010's keys were carried)

**Ours**

- the 2012 tool belt's keys tab (a 2013 interface): the keys held show on the map, and in a box of their own at the top left of the screen while on a floor, in the look of the client's plugins (our 1174: 601 has no key overlay; `DungeonKeyBag.kt`)
- a boss's armour bar is on the same overlay (`ArmourBar`)
- which rooms: any but the boss room, the start room passed over every other time so it gets no more than the rest (`DungeonGenerator.keyRoom`)

</details>

<details>
<summary>Map</summary>

**The wiki**

- the world map button inside a floor opens 601's dungeon map (942: the parchment, its room shapes for every set of doorways, the "?" room seen through a doorway, the party's five markers, the start room's ladder, the boss), rebuilt as our 1173 since 530's client cannot run the scripts that drew it (`DgMap601.kt`)
- it redraws as rooms open, keys come and go and the party moves

**Ours**

- which of 601's two room shades meant what (its server chose): ours, the darker till a member steps in
- the keys held beside the map and "Hard Mode!" above it (no 2010 capture of the map; `DungeonMapView.kt`)
- an agent reads the same map as text in observe's "dungeon", with each puzzle room's state and what it shows only as a graphic or an animation (the possessed ghost, the statues' emote: `PuzzleRoom.seen`)

</details>

<details>
<summary>Doors</summary>

**The wiki**

- first click shows the room, next passes
- keys, guardians, skill doors from complexity 5, level x 5 XP, failure lines and examines (Doors page, 2011-05)
- a puzzle room's doors on are its puzzle's alone, with no key or skill (its templates' own doors; a fan server's rooms)
- a failed exorcism "roughly 1/3 of your hitpoints" (Dark spirit page, 2010-10), its spirit striking back (601's 13556) or driven out (13557), each with its sound

**Ours**

- the failure chance (20% at the level, 2% less a level above) and the other doors' damage (a tenth of max life points)
- the level told after the examine

</details>

<details>
<summary>Skill doors' animations</summary>

**The wiki**

- what each door and its player play, opening and failing (`Moves`): 601's door seqs, each on its door's own framebase, with their sounds, and 634's of the doorframe and padlock
- the hatchet's and pickaxe's by tier
- which is opening and which failing told by how each ends (gone, or idle again) and by its length beside its player's, most as a fan server has them

**Ours**: which of the chain's two is the fall, which hand takes the bar, the players at the runed door, barrier, debris and ramokee (530's own seqs 791, 4411, 733 and 725, a fan server's), the vines' player on failing, that a try hurts two ticks in

</details>

<details>
<summary>Floor XP</summary>

**The wiki**

- the end screen's lines and their bounds
- what floors 1 to 35 are worth in a small one of complexity 1, and how prestige XP falls off (Talk:Dungeoneering/Prestige, 2011-04 to 07)
- end screens of floor 19 small (2010) and 37 medium (2011-07)
- floors 30 to 35 large "40k-50k" (2010-06)
- prestige 60 floor 60 "about 200K" (2010-12)
- what size, bonus rooms, difficulty by party, complexity, guide mode and deaths give or take, and how they join, from 634's end screen scripts 3267 and 3273 to 3275 (`Floors.breakdown`)

**Ours**

- floors 36 to 60 by the growth of those below, what a whole medium and large are worth beside a small, and complexities 2 to 5 between 1's and 6's (`Floors.floorXp`)
- the wiki's floor 1 "about 1,000 at max" fits a medium one, not a large
- the world's dials on what a floor pays, `dg_xp` on its XP and `dg_tokens` on its tokens (Express 5 and 10; `Floors.paid`)
- the end screen shows the XP given, the world's XP rate on top of `dg_xp` (`FloorEnd.reward`)

</details>

<details>
<summary>Themes</summary>

**The wiki**: Abandoned's floors (12-17, 30-35), its templates (cache 283's squares, 601's or 634's definitions), its monsters (the 2011 Monsters page's Abandoned column), all fifteen skill doors from Abandoned on

**Ours**: which Abandoned loc is which Frozen one: the twin of each template tile in the theme's square (same tile, type and turn), the theme's door, ladder, resource and skill-door families by Darkan's per-theme arrays, and the puzzle states no template places (`Rs601.kt`'s `themeTwins`, written to `data/dungeoneering/themes.txt`, read by `Dg.loc(id, theme)`)

</details>

<details>
<summary>Occult</summary>

**The wiki**: its floors (36-47), templates and boss rooms (build 634's squares: Occult is 634's, with overlays and textures 601 lacks, ported with them), monsters (the 2011 Monsters page's Occult column: animated books, fire giants, hellhounds, lesser, greater and black demons, necromancers, red dragons, skeletons, zombies, ghosts, dungeon spiders, bats, giant bats), all fifteen skill doors

**Ours**

- as Abandoned's
- the monsters' seqs are their overworld kin's on the same skeleton, the animated book's the tomes'
- its puzzle-state twins: none yet (634's step of three is not reliably the twin), so a changed loc takes Frozen's look

</details>

<details>
<summary>Warped</summary>

**The wiki**

- its floors (48-60), templates and boss rooms (634's squares, with 634's overlays and textures; the 144 locs its squares place under ids 601 has as something else, ported from 634), monsters (the 2011 Monsters page's Warped column: black dragons, ankous, reborn mages that raise reborn warriors, giant rats, guard dogs and brutes in Warped's own looks, animated books and pickaxes, lesser, greater and black demons, skeletons, zombies, dungeon spiders, bats, giant bats), all fifteen skill doors
- the six bosses in their rooms with their drops (the Hope devourer's Sagittarian body)

**Ours**

- as Abandoned's
- the monsters' seqs as Occult's (the giant rat's are its own skeleton's: attack and death the fan server's, block the shortest left)
- a reborn mage raises a warrior one tick in fifteen, two at most at a time (the wiki gives no rate)
- the bosses fight with their seqs (the fan server's attack, block and death, Kal'Ger's unarmed Yk'Lagor's), with their mechanics (Warped bosses)

</details>

<details>
<summary>Portal maze</summary>

**The wiki**

- Warped's room in the icy pads' chunk: eight rooms round a centre, portals on their sides leading to another room
- the maze hurts till you reach the centre, where pads (one a player the dungeon was set for) held a few seconds unlock the doors (Puzzles page, 2011)

**Ours**

- 634's room: three by three walled rooms, the south one open to the way in, 23 portals, five pads
- each portal leads to one room for the floor, the centre by one portal between a corner and a side room, three portals in at least, reachable from every room
- 5% of max life points every three ticks
- five ticks on the pads
- solved, the portals lead out (`PortalMaze.kt`)

</details>

<details>
<summary>Puzzles</summary>

**The wiki**

- the lever room (all five switches down before they reset, gas for those in the room), the flip-tile room (Imbue flips a tile and its four neighbours, Force one alone and hurts, one colour solves it) and Frozen's icy pressure pad room (slide in eight directions, arms out as on 530's own ice stance 1429 whose run seq carries the slide's sounds, stopping on a pad, beside an obstacle, on the template's snow (a live game's bot of 2011) or at a wall; land on all four pads; the ice stays slippery after), the toxin maze (a switch opens the way in; reach the chest at the centre before the toxin, then it pays), the crystal room (power the lodestones with Magic, stand on a colour's pad as its light reaches the large crystal and it stays; all four lit), the sliding statues (push the two movable groups to match the fixed ones), the suspicious grooves (one safe set to each of three lines; a wrong one springs spikes that keep hurting), the Fremennik camp (cook, smith and fletch the scout's three crates; he hands out a knife and hammer), the fishing ferret (fish, cook and throw vile fish to lead the ferret round the holes to the plate), the sliding tiles (move eight blocks back into order), the coloured recess (push or pull four blocks onto the coloured recesses and colour each with its vial from the shelves), the monolith (keep the shades off it while it charges), the collapsing room (mine the rocks; mend the struts so the small ones stay up), the ghosts (only the possessed one can be hurt), the three and ten statue weapon rooms (mine a block, carve a sword, bow or staff, arm the statues to win the combat triangle), follow the leader (copy the statues' emotes from the pads), lodestone power (carry the crystal over the gaps past the guardian sphere), the agility maze (grooves, wires, pendulum and blades), the hunter ferret (a trap from the branches, or by hand), the magical construct (carve, imbue, fit and charge a part; it clears the rune-covered doors), the grapple tightrope and winch bridge (a climbing hook from heads, meatcorn, wheel and anvil), the pondskaters (catch the one with the key), the unhappy ghost (return the ring, mend the pot and pillar, unlock the coffin and bless the remains), the broken plank bridge (jump it, take planks, lay them), the statue bridge (mend the statue with mined stone, push it onto the plate), return the flow (mend the pillars, mine the rubble), the mercenary leader (his men come while he fights), the ramokee familiars (the skinweaver heals) and the coloured ferrets (herd each onto its plate), the enigmatic hoardstalker (show it the item its riddle names: the riddles, the items and where each lies behind the side rooms' locked doors), flower roots (chop the small flowers of the big one's colour, uproot it), the poltergeist (the inscription's herb picked, consecrated and burnt in the censers, the sarcophagus opened) and the keystone bridge (mine, carve, set the keystone)
- a puzzle room's doors on are locked until it is solved (wiki puzzle list, 2011-01-04)

**Ours**

- square 6 (the last four rooms): cache 283 holds its locs under a key no one has (none of OpenRS2's 25,959 opens it in 283 or any other 2010-2012 cache), so its locs are the December 2013 cache's (465), whose other squares are 634's but for nameless wall trim, and its terrain is 283's
- the poltergeist's ghost and round, inscription, hurt and four herbs, and flower roots' plants, colour order and turns (a fan server's)
- the hoardstalker's place, the item's tiles and barrel, ten summoning points an asking, the unholy symbol's riddle left out (no dungeon has one), the keystone carved with a hammer (ours)
- the timer, the gas's and Force's damage (a fan server's), the skill levels asked and their XP
- the ice room's layouts (random, kept only when every pad and doorway can be reached), its pads staying down, the party's bots keeping their feet once it is solved (`Puzzles.kt`)
- the toxin maze's corridors and obstacles, its time and damage, the crystal lights' paths, the statues' squares, the camp's and the ferret's layouts and animations, the sliding tiles' shuffle and the recess blocks' start (a fan server's)
- the sliding tiles' and recess blocks' damage and levels (a fan server's and ours)
- the grooves' damage (a fifth of life points: the wiki gives none)
- the new rooms' levels and XP (the room's, as the others), every failure's damage (a tenth of life points, more where the wiki says large), timings (the monolith's 50 ticks and shade every 8, the ghost spirit's 15, the mercenaries' call every 15 up to three, the skinweaver's heal every 10, the collapsing rocks' 25, three copied emotes in 10 ticks each), where the room's npcs and items stand where the template has no marker (the ghosts, ramokees, construct, chisels, ring, crystal), the lodestone sphere's moves, the ferrets' fleeing, the construct parts (601's order: arm, leg, head), which coloured ferret is which (634's order), the winch room's crate giving the hook head, five planks (ours)
- return the flow's channels and the stone weapons' table (a fan server's)
- the ten statues' battle is told, not shown
- rooms whose puzzle is not here take a normal room

</details>

<details>
<summary>Puzzle npcs' themes</summary>

**The wiki**

- 601 draws the statues, the monolith and the stone weapons in three looks each, in the release's order (Frozen, Abandoned, Furnished)
- 634 adds Occult's and Warped's

**Ours**

- the order within each family is the release order, not seen side by side
- Occult's sliding, follow-the-leader and broken statues are 634's with Furnished's very models, so Occult takes Furnished's
- its monolith is 634's own
- its stone weapon statues stay Frozen's (634's order of them not told)
- Warped's sliding statues, monolith and sliding-tile blocks are 634's own (12952-12959, 12971-12972, 12963-12970), its follow-the-leader statues have Occult's models so it takes Occult's, its stone weapon statues stay Frozen's (`Dg.npc(id, theme)`)

</details>

---

## 👹 Monsters and bosses

| | The wiki | Ours |
|---|---|---|
| Slayer creatures | who they are, their Slayer levels, which themes they live on (Abandoned and Furnished all eleven, Occult from the pyrefiend, Warped from the seeker), members only, XP only on an assignment (Dungeoneering/Slayer 2011-07) | one room monster in eight, only those a party member has the level for, on a floor whose own monsters come near its level; they can't be hurt without it (`Monsters.SLAYER`) |

<details>
<summary>Monsters</summary>

**The wiki**

- who lives where
- one strong or several weak a room
- up to three a room alone, one more a member
- life points about the level (the Forgotten ranger's table: level 7 has 8, level 114 has 118)
- examines
- each kind's attack rate (the Attack rate page of today, `Monsters.ATTACK_TICKS`)

**Ours**

- how much the party's level, the floor, its size, complexity and difficulty each weigh in a monster's level (`Monsters.level`, set to the Monsters page's two examples, 2011-11), the budget split
- stats made to give 601's combat level, every style a boss fights with at its one level
- bosses' life points (three times the level, but Astea's, Lakhrahnaz's, the luminescent icefiend's, Icy Bones's, the gluttonous behemoth's, To'Kash's, the geomancer's, the bulwark beast's, the cursebearer's, Ihlakhizan's, Bal'lak's, the Rammernaut's, Stomp's, Har'Lakk's, Lexicus's, Sagittare's, the skeletal trio's, Night-gazer's, the gravecreeper's, the runebound behemoth's, the necrolord's, Yk'Lagor's, Blink's, Dreadnaut's and Flesh-Spoiler's and his spawn's)

</details>

<details>
<summary>Dragons</summary>

**The wiki**

- frost, green, iron, red and black bite, breathe dragonfire and cast in melee range, and throw dragonfire and cast from out of it
- the frost dragon's spell looks like a Water Blast
- the anti-dragon shield, a cure potion and Protect from Magic guard from the fire, the prayer adding nothing to the shield (each dragon's page, 2011-10)
- "up to 600" life points of fire unguarded (Dragonfire page, 2011-10). The seqs and flames are 601's, the same in 634 (`DRAGON_SEQS` in `Rs601.kt`): the breath's flame has the 530 dragonfire's faces and lasts as long as the breath
- the iron dragon has a skeleton of its own, with its own bite, block and death

**Ours**

- that the ball of fire (spot 2464, beside the breath's) is the one thrown from away
- how often each attack comes (as often one as another)
- the spell's strength (its level's) and, for all but the frost dragon, its look
- the sounds, as 601's seqs name none (a surface dragon's for fire, the Water Blast's for the spell)
- magic hits a dragon as easily as before it cast (`DungeonDragons.kt`)

</details>

<details>
<summary>Drops</summary>

**The wiki**

- each monster's 100% drop, its own drops (tiered weapons, the forgotten ones' armour, each Slayer creature's unique), the drops all share
- each boss's one piece of its kind (each page, 2011-10)
- the anti-dragon shield common from iron dragons and night spiders (its page, 2011-07)

**Ours**

- no page gives a rate: ours in `DungeonDrops.kt`
- a boss's piece the tier of its level, but one kill in ten any of the eleven (the pages' "random": each sagittarian piece is "only obtainable" from its boss, and tier 11 comes by level only from 143 on)
- items only a later cache has are left out (impious and infernal ashes, frost dragon bones, the blastbox)
- Stomp's coif is today's page's (the archive served no capture of its 2011 page)
- the skeletal horde's helm falls as the skinweaver ends it
- the skeletal trio's shortbow from the last of the three to die
- every drop, key and puzzle item on a floor lies public (`DungeonDrops.place`): an untradeable obj with no dropper was private to nobody, so no one saw it
- the bulwark beast's piece a hatchet or a pickaxe, as likely (2010-11)

</details>

<details>
<summary>Frozen bosses</summary>

**The wiki**

- each mechanic (Bosses page 2011-06-30, Dungeoneering page 2010-09-07): the behemoth holding its spot a tile from each carcass (601's map; 2011-13 bots), its stomp on whoever stands under it, in place of its attack, its bite, magic and ranged by their own seqs (601's 13717, 13719, 13721), its feed below half its life points, once to full (Jagex's update of 2011-03-15), its levels from that update's cache (16 March 2011), whoever stands in the gap blocking the feed and drawing it off the rest (the Smuggler; 2011-07), its feed while a dead player runs back (2011's page), its life points at two of its levels and max hit at four (wiki 2010-11 to 2012-01)
- from a video of it at level 108 (2010-11): 5 to 9.9 life points a tick at the carcass, and that it goes for blockers alone once hungry
- Astea's barrage that freezes for 5 seconds, through Protect from Magic too, and her step back from whoever she froze beside her, her spikes of ice under every player that no prayer stops (601's spot 2146 and its sounds), her ice spiders (six at a time for one player, two each for more), her life points at nine of her levels and her max hit at four (wiki 2012-11, and life bars in 2010-12 videos as the void server lists them)
- from a video of her at level 134 (2010-11, youtube BeWRk1HimFo): a freeze every 14 to 22 seconds and an orb of ice that does not freeze between, the prayer to another at random every 20 seconds, spikes one attack in nine that hurt 1.7 seconds after they rise and harder than her spells, her spiders gone after 30 seconds, called about every 12 against Protect from Magic and seldom without
- Icy Bones's circle of ice, a swing at all beside him through prayer (wiki 2010-09; Jagex's own message for it), and his swing at one that the prayer stops, his stalagmites in a square with open corners two clear tiles from him (the wiki's shot of January 2013 too), once up 12 ticks as their own seq lasts and hurting whoever is still on them just after they rise, his freeze that hurts nobody (Tip.It), his ranged shot (the Smuggler), his life points at seven of his levels and max hit at four (wiki 2010-04 to 2012-01, void's videos), his sounds (634's)
- from a video of him at level 95 (a player beside him, 48 of his attacks): how often each comes, that all but the club come at a player beside him too, the stalagmites in a passage past his target, one time in three, the freeze's six ticks and none of its immunity, his max hit there
- the luminescent icefiend holding its spot, magic and ranged as often as each other (the smuggler's words, 601's 13337 and 13352), its ice at three quarters, half and a quarter of its life points and at its last one, closed by a player's next hit, a miss too (2012-01), its message, no player's attack on it then but a familiar's, the icicles a tick behind each player, through prayer, that stop below a tenth of life points and never kill, its life points at six of its levels and its max hit at five (wiki 2010-12 and old videos' life bars)
- from a video of it at level 19 (2010-11): a player's hit stopping at each quarter, 18 ticks of ice, icicles from the 6th tick that hurt from the 7th to the 17th, the fall a tile on (530's 10070)
- Lakhrahnaz's orb of ice at one player, his spikes at the whole room, his shove (a tile back, then the ice, for everyone beside him who is not on snow; once in 15 to 20 seconds), his backing off, his wait at the entrance while the room is empty, his room's ice, on which a step slides on (601's snow at the entrance, the exit and in the corners aside) and which outlasts him, his life points and max hit at four levels (wiki 2010-12, and a video at level 262), his animations and bonuses (Jagex's files)
- To'Kash freezing everyone in his room, whether fought or not (wiki 2010-04, 2011-10), who can eat but not move or attack, his blow that breaks the ice and hurts twice, a teammate's Free that hurts nobody (the Smuggler; npc 10022's option), "I will shatter your soul!" breaking the rest (wiki 2010-09), both his attacks getting through prayer (wiki 2010-04, Tip.It), his turning to another player, his life points and max hit at four levels (wiki 2011-06), his bonuses, animations and sounds (Jagex's files)
- from a video of him at level 127: the 50 ticks from one freeze to the next and the ticks between his words, how often he throws from beside, his swings' 4 or 5 ticks

**Ours**

- the numbers (`Bosses.kt` names each): how often the behemoth uses each style, its heal the same at every level, its life points and max hits between and past the known ones, that it minds nobody by the food once it has eaten to full
- how Astea's calls are spread and when two spiders come at once, her spikes' most (half as much again as her spell's), how seldom she strikes in melee, her life points and max hits between and past the known ones
- when specials come, an icicle's damage (5 to 15% of the player's life points), how long an icicle's fall holds (3 ticks), the icefiend's life points and max hits between and past the known ones, damage, how often Lakhrahnaz throws spikes (one attack in six) and backs off, his drop on the exit's snow, his life points and max hits between and past the known ones, that prayer takes half off To'Kash's attacks, that his ice hurts half his most to all of it, how often he turns to another player, his life points and max hits between and past the known ones, how much of Icy Bones's circle prayer lets through (60%), how hard a stalagmite hurts (up to his most) and on how many of its tiles one comes up (four in five), that no prayer stops his freeze, his life points and max hits between and past the known ones

</details>

<details>
<summary>Abandoned bosses</summary>

**The wiki**

- each mechanic (Bosses page and each boss's page, 2010-11): the skeletal horde's tunnels blocked on the skinweaver's call, one for three dead (wiki 2010-04 to 2014), five at once (Tip.It), with half their life points and no drops (2011-12), their attack rates (Jagex's npc parameter 14), highest hits (wiki 2012-06) and the mages' purple flame (601's 1650 and 1651, the wiki's shot of 2013), her healing by time on her platform (the talk page's test, 2010-08), the shock of a quarter of one's life points for an early block (2012-06), the talk that ends it
- the geomancer's swing every five ticks (npc parameter 14; wiki 2011-01 to 2012-11), an entangle that can miss, holds for 12 seconds (wiki 2010-04 on) and, once it has taken, sends him right beside whoever stood off and far from whoever stood beside him (Tip.It, RuneHQ, wiki 2011-05), a curse of 5% at most off every combat stat (wiki 2010-08), a ball that hurts through prayer and stops it for 15 seconds, taking a few points of whoever prayed and healing him a little (wiki 2010), earth blasts at one or all, his life points (wiki 2011) and highest hits (2010-11 to 2012-06), his bonuses (Jagex's files)
- from a video of him at level 120: that his spells are Entangle, Confuse and Weaken by look and sound, how often each comes, the teleport's five ticks, six points a time
- the bulwark beast's armour with its bar on screen (a pickaxe chips it at every swing, a better one more: Jagex, 2012-04; magic and familiars pass it), an attack every four ticks (Jagex's npc parameter 14), its breath at all, its lightning that jumps from one to the next and drains who prays against it (2010-08), its rocks that no prayer stops and that hurt itself too (2010-05, 2012-01, a video of level 129), its trampling, its life points and highest hits (wiki 2010-12 to 2012-11)
- the cursebearer's attack rate (Jagex's npc parameter 14), staff and skulls at one or all, each stopped by its prayer, his liking for mages and rangers (2012-09), his rot on all in his room that no prayer stops, 2 more each time to a tenth of one's life points (2012-09, Tip.It), quicker the stronger he is (2010-07), his unholy fonts, which heal him an eighth and wait for the chat's word (2010-04, 2010-06), his life points and highest hits (2012-09)
- Ihlakhizan's place over his pit (601's map) and still body, his attack rate (Jagex's npc parameter 14), his sweep at everyone beside him that Protect from Melee stops (2010-04 to 2012), his beam at one through prayer and armour (2010-06), acid over the whole room (2010-06), half under Protect from Missiles (Tip.It's forum guide; "partially", 2011-03), usually after the beam (2010-06), his glow and flash by 601's animation 13030 (a live-game bot's tell, 2012-02), which halve what is left of each combat stat and take about 80% of one's life points (2010-07) from whoever he sees, behind any pillar not (three spots the wiki's players named), the shadow for those who hide too long and never while he glows (2010-07), his block, fall and sounds (601, 634), his life points and highest hits (2010-08 to 2012-11)
- Bal'lak's attack every two ticks (npc parameter 14; "as darts on rapid", 2010-06 on), his "Demon's Defence" bar that fills while anyone is in his room, takes its share off all damage and empties in half a minute once all have left (2010-04 to 07, Tip.It), his roar and three pools of fumes for 20 ticks (601's spot 2587), which hurt and drain on and beside them, the more the longer (2011-03), and wear his bar by up to 30% each while he is within a square (Global RuneScape, 2010-09), his hammers, often twice, that Protect from Melee stops, a skull at everyone, partly through Protect from Magic (2012-04, Tip.It), the clap of both hammers, two blows on all beside him through prayer that stop the protection prayers of whoever they hurt, his keeping to one player but for a defensive fighter, his hammering of whoever stays under him, his animations and sounds (601, 634), his life points and highest hits (2010 to 2012)

**Ours**

- the numbers, from the fan server's (darkan) boss scripts where it has one (`AbandonedBosses.kt` names each): when specials come, the bulwark beast's armour of 50 points and each pickaxe's chip, how often each of its attacks comes, what its rocks hurt, the 10 prayer points and its trample's animation, the rot's tick, first time and cleanse threshold, the points it takes at each level, how often each of the cursebearer's attacks comes and how long he stays on one, his life points and hits between the levels known, which of two sounds is his hit's and which his death's, the share of each of Ihlakhizan's attacks, his ten blobs and their reach of a tile (one wiki revision of 2010-07), the glow every 40 to 60 ticks ("about once every thirty seconds", 2010-04 to 06), 75 to 85% as the flash's share, the shadow after ten ticks and every ten, for up to a tenth of one's life points, how long he stays on one of a party, his life points and hits between the levels known, how often Bal'lak roars, claps and casts, his bar's rise of one every two ticks, his skull's 60% of his highest hit and half of it through prayer, a pool's 3 to 11 a time and a point of Defence and Prayer, 8 ticks without protection prayers (the wiki's later page), three ticks of grace under him, which of his animations is which attack's, his life points and hits between and past the levels known, the horde's spawn rate, how much and how often she heals, its skeletons' levels, halved Defence and hits between the lowest and highest level, two of her four lines and the blocking animation, how often the geomancer blasts everyone, how the points he takes and heals grow with his level, how hard his ball and entangle hurt, his highest hits below level 103 and between and past the known ones, and which two sounds are his when hit and dying (the likeliest)
- seqs and spots are 601's

</details>

<details>
<summary>Furnished bosses</summary>

**The wiki**

- each mechanic (Bosses page 2011-07 and each boss's page, 2011-10): the Rammernaut's swing every six ticks (npc parameter 14), the like-looking one that puts out protection prayers and the spin within two squares (wiki 2010-07 to 2012-11), his charge, every 5 to 10 seconds against Protect from Melee and seldom without (wiki 2010-11, Tip.It, the Smuggler), its fling of six squares, hurt on landing, stun and prayers off (wiki 2010-04 on, its clip of 2010-04-13), the spin through prayer after it that takes a Defence level, his fall at a wall for as long as his animation lasts and at once in a corner (wiki 2010-05 on), no binding spell on him, his life points and highest hits (wiki 2010-04 to 2012-11), his bonuses (Jagex's files)
- Stomp's place in the far wall (601's map; the wiki's pictures of 2010-04-14 and 2013-02-03), an attack every four ticks (npc parameter 14), his claw and his stones at all, the ball below two thirds and the slow stone below one, a quarter of life points to all within a square (wiki 2010-04 to 2012-11, Tip.It), prayers halved in the last third (wiki 2010-09 on), his stance at each third gone, crystals before rocks, a rock's quarter of life points, the square it spares, the third he takes back, the kept crystal (wiki 2010-05 to 2012-11), rocks broken by his stones (wiki 2010-05, Jagex 2011-03-15) and mined ("Mine", build 727), life points at 88 and 122 and the highest hit at 122 (wiki 2011-06 on), his bonuses, dead form and hum (Jagex's files)
- Har'Lakk's attack every five ticks (npc parameter 14), swipe or grey sludge as often beside him, nothing but sludge at one who prays against melee or magic, its drain of prayer where it hits one who prays against magic (2011-07), his arms swung together, two blows at all under and beside him, through prayer, that stop the protection prayers of whoever they hurt (2010-05 on), his portals of three by three for 20 ticks (601's spots 2581 to 2586), stronger by their own age whoever stood in them (2011-07): fire 5% of life points more each time (2012-06), miasma as much more poison, the third a level more off all skills but four (2011-07)
- one at once over whoever halts where he can't reach (2011-07), more at two who stand close, fewer at one who prays against magic (Tip.It)
- the cure at his death, his life points at 117, 162 and 508 and highest hits at 84, 117, 162 and 508 (2011-06 and 07), his bonuses (Jagex's files), his sounds and the portals' (634)
- Lexicus's attack every four ticks (npc parameter 14), words, pages and the book itself, each stopped by its own prayer (wiki 2010-04 to 2012-07, Sonic's guide), how he comes up to those near him (2010-05), the third of melee that rebounds and its message (2010-07), "Almanac army, attack!" as he is met and after each teleport, two tomes a player near the players (Sonic's guide), fewer at his low levels (Jagex, 2011-03-15), of his own step of fourteen, every five ticks (npc parameter 14), all from afar, one life point, only partly stopped by prayer (2010-05 to 2012-07), gone with him (2010-07), "Book barrage!" from the shelves to where each player stood, each book up to a fifth of 990 life points through any prayer and 1000 to a familiar (2010-06 to 2012-07), a fixed number of teleports as his life points go (2010-06, 2016-05) and idle ones with nobody to fight (2010-07), his life points at 79, 108, 169 and 255 and highest hits at 108 and 169 (2010-07 to 2011-12), his and his tomes' bonuses (Jagex's files)
- Sagittare's shot every three ticks (npc parameter 14), half ranged and half magic whatever one prays (2011), at one or at everyone, the barbs that stop one's running even through Protect from Missiles and the freeze that holds only whom it hurts (Tip.It), ranged that does nothing to him, his arrow rain at each fifth of his life points and at the last one (2010-05 on), on all within two squares through prayer (2010-04 on), the blow that leaves him one life point and the second hurt that kills him before he is off (2011-07 to 11), his teleports near whom he fights (Jagex 2011-03-15) and last to the middle (2010-12), his corner of the outer path (a shot of 2012-11), his life points at 67, 96, 134 and 201 and highest hits there (2010-05 to 2011-08), his bonuses (Jagex's files), his bow's sounds (Jagex's of June 2011)
- the Night-gazer's attack every four ticks (npc parameter 14), weak magic that Protect from Magic stops and now and then his stronger goo that comes through Protect from Missiles (2010-11 on), a quarter of the damage through for each lit pillar and nothing with none (2010-06), pillars lit without a tinderbox (2010-04), out sooner for a larger party (Jagex 2011-03-15) and hurting all within two squares through prayer (2010-07), his slam only at who is beside him (2010-06), three seconds in coming, up to three quarters of one's life points at every level (2010-10), those who come late only thrown (2011-07), his spin at everyone that takes three tenths of their run energy whatever they pray and in his first form blows pillars out (Tip.It, 2011-07), his second form, whole again with four fifths of the life points, floating about the room (2010-11) with every pillar lit for good, its flash that stuns through Protect from Magic (Tip.It), poison that does nothing, his life points at 85 and 117 and highest magic hits there (2010 to 2012), his bonuses (Jagex's files), his animations told apart by their glints and sounds

**Ours**

- the numbers, from the fan server's boss scripts (`FurnishedBosses.kt` names each): which animation is the Rammernaut's prayer-breaking swing, how often each of his attacks comes (spin and charge the fan server's), how long protection prayers stay out, how he steers his charge, its lowest damage, his highest hits between the known levels, how often each of Stomp's attacks comes (the slow stone the fan server's), the slow stone's flight, the 27 ticks of his stance (a fan server's), the order of the colours where sources disagree, his eleven rocks and how many break, his life points and highest hits at other levels
- Har'Lakk's portal one attack in four (a fan server's) and how often each kind comes, half a hit in prayer points (a fan server's), 8 ticks without protection prayers (a fan server's), how seldom he walks up and turns on another, his numbers between and past the levels known, which of the launch demons' seqs is which attack's (601 has them share one set)
- Lexicus's pages one cast in four, his book half the time beside him and the barrage one attack in six after two others, his teleports at each fifth of his life points and where he lands (a fan server's spots), two to four books a player, their reach of a square, their lowest damage and five ticks in the air, one tome a player from his two weakest forms, the 60% of a tome's hit that passes prayer (a fan server's), half a minute without a blow as idle, his arm in the air (601's 13471) for his shouts, his and his tomes' numbers at other levels
- Sagittare's share of each shot, the barbs that take half the time and the ticks and damage of his arrow rain (a fan server's), which shots cost him a fourth tick, which corner he starts in, how far along the spiral he lands and how often inward, his numbers between and past the levels known, the sound of his ice
- how often each of the Night-gazer's attacks comes, that half of his goo comes through prayer, how much stronger it is, the pillars' 30 seconds less 3 a player and the quarter of one's life points they take (a fan server's), one pillar in two blown out by a spin, that he throws one two squares (a fan server's), where his second form floats and that it comes up to nobody, the flash's 3 seconds stunned and 9 held (measured in 2022), his numbers at other levels
- his and the others' block and death seqs by length among each skeleton's own

</details>

<details>
<summary>Occult bosses</summary>

**The wiki**

- each mechanic (each boss's page, 2011-10): the skeletal trio's three styles, a swing every six ticks for the warrior and four for the others (npc parameter 14), Earth Wave (the wiki), prayers that stop their style whole and change at random, each by itself (Tip.It, 2010-08-19), all on one player and then all on another (Tip.It), the warrior turning by himself too (2012-08), binds that hold through prayer (2012), life points at level 96 and highest hits at five steps (2011 to 2012), bonuses (Jagex's files), beaten with the last of the three
- the runebound behemoth's three prayers, each out for a while by its crystal, which is spent for longer (2011-04), a familiar's hits getting through them (2012-03), a swing every six ticks (npc parameter 14), never in the style its target prays against (2010-08, 2011-07), his roar while no prayer is out (2010-10, Tip.It), the orb that gathers and scatters as four on each player (2010-08-19, Jagex's animations) and never kills (wiki 2011-07-13, Tip.It), the trample at once and off one's feet (2010-08, Tip.It), life points and highest hits at three and four levels (2010 to 2011), bonuses (Jagex's files)
- the gravecreeper's sword and thrown axe every four ticks (npc parameter 14), his burning ground, prayers off as it catches and two points a hit (2010 to 2011), its look Jagex's of 12 October 2011, three burrows, the last at one life point (Tip.It, 2010-11; 2013), plinths that glow and burst unless their tomb is blessed for five prayer points (2010 to 2012), pools that stay to the end, double experience (2011-08 to 2012), life points at nine levels and highest hits at three, bonuses (Jagex's files)
- the necrolord's walk up to the hands, an attack every five ticks and now and then one a tick off (wiki 2011-03; npc parameter 14), his Earth Wave with Earth Blast's sounds (2011), which Protect from Magic stops whole (2010 to 2012), his bind and weary blast on the nine tiles aimed at, through prayer, and missed by moving (2010 to 2012), the skeletal minions of his own step, one a player and no end to them, that bar the way and shots, hit through prayer in part, give no experience and crumble 30 seconds after the room empties (2010 to 2011-05), life points and highest hits at four levels and the minions' at three (2011), bonuses (Jagex's files)
- Flesh-Spoiler Haasghenahk's swing every eight ticks in both forms and his spawn's every three (npc parameter 14), his light alone till it meets a Protect from Magic (2010-09), then a style by what his target prays (2010-11-24), whoever turns to Protect from Melee before the eyeball lands holding him (2011-11, Tip.It) but for his light at the whole room, the slam on whoever is under him (2010-11), the flesh-spoiling through prayer every 15 seconds (2012-06), his swelling, burst and whole core that stays put (2010 to 2012), five running spawn on one player at a time (2012-08) that die with it, life points at three levels, his highest hits at three and a spawn's at one (2010 to 2012), bonuses, animations, effects and sounds (Jagex's files)
- Yk'Lagor's eight mages, one of each of Jagex's eight, who fight only who fights them, with Fire Blast every five ticks, drop bones and hold him till four are drawn away or dead (2010 to 2012), "My turn!" and the blast that ends every mage left (pictures of 2010 and 2012), then a swing every three ticks from the one spot (wiki 2010-10; npc parameter 14), a blow that Protect from Melee stops while all he sees are beside him, else magic at the whole room, behind pillars too, that Protect from Magic stops most of (2011-10), nothing while everyone hides, his pull first and then his quake and pull in turn, five to eight attacks apart (2010-08), 15% healed a player pulled, prayer drained, protection prayers out, a stun (2010 to 2012), the quake up to all one's life points, teleports only from behind a pillar (2010-08-27), his words, life points at two levels and highest hits at two (2010 to 2012), bonuses, animations and sounds (Jagex's files)
- while the mages hold him his room plays 634's track 890, the quieter turn of his own (863) that no list names (the wiki, 2010-12)

**Ours**

- the numbers, from the fan server's boss scripts (`OccultBosses.kt` names each)
- of the trio's, the one tick in fifteen a prayer is picked anew is its, and how often they turn, the warrior's low Attack, the archer's arrow and the numbers between and past the levels known are ours
- of the runebound behemoth's, the 25 ticks a prayer stays out, the crystal's 50, the roar's length and a trample's five ticks are its
- how often he roars, how near the orbs fall, an orb's fifth or so of one's life points, the trample's share of his highest hit, his hurt sound and the numbers between the levels known are ours
- of the necrolord's, how often he does each spell and raises minions, the bind's eight ticks and a minion's six tenths through prayer are the fan server's
- how often an attack is a tick off, how long his bind and blast take to land, how near a minion notices one, and the numbers between the levels known (worked out by the old game's own rules) are ours
- of Flesh-Spoiler's, his light at the whole room one turn in five, a pulse of 1 to his most and where and when the spawn land are the fan server's
- either style as often at one who prays against neither, how long he waits for someone to come within reach of the eyeball, what a slam does and how often, how often a spawn leaps, that effects 2774 and 2775 are his flesh-spoiling, and the numbers between the levels known are ours
- of Yk'Lagor's, one chance in five a tick to break out, the ten ticks to his blast and five to the pull, and the seven ticks to the quake's hit are the fan server's
- the pull's five ticks, the stun's ten and the prayers' seven, how much prayer it drains, a point of prayer for a blocked blow, the two fifths of his magic that get through the prayer, how long a mage minds who drew it away, how often they cry out, and the numbers between the levels known are ours
- of the gravecreeper's, a plinth in five glowing a player, a tenth of one's life points from a burst and six tenths of the axe through prayer are its
- how often he burns and where his first two burrows come are ours
- the bosses, seqs and spots are 634's
- the block and death seqs by length among each skeleton's own
- a lit tomb keeps its Cleanse till cleansed

</details>

<details>
<summary>Warped bosses</summary>

**The wiki**

- each mechanic (each boss's page, 2011-10): Blink's runs from portal to portal, west to east or south to north alone (2011-11 on), untouchable and without a level (634's npc 12879), his steam once a run past the third pillar, halved by Protect from Missiles alone, the sunken pillars that stop him, one raised at a time for the eight ticks of Jagex's animation, the south-western one broken, his runs again at 90%, 70% and 40% of his life points, a stab, a knife, knives out of his portals at the whole room, a spell, "Magicinyaface!" through prayer, "H..here it comes!" and the Kapow at everyone he sees, an attack every three ticks (npc parameter 14), life points and highest hit at one level (before 2012-11), bonuses and animations (Jagex's files)
- the Warped Gulega's three styles at everyone in its room, familiars too, each stopped whole by its prayer (wiki 2010-11 to 2012-11), an attack every five ticks (npc parameter 14), its arms' strike that opens both its melee and its special (RuneHQ; 634's seq 15004 and spot 2877), the special's four tentacles in an X, four closer in, then one under its mark, two ticks apart (634's spot 2878; RuneHQ; pictures of 2014), fewer at a wall, that leaves whoever is still on that tile one life point through any prayer (2010-11 on), Vengeance in full against it (2011-10), players' damage halved (familiars' not; wiki 2010-12 to 2013-09), its bonuses (Jagex's files)
- Dreadnaut's maul every five ticks (npc parameter 14), only softened by Protect from Melee (Tip.It, RuneHQ), the goo that flies from under it at everyone else before him, its puddles that burn and drain Prayer (2012-08), his red beam through prayer that keeps protection prayers off five seconds, "You can't run forever!" and the scream at everyone before him, a Magic level for each hitpoint it takes (2010-11 to 2012-01), nothing of goo or scream behind him (the Smuggler), the two brutes who talk of him till he kills them, no snare from the Blaster (Tip.It), life points and highest hit at one level (2010-11-26), bonuses, animations and scream (Jagex's files)
- the Hope devourer's attack every four ticks (npc parameter 14), its tusks stopped whole by Protect from Melee (2011-09), its aura, the same small hit on everyone whatever they pray (2010-11 to 2011-09) and a stat drained unless they pray against magic (2012-03), its roar, whose words come before its breath (two bots of 2011 to 2013; the four ticks between are the wiki's of 2022), that hurts only those who still pray against a style, heals it, makes it stronger and keeps those prayers off (2010-12), its knock-back through prayer that stuns and lowers Defence (2010-11 to 2012), its stomp, that it can't walk over players, that it keeps to one player while they fight it (2011-09, 2012-06), its bonuses, animations and sounds (Jagex's files), its room as mended on 2011-03-15 (his map files)
- World-gorger Shukarhazh's three famished eyes, the ranger's in the wall across from the way in, the mage's to the right of it and the warrior's to the left (pictures of 2011-09 and 2012-04), whose open sight leaves him no defence in their style and whose shutting makes him resist it (Jagex's parameters 5 to 9; wiki 2010-11 on), the caps of 5 with all open and 15 with one shut (50 and 150 of 2011's life points), his tail while none is shut and his magic, through prayer in part, while one is (wiki 2012-05), eight ticks between his attacks and 24 between each eye's (parameter 14), an eye's ball over three by three tiles that Protect from Missiles stops, an eye shut for thirty seconds as an engorged eye, his eight bodies and his lids' fourteen animations (634's), what he says of your hits (wiki 2011-01), the crush under him, and healing while nobody is there in hard mode (2013-09)
- Kal'Ger's general and his news (wiki 2010-11 on; Jagex's patch notes of 2010-12-07), his flight over the lava and his five weapons off the walls in order, nothing hurting him between two, a little healed before the maul alone (wiki 2010-11), four ticks between his attacks and three with the maul (Jagex's parameter 14), what each weapon leaves him weak to (parameters 5 to 9), his staff and bow at everyone in the room (Jagex's pictures of 2010-10 and 2010-12), 99 at most with the maul at any level, the cap of 50 (500 of 2011's life points), his hits softened by prayer and by armour alike and his anger at prayers, the growl at eight and all but one life point at ten (wiki 2010-12), the stomp on all about him, the lava for the whole party when one stays past it, the Piety or Turmoil he takes up with the maul, the warped sphere for ten life points, and his last blast

**Ours**

- the numbers, from the fan server's boss scripts (`WarpedBosses.kt` names each)
- the bosses, seqs and spots are 634's
- of Kal'Ger's, a fifth of his life points a weapon, 15% healed, where he flies, what gets through a prayer (60%, 30% of the two-handed sword), six ticks in the lava at 3 to 8 each, 35 ticks without an attack, the reach of his stomp and his blast and the sphere's places are the fan server's
- his life points in proportion to the one figure of 2012 (21,700 at level 703), his highest hits between levels, how long his general talks, ten ticks to get back over the lava, eight without a protection prayer, 25 with another's Piety and armour counting by its tier are ours
- his staff's orb and its burst are upstream's in the blue of Jagex's picture, as 634's are particles our client lacks
- of Blink's, two tiles a tick, the steam's 20 to 60, five ticks from warning to Kapow, one attack in ten a Kapow, one spell in seven unstoppable and how he picks among the rest are the fan server's
- half of his throws into a portal, three volleys, Protect from Missiles halving them, the Kapow's 50% to 75% of your life points (Jagex's words, but of 2026), being thrown out of a portal he is stopped in, and the numbers at the other levels are ours
- his cloud, Kapow and steam are upstream's dust in the colours of Jagex's particles
- of Dreadnaut's, one attack in five the beam, 60% through prayer, two tiles of goo, puddles of 50 ticks and up to a quarter of your life points, and 25 ticks out of reach before he shouts are the fan server's
- three prayer points a time in a puddle, Protect from Missiles softening goo and scream, the brutes one time in four, which animation the scream has, and the numbers at the other levels are ours
- his sounds are the Rammernaut's (his own are recordings our client can't play)
- of Gulega's, one attack in four of each kind, six ticks from strike to hit, seven to its next attack and three for a shot are the fan server's
- its melee missing whoever has left the tile a tick later, whom the special picks, and its highest hits (18 to 63, by the old game's formula; "500+" of 2012 is one of them) are ours
- its roars are a stand-in's, Jagex's being recordings our client can't play
- of the Hope devourer's, one attack in ten the roar, from any distance and eight ticks to its next attack, one other in five the knock-back, two tiles, both at 85% to 100% of its most, prayers off for eight ticks, and the aura every 20 ticks with 1% to 6% of one stat are the fan server's
- 5% stronger a meal, four times at most, one Defence level a knock-back, eight ticks without a blow before it turns to another, and its numbers by level (17 to 64, by the old game's formula) are ours
- of World-gorger's, 60% of his magic through prayer and 25% to 100% of its most for a ball are the fan server's
- the highest hits (17 to 60, a ball 24 to 30, by the old game's formula), the life points, the three ticks a ball takes and that he says how he takes your hits once till an eye changes are ours
- that a shut eye makes him hit harder in its style (wiki 2012-03) is left out, as no source has a figure and Jagex's strength bonuses do not change
- Kal'Ger's forms are 634's in the fan server's weapon order, and Gulega's magic and ranged swings as the fan server labels them

</details>

---

## 🎒 Gear, skills and spells

| | The wiki | Ours |
|---|---|---|
| Gear | bonuses and wield levels (the items' pages, 2010-2011) | the anims and slots of the overworld item of the same kind |
| Start room stations | furnace, anvils, Runecrafting altar, spinning wheel, Summoning obelisk, water trough "by complexity" (Rooms page 2010-07) | which complexity brings which (3: furnace, anvils, altar; 4: wheel; 5: obelisk, trough), as the template columns hold them (`Floors.startColumn`) |
| Making | smelting and the smithing tables (2010-05), spinning (2011-10, the earliest with it), sewing cloth and leather, fletching bows and staves (2010-04), shafts, arrows and traps (2011-10), runes at a fiftieth of the overworld's XP (2010-04-15 on) and staves (2010-04, 2011-08), herblore's herbs, potions and secondaries (2011-06) | duskweed spinning XP (6, unknown there), a staff's fletching XP (the shortbow's), a thread a sewn piece; one made every three ticks (`Crafts.kt`) |
| Food and drink | branches' Firemaking levels and XP, fish and potato dishes' levels, XP and heals (life points over ten), crops' levels and XP (2010-04), potions' effects (2011-06) | burning (half at the level, 2.5% less a level, less on a range and with better branches), a fire's minute or two, a range staying lit, crops 50 ticks a stage with 3-6 harvests, weapon poison lasting while wielded (`Provisions.kt`) |
| Hunter | traps' and mastyxes' levels and XP, big bones and hides; a higher-tier trap catches better (2010-04) | the catch chance (half at one tier, a tenth a tier above), 2-4 hides a skinning, a mastyx in 1 room in 3 from complexity 4 (`Hunter.kt`) |
| Prayer altars | Prayer back from the floor's store (`Floors.prayerCap`), Quick-Recharge (2010-10-06); the floor's bones offered for four times burying's XP (2010-07-19 on; the Prayer page, 2010-12) | the offering's look and pace, a house altar's (`DungeonAltars.kt`); frost dragons drop dragon bones here, not their own (180 XP, 720 at an altar) |
| Summoning | the obelisk infuses a pouch from its charm and tertiary (no shards or pouch since 28 April 2010), each family's levels and infusing XP (Dungeoneering/Summoning 2011-08); a higher charm made lower at the obelisk | renewing points to full at once; ten scrolls from a pouch at the obelisk, for no XP, as on the surface (`Summoning.kt`) |
| Blood necklace | its pulse every 15 s: each monster next to its wearer that is fighting a player is hit for 2011's 40 (4 here, scaled down by Hitpoints below 91) and the wearer healed by what it dealt; its bonuses (+11 melee, +8 magic and ranged, attack and defence, +11 strength), neck slot, no requirement (601's obj params) (2011-10 and 2012-11 Blood necklace pages) | (`BloodNecklace.kt`) |
| Seeker's charm | its bonuses (+15 ranged, +10 magic attack and defence, -3 melee attack, -4 strength), neck slot, no requirement; nothing more (2011-10 Seeker's charm page: no effect) | the seekers drop nothing yet (`open-notes.md`) |

<details>
<summary>Smuggler</summary>

**The wiki**

- in every start room
- trades in rusty coins and buys what can't be traded, for 30% of its value (the "Smuggler value" lists)
- sells nothing at complexity 1
- his stock at each complexity and his prices are 601's own (enums 2987-2994, obj param 1046 as `rusty_coin_price`)
- an item used on him: "Never seen anything like it before. I've no idea, sorry." for those the 2011 and 2014 pages name
- his advice on the boss once its room is open, Icy Bones's, Lakhrahnaz's, the luminescent icefiend's, the gluttonous behemoth's, To'Kash's, the skeletal horde's, the bulwark beast's, the unholy cursebearer's, Ihlakhizan's, the geomancer's, Bal'lak's, the Rammernaut's, Stomp's, Har'Lakk's, Lexicus's, Sagittare's, the skeletal trio's, Night-gazer's, the gravecreeper's, the runebound behemoth's, the necrolord's, Flesh-Spoiler Haasghenahk's, Yk'Lagor's, Blink's, Dreadnaut's, the Warped Gulega's, the Hope devourer's, World-gorger's and Kal'Ger's in his words

**Ours**: where he stands, his talk (a fan server's), his explanation of any other item (its examine and his price: no capture holds his), no advice on the other bosses (no capture), 100 of each item in stock, the shop window (the usual one, his stock under its three tabs, Resources, Supplies and Tools: 620's components 35-52, not 601's own) (`Smuggler.kt`)

</details>

<details>
<summary>Start kit</summary>

**The wiki**

- "armour, weapons, food by difficulty"
- armour and weapons at complexities 1-2, armour at 3, the type by Attack/Ranged/Magic (Complexity page 2010-04, 2011-08)
- "a small selection" of weapons on the start room's tables from 3, and of armour from 4 (RuneHQ 2012-02), up to tier 8 and 20 levels under the skill (Rooms page fetched 2026-12-17)

**Ours**

- the kit's first tier, the pages naming none
- two weapons and two pieces a member on the tables, each of any tier up to the party's best (`Supplies.table`)
- the tools a complexity needs, always: no toolbelt works on a floor, 2010 having none (`Supplies.kit`, the floor's zone)
- beside them, cooked fish on the middle table, a tier-1 set of each style below complexity 4, and from 4 rusty coins with a pickaxe or hatchet only where the floor needs one
- at any complexity an anti-dragon shield where a dragon can come (its page, 2011-07: "commonly found on the starting tables") (`StartRoom`)

</details>

<details>
<summary>Resources</summary>

**The wiki**

- rocks, trees, textiles, fishing spots from the complexity bringing the skill
- ten tiers each, level 1 then 10t
- their XP (Mining, Woodcutting, Fishing, Farming pages 2010-04)
- thieves' chests' levels and XP (Thieving 2010-04-17)
- none grow back

**Ours**

- 1 in 3 a room of each kind, up to the tier the party's best level works, against a wall away from the doors (a fan server's), a fishing spot on a water tile
- a swing's chance (30% at the level, 1.5% a level, 5% a tool tier)
- when one gives out (rock 1 in 5, tree 1 in 8, fish 10-14 catches, textile 3-6 picks)
- a chest's loot (a fan server's)
- Express's skilling dials don't apply here (`Resources.kt`)

</details>

<details>
<summary>Familiars</summary>

**The wiki**

- a pouch summons its familiar in a dungeon after Wolf Whistle: the pouch's level, a point a tier (2010's; 2018 made points tenfold), the family's first summon XP and 0.5 a tier (2011-08)
- 2010's minutes (15 for the fighters, 20 hoardstalkers, 60 worldbearers, 10 skinweavers)
- the fighters add their tier to their style's defence bonus, worldbearers carry 12 and 2 a tier, hoardstalkers forage their tier's materials into a slot a tier, skinweavers add 1, 2 or 3 to food (2011's 10, 20, 30 life points)
- the specials' points and effects from each familiar's page (Sundering Strike, Poisonous Shot and Snaring Wave at half again the accuracy; Aptitude +1 to non-combat skills; Second Wind a fifth of run energy)
- 634's npcs (11106-11225)

**Ours**

- no drain of points while out
- Poisonous Shot's poison (2 to 5), Glimmer of Light's heal (4 a tier), the forage's pace (the surface foragers')
- Aptitude's boost shows
- a familiar joins its owner's fight though floors are single-way
- it goes when its owner leaves (`DgFamiliars.kt`)

</details>

<details>
<summary>Gear and Slayer uniques</summary>

**The wiki**

- every wearable Daemonheim item and reward (1,005) against Jagex's own item files, held by `gear.tsv` in the tests: bonuses of build 685 (2011-11-26, the first files that have them), wield levels, attack speeds and arrows of build 727 (2012-07), the weapon kinds of 601 (2010-04)
- the bonus tables of 394 item pages before 2011-11-20 agree but for 22 copying slips. The Grounding boots' 83 is their page's (the 2011 file's 57 was put right by 2012). Staves' magic damage is Jagex's parameter 685: empowered 10%, catalytic 15%, empowered catalytic 20%, celestial 30%, Doomcore 25%. The uniques' effects are their pages' of 2010-07 to 2012-10: the ice daggers' one hit in five for 50 more (100 with the defender), magic, so a foe praying against magic stops it, with Magic experience
- the Frostbite dagger with the Flameburst defender 10% more Attack and 10 off the most
- the hood's wearer unseen by forgotten warriors and rangers, zombies, skeletons but the casting ones, giant skeletons and hill giants, till a forgotten mage, necromancer, seeker, reborn mage or mercenary leader uncloaks them with its first attack
- the Hexhunter bow from 100% to 200% damage by the target's Magic level, which counts to 99
- the necklace's hit on all beside its wearer every 15 seconds, healing them

**Ours**

- the uncloaking lasts 2 ticks for each of the caster's combat levels ("a couple of minutes" at most) and leaves with the floor
- trolls and reborn warriors, whom the page never names, do not see the hood
- the bow's damage rises evenly, and demons, dragons, bosses and the other magical ones it is "best against" have their combat level's magic where our data gives none
- the dagger's hit gives 2 Magic experience a hitpoint. The Gravite longsword keeps 54 strength (Jagex's 54.5, and we have whole ones). The staff takes 83 Magic only (today's "or 68 Attack and 68 Magic" has no place in the requirements format). The armour's absorption is in the config but only the reward shields' does anything. Daemonheim's arrows fly as the surface's bronze to dragon by tier (`ammo_configs.json`)

</details>

<details>
<summary>Binding</summary>

**The wiki**

- (b) copies of 601's, the gem amulets' among them
- 1/2/3/4/5 binds at 1/20/50/90/120 (2013-05 and 2013-10 pages, from the 13 November 2012 update; 2010-04 to 2011-06 had 1/2/3/4 at 1/50/100/120)
- ammunition apart up to 125 (first in the 2010-08 page)
- worn at each floor's start (2011; 2010 put them in the pack)
- not sold or alched (1 September 2010)

**Ours**

- one kind of ammunition to 225, which 2013's Stacked task asks of it (2010's pages: 125)
- the gem amulets get Bind from the cache tool (601 and 634 give their (b) copies but no Bind on the amulets), and nothing in a dungeon drops one: no page names a source (`Binds.kt`)

</details>

<details>
<summary>Loadouts</summary>

**The wiki**

- since 13 November 2012 (2013-05/10 Dungeoneering pages, 2014-11 Smuggler page): ten bound items held, three loadouts of up to the level's count set up at the Smuggler's Bind, the ticked one's items each floor, the arrow taking one now
- the Bound items setup screen is 2013's own (cache 465's interface 116 and its sprites; the wiki's 2013-09-11 screenshot)

**Ours**

- 2013's drags are options here (a bound item's Loadout 1-3 and Destroy, a loadout item's Clear: 530's client runs no 2013 scripts), and its frame, which 2013's scripts drew, is lines in the screenshot's colours under 465's own banner, knotwork and close button
- a loadout row's slots are green when ticked, olive otherwise, red past the level's count (the screenshot shows the three colours, not their rule)
- twelve held after the Hard Daemonheim Tasks waits for the tasks (`BindSetup.kt`, the cache tool's `DgBinds2013.kt`)

</details>

<details>
<summary>Spellbook</summary>

**The wiki**

- 2010's Daemonheim spellbook (12 April 2010; the Dungeoneering Magic, Create Gatestone, Gatestone, Group gatestone and Group Gatestone Teleport pages, 2010-2011): its standard and lunar spells (the lunar ones after Lunar Diplomacy, and Dream Mentor's after it), cast with Daemonheim's runes and elemental staves
- a combat spell's base XP a tenth of the surface's
- Dungeon Home Teleport to the start room
- Create Gatestone (32 Magic, 3 cosmic runes, 43.5 XP; "Making another would be pointless" with one in the pack; the one on the floor destroyed, asked first unless Quick-cast)
- Gatestone Teleport (no runes or XP, the stone shatters)
- no teleport, the home one included, from the luminescent icefiend's room
- Group Gatestone Teleport (64 Magic, 3 law runes: to the group gatestone, else its carrier, else the leader) and the start room's portal that does it free
- the group gatestone with the leader from complexity 5
- gatestones carried at a death drop where you fell
- the four surges (81 to 95 Magic, 634's seqs and spots)

**Ours**

- 634's interface 950 ported to 1170, 530's spell icons kept where 530 has them (`DgSpellbook634.kt`)
- alchemy pays the Smuggler's coins for what he would take, high alchemy twice what he pays and low two-fifths of the value (ours)
- the server lays the book out: the four filters hide their spells and the rest close up in 634's seven columns, the lacking-runes filter looked at again on each click in the book
- Defensive Casting a toggle told by a message
- Autocast with a staff wielded, its frame on the spell
- Gatestone Teleport looks like the standard teleport (no capture names 634's)
- the surges' 634 casts and graphics at seqs 13580-13587 and spots 3170-3182, their sounds the waves'
- the group gatestone is 634's 18829, ours 20328 (`DgSpellbook.kt`)

</details>

<details>
<summary>The capes</summary>

**The wiki**

- Thok's cape at 99 for 99,000
- the master cape at 120 for 120,000 from Thok, +9 to every defence and +4 prayer (2011-02 page; released 19 August 2010, ported from 634's 19709 to 20300)

**Ours**

- the 99 cape is always untrimmed: as remembered from play and the master cape page's trivia ("it will not trim an untrimmed Dungeoneering cape"), though the cape page's main text has it trimmed when another skill is 99
- Thok's lines for the master cape
- the Skillcape emotes, 601's and 634's own seqs, spots and the three forms' npcs (11227-11229, "Dungeoneering skillcape (melee)", "(mage)", "(ranger)") in a fan server's order and timing, read for ids only (`content.skill.skillcapes.DgCapes`)

</details>

<details>
<summary>Ring classes</summary>

**The wiki**: twelve classes bought tier by tier to 10 for 135 to 233,000 tokens, each tier's effect, working worn and inside a dungeon only, Switch-to turning the ring into the class's (634's 18817-18828, ours 20316-20327), one reset refunding every token (Ring of kinship/Classes 2011, 634's interface 993 and its texts)

**Ours**

- 634's interface ported whole to 1122 and filled by the world (`KinshipClasses.kt`): no ring tint by tab (530 cannot tint a sprite: each row shows its class ring's icon) and no tier tooltips (the upgrade dialog says the current and next tier)
- Quick-switch (a menu of the classes put on it from the interface, else all bought)
- the blaster's slow (2 ticks) and snare (5)
- a skill task's failure is a skill door's
- the blitzer reads the spell before the cast

</details>

---

## 🧑‍🤝‍🧑 Parties, screens and rewards

| | The wiki | Ours |
|---|---|---|
| Guide mode | the Party Details' toggle; on, the dungeon map shows "the safest and quickest path" to the boss; a tenth off the floor's XP (634's clientscript 3275) | the leader's, as floor and complexity are (601's dark overlay over its box for the rest); the route drawn as 601's unused map sprite 2832 (a boot and an arrow) on each room shown that lies on the way, 601's scripts that drew it being lost (`Parties.guide`, `DungeonMapView`) |
| Floor end | the ladder vote ("a minute a member"), the end screen's lines, Ready or Leave (2011 Dungeoneering and winterface pages); the chatbox's count to the next floor, 30 of 2 ticks each (a floor 9 end filmed in 2010) | after the count the undecided go on (`FloorEnd.kt`) |
| Level 120 | Dungeoneering alone goes past 99, to 120 at 104,273,167 XP on the same curve (`Skills.maxLevel`); 2010's skills tab (601's 320, ported whole with its scripts, `DG_SCRIPTED`) shows its level, total and tooltip; its skill guide is 601's (scripts 3354, 3355) put into 530's as skill 25 | the tab's Set Objective (no source gives the server's side); clicking a flashing Dungeoneering icon opens its guide, as 530's level-up guide (741) has no Dungeoneering |
| People | the tutor's ring and examines, Thok's cape at 99, the Rewards trader's lines (2010 pages) | their talk beyond the wiki's quoted lines; the tutor, trader and Thok stand at 601's spawn tiles |

<details>
<summary>Parties</summary>

**The wiki**

- up to five, formed and run from the ring
- invites on the peninsula
- the leader picks floor and complexity, size and difficulty at the entrance
- a floor or complexity shut to any member is dark or grey and takes no click, with who it is shut to
- the leader is asked before the party goes down at less than they chose

**Ours**

- a party is a Group Finder group of the "dg" activity (`Parties.kt`)
- with the `dg_floors_by_level` dial (Express) a floor is open to whoever has its level, cleared before or not (`Member.open`)

</details>

<details>
<summary>Waiting rooms</summary>

**The wiki**

- the hall's barriers to a room for each group of floors: "In the central 'Free-for-all' barrier, players are automatically teamed up to form a party to any floor. Using any of the other barriers will allow you to enter a dungeon with other people in the room to that specific type of floor. If there are no other suitable adventurers waiting, can solo the dungeon by themselves"
- Abandoned 1's barrier "if unlocked floor level above 11", Furnished's above 17, Abandoned 2's above 29, Frozen's "if unlocked access to complexity level 6" (Dungeoneering page, 2012-01-22)

**Ours**

- which room is behind which barrier (the map's, `WaitingRooms.ROOMS`)
- a team fills while its people wait inside, up to five, people first and bots for the empty places after about five seconds, and goes down once full, after 30 seconds with two or more, after a minute with one
- a party formed outside stays together and waits for its own
- the longest-waiting person's party leads, at the floor and complexity its leader chose where the room and all in the team have them, else the deepest of the room's floors every member has open at the highest complexity all have (Frozen's room at 6), the largest size the count allows, made for the whole party
- a barrier says what its room takes to one it refuses
- 601's map has no Occult or Warped barrier, so their rooms stand empty (`WaitingRooms.kt`). The hall's regulars are scripted bots (`platform.bots.minigames.daemonheim`): some wait in the rooms their level opens and more walk in when a person waits, of a level that suits that person
- the rest stand in Group Finder parties that take people, who lead them down
- on a floor bots play for themselves within three rooms of their person, one of them staying close: they look into rooms and clear them, fetch keys and open the doors those, their skills and dead guardians allow, bring a tool from the start room and work some puzzles (`DungeonExplorer`: fallen rocks, Fremennik camp, broken channels, flip tiles, monolith, ghosts, mercenary leader, ramokee familiars, the statues' emotes once he is on a pad, levers once he pulls the first), leaving the rest and the boss's door to him
- they come when his fight goes badly and to the boss, eat, and climb the boss's ladder after him
- a party of bots alone never goes down, but leaves the hall after a while as a party going down does

</details>

<details>
<summary>Interfaces</summary>

**The wiki**: 601's own: party panel 939, floor 947 and complexity 938 (ported whole to 804, 753, 714, `Rs601.kt`'s `DG_IFACES`)

**Ours**

- their scripts are 601's, so the world fills them (`PartyPanel`, `Selects.kt`)
- the floor list's scrollbar is 530's own (clientscript 30 on 601's bar; 601's 3289 scrolled the rows and the chosen row's highlight together, and 530's scroll proc 37 is given a first step that does so for this window: `Rs601.kt`'s `DG_ONLOAD`, `DG_SCROLL_TWIN`)
- the floor window's member columns as the wiki's Select Floor shots of 13 and 16 April 2010 show them: the bar lit down to the deepest open floor, the yellow marker under it, a tick on each floor cleared since the last reset

</details>

<details>
<summary>Shared XP</summary>

**The wiki**

- each player's own toggle, the XP button by their name in the party panel, on by default and changeable inside
- a skill's XP in a dungeon (crafting, gathering, cooking, firemaking, farming, hunting, runecrafting, skill doors, puzzles) 55% to the doer and 45% to sharers with the action's level
- never combat XP from fighting or Prayer from bones (Dungeoneering page 2010-09, 2013-05)

**Ours**

- the 45% split between several sharers (the page measured a pair)
- the button's on and off look (601's scripts) (`SharedXp.kt`)

</details>

<details>
<summary>Journals</summary>

**The wiki**

- 601's 42 (chronicles 1-18, Marmaros and Thok 1-6, three each of the Behemoth, Stalker and Kal'gerion notes, nine others): kept once picked up and never dropped again, read from the book or the tutor (2011-10 journals page)
- a chronicle by the ladder 1 in 4 on floors 2n-1 and 2n, a letter 1 in 1,000 from a monster by floor band, each boss's own journal (the later page's sources)
- the tutor's list is 601's Dungeon Journal (948, our 1172), the texts the RuneScape Wiki's transcripts (`server/data/dungeoneering/journals.json`), their examines the wiki's

**Ours**

- a boss's own journal 1 in 4 (no source gives it)
- which 948 box holds which notes (601's scripts named them: ours Behemoth bottom left, Stalker and Kal'gerion top right)
- the reading screen is the journal scroll (275) (`Journals.kt`)

</details>

<details>
<summary>End screen</summary>

**The wiki**: 634's own window 933 with its clientscripts, enums, sprites and sounds (our 761, `DgEndScreen634.kt`): the fade, each line in turn with its sound, the bars, the numbers counting up, the skulls, the titles with their rule under the mouse, each member's numbered box. The scripts are the same from build 604 to 637, and their sounds and timing match the film's

**Ours**

- the world sends the percentages, the scripts' own, so the lines always add up to what `Floors.xp` pays (`EndScreen.values`)
- a click anywhere on the window skips to the end (Jagex's files give that to the arrow alone)
- the boxes come up when the animation ends

</details>

<details>
<summary>Titles</summary>

**The wiki**

- up to six a player under their name, combat first, green then yellow then red, It's Too Easy! first
- Berserker, Battle-mage and Sharpshooter the most melee, magic and ranged damage (bosses' not counted; any in solo), It's Too Easy! all three, Kill Stealer the most killing blows (two or more), Most Deaths (a tie gives it to none), Nine Lives (eight deaths), Survivor (no death), Leecher (stayed in the start room, two or more), Nothing Special (no other title, two or more) (Dungeoneering/Titles, 2011-07-19)
- names, colours and hover text from 634's enums 2857 to 2859

**Ours**: (`Titles.kt`)

</details>

<details>
<summary>Hard mode</summary>

**The wiki**

- complexity 6, for a leader with the Elite tasks and 95 Dungeoneering, the party free of them
- "Activate Hard Mode?"
- medium for one or two, large for three to five
- monsters and bosses at their maximum levels
- every door a guardian door
- skill doors 90 or more
- no teleport out of its boss room
- its own floor count, never reset, and the end line naming the lowest floor left (Dungeoneering/Hard mode, 2013-10-22)

**Ours**

- asked at the climb down rather than after the complexity is set
- "maximum level" is the floor's cap set for five at complexity 6
- the room's monsters guard every door on (2013 also kept you from going back)
- set for the whole party, and kept for the next floor it goes on to while its leader may lead one (`HardMode.kt`)

</details>

<details>
<summary>Daemonheim Tasks</summary>

**The wiki**: 2013's four sets (10 September 2013, the 2013-11-10 page): the tasks, their wording, the set order (Easy first), the aura's tiers and rewards, the tokens and lamps ("above level 23" read as 24 or more)

**Ours**

- only the tasks this world has content for, 28 of 47
- the aura is the tier claimed, working inside Daemonheim (530 has no aura slot)
- Thok alone hands them out (the page also names Drangund, Marmaros and Talsar), the list a row on the Achievement Diary tab after the six areas (four bar boxes, one a set) and its journal on the diaries' scroll, the chat's lines in the diaries' form ("a task in the Daemonheim area")
- the lamps owed by Thok rather than carried
- "from scratch" and "made yourself" read as on one floor
- Stacked's 225 is the one kind's whole stack (`Binds.AMMO`)
- of the aura's rewards, here: tier 1's free death a day, tier 2's runes and accumulator, tier 3's twelve bound items and 5% off recharging, tier 4's 10% off the Smuggler, prayer from bones buried in a dungeon (the page's 20 and 40 of 2013's tenfold points: 2 and 4 here) and hard mode, and the tokens and lamps (`DaemonheimTasks.kt`)

</details>

<details>
<summary>Rewards shop</summary>

**The wiki**

- the stock, prices and levels of 2011's Dungeoneering/Rewards, the 2010-2013 rewards in place of the bonecrusher, gem bag, coal bag and charming imp (this world's choice)
- experience a token a point

**Ours**

- the scroll of renewal left out (530's prayer book has no Rapid Renewal)
- 601's interface 940 ported to 1120 with its item list made by the cache tool (`rewardCells`: 7 by 7 cells, unscrolled, red when not yet affordable as the later shop's), cheapest first (`Rewards.kt`)
- the Sneakerpeeper pet is 634's npcs 13089 and 13090 (ours 11900-11901, the cache tool's SNEAK_IDS) in Summoning's `Pets`, eating eyes of newt at 80 Summoning
- the wiki lists the stock from the knowledge dump's shops (`KnowledgeDumpTest.codeShops`)

</details>

<details>
<summary>Reward items</summary>

**The wiki**

- each item's bonuses, absorption, wield levels, examine and weight, and its effect: chaotics, Gravite and the reward shields last 10 hours of combat from full, sell at 20% and are mended for 20,000 coins, or 2,000 coins and 200 tokens, a 1% (Gravite 10,000, or 1,000 coins and 65 tokens)
- the shields' 7%/14% soak over 200 life points
- the arcane necklaces' and staves' magic damage
- the ring of vigour, spirit cape, amulet of zealots, anti-poison totem, tome of frost, bone necklaces, herbicide, law and nature staves (1,000 runes, a cast in ten free), blastbox and surgebox (charges, every fifth landed cast a quarter more), longbow sight, and the scrolls of life, cleansing, efficiency, rigour and augury (2010-2011 item pages, Rewards/Full)

**Ours**

- the anims of the overworld item of the same kind
- charge in tenths of a percent, a tenth each minute in combat
- the herbicide's choice by a dialogue (634's interface 1006 isn't ported)
- the surgebox wave only (surges are the Daemonheim book's alone, and the box stays outside)
- "twice as fast" potions take two ticks for three
- what a box or staff holds is the player's, not the item's (`RewardItems`, `RewardEffects`, `RewardRunes`, `RewardScrolls`, `Herbicide`)

</details>

---

## 🕳️ Not yet here

- The master cape's smoke (particles, which 530's client has none of).
- The blood necklace's pulse shows no graphic: no capture names its spot.
- its title "of Daemonheim" (530 has no titles), its higher share of slayer monsters and of tier 8 and better items, its bosses' extra abilities, and the 15-minute timer when a party of three or more loses a member.
- Vengeance Group (no Livid Farm), the filter and toggle buttons' on and off look (634's scripts drew it), and the Tele-fail end-screen title.

<details>
<summary>The barrel puzzle</summary>

Frozen's template (square 5's chunk 40) holds only its four devouring pipes and a pad, and no source gives where its barrels, chests and expelling pipe stand. The barrels are npcs and the chests and pipe are placed by the game's server, not its maps: checked 601's (cache 263) and 634's (283) squares, the December 2013 cache (`archive/rs2013-cache465`, build 788, whose square 5 is 634's loc for loc) and 699's definitions (cache 1610, the `Rs699.kt` reader, which reads no maps); 634 has the barrel npcs (11072-11075, 11671-11673, 11686), the expelling pipe (49687) and the broken barrel bits (17422), but nothing places them, and the fan server (darkan) has no barrel room.

</details>

<details>
<summary>Titles</summary>

The end screen's (Dungeoneering/Titles, 2011-07-19 capture), those whose rule the page leaves unknown or "not confirmed" or that count what a floor here has none of: Jack-of-all-trades, Master-of-none, "A" For Effort, David and Goliath (no measure of superior or inferior), Least Harmful ("less than a certain value"), Cliffhanger and Against All Odds (under 10 life points: below one of this world's hitpoints), Balanced!, Glutton, Medic!, Meat Shield, Untouchable, M.V.P., Master Chef, Gatherer, Culinary Disaster, Rest in Peace, Beast Mode, The Chief, Handyman, I Can Has Heim Crab?, I Choose You!, the gatestone, Retribution and Vengeance titles, the skilling deaths, Knuckle Sandwich, One Hit Wonder, Party Magician, Uneconomical Alcher, WoopWoopWoop!, Ha-Trick! and Clever Girl, Least I Ain't Chicken.

</details>

<details>
<summary>Gem amulets</summary>

The dungeons' monsters and bosses drop as their pages give (`DungeonDrops.kt`: the blood necklace from the Edimmu, the seeker's charm from the seekers, each Sagittarian piece from its boss), but the gem amulets bind and nothing on this world's floors drops them (no page names a source).

</details>

<details>
<summary>Daemonheim Tasks</summary>

Those needing what this world lacks: Kitchen Aid (feeding a teammate), A Road less Travelled (the Wilderness guards), I want it All (the end screen's titles), Up to the Gods and A Prayer Opportunity (prayer altars in dungeons), Drink Me (wormwood), Healing Factor (Rapid Renewal), Alcrabholic (the rum-pumped crab), The Wanderer (catalytic wands), Orbful (off-hands, this world's choice), and the sinkhole, saga and Divination tasks (Sinking Fast, Totem Pole Position, Tales of Old, 300, Epic Epic, A Flicker in Darkness, Port Enter, Thanks for the Memories, Pass the Port).

</details>

<details>
<summary>The aura</summary>

Its cosmetic Heim crab, the daily boss choice, the ring's secondary role, the bound potion, the bonecrusher effect (the bonecrusher is left out here), the resource dungeons' extensions, Backhand, the sinkholes' bonus, the second gatestone (634's book has no spell for it; 2013's red stone is the December 2013 cache's), and the rusty coins a task at each floor's start (no capture gives how many).

</details>
