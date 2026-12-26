package content.interfaces

import content.interfaces.banksort.BankSetupScreen
import content.system.groupironman.GroupStorage
import core.game.interaction.InterfaceListener

/** The clicks on what the academy client adds to 762 (the worn items panel, Sort and its setup screen, the preset tabs; the own bank's alone while the group storage is shown) and 671, and the pane's routing of 671's and 665's own grids. */
class Listeners : InterfaceListener {
    override fun defineInterfaceListeners() {
        for (button in listOf(BankWorn.TOGGLE) + (BankWorn.SLOT until BankWorn.SLOT + 14)) {
            on(BankWorn.BANK, button) { player, _, opcode, b, _, _ -> BankWorn.click(player, b, opcode) }
        }
        for (button in listOf(BankSort.BUTTON) + BankSetupScreen.BUTTONS) {
            on(BankSort.BANK, button) { player, _, opcode, b, slot, _ -> if (!GroupStorage.ownBankOnly(player)) BankSetupScreen.click(player, b, opcode, slot); true }
        }
        for (button in listOf(PotionStore.TOGGLE, PotionStore.VIALS, PotionStore.STORE) + (PotionStore.CELL until PotionStore.CELL + PotionStore.CELLS) + (PotionStore.HEART until PotionStore.HEART + PotionStore.CELLS)) {
            on(PotionStore.BANK, button) { player, _, opcode, b, _, _ -> GroupStorage.ownBankOnly(player) || PotionStore.click(player, b, opcode) }
        }
        for (button in (BankPresets.TAB until BankPresets.TAB + BankPresets.COUNT) + listOf(BankPresets.PICK, BankPresets.PICK_CANCEL) + (BankPresets.PREVIEW_LOAD..BankPresets.PREVIEW_FAMILIAR)) {
            on(BankPresets.BANK, button) { player, _, opcode, b, slot, _ -> GroupStorage.ownBankOnly(player) || BankPresets.click(player, b, opcode, slot) }
        }
        onOpen(FamiliarPane.BOB) { player, _ -> FamiliarPane.opened(player); true }
        for (button in FamiliarPane.QTY..FamiliarPane.SPECIAL) {
            on(FamiliarPane.BOB, button) { player, _, _, b, _, _ -> FamiliarPane.click(player, b) }
        }
        for (button in listOf(FamiliarPane.GRID, FamiliarPane.TAKE_ALL)) {
            on(FamiliarPane.BOB, button) { player, _, opcode, b, slot, _ -> FamiliarPane.route(player, FamiliarPane.BOB, opcode, b, slot) }
        }
        on(FamiliarPane.SIDE, FamiliarPane.SIDE_GRID) { player, _, opcode, b, slot, _ -> FamiliarPane.route(player, FamiliarPane.SIDE, opcode, b, slot) }
    }
}
