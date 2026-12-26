package content

import TestUtils
import content.minigame.dungeoneering.*
import content.area.daemonheim.DaemonheimEntrance
import content.system.groupfinder.GroupFinder
import core.api.getWorldTicks
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.daemonheim.DaemonheimBots

/**
 * Daemonheim's lobby: the hall's barriers into the waiting rooms, which team up whoever waits there; the hall's bots
 * in the waiting rooms and in Group Finder parties a person joins and leads; on a floor the bots follow and fight.
 */
class DaemonheimLobbyTest {
    companion object {
        init {
            TestUtils.preTestSetup(); DungeonListeners().defineListeners(); KinshipListeners().defineListeners()
            ClassScanner.loadContentInterface(MinigameBotsTicker()); ClassScanner.loadContentInterface(WaitingRoomsTicker())
        }
    }

    @AfterEach fun off() {
        MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear()
        DaemonheimBots.clear(); WaitingRooms.clear()
    }

    private fun only(n: Int) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["dg"] = n
    }

    private fun settle(p: Player) { p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null } }

    private fun delver(name: String, dg: Int) = TestUtils.getMockPlayer(name).also { p ->
        p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        p.skills.setStaticLevel(Skills.DUNGEONEERING, dg); p.skills.setLevel(Skills.DUNGEONEERING, dg)
        core.api.setAttribute(p, "/save:dg:unlocked", Floors.deepest(dg))
        p.location = core.game.world.map.Location.create(3449, 3732, 0)
    }

    @Test fun a_barrier_lets_in_only_who_has_its_floors_and_the_room_teams_up_its_waiters() {
        val low = delver("dg-wr-low", 10); val a = delver("dg-wr-a", 70); val b = delver("dg-wr-b", 90)
        try {
            // Abandoned 2's floors are 30-35: level 10 reaches floor 5 only
            assertFalse(WaitingRooms.pass(low, "abandoned 2"))
            for (p in listOf(a, b)) { assertTrue(WaitingRooms.pass(p, "abandoned 2")); settle(p) }
            val room = WaitingRooms.of("abandoned 2")!!
            assertTrue(room.area.insideBorder(a.location), "in the waiting room")
            assertEquals(listOf(a, b), WaitingRooms.waiting(room))
            val d = WaitingRooms.team(room, getWorldTicks() + WaitingRooms.TEAM_TICKS).single()
            assertEquals(listOf(a, b), d.players)
            assertEquals(35, d.settings.floor, "the deepest of the room's floors both have open (70 opens 35, 90 opens 45)")
            assertEquals(Parties.group(a), Parties.group(b))
        } finally { listOf(low, a, b).forEach { Dungeon.of(it)?.leave(it, false); Parties.leave(it); it.close() } }
    }

    /** The barrier walks a person in, or says what its room takes: no window opens either way, in a party or not. */
    @Test fun a_barrier_opens_no_window_and_a_party_walks_in_by_it() {
        val p = delver("dg-wr-walk", 10)
        try {
            DaemonheimEntrance.barrier!!.invoke(p, "abandoned 2")
            assertNull(WaitingRooms.roomAt(p.properties.teleportLocation ?: p.location))
            assertFalse(p.interfaceManager.isOpened)
            Parties.form(p)
            DaemonheimEntrance.barrier!!.invoke(p, "free-for-all"); settle(p)
            assertEquals("free-for-all", WaitingRooms.roomAt(p.location)?.group)
            assertFalse(p.interfaceManager.isOpened)
        } finally { Parties.leave(p); p.close() }
    }

    /** Two in a party and one on their own: the party waits for its second, then all three go in it at its leader's floor. */
    @Test fun a_party_formed_outside_stays_together_and_others_join_it() {
        val (a, b, c) = listOf("a", "b", "c").map { delver("dg-wr-party-$it", 40) }
        try {
            val room = WaitingRooms.of("free-for-all")!!
            val g = Parties.form(a)!!
            g.asked += b.name; assertNull(GroupFinder.join(b, g))
            assertNull(Parties.choose(a, floor = 7))
            WaitingRooms.pass(a, room.group); settle(a)
            val now = getWorldTicks()
            assertTrue(WaitingRooms.team(room, now + WaitingRooms.TEAM_TICKS).isEmpty(), "not without its second")
            for (p in listOf(c, b)) { WaitingRooms.pass(p, room.group); settle(p) }
            val d = WaitingRooms.team(room, now + WaitingRooms.TEAM_TICKS).single()
            assertEquals(setOf(a, b, c), d.players.toSet())
            assertEquals(listOf(g, g, g), listOf(a, b, c).map { Parties.group(it) })
            assertEquals(a.name, g.leader); assertEquals(7, d.settings.floor)
        } finally { listOf(a, b, c).forEach { Dungeon.of(it)?.leave(it, false); Parties.leave(it); it.close() } }
    }

    /** A newcomer alone in a room: the places are people's for a few seconds, then bots of their level walk in and the full team goes down. */
    @Test fun bots_fill_the_team_of_a_person_who_waits() {
        only(6)
        val p = delver("dg-wr-fill", 1)
        try {
            for (i in 0 until 60) { if (DaemonheimBots.bots.size == 6) break; TestUtils.advanceTicks(1, false) }
            WaitingRooms.pass(p, "free-for-all"); settle(p)
            TestUtils.advanceTicks(WaitingRooms.PEOPLE_TICKS - 2, false)
            assertNull(Dungeon.of(p), "people first")
            var n = 0
            while (Dungeon.of(p) == null && n++ < WaitingRooms.SOLO_TICKS - 20) TestUtils.advanceTicks(1, false)
            val d = Dungeon.of(p)
            assertEquals(Floors.MAX_PARTY, d?.players?.size, "a full team after $n ticks, short of the wait of one alone: ${DaemonheimBots.bots.map { it.task }}")
            assertEquals(p.name, Parties.group(p)?.leader)
            assertEquals(1, d!!.settings.floor)
            assertTrue(d.players.filter { it.isArtificial }.all { it.properties.currentCombatLevel <= p.properties.currentCombatLevel + 25 }, "bots of about their level: ${d.players.map { it.properties.currentCombatLevel }}")
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun a_person_alone_goes_in_solo_after_waiting() {
        val p = delver("dg-wr-solo", 40)
        try {
            assertTrue(WaitingRooms.pass(p, "free-for-all"))
            val room = WaitingRooms.of("free-for-all")!!
            WaitingRooms.tick(1) // before the move lands
            settle(p)
            WaitingRooms.tick(0)
            assertEquals(listOf(p), WaitingRooms.waiting(room), "still waiting once the room's tick has run")
            assertTrue(WaitingRooms.team(room).isEmpty(), "not yet")
            room.waiting[p] = room.waiting.getValue(p) - WaitingRooms.SOLO_TICKS
            assertEquals(20, WaitingRooms.team(room).single().settings.floor)
        } finally { Dungeon.of(p)?.leave(p, false); Parties.leave(p); p.close() }
    }

    @Test fun the_hall_fills_with_bots_whose_party_a_person_joins_and_leads_down_and_they_follow_and_fight() {
        only(6)
        val person = delver("dg-lobby-person", 120)
        try {
            for (i in 0 until 60) { if (DaemonheimBots.bots.size == 6) break; TestUtils.advanceTicks(1, false) }
            assertEquals(6, DaemonheimBots.bots.size)
            fun open() = GroupFinder.groups.values.firstOrNull { it.activity.key == Parties.ACTIVITY && it.state == GroupFinder.FORMING && it.members.size < it.size } // their first may be full already
            for (i in 0 until 200) { if (open() != null) break; TestUtils.advanceTicks(1, false) }
            val g = open()!!
            assertNull(GroupFinder.join(person, g), "a person joins the bots' party")
            TestUtils.advanceTicks(30, false)
            assertEquals(person.name, g.leader, "and leads it")
            val bots = Parties.members(g).filter { it.isArtificial }
            assertTrue(bots.isNotEmpty())
            bots.forEach { it.location = person.location }
            // a floor whose first door is open: a random one has now and then only locked doors off its start
            val s = DungeonSettings(1, 1, DungeonSize.SMALL, 1 + bots.size)
            fun way(l: DungeonLayout) = l.rooms.firstOrNull { l.parent[it] == l.start && l.doors[it] == Door.Open }
            val seed = generateSequence(1L) { it + 1 }.first { way(DungeonGenerator.generate(Floors.rules(s) { 1 }, it)) != null }
            val d = Dungeon(s, listOf(person) + bots, seed).also { it.start() }
            assertTrue(bots.all { Dungeon.of(it) === d }, "the bots with him")
            (d.players).forEach { settle(it) }
            // he goes through a door into the next room; one of the bots at least keeps him company there, the rest near by
            val next = way(d.layout)!!
            d.open(next)
            person.location = d.map.tile(next, 7, 7)
            for (i in 0 until 200) { if (bots.any { d.map.roomAt(it.location) == next }) break; TestUtils.advanceTicks(1, false) }
            assertTrue(bots.any { d.map.roomAt(it.location) == next }, "a bot came after him: ${bots.map { d.map.roomAt(it.location) }}")
            // and fight the room's monsters
            if (d.guards[next].orEmpty().isNotEmpty()) {
                for (i in 0 until 50) { if (bots.any { it.properties.combatPulse.getVictim() != null }) break; TestUtils.advanceTicks(1, false) }
                assertTrue(bots.any { it.properties.combatPulse.getVictim() != null }, "a bot fights")
            }
        } finally { Dungeon.of(person)?.leave(person, false); Parties.leave(person); person.close() }
    }
}
