package content.quest.summersend

import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/*
 * Summer's End's dialogue, word for word from the RS wiki's transcript (archive/online/rs/transcripts-quests), with
 * "Player" as the player's name. Every ghost needs a ghostspeak amulet; without one they say only "Wooo woo woo."
 */

private const val SUMMER = BeastRealm.SUMMER_REALM
private const val ERIK = BeastRealm.ERIK
private const val JALLEK = BeastRealm.JALLEK
private const val MERANEK = BeastRealm.MERANEK

/** Summer by the farm's portal in the real world. */
class SummerRealDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = SummersEnd.stage(player)
            loadLabel(player, when {
                stage >= SummersEnd.COMPLETE -> "gone"
                !SummersEnd.ghostspeak(player) -> if (stage == 0) "woo-first" else "woo"
                stage == 0 && !isQuestComplete(player, Quests.SPIRIT_OF_SUMMER) -> "not-yet"
                stage == 0 && !SummersEnd.flag(player, SummersEnd.ATTR_TALKED, 1) -> "first"
                stage == 0 -> if (SummersEnd.hasRing(player)) "ring" else "no-ring"
                stage == SummersEnd.DESTROYED -> "elders-wait"
                else -> "afterward"
            })
        }

        label("woo-first")
            player("Summer, what are you doing here? What happe-")
            npc(ChatAnim.NEUTRAL, SummersEnd_SUMMER_REAL, "Woo wooo wooo!")

        label("woo")
            npc(ChatAnim.NEUTRAL, SummersEnd_SUMMER_REAL, "Wooo woo woo!")

        label("not-yet")
            npc(ChatAnim.SAD, SummersEnd_SUMMER_REAL, "Wooo... I can't talk now, $name. Please, finish helping me first.")

        label("gone")
            exec { player, _ -> sendMessage(player, "Summer has gone on to her rest.") }

        label("first")
            exec { player, _ -> SummersEnd.setFlag(player, SummersEnd.ATTR_TALKED, 1) }
            player("Summer, what are you doing here? What happe-")
            npc(ChatAnim.SCARED, SummersEnd_SUMMER_REAL, "$name, I don't have time now! You must come with me right away!")
            player(ChatAnim.ASKING, "Wait, what has happened? Why did the ground shake?")
            exec { player, _ -> loadLabel(player, if (SummersEnd.hasRing(player)) "ring" else "no-ring") }

        label("no-ring")
            npc(ChatAnim.SAD, SummersEnd_SUMMER_REAL, "Oh no, you will need mother's ring. Please, go get it and hurry back here.")
            player("Okay, I'll go get it.")

        label("ring")
            npc(ChatAnim.NEUTRAL, SummersEnd_SUMMER_REAL, "Not here. Please, come with me!")
            options(
                DialogueOption("decline", "Not Right Now", "No, I will just make things worse. The elders told me to stay away."),
                DialogueOption("accept", "Accept Quest", skipPlayer = true),
                title = "Start Summer's End?"
            )

        label("decline")
            npc(ChatAnim.SAD, SummersEnd_SUMMER_REAL, "Please, $name! You must help us! The elders also need you.")

        label("accept")
            exec { player, _ ->
                if (!SummersEnd.meetsLevels(player)) { loadLabel(player, "unskilled"); return@exec }
                if (!startQuest(player, Quests.SUMMERS_END)) { loadLabel(player, "unskilled"); return@exec }
                BeastRealm.enter(player)
            }

        label("unskilled")
            exec { player, _ -> sendMessage(player, "You need 47 Firemaking, 35 Hunter, 45 Mining, 55 Prayer, 23 Summoning and 37 Woodcutting to help Summer.") }

        label("afterward")
            npc(ChatAnim.SAD, SummersEnd_SUMMER_REAL, "Please, $name, come back. We need your help.")
            goto("come")

        label("elders-wait")
            npc(ChatAnim.NEUTRAL, SummersEnd_SUMMER_REAL, "$name, please come back. The elders wish to speak with you.")
            goto("come")

        label("come")
            options(
                DialogueOption("go", "Okay, I'll come.", skipPlayer = true),
                DialogueOption("later", "I need to get some things first.")
            )

        label("go")
            exec { player, _ ->
                if (!SummersEnd.hasRing(player)) { loadLabel(player, "no-ring"); return@exec }
                BeastRealm.enter(player)
            }

        label("later")
    }
}

private const val SummersEnd_SUMMER_REAL = BeastRealm.SUMMER_REAL

/** "Devoid of light": the elders in the veil, the first time through the portal. */
class VeilDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.ASKING, "What's this? What's going on here?")
        exec { player, _ -> if (!SummersEnd.ghostspeak(player)) loadLabel(player, "woo") else loadLabel(player, "talk") }

        label("woo")
            npc(ChatAnim.NEUTRAL, MERANEK, "Woo wooo wooo.")
            goto("talk")

        label("talk")
            npc(ChatAnim.NEUTRAL, MERANEK, "Thank you for coming, $name. We understand that it must be awkward for you to come back after what we said last time.")
            player(ChatAnim.ASKING, "Come back? Is this the farm? What happened?")
            npc(ChatAnim.NEUTRAL, ERIK, "Oh, no, we're some place else now. It's hard to explain but Jallek should be able to shed some light on the situation.")
            npc(ChatAnim.NEUTRAL, JALLEK, "Actually, I think we should explain it from the beginning.")
            player("Please do, this is all very confusing. As far as I've understood, I shouldn't even be here.")
            npc(ChatAnim.SAD, ERIK, "Nobody should, $name, but fate has been rather cruel to us all.")
            npc(ChatAnim.SAD, ERIK, "It all started around four hundred years ago, when we moved here from Varrock to set up a farm of our own. I'm sure Summer has already told you what happened then.")
            player("Yes, she told me that first her mother died and then the rest of you were murdered.")
            npc(ChatAnim.SAD, ERIK, "Yes, my beloved Jennica died from spider poisoning about a year before the attack. What happened to her soul, we do not know. We can only hope she did not become a victim of the Beast's. Then the rest of us, except for")
            npc(ChatAnim.SAD, ERIK, "Gargon, were murdered.")
            player(ChatAnim.ASKING, "Who is Gargon?")
            npc(ChatAnim.NEUTRAL, ERIK, "He worked alongside Meranek and Jallek, but was away on an errand at the time of the attack. I can only assume he is long since dead by now.")
            player("Oh, okay. Sorry for interrupting you, please go on.")
            npc(ChatAnim.SAD, ERIK, "As we died, we did not get to move on as people normally do. Instead, we were trapped in this realm. Every day since then, the Beast has been slowly draining energy from our souls. The pain is constant and horrible, but, sad")
            npc(ChatAnim.SAD, ERIK, "to say, we have almost become used to it now. But the first few weeks... we could do nothing but scream from agony.")
            npc(ChatAnim.NEUTRAL, JALLEK, "We don't exactly know what the Beast is, but it's been here for a lot longer than we have. As Erik mentioned, it feeds directly on souls which fuels the dark energies that keeps it...alive, I suppose. We suspect that before we")
            npc(ChatAnim.NEUTRAL, JALLEK, "arrived, it outright devoured every soul it came across. The veil between our worlds was still strong then...but that has started to change.")
            npc(ChatAnim.NEUTRAL, JALLEK, "Not soon after our arrival, we could feel the veil separating the Beast's realm from yours growing weaker and weaker. It's as if the Beast is trying to claw its way through.")
            player(ChatAnim.ANGRY, "But then there is even more reason to stop it! If it gets through, it will have all the people of Gielinor to feed upon!")
            npc(ChatAnim.SAD, MERANEK, "Yes, we also thought of this...and it would no longer be in need of us...")
            npc(ChatAnim.NEUTRAL, JALLEK, "Over the centuries, it seems to have made quite a bit of progress...but that is nothing compared to what has happened since Summer brought you over to try to help us.")
            npc(ChatAnim.SCARED, MERANEK, "It has broken free, $name, and it's more powerful than ever.")
            npc(ChatAnim.ASKING, JALLEK, "I assume you felt the ground shake?")
            player("Yes, there was a short earthquake right before Summer appeared at the Wilderness Wall again. What happened?")
            npc(ChatAnim.NEUTRAL, JALLEK, "It is breaking through the veil. With its new powers, it has started crashing through the realms. That actually explains where we are right now.")
            player(ChatAnim.ASKING, "What do you mean?")
            npc(ChatAnim.NEUTRAL, JALLEK, "This void...we're actually inside the veil that separates our two realms. It has grown so weak that even we can enter it.")
            player(ChatAnim.ASKING, "You're saying that we're in the Abyss? I don't remember it being this...this bright.")
            npc(ChatAnim.NEUTRAL, JALLEK, "No, this is not the Abyss. The Beast is not so patient that it's trying to find an actual path to our world – it is creating its own. The Abyss is all around us, but the Beast is crashing its way straight through it, pushing everything")
            npc(ChatAnim.NEUTRAL, JALLEK, "aside – leaving nothing but this void.")
            npc(ChatAnim.NEUTRAL, ERIK, "As you probably understand, we must act now. It doesn't matter how powerful it is, we must stop it.")
            npc(ChatAnim.NEUTRAL, ERIK, "And...as you've dealt with it before and...and because you are partly responsible for how quickly this is all evolving, we were hoping that you would be willing to try to set things straight again.")
            player(ChatAnim.ANGRY, "You can't blame me for this! Just asking me to help would've been perfectly fine.")
            npc(ChatAnim.SAD, ERIK, "I...I apologise.")
            player(ChatAnim.ASKING, "So, what is it we must do? How can we defeat this thing?")
            npc(ChatAnim.NEUTRAL, MERANEK, "As we mentioned last time we saw you, we have tried before, and failed. But we were hoping that, with your help, this time we might succeed.")
            npc(ChatAnim.NEUTRAL, MERANEK, "There is a cave just north of the farm – the first thing we need to do is lure it in there.")
            npc(ChatAnim.NEUTRAL, MERANEK, "Once inside, we can go along with our old plan on how to defeat it, but we will give you further instructions once we've got it where we want it.")
            npc(ChatAnim.NEUTRAL, ERIK, "We were thinking that maybe you could lure it like you did before? By gaining its attention with newly summoned souls.")
            npc(ChatAnim.NEUTRAL, JALLEK, "However, you should know that if there's anything the Beast is familiar with, it's souls. I doubt it'll be possible to do it exactly the same way as last time. You need to find a new type of soul to lure it with. Not just a new shape,")
            npc(ChatAnim.NEUTRAL, JALLEK, "but the spirit itself must be of a completely different type, and not one of the three you last used. Aside from being marked by a symbol, the discs north of the farm are also colour coded – this might give you some useful")
            npc(ChatAnim.NEUTRAL, JALLEK, "information as to what kind of soul you must use. Once you have the Beast in tow, enter the cave before it manages to claim the spirit.")
            player("Alright, I should be able to do that.")
            npc(ChatAnim.HAPPY, ERIK, "Thank you, $name. May Saradomin be with you.")
            options(
                DialogueOption("faith", "I'm sure he will be."),
                DialogueOption("nofaith", "Oh no, I'm not putting my faith in him.")
            )

        label("faith")
            exec { player, _ -> setAttribute(player, SummersEnd.ATTR_FAITH, 1) }
            goto("cave")

        label("nofaith")
            exec { player, _ -> setAttribute(player, SummersEnd.ATTR_FAITH, 2) }
            npc(ChatAnim.NEUTRAL, ERIK, "Well, then may whoever you choose to follow be with you. Regardless of who it is, you will need it.")
            goto("cave")

        label("cave")
            npc(ChatAnim.NEUTRAL, MERANEK, "Now get that cave open and lure the Beast inside.")
            player("Will do.")
            exec { player, _ -> SummersEnd.setStage(player, SummersEnd.LURE) }
    }
}

/** "Guiding the Beast": the elders and Summer in the farm while the Beast is still loose. */
class FarmSpiritDialogue(private val name: String, private val who: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                !SummersEnd.ghostspeak(player) -> "woo"
                who == MERANEK -> "meranek"
                who == JALLEK -> "jallek"
                who == ERIK -> "erik"
                else -> "summer"
            })
        }

        label("woo")
            npc(ChatAnim.NEUTRAL, who, "Wooo woo woo.")

        label("meranek")
            npc(ChatAnim.NEUTRAL, MERANEK, "Erik and Jallek may have seemed a bit harsh last time you were here, but please don't think any less of them, $name. We have suffered from the Beast for centuries, and time moves even more slowly when you're")
            npc(ChatAnim.SAD, MERANEK, "in constant pain. We're just afraid it will get worse.")
            options(
                DialogueOption("meranek-what", "What should I do now?"),
                DialogueOption("end", "Yes, that's understandable.")
            )

        label("meranek-what")
            npc(ChatAnim.NEUTRAL, MERANEK, "Last time we tried to defeat the Beast, Jallek came up with a plan to break through its defences. We need to lure it into the cave north of the farm before we can put our plan into action, though.")
            player("Oh, yes, that's right, you want me to lure it into the cave.")
            npc(ChatAnim.NEUTRAL, MERANEK, "That's correct. Then we will go from there.")

        label("jallek")
            npc(ChatAnim.HAPPY, JALLEK, "You should know that we're really glad that you have come back to help us, $name.")
            player("Even if I didn't want to, I don't have much choice. We can't let the Beast get through to Gielinor or even more people will suffer.")
            npc(ChatAnim.NEUTRAL, JALLEK, "That is very true. Well, good luck.")
            options(
                DialogueOption("jallek-what", "Wait, what was I supposed to do again?"),
                DialogueOption("end", "Thank you.")
            )

        label("jallek-what")
            npc(ChatAnim.NEUTRAL, JALLEK, "We have a plan to defeat the Beast, but first we must get it into the cave north of the farm. You should be able to lure it with a newly summoned soul, like you did before. But be careful, it has already become familiar with some")
            npc(ChatAnim.NEUTRAL, JALLEK, "of them, so it needs to be something completely new.")
            player("Alright, I will do my best.")
            npc(ChatAnim.HAPPY, JALLEK, "Thank you.")

        label("erik")
            npc(ChatAnim.ASKING, ERIK, "Thank you for wanting to help us out, $name. Have you lured the Beast into the cave yet?")
            options(
                DialogueOption("erik-cave", "What cave?"),
                DialogueOption("end", "I'm working on it.")
            )

        label("erik-cave")
            npc(ChatAnim.NEUTRAL, ERIK, "The one just north of the farm. You should try to lure it in using a recently summoned soul, like you did before.")
            npc(ChatAnim.NEUTRAL, ERIK, "The Beast has probably grown familiar with the types you've already used to harm it with the discs, though, so you should try using something that's new to it.")
            player("Sure, I can do that.")

        label("summer")
            npc(ChatAnim.HAPPY, SUMMER, "Thank you so much for coming back to help us, $name. I hope we can defeat it before it's too late.")
            options(
                DialogueOption("summer-what", "What was I supposed to do again?"),
                DialogueOption("end", "I hope so, too.")
            )

        label("summer-what")
            npc(ChatAnim.NEUTRAL, SUMMER, "You open the cave entrance north of the farm and get the beast in there. The elders think you will be able to lure it using one of those creatures like you did when you lured it to the discs. But apparently you should use a new type")
            npc(ChatAnim.NEUTRAL, SUMMER, "of creature this time.")
            player("Oh yeah, that's right. I'll get right on it.")

        label("end")
    }
}

/** "First room: Distraction": Meranek once the Beast is in the cave. */
class MeranekRoomDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                !SummersEnd.ghostspeak(player) -> "woo"
                !SummersEnd.flag(player, SummersEnd.ATTR_TALKED, 2) -> "first"
                else -> "after"
            })
        }

        label("woo")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "Wooo woo woo.")

        label("first")
            exec { player, _ -> SummersEnd.setFlag(player, SummersEnd.ATTR_TALKED, 2) }
            npc(ChatAnim.HAPPY, BeastRealm.MERANEK_CAVE, "Well done, $name, I did not believe that you would be able to get the Beast in here – maybe Summer's faith in you is justified.")
            player(ChatAnim.ASKING, "Maybe so, Meranek, but luring the Beast is one thing, harming it is quite another! Now that we have it trapped, what do you propose we do?")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "Fear not, we have a plan. The roots around the chamber are cursed – they burn with a supernatural intensity. We believe that the Beast's vision will not be able to distinguish between these fires and a soul, drawing it")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "towards them.")
            goto("burn-it")

        label("burn-it")
            player(ChatAnim.ASKING, "So, your plan is to burn it? That's it? I'm sorry, Meranek, but that's preposterous. Fire won't damage a creature this powerful.")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "You are correct that the fire will not harm the Beast, but it will surprise it. We have studied this creature for centuries and we have noticed a weakness in its chest – where the Beast stores the energy of the souls it devours.")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "Once it is stunned I will strike and try to break through its protective armour.")
            player("So, I need to gather the roots from around this chamber to build fires and lure the Beast, then you will attack?")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "Exactly...")
            player(ChatAnim.ANGRY, "You take all the glory while I'm scuttling around gathering twigs?")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "Yes. But you must be on your guard: the Beast can recognise when it's being threatened, and it won't take kindly to it. So keep your eyes, as well as ears, open and try to stay out of the way of its attacks.")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "I should also warn you that no amount of armour will protect you from the Beast's attacks. So, to allow you as much mobility as possible, I suggest you only bring the most necessary equipment – armour and weapons will be")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "useless for you here.")
            npc(ChatAnim.ASKING, BeastRealm.MERANEK_CAVE, "So, are you ready, $name?")
            options(
                DialogueOption("begin", "Yes, I am.", skipPlayer = true),
                DialogueOption("again", "Could you explain that again?"),
                DialogueOption("not", "No, I'm not.")
            )

        label("again")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "The roots around the chamber are cursed – they burn with a supernatural intensity. We believe that the Beast's vision will not be able to distinguish between these fires and a soul, drawing it towards them.")
            goto("burn-it")

        label("after")
            npc(ChatAnim.ASKING, BeastRealm.MERANEK_CAVE, "Are you ready to face the Beast, $name, or do you want me to repeat what you must do?")
            options(
                DialogueOption("begin", "I'm ready.", skipPlayer = true),
                DialogueOption("again-after", "Could you explain it again?", skipPlayer = true),
                DialogueOption("not", "No, I'm not ready.")
            )

        label("again-after")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "The roots around the chamber are cursed – they burn with a supernatural intensity. We believe that the Beast's vision will not be able to distinguish between these fires and a soul, drawing it towards them.")
            goto("burn-it")

        label("begin")
            exec { player, _ -> BeastRealm.begin(player) }

        label("not")
            exec { player, _ -> BeastRealm.notReady(player) }
    }
}

/** "Second room: Separation": Jallek beside the dark core's room. */
class JallekRoomDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                !SummersEnd.ghostspeak(player) -> "woo"
                !SummersEnd.flag(player, SummersEnd.ATTR_TALKED, 4) -> "first"
                else -> "after"
            })
        }

        label("woo")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Wooo woo woo.")

        label("first")
            exec { player, _ -> SummersEnd.setFlag(player, SummersEnd.ATTR_TALKED, 4) }
            npc(ChatAnim.HAPPY, BeastRealm.JALLEK_CAVE, "Very well done, $name, we've managed to shatter the Beast's chest plate.")
            npc(ChatAnim.ASKING, BeastRealm.JALLEK_CAVE, "I'm guessing Meranek didn't explain exactly what its weakness is?")
            player("Well, kind of. He just mentioned that its weakness is in its chest, where it stores the energy from the souls it devours.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Yes, I thought as much.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Anyway, the Beast is no ordinary life form. Actually...it's not a life form at all. As mentioned before, it's a supernatural being that sustains itself by feeding on the souls of the living and the dead. The parts of a soul it")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "devours do not die until the Beast has used up all the energy.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "In other words, the souls are still alive within the Beast.")
            player(ChatAnim.ASKING, "Wait, so you're saying that parts of you, Summer, and everyone else are still alive in there?")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Yes, but the energy is severely corrupted. This creates something that I cannot explain as anything but a separate creature within the Beast. This being is in fact the dark core of souls the beast draws power from –")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "which is the energy Meranek mentioned. It has, until now, been shielded behind the Beast's chest plate, so we need to take advantage of this weakness before it has regenerated itself.")
            player(ChatAnim.ASKING, "How can we do that?")
            goto("jallek-prep")

        label("jallek-prep")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "In preparation for finally being able to fully destroy the Beast, I must weaken it. Over the centuries I have studied the creature, I have also managed to understand and use some of the dark powers that circulate here. I can cast")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "something of a weakening spell at it, but it requires timing.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "First of all, I must be able to get a clear shot at the Beast's head. Secondly, I can only do so while the dark core is not within the Beast's body, lest it soaks up any harm I try to do to it, and it will just strike at the")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "remains of our souls.")
            player(ChatAnim.ASKING, "I'm guessing that's where I come in?")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Correct. As the Beast has been drawing power from your soul, parts of you must also be in there. When the creature comes out of the Beast's chest, it will likely try to return to its true owner – namely you, $name.")
            player("Okay, so I just need to get these fragments of my soul back. I guess I can do that.")
            npc(ChatAnim.ANGRY, BeastRealm.JALLEK_CAVE, "No! You definitely must not! The energy has been corrupted by the Beast. It may still be drawn to you, but if you come in contact with it, you will gain nothing but pain.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "So, you must stay out of its way, but at the same time make sure to lure it far away so that the Beast cannot get it back.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "There are soft patches of soil in this cave. Use a spade to dig holes in the soil and then use yourself as a bait to trick the dark core into the holes. When the Beast then bends over to get it back, I will strike.")
            player("Okay, so I dig holes in the ground and act as live bait for the dark core, trying to get it to fall into one of them?")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Yes, while also keeping it away from the Beast. If the Beast happens to get it back, just wait for it to get loose again.")
            npc(ChatAnim.ASKING, BeastRealm.JALLEK_CAVE, "Did you understand all of that?")
            options(
                DialogueOption("begin", "Yes, I know what to do.", skipPlayer = true),
                DialogueOption("jallek-prep", "No, can you explain it again?", skipPlayer = true),
                DialogueOption("not", "Actually, I don't think I'm ready just yet.")
            )

        label("after")
            npc(ChatAnim.ASKING, BeastRealm.JALLEK_CAVE, "Are you ready to face the Beast?")
            options(
                DialogueOption("begin", "Yes, I am.", skipPlayer = true),
                DialogueOption("jallek-prep", "No, can you tell me what to do?", skipPlayer = true),
                DialogueOption("not", "Actually, I don't think I'm ready just yet.")
            )

        label("begin")
            exec { player, _ -> BeastRealm.begin(player) }

        label("not")
            exec { player, _ -> BeastRealm.notReady(player) }
    }
}

/** "Third room: Destruction": Erik, with Jallek and Meranek, by the graves. */
class ErikRoomDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                !SummersEnd.ghostspeak(player) -> "woo"
                !SummersEnd.flag(player, SummersEnd.ATTR_TALKED, 8) -> "first"
                else -> "after"
            })
        }

        label("woo")
            npc(ChatAnim.NEUTRAL, BeastRealm.ERIK_CAVE, "Woo wooo woo wooo.")

        label("first")
            exec { player, _ -> SummersEnd.setFlag(player, SummersEnd.ATTR_TALKED, 8) }
            npc(ChatAnim.HAPPY, BeastRealm.ERIK_CAVE, "Well done, $name. The Beast appears weak enough now – it is time we defeat it for good.")
            goto("jallek-spells")

        label("jallek-spells")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "If the spells have had the effect we've hoped for, we should be able to do some more direct harm to the Beast's actual existence now.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "It is a creature born from an overwhelming presence of pain and torment, so we must strike it down with holy power.")
            npc(ChatAnim.SAD, BeastRealm.JALLEK_CAVE, "Unfortunately, holiness is something the Beast has long since drained from our souls, so we still need your help, $name.")
            npc(ChatAnim.ASKING, BeastRealm.MERANEK_CAVE, "Remember when you helped Summer strengthen her soul?")
            player("Yes, I remember. I brought back memories and experiences from her past.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Exactly. We need you to do something similar now.")
            npc(ChatAnim.SAD, BeastRealm.ERIK_CAVE, "This is the cave where Gargon buried us, many years ago – the same cave where we buried my beloved Jennica.")
            npc(ChatAnim.NEUTRAL, BeastRealm.ERIK_CAVE, "The graves are monuments built in our memory, and thus strong anchors to our souls.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "We will return into our graves and you must bless them to temporarily strengthen our souls and give us the power to strike at the Beast.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "However, this land has been corrupted by its evil presence, so we can't stay in the ground for long. Additionally, the Beast will most likely be trying to drain us completely dry when it realises what we're up to.")
            npc(ChatAnim.NEUTRAL, BeastRealm.MERANEK_CAVE, "We must travel from grave to grave, and at the right moment, when the Beast is channeling its own powers, you must bless one of the graves we're currently in.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Depending on what part of its dark energy it's currently drawing power from, you must bless the right grave so that the correct one of us can cause a backlash of power.")
            npc(ChatAnim.NEUTRAL, BeastRealm.ERIK_CAVE, "Now that the Beast has been weakened, you should be able to tell the souls apart by colour as well as shape, so stay focused.")
            npc(ChatAnim.NEUTRAL, BeastRealm.JALLEK_CAVE, "Also, keep in mind that we must all strike at the Beast once each! Our souls are different, and only then will the Beast be defeated. Remember that, $name.")
            npc(ChatAnim.ASKING, BeastRealm.MERANEK_CAVE, "Are you ready, $name?")
            options(
                DialogueOption("begin", "Yes, I am ready.", skipPlayer = true),
                DialogueOption("jallek-spells", "Can you explain that again?"),
                DialogueOption("not", "No, I'm not ready yet.")
            )

        label("after")
            npc(ChatAnim.HAPPY, BeastRealm.ERIK_CAVE, "Well done, $name. The Beast appears weak enough now – it is time we defeat it for good.")
            npc(ChatAnim.ASKING, BeastRealm.MERANEK_CAVE, "Are you ready, $name?")
            options(
                DialogueOption("begin", "Yes, I am ready.", skipPlayer = true),
                DialogueOption("jallek-spells", "Could you tell me what to do?", skipPlayer = true),
                DialogueOption("not", "No, I'm not ready yet.")
            )

        label("begin")
            exec { player, _ -> BeastRealm.begin(player) }

        label("not")
            exec { player, _ -> BeastRealm.notReady(player) }
    }
}

/** "Salvation": Summer in the grave room once the Beast is destroyed. She is strong enough to be heard without an amulet. */
class SalvationSummerDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (SummersEnd.flag(player, SummersEnd.ATTR_TALKED, 16)) loadLabel(player, "again") }
        exec { player, _ -> SummersEnd.setFlag(player, SummersEnd.ATTR_TALKED, 16) }
        npc(ChatAnim.HAPPY, SUMMER, "You did it, $name! You defeated the Beast!")
        player("Yeah, it appears I did.")
        npc(ChatAnim.HAPPY, SUMMER, "Thank you so, so much! You have saved our souls! I'm feeling stronger already.")
        player("I'm just glad I could be of help.")
        npc(ChatAnim.HAPPY, SUMMER, "You did more than just helping out. You're a hero, $name!")
        player(ChatAnim.HAPPY, "Hah. I guess so.")
        npc(ChatAnim.NEUTRAL, SUMMER, "You should speak to the elders, I'm sure they will want to thank you, as well.")

        label("again")
            npc(ChatAnim.NEUTRAL, SUMMER, "The elders want to talk to you, $name.")
    }
}

/** The elders in the grave room once the Beast is destroyed: [first] is whichever of them was spoken to. */
class SalvationElderDialogue(private val name: String, private val first: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (!SummersEnd.ghostspeak(player)) loadLabel(player, "woo") }
        npc(ChatAnim.HAPPY, first, "You did great, $name! The Beast stood no chance!")
        player("I couldn't have done it without your help, though.")
        npc(ChatAnim.HAPPY, BeastRealm.MERANEK_CAVE, "Hah. Maybe so, but we were forced to fight, whereas you chose to do so to help us.")
        npc(ChatAnim.HAPPY, BeastRealm.JALLEK_CAVE, "Yes, you are the true hero here, $name.")
        npc(ChatAnim.NEUTRAL, BeastRealm.ERIK_CAVE, "But this is not the place to talk. Please, come and talk to us outside of the cave, we have some things we want to give you.")
        options(
            DialogueOption("come", "Alright, I'll come with you.", skipPlayer = true),
            DialogueOption("minute", "I'll be there in a minute.", skipPlayer = true)
        )

        label("come")
            exec { player, _ -> BeastRealm.followElders(player) }

        label("minute")
            exec { player, _ -> BeastRealm.eldersLeave(player) }

        label("woo")
            npc(ChatAnim.NEUTRAL, first, "Wooo woo woo.")
    }
}

/** "Shining Spirit": the elders and Summer outside the cave, and the gifts. [first] is whichever elder was spoken to. */
class ShiningSpiritDialogue(private val name: String, private val first: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                first == SUMMER -> loadLabel(player, "summer")
                !SummersEnd.ghostspeak(player) -> loadLabel(player, "woo")
            }
        }
        npc(ChatAnim.HAPPY, first, "Words cannot express how grateful we are – we are free of the Beast's torment!")
        exec { player, _ -> if (getVarbit(player, SummersEnd.VARBIT_CAVE) == 0) loadLabel(player, "gifts") }
        npc(ChatAnim.NEUTRAL, first, "Now let us forever seal this cave, just to be sure that its evil aura is firmly trapped.")
        exec { player, _ -> BeastRealm.sealCave(player) }
        goto("gifts")

        label("gifts")
            npc(ChatAnim.NEUTRAL, ERIK, "Before we move on, we have a few things to give you to show our appreciation for everything you've done.")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "full") }
            player(ChatAnim.ASKING, "Wait, you're leaving? Where are you going?")
            npc(ChatAnim.NEUTRAL, JALLEK, "Death, $name. With the Beast no longer keeping us trapped here, we can finally die.")
            player(ChatAnim.SAD, "That doesn't really seem like a happy ending...")
            npc(ChatAnim.NEUTRAL, JALLEK, "We have waited for this moment for hundreds of years. It's a relief that we can finally get our eternal rest.")
            npc(ChatAnim.SAD, SUMMER, "Please don't be sad, $name. You'll always have mother's ring to remember us by.")
            npc(ChatAnim.NEUTRAL, SUMMER, "Also, now that I am stronger, I can finally give it a proper blessing.")
            line("Summer closes her eyes and concentrates for a moment.")
            npc(ChatAnim.NEUTRAL, SUMMER, "You should now be able to use the ring to go through all the portals leading into this realm. There are the strong ones, which you've been able to pass through before. Then there are the weak ones, which look similar but they just")
            npc(ChatAnim.NEUTRAL, SUMMER, "don't glow quite as strongly.")
            npc(ChatAnim.NEUTRAL, SUMMER, "Finally, there are the very weak portals. These portals don't give out a glow at all, and are thus completely invisible. They may be very difficult to find, but I've heard that there are a few of them scattered across the")
            npc(ChatAnim.NEUTRAL, SUMMER, "Wilderness. Portals tend to appear in locations with an already strong spiritual presence, so I suggest starting to look there. You must then operate your ring in the right spot to go through it. If you're not standing in or right")
            npc(ChatAnim.NEUTRAL, SUMMER, "next to a portal, the ring simply won't give out a response.")
            player(ChatAnim.ASKING, "So I just wear the ring on my finger and operate it when I think I'm next to a portal?")
            npc(ChatAnim.NEUTRAL, SUMMER, "Yes, that's correct. And, as I mentioned, they tend to appear in places where the presence of spirits is already strong – like here on the farm or in the village.")
            player("Alright, I'll keep that in mind.")
            npc(ChatAnim.NEUTRAL, MERANEK, "I also have something I want to give you, $name – I want you to have this shield.")
            exec { player, _ -> addItemOrDrop(player, Items.SPIRIT_SHIELD_13734) }
            npc(ChatAnim.NEUTRAL, MERANEK, "I made it myself a long, long time ago, when I was still alive. It may not be much in its own right, but during our early struggles against the Beast, Jallek came up with a way of making it stronger.")
            npc(ChatAnim.NEUTRAL, MERANEK, "He used a holy elixir and the power of Saradomin to bless the shield, making it more powerful, and then he created a series of sigils to attach to it. Each sigil strengthens the shield with different powers. However,")
            npc(ChatAnim.NEUTRAL, MERANEK, "once one has been attached to a shield, it cannot be removed and no other sigils can be attached with it.")
            npc(ChatAnim.SAD, MERANEK, "The shields became very powerful, but, unfortunately, I lost all of the parts in one of the Beast's violent outbreaks about a hundred years ago. If you happen to come across any holy elixir or sigils during your travels in")
            npc(ChatAnim.NEUTRAL, MERANEK, "the Wilderness, you could probably put them together yourself.")
            npc(ChatAnim.NEUTRAL, JALLEK, "And even if you can't, you may be able to find someone skilled enough to do it for you.")
            exec { player, _ -> if (getAttribute(player, SummersEnd.ATTR_FAITH, 1) == 2) loadLabel(player, "doubt") }
            player(ChatAnim.ASKING, "Hmm. Let's see if I got this straight. This shield you're giving me now, I can bless it using holy elixir and the powers of Saradomin?")
            npc(ChatAnim.NEUTRAL, MERANEK, "That's correct.")
            goto("sigil")

        label("doubt")
            player(ChatAnim.ASKING, "Hmm. Let's see if I got this straight. This shield you're giving me now, I can bless it using holy elixir and the supposedly holy powers of Saradomin?")
            npc(ChatAnim.SAD, MERANEK, "It is sad to see that you don't have faith in Saradomin, but yes, that is correct.")
            goto("sigil")

        label("sigil")
            player(ChatAnim.ASKING, "And once it has been blessed, I can attach a magical sigil to it?")
            npc(ChatAnim.NEUTRAL, MERANEK, "That is also correct. If you can't bless it yourself, you may be able to find a holy man of Saradomin to do it for you.")
            player(ChatAnim.HAPPY, "Alright. Thank you very much for these gifts.")
            npc(ChatAnim.NEUTRAL, ERIK, "It is the least we can do, $name. Now it is time for us to leave. Farewell, and good luck on your adventures.")
            npc(ChatAnim.NEUTRAL, MERANEK, "Goodbye, $name, and be sure to put that shield to use.")
            npc(ChatAnim.NEUTRAL, JALLEK, "Goodbye and thank you for everything.")
            npc(ChatAnim.SAD, SUMMER, "Please don't forget us, $name. Farewell...")
            exec { player, _ ->
                finishQuest(player, Quests.SUMMERS_END)
                BeastRealm.farewell(player)
            }

        label("full")
            npc(ChatAnim.NEUTRAL, ERIK, "You don't seem to have enough inventory space to hold what we want to give you.")
            player("Oh, I will just go and clear out some space then.")
            npc(ChatAnim.NEUTRAL, ERIK, "Okay. Don't be too long, please.")

        label("summer")
            npc(ChatAnim.NEUTRAL, SUMMER, "The elders want to talk to you, $name.")

        label("woo")
            npc(ChatAnim.NEUTRAL, first, "Wooo woo woo.")
    }
}

/** The realm's edge. */
class EdgeDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("yes", "Yes.", skipPlayer = true),
            DialogueOption("never", "Yes, and don't ask me again.", skipPlayer = true),
            DialogueOption("no", "No.", skipPlayer = true),
            title = "Are you sure you want to go back to the real world?"
        )

        label("yes")
            exec { player, _ -> BeastRealm.leaveToRealWorld(player) }

        label("never")
            exec { player, _ ->
                setAttribute(player, SummersEnd.ATTR_NO_ASK, true)
                BeastRealm.leaveToRealWorld(player)
            }

        label("no")
    }
}
