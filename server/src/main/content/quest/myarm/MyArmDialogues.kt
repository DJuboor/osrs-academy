package content.quest.myarm

import content.data.Quests
import content.quest.myarm.MyArmsBigAdventure.Companion.AGREED
import content.quest.myarm.MyArmsBigAdventure.Companion.AT_ARDOUGNE
import content.quest.myarm.MyArmsBigAdventure.Companion.AT_VILLAGE
import content.quest.myarm.MyArmsBigAdventure.Companion.BABY_ROC
import content.quest.myarm.MyArmsBigAdventure.Companion.BACK_TO_ROOF
import content.quest.myarm.MyArmsBigAdventure.Companion.COMPLETE
import content.quest.myarm.MyArmsBigAdventure.Companion.FAVOUR_NEEDED
import content.quest.myarm.MyArmsBigAdventure.Companion.FETCH_LUMP
import content.quest.myarm.MyArmsBigAdventure.Companion.GAVE_LUMP
import content.quest.myarm.MyArmsBigAdventure.Companion.GIANT_ROC
import content.quest.myarm.MyArmsBigAdventure.Companion.GOT_MANUAL
import content.quest.myarm.MyArmsBigAdventure.Companion.GOT_MEAT
import content.quest.myarm.MyArmsBigAdventure.Companion.GOT_TUBERS
import content.quest.myarm.MyArmsBigAdventure.Companion.GROWING
import content.quest.myarm.MyArmsBigAdventure.Companion.HARVEST
import content.quest.myarm.MyArmsBigAdventure.Companion.HEARD_STORY
import content.quest.myarm.MyArmsBigAdventure.Companion.MURCAILY_WAITING
import content.quest.myarm.MyArmsBigAdventure.Companion.MY_ARM
import content.quest.myarm.MyArmsBigAdventure.Companion.ON_ROOF
import content.quest.myarm.MyArmsBigAdventure.Companion.PATCH_TREATED
import content.quest.myarm.MyArmsBigAdventure.Companion.Patch
import content.quest.myarm.MyArmsBigAdventure.Companion.READ_MANUAL
import content.quest.myarm.MyArmsBigAdventure.Companion.SEE_BURNTMEAT
import content.quest.myarm.MyArmsBigAdventure.Companion.SEE_MURCAILY
import content.quest.myarm.MyArmsBigAdventure.Companion.STARTED
import content.quest.myarm.MyArmsBigAdventure.Companion.TREAT_PATCH
import content.quest.myarm.MyArmsBigAdventure.Companion.VB_TUBERS
import content.quest.myarm.MyArmsBigAdventure.Companion.favour
import content.quest.myarm.MyArmsBigAdventure.Companion.patch
import content.quest.myarm.MyArmsBigAdventure.Companion.setStage
import content.quest.myarm.MyArmsBigAdventure.Companion.stage
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items

/*
 * Dialogue of My Arm's Big Adventure, verbatim from the OSRS wiki transcript (archive/online/osrs/transcripts-quests/
 * Transcript_My Arm's Big Adventure.wikitext). Each class takes a label to start from, so a cutscene can hand the
 * conversation back where the transcript resumes it.
 */

private fun hasTuber(player: Player) = inInventory(player, Items.GOUT_TUBER_6311)
private fun hasDung(player: Player) = inInventory(player, Items.UGTHANKI_DUNG_4601)

/** Burntmeat, from the end of Eadgar's Ruse onward. */
class BurntmeatMyArmDialogue(private val from: String = "") : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (from.isNotEmpty()) { loadLabel(player, from); return@exec }
            val stage = stage(player)
            loadLabel(player, when {
                stage == 0 -> if (player.questRepository.getQuest(Quests.MY_ARMS_BIG_ADVENTURE)!!.hasRequirements(player)) "intro" else "no_reqs"
                stage == STARTED -> "interrupted"
                stage == HEARD_STORY -> "interrupted"
                stage == AGREED -> "get_on"
                stage == FETCH_LUMP -> if (inInventory(player, Items.GOUTWEEDY_LUMP_9901)) "how_lump" else "how_cauldron"
                stage < SEE_BURNTMEAT -> "how_after"
                stage == SEE_BURNTMEAT -> "done_it"
                else -> "hope_like"
            })
        }

        label("no_reqs")
            npc("Oh, it you again. I bin thinking 'bout you.")
            player(ChatAnim.ASKING, "I probably won't feel happy for knowing the answer to this, but why have you been thinking about me?")
            npc("Ohhh, Burntmeat not finished thinking yet. Maybe next time you come here I tell you.")
            line("You do not meet all of the requirements to start the My Arm's Big Adventure quest.")
            goto("nowhere")

        label("intro")
            npc("Oh, it you again. I bin thinking 'bout you.")
            player(ChatAnim.ASKING, "I probably won't feel happy for knowing the answer to this, but why have you been thinking about me?")
            npc("Well, Burntmeat need big important job doing, and you bin helpful before. You fetch Burntmeat tasty human for stew that time.")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start the My Arm's Big Adventure quest?"
            )

        label("no")
            player(ChatAnim.ANGRY, "You're disgusting! I'm not helping you again.")
            npc(ChatAnim.SAD, "Aww, now you done hurt Burntmeat's feelings.")
            goto("nowhere")

        label("yes")
            exec { player, _ -> startQuest(player, Quests.MY_ARMS_BIG_ADVENTURE) }
            player("What do you want now?")
            npc("You remember you come in here asking me questions about goutweed, yah?")
            player("Yes, you told me trolls had picked it all until there wasn't any left.")
            goto("yah_but")

        label("interrupted")
            player("You were about to tell me about some job...")
            npc("Yep, I remember. See, when you come here asking me 'bout goutweed dat other time, I tell you how we trolls had picked it all, and it not grow no more.")
            player("Right, you told me the only goutweed anywhere in the world was in your storage room.")
            exec { player, _ -> if (stage(player) >= HEARD_STORY) loadLabel(player, "after_cutscene") }
            goto("yah_but")

        label("yah_but")
            npc("Yah. But Burntmeat is hearing where goutweed is growing again.")
            player(ChatAnim.ASKING, "Oh? How did you hear that?")
            npc("Well, I was cooking dis adventurer...")
            exec { player, npc -> AdventurerCutscene(player).start(); loadLabel(player, "nowhere") }

        label("after_cutscene")
            player(ChatAnim.ANGRY, "You killed that poor chap! What had he ever done to you?")
            npc("Well, he give me mighty sore tummy later. I think I forget to wash his feet.")
            player("Anyway, why did you tell me about all that?")
            npc("Ah! Der man I cooked, he say humans growing goutweed again. Now, if humans growing goutweed, maybe trolls can grow goutweed too, yah?")
            player(ChatAnim.ASKING, "You want to become a farmer?")
            npc("No, not me. Burntmeat stick to what he best at doing. But I got me an assistant wanting to learn farming. He called My Arm.")
            player(ChatAnim.ASKING, "Your assistant's called WHAT?")
            npc("He called My Arm.")
            player(ChatAnim.ASKING, "My...?")
            npc("My Arm.")
            npc(ChatAnim.HAPPY, MY_ARM, "Yep, My Arm.")
            player(ChatAnim.ASKING, "But why is he called...")
            npc("It a perfectly good troll name.")
            player(ChatAnim.ANNOYED, "Alright, enough! What do you want me to do for this Arm person?")
            npc("You gonna help My Arm grow goutweed.")
            player(ChatAnim.ANGRY, "Look, you're a vicious monster who eats innocent people! Why should I ever help you again?")
            exec { player, _ -> loadLabel(player, "promise") }
        label("promise")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("See, ${player.username}, if My Arm learns to grow goutweed, I get as much goutweed as I ever want. If dat happens, I promise you I never cook another human in my life.")) }
            player(ChatAnim.ASKING, "Never?")
            npc("Never. Burntmeat promises. Goat taste just as good as human if you add enough goutweed. Now you go talk to My Arm; he tell you what to do.")
            options(
                DialogueOption("dragon", "Can I have all that dragon stuff as my reward?"),
                DialogueOption("lend", "Alright, I'll lend him a hand.", skipPlayer = true),
                title = "What would you like to say?"
            )

        label("dragon")
            npc(ChatAnim.ASKING, "What dragon stuff you talking 'bout?")
            player("When you were telling me about the man you cooked who talked about goutweed, there was loads of valuable stuff on the floor. Can I have it? PLEASE!")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("Sorry, ${player.username} - Burntmeat chucked dat stuff away. It no good to eat. Red metal clothes hurt troll teeth, and big whip thing get stuck in throat.")) }
            exec { player, _ -> if (isQuestComplete(player, Quests.SWAN_SONG)) loadLabel(player, "gah") else loadLabel(player, "dots") }
        label("gah")
            player(ChatAnim.ANGRY, "Gah! You're worse than the old man who wouldn't give me his hat!")
            goto("help_now")
        label("dots")
            player("...")
            goto("help_now")
        label("help_now")
            npc("You go help My Arm now.")
            exec { player, _ -> setStage(player, HEARD_STORY) }
            goto("nowhere")

        label("lend")
            player("Alright, I'll lend him a hand. But you'd better keep that promise about not cooking any more people!")
            exec { player, _ -> setStage(player, AGREED) }
            goto("nowhere")

        label("get_on")
            npc("You get on with helping My Arm, yah?")
            player("Okay, okay, I'll do it.")
            goto("nowhere")

        label("how_cauldron")
            npc("How you an' My Arm getting on with da goutweed?")
            player("He wants me to fetch something from a cauldron on Death Plateau.")
            npc(ChatAnim.ASKING, "Death Plateau, huh? Dat's quite a long way. Do you know how to get dere?")
            options(
                DialogueOption("genius", "I am a navigational genius; I'll be fine."),
                DialogueOption("maze", "This place is a maze - got any advice?"),
                title = "What would you like to say?"
            )
        label("genius")
            npc("Okieday. Just you mind out for dem troll cooks on Death Plateau - dey not as friendly as Burntmeat.")
            goto("nowhere")
        label("maze")
            npc("Okieday, listen up an' Burntmeat tell you da best way to Death Plateau...")
            exec { player, _ -> DirectionsCutscene(player).start(); loadLabel(player, "nowhere") }

        label("after_directions")
            player("Thanks, you've been remarkably helpful, considering that you're a horrible monster who eats innocent people.")
            npc("Aww! You hurry up an' get My Arm what he wanting.")
            goto("nowhere")

        label("how_lump")
            npc("How you an' My Arm getting on with da goutweed?")
            player("So far he's had me go to Death Plateau to fetch a weird lump from the cauldron there.")
            npc("Da cooks on da plateau not as good as Burntmeat.")
            goto("nowhere")

        label("how_after")
            npc("How you an' My Arm getting on with da goutweed?")
            player("So far he's had me fetch some kind of lump from a pot on Death Plateau. I can't imagine what he'll want next.")
            npc("Huh... Let me know when we got goutweed growing.")
            player("Yeah, whatever.")
            goto("nowhere")

        label("done_it")
            player(ChatAnim.HAPPY, "We've done it! My Arm's managed to grow some goutweed on the roof of the Stronghold!")
            npc(ChatAnim.ASKING, "So now we can grow goutweed whenever we want it?")
            player("Yes, he's got plenty of hardy gout tubers to grow in his little farming patch.")
            npc(ChatAnim.HAPPY, "T'ank you so much! I dunno what we'd have done if you not come through here to help us.")
            player(ChatAnim.ASKING, "So... you mentioned a reward?")
            npc(ChatAnim.HAPPY, "Oh yup, Burntmeat cooked you SPECIAL reward.")
            exec { player, _ ->
                val slots = freeSlots(player)
                if (slots > 0) addItem(player, Items.BURNT_MEAT_2146, slots)
                setStage(player, GOT_MEAT)
            }
            npc(ChatAnim.HAPPY, "LOTS of burnt meat!")
            player("...")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.HAPPY, *splitLines("See, Burntmeat promised you a reward! Anyway, it been nice to see you again, ${player.username}. Enjoy your meal.")) }
            goto("nowhere")

        label("hope_like")
            npc("Burntmeat hope you like your reward. It very special recipe Burntmeat learned when much younger troll.")
            options(
                DialogueOption("kind", "It was very kind of you.", skipPlayer = true),
                DialogueOption("worst", "That was the worst reward EVER!", skipPlayer = true),
                title = "What would you like to say?"
            )
        label("kind")
            player("Yes, it was very... kind of you.")
            npc("Ah, you polite human. Off you go now and see what My Arm want.")
            goto("nowhere")
        label("worst")
            player(ChatAnim.ANGRY, "That was the worst quest reward EVER! I get better things from killing goblins! I get better things from killing SPIDERS! Why in the world did I ever do a quest for a troll? I could have been training my skills")
            player(ChatAnim.ANGRY, "instead!")
            exec { player, _ -> if (!isQuestComplete(player, Quests.GERTRUDES_CAT)) loadLabel(player, "pest_check") }
            player(ChatAnim.ANGRY, "I could have trained a cat and got a load of death runes!")
        label("pest_check")
            exec { player, _ -> if (player.getSavedData().activityData.pestPoints <= 0) loadLabel(player, "but_no") }  // played: has points to show for it
            player(ChatAnim.ANGRY, "I could have gone back to Pest Control and helped save the universe from hideous monsters!")
        label("but_no")
            player(ChatAnim.ANGRY, "But no, I did a quest for a troll, and what did I get?")
            player(ChatAnim.ANGRY, "BURNT MEAT! What am I meant to do with burnt meat? I don't WANT burnt meat!")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.LAUGH, *splitLines("Human so funny, pretending ${if (player.isMale) "he" else "she"} don't like lovely burnt meat! Off you go now and see what My Arm wants.")) }
            goto("nowhere")
    }
}

/** My Arm, wherever the quest has put him. */
class MyArmDialogue(private val from: String = "") : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            if (from.isNotEmpty()) { loadLabel(player, from); return@exec }
            val stage = stage(player)
            val onRoof = MyArmsBigAdventure.ROOF.insideBorder(npc.location)
            loadLabel(player, when {
                stage < AGREED -> "yep"
                stage == AGREED -> "why_called"
                stage == FETCH_LUMP -> if (inInventory(player, Items.GOUTWEEDY_LUMP_9901)) "give_lump" else "lump_yet"
                stage == GAVE_LUMP -> "impressed"
                stage == ON_ROOF -> "quiet_place"
                stage == GOT_MANUAL -> if (inInventory(player, Items.FARMING_MANUAL_9903)) "read_yet" else "lost_manual"
                stage == READ_MANUAL -> "read_done"
                stage == TREAT_PATCH -> "dung_yet"
                stage == PATCH_TREATED -> "treated"
                stage == AT_ARDOUGNE -> "waitin"
                stage == AT_VILLAGE -> "village"
                stage < GOT_TUBERS -> "spoken_yet"
                stage == GOT_TUBERS -> "got_stuff"
                stage == BACK_TO_ROOF -> if (onRoof) "dulce" else "go_bank"
                stage == GROWING -> when (patch(player)) {
                    in Patch.WEEDS_3..Patch.WEEDS_1 -> "weedy"
                    Patch.RAKED, Patch.COMPOSTED -> "weeded"
                    Patch.DISEASED -> "diseased"
                    else -> "birds"
                }
                stage == BABY_ROC -> "kill_quick"
                stage == GIANT_ROC -> "behind_you"
                stage == HARVEST -> "grown"
                stage == SEE_BURNTMEAT -> "not_asked"
                stage == GOT_MEAT -> "secret"
                else -> "after"
            })
        }

        label("yep")
            npc(ChatAnim.HAPPY, "Yep, My Arm.")
            goto("nowhere")

        label("why_called")
            player(ChatAnim.ASKING, "Before I start helping you with the whole farming thing, could you just explain why you're called My Arm?")
            npc(ChatAnim.HAPPY, "Dat's easy! You know we trolls named after der first thing wot we try to eat when we young?")
            player(ChatAnim.ASKING, "Okay, so what did you try to eat?")
            npc("It were my dad's arm. I remember it look so big holding me, I just gotta give it a chew. So he done named me My Arm.")
            player(ChatAnim.ASKING, "And no one thinks it's a silly name?")
            exec { player, npc ->
                val other = getAttribute<String?>(npc, "myarm:last-name", null)
                setAttribute(npc, "myarm:last-name", player.username)
                setAttribute(player, "myarm:other", other ?: "")
                setAttribute(player, "myarm:other-male", getAttribute(npc, "myarm:last-male", true))
                setAttribute(npc, "myarm:last-male", player.isMale)
                if (other == null || other == player.username) loadLabel(player, "seen_worse")
            }
            manual { player, npc ->
                val other = getAttribute(player, "myarm:other", "")
                val male = getAttribute(player, "myarm:other-male", true)
                interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("Well, I seen worse. Most humans come through here, dey got names with like all numbers and things wot aren't even words! I met some ${if (male) "man" else "woman"} earlier wot called ${if (male) "himself" else "herself"} $other."))
            }
            goto("sorry")
        label("seen_worse")
            npc("Well, I seen worse. Most humans come through here, dey got names with like all numbers and things wot aren't even words!")
            goto("sorry") // a label is a stage of its own: the line above does not run on into it
        label("sorry")
            player(ChatAnim.LAUGH, "Okay, okay, I'm sorry! <col=800000>(snicker)</col>")
            npc("If you happy 'bout my name now, I tell you 'bout dis farming job.")
            player(ChatAnim.LAUGH, "Alright, My Arm <col=800000>(snicker snicker)</col>, tell me about it.")
            npc("Okieday. Now, I heard 'bout dese gouty thingies before. Da cooks up on Death Plateau were saying dey cooked a man wot had a lump in his pocket dat tasted like goutweed, but wasn't goutweed.")
            npc("My Arm is thinking this is da thingy we need.")
            player(ChatAnim.ASKING, "So what do we do about it?")
            npc("You go to Death Plateau and search da big cooking pot for da goutweedy lump!")
            exec { player, _ ->
                setStage(player, FETCH_LUMP)
                if (!hasTuber(player)) loadLabel(player, "no_tuber")
            }
            player("There's no need for that. I already have a tuber. Do you want to see it?")
            npc("Just do as I say, yah?")
            player("But there's no point in worrying about some weird lump on Death Plateau when I've got a tuber.")
            npc(ChatAnim.ANGRY, "I not want to see your tuber! My Arm is organised troll who gets one thing done at a time. I need da goutweedy lump from da cooking pot on Death Plateau.")
            player(ChatAnim.ANNOYED, "Hmph.")
            goto("see_burntmeat")
        label("no_tuber")
            player(ChatAnim.ASKING, "Why do I need to go there? Can't I just get you a proper gout tuber?")
            npc("Never mind tubers. You fetch me da goutweedy lump from da cooking pot of Dung 'n' Ash on Death Plateau.")
            player(ChatAnim.ANNOYED, "Hmph.")
            goto("see_burntmeat")
        label("see_burntmeat")
            npc("Go see Burntmeat - he give good directions for getting there.")
            goto("nowhere")

        label("lump_yet")
            npc(ChatAnim.ASKING, "You got da goutweedy lump yet?")
            options(
                DialogueOption("not_yet", "No, not yet."),
                DialogueOption("what_wanted", "What was it you wanted?"),
                title = "What would you like to say?"
            )
        label("not_yet")
            npc("You go getting yourself a move on, yah? My Arm getting bored. Ask Burntmeat if you needin' help findin' da place.")
            goto("nowhere")
        label("what_wanted")
            npc("You is a bit forgetful. If you like, My Arm give you nice tap on head to clear out cobbiewebs from brain.")
            player(ChatAnim.AFRAID, "No! Just tell me what it was you wanted.")
            npc("Okieday, maybe some other time. Now, what you gotta do is go to Death Plateau and fetch me da goutweedy lump from da big cooking pot.")
            player("Oh yes, how could I forget?")
            npc("Perhaps you is a bit thick in da head. Ask Burntmeat if you needin' help findin' da place.")
            goto("nowhere")

        label("give_lump")
            npc(ChatAnim.ASKING, "You got da goutweedy lump yet?")
            player("Yes, I have it. Here, take the thing.")
            npc("Huh. It looking a bit tatty...")
            player("So are you.")
            npc("... but it smelling like goutweed.")
            exec { player, _ -> if (removeItem(player, Items.GOUTWEEDY_LUMP_9901)) setStage(player, GAVE_LUMP) else loadLabel(player, "nowhere") }
            item(Item(Items.GOUTWEEDY_LUMP_9901), "My Arm has eaten the goutweedy lump.")
            player(ChatAnim.AFRAID, "You ate it!")
            npc(ChatAnim.HAPPY, "Yep, it tasting like goutweed too.")
            goto("what_now")
        label("impressed")
            npc(ChatAnim.HAPPY, "You done good fetching dat goutweedy lump. My Arm very impressed.")
            goto("what_now")
        label("what_now")
            player(ChatAnim.ASKING, "So what are you going to do now?")
            npc("Well, now My Arm know dese goutweedy lump things exist, you help me grow one, yah?")
            player("Alright. Where do you need me to start?")
            npc("My Arm done tried farming before. I stick all kindsa things in da ground, but nothing ever grow, not even when I water 'em.")
            player(ChatAnim.ASKING, "What did you plant?")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("I bin planting everythin', ${player.username}. Sticks, rocks, dead goats... you name it.")) }
            player(ChatAnim.ASKING, "And none of those things grew?")
            npc("Nope, not even a smidgen. My Arm dug 'em up again to see.")
            player(ChatAnim.ASKING, "So did you try getting help from someone who knows about farming?")
            npc("Yah, My Arm found a nice farmer and ate him, but he not help much. He taste kinda boring too.")
            player("You're not very clever, are you?")
            npc(ChatAnim.ASKING, "My ol' mum say I clever enough. What you getting at?")
            player("Oh, nothing. Maybe I should see where you've been doing all this farming?")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.HAPPY, *splitLines("Sure t'ing, ${player.username}. I show you...")) }
            // a tick on: the scene opens with a line of its own, which this talk closed as it ended
            exec { player, _ -> runTask(player, 1) { LeadCutscene(player).start() }; loadLabel(player, "nowhere") }

        label("quiet_place")
            npc("Dis is my quiet place. No other trolls come up here. It where I bin trying to grow stuff.")
            player("It's a bit windy up here.")
            exec { player, _ -> if (!hasDung(player)) loadLabel(player, "no_wind") }
            npc("Dat is good, cos you smellin' distinctly whiffy. It like you got all dung in your pockets or something. Or maybe you needing a wash.")
            player(ChatAnim.ANGRY, "I wash more than enough!")
            npc("Okieday, maybe My Arm imagining da smell.")
            goto("grow_here")
        label("no_wind")
            npc("Yup, but My Arm not mind. We trolls not get blown around by wind like diddy little humans.")
            goto("grow_here")
        label("grow_here")
            player(ChatAnim.ASKING, "So you think you could grow things here?")
            npc("I t'ink so, yah. I got book 'bout farming for you to read.")
            player(ChatAnim.ASKING, "Where in the world did YOU get a book?")
            goto("lost_manual") // a label is a stage of its own: the line above does not run on into it
        label("lost_manual")
            npc("Dat farmer I ate had a book with him. My Arm is hopin' you knows how to read.")
            exec { player, _ -> addItemOrDrop(player, Items.FARMING_MANUAL_9903); setStage(player, GOT_MANUAL) }
            player(ChatAnim.ASKING, "Farmer Gricoller's Farming Manual?")
            npc("My Arm not know what in book, so you read it, yuh? Perhaps it tell you how to grow t'ings up on mountain.")
            player("Alright, I'll have a look inside.")
            goto("nowhere")

        label("read_yet")
            npc(ChatAnim.ASKING, "You know how to read book I got off farmer?")
            player(ChatAnim.ANNOYED, "Of course I can read it! Just give me a moment.")
            npc("If you forget how to read, it not a problem. My Arm give you little tap on head and maybe you remember again, no trouble.")
            player(ChatAnim.AFRAID, "No thanks, that won't be necessary.")
            goto("nowhere")

        label("read_done")
            npc(ChatAnim.ASKING, "You know how to read book I got off farmer?")
            player("Of course; I've been reading it.")
            npc(ChatAnim.ASKING, "Dat's good. Is it any use?")
            player("There's a useful section about preparing soil for growing crops. For a mountain area, it says we need to mix three buckets of camel dung and seven buckets of supercompost into the soil.")
            npc("Urgh. Dat's a lotta camel dung.")
            exec { player, _ ->
                setStage(player, TREAT_PATCH)
                if (!inInventory(player, Items.UGTHANKI_DUNG_4601, 3)) loadLabel(player, "no_dung")
            }
            player("Fortunately, I've got enough dung with me.")
            npc("My Arm not like to say so earlier, but you bin smellin' like you done a whoopsie.")
            player(ChatAnim.ANGRY, "Thanks a lot!")
            goto("nowhere")
        label("no_dung")
            player(ChatAnim.ASKING, "Have you any dung in the Stronghold I could use?")
            npc(ChatAnim.ASKING, "Why you think trolls keep dung in Stronghold? Do you keep dung in your house?")
            player("It was worth a try.")
            npc("You could go ask a camel for some dung. I bet dey got plenty.")
            player(ChatAnim.ASKING, "Ask a camel for dung?")
            npc("Best way to get somefing: find someone who got plenty of it wot they don't want.")
            exec { player, _ ->
                loadLabel(player, when {
                    inEquipment(player, Items.CAMULET_6707) -> "camulet_worn"
                    inInventory(player, Items.CAMULET_6707) -> "camulet_carried"
                    inBank(player, Items.CAMULET_6707) -> "camulet_bank"
                    isQuestComplete(player, Quests.ENAKHRAS_LAMENT) -> "camulet_lost"
                    else -> "no_camulet"
                })
            }
        label("camulet_worn")
            player("How handy - I've got an amulet that lets me talk to camels.")
            npc("Clever human. Off you go now.")
            goto("nowhere")
        label("camulet_carried")
            player("How handy - I'm already carrying my Camulet.")
            npc("Clever human. Off you go now.")
            goto("nowhere")
        label("camulet_bank")
            player("Okay, I guess it's time for me to dig that old Camulet out of the bank.")
            npc("That could help. Off you go now.")
            goto("nowhere")
        label("camulet_lost")
            player(ChatAnim.SAD, "If only I still had that Camulet I got in that weird temple in the desert...")
            npc("Wot a shame; off you go now.")
            goto("nowhere")
        label("no_camulet")
            player("Of course, it'd be silly for me to ask a camel. I can't talk to camels. But I do remember getting some camel dung before, in some desert town once...")
            npc("My Arm is sure you'll find some way to get dung out of a camel. Now trot along.")
            goto("nowhere")

        label("dung_yet")
            npc(ChatAnim.ASKING, "You put all dat dung and stuff in da soil yet?")
            player("No, not yet. I'm working on it.")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("You be getting move on, ${player.username}.")) }
            goto("nowhere")

        label("treated")
            player("I've finished treating that soil patch for you.")
            npc(ChatAnim.HAPPY, "Good, good. Always I bin wanting a farming patch to grow things in. Da soggy bits south of here, they not work at all.")
            player(ChatAnim.ASKING, "So what do we need to do now?")
            npc("Now we do like dat man say to Burntmeat. We gotta go to Tai Bwo Wannai Village and see Murcaily 'bout growing goutweed.")
            exec { player, _ -> if (!hasTuber(player)) loadLabel(player, "boat") }
            player("We don't need to go there. I've got a gout tuber.")
            npc("I not wanna be gettin' confused with your tuber. Man tell Burntmeat we need to go see Murcaily to grow goutweed, so dat where we going.")
            player("You really need to be more flexible.")
            npc("Trolls not flexible creatures. Humans too flexible; dey got little necks wot snap easy as anything.")
        label("boat")
            player("It's a long way to Tai Bwo Wannai Village. We're going to need a boat...")
            exec { player, _ -> MyArmTravel.toArdougneDock(player); loadLabel(player, "nowhere") }

        label("waitin")
            npc(ChatAnim.ASKING, "What we waitin' for here?")
            player("I have to ask Captain Barnaby to let us onto his ship.")
            npc("Okieday, My Arm gonna let you do the talking. He not seem to like me standin' here.")
            goto("nowhere")

        label("sick")
            npc(ChatAnim.SAD, "Urrrgh! My Arm feeling sick...")
            npc("We will meet at dat village, yah?")
            exec { player, _ -> setStage(player, AT_VILLAGE) }
            player(ChatAnim.ASKING, "What?")
            player("Oh, he's gone. I hope he knows the way to Tai Bwo Wannai Village.")
            goto("nowhere")

        label("village")
            npc(ChatAnim.ASKING, "So dis is Tai Bwo Wannai Village, huh?")
            player("Yes, that's right. I've been here before when the villagers thought their village was cursed. I had to fetch some special herbs for their shaman.")
            npc(ChatAnim.ASKING, "You doin' a lot of favours for people. Is dere anything in it for you?")
            player("I usually get something. Except that time when Burntmeat made me fetch him a 'tasty human' for his stew. All he gave me was some burnt meat.")
            npc(ChatAnim.ASKING, "You not like Burntmeat's cooking?")
            player("Believe it or not, I didn't like it at all.")
            npc("Dat a pity. He planning to give you more burnt meat when you done helpin' me. Maybe My Arm think of something better for you. But first you go find Murcaily - he gotta help us grow goutweed.")
            exec { player, _ -> setStage(player, SEE_MURCAILY) }
            player("Murcaily, right.")
            goto("nowhere")

        label("spoken_yet")
            npc(ChatAnim.ASKING, "You done spoken to Murcaily 'bout goutweed yet?")
            player("I'll get around to it.")
            npc("You slow. My Arm gettin' bored.")
            goto("nowhere")

        label("after_rampage")
            player(ChatAnim.AFRAID, "What the heck was all THAT about?")
            npc("You take far too long chattin' with Murcaily. My Arm come in to hurry things up.")
            player(ChatAnim.ANGRY, "You could have really damaged their village!")
            npc("Silly humans got such flimsy homes. One good thump an' der walls come down.")
            manual { player, npc ->
                val loc = player.houseManager.location
                val house = if (loc == content.skill.construction.HouseLocation.NOWHERE) "Rimmington"
                    else loc.name.lowercase().split('_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                interpreter!!.sendDialogues(player, ChatAnim.ANGRY, *splitLines("If you ever come to $house, I'm not letting you into my house."))
            }
        label("got_stuff")
            npc(ChatAnim.ASKING, "Anyway, you got da goutweedy stuff, right?")
            exec { player, _ -> if (!inInventory(player, Items.HARDY_GOUT_TUBERS_9902)) loadLabel(player, "thrown") }
            player("Yes, I've got plenty of hardy gout tubers.")
            npc("Right. Let's get back to da ship an' go back to Ardougne. My Arm fink you need to go to da bank.")
            player(ChatAnim.ASKING, "What do you think I need from the bank?")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("See, ${player.username}, My Arm done tried planting stuff before, an' da birds around Trollheim Mountain, dey got... interested.")) }
            player(ChatAnim.ASKING, "The birds got interested in watching your farm?")
            npc("Yuh, an' dere was a great BIG one wot started trying to eat whatever I planted.")
            player(ChatAnim.ASKING, "Exactly how BIG was this bird?")
            npc("It pretty BIG. You might wanna get some food an' stuff.")
            player(ChatAnim.ASKING, "Are we talking bigger than... a pigeon?")
            npc("How 'bout we just go back to Ardougne so you can get your fightin' stuff...")
            exec { player, _ -> ShipCutscene(player, toKaramja = false).start(); loadLabel(player, "nowhere") }
        label("thrown")
            player(ChatAnim.SAD, "Actually, I seem to have thrown it away.")
            npc(ChatAnim.ANGRY, "You is dumber than a spotted kebbit! Go back an' ask Murcaily for some more!")
            goto("nowhere")

        label("go_bank")
            npc("You probably wanna go to bank now to fetch yer fightin' stuff. When you finished, go back to da Troll Stronghold. My Arm gonna be waitin' by our farming patch on da roof.")
            player(ChatAnim.ASKING, "How are you going to get back to the Troll Stronghold?")
            npc("Dat not your problem.")
            player("Alright, I'll see you there.")
            goto("nowhere")

        label("dulce")
            npc(ChatAnim.HAPPY, "Ah, dulce domum.")
            player(ChatAnim.ASKING, "What did you say?")
            npc("It mean somefing like 'Home sweet home' in some old language. My Arm is well ed-oo-cated troll, not some no-brain rockhead.")
            player("Riiight. Shall we get on with growing the goutweed now?")
            npc("Yup, dat sound good. You show me how to do dat.")
            exec { player, _ -> MyArmsBigAdventure.setPatch(player, Patch.WEEDS_3); setStage(player, GROWING) }
            player("Ok, I'll hand you what you need, and you can use it on the patch.")
            goto("nowhere")

        label("weedy")
            npc(ChatAnim.ASKING, "How's my farming coming along?")
            player("Well, you've got a nice crop of weeds.")
            npc(ChatAnim.ANGRY, "I not go to all dis trouble to grow weedies! You supposed to help me grow goutweed!")
            player("Yeah, yeah, we'll get to that in a bit.")
            npc("You give me what stuff I need to use on da patch and I use it. And hurry up, My Arm gettin' bored.")
            player("We should start by raking it.")
            npc("Okieday, you gimme a rake an' My Arm do it.")
            goto("nowhere")

        label("weeded")
            npc(ChatAnim.ASKING, "How's my farming coming along?")
            player("The patch is free from weeds, so we could plant a hardy tuber in it.")
            npc(ChatAnim.ASKING, "Already?")
            player("Well, I suppose we could treat the soil with compost first.")
            exec { player, _ -> if (getVarbit(player, VB_TUBERS) == 1) loadLabel(player, "have_tubers") }
            npc("After dat you probably wanna give me da hardy gout tuber thingies, an' maybe somefing to poke 'em into da soil.")
            goto("nowhere")
        label("have_tubers")
            npc("Also, I got plenty of da hardy gout tuber thingies, but I gonna need somefing to poke 'em into da soil.")
            goto("nowhere")

        label("irrelevant")
            npc(ChatAnim.ASKING, "I not sure what you want me to do with dat.")
            player("Oh, forget it.")
            goto("nowhere")
        label("rake_head")
            npc(ChatAnim.LAUGH, "Dat lookin' a bit short!")
            player("Oh... there should be more of it than that. Sorry.")
            goto("nowhere")
        label("rake_handle")
            npc(ChatAnim.ASKING, "What you t'ink I want with a stick, huh?")
            player("Oh... there should be more of it than that. Sorry.")
            goto("nowhere")
        label("need_tubers")
            npc(ChatAnim.ASKING, "Don't I need somefing to plant?")
            player("Oh yes, you'll need the gout tubers.")
            goto("nowhere")

        label("diseased")
            line("The goutweed has become diseased. My Arm needs some plant cure.")
            goto("nowhere")

        label("birds")
            exec { player, _ -> RocCutscene(player).start(); loadLabel(player, "nowhere") }

        label("kill_quick")
            exec { player, _ -> MyArmRocs.ensure(player) }
            npc(ChatAnim.AFRAID, "It gonna eat da goutweed - kill it, quick!")
            goto("nowhere")

        label("baby_dead")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("T'anks for saving da goutweed, ${player.username}. But I fink dis other birdie not happy with you...")) }
            player(ChatAnim.ASKING, "What other birdie?")
            goto("behind_you") // a label is a stage of its own: the line above does not run on into it
        label("behind_you")
            npc(ChatAnim.AFRAID, "Dat birdie behind you.")
            exec { player, _ -> MyArmRocs.ensure(player) }
            goto("nowhere")

        label("grown")
            npc(ChatAnim.HAPPY, "Ah, lovely goutweed all grown up.")
            player("Yep, you can harvest it now.")
            npc("I gonna need a spade.")
            player("Alright, I think I can arrange a spade for you.")
            goto("nowhere")

        label("harvested")
            npc(ChatAnim.HAPPY, "T'ank you so much for all da help! Burntmeat gonna be very pleased.")
            player("I'm just glad the goutweed grew up okay.")
            npc("My Arm just check dis da right stuff...")
            npc(ChatAnim.HAPPY, "Yup, dis is goutweed. It lovverley.")
            player(ChatAnim.AFRAID, "Don't eat it all!")
            npc("Aww, too late.")
            player("...")
            npc("You gotta go back to kitchen an' tell Burntmeat da good news. Maybe he give you nice reward for all da hard work you bin doin' for us. But if he not give you anyfing good, you come back an' see My Arm.")
            player("Thanks, I'll remember that.")
            goto("nowhere")

        label("not_asked")
            npc(ChatAnim.ASKING, "Did Burntmeat give you nice reward?")
            player("No, I haven't asked him yet.")
            npc("He downstairs in da kitchen. An' if he give you somefing rubbish, come tell My Arm. Maybe I can reward you better.")
            goto("nowhere")

        label("secret")
            npc(ChatAnim.ASKING, "Did Burntmeat give you nice reward?")
            player(ChatAnim.ANGRY, "No, he jolly well didn't. He gave me burnt meat. Again!")
            npc(ChatAnim.SAD, "Aww, dat a shame. See, Burntmeat like burnt meat. It his favourite thing to cook, an' he do it better than any other troll.")
            player(ChatAnim.ASKING, "You said you might be able to give me something better?")
            npc("Yup, an' I will. My Arm gonna tell you big hushy-hushy secret about herbs...")
            line("My Arm tells you a secret about herbs.")
            exec { player, _ -> sendChat(player, "Aha!") }
            npc("Now you know more 'bout herbs. Also, I made a new farming patch like you showed me. Whatever you plant in it, I make sure it don't get disease.")
            exec { player, _ -> if (stage(player) < COMPLETE) finishQuest(player, Quests.MY_ARMS_BIG_ADVENTURE) }
            goto("nowhere")

        label("after")
            npc("Now you know more 'bout herbs. Also, I made a new farming patch like you showed me. Whatever you plant in it, I make sure it don't get disease.")
            goto("nowhere")
    }
}

/** Captain Barnaby on Ardougne dock while My Arm stands beside you. */
class BarnabyMyArmDialogue(private val from: String = "") : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (from.isNotEmpty()) loadLabel(player, from) }
        npc(ChatAnim.AFRAID, "What in the world is that THING?")
        options(
            DialogueOption("karamja", "That is My Arm. We'd like to go to Karamja."),
            DialogueOption("later", "I think I'll come back another time."),
            title = "What would you like to say?"
        )
        label("karamja")
            npc(ChatAnim.ASKING, "This is your what?")
            player("He's a troll. His name is My Arm.")
            npc(ChatAnim.HAPPY, MY_ARM, "Yup, My Arm.")
            npc(ChatAnim.ASKING, "Whose arm?")
            player("Never mind that now, we just want to go to Karamja. Can you take us?")
            npc(ChatAnim.NEUTRAL, MY_ARM, "It was my dad's arm.")
            npc(ChatAnim.ASKING, "What about your dad's arm?")
            npc(ChatAnim.NEUTRAL, MY_ARM, "My Arm tried to eat it.")
            npc(ChatAnim.AFRAID, "Your arm did what?")
            player("Will you take us to Karamja?")
            npc(ChatAnim.AFRAID, "I don't think I want the mad troll.")
            npc(ChatAnim.AFRAID, "Or his arm.")
            player("Either you can take us to Karamja, or you can discuss it with My Arm.")
            npc(ChatAnim.AFRAID, "Oh no, not your arm too...")
            player(ChatAnim.ASKING, "So you'll take us?")
            npc("Alright, just get the arm thing onto the ship.")
            exec { player, _ -> ShipCutscene(player, toKaramja = true).start(); loadLabel(player, "nowhere") }
        label("later")
            npc(ChatAnim.AFRAID, "But... that thing?")
            player("Oh, he'll be fine just standing here.")
            goto("nowhere")
    }
}

/** Murcaily, by the Hardwood Grove, about hardy gout tubers. */
class MurcailyMyArmDialogue(private val from: String = "") : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (from.isNotEmpty()) { loadLabel(player, from); return@exec }
            val stage = stage(player)
            loadLabel(player, when {
                stage == AT_VILLAGE -> "where_troll"
                stage == SEE_MURCAILY -> "anything"
                stage == MURCAILY_WAITING -> "asking_again"
                stage == GOT_TUBERS && !inInventory(player, Items.HARDY_GOUT_TUBERS_9902) -> "asking_again"
                else -> "greet"
            })
        }
        label("greet")
            npc("Is there anything I can do for you, Bwana?")
            goto("nowhere")

        label("where_troll")
            npc("Is there anything I can do for you, Bwana?")
            player(ChatAnim.ASKING, "Have you seen My Arm around here?")
            npc(ChatAnim.ASKING, "Umm... Bwana... I can see both of them. They are attached to your shoulders, yes?")
            player(ChatAnim.ANNOYED, "What? Oh, forget I said that! Have you seen a troll around here?")
            npc("I do not know what one of those is, Bwana, but I am sure there are none in our village.")
            player(ChatAnim.ANNOYED, "Dratted creature - where can he be? He was meant to be coming here.")
            npc("Well, Bwana, when I am looking for someone, I find it helps to think about where they may be. If your friend was travelling this way, he is surely between here and the place where you last saw him.")
            player(ChatAnim.THINKING, "Let's see... I saw him in Brimhaven, but he ran off. He was coming this way to your village.")
            npc("Then perhaps you should look for your friend along the route to Brimhaven.")
            player(ChatAnim.HAPPY, "Thanks!")
            goto("nowhere")

        label("anything")
            npc("Is there anything I can do for you, Bwana?")
            options(
                DialogueOption("favour", "A troll called My Arm wants a favour...", skipPlayer = true),
                title = "What would you like to say?"
            )
        label("favour")
            player("A troll called My Arm wants a favour from you. He wants to grow goutweed and he thinks you can help.")
            npc(ChatAnim.ASKING, "What's a troll? And what was that about your arm, Bwana?")
            player(ChatAnim.ANNOYED, "I really don't want to discuss it. Can you help this creature grow goutweed?")
            npc(ChatAnim.ASKING, "Goutweed? People grow it in farming patches all the time. Have you tried planting a gout tuber in your patch?")
            player(ChatAnim.ANNOYED, "No, the silly troll won't listen. He had me bring him all the way down from the mountains to ask you about it.")
            npc("You want to grow it in the mountains, Bwana? That might be more difficult. Gout tubers only grow well in warm places with plenty of sun.")
            player(ChatAnim.ASKING, "You mean we aren't going to be able to grow it in the mountains?")
            npc("No, not with a normal gout tuber. Those just won't survive the conditions. You'll need a special hardy gout tuber.")
            player(ChatAnim.ASKING, "Oh, wonderful. Can you give me some of those, please?")
            npc("Oh no, Bwana. Those are far too valuable to give away.")
            player("You owe me a bit of favour for the work I've been doing around the village. Are you sure you can't let me have some hardy gout tubers for the troll?")
            exec { player, _ -> if (favour(player) < FAVOUR_NEEDED) loadLabel(player, "no_favour") }
            npc("Oh, I suppose I could let you have one. But only because you've got over sixty percent favour. If we didn't owe you so much for your help, I'd not be giving out hardy gout tubers.")
        label("grows_like")
            player(ChatAnim.ASKING, "So this hardy tuber will grow like any other herb seed?")
            npc("It grows much faster than any other I have seen, Bwana. But remember, although it is hardy enough to grow in the cold mountain lands, it may still become diseased.")
            exec { player, _ -> if (freeSlots(player) > 0) loadLabel(player, "give_one") }
            player("Hang on. I can't hold any more stuff just now. I'll get back to you in a minute.")
            npc("You are wise, Bwana. I have seen many an adventurer accidentally drop valuable items on the floor through trying to hold too many things.")
            exec { player, _ -> setStage(player, MURCAILY_WAITING) }
            goto("nowhere")
        label("give_one")
            exec { player, _ -> addItem(player, Items.HARDY_GOUT_TUBERS_9902) }
            item(Item(Items.HARDY_GOUT_TUBERS_9902), "Murcaily has given you a hardy gout tuber.")
            exec { player, _ ->
                if (stage(player) >= GOT_TUBERS) { loadLabel(player, "nowhere"); return@exec }
                MyArmsBigAdventure.spendFavour(player)
                RampageCutscene(player).start()
                loadLabel(player, "nowhere")
            }

        label("no_favour")
            npc(ChatAnim.THINKING, "Oh, I hadn't thought of that...")
            npc(ChatAnim.SAD, "No, Bwana, I'm very sorry, but you'll need to do a bit more work for us before we'll be able to spare you any hardy gout tubers.")
            player(ChatAnim.ASKING, "Roughly how much more favour do I need?")
            npc(ChatAnim.THINKING, "Let me see... I think if you get it up to 60 percent, I'd be able to let you have a hardy gout tuber for your friend.")
            player(ChatAnim.ASKING, "I don't suppose you'd accept trading sticks instead?")
            npc("Sorry, Bwana, but I don't need those. I get plenty of trading sticks from all the people wanting to use my hardwood grove. Hardy gout tubers are too precious to be bought like that.")
            exec { player, _ -> setStage(player, MURCAILY_WAITING) }
            goto("nowhere")

        label("asking_again")
            player("I was asking you about hardy goutweed...")
            exec { player, _ -> if (favour(player) >= FAVOUR_NEEDED || stage(player) >= GOT_TUBERS) loadLabel(player, "owe_big") }
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines("Yes, Bwana, I remember. You wanted a hardy gout tuber so your friend could grow goutweed on his mountain. But you only have ${favour(player).coerceIn(0, 59)} percent favour in our village. Come back to me with at least 60 percent favour and I will let you have what you need.")) }
            player("Fair enough.")
            goto("nowhere")
        label("owe_big")
            npc("Yes, Bwana, I remember. We owe you big-time for the work you done in Tai Bwo Wannai Village, so I can let you have a hardy gout tuber for your friend to grow on his mountain.")
            goto("grows_like")
    }
}
