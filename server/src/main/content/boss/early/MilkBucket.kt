package content.boss.early

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items
import kotlin.math.min

/**
 * Brutus's bottomless milk bucket: up to [MAX] uses of one kind of milk, poured in from buckets or milked straight from a
 * dairy cow. Quests, cats and the dairy churn take a use of it where they'd take a bucket ([take]). What it holds is its
 * charge: the uses times four and the kind's place in [KINDS].
 */
object MilkBucket {
    const val EMPTY = 16742
    const val FILLED = 16743
    const val MAX = 10_000
    private const val POUR = 2401
    private const val DISCARD = 10184 // OSRS's 4951

    /** What it can hold, and what it calls each. */
    private val KINDS = listOf(Items.BUCKET_OF_MILK_1927 to "regular milk", Items.CHOCOLATEY_MILK_1977 to "chocolatey milk",
        Items.MILKY_MIXTURE_7471 to "creamy milk", Items.HANGOVER_CURE_1504 to "hangover cure")
    val MILKS = KINDS.map { it.first }.toIntArray()

    private fun box(p: Player, item: Int, text: String) = sendItemDialogue(p, item, text)
    fun uses(bucket: Item): Int = if (bucket.id == FILLED) bucket.charge / 4 else 0
    fun kind(bucket: Item): Int? = if (uses(bucket) > 0) MILKS[bucket.charge % 4] else null
    private fun called(milk: Int) = KINDS.first { it.first == milk }.second
    private fun carried(p: Player, bucket: Item) = p.inventory[bucket.slot] === bucket

    fun holding(uses: Int, milk: Int): Item = if (uses <= 0) Item(EMPTY) else Item(FILLED, 1, min(uses, MAX) * 4 + MILKS.indexOf(milk))

    /** Puts [uses] of [milk] in the bucket, which is another item then. */
    private fun set(p: Player, bucket: Item, uses: Int, milk: Int): Item = holding(uses, milk).also { replaceSlot(p, bucket.slot, it) }

    /** The uses of [milk] in every bottomless bucket carried. */
    @JvmStatic fun count(p: Player, milk: Int): Int = p.inventory.toArray().sumOf { if (it != null && kind(it) == milk) uses(it) else 0 }

    /** Whether [p] carries [milk], in a bucket of its own or a bottomless one. */
    @JvmStatic fun has(p: Player, milk: Int): Boolean = inInventory(p, milk) || count(p, milk) > 0

    /** A use of [milk] from the bottomless bucket; false when none holds it. */
    @JvmStatic fun take(p: Player, milk: Int): Boolean {
        val bucket = p.inventory.toArray().firstOrNull { it != null && kind(it) == milk } ?: return false
        set(p, bucket, uses(bucket) - 1, milk)
        return true
    }

    /** [used], a bucket of [milk] or a bottomless one, gives a bucket's worth, and leaves [left] of a real one. */
    @JvmStatic @JvmOverloads fun pour(p: Player, used: Item, milk: Int, left: Int = Items.BUCKET_1925): Boolean {
        if (used.id == FILLED) {
            if (kind(used) != milk || !carried(p, used)) return false
            set(p, used, uses(used) - 1, milk)
            return true
        }
        if (used.id != milk || !removeItem(p, Item(milk))) return false
        if (left > 0) addItem(p, left)
        return true
    }

    /** What [used] is to whoever takes milk: the kind a bottomless bucket holds, else itself. */
    @JvmStatic fun contents(used: Item): Int = kind(used) ?: used.id

    /** The bucket a dairy cow fills next: one with regular milk in it, or an empty one. */
    private fun milkable(p: Player): List<Item> = p.inventory.toArray().filterNotNull().filter { it.id == EMPTY || kind(it) == Items.BUCKET_OF_MILK_1927 }
    @JvmStatic fun canMilk(p: Player): Boolean = milkable(p).any { uses(it) < MAX }
    @JvmStatic fun isFull(p: Player): Boolean = milkable(p).let { it.isNotEmpty() && it.all { b -> uses(b) >= MAX } }

    /** A use more from the cow; false once there's no room for it. */
    @JvmStatic fun milk(p: Player): Boolean {
        val bucket = milkable(p).firstOrNull { uses(it) < MAX } ?: return false
        set(p, bucket, uses(bucket) + 1, Items.BUCKET_OF_MILK_1927)
        return true
    }

    /** The ticks between two uses milked: quicker with the cowbell amulet on. */
    @JvmStatic fun milkingTicks(p: Player): Int = if (inEquipment(p, Cowbell.EMPTY) || inEquipment(p, Cowbell.CHARGED)) 6 else 7

    fun check(p: Player, bucket: Item) {
        val milk = kind(bucket)
        if (milk == null) box(p, EMPTY, "Your milk bucket is currently empty.")
        else box(p, FILLED, "Your bottomless milk bucket is currently holding ${uses(bucket).let { if (it == 1) "one use" else "${"%,d".format(it)} uses" }} of ${called(milk)}.")
    }

    fun fill(p: Player, bucket: Item) {
        val carried = MILKS.filter { inInventory(p, it) }
        val own = kind(bucket)
        when {
            carried.isEmpty() -> sendMessage(p, "You don't have any milk to fill your bottomless milk bucket with.")
            own == null -> fill(p, bucket, carried[0])
            own in carried -> fill(p, bucket, own)
            else -> sendMessage(p, "You don't have any more of this type of milk to fill it with.")
        }
    }

    /** Pours [item] in, a kind of milk or its note: how much when there are several, a warning first when it is empty. */
    fun fill(p: Player, bucket: Item, item: Int) {
        val milk = plain(item)
        val own = kind(bucket)
        if (own != null && own != milk) {
            sendMessage(p, "Your bottomless milk bucket already contains a different type of milk. You cannot fill it with ${Item(milk).name.lowercase()}.")
            return
        }
        if (uses(bucket) >= MAX) { sendMessage(p, "Your bottomless milk bucket is... full."); return }
        val most = min(amountInInventory(p, item), MAX - uses(bucket))
        if (most <= 1) { warn(p, bucket, item, 1); return }
        sendInputDialogue(p, true, "How much milk would you like to fill the bucket with? (1 - $most)") { value ->
            val n = min(most, (value as? Int) ?: 0)
            if (n > 0 && carried(p, bucket)) warn(p, bucket, item, n)
        }
    }

    private fun warn(p: Player, bucket: Item, item: Int, n: Int) {
        if (kind(bucket) != null) { pourIn(p, bucket, item, n); return }
        box(p, EMPTY, "If this bucket is emptied later, <col=7f0000>ALL</col> remaining milk inside it will be <col=7f0000>LOST</col>.")
        addDialogueAction(p) { _, _ -> choose(p, "Do you wish to proceed?", "Yes.", "No.") { pourIn(p, bucket, item, n) } }
    }

    private fun choose(p: Player, title: String, yes: String, no: String, then: () -> Unit) {
        sendDialogueOptions(p, title, yes, no)
        addDialogueAction(p) { _, button -> if (button == 2) then() }
    }

    private fun plain(id: Int): Int = Item(id).let { if (it.definition.isUnnoted) id else it.noteChange }

    private fun pourIn(p: Player, bucket: Item, item: Int, wanted: Int) {
        if (!carried(p, bucket)) return
        val milk = plain(item)
        if (kind(bucket) != null && kind(bucket) != milk) return
        val n = minOf(wanted, amountInInventory(p, item), MAX - uses(bucket))
        if (n < 1) return
        if (item == milk) {
            var left = n
            for (slot in 0 until p.inventory.capacity()) if (left > 0 && p.inventory[slot]?.id == milk) { replaceSlot(p, slot, Item(Items.BUCKET_1925)); left-- }
        } else {
            val empties = Item(Item(Items.BUCKET_1925).noteChange, n)
            if (n < amountInInventory(p, item) && !p.inventory.hasSpaceFor(empties)) { sendMessage(p, "You don't have enough inventory space."); return }
            if (!removeItem(p, Item(item, n))) return
            addItem(p, empties.id, n)
            sendMessage(p, "As you deposit noted buckets of milk into your bottomless milk bucket, you mysteriously receive noted empty buckets back.")
        }
        val now = set(p, bucket, uses(bucket) + n, milk)
        playAudio(p, POUR)
        box(p, FILLED, "You fill your bottomless milk bucket with ${if (n == 1) "a single bucket" else "${"%,d".format(n)} buckets"} of ${called(milk)}. Your bottomless milk bucket now contains a total of ${"%,d".format(uses(now))} uses.")
    }

    fun empty(p: Player, bucket: Item) {
        box(p, FILLED, "If you empty the bucket, you will <col=7f0000>DISCARD</col> all of the milk inside it. <col=7f0000>You will NOT reobtain this milk.</col>")
        addDialogueAction(p) { _, _ ->
            choose(p, "Proceed to discard the contents?", "Yes - I acknowledge I'll lose all milk within the bucket.", "No - don't proceed.") {
                if (carried(p, bucket)) {
                    replaceSlot(p, bucket.slot, Item(EMPTY))
                    playAudio(p, DISCARD)
                    box(p, EMPTY, "You discard the contents of your bottomless milk bucket.")
                }
            }
        }
    }

    /** A bucket of chocolatey milk from unnoted dust and a use of regular milk; the bottomless bucket finds the bucket for it. */
    fun chocolate(p: Player, bucket: Item): Boolean {
        if (kind(bucket) != Items.BUCKET_OF_MILK_1927) return false
        if (!hasLevelDyn(p, Skills.COOKING, 4)) { sendDialogue(p, "You need a Cooking level of at least 4 to make chocolate milk."); return true }
        if (!removeItem(p, Items.CHOCOLATE_DUST_1975)) return true
        set(p, bucket, uses(bucket) - 1, Items.BUCKET_OF_MILK_1927)
        addItem(p, Items.CHOCOLATEY_MILK_1977)
        box(p, Items.CHOCOLATEY_MILK_1977, "You mix the chocolate into the bucket.")
        return true
    }
}

class MilkBucketListener : InteractionListener {
    override fun defineListeners() {
        val buckets = intArrayOf(MilkBucket.EMPTY, MilkBucket.FILLED)
        on(buckets, IntType.ITEM, "fill") { p, node -> MilkBucket.fill(p, node.asItem()); true }
        on(buckets, IntType.ITEM, "check") { p, node -> MilkBucket.check(p, node.asItem()); true }
        on(MilkBucket.FILLED, IntType.ITEM, "empty") { p, node -> MilkBucket.empty(p, node.asItem()); true }
        val milks = MilkBucket.MILKS + MilkBucket.MILKS.map { Item(it).noteChange }.filter { it > 0 && it !in MilkBucket.MILKS }
        onUseWith(IntType.ITEM, milks, *buckets) { p, used, with -> MilkBucket.fill(p, with.asItem(), used.id); true }
        onUseWith(IntType.ITEM, Items.CHOCOLATE_DUST_1975, MilkBucket.FILLED) { p, _, with -> MilkBucket.chocolate(p, with.asItem()) }
    }
}
