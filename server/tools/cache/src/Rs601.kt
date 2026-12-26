package academy.cache

import org.openrs2.cache.Cache
import java.nio.file.Files
import java.nio.file.Path

/**
 * Ports from RuneScape build 601 (OpenRS2 cache 263, 14 April 2010: Dungeoneering's launch), as rs601_cache.py exported
 * them under server/tools/cache/rs601, with [Rs575Porter] reading 601's opcodes: a shape of several models becomes one
 * merged model ([Rs601Models]). Daemonheim's template squares come from cache 283 (build 634, 9 December 2010), which
 * holds keys for all of them; their locs are 601's but for a few that 283 added (Frozen's members' puzzles and the start
 * rooms' Group gatestone portal), exported under rs601/634 and ported from there. The squares keep their own
 * coordinates, which no square of 530's holds (Rs575Porter.region checks).
 */
/**
 * Dungeoneering's ids. 601's npcs and objs keep their own ids, shifted: its Dungeoneering npcs run 9711-11257 and its objs
 * 15706-18638, so 601's npc n is ours n + 289 and obj o is ours o + 1400 (the server names them so). Frozen's locs go in
 * 64000-65534; the other themes' locs go in what is left of it and 62200-62999.
 */
val DUNGEONEERING_IDS = Rs575Ids(
    models = 90000..119999, locs = 64000..65534, npcs = 10000..11599, objs = 17100..20099, seqs = 12200..12599, spots = 2700..2899,
    framesets = 3600..3799, bases = 3500..3599, npcShift = 289, objShift = 1400, bass = 1750..1849,
)

/**
 * Npcs and objs only build 634 (cache 283) has, past 601's last (npc 11257, obj 18633), so the shifts above can't
 * place them: allocated here in order (the puzzles' first, then the other themes). Their models, locs, seqs and
 * spots take the porter's share of [DUNGEONEERING_IDS]. Objs 20300-20399 are the 120 master capes' and the
 * skills tab's.
 */
val DUNGEONEERING_634_IDS = Rs575Ids(npcs = 11600..11899, objs = 20100..20299)

/** Frozen's template squares (rs601_cache.py template()): its normal rooms (y 30-33), puzzle rooms (66, 67), start rooms (1, 78-79) and boss rooms (3, 78). */
val FROZEN_SQUARES = listOf(
    1 to 30, 2 to 30, 3 to 30, 4 to 30, 5 to 30, 6 to 30, 7 to 30, 8 to 30, 9 to 30, 1 to 31, 4 to 31, 7 to 31, 8 to 31, 9 to 31,
    1 to 32, 2 to 32, 3 to 32, 1 to 33, 2 to 33, 3 to 33,
    1 to 66, 2 to 66, 3 to 66, 4 to 66, 5 to 66, 7 to 66, 8 to 66, 9 to 66, 1 to 67, 2 to 67, 3 to 67, 4 to 67, 5 to 67, 7 to 67, 8 to 67, 9 to 67,
    1 to 78, 3 to 78, 1 to 79,
)

/**
 * The Frozen locs a floor places that its template squares lack, each Frozen's of its theme family (rs601_cache.py loc
 * exports them): the exit ladder; the guardian and boss doors; the 64 key doors and their locks; the skill doors Frozen
 * floors have, each followed by its opened state where it has one; ten tiers of ore, tree and herb (each with its
 * depleted state); the locked and opened chest; the fishing spot; the bosses' own: the behemoth's bovimastyx carcass and
 * Icy Bones's three stalagmites.
 */
val FROZEN_LOCS: List<Int> = listOf(49696, 50346, 50350) + (50353..50416) + (50208..50271) +
    listOf(50278, 50272, 50275, 50305, 50314, 50329, 50332, 50317, 50320, 50308, 50311, 50299, 50302) +
    (49806..49825) + (49745..49764) + (49866..49885) + listOf(49345, 49348, 49922) +
    listOf(49283) + (52285..52287)

/**
 * Frozen's npcs and those of every floor, at each of 601's level steps (rs601_cache.py npc exports them): the Rewards
 * trader, the tutor and Thok; Frozen's six bosses; its monsters (ice spiders, icefiends, ice warriors, ice elementals,
 * hydras, ice giants, frost dragons, ice and thrower trolls); the forgotten warriors, rangers and mages, giant rats and
 * mysterious shades; the mastyxes with their traps and corpses, the bovimastyx (Hunter's); the Smuggler; the frozen
 * adventurer, a player To'Kash has frozen. The behemoth's 17 (9948-9964) are those of cache 775 (16 March 2011), the same
 * but for their levels, lower since Jagex's update the day before took part of its health.
 */
val FROZEN_NPCS: List<Int> = (9711..9713) + (9912..10021) + (10024..10057) + (10157..10167) + (10212..10218) + (10225..10235) +
    (10246..10363) + (10386..10468) + (10480..10486) + (10507..10603) + (10610..10618) + (10762..10775) + (10782..10796) +
    (10831..10905) + (11076..11078) + (11080..11105) + listOf(11226, 11230, 11245, 11246) + listOf(10022)

/**
 * The objs a floor holds (601's 15707-18329, rs601_cache.py obj exports them): every unnoted one exported (each brings
 * its noted form); the bound "(b)" copies are [DG_OBJS]'s, and the reward shop's items are left for Rewards.
 */
fun frozenObjs(dir: Path): List<Int> = (15707..18329).filter { o ->
    val f = dir.resolve("obj/$o.dat")
    o !in BOUND_OBJS &&
    Pieces.exists(f) && Rs575Def.split("obj", Pieces.read(f), 601).none { it.first == 98 }
}

/**
 * How Daemonheim's dragons breathe and cast (content.minigame.dungeoneering.DungeonDragons). The frost, green, red and black
 * ones share a skeleton (601's BAS 1755, frameset 3141): 13152 breathes (127 ticks), 13155 rears and throws its head
 * forward (76). The iron one has its own (BAS 1756, frameset 3140), on which the others' seqs pull its body apart: 13158
 * bites (49), 13163 blocks, 13159 dies, 13164 breathes (127) and 13160 throws its head forward (76). The spots: 2465 is
 * the breath's flame, 530's dragonfire (its spot 1) face for face on a seq as long as the breath, and 2464 the ball of
 * fire beside it, on the same frameset (3171), that flies at one out of reach.
 */
val DRAGON_SEQS: List<Int> = listOf(13152, 13155, 13158, 13159, 13160, 13163, 13164)
val DRAGON_SPOTS: List<Int> = listOf(2464, 2465)
val DRAGON_IDS = DUNGEONEERING_IDS.copy(models = 163000..163019, seqs = 14040..14059, spots = 3420..3429, framesets = 4680..4689, bases = 4270..4279, bass = IntRange.EMPTY)

/**
 * The seqs a floor's monsters fight and die with, which no BAS names: attack, block and death of the forgotten warrior,
 * ranger and mage, giant rat, ice giant, ice spider, ice troll, ice warrior, thrower troll, frost dragon, hydra,
 * icefiend, ice elemental and mysterious shade (ids from a fan server's combat definitions; the giant rat's are 530's,
 * as 601 lacks the fan server's). Then every seq of the Frozen bosses' own skeletons that their BAS does not name: the
 * luminescent icefiend, Lakhrahnaz, the behemoth, To'Kash and Icy Bones (Astea Frostweb wears a player's). Which is
 * whose attack, block and death was told by eye in the 3D viewer (npc_configs.json holds the choice).
 */
val FROZEN_SEQS: List<Int> = listOf(401, 424, 836, 426, 711, 4933, 4934, 4935, 4672, 4671, 4673, 5327, 5328, 5329,
    13786, 13787, 13785, 391, 389, 843, 13790, 13789, 13151, 13154, 13153, 7935, 7936, 7937, 8080, 8079, 8078,
    11639, 11640, 11642, 13398, 13406, 13407) +
    listOf(13335, 13336, 13337, 13338, 13352) + listOf(13298, 13299) + (13769..13775) + listOf(13779) +
    listOf(13712, 13713) + (13715..13721) + listOf(12983, 13278, 13283) + (13597..13606) + listOf(13611, 13762) +
    listOf(10813) + (10815..10819) + listOf(13788) + (13791..13796)

/**
 * Their projectiles: the forgotten ranger's arrow and its draw, the thrower troll's rock, the hydra's spit. Then the
 * bosses' (ids from a fan server's boss scripts, each spot's seq beside its boss's in 601): the icefiend's ice block,
 * falling icicle, magic and ranged shots and hit; To'Kash's DEEP FREEZE, the ice on a player, his bolt, the shattering
 * on the player and on him; Lakhrahnaz's ranged cast, shot and hit (the shot ours: 2575, between the two, where the fan
 * server fires Icy Bones's), his magic shot and hit; Icy Bones's cast, shot, spikes and freeze; the behemoth's ranged and
 * magic shots and hits.
 */
val FROZEN_SPOTS: List<Int> = listOf(2466, 2467, 1889, 1488) + listOf(2524, 2525, 2529, 2530, 2531) +
    listOf(2544, 2545, 2546, 2548, 2549) + (2574..2578) + (2594..2597) + (2610..2613)

/**
 * The puzzles' locs and seqs no template square holds (after the squares, so earlier ids stay put): the lever room's
 * pulled switch, the flip-tile room's black and white tiles, the icy pressure pad room's four pads up and down and its
 * barrels, chair and crate; the lever room's gas and a forced flip tile's (a player's), the tiles' own flips.
 */
val PUZZLE_LOCS: List<Int> = listOf(49384, 49638, 49642) + (49320..49330)
val PUZZLE_SEQS: List<Int> = listOf(13694, 13695, 13781, 13782)

/**
 * The puzzles' share of [DUNGEONEERING_IDS] from here on (puzzles, resources and the rest each have their own ranges,
 * so ids never meet).
 */
val PUZZLE_IDS = DUNGEONEERING_IDS.copy(models = 92200..95999, locs = 64865..64999, seqs = 12397..12429, spots = 2725..2744,
    framesets = 3657..3679, bases = 3542..3554, bass = 1775..1784)

/** The puzzles' ports from build 634: [PUZZLE_IDS] with [DUNGEONEERING_634_IDS]'s npcs and objs, allocated, not shifted. */
val PUZZLE_634_IDS = PUZZLE_IDS.copy(npcs = DUNGEONEERING_634_IDS.npcs, objs = DUNGEONEERING_634_IDS.objs, npcShift = null, objShift = null)

/**
 * The other Frozen puzzles' locs, seqs and spots no template square holds: the toxin maze's five obstacles, stepping
 * through a barrier and its shimmer; the crystal puzzle's lit crystal, unpowered and powered lodestone of each colour
 * (blue, red, green, yellow), the large crystal flashing and lit, powering a lodestone; the sliding statues (npcs: the
 * fixed ranger, warrior, ranger and warrior, then the movable ones), pushing one; the suspicious grooves sprung (each
 * groove's twin, one id on, with the spikes up); the Fremennik camp's scout and its crates full (of fish, battleaxes
 * and bows); the fishing ferret's pressure plate and ferret, throwing a vile fish (the throw, the fish flying and
 * landing) and the ferret falling down a hole.
 */
val PUZZLE_LOCS2: List<Int> = (49370..49374).toList() +
    listOf(49468, 49471, 49474, 49477, 49480, 49483, 49486, 49489, 49492, 49495, 49498, 49501, 49510, 49513) +
    (49391..49413 step 2) + listOf(49525, 49531, 49537, 49555)
val PUZZLE_NPCS2: List<Int> = (10942..10945) + (10954..10957) + listOf(11001, 11007)
val PUZZLE_SEQS2: List<Int> = listOf(9516, 833, 3065, 13325, 13797)
val PUZZLE_SPOTS2: List<Int> = listOf(2609, 2521, 2522, 2523)

/** The resources' and in-dungeon skills' ports, in their own sub-ranges of [DUNGEONEERING_IDS] (npcs and objs keep its shifts). */
val RESOURCE_IDS = DUNGEONEERING_IDS.copy(models = 96000..99999, locs = 65000..65119, seqs = 12430..12469, spots = 2745..2764,
    framesets = 3680..3699, bases = 3555..3564, bass = 1785..1804)

/**
 * What a floor's resources and skills place that no template square holds: the ten fishing spots (a spot of each fish,
 * on a room's water); a fire of each branch tier; Frozen's cooking range with each tier's branches in it and lit; its
 * farming patch growing each of the twelve crops (three stages, the last fully grown). Then the tool seqs, a pickaxe's
 * and a hatchet's of each tier (each holding its tool), and the Runecrafting altar's imbuing of runes and of a staff, with
 * its spot. Then the rest of the mastyxes' own skeleton (frameset 3139; their BAS names only the stand and walk): 13255
 * the lunge and 13259 the flinch (out and back to where it stood), 13262 the death (from standing to its side on the
 * floor), and the trap's four: 13260 walks in, 13261 falls there, 13264 goes in and backs out, 13349 lies still. Told
 * apart by where each leaves the model's middle and top (npc_configs.json holds the three it fights with: a
 * mastyx swung with a man's punch).
 */
val RESOURCE_LOCS: List<Int> = (49923..49932) + (49940..49949) + (49972..49991) + (50078..50113)
val RESOURCE_SEQS: List<Int> = (13074..13084) + (13118..13128) + listOf(13659, 13662) + listOf(13255, 13259, 13260, 13261, 13262, 13264, 13349)
val RESOURCE_SPOTS: List<Int> = listOf(2571)
/** Astea Frostweb's spikes of ice, with their two sounds (9054 as they rise, 9056 as they break); her other spots are 530's. */
val ASTEA_SPOTS: List<Int> = listOf(2146)
/** The luminescent icefiend's heap of ice as it dies (with its sound, 8997, as it falls in) and its spell's coil on whom it hits. */
val ICEFIEND_SPOTS: List<Int> = listOf(2527, 2528)
val ICEFIEND_IDS = DUNGEONEERING_IDS.copy(models = 163040..163059, seqs = 14080..14099, spots = 3440..3449, framesets = 4700..4709, bases = 4290..4299, bass = IntRange.EMPTY)
/**
 * Icy Bones's cast of stalagmites, his ranged shot, his freeze and its victim's pose, his club, and the circle of ice he
 * draws with it; what [FROZEN_SEQS] and [FROZEN_SPOTS] name of him were a fan server's and in part another troll's.
 */
val ICY_BONES_SEQS: List<Int> = listOf(13624, 13628, 13631, 13633, 13636)
val ICY_BONES_SPOTS: List<Int> = listOf(2598)
val ICY_BONES_IDS = DUNGEONEERING_IDS.copy(models = 163020..163039, seqs = 14060..14079, spots = 3430..3439, framesets = 4690..4699, bases = 4280..4289, bass = IntRange.EMPTY)
/** The behemoth's second carcass, a party's: another look than the first ([FROZEN_LOCS]'s 49283). */
val BEHEMOTH_LOCS: List<Int> = listOf(49284)
val BEHEMOTH_IDS = DUNGEONEERING_IDS.copy(models = 163100..163119, locs = 65200..65209, seqs = 14140..14159, spots = 3470..3479, framesets = 4730..4739, bases = 4320..4329, bass = IntRange.EMPTY)
/** The burst of To'Kash's ice where it lands, with its three sounds; his own seqs and other spots are in [FROZEN_SEQS] and [FROZEN_SPOTS]. */
val TOKASH_SPOTS: List<Int> = listOf(2547)
val TOKASH_IDS = DUNGEONEERING_IDS.copy(models = 163080..163099, seqs = 14120..14139, spots = 3460..3469, framesets = 4720..4729, bases = 4310..4319, bass = IntRange.EMPTY)
/** The bulwark beast's bolt of lightning in flight, which its other spots' list ([ABANDONED_SPOTS]) lacked. */
val BULWARK_SPOTS: List<Int> = listOf(2398)
val BULWARK_IDS = DUNGEONEERING_IDS.copy(models = 163160..163179, seqs = 14200..14219, spots = 3500..3509, framesets = 4760..4769, bases = 4350..4359, bass = IntRange.EMPTY)
/** The hobgoblin geomancer's earth blast, 2010's new look of it: on him as he casts, in flight, where it lands. Only 634 has them. */
val GEOMANCER_SPOTS_634: List<Int> = listOf(2715, 2720, 2725)
val GEOMANCER_IDS = DUNGEONEERING_IDS.copy(models = 163140..163159, seqs = 14180..14199, spots = 3490..3499, framesets = 4750..4759, bases = 4340..4349, bass = IntRange.EMPTY)
/** Bal'lak the Pummeller's pool of fumes, that bubbles every other tick (its silent twin 2588 is in [ABANDONED_SPOTS]), and the ball of fire in his hand as he casts. */
val BALLAK_SPOTS: List<Int> = listOf(2587, 2589)
val BALLAK_IDS = DUNGEONEERING_IDS.copy(models = 163220..163239, seqs = 14260..14279, spots = 3530..3539, framesets = 4790..4799, bases = 4380..4389, bass = IntRange.EMPTY)
/** Sagittare's own death: he drops to his knees with his bow and falls on his face; his other seqs and spots are Furnished's. */
val SAGITTARE_SEQS: List<Int> = listOf(13353)
val SAGITTARE_IDS = DUNGEONEERING_IDS.copy(models = 163320..163339, seqs = 14360..14379, spots = 3580..3589, framesets = 4840..4849, bases = 4430..4439, bass = IntRange.EMPTY)
/**
 * Night-gazer Khighorahk's rise from the floor into his second form (13764) and that form's quick squirt (13496), which
 * [FURNISHED_SEQS] lacked; the goo that flies off him as he spins (2384), the glint in his eye before his flash, at the top
 * eye for his first form's (2387, with 13434) and at the front one for his second's (2388, with 13433), and the stars about
 * whom it stuns (2389). And from 634, whose files the client can read where 601's cannot, a player lighting one of his pillars.
 */
val NIGHT_GAZER_SEQS: List<Int> = listOf(13496, 13764)
val NIGHT_GAZER_SEQS_634: List<Int> = listOf(13354, 13355)
val NIGHT_GAZER_SPOTS: List<Int> = listOf(2384, 2387, 2388, 2389)
val NIGHT_GAZER_IDS = DUNGEONEERING_IDS.copy(models = 163340..163359, seqs = 14380..14399, spots = 3590..3599, framesets = 4850..4859, bases = 4440..4449, bass = IntRange.EMPTY)
/**
 * The skeletal trio's: the warrior's swing and block with his two-handed sword, the archer's shot and block, the sorcerer's
 * block (its cast, 14209, and its spots are the necrolord's). Daemonheim's own seqs, on 601's as on 634's players.
 */
val TRIO_SEQS: List<Int> = listOf(13052, 13051, 13037, 11974, 12806)
/**
 * The forgotten warriors' swings by weapon, of the trio's frameset (3218): a sword's cut (13048) and lunge (13049) and a
 * maul's blow (13055), each with its own sounds; a two-handed sword's is the trio's 13052 (content's ForgottenWeapon).
 */
val WARRIOR_SEQS: List<Int> = listOf(13048, 13049, 13055)
/** The archer's arrow, the sagittarian: on the string (601 puts 366 on it, which is here) and in flight. */
val TRIO_SPOTS: List<Int> = listOf(2486, 2487)
val TRIO_IDS = DUNGEONEERING_IDS.copy(models = 163360..163379, seqs = 14400..14419, spots = 3600..3609, framesets = 4860..4869, bases = 4450..4459, bass = IntRange.EMPTY)
/**
 * The Gravecreeper's burning ground (133, as Jagex redrew it on 12 October 2011: model 65505, seven pools round a square), the
 * stones he digs up (175), the rings of his burn (301) and the splash of a bursting tomb (2750); OCCULT_SPOTS_634 has the rest.
 */
val GRAVECREEPER_SPOTS_634: List<Int> = listOf(133, 175, 301, 2750)
val GRAVECREEPER_IDS = DUNGEONEERING_IDS.copy(models = 163400..163419, seqs = 14440..14459, spots = 3620..3629, framesets = 4880..4889, bases = 4470..4479, bass = IntRange.EMPTY)
/** The runebound behemoth's: the orbs of his special as they burst (the rest of it is [OCCULT_SPOTS_634]'s). 634's, whose files hold frames 601's lack. */
val RUNEBOUND_SPOTS_634: List<Int> = listOf(2773)
val RUNEBOUND_IDS = DUNGEONEERING_IDS.copy(models = 163380..163399, seqs = 14420..14439, spots = 3610..3619, framesets = 4870..4879, bases = 4460..4469, bass = IntRange.EMPTY)
/**
 * Flesh-Spoiler Haasghenahk's: his eyeball blow (13320, which in 601 is still another creature's animation, so 634's) and the burst he goes
 * out in (2766), and the orb of his flesh-spoiling (2774; its burst, 2775, is ported with the others'). 634's; the rest of his is in [OCCULT_SEQS_634] and [OCCULT_SPOTS_634].
 */
val FLESH_SPOILER_SEQS_634: List<Int> = listOf(13320)
val FLESH_SPOILER_SPOTS_634: List<Int> = listOf(2766, 2774)
val FLESH_SPOILER_IDS = DUNGEONEERING_IDS.copy(models = 163440..163459, seqs = 14480..14499, spots = 3640..3649, framesets = 4900..4909, bases = 4490..4499, bass = IntRange.EMPTY)
/**
 * Blink's cloud of magic, his Kapow and his steam: 634's 2854, 2855 and 2869, which are particles alone, so nothing in our client. Made of the burst of dust
 * upstream drew for the Kalphite King (54707 with 11461), in the colours of their particles: white with blue specks (0033ff to 00ccff), and cyan to grey (33ffff to 999999).
 */
val BLINK_SPOTS = listOf(
    NewSpot(3660, 54707, 11461, scaleX = 45, scaleY = 50, ambient = 30, contrast = 255, recolour = mapOf(8485 to 34798, 8381 to 34767, 7468 to 41919)),
    NewSpot(3661, 54707, 11461, scaleX = 70, scaleY = 90, ambient = 30, contrast = 255, recolour = mapOf(8485 to 34798, 8381 to 34767, 7468 to 41919)),
    NewSpot(3662, 54707, 11461, scaleX = 60, scaleY = 45, ambient = 30, contrast = 255, recolour = mapOf(8485 to 33740, 8381 to 33111, 7468 to 33101)),
)
/**
 * Dreadnaut's scream (634's 2863, a cone of grey breath before his mouth, and 2864, the same about the head of whoever it reaches), which
 * [WARPED_SPOTS_634] lacked: Jagex's files have the two among his own, before his red beam's two, which are made alike.
 */
val DREADNAUT_SPOTS_634: List<Int> = listOf(2863, 2864)
val DREADNAUT_IDS = DUNGEONEERING_IDS.copy(models = 163520..163539, seqs = 14560..14579, spots = 3680..3689, framesets = 4940..4949, bases = 4530..4539, bass = IntRange.EMPTY)
/** Warped Gulega's: what flies up about it as its arms strike the floor (2877). 634's; the rest of its is in [WARPED_SEQS_634] and [WARPED_SPOTS_634]. */
val GULEGA_SPOTS_634: List<Int> = listOf(2877)
val GULEGA_IDS = DUNGEONEERING_IDS.copy(models = 163500..163519, seqs = 14540..14559, spots = 3670..3679, framesets = 4930..4939, bases = 4520..4529, bass = IntRange.EMPTY)
/**
 * World-gorger Shukarhazh's: the white ball of his magic (2847), which [WARPED_SPOTS_634] lacked between its start (2846) and its
 * end (2848). 634's; the rest of his is in [WARPED_SEQS_634] and [WARPED_SPOTS_634].
 */
val WORLD_GORGER_SPOTS_634: List<Int> = listOf(2847)
val WORLD_GORGER_IDS = DUNGEONEERING_IDS.copy(models = 163560..163579, seqs = 14600..14619, spots = 3700..3709, framesets = 4960..4969, bases = 4550..4559, bass = IntRange.EMPTY)
/**
 * His eyes in the walls, open and shut. 634 lets them not turn at all (opcode 103, 0), which 530's client takes for facing south: an
 * eye in another wall than the west one showed its brick back. Without it they keep the way the server faces them.
 */
val WALL_EYES_634: Set<Int> = ((12436..12477) + (12523..12537) + (12568..12586) + (12602..12646) + (12662..12676) + (12692..12736)).toSet()
/**
 * Kal'Ger's: his block with the bow (14539), and what his warped sphere does to whoever touches it, their going (13493 with 2437) and
 * their coming (13494 with 2435). 634's; the rest of his is in [WARPED_SEQS_634] and [WARPED_SPOTS_634].
 */
val KALGER_SEQS_634: List<Int> = listOf(13493, 13494, 14539)
val KALGER_SPOTS_634: List<Int> = listOf(2435, 2437)
val KALGER_IDS = DUNGEONEERING_IDS.copy(models = 163580..163599, seqs = 14620..14639, spots = 3710..3719, framesets = 4970..4979, bases = 4560..4569, bass = IntRange.EMPTY)
/**
 * The orb his staff throws and its burst: 634's 2875 and 2873, which are particles alone, so nothing in our client. Made of upstream's orb and dust for the
 * Kalphite King (54552 with 6271, 54707 with 11461), in the blue of Jagex's own picture of him (2010-10-30).
 */
val KALGER_SPOTS = listOf(
    NewSpot(3718, 54552, 6271, scaleX = 160, scaleY = 160, ambient = 60, recolour = mapOf(52162 to 36816, 52159 to 36806, 52156 to 36796)),
    NewSpot(3719, 54707, 11461, scaleX = 60, scaleY = 70, ambient = 30, contrast = 255, recolour = mapOf(8485 to 36826, 8381 to 36811, 7468 to 36796)),
)
/**
 * The skill doors' own seqs (SkillDoor.kt), a door's on opening and on a failed try and its player's: Agility's chain, Crafting's
 * pulley, Magic's barrier, the runed door, the dark spirit, the rocks, the debris, Strength's bar (the player's in two hands'
 * looks), the vines, the padlock, the liquid lock, the barricade, the key's hammering and the ramokee's punch and fall; a pickaxe's at the
 * rocks (13085 on) and a hatchet's at the barricade (13129 on), opening and failing, one a tier. Their idle ones came with the locs.
 */
val SKILL_DOOR_SEQS: List<Int> = listOf(13556, 13557, 13543, 13544, 13545, 13588, 13547, 13548, 13550, 13551, 13553, 13554, 13559, 13562, 13563, 13564, 13565,
    13566, 13568, 13569, 13572, 13573, 13574, 13578, 13581, 13582, 13755, 13756, 13759, 13207, 13208) + (13085..13106) + (13129..13150)
/** The chain's handle in the player's hand, held and let go (2411, 2412), and the rocks that fall on a failed miner (2420). */
val SKILL_DOOR_SPOTS: List<Int> = listOf(2411, 2412, 2420)
/** The doorframe's and the padlock's players, mending and failing: 634's, 601 has none. */
val SKILL_DOOR_SEQS_634: List<Int> = listOf(14566, 14567, 14568, 14569)
val SKILL_DOOR_IDS = DUNGEONEERING_IDS.copy(models = 163600..163619, seqs = 14640..14739, spots = 3720..3729, framesets = 4980..4989, bases = 4570..4579, bass = IntRange.EMPTY)
/** The Utuku trap, which [FROZEN_NPCS] missed among the mastyx traps. */
val RESOURCE_NPCS: List<Int> = listOf(11079)

fun rs601(dir: Path): List<Rs575Port> = FROZEN_LOCS.map { Rs575Loc(it, DUNGEONEERING_IDS, note = "Frozen") } +
    FROZEN_NPCS.map { Rs575Npc(it, DUNGEONEERING_IDS) } + frozenObjs(dir).map { Rs575Obj(it, DUNGEONEERING_IDS) } +
    FROZEN_SEQS.map { Rs575Seq(it, DUNGEONEERING_IDS) } + FROZEN_SPOTS.map { Rs575Spot(it, DUNGEONEERING_IDS) } +
    FROZEN_SQUARES.map { (x, y) -> Rs575Region((x shl 8) or y, DUNGEONEERING_IDS, note = "Daemonheim template square ${x}_$y") } +
    PUZZLE_LOCS.map { Rs575Loc(it, DUNGEONEERING_IDS, note = "Frozen puzzle") } + PUZZLE_SEQS.map { Rs575Seq(it, DUNGEONEERING_IDS) } +
    RESOURCE_LOCS.map { Rs575Loc(it, RESOURCE_IDS, note = "Frozen resource") } + RESOURCE_SEQS.map { Rs575Seq(it, RESOURCE_IDS) } +
    RESOURCE_SPOTS.map { Rs575Spot(it, RESOURCE_IDS) } + RESOURCE_NPCS.map { Rs575Npc(it, RESOURCE_IDS) } +
    DG_OBJS.map { Rs575Obj(it, DG_IDS, note = "bound copy or cape") } + DG_GUIDE_OBJS.map { Rs575Obj(it, DG_IDS, note = "Dungeoneering skill guide icon") } +
    DG_REWARD_OBJS.map { Rs575Obj(it, DG_IDS, note = "Dungeoneering reward") } + SKILL_DOOR_SEQS.map { Rs575Seq(it, SKILL_DOOR_IDS, note = "Skill doors") } + SKILL_DOOR_SPOTS.map { Rs575Spot(it, SKILL_DOOR_IDS, note = "Skill doors") } +
    PUZZLE_LOCS2.map { Rs575Loc(it, PUZZLE_IDS, note = "Frozen puzzle") } + PUZZLE_SEQS2.map { Rs575Seq(it, PUZZLE_IDS) } +
    PUZZLE_SPOTS2.map { Rs575Spot(it, PUZZLE_IDS) } + PUZZLE_NPCS2.map { Rs575Npc(it, PUZZLE_IDS) } + puzzles3() + lateSquares() +
    abandoned(dir) + furnished(dir) + occult(dir) + warped(dir) +
    KINSHIP_TELEPORT_SEQS.map { Rs575Seq(it, DG_IDS) } + KINSHIP_TELEPORT_SPOTS.map { Rs575Spot(it, DG_IDS) } +
    DRAGON_SEQS.map { Rs575Seq(it, DRAGON_IDS, note = "Daemonheim dragon") } + DRAGON_SPOTS.map { Rs575Spot(it, DRAGON_IDS, note = "Daemonheim dragonfire") } +
    CAPE_SEQS.map { Rs575Seq(it, CAPE_IDS) } + CAPE_SPOTS.map { Rs575Spot(it, CAPE_IDS) } + CAPE_NPCS.map { Rs575Npc(it, CAPE_IDS, note = "Dungeoneering cape emote form") } +
    ASTEA_SPOTS.map { Rs575Spot(it, DG_IDS, note = "Astea Frostweb's spikes") } +
    ICEFIEND_SPOTS.map { Rs575Spot(it, ICEFIEND_IDS, note = "Luminescent icefiend") } +
    ICY_BONES_SEQS.map { Rs575Seq(it, ICY_BONES_IDS, note = "Icy Bones") } + ICY_BONES_SPOTS.map { Rs575Spot(it, ICY_BONES_IDS, note = "Icy Bones") } +
    BEHEMOTH_LOCS.map { Rs575Loc(it, BEHEMOTH_IDS, note = "Gluttonous behemoth's second carcass") } +
    TOKASH_SPOTS.map { Rs575Spot(it, TOKASH_IDS, note = "To'Kash the Bloodchiller") } +
    BULWARK_SPOTS.map { Rs575Spot(it, BULWARK_IDS, note = "Bulwark beast's lightning") } +
    BALLAK_SPOTS.map { Rs575Spot(it, BALLAK_IDS, note = "Bal'lak the Pummeller") } +
    SAGITTARE_SEQS.map { Rs575Seq(it, SAGITTARE_IDS, note = "Sagittare") } +
    NIGHT_GAZER_SEQS.map { Rs575Seq(it, NIGHT_GAZER_IDS, note = "Night-gazer Khighorahk") } + NIGHT_GAZER_SPOTS.map { Rs575Spot(it, NIGHT_GAZER_IDS, note = "Night-gazer Khighorahk") } +
    TRIO_SEQS.map { Rs575Seq(it, TRIO_IDS, note = "Skeletal trio") } + TRIO_SPOTS.map { Rs575Spot(it, TRIO_IDS, note = "Skeletal trio") } +
    WARRIOR_SEQS.map { Rs575Seq(it, TRIO_IDS, note = "Forgotten warriors' swings") }

/**
 * The Dungeoneering capes' Skillcape emote (content.skill.skillcapes.CapeEmote; ids from a fan server's emote table, read
 * for ids only): the 99 cape's opening (601's 13190, with spot 2442) and the three forms its wearer takes (601's npcs
 * 11227-11229, "Dungeoneering skillcape (melee)", "(mage)" and "(ranger)"), each with its own seq (13192-13194); the
 * master cape's three forms' seqs and spots are 634's ([MASTER_CAPE_SEQS], [MASTER_CAPE_SPOTS]).
 */
val CAPE_SEQS = listOf(13190, 13192, 13193, 13194)
val CAPE_SPOTS = listOf(2442)
val CAPE_NPCS = (11227..11229).toList()
val MASTER_CAPE_SEQS = listOf(14608, 14609, 14610)
val MASTER_CAPE_SPOTS = (2777..2782).toList()
val CAPE_IDS = DUNGEONEERING_IDS.copy(models = 162200..162999, seqs = 14000..14039, spots = 3400..3419, framesets = 4660..4679, bases = 4260..4269, bass = 2380..2389)

/**
 * The ring of kinship's Teleport to Daemonheim (601's, content.minigame.dungeoneering.KinshipListeners): the player's cast
 * (13652) and arrival (13654), and the spots that play with them (2602 and 2603, on 601's 13653 and 13655).
 */
val KINSHIP_TELEPORT_SEQS = listOf(13652, 13654)
val KINSHIP_TELEPORT_SPOTS = listOf(2602, 2603)

/**
 * Locs the template squares (634's maps) place that 601 has under the same id as something else (601's door
 * 35243 is 634's shelves of vials, its nameless 39912-40160 are 634's grapple bridge, winch, mining rock, bridge,
 * pressure plate and statues, its contortion bars 49665 are 634's suspicious grooves; the flower roots' plants
 * and leaves; Warped's, [WARPED_LOCS_634]; 601's Keldagrim fermenting vat 7528 is 634's Occult group gatestone
 * portal, which the Occult start rooms showed as the vat): ported from 634.
 */
val LOCS_634: Set<Int> get() = setOf(7528, 35243, 39912, 39916, 39917, 39977, 39990, 40024, 40106, 40155, 40160, 49665) + THEMED_LOCS_634 + FLOWER_ROOTS_LOCS + WARPED_LOCS_634

/**
 * Abandoned's, Furnished's and Occult's twins of those (601 has doors, a desk, a shelf and contortion bars there, or
 * nothing): the vials' shelves, grapple bridges, winches, mining rocks, bridges, pressure plates, statues and grooves, the
 * unhappy ghost's coffin (Furnished), and what stands about the rooms.
 */
val THEMED_LOCS_634: Set<Int> = setOf(35241, 35242, 35245, 39920, 39925, 39928, 39929, 39931, 39946, 39947, 39980, 39988, 39991, 40002, 40003,
    40048, 40073, 40107, 40145, 40157, 40158, 40161, 40162, 40170, 40181, 49666, 49667) + (52213..52218)

/**
 * What is ported from build 634 (cache 283, exported under rs601/634 by `rs601_cache.py 634 ...`): what only 634 has.
 * The sliding tiles' eight Frozen sliding blocks; the coloured recess's block, plain and in each colour (blue, green,
 * yellow, violet), and its four vials with their notes.
 */
fun rs634(dir: Path): List<Rs575Port> = ((12125..12132) + (13024..13028)).map { Rs575Npc(it, PUZZLE_634_IDS) } +
    (19869..19876).map { Rs575Obj(it, PUZZLE_634_IDS) } + puzzles3634() + lateSquares634() +
    listOf(13089, 13090).map { Rs575Npc(it, SNEAK_IDS, note = "Sneakerpeeper pet") } + abandoned634(dir) + furnished634(dir) +
    occult634(dir) + warped634(dir) + GEOMANCER_SPOTS_634.map { Rs575Spot(it, GEOMANCER_IDS, note = "Hobgoblin Geomancer's earth blast") } + FAMILIARS_634 + C12_COURT_SCENE_634 +
    MASTER_CAPE_SEQS.map { Rs575Seq(it, CAPE_IDS) } + MASTER_CAPE_SPOTS.map { Rs575Spot(it, CAPE_IDS) } +
    NIGHT_GAZER_SEQS_634.map { Rs575Seq(it, NIGHT_GAZER_IDS, note = "Lighting Night-gazer's pillars") } +
    GRAVECREEPER_SPOTS_634.map { Rs575Spot(it, GRAVECREEPER_IDS, note = "Gravecreeper") } +
    RUNEBOUND_SPOTS_634.map { Rs575Spot(it, RUNEBOUND_IDS, note = "Runebound behemoth") } +
    FLESH_SPOILER_SEQS_634.map { Rs575Seq(it, FLESH_SPOILER_IDS, note = "Flesh-Spoiler Haasghenahk") } + FLESH_SPOILER_SPOTS_634.map { Rs575Spot(it, FLESH_SPOILER_IDS, note = "Flesh-Spoiler Haasghenahk") } +
    DREADNAUT_SPOTS_634.map { Rs575Spot(it, DREADNAUT_IDS, note = "Dreadnaut's scream") } +
    GULEGA_SPOTS_634.map { Rs575Spot(it, GULEGA_IDS, note = "Warped Gulega") } +
    KALGER_SEQS_634.map { Rs575Seq(it, KALGER_IDS, note = "Kal'Ger the Warmonger") } + KALGER_SPOTS_634.map { Rs575Spot(it, KALGER_IDS, note = "Kal'Ger the Warmonger") } +
    WORLD_GORGER_SPOTS_634.map { Rs575Spot(it, WORLD_GORGER_IDS, note = "World-gorger Shukarhazh's magic") } +
    SKILL_DOOR_SEQS_634.map { Rs575Seq(it, SKILL_DOOR_IDS, note = "Skill doors") }

/**
 * The Daemonheim familiars (content.minigame.dungeoneering.DgFamiliars): 634's npcs 11106-11225, 601's ids too, six
 * families of ten tiers, each still and fighting. Ported from 634 beside the ramokees, whose BAS and seqs they share; they
 * keep 601's shift (ours is 289 more). Their own (the familiars' share): models 160500-160999 (the surges take
 * 160000 on, in the 575 run), seqs 13610-13631, framesets 4450-4459, bases 4050-4059, BAS from Dungeoneering's. The
 * surges' seqs, framesets and bases run past their fixed ids (13588-13599 pulled in), so the familiars' seqs start
 * above them; overlapping, a familiar's 13588 overwrote a surge's (PortIdPinsTest).
 */
val FAMILIAR_634_IDS = DUNGEONEERING_IDS.copy(models = 160500..160999, seqs = 13610..13631, framesets = 4450..4459, bases = 4050..4059,
    npcShift = null, objShift = null)
val FAMILIARS_634: List<Rs575Port> get() = (11106..11225).map { Rs575Npc(it, FAMILIAR_634_IDS, id = it + 289, note = "Daemonheim familiar") }

/**
 * The Sneakerpeeper pet's spawn and adult (634's 13089 and 13090, content.skill.summoning.Pets): ids past every other
 * list's. Its seqs stay off the Polypore Dungeon's 12700-12711: there, the polypore staff cast the pet's anim
 * (PortIdPinsTest).
 */
val SNEAK_IDS = Rs575Ids(models = 121500..121509, npcs = 11900..11901, seqs = 12800..12819, framesets = 3850..3859, bases = 3620..3624, bass = 1870..1871)

/**
 * Applies [rs601]; what is already there with the same bytes is left alone. The server names a ported loc by its 601 id
 * (634's for one 601 lacks): server/data/dungeoneering/locs.txt maps each to ours.
 */
fun editRs601(root: Path, dryRun: Boolean) {
    val dir = root.toAbsolutePath().parent.parent.parent.resolve("server/tools/cache/rs601")
    openCache(root).use { cache ->
        val porter = Rs575Porter(cache, dir, root, dryRun, build = 601, ports = rs601(dir))
        // 634's frames come to 530's units in Rs575Porter.frameset (Rs699Def.frame634), as the plain 634 port's
        val fallback = Rs575Porter(cache, dir.resolve("634"), root, dryRun, build = 634, ports = rs634(dir),
            taken = porter.taken, writes = porter.writes, mapWrites = porter.mapWrites, notes = porter.notes)
        porter.fallback = fallback
        porter.prefer = LOCS_634
        // each seq and spot keeps the id an earlier build gave it: the npc configs name ours
        val pins = IdPins(dir.parent.resolve("ids/dungeoneering.txt"))
        porter.pins = pins; fallback.pins = pins
        porter.sounds = synthIds(cache); fallback.sounds = porter.sounds
        // 601's own textures (Rs601Textures), those 634's models use alike, and 634's own (Occult's and Warped's), which
        // the Occult squares' floors use too
        val own634 = Rs601Textures.ids(dir.resolve("634"))
        porter.keptTextures = Rs601Textures.ids(dir) + own634
        fallback.keptTextures = Rs601Textures.ids(dir).filter { fallback.textures575.same(it, porter.textures575) && fallback.textures575.colour(it) == porter.textures575.colour(it) }.toSet() + own634
        porter.copiedTextures = Rs601Textures.SHINY; fallback.copiedTextures = Rs601Textures.SHINY
        Rs601Textures.port(porter, porter to dir, fallback to dir.resolve("634"))
        porter.port()
        fallback.port()
        porter.write()
        portDgInterfaces(cache, dir, dryRun)
        val data = root.toAbsolutePath().parent.resolve("dungeoneering")
        idMap(data.resolve("locs.txt"), "locs", (porter.locs + fallback.locs).toSortedMap(), dryRun)
        // 634's own seqs (its locs' and npcs') under 634's id where 601 has no seq of that id
        idMap(data.resolve("seqs.txt"), "seqs", (fallback.seqs + porter.seqs).toSortedMap(), dryRun)
        // 634's spots likewise (601's end at 2616)
        idMap(data.resolve("spots.txt"), "spots", (fallback.spots + porter.spots).toSortedMap(), dryRun)
        idMap(data.resolve("npcs634.txt"), "634 npcs", fallback.npcs, dryRun, from = "634's id")
        idMap(data.resolve("objs634.txt"), "634 objs", fallback.objs, dryRun, from = "634's id")
        themesMap(dir, data, 1..4, dryRun)
        pins.save(listOf(porter, fallback), dryRun)
    }
}

/** Writes [ids] ([from], then ours) to [file] if they changed. */
private fun idMap(file: Path, kind: String, ids: Map<Int, Int>, dryRun: Boolean, from: String = "601's id (634's where 601 lacks it)") {
    val text = "# Dungeoneering's $kind: $from, then ours. Written by the cache tool (Rs601.kt).\n" +
        ids.entries.joinToString("") { "${it.key} ${it.value}\n" }
    if (Files.exists(file) && Files.readString(file) == text) return
    println("601 ${kind.dropLast(1)} map: ${if (dryRun) "would change" else "changed"}")
    if (!dryRun) Files.writeString(file, text)
}

// ---- Dungeoneering wave 1 (c): binding, the capes, the party and end-of-floor interfaces ----

/** Wave 1 (c)'s ids: [DUNGEONEERING_IDS]'s npc and obj shifts, its own share of the rest. */
val DG_IDS = DUNGEONEERING_IDS.copy(models = 100000..101999, locs = 65120..65159, seqs = 12470..12479, spots = 2765..2769,
    framesets = 3700..3704, bases = 3565..3567, bass = IntRange.EMPTY)

/** 601's bound "(b)" copies of a floor's items (the server's Binds). */
val BOUND_OBJS = 15775..16272

/** The bound copies, then the Dungeoneering cape, its trimmed copy and the hood Thok sells (rs601_cache.py obj exports them). */
val DG_OBJS: List<Int> = BOUND_OBJS.toList() + (18508..18510)

/**
 * 601's Dungeoneering interfaces, each into one of ours whole, its components keeping 601's numbers (rs601_cache.py
 * iface exports them): the ring of kinship's party panel, the floor and the complexity choice (the end-of-floor screen is
 * 634's, with its scripts: DgEndScreen634.kt);
 * and the skills tab over 530's ([DG_SCRIPTED]); the Rewards trader's shop at our 1120
 * (in ours 1120-1159); the Dungeon Journal at our 1172 (in this file's 1170-1179).
 */
val DG_IFACES = mapOf(939 to 804, 947 to 753, 938 to 714, 320 to 320, 940 to 1120, 948 to 1172)

/**
 * The rewards shop's item list (601's 940 layer 2, which its scripts filled and scrolled): [REWARD_CELLS] cells, seven
 * across, each 42 by 36 (all fit unscrolled: our scripts do not scroll it), from component [first] on, three to a cell: a
 * blue ground, a red one (an item not yet affordable, as the later shop shows them) and the item, which the server sets
 * (an if3 sprite showing an obj) with its Select option. Rewards.kt reads them by the same numbers.
 */
const val REWARD_CELLS = 49

fun rewardCells(first: Int): List<ByteArray> = (0 until REWARD_CELLS).flatMap { i ->
    val x = 42 * (i % 7); val y = 36 * (i / 7)
    listOf(if3Rect(x + 1, y + 1, 40, 34, 2, 0x13293a), if3Rect(x + 1, y + 1, 40, 34, 2, 0x4b1c1c, hidden = true),
        if3Sprite(x + 3, y + 2, 36, 32, 2, listOf("Select")))
}.also { check(first + it.size <= 0xffff) }

/** An if3 component as 530 reads it (Component.decodeIf3): [type]'s [body] at ([x], [y]) in [layer], with [ops] and no scripts. */
fun if3(type: Int, x: Int, y: Int, w: Int, h: Int, layer: Int, body: ByteArray, ops: List<String> = emptyList(), hidden: Boolean = false): ByteArray {
    val o = java.io.ByteArrayOutputStream()
    fun u16(v: Int) { o.write(v ushr 8); o.write(v) }
    fun str(t: String) { o.write(t.toByteArray(Charsets.ISO_8859_1)); o.write(0) }
    o.write(255); o.write(type); u16(0); u16(x); u16(y); u16(w); u16(h); repeat(4) { o.write(0) }; u16(layer); o.write(if (hidden) 1 else 0)
    o.write(body)
    val flags = ops.indices.fold(0) { m, i -> m or (1 shl (i + 1)) }
    o.write(flags ushr 16); o.write(flags ushr 8); o.write(flags); o.write(0)
    str(""); o.write(ops.size); ops.forEach { str(it) }
    repeat(3) { o.write(0) }; str("")
    repeat(20 + 5) { o.write(0) }
    return o.toByteArray()
}

fun if3Rect(x: Int, y: Int, w: Int, h: Int, layer: Int, rgb: Int, hidden: Boolean = false) =
    if3(3, x, y, w, h, layer, java.nio.ByteBuffer.allocate(6).putInt(rgb).put(1).put(0).array(), hidden = hidden)

fun if3Sprite(x: Int, y: Int, w: Int, h: Int, layer: Int, ops: List<String>) =
    if3(5, x, y, w, h, layer, java.nio.ByteBuffer.allocate(15).putInt(-1).putShort(0).put(0).put(0).put(0).putInt(0).put(0).put(0).array(), ops)

/**
 * The sprite groups they show that 530 lacks, at 601's own ids (the rewards shop's six; the dungeon map's 2790-2833,
 * [DG_MAP]); those below are 530's alike.
 */
val DG_SPRITES: Set<Int> = setOf(2526) + (2790..3064) + setOf(2038, 2042, 2043, 2184, 2548, 2549)

/**
 * 601's sprite groups below 1709 that are not 530's at that id, to the id they go into, past 601's last (3072): the end
 * screen's large font (its metrics group too) and its Skip button.
 */
val DG_MOVED = mapOf(468 to 3073, 777 to 3074)

/**
 * 601's sprites drawn translucent by components that lack 530's alpha flag, without which 530 paints every pixel solid:
 * the floor window's tick (947's 300 veils over the members' bars: a dark wash with a tick-shaped hole, black without it).
 * The only such sprite in [DG_IFACES].
 */
val DG_ALPHA = setOf(2953)

/**
 * From build 634 (cache 283, `RS634=1 rs575_cache.py obj` exports it into rs634): the Dungeoneering master cape, 2010's
 * (19 August) at 120, at our 20300 (in objs 20300-20399); its models at the top of
 * [DG_IDS]'s, apart from what 601's porter gives out from the bottom. Then [DG_REWARD_634] at 20301 on, and the ring of
 * kinship's twelve class rings (2010's 19 July classes, 18817-18828: tank to artisan, the order of KinshipClasses.kt's
 * Kin) at 20316-20327, and the group gatestone (18829) at 20328.
 */
val DG_634: List<Rs575Port> get() = listOf(Rs575Obj(19709, DG_IDS.copy(objs = 20300..20399, models = 101990..101999), id = 20300, note = "Dungeoneering master cape")) +
    DG_REWARD_634.mapIndexed { i, o -> Rs575Obj(o, DG_IDS.copy(objs = 20300..20399, models = 101900..101989), id = 20301 + i, note = "Dungeoneering reward") } +
    (18817..18828).mapIndexed { i, o -> Rs575Obj(o, DG_IDS.copy(objs = 20300..20399, models = 101900..101989), id = 20316 + i, note = "Ring of kinship class") } +
    Rs575Obj(18829, DG_IDS.copy(objs = 20300..20399, models = 101900..101989), id = 20328, note = "Group gatestone") // 19 July 2010, for the spellbook's Group Gatestone Teleport

/**
 * The Rewards trader's stock (2011's Dungeoneering/Rewards) that 601's guide rows did not port: the sighted maple and
 * magic longbows, the experience reward's lamp, the chaotic crossbow (the guide shows its broken copy, ported there) and each
 * degradable's broken copy (chaotics, Gravite, the eagle-eye and farseer kiteshields).
 */
val DG_REWARD_OBJS: List<Int> = listOf(18331, 18332, 18348, 18357) + listOf(18350, 18352, 18354, 18356, 18360, 18362, 18364) +
    (18366..18374 step 2)

/**
 * The rewards only build 634 has (after 601, 2010's later updates), at our 20301 on in this order (the server's
 * Rewards.kt names them so): the ring of vigour, the scroll of efficiency, the magical blastbox, the herbicide, the
 * twisted bird skull, split dragontooth and demon horn necklaces, the celestial surgebox (the shop's, which has no
 * rusty-coin price: 19868 is a floor's), the scroll of cleansing, the amulet of zealots, the spirit cape, the scroll of
 * rigour, the sneakerpeeper spawn and the sneakerpeeper (both forms).
 */
val DG_REWARD_634: List<Int> = listOf(19669, 19670, 19671, 19675, 19886, 19887, 19888, 19889, 19890, 19892, 19893, 18839, 19894, 19895, 19891)

/**
 * The skills tab (320) as 601 has it, Dungeoneering in its slot: the one ported with its event handlers, which run
 * 530's clientscripts at those ids, or [DG_SCRIPTS]'s.
 */
val DG_SCRIPTED = setOf(320)

/**
 * The floor window's scrollbar (601's 947 component 47, our 753), whose 601 script (3289, scrolling the floor rows 36
 * and the chosen row's highlight 38 together) 530 lacks: 530's own (clientscript 30, its scrollbar on component0 for the
 * layer component1, arrows, thumb and wheel) on its onLoad, for the rows; [DG_SCROLL_TWIN] moves the highlight with them.
 */
val DG_ONLOAD: Map<Pair<Int, Int>, List<Int>> = mapOf((947 to 47) to listOf(30, Int.MIN_VALUE + 3, (753 shl 16) or 36))

/**
 * 530's scroll proc 37 (every drag, arrow and wheel of a script-31 scrollbar ends there, scrolling component1 to int2),
 * given a first step: for the floor window's rows (753:36) it first scrolls the highlight's layer (753:38) to the same
 * place, by calling itself for it without moving the thumb. load_int 1, push the rows, if_eq over the jump; jump over the
 * call; load_int 0, push the highlight, load_int 2, push 0, gosub 37.
 */
const val DG_SCROLL_PROC = 37
val DG_SCROLL_TWIN: List<Pair<Int, Any>> = listOf(33 to 1, 0 to ((753 shl 16) or 36), 8 to 1, 6 to 5,
    33 to 0, 0 to ((753 shl 16) or 38), 33 to 2, 0 to 0, 40 to DG_SCROLL_PROC)

/** Options dropped from a ported interface: the skills tab's Set Objective (2010's skill targets, which no source gives the server's side of). */
val DG_DROPPED_OPS = setOf("Set Objective")

/**
 * 601's clientscripts, over 530's at the same ids (rs601_cache.py script exports them): the skills tab's total level (544,
 * 2761), tooltip (547: Dungeoneering's to 120, 3365 and 3366 place it) and flashing icons (968, 970: the tab's component
 * numbers, Dungeoneering's varbit 7756).
 */
val DG_SCRIPTS = listOf(544, 547, 968, 970, 2761, 3365, 3366)

/** Enums: 716 (the XP of each level, 601's goes past 99 for Dungeoneering) is 601's; 680 (skill names) is 530's with Dungeoneering added. */
val DG_ENUMS = listOf(716)
const val SKILL_NAMES_ENUM = 680
const val DUNGEONEERING_SKILL = 24
/** Enums are archive 17, 256 to a group. */
const val ENUM_ARCHIVE = 17

/**
 * Dungeoneering's skill guide, 601's (its scripts 3354, the tab names, and 3355, the rows, whose objs become ours), as
 * skill 25 of 530's guide: 530's scripts 12 (a skill's name and tab count), 13 (its tab names) and 14 (its rows) take
 * it first, as 601's do last.
 */
const val DG_GUIDE = 25
val DG_GUIDE_TABS = 3354
val DG_GUIDE_ROWS = 3355
/** Per script of 530's guide, the case put in front of it: (opcode, operand) as [Cs2] holds them. */
val DG_GUIDE_CASES: Map<Int, List<Pair<Int, Any>>> = run {
    val test = listOf<Pair<Int, Any>>(33 to 0, 0 to DG_GUIDE, 8 to 1) // load_int 0, push_int 25, if_eq: over the next jump
    mapOf(
        12 to test + listOf(6 to 3, 3 to "Dungeoneering", 0 to 5, 21 to 0), // its name and five tabs
        13 to test + listOf(6 to 3, 33 to 1, 40 to DG_GUIDE_TABS, 21 to 0),
        14 to test + listOf(6 to 4, 33 to 1, 33 to 2, 40 to DG_GUIDE_ROWS, 21 to 0),
    )
}
/** The objs 3355 shows that no other list ports: the Rewards trader's stock (wave 3's), the kinship rings and the boss icons. */
val DG_GUIDE_OBJS: List<Int> = listOf(18330) + (18333..18344) + listOf(18346, 18347, 18349, 18351, 18353, 18355, 18358, 18359,
    18361, 18363, 18365, 18367, 18369, 18371, 18373) + (18577..18579) + (18617..18634)

/**
 * The binds' rows at 2013's levels (the 13 November 2012 update; 601 has 2010's 50, 100 and 120), the fifth bind's row
 * added by [GUIDE_ROWS]; and the ammunition row's two kinds (this world's).
 */
val DG_GUIDE_BIND_LEVELS = mapOf("Bind two items" to 20, "Bind three items" to 50, "Bind four items" to 90)
const val DG_GUIDE_AMMO = "up to 125 of one type of rune or ammunition"

/** 601's guide rows [d] with each row's obj (a level, an obj, a name: two int pushes and a string) as ours, and 2013's binds. */
fun guideRows(d: ByteArray): ByteArray {
    val cs = Cs2(d)
    for (i in 0 until cs.ops.size - 2) {
        if (cs.ops[i] == 3 && cs.operands[i] == DG_GUIDE_AMMO) cs.operands[i] = "up to 125 each of two types of rune or ammunition"
        if (cs.ops[i] != 0 || cs.ops[i + 1] != 0 || cs.ops[i + 2] != 3) continue
        val obj = cs.operands[i + 1] as Int
        if (obj > RS530_LAST.OBJ) cs.operands[i + 1] = obj + DUNGEONEERING_IDS.objShift!!
        DG_GUIDE_BIND_LEVELS[cs.operands[i + 2]]?.let { cs.operands[i] = it }
    }
    return cs.encode()
}

/** [d], an enum of string values, with [key] -> [value] in its map; as it was if the key is there. */
fun enumWith(d: ByteArray, key: Int, value: String): ByteArray {
    val b = java.nio.ByteBuffer.wrap(d)
    val bytes = java.io.ByteArrayOutputStream()
    val o = java.io.DataOutputStream(bytes)
    fun str(): String { val f = b.position(); while (b.get() != 0.toByte()) Unit; return String(d, f, b.position() - f - 1, Charsets.ISO_8859_1) }
    fun put(s: String) { o.write(s.toByteArray(Charsets.ISO_8859_1)); o.write(0) }
    while (true) {
        val op = b.get().toInt() and 0xff
        o.write(op)
        when (op) {
            0 -> return bytes.toByteArray()
            1, 2 -> o.write(b.get().toInt())
            3 -> put(str())
            4 -> o.writeInt(b.int)
            5 -> {
                val m = LinkedHashMap<Int, String>()
                repeat(b.short.toInt() and 0xffff) { m[b.int] = str() }
                m.putIfAbsent(key, value)
                o.writeShort(m.size); m.forEach { (k, v) -> o.writeInt(k); put(v) }
            }
            6 -> { val n = b.short.toInt() and 0xffff; o.writeShort(n); repeat(n) { o.writeInt(b.int); o.writeInt(b.int) } }
            else -> error("enum opcode $op")
        }
    }
}

/**
 * 601's if3 component as 530 reads it (the client's Component.decodeIf3): 601 adds four bytes to a sprite after its
 * flips, one to a text after its colour, and a 21st event handler (its first). Its scripts are 601's, not ours, so every
 * handler and trigger goes and the world fills the interface, unless [keepHooks] (the scripts are ours or ported); an
 * option stays where 601's flags enable it, it reads something and is not in [DG_DROPPED_OPS]; keys, drag targets and
 * target masks go. A sprite in [alpha] is drawn with its own transparency (530's flag for it); a model, where [seqs] is
 * given, plays its seq's id there and is still if it is not in it. [hook], where given, changes a kept handler's script and
 * arguments (its number in 530's order, onLoad 0).
 */
fun if601To530(d: ByteArray, keepHooks: Boolean = false, moved: Map<Int, Int> = DG_MOVED, models: Map<Int, Int> = emptyMap(),
               alpha: Set<Int> = emptySet(), onLoad: List<Int>? = null, seqs: Map<Int, Int>? = null,
               hook: ((Int, List<Any>) -> List<Any>)? = null): ByteArray {
    val b = java.nio.ByteBuffer.wrap(d)
    fun u8() = b.get().toInt() and 0xff
    fun skip(n: Int) { b.position(b.position() + n) }
    fun str(): String { val f = b.position(); while (b.get() != 0.toByte()) Unit; return String(d, f, b.position() - f - 1, Charsets.ISO_8859_1) }
    check(u8() == 255) { "not an if3 component" }
    var type = u8()
    if (type and 0x80 != 0) str()
    type = type and 0x7f
    skip(17) // client code, x, y, width, height, the four modes, the layer, hidden
    when (type) {
        0 -> skip(5)
        3, 9 -> skip(6)
        4 -> { skip(2); str(); skip(8) }
        5 -> skip(15)
        6 -> skip(17)
        else -> error("if3 type $type")
    }
    val out = java.io.ByteArrayOutputStream()
    var head = d.copyOf(b.position())
    val at = 2 + (if (d[1].toInt() and 0x80 != 0) (2 until d.size).first { d[it] == 0.toByte() } - 1 else 0) + 17
    if (type == 4) { // the font (u16) and a sprite (u32): [DG_MOVED]'s where moved
        moved[((d[at].toInt() and 0xff) shl 8) or (d[at + 1].toInt() and 0xff)]?.let { head[at] = (it ushr 8).toByte(); head[at + 1] = it.toByte() }
    }
    if (type == 5) moved[java.nio.ByteBuffer.wrap(d, at, 4).int]?.let { java.nio.ByteBuffer.wrap(head, at, 4).putInt(it) }
    if (type == 5 && java.nio.ByteBuffer.wrap(d, at, 4).int in alpha) head[at + 6] = (head[at + 6].toInt() or 2).toByte() // after the id and the angle
    if (type == 6) { // 634's model: a u16 (65535 none), a flags byte (1: the origin to the zoom follow, 2: orthographic), then
        // 530's origin to animation (14 bytes); 530 has the orthographic byte after them, and 5 more
        val m = ((d[at].toInt() and 0xff) shl 8) or (d[at + 1].toInt() and 0xff)
        val id = if (m == 0xffff) -1 else models[m] ?: m
        val flags = d[at + 2].toInt()
        check(flags and 1 == 1) { "634 model component without its origin to zoom" }
        val params = d.copyOfRange(at + 3, at + 17)
        if (seqs != null) { // the client crashes on an animation the cache has no frames for
            val seq = seqs[((params[12].toInt() and 0xff) shl 8) or (params[13].toInt() and 0xff)] ?: 0xffff
            params[12] = (seq shr 8).toByte(); params[13] = seq.toByte()
        }
        head = d.copyOf(at).also { it[1] = (it[1].toInt() or 0x40).toByte() } + // the client's wide model flag: a u32 id
            java.nio.ByteBuffer.allocate(4).putInt(id).array() + params + byteArrayOf((flags shr 1 and 1).toByte()) + ByteArray(5)
    }
    out.write(head)
    skip(when (type) { 5 -> 4; 4 -> 1; else -> 0 })
    val flags = (u8() shl 16) or (u8() shl 8) or u8()
    var key = u8()
    while (key != 0) { skip(3); key = u8() }
    val base = str()
    val opFlags = u8()
    val ops = List(opFlags and 0xf) { str() }
    if (opFlags shr 4 > 0) skip(3)
    if (opFlags shr 4 > 1) skip(3)
    val drag = ByteArray(3).also { b.get(it) }
    val circumfix = str()
    val hooks = java.io.ByteArrayOutputStream()
    if (keepHooks) { // 601's first handler is its own; the other 20 are 530's, in 530's order, as are the 5 trigger lists
        repeat(21) { h ->
            val from = b.position()
            val n = u8()
            val args = List<Any>(n) { if (u8() == 0) b.int else str() }
            if (h == 0) check(n == 0) { "601's first event handler, which 530 hasn't, is set" }
            else if (hook == null) hooks.write(d, from, b.position() - from)
            else hook(h - 1, args).let { a ->
                hooks.write(a.size)
                for (v in a) if (v is Int) { hooks.write(0); hooks.write(java.nio.ByteBuffer.allocate(4).putInt(v).array()) }
                    else { hooks.write(1); hooks.write((v as String).toByteArray(Charsets.ISO_8859_1)); hooks.write(0) }
            }
        }
        val from = b.position()
        repeat(5) { skip(4 * u8()) }
        hooks.write(d, from, b.position() - from)
        check(b.position() == d.size) { "601 component: ${d.size - b.position()} bytes past its triggers" }
    }
    val kept = ops.indices.filter { ops[it].isNotBlank() && ops[it] !in DG_DROPPED_OPS && flags and (1 shl (it + 1)) != 0 }
    val shown = ops.take((kept.maxOrNull() ?: -1) + 1).map { it.trim() }
    val newFlags = (flags and 1) or kept.fold(0) { m, i -> m or (1 shl (i + 1)) }
    fun put(s: String) { out.write(s.toByteArray(Charsets.ISO_8859_1)); out.write(0) }
    out.write(newFlags ushr 16); out.write(newFlags ushr 8); out.write(newFlags); out.write(0)
    put(base); out.write(shown.size); shown.forEach { put(it) }
    out.write(drag); put(circumfix)
    if (keepHooks) out.write(hooks.toByteArray())
    else if (onLoad != null) { // [onLoad]: 530's first handler, its script and int arguments
        out.write(onLoad.size); onLoad.forEach { out.write(0); out.write(java.nio.ByteBuffer.allocate(4).putInt(it).array()) }
        repeat(19 + 5) { out.write(0) }
    } else repeat(20 + 5) { out.write(0) }
    return out.toByteArray()
}

/** Ports [DG_IFACES] and [DG_SPRITES], checking every other sprite and font they show is 530's alike. */
fun portDgInterfaces(cache: Cache, dir: Path, dryRun: Boolean) {
    var changed = 0
    fun write(a: Int, g: Int, f: Int, bytes: ByteArray) {
        if (cache.readOrNull(a, g, f)?.contentEquals(bytes) == true) return
        changed++
        if (!dryRun) cache.write(a, g, f, io.netty.buffer.Unpooled.wrappedBuffer(bytes))
    }
    fun ids(sub: String): List<Int> = Pieces.ids(dir.resolve(sub))
    for (g in ids("sprite")) {
        val mine = Pieces.read(dir.resolve("sprite/$g.dat"))
        if (g in DG_SPRITES) { write(8, g, 0, mine); continue }
        val font = dir.resolve("font/$g.dat")
        val moved = DG_MOVED[g]
        if (moved != null) { write(8, moved, 0, mine); if (Pieces.exists(font)) write(13, moved, 0, fontMetrics(font)); continue }
        if (Pieces.exists(font)) continue // 494-496, 530's own small and bold fonts: 601 redrew a glyph or two
        val have = checkNotNull(cache.readOrNull(8, g, 0)) { "sprite group $g: 530 has none, and it is not in DG_SPRITES" }
        val a = Sprites.decode(mine); val c = Sprites.decode(have)
        check(a.size == c.size && a.indices.all { (Sprites.difference(a[it], c[it]) ?: 99.0) <= 4.0 }) { "sprite group $g: 601's is not 530's: add it to DG_MOVED" }
    }
    for ((from, to) in DG_IFACES) {
        val files = ids("iface/$from")
        check(files == files.indices.toList()) { "601 interface $from: components not 0 until ${files.size}" }
        for (f in files) write(INTERFACES, to, f, if601To530(Pieces.read(dir.resolve("iface/$from/$f.dat")), from in DG_SCRIPTED, alpha = DG_ALPHA,
            onLoad = DG_ONLOAD[from to f]))
        val made = if (from == 940) rewardCells(files.size) else emptyList()
        made.forEachIndexed { i, c -> write(INTERFACES, to, files.size + i, c) }
        val extra = cache.list(INTERFACES, to).asSequence().map { it.id }.filter { it >= files.size + made.size }.toList()
        changed += extra.size
        if (!dryRun) extra.forEach { cache.remove(INTERFACES, to, it) }
        println("601 interface $from -> $to: ${files.size} components${if (extra.isNotEmpty()) ", ${extra.size} of 530's removed" else ""}")
    }
    for (s in DG_SCRIPTS) write(SCRIPTS, s, 0, Pieces.read(dir.resolve("script/$s.dat")).also { Cs2(it) })
    write(SCRIPTS, DG_GUIDE_TABS, 0, Pieces.read(dir.resolve("script/$DG_GUIDE_TABS.dat")).also { Cs2(it) })
    write(SCRIPTS, DG_GUIDE_ROWS, 0, guideRows(Pieces.read(dir.resolve("script/$DG_GUIDE_ROWS.dat"))))
    run {
        val cs = Cs2(checkNotNull(cache.readOrNull(SCRIPTS, DG_SCROLL_PROC, 0)) { "530's scroll proc $DG_SCROLL_PROC" })
        if (cs.ops.take(DG_SCROLL_TWIN.size) != DG_SCROLL_TWIN.map { it.first } || cs.operands.take(DG_SCROLL_TWIN.size) != DG_SCROLL_TWIN.map { it.second }) {
            cs.ops.addAll(0, DG_SCROLL_TWIN.map { it.first }); cs.operands.addAll(0, DG_SCROLL_TWIN.map { it.second })
            write(SCRIPTS, DG_SCROLL_PROC, 0, cs.encode())
        }
    }
    for ((s, case) in DG_GUIDE_CASES) {
        val cs = Cs2(checkNotNull(cache.readOrNull(SCRIPTS, s, 0)) { "530's guide script $s" })
        if (cs.ops.take(case.size) == case.map { it.first } && cs.operands.take(case.size) == case.map { it.second }) continue
        cs.ops.addAll(0, case.map { it.first }); cs.operands.addAll(0, case.map { it.second })
        write(SCRIPTS, s, 0, cs.encode())
    }
    for (e in DG_ENUMS) write(ENUM_ARCHIVE, e ushr 8, e and 0xff, Pieces.read(dir.resolve("enum/$e.dat")))
    write(ENUM_ARCHIVE, SKILL_NAMES_ENUM ushr 8, SKILL_NAMES_ENUM and 0xff,
        enumWith(checkNotNull(cache.readOrNull(ENUM_ARCHIVE, SKILL_NAMES_ENUM ushr 8, SKILL_NAMES_ENUM and 0xff)), DUNGEONEERING_SKILL, "Dungeoneering"))
    portBindSetup(dir.resolveSibling("rs2013"), ::write)
    portDgMap(::write)
    portDgSpellbook(dir.resolveSibling("rs634"), ::write, cache::readOrNull)
    buildDgAutocast(::write, cache::readOrNull)
    portDgEndScreen(dir.resolveSibling("rs634").resolve("endscreen"), ::write, cache::readOrNull)
    println("601 interfaces and sprites: ${if (changed == 0) "nothing to change" else if (dryRun) "$changed would change" else "$changed changed"}")
    portDg634Interfaces(cache, dir.resolve("634"), dir, dryRun)
    portCourt634Interfaces(cache, dir.resolve("634"), dryRun)
}

/** 634's interfaces (`rs601_cache.py 634 iface` exports them), each into one of ours whole: the ring of kinship's customisation (19 July 2010). */
val DG_634_IFACES = mapOf(993 to 1122)

/**
 * Components whose width 634's scripts set, which start full in ours: the customisation's top tier bar (its other two
 * start full already); the server slides each bar's fill left to its tier (KinshipClasses.kt), there being no resize packet.
 */
val DG_634_FULL = mapOf(993 to setOf(160))

/** An if3 component's width as all of its layer's: proportional (its width mode 2), 16384 sixteen-thousandths. */
fun fullWidth(c: ByteArray) {
    val at = 2 + (if (c[1].toInt() and 0x80 != 0) (2 until c.size).first { c[it] == 0.toByte() } - 1 else 0) + 6
    check(c[at + 4].toInt() == 2) { "not a proportional width" }
    c[at] = (16384 ushr 8).toByte(); c[at + 1] = 0
}

/**
 * Where a sprite group 634's interfaces show goes when it is neither 530's nor 601's alike (601's [DG_SPRITES] are in
 * at those ids): sprites 9120-9159, in group order.
 */
val DG_634_SPRITES = 9120..9159

/**
 * A 601 or 634 font's metrics in the layout 530's client reads (Font.decode: 256 advance widths and the line height,
 * 257 bytes). Theirs are 263: two zero bytes, the 256 widths, then five (line spacing, two paddings, the ascent, the
 * descent); 530's own 494-496 match theirs width for width (a glyph or two redrawn) and their ascent is 530's line height
 * (10, 12, 12). Written as they were, they crashed the client on the kinship ring's Customise.
 */
fun fontMetrics(f: Path): ByteArray {
    val d = Pieces.read(f)
    if (d.size == 257) return d
    check(d.size == 263 && d[0] == 0.toByte() && d[1] == 0.toByte()) { "$f: ${d.size}-byte font metrics, a layout 530's client can't read" }
    return d.copyOfRange(2, 258) + d[261]
}

/** Whether two sprites look the same: as many frames, each within 4 of the other. */
fun alike(a: ByteArray, b: ByteArray?): Boolean {
    if (b == null) return false
    val x = Sprites.decode(a); val y = Sprites.decode(b)
    return x.size == y.size && x.indices.all { (Sprites.difference(x[it], y[it]) ?: 99.0) <= 4.0 }
}

/** Ports [DG_634_IFACES] from [dir] (634's export), their sprites kept where 530's or 601's ([dir601]) are alike, else moved. */
fun portDg634Interfaces(cache: Cache, dir: Path, dir601: Path, dryRun: Boolean) {
    var changed = 0
    fun write(a: Int, g: Int, f: Int, bytes: ByteArray) {
        if (cache.readOrNull(a, g, f)?.contentEquals(bytes) == true) return
        changed++
        if (!dryRun) cache.write(a, g, f, io.netty.buffer.Unpooled.wrappedBuffer(bytes))
    }
    val moved = HashMap(DG_MOVED)
    val free = DG_634_SPRITES.iterator()
    for (g in Pieces.ids(dir.resolve("sprite"))) {
        val mine = Pieces.read(dir.resolve("sprite/$g.dat"))
        val font = dir.resolve("font/$g.dat")
        if (Pieces.exists(font) && g < 1709) continue // 530's own small and bold fonts, as for 601's
        val f601 = dir601.resolve("sprite/$g.dat")
        val same = if (g in DG_SPRITES) Pieces.exists(f601) && alike(mine, Pieces.read(f601)) else alike(mine, cache.readOrNull(8, g, 0))
        if (same) continue
        val to = moved.getOrPut(g) { check(free.hasNext()) { "634 sprite $g: no free id in $DG_634_SPRITES" }; free.next() }
        write(8, to, 0, mine)
        if (Pieces.exists(font)) write(13, to, 0, fontMetrics(font))
    }
    for ((from, to) in DG_634_IFACES) {
        val files = Pieces.ids(dir.resolve("iface/$from"))
        check(files == files.indices.toList()) { "634 interface $from: components not 0 until ${files.size}" }
        for (f in files) write(INTERFACES, to, f, if601To530(Pieces.read(dir.resolve("iface/$from/$f.dat")), moved = moved)
            .also { if (f in DG_634_FULL[from].orEmpty()) fullWidth(it) })
        println("634 interface $from -> $to: ${files.size} components, sprites moved ${moved.filterKeys { it !in DG_MOVED }}")
    }
    println("634 interfaces and sprites: ${if (changed == 0) "nothing to change" else if (dryRun) "$changed would change" else "$changed changed"}")
}

// ---- Dungeoneering wave 1 (a): the rest of Frozen's puzzles ----

/**
 * The third puzzle wave's ids: its own share of [DUNGEONEERING_IDS] (npcs and objs keep its shifts), clear of
 * the waves before and of the surface's (models 124000+, locs 57000s, seqs 12600+, spots 2900+, framesets 3800+, bases
 * 3600+, BAS 1850+); what only build 634 has in [PUZZLE3_634_IDS].
 */
val PUZZLE3_IDS = DUNGEONEERING_IDS.copy(models = 108000..113999, locs = 65300..65399, seqs = 12520..12599, spots = 2830..2859,
    framesets = 3740..3779, bases = 3575..3589, bass = 1820..1839)
val PUZZLE3_634_IDS = PUZZLE3_IDS.copy(npcs = 11700..11899, objs = 20150..20199, npcShift = null, objShift = null)

/**
 * 601's npcs of the rest of the puzzles: follow the leader's statues and broken ones, the monolith (asleep and charging),
 * the ghosts, the magical construct (damaged, dormant, alive), the lodestone room's guardian sphere, the hunter ferret,
 * the statue rooms' still statues (each class unarmed, then armed). Then their locs no template square
 * holds: the collapsing room's mended strut, the lodestone lit, the hunter ferret's laid and sprung traps; the ramokees'
 * attack, block and death seqs (a fan server's ids), their shots, and the ghosts' spirit (a fan server's, unused there).
 */
val PUZZLE3_NPCS: List<Int> = (10966..11000) + (11002..11006) + listOf(11009, 11010) + (11036..11053)
val PUZZLE3_LOCS: List<Int> = listOf(49612, 49573, 49592, 49593)
val PUZZLE3_SEQS: List<Int> = listOf(13617, 13614, 13669, 13203, 13620, 13674, 13675, 13678)
val PUZZLE3_SPOTS: List<Int> = listOf(2448, 2591, 2592, 2383)

fun puzzles3(): List<Rs575Port> = PUZZLE3_NPCS.map { Rs575Npc(it, PUZZLE3_IDS) } + PUZZLE3_LOCS.map { Rs575Loc(it, PUZZLE3_IDS, note = "Frozen puzzle") } +
    PUZZLE3_SEQS.map { Rs575Seq(it, PUZZLE3_IDS) } + PUZZLE3_SPOTS.map { Rs575Spot(it, PUZZLE3_IDS) }

/**
 * From build 634 (rs601/634): the unhappy ghost's coffin open, pot and pillar mended, coffin blessed and jewellery box
 * filled (40172 and 40173, which 601 has as something else); return the flow's pedestal flowing, pillar broken and
 * mended, rubble cleared, flowing and cleared flowing, the channel straight and cornered, dry and flowing; the plank
 * bridge built; the tightrope; the winch bridge grappled and wound across (39914, 39915: 601's are other locs); the
 * coloured ferrets' five plates pressed. Their npcs: the unhappy ghost, the pondskaters (the first with the key), the
 * coloured ferrets (each colour free and on its plate), the mercenary leader, the four ramokees, the statue bridge's
 * statue mended (pushable); their objs: the grapple's hook head broken and whole, meatcorn, rope and climbing hook, the
 * plank bridge's planks, the statue bridge's lump of stone, the antique ring; the pondskater's yawn.
 */
val PUZZLE3_LOCS_634: List<Int> = listOf(54583, 54589, 54592, 40172, 40173, 54114, 54122, 54126, 54134, 54138, 54142, 54146, 54150,
    54154, 54158, 54013, 54241, 39914, 39915, 54365, 54373, 54381, 54389, 54397)
val PUZZLE3_NPCS_634: List<Int> = listOf(11246) + (12089..12093) + (12165..12174) + (12973..13023) + listOf(13079)
val PUZZLE3_OBJS_634: List<Int> = listOf(19663, 19664, 19665, 19667, 19668, 19651, 19877, 19879)

fun puzzles3634(): List<Rs575Port> = PUZZLE3_LOCS_634.map { Rs575Loc(it, PUZZLE3_IDS, note = "Frozen puzzle (634)") } +
    PUZZLE3_NPCS_634.map { Rs575Npc(it, PUZZLE3_634_IDS) } + PUZZLE3_OBJS_634.map { Rs575Obj(it, PUZZLE3_634_IDS) } +
    listOf(Rs575Seq(14405, PUZZLE3_IDS))

// ---- the template squares cache 283 holds no key for ----

/**
 * Frozen's puzzle square 6 (6_66, 6_67: the hoardstalker, flower roots, poltergeist and keystone bridge rooms), which
 * cache 283 has no key for: rs601_cache.py takes its locs from cache 465 (build 788). Ported last, with its own share
 * of loc ids, so every earlier id stays put. (283's other keyless Frozen squares, 2_31 and 3_31, hold no room.)
 */
val LATE_SQUARES = listOf(6 to 66, 6 to 67)
val LATE_IDS = PUZZLE3_IDS.copy(locs = 65400..65534, seqs = 12480..12519, bases = 3590..3599)
val LATE_634_IDS = PUZZLE3_634_IDS.copy(seqs = 12480..12519, bases = 3590..3599)

/**
 * The flower roots room's plants (FlowerRoots.PLANTS), each colour (blue, purple, red, yellow) steady and turning: the
 * large one, then the four kinds of small; then the leaves by its doors. 601 has other locs under these ids.
 */
val FLOWER_ROOTS_LOCS: List<Int> = listOf(35507, 35520, 35523, 35525, 35562, 35568, 35569, 35576, 35577, 35588, 35602, 35604, 35606,
    35609, 35611, 35613, 35616, 35625, 35655, 35685, 35689, 35708, 35709, 35712, 35715, 35718, 35719, 35720, 35734, 35739, 35778,
    35780, 35799, 35800, 35804, 35808, 35809, 35812, 35830, 35835, 35838, 35839, 35842, 35847, 35849)

/** The squares, and the hoardstalker room's locked door opened (601's). */
fun lateSquares(): List<Rs575Port> = LATE_SQUARES.map { (x, y) -> Rs575Region((x shl 8) or y, LATE_IDS, note = "Daemonheim template square ${x}_$y") } +
    Rs575Loc(49603, LATE_IDS, note = "Frozen puzzle")

/**
 * From 634, square 6's locs no square places: the sarcophagus opened, the censer filled and lit, the keystone bridge
 * mended, every flower roots plant. Its npcs, the enigmatic hoardstalker and the poltergeist; its objs, the six herbs
 * and the consecrated herb, the rock and the carved keystone.
 */
fun lateSquares634(): List<Rs575Port> = (listOf(54082, 54098, 54102, 54190) + FLOWER_ROOTS_LOCS).map { Rs575Loc(it, LATE_IDS, note = "Frozen puzzle (634)") } +
    listOf(11011, 11245).map { Rs575Npc(it, LATE_634_IDS) } + (19653..19661).map { Rs575Obj(it, LATE_634_IDS) }

// ---- the other four themes: Abandoned, Furnished, Occult, Warped ----

/**
 * Template square [rx], [ry]'s theme (0 Frozen, 1 Abandoned, 2 Furnished, 3 Occult, 4 Warped) and kind, or null, as
 * rs601_cache.py template() has it: normal rooms 4 rows from y 30 + 6t, puzzle rooms y 66 + 2t and the next, start
 * rooms x 1 at y 78 + 2t and the next, boss rooms x 3 at y 78 + 2t.
 */
fun templateOf(rx: Int, ry: Int): Pair<Int, String>? = (0..4).firstNotNullOfOrNull { t ->
    when {
        ry in 30 + 6 * t until 34 + 6 * t -> t to "normal"
        ry == 66 + 2 * t || ry == 67 + 2 * t -> t to "puzzle"
        rx == 1 && (ry == 78 + 2 * t || ry == 79 + 2 * t) -> t to "start"
        rx == 3 && ry == 78 + 2 * t -> t to "boss"
        else -> null
    }
}

/** Theme [t]'s template squares the export holds (rs601_cache.py squares <theme>). */
fun themeSquares(dir: Path, t: Int): List<Pair<Int, Int>> = (0..11).flatMap { rx -> (30..87).map { ry -> rx to ry } }
    .filter { (rx, ry) -> templateOf(rx, ry)?.first == t && Pieces.exists(dir.resolve("map/${(rx shl 8) or ry}.locs.dat")) }

/**
 * One loc in each theme (Frozen, Abandoned, Furnished, Occult, Warped; -1 where a theme has none) and the [count] - 1
 * after each, for what no template square places (a fan server's theme tables, DungeonConstants): the exit ladder; the
 * plain, guardian and boss doors; the 64 key doors; each skill door closed and opened (the members' six have no
 * Frozen look); ten tiers of ore, tree and herb, each with its spent state; the locked and opened chest; then, from
 * Abandoned's start rooms, the cooking range with each tier's branches in it and lit.
 */
class Themed(val ids: IntArray, val count: Int = 1)
val THEMED_LOCS: List<Themed> = listOf(
    Themed(intArrayOf(49696, 49698, 49700, 53748, 55484)),
    Themed(intArrayOf(50342, 50343, 50344, 53948, 55762)), Themed(intArrayOf(50346, 50347, 50348, 53949, 55763)),
    Themed(intArrayOf(50350, 50351, 50352, 53950, 55764)), Themed(intArrayOf(50353, 50417, 50481, 53884, 55675), 64),
    // runed, barred (and opened), rocks, debris, barrier, spirit, barricade (and opened), broken key (and opened), pulley (and opened)
    Themed(intArrayOf(50278, 50279, 50280, 53953, 55741)), Themed(intArrayOf(50272, 50273, 50274, 53951, 55739)),
    Themed(intArrayOf(50275, 50276, 50277, 53952, 55740)), Themed(intArrayOf(50305, 50306, 50307, 53962, 55750)),
    Themed(intArrayOf(50314, 50315, 50316, 53965, 55753)), Themed(intArrayOf(50329, 50330, 50331, 53970, 55758)),
    Themed(intArrayOf(50332, 50333, 50334, 53971, 55759)), Themed(intArrayOf(50317, 50318, 50319, 53966, 55754)),
    Themed(intArrayOf(50320, 50321, 50322, 53967, 55755)), Themed(intArrayOf(50308, 50309, 50310, 53963, 55751)),
    Themed(intArrayOf(50311, 50312, 50313, 53964, 55752)), Themed(intArrayOf(50299, 50300, 50301, 53960, 55748)),
    Themed(intArrayOf(50302, 50303, 50304, 53961, 55749)),
    // the members' doors: agility's locked door (and opened), padlocked (and opened), ramokee exile, liquid lock (and opened), vines, doorframe (and mended)
    Themed(intArrayOf(-1, 50288, 50289, 53956, 55744)), Themed(intArrayOf(-1, 50291, 50292, 53957, 55745)),
    Themed(intArrayOf(-1, 50294, 50295, 53958, 55746)), Themed(intArrayOf(-1, 50297, 50298, 53959, 55747)),
    Themed(intArrayOf(-1, 50327, 50328, 53969, 55757)), Themed(intArrayOf(-1, 50336, 50337, 53972, 55760)),
    Themed(intArrayOf(-1, 50339, 50340, 53973, 55761)), Themed(intArrayOf(-1, 50324, 50325, 53968, 55756)),
    Themed(intArrayOf(-1, 50282, 50283, 53954, 55742)), Themed(intArrayOf(-1, 50285, 50286, 53955, 55743)),
    Themed(intArrayOf(49806, 49786, 49766, 53771, 55514), 20), Themed(intArrayOf(49745, 49725, 49705, 53751, 55494), 20),
    Themed(intArrayOf(49866, 49846, 49826, 53791, 55534), 20),
    Themed(intArrayOf(49345, 49346, 49347, 54407, 32462)), Themed(intArrayOf(49348, 49349, 49350, 54408, 32679)),
    Themed(intArrayOf(49971, 49992, 50013, -1, -1), 21),
)

/**
 * Theme [t]'s twin of each Frozen loc (by its 601 id, or a theme's own where Frozen has none) that differs: the locs
 * Frozen's template squares place, each paired with what the same tile, plane, shape and rotation holds in theme
 * [t]'s square (normal rows 6t on, the rest 2t on; the commonest where several), then [THEMED_LOCS] over them.
 */
fun themeTwins(dir: Path, t: Int): Map<Int, Int> {
    val counts = HashMap<Int, HashMap<Int, Int>>()
    fun locs(rx: Int, ry: Int) = dir.resolve("map/${(rx shl 8) or ry}.locs.dat").takeIf { Pieces.exists(it) }?.let { MapLocs.decode(Pieces.read(it)) }
    for ((rx, ry) in themeSquares(dir, 0)) {
        val ty = ry + if (templateOf(rx, ry)!!.second == "normal") 6 * t else 2 * t
        val there = locs(rx, ty)?.associateBy { listOf(it.plane, it.x, it.y, it.type, it.rotation) } ?: continue
        for (l in locs(rx, ry)!!) there[listOf(l.plane, l.x, l.y, l.type, l.rotation)]?.let { counts.getOrPut(l.id) { HashMap() }.merge(it.id, 1, Int::plus) }
    }
    val pairs = counts.mapValues { (_, c) -> c.maxByOrNull { it.value }!!.key }.filterKeys { it !in SHARED_LOCS }
    val families = THEMED_LOCS.filter { it.ids[t] >= 0 }.flatMap { f -> (0 until f.count).map { f.ids.first { id -> id >= 0 } + it to f.ids[t] + it } }
    return (pairs + families + THEME_STATES.getOrElse(t) { emptyMap() }).filter { it.key != it.value }.toSortedMap()
}

/** Locs every theme's templates place the same (the farming patch and its crops, fires, fishing spots, water, key locks). */
val SHARED_LOCS: Set<Int> = setOf(50076, 49922) + (49923..49932) + (49940..49949) + (50077..50113) + (50208..50271)

/**
 * The puzzles' changed states no template places, each theme's by the step its puzzle's placed locs take from Frozen's
 * (the same name in 601 or 634, checked one by one): Abandoned's lever down, suspicious grooves sprung, crystals and
 * lodestones lit, Fremennik crates filled, pressure plate, sprung trap, the hoardstalker's door open, the strut mended,
 * the flip tiles, the sarcophagus open, the censer filled and lit, the pedestal and pillars of return the flow, its
 * rubble cleared, the keystone bridge, the tightrope, the coloured ferrets' plates, the unhappy ghost's coffin, pot and
 * pillar.
 */
val THEME_STATES: List<Map<Int, Int>> = listOf(
    emptyMap(),
    (listOf(49384, 49525, 49531, 49537, 49555, 49592, 49603, 49612, 49638, 49642, 49510, 49513, 54082, 54098, 54102, 54114, 54122, 54126,
        54134, 54138, 54142, 54190, 54241) + (49468..49502 step 3) + (49474..49501 step 9)).associateWith { it + 1 } +
        (49391..49413 step 2).associateWith { it + 24 } + listOf(54365, 54373, 54381, 54389, 54397).associateWith { it + 2 } +
        listOf(54583, 54589, 54592).associateWith { it - 11 },
    // Furnished's: the next of each family after Abandoned's, the white tile before Frozen's, the unhappy ghost's block
    // after Frozen's; no Furnished simple trap
    (listOf(49384, 49525, 49531, 49537, 49555, 49603, 49612, 49638, 49510, 49513, 54082, 54098, 54102, 54114, 54122, 54126,
        54134, 54138, 54142, 54190, 54241) + (49468..49502 step 3) + (49474..49501 step 9)).associateWith { it + 2 } +
        (49391..49413 step 2).associateWith { it + 48 } + listOf(54365, 54373, 54381, 54389, 54397).associateWith { it + 4 } +
        listOf(54583, 54589, 54592).associateWith { it + 11 } + mapOf(49642 to 49641),
)

/**
 * Abandoned's ids (floors 12-17 and 30-35): models 132000-138999, locs 47000-48999, seqs 13400-13579 (past Warped's:
 * main's Polypore port took 12700-12799), spots 3120-3169 (Polypore took 2900-2949), framesets 3950-4049, framebases 3750-3799, BAS 1920-1969; 601's npcs and objs keep their shifts, 634's
 * take npcs 13100-13199 and objs 21100-21199. The other themes take the next of each: Furnished models 139000-145999,
 * locs 49000-50999, seqs 12900-13059, spots 2970-3019, framesets 4050-4149, bases 3800-3849, BAS 1970-2019, npcs
 * 13200-13299, objs 21200-21299; Occult 146000-152999, 51000-52999, 13060-13229, 3020-3069, 4150-4249, 3850-3899,
 * 2020-2069, 13300-13799, 21300-21399; Warped 153000-159999, 53000-54999, 13230-13399, 3070-3119, 4250-4349,
 * 3900-3949, 2070-2119, 13800-14199, 21400-21499.
 */
val ABANDONED_IDS = DUNGEONEERING_IDS.copy(models = 132000..138999, locs = 47000..48999, seqs = 13400..13579, spots = 3120..3169,
    framesets = 3950..4049, bases = 3750..3799, bass = 1920..1969)
val ABANDONED_634_IDS = ABANDONED_IDS.copy(npcs = 13100..13199, objs = 21100..21199, npcShift = null, objShift = null)

/**
 * Abandoned's npcs: its six bosses (the divine skinweaver of the skeletal horde, the hobgoblin geomancer, the bulwark
 * beast, the unholy cursebearer, Bal'lak the Pummeller and his portal controller, the shadow-forger Ihlakhizan); its
 * monsters (2011 Monsters page: animated pickaxes, earth warriors, hobgoblins, zombies, giant skeletons, dungeon
 * spiders, green dragons, skeletons, hill giants, bats and giant bats); the seeker sentinel and its four spawns, each
 * awake and subdued; the sliding statues' Abandoned look, fixed and pushed.
 */
val ABANDONED_NPCS: List<Int> = (10058..10156) + (10168..10187) + (10236..10245) + (10364..10385) + (10469..10479) + (10496..10506) +
    (10604..10609) + (10629..10693) + (10706..10717) + (10906..10914) + (10933..10941) + (10946..10949) + (10958..10961)

/**
 * The monsters' attack, block and death seqs (a fan server's combat definitions; the green dragon has the frost
 * dragon's, one skeleton): earth warrior, hill giant, giant skeleton, hobgoblin, bat and giant bat, the skeletons by
 * weapon (longsword, shortsword, unarmed, warhammer, ranged, magic), the zombies, the animated pickaxe. Then every seq
 * of the bosses' own skeletons their BAS does not name: the geomancer's (a hobgoblin's), the bulwark beast's, the
 * cursebearer's and Ihlakhizan's (Bal'lak shares To'Kash's).
 */
val ABANDONED_SEQS: List<Int> = (listOf(403, 4652, 4651, 4653, 5485, 5489, 5514, 2958, 4915, 4916, 4917, 4918,
    5499, 5487, 12632, 9398, 9402, 5491, 5571, 5574, 5575, 5581, 185, 186, 188) +
    (12403..12410) + (12986..12992) + listOf(12997) + (12998..13007) + (13057..13064) + listOf(13169, 13170, 13171, 13172, 13175, 13176) +
    listOf(13415, 13416, 13639, 13678) + (13696..13707) + (13015..13019) + listOf(13025, 13029, 13030, 13033, 13528)).distinct()

/**
 * Their spots: the ranged skeleton's skull, the magic skeleton's cast and shot, the ranged zombie's shot; the bosses'
 * (the fan server's boss scripts name them): the bulwark beast's stomp, breath and sparks, Ihlakhizan's acid, beam,
 * glow and shadow, the cursebearer's rot and cast, the skinweaver's heal, Bal'lak's fumes, the geomancer's prayer
 * drain and its shot.
 */
val ABANDONED_SPOTS: List<Int> = listOf(2267, 2268, 1650, 1651, 1832, 2394, 2395, 2396, 2397, 2400, 2370, 2371, 2374, 2375, 2376,
    2377, 2378, 2600, 2440, 2441, 2443, 2445, 2588, 2147, 2367, 2368, 2369)

fun abandoned(dir: Path): List<Rs575Port> =
    themeSquares(dir, 1).map { (x, y) -> Rs575Region((x shl 8) or y, ABANDONED_IDS, note = "Daemonheim template square ${x}_$y") } +
    abandonedLocs(dir).filter { Pieces.exists(dir.resolve("loc/$it.dat")) }.map { Rs575Loc(it, ABANDONED_IDS, note = "Abandoned") } +
    ABANDONED_NPCS.map { Rs575Npc(it, ABANDONED_IDS) } + ABANDONED_SEQS.map { Rs575Seq(it, ABANDONED_IDS) } +
    ABANDONED_SPOTS.map { Rs575Spot(it, ABANDONED_IDS) }

/** Abandoned's locs: each twin of a Frozen loc, and the boss rooms' (the tunnels blocked, the rock without its pickaxe). */
fun abandonedLocs(dir: Path): List<Int> = (themeTwins(dir, 1).values + THEMED_LOCS.filter { it.ids[1] >= 0 }.flatMap { f -> (0 until f.count).map { f.ids[1] + it } } +
    (49286..49305)).distinct().sorted()

/** Those of them only 634 has (exported under rs601/634). */
fun abandoned634(dir: Path): List<Rs575Port> =
    abandonedLocs(dir).filter { !Pieces.exists(dir.resolve("loc/$it.dat")) }.map { Rs575Loc(it, ABANDONED_IDS, note = "Abandoned (634)") }

/** Writes data/dungeoneering/themes.txt: each theme's twin of a Frozen loc ([themeTwins]), as the server names them. */
fun themesMap(dir: Path, data: Path, themes: IntRange, dryRun: Boolean) {
    val text = "# Dungeoneering's themed locs: Frozen's 601 id (a theme's own where Frozen has none), the theme (1 Abandoned, 2 Furnished,\n" +
        "# 3 Occult, 4 Warped), its 601 id (634's where 601 lacks it). Written by the cache tool (Rs601.kt).\n" +
        themes.flatMap { t -> themeTwins(dir, t).map { "${it.key} $t ${it.value}\n" } }.joinToString("")
    val file = data.resolve("themes.txt")
    if (Files.exists(file) && Files.readString(file) == text) return
    println("601 theme map: ${if (dryRun) "would change" else "changed"}")
    if (!dryRun) Files.writeString(file, text)
}

// ---- Furnished (floors 18-29) ----

val FURNISHED_IDS = DUNGEONEERING_IDS.copy(models = 139000..145999, locs = 49000..50999, seqs = 12900..13059, spots = 2970..3019,
    framesets = 4050..4149, bases = 3800..3849, bass = 1970..2019)

/**
 * Furnished's npcs: its six bosses (Night-gazer Khighorahk in both forms, Sagittare, Rammernaut, Stomp and its spent
 * form, Lexicus Runewright and his tomes, Har'Lakk the Riftsplitter); its monsters (2011 Monsters page: guard dogs,
 * brutes, iron dragons; the spiders and bats are Abandoned's too); the Slayer monsters of every theme from Abandoned
 * on (the 2011 page's Slayer table: crawling hand to soulgazer, with the nechryael's death spawn); the sleeping guards;
 * and the puzzle npcs' Abandoned and Furnished looks 601 has (the second and third of each set, as the sliding
 * statues'): Furnished's sliding statues, follow the leader's statues and broken statues, the monolith, the stone
 * weapon statues.
 */
val FURNISHED_NPCS: List<Int> = (9725..9911) + (10694..10705) + (10726..10735) + (10776..10781) + (10797..10814) + (10915..10932) +
    (10950..10953) + (10962..10965) + listOf(10967, 10968, 10970, 10971, 10973, 10974, 10976, 10977, 10979, 10980) +
    listOf(11037, 11038, 11040, 11041, 11043, 11044, 11046, 11047, 11049, 11050, 11052, 11053)

/**
 * The monsters' attack, block and death seqs (the overworld kin's, or by length among the skeleton's own where it has
 * none): guard dog, the other dragons' (the iron dragon, whose they were taken for, has its own skeleton: [DRAGON_SEQS]), crawling hand, cave crawler, cave slime, pyrefiend, night
 * spider, jelly, spiritual guardian, nechryael and death spawn; the seeker's and soulgazer's, the edimmu's, the
 * sleeping guard's and brute's and the tomes' skeletons whole. Then every seq of the bosses' own skeletons their BAS
 * does not name: Night-gazer's, Rammernaut's, Stomp's, Lexicus's, Sagittare's (a man's: its shots and teleport; 13271 and 13276
 * are build 650's, 601's own with his bow's sounds) and
 * Har'Lakk's (To'Kash's skeleton).
 */
val FURNISHED_SEQS: List<Int> = (listOf(6562, 6563, 6564, 13151, 13153, 13154, 9125, 9126, 9127, 266, 267, 265, 1789, 1792, 8080, 8084,
    8078, 5319, 5320, 5321, 8569, 8570, 8571, 390, 387, 4200, 9487, 9488, 9489, 1540, 9460) +
    (13767..13775) + (13731..13739) + (13057..13064) + (13476..13484) + (13418..13434) + (13696..13707) + (13445..13461) +
    (13465..13472) + listOf(13499, 13500, 13270, 13271, 13276, 8939, 8941) + (13761..13763)).distinct()

/**
 * Their spots (the fan server's boss scripts name them): Night-gazer's shot, hit and smash, Stomp's falling rock, throw
 * and spit, Lexicus's teleport, shots and exploding books, Sagittare's shots, binds and arrow rain, Har'Lakk's shot
 * and his three portals' rain (its two seqs, 13690 and 13780, are 634's: 601's own, with the sound of each ball's fall).
 */
val FURNISHED_SPOTS: List<Int> = listOf(2385, 2386, 2390, 2391) + (2400..2407) + listOf(1576, 1577) + (2408..2410) + (2421..2426) +
    (2532..2542) + (2579..2586)

fun furnished(dir: Path): List<Rs575Port> =
    themeSquares(dir, 2).map { (x, y) -> Rs575Region((x shl 8) or y, FURNISHED_IDS, note = "Daemonheim template square ${x}_$y") } +
    furnishedLocs(dir).filter { Pieces.exists(dir.resolve("loc/$it.dat")) }.map { Rs575Loc(it, FURNISHED_IDS, note = "Furnished") } +
    FURNISHED_NPCS.map { Rs575Npc(it, FURNISHED_IDS) } + FURNISHED_SEQS.map { Rs575Seq(it, FURNISHED_IDS) } +
    FURNISHED_SPOTS.map { Rs575Spot(it, FURNISHED_IDS) }

/**
 * Furnished's locs: each twin of a Frozen loc, and the boss rooms' (Night-gazer's pillar unlit and lit, Stomp's fallen
 * debris, shadows and lodestones idle, charging and powered, Lexicus's bookcases).
 */
fun furnishedLocs(dir: Path): List<Int> = (themeTwins(dir, 2).values + THEMED_LOCS.filter { it.ids[2] >= 0 }.flatMap { f -> (0 until f.count).map { f.ids[2] + it } } +
    (49265..49282) + listOf(51099, 51601, 51647)).distinct().sorted()

/** Those of them only 634 has (exported under rs601/634). */
fun furnished634(dir: Path): List<Rs575Port> =
    furnishedLocs(dir).filter { !Pieces.exists(dir.resolve("loc/$it.dat")) }.map { Rs575Loc(it, FURNISHED_IDS, note = "Furnished (634)") }

// ---- Occult (floors 36-47) ----

/**
 * Occult's ids: models 146000-152999, locs 51000-52999, seqs 13060-13229, spots 3020-3069, framesets 4150-4249, bases
 * 3850-3899, BAS 2020-2069; 634's npcs 13300-13799 (its bosses come in 15 level steps, the runebound behemoth's in
 * eight prayer looks of each: 383 npcs, so Warped's take 13800-14199) and objs 21300-21399.
 */
val OCCULT_IDS = DUNGEONEERING_IDS.copy(models = 146000..152999, locs = 51000..52999, seqs = 13060..13229, spots = 3020..3069,
    framesets = 4150..4249, bases = 3850..3899, bass = 2020..2069)
val OCCULT_634_IDS = OCCULT_IDS.copy(npcs = 13300..13799, objs = 21300..21399, npcShift = null, objShift = null)

/**
 * Occult's monsters 601 has (2011 Monsters page, its Occult column): hellhounds, necromancers, lesser, greater and black
 * demons, animated books, fire giants, red dragons and ghosts (the skeletons, zombies, spiders, bats and the Slayer
 * creatures are Abandoned's and Furnished's).
 */
val OCCULT_NPCS: List<Int> = (10188..10206) + (10492..10495) + (10718..10725) + (10744..10761) + (10815..10830)

/**
 * Its bosses, which only 634 has, each at every level step: the gravecreeper, the necrolord and his skeletal minions,
 * the runebound behemoth in its eight prayer looks (none, each protection, each pair, all three), Yk'Lagor the
 * Thunderous and his mysterious mages, Flesh-Spoiler Haasghenahk in both forms and his spawn, the skeletal trio
 * (warrior, sorcerer and archer, each in three protection looks); and the monolith's Occult look (the other puzzle
 * npcs' Occult looks are 634's with Furnished's or Abandoned's models, or Frozen's: content's Dg.npc). The gravecreeper's two
 * lowest steps (levels 150 and 174) are 634's npcs 532 and 533, ids it took back from older npcs; they come last so the
 * others keep their ids.
 */
val OCCULT_NPCS_634: List<Int> = (11708..11984) + (11999..12088) + listOf(12175, 12176, 532, 533)

/**
 * The monsters' attack, block and death seqs 601 has (the overworld kin's on the same skeleton: skel.py): hellhound,
 * demons, fire giant (the hill giant's skeleton: its own attack, block and death), both ghosts.
 */
val OCCULT_SEQS: List<Int> = listOf(6581, 6578, 6576, 64, 65, 67, 4666, 4665, 4668, 5540, 5541, 5542, 5532, 5533, 5534)

/**
 * The bosses' seqs only 634 has: every seq of each boss's own skeleton near its BAS's that the BAS does not name (the fan
 * server's boss scripts name most): the gravecreeper's, the necrolord's cast, the runebound behemoth's, Yk'Lagor's
 * and a player's pull towards him, Flesh-Spoiler's both forms' and his spawn's.
 */
val OCCULT_SEQS_634: List<Int> = listOf(14500, 14501, 14503, 14504, 14506, 14507, 14509, 14209) + (14422..14430) +
    (14369..14380) + (14382..14385) + listOf(14388, 14390, 14392, 14393, 14395, 14396, 14398, 14412, 14416, 14417, 14418,
    14442, 14443, 14450, 14525) + listOf(14463, 14466, 14467, 14468, 14469, 14471, 14472) + (14474..14478) +
    listOf(14481, 14482, 14483, 14484, 14485, 14487)

/** Spots 601 has: the runebound behemoth's shots and hits, the necrolord's summoning shot and its burst, a blessed tomb's light. */
val OCCULT_SPOTS: List<Int> = listOf(2414, 2417, 2399, 2590, 2394, 2395, 2396, 2320)

/**
 * Spots only 634 has (the fan server's boss scripts name them): the gravecreeper's axe, plinths and tombs; the
 * necrolord's cast, shot and hit; the runebound behemoth's charge; Yk'Lagor's pull, quake, magic and hit, the mages'
 * beam; Flesh-Spoiler's pulse and burst; the animated book's shot; the coloured bookcases' four books in flight.
 */
val OCCULT_SPOTS_634: List<Int> = listOf(2751, 2752, 2753, 2716, 2721, 2726, 2769, 2770, 2771, 2767, 2768, 2776, 2754, 2733,
    2755, 2704, 2775, 2765, 2731) + (2756..2763)

fun occult(dir: Path): List<Rs575Port> =
    themeSquares(dir, 3).map { (x, y) -> Rs575Region((x shl 8) or y, OCCULT_IDS, note = "Daemonheim template square ${x}_$y") } +
    occultLocs(dir).filter { Pieces.exists(dir.resolve("loc/$it.dat")) }.map { Rs575Loc(it, OCCULT_IDS, note = "Occult") } +
    OCCULT_NPCS.map { Rs575Npc(it, OCCULT_IDS) } + OCCULT_SEQS.map { Rs575Seq(it, OCCULT_IDS) } +
    OCCULT_SPOTS.map { Rs575Spot(it, OCCULT_IDS) }

/**
 * Occult's locs: each twin of a Frozen loc, and the boss rooms' the templates don't place: the runebound behemoth's
 * three crystals spent, the gravecreeper's tombs and plinths lit.
 */
fun occultLocs(dir: Path): List<Int> = (themeTwins(dir, 3).values + THEMED_LOCS.filter { it.ids[3] >= 0 }.flatMap { f -> (0 until f.count).map { f.ids[3] + it } } +
    (53980..53982) + (54439..54458)).distinct().sorted()

/** Those of them only 634 has, its bosses and their seqs and spots, and the prayer head icons with 634's three pairs. */
fun occult634(dir: Path): List<Rs575Port> =
    occultLocs(dir).filter { !Pieces.exists(dir.resolve("loc/$it.dat")) }.map { Rs575Loc(it, OCCULT_IDS, note = "Occult (634)") } +
    OCCULT_NPCS_634.map { Rs575Npc(it, OCCULT_634_IDS) } + OCCULT_SEQS_634.map { Rs575Seq(it, OCCULT_IDS) } +
    OCCULT_SPOTS_634.map { Rs575Spot(it, OCCULT_IDS) } + Rs575Sprite(440, same = 0..11, note = "headicons_prayer: 575's 21 (Curses575) and the behemoth's pairs")

// ---- Warped (floors 48-60) ----

/**
 * Warped's ids: models 153000-159999, locs 53000-54999, seqs 13230-13399, spots 3070-3119, framesets 4250-4349, bases
 * 3900-3949, BAS 2070-2119; 634's npcs 13800-14399 (its bosses come in 15 level steps, World-gorger's with three kinds
 * of eye in each: 534 npcs) and objs 21400-21499.
 */
val WARPED_IDS = DUNGEONEERING_IDS.copy(models = 153000..159999, locs = 53000..54999, seqs = 13230..13399, spots = 3070..3119,
    framesets = 4250..4349, bases = 3900..3949, bass = 2070..2119)
val WARPED_634_IDS = WARPED_IDS.copy(npcs = 13800..14399, objs = 21400..21499, npcShift = null, objShift = null)

/**
 * Warped's monsters 601 has (2011 Monsters page, its Warped column): black dragons and ankous (the skeletons, zombies,
 * demons, animated books and pickaxes, spiders, bats and the Slayer creatures are the other themes').
 */
val WARPED_NPCS: List<Int> = (10219..10224) + (10736..10743)

/**
 * What only 634 has: its bosses at every level step (World-gorger Shukarhazh with his famished warrior-, ranger- and
 * mage-eyes and engorged eye, Warped Gulega, Kal'Ger the Warmonger in each of his forms, the warped sphere and the warped
 * bosses and portal controller of his last stand, Dreadnaut, Blink and her decoys, the Hope devourer); its own monsters
 * (reborn mages and the warriors they raise, Warped's giant rats, guard dogs and brutes); the puzzle npcs' Warped looks (sliding
 * statues, follow the leader's and broken statues, sliding blocks, monolith).
 */
val WARPED_NPCS_634: List<Int> = (12436..12900) + (12903..12920) + (12922..12972)

/** The reborn mage's and warrior's attack, block and death seqs (their skeleton's, near their BAS's; 601 has them alike). */
val WARPED_SEQS: List<Int> = listOf(11111, 11112, 11113, 11116, 11117, 11120)

fun warped(dir: Path): List<Rs575Port> =
    themeSquares(dir, 4).map { (x, y) -> Rs575Region((x shl 8) or y, WARPED_IDS, note = "Daemonheim template square ${x}_$y") } +
    warpedLocs(dir).filter { it !in WARPED_LOCS_634 && Pieces.exists(dir.resolve("loc/$it.dat")) }.map { Rs575Loc(it, WARPED_IDS, note = "Warped") } +
    WARPED_NPCS.map { Rs575Npc(it, WARPED_IDS) } + WARPED_SEQS.map { Rs575Seq(it, WARPED_IDS) }

/** Warped's locs: each twin of a Frozen loc. */
fun warpedLocs(dir: Path): List<Int> =
    (themeTwins(dir, 4).values + THEMED_LOCS.filter { it.ids[4] >= 0 }.flatMap { f -> (0 until f.count).map { f.ids[4] + it } }).distinct().sorted()

/** Blink's pillars raised (634's: no square places them; a player raises a sunken one in the fight). */
val BLINK_RAISED_634 = listOf(32184, 32196, 32202)

/**
 * The locs Warped's squares place under ids 601 has as something else (most nameless in 601: 634 gave its new rooms'
 * locs 601's unused ids), so ported from 634: its boss rooms' (Blink's pillars, sunken and raised, World-gorger's walls,
 * the chests), and its twins of the puzzles' locs. The two of them the other themes' squares place too (50569, 51928)
 * stay 601's, as those rooms have them.
 */
val WARPED_LOCS_634: Set<Int> = (listOf(32160, 32161, 32162, 32164, 32165, 32166, 32167, 32168, 32173, 32175, 32195, 32201, 32231,
    32232, 32254, 32276, 32277, 32296, 32331, 32352, 32357, 32370, 32406, 32462, 32679, 33364, 33607, 33609, 33617, 33619, 33624,
    33631, 33634, 33637, 33654, 33674, 33675, 33712, 33713, 33785, 33787, 33812, 33826, 33831, 33840, 33862, 33882, 33911, 33914,
    33921, 34269, 34317, 34865, 34866, 35232, 35246, 35247, 35248, 35264) + (35266..35273) + listOf(35281, 35293, 35302, 35312,
    35347, 35348, 35853, 35858, 35863, 35864, 35874, 35907, 35909, 35912, 35918, 36418, 37197, 37199, 37201, 37202, 37204, 37220,
    37254, 37255, 37257, 37261, 37264, 37265, 37316, 37320, 38857, 39478, 39522, 39526, 39843, 39844, 39847, 39853, 39854, 39856,
    39857, 39858, 39863, 39864, 39865, 39872, 39887, 39888, 39889, 39893, 39894, 39895, 39899, 39900, 39901, 39902, 39904, 39905,
    39906, 39908, 39909, 39910, 39911, 39948, 39951, 39956, 39959, 39964, 39965, 39968, 39970, 39989, 40004, 40103, 40150, 40159,
    40171) + BLINK_RAISED_634).toSet()

/**
 * The bosses' seqs only 634 has: every seq of each boss's own skeleton near its BAS's that the BAS does not name
 * (skel.py; the fan server's boss scripts name most): the Hope devourer's, Warped Gulega's, Kal'Ger's (his five weapon
 * swaps, flight and leap, and his throw, 14537), Dreadnaut's, Blink's (and his human vanish, 12310), World-gorger's,
 * the famished eyes' and the warped sphere's; and Warped's giant rat's (a skeleton of its own), and its brute's swings,
 * block and death (634's own of 601's 13060-13062, on 634's brute: 601's are on 601's).
 */
val WARPED_SEQS_634: List<Int> = (14857..14861) + (14455..14460) + listOf(15000, 15001, 15003, 15004, 15007) + (14924..14928) + (14961..14965) +
    listOf(14968, 14969, 14971, 14995, 14996, 15027, 14537) + (14973..14980) + listOf(14982) +
    listOf(14939, 14940, 14945, 14946, 14949, 14951) + (14953..14956) + listOf(14994, 14997, 12310) + (14889..14910) +
    listOf(14914, 14915, 14916, 14917, 14919) + (13489..13492) + (13060..13062)

/** Spots only 634 has (the fan server's boss scripts name them): the six bosses' shots, hits and charges. */
val WARPED_SPOTS_634: List<Int> = listOf(2844, 2845, 2846, 2848) + (2849..2852) + (2853..2859) + (2865..2870) + listOf(2873, 2874, 2875, 2878) + (2880..2886)

/** Those of them only 634 has, its npcs, and its bosses' seqs and spots. */
fun warped634(dir: Path): List<Rs575Port> =
    (warpedLocs(dir).filter { it in WARPED_LOCS_634 || !Pieces.exists(dir.resolve("loc/$it.dat")) } + BLINK_RAISED_634).map { Rs575Loc(it, WARPED_IDS, note = "Warped (634)") } +
    WARPED_NPCS_634.map { Rs575Npc(it, WARPED_634_IDS) } + WARPED_SEQS_634.map { Rs575Seq(it, WARPED_IDS) } +
    WARPED_SPOTS_634.map { Rs575Spot(it, WARPED_IDS) }
