package content.quest.summersend

import content.data.Quests
import content.data.skill.SkillingTool
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * Summer's End's clicks. The cave's three doors (37749 go-through, the exit 37928 and the passages 37929) belong to
 * WildernessPlugin, which hands them to [BeastRealm.goThrough] first; everything else is registered here.
 */
class SummersEndListeners : InteractionListener {
    companion object {
        /** The rubble in the farmhouse, where a lost Jennica's ring is found again (not in this world's map: placed at startup). */
        const val RUBBLE = 33049
        val RUBBLE_TILE: Location = Location.create(3226, 3737, 0)
    }

    override fun defineListeners() {
        // ---- the spirits ----
        on(BeastRealm.SUMMER_REAL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SummerRealDialogue(player.name), node as NPC)
            return@on true
        }
        on(BeastRealm.SUMMER_REALM, IntType.NPC, "talk-to") { player, node ->
            val run = BeastRealm.current(player)
            val inCave = run != null && run.source(node.location).y >= 4352
            val stage = SummersEnd.stage(player)
            val dialogue: Any = when {
                stage >= SummersEnd.DESTROYED && inCave -> SalvationSummerDialogue(player.name)
                stage >= SummersEnd.DESTROYED -> ShiningSpiritDialogue(player.name, BeastRealm.SUMMER_REALM)
                else -> FarmSpiritDialogue(player.name, BeastRealm.SUMMER_REALM)
            }
            DialogueLabeller.open(player, dialogue, node as NPC)
            return@on true
        }
        on(intArrayOf(BeastRealm.ERIK, BeastRealm.JALLEK, BeastRealm.MERANEK), IntType.NPC, "talk-to") { player, node ->
            val dialogue: Any = if (SummersEnd.stage(player) >= SummersEnd.DESTROYED) ShiningSpiritDialogue(player.name, node.id)
                else FarmSpiritDialogue(player.name, node.id)
            DialogueLabeller.open(player, dialogue, node as NPC)
            return@on true
        }
        on(intArrayOf(BeastRealm.ERIK_CAVE, BeastRealm.JALLEK_CAVE, BeastRealm.MERANEK_CAVE), IntType.NPC, "talk-to") { player, node ->
            val dialogue: Any = when (SummersEnd.stage(player)) {
                SummersEnd.ROOM_FIRE -> MeranekRoomDialogue(player.name)
                SummersEnd.ROOM_CORE -> JallekRoomDialogue(player.name)
                SummersEnd.ROOM_GRAVES -> ErikRoomDialogue(player.name)
                else -> SalvationElderDialogue(player.name, node.id)
            }
            DialogueLabeller.open(player, dialogue, node as NPC)
            return@on true
        }

        // ---- the cave mouth in the real world ----
        on(intArrayOf(BeastRealm.ENTRANCE_OPEN, BeastRealm.ENTRANCE_REAL), IntType.SCENERY, "collapse") { player, node ->
            collapse(player, node as Scenery)
            return@on true
        }
        // the Spirit Realm's copy, in case the click arrives as the wrapper rather than the open mouth it shows
        on(BeastRealm.ENTRANCE_SPIRIT, IntType.SCENERY, "go-through") { player, node ->
            BeastRealm.goThrough(player, node)
            return@on true
        }
        on(BeastRealm.CORPSE, IntType.SCENERY, "loot") { player, node -> BeastRealm.loot(player, node as Scenery) }

        // ---- the first room ----
        on(BeastRealm.ROOTS, IntType.SCENERY, "chop") { player, node -> BeastRealm.chop(player, node as Scenery) }
        onUseWith(IntType.SCENERY, Items.CURSED_WILLOW_LOGS_13756, *BeastRealm.PITS_ALL) { player, _, with -> BeastRealm.addLogs(player, with as Scenery) }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, *BeastRealm.PITS_ALL) { player, _, with -> BeastRealm.light(player, with as Scenery) }
        onUseWith(IntType.ITEM, Items.TINDERBOX_590, Items.CURSED_WILLOW_LOGS_13756) { player, _, _ ->
            sendMessage(player, "The ground is too damp for you to light a fire here.")
            return@onUseWith true
        }

        // ---- the second room ----
        onUseWith(IntType.SCENERY, Items.SPADE_952, BeastRealm.SOFT_SOIL) { player, _, with -> BeastRealm.dig(player, with as Scenery) }

        // ---- the third room ----
        on(BeastRealm.GRAVES_BLESS, IntType.SCENERY, "bless") { player, node -> BeastRealm.bless(player, node as Scenery) }

        // ---- the farmhouse rubble: Jennica's ring again ----
        on(RUBBLE, IntType.SCENERY, "search") { player, _ ->
            val owed = isQuestComplete(player, Quests.SPIRIT_OF_SUMMER) || SummersEnd.stage(player) > 0
            if (SummersEnd.hasRing(player) || !owed) {
                sendMessage(player, "There's nothing here.")
            } else {
                sendMessage(player, "You search through the rubble and find Jennica's ring.")
                addItemOrDrop(player, Items.JENNICAS_RING_13566)
            }
            return@on true
        }
    }

    private fun collapse(player: Player, entrance: Scenery) {
        if (SummersEnd.stage(player) != SummersEnd.LURE || getVarbit(player, SummersEnd.VARBIT_CAVE) != 0) {
            sendMessage(player, "You have no reason to do that.")
            return
        }
        val pickaxe = SkillingTool.getPickaxe(player)
        if (pickaxe == null) { sendMessage(player, "You need a pickaxe to do that."); return }
        if (getStatLevel(player, Skills.MINING) < SummersEnd.MINING) { sendMessage(player, "You need a Mining level of ${SummersEnd.MINING} to do that."); return }
        lock(player, 4)
        animate(player, pickaxe.animation)
        runTask(player, 3) {
            animateScenery(entrance, BeastRealm.ANIM_COLLAPSE)
            setVarbit(player, SummersEnd.VARBIT_CAVE, 1, true)
            sendMessage(player, "You mine away the support from the cave entrance and it collapses.")
        }
    }
}

/** Puts the farmhouse rubble on the map: the cache has the object but this world's map does not place it. */
class SummersEndStartup : StartupListener {
    override fun startup() {
        addLastingScenery(core.game.node.scenery.Scenery(SummersEndListeners.RUBBLE, SummersEndListeners.RUBBLE_TILE, 10, 0))
    }
}
