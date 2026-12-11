package content.area.varrock

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.NPCs

/** The museum's older people, answering for kudos: the information clerk's lessons and the dig, Haig Halen's dig. */
object MuseumHooks {
    private fun c(player: Player, raw: List<String>) = lines(player, NPCs.INFORMATION_CLERK_5938, raw)

    /** The clerk greets a player she owes a lesson with it first. True when she did. */
    @JvmStatic
    fun clerk(player: Player, npc: NPC): Boolean {
        if (Kudos.clerkLesson(player) == null) return false
        openDialogue(player, Script(c(player, MuseumData.CLERK["reward"]!!) + Choose("Select an Option", listOf(
            "Yes, teach me something in those skills." to {
                listOf(Say(PLAYER, "Yes, teach me something in those skills."), Later { p -> listOf(Box(Kudos.teachClerkLesson(p))) }) +
                    c(player, MuseumData.CLERK["thanks"]!!.drop(1) + "N|You're most welcome. Now, is there anything else I can help you with?")
            },
            "No" to { c(player, listOf("P|No.", "P|I'll come back later.", "N|Okay!")) },
        ))), npc)
        return true
    }

    /** "Would I qualify, then?": true when the clerk has better news than "not enough Kudos". */
    @JvmStatic
    fun clerkQualifies(player: Player, npc: NPC): Boolean {
        val k = Kudos.total(player)
        if (k < Kudos.DIG || !isQuestComplete(player, Quests.THE_DIG_SITE)) return false
        openDialogue(player, Script(c(player, MuseumData.CLERK[if (k >= Kudos.MAX) "max" else "qualified"]!!)), npc)
        return true
    }

    /** Haig Halen's answer to "Would I qualify then?", by exams and kudos. */
    @JvmStatic
    fun haigQualify(player: Player): Array<String> = when {
        !isQuestComplete(player, Quests.THE_DIG_SITE) -> arrayOf("Unfortunately, you haven't passed your Earth Science exams so you aren't qualified to help us on the dig. If you're interested, visit the Exam Centre on the Dig Site to the east and talk to the examiners there.")
        Kudos.total(player) < Kudos.DIG -> arrayOf("Unfortunately, you haven't earned enough kudos yet to help us on the dig. If you're interested in helping us out and getting that Kudos, simply help out around the Museum. You can find out more at the information booth.")
        else -> arrayOf("Yes indeed. You've helped us a great deal around the Museum and you have the necessary qualifications from the Earth Sciences exams. When the canal is ready, we'll let you know.")
    }
}

class MuseumLogin : LoginListener {
    override fun login(player: Player) {
        Kudos.syncDigSite(player)
    }
}

/** The canal barge north of the Dig Site is still being built: its workers are too busy to talk (2009). */
class BargeWorkersListener : core.game.interaction.InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(5959, 5960, 5961, 5962, 5963), core.game.interaction.IntType.NPC, "talk-to") { player, _ ->
            sendMessage(player, "The workers are too busy to talk.")
            return@on true
        }
    }
}
