package core.agent.nav

import TestUtils
import core.api.getVarp
import core.api.setVarp
import core.game.world.GameWorld
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.nav.PlayerView
import platform.agent.nav.Req
import platform.agent.nav.RoutePreview

class RoutePreviewTest {
    @Test fun theShantayPassWaivesOnlyTheDesertCharge() {
        val crossing = Req.Any(listOf(Req.Item(setOf(1854), "a Shantay pass"), Req.Coins(5)))
        val trip = listOf(Req.Coins(30), crossing)
        val preview = RoutePreview()
        fun view(vararg carried: Int) = PlayerView(IntArray(25), emptyMap(), 30, carried.toSet(), true)
        assertEquals(35L, preview.fare(trip, view()))
        assertEquals(30L, preview.fare(trip, view(1854)))
        assertEquals(5L, preview.fare(listOf(Req.Any(listOf(Req.Coins(10), crossing))), view()))
        assertEquals(0L, preview.fare(emptyList(), view()))
    }

    /** /route off, the world map's Clear route: the line, the arrow the route put up and a plan still on its way. */
    @Test fun offTakesTheRouteItsArrowAndOneStillPlanned() {
        TestUtils.preTestSetup()
        val preview = RoutePreview()
        TestUtils.getMockPlayer("routeoff").use { p ->
            p.setAttribute("route:drawn", mapOf("dest" to listOf(3200, 3200, 0)))
            setVarp(p, RoutePreview.VARP, 3)
            preview.mark(p, Location.create(3200, 3200, 0))
            val slot = p.getAttribute("route:slot", -1)
            assertNotNull(p.hintIconManager.getIcon(slot))
            val asked = GameWorld.ticks + 10
            p.setAttribute("route:next", asked)
            preview.off(p)
            assertEquals(0, getVarp(p, RoutePreview.VARP))
            assertTrue(RoutePreview.drawn(p).isEmpty())
            assertNull(p.hintIconManager.getIcon(slot))
            assertEquals(asked + 1, p.getAttribute("route:next", 0), "the plan on its way is no longer the one asked for")
            preview.off(p) // none on show: nothing to do
        }
    }

    /** An arrow another feature put up since in the same place is not the route's to take. */
    @Test fun offLeavesAnotherArrowAlone() {
        TestUtils.preTestSetup()
        val preview = RoutePreview()
        TestUtils.getMockPlayer("routeoff2").use { p ->
            preview.mark(p, Location.create(3200, 3200, 0))
            val slot = p.getAttribute("route:slot", -1)
            core.game.node.entity.player.link.HintIconManager.removeHintIcon(p, slot)
            core.game.node.entity.player.link.HintIconManager.registerHintIcon(p, Location.create(3210, 3210, 0), 1, -1, slot, 40, 3)
            preview.off(p)
            assertNotNull(p.hintIconManager.getIcon(slot))
        }
    }
}
