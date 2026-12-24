package content

import TestUtils
import content.minigame.dungeoneering.*
import content.system.groupfinder.GroupFinder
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
            ClassScanner.loadContentInterface(MinigameBotsTicker())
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
            val d = WaitingRooms.team(room).single()
            assertEquals(listOf(a, b), d.players)
            assertEquals(35, d.settings.floor, "the deepest of the room's floors both have open (70 opens 35, 90 opens 45)")
            assertEquals(Parties.group(a), Parties.group(b))
        } finally { listOf(low, a, b).forEach { Dungeon.of(it)?.leave(it, false); Parties.leave(it); it.close() } }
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
            for (i in 0 until 200) { if (GroupFinder.groups.values.any { it.activity.key == Parties.ACTIVITY }) break; TestUtils.advanceTicks(1, false) }
            val g = GroupFinder.groups.values.first { it.activity.key == Parties.ACTIVITY && it.state == GroupFinder.FORMING }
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
            // he goes through a door into the next room; the bots follow him there
            val next = way(d.layout)!!
            d.open(next)
            person.location = d.map.tile(next, 7, 7)
            for (i in 0 until 200) { if (bots.all { d.map.roomAt(it.location) == next }) break; TestUtils.advanceTicks(1, false) }
            assertTrue(bots.all { d.map.roomAt(it.location) == next }, "the bots came after him: ${bots.map { d.map.roomAt(it.location) }}")
            // and fight the room's monsters
            if (d.guards[next].orEmpty().isNotEmpty()) {
                for (i in 0 until 50) { if (bots.any { it.properties.combatPulse.getVictim() != null }) break; TestUtils.advanceTicks(1, false) }
                assertTrue(bots.any { it.properties.combatPulse.getVictim() != null }, "a bot fights")
            }
        } finally { Dungeon.of(person)?.leave(person, false); Parties.leave(person); person.close() }
    }
}
