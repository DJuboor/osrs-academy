package content

import TestUtils
import content.minigame.troublebrewing.*
import content.minigame.troublebrewing.TroubleBrewing.Team
import core.game.node.entity.skill.Skills
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.troublebrewing.TroubleBrewingBots

/** Trouble Brewing's crews of bots, with one person signed on who never lifts a hand. */
class TroubleBrewingBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(TroubleBrewingListeners(), TroubleBrewingHooks(), TroubleBrewingArea(), MinigameBotsTicker())) ClassScanner.loadContentInterface(c)
            ClassScanner.definePlugin(content.scenery.FieldPickingPlugin())
        }
    }

    @AfterEach fun off() {
        if (TroubleBrewing.running) TroubleBrewing.end()
        MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear()
        TroubleBrewingBots.clear()
    }

    @Test
    fun bots_fill_both_crews_make_bottles_and_sign_on_again_once_paid() {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["tb"] = 10
        TroubleBrewing.intervalTicks = 0
        TroubleBrewing.gameTicks = 1200
        TestUtils.getMockPlayer("tb-crew").use { p ->
            p.location = TroubleBrewing.LOBBY
            p.skills.setStaticLevel(Skills.COOKING, 60); p.skills.setLevel(Skills.COOKING, 60)
            fun settle() {
                // the island stays awake, as the client of anyone on it keeps it
                for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
                TestUtils.advanceTicks(1, false)
                p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
            }
            repeat(40) { settle() }
            repeat(2) { game ->
                p.inventory.clear() // the last game's pay
                assertTrue(TroubleBrewing.join(p, Team.RED), "the person signs on for game $game")
                var t = 0
                while (!TroubleBrewing.running && t++ < 400) settle()
                assertTrue(TroubleBrewing.running, "no game $game: nobody signed on for the other crew")
                // the last few sign on as the game starts and go straight in
                repeat(150) { settle() }
                for (team in Team.values()) assertTrue(TroubleBrewing.players(team).size >= 4, "$team has ${TroubleBrewing.players(team).size} in game $game")
                if (game == 1) return@repeat
                val made = HashMap<Team, Int>()
                while (TroubleBrewing.running) { for (team in Team.values()) made[team] = TroubleBrewing.stills.getValue(team).score; settle() }
                for (team in Team.values()) assertTrue((made[team] ?: 0) > 0, "bottles made: $made")
                repeat(5) { settle() }
            }
        }
    }
}
