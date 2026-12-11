package core.rl

import TestUtils
import core.ServerStore
import core.game.world.map.RegionManager
import platform.clock.GameClock
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

import platform.rl.Lockstep
/** Gameplay timers count the game clock, 600 ms a tick, in real time and in lockstep at any speed. */
class GameClockTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** The in-combat window (CombatPulse: 10 s) as the combat code sets and reads it. */
    private fun inCombatTicks(advance: (Int) -> Unit, pace: Int): Int {
        val p = TestUtils.getMockPlayer("clockfight$pace")
        try {
            p.setAttribute("combat-time", GameClock.millis() + 10000)
            var ticks = 0
            val t0 = core.game.world.GameWorld.ticks; val m0 = GameClock.millis()
            while (p.inCombat()) {
                advance(pace); ticks += pace; Thread.sleep(20L)
                if (ticks > 100) throw AssertionError("still in combat after $ticks ticks: world ticks ${core.game.world.GameWorld.ticks - t0}, clock moved ${GameClock.millis() - m0} ms")
            }
            return ticks
        } finally { p.clear() }
    }

    @Test fun theInCombatWindowIs17TicksInRealTimeAndInLockstepAtAnyPace() {
        assertEquals(17, inCombatTicks({ TestUtils.advanceTicks(it, false) }, 1), "real time, one tick at a time")
        LockstepTest.lockstep {
            assertEquals(17, inCombatTicks({ Lockstep.step(it) }, 1), "lockstep, one tick a step")
            // stepped faster than any real tick, with wall time passing between steps: the window is ticks, not seconds
            val p = TestUtils.getMockPlayer("clockfightfast")
            try {
                p.setAttribute("combat-time", GameClock.millis() + 10000)
                Lockstep.step(16); Thread.sleep(1500)
                assertTrue(p.inCombat(), "16 ticks and a second and a half of wall time: still in combat")
                Lockstep.step(1)
                assertFalse(p.inCombat(), "the 17th tick ends it")
            } finally { p.clear() }
        }
    }

    @Test fun theClockStandsStillBetweenTicks() {
        val before = GameClock.millis()
        Thread.sleep(700)
        assertEquals(before, GameClock.millis(), "no tick, no time")
        TestUtils.advanceTicks(3, false)
        assertEquals(before + 3 * GameClock.TICK_MS, GameClock.millis())
    }

    @Test fun aggressionToleranceIsTenMinutesOfTicks() {
        val p = TestUtils.getMockPlayer("clocktolerate")
        try {
            val region = RegionManager.forId(p.location.regionId)
            region.tolerances[p.name] = GameClock.millis()
            TestUtils.advanceTicks(1000, false) // 600,000 ms: exactly ten minutes, not more
            assertFalse(region.isTolerated(p))
            TestUtils.advanceTicks(1, false)
            assertTrue(region.isTolerated(p), "1001 ticks: tolerated")
        } finally { p.clear() }
    }

    @Test fun aLockstepWorldCrossesMidnightOnItsOwnClockAndClearsTheDailyCountersOnce() {
        val restore = GameClock.millis()
        val restart = core.ServerConstants.DAILY_RESTART
        core.ServerConstants.DAILY_RESTART = false // the test world's config restarts at midnight: it would end the test's JVM
        try { LockstepTest.lockstep {
            val zone = ZoneId.systemDefault()
            val midnight = LocalDate.of(2009, 2, 2).atStartOfDay(zone).toInstant().toEpochMilli()
            GameClock.reset(midnight - 1000 * GameClock.TICK_MS) // 1,000 ticks before the day turns
            assertEquals(LocalDate.of(2009, 2, 1), GameClock.localDate(), "the lockstep calendar is the game clock's, not the host's")
            val daily = JSONObject().also { it["count"] = 3 }
            ServerStore.setArchive("clocktest-daily", daily)
            Lockstep.step(990)
            assertEquals(3, daily["count"], "not yet midnight")
            Lockstep.step(20)
            assertTrue(daily.isEmpty(), "midnight cleared the daily counter")
            daily["count"] = 1
            Lockstep.step(50)
            assertEquals(1, daily["count"], "the ticks after midnight do not clear it again")
            // the same day's last half minute, reached by setting the clock rather than stepping 16 hours of ticks
            GameClock.reset(LocalDate.of(2009, 2, 3).atStartOfDay(zone).toInstant().toEpochMilli() - 30 * GameClock.TICK_MS)
            Lockstep.step(20)
            assertEquals(1, daily["count"], "cleared once in the day, not again")
            assertEquals(LocalDate.of(2009, 2, 2), GameClock.localDate())
        } } finally { GameClock.reset(restore); core.ServerConstants.DAILY_RESTART = restart } // the other tests' clock
    }

    /** New gameplay code reads the game clock: the wall clock under content/ and core/game/ only where it measures or logs. */
    @Test fun gameplayCodeDoesNotReadTheWallClock() {
        val allowed = setOf( // timings, metrics, logs and shutdown waits: not gameplay
            "core/game/world/PulseRunner.kt", "core/game/world/update/UpdateMasks.kt", "core/game/world/update/UpdateSequence.kt",
            "core/game/system/monitor/DuplicationLog.java", "core/game/system/SystemTermination.java",
            "core/game/node/entity/player/info/PlayerMonitor.kt", "core/game/node/entity/player/info/login/LoginParser.kt",
            "core/game/node/entity/player/info/login/PlayerSaveParser.kt", "core/game/system/monitor/MessageLog.java")
        val root = File("src/main")
        val pattern = Regex("""System\.currentTimeMillis|LocalDate(Time)?\.now|LocalTime\.now|Calendar\.getInstance\(\)|new Date\(\)|[^a-zA-Z.]Date\(\)""")
        val found = listOf("content", "core/game").flatMap { dir ->
            File(root, dir).walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.flatMap { f ->
                val rel = f.relativeTo(root).path
                if (rel in allowed) emptySequence() else f.readLines().withIndex().filter { (_, l) -> pattern.containsMatchIn(l) && !l.trimStart().startsWith("//") && !l.trimStart().startsWith("*") }.map { "$rel:${it.index + 1}" }.asSequence()
            }.toList()
        }
        assertEquals(emptyList<String>(), found, "read platform.clock.GameClock instead (millis for durations, wallMillis or date() for the calendar)")
    }
}
