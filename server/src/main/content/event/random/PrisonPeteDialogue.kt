package content.event.random

import core.ServerConstants
import core.api.*
import core.game.dialogue.*
import core.game.node.entity.player.Player
import core.plugin.Initializable
import org.rs09.consts.Items
import org.rs09.consts.NPCs

@Initializable
class PrisonPeteDialogue (player: Player? = null) : DialoguePlugin(player) {
    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        openDialogue(player, PrisonPeteDialogueFile(), npc)
        return true
    }
    override fun newInstance(player: Player): DialoguePlugin {
        return PrisonPeteDialogue(player)
    }
    override fun getIds(): IntArray {
        return intArrayOf(NPCs.PRISON_PETE_3118)
    }
}

class PrisonPeteDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(NPCs.PRISON_PETE_3118)

        exec { player, npc ->
            if (getAttribute(player, PrisonPeteListeners.attributeTimesUnlocked, 0) >= 3) {
                loadLabel(player, "alreadyFinishedEvent")
            } else if (PrisonPeteListeners.served(player)) {
                loadLabel(player, "served")
            } else {
                loadLabel(player, "notFinishedEvent")
            }
        }

        label("notFinishedEvent") {
            exec { player, npc ->
                if (inInventory(player, Items.PRISON_KEY_6966)) {
                    loadLabel(player, "hasKey")
                } else {
                    loadLabel(player, "noKey")
                }
            }
        }

        label("hasKey") {
            npc(FacialExpression.FRIENDLY, "Ooh, thanks! I'll see if it's the right one...")
            exec { player, npc ->
                removeItem(player, Items.PRISON_KEY_6966)
                // Do animation here later.
            }
            exec { player, npc ->
                val poppedBalloon = getAttribute(player, PrisonPeteListeners.attributePoppedBalloonIndex, 0)
                val correctBalloon = getAttribute(player, PrisonPeteListeners.attributeCurrentBalloonIndex, 0)
                if (poppedBalloon != 0 && poppedBalloon == correctBalloon) {
                    setAttribute(player, PrisonPeteListeners.attributeTimesUnlocked, getAttribute(player, PrisonPeteListeners.attributeTimesUnlocked, 0) + 1)
                    setAttribute(player, PrisonPeteListeners.attributeCurrentBalloonIndex, 0)
                    if (getAttribute(player, PrisonPeteListeners.attributeTimesUnlocked, 0) >= 3) {
                        loadLabel(player, "successPoppedAndFinish")
                    } else {
                        loadLabel(player, "successPopped")
                    }
                } else {
                    loadLabel(player, "failedPopped")
                }
            }

            label("successPoppedAndFinish") {
                npc(FacialExpression.FRIENDLY, "You did it, you got all the keys right!", "Thank you! You're my friend FOREVER!")
                player(FacialExpression.FRIENDLY, "Let's get out of here before the cat notices.")
            }

            label("successPopped") {
                npc(FacialExpression.FRIENDLY, "Hooray, you got the right one! Now pull the lever again", "and let's get the next portal unlocked.")
            }
            label("successPoppedNew") { // unreached: a later version, kept for reference
                npc(FacialExpression.FRIENDLY, "Hooray, you got the right one! Now pull the lever again", "and let's get the next lock unlocked.")
            }

            label("failedPopped") {
                npc(FacialExpression.SAD, "Aww, that was the wrong key! You must have popped", "the wrong sort of animal. Try the big lever again; it'll", "tell you which animal to pop.")
            }
        }

        label("noKey") {
            options(
                DialogueOption("WhatIsThisPlace", "What is this place?", skipPlayer=true),
                DialogueOption("HowDoIGetOutOfHereNew", "How do I get out of here?", skipPlayer=true),
                title = "What would you like to say?")

            label("WhatIsThisPlace") {
                player(ChatAnim.THINKING,"What is this place?")
                npc(ChatAnim.SAD, "Don't you remember? This is Scape2009's prison.", "Evil Bob caught you and brought you here.")
                player(ChatAnim.ANGRY, "What gives him the right to lock me up?", "I demand to see a lawyer! I know my rights!")
                npc(ChatAnim.SAD, "Evil Bob doesn't care about people's rights.", "He's cruel and utterly merciless. He's a cat.")
                goto("HowDoIGetOutOfHereNew") // Continues on to either old or new. Has always been the same either way.
            }

            label("HowDoIGetOutOfHereOld") { // unreached: the barriers' version, before the locked door this prison has
                player(ChatAnim.THINKING, "How do I get out of here?")
                npc(FacialExpression.SAD, "Some of these balloon animals have keys in them, and if", "you pull the big lever it tells you which shape animal", "contains the correct key, but I can never find it.")
                npc(FacialExpression.SAD, "Bring me any keys you get and", "I'll try them on the doors.")
            }

            // The locked door with 3 padlocks (March 2009, the door this prison has) and its 15-minute sentence.
            label("HowDoIGetOutOfHereNew") {
                player(ChatAnim.ANGRY, "How do I get out of here?", "I can't be held captive by a cat!")
                npc(ChatAnim.SAD, "Some of these balloon animals have keys in them, and if", "you pull the big lever it tells you which shape animal", "contains the correct key, but I can never find it.")
                npc(ChatAnim.SAD, "You need to pull the lever to find out which shape", "animal contains the key, then pop that sort of animal to", "get the key.")
                npc(ChatAnim.SAD, "Bring me any keys you get and", "I'll try them on the door.") // "on the door." for 2009 and later
                player(FacialExpression.THINKING,"What happens if I get it wrong?")
                // the minutes count down: Pete says what is left of the sentence
                manual { player, npc -> player.dialogueInterpreter.sendDialogues(npc, FacialExpression.SAD, *PrisonPeteListeners.sentenceLines(player)) }
            }
        }


        // the sentence served (SFiAALVHrR8): the door lets the player walk out, without Pete's reward
        label("served") {
            npc(FacialExpression.SAD, "You've served your sentence, so you can walk out now.", "Lucky you!")
            player(FacialExpression.THINKING, "Aren't you coming?")
            npc(FacialExpression.SAD, "No, I've got a life sentence. Maybe if you'd been able", "to get the door open for yourself I could have escaped", "with you.")
            player(FacialExpression.SAD, "I'm sorry.")
            npc(FacialExpression.SAD, "Oh, don't worry. Someone always rescues me", "eventually. Then Evil Bob drags me back again. It's", "been going on for ages. Now, you'd better get out", "before you're arrested for loitering.")
        }

        label("alreadyFinishedEvent") {
            // Authentic http://youtu.be/laJIqvdRGms
            npc(ChatAnim.FRIENDLY, "Come on, we should leave before Evil Bob comes back!", "You go first, I'll follow along.")
            line("Click on the locked door to get out.") // Inauthentic. I've added this because the map looks different.
        }

    }
}

class PrisonPeteIntroDialogueFile  : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(NPCs.PRISON_PETE_3118)

        // the intro of the locked door's prison, with its sentence (this prison's door is the March 2009 one)
        exec { player, _ -> loadLabel(player, "IntroNew") }

        // qqncnqOc_MA vboAHsKG3ZE After 2007 but before 2009 IntroOld too
        label("IntroOld") // unreached: an older version, kept for reference
        player(FacialExpression.AMAZED, "What on ${ServerConstants.SERVER_NAME} just happened?")
        npc(FacialExpression.SAD, "This isn't ${ServerConstants.SERVER_NAME} anymore, this is Scape2009.", "So, you've been captured, too?")
        player(FacialExpression.THINKING, "Captured?")
        npc(FacialExpression.SAD, "Yes, Evil Bob captured me and stuck me in this prison.")
        player(FacialExpression.ANGRY, "How do I get out of here?", "I can't be held captive by a cat!")
        npc(FacialExpression.SAD, "Some of these balloon animals have keys in them, and if", "you pull the big lever it tells you which shape animal", "contains the correct key, but I can never find it.")
        npc(FacialExpression.SAD, "You need to pull the lever to find out which shape", "animal contains the key, then pop that sort of animal to", "get the key.")
        npc(FacialExpression.SAD, "Bring me any keys you get and", "I'll try them on the doors.")
        // (the barriers' version told of a 24-hour sentence here; the locked door's is IntroNew's 15 minutes)

        // Unused. r9Qoo_lAeJM Before 2007
        label("IntroVeryOld") // unreached: an older version, kept for reference
        player(FacialExpression.AMAZED, "What on ${ServerConstants.SERVER_NAME} just happened?")
        npc(FacialExpression.SAD, "This isn't ${ServerConstants.SERVER_NAME} anymore, this is Scape2009.", "So, you've been captured, too?")
        player(FacialExpression.THINKING, "Captured?")
        npc(FacialExpression.SAD, "Yes, Evil Bob captured me and stuck me in this prison.")
        player(FacialExpression.ANGRY, "I can't be held captive by a cat!", "There must be a way out.")
        npc(FacialExpression.SAD, "Some of these balloon animals have keys in them, and if", "you pull the big lever it tells you which shape animal", "contains the correct key, but I can never find it.")
        player(FacialExpression.ANGRY, "Hah! I'm sure I can do it!")
        npc(FacialExpression.SAD, "Bring me any keys you get and", "I'll try them on the doors.")

        // Unused. After 2009, Here for authenticity recording.
        label("IntroNew")
        player(FacialExpression.AMAZED, "What on ${ServerConstants.SERVER_NAME} just happened?")
        npc(FacialExpression.SAD, "This isn't ${ServerConstants.SERVER_NAME} anymore, this is Scape2009.", "So, you've been captured, too?")
        player(FacialExpression.THINKING, "Captured?")
        npc(FacialExpression.SAD, "Yes, Evil Bob captured me and stuck me in this prison.")
        player(FacialExpression.ANGRY, "How do I get out of here?", "I can't be held captive by a cat!")
        npc(FacialExpression.SAD, "Some of these balloon animals have keys in them, and if you pull the big lever it tells you which shape animal contains the correct key, but I can never find it.")
        npc(FacialExpression.SAD, "You need to pull the lever to find out which shape animal contains the key, then pop that sort of animal to get the key.")
        npc(FacialExpression.SAD, "Bring me any keys you get and", "I'll try them on the door.") // Note difference in door/doors
        player(FacialExpression.THINKING,"What happens if I get it wrong?")
        manual { player, npc -> player.dialogueInterpreter.sendDialogues(npc, FacialExpression.SAD, *PrisonPeteListeners.sentenceLines(player)) }

    }
}


// Old verison (locked door 26188 "The door's securely locked.") that is now used for the exit.
//        label("oldlockeddoor")
//        npc(FacialExpression.ANGRY, "Oi! we'll be using the exit that's over here.") // authentic