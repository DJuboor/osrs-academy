package content.quest.cooksassistant

import content.boss.early.Cowbell
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.plugin.Initializable

/**
 * Dialogue for Gillie Groats.
 * @author Qweqker
 */

@Initializable
class GillieGroatsDialogue (player: Player? = null) : DialoguePlugin(player){

    override fun open(vararg args: Any?): Boolean {
        var milk = false
        if (args.size == 2) milk = true
        if (milk) { //If the player attempts to milk a dairy cow without a bucket
            npc(FacialExpression.LAUGH, "Tee hee! You've never milked a cow before, have you?")
            stage = 100
            return true
        }
        // academy: her cowbell amulet, once Brutus has fallen (content.boss.early.Cowbell)
        if (Cowbell.due(player)) {
            if (player.getAttribute(Cowbell.GIVEN, false)) player(FacialExpression.SAD, "I've lost that amulet you gave me...").also { stage = 300 }
            else npc(FacialExpression.HAPPY, "Oh, just the person I wanted to see! I have something", "for you.").also { stage = 200 }
            return true
        }
        npc(FacialExpression.HAPPY, "Hello, I'm Gillie the Milkmaid. What can I do for you?")
        stage = 0
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when (stage) {

            //If the player talks to Gillie directly
            0 -> options("Who are you?", "Can you tell me how to milk a cow?", "I'm fine, thanks.").also { stage++ }
            1 -> when(buttonId) {
                1 -> npc(FacialExpression.HAPPY, "My name's Gillie Groats. My father is a farmer and I", "milk the cows for him.").also { stage = 10 }
                2 -> player(FacialExpression.ASKING, "So how do you get milk from a cow then?").also { stage = 20 }
                3 -> player(FacialExpression.NEUTRAL, "I'm fine, thanks.").also { stage = 1000 }
            }

            //Who are you?
            10 -> player(FacialExpression.ASKING, "Do you have any buckets of milk spare?").also { stage++ }
            11 -> npc(FacialExpression.SUSPICIOUS, "I'm afraid not. We need all of our milk to sell to", "market, but you can milk the cow yourself if you need", "milk.").also { stage++ }
            12 -> player(FacialExpression.HAPPY,"Thanks.").also { stage = 1000 }

            //Can you tell me how to milk a cow?
            20 -> npc(FacialExpression.FRIENDLY, "It's very easy. First you need an empty bucket to hold", "the milk.").also { stage++ }
            21 -> npc(FacialExpression.FRIENDLY, "Then find a dairy cow to milk - you can't milk just", "any cow.").also { stage++ }
            22 -> player(FacialExpression.ASKING, "How do I find a dairy cow?").also { stage++ }
            23 -> npc(FacialExpression.FRIENDLY, "They are easy to spot - they are dark brown and", "white, unlike beef cows, which are light brown and white.", "We also tether them to a post to stop them wandering", "around all over the place.").also {stage++ }
            24 -> npc(FacialExpression.FRIENDLY, "There are a couple very near, in this field.").also { stage++ }
            25 -> npc(FacialExpression.HAPPY, "Then just milk the cow and your bucket will fill with", "tasty, nutritious milk.").also { stage = 1000 }

            //Continuation of attempting to milk a dairy cow without a bucket
            100 -> player(FacialExpression.ASKING, "Erm... No. How could you tell?").also { stage++ }
            101 -> npc(FacialExpression.LAUGH, "Because you're spilling milk all over the floor. What a","waste ! You need something to hold the milk.").also { stage++ }
            102 -> player(FacialExpression.NEUTRAL, "Ah yes, I really should have guessed that one, shouldn't", "I?").also { stage++ }
            103 -> npc(FacialExpression.LAUGH, "You're from the city, aren't you... Try it again with an","empty bucket.").also{ stage++ }
            104 -> player(FacialExpression.NEUTRAL,"Right, I'll do that.").also { stage = 1000 }

            //The cowbell amulet, from The Ides of Milk
            200 -> if (player.inventory.freeSlots() == 0) npc(FacialExpression.NEUTRAL, "Ah, your inventory is full. Can you make some room?").also { stage = 1000 }
                else npc(FacialExpression.HAPPY, "This is for helping out with that bull. Our cows are much", "happier these days.").also { stage++ }
            201 -> hand().also { stage++ }
            202 -> npc(FacialExpression.HAPPY, "One of our local milk enjoyers gave us some enchanted", "cow bells.").also { stage++ }
            203 -> npc(FacialExpression.HAPPY, "They seem to be quite versatile, enjoy!").also { stage++ }
            204 -> player(FacialExpression.AMAZED, "Wow, thank you! I'll make sure to check it out.").also { stage = 1000 }
            300 -> if (player.inventory.freeSlots() == 0) npc(FacialExpression.NEUTRAL, "Ah, your inventory is full. Can you make some room?").also { stage = 1000 }
                else npc(FacialExpression.HAPPY, "Oh, no worries, here's another.").also { stage++ }
            301 -> hand().also { stage++ }
            302 -> player(FacialExpression.HAPPY, "Thank you so much!").also { stage++ }
            303 -> npc(FacialExpression.HAPPY, "No problem.").also { stage = 1000 }

            //Dialogue Endpoint
            1000 -> end()
        }
        return true
    }

    private fun hand() {
        if (Cowbell.due(player) && player.inventory.add(Item(Cowbell.EMPTY))) player.setAttribute(Cowbell.GIVEN, true)
        interpreter.sendItemMessage(Cowbell.EMPTY, "Gillie hands you an amulet with a bell on it.")
    }

    override fun newInstance(player: Player?): DialoguePlugin {
        return GillieGroatsDialogue(player)
    }

    override fun getIds(): IntArray {
        return intArrayOf(3807)
    }
}