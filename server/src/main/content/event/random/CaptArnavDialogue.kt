package content.event.random

import content.event.random.QuizMasterDialogueFile
import core.api.addItemOrDrop
import core.game.component.Component
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.system.timer.impl.AntiMacro

class CaptArnavDialogue : DialogueLabeller() {
    override fun addConversation() {
        // This is during the time when you would get this random only while farming.
        npc(ChatAnim.FRIENDLY, "Ah, hello there, @g[laddie,lassie]! Did ye know that your little", "farmin' patch there is the exact spot where I once", "buried an old treasure chest of mine.")
        // This is when that restriction of getting it during farming was removed.
        //npc(ChatAnim.FRIENDLY, "Ah, hello there, @g[laddie,lassie]!", "I've just dug up an old treasure chest of mine.")
        npc(ChatAnim.FRIENDLY, "Problem is, these old hands o'mine aren't as useful as", "they used t'be, and the lock on that chest is a little bit", "too fiddly for ol' Cap'n Arnav. Could you help me out?")
        player("Yes, I'll help you unlock your chest.")
        npc("There are three columns. What you need to do for me", "is to match up each picture with the word underneath", "the column, and then unlock the chest. Well - good luck", "to you, matey.")
        //npc("There are three columns. What you need to do for me", "is to match up each picture with the word underneath", "the column, and then unlock the chest.")
        exec { player, _ ->
            player.interfaceManager.open(Component(CaptArnavInterface.CHEST_SLOTS_INTERFACE))
        }
    }
}

// This is if you want more than 1 try
class CaptArnavTryAgainDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Arrr! That be nowhere near close! Did ye not listen the first time around?")
        player("Sorry, I must have misunderstood your instructions. Could I hear them again please?")
        npc("Right, right. What you need to do is click on the arrows to roll the cylinders round to the different items.")
        npc("When the items in the middle row all match the words written under the column then you'll have solved the lock.")
        npc("Is that a little clearer?")
        player("Certainly. Let me try again.")
        exec { player, _ ->
            player.interfaceManager.open(Component(CaptArnavInterface.CHEST_SLOTS_INTERFACE))
        }
    }
}

// This is the Island version // http://youtu.be/SmxUapOiOVo
class CaptArnavIslandTryAgainDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Arrr! That be nowhere near close!")
        player("Sorry, I must have misunderstood your instructions.", "Could I hear them again please?")
        npc("Right, right. What you need to do is click on the", "arrows until the items in the middle row all match the", "words written at the sides. Then click on the Unlock", "button.")
        player("Okay, Let me try again.")
        npc("Ye can have another 4 tries.") // Change the 4 to some number.
        exec { player, _ ->
            player.interfaceManager.open(Component(CaptArnavInterface.CHEST_SLOTS_INTERFACE))
        }
    }
}

//https://www.youtube.com/watch?v=yY3HXn-k8bU (If you click on the portal to leave when you haven't finished.)
// Ahoy, playername, I haven't finished with you yet!

// https://www.youtube.com/watch?v=TxxGFQ8pTvw (If you click on other things other than the portal.)
// ChatAnim.FRIENDLY Just hop through the portal when ye feel like leaving.

// Instead, I'm lazy, so players only have one try like the sandwich lady..
class CaptArnavFailDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            AntiMacro.terminateEventNpc(player)
            player.setAttribute("random:pause", false) // Unpause the random event npc ticks left
        }
        npc(ChatAnim.ANGRY, "Arrr! I'd better find someone else.")
        exec { player, _ ->
            AntiMacro.terminateEventNpc(player)
            player.setAttribute("random:pause", false) // Unpause the random event npc ticks left
        }
    }
}

class CaptArnavPassDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            addItemOrDrop(player, CaptArnavInterface.rollReward().roll()[0].id)
            AntiMacro.terminateEventNpc(player)
            player.setAttribute("random:pause", false) // Unpause the random event npc ticks left
        }
        npc(ChatAnim.FRIENDLY, "Ah, well done matey, that's the right combination. Here, have a little somethin' for helpin' me out.")
    }
}