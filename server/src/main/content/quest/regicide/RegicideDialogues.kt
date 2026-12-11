package content.quest.regicide

import content.data.Quests
import content.quest.regicide.Regicide.Companion.ATTR_GUARD_FED
import content.quest.regicide.Regicide.Companion.ATTR_STEW
import content.quest.regicide.Regicide.Companion.BOMB_PLAN
import content.quest.regicide.Regicide.Companion.COMPLETE
import content.quest.regicide.Regicide.Companion.FOREST_LORE
import content.quest.regicide.Regicide.Companion.FOUND_CAMP
import content.quest.regicide.Regicide.Companion.FOUND_TRACKS
import content.quest.regicide.Regicide.Companion.HAVE_BOOK
import content.quest.regicide.Regicide.Companion.HAVE_LETTER
import content.quest.regicide.Regicide.Companion.HAVE_PENDANT
import content.quest.regicide.Regicide.Companion.LETTER_READ
import content.quest.regicide.Regicide.Companion.MET_ELVES
import content.quest.regicide.Regicide.Companion.MET_IORWERTH
import content.quest.regicide.Regicide.Companion.STARTED
import content.quest.regicide.Regicide.Companion.TRACKER_HELPING
import content.quest.regicide.Regicide.Companion.TRACKER_REFUSED
import content.quest.regicide.Regicide.Companion.TYRAS_DEAD
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Talk-to dialogues of Regicide: King Lathas (reached through Underground Pass's listener once that quest is done),
 * Koftik by the Well of Voyage, Lord Iorwerth, the elf tracker, General Hining, the catapult guard, the King's
 * messenger, and the two scripted scenes (the elves at the cave, Arianwyn on the way to Lathas). Lines are the 2009
 * video transcript, with the OSRS transcript filling what the video skipped. The Tyras guards' and the quartermaster's
 * dialogues stay in region/tirranwn/dialogue.
 */
class RegicideDialogues : InteractionListener {
    override fun defineListeners() {
        on(NPCs.LORD_IORWERTH_1182, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, LordIorwerthDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.ELF_TRACKER_1199, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ElfTrackerDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.GENERAL_HINING_7121, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.catapultconstruction.CatapultConstructionDialogues.answerHining(player, node as NPC)) return@on true // academy: Catapult Construction speaks first
            DialogueLabeller.open(player, GeneralHiningDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.TYRAS_GUARD_1200, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CatapultGuardDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.COOKED_RABBIT_3228, NPCs.TYRAS_GUARD_1200) { player, _, guard ->
            DialogueLabeller.open(player, CatapultGuardDialogue(true), guard as NPC)
            return@onUseWith true
        }
        on(NPCs.KINGS_MESSENGER_1210, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KingsMessengerDialogue(), node as NPC)
            return@on true
        }
        // the two scrolls on the king's letter interface (as content.area.ardougne's scroll handlers showed them before the quest took the ids)
        on(Items.KINGS_MESSAGE_3206, IntType.ITEM, "read") { player, _ ->
            letter(player, "Squire ${player.username}<br>You are needed to serve the Kingdom of Kandarin. At last our magi have reopened the well of voyage. We must discuss your next commission.", "<col=8A0808>His Majesty King Lathas</col>")
            return@on true
        }
        on(Items.IORWERTHS_MESSAGE_3207, IntType.ITEM, "read") { player, _ ->
            if (Regicide.stage(player) >= LETTER_READ) letter(player, "Your Majesty King Lathas<br>Your man did well. The path is now open for the dark lord to enter this realm. You will yet live to see Camelot crushed under foot.", "Warmaster Iorwerth")
            else sendMessage(player, "The letter is sealed with Lord Iorwerth's crystal seal. It is for King Lathas.")
            return@on true
        }
    }

    private fun letter(player: core.game.node.entity.player.Player, body: String, signed: String) {
        openInterface(player, Components.KINGS_LETTER_V2_463)
        setInterfaceText(player, body, Components.KINGS_LETTER_V2_463, 1)
        setInterfaceText(player, signed, Components.KINGS_LETTER_V2_463, 2)
    }

    companion object {
        val LETTER = arrayOf("Your Majesty King Lathas", "Your man did well. The path is now open for the dark lord to", "enter this realm. You will yet live to see Camelot crushed under", "foot.", "Warmaster Iorwerth")
    }
}

class KingLathasRegicideDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Regicide.stage(player)
            when {
                stage == 0 && !Regicide.canStart(player) -> loadLabel(player, "not_ready")
                stage == 0 -> loadLabel(player, "start")
                stage < HAVE_LETTER -> loadLabel(player, "in_progress")
                stage == HAVE_LETTER -> loadLabel(player, "letter_sealed")
                stage == LETTER_READ && inInventory(player, Items.IORWERTHS_MESSAGE_3207) -> loadLabel(player, "proof")
                stage == LETTER_READ -> loadLabel(player, "no_proof")
                else -> loadLabel(player, "complete")
            }
        }

        label("not_ready")
            player("Good day my liege. Any progress with the Well of Voyage?")
            npc("The well is nearly ready, and I have a commission in mind for you. It will want a steadier hand at craft than yours, squire; practise a little and return.")

        label("start")
            player("I received your message my Liege. How may I serve the kingdom?")
            npc("Ahh.. ${player!!.username}. Yes... We have finally finished the work on the Well of Voyage. It is now time for us to move against my brother.")
            npc("I've managed to get a letter through to the elves that live to the west. They informed me that Tyras and his brigands are camped up in the woods to the South of their city.")
            npc("The elves have agreed to help, however they have their battles to fight. Unfortunately the men at arms I promised you are unavailable but I have faith that you'll get the job done.")
            npc("Finally and most importantly you must find an easy way to the west lands. We cannot use the well as a trade route, and certainly cannot move any bulk of troops through there.")
            npc("In short you must use the underpass to enter the west lands, kill my brother Tyras, find an easy route home and finally return back here, to report. And don't worry, you will be well rewarded.")
            exec { player, _ -> startQuest(player, Quests.REGICIDE) }

        label("in_progress")
            player("My liege. What must I do again?")
            npc("Use the underpass to enter the west lands, kill my brother Tyras, find an easy route home and return here to report. Koftik waits for you by the Well of Voyage.")

        // Arianwyn missed you on the way in: he catches you here instead
        label("letter_sealed")
            npc("The traveller returns. Have you news of my brother?")
            exec { player, npc -> RegicideScenes.arianwyn(player, npc.location) }

        label("proof")
            player("My lord, Tyras is dead!")
            npc(ChatAnim.HAPPY, "This is grand news indeed! You'll forgive me if I'm a little apprehensive about this, but I take it you do have proof?")
            player("Yes, I have a letter sent by Lord Iorwerth.")
            exec { player, _ -> removeItem(player, Item(Items.IORWERTHS_MESSAGE_3207, 1)) }
            item(Item(Items.IORWERTHS_MESSAGE_3207), "You hand the king the message. He looks at the seal then opens it.")
            npc(ChatAnim.HAPPY, "Yes... Good... This will do nicely. Well done, you're really proving to be quite useful. I'll send word when I next require your services.")
            exec { player, _ -> finishQuest(player, Quests.REGICIDE) }

        label("no_proof")
            player("My lord, Tyras is dead!")
            npc("This is grand news indeed! You'll forgive me if I'm a little apprehensive about this, but I take it you do have proof?")
            player("No, I have nothing to corroborate this.")
            npc("I am sure you have done as you say, but on this matter I can afford no doubts. You must find something to confirm your story.")
            player("I'll see what I can do.")

        label("complete")
            player("Good day my liege.")
            npc("Ah, my useful squire. I'll send word when I next require your services.")
    }
}

/** Koftik by the Well of Voyage, in the room that was Iban's temple. */
class KoftikWellDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                !Regicide.started(player) -> loadLabel(player, "not_yet")
                getAttribute(player, ATTR_STEW, false) -> loadLabel(player, "again")
                else -> loadLabel(player, "first")
            }
        }

        label("not_yet")
            player("Hello Koftik.")
            npc("Hello ${player!!.username}. The magi are still at work on the Well of Voyage. The King will send for you when it is ready.")

        label("first")
            player("Hello Koftik.")
            npc("Hello ${player!!.username}. How's things?")
            player("I got pretty hurt getting here. These traps don't get any easier.")
            npc("Nope, they don't. Here eat this, it should help.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "no_room")
                else { addItem(player, Items.STEW_2003); setAttribute(player, ATTR_STEW, true) }
            }
            item(Item(Items.STEW_2003), "Koftik gives you a bowl of stew.")
            player("Thanks Koftik.")
            npc("No problem.")
            goto("well_ready")

        label("no_room")
            item(Item(Items.STEW_2003), "Koftik tries to give you some stew but you don't have room for it.")
            goto("well_ready")

        label("well_ready")
            npc("The magi have made all the reparations to the well of voyage... step into it when ready. You will be the first to use it this age.")
            player("Thank you Koftik, see you again soon.")
            npc("I hope so.")

        label("again")
            player("Hello Koftik.")
            npc("Hello ${player!!.username}. The well is ready; step into it when you are.")
    }
}

/** Idris challenges you outside the cave and is shot by Morvran and Essyllt, who then send you to Lord Iorwerth. */
class ElvesAtTheCaveDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, NPCs.IDRIS_1186, "Halt human! What are you doing here?")
        npc(ChatAnim.AMAZED, NPCs.IDRIS_1186, "Wait! What was that? What the...")
        exec { player, _ -> RegicideScenes.shootIdris(player) }
        npc(ChatAnim.NEUTRAL, NPCs.MORVRAN_1188, "Are you the human by the name of ${player!!.username}?")
        player("Yes that's me.")
        npc(ChatAnim.NEUTRAL, NPCs.ESSYLLT_1187, "Good... We have been expecting you. King Lathas sent word of your coming.")
        npc(ChatAnim.NEUTRAL, NPCs.ESSYLLT_1187, "You should speak with Lord Iorwerth. He will help you track down that brigand Tyras. You'll find his camp in the north west of the forest.")
        exec { player, _ -> Regicide.setStage(player, MET_ELVES); RegicideScenes.clear(player) }
    }
}

class LordIorwerthDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Regicide.stage(player)
            when {
                stage < STARTED -> loadLabel(player, "stranger")
                stage < MET_IORWERTH -> loadLabel(player, "first")
                stage == MET_IORWERTH -> loadLabel(player, "tracker_where")
                stage == TRACKER_REFUSED || (stage < FOUND_CAMP && !Regicide.hasPendant(player)) -> loadLabel(player, "pendant")
                stage < FOUND_CAMP -> loadLabel(player, "searching")
                stage == FOUND_CAMP -> loadLabel(player, "camp_found")
                stage < TYRAS_DEAD -> loadLabel(player, "book")
                stage == TYRAS_DEAD -> loadLabel(player, "done")
                stage < COMPLETE && !inInventory(player, Items.IORWERTHS_MESSAGE_3207) -> loadLabel(player, "lost_letter")
                stage < COMPLETE -> loadLabel(player, "deliver")
                else -> loadLabel(player, "complete")
            }
        }

        label("stranger")
            npc(ChatAnim.SUSPICIOUS, "A human, in Isafdar? You have no business here. Go back the way you came.")

        label("first")
            player("Hello I'm ${player!!.username}. Your scouts said that I should come and see you.")
            npc("Ah.. ${player!!.username}. Welcome to Isafdar. I understand you've been sent here to rid us of that criminal Tyras. I offer my full support.")
            npc("Unfortunately all my troops are hunting down a group of renegade elves, but you should find one of our trackers by Tyras' old camp. He should be able to help you.")
            player("Thank you. I shall return, when my task is complete.")
            exec { player, _ -> Regicide.setStage(player, MET_IORWERTH) }

        label("tracker_where")
            player("Where can I find that tracker again?")
            npc("He should be at Tyras's old camp. It's south east of here, just north of that poisoned lake. Once you've found the camp, come and let me know.")

        label("pendant")
            npc("Good day ${player!!.username}. How may I help you now?")
            player("Your scout refused to help, unless I take proof that you sent me.")
            npc("Bless his loyalty but curse his suspicion. Here he will recognise this.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "pendant_no_room")
                else { addItem(player, Items.CRYSTAL_PENDANT_3208); Regicide.setStage(player, HAVE_PENDANT) }
            }
            item(Item(Items.CRYSTAL_PENDANT_3208), "Lord Iorwerth gives you a crystal pendant.")

        label("pendant_no_room")
            item(Item(Items.CRYSTAL_PENDANT_3208), "Lord Iorwerth tries to give you a crystal pendant but you don't have enough room for it.")

        label("searching")
            npc("${player!!.username}, how goes your search? Any luck hunting down that brigand?")
            player("I've found no trace of him as yet.")
            npc("I'm sure you will find something at his old camp that can help you.")
            player("I'll take a look and see what I can find.")
            npc("Good. Come find me when you've located the camp.")

        label("camp_found")
            npc("${player!!.username} how goes your search... Any luck hunting down that brigand?")
            player("I've finally tracked the brute down. His camp is in a secluded bit of forest, almost directly south of here.")
            npc("Good job. I had a plan to destroy his camp, using knowledge found in this book but before I had perfected any formula they moved camp. Here you may find the book useful.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "book_no_room")
                else { addItem(player, Items.BIG_BOOK_OF_BANGS_3230); Regicide.setStage(player, HAVE_BOOK) }
            }
            item(Item(Items.BIG_BOOK_OF_BANGS_3230), "Lord Iorwerth gives you a book.")

        label("book_no_room")
            item(Item(Items.BIG_BOOK_OF_BANGS_3230), "Lord Iorwerth tries to give you a book but you don't have enough room for it.")

        // The bomb: questions from the book, and the plan once it's built
        label("book")
            player("Hello.")
            npc("Good day ${player!!.username}. Have you had any luck with that book?")
            goto("book_options")

        label("book_options")
            options(
                DialogueOption("finished", "I have finished the bomb.", optionIf = { p, _ -> inInventory(p, Items.BARREL_BOMB_3219) }),
                DialogueOption("quicklime", "I need some quicklime."),
                DialogueOption("sulphur", "I need some sulphur."),
                DialogueOption("naphtha", "I need some naphtha."),
                DialogueOption("barrel", "I need a barrel."),
                DialogueOption("fuse", "I need a fuse."),
                DialogueOption("lost_book", "I lost my copy of the Big Book of Bangs.", optionIf = { p, _ -> !inInventory(p, Items.BIG_BOOK_OF_BANGS_3230) }),
                DialogueOption("thats_all", "That's all thanks.")
            )

        label("finished")
            npc(ChatAnim.HAPPY, "Excellent work. Now we can finally deal with Tyras.")
            player("So what should I do? Plant it in his camp?")
            npc("No, you'll be spotted by the guards if you try that. You'll need to get it in from outside.")
            player("Any suggestions?")
            npc("Tyras and his men have used catapults against us in the past. Maybe you can turn one of them against him.")
            npc("Now you'd better get going. Don't forget, you'll need a tinderbox to light that fuse. Return to me once the deed is done.")
            exec { player, _ -> Regicide.setStage(player, BOMB_PLAN) }

        label("quicklime")
            npc("Quicklime?")
            player("Apparently it's made by heating limestone.")
            npc("Ah, I see. There's a mine directly east of here where you can mine limestone.")
            npc("Is there anything else I can help with?")
            goto("book_options")

        label("sulphur")
            npc("Check the shore south of the old camp you were at earlier. I've seen sulphur there in the past, it comes from that poisoned lake.")
            player("Sounds good, thanks.")
            npc("Is there anything else I can help with?")
            goto("book_options")

        label("naphtha")
            npc("Naphtha?")
            player("According to the book, you get it through the fractional distillation of coal tar.")
            npc("Well you should be able to get some coal tar from that poisoned lake to the south. As for the rest, I'm afraid I don't have the chemistry knowledge to understand it.")
            player("Hmm... I know a chemist in Rimmington who might be able to help. He knows a thing or two about distilling.")
            npc("Perfect! Take the book to him and see if he can help. Just don't tell him what it's for. Even if he's trustworthy, we can't take any risks.")
            npc("Anyway, is there anything else I can help with?")
            goto("book_options")

        label("barrel")
            npc("Have a look around Tyras's camp, there should be some empty barrels lying around.")
            player("Will do, thanks.")
            npc("Is there anything else I can help with?")
            goto("book_options")

        label("fuse")
            npc("Some sort of fabric should work. You can use the loom here if needed.")
            npc("Is there anything else I can help with?")
            goto("book_options")

        label("lost_book")
            npc("It's lucky I had a scribe make a few copies then, is it not?")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "book_no_room") else addItem(player, Items.BIG_BOOK_OF_BANGS_3230)
            }
            item(Item(Items.BIG_BOOK_OF_BANGS_3230), "Lord Iorwerth gives you a book.")
            player("Thank you.")

        label("thats_all")
            npc("Let me know if you need anything else.")

        label("done")
            player("Lord Iorwerth, it is done.")
            npc(ChatAnim.HAPPY, "Good good... One of my scouts reported that they saw his tent in a ball of flames. You have done well.")
            npc("I'm sure you will want to get back to your king and tell him. He will undoubtedly want some proof. He should trust me enough in this matter. Give him this letter, it verifies that the job is done.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "letter_no_room")
                else { addItem(player, Items.IORWERTHS_MESSAGE_3207); Regicide.setStage(player, HAVE_LETTER) }
            }
            item(Item(Items.IORWERTHS_MESSAGE_3207), "Lord Iorwerth gives you a scroll.")
            npc("As a token of my own thanks, I give you access to the pass through Arandar. You'll find the start of the trail in the far north east of the woods.")
            player("Thank you my lord.")

        label("letter_no_room")
            item(Item(Items.IORWERTHS_MESSAGE_3207), "Lord Iorwerth tries to give you a scroll but you don't have enough room for it.")

        label("lost_letter")
            player("Lord Iorwerth, I have lost the message for King Lathas.")
            npc("Here have another copy, but don't let it fall into the wrong hands.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "letter_no_room") else addItem(player, Items.IORWERTHS_MESSAGE_3207)
            }
            item(Item(Items.IORWERTHS_MESSAGE_3207), "Lord Iorwerth gives you a scroll.")
            player("Thank you my lord.")

        label("deliver")
            player("Good day Lord Iorwerth.")
            npc("Have you delivered the message to King Lathas yet?")
            player("Not yet my lord.")
            npc("There is no time for delay, he'll need to see it.")

        label("complete")
            player("Good day Lord Iorwerth.")
            npc("Good day ${player!!.username}. You have served your king well. We shall speak again.")
    }
}

/** The elf tracker at Tyras's old camp, east of the new one. */
class ElfTrackerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Regicide.stage(player)
            when {
                stage < MET_IORWERTH -> loadLabel(player, "brigand")
                stage <= HAVE_PENDANT -> loadLabel(player, "who_sent_you")
                stage == TRACKER_HELPING -> loadLabel(player, "what_again")
                stage == FOUND_TRACKS -> loadLabel(player, "tracks")
                stage == FOREST_LORE -> loadLabel(player, "hunt")
                stage < TYRAS_DEAD -> loadLabel(player, "camp_found")
                else -> loadLabel(player, "explosion")
            }
        }

        label("brigand")
            player("Hello.")
            npc(ChatAnim.SUSPICIOUS, "Human! You must be one of Tyras's men. I have no time for brigands or outlaws.")

        label("who_sent_you")
            player("Hello.")
            npc(ChatAnim.SUSPICIOUS, "Human! you must be one of Tyras's men....")
            player("No I'm ${player!!.username}. Lord Iorwerth said you may be able to help me.")
            npc(ChatAnim.SUSPICIOUS, "And you have something to prove this?")
            exec { player, _ -> if (Regicide.hasPendant(player)) loadLabel(player, "show_pendant") else loadLabel(player, "no_proof") }

        label("no_proof")
            player(ChatAnim.HALF_GUILTY, "Well... er... No.")
            npc(ChatAnim.ANNOYED, "As I was saying.... I have no time for brigands or outlaws.")
            exec { player, _ -> Regicide.setStage(player, TRACKER_REFUSED) }

        label("show_pendant")
            item(Item(Items.CRYSTAL_PENDANT_3208), "You show the tracker the crystal pendant.")
            npc("That's Lord Iorwerth's pendant. He must have a lot of faith in you. Now what is it I can help you with?")
            player("I need to find Tyras and kill him. Do you know where his camp is?")
            npc("Well this was his old camp. After the battle a few days ago they moved and now we're having trouble tracking him down.")
            player("Can I help at all?")
            npc("As it goes I'm not actually tracking them at the moment. This here is the best trace we've had on our renegade brethren.")
            player(ChatAnim.HALF_ASKING, "What is?")
            npc(ChatAnim.THINKING, "Ahh I guess you can't see with those human eyes.")
            npc("I tell you what. I'll continue to search here on the east side. You check out the west end of the camp. Come and tell me if you find anything.")
            exec { player, _ -> Regicide.setStage(player, TRACKER_HELPING) }

        label("what_again")
            player("What should I be doing again?")
            npc("Check out the west end of the camp and see if you can find anything. I'll keep looking here. Let me know if you find anything.")

        label("tracks")
            player("I've found tracks leading off to the west. But they trail off into the trees. Beyond that I am unable to follow.")
            npc("These woods are a tangle of animal tracks and hidden paths. There's bound to be a way past. Look for things like flattened grass, broken twigs, disturbed leaf litter and such like.")
            npc("I'm sure now you know what you're looking for you will have no trouble following the tracks.")
            player("Thanks... I'll see what I can find.")
            exec { player, _ -> Regicide.setStage(player, FOREST_LORE) }

        label("hunt")
            player("Hello.")
            npc("How goes the hunt for that bandit camp?")
            player("Getting there.")

        label("camp_found")
            player("Hello.")
            npc("How goes the hunt for that bandit camp?")
            player("I found it a short distance west of here.")
            npc("I'm sure Lord Iorwerth will be pleased to hear that. You should let him know.")

        label("explosion")
            player("Hello.")
            npc("I take it that the huge explosion I just heard was you?")
            player("Yes, I've finally dealt with Tyras, he should cause you no more problems.")
            npc("This is good news indeed. Lord Iorwerth will be very happy. You should go and let him know.")
    }
}

class GeneralHiningDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (Regicide.stage(player) >= TYRAS_DEAD) loadLabel(player, "darkness") else loadLabel(player, "busy") }

        label("busy")
            player("Hello.")
            npc("Yes, is there anything I can help with? I'm General of what's left of this army and I'm rather busy.")
            player("If you're a General can you help me meet the king?")
            npc("The king will see no one. He can trust no one!")
            player("Is there no way I can see him?")
            npc("In the coming battle he will stand between us and the end. Then you will see him.")
            player("Not quite what I had in mind.")
            exec { player, _ -> if (Regicide.stage(player) >= FOREST_LORE) Regicide.setStage(player, FOUND_CAMP) }

        label("darkness")
            player("Hello.")
            npc(ChatAnim.SAD, "This is not a good place to be, go and prepare for the coming darkness.")
            player("What do you mean?")
            npc(ChatAnim.SAD, "There is no great hero left to fight back the forces that face us now... Go, leave, prepare for the darkness. While you still have time!")
    }
}

/** The hungry guard at the catapult; [offering] when a cooked rabbit was used on him. */
class CatapultGuardDialogue(private val offering: Boolean = false) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                Regicide.stage(player) >= TYRAS_DEAD -> loadLabel(player, "fireball")
                offering && inInventory(player, Items.COOKED_RABBIT_3228) -> loadLabel(player, "offer")
                getAttribute(player, ATTR_GUARD_FED, false) -> loadLabel(player, "eating")
                else -> loadLabel(player, "hungry")
            }
        }

        label("hungry")
            player("Good day.")
            npc("Yeah what ya want?")
            player("I was wondering what you were doing out here?")
            npc("I was just wondering what I was doing here too. I'm meant to be looking after this catapult but I can't keep my mind on the job. We've been living off field rations for almost a year now.")
            npc("I keep seeing rabbits in this forest. What I wouldn't give to eat one, but I'm not quick enough to kill any and I'm no good with a bow.")
            exec { player, _ -> if (inInventory(player, Items.COOKED_RABBIT_3228)) loadLabel(player, "have_one") else loadLabel(player, "distracting") }

        label("distracting")
            player("I can see how that would be distracting.")

        label("have_one")
            player("Well I have one here for you.")
            exec { player, _ -> feed(player) }
            npc(ChatAnim.HAPPY, "You cooked me a rabbit! Thanks a lot. You don't mind watching things while I take five to eat it, do you?")

        label("offer")
            player("Here, I cooked this for you.")
            exec { player, _ -> feed(player) }
            npc(ChatAnim.HAPPY, "You cooked me a rabbit! Thanks a lot. You don't mind watching things while I take 5 to eat it, do you?")
            player("No problem.")

        label("eating")
            npc(ChatAnim.HAPPY, "Mmm... this is good. Keep an eye on things for me, will you?")

        label("fireball")
            player("All right.")
            npc("They say the king died from a flying fire ball. Are you certain no one messed with the catapult while I was eating?")
            player("I was the only one here. I was watching the whole time.")
    }

    private fun feed(player: core.game.node.entity.player.Player) {
        if (removeItem(player, Item(Items.COOKED_RABBIT_3228, 1))) setAttribute(player, ATTR_GUARD_FED, true)
    }
}

/** Arianwyn stops you in Ardougne with Iorwerth's letter and breaks its seal. */
class ArianwynDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Are you the human by the name ${player!!.username}?")
        player(ChatAnim.HALF_WORRIED, "Yes, that's me?!?")
        npc("Thank Seren, maybe all is not yet lost.")
        player(ChatAnim.THINKING, "What do you mean?")
        npc("It was you that murdered King Tyras, do not bother to deny it, I was watching.")
        npc("There is too much to explain and little time. You carry a message from Lord Iorwerth do you not.")
        player("Well you seem to know everything else so I'll not lie. Yes.")
        npc("Good, we understand each other well. Now hand it here and find the truth of who your real employer is.")
        item(Item(Items.IORWERTHS_MESSAGE_3207), "You show the message to the elf, he moves his lips silently and the seal on the message is parted.")
        line(*RegicideDialogues.LETTER)
        exec { player, _ -> Regicide.setStage(player, LETTER_READ) }
        player(ChatAnim.AMAZED, "I had no idea!")
        npc("There is still a chance to stop this. But we must be careful, or they will push their plans forward and act before we're ready.")
        npc("Give the message to King Lathas, He will not see my little spell. Act like nothing unusual happened. You're going to be our man on the inside.")
        player(ChatAnim.THINKING, "You want me to spy?!? OK what's in it for me?")
        npc("How can I put this... This isn't a struggle for land or title. It is a war for life, all life. If the gate to Zamorak's world is opened we all die.")
        npc("Deliver your message, act normal. We'll be in touch.")
        exec { player, _ -> RegicideScenes.clear(player) }
    }
}

/** The King's messenger in the castle courtyard: the summons that opens the quest, once the pass is done. */
class KingsMessengerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (Regicide.stage(player) == 0 && isQuestComplete(player, Quests.UNDERGROUND_PASS) && !inInventory(player, Items.KINGS_MESSAGE_3206)) loadLabel(player, "message")
            else loadLabel(player, "nothing")
        }

        label("message")
            npc("I take it you are ${player!!.username}? King Lathas sent this message for you. He's not a man you'd want to keep waiting.")
            exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "no_room") else addItem(player, Items.KINGS_MESSAGE_3206) }
            item(Item(Items.KINGS_MESSAGE_3206), "The messenger gives you a scroll.")

        label("no_room")
            item(Item(Items.KINGS_MESSAGE_3206), "The messenger tries to give you a scroll but you don't have room for it.")

        label("nothing")
            player("Hello. Any messages for me?")
            npc("None today. The King sends for those he needs.")
    }
}
