package core.live

import TestUtils
import core.ServerConstants
import core.game.system.SystemManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Update

/** `just ship`'s countdown (platform.live.Update): only real players hold a ship to the engine's two-minute timer. */
class UpdateTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun botsResidentsAndArenaFightersAreNotRealPlayers() {
        TestUtils.getMockPlayer("upd_person").use { person ->
            TestUtils.getMockPlayer("upd_bot", isBot = true).use { bot ->
                TestUtils.getMockPlayer("upd_resident").use { resident ->
                    val own = resident.details.session
                    resident.details.session = platform.agent.AgentSession("upd_resident")
                    try {
                        assertEquals(1, Update.realPlayers(listOf(person, bot, resident, null)))
                        assertEquals(0, Update.realPlayers(listOf(bot, resident)))
                    } finally { resident.details.session = own }
                }
            }
        }
    }

    /** A character its person's own AI plays with no client is theirs: it gets the update timer (a
     *  ship restarted the world at once and dropped its dungeon floor unwarned). */
    @Test fun aPersonsOwnAiWithNoClientIsARealPlayer() {
        TestUtils.getMockPlayer("upd_ownai").use { p ->
            val own = p.details.session
            p.details.session = platform.agent.AgentSession("upd_ownai")
            platform.agent.PlayerMcp.clientless.add("upd_ownai")
            try {
                assertEquals(1, Update.realPlayers(listOf(p)))
            } finally { platform.agent.PlayerMcp.clientless.remove("upd_ownai"); p.details.session = own }
        }
    }

    @Test fun aRealPlayerOnlineStartsTheTimerAndNoneRestartsAtOnce() {
        assertEquals(0, Update.countdown(120, "nobody is here"), "no real player: no timer")
        assertTrue(!SystemManager.isUpdating())
        TestUtils.getMockPlayer("upd_waiting").use {
            try {
                assertEquals(120, Update.countdown(120, "the friends' client"))
                assertTrue(SystemManager.isUpdating())
                assertEquals((120_000 / ServerConstants.TICK_MS).toInt(), SystemManager.getUpdater().delay)
            } finally { SystemManager.getUpdater().cancel() }
        }
    }
}
