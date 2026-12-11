package content

import TestUtils
import content.skill.farming.Plantable
import content.skill.herblore.FinishedPotion
import content.skill.herblore.Herbs
import content.skill.herblore.PrayerRenewal
import content.skill.herblore.UnfinishedPotion
import content.skill.thieving.Pickpockets
import core.api.getTimer
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** September 2011's fellstalk and morchella line: the 699 objs, the patches' looks, the recipes and prayer renewal. */
class FellstalkTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun theObjsAreThe2011Ones() {
        assertEquals("Fellstalk seed", ItemDefinition.forId(Plantable.FELLSTALK_SEED.itemID).name)
        assertEquals("Grimy fellstalk", ItemDefinition.forId(Plantable.FELLSTALK_SEED.harvestItem).name)
        assertEquals("Morchella mushroom", ItemDefinition.forId(Plantable.MORCHELLA_MUSHROOM_SPORE.harvestItem).name)
        assertEquals("Prayer renewal (3)", ItemDefinition.forId(FinishedPotion.PRAYER_RENEWAL.potion.id).name)
        assertTrue(ItemDefinition.forId(PrayerRenewal.DOSES[0]).isTradeable)
    }

    @Test fun thePatchesShowFellstalkAndMorchella() {
        for (patch in intArrayOf(8150, 8151, 8152, 8153, 18816)) {
            val kids = SceneryDefinition.forId(patch).childrenIds
            val grown = SceneryDefinition.forId(kids[Plantable.FELLSTALK_SEED.value + 4])
            assertEquals("Herbs", grown.name, "patch $patch")
            assertTrue(grown.hasAction("pick"), "patch $patch")
            assertFalse(SceneryDefinition.forId(kids[Plantable.FELLSTALK_SEED.value]).hasAction("pick"))
        }
        val mushrooms = SceneryDefinition.forId(8337).childrenIds
        assertEquals("Morchella mushrooms", SceneryDefinition.forId(mushrooms[26]).name)
        assertTrue(SceneryDefinition.forId(mushrooms[32]).hasAction("pick")) // grown after six stages
        assertEquals("Dead morchella mushrooms", SceneryDefinition.forId(mushrooms[50]).name)
    }

    @Test fun theRecipesAreTheWikis() {
        assertEquals(91, Plantable.FELLSTALK_SEED.requiredLevel)
        assertEquals(74, Plantable.MORCHELLA_MUSHROOM_SPORE.requiredLevel)
        assertEquals(91, Herbs.FELLSTALK.level)
        assertEquals(16.8, Herbs.FELLSTALK.experience, 0.001)
        assertEquals(Herbs.FELLSTALK.product.id, UnfinishedPotion.FELLSTALK.ingredient.id)
        assertEquals(UnfinishedPotion.FELLSTALK.potion.id, FinishedPotion.PRAYER_RENEWAL.unfinished.id)
        assertEquals(Plantable.MORCHELLA_MUSHROOM_SPORE.harvestItem, FinishedPotion.PRAYER_RENEWAL.ingredient.id)
        assertEquals(94, FinishedPotion.PRAYER_RENEWAL.level)
        assertEquals(190.0, FinishedPotion.PRAYER_RENEWAL.experience, 0.001)
        val farmer = Pickpockets.MASTER_FARMER.table.map { it.id }
        assertTrue(Plantable.FELLSTALK_SEED.itemID in farmer && Plantable.MORCHELLA_MUSHROOM_SPORE.itemID in farmer)
    }

    @Test fun aDoseRestoresSlowlyAndAnotherStartsTheTimeAgain() {
        TestUtils.getMockPlayer("renewal").use { p ->
            p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.setLevel(Skills.PRAYER, 99)
            p.skills.prayerPoints = 0.0
            PrayerRenewal.Effect().activate(p)
            val timer = getTimer(p, PrayerRenewal.ID)
            assertNotNull(timer)
            repeat(PrayerRenewal.TICKS / 2) { timer!!.run(p) }
            assertEquals(25.8, p.skills.prayerPoints, 0.01) // half of (99 x 4 + 120) / 10
            PrayerRenewal.Effect().activate(p)
            val again = getTimer(p, PrayerRenewal.ID)!!
            var ticks = 0
            while (again.run(p)) ticks++
            assertEquals(PrayerRenewal.TICKS - 1, ticks)
            assertEquals(25.8 + 51.6, p.skills.prayerPoints, 0.01)
        }
    }
}
