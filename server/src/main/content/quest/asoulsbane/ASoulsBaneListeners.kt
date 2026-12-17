package content.quest.asoulsbane

import content.data.Quests
import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_DONE
import content.quest.asoulsbane.ASoulsBane.Companion.BRANA
import content.quest.asoulsbane.ASoulsBane.Companion.COMPLETE
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_EXITLIT
import content.quest.asoulsbane.ASoulsBane.Companion.HOPELESS_DONE
import content.quest.asoulsbane.ASoulsBane.Companion.RIFTROPE_PRES
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA_BEATEN
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA_SURFACE
import content.quest.asoulsbane.ASoulsBane.Companion.stage
import core.api.*
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * The rift east of Varrock and everything in Tolna's rift that is clicked. The rift's pieces are 13967-13980; 13968 (at
 * 3310,3452) is the one the rope is tied to (multiloc on varbit 2032: 13969 without the rope, 13970 with it). After the
 * quest every rift leads to Tolna's training dungeon (3297,9824), and the rope leads into the quest while it is unfinished.
 */
class ASoulsBaneListener : InteractionListener {

    companion object {
        val RIFT_IDS = (13967..13980).toList().toIntArray() + 35159
        const val ROPE_RIFT = 13968
        val ROPE_RIFT_TILE: Location = Location.create(3310, 3452, 0)
        val RACK = intArrayOf(13993, 13994, 13995, 13996, 13997, 13998)
        val ROOM_EXITS = intArrayOf(13878, 13901, 13904, 13932, 13879)
        const val ANGER_TO_FEAR = 13882
        val FEAR_TO_CONFUSION = intArrayOf(13898, 13899, 13900)
        val DOOR_MULTIS = intArrayOf(13907, 13908, 13909, 13910, 13911, 13912)
        const val HOPE_TO_TOLNA = 13933

        private fun ropeRift(node: Scenery) = node.id == ROPE_RIFT || node.id == 13970 || node.location == ROPE_RIFT_TILE

        fun toTraining(player: Player) {
            teleport(player, TolnasRift.TRAINING)
            player.achievementDiaryManager.finishTask(player, DiaryType.VARROCK, 1, 9)
        }

        fun enterRift(player: Player, node: Scenery) {
            val s = stage(player)
            val open = hasRequirement(player, Quests.A_SOULS_BANE, false) // done
            when {
                s >= COMPLETE -> toTraining(player)
                s == 0 -> if (open) toTraining(player) else sendMessage(player, "You must be to Launa first.")
                s >= TOLNA_SURFACE -> if (open) toTraining(player) else sendMessage(player, "I should talk to Tolna.")
                getVarbit(player, RIFTROPE_PRES) == 0 -> if (open) toTraining(player) else sendMessage(player, "You can't just jump down there.")
                !ropeRift(node) -> if (open) toTraining(player) else sendMessage(player, "You need to climb down at the rope.")
                else -> {
                    lock(player, 3)
                    animate(player, 3838) // CLIMB_DOWN_SOUL
                    runTask(player, 2) { TolnasRift.enter(player) }
                }
            }
        }
    }

    override fun defineListeners() {
        // ---- the surface
        on(RIFT_IDS, SCENERY, "enter") { player, node ->
            enterRift(player, node.asScenery())
            return@on true
        }
        onUseWith(SCENERY, Items.ROPE_954, *RIFT_IDS) { player, used, _ ->
            val s = stage(player)
            when {
                s == 0 -> sendMessage(player, "You must be to Launa first.")
                getVarbit(player, RIFTROPE_PRES) == 1 || s >= COMPLETE -> sendMessage(player, "There's already a rope tied here.")
                removeItem(player, used.asItem()) -> {
                    setVarbit(player, RIFTROPE_PRES, 1, true)
                    sendMessage(player, "You tie the rope to the edge of the rift.")
                }
            }
            return@onUseWith true
        }
        on(org.rs09.consts.Scenery.ROPE_13999, SCENERY, "climb-up") { player, _ ->
            teleport(player, TolnasRift.SURFACE)
            return@on true
        }
        on(intArrayOf(ASoulsBane.LAUNA_MULTI, ASoulsBane.LAUNA, ASoulsBane.LAUNA_YOUNG), NPC, "talk-to") { player, node ->
            openDialogue(player, SoulsBaneDialogues.LaunaDialogue(), node.asNpc())
            return@on true
        }
        on(intArrayOf(ASoulsBane.TOLNA_SURFACE_MULTI, ASoulsBane.TOLNA_SURFACE_NPC), NPC, "talk-to") { player, node ->
            val s = stage(player)
            if (s < TOLNA_SURFACE) return@on true
            openDialogue(player, SoulsBaneDialogues.tolnaSurface(if (s < COMPLETE) ({ finishQuest(player, Quests.A_SOULS_BANE) }) else null), node.asNpc())
            return@on true
        }

        // ---- inside the rift
        on(RACK, SCENERY, "take-from") { player, _ ->
            openDialogue(player, SoulsBaneDialogues.WeaponRack())
            return@on true
        }
        on(ROOM_EXITS, SCENERY, "use") { player, _ ->
            openDialogue(player, SoulsBaneDialogues.LeaveRoom())
            return@on true
        }
        on(ANGER_TO_FEAR, SCENERY, "enter") { player, _ ->
            if (stage(player) < ANGER_DONE) sendMessage(player, "The flames of Tolna's anger block the way.")
            else TolnasRift.enterRoom(player, TolnasRift.Room.FEAR)
            return@on true
        }
        on(FEAR_TO_CONFUSION, SCENERY, "enter") { player, _ ->
            if (getVarbit(player, FEAR_EXITLIT) == 0) sendMessage(player, "It's too dark to go in there.")
            else TolnasRift.enterRoom(player, TolnasRift.Room.CONFUSION)
            return@on true
        }
        on(TolnasRift.HOLES, SCENERY, "look-inside") { player, node ->
            TolnasRift.lookInside(player, TolnasRift.HOLES.indexOf(node.id))
            return@on true
        }
        on(DOOR_MULTIS + (13913..13924).toList().toIntArray(), SCENERY, "enter") { player, node ->
            val id = node.id
            val door = if (id in DOOR_MULTIS) DOOR_MULTIS.indexOf(id) else minOf(5, (id - 13913) / 2)
            TolnasRift.confusingDoor(player, door)
            return@on true
        }
        on(HOPE_TO_TOLNA, SCENERY, "use") { player, _ ->
            if (stage(player) < HOPELESS_DONE) sendMessage(player, "There is no way across.")
            else TolnasRift.enterRoom(player, TolnasRift.Room.TOLNA)
            return@on true
        }
        on(BRANA, NPC, "talk-to") { player, node ->
            openDialogue(player, SoulsBaneDialogues.Talk(SoulsBaneDialogues.branaLines(stage(player))), node.asNpc())
            return@on true
        }
        on(TOLNA, NPC, "talk-to") { player, node ->
            if (stage(player) in TOLNA_BEATEN until TOLNA_SURFACE && TolnasRift.rift(player) != null)
                openDialogue(player, SoulsBaneDialogues.tolnaHuman { TolnasRift.tolnaReturns(player) }, node.asNpc())
            return@on true
        }
    }
}
