package core.rl

import TestUtils
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.world.WorldBots
import platform.live.Lines
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import platform.rl.Lean
/** What the lean profile leaves out of a world, and that a world without the key is as it was. */
class LeanTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aLeanWorldKeepsNoRailAndTicksNoBotControllers() {
        assertFalse(Lean.on, "the test world's config has no lean key")
        val before = Lines.last
        assertTrue(Lines.add("public", "leantest", "hello").isNotEmpty())
        assertEquals(before + 1, Lines.last, "a normal world's rail takes the line")
        Lean.forced = true
        try {
            assertTrue(Lines.add("public", "leantest", "hello").isEmpty())
            assertEquals(before + 1, Lines.last, "a lean world's does not")
            // bots switched on by their own keys would be spawned by the ticker: a lean world's ticker does nothing
            MinigameBots.enabledOverride = true; MinigameBots.countOverride["world"] = 3
            repeat(5) { MinigameBotsTicker().tick() }
            assertTrue(WorldBots.bots.isEmpty())
        } finally { Lean.forced = null; MinigameBots.enabledOverride = null; MinigameBots.countOverride.clear() }
    }
}
