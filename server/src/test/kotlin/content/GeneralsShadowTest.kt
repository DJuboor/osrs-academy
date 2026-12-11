package content

import TestUtils
import content.quest.generalsshadow.BouncerCavern
import content.quest.generalsshadow.GeneralsShadow
import core.api.getAttribute
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The General's Shadow: who will talk to the player, the four scouts, the crack's key and the reward. */
class GeneralsShadowTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test
    fun only_the_full_ghostly_robes_and_an_amulet_reach_the_shadow_realm() {
        TestUtils.getMockPlayer("gs-robes").use { p ->
            // add(item, false, false) wears each piece in its own slot; plain add() fills slots from 0
            p.equipment.add(Item(Items.GHOSTSPEAK_AMULET_552), false, false)
            assertTrue(GeneralsShadow.ghostspeak(p))
            for (id in intArrayOf(Items.GHOSTLY_HOOD_6109, Items.GHOSTLY_ROBE_6107, Items.GHOSTLY_ROBE_6108, Items.GHOSTLY_GLOVES_6110, Items.GHOSTLY_CLOAK_6111)) p.equipment.add(Item(id), false, false)
            assertFalse(GeneralsShadow.robes(p)) // no boots yet
            p.equipment.add(Item(Items.GHOSTLY_BOOTS_6106), false, false)
            assertTrue(GeneralsShadow.robes(p))
        }
    }

    @Test
    fun the_fourth_scout_sends_the_player_back_to_khazard() {
        TestUtils.getMockPlayer("gs-scouts").use { p ->
            GeneralsShadow.setStage(p, GeneralsShadow.SCOUTING)
            for (scout in 0 until 3) GeneralsShadow.deliver(p, scout)
            assertEquals(GeneralsShadow.SCOUTING, GeneralsShadow.stage(p))
            GeneralsShadow.deliver(p, GeneralsShadow.JUNGLE) // the same scout twice still counts once
            assertEquals(3, GeneralsShadow.foundCount(p))
            assertEquals(4, GeneralsShadow.deliver(p, GeneralsShadow.DESERT))
            assertEquals(GeneralsShadow.ALL_SCOUTS, GeneralsShadow.stage(p))
        }
    }

    @Test
    fun the_crack_stays_shut_without_the_severed_leg() {
        TestUtils.getMockPlayer("gs-crack").use { p ->
            GeneralsShadow.setStage(p, GeneralsShadow.GOT_LEG)
            p.location = BouncerCavern.OUTSIDE
            BouncerCavern.crack(p)
            TestUtils.advanceTicks(8, false)
            assertNull(getAttribute<Location?>(p, BouncerCavern.ATTR_BASE, null))
            assertEquals(BouncerCavern.OUTSIDE, p.location)
        }
    }

    @Test
    fun beating_bouncer_gives_the_shadow_sword_and_slayer_experience_once() {
        TestUtils.getMockPlayer("gs-reward").use { p ->
            GeneralsShadow.setStage(p, GeneralsShadow.GOT_LEG)
            val before = p.skills.getExperience(Skills.SLAYER)
            GeneralsShadow.complete(p)
            GeneralsShadow.complete(p)
            assertEquals(GeneralsShadow.COMPLETE, GeneralsShadow.stage(p))
            assertEquals(1, p.inventory.getAmount(GeneralsShadow.SHADOW_SWORD))
            assertTrue(p.skills.getExperience(Skills.SLAYER) > before)
            assertTrue(GeneralsShadow.hasSword(p))
        }
    }
}
