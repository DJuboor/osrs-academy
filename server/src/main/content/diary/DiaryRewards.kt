package content.diary

import core.game.node.entity.player.Player
import core.game.node.item.Item

/**
 * The one way an Achievement Diary reward item reaches a player: a tier's claim (its item and lamp) and a replacement
 * both come through [obtain], so whatever records reward items (the collection log) hooks here.
 */
object DiaryRewards {
    @JvmStatic
    fun obtain(player: Player, item: Item): Boolean = player.inventory.add(item)
}
