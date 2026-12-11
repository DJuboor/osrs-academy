package core.agent

import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

import platform.agent.QuestHelper
import platform.agent.WikiClient
class WikiClientTest {
    /** Every request names the world asking, so the wiki fills in that world's numbers. */
    @Test fun requestsCarryTheWorld() {
        assertEquals("/api/page/Cook%27s_Assistant?world=7", WikiClient.withWorld("/api/page/${WikiClient.enc("Cook's Assistant")}", 7))
        assertEquals("/api/search?q=copper+ore&world=6", WikiClient.withWorld("/api/search?q=copper+ore", 6))
    }

    /**
     * The game thread's read of a guide never waits on the wiki: a guide not yet fetched answers null at once and is
     * fetched on another thread; a tool fetches it on its own thread first ([QuestHelper.fetch]) and the read then has it.
     */
    @Test fun theGameThreadsGuideReadNeverWaitsOnTheWiki() {
        val real = WikiClient.fetch
        val threads = CopyOnWriteArrayList<Thread>()
        val slow = CountDownLatch(1); val fetched = CountDownLatch(1)
        try {
            WikiClient.downUntil = 0 // an earlier test may have found no wiki
            WikiClient.fetch = { path ->
                threads.add(Thread.currentThread())
                if (path.contains("slow-guide")) { slow.await(5, TimeUnit.SECONDS); fetched.countDown() }
                JSONObject(mapOf("path" to path))
            }
            val start = System.currentTimeMillis()
            assertNull(QuestHelper.guide("slow-guide", null), "not fetched yet, and no file: no guide")
            assertTrue(System.currentTimeMillis() - start < 1000, "the read did not wait for the wiki")
            slow.countDown()
            assertTrue(fetched.await(5, TimeUnit.SECONDS), "it is fetched behind the read")
            assertTrue(threads.none { it === Thread.currentThread() }, "and not on the reading thread")
            for (i in 0 until 50) { if (QuestHelper.guide("slow-guide", null) != null) break; Thread.sleep(20) }
            assertEquals("/api/guide/slow-guide", QuestHelper.guide("slow-guide", null)!!["path"])

            // quest_helper: the tool's own thread asks the wiki, then the game thread's read has the guide at once
            QuestHelper.fetch("Fetched First Guide")
            assertTrue(threads.last() === Thread.currentThread())
            val asked = threads.size
            assertEquals("/api/guide/fetched-first-guide", QuestHelper.guide("fetched-first-guide", null)!!["path"])
            assertEquals(asked, threads.size, "no second request")
            assertNotEquals(0, asked)
        } finally { WikiClient.fetch = real }
    }
}
