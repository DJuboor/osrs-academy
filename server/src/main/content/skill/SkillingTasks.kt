package content.skill

import content.skill.slayer.Capability
import content.skill.slayer.Master
import core.ServerConstants
import core.api.PersistPlayer
import core.api.isQuestComplete
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.tools.RandomFunction
import content.skill.slayer.OneOff
import content.skill.slayer.Points
import content.skill.slayer.RewardHomes
import content.skill.slayer.SlayerRewards
import content.skill.slayer.TaskBoard
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

/** A player's skilling tasks: the current one, the points, the streak and tally, the blocked tasks, the unlocks. */
class SkillingState {
    var task: Target? = null
    var amount = 0
    /** The count [task] was given with; 0 in a save that lacks it. */
    var assigned = 0
    var points = 0
    var streak = 0
    var completed = 0
    /** Whether the master has given the gatherer's gem that comes with a first task (SkillingGem). */
    var gemGiven = false
    val blocked = ArrayList<Target>()
    /** Skills whose every task is blocked (Block skill), each in a block slot after [blocked]. */
    val blockedSkills = LinkedHashSet<Int>()
    /** Whether Task storage, since removed, has been refunded (content.skill.slayer.TaskStorageRefund). */
    var storageRefunded = false
    /** A save from before Task storage was removed: its stored task and amount, read once by TaskStorageRefund, not saved. */
    var legacyStored: Target? = null
    var legacyStoredAmount = 0
    /** The skills of the last tasks the master chose, newest last; not one the player paid to choose ([TopTiers]). */
    val recentSkills = ArrayList<Int>()
    /** The last tasks given in each skill, newest last, chosen or not ([TopTiers]). */
    val recentTasks = HashMap<Int, List<Target>>()
    /** [SkillingUnlock] names. */
    val unlocks = LinkedHashSet<String>()
    /** The XP the task's gathers gave so far, and whether it is an easier one that was asked for ([LikeSlayer]). */
    var earned = 0.0
    var easy = false

    val active: Target? get() = if (amount > 0) task else null
}

/**
 * The Skilling master's tasks, Slayer's shape for the gathering skills (the owner's design): a target the
 * player has the level for, picked with weight towards their level; progress on each successful gather, reported by
 * the skills' reward points ([gathered], a `// academy:` line in each); points on completion with Slayer's streak bonuses
 * ([points]); and cancel and block on the Rewards window's Tasks tab ([SkillingBoard]).
 */
object SkillingTasks {
    private const val KEY = "academy:skilling"
    const val MAX_POINTS = 64_000
    /** How much more a target at the player's level weighs than one [NEAR] or more levels below it. */
    const val NEAR = 20

    @JvmStatic fun of(player: Player): SkillingState = player.getAttribute(KEY, null as SkillingState?)
        ?: SkillingState().also { player.setAttribute(KEY, it) }

    fun level(player: Player, target: Target) = player.skills.getStaticLevel(target.kind.skill)

    /** Whether [target] may be assigned: the level, its quest, not blocked, and the unlock it waits for ([SkillingUnlock.allows]). */
    fun canAssign(player: Player, target: Target): Boolean = (!target.added || LikeSlayer.on) && level(player, target) >= target.level &&
        target !in of(player).blocked && target.kind.skill !in of(player).blockedSkills && (target.quest?.let { isQuestComplete(player, it) } ?: true) && SkillingUnlock.allows(player, target)

    /** A target's weight: 1 far below the player's level, up to [NEAR] + 1 at it. */
    fun weight(player: Player, target: Target) = 1 + max(0, NEAR - (level(player, target) - target.level))

    /** A target for [player], weighted towards their level or as [LikeSlayer] or [TopTiers] says, in [skill] when one is given (Pick a skill); null when nothing can be assigned. */
    fun pick(player: Player, skill: Int? = null): Target? {
        val pool = Target.values().filter { canAssign(player, it) && (skill == null || it.kind.skill == skill) }
        if (LikeSlayer.on) return LikeSlayer.pick(of(player), pool)
        if (ServerConstants.SKILLING_TOP_TIERS) return TopTiers.pick(of(player), pool)
        var roll = RandomFunction.random(pool.sumOf { weight(player, it) })
        for (t in pool) {
            roll -= weight(player, t)
            if (roll < 0) return t
        }
        return pool.lastOrNull()
    }

    /** The masters' default ranges (Master), the skill level standing in for the combat level that picks a master. */
    private val RANGES = listOf(85 to Master.SUMONA, 70 to Master.CHAELDAR, 40 to Master.VANNAKA, 20 to Master.MAZCHNA, 1 to Master.TURAEL)

    /** [target]'s count range at [level]: twice the Slayer master's for that level (gathering is quicker than killing), times its [Target.scale]. */
    fun range(target: Target, level: Int): IntRange {
        val r = RANGES.first { level >= it.first }.second.default_assignment_range
        return (r[0] * 2 * target.scale).roundToInt()..(r[1] * 2 * target.scale).roundToInt()
    }

    /** Gives [target] as the task, its count from [range] and the preset's task size, as Slayer's (SlayerUtils.assign); longer with its skill's extend. [paid]: the player chose its skill (Pick a skill); [easy]: they asked for an easier one ([LikeSlayer.easier]). */
    fun assign(player: Player, target: Target, paid: Boolean = false, easy: Boolean = false) {
        val s = of(player)
        if (ServerConstants.SKILLING_TOP_TIERS || LikeSlayer.on) TopTiers.given(s, target, paid)
        val r = if (LikeSlayer.on) LikeSlayer.range(target, level(player, target), easy) else range(target, level(player, target))
        s.earned = 0.0
        s.easy = easy
        s.task = target
        s.amount = (platform.scaling.Scaling.count(RandomFunction.random(r.first, r.last)) * SkillingExtend.factor(player, target.kind.skill)).roundToInt()
        if (LikeSlayer.on) s.amount = LikeSlayer.round(s.amount)
        s.assigned = s.amount
        SkillingTaskVarps.send(player)
    }

    enum class Assignment { STILL_GATHERING, NONE, ASSIGNED }

    /** "I need another assignment.": the current one first, else a new one. */
    fun newTask(player: Player): Assignment {
        if (of(player).active != null) return Assignment.STILL_GATHERING
        val t = pick(player) ?: return Assignment.NONE
        assign(player, t)
        return Assignment.ASSIGNED
    }

    /** The current task as a line with what's left ("Mine 120 iron ore"), or null: the Rewards window's. */
    fun describe(player: Player): String? {
        val s = of(player)
        val t = s.active ?: return null
        return t.describe(s.amount)
    }

    /** [describe] inside a sentence: "mine 120 iron ore". */
    fun errand(player: Player): String = describe(player).orEmpty().replaceFirstChar(Char::lowercase)

    /** Check's line, a Slayer gem's (SlayerItems.check): the gatherer's gem, the satchel, and the enchanted gem and helmets. */
    fun progress(player: Player): String {
        val s = of(player)
        val t = s.active ?: return "You need a new skilling task."
        return "You're assigned to ${t.doing}; only ${s.amount} more to go."
    }

    /** A task's points at each of [RANGES]' levels: the points of the Slayer master its size comes from; Turael's pay none, these 1. */
    private val POINTS = RANGES.map { (level, master) -> level to maxOf(1, master.taskPoints[0]) }

    /**
     * A task's points, before the streak: 10, or on a world with [ServerConstants.SKILLING_POINTS_BY_LEVEL] by the
     * player's [level] in its skill, as its size is ([POINTS]); with [LikeSlayer], Duradel's at the highest levels too.
     * Never under [ServerConstants.SKILLING_POINTS_LEAST].
     */
    fun base(level: Int): Int = maxOf(ServerConstants.SKILLING_POINTS_LEAST, if (LikeSlayer.on && level >= LikeSlayer.TOP) LikeSlayer.TOP_POINTS
        else if (!ServerConstants.SKILLING_POINTS_BY_LEVEL && !LikeSlayer.on) 10 else POINTS.first { level >= it.first }.second)

    /** The points for the [streak]th task in a row at [level]: [base], or an [easy] one's, and Slayer's bonuses' shape at every 10th, 50th, 100th and 1,000th. */
    fun points(streak: Int, level: Int, easy: Boolean = false): Int = (if (easy) ServerConstants.SKILLING_POINTS_EASIER else base(level)) * when {
        streak % 1000 == 0 -> 50
        streak % 100 == 0 -> 25
        streak % 50 == 0 -> 15
        streak % 10 == 0 -> 5
        else -> 1
    }

    private const val COUNTED = "academy:skilling-counted"

    /**
     * A successful gather of [amount] of [id] by [kind] (the skills' reward points), from [node] where there is one:
     * counts towards the task when it is one, and completes it at zero. A bountiful [node] counts down (RichPickings),
     * and an on-task gather may bring one. [xp] is what one of them gave, where it isn't always the same. With the full Gatherer's outfit some count twice (GatherersOutfit.extra).
     */
    @JvmStatic @JvmOverloads fun gathered(player: Player, kind: Kind, id: Int, amount: Int, node: Node? = null, xp: Double = 0.0) {
        player.removeAttribute(COUNTED)
        val bountiful = node != null && RichPickings.gathered(player, node)
        val s = of(player)
        val t = s.active ?: return
        if (amount <= 0 || !t.counts(kind, id, node)) return
        player.setAttribute(COUNTED, id)
        val counts = minOf(amount, s.amount)
        s.amount -= counts
        LikeSlayer.earn(s, t, counts, xp)
        val twice = minOf(GatherersOutfit.extra(player, counts), s.amount)
        s.amount -= twice
        if (twice > 0) player.sendMessage(if (twice == 1) "Your Gatherer's outfit helps: that counts twice towards your task." else "Your Gatherer's outfit helps: $twice of those count twice towards your task.")
        if (!bountiful) RichPickings.roll(player, kind, node)
        if (s.amount == 0) complete(player) else SkillingTaskVarps.send(player)
    }

    /** Whether the last [gathered] was [id] and counted towards the task: the satchel's test (Satchel.collect). */
    fun counted(player: Player, id: Int): Boolean = player.getAttribute(COUNTED, -1) == id

    /** The task is done: the streak and tally, the points (Slayer's preset dial and cap), [LikeSlayer]'s XP, the cape's trim. */
    fun complete(player: Player) {
        val s = of(player)
        s.amount = 0
        s.streak++
        s.completed++
        val level = s.task?.let { level(player, it) } ?: 1
        var points = (points(s.streak, level, s.easy) * SkillingExtend.factor(player, s.task?.kind?.skill)).roundToInt()
        // as SlayerManager: the preset's slayer_points above 1 multiplies the points
        if (platform.scaling.Scaling.slayerPoints > 1) points = (points * platform.scaling.Scaling.slayerPoints).toInt()
        val full = s.points >= MAX_POINTS
        s.points = minOf(MAX_POINTS, s.points + points)
        // SlayerManager's lines, in its plain colour; "skilling" keeps the client's Slayer plugin from taking them for its own
        if (full) player.sendMessages("You've completed your skilling task; you already have the most skilling points you can hold.", "Return to the Skilling master.")
        else player.sendMessages("You've completed ${s.streak} skilling tasks in a row and received $points points, with a total of ${s.points}",
            "You have completed ${s.completed} skilling tasks in total. Return to the Skilling master.")
        s.task?.let { LikeSlayer.finish(player, it) }
        SkillingTaskVarps.send(player)
        SkillingCape.upgrade(player)
    }
}

/** The Skilling master's tasks on the Rewards window's Tasks tab: Slayer's buttons, the same prices and block slots. */
object SkillingBoard : TaskBoard {
    override val points = Points.SKILLING
    override val noun = "skilling"
    override fun task(player: Player): String? = SkillingTasks.of(player).active?.noun
    override fun amount(player: Player): Int = SkillingTasks.of(player).amount
    /** Cancel (the Tasks tab's, and Get new task's replacing one), paid for in points: the task goes and the streak stays, as Slayer's cancel and as a block. */
    override fun cancel(player: Player) { clear(player) }
    private fun clear(player: Player) {
        SkillingTasks.of(player).amount = 0
        SkillingTaskVarps.send(player)
    }
    override fun blocked(player: Player): List<String> = SkillingTasks.of(player).let { s ->
        s.blocked.map { it.noun } + s.blockedSkills.map { "every ${Skills.SKILL_NAME[it]} task" }
    }
    override fun block(player: Player): String {
        val s = SkillingTasks.of(player)
        val t = s.active!!
        s.blocked.add(t)
        clear(player)
        return t.noun
    }
    override fun unblock(player: Player, i: Int): String? {
        val s = SkillingTasks.of(player)
        if (i >= s.blocked.size) {
            val skill = s.blockedSkills.elementAtOrNull(i - s.blocked.size) ?: return null
            s.blockedSkills.remove(skill)
            return "${Skills.SKILL_NAME[skill]} tasks"
        }
        val t = s.blocked[i]
        s.blocked.remove(t)
        return t.noun
    }

    /** Block skill: every task of the current one's skill, in one block slot; clears the task. Returns the skill's name. */
    fun blockSkill(player: Player): String {
        val s = SkillingTasks.of(player)
        val skill = s.active!!.kind.skill
        s.blockedSkills.add(skill)
        clear(player)
        return Skills.SKILL_NAME[skill]
    }
}

/**
 * The Skilling master's one-off unlocks, on the skilling mode's Unlock tab. [targets] are the assignments an unlock lets
 * the master give, as Slayer's Capability.tasks ([allows]).
 */
enum class SkillingUnlock(override val label: String, override val icon: Int, private val line: String, private val price: Int,
    val targets: List<Target> = emptyList()) : OneOff {
    RICH_PICKINGS("Rich pickings", org.rs09.consts.Items.GOLD_ORE_444, "On-task gathers may bring a bountiful node, yours for 2 minutes, worth 10 gathers and a task's points.", 150),
    BIRDS_EYE("Bird's eye", org.rs09.consts.Items.BIRDS_NEST_5073, "Bird's nests from on-task chopping go into your inventory, or their seeds into a carried seed box.", SkillingPerks.BIRDS_EYE_COST),
    GREEN_THUMB("Green thumb", org.rs09.consts.Items.PLANT_CURE_6036, "", SkillingPerks.GREEN_THUMB_COST),
    /** The Slayer master's unlock of the same name, for skilling points: one unlock, whichever points bought it (kept with Slayer's). */
    GOLD_ACCUMULATOR(Capability.GOLD_ACCUMULATOR.label, Capability.GOLD_ACCUMULATOR.icon, Capability.GOLD_ACCUMULATOR.text, Capability.GOLD_ACCUMULATOR.cost),
    /** The Slayer master's too, shared the same way: it teaches the slayer rings and the gatherer's rings (JewelleryCrafting.untaught). */
    RING_BLING(Capability.RING_BLING.label, SkillingRing.RINGS[0], "Learn to craft gatherer's rings and rings of slaying (75 Crafting).", Capability.RING_BLING.cost),
    BROADER_HORIZONS("Broader horizons", org.rs09.consts.Items.SEXTANT_2574, "The master may assign Agility laps, Firemaking, Cooking and Smithing. The satchel and Rich pickings don't apply to them.",
        SkillingPerks.BROADER_HORIZONS_COST, Target.values().filter { it.kind in Kind.HORIZONS }),
    RICH_VEINS("Rich veins", org.rs09.consts.Items.RUNITE_ORE_451, "The Skilling master may assign runite ore.", SkillingPerks.TOP_TIER_COST, listOf(Target.RUNITE_ORE)),
    ANCIENT_GROVES("Ancient groves", org.rs09.consts.Items.MAGIC_LOGS_1513, "The Skilling master may assign magic logs.", SkillingPerks.TOP_TIER_COST, listOf(Target.MAGIC_LOGS)),
    DEEP_WATERS("Deep waters", org.rs09.consts.Items.RAW_SHARK_383, "The Skilling master may assign sharks and monkfish.", SkillingPerks.TOP_TIER_COST, listOf(Target.SHARKS, Target.MONKFISH));

    override val cost: Int get() = if (this == RING_BLING) Capability.RING_BLING.cost else price
    override val text: String get() = if (this == GOLD_ACCUMULATOR) Capability.GOLD_ACCUMULATOR.text else if (homed) "Learn to craft gatherer's rings (75 Crafting)." else if (this == GREEN_THUMB) GreenThumb.says else if (this == BROADER_HORIZONS && LikeSlayer.on) WIDER else line
    /** The panel's two lines ([text] is the confirm box's). */
    override val cell: String get() = if (this == GOLD_ACCUMULATOR) Capability.GOLD_ACCUMULATOR.cell else if (this == BROADER_HORIZONS && LikeSlayer.on) WIDER_CELL else if (homed) text else CELLS[this] ?: text
    /** Ring bling where each reward has one home (RewardHomes): the gatherer's rings alone, kept with the skilling unlocks. */
    private val homed: Boolean get() = this == RING_BLING && RewardHomes.on
    override val gear: Boolean get() = false
    override val points: Points get() = Points.SKILLING
    override fun has(player: Player): Boolean =
        if (homed) RewardHomes.knowsGatherers(player) else slayers()?.has(player) ?: (name in SkillingTasks.of(player).unlocks)
    /** The Slayer masters' unlock this one is, or null. */
    private fun slayers(): Capability? = when (this) {
        GOLD_ACCUMULATOR -> Capability.GOLD_ACCUMULATOR
        RING_BLING -> Capability.RING_BLING
        else -> null
    }
    override fun buy(player: Player): String = when {
        has(player) -> "You have already unlocked $label."
        this == GOLD_ACCUMULATOR && !platform.scaling.Power.on -> "$label has no power in this world."
        !Points.SKILLING.spend(player, cost) -> ""
        homed -> { SkillingTasks.of(player).unlocks.add(RewardHomes.GATHERERS); "You have unlocked $label." }
        this == RING_BLING -> { content.skill.slayer.SlayerManager.getInstance(player).flags.unlockRing(); "You have unlocked $label." }
        this == GOLD_ACCUMULATOR -> { SlayerRewards.of(player).unlocks.add(name); "You have unlocked $label." }
        else -> { SkillingTasks.of(player).unlocks.add(name); "You have unlocked $label." }
    }

    companion object {
        /** What the Skilling master sells: not the Gold accumulator where each reward has one home, the Slayer masters'. */
        fun sold(): List<SkillingUnlock> = values().filterNot { it == GOLD_ACCUMULATOR && RewardHomes.on }

        /** Broader horizons', with [LikeSlayer]'s skills. */
        private const val WIDER = "The master may assign Agility, Firemaking, Cooking, Smithing, Herblore, Crafting and Fletching. No satchel or Rich pickings."
        private const val WIDER_CELL = "Adds Agility and six skills that make things, Herblore to Smithing."
        private val CELLS: Map<SkillingUnlock, String> by lazy { mapOf(
            RICH_PICKINGS to "On-task gathers may bring a bountiful node, worth 10 gathers.",
            BIRDS_EYE to "On-task nests go to your pack, or seeds to a carried seed box.",
            BROADER_HORIZONS to "Adds Agility, Firemaking, Cooking and Smithing tasks.",
        ) }

        /** Whether the master may assign [target] to [player]: the targets an unlock adds wait for it, as Slayer's Capability.allows. */
        @JvmStatic fun allows(player: Player, target: Target): Boolean = values().none { target in it.targets && !it.has(player) }
    }
}

/** Saves the skilling tasks under "academySkilling". */
class SkillingSave : PersistPlayer {
    override fun savePlayer(player: Player, save: JSONObject) {
        val s = SkillingTasks.of(player)
        if (s.task == null && s.points == 0 && s.completed == 0 && s.blocked.isEmpty() && s.blockedSkills.isEmpty() && !s.storageRefunded && !s.gemGiven && s.unlocks.isEmpty()) return
        save["academySkilling"] = JSONObject().also {
            s.task?.let { t -> it["task"] = t.name }
            it["amount"] = s.amount.toString()
            if (s.assigned > 0) it["assigned"] = s.assigned.toString()
            it["points"] = s.points.toString()
            it["streak"] = s.streak.toString()
            it["completed"] = s.completed.toString()
            it["blocked"] = JSONArray().also { a -> s.blocked.forEach { t -> a.add(t.name) } }
            if (s.blockedSkills.isNotEmpty()) it["blockedSkills"] = JSONArray().also { a -> s.blockedSkills.forEach { k -> a.add(k.toString()) } }
            if (s.storageRefunded) it["storageRefunded"] = true
            if (s.gemGiven) it["gemGiven"] = true
            if (s.earned > 0) it["earned"] = s.earned.toString()
            if (s.easy) it["easy"] = true
            if (s.recentSkills.isNotEmpty()) it["recentSkills"] = JSONArray().also { a -> s.recentSkills.forEach { k -> a.add(k.toString()) } }
            if (s.recentTasks.isNotEmpty()) it["recentTasks"] = JSONArray().also { a -> s.recentTasks.values.flatten().forEach { t -> a.add(t.name) } }
            it["unlocks"] = JSONArray().also { a -> a.addAll(s.unlocks) }
        }
    }

    override fun parsePlayer(player: Player, data: JSONObject) {
        val json = data["academySkilling"] as? JSONObject ?: return
        val s = SkillingTasks.of(player)
        fun target(key: String) = json[key]?.toString()?.let { runCatching { Target.valueOf(it) }.getOrNull() }
        fun int(key: String) = json[key]?.toString()?.toInt() ?: 0
        s.task = target("task")
        s.amount = if (s.task == null) 0 else int("amount")
        s.assigned = int("assigned")
        s.points = int("points")
        s.streak = int("streak")
        s.completed = int("completed")
        (json["blocked"] as? JSONArray)?.forEach { n -> runCatching { Target.valueOf(n.toString()) }.getOrNull()?.let { s.blocked.add(it) } }
        (json["blockedSkills"] as? JSONArray)?.forEach { n -> n.toString().toIntOrNull()?.let { s.blockedSkills.add(it) } }
        (json["recentSkills"] as? JSONArray)?.forEach { n -> n.toString().toIntOrNull()?.let { s.recentSkills.add(it) } }
        (json["recentTasks"] as? JSONArray)?.mapNotNull { n -> runCatching { Target.valueOf(n.toString()) }.getOrNull() }?.groupBy { it.kind.skill }?.let { s.recentTasks.putAll(it) }
        s.storageRefunded = json["storageRefunded"] == true
        s.gemGiven = json["gemGiven"] == true
        s.earned = json["earned"]?.toString()?.toDoubleOrNull() ?: 0.0
        s.easy = json["easy"] == true
        s.legacyStored = target("stored")
        s.legacyStoredAmount = if (s.legacyStored == null) 0 else int("storedAmount")
        (json["unlocks"] as? JSONArray)?.forEach { s.unlocks.add(it.toString()) }
    }
}
