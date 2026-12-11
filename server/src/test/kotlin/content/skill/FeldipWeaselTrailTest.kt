package content.skill

import TestUtils
import content.skill.hunter.FeldipWeaselTracking
import content.skill.hunter.TrailDefinition
import core.api.getVarbit
import core.cache.def.impl.SceneryDefinition
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * The Feldip weasel hunt as the map has it: each trail's footprints (locs 19595-19639, ground decoration on the trail's
 * varbit, which the client draws and the server's own map leaves out) run between the trail's two ends, and a trail
 * laid from a burrow is followed plant by plant to the bush, whose weasel is caught.
 */
class FeldipWeaselTrailTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
        const val BURROW_WEST = 19594
        const val BURROW_EAST = 19593
        const val BUSH = 19427
        val PLANTS = 19403..19417
        val FOOTPRINTS = 19595..19639
    }

    private val tracker = FeldipWeaselTracking().also { it.newInstance(null) }
    private val varbits = (tracker.initialMap.values.flatten() + tracker.linkingTrails).map { it.varbit }.toSet()

    /** The footprints the map places on the trail's varbit, as (tile, loc): every loc of the hunt's map square kept. */
    private fun footprints(): Map<Int, List<Pair<Location, Int>>> {
        Region.load(RegionManager.forId(Location.create(2525, 2889, 0).regionId), true)
        val out = HashMap<Int, MutableList<Pair<Location, Int>>>()
        for (x in 2512..2563) for (y in 2876..2895) {
            val loc = RegionManager.getObject(x, y, 0, -1, 22) ?: continue
            if (loc.id !in FOOTPRINTS) continue
            out.getOrPut(SceneryDefinition.forId(loc.id).configFileId) { ArrayList() } += loc.location to loc.id
        }
        return out
    }

    private fun near(a: Location, b: Location) = maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y)) <= 2

    /** The one of [ids] on the tile (a tile can hold footprints as well). */
    private fun at(l: Location, ids: Iterable<Int>): Scenery? = ids.firstNotNullOfOrNull { RegionManager.getObject(l.x, l.y, l.z, it) }

    @Test fun everyTrailsFootprintsRunBetweenItsEnds() {
        val prints = footprints()
        Assertions.assertEquals(varbits, prints.keys, "the varbits the map's footprints carry")
        for (trail in tracker.initialMap.values.flatten() + tracker.linkingTrails) {
            val tiles = prints.getValue(trail.varbit).map { it.first }
            Assertions.assertTrue(tiles.any { near(it, trail.startLocation) }, "trail ${trail.varbit}'s footprints reach ${trail.startLocation}")
            Assertions.assertTrue(tiles.any { near(it, trail.endLocation) }, "trail ${trail.varbit}'s footprints reach ${trail.endLocation}")
        }
        // the values the server sets (4, or 5 walked the other way) pick a print each footprint loc draws
        for (id in FOOTPRINTS) for (value in 4..5)
            Assertions.assertNotEquals(-1, SceneryDefinition.forId(id).childrenIds[value], "loc $id draws at $value")
    }

    @Test fun aTrailIsFollowedFromTheBurrowToTheCatch() {
        val player = TestUtils.getMockPlayer("weaseltracker")
        player.skills.setStaticLevel(Skills.HUNTER, 7)
        player.skills.setLevel(Skills.HUNTER, 7)
        footprints()
        for (burrowAt in listOf(Location.create(2525, 2889, 0), Location.create(2554, 2882, 0))) repeat(15) {
            player.inventory.clear()
            player.inventory.add(Item(Items.NOOSE_WAND_10150))
            val burrow = at(burrowAt, listOf(BURROW_WEST, BURROW_EAST))
            Assertions.assertNotNull(burrow, "a burrow at $burrowAt")
            burrow!!
            tracker.handle(player, burrow, "inspect")
            val trail = player.getAttribute(tracker.attribute, ArrayList<TrailDefinition>())
            if (trail.isEmpty()) return@repeat // no trail laid this time: the player inspects again
            fun shown(upTo: Int) = varbits.forEach { v ->
                val leg = trail.withIndex().firstOrNull { (i, t) -> i <= upTo && t.varbit == v }?.value
                Assertions.assertEquals(if (leg == null) 0 else 4 or if (leg.inverted) 1 else 0, getVarbit(player, v), "varbit $v after step $upTo of $trail")
            }
            shown(0)
            for (i in 1 until trail.size) {
                val plant = at(trail[i].triggerObjectLocation, PLANTS + BUSH)
                Assertions.assertNotNull(plant, "a plant or bush beside trail ${trail[i].varbit} at ${trail[i].triggerObjectLocation}")
                plant!!
                Assertions.assertSame(tracker, plant.definition.handlers["option:" + if (plant.id == BUSH) "search" else "inspect"])
                tracker.handle(player, plant, if (plant.id == BUSH) "search" else "inspect")
                Assertions.assertEquals(i, player.getAttribute(tracker.indexAttribute, 0), "step $i of $trail")
                shown(i)
            }
            val bush = at(trail.last().endLocation, listOf(BUSH))
            Assertions.assertNotNull(bush, "the trail ends in a bush at ${trail.last().endLocation}")
            bush!!
            val xp = player.skills.getExperience(Skills.HUNTER)
            tracker.handle(player, bush, "attack")
            TestUtils.advanceTicks(10, false)
            Assertions.assertTrue(player.inventory.contains(Items.FELDIP_WEASEL_FUR_10119, 1), "the weasel caught")
            Assertions.assertTrue(player.skills.getExperience(Skills.HUNTER) > xp)
            Assertions.assertNull(player.getAttribute(tracker.attribute, null))
            shown(-1)
        }
    }
}
