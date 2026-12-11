package content

import TestUtils
import content.quest.sheepherder.HerderSheepNPC
import content.quest.sheepherder.SheepHerder
import content.quest.sheepherder.SheepHerding
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Sheep Herder: the quest helper's herding answer (where to Prod from, the feed in the pen, the bones to burn). */
class SheepHerderTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test
    fun a_sheep_is_prodded_from_the_side_away_from_the_gate() {
        // the red flock, south-east of the gate (2593,3362): the longer way is north, so the player stands south of it
        assertEquals(Location.create(2610, 3343, 0), SheepHerding.prodFrom(Location.create(2610, 3344, 0)) { true })
        // that tile blocked: the other way, from the east
        assertEquals(Location.create(2611, 3344, 0), SheepHerding.prodFrom(Location.create(2610, 3344, 0)) { it.y != 3343 })
        assertEquals(Location.create(2558, 3388, 0), SheepHerding.prodFrom(Location.create(2559, 3388, 0)) { it.y == 3388 }) // the blue flock, far west: from the west
    }

    @Test
    fun the_helper_prods_then_feeds_in_the_pen_then_burns_the_bones() {
        TestUtils.getMockPlayer("herder").use { p ->
            p.location = Location.create(2600, 3366, 0)
            val out = HerderSheepNPC(SheepHerder.RED_FLOCK, Location.create(2612, 3366, 0)).also { it.isRespawn = false; it.init() }
            val prod = SheepHerding.move(p, "red")!!
            assertEquals(mapOf("option" to "Prod"), prod["action"])
            assertEquals(2613, (prod["target"] as Map<*, *>)["x"])
            assertEquals(true, (prod["target"] as Map<*, *>)["exact"])
            out.clear()
            val penned = HerderSheepNPC(SheepHerder.RED_FLOCK, Location.create(2600, 3360, 0)).also { it.isRespawn = false; it.init() }
            assertEquals(mapOf("use" to SheepHerder.POISON.name), SheepHerding.move(p, "red")!!["action"])
            p.inventory.add(Item(SheepHerder.RED_SHEEP_BONES.id))
            assertEquals("Incinerator", (SheepHerding.move(p, "red")!!["action"] as Map<*, *>)["on"])
            penned.clear()
        }
    }
}
