package content.skill

import core.api.openDialogue
import core.api.sendMessage
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.dialogue.IfTopic
import core.game.dialogue.Topic
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.END_DIALOGUE

/**
 * The gatherer's gem (obj [ID], new in server/tools/cache Edits.kt NEW_OBJS): the Slayer masters' enchanted gem for skilling
 * tasks. The Skilling master gives one with a first task ([give]) and sells more; Activate talks to him, Check tells the
 * task and what is left, and Get new task is the satchel's (Satchel.newTask).
 */
object SkillingGem {
    const val ID = 14710

    /** The gem that comes with a first task asked for in person: once, and only with room for it. True if given now. */
    fun give(player: Player): Boolean {
        val s = SkillingTasks.of(player)
        if (s.gemGiven || player.inventory.freeSlots() < 1 || !player.inventory.add(Item(ID))) return false
        s.gemGiven = true
        return true
    }

    /** The enchanted gem's conversation (content.item.EnchantedGemDialogue), with the Skilling master. */
    class Dialogue : DialogueFile() {
        private var firstRun = true

        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            npc = NPC(SkillingMaster.ID)
            when (stage) {
                0 -> npcl(FacialExpression.FRIENDLY, "Hello there ${p.username}, what can I help you with?").also { stage++ }
                1 -> showTopics(
                    Topic(FacialExpression.ASKING, "How am I doing so far?", 100),
                    Topic(FacialExpression.HALF_ASKING, "Who are you?", 200),
                    Topic(FacialExpression.HALF_ASKING, "Where are you?", 300),
                    Topic(FacialExpression.FRIENDLY, "Got any tips for me?", 400),
                    IfTopic(FacialExpression.FRIENDLY, "Nothing really.", END_DIALOGUE, firstRun),
                    IfTopic(FacialExpression.HAPPY, "That's all thanks.", END_DIALOGUE, !firstRun)
                )
                100 -> answer(if (SkillingTasks.of(p).active == null) NO_TASK else SkillingTasks.progress(p).replace("You're assigned", "You're currently assigned"))
                200 -> answer("I'm the Skilling master. I set tasks for those who work with their hands.")
                300 -> answer("You'll find me in Falador Park, by the pond. I'll be here when you need a new task.")
                400 -> {
                    val target = SkillingTasks.of(p).active
                    answer(if (target == null) NO_TASK else SkillingGuide.tip(target))
                    if (target != null) stage = 401
                }
                401 -> player(FacialExpression.HAPPY, "Great, thanks!").also { stage = 1 }
            }
        }

        private fun answer(line: String) {
            firstRun = false
            npcl(FacialExpression.FRIENDLY, line)
            stage = 1
        }
    }

    private const val NO_TASK = "You need something new to do. Come and see me when you can and I'll give you a new task."

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(ID, IntType.ITEM, "activate") { player, _ -> openDialogue(player, Dialogue()); true }
            on(ID, IntType.ITEM, "check") { player, _ -> sendMessage(player, SkillingTasks.progress(player)); true }
            on(ID, IntType.ITEM, "get new task") { player, _ -> Satchel.newTask(player); true }
        }
    }
}
