package content.quest.tailoftwocats

import content.data.Quests
import content.area.burthorpe.UnferthDialogueFile
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.ASKED_GERTRUDE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.ASKED_RELDO
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CATSPEAK
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CATSPEAK_E
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CHORES
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CHORES_DONE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.COMPLETE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CURED
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.DEATH_RUNE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.DOCTORS_HAT
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.ENCHANTED
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.FOUND_BOB
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.GOT_HAT
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.HOLIDAY_SEEN
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.MOUSE_TOY
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.NURSE_HAT
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.SPOKEN_HILD
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.STARTED
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.TOLD_BOB
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.UNFERTH_ILL
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_BED
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_FIRE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_HAIR
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_PATCH
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_TABLE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VIAL_OF_WATER
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.WHITE_BOTTOMS
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.WHITE_TOPS
import content.quest.icthlarinslittlehelper.SphinxDialogue
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction

/*
 * Talk-to dialogues of A Tail of Two Cats, word for word from the OSRS transcript (and the RS one where OSRS marks a
 * gap). Lines written here because no source has them are marked "not in the transcript".
 */

private fun stage(p: Player) = ATailOfTwoCats.stage(p)
private const val MEOW_NOT_WORN = "Hmm... My cat is trying to say something but I'm not wearing the Amulet of Catspeak."

/** The person's original dialogue for an NPC this quest borrows, when the quest has nothing to say. */
fun openOwn(player: Player, npc: NPC) { player.dialogueInterpreter.open(npc.id, npc) }

/** A conversation held as data (Bob's own chat): true = the NPC speaks. */
class ChatLines(private val lines: List<Pair<Boolean, String>>) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        if (stage >= lines.size) { end(); return }
        val (npcSpeaks, text) = lines[stage++]
        if (npcSpeaks) npcl(FacialExpression.NEUTRAL, text) else playerl(FacialExpression.NEUTRAL, text)
    }
}

class UnferthTwoCatsDialogue : DialogueLabeller() {
    private val title get() = getAttribute(player!!, "twocats:title", "Doctor")
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        exec { player, _ ->
            val st = stage(player)
            val worn = ATailOfTwoCats.wearingCatspeak(player)
            loadLabel(player, when {
                st == 0 && !isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER) -> "no_reqs"
                st == 0 && !ATailOfTwoCats.ownsCat(player) -> "no_cat"
                st == 0 && !ATailOfTwoCats.hasCat(player) -> "cat_away"
                st == 0 -> "start"
                st < ENCHANTED -> "hild"
                st < CHORES -> "found_yet"
                st == CHORES -> if (worn && ATailOfTwoCats.hasCat(player)) "chores" else "chores_meow"
                st == CHORES_DONE -> "ill"
                st == UNFERTH_ILL -> "ill_again"
                st == GOT_HAT -> "doctor"
                st == CURED -> if (worn && ATailOfTwoCats.hasCat(player)) "cured" else "cured_meow"
                else -> "finish"
            })
        }

        label("no_reqs")
            npc(ChatAnim.GUILTY, "Hello.")
            player(ChatAnim.FRIENDLY, "What's wrong?")
            npc(ChatAnim.GUILTY, "It's fine. Nothing for you to worry about.")
            line("You do not meet all of the requirements to start the A Tail of Two Cats quest.")
            goto("end")

        label("no_cat")
            line("To start 'A Tail of Two Cats' you must have:", "A kitten or cat from Gertrude in Varrock.")
            goto("end")

        label("cat_away")
            npc("Hello, do you have a cat?")
            player("I do but my cat is in a safe place.")
            npc(ChatAnim.HALF_GUILTY, "Oh, hmm.")
            goto("end")

        label("start")
            npc(ChatAnim.FRIENDLY, "Hello, I see you have a cat.")
            npc(ChatAnim.HAPPY, cat, "Meow.")
            player(ChatAnim.HAPPY, "Indeed I do! Do you have a cat?")
            npc(ChatAnim.SAD, "I do! His name is Bob but I can't find him!")
            player(ChatAnim.HALF_WORRIED, "Oh dear...")
            npc(ChatAnim.SAD, "I haven't seen him for a week! What am I to do?!")
            exec { player, _ -> if (!ATailOfTwoCats.wearingCatspeak(player)) loadLabel(player, "start_meow") }
            npc(ChatAnim.ANNOYED, cat, "What a wet blanket, Bob can look after himself.")
            player("I know puss, but he is in distress.")
            npc(ChatAnim.THINKING, "Whaa...")
            player("Never mind.")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("goodbye", "No.", skipPlayer = true),
                title = "Start the A Tail of Two Cats quest?"
            )

        label("start_meow")
            npc(cat, "Meow, meow.")
            player(ChatAnim.THINKING, MEOW_NOT_WORN)
            goto("end")

        label("goodbye")
            player("Goodbye.")
            goto("end")

        label("yes")
            player(ChatAnim.HAPPY, "Tell you what. I'll help you!")
            exec { player, _ -> startQuest(player, Quests.A_TAIL_OF_TWO_CATS) }
            npc(ChatAnim.HAPPY, "Would you? Oh that would be so great!")
            npc("I don't want to leave the house in case Bob comes back.")
            npc(ChatAnim.WORRIED, "He must be hungry by now!")
            npc(ChatAnim.ANNOYED, cat, "This guy gets on my nerves.")
            player("Shh!")
            npc(ChatAnim.THINKING, "Huh?")
            player("Er... Where did you see Bob last?")
            npc("Well he usually comes back to me once a week. Usually a Wednesday a bit before lunchtime.")
            player(ChatAnim.THINKING, "I wonder why it's on a Wednesday.")
            npc(ChatAnim.ANNOYED, "Hmph, well, this week he hasn't come back for his food and I'm worried.")
            player("So he could be anywhere?")
            npc(ChatAnim.SAD, "I guess so.")
            npc(ChatAnim.HAPPY, "I've just had an idea!")
            npc(ChatAnim.LAUGH, cat, "Oh my, you win... a biscuit!")
            player(ChatAnim.ANNOYED, "Puss!")
            npc(ChatAnim.ANGRY, "Do you want to help or not?!")
            player("I said I would, didn't I?")
            npc("Ok.")
            npc("My friend Hild is cleverer than me...")
            npc(ChatAnim.LAUGH, cat, "ANYONE would be 'cleverer'!")
            player(ChatAnim.LAUGH, "Hehe!")
            npc(ChatAnim.ANGRY, "This isn't funny!")
            player(ChatAnim.HALF_GUILTY, "Sorry!")
            npc("Where was I? Oh yes... my friend Hild might be able to locate where Bob is, she lives in the house just up the road.")
            player("Ok. I'll go speak to her!")
            npc(ChatAnim.WORRIED, "Please hurry!")
            goto("end")

        label("hild")
            npc("Have you spoken to Hild about locating Bob?")
            player("Not yet.")
            npc("She lives in the village, just follow the path north a little.")
            player("Ok, I'll speak to her.")
            goto("end")

        label("found_yet")
            npc(ChatAnim.WORRIED, "Have you found Bob yet?")
            player("Don't worry, we're working on it.")
            npc(ChatAnim.WORRIED, "Please hurry, I'm worried.")
            goto("end")

        label("chores")
            player("Hi Unferth, I'm doing some ch...")
            npc(ChatAnim.ANGRY, cat, "Hiss!")
            player(ChatAnim.AMAZED, "What?!")
            npc(cat, "Don't tell him you're doing his chores!")
            npc(cat, "Part of the cat-human relationship is to let them believe they are in control.")
            player("Ah... OK.")
            player("Never mind.")
            npc(ChatAnim.ANNOYED, "Hmph.")
            goto("end")

        label("chores_meow")
            player("Hi Unferth, I'm doing some ch...")
            npc(ChatAnim.ANGRY, cat, "Hiss!")
            player(ChatAnim.AMAZED, "What?!")
            npc(cat, "Meow!")
            player(ChatAnim.THINKING, MEOW_NOT_WORN)
            goto("end")

        label("ill")
            player("Hi Unferth, is there anything I can do for you?")
            npc(ChatAnim.SAD, "Ugh...")
            npc(ChatAnim.ANNOYED, cat, "Now what?!")
            npc(ChatAnim.SAD, "I don't feel so good...")
            player(ChatAnim.WORRIED, "Oh dear! What's up?")
            npc(ChatAnim.ANNOYED, cat, "Nothing, I bet!")
            player("Shh!")
            npc(ChatAnim.SAD, "I think I need the Doctor...ugh...")
            player("What Doctor is that?")
            npc(ChatAnim.SAD, "Just a Doctor... please hurry... I don't think I'll last long...")
            npc(ChatAnim.ANGRY, cat, "Snarl!")
            player(ChatAnim.WORRIED, "We can't let Bob see him like this!")
            npc(cat, "I guess you're right, there is the Apothecary in Varrock.")
            exec { player, _ -> ATailOfTwoCats.setStage(player, UNFERTH_ILL) }
            player(ChatAnim.HAPPY, "Good idea!")
            goto("end")

        label("ill_again")
            npc(ChatAnim.SAD, "I think I need the Doctor...ugh...")
            player("Don't worry, I'll get the Apothecary from Varrock!")
            goto("end")

        label("doctor")
            exec { player, _ ->
                val dressed = (inEquipment(player, DOCTORS_HAT) || inEquipment(player, NURSE_HAT)) &&
                    WHITE_TOPS.any { inEquipment(player, it) } && WHITE_BOTTOMS.any { inEquipment(player, it) } &&
                    getItemFromEquipment(player, EquipmentSlot.WEAPON) == null && getItemFromEquipment(player, EquipmentSlot.SHIELD) == null
                setAttribute(player, "twocats:title", ATailOfTwoCats.title(player))
                if (!dressed) loadLabel(player, "not_doctor")
                else if (!inInventory(player, VIAL_OF_WATER)) loadLabel(player, "no_vial")
            }
            player("Good day Unferth, I am $title @name.")
            npc(ChatAnim.HAPPY, "I am so glad to see you $title!")
            npc(ChatAnim.SAD, "I am not a well man!")
            player("What seems to be the problem?")
            npc(ChatAnim.LAUGH, cat, "Theres something wrong with his head!")
            npc(ChatAnim.SAD, "My back hurts!")
            player("No problem...")
            npc(ChatAnim.SAD, "I think my arm is broken!")
            player("We can...")
            npc(ChatAnim.SAD, "Then there's my spleen!")
            player(ChatAnim.THINKING, "Your what...?")
            npc(ChatAnim.SAD, "My liver has packed in!")
            player("All you need to do is take this potion.")
            exec { player, _ -> if (!removeItem(player, VIAL_OF_WATER)) loadLabel(player, "no_vial") }
            item(Item(VIAL_OF_WATER), "You give Unferth the 'potion'.")
            npc(ChatAnim.ANGRY, "Is that it?! I'm much more ill than that!")
            npc(ChatAnim.LAUGH, cat, "We could offer to bonk him on the head with a big hammer.")
            player(ChatAnim.LAUGH, "Hehe!")
            npc(ChatAnim.ANGRY, "$title Please take this seriously! I demand treatment!")
            player("Of course sir! The potion I have given you is the latest technology. It cures all known illnesses, and a few unknown ones. It's what we call in the trade a 'miracle cure'.")
            npc(ChatAnim.AMAZED, "Wow! What can I say... I feel special!")
            player("Do you feel better?")
            npc(ChatAnim.THINKING, "I'm not sure...")
            npc(ChatAnim.ANGRY, cat, "Argh!")
            npc(ChatAnim.HAPPY, "Wait! I feel something! Yes! I can feel the potion working... The pain has gone... I can walk on my leg... $title! I'm cured!")
            exec { player, _ -> ATailOfTwoCats.setStage(player, CURED) }
            player(ChatAnim.HAPPY, "That's... great! Phew!")
            npc(cat, "Indeed. Bob should be back by now; let's go find him.")
            goto("end")

        label("not_doctor")
            player("Good day Unferth, I am $title @name.")
            npc(ChatAnim.ANGRY, "No you're not! A $title wouldn't be holding that!")
            goto("end")

        label("no_vial")
            // not in the transcript: the cure needs a vial of water in your pack
            player(ChatAnim.THINKING, "I'd better bring a vial of water for the 'potion' first.")
            goto("end")

        label("cured")
            player("Hello Unferth.")
            npc(ChatAnim.HAPPY, "I feel much better now.")
            player("That's good to hear.")
            npc(cat, "We should go and see Bob now Unferth is feeling better, he should be back by now.")
            goto("end")

        label("cured_meow")
            player("Hello Unferth.")
            npc(ChatAnim.HAPPY, "I feel much better now.")
            player("That's good to hear.")
            npc(cat, "Meow, meow.")
            player(ChatAnim.THINKING, MEOW_NOT_WORN)
            goto("end")

        label("finish")
            player(ChatAnim.HAPPY, "Hi Unferth!")
            npc(ChatAnim.HAPPY, "Hello! Bob came home today! I'm so happy!")
            player(ChatAnim.HAPPY, "That's good news!")
            npc(ChatAnim.ANNOYED, "Fat lot of use you were! He came home on his own!")
            player(ChatAnim.HALF_GUILTY, "Er...")
            exec { player, _ -> if (!ATailOfTwoCats.wearingCatspeak(player) || !ATailOfTwoCats.hasCat(player)) loadLabel(player, "finish_meow") }
            npc(ChatAnim.ANNOYED, cat, "This guy is unbelievable!")
            goto("finish_end")

        label("finish_meow")
            npc(cat, "Meow, meow.")
            player(ChatAnim.THINKING, MEOW_NOT_WORN)  // ends here: without the amulet the cat only meows

        label("finish_end")
            player("You're not wrong.")
            npc(ChatAnim.ANNOYED, "Of course I'm not wrong.")
            player("I'll be going now.")
            exec { player, _ -> if (stage(player) < COMPLETE) finishQuest(player, Quests.A_TAIL_OF_TWO_CATS) }
            npc(ChatAnim.THINKING, "Before you go, I found the strangest thing. There was a package left under the bed, it's addressed to you.")

        label("end")
    }
}

/** After the quest: the world's own Unferth chat. */
fun openUnferth(player: Player, npc: NPC) {
    if (stage(player) >= COMPLETE) openDialogue(player, UnferthDialogueFile(), npc)
    else DialogueLabeller.open(player, UnferthTwoCatsDialogue(), npc)
}

class HildTwoCatsDialogue : DialogueLabeller() {
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (stage(player)) {
                STARTED -> "first"
                SPOKEN_HILD -> "again"
                else -> "lost"
            })
        }

        label("first")
            npc("Greetings Adventurer, why have you come to me in my abode?")
            player("Greetings Hild, I am trying to find Unferth's cat...")
            npc(ChatAnim.ANNOYED, cat, "Unferth's cat? Pfft! Unferth is Bob's human!")
            player(ChatAnim.THINKING, "What are you talking about?")
            npc("Your cat speaks some truth, it is humans that misinterpret their relationship with cats.")
            player(ChatAnim.AMAZED, "You understand what my cat is saying?!")
            npc("Indeed.")
            player(ChatAnim.HALF_GUILTY, "Er...")
            npc(cat, "Bob didn't come home this week.")
            npc(ChatAnim.THINKING, "Hmm. This is not like Bob, I wonder what could be the problem?")
            npc(ChatAnim.LAUGH, cat, "I don't think there is a problem, Bob is probably chasing females again!")
            player(ChatAnim.ANNOYED, "Hello? I'm still here!")
            npc("I am sorry @name. I will help Unferth find Bob, he has been a friend of mine for many years.")
            player("Ah... good! He could be anywhere though!")
            npc("I see you have an Amulet of Catspeak. If you open the amulet up, you will see contained inside is a mechanism. If this is enchanted correctly it can be used to locate a cat, in our case Bob. If you bring me five death runes")
            npc("then I will be able to perform the enchantment for you.")
            exec { player, _ ->
                ATailOfTwoCats.setStage(player, SPOKEN_HILD)
                if (amountInInventory(player, DEATH_RUNE) >= 5) loadLabel(player, if (hasPlainAmulet(player)) "enchant" else "no_amulet")
            }
            player("I don't have the death runes.")
            npc("Come back to me when you have them.")
            goto("end")

        label("again")
            npc("Greetings Adventurer, do you have the death runes so I can enchant your Amulet of Catspeak?")
            exec { player, _ -> if (amountInInventory(player, DEATH_RUNE) >= 5) loadLabel(player, if (hasPlainAmulet(player)) "have" else "no_amulet") }
            player("Not yet.")
            npc("Come back to me when you have them.")
            goto("end")

        label("lost")
            player("I've lost my enchanted Amulet of Catspeak.")
            npc("This can be rectified, simply bring me another Amulet of Catspeak and five death runes and I will enchant it for you.")
            exec { player, _ -> if (amountInInventory(player, DEATH_RUNE) >= 5) loadLabel(player, if (hasPlainAmulet(player)) "have" else "no_amulet") }
            player("I don't have the five death runes on me.")
            npc("Come back to me when you have them.")
            goto("end")

        label("no_amulet")
            player("I have the runes but don't have the amulet on me.")
            npc("Bring me the amulet and I will enchant it for you.")
            goto("end")

        label("have")
            player("I have the death runes with me now.")
        label("enchant")
            npc("Good. Give me the amulet so that I may perform the enchantment.")
            exec { player, _ -> if (!enchant(player)) loadLabel(player, "end") }
            item(Item(CATSPEAK), "You pass Hild the amulet.")
            item(Item(CATSPEAK_E), "Hild gives you the enchanted amulet.")
            npc("Using the enchanted amulet is easy; open up the amulet and you'll see a cat's face, use the whiskers to rotate the cats nose. You'll see the nose move and the new direction highlighted. When the nose points in the")
            npc("direction that Bob is in, the eyes will light up and the mouth will open. You'll need to head in that direction and then check the direction again. If you are very close to Bob then the eyes and mouth will animate no")
            npc("matter which way the nose is pointing. That's all there is to it, good luck!")
            player(ChatAnim.HAPPY, "Thanks!")

        label("end")
    }

    private fun hasPlainAmulet(player: Player) = inInventory(player, CATSPEAK) || inEquipment(player, CATSPEAK)

    /** Five death runes and the plain amulet, worn or carried, for the enchanted one in its place. */
    private fun enchant(player: Player): Boolean {
        if (amountInInventory(player, DEATH_RUNE) < 5 || !hasPlainAmulet(player)) return false
        removeItem(player, Item(DEATH_RUNE, 5))
        if (inEquipment(player, CATSPEAK)) player.equipment.replace(Item(CATSPEAK_E), EquipmentContainer.SLOT_AMULET)
        else if (removeItem(player, CATSPEAK)) addItemOrDrop(player, CATSPEAK_E)
        ATailOfTwoCats.setStage(player, ENCHANTED)
        return true
    }
}

/** Hild has something to say for the quest: before the enchantment, or when the enchanted amulet is lost. */
fun hildAnswers(player: Player): Boolean {
    val st = stage(player)
    if (st == 0) return false
    if (st < ENCHANTED) return ATailOfTwoCats.hasCat(player)
    return !ATailOfTwoCats.hasAmuletE(player)
}

class BobTwoCatsDialogue : DialogueLabeller() {
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        exec { player, npc ->
            val st = stage(player)
            val quest = ATailOfTwoCats.hasCat(player)
            loadLabel(player, when {
                quest && st == ENCHANTED -> "found"
                quest && (st == FOUND_BOB || st == ASKED_GERTRUDE) -> "lovesick"
                quest && st == ASKED_RELDO -> "robert"
                quest && st == TOLD_BOB -> "sphinx_yet"
                quest && st == CURED -> "holiday"
                quest && st == HOLIDAY_SEEN -> "back"
                st >= COMPLETE && !hasMouseToy(player) -> "toy"
                ATailOfTwoCats.hasCat(player) -> "father"
                ATailOfTwoCats.ownsCat(player) && RandomFunction.random(2) == 0 -> "bank"
                else -> {
                    val haunt = TwoCatsBob.hauntAt(npc.location)?.chat
                    if (haunt != null && RandomFunction.random(2) == 0) { openDialogue(player, ChatLines(BobChat.PLACES[haunt]!!), npc); "end" }
                    else if (RandomFunction.random(2) == 0) "standard" else "alternative"
                }
            })
        }

        label("found")
            player(ChatAnim.HAPPY, "Bob! I've found you at last!")
            npc(ChatAnim.HAPPY, cat, "Hi Bob!")
            npc("Hi there son.")
            player(ChatAnim.ANNOYED, "Don't start that again!")
            npc(cat, "The humans have been looking for you, they get worried too easily.")
            npc(ChatAnim.HALF_GUILTY, "Ah. I should've realised Unferth would miss me.")
            npc(cat, "What's up?")
            npc(ChatAnim.SAD, "Sigh. I can't believe it but I've fallen for Neite!")
            player(ChatAnim.THINKING, "Neite...now, I'm sure I've heard that name before...")
            npc(ChatAnim.HAPPY, "What a beauty she is! It's the way the shimmer from the hot sand makes her eyes sparkle, the way she flicks her tail as she leaps gracefully across the pyramids, the way she cleans herself after a good rat. As you humans")
            npc(ChatAnim.HAPPY, "would say, she's the cat's whiskers. Oh how I long to be curled up with her in front of a log fire and a big bowl of tuna. Menaphos would be a great place to start a family.")
            npc(ChatAnim.AMAZED, cat, "Wow! He's got it bad! Real bad! I never thought I'd see the day!")
            npc(ChatAnim.SAD, "I know but there is something about her. The way she...well, it's everything! Oh, the hidden pain of love. Love lies not with the eyes but with the mind, and therefore is the winged Cupid painted blind.")
            player(ChatAnim.DISGUSTED, "I'm starting to feel sick...")
            npc(ChatAnim.SAD, "I haven't been home because I've wanted to be alone.")
            npc(cat, "Does Neite feel the same way about you?")
            npc(ChatAnim.SAD, "She said she has feelings for me but would never get involved with someone like me that has no family or status.")
            npc(cat, "Don't you know who your parents are?")
            npc("All I know is that Gertrude found me on her doorstep one day. She looked after me when I was a kitten.")
            player(ChatAnim.THINKING, "The crazy cat lady?")
            npc(cat, "Don't you have any memory of your parents?")
            npc(ChatAnim.SAD, "Nothing! The furthest back I can remember is Gertrude looking after me.")
            exec { player, _ -> ATailOfTwoCats.setStage(player, FOUND_BOB) }
            npc(ChatAnim.HAPPY, cat, "@name let's go and talk to Gertrude! Perhaps she knows who Bob's parents are!")
            player(ChatAnim.ANNOYED, "Do I look like a match maker?!")
            npc(ChatAnim.HAPPY, cat, "Come on! We can help Bob!")
            goto("end")

        label("lovesick")
            player("Hi Bob!")
            npc(ChatAnim.SAD, "Hmph...Oh Neite...My bounty is as boundless as the sea, my love as deep. The more I give to thee, the more I have, for both are infinite.")
            npc(ChatAnim.WORRIED, cat, "OK OK... This is becoming dangerous. If we don't do something he will probably implode! We'll go to Gertrude and ask if she knows who your parents are!")
            goto("end")

        label("robert")
            player("Hi Bob!")
            npc(ChatAnim.ASKING, "Did you find out who my parents are?")
            player(ChatAnim.HALF_GUILTY, "Not exactly...")
            npc(ChatAnim.HAPPY, cat, "We think you are... or used to be... Robert the Strong!")
            npc(ChatAnim.THINKING, "Robert the who?")
            player(ChatAnim.ROLLING_EYES, "I thought this was stupid.")
            npc(cat, "Robert the Strong was a great hero, you have no memory of him?")
            npc(ChatAnim.SAD, "No... I'm afraid not.")
            npc(cat, "Does a black panther called Odysseus ring any bells?")
            npc(ChatAnim.SAD, "No...")
            npc(cat, "What about the dragonkin? A vicious race of bird like creatures?")
            npc(ChatAnim.SAD, "Nothing...")
            player("Looks like theres nothing else we can do puss.")
            npc(ChatAnim.ANNOYED, cat, "I'm not done yet!")
            npc(cat, "Do you remember when you were hypnotised by the Devourer?")
            player(ChatAnim.ANNOYED, "Well no... I was hypnotised!")
            npc(ChatAnim.LAUGH, cat, "Hehe!")
            npc(cat, "The Sphinx understood how you were hypnotised, it might be able to access Bob's memories of Robert the Strong.")
            player(ChatAnim.THINKING, "Sounds crazy... guess it might work!")
            exec { player, _ -> ATailOfTwoCats.setStage(player, TOLD_BOB) }
            npc(cat, "Bye for now Bob, we're going to speak to the Sphinx.")
            npc("Bye.")
            goto("end")

        label("sphinx_yet")
            player("Hi Bob!")
            npc(ChatAnim.ASKING, "Have you been to the Sphinx yet?")
            npc(cat, "No we haven't. Come on @name, let's go.")
            goto("end")

        label("holiday")
            player(ChatAnim.HAPPY, "Hi Bob! How's it hang... going?")
            npc(ChatAnim.HAPPY, "Wonderful! Neite and I have been all over Gielinor! We 'borrowed' a magic carpet...")
            exec { player, _ ->
                closeDialogue(player)
                HolidayCutscene(player).start()
                loadLabel(player, "end")
            }

        label("back")
            player("Hi Bob!")
            npc(ChatAnim.HAPPY, "Hello, @name!")
            npc(cat, "We better put Unferth out of his misery and tell him that Bob is safe.")
            player("Alrighty then!")
            goto("end")

        label("toy")
            player("Hi Bob! Do you have another one of those mouse toys? I lost mine.")
            npc(ChatAnim.THINKING, "Hi @name. Mouse toy?")
            player("You know, a fake mouse on a string.")
            npc("Oh, you mean an ACTD.")
            player(ChatAnim.THINKING, "Eh?")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "toy_full") }
            npc("An Advanced Combat Training Device, every cat should have one. Here's another one.")
            exec { player, _ -> addItemOrDrop(player, MOUSE_TOY) }
            player(ChatAnim.HAPPY, "Thanks Bob! You're the best!")
            npc(ChatAnim.HAPPY, "You're welcome!")
            goto("end")

        label("toy_full")
            npc("An Advanced Combat Training Device, every cat should have one. Here's another one.")
            player("I don't have the space, one second.")
            goto("end")

        label("father")
            npc("Hi, my name is Bob.")
            npc(ChatAnim.HAPPY, cat, "Hello Bob!")
            player(ChatAnim.THINKING, "Do you two know each other?")
            npc(ChatAnim.THINKING, cat, "I don't think so...")
            npc("Yes you do. Dive deep, search your feelings.")
            npc(cat, "OK, I will try.")
            player(ChatAnim.ASKING, "What's up puss?")
            npc("If only you knew the power of Bob. Your master never told you who your real father was, did he?")
            npc(ChatAnim.EXTREMELY_SHOCKED, cat, "No, but what's that got to do with... no, nooooooo! It cannot be!!")
            npc("Yes. I am your father!")
            npc(ChatAnim.EXTREMELY_SHOCKED, cat, "That's impossible!!")
            npc("You can destroy Zamorak. He has foreseen this. It is your destiny. Join me, and together we can rule this place as father and son.")
            npc(ChatAnim.AFRAID, cat, "OK dad, maybe later, you're scaring me!")
            player("I think that's about enough of that. I'm off.")
            goto("end")

        label("bank")
            npc(ChatAnim.ASKING, "@name, why do you keep your cat in the bank?")
            player("I thought it was too dangerous to bring it out with me.")
            player("Or, I could let the poor thing get butchered! Is that what you want?")
            npc(ChatAnim.ANGRY, "Butchered!!! I think not. Cats are easily as tough as sheep. Cats were the second thing Guthix brought here, after sheep of course.")
            player(ChatAnim.THINKING, "Weird. I thought Gnomes and the Dwarves were the first ones. Oh well back to school for me.")
            goto("end")

        label("standard")
            player("Hi Bob!")
            npc(ChatAnim.SAD, "Hmm... Wish I had a cat to talk to.")
            npc(ChatAnim.AMAZED, "Erm, hello? Can you understand me?")
            player(ChatAnim.HAPPY, "I certainly can. I am wearing this amulet I got in Sophanem!")
            npc("Ah so you've met some of the local felines. Wise and confusing, those Sphinges.")
            player(ChatAnim.AMAZED, "Wow!! You know the plural of Sphinx!! What else do you know?")
            npc(ChatAnim.HAPPY, "All sorts of stuff! I pick up no end of comments on my travels. Want to hear one?")
            player(ChatAnim.HAPPY, "I certainly do. Share your wisdom Bob!")
            goto("wisdom")

        label("alternative")
            options(
                DialogueOption("tricks", "Hi Bob, how's tricks?"),
                DialogueOption("advice", "Speak to me, Bob! Give me some wise words of advice!")
            )

        label("tricks")
            npc("Tricks? Dogs are for tricks! Cats are for admiring and fussing over.")
            player("OK then, how about a joke instead?")
            npc("Woof woof. Yip yip!")
            player(ChatAnim.THINKING, "Excuse me?")
            npc(ChatAnim.LAUGH, "Ah, don't mind me. I am learning a second language!")
            player(ChatAnim.ANNOYED, "No, you don't understand. I wanted to hear a joke.")
            npc("Sigh... OK. Did you hear about the cat who drank 10 bowls of milk? He set a new lap record.")
            player("Did he? Wow. What about this joke then?")
            npc(ChatAnim.ANNOYED, "Are you trying to be funny?")
            player("No, that's your job isn't it?")
            npc(ChatAnim.ANGRY, "Grrrowl. OK, last try. What do you call a cat that lives in an igloo?.... An Eskimew!")
            player(ChatAnim.ROLLING_EYES, "An Eskimew... That's not funny. I waited all this time for that? Sheesh.")
            npc(ChatAnim.SAD, "You know, sometimes I wonder why I still bother with this place. It's just not the same since the humans arrived.")
            goto("end")

        label("advice")
            npc("Advice you want eh? Well, I could just enlighten you with a snippet of my vast knowledge.")
            player(ChatAnim.HAPPY, "That would be fantastic! I heard you were very very wise indeed.")
            npc("Well, I think I will let you decide that.")
            player("OK, bamboozle me with your intelligence!")

        label("wisdom")
            exec { player, npc -> openDialogue(player, ChatLines(BobChat.WISDOM.random()), npc); loadLabel(player, "end") }

        label("end")
    }

    private fun hasMouseToy(player: Player) = inInventory(player, MOUSE_TOY) || inEquipment(player, MOUSE_TOY) || inBank(player, MOUSE_TOY)
}

class GertrudeTwoCatsDialogue : DialogueLabeller() {
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        options(
            DialogueOption("parents", "Ask about Bob's parents.", skipPlayer = true),
            DialogueOption("else", "Talk about something else.", skipPlayer = true)
        )

        label("else")
            exec { player, npc -> if (!content.quest.ratcatchers.RcTalk.gertrude(player, npc)) openOwn(player, npc); loadLabel(player, "end") }

        label("parents")
            exec { player, _ -> if (stage(player) >= ASKED_GERTRUDE) loadLabel(player, "again") }
            player(ChatAnim.HAPPY, "Hello again Gertrude!")
            npc(ChatAnim.HAPPY, "Welcome back adventurer! How is your cat?")
            exec { player, _ -> if (!ATailOfTwoCats.wearingCatspeak(player)) loadLabel(player, "meow") }
            npc(ChatAnim.HAPPY, cat, "I'm fine thanks.")
            player("He says he's fine.")
            npc("What can I do for you then? I hope it's not about death runes. I heard a terrible rumour you know.")
            player(ChatAnim.HALF_GUILTY, "Death runes? No idea.... No, it's not that. I, erm...")
            npc("Come on, spit it out.")
            player(ChatAnim.HALF_GUILTY, "This is going to sound silly...")
            npc(ChatAnim.LAUGH, "Why, are you going to talk in a stupid accent? Go on, try me.")
            player("Ok... Well... Do you know who Bob's parents are?")
            npc(ChatAnim.THINKING, "Bob.... you mean the big tomcat who hangs around the Heroes' guild? No, I'm afraid I don't know a lot about him. People round here know I care for sick and abandoned animals, and one day I found a basket with")
            npc(ChatAnim.HAPPY, "a kitten inside it left on my doorstep. I brought him up as best I could and he soon learnt to take care of himself. He really was an amazing little thing. There was this one time when.....")
            npc(ChatAnim.ANNOYED, cat, "We don't have time for this, Bob could be in trouble! Tell her to get on with it.")
            npc(ChatAnim.WORRIED, "Crumbs! Your cat's quite noisy isn't it? Is everything OK?")
            player(ChatAnim.WORRIED, "No, it's erm... It needs to be taken to the vets, URGENTLY. For an emergency AMPUTATION!")
            npc(ChatAnim.ANGRY, cat, "I do hope you're joking. These claws are real you know, none of your bronze nonsense.")
            player("See, it just can't stop howling. Allergic to cat hair apparently. Anyway, you were talking about Bob's parents.")
            npc(ChatAnim.HALF_GUILTY, "Oh was I... Oh yes, well, I'm afraid I don't know anything about them adventurer.")
            npc(ChatAnim.THINKING, cat, "Hang on, maybe this is something to do with the legend... yes, it just might. Have you ever heard of Robert the Strong?")
            player(ChatAnim.THINKING, "Vaguely?")
            npc(cat, "Ask Gertrude if she knows anything.")
            player("Hmm... Gertrude, do you know anything of the legend, Robert the Strong?")
            exec { player, _ -> ATailOfTwoCats.setStage(player, ASKED_GERTRUDE) }
            npc("No, sorry. If it's a legend, it's Reldo you need to talk to. He's in Varrock palace library, knows all about that kind of thing.")
            npc(ChatAnim.HAPPY, cat, "Good old Gertrude! Come on, lets go.")
            player(ChatAnim.THINKING, "But...")
            npc(cat, "I'll explain later!")
            goto("end")

        label("meow")
            npc(cat, "Meow.")
            player(ChatAnim.THINKING, MEOW_NOT_WORN)
            goto("end")

        label("again")
            player(ChatAnim.HAPPY, "Hello Gertrude!")
            npc("Greetings adventurer, have you spoken to Reldo in the palace library about Robert the Strong?")
            player("Not yet.")
            exec { player, _ -> if (!ATailOfTwoCats.wearingCatspeak(player)) loadLabel(player, "end") }
            npc(cat, "Come on, lets go.")

        label("end")
    }
}

class ReldoTwoCatsDialogue : DialogueLabeller() {
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        npc("Hello there, @name.")
        exec { player, _ -> if (stage(player) >= ASKED_RELDO) loadLabel(player, "again") }
        options(
            DialogueOption("question", "I have a cat related question."),
            DialogueOption("trade", "Do you have anything to trade?", skipPlayer = true),
            DialogueOption("end", "I'd better get going.")
        )

        label("trade")
            exec { player, npc -> openOwn(player, npc); loadLabel(player, "end") }

        label("question")
            npc(ChatAnim.ASKING, "Yes?")
            player(ChatAnim.HALF_GUILTY, "Well...")
            exec { player, _ -> if (!ATailOfTwoCats.wearingCatspeak(player)) loadLabel(player, "meow") }
            npc(cat, "Go on... ask him.")
            player("Okay, okay. I'm on it.")
            player(ChatAnim.ASKING, "Do you know anything about Robert the Strong?")
            npc(ChatAnim.THINKING, "Ah, Robert the Strong. There's some details on him in one of my books on the history of Gielinor. Let's see now...")
            npc("Fourth Age... Popular Lore... Ah here we are, Robert the Strong!")
            npc("'Not much is known about the hero called Robert the Strong. Most folk tales describe him as being taller than the tallest human and far stronger than the strongest warrior.'")
            npc("'He wields a six foot tall longbow and travels with his faithful panther, Odysseus. He is said to have had a personal crusade against the dragonkin...'")
            player(ChatAnim.ASKING, "Dragonkin?")
            npc("I'm coming to that.")
            npc("'The stories tell of the dragonkin being an intelligent race of bird-like creatures that walked rather than using their wings. They are said to be immortal, but cannot reproduce.'")
            npc("'Because of this, they became very afraid of death and shunned all other races.'")
            npc("'Some even say the dragonkin made corrupted versions of themselves for protection, what we now know as dragons. However, this has never been proven.'")
            player(ChatAnim.THINKING, "Hmm... Doesn't sound very believable.")
            npc("There's no doubt that some elements of these tales have been overexaggerated for storytelling purposes, but you should be careful of outright dismissing them.")
            npc("Robert the Strong is a name that often comes up in stories from the Fourth Age. There's no reason not to believe that these folk tales are based on events that actually happened.")
            player("Thank you Reldo, you've been most... helpful.")
            player(ChatAnim.THINKING, "That was a nice tale for mothers to tell their children, but I don't see how this helps Bob?")
            npc(cat, "Don't you think it's odd that no one knows where Bob came from?")
            player(ChatAnim.THINKING, "I guess, but he's just a cat... right?")
            npc(ChatAnim.ANNOYED, cat, "I'd hoped you would've understood by now that there's more to cats than humans believe!")
            player("Ok, ok! I get your point, after all I'm being dragged round Gielinor by... my cat!")
            npc(ChatAnim.HAPPY, cat, "I wouldn't say dragged... let's call it a partnership!")
            player("Ok!")
            player(ChatAnim.THINKING, "So are you saying that Robert the Strong is... is...")
            player(ChatAnim.AMAZED, "Bob?!")
            exec { player, _ -> ATailOfTwoCats.setStage(player, ASKED_RELDO); setVarbit(player, 1036, 1, true) }
            npc(ChatAnim.HAPPY, cat, "Let's ask Bob!")
            player(ChatAnim.HAPPY, "Let's go!")
            goto("end")

        label("meow")
            npc(cat, "Meow.")
            player(ChatAnim.THINKING, MEOW_NOT_WORN)
            goto("end")

        label("again")
            options(
                DialogueOption("about", "So, about Robert the Strong..."),
                DialogueOption("trade", "Do you have anything to trade?", skipPlayer = true),
                DialogueOption("end", "I'd better get going.")
            )

        label("about")
            npc(ChatAnim.ASKING, "Yes?")
            exec { player, _ -> if (ATailOfTwoCats.wearingCatspeak(player)) loadLabel(player, "about_cat") }
            player("Never mind, I've found out enough now, I should go back to Bob.")
            goto("end")

        label("about_cat")
            npc(cat, "We've found out enough now, we should go back to Bob.")
            player("Ok.")

        label("end")
    }
}

class SphinxTwoCatsDialogue : DialogueLabeller() {
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        options(
            DialogueOption("help", "Ask the Sphinx for help for Bob.", skipPlayer = true),
            DialogueOption("else", "Talk about something else.", skipPlayer = true)
        )

        label("else")
            exec { player, npc -> DialogueLabeller.open(player, SphinxDialogue(), npc); loadLabel(player, "end") }

        label("help")
            exec { player, _ -> if (stage(player) >= CHORES) loadLabel(player, "chores") }
            player("Good day.")
            npc("What is it human?")
            player(ChatAnim.WORRIED, "Sphinx, we need your help!")
            exec { player, _ -> if (!ATailOfTwoCats.wearingCatspeak(player)) loadLabel(player, "meow") }
            npc(cat, "Yes, please help!")
            npc("Very well, I see you have a close relationship with your cat, I will help you if I can.")
            npc(ChatAnim.ASKING, "What is the problem?")
            player(ChatAnim.HAPPY, "Thank you!")
            player("Bob is in love with Neite but we need to prove that he used to be Robert the Strong before she will have anything to do with him!")
            npc(ChatAnim.ANNOYED, "Slow down human!")
            npc(ChatAnim.AMAZED, "Bob has fallen in love?")
            npc(ChatAnim.THINKING, "This I did not foresee!")
            npc(ChatAnim.ASKING, "Who is this Robert the Strong that you speak of?")
            player("He was a mighty hero!")
            npc(ChatAnim.ANNOYED, "Human myths interest me not.")
            npc(cat, "Robert the Strong was no ordinary human though!")
            npc(ChatAnim.THINKING, "It is true that there is something about Bob... there is the mark of power on him, I have ignored it for too long.")
            player(ChatAnim.WORRIED, "But Bob has no memory of this!")
            npc("Then it is the time for action!")
            npc("Come with me into the desert so we are not disturbed.")
            options(
                DialogueOption("view", "View the cutscene (5 mins 20 secs).", skipPlayer = true),
                DialogueOption("skip", "Skip cutscene and view summary.", skipPlayer = true)
            )

        label("view")
            exec { player, _ ->
                closeDialogue(player)
                SphinxMemoryCutscene(player).start()
                loadLabel(player, "end")
            }

        label("skip")
            // not in the transcript (its summary is marked missing): the summary is written from the cutscene's lines
            line("The Sphinx summons Bob and hypnotises him. Deep in his memory Bob", "remembers a dark tower, a panther called Odysseus, and his name:", "Robert. As Robert the Strong he fought a dragonkin and won.")
            line("The Sphinx summons Neite and tells her Bob is, or was, Robert the", "Strong. Neite whispers in Bob's ear, and the two go away together", "for a few days, leaving you to look after Unferth.")
            exec { player, _ -> TwoCatsListeners.giveChores(player) }
            item(Item(ATailOfTwoCats.CHORES_LIST), "Bob has given you a list of chores to help look after Unferth.")
            goto("end")

        label("meow")
            npc(cat, "Meow.")
            player(ChatAnim.THINKING, MEOW_NOT_WORN)
            goto("end")

        label("chores")
            player("Good day.")
            npc(ChatAnim.ASKING, "Have you completed the chores that Bob asked you to?")
            player("Not yet.")
            exec { player, _ -> if (!ATailOfTwoCats.wearingCatspeak(player)) loadLabel(player, "end") }
            npc(cat, "Come on!")

        label("end")
    }
}

/** After the memory: the Sphinx offers the trip home. */
class SphinxTeleportDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(1990, "@name, since you are to look after Unferth, shall I teleport you to his house?")
        options(
            DialogueOption("yes", "Yes, teleport me to Unferth's house.", skipPlayer = true),
            DialogueOption("no", "No thanks, I'll stay in Sophanem.", skipPlayer = true)
        )
        label("yes")
            exec { player, _ -> teleport(player, TwoCatsListeners.UNFERTH_DOOR) }
        label("no")
            item(Item(ATailOfTwoCats.CHORES_LIST), "Bob has given you a list of chores to help look after Unferth.")
    }
}

/** The Sphinx has the quest to talk about: from the help Bob needs until his chores are done. */
fun sphinxAnswers(player: Player) = stage(player) in TOLD_BOB until CURED && ATailOfTwoCats.hasCat(player)

class ApothecaryTwoCatsDialogue : DialogueLabeller() {
    private val title get() = getAttribute(player!!, "twocats:title", "Doctor")
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        exec { player, _ -> if (stage(player) == GOT_HAT && ATailOfTwoCats.hasHat(player)) loadLabel(player, "again") }
        npc("I am the Apothecary. I brew potions. Do you need anything specific?")
        options(
            DialogueOption("potions", "Can you make potions for me?", skipPlayer = true),
            DialogueOption("quest", "Talk about A Tail of Two Cats.", skipPlayer = true),
            DialogueOption("potions", "Talk about something else.", skipPlayer = true)
        )

        label("potions")
            exec { player, npc -> openOwn(player, npc); loadLabel(player, "end") }

        label("quest")
            exec { player, _ -> if (stage(player) >= GOT_HAT) loadLabel(player, "lost") }
            player("Hello Apothecary, Unferth has fallen ill. Could you go and see him please?")
            npc(ChatAnim.ANNOYED, "That Unferth! Honestly, I have been to see him more times than my Mother's hair has fallen out!")
            npc(ChatAnim.ANNOYED, cat, "I never did like that guy!")
            player("I'm beginning to agree with you!")
            player(ChatAnim.ASKING, "What can I do with Unferth?")
            npc(ChatAnim.LAUGH, cat, "I have a few suggestions!")
            npc("It's quite simple. Unferth is what we call a hypochondriac; he isn't ill but he thinks he is. All you need to do is convince him you are a Doctor or a Nurse and give him a potion to make him 'better'.")
            player(ChatAnim.ASKING, "How do I make Unferth believe I am a Doctor or Nurse?")
            npc("Easy, make sure you are dressed in white robes and take one of these hats to wear.")
            // the transcript gives both outcomes but not the choice's labels
            options(
                DialogueOption("doctor", "Doctor's hat.", skipPlayer = true),
                DialogueOption("nurse", "Nurse hat.", skipPlayer = true),
                title = "Which hat?"
            )

        label("doctor")
            exec { player, _ -> addItemOrDrop(player, DOCTORS_HAT); setAttribute(player, "twocats:title", "Doctor"); ATailOfTwoCats.setStage(player, GOT_HAT) }
            item(Item(DOCTORS_HAT), "The Apothecary has given you a Doctor's Hat.")
            goto("vial")

        label("nurse")
            exec { player, _ -> addItemOrDrop(player, NURSE_HAT); setAttribute(player, "twocats:title", "Nurse"); ATailOfTwoCats.setStage(player, GOT_HAT) }
            item(Item(NURSE_HAT), "The Apothecary has given you a Nurse's Hat.")
            goto("vial")

        label("vial")
            npc("Then all you need to do is give him a vial of water and he'll take it thinking it's a cure potion.")
            player(ChatAnim.LAUGH, "Haha!")
            player(ChatAnim.HAPPY, "I always wanted to be a $title!")
            goto("end")

        label("lost")
            player(ChatAnim.HALF_GUILTY, "Hello Apothecary, I've lost that hat you gave me.")
            npc("No problem, I get plenty of these from Gielinor Hospital Supplies.")
            options(
                DialogueOption("doctor2", "Doctor's hat.", skipPlayer = true),
                DialogueOption("nurse2", "Nurse hat.", skipPlayer = true),
                title = "Which hat?"
            )

        label("doctor2")
            exec { player, _ -> addItemOrDrop(player, DOCTORS_HAT) }
            item(Item(DOCTORS_HAT), "The Apothecary has given you a Doctor's Hat.")
            goto("end")

        label("nurse2")
            exec { player, _ -> addItemOrDrop(player, NURSE_HAT) }
            item(Item(NURSE_HAT), "The Apothecary has given you a Nurse's Hat.")
            goto("end")

        label("again")
            player("Hello Apothecary.")
            npc(ChatAnim.ASKING, "Have you been to 'cure' Unferth by dressing up in white robes, wearing the hat and giving him a vial of water?")
            player(ChatAnim.HAPPY, "That's what I was going to do! Thanks, I'll see you later.")

        label("end")
    }
}

/** The Apothecary talks of the quest while Unferth is ill, and gives a lost hat back for good. */
fun apothecaryAnswers(player: Player) = stage(player).let { it == UNFERTH_ILL || (it >= GOT_HAT && !ATailOfTwoCats.hasHat(player)) || (it == GOT_HAT) }

/** Your own cat, while you look after Unferth. */
class CatChoresDialogue : DialogueLabeller() {
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        options(
            DialogueOption("chores", "Ask about the chores Bob set you to do.", skipPlayer = true),
            DialogueOption("end", "Ask about something else.", skipPlayer = true)
        )

        label("chores")
            exec { player, _ -> if (stage(player) >= CHORES_DONE) loadLabel(player, "done_all") }
            options(
                DialogueOption("house", "What do I have to do for 'Tidy House'?"),
                DialogueOption("warm", "What do I have to do for 'Warm Human'?"),
                DialogueOption("feed", "What do I have to do for 'Feed Human'?"),
                DialogueOption("tidy", "What do I have to do for 'Tidy Human'?"),
                DialogueOption("garden", "What do I have to do for 'Tend Garden'?")
            )

        label("house")
            exec { player, _ -> if (getVarbit(player, VB_BED) == 1) loadLabel(player, "done") }
            npc(cat, "Look round the house for anything messy that needs to be put right.")
            goto("end")

        label("warm")
            exec { player, _ -> if (getVarbit(player, VB_FIRE) == 2) loadLabel(player, "done") }
            npc(cat, "Theres only one source of warmth in the house, I suggest you use it.")
            goto("end")

        label("feed")
            exec { player, _ -> if (getVarbit(player, VB_TABLE) == 4) loadLabel(player, "done") }
            npc(cat, "There's a table with empty dishes, I think they need refilling.")
            player(ChatAnim.ASKING, "What does Unferth eat?")
            npc(cat, "I've no idea, perhaps you can find out.")
            goto("end")

        label("tidy")
            exec { player, _ -> if (getVarbit(player, VB_HAIR) == 8) loadLabel(player, "done") }
            npc(cat, "Have you noticed that Unferth's hair has grown rather long?")
            player(ChatAnim.ASKING, "Do you know where I can get some scissors?")
            npc(ChatAnim.LAUGH, cat, "It's so long I should think you'd need shears to cut it!")
            goto("end")

        label("garden")
            exec { player, _ ->
                val p = getVarbit(player, VB_PATCH)
                if (p == 8) loadLabel(player, "done") else if (p >= 3) loadLabel(player, "weeded")
            }
            npc(cat, "Check the garden to see if anything needs tending.")
            goto("end")

        label("weeded")
            npc(cat, "Check the garden to see if anything needs tending.")
            player(ChatAnim.ASKING, "I've weeded the garden, now what?")
            npc(cat, "I'm sure there should be something growing in the garden.")
            goto("end")

        label("done")
            npc(ChatAnim.HAPPY, cat, "You've finished that chore.")
            goto("end")

        label("done_all")
            player("So. Now what?")
            npc(cat, "You've done all the chores so you should see if Unferth needs anything else done.")

        label("end")
    }
}

/** Your cat, when the last chore is done. */
class ChoresFinishedDialogue : DialogueLabeller() {
    private val cat get() = ATailOfTwoCats.catHead(player!!)
    override fun addConversation() {
        npc(ChatAnim.HAPPY, cat, "Well done, that's all the chores finished!")
        npc(cat, "Let's talk to Unferth to see if there's anything else we can do.")
    }
}

/** Neite, in Sophanem before the quest and by Unferth's house after it (OSRS NPC transcript, 2006 lines only). */
class NeiteDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (stage(player) >= CURED) loadLabel(player, "after") }
        player(ChatAnim.ASKING, "Hello. What's your name?")
        npc(ChatAnim.ANNOYED, "I shouldn't talk to strangers.")
        player(ChatAnim.HAPPY, "Well, my name is @name and I'm pleased to meet you. So, now that I'm not a stranger anymore, what's your name?")
        npc("Hmm... Nice to meet you, @name. I'm Neite.")
        options(
            DialogueOption("only", "How come you're the only cat around here?"),
            DialogueOption("doing", "What are you doing?"),
            DialogueOption("sphinx", "Do you talk to the Sphinx much?"),
            DialogueOption("end", "I'll leave you to it.")
        )

        label("only")
            npc("Oh there's far more than just me. The others are just shy. We do also get visitors from outside the city sometimes, like that Bob. He's quite a handsome beast...")
            player(ChatAnim.LAUGH, "Oh, I see. Romance is in the air, is it?")
            npc(ChatAnim.SAD, "Well, life here in the desert can be a lonely existence, even with all my busy work... Still, to be honest, he worries me.")
            player(ChatAnim.ASKING, "In what way?")
            npc("Well, I pride myself on my knowledge of the family lines of cats. Obviously, Bob features quite heavily in most family trees, but he himself has none!")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("Nobody is sure where he came from. Not even the Sphinx knows. It's just one of those mysteries.")
            player(ChatAnim.THINKING, "Interesting...")
            goto("end")

        label("doing")
            npc("I'm hunting frogs and locusts.")
            player(ChatAnim.ASKING, "Why? Do they taste good?")
            npc(ChatAnim.DISGUSTED, "Yuck! No, I would never debase myself to eat such filth.")
            player("I see you're a cat of taste then.")
            npc(ChatAnim.HAPPY, "I am a cat of high breeding! My family tree dates back before those of any ruler on Gielinor.")
            player(ChatAnim.ASKING, "What do you do with the frogs and locusts?")
            npc(ChatAnim.THINKING, "What do you mean by 'do'?")
            player("Well, seeing as you're hunting them, I thought you'd eat them too.")
            npc("No, no, I just hunt them, play with them for a bit and then kill them.")
            player(ChatAnim.WORRIED, "Isn't that a little evil?")
            npc("What's evil about a little destruction?")
            player("What isn't? You destroy and take away life. What good is there in that?")
            npc("Life can come from destruction too. Take a volcano. It will destroy all life that surrounds it, but it will also fertilise and enrich the surrounding earth.")
            npc("From that earth, more life will spring forth than there was in the first place.")
            player("How do you compare killing frogs to a volcano? A volcano has no choice about whether it explodes or not, but you do have a choice.")
            npc("I disagree. It's in my nature to prey on smaller life forms in the same way as it is in the volcanoes nature to explode.")
            goto("end")

        label("sphinx")
            npc("Not really. She is normally too wrapped up in preserving her immortality to be making conversation.")
            player(ChatAnim.ASKING, "So you don't like her then?")
            npc("Nothing of the sorts. I have nothing but respect for her.")
            player(ChatAnim.ASKING, "Why is that?")
            npc("Well, because her immortality is based on the fact that she keeps us cats safe. Her whole existence is dedicated to protecting us.")
            player(ChatAnim.THINKING, "That doesn't seem like much of a life.")
            npc("True. Life shouldn't be hoarded, but lived. Of course, don't tell her I said that, otherwise I'd have to be on the lookout for a new guardian.")
            goto("end")

        label("after")
            player(ChatAnim.HAPPY, "Hello again, Neite.")
            npc("Hello.")
            options(
                DialogueOption("where", "Where's Bob?"),
                DialogueOption("doing", "What are you doing?"),
                DialogueOption("sphinx", "Do you talk to the Sphinx much?"),
                DialogueOption("end", "I'll leave you to it.")
            )

        label("where")
            npc(ChatAnim.ROLLING_EYES, "Out gallivanting. I think he's hunting noobs in the Wilderness this time. You know what he's like.")
            player(ChatAnim.ASKING, "So, why aren't you out there with him?")
            npc("I like to roam as much as the next cat, but, every so often, I do like to come home.")
            player(ChatAnim.ASKING, "So, you and Bob haven't had an argument?")
            npc(ChatAnim.ANNOYED, "Who told you that?")
            player(ChatAnim.HALF_GUILTY, "Er... nobody.")

        label("end")
    }
}
