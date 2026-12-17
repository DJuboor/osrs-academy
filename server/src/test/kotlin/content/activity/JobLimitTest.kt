package content.activity

import TestUtils
import content.activity.jobs.JobManager
import core.ServerStore
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs
import platform.scaling.TimeGates
import java.util.concurrent.TimeUnit

/** Three jobs in any 24 hours, whatever happens at midnight and however the world stops. */
class JobLimitTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun limited(p: Player) = JobManager.getInstance(p).hasReachedJobLimit()

    @Test fun theDailyResetAndARelogGiveNoJobsBack() {
        TestUtils.getMockPlayer("joblimit").use { p ->
            JobManager().login(p)
            repeat(3) { assertFalse(limited(p), "job ${it + 1}"); JobManager.getInstance(p).generate(NPC(NPCs.HANS_0)) }
            assertTrue(limited(p))
            ServerStore.clearDailyEntries()
            assertTrue(limited(p), "midnight gave the day's jobs back minutes after they were taken")
            p.relog()
            assertTrue(limited(p), "the count was lost with the save")
        }
    }

    @Test fun aJobCountsForADayFromWhenItWasTaken() {
        TestUtils.getMockPlayer("jobwindow").use { p ->
            JobManager().login(p)
            val jobs = JobManager.getInstance(p)
            val hour = (TimeUnit.HOURS.toMillis(1) / TimeGates.speed).toLong()
            for (h in listOf(0, 5, 10)) jobs.generate(NPC(NPCs.HANS_0), h * hour)
            assertTrue(jobs.hasReachedJobLimit(23 * hour))
            assertFalse(jobs.hasReachedJobLimit(25 * hour), "the first job's day is over")
            jobs.generate(NPC(NPCs.HANS_0), 25 * hour)
            assertTrue(jobs.hasReachedJobLimit(28 * hour))
            assertFalse(jobs.hasReachedJobLimit(30 * hour))
        }
    }
}
