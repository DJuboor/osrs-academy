package content.skill.slayer

import content.data.Quests
import content.skill.slayer.SlayerManager
import core.api.LoginListener
import core.api.isQuestComplete
import core.api.sendMessage
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import content.system.CollectorItems
import content.system.Collectors

/** One step of a [Gear]'s unlock path: its name, what it adds (the hover's; [cell] shorter for the panel), and its price in points (Slayer or skilling). */
class Tier(val name: String, val text: String, val cost: Int, val cell: String = text)

/**
 * The Slayer rewards that are bought in tiers (the owner's design): each container is one unlock whose upgrades
 * collapse into it, and the toolbelt and Slayer belt. A container's first tier gives the item; later tiers change what the player's
 * one item does. The tiers belong to the player (SlayerRewards.tiers), so a lost item can be reclaimed, empty, and
 * keeps its tier. [item] is null for the belts, which are no items. Every tier can be bought with Slayer points or
 * with skilling points (the Skilling master's, content.skill), at the same price; the tier is one, whichever paid for it.
 * Where each reward has one home (world.one_home_rewards, RewardHomes) only one of the two sells it.
 * (Coins at the Tool Leprechaun bought them until the Skilling master came; the tiers bought so stay.)
 */
enum class Gear(val label: String, val item: Int?, private val base: List<Tier>) {
    RUNE_POUCH("Rune pouch", RewardItems.RUNE_POUCH, listOf(
        Tier("Rune pouch", "Holds 16,000 each of three types of rune, which your spells use from it.", 600, "Holds 16,000 each of three types of rune."),
        Tier("Divine rune pouch", "Holds four types of rune.", 300, "Holds four types of rune."),
        Tier("Rune collector", "Holds five types of rune, and runes of a type already in the pouch go straight into it, from your kills' drops without being picked up and from the floor when you pick them up.", 300, "Holds five types; runes of a type in it go straight in."))),
    HERB_SACK("Herb sack", RewardItems.HERB_SACK, listOf(
        Tier("Herb sack", "Holds 30 of each grimy herb; grimy herbs you pick up go into it.", 600, "Holds 30 of each grimy herb; herbs you pick up go in."),
        Tier("Large herb sack", "Holds 100 of each grimy herb.", 300, "Holds 100 of each grimy herb."),
        Tier("Herbalist's sack", "Also holds 100 of each secondary ingredient (eye of newt, snape grass, limpwurt root...), and picks them up as herbs.", 400, "Also holds 100 of each secondary ingredient."),
        Tier("Gatherer's sack", "Herbs and secondaries your kills drop go straight into it, without being picked up.", 300, "Herbs and secondaries your kills drop go straight in."))),
    SEED_BOX("Seed box", RewardItems.SEED_BOX, listOf(
        Tier("Seed box", "Holds 100 of each allotment, hops, flower and bush seed, 5 of each herb seed and 1 of each tree seed; seeds you pick up go into it, and a seed dibber on a patch plants from it.", 600, "Holds 100 of each cheap seed, 5 herb, 1 tree; pickups go in."),
        Tier("Large seed box", "Holds 1,000 / 25 / 5.", 300, "Holds 1,000 / 25 / 5."),
        Tier("Grand seed box", "Holds 5,000 / 100 / 20.", 400, "Holds 5,000 / 100 / 20."),
        Tier("Master's seed box", "Seeds from kills and pickpocketing go straight into it, without being picked up, and tree and fruit tree seeds in it become saplings, with no plant pot or watering.", 300, "Kill and pickpocket seeds go straight in; tree seeds grow."))),
    MINING_BAG("Mining bag", CollectorItems.MINING_BAG, listOf(
        Tier("Coal bag", "Holds 27 coal; coal you mine goes into it.", 600, "Holds 27 coal; coal you mine goes in."),
        Tier("Gem bag", "Also holds 60 of each uncut gem; gems you mine go into it.", 300, "Also holds 60 of each uncut gem."),
        Tier("Prospector's bag", "Coal and gems your kills drop go straight into it, without being picked up.", 300, "Coal and gems your kills drop go straight in."))),
    BONECRUSHER("Bonecrusher", CollectorItems.BONECRUSHER, listOf(
        Tier("Bonecrusher", "Crushes the bones your kills drop, for their Prayer XP.", 600, "Crushes the bones your kills drop, for their Prayer XP."),
        Tier("Ash sanctifier", "Also scatters the ashes demons drop, for their Prayer XP.", 300, "Also scatters the ashes demons drop."),
        Tier("Bonecrusher necklace", "Each bone it crushes restores Prayer points as well.", 400, "Each bone it crushes restores Prayer points too."))),
    CHARM_COLLECTOR("Charm collector", CollectorItems.CHARM_COLLECTOR, listOf(
        Tier("Charm collector", "Holds 250 of each summoning charm; charms you pick up go into it. Needs Wolf Whistle.", 400, "Holds 250 of each charm; charms you pick up go in."),
        Tier("Charm magnet", "Charms your kills drop go straight into it, without being picked up.", 200, "Charms your kills drop go straight in."),
        Tier("Large charm collector", "Holds 5,000 of each charm.", 300, "Holds 5,000 of each charm."),
        Tier("Charm converter", "Can turn charms into Summoning XP as they drop (set from Check).", 400, "Can turn charms into Summoning XP as they drop."))),
    LOOTING_BAG("Looting bag", CollectorItems.LOOTING_BAG, listOf(
        Tier("Looting bag", "Holds 28 items picked up in the Wilderness.", 200, "Holds 28 items picked up in the Wilderness."),
        Tier("Large looting bag", "Holds 56 items.", 200, "Holds 56 items."),
        Tier("Scavenger's bag", "Wilderness drops worth 1,000 coins or more go straight into it, without being picked up; bones, vials, jugs and other junk stay on the floor.", 300, "Wilderness drops worth 1,000 coins go straight in."))),
    TOOLBELT("Toolbelt", null, listOf(
        Tier("Toolbelt", "Holds your pickaxe, axe, crafting tools and moulds, fishing tools, noose wand, butterfly net and teasing stick on your account.", 400, "Holds your gathering, crafting and fishing tools on your account."),
        Tier("Gardener's toolbelt", "Also holds the farming tools: farm without carrying them.", 300, "Also holds the farming tools: farm without carrying them."),
        Tier("Master gardener's toolbelt", "Endless water and supercompost, with nothing carried.", 500, "Endless water and supercompost, nothing carried."))),
    SLAYER_BELT("Slayer belt", null, listOf(
        Tier("Slayer belt", "Holds a rock hammer and a fungicide spray on your account, for Slayer's finishing blows, and your bonecrusher, which crushes from the belt.", 300, "Holds a rock hammer, fungicide spray and your bonecrusher."),
        Tier("Stocked Slayer belt", "Also holds stacks of salt, ice coolers and fungicide for the finishing blows.", 300, "Also holds stacks of salt, ice coolers and fungicide.")));

    /** Its tiers as this world sells them (RewardHomes: one home for each reward, and looting by hand). */
    val tiers: List<Tier> get() = RewardHomes.tiers(this, base)

    val max get() = base.size

    /** The item a player at [tier] has: the rune pouch is the divine (enhanced) one from tier 2. */
    fun itemAt(tier: Int): Int? = if (this == RUNE_POUCH && tier >= 2) RewardItems.ENHANCED_RUNE_POUCH else item

    /** Every id the gear's item has been. */
    val ids: IntArray get() = when (this) {
        RUNE_POUCH -> RewardItems.POUCHES
        LOOTING_BAG -> content.system.LootingBag.IDS // closed and open
        else -> listOfNotNull(item).toIntArray()
    }
}

object GearTiers {
    /** Each gear's tier in 3 bits, in [Gear] order, for the client's tier icons (the client's AcademyObjIcons) and toolbelt button. */
    const val VARP = 3427
    const val BITS = 3

    @JvmStatic fun tier(player: Player, gear: Gear): Int = SlayerRewards.of(player).tiers[gear.ordinal]

    fun varp(tiers: IntArray): Int = tiers.withIndex().sumOf { (i, t) -> t shl (i * BITS) }

    @JvmStatic fun send(player: Player) = setVarp(player, VARP, varp(SlayerRewards.of(player).tiers))

    /**
     * Where the player keeps things, either bank account, and the floor while one they dropped lies there: the item
     * counts as had in any of them, so Reclaim never makes a second.
     */
    fun owns(player: Player, gear: Gear): Boolean = gear.ids.any { id ->
        player.inventory.getAmount(id) > 0 || player.bankPrimary.getAmount(id) > 0 || player.bankSecondary.getAmount(id) > 0 ||
            player.equipment.getAmount(id) > 0 || Collectors.of(player).loot.getAmount(id) > 0 ||
            id in SlayerRewards.of(player).tools // on the Slayer belt (the bonecrusher)
    } || GroundItemManager.getItems().any { it.id in gear.ids && !it.isRemoved && it.droppedBy(player) }

    /** A looting bag a Wilderness monster dropped is the bag's first tier, as one bought: when it is picked up (PickupHandler), and at login for one already held. */
    @JvmStatic fun found(player: Player) {
        if (tier(player, Gear.LOOTING_BAG) == 0 && owns(player, Gear.LOOTING_BAG)) setTier(player, Gear.LOOTING_BAG, 1)
    }

    /** A gear unlocked whose item the player no longer has: its cell offers Reclaim. */
    fun lost(player: Player, gear: Gear) = gear.item != null && tier(player, gear) > 0 && !owns(player, gear)

    /** Why [player] can't buy [gear]'s next tier, or null. */
    fun refusal(player: Player, gear: Gear): String? {
        val t = tier(player, gear)
        return when {
            t >= gear.max -> "Your ${gear.label.lowercase()} is fully upgraded."
            // the tiers that are power and nothing else (platform.scaling.Power); the containers' other tiers still sell, as storage
            !platform.scaling.Power.on && (gear == Gear.BONECRUSHER || gear == Gear.TOOLBELT && t == 2) -> "The ${gear.tiers[t].name.lowercase()} has no power in this world."
            gear == Gear.CHARM_COLLECTOR && t == 0 && !isQuestComplete(player, Quests.WOLF_WHISTLE) ->
                "You need to complete Wolf Whistle before you can use a charm collector."
            lost(player, gear) -> "Reclaim your ${gear.label.lowercase()} before upgrading it."
            t == 0 && gear.item != null && !player.inventory.hasSpaceFor(Item(gear.item)) -> "You don't have enough inventory space."
            else -> RewardHomes.refusal(player, gear, t + 1)
        }
    }

    /**
     * Buys [gear]'s next tier with [points], Slayer's or the Skilling master's: one tier either way. Returns the
     * message to show (a refusal names what's missing).
     */
    fun unlock(player: Player, gear: Gear, points: Points = Points.SLAYER): String {
        refusal(player, gear)?.let { return it }
        if (!RewardHomes.sells(points, gear)) return "The ${gear.label.lowercase()} is bought with ${RewardHomes.pointsLabel(gear)} points."
        val next = gear.tiers[tier(player, gear)]
        if (!points.spend(player, next.cost)) return ""
        RewardHomes.use(player, gear, tier(player, gear) + 1)
        setTier(player, gear, tier(player, gear) + 1)
        val t = tier(player, gear)
        if (t == 1 && gear.item != null) player.inventory.add(Item(gear.item))
        if (gear == Gear.RUNE_POUCH && t == 2) swap(player, RewardItems.RUNE_POUCH, RewardItems.ENHANCED_RUNE_POUCH)
        if (gear == Gear.SEED_BOX && t == 4) MastersSeedBox.grow(player)
        if (gear == Gear.TOOLBELT || gear == Gear.SLAYER_BELT) content.item.Toolbelt.refresh(player)
        return if (t == 1) "You unlock the ${next.name.lowercase()}." else "Your ${gear.label.lowercase()} is now a ${next.name.lowercase()}."
    }

    /** Sets [gear]'s tier and tells the client. */
    @JvmStatic fun setTier(player: Player, gear: Gear, tier: Int) {
        SlayerRewards.of(player).tiers[gear.ordinal] = tier.coerceIn(0, gear.max)
        send(player)
    }

    /** Swaps every [from] the player keeps for [to] (the rune pouch made divine wherever it is); a bank placeholder stays one, of [to]. */
    private fun swap(player: Player, from: Int, to: Int) {
        for (c in listOf(player.inventory, player.bankPrimary, player.bankSecondary)) {
            val slot = c.getSlot(Item(from))
            if (slot >= 0) c.replace(Item(to, c.get(slot).amount), slot)
        }
    }

    /**
     * Gives a lost gear's item back. What it holds is the player's and stays: a death has dropped it already ([onDeath]),
     * and an item lost any other way lost nothing. Returns the message.
     */
    fun reclaim(player: Player, gear: Gear): String {
        val id = gear.itemAt(tier(player, gear)) ?: return ""
        return when {
            !lost(player, gear) -> "You still have your ${gear.label.lowercase()}."
            !player.inventory.hasSpaceFor(Item(id)) -> "You don't have enough inventory space."
            else -> {
                player.inventory.add(Item(id))
                "You reclaim your ${gear.tiers[tier(player, gear) - 1].name.lowercase()}."
            }
        }
    }

    /** What [gear]'s item holds, taken out of it (it belongs to the player, as OSRS keeps it in varbits). */
    fun contents(player: Player, gear: Gear): List<Item> {
        val r = SlayerRewards.of(player)
        val c = Collectors.of(player)
        val stores = when (gear) {
            Gear.RUNE_POUCH -> listOf(r.pouch)
            Gear.HERB_SACK -> listOf(r.herbs)
            Gear.SEED_BOX -> listOf(r.seeds)
            Gear.MINING_BAG -> listOf(c.coal, c.gems)
            Gear.CHARM_COLLECTOR -> listOf(c.charms)
            else -> emptyList()
        }
        val items = stores.flatMap { s -> s.contents.map { (id, n) -> Item(id, n) } }
        stores.forEach { it.contents.clear() }
        if (gear == Gear.LOOTING_BAG) return items + content.system.LootingBag.takeAll(player)
        if (gear == Gear.RUNE_POUCH) RunePouchVarps.send(player)
        return items
    }

    /**
     * On a PvP death, or one that leaves no grave (Player.finalizeDeath): each carried container drops what it holds where the player
     * died, for [looter] (the looting bag keeps OSRS's own rule, LootingBag.onDeath), as notes where it has them: a full
     * herb sack or gem bag is a stack a type, not hundreds of items on one tile. The items themselves go the way the
     * rest of the inventory does; a lost one can be reclaimed. A container put down within [CARRIED_WINDOW] of the
     * death counts as carried: dropping it a tick before dying saves nothing.
     */
    @JvmStatic fun onDeath(player: Player, looter: Player) {
        for (gear in Gear.values()) {
            if (gear == Gear.LOOTING_BAG || gear.item == null) continue
            val carried = gear.ids.any { player.inventory.getAmount(it) > 0 } || droppedLately(player, gear)
            if (carried) spill(player, gear, looter)
        }
    }

    /** How long after a container is dropped a death still drops what it holds. */
    const val CARRIED_WINDOW = 60_000L
    private const val DROPPED = "academy:container-dropped:"

    /** Whether [player] put [gear]'s item down within [CARRIED_WINDOW]: a death then drops what it holds, as if carried. */
    @JvmStatic fun droppedLately(player: Player, gear: Gear): Boolean =
        platform.clock.GameClock.millis() - player.getAttribute(DROPPED + gear.ordinal, 0L) < CARRIED_WINDOW

    /**
     * DropListener: [player] dropped item [id]. A container's contents are the player's, not the item's, so in a PvP
     * zone (content.item.PvpRules) they fall out with it, on the floor as any drop is: the player's alone at first, then
     * anyone's. Elsewhere the drop is remembered, for [onDeath]. The looting bag's drop is always remembered
     * (LootingBag.onDeath): a bag put down just before a PvP death still drops its loot.
     */
    @JvmStatic fun dropped(player: Player, id: Int) {
        val gear = Gear.values().firstOrNull { it.item != null && id in it.ids } ?: return
        if (gear != Gear.LOOTING_BAG && content.item.PvpRules.inPvpZone(player)) spill(player, gear, player)
        else player.setAttribute(DROPPED + gear.ordinal, platform.clock.GameClock.millis())
    }

    /** Puts what [gear]'s item holds on the floor where [player] stands, for [looter], as notes where it has them. */
    private fun spill(player: Player, gear: Gear, looter: Player) {
        for (held in contents(player, gear)) {
            val note = held.definition.noteId
            val item = if (!held.definition.isStackable && held.amount > 1 && note > 0) Item(note, held.amount) else held
            if (item.definition.isStackable || item.amount == 1) GroundItemManager.create(item, player.location, looter)
            else repeat(item.amount) { GroundItemManager.create(Item(item.id), player.location, looter) }
        }
    }

    /**
     * A save from before the tiers: what the player owns and the upgrades they bought become tiers, keeping what each
     * did (the charm collector already collected drops, its second tier).
     */
    fun migrate(player: Player) {
        val r = SlayerRewards.of(player)
        if (r.migrated) return
        r.migrated = true
        val c = Collectors.of(player)
        fun atLeast(gear: Gear, t: Int) { if (r.tiers[gear.ordinal] < t) r.tiers[gear.ordinal] = t }
        for (gear in Gear.values()) if (gear.item != null && owns(player, gear)) atLeast(gear, 1)
        if (owns(player, Gear.CHARM_COLLECTOR)) atLeast(Gear.CHARM_COLLECTOR, 2)
        if (player.inventory.getAmount(RewardItems.ENHANCED_RUNE_POUCH) > 0 || player.bank.getAmount(RewardItems.ENHANCED_RUNE_POUCH) > 0) atLeast(Gear.RUNE_POUCH, 2)
        if (r.legacyEnhanced) atLeast(Gear.RUNE_POUCH, 2)
        if (r.legacySeedTier > 0) atLeast(Gear.SEED_BOX, r.legacySeedTier)
        if (c.legacyGemBag) atLeast(Gear.MINING_BAG, 2)
        if (c.legacyAshes) atLeast(Gear.BONECRUSHER, 2)
        if (c.legacyCharmXp) atLeast(Gear.CHARM_COLLECTOR, 4)
    }
}

/** The tiers from a save older than them, the tier varp and the eternal gem's, a tick after login (the saves load after login hooks). */
class GearLogin : LoginListener {
    override fun login(player: Player) {
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                GearTiers.migrate(player)
                GearTiers.found(player)
                if (HandBack.note(player)) {
                    sendMessage(player, "Your rewards no longer loot for you: see each one in the Rewards window.")
                    sendMessage(player, "The Skilling master takes back those that changed, once, for all their points.")
                }
                content.item.Toolbelt.tidy(player)
                GearTiers.send(player)
                content.item.Toolbelt.refresh(player)
                SuperiorItems.sendHeld(player)
                return true
            }
        })
    }
}

/**
 * The containers' top tiers that collect drops: a kill's drop of what a carried container holds goes straight into
 * it (NPCDropTables.createDrop, after the bonecrusher and charm collector). True when [item] was taken. Nothing where
 * the world's power is switched off (platform.scaling.Power): the containers themselves stay, as storage. Nor where looting
 * is by hand (world.no_auto_loot), but for a pickpocket's seeds.
 */
object GearPickup {
    /** The Master's seed box: a seed from a kill or a pickpocket (ThievingListeners) goes in when the box is carried and has room. */
    @JvmStatic fun seed(player: Player, item: Item): Boolean = platform.scaling.Power.on && GearTiers.tier(player, Gear.SEED_BOX) >= 4 &&
        player.inventory.getAmount(RewardItems.SEED_BOX) > 0 && MastersSeedBox.store(player, item.id, item.amount)

    @JvmStatic fun collect(player: Player, item: Item): Boolean {
        if (!platform.scaling.Power.on || RewardHomes.noAutoLoot) return false
        fun carries(gear: Gear) = gear.ids.any { player.inventory.getAmount(it) > 0 }
        val r = SlayerRewards.of(player)
        if (GearTiers.tier(player, Gear.RUNE_POUCH) >= 3 && carries(Gear.RUNE_POUCH) && item.id in r.pouch.contents &&
            r.pouch.room(item.id) >= item.amount) {
            r.pouch.add(item.id, item.amount)
            RunePouchVarps.send(player)
            return true
        }
        if (GearTiers.tier(player, Gear.HERB_SACK) >= 4 && carries(Gear.HERB_SACK) && r.herbs.room(item.id) >= item.amount) {
            r.herbs.add(item.id, item.amount)
            return true
        }
        if (seed(player, item)) return true
        val bag = content.system.Collectors.of(player)
        if (GearTiers.tier(player, Gear.MINING_BAG) >= 3 && carries(Gear.MINING_BAG) &&
            (bag.coal.room(item.id) >= item.amount || bag.gems.room(item.id) >= item.amount)) {
            content.system.MiningBag.collect(player, item.id, item.amount) // the prospector's bag: coal and gems a kill drops
            return true
        }
        if (GearTiers.tier(player, Gear.LOOTING_BAG) >= 3 && carries(Gear.LOOTING_BAG) && content.system.LootingBag.scavenges(player, item)) {
            return true
        }
        return false
    }
}

/**
 * The Master's seed box: tree and fruit tree seeds that go in become their saplings, as a plant pot, a trowel and a
 * watering can would have made them, without waiting.
 */
object MastersSeedBox {
    /** The sapling a tree seed grows into (SeedlingListener's seedling, watered, grown: each step +6, or +8 past 5400). */
    @JvmStatic fun sapling(seed: Int): Int {
        val seedling = content.skill.farming.SeedlingListener().getSeedling(seed)
        if (seedling == -1) return -1
        val watered = seedling + if (seedling > 5400) 8 else 6
        return watered + if (watered > 5400) 8 else 6
    }

    fun active(player: Player) = GearTiers.tier(player, Gear.SEED_BOX) >= 4

    /** Puts [n] of [id] in the box, a tree seed as its sapling at the top tier; true when all of it went in. */
    @JvmStatic fun store(player: Player, id: Int, n: Int): Boolean {
        val seeds = SlayerRewards.of(player).seeds
        val stored = if (active(player) && sapling(id) != -1) sapling(id) else id
        if (seeds.room(stored) < n) return false
        seeds.add(stored, n)
        return true
    }

    /** Turns the tree seeds already in the box into saplings (on reaching the top tier), as far as there's room. */
    fun grow(player: Player, quiet: Boolean = false) {
        val seeds = SlayerRewards.of(player).seeds
        for (id in seeds.contents.keys.toList()) {
            val sap = sapling(id)
            if (sap == -1) continue
            val n = minOf(seeds.amount(id), seeds.room(sap))
            if (n > 0) seeds.add(sap, seeds.take(id, n))
        }
        if (!quiet) sendMessage(player, "The tree seeds in your seed box grow into saplings.")
    }
}
