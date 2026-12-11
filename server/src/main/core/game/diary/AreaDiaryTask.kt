package core.game.diary

import core.api.inBorders
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders

class AreaDiaryTask(
        val zoneBorders: ZoneBorders,
        val diaryLevel: DiaryLevel,
        val taskId: Int,
        private val condition: ((player: Player) -> Boolean)? = null
) {
    fun whenSatisfied(player: Player, then: () -> Unit) {
        var result = inBorders(player, zoneBorders)

        condition?.let {
            result = result && it(player) // academy: the condition and the area, not the condition alone in any of the diary's areas
        }

        if (result) then()
    }
}