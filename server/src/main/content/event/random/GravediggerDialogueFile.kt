package content.event.random

import content.event.random.returnPlayer
import core.api.*
import core.game.dialogue.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Components
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

/** Had to override the rubbish NPCTalkListener shitshow. **/
// Please note: this was done only because Leo shares the same NPC as the one who kidnaps you.
class LeoDialogue : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(NPCs.LEO_3508), IntType.NPC, "talk-to") { player, node ->
            if (getAttribute<String?>(player, content.event.random.RandomEventInstance.MANDATORY, null) != null) {
                DialogueLabeller.open(player, GravediggerDialogueFile(), node.asNpc())
            } else {
                sendMessage(player, "They aren't interested in talking to you.")
            }
            return@on true
        }
    }
}
class GravediggerDialogueFile : DialogueLabeller() {

    // https://www.youtube.com/watch?v=ueYla6_99uQ
    override fun addConversation() {
        assignToIds(NPCs.LEO_3508)
        exec { player, npc ->
            if(getAttribute(player, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_NOT_FIRST_CHAT, false)) {
                val right = getAttribute(player, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_SOLUTION, intArrayOf(1,1,1,1,1)).contentEquals(
                        getAttribute(player, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_CURRENT, intArrayOf(2,2,2,2,2)))
                val peered = getAttribute(player, PEERED, false)
                removeAttribute(player, PEERED)
                loadLabel(player, (if (right) "passed" else "failed") + (if (peered) "-verdict" else ""))
            } else {
                // This is authentic even if you went ahead to finish the graves, you always need a first chat.
                loadLabel(player, "firstchat")
            }
        }
        // This was after Feb 2009, I'm placing it here, because I know someone would think, hey I saw this in OSRS and its authentic when its not.
//        npc("I'm so sorry to drag you away like that, but I need", "your help.")
//        player(FacialExpression.THINKING,"What do you want?")
//        npc(FacialExpression.SAD,"I've put the wrong coffins into these graves.")
//        npc("I need you to pick up the coffins and put them in the", "right graves.")
//        npc(FacialExpression.FRIENDLY,"If you need to free up some space in your inventory,", "just store things in the mausoleum and I'll take them to", "the bank for you.")
//        player(FacialExpression.THINKING,"Okay, I'll get right on it.")

        // https://www.youtube.com/watch?v=qlLr8jSuzn8 Note that the option to skip was given in Feb 2009

        // Since we are in Jan 2009
        // https://www.youtube.com/watch?v=Ef8KkUfq2tg
        // https://www.youtube.com/watch?v=STsaIKFy9tQ
        // https://www.youtube.com/watch?v=uPKaH7yg4To Failure has no option to skip.
        // https://www.youtube.com/watch?v=HFGQANkVTS0 Talking after doing the grave stuff, which is funny.
        // https://www.youtube.com/watch?v=qwtydMtwNKc You can now use the Zombie Dance emote!
        label("firstchat") {
            npc("You have to help me dig these graves ${player!!.username}, I", "don't know who else to turn to!")
            player(FacialExpression.THINKING,"What do you mean?")
            npc(FacialExpression.SAD,"I've put the wrong coffins into these graves.")
            npc("I saw you burying bones and it struck me that you", "seemed to know what you were doing.")
            npc("I need you to pick up the coffins and put them in the", "right graves.")
            npc("If you need to free up some space in your inventory", "then just store things in the mausoleum and I'll take ", "them to the bank for you.")
            npc("I have a reward for you if you get it right.")
            player(FacialExpression.THINKING,"Okay, I'll get right on it.")
            exec { player, npc ->
                setAttribute(player, GravediggerListeners.GRAVEDIGGER_ATTRIBUTE_NOT_FIRST_CHAT, true)

                setInterfaceText(player, "<col=8A0808>You need to;", Components.MESSAGESCROLL_220, 4)
                setInterfaceText(player, "<col=8A0808>Pick up the coffins.", Components.MESSAGESCROLL_220, 5)
                setInterfaceText(player, "<col=8A0808>Check the body inside.", Components.MESSAGESCROLL_220, 6)
                setInterfaceText(player, "<col=8A0808>Find out where they need to be buried.", Components.MESSAGESCROLL_220, 7)
                setInterfaceText(player, "<col=8A0808>Put all five coffins in the correct graves.", Components.MESSAGESCROLL_220, 8)
                setInterfaceText(player, "<col=8A0808>Then talk to Leo to get a reward.", Components.MESSAGESCROLL_220, 9)
                setInterfaceText(player, "<col=8A0808>You can store items in the mausoleum if you need more", Components.MESSAGESCROLL_220, 10)
                setInterfaceText(player, "<col=8A0808>inventory space.", Components.MESSAGESCROLL_220, 11)
                openInterface(player, Components.MESSAGESCROLL_220)
            }
        }


        label("passed") {
            // After Feb 2009 FacialExpression.HAPPY "How am I getting on?"
            player(FacialExpression.HAPPY,"There, finished!")
            npc(FacialExpression.HAPPY,"Ok, let's have a look.")
            exec { player, npc -> peer(player, npc) }
        }

        label("passed-verdict") {
            npc(FacialExpression.HAPPY,"Here, I'll take you back to where I found you, and give", "you your reward.")
            exec { player, _ ->
                lock(player, 6)
                sendGraphics(Graphics(1576, 0, 0), player.location)
                animate(player,8939)
                playAudio(player, Sounds.TELEPORT_ALL_200)
                queueScript(player, 3, QueueStrength.SOFT) {
                    returnPlayer(player)
                    sendGraphics(Graphics(1577, 0, 0), player.location)
                    animate(player, 8941)
                    GravediggerNPC.reward(player)
                    return@queueScript stopExecuting(player)
                }
            }
        }

        label("failed") {
            // After Feb 2009 FacialExpression.HAPPY "How am I getting on?"
            player(FacialExpression.HAPPY,"There, finished!")
            npc(FacialExpression.HAPPY,"Ok, let's have a look.")
            exec { player, npc -> peer(player, npc) }
        }

        label("failed-verdict") {
            npc(FacialExpression.SUSPICIOUS,"Well, that's a good attempt, but it's just not right.")
            npc(FacialExpression.HAPPY,"Try looking in the coffin to get a better idea of who is", "in them, and then read the gravestones to find who", "needs to be in there.")
            player("All right, I'll give it another shot.")
            npc("Don't forget to store any items that you don't need in", "the mausoleum. I'll take them to the bank while you", "work.")
        }
    }

    /** "Leo peers at the graves." Three ticks later he gives his verdict (the dialogue reopens on it). */
    private fun peer(player: core.game.node.entity.player.Player, leo: core.game.node.entity.npc.NPC) {
        sendMessage(player, "Leo peers at the graves.")
        lock(player, 3)
        closeDialogue(player)
        queueScript(player, 3, QueueStrength.SOFT) {
            setAttribute(player, PEERED, true)
            core.api.openDialogue(player, GravediggerDialogueFile(), leo)
            return@queueScript stopExecuting(player)
        }
    }

    companion object {
        const val PEERED = "gravedigger:peered"
    }
}
