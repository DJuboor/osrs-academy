package content.skill.skillcapes

import content.skill.slayer.SlayerEquipmentFlags
import core.api.addItemOrDrop
import core.api.sendMessage
import core.game.global.Skillcape
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.impl.PulseType
import core.game.node.entity.player.Player
import core.game.node.item.Item
import content.item.ItemOps
import content.skill.slayer.SlayerHelmetRing
import content.skill.slayer.SlayerItems
import content.skill.slayer.SuperiorItems
import org.rs09.consts.Items

/**
 * The Max hoods and every skillcape's hood ([HOODS]) as a slayer helmet: any slayer helmet ([VARIANTS]: plain, (e), (charged), or the slayer helmet (ring))
 * used on the hood is fitted into it, and the hood is then that helmet in everything the academy's helmet does (SlayerEquipmentFlags' slayer damage and accuracy on
 * task and protection, the wall beast's guard; Check, Get new task, the ring's Teleport > with its charges, a ring of
 * slaying used on it to set or top up the ring), on top of its own bonuses. Remove helmet, worn or carried, gives the helmet back, its
 * ring and charges with it. The hood keeps what it holds in its charge ([helmet]), so a recolour or the Fire max hood
 * (MaxCape.recolour, ignite) carries it over. An eternal gem used on it once it holds a helmet adds the gem's Teleport >
 * Slayer master, and Remove gem gives it back (content.skill.slayer.SuperiorItems).
 */
object MaxHood {
    /**
     * A hood's charge at or past [HELMET] holds a slayer helmet: (charge - [HELMET]) / [STRIDE] is its index in [VARIANTS],
     * the rest its ring's charges (0: no ring; only the plain helmet takes one). Below, nothing (an Item's charge starts at 1000).
     */
    const val HELMET = 2000
    private const val STRIDE = 1000

    /** The helmets the hood holds, by the index its charge keeps; 13263 and the ringed 14669 share index 0. */
    val VARIANTS = intArrayOf(Items.SLAYER_HELMET_13263, Items.SLAYER_HELMET_E_14636, Items.SLAYER_HELMET_CHARGED_14637)

    /** Every Max hood and every skillcape's hood (530's one hood serves the cape and its trimmed one), each keeping its own look. */
    val HOODS: IntArray = MaxCape.HOODS + Skillcape.SKILLCAPES.map { it + 2 }

    fun isHood(id: Int): Boolean = id in HOODS

    /** "Your Max hood", "Your Attack hood": the hood by its own name in messages. */
    private fun your(hood: Item) = "Your ${hood.name}"

    /** The ring charges of the helmet in [hood]: null if it holds none, 0 if the helmet has no ring. */
    fun helmet(hood: Item?): Int? = hood?.takeIf { isHood(it.id) && it.charge >= HELMET }?.let { (it.charge - HELMET) % STRIDE }

    /** The helmet [hood] holds as an item, ring and charges with it; null if none. */
    fun held(hood: Item?): Item? {
        val charges = helmet(hood) ?: return null
        val variant = VARIANTS[((hood!!.charge - HELMET) / STRIDE).coerceIn(0, VARIANTS.size - 1)]
        return if (charges > 0) Item(SlayerHelmetRing.HELM, 1, charges) else Item(variant)
    }

    /** True if [player] wears a hood ([HOODS]) with a slayer helmet in it (SlayerEquipmentFlags, WallBeastBehavior). */
    @JvmStatic
    fun wornAsHelmet(player: Player): Boolean = helmet(player.equipment[core.game.container.impl.EquipmentContainer.SLOT_HAT]) != null

    /** Whether a hood [player] wears, carries or banks holds a slayer helmet (SuperiorItems.HOOD_BIT). */
    fun anyHelmet(player: Player): Boolean =
        (sequenceOf(player.equipment[core.game.container.impl.EquipmentContainer.SLOT_HAT]) + player.inventory.toArray().asSequence() +
            player.bank.toArray().asSequence()).any { helmet(it) != null }

    /** A slayer helmet, or one with a ring, used on the hood: fitted into it, keeping its ring's charges. */
    fun fit(player: Player, helmet: Item, hood: Item): Boolean {
        if (helmet(hood) != null) {
            sendMessage(player, "${your(hood)} already holds a slayer helmet.")
            return true
        }
        val charges = if (helmet.id == SlayerHelmetRing.HELM) helmet.charge else 0
        val variant = VARIANTS.indexOf(helmet.id).coerceAtLeast(0)
        if (!player.inventory.remove(helmet, helmet.slot, true)) return false
        hood.charge = HELMET + variant * STRIDE + charges
        player.inventory.refresh()
        sendMessage(player, "You fit the slayer helmet into your ${hood.name}.")
        SuperiorItems.sendHeld(player)
        if (charges > 0) tellCharges(player, hood, charges)
        return true
    }

    /** Remove helmet, worn or in the backpack: the helmet back, with its ring and charges if it had one. */
    fun remove(player: Player, hood: Item) {
        val helmet = held(hood) ?: return sendMessage(player, "${your(hood)} holds no slayer helmet.")
        if (player.inventory.freeSlots() < 1) return sendMessage(player, "You need a free inventory space to take the helmet out.")
        hood.charge = 1000
        refresh(player, hood)
        player.inventory.add(helmet)
        sendMessage(player, "You take the slayer helmet out of your ${hood.name}.")
        SlayerEquipmentFlags.updateFlags(player)
        SuperiorItems.sendHeld(player)
    }

    private fun tellCharges(player: Player, hood: Item, n: Int) =
        if (n == SlayerHelmetRing.ETERNAL) sendMessage(player, "${your(hood)} holds an eternal slayer ring with unlimited charges.")
        else
        sendMessage(player, "${your(hood)}'s ring of slaying has $n teleport charge${if (n == 1) "" else "s"} left.") // the client's charge overlay reads this line

    fun check(player: Player, hood: Item) {
        val charges = helmet(hood) ?: return sendMessage(player, "${your(hood)} holds no slayer helmet.")
        SlayerItems.check(player)
        if (charges > 0) tellCharges(player, hood, charges) else sendMessage(player, "The slayer helmet in your ${hood.name} has no ring of slaying set in it.")
    }

    fun newTask(player: Player, hood: Item) {
        if (helmet(hood) == null) return sendMessage(player, "${your(hood)} holds no slayer helmet.")
        SlayerItems.newTask(player)
    }

    /** The ring's place [index], as the helmet's (SlayerHelmetRing.teleport): a charge used, the last leaving the gem behind. */
    fun teleport(player: Player, hood: Item, index: Int) {
        val charges = helmet(hood)
        if (charges == null || charges == 0) return sendMessage(player, "${your(hood)}'s slayer helmet has no ring of slaying set in it.")
        if (charges == SlayerHelmetRing.ETERNAL) return SuperiorItems.ringTeleport(player, hood, index)
        player.pulseManager.clear(PulseType.STANDARD)
        if (!content.data.EnchantedJewellery.RING_OF_SLAYING.attemptTeleport(player, Item(SlayerHelmetRing.RINGS[0]), index, false, ItemOps.isWorn(player, hood))) return
        hood.charge = hood.charge - 1
        if (charges == 1) {
            addItemOrDrop(player, Items.ENCHANTED_GEM_4155)
            sendMessage(player, "The ring in your slayer helmet reverts back into a regular enchanted gem.")
        }
        refresh(player, hood)
    }

    /** A ring of slaying used on the hood's helmet: set in it, or its charges added, up to SlayerHelmetRing.MAX_CHARGES. */
    fun ring(player: Player, ring: Item, hood: Item): Boolean {
        val charges = helmet(hood) ?: return sendMessage(player, "${your(hood)} holds no slayer helmet.").let { true }
        if (hood.charge - HELMET >= STRIDE) return sendMessage(player, "Only a plain slayer helmet takes a ring of slaying.").let { true }
        if (ring.id !in SlayerHelmetRing.FITTABLE || player.inventory[ring.slot] !== ring || player.inventory[hood.slot] !== hood) return false
        if (charges == SlayerHelmetRing.ETERNAL || (charges > 0 && ring.id == SuperiorItems.ETERNAL_RING)) {
            sendMessage(player, "Remove the helmet and disassemble it to take out its ring first.")
            return true
        }
        if (ring.id == SuperiorItems.ETERNAL_RING) {
            if (!player.inventory.remove(ring, ring.slot, true)) return false
            hood.charge += SlayerHelmetRing.ETERNAL
            refresh(player, hood)
            tellCharges(player, hood, SlayerHelmetRing.ETERNAL)
            return true
        }
        val room = SlayerHelmetRing.MAX_CHARGES - charges
        if (room <= 0) {
            sendMessage(player, "${your(hood)}'s ring already holds ${SlayerHelmetRing.MAX_CHARGES} charges.")
            return true
        }
        val ringCharges = SlayerHelmetRing.charges(ring.id)
        val added = minOf(room, ringCharges)
        if (added == ringCharges) {
            if (!player.inventory.remove(ring, ring.slot, true)) return false
        } else {
            player.inventory.replace(Item(SlayerHelmetRing.ringWith(ringCharges - added)), ring.slot)
        }
        hood.charge = hood.charge + added
        refresh(player, hood)
        sendMessage(player, "You add $added charge${if (added == 1) "" else "s"} to your ${hood.name}'s ring; it has ${charges + added}.")
        return true
    }

    /** The hood's examine with its ring's charges (the examine packet names only the obj: the worn one, else the first carried). */
    @JvmStatic
    fun examine(player: Player, id: Int): String? {
        if (!isHood(id)) return null
        val hood = player.equipment.toArray().firstOrNull { it?.id == id } ?: player.inventory.toArray().firstOrNull { it?.id == id }
        val charges = helmet(hood ?: return null)?.takeIf { it > 0 } ?: return null
        if (charges == SlayerHelmetRing.ETERNAL) return "${your(hood)} holds a slayer helmet with an eternal slayer ring."
        return "${core.cache.def.impl.ItemDefinition.forId(id).examine} Its slayer helmet's ring has $charges teleport charge${if (charges == 1) "" else "s"}."
    }

    private fun refresh(player: Player, hood: Item) = (if (ItemOps.isWorn(player, hood)) player.equipment else player.inventory).refresh()

    class Listener : InteractionListener {
        override fun defineListeners() {
            val hoods = HOODS
            onUseWith(IntType.ITEM, intArrayOf(*VARIANTS, SlayerHelmetRing.HELM), *hoods) { player, helmet, hood -> fit(player, helmet.asItem(), hood.asItem()) }
            onUseWith(IntType.ITEM, SlayerHelmetRing.FITTABLE, *hoods) { player, ring, hood -> ring(player, ring.asItem(), hood.asItem()) }
            on(hoods, IntType.ITEM, "check") { player, node -> check(player, node.asItem()); true }
            on(hoods, IntType.ITEM, "get new task") { player, node -> newTask(player, node.asItem()); true }
            on(hoods, IntType.ITEM, "remove helmet") { player, node -> remove(player, node.asItem()); true }
            on(hoods, IntType.ITEM, "task master") { player, node -> SuperiorItems.helmetTeleport(player, node.asItem()); true }
            on(hoods, IntType.ITEM, "remove gem") { player, _ -> SuperiorItems.removeGem(player); true }
            for ((index, place) in SlayerHelmetRing.PLACES.withIndex().drop(1)) { // Sumona's slot is Teleport > Task master (SuperiorItems.helmetTeleport)
                on(hoods, IntType.ITEM, place) { player, node -> teleport(player, node.asItem(), index); true }
            }
        }
    }
}
