package core.game.global.action

import core.game.event.ItemEquipEvent
import core.game.event.ItemUnequipEvent
import core.game.container.impl.EquipmentContainer
import content.item.BrawlingGlovesManager
import content.skill.slayer.SlayerEquipmentFlags
import core.api.playAudio
import core.game.node.Node
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.audio.Audio
import core.plugin.Plugin
import core.game.interaction.InteractionListener
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.system.config.ItemConfigParser
import org.rs09.consts.Sounds

/**
 * Represents the equipment equipping handler plugin.
 * @author Ceikry
 * @author Woah
 */
class EquipHandler : InteractionListener {

    override fun defineListeners() {
        on(IntType.ITEM, "equip", "wield", "wear") { player, node ->
            handleEquip(player, node)
            return@on true
        }
    }

    fun handleEquip(player: Player, node: Node) {
        if (content.quest.coldwar.PenguinSuit.blocked(player)) return // academy: Cold War: a penguin has no hands
        if (content.area.tutisland.TutorialStage.equipLocked(player)) { // academy: Tutorial Island teaches it at the dagger
            player.packetDispatch.sendMessage("You'll be told how to equip items later.")
            return
        }
        val item = node.asItem()
        val itemEquipmentSlot = item.definition.getConfiguration<Int>(ItemConfigParser.EQUIP_SLOT, -1)

        if (content.minigame.duel.DuelArea.refusesWearing(player, item)) return // academy: from the pack or the Equipment Stats screen

        val currentEquippedItem = player.equipment[itemEquipmentSlot]
        if (item == null || currentEquippedItem == item || item.name.toLowerCase().contains("goblin mail")) {
            return
        }

        if(currentEquippedItem != null){
            if(!InteractionListeners.run(currentEquippedItem.id, player, currentEquippedItem, false)){
                return
            }
        }

        val equipStateListener = item.definition.getConfiguration<Plugin<Any>>("equipment", null)
        if (equipStateListener != null) {
            val bool = equipStateListener.fireEvent("equip", player, item)
            if (bool != true) {
                return
            }
        }
        if (!InteractionListeners.run(node.id, player, item, true)) {
            return
        }

        val lock = player.locks.equipmentLock
        if (lock != null && lock.isLocked) {
            if (lock.message != null) {
                player.packetDispatch.sendMessage(lock.message)
            }
            return
        }

        val wasAutocasting = player.properties.autocastSpell != null // academy: before the swap: wielding the autocast staff again restores its spell (WeaponInterface), which is no reason to ask for a new one
        if (player.equipment.add(item, item.slot, true, true)) {
            //check if a brawling glove is being equipped and register it
            if (item.id in 13845..13857) {
                player.debug("Registering gloves... ID: " + item.id)
                BrawlingGlovesManager.getInstance(player).registerGlove(item.id)
            }

            player.dialogueInterpreter.close()

            playAudio(player, item.definition.getConfiguration(ItemConfigParser.EQUIP_AUDIO, Sounds.EQUIP_FUN_2238))

            if (wasAutocasting && player.properties.autocastSpell != null) { // academy: wasAutocasting

                if (itemEquipmentSlot == EquipmentContainer.SLOT_WEAPON) {
                    player.properties.autocastSpell = null
                    val wif = player.getExtension<WeaponInterface>(WeaponInterface::class.java)
                    wif.selectAutoSpell(-1, true, true)
                    wif.openAutocastSelect()
                }
            }

            if (SlayerEquipmentFlags.isSlayerEq(item.id)) {
                SlayerEquipmentFlags.updateFlags(player)
            }

            player.dispatch(ItemEquipEvent(item.id, item.slot))
        }
    }

    companion object {
        /**
         * Unequips an item.
         * @param player the player.
         * @param slot the slot.
         * @param itemId the item id.
         */
        @JvmStatic
        fun unequip(player: Player, slot: Int, itemId: Int) {
            if (slot < 0 || slot > 13) {
                return
            }
            val item = player.equipment[slot]?.takeIf { it.id == itemId } ?: return // academy: the item clicked, by its own rules
            val lock = player.locks.equipmentLock
            if (lock != null && lock.isLocked) {
                if (lock.message != null) {
                    player.packetDispatch.sendMessage(lock.message)
                }
                return
            }
            if (slot == EquipmentContainer.SLOT_WEAPON) {
                player.packetDispatch.sendString("", 92, 0)
            }
            val maximumAdd = player.inventory.getMaximumAdd(item)
            if (maximumAdd < item.amount) {
                player.packetDispatch.sendMessage("Not enough free space in your inventory.")
                return
            }
            val plugin = item.definition.getConfiguration<Plugin<Any>>("equipment", null)
            if (plugin != null) {
                if (!(plugin.fireEvent("unequip", player, item) as Boolean)) {
                    return
                }
            }
            if (!InteractionListeners.run(itemId, player, item, false)) {
                return
            }
            if (player.equipment.remove(item)) {
                playAudio(player, item.definition.getConfiguration(ItemConfigParser.EQUIP_AUDIO, Sounds.EQUIP_FUN_2238))
                player.dialogueInterpreter.close()
                player.inventory.add(item)

                player.dispatch(ItemUnequipEvent(itemId, slot))
            }

            if (SlayerEquipmentFlags.isSlayerEq(item.id)) {
                SlayerEquipmentFlags.updateFlags(player)
            }
        }
    }
}
