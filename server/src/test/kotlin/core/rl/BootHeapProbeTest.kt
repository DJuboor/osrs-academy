package core.rl

import TestUtils
import core.ServerConstants
import core.cache.Cache
import core.cache.def.impl.SceneryDefinition
import core.game.system.config.ConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test

/**
 * The boot's probe: live heap after a forced collection at each stage of a boot, as far as the test harness can
 * take one (no database, no network), printed as BENCH lines. It needs a JVM nothing has booted in, so run it alone:
 * `deploy/ship/host-test.sh BootHeapProbeTest`; beside other classes it is skipped. The lines are appended to
 * `server/target/bench.txt`. A lean world's boot: `MVN_ARGS=-Dlean=true deploy/ship/host-test.sh BootHeapProbeTest`.
 */
class BootHeapProbeTest {
    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }
    private var last = 0L
    private var lastAt = System.nanoTime()

    private fun stage(name: String, run: () -> Unit) {
        try { run() } catch (e: Throwable) { say("heap  $name: FAILED ${e.javaClass.simpleName}: ${e.message}"); return }
        val ms = (System.nanoTime() - lastAt) / 1_000_000
        repeat(3) { System.gc(); Thread.sleep(150) }
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        say("heap  ${name.padEnd(34)} ${used.toString().padStart(5)} MB (+${used - last}), ${ms} ms; regions ${RegionManager.regionCache.size}")
        last = used; lastAt = System.nanoTime()
    }

    @Test fun probe() {
        Assumptions.assumeTrue(LockstepBenchTest.askedFor("BootHeapProbeTest"), "run alone, by name: it boots the JVM its own way")
        Assumptions.assumeTrue(ServerConstants.DATA_PATH == null, "another class booted this JVM already")
        if (System.getProperty("lean") == "true") platform.rl.Lean.forced = true
        say("boot of a ${if (platform.rl.Lean.on) "lean" else "full"} world")
        stage("start") {}
        stage("config") { ServerConfigParser.parse(TestUtils::class.java.getResource("test.conf")) }
        stage("Cache.init") { Cache.init(ServerConstants.CACHE_PATH) }
        stage("ConfigParser.prePlugin") { ConfigParser().prePlugin() }
        stage("scanClasspath") { ClassScanner.scanClasspath() }
        stage("loadPureInterfaces") { ClassScanner.loadPureInterfaces() }
        stage("loadTimers") { ClassScanner.loadTimers() }
        stage("loadSideEffectfulPlugins") { ClassScanner.loadSideEffectfulPlugins() }
        stage("scan released") { ClassScanner.scanResults.close() }
        stage("ConfigParser.postPlugin") { ConfigParser().postPlugin() }
        // the planner build's own peak, which sets the smallest -Xmx a world boots in (the line after it is only what the
        // planner keeps): live heap sampled by forced collections while it runs
        val building = java.util.concurrent.atomic.AtomicBoolean(true)
        val live = java.util.concurrent.atomic.AtomicLong()
        val sampler = Thread {
            val rt = Runtime.getRuntime()
            while (building.get()) { System.gc(); live.accumulateAndGet(rt.totalMemory() - rt.freeMemory()) { a, b -> maxOf(a, b) }; Thread.sleep(100) }
        }.apply { isDaemon = true; start() }
        stage("NavStartup (planner's map)") { platform.agent.nav.Nav.init() }
        building.set(false); sampler.join()
        say("peak  NavStartup: live heap at most ${live.get() / (1024 * 1024)} MB while it built; map copy ${platform.agent.nav.Nav.map!!.bytes / (1024 * 1024)} MB, ${platform.agent.nav.Nav.graph!!.edges.size} edges, built in ${platform.agent.nav.Nav.buildMillis} ms")
        stage("examine preload (not in lean)") { SceneryDefinition.getDefinitions().values.forEach { it.examine } }
    }
}
