package content

import TestUtils
import content.data.Quests
import content.quest.fairytale.FairytaleI
import content.quest.fairytale.FairytaleII
import content.quest.fairytale.FairytaleListeners
import content.interfaces.FairyRingInterface
import core.api.finishQuest
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.startQuest
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Fairytale I and II: the stage changes their objects and items make, the fairy ring gate for new and old accounts, the rewards. */
class FairytaleTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.FAIRYTALE_I_GROWING_PAINS] == null) QuestRepository.register(FairytaleI())
            if (QuestRepository.getQuests()[Quests.FAIRYTALE_II_CURE_A_QUEEN] == null) QuestRepository.register(FairytaleII())
        }
    }

    private fun one(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.FAIRYTALE_I_GROWING_PAINS), stage)
    private fun two(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.FAIRYTALE_II_CURE_A_QUEEN), stage)

    @Test
    fun fairytale_one_starts_at_ten_and_moves_the_queen_at_twenty() {
        TestUtils.getMockPlayer("fairy-start").use { p ->
            // Martin asks for Lost City and Nature Spirit
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.LOST_CITY), 100)
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.NATURE_SPIRIT), 100)
            startQuest(p, Quests.FAIRYTALE_I_GROWING_PAINS)
            assertEquals(FairytaleI.STARTED, getVarbit(p, FairytaleI.VARBIT))
            assertEquals(0, getVarbit(p, FairytaleI.VB_QUEEN))
            FairytaleI.setStage(p, FairytaleI.SEE_FAIRIES)
            assertEquals(1, getVarbit(p, FairytaleI.VB_QUEEN))
            assertEquals(1, getVarbit(p, FairytaleI.VB_GODFATHER))
        }
    }

    @Test
    fun mortifers_three_items_and_secateurs_become_magic_secateurs() {
        TestUtils.getMockPlayer("fairy-enchant").use { p ->
            one(p, FairytaleI.ENCHANT)
            FairytaleI.rollItems(p)
            val items = FairytaleI.items(p)
            assertEquals(3, items.toSet().size)
            FairytaleI.rollItems(p)
            assertEquals(items, FairytaleI.items(p))
            // the quest helper's enchant step names the account's own three (puzzle fairytale1-items)
            assertEquals(items, FairytaleI.servedItems(p).map { it["id"] })
            p.inventory.add(Item(Items.SECATEURS_5329))
            assertFalse(FairytaleListeners.enchant(p))
            for (item in items) p.inventory.add(Item(item))
            assertTrue(FairytaleListeners.enchant(p))
            assertEquals(1, p.inventory.getAmount(Items.MAGIC_SECATEURS_7409))
            assertEquals(0, p.inventory.getAmount(Items.SECATEURS_5329))
            assertEquals(FairytaleI.KILL_TANGLEFOOT, FairytaleI.stage(p))
        }
    }

    @Test
    fun the_grave_gives_one_skull_while_mortifer_wants_it() {
        TestUtils.getMockPlayer("fairy-skull").use { p ->
            one(p, FairytaleI.SEE_ZANDAR)
            FairytaleListeners.dig(p)
            assertEquals(0, p.inventory.getAmount(Items.DRAYNOR_SKULL_7408))
            one(p, FairytaleI.SEE_MORTIFER)
            FairytaleListeners.dig(p)
            FairytaleListeners.dig(p)
            assertEquals(1, p.inventory.getAmount(Items.DRAYNOR_SKULL_7408))
        }
    }

    @Test
    fun the_gap_opens_with_the_secateurs_and_gives_back_lost_queens_secateurs() {
        TestUtils.getMockPlayer("fairy-gap").use { p ->
            one(p, FairytaleI.ENCHANT)
            p.location = FairytaleListeners.ZANARIS_SIDE
            FairytaleListeners.squeeze(p)
            assertEquals(FairytaleListeners.ZANARIS_SIDE, p.location)
            one(p, FairytaleI.GOT_SECATEURS)
            FairytaleListeners.squeeze(p)
            TestUtils.advanceTicks(2, false)
            assertEquals(FairytaleListeners.GROVE_SIDE, p.location)
            assertEquals(1, p.inventory.getAmount(Items.QUEENS_SECATEURS_7410))
        }
    }

    @Test
    fun fairytale_one_pays_two_points_and_its_xp() {
        TestUtils.getMockPlayer("fairy-done").use { p ->
            one(p, FairytaleI.GOT_SECATEURS)
            val points = p.questRepository.points
            val farming = p.skills.getExperience(Skills.FARMING)
            finishQuest(p, Quests.FAIRYTALE_I_GROWING_PAINS)
            assertTrue(isQuestComplete(p, Quests.FAIRYTALE_I_GROWING_PAINS))
            assertEquals(points + 2, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.FARMING) >= farming + 3500.0)
            assertEquals(FairytaleI.VARBIT_COMPLETE, getVarbit(p, FairytaleI.VARBIT))
        }
    }

    @Test
    fun the_rings_come_from_the_godfathers_permission() {
        TestUtils.getMockPlayer("fairy-new").use { p ->
            one(p, FairytaleI.COMPLETE)
            assertFalse(FairytaleII.ringsUnlocked(p))
            assertFalse(FairytaleII.houseRingUnlocked(p))
            two(p, FairytaleII.STARTED)
            assertFalse(FairytaleII.ringsUnlocked(p))
            assertFalse(FairytaleII.canMakeEssence(p))
            two(p, FairytaleII.PERMISSION)
            assertTrue(FairytaleII.ringsUnlocked(p))
            assertTrue(FairytaleII.houseRingUnlocked(p))
            two(p, FairytaleII.MAKE_POTION)
            assertTrue(FairytaleII.canMakeEssence(p))
        }
    }

    @Test
    fun the_four_codes_with_the_certificate_lead_to_the_hideout() {
        TestUtils.getMockPlayer("fairy-dial").use { p ->
            two(p, FairytaleII.PERMISSION)
            for (code in listOf("AIR", "DLR", "DJQ")) assertNull(FairytaleII.dial(p, code))
            assertNull(FairytaleII.dial(p, "AJS"), "without the certificate AJS is the penguins")
            p.inventory.add(Item(Items.NUFFS_CERTIFICATE_9025))
            for (code in listOf("AIR", "DLR", "AIR", "DLR", "DJQ")) assertNull(FairytaleII.dial(p, code))
            assertEquals(FairytaleII.HIDEOUT_RING, FairytaleII.dial(p, "AJS"))
            assertEquals(FairytaleII.FOUND_HIDEOUT, FairytaleII.stage(p))
            assertNull(FairytaleII.dial(p, "AJS"))
        }
    }

    @Test
    fun the_ring_clicks_dial_the_four_codes_in_turn() {
        TestUtils.getMockPlayer("fairy-clicks").use { p ->
            two(p, FairytaleII.PERMISSION)
            p.inventory.add(Item(Items.NUFFS_CERTIFICATE_9025))
            val rings = content.interfaces.FairyRingInterface()
            var hideout: Location? = null
            var presses = 0
            while (hideout == null && presses++ < 60) {
                when (val button = FairytaleII.ringClick(p)) {
                    21 -> {
                        val code = "${FairyRingInterface.RING_1[getVarbit(p, FairyRingInterface.VB_RING_1)]}${FairyRingInterface.RING_2[getVarbit(p, FairyRingInterface.VB_RING_2)]}${FairyRingInterface.RING_3[getVarbit(p, FairyRingInterface.VB_RING_3)]}"
                        hideout = FairytaleII.dial(p, code.uppercase())
                    }
                    else -> rings.increment(p, (button - 21) / 2)
                }
            }
            assertEquals(FairytaleII.HIDEOUT_RING, hideout)
            assertEquals(FairytaleII.FOUND_HIDEOUT, FairytaleII.stage(p))
        }
    }

    @Test
    fun the_certificate_is_read_against_the_sign() {
        TestUtils.getMockPlayer("fairy-cert").use { p ->
            // Martin asks for Fairytale I, 40 Thieving, 49 Farming and 57 Herblore
            one(p, 100)
            p.skills.setStaticLevel(Skills.THIEVING, 40); p.skills.setStaticLevel(Skills.FARMING, 49); p.skills.setStaticLevel(Skills.HERBLORE, 57)
            startQuest(p, Quests.FAIRYTALE_II_CURE_A_QUEEN)
            assertEquals(FairytaleII.STARTED, FairytaleII.stage(p))
            assertEquals(1, getVarbit(p, FairytaleII.VB_NUFF_GONE))
            FairytaleListeners.takeCertificate(p)
            assertEquals(1, p.inventory.getAmount(Items.NUFFS_CERTIFICATE_9025))
            FairytaleListeners.studyCertificate(p)
            assertEquals(FairytaleII.STARTED, FairytaleII.stage(p))
            FairytaleListeners.readSign(p)
            FairytaleListeners.studyCertificate(p)
            assertEquals(FairytaleII.DECODED, FairytaleII.stage(p))
        }
    }

    @Test
    fun one_dose_of_magic_essence_wakes_the_queen() {
        TestUtils.getMockPlayer("fairy-cure").use { p ->
            two(p, FairytaleII.MAKE_POTION)
            p.inventory.add(Item(Items.GORAK_CLAWS_9016), Item(Items.MAGIC_ESSENCE3_9022))
            FairytaleListeners.grindClaws(p)
            assertEquals(1, p.inventory.getAmount(Items.GORAK_CLAW_POWDER_9018))
            FairytaleListeners.cureQueen(p, Items.MAGIC_ESSENCE3_9022)
            assertEquals(FairytaleII.QUEEN_AWAKE, FairytaleII.stage(p))
            assertEquals(1, p.inventory.getAmount(Items.MAGIC_ESSENCE2_9023))
            assertEquals(80, getVarbit(p, FairytaleII.VARBIT))
            finishQuest(p, Quests.FAIRYTALE_II_CURE_A_QUEEN)
            assertEquals(FairytaleII.VARBIT_COMPLETE, getVarbit(p, FairytaleII.VARBIT))
        }
    }

    @Test
    fun martin_is_ready_after_a_harvest() {
        TestUtils.getMockPlayer("fairy-martin").use { p ->
            assertFalse(FairytaleListeners.martinReady(p))
            setAttribute(p, FairytaleI.ATTR_MARTIN_PLANTED, platform.clock.GameClock.millis())
            assertFalse(FairytaleListeners.martinReady(p))
            FairytaleListeners.harvested(p)
            assertTrue(FairytaleListeners.martinReady(p))
        }
    }

    @Test
    fun the_grove_and_hideout_tiles_are_where_the_map_has_them() {
        assertEquals(Location.create(2328, 4426, 0), FairytaleII.HIDEOUT_RING)
        assertTrue(FairytaleI.MORTIFER_ITEMS.size <= 31, "an index plus one has to fit the five-bit varbits 1804-1806")
    }
}
