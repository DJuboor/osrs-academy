package core.agent.nav

import org.junit.jupiter.api.Assertions.assertEquals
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
}
