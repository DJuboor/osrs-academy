package content.quest.trollromance

import content.data.Quests
import content.quest.trollromance.TrollRomance.Companion.ARRG_DEFEATED
import content.quest.trollromance.TrollRomance.Companion.ASK_DUNSTAN
import content.quest.trollromance.TrollRomance.Companion.BRING_FLOWER
import content.quest.trollromance.TrollRomance.Companion.FIGHT_ARRG
import content.quest.trollromance.TrollRomance.Companion.FIND_TROLLWEISS
import content.quest.trollromance.TrollRomance.Companion.GET_FLOWER
import content.quest.trollromance.TrollRomance.Companion.MATERIALS
import content.quest.trollromance.TrollRomance.Companion.TALK_TO_AGA
import content.quest.trollromance.TrollRomance.Companion.TROLLWEISS
import content.quest.trollromance.TrollRomance.Companion.WAX_SLED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Troll Romance's people. Every line is the OSRS transcript's (`Transcript_Troll Romance.wikitext`; the before and
 * after lines are `Transcript:Ug`, `Transcript:Aga` and `Transcript:Arrg`), word for word, with its option labels.
 */

class UgDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TrollRomance.stage(player)) {
                0 -> "start"
                TALK_TO_AGA -> "aga_yet"
                FIND_TROLLWEISS, ASK_DUNSTAN, MATERIALS, WAX_SLED -> "returning"
                GET_FLOWER, BRING_FLOWER -> if (inInventory(player, TROLLWEISS)) "flower" else "still_looking"
                FIGHT_ARRG -> "arrg_yet"
                ARRG_DEFEATED -> "finish"
                else -> "after"
            })
        }

        label("start")
            npc(ChatAnim.ANGRY, "Arrrghhh, die man-thing!")
            npc(ChatAnim.CRYING, "Ahhh, it no use, I too sad!")
            options(
                DialogueOption("problem", "Awww, you poor troll. What seems to be the problem?"),
                DialogueOption("laugh", "Hahahahaha... a crying Troll", "Hahahahaha... a crying Troll.", ChatAnim.LAUGH)
            )

        label("problem")
            npc(ChatAnim.CRYING, "I love Aga, she so beautiful, she smell so nice, like rotting dead ice wolf!")
            npc(ChatAnim.CRYING, "But Arrg that... arrrrrg! He together with Aga and he much stronger than Ug. He rip Ug apart!")
            player(ChatAnim.ASKING, "Who is Aga?")
            npc(ChatAnim.CRYING, "She most beautiful troll in world.")
            npc(ChatAnim.CRYING, "Ug want to marry Aga, but she with Arrg!")
            exec { player, _ ->
                if (!TrollRomanceRules.canStart(player)) loadLabel(player, "cannot_start")
            }
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start the Troll Romance quest?"
            )

        label("cannot_start")
            exec { player, _ ->
                sendMessage(player, "You need to have completed Troll Stronghold and have an Agility level of 28 to help Ug.")
            }

        label("yes")
            player("Don't worry now, I'll see what I can do.")
            exec { player, _ -> if (!startQuest(player, Quests.TROLL_ROMANCE)) loadLabel(player, "end") }
            npc(ChatAnim.HAPPY, "You help Ug? You nice, maybe Ug not eat you!")
            player(ChatAnim.THINKING, "Errrr... thanks... I think?")
            player("I will go and talk to Aga.")

        label("no")
            player(ChatAnim.LAUGH, "A crying troll who's in love?! This just gets better and better!")

        label("laugh")
            player(ChatAnim.LAUGH, "I bet all the other trolls laugh at you!")
            npc(ChatAnim.ANGRY, "Go away, man-thing, leave Ug alone!")
            player(ChatAnim.LAUGH, "Hahahahaa!")

        label("aga_yet")
            npc(ChatAnim.ASKING, "You talk to Aga yet?")
            player(ChatAnim.SAD, "Sorry not yet...")

        label("returning")
            npc(ChatAnim.ASKING, "You talk to Aga yet?")
            player("Yes, she said that she really wants a certain flower! Trollweiss, I think she called it.")
            npc(ChatAnim.CRYING, "Oh no! Then Ug no chance, Trollweiss not found in years!")
            player(ChatAnim.HAPPY, "Don't worry I'll find it for you!")
            npc(ChatAnim.CRYING, "You no chance, Ug no chance, need someone who live whole life in mountains. Ug no know anyone like that...")
            player(ChatAnim.THINKING, "Hang on a sec...")

        label("still_looking")
            npc(ChatAnim.ASKING, "Have you got flower yet?")
            player(ChatAnim.SAD, "Sorry, I'm still looking.")

        label("flower")
            npc(ChatAnim.ASKING, "Have you got flower yet?")
            player(ChatAnim.HAPPY, "Yes, I've got it right here.")
            exec { player, _ ->
                if (!removeItem(player, TROLLWEISS)) { loadLabel(player, "end"); return@exec }
                TrollRomance.setStage(player, FIGHT_ARRG)
            }
            npc(ChatAnim.HAPPY, "Thanks man-thing. Ug so happy!")
            npc(ChatAnim.SCARED, "But me too scared to give Trollweiss to Aga because Arrg will eat Ug for breakfast.")
            player(ChatAnim.ANGRY, "What? So I have to get rid of Arrg as well? After all this trouble I should be the one getting the girl...")
            player(ChatAnim.THINKING, "Then again maybe not.")
            npc(ChatAnim.ANGRY, "You no touch Aga. Ug kill you.")
            player("Ok, I'll tell Arrg you said that. Shall I tell him to meet you here?")
            npc(ChatAnim.SCARED, "No, no, no, wait! Ug just joke, oh great man-legend. Ug puny, you strong.")
            player(ChatAnim.HAPPY, "I suppose I am a bit of a legend. Ok I'll do it!")

        label("arrg_yet")
            npc(ChatAnim.ASKING, "You defeat Arrg yet?")
            player("No, not yet. Something like this requires careful planning.")

        label("finish")
            npc(ChatAnim.ASKING, "You defeat Arrg yet?")
            player(ChatAnim.HAPPY, "Yes, he has been defeated.")
            npc(ChatAnim.HAPPY, "You very strong and nice. Take pretty rocks as thanks.")
            player(ChatAnim.HAPPY, "Thanks, Ug. So, now you can go and speak to Aga!")
            npc(ChatAnim.SCARED, "I too scared.")
            player(ChatAnim.ANGRY, "Has anyone ever told you that you are a useless troll? My grandmother has more guts than you and she doesn't even have her teeth anymore!")
            npc(ChatAnim.ANGRY, "Whaaat? Man-thing want to die? Ug no scared of you or your grandmother! Ug show you. Ug go to Aga now.")
            exec { player, _ -> finishQuest(player, Quests.TROLL_ROMANCE) }

        label("after")
            player(ChatAnim.ASKING, "How did it go with Aga?")
            npc(ChatAnim.HAPPY, "I give Trollweiss to Aga and she say it taste very nice. She very happy and we together now.")
            player(ChatAnim.ANGRY, "What?! I went through all that trouble to get a snack for a hungry troll?")
            npc(ChatAnim.CRYING, "Thank you many for getting Ug together with Aga. We much happy together! I so happy I can't stop crying!")

        label("end")
    }
}

class AgaDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TrollRomance.stage(player)) {
                0 -> "before"
                TALK_TO_AGA -> "first"
                in FIND_TROLLWEISS until TrollRomance.COMPLETE -> "again"
                else -> "after"
            })
        }

        label("before")
            npc("What man-thing want?")
            player("Errr... I've got to go.")

        label("first")
            npc(ChatAnim.ASKING, "What you want, man-thing?")
            options(
                DialogueOption("hairy", "Well... you're big and hairy?"),
                DialogueOption("love_life", "So... how's your... um... love life?", skipPlayer = true),
                DialogueOption("go", "Errr... I've got to go.")
            )

        label("hairy")
            npc(ChatAnim.HAPPY, "Thanks, me very careful about looks!")
            player(ChatAnim.THINKING, "Errr...")
            goto("first_menu")

        label("first_menu")
            options(
                DialogueOption("hairy", "Well... you're big and hairy?"),
                DialogueOption("love_life", "So... how's your... um... love life?", skipPlayer = true),
                DialogueOption("go", "Errr... I've got to go.")
            )

        label("love_life")
            player(ChatAnim.THINKING, "(I can't believe I am asking a troll about her love life!!)")
            player(ChatAnim.ASKING, "So... how's your... um... love life?")
            npc("It ok, I with Arrg, he very strong and mighty but sometimes...")
            npc(ChatAnim.SAD, "I not know if he love Aga, He say he will show he love by bringing me flower Trollweiss.")
            exec { player, _ -> TrollRomance.setStage(player, FIND_TROLLWEISS) }
            npc(ChatAnim.HAPPY, "It a very rare, beautiful flower, it very special!")
            npc("It grow somewhere in these mountains.")
            player(ChatAnim.THINKING, "(Maybe trolls DO have a romantic streak!)")
            player(ChatAnim.ASKING, "And Arrg said he would get you the flower?")
            npc(ChatAnim.HAPPY, "He very strong, if he love Aga he will get Trollweiss.")
            options(
                DialogueOption("go", "Errr... I've got to go."),
                DialogueOption("ug", "So... what do you think about Ug?")
            )

        label("ug")
            npc(ChatAnim.ASKING, "Who?")
            player(ChatAnim.SAD, "You know that wimpy, crying... nevermind.")

        label("go")

        label("again")
            npc(ChatAnim.HAPPY, "Aga can't wait for Trollweiss. Arrg will show his love!")
            options(
                DialogueOption("go", "Well, got to go... see you.", "Errr... I've got to go."),
                DialogueOption("ug", "So... what do you think about Ug?")
            )

        label("after")
            npc(ChatAnim.HAPPY, "Thanks for getting Aga and Ug happy. Without you Ug too shy, Aga so in love with Ug!")
    }
}

class ArrgDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (TrollRomance.stage(player)) {
                0 -> "before"
                FIGHT_ARRG -> "challenge"
                in ARRG_DEFEATED..TrollRomance.COMPLETE -> "after"
                else -> "during"
            })
        }

        label("before")
            npc(ChatAnim.ANGRY, "Aaaarrrrrghhh!")
            player(ChatAnim.SCARED, "O-oh, he seems cheesed off...")

        label("during")
            npc(ChatAnim.ANGRY, "Whaaaaaaaat?")
            player(ChatAnim.SCARED, "Ehh, Excuse me... Mr. Troll, sir, ")
            options(
                DialogueOption("strong", "How did you grow so big and strong?"),
                DialogueOption("girlfriend", "Your girlfriend said you know where to find Trollweiss?"),
                DialogueOption("go", "I've got to go.")
            )

        label("strong")
            npc(ChatAnim.ANGRY, "Get away from Arrg, puny man-maggot. Or you lunch!")

        label("girlfriend")
            npc(ChatAnim.ASKING, "Girlfriend? Which one?")
            player(ChatAnim.THINKING, "Errr... Aga.")
            npc(ChatAnim.HAPPY, "Yes, she good cook and wash but talk too many. Arrg strong troll, Arrg mighty troll, Arrg have many girlfriends!")
            player(ChatAnim.ANGRY, "(What a jerk!)")
            player("Yes, yes, you're great, but what about the Trollweiss?")
            npc("I no know, I just say to make Aga shut up!")
            player(ChatAnim.ASKING, "So you don't actually know where to find the Trollweiss?")
            player(ChatAnim.SAD, "Great...")

        label("go")

        label("challenge")
            npc(ChatAnim.ANGRY, "Whaaaaaaaat?")
            player(ChatAnim.SCARED, "Ehh, Excuse me... Mr. Troll, sir, ")
            options(
                DialogueOption("kill", "I am here to kill you!", expression = ChatAnim.ANGRY),
                DialogueOption("deserves", "Aga deserves better than you.", expression = ChatAnim.ANGRY),
                DialogueOption("go", "I've got to go.")
            )

        label("kill")
            npc(ChatAnim.HAPPY, "Very good, Arrg was getting hungry.")
            player("But not in front of the lady, let's take it outside.")
            exec { player, npc -> TrollRomanceRules.toArena(player, npc) }

        label("deserves")
            npc(ChatAnim.ANGRY, "What you mean? Arrg strong troll, Arrg mighty troll. Every troll woman want Arrg.")
            player(ChatAnim.ANGRY, "But you don't love her!")
            npc(ChatAnim.THINKING, "This concept of 'love' confuses and infuriates Arrg.")
            player(ChatAnim.ANGRY, "Looks like I'm going to have to teach you a lesson in 'love'.")
            player("But not in front of the lady, let's take it outside.")
            exec { player, npc -> TrollRomanceRules.toArena(player, npc) }

        label("after")
            npc(ChatAnim.SCARED, "Oh mighty man-warrior, please no hurt Arrg.")
    }
}

/** Tenzing's Trollweiss topic; [content.area.trollheim.TenzingDialogue] opens it. */
class TenzingTrollweissDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("It has been a long time since someone has asked me about Trollweiss.")
        npc("In the old days Trollweiss could be found all over the mountains, but recently it has been disappearing!")
        npc(ChatAnim.THINKING, "There is one place, where I am sure it still grows, but it is impossible to get to.")
        player(ChatAnim.HAPPY, "Nothing's impossible, if you put your mind to it!")
        npc(ChatAnim.LAUGH, "Ahhh, the youth of today. So sure of their prowess. But who am I to stop you from walking into your doom, if that is what you wish to do!")
        player(ChatAnim.ANGRY, "Spare me with the lectures and tell me where to find this flower!")
        npc("Well, you will need to enter the domain of the ice trolls! This is an area full of wicked beasts and biting cold. From there you will find a way down a slope to a plateau where the Trollweiss grows.")
        npc("It used to be easy to get to this plateau, but it is now snowed over and virtually inaccessible. That's global warming for you!")
        player(ChatAnim.THINKING, "There must be a way to get there.")
        npc(ChatAnim.THINKING, "There is maybe one thing...")
        player(ChatAnim.ASKING, "Go on.")
        npc("If you could make some sort of sled, you could probably get down there but I don't know where that would lead you, as you will not be able to go up the mountain again.")
        options(
            DialogueOption("bad_idea", "That doesn't sound like a very good idea to me!"),
            DialogueOption("sled", "What would I need to make such a sled?", expression = ChatAnim.ASKING),
            DialogueOption("go", "I've got to go.")
        )

        label("bad_idea")
            npc(ChatAnim.ANGRY, "Pah, who are you to talk? Without me you would never have found the secret path to the plateau!!")

        label("sled")
            npc(ChatAnim.THINKING, "Well, I'm no expert. Maybe you should speak to someone who knows more about such technical stuff.")
            player(ChatAnim.ASKING, "Like who?")
            exec { player, _ -> if (TrollRomance.stage(player) == FIND_TROLLWEISS) TrollRomance.setStage(player, ASK_DUNSTAN) }
            npc("Why don't you ask Dunstan. He's always helped me with my spiked boots.")
            player(ChatAnim.HAPPY, "Thank you very much for the information.")

        label("go")
            npc("See you later")
    }
}

/**
 * Dunstan's "Talk about a quest." while Troll Romance wants a sled from him, or after it when the player has lost
 * theirs; [content.area.burthorpe.DunstanDialogue] opens it, and "Talk about something else."
 * hands back to it.
 */
class DunstanSledDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("quest", "Talk about a quest.", skipPlayer = true),
            DialogueOption("else", "Talk about something else.", skipPlayer = true)
        )

        label("quest")
            exec { player, _ ->
                loadLabel(player, when (TrollRomance.stage(player)) {
                    ASK_DUNSTAN -> "ask"
                    WAX_SLED -> if (TrollRomanceRules.hasAnySled(player)) "hello_again" else "materials"
                    else -> "materials"
                })
            }

        label("ask")
            player(ChatAnim.HAPPY, "Hi!")
            npc(ChatAnim.HAPPY, "Hi! Did you want something?")
            options(
                DialogueOption("need_sled", "I need a sled!!", expression = ChatAnim.HAPPY),
                DialogueOption("else", "Is it OK if I use your anvil?", skipPlayer = true),
                DialogueOption("nothing", "Nothing, thanks.")
            )

        label("need_sled")
            npc(ChatAnim.LAUGH, "Haha, very funny! Aren't you a bit old for rolling around in the snow?")
            options(
                DialogueOption("yes_old", "Yes."),
                DialogueOption("no_old", "No.")
            )

        label("yes_old")
            npc(ChatAnim.ASKING, "So why do you need a sled then?")
            player("I need the sled to get to a certain location in the mountains.")
            goto("design")

        label("no_old")
            npc(ChatAnim.LAUGH, "Hahahaha.")
            player(ChatAnim.HAPPY, "No, I actually still like rolling around in the snow.")
            npc(ChatAnim.LAUGH, "Well, I guess some of us never grow up!")
            player("I need the sled to get to a certain location in the mountains.")
            goto("design")

        label("design")
            npc(ChatAnim.HAPPY, "Well, since you've helped my family out a couple of times, I'd be glad to build a sled for you.")
            npc(ChatAnim.THINKING, "Let me think...")
            npc(ChatAnim.THINKING, "...")
            exec { player, _ -> TrollRomance.setStage(player, MATERIALS) }
            npc("Yeah, that should do it. I will need some yew or maple logs, a bar of iron and some rope.")
            npc("I should have my designs ready by the time you have brought me all the materials.")

        label("nothing")

        label("materials")
            npc(ChatAnim.ASKING, "Have you got all the materials for the sled yet?")
            exec { player, _ -> if (TrollRomanceRules.hasMaterials(player)) loadLabel(player, "has_materials") }
            player(ChatAnim.SAD, "No, I haven't got everything yet.")
            npc("Well, unfortunately I can't make the sled without all the materials.")

        label("has_materials")
            player(ChatAnim.HAPPY, "Yes, I have all the materials for the sled.")
            exec { player, _ -> if (!TrollRomanceRules.buildSled(player)) loadLabel(player, "end") }
            item(Item(TrollRomance.SLED), "Dunstan takes the materials and some of his tools and starts making a sled. After a while Dunstan hands you a finished sled.")
            npc("Well, here's the sled but it will need to be waxed. The wax will need to both protect the sled as well as smoothen it.")
            npc("Maybe if you mix some wax with a bit of swamp tar it will achieve the desired effect. You'll also need something to store the wax in... like a cake tin.")
            goto("wax_menu_first")

        label("wax_menu_first")
            options(
                DialogueOption("wax", "Where can I get wax from?"),
                DialogueOption("tar", "Where can I get swamp tar from?"),
                DialogueOption("else_need", "What else do I need?")
            )

        label("hello_again")
            npc(ChatAnim.HAPPY, "Hello again.")
            goto("wax_menu")

        label("wax_menu")
            options(
                DialogueOption("wax", "Where can I get wax from?"),
                DialogueOption("tar", "Where can I get swamp tar from?"),
                DialogueOption("else_need", "What else do I need?"),
                DialogueOption("see_you", "See you!")
            )

        label("wax")
            npc(ChatAnim.THINKING, "I don't know. I'm a smith! But maybe you should look for some bees.")
            goto("wax_menu")

        label("tar")
            npc("The swamp of course! It's south of Lumbridge.")
            goto("wax_menu")

        label("else_need")
            npc("You will also need a cake tin to store the wax in.")
            goto("wax_menu")

        label("see_you")
            npc(ChatAnim.HAPPY, "Thank you, come again.")

        label("else")
            exec { player, npc ->
                setAttribute(player, TrollRomanceRules.DUNSTAN_SKIP, true)
                player.dialogueInterpreter.open(NPCs.DUNSTAN_1082, npc)
            }

        label("end")
    }
}

/** The quest's item and stage rules shared by its dialogues and listeners. */
object TrollRomanceRules {
    const val DUNSTAN_SKIP = "troll-romance:dunstan-else"
    private val LOGS = intArrayOf(Items.MAPLE_LOGS_1517, Items.YEW_LOGS_1515)

    fun canStart(player: Player) = TrollRomanceQuest.requirementsMet(player)

    fun hasAnySled(player: Player) = intArrayOf(TrollRomance.SLED, TrollRomance.WAXED_SLED).any {
        inInventory(player, it) || inEquipment(player, it) || inBank(player, it)
    }

    fun hasMaterials(player: Player) =
        LOGS.any { inInventory(player, it) } && inInventory(player, Items.IRON_BAR_2351) && inInventory(player, Items.ROPE_954)

    fun buildSled(player: Player): Boolean {
        val log = LOGS.firstOrNull { inInventory(player, it) } ?: return false
        if (!removeItemsIfPlayerHasEnough(player, Item(log), Item(Items.IRON_BAR_2351), Item(Items.ROPE_954))) return false
        addItemOrDrop(player, TrollRomance.SLED)
        TrollRomance.setStage(player, WAX_SLED)
        return true
    }

    /** Whether Dunstan's quest topic is the one to show: the quest wants a sled, or a finished player lost theirs. */
    fun dunstanHasQuestTopic(player: Player): Boolean {
        val stage = TrollRomance.stage(player)
        return stage in ASK_DUNSTAN..WAX_SLED || (stage > WAX_SLED && !hasAnySled(player))
    }

    /** "But not in front of the lady, let's take it outside." Player and Arrg go to the troll arena. */
    fun toArena(player: Player, npc: NPC) {
        closeDialogue(player)
        TrollArena.challenge(player)
    }
}

/** The start requirement as the quest itself states it (Troll Stronghold and 28 Agility, boostable). */
object TrollRomanceQuest {
    fun requirementsMet(player: Player) =
        isQuestComplete(player, Quests.TROLL_STRONGHOLD) && getDynLevel(player, core.game.node.entity.skill.Skills.AGILITY) >= 28
}

/** The one hook in [content.area.burthorpe.DunstanDialogue]: the sled topic comes first when it applies. */
object DunstanSledHook {
    fun answer(player: Player, npc: NPC?): Boolean {
        if (npc == null) return false
        if (getAttribute(player, TrollRomanceRules.DUNSTAN_SKIP, false)) {
            removeAttribute(player, TrollRomanceRules.DUNSTAN_SKIP)
            return false
        }
        if (!TrollRomanceRules.dunstanHasQuestTopic(player)) return false
        player.dialogueInterpreter.close()
        DialogueLabeller.open(player, DunstanSledDialogue(), npc)
        return true
    }
}
