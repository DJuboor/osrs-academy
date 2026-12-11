package content

import TestUtils
import core.game.world.map.Direction
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.nav.noraSees

/** Witch's House: an agent's travel through the garden foresees Nora T. Hagg's pacing and waits out of her sight. */
class WitchsHouseTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun row(vararg xs: Int) = xs.map { Location(it, 3463, 0) }

    @Test
    fun travel_foresees_nora_seeing_a_player_ahead_of_her_and_not_one_behind() {
        assertTrue(noraSees(Location(2910, 3463, 0), Direction.EAST, row(2912, 2913), 1), "two tiles ahead of her in her stretch")
        assertFalse(noraSees(Location(2912, 3463, 0), Direction.EAST, row(2910, 2909, 2908), 1), "behind her, walking away")
        // she turns at the path's east end and comes back: a player waiting west of her is seen once she does
        assertTrue(noraSees(Location(2928, 3463, 0), Direction.EAST, row(2927, 2927, 2927, 2927, 2927, 2927), 1), "after her turn")
    }
}
