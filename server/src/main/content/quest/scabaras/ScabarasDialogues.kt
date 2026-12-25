package content.quest.scabaras

import content.data.Quests
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_BOOK_PAID
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_DISTRESS_AT
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_FIGHTS
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_LECTURE
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_MATH
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_PRIEST_NOTES
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_SIMON_JOB
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_SUPPLIED
import content.quest.scabaras.DealingWithScabaras.Companion.BUCKET
import content.quest.scabaras.DealingWithScabaras.Companion.COMPLETE
import content.quest.scabaras.DealingWithScabaras.Companion.CORPSE_SEEN
import content.quest.scabaras.DealingWithScabaras.Companion.DUNGEON
import content.quest.scabaras.DealingWithScabaras.Companion.EMPTY_CRATE
import content.quest.scabaras.DealingWithScabaras.Companion.FULL_CRATE
import content.quest.scabaras.DealingWithScabaras.Companion.GOLD_ARTEFACTS
import content.quest.scabaras.DealingWithScabaras.Companion.KEY
import content.quest.scabaras.DealingWithScabaras.Companion.MAISA_TALKED
import content.quest.scabaras.DealingWithScabaras.Companion.PEACE
import content.quest.scabaras.DealingWithScabaras.Companion.PRIEST
import content.quest.scabaras.DealingWithScabaras.Companion.PYRAMID_TOP
import content.quest.scabaras.DealingWithScabaras.Companion.RECEIPT
import content.quest.scabaras.DealingWithScabaras.Companion.RECEIPT_ITEM
import content.quest.scabaras.DealingWithScabaras.Companion.RESEARCH
import content.quest.scabaras.DealingWithScabaras.Companion.RESEARCH_BOOK
import content.quest.scabaras.DealingWithScabaras.Companion.SCAB_KEY
import content.quest.scabaras.DealingWithScabaras.Companion.SENT_EAST
import content.quest.scabaras.DealingWithScabaras.Companion.SMELLY_CRATE
import content.quest.scabaras.DealingWithScabaras.Companion.STARTED
import content.quest.scabaras.DealingWithScabaras.Companion.TESTED
import content.quest.scabaras.DealingWithScabaras.Companion.UGTHANKI_DUNG
import content.quest.scabaras.DealingWithScabaras.Companion.VAULT
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction

/*
 * Talk-to dialogues of Dealing with Scabaras. Lines and option labels are the RuneScape wiki transcript's
 * (archive/online/rs/transcripts-quests/Transcript_Dealing with Scabaras.wikitext), word for word. Where the
 * transcript has no line ("tmissing", the archaeologists distressing a crate, the golem's other power orders and
 * its reset, the book's reward) the line is marked "not in the transcript" where it stands.
 */

const val HIGH_PRIEST = 1986
const val MAISA = 6782
const val ABIGAIL = 6786
const val KERNER = 6787
const val SIMON = 3123
const val GOLEM = 6785
const val SCAB_PRIEST = 6788

private fun stage(player: Player) = DealingWithScabaras.stage(player)
private fun setStage(player: Player, s: Int) = DealingWithScabaras.setStage(player, s)
private fun owns(player: Player, id: Int) = inInventory(player, id) || inBank(player, id)

object ScabarasDialogues {
    const val ATTR_SIMON_PASS = "scab:simon-pass"
    const val ATTR_MET_CAMP = "/save:scab:met-camp"

    /** Contact!'s High Priest handler asks this first: true when this quest has something for him to say. */
    @JvmStatic
    fun highPriest(player: Player, npc: NPC): Boolean {
        if (!isQuestComplete(player, Quests.CONTACT)) return false
        val quest = player.questRepository.getQuest(Quests.DEALING_WITH_SCABARAS)
        if (stage(player) == 0 && !quest.hasRequirements(player)) return false
        DialogueLabeller.open(player, SophanemPriestDialogue(), npc)
        return true
    }

    /** Simon Templeton's own dialogue asks this first. */
    @JvmStatic
    fun simon(player: Player, npc: NPC): Boolean {
        if (getAttribute(player, ATTR_SIMON_PASS, false)) { removeAttribute(player, ATTR_SIMON_PASS); return false }
        if (stage(player) < TESTED) return false
        DialogueLabeller.open(player, SimonDialogue(), npc)
        return true
    }

    /** The Pyramid Plunder mummy's own dialogue asks this first: Simon's errand. */
    @JvmStatic
    fun mummy(player: Player, npc: NPC): Boolean {
        if (getAttribute(player, ATTR_SIMON_JOB, 0) != 1) return false
        DialogueLabeller.open(player, RebukedDialogue(), npc)
        return true
    }

    /** Back to Simon's own business talk (the transcript's "see Simon Templeton"). */
    fun business(player: Player, npc: NPC) {
        if (getAttribute(player, ATTR_SIMON_JOB, 0) >= 3) ScabarasListeners.sellNotedArtefacts(player)
        setAttribute(player, ATTR_SIMON_PASS, true)
        runTask(player, 1) { player.dialogueInterpreter.open(SIMON, npc) }
    }
}

class SophanemPriestDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Good day, ${player?.username?.replaceFirstChar { it.uppercase() } ?: ""}.")
        player("Greetings, cleric.")
        exec { player, _ ->
            loadLabel(player, when (stage(player)) {
                0 -> "news"
                STARTED -> "before_ladder"
                CORPSE_SEEN -> "before_maisa"
                MAISA_TALKED -> "after_maisa"
                in SENT_EAST until PEACE -> "east"
                PEACE -> "reward"
                else -> "after"
            })
        }

        label("news")
            npc("I have grave news for you.")
            options(
                DialogueOption("overview", "What news?", skipPlayer = true),
                DialogueOption("happier", "Can't we talk about happier things?"),
            )
        label("overview")
            options(
                DialogueOption("end", "Not Right Now", skipPlayer = true),
                DialogueOption("accept", "Accept Quest", skipPlayer = true),
                title = "Start Dealing with Scabaras?"
            )
        label("accept")
            exec { player, _ -> startQuest(player, Quests.DEALING_WITH_SCABARAS) }
            player("What news? Sophanem and Menaphos are to be reunited at last?")
            npc("Oh no, nothing like that. I have a corpse for you to identify. It came over from Menaphos for funeral preparation in the traditional fashion.")
            player(ChatAnim.SCARED, "What? I haven't killed anyone!", "Well, no one important...", "...not recently, anyway...")
            player("...at least, I think...")
            player("Err...")
            npc("No, no, it's not like that! In this case it's someone I think you might know. A strange-looking woman.")
            player(ChatAnim.HALF_ASKING, "With red hair?")
            npc("It looks like it was once blonde rather than red, but has recently been dyed black. So, not a local, but someone who wanted to look like a local. More to the point, we found a note on the body saying...")
            player(ChatAnim.HALF_ASKING, "Saying?")
            npc("...saying to talk to you before embalming. In this heat, you're lucky we didn't just start without you. You should go up the ladder directly east of my altar and see if you recognise the corpse.")
            goto("end")
        label("happier")
            npc("Well, I'm shocked at your Scabarite-like habit of denying the existence of problems, but how can I help you otherwise?")
            goto("end")

        label("before_ladder")
            npc("I'll meet you up the ladder directly east of my altar. I'd prefer not to keep this corpse waiting any longer.")
            goto("end")
        label("before_maisa")
            npc(ChatAnim.HALF_ASKING, "Did you talk with that odd woman?")
            player("Not at great length, why?")
            npc("Well, I'd try again then if I were you. Mysteries are an affront to my studious nature.")
            player("I'll go and be nosy for you, then.")
            goto("end")
        label("after_maisa")
            npc(ChatAnim.HALF_ASKING, "Did you talk with that odd woman?")
            player("I did, and she suggested I talk to you about the mission she gave me.")
            npc("I'm pleased that she realises my importance.")
            player("Well, it's certainly the case she didn't want to upset you...")
            npc("Good, good. But why would I be upset? I pride myself on my humility and pleasant nature.")
            player(ChatAnim.HALF_ASKING, "Well, would you object if I were to slay a bunch of Scabarites to the east?")
            npc("I heard from some so-called archaeologists who were investigating to the east that there might be Scabarites. I have no qualms about you sending them to Icthlarin's deathly care. However...")
            player(ChatAnim.HALF_ASKING, "What's the catch?")
            npc("I must remind you, before you do so, that the Scabaras religion has a very useful, specific reason for existence. Should you run into the High Priest of Scabaras, try to pacify him rather than just brutally slaying him.")
            npc("I'm sure that this is all just some sort of misunderstanding and that we can eventually have peace.")
            exec { player, _ -> setStage(player, SENT_EAST) }
            player("I'll be sure to take into account your naively optimistic reading of the situation.")
            npc("Well, anyway, those archaeologists headed east. I'd leave in that direction if I were you.")
            goto("end")
        label("east")
            npc("Well, anyway, those archaeologists headed east. I'd leave in that direction if I were you.")
            goto("end")

        label("reward")
            npc("How can I help you?")
            player("I met with the High Priest of Scabaras, fought him, talked with him and made him see sense. He has vowed that the followers of Scabaras will no longer be a cause for alarm in Sophanem.")
            npc(ChatAnim.FRIENDLY, "Excellent! This is good news, indeed.")
            player("Since Maisa isn't here, might you be able to give me some sort of reward instead?")
            exec { player, _ -> if (stage(player) == PEACE) finishQuest(player, Quests.DEALING_WITH_SCABARAS) }
            npc("Hmm, I will teach you how to make an enchanted water tiara, by using water runes with a water tiara. It will protect you from the fierce desert heat, as you have protected the desert from the fierce Scabarites.")
            goto("end")

        label("after")
            npc("How can I help you?")
            options(
                DialogueOption("altar", "Is it okay if I pray at your altar?"),
                DialogueOption("things", "How are things?"),
                DialogueOption("tiara", "Can you tell me again about this enchanted water tiara?"),
                DialogueOption("menaphos", "Any word from Menaphos and the slaves?"),
                DialogueOption("lamp", "Could I have another lamp?"),
            )
        label("altar")
            npc("Of course. We Menaphites are believers in many gods. I, in my position as head priest of Icthlarin, still give praise to Tumeken and Elidinis each day at this very altar.")
            player("Thanks, you've a very enlightened approach to this.")
            npc("No need for thanks. Sadly, this view isn't taken by all Menaphite sects.")
            goto("end")
        label("things")
            npc("It seems that your foray into the depths has stabilised the situation below. In my prayers, Icthlarin has expressed his pleasure.")
            player(ChatAnim.HALF_ASKING, "You can talk with Icthlarin? Can you ask him anything you want?")
            npc("You misunderstand the way in which the desert deities interact with us mortals. Icthlarin has blessed us with a peaceful afterlife, thus we serve him loyally. It is not our place to pester him with outside influences.")
            player("He won't help you directly, then? That makes him just the same as the deities bound by Guthix's laws.")
            npc("Have you not learned anything from the trouble with Scabaras. He was influenced to act in this world and disaster befell him and his followers, and all those who came into contact with them.")
            player(ChatAnim.HALF_ASKING, "Point taken, I suppose, but what about the Devourer?")
            npc("The Devourer is different. Her place is to interact with us poor mortals, or at least it is now. She has changed, and for the worse. We here are grateful that Scabaras did not fall so far and so permanently as the Devourer.")
            goto("end")
        label("tiara")
            npc("I have taught you how to make an enchanted water tiara, by using water runes with a water tiara. This will protect you from the fierce desert heat, as you have protected the desert from the fierce Scabarites.")
            player(ChatAnim.HALF_ASKING, "So, I just use some water runes on a water tiara?")
            npc("It is, indeed, that simple. Though, you will use up any and all water runes you try to combine the tiara with. You should also note that you can only have one such enchanted water tiara at a time and that you require at least level 50 in both Magic and Runecrafting to create such a tiara.")
            player(ChatAnim.HALF_ASKING, "And if I want the water runes back?")
            npc("You will discover that by destroying your enchanted tiara, the enchantment will fade. This will free your water runes for whatever other purposes you might have.")
            goto("end")
        label("menaphos")
            npc("I haven't heard anything more since my people returned. Ask them, if you're curious about Menaphos.")
            goto("end")
        label("lamp")
            exec { player, _ ->
                val lamp = content.quest.contact.Contact.COMBAT_LAMP
                loadLabel(player, when {
                    owns(player, lamp) -> "lamp_have"
                    getAttribute(player, content.quest.contact.Contact.ATTR_WISHES, 0) <= 0 -> "lamp_used"
                    else -> "lamp_give"
                })
            }
        label("lamp_have")
            npc("You already have a lantern; greed isn't good, you know.")
            goto("end")
        label("lamp_used")
            npc("I'm afraid you have benefitted all you can from these lamps.")
            goto("end")
        label("lamp_give")
            exec { player, _ -> addItemOrDrop(player, content.quest.contact.Contact.COMBAT_LAMP) }
            npc("Certainly, though try to be more careful with this one.")
        label("end")
    }
}

class MaisaDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HALF_ASKING, "I know it's an obvious question, Maisa, but what is going on here? Why were you dead? And...did you have to be so rude to the priest?")
        npc(MAISA, "Excuse my vagueness, but I have just awoken from a drug-induced stupor. Could you limit yourself to one question at a time?")
        goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
        options(
            DialogueOption("why", "Why are you here?", expression = ChatAnim.HALF_ASKING),
            DialogueOption("dead", "Why did you pretend to be dead?", expression = ChatAnim.HALF_ASKING),
            DialogueOption("how", "How did you get here?", expression = ChatAnim.HALF_ASKING),
            DialogueOption("news", "What has been going on since we last met?", expression = ChatAnim.HALF_ASKING),
            DialogueOption("bye", "Actually, I don't have any more questions."),
        )
        label("why")
            npc(MAISA, "Well, you know that my partner, Kaleef, was slain below the city by those foul Scabaras creatures.")
            player(ChatAnim.HALF_ASKING, "Yes?")
            npc(MAISA, "Since then, I have been researching how to take my revenge upon them. I think I may have a lead or two, now. Unfortunately, I have other jobs to do, so I have to ask you a favour.")
            player("Ask away.")
            npc(MAISA, "I have learned that there is a quite extensive tunnel system above the area we investigated, though quite why this is, I am not sure. What I do know is that the entrances near here have been sealed up for ages, probably because of the Scabarites.")
            player(ChatAnim.HALF_ASKING, "How does that help us to gain revenge?")
            npc(MAISA, "Not in the slightest. What may be useful is that I have also discovered there are tunnels leading from the east coast of the desert into those below Sophanem.")
            player(ChatAnim.HALF_ASKING, "I see. So, you want me to look into these tunnels?")
            npc(MAISA, "Oh, yes! Then kill anything that looks even a tiny bit like a beetle!")
            player(ChatAnim.FRIENDLY, "Now, that's the sort of task I can relate to.")
            exec { player, _ -> setStage(player, MAISA_TALKED) }
            npc(MAISA, "I suppose you should talk to the High Priest of Icthlarin first, though. I wouldn't want to cause too much of a diplomatic incident. I don't want my job to be harder than it is already.")
            goto("menu")
        label("dead")
            npc(MAISA, "Well, as you know, passage between the cities is still rather restricted and I'm not exactly keen to be searched, prodded or investigated too closely. Our mutual friend's agents aren't exactly popular here.")
            player("I suppose his job makes him plenty of enemies.")
            npc(MAISA, "More his personality. He sent Kaleef to his doom without a single qualm. He's up to far more bad than good. I sometimes regret having made my vows to the service of Al Kharid.")
            player(ChatAnim.HALF_ASKING, "Up to no good, you say?")
            npc(MAISA, "I'm still loyal to Al Kharid, if not the big 'O', so I'll not speak any more. In fact, it is better you forget even what little I said.")
            goto("menu")
        label("how")
            npc(MAISA, "I pretended to be dead by using a cadavaberry potion.")
            goto("menu")
        label("news")
            npc(MAISA, "Not much that I can tell you, in reality.")
            player(ChatAnim.HALF_ASKING, "No news as to when Menaphos might be opened up?")
            npc(MAISA, "Well, some say that the Pharaoh is intending to make the town more self-sufficient, which might be a sign that he is aiming for more, rather than less isolation in future.")
            player(ChatAnim.HALF_ASKING, "What do you say, though?")
            npc(MAISA, "I say what I'm told to say, which in this case is very little indeed.")
            player("I suppose I won't carry on asking about current affairs, then.")
            goto("menu")
        label("bye")
            exec { player, _ -> ScabarasListeners.leaveEmbalming(player) }
    }
}

/**
 * Lead archaeologist Abigail, and Assistant archaeologist Kerner before the sums are done (he hands over to her). The
 * test's numbers are drawn once per attempt and kept on the player so every pass of the labeller reads the same ones.
 */
class AbigailDialogue(private val viaKerner: Boolean = false) : DialogueLabeller() {
    companion object {
        fun openViaKerner(player: Player, npc: NPC) = DialogueLabeller.open(player, AbigailDialogue(true), npc)
    }

    private fun n(player: Player?, key: String): Int {
        if (player == null) return 0
        return getAttribute(player, "scab:sum-$key", 0)
    }

    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val label = when {
                s < SENT_EAST -> "stranger"
                s == SENT_EAST && !getAttribute(player, ScabarasDialogues.ATTR_MET_CAMP, false) -> "first"
                s == SENT_EAST -> "again"
                s == TESTED -> "tested"
                s == RECEIPT -> "receipt"
                s == RESEARCH -> if (DealingWithScabaras.notes(player) >= 4) "camp" else "nonotes"
                s == KEY -> "key"
                s in DUNGEON..VAULT -> "golem"
                else -> "priest"
            }
            if (viaKerner && s <= RESEARCH) { setAttribute(player, "scab:after-kerner", label); loadLabel(player, "kerner") } else loadLabel(player, label)
        }
        label("kerner")
            npc(KERNER, "Hello there. It's quite a surprise to see a stranger in our camp. I'm not the practical one, though. You should probably talk to my supervisor.")
            npc(ABIGAIL, "Aha, yes. All communications should go through the correct channels. That is to say, me.")
            exec { player, _ -> loadLabel(player, getAttribute(player, "scab:after-kerner", "stranger")) }

        label("stranger")
            npc(ABIGAIL, "Greetings, wanderer. Is there any particular reason you have come to visit our humble camp?")
            goto("end")

        label("first")
            exec { player, _ -> setAttribute(player, ScabarasDialogues.ATTR_MET_CAMP, true) }
            npc(ABIGAIL, "Greetings, wanderer. Is there any particular reason you have come to visit our humble camp?")
            player("I'm just exploring, really. I've been asked to find a way into the areas beneath this region. Perhaps you could help?")
            npc(ABIGAIL, "Hmm, well, we might be able to help. Even though your appearance isn't quite that of a professional researcher, we have need of someone to perform some business with a wily dealer in artefacts. In return, we'll help you out.")
            player(ChatAnim.HALF_ASKING, "Wily folks cannot outsmart me. What is it you need?")
            npc(ABIGAIL, "We need you to talk to a certain Simon Templeton but, first, we require you to prove your mathematical competence.")
            goto("test_menu")
        label("again")
            npc(ABIGAIL, "We need you to talk to a certain Simon Templeton but, first, we require you to prove your mathematical competence.")
            player("Oh, I've met him before - shiftly bloke who hangs around the Agility Pyramid, just west of here.")
            npc(ChatAnim.HALF_ASKING, ABIGAIL, "So, you think you can deal with him without being swindled?")
            goto("test_menu") // a label is a stage of its own: the line above does not run on into it
        label("test_menu")
            options(
                DialogueOption("test", "I've had dealings with his sort before; feel free to test me.", "I've had dealings with his sort before. Feel free to test me."),
                DialogueOption("end", "I'm not quite ready for this test, whatever it might be."),
            )
        label("test")
            exec { player, _ -> ScabarasMath.draw(player) }
            npc(ABIGAIL, "As a general rule, always round down to the nearest whole number. So, 17 divided by 10 would equal 1 in this trial.")
            npc(ABIGAIL, "Firstly, tell me which is the largest of these three numbers. If there is more than one possible answer, just tell me one of them.")
            options(
                DialogueOption("q1_add", "${n(player, "a")} added to ${n(player, "b")}.", skipPlayer = true),
                DialogueOption("q1_15", "${n(player, "c")} multiplied by 1.5.", skipPlayer = true),
                DialogueOption("q1_25", "${n(player, "d")} multiplied by 2.5", skipPlayer = true),
                title = "Which is the largest number?"
            )
        label("q1_add")
            exec { player, _ -> if (!ScabarasMath.largest(player, 0)) loadLabel(player, "wrong") }
            goto("q2")
        label("q1_15")
            exec { player, _ -> if (!ScabarasMath.largest(player, 1)) loadLabel(player, "wrong") }
            goto("q2")
        label("q1_25")
            exec { player, _ -> if (!ScabarasMath.largest(player, 2)) loadLabel(player, "wrong") }
            goto("q2") // a label does not run on into the next
        label("q2")
            npc(ABIGAIL, "Correct! ${n(player, "max")} was the largest of those. Next, something a bit more routine. What is ${n(player, "e")} plus ${n(player, "f")} plus ${n(player, "g")}?")
            input(true, "Enter amount:")
            exec { player, _ -> if ((optInput as? Int ?: -1) != n(player, "s2")) loadLabel(player, "wrong") }
            npc(ABIGAIL, "Great stuff! The answer was indeed ${n(player, "s2")}. Remembering that you should round down to the nearest whole number, can you now calculate ${n(player, "s2")} plus half of ${n(player, "h")}?")
            input(true, "Enter amount:")
            exec { player, _ -> if ((optInput as? Int ?: -1) != n(player, "s3")) loadLabel(player, "wrong") }
            npc(ABIGAIL, "Awesome! The answer was ${n(player, "s3")}. I nearly trust you. Just one final calculation to go. Remembering that you should round down, what is ${n(player, "s3")} divided by 4?")
            input(true, "Enter amount:")
            exec { player, _ -> if ((optInput as? Int ?: -1) != n(player, "s4")) loadLabel(player, "wrong") }
            exec { player, _ -> setAttribute(player, ATTR_MATH, true); setStage(player, TESTED) }
            npc(ABIGAIL, "Great, great. The final answer was ${n(player, "s4")}. I wonder if it has any significance... I'll give you a few minutes to relax, then we can deal with the matter of Mr. Templeton.")
            goto("end")
        label("wrong")
            npc(ABIGAIL, "Incorrect, incorrect. When you're ready, we'll have to start again.")
            goto("end")

        label("tested")
            npc(ABIGAIL, "Hello there, ${player?.username?.replaceFirstChar { it.uppercase() } ?: ""}. So, you are ready to head off to Templeton for us. Good, good.")
            exec { player, _ -> if (getAttribute(player, "/save:scab:asked-wants", false)) loadLabel(player, "wants_again") }
            exec { player, _ -> setAttribute(player, "/save:scab:asked-wants", true) }
            player(ChatAnim.HALF_ASKING, "What exactly is it he wants?")
            goto("wants")
        label("wants_again")
            player(ChatAnim.HALF_ASKING, "What exactly is it he wants again?")
            goto("wants")
        label("wants")
            npc(ABIGAIL, "He wants ${player?.let { DealingWithScabaras.bronzeCount(it) } ?: 6} ancient bronze ${player?.let { DealingWithScabaras.bronzeName(it) } ?: "items"}.")
            npc(ABIGAIL, "Also, you still need to deliver one golden artefact from the top of the Agility Pyramid and ten gold objects from Pyramid Plunder in Sophanem.")
            player(ChatAnim.HALF_ASKING, "Well, the golden Agility Pyramid artefact and the ten gold objects from Pyramid Plunder are obvious enough, but what about the bronze antiquities?")
            npc(ABIGAIL, "These are more of an issue, but we have a plan. You take modern bronze items, distress them, then pass them on to Simon as antiques.")
            player(ChatAnim.HALF_ASKING, "Distress?")
            npc(ABIGAIL, "It's the technical term for making a new object look older. You can do it with some camel dung. Just rub it into the object while under the hot desert sun and it'll be done in no time.")
            line("To distress objects: you will need a Crafting level of at least 60, be under the hot sun of the desert and have some camel dung.")
            player(ChatAnim.HALF_ASKING, "Is there any other way?")
            npc(ABIGAIL, "We could distress the items for you; however, we are not skilled enough to do it quickly, so this would take some time.")
            player(ChatAnim.HALF_ASKING, "So, I just hand the items to you?")
            exec { player, _ ->
                loadLabel(player, when {
                    owns(player, EMPTY_CRATE) || owns(player, FULL_CRATE) || owns(player, SMELLY_CRATE) -> "has_crate"
                    freeSlots(player) < 1 -> "no_space"
                    else -> "give_crate"
                })
            }
        label("no_space")
            npc(ABIGAIL, "My assistant will supply you with a crate when you have space. Either distress the items and add them to the crate yourself, or fill it with new bronze items and hand it to my assistant, along with a bucket of dung.")
            goto("lose")
        label("give_crate")
            exec { player, _ -> addItemOrDrop(player, EMPTY_CRATE) }
            npc(ABIGAIL, "Here, take this crate. Either distress the items and add them to the crate yourself or, if you can't do it yourself, just add the new items to the crate instead. My assistant can then distress the crate of new items for you, but it will take some time and you will also have to give him a bucket of dung.")
            goto("lose")
        label("has_crate")
            npc(ABIGAIL, "It seems you've obtained a crate. Either distress the items and add them to the crate yourself, or fill it with new bronze items and hand it to my assistant along with a bucket of dung.")
            goto("lose")
        label("lose")
            player(ChatAnim.HALF_ASKING, "So, what should I do if I lose the crate?")
            npc(ABIGAIL, "I'll not think very highly of you, for one, but if you need another crate, just ask my assistant for a replacement.")
            goto("end")

        label("receipt")
            npc(ABIGAIL, "It seems you have found Simon Templeton and dealt with business matters. Or maybe you lost all the trade items, were waylaid by bandits or suffered from some other mishap?")
            exec { player, _ -> if (!removeItem(player, RECEIPT_ITEM) && !removeItem(player, RECEIPT_ITEM, Container.BANK)) loadLabel(player, "no_receipt") }
            player("Indeed. He supplied me with a receipt for the transaction. Here it is.")
            npc(ABIGAIL, "Excellent, excellent. Our finances are at least secure now. I just need a little more information from you.")
            player(ChatAnim.HALF_ASKING, "Okay, what now?")
            npc(ABIGAIL, "We just need some research materials to be going on with, which are almost certainly possessed by the local denizens.")
            player(ChatAnim.HALF_ASKING, "What materials and which denizens?")
            exec { player, _ -> setStage(player, RESEARCH); addItemOrDrop(player, RESEARCH_BOOK) }
            npc(ABIGAIL, "Just gather four bits of information from the local area and copy them into this nice journal. Killing anything other than crocodiles should do it - so, mummies, zombies and skeletons.")
            item(Item(RESEARCH_BOOK), "Abigail hands you a journal.")
            goto("end")
        label("no_receipt")
            // not in the transcript: the receipt has gone missing
            npc(ABIGAIL, "Simon will give you another receipt if you ask him about that little job.")
            goto("end")

        label("nonotes")
            exec { player, _ -> if (!owns(player, RESEARCH_BOOK)) addItemOrDrop(player, RESEARCH_BOOK) }
            npc(ABIGAIL, "Have you gathered that research material we were after?")
            player(ChatAnim.SAD, "No, I don't seem to have it yet.")
            npc(ABIGAIL, "It vexes me to say this, but hard luck. Come back with it and we can deal like businessmen.")
            goto("end")
        label("camp")
            npc(ChatAnim.FRIENDLY, ABIGAIL, "Great! It seems you have gathered some initial research materials.")
            player("Indeed, I have performed an amazing selection of tasks for you. Hint, hint.")
            npc(ABIGAIL, "Excellent, excellent. I can reward you with a summary of our theories on the area and a key.")
            player(ChatAnim.FRIENDLY, "That's great!")
            player(ChatAnim.HALF_ASKING, "But what is the key for?")
            npc(ABIGAIL, "It was manufactured after research upon a locked door in the ruins to the north. Every indication we have is that the door leads down into the tunnels you are seeking. I must warn you that entering these ancient tunnels is likely to expose you to who knows what ancient diseases, hostile creatures and, very likely, death of a most distressing nature.")
            exec { player, _ -> setStage(player, KEY); addItemOrDrop(player, SCAB_KEY); setAttribute(player, ATTR_LECTURE, true) }
            npc(ABIGAIL, "Oh, and valuable loot and information, of course. Yes, heaps of loot. Here's the key.")
            line("Abigail expounds her theories of local history; you add notes on the lecture to your research journal.")
            player(ChatAnim.HALF_ASKING, "Fascinating, professor, but why haven't you used that key?")
            npc(ABIGAIL, "Frankly, I'm a coward. I am after knowledge, not a ghastly death recorded on a makeshift grave. Here is the key. May it bring you fame, glory or whatever.")
            goto("end")

        label("key")
            npc(ChatAnim.HALF_ASKING, ABIGAIL, "Hello again. Have you any news of the underground areas?")
            player("None whatsoever.")
            exec { player, _ -> if (owns(player, SCAB_KEY)) loadLabel(player, "end") }
            player(ChatAnim.SAD, "I have lost the key.")
            exec { player, _ -> addItemOrDrop(player, SCAB_KEY) }
            npc(ABIGAIL, "Here is the key. May it bring you fame, glory or whatever.")
            goto("end")
        label("golem")
            npc(ChatAnim.HALF_ASKING, ABIGAIL, "Hello again. Have you any news of the underground areas?")
            player("I have found the entrance, opened the door and seen a golem.")
            npc(ABIGAIL, "Fascinating. Golems were common in some ancient civilisations of the area, especially Uzer.")
            npc(ABIGAIL, "If you have found such a creature, you may find even more information beyond.")
            player("I will try to penetrate further, though there seems to be quite an obstacle facing me.")
            npc(ChatAnim.FRIENDLY, ABIGAIL, "That's the spirit!")
            goto("end")
        label("priest")
            npc(ChatAnim.HALF_ASKING, ABIGAIL, "Hello again. Have you any news of the underground areas?")
            player("I have penetrated deeply into the cave system and discovered a temple inhabited by the High Priest of Scabaras!")
            npc(ABIGAIL, "You found the High Priest of Scabaras? No doubt, this has significantly increased your knowledge.")
            exec { player, _ ->
                loadLabel(player, when {
                    getAttribute(player, ATTR_BOOK_PAID, false) -> "end"
                    DealingWithScabaras.notes(player) >= 19 && owns(player, RESEARCH_BOOK) -> "book_done"
                    else -> "book_short"
                })
            }
        label("book_short")
            npc(ABIGAIL, "Sadly, you'll need a few more entries in your notebook before I can reward you. Our customer is very specific regarding his needs.")
            goto("end")
        label("book_done")
            // not in the transcript: the full journal's reward (2009 walkthrough: 10,000 coins, the book is kept)
            exec { player, _ -> setAttribute(player, ATTR_BOOK_PAID, true); platform.market.CoinFlow.pay(player, "quests", 10000) }
            item(Item(995, 10000), "Abigail pays you 10,000 coins for a copy of your complete research journal.")
        label("end")
    }
}

/** Kerner once the sums are done: crates, and the slow way to distress them. */
class KernerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                stage(player) != TESTED -> loadLabel(player, "abigail")
                getAttribute(player, ATTR_DISTRESS_AT, 0L) > 0L -> loadLabel(player, "distressing")
                inInventory(player, FULL_CRATE) && inInventory(player, UGTHANKI_DUNG) -> loadLabel(player, "hand_over")
            }
        }
        label("menu")
        npc(ChatAnim.HALF_ASKING, KERNER, "Hello there. Are you here regarding crates for storing antiquities?")
        options(
            DialogueOption("crate", "Indeed, I am."),
            DialogueOption("dung", "Where can I get camel dung?"),
            DialogueOption("end", "Not really. I just wanted to say 'Hello', which I now have."),
        )
        label("crate")
            exec { player, _ ->
                loadLabel(player, when {
                    owns(player, EMPTY_CRATE) || owns(player, FULL_CRATE) || owns(player, SMELLY_CRATE) -> "has_one"
                    freeSlots(player) < 1 -> "no_space"
                    else -> "give"
                })
            }
        label("no_space")
            npc(KERNER, "I'm afraid you have no space.")
            goto("menu")
        label("give")
            exec { player, _ -> addItemOrDrop(player, EMPTY_CRATE) }
            npc(KERNER, "Here you are. My boss will tell you what to do with it. I'm just here for the dull work, it seems.")
            goto("menu")
        label("has_one")
            npc(KERNER, "You already have one. You've no need for another.")
            goto("menu")
        label("dung")
            npc(KERNER, "Sami the Camel Man has camels behind his tent in Pollnivneach, and buckets within. They'll likely need a little digestive encouragement. Isma'il the nearby kebab seller can source that for you.")
            goto("menu")

        // not in the transcript: the slow way (the quick guide's options "Indeed, I am." and "Indeed, I would.")
        label("hand_over")
            npc(ChatAnim.HALF_ASKING, KERNER, "Hello there. Are you here regarding crates for storing antiquities?")
            player("Indeed, I am.")
            npc(ChatAnim.HALF_ASKING, KERNER, "A crate of new bronze and a bucket of dung. Would you like us to distress them for you? It will take us about three hours.")
            options(
                DialogueOption("give_crate", "Indeed, I would."),
                DialogueOption("end", "No, I'll do it myself."),
            )
        label("give_crate")
            exec { player, _ ->
                if (removeItem(player, FULL_CRATE) && removeItem(player, UGTHANKI_DUNG)) {
                    addItemOrDrop(player, BUCKET)
                    setAttribute(player, ATTR_DISTRESS_AT, platform.clock.GameClock.millis() + 3 * 60 * 60 * 1000L) // academy: game clock
                }
            }
            npc(KERNER, "Come back in three hours and it will look a thousand years old.")
            goto("end")
        label("distressing")
            exec { player, _ ->
                if (platform.clock.GameClock.millis() >= getAttribute(player, ATTR_DISTRESS_AT, 0L)) { // academy: game clock
                    setAttribute(player, ATTR_DISTRESS_AT, 0L)
                    addItemOrDrop(player, SMELLY_CRATE)
                    loadLabel(player, "ready")
                }
            }
            npc(KERNER, "Your crate isn't ready yet. Distressing takes time, you know.")
            goto("end")
        label("ready")
            item(Item(SMELLY_CRATE), "Kerner hands you a crate of distressed bronze. It smells odd, but looks old.")
            goto("end")
        label("abigail")
            exec { player, npc -> runTask(player, 1) { AbigailDialogue.openViaKerner(player, npc) } }
        label("end")
    }
}

/** Simon Templeton from the sums onward: the order, then his little job. */
class SimonDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (getAttribute(player, ATTR_SIMON_JOB, 0) == 2) loadLabel(player, "report") }
        player("I'd like to talk a bit about archaeology.")
        npc(SIMON, "Shoot away, sport.")
        goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
        options(
            DialogueOption("order", "Some archaeologists asked me to deliver some artefacts to you.", optionIf = { p, _ -> stage(p) == TESTED }),
            DialogueOption("job", "About that little job you mentioned...", optionIf = { p, _ -> stage(p) > TESTED }),
            DialogueOption("others", "What do you know of other archaeologists in this area?"),
            DialogueOption("selling", "Who are you selling all these items on to?"),
            DialogueOption("east", "What do you know of underground areas to the east?"),
            DialogueOption("business", "Actually, I'd like to discuss business matters.", "Actually, I'd like to change the subject back to business matters."),
        )
        label("order")
            npc(SIMON, "Righto. Thought they'd never be able to fill that order. Not the brightest knives in the old armoury.")
            goto("status")
        label("status")
            exec { player, _ -> if (getAttribute(player, ATTR_SUPPLIED, 0) == 7) loadLabel(player, "all") }
            npc(SIMON, player?.let { ScabarasListeners.simonStatus(it) } ?: "")
            options(
                DialogueOption("gold", "I'd like to supply some gold objects from Pyramid Plunder.", skipPlayer = true, optionIf = { p, _ -> !DealingWithScabaras.supplied(p, 1) }),
                DialogueOption("top", "I'd like to supply a golden Agility Pyramid artefact.", skipPlayer = true, optionIf = { p, _ -> !DealingWithScabaras.supplied(p, 2) }),
                DialogueOption("crate", "I'd like to supply a crate of bronze antiquities.", skipPlayer = true, optionIf = { p, _ -> !DealingWithScabaras.supplied(p, 4) }),
                DialogueOption("questions", "I've nothing to give you right now, but I have some questions.", skipPlayer = true),
                title = "Choose an option:"
            )
        label("gold")
            exec { player, _ ->
                if (GOLD_ARTEFACTS.sumOf { amountInInventory(player, it) } < 10) loadLabel(player, "gold_short")
                else { ScabarasListeners.takeGold(player); supply(player, 1) }
            }
            npc(SIMON, "Thanks, mate!")
            goto("status")
        label("gold_short")
            npc(SIMON, "I'm sorry to say, I need ten items in the batch you deliver. Partial deliveries just cause me headaches with refunds, bad bookkeeping...you know the sort of thing.")
            goto("end")
        label("top")
            exec { player, _ -> if (!removeItem(player, PYRAMID_TOP)) loadLabel(player, "top_short") else supply(player, 2) }
            npc(SIMON, "Thanks, mate!")
            goto("status")
        label("top_short")
            npc(SIMON, "Obviously, I need at least one gold Agility Pyramid artefact, so don't take the mick.")
            goto("end")
        label("crate")
            exec { player, _ -> if (!removeItem(player, SMELLY_CRATE)) loadLabel(player, "crate_short") else supply(player, 4) }
            npc(SIMON, "Thanks, mate!")
            goto("status")
        label("crate_short")
            npc(SIMON, "Obviously, you need the crate of stuff with you, so don't rile me up.")
            goto("end")
        label("all")
            exec { player, _ -> addItemOrDrop(player, RECEIPT_ITEM); setStage(player, RECEIPT) }
            npc(SIMON, "Great! Now, I have everything I need for me latest deal. Here's a receipt so you can tell those ne'erdowells you done the business.")
            player("Glad to be of service.")
            npc(SIMON, "Nice fakes, too. They'll fool the customer...but don't try it again, eh?")
            player("Err, right.")
            npc(SIMON, "I have another little job for you if you're willing. Just come and talk to me about the artefacts when you get the chance.")
            goto("end")
        label("questions")
            player("I have some more questions.")
            npc(SIMON, "Shoot away, sport.")
            goto("menu")

        label("job")
            exec { player, _ ->
                if (getAttribute(player, ATTR_SIMON_JOB, 0) >= 3) loadLabel(player, "job_done")
                else if (stage(player) == RECEIPT && !owns(player, RECEIPT_ITEM)) { addItemOrDrop(player, RECEIPT_ITEM); loadLabel(player, "lost_receipt") }
            }
            goto("job_ask")
        label("lost_receipt")
            npc(SIMON, "Lost your receipt, I suppose? Well, here's another.")
            player("Err, thanks.")
            goto("job_ask")
        label("job_ask")
            exec { player, _ -> if (getAttribute(player, ATTR_SIMON_JOB, 0) < 1) setAttribute(player, ATTR_SIMON_JOB, 1) }
            npc(SIMON, "I can't remember whether I asked you to do this yet - mind like a sieve, I have - but have you ever talked to the Pyramid Plunder mummy in Sophanem about me?")
            player("No, I haven't.")
            npc(SIMON, "Well, that's what you can do for me. Ask him if he'll let me have a quick shufty at some of his relics. I think I may be able to cut him a deal.")
            goto("end")
        label("job_done")
            // not in the transcript: the favour is done and he takes certificates now
            npc(SIMON, "You've been a good sport. Bring me bank certificates of anything but the gold ones and we'll talk business.")
            goto("menu")

        label("report")
            player("About that little job you mentioned...")
            player("I talked to the mummy in Sophanem.")
            npc(SIMON, "I take it she was no use. You look as dismal as a croc with toothache.")
            player(ChatAnim.HALF_ASKING, "No good news, for sure. Wait. What? She? I always assumed it was a man under those bandages.")
            npc(ChatAnim.LAUGH, SIMON, "Was your mummy a man? He, he, he.")
            player("That joke stinks worse than those bronze 'antiques' I delivered to you.")
            exec { player, _ -> setAttribute(player, ATTR_SIMON_JOB, 3) }
            npc(SIMON, "Jokes aside, you've been a good sport. As a favour, from now on, I'm willing to take bank certificates of any objects you get from that miserable mummy's Pyramid Plunder. Well, any but the gold ones, that is – you might be tempted to take stuff if there's a profit involved, as we both know.")
            player("And the mummy has more loot plundered and ends up even more miserable. I see your cunning plan. It also makes me wonder, would your client for those artefacts be anything to do with a bank, by any chance?")
            npc(SIMON, "Curiosity... Cats... Need I say more?")
            player("I have some more questions.")
            npc(SIMON, "Shoot away, sport.")
            goto("menu")

        label("others")
            npc(SIMON, "They're all a bit dodgy, if ya gets me drift.")
            player(ChatAnim.HALF_ASKING, "Dodgy?")
            npc(SIMON, "Them blokes in Varrock just put out the call for researchers, half trained 'em then ran out of cash. Left a load of folks about as angry as a barrel o' crocs. Young, angry and poor makes a fella dodgy.")
            player(ChatAnim.HALF_ASKING, "Why would Varrock stop the money?")
            npc(SIMON, "They made all them fancy doodahs in the museum, for one. Bet they didn't come cheap. Then there's some island expedition they were planning - reckon that sucked up a load of cash, too.")
            npc(SIMON, "Anyways, it does mean more folks willing to sell - so silver linings, eh?")
            player("Quite.")
            goto("questions")
        label("selling")
            npc(SIMON, "Well, it's not that Osman - I can tell ya that much. Don't be having dealings with him; he's a slippery customer.")
            player(ChatAnim.HALF_ASKING, "Slippery?")
            npc(SIMON, "He was always after documents - new, old, fake, authentic. Claimed it didn't matter to him. Was obvious that royal history was what got him all excited, though. Now, what's a man like him wanting with that sort of information? He's not some fancy librarian, just some sort of lackey. He musta guessed I was onto something, so he cut me out cold.")
            player(ChatAnim.HALF_ASKING, "So, who do you sell to now?")
            npc(SIMON, "Are you daft or what? I'm a middleman, a fixer - if I tell you that I'll be cutting me own throat. We'll talk about other stuff.")
            goto("questions")
        label("east")
            npc(SIMON, "A bit of this, a bit of that. Those ruins are older than Sophanem and Menaphos, for sure. Pulled some documents out before them creepy crawlies took over.")
            player(ChatAnim.HALF_ASKING, "So the Scabarites are new arrivals there?")
            npc(SIMON, "Seems so, but don't ask me why. All that research stuff is ancient history to me, now...if ya pardon me pun I'm just gathering cash and that's it.")
            player(ChatAnim.HALF_ASKING, "Cash for what? There's nothing to spend it on out here in the middle of nowhere?")
            npc(SIMON, "C'mon, sport. You know me better than to stick your snout where it might end up sliced off. Ask no questions, hear no lies.")
            goto("questions")
        label("business")
            exec { player, npc -> ScabarasDialogues.business(player, npc) }
        label("end")
    }

    private fun supply(player: Player, bit: Int) = setAttribute(player, ATTR_SUPPLIED, getAttribute(player, ATTR_SUPPLIED, 0) or bit)
}

class RebukedDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("I'd rather talk about your fine artefacts a bit more, on behalf of a... friend.")
        npc(ChatAnim.HALF_ASKING, "Oh, really. What exactly is it you want to know?")
        player("My, umm, business associate, Simon Templeton would like to inspect some of your artefacts.")
        npc(ChatAnim.ANGRY, "What? His effrontery knows no ends. Did he inform you that the last time he was here he tried to make off with some of my bandages? He claimed they were useful in some sort of cure for his injuries.")
        player("I'm sure he's a reformed man, now. All he wants to do is have a look.")
        exec { player, _ -> setAttribute(player, ATTR_SIMON_JOB, 2) }
        npc(ChatAnim.ANGRY, "Never. He'd sell his own mummy for a profit. Tell him that if he ever comes back here, he'll be wearing my bandages alright... around his neck... tightly!")
        player("I'm not sure which is more irritating: running out of drinking water all the time or being subjected to this humour.")
        npc("One might call it dry humour...")
        player("Taking your loot will be heaps more pleasurable after suffering through that pun.")
    }
}

/**
 * The clay golem at the storehouse doors. Power goes highest, second highest, second lowest, lowest; the player picks
 * three rooms and the fourth takes what is left ([ScabarasStorehouse.ROOMS] order: walkway, empty, scarab, box).
 */
class ClayGolemDialogue : DialogueLabeller() {
    private val levels = arrayOf("highest", "second highest", "second lowest", "lowest")

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                stage(player) >= VAULT || ScabarasStorehouse.vaultOpen(player) -> "done"
                getAttribute(player, "/save:scab:golem-met", false) -> "again"
                else -> "first"
            })
        }
        label("first")
            exec { player, _ -> setAttribute(player, "/save:scab:golem-met", true); if (stage(player) >= KEY) setStage(player, DUNGEON) }
            player("Hello there, golem.")
            npc(GOLEM, "Greetings. It has been some time since I saw a real human. I thought, perhaps, you were all dead.")
            player(ChatAnim.HALF_ASKING, "I can't be sure about anyone else, but I am certainly alive. What is this place?")
            npc(GOLEM, "This is the entrance to the storehouses of Ullek, not that I expect Ullek exists any more.")
            player(ChatAnim.HALF_ASKING, "I must admit that I haven't heard of it before. What is in these stores?")
            npc(GOLEM, "At the moment, an infestation of not-human humans. They have altered the locking mechanism on the doors here. It is hard for anyone, even them, to get in or out.")
            player(ChatAnim.HALF_ASKING, "That sounds about right for Scabarites. They like their peace and quiet. So, how can I get through?")
            npc(GOLEM, "If you stoke up the furnace opposite I will be able to allocate power to each of the four levers in the next rooms. If you can pull all of these levers in short succession, then the doors should open.")
            player("Sounds simple enough.")
            npc(GOLEM, "Well, if you are ready to begin, you could ask me to allocate power. I can allocate the most power to start with, then less, then less still, until the fourth lever will have very little power allocated at all.")
            npc(GOLEM, "In past days, the mechanisms were somewhat more reliable.")
            goto("menu")
        label("again")
            player("Hello there, golem.")
            npc(ChatAnim.HALF_ASKING, GOLEM, "Hello again. Do you wish to attempt this trial or do you have other questions?")
            goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
        options(
            DialogueOption("levers", "I would like information on some of these levers."),
            DialogueOption("beyond", "I want more details of what lies beyond the doors."),
            DialogueOption("ready", "I am ready for you to operate the levers."),
            DialogueOption("end", "I'll deal with this later."),
        )
        label("levers")
            npc(ChatAnim.HALF_ASKING, GOLEM, "Which lever are you interested in?")
            options(
                DialogueOption("l_walk", "The lever by the narrow walkway.", "The room with the narrow walkway."),
                DialogueOption("l_empty", "The huge lever in the empty room.", "The empty room with the huge lever."),
                DialogueOption("l_scarab", "The lever near the giant scarab.", "The room with the huge scarab."),
                DialogueOption("l_box", "The lever near the mysterious box."),
                DialogueOption("end", "I'll deal with this later."),
            )
        label("l_walk")
            npc(GOLEM, "Applying power here will cleanse the greasy pipe with a jet of steam, making it simpler to cross to the lever. The more power, the more steam and the simpler it becomes. I imagine Agility will be useful here.")
            goto("levers")
        label("l_empty")
            npc(GOLEM, "Applying power here will loosen the lever mechanism, making it easier to operate. The more power I apply here, the easier it will be to pull the lever. I imagine Strength will be useful here.")
            goto("levers")
        label("l_scarab")
            npc(GOLEM, "Applying power here will cause steam to damage the huge scarab guarding this room. You must then follow up and defeat the creature. If you defeat it but leave this area before pulling all four levers, another scarab guardian will take its place. I imagine combat skills will be useful here.")
            goto("levers")
        label("l_box")
            npc(GOLEM, "I'm not really sure what is going on here, but I suspect that the more power I apply, the longer the mechanism will be active for. This was added by the current inhabitants, so I know no more. The creature who added it did seem as if he were a stealthy, skulking sort, so I imagine Thieving will be useful here.")
            goto("levers")
        label("beyond")
            npc(GOLEM, "Storage rooms and a huge cesspit. At least, that was the case several hundred years ago. Now, I couldn't say for sure; although, with the way the mechanical systems have been altered, I would logically deduce that there might be moving obstacles as well.")
            player(ChatAnim.HALF_ASKING, "Moving obstacles?")
            npc(GOLEM, "Large bits of metal combined with toxins and plague sources. Nothing to worry about if you are as well engineered as me.")
            player("I'm not exactly engineered, but I suppose I'm tough and all that.")
            npc(GOLEM, "I'd say you have a 1 percent chance of suffering some vile fate, but that may be acceptable to you.")
            goto("end")
        label("ready")
            exec { player, _ ->
                when {
                    ScabarasStorehouse.needsReset(player) -> loadLabel(player, "reset")
                    !ScabarasStorehouse.stoked(player) -> loadLabel(player, "unstoked")
                }
            }
            npc(GOLEM, "Note that if you don't finish setting the power levels all in one go, you'll have to restoke the furnace.")
            npc(ChatAnim.HALF_ASKING, GOLEM, "Very well. Where should I apply the most power?")
            exec { player, _ -> ScabarasStorehouse.beginAllocation(player) }
            goto("pick")
        label("pick")
            options(
                *(0..3).map { room -> DialogueOption("room$room", setLabel(player, room), skipPlayer = true, optionIf = { p, _ -> ScabarasStorehouse.canPick(p, room) }) }.toTypedArray(),
                DialogueOption("later", "I'll deal with this later.", optionIf = { p, _ -> ScabarasStorehouse.picked(p).isEmpty() }),
                title = "Select an Option"
            )
        label("room0")
            exec { player, _ -> ScabarasStorehouse.pick(player, 0) }
            player(choiceLine(player, 0))
            goto("next")
        label("room1")
            exec { player, _ -> ScabarasStorehouse.pick(player, 1) }
            player(choiceLine(player, 1))
            goto("next")
        label("room2")
            exec { player, _ -> ScabarasStorehouse.pick(player, 2) }
            player(choiceLine(player, 2))
            goto("next")
        label("room3")
            exec { player, _ -> ScabarasStorehouse.pick(player, 3) }
            player(choiceLine(player, 3))
            goto("next")
        label("next")
            exec { player, _ -> if (ScabarasStorehouse.picked(player).size < 3) loadLabel(player, "pick") }
            exec { player, _ -> ScabarasStorehouse.finishAllocation(player) }
            player(lastLine(player))
            goto("end")
        label("later")
            exec { player, _ -> ScabarasStorehouse.abandonAllocation(player) }
            goto("end")
        label("unstoked")
            npc(GOLEM, "I'm afraid that you'll need to stoke the fire.")
            goto("end")
        label("reset")
            // not in the transcript ("If the levers need to be reset": missing)
            exec { player, _ -> ScabarasStorehouse.reset(player) }
            npc(GOLEM, "The levers have slipped back. I have reset the mechanism; stoke the furnace and we may begin again.")
            goto("end")
        label("done")
            player("Hello there, golem.")
            npc(GOLEM, "I see you have activated the doors. Now, my purpose is fulfilled.")
            player(ChatAnim.HALF_ASKING, "So, you can't offer any more useful information?")
            npc(GOLEM, "I was not programmed to have any further function.")
            player("I see.")
        label("end")
    }

    private fun level(player: Player?, extra: Int = 0) = levels[minOf(3, (player?.let { ScabarasStorehouse.picked(it).size } ?: 0) + extra)]

    private fun setLabel(player: Player?, room: Int): String {
        val at = level(player)
        val the = if (at == "highest" && room == 1) "the " else ""
        return "Set the ${ScabarasStorehouse.SHORT[room]} room to $the$at power."
    }

    /** The level the room just picked was given: one below what is now next. */
    private fun choiceLine(player: Player?, room: Int): String {
        val n = (player?.let { ScabarasStorehouse.picked(it).size } ?: 1) - 1
        return "I'd like the ${ScabarasStorehouse.LONG[room]} set to the ${levels[maxOf(0, n)]} power level."
    }

    private fun lastLine(player: Player?): String {
        val left = player?.let { ScabarasStorehouse.lastRoom(it) } ?: 0
        return "That leaves the ${ScabarasStorehouse.LONG[left]} set to the lowest power level."
    }
}

/** The High Priest of Scabaras (6788) in his room. Beating him three times brings him round. */
class ScabPriestDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            setStage(player, PRIEST)
            loadLabel(player, when {
                stage(player) >= PEACE -> "after"
                getAttribute(player, ATTR_FIGHTS, 0) >= 3 -> "lucid"
                getAttribute(player, ATTR_FIGHTS, 0) > 0 -> "again"
                else -> "first"
            })
        }
        label("first")
            player(ChatAnim.ANGRY, "Prepare yourself, creature of evil. I am here to vanquish you!")
            npc(SCAB_PRIEST, "Aha, a potential convert. Welcome to this holy place of contemplation.")
            goto("menu")
        label("again")
            npc(SCAB_PRIEST, "Aha, a potential convert. Welcome to this holy place of contemplation.")
            player(ChatAnim.HALF_ASKING, "Don't you remember? We were just talking before you assaulted me?")
            npc(ChatAnim.HALF_ASKING, SCAB_PRIEST, "Not that I remember. I can't see why I would forget such a thing, though. Aren't you some sort of outsider? Are you sure you are not here to be converted?")
            goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
        options(
            DialogueOption("slay", "I'm not here to contemplate. I'm here to slay!", expression = ChatAnim.ANGRY),
            DialogueOption("conversion", "Conversion, eh?", "Conversion, eh? Let's hear your persuasive tongue, err, mandibles in action, then."),
            DialogueOption("holy", "Holy? This place has a stench of unholiness.", "Holy? This place has a stench of unholiness. It's worse than the dung."),
            DialogueOption("deities", "By all the deities, what is going on here?"),
            DialogueOption("vengeance", "I am here for vengeance! Kaleef died, and now so shall you.", expression = ChatAnim.ANGRY),
        )
        label("slay")
            npc(SCAB_PRIEST, "I was expectant of this reaction. You will perish by my magic, battle prowess and skill with projectiles. I am superior in every form of combat, from my years of solitary meditation.")
            options(
                DialogueOption("magic", "I do not fear your pathetic beetle-brained magics."),
                DialogueOption("melee", "Your scabby battle skills are no match for my mine.", "Your scabby battle skills are no match for mine."),
                DialogueOption("range", "You couldn't shoot an ogre from two places, you biological impossibility.", "You couldn't shoot an ogre from two paces, you biological impossibility."),
                DialogueOption("bow", "In that case, I shall not fight you. I bow to your superiority."),
                DialogueOption("cease", "Why did you cease your contemplation?"),
            )
        label("conversion")
            npc(SCAB_PRIEST, "You may follow Scabaras by taking a vow not to indulge in conversations. Unless you are converting or slaying the one with whom you converse. Now, convert or be slain.")
            options(
                DialogueOption("devourer", "I sense the hand of the Devourer in this. Am I correct?"),
                DialogueOption("magic", "I do not fear your pathetic beetle-brained magics."),
                DialogueOption("melee", "Your scabby battle skills are no match for mine."),
                DialogueOption("range", "You couldn't shoot an ogre from two paces, you biological impossibility."),
                DialogueOption("bow", "In that case, I shall not fight you. I bow to your superiority."),
            )
        label("cease")
            npc(SCAB_PRIEST, "I decided that the outside world should know of the holy power of Scabaras.")
            options(
                DialogueOption("policy", "Why this sudden change in policy?", "Why this sudden change in policy? I thought Scabaras desired peace, quiet and solitude."),
                DialogueOption("devourer", "I sense the hand of the Devourer in this. Am I correct?"),
                DialogueOption("holy", "Holy? This place has a stench of unholiness.", "Holy? This place has a stench of unholiness. It's worse than the dung."),
                DialogueOption("bow", "In that case, I shall not fight you. I bow to your superiority."),
                DialogueOption("deities", "By all the deities, what is going on here?"),
            )
        label("policy")
            npc(SCAB_PRIEST, "Sometimes, solitude can only be maintained by the destruction of those who might impinge upon the one seeking solitude.")
            goto("devourer_menu") // a label is a stage of its own: the line above does not run on into it
        label("devourer_menu")
            options(
                DialogueOption("devourer", "I sense the hand of the Devourer in this. Am I correct?"),
                DialogueOption("heresy", "Sounds like the Devourer dragged you into heresy for her own ends."),
                DialogueOption("bow", "In that case, I shall not fight you. I bow to your superiority."),
            )
        label("deities")
            npc(SCAB_PRIEST, "The Church of Scabaras is taking a more active approach with its beliefs. Our long-term solitude will be improved by short-term contact, and purging, of those who do not follow our ways.")
            goto("devourer_menu")
        label("magic")
            npc(SCAB_PRIEST, "Scabaras provides power to those who follow him. You will squirm like a day-old larva.")
            line("The High Priest looks momentarily more lucid...before returning to insanity.")
            exec { player, npc -> ScabarasStorehouse.priestAttacks(player, npc, CombatStyle.MAGIC) }
            goto("end")
        label("melee")
            npc(SCAB_PRIEST, "I will rend your inadequate frame, limb by limb.")
            line("The High Priest looks momentarily more lucid...before returning to insanity.")
            exec { player, npc -> ScabarasStorehouse.priestAttacks(player, npc, CombatStyle.MELEE) }
            goto("end")
        label("range")
            npc(SCAB_PRIEST, "Your soft skin with be pierced by my chitin.")
            line("The High Priest looks momentarily more lucid...before returning to insanity.")
            exec { player, npc -> ScabarasStorehouse.priestAttacks(player, npc, CombatStyle.RANGE) }
            goto("end")
        label("bow")
            npc(SCAB_PRIEST, "A wise decision. Turn to the ways of Scabaras and you shall have power.")
            player(ChatAnim.THINKING, "I'm getting a terrible feeling of deja vu. Am I going as insane as the High Priest?")
            goto("end")
        label("devourer")
            npc(SCAB_PRIEST, "I have discussed this with her representative, yes, and sage advice was given. Advice that I should destroy you before you sought to drag me into your world of interaction.")
            line("The High Priest looks momentarily lucid... before returning to insanity.")
            exec { player, npc -> ScabarasStorehouse.priestAttacks(player, npc, null) }
            goto("end")
        label("heresy")
            npc(ChatAnim.ANGRY, SCAB_PRIEST, "I am the High Priest of Scabaras! Accusing me of heresy is...is heresy!")
            line("The High Priest looks momentarily more lucid...before returning to insanity.")
            exec { player, npc -> ScabarasStorehouse.priestAttacks(player, npc, null) }
            goto("end")
        label("holy")
            npc(ChatAnim.ANGRY, SCAB_PRIEST, "You dare equate the smell of dung with stench? Your vile blasphemies shall be punished!")
            line("The High Priest looks momentarily lucid... before returning to insanity.")
            exec { player, npc -> ScabarasStorehouse.priestAttacks(player, npc, null) }
            goto("end")
        label("vengeance")
            npc(ChatAnim.ANGRY, SCAB_PRIEST, "I care not for this Kaleef; I will defend myself!")
            exec { player, npc -> ScabarasStorehouse.priestAttacks(player, npc, null) }
            goto("end")

        label("lucid")
            npc(ChatAnim.HALF_ASKING, SCAB_PRIEST, "What happened? Why am I here? These questions are not rhetorical.")
            player(ChatAnim.HALF_ASKING, "You seem to be rather confused. Can you think clearly, now?")
            npc(SCAB_PRIEST, "It does seem to be coming back. Be assured, we followers of Scabaras will not bother you further. Be warned, though, that we will still defend our nest if attacked.")
            player(ChatAnim.HALF_ASKING, "Is that it?")
            exec { player, _ -> setStage(player, PEACE) }
            npc(SCAB_PRIEST, "You may tell the High Priest of Icthlarin that we vow this by Scabaras. Now, as my religion dictates, I must be alone.")
            goto("ways")
        label("after")
            player(ChatAnim.HALF_ASKING, "Do you have any insight to share with me?")
            npc(SCAB_PRIEST, "Be assured, we followers of Scabaras will not bother you further. Be warned, though, that we will still defend our nest if attacked.")
            player(ChatAnim.HALF_ASKING, "Is that it?")
            npc(SCAB_PRIEST, "You may tell the High Priest of Icthlarin that we vow this by Scabaras. Now, as my religion dictates, I must be alone.")
            exec { player, _ -> if (getAttribute(player, ATTR_PRIEST_NOTES, false)) loadLabel(player, "end") }
            goto("ways")
        label("ways")
            player(ChatAnim.HALF_ASKING, "Wait. One last thing. What can you tell me of the ways of Scabaras?")
            exec { player, _ -> setAttribute(player, ATTR_PRIEST_NOTES, true) }
            line("The High Priest talks with you at some length; you record his words in your journal.")
        label("end")
    }
}

/** The sums, drawn per attempt (2009: "round down after a division or multiplication"). */
object ScabarasMath {
    fun draw(player: Player) {
        // academy: a failed test asks the same sums again, so the quest guide can show this player's answers once drawn
        if (getAttribute(player, "scab:sum-max", 0) != 0) return
        val r = { lo: Int, hi: Int -> RandomFunction.random(lo, hi + 1) }
        val a = r(80, 120); val b = r(80, 120); val c = r(100, 160); val d = r(60, 100)
        val e = r(60, 250); val f = r(60, 250); val g = r(60, 250); val h = r(40, 120)
        val values = intArrayOf(a + b, c * 3 / 2, d * 5 / 2)
        val s2 = e + f + g
        val s3 = s2 + h / 2
        mapOf("a" to a, "b" to b, "c" to c, "d" to d, "e" to e, "f" to f, "g" to g, "h" to h,
            "max" to values.maxOrNull()!!, "s2" to s2, "s3" to s3, "s4" to s3 / 4,
            "v0" to values[0], "v1" to values[1], "v2" to values[2]).forEach { (k, v) -> setAttribute(player, "/save:scab:sum-$k", v) }
        // the first question's right choice, as its option reads ({attr:scab:answer-q1} in the guide)
        val choices = listOf("$a added to $b.", "$c multiplied by 1.5.", "$d multiplied by 2.5")
        setAttribute(player, "/save:scab:answer-q1", choices[values.indexOf(values.maxOrNull()!!)])
    }

    fun largest(player: Player, which: Int) = getAttribute(player, "scab:sum-v$which", -1) == getAttribute(player, "scab:sum-max", 0)
}
