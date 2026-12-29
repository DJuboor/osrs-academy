package content.item.tier90

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/**
 * The Kalphite King's and the Barrows brothers' 2013 rewards (server/tools/cache Tier90.kt is the client's half; their
 * stats, slots and animations are in data/configs/item_configs.json): the drygore rapier, longsword and mace and their
 * off-hands (dual wield: [DualWield]), the Malevolent, Merciless and Vengeful kiteshields and the malevolent armour.
 *
 * Every piece wears with use: a weapon as it attacks, a shield or armour piece as its wearer is hit, about 15,000 times
 * ([WEAR_ODDS] x the item's 1,000 charges), then breaks into the pack as its broken form ([broken]); Check, in the
 * pack or worn, says how much of its charge is left. Bob mends a
 * broken piece for coins (content.data.RepairItem); chitin scraps mend a drygore, and reinforcing plates a
 * shield or armour piece, by hand at Smithing 90. Unstable malevolent energy settles into malevolent energy against a
 * Barrows totem, and malevolent energy and reinforcing plates are smithed into the armour on an anvil.
 */
object Tier90 {
    const val RAPIER = 16300
    const val LONGSWORD = 16301
    const val MACE = 16302
    const val OFF_RAPIER = 16303
    const val OFF_LONGSWORD = 16304
    const val OFF_MACE = 16305
    const val MALEVOLENT_KITESHIELD = 16306
    const val MERCILESS_KITESHIELD = 16307
    const val VENGEFUL_KITESHIELD = 16308
    const val HELM = 16309
    const val CUIRASS = 16310
    const val GREAVES = 16311
    const val ENERGY = 16312
    const val UNSTABLE_ENERGY = 16313
    const val TOTEM = 16314
    const val CHITIN_SCRAPS = 16315
    const val REINFORCING_PLATE = 16316
    const val STAFF_OF_LIGHT = 16329

    /** The dual-wield attack (OSRS's dual macuahuitl crush) and the rapier's stab (OSRS's ghrazi rapier's): seqs of Tier90.kt. */
    const val DUAL_ATTACK = 11360
    const val RAPIER_STAB = 11361
    const val DUAL_STAB = 12189

    /** The staff of light's special ([StaffOfLight]): OSRS's Power of Light, its glow rising (spot) and its glow as a hit is shielded. */
    const val LIGHT_SPECIAL = 11362
    const val LIGHT_GLOW = 2200
    const val LIGHT_GLOW_HIT = 2201

    val MAIN_HANDS = intArrayOf(RAPIER, LONGSWORD, MACE)
    val OFF_HANDS = intArrayOf(OFF_RAPIER, OFF_LONGSWORD, OFF_MACE)
    val KITESHIELDS = intArrayOf(MALEVOLENT_KITESHIELD, MERCILESS_KITESHIELD, VENGEFUL_KITESHIELD)
    val ARMOUR = intArrayOf(HELM, CUIRASS, GREAVES)

    /** Every piece that wears out, objs 16300-16311; its broken form is 17 on (16317-16328). */
    val DEGRADABLE = (RAPIER..GREAVES).toList().toIntArray()
    fun broken(id: Int) = id + 17
    fun mended(brokenId: Int) = brokenId - 17
    val BROKEN = DEGRADABLE.map(::broken).toIntArray()

    /** A charge goes one hit in this many, so a piece's 1,000 charges last about 15,000 hits. */
    const val WEAR_ODDS = 15

    /** The Smithing level, malevolent energy and reinforcing plates a piece of the armour takes (2013's), and the XP it gives. */
    internal data class Recipe(val id: Int, val level: Int, val energy: Int, val plates: Int, val xp: Double)
    internal val RECIPES = listOf(Recipe(HELM, 91, 14, 1, 500.0), Recipe(GREAVES, 92, 28, 2, 1000.0), Recipe(CUIRASS, 93, 42, 3, 1500.0))

    private val ANVILS = intArrayOf(2782, 2783, 4306, 6150, 22725, 26817, 37622)
    private const val HAMMER = 2347
    private val SMITH = Animation(898)

    /** A swing: the drygore in the main hand and the off-hand drygore wear. */
    @JvmStatic fun wearWeapons(player: Player) {
        wear(player, 3, MAIN_HANDS)
        wear(player, 5, OFF_HANDS)
    }

    /** A hit taken: the kiteshield and the malevolent armour worn wear. */
    @JvmStatic fun wearArmour(player: Player) {
        wear(player, 5, KITESHIELDS)
        for (slot in intArrayOf(0, 4, 7)) wear(player, slot, ARMOUR)
    }

    /** One use of the piece in [slot], if one of [ids]: a charge one time in [WEAR_ODDS]; at none left it breaks into the pack. */
    private fun wear(player: Player, slot: Int, ids: IntArray) {
        val item = player.equipment.get(slot) ?: return
        if (item.id !in ids || !RandomFunction.roll(WEAR_ODDS)) return
        item.charge = item.charge - 1
        if (item.charge > 0) return
        player.equipment.remove(item)
        addItemOrDrop(player, broken(item.id))
        sendMessage(player, "Your ${item.name.lowercase()} has broken.")
    }

    /** A piece's full charge (Item's own default), and what Check says of [item]: the share of it left. */
    const val FULL_CHARGE = 1000
    fun checked(item: Item): String =
        "Your ${item.name.lowercase()} has ${(item.charge * 100 / FULL_CHARGE).coerceIn(1, 100)}% of its charge left."

    fun settle(player: Player) {
        if (!removeItem(player, UNSTABLE_ENERGY)) return
        addItem(player, ENERGY)
        sendItemDialogue(player, ENERGY, "You hold the unstable energy to the totem. It stops writhing and settles into a steady glow.")
    }

    fun smith(player: Player) {
        if (!inInventory(player, HAMMER)) {
            sendMessage(player, "You need a hammer to work the energy into plate.")
            return
        }
        if (getStatLevel(player, Skills.SMITHING) < RECIPES[0].level) {
            sendMessage(player, "You need a Smithing level of ${RECIPES[0].level} to work malevolent energy.")
            return
        }
        sendDialogueOptions(player, "What would you like to make?", *RECIPES.map { "${getItemName(it.id)} (${it.energy} energy, ${it.plates} plate${if (it.plates > 1) "s" else ""})" }.toTypedArray())
        addDialogueAction(player) { p, button ->
            val r = RECIPES.getOrNull(button - 2) ?: return@addDialogueAction
            if (getStatLevel(p, Skills.SMITHING) < r.level) {
                sendMessage(p, "You need a Smithing level of ${r.level} to make a ${getItemName(r.id).lowercase()}.")
                return@addDialogueAction
            }
            if (amountInInventory(p, ENERGY) < r.energy || amountInInventory(p, REINFORCING_PLATE) < r.plates) {
                sendMessage(p, "You need ${r.energy} malevolent energy and ${r.plates} reinforcing plate${if (r.plates > 1) "s" else ""} for that.")
                return@addDialogueAction
            }
            if (!removeItem(p, Item(ENERGY, r.energy)) || !removeItem(p, Item(REINFORCING_PLATE, r.plates))) return@addDialogueAction
            animate(p, SMITH)
            addItem(p, r.id)
            rewardXP(p, Skills.SMITHING, r.xp)
            sendMessage(p, "You hammer the energy into the plates and make a ${getItemName(r.id).lowercase()}.")
        }
    }

    /** Mending by hand: [SCRAPS_TO_MEND] chitin scraps a drygore, one reinforcing plate a shield or armour piece. */
    fun mend(player: Player, brokenId: Int, material: Int) {
        val id = mended(brokenId)
        val drygore = id in MAIN_HANDS || id in OFF_HANDS
        if (drygore != (material == CHITIN_SCRAPS)) {
            sendMessage(player, if (drygore) "Only kalphite chitin will mend a drygore." else "Chitin won't hold that together; it needs a reinforcing plate.")
            return
        }
        if (getStatLevel(player, Skills.SMITHING) < 90) {
            sendMessage(player, "You need a Smithing level of 90 to mend that yourself. Bob in Lumbridge will do it for a fee.")
            return
        }
        val need = if (drygore) SCRAPS_TO_MEND else 1
        if (amountInInventory(player, material) < need) {
            sendMessage(player, "You need $need ${getItemName(material).lowercase()} to mend that.")
            return
        }
        if (!removeItem(player, Item(material, need)) || !removeItem(player, brokenId)) return
        addItem(player, id)
        sendMessage(player, "You mend the ${getItemName(id).lowercase()}.")
    }

    const val SCRAPS_TO_MEND = 20

    class Listeners : InteractionListener {
        override fun defineListeners() {
            // Check, in the pack and worn (the cache's option and worn param, server/tools/cache Tier90.kt): how worn the piece is
            on(DEGRADABLE, IntType.ITEM, "check") { player, node -> sendMessage(player, checked(node.asItem())); true }
            onUseWith(IntType.ITEM, UNSTABLE_ENERGY, TOTEM) { player, _, _ -> settle(player); true }
            onUseWith(IntType.SCENERY, intArrayOf(ENERGY, REINFORCING_PLATE), *ANVILS) { player, _, _ -> smith(player); true }
            onUseWith(IntType.ITEM, CHITIN_SCRAPS, *BROKEN) { player, used, with -> mend(player, with.id, used.id); true }
            onUseWith(IntType.ITEM, REINFORCING_PLATE, *BROKEN) { player, used, with -> mend(player, with.id, used.id); true }
        }
    }
}
