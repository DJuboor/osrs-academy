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
 *
 * Time in a skill (the hiscores' per-skill time): each XP drop credits the time played since the character's last drop
 * in any skill, at most [GAP_CAP_MS], to every skill gaining on that tick (a melee hit's Attack and Hitpoints each get the
 * fight's time). Banking and walking between drops count to the skill trained; time past the cap (idle, chatting) and
 * before a session's first drop counts to none.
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

        /** When the time in each skill began to be counted: XP from before it has no time. */
        const val SKILL_TIME_SINCE = 1_796_947_200_000L
        /** The longest gap between two XP drops that still counts as training: a runecrafting or farming trip's. */
        const val GAP_CAP_MS = 180_000L
        /** A skill's time in milliseconds, in the save (key and `academy:skill-ms:<id>` in a save's attributes). */
        val SKILL_MS = Array(Skills.SKILL_NAME.size) { "/save:academy:skill-ms:$it" }
        private const val XP_AT = "academy:xp-at"   // the played tick of the last XP drop, this session
        private const val XP_GAP = "academy:xp-gap" // the time that tick's first drop credited, for the other skills gaining on it

        fun skillMs(p: Player, skill: Int): Long = getAttribute(p, SKILL_MS[skill], 0L)

        /** [ms] spent training [skill] that no gap between XP drops measured: a Dungeoneering floor pays its XP in one drop
         *  at its end, after the floor's combat XP has taken the time between drops. */
        @JvmStatic fun spent(p: Player, skill: Int, ms: Long) {
            if (p.isArtificial || ms <= 0) return
            setAttribute(p, SKILL_MS[skill], skillMs(p, skill) + ms)
        }

        /** Skills.addExperience: [skill] gained XP now. */
        @JvmStatic fun gained(p: Player, skill: Int) {
            if (p.isArtificial) return
            val now = ticks(p)
            val at: Int = getAttribute(p, XP_AT, -1)
            val ms = when {
                at == now -> getAttribute(p, XP_GAP, 0L)
                at < 0 -> 0L
                else -> minOf((now - at) * ServerConstants.TICK_MS, GAP_CAP_MS)
            }
            setAttribute(p, XP_AT, now); setAttribute(p, XP_GAP, ms)
            if (ms > 0) setAttribute(p, SKILL_MS[skill], skillMs(p, skill) + ms)
        }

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
