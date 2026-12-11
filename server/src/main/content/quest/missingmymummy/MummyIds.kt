package content.quest.missingmymummy

import core.game.world.map.Location

/** Missing My Mummy's own ids: 575's locs, npcs and objs as server/tools/cache/src/Quests575A.kt numbers them. */
object MummyIds {
    // locs: outside and the upper level (575 square 13871 and 5965)
    const val PYRAMID_DOOR = 60077          // 43014 Enter, the mastaba's west side
    const val DECORATED_DOOR = 60078        // 42922 Study
    const val DOORFRAME_RIGHT = 60079       // 42923 Study
    const val DOORFRAME_LEFT = 60080        // 42924 Study
    const val LINTEL = 60081                // 42925 Study
    const val IMPOSING_DOOR = 60082         // 42928 Open
    val SKELETONS = (60133..60143).toList().toIntArray() // 42992-43002 Rummage
    val ODD_MARKINGS = intArrayOf(60144, 60145, 60146)  // 43031-43033 Search
    /** 575's 33303, where the square places it: the way out at the upper level's south end, and up from the tomb level. */
    const val STAIRS_UP = 60214
    /** 575's 33304: down to the tomb level, behind the golem guard. */
    const val STAIRS_DOWN = 60215

    // locs: the tomb level (575 square 5963) and the scarabs' pit (6219)
    const val HOLE_TOMB = 60083             // 42930 Enter: into the scarabs' pit
    const val HOLE_PIT_A = 60084            // 42931
    const val HOLE_PIT_B = 60085            // 42932
    /** The floor puzzle's tiles (Walk-to) and their raised blocks, blue, red, green, yellow. */
    const val TILE_BLUE = 60086
    const val BLOCK_BLUE = 60090
    const val SARCOPHAGUS_EMPTY = 60094     // 42953 Fill
    const val SARCOPHAGUS_BODY = 60095      // 42954 Fill: the body without its hand
    const val SARCOPHAGUS_HAND = 60096      // 42955 Fill: the hand alone
    const val SARCOPHAGUS_FULL = 60097      // 42956
    const val REGAL_CHAIR = 60098
    const val BROKEN_CHAIR = 60099          // Repair
    const val SPICED_WINE = 60100
    const val BROKEN_JUG = 60101            // Replace
    const val POT_OF_GRAIN = 60102
    const val BROKEN_POT = 60103            // Replace
    const val SHELVES_EMPTY = 60104         // Place jar; 60105-60107 hold one to three jars
    const val SHELVES_FULL = 60108
    const val REGAL_TABLE = 60109
    const val BROKEN_TABLE = 60110          // Replace
    const val STATUE_ROUGH = 60111          // 42970 Carve
    const val STATUE_BASE = 60112           // 42971 Create statue
    const val STATUE_BETTER = 60113         // 42972 Carve
    const val USHABTI = 60114               // 42973
    const val AMASCUT = 60115
    const val APMEKEN = 60116
    const val CRONDIS = 60117
    const val HET = 60118
    const val ICTHLARIN = 60119
    const val SCABARAS = 60120
    /** The broken statues, and the deity each is restored to (paired by their models' numbering in 575's cache). */
    val BROKEN_STATUES = mapOf(60121 to CRONDIS, 60122 to AMASCUT, 60123 to HET, 60124 to SCABARAS, 60126 to ICTHLARIN)
    /** 42984, named "Pyramid": Tumeken's own, never broken. */
    const val TUMEKENS_PYRAMID = 60125
    const val TUMEKENS_IMAGE_FLAMING = 60127 // 42986
    const val TUMEKENS_IMAGE = 60128         // 42987 (575's multiloc 43029 shows it first)
    const val SCONCE_LIT = 60131             // 42990
    const val SCONCE = 60132                 // 42991 Light

    // npcs
    const val GOLEM_GUARD = 8913
    const val GOLEMS_REMAINS = 8914
    const val SMALL_SCARAB = 8915
    const val SMALL_SCARAB_2 = 8916
    /** 8917 fully restored, 8918-8921 partly (most to least). */
    const val PHARAOH_QUEEN = 8917
    val PHARAOH_QUEENS = (8917..8921).toList().toIntArray()
    /** Tumeken's shadow at levels 41, 50, 55, 64 and 72. */
    val SHADOWS = intArrayOf(8922, 8923, 8924, 8820, 8821)
    val SKELETON_LOOTERS = (8822..8832).toList().toIntArray()
    val BANDIT_LOOTERS = (8833..8837).toList().toIntArray()
    const val PIT_SCARAB = 8838
    const val PIT_SCARAB_2 = 8839

    // objs
    const val SCROLL_OF_THE_DEAD = 16334
    const val TATTY_BAG = 16335
    const val SHATTERED_AXES = 16336
    const val DEFECTIVE_SPADES = 16337
    const val SUBOPTIMAL_FLASK = 16338
    const val RATION_BOXES = 16339
    const val SUBOPTIMAL_LANTERN = 16340
    const val PYRAMID_JOURNAL = 16341
    /** Spleen (from a skeleton looter), then the three on the tomb level. */
    val CANOPIC_JARS = intArrayOf(16342, 16343, 16344, 16345)
    const val SCROLL_OF_PRAISE = 16346
    const val SENLITENS_MUMMY = 16347
    const val MUMMY_HAND = 16348
    const val MUMMY_NO_HAND = 16349
    const val NAME_PAPYRUS = 16350
    const val COPIED_PAPYRUS = 16351
    const val SPICED_WINE_ITEM = 16352
    const val POT_OF_GRAIN_ITEM = 16379

    private fun at(x: Int, y: Int, z: Int = 0) = Location.create(x, y, z)

    // the world
    val OUTSIDE: Location = at(3491, 3025)
    val PYRAMID_DOOR_AT: Location = at(3492, 3023)
    val UPPER_ARRIVE: Location = at(1500, 4937)
    val STAIRS_OUT_AT: Location = at(1499, 4935)
    val STAIRS_DOWN_AT: Location = at(1482, 4946)
    val BELOW_STAIRS_DOWN: Location = at(1483, 4948)
    val IMPOSING_DOOR_AT: Location = at(1479, 4973)
    val GOLEM_GUARD_AT: Location = at(1482, 4949)
    val GOLEMS_REMAINS_AT: Location = at(1517, 4962)
    /** The skeletons' tiles, as 575 places them, in [SKELETONS] order. */
    val SKELETON_AT = listOf(at(1506, 4945), at(1518, 4964), at(1524, 4963), at(1499, 4958), at(1517, 4980), at(1526, 4981),
        at(1493, 4968), at(1480, 4971), at(1479, 4968), at(1482, 4968), at(1485, 4956))
    val PIT_ARRIVE: Location = at(1549, 4830)
}
