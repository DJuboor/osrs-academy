package core.agent

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import platform.agent.Agent
import platform.agent.Agents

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
}
