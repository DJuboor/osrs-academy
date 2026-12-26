package content

import MockSession
import TestUtils
import com.moandjiezana.toml.Toml
import content.minigame.dungeoneering.BindSetup
import content.minigame.dungeoneering.Binds
import content.minigame.dungeoneering.ComplexitySelect
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonProgress
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Dungeoneering
import content.minigame.dungeoneering.DungeonMapView
import content.minigame.dungeoneering.EndScreen
import content.minigame.dungeoneering.FloorEnd
import content.minigame.dungeoneering.FloorSelect
import content.minigame.dungeoneering.Floors
import content.minigame.dungeoneering.KinshipListeners
import content.minigame.dungeoneering.Parties
import content.minigame.dungeoneering.PartyPanel
import content.minigame.dungeoneering.Smuggler
import core.game.interaction.InterfaceListeners
import core.game.shops.Shop
import core.game.shops.Shops
import core.game.node.entity.player.link.InterfaceManager
import content.system.groupfinder.GroupFinder
import core.api.EquipmentSlot
import core.api.equipSlot
import core.api.getAttribute
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.scaling.Preset

/** Daemonheim's parties, the end of a floor and what is kept between floors: binds and the ring. */
class DungeonPartyTest {
    companion object { init { TestUtils.preTestSetup(); KinshipListeners().defineInterfaceListeners(); DungeonListeners().defineListeners(); Shops().defineInterfaceListeners() } }

    private val ring = Dg.obj(Dungeon.RING_OF_KINSHIP)
    private val made = ArrayList<Player>()

    /** A player on the peninsula with nothing but the ring, of Dungeoneering [level]. */
    private fun dungeoneer(name: String, level: Int = 1) = TestUtils.getMockPlayer("dgp-$name", rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.location = Location.create(3445, 3730, 0)
        it.inventory.clear(); it.equipment.clear(); it.inventory.add(Item(ring))
        it.skills.setStaticLevel(Skills.DUNGEONEERING, level)
    }

    @AfterEach fun after() {
        made.forEach { p -> Dungeon.of(p)?.leave(p, false) }
        GroupFinder.clear(); Parties.clear()
        made.forEach { (it as AutoCloseable).close() }
    }

    /** [p] ends a cleared floor at its boss's ladder, alone. */
    private fun climbTheBossLadder(p: Player, d: Dungeon) {
        d.layout.rooms.forEach { d.open(it) }
        d.bossKilled()
        d.ladder(p, d.map.tile(d.layout.boss, 7, 7))
        TestUtils.advanceTicks(1, false)
    }

    @Test fun a_party_forms_takes_an_invite_and_loses_who_leaves() {
        val leader = dungeoneer("lead"); val friend = dungeoneer("friend")
        val g = Parties.form(leader)!!
        assertNull(Parties.invite(leader, friend))
        assertNull(Parties.accept(friend, g))
        assertEquals(listOf(leader, friend), Parties.members(g))
        assertTrue(Parties.isLeader(leader)); assertFalse(Parties.isLeader(friend))
        Parties.leave(friend)
        assertNull(Parties.group(friend))
        assertEquals(listOf(leader), Parties.members(g))
    }

    @Test fun the_party_panel_opens_among_the_tabs_and_closes_when_you_leave() {
        val p = dungeoneer("panel")
        p.interfaceManager.openDefaultTabs()
        Parties.form(p)
        PartyPanel.open(p)
        assertNull(p.interfaceManager.singleTab, "the panel is a tab, so the other tab stones stay")
        assertEquals(PartyPanel.IFACE, p.interfaceManager.tabs[PartyPanel.TAB]?.id)
        assertTrue(p.interfaceManager.tabs.count { it != null } > 10, "every other tab stays open")
        Parties.leave(p)
        assertFalse(PartyPanel.isOpen(p), "leaving the party closes its panel")
        assertEquals(InterfaceManager.DEFAULT_TABS[PartyPanel.TAB], p.interfaceManager.tabs[PartyPanel.TAB]?.id, "and the tab it took comes back")
    }

    @Test fun the_ring_shows_the_party_panel_tab() {
        val p = dungeoneer("paneltab")
        p.interfaceManager.openDefaultTabs()
        Parties.form(p)
        val session = p.details.session as MockSession
        core.net.packet.PacketWriteQueue.flush()
        session.clear()
        PartyPanel.open(p)
        core.net.packet.PacketWriteQueue.flush()
        // the tab-switch script (115) takes the tab's own index: in game 1 shows the stats, 2 the quest journal, 3 the backpack
        val shown = session.getPacketsWithOpcode(115).map { java.nio.ByteBuffer.wrap(it) to it.size }.filter { (b, n) -> b.getInt(n - 4) == 115 }.map { (b, n) -> b.getInt(n - 8) }
        assertEquals(listOf(PartyPanel.TAB), shown, "the client is told to show the panel's tab")
    }

    @Test fun an_open_party_panel_shows_who_joins_through_the_group_finder() {
        val leader = dungeoneer("pnl"); val finder = dungeoneer("pnf")
        leader.interfaceManager.openDefaultTabs()
        val g = Parties.form(leader)!!
        PartyPanel.open(leader)
        core.net.packet.PacketWriteQueue.flush()
        val session = leader.details.session as MockSession
        session.clear()
        assertNull(GroupFinder.join(finder, g))
        core.net.packet.PacketWriteQueue.flush()
        val name = "${finder.username}  ("
        assertTrue(session.getPacketsWithOpcode(171).any { String(it, Charsets.ISO_8859_1).contains(name) }, "the leader's panel names $name")
    }

    @Test fun a_party_is_found_through_the_group_finder() {
        val leader = dungeoneer("gfl"); val finder = dungeoneer("gff")
        val g = Parties.form(leader)!!
        val a = content.system.groupfinder.Activities.get(Parties.ACTIVITY)!!
        assertTrue(g in GroupFinder.open(a)) // listed for others
        assertNull(GroupFinder.find(finder, a, GroupFinder.Kind.PEOPLE.bit)) // the Group Finder's Find
        assertEquals(listOf(leader, finder), Parties.members(g))
    }

    @Test fun an_invite_needs_the_player_on_the_peninsula() {
        val leader = dungeoneer("lead2"); val far = dungeoneer("far")
        far.location = Location.create(3222, 3218, 0)
        Parties.form(leader)
        assertNotNull(Parties.invite(leader, far))
        assertNull(Parties.group(far))
    }

    @Test fun a_party_holds_five() {
        val leader = dungeoneer("five0")
        val g = Parties.form(leader)!!
        for (i in 1..4) { val m = dungeoneer("five$i"); Parties.invite(leader, m); assertNull(Parties.accept(m, g)) }
        val sixth = dungeoneer("five5")
        assertNotNull(Parties.invite(leader, sixth))
        assertEquals(5, Parties.members(g).size)
    }

    @Test fun the_leader_sets_a_floor_and_complexity_every_member_may_play() {
        val leader = dungeoneer("pick", level = 11); val low = dungeoneer("low", level = 1)
        val g = Parties.form(leader)!!
        Parties.invite(leader, low); Parties.accept(low, g)
        assertNotNull(Parties.choose(leader, floor = 2)) // the level-1 member may enter floor 1 only
        assertNotNull(Parties.choose(low, floor = 1)) // only the leader picks
        assertNull(Parties.choose(leader, floor = 1, complexity = 1))
        assertEquals(1 to 1, Parties.floorAndComplexity(low))
    }

    /** [block] on a world with [dials] set over the test config's preset. */
    private fun withDials(dials: String, block: () -> Unit) =
        try { Preset.apply(Toml().read("[world]\n$dials")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    /** A party of a level 21 who has cleared floors 1-8 and a level 15 who has cleared 1-2. */
    private fun twoOfDifferentProgress(name: String): Pair<Player, Player> {
        val leader = dungeoneer("$name-a", level = 21); val friend = dungeoneer("$name-b", level = 15)
        Dungeoneering.save(leader, DungeonProgress(done = 0b1111_1111L, unlocked = 9))
        Dungeoneering.save(friend, DungeonProgress(done = 0b11L, unlocked = 3))
        val g = Parties.form(leader)!!
        Parties.invite(leader, friend); Parties.accept(friend, g)
        return leader to friend
    }

    @Test fun floors_open_by_clearing_them_or_by_level_where_the_world_says_so() {
        val (leader, friend) = twoOfDifferentProgress("open")
        assertNull(Parties.choose(leader, floor = 3)) // 2010: the friend has cleared floors 1 and 2
        assertNotNull(Parties.choose(leader, floor = 4))
        withDials("dg_floors_by_level = true") {
            assertNull(Parties.choose(leader, floor = 8)) // the friend's level 15 reaches floor 8 (2N - 1)
            assertNotNull(Parties.choose(leader, floor = 9)) // which the leader's 21 reaches alone
            assertNull(Dungeoneering.start(listOf(leader, friend), DungeonSettings(9, 1, DungeonSize.SMALL, 2)), "the entrance refuses it too")
            val d = Dungeoneering.start(listOf(leader, friend), DungeonSettings(8, 1, DungeonSize.SMALL, 2))!!
            TestUtils.advanceTicks(2, false)
            d.reward(friend, true)
            assertTrue(Dungeoneering.progress(friend).isDone(8)); assertEquals(3, Dungeoneering.progress(friend).current) // the tick and the prestige still count
        }
        assertEquals(3, Parties.floorAndComplexity(leader).first) // the dial off again: back to what both have cleared
    }

    @Test fun a_floor_pays_the_worlds_dg_xp_and_dg_tokens() = withDials("dg_xp = 5\ndg_tokens = 10\nxp_multiplier = 25") {
        val p = dungeoneer("paid")
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        d.layout.rooms.forEach { d.open(it) }
        val before = p.skills.getExperience(Skills.DUNGEONEERING)
        val paid = d.reward(p, true); val plain = Floors.breakdown(paid.result)
        assertTrue(plain.xp > 0)
        assertEquals(10 * plain.tokens, paid.tokens) // each dial alone: the tokens are not 50 times, nor the world's rate
        assertEquals(paid.tokens, Dungeoneering.tokens(p))
        val gained = p.skills.getExperience(Skills.DUNGEONEERING) - before
        core.api.rewardXP(p, Skills.DUNGEONEERING, plain.xp.toDouble()) // 2010's floor at this world's XP rate
        assertEquals(5 * (p.skills.getExperience(Skills.DUNGEONEERING) - before - gained), gained, 5.0)
        // the end screen's total is what was given (Express's x25 on top of dg_xp), its lines with it
        assertEquals(gained, paid.xp.toDouble(), 1.0, "the end screen shows ${paid.xp}, the floor gave $gained")
        assertEquals(paid.xp.toDouble(), paid.base * paid.modifier, paid.xp * 0.01 + 1)
    }

    /** The floor list scrolls (530's scrollbar script on 601's bar, its wheel and drag moving the highlight's layer too). */
    @Test fun the_floor_list_scrolls_by_its_bar_and_the_wheel() {
        val bar = core.cache.def.impl.IfaceDefinition.forId(FloorSelect.IFACE, 47).scripts?.unknown
        assertEquals(30, bar?.id, "no scrollbar script on the floor window's bar")
        assertEquals(listOf<Any>(-2147483645, (FloorSelect.IFACE shl 16) or 36), bar!!.args.take(2))
        val scroll = core.cache.Cache.getIndexes()[12].getFileData(37, 0)!!
        fun has(v: Int) = (0..scroll.size - 4).any { java.nio.ByteBuffer.wrap(scroll, it, 4).int == v }
        assertTrue(has((FloorSelect.IFACE shl 16) or 36) && has((FloorSelect.IFACE shl 16) or 38), "the highlight's layer does not scroll with the list")
    }

    /** Guide mode, the leader's toggle, marks the rooms on the way to the boss on the map for 5% of the XP (RuneHQ's guide). */
    @Test fun guide_mode_is_the_leaders_and_marks_the_way_to_the_boss_for_a_tenth() {
        val p = dungeoneer("guide")
        Parties.form(p)
        PartyPanel.click(p, PartyPanel.GUIDE, 155)
        assertTrue(Parties.guide(p), "the leader's toggle")
        Dungeoneering.climbDown(p)
        p.dialogueInterpreter.handle(0, 2) // the floor size: the first offered
        TestUtils.advanceTicks(2, false)
        val d = Dungeon.of(p)!!
        assertTrue(d.settings.guide)
        val shown = DungeonMapView.shown(d)
        assertTrue(DungeonMapView.GUIDE + DungeonMapView.cell(d, d.layout.start) in shown, "the start room is on the way")
        for (r in d.layout.rooms.filter { it !in d.layout.criticalPath }) assertFalse(DungeonMapView.GUIDE + DungeonMapView.cell(d, r) in shown)
        d.layout.rooms.forEach { d.open(it) }
        assertTrue(d.layout.criticalPath.all { DungeonMapView.GUIDE + DungeonMapView.cell(d, it) in DungeonMapView.shown(d) })
        assertEquals(0.9, d.reward(p, true).guideKept, 1e-9)
    }

    @Test fun the_floor_window_lights_each_members_open_floors_with_the_marker_under_them() {
        val (leader, _) = twoOfDifferentProgress("cols")
        val session = leader.details.session as MockSession
        /** What opening the window draws: each component's hidden flag, and where each moved one went (its y). */
        fun drawn(): Pair<Map<Int, Boolean>, Map<Int, Int>> {
            core.net.packet.PacketWriteQueue.flush(); session.clear()
            FloorSelect.open(leader)
            core.net.packet.PacketWriteQueue.flush()
            fun component(pk: MockSession.Packet, at: Int) = java.nio.ByteBuffer.wrap(pk.payload, at, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int - (FloorSelect.IFACE shl 16)
            val hidden = session.receivedPackets.filter { it.opcode == 21 }.associate { component(it, 3) to (-it.payload[0] == 1) }
            val y = session.receivedPackets.filter { it.opcode == 119 }.associate {
                component(it, 2) to ((it.payload[8].toInt() and 0xff shl 8) or (it.payload[9] - 128 and 0xff)) }
            return hidden to y
        }
        fun Map<Int, Boolean>.shown(component: (Int) -> Int) = (1..Floors.LAST).filter { this[component(it)] == false }
        val marker = { column: Int -> FloorSelect.COLUMNS[column] + FloorSelect.MARKER }
        val (hidden, y) = drawn()
        // as the wiki's Select Floor shots of April 2010: a bar lit down to the deepest open floor, the marker under it
        // (a floor is 10 high), a tick on each floor cleared since the last reset; a column without a member dark
        assertEquals((1..9).toList(), hidden.shown { FloorSelect.bar(0, it) }); assertEquals(90, y[marker(0)])
        assertEquals((1..8).toList(), hidden.shown { FloorSelect.tick(0, it) })
        assertEquals((1..3).toList(), hidden.shown { FloorSelect.bar(1, it) }); assertEquals(30, y[marker(1)])
        assertEquals((1..2).toList(), hidden.shown { FloorSelect.tick(1, it) })
        assertEquals(emptyList<Int>(), hidden.shown { FloorSelect.bar(2, it) }); assertEquals(0, y[marker(2)])
        withDials("dg_floors_by_level = true") {
            val (byLevel, at) = drawn()
            assertEquals((1..11).toList(), byLevel.shown { FloorSelect.bar(0, it) }); assertEquals(110, at[marker(0)]) // level 21: floor 11
            assertEquals((1..8).toList(), byLevel.shown { FloorSelect.bar(1, it) }); assertEquals(80, at[marker(1)]) // level 15: floor 8
            assertEquals((1..8).toList(), byLevel.shown { FloorSelect.tick(0, it) }, "the ticks are still the floors cleared")
        }
    }

    private fun gem(c: Int) = ComplexitySelect.FIRST + 5 * (c - 1)
    private fun number(c: Int) = gem(c) + 4

    /** What [p] is sent by [act]: each text by its component of [iface], and each component of it hidden or shown. */
    private fun sent(p: Player, iface: Int, act: () -> Unit): Pair<Map<Int, String>, Map<Int, Boolean>> {
        val session = p.details.session as MockSession
        core.net.packet.PacketWriteQueue.flush(); session.clear()
        act()
        core.net.packet.PacketWriteQueue.flush()
        fun int(b: ByteArray, at: Int, order: IntArray) = order.fold(0) { v, i -> v shl 8 or (b[at + i].toInt() and 0xff) }
        val texts = session.receivedPackets.filter { it.opcode == 171 }.mapNotNull { k ->
            val end = k.payload.drop(4).indexOf(0.toByte()) + 4
            val hash = int(k.payload, 0, intArrayOf(1, 0, 3, 2))
            if (hash ushr 16 != iface) null else (hash and 0xffff) to String(k.payload, 4, end - 4, Charsets.ISO_8859_1)
        }.toMap()
        val hidden = session.receivedPackets.filter { it.opcode == 21 }.map { int(it.payload, 3, intArrayOf(3, 2, 1, 0)) to (-it.payload[0] == 1) }
            .filter { it.first ushr 16 == iface }.associate { (it.first and 0xffff) to it.second }
        return texts to hidden
    }

    /** A leader of complexity 3 whose friend has opened only 1: 2 and up are grey without their button, with the friend named. */
    @Test fun a_complexity_the_party_cannot_play_is_grey_says_who_and_takes_no_click() {
        val leader = dungeoneer("cx-a"); val friend = dungeoneer("cx-b")
        Dungeoneering.save(leader, DungeonProgress(complexity = 3))
        val g = Parties.form(leader)!!
        val (alone, _) = sent(leader, ComplexitySelect.IFACE) { ComplexitySelect.open(leader) }
        assertEquals(listOf("1", "2", "3", "<col=9f9f9f>4</col>"), (1..4).map { alone[number(it)] })
        Parties.invite(leader, friend); Parties.accept(friend, g)
        val (texts, hidden) = sent(leader, ComplexitySelect.IFACE) { ComplexitySelect.open(leader) }
        assertEquals("1", texts[number(1)])
        for (c in 2..6) assertEquals("<col=9f9f9f>$c</col>", texts[number(c)])
        assertEquals((2..6).toList(), (1..6).filter { hidden[gem(it)] == true }, "no button to press on the grey ones")
        assertTrue(friend.username in texts[25].orEmpty(), "who it is shut to: ${texts[25]}")
        ComplexitySelect.click(leader, gem(3)); ComplexitySelect.click(leader, ComplexitySelect.CONFIRM)
        assertEquals(1, Parties.floorAndComplexity(leader).second)
    }

    @Test fun a_floor_past_the_partys_deepest_takes_no_click() {
        val (leader, _) = twoOfDifferentProgress("deep")
        FloorSelect.open(leader)
        FloorSelect.click(leader, FloorSelect.FIRST_ROW + 1) // floor 2
        FloorSelect.click(leader, FloorSelect.FIRST_ROW + 8) // floor 9, which the leader alone has open
        FloorSelect.click(leader, FloorSelect.CONFIRM)
        assertEquals(2, Parties.floorAndComplexity(leader).first)
    }

    /** The leader chose complexity 3, then one who has only opened 1 joined: the leader is asked before the party goes down at 1. */
    @Test fun the_leader_is_asked_before_a_choice_is_lowered_for_a_member() {
        val leader = dungeoneer("low-a"); val friend = dungeoneer("low-b")
        Dungeoneering.save(leader, DungeonProgress(complexity = 3))
        val g = Parties.form(leader)!!
        assertNull(Parties.choose(leader, complexity = 3))
        Parties.invite(leader, friend); Parties.accept(friend, g)
        fun asked(): String { Dungeoneering.climbDown(leader); return sent(leader, 228) { leader.dialogueInterpreter.handle(0, 0) }.first.values.joinToString() }
        assertTrue("complexity 1?" in asked())
        leader.dialogueInterpreter.handle(0, 3) // No
        TestUtils.advanceTicks(2, false)
        assertNull(Dungeon.of(leader))
        asked(); leader.dialogueInterpreter.handle(0, 2) // Yes, and on to the size
        leader.dialogueInterpreter.handle(0, 2); leader.dialogueInterpreter.handle(0, 3)
        TestUtils.advanceTicks(2, false)
        assertEquals(1, Dungeon.of(leader)?.settings?.complexity)
    }

    /** One who leaves the peninsula while the leader chooses the floor isn't taken from where they went. */
    @Test fun the_party_that_goes_down_is_the_one_still_there() {
        val leader = dungeoneer("still-a"); val friend = dungeoneer("still-b")
        val g = Parties.form(leader)!!
        Parties.invite(leader, friend); Parties.accept(friend, g)
        fun goDown() {
            Dungeoneering.climbDown(leader)
            leader.dialogueInterpreter.handle(0, 2) // the size
        }
        goDown()
        friend.location = Location.create(3222, 3218, 0)
        leader.dialogueInterpreter.handle(0, 2) // for how many
        TestUtils.advanceTicks(2, false)
        assertNull(Dungeon.of(friend)); assertNull(Dungeon.of(leader))
        friend.location = Location.create(3445, 3730, 0)
        goDown(); leader.dialogueInterpreter.handle(0, 2)
        TestUtils.advanceTicks(2, false)
        assertNotNull(Dungeon.of(leader)); assertSame(Dungeon.of(leader), Dungeon.of(friend))
    }

    @Test fun only_the_leader_takes_the_party_down() {
        val leader = dungeoneer("down"); val member = dungeoneer("member")
        val g = Parties.form(leader)!!
        Parties.invite(leader, member); Parties.accept(member, g)
        Dungeoneering.climbDown(member)
        assertNull(Dungeon.of(member)); assertNull(Dungeon.of(leader))
    }

    @Test fun nobody_goes_down_without_a_party() {
        val solo = dungeoneer("solo")
        Dungeoneering.climbDown(solo)
        assertNull(Dungeon.of(solo)) // even alone, a party is formed first
    }

    @Test fun a_party_plays_medium_and_large_floors_together() {
        val (a, b, c) = listOf(dungeoneer("m1"), dungeoneer("m2"), dungeoneer("m3"))
        val medium = Dungeoneering.start(listOf(a, b), DungeonSettings(1, 1, DungeonSize.MEDIUM, 2))!!
        TestUtils.advanceTicks(2, false)
        assertSame(medium, Dungeon.of(b))
        assertEquals(DungeonSize.MEDIUM, medium.settings.size)
        assertTrue(medium.layout.rooms.size > 16) // more rooms than a small floor's whole 4 x 4
        listOf(a, b).forEach { medium.leave(it, false) }
        assertNull(Dungeoneering.start(listOf(a, b), DungeonSettings(1, 1, DungeonSize.LARGE, 2))) // large takes three
        val large = Dungeoneering.start(listOf(a, b, c), DungeonSettings(1, 1, DungeonSize.LARGE, 3))!!
        TestUtils.advanceTicks(2, false)
        assertTrue(listOf(a, b, c).all { Dungeon.of(it) === large })
    }

    @Test fun the_boss_ladder_shows_the_end_screen_and_leave_takes_you_out() {
        val p = dungeoneer("end")
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        climbTheBossLadder(p, d)
        assertTrue(FloorEnd.ended(d))
        assertTrue(p.interfaceManager.hasMainComponent(EndScreen.IFACE))
        assertTrue(Dungeoneering.tokens(p) > 0)
        FloorEnd.choose(p, FloorEnd.LEAVE)
        TestUtils.advanceTicks(2, false)
        assertNull(Dungeon.of(p))
        assertEquals(Dungeon.OUTSIDE, p.location)
    }

    @Test fun leaving_the_party_on_the_end_screen_pays_nothing_more() {
        val p = dungeoneer("paidonce")
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        climbTheBossLadder(p, d)
        val paid = p.skills.getExperience(Skills.DUNGEONEERING) to Dungeoneering.tokens(p)
        Parties.leave(p)
        assertNull(Dungeon.of(p))
        assertEquals(paid, p.skills.getExperience(Skills.DUNGEONEERING) to Dungeoneering.tokens(p))
    }

    @Test fun ready_goes_on_to_the_next_floor() {
        val p = dungeoneer("next", level = 3)
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        climbTheBossLadder(p, d)
        FloorEnd.choose(p, FloorEnd.READY)
        TestUtils.advanceTicks(2, false)
        val next = Dungeon.of(p)
        assertNotNull(next); assertNotSame(d, next)
        assertEquals(2, next!!.settings.floor)
    }

    @Test fun each_member_picks_on_their_own_numbered_box() {
        val (a, b) = listOf(dungeoneer("box1"), dungeoneer("box2"))
        val d = Dungeoneering.start(listOf(a, b), DungeonSettings(1, 1, DungeonSize.SMALL, 2))!!
        TestUtils.advanceTicks(2, false)
        FloorEnd.end(d)
        EndScreen.click(a, 13, 155) // the arrow only skips the animation
        EndScreen.click(a, EndScreen.BOXES[1], 155) // the other's box
        assertNull(FloorEnd.choice(d, a.name)); assertNull(FloorEnd.choice(d, b.name))
        EndScreen.click(a, EndScreen.BOXES[0], 155)
        EndScreen.click(b, EndScreen.BOXES[1], 196) // its second option
        assertEquals(FloorEnd.READY, FloorEnd.choice(d, a.name)); assertEquals(FloorEnd.LEAVE, FloorEnd.choice(d, b.name))
        TestUtils.advanceTicks(2, false)
        assertNotNull(Dungeon.of(a)); assertNotSame(d, Dungeon.of(a))
        assertNull(Dungeon.of(b))
    }

    @Test fun closing_the_end_screen_early_asks_in_the_chatbox() {
        val p = dungeoneer("esc")
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        FloorEnd.end(d)
        p.interfaceManager.close()
        assertFalse(p.interfaceManager.hasMainComponent(EndScreen.IFACE))
        TestUtils.advanceTicks(2, false)
        assertNotNull(p.dialogueInterpreter.dialogue)
        p.dialogueInterpreter.handle(228, 3) // the second option
        assertEquals(FloorEnd.LEAVE, FloorEnd.choice(d, p.name))
    }

    @Test fun the_next_floor_starts_when_the_count_is_over() {
        val p = dungeoneer("count")
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        FloorEnd.end(d)
        TestUtils.advanceTicks(FloorEnd.CHOICE_TICKS - 3, false)
        assertSame(d, Dungeon.of(p)) // the animation has its 35 seconds
        TestUtils.advanceTicks(5, false)
        assertNotNull(Dungeon.of(p)); assertNotSame(d, Dungeon.of(p))
    }

    @Test fun ready_brings_the_party_out_while_the_world_moves_to_its_update() {
        val p = dungeoneer("moves", level = 3)
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        climbTheBossLadder(p, d)
        platform.relay.Crossing.state = platform.relay.Crossing.State.MOVING
        try {
            FloorEnd.choose(p, FloorEnd.READY)
            TestUtils.advanceTicks(2, false)
        } finally { platform.relay.Crossing.state = platform.relay.Crossing.State.NONE }
        assertNull(Dungeon.of(p)); assertEquals(Dungeon.OUTSIDE, p.location)
    }

    @Test fun a_bound_item_comes_back_worn_on_the_next_floor() {
        val p = dungeoneer("bind")
        val (item, bound) = Binds.boundOf.entries.first { equipSlot(it.value) == EquipmentSlot.WEAPON }
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        p.inventory.add(Item(item))
        assertNull(Binds.bind(p, p.inventory[p.inventory.getSlot(Item(item))]))
        assertTrue(p.inventory.containsItem(Item(bound)))
        val other = Binds.boundOf.keys.first { it != item && !Binds.isAmmo(Binds.boundOf.getValue(it)) }
        p.inventory.add(Item(other))
        assertNull(Binds.bind(p, p.inventory[p.inventory.getSlot(Item(other))])) // bound, but level 1 takes one item a floor
        d.leave(p, false)
        assertFalse(p.inventory.containsItem(Item(bound))) // left behind, as all the floor gave
        Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        assertEquals(bound, p.equipment[EquipmentSlot.WEAPON.ordinal]?.id)
        assertEquals(0, p.inventory.getAmount(Binds.boundOf.getValue(other)) + p.equipment.getAmount(Binds.boundOf.getValue(other)))
    }

    /** [p] binds [n] items of the floor's own (no ammunition), returning their bound copies. */
    private fun bindSome(p: Player, n: Int): List<Int> = Binds.boundOf.keys.filter { !Binds.isAmmo(Binds.boundOf.getValue(it)) }
        .distinctBy { Binds.boundOf.getValue(it) }.take(n).map { id ->
            p.inventory.add(Item(id)); assertNull(Binds.bind(p, p.inventory[p.inventory.getSlot(Item(id))])); p.inventory.remove(Item(Binds.boundOf.getValue(id)))
            Binds.boundOf.getValue(id)
        }

    @Test fun ten_items_bind_and_an_eleventh_waits_for_one_destroyed() {
        val p = dungeoneer("pool")
        Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        val ten = bindSome(p, 10)
        val eleventh = Binds.boundOf.keys.first { !Binds.isAmmo(Binds.boundOf.getValue(it)) && Binds.boundOf.getValue(it) !in ten }
        p.inventory.add(Item(eleventh))
        assertNotNull(Binds.bind(p, p.inventory[p.inventory.getSlot(Item(eleventh))]))
        Binds.destroy(p, ten[0])
        assertNull(Binds.bind(p, p.inventory[p.inventory.getSlot(Item(eleventh))]))
        assertEquals(10, Binds.items(p).size)
    }

    /** The Smuggler's one trade window (tabs in his window, not a chat menu): Trade opens it with
     *  no menu, his stock is under its tabs (Resources, Supplies, Tools), a tab's button shows that tab's stock with the
     *  window still open, and every item of every tab is bought for rusty coins with its Buy 1, at each complexity. */
    @Test fun the_smuggler_sells_his_whole_stock_from_the_tabs_of_one_window() {
        val p = dungeoneer("smugglerbuy", level = 60)
        val window = core.game.component.Component(620)
        fun open() = p.interfaceManager.hasMainComponent(620) && p.dialogueInterpreter.actions.isEmpty()
        for (complexity in 1..6) {
            val d = Dungeon(DungeonSettings(1, complexity, DungeonSize.SMALL, 1), listOf(p), 1L).also { it.start() }
            TestUtils.advanceTicks(2, false)
            Smuggler.trade(p, d)
            assertEquals(complexity > 1, open(), "complexity $complexity: his window and no chat menu, nothing to sell at 1")
            val tabs = d.smuggler.firstOrNull()?.tabs.orEmpty()
            assertEquals(d.smuggler, tabs.filterNotNull())
            val bought = HashSet<Int>()
            for ((i, tab) in tabs.withIndex()) {
                InterfaceListeners.run(p, window, 155, Shop.TAB + i, -1, -1) // the tab, where another is the open one
                assertTrue(open(), "complexity $complexity: the window stays open on ${Shop.TAB_NAMES[i]}")
                if (tab == null) continue
                assertSame(tab, p.getAttribute<Shop>("shop"))
                assertTrue(tab.stock.size <= 40, "${Shop.TAB_NAMES[i]}: ${tab.stock.size}")
                for (slot in tab.stock.indices) {
                    val id = tab.stock[slot].itemId
                    p.inventory.clear(); p.inventory.add(Item(Smuggler.COINS, 1_000_000)) // past his dearest: grave creeper branches, 117,500
                    InterfaceListeners.run(p, window, 196, 23, slot, -1) // the grid's Buy 1
                    assertTrue(p.inventory.getAmount(id) >= 1, "complexity $complexity, ${Shop.TAB_NAMES[i]}: ${core.cache.def.impl.ItemDefinition.forId(id).name}")
                    bought.add(id)
                }
            }
            assertEquals(Smuggler.stock(complexity).toSet(), bought, "complexity $complexity: all of it")
            if (complexity >= 5) {
                assertEquals(listOf(40, 25, 21), tabs.map { it!!.stock.size }, "complexity $complexity: resources, supplies, tools")
                assertTrue(tabs[2]!!.stock.any { it.itemId == Dg.obj(17796) } && tabs[2]!!.stock.any { it.itemId == Dg.obj(17794) }, "feathers and the fly fishing rod are tools")
            }
            p.interfaceManager.close()
            d.leave(p, false)
        }
    }

    /** A Buy X whose amount is typed after a tab switch buys from the tab then open, whole: a pile players sold to
     *  Tools (past its own 21 slots) bought out is gone, not kept at one by Resources' 40 slots (round-4 review: a
     *  sold item bought again and again). */
    @Test fun a_buy_x_typed_after_a_tab_switch_buys_from_the_open_tab_whole() {
        val p = dungeoneer("smugglerx", level = 60)
        val window = core.game.component.Component(620)
        val d = Dungeon(DungeonSettings(1, 5, DungeonSize.SMALL, 1), listOf(p), 1L).also { it.start() }
        TestUtils.advanceTicks(2, false)
        Smuggler.trade(p, d)
        val (resources, _, tools) = d.smuggler.first().tabs.map { it!! }
        val sold = resources.stock[0].itemId // one Tools doesn't stock, as a player would sell it there
        val pile = tools.getContainer(p).also { it.add(Item(sold, 3)) }
        val slot = pile.getSlot(Item(sold))
        assertTrue(slot in tools.stock.size until resources.stock.size, "past Tools' own stock, inside Resources': $slot")
        p.inventory.clear(); p.inventory.add(Item(Smuggler.COINS, 1_000_000))
        InterfaceListeners.run(p, window, 155, Shop.TAB + 0, -1, -1) // Resources
        InterfaceListeners.run(p, window, 234, 23, slot, -1) // Buy X
        InterfaceListeners.run(p, window, 155, Shop.TAB + 2, -1, -1) // Tools, the amount not typed yet
        getAttribute<((Any) -> Any?)?>(p, "runscript", null)!!.invoke(3)
        assertEquals(3, p.inventory.getAmount(sold))
        assertNull(pile[slot], "the pile is bought out")
        InterfaceListeners.run(p, window, 196, 23, slot, -1) // Buy 1 on the emptied slot
        assertEquals(3, p.inventory.getAmount(sold), "nothing more comes from it")
        p.interfaceManager.close()
        d.leave(p, false)
    }

    @Test fun the_smuggler_sets_up_loadouts_and_the_ticked_one_comes_next_floor() {
        val p = dungeoneer("loadout", level = 20) // two bound items a floor
        assertTrue("Bind" in NPCDefinition.forId(Dg.npc(content.minigame.dungeoneering.Smuggler.NPC_ID)).options.filterNotNull())
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        val (a, b, c) = bindSome(p, 3)
        assertEquals(listOf(a, b), Binds.loadout(p, 0)) // the first two fill the start-with loadout
        BindSetup.open(p)
        assertTrue(p.interfaceManager.hasMainComponent(BindSetup.IFACE))
        BindSetup.click(p, 26 + 2, 196) // the third bound item's "Loadout 2"
        BindSetup.click(p, 26 + 0, 196)
        BindSetup.click(p, 26 + 1, 196) // a third in loadout 2: over level 20's two
        assertEquals(listOf(c, a), Binds.loadout(p, 1))
        BindSetup.click(p, 99 + 1, 155) // loadout 2's tick
        assertEquals(1, Binds.start(p))
        d.leave(p, false)
        Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        fun has(id: Int) = p.inventory.getAmount(id) + p.equipment.getAmount(id) > 0
        assertEquals(listOf(true, false, true), listOf(a, b, c).map { has(it) })
        BindSetup.click(p, 105 + 0, 155) // loadout 1's Use: its items now, loadout 2's own back
        assertEquals(listOf(true, true, false), listOf(a, b, c).map { has(it) })
        assertEquals(0, Binds.start(p))
    }

    @Test fun the_blood_necklace_hits_a_fighting_neighbour_and_heals_its_wearer() {
        val p = dungeoneer("blood")
        val other = dungeoneer("blood2")
        p.skills.setStaticLevel(Skills.HITPOINTS, 91); p.skills.lifepoints = 50
        Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        val necklace = content.minigame.dungeoneering.BloodNecklace.IDS.first()
        assertEquals(EquipmentSlot.NECK, equipSlot(necklace))
        for (charm in listOf(Dg.obj(17289), Dg.obj(15833))) { // the seeker's charm and its (b): the necklace's slot, 2011's bonuses
            assertEquals(EquipmentSlot.NECK, equipSlot(charm))
            assertEquals(15, core.cache.def.impl.ItemDefinition.forId(charm).getConfiguration<IntArray>(core.game.system.config.ItemConfigParser.BONUS)[4])
        }
        p.equipment.add(Item(necklace), true, false)
        val near = core.game.node.entity.npc.NPC(1, p.location.transform(1, 1, 0)).also { it.isWalks = false; it.init() }
        val idle = core.game.node.entity.npc.NPC(1, p.location.transform(-1, 0, 0)).also { it.isWalks = false; it.init() }
        other.location = near.location.transform(1, 0, 0)
        near.properties.combatPulse.attack(other)
        assertEquals(4, content.minigame.dungeoneering.BloodNecklace.pulse(p)) // 2011's 40, a tenth; only the one fighting
        assertEquals(54, p.skills.lifepoints)
        near.clear(); idle.clear()
    }

    @Test fun the_sagittarian_longbow_wields_at_99_ranged() {
        val p = dungeoneer("sag")
        val bow = core.cache.def.impl.ItemDefinition.forId(Dg.obj(16337))
        p.skills.setStaticLevel(Skills.RANGE, 98)
        assertFalse(bow.hasRequirement(p, true, false))
        p.skills.setStaticLevel(Skills.RANGE, 99)
        assertTrue(bow.hasRequirement(p, true, false))
        assertEquals(mapOf(Skills.RANGE to 99), bow.getConfiguration<Map<Int, Int>>(core.game.system.config.ItemConfigParser.REQUIREMENTS))
    }

    @Test fun a_gem_amulet_binds_and_comes_back_worn() {
        val p = dungeoneer("amulet")
        val amulet = Binds.AMULETS.last()
        assertEquals("Diamond amulet (b)", core.api.getItemName(Binds.boundOf.getValue(amulet)))
        assertEquals("Bind", core.cache.def.impl.ItemDefinition.forId(amulet).inventoryOptions[2])
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        p.inventory.add(Item(amulet))
        assertNull(Binds.bind(p, p.inventory[p.inventory.getSlot(Item(amulet))]))
        d.leave(p, false)
        Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        assertEquals(Binds.boundOf.getValue(amulet), p.equipment[EquipmentSlot.NECK.ordinal]?.id)
    }

    @Test fun the_skill_guide_lists_the_binds_at_2013s_levels() {
        // its Item Binding rows: one item, the ammunition, then two to five items
        assertEquals(listOf(1, 1, 20, 50, 90, 120), tests.guide(3355).getValue(2).map { it.first })
    }

    @Test fun one_kind_of_ammunition_binds_up_to_225() {
        val p = dungeoneer("ammo")
        val (a, b) = Binds.boundOf.keys.filter { Binds.isAmmo(Binds.boundOf.getValue(it)) }.take(2)
        val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        fun bind(id: Int, n: Int): String? { p.inventory.add(Item(id, n)); return Binds.bind(p, p.inventory[p.inventory.getSlot(Item(id))]) }
        assertNull(bind(a, 300)) // 225 of it bound, the rest left as it was
        assertNotNull(bind(b, 10)) // another kind waits for this one destroyed
        assertEquals(listOf(Binds.boundOf.getValue(a) to 225), Binds.ammo(p))
        d.leave(p, false)
        Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        Binds.ammo(p).forEach { (id, n) -> assertEquals(n, p.inventory.getAmount(id) + p.equipment.getAmount(id)) }
    }

    @Test fun the_tutor_gives_a_ring_to_one_without() {
        val p = dungeoneer("tutor")
        assertFalse(KinshipListeners.giveRing(p))
        p.inventory.clear()
        assertTrue(KinshipListeners.giveRing(p))
        assertTrue(p.inventory.containsItem(Item(ring)))
    }

    /** Thok's menu: why no cape, the cape (99), the master cape (120), goodbye; an answer is its button plus one. */
    private fun buyFromThok(p: Player, option: Int) {
        core.api.openDialogue(p, content.minigame.dungeoneering.ThokDialogue(), core.game.node.entity.npc.NPC(KinshipListeners.THOK))
        p.dialogueInterpreter.handle(0, 1) // past his greeting
        p.dialogueInterpreter.handle(0, option + 1)
        p.dialogueInterpreter.handle(0, 1) // past his price
        p.dialogueInterpreter.handle(0, 2) // "Yes, please."
    }

    @Test fun thok_sells_the_master_cape_at_120_and_the_cape_untrimmed() {
        val p = dungeoneer("thok", level = 119)
        p.skills.setStaticLevel(Skills.ATTACK, 99)
        p.inventory.add(Item(995, 500_000))
        buyFromThok(p, 3)
        assertFalse(p.inventory.containsItem(Item(KinshipListeners.MASTER_CAPE)), "120 Dungeoneering first")
        buyFromThok(p, 2)
        assertTrue(p.inventory.containsItem(Item(KinshipListeners.CAPE)), "untrimmed with another 99")
        p.skills.setStaticLevel(Skills.DUNGEONEERING, 120)
        buyFromThok(p, 3)
        assertTrue(p.inventory.containsItem(Item(KinshipListeners.MASTER_CAPE)))
        assertEquals(500_000 - 99_000 - 120_000, p.inventory.getAmount(995))
    }

    @Test fun the_skills_tab_has_every_skill_with_dungeoneering_last() {
        val tab = content.interfaces.StatsTabInterface.SkillConfig.values()
        assertEquals((0 until Skills.NUM_SKILLS).toSet(), tab.map { it.skillID }.toSet())
        assertEquals(25, tab.map { it.buttonID }.toSet().size)
        assertEquals(158 to 25, content.interfaces.StatsTabInterface.SkillConfig.DUNGEONEERING.let { it.buttonID to it.configID })
    }
}
