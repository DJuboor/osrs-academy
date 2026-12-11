package content

import TestUtils
import content.area.wilderness.WildernessDitchPlugin
import content.area.wilderness.WildernessInterfacePlugin
import core.game.component.Component
import core.game.node.entity.player.link.WarningMessages
import core.game.node.entity.player.link.WarningMessages.WILDERNESS_DITCH
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Wilderness ditch's warning (interface 382) and the Doomsayer's switch for it (varp 1045, index 7). */
class WildernessWarningTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val ditch = Scenery(23271, Location.create(3087, 3520, 0), 10, 0)

    @Test fun jumpingInShowsTheWarningAndCountsItUntilItCanBeTurnedOff() {
        TestUtils.getMockPlayer("wild-warn").use { p ->
            p.location = Location.create(3087, 3519, 0)
            for (seen in 1..WarningMessages.CAN_TOGGLE + 2) {
                WildernessDitchPlugin().handleDitch(p, ditch)
                assertEquals(382, p.interfaceManager.opened?.id, "no warning on jump $seen")
                p.interfaceManager.close()
            }
            assertEquals(WarningMessages.CAN_TOGGLE, WarningMessages.state(p, WILDERNESS_DITCH))
            assertEquals(true, p.saveVarp[1045], "the warning's count is not saved")
        }
    }

    // the overlay's close went out, but the server kept it as the open overlay: a lever out showed 'Level: 51' in Ardougne
    @Test fun leavingTheWildernessClearsItsLevelOverlay() {
        TestUtils.getMockPlayer("wild-leave").use { p ->
            p.location = Location.create(3154, 3923, 0)
            core.game.world.map.zone.impl.WildernessZone.show(p)
            assertEquals(381, p.interfaceManager.overlay?.id)
            core.game.world.map.zone.impl.WildernessZone.getInstance().leave(p)
            assertEquals(null, p.interfaceManager.overlay)
        }
    }

    @Test fun theWarningCannotBeTurnedOffBeforeItHasBeenSeenEnough() {
        TestUtils.getMockPlayer("wild-early").use { p ->
            WarningMessages.seen(p, WILDERNESS_DITCH)
            WarningMessages.toggle(p, WILDERNESS_DITCH)
            assertFalse(WarningMessages.isOff(p, WILDERNESS_DITCH))
        }
    }

    @Test fun dontAskAgainTurnsItOffThenTheJumpIsStraightAndTheDoomsayerTurnsItBackOn() {
        TestUtils.getMockPlayer("wild-off").use { p ->
            repeat(WarningMessages.CAN_TOGGLE) { WarningMessages.seen(p, WILDERNESS_DITCH) }
            p.location = Location.create(3087, 3519, 0)
            WildernessDitchPlugin().handleDitch(p, ditch)
            WildernessInterfacePlugin().handle(p, Component(382), 0, 28, -1, -1) // "Don't ask me this again"
            assertTrue(WarningMessages.isOff(p, WILDERNESS_DITCH))
            p.interfaceManager.close()

            WildernessDitchPlugin().handleDitch(p, ditch)
            assertTrue(p.interfaceManager.opened?.id != 382, "the warning showed while off")

            // the Doomsayer's "Wilderness Ditch" (583:67) is the same warning
            assertEquals(WILDERNESS_DITCH, WarningMessages.indexForButton(67))
            WarningMessages.toggle(p, WarningMessages.indexForButton(67))
            assertFalse(WarningMessages.isOff(p, WILDERNESS_DITCH))
        }
    }

    @Test fun jumpingOutOfTheWildernessNeverWarns() {
        TestUtils.getMockPlayer("wild-out").use { p ->
            p.location = Location.create(3087, 3523, 0)
            WildernessDitchPlugin().handleDitch(p, ditch)
            assertTrue(p.interfaceManager.opened?.id != 382)
            assertEquals(0, WarningMessages.state(p, WILDERNESS_DITCH))
        }
    }
}
