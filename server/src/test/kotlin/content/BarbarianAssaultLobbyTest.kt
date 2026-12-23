package content

import MockPlayer
import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Role
import core.api.getScenery
import core.api.amountInInventory
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.barbassault.BarbAssaultBots

/** Barbarian Assault's lobby: the scroll, recruiting, the wave 1 door's reset, the arrow room, and a team that loses somebody. */
class BarbarianAssaultLobbyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAInterfaces(), BALobbyTicker())) ClassScanner.loadContentInterface(c)
        }
        private val CORRIDOR = Location(2579, 5299, 0)
        private val ARROW = Location(2602, 5275, 0)
    }

    @AfterEach
    fun tidy() {
        for (s in BASessions.running.toList()) s.end(false)
        BALobby.teams.clear(); BALobby.inRooms.clear(); BALobby.signedUp.clear()
        BarbAssaultBots.clear()
    }

    private fun settle(ticks: Int, vararg ps: Player) = repeat(ticks) {
        TestUtils.advanceTicks(1, false)
        for (p in ps) p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun ready(p: Player, wave: Int, at: Location): Player {
        BarbAssault.setTutorial(p, 2); BarbAssault.setWave(p, wave)
        p.inventory.clear()
        p.location = at
        return p
    }

    private fun scrolls(p: Player) = amountInInventory(p, BarbAssault.SCROLL)
    private fun table(p: Player) {
        val near = p.location
        val t = (near.x - 8..near.x + 8).flatMap { x -> (near.y - 8..near.y + 8).mapNotNull { y -> getScenery(Location(x, y, 0)) } }
            .first { it.id == BarbAssault.SCROLL_TABLE && BarbAssault.roomAt(it.location) == BarbAssault.roomAt(near) }
        requireNotNull(InteractionListeners.get(t.id, IntType.SCENERY.ordinal, "take-from"))(p, t)
    }
    private fun aid(p: Player) { if (!p.settings.isAcceptAid) p.settings.toggleAcceptAid() }

    @Test
    fun the_scroll_stays_in_the_room_it_was_taken_in() {
        TestUtils.getMockPlayer("bal-scroll").use { p ->
            ready(p, 3, BarbAssault.roomSpot(1))
            table(p); settle(6, p)
            assertEquals(1, scrolls(p)); assertEquals(1, BALobby.teamOf(p)?.wave)
            // When its leader walks out, Then the scroll and the team are gone
            p.location = CORRIDOR; settle(2, p)
            assertEquals(0, scrolls(p)); assertNull(BALobby.teamOf(p))
            // and another room has another scroll
            p.location = BarbAssault.roomSpot(3); settle(2, p)
            assertEquals(0, scrolls(p))
            table(p); settle(6, p)
            assertEquals(1, scrolls(p)); assertEquals(3, BALobby.teamOf(p)?.wave)
            // out by a teleport, a room to a room
            p.location = BarbAssault.roomSpot(2); settle(2, p)
            assertEquals(0, scrolls(p)); assertNull(BALobby.teamOf(p))
        }
    }

    @Test
    fun a_left_over_scroll_neither_stays_nor_stops_a_new_one() {
        TestUtils.getMockPlayer("bal-old").use { p ->
            ready(p, 1, BarbAssault.roomSpot(1))
            p.inventory.add(core.game.node.item.Item(BarbAssault.SCROLL))
            table(p); settle(6, p)
            assertEquals(1, scrolls(p)); assertNotNull(BALobby.teamOf(p))
            BALobby.teams.clear()
            BALobby.clearScroll(p)
            assertEquals(0, scrolls(p), "Clear left a dead scroll")
        }
    }

    @Test
    fun clear_empties_the_team_but_the_leader_keeps_the_scroll_and_role() {
        TestUtils.getMockPlayer("bal-lead").use { p -> TestUtils.getMockPlayer("bal-mate").use { m ->
            ready(p, 1, BarbAssault.roomSpot(1)); ready(m, 1, BarbAssault.roomSpot(1)); aid(m)
            table(p); settle(6, p)
            BALobby.setLeaderRole(p, Role.COLLECTOR)
            join(p, m, Role.HEALER)
            BALobby.clearScroll(p)
            assertEquals(1, scrolls(p))
            assertEquals(mapOf<Player, Role?>(p to Role.COLLECTOR), BALobby.teamOf(p)?.roles)
            assertNull(BALobby.teamOf(m))
        } }
    }

    private fun join(leader: Player, m: Player, role: Role) {
        BALobby.recruit(leader, m); BALobby.pick(m, role); BALobby.answer(m, true); BALobby.decide(leader, true)
    }

    @Test
    fun a_recruit_picks_a_role_and_the_leader_decides() {
        TestUtils.getMockPlayer("bal-l").use { p -> TestUtils.getMockPlayer("bal-r").use { m ->
            ready(p, 2, BarbAssault.roomSpot(2)); ready(m, 2, BarbAssault.roomSpot(2))
            val t = BALobby.lead(p, 2)
            // Accept Aid off: no offer
            if (m.settings.isAcceptAid) m.settings.toggleAcceptAid()
            BALobby.recruit(p, m)
            assertNull(t.offer)
            aid(m)
            BALobby.recruit(p, m)
            assertTrue(BAInterfaces.isOpen(m, BAInterfaces.RECRUIT) && BAInterfaces.isOpen(p, BAInterfaces.LEADER))
            BALobby.answer(m, true)
            assertFalse(t.offer!!.answered, "accepted without a role")
            BALobby.pick(m, Role.DEFENDER)
            BALobby.decide(p, true)
            assertNull(BALobby.teamOf(m), "the leader can't accept before the recruit has")
            BALobby.answer(m, true)
            // declined: nobody joins, both screens shut
            BALobby.decide(p, false)
            assertNull(BALobby.teamOf(m)); assertNull(t.offer)
            assertFalse(BAInterfaces.isOpen(m, BAInterfaces.RECRUIT) || BAInterfaces.isOpen(p, BAInterfaces.LEADER))
            join(p, m, Role.DEFENDER)
            assertEquals(Role.DEFENDER, t.roles[m])
            // the scroll on a member opens the leader's screen, where the first cross removes them
            BALobby.recruit(p, m)
            assertTrue(BAInterfaces.isOpen(p, BAInterfaces.LEADER))
            BALobby.kick(p, 0)
            assertNull(BALobby.teamOf(m))
            // a recruit who shuts the screen ends the offer
            BALobby.recruit(p, m)
            core.api.closeInterface(m); settle(1, p, m)
            assertNull(t.offer)
        } }
    }

    @Test
    fun any_one_role_may_be_held_twice() {
        val t = TestUtils.getMockPlayer("bal-t0").let { BATeam(it, 1).apply { roles[it] = Role.HEALER } }
        val more = (1..3).map { TestUtils.getMockPlayer("bal-t$it") }
        try {
            assertFalse(t.taken(Role.HEALER))
            t.roles[more[0]] = Role.HEALER
            assertTrue(t.taken(Role.HEALER)); assertFalse(t.taken(Role.ATTACKER))
            t.roles[more[1]] = Role.ATTACKER
            assertTrue(t.taken(Role.ATTACKER), "two roles held twice leave one empty")
            assertFalse(t.taken(Role.ATTACKER, more[1]))
        } finally { (t.leader as MockPlayer).close(); more.forEach { it.close() } }
    }

    @Test
    fun the_wave_one_door_resets_the_wave_after_asking() {
        TestUtils.getMockPlayer("bal-reset").use { p ->
            ready(p, 7, CORRIDOR)
            val door = getScenery(Location(2579, 5298, 0))!!
            assertEquals(listOf("Pass", "Reset-wave"), door.definition.options.toList().take(2))
            TestUtils.simulateInteraction(p, door, 1); settle(3, p)
            assertEquals(7, BarbAssault.wave(p), "it asks first")
            assertEquals(CORRIDOR, p.location)
            val yes = p.dialogueInterpreter.actions.toList()
            assertEquals(1, yes.size)
            p.dialogueInterpreter.actions.clear()
            yes[0].handle(p, 2); settle(1, p)
            assertEquals(1, BarbAssault.wave(p))
        }
    }

    @Test
    fun the_arrow_room_makes_a_team_of_the_people_in_it_and_barbarians() {
        TestUtils.getMockPlayer("bal-q1").use { a -> TestUtils.getMockPlayer("bal-q2").use { b ->
            ready(a, 5, ARROW); ready(b, 3, ARROW)
            assertEquals(BarbAssault.ARROW_ROOM, BarbAssault.lobbyRoom(ARROW)); assertEquals(0, BarbAssault.roomAt(ARROW))
            BALobby.signUp(a, Role.HEALER); BALobby.signUp(b, null)
            settle(BALobby.QUICK_WAIT - 2, a, b)
            assertNull(BASessions.of(a), "it waits for more people first")
            settle(4, a, b)
            val s = requireNotNull(BASessions.of(a))
            assertSame(s, BASessions.of(b))
            assertEquals(3, s.wave, "the highest wave both have reached")
            assertEquals(5, s.members.size); assertEquals(Role.values().toSet(), s.members.values.toSet())
            assertEquals(Role.HEALER, s.role(a))
        } }
    }

    @Test
    fun one_who_leaves_the_arrow_room_is_off_its_list() {
        TestUtils.getMockPlayer("bal-q3").use { a ->
            ready(a, 1, ARROW)
            BALobby.signUp(a, Role.ATTACKER)
            settle(2, a)
            a.location = CORRIDOR
            settle(BALobby.QUICK_WAIT + 3, a)
            assertNull(BASessions.of(a)); assertTrue(BALobby.signedUp.isEmpty())
        }
    }

    @Test
    fun a_team_that_loses_a_person_starts_the_wave_again() {
        TestUtils.getMockPlayer("bal-w1").use { a -> TestUtils.getMockPlayer("bal-w2").use { b ->
            ready(a, 4, BarbAssault.roomSpot(4)); ready(b, 4, BarbAssault.roomSpot(4))
            BALobby.start(4, linkedMapOf(a to Role.ATTACKER, b to Role.DEFENDER), null)
            settle(2, a, b)
            val s = BASessions.of(a)!!
            s.leave(b, true)
            settle(3, a, b)
            assertTrue(s.over); assertNull(BASessions.of(a))
            assertEquals(4, BarbAssault.wave(a), "the wave is kept"); assertEquals(4, BarbAssault.wave(b))
            assertEquals(BarbAssault.LOBBY, a.location)
        } }
    }

    @Test
    fun the_next_wave_comes_after_thirty_seconds_and_a_leader_who_leaves_ends_the_team() {
        TestUtils.getMockPlayer("bal-n1").use { a -> TestUtils.getMockPlayer("bal-n2").use { b ->
            assertEquals(30, core.tools.ticksToSeconds(BALobby.NEXT_WAVE))
            ready(a, 2, BarbAssault.roomSpot(2)); ready(b, 2, BarbAssault.roomSpot(2))
            BALobby.afterWave(linkedMapOf(a to Role.ATTACKER, b to Role.HEALER), 2)
            settle(2, a, b)
            assertEquals(1, scrolls(a)); assertNotNull(BALobby.teamOf(b))
            a.location = CORRIDOR
            settle(2, a, b)
            assertEquals(0, scrolls(a)); assertNull(BALobby.teamOf(b))
            settle(BALobby.NEXT_WAVE + 2, a, b)
            assertNull(BASessions.of(b))
        } }
    }
}
