package content.item

import content.data.EnchantedJewellery
import content.data.EnchantedJewellery.*
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.impl.PulseType
import core.game.node.entity.player.Player
import core.game.node.item.Item

/**
 * Teleport jewellery's destinations as right-click options, as OSRS's: worn, its worn options (content.item.ItemOps); in
 * the backpack only the ring of slaying's Teleport sub-menu, the rest leaving it to Rub. A click teleports as the
 * Rub/Operate dialogue's choice of that place does (EnchantedJewellery.use: charges, crumbling, the teleport rules),
 * without the dialogue; Rub and Operate still open it.
 * The ring of wealth does not teleport in this world, and the ring of life has no choice to make.
 */
object JewelleryOptions {
    /** Each piece's destinations by option name, in the order of its [EnchantedJewellery.locations]. */
    val PLACES: Map<EnchantedJewellery, List<String>> = mapOf(
        AMULET_OF_GLORY to listOf("Edgeville", "Karamja", "Draynor Village", "Al Kharid"),
        AMULET_OF_GLORY_T to listOf("Edgeville", "Karamja", "Draynor Village", "Al Kharid"),
        RING_OF_DUELING to listOf("Duel Arena", "Castle Wars", "Fist of Guthix"),
        GAMES_NECKLACE to listOf("Burthorpe", "Barbarian Outpost", "Clan Wars", "Wilderness Volcano", "Corporeal Beast", "Stealing Creation"),
        COMBAT_BRACELET to listOf("Champions' Guild", "Monastery", "Ranging Guild", "Warriors' Guild"),
        SKILLS_NECKLACE to listOf("Fishing Guild", "Mining Guild", "Crafting Guild", "Cooking Guild"),
        DIGSITE_PENDANT to listOf("Digsite"),
        RING_OF_SLAYING to listOf("Sumona", "Slayer Tower", "Fremennik Dungeon", "Tarn's Lair"),
    )

    /** The pieces that still hold a charge: an uncharged glory, bracelet or necklace offers no teleport, as OSRS's. */
    fun charged(jewellery: EnchantedJewellery): List<Int> =
        jewellery.ids.filterIndexed { i, _ -> jewellery.isCrumble || !jewellery.isLastItemIndex(i) }

    /** The place [option] names for [jewellery], as its dialogue's button index, or -1. */
    fun index(jewellery: EnchantedJewellery, option: String): Int =
        PLACES[jewellery]?.indexOfFirst { it.equals(option, true) } ?: -1

    fun teleport(player: Player, item: Item, jewellery: EnchantedJewellery, index: Int) {
        if (jewellery.isLastItemIndex(jewellery.getItemIndex(item)) && !jewellery.isCrumble) {
            sendMessage(player, "The ${jewellery.getJewelleryType(item)} has lost its charge.")
            return
        }
        player.pulseManager.clear(PulseType.STANDARD)
        jewellery.use(player, item, index, ItemOps.isWorn(player, item), true)
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            for ((jewellery, places) in PLACES) {
                for ((index, place) in places.withIndex()) {
                    on(charged(jewellery).toIntArray(), IntType.ITEM, place) { player, node ->
                        teleport(player, node.asItem(), jewellery, index)
                        true
                    }
                }
            }
        }
    }
}
