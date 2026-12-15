package tests

import TestUtils
import content.activity.shootingstar.ShootingStar
import content.bots.ShootingStarBot
import core.game.bots.GeneralBotCreator
import core.game.world.GameWorld
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShootingStarBotsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun miners() = GameWorld.Pulser.currentPulses.count { (it as? GeneralBotCreator.BotScriptPulse)?.botScript is ShootingStarBot }

    /** Star after star, mined out to a sprite or replaced while standing, the world holds one star's three miners. */
    @Test fun everyStarSharesOneSetOfMiners() {
        val before = miners()
        val star = ShootingStar().apply { firstStar = false }
        star.fire()
        val bots = star.selfBots.toList()
        repeat(6) { n ->
            if (n % 2 == 0) { star.spawnSprite(); star.clearSprite() } // mined out: the sprite, then a new star
            star.clear(); star.rebuildVars(); star.fire()
        }
        assertEquals(3, star.selfBots.size)
        assertEquals(bots, star.selfBots, "the same three")
        assertEquals(before + 3, miners(), "three miners' scripts run, not three per star")
        star.clear()
    }

    /** Between stars a miner waits on its unreachable home tile, out of sight (the map, clients); at a star it is seen. */
    @Test fun aMinerParkedAtHomeIsUnseenAndOneAtAStarIsSeen() {
        val star = ShootingStar().apply { firstStar = false }
        star.fire()
        val miner = star.selfBots.first()
        miner.bot.location = ShootingStarBot.spawnLoc
        miner.tick()
        assertTrue(miner.bot.isInvisible, "parked at home")
        miner.bot.location = Location.create(3222, 3218, 0)
        miner.tick()
        assertFalse(miner.bot.isInvisible, "away from home, at a star")
        star.clear()
    }
}
