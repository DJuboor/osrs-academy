package content.quest.slugmenace

import core.game.dialogue.DialoguePlugin
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.plugin.Initializable

/**
 * Talk-to for the quest's NPCs no other dialogue plugin claims: Jorral (2932) and Jeb the boatman (4896, the form the
 * cache shows from stage 2 and on the platform once Holgart has told his story). Jorral's Making History talk, when
 * that quest is built, should call [SlugMenace.answer] first.
 */
@Initializable
class SlugMenaceTalk(player: Player? = null) : DialoguePlugin(player) {
    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        if (SlugMenace.answer(player!!, npc)) return true
        npc("Hello there.").also { stage = 99 }
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        end()
        return true
    }

    override fun newInstance(player: Player?): DialoguePlugin = SlugMenaceTalk(player)

    override fun getIds(): IntArray = intArrayOf(SlugMenace.JORRAL, SlugMenace.JEB)
}
