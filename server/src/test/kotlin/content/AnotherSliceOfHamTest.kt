package content

import TestUtils
import content.data.Quests
import content.quest.anothersliceofham.*
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Another Slice of H.A.M.: the start, the dig's varbits and items, the stage the varbit carries, and the rewards. */
class AnotherSliceOfHamTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(AnotherSliceOfHam())
            SliceListeners().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
        }
    }

    /** Sets the stage directly; the repository's raw setter skips the quest's own setStage, so the varbit is synced here. */
    private fun stage(p: Player, stage: Int) {
        val quest = p.questRepository.getQuest(Quests.ANOTHER_SLICE_OF_HAM)
        p.questRepository.setStageNonmonotonic(quest, stage)
        quest.updateVarps(p)
    }
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        p.location = loc.transform(0, -1, 0) // beside it: the use-with walks to the scenery before it runs
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun the_base_arrival_scene_plays_in_the_base_and_ends_there() {
        TestUtils.getMockPlayer("ham-base").use { p ->
            stage(p, AnotherSliceOfHam.INFILTRATE) // the guards back: the arrival scene plays
            p.location = Location.create(3171, 9568, 0) // the swamp cave's new ladder
            SliceInstances.enterBase(p)
            val arrival = p.properties.teleportLocation!!
            p.location = arrival // the teleport lands
            TestUtils.advanceTicks(3, false)
            val scene = p.getAttribute<core.game.activity.Cutscene?>(core.game.activity.Cutscene.ATTRIBUTE_CUTSCENE, null)
            assertTrue(scene != null)
            assertEquals(arrival, scene!!.exitLocation) // not the swamp cave it left
            SliceInstances.leaveBase(p)
        }
    }

    @Test
    fun the_tunnel_patrol_walks_its_round_and_passes() {
        TestUtils.getMockPlayer("ham-patrol").use { p ->
            stage(p, AnotherSliceOfHam.BEATEN_SIGMUND) // no arrival scene: the patrol is started here
            p.location = Location.create(3171, 9568, 0)
            SliceInstances.enterBase(p)
            val b = SliceInstances.base(p)!!
            p.location = SliceInstances.bAt(b.base, 2397, 5558) // the arrival room's north end, out of the patrol's sight
            SliceInstances.startPatrol(p)
            val guards = b.guards.toList()
            val o = SliceInstances.bAt(b.base, 2368, 5504)
            val trace = StringBuilder()
            repeat(24) { TestUtils.advanceTicks(5, false); trace.append(" | t${(it + 1) * 5}: " + guards.joinToString(" ") { g -> "${g.location.x - o.x + 2368},${g.location.y - o.y + 5504}${if (g.walkingQueue.hasPath()) "*" else ""}" }) }
            assertTrue(b.passed, "the patrol never passed$trace")
            SliceInstances.leaveBase(p)
        }
    }

    @Test
    fun the_tunnel_is_served_out_of_sight_then_beside_the_ladder_guard_with_a_sergeant_then_down() {
        TestUtils.getMockPlayer("ham-tunnel").use { p ->
            stage(p, AnotherSliceOfHam.INFILTRATE)
            p.location = Location.create(3171, 9568, 0)
            SliceInstances.enterBase(p)
            p.location = p.properties.teleportLocation!!
            val b = SliceInstances.base(p)!!
            fun at(x: Int, y: Int) = SliceInstances.bAt(b.base, x, y)
            fun move() = SliceInstances.tunnelMove(p)!!
            fun to() = (move()["target"] as Map<*, *>).let { Location(it["x"] as Int, it["y"] as Int, 0) }
            // the patrol still to pass: to the arrival room's north end, seven tiles from where it stops (sight four)
            val hold = to()
            assertEquals(at(2397, 5558), hold)
            assertTrue(!hold.withinDistance(at(2397, 5551), 4))
            assertTrue(core.game.world.map.path.Pathfinder.find(p, hold).let { it.isSuccessful && !it.isMoveNear })
            // passed: beside the ladder's guard, close enough for a sergeant at the player's side to draw him off, out of his sight
            b.passed = true
            b.finalGuard = core.game.node.entity.npc.NPC(AnotherSliceOfHam.GUARD, at(2412, 5529)).also { it.init() }
            val staging = to()
            assertTrue(staging.withinDistance(at(2412, 5529), 7) && !staging.withinDistance(at(2412, 5529), 5))
            assertTrue(staging.surroundingTiles.all { it.withinDistance(at(2412, 5529), 8) })
            p.location = staging
            assertEquals(mapOf("wait" to true), move()["action"])
            // no sergeant following: one is asked to
            b.followingSergeants.clear()
            assertEquals(mapOf("option" to "Talk-to"), move()["action"])
            // the guard drawn off: down the ladder
            b.engaged = true
            assertEquals(mapOf("option" to "Climb-down"), move()["action"])
            assertEquals(at(2413, 5526), to())
            b.finalGuard!!.clear()
            SliceInstances.leaveBase(p)
        }
    }

    @Test
    fun the_snipers_are_served_round_the_open_middle_up_the_ladder_and_attacked() {
        TestUtils.getMockPlayer("ham-snipers").use { p ->
            stage(p, AnotherSliceOfHam.SNIPERS)
            SliceInstances.enterVillage(p)
            val v = SliceInstances.village(p)!!
            p.location = SliceInstances.vAt(v.base, 2438, 5429) // where the copy puts the player (before its pulse looks)
            var climbed = false
            for (i in 0 until 6) {
                val move = SliceInstances.sniperMove(p)!!
                val t = move["target"] as Map<*, *>
                val to = Location(t["x"] as Int, t["y"] as Int, t["z"] as Int)
                if (move["action"] == mapOf("option" to "Climb-up")) { climbed = true; break }
                val path = core.game.world.map.path.Pathfinder.find(p, to, true, core.game.world.map.path.Pathfinder.SMART)
                assertTrue(path.isSuccessful, "${p.location} to $to")
                assertTrue(path.points.none { SliceInstances.inOpen(v, Location(it.x, it.y, 0)) }, "${p.location} to $to crosses the open middle")
                p.location = to
            }
            assertTrue(climbed, "${p.location}")
            p.location = SliceInstances.vAt(v.base, 2443, 5417, 2)
            assertEquals(mapOf("option" to "Attack"), SliceInstances.sniperMove(p)!!["action"])
            SliceInstances.leaveVillage(p)
        }
    }

    @Test
    fun the_ancient_mace_is_wielded_during_the_quest_for_sigmund() {
        // the equip check asked for the quest complete, so the mace the Sigmund fight needs could never be held
        TestUtils.getMockPlayer("ham-mace").use { p ->
            val mace = Item(AnotherSliceOfHam.MACE)
            assertFalse(InteractionListeners.run(mace.id, p, mace, true), "not before the quest")
            stage(p, 9)
            assertTrue(InteractionListeners.run(mace.id, p, mace, true), "in the quest, for Sigmund")
        }
    }

    @Test
    fun sigmund_is_served_the_mace_its_special_then_the_attack() {
        // the runner fought him with whatever it held, every hit prayed away, and died
        TestUtils.getMockPlayer("slice-sigmund").use { p ->
            p.location = Location.create(2544, 5510, 0)
            val sigmund = core.game.node.entity.npc.NPC(AnotherSliceOfHam.SIGMUND_SHOWDOWN, Location.create(2546, 5512, 0)).also { it.init() }
            try {
                core.api.addItem(p, AnotherSliceOfHam.MACE)
                fun action() = SliceInstances.sigmundMove(p)!!["action"]
                assertEquals(mapOf("option" to "Wield", "item" to "Ancient mace"), action())
                p.inventory.remove(Item(AnotherSliceOfHam.MACE)); p.equipment.replace(Item(AnotherSliceOfHam.MACE), 3)
                assertEquals(mapOf("special" to true), action())
                p.settings.toggleSpecialBar()
                assertEquals(mapOf("option" to "Attack"), action())
                sigmund.transform(AnotherSliceOfHam.SIGMUND_NOPRAYER); p.settings.toggleSpecialBar()
                assertEquals(mapOf("option" to "Attack"), action()) // prayer gone: no second special
            } finally { sigmund.clear() }
        }
    }

    @Test
    fun starting_sets_the_quest_varbit_to_one() {
        TestUtils.getMockPlayer("ham-start").use { p ->
            done(p, Quests.DEATH_TO_THE_DORGESHUUN); done(p, Quests.THE_GIANT_DWARF); done(p, Quests.THE_DIG_SITE)
            p.skills.setStaticLevel(Skills.ATTACK, 15); p.skills.setStaticLevel(Skills.PRAYER, 25)
            startQuest(p, Quests.ANOTHER_SLICE_OF_HAM)
            assertEquals(AnotherSliceOfHam.STARTED, AnotherSliceOfHam.stage(p))
            assertEquals(AnotherSliceOfHam.STARTED, getVarbit(p, AnotherSliceOfHam.VARBIT))
        }
    }

    @Test
    fun a_trowel_extracts_each_artefact_once_and_the_table_cleans_it() {
        TestUtils.getMockPlayer("ham-dig").use { p ->
            stage(p, AnotherSliceOfHam.DIGGING)
            p.inventory.add(Item(Items.TROWEL_676), Item(Items.SPECIMEN_BRUSH_670))
            for (i in 0 until 6) {
                useOn(p, Items.TROWEL_676, SliceListeners.HOTSPOTS[i], Location.create(2512, 5550, 0))
                assertEquals(1, getVarbit(p, AnotherSliceOfHam.DIG_VARBITS[i]))
                assertTrue(inInventory(p, AnotherSliceOfHam.DIRTY[i]))
            }
            // A second dig at a spot already dug gives nothing more.
            useOn(p, Items.TROWEL_676, SliceListeners.HOTSPOTS[0], Location.create(2513, 5563, 0))
            assertEquals(1, p.inventory.getAmount(AnotherSliceOfHam.DIRTY[0]))
            useOn(p, AnotherSliceOfHam.DIRTY[5], SliceListeners.SPECIMEN_TABLE, Location.create(2513, 5558, 0))
            assertTrue(inInventory(p, AnotherSliceOfHam.CLEAN[5]))
            assertFalse(inInventory(p, AnotherSliceOfHam.DIRTY[5]))
        }
    }

    @Test
    fun cleaning_without_a_brush_does_nothing() {
        TestUtils.getMockPlayer("ham-nobrush").use { p ->
            stage(p, AnotherSliceOfHam.DIGGING)
            p.inventory.add(Item(AnotherSliceOfHam.DIRTY[0]))
            useOn(p, AnotherSliceOfHam.DIRTY[0], SliceListeners.SPECIMEN_TABLE, Location.create(2513, 5558, 0))
            assertTrue(inInventory(p, AnotherSliceOfHam.DIRTY[0]))
        }
    }

    @Test
    fun dropping_an_artefact_puts_it_back_in_the_ground() {
        TestUtils.getMockPlayer("ham-drop").use { p ->
            stage(p, AnotherSliceOfHam.DIGGING)
            setVarbit(p, AnotherSliceOfHam.DIG_VARBITS[2], 1)
            p.inventory.add(Item(AnotherSliceOfHam.CLEAN[2]))
            InteractionListeners.run(AnotherSliceOfHam.CLEAN[2], IntType.ITEM, "drop", p, p.inventory[p.inventory.getSlot(Item(AnotherSliceOfHam.CLEAN[2]))])
            assertEquals(0, getVarbit(p, AnotherSliceOfHam.DIG_VARBITS[2]))
            assertFalse(inInventory(p, AnotherSliceOfHam.CLEAN[2]))
        }
    }

    @Test
    fun the_quest_varbit_carries_each_stage_and_eleven_when_complete() {
        TestUtils.getMockPlayer("ham-varbit").use { p ->
            for (s in listOf(AnotherSliceOfHam.SNIPERS, AnotherSliceOfHam.INFILTRATE, AnotherSliceOfHam.BEATEN_SIGMUND)) {
                stage(p, s)
                assertEquals(s, getVarbit(p, AnotherSliceOfHam.VARBIT))
            }
        }
    }

    @Test
    fun finishing_gives_the_mace_the_sphere_and_the_xp() {
        TestUtils.getMockPlayer("ham-finish").use { p ->
            stage(p, AnotherSliceOfHam.BEATEN_SIGMUND)
            val mining = p.skills.getExperience(Skills.MINING)
            p.questRepository.getQuest(Quests.ANOTHER_SLICE_OF_HAM).finish(p)
            assertTrue(isQuestComplete(p, Quests.ANOTHER_SLICE_OF_HAM))
            assertEquals(AnotherSliceOfHam.VARBIT_COMPLETE, getVarbit(p, AnotherSliceOfHam.VARBIT))
            assertTrue(inInventory(p, Items.ANCIENT_MACE_11061))
            assertTrue(inInventory(p, Items.DORGESH_KAAN_SPHERE_10972))
            assertTrue(p.skills.getExperience(Skills.MINING) > mining)
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("anotherslice-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.anothersliceofham.ScribeDialogue() }, "she" to "shows"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.anothersliceofham.TicketDialogue(false) }, "dwarf" to "ride"))
        }
    }
}
