package tests

import TestUtils
import content.skill.slayer.SlayerEquipmentFlags
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class SlayerHelmetFlagsTest {
    companion object { init { TestUtils.preTestSetup() } }
    private val player = TestUtils.getMockPlayer("helmflags")

    @Test fun theHelmetWithARingAndTheMaxHoodsRefreshTheFlagsAndKeepTheStenchOut() {
        Assertions.assertTrue(SlayerEquipmentFlags.isSlayerEq(content.skill.slayer.SlayerHelmetRing.HELM), "equipping it refreshes the flags")
        content.skill.skillcapes.MaxCape.HOODS.forEach { Assertions.assertTrue(SlayerEquipmentFlags.isSlayerEq(it), "hood $it") }
        // wearable as the plain helmet, which SlayerHelmetRing.Listener sets up at startup
        core.cache.def.impl.ItemDefinition.forId(content.skill.slayer.SlayerHelmetRing.HELM).handlers.putAll(core.cache.def.impl.ItemDefinition.forId(13263).handlers)
        core.api.setAttribute(player, "slayer-manager", content.skill.slayer.SlayerManager()) // attached at login in game
        player.equipment.clear()
        player.equipment.replace(Item(content.skill.slayer.SlayerHelmetRing.HELM), 0)
        Assertions.assertEquals(content.skill.slayer.SlayerHelmetRing.HELM, player.equipment.get(0)?.id, "worn")
        SlayerEquipmentFlags.updateFlags(player)
        Assertions.assertEquals(0x1F, content.skill.slayer.SlayerManager.getInstance(player).flags.equipmentFlags, "flags")
        Assertions.assertTrue(SlayerEquipmentFlags.hasNosePeg(player), "an aberrant spectre's stench is kept out")
        player.equipment.clear()
    }

    @Test fun everyHelmetVariantKeepsTheStenchOutAndGivesTheOnTaskBonus() {
        core.api.setAttribute(player, "slayer-manager", content.skill.slayer.SlayerManager())
        content.skill.slayer.SlayerManager.getInstance(player).task = content.skill.slayer.Tasks.ABERRANT_SPECTRES
        content.skill.slayer.SlayerItems.HELMETS.forEach { id ->
            Assertions.assertTrue(SlayerEquipmentFlags.isSlayerEq(id), "equipping $id refreshes the flags")
            player.equipment.clear()
            player.equipment.replace(Item(id), 0)
            SlayerEquipmentFlags.updateFlags(player)
            Assertions.assertTrue(SlayerEquipmentFlags.hasNosePeg(player), "$id keeps an aberrant spectre's stench out")
            Assertions.assertEquals(1.1667, SlayerEquipmentFlags.getDamAccBonus(player), "$id gives the on-task bonus")
        }
        player.equipment.clear()
    }
}
