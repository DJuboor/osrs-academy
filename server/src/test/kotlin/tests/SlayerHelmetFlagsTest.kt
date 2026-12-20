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

    @Test fun assembleWithTheSelectedChargedMask() {
        TestUtils.getMockPlayer("maskcraft").use { p ->
            core.api.setAttribute(p, "slayer-manager", content.skill.slayer.SlayerManager())
            content.skill.slayer.SlayerManager.getInstance(p).flags.unlockHelm()
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.CRAFTING, 55)
            for (id in listOf(4168, 4166, 4164, 4551, 8901, 8921)) p.inventory.add(Item(id))
            val plugin = content.skill.slayer.SlayerRewardPlugin.SlayerHelmCraftPlugin()
            plugin.handle(core.game.interaction.NodeUsageEvent(p, 0, Item(8901), Item(4551)))
            Assertions.assertEquals(1, p.inventory.getAmount(13263))
            Assertions.assertEquals(0, p.inventory.getAmount(8901))
            Assertions.assertEquals(1, p.inventory.getAmount(8921))
            Assertions.assertFalse(SlayerEquipmentFlags.isSlayerEq(8902))
        }
    }
}
