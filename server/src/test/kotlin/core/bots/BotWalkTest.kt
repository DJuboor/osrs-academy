package core.bots

import TestUtils
import core.game.bots.ScriptAPI
import core.game.node.entity.player.info.Rights
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A scripted bot's walk (ScriptAPI.walkTo) reaches its goal, also one diagonal step away: aimed along the line as
 * whole tiles of a unit vector, one diagonal step is floor(0.707) = 0 tiles, the bot's own tile.
 */
class BotWalkTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** Lumbridge's courtyard, and an open field north of Falador: nothing in the way of a step either side. */
    private val yard = Location(3222, 3218, 0)
    private val field = Location(2972, 3530, 0)

    private fun walk(name: String, from: Location, goal: Location, ticks: Int): Location =
        TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).use { bot ->
            bot.location = from
            val api = ScriptAPI(bot)
            repeat(ticks) {
                api.walkTo(goal)
                TestUtils.advanceTicks(1, false)
            }
            bot.location
        }

    @Test fun aGoalOneDiagonalStepAwayIsReached() {
        for ((i, step) in listOf(1 to 1, -1 to -1, 1 to -1, 2 to 1).withIndex()) {
            val goal = field.transform(step.first, step.second, 0)
            assertEquals(goal, walk("botwalk$i", field, goal, 6), "a walk to $step")
        }
    }

    @Test fun aFarGoalIsApproached() {
        val goal = yard.transform(60, 0, 0)
        val at = walk("botwalkfar", yard, goal, 10)
        assertTrue(at.x > yard.x + 5, "on its way: $at")
    }
}
