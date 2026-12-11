package content.minigame.clanwars

import core.api.InputType
import core.api.openDialogue
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.setInterfaceText
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.plugin.Initializable
import core.tools.END_DIALOGUE

/**
 * Calladin (8111) by the Challenge Hall: what Clan Wars is, the free-for-all portals, and the caller. The caller (the
 * 9 September 2008 update) is a name; during a war, every clan chat line from that person is copied onto the war's
 * heads-up display (overlay 265, its two message lines 15 and 16, the caller's name on 24, whose Set and Clear change
 * it mid-war). Dialogue from the transcript (archive/online/rs/npc-pages-smallgames), with the later "Friends Chat"
 * wording put back to the clan chat of 2009 and the exchange about that rename left out, as it did not exist then.
 */
@Initializable
class CalladinDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        openDialogue(player, CalladinDialogueFile(), npc)
        return true
    }

    override fun newInstance(player: Player?): DialoguePlugin = CalladinDialogue(player)
    override fun getIds(): IntArray = intArrayOf(CallerHud.CALLADIN)
}

class CalladinDialogueFile : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> npcl(FacialExpression.FRIENDLY, "Hiya. Do you want me to tell you about Clan Wars or do you want me to set your caller?").also { stage = 1 }
            1 -> options("Tell me about Clan Wars.", "What are the 'free-for-all' portals?", "What's a caller?", "I want to set my caller.", "No, I'm fine.").also { stage = 2 }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.ASKING, "Tell me about Clan Wars.").also { stage = 10 }
                2 -> playerl(FacialExpression.ASKING, "What are the 'free-for-all portals?").also { stage = 20 }
                3 -> playerl(FacialExpression.ASKING, "What's a caller?").also { stage = 30 }
                4 -> playerl(FacialExpression.NEUTRAL, "I want to set my caller.").also { stage = 40 }
                5 -> playerl(FacialExpression.NEUTRAL, "No, I'm fine.").also { stage = END_DIALOGUE }
            }
            10 -> npcl(FacialExpression.FRIENDLY, "Clans come here to fight each other, army against army, battling for supremacy in our arenas. If you rank in your clan chat as captain or higher, you may challenge a senior member of another clan to a war.").also { stage++ }
            11 -> npcl(FacialExpression.FRIENDLY, "The two of you must choose the rules for the war from the setup menu. When you're satisfied, choose 'Accept' and wait for your opponent to do the same.").also { stage++ }
            12 -> npcl(FacialExpression.FRIENDLY, "The two of you will immediately be taken to an arena, where the rest of your clan may join you via the portal at the southern end of this Challenge Hall.").also { stage++ }
            13 -> npcl(FacialExpression.FRIENDLY, "The two armies are initially separated by a barrier. After two minutes, the barrier will sink into the ground and the war begins. The winning clan will be chosen according to the rules that were set at the beginning.").also { stage++ }
            14 -> npcl(FacialExpression.FRIENDLY, "Remember: If you leave the arena or log out of there, it counts as a kill for the opposing team!").also { stage++ }
            15 -> playerl(FacialExpression.ASKING, "What happens if I die?").also { stage++ }
            16 -> npcl(FacialExpression.FRIENDLY, "If the rules state that items are dropped on death, you'll drop everything you're carrying. You won't be able to get it back. Alternatively, if the rules state that you can keep your items when you die, then you'll keep them.").also { stage++ }
            17 -> npcl(FacialExpression.FRIENDLY, "You'll respawn in a viewing area where you may watch the war. Depending on the rules, you may be allowed to re-enter the fight by passing through the portal at the southern end of this Challenge Hall. What can I do for you next?").also { stage = 1 }
            20 -> npcl(FacialExpression.FRIENDLY, "If you fancy a bit of casual mayhem, just wander through one of those portals. They lead to arenas where there are no teams or rules. You can fight how you like against anyone you meet, making your own entertainment.").also { stage++ }
            21 -> playerl(FacialExpression.ASKING, "What happens if I die?").also { stage++ }
            22 -> npcl(FacialExpression.FRIENDLY, "There are two portals... The western portal leads to an arena where you keep your items when you die. You can teleport out at any time.").also { stage++ }
            23 -> npcl(FacialExpression.FRIENDLY, "The eastern portal leads to an arena where you drop ALL your items on death, and you won't be able to get them back. You won't be allowed to teleport out of that arena. Anything else?").also { stage = 1 }
            30 -> npcl(FacialExpression.FRIENDLY, "During a war, you might need to listen for instructions from a senior member of your clan. Unfortunately, it can be a bit tricky to spot their chat in the middle of all the chaos.").also { stage++ }
            31 -> npcl(FacialExpression.FRIENDLY, "I can help you set that person as your caller. During the war, all the messages you receive from that person will be copied to your heads-up display.").also { stage++ }
            32 -> npcl(FacialExpression.FRIENDLY, "You can change your caller during the war by clicking on your heads-up display, but it's more convenient to do it here with me.").also { stage++ }
            33 -> npcl(FacialExpression.LAUGH, "Alternatively, you might find it useful to set someone in the enemy clan as your caller - heh heh heh. Anything else?").also { stage = 1 }
            40 -> { end(); CallerHud.ask(p) }
        }
    }
}

object CallerHud {
    const val CALLADIN = 8111
    const val ATTR = "/save:cw:caller"
    private const val OVERLAY = ClanWarsActivityPlugin.OVERLAY
    private const val LINE_1 = 15
    private const val LINE_2 = 16
    private const val NAME = 24

    fun caller(p: Player): String? = p.getAttribute<String>(ATTR, null)?.takeIf { it.isNotBlank() }

    fun ask(p: Player) {
        sendInputDialogue(p, InputType.STRING_SHORT, "Enter the name of your caller") { value ->
            val name = value.toString().trim().replace('_', ' ')
            if (name.isEmpty()) return@sendInputDialogue
            p.setAttribute(ATTR, name)
            sendMessage(p, "Your caller is now $name.")
            show(p)
        }
    }

    fun clear(p: Player) {
        p.removeAttribute(ATTR.removePrefix("/save:"))
        p.removeAttribute(ATTR)
        sendMessage(p, "You no longer have a caller.")
        show(p)
    }

    private fun inWar(p: Player) = p.zoneMonitor.zones.any { it.zone is ClanWarsActivityPlugin }

    /** The caller's name on the war overlay (called when the overlay opens, and when the caller changes). */
    @JvmStatic
    fun show(p: Player) {
        if (!inWar(p)) return
        setInterfaceText(p, caller(p) ?: "", OVERLAY, NAME)
    }

    /** One clan chat line on its way to [receiver]: from their caller, during a war, it goes on the overlay too. */
    @JvmStatic
    fun relay(receiver: Player, sender: Player, message: String) {
        val name = caller(receiver) ?: return
        if (!sender.username.equals(name.replace(' ', '_'), true) && !sender.username.equals(name, true)) return
        if (!inWar(receiver)) return
        val last = receiver.getAttribute("cw:caller-line", "")
        setInterfaceText(receiver, last, OVERLAY, LINE_1)
        val line = "${sender.username}: $message"
        setInterfaceText(receiver, line, OVERLAY, LINE_2)
        receiver.setAttribute("cw:caller-line", line)
    }
}

class CalladinListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        on(CallerHud.CALLADIN, IntType.NPC, "set-caller") { player, _ ->
            CallerHud.ask(player); true
        }
    }

    override fun defineInterfaceListeners() {
        // the overlay's caller box: Set (option 1) and Clear (option 2)
        on(ClanWarsActivityPlugin.OVERLAY) { player, _, opcode, buttonID, _, _ ->
            if (buttonID != 23 && buttonID != 24) return@on false
            if (opcode == 196) CallerHud.clear(player) else CallerHud.ask(player)
            true
        }
    }
}
