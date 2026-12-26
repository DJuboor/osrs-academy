package tests

import TestUtils
import core.api.LoginListener
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.relay.Common
import platform.relay.Crossing
import platform.relay.Passage
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit

/** The line between an update's two servers (platform.relay.Crossing): this one is the next, and the test speaks for the one before it. */
class CrossingTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun set(field: String, v: Any?) = Crossing::class.java.getDeclaredField(field).also { it.isAccessible = true }.set(Crossing, v)

    @Test fun theTryLeavesNothingBehindAndTheNextServerRestsUntilTheWorldComes() {
        val p = TestUtils.getMockPlayer("cross_try").also { it.location = Location.create(3222, 3218, 0); it.details.saveParsed = true; TestUtils.advanceTicks(4, false) }
        val state = Passage.pack(p); Passage.gone(p)
        val left = ArrayList<Pulse>()
        val login = object : LoginListener { override fun login(player: Player) { GameWorld.Pulser.submit(object : Pulse(1) { override fun pulse() = true }.also { left += it }) } }
        GameWorld.loginListeners.add(login)
        val at = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val old = Socket(at.inetAddress, at.localPort).also { it.soTimeout = 30_000 }
        try {
            val line = Class.forName("platform.relay.Crossing\$Line").getDeclaredConstructor(Socket::class.java).also { it.isAccessible = true }.newInstance(at.accept())
            set("from", line); set("up", true); Crossing.coming = true
            old.getOutputStream().write((JSONObject(mapOf("t" to "try", "lines" to 1, "npcs" to Common.standing())).toJSONString() + "\n" + state.toJSONString() + "\n").toByteArray())
            val resting = java.util.concurrent.CompletableFuture.runAsync { Crossing.rest(50) }
            val said = JSONParser().parse(old.getInputStream().bufferedReader().readLine()) as JSONObject
            assertEquals("ready", said["t"])
            assertNull(Repository.getPlayerByName("cross_try"))
            assertTrue(left.size > 3, "it tried until it went quickly"); assertTrue(left.none { it.isRunning }, "and no tick has their logins' work to do")
            Thread.sleep(300)
            assertFalse(resting.isDone, "no tick of its own while the world is on its way")
            old.getOutputStream().write("what no server says\n".toByteArray())
            resting.get(10, TimeUnit.SECONDS)
            assertFalse(Crossing.ahead)
        } finally { GameWorld.loginListeners.remove(login); set("from", null); set("up", false); Crossing.coming = false; Crossing.ahead = false; Crossing.state = Crossing.State.NONE; old.close(); at.close() }
    }
}
