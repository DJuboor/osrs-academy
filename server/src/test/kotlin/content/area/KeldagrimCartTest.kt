package content.area

import TestUtils
import content.area.keldagrim.KeldagrimCartLogin
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The carts ride their tracks; a ride cut short (a logout or the world's restart mid-ride) left the character saved on
 *  the track, where no step leads off (ten hours at 2942,10175: walk_to from there to any tile answers "I can't reach that"). */
class KeldagrimCartTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun loggedInAt(name: String, at: Location): Location = TestUtils.getMockPlayer(name).use { p ->
        p.location = at
        KeldagrimCartLogin().login(p)
        p.location
    }

    @Test fun aCharacterSavedOnACartTrackIsSetDownAtTheStation() {
        assertEquals(KeldagrimCartLogin.STATION, loggedInAt("cartin", Location(2942, 10175, 0)), "where the ride in sets you down")
        assertEquals(KeldagrimCartLogin.STATION, loggedInAt("cartmid", Location(2925, 10175, 0)), "partway along it")
        assertEquals(KeldagrimCartLogin.STATION, loggedInAt("cartout", Location(2920, 10171, 0)), "on the ride out's track")
    }

    @Test fun aCharacterElsewhereInKeldagrimStaysPut() {
        val doorway = Location(2941, 10179, 0) // inside the factory's doorway
        assertEquals(doorway, loggedInAt("cartfine", doorway))
    }
}
