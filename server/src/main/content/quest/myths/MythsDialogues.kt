package content.quest.myths

import content.data.Quests
import content.quest.myths.MythsOfTheWhiteLands.Companion.ARRIVED
import content.quest.myths.MythsOfTheWhiteLands.Companion.ATTR_DONE_AT
import content.quest.myths.MythsOfTheWhiteLands.Companion.ATTR_PAID
import content.quest.myths.MythsOfTheWhiteLands.Companion.ATTR_TRUTH
import content.quest.myths.MythsOfTheWhiteLands.Companion.COMPLETE
import content.quest.myths.MythsOfTheWhiteLands.Companion.ENCHANTED
import content.quest.myths.MythsOfTheWhiteLands.Companion.ENCHANTED_STONES
import content.quest.myths.MythsOfTheWhiteLands.Companion.GOT_STONES
import content.quest.myths.MythsOfTheWhiteLands.Companion.STARTED
import content.quest.myths.MythsOfTheWhiteLands.Companion.STONES
import content.quest.myths.MythsOfTheWhiteLands.Companion.paintingsSeen
import content.quest.myths.MythsOfTheWhiteLands.Companion.setStage
import content.quest.myths.MythsOfTheWhiteLands.Companion.stage
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Explorer Jack's side of the quest. His own dialogue (the Lumbridge Achievement Diary) hands over here first; the
 * "Tasks" choice hands back to it. Lines are the transcript's.
 */
object MythsJack {
    /** True once the player has collected the 5,000 coins or may: after a logout since the quest, as the wiki says. */
    fun paymentReady(player: Player): Boolean {
        val done = getAttribute(player, ATTR_DONE_AT, 0L)
        return done > 0L && (player.details.lastLogin > done || platform.clock.GameClock.wallMillis() - done > 30 * 60_000L) // academy: game clock
    }
}

class MythsJackDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (stage(player) == 0) "intro" else "back") }

        label("intro")
            npc("Aha, you're back. Do you have a query about the Tasks in the Lumbridge set? Or, perhaps I know of a quest that might interest you.")
            options(
                DialogueOption("quest", "You mentioned a quest?"),
                DialogueOption("diary", "I have a query about the Tasks.", skipPlayer = true))

        label("quest")
            npc("Ah, spiffing. I can see the exploring fibre in you!")
            player("Er...")
            npc("Oh, that exploring flame in your eyes! Just like me in my young days - eager to discover and take on new challenges, eh?")
            player("Um... so you're going to give me a quest?")
            npc("A quest? But indeed! A tale of riches is what you need, what?")
            player("Is it?")
            npc("Yes, and I have just the thing. A snow imp wandered through my door one day and I, curious about foreign lands, as every good explorer should be, asked him for tales of his homeland.")
            player("And?")
            npc("What a tale! He told me of priceless riches and knowledge hidden in the frozen caves of the Land of Snow; he also mentioned dark sleek stones protected by a fearsome creature. Apparently they are very precious, and would make a fine addition to any explorer's collection. So, what do you say, chum? Will you get those precious stones for me?")
            options(
                DialogueOption("accept", "Yes.", skipPlayer = true),
                DialogueOption("decline", "No.", skipPlayer = true),
                title = "Start the Myths of the White Lands quest?")

        label("decline")
            npc("Oh, don't underestimate yourself. Do come back if you change your mind, eh?")
            goto("end")

        label("accept")
            exec { player, _ -> if (stage(player) == 0) player.questRepository.getQuest(Quests.MYTHS_OF_THE_WHITE_LANDS).start(player) }
            npc("Splendid! Now, do you have any questions?")
            goto("questions")

        label("questions")
            options(
                DialogueOption("how", "How do I get to the Land of Snow?"),
                DialogueOption("rewards", "Are there any rewards?"),
                DialogueOption("true", "How do you know the imp's tale is true?"),
                DialogueOption("end", "Actually, never mind."))

        label("how")
            npc("Ah, a good question indeed! I have an acquaintance who now lives in the Wizards' Tower. He's called Isidor. He'll take you there as long as you give him the teleport phrase, but you'll have to remind him everytime. The poor chap has a memory like a sieve! That's what you get for experimenting with magic all day, eh?")
            player("What teleport phrase?")
            npc("Oh, yes, of course. \"Ectosum glissendo\". That's what the snow imp said.")
            goto("questions")

        label("rewards")
            npc("Yes, indeed. I have a whole pile of old lamps I got from a certain Ali. I can probably give you one if you're into antiques.")
            player("Is that all? For stones so precious?")
            npc("We'll see, once I see how valuable they are - if you do manage to find them.")
            goto("questions")

        label("true")
            npc("Ah, I could see the truthfulness in his eyes - plus he explained how to get to the place. If the place exists, so must the riches. Could it have been greed in his eyes? Well, if it was greed, then those riches are definitely valuable. Bring them back, eh?")
            goto("questions")

        label("back")
            npc("Aha, you're back. How can I help you?")
            options(
                DialogueOption("myths", "About Myths of the White Lands...", skipPlayer = true),
                DialogueOption("diary", "About the Tasks...", skipPlayer = true))

        label("myths")
            exec { player, _ ->
                val s = stage(player)
                loadLabel(player, when {
                    s >= COMPLETE -> if (getAttribute(player, ATTR_PAID, false)) "after" else if (MythsJack.paymentReady(player)) "paid" else "waiting"
                    s == ENCHANTED && inInventory(player, ENCHANTED_STONES) -> "finish"
                    else -> "progress"
                })
            }

        label("progress")
            npc("Aha! Welcome back. Have you found the stones?")
            exec { player, _ -> loadLabel(player, if (stage(player) >= GOT_STONES) "lost" else "notyet") }
        label("notyet")
            player("Not yet.")
            npc("Splendid! Now, do you have any questions?")
            goto("questions")
        label("lost")
            player("Not with me.")
            goto("end")

        label("finish")
            npc("Aha! Welcome back. Have you found the stones?")
            player("I have indeed! Look at them!")
            npc("They look fascinating! They're very cold, too.")
            options(
                DialogueOption("truth", "Tell the truth about what the stones are.", skipPlayer = true),
                DialogueOption("prank", "Carry on with the imps' prank.", skipPlayer = true))

        label("truth")
            player("That's because they're still frozen. When exiting the cave with them, I met some of the snow imps. They told me what the stones really are.")
            npc("Oh! What's that?")
            player("Yeti dung. The imps were playing a prank on you. Apparently, once thawed, these things smell horrendously.")
            npc("I'm flabbergasted. Why would they do such a thing?")
            player("They consider you greedy, nosy and annoying, and thought you needed a good lesson.")
            npc("Haha! I suppose it's true! Thanks for the heads-up, chum. I'll see what I can do with these things. Here, have this old lamp. The dung may still be valuable. I'll investigate!")
            player("Glad to see you're taking it lightly.")
            exec { player, _ -> setAttribute(player, ATTR_TRUTH, true); complete(player) }
            goto("end")

        label("prank")
            npc("Oh! Flabbergasting!")
            player("I just remembered, I must be off. I'm late for a...very important event. Somewhere else. Did you mention a reward?")
            npc("Yes, indeed! Please take this old lamp. I'll study the stones and, if they are valuable, I might have more rewards for you!")
            exec { player, _ -> complete(player) }
            goto("end")

        label("waiting")
            exec { player, _ -> loadLabel(player, if (getAttribute(player, ATTR_TRUTH, false)) "waiting-dung" else "waiting-stones") }
        label("waiting-stones")
            npc("Eh, I haven't made any progress with the stones. Please come back later.")
            goto("end")
        label("waiting-dung")
            npc("Eh, I haven't made any progress with the dung. Please come back later.")
            goto("end")

        label("paid")
            exec { player, _ -> loadLabel(player, if (getAttribute(player, ATTR_TRUTH, false)) "paid-dung" else "paid-stones") }
        label("paid-stones")
            npc("Eh, I've got good news! While you were gone, I managed to sell the stones to a wandering witch for a goodly sum! She said it was a key ingredient in some very advanced ancient potions.")
            goto("paid-coins")
        label("paid-dung")
            npc("Eh, I've got good news! While you were gone, I managed to sell the dung to a wandering witch for a goodly sum! She said it was a key ingredient in some very advanced ancient potions.")
            goto("paid-coins")
        label("paid-coins")
            player("Really?")
            exec { player, _ ->
                if (!getAttribute(player, ATTR_PAID, false)) {
                    setAttribute(player, ATTR_PAID, true)
                    platform.market.CoinFlow.pay(player, "quests", 5000)
                }
            }
            npc("Yes indeed! I've kept some of the money for you. There you go.")
            player("Thank you.")
            goto("end")

        label("after")
            npc("I've been to that ice cave the snow imp mentioned. Sliding is great fun! You should go back there sometime.")
            npc("Oh, and I made a fascinating discovery! In some places, there are paintings on the walls that appear to have been made by a primitive civilisation!")
            exec { player, _ -> loadLabel(player, if (paintingsSeen(player) == 3) "one-left" else "end") }
        label("one-left")
            player("I know the ones you mean. They're how I figured out how to defeat the yeti. I also found some more in other rooms.")
            npc("From the sound of it, there's just one you haven't seen.")
            goto("end")

        label("diary")
            // hand back to Jack's own Achievement Diary dialogue, at its menu (a manual stage, so the labeller does
            // not close the menu the plugin just opened)
            manual { player, _ ->
                val plugin = dialoguePlugin
                if (plugin != null) { returnAtStage(-1); plugin.handle(0, 0) } else player.dialogueInterpreter.close()
                null
            }

        label("end")
    }

    private fun complete(player: Player) {
        if (stage(player) >= COMPLETE || !removeItem(player, ENCHANTED_STONES)) return
        finishQuest(player, Quests.MYTHS_OF_THE_WHITE_LANDS)
    }
}

class IsidorDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Oh, hello there! Can I do anything for you?")
        options(
            DialogueOption("what", "What do you do?"),
            DialogueOption("phrase", "I'm a friend of Explorer Jack and need teleporting.",
                spokenText = "I'm a friend of Explorer Jack and need teleporting somewhere. The phrase is 'Ectosum glissendo'. Could you help me, please?") { player, _ -> stage(player) >= STARTED },
            DialogueOption("end", "Never mind."))

        label("what")
            npc("I'm a wizard, obviously. I work on portals and teleportation.")
            options(
                DialogueOption("anywhere", "Can you teleport me anywhere?"),
                DialogueOption("end", "Never mind."))
        label("anywhere")
            npc("In theory I could, if I had a precise means of fixing the destination - a teleport phrase, for example. Right now I'm working on something else, though.")
            goto("end")

        label("phrase")
            npc("Oh, very well then! Here you go... Ectossum glissendo!")
            exec { player, npc ->
                if (inInventory(player, STONES)) { sendMessage(player, "The stones are too cold to teleport with."); return@exec }
                face(npc, player)
                if (teleport(player, LandOfSnow.ARRIVAL, TeleportManager.TeleportType.NORMAL)) {
                    if (stage(player) in STARTED until ARRIVED) setStage(player, ARRIVED)
                }
            }

        label("end")
    }
}

/** Benny, Marius and Marvin outside the cave. Lines are the transcript's. */
class SnowImpsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (stage(player) == GOT_STONES && inInventory(player, STONES)) (if (player.isMale) "he" else "she") else "done") }
        label("he")
            npc(ChatAnim.NEUTRAL, NPCs.BENNY_8514, "Hey, guys, there he is!")
            goto("prank")
        label("she")
            npc(ChatAnim.NEUTRAL, NPCs.BENNY_8514, "Hey, guys, there she is!")
            goto("prank")
        label("prank")
            npc(ChatAnim.NEUTRAL, NPCs.MARIUS_8513, "Yer right! What's that in yer bag?")
            npc(ChatAnim.NEUTRAL, NPCs.MARVIN_8512, "I know!")
            player("What's going on here?")
            npc(ChatAnim.NEUTRAL, NPCs.MARVIN_8512, "We pranked ya!")
            npc(ChatAnim.NEUTRAL, NPCs.MARIUS_8513, "It's quite funny.")
            npc(ChatAnim.NEUTRAL, NPCs.BENNY_8514, "Haha!")
            player("Wait a second. Who are you?")
            npc(ChatAnim.NEUTRAL, NPCs.MARIUS_8513, "We's snow imps!")
            npc(ChatAnim.NEUTRAL, NPCs.BENNY_8514, "Marius 'ere got questioned by a nosy, greedy and generally annoying explorer when we was on mission in RuneScape.")
            npc(ChatAnim.NEUTRAL, NPCs.MARVIN_8512, "I's teching 'im a lesson: ye don't bovver snow imps!")
            npc(ChatAnim.NEUTRAL, NPCs.MARIUS_8513, "I told the explorer about very valuable riches here in the Land of Snow.")
            npc(ChatAnim.NEUTRAL, NPCs.MARVIN_8512, "But, in fact, the riches are just yeti dung!")
            player("Eeeewwww! Gross!")
            npc(ChatAnim.NEUTRAL, NPCs.MARVIN_8512, "They's all right now, but let them thaw and it will be worst smell ever. Haha!")
            npc(ChatAnim.NEUTRAL, NPCs.BENNY_8514, "He sent ya though, and yer not so annoying.")
            player("Er, thanks, I guess.")
            npc(ChatAnim.NEUTRAL, NPCs.MARIUS_8513, "So, we's telling ya the truth. Also, we help ya; otherwise, it's you who'll smell! 'E smells already, tho.")
            player("Oi!")
            npc(ChatAnim.NEUTRAL, NPCs.BENNY_8514, "We's gonna enchant the dung so it only thaws when ya give it to someone else, and so ya can teleport with it.")
            npc(ChatAnim.NEUTRAL, NPCs.MARIUS_8513, "'Cause, if you try ta teleport outta here without it being enchanted, at best it won't let you, and at worst it'll vanish! Weird stuff, yeti dung.")
            exec { player, _ ->
                if (stage(player) == GOT_STONES && removeItem(player, STONES)) {
                    addItemOrDrop(player, ENCHANTED_STONES)
                    setStage(player, ENCHANTED)
                    sendMessage(player, "The imps enchant the stones.")
                }
            }
        label("done")
            npc(ChatAnim.NEUTRAL, NPCs.MARIUS_8513, "There ya go! Teach that explorer a good lesson.")
    }
}

class MythsNpcListeners : InteractionListener {
    override fun defineListeners() {
        on(NPCs.ISIDOR_8544, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, IsidorDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.MARVIN_8512, NPCs.MARIUS_8513, NPCs.BENNY_8514), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SnowImpsDialogue(), node as NPC)
            return@on true
        }
    }
}
