package content.quest.anothersliceofham

import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.ALVIJAR
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.BENTNOZE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.BRUSH
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.CLEAN
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.COMPLETE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DIGGING
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DIG_VARBITS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DIRTY
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DUG_ALL
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.GV_SPHERE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DK_SPHERE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.INFILTRATE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.IN_VILLAGE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.KIDNAPPED
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.MACE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SEEN_SCRIBE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SERGEANTS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SNIPERS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.STARTED
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.BEATEN_SIGMUND
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.TROWEL
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.URTAG
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.VARBIT_ZANIK_AT_DIG
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.WARTFACE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.ZANIK
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.dismiss
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.followMe
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.handedIn
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.setStage
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.stage
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.zanik
import content.quest.recipefordisaster.GeneralsVillageDialogue
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/*
 * Talk-to dialogues of Another Slice of H.A.M., word for word from the OSRS wiki's quest transcript and the
 * Transcript: pages of Ambassador Alvijar, Tegdak, Oldak and the ticket goblin and dwarf
 * (archive/online/osrs/transcripts-npcs). [player name] is the player's name; goblins speak with the old chatheads.
 */

private val G = ChatAnim.OLD_NORMAL

private fun DialogueLabeller.nm() = AnotherSliceOfHam.name(player!!)
private fun owns(p: Player, id: Int) = inInventory(p, id) || inEquipment(p, id) || inBank(p, id)

/** Ur-tag in his house; Ambassador Alvijar opens [direct] at the argument. */
class UrtagDialogue(private val direct: Boolean = false) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 && direct -> "argue"
                s == 0 -> "intro"
                s in STARTED..DIGGING -> "dig"
                else -> "greet"
            })
        }
        label("intro")
            npc(ChatAnim.NEUTRAL, ALVIJAR, "Headman Ur-tag, I cannot stress enough how important it is that this train link be completed on time. The mining companies have taken out considerable loans...")
            npc(G, URTAG, "I understand your concerns, Ambassador, but you must realise that the discoveries must change the whole schedule. To remove them too hurriedly would be a crime against knowledge.")
            options(
                DialogueOption("talking", "What are you arguing about?", "What are you talking about?"),
                DialogueOption("city", "What can I do in the city?"),
                DialogueOption("open", "Why did you decide to open the city?")
            )
        label("argue")
            npc(ChatAnim.NEUTRAL, ALVIJAR, "Headman Ur-tag, I cannot stress enough how important it is that this train link be completed on time. The mining companies have taken out considerable loans...")
            npc(G, URTAG, "I understand your concerns, Ambassador, but you must realise that the discoveries must change the whole schedule. To remove them too hurriedly would be a crime against knowledge.")
            player("What are you talking about?")
            goto("talking2")
        label("talking")
            goto("talking2") // a label is a stage of its own: the lines above it do not run on into it
        label("talking2")
            npc(G, URTAG, "It's the new underground train link being built between our city and the dwarven city of Keldagrim.")
            exec { player, _ ->
                if (!player.questRepository.getQuest(AnotherSliceOfHam.QUEST).hasRequirements(player)) loadLabel(player, "spy")
            }
            npc(ChatAnim.NEUTRAL, ALVIJAR, "It will be the pinnacle of dwarven engineering! A great leap forward from the old steam-powered minecarts! A monument to the power and ingenuity of the Consortium!")
            npc(ChatAnim.NEUTRAL, ALVIJAR, "And it would be finished by now, except that they found some old goblin bones they want to dig up.")
            npc(G, URTAG, "We've unearthed some very important artefacts that were buried during the Dorgeshuun Civil War. They could shed important light on our history.")
            npc(G, URTAG, "${nm()}, do you have any experience with archaeology?")
            player("I passed my archaeology exam at the Digsite!")
            npc(G, URTAG, "Excellent! We have not had a major archaeological project for generations, so if you could give us some help we would appreciate it.")
            options(
                DialogueOption("yes", "Yes.", "I'd love to help!"),
                DialogueOption("no", "No.", "Do your own digging!"),
                title = "Start the Another Slice of H.A.M. quest?"
            )
        label("spy")
            npc(ChatAnim.NEUTRAL, ALVIJAR, "Shh! What if they're a human spy come to steal our engineering secrets?")
            line("You do not meet all of the requirements to start the Another Slice of H.A.M. quest.")
            goto("nowhere")
        label("yes")
            exec { player, _ ->
                if (stage(player) == 0) {
                    player.questRepository.getQuest(AnotherSliceOfHam.QUEST).start(player)
                    setVarbit(player, VARBIT_ZANIK_AT_DIG, 1, true)
                }
            }
            npc(G, URTAG, "Splendid! The path to the train tunnel is in the south- west of the city.")
            npc(ChatAnim.NEUTRAL, ALVIJAR, "Perhaps now we can get this finished quickly and get on with laying the tracks.")
            goto("nowhere")
        label("no")
            npc(G, URTAG, "Oh well. We will continue at our own pace.")
            goto("nowhere")
        label("dig")
            npc(G, URTAG, "How is the archaeological dig going?")
            player("It's not finished yet.")
            npc(ChatAnim.NEUTRAL, ALVIJAR, "I wish you could work more quickly. The new train link is very important to the dwarven economy.")
            goto("menu")
        label("greet")
            npc(G, URTAG, "Greetings, surface-dweller. Welcome to Dorgesh-Kaan.")
            goto("menu")
        label("menu")
            options(
                DialogueOption("city", "What can I do in the city?"),
                DialogueOption("open", "Why did you decide to open the city?")
            )
        label("city")
            npc(G, URTAG, "Why don't you visit the market? I hear there is quite a craze for surface foods at the moment, so you might be able to sell something there.")
            npc(G, URTAG, "You might also want to visit the caves to the south of the city. There are many monsters to fight there, and Zanik apparently found ways to cross over their heads!")
            goto("nowhere")
        label("open")
            npc(G, URTAG, "For trade, and for fostering goodwill between races! I am sure that it will benefit both our races.")
        label("nowhere")
    }
}

/** Ambassador Alvijar, by the quest's stage. */
class AlvijarDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s >= COMPLETE -> "after${RandomFunction.random(1, 6)}"
                s >= BEATEN_SIGMUND -> "tracks"
                s >= KIDNAPPED -> "terrible"
                s >= DUG_ALL -> "thanks"
                else -> "hurry"
            })
        }
        label("hurry")
            npc("I hope you're hurrying up with that archaeological dig. Every moment we wait wastes more of the Consortium's money!")
            goto("nowhere")
        label("thanks")
            npc("Thank you for helping with the dig! Ur-tag tells me it will be finished soon, and then we will be able to resume work!")
            goto("nowhere")
        label("terrible")
            npc("Thank you for helping with the dig! I hear that the work on the tunnel is now complete and the first train will be making the journey very soon!")
            player("You've got to stop the train! Sigmund is planning something terrible down there!")
            goto("babbling")
        label("tracks")
            npc("Thank you for helping with the dig! I hear that the work on the tunnel is now complete and the first train will be making the journey very soon!")
            player("You've got to stop the train! Sigmund has tied Zanik to the tracks!")
            goto("babbling")
        label("babbling")
            npc("What are you babbling about? Everyone was cleared out of the tunnel when we completed work. There's no reason to stop the train.")
            goto("nowhere")
        label("after1")
            npc("It's funny... whenever we dwarves have ventured onto the surface, we've found ourselves at war with the goblins there.")
            npc("But now we meet these goblins underground, and they're no threat at all. Maybe this will herald a change in our relations with the surface goblins as well.")
            goto("nowhere")
        label("after2")
            npc("I can't stand these goblins sometimes! I come up with suggestions to make their city more efficient, and they just say it would spoil their precious way of life!")
            goto("nowhere")
        label("after3")
            npc("Trade with the goblins is going well at the moment. It's a pity they don't seem as interested in our beer as in your food, though!")
            goto("nowhere")
        label("after4")
            npc("Thank you again for helping us complete the train link. Further delays would have cost the Consortium a lot of money.")
            npc("Oh, and I hear you saved someone's life as well. Well done on that count too.")
            goto("nowhere")
        label("after5")
            npc("I miss Keldagrim. This city is all very well, but no one makes an underground city like the dwarves!")
        label("nowhere")
    }
}

/** The dwarf builders waiting at the dig: one of five lines at random. */
class BuilderDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, "b${RandomFunction.random(1, 6)}") }
        label("b1"); npc("I hope those goblins hurry up with their digging. It's so frustrating having to stop work when the train link is nearly finished!"); goto("x")
        label("b2"); npc("Bah! These goblins don't appreciate how important this train link is! It'll be the greatest dwarven achievement of this generation, and it's being held up just so they can pick at old broken things in the ground."); goto("x")
        label("b3"); npc("I hope the Consortium will understand it's not our fault the work will be finished late. This is the most important job of my career!"); goto("x")
        label("b4"); npc("I'm looking forward to riding on this train once it's finished. It'll be so much faster than the old steam-powered minecarts. It'll be the fastest machine in Gielinor!"); goto("x")
        label("b5"); npc("Will you tell those goblins to get on with their digging? We've got a job to finish here.")
        label("x")
    }
}

/** Tegdak at the dig: the tools, the six artefacts handed in one by one, and after the quest the mace if it is lost. */
class TegdakDialogue(private val usedOther: Boolean = false) : DialogueLabeller() {
    private var current = -1

    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                usedOther -> "notart"
                s == 0 -> "busy"
                s == STARTED -> "first"
                s == DIGGING && CLEAN.any { inInventory(player, it) } -> "thanks"
                s == DIGGING && DIRTY.any { inInventory(player, it) } -> "dirty"
                s == DIGGING -> "how"
                s == DUG_ALL -> "packing"
                s in SEEN_SCRIBE until COMPLETE -> "packing2"
                else -> "standard"
            })
        }
        label("notart")
            npc(G, "What? No, extract the artefacts please.")
            goto("end")
        label("busy")
            npc(G, "Oh, hello surface-dweller. I'm afraid we're a bit busy cleaning specimens at the moment so I can't help you.")
            goto("end")
        label("first")
            npc(G, "Oh, hello surface-dweller. I'm afraid we're a bit busy cleaning specimens at the moment so I can't help you.")
            player("Ur-tag asked me to help out with the dig. I have an archaeology qualification!")
            npc(G, "Oh! In that case we could use your help.")
            npc(G, "There are some ancient goblin artefacts buried in the ground around here. We want to extract them, but we don't have much experience and could end up breaking them.")
            npc(G, "Could you extract them, clean them, and then give them to me please?")
            player("Okay.")
            npc(G, "Here, take this trowel and specimen brush.")
            exec { player, _ ->
                addItemOrDrop(player, TROWEL)
                addItemOrDrop(player, BRUSH)
                setStage(player, DIGGING)
            }
            goto("end")
        label("how")
            npc(G, "How are you getting on with extracting the artefacts?")
            exec { player, _ -> if (handedIn(player) > 0) loadLabel(player, "how2") }
            player("I haven't got any yet.")
            goto("tools")
        label("how2")
            player("I haven't got any more yet.")
            goto("tools")
        label("tools")
            exec { player, _ -> if (owns(player, TROWEL)) loadLabel(player, "brushcheck") }
            player("Also, I lost my trowel.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "trowelspace")
                else { addItem(player, TROWEL); loadLabel(player, "trowelgive") }
            }
        label("trowelspace")
            npc(G, "Well, you'll have to free up some inventory space before I can give you a new one.")
            goto("brushcheck")
        label("trowelgive")
            npc(G, "Never mind. Have another one.")
            goto("brushcheck")
        label("brushcheck")
            exec { player, _ -> if (owns(player, BRUSH)) loadLabel(player, "end") }
            player("And I lost my specimen brush.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "brushspace")
                else { addItem(player, BRUSH); loadLabel(player, "brushgive") }
            }
        label("brushspace")
            npc(G, "Well you'll have to free up some inventory space before I can give you a new one.")
            goto("end")
        label("brushgive")
            npc(G, "Never mind. Have another one.")
            goto("end")
        label("dirty")
            npc(G, "Thanks for extracting that artefact, but you'll need to clean it as well.")
            exec { player, _ ->
                when {
                    owns(player, BRUSH) -> loadLabel(player, "end")
                    freeSlots(player) == 0 -> loadLabel(player, "dirtyspace")
                    else -> { addItem(player, BRUSH); loadLabel(player, "dirtybrush") }
                }
            }
        label("dirtyspace")
            npc(G, "I've got a sample brush here but you'll have to make space in your inventory for me to give it to you.")
            goto("end")
        label("dirtybrush")
            npc(G, "Here, use this brush to clean the artefact.")
            goto("end")

        label("thanks")
            npc(G, "Thank you, ${nm()}!")
            goto("whatis")
        label("another")
            player("I have another one.")
            goto("whatis")
        label("whatis")
            npc(G, ZANIK, "What is it?")
            exec { player, _ ->
                val i = CLEAN.indices.firstOrNull { inInventory(player, CLEAN[it]) } ?: return@exec loadLabel(player, "end")
                if (!removeItem(player, CLEAN[i])) return@exec loadLabel(player, "end")
                setVarbit(player, DIG_VARBITS[i], 2, true)
                current = i
                loadLabel(player, "art$i")
            }
        label("art0")
            npc(G, "It looks like a fragment of armour.")
            npc(G, ZANIK, "Look at the design! That's a lot like the design of the goblin armour I saw on the surface.")
            npc(G, "That confirms that our ancestors retained a lot of customs from the surface even after they came down here. Our guards didn't start wearing lighter chainmail until after the Civil War.")
            goto("next")
        label("art1")
            npc(G, "It looks like a piece of a shield.")
            npc(G, ZANIK, "Look at that stress fracture. It looks like this shield broke pretty easily.")
            npc(G, "I would guess that this shield was made during the Dorgeshuun Civil War and not handed down from the time on the surface.")
            npc(G, "It seems that even by the time of the Civil War, our ancestors were beginning to lose their skills at making weapons.")
            goto("next")
        label("art2")
            npc(G, "It looks like a piece of a helmet.")
            npc(G, ZANIK, "A helmet? So those are eye-holes? They look too small.")
            npc(G, "This was from the early days of Dorgesh-Kaan. It must have been before our ancestors' eyes reached their current size.")
            goto("next")
        label("art3")
            npc(G, "I'm not sure. What do you think?")
            npc(G, ZANIK, "It looks a bit like a sword, doesn't it? I saw some people using them on the surface.")
            npc(G, "The early Dorgeshuun must have used a much larger variety of weapons than we do now.")
            goto("next")
        label("art4")
            npc(G, "I'm not sure. It's got some kind of blade... Is it a spear tip?")
            npc(G, ZANIK, "Oh, I know what it is! It's an axe head!")
            npc(G, ZANIK, "Axes are these things they use on the surface for cutting down trees. I think they can be used as weapons too.")
            npc(G, "Our ancestors must have brought it down from the surface, then. There would be no need for them to make axes when they were down here, as there are no trees.")
            npc(G, "It's amazing to think that we're handling objects that date back to the time of the war of the gods!")
            goto("next")
        label("art5")
            npc(G, "It's... Actually, what is it? It's a sort of stick with a lump on the end.")
            player("I think it's a mace.")
            npc(G, "A mace?")
            player("A kind of weapon.")
            goto("next")
        label("next")
            exec { player, _ ->
                when {
                    handedIn(player) >= 6 -> loadLabel(player, "sixth")
                    CLEAN.any { inInventory(player, it) } -> loadLabel(player, "another")
                    else -> loadLabel(player, "end")
                }
            }
        label("sixth")
            npc(G, "That's all the artefacts we needed to extract. Thanks again, ${nm()}!")
            npc(G, "Now, the most interesting one is this ancient mace. It's the only intact weapon, and I'm pretty sure it dates back to the time when the Dorgeshuun were on the surface.")
            npc(G, "It's covered in symbols, but I can't decipher them. Zanik, could you take it to the scribe? He might know what they mean. I'll finish up the dig here.")
            npc(G, ZANIK, "Sure thing! Come on, ${nm()}, let's go talk to the scribe")
            exec { player, _ ->
                setStage(player, DUG_ALL)
                followMe(player, SliceInstances.DIG_ZANIK)
            }
            goto("end")
        label("packing")
            npc(G, "Thanks for your help. There's not much left for us to do here except pack everything up. Have you shown that mace to the scribe yet?")
            player("Not yet.")
            goto("end")
        label("packing2")
            npc(G, "Thanks for your help. There's not much left for us to do here except pack everything up. Have you shown that mace to the scribe yet?")
            player("Yes! Now we're going to go to the Goblin Village to ask the surface goblins about it!")
            npc(G, "Good idea! Maybe Oldak can help you get there.")
            goto("end")

        label("standard")
            npc(G, "Hello ${nm()}! Thanks again for your help with the dig.")
            options(
                DialogueOption("learned", "What have you learned about the artefacts we dug up?"),
                DialogueOption("lost", "I lost the ancient goblin mace", "I lost the ancient goblin mace.", optionIf = { p, _ -> !owns(p, MACE) })
            )
        label("learned")
            exec { player, _ -> loadLabel(player, "l${RandomFunction.random(1, 6)}") }
        label("l1")
            npc(G, "Bartak used the design of the shield you extracted to recreate a shield like it. Even though the original shield was poorly made, the design itself was a good one.")
            npc(G, "Perhaps there is some important knowledge that we have lost since the early, more war-like days of Dorgesh-Kaan.")
            goto("end")
        label("l2")
            npc(G, "The helmet you helped to unearth has come in useful. I used it as a visual aid when I went to talk to the children in the nursery about our history.")
            npc(G, "It's amazing that the ancient goblins' eyes were even smaller than a child's!")
            goto("end")
        label("l3")
            npc(G, "Oldak examined the axe blade you dug up and found that it had a faint magical aura. It looks like the mace wasn't the only magical weapon our ancestors brought from the surface.")
            npc(G, "In fact, it could be that a lot of their equipment was magical. This means that either the ancient goblins were skilled magical craftsmen, or some other power was supplying them with magical equipment.")
            goto("end")
        label("l4")
            npc(G, "We used the armour fragment you unearthed to reconstruct the shape of the original armour, and with it the shape of the goblin who wore the armour.")
            npc(G, "This told us a lot about how the goblin body shape changed from its surface form to that of the cave goblins.")
            goto("end")
        label("l5")
            npc(G, "When we examined the sword you dug up, we found that the blade is covered in tiny symbols.")
            npc(G, "The scribe thinks he has enough of them to begin understanding the ancient goblin language, but it will take a while for him to decipher them.")
            goto("end")
        label("lost")
            exec { player, _ -> if (isQuestComplete(player, content.data.Quests.LAND_OF_THE_GOBLINS)) loadLabel(player, "lostlotg") }
            npc(G, "I know. Zanik says she found it lying around in the caves near the city, almost as if it had made its way back here and wanted her to find it.")
            goto("sell")
        label("lostlotg")
            npc(G, "I know. We found it lying around in the caves near the city, almost as if it had made its way back here and wanted to be found.")
            goto("sell")
        label("sell")
            npc(G, "If you want it back, I will sell it to you for 1,000 coins. That should discourage you from losing it again.")
            options(
                DialogueOption("buy", "Okay", "Okay."),
                DialogueOption("noway", "No way", "No way!")
            )
        label("buy")
            exec { player, _ ->
                when {
                    !inInventory(player, Items.COINS_995, 1000) -> loadLabel(player, "nomoney")
                    freeSlots(player) == 0 && amountInInventory(player, Items.COINS_995) != 1000 -> loadLabel(player, "nospace")
                    removeItem(player, Item(Items.COINS_995, 1000)) -> { addItemOrDrop(player, MACE); loadLabel(player, "handed") }
                    else -> loadLabel(player, "nomoney")
                }
            }
        label("nomoney")
            player("But I'll have to go and get the money.")
            goto("end")
        label("nospace")
            player("But I should free up some inventory space first.")
            goto("end")
        label("handed")
            item(Item(MACE), "Tegdak hands you the ancient goblin mace.")
            npc(G, "Look after it well. All the goblins who have handled it say it made them feel uneasy. We want it kept safe, but we don't want it near the city.")
            goto("end")
        label("noway")
            npc(G, "Suit yourself.")
        label("end")
    }
}

/** Zanik at the dig, and Zanik following the player. */
class ZanikDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val s = stage(player)
            val following = zanik(player) === npc
            val inVillage = SliceInstances.inGoblinVillage(player)
            loadLabel(player, when {
                s < DUG_ALL || s >= COMPLETE -> "hi"
                following && s == DUG_ALL -> "f3"
                following && s == SEEN_SCRIBE -> "f4"
                following && s >= IN_VILLAGE && inVillage -> "f5v"
                following -> "f5"
                zanik(player) != null -> "hi"
                s == DUG_ALL -> "p3"
                s == SEEN_SCRIBE -> "p4"
                s in IN_VILLAGE..SNIPERS -> "p5"
                else -> "hi"
            })
        }
        label("hi")
            npc(G, "Hi ${nm()}!")
            player("Hi Zanik. What are you doing here?")
            npc(G, "I'm having a look at the things that are being dug up here!")
            npc(G, "It's really amazing to think that these things were used by my ancestors hundreds of years ago. Tegdak thinks that some of them may even have been brought down here from the surface by the early Dorgeshuun!")
            goto("end")
        label("f3")
            npc(G, "I've got a strange feeling about this mace, ${nm()}. Maybe when we find out about it, it will shed some light onto my destiny. Come on, let's show it to the scribe.")
            goto("fmenu")
        label("f4")
            npc(G, "I can't believe we're going to the Goblin Village on the surface! I'm finally going to see how my distant relatives live!")
            npc(G, "Actually, I'm a little nervous about what I'll find there...")
            goto("fmenu")
        label("f5v")
            npc(G, "So this is how goblins on the surface live! Come on, ${nm()}, lets talk to them!")
            goto("fmenu")
        label("f5")
            npc(G, "What are we doing here, ${nm()}? We should get to the Goblin Village!")
            goto("fmenu")
        label("fmenu")
            options(
                DialogueOption("end", "Okay", "Okay."),
                DialogueOption("leave", "I need to do something else for a bit", "I need to do something else for a bit.")
            )
        label("leave")
            npc(G, "All right. I'll go back and help finish the dig.")
            exec { player, _ -> dismiss(player) }
            goto("end")
        label("p3")
            npc(G, "Shall we go and talk to the scribe about this ancient mace now?")
            options(
                DialogueOption("go", "Yes", "Yes."),
                DialogueOption("notyet", "No", "No."),
                DialogueOption("where", "Where is the mace?")
            )
        label("where")
            npc(G, "I've got it! I'll hold onto it until we've shown it to the scribe. Shall we go?")
            options(
                DialogueOption("go", "Yes", "Yes."),
                DialogueOption("notyet", "No", "No.")
            )
        label("p4")
            npc(G, "Shall we go see Oldak now? I'm sure he'll have a way of getting us to the Goblin Village quickly!")
            options(
                DialogueOption("go", "Yes", "Yes."),
                DialogueOption("notyet", "No", "No.")
            )
        label("p5")
            npc(G, "Come on ${nm()}, let's get back to the Goblin Village on the surface! Shall we go?")
            options(
                DialogueOption("go", "Yes", "Yes."),
                DialogueOption("notyet", "No", "No.")
            )
        label("go")
            npc(G, "Let's go then!")
            exec { player, npc -> followMe(player, npc.location) }
            goto("end")
        label("notyet")
            npc(G, "Oh well. Let me know when you're ready.")
        label("end")
    }
}

/** The goblin scribe: the mace's symbols. Outside the quest he only greets the player. */
class ScribeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val withZanik = zanik(player) != null
            loadLabel(player, when {
                s == DUG_ALL && withZanik -> "mace"
                s in SEEN_SCRIBE..IN_VILLAGE && withZanik -> "again"
                else -> "greet"
            })
        }
        label("mace")
            npc(G, "Ah, hello Zanik, hello ${nm()}. How is the dig going?")
            exec { player, _ -> if (!player.isMale) loadLabel(player, "she") }
            npc(G, ZANIK, "${nm()} helped us to finish the dig! Look what he dug up!")
            goto("shows")
        label("she")
            npc(G, ZANIK, "${nm()} helped us to finish the dig! Look what she dug up!")
            goto("shows")
        label("shows")
            item(Item(MACE), "Zanik shows the mace to the scribe.")
            npc(G, "Hmm... that is interesting. What do you think it is?")
            player("It's a mace.")
            npc(G, ZANIK, "${nm()} says that's a kind of weapon.")
            npc(G, "I can see how. I certainly wouldn't want to be hit with it!")
            npc(G, ZANIK, "We think it's a magical weapon from the surface. Can you decipher the symbols on it?")
            npc(G, "Hmm...")
            npc(G, "No, I'm afraid not. Our written language has developed so much since then that it's totally indecipherable to me.")
            npc(G, ZANIK, "Oh well.")
            npc(G, "Wait a moment. ${nm()}, didn't you say you talked to some surface goblins when you were trying to find your way through our mines?")
            player("Yes, I talked to the generals in the Goblin Village.")
            npc(G, "Perhaps you could talk to them again. They might know more about weapons than we do.")
            npc(G, ZANIK, "Good idea!")
            npc(G, ZANIK, "I'd rather not travel all that way over the surface, though. I wonder if Oldak could use magic to help us get there?")
            exec { player, _ -> setStage(player, SEEN_SCRIBE) }
            goto("end")
        label("again")
            npc(G, "Hello, Zanik. Have you found out about that mace yet?")
            npc(G, ZANIK, "Not yet. Come on, ${nm()}! We should go and ask the goblin generals about it!")
            goto("end")
        label("greet")
            npc(G, "Hmm? Oh, hello, surface-dweller!")
        label("end")
    }
}

/** Oldak: his part in the quest, then the spheres. */
class OldakDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val withZanik = zanik(player) != null
            loadLabel(player, when {
                withZanik && s == SEEN_SCRIBE -> "spheres"
                withZanik && s in IN_VILLAGE..SNIPERS -> "again"
                withZanik && s == DUG_ALL -> "busy"
                else -> "greet"
            })
        }
        label("busy")
            npc(G, "Ah, Zanik. Would you like to see the results of my experiment with nature runes?")
            npc(G, ZANIK, "Not right now, Oldak. I'm helping ${nm()}!")
            goto("end")
        label("spheres")
            npc(G, "Ah, Zanik. Would you like to see the results of my experiment with nature runes?")
            npc(G, ZANIK, "Not right now, Oldak. We wanted to see if you could make Moving-Over-Distance Spheres to somewhere other than the city.")
            npc(G, "Oh, yes. My research along those lines has been coming along very well. I think I could make a Moving-Over-Distance Sphere to anywhere you like, given a little work.")
            player("We're trying to take this ancient goblin mace to the Goblin Village on the surface. Do you think you could help us to get there?")
            npc(G, "Hmm. The Goblin Village, you say? Yes, I think I could do that. Just a moment.")
            item(Item(GV_SPHERE), "Oldak carefully measures out some crushed runes and makes a glass sphere around them.")
            npc(G, "There you go. I've made you each one to get you to the Goblin Village and one to bring you back here.")
            npc(G, ZANIK, "Thanks Oldak! Okay, ${nm()}, let's go!")
            exec { player, _ ->
                addItemOrDrop(player, DK_SPHERE)
                setAttribute(player, AnotherSliceOfHam.ATTR_SPHERE_TRIP, true)
                dismiss(player)
                VillageArrivalCutscene(player).start()
            }
            goto("end")
        label("again")
            npc(G, "Ah, Zanik. How did you get on at the Goblin Village?")
            npc(G, ZANIK, "We haven't finished there actually. Do you think you could teleport us there again?")
            npc(G, "Of course.")
            exec { player, _ -> SliceInstances.sphereToVillage(player) }
            goto("end")
        label("greet")
            npc(G, "Oh, hello! I was just trying to discover the properties of these magical stones you call 'runes', and trying to make some devices to harness their power.")
        label("end")
    }
}

/** Oldak's Buy-sphere: Dorgesh-Kaan, the Goblin Village once he has sent the player there, the Plain of Mud after Land of the Goblins. */
class OldakSphereDialogue : DialogueLabeller() {
    private var sphere = DK_SPHERE

    override fun addConversation() {
        npc(G, "Where do you want a sphere to?")
        options(
            DialogueOption("dk", "Dorgesh-Kaan.", optionIf = { p, _ -> hasRequirement(p, content.data.Quests.DEATH_TO_THE_DORGESHUUN, false) }),
            DialogueOption("gv", "Goblin Village.", optionIf = { p, _ -> getAttribute(p, AnotherSliceOfHam.ATTR_SPHERE_TRIP, false) || (stage(p) >= COMPLETE && hasRequirement(p, AnotherSliceOfHam.QUEST, false)) }),
            DialogueOption("mud", "The Plain of Mud", "The Plain of Mud.", optionIf = { p, _ -> isQuestComplete(p, content.data.Quests.LAND_OF_THE_GOBLINS) }),
            DialogueOption("end", "Nowhere.")
        )
        label("dk"); exec { _, _ -> sphere = DK_SPHERE }; goto("need")
        label("gv"); exec { _, _ -> sphere = GV_SPHERE }; goto("need")
        label("mud"); exec { _, _ -> sphere = Items.PLAIN_OF_MUD_SPHERE_11794 }; goto("need")
        label("need")
            npc(G, "You'll need to get me two law runes and a piece of molten glass.")
            exec { player, _ ->
                val n = minOf(amountInInventory(player, Items.LAW_RUNE_563) / 2, amountInInventory(player, Items.MOLTEN_GLASS_1775))
                loadLabel(player, when { n == 0 -> "get"; n == 1 -> "one"; else -> "many" })
            }
        label("get")
            player("I'll have to go and get some then.")
            goto("end")
        label("one")
            player("I have the right materials here!")
            npc(G, "Excellent! Now, just a minute...")
            exec { player, _ -> if (!make(player, 1)) loadLabel(player, "end") }
            item(Item(sphere), "Oldak makes you a moving-over-distance sphere.")
            npc(G, "You're quite welcome! Now, where was I...")
            goto("end")
        label("many")
            manual { player, _ ->
                val laws = amountInInventory(player, Items.LAW_RUNE_563)
                val glass = amountInInventory(player, Items.MOLTEN_GLASS_1775)
                val n = minOf(laws / 2, glass)
                sendPlayerDialogue(player, "I have $laws law runes and $glass pieces of molten glass here!")
                null
            }
            manual { player, _ ->
                val n = minOf(amountInInventory(player, Items.LAW_RUNE_563) / 2, amountInInventory(player, Items.MOLTEN_GLASS_1775))
                sendNPCDialogue(player, npc!!.id, "Excellent! I can make you $n moving-over-distance spheres with them! How many do you want?", G)
                null
            }
            input(true, "How many do you want? (0 - ${player?.let { minOf(amountInInventory(it, Items.LAW_RUNE_563) / 2, amountInInventory(it, Items.MOLTEN_GLASS_1775)) } ?: 0})")
            exec { player, _ ->
                val most = minOf(amountInInventory(player, Items.LAW_RUNE_563) / 2, amountInInventory(player, Items.MOLTEN_GLASS_1775))
                val want = ((optInput as? Int) ?: 0).coerceIn(0, most)
                if (want == 0 || !make(player, want)) loadLabel(player, "end")
                else setAttribute(player, "slice:made", want)
            }
            npc(G, "Excellent! Now, just a minute...")
            manual { player, _ ->
                sendItemDialogue(player, sphere, "Oldak makes you ${getAttribute(player, "slice:made", 1)} moving-over-distance spheres.")
                null
            }
            player("Thank you!")
            npc(G, "You're quite welcome! Now, where was I...")
        label("end")
    }

    private fun make(player: Player, n: Int): Boolean {
        if (!removeItem(player, Item(Items.LAW_RUNE_563, n * 2))) return false
        if (!removeItem(player, Item(Items.MOLTEN_GLASS_1775, n))) { addItem(player, Items.LAW_RUNE_563, n * 2); return false }
        addItemOrDrop(player, sphere, n)
        return true
    }
}

/** The generals once Zanik has been taken: how to rescue her, and the mace again for 1,000 coins. */
class GeneralsDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("rescue", "How can I rescue Zanik?", optionIf = { p, _ -> stage(p) in KIDNAPPED until COMPLETE }),
            DialogueOption("life", "So how is life for the goblins?", skipPlayer = true)
        )
        label("life")
            exec { player, npc -> later { DialogueLabeller.open(player, GeneralsVillageDialogue(), npc) } }
            goto("end")
        label("rescue")
            npc(G, BENTNOZE, "Pink robe man say they digging tunnel under Lumbridge Swamp Caves. You go there to rescue Chosen Commander.")
            npc(G, WARTFACE, "Sergeants wait for you at entrance to Lumbridge Swamp Caves.")
            npc(G, BENTNOZE, "You take ancient goblin mace. Maybe it be useful.")
            exec { player, _ ->
                setStage(player, SERGEANTS)
                if (owns(player, MACE)) loadLabel(player, "end")
            }
            player("I lost the mace.")
            npc(G, WARTFACE, "We know! Some goblin find it, give it back here.")
            npc(G, BENTNOZE, "Me tell you human not clever enough! He lose mace.")
            npc(G, WARTFACE, "You want mace, you give us 1,000 coins. Maybe you not lose it again if you have to pay!")
            options(
                DialogueOption("pay", "Fair enough. Here you go."),
                DialogueOption("noway", "No way", "No way!")
            )
        label("pay")
            exec { player, _ ->
                if (removeItem(player, Item(Items.COINS_995, 1000))) { addItemOrDrop(player, MACE); loadLabel(player, "paid") }
            }
            npc(G, BENTNOZE, "You stupid human! You not have enough money!")
            npc(G, WARTFACE, "When come back, bring 1,000 coins.")
            goto("end")
        label("paid")
            npc(G, BENTNOZE, "You take ancient goblin mace now and rescue Chosen Commander!")
            npc(G, WARTFACE, "Remember, mace has power to rob enemy of power of Prayer!")
            npc(G, BENTNOZE, "Pink robe man say they digging tunnel under Lumbridge Swamp Caves. You go there to rescue Chosen Commander.")
            npc(G, WARTFACE, "Sergeants wait for you at entrance to Lumbridge Swamp Caves.")
            goto("end")
        label("noway")
            npc(G, BENTNOZE, "Well then, human no get mace.")
            npc(G, WARTFACE, "But me not think you able to kill Sigmund with no mace.")
            npc(G, BENTNOZE, "So if you care about big-eyed friend, you find 1,000 coins!")
        label("end")
    }

    private fun later(task: () -> Unit) { runWorldTask(task = task) }
}

/** A goblin of the village with Zanik at the player's side: who leads here depends on the goblin's armour colour. */
class VillageGoblinDialogue(private val green: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        val leader = if (green) "Wartface" else "Bentnoze"
        val other = if (green) "Bentnoze" else "Wartface"
        npc(G, ZANIK, "Hello?")
        npc(G, "Who you?")
        npc(G, ZANIK, "I'm Zanik of the Dorgeshuun!")
        npc(G, "Dorgeshuun?")
        npc(G, ZANIK, "Yes! We're another tribe of goblins who live underground. We've been cut off from the surface for generations but now we're back.")
        npc(G, "What you want?")
        npc(G, ZANIK, "Who is in charge here?")
        npc(G, "That General $leader. He live in big hut.")
        npc(G, "No General $other is leader!")
        npc(G, ZANIK, "Why are you fighting?")
        npc(G, "He say $other is leader but real leader is $leader!")
        player("These goblins fight all the time, Zanik. Come on, Wartface and Bentnoze are both in the big hut.")
    }
}

/** The two sergeants: at the swamp, in the cave, and in H.A.M.'s tunnel. */
class SergeantDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val s = stage(player)
            loadLabel(player, when {
                SliceInstances.inBase(player) && SliceInstances.fighting(npc) -> "busy"
                SliceInstances.inBase(player) -> if (SliceInstances.sergeantCount(player) > 1) "both" else "one"
                s == SERGEANTS -> "surface"
                s == INFILTRATE && player.location.y > 9000 -> "cave"
                s == INFILTRATE -> "waiting"
                else -> "end"
            })
        }
        label("surface")
            npc(G, AnotherSliceOfHam.SLIMETOES, "You ${nm()}?")
            player("Yes.")
            npc(G, AnotherSliceOfHam.MOSSFISTS, "Generals say we help you rescue Chosen Commander.")
            npc(G, AnotherSliceOfHam.SLIMETOES, "It too important for puny human to do on own. You just get killed.")
            npc(G, AnotherSliceOfHam.MOSSFISTS, "So we come to look after you so you not die.")
            npc(G, AnotherSliceOfHam.SLIMETOES, "Grubfoot say pink robe man take Chosen Commander down this hole into new tunnel.")
            exec { player, _ -> setStage(player, INFILTRATE) }
            goto("end")
        label("cave")
            npc(G, "Look, there new hole with ladder just next to climby-out rope. We go down there.")
            goto("end")
        label("waiting")
            npc(G, "What we waiting for? We must go down into tunnel and rescue Chosen Commander!")
            goto("end")
        label("busy")
            npc(G, "You go quick! I keep guard busy!")
            goto("end")
        label("both")
            options(
                DialogueOption("follow", "Both of you follow me", "Both of you follow me."),
                DialogueOption("onewait", "One of you wait here", "One of you wait here."),
                DialogueOption("bothwait", "Both of you wait here", "Both of you wait here.")
            )
        label("one")
            options(
                DialogueOption("wait", "Wait here", "Wait here."),
                DialogueOption("follow1", "Follow me", "Follow me.")
            )
        label("follow"); npc(G, AnotherSliceOfHam.SLIMETOES, "Okay."); exec { p, _ -> SliceInstances.orderSergeants(p, 2) }; goto("end")
        label("onewait"); npc(G, AnotherSliceOfHam.SLIMETOES, "Okay."); exec { p, n -> SliceInstances.orderSergeants(p, 1, n) }; goto("end")
        label("bothwait"); npc(G, AnotherSliceOfHam.SLIMETOES, "Okay."); exec { p, _ -> SliceInstances.orderSergeants(p, 0) }; goto("end")
        label("wait"); npc(G, AnotherSliceOfHam.SLIMETOES, "Okay."); exec { p, n -> SliceInstances.orderOne(p, n, false) }; goto("end")
        label("follow1"); npc(G, AnotherSliceOfHam.SLIMETOES, "Okay."); exec { p, n -> SliceInstances.orderOne(p, n, true) }; goto("end")
        label("end")
    }
}

/** The ticket goblin at Dorgesh-Kaan station and the ticket dwarf at Keldagrim's. */
class TicketDialogue(private val goblin: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        player("Can I buy a ticket?")
        exec { player, _ -> if (!goblin) loadLabel(player, "dwarf") }
        npc(G, "You don't need to buy a ticket! You're ${nm()}! Without you, this train wouldn't exist!")
        npc(G, "Just board the train and wait for it to travel to Keldagrim.")
        goto("ride")
        label("dwarf")
            npc("There's no need. Under our agreement with the Dorgeshuun, you get free train travel in return for services rendered.")
            goto("ride")
        label("ride")
            exec { player, _ -> SliceListeners.ride(player, goblin) }
    }
}
