package content.area.waterbirth

import TestUtils
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpinolypTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun eachSpinolypHasItsOwnNextAttack() {
        val a = SpinolypNPC(2894, Location(2908, 4435, 0)); val b = SpinolypNPC(2894, Location(2924, 4436, 0))
        assertTrue(a.getSwingHandler(false) !== b.getSwingHandler(false), "one handler for every Spinolyp: one's swing picks another's next attack")
    }
}
