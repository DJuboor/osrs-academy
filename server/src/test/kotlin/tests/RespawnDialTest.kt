package tests

import TestUtils
import content.skill.mining.MiningNode
import content.skill.woodcutting.WoodcuttingNode
import core.ServerConstants
import core.api.getVarp
import core.game.world.GameWorld
import core.game.world.repository.Repository
import platform.scaling.Preset
import platform.scaling.RespawnDial
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The respawn dial the academy client's Woodcutting and Mining timers read (RespawnDial.VARP). */
class RespawnDialTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun sentAtLoginInHundredths() {
        TestUtils.getMockPlayer("respawndial").use { p ->
            RespawnDial().login(p)
            Assertions.assertEquals(Math.round(Preset.double("respawn") * 100).toInt(), getVarp(p, RespawnDial.VARP))
        }
    }

    /** The timers' other half: how many the respawn counts online, bots too, again as it changes; a bot's client is none. */
    @Test fun thoseOnlineAreSentAsARespawnCountsThem() {
        TestUtils.getMockPlayer("respawncount").use { p ->
            RespawnDial().login(p)
            Assertions.assertEquals(Repository.players.size, getVarp(p, RespawnDial.ONLINE_VARP))
            TestUtils.getMockPlayer("respawncountbot", isBot = true).use { bot ->
                val ticks = GameWorld.ticks
                try { GameWorld.ticks = 50; RespawnDial().tick() } finally { GameWorld.ticks = ticks }
                val online = getVarp(p, RespawnDial.ONLINE_VARP)
                Assertions.assertEquals(Repository.players.size, online)
                Assertions.assertEquals(0, getVarp(bot, RespawnDial.ONLINE_VARP))
                // the client's sum (its Tree and Rock) is the world's own
                fun respawn(least: Int, most: Int) = platform.scaling.Scaling.resourceRespawn(least + (most - least) * online / ServerConstants.RESPAWN_FULL_WORLD)
                for (t in WoodcuttingNode.values()) Assertions.assertEquals(t.respawnDuration, respawn(t.minimumRespawn, t.maximumRespawn), t.name)
                for (r in MiningNode.values()) Assertions.assertEquals(r.respawnDuration, respawn(r.minimumRespawn, r.maximumRespawn), r.name)
            }
        }
    }
}
