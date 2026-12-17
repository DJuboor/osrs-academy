package core

import MockPlayer
import MockSession
import TestUtils
import com.moandjiezana.toml.Toml
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionChunk
import core.game.world.update.ChunkUpdateTracker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.scaling.Preset
import platform.scaling.Scaling

/** Each player's client is told of what lies on the ground once he may see it. */
class GroundItemSightTest {
    companion object { init { TestUtils.preTestSetup(); RegionChunk.dirtyListener = ChunkUpdateTracker } } // as GameWorld.prompt: a tick's end clears the chunks it flagged

    private val field = Location.create(3222, 3260, 0)

    private fun tick(n: Int) = TestUtils.advanceTicks(n, false)

    /** What is sent to [p] draws [g] (ConstructGroundItem: 33, then the id, low byte first). */
    private fun told(p: MockPlayer, g: GroundItem): Boolean {
        val bytes = listOf(33, g.id and 0xff, g.id shr 8).map { it.toByte() }
        return (p.session as MockSession).receivedPackets.any { it.payload.toList().windowed(3).any { w -> w == bytes } }
    }

    private fun two(block: (MockPlayer, MockPlayer) -> Unit) =
        TestUtils.getMockPlayer("sight-owner").use { a -> TestUtils.getMockPlayer("sight-other").use { b ->
            for (p in listOf(a, b)) { p.location = field; p.renders = true }
            tick(3)
            for (p in listOf(a, b)) (p.session as MockSession).clear()
            block(a, b)
        } }

    @Test fun an_item_of_nobodys_is_everyones_as_it_lands() = two { a, b ->
        val at = field.transform(1, 0, 0)
        val g = GroundItemManager.create(Item(Items.MONKEY_BONES_3183), at)
        tick(2)
        assertEquals(listOf(true, true), listOf(a, b).map { told(it, g) })
        assertEquals(g, GroundItemManager.get(g.id, at, b), "and there to be taken")
        GroundItemManager.destroy(g)
    }

    @Test fun an_item_opened_to_all_after_it_landed_is_told_of_to_all() = two { a, b ->
        val g = GroundItemManager.create(Item(Items.COAL_453), field.transform(1, 0, 0), a)
        tick(3)
        assertEquals(listOf(true, false), listOf(a, b).map { told(it, g) }, "while it is its owner's")
        g.forceVisible = true
        tick(3)
        assertTrue(told(b, g))
        GroundItemManager.destroy(g)
    }

    @Test fun a_drop_is_told_of_as_its_stretched_wait_ends() = try {
        Preset.apply(Toml().read("[world]\nwait_scale = 1.5"))
        two { a, b ->
            val g = GroundItemManager.create(Item(Items.COAL_453), field.transform(1, 0, 0), a)
            tick(Scaling.waits(100) - 3)
            assertTrue(!told(b, g), "still its owner's")
            tick(6)
            assertTrue(!g.isPrivate && told(b, g), "everyone's, and the other told")
            GroundItemManager.destroy(g)
        }
    } finally { Preset.apply(ServerConfigParser.tomlData!!) }
}
