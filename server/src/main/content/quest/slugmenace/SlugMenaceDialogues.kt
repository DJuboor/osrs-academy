package content.quest.slugmenace

import content.data.Quests
import content.area.falador.SirTiffyCashienAfterRecruitmentDriveQuestDialogueFile
import content.quest.seaslug.SeaSlugListeners
import content.quest.slugmenace.SlugMenace.Companion.COMMORB
import content.quest.slugmenace.SlugMenace.Companion.COMMORB_V2
import content.quest.slugmenace.SlugMenace.Companion.DEAD_SLUG
import content.quest.slugmenace.SlugMenace.Companion.DOOR_SCANNED
import content.quest.slugmenace.SlugMenace.Companion.FIND_PAGES
import content.quest.slugmenace.SlugMenace.Companion.FRAGMENTS
import content.quest.slugmenace.SlugMenace.Companion.HAVE_GLUE
import content.quest.slugmenace.SlugMenace.Companion.HOBB
import content.quest.slugmenace.SlugMenace.Companion.MALEDICT_TAKEN
import content.quest.slugmenace.SlugMenace.Companion.MALEDICT_FAMILY
import content.quest.slugmenace.SlugMenace.Companion.MET_ONIALL
import content.quest.slugmenace.SlugMenace.Companion.MOTHER_MALLUM
import content.quest.slugmenace.SlugMenace.Companion.NEED_GLUE
import content.quest.slugmenace.SlugMenace.Companion.ONIALL_TAKEN
import content.quest.slugmenace.SlugMenace.Companion.PAGE_1
import content.quest.slugmenace.SlugMenace.Companion.PAGE_2
import content.quest.slugmenace.SlugMenace.Companion.PRINCE_DEAD
import content.quest.slugmenace.SlugMenace.Companion.SAVANT
import content.quest.slugmenace.SlugMenace.Companion.SAVANT_MALLUM
import content.quest.slugmenace.SlugMenace.Companion.SEARCH_SHRINE
import content.quest.slugmenace.SlugMenace.Companion.SLUG_GLUE
import content.quest.slugmenace.SlugMenace.Companion.STARTED
import content.quest.slugmenace.SlugMenace.Companion.TOLD_ONIALL
import content.quest.slugmenace.SlugMenace.Companion.TRANSCRIPTION
import content.quest.slugmenace.SlugMenace.Companion.TRANSLATED
import content.quest.slugmenace.SlugMenace.Companion.VB_HAVESLUG
import content.quest.slugmenace.SlugMenace.Companion.VB_SAVANT_GOTINFO
import content.quest.slugmenace.SlugMenace.Companion.VB_SCAN_MAYOR
import content.quest.slugmenace.SlugMenace.Companion.VB_TORN_PAGES
import content.quest.slugmenace.SlugMenace.Companion.VB_TRACK_HOBB
import content.quest.slugmenace.SlugMenace.Companion.VB_TRACK_HOLGART
import content.quest.slugmenace.SlugMenace.Companion.VB_TRACK_MALEDICT
import content.quest.slugmenace.SlugMenace.Companion.allTracks
import content.quest.slugmenace.SlugMenace.Companion.ownsOrb
import content.quest.slugmenace.SlugMenace.Companion.setStage
import content.quest.slugmenace.SlugMenace.Companion.setVb
import content.quest.slugmenace.SlugMenace.Companion.stage
import content.quest.slugmenace.SlugMenace.Companion.vb
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.requirement.QuestRequirements
import core.tools.RandomFunction

/**
 * Every conversation of The Slug Menace, word for word from the OSRS transcript. [forNpc] picks the one an NPC has
 * for the player's stage, or null to leave the NPC's older dialogue plugin to answer.
 */
object SlugMenaceDialogues {
    fun forNpc(player: Player, npc: NPC): DialogueLabeller? {
        val stage = stage(player)
        val active = stage in STARTED until SlugMenace.COMPLETE
        return when (npc.getShownNPC(player).id) { // Jeb the boatman is a nameless base shown as 4896
            SlugMenace.TIFFY -> when {
                active -> TiffyDialogue()
                stage == 0 && isQuestComplete(player, Quests.RECRUITMENT_DRIVE) && hasRequirement(player, Quests.WANTED, false) -> TiffyDialogue()
                else -> null
            }
            SlugMenace.ONIALL -> if (active) ONiallDialogue() else null
            SlugMenace.HOBB -> if (stage == MET_ONIALL) HobbDialogue() else null
            SlugMenace.MALEDICT -> if (stage in MET_ONIALL until SlugMenace.COMPLETE) MaledictDialogue() else null
            SlugMenace.HOLGART -> if (stage in MET_ONIALL until SlugMenace.COMPLETE) HolgartSlugDialogue() else null
            SlugMenace.JEB -> JebSlugDialogue()
            SlugMenace.BAILEY -> if (stage in MET_ONIALL until SlugMenace.COMPLETE && vb(player, VB_TRACK_HOLGART) == 1) BaileySlugDialogue() else null
            SlugMenace.LOVECRAFT -> if (stage == FIND_PAGES && getAttribute(player, SlugMenace.ATTR_DESK, false) && !getAttribute(player, SlugMenace.ATTR_LOVECRAFT, false)) LovecraftSlugDialogue() else null
            SlugMenace.JORRAL -> if (stage == DOOR_SCANNED && vb(player, VB_HAVESLUG) == 1) JorralSlugDialogue() else null
            in SlugMenace.VILLAGERS -> if (active) VillagerSlugDialogue(false) else null
            in SlugMenace.TAKEN_VILLAGERS -> if (stage >= STARTED) VillagerSlugDialogue(true) else null
            else -> null
        }
    }

    /** The CommOrb's voice, with no NPC to stand beside. */
    fun savant(player: Player, kind: String) = openDialogue(player, SavantDialogue(kind), NPC(SAVANT))

    fun meetsRequirements(player: Player) = QuestRequirements.SLUG_MENACE.requirements.all { it.evaluate(player).first }

    /** A lost Commorb v2: Sir Tiffy and the Colonel both hand out another. */
    fun replaceOrb(player: Player): Boolean {
        if (freeSlots(player) == 0) return false
        addItem(player, COMMORB_V2)
        return true
    }
}

class TiffyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            loadLabel(player, if (stage in STARTED until PRINCE_DEAD && !ownsOrb(player)) "lost" else "greet")
        }

        label("lost")
            player(ChatAnim.HALF_GUILTY, "Hey Tiffy, I lost my CommOrb...")
            exec { player, _ -> loadLabel(player, if (SlugMenaceDialogues.replaceOrb(player)) "lost_given" else "lost_full") }
        label("lost_full")
            npc("Free up some inventory space first, what?")
            goto("greet")
        label("lost_given")
            npc("Very careless of you, what? Here, take another, but be careful of this one!")
            goto("greet")

        label("greet")
            npc(ChatAnim.HAPPY, "Jolly good show on getting into the White Knights, what?")
            exec { player, _ -> if (stage(player) == 0 && !SlugMenaceDialogues.meetsRequirements(player)) loadLabel(player, "greet_bean") }
            npc(ChatAnim.HAPPY, "Now how can I help you young @g[fellow,mistress]?")
            goto("menu")
        label("greet_bean")
            npc(ChatAnim.HAPPY, "Now how can I help you old @g[boy,gal]?")
            goto("menu")

        label("menu")
            options(
                DialogueOption("jobs", "Do you have any jobs for me yet?", spokenText = "Okay... So when can I start doing missions for the Temple Knights, and get some better Temple Knight armour and weapons and stuff?", optionIf = { p, _ -> stage(p) == 0 }),
                DialogueOption("report", "Slug Menace.", skipPlayer = true, optionIf = { p, _ -> stage(p) > 0 }),
                DialogueOption("other", "Something else.", skipPlayer = true)
            )

        label("other")
            open(player!!, SirTiffyCashienAfterRecruitmentDriveQuestDialogueFile(), npc!!)

        label("jobs")
            exec { player, _ -> if (!SlugMenaceDialogues.meetsRequirements(player)) loadLabel(player, "not_ready") }
            npc("Well, now that you are a White Knight we can process your application form correctly.")
            player(ChatAnim.ASKING, "And how long will that take?")
            npc(ChatAnim.HAPPY, "Already done, old bean! The scales of justice never sleep.")
            player(ChatAnim.THINKING, "Uh, right.")
            npc("So then, dear @g[boy,gal]; with that in mind, we have a mission for you.")
            player(ChatAnim.HAPPY, "Really? Great! Am I to be flung to some far off and exotic land to defeat some evil genius?")
            npc(ChatAnim.THINKING, "What? Ah, no actually. We're sending you to Ardougne.")
            player(ChatAnim.ASKING, "Ardougne?")
            npc(ChatAnim.THINKING, "Hmm, what's happening in Ardougne?")
            player(ChatAnim.ANNOYED, "I don't know, you were about to tell me.")
            npc("No, no, no, nothing happening in Ardougne. However, there is something going on in Witchaven to the south-east of Ardougne.")
            options(
                DialogueOption("start", "Yes.", spokenText = "Are you sure? I mean, you're not a little... senile, maybe?"),
                DialogueOption("decline", "No.", spokenText = "Sorry, but I'm not interested."),
                title = "Start The Slug Menace quest?"
            )
        label("not_ready")
            npc("Well, I may have a mission for you, but it seems you are not quite ready for it yet.")
            line("You do not meet all of the requirements to start The Slug Menace quest.")
        label("decline")
            npc("As you wish, old bean. Do let me know if you reconsider.")

        label("start")
            npc(ChatAnim.LAUGH, "Haw, Haw, Haw, very funny old bean. I need you to report to Col O'Niall in Witchaven. He's a retired Temple Knight, but his clearance is still active. He will be able to fill you in.")
            exec { player, _ -> startQuest(player, Quests.THE_SLUG_MENACE) }
            npc("Remember to use the Temple Knight code phrase: 'In Falador, the geese fly backwards on Tuesdays'.")
            player(ChatAnim.SUSPICIOUS, "You know, I'm still not sure this isn't some giant wind up.")
            npc("Nonsense, my @g[man,gal], we take our work very seriously. The fate of the world rests in our hands, don't you know.")
            exec { player, _ ->
                when {
                    removeItem(player, COMMORB) -> { addItem(player, COMMORB_V2); loadLabel(player, "update_orb") }
                    inInventory(player, COMMORB_V2) -> loadLabel(player, "update_orb")
                    else -> loadLabel(player, "no_orb")
                }
            }
        label("no_orb")
            npc("Hmm, you'll need to get your CommOrb before I send you off old bean.")
            goto("anything")
        label("update_orb")
            npc("Oh, before you go, I just need to update your CommOrb with the new mission parameters.")
            goto("anything")
        label("anything")
            npc("Now, is there anything else I can do for you?")
            goto("other")

        label("report")
            exec { player, _ -> if (stage(player) >= PRINCE_DEAD) loadLabel(player, "report_done") }
            player("Hey, Sir Tiffy.")
            npc("Greetings, @name. Anything to report?")
            player("Not yet, sir, but I'm working on it.")
            npc(ChatAnim.HAPPY, "Good show! That's the spirit.")
        label("report_done")
            npc("Greetings, @name. Anything to report?")
            player(ChatAnim.PANICKED, "Sir Tiffy, it's all gone horribly wrong!")
            npc("Nonsense, @g[old bean,dear gal], it can't be as bad as all that.")
            npc("Why don't you relax a little and tell Sir Tiffy what's wrong, hmm?")
            player(ChatAnim.WORRIED, "The town of Witchaven has been overrun by mind controlling sea slugs!")
            npc(ChatAnim.THINKING, "Hmm, go on.")
            player(ChatAnim.WORRIED, "Well, the Mayor of the town was first, then brother Maledict, and finally Colonel O'Niall.")
            npc(ChatAnim.SAD, "Oh dear, that is a shame. Please go on.")
            player(ChatAnim.HALF_GUILTY, "Well, they tricked me into opening the prison that kept their Queen imprisoned.")
            npc(ChatAnim.WORRIED, "Ahh, the Mother Mallum. Dear-oh-dear, this isn't good news at all.")
            player("Well, it isn't all bad. I did manage to kill the Prince.")
            npc(ChatAnim.HAPPY, "Excellent! That should delay her plans somewhat. If she follows the same pattern as last time, the important figures of Gielinor will be her next targets.")
            player(ChatAnim.ANGRY, "That cannot be allowed to happen! What can we do about it?")
            npc(ChatAnim.THINKING, "I think we are going to have to increase our surveillance somewhat.")
            npc("Seeing as you already have a familiarity with the sea slugs, I am going to place you personally in charge of this mission.")
            player("If you think I'm ready for it, Sir Tiffy.")
            npc(ChatAnim.HAPPY, "Of course you are, @g[old boy,my gal]. Now you will need access to some of the more restricted resources of the Temple Knights.")
            npc(ChatAnim.HAPPY, "So, with immediate effect, I am promoting you within the Temple Knights. Congratulations!")
            npc(ChatAnim.SAD, "I only wish it were under better circumstances.")
            player(ChatAnim.AMAZED, "Wow! I am honoured.")
            npc(ChatAnim.HAPPY, "Tish, pashaw and nonsense. It's about time you were rewarded for your work.")
            npc("Now, with this promotion comes some new responsibilities. In due time you will have access to the Temple Knight headquarters, but for now we need to collate our", "information and plan ahead.")
            npc("Report back to me in a little while and I'll have some new tasks for you.")
            player("Yes sir, I'll keep my eyes open for any signs of sea slug infiltration.")
            npc("@g[Good stuff, old boy,Good lass]. Oh and Colonel O'Niall has been placed on our disavowed list. He should be considered extremely dangerous and is to be killed on sight.")
            player("Right, no problem. Well, I'll see you soon.")
            npc(ChatAnim.HAPPY, "Ta ta, old bean.")
            exec { player, _ -> finishQuest(player, Quests.THE_SLUG_MENACE) }
    }
}

class ONiallDialogue : DialogueLabeller() {
    private val menu = arrayOf(
        DialogueOption("mission", "What's the mission?"),
        DialogueOption("witchaven", "Tell me about Witchaven."),
        DialogueOption("people", "Who are the important people in Witchaven?"),
        DialogueOption("enough", "That's enough for now.")
    )

    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            loadLabel(player, when {
                stage in MET_ONIALL until FIND_PAGES && !ownsOrb(player) -> "lost"
                stage == STARTED -> "first"
                stage == MET_ONIALL && allTracks(player) -> "learned"
                stage == MET_ONIALL && vb(player, SlugMenace.VB_ALL_TRACKS) != 0 -> "partial"
                stage == TRANSLATED || stage == SAVANT_MALLUM -> "mallum"
                stage == FIND_PAGES && vb(player, VB_TORN_PAGES) == 0 -> "taken"
                stage >= FIND_PAGES -> "taken_after"
                else -> "again"
            })
        }

        label("lost")
            player(ChatAnim.HALF_GUILTY, "Um Colonel, I lost my CommOrb...")
            exec { player, _ -> if (!SlugMenaceDialogues.replaceOrb(player)) sendMessage(player, "You do not have enough space in your inventory.") }
            npc("Very careless of you, what? Here, take another, but be careful with this one!")
            goto("menu")

        label("first")
            player(ChatAnim.ASKING, "Excuse me sir, would you be Col. O'Niall?")
            npc(ChatAnim.SUSPICIOUS, "I might. Who's asking?")
            player("@name, sir. Sir Tiffy Cashien sent me.")
            npc(ChatAnim.SUSPICIOUS, "And?")
            player(ChatAnim.HALF_GUILTY, "Umm... In Falador the geese fly backwards on Tuesdays?")
            npc(ChatAnim.AMAZED, "What? Are you mad @g[boy,girl]?")
            player(ChatAnim.HALF_GUILTY, "Uhh. I thought it was a Temple Knight, secret code phrase.")
            npc(ChatAnim.ANNOYED, "I see Sir Tiffy still has his fun with the Initiates. Sigh, I asked for a Knight and I get a whelp.")
            player(ChatAnim.ANGRY, "Whelp? I am a full member of the Temple Knights, sir!")
            npc(ChatAnim.ANNOYED, "Like I said, a whelp. And don't 'Sir' me @g[boy,girl], I work for a living.")
            player("Right sir, I mean Colonel.")
            npc("Jake will do fine @g[boy,girl].")
            exec { player, _ -> setStage(player, MET_ONIALL) }
            npc("Now what do you want to know.")
            goto("menu")

        label("again")
            npc("Anything new to report?")
            player("Not yet, but I was wondering if I could ask you some more questions?")
            goto("menu")

        label("partial")
            player("Excuse me Col. O'Niall. I need some more information.")
            npc("What do you want to know?")
            goto("menu")

        label("learned")
            npc(ChatAnim.ASKING, "So @g[boy,girl], what have you learned?")
            player(ChatAnim.WORRIED, "Something is definitely very wrong here.")
            player("Mayor Hobb has confiscated Holgart's boat and given it to someone else.")
            player(ChatAnim.SUSPICIOUS, "As well as this, there's something very... fishy about him.")
            npc(ChatAnim.THINKING, "Hmm, fishy you say. Anything else?")
            player("Yes, Brother Maledict is worried that his congregation is being led astray.")
            npc(ChatAnim.ASKING, "Did he say anything more?")
            player("The shrine to the west of the village has been consecrated to Saradomin for centuries.")
            player("However, last time he was there, there was a very definite unpleasant feeling in the air.")
            npc("Sounds like this shrine needs a thorough investigation.")
            exec { player, _ -> setStage(player, SEARCH_SHRINE) }
            npc("I recommend taking a good look down there - see if anything is amiss.")
            player("I was thinking the same thing. I'll get right on it.")
            npc("Anything else I can do for you?")
            goto("menu")

        label("menu")
            options(*menu)

        label("mission")
            npc("Well, I started to notice something about three weeks ago.")
            npc("The Mayor called a meeting of the town council. Nothing too strange about that, in and of itself.")
            npc("He was acting a bit strange, like he'd taken a blow to the head or something. At the end of the meeting he announces that he's going to be renovating the shrine just west of the town.")
            npc("Now, I thought that was a bit off since he's about as religious as a dead dog on a termite mound.")
            player(ChatAnim.DISGUSTED, "Eeew!")
            npc(ChatAnim.ANNOYED, "Quiet down, I'm talking here.")
            npc("I could have let that slip, save for the things he's been bringing in.")
            player(ChatAnim.ASKING, "What, like surface to air ballistas, intercontinental exploding fireballs and quasi-futuristic henchman uniforms?")
            player(ChatAnim.ASKING, "The essential tools for world domination?")
            npc(ChatAnim.ANNOYED, "No, mining equipment.")
            player(ChatAnim.THINKING, "That doesn't sound very evil?")
            npc("As well as the mining equipment, he's been bringing in rune essence in large quantities.")
            npc("Far beyond what's needed for a small village such as this.")
            player(ChatAnim.THINKING, "Okay, that sounds suspicious. I'll look into it.")
            player(ChatAnim.ASKING, "Anything else?")
            npc("Yes, some of the villagers have been disappearing overnight and reappearing the next day in a dazed and confused state.")
            player(ChatAnim.ASKING, "Are you sure they're not just getting drunk?")
            npc("They could be I suppose, but I'd rather you made sure.")
            player("Sure thing.")
            npc("Anything else you need to know?")
            goto("menu")

        label("witchaven")
            npc("Well, what's to say. This place is falling apart.")
            player("I noticed it's a bit run down.")
            npc(ChatAnim.ANNOYED, "Run down? Hah! This place used to be a bustling hive of industry.")
            player(ChatAnim.ASKING, "What happened to it?")
            npc(ChatAnim.ANGRY, "The Fishing Platform happened to it.")
            npc("When you introduce a large scale operation like the Fishing Platform, it takes away the business from the little guy.")
            npc(ChatAnim.SAD, "Almost overnight Witchaven became a ghost town.")
            player("That's very sad. However, you can't stand in the way of progress.")
            npc(ChatAnim.ANGRY, "I'm going to pretend you didn't say that @g[boy,girl].")
            npc("Remember, bigger is not always better.")
            goto("menu")

        label("people")
            npc(ChatAnim.THINKING, "Hmm. There are only three people I recommend speaking to.")
            player(ChatAnim.ASKING, "Right, who would that be?")
            npc("Firstly go speak to Mayor Hobb. He was the first to be acting strangely.")
            npc("As well as that, he isn't looking too healthy.")
            player("Speak to the Mayor, check.")
            npc("Next, speak to Brother Maledict at the church.")
            npc("He speaks to a lot of the villagers and has a good feel for what's going on in town.")
            player("Brother Maledict, right.")
            npc("Finally, speak to Holgart the fisherman. I haven't seen him sailing in a while. That is definitely a bit off.")
            player("Holgart, oh yes I've spoken to him before.")
            npc("That covers about everyone, but don't just limit yourself to those three. Others may have some insight into what's been happening.")
            player("Will do Col. O'Niall. Thanks for the advice.")
            goto("menu")

        label("enough")
            npc("Stay sharp @g[boy,girl].")

        label("mallum")
            player(ChatAnim.WORRIED, "Col. O'Niall, this is worse than we thought.")
            npc("I doubt that, but go on.")
            player(ChatAnim.WORRIED, "There is something trapped under the town of Witchaven.")
            player(ChatAnim.WORRIED, "Something the Temple Knights fought in ages past.")
            player(ChatAnim.WORRIED, "Something ancient and very, very evil.")
            npc("That's an awful big something @g[boy,girl].")
            npc(ChatAnim.ASKING, "Care to be more specific?")
            player("It's called the Mother Mallum and may have some connection to the sea slugs.")
            npc(ChatAnim.THINKING, "Hmm, it can't be a coincidence that the Mayor is 'renovating' the shrine. He must be preparing to break the Mother Mallum free.")
            exec { player, _ -> setStage(player, TOLD_ONIALL) }
            player(ChatAnim.ASKING, "I agree, but what can we do about it?")
            npc(ChatAnim.THINKING, "Hmm, it might be worth speaking to that priest of Saradomin.")
            npc("See if he's got any more light to shed on this.")
            player(ChatAnim.HAPPY, "Of course! The temple of Saradomin has had a shrine here for centuries. I'll get right on it.")
            player("That's enough for now.")
            npc("Stay sharp @g[boy,girl].")

        label("taken")
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "@name, there you are.")
            player("Jake, I hope you can help me out here.")
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "Perhaps. What is it that you need?")
            player(ChatAnim.WORRIED, "Well I... Hang on a moment, you're looking a bit sickly.")
            player(ChatAnim.SAD, "Oh no. They got to you too, didn't they?")
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "Are you sure this is not some elaborate deception on my part, to fool them?")
            player(ChatAnim.SUSPICIOUS, "Well, I don't know, but how can I trust you?")
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "Because you seek the last page of Maledict's holy book. It is right here for you.")
            player(ChatAnim.SUSPICIOUS, "That seems a tad convenient.")
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "Perhaps, but at the end of the day it is what you need. Do you want it or not?")
            player(ChatAnim.HALF_WORRIED, "I'm not so sure that this is a good idea, but yes, I'll take it.")
            exec { player, _ ->
                if (freeSlots(player) < 3) loadLabel(player, "taken_full")
                else { for (f in FRAGMENTS) addItem(player, f); setVb(player, VB_TORN_PAGES, 1) }
            }
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "It has been torn into three pieces. You will need to stick them back together before you can use them.")
            player(ChatAnim.ANNOYED, "Great, another complication I didn't need. I wonder if swamp paste will do the trick?")
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "Don't mention it.")
        label("taken_full")
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "Well, you'll need to free up space for three items in your backpack first.")
            player("Right, I'll do that now.")

        label("taken_after")
            exec { player, _ ->
                // the torn page lost before it was mended: he hands over another copy of the three fragments
                if (stage(player) in FIND_PAGES..HAVE_GLUE && vb(player, SlugMenace.VB_FIXED_PAGE) == 0 &&
                    FRAGMENTS.none { hasAnItem(player, it, true).exists() } && freeSlots(player) >= 3) {
                    for (f in FRAGMENTS) addItem(player, f)
                }
            }
            npc(ChatAnim.NEUTRAL, ONIALL_TAKEN, "Stay sharp @g[boy,girl].")
    }
}

class HobbDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (vb(player, VB_TRACK_HOBB) == 1) "again" else "first") }

        label("first")
            npc("Well hello there; welcome to our little village. Pray, stay a while.")
            player(ChatAnim.ASKING, "Good day to you. Would you be the Mayor?")
            npc("Indeed. Mayor Eustace Hobb, in fact. Do you like our home?")
            player(ChatAnim.THINKING, "It's certainly very quiet.")
            npc("Yes, quiet and undisturbed. Just how we like it.")
            npc(ChatAnim.ASKING, "Tell me, what brings you to Witchaven?")
            options(
                DialogueOption("relax", "I'm here to relax."),
                DialogueOption("relax", "I'm just looking around."),
                DialogueOption("relax", "I'm here to fish.")
            )
        label("relax")
            npc("That's good, yes, that's good. Witchaven is a nice quiet village - very relaxing, good fishing.")
            player(ChatAnim.ASKING, "Are you alright? You seem a little, hazy.")
            npc("It's nothing, I'm just a little tired at the moment. So much work, so much to do.")
            player(ChatAnim.ASKING, "Really, what are you working on?")
            npc("To the West, the shrine needs... work, yes work. Things must be made better.")
            player(ChatAnim.HALF_GUILTY, "Well, um. Yes. Indeed. I'm sure Saradomin would be pleased.")
            npc(ChatAnim.SUSPICIOUS, "Saradomin... Why are you really here?")
            player("Like I said, I'm here to...")
            npc(ChatAnim.SUSPICIOUS, "Are you sure that's the only reason you are here, @name?")
            player(ChatAnim.HALF_GUILTY, "Well, I'm also here to visit a friend, Jake O'Niall.")
            exec { player, _ -> SlugMenace.track(player, VB_TRACK_HOBB); if (vb(player, VB_SCAN_MAYOR) == 0) setVb(player, VB_SCAN_MAYOR, 1) }
            npc("Ahh, then this all makes sense. Yes, this is very good.")
            player(ChatAnim.SUSPICIOUS, "Err, how did you know my name?")
            npc("You told me when you came in.")
            player(ChatAnim.SUSPICIOUS, "No, no I didn't.")
            npc("It does not matter. One of my... villagers, must have mentioned that you are here.")
            npc("Is there anything else you need to know?")
            goto("menu")

        label("again")
            npc("Hello again, @name.")
            npc("Is there anything else you need to know?")
            goto("menu")

        label("menu")
            options(
                DialogueOption("about", "What can you tell me about Witchaven?"),
                DialogueOption("shrine", "What improvements are you making to the shrine?"),
                DialogueOption("ill", "Do you know you look very ill?"),
                DialogueOption("bye", "Nothing at the moment thanks.")
            )
        label("about")
            npc(ChatAnim.SAD, "The land has seen much sorrow, much loss.")
            player(ChatAnim.ASKING, "Are you talking about the Fishing Platform?")
            npc("Fishing Platform? Oh yes, that. No. The platform will do much for this place.")
            npc("The platform heralds a new beginning for Witchaven, undreamed of by those who built it.")
            player(ChatAnim.ASKING, "I thought it took away all the trade?")
            npc("This is true, but it has brought us so much more in return, so much more.")
            player(ChatAnim.THINKING, "Hmm, and I thought the village hated the Fishing Platform.")
            npc("It was... a necessary step.")
            npc("Is there anything else you need to know?")
            goto("menu")
        label("shrine")
            npc("Ahh, the shrine - the future, our destiny, our heritage.")
            player(ChatAnim.ASKING, "How so?")
            npc("That which the shrine holds can unlock a new path for all the village of Witchaven. And in time the whole of Gielinor.")
            player(ChatAnim.AMAZED, "Wow, the whole of Gielinor? I thought it was just some old shrine to Saradomin.")
            npc("The history of that shrine should not be overlooked. It is ancient beyond your knowledge and much that shaped our history is contained within its walls.")
            player("Sounds like a very interesting place. I may have to take a look.")
            npc("There is much to be done before it is opened.")
            player(ChatAnim.ASKING, "So it's not completed yet?")
            npc("When you are ready, it may be that you will be unable to keep yourself away.")
            player(ChatAnim.SUSPICIOUS, "You know, you really are a strange person.")
            npc("Is there anything else you need to know?")
            goto("menu")
        label("ill")
            npc("Ill? No, merely tired.")
            player(ChatAnim.WORRIED, "But you've turned a slightly sickly colour.")
            npc("A touch of food poisoning perhaps.")
            npc("This has been known to turn the face and give the impression of severe illness.")
            player(ChatAnim.SUSPICIOUS, "I've seen food poisoning. People normally don't look like... that.")
            npc("Time is all that is needed. Yes, time to... get better.")
            player("Well, I hope you get better soon.")
            npc("Soon, all will be well again. Have no fear.")
            npc("Is there anything else you need to know?")
            goto("menu")
        label("bye")
            npc("Then please feel free to stay in our village a while longer. Farewell.")
    }
}

class MaledictDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            loadLabel(player, when {
                stage == TOLD_ONIALL -> "possess"
                stage == MALEDICT_TAKEN -> "taken"
                stage > MALEDICT_TAKEN -> "family"
                vb(player, VB_TRACK_MALEDICT) == 1 -> "again"
                else -> "first"
            })
        }

        label("possess")
            exec { player, _ -> closeDialogue(player); MaledictCutscene(player).start() }

        label("first")
            player("Good day to you, sir.")
            npc("And a good day to you my @g[son,daughter].")
            npc("I am Brother Maledict, at your service.")
            player("@name, at yours. How are you?")
            exec { player, _ -> SlugMenace.track(player, VB_TRACK_MALEDICT) }
            goto("worry")
        label("again")
            player("Good day to you, Brother Maledict.")
            npc("And a good day to you again, @name. How can I help?")
            goto("menu")

        label("worry")
            npc(ChatAnim.WORRIED, "Well, to be perfectly honest with you, I am a little concerned.")
            player(ChatAnim.ASKING, "Really, what's up?")
            goto("worry_body")
        label("worry_body")
            npc(ChatAnim.SAD, "It's my congregation. They seem to be drifting away from me.")
            npc(ChatAnim.SAD, "With all the hardships this small village has endured in the past few years, the people of Witchaven have never needed the solace of Saradomin more.")
            player("Well that's understandable.")
            npc("Yes indeed. However, less and less people have been attending my services lately.")
            player(ChatAnim.ASKING, "I can see why that would worry you. Do you have any idea why they would not attend?")
            npc(ChatAnim.THINKING, "The only thing I can think of, is that the Mayor has asked them to help improve the shrine.")
            player(ChatAnim.THINKING, "Well, that would make sense. Hmm, one more thing.")
            goto("menu")

        label("menu")
            options(
                DialogueOption("worry_body", "Tell me again, what's worrying you?"),
                DialogueOption("shrine", "What can you tell me about the shrine?"),
                DialogueOption("people", "Tell me about the people of Witchaven."),
                DialogueOption("enough", "That's enough for now.")
            )
        label("shrine")
            npc(ChatAnim.HAPPY, "Ah yes, one of the wonders of Witchaven. That particular shrine has existed since before Witchaven was even founded.")
            player(ChatAnim.AMAZED, "Wow! Now that is old.")
            npc("Over one hundred and fifty years old in fact.")
            npc("The role I now fulfill was originally given to one of the Temple Guardians, but in time that has been delegated to one of the ordained, such as myself.")
            npc(ChatAnim.SAD, "The shrine was abandoned when the village came into being. Since then it has fallen into disrepair and other less savoury elements have moved in.")
            player("You must be pleased that the Mayor is renovating the shrine.")
            npc(ChatAnim.HAPPY, "Well yes, it came as something of a pleasant shock. I only hope he will let me visit it soon.")
            npc("He wants me to wait until it's ready to unveil.")
            npc("Anything else I can help you with?")
            goto("menu")
        label("people")
            npc(ChatAnim.HAPPY, "Ah, the people of Witchaven are the salt of the earth. Hardworking and very generous. Well, usually that is.")
            player(ChatAnim.ASKING, "Not anymore?")
            npc("Oh, most of them certainly. It's just that something has changed over the past few weeks.")
            npc(ChatAnim.THINKING, "It's nothing I can put my finger on. My flock aren't exactly unfriendly anymore, just different.")
            player(ChatAnim.ASKING, "How so?")
            npc("Well, they used to be very rigorous in attending my services. Now they seem almost apathetic.")
            npc("They wander around the village in a listless state, everyone except the Mayor that is.")
            npc("Since the opening of the Fishing Platform he was a man beset by worries. The only thing that occupied his mind was how to rescue his village from financial collapse.")
            npc("Ordinarily, I would welcome his new found drive and energy, especially as it is directed towards renovating the shrine")
            npc(ChatAnim.WORRIED, "I'm not sure but something about him has me worried.")
            player(ChatAnim.THINKING, "Perhaps he thinks the shrine could bring new interest to the village?")
            npc(ChatAnim.THINKING, "Perhaps. Maybe I'm being a little paranoid. I'll give it some thought.")
            npc("In the meantime, is there anything else I can help you with?")
            goto("menu")
        label("enough")
            npc("Peace be with you child.")

        label("taken")
            player("So Maledict.")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, ". . . . .")
            player(ChatAnim.ASKING, "Uh, Maledict.")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "Hmm. Oh, yes. We are Maledict.")
            player(ChatAnim.WORRIED, "Are you feeling alright?")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "It's nothing, just a little tired at the moment. So much work, so much to do.")
            player(ChatAnim.SUSPICIOUS, "That sounds hauntingly familiar.")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "Was there something you wanted?")
            player("I wanted to ask you something about the Shrine to Saradomin.")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "Yes?")
            player("Well I have discovered a hidden passageway leading to a huge pair of double doors.")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "And?")
            player("And I thought you might know something about what is behind them.")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "Ahh. Right. No.")
            player(ChatAnim.ASKING, "What do you mean, no?")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "Most of the history of the shrine is contained within the holy book of Saradomin. We have yet to read that portion of the text.")
            player(ChatAnim.HAPPY, "Great! Can I have a look please?")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "No.")
            player(ChatAnim.ANNOYED, "Again with this no business. Why not?")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "Because the three pages pertaining to the shrine's history have been stolen.")
            player(ChatAnim.HALF_GUILTY, "Ah, right, sorry. Would you like me to find them for you?")
            exec { player, _ -> setStage(player, FIND_PAGES) }
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "It is imperative that you find them.")
            player("I'll get right on it.")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "Peace be with you.")

        label("family")
            npc(ChatAnim.NEUTRAL, MALEDICT_FAMILY, "The joys of family are not to be underestimated child.")
    }
}

class HolgartSlugDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (vb(player, VB_TRACK_HOLGART) == 1) "again" else "first") }
        label("first")
            player(ChatAnim.HAPPY, "Hello again, Holgart.")
            npc(ChatAnim.HAPPY, "Well, hello again m'hearty. How're yer fare?")
            player(ChatAnim.ASKING, "Busy as always. Is everything okay?")
            npc(ChatAnim.SAD, "'Fraid not @g[lad,lass]. I've been washed up and left to dry.")
            player(ChatAnim.ASKING, "Pardon?")
            npc(ChatAnim.SAD, "Scuppered I am, keelhauled and bottomed out.")
            player(ChatAnim.ASKING, "What?")
            npc(ChatAnim.SAD, "I'm destitute. I can sail no more.")
            player(ChatAnim.AMAZED, "Oh my, that's terrible! What happened?")
            npc(ChatAnim.ANGRY, "About two weeks ago, I was hauled up in front of the Mayor and he tells me I've broken his new 'Articles of sailing'.")
            npc(ChatAnim.ANGRY, "He tells me that under his new laws my boat is forfeit.")
            player(ChatAnim.AMAZED, "He took your boat?")
            exec { player, _ -> SlugMenace.track(player, VB_TRACK_HOLGART) }
            npc("Aye. The Mayor has given it to Jeb Wormwood. He is running the boat to the Fishing Platform now.")
            npc("Speaking of which, since you were last there it's got a might bit stranger. You really should take a look.")
            player("I'll do that Holgart. I hope you get your boat back soon.")
            npc("Aye. Fare thee well.")
        label("again")
            npc(ChatAnim.SAD, "I don't know what to do without my boat.")
    }
}

class JebSlugDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            loadLabel(player, when {
                npc.location.x >= 2760 -> "platform"
                vb(player, VB_TRACK_HOLGART) == 1 -> "ferry"
                else -> "not_us"
            })
        }
        label("not_us")
            npc("You are not part of us. Leave us alone.")
        label("ferry")
            player(ChatAnim.ASKING, "I understand you can take me to the Fishing Platform.")
            npc("Yes, we can do that.")
            player(ChatAnim.ASKING, "Will you take me please?")
            npc("Board the boat and we shall depart.")
            exec { player, _ -> closeDialogue(player); SeaSlugListeners.seaslugBoatTravel(player, 0) }
        label("platform")
            player("Hey, Jeb.")
            npc(ChatAnim.ASKING, "Business here is complete. Do you wish to return to the dry land?")
            options(
                DialogueOption("stay", "No, I'm going to stay a while."),
                DialogueOption("back", "Okay, let's go back.")
            )
        label("stay")
            npc("Then stay if that is your wish.")
        label("back")
            npc("Then board the rowing boat.")
            exec { player, _ -> closeDialogue(player); SeaSlugListeners.seaslugBoatTravel(player, 1) }
    }
}

class BaileySlugDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                stage(player) == NEED_GLUE -> "glue"
                !getAttribute(player, SlugMenace.ATTR_BAILEY, false) -> "lobsters"
                else -> "careful"
            })
        }
        label("lobsters")
            player("Hello Bailey.")
            npc("Well, hello again, @name. What brings you back out here?")
            player("Just looking around.")
            npc(ChatAnim.AMAZED, "Are you insane? Have you seen what's happening out there?")
            player(ChatAnim.ASKING, "You mean the sickly looking lobsters?")
            npc(ChatAnim.SCARED, "Yes the mutant lobsters! I swear at any minute they are going to break down the door and attack me.")
            player("They seem fairly peaceful so far.")
            npc(ChatAnim.WORRIED, "Well, true, but you can't be too careful.")
            exec { player, _ -> setAttribute(player, SlugMenace.ATTR_BAILEY, true) }
            player(ChatAnim.ASKING, "When did they start appearing?")
            npc("Not long after you rescued Kennith.")
            npc("They get hauled out of the sea as ordinary giant lobsters, the fishermen hit them with a mallet then a Sea Slug jumps into the crack.")
            npc("After a while they turn green, before jumping back into the sea and swimming off towards the mainland.")
            player(ChatAnim.WORRIED, "This sounds very serious. Hmm, I'd best get back to the mainland and see where these lobsters are heading.")
            npc(ChatAnim.WORRIED, "Please be quick, I can't leave whilst those things are out there.")
        label("careful")
            player("Hello Bailey.")
            npc("Well, hello again, @name. What brings you back out here?")
            player("Just looking around.")
            npc(ChatAnim.WORRIED, "Well, be very careful out there! Those dratted slugs have been joined by giant lobsters!")
        label("glue")
            npc(ChatAnim.SCARED, "Waaaaah!")
            player(ChatAnim.SCARED, "Arrrgh!")
            npc(ChatAnim.HALF_GUILTY, "Oh, sorry, @name. I thought you were one of those fishermen.")
            player(ChatAnim.HALF_WORRIED, "N-No problem. It was just a surprise that's all.")
            npc(ChatAnim.WORRIED, "Well, I am scared half to death out here.")
            player("Well, I have something that could help you out.")
            npc(ChatAnim.HAPPY, "Really, great!")
            npc(ChatAnim.ASKING, "What is it?")
            player("Well, I have a page that should give me the instructions on how to eliminate what could be the source of the sea slugs.")
            npc(ChatAnim.ASKING, "Then why haven't you used it?")
            player("It's been torn up into three pieces.")
            player("I have it on good authority that you may be able to help me out by rendering a dead sea slug down for glue.")
            npc("Well, you are in luck. I had been cooking a new batch of gumbo for my dinner. However, I've let it cook too long and it's become very thick and sticky.")
            npc("It should make the perfect base for your glue.")
            player(ChatAnim.AMAZED, "Wow! That was good timing wasn't it.")
            npc("Uncanny really.")
            npc(ChatAnim.ASKING, "Do you have a dead sea slug I can use?")
            exec { player, _ -> if (!inInventory(player, DEAD_SLUG)) loadLabel(player, "no_slug") }
            player("Yes, here you go.")
            npc("Right, I'll get cooking.")
            exec { player, _ -> if (removeItem(player, DEAD_SLUG)) { addItem(player, SLUG_GLUE); setStage(player, HAVE_GLUE) } }
            npc("Right, there you go.")
            npc(ChatAnim.HAPPY, "That should do the trick.")
            player(ChatAnim.HAPPY, "Thanks very much. I'll get right to work on the parchment.")
            npc("Good luck.")
        label("no_slug")
            player(ChatAnim.HALF_GUILTY, "Ah. Um. No, not at the moment.")
            npc("Well, get back to me when you have.")
            player("Sure.")
    }
}

class LovecraftSlugDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Hello again, @name. How are things?")
        player(ChatAnim.ANNOYED, "Frustrating, to be honest.")
        npc(ChatAnim.SAD, "Sorry to hear that.")
        npc(ChatAnim.ASKING, "Is there any way I can help?")
        player("Well, I'm not sure. Brother Maledict has asked me to find some pages that were torn out of his holy book.")
        npc(ChatAnim.ASKING, "What, like this?")
        player("Yes, just like that, but I can't seem to find...")
        player(ChatAnim.AMAZED, ". . . .")
        player(ChatAnim.AMAZED, "Where on Gielinor did you get that?")
        npc("Someone pushed it under my door just before you arrived. I went outside to see who it was but they'd already gone by the time I got there.")
        player(ChatAnim.ASKING, "Strange. Do you mind if I take that?")
        exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "full") }
        npc("Sure, here you go.")
        exec { player, _ -> addItem(player, PAGE_2); setAttribute(player, SlugMenace.ATTR_LOVECRAFT, true) }
        player(ChatAnim.HAPPY, "Thanks very much.")
        npc(ChatAnim.HAPPY, "Glad I could be of service. Anything else you need?")
        goto("menu")

        label("full")
            npc("Sure, but I don't think you have enough space in your pack to hold it.")
            player("Hang on, I'll just make some room.")  // ends here: off to make room

        label("menu")
            options(
                DialogueOption("mayor", "You know, you sound just like the mayor?"),
                DialogueOption("own", "What do you do here?", skipPlayer = true),
                DialogueOption("shop", "Can I buy some fishing supplies please?", skipPlayer = true),
                DialogueOption("bye", "You are a bit too strange for me. Bye.")
            )
        label("mayor")
            npc(ChatAnim.HAPPY, "Really? That's the nicest thing anyone has ever said.")
            npc(ChatAnim.HAPPY, "I admire him a great deal. He works so hard for this town.")
            player(ChatAnim.SUSPICIOUS, "You look like him as well?")
            npc(ChatAnim.THINKING, "Hmm, I don't think I do.")
            player("No really, what with the unhealthy skin tone and bulging eyes. The resemblance is uncanny.")
            npc("Well, I haven't spoken to him in a while. I don't get out much.")
            player("I can see why.")
            npc(ChatAnim.HAPPY, "Maybe the Mayor has finally seen how much I admire him and has grown to admire me?")
            player(ChatAnim.SUSPICIOUS, "Anything's possible I suppose. Wait a minute, you mean you've always looked that odd?")
            npc(ChatAnim.ANGRY, "Hey, I resent that!")
            player(ChatAnim.HALF_GUILTY, "I'm sorry, it's just... Nevermind.")
            goto("menu")
        label("own")
            // his everyday conversation is the older dialogue plugin's; the page is handed over, so it answers now
            open(player!!, SlugMenace.LOVECRAFT, npc!!)
        label("shop")
            exec { player, _ -> closeDialogue(player); openNpcShop(player, SlugMenace.LOVECRAFT) }
        label("bye")
            npc(ChatAnim.SAD, "Sniff. Yes, everyone says that.")
    }
}

class JorralSlugDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.ASKING, "Excuse me?")
        npc(ChatAnim.ASKING, "Yes, can I help you?")
        player(ChatAnim.ASKING, "I understand that you are something of a historian?")
        npc(ChatAnim.LAUGH, "Hah! I am the foremost historian in the world.")
        player("Great, I was wondering if you could translate something for me please?")
        npc(ChatAnim.THINKING, "Possibly, I am very busy you see and my services don't come cheap.")
        player(ChatAnim.ASKING, "Hmm, how much are we talking?")
        npc("Well, I am very busy, but I could fit you in sometime next month.")
        player(ChatAnim.ANNOYED, "That was a bit longer than I was willing to wait. Can't you fit me in anytime sooner?")
        npc("I'm afraid not. You see, I have this ongoing series of texts that need to be catalogued as soon as possible.")
        npc(ChatAnim.NEUTRAL, SAVANT, "Psst, @name.")
        player(ChatAnim.ASKING, "Savant?")
        npc(ChatAnim.ASKING, "What?")
        npc(ChatAnim.ANNOYED, SAVANT, "Drat, I was hoping he wouldn't notice.")
        npc(ChatAnim.SUSPICIOUS, "Excuse me, but are you talking to your backpack?")
        player(ChatAnim.HALF_GUILTY, "Um, no. (whispers) Savant, help.")
        npc(ChatAnim.NEUTRAL, SAVANT, "Uh. Tell him that you're working for a wizard who's sending you telepathic instructions.")
        player(ChatAnim.HALF_GUILTY, "I, err, am working for a wizard who is giving me telepathic instructions.")
        npc(ChatAnim.SUSPICIOUS, "Riiiight. Okay. What does this err, voice, want you to do?")
        npc(ChatAnim.NEUTRAL, SAVANT, "We have a front company who's keeping Jorral on retainer.")
        player("We have a...")
        npc(ChatAnim.ANNOYED, SAVANT, "No! Hang on, I wasn't finished.")
        player(ChatAnim.HALF_GUILTY, "Sorry.")
        npc(ChatAnim.ASKING, "Pardon?")
        player("Not you.")
        npc(ChatAnim.ANNOYED, SAVANT, "Can I finish now? Anyway, tell him you are working for Petmel Books.")
        player("Apparently, I'm working for Petmel Books and this document is from them.")
        npc(ChatAnim.HAPPY, "Oh, right! That explains the mild insanity. No problem; hand over the document and I'll have a look")
        exec { player, _ -> if (!inInventory(player, TRANSCRIPTION)) loadLabel(player, "no_doc") }
        npc(ChatAnim.THINKING, "Hmm. Interesting, very interesting.")
        npc("It's an early variation on a script used by the priests of Saradomin a long time ago.")
        player(ChatAnim.ASKING, "What does it say?")
        npc("Look, you can see how the sentence structure and grammar evolved from the...")
        player(ChatAnim.ANNOYED, "Yes, yes I'm sure it's very interesting but what does it say?")
        npc(ChatAnim.ANNOYED, "Hmph. It seems this text pertains to a great battle between the temple of Saradomin and something called the Mahey'ish Medron.")
        player(ChatAnim.ASKING, "The Mavis Merton?")
        npc("Mahey'sh Medron. I think it's a corruption of an even earlier language and actually refers to something called Mother Mallum.")
        player(ChatAnim.ASKING, "And?")
        exec { player, _ -> setStage(player, TRANSLATED) }
        npc("Well, there isn't a whole lot more. They managed to trap the Mother Mallum behind a mystical prison where she was to wait for all time.")
        player("Well, thanks for that. You have been a great help.")
        npc(ChatAnim.LAUGH, "Any time. I recommend a doctor for those voices, though.")
        player(ChatAnim.HALF_GUILTY, "Uh, right. Goodbye.")
        exec { player, _ -> closeDialogue(player); SlugMenaceDialogues.savant(player, "after_jorral") }

        label("no_doc")
            player(ChatAnim.HALF_GUILTY, "Um, I don't appear to have it on me.")
            npc(ChatAnim.ANNOYED, "Well, run along and fetch it then.")
    }
}

class VillagerSlugDialogue(private val taken: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val after = stage(player) >= TRANSLATED
            loadLabel(player, when {
                !taken -> "n${RandomFunction.random(5)}"
                after -> arrayOf("m0", "m1", "welcome", "with_us")[RandomFunction.random(4)]
                else -> arrayOf("t0", "welcome", "with_us")[RandomFunction.random(3)]
            })
        }
        // taken by the slugs, before the Mother Mallum is named
        label("t0")
            player("Hello there.")
            line("Their eyes are staring vacantly into space.")
            npc("Can you see it?")
            player(ChatAnim.ASKING, "Which 'it' are you referring to?")
            npc("The light, the hot bright light.")
            player(ChatAnim.ASKING, "What light?")
            npc("It is all around us. Scalding, burning, blinding light.")
            player("Oh, you mean the sunlight.")
            npc("Sunlight...")
        // after
        label("m0")
            player("Hello there.")
            line("Their eyes are staring vacantly into space.")
            npc("She is close now... so close")
            player(ChatAnim.ASKING, "Who is?")
            npc("So close I can almost hear her.")
            player(ChatAnim.ASKING, "Hear who?")
            npc(". . .")
        label("m1")
            player("Hello there.")
            line("Their eyes are staring vacantly into space.")
            npc("The family grows...")
            player(ChatAnim.ASKING, "What?")
            npc("Soon we will all be together...")
            player(ChatAnim.HALF_WORRIED, "Erm... I'll leave you to it then.")
        label("welcome")
            player("Hello there.")
            line("Their eyes are staring vacantly into space.")
            npc("Well, hello there...")
            player("Hel...")
            npc("Welcome to our little village.")
            player("Than...")
            npc("Pray, stay a while.")
            player(ChatAnim.WORRIED, "You know, that seems like less and less of a good idea.")
        label("with_us")
            player("Hello there.")
            line("Their eyes are staring vacantly into space.")
            npc("Are you with us?")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("No.")
            player(ChatAnim.ASKING, "No what?")
            npc("You are not with us.")
        // not yet taken
        label("n0")
            player("Hello there.")
            npc("Huh? Oh, hello.")
            player(ChatAnim.WORRIED, "Are you alright?")
            npc(ChatAnim.SAD, "Uh? No... I, Uh, don't feel so good.")
            player(ChatAnim.ASKING, "What happened to you?")
            npc(ChatAnim.THINKING, "Hmm? Oh... I, Uh, don't remember.")
            player("I think you'd best go and lie down.")
            npc("What? Oh. Right. Yes.")
        label("n1")
            player("Hello there.")
            npc(ChatAnim.HAPPY, "We're going away to leave you now.")
            npc(ChatAnim.HAPPY, "Goodbye, fare thee well, Goodbye, fare thee well,")
            npc(ChatAnim.HAPPY, "We're going away to leave you now,")
            npc(ChatAnim.HAPPY, "Hoorah, me boys, we're homeward bound.")
            player(ChatAnim.HAPPY, "Wow, nice shanty.")
            npc(ChatAnim.HAPPY, "Aye lad, it's not bad.")
        label("n2")
            player("Hello there.")
            npc(ChatAnim.ASKING, "Have you seen a group of lads around here?")
            player("Um, not recently.")
            npc(ChatAnim.THINKING, "That's strange; we are supposed to be helping the Mayor today.")
            npc("Ah well, never mind. I'm sure I'll find them soon.")
        label("n3")
            npc(ChatAnim.WORRIED, "What is happening to the people in this town?")
            player(ChatAnim.ASKING, "Wha...")
            npc(ChatAnim.WORRIED, "I mean, why are people acting so strange?")
            player(ChatAnim.ASKING, "Who?")
            npc(ChatAnim.WORRIED, "People I've know for years are acting like they've never met me.")
            player(ChatAnim.ASKING, "How?")
            npc(ChatAnim.SCARED, "I think something bad is about to happen.")
            player(ChatAnim.ASKING, "Excuse...")
            npc(ChatAnim.SCARED, "I'm sorry, I'm too afraid to speak right now. Goodbye")
        label("n4")
            player("Hello there.")
            npc("Hmm? Oh, hello there.")
            player(ChatAnim.ASKING, "Are you okay? You seem a bit pre-occupied.")
            npc("It's nothing stranger. No need to concern yourself.")
    }
}

/** Savant over the CommOrb: [kind] picks the call (Contact, a scan, or Savant calling in on his own). */
class SavantDialogue(private val kind: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, if (kind != "contact") kind else when (stage(player)) {
                STARTED -> "hello"
                MET_ONIALL -> "think"
                SEARCH_SHRINE -> "checking"
                DOOR_SCANNED -> "doors"
                TRANSLATED -> "after_jorral"
                else -> "mallum_again"
            })
        }

        label("hello")
            player(ChatAnim.HAPPY, "Hey, Savant! Good to speak to you again!")
            npc("@name, I am so glad you've been assigned this mission.")
            player(ChatAnim.ASKING, "Me too. So, do you have anything you can tell me?")
            npc("Only what is already available through your CommOrb I'm afraid. I'm currently collating a lot of other data pertaining to Witchaven. I'll keep you updated if anything turns up.")
            player("Thanks Savant. I know I can count on you.")
            npc("Savant out.")

        label("think")
            player(ChatAnim.ASKING, "So, Savant, what do you think?")
            npc(ChatAnim.THINKING, "Hmm, sounds like Witchaven has some problems at the moment.")
            player(ChatAnim.ASKING, "Yes, it does look a little unloved. What do you think could be the problem?")
            npc("I really don't know at this point, @name.")
            npc("You really need to investigate that area further.")
            player("Well, that's what Colonel O'Niall suggested. Best get on with it then.")
            npc("Good luck, @name. Savant out.")

        label("checking")
            npc("Hello, @name. What can I do for you?")
            player(ChatAnim.HALF_GUILTY, "Nothing thanks Savant. I was just checking this thing still worked!")
            npc(ChatAnim.ANNOYED, "You shouldn't really waste my time like this, @name...")
            npc("Still, no harm done I guess! Call me if you need me!")
            player("Okay Savant, will do.")
            npc("Savant out.")

        label("doors")
            player("Hey Savant?")
            npc("Yes, @name?")
            player(ChatAnim.ASKING, "What did you think of those doors? Spooky hey?")
            npc(ChatAnim.THINKING, "Very, though I can't shake the feeling that I've seen something like that before.")
            player(ChatAnim.THINKING, "They did look really out of place. I wonder who put them there?")
            npc("The answer is probably contained within those strange glyphs.")
            player("I only hope that Jorral can translate them.")
            npc("He has a very good track record in translation of ancient runes.")
            npc("Although, to be fair he does tend to get a bit obsessive at times.")
            player("Thanks for the warning Savant.")
            player("Speak to you soon.")
            npc("Savant out.")

        label("scan_hobb")
            npc("Okay, @name, I'm looking at the scan results now.")
            npc(ChatAnim.THINKING, "Hmm, that's odd. He doesn't seem possessed by any spirits and I can detect no residual magic around him.")
            player(ChatAnim.ASKING, "But?")
            npc(ChatAnim.THINKING, "The CommOrb must need calibrating, as I can register two life forms present at his location.")
            player(ChatAnim.ASKING, "Are you sure you're not just reading me?")
            exec { player, _ -> setVb(player, VB_SCAN_MAYOR, 2) }
            npc("I could have been but I doubt it. Hmm, I'll continue to analyse the results and see what I can come up with.")
            npc("Savant Out.")

        label("door_prompt")
            npc("@name, hang on a second.")
            player(ChatAnim.ASKING, "What's the problem?")
            npc("The markings on that door look familiar. Can you take a scan for me please?")
            exec { player, _ -> setVb(player, SlugMenace.VB_DOORSCAN, 1) }
            player("I'll get right on it.")

        label("scan_door")
            npc("I thought so. Those glyphs look similar to some ancient Saradomin runes I studied at the academy.")
            npc("Hmm, I know a man who can translate them for us, just be careful as he's not a member of the Knights.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "scan_door_full")
                else { addItem(player, TRANSCRIPTION); setStage(player, DOOR_SCANNED) }
            }
            npc("I have added a transcript of the runes into your pack.")
            npc("The man you need to see is called Jorral. You can find him in his tower north-west of Ardougne.")
            player(ChatAnim.HAPPY, "Fantastic - I'll get right on it.")
        label("scan_door_full")
            player(ChatAnim.ASKING, "Um... So how am I supposed to show him the glyphs?")
            npc("Empty some space out of your pack and use the CommOrb to get a transcription of the glyphs.")

        label("slug")
            npc("@name, come in, this is Savant.")
            npc(ChatAnim.WORRIED, "I've detected a sea slug on you. Is everything okay?")
            player("It's okay Savant. It's dead.")
            npc("Phew. I was very worried there for a moment.")
            npc("Hmm, I'm going to take a quick scan of the slug and perform some analysis.")
            exec { player, _ -> setVb(player, VB_HAVESLUG, 1) }
            npc("Don't worry, there's nothing you need to do. I'll get back to you when I have something.")
            player(ChatAnim.HAPPY, "Righty ho Savant. I look forward to your results.")

        label("after_jorral")
            npc("@name, come in. This is Savant.")
            player("Fantastic, I'm here Savant.")
            npc("That was the final piece of the puzzle I needed.")
            npc("I've cross-referenced the name Mahey'ish Medron with some other texts and been able to piece together some of the history.")
            player(ChatAnim.HAPPY, "Finally, some solid information.")
            npc("Indeed. It seems this isn't the first time the Temple Knights have run across this Mother Mallum character.")
            player(ChatAnim.ROLLING_EYES, "Now, why doesn't that surprise me?")
            npc("Yes, it seems that centuries ago we discovered that a great evil had taken control of some of the most influential people in the world.")
            npc("That great evil was the Mother Mallum.")
            player(ChatAnim.ASKING, "So what happened?")
            npc("Well, it took the few remaining uncorrupted knights all their wit and strength to devise a method of removing sea slug possession.")
            player(ChatAnim.HAPPY, "Great, that means we can free those poor people who have already fallen.")
            npc("Once freed, the Temple Knights pursued a great crusade to destroy the Mother Mallum. Unfortunately, she was too powerful and the best they could do was to trap her inside a mystical prison.")
            player(ChatAnim.WORRIED, "It looks like she's breaking free of that prison.")
            npc("Right, the best thing we can do then is to repair or reenforce it before she escapes.")
            player(ChatAnim.ASKING, "Did your research reveal how she was trapped in the first place?")
            npc(ChatAnim.SAD, "No, I hit a brick wall after that. We had a dragon crash land on our headquarters a few years ago and the resulting fire destroyed a lot of our records.")
            player(ChatAnim.ANNOYED, "Drat, that complicates things.")
            npc("I think the best thing you can do is take a look around Witchaven, speak to some of the locals and see if there are any clues to be found.")
            exec { player, _ -> setVb(player, VB_SAVANT_GOTINFO, 1); setStage(player, SAVANT_MALLUM) }
            player("Righty ho. I'll get to it. Thanks Savant.")
            npc("Don't mention it, @name.")
            npc("Savant out.")

        label("mallum_again")
            player(ChatAnim.ASKING, "So, Savant. Can you tell me about the Mother Mallum again please?")
            npc("Sure thing, @name.")
            npc("Well, this isn't the first time the Temple Knights have encountered the Mother Mallum.")
            npc("Centuries ago we discovered that a great evil had taken control of some of the most influential people in the world.")
            npc("That great evil was the Mother Mallum.")
            npc("It took the few remaining uncorrupted knights all their wit and strength to devise a method of removing sea slug possession.")
            npc("Now the best thing we could to is to repair or reinforce it before she escapes.")
            player("Thanks for the reminder Savant.")
            npc("Don't mention it, @name.")
            npc("Savant out.")

        label("paste")
            npc(ChatAnim.ANGRY, "@name, stop!")
            player(ChatAnim.ASKING, "What? I'm only trying to glue these pages back together.")
            npc("Please don't use oil-rich swamp paste on an ancient parchment. It'll ruin it.")
            player(ChatAnim.ASKING, "So, how do I stick the pages back together?")
            npc("Well, lucky for you, my preliminary sea slug analysis has just finished.")
            npc("It shows that if you render the slug down, it will form a very sticky glue that will dry clear.")
            exec { player, _ -> setStage(player, NEED_GLUE) }
            npc("You will need to find someone who has years of experience in aquatic cooking or it could go horribly wrong.")
            player("No problem Savant. I'll snap to it right away.")
    }
}

/** At the imposing doors with the five runes placed: the Mayor's welcome, in full the first time. */
class DoorSceneDialogue(private val first: Boolean, private val then: (Player) -> Unit) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (!first) loadLabel(player, "behold") }
        npc(ChatAnim.EVIL_LAUGH, HOBB, "Ah, so good of you to finally join us @name. To be honest, I never thought you'd make it this far.")
        player(ChatAnim.AMAZED, "What? Mayor Hobb.")
        player(ChatAnim.ASKING, "What's going on?")
        npc(ChatAnim.NEUTRAL, HOBB, "Oh come now @name. Surely you are smart enough to know when you've been played for a fool?")
        player(ChatAnim.ANGRY, "Ahh, the penny drops. You got me to do your dirty work for you.")
        npc(ChatAnim.NEUTRAL, HOBB, "Indeed. The enchantment placed upon this door by the Temple Knights prevented anyone not working in their interests from opening it.")
        npc(ChatAnim.NEUTRAL, HOBB, "With your superb timing, our plans have been advanced quicker than even we could have anticipated.")
        player(ChatAnim.ANGRY, "And what are they? What are your plans?")
        npc(ChatAnim.NEUTRAL, HOBB, "You'd really like to know? Well, it seems the least I can do for you after all your hard work.")
        goto("behold")
        label("behold")
            npc(ChatAnim.NEUTRAL, HOBB, "Behold, the beauteous visage of our beloved Prince.")
            player(ChatAnim.WORRIED, "So this is the Mother Mallum?")
            npc(ChatAnim.EVIL_LAUGH, HOBB, "Mwahahaha... Fool. No, this is not our Great Mother, though I sincerely wish you had the chance to gaze upon her.")
            exec { player, _ -> if (!first) loadLabel(player, "fight") }
            npc(ChatAnim.EVIL_LAUGH, HOBB, "Sadly for you, this will be the last thing you ever see.")
            goto("fight")
        label("fight")
            exec { player, _ -> closeDialogue(player); then(player) }
    }
}

/** The Prince dead: the Mayor, the Mother Mallum, and Savant's emergency teleport. */
class PrinceDeadDialogue(private val then: (Player) -> Unit) : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.FURIOUS, HOBB, "No! Do you realise what you have done?")
        player(ChatAnim.ANGRY, "Yes. I have destroyed one of the great evils infesting this world.")
        npc(ChatAnim.FURIOUS, HOBB, "You fool! Did you think it would be so easy? The Prince will be reborn in all his glory!")
        npc(ChatAnim.FURIOUS, HOBB, "Now you face the true wrath of the Mother Mallum!")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "Calm yourself, my child. We anticipated this eventuality. Go now and prepare the throne for our arrival.")
        npc(ChatAnim.NEUTRAL, HOBB, "By your command, my queen.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "So then, @name, it is just us. What shall we do with you?")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "Your mind is like an open book to us. Your very essence laid bare before our sight.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "You have great potential, @name. We should destroy you now, lest you interfere with our plans further.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "Or we could take you whole and make you an extension of our will.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "After millennia, this husk is almost spent and requires replacement. Yes, you will make an excellent host.")
        player(ChatAnim.ANGRY, "Never! I'll never serve you. I shall fight until my last breath before giving in.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "Yes, that's it, fight, fight with all your heart.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "It's always so much sweeter when they resist us.")
        player(ChatAnim.PANICKED, "Nooooooooo!")
        npc(ChatAnim.NEUTRAL, SAVANT, "@name, are you there? We've been having a few technical problems...")
        player(ChatAnim.PANICKED, "Savant! Help me, please, for the love of Saradomin!")
        npc(ChatAnim.WORRIED, SAVANT, "By the gods! I'll get you out of there immediately! Initiating emergency teleport.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "Come with us, @name. Come and be with us for all eternity.")
        player(ChatAnim.PANICKED, "Savant!")
        npc(ChatAnim.WORRIED, SAVANT, "She's blocking my magic! One second, I'll try something else.")
        npc(ChatAnim.NEUTRAL, MOTHER_MALLUM, "Ahh, @name, it is useless to resist. Now we shall become as one.")
        player(ChatAnim.PANICKED, "Savant, now would be a good time!")
        npc(ChatAnim.WORRIED, SAVANT, "Right, I think I've got it this time. Just one more second.")
        exec { player, _ -> then(player) }
        npc(ChatAnim.WORRIED, SAVANT, "@name, are you there?")
        npc(ChatAnim.WORRIED, SAVANT, "@name, are you okay? Speak to me!")
        player(ChatAnim.HALF_WORRIED, "Phew! Yes, Savant. That was too close for comfort.")
        npc(ChatAnim.HAPPY, SAVANT, "Thank Saradomin!")
        npc(SAVANT, "I thought we'd lost you there for a moment.")
        npc(SAVANT, "I think you'd better talk to Sir Tiffy about this.")
        player("Indeed. I'll just get my breath back first.")
    }
}
