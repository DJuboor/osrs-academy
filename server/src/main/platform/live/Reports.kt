package platform.live

import core.ServerConstants
import org.json.simple.JSONValue
import java.io.File

/**
 * Report Abuse, where an operator sees it: every report is a line of `academy/reports.jsonl` in the world's data
 * directory ({time, reporter, target, rule, muted, chat}), and the owners' staff route ([WorldPreset.staff]) lists the
 * latest, as ::reports does for the staff in the game. `chat` is the evidence a 2009 report carried, taken by the world
 * and never from the client: what the target last typed, oldest first, as typed (before the chat filter), private
 * messages only those to the reporter ([Moderation.evidence]). It stays on the host: a player's chat goes to no outside
 * service. The Discord webhook (AbuseReport) is an extra for a world that sets one, and carries no chat.
 */
object Reports {
    const val SHOWN = 50
    /** The reports' file (a test puts its own here). */
    @Volatile var file: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/reports.jsonl") }

    @JvmStatic @JvmOverloads @Synchronized fun add(reporter: String, target: String, rule: String, muted: Boolean, file: File = file(), chat: List<String> = Moderation.evidence(target, reporter)) {
        file.parentFile?.mkdirs()
        val line = linkedMapOf("time" to java.time.Instant.now().toString(), "reporter" to reporter, "target" to target, "rule" to rule, "muted" to muted, "chat" to chat)
        file.appendText(JSONValue.toJSONString(line) + "\n")
    }

    /** The latest reports, newest first. */
    @Synchronized fun latest(file: File = file()): List<Any?> =
        if (!file.exists()) emptyList() else Fights.tail(file, SHOWN).reversed().map { JSONValue.parse(it) }
}
