package content.quest.templeatsenntisten

import core.game.world.map.Location

/**
 * The quest's ids: objs and npcs from build 575 (server/tools/cache/src/Quests575B.kt), the temple's and Ghorrock's locs
 * as that file pins them. Tiles are the maps' own (the temple is 575's square 12633, Ghorrock's dungeon is build 619's
 * 11681, its fortress 11581); the ones marked "placed by eye" have no source and were chosen on the map.
 */
object TempleIds {
    // objs
    const val BARROWS_ICON = 16368
    const val HEAT_GLOBE = 16369
    const val IMPERFECT_GLOBE = 16370
    const val RELIC = 16371
    const val FROSTENHORN = 16372
    const val RUINED_BACKPACK = 16373
    const val LETTER = 16374
    const val XP_LAMP = 16375
    const val COMBAT_LAMP = 16376
    const val HYMNAL = 16377
    const val CERTIFICATE = 16378
    const val DIGSITE_PENDANT_5 = 11194
    const val ROPE = 954
    const val HAMMER = 2347
    const val LAW = 563
    const val AIR = 556
    const val ASHES = 592

    // npcs
    const val ASSASSIN = 8850
    const val NABANIK = 8851
    const val AZZANADRA = 8852
    const val ICE_DEMON = 8853
    const val WATERFIEND = 8854
    const val ICEFIEND = 8855
    const val WATERFIEND_134 = 8856
    const val ZAROS = 8857
    const val MONK_OF_ZAMORAK = 8858
    const val WORKMAN = 8864
    const val TERRY = 619
    const val STRANGE_OLD_MAN = 2024
    const val HIGH_PRIEST = 216
    const val DARK_MAGE = 2262
    const val ALI_DESERT = 8900
    const val ALI_NARDAH = 8901

    // the Dig Site and the temple under it (12633)
    const val WINCH = 2351                                              // the west winch, the walkthrough's
    val TEMPLE_ARRIVAL: Location = Location.create(3178, 5730, 0)      // beside the rope up (2353 at 3177,5730)
    val WINCH_TOP: Location = Location.create(3354, 3417, 0)           // where the rope up leaves you
    const val ALTAR = 59200
    val ALTAR_AT: Location = Location.create(3181, 5705, 0)
    val ALTAR_FRONT: Location = Location.create(3181, 5707, 0)
    const val PORTAL = 59238
    const val TEMPLE_REGION = 12633
    val NABANIK_AT: Location = Location.create(3352, 3331, 0)          // the Exam Centre's courtyard
    val AZZANADRA_AT: Location = Location.create(3181, 5711, 0)       // before the altar
    val ASSASSIN_AT: Location = Location.create(3356, 3419, 0)        // by the west winch (placed by eye)
    val WORKMEN_AT = listOf(Location.create(3174, 5712, 0), Location.create(3188, 5712, 0), Location.create(3172, 5716, 0))
    val STRANGE_OLD_MAN_AT: Location = Location.create(3565, 3289, 0)  // the Barrows' mounds
    val PORT_SARIM: Location = Location.create(3048, 3234, 0)         // the Entrana boat's landing (Ships)

    // Ghorrock: the fortress (11581)
    const val ENTRANCE_ICE = 60448          // multiloc on 5860: Squeeze-past at 2
    val ENTRANCE_ICE_AT: Location = Location.create(2937, 3923, 0)
    const val ENTRANCE_PEDESTAL = 60452     // multiloc on 5860: Place-globe at 1, Take/Telegrab-globe at 2
    const val VB_ENTRANCE = 5860
    const val GLOBE_HOLDER = 60465          // multiloc on 5861: 0 smashed, 1 globe in, 2+ thawed
    const val SMASHED_PEDESTAL = 60466
    const val VB_HOLDER = 5861
    const val HORN_TABLE = 60442            // multiloc on 5862: the Frostenhorn back on its table
    const val VB_HORN = 5862
    const val FORT_TRAPDOOR = 60461
    val FORT_TRAPDOOR_OUT: Location = Location.create(2913, 3942, 0)
    val DOORS = intArrayOf(60443, 60444, 60445) // fused by rust
    const val STAIRS_WEST_UP = 60458
    const val STAIRS_EAST_UP = 60459
    const val STAIRS_DOWN = 60460
    const val DAMAGED_WALL_EAST = 60454
    const val DAMAGED_WALL_WEST = 60453
    val RAMPARTS = intArrayOf(60455, 60456, 60457)

    // Ghorrock: the dungeon (11681), plane 1 the upper floor, plane 0 the lower
    const val DUNGEON_REGION = 11681
    const val DUNGEON_STAIRS = 61091
    val DUNGEON_ARRIVAL: Location = Location.create(2908, 10353, 1)
    const val TRAPDOOR_NW = 61093           // upper NW room, down to the lower floor
    const val TRAPDOOR_SE = 61092           // upper SE room, down
    const val LADDER = 61094                // the lower floor's two ladders up
    val NW_DOWN: Location = Location.create(2894, 10353, 0)
    val NW_UP: Location = Location.create(2894, 10353, 1)
    val SE_DOWN: Location = Location.create(2929, 10318, 0)
    val SE_UP: Location = Location.create(2929, 10318, 1)
    val ICE_DEMON_AT: Location = Location.create(2912, 10320, 1)       // the upper south room (placed by eye)
    const val FLOOR_GLOBE = 61085           // multiloc on 5864, placed in the lower west room
    val FLOOR_GLOBE_AT: Location = Location.create(2898, 10340, 0)     // placed by eye
    const val VB_FLOOR_GLOBE = 5864
    const val PIPE = 61086                  // the alcove's pipe, its far end over the south-east pedestal
    const val PIPE_WITH_GLOBE = 61190
    val PIPE_AT: Location = Location.create(2927, 10325, 0)
    const val CRATE = 60467
    val RUNE_CRATE_AT: Location = Location.create(2900, 10339, 0)
    val HAMMER_CRATE_AT: Location = Location.create(2928, 10327, 0)
    const val PEDESTAL_MIN = 61100          // 61100-61109: empty; 61180-61189 the same with a globe on
    const val RADIANT_MIN = 61180
}
