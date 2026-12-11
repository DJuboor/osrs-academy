package content.interfaces

import content.interfaces.QuestTabUtils.showRequirementsInterface
import core.api.openInterface
import core.game.component.Component
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.link.diary.DiaryType
import org.rs09.consts.Components

class QuestTabInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(Components.QUESTJOURNAL_V2_274) { player, _, _, buttonID, _, _ ->
            if (buttonID == content.system.CollectionLogInterface.QUEST_BUTTON) { // academy: the academy client's Collection Log button
                content.system.CollectionLogInterface.open(player)
            } else if (buttonID == content.diary.DiaryJournal.QUEST_SUMMARY) { // academy: the academy client's Character Summary tab
                content.diary.DiaryJournal.openTab(player, true)
            } else if (buttonID == 3) {
                player.achievementDiaryManager.openTab()
            } else {
                val quest = player.questRepository.forButtonId(buttonID)
                if (quest != null) {
                    openInterface(player, Components.QUESTJOURNAL_SCROLL_275)
                    quest.drawJournal(player, quest.getStage(player))
                } else {
                    showRequirementsInterface(player, buttonID)
                }
            }
            return@on true
        }

        on(Components.AREA_TASK_259) { player, _, _, buttonID, _, _ ->
            if (content.diary.DiaryJournal.click(player, Components.AREA_TASK_259, buttonID)) return@on true // academy: OSRS's diary list's rows and back button
            if (buttonID == 8) {
                player.interfaceManager.openTab(2, Component(Components.QUESTJOURNAL_V2_274))
            } else {
                player.achievementDiaryManager.getDiary(DiaryType.forChild(buttonID))?.open(player)
            }
            return@on true
        }
    }
}