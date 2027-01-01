package content.skill

import content.skill.farming.Plantable
import content.skill.slayer.Master
import core.ServerConstants
import core.api.addItemOrDrop
import core.api.rewardXP
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import kotlin.math.roundToInt

/**
 * The Skilling master's tasks on a world with ServerConstants.SKILLING_LIKE_SLAYER, as rewarding and as mixed as a
 * Slayer master's (the owner's design):
 * - more targets than elsewhere ([Target.added]), Herblore, Crafting and Fletching among them with Broader horizons;
 * - a skill first, each as likely as another, then one of the [BEST] highest targets the player can have in it, the
 *   higher ones likelier ([pick]); what was given lately comes up less, as with [TopTiers];
 * - an amount that takes about as long whatever the target, longer at higher levels ([amount]);
 * - points by the level, and Duradel's from [TOP] on ([SkillingTasks.base]);
 * - finishing one pays a share of the XP its gathers gave ([finish]);
 * - an easier one for the asking, at the cost of the streak ([easier]).
 */
object LikeSlayer {
    val on: Boolean get() = ServerConstants.SKILLING_LIKE_SLAYER

    /** How many of a skill's highest targets the master chooses from; those level with the last of them count too. */
    const val BEST = 8
    /** The level a task pays the highest Slayer master's points from. */
    const val TOP = 95
    val TOP_POINTS = Master.DURADEL.taskPoints[0]

    /** What finishing a task pays of the XP its gathers gave, and in the skills that use up materials. */
    const val FINISH = 0.10
    const val FINISH_MATERIALS = 0.05
    private val MATERIALS = setOf(Skills.COOKING, Skills.SMITHING, Skills.FIREMAKING, Skills.HERBLORE, Skills.CRAFTING, Skills.FLETCHING)

    /** Long waits and the Wilderness: half as likely as their neighbours. */
    private val SELDOM = Target.values().filter { it.kind == Kind.GROW }.toSet() + setOf(Target.ROGUES, Target.BLACK_SALAMANDERS, Target.WILDERNESS_LAPS)

    /** The targets of [pool] the master chooses from in one skill: its [BEST] highest. */
    fun best(pool: List<Target>): List<Target> {
        val levels = pool.map { it.level }.sortedDescending()
        return if (levels.size <= BEST) pool else pool.filter { it.level >= levels[BEST - 1] }
    }

    /** One of [pool], the targets [s]'s player may be given; null when there are none. */
    fun pick(s: SkillingState, pool: List<Target>): Target? {
        val skill = TopTiers.draw(pool.map { it.kind.skill }.distinct()) { TopTiers.skillWeight(s, it) } ?: return null
        val from = best(pool.filter { it.kind.skill == skill })
        return TopTiers.draw(from) { weight(it, from) * TopTiers.taskWeight(s, it) }
    }

    /** The highest of [from] weighs 24, each below it 2 less, down to 10; the [SELDOM] ones half. */
    private fun weight(target: Target, from: List<Target>): Int =
        (24 - 2 * from.count { it.level > target.level }.coerceAtMost(BEST - 1)) / (if (target in SELDOM) 2 else 1)

    /** About how long a task takes at [level], in minutes: the lengths of the Slayer masters' tasks for that level. */
    fun minutes(level: Int): Int = when {
        level >= 70 -> 50
        level >= 40 -> 45
        level >= 20 -> 40
        else -> EASY_MINUTES
    }
    private const val EASY_MINUTES = 20

    /** [target]'s amounts at [level]: what [minutes] of it give, a quarter either way; an [easy] one's always short. */
    fun range(target: Target, level: Int, easy: Boolean = false): IntRange {
        val middle = SkillingPace.of(target).at(target.level, level) * (if (easy) EASY_MINUTES else minutes(level)) / 60
        return maxOf(1, (middle * 0.75).roundToInt())..maxOf(1, (middle * 1.25).roundToInt())
    }

    /** [amount] as the master says it: to the nearest five from forty on. */
    fun round(amount: Int): Int = if (amount < 40) amount else (amount + 2) / 5 * 5

    /** The share of a task's XP that finishing it pays in [skill]. */
    fun share(skill: Int): Double = if (skill in MATERIALS) FINISH_MATERIALS else FINISH

    /** [counts] gathers of [target] towards the task, each worth [each] XP, or its [SkillingPace]'s where the skill doesn't say. */
    fun earn(s: SkillingState, target: Target, counts: Int, each: Double) {
        if (on) s.earned += counts * (if (each > 0) each else SkillingPace.of(target).xp)
    }

    /**
     * A Hunter catch that isn't from a trap (a net, a falcon, a pitfall): [id] towards the task, and a Rich pickings
     * bumper catch's extra [xp] and [items]. Elsewhere no task counts it, and a bumper catch waits for a trap.
     */
    @JvmStatic fun caught(player: Player, id: Int, xp: Double, vararg items: Item) {
        if (!on) return
        if (xp > 0) RichPickings.haul(player, Kind.HUNT, xp, *items)
        SkillingTasks.gathered(player, Kind.HUNT, id, 1, xp = xp)
    }

    /** A tracked kebbit (HunterTracking), known by the one of its [rewards] a target names. */
    fun tracked(player: Player, rewards: Array<Item>, xp: Double) {
        val catch = rewards.firstOrNull { it.id in TRACKED } ?: return
        caught(player, catch.id, xp, catch)
    }
    private val TRACKED = Target.values().filter { it.added && it.kind == Kind.HUNT }.flatMap { it.ids.toList() }.toSet()

    /** [count] of what [plantable] bears picked (FruitAndBerryPicker), and a bumper harvest's extra. */
    fun picked(player: Player, plantable: Plantable, count: Int) {
        if (!on) return
        val extra = RichPickings.extra(player, Kind.HARVEST, count)
        if (extra > 0) {
            addItemOrDrop(player, plantable.harvestItem, extra)
            rewardXP(player, Skills.FARMING, plantable.harvestXP * extra)
        }
        SkillingTasks.gathered(player, Kind.HARVEST, plantable.harvestItem, count + extra, xp = plantable.harvestXP)
    }

    /** [target] is finished: its [share] of the XP its gathers gave. */
    fun finish(player: Player, target: Target) {
        val s = SkillingTasks.of(player)
        val xp = s.earned * share(target.kind.skill)
        s.earned = 0.0
        if (!on || xp < 1) return
        val skill = target.kind.skill
        val before = player.skills.getExperience(skill)
        player.skills.addExperience(skill, xp, true)
        val got = (player.skills.getExperience(skill) - before).toInt()
        if (got > 0) player.sendMessage("Finishing the task gives you ${"%,d".format(got)} more ${Skills.SKILL_NAME[skill]} experience.")
    }

    /**
     * "Do you have anything easier?", as Turael for a Slayer task: another task for the current one, a target that needs
     * no more than half the player's level in its skill. It is short, pays [ServerConstants.SKILLING_POINTS_EASIER] and ends the streak. False
     * when there is none, or the task is an easier one already.
     */
    fun easier(player: Player): Boolean {
        val s = SkillingTasks.of(player)
        if (!on || s.active == null || s.easy) return false
        val target = pick(s, easierPool(player)) ?: return false
        s.streak = 0
        SkillingTasks.assign(player, target, easy = true)
        return true
    }

    private fun easierPool(player: Player) =
        Target.values().filter { it != SkillingTasks.of(player).task && SkillingTasks.canAssign(player, it) && it.level <= SkillingTasks.level(player, it) / 2 }
}
