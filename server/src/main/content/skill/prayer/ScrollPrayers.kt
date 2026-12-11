package content.skill.prayer

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.system.command.Privilege
import core.game.system.command.sets.CommandSet
import core.plugin.Initializable

/**
 * OSRS's Rigor and Augury, which 530 hasn't got: [PrayerType.RIGOR] (74 Prayer, 70 Defence: +20% ranged attack, +23%
 * ranged strength, +25% defence) and [PrayerType.AUGURY] (77 Prayer, 70 Defence: +25% magic attack and magic defence,
 * +25% defence), each draining as Piety does and turning off every other attack, strength, ranged, magic and defence
 * prayer (PrayerType.flag: one category with Eagle Eye and Mystic Might, and their bonuses clash with the rest).
 *
 * Each is unlocked for the account by reading its scroll (objs 14940 and 14941, new in server/tools/cache Edits.kt),
 * which Reggie sells for Fist of Guthix tokens (FogShop.SCROLLS). The academy client draws them in the prayer book after
 * Piety (the client's AcademyQuickPrayers): book buttons 61 and 63, their glow from varps 3438 and 3439 (1 while on), and
 * dark until QuickPrayers.VARP_STATE says the scroll is read (KNOWN_RIGOR, KNOWN_AUGURY); quick-prayers choose them
 * as any other. ::rigor and ::augury still switch them, for a client without the icons.
 */
object ScrollPrayers {
    const val DEXTEROUS_SCROLL = 14940
    const val ARCANE_SCROLL = 14941
    val SCROLLS = mapOf(DEXTEROUS_SCROLL to PrayerType.RIGOR, ARCANE_SCROLL to PrayerType.AUGURY,
        // the Dungeoneering Rewards trader's scrolls of rigour and augury teach the same prayers
        content.minigame.dungeoneering.RewardItems.SCROLL_OF_RIGOUR to PrayerType.RIGOR, content.minigame.dungeoneering.RewardItems.SCROLL_OF_AUGURY to PrayerType.AUGURY)

    fun name(type: PrayerType) = type.name.lowercase().replaceFirstChar { it.uppercase() }
    private fun key(type: PrayerType) = "/save:prayer:${type.name.lowercase()}"

    fun unlocked(player: Player, type: PrayerType): Boolean = getAttribute(player, key(type), false)

    /** PrayerType.permitted's last word on these two (the levels are already checked): the scroll must have been read. */
    @JvmStatic
    fun permitted(player: Player, type: PrayerType): Boolean {
        if (unlocked(player, type)) return true
        sendMessage(player, "You haven't learned ${name(type)}: read its prayer scroll first (Reggie sells them at the Fist of Guthix).")
        return false
    }

    /** Reads [scroll]: the prayer is the account's for good and the scroll crumbles. False if it was known already. */
    fun read(player: Player, scroll: Item): Boolean {
        val type = SCROLLS[scroll.id] ?: return false
        if (unlocked(player, type)) { sendMessage(player, "You already know ${name(type)}."); return false }
        if (!removeItem(player, scroll)) return false
        setAttribute(player, key(type), true)
        sendMessage(player, "You study the scroll and learn a new prayer: ${name(type)}. It needs ${type.level} Prayer and ${type.defenceReq} Defence.")
        QuickPrayers.sendKnown(player) // the prayer book's icon lights
        sendMessage(player, "It is in your prayer book, after Piety.")
        return true
    }

    /** ::rigor and ::augury: the book's click, through Prayer.toggle (levels, the scroll, prayer points, conflicts). */
    fun toggle(player: Player, type: PrayerType) {
        val on = !player.prayer.get(type)
        if (player.prayer.toggle(type)) sendMessage(player, "${name(type)} is now ${if (on) "on" else "off"}.")
        else if (player.skills.prayerPoints <= 0) sendMessage(player, "You need to recharge your Prayer at an altar.")
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(SCROLLS.keys.toIntArray(), IntType.ITEM, "read") { player, node -> read(player, node.asItem()); true }
        }
    }
}

@Initializable
class ScrollPrayerCommands : CommandSet(Privilege.STANDARD) {
    override fun defineCommands() {
        define("rigor", Privilege.STANDARD, "::rigor", "Turns the Rigor prayer on or off (once its scroll is read).") { player, _ -> ScrollPrayers.toggle(player, PrayerType.RIGOR) }
        define("augury", Privilege.STANDARD, "::augury", "Turns the Augury prayer on or off (once its scroll is read).") { player, _ -> ScrollPrayers.toggle(player, PrayerType.AUGURY) }
    }
}
