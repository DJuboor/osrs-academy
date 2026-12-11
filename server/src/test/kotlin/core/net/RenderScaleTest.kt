package core.net

import MockSession
import TestUtils
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.update.RenderPass
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ChatMessage
import core.game.world.update.flag.context.HitMark
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import kotlin.random.Random

/**
 * The render phase (RenderPass: every player's player update, NPC update and map chunks) on the public host's four
 * threads with players in view of each other: 1,000 spread over four towns, and 200 crowded in one spot, each a third
 * stepping or running each tick, some talking, fighting, animating and changing their look (RenderBenchTest's crowd).
 * Its mean ms a render, with the part built on all cores and the part sent on the game thread, is printed as a BENCH
 * line and held under a bound well above it (55-88 ms at 1,000 people on the public host). Out of the
 * gate: `MVN_ARGS=-Dbench=1 deploy/ship/host-test.sh RenderScaleTest`.
 */
@EnabledIfSystemProperty(named = "bench", matches = ".+")
class RenderScaleTest {
    companion object {
        init { TestUtils.preTestSetup(); core.game.world.map.RegionChunk.dirtyListener = core.game.world.update.ChunkUpdateTracker } // a tick's end clears the chunks it flagged, as a world's start sets up
        private val TOWNS = listOf(Location(3190, 3405, 0), Location(2965, 3380, 0), Location(3222, 3218, 0), Location(3093, 3494, 0))
        private val GE = Location(3160, 3484, 0)
    }

    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }

    @Test fun thousandInFourTowns() {
        val rnd = Random(3)
        val ps = (0 until 1_000).map { i -> TestUtils.getMockPlayer("rs4t$i").also { it.location = TOWNS[i % 4].transform(rnd.nextInt(24), rnd.nextInt(24), 0) } }
        try { check("1,000 players in four towns", ps, rnd, 24, 150.0) } finally { ps.forEach { it.close() } }
    }

    @Test fun twoHundredCrowded() {
        val rnd = Random(4)
        val ps = (0 until 200).map { i -> TestUtils.getMockPlayer("rsc$i").also { it.location = GE.transform(rnd.nextInt(8), rnd.nextInt(8), 0) } }
        try { check("200 players crowded in one spot", ps, rnd, 8, 60.0) } finally { ps.forEach { it.close() } }
    }

    private fun check(name: String, ps: List<Player>, rnd: Random, side: Int, boundMs: Double) {
        RenderPass.threads = 4
        repeat(60) { tick(rnd, ps, side) } // views fill (ten adds a tick) and the JIT warms
        platform.live.TickTimes.totals(clear = true)
        val ms = (0 until 40).map { tick(rnd, ps, side) }.sorted()
        val mean = ms.average()
        @Suppress("UNCHECKED_CAST") val us = platform.live.TickTimes.totals()["us_per_tick"] as Map<String, Double>
        say("render scale, $name, 4 threads: mean ${"%.1f".format(mean)} ms, median ${"%.1f".format(ms[ms.size / 2])}, worst ${"%.1f".format(ms.last())}" +
            " (build ${"%.1f".format((us["render_build"] ?: 0.0) / 40_000)}, send ${"%.1f".format((us["render_send"] ?: 0.0) / 40_000)};" +
            " views ${ps.sumOf { it.renderInfo.localPlayers.size } / ps.size} players on average)")
        assertTrue(mean < boundMs, "$name: render mean $mean ms, bound $boundMs")
    }

    /** A tick: a third step or run, some talk, fight, animate and change their look; then the render, timed, in ms. */
    private fun tick(rnd: Random, ps: List<Player>, side: Int): Double {
        for (p in ps) {
            p.walkingQueue.reset()
            val home = p.getAttribute("rs-home", p.location).also { h -> p.setAttribute("rs-home", h) }
            if (rnd.nextInt(3) == 0) {
                p.walkingQueue.setRunning(rnd.nextBoolean())
                p.walkingQueue.addPath((p.location.x + rnd.nextInt(-2, 3)).coerceIn(home.x - side, home.x + side), (p.location.y + rnd.nextInt(-2, 3)).coerceIn(home.y - side, home.y + side))
            }
            p.walkingQueue.update()
            p.playerFlags.lastSceneGraph = home // a person's scene stays put while it wanders this little (a mock's follows each step)
            if (rnd.nextInt(20) == 0) p.updateMasks.register(EntityFlag.Chat, ChatMessage(p, "selling lobbies ${rnd.nextInt(1000)}", 0, 0))
            if (rnd.nextInt(10) == 0) p.updateMasks.register(EntityFlag.Animate, Animation(rnd.nextInt(800, 900), 0))
            if (rnd.nextInt(20) == 0) p.updateMasks.register(EntityFlag.PrimaryHit, HitMark(rnd.nextInt(10), 1, p))
            if (rnd.nextInt(100) == 0) p.updateAppearance()
        }
        val start = System.nanoTime()
        RenderPass.begin()
        ps.forEach { RenderPass.add(it, false) }
        RenderPass.end()
        val ms = (System.nanoTime() - start) / 1e6
        ps.forEach { it.reset(); (it.session as MockSession).clear() }
        core.game.world.update.ChunkUpdateTracker.resetAll() // as a tick's end does (UpdateSequence.end)
        return ms
    }
}
