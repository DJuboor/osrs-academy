package core.agent

import TestUtils
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Idle

class AgentIdleTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun agent(name: String, byWorld: Boolean, calledAt: Long) = Agent(name).also {
        it.byWorld = byWorld; it.calledAt = calledAt; Agents.online[name] = it
    }

    /** An operator's agent (a resident, the harness) that has made no call for [Agents.IDLE_MS] is logged out; one
     *  called since stays, and so does one of the world's own (the wall's champions, the Ladder's anchors: its RL
     *  password), however long its caller is quiet. */
    @Test fun aLoggedInAgentNobodyCallsIsLoggedOut() {
        val now = System.currentTimeMillis()
        agent("idlequiet", false, now - Agents.IDLE_MS - 1)
        agent("idlebusy", false, now - Agents.IDLE_MS + 60_000)
        agent("idlewall", true, now - 10 * Agents.IDLE_MS)
        try {
            Agents.sweepIdle(now)
            assertNull(Agents.get("idlequiet"))
            assertNotNull(Agents.get("idlebusy")); assertNotNull(Agents.get("idlewall"))
            // a call naming its character keeps it: the time is its last call's
            Agents.called(mapOf("player" to "IdleBusy"), now + Agents.IDLE_MS - 1)
            Agents.sweepIdle(now + Agents.IDLE_MS)
            assertNotNull(Agents.get("idlebusy"))
        } finally { listOf("idlequiet", "idlebusy", "idlewall").forEach { Agents.online.remove(it) } }
    }

    /** A restart keeps whose each agent is and when it was last called, so a world that restarts more often than
     *  [Agents.IDLE_MS] never gives an agent nobody calls a fresh start. */
    @Test fun aRestartKeepsTheLastCall() {
        val at = System.currentTimeMillis() - 5 * 60_000
        val a = agent("idlekept", false, at)
        val b = agent("idlekeptw", true, at)
        try {
            assertEquals(at, Agents.keptOf(a)["calledAt"]); assertEquals(false, Agents.keptOf(a)["byWorld"])
            assertEquals(true, Agents.keptOf(b)["byWorld"])
        } finally { listOf("idlekept", "idlekeptw").forEach { Agents.online.remove(it) } }
    }

    /** A restart logs an operator's agent back in, and none of the world's own: what drove them (the arena, a group, a
     *  match) ended with the stop and logs in its own. */
    @Test fun aRestartLeavesTheWorldsOwnOut() {
        val was = try { Auth.authenticator } catch (_: UninitializedPropertyAccessException) { null }
        val auth = ProductionAuthenticator().also { it.configureFor(InMemoryStorageProvider()) }
        Auth.authenticator = auth
        for ((name, byWorld) in listOf("idlehost" to false, "idlechamp" to true)) {
            auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "idle-password" })
            val back = Agents.relogin(Agents.keptOf(Agent(name).also { it.byWorld = byWorld }))
            Agents.tick()
            back.get(5, java.util.concurrent.TimeUnit.SECONDS)
        }
        try {
            assertNotNull(Agents.get("idlehost")); assertNull(Agents.get("idlechamp"))
        } finally { listOf("idlehost", "idlechamp").forEach { n -> Agents.get(n)?.let { Agents.logout(it) } }; was?.let { Auth.authenticator = it } }
    }

    /** An AI-driven character's ticks, idle (no action, no movement, no walk queued, no combat) or acting: over the last
     *  hour by the minute, and since its login with its longest idle stretch and the one it is in now. */
    @Test fun idleTicksAreCountedByTheHourAndSinceLogin() {
        val t0 = 1_000_000_000_000L
        val i = Idle()
        repeat(5) { i.tick(false, t0) }; repeat(20) { i.tick(true, t0) }; repeat(5) { i.tick(false, t0) }; repeat(10) { i.tick(true, t0 + 30_000) }
        assertEquals(40L, i.ticks); assertEquals(30L, i.idleTicks)
        assertEquals(20L, i.longest); assertEquals(10L, i.stretch)
        assertEquals(40L to 30L, i.hour(t0 + 30_000))
        // two hours on: the last hour holds only what came since; since login holds it all
        val later = t0 + 2 * 3_600_000L
        repeat(10) { i.tick(false, later) }
        assertEquals(10L to 0L, i.hour(later))
        assertEquals(50L, i.ticks); assertEquals(30L, i.idleTicks); assertEquals(0L, i.stretch); assertEquals(20L, i.longest)
        assertEquals(10L to 0L, i.hour(later + 59 * 60_000L), "still within the hour")
        assertEquals(0L to 0L, i.hour(later + 60 * 60_000L), "an hour on: nothing")
    }

    /** A restart keeps the counts: the character's fresh counter after it is back takes up what was kept, and an idle
     *  stretch it was in goes on while it stays idle. */
    @Test fun aRestartKeepsTheIdleCounts() {
        val t0 = 1_000_000_000_000L
        val before = Idle()
        repeat(10) { before.tick(false, t0) }; repeat(4) { before.tick(true, t0) }
        val back = Idle()
        repeat(3) { back.tick(true, t0 + 60_000) }
        back.restore(org.json.simple.JSONValue.parse(org.json.simple.JSONValue.toJSONString(before.kept())) as Map<*, *>)
        assertEquals(17L, back.ticks); assertEquals(7L, back.idleTicks)
        assertEquals(7L, back.stretch, "idle before the stop and since"); assertEquals(7L, back.longest)
        assertEquals(17L to 7L, back.hour(t0 + 60_000))
        // what the restart file keeps: each online agent's counts that has any
        val agent = agent("idlecount", false, t0)
        try {
            assertNull(Agents.idleKept().firstOrNull { it["name"] == "idlecount" }, "nothing counted, nothing kept")
            agent.idle.tick(true, t0)
            assertEquals(1L, Agents.idleKept().first { it["name"] == "idlecount" }["ticks"])
        } finally { Agents.online.remove("idlecount") }
    }
}
