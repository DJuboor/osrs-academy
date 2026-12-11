package content.quest.shadowofthestorm

import content.data.Quests
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.BANISHED
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.BRIEFED
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.COMPLETE
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.FIGHT
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.JOINED
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.RITUAL
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SECOND_RITUAL
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SHOWN_BOOK
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SIGIL
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SLAIN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SPOKEN_BADDEN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SPOKEN_GOLEM
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SPOKEN_MATTHEW
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.STARTED
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_BADDEN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_DAVE
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_GOLEM
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_REEN
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/*
 * The people of Shadow of the Storm. There is no 2004 script for this quest (it is from 2005) and the OSRS wiki's
 * transcript could not be fetched from the build machine, so these lines are written from the 2009 walkthrough and the
 * quest helper: every branch, fact, name and option label is the quest's, the wording is not Jagex's word for word.
 */

const val REEN = 2899
const val BADDEN = 2902
const val DENATH = 2904
const val ERIC = 2906
const val EVIL_DAVE = 2910
const val MATTHEW = 2911
const val JENNIFER = 2913
const val TANYA = 2915
const val PATRICK = 2917
const val CLAY_GOLEM = 1910

/** Father Reen replaces a lost Silverlight for as long as the quest needs one. */
private fun replaceSilverlight(player: Player): Boolean {
    if (!ShadowOfTheStorm.inProgress(player) || ShadowOfTheStorm.stage(player) >= SLAIN) return false
    if (ShadowOfTheStorm.owns(player, ShadowOfTheStorm.SILVERLIGHT) || ShadowOfTheStorm.owns(player, ShadowOfTheStorm.DYED_SILVERLIGHT)) return false
    addItemOrDrop(player, ShadowOfTheStorm.SILVERLIGHT, 1)
    return true
}

/** A recruit takes one sigil, and the player must be left with one of their own. */
private fun handOverSigil(player: Player): Boolean {
    if (amountInInventory(player, SIGIL) < 2) return false
    return removeItem(player, Item(SIGIL, 1))
}

/** Father Reen: outside Al Kharid's bank until the player joins the cult, then at Uzer beside Badden. */
class ReenDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = ShadowOfTheStorm.stage(player)
            loadLabel(player, when {
                stage == 0 -> if (player.questRepository.getQuest(Quests.SHADOW_OF_THE_STORM).hasRequirements(player)) "begin" else "not_ready"
                replaceSilverlight(player) -> "silverlight"
                stage < JOINED -> "go_to_badden"
                stage < BANISHED -> "waiting"
                stage == BANISHED -> if (getVarbit(player, VB_REEN) >= 2) "coming" else "recruit"
                stage < SLAIN -> "coming"
                else -> "done"
            })
        }

        label("not_ready")
            npc(ChatAnim.NEUTRAL, REEN, "I am looking for someone who has faced a demon before and knows the ruins of Uzer. You are not that person yet.")
            line("You need to have completed Demon Slayer and The Golem, and to have level 30 Crafting, to start Shadow of the Storm.")

        label("begin")
            npc(ChatAnim.HALF_ASKING, REEN, "You there! Are you the adventurer who killed the demon Delrith with the sword Silverlight?")
            options(
                DialogueOption("me", "That's me!"),
                DialogueOption("not_me", "No, you must be thinking of someone else.")
            )
        label("not_me")
            npc(ChatAnim.SAD, REEN, "A pity. I am in need of a demon slayer.")
        label("me")
            npc(ChatAnim.HAPPY, REEN, "Then Saradomin has sent you. I am Father Reen. For years I have hunted a demon far worse than Delrith: Agrith-Naar.")
            npc(ChatAnim.WORRIED, REEN, "A group of dark wizards has gathered in the ruins of Uzer, in the desert to the east, and they mean to summon him. My colleague Father Badden is watching them.")
            npc(ChatAnim.HALF_ASKING, REEN, "You have the one sword that can kill such a creature. Will you go to Uzer and help Badden?")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start the Shadow of the Storm quest?"
            )
        label("no")
            player("I'm sorry, I have other things to do.")
            npc(REEN, "Then I shall pray that someone else comes by before it is too late.")
        label("yes")
            player(ChatAnim.FRIENDLY, "Yes, I'll help.")
            npc(ChatAnim.HAPPY, REEN, "Bless you. Find Father Badden by the stairs into the ruins of Uzer. And take Silverlight with you: without it the demon cannot be killed.")
            exec { player, _ ->
                startQuest(player, Quests.SHADOW_OF_THE_STORM)
                if (replaceSilverlight(player)) sendMessage(player, "Father Reen gives you a Silverlight of your own.")
            }

        label("silverlight")
            npc(ChatAnim.ANNOYED, REEN, "You have lost Silverlight? The order keeps more than one blade blessed for this work. Take this, and guard it better.")
            item(Item(ShadowOfTheStorm.SILVERLIGHT), "Father Reen hands you Silverlight.")

        label("go_to_badden")
            npc(REEN, "Father Badden is waiting for you at Uzer, east across the desert beyond the Shantay Pass. Do as he asks.")

        label("waiting")
            npc(ChatAnim.WORRIED, REEN, "I could not sit in Al Kharid while you walked among demon worshippers. Has the creature been dealt with?")
            player("Not yet.")
            npc(ChatAnim.WORRIED, REEN, "Then go carefully. If you lose Silverlight, come to me.")

        label("recruit")
            player(ChatAnim.WORRIED, "Denath was Agrith-Naar all along. The ritual sent him back to his own world, and I need eight people in the circle to summon him here again.")
            npc(ChatAnim.ANGRY, REEN, "You want a priest of Saradomin to stand in a demonic circle and chant to a demon? Never! It is evil, and that is the end of it.")
            options(
                DialogueOption("simple", "Oh, don't be so simple-minded!"),
                DialogueOption("right", "I suppose you're right.")
            )
        label("right")
            npc(ChatAnim.ANNOYED, REEN, "Of course I am right. There must be another way.")
        label("simple")
            player("In his own world he can do whatever he likes to ours. Here, he can be killed. Summoning him is the only way to stop him.")
            npc(ChatAnim.SAD, REEN, "...Saradomin forgive me. You are right, and Badden has been saying so for years. I shall need one of those sigils.")
            exec { player, _ -> loadLabel(player, if (handOverSigil(player)) "reen_joins" else "need_sigil") }
        label("need_sigil")
            line("You need a demonic sigil to give away as well as one to keep.", "The dead cultists dropped theirs, and Jennifer's mould casts more.")
        label("reen_joins")
            item(Item(SIGIL), "You give Father Reen a demonic sigil.")
            npc(REEN, "I shall wait for you in the throne room. Saradomin guard us all.")
            exec { player, _ -> setVarbit(player, VB_REEN, 2, true) }

        label("coming")
            npc(REEN, "I shall be in the circle when you need me.")

        label("done")
            npc(ChatAnim.HAPPY, REEN, "Agrith-Naar is dead, and by a blade he himself has darkened. Saradomin's work is done here, thanks to you.")
    }
}

/** Father Badden, by the stairs into the ruins of Uzer. */
class BaddenDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = ShadowOfTheStorm.stage(player)
            loadLabel(player, when {
                stage < STARTED -> "stranger"
                stage == STARTED -> "meet"
                stage < BANISHED -> "reminder"
                stage == BANISHED -> if (getVarbit(player, VB_BADDEN) >= 2) "coming" else "recruit"
                stage < SLAIN -> "coming"
                else -> "done"
            })
        }

        label("stranger")
            npc(ChatAnim.ANNOYED, BADDEN, "This is no place for sightseers. Move along.")

        label("meet")
            npc(ChatAnim.ANNOYED, BADDEN, "What do you want? This is no place for sightseers.")
            options(
                DialogueOption("sent", "Reen sent me."),
                DialogueOption("nothing", "Nothing.")
            )
        label("nothing")
            npc(ChatAnim.ANNOYED, BADDEN, "Then leave me to my watch.")
        label("sent")
            npc(BADDEN, "So he found a demon slayer after all. Good. Below us a man called Denath and his followers are preparing to summon the demon Agrith-Naar.")
            npc(ChatAnim.ANGRY, BADDEN, "Reen would have us stop them. He is wrong.")
            options(
                DialogueOption("what", "So what do you want me to do?"),
                DialogueOption("leave", "I'll leave you two to argue about it.")
            )
        label("leave")
            npc(ChatAnim.ANNOYED, BADDEN, "Come back when you are ready to do something useful.")
        label("what")
            npc(BADDEN, "Help them. A demon that is never summoned can never be killed. Let them bring Agrith-Naar into this world, and then put Silverlight through him.")
            npc(BADDEN, "To be in the room when it happens you will have to join them.")
            options(
                DialogueOption("how", "How can I do that?"),
                DialogueOption("mad", "That sounds like madness.")
            )
        label("mad")
            npc(ChatAnim.ANGRY, BADDEN, "It is the only plan that ends with the demon dead.")
        label("how")
            npc(BADDEN, "They only take people who look evil. Wear black: at least three pieces of it, and nothing else that shows.")
            npc(BADDEN, "And they will know Silverlight on sight. The black mushrooms that grow here make a strong ink: grind one into a vial and use it on the sword. Desert robes take the dye as well.")
            npc(ChatAnim.FRIENDLY, BADDEN, "The cult's doorkeeper stands by the portal at the far end of the ruin. Good luck.")
            exec { player, _ -> ShadowOfTheStorm.setStage(player, SPOKEN_BADDEN) }

        label("reminder")
            npc(BADDEN, "Three pieces of black clothing and Silverlight dyed black with mushroom ink, and they will take you for one of their own. Summon the demon, then kill it.")

        label("recruit")
            player(ChatAnim.WORRIED, "Denath was Agrith-Naar. The ritual sent him home, and I need eight people in the circle to summon him back.")
            npc(ChatAnim.WORRIED, BADDEN, "Then the storm is his doing. I feared it might come to this. Give me a sigil and I shall stand in the circle myself.")
            exec { player, _ -> loadLabel(player, if (handOverSigil(player)) "badden_joins" else "need_sigil") }
        label("need_sigil")
            line("You need a demonic sigil to give away as well as one to keep.", "The dead cultists dropped theirs, and Jennifer's mould casts more.")
        label("badden_joins")
            item(Item(SIGIL), "You give Father Badden a demonic sigil.")
            npc(BADDEN, "I shall see you in the throne room. Talk Reen round: he will be difficult about it.")
            exec { player, _ -> setVarbit(player, VB_BADDEN, 2, true) }

        label("coming")
            npc(BADDEN, "I shall be in the circle when you need me.")

        label("done")
            npc(ChatAnim.HAPPY, BADDEN, "Summoned and slain, as I said it should be. Well done.")
    }
}

/** Evil Dave in the ruin: at the portal while the cult stands, hiding in the passage after the first ritual. */
class EvilDaveCultDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = ShadowOfTheStorm.stage(player)
            loadLabel(player, when {
                stage < SPOKEN_BADDEN -> "go_away"
                stage == SPOKEN_BADDEN -> "doorkeeper"
                stage < BANISHED -> "member"
                stage == BANISHED && getVarbit(player, VB_DAVE) < 2 -> "hiding"
                else -> "member"
            })
        }

        label("go_away")
            npc(ChatAnim.ANGRY, EVIL_DAVE, "Go away! There's secret evil stuff going on in here and you're not allowed to see it.")

        label("doorkeeper")
            npc(ChatAnim.ANGRY, EVIL_DAVE, "Halt! None may pass, by order of the dread lord Denath! This is a place of unspeakable EVIL!")
            options(
                DialogueOption("join", "I want to join your group."),
                DialogueOption("bye", "I'll be going, then.")
            )
        label("bye")
            npc(ChatAnim.ANGRY, EVIL_DAVE, "Yeah, you'd better run! From the EVIL!")
        label("join")
            npc(ChatAnim.SUSPICIOUS, EVIL_DAVE, "We are one short since Josef went off... but we only take people who are properly EVIL. Are you evil?")
            options(
                DialogueOption("evil", "I'm evil!"),
                DialogueOption("not_evil", "Not especially.")
            )
        label("not_evil")
            npc(ChatAnim.ANGRY, EVIL_DAVE, "Then begone, do-gooder!")
        label("evil")
            exec { player, _ ->
                loadLabel(player, when {
                    ShadowOfTheStorm.carries(player, ShadowOfTheStorm.SILVERLIGHT) -> "shiny_sword"
                    ShadowOfTheStorm.blackWorn(player) < 3 -> "not_black"
                    else -> "accepted"
                })
            }
        label("shiny_sword")
            npc(ChatAnim.ANGRY, EVIL_DAVE, "Oh yeah? Then what's that shiny silver demon-slaying sword for? Evil people have BLACK swords. Go away!")
        label("not_black")
            npc(ChatAnim.ANGRY, EVIL_DAVE, "You don't LOOK evil. Evil people wear black. Loads of black. Come back when you're wearing at least three black things.")
        label("accepted")
            npc(ChatAnim.HAPPY, EVIL_DAVE, "Whoa. That is a seriously evil outfit. All right, you're in! Go through the portal and talk to Denath, he's the boss. He's the most evil of all of us. After me.")
            exec { player, _ ->
                ShadowOfTheStorm.setStage(player, JOINED)
                if (getAttribute(player, "the-golem:gems-taken", false)) loadLabel(player, "gems")
            }
        label("gems")
            npc(ChatAnim.ANNOYED, EVIL_DAVE, "Mind you, some do-gooder has prised all the gems out of the demon's throne. It really takes the edge off the evil ambience in there.")

        label("member")
            npc(ChatAnim.HAPPY, EVIL_DAVE, "Greetings, fellow servant of EVIL! Denath is through the portal.")

        label("hiding")
            npc(ChatAnim.SCARED, EVIL_DAVE, "Did you SEE that? Denath was the demon! And then the roof fell on Eric! I'm not going back in there. I'm going home to my mum's.")
            options(
                DialogueOption("back", "You've got to get back to the throne room!"),
                DialogueOption("stay", "Stay here, then.")
            )
        label("stay")
            npc(ChatAnim.ANNOYED, EVIL_DAVE, "I will!")
        label("back")
            npc(ChatAnim.AFRAID, EVIL_DAVE, "No way! It's dangerous in there!")
            player(ChatAnim.WORRIED, "If we don't summon Agrith-Naar back and kill him, he'll destroy the whole world. There will be nothing left to be evil in.")
            npc(ChatAnim.THINKING, EVIL_DAVE, "...Killing a demon lord WOULD be pretty evil. All right. I've still got my sigil. I'll see you in the throne room!")
            exec { player, _ -> setVarbit(player, VB_DAVE, 2, true) }
    }
}

/** Denath, the cult's leader, by the throne. */
class DenathDialogue : DialogueLabeller() {
    /** The player's own word order, as Denath teaches it (the conversation is rebuilt on every click, player in hand). */
    private fun words(): String = player?.let { ShadowOfTheStorm.spoken(ShadowOfTheStorm.denathOrder(it)) } ?: ""

    override fun addConversation() {
        exec { player, _ ->
            val stage = ShadowOfTheStorm.stage(player)
            loadLabel(player, when {
                stage < JOINED -> "outsider"
                stage == JOINED -> "welcome"
                stage < SHOWN_BOOK -> "again"
                else -> "circle"
            })
        }

        label("outsider")
            npc(ChatAnim.ANGRY, DENATH, "Who let you in here? Leave.")

        label("welcome")
            npc(DENATH, "So you are the one Dave found to replace Josef. You will do. Tonight we summon the demon Agrith-Naar, and his power will be ours to command.")
            options(
                DialogueOption("do", "What do I have to do?"),
                DialogueOption("josef", "What happened to Josef?")
            )
        label("josef")
            npc(ChatAnim.ANNOYED, DENATH, "Josef lost his nerve and left us. He is of no importance.")
            goto("do")
        label("do")
            npc(DENATH, "The ritual needs eight in the circle, each holding a demonic sigil, and one voice to lead the incantation. Yours.")
            exec { player, _ -> ShadowOfTheStorm.rollWords(player) }
            npc(ChatAnim.NEUTRAL, DENATH, "The words are these. Remember them exactly: ${words()}.")
            npc(DENATH, "You will need a sigil of your own: Jennifer keeps the mould, and it must be cast in silver. Come back when you have one and we shall begin.")
            exec { player, _ -> ShadowOfTheStorm.setStage(player, BRIEFED) }

        label("again")
            npc(ChatAnim.ANNOYED, DENATH, "The incantation is: ${words()}. Get a sigil from Jennifer's mould, and do not keep me waiting.")

        label("circle")
            npc(ChatAnim.ANNOYED, DENATH, "Enough talk. Take your place in the gap in the circle and lead the incantation with your sigil, exactly as I taught you.")
            exec { player, _ -> if (ShadowOfTheStorm.stage(player) == SHOWN_BOOK) ShadowListeners.callCircle(player) }
    }
}

/** Jennifer keeps the sigil mould and hands it out as often as it is lost. */
class JenniferDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, JENNIFER, "When Agrith-Naar is ours I shall have every book ever written, and all the time in the world to read them.")
        options(
            DialogueOption("mould", "Do you have the demonic sigil mould?"),
            DialogueOption("bye", "Good for you.")
        )
        label("bye")
            npc(JENNIFER, "It will be.")
        label("mould")
            exec { player, _ ->
                loadLabel(player, when {
                    ShadowOfTheStorm.stage(player) < BRIEFED -> "not_yet"
                    ShadowOfTheStorm.owns(player, ShadowOfTheStorm.MOULD) -> "have_it"
                    freeSlots(player) < 1 -> "no_room"
                    else -> "give"
                })
            }
        label("not_yet")
            npc(ChatAnim.ANNOYED, JENNIFER, "Speak to Denath first. He decides who holds a sigil.")
        label("have_it")
            npc(JENNIFER, "I gave it to you. Cast a silver bar in it at any furnace.")
        label("no_room")
            npc(JENNIFER, "You have no room to carry it.")
        label("give")
            npc(ChatAnim.NEUTRAL, JENNIFER, "Here. Cast a silver bar in it at a furnace, as you would any silver. Do not lose it.")
            exec { player, _ -> addItem(player, ShadowOfTheStorm.MOULD) }
            item(Item(ShadowOfTheStorm.MOULD), "Jennifer gives you the demonic sigil mould.")
    }
}

/** Matthew, who doubts Denath: Josef's story, the tome, and the second ritual. */
class MatthewDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = ShadowOfTheStorm.stage(player)
            loadLabel(player, when {
                stage < BRIEFED -> "early"
                stage == BRIEFED -> "josef"
                stage == SPOKEN_MATTHEW -> "ask_golem"
                stage == SPOKEN_GOLEM -> when {
                    !inInventory(player, ShadowOfTheStorm.TOME) -> "find_book"
                    !getAttribute(player, ShadowOfTheStorm.ATTR_READ_TOME, false) -> "read_it"
                    !ShadowOfTheStorm.carries(player, SIGIL) -> "no_sigil"
                    else -> "book"
                }
                stage == SHOWN_BOOK || stage == RITUAL -> "too_late"
                stage == BANISHED -> if (ShadowListeners.circleFull(player)) "ready" else "need_eight"
                stage == SECOND_RITUAL -> "chant"
                else -> "early"
            })
        }

        label("early")
            npc(ChatAnim.ANNOYED, MATTHEW, "I have nothing to say to you.")

        label("josef")
            npc(ChatAnim.WORRIED, MATTHEW, "You're the new one. I hope you know what you are getting into.")
            options(
                DialogueOption("happened", "Do you know what happened to Josef?"),
                DialogueOption("fine", "I'll be fine.")
            )
        label("fine")
            npc(ChatAnim.WORRIED, MATTHEW, "That is what Josef said.")
        label("happened")
            npc(ChatAnim.WORRIED, MATTHEW, "Keep your voice down. Denath says he lost his nerve, but Josef was the keenest of us. He had found an old book about Agrith-Naar and said something in it was wrong with our ritual.")
            npc(ChatAnim.WORRIED, MATTHEW, "Last night he went up to the surface with the book. He never came back, and Denath went out after him.")
            npc(ChatAnim.WORRIED, MATTHEW, "There is nobody up there but that clay golem. If anything saw what happened, it did. Find the book, and bring it to me before the ritual.")
            exec { player, _ -> ShadowOfTheStorm.setStage(player, SPOKEN_MATTHEW) }

        label("ask_golem")
            npc(ChatAnim.WORRIED, MATTHEW, "Ask the golem on the surface what it saw last night, and find Josef's book.")

        label("find_book")
            npc(ChatAnim.WORRIED, MATTHEW, "Josef hid it in a kiln? Then search the kilns of Uzer and bring it here.")

        label("read_it")
            npc(ChatAnim.WORRIED, MATTHEW, "You have it! Read it first and tell me what it says.")

        label("no_sigil")
            npc(ChatAnim.WORRIED, MATTHEW, "You have no sigil. Cast one before you show me that book: once Denath sees it there will be no time.")

        label("book")
            player(ChatAnim.WORRIED, "I found Josef's book. It gives the incantation to summon Agrith-Naar, but the words are in the opposite order to the one Denath taught me.")
            npc(ChatAnim.AMAZED, MATTHEW, "Backwards? Then what we are about to chant is not a summoning at all. Josef knew. We have to tell the others before...")
            npc(ChatAnim.EVIL_LAUGH, DENATH, "The hour has come! Everyone to the circle. You, newcomer: take your place and lead the incantation as I taught you.")
            exec { player, _ -> ShadowOfTheStorm.setStage(player, SHOWN_BOOK); ShadowListeners.callCircle(player) }

        label("too_late")
            npc(ChatAnim.WORRIED, MATTHEW, "It's too late to argue with him now. Take your place and chant.")

        label("need_eight")
            npc(ChatAnim.WORRIED, MATTHEW, "He was the demon all along, and we sent him home. The book's order will bring him back, but the circle needs eight: bring whoever you can find, with a sigil each.")

        label("ready")
            npc(ChatAnim.THINKING, MATTHEW, "Eight. Then it can be done. Are you ready to begin the ritual? He will not be pleased to see us.")
            options(
                DialogueOption("begin", "Yes.", skipPlayer = true),
                DialogueOption("wait", "No.", skipPlayer = true)
            )
        label("wait")
            player("Not yet.")
        label("begin")
            player("Yes. Everyone into the circle.")
            exec { player, _ -> ShadowOfTheStorm.setStage(player, SECOND_RITUAL); ShadowListeners.refreshCast(player) }
            npc(ChatAnim.WORRIED, MATTHEW, "Stand in the gap and chant it as the book has it this time.")

        label("chant")
            npc(ChatAnim.WORRIED, MATTHEW, "Stand in the gap and chant it as the book has it.")
    }
}

/** The clay golem at Uzer: what it saw, and its place in the second circle. */
class GolemWitnessDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = ShadowOfTheStorm.stage(player)
            loadLabel(player, when {
                stage == SPOKEN_MATTHEW -> "witness"
                stage == SPOKEN_GOLEM -> "kilns"
                stage == BANISHED -> when (getVarbit(player, VB_GOLEM)) {
                    0 -> "ask"
                    1 -> "refuses"
                    2 -> "reprogrammed"
                    else -> "coming"
                }
                stage == SECOND_RITUAL || stage == FIGHT -> "coming"
                else -> "idle"
            })
        }

        label("idle")
            npc(CLAY_GOLEM, "My task is done. Thank you.")

        label("witness")
            npc(CLAY_GOLEM, "My task is done. Thank you.")
            options(
                DialogueOption("saw", "Did you see anything happen last night?"),
                DialogueOption("bye", "You're welcome.")
            )
        label("bye")
            npc(CLAY_GOLEM, "Thank you.")
        label("saw")
            npc(CLAY_GOLEM, "Last night a man came up the stairs carrying a book. He put the book inside a kiln. A second man came up the stairs.")
            npc(CLAY_GOLEM, "The second man killed the first man and carried him away. The second man did not look inside the kiln.")
            player(ChatAnim.HALF_ASKING, "Which kiln?")
            npc(CLAY_GOLEM, "This golem was not instructed to remember kilns.")
            exec { player, _ -> ShadowOfTheStorm.setStage(player, SPOKEN_GOLEM) }

        label("kilns")
            npc(CLAY_GOLEM, "The first man put the book inside a kiln. This golem was not instructed to remember which.")

        label("ask")
            player(ChatAnim.HALF_ASKING, "The demon Agrith-Naar is loose, and I need eight in a circle to summon him so that he can be killed. Will you help?")
            npc(CLAY_GOLEM, "This golem was made to destroy demons. This golem's instructions forbid it to summon demons. This golem cannot help.")
            exec { player, _ -> setVarbit(player, VB_GOLEM, 1, true) }

        label("refuses")
            npc(CLAY_GOLEM, "This golem's instructions forbid it to summon demons.")
            line("The strange implement from the ruin opened the golem's head once before.")

        label("reprogrammed")
            player(ChatAnim.HALF_ASKING, "Will you help me summon Agrith-Naar now?")
            npc(CLAY_GOLEM, "This golem has no instructions about demons. This golem will help.")
            exec { player, _ -> loadLabel(player, if (handOverSigil(player)) "golem_joins" else "need_sigil") }
        label("need_sigil")
            line("You need a demonic sigil to give away as well as one to keep.", "The dead cultists dropped theirs, and Jennifer's mould casts more.")
        label("golem_joins")
            item(Item(SIGIL), "You give the golem a demonic sigil.")
            npc(CLAY_GOLEM, "This golem will go to the throne room.")
            exec { player, _ ->
                setVarbit(player, VB_GOLEM, 3, true)
                content.quest.thegolem.TheGolemListeners.updateVarps(player)
            }

        label("coming")
            npc(CLAY_GOLEM, "This golem will be in the circle.")
    }
}

/** Chanting with the sigil: five words, one at a time, always offered in the same order. */
class ChantDialogue : DialogueFile() {
    private val said = ArrayList<Int>()

    override fun handle(componentID: Int, buttonID: Int) {
        val player = player ?: return
        if (stage == 0) {
            options(*ShadowOfTheStorm.WORDS)
            stage = 1
            return
        }
        val word = (buttonID - 1).coerceIn(0, 4)
        said.add(word)
        player.sendChat(ShadowOfTheStorm.WORDS[word] + "!")
        animate(player, ShadowListeners.ANIM_CHANT)
        player.graphics(core.game.world.update.flag.context.Graphics(ShadowListeners.GFX_CHANT))
        if (said.size < 5) {
            options(*ShadowOfTheStorm.WORDS)
            return
        }
        end()
        ShadowListeners.chanted(player, said)
    }
}
