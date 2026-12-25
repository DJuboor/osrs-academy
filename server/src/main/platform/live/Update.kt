package platform.live

import core.ServerConstants
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.system.SystemManager
import core.game.system.SystemState
import core.game.world.repository.Repository
import platform.agent.Mcp
import java.io.File
import kotlin.system.exitProcess

/**
 * POST /api/update {seconds, message}: the in-game update countdown `just ship` runs before it restarts the world, with
 * the ship's line. Only for the worlds' host's deploy script: the request carries the token in the world's data
 * (academy/update.token, written by deploy/stack.sh from the host's secrets, never in the repo). With no real player online
 * (bots, residents and the RL arena's fighters don't count) nothing starts and the answer's countdown is 0: the ship
 * restarts the world at once. Otherwise the engine's system update runs (the client's "System update in" timer, and a
 * chat line "Update in 2:00: <line>"); at zero the game saves everyone and stops, and the ship restarts it on the new build.
 *
 * The countdown drains: while it runs no new boss fight, Dungeoneering floor, minigame round, duel or trek starts ([refusal], at each
 * one's way in), and while a real player is still inside one ([inside]) it is held at [HOLD_S] or more, [EXTEND_S] at a
 * time, up to [CAP_S] from its start; once they are out (or at the cap) it runs out with a minute's warning at least.
 * GET /api/update (the same token) says how long is left and whether the world has saved everyone and stopped, which
 * the ship waits for.
 */
object Update {
    private fun token(): String? = File(ServerConstants.DATA_PATH ?: "data", "academy/update.token").takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    /** The longest a countdown runs, held for those inside and all. */
    const val CAP_S = 300
    /** While a real player is inside, the countdown never runs below this... */
    const val HOLD_S = 60
    /** ...and is set back to this when it would. */
    const val EXTEND_S = 120

    /** When this countdown started (wall clock), for [CAP_S]; 0 with none running. */
    @Volatile private var startedAt = 0L
    /** Whether the players inside were told the countdown waits for them (once a countdown). */
    private var told = false
    /** Set once the world has saved everyone and stopped (SystemTermination): the ship may restart it. */
    @Volatile @JvmStatic var saved = false

    /** People's characters: a person at a client, a person's character with the co-pilot at the controls, or one their
     *  own AI plays with no client (PlayerMcp: it reads the countdown's line in its tools' results). The last was taken
     *  for a resident, so a ship restarted its world at once and dropped its dungeon floor unwarned. */
    fun realPlayers(players: Iterable<Player?> = Repository.players): Int =
        players.count { it != null && real(it) }

    private fun real(p: Player) = p.isActive && (Actor.of(p).let { a -> a == Actor.PERSON || a == Actor.COPILOT } || platform.agent.PlayerMcp.headless(p.username))

    /** Seconds left of the update countdown; 0 with none running. */
    fun remaining(): Int {
        if (!SystemManager.isUpdating()) return 0
        val u = SystemManager.getUpdater()
        return ((u.delay - u.ticksPassed).coerceAtLeast(0) * ServerConstants.TICK_MS / 1000).toInt()
    }

    /** The countdown's line on a player's AI's every tool result while it runs (PlayerMcp.result); null with none. */
    fun line(): String? = remaining().takeIf { it > 0 }?.let {
        "the world restarts for an update in ${clock(it)}: your character and task are kept; carry on, and if a call is cut off call again about a minute after"
    }

    private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

    /** Whether an update's countdown runs: no new boss fight, floor or round starts (a minigame's lobby holds its next one). */
    @JvmStatic fun draining(): Boolean = SystemManager.isUpdating()

    /** Why a new [what] (boss fights, dungeon floors, a minigame's rounds) may not start now: an update's countdown runs. Null when it may. */
    @JvmStatic fun refusal(what: String): String? = if (draining()) "A system update is coming: no new $what until it's done." else null

    /** [refusal], told to [p]: true when refused. */
    @JvmStatic fun refuse(p: Player, what: String): Boolean = refusal(what)?.also { sendMessage(p, it) } != null

    /**
     * What [p] is inside that the restart would end, or null: a Dungeoneering floor, a boss room (a shared one or a
     * private copy), a minigame's game, a duel under way, a trek, or any other instance (a boss's lair, a minigame's
     * round, a quest's fight) but a house. Each kind drains (none starts, those under way finish) rather than being
     * saved and rebuilt at the next boot: a round or a fight is minutes long, the countdown waits five, and none of
     * their copies, NPCs and scores outlives its process.
     */
    fun inside(p: Player): String? = when {
        content.minigame.dungeoneering.Dungeon.of(p) != null -> "a dungeon floor"
        content.boss.instances.BossInstances.ROOMS.any { it.has(p.location) } || content.boss.instances.BossInstances.of(p) != null -> "a boss fight"
        Games.of(p) != null || content.minigame.troublebrewing.TroubleBrewing.teamOf(p) != null
            || content.minigame.greatorbproject.OrbProjSession.active?.participants?.contains(p) == true -> "a minigame round"
        p.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java)?.let { it.acceptState >= 7 } == true -> "a duel"
        content.minigame.templetrekking.TempleTrekking.trek(p) != null -> "a trek"
        p.location.region is core.game.world.map.build.DynamicRegion && p.zoneMonitor.zones.none { it.zone is content.skill.construction.HouseZone } -> "an instance"
        else -> null
    }

    /** Each tick (LiveLayer): while a real player is inside, the countdown is held, up to [CAP_S]. */
    fun tick(now: Long = System.currentTimeMillis()) {
        if (!SystemManager.isUpdating()) { startedAt = 0L; told = false; return }
        if (startedAt == 0L) startedAt = now
        val left = remaining()
        if (left >= HOLD_S) return
        val room = ((startedAt + CAP_S * 1000L - now) / 1000).toInt()
        if (room <= left) return
        val inside = Repository.players.filter { it != null && real(it) && inside(it) != null }
        if (inside.isEmpty()) return
        hold(minOf(EXTEND_S, room))
        if (!told) {
            told = true
            for (p in Repository.players) if (p != null && p.isActive)
                sendMessage(p, "<col=ff0000>The update waits up to ${CAP_S / 60} minutes for the boss fights, dungeon floors and minigame rounds under way to end; no new ones start.</col>")
        }
    }

    /** The countdown set to [seconds] from now, and every client's timer with it. */
    private fun hold(seconds: Int) {
        val u = SystemManager.getUpdater()
        val ticks = (seconds * 1000L / ServerConstants.TICK_MS).toInt()
        u.delay = u.ticksPassed + ticks
        for (p in Repository.players) if (p != null && p.isActive) show(p)
    }

    /** [p]'s client shows what is left of the countdown, while one runs. */
    fun show(p: Player) {
        if (!SystemManager.isUpdating()) return
        // the client counts its timer in 600 ms ticks whatever the world's tick (SystemUpdate.notifyPlayers)
        val u = SystemManager.getUpdater()
        p.packetDispatch.sendSystemUpdate(((u.delay - u.ticksPassed).toLong() * ServerConstants.TICK_MS / 600).toInt())
    }

    /** On the game thread: start the update timer when a real player is online; the countdown started, in seconds (0: none). */
    fun countdown(seconds: Int, message: String?): Int {
        if (SystemManager.isUpdating()) return remaining() // one ship at a time: the timer already runs
        if (realPlayers() == 0) return 0
        if (ServerConstants.UPDATE_CHAT_LINE) for (p in Repository.players) if (p != null && p.isActive) {
            sendMessage(p, "<col=ff0000>Update in ${clock(seconds)}${if (message != null) ": $message" else "."}</col>")
        }
        SystemManager.getUpdater().setCountdown((seconds * 1000L / ServerConstants.TICK_MS).toInt())
        SystemManager.flag(SystemState.UPDATING)
        // the update ends in the game's termination (everyone saved, the process left up for the ship's restart onto the
        // new build); a ship that dies before its restart would leave the world down, so the process exits a minute later
        // and Docker brings it back
        Thread {
            while (SystemManager.isUpdating()) Thread.sleep(1000)
            if (SystemManager.isTerminated()) { Thread.sleep(60_000); exitProcess(0) }
        }.apply { isDaemon = true; name = "update-exit" }.start()
        return seconds
    }

    fun register() {
        Mcp.context("/api/update") { ex ->
            try {
                val want = token()
                if (want == null || !java.security.MessageDigest.isEqual((ex.requestHeaders.getFirst("X-Update-Token") ?: "").toByteArray(), want.toByteArray())) return@context Http.json(ex, mapOf("error" to "forbidden"), 403)
                if (ex.requestMethod == "GET") return@context Http.json(ex, mapOf("updating" to SystemManager.isUpdating(), "remaining" to remaining(), "saved" to saved) + platform.relay.Crossing.status())
                if (ex.requestMethod != "POST") return@context Http.json(ex, mapOf("error" to "POST"), 405)
                if (ex.requestURI.path == "/api/update/handover") {
                    val to = Http.query(ex)["to"]?.toIntOrNull() ?: return@context Http.json(ex, mapOf("error" to "to: the next server's port"), 400)
                    val no = platform.relay.Crossing.start(to)
                    return@context Http.json(ex, if (no != null) mapOf("error" to no) else platform.relay.Crossing.status(), if (no != null) 409 else 200)
                }
                val body = Http.body(ex)
                val seconds = (body["seconds"] as? Number)?.toInt()?.coerceIn(10, 600) ?: 120
                val message = body["message"]?.toString()?.take(200)?.takeIf { it.isNotBlank() }
                val started = platform.agent.Agents.onGame { realPlayers() to countdown(seconds, message) }.get(5, java.util.concurrent.TimeUnit.SECONDS)
                Http.json(ex, mapOf("players" to started.first, "countdown" to started.second, "message" to message))
            } catch (e: Throwable) {
                try { Http.json(ex, mapOf("error" to e.toString()), 500) } catch (_: Exception) { ex.close() }
            }
        }
    }
}
