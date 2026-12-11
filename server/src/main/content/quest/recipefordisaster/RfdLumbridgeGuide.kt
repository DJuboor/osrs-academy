package content.quest.recipefordisaster

import core.api.*
import core.cache.def.impl.SceneryDefinition
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing the Lumbridge Guide: Wizard Traiborn enchants an egg, a bucket of milk and a pot of flour, each after a
 * quiz (who is this person, a question about the lands, a memory test of ten items), and the three bake into a Cake
 * of Guidance like an ordinary cake. Progress is the GUIDE attribute (1 inspected) plus one flag per enchanted
 * ingredient and one for the first cake baked.
 *
 * The mystery chatheads (3452-3461) are matched to names in the order the 2009 wiki lists the people; the memory
 * test's item groups are rebuilt from the items that article names, since the originals were never recorded.
 */
object LumbridgeGuide {
    const val ATTR_EGG = "/save:rfd:guide-egg"
    const val ATTR_MILK = "/save:rfd:guide-milk"
    const val ATTR_FLOUR = "/save:rfd:guide-flour"
    const val ATTR_BAKED = "/save:rfd:guide-baked"
    const val COOKING_LEVEL = 40

    val ENCHANTED = linkedMapOf(Items.ENCHANTED_EGG_7544 to ATTR_EGG, Items.ENCHANTED_MILK_7545 to ATTR_MILK, Items.ENCHANTED_FLOUR_7546 to ATTR_FLOUR)

    fun enchanted(player: Player, attr: String) = getAttribute(player, attr, false)
    fun allEnchanted(player: Player) = ENCHANTED.values.all { enchanted(player, it) }
    fun bakedOnce(player: Player) = getAttribute(player, ATTR_BAKED, false)

    /** Egg quiz: the person behind a "? ? ? ?" chathead, with the wrong answers Traiborn offers beside the right one. */
    class Person(val npcId: Int, val name: String, val decoys: Array<String>)
    val PEOPLE = arrayOf(
        Person(3452, "Reldo", arrayOf("Aubury", "Father Lawrence", "Dr Harlow")),
        Person(3453, "Velorina", arrayOf("Necrovarus", "Ak-Haranu", "Gravingas")),
        Person(3454, "Ali Morrisane", arrayOf("Osman", "Shantay", "Ali the Camel Man")),
        Person(3455, "Islwyn", arrayOf("Eluned", "Arianwyn", "Lord Iorwerth")),
        Person(3456, "Unferth", arrayOf("Bob", "Hild", "Gertrude")),
        Person(3457, "Gertrude", arrayOf("Hild", "Aggie", "Doris")),
        Person(3458, "Hetty", arrayOf("Betty", "Aggie", "Kaqemeex")),
        Person(3459, "Pirate Pete", arrayOf("Redbeard Frank", "Captain Tobias", "Luthas")),
        Person(3460, "King Lathas", arrayOf("King Roald", "Duke Horacio", "King Tyras")),
        Person(3461, "Professor Gronigen", arrayOf("Professor Oddenstein", "Wizard Traiborn", "Reldo"))
    )

    /** Milk quiz: general questions about the lands, the right answer first. */
    class Question(val text: String, val answer: String, val decoys: Array<String>)
    val QUESTIONS = arrayOf(
        Question("What is the combat level of the goblins near Lumbridge?", "2", arrayOf("5", "11", "13")),
        Question("What is the Defence level requirement to wear a mystic hat?", "20", arrayOf("1", "10", "40")),
        Question("A glass vial is to 33 as a glass orb is to...?", "46", arrayOf("42", "40", "48")),
        Question("A gold ring is to 5 as a holy symbol is to...?", "16", arrayOf("8", "12", "20")),
        Question("How much does it cost to bribe the guard at the toll gate to Al Kharid?", "10", arrayOf("5", "20", "100")),
        Question("I can hear howling in one direction and buzzing in the other. Where am I?", "Catherby", arrayOf("Seers' Village", "Taverley", "Rimmington")),
        Question("If I am going to make glass, first I will need...?", "Sand, bucket, soda ash, glassblowing pipe", arrayOf("Sand, water, salt, a furnace", "Soda ash, a mould, sand, a hammer", "Seaweed, a glassblowing pipe, water, sand")),
        Question("I'm in a bar west of Pollnivneach. Where am I?", "Bandit Camp", arrayOf("Nardah", "Al Kharid", "Sophanem")),
        Question("Take the fire runes for Fire Strike, multiply by the air runes for Wind Strike, then add the earth runes for Earth Wave. What do you get?", "10", arrayOf("8", "12", "15")),
        Question("The River Salve runs from...?", "North to south", arrayOf("East to west", "South to north", "West to east")),
        Question("What doesn't lie between Morytania and Asgarnia?", "Keep Le Faye", arrayOf("Varrock", "Lumbridge", "Draynor Village")),
        Question("What ingredients are used in a cake?", "Flour, eggs, milk", arrayOf("Flour, water, chocolate", "Eggs, sugar, butter", "Milk, cream, flour")),
        Question("Which tower is closest to the Crafting Guild?", "Dark Wizards' Tower", arrayOf("Wizards' Tower", "Clock Tower", "Grand Tree")),
        Question("What is the nearest guild to the Fishing Platform, as the seagull flies?", "Legends' Guild", arrayOf("Fishing Guild", "Rangers' Guild", "Heroes' Guild"))
    )

    /** Flour quiz: a group of ten items shown, then a question about them, the right answer first. */
    class Group(val items: IntArray, val questions: Array<Question>)
    val GROUPS = arrayOf(
        Group(intArrayOf(Items.MIND_TALISMAN_1448, Items.MAPLE_LONGBOW_851, Items.MAGIC_SHORTBOW_861, Items.BLACK_LONGSWORD_1297, Items.FIRE_RUNE_554, Items.CHAOS_RUNE_562, Items.BOOK_OF_BALANCE_3844, Items.MAGIC_LOGS_1513, Items.PIKE_351, Items.ROPE_954),
            arrayOf(Question("Which item began with the letter 'm'?", "Mind talisman", arrayOf("Trout", "Chaos rune", "Rope")),
                Question("Which of the following items were NOT shown to you?", "Trout", arrayOf("Pike", "Rope", "Fire rune")),
                Question("How many weapons were you shown?", "Three", arrayOf("Two", "Four", "One")),
                Question("How many types of rune were there?", "Two", arrayOf("One", "Three", "None")))),
        Group(intArrayOf(Items.TROUT_333, Items.BRONZE_AXE_1351, Items.TINDERBOX_590, Items.AIR_RUNE_556, Items.LEATHER_BOOTS_1061, Items.EMPTY_POT_1931, Items.BUCKET_1925, Items.KNIFE_946, Items.HAMMER_2347, Items.SPADE_952),
            arrayOf(Question("Which items were amongst those you were shown?", "Trout, tinderbox, hammer", arrayOf("Pike, tinderbox, hammer", "Trout, tinderbox, chisel", "Salmon, knife, hammer")),
                Question("How many tools were you shown?", "Six", arrayOf("Four", "Five", "Seven")),
                Question("Which of the following items were NOT shown to you?", "Chisel", arrayOf("Spade", "Knife", "Bucket")))),
        Group(intArrayOf(Items.LOBSTER_379, Items.SWORDFISH_373, Items.CAKE_1891, Items.STEW_2003, Items.BREAD_2309, Items.APPLE_PIE_2323, Items.CHOCOLATE_BAR_1973, Items.CHEESE_1985, Items.TOMATO_1982, Items.BANANA_1963),
            arrayOf(Question("How many fish were you shown?", "Two", arrayOf("One", "Three", "Four")),
                Question("Which of the following items were NOT shown to you?", "Shark", arrayOf("Lobster", "Cheese", "Banana")),
                Question("Which item began with the letter 's'?", "Swordfish", arrayOf("Salmon", "Shark", "Shrimps"))))
    )

    const val ATTR_ROUND = "rfd:quiz-round"
    const val ATTR_PICK = "rfd:quiz-pick"
    const val ATTR_ANSWER = "rfd:quiz-answer"
}

class RfdLumbridgeGuideListeners : InteractionListener {
    override fun defineListeners() {
        on(NPCs.TRAIBORN_881, IntType.NPC, "talk-to") { player, node ->
            if (Guest.GUIDE.inspected(player) && !Guest.GUIDE.freed(player)) DialogueLabeller.open(player, TraibornRfdDialogue(), node as NPC)
            else openDialogue(player, NPCs.TRAIBORN_881, node)
            return@on true
        }

        // Any enchanted ingredient on the cake tin: all three go in
        onUseWith(IntType.ITEM, LumbridgeGuide.ENCHANTED.keys.toIntArray(), Items.CAKE_TIN_1887) { player, _, _ ->
            if (!LumbridgeGuide.ENCHANTED.keys.all { inInventory(player, it) }) { sendMessage(player, "You need the enchanted egg, milk and flour to make the cake."); return@onUseWith true }
            for (id in LumbridgeGuide.ENCHANTED.keys) removeItem(player, Item(id, 1))
            removeItem(player, Item(Items.CAKE_TIN_1887, 1))
            addItem(player, Items.RAW_GUIDE_CAKE_7543)
            sendMessage(player, "You mix the enchanted ingredients in the cake tin.")
            return@onUseWith true
        }
        // Baked on any range or fire, like an ordinary cake; it never burns
        onUseWithWildcard(IntType.SCENERY, { used, with -> used == Items.RAW_GUIDE_CAKE_7543 && (SceneryDefinition.forId(with).name ?: "").let { it.contains("range", true) || it.contains("stove", true) || it == "Fire" } }) { player, cake, _ ->
            if (getDynLevel(player, Skills.COOKING) < LumbridgeGuide.COOKING_LEVEL) { sendMessage(player, "You need a Cooking level of ${LumbridgeGuide.COOKING_LEVEL} to bake this cake."); return@onUseWithWildcard true }
            if (removeItem(player, Item(cake.id, 1))) {
                animate(player, 883)
                addItem(player, Items.CAKE_OF_GUIDANCE_7542)
                addItem(player, Items.CAKE_TIN_1887)
                rewardXP(player, Skills.COOKING, 180.0)
                setAttribute(player, LumbridgeGuide.ATTR_BAKED, true)
                sendMessage(player, "You bake the Cake of Guidance.")
            }
            return@onUseWithWildcard true
        }
    }
}

class TraibornRfdDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_NORMAL, "Ello young thingummywut.")
        options(
            DialogueOption("guide", "Ask about helping the Lumbridge Guide.", skipPlayer = true),
            DialogueOption("other", "Talk about other issues.", skipPlayer = true)
        )
        label("other")
            open(player!!, npc!!.id, npc!!)

        label("guide")
            exec { player, _ ->
                val held = LumbridgeGuide.ENCHANTED.keys.any { inInventory(player, it) } || inInventory(player, Items.RAW_GUIDE_CAKE_7543) || inInventory(player, Items.CAKE_OF_GUIDANCE_7542)
                when {
                    !getAttribute(player, "rfd:traiborn-met", false) -> { setAttribute(player, "/save:rfd:traiborn-met", true); loadLabel(player, "intro") }
                    inInventory(player, Items.CAKE_OF_GUIDANCE_7542) -> loadLabel(player, "made")
                    LumbridgeGuide.bakedOnce(player) && !held -> loadLabel(player, "lost_cake")
                    LumbridgeGuide.allEnchanted(player) -> loadLabel(player, "bake_it")
                    else -> loadLabel(player, "brought")
                }
            }

        label("intro")
            player(ChatAnim.ASKING, "Hi. I was wondering if you could help me?")
            npc(ChatAnim.OLD_NORMAL, "You don't look like you have a problem.")
            player("Well I do. I need to make something called a Cake of Guidance, and I was told that you could help me out.")
            npc(ChatAnim.OLD_HAPPY, "Mmmmm. Cake of Guidance. Yummy Yum! Did you know they're imbued with knowledge and information itself? When eaten it will give anyone the guidance they need to get back on track. So you say you're a chef?")
            player("Erm. No I don't think I did. I need to make that cake for the Lumbridge Guide. He's been frozen in time and needs help.")
            npc(ChatAnim.OLD_NORMAL, "Oh dear, it's a strange day when the Lumbridge Guide needs guidance. Don't worry, I shall help you make your chocolate cake.")
            player(ChatAnim.ANNOYED, "Not a chocolate cake - a CAKE OF GUIDANCE.")
            npc(ChatAnim.OLD_DISTRESSED, "Make up your mind!")
            player("I have. So what do I need to do?")
            npc(ChatAnim.OLD_NORMAL, "You don't know? Deary me. You'll need to enchant three ingredients with your own knowledge. Bring me the basic ingredients and I will help you with the enchantment.")
            player(ChatAnim.ASKING, "What are the ingredients?")
            npc(ChatAnim.OLD_HAPPY, "An eggy peggy, some floury woury and some milky wilky.")
            player("So to the sane world, an egg, flour and milk. No problem, I'll be right back.")
            npc(ChatAnim.OLD_HAPPY, "Have a nice time!")
            player(ChatAnim.THINKING, "...Thanks.")

        label("brought")
            player("Hi!")
            npc(ChatAnim.OLD_NORMAL, "Brought any ingredients?")
            exec { player, _ ->
                when {
                    !LumbridgeGuide.enchanted(player, LumbridgeGuide.ATTR_EGG) && inInventory(player, Items.EGG_1944) -> loadLabel(player, "egg")
                    !LumbridgeGuide.enchanted(player, LumbridgeGuide.ATTR_MILK) && inInventory(player, Items.BUCKET_OF_MILK_1927) -> loadLabel(player, "milk")
                    !LumbridgeGuide.enchanted(player, LumbridgeGuide.ATTR_FLOUR) && inInventory(player, Items.POT_OF_FLOUR_1933) -> loadLabel(player, "flour")
                    else -> loadLabel(player, "none")
                }
            }
        label("none")
            player(ChatAnim.ASKING, "What do I need again?")
            npc(ChatAnim.OLD_NORMAL, "I need you to bring me...")
            manual { player, _ ->
                val missing = ArrayList<String>()
                if (!LumbridgeGuide.enchanted(player, LumbridgeGuide.ATTR_EGG)) missing.add("An egg.")
                if (!LumbridgeGuide.enchanted(player, LumbridgeGuide.ATTR_FLOUR)) missing.add("A pot of flour.")
                if (!LumbridgeGuide.enchanted(player, LumbridgeGuide.ATTR_MILK)) missing.add("A bucket of milk.")
                return@manual player.dialogueInterpreter.sendDialogues(npc, ChatAnim.OLD_NORMAL, *missing.toTypedArray())
            }
            npc(ChatAnim.OLD_NORMAL, "I will then enchant them for you so you can make your Chocolate cake!")
            player(ChatAnim.ANNOYED, "Cake of guidance.")
            npc(ChatAnim.OLD_NORMAL, "That's what I said.")
            player(ChatAnim.THINKING, "I hope you know what you're doing.")
            npc(ChatAnim.OLD_HAPPY, "Of course. Take care, and don't talk to strangers!")

        // The egg: name that person, three times running
        label("egg")
            player(ChatAnim.HAPPY, "Yes, an egg!")
            npc(ChatAnim.OLD_HAPPY, "Egg-cellent...")
            player(ChatAnim.ROLLING_EYES, "I can't believe you said that, so I will just pretend you didn't.")
            npc(ChatAnim.OLD_NORMAL, "Boo. Hiss. You're no fun. I will need your help for the enchantment - you must imbue it with knowledge itself. You must complete a quiz to enact the enchantment.")
            options(
                DialogueOption("egg_start", "Okay. Let's start!", expression = ChatAnim.HAPPY),
                DialogueOption("maybe_later", "Maybe later.")
            )
        label("maybe_later")
            npc(ChatAnim.OLD_NORMAL, "Okie dokey, watch out for evil cows.")
            player(ChatAnim.THINKING, "Erm, okay.")
        label("egg_start")
            npc(ChatAnim.OLD_NORMAL, "Okay. You will be presented with some people that you may have come across on your travels - it's up to you to recall their names. Guess three correctly without error and you will succeed in enchanting the egg.")
            exec { player, _ -> setAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) }
            goto("egg_round")
        label("egg_round")
            manual { player, _ ->
                val person = LumbridgeGuide.PEOPLE[RandomFunction.random(LumbridgeGuide.PEOPLE.size)]
                setAttribute(player, LumbridgeGuide.ATTR_PICK, person.npcId)
                return@manual player.dialogueInterpreter.sendDialogues(person.npcId, ChatAnim.NEUTRAL, false, "...")
            }
            manual { player, _ ->
                val person = LumbridgeGuide.PEOPLE.first { it.npcId == getAttribute(player, LumbridgeGuide.ATTR_PICK, 0) }
                val names = (person.decoys.toList() + person.name).shuffled()
                setAttribute(player, LumbridgeGuide.ATTR_ANSWER, names.indexOf(person.name) + 1)
                return@manual player.dialogueInterpreter.sendOptions("Name that person!", *names.toTypedArray())
            }
            exec { player, _ ->
                if (buttonID != getAttribute(player, LumbridgeGuide.ATTR_ANSWER, -1)) loadLabel(player, "egg_wrong")
                else {
                    val round = getAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) + 1
                    setAttribute(player, LumbridgeGuide.ATTR_ROUND, round)
                    loadLabel(player, when (round) { 1 -> "egg_second"; 2 -> "egg_third"; else -> "egg_done" })
                }
            }
        label("egg_second")
            npc(ChatAnim.OLD_HAPPY, "Correct - and now the second character:")
            goto("egg_round")
        label("egg_third")
            npc(ChatAnim.OLD_HAPPY, "Correct - and now the third and final character:")
            goto("egg_round")
        label("egg_wrong")
            npc(ChatAnim.OLD_NORMAL, "Nope, that's not right, you'll have to start again.")
            options(
                DialogueOption("egg_start", "Okay. Let's start!", expression = ChatAnim.HAPPY),
                DialogueOption("end", "No thanks."),
                title = "Try again?"
            )
        label("end")
        label("egg_done")
            npc(ChatAnim.OLD_HAPPY, "Congratulations!")
            npc(ChatAnim.OLD_HAPPY, "That's correct.")
            player(ChatAnim.ASKING, "That wasn't so bad. Now what?")
            npc(ChatAnim.OLD_NORMAL, "Well, there is the case of the magic words of enchantment - repeat after me:")
            npc(ChatAnim.OLD_NORMAL, "Dandolino Zadribrim!")
            player("Dandy lino zadim!")
            exec { player, _ -> enchant(player, Items.EGG_1944, LumbridgeGuide.ATTR_EGG) }
            npc(ChatAnim.OLD_NORMAL, "Not quite, but it'll do. I will hold onto the Enchanted Egg for you until you need it.")
            goto("all_check")

        // The milk: three questions about the lands
        label("milk")
            player(ChatAnim.HAPPY, "I've got some milk! Can we enchant it?")
            npc(ChatAnim.OLD_HAPPY, "Mmmm milk. By all means, you're going to have to complete a quiz first to bring forth guidance and enact the enchantment.")
            options(
                DialogueOption("milk_start", "Okay. I'm ready!", expression = ChatAnim.HAPPY),
                DialogueOption("maybe_later", "Maybe later.")
            )
        label("milk_start")
            npc(ChatAnim.OLD_NORMAL, "Okay. You must answer 3 general questions about our lands correctly without getting one wrong. You have as many chances as you need.")
            exec { player, _ -> setAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) }
            goto("milk_round")
        label("milk_round")
            manual { player, _ ->
                val q = RandomFunction.random(LumbridgeGuide.QUESTIONS.size)
                setAttribute(player, LumbridgeGuide.ATTR_PICK, q)
                return@manual player.dialogueInterpreter.sendDialogue("--- Question ${getAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) + 1} ---", *splitLines(LumbridgeGuide.QUESTIONS[q].text))
            }
            manual { player, _ ->
                val q = LumbridgeGuide.QUESTIONS[getAttribute(player, LumbridgeGuide.ATTR_PICK, 0)]
                val answers = (q.decoys.toList() + q.answer).shuffled()
                setAttribute(player, LumbridgeGuide.ATTR_ANSWER, answers.indexOf(q.answer) + 1)
                return@manual player.dialogueInterpreter.sendOptions("Select an Option", *answers.toTypedArray())
            }
            exec { player, _ ->
                if (buttonID != getAttribute(player, LumbridgeGuide.ATTR_ANSWER, -1)) loadLabel(player, "milk_wrong")
                else {
                    val round = getAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) + 1
                    setAttribute(player, LumbridgeGuide.ATTR_ROUND, round)
                    loadLabel(player, when (round) { 1 -> "milk_second"; 2 -> "milk_third"; else -> "milk_done" })
                }
            }
        label("milk_second")
            npc(ChatAnim.OLD_HAPPY, "Correct! Good job! Two more to go.")
            goto("milk_round")
        label("milk_third")
            npc(ChatAnim.OLD_HAPPY, "Correct! Well done. One more to go.")
            goto("milk_round")
        label("milk_wrong")
            npc(ChatAnim.OLD_NORMAL, "That's not right. You'll have to start again.")
            options(
                DialogueOption("milk_start", "Okay. I'm ready!", expression = ChatAnim.HAPPY),
                DialogueOption("end", "No thanks."),
                title = "Try again?"
            )
        label("milk_done")
            npc(ChatAnim.OLD_HAPPY, "Correct! Well done. That's all three answered!")
            npc(ChatAnim.OLD_HAPPY, "That's correct.")
            player(ChatAnim.ASKING, "Now what?")
            npc(ChatAnim.OLD_NORMAL, "Repeat after me... Skalindom Ralinaplo.")
            player("Skelly domy ralipo!")
            exec { player, _ -> enchant(player, Items.BUCKET_OF_MILK_1927, LumbridgeGuide.ATTR_MILK) }
            npc(ChatAnim.OLD_NORMAL, "....Close enough. The milk has now been enchanted!")
            player(ChatAnim.SUSPICIOUS, "You're making this up aren't you?")
            npc(ChatAnim.OLD_DISTRESSED, "How dare you! Now get me the next ingredient! I will hold onto the Enchanted Milk for you until you need it.")
            goto("all_check")

        // The flour: remember ten items, three times
        label("flour")
            player(ChatAnim.HAPPY, "I have obtained a pot of flour!")
            npc(ChatAnim.OLD_NORMAL, "So you want to enchant it now? You'll have to take active part by completing a little quiz to imbue the flour with knowledge and enact the enchantment.")
            options(
                DialogueOption("flour_start", "Quiz me!", expression = ChatAnim.HAPPY),
                DialogueOption("maybe_later", "Maybe later.")
            )
        label("flour_start")
            npc(ChatAnim.OLD_NORMAL, "For enchanting this item you will be shown a selection of items, when you stop viewing this selection you'll have to answer three questions correctly in a row and then the flour will be enchanted with guidance.")
            exec { player, _ -> setAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) }
            goto("flour_round")
        label("flour_round")
            manual { player, _ ->
                val round = getAttribute(player, LumbridgeGuide.ATTR_ROUND, 0)
                val group = LumbridgeGuide.GROUPS[round % LumbridgeGuide.GROUPS.size]
                setAttribute(player, LumbridgeGuide.ATTR_PICK, RandomFunction.random(group.questions.size))
                val names = group.items.map { getItemName(it) }
                return@manual player.dialogueInterpreter.sendDialogue("You are shown ten items:", names.subList(0, 5).joinToString(", ") + ",", names.subList(5, 10).joinToString(", ") + ".")
            }
            manual { player, _ ->
                val group = LumbridgeGuide.GROUPS[getAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) % LumbridgeGuide.GROUPS.size]
                val q = group.questions[getAttribute(player, LumbridgeGuide.ATTR_PICK, 0)]
                val answers = (q.decoys.toList() + q.answer).shuffled()
                setAttribute(player, LumbridgeGuide.ATTR_ANSWER, answers.indexOf(q.answer) + 1)
                return@manual player.dialogueInterpreter.sendOptions(q.text, *answers.toTypedArray())
            }
            exec { player, _ ->
                if (buttonID != getAttribute(player, LumbridgeGuide.ATTR_ANSWER, -1)) loadLabel(player, "flour_wrong")
                else {
                    val round = getAttribute(player, LumbridgeGuide.ATTR_ROUND, 0) + 1
                    setAttribute(player, LumbridgeGuide.ATTR_ROUND, round)
                    loadLabel(player, when (round) { 1 -> "flour_second"; 2 -> "flour_third"; else -> "flour_done" })
                }
            }
        label("flour_second")
            npc(ChatAnim.OLD_HAPPY, "That's correct - onto the second set!")
            goto("flour_round")
        label("flour_third")
            npc(ChatAnim.OLD_HAPPY, "Correct - and now the third and final set:")
            goto("flour_round")
        label("flour_wrong")
            npc(ChatAnim.OLD_NORMAL, "Sorry, that's not right. You'll have to start again.")
            options(
                DialogueOption("flour_start", "Quiz me!", expression = ChatAnim.HAPPY),
                DialogueOption("end", "No thanks."),
                title = "Try again?"
            )
        label("flour_done")
            npc(ChatAnim.OLD_HAPPY, "That's correct.")
            player(ChatAnim.ASKING, "And that's it?")
            npc(ChatAnim.OLD_NORMAL, "You have to repeat the magic words of course!")
            player("Oh, of course...")
            npc(ChatAnim.OLD_NORMAL, "Splendidium romelno!")
            player("Spendy dum romeo!")
            exec { player, _ -> enchant(player, Items.POT_OF_FLOUR_1933, LumbridgeGuide.ATTR_FLOUR) }
            npc(ChatAnim.OLD_HAPPY, "We shall make a wizard of you yet. I will hold onto the enchanted flour for you until you need it.")
            goto("all_check")

        label("all_check")
            exec { player, _ -> if (LumbridgeGuide.allEnchanted(player)) loadLabel(player, "all_done") }
        label("all_done")
            player(ChatAnim.ASKING, "So I've enchanted all three ingredients now?")
            exec { player, _ -> handOver(player) }
            npc(ChatAnim.OLD_HAPPY, "Indeed, best you go bake the cake! You can do it the same way as making an ordinary cake.")
            player(ChatAnim.HAPPY, "Thank you.")

        label("bake_it")
            player(ChatAnim.ASKING, "What should I be doing now?")
            npc(ChatAnim.OLD_NORMAL, "Sleeping?")
            player("No I mean in regards to making the cake.")
            npc(ChatAnim.OLD_NORMAL, "Ah, bake it!")
            exec { player, _ ->
                val missing = LumbridgeGuide.ENCHANTED.keys.filter { !inInventory(player, it) && !inBank(player, it) }
                if (inInventory(player, Items.RAW_GUIDE_CAKE_7543) || missing.isEmpty()) loadLabel(player, "thank_you")
                else loadLabel(player, when (missing.first()) { Items.ENCHANTED_EGG_7544 -> "lost_egg"; Items.ENCHANTED_FLOUR_7546 -> "lost_flour"; else -> "lost_milk" })
            }
        label("thank_you")
            player(ChatAnim.HAPPY, "Thank you.")
        label("lost_egg")
            player(ChatAnim.SAD, "I lost the egg!")
            npc(ChatAnim.OLD_HAPPY, "That's okay, I have another up my sleeve.")
            player(ChatAnim.THINKING, "Strange place to put it.")
            npc(ChatAnim.OLD_NORMAL, "Is it?")
            player("Yes!")
            exec { player, _ -> addItemOrDrop(player, Items.ENCHANTED_EGG_7544) }
            player(ChatAnim.HAPPY, "Thank you.")
        label("lost_flour")
            player(ChatAnim.SAD, "I lost the flour!")
            npc(ChatAnim.OLD_HAPPY, "Good job I have another to hand then isn't it!")
            exec { player, _ -> addItemOrDrop(player, Items.ENCHANTED_FLOUR_7546) }
            player(ChatAnim.HAPPY, "Thank you.")
        label("lost_milk")
            player(ChatAnim.SAD, "I lost the milk!")
            npc(ChatAnim.OLD_HAPPY, "What would you do without me? I can give you another...")
            exec { player, _ -> addItemOrDrop(player, Items.ENCHANTED_MILK_7545) }
            player(ChatAnim.HAPPY, "Thank you.")

        label("made")
            player(ChatAnim.HAPPY, "I made the cake. Just need to go use it now! Thanks for your help!")
            npc(ChatAnim.OLD_HAPPY, "Wah hey! Good work Bill.")
            player(ChatAnim.ASKING, "Who's Bill?")
            npc(ChatAnim.OLD_NORMAL, "Who knows!?")
        label("lost_cake")
            player(ChatAnim.SAD, "I made the cake... but I lost it.")
            npc(ChatAnim.OLD_NORMAL, "Oopsy daisy! You'll have to make another one!")
            goto("bake_it")
    }

    private fun enchant(player: Player, raw: Int, attr: String) {
        removeItem(player, Item(raw, 1))
        setAttribute(player, attr, true)
    }

    /** Traiborn hands over the three enchanted ingredients once all are done. */
    private fun handOver(player: Player) {
        for (id in LumbridgeGuide.ENCHANTED.keys) addItemOrDrop(player, id)
    }
}
