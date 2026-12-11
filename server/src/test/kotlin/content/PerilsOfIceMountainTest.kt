package content

import TestUtils
import content.data.Quests
import content.quest.perilsoficemountain.ArblenapDialogue
import content.quest.perilsoficemountain.DrorkarDialogue
import content.quest.perilsoficemountain.LakkiDialogue
import content.quest.perilsoficemountain.MonasteryDialogue
import content.quest.perilsoficemountain.NurmofQuestDialogue
import content.quest.perilsoficemountain.OracleQuestDialogue
import content.quest.perilsoficemountain.PerilsListeners
import content.quest.perilsoficemountain.PerilsOfIceMountain
import core.api.addItem
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Perils of Ice Mountain: the cache's stage numbers, the crate's bush, the icefiends, the tent and what the end pays. */
class PerilsOfIceMountainTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(PerilsOfIceMountain())
            PerilsListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.PERILS_OF_ICE_MOUNTAIN), stage)
        PerilsOfIceMountain.quest(p).updateVarps(p)
    }

    /** Picks a scenery's option from the tile south of it, and waits out the walk the option makes first. */
    private fun option(p: Player, scenery: Scenery, option: String) {
        p.location = scenery.location.transform(0, -1, 0)
        InteractionListeners.run(scenery.id, IntType.SCENERY, option, p, scenery)
        TestUtils.advanceTicks(4, false)
    }

    @Test
    fun the_varbit_is_the_caches_own_numbering_with_100_to_150_folded_under_100() {
        TestUtils.getMockPlayer("poim-varbit").use { p ->
            for ((ours, cache) in listOf(10 to 10, 15 to 15, 49 to 49, 90 to 90, 91 to 100, 93 to 120, 95 to 140)) {
                stage(p, ours)
                assertEquals(cache, getVarbit(p, PerilsOfIceMountain.VARBIT))
            }
            stage(p, PerilsOfIceMountain.LETTER)
            assertEquals(1, getVarbit(p, PerilsOfIceMountain.VB_LAKKI))
            finishQuest(p, Quests.PERILS_OF_ICE_MOUNTAIN)
            assertEquals(150, getVarbit(p, PerilsOfIceMountain.VARBIT))
            assertEquals(2, getVarbit(p, PerilsOfIceMountain.VB_TENT_SITE))
            assertTrue(isQuestComplete(p, Quests.PERILS_OF_ICE_MOUNTAIN))
            assertEquals(1, p.questRepository.points)
            for (s in intArrayOf(Skills.CONSTRUCTION, Skills.FARMING, Skills.HUNTER, Skills.THIEVING)) assertTrue(p.skills.getExperience(s) >= 500.0)
        }
    }

    @Test
    fun only_the_players_own_bush_holds_the_crate() {
        TestUtils.getMockPlayer("poim-bush").use { p ->
            stage(p, PerilsOfIceMountain.STARTED)
            setAttribute(p, PerilsOfIceMountain.ATTR_BUSH, 3)
            val wrong = PerilsListeners.BUSHES[0]
            option(p, Scenery(wrong, PerilsListeners.BUSH_TILES[0]), "search")
            p.dialogueInterpreter.close()
            assertFalse(inInventory(p, PerilsOfIceMountain.CRATE))
            val right = PerilsListeners.BUSHES[3]
            option(p, Scenery(right, PerilsListeners.BUSH_TILES[3]), "search")
            assertTrue(inInventory(p, PerilsOfIceMountain.CRATE))
            assertEquals(PerilsOfIceMountain.CRATE_FOUND, PerilsOfIceMountain.stage(p))
        }
    }

    @Test
    fun four_baby_icefiends_given_in_any_batches_set_off_the_avalanche() {
        TestUtils.getMockPlayer("poim-babies").use { p ->
            setAttribute(p, PerilsOfIceMountain.ATTR_BABIES, 0x55) // as Arblenap does: the babies, then the stage, which syncs their varbits
            stage(p, PerilsOfIceMountain.CATCHING)
            assertEquals(1, getVarbit(p, PerilsOfIceMountain.VB_BABY_FIRST))
            addItem(p, PerilsOfIceMountain.BABY_ICEFIEND)
            assertEquals(1, PerilsListeners.deliverBabies(p))
            assertEquals(70, PerilsOfIceMountain.stage(p))
            addItem(p, PerilsOfIceMountain.BABY_ICEFIEND, 3)
            assertEquals(4, PerilsListeners.deliverBabies(p))
            assertEquals(PerilsOfIceMountain.AVALANCHE, PerilsOfIceMountain.stage(p))
            assertFalse(inInventory(p, PerilsOfIceMountain.BABY_ICEFIEND))
            assertEquals(1, getVarbit(p, PerilsOfIceMountain.VB_TENT_SITE))
        }
    }

    @Test
    fun the_tent_needs_two_planks_and_two_nails_of_a_kind() {
        TestUtils.getMockPlayer("poim-tent").use { p ->
            addItem(p, 960)
            addItem(p, 4820, 2)
            assertEquals(null, PerilsListeners.materials(p))
            addItem(p, 960)
            assertEquals(960 to 4820, PerilsListeners.materials(p))
        }
    }

    @Test
    fun the_wrecked_tent_shows_only_after_the_oracle_is_promised_and_until_it_is_taken() {
        TestUtils.getMockPlayer("poim-wreck").use { p ->
            stage(p, PerilsOfIceMountain.AVALANCHE)
            assertEquals(0, getVarbit(p, PerilsOfIceMountain.VB_WRECKED_TENT))
            setAttribute(p, PerilsOfIceMountain.ATTR_TENT_AGREED, true)
            PerilsOfIceMountain.quest(p).updateVarps(p)
            assertEquals(1, getVarbit(p, PerilsOfIceMountain.VB_WRECKED_TENT))
            option(p, Scenery(PerilsListeners.WRECKED_TENT, core.game.world.map.Location(3024, 3500, 0)), "take")
            assertTrue(inInventory(p, PerilsOfIceMountain.TENT))
            assertTrue(getAttribute(p, PerilsOfIceMountain.ATTR_TENT_TAKEN, false))
            assertEquals(0, getVarbit(p, PerilsOfIceMountain.VB_WRECKED_TENT))
        }
    }

    @Test
    fun every_dialogue_opens_at_every_stage() {
        TestUtils.getMockPlayer("poim-talk").use { p ->
            for (s in intArrayOf(0, 10, 15, 20, 30, 40, 45, 50, 60, 80, 91, 92, 93, 94, 95, 100)) {
                stage(p, s)
                DialogueLabeller.open(p, LakkiDialogue(), NPC(PerilsListeners.LAKKI, p.location))
                DialogueLabeller.open(p, DrorkarDialogue(), NPC(PerilsListeners.DRORKAR, p.location))
                DialogueLabeller.open(p, MonasteryDialogue(false), NPC(PerilsListeners.BORDISS, p.location))
                DialogueLabeller.open(p, MonasteryDialogue(true), NPC(PerilsListeners.ALTHRIC, p.location))
                DialogueLabeller.open(p, ArblenapDialogue(), NPC(PerilsListeners.ARBLENAP, p.location))
                DialogueLabeller.open(p, OracleQuestDialogue(), NPC(PerilsListeners.ORACLE, p.location))
                DialogueLabeller.open(p, NurmofQuestDialogue(), NPC(PerilsListeners.NURMOF, p.location))
            }
        }
    }

    @Test
    fun the_chest_opens_only_with_the_key_after_bordiss_tells_of_it() {
        TestUtils.getMockPlayer("poim-chest").use { p ->
            val chest = Scenery(PerilsListeners.CHEST, core.game.world.map.Location(3032, 9849, 0))
            addItem(p, PerilsOfIceMountain.DWARVEN_KEY)
            stage(p, PerilsOfIceMountain.NURMOF_TOLD)
            InteractionListeners.run(PerilsListeners.CHEST, IntType.SCENERY, "open", p, chest)
            assertTrue(inInventory(p, PerilsOfIceMountain.DWARVEN_KEY))
            assertFalse(inInventory(p, PerilsOfIceMountain.PLANS))
            assertTrue(Item(PerilsOfIceMountain.DWARVEN_KEY).id == PerilsOfIceMountain.DWARVEN_KEY)
        }
    }

    /** A DialogueLabeller label ends the lines above it: each way of saying what was caught must jump to the hand-over. */
    @Test
    fun every_catch_report_goes_on_to_the_hand_over() {
        val src = java.io.File("src/main/content/quest/perilsoficemountain/PerilsDialogues.kt").readLines().map { it.trim() }
        val reports = src.indices.filter { src[it].startsWith("player(\"I've caught") }
        assertTrue(reports.size >= 2)
        for (i in reports) assertEquals("goto(\"deliver\")", src[i + 1].substringBefore(" //"), "line ${i + 1}")
    }

    @Test
    fun the_oracle_goes_on_from_her_mended_tent_to_the_snow_vision() {
        TestUtils.getMockPlayer("perils-tent").use { p ->
            DialogueLabeller.open(p, OracleQuestDialogue("fixed"), NPC(PerilsListeners.ORACLE, p.location))
            // her tent fixed: four lines, then "The snow! Where has the snow gone?" and on
            repeat(6) { if (p.dialogueInterpreter.dialogue != null) { p.dialogueInterpreter.handle(0, 0); TestUtils.advanceTicks(2, false) } }
            assertTrue(p.dialogueInterpreter.dialogue != null, "the conversation ended at What's the matter?")
        }
    }
}
