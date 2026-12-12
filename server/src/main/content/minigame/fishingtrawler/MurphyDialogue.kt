package content.minigame.fishingtrawler

import core.api.getAttribute
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.system.command.sets.FISHING_TRAWLER_GAMES_WON
import core.game.system.command.sets.FISHING_TRAWLER_SHIPS_SANK
import core.game.system.command.sets.STATS_BASE

/** Murphy on the Port Khazard pier: the trawler's skipper explains the trip to a newcomer and asks an old hand along (2009's lines). */
class MurphyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val trips = getAttribute(player, "/save:$STATS_BASE:$FISHING_TRAWLER_GAMES_WON", 0) + getAttribute(player, "/save:$STATS_BASE:$FISHING_TRAWLER_SHIPS_SANK", 0)
            loadLabel(player, if (trips > 0) "again" else "first")
        }

        label("first")
            player(ChatAnim.HAPPY, "Good day to you Sir.")
            npc(ChatAnim.HAPPY, "Well hello my brave adventurer.")
            player(ChatAnim.ASKING, "What are you up to?")
            npc("Getting ready to go fishing of course. There's no time to waste!")
            npc("I've got all the supplies I need from the shop at the end of the pier. They sell good rope, hammers and axes although their bailing buckets aren't too effective.")
            goto("questions")

        label("questions")
            options(
                DialogueOption("fish", "What fish do you catch?", expression = ChatAnim.ASKING),
                DialogueOption("unsafe", "Your boat doesn't look too safe.", expression = ChatAnim.HALF_ASKING),
                DialogueOption("help", "Could I help?")
            )

        label("fish")
            npc(ChatAnim.HAPPY, "I get all sorts, anything that lies on the sea bed, you never know what you're going to get until you pull up the net!")
            goto("questions")

        label("unsafe")
            npc(ChatAnim.ANNOYED, "That's because it's not, the darn thing's full of holes.")
            player(ChatAnim.ASKING, "Oh, so I suppose you can't go out for a while?")
            npc("Oh no, I don't let a few holes stop an experienced sailor like me. I could sail these seas in a barrel, I'll be going out soon enough.")
            goto("questions")

        label("help")
            npc(ChatAnim.HAPPY, "Well of course you can! I'll warn you though, the seas are merciless and without fishing experience you won't catch much.")
            npc("You need a fishing level of 15 or above to catch any fish on the trawler.")
            npc("On occasions the net rips, so you'll need some rope to repair it.")
            npc("Repairing the net is difficult in the harsh conditions so you'll find it easier with a higher crafting level.")
            player(ChatAnim.ASKING, "Right...ok.")
            npc(ChatAnim.ANNOYED, "There's also a slight problem with leaks.")
            player(ChatAnim.AMAZED, "Leaks?!")
            npc(ChatAnim.HAPPY, "Nothing some swamp paste won't fix...")
            player(ChatAnim.ASKING, "Swamp paste?")
            npc("Oh, and one more thing... I hope you're a good swimmer?")
            options(
                DialogueOption("leave", "Actually, I think I'll leave it.", expression = ChatAnim.HALF_GUILTY),
                DialogueOption("go", "I'll be fine, let's go.", expression = ChatAnim.HAPPY),
                DialogueOption("paste", "What's swamp paste?", expression = ChatAnim.ASKING)
            )

        label("leave")
            npc(ChatAnim.ANGRY, "Bloomin' land lovers!!!")

        label("go")
            npc(ChatAnim.HAPPY, "Aye aye! Meet me on board the trawler. I just need to get a few things together.")

        label("paste")
            npc("Swamp tar mixed with flour which is then heated over a fire.")
            player(ChatAnim.ASKING, "Where can I find swamp tar?")
            npc(ChatAnim.SAD, "Unfortunately the only supply of swamp tar is in the swamps below Lumbridge.")

        label("again")
            player(ChatAnim.HAPPY, "Hello again Murphy.")
            npc(ChatAnim.HAPPY, "Good day to you land lover.", "Fancy hitting the high seas again?")
            options(
                DialogueOption("ill", "No thanks, I still feel ill from last time."),
                DialogueOption("go", "Yes, let's do it!", expression = ChatAnim.HAPPY)
            )

        label("ill")
            npc(ChatAnim.ANNOYED, "Hah! ...Softy.")
    }
}
