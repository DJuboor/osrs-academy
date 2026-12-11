package content.quest.taleofthemuspah

/** The Tale of the Muspah's own ids: 575's locs, npcs and objs as server/tools/cache/src/Quests575A.kt numbers them. */
object MuspahIds {
    // locs
    const val CAVE_OPENING = 60000          // the surface mouth north-east of Rellekka (575's 42793)
    const val INNER_OPENING_SOUTH = 60001   // 42794: between the stream and the pool chamber
    const val INNER_OPENING_NORTH = 60002   // 42795
    const val BLOCKED_STREAM = 60003        // 42799 Unblock-stream
    const val MOUND_EAST = 60004            // 42800 Block-stream
    const val MOUND_WEST = 60005            // 42801
    const val MOUND_SOUTH = 60006           // 42802
    const val DRIFTWOOD_PILE = 60007        // 42803 Take
    const val ICE_BLOCK = 60008             // 42804 (no option)
    const val ICE_BLOCK_LOOK = 60009        // 42805 Look-at
    const val ICE_BLOCK_BORE = 60010        // 42806 Bore-sapphires
    const val ICE_BLOCK_ENCHANT = 60011     // 42807 Enchant-sapphires
    const val ICE_BLOCK_MELT = 60012        // 42879: the block melting away (seq 11580)
    const val ICE_PILLAR_FIRST = 60014      // 42808..42843: nine a side, north, east, south, west
    const val FLAT_ROCK_FIRST = 60050       // 42844..42849 Jump
    const val FLAT_ROCK_LAST = 60055
    const val SAND_PILE_DIG = 60057         // 42851 Dig-sand (the multiloc's child at 1)
    const val CRUMBLING_STATUE = 60059      // 42853 (the child at 3)
    const val FALLEN_LOG_CARVE = 60061      // 42856 Make-canoe
    const val CANOE_THERE = 60062           // 42857 Travel (on the hunting area's coast)
    const val CANOE_BACK = 60063            // 42858 Travel (at the ritual site)
    const val CAVERN = 60064                // 42859 Enter: the caverns under the ritual site
    val SAPPHIRE_ROCKS = intArrayOf(60065, 60067, 60069)  // 42862, 42865, 42868 Mine
    val EMPTY_ROCKS = intArrayOf(60066, 60068, 60070)     // 42863, 42866, 42869
    const val BRIDGE_A = 60073              // 42877 Cross
    const val BRIDGE_B = 60074              // 42878 Cross
    const val LEAVE_CAVE = 60075            // 42891 Leave-cave
    const val CAVERN_EXIT = 60076           // 42892 Exit
    /** 575's 42885 and 42886, multilocs on varbits [TaleOfTheMuspah.VARBIT_STATUE] and [TaleOfTheMuspah.VARBIT_LOG]. */
    const val SAND_PILE = 60990
    const val FALLEN_LOG = 60991
    /** 575's 42765, the entry cave's waterfall: no options, so the map flags it without the server storing it. */
    const val WATERFALL = 60992
    /** Where the server places them: the desert east of the mining camp, and the hunting area's west coast. */
    val SAND_PILE_AT: core.game.world.map.Location = core.game.world.map.Location.create(3368, 3034, 0)
    val FALLEN_LOG_AT: core.game.world.map.Location = core.game.world.map.Location.create(2691, 3792, 0)

    // npcs
    const val ALI_THE_WISE = 8900           // beside the statue
    const val ALI_THE_WISE_NARDAH = 8901
    const val JHALLAN = 8902
    const val JHALLAN_BORE = 8903
    const val JHALLAN_ENCHANT = 8904
    const val JHALLAN_LARGE = 8905
    const val FIRE_RAFT = 8906
    const val FIRE_RAFT_LIT = 8907
    const val MUSPAH = 8908                 // Talk-to
    const val MUSPAH_FROZEN = 8909
    const val NATURAL_HISTORIAN = 8910
    const val ERJOLF = 8911
    const val ERJOLF_COAST = 8912

    // objs
    const val DRIFTWOOD = 16331
    const val FIRE_RAFT_ITEM = 16332
    const val MUSPAH_TAIL = 16333
}
