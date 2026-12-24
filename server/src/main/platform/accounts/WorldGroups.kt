package platform.accounts

import content.event.holiday.Holiday
import content.event.holiday.Seasons
import core.ServerConstants
import core.game.world.GameWorld

/** A world list row as deploy/config.py writes it: "id|name|ip|activity|group|flags|number"; [number] is the one players
 *  see (Normal 1, Express 2, ...), 0 where the row has none, while the id keeps the world's ports. */
data class WorldRow(val id: Int, val name: String, val ip: String, val activity: String, val group: String, val unlisted: Boolean,
                    val ownSaves: Boolean = false, val questing: Boolean = false, val number: Int = 0, val beta: Boolean = false)

/**
 * The worlds every world lists (world.world_list) and their account groups: worlds of one group share accounts (one
 * database, one save directory), so a character hops between them; a world in no group with another is a separate
 * character. A row without a group is a group of its own. "unlisted" marks a world the client's world hopper doesn't
 * offer (dev: bots and residents only); "ownsaves" a world of a group that keeps its own save directory (the Questing
 * world: live's accounts and friends, its own characters), so a hop to or from it is not the same character;
 * "questing" the quest speedrun world; "beta" the manual-test world.
 */
object WorldGroups {
    /** Bits the academy adds to a world's flags in the lobby's world list (WorldList), read by this client's world hopper. */
    const val FLAG_UNLISTED = 0x10000
    /** The world shares accounts with the world that sent the list. */
    const val FLAG_SAME_ACCOUNTS = 0x20000
    /** The quest speedrun world (its tag in the switcher). */
    const val FLAG_QUESTING = 0x40000
    /** The world takes the logins of the world that sent the list (its account group, own saves or not): the client's
     *  remembered accounts and their login tokens hold there too. */
    const val FLAG_SAME_LOGIN = 0x80000
    /** The world's number as players see it, in the flags' bits 24-30 (rt4.AcademyHop.HopWorld.number); a client that
     *  predates it reads only the low bits and shows the id. */
    const val NUMBER_SHIFT = 24
    /** The holiday event on in the world now, in the flags' bits 20-21 (rt4.AcademyHop.HopWorld.season): 0 none, 1 Halloween,
     *  2 Christmas, 3 Easter. The login screen shows it. */
    const val SEASON_SHIFT = 20

    fun parse(spec: String): WorldRow {
        val f = spec.split("|").map { it.trim() }
        val id = f[0].toInt()
        val group = f.getOrNull(4).orEmpty().ifEmpty { "world$id" }
        val flags = f.getOrNull(5).orEmpty().split(",").map { it.trim() }
        return WorldRow(id, f[1], f[2], f.getOrNull(3) ?: f[1], group, "unlisted" in flags, "ownsaves" in flags, "questing" in flags,
            f.getOrNull(6)?.toIntOrNull() ?: 0, "beta" in flags)
    }

    fun rows(list: List<String> = ServerConstants.WORLD_LIST): List<WorldRow> = list.map(::parse)

    fun groupOf(rows: List<WorldRow>, world: Int): String = rows.firstOrNull { it.id == world }?.group ?: "world$world"

    /** The other worlds of [world]'s account group. */
    fun peers(rows: List<WorldRow>, world: Int): List<Int> = rows.filter { it.id != world && it.group == groupOf(rows, world) }.map { it.id }

    /** The academy's bits for world [id] in the list [me] serves. */
    fun flags(rows: List<WorldRow>, id: Int, me: Int): Int {
        val row = rows.firstOrNull { it.id == id } ?: return 0
        val same = id == me || (row.group == groupOf(rows, me) && !row.ownSaves && rows.firstOrNull { it.id == me }?.ownSaves != true)
        val login = row.group == groupOf(rows, me)
        return (if (row.unlisted) FLAG_UNLISTED else 0) or (if (same) FLAG_SAME_ACCOUNTS else 0) or (if (row.questing) FLAG_QUESTING else 0) or
            (if (login) FLAG_SAME_LOGIN else 0) or ((row.number and 0x7f) shl NUMBER_SHIFT)
    }

    /** [flags] with this world's holiday [season] on every world of the list but the quest speedrun one, which has none. */
    fun withSeason(flags: Int, season: Holiday.Season?): Int =
        if (season == null || flags and FLAG_QUESTING != 0) flags else flags or (seasonBits(season) shl SEASON_SHIFT)

    private fun seasonBits(season: Holiday.Season): Int = when (season) {
        Holiday.Season.HALLOWEEN -> 1
        Holiday.Season.CHRISTMAS -> 2
        Holiday.Season.EASTER -> 3
    }

    /** The number players see for world [id]: its row's, else the id. */
    fun number(rows: List<WorldRow>, id: Int): Int = rows.firstOrNull { it.id == id }?.number?.takeIf { it > 0 } ?: id

    /** The number players see for world [id] in this world's list ("World N" in the friends list and clan chat). */
    @JvmStatic fun numberOf(id: Int): Int = number(rows(), id)

    /** The academy's bits for world [id] in this world's list. */
    @JvmStatic fun flagsFor(id: Int): Int =
        withSeason(flags(rows(), id, GameWorld.settings!!.worldId), Seasons.active())
}
