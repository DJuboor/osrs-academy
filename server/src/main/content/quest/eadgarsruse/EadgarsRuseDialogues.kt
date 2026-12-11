package content.quest.eadgarsruse

import content.data.Quests
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_CHICKENS
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_CLOTHES
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_GRAIN
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_LOGS
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_PETE_CHUNKS
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_PETE_VODKA
import content.quest.eadgarsruse.EadgarsRuse.Companion.COMPLETE
import content.quest.eadgarsruse.EadgarsRuse.Companion.EXPLAINED_PLAN
import content.quest.eadgarsruse.EadgarsRuse.Companion.GOT_BURNT_MEAT
import content.quest.eadgarsruse.EadgarsRuse.Companion.GOT_FAKE_MAN
import content.quest.eadgarsruse.EadgarsRuse.Companion.GOT_PARROT_BACK
import content.quest.eadgarsruse.EadgarsRuse.Companion.HID_PARROT
import content.quest.eadgarsruse.EadgarsRuse.Companion.NEEDS_ITEMS
import content.quest.eadgarsruse.EadgarsRuse.Companion.NEEDS_PARROT
import content.quest.eadgarsruse.EadgarsRuse.Companion.NEEDS_PARROT_BACK
import content.quest.eadgarsruse.EadgarsRuse.Companion.NEEDS_POTION
import content.quest.eadgarsruse.EadgarsRuse.Companion.SPOKEN_BURNTMEAT_FIRST
import content.quest.eadgarsruse.EadgarsRuse.Companion.SPOKEN_BURNTMEAT_SECOND
import content.quest.eadgarsruse.EadgarsRuse.Companion.SPOKEN_EADGAR_FIRST
import content.quest.eadgarsruse.EadgarsRuse.Companion.STARTED
import content.quest.eadgarsruse.EadgarsRuse.Companion.UNLOCKED_STOREROOM
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of Eadgar's Ruse. Lines are the 2004 script's (Sanfew, Mad Eadgar, Burntmeat, Parroty Pete,
 * Tegid), kept word for word. The parrot and the fake man speak with the heads of NPCs 4535 and 4460.
 */

private const val PARROT = NPCs.PARROT_4535
private const val FAKE_MAN = NPCs.FAKE_MAN_4460

/** Any one log Eadgar will take for a bowl of stew. */
private val STEW_LOGS = intArrayOf(Items.LOGS_1511, Items.OAK_LOGS_1521, Items.WILLOW_LOGS_1519, Items.MAPLE_LOGS_1517, Items.YEW_LOGS_1515, Items.MAGIC_LOGS_1513, Items.TEAK_LOGS_6333, Items.MAHOGANY_LOGS_6332, Items.ACHEY_TREE_LOGS_2862)

/** Grimy herbs Sanfew gives for goutweed, weighted as the common herb table: guam .. dwarf weed. */
private val HERBS = intArrayOf(199, 201, 203, 205, 207, 209, 211, 213, 215, 2485, 217)
private val HERB_WEIGHTS = intArrayOf(32, 24, 18, 14, 11, 8, 6, 5, 4, 3, 3)

fun randomHerb(): Int {
    var roll = RandomFunction.random(HERB_WEIGHTS.sum())
    for (i in HERBS.indices) {
        roll -= HERB_WEIGHTS[i]
        if (roll < 0) return HERBS[i]
    }
    return HERBS[0]
}

/** Sanfew, once Druidic Ritual is done: he starts the quest, sends you to Tegid, ends it and trades goutweed for herbs. */
class SanfewEadgarDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ASKING, "What can I do for you young 'un?")
        exec { player, _ ->
            val stage = EadgarsRuse.stage(player)
            loadLabel(player, when {
                stage == UNLOCKED_STOREROOM && inInventory(player, Items.GOUTWEED_3261) -> "complete"
                stage >= COMPLETE -> if (inInventory(player, Items.GOUTWEED_3261)) "post_have" else "post_none"
                stage == NEEDS_ITEMS && !getAttribute(player, ATTR_CLOTHES, false) && !EadgarsRuse.owns(player, Items.DIRTY_ROBE_3267) -> "dirty"
                stage >= STARTED -> "reminder_opts"
                else -> "before"
            })
        }

        label("before")
            options(
                DialogueOption("more_work", "Have you any more work for me, to help reclaim the circle?", "Have you any more work for me to help reclaim the stone circle?", ChatAnim.ASKING),
                DialogueOption("dont_need", "Actually I don't need to speak to you.", "Actually, I don't need to speak to you.")
            )

        label("reminder_opts")
            options(
                DialogueOption("reminder", "What was I meant to be doing again?"),
                DialogueOption("dont_need", "Actually I don't need to speak to you.", "Actually, I don't need to speak to you.")
            )

        label("post_have")
            options(
                DialogueOption("exchange", "I have some more goutweed for you.", expression = ChatAnim.HAPPY),
                DialogueOption("more_work", "Have you any more work for me, to help reclaim the circle?", "Have you any more work for me to help reclaim the stone circle?", ChatAnim.ASKING),
                DialogueOption("dont_need", "Actually I don't need to speak to you.", "Actually, I don't need to speak to you.")
            )

        label("post_none")
            options(
                DialogueOption("exchange_none", "Did you say you needed more goutweed?"),
                DialogueOption("more_work", "Have you any more work for me, to help reclaim the circle?", "Have you any more work for me to help reclaim the stone circle?", ChatAnim.ASKING),
                DialogueOption("dont_need", "Actually I don't need to speak to you.", "Actually, I don't need to speak to you.")
            )

        label("dont_need")
            npc("Well, we all make mistakes sometimes.")
            exec { player, _ -> sendMessage(player, "Sanfew grunts.") }

        label("more_work")
            exec { player, _ ->
                loadLabel(player, when {
                    EadgarsRuse.stage(player) != 0 -> "not_now"
                    !isQuestComplete(player, Quests.TROLL_STRONGHOLD) -> "not_now"
                    getStatLevel(player, Skills.HERBLORE) < 31 -> "not_yet"
                    else -> "offer"
                })
            }

        label("not_now")
            npc("Well, not right now I don't think young 'un. In fact, I need to make some more preparations myself for the ritual. Rest assured, if I need any more help I will ask you again.")

        label("not_yet")
            npc("Not just yet, young 'un.")
            line("You do not meet all of the requirements to start the Eadgar's Ruse quest.")

        label("offer")
            npc(ChatAnim.HAPPY, "Ah, you've come just in time. I need a certain herb for the next part of the purification ritual...")
            npc("It used to be quite common, but nowadays only the trolls know where to find it. They use it in their cooking, you see. It's a very prized ingredient.")
            player("And what exactly do you want me to do?")
            npc("Journey to the north into the land of the trolls, and find the secret of the herb the trolls call 'goutweed'.")
            npc("My friend Eadgar lives in the area, and he may be able to help you. Bring some goutweed back and I will teach you something useful.")
            options(
                DialogueOption("accept", "I'll do it.", expression = ChatAnim.HAPPY),
                DialogueOption("decline", "No thanks.")
            )

        label("accept")
            exec { player, _ -> if (!startQuest(player, Quests.EADGARS_RUSE)) loadLabel(player, "end") }
            npc(ChatAnim.HAPPY, "Thank you, adventurer!")

        label("decline")
            npc("Oh well. No doubt some other adventurer will eventually come who can help me.")

        label("reminder")
            npc(ChatAnim.ANNOYED, "I've told you already.")
            npc("Journey to the north into the land of the trolls, and find the secret of the herb the trolls call goutweed.")
            npc("My friend Eadgar lives in the area, and he may be able to help you. Bring some goutweed back and I will teach you something useful.")
            player("I'll get on with it.")

        label("dirty")
            player("Eadgar says he needs some dirty clothes for his plan, and he said you might be able to help.")
            npc(ChatAnim.THINKING, "Now why would he need that?")
            player("It's a long story.")
            npc("Never mind then... I think Tegid is doing his laundry outside. You could ask him if you can borrow one of his dirty robes.")

        label("complete")
            player(ChatAnim.HAPPY, "I have some goutweed!")
            npc(ChatAnim.HAPPY, "Excellent! I will be able to complete the next part of the ritual now. I will teach you a new spell and give you some of my knowledge in herblore as a token of thanks.")
            npc("If you ever come across more goutweed, bring it to me; I don't need any more for the ritual, but it's still quite difficult for me to get. I'll exchange it for some other herbs.")
            exec { player, _ ->
                if (EadgarsRuse.stage(player) == UNLOCKED_STOREROOM && removeItem(player, Items.GOUTWEED_3261)) finishQuest(player, Quests.EADGARS_RUSE)
            }

        label("exchange")
            exec { player, _ ->
                val herbs = amountInInventory(player, Items.GOUTWEED_3261)
                if (herbs == 0) { loadLabel(player, "exchange_none"); return@exec }
                player.inventory.remove(core.game.node.item.Item(Items.GOUTWEED_3261, herbs))
                repeat(herbs) { addItemOrDrop(player, randomHerb()) }
            }
            npc(ChatAnim.HAPPY, "Ah, good. Here are some herbs in exchange.")

        label("exchange_none")
            npc("I don't need any more goutweed for the ritual, but it's still quite difficult for me to get. If you ever come across some, bring it to me; I'll exchange it for some other herbs.")

        label("end")
    }
}

/** Eadgar in his cell in the troll prison. */
class EadgarCellDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val troll = getQuestStage(player, Quests.TROLL_STRONGHOLD)
            if (troll == 9 || troll >= 11) loadLabel(player, "freed")
        }
        player(ChatAnim.HAPPY, "How are you doing in there?")
        npc(ChatAnim.AFRAID, "I'm fine! Just dandy! A bit cold, I keep asking them to install a fireplace but they don't listen.")
        player("I haven't found the key.")
        npc(ChatAnim.AFRAID, "It's on the guard's belt, silly. Free me and I can cook you something good!")

        label("freed")
            npc(ChatAnim.HAPPY, "Don't worry about me, I'll be out in a jiffy. Talk to me at my home.")
    }
}

/** Mad Eadgar at home in his cave on top of Trollheim: the plan, the scarecrow's parts, the potion and the fake man; and his stew. */
class EadgarDialogue : DialogueLabeller() {

    /** Takes what the player carries towards the scarecrow and returns the player's line about it. */
    private fun handOver(player: Player): String {
        val chickens = minOf(amountInInventory(player, Items.RAW_CHICKEN_2138), EadgarsRuse.chickensNeeded(player))
        val grain = minOf(amountInInventory(player, Items.GRAIN_1947), EadgarsRuse.grainNeeded(player))
        var logs = "no logs"
        var clothes = "no dirty clothes"
        if (!getAttribute(player, ATTR_LOGS, false) && removeItem(player, Items.LOGS_1511)) {
            setAttribute(player, ATTR_LOGS, true)
            logs = "the logs"
        }
        if (chickens > 0) player.inventory.remove(core.game.node.item.Item(Items.RAW_CHICKEN_2138, chickens))
        if (grain > 0) player.inventory.remove(core.game.node.item.Item(Items.GRAIN_1947, grain))
        if (!getAttribute(player, ATTR_CLOTHES, false) && removeItem(player, Items.DIRTY_ROBE_3267)) {
            setAttribute(player, ATTR_CLOTHES, true)
            clothes = "the dirty clothes"
        }
        setAttribute(player, ATTR_CHICKENS, getAttribute(player, ATTR_CHICKENS, 0) + chickens)
        setAttribute(player, ATTR_GRAIN, getAttribute(player, ATTR_GRAIN, 0) + grain)
        player.questRepository.syncronizeTab(player)
        return "I have $logs, ${count(chickens, "chicken")}, ${count(grain, "bundle of grain", "bundles of grain")} and $clothes."
    }

    private fun count(n: Int, one: String, many: String = one + "s") = when (n) {
        0 -> "no " + many.removePrefix("bundles of ")
        1 -> "one $one"
        else -> "$n $many"
    }

    private fun stillNeeded(player: Player): String {
        val logs = if (getAttribute(player, ATTR_LOGS, false)) "no logs" else "the logs"
        val clothes = if (getAttribute(player, ATTR_CLOTHES, false)) "no dirty clothes" else "the dirty clothes"
        return "You now need $logs, ${count(EadgarsRuse.chickensNeeded(player), "chicken")}, ${count(EadgarsRuse.grainNeeded(player), "bundle of grain", "bundles of grain")} and $clothes."
    }

    private fun hasEverything(player: Player) = getAttribute(player, ATTR_LOGS, false) && getAttribute(player, ATTR_CLOTHES, false) &&
        EadgarsRuse.chickensNeeded(player) <= 0 && EadgarsRuse.grainNeeded(player) <= 0

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (EadgarsRuse.stage(player)) {
                SPOKEN_EADGAR_FIRST, SPOKEN_BURNTMEAT_SECOND -> "talked_cook"
                SPOKEN_BURNTMEAT_FIRST -> "need_goutweed_say"
                NEEDS_PARROT -> "got_parrot_yet"
                EXPLAINED_PLAN -> if (EadgarsRuse.owns(player, Items.DRUNK_PARROT_3266)) "what_parrot" else "lost_parrot"
                HID_PARROT -> "hid_parrot"
                NEEDS_ITEMS -> "getting_on"
                NEEDS_POTION -> if (inInventory(player, Items.TROLL_POTION_3265)) "potion_yes" else "potion_no"
                NEEDS_PARROT_BACK -> "parrot_back_no"
                GOT_PARROT_BACK -> if (inInventory(player, Items.DRUNK_PARROT_3266)) "brought_parrot" else "lost_trained"
                GOT_FAKE_MAN -> "given_yet"
                GOT_BURNT_MEAT, UNLOCKED_STOREROOM -> "plan_worked"
                else -> "hi${RandomFunction.random(4)}"
            })
        }

        label("hi0")
            player(ChatAnim.HAPPY, "Hi!")
            npc(ChatAnim.HAPPY, "Welcome to Mad Eadgar's! Happiness in a bowl!")
            goto("sample")
        label("hi1")
            player(ChatAnim.HAPPY, "Hi!")
            npc(ChatAnim.HAPPY, "Welcome to Mad Eadgar's! You'll never want to leave!")
            goto("sample")
        label("hi2")
            player(ChatAnim.HAPPY, "Hi!")
            npc(ChatAnim.HAPPY, "Welcome to Mad Eadgar's! We don't serve trolls!")
            goto("sample")
        label("hi3")
            player(ChatAnim.HAPPY, "Hi!")
            npc(ChatAnim.HAPPY, "Welcome to Mad Eadgar's! Serving all day, every day!")
            goto("sample")

        label("sample")
            npc(ChatAnim.HAPPY, "Would you care to sample our delicious home cooking?")
            exec { player, _ -> loadLabel(player, if (EadgarsRuse.stage(player) == STARTED) "initial_tree" else "default_tree") }

        label("initial_tree")
            options(
                DialogueOption("need_goutweed", "I need to find some goutweed.", "I need to find some goutweed. Sanfew said you might be able to help."),
                DialogueOption("live_close", "Why do you live so close to the trolls?", "Why do you live so close to the trolls? Isn't it dangerous?", ChatAnim.THINKING),
                DialogueOption("offer", "What do you have to offer?", expression = ChatAnim.THINKING),
                DialogueOption("nothanks", "No thanks, Eadgar.")
            )

        label("anything_else")
            npc("Anything else I can do for you?")
            goto("default_tree")

        label("default_tree")
            options(
                DialogueOption("live_close", "Why do you live so close to the trolls?", "Why do you live so close to the trolls? Isn't it dangerous?", ChatAnim.THINKING),
                DialogueOption("offer", "What do you have to offer?", expression = ChatAnim.THINKING),
                DialogueOption("nothanks", "No thanks, Eadgar.")
            )

        label("live_close")
            npc(ChatAnim.HAPPY, "Well, I suppose I do keep getting captured by the trolls and thrown in prison...But they always release me in the end, I'm far too old and skinny for their tastes.")
            npc(ChatAnim.HAPPY, "In any case, this is my home, and I'm not leaving it. And this area has the tastiest goats!")

        label("offer")
            npc(ChatAnim.HAPPY, "The chef's recommendation for today is mountain goat stew. I'll give some stew in exchange for logs for my fire. They're hard to come by around here.")
            options(
                DialogueOption("stew", "I'd like some mountain goat stew, please."),
                DialogueOption("nothanks", "No thanks, Eadgar.")
            )

        label("stew")
            exec { player, _ -> if (!anyInInventory(player, *STEW_LOGS)) loadLabel(player, "no_logs") }
            npc(ChatAnim.HAPPY, "Here you go! Enjoy!")
            exec { player, _ ->
                val log = STEW_LOGS.firstOrNull { inInventory(player, it) } ?: return@exec
                if (!removeItem(player, log)) return@exec
                sendMessage(player, "You get a bowl of mountain goat stew.")
                animate(player, 829)
                sendMessage(player, "You eat the mountain goat stew.")
                if (player.skills.lifepoints < player.skills.maximumLifepoints) {
                    sendMessage(player, "It heals some health.")
                    heal(player, 20)
                }
            }

        label("no_logs")
            npc(ChatAnim.ANNOYED, "You don't have any logs! I may be mad, but I'm not stupid!")

        label("nothanks")
            npc(ChatAnim.HAPPY, "Your loss!")

        // Stage 10 (from the tree) and 20 (Burntmeat seen first)
        label("need_goutweed_say")
            player("I need to find some goutweed. Sanfew said you might be able to help.")
            goto("need_goutweed")
        label("need_goutweed")
            npc(ChatAnim.ASKING, "Sanfew, you say? Ah, haven't seen him in a while...")
            exec { player, _ -> loadLabel(player, if (EadgarsRuse.stage(player) == SPOKEN_BURNTMEAT_FIRST) "cook_plan" else "advice") }

        label("advice")
            npc("Goutweed is used as an ingredient in troll cooking. You should ask one of their cooks.")
            exec { player, _ -> EadgarsRuse.setStage(player, SPOKEN_EADGAR_FIRST) }

        label("talked_cook")
            exec { player, _ -> if (EadgarsRuse.stage(player) != SPOKEN_EADGAR_FIRST) loadLabel(player, "cook_plan") }
            npc("Oh, it's you. Have you talked to the troll cook yet?")
            player("Not yet.")
            npc("Well, you should do that then.")
            goto("anything_else")

        label("cook_plan")
            player(ChatAnim.SAD, "I talked to the troll cook but he wouldn't tell me anything, and now he wants me to find him some tasty human for his stew.")
            npc(ChatAnim.SAD, "Oh dear, that's no good. You can't just go hand over a human to those trolls...")
            npc(ChatAnim.HAPPY, "Aha! I have a plan!")
            player(ChatAnim.HAPPY, "Really?")
            exec { player, _ -> EadgarsRuse.setStage(player, NEEDS_PARROT) }
            npc(ChatAnim.HAPPY, "Yes! It's bound to work. First of all, I will need a parrot!")
            player(ChatAnim.THINKING, "A PARROT? Where am I going to find one of those?")
            npc(ChatAnim.HAPPY, "At the zoo, where else?")
            goto("anything_else")

        // Stage 30
        label("got_parrot_yet")
            npc("Oh, it's you. Have you got me a parrot yet?")
            exec { player, _ -> if (!inInventory(player, Items.DRUNK_PARROT_3266)) loadLabel(player, "parrot_no") }
            npc(PARROT, "Raaawk! Polly wanna cracker!")
            player(ChatAnim.HAPPY, "Here it is! How are you going to explain your plan?")
            npc(ChatAnim.HAPPY, "Yes, yes, of course. It's quite ingenious really!")
            npc("What we need is something that looks like a human, sounds like a human, smells like a human and tastes like a human.")
            player(ChatAnim.ASKING, "How are we going to make it look like a human?")
            npc("We'll just make a scarecrow. We'll need logs, and 10 sheaves of wheat for stuffing.")
            player(ChatAnim.ASKING, "How are we going to make it sound like a human?")
            npc(ChatAnim.HAPPY, "That's what the parrot's for, of course.")
            npc(PARROT, "Who's a pretty boy then?")
            npc("Although the trolls might get suspicious if it doesn't say what they expect a human to say...")
            npc("You should hide it for a while somewhere it can pick up some more appropriate catchphrases.")
            player(ChatAnim.ASKING, "How are we going to make it smell like a human?")
            npc("Well, we'll need to dress it up anyway; if we use dirty clothes it'll smell human to the trolls.")
            npc("I'm a man of few clothes myself, so you might want to ask old Sanfew about that one.")
            player(ChatAnim.ASKING, "And how are we going to make it taste like a human?")
            npc(ChatAnim.HAPPY, "That's easy, we'll just stuff it with a few chickens. Everything tastes like chicken! Five raw chickens should be enough!")
            exec { player, _ -> EadgarsRuse.setStage(player, EXPLAINED_PLAN) }
            npc("That's the plan. Anything else I can do for you?")
            goto("default_tree")

        label("parrot_no")
            player("I haven't been able to find one yet.")
            npc("Well, go see if the zoo have one.")
            options(
                DialogueOption("where_zoo", "Where's the zoo?", expression = ChatAnim.ASKING),
                DialogueOption("anything_else", "Okay, I'll be right back.")
            )

        label("where_zoo")
            npc("It's in Ardougne, south west of here.")
            player("Okay, I'll be right back.")
            goto("anything_else")

        // Stage 50: the parrot is shown but not hidden
        label("lost_parrot")
            npc(ChatAnim.ASKING, "Oh, it's you. You didn't lose your parrot did you? One flew over here and I managed to capture it.")
            player("...")
            exec { player, _ -> if (freeSlots(player) == 0 || !addItem(player, Items.DRUNK_PARROT_3266)) loadLabel(player, "lost_parrot_full") }
            npc(ChatAnim.ASKING, "That's what I thought. Have it back.")
            goto("what_parrot_told")
        label("lost_parrot_full")
            npc(ChatAnim.ASKING, "That's what I thought. Clear some space and take it back.")
            goto("what_parrot_told")

        label("what_parrot")
            player(ChatAnim.ASKING, "What should I do with this parrot?")
            goto("what_parrot_told")
        label("what_parrot_told")
            npc("I told you, put it somewhere it'll learn to say the sort of thing the trolls will expect it to say.")
            npc("That is likely to be screaming. There's bound to be a good spot somewhere in the troll prison.")
            goto("scarecrow_tree")

        label("scarecrow_tree")
            npc(ChatAnim.ASKING, "Anything else I can do for you?")
            options(
                DialogueOption("look", "How are we going to make it look like a human?", expression = ChatAnim.ASKING),
                DialogueOption("sound", "How are we going to make it sound like a human?", expression = ChatAnim.ASKING),
                DialogueOption("smell", "How are we going to make it smell like a human?", expression = ChatAnim.ASKING),
                DialogueOption("taste", "How are we going to make it taste like a human?", expression = ChatAnim.ASKING),
                DialogueOption("default_tree", "More", skipPlayer = true)
            )
        label("look")
            npc("We'll just make a scarecrow. We'll need logs, and 10 sheaves of wheat for stuffing.")
            goto("scarecrow_tree")
        label("sound")
            npc(ChatAnim.HAPPY, "That's what the parrot's for, of course.")
            npc("You should hide it for a while somewhere it can pick up some more appropriate catchphrases.")
            goto("scarecrow_tree")
        label("smell")
            npc("Well, we'll need to dress it up anyway; if we use dirty clothes it'll smell human to the trolls.")
            npc("I'm a man of few clothes myself, so you might want to ask old Sanfew about that one.")
            goto("scarecrow_tree")
        label("taste")
            npc(ChatAnim.HAPPY, "That's easy, we'll just stuff it with a few chickens. Everything tastes like chicken! Five raw chickens should be enough.")
            goto("scarecrow_tree")

        // Stages 60 and 70: the scarecrow's parts
        label("hid_parrot")
            player(ChatAnim.HAPPY, "I hid the parrot under the rack in the troll prison.")
            npc(ChatAnim.HAPPY, "Good work. How about those other items?")
            exec { player, _ -> EadgarsRuse.setStage(player, NEEDS_ITEMS) }
            goto("items")
        label("getting_on")
            npc("How are you getting on?")
            goto("items")
        label("items")
            manual { player, _ -> interpreter!!.sendDialogues(player, ChatAnim.NEUTRAL, *splitLines(handOver(player))) }
            exec { player, _ -> if (hasEverything(player)) loadLabel(player, "thats_everything") }
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines(stillNeeded(player))) }
            goto("anything_else")

        label("thats_everything")
            npc("That's everything!")
            npc(ChatAnim.HAPPY, "Good, good, everything is almost finished.")
            npc("Of course, we can't just give him the dummy and expect to get anything useful out of him.")
            player("Oh?")
            npc("No, of course not. We need to make sure he'll tell you what you need to know.")
            player(ChatAnim.ASKING, "And how do we do that?")
            npc("I happen to know that the trolls are susceptible to a certain kind of plant that grows around this mountain. I call it Troll Thistle. If properly prepared, it can be made into a sort of Troll truth potion.")
            goto("how_prepare")
        label("how_prepare")
            player(ChatAnim.ASKING, "How do you prepare it?")
            npc("You'll have to dry it in a fire, then grind it and mix it into a potion with Ranarr weed.")
            exec { player, _ -> EadgarsRuse.setStage(player, NEEDS_POTION) }
            player("Okay, I'll be back with that soon.")
            goto("anything_else")

        // Stage 80
        label("potion_yes")
            player(ChatAnim.HAPPY, "I've got the troll truth potion.")
            npc(ChatAnim.HAPPY, "Excellent, hand it here. Now just go fetch that poor parrot back, it's probably had enough by now.")
            exec { player, _ -> if (removeItem(player, Items.TROLL_POTION_3265)) EadgarsRuse.setStage(player, NEEDS_PARROT_BACK) }
        label("potion_no")
            player(ChatAnim.ASKING, "How do I make the troll truth potion again?")
            npc("Troll Thistle grows around this mountain. If properly prepared, it can be made into a sort of Troll truth potion.")
            goto("how_prepare")

        // Stage 85
        label("parrot_back_no")
            npc(ChatAnim.ASKING, "Did you get that parrot back?")
            player("Not yet.")
            npc("Hurry up then.")

        // Stage 86
        label("brought_parrot")
            player("I've brought the parrot.")
            npc(ChatAnim.HAPPY, "Hand it here...there we go! Can you tell this isn't a bona fide human being? I sure can't!")
            goto("give_fake_man")
        label("lost_trained")
            npc(ChatAnim.ASKING, "Oh, it's you. You didn't lose your parrot did you? One flew over here and I managed to capture it.")
            player("...")
            npc(ChatAnim.ASKING, "That's what I thought.")
            npc(ChatAnim.HAPPY, "Just give me a moment...there we go! Can you tell this isn't a bona fide human being? I sure can't!")
            goto("give_fake_man")
        label("give_fake_man")
            exec { player, _ ->
                if (EadgarsRuse.stage(player) == GOT_PARROT_BACK) {
                    removeItem(player, Items.DRUNK_PARROT_3266)
                    addItemOrDrop(player, Items.FAKE_MAN_3268)
                    EadgarsRuse.setStage(player, GOT_FAKE_MAN)
                }
            }
            npc(FAKE_MAN, "What am I doing here? Ow! Where's the rest of the Guard? Agh! I won't tell you anything!")
            goto("default_tree")

        // Stage 87
        label("given_yet")
            npc(ChatAnim.ASKING, "Have you given the fake man to the troll cook yet?")
            exec { player, _ -> if (!inInventory(player, Items.FAKE_MAN_3268)) loadLabel(player, "lost_fake_man") }
            player("Not yet.")
            npc("Go on then, give it to the cook!")
            goto("anything_else")
        label("lost_fake_man")
            player(ChatAnim.SAD, "No. I lost it.")
            npc(ChatAnim.ANGRY, "You bumbling imbecile!")
            exec { player, _ -> if (!EadgarsRuse.owns(player, Items.FAKE_MAN_3268)) addItemOrDrop(player, Items.FAKE_MAN_3268) }
            npc(ChatAnim.ANGRY, "Never mind, here's one I prepared earlier.")
            goto("anything_else")

        // Stages 90 and 95
        label("plan_worked")
            npc(ChatAnim.ASKING, "Well? Did the plan work?")
            player(ChatAnim.HAPPY, "Yes! I can get into the storeroom now.")
            npc(ChatAnim.HAPPY, "Glad to hear it!")
            goto("anything_else")
    }
}

/** Burntmeat, the troll cook: his quest for a tasty human, the fake man, and where the goutweed is kept. */
class BurntmeatDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = EadgarsRuse.stage(player)
            loadLabel(player, when {
                stage > SPOKEN_EADGAR_FIRST && stage < GOT_FAKE_MAN -> "not_yet"
                stage == GOT_BURNT_MEAT -> "hows_stew"
                stage == GOT_FAKE_MAN && inInventory(player, Items.FAKE_MAN_3268) -> "give"
                else -> "er_hi"
            })
        }

        label("not_yet")
            npc("Did you find tasty human?")
            player("Erm, not yet, but I'm working on it...")

        label("er_hi")
            player("Er, hi.")
            npc(ChatAnim.HAPPY, "Hmm? What human do in troll kitchen? Burntmeat tired of cooking goats. Human look tasty.")
            player(ChatAnim.AFRAID, "Oh, you don't want to eat me! I'm a tough, hardened adventurer, not tender or tasty at all!")
            npc("Hmm. Burntmeat think you probably right. What human doing here?")
            exec { player, _ ->
                val stage = EadgarsRuse.stage(player)
                if (stage != STARTED && stage != SPOKEN_EADGAR_FIRST) loadLabel(player, "leaving")
            }
            player("I'm on a quest to find some goutweed.")
            npc(ChatAnim.LAUGH, "Bwahahaha! Burntmeat not give his greatest cooking secret away so easily!")
            npc(ChatAnim.HAPPY, "But Burntmeat also has quest for human!")
            player(ChatAnim.ASKING, "Really? What is it?")
            npc(ChatAnim.HAPPY, "Bring back a tasty human for Burntmeat's stew. If you find tasty human, Burntmeat will give you good reward.")
            exec { player, _ ->
                when (EadgarsRuse.stage(player)) {
                    STARTED -> EadgarsRuse.setStage(player, SPOKEN_BURNTMEAT_FIRST)
                    SPOKEN_EADGAR_FIRST -> EadgarsRuse.setStage(player, SPOKEN_BURNTMEAT_SECOND)
                }
            }
            player(ChatAnim.AFRAID, "Right. I'll just...go fetch that for you then. Bye!")

        label("leaving")
            player("Nothing. I was just leaving.")

        label("give")
            npc(ChatAnim.HAPPY, "Did you find tasty human? Burntmeat smell something good.")
            player(ChatAnim.HAPPY, "Yes! Look!")
            npc(FAKE_MAN, "Heeeeeeelp!")
            npc(ChatAnim.HAPPY, "Ah, dat look like nice tasty human.")
            npc(FAKE_MAN, "Aaaargh! Somebody save me!")
            npc(ChatAnim.HAPPY, "Yep, sound like human too. Burntmeat put it in stew. Good work, human. Burnmeat give precious reward.")
            exec { player, _ ->
                if (EadgarsRuse.stage(player) != GOT_FAKE_MAN || !removeItem(player, Items.FAKE_MAN_3268)) { loadLabel(player, "end"); return@exec }
                EadgarsRuse.setStage(player, GOT_BURNT_MEAT)
                addItemOrDrop(player, Items.BURNT_MEAT_2146)
            }
            player("This is burnt meat.")
            npc("It first thing I ever try to cook! Very precious to Burntmeat.")
            player("Thank you... and how's the stew?")
            goto("gave")

        label("hows_stew")
            player("How's the stew?")
            goto("gave")

        label("gave")
            npc(ChatAnim.HAPPY, "Slurp, mmm... Human stew cheer Burntmeat up!")
            options(
                DialogueOption("where", "So, where can I get some goutweed?"),
                DialogueOption("going", "I'll be going now.")
            )

        label("where")
            npc(ChatAnim.HAPPY, "Hah! Trolls pick it all until none left, many years ago. Only remaining stock in storeroom.")
            npc(ChatAnim.HAPPY, "It well guarded, and Burntmeat hide key in fake bottom of kitchen drawer. Nobody find it there.")
            player(ChatAnim.HAPPY, "That's some well-guarded secret alright. I'll just be off on my way now.")

        label("going")
            npc("Bye, bye.")

        label("end")
    }
}

/** Parroty Pete at the zoo's aviary: two of his answers (the vodka and the pineapple chunks) are what make alco-chunks possible. */
class ParrotyPeteDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "Good day, good day. Come to admire the new parrot aviary have we?")
        options(
            DialogueOption("nice", "It's very nice.", expression = ChatAnim.HAPPY),
            DialogueOption("when", "When did you add it?", expression = ChatAnim.ASKING),
            DialogueOption("feed", "What do you feed them?", expression = ChatAnim.ASKING)
        )

        label("nice")
            npc(ChatAnim.HAPPY, "Isn't it just?")

        label("when")
            npc(ChatAnim.SAD, "Just recently. It would have been sooner, but some wretch thought it would be amusing to replace their drinking water with vodka. The vet had to nurse them back to health for weeks!")
            exec { player, _ -> setAttribute(player, ATTR_PETE_VODKA, true) }

        label("feed")
            npc(ChatAnim.HAPPY, "Well, fruit and grain mostly. I try to give them a balanced diet, but their favourite treat is pineapple chunks.")
            exec { player, _ -> setAttribute(player, ATTR_PETE_CHUNKS, true) }
    }
}

/** Catching the parrot at the aviary hatch; Pete objects when he is near enough to see it (opened on him, or on a stand-in parrot). */
class CatchParrotDialogue(private val peteSaw: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        line("You manage to attract a parrot and catch it.")
        player(ChatAnim.HAPPY, "Hah! Got you now!")
        npc(PARROT, "Sqwaawk...*hic*")
        exec { player, _ -> if (!peteSaw) loadLabel(player, "end") }
        npc(ChatAnim.ANGRY, "Hey! What are you doing with that parrot?")
        player(ChatAnim.SUSPICIOUS, "Nothing.")
        npc(ChatAnim.AFRAID, "It looks drunk! You should NEVER feed alcohol to a parrot!")
        player(ChatAnim.HAPPY, "Well, good thing I found it! I'll just take it to the vet for you, shall I?")
        npc(ChatAnim.HAPPY, "Oh, thank you! We're ever so busy here at the Zoo.")

        label("end")
    }
}

/** The parrot under the rack, heard before it has learned anything and when it has heard enough. */
class RackParrotDialogue(private val trained: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (trained) "trained" else "cracker${RandomFunction.random(3)}") }
        label("cracker0")
            npc(PARROT, "Polly wanna cracker!")
            goto("not_done")
        label("cracker1")
            npc(PARROT, "Pieces of eight! Pieces of eight!")
            goto("not_done")
        label("cracker2")
            npc(PARROT, "Who's a pretty boy then?")
            goto("not_done")
        label("not_done")
            player("I don't think it's done yet.")

        label("trained")
            line("You look under the rack and find the drunk parrot.")
            npc(PARROT, "Ah, hello Sir. Could you please free me? I seem to have ... OW! What are you doing? That's my spleen!")
            player(ChatAnim.HAPPY, "I think it's probably heard enough.")
            exec { player, _ ->
                if (EadgarsRuse.stage(player) == NEEDS_PARROT_BACK) {
                    addItemOrDrop(player, Items.DRUNK_PARROT_3266)
                    EadgarsRuse.setStage(player, GOT_PARROT_BACK)
                }
            }
    }
}

/** Tegid, doing his laundry by the lake south of Taverley. */
class TegidDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HAPPY, "So, you're doing laundry, eh?")
        npc("Yes. What is it to you?")
        player(ChatAnim.HAPPY, "Nice day for it.")
        npc("I suppose it is.")
        exec { player, _ ->
            if (EadgarsRuse.stage(player) != NEEDS_ITEMS || getAttribute(player, ATTR_CLOTHES, false) || EadgarsRuse.owns(player, Items.DIRTY_ROBE_3267)) loadLabel(player, "end")
        }
        player(ChatAnim.ASKING, "You wouldn't be able to spare any of those dirty robes by any chance? It's a matter of the utmost importance.")
        npc(ChatAnim.ANGRY, "What? No! These are my robes!")
        options(
            DialogueOption("end", "Fine.", skipPlayer = false),
            DialogueOption("sanfew", "Sanfew won't be happy...", "I'm sure Sanfew won't be happy when I tell him it's your fault he can't perform the purification ritual."),
            DialogueOption("threaten", "You'll give me those robes right now...", "You'll give me those robes right now...or I'm going to cut down trees until you do.", ChatAnim.ANGRY)
        )

        label("sanfew")
            npc(ChatAnim.HAPPY, "What? Oh well, if it's a matter of that much importance, I suppose you can borrow one...")
            exec { player, _ -> addItemOrDrop(player, Items.DIRTY_ROBE_3267) }

        label("threaten")
            npc(ChatAnim.AFRAID, "You wouldn't dare!")
            player(ChatAnim.ASKING, "Of course I would. They're just trees.")
            npc(ChatAnim.AFRAID, "You monster! Take the robes and leave this place!")
            exec { player, _ -> addItemOrDrop(player, Items.DIRTY_ROBE_3267) }

        label("end")
    }
}
