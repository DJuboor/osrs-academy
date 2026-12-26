package content.area.tutisland

import core.api.inInventory
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import core.api.getAttribute
import core.api.inEquipment
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.item.Item

class SurvivalExpertDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.SURVIVAL_EXPERT_943, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SurvivalExpertDialogueFile(), node as NPC)
            return@on true
        }
    }
}

class SurvivalExpertDialogueFile : InstructorDialogue() {
    private var note = emptyArray<String>()

    override fun addConversation() {
        assignToIds(NPCs.SURVIVAL_EXPERT_943)

        exec { player, _ ->
            when (val stage = getAttribute(player, "/save:tutorial:stage", 0)) {
                4 -> loadLabel(player, "hello")
                5, 6, 7, 8, 9, 10, 12, 13, 14, 15 -> {
                    if (!inInventory(player, Items.BRONZE_AXE_1351) && !inEquipment(player, Items.BRONZE_AXE_1351)) {
                        loadLabel(player, "spare axe")
                    }
                    if (!inInventory(player, Items.TINDERBOX_590)) {
                        loadLabel(player, "spare tinderbox")
                    }
                    if (stage >= 11 && !inInventory(player, Items.SMALL_FISHING_NET_303)) {
                        loadLabel(player, "spare net")
                    }
                    meanwhile(player, when (stage) {
                        5, 10 -> "Hello again. You should take a look at that menu before we continue."
                        in 6..9 -> "Next up you need to make a fire. First, you'll need to cut down a tree to get some logs."
                        else -> "Hello again. Next thing is getting food in our bellies. We'll need something to cook. There are shrimp in the pond there. So let's catch and cook some."
                    })
                }
                11 -> loadLabel(player, "fishing")
                else -> loadLabel(player, if (stage >= 16) "again" else "nowhere")
            }
        }

        label("hello")
        npc(ChatAnim.FRIENDLY, "Hello there, newcomer. My name is Brynna. My job is to teach you a few survival tips and tricks. First off we're going to start with the most basic survival skill of all: making a fire.", unclosable = true)
        exec { player, _ ->
            note = handOver(player, Item(Items.TINDERBOX_590), Item(Items.BRONZE_AXE_1351))
        }
        item(Item(Items.TINDERBOX_590), Item(Items.BRONZE_AXE_1351), "The Survival Guide gives you a <col=08088A>tinderbox</col> and a <col=08088A>bronze</col>", "<col=08088A>axe</col>!", *note, unclosable = true)
        exec { player, _ ->
            TutorialStage.reach(player, 5)
        }
        goto("nowhere")

        label("fishing")
        npc(ChatAnim.FRIENDLY, "Well done! Next we need to get some food in our bellies. We'll need something to cook. There are shrimp in the pond there, so let's catch and cook some.", unclosable = true)
        exec { player, _ -> note = handOver(player, Item(Items.SMALL_FISHING_NET_303)) }
        item(Item(Items.SMALL_FISHING_NET_303), "The Survival Guide gives you a", "<col=08088A>net</col>!", *note, unclosable = true)
        exec { player, _ ->
            TutorialStage.reach(player, 12)
        }
        goto("nowhere")

        label("spare axe")
        exec { player, _ -> note = handOver(player, Item(Items.BRONZE_AXE_1351)) }
        item(Item(Items.BRONZE_AXE_1351), "The Survival Guide gives you a spare bronze axe.", *note, unclosable = true)
        exec { player, _ ->
            if (!inInventory(player, Items.TINDERBOX_590)) {
                loadLabel(player, "spare tinderbox")
            }
            val stage = getAttribute(player, "/save:tutorial:stage", 0)
            if (stage >= 11 && !inInventory(player, Items.SMALL_FISHING_NET_303)) {
                loadLabel(player, "spare net")
            }
        }
        goto("nowhere") //closes the dialogue, letting the hook reopen the tutorial stage dialog as appropriate

        label("spare tinderbox")
        exec { player, _ -> note = handOver(player, Item(Items.TINDERBOX_590)) }
        item(Item(Items.TINDERBOX_590), "The Survival Guide gives you a spare tinderbox.", *note, unclosable = true)
        exec { player, _ ->
            val stage = getAttribute(player, "/save:tutorial:stage", 0)
            if (stage >= 11 && !inInventory(player, Items.SMALL_FISHING_NET_303)) {
                loadLabel(player, "spare net")
            }
        }
        goto("nowhere")

        label("spare net")
        exec { player, _ -> note = handOver(player, Item(Items.SMALL_FISHING_NET_303)) }
        item(Item(Items.SMALL_FISHING_NET_303), "The Survival Guide gives you a spare net.", *note, unclosable = true)
        goto("nowhere")

        label("again")
        npc(ChatAnim.FRIENDLY, "Hello again.")
        recap(listOf(
            Lesson("Woodcutting.", "Tell me about Woodcutting again.",
                "Woodcutting, eh? Don't worry, newcomer, it's really very easy. Simply equip your axe and click on a nearby tree to chop away.",
                "As you explore the mainland you will discover many different kinds of trees that will require different levels of Woodcutting to chop down.",
                "Logs are not only useful for making fires. Many archers use the skill known as Fletching to craft their own bows and arrows from trees."),
            Lesson("Firemaking.", "Tell me about Firemaking again.",
                "Certainly, newcomer. When you have logs simply use your tinderbox on them. If successful, you will start a fire.",
                "You can also set fire to logs you find lying on the floor already, and some other things can also be set alight...",
                "A tinderbox is always a useful item to keep around!"),
            Lesson("Fishing.", "Tell me about Fishing again.",
                "Ah, yes. Fishing! Fishing is undoubtedly one of the more popular hobbies here in Gielinor!",
                "Whenever you see sparkling waters, you can be sure there's probably some good fishing to be had there!",
                "Not only are fish absolutely delicious when cooked, there are always fighters willing to buy a well cooked fish when they're low on health.",
                "I would recommend everybody has a go at Fishing at least once in their lives!"),
            Lesson("Cooking.", "Tell me about Cooking again.",
                "Yes, the most basic of survival techniques. Most simple meals can be cooked on a fire by right clicking on the food, selecting use, then left clicking on the fire.",
                "Eating food will restore a little health. The harder something is to cook, the more it will heal you. Somewhere around here is a chef who will tell you more about food and cooking it."),
            Lesson("My stats.", "Tell me about my stats again.",
                "To look at your stats, click on the bar graph icon found near your backpack icon. You can check your skill levels here.",
                "As you move your mouse over any of the icons there, you will see the exact amount of experience you have and how much is needed to get to the next level.")), "Nothing, thanks.")
    }
}
