package tests

import TestUtils
import content.skill.magic.AncientTeleportPlugin
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's Barrows Teleport in the Ancient Magicks book, on the button the academy client adds. */
class BarrowsTeleportTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            AncientTeleportPlugin().newInstance(null)
        }
    }

    @Test fun castWithLevelAndRunesLandsByTheMoundsAndTakesTheRunes() {
        val landing = AncientTeleportPlugin.BARROWS
        for (dy in 0..2) { // the teleport lands up to two tiles north of it
            assertTrue(RegionManager.isTeleportPermitted(landing.transform(0, dy, 0)) && !RegionManager.isClipped(landing.transform(0, dy, 0)), "walkable at +$dy")
        }
        TestUtils.getMockPlayer("barrows-tele").use { p ->
            p.location = Location.create(3222, 3218, 0)
            p.spellBookManager.setSpellBook(SpellBook.ANCIENT)
            p.skills.setStaticLevel(Skills.MAGIC, 83)
            p.skills.setLevel(Skills.MAGIC, 83)
            p.inventory.add(Item(Items.BLOOD_RUNE_565, 1), Item(Items.LAW_RUNE_563, 2), Item(Items.SOUL_RUNE_566, 2))

            assertTrue(MagicSpell.castSpell(p, SpellBook.ANCIENT, AncientTeleportPlugin.BARROWS_BUTTON, p))
            TestUtils.advanceTicks(10, false)

            assertEquals(landing.x, p.location.x)
            assertTrue(p.location.y - landing.y in 0..2, "landed at ${p.location}")
            assertEquals(0, p.inventory.itemCount(), "the runes are used")
        }
    }
}
