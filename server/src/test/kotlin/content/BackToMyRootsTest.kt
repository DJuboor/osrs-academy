package content

import TestUtils
import content.data.Quests
import content.quest.backtomyroots.*
import core.api.getAttribute
import core.api.getVarbit
import core.api.setAttribute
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

/** Back to my Roots: its stage values on the quest's varbit, the package, the cutting and its pot, and the vine patch. */
class BackToMyRootsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(BackToMyRoots())
            BackToMyRootsListeners().defineListeners()
        }
    }

    private val Q = BackToMyRoots.Companion

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.BACK_TO_MY_ROOTS), stage)
    /** The option's handler, run as it is when the player has walked to the scenery (the walk itself is the engine's). */
    private fun click(p: Player, id: Int, loc: Location, option: String) {
        InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, Scenery(id, loc))
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun ardougnes_cromperty_speaks_for_the_quest() {
        TestUtils.getMockPlayer("btmr-cromperty").use { p ->
            content.quest.onesmallfavour.FavourListeners().defineListeners() // his Talk-to is routed there
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.BACK_TO_MY_ROOTS), Q.STARTED)
            // he is spawned as NPC 844; the quests knew him only as 2328
            val cromperty = core.game.node.entity.npc.NPC(844, p.location.transform(1, 0, 0))
            assertTrue(InteractionListeners.run(844, IntType.NPC, "talk-to", p, cromperty))
            TestUtils.advanceTicks(3, false)
            assertEquals(CrompertyRootsDialogue::class.java, p.dialogueInterpreter.dialogue?.file?.javaClass)
        }
    }

    @Test
    fun horacio_starts_the_quest_at_its_own_varbit_value() {
        TestUtils.getMockPlayer("roots-start").use { p ->
            for (q in arrayOf(Quests.FAIRYTALE_I_GROWING_PAINS, Quests.THE_HAND_IN_THE_SAND, Quests.ONE_SMALL_FAVOUR, Quests.TRIBAL_TOTEM))
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), 100)
            for ((skill, level) in mapOf(Skills.AGILITY to 55, Skills.FARMING to 53, Skills.SLAYER to 59, Skills.WOODCUTTING to 72)) p.skills.setStaticLevel(skill, level)
            startQuest(p, Quests.BACK_TO_MY_ROOTS)
            assertEquals(Q.STARTED, Q.stage(p))
            assertEquals(Q.STARTED, getVarbit(p, Q.VARBIT))
        }
    }

    @Test
    fun the_smelly_package_opens_only_after_the_employee_and_gives_the_hand() {
        TestUtils.getMockPlayer("roots-package").use { p ->
            stage(p, Q.CROMPERTY_ASKED)
            click(p, BackToMyRootsListeners.PACKAGE, Location.create(2649, 3276, 0), "open")
            assertFalse(p.inventory.contains(Q.HAND, 1))
            stage(p, Q.RPDT_SPOKEN)
            click(p, BackToMyRootsListeners.PACKAGE, Location.create(2649, 3276, 0), "open")
            assertTrue(p.inventory.contains(Q.HAND, 1))
            assertEquals(Q.PACKAGE_OPENED, Q.stage(p))
        }
    }

    @Test
    fun only_the_good_root_takes_and_only_a_new_lid_seals_it() {
        TestUtils.getMockPlayer("roots-cutting").use { p ->
            stage(p, Q.GARTH_SPOKEN)
            val good = Q.goodRoot(p)
            val bad = (good + 1) % 5
            p.inventory.add(Item(Q.ROOT_CUTTINGS[bad]), Item(Q.FILLED_PLANT_POT))
            JadeVineMaze.pot(p, Q.ROOT_CUTTINGS[bad])
            TestUtils.advanceTicks(7, false)
            assertTrue(p.inventory.contains(Q.WILTED_CUTTING, 1))
            assertTrue(p.inventory.contains(Q.FILLED_PLANT_POT, 1))

            p.inventory.add(Item(Q.ROOT_CUTTINGS[good]))
            JadeVineMaze.pot(p, Q.ROOT_CUTTINGS[good])
            TestUtils.advanceTicks(7, false)
            assertTrue(getAttribute(p, Q.ATTR_TAKEN, false))

            p.inventory.add(Item(Q.EMPTY_POT), Item(Q.POT_LID))
            JadeVineMaze.seal(p)
            assertFalse(p.inventory.contains(Q.SEALED_POT_ITEM, 1)) // a lid made before Cromperty asked
            setAttribute(p, Q.ATTR_NEW_LID, true)
            JadeVineMaze.seal(p)
            assertTrue(p.inventory.contains(Q.SEALED_POT_ITEM, 1))
            assertEquals(Q.SEALED_POT, Q.stage(p))
        }
    }

    @Test
    fun climbing_down_by_the_trunk_lands_where_every_root_can_be_reached() {
        TestUtils.getMockPlayer("roots-trunk").use { p ->
            p.skills.setStaticLevel(Skills.AGILITY, 99)
            p.location = Location(2908, 2971, 1)
            val vine = core.game.world.map.RegionManager.getObject(2908, 2971, 1)!!
            JadeVineMaze.climbDown(p, vine)
            TestUtils.advanceTicks(4, false)
            assertEquals(0, p.location.z)
            for (root in JadeVineMaze.ROOT_TILES) {
                val soil = core.game.world.map.RegionManager.getObject(root)!!
                val path = core.game.world.map.path.Pathfinder.find(p.location, soil, true, core.game.world.map.path.Pathfinder.SMART)
                assertTrue(path.isSuccessful && !path.isMoveNear, "from ${p.location} the root at $root is out of reach")
            }
        }
    }

    @Test
    fun the_cut_vine_keeps_its_patch_on_the_varbit_until_the_quest_is_complete() {
        assertEquals(Q.VINE_KILLED, Q.varbitFor(Q.VINE_CUT))
        assertEquals(Q.VARBIT_COMPLETE, Q.varbitFor(Q.COMPLETE))
        assertEquals(Q.VINE_WILD, Q.varbitFor(Q.VINE_WILD))
    }

    @Test
    fun the_vine_patch_is_shut_before_the_quest_and_takes_a_seed_after() {
        TestUtils.getMockPlayer("roots-patch").use { p ->
            p.skills.setStaticLevel(Skills.FARMING, 60)
            p.inventory.add(Item(Q.JADE_VINE_SEED))
            JadeVinePatch.plant(p)
            assertTrue(p.inventory.contains(Q.JADE_VINE_SEED, 1))
            stage(p, Q.COMPLETE)
            p.questRepository.incrementPoints(p.questRepository.getQuest(Quests.BACK_TO_MY_ROOTS).questPoints) // the point finishing pays, which the gate counts
            setAttribute(p, "/save:jadevine:state", JadeVinePatch.CLEAR)
            JadeVinePatch.plant(p)
            assertFalse(p.inventory.contains(Q.JADE_VINE_SEED, 1))
            assertEquals(JadeVinePatch.SEEDED, getVarbit(p, JadeVinePatch.VARBIT))
        }
    }
}
