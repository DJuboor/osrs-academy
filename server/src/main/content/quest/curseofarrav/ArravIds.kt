package content.quest.curseofarrav

import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders

/**
 * The quest's ids: objs and npcs from build 575 (server/tools/cache/src/Quests575B.kt), the squares' locs as that file
 * pins them, Zemouregal's fort (11324) as Missing My Mummy's port places them. Tiles are the 575 maps'; the ones marked
 * "placed by eye" have no source and were chosen on the map.
 */
object ArravIds {
    // objs
    const val STONE_TABLET = 16353
    const val GRANITE_TABLET = 16354
    const val SLATE_TABLET = 16355
    const val SHALE_TABLET = 16356
    const val BASE_PLANS = 16357
    const val BASE_KEY = 16358
    const val OIL_JAR = 16359
    const val OIL_BERRIES_JAR = 16360
    const val FULL_JAR = 16361
    const val EMPTY_JAR = 16362
    const val HEART_JAR = 16363
    const val CODE_KEY = 16364
    const val DECODER_STRIPS = 16365
    const val NOTES_AJ = 16366
    const val NOTES_KZ = 16367

    val SACRED_OIL = intArrayOf(3430, 3432, 3434, 3436) // 4 to 1 doses
    const val VIAL = 229
    const val DWELLBERRIES = 2126
    const val RING_OF_LIFE = 2570
    const val INSULATED_BOOTS = 7159
    const val MITH_GRAPPLE = 9419
    val CROSSBOWS = intArrayOf(9181, 9183, 9185, 4734, 11165, 11167, 13530, 8880) // mithril and better, Karil's, dorgeshuun
    val PICKAXES = intArrayOf(1265, 1267, 1269, 1271, 1273, 1275, 15259)
    val REMOTE_VIEWERS = intArrayOf(6851, 6852, 7372, 7373) // macaw, ravenous locust

    // npcs
    const val ARRAV_TALK = 8859
    const val ARRAV_FIGHT = 8860
    val ZOMBIES = intArrayOf(8861, 8862, 8863)
    const val SENLITEN_MIN = 8917
    const val SENLITEN_MAX = 8921
    const val ALI_DESERT = 8900
    const val ALI_NARDAH = 8901
    const val HARTWIN = 8139

    // Lamistard's tunnels (11168)
    const val CAVE_ENTRANCE = 59600            // spawned on Trollweiss
    val CAVE_ENTRANCE_AT: Location = Location.create(2808, 3860, 0)
    const val TUNNEL_EXIT = 61060
    val TUNNEL_IN: Location = Location.create(2756, 10258, 0)
    val TROLLWEISS_OUT: Location = Location.create(2808, 3859, 0)
    val RUBBLE = intArrayOf(61052, 61053, 61054, 61055, 61056)
    const val TUNNEL_STAIRS = 61061
    val TUNNEL_STAIRS_FOOT: Location = Location.create(2811, 10263, 0)
    const val NOTES_BOOKCASE = 61063        // the eastern bookcases by the stairs
    val OTHER_BOOKCASES = intArrayOf(61062, 61064)
    /** The four tablets on the tunnels' floor (placed by eye on open floor along the way to the stairs: no source has their tiles). */
    val TABLETS = listOf(STONE_TABLET to Location.create(2777, 10283, 0), GRANITE_TABLET to Location.create(2792, 10280, 0),
        SLATE_TABLET to Location.create(2787, 10270, 0), SHALE_TABLET to Location.create(2800, 10259, 0))

    // Zemouregal's fort (11324)
    const val FORT_STAIRS_DOWN = 60555
    val FORT_ARRIVAL: Location = Location.create(2841, 3857, 0)  // beside the stairs' top (2839,3855)
    const val TAPESTRY = 60560                                     // the west wall of the room south of the stairs' hall
    val ARRAV_SPOT: Location = Location.create(2842, 3859, 0)    // placed by eye: the stairs' hall, north of the tapestry's room

    // Zemouregal's base. 575 opened Defender of Varrock's locked door (3256,10044,1) onto a corridor east into the inner
    // base; our square 12956 is still 530's, so with the base key that door takes the player to the corridor's first
    // tile in 13212. The metal door and stairs 575 put in 12956 (59601-59603) are in the cache but not placed.
    // Both squares hold the base on plane 1 with the bridge flag, so the engine (like the client) puts it, its locs and
    // whoever walks it on plane 0.
    val BASE_ENTRANCE: Location = Location.create(3255, 10044, 0) // west of that door, where the alarm's gas leaves you
    val INNER_ENTRY: Location = Location.create(3264, 10044, 0)
    val DOOR_TILE: Location = Location.create(3256, 10044, 0)     // the locked door's own tile: the way back out lands here

    // the inner base (13212)
    const val INNER_DOORS = 61156
    const val EXIT_DOOR = 61151                  // the south room's metal door, out to the entrance
    const val DETECTION_SPELL = 61147
    val SPELLS = ZoneBorders(3281, 10033, 3283, 10040, 0, true)
    const val KITCHEN_PIPE = 61149               // into the sewers
    val KITCHEN_PIPE_OUT: Location = Location.create(3289, 10039, 0)
    const val CORRIDOR_PIPE = 61150              // the sewers' far end comes out here
    val CORRIDOR_OUT: Location = Location.create(3287, 10019, 0)
    const val KEYPAD = 61146
    val VAULT_DOORS = intArrayOf(61144, 61145)
    const val VAULT_DOOR_X = 3292                // the doors stand on the east edge of this column
    val VAULT_INSIDE: Location = Location.create(3293, 10022, 0)
    val VAULT_OUTSIDE: Location = Location.create(3292, 10022, 0)
    /** The corridor the zombies patrol and the vault behind it: safe only in the five minutes after the sewers' pipe. */
    val PATROLLED = ZoneBorders(3284, 10013, 3305, 10031, 0, true)
    const val FIRE_TRAP = 61148
    val FIRE_RAYS = listOf(3296, 3298, 3300).map { ZoneBorders(it, 10020, it, 10025, 0, true) }
    const val PIPE_WEST = 61160
    const val PIPE_EAST = 61161
    val GRAPPLE_WEST: Location = Location.create(3294, 10022, 0)
    val GRAPPLE_EAST: Location = Location.create(3302, 10022, 0)
    const val HEART_PEDESTAL = 61159             // 575's multiloc on varbit 5863: 0 the heart, 1 taken
    const val VB_HEART = 5863
    const val CHEST = 61152
    const val STRIPS_TABLE = 61153
    const val NOTES_TABLE = 61154
    const val BARE_TABLE = 61155

    // the sewers (13468)
    const val SEWER_IN_PIPE = 61172
    val SEWER_START: Location = Location.create(3357, 10032, 0)
    /** The sewers' water south of the entry pipe: the current runs through it. */
    val SEWERS = ZoneBorders(3328, 9984, 3391, 10031, 0, true)
    const val SEWER_END_PIPE = 61173
    val SEWER_END: Location = Location.create(3356, 10013, 0)
    const val CAGE = 61174
}
