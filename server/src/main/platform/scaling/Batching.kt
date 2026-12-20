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
 *   scrolls, enchanting bolts and jewellery) turns up to a batch of sets of its inputs into a batch of its products:
 *   the action takes its own set as it always did, [process] takes up to batch - 1 more from what the player holds,
 *   noted stacks first, and gives what they make, noted. Nothing is made from nothing, so every product keeps its full
 *   price: shops, the bots and alchemy pay what they pay on a world with batch 1.
 * - Every item a batch gathers or makes past the action's own earns the action's XP ([xp], [extra]): a batch of five
 *   is five actions' XP, as five actions on a world with batch 1.
 * - Noted inputs work: [ready] puts one set of an action's inputs in the inventory from their notes where the action
 *   reads them unnoted, and a noted input used on a range, an anvil, a knife or the like is used as the item ([forUse]).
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

    /**
     * A batch of [made] x the batch dial for what gathering gives (fish, logs, ores, Hunter catches): the extras noted.
     */
    @JvmStatic fun gathered(player: Player, product: Int, made: Int) {
        val n = made * (batch - 1)
        if (n < 1 || product <= 0 || onTutorial(player)) return
        give(player, product, n)
        extra(player, n.toDouble() / made)
    }

    /**
     * After a making action took its own set of [inputs] and gave [made] of [product]: up to batch - 1 more sets taken
     * from what [player] holds (each input's noted stack first, then unnoted ones), and [made] more [product] for each,
     * noted where the item has a note; then one set put ready for the next action ([ready]). Returns the sets taken.
     */
    @JvmStatic fun process(player: Player, inputs: List<Item>, product: Int, made: Int): Int {
        if (room(player) < 1) return 0
        val sets = more(player, inputs)
        for (i in inputs) take(player, Item(i.id, i.amount * sets))
        if (sets > 0 && product > 0 && made > 0) give(player, product, made * sets)
        ready(player, inputs)
        extra(player, sets.toDouble())
        return sets
    }

    /** A player's last XP this tick (its skill, base XP and modifier flag), and the extra actions a batch owes it. */
    private class Owed(var tick: Int = -1, var skill: Int = -1, var base: Double = 0.0, var mod: Boolean = true, var extraTick: Int = -1, var extra: Double = 0.0)
    private val owed = java.util.WeakHashMap<Player, Owed>()
    private var granting = false

    /**
     * A batch did [n] actions' work past its own: their XP, the action's own times [n]. An action gives its XP after its
     * batch ([xp] then scales it) or before (given here, the same tick's XP times [n]); a burnt batch, which gives none, owes none.
     */
    private fun extra(player: Player, n: Double) {
        if (n <= 0.0) return
        val o = synchronized(owed) { owed.getOrPut(player) { Owed() } }
        val now = core.game.world.GameWorld.ticks
        if (o.tick == now && o.skill >= 0) {
            granting = true
            try { player.skills.addExperience(o.skill, o.base * n, o.mod) } finally { granting = false }
        } else { o.extraTick = now; o.extra = n }
    }

    /**
     * Skills.addExperience's base [experience] of [slot] for [player], scaled by the extra actions a batch did this tick
     * before it (extra), and kept as the tick's last for a batch done after it.
     */
    @JvmStatic fun xp(player: Player, slot: Int, experience: Double, playerMod: Boolean): Double {
        if (granting || batch <= 1) return experience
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

    /** [made] of [product] to [player], noted where it has a note. */
    @JvmStatic fun give(player: Player, product: Int, made: Int) {
        if (made < 1) return
        val def = ItemDefinition.forId(product)
        addItemOrDrop(player, if (def.isUnnoted && def.noteId > -1) def.noteId else product, made)
    }

    /** [id] held in the inventory: its unnoted ones, and its noted stack where the dial batches (batch 1: unnoted only). */
    @JvmStatic fun held(player: Player, id: Int): Int {
        val note = if (batch > 1) noteOf(id) else -1
        return player.inventory.getAmount(id) + if (note > -1) player.inventory.getAmount(note) else 0
    }

    /** Takes [item] from the inventory, its noted stack first (where the dial batches), then unnoted ones; nothing when short. */
    @JvmStatic fun take(player: Player, item: Item): Boolean {
        if (item.amount < 1) return true
        if (held(player, item.id) < item.amount) return false
        val note = if (batch > 1) noteOf(item.id) else -1
        val noted = if (note > -1) min(item.amount, player.inventory.getAmount(note)) else 0
        if (noted > 0) player.inventory.remove(Item(note, noted))
        if (item.amount > noted) player.inventory.remove(Item(item.id, item.amount - noted))
        return true
    }

    /**
     * One set of [inputs] unnoted in [player]'s inventory, taken from their notes where short and there is room: what an
     * action that reads its inputs unnoted needs to begin. True when the set is there.
     */
    @JvmStatic fun ready(player: Player, inputs: List<Item>): Boolean {
        for (i in inputs) unnote(player, i.id, i.amount - player.inventory.getAmount(i.id))
        return inputs.all { player.inventory.getAmount(it.id) >= it.amount }
    }

    @JvmStatic fun ready(player: Player, vararg inputs: Item): Boolean = ready(player, inputs.toList())

    /** Up to [n] of [id] from its noted stack into the inventory unnoted, as room allows (a slot is kept free for what is made). */
    private fun unnote(player: Player, id: Int, n: Int) {
        val note = noteOf(id)
        if (n < 1 || note < 0 || batch <= 1) return
        val k = minOf(n, player.inventory.getAmount(note), player.inventory.freeSlots() - 1 + (if (player.inventory.getAmount(note) <= n) 1 else 0))
        if (k > 0 && player.inventory.remove(Item(note, k))) player.inventory.add(Item(id, k))
    }

    /** The note of an unnoted [id], else -1. */
    private fun noteOf(id: Int): Int = ItemDefinition.forId(id)?.takeIf { it.isUnnoted && it.noteId > -1 && it.noteId != id }?.noteId ?: -1

    /**
     * A noted item used on something (PacketProcessor's use-with) where its unnoted form is an input of a batched making
     * action: a batch's worth (or a set, where more, as a platebody's five bars) put unnoted in the inventory, and that
     * item, in its slot, returned to use in its place; null for anything else.
     */
    @JvmStatic fun forUse(player: Player, item: Item): Item? {
        if (batch <= 1) return null
        val def = item.definition ?: return null
        if (def.isUnnoted || def.noteId < 0) return null
        val id = def.noteId
        val most = inputs[id] ?: return null
        unnote(player, id, max(most, batch) - player.inventory.getAmount(id))
        val slot = player.inventory.getSlot(Item(id))
        return if (slot < 0) null else player.inventory[slot]
    }

    /** Every input of a batched making action (platform.market.Recipes), with the most one action takes of it. */
    private var inputsCache: Map<Int, Int>? = null
    private var inputsAt = -1
    private val inputs: Map<Int, Int> get() = inputsCache?.takeIf { inputsAt == platform.market.Recipes.version } ?: run {
        val out = HashMap<Int, Int>()
        for (r in platform.market.Recipes.all) if (r.batch != platform.market.Recipes.Batch.NONE)
            for (i in r.inputs) if (!i.rune && i.id != org.rs09.consts.Items.COINS_995) out[i.id] = max(out[i.id] ?: 0, i.amount)
        inputsAt = platform.market.Recipes.version
        out.also { inputsCache = it }
    }

    /** What a batched making action makes (platform.market.Recipes), each dose of a potion with it. */
    val made: Set<Int> by lazy {
        val out = HashSet<Int>()
        for (r in platform.market.Recipes.all) if (r.batch != platform.market.Recipes.Batch.NONE) for (o in r.outputs) {
            out.add(o.id)
            content.data.consumables.Consumables.getConsumableById(o.id)?.consumable?.ids?.forEach { out.add(it) }
        }
        out
    }

    /** A person still on Tutorial Island makes one at a time: the island teaches each step with what it hands out. */
    private fun onTutorial(player: Player) = !player.isArtificial && !getAttribute(player, "tutorial:complete", false)
}
