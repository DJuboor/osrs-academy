package platform.agent

import core.ServerConstants
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * The AIs ride a world's restart (a ship's update, or any stop): at the stop, before the players are saved
 * (SystemTermination), what they were doing goes to academy/ai-restart.json, and every parked wait (copilot_wait,
 * wait_event, a trip) and every call waiting for its tick is answered with [ANSWER] instead of a dropped connection;
 * from then on every call to /mcp gets the same answer. At the next boot the file is read once and deleted
 * ([restore]): each character a player's own AI played with no client logs back in as its `login` does (PlayerMcp),
 * each an operator's agent played (a resident, the harness) logs back in with its key working again (Agents), so the
 * AI's next call finds it in the world and its `since` reads on; and each co-pilot session not stopped comes back as
 * its person's client rejoins (Copilot). A fight session or a travel_to trip under way at the stop starts again once its
 * character is back (Fights, nav.Nav): the same target and stop condition, the same goal; each AI-driven character's
 * idle counts (Idle) go on as it is back. A file older than [KEEP_MS]
 * is a world that stayed down: nothing in it comes back.
 */
object Restart {
    /** About how long a world is away over a restart, its new build's boot with it. */
    const val RETRY_S = 30
    const val MESSAGE = "the world is restarting for an update: call again in $RETRY_S s; your character and task are kept"
    val ANSWER: Map<String, Any?> = mapOf("restarting" to true, "retry_after" to RETRY_S, "message" to MESSAGE)

    /** A call's game work that no tick will run: the world stopped ([stopping]). Its caller is answered [ANSWER]. */
    class Stopped : RuntimeException(MESSAGE)
    const val KEEP_MS = 15 * 60_000L

    /** Set at the stop: the game no longer ticks, so a call would only wait for it. */
    @Volatile var stopped = false; internal set
    @Volatile var file: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/ai-restart.json") }

    /** At the stop, before the players are saved and cleared (SystemTermination.terminate). */
    @JvmStatic fun stopping() {
        if (platform.rl.Lockstep.on || stopped) return
        stopped = true
        try {
            val file = file(); val copilot = Copilot.kept(); val clientless = PlayerMcp.kept(); val agents = Agents.kept()
            val fights = Fights.kept(); val trips = platform.agent.nav.Nav.stopping(); val idle = Agents.idleKept(); val held = platform.live.FleetOrders.kept()
            if (copilot.isEmpty() && clientless.isEmpty() && agents.isEmpty() && fights.isEmpty() && trips.isEmpty() && idle.isEmpty() && held.isEmpty()) file.delete()
            else {
                file.parentFile.mkdirs()
                // the agents' keys are in it: the world's own user's alone, as the operator token beside it
                val tmp = File(file.path + ".new").also { it.delete() }
                java.nio.file.Files.createFile(tmp.toPath(), java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")))
                tmp.writeText(JSONObject.toJSONString(mapOf("savedAt" to System.currentTimeMillis(), "copilot" to copilot, "clientless" to clientless, "agents" to agents,
                    "fights" to fights, "trips" to trips, "idle" to idle, "held" to held)))
                tmp.renameTo(file)
            }
            core.api.log(Restart::class.java, core.tools.Log.INFO, "kept over the restart: ${copilot.size} co-pilot sessions, ${clientless.size} clientless characters, ${agents.size} agents, ${fights.size} fights, ${trips.size} trips")
        } catch (e: Exception) { core.api.log(Restart::class.java, core.tools.Log.ERR, "the AIs' sessions were not kept: $e") }
        Waits.answerAll(ANSWER)
        Agents.refuseQueued()
    }

    /** Done once the characters their AIs play with no client are back in the world; null where none are awaited. */
    @Volatile private var back: java.util.concurrent.CompletableFuture<Unit>? = null
    /** At boot, before a call can come: [restore] follows. */
    fun expect() { back = java.util.concurrent.CompletableFuture() }
    /** Waits for those characters a moment: a call of theirs that comes before them is answered as they are in. */
    fun awaitBack() { try { back?.get(10, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) {} }

    /** At boot, once the world ticks: the file read once and deleted. */
    fun restore(now: Long = System.currentTimeMillis()) {
        val logins = ArrayList<java.util.concurrent.CompletableFuture<*>>()
        try { read(now, logins) } finally {
            java.util.concurrent.CompletableFuture.allOf(*logins.toTypedArray()).whenComplete { _, _ -> back?.complete(Unit) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun read(now: Long, logins: MutableList<java.util.concurrent.CompletableFuture<*>>) {
        stopped = false
        val f = file().takeIf { it.isFile } ?: return
        val kept = try { JSONParser().parse(f.readText()) as Map<String, Any?> } catch (e: Exception) { null }
        f.delete()
        if (kept == null || now - ((kept["savedAt"] as? Number)?.toLong() ?: 0L) > KEEP_MS) return
        val copilot = (kept["copilot"] as? List<Map<String, Any?>>).orEmpty()
        val clientless = (kept["clientless"] as? List<Map<String, Any?>>).orEmpty()
        val agents = (kept["agents"] as? List<Map<String, Any?>>).orEmpty()
        val fights = (kept["fights"] as? List<Map<String, Any?>>).orEmpty()
        val trips = (kept["trips"] as? List<Map<String, Any?>>).orEmpty()
        val idle = (kept["idle"] as? List<Map<String, Any?>>).orEmpty()
        core.api.log(Restart::class.java, core.tools.Log.INFO, "back from the restart: ${copilot.size} co-pilot sessions, ${clientless.size} clientless characters, ${agents.size} agents, ${fights.size} fights, ${trips.size} trips")
        // held before anything logs in: a paused character's AI does not get a call in first
        val held = (kept["held"] as? List<Map<String, Any?>>).orEmpty()
        held.forEach { platform.live.FleetOrders.keep(it) }
        for (h in held) whenBack(h["name"].toString(), planner = true) { _, p -> if (p != null) platform.live.FleetOrders.goOn(h["name"].toString()) }
        Copilot.keep(copilot)
        for (c in clientless) PlayerMcp.relogin(c["account"].toString(), c["said"]?.toString(), (c["seq"] as? Number)?.toLong())?.let { logins += it }
        // all in the next tick, not a tick each
        for (a in agents) try { Agents.relogin(a).whenComplete { _, e -> if (e != null) core.api.log(Restart::class.java, core.tools.Log.WARN, "${a["name"]} not back after the restart: ${e.cause?.message ?: e.message}") } }
            catch (e: Exception) { core.api.log(Restart::class.java, core.tools.Log.WARN, "${a["name"]} not back after the restart: ${e.message}") }
        // each character's idle counts go on once it is back with its agent
        for (i in idle) whenBack(i["name"].toString()) { a, _ -> a?.idle?.restore(i) }
        for (f in fights) whenBack(f["account"].toString()) { a, p -> Fights.resume(f, a, p) }
        // a trip goes on only where its AI has not called again first (its call replaced it)
        for (t in trips) whenBack(t["player"].toString(), planner = true) { _, p -> if (p != null && !platform.agent.nav.Nav.travelling(p))
            platform.agent.nav.Nav.travel(p, core.game.world.map.Location.create((t["x"] as Number).toInt(), (t["y"] as Number).toInt(), (t["z"] as Number).toInt()),
                (t["budget"] as Number).toInt(), (t["reach"] as? Number)?.toInt() ?: 0, t["run"] == true) }
    }

    /** How long a kept fight or trip waits for its character: as long as a co-pilot's session waits for its person's client. */
    const val BACK_MS = Copilot.HANDOVER_MS

    /** [then] on the game thread once [name]'s character is in the world with its agent (a clientless login, an
     *  operator's agent, a co-pilot's person back at their client) and, for a [planner] trip, the travel planner is
     *  built; with nulls when that has not happened within [BACK_MS]. */
    private fun whenBack(name: String, planner: Boolean = false, then: (Agent?, core.game.node.entity.player.Player?) -> Unit) {
        Waits.park(System.currentTimeMillis() + BACK_MS) { out ->
            val a = Agents.get(name)
            val p = a?.player?.takeIf { it.isActive && it.isPlaying && (!planner || platform.agent.nav.Nav.planner != null) }
            if (p == null && !out) return@park null
            try { then(a?.takeIf { p != null }, p) } catch (e: Exception) { core.api.log(Restart::class.java, core.tools.Log.WARN, "$name's task not back after the restart: ${e.message}") }
            Unit
        }
    }
}
