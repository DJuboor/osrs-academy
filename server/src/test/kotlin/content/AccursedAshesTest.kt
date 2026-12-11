package content

import TestUtils
import content.area.phas.PhasmatysZone
import content.skill.prayer.BoneBuryListener
import content.skill.prayer.PrayerUrns
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Accursed ashes' 2011 uses: the Ectofuntus, and the prayer urns made, readied, filled from drops and teleported. */
class AccursedAshesTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private fun level(p: Player, skill: Int, level: Int) { p.skills.setStaticLevel(skill, level); p.skills.setLevel(skill, level) }
    private fun prayerXp(p: Player) = p.skills.getExperience(Skills.PRAYER)

    @Test fun theUrnsAreThe2011Objs() {
        assertEquals("Accursed urn (unf)", ItemDefinition.forId(PrayerUrns.ACCURSED.unf).name)
        assertEquals("Accursed urn (full)", ItemDefinition.forId(PrayerUrns.ACCURSED.full).name)
        assertTrue(ItemDefinition.forId(PrayerUrns.ACCURSED.full).hasAction("teleport urn"))
        assertEquals("Infernal urn (nr)", ItemDefinition.forId(PrayerUrns.INFERNAL.nr).name)
        assertEquals("Infernal urn (r)", ItemDefinition.forId(PrayerUrns.INFERNAL.r).name)
        assertTrue(ItemDefinition.forId(PrayerUrns.ACCURSED.nr).isTradeable, "a fired urn without its rune trades")
        assertFalse(ItemDefinition.forId(PrayerUrns.ACCURSED.r).isTradeable)
    }

    @Test fun theEctofuntusTakesAshesUngroundForFourTimesTheirExperience() {
        TestUtils.getMockPlayer("ashes-ecto").use { p ->
            p.inventory.clear(); p.inventory.add(Item(BoneBuryListener.ACCURSED_ASHES), Item(4286))
            val before = prayerXp(p)
            PhasmatysZone.worship(p)
            assertEquals(50.0, prayerXp(p) - before, 0.01)
            assertTrue(p.inventory.containsItem(Item(Items.BUCKET_1925)))
            assertFalse(p.inventory.containsItem(Item(BoneBuryListener.ACCURSED_ASHES)))
        }
    }

    @Test fun aHouseAltarTakesAshesAsItTakesBones() {
        val altar = content.skill.construction.BoneOfferPlugin()
        assertTrue(altar.nodeAllowed(Items.DRAGON_BONES_536))
        assertTrue(altar.nodeAllowed(BoneBuryListener.ACCURSED_ASHES))
    }

    @Test fun anUrnIsFormedFiredReadiedFilledAndTeleported() {
        TestUtils.getMockPlayer("ashes-urn").use { p ->
            p.inventory.clear(); p.inventory.add(Item(Items.SOFT_CLAY_1761, 2), Item(Items.AIR_RUNE_556))
            level(p, Skills.CRAFTING, 25)
            assertFalse(PrayerUrns.form(p, PrayerUrns.ACCURSED))
            level(p, Skills.CRAFTING, 26)
            assertTrue(PrayerUrns.form(p, PrayerUrns.ACCURSED))
            assertTrue(PrayerUrns.fire(p, PrayerUrns.ACCURSED))
            assertTrue(PrayerUrns.rune(p, PrayerUrns.ACCURSED))
            assertTrue(p.inventory.containsItem(Item(PrayerUrns.ACCURSED.r)))

            val before = prayerXp(p)
            repeat(24) { assertTrue(PrayerUrns.fill(p, Item(BoneBuryListener.ACCURSED_ASHES))) }
            assertTrue(p.inventory.containsItem(Item(PrayerUrns.ACCURSED.filling)))
            assertTrue(PrayerUrns.fill(p, Item(BoneBuryListener.ACCURSED_ASHES))) // the 25th fills it
            assertTrue(p.inventory.containsItem(Item(PrayerUrns.ACCURSED.full)))
            assertEquals(before, prayerXp(p), 0.01) // the ashes' experience waits in the urn
            assertFalse(PrayerUrns.fill(p, Item(BoneBuryListener.ACCURSED_ASHES)), "a full urn takes no more; the ashes drop")

            assertTrue(PrayerUrns.teleport(p, p.inventory.get(p.inventory.getSlot(Item(PrayerUrns.ACCURSED.full)))))
            assertEquals(375.0, prayerXp(p) - before, 0.01) // 25 ashes' 12.5 and a fifth more
            assertFalse(p.inventory.containsItem(Item(PrayerUrns.ACCURSED.full)))
        }
    }

    @Test fun withNoUrnTheAshesDrop() {
        TestUtils.getMockPlayer("ashes-none").use { p ->
            p.inventory.clear()
            assertFalse(PrayerUrns.fill(p, Item(BoneBuryListener.ACCURSED_ASHES)))
            p.inventory.add(Item(PrayerUrns.INFERNAL.nr)) // no rune yet
            assertFalse(PrayerUrns.fill(p, Item(BoneBuryListener.ACCURSED_ASHES)))
        }
    }
}
