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
 */
object Update {
    private fun token(): String? = File(ServerConstants.DATA_PATH ?: "data", "academy/update.token").takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    /** People's characters: a person at a client, a person's character with the co-pilot at the controls, or one their
     *  own AI plays with no client (PlayerMcp: it reads the countdown's line in its tools' results). The last was taken
     *  for a resident, so a ship restarted its world at once and dropped its dungeon floor unwarned. */
    fun realPlayers(players: Iterable<Player?> = Repository.players): Int =
        players.count { it != null && it.isActive && (Actor.of(it).let { a -> a == Actor.PERSON || a == Actor.COPILOT } || platform.agent.PlayerMcp.headless(it.username)) }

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

    /** On the game thread: start the update timer when a real player is online; the countdown started, in seconds (0: none). */
    fun countdown(seconds: Int, message: String?): Int {
        if (SystemManager.isUpdating()) return seconds // one ship at a time: the timer already runs
        if (realPlayers() == 0) return 0
        val time = "%d:%02d".format(seconds / 60, seconds % 60)
        for (p in Repository.players) if (p != null && p.isActive) {
            sendMessage(p, "<col=ff0000>Update in $time${if (message != null) ": $message" else "."}</col>")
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
                if (ex.requestMethod != "POST") return@context Http.json(ex, mapOf("error" to "POST"), 405)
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
