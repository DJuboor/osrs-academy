package content.interfaces

import core.api.getAttribute
import core.api.openInterface
import core.api.sendString
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import org.rs09.consts.Components

/**
 * The quest list (274) for the academy client (the client's AcademyDiary): the "Completed: n/m" line under the list, counted here
 * from the quests' stages, and the journal of the tutorial's entry, which is no quest of the repository's.
 */
object QuestTab {
    /** The text the client adds after 274's own components for the count, "done/total". */
    const val COUNT = 168
    /** 274's entry for the tutorial, "Learning the Ropes": the first in the list. */
    const val TUTORIAL = 5

    /** Sent when the list opens (the client drops a closed interface's texts) and when a quest's stage is synchronised. */
    @JvmStatic fun sendCount(player: Player) {
        if (player.isArtificial) return
        val quests = QuestRepository.getQuests().values
        sendString(player, "${quests.count { it.getStage(player) >= 100 }}/${quests.size}", Components.QUESTJOURNAL_V2_274, COUNT)
    }

    /** The tutorial's journal: finished once the player has left Tutorial Island (tutorial:complete). */
    @JvmStatic fun tutorialJournal(player: Player) {
        val scroll = Components.QUESTJOURNAL_SCROLL_275
        openInterface(player, scroll)
        for (i in 0..310) sendString(player, "", scroll, i)
        sendString(player, "<col=8A0808>Learning the Ropes</col>", scroll, 2)
        tutorialLines(getAttribute(player, "tutorial:complete", false)).forEachIndexed { i, line -> sendString(player, line, scroll, 12 + i) }
    }

    fun tutorialLines(complete: Boolean): List<String> =
        if (complete) listOf("<str>I learned the basics of life in RuneScape from the tutors:",
            "<str>moving around, gathering, cooking, fighting, banking,",
            "<str>prayer and magic. Then I was sent out into the world.",
            "",
            "<col=FF0000>QUEST COMPLETE!")
        else listOf("<col=000080>I am learning the basics of life in RuneScape from the",
            "<col=000080>tutors on <col=800000>Tutorial Island<col=000080>. When they have taught me all",
            "<col=000080>they can, I will be sent out into the world.")
}
