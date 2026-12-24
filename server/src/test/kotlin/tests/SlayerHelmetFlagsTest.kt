package tests

import MockSession
import TestUtils
import content.interfaces.EquipStats
import content.skill.skillcapes.MaxHood
import content.skill.slayer.SuperiorItems
import core.game.container.impl.EquipmentContainer
import content.skill.slayer.SlayerEquipmentFlags
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class SlayerHelmetFlagsTest {
    companion object { init { TestUtils.preTestSetup() } }
    private val player = TestUtils.getMockPlayer("helmflags")

    @Test fun equipmentLinesReflectTheCurrentHeadEvenWhenARingWasTheLastClick() {
        TestUtils.getMockPlayer("maskstats").use { p ->
            core.api.setAttribute(p, "slayer-manager", content.skill.slayer.SlayerManager())
            fun stats(): String {
                EquipmentContainer.updateBonuses(p)
                return EquipStats.lines(p).single { it.startsWith("Slayer:") }
            }
            p.equipment.replace(Item(13263), EquipmentContainer.SLOT_HAT)
            Assertions.assertEquals("Slayer: +16.67%", stats())
            val defence = p.properties.bonuses[5]
            Assertions.assertTrue(defence > 0)
            p.equipment.replace(Item(SuperiorItems.ETERNAL_RING), EquipmentContainer.SLOT_RING)
            Assertions.assertEquals("Slayer: +16.67%", stats())
            p.equipment.replace(Item(9749), EquipmentContainer.SLOT_HAT)
            Assertions.assertEquals("Slayer: +0%", stats())
            p.equipment.replace(Item(9749, 1, MaxHood.HELMET), EquipmentContainer.SLOT_HAT)
            Assertions.assertEquals("Slayer: +16.67%", stats())
            Assertions.assertTrue(p.properties.bonuses[5] >= defence)
            p.equipment.replace(null, EquipmentContainer.SLOT_HAT)
            Assertions.assertEquals("Slayer: +0%", stats())
        }
    }

    /** At the points cap a finished task says so; it counted down to a first point below nothing ("Complete -57 more"). */
    @Test fun aTaskDoneAtThePointsCapSaysSo() = TestUtils.getMockPlayer("slaycap").use { p ->
        val slayer = content.skill.slayer.SlayerManager(p)
        core.api.setAttribute(p, "slayer-manager", slayer)
        slayer.task = content.skill.slayer.Tasks.ABERRANT_SPECTRES
        slayer.amount = 1
        slayer.flags.completedTasks = 61
        slayer.flags.setPoints(64000)
        core.net.packet.PacketWriteQueue.flush()
        (p.details.session as MockSession).receivedPackets.clear()
        slayer.process(p, core.game.event.NPCKillEvent(core.game.node.entity.npc.NPC(content.skill.slayer.Tasks.ABERRANT_SPECTRES.npcs[0], p.location)))
        core.net.packet.PacketWriteQueue.flush()
        val said = (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) }
        Assertions.assertTrue(said.any { "the most Slayer points" in it } && said.none { "more task" in it }, "$said")
    }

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
