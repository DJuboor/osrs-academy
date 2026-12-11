package content

import TestUtils
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.Scenery

/** Waterfall Quest's rope to the rock changes the world for everyone; it must put the river back however the crossing ends. */
class WaterfallScriptsTest {
    companion object { init { TestUtils.preTestSetup(); content.quest.waterfall.WaterfallListeners().also { it.defineListeners(); it.defineDestinationOverrides() } } }

    private val rock = Location(2512, 3468, 0)

    /** The type-10 object on each tile from the rock to the island's edge. */
    private fun river() = (3468..3475).map { y -> RegionManager.getObject(2512, y, 0, -1, 10)?.id }

    private fun throwRope(name: String) = TestUtils.getMockPlayer(name).also { p ->
        p.location = Location(2512, 3476, 0)
        p.inventory.add(Item(Items.ROPE_954))
        val target = RegionManager.getObject(rock.x, rock.y, 0, -1, 10)!!
        assertTrue(InteractionListeners.run(p.inventory[0], target, IntType.SCENERY, p), "the rope goes on ${target.id}")
    }

    // the pebble was given before the key was taken: a full pack dropped it on the floor without a word
    @Test fun golriesPebbleTakesTheKeysSlotInAFullPack() {
        TestUtils.getMockPlayer("golrie-pebble").use { p ->
            p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.A_KEY_293))
            p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.BRONZE_DAGGER_1205, 27))
            org.junit.jupiter.api.Assertions.assertTrue(content.quest.waterfall.GolrieDialogue.takePebble(p))
            org.junit.jupiter.api.Assertions.assertTrue(p.inventory.contains(org.rs09.consts.Items.GLARIALS_PEBBLE_294, 1))
        }
    }

    @Test fun aCrossingPutsTheRiverBack() {
        Region.load(RegionManager.forId(rock.regionId))
        val before = river()
        assertEquals(Scenery.ROCK_1996, before[0])
        throwRope("waterfall-rope").use {
            for (t in 1..6) if (river()[0] != Scenery.ROCK_1997) TestUtils.advanceTicks(1, false)
            assertEquals(Scenery.ROCK_1997, river()[0], "the rope is tied to the rock; the player is at ${it.location}")
            assertEquals(List(7) { Scenery.ROPE_1998 }, river().drop(1), "the rope spans the water")
            TestUtils.advanceTicks(12, false)
            assertEquals(before, river())
        }
    }

    @Test fun aCrossingCutShortOrTwoAtOnceStillPutTheRiverBack() {
        Region.load(RegionManager.forId(rock.regionId))
        val before = river()
        throwRope("waterfall-first").use { first ->
            TestUtils.advanceTicks(3, false)
            throwRope("waterfall-second").use {
                first.relog()
                TestUtils.advanceTicks(20, false)
                assertEquals(before, river())
            }
        }
    }
}
