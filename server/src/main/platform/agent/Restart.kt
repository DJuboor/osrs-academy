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
 * its person's client rejoins (Copilot). A file older than [KEEP_MS] is a world that stayed down: nothing in it comes back.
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
    private val file get() = File(ServerConstants.DATA_PATH ?: "data", "academy/ai-restart.json")

    /** At the stop, before the players are saved and cleared (SystemTermination.terminate). */
    @JvmStatic fun stopping() {
        if (platform.rl.Lockstep.on || stopped) return
        stopped = true
        try {
            val copilot = Copilot.kept(); val clientless = PlayerMcp.kept(); val agents = Agents.kept()
            if (copilot.isEmpty() && clientless.isEmpty() && agents.isEmpty()) file.delete()
            else {
                file.parentFile.mkdirs()
                // the agents' keys are in it: the world's own user's alone, as the operator token beside it
                val tmp = File(file.path + ".new").also { it.delete() }
                java.nio.file.Files.createFile(tmp.toPath(), java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")))
                tmp.writeText(JSONObject.toJSONString(mapOf("savedAt" to System.currentTimeMillis(), "copilot" to copilot, "clientless" to clientless, "agents" to agents)))
                tmp.renameTo(file)
            }
            core.api.log(Restart::class.java, core.tools.Log.INFO, "kept over the restart: ${copilot.size} co-pilot sessions, ${clientless.size} clientless characters, ${agents.size} agents")
        } catch (e: Exception) { core.api.log(Restart::class.java, core.tools.Log.ERR, "the AIs' sessions were not kept: $e") }
        Waits.answerAll(ANSWER)
        Agents.refuseQueued()
    }

    /** At boot, once the world ticks: the file read once and deleted. */
    @Suppress("UNCHECKED_CAST")
    fun restore(now: Long = System.currentTimeMillis()) {
        stopped = false
        val f = file.takeIf { it.isFile } ?: return
        val kept = try { JSONParser().parse(f.readText()) as Map<String, Any?> } catch (e: Exception) { null }
        f.delete()
        if (kept == null || now - ((kept["savedAt"] as? Number)?.toLong() ?: 0L) > KEEP_MS) return
        val copilot = (kept["copilot"] as? List<Map<String, Any?>>).orEmpty()
        val clientless = (kept["clientless"] as? List<Map<String, Any?>>).orEmpty()
        val agents = (kept["agents"] as? List<Map<String, Any?>>).orEmpty()
        core.api.log(Restart::class.java, core.tools.Log.INFO, "back from the restart: ${copilot.size} co-pilot sessions, ${clientless.size} clientless characters, ${agents.size} agents")
        Copilot.keep(copilot)
        for (c in clientless) PlayerMcp.relogin(c["account"].toString(), c["said"]?.toString(), (c["seq"] as? Number)?.toLong())
        // all in the next tick, not a tick each
        for (a in agents) try { Agents.relogin(a).whenComplete { _, e -> if (e != null) core.api.log(Restart::class.java, core.tools.Log.WARN, "${a["name"]} not back after the restart: ${e.cause?.message ?: e.message}") } }
            catch (e: Exception) { core.api.log(Restart::class.java, core.tools.Log.WARN, "${a["name"]} not back after the restart: ${e.message}") }
    }
}
