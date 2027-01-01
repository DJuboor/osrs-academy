package content.skill

import content.data.tables.BirdNest
import content.skill.agility.AgilityCourse
import content.skill.agility.ApeAtollCourse
import content.skill.agility.BarbarianOutpostCourse
import content.skill.agility.GnomeStrongholdCourse
import content.skill.agility.WildernessCourse
import core.ServerConstants
import core.api.playAudio
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.tools.RandomFunction
import content.skill.slayer.HerbSack
import content.skill.slayer.OneOff
import content.skill.slayer.Points
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/**
 * The Skilling master's second set of rewards (the owner's list): the prices of the unlocks in [SkillingUnlock]
 * (Bird's eye, Green thumb, Broader horizons and the three top-tier targets), the extends ([SkillingExtend]) and Pick a
 * skill ([pickSkill]), against Rich pickings' 150 and the satchel's 300.
 */
object SkillingPerks {
    const val BIRDS_EYE_COST = 100
    const val GREEN_THUMB_COST = 120
    const val BROADER_HORIZONS_COST = 250
    /** Rich veins, Ancient groves and Deep waters each: Slayer's Basilocked. */
    const val TOP_TIER_COST = 80
    /** Each "I'd like more X". */
    const val EXTEND_COST = 100
    /** An extended skill's tasks: this many times as long, and this many times the points. */
    const val EXTEND_FACTOR = 1.5
    /** "I'd like a task in...", each time. */
    const val PICK_SKILL_PRICE = 25

    /** The skills [player] could be given a task in now: those with a target the master may assign them. */
    fun pickable(player: Player): List<Int> = Target.values().filter { SkillingTasks.canAssign(player, it) }.map { it.kind.skill }.distinct()

    /** Pick a skill: [PICK_SKILL_PRICE] points for a task in [skill], when there's no task on. Returns the master's line. */
    fun pickSkill(player: Player, skill: Int): String {
        val s = SkillingTasks.of(player)
        if (s.active != null) return SkillingMaster.STILL_ON_TASK
        val target = SkillingTasks.pick(player, skill) ?: return "I've nothing in ${Skills.SKILL_NAME[skill]} for you."
        val have = Points.SKILLING.balance(player)
        if (have < PICK_SKILL_PRICE) return "Choosing costs $PICK_SKILL_PRICE skilling points; you have $have."
        Points.SKILLING.spend(player, PICK_SKILL_PRICE)
        SkillingTasks.assign(player, target, paid = true)
        return SkillingMaster.newTaskLine(player)
    }
}

/**
 * Broader horizons' Agility tasks: a lap of a course, counted when it is done (AgilityCourse.finish, and the Agility
 * Pyramid's climb down with its top), by the course's id here.
 */
object Laps {
    const val GNOME = 1
    const val BARBARIAN = 2
    const val PYRAMID = 3
    const val WILDERNESS = 4
    const val APE_ATOLL = 5
    /** Not laps of an [AgilityCourse]: the Werewolf course (its zip line), Turgall's in Dorgesh-Kaan (a part brought back) and a pillar tagged in the Brimhaven arena. */
    const val WEREWOLF = 6
    const val DORGESH_KAAN = 7
    const val ARENA = 8

    @JvmStatic fun lap(player: Player, course: Int) = SkillingTasks.gathered(player, Kind.LAP, course, 1)

    /** A course's lap done (AgilityCourse.finish); the Pyramid's laps are its own ([lap] with [PYRAMID]). */
    @JvmStatic fun lap(player: Player, course: AgilityCourse) {
        val id = when (course) {
            is GnomeStrongholdCourse -> GNOME
            is BarbarianOutpostCourse -> BARBARIAN
            is WildernessCourse -> WILDERNESS
            is ApeAtollCourse -> APE_ATOLL
            else -> return
        }
        lap(player, id)
    }
}

/** Bird's eye ([SkillingUnlock.BIRDS_EYE]): an on-task chop's bird's nest is caught, not dropped. */
object BirdsEye {
    /** A nest fell from chopping [logs] (the woodcutting skills' nest roll): with the unlock and the logs on task, [route]d; true if so. */
    @JvmStatic fun caught(player: Player, logs: Int): Boolean {
        if (!SkillingUnlock.BIRDS_EYE.has(player) || !SkillingTasks.counted(player, logs)) return false
        route(player, BirdNest.getRandomNest(false))
        return true
    }

    /** A seed nest's seed into a carried seed box with room for it (the empty nest kept), else the nest into the inventory (the floor when full). */
    fun route(player: Player, nest: BirdNest) {
        playAudio(player, Sounds.CUCKOO_1_1997)
        if (nest == BirdNest.SEED) {
            val seed = Item(RandomFunction.getChanceItem(nest.loot).id)
            if (HerbSack.boxTakes(player, seed) && HerbSack.store(player, seed)) {
                give(player, Item(Items.BIRDS_NEST_5075))
                sendMessage(player, "<col=FF0000>A bird's nest falls out of the tree; you tip its ${seed.name.lowercase()} into your seed box.")
                return
            }
        }
        give(player, Item(nest.nest.id))
        sendMessage(player, "<col=FF0000>A bird's nest falls out of the tree, and you catch it.")
    }

    private fun give(player: Player, item: Item) {
        if (!player.inventory.add(item)) GroundItemManager.create(item, player)
    }
}

/** Green thumb ([SkillingUnlock.GREEN_THUMB]): Patch.plant marks a planting it covers, which then can't be diseased until the patch is cleared. */
object GreenThumb {
    /** Whether a planting by [player] now is covered: the unlock, always; on a world with [ServerConstants.GREEN_THUMB_ON_TASK], only on a Farming task. */
    @JvmStatic fun covers(player: Player): Boolean = SkillingUnlock.GREEN_THUMB.has(player) &&
        (!ServerConstants.GREEN_THUMB_ON_TASK || SkillingTasks.of(player).active?.kind?.skill == Skills.FARMING)

    /** What the rewards window says it does. */
    val says: String get() = if (ServerConstants.GREEN_THUMB_ON_TASK) "Patches planted on a Farming task can't become diseased." else "Nothing you plant can become diseased."
}

/**
 * The Skilling master's extends, on the skilling mode's Extend tab, one a skill: its tasks are [SkillingPerks.EXTEND_FACTOR]
 * times as long ([SkillingTasks.assign]) and pay as many times the points ([SkillingTasks.complete]).
 */
enum class SkillingExtend(val skill: Int, override val icon: Int) : OneOff {
    MORE_MINING(Skills.MINING, Items.RUNE_PICKAXE_1275),
    MORE_WOODCUTTING(Skills.WOODCUTTING, Items.RUNE_AXE_1359),
    MORE_FISHING(Skills.FISHING, Items.LOBSTER_POT_301),
    MORE_HUNTER(Skills.HUNTER, Items.BOX_TRAP_10008),
    MORE_FARMING(Skills.FARMING, Items.SEED_DIBBER_5343),
    MORE_THIEVING(Skills.THIEVING, Items.LOCKPICK_1523),
    MORE_RUNECRAFTING(Skills.RUNECRAFTING, Items.AIR_TALISMAN_1438),
    MORE_AGILITY(Skills.AGILITY, Items.PYRAMID_TOP_6970),
    MORE_FIREMAKING(Skills.FIREMAKING, Items.TINDERBOX_590),
    MORE_COOKING(Skills.COOKING, Items.CHEFS_HAT_1949),
    MORE_SMITHING(Skills.SMITHING, Items.HAMMER_2347),
    MORE_HERBLORE(Skills.HERBLORE, Items.PESTLE_AND_MORTAR_233),
    MORE_CRAFTING(Skills.CRAFTING, Items.CHISEL_1755),
    MORE_FLETCHING(Skills.FLETCHING, Items.KNIFE_946);

    override val label: String get() = "I'd like more ${Skills.SKILL_NAME[skill]}"
    override val text: String get() = "${Skills.SKILL_NAME[skill]} tasks are half as long again, and pay half as many points again."
    override val cell: String get() = "${Skills.SKILL_NAME[skill]} tasks are 1.5x as long and pay 1.5x the points."
    override val cost: Int get() = SkillingPerks.EXTEND_COST
    override val gear: Boolean get() = false
    override val points: Points get() = Points.SKILLING
    override fun has(player: Player): Boolean = name in SkillingTasks.of(player).unlocks
    override fun buy(player: Player): String = when {
        has(player) -> "You have already unlocked $label."
        !Points.SKILLING.spend(player, cost) -> ""
        else -> { SkillingTasks.of(player).unlocks.add(name); "You have unlocked $label." }
    }

    companion object {
        /** Those on the tab: Herblore's, Crafting's and Fletching's only where the master gives such tasks ([LikeSlayer]). */
        fun shown(): List<SkillingExtend> = values().filter { it < MORE_HERBLORE || LikeSlayer.on }

        /** A task in [skill]'s length and points: [SkillingPerks.EXTEND_FACTOR] with its extend, else 1. */
        fun factor(player: Player, skill: Int?): Double =
            if (values().any { it.skill == skill && it.has(player) }) SkillingPerks.EXTEND_FACTOR else 1.0
    }
}
