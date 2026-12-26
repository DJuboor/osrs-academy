package content.interfaces

import content.area.phas.PhasmatysZone
import content.data.Quests
import content.skill.construction.BoneOfferPlugin
import content.skill.herblore.FinishedPotion
import content.skill.prayer.BoneBuryListener
import content.skill.prayer.Bones
import core.api.isQuestComplete
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items
import platform.market.Recipes
import platform.scaling.Batching
import platform.scaling.XpRate

/**
 * What a player's own bank is worth in XP for the client's Banked Experience panel: each banked item a skill uses, what
 * can be made of it at the player's rate, and what those products make in turn. The recipes and their XP are the
 * skills' own tables (Recipes, Conversions, Bones). An item belongs to the recipe that is made from it (its first
 * input); the other inputs are its secondaries. The client multiplies: a use's XP is for one set, and a product adds to
 * its own item's count, so nothing is counted twice.
 */
object BankedXp {
    val SKILLS = listOf(Skills.HERBLORE, Skills.PRAYER, Skills.COOKING, Skills.SMITHING, Skills.CRAFTING, Skills.FLETCHING)
    private const val GILDED_ALTAR = 13197

    class Stack(val id: Int, val name: String, val amount: Int)
    /** [take] of the item (and [with]) make [makes], for [xp] at [level]. */
    class Use(val name: String, val level: Int, val xp: Double, val take: Int, val makes: Stack?, val with: List<Stack>)
    class Entry(val id: Int, val name: String, val amount: Int, val uses: List<Use>)

    /** What an answer needs of the player: the skill's [slot] (null: none of this panel's), their level and rate in it, their
     *  bank, and the potions they can't mix yet. */
    class Asked(val slot: Int?, val level: Int, val rate: Double, val bank: Map<Int, Int>, val locked: Set<String>, val druid: Boolean)

    /** [player]'s for the skill called [skill], read on the game thread; the [answer] is worked out off it. */
    fun ask(player: Player, skill: String): Asked {
        val slot = SKILLS.firstOrNull { Skills.SKILL_NAME[it].equals(skill, true) } ?: return Asked(null, 0, 0.0, emptyMap(), emptySet(), false)
        val bank = HashMap<Int, Int>()
        for (i in player.bank.toArray()) if (i != null && i.amount > 0) bank.merge(i.id, i.amount, Int::plus)
        return Asked(slot, player.skills.getStaticLevel(slot), XpRate.of(player, slot), bank,
            if (slot == Skills.HERBLORE) FinishedPotion.values().filter { !it.canMake(player) }.map { "mix ${it.name}" }.toSet() else emptySet(), isQuestComplete(player, Quests.DRUIDIC_RITUAL))
    }

    /** The panel's answer: the skill's items, and [banked]: how many of each secondary the bank holds. */
    fun answer(a: Asked): Map<String, Any> {
        val slot = a.slot ?: return mapOf("error" to "no banked XP for this skill")
        if (slot == Skills.HERBLORE && !a.druid) return mapOf("error" to "Finish Druidic Ritual to start Herblore.")
        val bank = a.bank
        val items = items(a)
        val banked = items.flatMap { it.uses }.flatMap { it.with }.associate { it.id to (bank[it.id] ?: 0) + ground(it.id, bank) }
        return mapOf("skill" to Skills.SKILL_NAME[slot], "items" to items.map { json(it) }, "banked" to banked)
    }

    private fun json(e: Entry) = mapOf("id" to e.id, "name" to e.name, "amount" to e.amount, "uses" to e.uses.map { u ->
        mapOf("name" to u.name, "level" to u.level, "xp" to u.xp, "take" to u.take, "makes" to u.makes?.let { json(it) }, "with" to u.with.map { json(it) }) })
    private fun json(s: Stack) = mapOf("id" to s.id, "name" to s.name, "amount" to s.amount)

    /** The items of [slot] in [bank] and all that can be made of them, each with its uses: those of the player's level first, a quest's own things after the rest, the most XP an item first, then the most with what its product makes (bones as listed: burying them). */
    fun items(a: Asked): List<Entry> {
        val slot = a.slot!!; val level = a.level; val bank = a.bank
        val uses = if (slot == Skills.PRAYER) prayer(a.rate) else recipes(slot, a.rate, a.locked)
        val worth = HashMap<Int, Double>()
        fun total(u: Use): Double = (u.xp + (u.makes?.let { m -> m.amount * worth.getOrPut(m.id) {
            worth[m.id] = 0.0 // an item made of itself adds nothing
            uses[m.id].orEmpty().filter { it.level <= level }.maxOfOrNull { total(it) } ?: 0.0
        } } ?: 0.0)) / u.take
        val all = HashMap<Int, List<Use>>()
        val open = ArrayDeque(bank.keys.filter { it in uses })
        while (open.isNotEmpty()) {
            val id = open.removeFirst()
            if (id in all) continue
            all[id] = if (slot == Skills.PRAYER) uses.getValue(id) else uses.getValue(id).sortedWith(compareByDescending<Use> { it.level <= level }.thenByDescending { it.makes == null || ItemDefinition.forId(it.makes.id).isTradeable }.thenByDescending { it.xp / it.take }.thenByDescending { total(it) })
            for (u in all.getValue(id)) if (u.makes != null && u.makes.id in uses) open.add(u.makes.id)
        }
        return uses.keys.filter { it in all }.map { Entry(it, name(it), bank[it] ?: 0, all.getValue(it)) }
    }

    /** Each item's uses in [slot], in the tables' order; a use that leads to no XP is none. */
    private fun recipes(slot: Int, rate: Double, locked: Set<String>): Map<Int, List<Use>> {
        // a conversion counts where it gives XP itself: filling pies and stews would count the bank's cooked food
        val all = (Recipes.all + Recipes.conversions.filter { it.xp > 0 }).filter { r -> r.skill == slot && r.inputs.none { it.rune } && r.name !in locked }
        val uses = LinkedHashMap<Int, MutableList<Use>>()
        for (r in all) {
            val made = r.outputs.first().let { if (r.batch == Recipes.Batch.POTION) Recipes.Stack(Batching.dose(it.id), it.amount) else it }
            val main = r.inputs.first()
            val by = (r.inputs + made).map { it.amount }.reduce(::gcd)
            val list = uses.getOrPut(main.id) { ArrayList() }
            if (list.any { it.makes?.id == made.id }) continue
            list.add(Use(name(made.id), r.level, r.xp * rate / by, main.amount / by, stack(made.id, made.amount / by), r.inputs.drop(1).map { stack(it.id, it.amount / by) }))
        }
        fun pays(u: Use, seen: Set<Int>): Boolean = u.xp > 0 || u.makes!!.id !in seen && uses[u.makes.id].orEmpty().any { pays(it, seen + u.makes.id) }
        return uses.mapValues { (id, list) -> list.filter { pays(it, setOf(id)) } }.filterValues { it.isNotEmpty() }
    }

    private fun prayer(rate: Double): Map<Int, List<Use>> {
        fun uses(first: String, xp: Double, ecto: Boolean) = listOfNotNull(
            Use(first, 1, xp * rate, 1, null, emptyList()),
            Use("Gilded altar, both burners lit", 1, xp * BoneOfferPlugin.getMod(GILDED_ALTAR, true, true) * rate, 1, null, emptyList()),
            if (ecto) Use("Ectofuntus", 1, xp * PhasmatysZone.ECTOFUNTUS_XP * rate, 1, null, listOf(stack(Items.BUCKET_OF_SLIME_4286, 1))) else null)
        return Bones.values().associate { it.itemId to uses("Bury", it.experience, it.bonemealId != null) } +
            (BoneBuryListener.ACCURSED_ASHES to uses("Scatter", BoneBuryListener.ACCURSED_ASHES_XP, true))
    }

    /** How many of [id] the bank's own whole ones grind into (unicorn horns for the dust). */
    private fun ground(id: Int, bank: Map<Int, Int>): Int =
        Recipes.all.filter { it.name.startsWith("grind ") && it.outputs.first().id == id }.distinctBy { it.inputs.first().id }
            .sumOf { r -> (bank[r.inputs.first().id] ?: 0) / r.inputs.first().amount * r.outputs.first().amount }

    private fun stack(id: Int, amount: Int) = Stack(id, name(id), amount)
    private fun name(id: Int) = ItemDefinition.forId(id).name
    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
