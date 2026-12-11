package academy.cache

/**
 * Missing My Mummy and The Tale of the Muspah from 575 (content: quest/missingmymummy, quest/taleofthemuspah). The
 * quests' own locs, npcs and objs are ported first into fixed ids, so the content names them by number (its ids file
 * lists the same numbers); the map squares after them take their other locs and every model, seq and frame by
 * allocation. Locs 60000-60999, models 64600-65199, npcs 8900-8924 then 8820-8849, objs 16331-16352, BAS 1560-1569,
 * BAS 1580, seqs 11700-11789, spots 2404-2424, framesets 3300-3359, framebases 3200-3249. 575's Erjolfs 7464-7467 (poses
 * on render animations of their own) are left out: the content plays their seqs on 7462.
 *
 * 575's multilocs and multinpcs switch on 575's varbits, which 530 lacks: the porter places their shown child, and
 * the content swaps locs and npcs itself.
 */
private val Q_IDS = Rs575Ids(models = 64600..65199, locs = 60000..60999, npcs = 8900..8924, objs = 16331..16389,
    seqs = 11700..11789, spots = 2404..2424, framesets = 3300..3359, bases = 3200..3249)

/** 575 loc ids in the order they take 60000 upward. */
val QUESTS_575A_LOCS: List<Int> = listOf(
    // The Tale of the Muspah: the caves east of Rellekka (575 squares 13654 before the bridge, 13910 after it)
    42793, 42794, 42795, 42799, 42800, 42801, 42802, 42803, 42804, 42805, 42806, 42807, 42879, 42880,
    *(42808..42843).toList().toTypedArray(), // the ice around the frozen creature, melted pillar by pillar
    *(42844..42849).toList().toTypedArray(), // flat rocks
    42850, 42851, 42852, 42853, // the sand pile and the crumbling statue
    42855, 42856, 42857, 42858, 42859, // the fallen log, the canoe, the ritual site's cavern
    42862, 42863, 42865, 42866, 42868, 42869, 42875, 42876, // sapphire rocks (the multiloc children)
    42877, 42878, 42891, 42892, // the floating bridge, the caves' exits
    // Missing My Mummy: the Uzer mastaba (575 squares 13871 outside, 5965 upper, 5963 lower, 6219 the scarabs' pit)
    43014, 42922, 42923, 42924, 42925, 42928, 42930, 42931, 42932,
    42935, 42936, 42937, 42938, 42939, 42940, 42941, 42942, // the floor puzzle's tiles and raised blocks
    *(42953..42991).toList().toTypedArray(), // the burial chamber: sarcophagus, goods, shelves, statues, sconces
    *(42992..43002).toList().toTypedArray(), // skeletons to rummage
    43031, 43032, 43033, // odd markings (the wall trap)
)

/** 575 npc ids in the order they take 8900-8924, then 8820-8849. */
val QUESTS_575A_NPCS: List<Int> = listOf(
    7447, 7469, 7448, 7449, 7450, 7451, 7452, 7453, 7455, 7456, 7458, 7462, 7463, // Ali the Wise, Jhallan, rafts, Muspah, historian, Erjolf
    7497, 7498, 7500, 7501, // the golem guard, the golem's remains, small scarabs
    7470, 7471, 7472, 7473, 7474, // the Pharaoh Queen (8917-8921, which The Curse of Arrav names too)
    7475, 7476, 7477, 7479, 7480, // Tumeken's shadow, levels 41 to 72
    *(7481..7496).toList().toTypedArray(), 7502, 7503, // skeleton and bandit looters, small scarabs
)

/** 575 obj ids in the order they take 16331 upward. */
val QUESTS_575A_OBJS: List<Int> = listOf(14735, 14736, 14739, *(14796..14813).toList().toTypedArray(), 14815)

/** 575 varbits of the multilocs kept whole (the statue's and the log's), as ours. */
val QUESTS_575A_VARBITS = mapOf(6074 to 5828, 6075 to 5829)

/** Locs of the ritual site's squares (11324, 11581) that The Curse of Arrav's and The Temple at Senntisten's code names, pinned to its ids. */
private val Q_PINNED = listOf(
    44208 to 60555, 44209 to 60556, 44210 to 60557, 44211 to 60558, 44212 to 60559, 44214 to 60560, 44253 to 60565, 44254 to 60566,
    47123 to 60442, 47127 to 60443, 47128 to 60444, 47129 to 60445, 47130 to 60448, 47133 to 60452, 47137 to 60453, 47138 to 60454,
    47139 to 60455, 47140 to 60456, 47141 to 60457, 47142 to 60458, 47143 to 60459, 47144 to 60460, 47160 to 60461, 47196 to 60465,
    47201 to 60466, 47202 to 60467,
)

fun quests575aNpcId(i: Int) = if (i < 25) 8900 + i else 8820 + (i - 25)

/** The render animations (575 BAS -> ours) 530 has none like. */
private val Q_BAS = mapOf(117 to 1560, 406 to 1561, 405 to 1562, 407 to 1563, 419 to 1564, 426 to 1565, 425 to 1566, 424 to 1567, 165 to 1568, 4 to 1569, 71 to 1580)

/** Each npc's 575 BAS, read off its definition, for [Q_BAS]. */
private fun basOf(npc: Int): Int? = when (npc) {
    7447, 7469 -> 117; in 7448..7451 -> 406; 7452, 7453 -> 405; 7455 -> 407; 7458 -> 419; 7462, 7463 -> 165
    in 7475..7480 -> 426; in 7481..7491 -> 71; 7497 -> 425; in 7500..7503 -> 424; else -> 4
}

val QUESTS_575A: List<Rs575Port> = buildList {
    QUESTS_575A_LOCS.forEachIndexed { i, l -> add(Rs575Loc(l, Q_IDS, id = 60000 + i)) }
    QUESTS_575A_NPCS.forEachIndexed { i, n -> add(Rs575Npc(n, Q_IDS, id = quests575aNpcId(i), bas = Q_BAS[basOf(n)])) }
    QUESTS_575A_OBJS.forEachIndexed { i, o -> add(Rs575Obj(o, Q_IDS, id = 16331 + i)) }
    add(Rs575Obj(14816, Q_IDS, id = 16379)) // Pot of grain, numbered after Quests575B's objs
    for ((l, id) in Q_PINNED) add(Rs575Loc(l, Q_IDS, id = id))
    add(Rs575Loc(42885, Q_IDS, id = 60990)) // the sand pile and statue, on 5828
    add(Rs575Loc(42886, Q_IDS, id = 60991)) // the fallen log and canoe, on 5829
    add(Rs575Loc(42765, Q_IDS, id = 60992)) // the waterfall by the caves' mouth, which the ice wyrms' cave moves a tile north
    for ((region, note) in listOf(
        13871 to "the Uzer mastaba, outside", 5965 to "the mastaba's upper level", 5963 to "the mastaba's tomb level",
        6219 to "the scarabs' pit under the mastaba", 13654 to "the Muspah's caves", 13910 to "the Muspah's caves, bridged",
        11325 to "the coast below the ritual site", 11581 to "the Mahjarrat ritual site", 11324 to "the snow south of the ritual site",
        11425 to "the caverns under the ritual site",
    )) add(Rs575Region(region, Q_IDS, note = note))
    // 575 cut the mountain path north-east of Rellekka up to the caves' mouth (its Cave opening, 2737,3729); 530's
    // square is solid rock there, which left the mouth out of reach
    add(Rs575Region(10810, Q_IDS, rects = listOf(2734..2741 to 3725..3732), note = "the path up to the Muspah's cave mouth"))
}
