package content.quest.thefremenniktrials

import content.diary.FremennikAchievementDiary.Companion.HardTasks
import core.api.EquipmentSlot
import core.api.finishTask
import core.api.getItemFromEquipment
import core.game.diary.DiaryLevel
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import org.rs09.consts.Items

/**
 * The name the Fremennik call a player by: the Fremennik name from The Fremennik Trials, with the honorific 2009 added for
 * the full helm, body and legs of a Fremennik armour (Rockcrusher, Spinewielder, Skullbearer) or for Fremennik sea boots 3
 * (Far-strider) (the 2009-2010 RuneScape wiki's Fremennik name page). The first time a local uses an armour's honorific
 * ticks the Fremennik hard diary's task for it.
 */
object FremennikName {
    private class Armour(val title: String, val head: IntArray, val body: IntArray, val legs: IntArray)

    private val SETS = listOf(
        Armour("Rockcrusher", intArrayOf(Items.ROCK_SHELL_HELM_6128, 13411), intArrayOf(Items.ROCK_SHELL_PLATE_6129, 13412), intArrayOf(Items.ROCK_SHELL_LEGS_6130, 13413)),
        Armour("Spinewielder", intArrayOf(Items.SPINED_HELM_6131, 13414), intArrayOf(Items.SPINED_BODY_6133, 13415), intArrayOf(Items.SPINED_CHAPS_6135, 13416)),
        Armour("Skullbearer", intArrayOf(Items.SKELETAL_HELM_6137, 13417), intArrayOf(Items.SKELETAL_TOP_6139, 13418), intArrayOf(Items.SKELETAL_BOTTOMS_6141, 13419)),
    )
    private const val SEA_BOOTS_3 = 14573

    private fun worn(player: Player, slot: EquipmentSlot, ids: IntArray) = getItemFromEquipment(player, slot)?.id?.let { it in ids } == true

    /** The armour honorific the player has earned by what they wear, or null. */
    fun armourHonorific(player: Player): String? =
        SETS.firstOrNull { worn(player, EquipmentSlot.HEAD, it.head) && worn(player, EquipmentSlot.CHEST, it.body) && worn(player, EquipmentSlot.LEGS, it.legs) }?.title

    /** The bare Fremennik name, as the quest gave it. */
    fun bare(player: Player, default: String = player.username): String = player.getAttribute("fremennikname", default)

    /** What a local calls the player: the Fremennik name and the honorific of what they wear. */
    fun of(player: Player, default: String = player.username): String {
        val armour = armourHonorific(player)
        if (armour != null) {
            finishTask(player, DiaryType.FREMENNIK, DiaryLevel.HARD, HardTasks.HONORIFIC_ARMOUR)
            return "${bare(player, default)} $armour"
        }
        return if (getItemFromEquipment(player, EquipmentSlot.FEET)?.id == SEA_BOOTS_3) "${bare(player, default)} Far-strider" else bare(player, default)
    }
}
