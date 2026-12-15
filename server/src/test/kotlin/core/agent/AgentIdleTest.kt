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

    private fun agent(name: String, byLogin: Boolean, calledAt: Long) = Agent(name).also {
        it.byLogin = byLogin; it.calledAt = calledAt; Agents.online[name] = it
    }

    /** An operator's agent that came in by `login` (a resident, the harness) and has made no call for [Agents.IDLE_MS]
     *  is logged out; one called since stays, and so does one the world itself logged in (the wall's champions, the
     *  Ladder's anchors), however long its caller is quiet. */
    @Test fun aLoggedInAgentNobodyCallsIsLoggedOut() {
        val now = System.currentTimeMillis()
        agent("idlequiet", true, now - Agents.IDLE_MS - 1)
        agent("idlebusy", true, now - Agents.IDLE_MS + 60_000)
        agent("idlewall", false, now - 10 * Agents.IDLE_MS)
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

    /** A restart keeps when a logged-in agent was last called, so a world that restarts more often than [Agents.IDLE_MS]
     *  never gives an agent nobody calls a fresh start; the world's own agents keep no time. */
    @Test fun aRestartKeepsTheLastCall() {
        val at = System.currentTimeMillis() - 5 * 60_000
        val a = agent("idlekept", true, at)
        val b = agent("idlekeptw", false, at)
        try {
            assertEquals(at, Agents.keptOf(a)["calledAt"])
            assertNull(Agents.keptOf(b)["calledAt"])
        } finally { listOf("idlekept", "idlekeptw").forEach { Agents.online.remove(it) } }
    }
}
