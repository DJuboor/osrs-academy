package content

import TestUtils
import content.item.KorasiSword
import content.minigame.pestcontrol.KorasiReward
import content.minigame.pestcontrol.KorasiSwordItem
import content.minigame.pestcontrol.PCRewardInterface
import content.minigame.pestcontrol.PCRewardInterface.Reward
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.component.Component
import core.game.global.action.PickupHandler
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.ActivityData
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Korasi's sword from the Void Knights (world.korasi_sword): its price, one to a player, and the points a player may hold. */
class KorasiRewardTest {
    companion object {
        init { TestUtils.preTestSetup(); KorasiSwordItem().newInstance(null) }
        private const val PRICE_BUTTON = 125
        private const val CONFIRM = 96
    }

    private val window = PCRewardInterface()

    @BeforeEach fun on() { ServerConstants.KORASI_SWORD = true }
    @AfterEach fun off() { ServerConstants.KORASI_SWORD = false }

    private fun ready(p: Player, points: Int = 850, level: Int = 78) {
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH)) { p.skills.setStaticLevel(s, level); p.skills.setLevel(s, level) }
        p.savedData.activityData.setPestPoints(points)
        p.inventory.clear(); p.equipment.clear(); p.bank.clear()
    }

    private fun press(p: Player) {
        PCRewardInterface.open(p)
        window.handle(p, Component(267), 155, PRICE_BUTTON, -1, -1)
        window.handle(p, Component(267), 155, CONFIRM, -1, -1)
    }

    private fun swords(p: Player) = p.inventory.getAmount(KorasiSword.ID) + p.equipment.getAmount(KorasiSword.ID) + p.bank.getAmount(KorasiSword.ID)

    @Test fun the_window_sells_one_for_850_points() {
        TestUtils.getMockPlayer("korew-buy").use { p ->
            ready(p, 900)
            press(p)
            assertEquals(1, swords(p)); assertEquals(50, p.savedData.activityData.pestPoints)
            assertFalse(ItemDefinition.forId(KorasiSword.ID).isTradeable, "it can't be traded")
            p.savedData.activityData.setPestPoints(2000)
            press(p)
            assertEquals(1, swords(p), "one to a player"); assertEquals(2000, p.savedData.activityData.pestPoints)
        }
    }

    @Test fun worn_or_banked_it_is_still_the_one() {
        TestUtils.getMockPlayer("korew-have").use { p ->
            ready(p, 2000)
            p.equipment.replace(Item(KorasiSword.ID), 3); assertFalse(KorasiReward.buy(p))
            p.equipment.clear(); p.bankPrimary.add(Item(KorasiSword.ID)); assertFalse(KorasiReward.buy(p))
            p.bankPrimary.clear(); p.bankSecondary.add(Item(KorasiSword.ID)); assertFalse(KorasiReward.buy(p))
            p.bankSecondary.clear(); assertTrue(KorasiReward.buy(p))
        }
    }

    @Test fun a_lost_one_comes_back_for_coins_even_with_no_points() {
        TestUtils.getMockPlayer("korew-lost").use { p ->
            ready(p)
            assertTrue(KorasiReward.buy(p)); assertEquals(0, p.savedData.activityData.pestPoints)
            p.inventory.clear()
            press(p)
            assertEquals(0, swords(p), "no coins, no sword")
            p.inventory.add(Item(Items.COINS_995, 250_001))
            press(p)
            assertEquals(1, swords(p)); assertEquals(1, p.inventory.getAmount(Items.COINS_995)); assertEquals(0, p.savedData.activityData.pestPoints)
        }
    }

    @Test fun a_dropped_one_stays_down_while_its_owner_has_another() {
        TestUtils.getMockPlayer("korew-drop").use { p ->
            ready(p)
            val lying = GroundItemManager.create(Item(KorasiSword.ID), p.location, p)
            try {
                assertTrue(PickupHandler.canTake(p, lying, 1))
                p.inventory.add(Item(KorasiSword.ID))
                assertFalse(PickupHandler.canTake(p, lying, 1))
            } finally { GroundItemManager.destroy(lying) }
        }
    }

    @Test fun it_asks_for_78_attack_and_strength_a_free_slot_and_every_point() {
        TestUtils.getMockPlayer("korew-ask").use { p ->
            ready(p, level = 77); p.skills.setLevel(Skills.ATTACK, 90); p.skills.setLevel(Skills.STRENGTH, 90); press(p)
            assertEquals(0, swords(p), "a potion's levels don't count")
            ready(p, points = 849); press(p); assertEquals(0, swords(p)); assertEquals(849, p.savedData.activityData.pestPoints)
            ready(p); repeat(28) { p.inventory.add(Item(Items.BRONZE_DAGGER_1205)) }; press(p)
            assertEquals(0, swords(p)); assertEquals(850, p.savedData.activityData.pestPoints, "no room, no points taken")
        }
    }

    @Test fun switched_off_it_is_not_sold_and_points_stop_at_500() {
        TestUtils.getMockPlayer("korew-off").use { p ->
            ready(p, 0)
            p.savedData.activityData.increasePestPoints(5000)
            assertEquals(4000, p.savedData.activityData.pestPoints)
            ServerConstants.KORASI_SWORD = false
            press(p)
            assertEquals(0, swords(p)); assertEquals(500, ActivityData.maxPestPoints())
            p.savedData.activityData.increasePestPoints(4)
            assertEquals(4000, p.savedData.activityData.pestPoints, "points already held are kept")
            p.savedData.activityData.setPestPoints(499); p.savedData.activityData.increasePestPoints(4)
            assertEquals(500, p.savedData.activityData.pestPoints)
        }
    }

    @Test fun its_row_answers_to_its_own_button() {
        assertEquals(Reward.KORASIS_SWORD, Reward.forButton(PRICE_BUTTON))
        assertEquals(850, Reward.KORASIS_SWORD.getPoints(1))
    }
}
