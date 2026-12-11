package content

import TestUtils
import content.data.Quests
import content.quest.dreammentor.*
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Dream Mentor: its first stage, the Potion of Shared Dreaming, the armament answer, the spell gate and the rewards. */
class DreamMentorTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DreamMentor())
            DreamOneiromancerListeners().defineListeners()
            DreamArmamentListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DREAM_MENTOR), stage)
    private fun use(p: Player, a: Int, b: Int) {
        InteractionListeners.run(Item(a), Item(b), IntType.ITEM, p)
        TestUtils.advanceTicks(2, false)
    }

    @Test
    fun the_quest_starts_at_the_caches_first_value() {
        TestUtils.getMockPlayer("dm-start").use { p ->
            // the Oneiromancer asks for Lunar Diplomacy, Eadgar's Ruse and combat level 85
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.LUNAR_DIPLOMACY), 100)
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.EADGARS_RUSE), 100)
            p.properties.combatLevel = 85
            startQuest(p, Quests.DREAM_MENTOR)
            assertEquals(DreamMentor.STARTED, DreamMentor.stage(p))
            assertEquals(DreamMentor.STARTED, getVarbit(p, DreamMentor.PROG))
        }
    }

    @Test
    fun water_goutweed_and_a_ground_astral_rune_make_the_potion() {
        TestUtils.getMockPlayer("dm-potion").use { p ->
            stage(p, DreamMentor.DREAM)
            p.inventory.add(Item(DreamItems.VIAL_WATER), Item(DreamItems.GOUTWEED), Item(DreamItems.HAMMER), Item(DreamItems.PESTLE), Item(DreamItems.ASTRAL_RUNE))
            use(p, DreamItems.VIAL_WATER, DreamItems.GOUTWEED)
            assertTrue(inInventory(p, DreamItems.VIAL_HERB))
            use(p, DreamItems.HAMMER, DreamItems.ASTRAL_RUNE)
            assertTrue(inInventory(p, DreamItems.ASTRAL_SHARDS))
            use(p, DreamItems.PESTLE, DreamItems.ASTRAL_SHARDS)
            assertTrue(inInventory(p, DreamItems.GROUND_ASTRAL))
            use(p, DreamItems.VIAL_HERB, DreamItems.GROUND_ASTRAL)
            assertTrue(inInventory(p, DreamItems.DREAM_POTION))
        }
    }

    @Test
    fun the_helper_clicks_swap_a_wrong_piece_for_the_one_he_wants() {
        TestUtils.getMockPlayer("dm-armour").use { p ->
            stage(p, DreamMentor.ARMAMENT)
            val wants = DreamArmament.wants(p)
            val wrongHelm = DreamArmament.BANK.first { it.slot == DreamArmament.HELMET && it.code != wants[0] }
            setVarbit(p, DreamArmament.VB_ITEM[0], wrongHelm.code)
            for (slot in 1..4) setVarbit(p, DreamArmament.VB_ITEM[slot], wants[slot])
            val clicks = DreamArmament.puzzleClicks(p)!!
            assertEquals(listOf("Deposit", "Withdraw"), clicks.map { it["option"] })
            DreamArmament.deposit(p, 0)
            DreamArmament.withdraw(p, clicks[1]["slot"] as Int)
            assertEquals(5, DreamArmament.right(p))
            assertTrue(DreamArmament.puzzleClicks(p)!!.isEmpty())
        }
    }

    @Test
    fun its_spells_need_the_quest() {
        TestUtils.getMockPlayer("dm-spells").use { p ->
            assertThrows(IllegalStateException::class.java) { DreamMentor.spellGate(p) }
            stage(p, DreamMentor.COMPLETE)
            DreamMentor.spellGate(p)
        }
    }

    @Test
    fun finishing_gives_the_lamp_and_clears_cyrisus() {
        TestUtils.getMockPlayer("dm-finish").use { p ->
            stage(p, DreamMentor.WON)
            core.api.finishQuest(p, Quests.DREAM_MENTOR)
            assertTrue(isQuestComplete(p, Quests.DREAM_MENTOR))
            assertTrue(inInventory(p, DreamItems.DREAMY_LAMP))
            assertEquals(0, getVarbit(p, DreamMentor.VB_CYRISUS))
            assertNull(DreamArmament.puzzleClicks(p))
            assertFalse(DreamArmament.canContact(p))
        }
    }
}
