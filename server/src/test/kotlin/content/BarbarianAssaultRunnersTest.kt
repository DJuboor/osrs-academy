package content

import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import platform.bots.minigames.barbassault.BarbAssaultBots
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The defender's stack kill (OSRS wiki, Barbarian Assault/Strategies "Multi-killing" and its video), on the east trap. */
class BarbarianAssaultRunnersTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker()))
                ClassScanner.loadContentInterface(c)
        }
        private val PILE = Pair(45, 35)
        private val TRAP = Pair(45, 34)
        private val ROUND_IT = listOf(Pair(45, 38), Pair(44, 38), Pair(43, 37), Pair(43, 36), Pair(44, 36))
    }

    @AfterEach
    fun tidy() {
        for (s in BASessions.running.toList()) s.end(false)
        BALobby.teams.clear(); BALobby.inRooms.clear(); BarbAssaultBots.clear()
    }

    private fun put(e: Entity, l: Location) {
        val from = e.location
        e.walkingQueue.reset(); e.properties.teleportLocation = null; e.location = l; e.walkingQueue.footPrint = l
        RegionManager.move(e, from, l)
    }

    private fun tick(p: Player, n: Int = 1) = repeat(n) { RegionManager.forId(p.location.regionId).flagActive(); TestUtils.advanceTicks(1, false) }

    /** Until the wave's clock stands at [clock] of its ten ticks. */
    private fun until(p: Player, s: BASession, clock: Int) { do tick(p) while ((GameWorld.ticks - s.startedAt) % BASession.BEAT != clock) }

    /** [p] alone as a defender on the pile north of the trap, with [baits] good bait on it, and nothing else about. */
    private fun defend(p: Player, baits: Int): BASession {
        BarbAssault.setTutorial(p, 2)
        for (k in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(k, 80); p.skills.setLevel(k, 80) }
        BALobby.start(9, linkedMapOf(p to Role.DEFENDER), null)
        val s = BASessions.of(p)!!
        BarbAssaultBots.clear()
        s.members.keys.filter { it !== p }.forEach { s.members.remove(it) }
        for (k in Kind.values()) s.spawned[k] = 99
        put(p, s.at(PILE.first, PILE.second))
        repeat(baits) { s.dropBait(p, BarbAssault.BAIT[s.correct[Channel.BAIT.ordinal]], p.location) }
        return s
    }

    private fun stack(p: Player, s: BASession): List<NPC> {
        val stack = ROUND_IT.map { (x, y) -> s.spawn(Kind.RUNNER).also { put(it, s.at(x, y)); s.runners.getValue(it).heading = null } }
        tick(p, 25)
        return stack
    }

    @Test
    fun runners_gather_round_a_defender_on_the_bait_and_none_eats() {
        TestUtils.getMockPlayer("bar-gather").use { p ->
            val s = defend(p, 6)
            val stack = stack(p, s)
            tick(p, 60)
            assertEquals(6, s.baits.size)
            for (r in stack) assertTrue(r.location != p.location && r.location.withinMaxnormDistance(p.location, 1), "${s.rel(r.location)}")
        }
    }

    @Test
    fun stepping_off_as_the_six_seconds_begin_kills_the_whole_stack_for_one_charge() {
        TestUtils.getMockPlayer("bar-one").use { p ->
            val s = defend(p, 6)
            stack(p, s)
            until(p, s, 1)
            put(p, s.at(TRAP.first, TRAP.second))
            tick(p, 3)
            assertEquals(1, s.baits.size, "one bait each")
            tick(p, 9)
            assertEquals(5, s.runnersKilled, "the last of the wave: they are counted before it ends")
            assertEquals(1, s.trapCharges[1])
        }
    }

    /** At any other moment one goes first and the rest after it, all but those who wander off the open west side. */
    @Test
    fun stepping_off_at_any_moment_kills_the_stack_for_two_charges_at_most() {
        TestUtils.getMockPlayer("bar-slow").use { p ->
            val kills = HashMap<Int, ArrayList<Int>>()
            for (round in 0 until 4) for (clock in 0 until BASession.BEAT) {
                val s = defend(p, 6)
                stack(p, s)
                until(p, s, clock)
                put(p, s.at(TRAP.first, TRAP.second))
                tick(p, 20)
                kills.getOrPut(clock) { ArrayList() } += s.runnersKilled
                // stepping off as the six seconds begin, or up to two ticks late, spends one charge; any other moment two
                assertEquals(if (clock <= 2 || s.runnersKilled == 1) 1 else 0, s.trapCharges[1], "$clock: ${s.runnersKilled} dead")
                s.end(false); BALobby.teams.clear(); BALobby.inRooms.clear(); tick(p, 3)
            }
            assertTrue(kills.values.flatten().average() >= 4.0, "$kills")
        }
    }

    @Test
    fun a_teammate_walking_over_the_defender_lets_the_runners_in_until_they_step_off_and_on() {
        TestUtils.getMockPlayer("bar-over").use { p -> TestUtils.getMockPlayer("bar-mate").use { mate ->
            val s = defend(p, 6)
            s.members[mate] = Role.COLLECTOR
            put(mate, s.at(40, 30))
            stack(p, s)
            put(mate, p.location); tick(p)
            put(mate, s.at(46, 35)); tick(p, 4)
            assertTrue(s.baits.size < 6, "the way is open")
        } }
    }

    @Test
    fun bad_bait_at_the_trap_kills_nothing_and_a_broken_trap_neither() {
        TestUtils.getMockPlayer("bar-bad").use { p ->
            val s = defend(p, 0)
            put(p, s.at(40, 30))
            val r = s.spawn(Kind.RUNNER)
            for (bad in listOf(true, false)) {
                put(r, s.at(PILE.first, PILE.second))
                if (!bad) { s.trapCharges[1] = 0; s.setTrap(1) }
                val good = s.correct[Channel.BAIT.ordinal]
                s.dropBait(p, BarbAssault.BAIT[if (bad) (good + 1) % 3 else good], r.location)
                s.runners.getValue(r).target = s.baits.last()
                tick(p, 5)
                assertTrue(s.baits.isEmpty())
                assertEquals(0, s.runnersKilled)
                assertEquals(if (bad) 2 else 0, s.trapCharges[1])
            }
        }
    }
}
