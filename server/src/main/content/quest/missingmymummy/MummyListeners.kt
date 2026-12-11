package content.quest.missingmymummy

import content.quest.missingmymummy.MissingMyMummy.Companion as Q
import core.api.*
import core.api.utils.PlayerCamera
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items

/** Missing My Mummy's clicks: the mastaba's door and upper level, the tomb level's chamber, and the items made for it. */
class MummyListeners : InteractionListener, StartupListener {

    override fun startup() {
        registerMapZone(UpperZone, ZoneBorders(1472, 4928, 1535, 4991))
    }

    override fun defineListeners() {
        // ---- outside and the upper level ----
        on(MummyIds.PYRAMID_DOOR, IntType.SCENERY, "enter") { player, _ -> enterPyramid(player); true }
        on(MummyIds.STAIRS_UP, IntType.SCENERY, "enter") { player, _ ->
            if (MummyTomb.current(player) != null) MummyTomb.upStairs(player) else leavePyramid(player)
            true
        }
        on(MummyIds.STAIRS_DOWN, IntType.SCENERY, "enter") { player, _ -> downStairs(player); true }
        on(MummyIds.IMPOSING_DOOR, IntType.SCENERY, "open") { player, node -> imposingDoor(player, node as Scenery); true }
        on(MummyIds.DECORATED_DOOR, IntType.SCENERY, "study") { player, _ -> study(player, "The follower of th"); true }
        on(intArrayOf(MummyIds.DOORFRAME_LEFT, MummyIds.LINTEL), IntType.SCENERY, "study") { player, _ -> study(player, "Her eldest son it"); true }
        on(MummyIds.DOORFRAME_RIGHT, IntType.SCENERY, "study") { player, _ -> study(player, "An offering which"); true }
        on(MummyIds.ODD_MARKINGS, IntType.SCENERY, "search") { player, _ ->
            setAttribute(player, ATTR_TRAP_OFF, true)
            sendMessage(player, "You find a hidden mechanism among the markings and disable the trap.")
            true
        }
        on(MummyIds.SKELETONS, IntType.SCENERY, "rummage") { player, node -> MummyCombat.rummage(player, node.id); true }
        on(MummyIds.GOLEMS_REMAINS, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, GolemsRemainsDialogue(), node as NPC); true }
        on(MummyIds.GOLEM_GUARD, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, GolemGuardDialogue(), node as NPC); true }

        // ---- the tomb level ----
        on(MummyIds.HOLE_TOMB, IntType.SCENERY, "enter") { player, _ -> MummyTomb.intoPit(player); true }
        on(intArrayOf(MummyIds.HOLE_PIT_A, MummyIds.HOLE_PIT_B), IntType.SCENERY, "enter") { player, _ -> MummyTomb.enter(player, MummyTomb.HOLE_ARRIVE); true }
        on((MummyIds.TILE_BLUE until MummyIds.TILE_BLUE + 4).toList().toIntArray(), IntType.SCENERY, "walk-to") { player, node ->
            player.walkingQueue.reset(); player.walkingQueue.addPath(node.location.x, node.location.y); true
        }
        on(intArrayOf(MummyIds.SARCOPHAGUS_EMPTY, MummyIds.SARCOPHAGUS_BODY, MummyIds.SARCOPHAGUS_HAND), IntType.SCENERY, "fill") { player, _ ->
            val item = listOf(MummyIds.SENLITENS_MUMMY, MummyIds.MUMMY_NO_HAND, MummyIds.MUMMY_HAND).firstOrNull { inInventory(player, it) }
            if (item == null) sendMessage(player, "You have nothing to place in the sarcophagus.") else MummyTomb.fillSarcophagus(player, item)
            true
        }
        for (item in intArrayOf(MummyIds.SENLITENS_MUMMY, MummyIds.MUMMY_NO_HAND, MummyIds.MUMMY_HAND))
            onUseWith(IntType.SCENERY, item, MummyIds.SARCOPHAGUS_EMPTY, MummyIds.SARCOPHAGUS_BODY, MummyIds.SARCOPHAGUS_HAND) { player, used, _ -> MummyTomb.fillSarcophagus(player, used.id); true }
        on((MummyIds.SHELVES_EMPTY until MummyIds.SHELVES_FULL).toList().toIntArray(), IntType.SCENERY, "place jar") { player, _ -> MummyTomb.placeJar(player); true }
        onUseWith(IntType.SCENERY, MummyIds.CANOPIC_JARS, *(MummyIds.SHELVES_EMPTY until MummyIds.SHELVES_FULL).toList().toIntArray()) { player, _, _ -> MummyTomb.placeJar(player); true }
        on(MummyIds.BROKEN_CHAIR, IntType.SCENERY, "repair") { player, _ -> MummyTomb.repairFurniture(player); true }
        on(MummyIds.BROKEN_TABLE, IntType.SCENERY, "replace") { player, _ -> MummyTomb.repairFurniture(player); true }
        on(MummyIds.BROKEN_JUG, IntType.SCENERY, "replace") { player, _ -> MummyTomb.replaceWine(player); true }
        onUseWith(IntType.SCENERY, MummyIds.SPICED_WINE_ITEM, MummyIds.BROKEN_JUG) { player, _, _ -> MummyTomb.replaceWine(player); true }
        on(MummyIds.BROKEN_POT, IntType.SCENERY, "replace") { player, _ -> MummyTomb.replaceGrain(player); true }
        onUseWith(IntType.SCENERY, MummyIds.POT_OF_GRAIN_ITEM, MummyIds.BROKEN_POT) { player, _, _ -> MummyTomb.replaceGrain(player); true }
        on(MummyIds.STATUE_BASE, IntType.SCENERY, "create statue") { player, _ -> MummyTomb.statue(player); true }
        on(intArrayOf(MummyIds.STATUE_ROUGH, MummyIds.STATUE_BETTER), IntType.SCENERY, "carve") { player, _ -> MummyTomb.statue(player); true }
        onUseWith(IntType.SCENERY, Items.WILLOW_LOGS_1519, MummyIds.STATUE_BASE) { player, _, _ -> MummyTomb.statue(player); true }
        on(MummyIds.BROKEN_STATUES.keys.toIntArray(), IntType.SCENERY, "pray") { player, node -> MummyTomb.prayAtBroken(player, node.id); true }
        on(MummyIds.BROKEN_STATUES.values.toIntArray() + MummyIds.TUMEKENS_PYRAMID, IntType.SCENERY, "pray") { player, node -> MummyTomb.prayAtAltar(player, node.id); true }
        on(MummyIds.SCONCE, IntType.SCENERY, "light") { player, node -> MummyTomb.lightSconce(player, node as Scenery); true }
        on(MummyIds.PHARAOH_QUEENS, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            // The Curse of Arrav and The Temple at Senntisten have their own words for her first
            if (content.quest.curseofarrav.CurseOfArrav.talk(player, npc)) return@on true
            if (content.quest.templeatsenntisten.TempleAtSenntisten.talk(player, npc)) return@on true
            DialogueLabeller.open(player, PharaohQueenDialogue(), npc); true
        }

        // ---- the items ----
        onUseWith(IntType.ITEM, MummyIds.MUMMY_HAND, MummyIds.MUMMY_NO_HAND) { player, _, _ ->
            if (removeItem(player, MummyIds.MUMMY_HAND) && removeItem(player, MummyIds.MUMMY_NO_HAND)) {
                addItem(player, MummyIds.SENLITENS_MUMMY)
                sendMessage(player, "You reattach the hand to the mummy, which is aided by some sort of magical grafting effect.")
            }
            true
        }
        onUseWith(IntType.ITEM, Items.SPICE_2007, Items.JUG_OF_WINE_1993) { player, _, _ ->
            if (Q.stage(player) < Q.READ_SCROLL) return@onUseWith false
            if (removeItem(player, Items.SPICE_2007) && removeItem(player, Items.JUG_OF_WINE_1993)) {
                addItem(player, MummyIds.SPICED_WINE_ITEM)
                sendMessage(player, "You spice the wine in a way that might suit the long dead.")
            }
            true
        }
        onUseWith(IntType.ITEM, Items.GRAIN_1947, Items.EMPTY_POT_1931) { player, _, _ ->
            if (Q.stage(player) < Q.READ_SCROLL) return@onUseWith false
            if (removeItem(player, Items.GRAIN_1947) && removeItem(player, Items.EMPTY_POT_1931)) {
                addItem(player, MummyIds.POT_OF_GRAIN_ITEM)
                sendMessage(player, "You put the grain in the pot.")
            }
            true
        }
        on(intArrayOf(MummyIds.PYRAMID_JOURNAL, MummyIds.SCROLL_OF_THE_DEAD), IntType.ITEM, "check progress") { player, _ -> progress(player); true }
    }

    companion object {
        const val ATTR_TRAP_OFF = "mummy:trap-off"
        /** The alcoves at the upper level's north corners: a wall trap guards each until its markings are searched. */
        private val ALCOVES = listOf(ZoneBorders(1478, 4979, 1480, 4980), ZoneBorders(1524, 4979, 1526, 4980))

        fun enterPyramid(player: Player) {
            if (Q.stage(player) < Q.STARTED) { sendMessage(player, "Some unseen force holds you back from the passageway."); return }
            teleport(player, MummyIds.UPPER_ARRIVE)
            sendMessage(player, "You enter the passageway, a chill passes through your body as you pass unseen barriers.")
        }

        fun leavePyramid(player: Player) = teleport(player, MummyIds.OUTSIDE)

        fun downStairs(player: Player) {
            val guarded = !getAttribute(player, MissingMyMummy.ATTR_GOLEM, false)
            when {
                guarded -> { sendMessage(player, "You are blocked from descending by mystical forces."); findLocalNPC(player, MummyIds.GOLEM_GUARD)?.let { DialogueLabeller.open(player, GolemGuardDialogue(), it) } }
                Q.stage(player) < Q.READ_SCROLL -> sendDialogue(player, "A voice echoes in your mind 'Do not think that solely physical barriers exist. You may not pass without purpose.' The way remains barred.")
                else -> {
                    sendMessage(player, "You descend further, where life and breath have not been in centuries.")
                    MummyTomb.enter(player)
                    sendMessage(player, "You emerge into the upper regions of the tomb complex.")
                }
            }
        }

        fun imposingDoor(player: Player, door: Scenery) {
            if (player.inCombat()) { sendMessage(player, "You can't open the huge door while you're in combat."); return }
            sendMessage(player, "You start on the process of opening the huge door - not something you'd like to try while in combat.")
            lock(player, 4)
            PlayerCamera(player).shake(0, 2, 1, 10, 120)
            val through = if (player.location.y >= door.location.y + 1) Location.create(door.location.x + 1, door.location.y - 1, 0) else Location.create(door.location.x + 1, door.location.y + 1, 0)
            runTask(player, 3) { teleport(player, through); PlayerCamera(player).reset() }
        }

        fun study(player: Player, fragment: String) = sendDialogue(player,
            "It looks like the door is just a fake, with maybe symbolic purpose. Very little of the text makes any sense, but you manage to read some archaic script in language you understand – \"$fragment")

        fun progress(player: Player) {
            val p = Q.parts(player)
            fun left(from: Int, n: Int) = (from until from + n).count { p and (1 shl it) == 0 }
            sendDialogueLines(player, "The Pharaoh Queen is ${Q.percent(player)}% restored.",
                "Body: ${left(Q.BODY, 6)} to do. Body double: ${left(Q.FURNITURE, 6)}. Spirit: ${left(Q.STATUE, 5)}.",
                "Shadow: ${left(Q.SHADOW, 5)}. Name: ${left(Q.NAME_COPY, 2)}. Personality: ${left(Q.PERSONALITY, 1)}.")
        }

        fun wallTrap(player: Player, to: Location, from: Location): Boolean {
            if (getAttribute(player, ATTR_TRAP_OFF, false)) return false
            if (ALCOVES.none { it.insideBorder(to) } || ALCOVES.any { it.insideBorder(from) }) return false
            impact(player, RandomFunction.random(3, 8), ImpactHandler.HitsplatType.NORMAL)
            sendMessage(player, "A trap in the wall strikes you as you pass!")
            return true
        }
    }

    /** The upper level: the wall traps of the alcoves. */
    object UpperZone : MapZone("mastaba upper level", true) {
        override fun move(e: Entity, from: Location, to: Location): Boolean {
            val player = e as? Player ?: return true
            if (wallTrap(player, to, from)) player.walkingQueue.reset()
            return true
        }
    }
}
