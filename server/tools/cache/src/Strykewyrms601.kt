package academy.cache

/**
 * February 2010's strykewyrms and the full slayer helmet from 601 (content: content.skill.slayer.Strykewyrms and FullSlayerHelmet): the three
 * wyrms and their mounds, their fights and effects, the hexcrest, the focus sight and the full slayer helmet (plain,
 * enchanted, charged), and the ice wyrms' cave (square 53_88). Ids: objs 16550-16589 (the notes take the first free after
 * the fixed ones), npcs 8970-8999, models 69500-69999, locs 63600-63699, seqs 11850-11879, spots
 * 2470-2499, framesets 3425-3439, framebases 3325-3339, BAS 1607-1608.
 */
private val WYRM_IDS = Rs575Ids(models = 69500..69999, locs = 63600..63699, npcs = 8970..8999, objs = 16550..16589, seqs = 11850..11879,
    spots = 2470..2499, framesets = 3425..3439, bases = 3325..3339, keepFaceColour = true)

/** 601's Feldip squares that 530 lacks: their own locs and models, the wyrms' seq and animation ranges. */
private val FELDIP_IDS = WYRM_IDS.copy(models = 120000..121499, locs = 61700..61899)

val STRYKEWYRMS_601: List<Rs575Port> = listOf(
    Rs575Obj(15488, WYRM_IDS, id = 16550, note = "Hexcrest"),
    Rs575Obj(15490, WYRM_IDS, id = 16551, note = "Focus sight"),
    Rs575Obj(15492, WYRM_IDS, id = 16552, note = "Full slayer helmet"),
    Rs575Obj(15496, WYRM_IDS, id = 16553, note = "Full slayer helmet (e)"),
    Rs575Obj(15497, WYRM_IDS, id = 16554, note = "Full slayer helmet (charged)"),
    // the Slayer guide's icons for the three (Edits.kt's GUIDE_ROWS), at the range's end so the notes keep their ids
    Rs575Obj(15498, WYRM_IDS, id = 16587, note = "Desert strykewyrm (skill guide icon)"),
    Rs575Obj(15499, WYRM_IDS, id = 16588, note = "Jungle strykewyrm (skill guide icon)"),
    Rs575Obj(15500, WYRM_IDS, id = 16589, note = "Ice strykewyrm (skill guide icon)"),
    // each wyrm stands in for its mound (the mound's id + 1), one skeleton for both
    Rs575Npc(9462, WYRM_IDS, id = 8970, bas = 1608, note = "Mound (ice strykewyrm)"),
    Rs575Npc(9463, WYRM_IDS, id = 8971, bas = 1607, note = "Ice strykewyrm"),
    Rs575Npc(9464, WYRM_IDS, id = 8972, bas = 1608, note = "Mound (desert strykewyrm)"),
    Rs575Npc(9465, WYRM_IDS, id = 8973, bas = 1607, note = "Desert strykewyrm"),
    Rs575Npc(9466, WYRM_IDS, id = 8974, bas = 1608, note = "Mound (jungle strykewyrm)"),
    Rs575Npc(9467, WYRM_IDS, id = 8975, bas = 1607, note = "Jungle strykewyrm"),
    // their fights, which no definition names; the swing, block and death as the 2010-era servers' combat lists have
    // them, the rest by forced priority and length (and those servers' scripts)
    Rs575Seq(12791, WYRM_IDS, id = 11850, note = "Strykewyrm: melee"),
    Rs575Seq(12792, WYRM_IDS, id = 11851, note = "Strykewyrm: block"),
    Rs575Seq(12793, WYRM_IDS, id = 11852, note = "Strykewyrm: death"),
    Rs575Seq(12794, WYRM_IDS, id = 11853, note = "Strykewyrm: spell or shot"),
    Rs575Seq(12795, WYRM_IDS, id = 11854, note = "Strykewyrm: bursts out of the ground"),
    Rs575Seq(12796, WYRM_IDS, id = 11855, note = "Strykewyrm: burrows"),
    Rs575Spot(2309, WYRM_IDS, id = 2470, note = "Jungle strykewyrm: poisoning bite"),
    Rs575Spot(2310, WYRM_IDS, id = 2471, note = "Desert strykewyrm: shot"),
    Rs575Spot(2311, WYRM_IDS, id = 2472, note = "Desert strykewyrm: sand burst"),
    Rs575Spot(2312, WYRM_IDS, id = 2473, note = "Jungle strykewyrm: spell"),
    Rs575Spot(2313, WYRM_IDS, id = 2474, note = "Jungle strykewyrm: spell's hit"),
    Rs575Spot(2314, WYRM_IDS, id = 2475, note = "Ice strykewyrm: spell"),
    Rs575Spot(2315, WYRM_IDS, id = 2476, note = "Ice strykewyrm: spell's hit"),
    // the ice strykewyrms' cave: 601's cave mouth in the Muspah's entry cave (the server places it in that quest's copy
    // once the quest is done), the archway back, and the cave itself, x 3392-3455, y 5632-5695, empty in 530's map; its
    // environment is the Muspah's caves'
    Rs575Loc(48188, WYRM_IDS, id = 63600, note = "Cave (into the ice strykewyrms' cave)"),
    Rs575Loc(48189, WYRM_IDS, id = 63601, note = "Archway (back to the Muspah's caves)"),
    Rs575Region(13656, WYRM_IDS, environment = 13654, note = "the ice strykewyrms' cave"),
    // the desert wyrms' ground east of Al Kharid, x 3328-3391, y 3136-3199: 601 opened it (530 blocks 1,204 tiles of it,
    // the twelve spawns among them) and redressed it; the rest of the square is 530's. Its one way in is the stile in
    // 601's fence along x 3328, from the east side of Al Kharid (content.skill.agility.StileShortcut); its id is fixed
    // for that handler, at the range's end so the square's other locs keep theirs
    Rs575Loc(48208, WYRM_IDS, id = 63699, note = "Stile (into the desert strykewyrms' ground)"),
    Rs575Region(13361, WYRM_IDS, environment = 13361, replaces = true, note = "the desert strykewyrms' ground"),
    // the jungle wyrms' ground in the Feldip Hills, x 2432-2495, y 2880-2943: 601's jungle, which opened 509 tiles and
    // replanted it (530's trees stand on five of the fourteen spawns)
    Rs575Region(9773, WYRM_IDS, environment = 9773, replaces = true, note = "the jungle strykewyrms' ground"),
    // and its south-west, x 2368-2431, y 2816-2879 (592's fourteenth jungle spawn stands there), with the sea north of
    // it: squares 530 has not at all; their seqs and animation ids share the wyrms' ranges
    Rs575Region(9516, FELDIP_IDS, environment = 9772, note = "the Feldip Hills' south-west"),
    Rs575Region(9517, FELDIP_IDS, environment = 9772, note = "the sea north of it"),
)
