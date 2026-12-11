package content.minigame.soulwars

import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders

/**
 * Soul Wars' ids and places. The island is 575's own map (squares 7218, 7473-7475, 7730-7731, 7986-7987, server/tools/cache SoulWars575.kt)
 * at its own coordinates; the ids are this world's (575's in the notes). Places come from the map's walls, the
 * rules from the 2010 wiki (README).
 */
object SoulWars {
    // ---- locs (575's in brackets) ----
    const val OBELISK = 59400             // Soul obelisk, nobody's (42010)
    const val OBELISK_BLUE = 59401        // (42011)
    const val OBELISK_RED = 59402         // (42012)
    const val LOBBY_BLUE_BARRIER = 59411  // Blue barrier, "Pass", the lobby's blue waiting room (42029)
    const val LOBBY_RED_BARRIER = 59412   // (42030)
    const val BALANCE_PORTAL = 59413      // "Join-team" (42031)
    const val SOUL_WARS_PORTAL = 59414    // Edgeville's, "Enter" (42219)
    const val EDGEVILLE_PORTAL = 59415    // the camp's, "Leave-area" (42220)
    const val BANK_CHEST = 59416          // "Use" (42192)
    const val BLUE_LEAVE_PORTAL = 59417   // "Leave-game", in the blue spawn room (42021)
    const val RED_LEAVE_PORTAL = 59418    // (42022)
    const val BANDAGE_TABLE_BLUE = 59419  // (42023)
    const val BANDAGE_TABLE_RED = 59420   // (42024)
    const val BARRICADE_TABLE_BLUE = 59421 // (42025)
    const val BARRICADE_TABLE_RED = 59422 // (42026)
    const val POTION_TABLE_BLUE = 59423   // (42027)
    const val POTION_TABLE_RED = 59424    // (42028)

    // ---- npcs ----
    const val NOMAD = 9100                // (8591: Talk-to, Rewards)
    const val ZIMBERFIZZ = 9101           // (8613: Talk-to)
    const val AVATAR_OF_DESTRUCTION = 9102 // red's (8596)
    const val AVATAR_OF_CREATION = 9103   // blue's (8597)
    const val PYREFIEND = 9104            // (8598, level 43, Slayer 30)
    const val JELLY = 9105                // (8599, level 78, Slayer 52)
    const val BARRICADE_RED = 9106        // (8600)
    const val BARRICADE_BLUE = 9107       // (8601)
    const val GHOST = 9108                // a dead player's look (8623)
    const val PET_CREEPING_HAND = 9109    // (8619)
    const val PET_MINITRICE = 9110        // (8620)
    const val PET_BABY_BASILISK = 9111    // (8621)
    const val PET_BABY_KURASK = 9112      // (8622)
    const val PET_ABYSSAL_MINION = 9113   // (8624)

    // ---- objs ----
    const val BONES = 16700               // "Bury" (14638)
    const val SOUL_FRAGMENT = 16701       // stacks (14639)
    const val BANDAGES = 16702            // "Heal" (14640)
    const val RED_CAPE = 16703            // (14641)
    const val BLUE_CAPE = 16704           // (14642)
    const val BARRICADE = 16705           // "Set-up" (14643)
    const val EXPLOSIVE_POTION = 16706    // (14644)
    const val GUIDE = 16707               // Soul wars guide (14647)
    const val CREEPING_HAND = 16708       // the pets' items (14657-14660, 14656)
    const val MINITRICE = 16709
    const val BABY_BASILISK = 16710
    const val BABY_KURASK = 16711
    const val ABYSSAL_MINION = 16712

    /** Everything the island hands out, which never leaves it. */
    val GAME_ITEMS = intArrayOf(BONES, SOUL_FRAGMENT, BANDAGES, RED_CAPE, BLUE_CAPE, BARRICADE, EXPLOSIVE_POTION)

    // ---- interfaces (client rt4.AcademySoulWars, rt4.AcademyZeal) ----
    const val OVERLAY = 808
    const val REWARDS = 809

    // ---- places ----
    /** The camp: Nomad's lobby, the bank chest, the waiting rooms and the Edgeville portal. */
    val LOBBY = ZoneBorders(1856, 3136, 1919, 3199)
    /** Where the Edgeville portal and a game's end put you: the open ground between the graveyards and the bank chest (575's map). */
    val CAMP = ZoneBorders(1888, 3176, 1894, 3178)
    /** Edgeville's Soul Wars portal, 3x3, where 575 has it (object_overrides.json); you arrive west of it. */
    val EDGEVILLE_PORTAL_TILE = Location(3082, 3473, 0)
    val EDGEVILLE_ARRIVAL = Location(3081, 3474, 0)
    /** The battlefield: both bases, the graveyards and the obelisk. */
    val BATTLEFIELD = ZoneBorders(1792, 3200, 1983, 3263)

    /** The obelisk's ring of stones, where its owner is decided. */
    val OBELISK_AREA = ZoneBorders(1874, 3219, 1899, 3243)
    val OBELISK_TILE = Location(1886, 3231, 0)

    /** The wiki: the jellies and pyrefiends wander the ruins around the battlefield, twelve of each. The pyrefiends' ruins
     *  are where the world's NPC dump stood them (north-west of the west graveyard, south-east of the east one); the jellies
     *  north and south of the obelisk (academy). Six to each. */
    val JELLY_AREAS = listOf(ZoneBorders(1866, 3245, 1906, 3256), ZoneBorders(1866, 3206, 1906, 3217))
    val PYREFIEND_AREAS = listOf(ZoneBorders(1836, 3241, 1858, 3254), ZoneBorders(1920, 3208, 1935, 3219))
    const val CREATURES_PER_AREA = 6

    /** Whether the cache holds the island (its port, server/tools/cache SoulWars575.kt): no bots or Group Finder trips before. */
    fun ported() = core.cache.def.impl.SceneryDefinition.forId(BANK_CHEST).name.let { it != null && it != "null" }

    // ---- the rules (the 2010 wiki) ----
    const val GAME_MINUTES = 20
    const val LOBBY_MINUTES = 3
    /** A joiner after half the game has gone earns no zeal. */
    const val ZEAL_CUTOFF_MINUTES = GAME_MINUTES / 2
    const val ZEAL_CAP = 50_000
    const val START_SLAYER_LEVEL = 100
    const val GHOST_SECONDS = 15
    const val MAX_BARRICADES = 10
    /** Kicked for an empty activity bar: no lobby for ten minutes. */
    const val KICK_BAN_MINUTES = 10
}

/** A graveyard: where its team's dead rise and its bones are buried. Its barrier changes colour with its owner. */
enum class Graveyard(val area: ZoneBorders, val pen: ZoneBorders, val barrier: Location, val neutral: Int, val blue: Int, val red: Int) {
    // the pens: three by three behind a barrier (west: 1842,3220's south edge; east: 1933,3243's north edge)
    WEST(ZoneBorders(1836, 3211, 1848, 3224), ZoneBorders(1841, 3217, 1843, 3219), Location(1842, 3220, 0), 59410, 59404, 59407),
    EAST(ZoneBorders(1925, 3239, 1941, 3251), ZoneBorders(1932, 3244, 1934, 3246), Location(1933, 3243, 0), 59409, 59403, 59406);

    fun barrierFor(owner: SoulWarsTeam?) = when (owner) { null -> neutral; SoulWarsTeam.BLUE -> blue; SoulWarsTeam.RED -> red }
}

/**
 * The two sides: blue (the Avatar of Creation, the west base) and red (the Avatar of Destruction, the east base). Each
 * barrier is a wall between two tiles: [lobbyBarrier] / [baseBarrier] is the room's side of it, [lobbyOut] / [baseOut]
 * the other. The avatars' pens and spawns are academy placements (the wiki: the supply tables north and south of them).
 */
enum class SoulWarsTeam(
    val teamName: String, val cape: Int, val avatar: Int, val avatarName: String, val barricade: Int,
    val waitingRoom: ZoneBorders, val lobbyBarrierId: Int, val lobbyBarrier: Location, val lobbyOut: Location,
    val spawnRoom: ZoneBorders, val baseBarrierId: Int, val baseBarrier: Location, val baseOut: Location,
    val base: ZoneBorders, val avatarSpawn: Location, val avatarPen: ZoneBorders, val leavePortal: Int,
    val bandageTable: Int, val barricadeTable: Int, val potionTable: Int, val obelisk: Int,
) {
    BLUE("blue", SoulWars.BLUE_CAPE, SoulWars.AVATAR_OF_CREATION, "Avatar of Creation", SoulWars.BARRICADE_BLUE,
        ZoneBorders(1870, 3158, 1879, 3166), SoulWars.LOBBY_BLUE_BARRIER, Location(1879, 3162, 0), Location(1880, 3162, 0),
        ZoneBorders(1816, 3220, 1823, 3230), 59405, Location(1816, 3225, 0), Location(1815, 3225, 0),
        ZoneBorders(1792, 3200, 1830, 3263), Location(1804, 3240, 0), ZoneBorders(1798, 3236, 1814, 3251), SoulWars.BLUE_LEAVE_PORTAL,
        SoulWars.BANDAGE_TABLE_BLUE, SoulWars.BARRICADE_TABLE_BLUE, SoulWars.POTION_TABLE_BLUE, SoulWars.OBELISK_BLUE),
    RED("red", SoulWars.RED_CAPE, SoulWars.AVATAR_OF_DESTRUCTION, "Avatar of Destruction", SoulWars.BARRICADE_RED,
        ZoneBorders(1900, 3157, 1909, 3166), SoulWars.LOBBY_RED_BARRIER, Location(1900, 3162, 0), Location(1899, 3162, 0),
        ZoneBorders(1951, 3234, 1958, 3244), 59408, Location(1958, 3239, 0), Location(1959, 3239, 0),
        ZoneBorders(1945, 3200, 1983, 3263), Location(1964, 3218, 0), ZoneBorders(1958, 3211, 1974, 3226), SoulWars.RED_LEAVE_PORTAL,
        SoulWars.BANDAGE_TABLE_RED, SoulWars.BARRICADE_TABLE_RED, SoulWars.POTION_TABLE_RED, SoulWars.OBELISK_RED);

    val other: SoulWarsTeam get() = if (this == BLUE) RED else BLUE

    companion object {
        fun ofAvatar(id: Int) = values().firstOrNull { it.avatar == id }
    }
}
