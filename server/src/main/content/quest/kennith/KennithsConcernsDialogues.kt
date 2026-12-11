package content.quest.kennith

import content.data.Quests
import content.quest.kennith.KennithsConcerns.Companion.AT_KENNITH
import content.quest.kennith.KennithsConcerns.Companion.CAVERN_THREE
import content.quest.kennith.KennithsConcerns.Companion.CAVERN_TWO
import content.quest.kennith.KennithsConcerns.Companion.COMPLETE
import content.quest.kennith.KennithsConcerns.Companion.FIND_KENNITH
import content.quest.kennith.KennithsConcerns.Companion.FIND_TRAIN
import content.quest.kennith.KennithsConcerns.Companion.GOT_NOTE
import content.quest.kennith.KennithsConcerns.Companion.IN_MINES
import content.quest.kennith.KennithsConcerns.Companion.LEVER_PULLED
import content.quest.kennith.KennithsConcerns.Companion.LURE_ONE
import content.quest.kennith.KennithsConcerns.Companion.LURE_TWO
import content.quest.kennith.KennithsConcerns.Companion.MEET_EZEKIAL
import content.quest.kennith.KennithsConcerns.Companion.SPOKEN_GUARD
import content.quest.kennith.KennithsConcerns.Companion.SPOKEN_KENT
import content.quest.kennith.KennithsConcerns.Companion.STARTED
import content.quest.kennith.KennithsConcerns.Companion.TOLD_KENNITH
import content.quest.kennith.KennithsConcerns.Companion.TO_EZEKIAL
import content.quest.kennith.KennithsConcerns.Companion.stage
import content.quest.kennith.KennithsConcerns.Companion.setStage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of Kennith's Concerns, verbatim from the RuneScape wiki's transcript of the quest
 * (`archive/online/rs/transcripts-quests/Transcript_Kennith's Concerns.wikitext`), its [sic]s kept. The quest never
 * reached OSRS, so there is no OSRS transcript to prefer.
 */

const val KENNITH = NPCs.KENNITH_6373          // in his house west of the church
const val KENNITH_LAIR = NPCs.KENNITH_7172     // floating in the mines
const val KENNITH_TRAIN = NPCs.KENNITH_7174    // calmed, playing with his train
const val KENT = NPCs.KENT_7189
const val CAROLINE = NPCs.CAROLINE_696
const val KIMBERLY_HOME = NPCs.KIMBERLY_7168
const val KIMBERLY = NPCs.KIMBERLY_7169        // following you round Witchaven
const val KIMBERLY_BUBBLE = NPCs.KIMBERLY_7170 // in Kennith's energy bubble
const val EZEKIAL_SHOP = NPCs.EZEKIAL_LOVECRAFT_4856
const val EZEKIAL = NPCs.EZEKIAL_LOVECRAFT_7184
const val CLIVE = NPCs.CLIVE_7185
const val KATHERINE = NPCs.KATHERINE_7186
const val GUARD = NPCs.WITCHAVEN_VILLAGER_4883 // the two at the excavation's entrance

/** The player's name as the talks say it (the transcripts' lines read "Player" where it goes). */
private val DialogueLabeller.playerName: String get() = player!!.username.replaceFirstChar { it.uppercase() }

object KennithsConcernsDialogues {
    /** The shrine under the old ruin, where the guards stand by the wall opening. */
    fun inShrine(loc: Location) = loc.z == 0 && loc.x in 2688..2705 && loc.y in 9678..9698
    fun nearChurch(loc: Location) = loc.z == 0 && loc.x in 2715..2745 && loc.y in 3270..3300

    /**
     * Answers for NPCs whose ordinary dialogue belongs to another plugin (Caroline, Ezekial's shop, the Witchaven
     * villagers): true when this quest had something to say.
     */
    @JvmStatic
    fun answer(player: Player, npc: NPC): Boolean {
        val stage = stage(player)
        when (npc.id) {
            CAROLINE -> {
                if (KennithMine.inMine(player)) { defer(player, ParentsMineDialogue(), npc); return true }
                if (stage in TOLD_KENNITH until COMPLETE && nearChurch(npc.location)) {
                    defer(player, ParentsChurchDialogue(), npc); return true
                }
            }
            EZEKIAL_SHOP -> if (stage in LURE_ONE..TO_EZEKIAL) { defer(player, EzekialShopDialogue(), npc); return true }
            GUARD -> if (inShrine(npc.location)) { defer(player, GuardDialogue(), npc); return true }
        }
        return false
    }

    /** Opened a tick later: the asking plugin is still mid-open. */
    private fun defer(player: Player, dialogue: DialogueLabeller, npc: NPC) {
        runTask(player, 1) { DialogueLabeller.open(player, dialogue, npc) }
    }
}

/** Kennith in his house. */
class KennithDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> if (KennithsConcerns.canStart(player)) "start" else "cannot"
                s == STARTED -> "remind"
                s == SPOKEN_GUARD -> "rockfall"
                s == TOLD_KENNITH -> "parents"
                s == GOT_NOTE -> "away"
                s == SPOKEN_KENT -> "where_kimberly"
                s == LURE_ONE || s == LURE_TWO -> "luring"
                s == AT_KENNITH -> "waiting"
                s == TO_EZEKIAL || s == MEET_EZEKIAL -> "after_left"
                s < COMPLETE -> "gone"
                else -> "after"
            })
        }

        label("cannot")
            player("Hello, Kennith. How are you doing today?")
            npc("Hello, $playerName. I'm okay...I guess.")

        label("start")
            player("Hello, Kennith. How are you doing today?")
            npc("Hello, $playerName. I'm okay...I guess.")
            player("You don't sound so sure.")
            npc("Well, I don't know. It's just that the villagers are acting weird again.")
            player("Doesn't everyone act weird in Witchaven? You know, what with most of the population being possessed by sea slugs.")
            npc("Well, yes, but they are being MORE weird than usual. They seem to be digging under the shrine to the west of town again, but the Slug Queen's lair.")
            player("Really, that doesn't sound good at all.")
            npc("I'm really worried, especially after what happened to me on the Fishing Platform. Will you go and have a look to see what they're doing?")
            options(
                DialogueOption("not_now", "Not Right Now", "Not right now, Kennith."),
                DialogueOption("accept", "Accept Quest", "Sure thing."),
                title = "Start Kennith's Concerns?"
            )
        label("not_now")
            npc("Awww... Well, I guess I'll just fend for myself and hope they don't come to take me away again.")
        label("accept")
            exec { player, _ -> startQuest(player, Quests.KENNITHS_CONCERNS) }
            npc("Thank you, $playerName. I just know I'm going to be safe with you looking after me.")

        label("remind")
            player("Hello again.")
            npc("Hi! Have you been to investigate what the villagers are up to yet?")
            player("No, not yet, I'm sorry. Actually, can you remind me where they are?")
            npc("Of course! If you go into the shrine to the west of Witchaven you'll find yourself in a chamber. There's a hidden door there that you opened last time, when you were looking for the Slug Queen, remember?")
            player("Ah, yes, I think so.")

        label("rockfall")
            player("If looks like there is something going on under the shrine but the villagers wouldn't let me into the mines.")
            npc("Really? That's interesting. Were there any surprises? An accident, maybe?")
            player("Well, yes, now that you mention it, there was a rockfall. Thankfully, it missed me.")
            npc("Oh, yes, I'm thankful too. It would have been terrible if you were squished flat. Like a pancake. Maybe you should go back down there to investigate more? I'm sure there won't be any more accidents.")
            player("I'm not sure that will do any good. The villagers were pretty adamant that I wasn't allowed in.")
            npc("That's sad. Oh well, it doesn't matter. It's been nice talking to you again, $playerName. Have you seen my parents anywhere? I'm bored, I NEED them here now to play with me.")
            player("Excuse me? I thought you were concerned about the sea slugs? Don't you have any ideas as to what to do next?")
            npc("Sorry, I don't know what to do. Perhaps you should go and find another adventure. Now, tell me: have you seen my mum and dad?")
            player("Erm, no, sorry. I don't know where they are. Erm, I guess I'll see you around, Kennith.")
            exec { player, _ -> setStage(player, TOLD_KENNITH) }
            npc("Bye!")

        label("parents")
            player("Hello again. Have you had any more ideas about the sea slugs?")
            npc("No, stop going on about the sea slugs. Have you seen my parents anywhere? I'm bored.")
            player("No, I haven't seen them anywhere. If I do, I'll tell them you're looking for them.")

        label("away")
            player("Hey, Kennith.")
            npc("Oh, hello, $playerName. Have you seen my mum and dad yet?")
            player("I think they just need some time away from the house at the moment.")
            npc("What? Away from here? AWAY FROM THEIR SON?")
            player("Erm...maybe... Well, if I see them, I'll tell them that you were asking after them.")

        label("where_kimberly")
            player("Hi, Kennith. Do you know where Kimberly lives? I'm trying to find her.")
            npc("What do you want HER for? She's horrid! A horrid little girl.")
            player("I'm just checking up on her. With all this sea slug activity around, it makes sense to make sure that she's okay.")
            npc("FINE! Go see your beloved Kimberly! She lives in the house at the north of Witchaven.")
            player("Thanks, that's all I needed to know. I'll see you later.")

        label("luring")
            npc("Oh! You're back. Have you gone back into the mines yet? I really think you should.")
            player("No, I'm just trying to clear the villagers away from Kimberly's house. They don't seem very friendly.")
            npc("So you're helping Kimberly, now? I thought you were helping me!")
            player("I am helping you; I think all these strange occurances are connected.")
            npc("Oh... Really? No, I think you are wrong. I'm sure there's no connection. You should be investigating those mines!")
            player("I will, later - I have more pressing matters at hand!")

        label("waiting")
            exec { player, _ -> WitchavenLure.ensureAtKennith(player); if (WitchavenLure.kimberlyHere(player)) loadLabel(player, "ask") }
            npc("Oh, hello, $playerName. Have you gone back into the mines yet? I really think you should.")
            player("Not yet. I'm just waiting for Kimberly to get here - she's got something to ask you.")
            npc("You are NOT bringing that horrible monster over here!")
            player("It's very important, Kennith. Now, behave yourself and wait for her to arrive.")

        label("ask")
            exec { player, _ -> if (getAttribute(player, WitchavenLure.ATTR_ASKED, false)) loadLabel(player, "bicker") }
            player("Kennith: Kimberly has something to ask you.")
            goto("kimberly_asks")

        label("bicker")
            player("Have you got any idea why all of this is happening, Kennith?")
            npc("I have no idea; no sir. Kimberly is such a wimp though - they're only silly villagers!")
            npc(KIMBERLY, "I am not a wimp!")
            npc("Are too!")
            player("Stop it, both of you! I think there are slightly more important things at hand here.")
            goto("kimberly_asks")

        label("kimberly_asks")
            npc(KENNITH, "What do you want?")
            npc(KIMBERLY, "Well, my parents have disappeared, so I was wondering if you might have seen them anywhere.")
            npc(KENNITH, "No, I haven't seen them anywhere. Stop being such a wimp and look after yourself. My own parents are, erm...indisposed, but you don't see me crying about it.")
            player("Indisposed?")
            npc(KENNITH, "They've disappeared, just like Kimberly's.")
            player("Aren't you worried?")
            npc(KENNITH, "No, because I'm not a silly little wimp like she is.")
            npc(KIMBERLY, "$playerName! $playerName! Erm, do you hear something outside?")
            exec { player, _ -> setAttribute(player, WitchavenLure.ATTR_ASKED, true); WitchavenLure.villagersReturn(player) }
            npc(KIMBERLY, "Oh no, they're back! Can you get rid of them again? Please?")
            npc(KENNITH, "You are such a wimp!")
            player("Ignore him. Don't worry, I'll get rid of the villagers.")

        label("after_left")
            player("Are you alright staying here, Kennith? Maybe you should come with us to Ezekial's place.")
            npc("No, I'm fine here! You just run along with your little friend.")

        label("gone")
            exec { player, _ -> sendMessage(player, "Kennith ignores you.") }

        label("after")
            player("Hello, Kennith.")
            npc("Choo! Choo!")
    }
}

/** Kent and Caroline by the church: the first visit gives the note. */
class ParentsChurchDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val s = stage(player)
            loadLabel(player, when {
                s == TOLD_KENNITH -> "wonderful"
                npc.id == CAROLINE && s == GOT_NOTE && !inInventory(player, KennithsConcerns.NOTE) -> "caroline_note"
                npc.id == CAROLINE && s < IN_MINES -> "caroline"
                s >= IN_MINES && s < COMPLETE -> "absent"
                else -> "caroline"
            })
        }

        label("wonderful")
            player("Hello, you two; what's up?")
            npc(KENT, "We're fine!")
            npc(CAROLINE, "Everything is fine!")
            player("I'm pleased to hear it. Did you know Kennith is looking for you?")
            npc(KENT, "Kennith? Oh, really? $playerName...have you noticed what a....wonderful son our Kennith is?")
            npc(CAROLINE, "So wonderful!")
            player("Yes, Kennith is...wonderful.")
            npc(KENT, "We're glad you agree! I'm sorry, $playerName, but I need to be going...somewhere. Maybe I'll see you later.")
            exec { player, _ ->
                addItemOrDrop(player, KennithsConcerns.NOTE)
                setStage(player, GOT_NOTE)
            }
            item(core.game.node.item.Item(KennithsConcerns.NOTE), "Kent abruptly stops talking, slips a piece of paper into your hand and runs away.")

        label("caroline_note")
            npc(CAROLINE, "Kennith! Kennith! Just saying his name lifts me up. Oh, what a wonderful son I have.")
            npc(CAROLINE, "By the way... Did you go and meet Kent up at the Legends' Guild yet?")
            player("Not yet, Catherine, but I will do soon.")
            npc(CAROLINE, "Well, if you do, can you tell him to come home quickly, please? Kennith is looking for him...")
            exec { player, _ -> addItemOrDrop(player, KennithsConcerns.NOTE) }
            player("I certainly will.")

        label("caroline")
            npc(CAROLINE, "Kennith! Kennith! Just saying his name lifts me up. Oh, what a wonderful son I have.")

        label("absent")
            exec { player, _ -> sendMessage(player, "They are not interested in talking to you.") }
    }
}

/** Kent at the entrance of the Legends' Guild. */
class KentGuildDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == GOT_NOTE -> "meet"
                s == SPOKEN_KENT -> "remind"
                else -> "busy"
            })
        }
        label("meet")
            player("Hello, Kent.")
            npc("Oh, hi, $playerName. Thanks for coming. I'm sorry for running off earlier - you must have thought it rather odd, but it's...difficult to talk openly in Witchaven.")
            player("Really? I know there's a bit of a sea slug problem, but Witchaven always seemed a nice enough place to me.")
            npc("Well, it's not that - I just didn't want to disturb Kennith. He has quite a temper at times and he doesn't like us talking to other people too much. Bringing up such a...talented child can be something of a challenge, especially if you live in Witchaven.")
            player("He does seem a little demanding, but he's been through a lot for someone so young, I guess he's just very needy.")
            npc("Yes, that's right, $playerName. That's exactly the right word. He is demanding. Wonderful, but demanding. That's why I had to take him to the Fishing Platform that time - he was just so demanding. Sometimes it's just too hard for Caroline to cope when I'm away.")
            player("I think you're getting a bit carried away, Kent. Sure, Kennith might be a bit of a handful, but he can't be that bad! Anyway, let's move on from Kennith for a second - what has all this got to do with the sea slugs?")
            npc("Ah, well, nothing directly, but with all this new slug activity I am worried about a little girl in the village called Kimberly. She and Kennith became friends when her family moved to Witchaven, but then one day she lost his favorite toy train and now Kennith is obsessed with getting revenge. He would get quite...upset if I went to check on her, so, I was wondering if you would go and make sure she is safe?")
            player("Well, we wouldn't want you upsetting Kennith. Okay, leave it with me; I'll go and check that she's alright.")
            exec { player, _ -> setStage(player, SPOKEN_KENT) }
            npc("Thank you, $playerName. I am, once more, indebted to you.")

        label("remind")
            player("Hi again. Sorry, but can you remind what you wanted me to do?")
            npc("Getting forgetful are you, $playerName? All I wanted you to do was to go and check up on a little girl called Kimberly who lives in Witchaven.")
            player("Ah yes, that was it.")

        label("busy")
            exec { player, _ -> if (stage(player) in STARTED until GOT_NOTE) loadLabel(player, "early") }
            npc("Thank you again, $playerName. You'll always be a hero to all of us, here, in Witchaven.")
        label("early")
            player("Hello again, Kent. Do you know anything about the new sea slug activity going on below Witchaven?")
            npc("No, I'm sorry, I don't know anything about that...only that Kennith is quite preoccupied by it all. I really hope there's nothing sinister going on, but the villagers are acting very strange.")
            player("Don't worry, I'll soon find out what's going on.")
            npc("Oh, really? That's excellent news. I feel better already, knowing that you are on the case.")
    }
}

/** Kimberly at home, and following you round Witchaven. */
class KimberlyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val s = stage(player)
            loadLabel(player, when {
                s < SPOKEN_KENT -> "shy"
                s == SPOKEN_KENT -> if (getAttribute(player, WitchavenLure.ATTR_RAN_HOME, false)) "again" else "first"
                s == LURE_ONE || s == LURE_TWO -> if (WitchavenLure.villagerInHouse(player)) "in_house" else "opts"
                s == AT_KENNITH -> { WitchavenLure.ensureAtKennith(player); if (npc.id == KIMBERLY && WitchavenLure.kimberlyAtKennith(player)) "kennith" else "come_on" }
                s == TO_EZEKIAL -> { WitchavenLure.ensureAtEzekial(player); if (WitchavenLure.kimberlyAtEzekial(player)) "explain" else "hurry" }
                s == MEET_EZEKIAL -> "alone"
                else -> "home"
            })
        }

        label("shy")
            player("Hello? Kimberly...are you okay?")
            npc("W-w-who are you?")

        label("first")
            player("Hello? Kimberly...are you okay?")
            npc("W-w-who are you?")
            player("I'm Player; I've been sent to help you. So, please, tell me what's wrong.")
            npc("Ah... The villagers keep k-k-knocking on the windows and chanting my name! I'm really scared!")
            player("Where are your parents?")
            npc("I d-d-don't know, I haven't seen them for a few hours. They said they were going out to meet the neighbours. There were also noises under the house - banging, digging - there must be m-m-monsters down there!")
            player("Don't be scared, Kimberly, I'm here to protect you. Nothing's getting to you without going through me first.")
            npc("Thank you! Actually, if you really mean it, will you come with me around Witchaven while I look for my parents?")
            options(DialogueOption("yes", "Of course I will."), DialogueOption("no", "Not right now."))
        label("yes")
            npc("Oh, you're my hero! Okay, let's go! Wait...what's that noise...? There's something outside!")
            goto("cutscene")
        label("no")
            npc("Oh. Okay then... I'll just wait here and see if my parents come back.")

        label("again")
            player("Hi again, Kimberly.")
            npc("Where did you go? Why did you leave me? I was so scared!")
            player("I'm sorry, I had some things to do.")
            npc("You had things to do? Those villagers could have eaten me! Anyway, will you come with me to look for my mum and dad again?")
            options(DialogueOption("yes_again", "Of course I will."), DialogueOption("no", "Not right now."))
        label("yes_again")
            npc("Thank you, but please don't run off this time! Hang on, it's that sound again... Oh no, it sounds like they're coming to get me!")
            goto("cutscene")

        label("cutscene")
            exec { player, npc -> removeAttribute(player, WitchavenLure.ATTR_RAN_HOME); WitchavenLure.begin(player, npc) }
            player("Come on Kimberly, we've got to get out of here!")
            npc("ACK! I'm scared! Can you get them to go away first?")
            player("Ah...well...I'm not to sure about that.")
            npc("I know! Lock them in the church! The power of Saradomin is the only thing that can save their souls!")
            player("Let me get this straight. You want me to use myself as bait to lure a group of angry, sea-slug possessed villagers into the church in order to 'save' them?")
            npc("Yes! And I'm not moving until you do.")

        label("in_house")
            npc("You've brought them in here! Do you WANT them to eat me? Get them out!")

        label("opts")
            options(
                DialogueOption("what", "What did I have to do again?", "What was it I had to do again?"),
                DialogueOption("locked", "Okay, I've locked them all up.", "Okay, I've got them all locked in the church.")
            )
        label("what")
            npc("Lure them to the church and lock them in! The power of Saradomin is the only thing that can save their souls!")
        label("locked")
            exec { player, _ ->
                loadLabel(player, when {
                    !WitchavenLure.allTrapped(player) -> "liar"
                    stage(player) == LURE_ONE -> "first_trap"
                    else -> "second_trap"
                })
            }
        label("liar")
            npc("No you have not, you big liar! They're still out there... I can hear them!")
        label("first_trap")
            exec { player, _ -> setStage(player, AT_KENNITH); WitchavenLure.walkKimberly(player, WitchavenLure.KIMBERLY_AT_KENNITH) }
            npc("Well done! I feel much braver now. Let's go to Kennith's house first to see if he has seen my parents.")
        label("second_trap")
            exec { player, _ -> setStage(player, TO_EZEKIAL); WitchavenLure.walkKimberly(player, WitchavenLure.KIMBERLY_AT_EZEKIAL) }
            npc("Thank you, $playerName, you're my hero! Let's leave this horrid little boy and go see Ezekial. Maybe he's seen my parents.")

        label("kennith")
            exec { player, _ -> if (getAttribute(player, WitchavenLure.ATTR_ASKED, false)) loadLabel(player, "opts") }
            player("Go ahead and ask him.")
            exec { player, _ -> openKennithAsks(player) }

        label("come_on")
            npc("Come on! I'm sure Kennith will know where my parents are.")

        label("hurry")
            npc("Hurry up! We've got to find Ezekial - he is our only hope.")

        label("explain")
            player("Let me explain to Ezekial what's happening.")
            npc("Okay, $playerName.")
            exec { player, _ -> WitchavenLure.openEzekialTalk(player) }

        label("alone")
            player("Are you okay to be left alone, here, Kimberly?")
            npc("I'm scared...but you and Ezekial are the only ones who can find out what the villagers are doing down in those caves - so you have to go.")
            player("You are a very brave girl, Kimberly. I'll come back as soon as I can.")
            npc("Thank you, $playerName. Good luck!")

        label("home")
            npc("Thank you, $playerName, you're my hero!")
    }

    private fun openKennithAsks(player: Player) {
        val kennith = findLocalNPC(player, KENNITH) ?: return
        runTask(player, 1) { DialogueLabeller.open(player, KennithAsksDialogue(), kennith) }
    }
}

/** Kimberly asks Kennith about her parents (opened from either of them). */
class KennithAsksDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(KENNITH, "What do you want?")
        npc(KIMBERLY, "Well, my parents have disappeared, so I was wondering if you might have seen them anywhere.")
        npc(KENNITH, "No, I haven't seen them anywhere. Stop being such a wimp and look after yourself. My own parents are, erm...indisposed, but you don't see me crying about it.")
        player("Indisposed?")
        npc(KENNITH, "They've disappeared, just like Kimberly's.")
        player("Aren't you worried?")
        npc(KENNITH, "No, because I'm not a silly little wimp like she is.")
        npc(KIMBERLY, "$playerName! $playerName! Erm, do you hear something outside?")
        exec { player, _ -> setAttribute(player, WitchavenLure.ATTR_ASKED, true); WitchavenLure.villagersReturn(player) }
        npc(KIMBERLY, "Oh no, they're back! Can you get rid of them again? Please?")
        npc(KENNITH, "You are such a wimp!")
        player("Ignore him. Don't worry, I'll get rid of the villagers.")
    }
}

/** Ezekial in his shop while you are busy with Kimberly. */
class EzekialShopDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == TO_EZEKIAL -> { WitchavenLure.ensureAtEzekial(player); if (WitchavenLure.kimberlyAtEzekial(player)) "explain" else "before" }
                else -> "luring"
            })
        }
        label("luring")
            npc("Oh, hello, $playerName. It's nice to see you again. What can I do for you? Would you like some bait?")
            player("No thank you. I'm just in the process of trying to protect Kimberly from hordes of angry villagers.")
            npc("How wonderful!")
            player("Wonderful?")
            npc("Wait, not wonderful... The other one... Erm, terrible. Yes, that's it, how terrible!")
            player("Yes, it is terrible. I'd better get to the bottom of this before they eat her or something.")
            npc("Very wise, but, pray, come back soon.")

        label("before")
            npc("Oh, hello, $playerName. It's nice to see you again. What can I do for you? Would you like some bait?")
            player("No thank you. Actually, I'm just coming over here with Kimberly - she has things to ask you.")
            npc("Day of days! Two visitors coming to see Ezekial on the same day. I am so happy.")
            player("I'm afraid to say it is not a very happy situation we find ourselves in, but let's wait for Kimberly to get here before we discuss it.")

        label("explain")
            exec { player, _ -> WitchavenLure.openEzekialTalk(player) }
    }
}

/** Ezekial and Kimberly in the shop: Ezekial goes ahead to the guards. */
class EzekialExplainDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hi, Ezekial. Look, we may have a bit of a problem... Strange things are afoot in Witchaven.")
        npc(EZEKIAL_SHOP, "Ah, yes. I have noticed things aren't quite as idyllic as they usually are in this lovely little town. Are you refering to the new slug activity?")
        npc(KIMBERLY, "My mum and dad have disappeared too!")
        npc(EZEKIAL_SHOP, "Oh my, that is terrible. Every child needs someone to care for them. I hope for everyone's sake that the slugs don't have them - they can be quite brutal...")
        npc(KIMBERLY, "B-b-brutal? What will they do to them?")
        player("Be quiet, Ezekial, you're not helping matters. Now, what do you know about what is going on?")
        npc(EZEKIAL_SHOP, "Not an awful lot; just that there is renewed mining work in the shrine. If I'm not mistaken these new caverns lead right under little Kimberly's house.")
        npc(KIMBERLY, "Under my house?")
        player("Ignore him, Kimberly. Ezekial, listen to me: do you know of any way to get into the mines?")
        npc(EZEKIAL_SHOP, "Absolutely! I could get you in - the slugs treat me as one of their own, after all. If you would like I can go ahead and talk to them.")
        player("That would be excellent. I'll catch up with you once I've settled Kimberly down.")
        exec { player, _ -> setStage(player, MEET_EZEKIAL); WitchavenLure.ezekialLeaves(player) }
    }
}

/** The two villagers guarding the excavation, with Ezekial once he has gone ahead. */
class GuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "nothing"
                s < MEET_EZEKIAL -> if (getAttribute(player, KennithsConcerns.ATTR_GUARD_ASKED, false)) "again" else "first"
                player.familiarManager.hasFamiliar() -> "follower"
                s == MEET_EZEKIAL -> "ezekial"
                else -> "reenter"
            })
        }
        label("nothing")
            npc("We are working.")

        label("first")
            player("Hello. What's going on here then?")
            npc("We are working.")
            player("Working?")
            npc("Working...preparing a surprise.")
            player("A surprise? Can I see it?")
            npc("You may not enter. The work must be a surprise for the outsiders.")
            player("Are you sure?")
            npc("Did you not kill our prince?")
            player("Nope, not me. That was...someone else.")
            exec { player, _ -> setAttribute(player, KennithsConcerns.ATTR_GUARD_ASKED, true); setStage(player, SPOKEN_GUARD) }
            npc("Please leave us.")

        label("again")
            player("Can I come in yet? I'd really like to see this 'work'.")
            exec { player, _ -> if (core.tools.RandomFunction.random(2) == 0) loadLabel(player, "again2") }
            npc("Please leave. Our work is not yet complete.")
        label("again2")
            npc("We have spoken before. You may not enter.")

        label("follower")
            line("This area might be dangerous! Put away your follower first.")

        label("ezekial")
            player("Hello again.")
            npc(EZEKIAL, "Ahem, he means: Greetings, sister. How goes the work?")
            npc("We make satisfactory progress. The work moves forward.")
            npc(EZEKIAL, "Pray, may we see the glorious progress for ourselves?")
            npc("Did he not kill the prince?")
            npc(EZEKIAL, "No. There are many others in this world that look similar - same hair, same clothes, same face. This one is our brother.")
            npc("He does not appear waxen enough to be our kin.")
            npc(EZEKIAL, "An unfortunate deformation.")
            player("Aye, my sister. It is a tragic affliction. Maybe if I saw the work I could escape my torment for a moment.")
            npc("Aye, it is glorious work that we do. Please enter.")
            exec { player, _ -> setStage(player, IN_MINES); KennithMine.enter(player) }

        label("reenter")
            player("Greetings, sister. May I enter?")
            npc("Did you not just leave?")
            player("Aye, I did, but the work calls me back.")
            npc("It is glorious work. You may enter.")
            exec { player, _ -> KennithMine.enter(player) }
    }
}

/** Ezekial Lovecraft as your companion: in the shrine and through the mines. */
class EzekialMineDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val room = KennithMine.roomOf(player)
            loadLabel(player, when {
                !KennithMine.inMine(player) -> if (s == MEET_EZEKIAL) "guards" else "plan"
                s == IN_MINES -> "first_room"
                room == KennithMine.Room.LAIR && inInventory(player, KennithsConcerns.TRAIN) -> "train"
                room == KennithMine.Room.LAIR -> "ideas"
                room == KennithMine.Room.PARENTS_B -> if (getAttribute(player, KennithsConcerns.ATTR_PARENTS, false)) "tend" else "unhappy"
                s == LEVER_PULLED -> "rubium"
                s >= CAVERN_TWO && s < FIND_KENNITH && room == KennithMine.Room.CAVERN_THREE -> "easy"
                s >= FIND_KENNITH -> "tend"
                else -> "rubium"
            })
        }
        label("guards")
            player("Hi, Ezekial. Have you had any luck in talking to these two guards?")
            npc("Yes, they seem quite receptive. You talk to them and I'll jump in if I think you need any help.")

        label("first_room")
            player("Okay, you've the sea slug expert. What's our next move?")
            npc("Oh, $playerName, no one's ever called me an 'expert' before. You've made me very happy. Hang on, I'll go and have a look.")
            exec { player, npc -> KennithMine.peek(player, npc) }
            npc("Oh dear, this looks tricky. I don't think we can both go through - you're younger and fitter than me, $playerName, so I suggest you make your way through the next cavern and try to find a way to unlock the metal door over there. It's not going to be easy, though.")
            player("Do you have any advice?")
            npc("Yes, it looks to me like those minecarts are high enough for you to crouch behind. I would recommend you use them as cover to hide from the villagers. It also looks like there is some weakness in the cavern's eastern wall. I've seen walls like it before - in my experience there is bound to be a tunnel behind some part of it. I know you're skilled in prospecting, so study the east wall until you find a section that is weak, then knock a hole in it with a pickaxe and escape through. Be careful, though! I don't think the villagers will take too kindly to seeing you in there.")

        label("rubium")
            player("So, how am I supposed to get through this next section?")
            exec { player, npc -> KennithMine.peek(player, npc) }
            npc("This is tricky...very tricky. We know that slugs are not very fond of heat... What I suggest is that you look for an element called rubium in the walls of the cave. Prospect the red patches in the walls and you should find some. The interesting thing about rubium is that it reacts with water and, unless I'm very much mistaken, those are steam vents in the floor. So, what you need to do is mine some rubium and place a piece in each of those steam vents. It should cause a reaction and increase the temperature in the cavern, eventually overwhelming the villagers and making them collapse.")
            player("Very impressive, Ezekial, but I have got to ask: where did you learn all of this stuff? I thought you were just a humble seller of bait.")
            npc("Appearances can be deceptive... I have had many adventures in my time and seen many things.")

        label("easy")
            player("Any advice as to how I'm going to get through this next section, Ezekial?")
            exec { player, npc -> KennithMine.peek(player, npc) }
            npc("Oh, this should be easy for you. There is certain to be a rich source of rubium in these cave walls. Just find some and place it in each of the steam vents - that should be more than sufficient to knock the villagers out.")

        label("unhappy")
            player("Those two don't look very happy do they?")
            npc("No, they don't. Perhaps we should talk to them?")

        label("tend")
            npc("Go now; find Kennith, I'll stay here and tend to these poor souls.")

        label("ideas")
            player("Any ideas, Ezekial?")
            npc("You must find Kennith's toy train. That was the source of all his anger, so it can surely be the only thing that will pacify him.")

        label("train")
            player("I found the train, Ezekial!")
            npc("Very good. Now, give it to Kennith. Perhaps it will calm him down a little.")

        label("plan")
            npc("I have a plan, but I need to stockpile rubium to carry it out. If you manage to collect any more rubium, come see me in my shop - I'll happily buy it off you.")
    }
}

/** Kent and Caroline in the mines. */
class ParentsMineDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s < FIND_KENNITH -> "great_work"
                s == FIND_KENNITH -> "where"
                else -> "stay"
            })
        }
        label("great_work")
            player("Hello again. What are you doing down here? Did you know Kennith is looking for you?")
            npc(KENT, "Kennith?")
            npc(CAROLINE, "Kennith!")
            npc(EZEKIAL, "Kennith?")
            npc(CAROLINE, "Isn't he wonderful?")
            player("I'm sure he is, but that's not all that important right now. The sea slugs are up to something; do you two have any idea what is going on?")
            npc(KENT, "$playerName, you are so full of hate. THe villagers are doing great work. It is important that we all help.")
            player("Shouldn't you be looking after Kennith, though? He's all alone in the house!")
            npc(CAROLINE, "Kennith!")
            player("Oh, please don't start all that again. It's been very nice talking to you two, but we have to be going now.")
            npc(EZEKIAL, "Goodbye!")

        label("where")
            player("Hello, you two. Do you have any idea where Kennith is right now?")
            npc(KENT, "Kennith!")
            npc(CAROLINE, "Kennith!")
            player("Please don't start all that again.")
            npc(KENT, "Kennith is the best son ever!")
            player("I'll take that as a 'No', then, shall I??")
            npc(CAROLINE, "Kennith!")
            player("Yes...Kennith. I guess I'll go and find him myself.")

        label("stay")
            player("Hello.")
            npc(KENT, "Hello!")
            npc(CAROLINE, "Have you see our wonderful son anywhere?")
            player("Yes, erm, he's just nearby actually, but I really think you would be best to stay here.")
            npc(KENT, "No! We must come and see Kennith, our wonderful son!")
            player("Kennith actually said for you to stay here. He told me to tell you.")
            npc(CAROLINE, "Oh, well, if that's what Kennith wants.")
            player("Good. Kennith will be pleased. I'll tell him that you've been very good.")
            npc(KENT, "Kennith will be pleased with us.")
            npc(CAROLINE, "Yes. Pleased.")
            player("That's right! He'll be delighted. okay, you two, I need to go and attend to something for Kennith. I'll see you soon.")
    }
}

/** Clive and Katherine, Kimberly's parents, beyond the third cavern. */
class KimberlysParentsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, if (stage(player) >= FIND_TRAIN && stage(player) < COMPLETE) "noises" else if (stage(player) >= COMPLETE) "after" else "help")
        }
        label("help")
            player("Hi!")
            npc(KATHERINE, "MAKE IT STOP!")
            npc(CLIVE, "PLEASE!")
            player("Erm... Make what stop?")
            npc(KATHERINE, "The voices! Can you not hear them? THE VOICES! They're saying 'You must leave'; over and over!")
            npc(EZEKIAL, "Who are you?")
            npc(CLIVE, "I'm Clive, and this is my wife, Katherine. Please help us - the villagers imprisoned us down here.")
            player("You wouldn't have a daughter named Kimberly by any chance?")
            npc(KATHERINE, "Yes! Is she okay? We're so worried!")
            player("Oh yes, she's fine. We left her at Ezekial's place. You locked the door, didn't you, Ezekial?")
            npc(EZEKIAL, "Ah...I...I think so.")
            player("See? She's going to be fine. Now, let's get out of here.")
            npc(CLIVE, "We wish we could, but we're trapped down here! I can't control my body, it's like we're puppets!")
            npc(EZEKIAL, "$playerName, there is something very bad going on here; strange forces are at work. You must go and check on the children! We know Kimberly is relatively safe, but what about Kennith?")
            npc(KATHERINE, "Did you say Kennith? Forget that nasty little brute, he's always bullying poor Kimberly.")
            exec { player, _ -> setAttribute(player, KennithsConcerns.ATTR_PARENTS, true); setStage(player, FIND_KENNITH); KennithMine.ezekialStays(player) }
            player("He's just a child, Katherine - he needs protection. I'll go see if I can find him; you guys, er, stay here and let me take care of the heroics.")

        label("noises")
            player("Hello again.")
            npc(KATHERINE, "What's going on? We heard horrible noises!")
            npc(CLIVE, "PLEASE! Is Kimberly okay?")
            player("Oh, yes, she's...err...fine. Just playing with Kennith.")
            npc(KATHERINE, "Didn't that yellow man say that Kennith was responsible for all of this? Is he hurting Kimberly?")
            player("No, they're both fine. Look, it's been nice talking, but I'm in a bit of a hurry. I need to stop Kenni- erm...stop some bad things from happening.")

        label("after")
            npc(CLIVE, "Witchaven isn't a safe place to raise a family. We're staying down here.")
    }
}

/** Kennith in the mines: the reveal, then sparks. */
class KennithLairDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (stage(player) >= FIND_TRAIN) loadLabel(player, "zap") }
        player("Erm...Kennith? What are you doing here?")
        npc(KENNITH_LAIR, "Ah, $playerName, I've been looking for you.")
        player("That's a coincidence - I was just coming to find you too.")
        npc(KENNITH_LAIR, "You've interfered with my plans long enough. Now, it is time for us to end this.")
        player("I'm sorry? I really don't know what you're talking about.")
        npc(KENNITH_LAIR, "Oh, come on! Put that tiny brain of yours to work. I'm talking about you helping Kimberly, nosing around these mines, stopping the excavation...INTERFERING!")
        player("How on Gielinor are all of these things connected?")
        npc(KENNITH_LAIR, "I want her out! Kimberly must leave Witchaven! SHE MUST LEAVE! So, I harnessed the weak minds and wills of the possessed villagers to do my bidding.")
        player("Please don't tell me this is about the train that she lost! You kidnapped her parents, enslaved the villagers, tried to collapse her house...all over a toy train?")
        npc(KENNITH_LAIR, "It has everything to do with the train! That vile little monster lost my favourite toy and now she will pay!")
        exec { player, _ -> KennithMine.revealPowers(player) }
        npc(KENNITH_LAIR, "So, you want to help Kimberly, do you? Let's see you help her out of this!")
        exec { player, _ -> KennithMine.trapKimberly(player) }
        npc(EZEKIAL, "What's going on in... Oh my!")
        player("Stand back, Ezekial. I don't know what he's going to do next!")
        npc(EZEKIAL, "Why has he got Kimberly? Is this still about that toy train?")
        player("You knew about that?")
        npc(EZEKIAL, "Everyone in Witchaven does! He was very upset, but this...this is madness! $playerName, you're going to have to find that train.")
        player("Yes, I think you're right - it's the only things that can stop him.")
        exec { player, _ -> KennithMine.revealDone(player) }

        label("zap")
            exec { player, _ -> KennithMine.zap(player) }
    }
}

/** Kimberly in the energy bubble. */
class KimberlyBubbleDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (inInventory(player, KennithsConcerns.TRAIN)) loadLabel(player, "train") }
        player("Kimberly, you have to tell me where you lost Kennith's toy train! Think!")
        npc("Oh, $playerName, please save me! It hurts!")
        player("I want to, Kimberly, but you're going to have to think where you lost that train.")
        npc("It was definitely in Witchhaven.")
        player("Okay, that's good! Anything more specific?")
        exec { player, _ ->
            loadLabel(player, when (getVarbit(player, KennithsConcerns.VB_TRAIN)) {
                1 -> "hobb"
                2 -> "water"
                else -> "ezekial"
            })
        }
        label("ezekial")
            npc("I think I was near Ezekial's house.")
            goto("brave")
        label("hobb")
            npc("I think I was playing around Mayor Hobb's house.")
            goto("brave")
        label("water")
            npc("I think I was by the water to the south of the town.")
            goto("brave")
        label("brave")
            player("Excellent, Kimberly! You're a very brave girl. Just stay brave a little longer while I go and find the train.")
            npc("Okay, $playerName, but please be quick!")

        label("train")
            player("I have the train, Kimberly!")
            npc("Then give it to Kennith! Hurry!")
    }
}

/** The toy train used on Kennith: the end of the quest. */
class TrainEndingDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Key, Kennith! 'Toy' with this!")
        exec { player, _ -> KennithMine.throwTrain(player) }
        player("Kimberly, can you leave us alone for a moment, please? Your parents are just a few chambers away - go to them.")
        npc(KIMBERLY_BUBBLE, "Oh, $playerName, you're my hero! I won't forget what you've done for me.")
        exec { player, _ -> KennithMine.kimberlyLeaves(player) }
        player("Erm...Kennith? Can you hear me Kennith?")
        npc(KENNITH_TRAIN, "Choo! Choo!")
        exec { player, _ -> KennithMine.kentArrives(player) }
        npc(KENT, "Oh, Kennith! There you are! We were worried sick!")
        player("Leave him for a moment, Kent. He's been through a lot, but he's quiet now, and I'd prefer it if he stayed that way for now.")
        npc(KENT, "Ah, I assume you've been our saviour once more? I don't know how things could have gone so terribly wrong. Kennith was just so powerful; We couldn't control him.")
        player("It's alright, Kent, these things happen. How were you to know that your son could become an egomaniacal monster over a lost toy.")
        npc(KENT, "I could see the signs. We can't let it happen again, though.")
        player("What are you going to do about it?")
        npc(KENT, "We'll have to do what we intended all along: take Kennith back out to the Fishing Platform. Bailey knows how to deal with tricky situations and I think he might be good for Kennith.")
        player("Sounds like a wise move. Well, good luck. I'm sure our paths will cross once more.")
        npc(KENT, "Thank you again, $playerName. We must go now, but you'll always be a hero to all of us, here, in Witchaven.")
        npc(KENNITH_TRAIN, "The Queen is coming for you, $playerName.")
        player("What did you just say, Kennith?")
        npc(KENT, "I'm sure he's just tired; I'm going to take him home. Thank you, once more, $playerName.")
        exec { player, _ -> KennithMine.familyLeaves(player) }
        player("I don't know how I would have done it without you Ezekial.")
        npc(EZEKIAL, "Thank you, $playerName, but you did all the hard work.")
        player("How are Clive, Katherine, and Kimberly doing?")
        npc(EZEKIAL, "Not so good I'm afraid - they're refusing to leave the mines. Clive and Katherine are adamant that Witchaven isn't a safe place to raise a family.")
        player("They might have a point... At least this particular ordeal is over.")
        npc(EZEKIAL, "I wish I could believe that, but I don't think all this happened at the whim of a small, power-crazed child. There is something fundamentally wrong in Witchaven and it won't be addressed until the sea slugs are dealt with, once and for all.")
        player("I suppose you're right, but we don't seem to be able to finish them off.")
        npc(EZEKIAL, "Well, maybe we can. I have a plan, but I need to stockpile rubium to carry it out. If you manage to collect any more rubium, come see me in my shop - I'll happily buy it off you. Be warned: as you've seen, it's dangerous stuff, so don't give it to anyone else.")
        player("Okay, Ezekial. If I get any more rubium I'll bring it only to you. Can you tell me what your plan is, though?")
        npc(EZEKIAL, "I could tell you, but then I would have to kill you.")
        player("Kill me?")
        npc(EZEKIAL, "Kill you? No! I could never kill you, $playerName. You're my only friend. Anyway, you will see what I'm planning soon enough... Just be patient.")
        player("Fair enough. Well, I will come and see you the next time I come across some rubium.")
        exec { player, _ -> KennithMine.finish(player) }
    }
}
