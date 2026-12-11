package content.quest.swansong

import content.data.Quests
import content.quest.swansong.SwanSong.Companion.AIRTIGHT_POT
import content.quest.swansong.SwanSong.Companion.BATTLE
import content.quest.swansong.SwanSong.Companion.BONES
import content.quest.swansong.SwanSong.Companion.BONE_SEEDS
import content.quest.swansong.SwanSong.Companion.COMPLETE
import content.quest.swansong.SwanSong.Companion.CRAFTER_TOLD
import content.quest.swansong.SwanSong.Companion.DECLINED
import content.quest.swansong.SwanSong.Companion.ENTERED
import content.quest.swansong.SwanSong.Companion.FRESH_COOKED
import content.quest.swansong.SwanSong.Companion.FRESH_RAW
import content.quest.swansong.SwanSong.Companion.HAVE_SEEDS
import content.quest.swansong.SwanSong.Companion.IRON_SHEET
import content.quest.swansong.SwanSong.Companion.JOBS
import content.quest.swansong.SwanSong.Companion.JOBS_DONE
import content.quest.swansong.SwanSong.Companion.QUEEN
import content.quest.swansong.SwanSong.Companion.QUEEN_DEAD
import content.quest.swansong.SwanSong.Companion.READY
import content.quest.swansong.SwanSong.Companion.RUNES_ASKED
import content.quest.swansong.SwanSong.Companion.SEEDS_GIVEN
import content.quest.swansong.SwanSong.Companion.SEE_CRAFTER
import content.quest.swansong.SwanSong.Companion.SEE_FRUMSCONE
import content.quest.swansong.SwanSong.Companion.SEE_MALIGNIUS
import content.quest.swansong.SwanSong.Companion.STARTED
import content.quest.swansong.SwanSong.Companion.TROLLS_BEATEN
import content.quest.swansong.SwanSong.Companion.VB_ARNOLD
import content.quest.swansong.SwanSong.Companion.VB_BONES
import content.quest.swansong.SwanSong.Companion.VB_FRANKLIN
import content.quest.swansong.SwanSong.Companion.WOM_AT_COLONY
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.dialogue.FacialExpression.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * Every conversation in Swan Song, word for word from the OSRS wiki transcript (archive/online/osrs/transcripts-quests/
 * Transcript_Swan Song.wikitext) and Kathy Corkat's (transcripts-npcs). A conversation is a list of [Line]s played by
 * [Talk]: who speaks, choices, and the quest's actions in the order the transcript has them.
 */
object SwanSongDialogues {
    const val HERMAN = 3822
    const val FRANKLIN = 3823
    const val ARNOLD = 3824
    const val WOM_DRAYNOR = 2253
    const val WOM_TALK = 2567      // shown at the gate (npc 3832, stages 30-55) and in Herman's office (npc 3833, 65-180)
    const val WOM_3838 = 3838
    const val WOM_FIGHTING = 3821
    const val FRUMSCONE = 460
    const val MALIGNIUS = 2713
    const val CRAFTER_DOOR = 2733  // the non-descript master crafter by the door
    val OTHER_CRAFTERS = intArrayOf(805, 2732)
    const val KATHY_RIVER = 3830
    const val KATHY = 3831

    sealed class Line
    class Say(val npc: Int, val text: String, val expr: FacialExpression) : Line()
    class Box(val text: String) : Line()
    class Do(val f: (Player) -> Unit) : Line()
    class Then(val f: (Player) -> List<Line>) : Line()
    class Choose(val title: String, val opts: List<Pair<String, List<Line>>>) : Line()
    /** Closes this conversation and hands the player on (another dialogue, a cutscene). */
    class Handoff(val f: (Player) -> Unit) : Line()

    /** Player line. */
    fun p(text: String, expr: FacialExpression = NEUTRAL) = Say(-1, text, expr)
    /** An NPC's line. */
    fun n(npc: Int, text: String, expr: FacialExpression = NEUTRAL) = Say(npc, text, expr)
    fun act(f: (Player) -> Unit) = Do(f)
    fun handoff(f: (Player) -> Unit) = Handoff(f)
    fun then(f: (Player) -> List<Line>) = Then(f)
    fun choose(vararg opts: Pair<String, List<Line>>, title: String = "What would you like to say?") = Choose(title, opts.toList())

    class Talk(lines: List<Line>) : DialogueFile() {
        private val queue = ArrayDeque(lines)
        private var choice: Choose? = null

        override fun handle(componentID: Int, buttonID: Int) {
            val pending = choice
            if (pending != null) {
                choice = null
                val picked = pending.opts.getOrNull(buttonID - 1) ?: return end()
                queue.addAll(0, picked.second)
            }
            val p = player ?: return end()
            while (true) {
                val line = queue.removeFirstOrNull() ?: return end()
                when (line) {
                    is Do -> line.f(p)
                    is Handoff -> { end(); line.f(p); return }
                    is Then -> queue.addAll(0, line.f(p))
                    is Say -> {
                        if (line.npc < 0) playerl(line.expr, name(p, line.text)) else npcl(line.npc, line.expr, name(p, line.text))
                        return
                    }
                    is Box -> { sendDialogue(p, name(p, line.text)); return }
                    is Choose -> {
                        choice = line
                        options(*line.opts.map { it.first }.toTypedArray(), title = line.title)
                        return
                    }
                }
            }
        }

        private fun name(p: Player, text: String) = text.replace("[name]", p.username)
    }

    fun play(player: Player, npc: NPC?, lines: List<Line>) {
        if (npc == null) openDialogue(player, Talk(lines)) else openDialogue(player, Talk(lines), npc)
    }

    private fun stage(p: Player) = SwanSong.stage(p)
    private fun set(stage: Int): Line = act { SwanSong.setStage(it, stage) }
    private fun give(id: Int, amount: Int = 1): Line = act { addItemOrDrop(it, id, amount) }

    /** Another quest owns this NPC's talk-to (RFD's Sir Amik on the Draynor Wise Old Man, Fairytale on Malignius): true
     *  when Swan Song had something to say. */
    fun answer(player: Player, npc: NPC): Boolean {
        val at = stage(player)
        when (npc.getShownNPC(player).id) {
            WOM_DRAYNOR -> if (at == STARTED || at == RUNES_ASKED) { play(player, npc, womDraynor(player, npc)); return true }
            MALIGNIUS -> if (at in SEE_MALIGNIUS..CRAFTER_TOLD || at >= HAVE_SEEDS) {
                val lines = malignius(player, npc) ?: return false
                play(player, npc, lines); return true
            }
        }
        return false
    }

    // ---- Herman Caranos -------------------------------------------------------------------------------------------

    fun herman(player: Player, npc: NPC) {
        val lines = hermanLines(player) ?: return openDialogue(player, HERMAN, npc)
        play(player, npc, lines)
    }

    private fun hermanLines(player: Player): List<Line>? {
        val at = stage(player)
        return when {
            at == 0 -> hermanStart()
            at in STARTED..RUNES_ASKED -> listOf(
                n(HERMAN, "Ah, [name]. I was wondering where you'd got to."),
                p("What was it you wanted me to do?", ASKING),
                n(HERMAN, "Go to Draynor Village and fetch the Wise Old Man to help save the Colony!"),
                p("Couldn't I just save it myself?", ASKING),
                n(HERMAN, "No! Now go and do what I told you!", ANNOYED))
            at in WOM_AT_COLONY..32 -> listOf(
                n(HERMAN, "Finally you've arrived! Did you bring the Wise Old Man?", HAPPY),
                act { SwanSong.setStage(it, 32); SwanSongScenes.womTeleportsIn(it) },
                n(WOM_TALK, "Indeed, I am here!", HAPPY),
                n(HERMAN, "Excellent! You have no idea how grateful I am!", HAPPY),
                p("Talking of gratitude, I believe you mentioned some kind of reward..."),
                n(HERMAN, "Reward? Well... we've got to discuss the Colony's defences now. Perhaps you could go and make yourself useful around the Colony? I'm sure my brother, Franklin, could do with a bit of help. Arnold, the storemaster, said he needed an extra pair of hands too. He's in one of the big storage sheds.", HALF_GUILTY),
                p("Ok, I help out, then I get a reward?", ASKING),
                n(HERMAN, "Yes, yes... now please excuse us."),
                set(JOBS))
            at == JOBS -> listOf(
                act { emote(it, Emotes.WAVE) },
                p("Yoohoo to you two!", HAPPY),
                n(HERMAN, "[name]? Have you helped Franklin and Arnold yet?", ASKING),
                then {
                    if (SwanSong.vb(it, VB_FRANKLIN) == 0 && SwanSong.vb(it, VB_ARNOLD) == 0)
                        listOf(p("No, I haven't."), n(HERMAN, "Please do so!"))
                    else listOf(p("I'm on the case, no problems.", HAPPY), n(HERMAN, "That's what I like to hear. Off you go..."))
                })
            at == JOBS_DONE -> listOf(
                p("I've finished helping Franklin and Arnold now.", HAPPY),
                n(HERMAN, "Or - er - that's good...", HALF_GUILTY),
                p("Does this mean you're going to reward me now?", ASKING),
                n(HERMAN, "There's something else I need you to do first."),
                p("There always is.", ANNOYED),
                n(HERMAN, "Well, the Wise Old Man and I have discussed the situation, and he's come up with a plan..."),
                n(WOM_TALK, "Yes, that's right. The sheer number of trolls means that the best hope for the Colony is to gather our forces and wipe out all the trolls at once."),
                p("Well, that sounds like a nice plan. One big fight, no more trolls."),
                n(HERMAN, "There's a slight problem, though.", WORRIED),
                n(WOM_TALK, "Yes, with the bit about gathering our forces."),
                p("Let me guess - you haven't got any forces to gather!"),
                n(HERMAN, "I sent most of the colonists away for their own safety when the trolls started attacking the Colony.", SAD),
                n(WOM_TALK, "So what you need to do, [name], is to fetch us an army!"),
                p("???", AMAZED),
                n(WOM_TALK, "In the Wizards' Guild in Yanille, Wizard Frumscone always seems to have a limitless supply of zombies and similar creatures. If you can persuade him to lend us an army, we should be able to defeat these trolls."),
                p("Ok, so I just need to go see Wizard Frumscone in Yanille?", ASKING),
                n(HERMAN, "Yes, please hurry!"),
                set(SEE_FRUMSCONE))
            at in SEE_FRUMSCONE..DECLINED -> listOf(
                n(HERMAN, "[name] - have you brought an army?", ASKING),
                choose(
                    "No, I'm afraid I haven't asked Wizard Frumscone yet." to listOf(
                        p("No, I'm afraid I haven't asked Wizard Frumscone yet."),
                        n(WOM_TALK, "Do get a move on, [name]!", ANNOYED)),
                    "What was it you asked me to do?" to listOf(
                        p("What was it you asked me to do?", ASKING),
                        n(HERMAN, "Go to the Wizards' Guild in Yanille and ask Wizard Frumscone to lend us an army to save the Colony!"),
                        p("Right, I know it was something like that."),
                        n(WOM_TALK, "Do get a move on, [name]!", ANNOYED))))
            at in SEE_MALIGNIUS..CRAFTER_TOLD -> listOf(
                n(HERMAN, "[name] - have you brought an army?", ASKING),
                p("Wizard Frumscone wouldn't help, but he told me where I could find a wizard who might help. I have to look for him just south of Falador."),
                n(HERMAN, "Off you go!"),
                p("By the way, where's the Wise Old Man gone?", ASKING),
                n(HERMAN, "He said he'd be back in a minute. But never mind him - go to Falador and talk to this wizard!"))
            at == HAVE_SEEDS -> finalBattle(player)
            at == SEEDS_GIVEN -> listOf(
                n(WOM_TALK, "Hello, [name]."),
                p("Hello, old man."),
                n(WOM_TALK, "Well, I suppose so. [name], this could be VERY dangerous. Do you feel ready to fight?", WORRIED)) + readyToFight()
            at in BATTLE..QUEEN -> battleAgainLines()
            at == QUEEN_DEAD || at == 95 -> hermanFinish()
            else -> null
        }
    }

    /** Coming back into the Colony before the Queen is dead. */
    fun battleAgain(player: Player) = play(player, null, battleAgainLines())

    private fun battleAgainLines(): List<Line> = listOf(
                choose("Yes, I missed it. Show me the battle again." to listOf(handoff { SwanSongScenes.finalBattle(it) }),
                    "No, I'm ready to move on with the quest." to listOf(handoff { SwanSongScenes.toQueen(it) }),
                    title = "Do you need to see the battle again?"))

    private fun hermanStart(): List<Line> {
        val leave = listOf(p("I'll leave you to it, then."), n(HERMAN, "Fine, fine."))
        lateinit var helpChoice: Choose
        val tryIt = listOf(
            p("I'm a brave adventurer! Can I try?", HAPPY),
            n(HERMAN, "You? I hadn't thought of that... let's have a look at you...", THINKING),
            then { pl ->
                if (!SwanSong.quest(pl).hasRequirements(pl)) listOf(
                    n(HERMAN, "No, I'm sorry, but you simply do not have enough experience. I've got a LOT at stake here, and I can't afford to have an amateur getting in the way."),
                    Box("You do not meet all the requirements to start the Swan Song quest."))
                else listOf(
                    n(HERMAN, "Hmmm... You're not what I'm looking for, but... ${pl.questRepository.points} Quest Points is really rather a lot...", THINKING),
                    n(HERMAN, "Ok, the Piscatoris Fishing Colony gratefully accepts your offer of help. When the Colony is safe you shall be handsomely rewarded.", HAPPY),
                    act { SwanSong.quest(it).start(it) },
                    p("Oh goody, I love rewards! Now, how can I help?", HAPPY),
                    n(HERMAN, "Well, as qualified as you undoubtedly are, I believe we're going to need a truly expert adventurer if the Colony is to stand a chance."),
                    if (isQuestComplete(pl, Quests.LEGENDS_QUEST)) p("Expert adventurer? I'll have you know I'm in the Guild of Legends!", ANGRY)
                    else p("Expert adventurer? I'll wager I've had more adventures than you've had pickled gherkins!", ANGRY),
                    n(HERMAN, "If you could just stop blowing your own trumpet for a minute...", ANNOYED),
                    p("...", SILENT),
                    n(HERMAN, "Excellent! Now, in far-away Misthalin there lives one of the greatest adventurers of all time.", HAPPY),
                    p("... this better be good..."),
                    n(HERMAN, "His name is lost in the mists of time, but you shouldn't have much trouble finding the Wise Old Man of Draynor Village."),
                    p("Him? What in the heck do you want with HIM?", AMAZED),
                    n(HERMAN, "Oh, do you know him?", ASKING),
                    then {
                        if (getAttribute(it, "draynor-recording", false)) listOf(
                            p("Yes! He's mad! You know he smashed his way into a bank and stole a load of stuff?", ANGRY),
                            n(HERMAN, "Ah well, we must forgive him his little foibles."))
                        else listOf(
                            p("Well I've met him. Don't you think he's a bit old?", ASKING),
                            n(HERMAN, "Maybe, but he's still an expert adventurer."))
                    },
                    p("And you want me to fetch this Wise Old Man?", ASKING),
                    n(HERMAN, "You don't sound convinced. Look, I'll tell you what I've read about him..."),
                    handoff { SwanSongScenes.legend(it) })
            })
        val stories = mutableListOf<Line>(
            p("You've been... reading stories about adventurers?", ASKING),
            n(HERMAN, "Yes, I've done my research very carefully. I've always made important decisions based on careful analysis of whatever documents are available to me on the topic. For example, I chose this site for my Fishing Colony because"),
            n(HERMAN, "records show this part of the sea to be a prime site for catching monkfish. I don't just fumble along like an amateur!"),
            p("... fair enough, I suppose! Anyway, you think you need an adventurer?"),
            n(HERMAN, "Yes, that's right. A brave adventurer with plenty of experience in this sort of work."))
        helpChoice = choose(
            "You've been... reading stories about adventurers?" to stories,
            "I'm a brave adventurer! Can I try?" to tryIt,
            "I'll leave you to it, then." to leave)
        stories.add(helpChoice) // the transcript returns to the same three choices
        val rush = listOf(
            p("What's the rush?", ASKING),
            n(HERMAN, "Trolls! They're attacking my fishing Colony!", SCARED),
            p("Gosh, I didn't know there were any trolls around here.", AMAZED),
            n(HERMAN, "These are a sort of sea-dwelling troll. They feed on the monkfish that live in this part of the sea, but just recently they've started invading my Colony!"),
            choose(
                "Do you need any help?" to listOf(
                    p("Do you need any help?", ASKING),
                    n(HERMAN, "Well yes, I do. I've done some research about this, and I think our best hope is to get hold of an experienced adventurer."),
                    n(HERMAN, "In all the legends I've read, brave adventurers have no trouble vanquishing whatever monsters are menacing the helpless settlement."),
                    helpChoice),
                "I'll leave you to it, then." to leave))
        return listOf(
            p("Hello. Lovely day, isn't it?", HAPPY),
            n(HERMAN, "Lovely? Oh - er - if you say so. But please excuse me, I really don't have time to chat about the weather.", WORRIED),
            choose("What's the rush?" to rush, "I'll leave you to it, then." to leave))
    }

    /** After the legend cutscene. */
    fun afterLegend(player: Player) = play(player, null, listOf(
        p("Right... so you want me to fetch this old man who used to be a great adventurer."),
        n(HERMAN, "Yes, that's right. And do watch out for the sea trolls!")))

    private fun readyToFight() = listOf(
        p("Aren't you going to do the fighting?", ASKING),
        n(WOM_TALK, "Yes, of course. But you, my trusty sidekick, are in this adventure with me, and if I'm going forth into battle, you should make sure you're ready too."),
        choose(
            "I'm ready. Let's fight!" to listOf(
                p("I'm ready. Let's fight!", ANGRY),
                n(WOM_TALK, "Good. May this, my final adventure, end well!"),
                handoff { SwanSongScenes.finalBattle(it) }),
            "I'd like to get some stuff together first." to listOf(
                p("I'd like to get some stuff together first."),
                n(HERMAN, "Come back to us as soon as you're ready."))))

    private fun finalBattle(player: Player): List<Line> {
        val opening = listOf(
            n(WOM_TALK, "Hello, [name]."),
            p("Hello, old man."),
            n(HERMAN, "[name] - have you brought an army?", ASKING))
        if (!inInventory(player, BONE_SEEDS)) return opening + listOf(
            p("I've lost the army!", WORRIED),
            Box("Malignius Mortifer will seal more bone seeds into a pot with a lid."))
        return opening + listOf(
            p("Yes, I've got it here!", HAPPY),
            n(HERMAN, "You've got what?", ASKING),
            p("The army's in this pot!"),
            n(HERMAN, "Have you been drinking?", SUSPICIOUS),
            p("No, really, the wizard told me he'd put bone seeds in this pot, and when I opened it the army would come forth from the bone seeds."),
            n(WOM_TALK, "Frumscone gave you bone seeds?", ASKING),
            p("Oh... um...", HALF_GUILTY),
            n(WOM_TALK, "Hmmmph. I don't much like the sound of this. I certainly won't be sending anyone to Frumscone for help again!", ANNOYED),
            p("Well... it wasn't exactly...", HALF_GUILTY),
            act { if (removeItem(it, BONE_SEEDS)) SwanSong.setStage(it, SEEDS_GIVEN) },
            n(HERMAN, "You can talk about that later! Now we've got an army we can get on with beating the trolls!"),
            n(WOM_TALK, "Well, I suppose so. [name], this could be VERY dangerous. Do you feel ready to fight?", WORRIED)) + readyToFight()
    }

    private fun hermanFinish() = listOf(
        p("I've defeated the Sea Troll Queen!", HAPPY),
        n(WOM_TALK, "Your fight was truly magnificent, [name]! Congratulations!", HAPPY),
        n(HERMAN, "[name], how can I ever thank you? You have saved my Fishing Colony from utter destruction!", HAPPY),
        p("Well, you mentioned something about a reward?", ASKING),
        n(HERMAN, "Of course, of course!"),
        n(WOM_TALK, "I think you've earned a little something from me, too."),
        p("Ooh, goody! Thanks, old man! Um... can I have your hat?", HAPPY),
        n(WOM_TALK, "'Old man'... yes, I am old. That creature nearly killed me - I have never been so close to defeat.", SAD),
        p("Aww, cheer up - we won! But can I have your hat as my reward?", ASKING),
        n(WOM_TALK, "Yes, we won... YOU won... It is definitely time I retired.", SAD),
        p("So that's the end of your adventuring? Also, how about that hat of yours?", ASKING),
        n(WOM_TALK, "Well, I'm sure I'll find some way to keep myself busy. But yes, this has been my last quest. My swan song."),
        p("It's been... nice working with you! It'd be even nicer if you'd give me that hat..."),
        n(WOM_TALK, "It's been a pleasure working with you too. Do pop in to see me in Draynor soon! I leave you with my blessing... ", HAPPY),
        act { SwanSongScenes.womTeleportsHome(it); SwanSong.setStage(it, 95) },
        n(HERMAN, "Oh, he's gone. I hope he enjoys his retirement."),
        p("HE DIDN'T GIVE ME HIS HAT!", ANGRY),
        act { emote(it, Emotes.CRY) },
        n(HERMAN, "It's only a hat!"),
        p("!!!", ANGRY),
        act { emote(it, Emotes.HEADBANG) },
        p("Anyway, you were going to reward me too?", ASKING),
        n(HERMAN, "Oh yes, of course! You are hereby welcome to visit the Piscatoris Fishing Colony at any time and make full use of our fishing spots!", HAPPY),
        p("Why is it better to fish here than in Catherby or the Fishing Guild?", ASKING),
        n(HERMAN, "Ah, I'm glad you asked that! You see, this is the only known place where you can catch monkfish!", HAPPY),
        p("Ok, so I can catch monkfish. Um... thanks?!"),
        n(HERMAN, "Yes - there's good eating on a monkfish. They heal more health than the swordfish and lobsters most adventurers carry around, but they're easier to catch than sharks."),
        p("I suppose that could be useful."),
        n(HERMAN, "Indeed! I'm sure Arnold will help you send your monkfish to your bank account. Also, seaweed accumulates in the nets down by the shore, which you might find useful. Franklin says it's much quicker than trying to gather it on Entrana."),
        p("Maybe if I ever want to do glassblowing again..."),
        n(HERMAN, "Finally, I'd like to give you a little token of my thanks."),
        give(Items.COINS_995, 25000),
        p("Thank you very much!", HAPPY),
        n(HERMAN, "No, thank YOU!", HAPPY),
        act { if (!SwanSong.complete(it)) finishQuest(it, Quests.SWAN_SONG) })

    // ---- The Wise Old Man -----------------------------------------------------------------------------------------

    private fun hasRunes(p: Player) = inInventory(p, Items.BLOOD_RUNE_565, 5) && inInventory(p, Items.LAVA_RUNE_4699, 10) && inInventory(p, Items.MIST_RUNE_4695, 10)
    private fun takeRunes(npc: NPC): Line = act {
        if (removeItem(it, Item(Items.BLOOD_RUNE_565, 5)) && removeItem(it, Item(Items.LAVA_RUNE_4699, 10)) && removeItem(it, Item(Items.MIST_RUNE_4695, 10)))
            SwanSongScenes.womLeavesDraynor(it, npc)
    }

    private fun womDraynor(player: Player, npc: NPC): List<Line> {
        val more = "More..." to listOf(handoff { openDialogue(it, WOM_DRAYNOR, npc) })
        val handOver = listOf(
            p("Here you go..."),
            n(WOM_DRAYNOR, "Excellent. I'll see you outside the Colony. Don't forget to arm yourself - it could be dangerous!"),
            takeRunes(npc))
        if (stage(player) == RUNES_ASKED) return listOf(
            n(WOM_DRAYNOR, "Greetings, [name]."),
            choose("You asked me to get some runes." to listOf(
                p("You asked me to get some runes."),
                then {
                    if (hasRunes(it)) listOf(n(WOM_DRAYNOR, "Okay, hand 'em over.")) + handOver
                    else listOf(
                        n(WOM_DRAYNOR, "I'm guessing you haven't got them all, have you?", ASKING),
                        p("No, not yet."),
                        n(WOM_DRAYNOR, "Well, do get a move on! I need 5 Blood runes, 10 Lava runes and 10 Mist runes, otherwise I'll be no use in a fight."))
                }), more))
        return listOf(
            n(WOM_DRAYNOR, "Greetings, [name]."),
            choose("You used to be a famous adventurer, didn't you?" to listOf(
                p("You used to be a famous adventurer, didn't you?", ASKING),
                n(WOM_DRAYNOR, "Heh heh! Yes, I suppose you could say that. But that was all quite a long time ago. I haven't been on what you'd call a 'quest' for a while.", LAUGH),
                p("Does that mean you'd be interested if someone asked for your help?", ASKING),
                n(WOM_DRAYNOR, "Oh? What exactly had you in mind?", ASKING),
                p("Herman Caranos of the Piscatoris Fishing Colony thinks he needs you to save his colony from a tribe of attacking sea trolls."),
                n(WOM_DRAYNOR, "Hmmm... so I haven't been forgotten... and the world once again is calling for my aid...", THINKING),
                p("Well, it's just one man who smells of fish, not exactly the whole world..."),
                n(WOM_DRAYNOR, "... yet this could be the opportunity I've been waiting for...", THINKING),
                p("... yawn..."),
                act { emote(it, Emotes.YAWN) },
                n(WOM_DRAYNOR, "... but I'm a lot older than I used to be, do I still have the strength? Should I retire now, or can I do just one more quest?", THINKING),
                p("If you're not feeling up to it, I'll leave you alone."),
                n(WOM_DRAYNOR, "Yes, I'll do it! This can be my final adventure, my last great quest. Saving this colony shall be my swan song.", HAPPY),
                p("Swan song?", ASKING),
                n(WOM_DRAYNOR, "Legend tells us that a swan, before it dies, sings a song of outstanding beauty as a fitting conclusion to its graceful life. This adventure will be my swan song."),
                p("You're going to sing a song and then snuff it? Maybe I should tell Herman you've flipped..."),
                n(WOM_DRAYNOR, "No, you ignoramus! I shall bring my adventuring days to a dramatic close by saving this colony!", ANGRY),
                p("Great. So long as you're not going to sing."),
                n(WOM_DRAYNOR, "Yes, that's right, I'm not going to sing. Anyway, I shall need some supplies from you."),
                p("Oh yes? What do you want?", ASKING),
                n(WOM_DRAYNOR, "I'm rather short of runes. If you could fetch me 5 Blood runes, 10 Lava runes and 10 Mist runes, I'll be able to set off."),
                set(RUNES_ASKED),
                then {
                    if (hasRunes(it)) listOf(
                        p("I just happen to have those with me!", HAPPY),
                        n(WOM_DRAYNOR, "Gosh, you're very efficient!", AMAZED),
                        p("Sometimes I amaze even myself.", HAPPY),
                        n(WOM_DRAYNOR, "Ok, hand 'em over.")) + handOver
                    else listOf(p("Right, 5 Blood runes, 10 Lava runes and 10 Mist runes."))
                }), more))
    }

    /** The Wise Old Man at the Colony gate and in Herman's office. */
    fun wom(player: Player, npc: NPC) {
        val at = stage(player)
        if (SwanSongScenes.inAmbush(player)) { sendChat(npc, "First fight, talk later!"); return }
        val lines: List<Line> = when {
            at == WOM_AT_COLONY -> womAtColony()
            at == READY -> listOf(n(WOM_TALK, "Just hop into the tunnel when you're ready."))
            at == TROLLS_BEATEN -> listOf(
                n(WOM_TALK, "Well, it all seems to have gone smoothly so far!", HAPPY),
                p("Yes, we're both still alive."))
            at == ENTERED -> listOf(n(WOM_TALK, "Please go and tell Herman I'm here. Someone's sure to know where to find him."))
            at in JOBS..JOBS_DONE -> listOf(n(WOM_TALK, "Hello, [name].")) + (hermanLines(player) ?: emptyList())
            at in SEE_FRUMSCONE..CRAFTER_TOLD -> listOf(n(WOM_TALK, "Hello, [name]."), p("Hello, old man.")) + (hermanLines(player) ?: emptyList())
            else -> return herman(player, npc)
        }
        play(player, npc, lines)
    }

    fun talkWomAtColony(player: Player) = play(player, null, womAtColony())

    private fun womAtColony() = listOf(
        n(WOM_TALK, "Hello again, [name]! I must thank you for persuading me to come - I feel quite invigorated in the sea breeze!", HAPPY),
        p("Oh - er - good. Well, Herman must be inside the Colony now, so we should probably go in."),
        n(WOM_TALK, "Are you sure you're ready? I can hear creatures moving around in the trees, and we might have to do some fighting soon.", WORRIED),
        choose(
            "I'm ready to fight." to listOf(
                p("I'm ready to fight.", ANGRY),
                n(WOM_TALK, "Excellent. I think this little tunnel will lead us there..."),
                set(READY)),
            "I should go and get ready first." to listOf(
                p("I should go and get ready first."),
                n(WOM_TALK, "Yes, better safe than sorry! We can go through this little tunnel when you're ready."),
                set(READY))))

    // ---- Franklin Caranos -----------------------------------------------------------------------------------------

    fun franklin(player: Player, npc: NPC) {
        val at = stage(player)
        val fr = SwanSong.vb(player, VB_FRANKLIN)
        val lines: List<Line> = when {
            at in TROLLS_BEATEN..ENTERED -> listOf(
                n(FRANKLIN, "Ah, [name]! Herman told me to expect you. You'll find him in his office by the eastern wall of the Colony."),
                p("Thanks I'll go there now."))
            at == JOBS && fr == 0 -> listOf(
                p("Herman said you wanted a hand with something."),
                n(FRANKLIN, "Well, yes, I do. Are you any good at smithing?", ASKING),
                p("Oh yes, I'm quite an expert.", HAPPY),
                n(FRANKLIN, "Ok, we'll see. Now, the trolls managed to smash part of our western wall earlier today. We need 5 sheets of iron to patch it."),
                p("Won't iron go all rusty with all the salt water around here?", ASKING),
                n(FRANKLIN, "Yes, but it'll do for a few weeks, and we haven't the time or materials to do a proper job just now."),
                p("Alrighty. So where do I get sheets of iron?", ASKING),
                n(FRANKLIN, "I've got a press in my shred. You can use it to heat up some iron bars and roll them into sheets. You'll need to fill its firebox first - stick some logs in it and light them."),
                n(FRANKLIN, "When you've got 5 iron sheets, hammer them onto the damage wall."),
                p("Why do I need to heat the bars? I've been cold- working metal all my life, and I've never bothered heating it.", ASKING),
                n(FRANKLIN, "How odd! I'd have expected all your products to be horribly brittle.", AMAZED),
                p("I guess I'm just talented.", HAPPY),
                act { SwanSong.setVb(it, VB_FRANKLIN, 1) },
                then {
                    if (!inInventory(it, Items.TINDERBOX_590)) listOf(n(FRANKLIN, "Anyway, take this tinderbox and get to work."), give(Items.TINDERBOX_590), p("Thanks."))
                    else listOf(n(FRANKLIN, "Anyway, off you go."))
                })
            at == JOBS && fr < 3 -> listOf(
                n(FRANKLIN, "How are you getting on?", ASKING),
                choose(
                    "I'm working on it." to listOf(p("I'm working on it."), n(FRANKLIN, "Good, good.")),
                    "I can't remember what you wanted me to do." to listOf(
                        p("I can't remember what you wanted me to do.", HALF_GUILTY),
                        n(FRANKLIN, "Put some logs into the metal press in my shed, and light them. Then feed 5 iron bars into the press to roll them into sheets. After that, you'll need to hammer them onto the damaged wall."))))
            at == JOBS && SwanSong.wallsPatched(player) < 5 -> franklinPress(player)
            at == JOBS -> listOf(
                n(FRANKLIN, "How are you getting on?", ASKING),
                p("I've fixed all 5 bits of wall.", HAPPY),
                act { SwanSong.setVb(it, VB_FRANKLIN, 4) },
                then {
                    if (!SwanSong.arnoldDone(it)) listOf(
                        n(FRANKLIN, "Wonderful - thank you very much! Now you can turn your full attention to help Arnold...", HAPPY),
                        n(FRANKLIN, "Oh, and if you've got any of those iron sheets left, I'll be happy to buy them off you once the Colony is safe."),
                        p("This is turning into a lot of work...", ANNOYED))
                    else listOf(
                        n(FRANKLIN, "Wonderful - thank you very much! You should return to my brother, Herman, and tell him you've finished helping me and Arnold.", HAPPY),
                        n(FRANKLIN, "Oh, and if you've got any of those iron sheets left, I'll be happy to buy them off you once the Colony is safe."),
                        p("Oh good. Now maybe Herman will give me that reward he mentioned!", HAPPY),
                        set(JOBS_DONE))
                })
            at == JOBS_DONE -> listOf(
                n(FRANKLIN, "Now you've finished helping me and Arnold, you should see if Herman's got anything else for you to do."),
                p("I'll get to it."))
            at in SEE_FRUMSCONE..CRAFTER_TOLD -> listOf(n(FRANKLIN, "Thanks a lot for your help earlier, but I have a lot to do, so please excuse me..."))
            at in HAVE_SEEDS..QUEEN -> listOf(
                n(FRANKLIN, "Herman tells me you've been fetching us an army."),
                p("Something like that!", HAPPY),
                n(FRANKLIN, "Interesting. I didn't know magic could do that.", THINKING),
                p("You learn something new every day."))
            at == QUEEN_DEAD || at == 95 -> listOf(
                n(FRANKLIN, "I say, you certainly gave that Troll Queen a good thrashing!", HAPPY),
                p("Yes, no more trouble from her."),
                n(FRANKLIN, "I think Herman would like to talk to you in his office. We all owe you so much."),
                p("Ok, I'll go and see Herman."))
            else -> return openDialogue(player, FRANKLIN, npc)
        }
        play(player, npc, lines)
    }

    private fun franklinPress(player: Player): List<Line> {
        val walls = SwanSong.wallsPatched(player)
        val sheets = amountInInventory(player, IRON_SHEET)
        val left = 5 - walls
        val patch = when (left) { 5 -> "the broken sections"; 1 -> "the last piece of wall"; else -> "$left more bits of wall" }
        val need = left - sheets
        val lines = mutableListOf<Line>(
            n(FRANKLIN, "How are you getting on?", ASKING),
            p("Well, the press is working now, but I still have to patch $patch."))
        lines += when {
            need <= 0 -> n(FRANKLIN, "At least you've got enough iron sheets.")
            sheets == 0 && walls == 0 -> n(FRANKLIN, "I hope you don't have too much trouble with that press.")
            else -> n(FRANKLIN, "I think you'll need to make ${if (need == 1) "another" else "$need more"} iron ${if (need == 1) "sheet" else "sheets"} first.")
        }
        if (!inInventory(player, Items.HAMMER_2347)) lines += listOf(
            p("Also I think I need a hammer."),
            n(FRANKLIN, "Hammer? Not a problem - here's mine."),
            give(Items.HAMMER_2347))
        return lines
    }

    // ---- Arnold Lydspor --------------------------------------------------------------------------------------------

    /** Arnold's own listener asks first; true when Swan Song answered (his bank, store and collection box stay shut
     *  until the Colony is safe). */
    fun arnold(player: Player, npc: NPC, option: String): Boolean {
        val at = stage(player)
        if (option != "talk-to") {
            if (SwanSong.complete(player)) return false
            play(player, npc, listOf(when (option) {
                "bank" -> n(ARNOLD, "No way can I send items to bank for you with great big trolls outside! You save Colony, then Arnold open bank for you.")
                "trade" -> n(ARNOLD, "I not have spare stuff to trade with you now. Maybe we trade after you save Colony, ja?")
                else -> n(ARNOLD, "No way can I let you collect stuffsies with great big trolls outside! You save Colony, then Arnold help you.")
            }))
            return true
        }
        val ar = SwanSong.vb(player, VB_ARNOLD)
        val lines: List<Line> = when {
            at in TROLLS_BEATEN..ENTERED -> listOf(
                n(ARNOLD, "So, [name]! I did hear from Herr Caranos that you were to our Colony coming. The Director in his office is waiting for you."),
                p("Thanks, I'll go there now."))
            at == JOBS && ar == 0 -> listOf(
                n(ARNOLD, "You come to speak to me, [name]?", ASKING),
                p("Yes... Herman said you needed me to do something?"),
                n(ARNOLD, "Ah, that is good. I the storemaster am for this Piscatoris Fishing Colony, and our stores are - ahah - not so good. Indeed, our stores contain not a bit of food!", WORRIED),
                n(ARNOLD, "This a catastrophe may become, as difficult it may be to fish while the trolls outside are waiting, and our bellies soon shall rumble loudly!", WORRIED),
                p("Riiiiight..."),
                n(ARNOLD, "But now you come here to help Arnold! A good and sturdy warrior you must be indeed to have entered our Colony in these times! So you can the fishing do for us!", HAPPY),
                p("You want me to catch fish?", ASKING),
                n(ARNOLD, "Ja, this is so. But the fish must then be stored, or stinking rotten they become! So the fish you bring must be shiny fresh!"),
                p("Where do I get fresh fish?", ASKING),
                n(ARNOLD, "The monkfish in these waters swim, this is why Herr Caranos build his Colony here."),
                n(ARNOLD, "You go catch 5 fresh monkfish from sea over in north- west corner. If you bring stinking old monkfish, Arnold know about it, and Arnold not take them!"),
                act { SwanSong.setVb(it, VB_ARNOLD, 1) },
                then {
                    if (!inInventory(it, Items.SMALL_FISHING_NET_303)) listOf(p("I'll need a net or something like that."), n(ARNOLD, "Ja, is not a problem."), give(Items.SMALL_FISHING_NET_303))
                    else emptyList()
                },
                p("Ok, five fresh monkfish coming up."),
                n(ARNOLD, "Big thanks, [name]. When Colony safe, Herman reward you good.", HAPPY))
            at == JOBS && ar < 6 -> arnoldFish(player)
            at == JOBS -> listOf(
                n(ARNOLD, "Your fresh monkfish superb! But now you go help little Frankie, ja?", HAPPY),
                p("Oh yes."))
            at == JOBS_DONE -> listOf(
                n(ARNOLD, "Now you done helping me and Frankie, you go see what Herr Caranos want next."),
                p("I'll get to it."))
            at in SEE_FRUMSCONE..CRAFTER_TOLD -> listOf(n(ARNOLD, "It good to see you, [name], but many things I have to do with lovely fresh monkfish you bring me earlier."))
            at in HAVE_SEEDS..QUEEN -> listOf(
                n(ARNOLD, "[name]! I hear you fetch mighty army for us!", HAPPY),
                p("Something like that!", HAPPY),
                n(ARNOLD, "You go take them to Herr Caranos quickly!"))
            at == QUEEN_DEAD || at == 95 -> listOf(
                n(ARNOLD, "You kick big troll queenie pretty hard, ja?", HAPPY),
                p("Yes, I don't think you'll have any more trouble with the trolls in future."),
                n(ARNOLD, "Piscatoris Colony owe you big-time for your help. You go see Hermie - maybe he got something for you."),
                p("'Hermie'?", ASKING),
                n(ARNOLD, "Herr Herman Caranos. I call him 'Hermie' when him not listening. Sometimes I call him worse things, but not today.", LAUGH))
            else -> return false
        }
        play(player, npc, lines)
        return true
    }

    private val OTHER_FISH = intArrayOf(Items.RAW_MONKFISH_7944, Items.MONKFISH_7946, 317, 315, 321, 319, 327, 325, 345, 347,
        335, 333, 331, 329, 359, 361, 377, 379, 371, 373, 383, 385, 349, 351, 353, 355, 341, 339)

    private fun arnoldFish(player: Player): List<Line> {
        val cooked = amountInInventory(player, FRESH_COOKED)
        val opening = n(ARNOLD, "You bring me fresh monkfish?", ASKING)
        return when {
            cooked > 0 -> listOf(
                p("Arnold, I've got some monkfish for you."),
                then {
                    val given = SwanSong.vb(it, VB_ARNOLD) - 1
                    val take = minOf(cooked, 5 - given)
                    if (removeItem(it, Item(FRESH_COOKED, take))) SwanSong.setVb(it, VB_ARNOLD, 1 + given + take)
                    val left = 5 - given - take
                    if (left > 0) listOf(
                        n(ARNOLD, "Ah, lovely fresh monkfish straight from the sea! Now you bring me $left more, ja?", HAPPY),
                        p("Right, right."))
                    else if (!SwanSong.franklinDone(it)) listOf(
                        n(ARNOLD, "This is superb, [name]! Now I store these carefully, and you go help little Frankie.", HAPPY))
                    else listOf(
                        n(ARNOLD, "This is superb, [name]! Now I store these carefully, and you go tell Herr Caranos.", HAPPY),
                        p("Oh good, maybe he'll reward me now.", HAPPY),
                        set(JOBS_DONE))
                })
            inInventory(player, FRESH_RAW) -> listOf(
                p("Arnold, I've got some monkfish for you."),
                n(ARNOLD, "This? This fresh, but it no good to me raw! You go use range in kitchen!", ANNOYED))
            OTHER_FISH.any { inInventory(player, it) } -> listOf(opening,
                p("I've got this fish..."),
                n(ARNOLD, "That not monkfish! Go to sea at north-west corner of Colony and catch MONKFISH!", ANGRY))
            else -> listOf(opening,
                p("No, I haven't got any."),
                n(ARNOLD, "Well, you go to sea at north-west corner of Colony and catch nice fresh monkfish for Arnold, ja?"),
                p("Ok."))
        }
    }

    // ---- Wizard Frumscone ------------------------------------------------------------------------------------------

    fun frumscone(player: Player, npc: NPC) {
        val at = stage(player)
        val rest = listOf(
            p("Necromancy? I don't want anything to do with that!", SCARED),
            n(FRUMSCONE, "He's not going to have you doing any of the actual spellcasting for it. You'll probably just have to collect some weird item from him and take it to the Colony."),
            p("I don't know if I still want to do this.", WORRIED),
            n(FRUMSCONE, "If you don't want to continue the quest, just walk away and think no more about it. But I'm sure you won't have to do anything evil or unnatural yourself."),
            n(FRUMSCONE, "So what's it to be?", ASKING),
            choose(
                "Enough of this - I'm off." to listOf(
                    p("Enough of this - I'm off."),
                    n(FRUMSCONE, "Understandable. But if you ever change your mind, just come and ask me."),
                    set(DECLINED)),
                "I'll see what the necromancer needs me to do." to listOf(
                    p("I'll see what the necromancer needs me to do."),
                    n(FRUMSCONE, "Excellent. His name's Malignius Mortifer. You'll find him somewhere south of Falador.", HAPPY),
                    set(SEE_MALIGNIUS),
                    p("Can't I ask a different necromancer? There's one not so far away.", ASKING),
                    n(FRUMSCONE, "Hah! Necromancers aren't helpful people. I don't know of many - most guild wizards won't have anything to do with their practices. I think Malignius will help only because he loves showing off his powers."))))
        val lines: List<Line> = when (at) {
            SEE_FRUMSCONE -> listOf(
                n(FRUMSCONE, "Do you like my magic Zombies? Feel free to kill them, there's plenty more where these came from!", HAPPY),
                p("Hello. I need your help with something..."),
                n(FRUMSCONE, "Oho? Very well, young man, what can I do for you?", ASKING),
                p("The Piscatoris Fishing Colony, somewhere north of the Gnome Stronghold, is under attack by sea trolls, and they've sent me to ask for an army."),
                n(FRUMSCONE, "An army, heh? But I haven't GOT an army!", AMAZED),
                p("They said you might lend us some of your zombies."),
                n(FRUMSCONE, "What? This is a combat training facility, not a library! My magic zombies are not for loan.", ANGRY),
                p("So you can't help the Colony?", ASKING),
                n(FRUMSCONE, "I'm jolly well not lending them an army! If I did that for you, I'd have to do that for everyone, and I'd never get a moment's peace again!", ANGRY),
                p("So what should I tell the Colony? They've got to give up all their work because you won't help?", SAD),
                n(FRUMSCONE, "Actually that does seem rather harsh...", THINKING),
                n(FRUMSCONE, "I have an idea!", HAPPY),
                p("Yes?", ASKING),
                n(FRUMSCONE, "Now, you mustn't breathe a word of this to Zavistic or Disentor upstairs, but I know a man who could help you get an army."),
                p("Great! Is he a Guild wizard too?", HAPPY),
                n(FRUMSCONE, "No, his work is completely different. He's a necromancer.")) + rest
            DECLINED -> listOf(
                p("You said you knew a man who could help me save the Piscatoris Fishing Colony."),
                n(FRUMSCONE, "Oh yes. Now, you mustn't mention this to Zavistic or Distentor, but he's a necromancer.")) + rest
            SEE_MALIGNIUS, BONES -> listOf(
                n(FRUMSCONE, "Do you like my magic Zombies? Feel free to kill them, there's plenty more where these came from!", HAPPY),
                p("Hello again."),
                n(FRUMSCONE, "[name]? Have you spoken to Malignius Mortifer?", ASKING),
                p("I haven't asked him yet."),
                n(FRUMSCONE, "He'll probably still be wandering around south of Falador whenever you do want to speak to him."))
            else -> return openDialogue(player, FRUMSCONE, npc)
        }
        play(player, npc, lines)
    }

    // ---- Malignius Mortifer ----------------------------------------------------------------------------------------

    /** Saradomin-aligned gear worn or held (the Saradomin cape does not count). */
    private fun saradominist(p: Player) = p.equipment.toArray().filterNotNull().any {
        val name = it.name.lowercase()
        name.contains("saradomin") && !name.contains("cape")
    }

    private fun hasPotWithLid(p: Player) = inInventory(p, AIRTIGHT_POT) || (inInventory(p, Items.EMPTY_POT_1931) && inInventory(p, Items.POT_LID_4440))
    private fun takePot(p: Player): Boolean =
        if (inInventory(p, AIRTIGHT_POT)) removeItem(p, AIRTIGHT_POT)
        else removeItem(p, Items.EMPTY_POT_1931) && removeItem(p, Items.POT_LID_4440)

    private fun fallback(npc: NPC, label: String) = label to listOf(handoff { openDialogue(it, MALIGNIUS, npc) })

    private fun malignius(player: Player, npc: NPC): List<Line>? {
        val at = stage(player)
        val who = fallback(npc, "Who are you and what are you doing here?")
        val clothes = fallback(npc, "Where can I get clothes like those?")
        val giveBones = listOf(
            p("I have some bones for you."),
            then {
                val given = SwanSong.vb(it, VB_BONES)
                val take = minOf(amountInInventory(it, Items.BONES_526), 7 - given)
                if (take > 0 && removeItem(it, Item(Items.BONES_526, take))) SwanSong.setVb(it, VB_BONES, given + take)
                val left = 7 - SwanSong.vb(it, VB_BONES)
                if (left > 0) listOf(n(MALIGNIUS, "Good. Now I need $left more."))
                else listOf(
                    set(SEE_CRAFTER),
                    n(MALIGNIUS, "Excellent!", EVIL_LAUGH),
                    p("What should I do now for the quest?", ASKING),
                    n(MALIGNIUS, "From the bones you have given me, I shall make bone seeds. These will contain the essence of your army. But you will need some way to carry the seeds."),
                    p("What had you in mind?", ASKING),
                    n(MALIGNIUS, "You must go to the Crafting Guild to ask the advice of the master crafters. There are quite a few of them there, and one of them's sure to help.")) +
                    (if (hasAnItem(it, Items.BROWN_APRON_1757).exists()) emptyList() else listOf(
                        p("I doubt they'll let me in there without a brown apron."),
                        give(Items.BROWN_APRON_1757),
                        n(MALIGNIUS, "Here, take this one."),
                        p("Thanks!", HAPPY)))
            })
        val apron = "Could you spare me a brown apron?" to listOf(
            p("Can you spare me a brown apron so I can go to the Crafting Guild to ask the master crafters about transporting bone seeds?"),
            n(MALIGNIUS, "Yes, yes."),
            give(Items.BROWN_APRON_1757),
            p("Thanks!", HAPPY))
        val seeds = listOf(
            n(MALIGNIUS, "I have raised you an army and bound them into bone seeds for you!", EVIL_LAUGH),
            p("... um... Thanks!"),
            n(MALIGNIUS, "Don't mention it, it was fun! HAHAHA!", EVIL_LAUGH),
            n(MALIGNIUS, "Now I will seal the seeds into your pot."),
            act { if (takePot(it)) addItemOrDrop(it, BONE_SEEDS) })
        return when (at) {
            SEE_MALIGNIUS -> listOf(
                n(MALIGNIUS, "So, [name], your curiosity leads you to speak to me?", EVIL_LAUGH),
                choose(who, "I need help with saving a fishing colony." to listOf(
                    p("I need help with saving a fishing colony."),
                    then {
                        if (saradominist(it)) listOf(n(MALIGNIUS, "Not when you're dressed like that! I don't help Saradominist filth!", ANGRY))
                        else listOf(
                            n(MALIGNIUS, "Hahaha! You want MY help? HAHAHA!", EVIL_LAUGH),
                            p("... um... The Piscatoris Fishing Colony needs an army to defend them against attacking trolls."),
                            n(MALIGNIUS, "And of all the people in the world, you came to ask ME? HAHAHA!", EVIL_LAUGH),
                            p("... um... pretty please?"),
                            n(MALIGNIUS, "Oh, I'll help! I'll give you GOOD help!", EVIL_LAUGH),
                            p("... um... thanks, I think...", WORRIED),
                            n(MALIGNIUS, "An army, eh? I can raise you a lovely army of the undead skeletal magi! That'd be just right, wouldn't it?"),
                            p("I'm not going to have to do anything... evil, am I?", WORRIED),
                            n(MALIGNIUS, "No, I'll keep the fun bits for myself. You'll just have to get a few things for me."),
                            p("Alright - what do you need?", ASKING),
                            n(MALIGNIUS, "Firstly, I need 7 bones, the normal sort you get from people and small monsters."),
                            set(BONES)) +
                            (if (inInventory(it, Items.BONES_526)) listOf(
                                p("I have some here!", HAPPY),
                                n(MALIGNIUS, "Hah! And I thought only necromancers and jogres carried bones around with them! Very well, hand 'em over."),
                                p("What should I do now for the quest?", ASKING)) + giveBones else emptyList())
                    }), clothes))
            BONES -> listOf(
                n(MALIGNIUS, "So, [name], your curiosity leads you to speak to me?", EVIL_LAUGH),
                choose(*listOfNotNull(
                    if (inInventory(player, Items.BONES_526)) "I have some bones for you." to giveBones else null,
                    "What was it you said you'd need to help me save the Colony?" to listOf(
                        p("What was it you said you'd need to help me save the Colony?", ASKING),
                        n(MALIGNIUS, "Bones! I need bones, the normal sort you get from humans and small monsters. If you're having trouble, go to the highwaymen just north of here - they've got bones!"),
                        p("Oh yes, how could I have forgotten?", HALF_GUILTY)),
                    clothes).toTypedArray()))
            SEE_CRAFTER -> listOf(
                n(MALIGNIUS, "So, [name], your curiosity leads you to speak to me?", EVIL_LAUGH),
                choose(*listOfNotNull(
                    if (!hasAnItem(player, Items.BROWN_APRON_1757).exists()) apron else null,
                    "What am I meant to be doing for the Colony?" to listOf(
                        p("What am I meant to be doing for the Colony?", ASKING),
                        n(MALIGNIUS, "Is there something wrong with your memory? I told you to go to the Crafting Guild to ask the master crafters for advice on transporting bone seeds.", ANNOYED)),
                    clothes).toTypedArray()))
            CRAFTER_TOLD -> listOf(
                n(MALIGNIUS, "So, [name], your curiosity leads you to speak to me?", EVIL_LAUGH),
                choose("I've spoken to the master crafter..." to listOf(
                    p("I've spoken to the master crafter about a container for transporting bone seeds."),
                    then {
                        when {
                            saradominist(it) -> listOf(n(MALIGNIUS, "You can take that Saradominist attire off before you try speaking to me about your quest again!", ANGRY))
                            !hasPotWithLid(it) -> listOf(
                                n(MALIGNIUS, "Ah, excellent. HAHAHA! Have you got such a container?", EVIL_LAUGH),
                                p("No, I haven't got one."),
                                n(MALIGNIUS, "Then get one!", ANGRY))
                            else -> listOf(
                                n(MALIGNIUS, "Ah, excellent. HAHAHA! Have you got such a container?", EVIL_LAUGH),
                                p("Yes, I have it here.")) + seeds + listOf(
                                set(HAVE_SEEDS),
                                p("Thank you. So what do I do with them?", ASKING),
                                n(MALIGNIUS, "Take the pot to the Colony and open it! HAHAHA! Just don't open it before you get there.", EVIL_LAUGH),
                                p("Suppose I - ahem - need another one later?", ASKING),
                                n(MALIGNIUS, "Bring me another of these pots with a lid and I will give you more bone seeds."),
                                Box("Malignius unexpectedly casts a spell on you."),
                                act { sendMessage(it, "Malignius unexpectedly casts a spell on you!") },
                                n(MALIGNIUS, "HAHAHA!", EVIL_LAUGH),
                                handoff { SwanSongScenes.maligniusTeleport(it, npc) })
                        }
                    }), who, clothes))
            else -> {
                // After the army is raised: a brown apron, and bone seeds for another pot with a lid.
                val opts = listOfNotNull(
                    if (hasPotWithLid(player) && !saradominist(player)) "I've brought another pot with a lid." to listOf(p("Suppose I - ahem - need another one later?", ASKING)) + seeds else null,
                    if (!hasAnItem(player, Items.BROWN_APRON_1757).exists()) apron else null)
                if (opts.isEmpty()) return null
                listOf(n(MALIGNIUS, "So, [name], your curiosity leads you to speak to me?", EVIL_LAUGH), choose(*(opts + listOf(who, clothes)).toTypedArray()))
            }
        }
    }

    // ---- Master crafters -------------------------------------------------------------------------------------------

    fun crafter(player: Player, npc: NPC) {
        val at = stage(player)
        if (at !in SEE_CRAFTER..CRAFTER_TOLD) return run { openDialogue(player, npc.id, npc) }
        val lines = if (npc.id != CRAFTER_DOOR) listOf(
            n(npc.id, "Hello, and welcome to the Crafting Guild. Accomplished crafters from all over the land come here to use our top notch workshops."),
            p("Can you tell me anything about transporting bone seeds?", ASKING),
            n(npc.id, "Bone seeds? What are bone seeds?", ASKING),
            p("A necromancer is going to bind the essence of an undead army into some bone seeds for me if I can get a container to carry them in."),
            n(npc.id, "That's horrible - ask someone else!", ANGRY))
        else if (at == SEE_CRAFTER) listOf(
            n(CRAFTER_DOOR, "Yeah?"),
            p("Can you tell me anything about transporting bone seeds?", ASKING),
            n(CRAFTER_DOOR, "Woah dude! That's, like, some seriously maximum stuff you're talking.", AMAZED),
            p("But do you know what I should carry them in?", ASKING),
            n(CRAFTER_DOOR, "Yeah, you just need a pot with a lid. Do you know how to make pot lids?", ASKING),
            p("Yes, a woman called Tassie taught me."),
            n(CRAFTER_DOOR, "Tassie Slipcast? She's one groovy lady.", HAPPY),
            p("Yes, yes, very nice. So if I get a pot with a lid, I'll be able to carry bone seeds safely in it?", ANNOYED),
            n(CRAFTER_DOOR, "Yeah, yeah. You need to chill out more, dude."),
            p("...", SILENT),
            set(CRAFTER_TOLD))
        else listOf(
            n(CRAFTER_DOOR, "Yeah?"),
            p("What was it you said I needed for transporting bone seeds?", ASKING),
            n(CRAFTER_DOOR, "A pot with a lid. Nothing more, nothing less."),
            p("Thanks."))
        play(player, npc, lines)
    }

    // ---- Kathy Corkat (the boat between the river west of the Gnome Stronghold and the Colony) ---------------------

    private val RIVER_LANDING = Location.create(2367, 3487, 0)
    private val COLONY_LANDING = Location.create(2356, 3640, 0)

    fun kathy(player: Player, npc: NPC, travel: Boolean) {
        val atColony = npc.location.y > 3600
        val done = SwanSong.complete(player)
        val toColony = listOf(Box("Kathy Corkat rows you down the river to the sea..."), act { SwanSongScenes.row(it, COLONY_LANDING) })
        val toRiver = listOf(Box("Kathy Corkat rows you up the river..."), act { SwanSongScenes.row(it, RIVER_LANDING) })
        val pay = listOf(
            p("Would it help if I gave you some money?", ASKING),
            n(KATHY, "Ooh, that's better! I'll take you up north for 50 shiny coins.", HAPPY),
            choose("Alright, I'll pay." to listOf(p("Alright, I'll pay."), then {
                if (inEquipment(it, Items.RING_OF_CHAROSA_6465) || removeItem(it, Item(Items.COINS_995, 50))) toColony
                else listOf(Box("You need 50 coins to pay for the trip."))
            }), "Not a chance!" to listOf(p("Not a chance!"), n(KATHY, "Then you can find your own way north, dearie!", ANNOYED)), title = "Select an Option"))
        val lines: List<Line> = when {
            atColony && travel -> toRiver
            atColony && done -> listOf(
                n(KATHY, "Are ye wantin' a lift up the river, dearie?", ASKING),
                choose("Why don't you row right into the Colony?" to listOf(
                    p("Why don't you row right into the Colony? It'd make it much easier to get in there.", ASKING),
                    n(KATHY, "Oh, Franklin doesn't like it if I take my boat too close. He says I'll damage the nets and scare the fish. But were you wanting a lift up to the river?"),
                    choose("Yes please." to listOf(p("Yes please.")) + toRiver, "No thanks." to listOf(p("No thanks.")))),
                    "Yes please." to listOf(p("Yes please.")) + toRiver, "No thanks." to listOf(p("No thanks."))))
            atColony -> listOf(
                n(KATHY, "I'll be glad to get away from this place, dearie! Fancy a lift up the river?", ASKING),
                choose("Yes please." to listOf(p("Yes please.")) + toRiver, "No thanks." to listOf(p("No thanks."))))
            done -> listOf(
                n(KATHY, "Hello dearie. Heading up north to the Fishing Colony, are we?", ASKING),
                choose("Yes please." to listOf(p("Yes please.")) + toColony, "No thanks." to listOf(p("No thanks."))))
            travel -> listOf(n(KATHY, "Ooh, that's better! I'll take you up north for 50 shiny coins.", HAPPY),
                choose("Alright, I'll pay." to (pay.last() as Choose).opts[0].second, "Not a chance!" to (pay.last() as Choose).opts[1].second, title = "Select an Option"))
            else -> listOf(
                n(KATHY, "Oh dear, oh dear, oh dear...", WORRIED),
                p("Oh dear?", ASKING),
                n(KATHY, "It's terrible!", WORRIED),
                p("What's terrible?", ASKING),
                n(KATHY, "Oh, never mind, dearie. What can I do for you?"),
                choose(
                    "Can you take me downstream in your boat?" to listOf(
                        p("Can you take me downstream in your boat?", ASKING),
                        n(KATHY, "Ooh, it's dangerous up there at the moment!", WORRIED),
                        choose(
                            "I'm not afraid - let's go!" to listOf(
                                p("I'm not afraid - let's go!", ANGRY),
                                n(KATHY, "It's dangerous up there for me too, dearie.")) + pay,
                            "Dangerous? Nah, forget it!" to listOf(p("Dangerous? Nah, forget it!")))),
                    "I don't think I want anything, thanks." to listOf(
                        p("I don't think I want anything, thanks."),
                        n(KATHY, "Everybody wants something, dearie!", LAUGH),
                        p("Huh? Oh, forget it!", ANNOYED))))
        }
        play(player, npc, lines)
    }
}
