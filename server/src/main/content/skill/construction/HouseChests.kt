package content.skill.construction

import content.skill.construction.HouseManager
import core.api.addDialogueAction
import core.api.addItem
import core.api.amountInInventory
import core.api.inInventory
import core.api.removeItem
import core.api.replaceScenery
import core.api.sendDialogueOptions
import core.api.sendInputDialogue
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.repository.Repository
import org.rs09.consts.Items

/**
 * The house's coin chests (2009 pages). The treasure room's chest holds a sum of coins the owner puts in, and anyone
 * may open it once the room's guardian is down and take the lot. The chests hold OSRS's sums (10,000, 20,000, 50,000
 * and 75,000) but the magic chest, which holds 1,000,000 (OSRS's holds 100,000). The games room's prize chest
 * holds coins too (oak 500, mahogany 1,500; teak between), and opens to a prize key, which a game's winner gets while it
 * holds coins (the game book).
 * The owner opens either to put coins in or take them out. The sums are the owner's, saved with him.
 */
object HouseChests {
    const val TREASURE = "/save:academy:poh-treasure"
    const val PRIZES = "/save:academy:poh-prizes"

    /** Treasure room chests (the built "Open" id; the opened "Search" id is one more) and their capacities. */
    @JvmField val TREASURE_CAP = mapOf(13283 to 10_000, 13285 to 20_000, 13287 to 50_000, 13289 to 75_000, 13291 to 1_000_000)
    @JvmField val PRIZE_CAP = mapOf(13385 to 500, 13387 to 1_000, 13389 to 1_500)

    fun owner(house: HouseManager): Player? = Repository.players.firstOrNull { it.houseManager === house }

    @JvmStatic fun stored(owner: Player, key: String): Int = owner.getAttribute(key, 0)

    @JvmStatic fun deposit(owner: Player, key: String, cap: Int, amount: Int): Int {
        val room = cap - stored(owner, key)
        val n = minOf(amount, room, amountInInventory(owner, Items.COINS_995))
        if (n <= 0) {
            sendMessage(owner, if (room <= 0) "The chest is full." else "You have no coins to put in.")
            return 0
        }
        if (!removeItem(owner, Item(Items.COINS_995, n))) return 0
        owner.setAttribute(key, stored(owner, key) + n)
        platform.live.EconomyWatch.passed(owner, Items.COINS_995, -n.toLong())
        sendMessage(owner, "You put $n coins in the chest. It holds ${stored(owner, key)} of $cap.")
        return n
    }

    @JvmStatic fun withdraw(owner: Player, key: String, amount: Int, to: Player = owner): Int {
        val n = minOf(amount, stored(owner, key))
        if (n <= 0) {
            sendMessage(to, "The chest is empty.")
            return 0
        }
        if (!addItem(to, Items.COINS_995, n)) {
            sendMessage(to, "You don't have room for the coins.")
            return 0
        }
        owner.setAttribute(key, stored(owner, key) - n)
        platform.live.EconomyWatch.passed(to, Items.COINS_995, n.toLong())
        sendMessage(to, "You take $n coins from the chest.")
        return n
    }

    fun ownerMenu(owner: Player, key: String, cap: Int) {
        sendDialogueOptions(owner, "The chest holds ${stored(owner, key)} coins (up to $cap).", "Put coins in", "Take coins out", "Cancel")
        addDialogueAction(owner) { p, button ->
            when (button) {
                2 -> sendInputDialogue(p, true, "How many coins?") { v -> deposit(p, key, cap, (v as? Int) ?: v.toString().toIntOrNull() ?: 0) }
                3 -> sendInputDialogue(p, true, "How many coins?") { v -> withdraw(p, key, (v as? Int) ?: v.toString().toIntOrNull() ?: 0) }
            }
        }
    }

    /** A guest opening the treasure chest: refused while the guardian stands. True if it opened. */
    @JvmStatic fun openTreasure(guest: Player, house: HouseManager, chest: Scenery): Boolean {
        if (!HouseGuards.guardianDown(house)) {
            sendMessage(guest, "The guardian won't let you near the chest.")
            return false
        }
        replaceScenery(chest, chest.id + 1, 50)
        sendMessage(guest, "You open the chest.")
        return true
    }

    /** A guest searching the opened treasure chest: the owner's coins are his. */
    @JvmStatic fun loot(guest: Player, house: HouseManager): Int {
        val owner = owner(house) ?: return 0
        return withdraw(owner, TREASURE, Int.MAX_VALUE, guest)
    }
}

class HouseChestListener : InteractionListener {
    override fun defineListeners() {
        on(HouseChests.TREASURE_CAP.keys.toIntArray(), IntType.SCENERY, "open") { player, node ->
            val house = Poh.houseAt(player) ?: return@on true
            if (Poh.isOwner(player, house)) HouseChests.ownerMenu(player, HouseChests.TREASURE, HouseChests.TREASURE_CAP.getValue(node.id))
            else HouseChests.openTreasure(player, house, node as Scenery)
            true
        }
        on(HouseChests.TREASURE_CAP.keys.map { it + 1 }.toIntArray(), IntType.SCENERY, "search") { player, _ ->
            val house = Poh.houseAt(player) ?: return@on true
            if (Poh.isOwner(player, house)) sendMessage(player, "It's your own treasure.") else HouseChests.loot(player, house)
            true
        }
        on(HouseChests.PRIZE_CAP.keys.toIntArray(), IntType.SCENERY, "open") { player, node ->
            val house = Poh.houseAt(player) ?: return@on true
            val owner = HouseChests.owner(house) ?: return@on true
            when {
                Poh.isOwner(player, house) -> HouseChests.ownerMenu(player, HouseChests.PRIZES, HouseChests.PRIZE_CAP.getValue(node.id))
                !inInventory(player, GamesRoom.PRIZE_KEY) -> sendMessage(player, "The chest is locked. Win a game here for a prize key.")
                // the key is used only when coins come out: an empty chest (or no room for them) leaves it with him
                HouseChests.withdraw(owner, HouseChests.PRIZES, Int.MAX_VALUE, player) > 0 -> removeItem(player, Item(GamesRoom.PRIZE_KEY))
                else -> sendMessage(player, "You keep your prize key.")
            }
            true
        }
    }
}
