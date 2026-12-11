package content.quest.coldwar

import core.game.world.map.Location

/**
 * Cold War's ids and tiles on this world. NPC and loc ids follow the cache's own order (the 530 cache keeps the
 * quest's 2007 block, 5423 to 5459 and 20990 to 21249, in the same order as OSRS's PENG_ names); every placed id
 * was checked against a tile in server/target/knowledge/dump.json, and the stage-drawn ones against dump.npc and
 * dump.loc's multivar lines.
 */
object ColdWarIds {
    // Varbits (varp 968 and 969), named as RuneLite's gameval names them
    const val VARBIT_HIDE = 3294            // PENG_MULTI_HIDE: 0 snow patch, 1 structure, 2 snowy hide, 3 destroyed
    const val VARBIT_DWARF_FLY = 3296       // PENG_DWARF_FLY: the cannon on the agility course
    const val VARBIT_BALLOON_FLY = 3297     // PENG_BALLOON_FLY: the balloon on the agility course
    const val VARBIT_LARRY_LUMBRIDGE = 3298 // PENG_MULTI_LARRY: Larry in Fred's field
    const val VARBIT_KGP = 3299             // PENG_MULTI_KGP: 1 entrance agent and Noodle, 2 the booth guard has gone
    const val VARBIT_EMOTE_1 = 3300
    const val VARBIT_EMOTE_2 = 3301
    const val VARBIT_EMOTE_3 = 3302
    const val VARBIT_TRANSMOG = 3306        // PENG_TRANSMOG

    // NPCs
    const val LARRY_LUMBRIDGE = 5423        // multi on 3298, shows 5424
    const val LARRY_ZOO = 5424
    const val LARRY_RELLEKKA = 5425
    const val LARRY_ICE = 5426
    const val PENGUIN_SURFACE_MULTI = 5427  // the iceberg's penguins, hidden once the hide is destroyed
    const val PENGUIN_SURFACE = 5428
    const val PENGUIN_OUTPOST = 5429        // Talk-to, inside the outpost
    const val PENGUIN_CUTSCENE = 5430       // no options: what a player in the suit looks like
    const val KGP_GUARD_CUTSCENE = 5431
    const val PAX_CUTSCENE = 5432
    const val PING_PLAYING = 5434
    const val PONG_PLAYING = 5436
    const val PING = 5437
    const val PONG = 5438
    const val KGP_ENTRANCE = 5439           // multi on 3299 = 1, shows 5441
    const val KGP_BOOTH = 5440              // multi on 3299 = 0 or 1, shows 5441
    const val KGP_AGENT = 5441              // the debrief room; and what both multis show
    const val NOODLE_MULTI = 5443           // multi on 3299 = 1, shows 5444
    const val NOODLE = 5444
    const val ZOO_PENGUIN = 5445
    const val SUIT_NPC = 5446               // a wound and released suit, Pick-up
    const val AGILITY_INSTRUCTOR = 5447
    const val ARMY_COMMANDER = 5448
    val DRILLING = intArrayOf(5449, 5450, 5451)
    val ICELORDS = intArrayOf(5452, 5453, 5454, 5455)
    const val ICELORD_RANGED = 5452
    val CRUSHERS = intArrayOf(5456, 5457, 5458, 5459)
    const val THE_THING = 3579               // the 'sheep' in Fred's field
    const val FRED = 758

    // Items
    const val BONGOS = 10592
    const val COWBELLS = 10593
    const val CLOCKWORK_BOOK = 10594
    const val CLOCKWORK_SUIT = 10595
    const val CLOCKWORK_SUIT_WOUND = 10596
    const val REPORT_ARDOUGNE = 10597
    const val REPORT_LUMBRIDGE = 10598
    const val REPORT_FAKE = 10599
    const val KGP_ID = 10600
    const val OAK_PLANK = 8778
    const val MAHOGANY_PLANK = 8782
    const val STEEL_NAILS = 1539
    const val HAMMER = 2347
    const val SPADE = 952
    const val PLANK = 960
    const val SILK = 950
    const val CLOCKWORK = 8792
    const val RAW_COD = 341
    const val RING_OF_CHAROS_A = 6465
    const val SWAMP_TAR = 1939
    const val FEATHER = 314
    const val LEATHER = 1741

    // Scenery
    const val HIDE_MULTI = 21246             // 21179 patch, 21180 structure, 21181 snowy, 21182 destroyed
    val HIDE_FORMS = intArrayOf(21246, 21179, 21180, 21181, 21182)
    const val BOAT_ICE = 21175
    const val BOAT_RELLEKKA = 21176
    val AVALANCHE = intArrayOf(21158, 21159)
    const val CRACK_MULTI = 21245            // 21157 from config 130
    const val CRACK = 21157
    const val ZOO_GATE = 21243
    const val OUTPOST_EXIT = 21171
    const val DEBRIEF_DOOR = 21160
    const val COURSE_CORRIDOR_DOOR = 21164
    const val COURSE_DOOR = 21169
    const val COURSE_RETURN_DOOR = 21170
    const val COURSE_GATE = 21172
    const val BARD_DOOR = 21162
    const val CONTROL_PANEL = 21055
    const val BLAST_DOOR = 21068
    const val BIG_BUTTON = 21086
    const val ICELORD_ROOM_DOOR = 21065
    const val ICELORD_PEN_DOOR = 21167
    const val CHASM = 21035
    const val DAIRY_COW = 8689
    const val ZANARIS_COW = 12111
    val CRAFTING_TABLES_3_4 = intArrayOf(13711, 13712)
    const val TROJAN_PENGUIN = 21010
    const val WAR_TABLE = 20996

    // Agility course
    const val ICE_STEPS = 21095
    const val WATER_STONE = 21120
    val JUMP_STONES = intArrayOf(21126, 21128, 21129, 21130, 21131, 21132, 21133)
    const val ICICLES = 21134
    val ICE = intArrayOf(21148, 21149, 21150, 21151, 21152, 21153, 21154, 21155, 21156)
    val SNOW_JUMPS = intArrayOf(21142, 21143)

    // Animations and graphics (the cache's PENG_ sequence block, 5661 to 5736)
    const val ANIM_HUMAN_INTO_SUIT = 5714
    const val ANIM_PENGUIN_FROM_SUIT = 5717
    const val ANIM_HUMAN_OUT_OF_SUIT = 5716
    const val ANIM_PENGUIN_APPEARS = 5715
    const val ANIM_LARRY_HIDE = 5718
    const val ANIM_BONGO = 5674
    const val ANIM_COWBELL = 5673
    const val ANIM_SWIM_READY = 5688
    const val ANIM_SWIM = 5689
    const val ANIM_JUMP = 5691
    const val ANIM_JUMP_FAIL = 5692
    const val ANIM_ICICLE_WALK = 5701
    const val ANIM_ICICLE_WALK_FAIL = 5702
    const val ANIM_SLIPPERY_WALK = 5703
    const val ANIM_SLIPPERY_FAIL = 5704
    const val ANIM_SLIDE = 5706
    const val ANIM_SLIDE_RUN = 5707
    val ANIM_SLIDE_JUMPS = intArrayOf(5708, 5709, 5710)
    const val ANIM_ICICLE_FALL_FAIL = 5713
    const val ANIM_ICELORD_RANGED = 5725
    const val ANIM_FALL_OVER = 5672
    const val ANIM_DANCE = 866
    const val ANIM_BUILD = 3676
    const val ANIM_DIG = 830
    const val ANIM_STEAL = 881
    const val ANIM_KICKED = 424
    const val GFX_TRANSMOG = 1015
    const val GFX_DETRANSMOG = 1016
    const val GFX_ICICLE_FALL = 1014
    const val GFX_ICELORD_ICICLE = 1017
    const val GFX_SNOW_SHOVEL = 1018
    const val TRAVEL_IFACE = 505
    const val TRAVEL_NORTH = 5735
    const val TRAVEL_SOUTH = 5736
    const val MUSIC_ESPIONAGE = 216

    /** The penguin emote tab (interface 223): component 1 to 8, its emote's animation and name. */
    val EMOTE_ANIMS = intArrayOf(0, 5697, 5694, 5698, 5693, 5696, 5695, 5700, 5699)
    val EMOTE_NAMES = arrayOf("", "Shiver", "Spin", "Clap", "Bow", "Cheer", "Wave", "Preen", "Flap")

    // Tiles
    val ICEBERG_LANDING: Location = Location.create(2660, 3989, 1)
    val RELLEKKA_DOCK: Location = Location.create(2707, 3735, 0)
    val ZOO_ARRIVAL: Location = Location.create(2598, 3265, 0)
    val ZOO_PEN_INSIDE: Location = Location.create(2594, 3267, 0)
    val ZOO_PEN_OUTSIDE: Location = Location.create(2594, 3265, 0)
    val LUMBRIDGE_ARRIVAL: Location = Location.create(3211, 3262, 0)
    val LARRY_ICE_SPAWN: Location = Location.create(2662, 3989, 1)
    val OUTPOST_INSIDE: Location = Location.create(2658, 10371, 0)
    val OUTPOST_OUTSIDE: Location = Location.create(2639, 4010, 1)
    val COURSE_START: Location = Location.create(2643, 4033, 1)
    val COURSE_RETURN: Location = Location.create(2633, 10403, 0)
    val ICELORD_PIT: Location = Location.create(2646, 10425, 0)
    val PIT_OUTSIDE: Location = Location.create(2638, 10424, 0)
    val CHASM_ARRIVAL: Location = Location.create(2656, 10423, 0)
    val CRACK_ARRIVAL: Location = Location.create(2631, 4012, 1)
    val BLAST_DOOR_INSIDE: Location = Location.create(2656, 10410, 0)
    val BLAST_DOOR_OUTSIDE: Location = Location.create(2656, 10408, 0)
}
