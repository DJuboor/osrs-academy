package content.event.random

import core.api.*
import core.api.utils.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 *  Chest slot interface for capt arnav random
 *
 *  Note: the videos you see have bowl, but the interface has a necklace in it.
 *  Videos are kinda rare on it, so unless you'd argue for the bowl, I'll replace it in.
 *         // ???? bowl
 *         // 7751 bar
 *         // 7753 ring
 *         // 7752 coins
 */
class CaptArnavInterface  : InterfaceListener {

    companion object {
        const val CHEST_SLOTS_INTERFACE = 185
        const val ARNAV_ATTRIBUTE_SLOT_ANS = "captarnav:slot-ans"
        const val ARNAV_ATTRIBUTE_SLOT_STATE = "captarnav:slot-state"

        private val SLOT_ITEMS = arrayOf(7750, 7751, 7753, 7752)
        private val SLOT_ITEM_NAMES = arrayOf("NECKLACE", "BAR", "RING", "COINS")

        public fun rollReward() : WeightBasedTable {
            val tableRoll = WeightBasedTable.create(
                WeightedItem(Items.GOLD_NECKLACE_1654, 1, 1, 1.0, false),
                WeightedItem(Items.GOLD_RING_1635, 1, 1, 1.0, false),
                WeightedItem(Items.GOLD_BAR_2357, 1, 1, 1.0, false),
                WeightedItem(Items.COINS_995,80,80,1.1),
                WeightedItem(Items.COINS_995,160,160,1.1),
                WeightedItem(Items.COINS_995,320,320,1.1),
                WeightedItem(Items.COINS_995,480,480,1.1),
                WeightedItem(Items.COINS_995,640,640,1.1),
            )
            return tableRoll
        }

        private fun cycle(player: Player, column: Int, direction: Int) {
            val slotState = player.getAttribute(ARNAV_ATTRIBUTE_SLOT_STATE, intArrayOf(0, 1, 2))
            slotState[column] = (slotState[column] + direction + SLOT_ITEMS.size) % SLOT_ITEMS.size
            player.setAttribute(ARNAV_ATTRIBUTE_SLOT_STATE, slotState)
            updateDisplay(player, slotState)
        }

        private fun getSlotItem(col: Int, offset: Int, choices: IntArray): Int {
            return SLOT_ITEMS[(choices[col] + offset + SLOT_ITEMS.size) % SLOT_ITEMS.size]
        }

        private fun updateDisplay(player: Player, slotState: IntArray) {
            // Col 1
            player.packetDispatch.sendModelOnInterface(getSlotItem(0, -1, slotState), 185, 6, 0)
            player.packetDispatch.sendModelOnInterface(getSlotItem(0, 0, slotState), 185, 9, 0)
            player.packetDispatch.sendModelOnInterface(getSlotItem(0, 1, slotState), 185, 12, 0)
            // Col 2
            player.packetDispatch.sendModelOnInterface(getSlotItem(1, -1, slotState), 185, 7, 0)
            player.packetDispatch.sendModelOnInterface(getSlotItem(1, 0, slotState), 185, 10, 0)
            player.packetDispatch.sendModelOnInterface(getSlotItem(1, 1, slotState), 185, 13, 0)
            // Col 3
            player.packetDispatch.sendModelOnInterface(getSlotItem(2, -1, slotState), 185, 8, 0)
            player.packetDispatch.sendModelOnInterface(getSlotItem(2, 0, slotState), 185, 11, 0)
            player.packetDispatch.sendModelOnInterface(getSlotItem(2, 1, slotState), 185, 14, 0)
        }
    }


    override fun defineInterfaceListeners() {
        on(CHEST_SLOTS_INTERFACE){player, _, _, buttonID, _, _ ->
            when(buttonID) {
                18 -> {
                    player.interfaceManager.close()
                    val slotState = player.getAttribute(ARNAV_ATTRIBUTE_SLOT_STATE, intArrayOf(0, 1, 2))
                    val slotAns = player.getAttribute(ARNAV_ATTRIBUTE_SLOT_ANS, intArrayOf(0, 1, 2))
                    if (slotState.contentEquals(slotAns)) {
                        openDialogue(player, CaptArnavPassDialogue(), NPC(NPCs.CAPT_ARNAV_2308))
                    } else {
                        openDialogue(player, CaptArnavFailDialogue(), NPC(NPCs.CAPT_ARNAV_2308))
                    }
//            player.dialogueInterpreter.open(CaptArnavDialogue(), event)
                } // Unlock
                19 -> cycle(player, 0, 1) // 1 Up
                20 -> cycle(player, 1, 1) // 2 Up
                21 -> cycle(player, 2, 1) // 3 Up
                22 -> cycle(player, 0, -1) // 1 Down
                23 -> cycle(player, 1, -1) // 2 Down
                24 -> cycle(player, 2, -1) // 3 Down
                else -> {}
            }
            return@on true
        }

        onOpen(CHEST_SLOTS_INTERFACE){ player, _ ->
            val arrayAns = IntArray(3) { (0 until 3).random() }
            setAttribute(player, ARNAV_ATTRIBUTE_SLOT_ANS, arrayAns)
            val arrayStart = IntArray(3) { (0 until 3).random() }
            setAttribute(player, ARNAV_ATTRIBUTE_SLOT_STATE, arrayStart)
            // Randomly choose "BAR", "RING", "COINS", "NECKLACE" to match
            setInterfaceText(player, SLOT_ITEM_NAMES[arrayAns[0]], 185, 15)
            setInterfaceText(player, SLOT_ITEM_NAMES[arrayAns[1]], 185, 16)
            setInterfaceText(player, SLOT_ITEM_NAMES[arrayAns[2]], 185, 17)
            updateDisplay(player, arrayStart)
            // Move camera
            return@onOpen true
        }
    }
}
