package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.area.burthorpe.CyclopesRoom
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import content.item.Defenders
import platform.scaling.Drops
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's dragon and avernic defenders past rune (content.item.Defenders). The cache must hold server/tools/cache Edits.kt (`just cache-edit`). */
class DefendersTest {
    companion object { init { TestUtils.preTestSetup(); Defenders.configure() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    /** The defenders the guild's cyclopes drop over [kills] kills for a player carrying [shown] (express: rares often). */
    private fun drops(shown: Int?, kills: Int): Set<Int> = at("express") {
        val player = TestUtils.getMockPlayer("defenders-${shown ?: "none"}")
        if (shown != null) player.inventory.add(Item(shown))
        val cyclops = NPC(4291, Location.create(2850, 3540, 2))
        GroundItemManager.getItems().clear()
        repeat(kills) { CyclopesRoom().death(cyclops, player) }
        GroundItemManager.getItems().map { it.id }.toSet()
    }

    @Test fun runeLeadsToDragonAndNothingPast() {
        assertEquals(setOf(Defenders.DRAGON), drops(Items.RUNE_DEFENDER_8850, 300))
        assertEquals(setOf(Defenders.DRAGON), drops(Defenders.DRAGON, 300)) // the avernic is the warlords' (WarlordsTest)
        assertEquals(setOf(Defenders.DRAGON), drops(Defenders.AVERNIC, 300))
        assertEquals(setOf(Items.BRONZE_DEFENDER_8844), drops(null, 200))
    }

    @Test fun ratesScaleWithThePresetsDropDials() {
        assertEquals(100, Defenders.oneIn(Defenders.DRAGON))
        assertEquals(50, Defenders.oneIn(Items.RUNE_DEFENDER_8850))
        val authentic = at("authentic") { listOf(Drops.chance(100), Drops.chance(250)) }
        val express = at("express") { listOf(Drops.chance(100), Drops.chance(250)) }
        assertEquals(listOf(1.0 / 100, 1.0 / 250), authentic)
        assertEquals(listOf(10.0 / 100, 10.0 / 250), express) // express's drop multiplier, 10
    }

    @Test fun statsAndRequirementsAreOsrss() {
        val dragon = ItemDefinition.forId(Defenders.DRAGON)
        val avernic = ItemDefinition.forId(Defenders.AVERNIC)
        assertEquals("Dragon defender", dragon.name)
        assertEquals("Avernic defender", avernic.name)
        assertArrayEquals(intArrayOf(25, 24, 23, -3, -2, 25, 24, 23, -3, -2, 10, 6, 0, 0, 0), dragon.getConfiguration<IntArray>(ItemConfigParser.BONUS))
        assertArrayEquals(intArrayOf(30, 29, 28, -5, -4, 30, 29, 28, -5, -4, 12, 8, 0, 0, 0), avernic.getConfiguration<IntArray>(ItemConfigParser.BONUS))
        for (def in listOf(dragon, avernic)) {
            assertEquals(EquipmentContainer.SLOT_SHIELD, def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1))
            assertEquals(0.453, def.getConfiguration(ItemConfigParser.WEIGHT, 0.0), 1e-9)
            assertEquals("A defensive weapon.", def.examine)
            assertFalse(def.isTradeable)
        }
        assertEquals(68007, dragon.value)
        assertEquals(2500000, avernic.value)

        val player = TestUtils.getMockPlayer("defenders-levels")
        player.skills.setStaticLevel(Skills.DEFENCE, 60)
        assertTrue(dragon.hasRequirement(player, true, false)) // 60 Defence, no Attack, as OSRS
        assertFalse(avernic.hasRequirement(player, true, false))
        player.skills.setStaticLevel(Skills.DEFENCE, 70)
        assertFalse(avernic.hasRequirement(player, true, false)) // 70 Attack too
        player.skills.setStaticLevel(Skills.ATTACK, 70)
        assertTrue(avernic.hasRequirement(player, true, false))
        player.skills.setStaticLevel(Skills.DEFENCE, 59)
        assertFalse(dragon.hasRequirement(player, true, false))
    }
}
