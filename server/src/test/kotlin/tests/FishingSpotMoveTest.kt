package tests

import TestUtils
import content.skill.fishing.FishSpots
import content.skill.fishing.FishingNPC
import core.api.setAttribute
import core.game.node.entity.npc.NPC
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/** A fishing spot whose time is up moves, every time: the client's timer counts down to it. */
class FishingSpotMoveTest {
    init { TestUtils.preTestSetup() }

    @Test fun aSpotWhoseTimeIsUpAlwaysMoves() {
        val behavior = FishingNPC()
        val spot = NPC(309, FishSpots.CATHERBY.locations[0])
        setAttribute(spot, "fishing:spot", FishSpots.CATHERBY)
        repeat(20) {
            val was = spot.location
            setAttribute(spot, "fishing:switchdelay", -1)
            behavior.tick(spot)
            spot.properties.teleportLocation?.let { to -> spot.location = to; spot.properties.teleportLocation = null }
            assertNotEquals(was, spot.location)
        }
    }
}
