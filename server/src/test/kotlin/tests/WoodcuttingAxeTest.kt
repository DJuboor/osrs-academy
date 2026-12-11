package tests

import MockSession
import TestUtils
import content.data.skill.SkillingTool
import content.skill.woodcutting.WoodcuttingListener
import content.skill.woodcutting.WoodcuttingNode
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** Every axe, carried or wielded: below its Woodcutting level the player is told the level is the problem, at it the axe cuts. */
class WoodcuttingAxeTest {
    companion object {
        init { TestUtils.preTestSetup() }
        const val TOO_LOW = "You do not have an axe which you have the woodcutting level to use."
        const val NO_AXE = "You do not have an axe to use."
    }

    private val player = TestUtils.getMockPlayer("axes")
    private val tree = Scenery(WoodcuttingNode.STANDARD_TREE_1.id, Location.create(2727, 3501, 0))

    private fun messages(during: () -> Unit): String {
        val session = player.details.session as MockSession
        session.receivedPackets.clear()
        during()
        core.net.packet.PacketWriteQueue.flush()
        return session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }.replace(Regex("[^ -~\n]"), "")
    }

    private fun chop(): Pair<Boolean, String> {
        var ok = false
        val text = messages { ok = WoodcuttingListener().checkWoodcuttingRequirements(player, WoodcuttingNode.STANDARD_TREE_1, tree) }
        return ok to text
    }

    private fun hold(tool: SkillingTool, wielded: Boolean) {
        player.inventory.clear()
        player.equipment.clear()
        if (wielded) player.equipment.replace(Item(tool.id), EquipmentContainer.SLOT_WEAPON) else player.inventory.add(Item(tool.id))
    }

    @Test fun everyAxeNamesTheLevelBelowItsRequirementAndCutsAtIt() {
        for (tool in SkillingTool.HATCHETS) for (wielded in listOf(false, true)) {
            val how = "${tool.name} ${if (wielded) "wielded" else "carried"}"
            hold(tool, wielded)
            if (tool.level > 1) {
                player.skills.setStaticLevel(Skills.WOODCUTTING, tool.level - 1)
                val (ok, text) = chop()
                Assertions.assertFalse(ok, how)
                Assertions.assertTrue(TOO_LOW in text, "$how: $text")
            }
            player.skills.setStaticLevel(Skills.WOODCUTTING, tool.level)
            Assertions.assertEquals(tool, SkillingTool.getHatchet(player), how)
            val (ok, text) = chop()
            Assertions.assertTrue(ok, "$how: $text")
        }
    }

    @Test fun noAxeAtAllSaysSo() {
        player.inventory.clear()
        player.equipment.clear()
        player.skills.setStaticLevel(Skills.WOODCUTTING, 99)
        val (ok, text) = chop()
        Assertions.assertFalse(ok)
        Assertions.assertTrue(NO_AXE in text, text)
    }
}
