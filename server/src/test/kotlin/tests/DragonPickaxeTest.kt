package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.data.skill.SkillingTool
import content.skill.mining.MiningListener
import content.skill.mining.MiningNode
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import content.item.DragonPickaxe
import platform.scaling.Preset
import content.skill.skillcapes.SkillcapeFunctions
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's dragon pickaxe (content.item.DragonPickaxe) and the Crafting Guild's bank chest. The cache must hold server/tools/cache Edits.kt (`just cache-edit`). */
class DragonPickaxeTest {
    companion object { init { TestUtils.preTestSetup(); DragonPickaxe.configure() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    /** Dragon pickaxes in [kills] rolls of the Kalphite Queen's (second form's) drops. */
    private fun pickaxes(kills: Int): Int {
        val player = TestUtils.getMockPlayer("kq-${kills}")
        val table = NPCDefinition.forId(1160).dropTables.table
        return (1..kills).sumOf { table.roll(player, 1).count { it.id == DragonPickaxe.ID } }
    }

    @Test fun theKalphiteQueenDropsItOneIn400ScaledByThePreset() {
        // 1 in 400: 100 expected in 40,000 kills (sd 10); express's drop multiplier 10 makes it 1 in 40
        assertTrue(at("authentic") { pickaxes(40_000) } in 60..140, "authentic rate")
        assertTrue(at("express") { pickaxes(8_000) } in 140..260, "express rate, 1 in 40")
        // the KQ head keeps its 1 in 256 beside it
        val player = TestUtils.getMockPlayer("kq-head")
        val table = NPCDefinition.forId(1160).dropTables.table
        val heads = at("authentic") { (1..40_000).sumOf { table.roll(player, 1).count { it.id == Items.KQ_HEAD_7981 } } }
        assertTrue(heads in 110..210, "KQ head, 156 expected")
    }

    @Test fun itMinesFrom61AsTheBestPickaxeAndASixthFaster() {
        val player = TestUtils.getMockPlayer("dpick")
        player.inventory.add(Item(Items.RUNE_PICKAXE_1275), Item(DragonPickaxe.ID))
        player.skills.setStaticLevel(Skills.MINING, 61)
        assertEquals(SkillingTool.DRAGON_PICKAXE, SkillingTool.getPickaxe(player))
        player.skills.setStaticLevel(Skills.MINING, 60)
        assertEquals(SkillingTool.RUNE_PICKAXE, SkillingTool.getPickaxe(player))
        // rune's success, and 17/18 of rune's ticks per roll, OSRS's 5.9% over rune
        assertEquals(SkillingTool.RUNE_PICKAXE.ratio, SkillingTool.DRAGON_PICKAXE.ratio)
        val listener = MiningListener()
        val rock = MiningNode.values().first { it != MiningNode.RUNE_ESSENCE }
        assertEquals(4, listener.getDelay(rock, SkillingTool.RUNE_PICKAXE))
        val mean = (1..90_000).sumOf { listener.getDelay(rock, SkillingTool.DRAGON_PICKAXE) } / 90_000.0
        assertEquals(4 * 17 / 18.0, mean, 0.01)
        val essence = (1..90_000).sumOf { listener.getDelay(MiningNode.RUNE_ESSENCE, SkillingTool.DRAGON_PICKAXE) } / 90_000.0
        assertEquals(2 * 17 / 18.0, essence, 0.01)
    }

    @Test fun itWieldsFrom60AttackWithOsrssStats() {
        val def = ItemDefinition.forId(DragonPickaxe.ID)
        assertEquals("Dragon pickaxe", def.name)
        assertEquals(97950, def.value)
        assertArrayEquals(intArrayOf(38, -2, 32, 0, 0, 0, 1, 0, 0, 0, 0, 42, 0, 0, 0), def.getConfiguration<IntArray>(ItemConfigParser.BONUS))
        assertEquals(EquipmentContainer.SLOT_WEAPON, def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1))
        assertTrue(def.isTradeable)
        val player = TestUtils.getMockPlayer("dpick-wield")
        player.skills.setStaticLevel(Skills.ATTACK, 59)
        assertFalse(def.hasRequirement(player, true, false))
        player.skills.setStaticLevel(Skills.ATTACK, 60)
        assertTrue(def.hasRequirement(player, true, false)) // no Mining needed to wield, as OSRS
    }

    @Test fun theGrandExchangeListsItWithAGuideAndItsSearchFindsIt() {
        val db = "dragon_pickaxe_test.db"
        java.io.File(db).delete()
        try {
            core.game.ge.GEDB.init(db)
            platform.market.Values.ensureGuides()
            // a new row starts at high alchemy (60%); Values.resetGuides moves it to the 97,950 value
            assertTrue(core.game.ge.PriceIndex.canTrade(DragonPickaxe.ID) && core.game.ge.PriceIndex.getValue(DragonPickaxe.ID) >= 97950 * 6 / 10, "a guide price")
            assertTrue(DragonPickaxe.ID in platform.market.OsrsExchange.listed(), "listed with a buy limit")
            assertTrue(platform.market.BotMarket.alwaysSells(DragonPickaxe.ID), "the bots sell it, as the dragon axe")
            // the client's search (Find) finds only objs flagged for the exchange: opcode 65, which Edits.kt writes last but for the note
            val obj = core.cache.Cache.getIndexes()[19].getFileData(DragonPickaxe.ID ushr 8, DragonPickaxe.ID and 0xff)
            val before = obj.dropLast(1).let { if (it[it.size - 3] == 97.toByte()) it.dropLast(3) else it } // its note's link comes after
            assertEquals(65.toByte(), before.last(), "flagged for the GE search")
        } finally { java.io.File(db).delete() }
    }

    @Test fun theCraftingCapeLandsBesideTheGuildsBankChest() {
        val chest = RegionManager.getObject(core.game.world.map.Location.create(2935, 3279, 0))
        assertEquals("Bank chest", chest?.name)
        assertEquals(0, chest!!.rotation) // its back to the guild's wall on the west, facing east
        assertEquals(1, SkillcapeFunctions.CRAFTING_GUILD.getDistance(chest!!.location).toInt())
        assertTrue(chest.definition.options.any { it != null && (it.equals("Use", true) || it.equals("Bank", true)) })
    }
}
