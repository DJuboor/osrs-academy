package core.game.world.update

import core.api.log
import core.game.node.entity.player.Player
import core.net.packet.IoBuffer
import core.tools.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * academy: a tick's render on all cores. Player.update queues each player between [begin] and [end]; [end] builds every
 * queued player's player and NPC update packets on a fixed pool (each packet reads the tick's state, writes only its
 * own player's RenderInfo, and shares the other entities' blocks through UpdateMasks.writeShared), then, on the game
 * thread and in the players' order, sends them and renders each player's map chunks, as Player.update did one player
 * at a time (185 ms of a 296 ms tick at 1,250 people on a 4-core host, all on the game thread). A still view's chunk
 * updates are built with them (MapChunkRenderer.built) and sent in its turn.
 */
object RenderPass {
    /** The threads that build a render's packets, the game thread one of them: the host's cores (a bench sets fewer). */
    @JvmStatic var threads = Runtime.getRuntime().availableProcessors()

    /** Below this many players a render stays on the game thread: a lockstep world's few gain nothing from a hand-off. */
    private const val PARALLEL_MIN = 16

    /** The players a thread takes at a time. */
    private const val CHUNK = 8

    private val pool by lazy {
        Executors.newFixedThreadPool(maxOf(1, Runtime.getRuntime().availableProcessors() - 1)) { r -> Thread(r, "render").apply { isDaemon = true } }
    }

    private var open = false
    private val players = ArrayList<Player>()
    private val headless = ArrayList<Boolean>()

    /** A render starts: one frame of shared blocks (UpdateMasks.nextFrame), and players queue until [end]. */
    @JvmStatic fun begin() {
        UpdateMasks.nextFrame()
        players.clear()
        headless.clear()
        open = true
    }

    /** [player]'s updates (Player.update): queued in a render, built and sent at once outside one. [undrawn] players
     *  get no player update and their map chunks only kept awake (MapChunkRenderer's send). */
    @JvmStatic fun add(player: Player, undrawn: Boolean) {
        if (open) {
            players += player
            headless += undrawn
            return
        }
        UpdateMasks.nextFrame()
        send(player, undrawn, if (undrawn) null else PlayerRenderer.build(player), NPCRenderer.build(player))
    }

    /** Builds the queued players' packets on [threads] threads, then sends them in order. */
    @JvmStatic fun end() {
        open = false
        val n = players.size
        val playerUpdates = arrayOfNulls<IoBuffer>(n)
        val npcUpdates = arrayOfNulls<IoBuffer>(n)
        val chunkUpdates = arrayOfNulls<List<IoBuffer>>(n)
        val failed = arrayOfNulls<Throwable>(n)
        val flagChanges = core.game.world.map.RegionChunk.flagChanges
        platform.live.TickTimes.part("render_build") { forEach(n) { i ->
            try {
                if (!headless[i]) {
                    playerUpdates[i] = PlayerRenderer.build(players[i])
                    chunkUpdates[i] = MapChunkRenderer.built(players[i]) // a still view's chunk updates, sent below in its turn
                }
                npcUpdates[i] = NPCRenderer.build(players[i])
            } catch (t: Throwable) {
                failed[i] = t
            }
        } }
        platform.live.TickTimes.part("render_send") { for (i in 0 until n) {
            val error = failed[i]
            if (error != null) {
                log(RenderPass::class.java, Log.ERR, "Render of ${players[i].name} failed: $error")
                error.printStackTrace()
                continue
            }
            // the chunk updates built above, while no chunk's flags changed since (a send before this one may wake a region)
            send(players[i], headless[i], playerUpdates[i], npcUpdates[i]!!, chunkUpdates[i]?.takeIf { core.game.world.map.RegionChunk.flagChanges == flagChanges })
        } } // academy: render_build on all cores, render_send on the game thread (TickTimes' parts, on /metrics)
        players.clear()
        headless.clear()
    }

    private fun send(player: Player, undrawn: Boolean, playerUpdate: IoBuffer?, npcUpdate: IoBuffer, chunkUpdates: List<IoBuffer>? = null) {
        if (playerUpdate != null) player.session.write(playerUpdate)
        player.session.write(npcUpdate)
        MapChunkRenderer.render(player, !undrawn, chunkUpdates)
        platform.live.Watch.render(player) // academy: the clients watching it, after its chunks (a new one's snapshot holds this tick's)
    }

    /** [body] for 0 until [n], on up to [threads] threads taking [chunk] at a time; returns when all are done. Also the
     *  tick's other work on these threads (core.game.interaction.PathPrefetch). */
    internal fun forEach(n: Int, chunk: Int = CHUNK, body: (Int) -> Unit) {
        val workers = minOf(threads, (n + chunk - 1) / chunk)
        if (n < PARALLEL_MIN || workers <= 1) {
            for (i in 0 until n) body(i)
            return
        }
        val next = AtomicInteger()
        val work = Runnable {
            while (true) {
                val start = next.getAndAdd(chunk)
                if (start >= n) break
                for (i in start until minOf(n, start + chunk)) body(i)
            }
        }
        allCores = true
        try {
            val helpers = (1 until workers).map { pool.submit(work) }
            work.run()
            helpers.forEach { it.get() }
        } finally {
            allCores = false
            synchronized(cores) { cores.notifyAll() }
        }
    }

    /** Whether the tick's work is on every core now ([forEach]), the tick thread waiting on it. */
    @Volatile @JvmStatic var allCores = false
        private set
    private val cores = Object()

    /**
     * academy: on a thread of the tick's side work (the travel planner's searches): returns once the tick's work is off
     * the cores ([allCores]), with the ms it waited. A tick waits for its slowest share, so a planner thread holding a core
     * while the render, the paths and the autosaves run made the whole tick later; between those bursts the tick is one
     * thread and the cores are the planners'.
     */
    @JvmStatic fun waitOut(): Long {
        if (!allCores) return 0
        val start = System.nanoTime()
        synchronized(cores) { while (allCores) cores.wait(20) }
        return (System.nanoTime() - start) / 1_000_000
    }
}
