package content.interfaces

import content.skill.summoning.SummoningScroll
import content.skill.summoning.BurdenBeast
import content.skill.summoning.FamiliarSpecial
import core.api.getVarp
import core.api.sendItemOnInterface
import core.api.sendMessage
import core.api.sendString
import core.api.setVarp
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import content.skill.skillcapes.ScrollStore
import content.skill.slayer.SeedBoxInterface

/**
 * The familiar's inventory pane the academy client draws over 530's beast of burden window (671, the store side 665
 * beside it; the client's AcademyFamiliar): the bank's 1 / 5 / 10 / X / All for the left click ([VARP_QTY], kept in the
 * save), Deposit inventory, Take all (530's own button), and for a familiar ([EquipStats.INFO_BIT]) its name as the
 * title, how many items it can carry (the grid's rows and the bank-style count), its special move's scroll and Cast.
 * The Summoning cape's scroll store opens the same window and gets the same pane (the seed box has its own,
 * content.skill.slayer.SeedBoxInterface, and shares only the store side 665); clicks on the grids and Take all go to whichever
 * store is open ([route]), else to the beast of burden's plugin.
 */
object FamiliarPane {
    const val BOB = 671
    const val SIDE = 665
    const val QTY = 31 // 31..35: 1, 5, 10, X, All
    const val DEPOSIT = 36
    const val SPECIAL = 37
    const val NAME = 38
    const val SPECIAL_NAME = 39
    /** The beast's capacity (hidden text the client sizes the grid by) and its special move's scroll (an item). */
    const val CAPACITY = 40
    const val SCROLL = 41
    const val VARP_QTY = 3432
    /** 530's grid on 671, its take-all button, and the store side's grid. */
    const val GRID = 27
    const val TAKE_ALL = 29
    const val SIDE_GRID = 0

    /** 671 opened (any of its three uses): the pane, without the familiar's strip until [familiarOpened]. */
    @JvmStatic fun opened(player: Player) {
        EquipStats.handles(player, EquipStats.PANE_BIT)
        EquipStats.handles(player, EquipStats.INFO_BIT, false)
        setVarp(player, VARP_QTY, getVarp(player, VARP_QTY), true)
    }

    /** The beast of burden's own window opened: its name, capacity and special move on the strip. */
    @JvmStatic fun familiarOpened(player: Player, beast: BurdenBeast) {
        EquipStats.handles(player, EquipStats.INFO_BIT)
        sendString(player, beast.name, BOB, NAME)
        sendString(player, specialName(beast.pouchId), BOB, SPECIAL_NAME)
        sendString(player, beast.container.capacity().toString(), BOB, CAPACITY)
        SummoningScroll.forPouch(beast.pouchId)?.let { sendItemOnInterface(player, BOB, SCROLL, it.itemId) }
    }

    /** The special move's name, from its scroll's ("Winter storage scroll": "Winter storage"). */
    fun specialName(pouchId: Int): String {
        val scroll = SummoningScroll.forPouch(pouchId) ?: return ""
        return ItemDefinition.forId(scroll.itemId).name.removeSuffix(" scroll")
    }

    /** A click on one of the pane's own buttons; false if [button] isn't one. */
    @JvmStatic fun click(player: Player, button: Int): Boolean {
        when (button) {
            in QTY until QTY + 5 -> setVarp(player, VARP_QTY, button - QTY, true)
            DEPOSIT -> deposit(player)
            SPECIAL -> {
                val familiar = player.familiarManager.familiar
                if (player.familiarManager.hasFamiliar()) familiar.executeSpecialMove(FamiliarSpecial(player))
                else sendMessage(player, "You don't have a follower.")
            }
            else -> return false
        }
        return true
    }

    /** Deposit inventory: everything the open store or familiar takes. */
    fun deposit(player: Player) {
        when {
            ScrollStore.isOpen(player) -> ScrollStore.fill(player)
            else -> {
                val beast = player.familiarManager.familiar as? BurdenBeast ?: return
                for (item in player.inventory.toArray().filterNotNull().distinctBy { it.idHash }) { // each charge apart, as transfer moves them
                    val slot = player.inventory.getSlotHash(item)
                    beast.transfer(player.inventory.get(slot) ?: continue, player.inventory.getAmount(item.id), false)
                }
            }
        }
    }

    /**
     * A click on 530's grids or Take all: the scroll store's or the seed box's while one is open, else false for the
     * beast of burden's plugin. (Both stores registered 671 and 665 as a whole, so only one of them saw its clicks.)
     */
    @JvmStatic fun route(player: Player, iface: Int, opcode: Int, button: Int, slot: Int): Boolean = when {
        ScrollStore.isOpen(player) -> ScrollStore.click(player, iface, opcode, button, slot)
        SeedBoxInterface.isOpen(player) -> SeedBoxInterface.click(player, iface, opcode, button, slot)
        else -> false
    }
}
