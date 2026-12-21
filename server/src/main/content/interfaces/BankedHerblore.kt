package content.interfaces

import content.data.Quests
import content.skill.herblore.FinishedPotion
import content.skill.herblore.Herbs
import content.skill.herblore.UnfinishedPotion
import content.system.groupironman.GroupStorage
import core.ServerConstants
import core.api.InputType
import core.api.addDialogueAction
import core.api.isQuestComplete
import core.api.sendDialogueOptions
import core.api.sendInputDialogue
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import platform.scaling.Scaling
import kotlin.math.ceil

/** Read-only, using the world's XP curve and recipes. Includes cleaning, excludes temporary bonuses. */
object BankedHerblore {
    private const val WATER = 227
    private val choices = listOf(null, FinishedPotion.PRAYER_POTION, FinishedPotion.SUPER_RESTORE,
        FinishedPotion.SARADOMIN_BREW, FinishedPotion.RANGING_POTION)
    private val bases = UnfinishedPotion.values().filter { it.base.id == WATER }.associateBy { it.potion.id }

    fun open(player: Player) {
        if (!player.bank.isOpen || GroupStorage.shown(player)) return
        if (!isQuestComplete(player, Quests.DRUIDIC_RITUAL)) {
            sendMessage(player, "Finish Druidic Ritual to start Herblore.")
            return
        }
        sendDialogueOptions(player, "Which potions should you make first?", "Highest XP per potion", "Prayer potions",
            "Super restores", "Saradomin brews", "Ranging potions")
        addDialogueAction(player) { p, button ->
            if (button - 2 in choices.indices) {
                val first = choices[button - 2]
                sendInputDialogue(p, InputType.NUMERIC, "Target Herblore level (3 to 99)") { value ->
                    if (p.bank.isOpen && !GroupStorage.shown(p)) {
                        val goal = value.toString().toIntOrNull()
                        if (goal == null || goal !in 3..99) sendMessage(p, "Choose a level from 3 to 99.")
                        else report(p, goal, first)
                    }
                }
            }
        }
    }

    data class Plan(val xp: Double, val level: Int, val batches: Map<FinishedPotion, Int>,
                    val finish: FinishedPotion?, val extra: Int, val short: Map<Int, Int>)

    fun plan(player: Player, goal: Int, first: FinishedPotion?, rate: Double): Plan {
        val skills = player.skills
        var xp = skills.getExperience(Skills.HERBLORE)
        val start = xp
        val stock = mutableMapOf<Int, Int>()
        for (item in player.bank.toArray().filterNotNull()) if (item.amount > 0) stock[item.id] = item.amount
        fun have(id: Int) = stock[id] ?: 0
        fun take(id: Int, n: Int) { stock[id] = have(id) - n }
        val recipes = FinishedPotion.values().filter { it.experience > 0 && it.unfinished.id in bases && it.canMake(player) }
            .sortedWith(compareByDescending<FinishedPotion> { it == first }.thenByDescending { it.experience })
        val made = linkedMapOf<FinishedPotion, Int>()
        var level: Int
        do {
            level = skills.levelFromXP(xp)
            for (h in Herbs.values()) {
                val n = have(h.herb.id)
                if (n > 0 && h.level <= level) {
                    take(h.herb.id, n)
                    stock[h.product.id] = have(h.product.id) + n
                    xp += n * h.experience * rate
                }
            }
            for (r in recipes) {
                if (r.level > level) continue
                val base = bases.getValue(r.unfinished.id)
                val ready = have(r.unfinished.id)
                val mix = if (base.level > level) 0 else minOf(have(base.ingredient.id), have(WATER))
                val n = minOf(have(r.ingredient.id) / r.ingredient.amount, ready + mix)
                if (n <= 0) continue
                val fresh = maxOf(0, n - ready)
                take(r.unfinished.id, n - fresh)
                take(base.ingredient.id, fresh)
                take(WATER, fresh)
                take(r.ingredient.id, n * r.ingredient.amount)
                made[r] = (made[r] ?: 0) + n
                xp += n * r.experience * rate
            }
        } while (skills.levelFromXP(xp) > level)
        val finish = recipes.firstOrNull { it.level <= level && bases.getValue(it.unfinished.id).level <= level }
        val short = linkedMapOf<Int, Int>()
        var extra = 0
        if (finish != null && rate > 0 && xp < skills.getExperienceByLevel(goal)) {
            extra = ceil((skills.getExperienceByLevel(goal) - xp) / (finish.experience * rate)).toInt()
            fun need(id: Int, n: Int) { if (n > have(id)) short[id] = n - have(id) }
            val fresh = maxOf(0, extra - have(finish.unfinished.id))
            need(bases.getValue(finish.unfinished.id).ingredient.id, fresh)
            need(WATER, fresh)
            need(finish.ingredient.id, extra * finish.ingredient.amount)
        }
        return Plan(xp - start, level, made, finish, extra, short)
    }

    private fun report(p: Player, goal: Int, first: FinishedPotion?) {
        val rate = p.skills.experienceMultiplier * ServerConstants.XP_MULTIPLIER * Scaling.skillXp(Skills.HERBLORE)
        val plan = plan(p, goal, first, rate)
        sendMessage(p, "Herblore with banked herbs and water vials (no bonuses) +${plan.xp.toLong()} XP, level ${plan.level}.")
        for (group in plan.batches.entries.chunked(3))
            sendMessage(p, group.joinToString(", ") { (recipe, n) -> "$n x ${recipe.potion.name.substringBefore('(')}" })
        when {
            plan.level >= goal -> sendMessage(p, "You can reach level $goal with these supplies.")
            plan.extra == 0 || plan.finish == null -> sendMessage(p, "No available potion recipe yet.")
            else -> {
                sendMessage(p, "For level $goal, make ${plan.extra} more ${plan.finish.potion.name.substringBefore('(')}.")
                sendMessage(p, "Still needed " + plan.short.entries.joinToString(", ") { (id, n) -> "$n x ${Item(id).name}" })
            }
        }
    }
}
