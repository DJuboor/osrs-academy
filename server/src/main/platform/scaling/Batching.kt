package platform.scaling

import core.api.addItemOrDrop
import core.api.getAttribute
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.Item
import kotlin.math.max
import kotlin.math.min

/**
 * Batching (server/data/academy/presets.json): the batch dial's speed-up of gathering and making.
 *
 * - Gathering ([gathered]: fish, logs, ore, Hunter catches) yields a batch an action, the extras noted.
 * - A making action ([process]: smelting, smithing, cooking, Herblore, Fletching, Crafting, Summoning's pouches and
 *   scrolls, enchanting bolts and jewellery, a lectern's tablets) turns up to a batch of sets of its inputs into a batch of its products:
 *   the action takes its own set as it always did, [process] takes up to batch - 1 more from what the player holds,
 *   loose items first, and gives what they make, noted. Nothing is made from nothing, so every product keeps its full
 *   price: shops, the bots and alchemy pay what they pay on a world with batch 1.
 * - Every item a batch gathers or makes past the action's own earns the action's XP ([xp], [extra]): a batch of five
 *   is five actions' XP, as five actions on a world with batch 1.
 * - Noted inputs work: [ready] puts one set of an action's inputs in the inventory from their notes where the action
 *   reads them unnoted, and a noted input used on a range, an anvil, a knife or the like is used as the item ([forUse]).
 * - What doesn't take notes (an altar, a fire, a tanner) says so to a player who holds them ([refuse]).
 * - Only where the dial batches (above 1): at batch 1 noted inputs count for nothing ([held], [take]), as in OSRS, so a
 *   furnace, an anvil or a range neither offers nor takes notes.
 */
object Batching {
    val batch get() = Preset.long("batch").toInt()

    /**
     * The potion Herblore makes in place of [product]: its 4-dose form when the preset's potion_doses is 4 (2009 made 3),
     * for a potion mixed from a herb's unfinished potion (a mix of potions keeps its doses).
     */
    @JvmStatic fun dose(product: Int): Int {
        if (Preset.long("potion_doses") < 4 || product !in fromHerbs) return product
        return content.data.consumables.Consumables.getConsumableById(product)?.consumable?.ids?.firstOrNull() ?: product
    }

    /** The potions mixed from a herb's unfinished potion, every dose of each. */
    private val fromHerbs: Set<Int> by lazy {
        val unf = content.skill.herblore.UnfinishedPotion.values().map { it.potion.id }.toSet()
        content.skill.herblore.FinishedPotion.values().filter { it.unfinished.id in unf }.flatMap { f ->
            content.data.consumables.Consumables.getConsumableById(f.potion.id)?.consumable?.ids?.toList() ?: listOf(f.potion.id)
        }.toSet()
    }

    /** Whether [player] can take one more [product] from gathering: a free slot, or, where the dial batches, a stack of its notes. */
    @JvmStatic fun mayGather(player: Player, product: Int): Boolean = player.inventory.freeSlots() > 0 || ontoNotes(player, product)

    private fun ontoNotes(player: Player, product: Int): Boolean =
        batch > 1 && !onTutorial(player) && noteOf(product).let { it > 0 && player.inventory.getAmount(it) > 0 }

    /** What a gathering action itself gives: loose while there is a free slot, then onto the notes held. */
    @JvmStatic fun gather(player: Player, product: Int, made: Int) {
        if (player.inventory.freeSlots() == 0 && ontoNotes(player, product)) give(player, product, made)
        else addItemOrDrop(player, product, made)
    }

    /**
     * A batch of [made] x the batch dial for what gathering gives (fish, logs, ores, Hunter catches): the extras noted.
     */
    @JvmStatic fun gathered(player: Player, product: Int, made: Int) {
        val n = made * (batch - 1)
        if (n < 1 || product <= 0 || onTutorial(player)) return
        val amount = min(n, player.inventory.getMaximumAdd(Item(output(product))))
        if (amount <= 0) return
        give(player, product, amount)
        extra(player, amount.toDouble() / made)
    }

    /**
     * After a making action took its own set of [inputs] and gave [made] of [product]: up to batch - 1 more sets taken
     * from what [player] holds (loose items first, then notes), and [made] more [product] for each,
     * noted where the item has a note; then one set put ready for the next action ([ready]). Returns the sets taken.
     */
    @JvmStatic fun process(player: Player, inputs: List<Item>, product: Int, made: Int): Int =
        processBatch(player, inputs, product, made)

    @JvmStatic fun cook(player: Player, raw: Item, cooked: Int, burned: Boolean) =
        processBatch(player, listOf(raw), cooked, 1, awardXp = !burned)

    /** Spend bars directly. Expanding a stack into five loose bars can fail even with room for a platebody. */
    @JvmStatic fun smithFirst(player: Player, bars: Item, product: Item): Boolean {
        if (held(player, bars.id) < bars.amount) return false
        val used = content.minigame.dungeoneering.RewardScrolls.barsUsed(player, bars.id, bars.amount)
        val input = Item(bars.id, used)
        val noted = if (room(player) > 0 && player.inventory.getAmount(bars.id) == 0) noteOf(product.id) else -1
        val id = if (noted > 0) noted else product.id
        if (!fits(player, listOf(input), 1, id, product.amount, -1) || !take(player, input)) return false
        return player.inventory.add(Item(id, product.amount))
    }

    @JvmStatic fun smith(player: Player, bars: Item, product: Item) =
        processBatch(player, listOf(bars), product.id, product.amount, smithing = bars.amount >= 3, prepareNext = false)

    fun processBatch(player: Player, inputs: List<Item>, product: Int, made: Int, byproduct: Int = -1,
                     awardXp: Boolean = true, smithing: Boolean = false, prepareNext: Boolean = true): Int {
        if (room(player) < 1) return 0
        val recipe = recipe(inputs)
        var sets = more(player, recipe)
        if (product > 0 && made > 0) {
            val id = output(product)
            // The scroll can save one bar per set. Leave it in the pack instead of refunding a new stack.
            val minimum = if (smithing) recipe.map { Item(it.id, it.amount - 1) } else recipe
            while (sets > 0 && !fits(player, minimum, sets, id, made * sets, byproduct)) sets--
        }
        if (sets > 0) {
            for (i in recipe) {
                val amount = if (!smithing) i.amount * sets else (1..sets).sumOf {
                    content.minigame.dungeoneering.RewardScrolls.barsUsed(player, i.id, i.amount)
                }
                take(player, Item(i.id, amount))
            }
            if (product > 0 && made > 0) give(player, product, made * sets)
            if (byproduct > 0) give(player, byproduct, sets)
            if (awardXp) extra(player, sets.toDouble())
        }
        if (prepareNext) ready(player, recipe, quiet = true)
        return sets
    }

    /** A player's last XP this tick (its skill, base XP and modifier flag), and the extra actions a batch owes it. */
    private class Owed(var tick: Int = -1, var skill: Int = -1, var base: Double = 0.0, var mod: Boolean = true, var extraTick: Int = -1, var extra: Double = 0.0)
    private val owed = java.util.WeakHashMap<Player, Owed>()
    private val granting = ThreadLocal.withInitial { false }

    /**
     * A batch did [n] actions' work past its own: their XP, the action's own times [n]. An action gives its XP after its
     * batch ([xp] then scales it) or before (given here, the same tick's XP times [n]); a burnt batch, which gives none, owes none.
     */
    private fun extra(player: Player, n: Double) {
        if (n <= 0.0) return
        val o = synchronized(owed) { owed.getOrPut(player) { Owed() } }
        val now = core.game.world.GameWorld.ticks
        if (o.tick == now && o.skill >= 0) {
            granting.set(true)
            try { player.skills.addExperience(o.skill, o.base * n, o.mod) } finally { granting.remove() }
        } else { o.extraTick = now; o.extra = n }
    }

    /**
     * Skills.addExperience's base [experience] of [slot] for [player], scaled by the extra actions a batch did this tick
     * before it (extra), and kept as the tick's last for a batch done after it.
     */
    @JvmStatic fun xp(player: Player, slot: Int, experience: Double, playerMod: Boolean): Double {
        if (granting.get() || batch <= 1) return experience
        val o = synchronized(owed) { owed.getOrPut(player) { Owed() } }
        val now = core.game.world.GameWorld.ticks
        var out = experience
        if (o.extraTick == now && o.extra > 0.0) { out = experience * (1 + o.extra); o.extra = 0.0; o.extraTick = -1 }
        o.tick = now; o.skill = slot; o.base = experience; o.mod = playerMod
        return out
    }

    @JvmStatic fun process(player: Player, inputs: Array<Item>, product: Int, made: Int): Int = process(player, inputs.toList(), product, made)

    /** How many more sets than an action's own [player]'s action may take: batch - 1, none on Tutorial Island. */
    @JvmStatic fun room(player: Player): Int = if (batch <= 1 || onTutorial(player)) 0 else batch - 1

    /** How many more sets of [inputs] than an action's own [player] holds, unnoted or noted, up to [room]. */
    @JvmStatic fun more(player: Player, inputs: List<Item>): Int =
        if (inputs.isEmpty()) 0 else min(room(player), inputs.minOf { held(player, it.id) / max(1, it.amount) })

    private fun recipe(inputs: List<Item>): List<Item> {
        if (inputs.size < 2 || inputs.map { it.id }.distinct().size == inputs.size) return inputs
        return inputs.groupBy { it.id }.map { (id, same) -> Item(id, same.sumOf { it.amount }) }
    }

    private fun output(product: Int) = noteOf(product).takeIf { it > 0 } ?: product

    /** Count only slots actually freed by consuming these sets. A partial stack stays in its slot. */
    private fun fits(player: Player, inputs: List<Item>, sets: Int, id: Int, amount: Int, byproduct: Int): Boolean {
        val inv = player.inventory
        fun slotsFor(item: Int, n: Int): Int {
            if (!ItemDefinition.forId(item).isStackable) return n
            val existing = inv.getAmount(item)
            return when {
                existing == 0 -> 1
                n <= Int.MAX_VALUE - existing -> 0
                else -> inv.capacity() + 1
            }
        }
        val needed = slotsFor(id, amount) + if (byproduct > 0) slotsFor(output(byproduct), sets) else 0
        if (needed <= inv.freeSlots()) return true
        var slots = inv.freeSlots()
        for (input in inputs) {
            val need = input.amount * sets
            val loose = inv.getAmount(input.id)
            if (!input.definition.isStackable) slots += min(need, loose)
            else if (loose > 0 && need >= loose) slots++
            val note = noteOf(input.id)
            if (note > 0 && need > loose && need - loose == inv.getAmount(note)) slots++
        }
        return slots >= needed
    }

    /** [made] of [product] to [player], noted where it has a note. */
    @JvmStatic fun give(player: Player, product: Int, made: Int) {
        if (made < 1) return
        addItemOrDrop(player, output(product), made)
    }

    /** [id] held in the inventory: its unnoted ones, and its noted stack where the dial batches (batch 1: unnoted only). */
    @JvmStatic fun held(player: Player, id: Int): Int {
        val note = if (batch > 1) noteOf(id) else -1
        return player.inventory.getAmount(id) + if (note > -1) player.inventory.getAmount(note) else 0
    }

    /** Take loose items before notes so the product can use the vacated slots. */
    @JvmStatic fun take(player: Player, item: Item): Boolean {
        if (item.amount < 1) return true
        if (held(player, item.id) < item.amount) return false
        val note = if (batch > 1) noteOf(item.id) else -1
        val loose = min(item.amount, player.inventory.getAmount(item.id))
        if (loose > 0 && !player.inventory.remove(Item(item.id, loose))) return false
        return loose == item.amount || player.inventory.remove(Item(note, item.amount - loose))
    }

    /**
     * One set of [inputs] unnoted in [player]'s inventory, taken from their notes where short and there is room: what an
     * action that reads its inputs unnoted needs to begin. True when the set is there; where only a slot is missing the player is told, unless [quiet].
     */
    @JvmStatic @JvmOverloads fun ready(player: Player, inputs: List<Item>, quiet: Boolean = false): Boolean {
        val needed = recipe(inputs)
        val inv = player.inventory
        var slots = inv.freeSlots()
        val missing = ArrayList<Item>()
        for (i in needed) {
            val n = i.amount - inv.getAmount(i.id)
            if (n <= 0) continue
            val note = noteOf(i.id)
            if (batch <= 1 || note < 0 || inv.getAmount(note) < n) return false
            slots -= n
            if (inv.getAmount(note) == n) slots++
            missing.add(Item(i.id, n))
        }
        if (slots < 0) {
            if (!quiet) player.sendMessage(NO_ROOM)
            return false
        }
        for (i in missing) inv.remove(Item(noteOf(i.id), i.amount))
        for (i in missing) inv.add(i)
        return true
    }

    @JvmStatic fun ready(player: Player, vararg inputs: Item): Boolean = ready(player, inputs.toList())

    private const val NO_ROOM = "You need more free inventory space to take the materials out of your notes."

    /** Tells [player], who holds any of [ids] only as notes, why they are not used here; false, with nothing said, when they hold none. */
    @JvmStatic fun refuse(player: Player, vararg ids: Int): Boolean {
        val id = ids.firstOrNull { id -> noteOf(id).let { it > -1 && player.inventory.getAmount(it) > 0 } } ?: return false
        if (ids.any { player.inventory.getAmount(it) > 0 }) return false
        player.sendMessage(notesOnly(id))
        return true
    }

    /** Why a noted [item] used on something was not used as the item ([forUse]). */
    fun refuseUse(player: Player, item: Item) {
        val id = item.definition.noteId
        player.sendMessage(if (batch > 1 && id in inputs) NO_ROOM else notesOnly(id))
    }

    private fun notesOnly(id: Int) = "Banknotes of ${ItemDefinition.forId(id).name.lowercase()} can't be used here. A bank will swap them for the items."

    /** The note of an unnoted [id], else -1. */
    private fun noteOf(id: Int): Int = ItemDefinition.forId(id)?.takeIf { it.isUnnoted && it.noteId > -1 && it.noteId != id }?.noteId ?: -1

    /**
     * A noted item used on something (PacketProcessor's use-with) where its unnoted form is an input of a batched making
     * action: only the item needed to start put unnoted in the inventory, and that
     * item, in its slot, returned to use in its place; null for anything else.
     */
    @JvmStatic fun forUse(player: Player, item: Item): Item? {
        if (batch <= 1) return null
        val def = item.definition ?: return null
        if (def.isUnnoted || def.noteId < 0) return null
        val id = def.noteId
        if (id !in inputs || !ready(player, listOf(Item(id)), quiet = true)) return null
        val slot = player.inventory.getSlot(Item(id))
        return if (slot < 0) null else player.inventory[slot]
    }

    /** Every input of a batched making action (platform.market.Recipes and Conversions), with the most one action takes of it. */
    private var inputsCache: Map<Int, Int>? = null
    private var inputsAt = -1
    private val inputs: Map<Int, Int> get() = inputsCache?.takeIf { inputsAt == platform.market.Recipes.version } ?: run {
        val out = HashMap<Int, Int>()
        for (r in platform.market.Recipes.all + platform.market.Recipes.conversions) if (r.batch != platform.market.Recipes.Batch.NONE)
            for (i in r.inputs) if (!i.rune && i.id != org.rs09.consts.Items.COINS_995) out[i.id] = max(out[i.id] ?: 0, i.amount)
        inputsAt = platform.market.Recipes.version
        out.also { inputsCache = it }
    }

    /** What a batched making action makes (platform.market.Recipes), each dose of a potion with it. */
    val made: Set<Int> by lazy {
        val out = HashSet<Int>()
        for (r in platform.market.Recipes.all + platform.market.Recipes.conversions) if (r.batch != platform.market.Recipes.Batch.NONE) for (o in r.outputs) {
            out.add(o.id)
            content.data.consumables.Consumables.getConsumableById(o.id)?.consumable?.ids?.forEach { out.add(it) }
        }
        out
    }

    /** A person still on Tutorial Island makes one at a time: the island teaches each step with what it hands out. */
    private fun onTutorial(player: Player) = !player.isArtificial && !getAttribute(player, "tutorial:complete", false)
}
