package content.area.polypore

import content.area.polypore.Polypore.FIRE_RUNE
import content.area.polypore.Polypore.JUG
import content.area.polypore.Polypore.NEEM_DRUPE
import content.area.polypore.Polypore.NEEM_OIL
import content.area.polypore.Polypore.OIL_MAX
import content.area.polypore.Polypore.PESTLE_AND_MORTAR
import content.area.polypore.Polypore.SPORE
import content.area.polypore.Polypore.STAFF
import content.area.polypore.Polypore.STAFF_DEGRADED
import content.area.polypore.Polypore.STAFF_SPENT
import content.area.polypore.Polypore.STICK
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics

/**
 * The Polypore Dungeon's items, as January 2012's wiki has them.
 *
 * Neem oil: a jug's doses are its charge, up to 2,000. Squish puts every drupe in the pack into a jug (an empty one, or
 * one of oil with room) when a pestle and mortar is about. Sprinkle weakens the nearest dungeon creature within 6 tiles
 * that isn't already weakened ([PolyporeCreatures.oil]), for a dose and 6.5 Herblore XP.
 *
 * The Gorajian mushroom heals a tenth of the eater's life points (the wiki's cap, 99 of 2011's, is ours 9.9).
 *
 * The polypore staff: 3,000 spores and 15,000 fire runes grown on the stick at 80 Farming (300 XP) make it whole with
 * 3,000 charges; a degraded one is topped up the same way, one spore and five runes a charge. Its first cast makes it
 * "degraded", half spent it changes look, and at the last charge it is a stick again. Clean takes all charges but one
 * and gives back half as spores. Check tells the charges.
 *
 * The flake armour: flakes sewn on a mycelium web with a needle and thread about make the piece; it wears through ten
 * hours in combat ([PolyporeArmour]), changing look at half, and goes back to its web. Flakes on a worn piece mend it,
 * a flake for each part of the piece's flakes spent. Check tells what is left; Clean takes it back to its web and gives
 * back half the flakes left in it.
 */
class PolyporeItems : InteractionListener {
    override fun defineListeners() {
        on(NEEM_DRUPE, IntType.ITEM, "squish") { player, _ -> squish(player); true }
        on(NEEM_OIL, IntType.ITEM, "check") { player, node ->
            sendMessage(player, "Your jug contains ${doses(node.asItem())} doses of neem oil."); true
        }
        on(NEEM_OIL, IntType.ITEM, "empty") { player, node ->
            if (removeItem(player, node.asItem())) { addItem(player, JUG); sendMessage(player, "You empty the jug.") }
            true
        }
        on(NEEM_OIL, IntType.ITEM, "sprinkle") { player, node -> PolyporeCreatures.sprinkle(player, node.asItem()); true }
        on(Polypore.GORAJIAN_MUSHROOM, IntType.ITEM, "eat") { player, node ->
            if (removeItem(player, node.asItem())) {
                animate(player, Animation(829))
                heal(player, maxOf(1, getStatLevel(player, Skills.HITPOINTS) / 10))
                sendMessage(player, "You eat the Gorajian mushroom.")
            }
            true
        }
        onUseWith(IntType.ITEM, SPORE, STICK, STAFF_DEGRADED, STAFF_SPENT) { player, _, with -> grow(player, with.asItem()); true }
        onUseWith(IntType.ITEM, FIRE_RUNE, STICK, STAFF_DEGRADED, STAFF_SPENT) { player, _, with -> grow(player, with.asItem()); true }
        on(intArrayOf(STAFF, STAFF_DEGRADED, STAFF_SPENT), IntType.ITEM, "check") { player, node ->
            sendMessage(player, "Your staff has ${staffCharges(node.asItem())} charges left."); true
        }
        on(intArrayOf(STAFF, STAFF_DEGRADED, STAFF_SPENT), IntType.ITEM, "clean") { player, node -> clean(player, node.asItem()); true }
        for (piece in PolyporeArmour.PIECES) {
            onUseWith(IntType.ITEM, piece.flake, piece.web, piece.whole, piece.worn, piece.spent) { player, _, with ->
                PolyporeArmour.sew(player, piece, with.asItem()); true
            }
        }
        val armour = PolyporeArmour.PIECES.flatMap { listOf(it.whole, it.worn, it.spent) }.toIntArray()
        on(armour, IntType.ITEM, "check") { player, node -> PolyporeArmour.check(player, node.asItem()); true }
        on(armour, IntType.ITEM, "clean") { player, node -> PolyporeArmour.clean(player, node.asItem()); true }
    }

    companion object {
        const val STAFF_CHARGES = 3000
        const val RUNES_A_CHARGE = 5
        const val STAFF_LEVEL = 80
        const val STAFF_XP = 300.0
        const val SPRINKLE_XP = 6.5

        /** A jug's doses: its charge (a new jug's default charge is none of ours, so one past [OIL_MAX] reads as 1). */
        fun doses(jug: Item): Int = if (jug.charge in 1..OIL_MAX) jug.charge else 1

        /** The first jug in the pack with room for a dose: a jug of oil short of [OIL_MAX], or an empty one. */
        fun oilWithRoom(player: Player): Item? {
            if (!inInventory(player, PESTLE_AND_MORTAR)) return null
            return player.inventory.toArray().filterNotNull().firstOrNull { it.id == NEEM_OIL && doses(it) < OIL_MAX }
                ?: player.inventory.toArray().filterNotNull().firstOrNull { it.id == JUG }
        }

        /** [n] doses into [jug] (an empty jug becomes a jug of oil). */
        fun addOil(player: Player, jug: Item, n: Int) {
            val now = if (jug.id == JUG) 0 else doses(jug)
            replaceSlot(player, jug.slot, Item(NEEM_OIL, 1, minOf(OIL_MAX, now + n)))
        }

        fun squish(player: Player) {
            if (!inInventory(player, PESTLE_AND_MORTAR)) { sendMessage(player, "You need a pestle and mortar to squish the drupes."); return }
            var drupes = amountInInventory(player, NEEM_DRUPE)
            var squished = 0
            while (drupes > 0) {
                val jug = oilWithRoom(player) ?: break
                val room = OIL_MAX - (if (jug.id == JUG) 0 else doses(jug))
                val n = minOf(room, drupes)
                if (!removeItem(player, Item(NEEM_DRUPE, n))) break
                addOil(player, jug, n)
                drupes -= n; squished += n
            }
            if (squished == 0) { sendMessage(player, "You need an empty jug, or a jug of neem oil with room, to squish the drupes into."); return }
            animate(player, Animation(364))
            sendMessage(player, "You squish ${if (squished == 1) "the drupe" else "$squished drupes"} into neem oil.")
        }

        /** A staff's charges: a whole one's are [STAFF_CHARGES]; a stick has none. */
        fun staffCharges(item: Item): Int = when (item.id) {
            STAFF -> STAFF_CHARGES
            STAFF_DEGRADED, STAFF_SPENT -> item.charge.coerceIn(1, STAFF_CHARGES)
            else -> 0
        }

        /** The staff's look for [charges] left: whole only before its first cast, else degraded, spent from half. */
        fun staffFor(charges: Int, whole: Boolean = false): Int = when {
            charges <= 0 -> STICK
            whole && charges >= STAFF_CHARGES -> STAFF
            charges > STAFF_CHARGES / 2 -> STAFF_DEGRADED
            else -> STAFF_SPENT
        }

        /** Spores and fire runes grown on [stick] (a stick or a degraded staff): the charges it lacks, if they're all there. */
        fun grow(player: Player, stick: Item) {
            if (getDynLevel(player, Skills.FARMING) < STAFF_LEVEL) {
                sendMessage(player, "You need a Farming level of $STAFF_LEVEL to grow polypore spores on the stick."); return
            }
            val need = STAFF_CHARGES - staffCharges(stick)
            if (need <= 0) return
            if (!inInventory(player, SPORE, need)) {
                sendMessage(player, "You need $need polypore spores to ${if (stick.id == STICK) "make" else "recharge"} the staff."); return
            }
            if (!inInventory(player, FIRE_RUNE, need * RUNES_A_CHARGE)) {
                sendMessage(player, "You require $RUNES_A_CHARGE fire runes for each polypore spore. The staff will not accept substitutes."); return
            }
            if (!removeItem(player, Item(SPORE, need)) || !removeItem(player, Item(FIRE_RUNE, need * RUNES_A_CHARGE))) return
            replaceSlot(player, stick.slot, Item(STAFF, 1, STAFF_CHARGES))
            player.graphics(Graphics(2900))
            if (stick.id == STICK) rewardXP(player, Skills.FARMING, STAFF_XP)
            sendMessage(player, "The spores grow over the stick: your polypore staff is fully charged.")
        }

        /** Clean: every charge but one off the staff, half of them back as spores. */
        fun clean(player: Player, staff: Item) {
            val charges = staffCharges(staff)
            if (charges <= 1) { sendMessage(player, "There is nothing to clean off the staff."); return }
            val spores = (charges - 1) / 2
            if (spores > 0 && !hasSpaceFor(player, Item(SPORE, spores))) { sendMessage(player, "You don't have enough inventory space."); return }
            replaceSlot(player, staff.slot, Item(STAFF_SPENT, 1, 1))
            if (spores > 0) addItem(player, SPORE, spores)
            sendMessage(player, "You clean the staff, recovering $spores polypore spores.")
        }

        /** A cast's charge off the wielded staff; false when it holds none. Changes its look as it runs down. */
        fun useStaffCharge(player: Player): Boolean {
            val w = player.equipment[EquipmentContainer.SLOT_WEAPON] ?: return false
            val charges = staffCharges(w)
            if (charges <= 0) return false
            val left = charges - 1
            val id = staffFor(left)
            if (id != w.id) {
                player.equipment.replace(Item(id, 1, left), EquipmentContainer.SLOT_WEAPON)
                when (id) {
                    STAFF_SPENT -> sendMessage(player, "Your polypore staff has used half of its charges.")
                    STICK -> sendMessage(player, "Your polypore staff has run out of charges.")
                }
            } else w.charge = left
            return true
        }

        /** Exchange: everything the Merchant keeps handed over, or what he keeps handed back. */
        fun exchange(player: Player) {
            sendDialogueOptions(player, "Exchange", "Leave flakes, spores and neem oil with him.", "Take back what he keeps.")
            addDialogueAction(player) { p, button -> if (button == 2) store(p) else if (button == 3) takeBack(p) }
        }

        fun store(player: Player) {
            for (id in Polypore.STORED) {
                val have = amountInInventory(player, id)
                if (have == 0) continue
                val kept = getAttribute(player, Polypore.storeAttr(id), 0)
                val n = if (id == SPORE) minOf(have, Polypore.SPORE_STORE_MAX - kept) else have
                if (n > 0 && removeItem(player, Item(id, n))) setAttribute(player, Polypore.storeAttr(id), kept + n)
            }
            if (getAttribute(player, Polypore.STORED_OIL, 0) == 0) {
                player.inventory.toArray().filterNotNull().filter { it.id == NEEM_OIL }.maxByOrNull { doses(it) }?.let { jug ->
                    if (player.inventory.remove(jug, jug.slot, true)) setAttribute(player, Polypore.STORED_OIL, doses(jug)) // by slot: by id takes the first jug
                }
            }
            sendMessage(player, "The Merchant takes your flakes, spores and oil into his keeping.")
        }

        fun takeBack(player: Player) {
            for (id in Polypore.STORED) {
                val kept = getAttribute(player, Polypore.storeAttr(id), 0)
                if (kept == 0) continue
                if (!hasSpaceFor(player, Item(id, kept))) { sendMessage(player, "You don't have enough inventory space."); return }
                addItem(player, id, kept); setAttribute(player, Polypore.storeAttr(id), 0)
            }
            val oil = getAttribute(player, Polypore.STORED_OIL, 0)
            if (oil > 0 && freeSlots(player) > 0) {
                player.inventory.add(Item(NEEM_OIL, 1, oil)); setAttribute(player, Polypore.STORED_OIL, 0)
            }
            sendMessage(player, "The Merchant hands back what he kept for you.")
        }
    }
}

