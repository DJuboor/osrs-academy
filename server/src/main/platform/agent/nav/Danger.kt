package platform.agent.nav

/**
 * Ground a weak player should go around: aggressive monsters that kill a low-level account on the way through. A step
 * inside costs [COST] tiles for a player under the area's combat level, so a route takes a ship or a longer road when
 * one exists and still crosses when nothing else does.
 */
object Danger {
    const val COST = 25

    private class Area(val name: String, val x1: Int, val y1: Int, val x2: Int, val y2: Int, val z: Int, val minCombat: Int) {
        fun has(x: Int, y: Int, z: Int) = z == this.z && x in x1..x2 && y in y1..y2
    }

    private val AREAS = listOf(
        Area("White Wolf Mountain (white wolves 25-38, big wolves 73, all aggressive)", 2826, 3433, 2877, 3520, 0, 60),
    )

    /** What a crossing into a place of [zone] costs a trip that neither starts nor ends there, in tiles: more than any walk around. */
    const val ZONE_COST = 4000
    const val WILDERNESS = 1
    const val UNDERGROUND_PASS = 2

    /** The Wilderness above ground, from its ditch north. */
    fun wilderness(x: Int, y: Int) = x in 2944..3392 && y in 3525..3967

    /**
     * Places no trip passes through on its way elsewhere, as a bit each (0: none): the Wilderness (the Edgeville and
     * Ardougne levers meet in the Deserted Keep, level 53), and the Underground Pass (its traps drop a walker into
     * the spike pits, and its halves are meant to be crossed one way). The Wilderness takes in what is reached only
     * through it: the dungeons under it (the King Black Dragon's lever room), the King Black Dragon's lair and the
     * Corporeal Beast's cave, so a trip to one of them goes in for what the walk costs (counted as a trip past the
     * Wilderness, its toll ran the search out of tiles before the cave's mouth).
     */
    fun zone(x: Int, y: Int): Int = when {
        wilderness(x, y) || y >= 6400 && wilderness(x, y - 6400) || x in 2240..2303 && y in 4672..4735 || x in 2880..3007 && y in 4352..4415 -> WILDERNESS
        x in 2304..2495 && y in 9600..9727 || x in 2112..2239 && y in 4544..4799 -> UNDERGROUND_PASS
        else -> 0
    }

    /** A step costs [COST] in a place too strong for the player, or in the dark without a light (its insects bite a hitpoint every other tick). */
    fun step(x: Int, y: Int, z: Int, view: PlayerView): Int =
        if (AREAS.any { view.combat < it.minCombat && it.has(x, y, z) } || !view.lit && core.game.world.map.zone.impl.DarkZone.isDark(x, y, z)) COST else 1
}
