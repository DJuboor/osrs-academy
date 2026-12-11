package content.quest.mourningsendparti

import content.data.Quests
import content.quest.mourningsendparti.MourningsEndPartI.Companion.BROKEN_DEVICE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.COMPLETE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.DYE_SHEEP
import content.quest.mourningsendparti.MourningsEndPartI.Companion.FIXED_DEVICE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GET_DISGUISE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_AGREED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_FIXED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_FREE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_KNOWN
import content.quest.mourningsendparti.MourningsEndPartI.Companion.GNOME_TICKLED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.INSIDE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.IN_LLETYA
import content.quest.mourningsendparti.MourningsEndPartI.Companion.LETTER
import content.quest.mourningsendparti.MourningsEndPartI.Companion.POISON
import content.quest.mourningsendparti.MourningsEndPartI.Companion.POISONED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.REPORT
import content.quest.mourningsendparti.MourningsEndPartI.Companion.RIPPED_TROUSERS
import content.quest.mourningsendparti.MourningsEndPartI.Companion.ROTTEN_APPLE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.SIEVE
import content.quest.mourningsendparti.MourningsEndPartI.Companion.SOAP
import content.quest.mourningsendparti.MourningsEndPartI.Companion.STARTED
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TARNISHED_KEY
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TELEPORT_CRYSTAL
import content.quest.mourningsendparti.MourningsEndPartI.Companion.TROUSERS
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_DYE_CHAT
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_ELENA
import content.quest.mourningsendparti.MourningsEndPartI.Companion.VB_GNOME
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.item.Item

/*
 * Talk-to dialogues of Mourning's End Part I. There is no 2004 script for this quest and the OSRS transcript cannot be
 * fetched here, so the lines are written from the 2009 walkthrough and the quest helper: faithful in content and
 * voice, not word for word. Every option label the helper names is kept exactly.
 */

private const val Q = "mourning:"
private fun mep(player: core.game.node.entity.player.Player) = MourningsEndPartI.stage(player)

/** Eluned or Islwyn in the woods of Isafdar: the start, and the walk through the dense forest to Lletya. */
class RovingElfStartDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            removeAttribute(player, Q + "other")
            loadLabel(player, if (mep(player) >= STARTED) "ready" else "offer")
        }

        label("offer")
            npc(ChatAnim.HAPPY, "Hello again, friend. I had hoped our paths would cross: Arianwyn has been asking after you.")
            player(ChatAnim.ASKING, "Arianwyn? What does he want with me?")
            npc("He would rather say so himself. He waits in Lletya, our village hidden in the forest. Outsiders are not shown the way, but for you he makes an exception. Will you come?")
            options(
                DialogueOption("yes", "Yes."),
                DialogueOption("no", "Not right now."),
                DialogueOption("other", "I wanted to ask about something else.", skipPlayer = true)
            )

        label("yes")
            exec { player, _ -> if (!startQuest(player, Quests.MOURNINGS_END_PART_I)) loadLabel(player, "no_reqs") }
            npc("Good. The path through the trees is easy to lose, so stay close to me. Are you ready to leave?")
            options(
                DialogueOption("go", "I'm ready."),
                DialogueOption("later", "Give me a moment.")
            )

        label("ready")
            npc("Arianwyn is waiting in Lletya. Are you ready to follow me there?")
            options(
                DialogueOption("go", "I'm ready now."),
                DialogueOption("later", "Give me a moment."),
                DialogueOption("other", "I wanted to ask about something else.", skipPlayer = true)
            )

        label("go")
            npc(ChatAnim.HAPPY, "Then follow me, and mind the roots.")
            exec { player, _ ->
                MourningsEndPartI.setStage(player, IN_LLETYA)
                teleport(player, MourningsEndPartI.LLETYA)
                sendMessage(player, "The elf leads you along a hidden path through the dense forest to Lletya.")
            }

        label("later")
            npc("Find me in the woods when you are.")

        label("no")
            npc("As you wish. Find me when you have the time; he will not ask twice.")

        label("no_reqs")
            npc("On second thoughts, you are not ready for what he will ask of you. Come back when you are more experienced.")

        label("other")
            exec { player, _ -> setAttribute(player, Q + "other", true) }
            npc("Of course.")

        // their own conversation (crystal recharging, the seed shop) follows a tick after this one closes
        val elf = npc
        afterClose { player ->
            if (getAttribute(player, Q + "other", false)) {
                removeAttribute(player, Q + "other")
                if (elf != null) runTask(player, 1) { player.dialogueInterpreter.open(elf.id, elf) }
            }
        }
    }
}

class ArianwynDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (mep(player)) {
                0, STARTED -> "stranger"
                IN_LLETYA -> "briefing"
                GET_DISGUISE -> "disguise"
                INSIDE, DYE_SHEEP, POISON, POISONED -> "undercover"
                REPORT -> "report"
                else -> "complete"
            })
        }

        label("stranger")
            npc("Welcome to Lletya, traveller. Forgive me, there is much to do.")

        label("briefing")
            npc(ChatAnim.HAPPY, "Welcome to Lletya. I am glad Eluned found you: I have need of your skills again.")
            player(ChatAnim.ASKING, "What's the problem?")
            npc("The mourners of West Ardougne. Our scouts have watched their relief parties cross the Arandar pass, and they are no plague healers: they are elves of the Iorwerth clan, the same who hold Prifddinas.")
            player(ChatAnim.THINKING, "Elves? In West Ardougne? What would Lord Iorwerth want with a plague city?")
            npc("That is what I must know. No elf of ours could walk among them unknown, but a human in a mourner's clothes, his face behind a mask, might.")
            npc("Take a mourner on the pass, alone. Wear what he wears and carry what he carries, go to their headquarters in West Ardougne, and learn what they are doing there.")
            npc("I will give you a teleport crystal so that you can return here, and the trees at our gate will know you from now on. Will you do it?")
            options(
                DialogueOption("begin", "Okay, let's begin."),
                DialogueOption("wait", "I need more time to think.")
            )

        label("begin")
            exec { player, _ ->
                MourningsEndPartI.setStage(player, GET_DISGUISE)
                addItemOrDrop(player, TELEPORT_CRYSTAL)
            }
            item(Item(TELEPORT_CRYSTAL), "Arianwyn hands you a teleport crystal.")
            npc("The crystal will bring you to Lletya four times before it must be sung to again; Eluned can do that for you. Be careful on the pass: the mourners carry a draught that saps the strength of those they fight.")

        label("wait")
            npc("Do not take long. Every day they dig in deeper.")

        label("disguise")
            player("How do I get into the mourners' headquarters again?")
            npc("Kill one of the mourners crossing the Arandar pass and take everything he carries: mask, top, trousers, gloves, boots, cloak, and any papers.")
            npc("If the clothes are damaged, Oronwen our seamstress can mend cloth, and I am told the druids of Taverley have a soap that lifts any stain. Then walk in as one of them.")
            exec { player, _ ->
                if (!hasAnItem(player, arrayOf(6099, 6100, 6101, 6102, MourningsEndPartI.TINY_CRYSTAL)).exists()) {
                    addItemOrDrop(player, TELEPORT_CRYSTAL)
                    sendMessage(player, "Arianwyn gives you another teleport crystal.")
                }
            }

        label("undercover")
            npc(ChatAnim.ASKING, "You are among them? What have you learned?")
            player("Not enough yet. They have me running errands to prove myself.")
            npc("Then run them, however distasteful. Their trust is worth more to us than their good opinion. Come back when you know what they want with that city.")

        label("report")
            player("Arianwyn, I know what the mourners are doing.")
            npc(ChatAnim.ASKING, "Tell me.")
            player("There is no plague. They invented it, and they dye sheep and poison grain to keep the story alive, so that nobody looks at what they do under West Ardougne.")
            player("They are digging into the mountains. The head mourner spoke of a temple, and of raising the Dark Lord.")
            npc(ChatAnim.SAD, "Then it is worse than I feared. Lord Iorwerth seeks the Temple of Light, and the power our ancestors sealed beneath it.")
            npc("You have done more than I could have asked. Keep their trust: when they send for you again, we must know what they find. For now, take this with the thanks of Lletya.")
            exec { player, _ -> finishQuest(player, Quests.MOURNINGS_END_PART_I) }

        label("complete")
            npc(ChatAnim.HAPPY, "Lletya is open to you, friend. Report regularly to the head mourner, and come to me when they send for you again.")
    }
}

/** Oronwen, Lletya's seamstress, while the ripped trousers need mending. */
class OronwenMendDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val due = getAttribute(player, MourningsEndListeners.MENDING, 0)
            loadLabel(player, if (due == 0) "greet" else if (platform.clock.GameClock.millis() / 1000 >= due) "collect" else "working") // academy: game clock
        }

        label("working")
            npc("I am still stitching your trousers. Give me a minute; fine work will not be hurried.")

        label("collect")
            exec { player, _ ->
                removeAttribute(player, MourningsEndListeners.MENDING)
                addItemOrDrop(player, TROUSERS)
            }
            item(Item(TROUSERS), "Oronwen hands you the trousers, a patch of fur and silk stitched neatly into the tear.")
            npc(ChatAnim.HAPPY, "There. Good as new, or near enough for a mourner. I sell dyes too, if you have need of them.")

        label("greet")
        npc(ChatAnim.HAPPY, "Hello, can I help?")
        options(
            DialogueOption("shop", "Yes please. What are you selling?"),
            DialogueOption("mend", "Do you mend clothes?"),
            DialogueOption("bye", "No thanks.")
        )

        label("shop")
            exec { player, npc -> runTask(player, 1) { npc.openShop(player) } }

        label("mend")
            npc("I do. What is it that needs mending?")
            player("These trousers. They got a little ripped in a fight.")
            npc(ChatAnim.THINKING, "Mourner's trousers... I will not ask. I can patch them so that nobody will know, but I will need a bear fur and two pieces of silk to match the cloth.")
            exec { player, _ ->
                if (!inInventory(player, RIPPED_TROUSERS) || !inInventory(player, MourningsEndPartI.BEAR_FUR) || !inInventory(player, MourningsEndPartI.SILK, 2)) loadLabel(player, "missing")
            }
            options(
                DialogueOption("give", "I have all I need to mend my trousers."),
                DialogueOption("bye", "I'll come back later.")
            )

        label("missing")
            player("I'll come back when I have the trousers, a bear fur and two silk.")

        label("give")
            exec { player, _ ->
                if (removeItem(player, Item(RIPPED_TROUSERS)) && removeItem(player, Item(MourningsEndPartI.BEAR_FUR)) && removeItem(player, Item(MourningsEndPartI.SILK, 2))) {
                    setAttribute(player, MourningsEndListeners.MENDING, (platform.clock.GameClock.millis() / 1000).toInt() + 60) // academy: game clock
                } else loadLabel(player, "missing")
            }
            line("You hand Oronwen the trousers, the fur and the silk.")
            npc("Leave them with me. Come back in a minute and they will be ready.")

        label("bye")
            npc("Come back any time.")
    }
}

/** Tegid at his washing in Taverley, while the bloody top needs cleaning. */
class TegidSoapDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("So, you're doing laundry, eh?")
        npc("Yeah. What is it to you?")
        player(ChatAnim.ASKING, "I've got a top with blood all over it. How do you get your robes so clean?")
        npc("My soap. Made it myself, there's nothing like it. Lifts anything.")
        player(ChatAnim.HAPPY, "Could I borrow some?")
        npc("No. It took me weeks to make and there's barely enough for my own robes. Now leave me be.")
        player(ChatAnim.THINKING, "(He keeps it in that laundry basket...)")
    }
}

class LaundryBasketDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("Among the robes in the basket is a bar of Tegid's soap.")
        options(
            DialogueOption("steal", "Steal the soap.", skipPlayer = true),
            DialogueOption("leave", "Leave it alone.", skipPlayer = true)
        )

        label("steal")
            exec { player, _ -> if (!addItem(player, SOAP)) loadLabel(player, "full") }
            item(Item(SOAP), "You slip the soap out of the basket.")
            npc("Hey! Was that my... no, I must have left it at home.")

        label("full")
            line("You have no room for the soap.")

        label("leave")
            line("You leave the basket alone.")
    }
}

/** The head mourner in the headquarters' basement: he gives both jobs and, at the end, the truth. */
class HeadMournerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = mep(player)
            loadLabel(player, when {
                !MourningsEndPartI.wearingGear(player) -> "intruder"
                stage < GET_DISGUISE -> "busy"
                stage <= INSIDE -> if (stage == INSIDE || inInventory(player, LETTER)) "letter" else "no_letter"
                stage == DYE_SHEEP -> when {
                    MourningsEndPartI.sheepDyed(player) == 4 -> "sheep_done"
                    getVarbit(player, VB_GNOME) >= GNOME_FIXED -> "sheep_reminder"
                    else -> "gnome_reminder"
                }
                stage == POISON -> "poison_reminder"
                stage == POISONED -> "poison_done"
                else -> "regular"
            })
        }

        label("intruder")
            npc(ChatAnim.ANGRY, "Who are you? You're no mourner. Get out of here before I call the guards!")

        label("busy")
            npc("Not now, I'm busy.")

        label("no_letter")
            npc(ChatAnim.ASKING, "A new face. Where are your papers, recruit?")
            player("I... must have left them upstairs.")
            npc("Then fetch them. Nobody works down here without a letter of recommendation.")

        label("letter")
            exec { player, npc -> MourningsEndListeners.closeUp(player, npc) }
            npc(ChatAnim.ASKING, "A new face. You have papers, I take it?")
            player("Yes sir. Here is my letter of recommendation.")
            exec { player, _ -> removeItem(player, Item(LETTER)) }
            npc("Hmm... 'a loyal and capable recruit'. Good, we are short-handed. Welcome to the death guard.")
            player(ChatAnim.ASKING, "What exactly is it that we do here, sir?")
            npc("We keep this city believing in its plague, and we keep everyone else out of it. Fear does most of the work, but fear needs feeding.")
            npc("Some time ago we dyed four of Farmer Brumty's sheep and let it be known they carried the sickness. It worked very well, but the dye is washing out, and questions will follow.")
            npc("We dyed them with a device a gnome built for us. It has broken, and the gnome refuses to mend it, however much the lads tickle him. He is on the rack in the next room.")
            npc("Your first job: get that device working and dye those sheep again, each flock its proper colour: red, green, blue and yellow. Here is the device, and the key to the gnome's room.")
            exec { player, _ ->
                MourningsEndPartI.setStage(player, DYE_SHEEP)
                addItemOrDrop(player, BROKEN_DEVICE)
                addItemOrDrop(player, TARNISHED_KEY)
            }
            item(Item(BROKEN_DEVICE), Item(TARNISHED_KEY), "The head mourner gives you a broken device and a tarnished key.")

        label("gnome_reminder")
            npc("The sheep, recruit. Get the gnome next door to mend that device. He is stubborn, but everyone has a weakness.")
            exec { player, _ ->
                if (!hasAnItem(player, TARNISHED_KEY).exists()) { addItemOrDrop(player, TARNISHED_KEY); sendMessage(player, "The head mourner gives you another tarnished key.") }
                if (!hasAnItem(player, BROKEN_DEVICE).exists() && !hasAnItem(player, FIXED_DEVICE).exists()) { addItemOrDrop(player, BROKEN_DEVICE); sendMessage(player, "The head mourner gives you another broken device.") }
            }

        label("sheep_reminder")
            npc("The device works? Then why are you standing here? Four flocks north of Ardougne, each its own colour.")
            exec { player, _ ->
                if (!hasAnItem(player, FIXED_DEVICE).exists()) { addItemOrDrop(player, FIXED_DEVICE); sendMessage(player, "The head mourner hands you a spare the gnome left behind.") }
            }

        label("sheep_done")
            exec { player, npc -> MourningsEndListeners.closeUp(player, npc) }
            player("The sheep are dyed, sir. All four flocks.")
            npc(ChatAnim.HAPPY, "Good work. That will keep the farmers frightened for another season.")
            npc("Now, the city itself. Some time ago somebody spoiled our stew, and half the guard went down with something that looked remarkably like plague. It gave me an idea.")
            npc("The citizens are starting to notice that nobody is actually ill. I want some of them ill. Not dead: dead men do not spread rumours. Sick.")
            npc("There are three grain stores in West Ardougne. Find something that will do to them what that stew did to us, and put it in two of the three. How is up to you.")
            exec { player, _ -> MourningsEndPartI.setStage(player, POISON) }
            player(ChatAnim.THINKING, "(Elena knows more about this plague than anyone. Perhaps she can make something harmless.)")

        label("poison_reminder")
            npc("Two of the three grain stores, recruit. Something that sickens and does not kill. Get on with it.")

        label("poison_done")
            exec { player, npc -> MourningsEndListeners.closeUp(player, npc) }
            player("It's done, sir. Two of the grain stores are poisoned.")
            npc(ChatAnim.HAPPY, "Excellent. You have a talent for this. I think you can be trusted with why we are really here.")
            npc("The plague is a story. It keeps the humans away from the west, and from the mountains, while we dig. Beneath them is a temple, and in it the means to bring back the Dark Lord.")
            player(ChatAnim.ASKING, "And my next task, sir?")
            npc("Is in the tunnels. But one of the guards has taken the excavation key to the locksmith to be copied, so it will have to wait. Come back when he has returned, and report regularly.")
            exec { player, _ -> MourningsEndPartI.setStage(player, REPORT) }
            player(ChatAnim.THINKING, "(Arianwyn needs to hear this.)")

        label("regular")
            npc("The key is still not back from the locksmith. Report regularly, recruit.")
    }
}

/** The gnome on the rack (an object: the dialogue borrows a gnome's head). */
class GnomeRackDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val gnome = getVarbit(player, VB_GNOME)
            loadLabel(player, when {
                mep(player) != DYE_SHEEP -> "moan"
                gnome < GNOME_KNOWN -> "first"
                gnome < GNOME_TICKLED -> "stubborn"
                else -> "deal"
            })
        }

        label("moan")
            npc(ChatAnim.SAD, "Ohhh... no more feathers... please...")

        label("first")
            player("Hello. I'm told you built the dye device.")
            npc(ChatAnim.ANGRY, "And I'm told nothing, mourner. I won't mend it. You can stretch me till I'm tall, I won't mend it!")
            player(ChatAnim.ASKING, "Is there nothing that would change your mind?")
            npc(ChatAnim.SAD, "Just don't tickle my feet again. I can't bear it. Oh, what I wouldn't give to be home with a plate of toad crunchies...")
            exec { player, _ -> setVarbit(player, VB_GNOME, GNOME_KNOWN, true) }
            player(ChatAnim.THINKING, "(Tickled feet and toad crunchies. A feather might get further than the rack has.)")

        label("stubborn")
            options(
                DialogueOption("weak", "You talked about toad crunchies and being tickled."),
                DialogueOption("leave", "Never mind.")
            )

        label("weak")
            npc(ChatAnim.ANGRY, "Did I? Forget I said it. I'm not mending anything!")
            player(ChatAnim.THINKING, "(I should use a feather on him, with some toad crunchies where he can see them.)")

        label("leave")
            npc("Go away, mourner.")

        label("deal")
            exec { player, _ -> if (getVarbit(player, VB_GNOME) >= GNOME_AGREED) loadLabel(player, "agreed") }
            npc(ChatAnim.SAD, "No more! No more tickling! What do you want?")
            player("The device mended. Do that and the crunchies are yours, and no more feathers.")
            npc("I can't mend anything strapped to this. Let me off the rack and bring me a magic log for the stock and a piece of soft leather for the bladder, and I'll have it firing again.")
            exec { player, _ -> setVarbit(player, VB_GNOME, GNOME_AGREED, true) }
            player("Agreed.")

        label("agreed")
            npc("Let me off this rack, then! And bring the magic log, the soft leather and those crunchies.")
    }
}

/** The gnome off the rack: he mends the device and explains its ammunition. */
class FreedGnomeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                getVarbit(player, VB_GNOME) < GNOME_FIXED -> "mend"
                else -> "ammo"
            })
        }

        label("mend")
            npc("That's better. Now, have you got everything? The device, a magic log, soft leather, and my toad crunchies?")
            exec { player, _ ->
                val crunchies = if (inInventory(player, MourningsEndPartI.CRUNCHIES)) MourningsEndPartI.CRUNCHIES else MourningsEndPartI.PREMADE_CRUNCHIES
                if (!inInventory(player, BROKEN_DEVICE) || !inInventory(player, MourningsEndPartI.MAGIC_LOGS) || !inInventory(player, MourningsEndPartI.LEATHER) || !inInventory(player, crunchies)) {
                    loadLabel(player, "missing")
                } else {
                    removeItem(player, Item(BROKEN_DEVICE)); removeItem(player, Item(MourningsEndPartI.MAGIC_LOGS))
                    removeItem(player, Item(MourningsEndPartI.LEATHER)); removeItem(player, Item(crunchies))
                    addItemOrDrop(player, FIXED_DEVICE)
                    setVarbit(player, VB_GNOME, GNOME_FIXED, true)
                }
            }
            item(Item(FIXED_DEVICE), "The gnome whittles, stitches and chews. A few minutes later he hands you the device, mended.")
            npc(ChatAnim.HAPPY, "There. Good as the day I made it. Mmm, crunchies.")
            goto("ammo_talk")

        label("missing")
            npc("Not yet you haven't. The broken device, one magic log, one piece of soft leather and the toad crunchies. Bring them all.")

        label("ammo")
            player(ChatAnim.ASKING, "What does the device fire?")
            goto("ammo_talk")

        label("ammo_talk")
            npc("Toads. Dyed ones. You'll want ogre bellows, the kind they hunt chompies with. Put dye on the bellows while they're empty, then puff up a swamp toad with them: the toad comes up the colour of the dye.")
            npc("Load the toad into the device, wield it, and choose to aim and fire from your combat options when the sheep is in front of you. One toad, one flock. Red toad for the red sheep, and so on.")
            exec { player, _ -> setVarbit(player, VB_DYE_CHAT, 1, true) }
            player("Thanks. You'd better get out of here.")
            npc("Don't worry about me. They'll never see me go.")
    }
}

/** Elena in East Ardougne, while the head mourner wants the grain poisoned. */
class ElenaMourningDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                getVarbit(player, VB_ELENA) >= 4 -> "sieve_again"
                MourningsEndPartI.wearingGear(player) -> "scared"
                !inInventory(player, ROTTEN_APPLE) -> "no_apple"
                else -> "apple"
            })
        }

        label("scared")
            npc(ChatAnim.SAD, "A mourner! Please, I've done nothing... oh. It's you. Take that dreadful mask off before you talk to me, you frightened me half to death.")

        label("no_apple")
            player("Elena, I need your help. I've got in among the mourners, and they want me to make the people of West Ardougne ill.")
            npc(ChatAnim.SAD, "Ill? Haven't they suffered enough?")
            player("If I refuse, they'll know I'm not one of them. Do you remember the rotten apples in the mourners' stew? Could something like that be made harmless?")
            npc(ChatAnim.THINKING, "Perhaps. Bring me one of those rotten apples from beside their headquarters and I will see what is in it.")
            exec { player, _ -> if (getVarbit(player, VB_ELENA) < 1) setVarbit(player, VB_ELENA, 1, true) }

        label("apple")
            player("Elena, I've got in among the mourners. They want the people of West Ardougne made ill, and if I refuse they'll know I'm not one of them.")
            player("I brought one of the rotten apples that made the mourners sick. Could something like it be made that does no real harm?")
            exec { player, _ -> if (!removeItem(player, Item(ROTTEN_APPLE))) loadLabel(player, "no_apple") }
            npc(ChatAnim.THINKING, "Let me see... yes. It is the mould in the apple. Concentrated, it gives a fever and a rash for a few days and then passes. Nobody would die of it.")
            npc("I will only tell you how if you promise me that: nobody dies.")
            player("I promise.")
            npc("Then listen. Fill a barrel with rotten apples: the orchard north-west of the city, by the gnomes' fence, has heaps of them. Mash them in the apple press there.")
            npc("Pour a barrel of naphtha over the mash to draw the toxin out. You will have made naphtha before, from coal-tar in the still at Rimmington. Strain the mix through this sieve.")
            npc("What comes through is toxic naphtha. Heat it on a range, never an open fire, and the naphtha boils off and leaves a powder. Put that in the grain.")
            exec { player, _ ->
                setVarbit(player, VB_ELENA, 4, true)
                addItemOrDrop(player, SIEVE)
            }
            item(Item(SIEVE), "Elena gives you a sieve.")

        label("sieve_again")
            npc("Rotten apples mashed in a barrel, naphtha over the mash, strained through the sieve, heated on a range. And nobody dies, remember.")
            exec { player, _ ->
                if (!hasAnItem(player, SIEVE).exists()) { addItemOrDrop(player, SIEVE); sendMessage(player, "Elena gives you another sieve.") }
            }
    }
}
