package tests

import MockSession
import TestUtils
import content.quest.ratcatchers.Mansion
import core.api.LoginListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.agent.AgentSession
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

    @Test fun thoseWhoGoDoSoInARestOfBothServers() {
        val at = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val next = Socket(at.inetAddress, at.localPort)
        val line = Class.forName("platform.relay.Crossing\$Line").getDeclaredConstructor(Socket::class.java).also { it.isAccessible = true }.newInstance(at.accept())
        val method = Crossing::class.java.getDeclaredMethod("room", line.javaClass, Int::class.java).also { it.isAccessible = true }
        fun room(want: Int) = method.invoke(Crossing, line, want) as Int
        fun rest(until: Long) { next.getOutputStream().write("{\"t\":\"rest\",\"until\":$until}\n".toByteArray()); Thread.sleep(50); line.javaClass.getMethod("listen").also { it.isAccessible = true }.invoke(line) }
        val tick = core.ServerConstants.TICK_MS.toInt()
        try {
            set("atOnce", tick / 2) // one a millisecond
            Crossing.began = System.currentTimeMillis()
            assertEquals(1000, room(1000), "a next server that says nothing of its rests takes them as they come")
            rest(System.currentTimeMillis() + 10L * tick)
            Crossing.began = System.currentTimeMillis()
            assertTrue(room(tick * 2) in tick / 2 until tick, "as many as there is time for before this server's next tick")
            assertEquals(3, room(3))
            rest(System.currentTimeMillis() - 1)
            repeat(5) { assertEquals(0, room(3), "the next one is in the middle of a tick, and this one's is due") }
            assertEquals(3, room(3), "but not for ever")
        } finally { set("atOnce", Int.MAX_VALUE); set("full", 0); next.close(); at.close() }
    }

    @Test fun theNextServerSaysWhenItRests() {
        val at = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val old = Socket(at.inetAddress, at.localPort).also { it.soTimeout = 1_000 }
        try {
            set("from", Class.forName("platform.relay.Crossing\$Line").getDeclaredConstructor(Socket::class.java).also { it.isAccessible = true }.newInstance(at.accept())); set("up", true); Crossing.coming = true
            val said = old.getInputStream().bufferedReader()
            Crossing.rest(50)
            assertThrows(java.net.SocketTimeoutException::class.java, { said.readLine() }, "an older server hears nothing it does not know")
            set("asks", true)
            val now = System.currentTimeMillis()
            Crossing.rest(50)
            val rest = JSONParser().parse(said.readLine()) as JSONObject
            assertEquals("rest", rest["t"]); assertTrue(rest["until"] as Long in now + 50..now + 150)
        } finally { set("from", null); set("up", false); set("asks", false); set("rested", 0L); Crossing.coming = false; old.close(); at.close() }
    }

    @Test fun whatTheTryStoppedStartsAgainForThoseWhoCome() {
        core.game.world.map.zone.ZoneBuilder.configure(Mansion())
        val p = TestUtils.getMockPlayer("cross_mansion").also { it.location = Location.create(2830, 5062, 0); it.details.saveParsed = true; TestUtils.advanceTicks(4, false) }
        val state = JSONParser().parse(Passage.pack(p).toJSONString()) as JSONObject; Passage.gone(p)
        TestUtils.advanceTicks(2, false)
        assertTrue(Mansion.guards.isEmpty(), "nobody is there")
        Crossing::class.java.getDeclaredMethod("rehearse", List::class.java, JSONObject::class.java).also { it.isAccessible = true }.invoke(Crossing, listOf(state), JSONObject(mapOf("npcs" to Common.standing())))
        val q = Passage.arrive(listOf(state)) { MockSession() }.single()
        try {
            assertEquals(Mansion.ROUNDS.size, Mansion.guards.size)
            val stood = Mansion.guards.associateWith { it.location }; val walked = HashSet<core.game.node.entity.npc.NPC>()
            repeat(10) { TestUtils.advanceTicks(1, false); stood.forEach { (g, at) -> if (g.location != at) walked.add(g) } }
            assertEquals(stood.keys, walked, "the guards walk their rounds")
        } finally { q.details.saveParsed = false; Passage.gone(q); TestUtils.advanceTicks(2, false) }
    }

    @Test fun theMoveBeginsOnceTheAisLongFightsAreOver() {
        val p = TestUtils.getMockPlayer("cross_boss").also { it.location = Location.create(3222, 3218, 0) }
        val beast = NPC.create(8133, p.location.transform(2, 0, 0)); val cow = NPC.create(81, p.location.transform(2, 0, 0)); listOf(beast, cow).forEach { it.init() }
        val fight = { foe: NPC -> p.setAttribute("combat-attacker", foe); p.setAttribute("combat-time", platform.clock.GameClock.millis() + 60_000) }
        val at = ServerSocket(0, 1, InetAddress.getLoopbackAddress()); val next = Socket(at.inetAddress, at.localPort)
        try {
            set("aisSince", 0L); fight(beast)
            assertFalse(Crossing.aisFight(1_000), "one with a client goes when their own fight is over (Passage.busy)")
            p.details.session = AgentSession("cross_boss")
            fight(cow); assertFalse(Crossing.aisFight(1_000), "a cow is soon found again")
            fight(beast)
            val line = Class.forName("platform.relay.Crossing\$Line").getDeclaredConstructor(Socket::class.java).also { it.isAccessible = true }
            set("line", line.newInstance(at.accept())); Crossing.state = Crossing.State.MOVING
            Crossing.tickEnd()
            assertFalse(Crossing.handed, "the world stays while the fight is on"); assertEquals(Crossing.State.MOVING, Crossing.state, Crossing.why)
            set("aisSince", 0L); assertTrue(Crossing.aisFight(1_000)); assertTrue(Crossing.aisFight(Crossing.AIS_MS))
            assertFalse(Crossing.aisFight(1_000 + Crossing.AIS_MS), "but not for ever")
            p.removeAttribute("combat-time"); set("aisSince", 0L); assertFalse(Crossing.aisFight(1_000), "over")
        } finally { set("line", null); set("aisSince", 0L); Crossing.state = Crossing.State.NONE; Crossing.handed = false; next.close(); at.close(); listOf(beast, cow).forEach { it.clear() }; Passage.gone(p) }
    }
}
