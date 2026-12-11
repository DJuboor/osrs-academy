package content.diary

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.rs09.consts.Items
import java.util.concurrent.TimeUnit

/**
 * The Fremennik sea boots' lyre perks (2009): boots 2 and 3 give a free lyre teleport once a day and, operated with a
 * raw shark, charge an empty lyre once; boots 3 can send the lyre to Waterbirth Island (Advisor Ghrim sets it).
 * Boots 1's two extra charges at the Fossegrimen are in the offering itself (TFTInteractionListeners.SpiritPulse).
 */
object FremennikBoots {
    const val WATERBIRTH = "diary:fremennik:lyre-waterbirth"
    private const val FREE_TELEPORT = "diary:fremennik:lyre-free-until"
    val RELLEKKA: Location = Location(2661, 3646, 0)
    val WATERBIRTH_ISLAND: Location = Location(2546, 3758, 0)

    fun tier(player: Player): Int = when {
        inEquipment(player, Items.FREMENNIK_SEA_BOOTS_3_14573) -> 3
        inEquipment(player, Items.FREMENNIK_SEA_BOOTS_2_14572) -> 2
        inEquipment(player, Items.FREMENNIK_SEA_BOOTS_1_14571) -> 1
        else -> 0
    }

    /** Where the lyre takes the player. */
    @JvmStatic fun destination(player: Player): Location =
        if (tier(player) == 3 && getAttribute(player, WATERBIRTH, false)) WATERBIRTH_ISLAND else RELLEKKA

    /** Whether this play is the day's free one (boots 2 or 3), using it up if so. */
    @JvmStatic fun freeTeleport(player: Player): Boolean {
        if (tier(player) < 2 || getAttribute(player, FREE_TELEPORT, 0L) > platform.clock.GameClock.millis()) return false
        setAttribute(player, "/save:$FREE_TELEPORT", platform.clock.GameClock.millis() + TimeUnit.DAYS.toMillis(1))
        sendMessage(player, "Your sea boots spare the lyre a charge; they will do so again tomorrow.")
        return true
    }
}

class FremennikBootsListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(Items.FREMENNIK_SEA_BOOTS_2_14572, Items.FREMENNIK_SEA_BOOTS_3_14573), IntType.ITEM, "operate") { player, _ ->
            when {
                !inInventory(player, Items.ENCHANTED_LYRE_3690) -> sendMessage(player, "The boots can only charge a lyre that has no charges left.")
                !inInventory(player, Items.RAW_SHARK_383) -> sendMessage(player, "You need a raw shark to make an offering to the Fossegrimen.")
                removeItem(player, Items.RAW_SHARK_383) && removeItem(player, Items.ENCHANTED_LYRE_3690) -> {
                    addItem(player, Items.ENCHANTED_LYRE1_3691)
                    sendMessage(player, "The Fossegrimen accepts your offering from afar, and your lyre is charged once.")
                }
            }
            return@on true
        }
    }
}
