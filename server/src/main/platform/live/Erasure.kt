package platform.live

import core.api.utils.PlayerStatsCounter
import core.game.ge.GEDB
import core.game.node.entity.player.info.PlayerMonitor
import org.json.simple.JSONValue
import platform.agent.Copilot
import java.io.File

/**
 * A deleted character leaves this world's records (Account.dropHere: deletion means gone). By its
 * account uid: its Grand Exchange offers are cancelled (their items and coins go nowhere: the character is gone), its
 * kill counts and rare drops, and every play log row that names it (chat, misc, xp, wealth; a trade's whole row), the staff tools' too. By its
 * name: its lines in the milestone, progress, fight and chat logs (a fight's or a line's whole record), its entry in each
 * daily hiscores snapshot, its time and XP under an AI, its saved co-pilot goals and its plugins' history. Counts that do not name it stay.
 * Each part is best effort on its own: one store that is not there (a test, a lean world) leaves the others.
 */
object Erasure {
    /** The line logs and the keys that name a player in them. */
    private val lines: () -> List<Pair<File, List<String>>> = {
        val live = File("data/logs/live")
        listOf(File(live, "progress.jsonl") to listOf("player"), File(live, "progress.1.jsonl") to listOf("player"),
            platform.scaling.Telemetry.file to listOf("account"), File(live, "fights.jsonl") to listOf("a", "b")) +
            File("data/logs/chat").listFiles { f -> f.name.endsWith(".jsonl") }.orEmpty().map { it to listOf("who") }
    }
    @Volatile var snapshots: () -> File = { File("data/logs/live/snapshots") }

    fun forget(name: String, uid: Int?) {
        if (uid != null && uid > 0) {
            part { GEDB.run { c -> c.prepareStatement("DELETE FROM player_offers WHERE player_uid = ?").use { it.setInt(1, uid); it.executeUpdate() } } }
            part { PlayerStatsCounter.forget(uid) }
            part { PlayerMonitor.forget(uid) }
            part { StaffTools.forget(uid) }
        }
        part { NewAccounts.forget(name) }
        part { Copilot.forget(name) }
        part { ClientHistory.forget(name) }
        part { FleetOrders.moved(name, null) }
        part { content.system.groupironman.GroupIronman.forget(name) }
        for ((f, keys) in lines()) part { without(f, name, keys) }
        part { snapshots().listFiles { f -> f.name.endsWith(".json") }.orEmpty().forEach { snapshot(it, name) } }
    }

    private fun part(block: () -> Unit) = try { block() } catch (_: Throwable) {}

    /** [f] without the lines whose [keys] name [name], read and written a line at a time (a log can be large). */
    fun without(f: File, name: String, keys: List<String>) {
        if (!f.isFile) return
        val quoted = "\"$name\"" // a line that does not hold the name at all is kept without parsing
        val tmp = File(f.path + ".erase")
        var dropped = 0
        f.bufferedReader().use { r -> tmp.bufferedWriter().use { w ->
            for (line in r.lineSequence()) {
                val names = quoted in line && (JSONValue.parse(line) as? Map<*, *>)?.let { m -> keys.any { m[it]?.toString() == name } } == true
                if (names) dropped++ else { w.write(line); w.write("\n") }
            }
        } }
        if (dropped > 0) tmp.renameTo(f) else tmp.delete()
    }

    private fun snapshot(f: File, name: String) {
        val m = JSONValue.parse(f.readText()) as? Map<*, *> ?: return
        @Suppress("UNCHECKED_CAST")
        if (name in m) f.writeText(JSONValue.toJSONString((m as Map<Any?, Any?>) - name))
    }
}
