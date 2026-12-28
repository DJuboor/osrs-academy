package platform.live

import core.ServerConstants
import core.api.sendMessage
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import platform.scaling.Preset
import java.io.File

/**
 * One tip in chat as a person logs in: the next they have not read of their world's in `data/academy/login-tips.txt`, one a
 * visit ([Updates.arrived]: a relog within half an hour is the same visit) and none once they have read them all. The file is
 * read at each login, no restart. A line is a preset and its tip, "express: ..."; a new one goes at the end, since a player's
 * place in the list is a count.
 */
object LoginTips {
    private const val READ = "/save:academy:tips-read"
    /** Ticks after the login, so the tip is the last line of the welcome. */
    private const val AFTER = 5

    /** The tips' file (a test puts its own here). */
    @Volatile var file: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/login-tips.txt") }

    internal fun tips(preset: String): List<String> = try { file().readLines() } catch (e: java.io.IOException) { emptyList() }
        .filter { it.startsWith("$preset:") }.map { it.substringAfter(':').trim() }

    /** [p]'s next tip on a world of [preset], counted as read; null when there is none left. */
    internal fun next(p: Player, preset: String = Preset.name): String? {
        val read = (p.getAttribute<Any?>(READ.removePrefix("/save:"), null) as? Number)?.toInt() ?: 0
        return tips(preset).getOrNull(read)?.also { setAttribute(p, READ, read + 1) }
    }

    /** [p]'s visit began. */
    fun visit(p: Player) {
        GameWorld.Pulser.submit(object : Pulse(AFTER, p) {
            override fun pulse(): Boolean { next(p)?.let { sendMessage(p, "<col=CC6600>Tip:</col> $it") }; return true }
        })
    }
}
