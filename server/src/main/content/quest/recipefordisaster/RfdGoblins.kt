package content.quest.recipefordisaster

import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing the Goblin generals: Wartface and Bentnoze can't agree on a dish, so Mudknuckles, the goblin cook in the
 * cellar under Goblin Village, makes the slop of compromise from orange slices that aren't orange (blue dye), maggots
 * that aren't bland (gnome spice on fishing bait) and bread that isn't crunchy (a bucket of water), once his charcoal
 * experiment has blown him onto the wall. Progress is the GOBLINS attribute: 1 inspected, 2 charcoal asked for,
 * 3 the cauldron went off and he told you the recipe, 4 slop received.
 */
object GoblinGenerals {
    const val CHARCOAL_ASKED = 2
    const val EXPLODED = 3
    const val SLOP_GIVEN = 4

    val COOK = Location(2978, 9910, 0)                   // Mudknuckles beside his cauldron (12400 at 2980,9910) in the kitchen under the village (walked on world 8)
    val LADDER_DOWN = Location(2960, 3507, 0)            // the village's ladder (12389); the kitchen's ladder back up is 12390 at 2981,9916
    val CELLAR_ARRIVE = Location(2980, 9914, 0)
    val LADDER_UP = Location(2981, 9916, 0)
    const val LADDER_UP_ID = 12390
    const val CAULDRON = 12400

    fun hasAllIngredients(player: Player) = inInventory(player, Items.DYED_ORANGE_7514) && inInventory(player, Items.SPICY_MAGGOTS_7513) && inInventory(player, Items.SOGGY_BREAD_7512)

    /** The experiment: a short scripted bang in the cellar, after which the cook is the burnt one. */
    fun explode(player: Player, cook: NPC) {
        lock(player, 22)
        removeItem(player, Item(Items.CHARCOAL_973, 1))
        Guest.GOBLINS.setStage(player, EXPLODED)
        queueScript(player, 1, QueueStrength.SOFT) { stage ->
            when (stage) {
                0 -> { sendMessage(player, "You both gather around the cauldron."); sendChat(player, "Are you sure this is a good idea?"); return@queueScript delayScript(player, 3) }
                1 -> { sendChat(cook, "Absolutely, best idea Mudknuckles ever had."); return@queueScript delayScript(player, 3) }
                2 -> { sendChat(player, "I'm really not convinced that..."); return@queueScript delayScript(player, 3) }
                3 -> { sendMessage(player, "The cauldron begins to shake."); sendChat(player, "Should it shake like that?"); return@queueScript delayScript(player, 3) }
                4 -> { sendMessage(player, "The ground begins to rumble."); sendChat(cook, "It fine, it..."); return@queueScript delayScript(player, 2) }
                5 -> { openOverlay(player, 120); sendMessage(player, "The cauldron explodes!"); playAudio(player, 1489); impact(player, 1); return@queueScript delayScript(player, 4) }
                6 -> { closeOverlay(player); transformNpc(cook, NPCs.GOBLIN_COOK_3414, 100); sendChat(player, "Mudknuckles?"); return@queueScript delayScript(player, 3) }
                7 -> { sendChat(cook, "It..."); return@queueScript delayScript(player, 2) }
                8 -> { sendChat(cook, "It worked!"); return@queueScript delayScript(player, 2) }
                9 -> { sendChat(player, "It did... ?!"); return@queueScript stopExecuting(player) }
                else -> return@queueScript stopExecuting(player)
            }
        }
    }
}

class RfdGoblinListeners : InteractionListener {
    override fun defineListeners() {
        // Down to Mudknuckles' kitchen and back
        on(12389, IntType.SCENERY, "climb-down") { player, node ->
            // the id is other ladders' too (the brass-key shed's, down to Edgeville Dungeon): false here does not fall
            // through to the generic ladder, and a resident stood in that shed for 551 calls
            if (node.location != GoblinGenerals.LADDER_DOWN) return@on core.game.global.action.ClimbActionHandler.climbLadder(player, node.asScenery(), "climb-down")
            teleport(player, GoblinGenerals.CELLAR_ARRIVE)
            return@on true
        }
        on(GoblinGenerals.LADDER_UP_ID, IntType.SCENERY, "climb-up") { player, node ->
            if (node.location != GoblinGenerals.LADDER_UP) return@on core.game.global.action.ClimbActionHandler.climbLadder(player, node.asScenery(), "climb-up")
            teleport(player, GoblinGenerals.LADDER_DOWN.transform(0, -1, 0))
            return@on true
        }
        on(intArrayOf(NPCs.GENERAL_WARTFACE_4494, NPCs.GENERAL_BENTNOZE_4493), IntType.NPC, "talk-to") { player, node ->
            if (content.quest.anothersliceofham.AnotherSliceOfHam.answer(player, node as NPC)) return@on true // academy: Another Slice of H.A.M.
            // academy: Goblin Diplomacy until it is done, and The Lost Tribe's question (stage 43), are the generals' own
            // dialogue plugin (GDiplomacyCutscene.GoblinGeneralDialogue); this listener took every Talk-to from it
            if (getQuestStage(player, content.data.Quests.GOBLIN_DIPLOMACY) < 100 || getQuestStage(player, content.data.Quests.THE_LOST_TRIBE) == 43)
                return@on player.dialogueInterpreter.open(node.id, node)
            DialogueLabeller.open(player, GeneralsVillageDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.GOBLIN_COOK_3413, NPCs.GOBLIN_COOK_3414), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MudknucklesDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.CHARCOAL_973, NPCs.GOBLIN_COOK_3413) { player, _, node ->
            DialogueLabeller.open(player, MudknucklesDialogue(), node as NPC)
            return@onUseWith true
        }

        // Orange slices that aren't orange
        onUseWith(IntType.ITEM, Items.BLUE_DYE_1767, Items.ORANGE_SLICES_2112) { player, dye, slices ->
            if (removeItem(player, Item(dye.id, 1)) && removeItem(player, Item(slices.id, 1))) {
                addItem(player, Items.DYED_ORANGE_7514)
                addItem(player, Items.VIAL_229)
                sendMessage(player, "You dye the orange slices blue. They look thoroughly unappetising.")
            }
            return@onUseWith true
        }
        // Maggots that aren't bland
        onUseWith(IntType.ITEM, Items.GNOME_SPICE_2169, Items.FISHING_BAIT_313) { player, spice, bait ->
            if (removeItem(player, Item(spice.id, 1)) && removeItem(player, Item(bait.id, 1))) {
                addItem(player, Items.SPICY_MAGGOTS_7513)
                sendMessage(player, "You sprinkle the gnome spice over the maggots.")
            }
            return@onUseWith true
        }
        // Bread that isn't crunchy
        onUseWith(IntType.ITEM, Items.BUCKET_OF_WATER_1929, Items.BREAD_2309) { player, water, bread ->
            if (removeItem(player, Item(water.id, 1)) && removeItem(player, Item(bread.id, 1))) {
                addItem(player, Items.SOGGY_BREAD_7512)
                addItem(player, Items.BUCKET_1925)
                sendMessage(player, "You pour the water over the bread. It is now thoroughly soggy.")
            }
            return@onUseWith true
        }
    }
}

/** Wartface and Bentnoze at home in Goblin Village. */
class GeneralsVillageDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("food", "Can I ask about what food you like?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.GOBLINS.inspected(p) && !Guest.GOBLINS.freed(p) }),
            DialogueOption("life", "So how is life for the goblins?", expression = ChatAnim.ASKING)
        )
        label("food")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "What? Why?")
            options(
                DialogueOption("spell", "I need to save you from the Culinaromancer's spell."),
                DialogueOption("market", "Market research."),
                DialogueOption("no_reason", "Erm... no particular reason.")
            )
        label("spell")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_BENTNOZE_4493, "From who's what?")
            player("At the council meeting in Lumbridge, there was a Culinaromancer who tried to cast an evil spell on you!")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "Lumbridge...?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "Oh yeah. Me remember. Me was goblin representy thingy.")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_BENTNOZE_4493, "No you weren't! That was me!")
            player("Never mind that, don't you remember the spell?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_BENTNOZE_4493, "All me remember is Wartface stealin' chair!")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_WARTFACE_4494, "Weren't your chair. You shouldn' even've been there!")
            player("But...")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_BENTNOZE_4493, "I there before you were. So I get chair...")
            player(ChatAnim.ANNOYED, "Never mind.")
        label("market")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "But us never use your markets.")
            player("Exactly. That's why we need to find out what goblins eat, so we can better cater to your needs.")
            npc(ChatAnim.OLD_NOT_INTERESTED, NPCs.GENERAL_BENTNOZE_4493, "Go away human, we busy.")
            player("But it'll only take a minute of your time.")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_BENTNOZE_4493, "I said we busy!")
        label("no_reason")
            npc(ChatAnim.OLD_NOT_INTERESTED, NPCs.GENERAL_WARTFACE_4494, "Me see no particular reason to answer you then.")
        label("life")
            npc(ChatAnim.OLD_NORMAL, "Life good. Goblins is strong, village is ours, and Wartface's armour is the wrong colour.")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_WARTFACE_4494, "Is not! Bentnoze's is!")
    }
}

/** Mudknuckles, the goblin cook in the cellar, before and after his experiment. */
class MudknucklesDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                Guest.GOBLINS.stage(player) >= GoblinGenerals.EXPLODED -> loadLabel(player, "burnt")
                else -> loadLabel(player, "busy")
            }
        }

        label("busy")
            npc(ChatAnim.OLD_NOT_INTERESTED, "Go away human, me's busy here!")
            player(ChatAnim.ASKING, "Busy doing what?")
            npc(ChatAnim.OLD_NORMAL, "Me's working on new way of cooking. Will be most famous-est goblin cook ever.")
            options(
                DialogueOption("charcoal_got", "I've got the charcoal you were after.", optionIf = { p, _ -> Guest.GOBLINS.stage(p) == GoblinGenerals.CHARCOAL_ASKED && inInventory(p, Items.CHARCOAL_973) }),
                DialogueOption("new_way", "What is this new way of cooking?", expression = ChatAnim.ASKING),
                DialogueOption("help", "I need your help...", "I need your help. Wartface and Bentnoze have been trapped by a terrible curse!", optionIf = { p, _ -> Guest.GOBLINS.inspected(p) }),
                DialogueOption("leave", "Well, I guess I'll leave you to it.")
            )
        label("new_way")
            npc(ChatAnim.OLD_NORMAL, "Got the idea from the dwarves. Saw them playing with something. They called it a malty canned nun or summat. Used lotsa heat and bright light.")
            npc(ChatAnim.OLD_NORMAL, "Wouldn't tell Mudknuckles how it worked of course. But I figured it out. Mudknuckles is smarter than them. Now I'm gonna be able to cook better'n anyone. And faster too, yes.")
            options(
                DialogueOption("help", "I need your help...", "I need your help. Wartface and Bentnoze have been trapped by a terrible curse!", optionIf = { p, _ -> Guest.GOBLINS.inspected(p) }),
                DialogueOption("luck", "Well, good luck with that.")
            )
        label("luck")
            npc(ChatAnim.OLD_NORMAL, "No luck. Will work cos Mudknuckles destined for great things.")
        label("help")
            npc(ChatAnim.OLD_NORMAL, "Oh, maybe that why Mudknuckles not been shouted at recently.")
            npc(ChatAnim.OLD_NORMAL, "Hmmm, s'pose me should help. But first Mudknuckles must finish experiment. Unfortunately is missing one vital ingredient.")
            options(
                DialogueOption("what_need", "What do you need? Maybe I can get it for you.", expression = ChatAnim.ASKING),
                DialogueOption("later", "I guess I'll come back later then.")
            )
        label("what_need")
            npc(ChatAnim.OLD_NORMAL, "Is called charcoal. Mudknuckles hear you can get it from shops on Karamja, but the customs officers, they no like goblins any more.")
            npc(ChatAnim.OLD_NORMAL, "Burnt trees, they good too. Smash 'em up with axes. But Mudknuckles only knows of burnt trees in the wilderness, and Mudknuckles too afraid to go there.")
            player("Ok, I'll see what I can do.")
            exec { player, _ -> Guest.GOBLINS.setStage(player, GoblinGenerals.CHARCOAL_ASKED) }
        label("later")
        label("leave")
            npc(ChatAnim.OLD_NORMAL, "Yes, Mudknuckles too busy to talk.")
        label("charcoal_got")
            npc(ChatAnim.OLD_HAPPY, "Really? Then no time to lose. Mudknuckles already have everything else. Sulphur 'n stuff.")
            player(ChatAnim.WORRIED, "Sulphur? Er...")
            npc(ChatAnim.OLD_NORMAL, "Must be moving. Follow me.")
            exec { player, npc -> GoblinGenerals.explode(player, npc) }

        label("burnt")
            npc(ChatAnim.OLD_HAPPY, NPCs.GOBLIN_COOK_3414, "You the human who helped me. Mudknuckles is very grateful, will be famous real soon now. Is just collecting results. And so many results! On walls, on ceiling, everywhere!")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "I thinking of calling it fast food, 'cos of how fast it goes from raw to burnt, see?")
            options(
                DialogueOption("great", "That sounds like a great idea."),
                DialogueOption("sell", "Do you think that will sell?", "Do you think that will sell? Like you said, it's burnt.", ChatAnim.ASKING),
                DialogueOption("got_ingredients", "I've got the ingredients we need...", "I've got the ingredients we need to make a meal for Wartface and Bentnoze.", optionIf = { p, _ -> Guest.GOBLINS.stage(p) == GoblinGenerals.EXPLODED && GoblinGenerals.hasAllIngredients(p) && getAttribute(p, "rfd:goblins-recipe", false) }),
                DialogueOption("help2", "I need your help...", skipPlayer = true, optionIf = { p, _ -> !Guest.GOBLINS.freed(p) }),
                DialogueOption("experiment", "I'll leave you to your experimentation then.")
            )
        label("great")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "You think so? Everyone else think Mudknuckles crazy. Seem think explosive cooking might be dangerous or summat.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Can't see why. Not like you gonna get food poisoning. Food is very well cooked.")
            player(ChatAnim.THINKING, "Er... yes... I'm sure food poisoning was what they were worried about.")
        label("sell")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "So maybe some imperfections, but fast food will sell. People buy anything when in hurry, even if does taste like sawdust.")
        label("experiment")
            player("I'll leave you to your experimentation then.")
        label("help2")
            exec { player, _ ->
                when {
                    Guest.GOBLINS.stage(player) >= GoblinGenerals.SLOP_GIVEN && inInventory(player, Items.SLOP_OF_COMPROMISE_7511) -> loadLabel(player, "sure")
                    Guest.GOBLINS.stage(player) >= GoblinGenerals.SLOP_GIVEN -> loadLabel(player, "lost_slop")
                    getAttribute(player, "rfd:goblins-recipe", false) -> loadLabel(player, "recipe_again")
                    else -> loadLabel(player, "recipe")
                }
            }
        label("recipe")
            player("I need your help...")
            npc(ChatAnim.OLD_HAPPY, NPCs.GOBLIN_COOK_3414, "Yes, yes, Mudknuckles very grateful, how can I help?")
            player("Your leaders, Wartface and Bentnoze, have been trapped by a terrible curse!")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "So that's why Mudknuckles not been shouted at recently. But how can I be helping? Cooking and magic no mix.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Tried that before, Mudknuckles had some very angry wizards at door after trying to burn staffs to cook on.")
            player("I need to create a dish that both of the Generals would eat to save them from the curse.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Oh...")
            player(ChatAnim.ASKING, "What?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Is impossible. Mudknuckles try it before, but their requests, they make no sense.")
            player(ChatAnim.ASKING, "Why, what did they want?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Well Bentnoze wanted fruit in the dish. But Wartface, only fruit he eat is sliced oranges.")
            player("That doesn't sound too bad.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Maybe, but Bentnoze objects to the colour.")
            player(ChatAnim.ASKING, "Anything else?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Wartface, he want some nice juicy maggots.")
            player(ChatAnim.ASKING, "Where can I get maggots?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Humans use them all the time for fishing. Mudknuckles think this a crazy waste of maggots mind, but each to their own.")
            player("Each to their own indeed, but what's the problem?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Bentnoze not like maggots, say they're too bland. Would only eat them if they spicier.")
            player("Ok, is there anything other than orange slices and maggots?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Bentnoze asked for some bread in the mix.")
            player("Let me guess, Wartface complained right?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Yep, Wartface think bread too crunchy. He prefer slimier soggier food, like the maggots.")
            player("So let me get this straight. I need orange slices which aren't orange, maggots that aren't bland, and bread which isn't crunchy?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Yep, 'bout sums it up. Bring 'em all to me and Mudknuckles will make suitable dish.")
            player(ChatAnim.ROLLING_EYES, "Wonderful. Well, I guess I'll have to see what I can do.")
            exec { player, _ -> setAttribute(player, "/save:rfd:goblins-recipe", true) }
        label("recipe_again")
            player("I need your help. About that dish that both Wartface and Bentnoze would eat...")
            options(
                DialogueOption("q_orange", "What was the problem with the orange slices?", expression = ChatAnim.ASKING),
                DialogueOption("q_maggots", "Why did Bentnoze object to the maggots?", expression = ChatAnim.ASKING),
                DialogueOption("q_bread", "What did Wartface have against bread?", expression = ChatAnim.ASKING)
            )
        label("q_orange")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Well Bentnoze wanted fruit in the dish. But Wartface, only fruit he eat is sliced oranges, and Bentnoze object to the colour of them.")
        label("q_maggots")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Bentnoze not like maggots, say they're too bland. Would only eat them if they spicier.")
        label("q_bread")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Wartface think bread too crunchy. He prefer his food to be soggier.")
        label("got_ingredients")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Mudknuckles is confused. Ingredients make no sense. But give 'em here and Mudknuckles make what you need.")
            exec { player, _ ->
                removeItem(player, Item(Items.DYED_ORANGE_7514, 1)); removeItem(player, Item(Items.SPICY_MAGGOTS_7513, 1)); removeItem(player, Item(Items.SOGGY_BREAD_7512, 1))
                addItem(player, Items.SLOP_OF_COMPROMISE_7511)
                Guest.GOBLINS.setStage(player, GoblinGenerals.SLOP_GIVEN)
            }
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "There you go, but don't go blaming Mudknuckles if doesn't work.")
            item(Item(Items.SLOP_OF_COMPROMISE_7511), "The goblin hands you a bowl containing some kind of indescribable grey mush.")
            player(ChatAnim.HAPPY, "Great, thanks!")
        label("sure")
            player(ChatAnim.ASKING, "I need your help. Are you sure Wartface and Bentnoze will both eat this dish we've made?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Highly unlikely, but is best Mudknuckles can come up with am afraid.")
        label("lost_slop")
            player(ChatAnim.SAD, "I need your help. I lost the dish you gave to me to save Wartface and Bentnoze.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Is ok, Mudknuckles make plenty. Take some more.")
            exec { player, _ -> addItem(player, Items.SLOP_OF_COMPROMISE_7511) }
            item(Item(Items.SLOP_OF_COMPROMISE_7511), "The goblin hands you another bowl of the appealing grey mush.")
    }
}
