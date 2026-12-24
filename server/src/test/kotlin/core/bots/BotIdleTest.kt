package core.bots

import MockPlayer
import TestUtils
import core.game.node.entity.player.info.Rights
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot

/** A minigame bot waiting about a place stands, as people do, and takes a few steps only now and then. */
class BotIdleTest {
    companion object {
        init { TestUtils.preTestSetup() }
        /** Lumbridge's courtyard: open ground to stand about on. */
        val YARD = Location(3222, 3218, 0)
    }

    private fun bot(name: String, at: Location) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also { it.location = at }
        .let { MinigameBot(it, BotProfile("CROWD", emptyMap(), 0, 0.5, Competence.NOVICE)) }

    @Test fun aWaitingBotStandsMostOfTheTime() {
        val bot = bot("bot-idle-wait", YARD)
        var walks = 0
        repeat(300) {
            if (!bot.fumble()) bot.idleAround(YARD, 2)
            if (bot.player.walkingQueue.hasPath()) walks++
            bot.player.walkingQueue.reset() // each walk counted once, the bot still where it waits
            TestUtils.advanceTicks(1, false)
        }
        // a few steps every 30 to 100 ticks at most, dithers included
        assertTrue(walks in 1..10, "$walks walks in 300 ticks of waiting")
        (bot.player as MockPlayer).close()
    }

    @Test fun aWaitingBotShiftsAStepOrTwoNotAcrossTheArea() {
        val bot = bot("bot-idle-step", YARD)
        var steps = 0
        repeat(600) {
            bot.idleAround(YARD, 4)
            bot.player.walkingQueue.queue.peekLast()?.let { end ->
                val far = maxOf(Math.abs(end.x - bot.player.location.x), Math.abs(end.y - bot.player.location.y))
                assertTrue(far <= 2, "a waiting bot walked $far tiles")
                steps++
            }
            bot.player.walkingQueue.reset()
            TestUtils.advanceTicks(1, false)
        }
        assertTrue(steps > 0, "it never moved in 600 ticks")
        (bot.player as MockPlayer).close()
    }

    @Test fun aBotFarFromWhereItWaitsWalksOverAtOnce() {
        val bot = bot("bot-idle-far", YARD.transform(0, -16, 0))
        bot.idleAround(YARD, 2)
        assertTrue(bot.player.walkingQueue.hasPath(), "it stood 16 tiles from where it waits")
        (bot.player as MockPlayer).close()
    }

    @Test fun aBotJustOutsideWhereItWaitsWalksIn() {
        val bot = bot("bot-idle-edge", YARD.transform(0, -6, 0))
        var walked = false
        repeat(600) { // a try every 30 to 100 ticks, some at a tile it can't stand on
            bot.idleAround(YARD, 2)
            walked = walked || bot.player.walkingQueue.queue.peekLast()?.let { Location(it.x, it.y, 0).withinDistance(YARD, 2) } == true
            bot.player.walkingQueue.reset()
            TestUtils.advanceTicks(1, false)
        }
        assertTrue(walked, "it stood a few tiles outside for 600 ticks")
        (bot.player as MockPlayer).close()
    }
}
