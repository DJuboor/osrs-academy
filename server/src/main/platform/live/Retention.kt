package platform.live

import core.game.node.entity.player.info.PlayerMonitor
import core.game.system.config.ServerConfigParser
import core.tools.Log
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * What a world keeps on disk is bounded by default: at startup and once a day, on a thread of its own, the chat log's
 * day files (data/logs/chat/<date>.jsonl) older than `chat_log_days` (14), the hiscores' daily snapshots older than
 * `hiscore_snapshot_days` (400) and the rows of the player log database (data/logs/playerlogs.db) older than
 * `player_log_days` (30) and the new accounts' (platform.live.NewAccounts) are removed, and the staff tools' rows older than their own setting (platform.live.StaffTools). Each is a key under [world] in the world's config; 0 keeps everything. Bug reports
 * are kept on GitHub, not here (platform.live.BugReports).
 */
object Retention {
    private fun days(key: String, default: Long): Int = (ServerConfigParser.tomlData?.getLong("world.$key", default) ?: default).toInt()

    /** Removes [dir]'s files named <date>.<anything> whose date is more than [keep] days before [today]; returns how many. */
    fun sweep(dir: File, keep: Int, today: LocalDate = LocalDate.now()): Int {
        if (keep <= 0) return 0
        val cutoff = today.minusDays(keep.toLong())
        return dir.listFiles().orEmpty().count { f ->
            val day = try { LocalDate.parse(f.name.substringBefore('.')) } catch (e: Exception) { null }
            day != null && day.isBefore(cutoff) && f.delete()
        }
    }

    fun run() {
        try {
            val logs = File("data/logs")
            val files = sweep(File(logs, "chat"), days("chat_log_days", 14)) + sweep(File(logs, "live/snapshots"), days("hiscore_snapshot_days", 400))
            val rows = PlayerMonitor.prune(days("player_log_days", 30)) + NewAccounts.prune(days("player_log_days", 30))
            val watched = StaffTools.prune()
            if (files + rows + watched > 0) core.api.log(this::class.java, Log.INFO, "retention: removed $files dated log files and ${rows + watched} player log rows")
        } catch (e: Exception) {
            core.api.log(this::class.java, Log.WARN, "retention: $e")
        }
    }

    fun start() {
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "academy-retention").apply { isDaemon = true } }
            .scheduleAtFixedRate({ run() }, 0, 24, TimeUnit.HOURS)
    }
}
