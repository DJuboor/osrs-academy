package core.rl

import MockPlayer
import TestUtils
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.worker.MajorUpdateWorker
import platform.agent.Agent
import platform.agent.AgentLayer
import platform.agent.Agents
import platform.agent.ToolError
import platform.agent.Tools
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

import platform.rl.Env
import platform.rl.Lockstep
/** A lockstep world ticks only when stepped, and env_step is the tool call plus the ticks. */
@Suppress("UNCHECKED_CAST")
class LockstepTest {
    companion object {
        private val layer = AgentLayer() // the server registers it by its class scan: Agents.tick each tick (events)
        init {
            TestUtils.preTestSetup()
            content.item.ConsumableListener().defineListeners()
            content.skill.prayer.BoneBuryListener().defineListeners()
            GameWorld.tickListeners.add(layer)
        }
        @AfterAll @JvmStatic fun cleanup() { GameWorld.tickListeners.remove(layer) }
        private val pool = Executors.newCachedThreadPool { r -> Thread(r).also { it.isDaemon = true } }
        private val HOME = Location(3222, 3218, 0)

        /** Runs [block] in a lockstep world: the server's own tick loop, started in lockstep mode and stopped after. */
        fun <T> lockstep(block: () -> T): T {
            // the loop drops a client that has not pinged for 20 s; a mock session never pings
            Repository.players.filterNotNull().forEach { it.session.lastPing = Long.MAX_VALUE }
            Lockstep.forced = true
            val loop = MajorUpdateWorker()
            loop.start()
            try { return block() } finally { loop.stop(); loop.worker.join(5000); Lockstep.forced = null }
        }

        fun agent(name: String): MockPlayer {
            val p = TestUtils.getMockPlayer(name)
            p.session.lastPing = Long.MAX_VALUE
            Agents.online[name] = Agent(name, live = true)
            p.interfaceManager.openDefaultTabs()
            p.location = HOME
            return p
        }

        fun tool(name: String) = Tools.all.first { it.name == name }
        fun step(vararg args: Pair<String, Any?>) = tool("env_step").run(mapOf(*args)) as Map<String, Any?>
        fun action(name: String, vararg args: Pair<String, Any?>) = mapOf("name" to name, "arguments" to mapOf(*args))
    }

    /** A tool call in a real-time world: off the game thread, while this thread runs the world's ticks. */
    private fun real(tool: String, player: String, vararg args: Pair<String, Any?>): Map<String, Any?> {
        val f = pool.submit<Any?> { tool(tool).run(mapOf("player" to player, *args)) }
        while (!f.isDone) { TestUtils.advanceTicks(1, false); Thread.sleep(5) }
        return try { f.get() as Map<String, Any?> } catch (e: ExecutionException) { throw e.cause!! }
    }

    @Test fun aLockstepWorldTicksOnlyWhenSteppedAndExactlyAsManyTicksAsAsked() {
        lockstep {
            val start = GameWorld.ticks
            Thread.sleep(300)
            assertEquals(start, GameWorld.ticks, "no request, no tick")
            Lockstep.step(7)
            assertEquals(start + 7, GameWorld.ticks)
            val r = step("ticks" to 5)
            assertEquals(listOf(start + 12, 5), listOf(r["tick"], r["ticks"]))
            assertEquals(5, step("ticks" to 3, "delay" to 2)["ticks"], "the delay's ticks and the step's")
            assertEquals(start + 17, GameWorld.ticks)
            assertEquals("lockstep", (tool("env_info").run(emptyMap()) as Map<String, Any?>)["mode"])
        }
    }

    @Test fun aRealTimeWorldRefusesEnvStepAndSaysWhatItIs() {
        assertFalse(Lockstep.on, "the test world's config has no lockstep key")
        assertThrows(ToolError::class.java) { step("ticks" to 1) }
        assertEquals("realtime", (tool("env_info").run(emptyMap()) as Map<String, Any?>)["mode"])
    }

    @Test fun walkingThroughEnvStepEndsWhereTheToolCallAndRealTicksEnd() {
        val target = HOME.transform(0, 3, 0)
        val there = agent("lswalkreal").use { p -> real("walk_to", "lswalkreal", "x" to target.x, "y" to target.y); Location(p.location.x, p.location.y, 0) }
        agent("lswalkstep").use { p ->
            lockstep {
                val before = GameWorld.ticks
                val r = step("player" to "lswalkstep", "action" to action("walk_to", "x" to target.x, "y" to target.y), "ticks" to 12)
                assertEquals(12, GameWorld.ticks - before, "the walk's own waiting is inside the step's ticks")
                assertEquals(there, Location(p.location.x, p.location.y, 0))
                assertEquals(target, p.location, "and that is the tile asked for")
                val o = r["observation"] as Map<String, Any?>
                assertEquals(listOf(target.x, target.y), listOf(o["x"], o["y"]))
                assertTrue("skills" in o && "nearby" in o, "the observation is observe's")
                assertTrue((r["events"] as List<Map<String, Any?>>).any { it["kind"] == "arrived" }, "${r["events"]}")
            }
        }
    }

    @Test fun eatingThroughEnvStepHealsAsTheToolCallAndRealTicksDo() {
        fun hungry(name: String) = agent(name).also { it.skills.setStaticLevel(Skills.HITPOINTS, 20); it.skills.lifepoints = 5; it.inventory.add(Item(Items.SHRIMPS_315)) }
        val healed = hungry("lseatreal").use { p -> real("inventory_option", "lseatreal", "item" to "Shrimps", "option" to "Eat"); p.skills.lifepoints }
        assertTrue(healed > 5, "the real-time call ate: $healed")
        hungry("lseatstep").use { p ->
            lockstep {
                step("player" to "lseatstep", "action" to action("inventory_option", "item" to "Shrimps", "option" to "Eat"), "ticks" to 4)
                assertEquals(healed, p.skills.lifepoints)
                assertEquals(0, p.inventory.getAmount(Items.SHRIMPS_315))
            }
        }
    }

    @Test fun aSkillingActionThroughEnvStepGivesTheSameXpAndItsEvent() {
        fun digger(name: String) = agent(name).also { it.inventory.add(Item(Items.BONES_526)) }
        val xp = digger("lsburyreal").use { p -> real("inventory_option", "lsburyreal", "item" to "Bones", "option" to "Bury"); p.skills.getExperience(Skills.PRAYER) }
        assertTrue(xp > 0.0, "the real-time call buried the bones")
        digger("lsburystep").use { p ->
            lockstep {
                val first = step("player" to "lsburystep", "ticks" to 1) // the step before: what it returned is not returned again
                val r = step("player" to "lsburystep", "action" to action("inventory_option", "item" to "Bones", "option" to "Bury"), "ticks" to 6)
                assertEquals(xp, p.skills.getExperience(Skills.PRAYER))
                val events = r["events"] as List<Map<String, Any?>>
                assertTrue(events.any { it["kind"] == "xp" && it["skill"] == "Prayer" && it["gained"] == xp.toInt() }, "$events")
                assertTrue(events.all { (it["seq"] as Long) > ((first["observation"] as Map<String, Any?>)["seq"] as Long) }, "only events since the last step")
            }
        }
    }

    @Test fun aWaitLongerThanTheStepComesBackInProgressAndLaterStepsCarryItOn() {
        val target = HOME.transform(0, 3, 0)
        agent("lsslow").use { p ->
            lockstep {
                val before = GameWorld.ticks
                val r = step("player" to "lsslow", "action" to action("walk_to", "x" to target.x, "y" to target.y), "ticks" to 1)
                assertEquals("in_progress", (r["action"] as Map<String, Any?>)["result"])
                assertEquals(1, GameWorld.ticks - before)
                assertFalse(p.location == target)
                step("player" to "lsslow", "ticks" to 8)
                assertEquals(target, p.location, "the walk went on with no further action")
                // a plain tool call spends no ticks: a read answers at once, a click is queued and comes back in progress
                val at = GameWorld.ticks
                assertEquals(target.y, (Env.call(tool("observe"), mapOf("player" to "lsslow")) as Map<String, Any?>)["y"])
                assertEquals("in_progress", (Env.call(tool("walk_to"), mapOf("player" to "lsslow", "x" to HOME.x, "y" to HOME.y)) as Map<String, Any?>)["result"])
                assertEquals(at, GameWorld.ticks)
            }
        }
    }

    @Test fun aDelayLandsTheActionThatManyTicksLater() {
        fun hungry(name: String) = agent(name).also { it.skills.setStaticLevel(Skills.HITPOINTS, 20); it.skills.lifepoints = 5; it.inventory.add(Item(Items.SHRIMPS_315)) }
        hungry("lsdelay").use { p ->
            lockstep {
                // three ticks of delay and none after: the click is queued as the step ends, and the food is still there
                step("player" to "lsdelay", "action" to action("inventory_option", "item" to "Shrimps", "option" to "Eat"), "ticks" to 0, "delay" to 3)
                assertEquals(1, p.inventory.getAmount(Items.SHRIMPS_315))
                step("player" to "lsdelay", "ticks" to 2)
                assertEquals(0, p.inventory.getAmount(Items.SHRIMPS_315))
            }
        }
    }

    @Test fun concurrentStepsNeverInterleave() {
        lockstep {
            val start = GameWorld.ticks
            val spans = (1..8).map { pool.submit<List<Pair<Int, Int>>> { (1..5).map { step("ticks" to 200).let { r -> (r["tick"] as Int) to (r["ticks"] as Int) } } } }.flatMap { it.get() }
            assertTrue(spans.all { it.second == 200 }, "each caller saw exactly its own 200 ticks: $spans")
            assertEquals((1..40).map { start + it * 200 }, spans.map { it.first }.sorted(), "one step after another")
        }
    }

    @Test fun aRouteIsPlannedBeforeTheCallReturnsInLockstep() {
        platform.agent.nav.Nav.init()
        Lockstep.forced = true
        try {
            val plan = platform.agent.nav.Nav.plan(HOME, Location(3208, 3220, 2)) // Lumbridge castle's yard to its bank, two floors up
            assertTrue(plan.isDone, "planned where it was asked for, not on the planner's threads")
            assertTrue(plan.get().found)
        } finally { Lockstep.forced = null }
    }

    /** A paced seat's step (Env.paced) on a real-time world runs where a lockstep step reads and clicks: at the end of
     *  the tick, after its counter moved on, not in the agent layer's mid-tick slot (there every swing read a
     *  tick early, since 0 where training only ever saw 1). */
    @Test fun aTickEndJobOnARealTimeWorldRunsAfterItsTicksCounter() {
        val queued = java.util.concurrent.CompletableFuture<Pair<Int, java.util.concurrent.CompletableFuture<Int>>>()
        val listener = object : core.api.TickListener {
            override fun tick() { if (!queued.isDone) queued.complete(GameWorld.ticks to Agents.atTickEnd { GameWorld.ticks }) }
        }
        val tickMs = core.ServerConstants.TICK_MS
        Repository.players.filterNotNull().forEach { it.session.lastPing = Long.MAX_VALUE }
        Lockstep.forced = false; core.ServerConstants.TICK_MS = 20
        GameWorld.tickListeners.add(listener)
        val loop = MajorUpdateWorker()
        loop.start()
        try {
            val (mid, job) = queued.get(5, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(mid + 1, job.get(5, java.util.concurrent.TimeUnit.SECONDS), "run in the tick that queued it, after the counter moved on")
        } finally {
            loop.stop(); loop.worker.join(5000); GameWorld.tickListeners.remove(listener); core.ServerConstants.TICK_MS = tickMs; Lockstep.forced = null
        }
    }

    /** A paced seat's late step (Env.paced: its request came after the tick end it was meant for) runs at the next tick's
     *  start, before that tick's packets and listeners, where the world is as the last tick's end left it: waiting for the
     *  next tick end landed 3% of a 100 ms seat's clicks a tick late. */
    @Test fun aTickStartJobOnARealTimeWorldRunsBeforeTheNextTicksWork() {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val queued = java.util.concurrent.CompletableFuture<Pair<Int, java.util.concurrent.CompletableFuture<Pair<Int, Int>>>>()
        val listener = object : core.api.TickListener {
            override fun tick() {
                calls.incrementAndGet()
                if (!queued.isDone) queued.complete(GameWorld.ticks to Agents.atTickStart { GameWorld.ticks to calls.get() })
            }
        }
        val tickMs = core.ServerConstants.TICK_MS
        Repository.players.filterNotNull().forEach { it.session.lastPing = Long.MAX_VALUE }
        Lockstep.forced = false; core.ServerConstants.TICK_MS = 20
        GameWorld.tickListeners.add(listener)
        val loop = MajorUpdateWorker()
        loop.start()
        try {
            val (mid, job) = queued.get(5, java.util.concurrent.TimeUnit.SECONDS)
            val (tick, listened) = job.get(5, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(mid + 1, tick, "after the queuing tick's counter moved on")
            assertEquals(1, listened, "before the next tick's listeners ran")
        } finally {
            loop.stop(); loop.worker.join(5000); GameWorld.tickListeners.remove(listener); core.ServerConstants.TICK_MS = tickMs; Lockstep.forced = null
        }
    }
}
