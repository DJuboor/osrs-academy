package content.skill.construction

import content.skill.construction.HouseManager
import content.skill.construction.RoomProperties
import core.api.sendDialogueLines
import core.game.node.entity.player.link.quest.QuestRepository
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import content.system.CollectionLogInterface

/**
 * OSRS's achievement gallery (RoomProperties.ACHIEVEMENT_GALLERY, one a house), its spaces where OSRS has them: the
 * spellbook altars (SpellbookAltars), the jewellery box (JewelleryBox), the display space's mounted coins and cape
 * hanger (CapeHanger), the mounted digsite pendant (MountedDigsitePendant) on the amulet space OSRS keeps in its nexus
 * room, and here the boss lair display, mounted coins, quest list and adventure logs. The boss lair display holds no
 * jars (no boss here drops one); the quest list and adventure logs read the player's quest progress, and the marble
 * adventure log, the top tier, opens the collection log (content.system) as OSRS's adventure log does.
 */
object AchievementGallery {
    const val BOSS_LAIR = 42246
    const val MOUNTED_COINS = 42247
    const val QUEST_LIST = 42248
    val ADVENTURE_LOGS = intArrayOf(44101, 44102, 44103)
    const val MARBLE_ADVENTURE_LOG = 44103

    @JvmStatic fun has(house: HouseManager): Boolean =
        house.rooms.any { plane -> plane.any { row -> row.any { it?.properties == RoomProperties.ACHIEVEMENT_GALLERY } } }

    /**
     * A gallery loaded cut off from the house turned the first way that joins it (HouseManager.parse): its doors moved
     * to OSRS's (north and south, where the study's template had west, east and south), so one built before may no
     * longer meet the room it was entered from.
     */
    @JvmStatic fun joinUp(house: HouseManager) {
        for (z in 0..2) for (x in 0 until 8) for (y in 0 until 8) {
            val room = house.rooms[z][x][y] ?: continue
            if (room.properties != RoomProperties.ACHIEVEMENT_GALLERY || RoomMover.joins(house, z, x, y, room.rotation)) continue
            Direction.values().filter { it in TURNS }.firstOrNull { RoomMover.joins(house, z, x, y, it) }?.let { room.rotation = it }
        }
    }

    private val TURNS = setOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)

    fun readQuests(player: Player) {
        val quests = player.questRepository
        val all = QuestRepository.getQuests().keys
        sendDialogueLines(player, "Quests completed: ${all.count { quests.isComplete(it) }} of ${all.size}.", "Quest points: ${quests.points} of ${quests.availablePoints}.")
    }
}

class AchievementGalleryListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(AchievementGallery.QUEST_LIST), IntType.SCENERY, "read") { player, _ ->
            AchievementGallery.readQuests(player)
            true
        }
        on(AchievementGallery.ADVENTURE_LOGS, IntType.SCENERY, "read") { player, _ ->
            AchievementGallery.readQuests(player)
            true
        }
        on(intArrayOf(AchievementGallery.MARBLE_ADVENTURE_LOG), IntType.SCENERY, "collection log") { player, _ ->
            CollectionLogInterface.open(player)
            true
        }
        on(intArrayOf(AchievementGallery.MOUNTED_COINS), IntType.SCENERY, "admire") { player, _ ->
            sendMessage(player, "A hundred million coins, mounted for all to see.")
            true
        }
        on(intArrayOf(AchievementGallery.BOSS_LAIR), IntType.SCENERY, "jars") { player, _ ->
            sendMessage(player, "You have no boss jars to display.")
            true
        }
    }
}
