package core.rl

import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.bountyhunter.CraterType
import core.game.world.map.Location
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.rl.Bounty

/**
 * The `bounty` task's exit: a side at any crater's entry point stands beside its nearest portal, so leaving opens
 * there as a person's Exit click does. A portal is two tiles long from the south-west tile the map holds; from the entry
 * points beyond its far end (15 of each crater's 30) the tile beside it is two off that corner, where the old rule (one
 * tile of the corner) never opened the exit and the walk to the corner could not close in. Its own class: reading the
 * map registers the activity, which would move the lines KernelBountyGoldenTest records.
 */
class BountyPortalTest {
    companion object {
        init { KernelGoldenTest }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
    }

    @Test fun everyEntryPointStandsBesideItsPortal() {
        Bounty.ready()
        val f = BountyHunterActivity::class.java.getDeclaredField("EXIT_OFFSETS").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val entries = (f.get(null) as Array<Any>).map { it as core.game.world.map.Point }
        var far = 0
        for (c in CraterType.values()) for (e in entries) {
            val at = Location.create(c.zone.southWestX + e.x, c.zone.southWestY + e.y, 0)
            val portal = Bounty.portals[c]!!.minByOrNull { maxOf(Math.abs(at.x - it.x), Math.abs(at.y - it.y)) }!!
            assertEquals(2, Bounty.portalSize.getValue(portal).let { it.first * it.second }, "$portal's footprint")
            assertTrue(Bounty.atPortal(at, portal), "$c's entry point $at beside its portal $portal ${Bounty.portalSize[portal]}")
            if (maxOf(Math.abs(at.x - portal.x), Math.abs(at.y - portal.y)) > 1) far++
        }
        assertEquals(3 * 15, far, "entry points beyond one tile of their portal's corner")
    }
}
