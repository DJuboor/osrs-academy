package academy.cache

/*
 * The Polypore Dungeon (28 November 2011) from build 699 (OpenRS2 cache 1610, 21 January 2012; Rs699.kt reads it):
 * its seven creatures, each with its neem-oiled twin (699's next npc id, "weakened slightly"), the polypore stick, staff
 * and spores, neem drupes and oil, the Gorajian mushroom, the flakes, the mycelium webs and the nine flake armour pieces
 * with their degraded looks, the staff's spell, and the dungeon's four map squares whole (18775 its resource dungeon), at their own coordinates
 * (x 4608-4735, y 5376-5631, empty in 530's map).
 * Ids: npcs 12900-13099 (699's n is ours n - 1700), objs 20900-21099 (699's o is ours o - 1500), models 130000-131999,
 * locs 45500-45999, seqs 12700-12799 (699's s is ours s - 2747), spots 2900-2949, framesets 3900-3949, framebases
 * 3700-3749, BAS 1900-1919. The locs the server's content names are at fixed ids, 45900 on ([POLYPORE_LOCS]).
 */
private val POLYPORE_IDS = Rs575Ids(models = 130000..131999, locs = 45500..45999, npcs = 12900..13099, objs = 20900..21099,
    seqs = 12700..12799, spots = 2900..2949, framesets = 3900..3949, bases = 3700..3749, npcShift = -1700, objShift = -1500,
    bass = 1900..1919, keepFaceColour = true)

/** 699's seq [s] at its fixed id (s - 2747), so the server names it whatever pulls it in first. */
private fun seq(s: Int, note: String) = Rs575Seq(s, POLYPORE_IDS, id = s - 2747, note = note)

private fun npc(n: Int, note: String) = Rs575Npc(n, POLYPORE_IDS, note = note)

private fun obj(o: Int, note: String) = Rs575Obj(o, POLYPORE_IDS, note = note)

/** The staff's spell and the creatures' spores and spells, in 699's order. */
private val POLYPORE_SPOTS = listOf(2032, 2034, 2035, 2036, 2038, 2039, 2056, 2110, 2111, 2112, 2129, 2152, 2153, 2154, 2155, 2171, 2174, 2175, 2176,
    2177, 2179)

/**
 * 699 loc -> our fixed id: the dungeon's steps out, vines, gaps and the resource dungeon's entrance; each neem drupe vine
 * full and picked bare (699's multis 45846 and 64125 show the bare one, so the map places the full one: [Rs575Region.swap]);
 * and the cave entrance on the River Salve's island with its 2011 dressing, which object_overrides.json places on 530's
 * square 13620 (699's square has no key on OpenRS2: the placements are build 711's, cache 298, the nearest with one).
 */
val POLYPORE_LOCS = linkedMapOf(
    63094 to 45900, 64294 to 45901, 64295 to 45902, 64359 to 45903, 64360 to 45904, 64361 to 45905, 64362 to 45906,
    64118 to 45907, 64124 to 45908, 64126 to 45909, 64132 to 45910, 64291 to 45911,
    63093 to 45912, 63102 to 45913, 63105 to 45914, 63197 to 45915, 43070 to 45916, 57541 to 45917, 58208 to 45918,
    58490 to 45919, 59052 to 45920, 59269 to 45921, 59294 to 45922,
)

val POLYPORE_699: List<Rs575Port> = listOf(
    // seqs first, so a BAS or spot that names one takes its fixed id
    seq(15447, "Polypore staff: its glow (spot 2032's)"), seq(15448, "Polypore staff: cast"),
    seq(15449, "Polypore staff: spell, cast (spot)"), seq(15450, "Polypore staff: spell, flying (spot)"), seq(15451, "Polypore staff: spell, hit (spot)"),
    // the player's (530's skeleton, base 0), told apart in the viewer: the gap's leap and its landing, the oil's sprinkle
    seq(15458, "Polypore gap: leap"), seq(15459, "Polypore gap: landing"), seq(15520, "Neem oil: sprinkle"),
    *(15462..15518).map { seq(it, "a creature's (Polypore699.kt's npcs)") }.toTypedArray(),
    *POLYPORE_SPOTS.mapIndexed { i, s -> Rs575Spot(s, POLYPORE_IDS, id = 2900 + i, note = "699 spot $s") }.toTypedArray(),
    npc(14688, "Grifolapine"), npc(14689, "Grifolapine (neem-oiled)"),
    npc(14690, "Fungal mage"), npc(14691, "Fungal mage (neem-oiled)"),
    npc(14692, "Fungal rodent"), npc(14693, "Fungal rodent (neem-oiled)"),
    npc(14694, "Infested axe"), npc(14695, "Infested axe (neem-oiled)"),
    npc(14696, "Ganodermic beast"), npc(14697, "Ganodermic beast (neem-oiled)"),
    npc(14698, "Ganodermic runt"), npc(14699, "Ganodermic runt (neem-oiled)"),
    npc(14700, "Grifolaroo"), npc(14701, "Grifolaroo (neem-oiled)"),
    npc(14620, "Merchant (Polypore Dungeon Supplies)"), npc(14681, "Ramokee Skinweaver"),
    obj(22444, "Neem oil"), obj(22445, "Neem drupe"), obj(22446, "Gorajian mushroom"), obj(22448, "Polypore spore"),
    obj(22449, "Fungal flake"), obj(22450, "Grifolic flake"), obj(22451, "Ganodermic flake"),
    obj(22452, "Mycelium visor web"), obj(22454, "Mycelium leggings web"), obj(22456, "Mycelium poncho web"),
    *listOf("Fungal", "Grifolic", "Ganodermic").withIndex().flatMap { (k, kind) ->
        listOf("visor", "leggings", "poncho").withIndex().flatMap { (j, part) ->
            val o = 22458 + 12 * k + 4 * j
            listOf(obj(o, "$kind $part"), obj(o + 2, "$kind $part (degraded)"), obj(o + 3, "$kind $part (degraded, half spent)"))
        }
    }.toTypedArray(),
    obj(22494, "Polypore staff"), obj(22496, "Polypore staff (degraded)"), obj(22497, "Polypore staff (degraded, half spent)"),
    obj(22498, "Polypore stick"),
    Rs575Obj(20266, POLYPORE_IDS, id = 21000, note = "Accursed ashes: the fungal magi's every drop"), Rs575Obj(20267, POLYPORE_IDS, id = 21001, note = "Accursed ashes (noted)"),
    *POLYPORE_LOCS.map { (l, id) -> Rs575Loc(l, POLYPORE_IDS, id = id, note = "the Polypore Dungeon (Polypore699.kt)") }.toTypedArray(),
    *listOf(18516, 18517, 18773, 18775).map {
        Rs575Region(it, POLYPORE_IDS, swap = mapOf(45846 to 64118, 64125 to 64126), note = "the Polypore Dungeon")
    }.toTypedArray(),
    // the way there on foot ("head north from the Duel Arena bank and cross the bridge onto the little island", the
    // update's page): 699's River Salve west bank and bridge merged into ours, with build 712's placements on them
    // (699's squares have no key; rs699_cache.py part)
    *listOf(13363 to (3374..3391 to 3280..3327), 13619 to (3392..3401 to 3320..3327), 13620 to (3392..3396 to 3328..3331)).map { (r, rect) ->
        Rs575Region(r, POLYPORE_IDS, rects = listOf(rect), sameTextures = true, note = "the Salve's west bank and bridge to the Polypore island")
    }.toTypedArray(),
)

/**
 * The dungeon's unlocks in the skill guides (Script.kt), worded as the rows before them: Slayer's monsters (988, sub-menu
 * 1), Agility's dungeon shortcuts (1008, 1: the gap), Crafting's armour (1000, 1: the flake armour, its levels and XP from
 * January 2012's pages), Magic's staves (996, 5) and Farming's special plants (1014, 7: the staff grown on a stick).
 * Dungeoneering's guide (601's, 3355) has no resource-dungeon list, so its floors (0) take the resource dungeon at 82.
 * Each row's icon is one its sub-menu doesn't show yet: Script.kt leaves out a row whose obj is there already.
 */
val POLYPORE_GUIDE_ROWS: List<GuideRow> = listOf(
    GuideRow(988, 1, 82, 20950, "Grifolaroo", "grifolaroos", tail = " in the Polypore Dungeon."),
    GuideRow(988, 1, 88, 20948, "Grifolapine", "grifolapines", tail = " in the Polypore Dungeon."),
    GuideRow(988, 1, 95, 20951, "Ganodermic beast", "ganodermic runts and beasts", tail = " in the Polypore Dungeon."),
    GuideRow(1008, 1, 73, 6514, "Polypore Dungeon gap jumps", "Polypore Dungeon gap jumps", lead = "You can now manage the "),
    GuideRow(996, 5, 80, 20994, "Members: Polypore staff", "polypore staff"),
    GuideRow(1014, 7, 80, 20994, "Polypore staff", "polypore staves", lead = "You can now grow ", tail = " from polypore sticks and spores."),
    GuideRow(3355, 0, 82, 20946, "Polypore resource dungeon", "Polypore resource dungeon", lead = "You can now enter the ", tail = ", deep in the Polypore Dungeon."),
) + listOf("Fungal" to intArrayOf(3, 12, 21), "Grifolic" to intArrayOf(65, 72, 78), "Ganodermic" to intArrayOf(86, 92, 98)).withIndex()
    .flatMap { (k, kind) -> listOf("visor" to "visors", "leggings" to "leggings", "poncho" to "ponchos").withIndex().map { (j, part) ->
        GuideRow(1000, 1, kind.second[j], 20958 + 12 * k + 4 * j, "Members: ${kind.first} ${part.first}", "${kind.first.lowercase()} ${part.second}")
    } }
