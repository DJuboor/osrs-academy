package tests

import TestUtils
import content.skill.magic.SpellUtils
import content.skill.runecrafting.Altar
import content.skill.runecrafting.CombinationRune
import content.skill.runecrafting.RuneCraftPulse
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.skill.slayer.RunePouchSpells
import content.skill.slayer.SlayerRewards
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Mist, dust, mud, smoke, steam and lava runes: binding them, casting with them, where they drop. */
class CombinationRunesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val player = TestUtils.getMockPlayer("comborunes")

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.equipment.clear()
        player.removeAttribute("academy:slayer-rewards")
        player.removeAttribute("spell:imbue")
        player.skills.setStaticLevel(Skills.RUNECRAFTING, 50)
    }

    /** Uses a water talisman on the air altar carrying 26 pure essence and 26 water runes; the mist runes made. */
    private fun craftMist(p: Player = player): Int {
        p.inventory.clear()
        p.inventory.add(Item(Items.WATER_TALISMAN_1444), Item(Items.WATER_RUNE_555, 26))
        repeat(26) { p.inventory.add(Item(Items.PURE_ESSENCE_7936)) }
        val pulse = RuneCraftPulse(p, Item(Items.WATER_TALISMAN_1444), Altar.AIR, true, CombinationRune.MIST)
        assertTrue(pulse.checkRequirements())
        pulse.reward()
        assertEquals(0, p.inventory.getAmount(Items.PURE_ESSENCE_7936), "the essence is used either way")
        assertEquals(0, p.inventory.getAmount(Items.WATER_RUNE_555), "the water runes are used either way")
        assertEquals(0, p.inventory.getAmount(Items.WATER_TALISMAN_1444), "the talisman is used")
        return p.inventory.getAmount(Items.MIST_RUNE_4695)
    }

    @Test fun mistRunesAtTheAirAltarBindHalfWithoutABindingNecklace() {
        val made = (1..10).sumOf { craftMist() } // 260 essence: 130 expected, sd 8
        assertTrue(made in 95..165, "about half bind: $made of 260")
    }

    @Test fun aBindingNecklaceBindsEveryRuneAndSpendsACharge() {
        player.equipment.replace(Item(Items.BINDING_NECKLACE_5521), EquipmentContainer.SLOT_AMULET)
        val xp = player.skills.getExperience(Skills.RUNECRAFTING)
        assertEquals(26, craftMist())
        assertEquals(999, player.equipment.get(EquipmentContainer.SLOT_AMULET).charge, "one charge spent")
        assertTrue(player.skills.getExperience(Skills.RUNECRAFTING) > xp)
        repeat(RuneCraftPulse.BINDING_CHARGES - 1) { assertEquals(26, craftMist()) }
        assertNull(player.equipment.get(EquipmentContainer.SLOT_AMULET), "it crumbles after its 15th craft")
    }

    @Test fun magicImbueBindsEveryRuneWithoutSpendingTheTalisman() {
        player.setAttribute("spell:imbue", core.game.world.GameWorld.ticks + 20)
        player.inventory.add(Item(Items.EARTH_RUNE_557, 20))
        repeat(20) { player.inventory.add(Item(Items.PURE_ESSENCE_7936)) }
        val pulse = RuneCraftPulse(player, Item(Items.EARTH_RUNE_557), Altar.AIR, true, CombinationRune.forAltar(Altar.AIR, Item(Items.EARTH_RUNE_557)))
        assertTrue(pulse.checkRequirements(), "no earth talisman needed")
        pulse.reward()
        assertEquals(20, player.inventory.getAmount(Items.DUST_RUNE_4696))
    }

    @Test fun xpPerRuneIsLowerAtTheLowerAltar() {
        assertEquals(8.0, CombinationRune.MIST.getExperience(Altar.AIR))
        assertEquals(8.5, CombinationRune.MIST.getExperience(Altar.WATER))
        assertEquals(10.0, CombinationRune.LAVA.getExperience(Altar.EARTH))
        assertEquals(10.5, CombinationRune.LAVA.getExperience(Altar.FIRE))
    }

    @Test fun aMistRuneCastsAsAirOrWater() {
        player.inventory.add(Item(Items.MIST_RUNE_4695, 2), Item(Items.MIND_RUNE_558, 2))
        assertNull(SpellUtils.hasRunes(player, arrayOf(Item(Items.AIR_RUNE_556, 1), Item(Items.MIND_RUNE_558, 1))), "wind strike")
        assertNull(SpellUtils.hasRunes(player, arrayOf(Item(Items.WATER_RUNE_555, 1), Item(Items.AIR_RUNE_556, 1), Item(Items.MIND_RUNE_558, 1))), "water strike")
        RunePouchSpells.remove(player, player.getAttribute("spell:runes", ArrayList<Item>()))
        assertEquals(1, player.inventory.getAmount(Items.MIST_RUNE_4695), "one mist rune pays the water and the air")
        assertTrue(SpellUtils.hasRunes(player, arrayOf(Item(Items.EARTH_RUNE_557, 1))) != null, "not earth")
    }

    @Test fun aMudBattlestaffCoversWaterAndEarth() {
        player.equipment.replace(Item(Items.MUD_BATTLESTAFF_6562), EquipmentContainer.SLOT_WEAPON)
        player.inventory.add(Item(Items.NATURE_RUNE_561, 1))
        assertNull(SpellUtils.hasRunes(player, arrayOf(Item(Items.WATER_RUNE_555, 5), Item(Items.EARTH_RUNE_557, 5), Item(Items.NATURE_RUNE_561, 1))))
        assertEquals(listOf(Items.NATURE_RUNE_561), player.getAttribute("spell:runes", ArrayList<Item>()).filter { it.amount > 0 }.map { it.id })
    }

    @Test fun dustDevilsDropDustRunes() {
        val drop = NPCDefinition.forId(NPCs.DUST_DEVIL_1624).dropTables.table.first { it.id == Items.DUST_RUNE_4696 }
        assertEquals(200, drop.minAmt)
        assertEquals(200, drop.maxAmt)
    }

    @Test fun theRunePouchTakesThemAndTheyTrade() {
        val pouch = SlayerRewards.of(player).pouch
        for (rune in CombinationRune.values()) {
            assertEquals(10, pouch.add(rune.rune.id, 10).also { pouch.take(rune.rune.id, 10) }, rune.name)
            val def = ItemDefinition.forId(rune.rune.id)
            assertTrue(def.isTradeable && def.value in 1..1000, "${rune.name} trades at a rune's value: ${def.value}")
        }
    }
}
