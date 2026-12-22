package content.stubs

import content.data.Quests
import core.api.isQuestComplete
import core.api.sendMessage
import core.game.global.action.ClimbActionHandler
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Every twin is inferred from map placements, not a 2009 source; the farthest pairs (Feldip cave 16 tiles, Duel
 *   Arena cave 14, Shilo ladder 13, Harmony ladder 12) are the least certain. Rejected as likely wrong and left out
 *   of the table: 102 farther or mismatched candidates (Watchtower caves 2804-2822, Castle Wars trapdoors 4471/4472,
 *   Goblin Village window 24774, escape ropes 4161, etc.).
 * - The Kalphite tunnel refusal line ("The tunnel leads somewhere dark and unknown. You decide not to go in.") is
 *   written, not verbatim; no transcript for it was found.
 */

/**
 * Ladders, stairs and dungeon mouths that led nowhere (rule F1; board x-dead-object-options and
 * x-unhandled-dungeon-mouths). Each end is read off the map: the matching object on the plane above or below, or in
 * the dungeon 6,400 tiles north, of the opposite kind (a Climb-down's twin climbs up, an Enter's twin is an Exit).
 * Only pairs the map makes plain are here: both ends dead and pointing at each other, or the same kind of object
 * within 15 tiles. The player lands where the engine lands anyone at that object (ClimbActionHandler.getDestination).
 *
 * Fall-through only: ClimbActionHandler asks [destination] just before "The ladder doesn't seem to lead anywhere",
 * and InteractPlugin asks [handle] just before "Nothing interesting happens", so an object any quest or activity
 * handles never reaches this and nothing here registers a listener that could collide with one.
 */
object DeadEnds {
    private fun at(x: Int, y: Int, z: Int) = Location.create(x, y, z)

    /** Where the object on the key tile leads: the tile of its twin. */
    @JvmField val TWINS: Map<Location, Location> = mapOf(
        at(2403, 3418, 0) to at(2408, 9811, 0), // Brimstail's cave, Tree Gnome Stronghold: in
        at(2408, 9811, 0) to at(2403, 3418, 0), // and out
        at(2409, 9811, 0) to at(2403, 3418, 0),
        at(2511, 2927, 0) to at(2527, 9317, 0), // Feldip Hills cave: in
        at(2527, 9317, 0) to at(2511, 2927, 0), // and out
        at(2724, 3374, 0) to at(2717, 9773, 0), // Legends' Guild staircase: down
        at(2717, 9773, 0) to at(2724, 3374, 0), // and up
        at(2768, 4682, 1) to at(2768, 4683, 2), // staircase pair, first to second floor
        at(2768, 4683, 2) to at(2768, 4682, 1),
        at(2862, 5092, 0) to at(2862, 5092, 1), // Ratcatchers' mansion, the south-east rooms' ladder: up
        at(2862, 5092, 1) to at(2862, 5092, 0), // and down
        at(2809, 3703, 0) to at(2805, 10104, 0), // Trollheim cave entrance: in
        at(2805, 10104, 0) to at(2809, 3703, 0), // and out
        at(2825, 2998, 0) to at(2838, 9388, 0), // Shilo Village ladder: down
        at(2998, 3453, 0) to at(2996, 9846, 0), // Dwarven Mine trapdoor: down
        at(3090, 3275, 0) to at(3084, 9672, 0), // Draynor market trapdoor: down
        at(3230, 3286, 0) to at(3240, 9695, 0), // trapdoor north of Lumbridge: down
        at(3240, 9695, 0) to at(3230, 3286, 0), // and up
        at(3382, 2824, 1) to at(3382, 2825, 0), // Agility Pyramid rocks: down
        at(3382, 2825, 0) to at(3382, 2824, 1), // and up
        at(3405, 3159, 0) to at(3419, 9560, 0), // Duel Arena cave: in
        at(3419, 9560, 0) to at(3405, 3159, 0), // and out
        at(3432, 9259, 1) to at(3432, 9259, 0), // Sophanem dungeon ladders, the floor below
        at(3434, 9264, 1) to at(3434, 9264, 0),
        at(3643, 3304, 0) to at(3637, 9696, 0), // Sanguinesti staircase: down
        at(3637, 9696, 0) to at(3643, 3304, 0), // and up
        at(3819, 2843, 0) to at(3831, 9254, 0), // Harmony ladder: down
        at(3255, 3451, 0) to at(1758, 4959, 0), // Varrock Museum stairs: down to the basement
        at(1758, 4959, 0) to at(3255, 3451, 0), // and up
        at(2363, 3799, 0) to at(2363, 3799, 2), // Jatizso tower: the one ladder, ground to top
        at(2363, 3799, 2) to at(2363, 3799, 0), // and down
        at(2142, 3123, 0) to at(2142, 3124, 1), // Port Tyras gangplank: aboard
        at(2142, 3124, 1) to at(2142, 3123, 0), // and ashore
        at(3515, 9520, 2) to at(2710, 5206, 0), // Kalphite Lair tunnel to the Dorgesh-Kaan South Dungeon
        at(2710, 5206, 0) to at(3515, 9520, 2), // the blocked tunnel back to the Kalphite Lair
        at(2710, 5207, 0) to at(3515, 9520, 2),
    )

    /** The Kalphite Lair's tunnel opens on the Dorgeshuun's own dungeon: their quest first (2009). */
    private val KALPHITE_TUNNEL = at(3515, 9520, 2)

    /** The tile a dead ladder or entrance on [from] leads to, or null when the map shows none. */
    @JvmStatic fun destination(from: Location): Location? {
        val end = TWINS[from] ?: return null
        val twin = RegionManager.getObject(end) ?: return end
        return ClimbActionHandler.getDestination(twin) ?: end
    }

    /** Ladder handler's fall-through: climb to the twin if there is one. */
    @JvmStatic fun climb(player: Player, scenery: Scenery, option: String): Boolean {
        if (!allowed(player, scenery.location)) return true
        val to = destination(scenery.location) ?: return false
        val anim = when {
            scenery.name.startsWith("Stair") -> null
            option.contains("down") -> ClimbActionHandler.CLIMB_DOWN
            else -> ClimbActionHandler.CLIMB_UP
        }
        ClimbActionHandler.climb(player, anim, to)
        return true
    }

    /** InteractPlugin's fall-through for Enter, Exit, Leave, Go-down, "Climb down" and the like on a mapped twin. */
    @JvmStatic fun handle(player: Player, scenery: Scenery, option: String): Boolean {
        if (scenery.location !in TWINS) return false
        if (!allowed(player, scenery.location)) return true
        val to = destination(scenery.location) ?: return false
        val anim = if (option.contains("climb")) climbAnimation(option) else null
        ClimbActionHandler.climb(player, anim, to)
        return true
    }

    private fun climbAnimation(option: String) =
        if (option.contains("down")) ClimbActionHandler.CLIMB_DOWN else ClimbActionHandler.CLIMB_UP

    private fun allowed(player: Player, from: Location): Boolean {
        if (from == KALPHITE_TUNNEL && !isQuestComplete(player, Quests.DEATH_TO_THE_DORGESHUUN)) {
            sendMessage(player, "The tunnel leads somewhere dark and unknown. You decide not to go in.")
            return false
        }
        return true
    }
}
