package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.area.burthorpe.CyclopesRoom
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import content.item.Defenders
import content.item.Warlords
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Cyclops warlords (content.item.Warlords). The cache must hold server/tools/cache Edits.kt (`just cache-edit`). */
class WarlordsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    @Test fun onlyAWarlordDropsTheAvernicToAPlayerShowingTheDragon() = at("express") { // 1 in 120 a kill
        val shows = TestUtils.getMockPlayer("warlords-dragon").also { it.inventory.add(Item(Defenders.DRAGON)) }
        val rune = TestUtils.getMockPlayer("warlords-rune").also { it.inventory.add(Item(Items.RUNE_DEFENDER_8850)) }
        val warlord = NPC(8610, Location.create(2870, 3540, 2))
        fun warlordDrops(player: core.game.node.entity.player.Player) =
            (1..1500).flatMap { ArrayList<Item>().also { d -> Warlords.Behavior().onDropTableRolled(warlord, player, d) } }.map { it.id }
        assertTrue(Defenders.AVERNIC in warlordDrops(shows))
        assertFalse(Defenders.AVERNIC in warlordDrops(rune))

        val cyclops = NPC(4292, Location.create(2850, 3540, 2))
        GroundItemManager.getItems().clear()
        repeat(1500) { CyclopesRoom().death(cyclops, shows) }
        assertFalse(GroundItemManager.getItems().any { it.id == Defenders.AVERNIC })
    }

    @Test fun thePenWantsADragonDefenderWornOrCarried() {
        val player = TestUtils.getMockPlayer("warlords-gate")
        assertFalse(Warlords.mayEnter(player))
        player.inventory.add(Item(Items.RUNE_DEFENDER_8850))
        assertFalse(Warlords.mayEnter(player))
        player.inventory.add(Item(Defenders.DRAGON))
        assertTrue(Warlords.mayEnter(player))
        player.inventory.clear()
        player.equipment.replace(Item(Defenders.DRAGON), EquipmentContainer.SLOT_SHIELD)
        assertTrue(Warlords.mayEnter(player))
        assertTrue(Warlords.isPenDoor(core.game.node.scenery.Scenery(15644, Location.create(2867, 3546, 2), 0, 0)))
        assertFalse(Warlords.isPenDoor(core.game.node.scenery.Scenery(15644, Location.create(2847, 3541, 2), 0, 0)))
    }
}
