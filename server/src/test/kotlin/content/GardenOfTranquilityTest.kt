package content

import TestUtils
import content.data.Quests
import content.skill.farming.FarmingPatch
import content.skill.farming.Plantable
import content.quest.gardenoftranquility.*
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.Bed
import core.api.getVarbit
import core.api.setAttribute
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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Garden of Tranquillity: the start, the gardeners' crops, Bernald's cure, the Queen's beds and the statues. */
class GardenOfTranquilityTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(GardenOfTranquility())
            QuestRepository.register(content.quest.creatureoffenkenstrain.CreatureOfFenkenstrain())
            GardenListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.GARDEN_OF_TRANQUILITY), stage)
    private fun useItem(p: Player, used: Int, with: Int) {
        InteractionListeners.run(Item(used), p.inventory.getItem(Item(with)), IntType.ITEM, p)
        TestUtils.advanceTicks(2, false)
    }
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(8, false)
    }

    @Test
    fun ellamaria_starts_the_quest_at_the_wise_old_man_stage() {
        TestUtils.getMockPlayer("garden-start").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.CREATURE_OF_FENKENSTRAIN), 100)
            p.skills.setStaticLevel(Skills.FARMING, 25)
            startQuest(p, Quests.GARDEN_OF_TRANQUILITY)
            assertEquals(GardenOfTranquility.SEE_WOM, GardenOfTranquility.stage(p))
            assertEquals(GardenOfTranquility.SEE_WOM, getVarbit(p, GardenOfTranquility.VARBIT))
        }
    }

    @Test
    fun marigolds_sown_and_picked_in_elstans_patch_count_for_him() {
        TestUtils.getMockPlayer("garden-elstan").use { p ->
            stage(p, GardenOfTranquility.GATHERING)
            GardenOfTranquility.setVb(p, GardenOfTranquility.VB_ELSTAN, 1)
            GardenOfTranquility.planted(p, FarmingPatch.PORT_PHAS_FLOWER_C, Plantable.MARIGOLD_SEED)
            assertEquals(1, GardenOfTranquility.vb(p, GardenOfTranquility.VB_ELSTAN))
            GardenOfTranquility.planted(p, FarmingPatch.S_FALADOR_FLOWER_C, Plantable.MARIGOLD_SEED)
            assertEquals(2, GardenOfTranquility.vb(p, GardenOfTranquility.VB_ELSTAN))
            val patch = FarmingPatch.S_FALADOR_FLOWER_C.getPatchFor(p)
            patch.plantable = Plantable.MARIGOLD_SEED
            GardenOfTranquility.harvested(p, patch)
            assertEquals(3, GardenOfTranquility.vb(p, GardenOfTranquility.VB_ELSTAN))
        }
    }

    @Test
    fun charming_lyra_ends_at_her_test_and_the_deal_is_offered() {
        // her last line led nowhere: the conversation ended before "That's a deal", and VB_LYRA never became 1
        TestUtils.getMockPlayer("garden-lyra-talk").use { p ->
            stage(p, GardenOfTranquility.GATHERING)
            p.equipment.replace(Item(Items.RING_OF_CHAROSA_6465), core.game.container.impl.EquipmentContainer.SLOT_RING)
            core.game.dialogue.DialogueLabeller.open(p, LyraDialogue(), NPC.create(NPCs.LYRA_2326, Location.create(3600, 3527, 0)))
            for (i in 0 until 60) {
                if (p.dialogueInterpreter.dialogue == null) break
                // two options: the [Charm] one is second; three: "That's a deal" is first
                val button = when (p.interfaceManager.chatbox?.id) { 228 -> 3; 230 -> 2; else -> 0 }
                p.dialogueInterpreter.handle(0, button); TestUtils.advanceTicks(2, false)
            }
            assertEquals(1, GardenOfTranquility.vb(p, GardenOfTranquility.VB_LYRA))
        }
    }

    @Test
    fun charming_kragen_ends_at_his_deal() {
        // as with Lyra: his last line led nowhere, so the cabbages were never agreed on and his seeds never came
        TestUtils.getMockPlayer("garden-kragen-talk").use { p ->
            stage(p, GardenOfTranquility.GATHERING)
            p.equipment.replace(Item(Items.RING_OF_CHAROSA_6465), core.game.container.impl.EquipmentContainer.SLOT_RING)
            core.game.dialogue.DialogueLabeller.open(p, KragenDialogue(), NPC.create(NPCs.KRAGEN_2325, Location.create(2668, 3377, 0)))
            for (i in 0 until 60) {
                if (p.dialogueInterpreter.dialogue == null) break
                // two options: the [Charm] one is second; three: "That's a deal" is first
                val button = when (p.interfaceManager.chatbox?.id) { 228 -> 3; 230 -> 2; else -> 0 }
                p.dialogueInterpreter.handle(0, button); TestUtils.advanceTicks(2, false)
            }
            assertEquals(1, GardenOfTranquility.vb(p, GardenOfTranquility.VB_KRAGEN))
        }
    }

    @Test
    fun onions_sown_for_lyra_are_refused_protection_and_count_once_picked() {
        TestUtils.getMockPlayer("garden-lyra").use { p ->
            stage(p, GardenOfTranquility.GATHERING)
            GardenOfTranquility.setVb(p, GardenOfTranquility.VB_LYRA, 1)
            GardenOfTranquility.planted(p, FarmingPatch.PORT_PHAS_ALLOTMENT_SE, Plantable.ONION_SEED)
            val patch = FarmingPatch.PORT_PHAS_ALLOTMENT_SE.getPatchFor(p)
            patch.plantable = Plantable.ONION_SEED
            assertTrue(GardenOfTranquility.refusesProtection(p, patch)!!.contains("onions"))
            GardenOfTranquility.harvested(p, patch)
            assertEquals(2, GardenOfTranquility.vb(p, GardenOfTranquility.VB_LYRA))
        }
    }

    @Test
    fun rune_dust_makes_the_strong_cure_that_heals_bernalds_vines() {
        TestUtils.getMockPlayer("garden-bernald").use { p ->
            stage(p, GardenOfTranquility.GATHERING)
            GardenOfTranquility.setVb(p, GardenOfTranquility.VB_BERNALD, 1)
            p.inventory.add(Item(Items.PLANT_CURE_6036, 2), Item(Items.HAMMER_2347), Item(Items.RUNE_ESSENCE_1436), Item(Items.PESTLE_AND_MORTAR_233))
            p.location = Location(2913, 3534, 0) // beside the vines: use-with walks to them first
            useOn(p, Items.PLANT_CURE_6036, GardenListeners.BURTHORPE_VINES, Location(2914, 3534, 0))
            assertEquals(2, GardenOfTranquility.vb(p, GardenOfTranquility.VB_BERNALD))
            GardenOfTranquility.setVb(p, GardenOfTranquility.VB_BERNALD, 3) // Alain has told the secret
            useItem(p, Items.HAMMER_2347, Items.RUNE_ESSENCE_1436)
            useItem(p, Items.PESTLE_AND_MORTAR_233, Items.RUNE_SHARDS_6466)
            useItem(p, Items.RUNE_DUST_6467, Items.PLANT_CURE_6036)
            assertEquals(1, p.inventory.getAmount(Items.PLANT_CURE_6468))
            useOn(p, Items.PLANT_CURE_6468, GardenListeners.BURTHORPE_VINES, Location(2914, 3534, 0))
            assertEquals(4, GardenOfTranquility.vb(p, GardenOfTranquility.VB_BERNALD))
        }
    }

    @Test
    fun a_raked_bed_takes_its_seeds_and_grows_within_fifteen_minutes() {
        TestUtils.getMockPlayer("garden-bed").use { p ->
            stage(p, GardenOfTranquility.GATHERING)
            p.inventory.add(Item(Items.SEED_DIBBER_5343), Item(Items.SNOWDROP_SEED_6460, 4))
            GardenOfTranquility.setVb(p, Bed.SNOWDROP.varbit, GardenOfTranquility.RAKED)
            p.location = Location(3231, 3480, 0) // beside the bed: use-with walks to it first
            useOn(p, Items.SNOWDROP_SEED_6460, Bed.SNOWDROP.wrapper, Location(3232, 3480, 0))
            assertEquals(GardenOfTranquility.PLANTED, getVarbit(p, Bed.SNOWDROP.varbit))
            assertEquals(0, p.inventory.getAmount(Items.SNOWDROP_SEED_6460))
            setAttribute(p, "/save:garden:planted:${Bed.SNOWDROP.varbit}", platform.clock.GameClock.millis() - 15 * 60_000L)
            GardenOfTranquility.grow(p)
            assertTrue(GardenOfTranquility.bedGrown(p, Bed.SNOWDROP))
        }
    }

    @Test
    fun the_king_goes_on_his_own_plinth_and_the_trolley_comes_back() {
        TestUtils.getMockPlayer("garden-statue").use { p ->
            stage(p, GardenOfTranquility.GATHERING)
            GardenOfTranquility.setVb(p, GardenOfTranquility.VB_KING, 1)
            GardenOfTranquility.setVb(p, GardenOfTranquility.VB_TROLLEY, 2)
            val trolley = NPC(NPCs.TROLLEY_2585, Location(3232, 3486, 0))
            setAttribute(p, "garden:trolley", trolley)
            GardenListeners.place(p, trolley)
            assertEquals(2, GardenOfTranquility.vb(p, GardenOfTranquility.VB_KING))
            assertEquals(0, GardenOfTranquility.vb(p, GardenOfTranquility.VB_TROLLEY))
            assertEquals(1, p.inventory.getAmount(Items.TROLLEY_6478))
        }
    }

    @Test
    fun a_lost_ring_of_charos_comes_back_activated_after_the_garden() {
        // the Falador Medium diary's free trip to Musa Point needs the (a) ring, which only the quest activated
        content.quest.creatureoffenkenstrain.CreatureOfFenkenstrainListeners().defineListeners()
        TestUtils.getMockPlayer("charos-lost").use { p ->
            p.questRepository.getQuest(Quests.CREATURE_OF_FENKENSTRAIN)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            stage(p, 100)
            val fenk = core.game.node.entity.npc.NPC(org.rs09.consts.NPCs.DR_FENKENSTRAIN_1670, p.location)
            val pick = core.game.interaction.InteractionListeners.get(fenk.id, core.game.interaction.IntType.NPC.ordinal, "pickpocket")!!
            pick(p, fenk)
            assertTrue(p.inventory.contains(Items.RING_OF_CHAROSA_6465, 1), "the activated ring")
            assertFalse(p.inventory.contains(Items.RING_OF_CHAROS_4202, 1))
            pick(p, fenk)
            assertEquals(1, p.inventory.getAmount(Items.RING_OF_CHAROSA_6465), "never a second")
        }
    }
}
