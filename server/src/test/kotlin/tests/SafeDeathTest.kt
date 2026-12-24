package tests

import MockPlayer
import TestUtils
import content.area.desert.RugMerchantDialogue
import content.minigame.fistofguthix.FogLobby
import content.minigame.fistofguthix.FogLobbyPlugin
import content.minigame.fistofguthix.FogMatch
import content.minigame.inferno.Inferno
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsGameArea
import content.minigame.soulwars.SoulWarsTeam
import content.minigame.soulwars.SoulWarsWaitingArea
import content.minigame.stealingcreation.StealingCreationLobby
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.impl.PulseManager
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.IronmanMode
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A death that began in a safe game stays safe when the game ends under it: a Hardcore Iron Man is still one. And no one is left unable to be hurt. */
class SafeDeathTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(SoulWarsWaitingArea(), SoulWarsGameArea(), FogLobbyPlugin())) ClassScanner.loadContentInterface(c)
        }
    }

    private fun hardcore(name: String): MockPlayer = TestUtils.getMockPlayer(name, IronmanMode.HARDCORE, Rights.REGULAR_PLAYER)

    /** Lets the world turn, landing any teleport the way the client's update would. */
    private fun settle(ticks: Int, vararg ps: MockPlayer) = repeat(ticks) {
        TestUtils.advanceTicks(1, false)
        for (p in ps) p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun kill(p: MockPlayer) {
        p.skills.lifepoints = 0
        DeathTask.startDeath(p, null)
        assertTrue(DeathTask.isDead(p), "dying")
    }

    private fun assertStillHardcore(p: MockPlayer) {
        settle(TestUtils.PLAYER_DEATH_TICKS, p)
        assertFalse(DeathTask.isDead(p), "the death is over")
        assertTrue(p.skills.lifepoints > 0, "alive")
        assertEquals(IronmanMode.HARDCORE, p.ironmanManager.mode)
    }

    @Test fun soulWarsEndingUnderADeath() = hardcore("safe-sw").use { p ->
        SoulWarsGame.reset()
        p.location = SoulWarsTeam.BLUE.spawnRoom.randomWalkableLoc
        SoulWarsGame.playing.getValue(SoulWarsTeam.BLUE).add(p)
        p.properties.isSafeZone = true
        kill(p)
        SoulWarsGame.leave(p)
        assertStillHardcore(p)
    }

    @Test fun stealingCreationEndingUnderADeath() {
        val ps = listOf("safe-sc1", "safe-sc2", "safe-sc3", "safe-sc4").map { hardcore(it) }
        try {
            StealingCreationLobby.blue.addAll(ps.take(2)); StealingCreationLobby.red.addAll(ps.drop(2))
            val game = StealingCreationLobby.start()
            settle(2, *ps.toTypedArray())
            kill(ps[0])
            game.end()
            assertStillHardcore(ps[0])
        } finally { ps.forEach { it.close() } }
    }

    @Test fun fistOfGuthixEndingUnderADeath() = hardcore("safe-fog1").use { a -> hardcore("safe-fog2").use { b ->
        val m: FogMatch = FogLobby.start(a, b)
        settle(2, a, b)
        kill(a)
        m.forfeit(b)
        assertStillHardcore(a)
    } }

    @Test fun zukDyingWithThePlayer() = hardcore("safe-zuk").use { p ->
        val run = Inferno.enter(p, 69)
        settle(2, p)
        kill(p)
        run.won()
        assertStillHardcore(p)
    }

    /** A world's stop takes a player mid-death out of the game they were in: they don't log in dead, and die for real. */
    @Test fun aWorldsStopUnderASafeDeathLeavesNoOneDead() {
        val p = hardcore("safe-stop")
        val run = Inferno.enter(p, 5)
        settle(2, p)
        kill(p)
        p.close() // DisconnectionQueue.clear: the forced way out
        assertTrue(p.skills.lifepoints > 0, "saved alive")
        assertEquals(Inferno.OUTSIDE, p.location)
        run.end()
    }

    /** Pest Control and Clan Wars call a death off as they end: also a fighter's, whose stopped attack is still on file. */
    @Test fun aDeathCalledOffEndsAtOnceForAFighterToo() = hardcore("safe-cancel").use { p ->
        p.properties.isSafeZone = true
        p.properties.safeRespawn = p.location
        p.pulseManager.run(object : Pulse(1, p) { override fun pulse() = false })
        kill(p)
        PulseManager.cancelDeathTask(p)
        assertFalse(DeathTask.isDead(p), "called off")
        p.properties.isSafeZone = false
        assertStillHardcore(p)
    }

    /** A carpet ride keeps off harm for the ride, not for as long as the world has been up. */
    @Test fun aCarpetRideGivesNoLastingImmunity() = TestUtils.getMockPlayer("rug-rider").use { p ->
        val before = GameWorld.ticks
        GameWorld.ticks = 1_000_000
        try {
            RugMerchantDialogue.RugDestination.UZER.travel(RugMerchantDialogue.RugDestination.SHANTAY_PASS, p)
            val left = p.impactHandler.disabledTicks - GameWorld.ticks
            assertTrue(left in 1..1000, "$left ticks without harm")
        } finally { GameWorld.ticks = before }
    }
}
