# Open notes

What content assumed, guessed or left for a later check when it was built (ids from OSRS mapped to 530, stand-in
items, tiles placed by inference): one section per feature, until it is checked. Older notes are worked through: their
tiles checked against the map, and the rest kept as a comment block in each feature's main file.

## minigame: seats for players' AI characters (TeamSeats.kt; castlewars, soulwars, stealingcreation)

- No game source has a player's AI characters, so their rules are chosen, not sourced: at most 10 of one account's
  characters in a game of Castle Wars or Soul Wars and 5 in Stealing Creation (a quarter of its 20 a side); one side an
  account; a person takes a waiting AI character's place.

## minigame/duel: Duel Tournaments (platform/live/Tournaments.kt)

- The 2007 Knowledge Base article that set them (combat_duelling) is not archived. Chosen without it: a starting
  tournament rank of the live rating plus 500, milestones every 500, and Registrars 1-4's fees of 10k, 50k, 100k and
  500k at 64 seats (a bracket charges its size/64 of that). The registrars' dialogue and their tiles are written
  without a source. 2009's brackets went up to 64 players; how one grew is not recorded: here a bracket that fills
  before its start doubles (8, 16, 32, 64), each entrant paying the fee of the size it registered at.
- Where 2009 set a round's two sides down after their duel is not recorded: here at the lobby's ladder landing (3232,5090), one tile for all, winner and loser.

## Shops: how fast a stock comes back (core/game/shops/Shop.restock)

- The OSRS wiki's Shop page gives one item a restock (the Ore seller's come in batches, of no stated size) and says
  overstock goes "slowly". A tenth of what is missing, or of what is over, at least one, each time an item's restock
  comes round is chosen here: at a restock of 100 ticks, 1,000 bought out are back in about 55 restocks.

## item: Korasi's sword and Disrupt

- The source, The Void Stares Back, is not in this world: the Void Knights sell the sword
  (content.minigame.pestcontrol.KorasiReward), else nothing gives it out. Its config is 634's bought copy (19784: Wield
  and Drop, 245,000), not the quest's (19780, Destroy).
- Disrupt's spots: 634's 1729 on the wielder and 1730 on each target, here 3800 and 3801 (Korasi634.kt). 530 has other
  spots under 1729 and 1730, purple clouds: Jagex used the numbers again in October 2010. The targets are struck a tick
  apart, as in the wiki's recording of 9 October 2010. The chain's reach (three squares from the one before) is a guess: the wiki says only "the closest enemies".
  Going through protection prayers, the hit also skips the spirit shields' cuts (KorasiSword.getFormattedHit).
- Disrupt's sounds are 530's godsword special (3865) on the wielder and Saradomin magic impact (3853) on each target, as
  Void, a build 634 server, plays them; 634's animation names none, so no cache settles it.
- In a multi-combat area the half-of-max least is dropped: the wiki of July 2011 and October 2012 says so, that of
  December 2010 gives the half only for single-way combat.
- Speed 4 ticks: the 2010 wiki's speed 6 is a scimitar's on its scale, as its trivia says, and Jagex's 2011 file has 4.
- The icon's zoom is 634's 1744: drawn with the client it is 28 by 29 pixels, as the wiki's October 2010 icon is.
- It is held in 634's own stance (render animation 1582), Jagex's of 2010; April 2011 gave all swords another.

## skill/slayer: strykewyrms (desert, jungle, ice), the full slayer helmet

- Mechanics from the 2010 wiki, numbers it lacks from a 2011-era server's script (Matrix): the wyrm surfaces two ticks
  after the stomp and attacks two later; 17 idle ticks before it burrows back; the special one swing in five, magic or
  ranged one in three; the jungle wyrm's poisons (bite 1 in 5, spell 1 in 3, severities 25 and 45 for 2010's 48 and 88).
  The desert sand's second 30 lands only on a target still on the wyrm a tick later (the wiki's "running over it").
  The special hits only its own target (the wiki's 2010 update). Attack, defence and armour levels are ours, set to the
  2010 combat levels and weaknesses; max hits are the wiki's / 10.
- Seqs no definition names, by forced priority and length (601's skeleton 3073): 12791 bite, 12792 block, 12793 death,
  12794 spell or shot, 12795 surfacing, 12796 burrowing; spots 2309-2315 as that server's script uses them.
- Desert spawns: 592's dump has none; the twelve are that server's list, east of Al Kharid. 2010's "stile due east of
  the palace" is in no archived map (575, 601), so the desert is open from the town. Jungle spawns: 592's dump (14).
- The ground is 601's: 530 blocks the desert east of Al Kharid (square 13361, 1,204 tiles 601 opened) and plants the
  Feldip jungle (9773, 509 tiles opened, 601's replanting) over five jungle spawns, so both squares are 601's whole.
  The rest of 13361 matches 530 but for 601's rock dressing. Moved a tile: the desert spawn 3376,3172 (blocked in 601
  too) to 3376,3171, and 530's npc 7044 at 2470,2937 (601's jungle) to 2471,2936. 592's fourteenth jungle
  spawn, 2416,2856, stands in 601's square 9516, land 530 has not at all: 9516 and the sea north of it (9517) are
  601's too, their locs in 61700-61899 and models in 120000-121499.
- Ours, no 2010 source: Duradel's amounts (90-140 both) and every master's weights (Chaeldar 6, Sumona 10 each,
  Duradel 7 each); the tasks' combat checks (85, 80) and tips; the off-task refusal "You can only fight strykewyrms on a
  Slayer task."; the mound's examine is the RS wiki's later one; disassembling the full helmet and its messages.
- Missing source: the charm tables; the starved ancient effigy, court summons and elite clue drops (none in this world).
- Drop rarities: common 24, uncommon 8, rare 2, very rare 0.5 (as the Living Rock Creatures'); herbs noted, 1-4.
- Ice wyrms, as from 3 March 2010 (the wiki's assignment table): Duradel assigns them after The Tale of the Muspah to
  a player who owns a fire cape (or a fire max cape: it holds one) anywhere, or who bought the 2,000-point unlock (our
  Unlock tab's "Ice strykewyrms": 2010's was on the Learn tab, which this world replaced). February's rule, no damage
  without the cape, went with that update. Fire cape +4 a hit (2010's +40), fire spells x1.5 or x2 with the cape, ice
  spells heal (the update FAQ); the freeze one spell in five for 5 ticks with Ice Barrage's graphic, as that server's
  script. Level, life points, max hits and Slayer XP are the wiki's; attack 210, defence 120 and the armour are ours
  ("remarkably low defence"); Duradel's 90-140 and weight 7, and the combat check 90, are ours.
- Their cave is 601's square 53_88 whole, with its 22 mounds from 592's dump. In 601 the Muspah's bridged entry cave
  has a named cave mouth (48188, Enter) where 575's had an unnamed one walled off, and its waterfall a tile north; the
  quest's copy is 575's, so the copy places 601's mouth (63600), clears the walls and moves the waterfall once the quest
  is done. The wiki's "dam the eastern river": Enter needs the pool's east stream blocked in that copy (the quest's
  Block-stream with a spade); every new copy opens the streams again. The archway (63601) builds a new copy with the
  player before the mouth. The staff of light: 2010's FAQ gives the whip's rate, 1/512 (2013's
  was 1/256 on task).

## area/livingrock: the Living Rock Caverns

- Combat numbers: the 2010 wiki gives only life points (2000, 2750, 4000, kept / 10), approximate max hits (120, 140,
  140: 12, 14, 14 here), the striker's speed (6) and "inaccurate". Attack, defence and armour bonuses are set to match
  those; the patriarch's "attack speed 3" is read as a slow wiki scale and kept at 4.
- The fights' seqs no definition names were picked by 575's forced priority (5-7 swings and blocks, 10 deaths, which
  hold their last frame): protector 12196 / 12194 / 12199, striker 12204 melee and 12205 throw / 12201 / 12206,
  patriarch 12208 to attack and the protector's block and death (they share one skeleton). The thrown rock is spot
  2139 (model 49360 on seq 12198). Not yet seen side by side with 2010 film.
- Guessed, no source: a deposit stands 2-5 minutes and lies collapsed 30-90 seconds; two ores at once on 1 in 4
  successes; a deposit's swing is rolled as a coal (30) or gold (40) rock, the remains' as a level-1 rock of 0.6; the
  remains crumble after 2 minutes; the camp's safe zone is x 3646-3659, y 5110-5123; the shoals hop among their 15
  map places as other spots do; landings 3651,5122 and 3015,9831; the remains' messages.
- Fishing rates from the 2010 wiki's hourly figures (cavefish 40k XP an hour at 85, rocktail 192 hours 90-99 and 8-12
  minutes an inventory at 103), a roll every 5 ticks: chance 0.0-0.13 and -0.47-0.13 across 1-99.
- Missing source: Farli's talk; the Living Rock music; the Slayer task (Kuradal); the starved ancient effigy drop;
  the creatures' charm tables (2010's charm template pages weren't kept).
- Textures 530 lacks (the creatures', deposits' and living minerals' rock, 710, is grey and drawn in each face's own
  brown) are dropped and the face keeps its own colour: the models match the wiki's pictures in colour, without the
  rock grain. The six fish are 575's models byte for byte; their icons are as much darker than the wiki's as our
  lobster's and swordfish's are.

## quest/curseofarrav: the one door into Zemouregal's base

- 530's square 12956 lacks 575's corridor east of Defender of Varrock's locked door, and the 530 squares stay
  byte-identical, so the door at 3256,10044,1 is the one door into the base: with the base key it teleports the
  player to 3264,10044,1 in 13212, the corridor's first tile, and the inner base's south door (61151) brings them back
  to 3256,10044,1. The south room's stairs and second door that 575 placed in 12956 (locs 59601-59603) are in the
  cache but not placed; the quest does not need them.

## item/tier90: the staff of light's drop

- Power of Light's ring: the shape is 2013's own sphere (spot 2320's model), stretched to the tall ellipse of the
  RS wiki's Power_of_Light.gif. 2013's seq for it (12805, which grows it from a ring on the ground) is on a skeleton
  530 cannot read, so ours stands whole for the minute. The gif draws it white; ours is pale gold.
- Dual wield: a drygore and its off-hand make one accuracy and one damage roll on the wielder's
  bonuses, shown as two hitsplats (the off-hand's a third of the roll, the main hand's the rest). RS3 rolled each
  hand; two rolls here would max 90 a swing at whip speed, over an Armadyl godsword's special on 99-hitpoint players.

## system/CoinShare: LootShare's CoinShare option (the owner's call)

- 2009 split CoinShare's coins evenly; ours weighs each member's part in the fight. The rule
  (CoinShare.weight, split): a member's weight is the damage they dealt the monster plus half (`TANKED` 0.5) the damage
  it dealt them, both since its last death (ImpactHandler's playerImpactLog and dealtToPlayers); a member under 5%
  (`MIN_PART` 0.05) of the members' total gets nothing; the rest share the coins in proportion, rounding's few coins
  to the largest share; nobody with any weight splits evenly. Healing is not counted: the engine does not track it per
  monster. Bots in the channel, scripted or RL, are members like anyone; damage by anyone outside the channel is left
  out of the total.
- Which drops: 2009 kept a list of CoinShare drops (the wiki's "List of drops affected by CoinShare", not in the
  archive). Ours: any LootShare drop CoinShare pays at least 20,000 coins each for (`MIN_PRICE`), just under a dragon
  dagger's bid, the cheapest item 2009 added to the list (13 January 2009).
- The price (BotMarket.coinSharePrice, buyDrop): where the bots buy (Express, Classic, Research), their bid less the
  GE tax, within their hourly caps (rule E1); a drop they don't buy, or not this hour, is LootShared as an item. Where
  they buy nothing (Authentic, ge_bot_bid 0) it is 2009's own model, from the archived CoinShare
  page and the 4 March 2008 update: members get "the minimum Grand Exchange price", "5% (the standard difference between
  the midpoint and the minimum on the Grand Exchange)" under it, so 95% of the guide (`GE_LOWEST`), with no caps and
  no tax; the item is "placed on the Grand Exchange" at its middle price, which here is the bots' stock (sold at the
  guide) for what they stock, and gone for the rest (earned gear: the bots sell it only at their premium).
- Messages: "CoinShare is on." / "CoinShare is off." to the channel are the 530 quick chat's own phrases; the share
  lines ("CoinShare: you received N coins as your share of X.", "...no share of X; too little of the fight was yours.")
  and the refusal ("CoinShare needs LootShare: set who can LootShare first.") are ours: no 2009 text survives.
- The toggle has no wait of its own (no 2009 source names one); each member still waits LootShare's two minutes.
  Each member's coins go to their inventory, or at their feet when it is full; never the bank.
- Its state is varp 1083's bits 17 (the LootShare icon's CoinShare look) and 18 (the setup row's button), the 530
  cache's own (scripts 48 and 601); the owner's setting is saved as a fifth field of the clan settings.

## skill/agility, quest/lairoftarn, quest/rovingelves

- Dorgesh-Kaan course (DorgeshKaanCourse): the fail chance (3% at 70 to 0.5% at 99), a grapple breaking (1 in 25, the
  RS wiki's later figure), where a fall lands (the nearest floor tile below the crossing), the split of the 2009 page's
  159 obstacle XP a way among seven obstacles (the cable swing's 22 is the page's), the course's own animations (generic
  agility ones stand in), the spanner's message and Turgall's spawn tile (OSRS's). Turgall's lines are the OSRS wiki's
  transcript; the lever's item config copies its siblings'. The entry from the city's stairs is left to the generic
  climb (not checked); the course's own stairs and ladder go to tiles the map lets you stand on.
- Lair of Tarn (LairOfTarnTraps): the receding walls' rhythm (every 6 ticks, staggered), no damage from a push, a spear
  wall shown sprung for 5 ticks, and the trapdoors' landing (the 530 map has no tile under any trapdoor; the nearest one
  a floor down). The Thieving roll to disarm a spike floor is OSRS's trap chart.
- Roving elves: Eluned's tile at the Tyras camp (2205,3162) is one off the RS wiki's pin, the nearest the map allows.
## skill/construction: the rejuvenation pool after PvP (rule Q3)

- The pool refuses for 60 seconds after a fight with another player. Its refusal, "The pool won't
  refresh you so soon after fighting another player.", is ours: no transcript, wiki page or cache text in the archive
  has one.

## quest/monkeymadness and quest/recipefordisaster: Kruk's shout and Awowogei's rock

- Kruk's shout: the OSRS wiki's Kruk page says only that he stands above Marim's gate, "which he shouts to be opened
  when the player (in their monkey form) approaches". Neither Monkey Madness transcript (RS, OSRS, read in full), the 2009
  Kruk and Monkey Madness pages nor the LostCity tree (no Ape Atoll scripts) has the words, so there is no shout: a player in monkey form opens
  the gate (MonkeyMadnessListeners' BAMBOO_GATE), which is what the shout did.
- Awowogei's stuffed snake on the long rock: the cache names the rock's varbit 1857 the cooking snake's state, with
  three forms besides the bare rock, and the OSRS guide says only that "there will be an animation when you try to cook
  it". Which form is raw, cooked or burnt is read from their colours (RfdAwowogei.SNAKE_VARBIT) and is yet to be seen in play; how
  long each shows has no source (the cook's 4 ticks, then 3).

## area/trollheim: the generals out of melee reach

- Graardor's slam out of melee reach, at the in-reach 3 in 10 with the other turns idle: the owner's rule; the 2009
  wiki's General Graardor page says only that it "hits everyone in the room".
- The slam's rocks landing 1 + ceil(0.3 a tile) ticks after it: GWDGraardorSwingHandler's own number from 2009scape, no 2009
  source checked.
- Protect from missiles meeting the slam as it lands rather than as it goes out: the owner's call; no 2009 text found.
- K'ril's magic out of melee reach (4 in 10, melee turns idle): our call by analogy with Graardor; the 2009 K'ril page says
  nothing about reach.
- Zilyana left chasing (no attack out of reach): the 2009 page's hit-and-run, "she chases you from corner to corner".
- Graardor and K'ril walk in for their melee while out of reach, the slam or magic still going out on the way
  (not standing still to cast); a frozen general stands and still rolls it.

## minigame/dungeoneering: monster sounds and rates (MonsterSounds.kt, Monsters.kt)

- Daemonheim's own creatures and bosses make 2010's own sounds, carried frame by frame by their animations (cache tool,
  Synths634.kt), and nothing is played over such an animation (MonsterSounds.voiced). A surface kind's (rats, spiders,
  dragons, demons, skeletons) that carries none takes its surface npc configs' sounds. Where a creature of Daemonheim's
  own has a silent animation, it takes a chosen stand-in, the nearest surface creature's (hydra: big sea snake). The
  bosses whose animations name 2010's recorded voices, which this client cannot play, keep their stand-in too.
- A humanoid's or skeleton's arrow sounds as the surface's shortbow and longbow (2700), not its melee grunt; a spell
  only as its own cast. Cooking sizzles as the surface's (2577); consecrating the poltergeist's herbs sounds as burying
  bones (2738), piling them in a censer as cleaning a herb (5153): chosen stand-ins, no source for the room's own.
- Each kind's attack rate (Monsters.ATTACK_TICKS) is the RuneScape Wiki's Attack rate page as it stands today, and each
  boss the page calls random its own page's; no 2010 capture of either was read. The Unholy cursebearer's is
  Jagex's own (its npc parameter 14 of 2011-11): 5 ticks to level 115, 4 above.
- Branches take 3 ticks to catch (the surface's first try), and a range, censer or pillar 2: chosen.

## minigame/dungeoneering: the blood necklace and the Sagittarian gear

- Dungeon drops (DungeonDrops.kt) give out the longbow (Sagittare), the blood necklace (Edimmu) and the seeker's
  charm, and the shortbow (the skeletal trio); the body waits on Warped. Their drops by the 2011 wiki, for each theme: the Sagittarian longbow from the Sagittare (Furnished boss,
  2011-10 page, "random"), the shortbow from the skeletal trio (Occult boss, 2011-10), the body from the Hope devourer
  (Warped boss, floor 51 on, its only source, 2012-01; the coif, chaps, vambraces and boots pages name no monster in
  their captures) and the blood necklace from the Edimmu (level 90 Slayer monster, Furnished and rarely Abandoned
  floors, "uncommon" on 2011-10's page, "rare" on 2012-11's).
- The seeker's charm (2011-10 page): the seeker's only (a level 71 Slayer monster); it has no effect but its bonuses.
- The necklace's pulse: 2011's 40 a hit is 4 here, scaled by Hitpoints over 91 (the 2012 page's "maximum damage at 91
  Constitution"; how it scaled below is a guess, linear). "Directly adjacent" is read as the eight tiles around a
  monster's footprint. No graphic: no capture names its spot.

## quest/whileguthixsleeps: the temple's statues and huge door, the Balance Elemental

- The Ancient Guthix Temple has eight statues in the source, each at the end of a path and one of thirteen kinds for each
  player (agility, attack, balance, combat, defence, energy, fishing, hunter, magic, prayer, ranged, restoration,
  strength: locs 40827-40839, Check-bowl). A freed druid spirit drops a potion's herb and secondary, the statue of that
  potion takes them in its bowl and gives a dolmen; vine flowers refill the druid pouch (the 2009 While Guthix Sleeps
  page has the ingredients, the OSRS helper's StatueLocation the eight places, 24 regions east and 21 south of ours).
  Our map places no statue, so here a spirit leaves two dolmens (WgsChasm.spirit).
- The huge door south of the stone table (locs 41301-41303, varbit 5534, on planes 1 to 3) stays shut in the source until
  the eight dolmens are on the table, whose stone circle then turns it like a key. Here it always stands open, with no
  scene; the mysterious stone beyond answers only from that stage on.
- Movario and Darve beside the Stone of Jas (WgsFights.finders): the transcript has them "appear behind the player" at
  the stone; the two tiles west of it are chosen here.
- The Balance Elemental: level 454, 275 life points and hits of up to 30 are the 2009 page's. Its attack, defence, magic
  and ranged levels are worked back from those, which of 8281-8283 is ranged, melee and magic is assumed, and it has no
  attack animations of its own (no source names them).
- The fire shield of a tormented demon (TormentedDemonNPC.checkImpact) lets a quarter of a blow through. No source says
  how the quarter is rounded: here a blow that lands takes at least one life point, so the last three can be taken.

## quest/spiritsoftheelid: Garai of Nardah

- Garai (3033) wanders "on the south side of Nardah" (his 2009 page and the OSRS wiki's); neither gives a tile, so his
  spawn at 3434,2897, in the open south of the houses, is chosen here.

## boss/nex: a newcomer in the Ancient Prison

- Until Ashuelot's first talk is over, Nex's followers do not attack, and the player stays within 4 tiles of Ashuelot. The OSRS
  wiki gives the talk and what it completes, but not whether an attack can interrupt it; here one would close it.

## minigame/dungeoneering: how a waiting room's team fills (WaitingRooms.kt, DaemonheimBots.kt)

- The wiki says a waiting room teams up those in it and that one alone goes solo, not when. Here the empty places are people's
  alone for 8 ticks, bots then set out one every 1 to 3 ticks, two or more go down after 50 ticks and one alone after 100.
- A bot joins a team only if it holds them back from no floor or complexity and is at most 25 combat levels above each person:
  a floor's monsters are as strong as the party's best fighter.

## minigame/dungeoneering: how companions play a floor (DungeonExplorer.kt, DaemonheimBots.kt)

- No source says how a team spreads out, so these are ours: up to three rooms from the person, one of three or more (and a lone
  one) within one; two to a room with monsters, one to a key or a door; 15 to 35 ticks at the start and 4 to 14 between two jobs.
- They all come to the person under 60% of their hitpoints in a fight, at the boss's door or in its room. One under 40% with
  nothing to eat goes to the person and stays till 70%, at work on nothing but that room's keys and puzzle.
- Their trade levels are about their Dungeoneering level (90 at most, 12 either way). A floor asks its trades of the people's
  best level, not a companion's, so none of its doors or puzzles is put out of the people's reach.
- Their Slayer level is the person's own, and a floor's Slayer creatures come by the people's level alone: a companion helps with
  every one that comes, and brings none that only it could hurt.
- What a puzzle or a door asks for and nobody has (a knife, a vial, a fly fishing rod, feathers) they get from the Smuggler for
  nothing, as they carry no coins. A puzzle of several trades they do between them, handing things on to the one who can.
- They fish, cook and craft for no one but a puzzle: food and gear for the party are the people's to see to.
## stubs: the Sailors between Rellekka and Miscellania

- The OSRS wiki gives the route and its quest, no fare; here it is free. The words to one who is not a Fremennik are ours.

## minigame/fishingtrawler, minigame/shadesofmortton: the helper bots (platform/bots/minigames)

- No source gives a crew's size or kit; these are chosen here. Fishing Trawler: three helpers for one person, one fewer for
  each more, each with 25 swamp paste, 2 rope and a bailing bucket. They bail from 100 water (500 sinks the ship) and down
  tools when no person has mended or bailed for 150 ticks.
- The helpers are left out when the trawler's catch is split; people split it evenly among themselves.
- The Flamtaer temple: three builders and two guards for one person, one fewer for each more, each builder with six sets
  of materials and 50 Crafting or more, all of combat level 60 or more (a Loar shade is 40).

## area/kandarin: the pyre ship's levels (PyreSiteListener.kt)

- The OSRS wiki gives each log's level, of Crafting and of Firemaking both, and not what the site says to who lacks one: the
  words are ours. OSRS has no eucalyptus; its 68 is from the RuneScape wiki's table of Crafting levels.

## minigame/pestcontrol: how far torchers and defilers reach

- The OSRS and RuneScape wikis say both attack from a long distance and over walls, with no figure. 12 tiles (16 to start
  a fight) is 2009scape's (5740022).

## core/game/node/entity/combat: the sound of a blocked hit (ArmourBlockAudio.kt)

- Which sound goes with which shield and body is 2009scape's reading of Jagex's sound names (8fbd36f). Armour from later
  years that no name there matches makes a person's.

## minigame/theatreofblood: the Maiden of Sugadinti (Maiden.kt)

- The OSRS wiki gives how often she attacks and that blood is never thrown in the two attacks after a throw, not how often it
  is otherwise: half her other attacks here. Nor how long things take: her tornado lands 4 ticks after she casts (its second
  sounds come then in OSRS's animation), blood 3 ticks after, and her first attack is 10 ticks into the fight.
- Blood on the floor lies as long as OSRS's graphic for it (10 ticks). It drains half its damage in prayer: the wiki says it
  drains, not how much. A trail lasts 20 to 30 seconds by the wiki.
- Entry mode by the wiki has 2,000 hitpoints, a fifth of them for one player, hits of 18, trails of 2 to 5 and one Matomenos
  a side. Ours: a fifth more for each player, and half of normal's blood and of what each Matomenos adds.
- The gates the Matomenos come from are the room's own. The wiki has five places a side; the fifth, a second one before the
  last gate and two tiles further in, is ours.
- Ice and binding spells hold the Matomenos surely from a magic bonus of 140 (the OSRS wiki, and Jagex's own word there). Below
  it the wiki says only that the chance scales with the bonus: here as the magic roll does, and the spell's damage lands with it.
- Her tornado's drain takes Attack where a melee bonus is the player's best.

## minigame/theatreofblood: the other five rooms, the supplies and the vault

- The Bloat: the tile it starts on, how near its stomp reaches, how long falling flesh stuns (3 seconds here; the wiki says a few), and how far entry mode's flies see.
- The Nylocas: which style a split one takes is random, those of ranged and magic reach 7 tiles, a falling support's damage, a
  support's entry hitpoints (155, and 50 for each player missing), and entry mode's waves being normal's. Whom Vasilias
  attacks, and entry mode's most of 24 for a wrong hit thrown back. That those at a support go for the team once none stands.
- Sotetseg: a ball's flight by its distance, the vortex's pace and damage (10 to 20 in entry mode), and whom he throws at.
- Xarpus: entry mode's 2,080 hitpoints for five, its droppings and its splashes.
- Verzik: entry mode has 40% of any damage no source gives for it (webs, blast, lightning, blood, bursts). Any style hurts her
  Nylocas. Her purple one lands for 50 to 78, the blast is 50 to 80, a pillar falls for half its most to its most, one hides
  within 3 tiles of a pillar, and a tornado rises on any tile of the room. A weapon counts as poisoned by its name's (p) forms.
- The supply chests: the wiki gives 6 to 13 points by performance: here 13 for no fall, 6 for one. Super energy stands for the
  stamina potion. The second chest's tile, mirrored from the first's, is ours. Bandages restore prayer as a prayer potion does.
- The vault: OSRS's vials of blood, mahogany seeds and elite clue scrolls are left out, as this world hasn't got them, and so
  are its unique rewards. OSRS loses what is left in the chests at a logout; here it is kept.
- Ver Sinhaza: OSRS's ways there (Drakan's medallion, the boat to Slepe) aren't in this world. Burgh de Rott's boat, which OSRS sails to Meiyerditch's beach for a walk to the castle, lands in its courtyard after Darkness of Hallowvale; the way back to the boat is the castle's drain, which OSRS walls shut. Who may enter is not asked of a quest, as in OSRS. The cellar stairs are its quest's and stay shut.
