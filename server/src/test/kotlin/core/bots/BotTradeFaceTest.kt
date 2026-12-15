package core.bots

import MockPlayer
import TestUtils
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.world.map.Location
import core.game.world.update.flag.EntityFlag
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.bots.BotTrade
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot

/** A bot faces whoever it trades, and lets go once the trade is over: a face sticks, and a bot's walk never clears it. */
class BotTradeFaceTest {
    companion object { init { TestUtils.preTestSetup(); core.game.ge.GEDB.init("ge_test.db") } }

    private val yard = Location(3222, 3218, 0)

    private fun bot(name: String) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER, isBot = true).also { it.location = yard }
        .let { MinigameBot(it, BotProfile("CROWD", emptyMap(), 0, 0.5, Competence.NOVICE)) }

    private fun facing(p: Player) = p.updateMasks.academySynced(EntityFlag.FaceEntity)

    @Test fun aBotLetsGoOfAPersonWhoseRequestIsOver() {
        val bot = bot("facebot")
        BotTrade.enlist(bot)
        TestUtils.getMockPlayer("faceperson", rights = Rights.REGULAR_PLAYER).use { person ->
            person.location = yard.transform(2, 0, 0)
            BotTrade.requested(bot.player, person)
            assertTrue(BotTrade.think(bot), "the request has its attention")
            assertSame(person, facing(bot.player), "it turns to the one who asked")
            person.location = yard.transform(30, 0, 0) // walked off: the request lapses
            BotTrade.think(bot)
            BotTrade.think(bot) // the next tick's
            assertNull(facing(bot.player), "and lets go once it lapses")
        }
        (bot.player as MockPlayer).close()
    }

    @Test fun aCrowdBotLetsGoOfItsPartnerOnceTheirTradeIsOver() {
        val bot = bot("facecrowd")
        val other = bot("facecrowdother")
        bot.memory["crowd:partner"] = other
        BotTrade.face(bot, other.player)
        BotTrade.think(bot)
        assertSame(other.player, facing(bot.player), "faces its partner while they trade")
        bot.memory.remove("crowd:partner")
        BotTrade.think(bot)
        assertNull(facing(bot.player), "and lets go after")
        (bot.player as MockPlayer).close()
        (other.player as MockPlayer).close()
    }
}
