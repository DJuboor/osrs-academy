package content.area.dorgeshuun

import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Bartak's workshop in the south of Dorgesh-Kaan: his tools are not for lending (his OSRS transcript), and wire can be
 * stolen off the wire machine from level 44 Thieving for 22 experience, at 5 damage and a stun for each slip (the RuneScape
 * wiki's Wire machine). How often a hand slips is ours.
 */
class BartakWorkshop : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(23042, 23043, 23045), IntType.SCENERY, "take") { player, _ ->
            DialogueLabeller.open(player, ToolsDialogue(), NPC(NPCs.BARTAK_5778))
            return@on true
        }
        on(22730, IntType.SCENERY, "grab") { player, _ -> grab(player); return@on true }
    }

    companion object {
        /** The percentage of grabs that come away with wire at [level]: half at 44, all but a few at 99. */
        fun chance(level: Int) = (50 + (level - 44) * 45 / 55).coerceAtMost(95)

        fun grab(player: Player) {
            if (getDynLevel(player, Skills.THIEVING) < 44) { sendMessage(player, "You need a Thieving level of 44 to steal from the machine."); return }
            if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return }
            lock(player, 2)
            animate(player, Animation(832))
            if (RandomFunction.random(100) < chance(getDynLevel(player, Skills.THIEVING))) {
                addItem(player, Items.CAVE_GOBLIN_WIRE_10981)
                rewardXP(player, Skills.THIEVING, 22.0)
                sendMessage(player, "You grab some wire from the machine.")
            } else {
                sendMessage(player, "The machine catches your hand!")
                impact(player, 5)
                stun(player, content.skill.thieving.ThiefStun.ticks(4, 7))
            }
        }
    }
}

class ToolsDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_DISTRESSED, "What do you think you're doing?")
        player(ChatAnim.HALF_GUILTY, "Um...may I use your tools?")
        npc(ChatAnim.OLD_DISTRESSED, "Oh, no, no!")
        npc(ChatAnim.OLD_DISTRESSED, "Those are highly technical tools. They're not like the tools you use on the surface.")
        npc(ChatAnim.OLD_DISTRESSED, "What if you hurt yourself with them? I could be held responsible!")
        npc(ChatAnim.OLD_DISTRESSED, "No, I think it's best if I don't let anyone use the tools.")
        player("Oh well.")
    }
}
