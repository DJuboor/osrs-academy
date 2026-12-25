package content.area.draynor

import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import org.rs09.consts.Items

/** The guard up the tree west of Draynor's bank, watching a suspect (his OSRS transcript). What he pays for a stew is ours. */
class TreeGuard : InteractionListener {
    override fun defineListeners() {
        on(TREE, IntType.SCENERY, "talk to") { player, _ -> DialogueLabeller.open(player, TreeGuardDialogue(), NPC(GUARD)); return@on true }
        onUseWith(IntType.SCENERY, Items.STEW_2003, TREE) { player, _, _ -> DialogueLabeller.open(player, TreeGuardDialogue("give"), NPC(GUARD)); return@onUseWith true }
    }

    companion object {
        const val TREE = 10041
        const val GUARD = 2574 // Draynor's bank guard
        const val TIP = 30
    }
}

class TreeGuardDialogue(private val from: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        if (from != null) exec { player, _ -> loadLabel(player, from) }
        player(ChatAnim.ASKING, "Hello?")
        exec { player, _ -> loadLabel(player, if (inInventory(player, Items.STEW_2003)) "stew" else "hush") }

        label("hush") {
            npc(ChatAnim.ANNOYED, "Ssshhh! What do you want?")
            player(ChatAnim.FRIENDLY, "Well, it's not every day you see a man up a tree.")
            npc(ChatAnim.ANNOYED, "I'm trying to observe a suspect. Leave me alone!")
            options(DialogueOption("robbery", "This is about the bank robbery, right?"), DialogueOption("subtle", "You're not being very subtle up there."),
                DialogueOption("help", "Can I do anything to help?"))
        }
        label("robbery") {
            npc("Yes, that's right. We're keeping the suspect under tight observation for the moment.")
            player("Can't you just... I dunno... arrest him?")
            npc("I'm not meant to discuss the case. You know what confidentiality rules are like.")
            player("Fair enough.")
        }
        label("subtle") {
            npc(ChatAnim.ANNOYED, "I'd be doing a lot better if nits like you didn't come crowding around me all day!")
            player("But your legs are hanging down!")
            npc(ChatAnim.ANNOYED, "Go away!")
            player("Please yourself!")
        }
        label("help") {
            npc(ChatAnim.FRIENDLY, "That's very kind of you. I'd rather like a nice bowl of stew, if you could fetch me one. I don't get many meal breaks.")
            player(ChatAnim.ASKING, "You want a bowl of stew?")
            npc(ChatAnim.FRIENDLY, "If you wouldn't mind...")
            player("I'll think about it!")
        }
        label("stew") {
            npc(ChatAnim.ASKING, "Yes, what do you... I say, is that stew for me?")
            options(DialogueOption("ok", "Ok, take the stew!"), DialogueOption("keep", "No, I want to keep this stew!"))
        }
        label("give") {
            player(ChatAnim.FRIENDLY, "Here's some stew.")
            goto("ok")
        }
        label("ok") {
            npc(ChatAnim.HAPPY, "Gosh, that's very kind of you! Here, have a few coins for your trouble...")
            exec { player, _ -> if (removeItem(player, Items.STEW_2003)) platform.market.CoinFlow.pay(player, "npc_trades", TreeGuard.TIP) }
        }
        label("keep") {
            npc("Fair enough. But if you change your mind, I'll probably still be here.")
        }
    }
}
