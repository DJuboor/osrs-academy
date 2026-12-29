package academy.cache

/**
 * December 2009's Herblore and Fishing top end from 575 (content: content.skill.herblore.Extremes,
 * content.area.livingrock): the extreme potions and super prayer, rocktail and cavefish, living minerals, the Living
 * Rock Caverns' creatures and fishing shoals, its mineral deposits, the rope down from the Dwarven Mine and the hollow it hangs in, and the
 * caverns' four map squares whole. Ids: objs 16500-16549 (the notes take the first free after the fixed ones), npcs 8950-8969,
 * locs 62000-62199, models 69000-69499, seqs 11800-11849, spots 2450-2469, framesets 3410-3424, framebases 3310-3324,
 * BAS 1600-1606.
 */
private val LRC_IDS = Rs575Ids(models = 69000..69499, locs = 62000..62199, npcs = 8950..8969, objs = 16500..16549, seqs = 11800..11849,
    spots = 2450..2469, framesets = 3410..3424, bases = 3310..3324, keepFaceColour = true)

private fun obj(rs575: Int, id: Int, note: String) = Rs575Obj(rs575, LRC_IDS, id = id, note = note)

val LIVING_ROCK_575: List<Rs575Port> = listOf(
    obj(15263, 16524, "Living minerals"),
    obj(15264, 16525, "Raw cavefish"), obj(15266, 16526, "Cavefish"), obj(15268, 16527, "Burnt cavefish"),
    obj(15270, 16528, "Raw rocktail"), obj(15272, 16529, "Rocktail"), obj(15274, 16530, "Burnt rocktail"),
    // the caverns' creatures, their remains and the shoals
    Rs575Npc(8832, LRC_IDS, id = 8950, bas = 1600, note = "Living rock protector"),
    Rs575Npc(8833, LRC_IDS, id = 8951, bas = 1601, note = "Living rock striker"),
    Rs575Npc(8834, LRC_IDS, id = 8952, bas = 1602, note = "Living rock patriarch"),
    Rs575Npc(8837, LRC_IDS, id = 8953, bas = 1603, note = "Living rock remains (a protector's)"),
    Rs575Npc(8838, LRC_IDS, id = 8954, bas = 1603, note = "Living rock remains (a striker's)"),
    Rs575Npc(8839, LRC_IDS, id = 8955, bas = 1603, note = "Living rock remains (the patriarch's)"),
    Rs575Npc(8840, LRC_IDS, id = 8956, bas = 1604, note = "Rock critter"),
    Rs575Npc(8841, LRC_IDS, id = 8957, bas = 1605, note = "Cavefish shoal"),
    Rs575Npc(8842, LRC_IDS, id = 8958, bas = 1606, note = "Rocktail shoal"),
    // their fights, which no definition names (forced priority 5-7 the swings and blocks, 10 the deaths), and the
    // striker's thrown rock
    Rs575Seq(12196, LRC_IDS, id = 11830, note = "Living rock protector: attack"),
    Rs575Seq(12194, LRC_IDS, id = 11831, note = "Living rock protector (and patriarch): block"),
    Rs575Seq(12199, LRC_IDS, id = 11832, note = "Living rock protector (and patriarch): death"),
    Rs575Seq(12204, LRC_IDS, id = 11833, note = "Living rock striker: melee"),
    Rs575Seq(12205, LRC_IDS, id = 11834, note = "Living rock striker: throw"),
    Rs575Seq(12201, LRC_IDS, id = 11835, note = "Living rock striker: block"),
    Rs575Seq(12206, LRC_IDS, id = 11836, note = "Living rock striker: death"),
    Rs575Seq(12208, LRC_IDS, id = 11837, note = "Living rock patriarch: attack"),
    Rs575Spot(2139, LRC_IDS, id = 2450, note = "Living rock striker: thrown rock"),
    // the deposits as they stand mineable (575's map draws them collapsed; ours places these, and the server collapses
    // them for a while), and the rope down from the Dwarven Mine, which the server spawns over the map's own at 3012,9831 (LivingRock.ROPE_DOWN_AT),
    // which has no option
    Rs575Loc(5999, LRC_IDS, id = 62000, note = "Mineral deposit (concentrated coal)"),
    Rs575Loc(45076, LRC_IDS, id = 62001, note = "Mineral deposit (concentrated gold)"),
    Rs575Loc(45077, LRC_IDS, id = 62002, options = listOf("Climb"), note = "Rope (the Dwarven Mine's, down; 575 gives it no option)"),
    // the map's own, at fixed ids for the server: the deposits collapsed, the rope up, the pulley lift, Farli
    Rs575Loc(5990, LRC_IDS, id = 62003, note = "Collapsed mineral deposit (coal)"),
    Rs575Loc(45075, LRC_IDS, id = 62004, note = "Collapsed mineral deposit (gold)"),
    Rs575Loc(45078, LRC_IDS, id = 62005, note = "Rope (up to the Dwarven Mine)"),
    Rs575Loc(45079, LRC_IDS, id = 62006, note = "Pulley lift"),
    Rs575Loc(45091, LRC_IDS, id = 62007, note = "Farli"),
    // the caverns: x 3584-3711, y 5056-5183, empty in 530's map; a square with no environment of its own takes the
    // Dwarven Mine's
    *listOf(14415, 14416, 14671, 14672).map {
        Rs575Region(it, LRC_IDS, environment = 12185, swap = mapOf(5990 to 5999, 45075 to 45076), note = "the Living Rock Caverns")
    }.toTypedArray(),
    // the way down: the Dwarven Mine's west wall as 575 dug it out for the caverns, 530's mine to the east of it as it is
    Rs575Region(12185, LRC_IDS, rects = listOf(3008..3019 to 9816..9855), note = "the hollow in the Dwarven Mine's west wall"),
    Rs575Region(11929, LRC_IDS, rects = listOf(3000..3007 to 9816..9841), note = "the hollow's west side"),
)
