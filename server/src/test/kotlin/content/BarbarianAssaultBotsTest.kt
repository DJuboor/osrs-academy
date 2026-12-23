package content

import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.barbassault.BarbAssaultBots

/** Barbarian Assault's barbarians as a team round one person: the waves and the queen won, the calls, the lures. */
class BarbarianAssaultBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker(), platform.bots.minigames.MinigameBotsTicker()))
                ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach
    fun tidy() {
        for (s in BASessions.running.toList()) s.end(false)
        BALobby.teams.clear()
        BALobby.inRooms.clear()
        BarbAssaultBots.clear()
    }

    private fun settle(ticks: Int = 1, vararg ps: Player) = repeat(ticks) {
        TestUtils.advanceTicks(1, false)
        for (p in ps) p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun start(p: Player, role: Role, wave: Int, level: Int = 60): BASession {
        BarbAssault.setTutorial(p, 2); BarbAssault.setWave(p, wave)
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, level); p.skills.setLevel(s, level) }
        p.skills.updateCombatLevel()
        p.inventory.clear()
        BALobby.start(wave, linkedMapOf(p to role), null)
        return BASessions.of(p)!!
    }

    @Test
    fun a_team_that_wins_a_wave_waits_together_in_the_next_waves_room() {
        TestUtils.getMockPlayer("bab-next").use { p ->
            val s = start(p, Role.ATTACKER, 1)
            val mates = s.members.keys.filter { it !== p }
            settle(2, p)
            // Given a wave won, its end on the wave's own tick
            for (k in Kind.values()) s.spawned[k] = 99
            s.penance.clear()
            settle(5, p)
            // Then the person and the same barbarians are a team in room 2, and go down together
            val team = requireNotNull(BALobby.teamOf(p)) { "the team broke up as the wave ended" }
            assertEquals(2, team.wave)
            assertEquals((mates + p).toSet(), team.roles.keys.toSet())
            team.countdown = 1
            settle(2, p)
            assertEquals(2, BASessions.of(p)?.wave)
        }
    }

    @Test
    fun a_runner_that_eats_good_bait_on_any_tile_beside_the_trap_dies() {
        TestUtils.getMockPlayer("bab-trap").use { p ->
            val s = start(p, Role.DEFENDER, 1)
            for (k in Kind.values()) s.spawned[k] = 99
            // Given good bait on the tile north of the east trap, When a runner comes to it from the north
            val runner = s.spawn(Kind.RUNNER)
            runner.location = s.at(45, 36)
            s.dropBait(p, BarbAssault.BAIT[s.correct[Channel.BAIT.ordinal]], s.at(45, 35))
            s.runners.getValue(runner).target = s.baits.last()
            s.tick()
            // Then it dies on the trap
            assertEquals(1, s.trapCharges[1])
        }
    }

    @Test
    fun an_omega_egg_hurts_the_queen_once_the_normal_penance_are_dead() {
        TestUtils.getMockPlayer("bab-queen").use { p ->
            val s = start(p, Role.COLLECTOR, 10)
            for (k in Kind.values()) s.spawned[k] = 99
            for (n in s.penance.toList()) n.clear()
            s.penance.clear()
            settle(2, p)
            val queen = requireNotNull(s.queen) { "no queen once her Penance are dead" }
            // Given one normal Penance still up, Then she can't be shot; dead, Then she can
            val last = s.spawn(Kind.FIGHTER)
            s.stock[3] = 2
            assertFalse(s.fire(p, 3, null))
            s.penance.remove(last); last.clear()
            p.location = s.at(21, 33)
            assertTrue(s.fire(p, 3, null))
            settle(8, p)
            assertTrue(queen.skills.lifepoints in 211..220, "${queen.skills.lifepoints}")
        }
    }

    /** [p] plays its own role as an able player would, for a wave of at most [limit] ticks; whether it was won. */
    private fun play(p: Player, s: BASession, limit: Int): Boolean {
        val me = MinigameBot(p, BotProfile("person", emptyMap(), 0, 0.5, Competence.SKILLED))
        var t = 0
        while (!s.over && t++ < limit) { BarbAssaultBots.think(me); core.game.world.map.RegionManager.forId(p.location.regionId).flagActive(); settle(1, p) }
        return s.over && (s.queenDead || s.wave < 10 && BarbAssault.wave(p) == s.wave + 1)
    }

    @Test
    fun one_person_and_barbarians_win_the_first_waves_as_one_team() {
        TestUtils.getMockPlayer("bab-waves").use { p ->
            start(p, Role.DEFENDER, 1, 50)
            for (wave in 1..3) {
                val s = requireNotNull(BASessions.of(p)) { "no wave $wave" }
                assertEquals(5, s.members.size)
                assertTrue(play(p, s, 900), "wave $wave was not won: ${Kind.values().associateWith { s.alive(it).size }}")
                settle(2, p)
                val team = requireNotNull(BALobby.teamOf(p)) { "the team broke up after wave $wave" }
                team.countdown = 1
                settle(3, p)
            }
        }
    }

    @Test
    fun one_person_and_barbarians_kill_the_queen() {
        TestUtils.getMockPlayer("bab-queen-kill").use { p ->
            // a team may fall to her and go again, as people do: one win in three is asked
            val won = (1..3).any {
                p.fullRestore()
                val s = start(p, Role.DEFENDER, 10, 75)
                Gear.dress(p, Levels.tierFor(75, 75), helm = true, food = 0, runes = false)
                play(p, s, 2000).also { settle(3, p); BASessions.of(p)?.end(false); BALobby.teams.clear(); BALobby.inRooms.clear() }
            }
            assertTrue(won, "three teams fell to the queen")
        }
    }

    @Test
    fun a_barbarian_whose_partner_never_calls_guesses_after_a_while() {
        TestUtils.getMockPlayer("bab-silent").use { p ->
            // Given a person as healer who never tells the defender which bait
            val s = start(p, Role.HEALER, 1)
            val defender = s.player(Role.DEFENDER)!!
            var laid = 0
            for (t in 0 until 200) { settle(1, p); laid = maxOf(laid, s.baits.size + s.runnersKilled); if (laid > 0) break }
            assertEquals(-1, s.heard(defender))
            assertTrue(laid > 0, "the defender stood waiting for a call that never came")
        }
    }

    @Test
    fun barbarians_are_near_the_persons_level_and_never_too_weak_for_the_wave() {
        TestUtils.getMockPlayer("bab-fit").use { p ->
            for ((level, wave) in listOf(70 to 1, 20 to 9)) {
                val s = start(p, Role.COLLECTOR, wave, level)
                val levels = s.members.keys.filter { it !== p }.map { it.properties.currentCombatLevel }
                val mine = p.properties.currentCombatLevel
                if (level == 70) assertTrue(levels.all { it in mine - 25..mine + 25 }, "a person of $mine has $levels")
                else assertTrue(levels.all { it >= 60 }, "wave $wave has $levels")
                s.end(false); settle(3, p); BALobby.teams.clear(); BALobby.inRooms.clear()
            }
        }
    }

    @Test
    fun a_runner_beside_the_lure_caves_mouth_gets_away() {
        TestUtils.getMockPlayer("bab-escape").use { p ->
            // Given a runner that came down the west side, on the corner tile by the cave
            val s = start(p, Role.DEFENDER, 1)
            val runner = s.spawn(Kind.RUNNER)
            runner.location = s.at(28, 14)
            s.tick()
            // Then it is out, and the wave isn't left waiting for it
            assertEquals(1, s.runnersEscaped)
            assertFalse(runner in s.penance)
        }
    }
}
