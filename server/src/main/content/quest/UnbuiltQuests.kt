package content.quest

import content.data.Quests
import core.api.closeInterface
import core.api.getStatLevel
import core.api.openInterface
import core.api.setInterfaceText
import core.api.splitLines
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QPReq
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.game.requirement.SkillReq
import org.rs09.consts.Components

/**
 * The journal page for a quest this world has not built: where it starts, what it needs (struck through
 * when met, as a built quest's journal does) and one line saying it is not here yet. Start points are the 2009 wiki's.
 */
object UnbuiltQuests {
    const val CLOSING = "This adventure is not yet part of this world."

    val START: Map<Quests, String> = mapOf(
        Quests.BIOHAZARD to "speaking to Elena in her house in East Ardougne",
    )

    /** The page's lines, without the title: the journal's own colours and strike-through. */
    fun lines(player: Player, quest: Quests): List<String> {
        val out = ArrayList<String>()
        fun para(text: String, colour: String = Quest.BLUE, struck: Boolean = false) {
            for (l in splitLines(text, 50)) out.add(if (struck) "<str>$l</str>" else colour + l)
        }
        START[quest]?.let { para("I can start this quest by $it."); out.add("") }
        val reqs = QuestRequirements.values().firstOrNull { it.quest == quest }?.requirements.orEmpty()
        if (reqs.isEmpty()) {
            para("There are no requirements for this quest.")
        } else {
            para("To complete this quest I need:")
            for (req in reqs) when (req) {
                is QuestReq -> para("To have completed ${req.questReq.quest.questName}", Quest.RED, req.evaluate(player).first)
                is SkillReq -> para("Level ${req.level} ${Skills.SKILL_NAME[req.skillId]}", Quest.RED, getStatLevel(player, req.skillId) >= req.level)
                is QPReq -> para("${req.amount} Quest Points", Quest.RED, player.questRepository.points >= req.amount)
            }
        }
        out.add("")
        para(CLOSING)
        return out
    }

    fun open(player: Player, quest: Quests) {
        closeInterface(player)
        val lines = lines(player, quest)
        setInterfaceText(player, quest.questName, Components.QUESTJOURNAL_SCROLL_275, 2)
        for (i in 0..299) setInterfaceText(player, lines.getOrElse(i) { "" }, Components.QUESTJOURNAL_SCROLL_275, 11 + i)
        openInterface(player, Components.QUESTJOURNAL_SCROLL_275)
    }
}
