package content.item

import TestUtils
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The dark bow's two arrows and Descent of Darkness: the engine slips the kernel copied. */
class DarkBowTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun archer(p: Player, arrows: Int = 1000) {
        for (s in intArrayOf(Skills.RANGE, Skills.HITPOINTS)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.equipment.replace(Item(Items.DARK_BOW_11235), EquipmentContainer.SLOT_WEAPON)
        p.equipment.replace(Item(Items.DRAGON_ARROW_11212, arrows), EquipmentContainer.SLOT_ARROWS)
    }

    /** A second arrow that misses hits 0: it landed the first arrow's roll again. */
    @Test fun aSecondArrowThatMissesDoesNotRepeatTheFirst() {
        TestUtils.getMockPlayer("darkbow-a", rights = Rights.REGULAR_PLAYER).use { p ->
            TestUtils.getMockPlayer("darkbow-a-foe").use { foe ->
                archer(p)
                // a target missed about half the time, so a first arrow that lands is often followed by one that misses
                for (s in intArrayOf(Skills.DEFENCE, Skills.HITPOINTS)) { foe.skills.setStaticLevel(s, 99); foe.skills.setLevel(s, 99) }
                foe.equipment.replace(Item(Items.KARILS_LEATHERTOP_4736), EquipmentContainer.SLOT_CHEST)
                val h = RangeSwingHandler()
                var landed = 0
                var same = 0
                repeat(600) {
                    foe.skills.lifepoints = 990
                    val s = BattleState(p, foe)
                    h.swing(p, foe, s)
                    if (s.estimatedHit > 0) { landed++; if (s.secondaryHit == s.estimatedHit) same++ }
                }
                // independent arrows share a roll about once in their max hit (40-odd); a miss that repeats it, half the time
                assertTrue(landed > 100, "only $landed first arrows landed")
                assertTrue(same < landed * 0.15, "$same of $landed second arrows repeated the first")
            }
        }
    }

    /** Descent of Darkness spends its two arrows once: it spent them in its swing and again in postSwing. */
    @Test fun descentOfDarknessDropsAtMostItsTwoArrows() {
        TestUtils.getMockPlayer("darkbow-dod", rights = Rights.REGULAR_PLAYER).use { p ->
            TestUtils.getMockPlayer("darkbow-dod-foe").use { foe ->
                archer(p)
                p.location = Location(3222, 3218, 0)
                foe.location = Location(3225, 3218, 0)
                val h = DescentOfDarknessSpecialHandler()
                val specs = 40
                repeat(specs) {
                    p.settings.specialEnergy = 100
                    foe.skills.lifepoints = foe.skills.maximumLifepoints
                    val s = BattleState(p, foe)
                    h.swing(p, foe, s)
                    h.postSwing(p, foe, s)
                }
                val dropped = GroundItemManager.getItems().filter { it.id == Items.DRAGON_ARROW_11212 && it.location == foe.location }.sumOf { it.amount }
                assertTrue(dropped <= 2 * specs, "$dropped arrows dropped by $specs specials")
                assertTrue(p.equipment.get(EquipmentContainer.SLOT_ARROWS)!!.amount == 1000 - 2 * specs)
            }
        }
    }
}
