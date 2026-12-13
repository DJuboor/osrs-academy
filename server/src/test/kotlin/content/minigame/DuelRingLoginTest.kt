package content.minigame

import TestUtils
import content.minigame.duel.DuelArea
import content.minigame.duel.DuelRingLogin
import core.game.world.map.Location
import core.cache.def.impl.SceneryDefinition
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A restart mid-duel saved the fighter inside the ring, where with no duel running nothing works: no step, no button,
 *  no drop, no teleport (at 3345,3254 in the north-west ring). */
class DuelRingLoginTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun loggedInAt(name: String, at: Location): Location = TestUtils.getMockPlayer(name).use { p ->
        p.location = at
        DuelRingLogin().login(p)
        p.location
    }

    @Test fun aCharacterSavedInADuelRingIsSetDownInTheLobby() {
        for ((name, at) in listOf("ringnw" to Location(3345, 3254, 0), "ringse" to Location(3377, 3213, 0))) {
            val l = loggedInAt(name, at)
            assertTrue(DuelArea.RESPAWN_LOCATIONS.contains(l), "$name: set down in the lobby, not left at $l")
        }
    }

    @Test fun aCharacterBetweenTheRingsOrInTheLobbyStaysPut() {
        val between = Location(3360, 3251, 0) // the walk between the rings, where spectators stand
        assertEquals(between, loggedInAt("ringgap", between))
        val lobby = Location(3376, 3272, 0)
        assertEquals(lobby, loggedInAt("ringlobby", lobby))
    }

    /** One left standing in a ring with no duel running is set down in the lobby on the world's next tick, not only at
     *  their next login; an RL arena duellist between matches stays (its match ends where it stands). */
    @Test fun aCharacterInARingWithNoDuelIsSetDownInTheLobbyOnTheTick() {
        TestUtils.getMockPlayer("ringtick").use { p ->
            p.location = Location(3378, 3251, 0)
            DuelRingLogin().tick()
            val to = p.properties.teleportLocation
            assertTrue(to != null && DuelArea.RESPAWN_LOCATIONS.contains(to), "set down in the lobby, not left at ${p.location} ($to)")
        }
        TestUtils.getMockPlayer("rl_ringtick").use { p ->
            p.location = Location(3378, 3251, 0)
            p.setAttribute(platform.rl.Duel.ARENA, true)
            DuelRingLogin().tick()
            assertEquals(null, p.properties.teleportLocation, "an RL duellist stays in its ring")
        }
    }

    /** A duel's winner leaves the ring by its duel's own teleport (a tournament round's: to the lobby), set before the
     *  teleport lands and after its duel let go of it: the tick leaves that teleport as it is. */
    @Test fun aWinnerOnItsWayOutOfTheRingKeepsItsTeleport() {
        TestUtils.getMockPlayer("ringwinner").use { p ->
            p.location = Location(3378, 3251, 0)
            val lobby = content.minigame.duel.Tournament.LOBBY_LANDING
            p.teleport(lobby)
            DuelRingLogin().tick()
            assertEquals(lobby, p.properties.teleportLocation)
        }
    }

    /** The ring's Entrance gates carry Forfeit as its trapdoor does, and it forfeits as the trapdoor does (a resident
     *  clicked them and nothing came of it). */
    @Test fun theRingsEntrancesForfeitAsItsTrapdoorDoes() {
        ClassScanner.definePlugin(DuelArea.ForfeitTrapdoorPlugin())
        for (id in listOf(3203, 3111, 3112, 3113, 3114)) {
            assertEquals("Forfeit", SceneryDefinition.forId(id).options?.firstOrNull { it != null }, "$id")
            assertNotNull(SceneryDefinition.forId(id).handlers["option:forfeit"], "$id: Forfeit does something")
        }
    }
}
