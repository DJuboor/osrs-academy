package core.pathfind

import MockPlayer
import MockSession
import TestUtils
import content.skill.woodcutting.WoodcuttingListener
import content.skill.woodcutting.WoodcuttingNode
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * A tree clicked from nearby is walked to and chopped. A person's walk is searched with the client's breadth-first route
 * (Pathfinder.WALK) while the interaction kept the tile the engine's other search (Pathfinder.SMART) would have stopped
 * on: where the two picked different sides of the tree, the walk ended beside it, more than a tile from the kept one, and
 * the player said "I can't reach that!" instead of chopping.
 */
class TreeReachTest {
    init { TestUtils.preTestSetup(); WoodcuttingListener().defineListeners() }

    private val treeIds = WoodcuttingNode.values().map { it.id }.toSet()

    private fun treesAround(centre: Location, radius: Int): List<Scenery> {
        val found = ArrayList<Scenery>()
        for (x in centre.x - radius..centre.x + radius) for (y in centre.y - radius..centre.y + radius) {
            val o = RegionManager.getObject(Location(x, y, centre.z)) ?: continue
            if (o.id in treeIds && o.location.x == x && o.location.y == y) found.add(o)
        }
        return found
    }

    private fun end(start: Location, tree: Scenery, finder: Pathfinder): Location? {
        val path = Pathfinder.find(start, 1, tree, true, finder, RegionManager::getClippingFlag)
        if (!path.isSuccessful || path.isMoveNear) return null
        return path.points.lastOrNull()?.let { Location(it.x, it.y, start.z) } ?: start
    }

    private fun messages(p: MockPlayer): List<String> = core.net.packet.PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }

    @Test fun aTreeClickedFromNearbyIsChoppedNotUnreachable() {
        val areas = listOf(Location(3192, 3242, 0), Location(3088, 3268, 0), Location(2722, 3480, 0), Location(3165, 3410, 0), Location(2510, 3510, 0), Location(2938, 3439, 0))
        val rng = java.util.Random(20261222)
        var differing = 0
        var chopped = 0
        TestUtils.getMockPlayer("tree-reach").use { p ->
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.WOODCUTTING, 1)
            p.skills.setLevel(core.game.node.entity.skill.Skills.WOODCUTTING, 1)
            for (area in areas) {
                val trees = treesAround(area, 12).filter { WoodcuttingNode.forId(it.id)?.level ?: 99 <= 1 }
                for (tree in trees) {
                    if (RegionManager.getObject(tree.location)?.id != tree.id) continue // felled by an earlier click
                    var tries = 0
                    while (tries++ < 60) {
                        val start = tree.location.transform(rng.nextInt(13) - 6, rng.nextInt(13) - 6, 0)
                        if (RegionManager.getClippingFlag(start) != 0) continue
                        val walked = end(start, tree, Pathfinder.WALK) ?: continue
                        val other = end(start, tree, Pathfinder.SMART) ?: continue
                        if (walked == start) continue // already beside it
                        if (walked.getDistance(other) <= 1.0) continue // both searches stop on the same side
                        differing++
                        p.inventory.clear(); p.inventory.add(Item(Items.BRONZE_AXE_1351))
                        p.scripts.reset(); p.pulseManager.clear(); p.walkingQueue.reset()
                        p.properties.teleportLocation = start; TestUtils.advanceTicks(2, false)
                        assertEquals(start, p.location)
                        messages(p); (p.details.session as MockSession).receivedPackets.clear()
                        assertTrue(InteractionListeners.run(tree.id, IntType.SCENERY, "chop down", p, tree))
                        var ticks = 0
                        while (p.location != walked && ticks++ < 30) TestUtils.advanceTicks(1, false)
                        TestUtils.advanceTicks(2, false)
                        assertEquals(walked, p.location, "the walk from $start to the tree at ${tree.location}")
                        val said = messages(p)
                        assertTrue(said.none { it.contains("can't reach") }, "from $start the tree at ${tree.location}: $said (walked to $walked, the other search's tile $other)")
                        assertTrue(said.any { it.contains("You swing your axe at the tree") }, "from $start the tree at ${tree.location} was not chopped: $said")
                        chopped++
                        break
                    }
                }
            }
        }
        assertTrue(differing >= 3, "clicks where the two searches stop on different sides of a tree: $differing")
        assertEquals(differing, chopped)
    }

    /** A bot teleported off with its tree still set to chop has it out of reach: no way there is searched, which would only log that it is too far. */
    @Test fun aTreeAcrossTheWorldIsOutOfReachWithoutASearch() {
        TestUtils.getMockPlayer("tree-far", isBot = true).use { p ->
            val tree = treesAround(Location(3192, 3242, 0), 12).first { (WoodcuttingNode.forId(it.id)?.level ?: 99) <= 1 }
            p.properties.teleportLocation = tree.location.transform(5, 0, 0); TestUtils.advanceTicks(2, false)
            assertTrue(InteractionListeners.run(tree.id, IntType.SCENERY, "chop down", p, tree))
            assertNotNull(p.scripts.getActiveScript())
            p.pulseManager.clear(); p.walkingQueue.reset()
            p.properties.teleportLocation = Location(3222, 9618, 0)
            val was = System.out; val level = core.ServerConstants.LOG_LEVEL; val said = java.io.ByteArrayOutputStream()
            System.setOut(java.io.PrintStream(said, true)); core.ServerConstants.LOG_LEVEL = core.tools.LogLevel.VERBOSE
            try { TestUtils.advanceTicks(5, false) } finally { System.setOut(was); core.ServerConstants.LOG_LEVEL = level }
            assertNull(p.scripts.getActiveScript(), "given up")
            assertFalse("exceeds server max" in said.toString(), said.toString().take(600))
        }
    }
}
