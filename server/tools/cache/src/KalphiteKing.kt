package academy.cache

import academy.cache.FlatModel.Companion.hsl
import academy.cache.FlatModel.Companion.light

/*
 * The Kalphite King (RuneScape's 2013 boss, content.boss.kalphiteking, whose ids mirror these) and his places: the
 * Exiled Kalphite Hive's spike in the desert south of the Jaldraocht Pyramid, the hive's tunnel and the King's lair.
 * The King, the marauder, the spire over the hive's mouth, the burrows and the King's tunnel are RuneScape 2013's own
 * (OpenRS2's cache 465, build 788: models/rs2013_<model>.dat, their animations rs2013/seq<id>/), the guardian too; the
 * lesser spikes and the hive's spikes are 530's or built for it (FlatModel, models/kk_*.dat); the Kalphite Lair's two planes copied as the hive and the lair.
 * The hive's worker, soldier and paragon are 2013's own too (npcs 16700, 16703, 16704).
 * Ids: npcs 8800-8807, models 54540-54556, 54561-54562, 54600-54605, 54607 and 123990-123993, seqs 11400-11450 (frame
 * groups 3000-3050, framebases 3000-3001), render animations 1520-1521 and 1523-1524, spotanims 2250-2256, locs 44800-44809 and 44817, map
 * squares 7714-7715.
 */

private fun chitin(texture: Int, colour: Int): Int = if (texture == 68) hsl(2, 5, 18) else hsl(3, 6, 25)

val KING_FLAT_MODELS = listOf(
    FlatModel(54540, 694, colour = ::chitin), // chitin spike, tall pair
    FlatModel(54541, 693, colour = ::chitin), // chitin spike
    FlatModel(54542, 1791, colour = ::chitin), // chitin spikes, a cluster
    // spotanim models: the Queen's magic orb (24601) and its impact (16940) in goo green, wild-magic violet and aura red
    FlatModel(54550, 24601, opaque = false) { _, c -> hsl(18, 6, 30 + light(c) / 3) },
    FlatModel(54551, 16940, opaque = false) { _, c -> if (c == 0) hsl(18, 6, 20) else hsl(18, 6, 34 + light(c) / 3) },
    FlatModel(54552, 24601, opaque = false) { _, c -> hsl(50, 7, 36 + light(c) / 3) },
    FlatModel(54553, 16940, opaque = false) { _, c -> if (c == 0) hsl(50, 7, 20) else hsl(50, 7, 40 + light(c) / 3) },
    FlatModel(54555, 16940, opaque = false) { _, c -> if (c == 0) hsl(0, 7, 20) else hsl(0, 7, 34 + light(c) / 3) },
)

/** The King's stances: 2013's npcs 16697 (melee), 16699 (ranged) and 16698 (magic), their wings recoloured by stance. */
private val WINGS = listOf(39836, 39883, 39886, 39890)
private val KING = listOf(54600, 54601)

val KING_NPCS = listOf(
    NewNpc(8800, from = 1160, name = "Kalphite King", level = 2500, scale = 100, recolour = WINGS.zip(listOf(11194, 11229, 11244, 11258)).toMap(),
        options = listOf(null, "Attack", null, null, null), look = NpcLook(KING, size = 5, bas = 1520)), // melee stance, yellow wings
    NewNpc(8801, from = 1160, name = "Kalphite King", level = 2500, scale = 100, recolour = WINGS.zip(listOf(21434, 21469, 21484, 21498)).toMap(),
        options = listOf(null, "Attack", null, null, null), look = NpcLook(KING, size = 5, bas = 1520)), // ranged stance, green wings
    NewNpc(8802, from = 1160, name = "Kalphite King", level = 2500, scale = 100, recolour = emptyMap(),
        options = listOf(null, "Attack", null, null, null), look = NpcLook(KING, size = 5, bas = 1520)), // magic stance, blue wings
    NewNpc(8803, from = 1154, name = "Exiled kalphite marauder", level = 96, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(54602), size = 4, bas = 1521)),
    NewNpc(8804, from = 1155, name = "Exiled kalphite guardian", level = 141, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(54607), size = 4, bas = 1521)), // 2013's guardian (16705) shares the marauder's stance (2803)
    // the hive's own: 2013's worker (16700, stance 2801), soldier (16703) and paragon (16704, both stance 2800)
    NewNpc(8805, from = 1154, name = "Exiled kalphite worker", level = 62, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(123990, 123991), size = 1, bas = 1523)),
    NewNpc(8806, from = 1154, name = "Exiled kalphite soldier", level = 69, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(123992), size = 3, bas = 1524)),
    NewNpc(8807, from = 1154, name = "Exiled kalphite paragon", level = 69, scale = 100, recolour = emptyMap(), options = listOf(null, "Attack", null, null, null),
        look = NpcLook(listOf(123993), size = 3, bas = 1524)),
)

/** 2013's seqs on the King's framebase (3727) and on the exiles' (3726), in id order. */
val KING_SEQS_2013 = listOf(19435, 19445, 19446, 19447, 19448, 19449, 19450, 19451, 19452, 19453, 19454, 19455, 19457, 19458, 19459, 19460,
    19461, 19462, 19464, 19480, 19483, 19485, 19491, 19493, 19495)
val EXILE_SEQS_2013 = listOf(19437, 19438, 19439, 19440, 19441, 19442, 19443, 19444, 19469, 19470, 19471, 19472, 19473, 19474, 19475, 19476,
    19477, 19478, 19479, 19486, 19487, 19488, 19489, 19490, 19492, 19494)
val KING_ANIMS = rs2013Anims(11400, 3000, KING_SEQS_2013) + rs2013Anims(11425, 3001, EXILE_SEQS_2013)

/** 530's seq for a 2013 one of the King's or the exiles'. */
fun kingSeq(rs2013: Int): Int = KING_ANIMS.first { it.osrs == rs2013 }.seq

/**
 * Their stances: the King's (2013's render animation 2804: stand 19445, walk 19491), the marauder's (2803: 19478, 19488),
 * the worker's (2801: 19476, 19490), the soldier's and the paragon's (2800: 19437, 19489).
 */
val KING_BAS = listOf(
    NewBas(1520, stand = kingSeq(19445), walk = kingSeq(19491)),
    NewBas(1521, stand = kingSeq(19478), walk = kingSeq(19488)),
    NewBas(1523, stand = kingSeq(19476), walk = kingSeq(19490)),
    NewBas(1524, stand = kingSeq(19437), walk = kingSeq(19489)),
)

private val NO_OPTIONS = listOf<String?>(null, null, null, null, null)

/**
 * RuneScape 2013's models (models/rs2013_*.dat, re-encoded for 530: coordinates a quarter, faces in their own colours): the King (82784 his glow, 82788 him), the marauder
 * (82777) and the guardian (82772), the worker (82783, its legs 82771), the soldier (82779) and the paragon (82774), the spire over the hive's mouth (82734) and a burrow (82738), under the ground only their throats kept, and
 * the hive's tunnel to the King (82732). The desert's lesser spikes, one holed, are built for it (models/kk_*.dat).
 */
val KING_MODELS = listOf(
    NewModel(54600, file = "rs2013_82784.dat"), NewModel(54601, file = "rs2013_82788.dat"), NewModel(54602, file = "rs2013_82777.dat"),
    NewModel(54603, file = "rs2013_82734.dat"), NewModel(54604, file = "rs2013_82738.dat"), NewModel(54605, file = "rs2013_82732.dat"),
    NewModel(54607, file = "rs2013_82772.dat"),
    NewModel(123990, file = "rs2013_82783.dat"), NewModel(123991, file = "rs2013_82771.dat"), NewModel(123992, file = "rs2013_82779.dat"),
    NewModel(123993, file = "rs2013_82774.dat"),
    NewModel(54561, file = "kk_54561.dat"), NewModel(54562, file = "kk_54562.dat"),
)

val KING_LOCS = listOf(
    // the hive's way in: the spire over its cave mouth, on the Kalphite Lair's rock's definition (solid), clickable; 2013's
    // loc 82020, 5 by 5 at 200
    NewLoc(44800, from = 23598, name = "Chitin spike", options = listOf("Enter", null, null, null, null), models = listOf(54603), size = 5,
        scale = 200, interactive = true),
    NewLoc(44801, from = 23598, name = "Chitin spike", options = NO_OPTIONS, models = listOf(54540), scale = 192),
    NewLoc(44802, from = 23598, name = "Chitin spikes", options = NO_OPTIONS, models = listOf(54542), scale = 176),
    NewLoc(44803, from = 23598, name = "Chitin spike", options = NO_OPTIONS, models = listOf(54541), scale = 160),
    // the desert's lesser spikes, one holed, and burrow holes (a gas's definition: walked over)
    NewLoc(44808, from = 23598, name = "Chitin spike", options = NO_OPTIONS, models = listOf(54561)),
    NewLoc(44809, from = 23598, name = "Chitin spike", options = NO_OPTIONS, models = listOf(54562)),
    NewLoc(44817, from = 26578, name = "Burrow", options = NO_OPTIONS, models = listOf(54604), size = 5, recolour = mapOf(36300 to 10048)),
    // the hive's tunnel down to the King, and its ropes back up (the lair's own, 23609, 3829, 3832)
    NewLoc(44804, from = 23609, name = "Tunnel entrance", options = listOf("Enter", null, null, null, null), models = listOf(54605), size = 2, interactive = true),
    NewLoc(44805, from = 3829, name = "Rope", options = listOf("Climb-up", null, null, null, null), models = listOf(1487)),
    NewLoc(44806, from = 3832, name = "Rope", options = listOf("Climb-up", null, null, null, null), models = listOf(1487)),
    // Dig's spikes, bursting from the sand where the King comes up (a gas's definition: walked through)
    NewLoc(44807, from = 26578, name = "Chitin spike", options = NO_OPTIONS, models = listOf(54541), scale = 140),
)

val KING_SPOTS = listOf(
    NewSpot(2250, model = 54550, anim = 6271), // green goo, flying
    NewSpot(2251, model = 54551, anim = 4575, ambient = 40), // green goo, on its target
    NewSpot(2252, model = 54552, anim = 6271, ambient = 40), // a wild magic orb
    NewSpot(2253, model = 54553, anim = 4575, scaleX = 200, scaleY = 200, ambient = 40), // a wild magic orb bursting
    NewSpot(2254, model = 54551, anim = 4575, scaleX = 320, scaleY = 320, ambient = 30), // the green aura (heals from damage taken)
    NewSpot(2255, model = 54555, anim = 4575, scaleX = 320, scaleY = 320, ambient = 30), // the red aura (heals from damage dealt)
)

/** The desert outside: the spike south of the Jaldraocht Pyramid, lesser spikes round it. */
val KING_LOC_ADDITIONS = listOf(
    LocAddition(44800, 0, 3222, 2870),
    LocAddition(44808, 0, 3219, 2873), LocAddition(44808, 0, 3227, 2872, rotation = 1), LocAddition(44808, 0, 3216, 2868, rotation = 2),
    LocAddition(44809, 0, 3225, 2866), LocAddition(44809, 0, 3218, 2865, rotation = 3),
    LocAddition(44808, 0, 3229, 2869), LocAddition(44808, 0, 3217, 2871, rotation = 1),
    LocAddition(44817, 0, 3210, 2864), LocAddition(44817, 0, 3231, 2861),
    // the dungeon icon (the Kalphite Lair's, 2745) under the spike's middle, on the minimap and the world map
    LocAddition(2745, 0, 3224, 2872, type = 22),
)

/**
 * The hive (7714) is the Kalphite Lair's upper plane, its rocks chitin spikes; the lair (7715) its lower one, the Queen's
 * chamber, in pale sand ringed by spikes. Both plane 0, off the world map.
 */
val KING_TEMPLATES = listOf(
    // the way in comes down at the south tunnels' east end (its rope moved there), a short walk north to the King's tunnel
    StyleTemplate(7714, 0, 13972, 2, mapOf(3829 to -1, 23609 to 44804, 23598 to 44801, 23599 to 44802), add = listOf(MapLoc(44805, 0, 46, 6, 10, 0))),
    StyleTemplate(7715, 0, 13972, 0, mapOf(3832 to 44806, 23598 to 44801, 23599 to 44802), underlays = mapOf(14 to 28, 129 to 28, 13 to 68),
        add = listOf(MapLoc(44817, 0, 40, 22, 10, 0))),
)
