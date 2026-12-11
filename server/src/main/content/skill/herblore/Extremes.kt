package content.skill.herblore

import core.api.getDynLevel
import core.api.getStatLevel
import core.api.getTimer
import core.api.registerTimer
import core.api.sendMessage
import core.api.setTempLevel
import core.game.consumable.ConsumableEffect
import core.game.consumable.Potion
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.timer.RSTimer

/**
 * December 2009's extreme potions and super prayer (objs 16500-16523, server/tools/cache Extremes575.kt), as the wiki
 * gave them in 2010: mixed from a (3) super, ranging or magic potion (FinishedPotion), at 88-92 and 94 Herblore,
 * untradeable. Attack, Strength and Defence +5 + 22%, Magic +7, Ranged +4 + level/5.2; super prayer 7 + 34.5% of
 * Prayer. Our overload (content.skill.herblore.Overload, OSRS's) stays as it is, so none of these goes into it.
 *
 * 2010's rule for untradeable potions: none in dangerous PvP. An extreme can't be drunk in the Wilderness, and one
 * drunk outside drops to its super's boost on entering ([Cap]). Castle Wars is safe PvP, where 2010 allowed them.
 */
object Extremes {
    /** Skill, the extreme's boost (base, ratio) and its super's cap (base, ratio). */
    enum class Kind(val skill: Int, val base: Double, val ratio: Double, val superBase: Int, val superRatio: Double) {
        ATTACK(Skills.ATTACK, 5.0, 0.22, 5, 0.15),
        STRENGTH(Skills.STRENGTH, 5.0, 0.22, 5, 0.15),
        DEFENCE(Skills.DEFENCE, 5.0, 0.22, 5, 0.15),
        MAGIC(Skills.MAGIC, 7.0, 0.0, 4, 0.0),
        RANGED(Skills.RANGE, 4.0, 1 / 5.2, 4, 0.1);

        /** The level its super would boost [player] to. */
        fun superLevel(player: Player): Int = getStatLevel(player, skill).let { it + superBase + (it * superRatio).toInt() }
    }

    const val CAP = "extreme"

    fun inDangerousPvp(player: Player) = player.skullManager.isWilderness

    /** An extreme: refused in the Wilderness before a dose goes; its boost then capped there by [Cap]. */
    class Drink(ids: IntArray, val kind: Kind) : Potion(ids, Boost(kind)) {
        override fun consume(item: Item, player: Player) {
            if (inDangerousPvp(player)) { sendMessage(player, "You can't drink that in the Wilderness."); return }
            super.consume(item, player)
        }

        override fun getFormattedName(item: Item) = super.getFormattedName(item) + " potion"
    }

    class Boost(private val kind: Kind) : ConsumableEffect() {
        override fun activate(p: Player) {
            val level = getStatLevel(p, kind.skill)
            val boosted = level + (kind.base + level * kind.ratio).toInt()
            if (getDynLevel(p, kind.skill) < boosted) setTempLevel(p, kind.skill, boosted)
            if (getTimer(p, CAP) == null) registerTimer(p, Cap())
        }
    }

    /** Watches an extreme's boost: in the Wilderness every skill over its super's level is brought down to it; ends once none is over. */
    class Cap : RSTimer(1, CAP, isSoft = true) {
        override fun run(entity: Entity): Boolean {
            if (entity !is Player) return false
            val over = Kind.values().filter { getDynLevel(entity, it.skill) > it.superLevel(entity) }
            if (over.isEmpty()) return false
            if (!inDangerousPvp(entity)) return true
            over.forEach { setTempLevel(entity, it.skill, it.superLevel(entity)) }
            return false
        }
    }
}
