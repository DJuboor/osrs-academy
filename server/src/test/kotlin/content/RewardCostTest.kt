package content

import TestUtils
import content.quest.hauntedmine.AbandonedMineL5Zone
import content.skill.magic.Lunar
import content.skill.magic.Modern
import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** What is paid for once is had once: a spell's runes, a tablet, a light the water puts out. */
class RewardCostTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            content.skill.magic.LunarListeners().defineListeners(); content.skill.magic.ModernListeners().defineListeners(); content.skill.magic.SpellTablets().defineListeners()
        }
    }

    @Test
    fun runes_for_one_pie_bake_one_pie() {
        TestUtils.getMockPlayer("bake-pie-runes").use { p ->
            for (s in intArrayOf(Skills.MAGIC, Skills.COOKING)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            p.inventory.add(Item(Items.ASTRAL_RUNE_9075), Item(Items.FIRE_RUNE_554, 5), Item(Items.WATER_RUNE_555, 4))
            repeat(5) { p.inventory.add(Item(Items.UNCOOKED_BERRY_PIE_2321)) }
            SpellListeners.run(Lunar.BAKE_PIE, SpellListener.NONE, "lunar", p)
            TestUtils.advanceTicks(80, false)
            assertEquals(1, p.inventory.getAmount(Items.REDBERRY_PIE_2325))
            assertEquals(4, p.inventory.getAmount(Items.UNCOOKED_BERRY_PIE_2321))
        }
    }

    @Test
    fun a_broken_tablet_is_its_own_spell_and_no_other() {
        TestUtils.getMockPlayer("tablet-spell").use { p ->
            p.inventory.add(Item(Items.BONES_TO_BANANAS_8014), Item(Items.RUNE_PLATEBODY_1127))
            p.setAttribute("magic-delay", GameWorld.ticks + 3)
            InteractionListeners.run(Items.BONES_TO_BANANAS_8014, IntType.ITEM, "break", p, p.inventory.get(0))
            p.removeAttribute("magic-delay")
            SpellListeners.run(Modern.HIGH_ALCHEMY, SpellListener.ITEM, "modern", p, p.inventory.get(1))
            assertEquals(1, p.inventory.getAmount(Items.RUNE_PLATEBODY_1127))
            assertEquals(0, p.inventory.getAmount(Items.COINS_995))
        }
    }

    @Test
    fun water_puts_out_a_worn_mining_helmet_where_it_is() {
        TestUtils.getMockPlayer("worn-lamp").use { p ->
            p.equipment.replace(Item(Items.MINING_HELMET_5013), 0)
            p.inventory.add(Item(Items.LIT_CANDLE_33))
            AbandonedMineL5Zone().swapLitLightSources(p)
            assertEquals(Items.MINING_HELMET_5014, p.equipment.get(0)?.id)
            assertEquals(0, intArrayOf(Items.MINING_HELMET_5013, Items.MINING_HELMET_5014).sumOf { p.inventory.getAmount(it) })
            assertEquals(1, p.inventory.getAmount(Items.CANDLE_36))
            assertEquals(0, p.inventory.getAmount(Items.LIT_CANDLE_33))
        }
    }
}
