package content.skill.herblore

import core.game.consumable.ConsumableEffect
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.timer.RSTimer

/**
 * September 2011's prayer renewal (build 699's objs, server/tools/cache Drops2011.kt), as January 2012's wiki has it: a
 * dose restores (Prayer level x 4 + 120) / 10 Prayer points, a point at a time over five minutes (500 ticks), more at
 * higher levels; another dose starts the five minutes again rather than adding to them.
 */
object PrayerRenewal {
    const val ID = "prayer-renewal"
    const val TICKS = 500
    val DOSES = intArrayOf(21710, 21712, 21714, 21716)

    /** Points one dose restores at [level]. */
    fun points(level: Int) = (level * 4 + 120) / 10.0

    class Effect : ConsumableEffect() {
        override fun activate(p: Player) {
            removeTimer(p, ID)
            registerTimer(p, Renew(points(getStatLevel(p, Skills.PRAYER)) / TICKS))
        }
    }

    class Renew(private val perTick: Double = 0.0) : RSTimer(1, ID, isSoft = true) {
        private var left = TICKS

        override fun run(entity: Entity): Boolean {
            if (entity !is Player) return false
            if (entity.skills.prayerPoints < entity.skills.getStaticLevel(Skills.PRAYER)) entity.skills.incrementPrayerPoints(perTick)
            if (--left == 50) sendMessage(entity, "<col=0000ff>Your prayer renewal will wear off in 30 seconds.</col>")
            if (left > 0) return true
            sendMessage(entity, "<col=0000ff>Your prayer renewal has ended.</col>")
            return false
        }
    }
}
