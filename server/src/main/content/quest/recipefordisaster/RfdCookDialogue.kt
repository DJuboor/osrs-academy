package content.quest.recipefordisaster

import content.data.Quests
import content.quest.recipefordisaster.RecipeForDisaster.Companion.ATTR_COOK_RECALLED
import content.quest.recipefordisaster.RecipeForDisaster.Companion.COMPLETE
import content.quest.recipefordisaster.RecipeForDisaster.Companion.COOK_DONE
import content.quest.recipefordisaster.RecipeForDisaster.Companion.FROZEN
import content.quest.recipefordisaster.RecipeForDisaster.Companion.PORTAL
import content.quest.recipefordisaster.RecipeForDisaster.Companion.STARTED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs

typealias RFD = RecipeForDisaster

/**
 * The Lumbridge Cook once Cook's Assistant is done: Another Cook's Quest (the banquet's four odd ingredients), the
 * push into the dining room, and afterwards his memory of how you saved each guest "outside the time bubble", which
 * is where Pirate Pete's fishcake recipe comes from. Before Cook's Assistant, and during The Lost Tribe's cellar
 * scene, the castle's own Cook dialogue runs as before. The Dirty Blast is made here too: ashes on a Fruit Blast.
 */
class RfdCookDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.COOK_278, IntType.NPC, "talk-to") { player, node ->
            if (!isQuestComplete(player, Quests.COOKS_ASSISTANT) || getQuestStage(player, Quests.THE_LOST_TRIBE) == 10) openDialogue(player, NPCs.COOK_278, node)
            else DialogueLabeller.open(player, CookRfdDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.ITEM, Items.ASHES_592, Items.FRUIT_BLAST_2084, Items.FRUIT_BLAST_9514) { player, ashes, blast ->   // 9514 is the one a player mixes at Blurberry's
            if (RFD.stage(player) < STARTED) { sendMessage(player, "You see no reason to ruin a perfectly good cocktail."); return@onUseWith true }
            if (removeItem(player, Item(ashes.id, 1)) && removeItem(player, Item(blast.id, 1))) {
                addItem(player, Items.DIRTY_BLAST_7497)
                sendPlayerDialogue(player, "That looks disgusting, but it's what the cook asked for...")
            }
            return@onUseWith true
        }
        on(Items.DIRTY_BLAST_7497, IntType.ITEM, "drink") { player, _ ->
            sendPlayerDialogue(player, "No thanks, that looks DISGUSTING! I won't drink that!", ChatAnim.DISGUSTED)
            return@on true
        }
    }

    companion object {
        val INGREDIENTS = linkedMapOf(Items.EYE_OF_NEWT_221 to "an eye of newt", Items.DIRTY_BLAST_7497 to "a 'Dirty Blast'", Items.ROTTEN_TOMATO_2518 to "a rotten tomato", Items.GREENMANS_ALE_1909 to "a Greenman's ale")
        fun ingredientsHeld(player: Player) = INGREDIENTS.keys.filter { inInventory(player, it) }
    }
}

class CookRfdDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                RFD.stage(player) == 0 -> loadLabel(player, "greeting")
                RFD.stage(player) == STARTED -> loadLabel(player, "ingredients")
                RFD.stage(player) == COOK_DONE -> loadLabel(player, "banquet")
                else -> loadLabel(player, "after")
            }
        }

        // Cook's Assistant done; the castle's cook as he was, with the new quest on the menu
        label("greeting")
            npc(ChatAnim.HAPPY, "Hello friend, how is the adventuring going?")
            options(
                DialogueOption("other_quest", "Do you have any other quests for me?", "Do you have any other quests for me? That last one of yours was so much fun, I was hoping you would!", optionIf = { p, _ -> RFD.canStart(p) }),
                DialogueOption("strong", "I am getting strong and mighty.", "I am getting strong and mighty. Grrr", ChatAnim.HAPPY),
                DialogueOption("dying", "I keep on dying.", expression = ChatAnim.SAD),
                DialogueOption("range", "Can I use your range?", expression = ChatAnim.ASKING)
            )

        label("strong")
            npc(ChatAnim.HAPPY, "Glad to hear it!")
        label("dying")
            npc(ChatAnim.HAPPY, "Ah, well, at least you keep coming back to life too!")
        label("range")
            npc(ChatAnim.HAPPY, "Go ahead! It's a very good range; it's better than most other ranges.")
            npc("It's called the Cook-o-Matic 100 and it uses a combination of state-of-the-art temperature regulation and magic.")
            player(ChatAnim.ASKING, "Will it mean my food will burn less often?")
            npc("Well, that's what the salesman told us anyway...")
            player(ChatAnim.THINKING, "Thanks?")

        label("other_quest")
            npc(ChatAnim.HALF_GUILTY, "Ooooh dear, I might have, but it's all very embarrassing...")
            player(ChatAnim.ASKING, "Embarrassing? How do you mean?")
            npc(ChatAnim.HALF_GUILTY, "Weeellll... You know I told you that it was the Duke's birthday?")
            player("Yup, that's why I had to go and collect you things to make a cake with wasn't it?")
            npc(ChatAnim.HALF_GUILTY, "Yeeeesssss... Weeeelllll...")
            npc(ChatAnim.GUILTY, "It isn't. I don't even know when his birthday is!")
            options(
                DialogueOption("angry", "Angry! It makes me angry!", "GRRRR! Why did you have me running around finding ingredients for you then?!?!", ChatAnim.FURIOUS),
                DialogueOption("dont_care", "I don't really care to be honest.", "So you lied to me to get me to do you a favour?"),
                title = "How does that make you feel?"
            )

        label("dont_care")
            player("Fair enough, you're not the first, but why lie? You could have just asked me, I'd have been happy to help.")
            goto("pickle")

        label("angry", "pickle")
            npc(ChatAnim.HALF_GUILTY, "I needed to test you and see if I could trust you...")
            npc(ChatAnim.WORRIED, "I am in a terrible pickle, and I desperately need somebody trustworthy to help me out!")
            options(
                DialogueOption("problem", "What seems to be the problem?", "You need help AGAIN? Well, what seems to be the problem?"),
                DialogueOption("no_help", "No thanks, I don't want to help.", "You know... Thinking about it..."),
                DialogueOption("still_job", "How do you still have a job?", "I'm curious... How exactly do you still have a job?", ChatAnim.THINKING)
            )

        label("no_help")
            player("I just can't be bothered to help you out. You'll have to find some other adventurer to do your little quest for you.")
            npc(ChatAnim.SAD, "I guess I don't have anything more to say to you then.")
            player("I guess you don't.")

        label("still_job")
            npc(ChatAnim.ASKING, "I'm sorry? How do you mean?")
            player("It's just surprising that you would still have employment as head cook of Lumbridge castle, given how obviously bad at your job you are.")
            npc(ChatAnim.ANGRY, "WHAT?")
            player("Well, things you would expect every kitchen to have... Eggs, milk, flour... You know... But you don't.")
            player("And what is worse, you don't even go off and get them yourself, you expect people like me to run around after you!")
            npc(ChatAnim.SAD, "I know I'm such a failure... I bring shame to my honourable ancestor, and now I need help again...")
            player(ChatAnim.ASKING, "Help again?")
            player("You need help AGAIN? Well, what seems to be the problem?")
            goto("problem")

        label("problem")
            npc("Well, you're obviously trustworthy, I guess I could tell you...")
            player("Please do. The suffering of others always seems to turn out very profitable for me.")
            npc("Well... It's like this...")
            npc(ChatAnim.ASKING, "Did you ever hear of Franizzard Van Lumbcook?")
            player(ChatAnim.THINKING, "Erm... Can't say I have.")
            player("And with a name like that, I'm sure I would remember.")
            npc("Well, he was a great chef, and also my ancestor.")
            npc("One hundred years ago there was a very important meeting held here in Lumbridge Castle, and he cooked a banquet for the meeting, which was so stupendously amazing that he was offered a job for life, along with all of his descendants.")
            player("So you have your job because a hundred years ago your ancestor was a very good cook.")
            player("I don't see how that's much of a problem for you...")
            player("In fact I would say you are a VERY LUCKY man indeed. Frankly, I'd have fired you by now if you worked for me.")
            npc(ChatAnim.WORRIED, "Oooooh no.... You don't understand...")
            npc("This big important secret meeting that Franizzard cooked for is held here in Lumbridge castle every 10 years, and tonight will be the tenth anniversary of it!")
            player("Still not seeing the problem...")
            npc(ChatAnim.SAD, "Well, I have always felt like a failure as a cook, and that my job here is down to the skills of my ancestor.")
            npc("I want to prove to the world that I am a great cook too!")
            npc(ChatAnim.SAD, "But to do that... (sigh) No, it just won't work...")
            player(ChatAnim.ANNOYED, "What won't? Come on man, pull yourself together and speak to me!")
            npc(ChatAnim.SAD, "(sniff) Weeeeelll... I thought that I would recreate the meal Franizzard cooked all of those years ago, the one that impressed everybody so much... There's just this small problem though...")
            player("Let me take a wild guess: You have the recipe but you don't have any of the ingredients, and OBVIOUSLY you can't just go and get them yourself?")
            npc(ChatAnim.HAPPY, "Yes! However did you know?")
            player("Call it a hunch.")
            player("Okay, tell me what you're after and then I'll decide if I want to help you or not.")
            npc("Well, they are common enough ingredients, although I must admit the recipe I am following is very strange indeed...")
            npc("I will pay you upfront for any expenses you may incur while obtaining them, and of course you may keep the change for being so helpful to me.")
            npc(ChatAnim.WORRIED, "Please can you help me? The feast is scheduled to start very soon, and I simply cannot leave!")
            options(
                DialogueOption("start_yes", "Yes.", "I would love to help you! What do I have to do?", ChatAnim.HAPPY),
                DialogueOption("start_no", "No.", "To be honest... I just can't be bothered."),
                title = "Start the Recipe for Disaster quest?"
            )

        label("start_no")
            player("Sorry about that.")
            npc(ChatAnim.SAD, "Oh nooooo... What am I going to do now?")
            player("Dunno. Maybe I'll change my mind and come back later and help you.")
            npc(ChatAnim.SAD, "Oooohhh... I really hope you do...")

        label("start_yes")
            npc("Well, I have an incredibly important banquet that I have to prepare for, and I am using an ancient cookbook to recreate the meal my famous ancestor made a hundred years ago.")
            npc("Most of the ingredients I was able to obtain fairly easily, but there were some... oddities... that I have been unable to lay my hands on.")
            player(ChatAnim.ASKING, "Like what?")
            npc("I need the following ingredients as soon as possible!")
            npc("One Eye Of Newt", "A freshly made 'Dirty Blast'", "A rotten tomato")
            npc("And a glass of greenman's ale.")
            exec { player, _ ->
                if (startQuest(player, Quests.RECIPE_FOR_DISASTER)) platform.market.CoinFlow.pay(player, "quests", 100)
            }
            npc("I have given you 100 coins to cover any expenses you may incur, feel free to keep the change.")
            player(ChatAnim.HAPPY, "I'll go look for those for you then!")

        // Deja vu: the four ingredients
        label("ingredients")
            player("About those ingredients you wanted for the banquet...")
            npc(ChatAnim.ASKING, "Did you bring them? Remember, I need an eye of newt, a glass of greenman's ale, a rotten tomato, and a 'Dirty Blast'!")
            exec { player, _ ->
                val held = RfdCookDialogue.ingredientsHeld(player)
                when (held.size) {
                    0 -> loadLabel(player, "none")
                    4 -> loadLabel(player, "all")
                    else -> loadLabel(player, "some")
                }
            }

        label("none")
            player(ChatAnim.SAD, "Erm... Sorry, I don't have any of that with me...")
            npc(ChatAnim.WORRIED, "Well come back when you have all of them! And hurry! It is a VERY important meeting!")
            goto("where")

        label("some")
            player("Weeelll... I have some of that stuff with me, but not all of it...")
            manual { player, _ ->
                val held = RfdCookDialogue.ingredientsHeld(player)
                val names = RfdCookDialogue.INGREDIENTS
                val text = when {
                    held.size == 1 -> "I'm afraid I only have ${names[held[0]]} with me..."
                    held.size == 2 -> "I'm afraid I only have ${names[held[0]]} and ${names[held[1]]} with me..."
                    !inInventory(player, Items.EYE_OF_NEWT_221) -> "I've got a 'Dirty Blast', a Greenman's ale and a rotten tomato, I just need to get the eye of newt!"
                    !inInventory(player, Items.ROTTEN_TOMATO_2518) -> "I've got the 'Dirty Blast', a Greenman's ale and the eye of newt, I just have to find myself a rotten tomato..."
                    !inInventory(player, Items.GREENMANS_ALE_1909) -> "I managed to find a 'Dirty Blast', a rotten tomato and an eye of newt, but I didn't manage to get a hold of a Greenman's ale yet..."
                    else -> "I've got you a Greenman's ale, the rotten tomato and the eye of newt, but haven't had any luck on the 'Dirty Blast' yet..."
                }
                return@manual player.dialogueInterpreter.sendDialogues(player, ChatAnim.NEUTRAL, *splitLines(text))
            }
            npc("Come back and see me when you've got everything I need!")
            goto("where")

        label("where")
            options(
                DialogueOption("okay", "Okay then.", "Okay then. I'll get on it."),
                DialogueOption("where_newt", "Where do I get an eye of newt?", "Where would I find an eye of newt?", ChatAnim.ASKING),
                DialogueOption("where_tomato", "Where do I get a rotten tomato?", "Where would I find a rotten tomato?", ChatAnim.ASKING),
                DialogueOption("where_ale", "Where do I get a greenman's ale?", "Where would I find a greenman's ale?", ChatAnim.ASKING),
                DialogueOption("where_blast", "Where do I get a 'Dirty Blast'?", "Where would I find a 'Dirty Blast'? I've never heard of it before.", ChatAnim.ASKING)
            )
        label("okay")
        label("where_newt")
            npc("I don't know. A newt's face?")
            player(ChatAnim.ROLLING_EYES, "Thank you so much for that help.")
            npc("Ah, I don't know where they get them, they usually have them at herblore and magic shops.")
            goto("where")
        label("where_tomato")
            npc("I'm not entirely sure, but I hear they're sold for public spectacles.")
            player(ChatAnim.ASKING, "Public spectacles?")
            npc("Yeah. Pre-arranged combats, caught thieves on show, that sort of thing.")
            goto("where")
        label("where_ale")
            npc("Well, as the official sponsored drink of Castle Wars it might be worth looking around there.")
            goto("where")
        label("where_blast")
            npc("Yes, I must admit I had never heard of it either until reading through my ancestor's cookbook.")
            npc(ChatAnim.ASKING, "Tell me, do you know how to make a Fruit Blast?")
            options(
                DialogueOption("blast_yes", "YES", "A Fruit Blast? Sure, like they sell at Blurberry's Bar, right?"),
                DialogueOption("blast_no", "NO", "A Fruit Blast? Can't say I've ever heard of it...")
            )
        label("blast_yes")
            npc("Ah, so you've heard of it then? But for this recipe I'd need a fresh one; you can't just buy me one from a shop or from your friends.")
            npc("Well, a 'Dirty Blast' is a freshly made Fruit Blast, but then for some reason you add ash at the end!")
            player(ChatAnim.ASKING, "Freshly made? Why did you specify that?")
            npc("Apparently the ash reacts with the freshly squeezed juice in the glass. It means you can't just buy one Blurberry made earlier, you'll have to make it yourself.")
            player("Oh. Well, it shouldn't take that long.")
            npc(ChatAnim.HAPPY, "That's the spirit!")
            goto("where")
        label("blast_no")
            npc("Ah, well, they're a popular Gnomic delicacy served at the Blurberry bar. But for this recipe I'd need a fresh one; you can't just buy me one from a shop or from your friends.")
            npc("Basically, what you do is juice a pineapple, an orange and a lemon, then put them all into a cocktail shaker.")
            npc("Pour that into a glass, then top with a slice of lemon.")
            player(ChatAnim.THINKING, "Okaaaay... So what's a 'Dirty Blast'?")
            npc("Well, apparently after you have done the above then by adding ashes you create a unique new drink.")
            player(ChatAnim.DISGUSTED, "Sounds horrible..")
            npc("I agree, but it's what the recipe specifically needs.")
            npc("Bear in mind it will only work with very fresh ingredients, so you will have to make your own cocktail, not rely on one of the pre made ones Blurberry sells.")
            goto("where")

        label("all")
            player(ChatAnim.HAPPY, "You will be happy to know... I have all of that with me!")
            exec { player, _ -> for (id in RfdCookDialogue.INGREDIENTS.keys) removeItem(player, Item(id, 1)) }
            npc(ChatAnim.HAPPY, "You absolutely MUST go through into the dining room just there and see the feast I have prepared.")
            npc(ChatAnim.HAPPY, "I simply won't take no for an answer!")
            exec { player, _ ->
                RFD.setStage(player, COOK_DONE)
                RFD.completeSubquest(player, "Another Cook's Quest", listOf("1 Quest Point", "An invitation to the feast", "Access to the Culinaromancer's Chest"), emptyMap())
            }

        label("banquet")
            player("How's that banquet going?")
            npc(ChatAnim.ASKING, "Why haven't you gone and looked at the feast I have prepared yet? Trust me, it will be a sight the likes of which you will never see again!")
            player("I don't know... I'm just... quite busy, I guess...")
            npc(ChatAnim.ANNOYED, "No, honestly, you MUST go in there!")
            npc(ChatAnim.ANGRY, "GO IN THERE!")

        // Recipe for Success: outside the time bubble you already saved them all
        label("after")
            npc(ChatAnim.HAPPY, "Hello friend, how is the adventuring going?")
            options(
                DialogueOption("dining_room", "Can we talk about what happened in the dining room?", expression = ChatAnim.ASKING),
                DialogueOption("strong", "I am getting strong and mighty.", "I am getting strong and mighty. Grrr", ChatAnim.HAPPY),
                DialogueOption("dying", "I keep on dying.", expression = ChatAnim.SAD),
                DialogueOption("range", "Can I use your range?", expression = ChatAnim.ASKING)
            )

        label("dining_room")
            npc(ChatAnim.AMAZED, "Wow! You were incredible! The way you defeated the Culinaromancer, you made it seem so easy!")
            exec { player, _ ->
                if (RFD.stage(player) >= COMPLETE) loadLabel(player, "awesome")
                else if (RFD.stage(player) >= PORTAL) loadLabel(player, "after_portal")
                else if (!getAttribute(player, ATTR_COOK_RECALLED, false)) { setAttribute(player, ATTR_COOK_RECALLED, true); loadLabel(player, "first_time") }
                else loadLabel(player, "which_bit")
            }

        label("first_time")
            player(ChatAnim.THINKING, "Uh... What?")
            npc(ChatAnim.HAPPY, "With the foods, and that big portal thingy, and everything!")
            npc(ChatAnim.HAPPY, "I'm just glad you were around, who knows WHAT could have happened if you weren't able to help us!")
            player("I'm sorry, I don't have any clue what you...")
            player(ChatAnim.THINKING, "Oh. Oh, right. This must be part of that whole time-bubble thing that Aris told me about.")
            player("So the cook outside of the bubble remembers me having already saved the council members even though I haven't actually gone and done it yet...")
            player(ChatAnim.ANNOYED, "Gah! This time travel stuff makes my head hurt!")
            goto("which_bit")

        label("after_portal")
            player("So... You don't happen to remember what I did after the Culinaromancer escaped into that magic portal thingy do you?")
            npc(ChatAnim.HAPPY, "Of course I do! It was amazing!")
            npc(ChatAnim.HAPPY, "You jumped in right behind him and fought him to the death!")
            player("...Oh yeah, that's right. And it was a really easy fight wasn't it...?")
            npc("Oh no! You told me it was really hard, and that you had to defeat a string of monsters without any prayer!")
            player(ChatAnim.WORRIED, "Oh. I did, did I? Oh.")
            goto("which_bit")

        label("which_bit")
            player("So... I don't suppose you can remember exactly how I defeated him can you?")
            npc(ChatAnim.HAPPY, "Of course! Which bit can't you remember doing?")
            goto("menu1")

        label("menu1")
            options(
                DialogueOption("recall_dwarf", "Protecting the Dwarf", "That dwarf... I somehow can't remember how I managed to save him..."),
                DialogueOption("recall_goblins", "Protecting the Goblins", "Those bickering goblins... How did I protect them again?"),
                DialogueOption("recall_pete", "Protecting the Pirate", "I can't quite remember how I managed to save that pirate..."),
                DialogueOption("menu2", "More...", skipPlayer = true)
            )
        label("menu2")
            options(
                DialogueOption("menu1", "Previous...", skipPlayer = true),
                DialogueOption("recall_guide", "Protecting the Lumbridge Guide", "The Lumbridge guide... I can't really remember what I did to save him..."),
                DialogueOption("recall_dave", "Protecting Evil Dave", "That fellow with the unhealthy obsession with black... Dave his name is..."),
                DialogueOption("recall_skrach", "Protecting the Ogre", "Just remind me again how I managed to unfreeze Skrach?"),
                DialogueOption("menu3", "More...", skipPlayer = true)
            )
        label("menu3")
            options(
                DialogueOption("menu2", "Previous...", skipPlayer = true),
                DialogueOption("recall_amik", "Protecting Sir Amik Varze", "That white knight... Sir Amik Varze... I can't quite remember how I saved him..."),
                DialogueOption("recall_monkey", "Protecting the Monkey", "The monkey king... However did I save him from the culinaromancer...?"),
                DialogueOption("recall_final", "Defeating the Culinaromancer", skipPlayer = true)
            )

        label("paradox")
            npc(ChatAnim.ANGRY, NPCs.GYPSY_3385, "Ask me how to protect him first, otherwise you will cause a time paradox! I'm keeping an eye on you, you know!")

        label("paradox_them")
            npc(ChatAnim.ANGRY, NPCs.GYPSY_3385, "Ask me how to protect them first, otherwise you will cause a time paradox! I'm keeping an eye on you, you know!")

        label("another")
            npc(ChatAnim.HAPPY, "Did you want a reminder on any other of your brave exploits?")
            goto("menu1")

        label("recall_dwarf")
            exec { player, _ -> if (!Guest.DWARF.inspected(player)) loadLabel(player, "paradox") }
            npc("The dwarf? Oh, yeah, I think that was an easy one, didn't you say?")
            player("I did? Er, I did.")
            npc("You went to see his dad in the tunnels under white wolf mountain, and then got some rock cakes, if I remember rightly.")
            player("Oh yeah... I remember now...")
            goto("another")

        label("recall_goblins")
            exec { player, _ -> if (!Guest.GOBLINS.inspected(player)) loadLabel(player, "paradox_them") }
            npc("Well, that was a weird one alright, you told me that they couldn't agree on what food they liked, so you ended up just mushing a bunch of stuff together somehow which seemed to do the trick.")
            player("Oh yeah... I remember now...")
            goto("another")

        label("recall_pete")
            exec { player, _ ->
                when {
                    !Guest.PETE.inspected(player) -> loadLabel(player, "paradox")
                    Guest.PETE.stage(player) >= PiratePete.RECIPE && PiratePete.hasAllIngredients(player) -> loadLabel(player, "pete_combine")
                }
            }
            npc("The pirate? Yes, you used fishcakes didn't you?")
            player("I did? Er... I mean I did.")
            player("Out of interest, could you just help me quickly with that?")
            player(ChatAnim.ASKING, "Can you tell me how to make fishcakes?")
            npc(ChatAnim.ASKING, "Fishcakes? As in with fish eggs and fish milk?")
            player("Don't be silly, that would never work.")
            player("Can you check to see if there is a recipe for them?")
            npc("Of course.")
            exec { player, _ -> sendMessage(player, "The Chef checks one of his cookbooks.") }
            npc(ChatAnim.HAPPY, "Found it!")
            npc("Apparently you need Ground Cod, Ground Kelp, Ground Giant Crab Meat and Breadcrumbs.")
            exec { player, _ -> Guest.PETE.setStage(player, PiratePete.RECIPE) }
            goto("pete_menu")

        label("pete_menu")
            options(
                DialogueOption("pete_cod", "Where do I get Ground Cod?", expression = ChatAnim.ASKING),
                DialogueOption("pete_kelp", "Where do I get Ground Kelp?", "Where do I get Ground kelp?", ChatAnim.ASKING),
                DialogueOption("pete_crab", "Where do I get Ground Giant Crab Meat?", "Where do I get Ground Giant Crab meat?", ChatAnim.ASKING),
                DialogueOption("pete_crumbs", "Where do I get Breadcrumbs?", expression = ChatAnim.ASKING),
                DialogueOption("pete_all", "What do I do with all of it?", "What did I do with all of it?", ChatAnim.ASKING)
            )
        label("pete_cod")
            npc("Well, if you use a pestle and mortar on a raw cod that will grind it up nicely.")
            goto("pete_menu2")
        label("pete_kelp")
            npc("There are apparently some kelp patches off the coast near Rimmington. Murphy knows more about that.")
            npc("As for the grinding part, all you have to do is use a pestle and mortar on it, that ought to get it sorted.")
            npc("Murphy also used to bring in Giant Crabs occasionally. He hasn't had any of them in for a while though.")
            npc("You had best go and have a word with him to see if he can tell you what happened.")
            goto("pete_menu2")
        label("pete_crab")
            npc("Well, Murphy used to bring in Giant Crabs occasionally. He hasn't had any of them in for a while though.")
            npc("You had best go and have a word with him to see if he can tell you what happened.")
            npc("Oh, and there are apparently some kelp patches off the coast near Rimmington. Murphy knows about that too.")
            npc("As for the grinding part, all you have to do is use a pestle and mortar on it, that ought to get it sorted.")
            goto("pete_menu2")
        label("pete_crumbs")
            npc("That's easy, all you do is use a knife to slice the bread up into tiny, tiny chunks.")
            goto("pete_menu2")
        label("pete_all")
            npc("I'm not entirely sure. What am I, an encyclopedia?")
            npc("I'll have a look through my cookbook while I wait for the ingredients.")
            player("Ok, I'll go out and get all of the stuff and bring it to you.")
            npc("Ok.")
            npc(ChatAnim.ASKING, "Is there anything else you need to know?")
            goto("pete_menu2")
        label("pete_menu2")
            options(
                DialogueOption("pete_cod", "Where do I get Ground Cod?", expression = ChatAnim.ASKING),
                DialogueOption("pete_kelp", "Where do I get Ground Kelp?", "Where do I get Ground kelp?", ChatAnim.ASKING),
                DialogueOption("pete_crab", "Where do I get Ground Giant Crab Meat?", "Where do I get Ground Giant Crab meat?", ChatAnim.ASKING),
                DialogueOption("pete_crumbs", "Where do I get Breadcrumbs?", expression = ChatAnim.ASKING),
                DialogueOption("pete_thanks", "Thanks!", expression = ChatAnim.HAPPY)
            )
        label("pete_thanks")
            npc(ChatAnim.HAPPY, "No problem!")

        label("pete_combine")
            npc("The pirate? Yes, you used fishcakes didn't you?")
            player("I did? Er... I mean I did.")
            player("Out of interest, could you just help me quickly with that?")
            player(ChatAnim.HAPPY, "I have all the ingredients for fishcakes!")
            npc(ChatAnim.HAPPY, "Great! Just like before! I've been reading the recipe and I know how to make the fishcakes now.")
            npc("It's pretty simple actually. All you have to do is use the ingredients on each other and then cook the fishcakes on a range.")
            exec { player, _ -> Guest.PETE.setStage(player, PiratePete.COMBINE) }
            player(ChatAnim.ASKING, "That's it?")
            npc("Yes. I thought that there was a page missing from the cookbook because it seemed so easy, but it turns out it really IS that easy!")

        label("recall_guide")
            exec { player, _ -> if (!Guest.GUIDE.inspected(player)) loadLabel(player, "paradox") }
            npc("Oh, you told me that that crazy wizard in the wizards' tower helped you with that.")
            player(ChatAnim.ASKING, "That crazy wizard at the wizards' tower? Was I not any more specific than that?")
            npc("No, not really. I think you might have mentioned the name Traiborn though.")
            player("Oh yeah... I remember now...")
            goto("another")

        label("recall_dave")
            exec { player, _ -> if (!Guest.DAVE.inspected(player)) loadLabel(player, "paradox") }
            player("I can't quite remember what I did to protect him...")
            npc("Oh yeah! I didn't understand that one myself, but apparently you went and asked him how he likes his stew, then made him remember it after he'd tasted it!")
            player(ChatAnim.THINKING, "Uh... what?")
            npc("Yeah, I didn't understand it either, but you mentioned something about demonic incursions and evil cats too!")
            player("Oh yeah... I remember now...")
            goto("another")

        label("recall_skrach")
            exec { player, _ -> if (!Guest.SKRACH.inspected(player)) loadLabel(player, "paradox") }
            npc("Certainly. Everyone knows that Skrach loves Jubbly Chompy, preferably roasted on a spit! The bird's carcass is so big, it can't be cooked any other way.")
            player(ChatAnim.ASKING, "And how do I get one of those?")
            npc("I wouldn't know much about that, but I believe you talked to Rantz quite a bit over in the Feldip hills. Apparently, he got you to do him quite a few favours before you actually got the Jubbly.")
            player("Oh yeah... I remember now...")
            goto("another")

        label("recall_amik")
            exec { player, _ -> if (!Guest.AMIK.inspected(player)) loadLabel(player, "paradox") }
            player("but it was something to do with creme brulee supreme...")
            npc(ChatAnim.HAPPY, "Ah yes! Why, I was so impressed with that recipe you created that I memorised it!")
            player("Ah, you did, did you? I don't suppose you could refresh my memory about that?")
            npc("But of course! It was an unusual dish, an unusual dish indeed! First you blend together, in a pot, some milk and some cream. Then add cornflour to the mixture.")
            player(ChatAnim.ASKING, "Cornflour? How do I... er, how DID I make that then?")
            npc("Oh, you told me you used sweetcorn in a mill!")
            player("Really? Weird. Okay, what did I do then?")
            npc("Then you travelled to the Kharazi Jungle and searched the plants there until you found a vanilla stick, which was then added to the mixture.")
            npc("After that you told me that you sought out and killed the fearsome Evil Chicken, to get one of his eggs, which was then mixed with the other ingredients.")
            npc("Finally you made some cinnamon by grinding the branch of a Dramen Tree and sprinkled it on top of the creme brulee.")
            player("Sounds easy enough so far. Er, I mean it was easy enough up to that point.")
            npc("Yes, but then came the impressive part!")
            npc("Apparently, a creme brulee supreme needs to be flambed at exactly the right temperature, and the only fire that is hot enough to do this is the breath of a dragon. Luckily, while killing black dragons near the Evil Chicken's lair, you came across a method of forcing a dragon to your will so that it would complete the dish, which you then used to protect Sir Amik!")
            player(ChatAnim.ASKING, "I definitely said that I had to kill some black dragons to do that?")
            npc("Oh yes. You were quite adamant about it. Specifically black dragons. Specifically near the Evil Chicken's lair.")
            player("Oh yeah... I remember now...")
            exec { player, _ -> Guest.AMIK.setStage(player, SirAmik.RECIPE) }
            goto("another")

        label("recall_monkey")
            exec { player, _ -> if (!Guest.AWOWOGEI.inspected(player)) loadLabel(player, "paradox") }
            npc("Well, it was something that sounded ABSOLUTELY DISGUSTING that you picked up on Ape Atoll...")
            player("Oh yeah... I remember now...")
            goto("another")

        label("recall_final")
            exec { player, _ -> if (RFD.stage(player) < COMPLETE) loadLabel(player, "paradox") }
            goto("awesome")

        label("awesome")
            npc(ChatAnim.AMAZED, "Oh MAN! That was AWESOME!")
            npc(ChatAnim.HAPPY, "After you managed to save all of the members of the secret council with those weird foods, the culinaromancer tried to make a run for it, but you followed him into his magic portal and Biff! Bang! Boom! sorted him out once and for all!")
            npc(ChatAnim.HAPPY, "Did you ever know that you're my hero?")
            player("Oh yeah... I remember now...")
            exec { player, _ -> if (RFD.stage(player) >= FROZEN) loadLabel(player, "another") }
    }
}
