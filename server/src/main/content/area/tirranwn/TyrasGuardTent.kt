package content.area.tirranwn

import content.quest.regicide.Regicide
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.plugin.Initializable
import org.rs09.consts.NPCs

/**
 * @author qmqz
 */

@Initializable
class TyrasGuardTent(player: Player? = null) : DialoguePlugin(player){

    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        if (args.size > 1) {   // Regicide: trying the tent flap
            if (Regicide.stage(player) >= Regicide.TYRAS_DEAD) npc(FacialExpression.ANGRY, "You cannot enter! This is now General Hining's pavilion. Since the king's death he has held us together.").also { stage = 10 }
            else npc(FacialExpression.ANGRY, "You cannot enter! This is the king's pavilion, and the king will see no one.").also { stage = 99 }
            return true
        }
        player(FacialExpression.FRIENDLY,"Hello").also { stage = 0 }
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when(stage){
            0 -> npcl(FacialExpression.NEUTRAL,"Sorry, can't stop to talk. You should go to General Hining if you need something.").also { stage = 99 }

            10 -> player(FacialExpression.ASKING, "You're not going home to Ardougne then?").also { stage++ }
            11 -> npcl(FacialExpression.SAD, "I wish I could. Just to see my wife, but if we don't stop the evil here, it will be too late!").also { stage++ }
            12 -> player(FacialExpression.HALF_ASKING, "Evil?").also { stage++ }
            13 -> npcl(FacialExpression.WORRIED, "Soon Zamorak's fury will be released upon us.").also { stage = 99 }

            99 -> end()
        }
        return true
    }

    override fun newInstance(player: Player?): DialoguePlugin {
        return TyrasGuardTent(player)
    }

    override fun getIds(): IntArray {
        return intArrayOf(NPCs.TYRAS_GUARD_1206)
    }
}
