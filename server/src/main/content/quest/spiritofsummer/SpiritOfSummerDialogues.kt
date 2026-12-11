package content.quest.spiritofsummer

import content.data.Quests
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ATTR_ASKED_WHO
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ATTR_DISC_DOUBT
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ATTR_DISC_REFUSED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ATTR_DISC_TALK
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ATTR_REFUSED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ATTR_TALKED_FREED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.DISCS
import content.quest.spiritofsummer.SpiritOfSummer.Companion.DOLL
import content.quest.spiritofsummer.SpiritOfSummer.Companion.DRESSED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ELDERS_GONE
import content.quest.spiritofsummer.SpiritOfSummer.Companion.FED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.FREED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.HELPING
import content.quest.spiritofsummer.SpiritOfSummer.Companion.RINGS
import content.quest.spiritofsummer.SpiritOfSummer.Companion.SUMMER
import content.quest.spiritofsummer.SpiritOfSummer.Companion.TRAPPED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.WASHED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.ghostspeak
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.link.emote.Emotes
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Every line here is the RuneScape wiki's transcript of the quest, word for word
 * (archive/online/rs/transcripts-quests/Transcript_Spirit of Summer.wikitext); "[player name]" and the transcript's
 * "Player" are the player's name. Lines the transcript leaves blank ({{sic}}) are the spirit's silence, "...".
 */

private val GIRL_RINGED = NPCs.SPIRIT_7963
private val GIRL_FREE = NPCs.SPIRIT_7981
private val SUMMER_HEAD = NPCs.SUMMER_BONDE_7986
private val MAN = NPCs.SPIRIT_7987

/** The village girl's face at each wish (7985's own multinpc: 15 -> 7981, 20 and 25 -> 7982, 30 -> 7983, 35 -> 7984). */
private fun villageHead(stage: Int) = when (stage) {
    FREED -> NPCs.SPIRIT_7981
    WASHED, FED -> NPCs.SPIRIT_7982
    DRESSED -> NPCs.SPIRIT_7983
    else -> NPCs.SPIRIT_7984
}

/** "You feel as if something is pulling at your consciousness" (the interface titled ENTER SPIRIT REALM?). */
class EnterRealmPrompt : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { sendDialogue(player!!, "You feel as if something is pulling at your consciousness. Do you allow it to drag you away?"); stage = 1 }
            1 -> { options("Cancel", "Ok", title = "ENTER SPIRIT REALM?"); stage = 2 }
            else -> { end(); if (buttonID == 2) SpiritFarm.enterFromPrompt(player!!) }
        }
    }
}

/** The farm's portal, or the realm's edge. */
class LeaveRealmPrompt : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { options("Yes.", "No.", title = "Are you sure you want to go back to the real world?"); stage = 1 }
            else -> { end(); if (buttonID == 1) SpiritFarm.leave(player!!, SpiritRealm.REAL_FARM_ARRIVE) }
        }
    }
}

/** The little ghost at the real farm: the start, the way back in, and later Summer herself. */
class FarmSpiritDialogue : DialogueLabeller() {
    override fun addConversation() {
        val n = SpiritOfSummer.name(player!!)
        exec { p, _ ->
            val s = SpiritOfSummer.stage(p)
            loadLabel(p, when {
                s == 0 -> if (ghostspeak(p)) "with" else "woo"
                s < SUMMER -> if (ghostspeak(p)) "again-with" else "again-woo"
                else -> if (ghostspeak(p)) "summer" else "summer-woo"
            })
        }
        label("woo") {
            npc(ChatAnim.NEUTRAL, GIRL_FREE, "...Woo...")
            line("It looks like she wants you to go with her. Do you want to go, even though you can't understand anything she says?")
            goto("overview")
        }
        label("with") {
            npc(ChatAnim.NEUTRAL, GIRL_FREE, "...with...")
            line("It looks like she wants you to go with her. Do you want to go?")
            goto("overview")
        }
        label("overview") {
            exec { p, _ -> if (!SpiritOfSummer.meetsRequirements(p)) loadLabel(p, "unready") }
            options(
                DialogueOption("end", "Not Right Now", skipPlayer = true),
                DialogueOption("accept", "Accept Quest", skipPlayer = true),
                title = "Spirit of Summer"
            )
        }
        label("unready") {
            line("To go with her you need level 40 Construction, 26 Farming, 35 Prayer and 19 Summoning, and to have completed The Restless Ghost.")
        }
        label("accept") {
            exec { p, _ ->
                p.questRepository.getQuest(Quests.SPIRIT_OF_SUMMER).start(p)
                SpiritRealm.fade(p) { SpiritFarm.followToPortal(p) }
            }
        }
        label("again-woo") {
            npc(ChatAnim.NEUTRAL, GIRL_FREE, "...Woo...")
            exec { p, _ -> runTask(p, 1) { openDialogue(p, EnterRealmPrompt()) } }
        }
        label("again-with") {
            npc(ChatAnim.NEUTRAL, GIRL_FREE, "...with...")
            exec { p, _ -> runTask(p, 1) { openDialogue(p, EnterRealmPrompt()) } }
        }
        label("summer-woo") {
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Wooo woo wooo.")
            goto("summer-menu")
        }
        label("summer") {
            npc(ChatAnim.HAPPY, SUMMER_HEAD, "$n, you're back! Will you come with me?")
            goto("summer-menu")
        }
        label("summer-menu") {
            options(DialogueOption("go", "Yes.", skipPlayer = true), DialogueOption("end", "No.", skipPlayer = true))
        }
        label("go") {
            exec { p, _ ->
                if (SpiritOfSummer.stage(p) >= SpiritOfSummer.COMPLETE) SpiritRealm.travel(p, SpiritRealm.REALM_FARM_ARRIVE)
                else SpiritFarm.enter(p)
            }
        }
    }
}

/** The girl in her rings. */
class RingedGirlDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.ASKING, "Hello?")
        npc(ChatAnim.SAD, GIRL_RINGED, "...")
        player(ChatAnim.ASKING, "Can you hear me?")
        npc(ChatAnim.SAD, GIRL_RINGED, "...")
        player(ChatAnim.THINKING, "Hmm, it doesn't seem like I can talk to her while she's stuck behind this barrier. The other ghost put it up around her, so maybe he can take it away again?")
    }
}

/** Her father's spirit: gestures while she is bound, silence after (and the two farmhands' spirits, as silent). */
class ManDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ -> loadLabel(p, if (SpiritOfSummer.stage(p) == RINGS && SpiritFarm.current(p)?.rings?.isNotEmpty() == true) "rings" else "later") }
        label("rings") {
            player(ChatAnim.NEUTRAL, "Hello.")
            exec { p, _ -> SpiritFarm.manGesture(p) }
            player(ChatAnim.ASKING, "Can you hear me?")
            exec { p, _ -> SpiritFarm.manGesture(p) }
            player(ChatAnim.THINKING, "It's as if he can't hear me at all.")
            exec { p, _ -> if (ghostspeak(p)) loadLabel(p, "rings-amulet") else loadLabel(p, "rings-gesture") }
        }
        label("rings-amulet") {
            player(ChatAnim.THINKING, "This Amulet of Ghostspeak doesn't seem to do any good here.")
            player(ChatAnim.THINKING, "It's as if he can't hear me at all.")
            goto("rings-gesture")
        }
        label("rings-gesture") {
            exec { p, _ -> SpiritFarm.manGesture(p) }
            player(ChatAnim.THINKING, "Hmm, I think he's actually trying to communicate with me using these gestures.")
            exec { p, _ -> loadLabel(p, "e-" + (SpiritFarm.current(p)?.manEmote ?: Emotes.YES).name) }
        }
        label("e-ANGRY") { player(ChatAnim.THINKING, "Judging by his gesture, he seems angry...but no, that can't be it. He looks more concerned than angry."); goto("rings-end") }
        label("e-BOW") { player(ChatAnim.THINKING, "He's bowing to me, but it doesn't seem to be out of courtesy."); goto("rings-end") }
        label("e-CHEER") { player(ChatAnim.THINKING, "Although he's cheering to me, it doesn't look like he's actually excited about anything. It's as if the meaning of his gestures aren't at all connected to what he's trying to say."); goto("rings-end") }
        label("e-NO") { player(ChatAnim.THINKING, "His gesture looks like a 'no,' but it doesn't look like he's just disagreeing. There is a different meaning to it."); goto("rings-end") }
        label("e-SHRUG") { player(ChatAnim.THINKING, "He keeps shrugging to me, but he doesn't really seem indifferent or anything."); goto("rings-end") }
        label("e-WAVE") { player(ChatAnim.THINKING, "He's waving to me, but for some reason it doesn't feel like he's just greeting me."); goto("rings-end") }
        label("e-YES") { player(ChatAnim.THINKING, "His gesture looks like a 'yes,' but his expression...no, there's no agreement there."); goto("rings-end") }
        label("rings-end") {
            exec { p, _ -> loadLabel(p, if (SpiritFarm.current(p)?.used?.isEmpty() != false) "rings-zero" else "rings-some") }
        }
        label("rings-zero") { player(ChatAnim.THINKING, "He seems to want some kind of response from me.") }
        label("rings-some") { player(ChatAnim.THINKING, "It's as if he's trying to communicate to me the way those two other ghosts are communicating to each other.") }
        label("later") {
            player(ChatAnim.NEUTRAL, "Hello.")
            npc(ChatAnim.NEUTRAL, MAN, "...")
            player(ChatAnim.THINKING, "Hmm. Not in a mood to talk, eh?")
            exec { p, _ -> if (ghostspeak(p)) loadLabel(p, "later-amulet") else loadLabel(p, "later-end") }
        }
        label("later-amulet") {
            npc(ChatAnim.NEUTRAL, MAN, "...")
            player(ChatAnim.NEUTRAL, "I'm wearing an Amulet of Ghostspeak, you can talk to me.")
            npc(ChatAnim.NEUTRAL, MAN, "...")
            player(ChatAnim.ANNOYED, "Oh, I see how it is.")
            player(ChatAnim.ASKING, "Could you at least tell me what's going on here?")
            goto("later-end")
        }
        label("later-end") {
            npc(ChatAnim.NEUTRAL, MAN, "...")
            player(ChatAnim.THINKING, "Hmm. He can clearly see me, but doesn't seem to be able to hear me at all. Maybe those gestures these two were doing to each other was their way of communicating?")
        }
    }
}

/** The freed girl at the realm's farm: she wants the player at the village west, by the mountains. */
class FreedGirlDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ -> loadLabel(p, if (getAttribute(p, ATTR_TALKED_FREED, false)) "after" else "first") }
        label("first") {
            exec { p, _ -> setAttribute(p, ATTR_TALKED_FREED, true) }
            npc(ChatAnim.SAD, GIRL_FREE, "...")
            options(
                DialogueOption("whats", "What's going on here?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "Never mind.")
            )
        }
        label("whats") {
            exec { p, _ -> if (!ghostspeak(p)) loadLabel(p, "whats-woo") }
            npc(ChatAnim.SAD, GIRL_FREE, "Father...trying to...but...need...help...")
            player(ChatAnim.ASKING, "Who needs help? You? Your father? I don't understand any of this.")
            npc(ChatAnim.SAD, GIRL_FREE, "...Beast is...souls...am very...must...so that...speak...will explain...")
            player(ChatAnim.HALF_GUILTY, "I'm sorry, but I still don't understand.")
            npc(ChatAnim.SAD, GIRL_FREE, "...Later...the village...west...here...mountains...")
            player(ChatAnim.ASKING, "A village to the west, by some mountains?")
            npc(ChatAnim.SAD, GIRL_FREE, "...come with...speak...there...")
            goto("go")
        }
        label("whats-woo") {
            npc(ChatAnim.SAD, GIRL_FREE, "...Wooo...woo wooo...wooo...")
            player(ChatAnim.HALF_GUILTY, "I'm sorry, but I can't understand you.")
            npc(ChatAnim.SAD, GIRL_FREE, "...Woo wooo...woo...woo...")
        }
        label("go") {
            options(
                DialogueOption("village", "Okay, I will come with you to the village you're talking about."),
                DialogueOption("end", "I have some things to do first.")
            )
        }
        label("village") { exec { p, _ -> SpiritFarm.leave(p, SpiritRealm.REALM_VILLAGE_WEST) } }
        label("back") {
            npc(ChatAnim.SAD, GIRL_FREE, "...")
            exec { p, _ -> SpiritFarm.leave(p, SpiritRealm.REAL_FARM_ARRIVE) }
        }
        label("after") {
            npc(ChatAnim.SAD, GIRL_FREE, "...")
            options(
                DialogueOption("again", "What did you want me to do again?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "Never mind.")
            )
        }
        label("again") {
            npc(ChatAnim.SAD, GIRL_FREE, "...village...the west...come...")
            goto("go")
        }
    }
}

/** The girl in the realm's village: a wish at each stage, then, restored, Summer. */
class VillageGirlDialogue : DialogueLabeller() {
    override fun addConversation() {
        val n = SpiritOfSummer.name(player!!)
        val head = villageHead(SpiritOfSummer.stage(player!!))
        exec { p, _ ->
            val s = SpiritOfSummer.stage(p)
            loadLabel(p, when {
                s >= DOLL -> if (ghostspeak(p)) "talk" else "talk-woo"
                else -> "menu"
            })
        }
        label("menu") {
            npc(ChatAnim.SAD, head, "...")
            goto("menu-options")
        }
        label("menu-options") {
            options(
                DialogueOption("place", "What is this place?"),
                DialogueOption("now", "What should we do now?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "Never mind.")
            )
        }
        label("place") {
            npc(ChatAnim.SAD, head, "...Once...little village...come here...play...friends...we're here...from the...presence...devouring my...getting...need...help me...broken...")
            player(ChatAnim.THINKING, "This is all very confusing, but I think the most important thing right now is that I need to help you with something?")
            npc(ChatAnim.SAD, head, "...You...me strengthen...")
            goto("menu-options")
        }
        label("now") {
            exec { p, _ ->
                val s = SpiritOfSummer.stage(p)
                val patch = content.skill.farming.FarmingPatch.WILDERNESS_FLOWER.getPatchFor(p, false)
                val growing = patch.plantable == content.skill.farming.Plantable.LIMPWURT_SEED && !patch.isGrown() && !patch.isDead
                loadLabel(p, when (s) { FREED -> "wash"; WASHED -> "eat"; FED -> "clothes"; else -> if (growing) "wait" else "doll" })
            }
        }
        label("wash") {
            npc(ChatAnim.SAD, head, "...The Beast...stuck...weak, broken...to wash...clean in...eternity...please fill...barrel...means of...")
            player(ChatAnim.THINKING, "Something about being stuck, a beast, washing something, and this barrel? I will do my best to figure out how to help you.")
            npc(ChatAnim.SAD, head, "Thank...")
            goto("more")
        }
        label("eat") {
            npc(ChatAnim.SAD, head, "...Hungry...been in...years...miss the...good meal...snack...something...")
            player(ChatAnim.ASKING, "Are you hungry? I would try to get you something to eat, but I seem to be very limited in how I can interact with this world.")
            npc(ChatAnim.SAD, head, "Please...something...anything...want to...taste of...")
            player(ChatAnim.NEUTRAL, "Okay, I will try to figure something out. There must be something around here you could eat.")
            npc(ChatAnim.SAD, head, "Thank...")
            goto("more")
        }
        label("clothes") {
            npc(ChatAnim.SAD, head, "...Washed...but I...unclean...old rags...covered...stench of death...some new...wardrobe...can't get...")
            player(ChatAnim.ASKING, "You need something out of this wardrobe?")
            npc(ChatAnim.SAD, head, "...I need...")
            player(ChatAnim.NEUTRAL, "Okay, I may be able to help you out.")
            npc(ChatAnim.SAD, head, "Thank...have no...appreciate...help...")
            goto("more")
        }
        label("doll") {
            npc(ChatAnim.SAD, head, "...Starting...stronger...there is...unbeating...doll...with me...behind after...in the...it back...stuck...horrid plant...")
            player(ChatAnim.ASKING, "I'm assuming you're talking about this dead, overgrown limpwurt plant and the doll that's stuck under it?")
            npc(ChatAnim.SAD, head, "...You...it back...")
            player(ChatAnim.NEUTRAL, "You want me to get it back for you? I should be able to help you with that.")
            npc(ChatAnim.SAD, head, "Thank...this...be able...again...")
            goto("more")
        }
        label("wait") {
            npc(ChatAnim.SAD, head, "...Plant...away...wait until...gone...doll...")
            player(ChatAnim.ASKING, "We should just wait?")
            npc(ChatAnim.SAD, head, "...Wait and...disappears...")
            options(
                DialogueOption("place", "What is this place?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "Okay, I'll wait.")
            )
        }
        label("more") {
            options(
                DialogueOption("place", "What is this place?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "I'll go see what I can do.")
            )
        }
        label("back") {
            npc(ChatAnim.SAD, head, "...")
            exec { p, _ -> SpiritRealm.travel(p, SpiritRealm.REAL_VILLAGE_ARRIVE) }
        }
        label("talk-woo") { npc(ChatAnim.NEUTRAL, head, "Wooo woo woo woo.") }
        label("talk") {
            npc(ChatAnim.HAPPY, head, "Thank you so much for your help!")
            player(ChatAnim.AMAZED, "Woah! You can talk?")
            npc(ChatAnim.HAPPY, head, "Yes, and it's all thanks to you. You helped restore my soul enough so that I can once again communicate.")
            player(ChatAnim.ASKING, "Oh, so that's what this was all about?")
            npc(ChatAnim.SAD, head, "Sadly, no...this was just the beginning.")
            npc(ChatAnim.NEUTRAL, head, "But this is not the place to talk. Please, come with me back to the farm and I will explain in more detail.")
            options(
                DialogueOption("come", "Okay, I'll come along."),
                DialogueOption("later", "I have some things to do, I'll come by later.")
            )
        }
        label("come") {
            npc(ChatAnim.HAPPY, head, "Thank you. By the way, my name is Summer.")
            player(ChatAnim.HAPPY, "It's nice to meet you, Summer. My name is $n. Now let's head back to the farm.")
            exec { p, _ ->
                SpiritOfSummer.setStage(p, SUMMER)
                setVarbit(p, SpiritOfSummer.VB_FARM_PORTAL, 1, true)
                SpiritFarm.enter(p)
            }
        }
        label("later") {
            npc(ChatAnim.WORRIED, head, "Oh. Please, hurry. It may soon it may be too late.")
            options(
                DialogueOption("come", "Okay, I'll come along.", skipPlayer = true),
                DialogueOption("time", "I'll come when I have time.")
            )
        }
        label("time") {
            npc(ChatAnim.NEUTRAL, head, "Okay. I'm Summer, by the way. Just so you have a name to remember me by.")
            player(ChatAnim.HAPPY, "Alright, Summer, my name is $n. It was nice meeting you.")
            exec { p, _ ->
                SpiritOfSummer.setStage(p, SUMMER)
                setVarbit(p, SpiritOfSummer.VB_FARM_PORTAL, 1, true)
                SpiritRealm.travel(p, SpiritRealm.REAL_FARM_ARRIVE)
            }
        }
    }
}

/** The girl in the real village: she takes the player into her realm (and the wishes granted play out). */
class RealVillageGirlDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ -> loadLabel(p, if (SpiritOfSummer.stage(p) in FREED..DOLL && ghostspeak(p)) "with" else "woo") }
        label("woo") {
            npc(ChatAnim.SAD, GIRL_FREE, "...Woo...")
            exec { p, _ -> if (SpiritOfSummer.stage(p) in FREED..DOLL) SpiritFarm.toRealmVillage(p) }
        }
        label("with") {
            npc(ChatAnim.SAD, GIRL_FREE, "...With...")
            exec { p, _ -> SpiritFarm.toRealmVillage(p) }
        }
    }
}

/** Summer at the realm's farm and in the cave below. */
class SummerDialogue : DialogueLabeller() {
    override fun addConversation() {
        val n = SpiritOfSummer.name(player!!)
        exec { p, _ ->
            val s = SpiritOfSummer.stage(p)
            loadLabel(p, when {
                s < HELPING -> when {
                    !ghostspeak(p) -> "woo"
                    getAttribute(p, ATTR_REFUSED, false) -> "refused"
                    else -> "main"
                }
                s < DISCS -> "wake"
                s < TRAPPED -> when {
                    !getAttribute(p, ATTR_DISC_TALK, false) -> "fam-first"
                    getAttribute(p, ATTR_DISC_REFUSED, false) -> "fam-refused"
                    else -> "fam-again"
                }
                s == TRAPPED -> "elders"
                else -> "ring"
            })
        }
        label("woo") { npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Wooo woo woo woo.") }
        label("main") {
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Thank you for coming, $n.")
            goto("main-menu")
        }
        label("main-menu") {
            options(
                DialogueOption("who", "Who are you?", optionIf = { p, _ -> !getAttribute(p, ATTR_ASKED_WHO, false) }),
                DialogueOption("whodid", "Who would do such a thing?", optionIf = { p, _ -> getAttribute(p, ATTR_ASKED_WHO, false) }),
                DialogueOption("what", "What exactly is going on here?"),
                DialogueOption("back", "Can you take me back?"),
                DialogueOption("end", "Actually, I have to go.")
            )
        }
        label("who") {
            exec { p, _ -> setAttribute(p, ATTR_ASKED_WHO, true) }
            npc(ChatAnim.SAD, SUMMER_HEAD, "My name is Summer Bonde and I used to live here with my parents, Jennica and Erik, and the two farmhands, Jallek and Meranek. My mother died and the rest of us were murdered a long time ago – that's when we got stuck here.")
            player(ChatAnim.WORRIED, "That's horrible! You're just a little girl!")
            npc(ChatAnim.SAD, SUMMER_HEAD, "Yes, I had just turned six.")
            goto("main-menu")
        }
        label("whodid") {
            npc(ChatAnim.SAD, SUMMER_HEAD, "I don't know who they were – a group of men. My memories are little more than a chaotic mess and I can hardly remember it anymore. My existence now is far worse than anything they could have done...")
            goto("main-menu")
        }
        label("what") {
            npc(ChatAnim.SAD, SUMMER_HEAD, "Since we were murdered many hundreds of years ago, we have been stuck here with the Beast. As the world has decayed around us, our spirits have lived on in constant agony, as the Beast slowly sucks the power of life out of")
            npc(ChatAnim.SAD, SUMMER_HEAD, "us.")
            player(ChatAnim.WORRIED, "...I...I am speechless...")
            npc(ChatAnim.SAD, SUMMER_HEAD, "It refuses to let us go, and as we grow weaker, the pain only gets worse. The elders tell me it's growing stronger and stronger, and I fear the worst.")
            player(ChatAnim.ASKING, "There must be something you can do? You can't let this go on!")
            npc(ChatAnim.SAD, SUMMER_HEAD, "I know, that is why I brought you here. My family and I are far too weak to go against the Beast. But you, $n, you are still strong, you still have your soul intact! Please, can you help us?")
            options(
                DialogueOption("help", "Of course, I will help you."),
                DialogueOption("danger", "I'm sorry, but this sounds too dangerous.")
            )
        }
        label("danger") {
            npc(ChatAnim.SAD, SUMMER_HEAD, "Please, $n, you are our last hope. I can't take the pain anymore...")
            options(
                DialogueOption("help", "Fine, I will help."),
                DialogueOption("refuse", "No, I can't help.")
            )
        }
        label("refuse") { exec { p, _ -> setAttribute(p, ATTR_REFUSED, true) } }
        label("refused") {
            npc(ChatAnim.SAD, SUMMER_HEAD, "Have you come back to help, $n?")
            options(
                DialogueOption("help", "Yes, I have."),
                DialogueOption("leaving", "No, I'm leaving again."),
                DialogueOption("back", "Can you take me back?")
            )
        }
        label("leaving") { npc(ChatAnim.SAD, SUMMER_HEAD, "Oh...") }
        label("help") {
            exec { p, _ -> removeAttribute(p, ATTR_REFUSED) }
            npc(ChatAnim.HAPPY, SUMMER_HEAD, "Thank you so much.")
            player(ChatAnim.ASKING, "So what can I do?")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Many years ago, Jallek discovered a series of discs just outside the farm. He says that they can channel and concentrate the energy of newly summoned souls. He talked about how it could be used to imprison spirits in a")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "strong surge of energy, so maybe we can use it against the Beast?")
            player(ChatAnim.THINKING, "If it's true what you say – that the Beast has been living off of your souls for hundreds of years – then it can't require much in ways of feeding. I know a bit about spirits and summoning myself, and concentrated energy from a")
            player(ChatAnim.THINKING, "completely fresh soul should be overwhelming to it. If the discs function the way Jallek thinks they do, then it might work.")
            npc(ChatAnim.HAPPY, SUMMER_HEAD, "This is great! We must get to work, then.")
            player(ChatAnim.ASKING, "So, where are these discs?")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "They are hidden and asleep. We must first use the altar to awaken them.")
            player(ChatAnim.ASKING, "I see. Where can I find this altar?")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Follow me.")
            exec { p, _ ->
                SpiritOfSummer.setStage(p, HELPING)
                SpiritFarm.summerLeads(p)
            }
        }
        label("back") {
            npc(ChatAnim.WORRIED, SUMMER_HEAD, "Alright. Please don't be gone for long: we need your help.")
            exec { p, _ -> SpiritFarm.leave(p, SpiritRealm.REAL_FARM_ARRIVE) }
        }
        label("wake") {
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "You must wake the discs, $n.")
            options(
                DialogueOption("how", "How do I do that?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "Okay, I'll do that.")
            )
        }
        label("how") {
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Can't you feel its hunger? The altar must feed.")
            options(
                DialogueOption("eat", "Eh...what does an altar eat?"),
                DialogueOption("end", "Oh, okay.")
            )
        }
        label("eat") {
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "It eats the remains of those who have had the fortune to die...")
            player(ChatAnim.THINKING, "Hmm. Alright.")
        }
        label("fam-first") {
            exec { p, _ -> setAttribute(p, ATTR_DISC_TALK, true) }
            npc(ChatAnim.HAPPY, SUMMER_HEAD, "Well done, $n! The discs are awake now!")
            options(
                DialogueOption("fam-what", "What should I do now?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "I will see what I can do with them.")
            )
        }
        label("fam-what") {
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Jallek said that the discs need newly summoned souls to work. You must bring them what they need, $n, and use the energy on the Beast.")
            options(
                DialogueOption("souls", "I must bring them souls?"),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "I better get to work, then.")
            )
        }
        label("souls") {
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Yes, in order for you to use the discs' energy on the Beast, you must give up a spirit to them.")
            goto("souls-menu")
        }
        label("souls-menu") {
            options(
                DialogueOption("doubt", "That doesn't sound right.", spokenText = "That doesn't sound right. In order to help you free your souls, I must give up others?", optionIf = { p, _ -> !getAttribute(p, ATTR_DISC_DOUBT, false) }),
                DialogueOption("wont", "No, I won't do it.", optionIf = { p, _ -> getAttribute(p, ATTR_DISC_DOUBT, false) }),
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("ok", "Okay, I will do it.")
            )
        }
        label("doubt") {
            exec { p, _ -> setAttribute(p, ATTR_DISC_DOUBT, true) }
            npc(ChatAnim.SAD, SUMMER_HEAD, "The discs only need to borrow their energy to work. Please, $n, you must do this. We're so close...so close to finally being rid of the pain...")
            goto("souls-menu")
        }
        label("wont") {
            exec { p, _ -> setAttribute(p, ATTR_DISC_REFUSED, true) }
            npc(ChatAnim.SAD, SUMMER_HEAD, "Then all hope is lost...")
        }
        label("ok") { exec { p, _ -> removeAttribute(p, ATTR_DISC_REFUSED) } }
        label("fam-refused") {
            npc(ChatAnim.SAD, SUMMER_HEAD, "Have you come back to help us, $n? Please, tell me that you have.")
            options(
                DialogueOption("yes", "Yes, I have."),
                DialogueOption("no", "No, I haven't."),
                DialogueOption("back", "Can you take me back, please?")
            )
        }
        label("yes") {
            exec { p, _ -> removeAttribute(p, ATTR_DISC_REFUSED) }
            npc(ChatAnim.HAPPY, SUMMER_HEAD, "Oh, thank you so much!")
            npc(ChatAnim.ASKING, SUMMER_HEAD, "Have you tried activating the discs yet?")
            player(ChatAnim.ASKING, "What was it I had to do again?")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "The discs need newly summoned souls, so you must bring them what they want and give it up to them so that they can harness the energy. This is the energy that the disc will use against the Beast.")
            goto("understand")
        }
        label("no") { npc(ChatAnim.SAD, SUMMER_HEAD, "Oh, okay.") }
        label("fam-again") {
            npc(ChatAnim.ASKING, SUMMER_HEAD, "Have you tried activating the discs yet?")
            player(ChatAnim.ASKING, "What was it I had to do again?")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "The discs need newly summoned souls, so you must bring them what they want and give it to them so that they can harness the energy. This is the energy that the disc will use against the Beast.")
            goto("understand")
        }
        label("understand") {
            options(
                DialogueOption("back", "Can you take me back, please?"),
                DialogueOption("end", "Okay, I think I understand."),
                title = "Select an option"
            )
        }
        label("elders") { npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "I think the elders want to talk to you, $n.") }
        label("ring") { exec { p, _ -> runTask(p, 1) { openDialogue(p, EndingDialogue(null), SpiritFarm.current(p)?.summer ?: return@runTask) } } }
    }
}

/**
 * The end: any of the three elders ([elder], the one spoken to), their quarrel with Summer, and Summer's ring. With
 * [elder] null it starts where the elders have gone ("The-elders-disappear").
 */
class EndingDialogue(private val elder: Int?) : DialogueLabeller() {
    override fun addConversation() {
        val n = SpiritOfSummer.name(player!!)
        val first = elder ?: NPCs.ERIK_BONDE_7989
        val second = if (first == NPCs.MERANEK_THANATOS_7993) NPCs.ERIK_BONDE_7989 else NPCs.MERANEK_THANATOS_7993
        val erik = NPCs.ERIK_BONDE_7989
        val jallek = NPCs.JALLEK_LENKIN_7991
        val meranek = NPCs.MERANEK_THANATOS_7993
        exec { p, _ -> loadLabel(p, if (elder == null) "ring" else "elders") }
        label("elders") {
            player(ChatAnim.HAPPY, "Well, that takes care of that little problem.")
            exec { p, _ -> if (ghostspeak(p)) loadLabel(p, "we") }
            npc(ChatAnim.NEUTRAL, first, "...Woo...")
            goto("we")
        }
        label("we") {
            npc(ChatAnim.NEUTRAL, first, "...We...")
            npc(ChatAnim.NEUTRAL, second, "We... thank you... brave adventurer. You... have lifted a burden. For now.")
            player(ChatAnim.ASKING, "For now? What do you mean? He looks pretty trapped. And you can talk – that's got to be a good sign.")
            npc(ChatAnim.NEUTRAL, jallek, "Unfortunately, things are not... that simple. Yes, we are strengthened, but your foolhardy desire to help a young girl could well have... unforeseen consequences.")
            npc(ChatAnim.NEUTRAL, erik, "You see, the Beast has fed on our souls for hundreds of years... but our spirits were not strong...not like yours. The Beast could survive, but it took all this time for it to grow so powerful.")
            npc(ChatAnim.NEUTRAL, meranek, "Your presence here can only feed it. The Beast will rapidly become more powerful with every moment you stay here. We are grateful to you for your efforts, but your presence is endangering us all.")
            player(ChatAnim.SAD, "I...I...was trying to help.")
            npc(ChatAnim.NEUTRAL, jallek, "We understand...but please, if only for Summer's sake, leave this place. We already live in constant agony and now it will only get worse.")
            exec { p, _ -> SpiritFarm.summerAppears(p) }
            player(ChatAnim.SAD, "Oh, Summer, I'm sorry. I did all I could, but seem to have only made things worse.")
            npc(ChatAnim.ANGRY, SUMMER_HEAD, "Don't listen to them, $n, you have strengthened our souls – the Beast may grow even more powerful, but so have we. It is better for us to fight it and lose than to exist in this realm forever.")
            npc(ChatAnim.NEUTRAL, erik, "Summer, I know you had good intentions but this really didn't do us any good. Our souls may be stronger for now, but only for as long as the Beast is trapped here. There is nothing we can do to it now and it will get loose-")
            npc(ChatAnim.ANGRY, SUMMER_HEAD, "But at least we have tried! Unlike you, $n did not accept our situation, but tried to do something about it!")
            npc(ChatAnim.NEUTRAL, erik, "We have tried in the past and we have failed. You know this as well as we do. We had to remain patient and wait for an opportu-")
            npc(ChatAnim.ANGRY, SUMMER_HEAD, "We have waited for hundreds of years! We can't go on like this!")
            npc(ChatAnim.SAD, erik, "I'm sorry, dear, but we are too weak against the Beast. We can't do anything but wait, lest our situation becomes even more unbearable.")
            npc(ChatAnim.NEUTRAL, jallek, "Your father is right, Summer. We may have waited for hundreds of years, but only so that we could avoid another failure. A failure like this.")
            npc(ChatAnim.ANGRY, SUMMER_HEAD, "You weren't always like this, Jallek! You also wanted to fight it!")
            npc(ChatAnim.NEUTRAL, jallek, "That is true. But we have tried before and failed. I have realised that we must be patient if we ever want to leave this place.")
            npc(ChatAnim.ASKING, SUMMER_HEAD, "But we are stronger now, maybe strong enough to take it on!")
            npc(ChatAnim.NEUTRAL, jallek, "Only for as long as the Beast is trapped. As soon as it gets loose, it will start draining us yet again. And since it's now even more powerful, our torment will only be worse.")
            npc(ChatAnim.ANGRY, SUMMER_HEAD, "Argh! Why can't you understand that we must do something?")
            npc(ChatAnim.SAD, erik, "Summer, please. What is done is done, and we will have to endure the consequences. But $n must still leave, or it will become worse.")
            npc(ChatAnim.NEUTRAL, jallek, "Yes. $n, we do appreciate that you have tried to help us, but sadly, it was in vain. You must leave now.")
            exec { p, _ -> SpiritFarm.eldersLeave(p) }
            goto("ring")
        }
        label("ring") {
            player(ChatAnim.SAD, "I am so sorry, Summer. I had no idea I would only make things worse.")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "No, $n, don't listen to them. They should not accept the agony they're in. You did better than they ever could have.")
            player(ChatAnim.SAD, "I still feel bad, though. Is there anything I can do to make things better for you and your family?")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Not right now, but I am sure we will need your bravery again.")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Here, take this ring. It once belonged to my mother, Jennica, but, since my death, it has gained a special connection with this realm. When I brought you with me, we passed through a portal connecting the realms. By")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "operating this ring, you can use these portals without my help. It will only work where the connection is already very strong, though. While wearing it, you will also gain a closer connection to spirits in general, and you will find that the")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "revenants who haunt these lands will be a bit more generous in what they leave behind.")
            exec { p, _ -> loadLabel(p, if (freeSlots(p) > 0) "give" else "full") }
        }
        label("full") {
            player(ChatAnim.HALF_GUILTY, "I'm sorry, I don't have any space to carry that.")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "Don't worry. You come back and see me when you have space.")
            npc(ChatAnim.NEUTRAL, SUMMER_HEAD, "It's not like I'm going anywhere.")
        }
        label("give") {
            player(ChatAnim.HAPPY, "Thank-")
            exec { p, _ -> SpiritFarm.beastBreaksFree(p) }
            npc(ChatAnim.WORRIED, SUMMER_HEAD, "Oh no...")
            player(ChatAnim.WORRIED, "What is it, Summer? What is going on?")
            npc(ChatAnim.WORRIED, SUMMER_HEAD, "$n, you must...")
            exec { p, _ ->
                if (SpiritOfSummer.stage(p) == ELDERS_GONE && addItem(p, Items.JENNICAS_RING_13566)) SpiritFarm.finale(p)
            }
        }
    }
}
