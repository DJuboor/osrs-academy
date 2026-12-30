package content.skill.slayer

import content.skill.farming.Plantable
import content.skill.farming.SeedlingListener
import content.skill.farming.PatchType
import content.skill.herblore.FinishedPotion
import content.skill.herblore.Herbs
import core.api.LoginListener
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.api.PersistPlayer
import core.api.setVarp
import core.game.node.entity.combat.spell.CombinationRune
import core.game.node.entity.combat.spell.Runes
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import kotlin.math.max
import kotlin.math.min

/** Item ids of the academy's Slayer rewards: new objs added by server/tools/cache (Edits.kt NEW_OBJS). */
object RewardItems {
    const val RUNE_POUCH = 14659
    const val ENHANCED_RUNE_POUCH = 14660
    const val SEED_BOX = 14661
    const val HERB_SACK = 14662
    val POUCHES = intArrayOf(RUNE_POUCH, ENHANCED_RUNE_POUCH)
}

/**
 * Items by type, up to [perType] of each (or [perId] of that id) in at most [types] types, of the ids [accepts] allows:
 * the store behind the rune pouch, seed box and herb sack. Types are kept in the order they went in.
 */
class TypedStore(private val accepts: (Int) -> Boolean, private val types: () -> Int, private val perType: () -> Int,
    private val perId: ((Int) -> Int)? = null) {
    val contents = LinkedHashMap<Int, Int>()

    fun amount(id: Int) = contents[id] ?: 0

    /** How many more of [id] fit. */
    fun room(id: Int): Int = when {
        !accepts(id) -> 0
        id in contents || contents.size < types() -> max(0, (perId?.invoke(id) ?: perType()) - amount(id))
        else -> 0
    }

    /** Puts up to [n] of [id] in; returns how many went in. */
    fun add(id: Int, n: Int): Int {
        val added = min(n, room(id))
        if (added > 0) contents[id] = amount(id) + added
        return added
    }

    /** Takes up to [n] of [id] out; returns how many came out. */
    fun take(id: Int, n: Int): Int {
        val taken = min(n, amount(id))
        if (taken <= 0) return 0
        if (taken == amount(id)) contents.remove(id) else contents[id] = amount(id) - taken
        return taken
    }

    fun toJson(): JSONObject = JSONObject().also { json -> contents.forEach { (id, n) -> json[id.toString()] = n.toString() } }

    fun load(json: JSONObject?) {
        contents.clear()
        json?.forEach { (id, n) -> contents[id.toString().toInt()] = n.toString().toInt() }
    }
}

/**
 * A player's Slayer rewards: the tiers of each [Gear] (the containers and the toolbelt), the one-off unlocks
 * ([Capability] names), and what the containers hold and the toolbelt's tools. The rune pouch holds
 * OSRS's three rune types (four from its second tier, five at its third) up to 16,000 of each; the seed box each seed up to its class's
 * capacity at its tier ([seedCapacity]); the herb sack [HERB_MAX] of each grimy herb, more and secondaries at higher
 * tiers. The contents belong to the player, as OSRS keeps them in varbits: the item is the way to reach them.
 */
class SlayerRewards {
    /** Each [Gear]'s tier, 0 before it is bought. */
    val tiers = IntArray(Gear.values().size)
    /** Whether a save from before the tiers has been turned into them (GearTiers.migrate). */
    var migrated = false
    /** The one-off unlocks bought ([Capability] names). */
    val unlocks = LinkedHashSet<String>()
    /** The toolbelt's tools: item ids (content.item.Toolbelt). */
    val tools = LinkedHashSet<Int>()
    /** The stocked Slayer belt's consumables: bags of salt, ice coolers and fungicide (content.item.Toolbelt.STOCK). */
    val belt = TypedStore({ it in content.item.Toolbelt.STOCK }, { Int.MAX_VALUE }, { if (tiers[Gear.SLAYER_BELT.ordinal] >= 2) content.item.Toolbelt.STOCK_MAX else 0 })
    /** The Master gardener's toolbelt's supercompost where the player supplies it (RewardHomes), in patches: two a bucket (content.item.Toolbelt). */
    var compost = 0
    /** What may still be handed back ([HandBack] names), and whether it has been written down. */
    val handBack = LinkedHashSet<String>()
    var handBackNoted = false
    /** Whether Task storage, since removed, has been refunded (TaskStorageRefund). */
    var storageRefunded = false
    /** A save from before Task storage was removed: its stored task and amount, read once by TaskStorageRefund, not saved. */
    var legacyStoredTask: String? = null
    var legacyStoredAmount = 0
    // a save from before the tiers: read once, by GearTiers.migrate
    var legacyEnhanced = false
    var legacySeedTier = 0

    var enhancedPouch: Boolean
        get() = tiers[Gear.RUNE_POUCH.ordinal] >= 2
        set(v) { tiers[Gear.RUNE_POUCH.ordinal] = if (v) maxOf(2, tiers[Gear.RUNE_POUCH.ordinal]) else minOf(1, tiers[Gear.RUNE_POUCH.ordinal]) }
    /** The seed box's tier: 0 before it is bought, then 1-4. */
    var seedBoxTier: Int
        get() = tiers[Gear.SEED_BOX.ordinal]
        set(v) { tiers[Gear.SEED_BOX.ordinal] = v }
    val herbTier get() = tiers[Gear.HERB_SACK.ordinal]

    val pouch = TypedStore({ it in RUNES }, { pouchSlots }, { POUCH_MAX })
    /** The rune pouch's types: three, four from its second tier, five at its top (the rune collector). */
    val pouchSlots get() = when { tiers[Gear.RUNE_POUCH.ordinal] >= 3 -> 5; enhancedPouch -> 4; else -> 3 }
    val seeds = TypedStore({ it in SEEDS || (seedBoxTier >= 4 && it in SAPLINGS) }, { Int.MAX_VALUE }, { 0 }, { seedCapacity(it, seedBoxTier) })
    val herbs = TypedStore({ it in HERBS || (herbTier >= 3 && it in SECONDARIES) }, { Int.MAX_VALUE }, { if (herbTier >= 2) HERB_LARGE else HERB_MAX })

    companion object {
        const val POUCH_MAX = 16_000
        const val HERB_MAX = 30
        const val HERB_LARGE = 100

        /** The grimy herbs OSRS's herb sack takes: Herblore's fourteen, not spirit weed or the quest herbs. */
        val HERBS: Set<Int> = setOf(Herbs.GUAM, Herbs.MARRENTILL, Herbs.TARROMIN, Herbs.HARRALANDER, Herbs.RANARR, Herbs.TOADFLAX,
            Herbs.IRIT, Herbs.AVANTOE, Herbs.KWUARM, Herbs.SNAPDRAGON, Herbs.CADANTINE, Herbs.LANTADYME, Herbs.DWARF_WEED,
            Herbs.TORSTOL).map { it.herb.id }.toSet()
        /** The secondary ingredients of Herblore's potions, the herbalist's sack's (its third tier). */
        val SECONDARIES: Set<Int> = FinishedPotion.values().map { it.ingredient.id }.toSet() - HERBS

        val RUNES: Set<Int> = Runes.values().filter { it.name.endsWith("_RUNE") }.map { it.id }.toSet() +
            CombinationRune.values().map { it.id }

        /** Every seed this world's Farming plants (saplings and the scarecrow aside), and the tree seeds for plant pots. */
        val SEEDS: Set<Int> = Plantable.values()
            .filter { "sapling" !in it.name.lowercase() && it != Plantable.SCARECROW }
            .map { it.itemID }.toSet() + SeedlingListener().TREE_SEEDS.toSet()
        /** The saplings the Master's seed box grows its tree seeds into. */
        val SAPLINGS: Set<Int> = SeedlingListener().TREE_SEEDS.map { MastersSeedBox.sapling(it) }.toSet()

        /** The seed classes: cheap (allotment, hops, flower, bush), herb-like, and trees (tree seeds and saplings). */
        enum class SeedClass { CHEAP, HERB, TREE }
        private val CHEAP_PATCHES = setOf(PatchType.ALLOTMENT, PatchType.HOPS_PATCH, PatchType.FLOWER_PATCH, PatchType.BUSH_PATCH, PatchType.EVIL_TURNIP_PATCH)
        private val TREE_PATCHES = setOf(PatchType.TREE_PATCH, PatchType.FRUIT_TREE_PATCH, PatchType.SPIRIT_TREE_PATCH, PatchType.CALQUAT_TREE_PATCH)

        fun seedClass(id: Int): SeedClass {
            if (id in SeedlingListener().TREE_SEEDS || id in SAPLINGS) return SeedClass.TREE
            val patch = Plantable.forItemID(id)?.applicablePatch ?: return SeedClass.TREE
            return when (patch) {
                in CHEAP_PATCHES -> SeedClass.CHEAP
                in TREE_PATCHES -> SeedClass.TREE
                else -> SeedClass.HERB
            }
        }

        /** Of each cheap / herb / tree seed, the seed box holds at tiers 1-3 (the fourth keeps the third's). */
        val SEED_CAPACITY = mapOf(SeedClass.CHEAP to intArrayOf(0, 100, 1_000, 5_000), SeedClass.HERB to intArrayOf(0, 5, 25, 100),
            SeedClass.TREE to intArrayOf(0, 1, 5, 20))

        fun seedCapacity(id: Int, tier: Int): Int = SEED_CAPACITY.getValue(seedClass(id))[minOf(tier, 3)]

        private const val KEY = "academy:slayer-rewards"

        @JvmStatic fun of(player: Player): SlayerRewards = player.getAttribute(KEY, null as SlayerRewards?)
            ?: SlayerRewards().also { player.setAttribute(KEY, it) }
    }
}

/** Saves the rewards under "academySlayerRewards" in the player's save. */
class SlayerRewardsSave : PersistPlayer {
    override fun savePlayer(player: Player, save: JSONObject) {
        val r = SlayerRewards.of(player)
        if (r.tiers.all { it == 0 } && r.unlocks.isEmpty() && r.tools.isEmpty() && !r.storageRefunded && r.pouch.contents.isEmpty() && r.belt.contents.isEmpty() &&
            r.seeds.contents.isEmpty() && r.herbs.contents.isEmpty()) return
        save["academySlayerRewards"] = JSONObject().also {
            it["tiers"] = JSONArray().also { a -> r.tiers.forEach { t -> a.add(t.toString()) } }
            it["unlocks"] = JSONArray().also { a -> a.addAll(r.unlocks) }
            it["tools"] = JSONArray().also { a -> r.tools.forEach { t -> a.add(t.toString()) } }
            if (r.storageRefunded) it["storageRefunded"] = true
            if (r.compost > 0) it["compost"] = r.compost.toString()
            if (r.handBack.isNotEmpty()) it["handBack"] = JSONArray().also { a -> a.addAll(r.handBack) }
            if (r.handBackNoted) it["handBackNoted"] = true
            it["pouch"] = r.pouch.toJson()
            it["seeds"] = r.seeds.toJson()
            it["herbs"] = r.herbs.toJson()
            it["belt"] = r.belt.toJson()
        }
    }

    override fun parsePlayer(player: Player, data: JSONObject) {
        val json = data["academySlayerRewards"] as? JSONObject ?: return
        val r = SlayerRewards.of(player)
        val tiers = json["tiers"] as? JSONArray
        if (tiers == null) { // a save from before the tiers: GearTiers.migrate reads these at login
            r.legacyEnhanced = json["enhancedPouch"] == true
            r.legacySeedTier = json["seedBoxTier"]?.toString()?.toInt() ?: 0
        } else {
            r.migrated = true
            tiers.forEachIndexed { i, t -> if (i < r.tiers.size) r.tiers[i] = t.toString().toInt() }
        }
        (json["unlocks"] as? JSONArray)?.forEach { r.unlocks.add(it.toString()) }
        (json["tools"] as? JSONArray)?.forEach { r.tools.add(it.toString().toInt()) }
        r.storageRefunded = json["storageRefunded"] == true
        r.compost = json["compost"]?.toString()?.toInt() ?: 0
        (json["handBack"] as? JSONArray)?.forEach { r.handBack.add(it.toString()) }
        r.handBackNoted = json["handBackNoted"] == true
        r.legacyStoredTask = json["storedTask"]?.toString()
        r.legacyStoredAmount = json["storedAmount"]?.toString()?.toInt() ?: 0
        r.pouch.load(json["pouch"] as? JSONObject)
        r.seeds.load(json["seeds"] as? JSONObject)
        r.herbs.load(json["herbs"] as? JSONObject)
        r.belt.load(json["belt"] as? JSONObject)
    }
}

/** Spells draw on a carried rune pouch: SpellUtils.hasRunes counts it and the spells' rune removal empties it. */
object RunePouchSpells {
    /** Runes of [id] in the pouch, when one is in the inventory. */
    @JvmStatic fun carried(player: Player, id: Int): Int =
        if (player.inventory.containsAtLeastOneItem(RewardItems.POUCHES)) SlayerRewards.of(player).pouch.amount(id) else 0

    /** [id] in the inventory and a carried pouch together. */
    @JvmStatic fun available(player: Player, id: Int): Int = player.inventory.getAmount(id) + carried(player, id) +
        content.minigame.dungeoneering.RewardRunes.stored(player, id) + // academy: and the wielded nature or law staff's
        (content.minigame.dungeoneering.Binds.boundRune(id)?.let { player.inventory.getAmount(it) } ?: 0) // academy: and Daemonheim's bound copies

    /**
     * Removes [items] (a spell's cost), each from the inventory first and the rest from a carried pouch. Removes
     * nothing and returns false when any is short.
     */
    @JvmStatic fun remove(player: Player, items: List<Item>): Boolean {
        val cost = LinkedHashMap<Int, Int>()
        for (item in items) cost[item.id] = (cost[item.id] ?: 0) + item.amount
        if (cost.any { (id, n) -> available(player, id) < n }) return false
        val pouch = SlayerRewards.of(player).pouch
        var fromPouch = false
        for ((id, all) in cost) {
            val n = all - content.minigame.dungeoneering.RewardRunes.take(player, id, all) // academy: the wielded nature or law staff's first
            val fromInventory = min(n, player.inventory.getAmount(id))
            if (fromInventory > 0) player.inventory.remove(Item(id, fromInventory))
            // academy: then Daemonheim's bound copy (a "rune (b)"), before the pouch
            val bound = content.minigame.dungeoneering.Binds.boundRune(id)
            val fromBound = if (bound == null) 0 else min(n - fromInventory, player.inventory.getAmount(bound))
            if (fromBound > 0) player.inventory.remove(Item(bound!!, fromBound))
            if (n > fromInventory + fromBound) fromPouch = pouch.take(id, n - fromInventory - fromBound) > 0 || fromPouch
        }
        if (fromPouch) RunePouchVarps.send(player)
        return true
    }
}

/**
 * The pouch's contents for the client, as OSRS sends its rune pouch varbits: varp [FIRST] + i holds the i-th type as
 * rune id | amount << 16 (0 when empty), sent at login and on every change, so the spellbook counts the pouch's runes
 * while one is carried.
 */
object RunePouchVarps {
    const val FIRST = 3440
    const val SLOTS = 5

    fun value(id: Int, amount: Int) = if (amount <= 0) 0 else id or (amount shl 16)

    @JvmStatic fun send(player: Player) {
        val entries = SlayerRewards.of(player).pouch.contents.entries.toList()
        for (i in 0 until SLOTS) setVarp(player, FIRST + i, entries.getOrNull(i)?.let { value(it.key, it.value) } ?: 0)
    }
}

/** Sent a tick after login: login hooks run before the save's content hooks load the pouch (LoginParser). */
class RunePouchLogin : LoginListener {
    override fun login(player: Player) {
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                RunePouchVarps.send(player)
                return true
            }
        })
    }
}
