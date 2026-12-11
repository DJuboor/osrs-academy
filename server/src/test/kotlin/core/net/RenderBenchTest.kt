package core.net

import MockSession
import TestUtils
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.update.MapChunkRenderer
import core.game.world.update.RenderPass
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ChatMessage
import core.game.world.update.flag.context.HitMark
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * The render phase (UpdateSequence.run: every player's player update, NPC update and map chunks) with 1,000 and 2,000
 * players in a town, before (LegacyRender, each observer encoding every block) and after, printed as BENCH lines (no
 * assertion on speed). Run it alone: `deploy/ship/host-test.sh RenderBenchTest`; the lines are appended to
 * `server/target/bench.txt` there.
 */
class RenderBenchTest {
    companion object {
        init { if (askedFor()) TestUtils.preTestSetup() }
        fun askedFor() = core.rl.LockstepBenchTest.askedFor("RenderBenchTest")
    }

    private val town = Location.create(3190, 3405, 0) // Varrock's square and the streets round it, 48 tiles a side
    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }

    private val modes = listOf<Pair<String, (List<Player>) -> Unit>>(
        "before (each observer encodes)" to { ps -> for (p in ps) { p.session.write(packet(225, LegacyRender.players(p))); p.session.write(packet(32, LegacyRender.npcs(p))); LegacyRender.chunks(p) } },
        "before, player updates alone" to { ps -> for (p in ps) p.session.write(packet(225, LegacyRender.players(p))) },
        "before, NPC updates alone" to { ps -> for (p in ps) p.session.write(packet(32, LegacyRender.npcs(p))) },
        "before, map chunks alone" to { ps -> for (p in ps) LegacyRender.chunks(p) },
        "after, map chunks alone" to { ps -> for (p in ps) MapChunkRenderer.render(p) },
        "after, 1 thread" to pass(1),
        "after, 4 threads (the public host's cores)" to pass(4),
        "after, every core" to pass(Runtime.getRuntime().availableProcessors()),
    )

    /** UpdateSequence.run's render on [threads] threads. */
    private fun pass(threads: Int): (List<Player>) -> Unit = { ps ->
        RenderPass.threads = threads
        RenderPass.begin()
        ps.forEach { RenderPass.add(it, false) }
        RenderPass.end()
    }

    private fun packet(opcode: Int, bytes: ByteArray) = core.net.packet.IoBuffer(opcode, core.net.packet.PacketHeader.SHORT, java.nio.ByteBuffer.wrap(bytes).position(bytes.size) as java.nio.ByteBuffer)

    @Test fun bench() {
        org.junit.jupiter.api.Assumptions.assumeTrue(askedFor(), "run alone, by name")
        say("render bench: ${Runtime.getRuntime().availableProcessors()} cores available")
        val rnd = Random(1)
        val ps = ArrayList<Player>()
        val ns = (0 until 60).map { NPC(listOf(1, 2, 3, 41)[it % 4], town.transform(rnd.nextInt(48), rnd.nextInt(48), 0)).also { n -> n.init() } }
        for (count in listOf(1_000, 2_000)) {
            while (ps.size < count) ps += TestUtils.getMockPlayer("bench${ps.size}").also { it.location = town.transform(rnd.nextInt(48), rnd.nextInt(48), 0) }
            repeat(60) { tick(rnd, ps, ns, modes.last().second) } // views fill (ten adds a tick) and the JIT warms
            for ((name, render) in modes) {
                repeat(10) { tick(rnd, ps, ns, render) }
                val ms = (0 until 40).map { tick(rnd, ps, ns, render) }.sorted()
                say("render phase, $count players in a town, $name: mean ${"%.1f".format(ms.average())} ms, median ${"%.1f".format(ms[ms.size / 2])}, worst ${"%.1f".format(ms.last())}" +
                    " (views ${ps.sumOf { it.renderInfo.localPlayers.size } / ps.size} players, ${ps.sumOf { it.renderInfo.localNPCs.size } / ps.size} NPCs on average)")
            }
        }
    }

    /** A tick of a town: a third walk or run, some talk, fight and animate; then the render, timed, in ms. */
    private fun tick(rnd: Random, ps: List<Player>, ns: List<NPC>, render: (List<Player>) -> Unit): Double {
        for (p in ps) {
            p.walkingQueue.reset()
            if (rnd.nextInt(3) == 0) { p.walkingQueue.setRunning(rnd.nextBoolean()); p.walkingQueue.addPath(clamp(p.location.x + rnd.nextInt(-2, 3), town.x), clamp(p.location.y + rnd.nextInt(-2, 3), town.y)) }
            p.walkingQueue.update()
            if (rnd.nextInt(20) == 0) p.updateMasks.register(EntityFlag.Chat, ChatMessage(p, "selling lobbies ${rnd.nextInt(1000)}", 0, 0))
            if (rnd.nextInt(10) == 0) p.updateMasks.register(EntityFlag.Animate, Animation(rnd.nextInt(800, 900), 0))
            if (rnd.nextInt(20) == 0) p.updateMasks.register(EntityFlag.PrimaryHit, HitMark(rnd.nextInt(10), 1, p))
            if (rnd.nextInt(100) == 0) p.updateAppearance()
        }
        for (n in ns) {
            n.walkingQueue.reset()
            if (rnd.nextInt(4) == 0) n.walkingQueue.addPath(clamp(n.location.x + rnd.nextInt(-2, 3), town.x), clamp(n.location.y + rnd.nextInt(-2, 3), town.y))
            n.walkingQueue.update()
        }
        val start = System.nanoTime()
        render(ps)
        val ms = (System.nanoTime() - start) / 1e6
        ps.forEach { it.reset(); (it.session as MockSession).clear() }
        ns.forEach { it.reset() }
        return ms
    }

    private fun clamp(v: Int, lo: Int) = v.coerceIn(lo, lo + 47)
}
