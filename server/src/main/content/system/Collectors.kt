package content.system

import content.data.Quests
import content.skill.crafting.Gems
import content.skill.prayer.Bones
import core.api.PersistPlayer
import core.api.isQuestComplete
import core.api.rewardXP
import core.api.sendMessage
import core.api.sendString
import core.game.component.Component
import core.game.ge.PriceIndex
import core.game.node.item.GroundItemManager
import core.game.container.Container
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.zone.impl.WildernessZone
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import core.tools.RandomFunction
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.RewardHomes
import platform.scaling.Power
import content.skill.slayer.TypedStore
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.rs09.consts.Items

/** Item ids of the collectors: new objs added by server/tools/cache (Edits.kt NEW_OBJS). */
object CollectorItems {
    const val MINING_BAG = 14665
    const val BONECRUSHER = 14666
    const val CHARM_COLLECTOR = 14667
    const val LOOTING_BAG = 14668
    /** The looting bag while it's open (OSRS's open bag is an item of its own too): Close in Open's place. */
    const val LOOTING_BAG_OPEN = 14672
}

/**
 * A player's collectors, bought with Slayer points (content.skill.slayer.GearTiers): what each holds and which upgrades are
 * bought. As the rune pouch's, the contents belong to the player and the item is the way to reach them.
 */
class Collectors(private val player: Player) {
    private fun tier(gear: Gear) = GearTiers.tier(player, gear)
    private fun atLeast(gear: Gear, t: Int, on: Boolean) {
        val now = tier(gear)
        GearTiers.setTier(player, gear, if (on) maxOf(now, t) else minOf(now, t - 1))
    }

    /** The mining bag's second tier: OSRS's gem bag in the same item. */
    var gemBag: Boolean
        get() = tier(Gear.MINING_BAG) >= 2
        set(v) = atLeast(Gear.MINING_BAG, 2, v)
    /** The bonecrusher's second tier: OSRS's ash sanctifier, for the ashes demons drop here. */
    var ashes: Boolean
        get() = tier(Gear.BONECRUSHER) >= 2
        set(v) = atLeast(Gear.BONECRUSHER, 2, v)
    /** The bonecrusher's Activity: crushes while on, as OSRS's. */
    var crushing = true
    /** The charm collector's fourth tier: it may turn charms into Summoning XP. */
    var charmXp: Boolean
        get() = tier(Gear.CHARM_COLLECTOR) >= 4
        set(v) = atLeast(Gear.CHARM_COLLECTOR, 4, v)
    // a save from before the tiers: read once, by GearTiers.migrate
    var legacyGemBag = false
    var legacyAshes = false
    var legacyCharmXp = false
    /** Set from the charm collector's Check, once upgraded: charms with an XP rate become XP rather than being stored. */
    var convertCharms = false

    val coal = TypedStore({ it == Items.COAL_453 }, { 1 }, { coalCapacity() })
    val gems = TypedStore({ gemBag && it in GEMS }, { GEMS.size }, { GEM_MAX })
    val charms = TypedStore({ it in CHARM_XP }, { CHARM_XP.size }, { if (tier(Gear.CHARM_COLLECTOR) >= 3) CHARMS_LARGE else CHARMS_MAX })
    /** The looting bag's: [LOOT_SLOTS] items, twice as many from its second tier, and three times from its third where that doesn't loot (RewardHomes). */
    val loot = Container(LOOT_SLOTS * 3)

    fun lootSlots() = when (tier(Gear.LOOTING_BAG)) {
        0, 1 -> LOOT_SLOTS
        2 -> LOOT_SLOTS * 2
        else -> if (RewardHomes.noAutoLoot) LOOT_SLOTS * 3 else LOOT_SLOTS * 2
    }

    /** What the bonecrusher does at its upgrade: the bones, and demons' ashes once upgraded. */
    fun crushes() = if (ashes) "crushes the bones of the monsters you kill and scatters the ashes of the demons" else "crushes the bones of the monsters you kill"

    /** Activity's message after the switch. */
    fun activityMessage() = when {
        crushing && ashes -> "Your bonecrusher will now crush bones and scatter demons' ashes."
        crushing -> "Your bonecrusher will now crush bones."
        ashes -> "Your bonecrusher will no longer crush bones or scatter demons' ashes."
        else -> "Your bonecrusher will no longer crush bones."
    }

    /** OSRS's coal bag: 27, or 36 while a Smithing cape (or the max cape) is worn. */
    fun coalCapacity() = if (player.equipment.containsAtLeastOneItem(CAPES)) COAL_CAPED else COAL_MAX

    fun isEmpty() = crushing && !convertCharms &&
        coal.contents.isEmpty() && gems.contents.isEmpty() && charms.contents.isEmpty() && loot.isEmpty

    companion object {
        const val COAL_MAX = 27
        const val COAL_CAPED = 36
        const val GEM_MAX = 60
        const val LOOT_SLOTS = 28
        const val CHARMS_MAX = 250
        const val CHARMS_LARGE = 5_000
        /** The Smithing cape, its trimmed version, and the Max capes (content.skill.skillcapes.MaxCape). */
        val CAPES = intArrayOf(Items.SMITHING_CAPE_9795, Items.SMITHING_CAPET_9796, *content.skill.skillcapes.MaxCape.CAPES)

        /** Every uncut gem this world has (OSRS's gem bag's five, onyx and Shilo's three), by Crafting level (the order Empty takes them out in). */
        val GEMS: List<Int> = Gems.values().sortedBy { it.level }.map { it.uncut.id }

        /**
         * The charms monsters drop, with RS's charming imp's Summoning XP for each (runescape.wiki, Charming imp): 0
         * for the charms it has no rate for, which are always stored.
         */
        val CHARM_XP = mapOf(
            Items.GOLD_CHARM_12158 to 4.0, Items.GREEN_CHARM_12159 to 8.0, Items.CRIMSON_CHARM_12160 to 12.0, Items.BLUE_CHARM_12163 to 16.0,
            Items.ABYSSAL_CHARM_12161 to 6.0, Items.TALON_BEAST_CHARM_12162 to 6.0, Items.OBSIDIAN_CHARM_12168 to 6.0,
            Items.RAVAGER_CHARM_12164 to 0.0, Items.SHIFTER_CHARM_12165 to 0.0, Items.SPINNER_CHARM_12166 to 0.0, Items.TORCHER_CHARM_12167 to 0.0,
        )

        /**
         * The ash sanctifier's Prayer XP by the demon that died: 530's demons drop plain ashes where OSRS's drop demonic
         * ashes, so each is scattered for its OSRS ashes' XP (fiendish 10, vile 25, malicious 65, abyssal 85, infernal
         * 110; oldschool.runescape.wiki drop sources). Other monsters' ashes (wizards, mummies) drop as before.
         */
        val DEMON_ASHES_XP: Map<String, Double> = listOf("imp", "pyrefiend").associateWith { 10.0 } +
            listOf("lesser demon", "greater demon", "chronozon", "othainian", "doomion", "holthion").associateWith { 25.0 } +
            listOf("black demon", "nechryael", "jungle demon", "tstanon karlak", "zakl'n gritch", "balfrug kreeyath").associateWith { 65.0 } +
            listOf("abyssal demon").associateWith { 85.0 } +
            listOf("k'ril tsutsaroth", "tormented demon").associateWith { 110.0 }

        /** OSRS's bonecrusher necklace: 1 Prayer point a bone, 2 for big bones, up to 4 for the best. */
        fun prayerRestored(xp: Double) = when {
            xp >= 72.0 -> 4
            xp >= 30.0 -> 3
            xp >= 15.0 -> 2
            else -> 1
        }

        private const val KEY = "academy:collectors"

        @JvmStatic fun of(player: Player): Collectors = player.getAttribute(KEY, null as Collectors?)
            ?: Collectors(player).also { player.setAttribute(KEY, it) }

        fun carries(player: Player, id: Int) = player.inventory.containsItem(Item(id))

        /** The examine of a collector whose text depends on the player's upgrade (PacketProcessor's item examine), or null. */
        @JvmStatic fun examine(player: Player, id: Int): String? =
            if (id == CollectorItems.BONECRUSHER) Power.examine(of(player).crushes().replaceFirstChar { it.uppercase() } + ".") else null

        /** Turning charms into XP needs Summoning, which Wolf Whistle unlocks. */
        fun summoning(player: Player) = isQuestComplete(player, Quests.WOLF_WHISTLE)

        /**
         * A charm for a carried charm collector, dropped or picked up: Summoning XP when it is upgraded, set to convert
         * and the player has Summoning, else stored. False (not taken) when no collector is carried or it isn't a charm.
         */
        @JvmStatic fun collectCharm(player: Player, item: Item, dropped: Boolean = true): Boolean {
            if (!magnet(player, item, dropped)) return false
            val c = of(player)
            val xp = CHARM_XP.getValue(item.id)
            if (Power.on && c.charmXp && c.convertCharms && xp > 0 && summoning(player)) rewardXP(player, Skills.SUMMONING, xp * item.amount * platform.scaling.Preset.double("charm_xp")) // academy: x the charm_xp dial
            else if (c.charms.add(item.id, item.amount) < item.amount) return false
            return true
        }

        /**
         * Whether a carried charm collector takes [item], a charm with room for it: picked up from its first tier, or
         * [dropped] by a kill (without picking up) from its second, the charm magnet. Where the world's power is
         * switched off (platform.scaling.Power) it takes no drops and converts nothing: it stores what is picked up.
         */
        fun magnet(player: Player, item: Item, dropped: Boolean) = item.id in CHARM_XP && carries(player, CollectorItems.CHARM_COLLECTOR) &&
            GearTiers.tier(player, Gear.CHARM_COLLECTOR) >= (if (dropped) 2 else 1) && (Power.on || !dropped) &&
            (Power.on && of(player).charmXp && of(player).convertCharms || of(player).charms.room(item.id) >= item.amount)

        /** Whether [item], about to be picked up (PickupHandler), goes into a collector: a carried charm collector, a prospector's bag or an open looting bag. */
        @JvmStatic fun takes(player: Player, item: Item): Boolean =
            magnet(player, item, dropped = false) || MiningBag.picksUp(player, item) || LootingBag.takes(player, item)

        /** Puts [item] in the collector [takes] said would take it; true. */
        @JvmStatic fun store(player: Player, item: Item): Boolean = collectCharm(player, item, dropped = false) ||
            MiningBag.picksUp(player, item) && MiningBag.collect(player, item.id, item.amount) == 0 || Collectors.of(player).loot.add(item)

        /**
         * A drop from [npc]'s table for its killer [player] (NPCDropTables.createDrop): bones go to a carried
         * bonecrusher, a demon's ashes to its ash upgrade, charms to a carried charm collector. True when [item] was
         * taken and must not reach the ground.
         */
        @JvmStatic fun collect(player: Player, npc: NPC, item: Item): Boolean {
            val c = of(player)
            if (Power.on && (carries(player, CollectorItems.BONECRUSHER) || player.equipment.containsItem(Item(CollectorItems.BONECRUSHER))) && c.crushing) { // worn, the necklace; nothing where the world's power is off
                val bonesXp = Bones.forId(item.id)?.experience ?: content.boss.early.EarlyBosses.bonesXp(item.id)
                if (bonesXp > 0) {
                    rewardXP(player, Skills.PRAYER, bonesXp * item.amount)
                    if (GearTiers.tier(player, Gear.BONECRUSHER) >= 3) { // the bonecrusher necklace's: Prayer points too
                        player.skills.incrementPrayerPoints(prayerRestored(bonesXp) * item.amount.toDouble())
                    } else content.minigame.dungeoneering.RewardEffects.restored(player, item.id, item.amount) // a Dungeoneering bone necklace, worn
                    return true
                }
                val ashXp = if (c.ashes && item.id == Items.ASHES_592) DEMON_ASHES_XP[npc.name.lowercase()] else null
                if (ashXp != null) {
                    rewardXP(player, Skills.PRAYER, ashXp * item.amount)
                    return true
                }
            }
            return collectCharm(player, item)
        }
    }
}

/** The mining bag's coal and gems: mined ones go in first, and furnaces and Superheat Item draw coal from it. */
object MiningBag {
    fun carried(player: Player) = Collectors.carries(player, CollectorItems.MINING_BAG)

    /** Whether the prospector's bag takes [item], about to be picked up: where looting is by hand (RewardHomes), coal and gems it has room for. */
    fun picksUp(player: Player, item: Item): Boolean = RewardHomes.noAutoLoot && GearTiers.tier(player, Gear.MINING_BAG) >= 3 && carried(player) &&
        Collectors.of(player).let { it.coal.room(item.id) >= item.amount || it.gems.room(item.id) >= item.amount }

    /** Puts up to [n] of a mined [id] in a carried bag (OSRS's open coal and gem bags); returns how many are left over. */
    @JvmStatic fun collect(player: Player, id: Int, n: Int): Int {
        if (!carried(player)) return n
        val c = Collectors.of(player)
        return n - c.coal.add(id, n) - c.gems.add(id, n)
    }

    /** [id] in the inventory (noted too, as a batch smelts: platform.scaling.Batching.held), and in a carried bag for coal: OSRS's bag coal counts when smelting. */
    @JvmStatic fun available(player: Player, id: Int): Int =
        platform.scaling.Batching.held(player, id) + if (carried(player)) Collectors.of(player).coal.amount(id) else 0

    class Smelt(val sets: Int, val loose: Int)

    /** Plan the whole action before spending ore. A bag withdrawal frees no inventory slot.
     * Preserve the loose first bar for loose inputs. Notes alone can feed a single output stack. */
    @JvmStatic fun smeltPlan(player: Player, ores: Array<Item>, product: Item): Smelt? {
        val inv = player.inventory
        val limit = platform.scaling.Batching.room(player) + 1
        val max = minOf(limit, ores.minOf { available(player, it.id) / it.amount })
        val note = product.definition.noteId
        val existing = if (note > 0) inv.getAmount(note) else 0
        val looseInput = ores.any { inv.getAmount(it.id) > 0 }
        for (sets in max downTo 1) {
            var slots = inv.freeSlots()
            for (ore in ores) {
                val need = ore.amount * sets
                val loose = inv.getAmount(ore.id)
                slots += minOf(need, loose)
                val held = platform.scaling.Batching.held(player, ore.id)
                if (held > loose && need >= held) slots++
            }
            if (limit > 1 && note > 0) {
                val stack = if (existing > 0) 0 else 1
                if (looseInput && slots >= 1 + (if (sets > 1) stack else 0) && sets - 1 <= Int.MAX_VALUE - existing)
                    return Smelt(sets, 1)
                if (slots >= stack && sets <= Int.MAX_VALUE - existing) return Smelt(sets, 0)
            }
            if (slots >= sets) return Smelt(sets, sets)
        }
        return null
    }

    @JvmStatic fun hasOres(player: Player, ores: Array<Item>): Boolean = ores.all { available(player, it.id) >= it.amount }

    /** Removes a bar's [ores], each from the inventory first (loose ones, then its noted stack) and the rest from a carried bag; false (and nothing removed) when any is short. */
    @JvmStatic fun removeOres(player: Player, ores: Array<Item>): Boolean {
        if (!hasOres(player, ores)) return false
        for (ore in ores) {
            val fromInventory = minOf(ore.amount, platform.scaling.Batching.held(player, ore.id))
            if (fromInventory > 0) platform.scaling.Batching.take(player, Item(ore.id, fromInventory))
            if (ore.amount > fromInventory) Collectors.of(player).coal.take(ore.id, ore.amount - fromInventory)
        }
        return true
    }
}

/**
 * OSRS's looting bag: dropped in the Wilderness, filled only there (picked-up items while it's open, or an item used on
 * it), emptied only into a bank, and banked itself once empty.
 */
object LootingBag {
    val IDS = intArrayOf(CollectorItems.LOOTING_BAG, CollectorItems.LOOTING_BAG_OPEN)

    /** OSRS's rate, in 150ths: 1/15 from monsters of level 10 or lower, 1/3 from level 50 up, level/150 between. */
    fun chance(level: Int) = level.coerceIn(10, 50)

    fun carried(player: Player) = player.inventory.containsAtLeastOneItem(IDS)

    fun owns(player: Player) = carried(player) || player.bankPrimary.containsAtLeastOneItem(IDS) || player.bankSecondary.containsAtLeastOneItem(IDS)

    /** Adds a looting bag to [npc]'s [drops] for [player] (NPCDropTables.drop): Wilderness monsters, one bag a player. */
    @JvmStatic fun roll(npc: NPC, player: Player?, drops: MutableList<Item>) {
        if (player == null || !WildernessZone.isInZone(npc) || owns(player)) return
        if (RandomFunction.random(150) < chance(npc.definition.combatLevel)) drops.add(Item(CollectorItems.LOOTING_BAG))
    }

    /** Why [item] can't go in the bag now, or null. */
    fun refusal(player: Player, item: Item): String? = when {
        item.id in IDS -> "You can't put the looting bag in itself."
        !item.definition.isTradeable -> "Only tradeable items can be put in the bag."
        !WildernessZone.isInZone(player) -> "You can't put items in the bag unless you're in the Wilderness."
        else -> null
    }

    /** Open swaps the bag for the open one in its slot, Close back: picked-up items go in while it's open. */
    fun toggle(player: Player, item: Item) {
        val opened = item.id == CollectorItems.LOOTING_BAG
        player.inventory.replace(Item(if (opened) CollectorItems.LOOTING_BAG_OPEN else CollectorItems.LOOTING_BAG), item.slot)
        sendMessage(player, if (opened) "You open the looting bag: items you pick up in the Wilderness will go into it." else "You close the looting bag.")
    }

    /** Whether [item] fits the bag at its tier's 28, 56 or 84 slots: a stack it already holds, or a free slot under the tier's count. */
    private fun fits(player: Player, item: Item): Boolean {
        val loot = Collectors.of(player).loot
        val room = loot.getAmount(item.id) > 0 && item.definition.isStackable || loot.itemCount() < Collectors.of(player).lootSlots()
        return room && loot.hasSpaceFor(item)
    }

    /** Whether [item], about to be picked up, goes into an open bag: in the Wilderness, tradeable, and the bag has room at its tier. */
    @JvmStatic fun takes(player: Player, item: Item): Boolean =
        player.inventory.containsItem(Item(CollectorItems.LOOTING_BAG_OPEN)) && refusal(player, item) == null && fits(player, item)

    /** Moves one of [id] (the one in [slot], or the first) from the inventory into the bag (a stackable's whole stack), as OSRS's use on the bag; returns how many moved. */
    @JvmStatic fun deposit(player: Player, id: Int, slot: Int = player.inventory.getSlot(Item(id))): Int {
        val loot = Collectors.of(player).loot
        val held = player.inventory.get(slot)?.takeIf { it.id == id } ?: return 0
        val one = Item(id, held.amount, held.charge)
        if (!fits(player, one) || !player.inventory.remove(one, slot, true)) return 0
        loot.add(one)
        return one.amount
    }

    /** The scavenger's bag (its third tier): a Wilderness kill's drop worth [SCAVENGE_VALUE] coins or more (high alchemy or shop value) goes in. */
    @JvmStatic fun scavenges(player: Player, item: Item): Boolean {
        if (GearTiers.tier(player, Gear.LOOTING_BAG) < 3 || !WildernessZone.isInZone(player) || refusal(player, item) != null) return false
        if (maxOf(item.definition.getAlchemyValue(true), item.definition.value) * item.amount.toLong() < SCAVENGE_VALUE) return false // its shop value: junk is worth little
        if (!fits(player, item)) return false
        return Collectors.of(player).loot.add(Item(item.id, item.amount, item.charge))
    }

    const val SCAVENGE_VALUE = 1_000

    /**
     * Banks everything in the bag the bank has room for (OSRS's deposit-to-bank), a note as its item, through the
     * bank's own deposit (its stack or placeholder, else its tab), and out of the bag only once it is in; returns how
     * many stacks moved.
     */
    @JvmStatic fun bank(player: Player): Int {
        val loot = Collectors.of(player).loot
        var moved = 0
        for (item in loot.toArray().filterNotNull()) {
            val add = Item(item.id, item.amount, item.charge).toUnnotedItem()
            if (player.bank.getSlot(add) < 0 && player.bank.freeSlots() < 1) continue
            if (player.bank.deposit(add, false) && loot.remove(item)) moved++
        }
        loot.shift()
        if (moved > 0) player.bank.refresh()
        LootingBagInterface.refresh(player)
        return moved
    }

    private const val DEPOSITING = "academy:looting-bag-depositing"
    private const val TITLE = 12
    private const val OP_ONE = 155
    private const val OP_FIVE = 196
    private const val OP_TEN = 124
    private const val OP_ALL = 199
    private const val OP_X = 234

    /**
     * Deposit, as OSRS's: in the Wilderness, the backpack to pick items from for the bag (the deposit box's screen,
     * titled for the bag); elsewhere nothing goes in.
     */
    fun openDeposit(player: Player) {
        if (!WildernessZone.isInZone(player)) {
            sendMessage(player, "You can't put items in the bag unless you're in the Wilderness.")
            return
        }
        player.bank.openDepositBox()
        player.interfaceManager.opened?.setCloseEvent { p, _ ->
            p.removeAttribute(DEPOSITING)
            p.interfaceManager.openDefaultTabs()
            true
        }
        player.setAttribute(DEPOSITING, true)
        core.api.setInterfaceText(player, "Looting bag", org.rs09.consts.Components.BANK_DEPOSIT_BOX_11, TITLE)
    }

    /** A click on the deposit box's backpack while it is the bag's Deposit screen: up to the amount of that item into the bag. */
    @JvmStatic fun depositClicked(player: Player, slot: Int, opcode: Int): Boolean {
        if (!player.getAttribute(DEPOSITING, false)) return false
        if (opcode == OP_X) {
            core.api.sendInputDialogue(player, true, "Enter amount:") { value -> store(player, slot, (value as? Int) ?: value.toString().toIntOrNull() ?: 0) }
            return true
        }
        val n = when (opcode) { OP_ONE -> 1; OP_FIVE -> 5; OP_TEN -> 10; OP_ALL -> Int.MAX_VALUE; else -> return false }
        store(player, slot, n)
        return true
    }

    private fun store(player: Player, slot: Int, wanted: Int) {
        val item = player.inventory.get(slot) ?: return
        refusal(player, item)?.let { sendMessage(player, it); return }
        var moved = 0
        while (moved < wanted && player.inventory.getAmount(item.id) > 0) {
            val n = if (moved == 0) deposit(player, item.id, slot) else deposit(player, item.id)
            if (n == 0) { if (moved == 0) sendMessage(player, "The bag is full."); break }
            moved += 1
            if (item.definition.isStackable) break
        }
        player.bank.refreshDepositBoxInterface()
        LootingBagInterface.refresh(player)
    }

    /** A click on a bag holding loot in the bank's inventory panel: its contents into the bank. */
    @JvmStatic fun empty(player: Player) {
        val loot = Collectors.of(player).loot
        when {
            loot.isEmpty -> sendMessage(player, "The looting bag is empty.")
            !player.bank.isOpen -> sendMessage(player, "You can only deposit the looting bag's loot at a bank.")
            bank(player) == 0 || !loot.isEmpty -> sendMessage(player, "Your bank has no room for the rest of the loot.")
            else -> sendMessage(player, "You deposit the contents of the looting bag.")
        }
    }

    /**
     * A click on [item] in the bank's inventory panel (BankInterface): a bag holding loot banks its contents rather
     * than itself, as OSRS's at a bank; an empty bag banks as any item. False for anything else.
     */
    @JvmStatic fun bankClicked(player: Player, item: Item): Boolean {
        if (item.id !in IDS || Collectors.of(player).loot.isEmpty) return false
        empty(player)
        return true
    }

    /** The bag's contents, emptied: on death, or destroyed in the Wilderness, they drop for whoever gets the rest. */
    @JvmStatic fun takeAll(player: Player): List<Item> {
        val loot = Collectors.of(player).loot
        val items = loot.toArray().filterNotNull().map { Item(it.id, it.amount, it.charge) }
        loot.clear()
        return items
    }

    /** What the bag holds is worth: each item's guide price (a noted item's as its item's; coins 1). */
    fun value(player: Player): Long = Collectors.of(player).loot.toArray().filterNotNull().sumOf { item ->
        val def = item.definition
        val id = if (def.isUnnoted) item.id else def.noteId
        (if (id == Items.COINS_995) 1L else PriceIndex.getValue(id).toLong()) * item.amount
    }

    /**
     * On a death that loses items (Player.finalizeDeath), as OSRS's: a carried bag is lost and its contents drop where
     * the player died, for the player who killed them (or for the player, as this world drops the rest).
     */
    @JvmStatic fun onDeath(player: Player, looter: Player) {
        val bag = IDS.firstOrNull { Collectors.carries(player, it) }
        // academy: a bag dropped within a minute counts as carried (GearTiers.droppedLately): putting it down a tick before saves nothing
        if (bag == null && !content.skill.slayer.GearTiers.droppedLately(player, content.skill.slayer.Gear.LOOTING_BAG)) return
        if (bag != null) player.inventory.remove(Item(bag))
        for (item in takeAll(player)) GroundItemManager.create(item, player.location, looter)
    }
}

/**
 * OSRS's looting bag Check (its interface 81), which the academy client draws on 530's unused 769 (the client's
 * AcademyLootingBag) in the inventory's place: the bag's slots under its title, its tier's 28, 56 or 84 (a grid that scrolls
 * past 28), and their value under them. The world sends the contents as one container ([KEY]) of the tier's slots
 * ([cells]) and the value line as the text [VALUE].
 */
object LootingBagInterface {
    const val IFACE = 769
    const val CLOSE = 10
    const val VALUE = 11
    const val CELL = 12 // 12..95: the bag's slot n
    const val KEY = 769
    private const val OPEN = "academy:looting-bag-open"

    fun isOpen(player: Player) = player.getAttribute(OPEN, false)

    fun open(player: Player) {
        player.interfaceManager.openSingleTab(Component(IFACE))?.setCloseEvent { p, _ ->
            p.removeAttribute(OPEN)
            true
        }
        player.setAttribute(OPEN, true)
        refresh(player)
    }

    fun valueText(player: Player) = "Value: ${"%,d".format(LootingBag.value(player))} coins"

    /** What Check shows: the bag's slots at its tier, 28, 56 or 84. */
    fun cells(player: Player): Array<Item?> = Collectors.of(player).let { it.loot.toArray().copyOf(it.lootSlots()) }

    /** Sends the contents and their value while the window is up. */
    fun refresh(player: Player) {
        if (!isOpen(player)) return
        val items = cells(player)
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -2, KEY, items, items.size, false))
        sendString(player, valueText(player), IFACE, VALUE)
    }

    /** A click on the window: Close, or Examine on an item. */
    fun click(player: Player, button: Int) {
        when (button) {
            CLOSE -> player.interfaceManager.closeSingleTab()
            in CELL until CELL + Collectors.of(player).lootSlots() -> Collectors.of(player).loot.get(button - CELL)?.let { sendMessage(player, it.definition.examine) }
        }
    }
}

/** Saves the collectors under "academyCollectors" in the player's save. */
class CollectorsSave : PersistPlayer {
    override fun savePlayer(player: Player, save: JSONObject) {
        val c = Collectors.of(player)
        if (c.isEmpty()) return
        save["academyCollectors"] = JSONObject().also {
            it["crushing"] = c.crushing
            it["convertCharms"] = c.convertCharms
            it["coal"] = c.coal.toJson()
            it["gems"] = c.gems.toJson()
            it["charms"] = c.charms.toJson()
            it["loot"] = JSONArray().also { list ->
                c.loot.toArray().filterNotNull().forEach { item -> list.add(JSONObject().also { o -> o["id"] = item.id.toString(); o["amount"] = item.amount.toString(); o["charge"] = item.charge.toString() }) }
            }
        }
    }

    override fun parsePlayer(player: Player, data: JSONObject) {
        val json = data["academyCollectors"] as? JSONObject ?: return
        val c = Collectors.of(player)
        c.legacyGemBag = json["gemBag"] == true // a save from before the tiers (GearTiers.migrate)
        c.legacyAshes = json["ashes"] == true
        c.crushing = json["crushing"] != false
        c.legacyCharmXp = json["charmXp"] == true
        c.convertCharms = json["convertCharms"] == true
        c.coal.load(json["coal"] as? JSONObject)
        c.gems.load(json["gems"] as? JSONObject)
        c.charms.load(json["charms"] as? JSONObject)
        c.loot.clear()
        (json["loot"] as? JSONArray)?.forEach {
            val o = it as JSONObject
            c.loot.add(Item(o["id"].toString().toInt(), o["amount"].toString().toInt(), o["charge"]?.toString()?.toInt() ?: 1000))
        }
    }
}
