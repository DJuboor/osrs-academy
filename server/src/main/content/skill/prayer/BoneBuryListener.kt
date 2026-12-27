package content.skill.prayer

import content.quest.barbariantraining.BarbarianTraining
import core.api.*
import core.game.event.BoneBuryEvent
import core.game.interaction.Clocks
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Animations
import org.rs09.consts.Sounds

class BoneBuryListener : InteractionListener {
    override fun defineListeners() {

        /*
         * Handles the bury options for bones in Bones.kt
         */
        on(Bones.array, IntType.ITEM, "bury") { player, node ->
            val bones = Bones.forId(node.id) ?: return@on true
            if (!clockReady(player, Clocks.SKILLING)) return@on true
            if (!inInventory(player, node.id)) return@on true

            stopWalk(player)
            // academy: it holds the player's feet, not their clicks: a monster clicked while they dig is run to once they are done
            player.locks.lockMovement(2)
            delayClock(player, Clocks.SKILLING, 2)
            sendMessage(player, "You dig a hole in the ground.")
            animate(player, Animations.HUMAN_BURYING_BONES_827)
            playAudioNearby(player, Sounds.BONES_DOWN_2738)

            // A strong queue is required in the event a player moves immediately after clicking the bones
            queueScript(player, 1, QueueStrength.STRONG) {
                if (removeBones(player, node.asItem())) {
                    sendMessage(player, "You bury the bones.")
                    val bonusCharges = getAttribute(player, BarbarianTraining.attributePyrePrayerBonus, 0)
                    val xp = if (bonusCharges > 0) {
                        setAttribute(player, BarbarianTraining.attributePyrePrayerBonus, bonusCharges - 1)
                        bones.experience * 4.0
                    } else {
                        bones.experience
                    }
                    rewardXP(player, Skills.PRAYER, xp)
                    player.dispatch(BoneBuryEvent(bones.itemId))
                    content.minigame.dungeoneering.RewardEffects.buried(player, bones.itemId) // academy: the Dungeoneering bone necklaces
                }
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // academy: accursed ashes (the fungal magi's drop, ported from 699), scattered for 12.5 Prayer XP as December 2011's wiki has it
        on(ACCURSED_ASHES, IntType.ITEM, "scatter") { player, node ->
            if (!clockReady(player, Clocks.SKILLING) || !inInventory(player, node.id)) return@on true
            lock(player, 2)
            delayClock(player, Clocks.SKILLING, 2)
            animate(player, Animations.HUMAN_BURYING_BONES_827)
            if (removeBones(player, node.asItem())) {
                sendMessage(player, "You scatter the ashes.")
                rewardXP(player, Skills.PRAYER, ACCURSED_ASHES_XP)
            }
            return@on true
        }
    }

    companion object {
        const val ACCURSED_ASHES = 21000
        const val ACCURSED_ASHES_XP = 12.5
    }

    private fun removeBones(player: Player, item: Item): Boolean {
        if (player.inventory.get(item.slot) != item) return false // academy: dropped or moved while they dug: what lies there now stays
        val removedBones = replaceSlot(player, item.slot, Item())
        return removedBones == item && removedBones.slot == item.slot
    }
}