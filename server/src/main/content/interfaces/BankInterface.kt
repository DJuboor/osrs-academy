package content.interfaces

import content.npc.BankHelpDialogue
import content.system.groupironman.GroupStorage
import core.ServerConstants
import core.api.*
import core.game.component.Component
import core.game.container.Container
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Allows the user to interact with the Bank Interface.
 *
 * @author vddCore
 */
class BankInterface : InterfaceListener {
    companion object {
        private const val MAIN_BUTTON_CLOSE = 10
        private const val MAIN_BUTTON_INSERT_MODE = 14
        private const val MAIN_BUTTON_NOTE_MODE = 16
        private const val MAIN_BUTTON_BOB_DEPOSIT = 18
        private const val MAIN_BUTTON_SEARCH_BANK = 20
        private const val MAIN_BUTTON_HELP = 23

        private const val MENU_ELEMENT = 73
        private const val OP_AMOUNT_ONE = 155
        private const val OP_AMOUNT_FIVE = 196
        private const val OP_AMOUNT_TEN = 124
        private const val OP_AMOUNT_LAST_X = 199
        private const val OP_AMOUNT_X = 234
        private const val OP_AMOUNT_ALL = 168
        private const val OP_AMOUNT_ALL_BUT_ONE = 166
        private const val OP_EXAMINE = 9

        private const val BANK_TAB_1 = 41
        private const val BANK_TAB_2 = 39
        private const val BANK_TAB_3 = 37
        private const val BANK_TAB_4 = 35
        private const val BANK_TAB_5 = 33
        private const val BANK_TAB_6 = 31
        private const val BANK_TAB_7 = 29
        private const val BANK_TAB_8 = 27
        private const val BANK_TAB_9 = 25

        private val BANK_TABS = intArrayOf(
            BANK_TAB_1, BANK_TAB_2, BANK_TAB_3,
            BANK_TAB_4, BANK_TAB_5, BANK_TAB_6,
            BANK_TAB_7, BANK_TAB_8, BANK_TAB_9
        )

        private const val OP_BANKED_HERBLORE = 234
        private const val OP_SET_TAB = 155
        private const val OP_COLLAPSE_TAB = 196 // on View all, which has no collapse, the academy client's "New items here"
        private const val OP_NEW_ITEMS_HERE = 124 // academy: the third op the academy client adds to the tabs
        private const val OP_CHANGE_ICON = 199 // academy: the fourth, on tabs 1-8 (BankTabIcons)

        private const val THRESHOLD_TO_DISPLAY_EXACT_QUANTITY_ON_EXAMINE = 100000

        // academy: the OSRS button bar the academy client adds to 762 (the client's AcademyBank): its components' ids and the varps
        // it reads. The quantity mode picks the bank's left click in the client; the world only keeps it.
        private const val ACADEMY_BUTTON_QTY_1 = 103 // 103..107: 1, 5, 10, X, All
        private const val ACADEMY_BUTTON_QTY_X = 106
        private const val ACADEMY_BUTTON_QTY_ALL = 107
        private const val ACADEMY_BUTTON_PLACEHOLDERS = 108
        private const val ACADEMY_BUTTON_DEPOSIT_INV = 109
        private const val ACADEMY_BUTTON_DEPOSIT_WORN = 110
        const val ACADEMY_VARP_QTY = 3400
        const val ACADEMY_VARP_PLACEHOLDERS = 3401
        const val ACADEMY_VARP_BAR = 3402 // 1: this world handles the bar; a client shows it only then
        const val ACADEMY_ATTR_QTY = "/save:academy:bank-qty"
        const val ACADEMY_ATTR_PLACEHOLDERS = "/save:academy:bank-placeholders"
    }

    private fun onBankInterfaceOpen(player: Player, component: Component): Boolean {
        val settings = IfaceSettingsBuilder()
            .enableAllOptions()
            .enableSlotSwitch()
            .setInterfaceEventsDepth(2)
            .build()

        player.packetDispatch.sendIfaceSettings(
            settings,
            73,
            Components.BANK_V2_MAIN_762,
            0,
            ServerConstants.BANK_SIZE
        )

        resetSearch(player)
        sendLabVarps(player) // academy
        content.interfaces.BankWorn.opened(player) // academy: OSRS's worn items panel
        content.interfaces.BankPresets.opened(player) // academy: the preset tabs
        content.interfaces.PotionStore.opened(player) // academy: OSRS's potion storage
        GroupStorage.opened(player) // academy: a Group Iron Man's chip to the group's storage
        content.interfaces.banksort.BankSetupScreen.opened(player) // academy: how the bank is sorted, and no setup screen over it
        return false
    }

    // academy: the bar's selected states
    private fun sendLabVarps(player: Player) {
        setVarp(player, ACADEMY_VARP_QTY, getAttribute(player, ACADEMY_ATTR_QTY, 0))
        setVarp(player, ACADEMY_VARP_PLACEHOLDERS, if (getAttribute(player, ACADEMY_ATTR_PLACEHOLDERS, false)) 1 else 0)
        setVarp(player, ACADEMY_VARP_BAR, 1)
        player.bank.sendNewItemsTab()
    }

    // academy: the bar's buttons
    private fun handleLabButton(player: Player, buttonID: Int, opcode: Int) {
        when (buttonID) {
            ACADEMY_BUTTON_QTY_X ->
                if (opcode == OP_AMOUNT_FIVE) { // the second op: Set custom quantity, which X then withdraws and deposits
                    sendInputDialogue(player, true, "Enter amount:") { value ->
                        val amount = (value as? Int) ?: value.toString().toIntOrNull() ?: return@sendInputDialogue
                        if (amount > 0) player.bank.updateLastAmountX(amount)
                        setAttribute(player, ACADEMY_ATTR_QTY, ACADEMY_BUTTON_QTY_X - ACADEMY_BUTTON_QTY_1)
                        sendLabVarps(player)
                    }
                    return
                } else setAttribute(player, ACADEMY_ATTR_QTY, buttonID - ACADEMY_BUTTON_QTY_1)
            in ACADEMY_BUTTON_QTY_1..ACADEMY_BUTTON_QTY_ALL -> setAttribute(player, ACADEMY_ATTR_QTY, buttonID - ACADEMY_BUTTON_QTY_1)
            ACADEMY_BUTTON_PLACEHOLDERS ->
                if (opcode == OP_AMOUNT_FIVE) { // the second op: Release all placeholders
                    val n = player.bank.releasePlaceholders()
                    sendMessage(player, if (n == 0) "You have no placeholders to release." else "Released $n placeholder${if (n == 1) "" else "s"}.")
                } else setAttribute(player, ACADEMY_ATTR_PLACEHOLDERS, !getAttribute(player, ACADEMY_ATTR_PLACEHOLDERS, false))
            ACADEMY_BUTTON_DEPOSIT_INV ->
                if (player.inventory.isEmpty) sendMessage(player, "You have nothing in your inventory that you can deposit.")
                else dumpContainer(player, player.inventory)
            ACADEMY_BUTTON_DEPOSIT_WORN ->
                if (player.equipment.isEmpty) sendMessage(player, "You have no equipment that you can deposit.")
                else dumpContainer(player, player.equipment)
        }
        sendLabVarps(player)
    }

    private fun handleTabInteraction(player: Player, component: Component, opcode: Int, buttonID: Int, slot: Int, itemID: Int): Boolean {
        resetSearch(player)
        val clickedTabIndex = -((buttonID - 41) / 2)

        when (opcode) {
            OP_SET_TAB -> {
                PotionStore.closeView(player)
                if (player.bank.tabIndex != clickedTabIndex) {
                    player.bank.tabIndex = clickedTabIndex
                }
            }

            OP_COLLAPSE_TAB -> {
                if (clickedTabIndex == 0) player.bank.setNewItemsTab(0) else player.bank.collapseTab(clickedTabIndex)
            }

            OP_NEW_ITEMS_HERE -> player.bank.setNewItemsTab(clickedTabIndex)

            OP_BANKED_HERBLORE -> if (clickedTabIndex == 0) BankedHerblore.open(player)
            OP_CHANGE_ICON -> BankTabIcons.open(player, clickedTabIndex)
        }

        return true
    }

    private fun handleBankMenu(player: Player, component: Component, opcode: Int, buttonID: Int, slot: Int, itemID: Int): Boolean {
        val item = player.bank.get(slot)
            ?: return true // academy: a search stays on through withdrawals and deposits, as OSRS's does

        if (PotionStore.bankClick(player, slot, opcode)) return true // academy: a potion kind's linked slot withdraws from the potion storage
        // academy: a placeholder's menu is Release (the client puts it where "Withdraw-All but one" was) and Examine
        if (item.amount == 0 && opcode != OP_EXAMINE) {
            if (opcode == OP_AMOUNT_ALL_BUT_ONE) player.bank.releasePlaceholder(slot)
            return true
        }
        when (opcode) {
            OP_AMOUNT_ONE -> player.bank.takeItem(slot, 1)
            OP_AMOUNT_FIVE -> player.bank.takeItem(slot, 5)
            OP_AMOUNT_TEN -> player.bank.takeItem(slot, 10)
            OP_AMOUNT_LAST_X -> player.bank.takeItem(slot, player.bank.lastAmountX)
            OP_AMOUNT_X -> BankUtils.transferX(player, slot, true)
            OP_AMOUNT_ALL -> player.bank.takeItem(slot, player.bank.getAmount(item))
            OP_AMOUNT_ALL_BUT_ONE -> player.bank.takeItem(slot, player.bank.getAmount(item) - 1)
            OP_EXAMINE -> {
                var examineText = item.definition.examine
                val id = item.definition.id
                val bank = player.bank
                if (isCoinOverrideNeeded(id, bank)) {
                    examineText = "" + bank.getAmount(id) + " x " + item.definition.name + "."
                }
                sendMessage(player, examineText)
            }
            else -> player.debug("Unknown bank menu opcode $opcode")
        }

        return true
    }

    // academy: the group storage's side of the window (GroupStorage): its withdrawals, and the bar's buttons that act on it
    private fun handleGroupClick(player: Player, opcode: Int, buttonID: Int, slot: Int, itemID: Int): Boolean {
        when (buttonID) {
            MENU_ELEMENT -> {
                val item = GroupStorage.get(player, slot) ?: return true
                when (opcode) {
                    OP_AMOUNT_ONE -> GroupStorage.withdraw(player, slot, item.id, 1)
                    OP_AMOUNT_FIVE -> GroupStorage.withdraw(player, slot, item.id, 5)
                    OP_AMOUNT_TEN -> GroupStorage.withdraw(player, slot, item.id, 10)
                    OP_AMOUNT_LAST_X -> GroupStorage.withdraw(player, slot, item.id, player.bank.lastAmountX)
                    OP_AMOUNT_X -> GroupStorage.transferX(player, slot, item.id, true)
                    OP_AMOUNT_ALL -> GroupStorage.withdraw(player, slot, item.id, item.amount)
                    OP_AMOUNT_ALL_BUT_ONE -> GroupStorage.withdraw(player, slot, item.id, item.amount - 1)
                    OP_EXAMINE -> sendMessage(player, item.definition.examine)
                }
            }
            ACADEMY_BUTTON_DEPOSIT_INV -> GroupStorage.depositAll(player, player.inventory)
            ACADEMY_BUTTON_DEPOSIT_WORN -> GroupStorage.depositAll(player, player.equipment)
            ACADEMY_BUTTON_PLACEHOLDERS, MAIN_BUTTON_BOB_DEPOSIT -> GroupStorage.ownBankOnly(player)
            in BANK_TABS -> {}
            else -> return false
        }
        return true
    }

    private fun handleInventoryMenu(player: Player, component: Component, opcode: Int, buttonID: Int, slot: Int, itemID: Int): Boolean {
        val item = player.inventory.get(slot)
            ?: return true
        if (GroupStorage.shown(player)) { // academy: deposits go to the group's storage
            when (opcode) {
                OP_AMOUNT_ONE -> GroupStorage.deposit(player, slot, 1)
                OP_AMOUNT_FIVE -> GroupStorage.deposit(player, slot, 5)
                OP_AMOUNT_TEN -> GroupStorage.deposit(player, slot, 10)
                OP_AMOUNT_LAST_X -> GroupStorage.deposit(player, slot, player.bank.lastAmountX)
                OP_AMOUNT_X -> GroupStorage.transferX(player, slot, item.id, false)
                OP_AMOUNT_ALL -> GroupStorage.deposit(player, slot, player.inventory.getAmount(item))
                OP_EXAMINE -> sendMessage(player, item.definition.examine)
            }
            return true
        }
        if (opcode != OP_EXAMINE && content.system.LootingBag.bankClicked(player, item)) return true // academy: a looting bag holding loot banks its contents; an empty one banks itself
        if (item.id == content.skill.runecrafting.UltraPouch.ID && (opcode == OP_AMOUNT_ONE || opcode == OP_AMOUNT_FIVE)) { // academy: the ultra pouch's Fill and Empty at a bank
            if (opcode == OP_AMOUNT_ONE) content.skill.runecrafting.UltraPouch.fillFromBank(player) else content.skill.runecrafting.UltraPouch.emptyToBank(player)
            return true
        }

        when (opcode) {
            OP_AMOUNT_ONE -> player.bank.addItem(slot, 1)
            OP_AMOUNT_FIVE -> player.bank.addItem(slot, 5)
            OP_AMOUNT_TEN -> player.bank.addItem(slot, 10)
            OP_AMOUNT_LAST_X -> player.bank.addItem(slot, player.bank.lastAmountX)
            OP_AMOUNT_X -> BankUtils.transferX(player, slot, false)
            OP_AMOUNT_ALL -> player.bank.addItem(slot, player.inventory.getAmount(item))
            OP_EXAMINE -> {
                var examineText = item.definition.examine
                val id = item.definition.id
                val inventory = player.inventory
                if (isCoinOverrideNeeded(id, inventory)) {
                    examineText = "" + inventory.getAmount(id) + " x " + item.definition.name + "."
                }
                sendMessage(player, examineText)
            }
            else -> player.debug("Unknown inventory menu opcode $opcode")
        }

        return true
    }

    override fun defineInterfaceListeners() {
        onOpen(Components.BANK_V2_MAIN_762, ::onBankInterfaceOpen)

        on(Components.BANK_V2_MAIN_762) { player, component, opcode, buttonID, slot, itemID ->
            if (buttonID == GroupStorage.CHIP) { GroupStorage.toggle(player); return@on true } // academy
            if (GroupStorage.shown(player) && handleGroupClick(player, opcode, buttonID, slot, itemID)) {
                sendLabVarps(player)
                return@on true
            }
            when (buttonID) {
                MAIN_BUTTON_HELP -> openDialogue(player, BankHelpDialogue())
                MAIN_BUTTON_BOB_DEPOSIT -> dumpBeastOfBurden(player) // OSRS's button: straight into the bank
                MAIN_BUTTON_INSERT_MODE -> player.bank.isInsertItems = !player.bank.isInsertItems
                MAIN_BUTTON_NOTE_MODE -> player.bank.isNoteItems = !player.bank.isNoteItems
                MAIN_BUTTON_SEARCH_BANK -> setAttribute(player, "search", true)
                in ACADEMY_BUTTON_QTY_1..ACADEMY_BUTTON_DEPOSIT_WORN -> handleLabButton(player, buttonID, opcode) // academy
                MENU_ELEMENT -> handleBankMenu(player, component, opcode, buttonID, slot, itemID)
                in BANK_TABS -> handleTabInteraction(player, component, opcode, buttonID, slot, itemID)
            }

            return@on true
        }

        on(Components.BANK_V2_HELP_767) { player, component, opcode, buttonID, slot, itemID ->
            when (buttonID) {
                MAIN_BUTTON_CLOSE -> openBankAccount(player)
            }

            return@on true
        }

        on(Components.BANK_V2_SIDE_763, ::handleInventoryMenu)
    }

    private fun isCoinOverrideNeeded(id: Int, container: Container): Boolean {
        val amount = container.getAmount(id)

        // Only COINS_995 are obtainable and bankable by player
        if (id == Items.COINS_995 && amount >= THRESHOLD_TO_DISPLAY_EXACT_QUANTITY_ON_EXAMINE) {
            return true
        }

        return false
    }

    private fun resetSearch (player: Player)
    {
        val lastTab = getAttribute(player, "bank:lasttab", 0)
        player.bank.tabIndex = lastTab
        setVarc(player, 190, 1) //re-enable "Search" right-click option on search button.
    }
}
