package core.live

import MockPlayer
import TestUtils
import com.moandjiezana.toml.Toml
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.live.Recorder

/** The replay a bug report carries (platform.live.Recorder): a player's actions as agent-layer calls, and what it expects at the end. */
class RecorderTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val conf = ServerConfigParser.tomlData

    @BeforeEach fun recording() { ServerConfigParser.tomlData = Toml(conf).read("[world]\naction_buffer = true") }
    @AfterEach fun back() { ServerConfigParser.tomlData = conf }

    private fun player(tag: String): MockPlayer = TestUtils.getMockPlayer("b$tag" + System.nanoTime().toString(36).takeLast(5))

    @Test fun eachActionIsWrittenAsItsCall() {
        player("rec").use { p ->
            p.location = Location.create(3200, 3200, 0)
            Recorder.seen(Packet.WorldspaceWalk(p, 3205, 3201, false))
            Recorder.seen(Packet.ContinueOption(p, 232, 3, -1, 0))
            Recorder.seen(Packet.IfAction(p, 155, 0, 762, 4, -1, -1))
            Recorder.seen(Packet.Command(p, "::bank"))
            val actions = Recorder.buffer(p)
            assertEquals(listOf("walk", "dialogue", "button"), actions.map { it["kind"] }, "a command is not kept")
            val script = Recorder.repro(mapOf("x" to 3200, "y" to 3200), actions)
            assertEquals(listOf("setup", "walk_to", "dialogue_choose", "press_button"), script.map { it["tool"] })
            assertEquals("2", (script[2]["args"] as Map<*, *>)["option"])
        }
    }

    /** The saved varps that changed, never the client's own (a replay's session sets those anew). */
    @Test fun expectHoldsWhatChanged() {
        val before = mapOf("x" to 3200, "y" to 3200, "z" to 0, "varps" to mapOf("3500" to 5), "setup" to mapOf("varps" to mapOf("43" to 0)))
        val after = mapOf("x" to 3205, "y" to 3201, "z" to 0, "varps" to mapOf("3500" to 1), "setup" to mapOf("varps" to mapOf("43" to 3)))
        assertEquals(mapOf("x" to 3205, "y" to 3201, "z" to 0, "varps" to mapOf("43" to 3)), Recorder.expect(before, after))
    }

    /** What a random event gives while it runs is left out of a script's expect and listed as its ignore (a mystery box). */
    @Test fun aRandomEventsItemsAreLeftOutOfTheExpect() {
        player("revent").use { p ->
            Recorder.tick()
            p.inventory.add(Item(946))
            p.setAttribute(core.game.system.timer.impl.AntiMacro.EVENT_NPC, Any())
            Recorder.tick()
            p.inventory.add(Item(6199))
            Recorder.tick()
            p.removeAttribute(core.game.system.timer.impl.AntiMacro.EVENT_NPC)
            Recorder.tick()
            assertEquals(setOf(6199), Recorder.eventItems(p))
            val after = mapOf("inventory" to listOf(mapOf("id" to 946, "count" to 1), mapOf("id" to 6199, "count" to 1)))
            val expect = Recorder.liveRepro(p, after).last()["args"] as Map<*, *>
            assertEquals(listOf(mapOf("id" to 946, "count" to 1)), expect["inventory"])
            assertEquals(listOf(6199), expect["ignore"])
        }
    }

    @Test fun aWorldWithoutTheBufferRecordsNothing() {
        ServerConfigParser.tomlData = conf
        player("off").use { p ->
            Recorder.seen(Packet.WorldspaceWalk(p, 3205, 3201, false))
            assertTrue(Recorder.buffer(p).isEmpty())
        }
    }
}
