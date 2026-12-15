package tests

import TestUtils
import content.activity.shootingstar.ShootingStar
import core.game.bots.GeneralBotCreator
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShootingStarBotsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun bots() = GameWorld.Pulser.currentPulses.count { it is GeneralBotCreator.BotScriptPulse }

    /** A star is the players' to mine: star after star, at every size, no bot comes to mine it. */
    @Test fun noBotMinesAStar() {
        val before = bots()
        val star = ShootingStar().apply { firstStar = false }
        repeat(6) { n ->
            star.rebuildVars(); star.fire()
            if (n % 2 == 0) { star.spawnSprite(); star.clearSprite() }
            star.clear()
        }
        assertEquals(before, bots())
    }
}
