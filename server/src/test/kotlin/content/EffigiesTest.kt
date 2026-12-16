package content

import TestUtils
import content.activity.effigies.Effigies
import content.item.LampPlugin
import core.api.setAttribute
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Ancient effigies: the four stages' levels and experience, the dragonkin lamp, and Historian Minas's swap. */
class EffigiesTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private fun level(p: Player, skill: Int, level: Int) { p.skills.setStaticLevel(skill, level); p.skills.setLevel(skill, level) }

    /** Holds [id] and craves Crafting or Agility (pair 1). */
    private fun holding(p: Player, id: Int): Item {
        setAttribute(p, Effigies.PAIR, 1)
        p.inventory.clear(); p.inventory.add(Item(id))
        return p.inventory.get(0)
    }

    @Test fun theEffigiesAreThe2010ObjsWithInvestigate() {
        val names = listOf("Starved ancient effigy", "Nourished ancient effigy", "Sated ancient effigy", "Gorged ancient effigy")
        Effigies.STAGES.forEachIndexed { i, id ->
            val d = ItemDefinition.forId(id)
            assertEquals(names[i], d.name)
            assertTrue(d.hasAction("investigate"), "${d.name}: ${d.inventoryOptions.toList()}")
        }
        assertEquals("Dragonkin lamp", ItemDefinition.forId(Effigies.DRAGONKIN_LAMP).name)
        assertTrue(ItemDefinition.forId(Effigies.DRAGONKIN_LAMP).hasAction("rub"))
    }

    @Test fun eachStageNeedsItsLevelAndGivesItsExperience() {
        TestUtils.getMockPlayer("effigy-stages").use { p ->
            level(p, Skills.CRAFTING, 90)
            assertFalse(Effigies.nourish(p, holding(p, Effigies.STARVED), Skills.CRAFTING))
            assertEquals(Effigies.STARVED, p.inventory.get(0).id)
            level(p, Skills.CRAFTING, 91)
            assertFalse(Effigies.nourish(p, holding(p, Effigies.STARVED), Skills.FISHING)) // not a skill it craves
            val before = p.skills.getExperience(Skills.CRAFTING)
            assertTrue(Effigies.nourish(p, holding(p, Effigies.STARVED), Skills.CRAFTING))
            assertEquals(Effigies.NOURISHED, p.inventory.get(0).id)
            assertEquals(15000.0, p.skills.getExperience(Skills.CRAFTING) - before, 0.01)
            assertTrue(Effigies.pair(p) !== Effigies.PAIRS[1], "a nourished effigy craves another pair")

            level(p, Skills.AGILITY, 97)
            val agility = p.skills.getExperience(Skills.AGILITY)
            assertTrue(Effigies.nourish(p, holding(p, Effigies.GORGED), Skills.AGILITY))
            assertEquals(Effigies.DRAGONKIN_LAMP, p.inventory.get(0).id)
            assertEquals(30000.0, p.skills.getExperience(Skills.AGILITY) - agility, 0.01)
        }
    }

    @Test fun theDragonkinLampGivesTheWikisFormula() {
        TestUtils.getMockPlayer("effigy-lamp").use { p ->
            level(p, Skills.PRAYER, 60)
            p.inventory.clear(); p.inventory.add(Item(Effigies.DRAGONKIN_LAMP))
            setAttribute(p, "lamp", p.inventory.get(0))
            val before = p.skills.getExperience(Skills.PRAYER)
            LampPlugin().handleSelectionCallback(Skills.PRAYER, p)
            assertEquals(10740.0, p.skills.getExperience(Skills.PRAYER) - before, 0.01) // the wiki's worked example
            assertFalse(p.inventory.containsItem(Item(Effigies.DRAGONKIN_LAMP)))
        }
    }

    @Test fun minasTakesTheFirstEffigyForAnAntiqueLamp() {
        TestUtils.getMockPlayer("effigy-minas").use { p ->
            p.inventory.clear(); p.inventory.add(Item(Effigies.SATED)); p.inventory.add(Item(Effigies.STARVED))
            assertTrue(Effigies.donate(p))
            assertFalse(p.inventory.containsItem(Item(Effigies.SATED)))
            assertTrue(p.inventory.containsItem(Item(Effigies.STARVED)))
            assertTrue(p.inventory.containsItem(Item(Effigies.ANTIQUE_LAMP)))
        }
    }

    /** The 2012 wiki's droppers: the Polypore Dungeon's creatures (each with its neem-oiled twin) and the three strykewyrms; and the 2014 wiki's Kalphite King, in each stance. */
    @Test fun thePolyporeCreaturesStrykewyrmsAndTheKingDropStarvedEffigies() {
        val droppers = intArrayOf(12988, 12989, 13000, 13001, 12990, 12991, 12994, 12995, 12996, 12997, 12998, 12999, 8971, 8973, 8975, 8800, 8801, 8802)
        val missing = droppers.filter { id -> NPCDefinition.forId(id).dropTables?.table?.none { it.id == Effigies.STARVED } != false }
        assertEquals(emptyList<Int>(), missing)
    }
}
