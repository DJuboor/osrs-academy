package content

import TestUtils
import content.quest.sheepherder.HerderSheepNPC
import content.quest.sheepherder.SheepHerder
import content.quest.sheepherder.SheepHerding
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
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

    /** A Prod sends the sheep the way the player faces, short of a fence; a stuck one (or one prodded from its own tile)
     *  is nudged to a free tile beside it, never left where it was. */
    @Test
    fun a_prod_pushes_the_sheep_away_and_never_does_nothing() {
        val sheep = Location.create(2610, 3344, 0)
        assertEquals(Location.create(2610, 3348, 0), SheepHerding.pushed(sheep, Location.create(2610, 3343, 0), 4) { _, _ -> true })
        assertEquals(Location.create(2606, 3344, 0), SheepHerding.pushed(sheep, Location.create(2611, 3344, 0), 4) { _, _ -> true })
        assertEquals(Location.create(2610, 3346, 0), SheepHerding.pushed(sheep, Location.create(2610, 3343, 0), 4) { _, to -> to.y < 3347 }, "short of the fence")
        val stuck = SheepHerding.pushed(sheep, Location.create(2610, 3343, 0), 4) { _, to -> to.y == sheep.y }
        assertEquals(1, stuck.getDistance(sheep).toInt(), "nudged beside: $stuck")
        assertEquals(sheep.y, stuck.y)
        assertEquals(1, SheepHerding.pushed(sheep, sheep, 4) { _, _ -> true }.getDistance(sheep).toInt(), "prodded from its own tile")
    }

    /** On the map: prodded from the south, the red flock's sheep goes north and stands there for the next Prod. */
    @Test
    fun a_prodded_sheep_moves_and_waits_for_the_next_prod() {
        TestUtils.getMockPlayer("prodder").use { p ->
            p.location = Location.create(2610, 3343, 0)
            p.equipment.replace(Item(SheepHerder.CATTLE_PROD.id), 3)
            val sheep = HerderSheepNPC(SheepHerder.RED_FLOCK, Location.create(2610, 3344, 0)).also { it.isRespawn = false; it.init() }
            try {
                content.quest.sheepherder.ProdActionHandler().handleProd(p, sheep)
                TestUtils.advanceTicks(12, false)
                assertEquals(2610, sheep.location.x)
                assertTrue(sheep.location.y > 3344, "pushed north: ${sheep.location}")
                val at = sheep.location
                TestUtils.advanceTicks(30, false)
                assertEquals(at, sheep.location, "it waits where it was sent")
            } finally { sheep.clear() }
        }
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

    // the player on the sheep's own tile prodded it nowhere: the push had no direction
    @Test
    fun a_sheep_under_the_player_is_pushed_the_way_they_face() {
        TestUtils.getMockPlayer("herder-under").use { p ->
            p.location = Location.create(2610, 3343, 0)
            p.equipment.replace(Item(SheepHerder.CATTLE_PROD.id), core.game.container.impl.EquipmentContainer.SLOT_WEAPON)
            p.direction = core.game.world.map.Direction.NORTH
            val sheep = HerderSheepNPC(SheepHerder.RED_FLOCK, Location.create(2610, 3343, 0)).also { it.isRespawn = false; it.init() }
            content.quest.sheepherder.ProdActionHandler().handleProd(p, sheep)
            TestUtils.advanceTicks(8, false)
            assertTrue(sheep.location.y > 3343, "the sheep stayed at ${sheep.location}")
            sheep.clear()
        }
    }

    // a straight line west from the red field meets its fence: the helper's prods walk the sheep round to the gate
    @Test
    fun the_helpers_prods_take_a_red_sheep_from_its_field_to_the_gate() {
        var at = Location.create(2610, 3344, 0)
        repeat(40) {
            if (at.withinMaxnormDistance(SheepHerding.GATE, 2)) return
            val stand = SheepHerding.prodFrom(at, SheepHerding.toward(at)) ?: error("nowhere to stand at $at")
            val push = at.transform((at.x - stand.x) * 4, (at.y - stand.y) * 4, 0)
            val walk = core.game.world.map.path.Pathfinder.find(at, push).points.toList()
            at = walk.lastOrNull()?.let { Location.create(it.x, it.y, 0) } ?: error("stuck at $at, pushed to $push")
        }
        assertTrue(at.withinMaxnormDistance(SheepHerding.GATE, 2), "after 40 prods the sheep is at $at")
    }
}
