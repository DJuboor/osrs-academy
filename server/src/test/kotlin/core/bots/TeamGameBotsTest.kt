package core.bots

import TestUtils
import content.minigame.castlewars.*
import content.minigame.soulwars.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.castlewars.CastleWarsBots
import platform.bots.minigames.soulwars.SoulWarsBots

/** Castle Wars' and Soul Wars' bots: two even sides built around the people, and the tactics they play with. */
class TeamGameBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            GameWorld.settings?.enable_castle_wars = true
            for (c in listOf(CastleWarsClock(), CastleWarsListeners(), CastleWarsWaitingArea(), CastleWarsGameArea(), CastleWarsCatapult(),
                SoulWarsClock(), SoulWarsListeners(), SoulWarsWaitingArea(), SoulWarsGameArea(), MinigameBotsTicker())) ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach fun off() { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); MinigameBots.controllers.forEach { it.clear() }; CastleWarsGame.reset(); SoulWarsGame.reset() }

    private fun only(key: String, n: Int) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride[key] = n
    }

    private fun Player.levels(lv: Int) = apply {
        for (s in 0 until Skills.NUM_SKILLS) { skills.setStaticLevel(s, lv); skills.setLevel(s, lv) }
        if (lv < 10) { skills.setStaticLevel(Skills.HITPOINTS, 10); skills.setLevel(Skills.HITPOINTS, 10) }
        skills.updateCombatLevel()
    }

    private fun until(ticks: Int, done: () -> Boolean) { var n = 0; while (!done() && n++ < ticks) TestUtils.advanceTicks(1, false); assertTrue(done()) }

    private fun castleGame(p: Player, bots: Int = 32) {
        CastleWarsGame.waitTicks = 120; CastleWarsGame.gameTicks = 2000; CastleWarsGame.reset(); only("cw", bots)
        p.location = Location(2442, 3090, 0)
        until(300) { CastleWarsBots.bots.size >= bots }
        joinCastle(p, CastleWarsTeam.SARADOMIN)
        until(500) { CastleWarsGame.running }
        TestUtils.advanceTicks(2, false)
    }

    private fun joinCastle(p: Player, team: CastleWarsTeam) {
        val portal = if (team == CastleWarsTeam.SARADOMIN) CastleWars.joinSaradominTeamPortal else CastleWars.joinZamorakTeamPortal
        InteractionListeners.get(portal, IntType.SCENERY.ordinal, "Enter")!!.invoke(p, Scenery(portal, Location(2438, 3096, 0)))
    }

    /** The two sides of a full game are the same row of players: as strong as each other, one maxed on each. */
    private fun even(sides: List<Collection<Player>>, person: Player, what: String) {
        val levels = sides.map { side -> side.map { it.properties.currentCombatLevel }.sorted() }
        assertEquals(levels[0].size, levels[1].size, "$what: $levels")
        assertTrue(Math.abs(levels[0].average() - levels[1].average()) <= 4, "$what: even sides, $levels")
        val cb = person.properties.currentCombatLevel
        for ((side, l) in sides.zip(levels)) {
            val maxed = side.filter { it !== person && it.properties.currentCombatLevel >= Levels.MAXED }
            assertEquals(1, maxed.size, "$what: one maxed player a side, $l")
            assertEquals(99, maxed.single().skills.getStaticLevel(Skills.STRENGTH))
            assertTrue(l.count { Math.abs(it - cb) <= 20 } >= l.size / 2, "$what: most about $cb, $l")
        }
        assertEquals(sides[0].count { it.isArtificial } + 1, sides[1].count { it.isArtificial })
    }

    @Test fun a_castle_wars_game_is_two_even_sides_about_a_middling_and_a_brand_new_person() {
        for (lv in listOf(42, 1)) {
            TestUtils.getMockPlayer("cw-even-$lv").use { p ->
                p.levels(lv); castleGame(p)
                even(CastleWarsTeam.values().map { CastleWarsGame.playing.getValue(it) }, p, "a person of ${p.properties.currentCombatLevel}")
                val sharp = CastleWarsBots.bots.filter { Levels.maxed(it.memory["match:place"] as? Int ?: 0) && it.player.properties.currentCombatLevel >= Levels.MAXED && CastleWarsGame.teamOf(it.player) != null }
                assertEquals(2, sharp.size)
                assertTrue(sharp.all { it.profile.gearTier == 7 && it.profile.competence >= platform.bots.minigames.Competence.SKILLED }, "the maxed one has the top gear and plays well")
                for (b in CastleWarsBots.bots) CastleWarsGame.teamOf(b.player)?.let { assertTrue(b.player.equipment.contains(it.cloak, 1), "${b.name} in its colours") }
            }
            off()
        }
    }

    @Test fun a_soul_wars_game_is_two_even_sides_about_a_middling_and_a_brand_new_person() {
        for (lv in listOf(42, 1)) {
            TestUtils.getMockPlayer("sw-even-$lv").use { p ->
                p.levels(lv)
                SoulWarsGame.lobbyTicks = 200; SoulWarsGame.gameTicks = 2000; SoulWarsGame.reset(); only("sw", 32)
                p.location = Location(1891, 3177, 0)
                until(300) { SoulWarsBots.bots.size >= 32 }
                p.location = SoulWarsTeam.BLUE.lobbyOut
                SoulWarsListeners.passLobbyBarrier(p, SoulWarsTeam.BLUE)
                p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
                until(500) { SoulWarsGame.running }
                TestUtils.advanceTicks(2, false)
                even(SoulWarsTeam.values().map { SoulWarsGame.playing.getValue(it) }, p, "a person of ${p.properties.currentCombatLevel}")
            }
            off()
        }
    }

    @Test fun two_people_far_apart_each_have_players_about_them_and_a_bot_that_joins_takes_the_empty_place() {
        TestUtils.getMockPlayer("cw-low").use { low -> TestUtils.getMockPlayer("cw-high").use { high ->
            low.levels(30); high.levels(80)
            CastleWarsGame.waitTicks = 120; CastleWarsGame.gameTicks = 2000; CastleWarsGame.reset(); only("cw", 32)
            low.location = Location(2442, 3090, 0); high.location = Location(2442, 3091, 0)
            until(300) { CastleWarsBots.bots.size >= 32 }
            joinCastle(low, CastleWarsTeam.SARADOMIN); joinCastle(high, CastleWarsTeam.ZAMORAK)
            until(500) { CastleWarsGame.running }
            TestUtils.advanceTicks(2, false)
            fun side(t: CastleWarsTeam) = CastleWarsGame.playing.getValue(t).map { it.properties.currentCombatLevel }.sorted()
            for (t in CastleWarsTeam.values()) for (p in listOf(low, high))
                assertTrue(side(t).count { Math.abs(it - p.properties.currentCombatLevel) <= 15 } >= 4, "$t about ${p.properties.currentCombatLevel}: ${side(t)}")
            assertTrue(Math.abs(side(CastleWarsTeam.SARADOMIN).average() - side(CastleWarsTeam.ZAMORAK).average()) <= 4, "${side(CastleWarsTeam.SARADOMIN)} v ${side(CastleWarsTeam.ZAMORAK)}")
            // the maxed one goes: whoever comes in for it is the maxed one
            val gone = CastleWarsBots.bots.first { CastleWarsGame.teamOf(it.player) == CastleWarsTeam.ZAMORAK && it.player.properties.currentCombatLevel >= Levels.MAXED }
            CastleWarsBots.despawn(gone)
            until(300) { CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).size == 13 }
            TestUtils.advanceTicks(2, false)
            assertEquals(1, CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).count { it.isArtificial && it.properties.currentCombatLevel >= Levels.MAXED }, "${side(CastleWarsTeam.ZAMORAK)}")
        } }
    }
}
