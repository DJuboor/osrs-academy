package content

import TestUtils
import content.data.Quests
import content.quest.taleofthemuspah.*
import content.quest.taleofthemuspah.TaleOfTheMuspah.Companion as Q
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * The Tale of the Muspah: the locs the code names stand at their tiles in the cache, the raft table is the 2009 wiki's,
 * and the quest plays from the statue to the end: the cave copy, the ice, the canoe and Jhallan's resting place.
 */
class TaleOfTheMuspahTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TaleOfTheMuspah())
            MuspahListeners().defineListeners()
            MuspahListeners().startup()
        }
    }

    private fun stage(p: Player, s: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_TALE_OF_THE_MUSPAH), s)
    private fun at(x: Int, y: Int) = Location.create(x, y, 0)
    private fun talkThrough(p: Player) {
        repeat(12) {
            if (p.dialogueInterpreter.dialogue == null) return
            p.dialogueInterpreter.handle(0, 0); TestUtils.advanceTicks(2, false)
        }
    }

    @Test
    fun every_loc_the_code_names_stands_at_its_tile() {
        val fixed = listOf(
            MuspahIds.CANOE_BACK to at(2855, 3934), MuspahIds.CAVERN to at(2865, 3923), MuspahIds.CAVERN_EXIT to Location.create(2842, 10365, 0),
            MuspahIds.LEAVE_CAVE to at(3420, 5509), MuspahIds.INNER_OPENING_SOUTH to at(3406, 5524), MuspahIds.INNER_OPENING_NORTH to at(3406, 5529),
            MuspahIds.DRIFTWOOD_PILE to at(3411, 5541), MuspahIds.FLAT_ROCK_LAST - 1 to at(3422, 5515), MuspahIds.FLAT_ROCK_LAST to at(3422, 5518),
            MuspahIds.SAPPHIRE_ROCKS[0] to at(3412, 5533), MuspahIds.SAPPHIRE_ROCKS[1] to at(3413, 5533), MuspahIds.SAPPHIRE_ROCKS[2] to at(3410, 5532),
            MuspahIds.MOUND_EAST to at(3444, 5546), MuspahIds.MOUND_WEST to at(3401, 5541), MuspahIds.MOUND_SOUTH to at(3430, 5532),
            MuspahIds.BLOCKED_STREAM to at(3444, 5543), MuspahIds.BLOCKED_STREAM to at(3400, 5544), MuspahIds.BLOCKED_STREAM to at(3427, 5531),
            MuspahIds.BRIDGE_B to at(3485, 5539), MuspahIds.BRIDGE_A to at(3485, 5542),
            MuspahIds.CAVE_OPENING to MuspahListeners.CAVE_MOUTH,
            // placed by the server at startup
            MuspahIds.SAND_PILE to MuspahIds.SAND_PILE_AT, MuspahIds.FALLEN_LOG to MuspahIds.FALLEN_LOG_AT,
        )
        val wrong = fixed.filter { (id, loc) -> RegionManager.getObject(loc.x, loc.y, loc.z, id) == null }.map { (id, loc) -> "$id at $loc: ${RegionManager.getObject(loc)?.id}" }
        assertTrue(wrong.isEmpty(), "$wrong")
    }

    @Test
    fun the_cave_mouth_is_walked_to_up_the_mountain_path_and_left_onto_it() {
        // 575 cut the path into the mountain to the mouth; 530's square is solid rock there
        val mouth = RegionManager.getObject(MuspahListeners.CAVE_MOUTH.x, MuspahListeners.CAVE_MOUTH.y, 0, MuspahIds.CAVE_OPENING)!!
        val path = core.game.world.map.path.Pathfinder.find(at(2734, 3724), mouth)
        assertTrue(path.isSuccessful && !path.isMoveNear, "the mouth is reached from the path below it")
        assertTrue(!RegionManager.isClipped(MuspahCave.OUTSIDE), "leaving the caves puts the player on open ground")
    }

    @Test
    fun the_rafts_melt_each_side_as_the_wiki_tables_them() {
        val s = MuspahCave.Stream.values().toList()
        fun open(vararg o: MuspahCave.Stream) = o.toSet()
        assertEquals(MuspahCave.Side.EAST, MuspahCave.sideFor(open(s[2]), MuspahCave.Shore.NORTH_WEST, 5))
        assertEquals(MuspahCave.Side.NORTH, MuspahCave.sideFor(open(s[2]), MuspahCave.Shore.NORTH_WEST, 3))
        assertEquals(MuspahCave.Side.SOUTH, MuspahCave.sideFor(open(s[1]), MuspahCave.Shore.SOUTH_EAST, 4))
        assertEquals(MuspahCave.Side.WEST, MuspahCave.sideFor(open(s[0]), MuspahCave.Shore.WEST, 2))
        assertNull(MuspahCave.sideFor(open(s[2]), MuspahCave.Shore.NORTH_WEST, 2))
        assertNull(MuspahCave.sideFor(s.toSet(), MuspahCave.Shore.NORTH_WEST, 5))
    }

    /** Each move of the helper's is made as a player makes it: what it names is reached on foot from where they stand, then clicked. */
    @Test
    fun the_helper_leads_from_the_mountain_path_to_the_melted_ice() {
        TestUtils.getMockPlayer("muspah-rafts").use { p ->
            p.inventory.add(Item(Items.SPADE_952), Item(Items.KNIFE_946), Item(Items.TINDERBOX_590))
            stage(p, Q.TAUGHT)
            MuspahCave.enter(p); TestUtils.advanceTicks(2, false)
            var moves = 0
            while (Q.stage(p) < Q.MELTED) {
                assertTrue(++moves < 60, "the ice still stands after $moves moves: ${MuspahCave.melted(p)}")
                val move = MuspahCave.raftMove(p)
                assertNotNull(move, "no move with the ice standing, at ${p.location}")
                make(p, move!!)
            }
            assertEquals(0, p.inventory.getAmount(MuspahIds.FIRE_RAFT_ITEM))
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun make(p: Player, move: Map<String, Any>) {
        fun click(m: Map<String, Any>, option: String) {
            val at = Location.create(m["x"] as Int, m["y"] as Int, 0)
            val thing = RegionManager.getObject(at)!!
            var path = core.game.world.map.path.Pathfinder.find(p, thing)
            fun walk() = path.points.lastOrNull()?.let { p.teleport(Location.create(it.x, it.y, 0)); TestUtils.advanceTicks(1, false) }
            repeat(3) { if (path.isMoveNear) { walk(); path = core.game.world.map.path.Pathfinder.find(p, thing) } } // farther than one click finds a way
            assertTrue(path.isSuccessful && !path.isMoveNear, "$option on ${thing.name} at $at cannot be reached from ${p.location}")
            walk()
            core.game.interaction.InteractionListeners.run(thing.id, core.game.interaction.IntType.SCENERY, option.lowercase(), p, thing)
            TestUtils.advanceTicks(5, false)
        }
        val target = move["target"] as Map<String, Any>?
        (move["action"] as Map<String, Any>?)?.let { return click(target!!, it["option"] as String) }
        if (target != null) { p.teleport(Location.create(target["x"] as Int, target["y"] as Int, 0)); TestUtils.advanceTicks(1, false) }
        for (c in move["clicks"] as List<Map<String, Any>>) when (c["option"]) {
            "Take" -> click(c, "Take")
            "Make-fireraft" -> MuspahCave.makeRaft(p)
            "Launch" -> { MuspahCave.launch(p); TestUtils.advanceTicks(3, false) } // a click every few ticks, as a person clicks
        }
        TestUtils.advanceTicks(16, false)
    }

    @Test
    fun jhallan_sleeps_only_in_the_far_west_caves_south_end() {
        assertEquals("suitable", MuspahListeners.verdict(Location.create(2820, 10308, 0)))
        assertEquals("warm", MuspahListeners.verdict(MuspahListeners.JHALLAN_WAITS))
        assertEquals("tunnel", MuspahListeners.verdict(Location.create(2836, 10330, 0)))
    }

    @Test
    fun the_quest_plays_from_the_statue_to_the_end() {
        TestUtils.getMockPlayer("muspah-play").use { p ->
            p.inventory.add(Item(Items.SPADE_952), Item(Items.KNIFE_946), Item(Items.BRONZE_AXE_1351))
            stage(p, Q.DESCRIBED)
            MuspahListeners.digStatue(p); TestUtils.advanceTicks(5, false); talkThrough(p)
            assertEquals(Q.STATUE, Q.stage(p))

            // the bridged cave: bore the four sapphires, enchant them, and the creature wakes
            stage(p, Q.BRIDGE)
            MuspahCave.enter(p); TestUtils.advanceTicks(2, false)
            val run = MuspahCave.current(p)
            assertNotNull(run)
            assertTrue(p.location.regionId != 13910, "the player is in their own copy")
            assertEquals(MuspahIds.ICE_BLOCK_BORE, RegionManager.getObject(run!!.local(MuspahCave.ICE_BLOCK_TILE))?.id)
            p.inventory.add(Item(Items.SAPPHIRE_1607, 4))
            MuspahCave.bore(p)
            assertEquals(Q.BORED, Q.stage(p))
            p.inventory.add(Item(Items.WATER_RUNE_555, 4), Item(Items.COSMIC_RUNE_564, 4))
            MuspahCave.enchant(p); TestUtils.advanceTicks(6, false); talkThrough(p)
            assertEquals(Q.AWAKE, Q.stage(p))
            assertEquals(4, p.inventory.getAmount(Items.SAPPHIRE_1607))
            MuspahCave.leave(p); TestUtils.advanceTicks(2, false)
            assertNull(MuspahCave.current(p))
            assertEquals(MuspahCave.OUTSIDE, p.location)

            // the canoe and the caverns
            stage(p, Q.CANOE_SHOWN)
            MuspahListeners.makeCanoe(p); talkThrough(p); TestUtils.advanceTicks(5, false)
            assertEquals(Q.CANOE_MADE, Q.stage(p))
            MuspahListeners.canoe(p, true)
            assertEquals(Q.UNDER_SITE, Q.stage(p))
            MuspahListeners.enterCaverns(p)
            val jhallan: NPC = MuspahListeners.jhallan(p)!!
            assertEquals("warm", MuspahListeners.spotVerdict(p))
            jhallan.teleport(Location.create(2820, 10308, 0)); TestUtils.advanceTicks(2, false)
            assertEquals("suitable", MuspahListeners.spotVerdict(p))
            MuspahListeners.settle(p, jhallan)
            assertEquals(Q.RESTING, Q.stage(p))
            MuspahCave.bore(p, jhallan)
            assertEquals(MuspahIds.JHALLAN_ENCHANT, jhallan.id)
            MuspahListeners.hibernate(p, jhallan)
            assertEquals(Q.HIBERNATING, Q.stage(p))

            p.questRepository.getQuest(Quests.THE_TALE_OF_THE_MUSPAH).finish(p)
            assertEquals(100, Q.stage(p))
            assertEquals(4, p.inventory.getAmount(Items.SAPPHIRE_1607))
        }
    }

    @Test
    fun the_historians_lamp_is_given_once_and_only_for_a_skill_of_ten() {
        TestUtils.getMockPlayer("muspah-lamp").use { p ->
            stage(p, Q.COMPLETE)
            MuspahListeners.historianLamp(p)
            val pick = core.api.getAttribute<((Int, Player) -> Unit)?>(p, "caller", null)!!
            pick(core.game.node.entity.skill.Skills.ATTACK, p)
            assertTrue(!core.api.getAttribute(p, "/save:muspah:lamp", false))
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.ATTACK, 10)
            val before = p.skills.getExperience(core.game.node.entity.skill.Skills.ATTACK)
            pick(core.game.node.entity.skill.Skills.ATTACK, p)
            pick(core.game.node.entity.skill.Skills.ATTACK, p)
            assertTrue(p.skills.getExperience(core.game.node.entity.skill.Skills.ATTACK) - before in 199.0..801.0)
            assertTrue(core.api.getAttribute(p, "/save:muspah:lamp", false))
        }
    }
}
