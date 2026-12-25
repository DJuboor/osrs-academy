package content.quest.royaltrouble

import content.data.Quests
import content.quest.royaltrouble.RoyalTrouble.Companion.COMPLETE
import content.quest.royaltrouble.RoyalTrouble.Companion.E_ASKED
import content.quest.royaltrouble.RoyalTrouble.Companion.E_BOX
import content.quest.royaltrouble.RoyalTrouble.Companion.E_DONE
import content.quest.royaltrouble.RoyalTrouble.Companion.E_REPORTED
import content.quest.royaltrouble.RoyalTrouble.Companion.M_ASKED
import content.quest.royaltrouble.RoyalTrouble.Companion.M_DONAL
import content.quest.royaltrouble.RoyalTrouble.Companion.M_DUNGEON
import content.quest.royaltrouble.RoyalTrouble.Companion.M_GHRIM
import content.quest.royaltrouble.RoyalTrouble.Companion.M_KILLED
import content.quest.royaltrouble.RoyalTrouble.Companion.M_REPORTED
import content.quest.royaltrouble.RoyalTrouble.Companion.M_SAILOR
import content.quest.royaltrouble.RoyalTrouble.Companion.M_SCROLL
import content.quest.royaltrouble.RoyalTrouble.Companion.M_THORODIN
import content.quest.royaltrouble.RoyalTrouble.Companion.PLANNED
import content.quest.royaltrouble.RoyalTrouble.Companion.STARTED
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_ETC_TOLD
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_MISC_TOLD
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_MISC_UNSURE
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_ETC_UNSURE
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_PROP
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of Royal Trouble, word for word from the OSRS wiki's transcript (archive/online/osrs/
 * transcripts-quests/Transcript_Royal Trouble.wikitext). Where the transcript says the talk "continues with" Throne of
 * Miscellania's dialogue (the Changing heirs and relationship talk), [RoyalTroubleDialogues.handOff] opens whatever
 * handler owns the NPC. Lines marked "not in the transcript" fill a state the transcript does not cover, from the
 * transcript's own lines where one fits.
 */
object RoyalTroubleDialogues {
    const val VARGAS = NPCs.KING_VARGAS_1373
    const val GHRIM = NPCs.ADVISOR_GHRIM_1375
    const val BRAND = NPCs.PRINCE_BRAND_1371
    const val ASTRID = NPCs.PRINCESS_ASTRID_1372
    const val SIGRID = NPCs.QUEEN_SIGRID_1359
    val MISC_WORKERS = intArrayOf(NPCs.GARDENER_GUNNHILD_1398, NPCs.LUMBERJACK_LEIF_1395, NPCs.MINER_MAGNUS_1396)
    val ETC_CITIZENS = intArrayOf(NPCs.MATILDA_1365, NPCs.HELGA_1364, NPCs.ASHILD_1366, NPCs.MOLDOF_1363, NPCs.ARNOR_1361)
    val TOWNSFOLK = intArrayOf(NPCs.HALLA_3921, NPCs.OSVALD_3923, NPCs.FINN_3922, NPCs.RUNA_3920,
        NPCs.ALVISS_3933, NPCs.FULLANGR_3934, NPCs.JARI_3935)
    val KIDS = intArrayOf(NPCs.SIGNY_3928, NPCs.HILD_3929, NPCs.ARMOD_3930, NPCs.BEIGARTH_3931, NPCs.REINN_3932)

    /** Set while a talk is handed on to the NPC's own handler, so the quest's zone lets it through once. */
    const val ATTR_PASS = "royal:pass-talk"

    fun answer(player: Player, npc: NPC): Boolean {
        val label = topic(player, npc.id) ?: return false
        val d: DialogueLabeller = when (npc.id) {
            VARGAS -> VargasDialogue(label)
            GHRIM -> GhrimDialogue(label)
            BRAND, ASTRID -> HeirDialogue(label)
            SIGRID -> SigridDialogue(label)
            NPCs.SAILOR_1385 -> SailorDialogue(label)
            NPCs.GUARD_3941, NPCs.GUARD_3942 -> GuardDialogue(label)
            NPCs.THORODIN_3936, NPCs.DONAL_3938 -> DwarfDialogue(label)
            else -> CitizenDialogue(label)
        }
        DialogueLabeller.open(player, d, npc)
        return true
    }

    /** Which conversation this quest has for the NPC now, or null to leave the NPC to its own handler. */
    fun topic(player: Player, id: Int): String? {
        val stage = RoyalTrouble.stage(player)
        val m = RoyalTrouble.misc(player)
        val e = RoyalTrouble.etc(player)
        val inProgress = stage in STARTED until COMPLETE
        if (stage == 0 && !RoyalTrouble.regent(player)) return null
        return when (id) {
            VARGAS -> when {
                stage == 0 -> "pre"
                stage == STARTED -> "started"
                stage >= COMPLETE -> "post"
                m < M_ASKED -> "investigate"
                e >= E_DONE && m >= M_KILLED -> "finish"
                m == M_ASKED && e >= E_REPORTED && RoyalTrouble.vb(player, VB_MISC_TOLD) == 1 -> "dungeon"
                m == M_ASKED && RoyalTrouble.vb(player, VB_MISC_TOLD) == 1 -> "citizens_told"
                m == M_ASKED -> "citizens_pending"
                m == M_REPORTED || m == M_GHRIM -> "ask_ghrim"
                m == M_SAILOR -> "permission"
                m == M_SCROLL -> "scroll_again"
                else -> "investigating"
            }
            GHRIM -> when {
                stage == 0 -> "start"
                stage == STARTED -> "started"
                inProgress && m == M_REPORTED -> "sailor"
                inProgress && m == M_SCROLL -> "scroll"
                else -> null
            }
            BRAND, ASTRID -> when {
                stage == STARTED -> if (id == BRAND) "brand_plan" else "astrid_plan"
                inProgress -> "peace_yet"
                stage >= COMPLETE -> "post"
                else -> null
            }
            SIGRID -> when {
                stage >= COMPLETE -> "post"
                stage == 0 || !inProgress -> "pre"
                e >= E_DONE -> "letter_again"
                m >= M_KILLED -> "box"
                e == E_REPORTED -> "items_yet"
                e == E_ASKED && RoyalTrouble.vb(player, VB_ETC_TOLD) == 1 -> "returning"
                e == E_ASKED -> "ask_citizens"
                m >= M_ASKED && RoyalTrouble.vb(player, VB_MISC_TOLD) == 1 -> "first"
                else -> "pre"
            }
            in MISC_WORKERS -> if (inProgress && stage >= PLANNED && m >= M_ASKED && m < M_REPORTED) "misc_worker" else null
            in ETC_CITIZENS -> if (inProgress && e >= E_ASKED && m < M_REPORTED) "etc_" + id else null
            NPCs.SAILOR_1385 -> if (inProgress && (m == M_GHRIM || m == M_SAILOR)) "sailor" else null
            NPCs.GUARD_3941 -> if (inProgress && m in M_ASKED until M_DUNGEON) "guard_entrance" else null
            NPCs.GUARD_3942 -> if (inProgress && m >= M_KILLED && e < E_BOX) "guard_hole" else null
            in TOWNSFOLK -> if (inProgress && m in M_DUNGEON until M_KILLED) "town_$id" else null
            NPCs.THORODIN_3936 -> when {
                !inProgress -> null
                m == M_DUNGEON -> "thorodin_first"
                m == M_THORODIN -> "thorodin_before"
                m in M_DONAL until M_KILLED -> "thorodin_after"
                else -> null
            }
            NPCs.DONAL_3938 -> when {
                !inProgress -> null
                m == M_DUNGEON || m == M_THORODIN -> "donal_first"
                m in M_DONAL until M_KILLED -> "donal_again"
                else -> null
            }
            else -> null
        }
    }

    /**
     * Opens the NPC's own talk: its dialogue plugin (Throne of Miscellania's, the diary claim's on Ghrim, the dungeon
     * folk's). This quest's talk-to listener is the only listener on these NPCs, so the plugin is what is left.
     */
    fun handOff(player: Player, npc: NPC) {
        player.dialogueInterpreter.open(npc.id, npc)
    }

    fun name(player: Player) = RoyalTrouble.name(player)
}

/** Ends a conversation and hands the NPC on to its own talk (the transcript's "continues with" lines). */
private fun DialogueLabeller.handOffAfter() {
    exec { player, npc -> runTask(player, 1) { RoyalTroubleDialogues.handOff(player, npc) } }
}

class VargasDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }

        label("pre")
            player("Your Majesty.")
            npc(ChatAnim.ANGRY, "That fool Sigrid! What does she think she's doing?")
            player(ChatAnim.ASKING, "Excuse me, your Majesty?")
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            npc("Ah, ${n()}. I apologise, but I'm rather busy at the moment.")
            player(ChatAnim.ASKING, "What's going on, your Majesty?")
            npc("I'm busy, ${n()}. You'd better talk to Ghrim.")
            handOffAfter()

        label("started")
            player("Your Majesty.")
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            npc("I'm sorry, ${n()}, but I'm very busy. Talk to my son and daughter if Ghrim can't help you.")
            handOffAfter()

        label("investigate")
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            player("Your Majesty.")
            npc("What is it? You'll have to excuse me, I'm quite busy...")
            player(ChatAnim.ASKING, "What are you busy with, your Majesty?")
            npc("Affairs of state, and so on.")
            player("I thought I was supposed to deal with those, once you appointed me Regent.")
            npc("Well, there's not all that much for me to do these days, you see.")
            npc("And though you do make a fine regent, you cannot be here all the time.")
            player(ChatAnim.ASKING, "So you're still helping to rule, your Majesty?")
            npc("In a manner of speaking.")
            player("These 'affairs of state' you're dealing with...")
            player(ChatAnim.SUSPICIOUS, "Would these involve starting a war with Queen Sigrid of Etceteria?")
            npc(ChatAnim.HALF_GUILTY, "Not exactly...")
            npc("Well, yes. Of course, Sigrid was the one who insulted me first.")
            npc("And that's the least of the kingdom's problems at the moment.")
            npc("Some of Frodi's barrels are missing, as are many of Magnus's crates. Leif also says he's had stacks of wood disappear.")
            npc("Since you're the regent, you should investigate what has happened to these missing resources.")
            options(
                DialogueOption("right_away", "Right away, your Majesty.", "Right away, your majesty."),
                DialogueOption("other_things", "I'm sorry, I have some other things to do.")
            )
        label("right_away")
            npc(ChatAnim.HAPPY, "I'm glad to see the kingdom in such capable hands.")
            goto("investigate_tail")
        label("other_things")
            npc(ChatAnim.ANNOYED, "That never prevented me from ruling this kingdom when I was your age, ${n()}.")
            player("Well, I suppose I could spare a little time.")
            npc(ChatAnim.HAPPY, "I'm glad to have your help.")
            goto("investigate_tail")
        label("investigate_tail")
            exec { player, _ -> RoyalTrouble.advance(player, RoyalTrouble.VB_MISC, M_ASKED) }
            npc("All you need to do for the moment is to talk to the citizens of Miscellania, and find out what has been happening.")
            npc("It might also be useful to interrogate the citizens of Etceteria to see what they know.")
            handOffAfter()

        label("citizens_pending")
            // not in the transcript: the King repeats his errand until a worker has been asked
            npc("All you need to do for the moment is to talk to the citizens of Miscellania, and find out what has been happening.")
            npc("It might also be useful to interrogate the citizens of Etceteria to see what they know.")
            handOffAfter()

        label("citizens_told")
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            npc(ChatAnim.ASKING, "Have you spoken to the citizens yet, ${n()}?")
            player("I've spoken to the Miscellanian citizens.")
            npc(ChatAnim.ASKING, "And?")
            player("They say that the Etceterian army demanded tithes from them, and took some of their goods even though they refused.")
            npc(ChatAnim.AMAZED, "What?")
            npc(ChatAnim.ANGRY, "So, Sigrid's planning to invade, is she?")
            npc(ChatAnim.ANGRY, "Or perhaps she's claiming that Miscellania is part of Etceteria now!")
            npc("${n()}, go and talk to Sigrid and ask her what she thinks she's doing.")
            npc("Exchanging angry letters is understandable, but where did she get an army from?")
            player("I'll talk to her right away, your Majesty.")
            exec { player, _ -> RoyalTrouble.setVb(player, VB_MISC_UNSURE, 1) }
            handOffAfter()

        label("dungeon")
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            npc(ChatAnim.ASKING, "Have you spoken to the citizens yet, ${n()}?")
            player("I've spoken to the Miscellanian citizens, and also the Etceterians.")
            npc(ChatAnim.ASKING, "What did they say?")
            player("The Miscellanian citizens said that the Etceterian army marched into their fields and demanded tithes...")
            npc(ChatAnim.AMAZED, "What?")
            npc(ChatAnim.ANGRY, "I see. Sigrid thinks that now I've recognised Etceteria as a sovereign nation, I'll just roll over and play dead when she tries to invade, does she?")
            player("...and the Etceterian citizens said that Miscellanian soldiers came to their houses and demanded tribute!")
            npc(ChatAnim.ANGRY, "And she's even started spreading rumours among her own citizens! Are there no depths to which she won't sink?")
            player("Your Majesty...")
            npc(ChatAnim.ANGRY, "Lying to her own people about there being Miscellanian soldiers... we don't even have an army!")
            npc("Which makes it all the worse, as otherwise I'd be able to invade Etceteria to save the citizens from Sigrid's depravity.")
            player(ChatAnim.HALF_WORRIED, "I'm not sure that would work very well, your Majesty.")
            npc("Perhaps not, ${n()}.")
            npc(ChatAnim.THINKING, "In any case, if there are any 'Miscellanian soldiers', they must have come from somewhere.")
            npc("Ask Advisor Ghrim if he knows who they might be, or where they might have come from.")
            npc("He's a capable advisor, so I'm sure he'll know about any suspicious people.")
            player("I'll do that, your Majesty.")
            exec { player, _ -> RoyalTrouble.advance(player, RoyalTrouble.VB_MISC, M_REPORTED) }
            handOffAfter()

        label("ask_ghrim")
            // not in the transcript: the King's last instruction again
            npc("Ask Advisor Ghrim if he knows who they might be, or where they might have come from.")
            npc("He's a capable advisor, so I'm sure he'll know about any suspicious people.")
            handOffAfter()

        label("permission")
            player(ChatAnim.ASKING, "Your Majesty, how do I get into the dungeons?")
            npc(ChatAnim.ASKING, "The dungeons?")
            npc(ChatAnim.HALF_GUILTY, "Of course, how could I have forgotten?")
            npc("I'm surprised I didn't tell you when you were appointed Regent.")
            player("It's okay, the sailor explained it to me.")
            player("He said that the only new arrivals on the island were some teenagers, who came from Rellekka to visit their relatives.")
            player("Those relatives were living in the houses in the dungeons.")
            npc(ChatAnim.THINKING, "Ah, so you wish to look in the dungeons in case these new arrivals are to blame?")
            npc("I doubt that anyone with Miscellanian relatives would be at fault. However...")
            npc("There is something I need you to do in the dungeons.")
            npc("They are still being excavated, and the dwarven architects are finding new caves as they go. There have been reports of odd sightings in these new caves.")
            npc(ChatAnim.WORRIED, "Perhaps they are monsters, waiting to devour unwary Miscellanians...")
            npc("Whatever they are, I want you to look into it.")
            npc("You are a member of the royal family, after all, so I know I can rely on your help.")
            player("Of course, your Majesty.")
            npc("The guard by the dungeon entrance may not recognise you, since he was only hired recently. Here, take this scroll to show that you have access to the dungeons.")
            exec { player, _ ->
                RoyalTrouble.advance(player, RoyalTrouble.VB_MISC, M_SCROLL)
                if (!inInventory(player, Items.SCROLL_7968)) addItemOrDrop(player, Items.SCROLL_7968)
            }
            item(core.game.node.item.Item(Items.SCROLL_7968), "King Vargas hands you a scroll.")
            npc("You'll find the entrance by the south-east corner of the palace.")
            handOffAfter()

        label("scroll_again")
            npc(ChatAnim.ASKING, "Have you given that scroll to the guard yet?")
            exec { player, _ -> if (!inInventory(player, Items.SCROLL_7968) && !inBank(player, Items.SCROLL_7968)) loadLabel(player, "scroll_lost") }
            player("Not yet, your Majesty.")
            handOffAfter()
        label("scroll_lost")
            player(ChatAnim.HALF_GUILTY, "I seem to have lost it.")
            npc(ChatAnim.ROLLING_EYES, "Honestly... very well, I'll write you another one.")
            exec { player, _ -> addItemOrDrop(player, Items.SCROLL_7968) }
            npc("Try not to lose it this time.")
            handOffAfter()

        label("investigating")
            // not in the transcript: the King between the dungeon and the end of the quest
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            npc(ChatAnim.ASKING, "How are your investigations going, ${n()}?")
            player("Not yet, your Majesty.")
            handOffAfter()

        label("finish")
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            npc(ChatAnim.ASKING, "How are your investigations going, ${n()}?")
            player(ChatAnim.HAPPY, "I've found the people who took the goods from your citizens!")
            npc(ChatAnim.ASKING, "Those Etceterian soldiers?")
            player("They weren't Etceterian soldiers after all.")
            player("They were teenagers from Rellekka who were trying to prove themselves as adults, by starting a war and then bringing about peace.")
            npc(ChatAnim.ASKING, "Why didn't they just go through the trials as usual?")
            npc(ChatAnim.THINKING, "Unless they're the ones that the Council warned me about.")
            npc("Still, I can't believe they'd start a war between Miscellania and Etceteria, just to show they were adults...")
            npc(ChatAnim.ASKING, "But at least you've found the missing goods. Do you have them with you?")
            player("I'm afraid not, your Majesty. There were far too many for me to carry.")
            npc(ChatAnim.SAD, "That's a pity.")
            npc("We'll have to send people down to collect them later, then.")
            player("And I also spoke to Queen Sigrid of Etceteria.")
            player("She gave me a letter for you, which she said was a formal apology.")
            npc(ChatAnim.ASKING, "Oh? Do you have this letter with you?")
            exec { player, _ -> if (!inInventory(player, Items.LETTER_7966)) loadLabel(player, "letter_lost") }
            player("Of course, your Majesty. Here you are.")
            exec { player, _ -> if (!removeItem(player, Items.LETTER_7966)) loadLabel(player, "letter_lost") }
            npc(ChatAnim.THINKING, "Let me see...")
            npc(ChatAnim.AMAZED, "You defeated that sea snake? Sigrid seems rather impressed with that.")
            npc("And the caverns underneath her palace are joined to ours, I see.")
            npc("She thinks we should join forces to develop them for more houses.")
            npc(ChatAnim.THINKING, "Finally... hmm. That's not what I'd have expected from Sigrid.")
            player(ChatAnim.ASKING, "What is it, your Majesty?")
            npc(ChatAnim.HALF_GUILTY, "She, erm, says if I weren't a yeti, she might want to get to know me better.")
            npc("Since we're both warmongering fools, she thinks we'd get on well.")
            npc(ChatAnim.THINKING, "I suppose she has a point there.")
            player(ChatAnim.LAUGH, "Brand's suggestion worked, and I didn't even do anything.")
            npc(ChatAnim.ASKING, "What was that?")
            player("Nothing, your Majesty.")
            player(ChatAnim.ASKING, "Do you want me to give a reply to Queen Sigrid?")
            npc("No, no. I'll think about it for a while.")
            npc("Though I'd like to tell her I'm sorry for calling her a warmongering harpy.")
            npc(ChatAnim.HAPPY, "In the meantime, ${n()}, you have managed to avert a war and bring the culprits to light.")
            npc("The kingdom of Miscellania will have to reward you for this.")
            npc("I hear that the Etceterians are also grateful for your help, and have pledged some of their resources.")
            npc("You can talk to Ghrim to deal with those, just as before.")
            exec { player, _ -> if (!RoyalTrouble.done(player)) finishQuest(player, Quests.ROYAL_TROUBLE) }
        label("letter_lost")
            player(ChatAnim.HALF_GUILTY, "Er, I had it, but I seem to have lost it.")
            npc("You'd better ask Sigrid to write you another one, then.")
            npc("I'd like to see what she has to say.")

        label("post")
            exec { player, _ -> setAttribute(player, "royal:n", RoyalTrouble.name(player)) }
            npc(ChatAnim.HAPPY, "Thank you for your work in bringing peace back to these islands, ${n()}.")
            npc("I hear that the Etceterians have also pledged to give you some of their resources, as thanks for preventing war once again.")
            npc(ChatAnim.ASKING, "How is the kingdom faring?")
            player("Everything is fine, your Majesty.")
            npc("Remember, speak to Ghrim if you require assistance.")
            handOffAfter()
    }

    /** The regent's Fremennik name, fixed when the talk starts (a labeller's text is read again at every line). */
    private fun n(): String = player?.let { getAttribute(it, "royal:n", RoyalTrouble.name(it)) } ?: "regent"
}

class GhrimDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }

        label("start")
            npc("Greetings, Your Royal Highness.")
            options(
                DialogueOption("owner", "How is the Kingdom faring?", skipPlayer = true),
                DialogueOption("owner", "How do I manage the kingdom?", skipPlayer = true),
                DialogueOption("doing", "What am I meant to be doing again?"),
                DialogueOption("happening", "Has anything been happening in the kingdom recently?")
            )
        label("doing")
            npc("Dealing with all the little troubles that come up from time to time, Your Royal Highness.")
            npc("Such as the predicament we are now in.")
            player(ChatAnim.ASKING, "What do you mean?")
            player(ChatAnim.ASKING, "Has anything been happening in the kingdom recently?")
            goto("happening_npc")
        label("happening")
            goto("happening_npc") // a label is a stage of its own: the lines above it do not run on into it
        label("happening_npc")
            npc("Interesting that you should ask that, Your Royal Highness.")
            npc(ChatAnim.WORRIED, "You see, the people are worried that war will break out again.")
            npc("King Vargas has found himself with little to do now that you are the regent. He intended, at first, to return to adventuring.")
            npc(ChatAnim.HALF_GUILTY, "Unfortunately, we still have not had the doors to the throne room enlarged so that he can leave...")
            player(ChatAnim.ASKING, "So, what has he been doing?")
            npc("He has been trying to rule once more, in your absence. However, he has once again quarrelled with the Queen of Etceteria.")
            npc(ChatAnim.WORRIED, "The two of them have been writing letters to each other, threatening to raise armies and declare war on each other once more!")
            player("I see.")
            npc("Your Royal Highness, I suggest that you deal with this matter and reconcile the two of them again. Such a quarrel is not good for Miscellania.")
            exec { player, _ -> if (!player.questRepository.getQuest(Quests.ROYAL_TROUBLE)!!.hasRequirements(player)) loadLabel(player, "cannot") }
            options(
                DialogueOption("yes", "Yes.", "Very well, I'll sort it out."),
                DialogueOption("no", "No.", "No, I don't have the time at the moment."),
                title = "Start the Royal Trouble quest?"
            )
        label("yes")
            exec { player, _ -> startQuest(player, Quests.ROYAL_TROUBLE) }
            npc(ChatAnim.HAPPY, "Thank you, Your Royal Highness.")
            npc("I suggest you talk to the prince and princess to find out more about the situation.")
            exec { player, _ -> if (!RoyalTrouble.partnerIsAstrid(player)) loadLabel(player, "yes_brand") }
            npc("Princess Astrid has been asking after you. She would very much like to see you once again.")
        label("yes_brand")
            npc("Prince Brand has been asking after you. He would very much like to see you once again.")
        label("no")
            npc("You are the regent of this kingdom, Your Royal Highness. I would urge you to reconsider.")
            npc("However, you are also a busy hero, and thus I understand your reluctance.")
        label("cannot")
            // not in the transcript: the quest needs 40 Agility and 40 Slayer, boostable
            npc("Before you take this on, Your Royal Highness, you will need to be agile enough for the caves under the castle, and to know something of slaying monsters.")

        label("started")
            npc("Greetings, Your Royal Highness.")
            options(
                DialogueOption("owner", "How is the Kingdom faring?", skipPlayer = true),
                DialogueOption("owner", "How do I manage the kingdom?", skipPlayer = true),
                DialogueOption("started_doing", "What am I meant to be doing again?")
            )
        label("started_doing")
            npc("Talking to the Prince and Princess, Your Royal Highness. I believe they have something to ask you.")

        label("sailor")
            npc("Greetings, Your Royal Highness.")
            options(
                DialogueOption("asked", "King Vargas asked me to talk to you."),
                DialogueOption("owner", "How is the Kingdom faring?", skipPlayer = true),
                DialogueOption("owner", "How do I manage the kingdom?", skipPlayer = true),
                DialogueOption("sailor_doing", "What am I meant to be doing again?"),
                title = "Select an option"
            )
        label("sailor_doing")
            npc("...I believe the King asked you to talk to me, Your Royal Highness.")
            player("Yes, that's right.")
            goto("asked_player")
        label("asked")
            goto("asked_player") // a label is a stage of its own: the lines above it do not run on into it
        label("asked_player")
            player("King Vargas asked me to talk to you.")
            player("He said you might know more about the missing goods.")
            npc(ChatAnim.SUSPICIOUS, "I'm not sure what you're implying, Your Royal Highness.")
            player(ChatAnim.HALF_GUILTY, "Er... that you could advise me where to look for them?")
            npc("Ah, of course.")
            npc("Assuming that nobody presently living in Miscellania would have taken them,")
            npc("it is of course likely that someone from outside took them.")
            npc("The sailor who brought you here from the mainland would be the first to see any suspicious visitors.")
            npc("I suggest you ask him about recent arrivals to the island.")
            exec { player, _ -> RoyalTrouble.advance(player, RoyalTrouble.VB_MISC, M_GHRIM) }

        label("scroll")
            npc("Greetings, Your Royal Highness.")
            options(
                DialogueOption("owner", "How is the Kingdom faring?", skipPlayer = true),
                DialogueOption("owner", "How do I manage the kingdom?", skipPlayer = true),
                DialogueOption("scroll_doing", "What am I meant to be doing again?"),
                title = "Select an option"
            )
        label("scroll_doing")
            npc("Showing the dungeon guard that you have permission to enter, Your Royal Highness.")

        label("owner")
            handOffAfter()
    }
}

/** Prince Brand and Princess Astrid: the plan, the reminder and the congratulations. */
class HeirDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }

        label("brand_plan")
            exec { player, _ -> if (!RoyalTrouble.partnerIsAstrid(player)) loadLabel(player, "brand_partner") }
            player("Good day, your Highness.")
            npc(NPCs.PRINCE_BRAND_1371, "Good day, ${n()}. Have you come to see my sister?")
            player("Yes, Advisor Ghrim said I should talk to both of you about recent events in the kingdom.")
            goto("brand_ask")
        label("brand_partner")
            player(ChatAnim.HAPPY, "Hello, dear.")
            npc(ChatAnim.HAPPY, NPCs.PRINCE_BRAND_1371, "Welcome back, dear!")
            npc(ChatAnim.SAD, NPCs.PRINCE_BRAND_1371, "I'm afraid I haven't managed to find a priest for our marriage yet.")
            player(ChatAnim.SAD, "That's a pity.")
            player("Oh, Advisor Ghrim said I should talk to you and the Princess about recent events in the kingdom.")
            goto("brand_ask")
        label("brand_ask")
            npc(NPCs.PRINCE_BRAND_1371, "I'll ask Father if he minds us discussing this in the throne room for a while.")
            exec { player, _ -> RoyalTroubleCutscenes.ThroneRoom(player, brandLed = true).start() }

        label("astrid_plan")
            exec { player, _ -> if (RoyalTrouble.partnerIsAstrid(player)) loadLabel(player, "astrid_partner") }
            player("Good day, your Highness.")
            npc(NPCs.PRINCESS_ASTRID_1372, "Good day, ${n()}. Have you come to see my brother?")
            player("Yes, Advisor Ghrim said I should talk to both of you about recent events in the kingdom.")
            goto("astrid_ask")
        label("astrid_partner")
            player(ChatAnim.HAPPY, "Hello, dear.")
            npc(ChatAnim.HAPPY, NPCs.PRINCESS_ASTRID_1372, "Welcome back, dear!")
            npc(ChatAnim.SAD, NPCs.PRINCESS_ASTRID_1372, "I'm afraid I haven't managed to find a priest for our marriage yet.")
            player(ChatAnim.SAD, "That's a pity.")
            player("Oh, Advisor Ghrim said I should talk to you and the Prince about recent events in the kingdom.")
            goto("astrid_ask")
        label("astrid_ask")
            npc(NPCs.PRINCESS_ASTRID_1372, "I'll ask Father if he minds us discussing this in the throne room for a while.")
            exec { player, _ -> RoyalTroubleCutscenes.ThroneRoom(player, brandLed = false).start() }

        label("peace_yet")
            npc(ChatAnim.ASKING, "Have you managed to make peace between my father and Queen Sigrid yet?")
            player("Not quite yet.")
            exec { player, npc -> if (isPartner(player, npc)) RoyalTroubleDialogues.handOff(player, npc) }

        label("post")
            exec { player, npc -> setAttribute(player, "royal:n", if (isPartner(player, npc)) "dear" else RoyalTrouble.name(player)) }
            npc(ChatAnim.HAPPY, "I hear you made peace between our kingdom and Etceteria once more. Well done, ${n()}.")
            exec { player, npc -> if (isPartner(player, npc)) runTask(player, 1) { RoyalTroubleDialogues.handOff(player, npc) } }
    }

    private fun isPartner(player: Player, npc: NPC) = (npc.id == NPCs.PRINCESS_ASTRID_1372) == RoyalTrouble.partnerIsAstrid(player)
    private fun n(): String = player?.let { getAttribute(it, "royal:n", RoyalTrouble.name(it)) } ?: "regent"
}

class SigridDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            setAttribute(player, "royal:n", RoyalTrouble.name(player))
            loadLabel(player, start)
        }

        label("pre")
            player("Your Majesty...")
            npc(ChatAnim.ANGRY, "Vargas, you irritating fool. 'Warmongering harpy', indeed!")
            player(ChatAnim.ASKING, "Sorry?")
            npc("Oh, I apologise. I was merely thinking out loud.")
            player("How is your kingdom faring?")
            npc("It could be better. Now, if you don't mind, I'm rather busy.")
            player("Very well, your Majesty.")

        label("first")
            player(ChatAnim.ASKING, "Your Majesty, do you have a moment?")
            npc(ChatAnim.ANGRY, "Incompetent! I'll give him 'incompetent'...")
            npc(ChatAnim.ASKING, "Yes, what is it?")
            player("I hear from King Vargas that relations between Etceteria and Miscellania are none too cordial at the moment.")
            npc(ChatAnim.ANGRY, "Of course not!")
            npc(ChatAnim.ANGRY, "That idiot Vargas has decided to take a hand in ruling Miscellania, even though he'd handed it over to you, and now he's declared war on Etceteria again!")
            npc(ChatAnim.HALF_GUILTY, "I suppose all those insults I made about his parentage can't have helped the matter...")
            npc(ChatAnim.ANGRY, "Even so, that doesn't excuse what he did to my citizens!")
            player(ChatAnim.ASKING, "What happened, your Majesty?")
            npc("My citizens have told me that items of theirs have been taken, and I'm sure that Vargas is behind it.")
            npc("Since you're the one who's supposed to be ruling Miscellania, you should sort it out.")
            options(
                DialogueOption("duty", "Of course, it's my duty.", skipPlayer = true),
                DialogueOption("not_fault", "Of course not, it's not my fault.")
            )
        label("not_fault")
            npc(ChatAnim.ANGRY, "What sort of Regent of Miscellania do you call yourself?")
            npc(ChatAnim.ANNOYED, "Of course it's your fault. You rule the country now.")
            player(ChatAnim.SAD, "I suppose you're right...")
            goto("duty")
        label("duty")
            exec { player, _ -> RoyalTrouble.advance(player, RoyalTrouble.VB_ETC, E_ASKED) }
            npc("I'm glad you understand.")
            npc("If you talk to the citizens of Etceteria, they will tell you exactly what happened.")
            npc("I would find out for myself, but the pressures of ruling are immense, and I would never have the time free.")

        label("ask_citizens")
            // not in the transcript: the Queen's instruction again until a citizen has been asked
            npc("If you talk to the citizens of Etceteria, they will tell you exactly what happened.")
            npc("I would find out for myself, but the pressures of ruling are immense, and I would never have the time free.")

        label("returning")
            npc(ChatAnim.ASKING, "Have you talked to the citizens yet, ${n()}?")
            player("I've talked to the Miscellanian citizens as well as the Etceterians.")
            npc(ChatAnim.ASKING, "What exactly happened?")
            player("The Etceterian citizens said that Miscellanian soldiers came to their houses and demanded tribute...")
            npc(ChatAnim.ANGRY, "Just as I suspected! Vargas, you treacherous snake!")
            player("...and the Miscellanian citizens said that the Etceterian army marched into their fields and demanded tithes!")
            npc(ChatAnim.AMAZED, "What?")
            npc(ChatAnim.FURIOUS, "Now I see his plan! Vargas isn't content with simply arguing; he wants to start a war even if it means swindling his own citizens!")
            player("Your Majest-")
            npc(ChatAnim.ANGRY, "Etceterian army? There hasn't been one for centuries! These Miscellanian soldiers of his must have disguised themselves.")
            player("If I may-")
            npc("And since Vargas shouldn't even be ruling now, it's your responsibility to deal with this.")
            npc("The one who should sort this out is you.")
            exec { player, _ ->
                RoyalTrouble.advance(player, RoyalTrouble.VB_ETC, E_REPORTED)
                RoyalTrouble.setVb(player, VB_ETC_UNSURE, 1)
            }
            options(
                DialogueOption("suppose", "I suppose so...", "I suppose you're right."),
                DialogueOption("me", "Me?")
            )
        label("me")
            npc("It's one of the hazards of ruling a country, ${n()}.")
            player("I suppose you're right.")
        label("suppose")

        label("items_yet")
            npc(ChatAnim.ASKING, "Have you found those stolen items yet?")
            player("Not yet, your Majesty.")
            npc("You'd better hurry and look for them.")
            npc(ChatAnim.WORRIED, "We don't know what Vargas might be planning next!")

        label("box")
            player("I've talked to the Miscellanian citizens as well as the Etceterians.")
            npc(ChatAnim.ASKING, "What exactly happened?")
            player("The Etceterian citizens said that Miscellanian soldiers came to their houses and demanded tribute...")
            npc(ChatAnim.ANGRY, "Just as I suspected! Vargas, you treacherous snake!")
            player("...and the Miscellanian citizens said that the Etceterian army marched into their fields and demanded tithes!")
            npc(ChatAnim.AMAZED, "What?")
            npc(ChatAnim.FURIOUS, "Now I see his plan! Vargas isn't content with simply arguing; he wants to start a war even if it means swindling his own citizens!")
            player("Your Majest-")
            npc(ChatAnim.ANGRY, "Etceterian army? There hasn't been one for centuries! These Miscellanian soldiers of his must have disguised themselves.")
            player("If I may-")
            npc(ChatAnim.FURIOUS, "If he wants an Etceterian army, then we'll have to raise one!")
            player(ChatAnim.ANGRY, "Your Majesty!")
            npc(ChatAnim.ASKING, "What is it?")
            player("I've found out what caused all these problems.")
            player("A group of teenagers from Rellekka came to Etceteria to prove themselves as adults.")
            player("They said they tried to start a war, which they'd then stop, and be hailed as peacemakers.")
            player("They were the ones who disguised themselves as soldiers!")
            npc(ChatAnim.THINKING, "Hmm...")
            npc("That explains what the citizens said about armies, I suppose.")
            npc(ChatAnim.ASKING, "But what about the items that went missing?")
            player("Well, there was a minor problem involving a sea snake...")
            player("But I dealt with it, and got the items back.")
            npc(ChatAnim.HAPPY, "Finally, a ruler of Miscellania who's willing to do something for his neighbours.")
            npc(ChatAnim.ASKING, "Do you have the items with you?")
            exec { player, _ -> if (!inInventory(player, Items.HEAVY_BOX_7959)) loadLabel(player, "box_lost") }
            player("Yes, I have them here.")
            exec { player, _ -> if (!removeItem(player, Items.HEAVY_BOX_7959)) loadLabel(player, "box_lost") else RoyalTrouble.advance(player, RoyalTrouble.VB_ETC, E_BOX) }
            npc(ChatAnim.HAPPY, "Thank you, ${n()}. You've shown yourself to be an excellent diplomat and warrior - not a combination that comes naturally to many.")
            npc("My citizens would like their items back, of course. One of my guards will deal with the items for you, and you will be provided with a suitable reward.")
            npc("Finally... I have a letter that I would like you to give to Vargas. This war was a mistake, and I've made a formal apology.")
            player("I'll make sure to give it to him, your Majesty.")
            npc(ChatAnim.HAPPY, "Thank you for all your help, ${n()}. To show our gratitude, the woodcutters and other workers of Etceteria have pledged to add a proportion of what they produce to your treasury.")
            exec { player, _ ->
                if (RoyalTrouble.etc(player) < E_DONE) {
                    RoyalTrouble.advance(player, RoyalTrouble.VB_ETC, E_DONE)
                    addItemOrDrop(player, Items.LETTER_7966)
                    platform.market.CoinFlow.pay(player, "quests", 20000)
                }
            }
            item(core.game.node.item.Item(Items.LETTER_7966), "Queen Sigrid gives you a letter and 20,000 coins.")
            npc("Now that you've finished giving these items back, please give my letter to Vargas.")
        label("box_lost")
            player(ChatAnim.HALF_GUILTY, "...I must have dropped the box on my way out of the dungeons.")
            npc(ChatAnim.ROLLING_EYES, "*sigh* Well, if you ask the guard at the entrance to the dungeon, he might have picked it up.")
            npc("Of course, he won't know what it's for, so you'd better bring it back here once you find it.")
            player("I shall do, your Majesty.")

        label("letter_again")
            npc("I'm glad you've found my citizens' missing items, ${n()}. Have you had a chance to give Vargas my letter?")
            exec { player, _ -> if (!inInventory(player, Items.LETTER_7966) && !inBank(player, Items.LETTER_7966)) loadLabel(player, "letter_lost") }
            player("Not yet, your Majesty.")
            npc(ChatAnim.SAD, "Oh, that's a pity.")
            npc("Hurry up and give it to him, please. It means we can formally declare peace again.")
        label("letter_lost")
            player(ChatAnim.HALF_GUILTY, "I'm afraid I've lost it.")
            npc("Very well, I'll write another. Try to take better care of this one.")
            exec { player, _ -> addItemOrDrop(player, Items.LETTER_7966) }

        label("post")
            npc(ChatAnim.HAPPY, "Thank you for all your help, ${n()}. It's good to know that the Regent of Miscellania is willing to help his neighbours.")
            player("You're welcome, your Majesty.")
    }

    private fun n(): String = player?.let { getAttribute(it, "royal:n", RoyalTrouble.name(it)) } ?: "regent"
}

class SailorDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }
        label("sailor")
            options(
                DialogueOption("ride", "Hello. Can I get a ride on your ship?", skipPlayer = true),
                DialogueOption("looking", "I'm looking for a sailor..."),
                title = "Select an option"
            )
        label("looking")
            npc(ChatAnim.HAPPY, "You've found one here. Can I help you?")
            player("The King's advisor said I should talk to you. He said there have been some suspicious people arriving recently.")
            npc(ChatAnim.HALF_ROLLING_EYES, "Well, I don't know of any suspicious people... Advisor Ghrim can be rather paranoid about these things sometimes.")
            player(ChatAnim.ASKING, "Oh. Has anyone visited the island recently, then?")
            npc("Nobody apart from you, and those kids from Rellekka.")
            player(ChatAnim.ASKING, "What kids from Rellekka?")
            npc("Five of them came over here a few weeks ago. They said they were here to see relatives in the dungeons, and they were visiting from the mainland.")
            player(ChatAnim.AMAZED, "I didn't realise the King kept people in his dungeons.")
            player(ChatAnim.AMAZED, "I didn't know Miscellania even HAD dungeons.")
            npc("They've not been used to keep prisoners for a long time. But since the war ended, we've had more people visiting the island.")
            npc("Some of them decided they wanted to stay, so we've had to find somewhere for them to live...")
            npc("Only the weather on Miscellania is terrible, and nobody could build houses that would stand up to a strong wind. Etceteria is just the same.")
            player(ChatAnim.ASKING, "So you decided to live in the dungeons instead?")
            npc("Well, of course, they had to be enlarged first. There are still some dwarves working there, making more of the dungeons inhabitable before they move over to work in Etceteria.")
            npc("If you're looking for those kids from Rellekka, you'll find them in those dungeons.")
            npc(ChatAnim.ASKING, "Why are you surprised about this, though? I thought you'd become the Regent.")
            player("I'm still an adventurer, and I can't be everywhere in Gielinor...")
            exec { player, _ -> RoyalTrouble.advance(player, RoyalTrouble.VB_MISC, M_SAILOR) }
        label("ride")
            handOffAfter()
    }
}

/** The dungeon guard by the castle (3941) and the guard by the hole in Etceteria (3942). */
class GuardDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }

        label("guard_entrance")
            npc("Sorry, but nobody's allowed down there by order of the King.")
            player(ChatAnim.ANGRY, "But I'm the Regent! I order you to let me go down there.")
            npc(ChatAnim.SUSPICIOUS, "You're the Regent? Well, I didn't vote for you.")
            npc("Sorry, 'Regent', nobody can go into the dungeons without the King's say-so.")
            exec { player, _ -> if (inInventory(player, Items.SCROLL_7968)) loadLabel(player, "scroll") }
            player(ChatAnim.ASKING, "What'll it take to convince you that I'm really the Regent?")
            npc("If the King came and told me, then I'd believe it.")
            npc("Or, if he can't come here himself, I suppose a royal proclamation would be fine.")
            player(ChatAnim.ASKING, "A royal proclamation?")
            player(ChatAnim.ASKING, "Does he have to shout it from the battlements, or something like that?")
            npc("No, just his signature and a statement saying you're really the Regent would do.")
        label("scroll")
            player("Look, the King gave me a scroll saying I have access to the dungeons. I have it right here.")
            npc("Let's have a look, then.")
            player("Here you go.")
            npc(ChatAnim.THINKING, "Hmm... all seems to be in order.")
            npc("All right, your Highness, you're free to go down there.")
            npc("Try not to be eaten by monsters.")
            exec { player, _ -> setAttribute(player, RoyalTroubleListeners.ATTR_GUARD_OK, true) }

        label("guard_hole")
            exec { player, _ -> if (!inInventory(player, Items.HEAVY_BOX_7959) && !inBank(player, Items.HEAVY_BOX_7959)) loadLabel(player, "box_lost") }
            npc("I'm surprised you managed to get out of there without breaking any bones.")
            npc("Still, I can't let you go back down there until the Queen says it's safe.")
        label("box_lost")
            player(ChatAnim.ASKING, "I don't suppose you've seen a large box around here, have you?")
            npc("Oh, so this is yours? You must have dropped it around here.")
            exec { player, _ -> addItemOrDrop(player, Items.HEAVY_BOX_7959) }
            npc("Seems rather heavy. Take better care of it this time.")
    }
}

/** Thorodin and Donal in the dungeon. */
class DwarfDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            setAttribute(player, "royal:greet", if (player.isMale) "Good day, sir." else "Good day, madam.")
            loadLabel(player, start)
        }

        label("thorodin_first")
            npc(ChatAnim.OLD_DEFAULT, greet())
            options(DialogueOption("t1", "What are you doing down here?"), DialogueOption("good_day", "Good day."))
        label("t1")
            npc(ChatAnim.OLD_DEFAULT, "We're extending the cave so more people can live in it.")
            npc(ChatAnim.OLD_DEFAULT, "These Miscellanians aren't so bad. They appreciate the benefits of living underground.")
            player(ChatAnim.ASKING, "...such as?")
            npc(ChatAnim.OLD_DEFAULT, "You don't get rained on, for example.")
            npc(ChatAnim.OLD_DISTRESSED, "Of course, there are some problems, like the monsters Donal saw...")
            player(ChatAnim.AMAZED, "Someone saw a monster?")
            player(ChatAnim.ASKING, "Could you tell me more? The King asked me to investigate.")
            npc(ChatAnim.OLD_DEFAULT, "One of the other dwarves who was working with us saw it. His name's Donal.")
            npc(ChatAnim.OLD_DEFAULT, "He went further into the caves to plan our excavations, and a while later he came out shaking.")
            npc(ChatAnim.OLD_DEFAULT, "He's been in the inn ever since.")
            exec { player, _ -> RoyalTrouble.advance(player, RoyalTrouble.VB_MISC, M_THORODIN) }

        label("thorodin_before")
            npc(ChatAnim.OLD_DEFAULT, greet())
            options(DialogueOption("t2", "What are you doing down here?"), DialogueOption("good_day", "Good day."))
        label("t2")
            npc(ChatAnim.OLD_DEFAULT, "We're extending the cave so more people can live in it.")
            npc(ChatAnim.OLD_DEFAULT, "These Miscellanians aren't so bad. They appreciate the benefits of living underground.")
            player(ChatAnim.ASKING, "...such as?")
            npc(ChatAnim.OLD_DEFAULT, "You don't get rained on, for example.")
            npc(ChatAnim.OLD_DEFAULT, "Have you spoken to Donal?")
            player("Not yet, no.")
            npc(ChatAnim.OLD_DEFAULT, "Well, if you want to hear stories about monsters, he's the best one to ask.")

        label("thorodin_after")
            npc(ChatAnim.OLD_DEFAULT, greet())
            options(DialogueOption("t3", "What are you doing down here?"), DialogueOption("good_day", "Good day."))
        label("t3")
            npc(ChatAnim.OLD_DEFAULT, "We're extending the cave so more people can live in it.")
            npc(ChatAnim.OLD_DEFAULT, "These Miscellanians aren't so bad. They appreciate the benefits of living underground.")
            player(ChatAnim.ASKING, "...such as?")
            npc(ChatAnim.OLD_DEFAULT, "Not getting rained on, for example.")
            npc(ChatAnim.OLD_DEFAULT, "Have you spoken to Donal?")
            player("I have. The monster he talked about could be in the caves nearby.")
            npc(ChatAnim.OLD_DEFAULT, "You'd better get in there and do something about it, then.")
            player("It's not safe. I need to shore up the walls before I can go through.")

        label("good_day")

        label("donal_first")
            npc(ChatAnim.OLD_DEFAULT, "What do you want?")
            player(ChatAnim.ASKING, "What are you doing down in these caves?")
            npc(ChatAnim.OLD_DEFAULT, "I'm waiting to work on the excavations...")
            npc(ChatAnim.OLD_DISTRESSED, "...though I don't really want to start digging again.")
            player(ChatAnim.ASKING, "Why not? I thought digging was something dwarves were good at.")
            npc(ChatAnim.OLD_DISTRESSED, "Not with monsters like that one in those caves.")
            npc(ChatAnim.OLD_DISTRESSED, "It had huge teeth and flaming red eyes, and was almost the size of the tunnel!")
            npc(ChatAnim.OLD_DISTRESSED, "If it attacks the town...")
            npc(ChatAnim.OLD_DEFAULT, "Are you an adventurer, by any chance?")
            player("Adventurer and Regent of Miscellania.")
            npc(ChatAnim.OLD_DEFAULT, "In that case, could you go and deal with that monster?")
            npc(ChatAnim.OLD_DISTRESSED, "I don't want to have to face it again if it attacks the town.")
            options(
                DialogueOption("best", "Of course. Dealing with monsters is what I do best!"),
                DialogueOption("bother", "Why bother? It can't get through solid rock."),
                title = "Select an option"
            )
        label("bother")
            npc(ChatAnim.OLD_DISTRESSED, "That's what I thought, until I saw the sheer size of it. This thing probably MADE the tunnels!")
            player(ChatAnim.WORRIED, "And you're sending me in to deal with it alone?")
            npc(ChatAnim.OLD_DEFAULT, "I've heard stories from the Miscellanians. If you're the Regent, you must be quite a strong hero.")
            npc(ChatAnim.OLD_HAPPY, "So what are you worried about? You probably eat monsters like that for breakfast!")
            player(ChatAnim.HALF_GUILTY, "I wouldn't put it quite like that...")
            player("But I'll help you after all. Now, how do I find this monster?")
            goto("best")
        label("best")
            npc(ChatAnim.OLD_DEFAULT, "You'll need to get into the other caves first, of course.")
            npc(ChatAnim.OLD_DEFAULT, "There's a crack in the wall where the others are digging, but the rocks are loose, and can fall on you if you're not careful.")
            npc(ChatAnim.OLD_DEFAULT, "I can give you a mining prop to keep them from falling, if you give me a minute to find it...")
            player(ChatAnim.ASKING, "Okay, so all I have to do is get through that wall?")
            npc(ChatAnim.OLD_DEFAULT, "No, after that the only way you can get further is climbing up onto a high ledge, then crawling through a tunnel.")
            npc(ChatAnim.OLD_DISTRESSED, "But the walls are slippery...")
            npc(ChatAnim.OLD_SAD, "...and I think I might have broken the lift when I fell off it on my way back.")
            npc(ChatAnim.OLD_DEFAULT, "You'll probably need to fix the lift - I doubt you'd be able to climb.")
            player(ChatAnim.ASKING, "And the monster's behind that tunnel?")
            npc(ChatAnim.OLD_DEFAULT, "Somewhere behind it. I couldn't get very far, what with the flooding in the tunnel.")
            npc(ChatAnim.OLD_DEFAULT, "There's some rope and some planks near the broken lift - those would probably come in handy.")
            npc(ChatAnim.OLD_HAPPY, "Ah, here's that mining prop. I knew I had it somewhere.")
            exec { player, _ ->
                RoyalTrouble.advance(player, RoyalTrouble.VB_MISC, M_DONAL)
                if (!inInventory(player, Items.MINING_PROP_7958)) addItemOrDrop(player, Items.MINING_PROP_7958)
            }
            npc(ChatAnim.OLD_HAPPY, "Here you go. Good luck with fighting that monster.")

        label("donal_again")
            npc(ChatAnim.OLD_DEFAULT, "What do you want?")
            player(ChatAnim.THINKING, "Just wondering if you were still here.")
            npc(ChatAnim.OLD_DEFAULT, "Of course I'm still here.")
            npc(ChatAnim.OLD_DISTRESSED, "I'm not going near that crack in the wall again.")
            npc(ChatAnim.OLD_DISTRESSED, "Rock falls and so on are fine, but sea monsters in caves - never!")
            exec { player, _ ->
                val lost = RoyalTrouble.vb(player, VB_PROP) == 0 && !inInventory(player, Items.MINING_PROP_7958) && !inBank(player, Items.MINING_PROP_7958)
                if (!lost) loadLabel(player, "end_donal")
            }
            player(ChatAnim.HALF_GUILTY, "I've lost that mining prop you gave me...")
            npc(ChatAnim.OLD_HAPPY, "Lucky I have a spare, isn't it?")
            exec { player, _ -> addItemOrDrop(player, Items.MINING_PROP_7958) }
            npc(ChatAnim.OLD_HAPPY, "Here you go. Good luck with fighting that monster.")
        label("end_donal")
    }

    private fun greet(): String = player?.let { getAttribute(it, "royal:greet", "Good day.") } ?: "Good day."
}

/** The workers of Miscellania, the citizens of Etceteria, and the people of the underground town during the quest. */
class CitizenDialogue(private val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            setAttribute(player, "royal:greet", if (player.isMale) "Good day, sir." else "Good day, madam.")
            loadLabel(player, start)
        }

        label("misc_worker")
            npc("Good day, Your Royal Highness.")
            exec { _, npc ->
                when (npc.id) {
                    NPCs.LUMBERJACK_LEIF_1395 -> loadLabel(player!!, "leif")
                    NPCs.MINER_MAGNUS_1396 -> loadLabel(player!!, "magnus")
                }
            }
            player(ChatAnim.ASKING, "King Vargas tells me that things have been going missing from the kingdom. Can you tell me anything about this?")
            npc(ChatAnim.AMAZED, "You mean you hadn't heard, Your Royal Highness? Etceterian soldiers came and demanded tithes from us.")
            goto("misc_tail")
        label("leif")
            npc(ChatAnim.AMAZED, "You hadn't heard about it, Your Royal Highness? Etceterian soldiers came and demanded tithes from us.")
            goto("misc_tail")
        label("magnus")
            npc(ChatAnim.AMAZED, "You mean you don't know, Your Royal Highness? Etceterian soldiers came and demanded tithes from us.")
            goto("misc_tail")
        label("misc_tail")
            npc(ChatAnim.ANGRY, "You're the only person we give any of our goods to, so we refused, and found the next day that some of our goods had been stolen.")
            exec { player, _ -> RoyalTrouble.setVb(player, VB_MISC_TOLD, 1) }

        label("etc_${NPCs.MATILDA_1365}")
            player("Excuse me...")
            npc(ChatAnim.ASKING, "Yes?")
            player(ChatAnim.ASKING, "Queen Sigrid tells me that things have been going missing from the kingdom. Can you tell me anything about this?")
            npc(ChatAnim.AMAZED, "You haven't heard about that until now?")
            npc("I'm surprised.")
            npc("Well, Miscellanian soldiers came and asked for tribute.")
            npc(ChatAnim.ANGRY, "When I told them to leave, they came back the next day and stole my hat!")
            npc(ChatAnim.SAD, "It was a wonderful hat. Mithril-reinforced, you see, and with a special splitbark brim to keep the sun off.")
            npc(ChatAnim.ASKING, "Could you please get it back for me?")
            goto("etc_tail")
        label("etc_${NPCs.HELGA_1364}")
            player("Excuse me...")
            npc(ChatAnim.ASKING, "Yes, can I help you?")
            player(ChatAnim.ASKING, "Queen Sigrid tells me that things have been going missing from the kingdom. Can you tell me anything about this?")
            npc(ChatAnim.SUSPICIOUS, "You're the regent of Miscellania, aren't you?")
            npc(ChatAnim.ANNOYED, "I'm surprised you didn't know about your own soldiers demanding tribute from us.")
            npc(ChatAnim.ANGRY, "I told them to go away, but the next day I found that they'd stolen my small shield!")
            npc(ChatAnim.WORRIED, "How am I supposed to defend the house without it?")
            npc(ChatAnim.SAD, "And what am I going to use as a fruit bowl in the meantime?")
            npc("Please sort out your soldiers, and get my shield back to me.")
            goto("etc_tail")
        label("etc_${NPCs.ASHILD_1366}")
            player("Excuse me...")
            npc(ChatAnim.ASKING, "What is it?")
            player(ChatAnim.ASKING, "Queen Sigrid tells me that things have been going missing from the kingdom. Can you tell me anything about this?")
            npc(ChatAnim.FURIOUS, "Curse those Miscellanian soldiers!")
            npc(ChatAnim.ANGRY, "They came and demanded tribute, and even though I told them to go away, they came back at night and stole my farming tools!")
            npc(ChatAnim.SAD, "Without my trowel and fork, I can't do anything to keep the weeds from the farming patch.")
            npc("Please, find my tools again, so I can get back to work.")
            goto("etc_tail")
        label("etc_${NPCs.MOLDOF_1363}")
            player("Excuse me...")
            npc(ChatAnim.ASKING, "What is it?")
            player(ChatAnim.ASKING, "Queen Sigrid tells me that things have been going missing from the kingdom. Can you tell me anything about this?")
            npc(ChatAnim.AMAZED, "You didn't know about it?")
            npc("Miscellanian soldiers came here a few days ago, saying they wanted us to pay tribute.")
            npc("Of course, I told them to leave.")
            npc(ChatAnim.ANGRY, "But in the morning, I found they'd stolen my quiver of arrows!")
            npc("They're not very valuable arrows, but I need them to do my job. Could you get them back for me?")
            goto("etc_tail")
        label("etc_${NPCs.ARNOR_1361}")
            player("Excuse me...")
            npc(ChatAnim.ASKING, "Yes, what is it?")
            player(ChatAnim.ASKING, "Queen Sigrid tells me that things have been going missing from the kingdom. Can you tell me anything about this?")
            npc(ChatAnim.AMAZED, "You mean you haven't heard?")
            npc("Only a few days ago, we had Miscellanian soldiers come round and ask for tribute.")
            npc("I told them to get lost, of course...")
            npc(ChatAnim.ANGRY, "...but when I woke up the next morning, they'd stolen my sword!")
            npc(ChatAnim.SAD, "Could you get it back for me? I doubt it can cut anything, but it once belonged to my great-grandfather.")
            npc("So it's a family heirloom, you see.")
            goto("etc_tail")
        label("etc_tail")
            player("I'll see what I can do.")
            exec { player, _ -> RoyalTrouble.setVb(player, VB_ETC_TOLD, 1) }

        label("town_${NPCs.HALLA_3921}")
            npc(ChatAnim.FRIENDLY, "Welcome to Miscellania's first clothing store! We sell clothing made especially for Fremenniks and Dwarves.")
            npc(ChatAnim.ASKING, "Can I help you with anything, Your Royal Highness?")
            options(
                DialogueOption("shop", "I'd like to look at what you have for sale."),
                DialogueOption("none", "No thank you, I'm fine."),
                DialogueOption("halla_living", "What's it like living down here?")
            )
        label("halla_living")
            npc("It's very spacious. One of the dwarves said that the caves go on for miles!")
            npc(ChatAnim.WORRIED, "I don't like these rumours I've heard about the other caves, though.")
            player(ChatAnim.ASKING, "What rumours?")
            npc(ChatAnim.WORRIED, "They say there might be monsters in there. You'd best talk to the dwarves who are excavating - they'd know about these stories.")

        label("town_${NPCs.OSVALD_3923}")
            npc(ChatAnim.FRIENDLY, "Welcome to the Miscellania food store. We've only opened recently.")
            npc(ChatAnim.ASKING, "Would you like to buy anything, your Royal Highness?")
            options(
                DialogueOption("shop", "Could you show me what you have for sale?"),
                DialogueOption("none", "No thank you, I don't need food just now."),
                DialogueOption("osvald_living", "What's it like living down here?")
            )
        label("osvald_living")
            npc(ChatAnim.HAPPY, "The town's growing larger, and business is doing well.")
            npc(ChatAnim.WORRIED, "I'm worried about the stories I've heard about monsters, though.")
            player(ChatAnim.ASKING, "What stories about monsters?")
            npc(ChatAnim.WORRIED, "I heard that one of the dwarves saw monsters in the other caves!")
            npc("I don't know more than that, so you'd have to ask the dwarves.")

        label("town_${NPCs.FINN_3922}")
            npc(ChatAnim.FRIENDLY, "Can I help you, your Royal Highness?")
            options(
                DialogueOption("shop", "Yes please. What are you selling?"),
                DialogueOption("none", "No thanks."),
                DialogueOption("finn_living", "What's it like living down here?")
            )
        label("finn_living")
            npc("There's no rain or wind down here.")
            npc(ChatAnim.WORRIED, "Some of the dwarves say that there's water in the other caves, and one of them says he's seen monsters in there.")
            player(ChatAnim.ASKING, "Monsters? What sort of monsters?")
            npc("I don't know, sorry. You'd better ask one of the dwarves about it.")

        label("town_${NPCs.RUNA_3920}")
            npc(ChatAnim.FRIENDLY, "Would you like to try some fine Miscellanian ale, Your Royal Highness?")
            npc(ChatAnim.HALF_GUILTY, "Well, I say Miscellanian, but it's actually brewed on the mainland.")
            npc(ChatAnim.ASKING, "Would you like to try some anyway?")
            options(
                DialogueOption("shop", "Yes, please."),
                DialogueOption("none", "No, thank you."),
                DialogueOption("runa_living", "What's it like living down here?")
            )
        label("runa_living")
            npc("The dwarves living down here spend a lot of time and money in my inn.")
            npc(ChatAnim.ANNOYED, "One of them's been in here all day, and only bought one pint.")
            npc(ChatAnim.ASKING, "Could you ask him to at least order another drink?")
            player("I'll see what I can do.")

        label("town_${NPCs.ALVISS_3933}")
            npc(ChatAnim.OLD_DEFAULT, greet())
            options(DialogueOption("alviss_doing", "What are you doing down here?"), DialogueOption("none", "Good day."), title = "Select an option")
        label("alviss_doing")
            npc(ChatAnim.OLD_DEFAULT, "I'm waiting for my shift. I'm supposed to be digging once the others have finished.")
            npc(ChatAnim.OLD_DISTRESSED, "I don't like the sound of these monsters, though.")
            player(ChatAnim.ASKING, "Monsters?")
            npc(ChatAnim.OLD_DEFAULT, "I heard that Donal went exploring in the caves, and saw a huge monster.")
            npc(ChatAnim.OLD_DEFAULT, "If you want to know more about it, ask Thorodin - he's working on the excavation right now.")

        label("town_${NPCs.FULLANGR_3934}")
            npc(ChatAnim.OLD_DEFAULT, greet())
            options(DialogueOption("fullangr_doing", "What are you doing down here?"), DialogueOption("none", "Good day."), title = "Select an option")
        label("fullangr_doing")
            npc(ChatAnim.OLD_DEFAULT, "I'm working on the digging, of course.")
            npc(ChatAnim.OLD_DEFAULT, "It's a small excavation, so only two of us can work on it at a time.")
            npc(ChatAnim.OLD_DEFAULT, "Thorodin and Donal were working on it earlier, but I hear Donal's run off to hide in the inn.")
            player(ChatAnim.ASKING, "Why is that?")
            npc(ChatAnim.OLD_DEFAULT, "Apparently he saw a monster when he was in the caves.")
            npc(ChatAnim.OLD_HAPPY, "I'm not scared of monsters - I won't let them stop me from digging!")

        label("town_${NPCs.JARI_3935}")
            npc(ChatAnim.OLD_DEFAULT, greet())
            options(DialogueOption("jari_doing", "What are you doing down here?"), DialogueOption("none", "Good day."), title = "Select an option")
        label("jari_doing")
            npc(ChatAnim.OLD_DEFAULT, "I'm waiting to work on the digging.")
            npc(ChatAnim.OLD_HAPPY, "It's the first excavation I've worked on, and I'm looking forward to it.")
            npc(ChatAnim.OLD_DISTRESSED, "I heard there were monsters in the other caves, though. I don't really want to meet them.")
            player(ChatAnim.ASKING, "Monsters?")
            npc(ChatAnim.OLD_DEFAULT, "Donal saw them when he explored the caves. He's been in the inn ever since.")

        label("shop")
            exec { player, npc -> runTask(player, 1) { npc.openShop(player) } }
        label("none")
    }

    private fun greet(): String = player?.let { getAttribute(it, "royal:greet", "Good day.") } ?: "Good day."
}
