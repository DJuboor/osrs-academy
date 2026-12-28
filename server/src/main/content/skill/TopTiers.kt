package content.skill

import core.tools.RandomFunction

/**
 * How the Skilling master chooses on a world with ServerConstants.SKILLING_TOP_TIERS: a skill first, each as likely as
 * another, then one of its [WEIGHTS].size highest tiers the player can have. A tier is a level a skill's targets need;
 * targets that need the same level share its chance. What was given lately comes up less:
 * - a skill he has just given is an eighth as likely as another, the one before it half, and never comes a third time in a row;
 * - in a skill, the last task given there is a quarter as likely, and never comes a third time in a row; the task just
 *   finished never comes again at once.
 * Where only what is held back is left, it is given all the same. The skill a player pays to choose (SkillingPerks.pickSkill)
 * is theirs whatever came before, and doesn't count towards the skills given lately.
 */
object TopTiers {
    /** The weights of a skill's highest tier, the next and the one after: with the repeats held back, about 50%, 30% and 20% of its tasks. */
    private val WEIGHTS = intArrayOf(65, 21, 14)

    /** One of [pool], the targets [s]'s player may be given; null when there are none. */
    fun pick(s: SkillingState, pool: List<Target>): Target? {
        val skill = draw(pool.map { it.kind.skill }.distinct()) { skillWeight(s, it) } ?: return null
        val targets = pool.filter { it.kind.skill == skill }
        val tiers = targets.map { it.level }.distinct().sortedDescending().take(WEIGHTS.size)
        return draw(targets.filter { it.level in tiers }) { t -> 8 * WEIGHTS[tiers.indexOf(t.level)] / targets.count { it.level == t.level } * taskWeight(s, t) }
    }

    /** Notes that [target] was given; its skill only when the master chose it, not the player ([paid]). */
    fun given(s: SkillingState, target: Target, paid: Boolean) {
        val skill = target.kind.skill
        s.recentTasks[skill] = (s.recentTasks[skill].orEmpty() + target).takeLast(2)
        if (paid) return
        s.recentSkills.add(skill)
        while (s.recentSkills.size > 2) s.recentSkills.removeAt(0)
    }

    internal fun skillWeight(s: SkillingState, skill: Int): Int {
        val last = s.recentSkills.lastOrNull() == skill
        val before = s.recentSkills.size > 1 && s.recentSkills[0] == skill
        return if (last && before) 0 else if (last) 1 else if (before) 4 else 8
    }

    internal fun taskWeight(s: SkillingState, target: Target): Int {
        val recent = s.recentTasks[target.kind.skill].orEmpty()
        return if (target == s.task || recent.size > 1 && recent.all { it == target }) 0 else if (recent.lastOrNull() == target) 1 else 4
    }

    /** One of [from] by [weight]; any of them when none has any. */
    internal fun <T> draw(from: List<T>, weight: (T) -> Int): T? {
        val weights = from.map(weight)
        if (weights.sum() == 0) return from.randomOrNull()
        var roll = RandomFunction.random(weights.sum())
        return from[weights.indexOfFirst { roll -= it; roll < 0 }]
    }
}
