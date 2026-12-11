package content

import TestUtils
import content.data.Quests
import content.quest.makinghistory.*
import core.api.getVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Making History: the start, the key's chest, the branch varbits, the letters, the rewards and the key's treasures. */
class MakingHistoryTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MakingHistory())
            QuestRepository.register(content.quest.priestinperil.PriestInPeril())
            QuestRepository.register(content.quest.therestlessghost.RestlessGhost())
            MakingHistoryListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.MAKING_HISTORY), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun jorral_starts_the_quest_at_its_first_progress_value() {
        TestUtils.getMockPlayer("mh-start").use { p ->
            done(p, Quests.PRIEST_IN_PERIL)
            done(p, Quests.THE_RESTLESS_GHOST)
            startQuest(p, Quests.MAKING_HISTORY)
            assertEquals(MakingHistory.STARTED, MakingHistory.stage(p))
            assertEquals(MakingHistory.STARTED, getVarbit(p, MakingHistory.VARBIT_MAIN))
        }
    }

    @Test
    fun the_key_finds_the_chest_north_of_castle_wars_and_the_chest_holds_the_journal() {
        TestUtils.getMockPlayer("mh-key").use { p ->
            stage(p, MakingHistory.STARTED)
            MakingHistory.setTrader(p, MakingHistory.TRADER_KEY)
            p.inventory.add(Item(MakingHistory.KEY))
            p.location = Location(2500, 3140, 0)
            assertFalse(EnchantedKey.dig(p))
            p.location = EnchantedKey.QUEST_SPOT
            assertTrue(EnchantedKey.dig(p))
            assertEquals(MakingHistory.TRADER_CHEST, MakingHistory.trader(p))
            assertEquals(MakingHistory.TRADER_CHEST, getVarbit(p, MakingHistory.VARBIT_TRADER))
            InteractionListeners.run(p.inventory.getItem(Item(MakingHistory.KEY)), p.inventory.getItem(Item(MakingHistory.CHEST)), IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(MakingHistory.JOURNAL))
            assertEquals(0, p.inventory.getAmount(MakingHistory.CHEST))
            assertEquals(MakingHistory.TRADER_JOURNAL, MakingHistory.trader(p))
        }
    }

    @Test
    fun melina_passing_on_hides_her_wrapper_and_all_three_reports_are_needed() {
        TestUtils.getMockPlayer("mh-branches").use { p ->
            stage(p, MakingHistory.STARTED)
            MakingHistory.setGhost(p, MakingHistory.GHOST_FORGIVEN)
            assertEquals(1, getVarbit(p, MakingHistory.VARBIT_MELINA_GONE))
            MakingHistory.setTrader(p, MakingHistory.TRADER_DONE)
            MakingHistory.setWarrior(p, MakingHistory.WARRIOR_DONE)
            assertFalse(MakingHistory.allReported(p))
            MakingHistory.setGhost(p, MakingHistory.GHOST_DONE)
            assertTrue(MakingHistory.allReported(p))
        }
    }

    @Test
    fun king_lathas_answers_only_while_a_letter_is_out() {
        TestUtils.getMockPlayer("mh-king").use { p ->
            val king = core.game.node.entity.npc.NPC(org.rs09.consts.NPCs.KING_LATHAS_364, Location(2577, 3298, 1))
            stage(p, MakingHistory.STARTED)
            assertFalse(MakingHistoryListeners.answer(p, king))
            stage(p, MakingHistory.LETTER_TO_KING)
            assertTrue(MakingHistoryListeners.answer(p, king))
        }
    }

    @Test
    fun completing_rewards_xp_coins_and_opens_the_museum_then_the_key_leads_to_treasure() {
        TestUtils.getMockPlayer("mh-finish").use { p ->
            stage(p, MakingHistory.LETTER_TO_JORRAL)
            core.api.finishQuest(p, Quests.MAKING_HISTORY)
            assertEquals(1000.0, p.skills.getExperience(Skills.CRAFTING), 0.1)
            assertEquals(1000.0, p.skills.getExperience(Skills.PRAYER), 0.1)
            assertEquals(750, p.inventory.getAmount(Items.COINS_995))
            assertEquals(1, getVarbit(p, MakingHistory.VARBIT_MUSEUM))
            assertEquals(MakingHistory.MAIN_COMPLETE, getVarbit(p, MakingHistory.VARBIT_MAIN))

            p.inventory.add(Item(MakingHistory.KEY))
            val first = EnchantedKey.currentSite(p)
            assertNotNull(first)
            assertEquals(EnchantedKey.SITES[0], first) // the first treasure is always south of Rellekka
            p.location = first!!.location.transform(4, -4, 0)
            assertTrue(EnchantedKey.dig(p))
            assertEquals(1, EnchantedKey.found(p))
            assertEquals(15, p.inventory.getAmount(Items.LAW_RUNE_563))
        }
    }
}
