package content.quest.darknessofhallowvale

import core.game.world.map.Location

/**
 * The sickle symbol route across Meiyerditch's rooftops and the walls, as one table: each crossing is clicked at
 * [id] standing on [from] and puts the player on [to]. The listeners, the agents' crossings (data/academy/crossings.json,
 * rows named "Meiyerditch: ...") and the test all read the same tiles. Ladders, stairs and shelves climb by the
 * engine's own ladder rule (the matching object on the plane above or below) and are not listed.
 *
 * Tiles are this world's, read from the cache's clipping (the floorboard pairs stand two tiles apart over a gap; the
 * three walls fall into bridges over a gap three tiles long), and every one agrees with the RuneLite transport table's
 * row for the same click (data/academy/transports.json, measured in game on the same map), which the agents' planner
 * imports: a crossing that lands where the row says is one the traveller can follow.
 */
object HallowvaleCourse {
    enum class Kind { JUMP, CRAWL, BRIDGE, WASHING_LINE, TUNNEL, RUBBLE }

    class Crossing(val id: Int, val option: String, val from: Location, val to: Location, val kind: Kind, val name: String)

    private fun t(x: Int, y: Int, z: Int) = Location.create(x, y, z)

    /** Floorboards: Jump-to an object onto its own tile, from its partner over the gap. */
    private fun pair(a: Int, at: Location, b: Int, bt: Location, name: String) = listOf(
        Crossing(a, "jump-to", bt, at, Kind.JUMP, name),
        Crossing(b, "jump-to", at, bt, Kind.JUMP, name),
    )

    val CROSSINGS: List<Crossing> = listOf(
        // the entry passage: the wall rubble between the passage under the wall and sector one
        Crossing(18037, "climb-over", t(3588, 3180, 0), t(3592, 3180, 0), Kind.RUBBLE, "wall rubble into sector one"),
        Crossing(18038, "climb-over", t(3592, 3180, 0), t(3588, 3180, 0), Kind.RUBBLE, "wall rubble back to the passage"),
    ) +
        pair(18071, t(3598, 3203, 1), 18070, t(3598, 3201, 1), "floorboards south of the first ladder") +
        pair(18073, t(3599, 3200, 1), 18072, t(3601, 3200, 1), "floorboards east") +
        listOf(
            Crossing(18076, "walk-across", t(3605, 3203, 1), t(3605, 3206, 1), Kind.BRIDGE, "fallen wall, north-east corner"),
            Crossing(18129, "walk-across", t(3605, 3203, 1), t(3605, 3206, 1), Kind.BRIDGE, "fallen wall, north-east corner"),
            Crossing(18077, "walk-across", t(3605, 3206, 1), t(3605, 3203, 1), Kind.BRIDGE, "fallen wall, north-east corner"),
            Crossing(18130, "walk-across", t(3605, 3206, 1), t(3605, 3203, 1), Kind.BRIDGE, "fallen wall, north-east corner"),
            Crossing(18078, "crawl-under", t(3606, 3207, 1), t(3606, 3208, 1), Kind.CRAWL, "wall to the north"),
            Crossing(18078, "crawl-under", t(3606, 3208, 1), t(3606, 3207, 1), Kind.CRAWL, "wall to the north"),
            Crossing(18081, "walk-across", t(3604, 3214, 1), t(3601, 3214, 1), Kind.BRIDGE, "fallen wall, second room"),
            Crossing(18132, "walk-across", t(3604, 3214, 1), t(3601, 3214, 1), Kind.BRIDGE, "fallen wall, second room"),
            Crossing(18082, "walk-across", t(3601, 3214, 1), t(3604, 3214, 1), Kind.BRIDGE, "fallen wall, second room"),
            Crossing(18133, "walk-across", t(3601, 3214, 1), t(3604, 3214, 1), Kind.BRIDGE, "fallen wall, second room"),
            Crossing(18061, "climb-into", t(3598, 3215, 0), t(3598, 3220, 0), Kind.TUNNEL, "trapdoor table"),
            Crossing(18083, "climb-into", t(3598, 3215, 0), t(3598, 3220, 0), Kind.TUNNEL, "trapdoor table"),
            Crossing(18085, "climb-into", t(3598, 3220, 0), t(3598, 3215, 0), Kind.TUNNEL, "tunnel back under the wall"),
            Crossing(18088, "crawl-under", t(3596, 3223, 1), t(3597, 3223, 1), Kind.CRAWL, "wall to the east side"),
            Crossing(18088, "crawl-under", t(3597, 3223, 1), t(3596, 3223, 1), Kind.CRAWL, "wall to the east side"),
        ) +
        pair(18090, t(3598, 3222, 1), 18089, t(3601, 3222, 1), "floorboards to the east") +
        pair(18094, t(3615, 3218, 1), 18093, t(3615, 3216, 1), "floorboards to the south (sector two)") +
        pair(18098, t(3613, 3208, 3), 18097, t(3613, 3205, 3), "floorboards to the south, top floor") +
        listOf(
            Crossing(18099, "walk-across", t(3616, 3202, 2), t(3622, 3202, 2), Kind.WASHING_LINE, "washing line"),
            Crossing(18100, "walk-across", t(3622, 3202, 2), t(3616, 3202, 2), Kind.WASHING_LINE, "washing line"),
            Crossing(18103, "walk-across", t(3623, 3207, 1), t(3623, 3210, 1), Kind.BRIDGE, "fallen wall to the north"),
            Crossing(18135, "walk-across", t(3623, 3207, 1), t(3623, 3210, 1), Kind.BRIDGE, "fallen wall to the north"),
            Crossing(18104, "walk-across", t(3623, 3210, 1), t(3623, 3207, 1), Kind.BRIDGE, "fallen wall to the north"),
            Crossing(18136, "walk-across", t(3623, 3210, 1), t(3623, 3207, 1), Kind.BRIDGE, "fallen wall to the north"),
        ) +
        pair(18110, t(3623, 3223, 1), 18109, t(3623, 3226, 1), "floorboards to the north-west") +
        pair(18112, t(3622, 3230, 1), 18111, t(3622, 3232, 1), "floorboards to the north") +
        pair(18114, t(3624, 3240, 1), 18113, t(3626, 3240, 1), "floorboards around the gap") +
        pair(18118, t(3633, 3256, 1), 18117, t(3636, 3256, 1), "floorboards to the east (sector three)")

    /** The crossing a click starts, by object and the tile the player stands on (or the only one for that click). */
    fun find(id: Int, option: String, at: Location): Crossing? {
        val all = CROSSINGS.filter { it.id == id && it.option == option.lowercase() }
        return all.firstOrNull { it.from == at } ?: all.minByOrNull { it.from.getDistance(at) }
    }

    /** The walls that fall into bridges: the wrapper placed on the map, the wall's own id, its bit in the saved walls. */
    class PushWall(val wrapper: Int, val wall: Int, val bit: Int, val varbit: Int, val standAt: Location)
    val PUSH_WALLS = listOf(
        PushWall(18128, 18074, 0, DarknessOfHallowvale.VB_WALL_4, t(3605, 3203, 1)),
        PushWall(18131, 18079, 1, DarknessOfHallowvale.VB_WALL_6, t(3604, 3214, 1)),
        PushWall(18134, 18101, 2, DarknessOfHallowvale.VB_WALL_24, t(3623, 3207, 1)),
    )

    /** The three sickle markers on Castle Drakan's wall walk where the sketches are drawn (loc 17648). */
    val NORTH_MARKER: Location = t(3556, 3383, 1)
    val WEST_MARKER: Location = t(3524, 3348, 1)
    val SOUTH_MARKER: Location = t(3584, 3333, 1)
}
