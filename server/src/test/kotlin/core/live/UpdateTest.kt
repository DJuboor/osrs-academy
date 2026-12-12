package core.live

import TestUtils
import core.ServerConstants
import core.game.system.SystemManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Update

/** `just ship`'s countdown (platform.live.Update): only real players hold a ship to the engine's two-minute timer. */
class UpdateTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** The countdown called off: the state is back to active, though the engine's worker, which a JVM starts once, may refuse to start again. */
    private fun cancel() = try { SystemManager.getUpdater().cancel() } catch (_: IllegalThreadStateException) {}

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
            } finally { cancel() }
        }
    }

    /** While the countdown runs no new floor, boss fight or round starts: each one's way in says why. */
    @Test fun noNewFloorOrBossFightStartsWhileTheCountdownRuns() {
        TestUtils.getMockPlayer("upd_entry").use { p ->
            assertNull(Update.refusal("dungeon floors"))
            try {
                assertEquals(120, Update.countdown(120, "drain"))
                assertEquals("A system update is coming: no new dungeon floors until it's done.", content.minigame.dungeoneering.Dungeon.canEnter(p))
                assertTrue(Update.refuse(p, "boss fights"))
            } finally { cancel() }
            assertTrue(content.minigame.dungeoneering.Dungeon.canEnter(p)?.startsWith("A system update") != true, "after it, the floor's own checks only")
        }
    }

    /** A duel under way, a Trouble Brewing game and a trek are what the restart would end, as a boss fight is; a trek
     *  does not set off while the countdown runs. */
    @Test fun aDuelABrewingGameAndATrekAreInside() {
        TestUtils.getMockPlayer("upd_duel").use { a ->
            TestUtils.getMockPlayer("upd_duel2").use { b ->
                assertNull(Update.inside(a))
                val s = content.minigame.duel.DuelSession.academyStart(a, b, false)
                try { assertEquals("a duel", Update.inside(a)); assertEquals("a duel", Update.inside(b)) }
                finally { a.removeExtension(content.minigame.duel.DuelSession::class.java); b.removeExtension(content.minigame.duel.DuelSession::class.java); s.setAcceptState(0) }
            }
        }
        TestUtils.getMockPlayer("upd_brew").use { p ->
            val tb = content.minigame.troublebrewing.TroubleBrewing
            tb.crews[p] = content.minigame.troublebrewing.TroubleBrewing.Crew(content.minigame.troublebrewing.TroubleBrewing.Team.RED)
            try { assertEquals("a minigame round", Update.inside(p)) } finally { tb.crews.remove(p) }
        }
        TestUtils.getMockPlayer("upd_trek").use { p ->
            val trek = content.minigame.templetrekking.TempleTrekking
            try {
                assertEquals(120, Update.countdown(120, "drain"))
                trek.start(p, trek.FOLLOWERS.first(), 0)
                assertNull(trek.trek(p), "no trek sets off")
            } finally { cancel() }
            p.setAttribute(trek.ATTR_TREK, content.minigame.templetrekking.TempleTrekking.Trek(p, trek.FOLLOWERS.first(), 0))
            try { assertEquals("a trek", Update.inside(p)) } finally { p.removeAttribute(trek.ATTR_TREK) }
        }
    }

    /** A person inside a boss fight holds the countdown at a minute or more, two minutes at a time, never past five
     *  minutes from its start; once they are out it runs on. */
    @Test fun theCountdownWaitsForThoseInsideUpToItsCap() {
        TestUtils.getMockPlayer("upd_inside").use { p ->
            p.location = content.boss.instances.BossInstances.room("graardor").inside
            assertEquals("a boss fight", Update.inside(p))
            val u = SystemManager.getUpdater()
            fun left(seconds: Int) { u.ticksPassed = u.delay - (seconds * 1000L / ServerConstants.TICK_MS).toInt() }
            try {
                Update.countdown(120, "drain")
                val t0 = System.currentTimeMillis()
                Update.tick(t0)
                assertTrue(Update.remaining() in 110..120, "above the hold: untouched")
                left(30); Update.tick(t0 + 90_000)
                assertTrue(Update.remaining() in 115..120, "held: ${Update.remaining()}")
                // near the cap it is held only to the cap
                left(30); Update.tick(t0 + Update.CAP_S * 1000L - 45_000)
                assertTrue(Update.remaining() in 40..45, "to the cap: ${Update.remaining()}")
                left(20); Update.tick(t0 + Update.CAP_S * 1000L - 10_000)
                assertTrue(Update.remaining() <= 20, "at the cap it runs out")
                // out of the room before the cap: it runs on
                p.location = core.game.world.map.Location.create(3222, 3218, 0)
                assertNull(Update.inside(p))
                left(30); Update.tick(t0 + 120_000)
                assertTrue(Update.remaining() <= 30, "nobody inside: it runs on")
            } finally { cancel() }
        }
    }
}
