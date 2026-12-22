package content

import TestUtils
import content.minigame.greatorbproject.*
import core.game.bots.GBCTick
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Great Orb Project's bots about one person who never lifts a wand. */
class GreatOrbBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(OrbProjMinigame(), GBCTick())) ClassScanner.loadContentInterface(c)
        }
    }

    @Test
    fun bots_make_even_sides_with_the_person_and_both_score_at_the_first_altars() {
        TestUtils.getMockPlayer("orb-idle").use { p ->
            fun settle() {
                for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
                TestUtils.advanceTicks(1, false)
                p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
            }
            p.location = OrbProjUtils.guildStartLoc
            p.inventory.clear(); p.equipment.clear()
            OrbProjLobby.lobbyTimer = 5
            assertTrue(OrbProjLobby.joinLobby(p, Team.GREEN))
            var t = 0
            while (OrbProjSession.active == null && t++ < 100) settle()
            val s = requireNotNull(OrbProjSession.active) { "the lobby never started a game" }
            assertEquals(6, s.participants.size, "three a side, the person one of them")
            var green = 0; var yellow = 0; var altar = 0
            t = 0
            while (altar < 3 && t++ < 700) {
                if (s.isWaitingForNextRound) s.handlePortal(p)
                val before = s.currentAltarIndex
                settle()
                if (s.currentRound != null && s.currentAltarIndex != altar) altar = s.currentAltarIndex
                if (before == s.currentAltarIndex && s.currentRound != null) { green = maxOf(green, s.greenScore); yellow = maxOf(yellow, s.yellowScore) }
            }
            assertTrue(green > 0 && yellow > 0, "green $green yellow $yellow over the first altars")
        }
    }
}
