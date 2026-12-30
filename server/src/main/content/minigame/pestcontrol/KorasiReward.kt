package content.minigame.pestcontrol

import content.item.KorasiSword
import content.skill.summoning.BurdenBeast
import core.ServerConstants
import core.api.addItem
import core.api.freeSlots
import core.api.inInventory
import core.api.removeItem
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.item.ItemPlugin
import core.plugin.Initializable
import core.plugin.Plugin
import org.rs09.consts.Items

/**
 * Korasi's sword from the Void Knights (world.korasi_sword), whose quest, The Void Stares Back, this world lacks: a full
 * Void set's 850 points, once, to a player who can wield it. One to a player: while they have it nothing buys another,
 * and one that is lost comes back for the 250,000 coins Commodore Tyr asked for it in 2010, not for points again.
 */
object KorasiReward {
    const val POINTS = 850
    const val AGAIN_COINS = 250_000
    /** The level of Attack and of Strength that wields it. */
    const val LEVEL = 78
    private const val BOUGHT = "/save:pest-control:korasi-sword"

    @JvmStatic fun sold(): Boolean = ServerConstants.KORASI_SWORD

    /** Whether [player] has the sword: worn, carried, in either bank or on their beast of burden. */
    @JvmStatic
    fun has(player: Player): Boolean {
        val sword = Item(KorasiSword.ID)
        return player.inventory.containsItem(sword) || player.equipment.containsItem(sword) ||
            player.bankPrimary.containsItem(sword) || player.bankSecondary.containsItem(sword) ||
            (player.familiarManager.familiar as? BurdenBeast)?.container?.containsItem(sword) == true
    }

    /** Whether [player] has paid its points before, so that a lost one costs coins. */
    @JvmStatic fun bought(player: Player): Boolean = player.getAttribute(BOUGHT, false)

    /** What the window asks of [player] for it. */
    @JvmStatic fun price(player: Player): String = if (bought(player)) "250,000 coins" else "$POINTS Pts"

    /** Why [player] can't have it now, or null. */
    @JvmStatic
    fun refusal(player: Player): String? = when {
        !sold() -> "The Void Knights don't offer that."
        has(player) -> "You already have Korasi's sword. The Void Knights will only trust you with one."
        player.skills.getStaticLevel(Skills.ATTACK) < LEVEL || player.skills.getStaticLevel(Skills.STRENGTH) < LEVEL ->
            "You need level $LEVEL Attack and Strength to be given Korasi's sword."
        bought(player) -> if (inInventory(player, Items.COINS_995, AGAIN_COINS)) null else "You need 250,000 coins with you to replace Korasi's sword."
        player.savedData.activityData.pestPoints < POINTS -> "You don't have enough points."
        else -> null
    }

    /** Takes its price and hands it over; false, with the reason told, if [player] can't have it. */
    @JvmStatic
    fun buy(player: Player): Boolean {
        refusal(player)?.let { sendMessage(player, it); return false }
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return false }
        if (bought(player)) {
            if (!removeItem(player, Item(Items.COINS_995, AGAIN_COINS))) return false
            platform.market.CoinFlow.outOf(player, "shops", AGAIN_COINS.toLong()) // coins out of the people
        } else {
            player.savedData.activityData.decreasePestPoints(POINTS)
            player.setAttribute(BOUGHT, true)
        }
        addItem(player, KorasiSword.ID)
        content.system.CollectionLog.obtain(player, KorasiSword.ID)
        return true
    }
}

/** One to a player: a dropped sword stays where it lies while its owner has another. */
@Initializable
class KorasiSwordItem : ItemPlugin() {
    override fun newInstance(arg: Any?): Plugin<Any> = apply { register(KorasiSword.ID) }

    override fun canPickUp(player: Player, item: GroundItem, type: Int): Boolean {
        if (!KorasiReward.has(player)) return true
        sendMessage(player, "You already have Korasi's sword.")
        return false
    }
}
