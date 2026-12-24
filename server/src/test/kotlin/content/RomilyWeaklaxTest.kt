package content

import MockPlayer
import TestUtils
import content.area.varrock.RomilyWeaklaxDialogue
import core.api.amountInInventory
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Romily Weaklax's pie job, by the dialogue's own options: asked for, handed in and paid. */
class RomilyWeaklaxTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val asked = "romily-weaklax:pie-assigned"
    private val left = "romily-weaklax:pie-amt"

    private fun talk(p: MockPlayer, vararg buttons: Int) {
        val d = RomilyWeaklaxDialogue(p)
        d.open(NPC(NPCs.ROMILY_WEAKLAX_3205))
        buttons.forEach { d.handle(0, it) }
    }
    private fun job(p: MockPlayer) = talk(p, 1, 2, 1, 1, 1, 1) // options, "Do you need any help?", her answer, options, "Sure", the job
    private fun handIn(p: MockPlayer) = talk(p, 1, 2, 1) // options, "I've got those pies you wanted.", the pies

    @Test fun aJobIsHandedInAndPaidByTheSecondOption() {
        val p = TestUtils.getMockPlayer("romily-job")
        p.skills.setStaticLevel(Skills.COOKING, 99)
        job(p)
        val pie = p.getAttribute(asked, 0)
        val amount = p.getAttribute(left, 0)
        assertTrue(pie > 0 && amount in 4..28)
        repeat(amount) { p.inventory.add(Item(pie)) }
        handIn(p)
        assertEquals(0, amountInInventory(p, pie))
        val reward = mapOf(Items.REDBERRY_PIE_2325 to 90, Items.MEAT_PIE_2327 to 96, Items.MUD_PIE_7170 to 67, Items.APPLE_PIE_2323 to 84,
            Items.GARDEN_PIE_7178 to 112, Items.FISH_PIE_7188 to 125, Items.ADMIRAL_PIE_7198 to 387).getValue(pie)
        assertEquals(amount * reward, amountInInventory(p, Items.COINS_995))
        assertNull(p.getAttribute<Int>(asked)); assertNull(p.getAttribute<Int>(left))
        job(p) // and there is another
        assertTrue(p.getAttribute(left, 0) in 4..28)
    }

    @Test fun someOfThePiesLeaveTheRestToBring() {
        val p = TestUtils.getMockPlayer("romily-part")
        p.setAttribute(asked, Items.MEAT_PIE_2327); p.setAttribute(left, 10)
        handIn(p) // none held: nothing changes
        assertEquals(10, p.getAttribute(left, 0)); assertEquals(0, amountInInventory(p, Items.COINS_995))
        repeat(4) { p.inventory.add(Item(Items.MEAT_PIE_2327)) }
        handIn(p)
        assertEquals(6, p.getAttribute(left, 0)); assertEquals(4 * 96, amountInInventory(p, Items.COINS_995))
    }

    @Test fun sheAsksOnlyForPiesThePlayerCanBake() {
        val levels = mapOf(Items.REDBERRY_PIE_2325 to 10, Items.MEAT_PIE_2327 to 20, Items.MUD_PIE_7170 to 29, Items.APPLE_PIE_2323 to 30,
            Items.GARDEN_PIE_7178 to 34, Items.FISH_PIE_7188 to 47, Items.ADMIRAL_PIE_7198 to 70)
        val p = TestUtils.getMockPlayer("romily-level")
        for (level in listOf(1, 10, 29, 34, 69, 70)) {
            p.skills.setStaticLevel(Skills.COOKING, level)
            val seen = HashSet<Int>()
            repeat(300) {
                p.removeAttribute(asked); p.removeAttribute(left)
                job(p)
                seen += p.getAttribute(asked, 0)
                assertTrue(p.getAttribute(left, 0) in 4..28)
            }
            assertEquals(levels.filterValues { it <= maxOf(10, level) }.keys, seen)
        }
    }
}
