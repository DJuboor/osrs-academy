package platform.scaling

import core.ServerConstants
import core.api.TickListener
import core.api.getAttribute
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import java.io.File

/**
 * Time to max (server/data/academy/presets.json, phase 8): each character's time played, in seconds of wall time, kept in its save
 * (the engine's own timePlayed is never counted), and a line in data/logs/live/milestones.jsonl when it reaches 99 in a
 * skill and when it has 99 in all of them, with the preset and dials in force. /api/milestones serves the file.
 */
class Telemetry : TickListener {
    override fun tick() {
        for (p in Repository.players) {
            if (p == null || !p.isActive || p.isArtificial) continue
            // whole seconds go to the save; the remainder stays in memory
            val ms = getAttribute(p, "academy:played-ms", 0) + ServerConstants.TICK_MS.toInt()
            setAttribute(p, "academy:played-ms", ms % 1000)
            if (ms >= 1000) setAttribute(p, PLAYED, played(p) + ms / 1000)
            setAttribute(p, TICKS, ticks(p) + 1)
        }
    }

    companion object {
        private const val PLAYED = "/save:academy:played-s"
        val file get() = File(ServerConstants.DATA_PATH, "logs/live/milestones.jsonl")

        fun played(p: Player): Int = getAttribute(p, PLAYED, 0)

        private const val TICKS = "/save:academy:played-ticks"
        /** Ticks played, logged in only: the same on a world of any tick length (an account from before this counter
         *  starts from its seconds at this world's tick). */
        fun ticks(p: Player): Int = getAttribute(p, TICKS, -1).takeIf { it >= 0 } ?: (played(p) * 1000L / ServerConstants.TICK_MS).toInt()

        /** A skill went up to [level]: at 99, and at the last 99, one line each. */
        @JvmStatic fun levelled(p: Player, skill: Int, level: Int) {
            if (p.isArtificial) return
            platform.live.Progress.levelled(p, skill, level)
            if (level != 99) return
            record(p, Skills.SKILL_NAME[skill])
            if ((0 until Skills.NUM_SKILLS).all { p.skills.getStaticLevel(it) >= 99 }) record(p, "max")
        }

        private fun record(p: Player, what: String) {
            val line = linkedMapOf("t" to System.currentTimeMillis(), "account" to p.username.lowercase(), "milestone" to what,
                "played_s" to played(p), "preset" to Preset.name, "dials" to Preset.dials)
            file.parentFile.mkdirs()
            file.appendText(JSONValue.toJSONString(line) + "\n")
        }
    }
}
