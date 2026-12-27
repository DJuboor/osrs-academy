package tests

import TestUtils
import content.area.desert.KhardianInteractionPlugin
import core.game.container.impl.EquipmentContainer
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** A Kharidian cactus is cut with a knife or a slash weapon, worn or carried; a whip or a blunt weapon does not. */
class CactusTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val cactus = KhardianInteractionPlugin()

    /** Whether an empty waterskin gets water in 60 cuts, each of which may miss. */
    private fun cuts(worn: Int?, vararg carried: Int) = TestUtils.getMockPlayer("cactus").use { p ->
        p.inventory.add(Item(Items.WATERSKIN0_1831), *carried.map { Item(it) }.toTypedArray())
        worn?.let { p.equipment.replace(Item(it), EquipmentContainer.SLOT_WEAPON) }
        repeat(60) { if (p.inventory.contains(Items.WATERSKIN0_1831, 1)) cactus.handle(p, Scenery(2670, Location.create(3300, 3100, 0)), "cut") }
        !p.inventory.contains(Items.WATERSKIN0_1831, 1)
    }

    @Test fun aKnifeOrASlashWeaponCutsIt() {
        assertEquals(true, cuts(null, Items.KNIFE_946), "a knife")
        assertEquals(true, cuts(Items.RUNE_SCIMITAR_1333), "a scimitar worn")
        assertEquals(true, cuts(null, Items.RUNE_SCIMITAR_1333), "a scimitar carried")
        assertEquals(true, cuts(Items.ABYSSAL_WHIP_4151, Items.RUNE_SCIMITAR_1333), "a scimitar beside a whip")
        assertEquals(false, cuts(null), "bare hands")
        assertEquals(false, cuts(Items.ABYSSAL_WHIP_4151), "a whip")
        assertEquals(false, cuts(Items.RUNE_MACE_1432), "a mace")
    }
}
