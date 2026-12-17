package content

import TestUtils
import content.data.Quests
import content.quest.pathofglouphrie.*
import core.api.getScenery
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Path of Glouphrie: its varbit stages, the singing bowl's chime, Yewnock's machine and exchanger, and the gates. */
class PathOfGlouphrieTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(PathOfGlouphrie())
            PathOfGlouphrieListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) =
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_PATH_OF_GLOUPHRIE), stage)

    @Test
    fun the_quest_starts_at_its_first_varbit_value() {
        TestUtils.getMockPlayer("pog-start").use { p ->
            // its requirements: three quests, and Agility 45, Ranged 47, Slayer 56, Thieving 56, Strength 60
            for (q in listOf(Quests.THE_EYES_OF_GLOUPHRIE, Quests.TREE_GNOME_VILLAGE, Quests.WATERFALL_QUEST))
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), 100)
            for ((skill, level) in listOf(Skills.AGILITY to 45, Skills.RANGE to 47, Skills.SLAYER to 56, Skills.THIEVING to 56, Skills.STRENGTH to 60))
                p.skills.setStaticLevel(skill, level)
            assertTrue(startQuest(p, Quests.THE_PATH_OF_GLOUPHRIE))
            assertEquals(PathOfGlouphrie.STARTED, PathOfGlouphrie.stage(p))
            assertEquals(PathOfGlouphrie.STARTED, getVarbit(p, PathOfGlouphrie.VARBIT))
        }
    }

    @Test
    fun the_helpers_pushes_open_the_storeroom_and_leave_the_singing_bowl_free() {
        TestUtils.getMockPlayer("pog-stones").use { p ->
            PathOfGlouphrieListeners.enterStoreroom(p)
            TestUtils.advanceTicks(3, false)
            fun tile(v: Any?) = (v as List<*>).map { it as Int }.let { (x, y, z) -> Location(x, y, z) }
            val stones = core.api.getAttribute<List<NPC>>(p, PathOfGlouphrieListeners.ATTR_MONOLITHS, emptyList())
            val clicks = PathOfGlouphrieListeners.monolithClicks(p)!!
            core.game.world.map.RegionManager.forId(stones.first().location.regionId).flagActive() // its stones move only while somebody is there
            for (c in clicks.filter { it["action"] == "push" }) {
                p.location = tile(c["from"])
                assertTrue(PathOfGlouphrieListeners.push(p, stones.single { it.location == tile(c["tile"]) }), "$c")
                TestUtils.advanceTicks(3, false)
                assertTrue(stones.any { it.location == tile(c["tile"]).transform(-1, 0, 0) }, "$c moved")
            }
            fun reached(id: Int, at: Location) = !Pathfinder.find(p.location, getScenery(at)!!.also { assertEquals(id, it.id) }).isMoveNear
            for (c in clicks.filter { it["action"] == "open" }) assertTrue(reached(c["object"] as Int, tile(c["tile"])), "$c")
            val bowl = tile(clicks.first()["tile"]).transform(6, 3, 0)
            assertTrue(reached(PathOfGlouphrieListeners.BOWL, bowl), "the singing bowl")
            PathOfGlouphrieListeners.leaveStoreroom(p, false)
        }
    }

    @Test
    fun the_singing_bowl_grows_the_small_seed_into_a_chime() {
        TestUtils.getMockPlayer("pog-bowl").use { p ->
            stage(p, PathOfGlouphrie.IN_STOREROOM)
            p.inventory.add(Item(PathOfGlouphrie.SEED))
            p.location = Location(2025, 5537, 0) // the tile the bowl is used from: the option walks there before it runs
            InteractionListeners.run(PathOfGlouphrieListeners.BOWL, IntType.SCENERY, "sing-glass", p, Scenery(PathOfGlouphrieListeners.BOWL, Location(2025, 5536, 0)))
            TestUtils.advanceTicks(4, false)
            assertEquals(0, p.inventory.getAmount(PathOfGlouphrie.SEED))
            assertEquals(1, p.inventory.getAmount(PathOfGlouphrie.CHIME))
        }
    }

    @Test
    fun the_machine_spits_out_a_wrong_disc_and_the_chests_discs_start_it() {
        TestUtils.getMockPlayer("pog-machine").use { p ->
            stage(p, PathOfGlouphrie.STRONGROOM)
            val wrong = YewnockMachine.DISCS.first { YewnockMachine.value(it) != YewnockMachine.targets(p).first }
            p.inventory.add(Item(wrong))
            YewnockMachine.insert(p, wrong)
            assertEquals(1, p.inventory.getAmount(wrong))
            p.inventory.clear()
            // the nine discs of the three chests, played as quest_helper says: on the machine, or through the exchanger
            PathOfGlouphrieListeners.DISC_CHESTS.values.flatMap { it.toList() }.forEach { p.inventory.add(Item(it)) }
            var turns = 0
            while (PathOfGlouphrie.stage(p) < PathOfGlouphrie.MACHINE_ON && turns++ < 400) for (c in YewnockMachine.clicks(p) ?: break) when {
                c["use"] != null && c["object"] == PathOfGlouphrieListeners.MACHINE_LOC -> YewnockMachine.insert(p, c["use"] as Int)
                c["use"] != null -> YewnockMachine.tray(p, c["use"] as Int)
                c["say"] == "Take the discs back." -> YewnockMachine.takeBack(p)
                else -> YewnockMachine.exchange(p)
            }
            assertEquals(PathOfGlouphrie.MACHINE_ON, PathOfGlouphrie.stage(p), "after $turns turns, wanting ${YewnockMachine.targets(p)}")
        }
    }

    @Test
    fun the_exchanger_keeps_the_total_worth() {
        TestUtils.getMockPlayer("pog-exchanger").use { p ->
            p.inventory.add(Item(Items.RED_CIRCLE_9597), Item(9603))
            YewnockMachine.tray(p, Items.RED_CIRCLE_9597)
            YewnockMachine.tray(p, 9603)
            YewnockMachine.exchange(p)
            YewnockMachine.takeBack(p)
            val held = YewnockMachine.DISCS.flatMap { id -> List(p.inventory.getAmount(id)) { id } }
            assertEquals(9, held.sumOf { YewnockMachine.value(it) })
        }
    }

    @Test
    fun the_roots_and_the_tree_wait_for_the_cleansing() {
        TestUtils.getMockPlayer("pog-roots").use { p ->
            stage(p, PathOfGlouphrie.FIND_OUTLET)
            assertFalse(PathOfGlouphrie.treeHealed(p))
            stage(p, PathOfGlouphrie.TREE_HEALED)
            assertTrue(PathOfGlouphrie.treeHealed(p))
            PathOfGlouphrie.refresh(p)
            assertEquals(3, getVarbit(p, PathOfGlouphrie.VB_TREE))
        }
    }

    @Test
    fun finishing_gives_one_quest_point() {
        TestUtils.getMockPlayer("pog-finish").use { p ->
            stage(p, PathOfGlouphrie.RESCUED)
            val before = p.questRepository.points
            core.api.finishQuest(p, Quests.THE_PATH_OF_GLOUPHRIE)
            assertTrue(isQuestComplete(p, Quests.THE_PATH_OF_GLOUPHRIE))
            assertEquals(before + 1, p.questRepository.points)
        }
    }
}
