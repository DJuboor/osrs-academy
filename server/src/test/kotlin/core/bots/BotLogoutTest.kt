package core.bots

import TestUtils
import core.api.teleport
import core.game.bots.AIPlayer
import core.game.world.map.Location
import core.game.world.update.UpdateSequence
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * A bot logged out with a teleport still pending is gone from every chunk: its last tick ran the teleport after the
 * logout and put it into the chunk it was sent to, where nothing took it out again; every Barbarian Assault bot released
 * at a wave's end and logged out in the same tick stayed in the lobby's chunks, and with it the wave its last walk aimed at.
 */
class BotLogoutTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test
    fun a_bot_logged_out_with_a_teleport_pending_is_in_no_chunk() {
        val bot = AIPlayer(Location(3222, 3218, 0))
        TestUtils.advanceTicks(1, false) // in the world: one logged out in the tick it logged in is another bug (InitializingNodeList)
        val to = Location(3210, 3240, 0)
        teleport(bot, to)
        AIPlayer.deregister(bot.uid)
        TestUtils.advanceTicks(2, false)
        assertFalse(to.chunk.players.any { it === bot }, "the bot still in the chunk it was sent to")
        assertFalse(Location(3222, 3218, 0).chunk.players.any { it === bot }, "the bot still in the chunk it left")
    }

    @Test
    fun a_bot_logged_out_in_the_tick_it_logged_in_stays_out() {
        val bot = AIPlayer(Location(3222, 3218, 0))
        AIPlayer.deregister(bot.uid)
        TestUtils.advanceTicks(2, false)
        assertFalse(UpdateSequence.renderablePlayers.any { it === bot }, "the bot came back into the tick")
        assertFalse(bot.isActive, "the bot still ticks")
    }
}
