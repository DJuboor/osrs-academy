package content.skill.construction

import content.data.Quests
import content.skill.prayer.AncientCurses
import core.api.isQuestComplete
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/**
 * academy: the chapel's Zarosian altar (the owner's call: the house's prayer-book swap goes in the chapel as a
 * new top tier on the altar space, not in the achievement gallery). 575's Altar of Zaros, the one in the temple at
 * Senntisten, as loc [ALTAR] (server/tools/cache). Bones offered on it count as on the gilded altar (BoneOfferPlugin),
 * Pray recharges prayer, and Venerate swaps between the standard prayers and the Ancient Curses
 * (AncientCurses.prayAtZaros) for one who has read the hymnal.
 *
 * It needs The Temple at Senntisten done and Construction 80: one tier above the gilded altar's 75, as each chapel altar
 * sits a few levels above the last, and level with the achievement gallery's Ancient and Lunar altars, the house's
 * other altars that change a book. 530's build menu holds seven pieces, so once the quest is done (and Construction is
 * at least the teak altar's 50, so nobody loses the one altar they could build) the oak altar leaves the menu for it.
 */
object ZarosianAltar {
    const val ALTAR = 59201
    private const val MENU_FROM = 50 // the teak altar's level

    fun unlocked(player: Player) = isQuestComplete(player, Quests.THE_TEMPLE_AT_SENNTISTEN)

    /** The altar space's seven of [all] (oak to gilded, then the Zarosian altar): the top seven once it is unlocked. */
    @JvmStatic fun menu(player: Player, all: Array<Decoration>): Array<Decoration> =
        if (unlocked(player) && player.skills.getStaticLevel(Skills.CONSTRUCTION) >= MENU_FROM) all.copyOfRange(1, all.size)
        else all.copyOfRange(0, all.size - 1)

    /** The build's own check: the quest, for this altar. */
    @JvmStatic fun mayBuild(player: Player, deco: Decoration): Boolean {
        if (deco != Decoration.ZAROSIAN_ALTAR || unlocked(player)) return true
        sendMessage(player, "You need to have completed The Temple at Senntisten to build that.")
        return false
    }
}

class ZarosianAltarListener : InteractionListener {
    override fun defineListeners() {
        on(ZarosianAltar.ALTAR, IntType.SCENERY, "pray") { player, _ ->
            AncientCurses.recharge(player, false)
            return@on true
        }
        on(ZarosianAltar.ALTAR, IntType.SCENERY, "venerate") { player, _ ->
            if (!AncientCurses.canCurse(player)) {
                AncientCurses.recharge(player, false)
                sendMessage(player, "You feel a strange presence, but nothing more.")
                return@on true
            }
            AncientCurses.prayAtZaros(player, false)
            return@on true
        }
    }
}
