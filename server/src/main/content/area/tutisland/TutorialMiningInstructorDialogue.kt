package content.area.tutisland

import core.game.node.entity.npc.NPC
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.area.tutisland.TutorialStage
import content.area.tutisland.sendStageDialog
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item

class MiningInstructorDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.MINING_INSTRUCTOR_948, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MiningInstructorDialogueFile(), node as NPC)
            return@on true
        }
    }
}

class MiningInstructorDialogueFile : InstructorDialogue() {
    private var note = emptyArray<String>()

    fun lostPickaxe(player: Player): Boolean {
        return !inInventory(player, Items.BRONZE_PICKAXE_1265) && !inEquipment(player, Items.BRONZE_PICKAXE_1265)
    }

    override fun addConversation() {
        assignToIds(NPCs.MINING_INSTRUCTOR_948)

        exec { player, _ ->
            when (val stage = getAttribute(player, "tutorial:stage", 0)) {
                30 -> loadLabel(player, "hello")
                31, 32, 33 -> meanwhile(player, "Let's prospect some of these rocks.")
                34 -> loadLabel(player, "prospected")
                35, 36, 37, 38, 39 -> if (lostPickaxe(player)) loadLabel(player, "lost pickaxe") else meanwhile(player,
                    if (stage < 38) "The rocks around here contain tin and copper. You should try mining some."
                    else "Now that you have some ore, you should smelt it into a bronze bar. You can use the furnace over there to do so.")
                40 -> loadLabel(player, "make wep")
                41, 42, 43, 44, 45, 46 -> when {
                    lostPickaxe(player) -> loadLabel(player, "lost pickaxe")
                    !inInventory(player, Items.HAMMER_2347) -> loadLabel(player, "lost hammer")
                    stage > 42 -> loadLabel(player, "recap")
                    else -> meanwhile(player, "See if you can use the anvil here to make a bronze dagger.")
                }
                else -> loadLabel(player, if (stage > 46) "recap" else "nowhere")
            }
        }

        label("hello")
        npc(ChatAnim.FRIENDLY, "Hi there. You must be new around here. So what do I call you? 'Newcomer' seems so impersonal, and if we're going to be working together, I'd rather tell you by name.", unclosable = true)
        player(ChatAnim.FRIENDLY, "You can call me ${player?.username}.", unclosable = true)
        npc(ChatAnim.FRIENDLY, "Ok then, ${player?.username}. My name is Dezzick and I'm a miner by trade. Let's prospect some of these rocks.", unclosable = true)
        exec { player, _ ->
            TutorialStage.reach(player, 31)
        }

        label("prospected")
        player(ChatAnim.FRIENDLY, "I prospected both types of rock! One set contains tin and the other has copper ore inside.", unclosable = true)
        npc(ChatAnim.FRIENDLY, "Absolutely right, ${player?.username}. These two ore types can be smelted together to make bronze.", unclosable = true)
        npc(ChatAnim.FRIENDLY, "So now you know what ore is in the rocks over there, why don't you have a go at mining some tin and copper? Here, you'll need this to start with.", unclosable = true)
        exec { player, _ ->
            note = handOver(player, Item(Items.BRONZE_PICKAXE_1265))
        }
        item(Item(Items.BRONZE_PICKAXE_1265), "Dezzick gives you a bronze pickaxe!", *note, unclosable = true)
        exec { player, _ -> TutorialStage.reach(player, 35) }
        goto("nowhere")

        label("make wep")
        player(ChatAnim.ASKING, "How do I make a weapon out of this?", unclosable = true)
        npc(ChatAnim.FRIENDLY, "Okay, I'll show you how to make a dagger out of it. You'll be needing this.", unclosable = true)
        exec { player, _ ->
            note = handOver(player, Item(Items.HAMMER_2347))
        }
        item(Item(Items.HAMMER_2347), "Dezzick gives you a hammer!", *note, unclosable = true)
        exec { player, _ -> TutorialStage.reach(player, 41) }
        goto("nowhere")

        label("lost pickaxe")
        exec { player, _ -> note = handOver(player, Item(Items.BRONZE_PICKAXE_1265)) }
        item(Item(Items.BRONZE_PICKAXE_1265), "Dezzick gives you a spare pickaxe.", *note, unclosable = true)
        exec { player, _ ->
            val stage = getAttribute(player, "/save:tutorial:stage", 0)
            if (stage >= 41 && !inInventory(player, Items.HAMMER_2347)) {
                loadLabel(player, "lost hammer")
            }
        }
        goto("nowhere")

        label("lost hammer")
        exec { player, _ -> note = handOver(player, Item(Items.HAMMER_2347)) }
        item(Item(Items.HAMMER_2347), "Dezzick gives you a spare hammer.", *note, unclosable = true)
        goto("nowhere")

        recap(listOf(
            Lesson("Tell me about prospecting again.", "Tell me about prospecting again.",
                "It's really very simple. Usually when you go mining you can see if there is ore in a rock or not by its colour.",
                "If you come across a rock you've not seen before and want to know what it is, or if you can't tell if a rock contains ore just by sight,",
                "then simply right click on the rock and select 'prospect' to check closely. Anything else you wanted to know?"),
            Lesson("Tell me about Mining again.", "Tell me about Mining again.",
                "Certainly, ${player?.username}. To mine you need a pickaxe. Different pickaxes let you mine more efficiently.",
                "You have a bronze pickaxe there, which is the most inefficient pickaxe available, but is perfect for a beginner.",
                "To mine, simply click on a rock that contains ore while you have a pickaxe with you, and you will keep mining the rock until you manage to get some ore, or until it is empty.",
                "The better the pickaxe you use, the faster you will get ore from the rock you're mining.",
                "You will be able to buy better pickaxes from the Dwarven Mine when you reach the mainland, but they can be expensive.",
                "Also, the better the pickaxe the higher the Mining level required to use it will be. Was there anything else you wanted to hear?"),
            Lesson("Tell me about smelting again.", "Tell me about smelting again.",
                "Smelting is very easy. Simply take the ores required to make a metal to a furnace, then use the ores on the furnace to smelt them into a bar of metal.",
                "Furnaces are expensive to build and maintain, so there are not that many scattered around the world. I suggest when you find one you remember its location for future use.",
                "An alternative to using a furnace to smelt your ore is to use high-level magic to do it.",
                "As well as letting you smelt ore anywhere, it has a guaranteed success rate in smelting all ores.",
                "Some metals, such as iron, contain impurities and can be destroyed during the smelting process in a traditional furnace, but magical heat does not destroy them.",
                "Anything else?"),
            Lesson("Tell me about Smithing again.", "Tell me about Smithing again.",
                "Take the hammer I have given you, or buy a new one from a general store, and proceed to a nearby anvil.",
                "When you use a metal bar on an anvil you will be able to choose the item you want to smith, as long as you have a high enough Smithing level and the correct number of bars.",
                "It's a pretty straightforward skill as I'm sure you discovered while making me that lovely bronze dagger.",
                "The higher Smithing level you reach, the better quality of metal you can work with. You start off on bronze and work your way up as your Smithing skills increase.",
                "Anything else, ${player?.username}?")), "Nope, I'm ready to move on!", "Ok then, ${player?.username}.")
    }
}