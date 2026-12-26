package content.skill.slayer

import content.data.EnchantedJewellery
import content.data.Quests
import core.ServerConstants
import core.api.Container
import core.api.addItemOrDrop
import core.api.hasRequirement
import core.api.replaceSlot
import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.impl.PulseType
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.tools.START_DIALOGUE
import content.item.ItemOps
import content.item.JewelleryOptions
import org.rs09.consts.Items

/**
 * A ring of slaying set into a slayer helmet (530's ring of slaying is the ring OSRS's slayer ring came from: 75
 * Crafting from a gold bar and an enchanted gem, or 75 Slayer points): use the ring on the helmet. The helmet keeps
 * the ring's charges, and another ring of slaying used on it adds that ring's, up to [MAX_CHARGES]; a ring whose
 * charges don't all fit keeps the rest. The helmet offers the ring's teleports, Sumona's slot Task master (in the academy client's "Teleport"
 * sub-menu) and Check as right-click options, worn and in the backpack (params 451-458 and 9451-9458,
 * content.item.ItemOps), Operate opening the ring's Rub dialogue; Check and examine tell its charges. Disassemble gives
 * the helmet back and the charges as rings of slaying, eight to a ring; the last charge leaves the helmet plain and
 * the gem behind, as the ring's last charge does. Otherwise it is a slayer helmet: stats, requirements and Slayer
 * effects. Teleport > Task master and an eternal gem set in it are [SuperiorItems]'.
 */
object SlayerHelmetRing {
    /** A new obj (server/tools/cache Edits.kt NEW_OBJS). */
    const val HELM = 14669
    /** A ring of slaying's charges when new. */
    const val CHARGES = 8
    const val MAX_CHARGES = 100
    // Outside the 1..100 ordinary charges and inside the hood's per-variant range.
    const val ETERNAL = MAX_CHARGES + 1
    val RINGS = SlayerItems.RINGS
    val FITTABLE = RINGS + SuperiorItems.ETERNAL_RING
    private val RING = EnchantedJewellery.RING_OF_SLAYING

    /** The ring's destinations by option name, as the ring of slaying's own options name them. */
    val PLACES: List<String> = JewelleryOptions.PLACES.getValue(RING)

    /** Charges of the ring of slaying [ringId] (13281 is 8, 13288 is 1). */
    fun charges(ringId: Int): Int = when (ringId) {
        SuperiorItems.ETERNAL_RING -> ETERNAL
        in RINGS -> CHARGES - RINGS.indexOf(ringId)
        else -> 0
    }

    fun ringWith(charges: Int): Int = RINGS[CHARGES - charges.coerceIn(1, CHARGES)]

    /** Sets the ring into the helmet: the helmet takes the ring's charges, the ring is used up. */
    fun combine(player: Player, ring: Item, helmet: Item): Boolean {
        if (ring.id !in FITTABLE || helmet.id != Items.SLAYER_HELMET_13263 ||
            player.inventory[helmet.slot] !== helmet || player.inventory[ring.slot] !== ring) return false
        if (!player.inventory.remove(ring, ring.slot, true)) return false
        player.inventory.replace(Item(HELM, 1, charges(ring.id)), helmet.slot)
        sendMessage(player, "You set the ring of slaying into your slayer helmet.")
        return true
    }

    /** A ring used on the helmet: adds its charges up to [MAX_CHARGES]; the ring is used up, or keeps what didn't fit. */
    fun topUp(player: Player, ring: Item, helm: Item): Boolean {
        if (ring.id == SuperiorItems.ETERNAL_RING || helm.charge == ETERNAL) {
            sendMessage(player, "Disassemble your helmet to take out its ring before changing it.")
            return true
        }
        val room = MAX_CHARGES - helm.charge
        if (room <= 0) {
            sendMessage(player, "Your slayer helmet's ring already holds $MAX_CHARGES charges.")
            return true
        }
        val ringCharges = charges(ring.id)
        val added = minOf(room, ringCharges)
        if (added == ringCharges) {
            if (!player.inventory.remove(ring, ring.slot, true)) return false
        } else {
            player.inventory.replace(Item(ringWith(ringCharges - added)), ring.slot)
        }
        helm.charge = helm.charge + added
        sendMessage(player, "You add $added charge${if (added == 1) "" else "s"} to your slayer helmet's ring; it has ${helm.charge}.")
        return true
    }

    /** The rings of slaying [charges] make, eight charges to a ring and the rest in the last. */
    fun rings(charges: Int): List<Int> = when (charges) {
        ETERNAL -> listOf(SuperiorItems.ETERNAL_RING)
        in 1..MAX_CHARGES -> List((charges + CHARGES - 1) / CHARGES) { ringWith(minOf(CHARGES, charges - it * CHARGES)) }
        else -> emptyList()
    }

    fun disassemble(player: Player, helm: Item) {
        val rings = rings(helm.charge)
        if (player.inventory.freeSlots() < rings.size) {
            sendMessage(player, "You need ${rings.size} free inventory space${if (rings.size == 1) "" else "s"} to take the ring out.")
            return
        }
        player.inventory.replace(Item(Items.SLAYER_HELMET_13263), helm.slot)
        for (ring in rings) player.inventory.add(Item(ring))
        sendMessage(player, "You take the ring of slaying out of your slayer helmet.")
    }

    /** Teleports to the ring's place [index] (0-3) and uses a charge; false if the teleport was refused. */
    fun teleport(player: Player, helm: Item, index: Int): Boolean {
        if (helm.charge == ETERNAL && platform.scaling.Power.off(player, "The ring")) return false
        val worn = ItemOps.isWorn(player, helm)
        player.pulseManager.clear(PulseType.STANDARD)
        // the ring's own teleport (its rules, the Tarn's Lair quest check) with a stand-in ring it doesn't replace
        if (!RING.attemptTeleport(player, Item(RINGS[0]), index, false, worn)) return false
        if (helm.charge == ETERNAL) return true
        if (helm.charge > 1) {
            helm.charge = helm.charge - 1
        } else {
            replaceSlot(player, helm.slot, Item(Items.SLAYER_HELMET_13263), helm, if (worn) Container.EQUIPMENT else Container.INVENTORY)
            addItemOrDrop(player, Items.ENCHANTED_GEM_4155)
            sendMessage(player, "The ring in your slayer helmet reverts back into a regular enchanted gem.")
        }
        return true
    }

    fun check(player: Player, helm: Item) {
        SlayerItems.check(player)
        if (helm.charge == ETERNAL) return sendMessage(player, "Your helmet holds an eternal slayer ring with unlimited charges.")
        val n = helm.charge
        sendMessage(player, "Your helmet's ring of slaying has $n teleport charge${if (n == 1) "" else "s"} left.")
    }

    /** The helmet's examine with its charges (the examine packet names only the obj: the worn one, else the first carried). */
    @JvmStatic
    fun examine(player: Player, id: Int): String? {
        if (id in SlayerItems.HELMETS && (player.inventory.contains(id, 1) || player.equipment.contains(id, 1)))
            return "${ItemDefinition.forId(id).examine} ${if (ServerConstants.TASKS_IN_PERSON) "Check works" else "Check and Get new task work"} without a ring."
        if (id != HELM) return null
        val helm = player.equipment.toArray().firstOrNull { it?.id == HELM } ?: player.inventory.toArray().firstOrNull { it?.id == HELM }
        val base = ItemDefinition.forId(HELM).examine
        if (helm?.charge == ETERNAL) return "$base It holds an eternal slayer ring with unlimited charges."
        return if (helm == null) base else "$base It has ${helm.charge} teleport charge${if (helm.charge == 1) "" else "s"}."
    }

    /** Operate: the ring's Rub dialogue (its places, then a slayer update). */
    class RubDialogue(val helm: Item) : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                START_DIALOGUE -> {
                    interpreter!!.sendOptions("Where would you like to teleport to?", *RING.options)
                    stage++
                }
                1 -> {
                    end()
                    if (buttonID - 1 < PLACES.size) teleport(player!!, helm, buttonID - 1) else check(player!!, helm)
                }
            }
        }
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            for ((k, v) in ItemDefinition.forId(Items.SLAYER_HELMET_13263).handlers) if (k !in ItemConfigParser.DATA) ItemDefinition.forId(HELM).handlers[k] = v // its data is item_configs.json's
            onEquip(HELM) { player, _ -> hasRequirement(player, Quests.SMOKING_KILLS) }
            onUseWith(IntType.ITEM, FITTABLE, Items.SLAYER_HELMET_13263) { player, ring, helmet -> combine(player, ring.asItem(), helmet.asItem()) }
            onUseWith(IntType.ITEM, FITTABLE, HELM) { player, ring, helm -> topUp(player, ring.asItem(), helm.asItem()) }
            on(HELM, IntType.ITEM, "disassemble") { player, node -> disassemble(player, node.asItem()); true }
            on(HELM, IntType.ITEM, "check") { player, node -> check(player, node.asItem()); true }
            on(HELM, IntType.ITEM, "get new task") { player, _ -> SlayerItems.newTask(player); true }
            on(HELM, IntType.ITEM, "task master") { player, node -> SuperiorItems.helmetTeleport(player, node.asItem()); true }
            on(HELM, IntType.ITEM, "remove gem") { player, _ -> SuperiorItems.removeGem(player); true }
            on(HELM, IntType.ITEM, "operate") { player, node ->
                player.dialogueInterpreter.open(RubDialogue(node.asItem()))
                true
            }
            for ((index, place) in PLACES.withIndex().drop(1)) { // Sumona's slot is Teleport > Task master (SuperiorItems.helmetTeleport)
                on(HELM, IntType.ITEM, place) { player, node -> teleport(player, node.asItem(), index); true }
            }
        }
    }
}
