package content.quest.backtomyroots

import content.data.Quests
import content.quest.backtomyroots.BackToMyRoots.Companion as Q
import core.api.*
import core.game.component.Component
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.zone.ZoneBuilder
import org.rs09.consts.Components

/**
 * Back to my Roots' people, objects and items. Horacio, Cromperty, the R.P.D.T. employee and Zavistic Rarve keep their
 * own dialogues (Tribal Totem's, The Hand in the Sand's) for everything this quest has nothing to say about; Garth's
 * talk-to belongs to Fairytale's farmer listener, which asks [GarthRoots.answer] first.
 */
class BackToMyRootsListeners : InteractionListener {

    companion object {
        /** Back to my Roots' part of Wizard Cromperty's talk-to; false when this quest has nothing to say. */
        @JvmStatic fun cromperty(player: core.game.node.entity.player.Player, npc: core.game.node.entity.npc.NPC): Boolean {
            if (Q.stage(player) !in Q.STARTED until Q.SEALED_POT) return false
            openDialogue(player, CrompertyRootsDialogue(), npc)
            return true
        }
        const val PACKAGE = 27190
        const val PACKAGE_OPEN = 27055
        const val HORACIO_PATCH = 27196
        val HORACIO_PATCH_STATES = intArrayOf(27061, 27062, 27063, 27064)
        const val GARDENING_TROWEL = 5325
        val JADE_PATCH_STATES = (27022..27049).toList().toIntArray()
        private var zonesConfigured = false
    }

    private val quest get() = core.game.node.entity.player.link.quest.QuestRepository.getQuests()[Quests.BACK_TO_MY_ROOTS]

    override fun defineListeners() {
        if (!zonesConfigured) {
            ZoneBuilder.configure(JadeVineMaze.MazeZone)
            ZoneBuilder.configure(JadeVinePatch.GardenZone)
            zonesConfigured = true
        }

        on(Q.HORACIO, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            when {
                JadeVineFight.inFight(player) -> sendNPCDialogue(player, Q.HORACIO, if (Q.stage(player) >= Q.VINE_KILLED) "What are you waiting for? Kill it!" else "ARG! It's tangled me! Kill it! You're my only hope!", FacialExpression.PANICKED)
                Q.stage(player) == 0 && quest?.hasRequirements(player) != true -> player.dialogueInterpreter.open(Q.HORACIO, npc)
                else -> openDialogue(player, HoracioRootsDialogue(), npc)
            }
            return@on true
        }

        on(Q.RPDT_EMPLOYEE, IntType.NPC, "talk-to") { player, node ->
            if (RpdtRootsDialogue.wants(player)) openDialogue(player, RpdtRootsDialogue(), node as NPC)
            else player.dialogueInterpreter.open(Q.RPDT_EMPLOYEE, node)
            return@on true
        }

        // Wizard Cromperty's talk-to belongs to One Small Favour (FavourListeners), which asks cromperty() first

        on(Q.ZAVISTIC, IntType.NPC, "talk-to") { player, node ->
            if (ZavisticHand.wants(player)) openDialogue(player, ZavisticHandDialogue(), node as NPC)
            else player.dialogueInterpreter.open(Q.ZAVISTIC, node)
            return@on true
        }
        onUseWith(IntType.NPC, Q.HAND, Q.ZAVISTIC) { player, _, with ->
            if (ZavisticHand.wants(player)) openDialogue(player, ZavisticHandDialogue(), with as NPC)
            else sendMessage(player, "Zavistic doesn't seem interested.")
            return@onUseWith true
        }

        // The smelly package on the depot's table
        on(intArrayOf(PACKAGE, PACKAGE_OPEN), IntType.SCENERY, "open") { player, _ ->
            if (Q.stage(player) != Q.RPDT_SPOKEN) return@on true
            if (freeSlots(player) < 1) {
                sendMessage(player, "You need a free space in your pack before you open the package.")
                return@on true
            }
            animate(player, 832)
            addItem(player, Q.HAND)
            Q.setStage(player, Q.PACKAGE_OPENED)
            sendItemDialogue(player, Q.HAND, "You find a hand with a scrap of a wizard's robe attached.")
            return@on true
        }

        // The maze
        on(intArrayOf(27127, 27126, 27128, 27151, 27152), IntType.SCENERY, "climb-up") { player, node -> JadeVineMaze.climbUp(player, node.asScenery()) }
        on(intArrayOf(27129, 27130), IntType.SCENERY, "climb-down") { player, node -> JadeVineMaze.climbDown(player, node.asScenery()) }
        on(27173, IntType.SCENERY, "cut") { player, node -> JadeVineMaze.cut(player, node.asScenery()) }
        on(intArrayOf(27174, 27176), IntType.SCENERY, "crawl-through") { player, node -> JadeVineMaze.through(player, node.asScenery(), false) }
        on(27175, IntType.SCENERY, "squeeze-through") { player, node -> JadeVineMaze.through(player, node.asScenery(), true) }
        on(27180, IntType.SCENERY, "swing-on") { player, node -> JadeVineMaze.swing(player, node.asScenery()) }
        on(27185, IntType.SCENERY, "cross") { player, node -> JadeVineMaze.cross(player, node.asScenery()) }
        on(intArrayOf(27181, 27182, 27186), IntType.SCENERY, "enter") { player, node -> JadeVineMaze.drop(player, node.asScenery()) }
        on(Q.ROOT_WRAPPERS + intArrayOf(27058, 27059), IntType.SCENERY, "dig", "cut") { player, node ->
            JadeVineMaze.root(player, node.asScenery(), getUsedOption(player))
        }
        onUseWith(IntType.ITEM, Q.ROOT_CUTTINGS, Q.FILLED_PLANT_POT) { player, used, with -> JadeVineMaze.pot(player, if (used.id == Q.FILLED_PLANT_POT) with.id else used.id) } // either way round
        onUseWith(IntType.ITEM, Q.POTTED_ROOT, Q.EMPTY_POT) { player, _, _ -> JadeVineMaze.seal(player) }

        // Horacio's patch: the planting, the wild vine and what is left of it
        onUseWith(IntType.SCENERY, Q.SEALED_POT_ITEM, HORACIO_PATCH, *HORACIO_PATCH_STATES) { player, _, _ -> plantCutting(player) }
        on(intArrayOf(HORACIO_PATCH, 27062), IntType.SCENERY, "attack") { player, _ ->
            if (Q.stage(player) in Q.PLANTED until Q.COMPLETE && !JadeVineFight.inFight(player)) {
                openDialogue(player, HoracioWildDialogue(450), findLocalNPC(player, Q.HORACIO) ?: NPC(Q.HORACIO))
            }
            return@on true
        }
        on(JadeVineFight.REMAINS, IntType.SCENERY, "cut") { player, node -> JadeVineFight.cutRemains(player, node) }

        // The player's own jade vine patch
        on(intArrayOf(JadeVinePatch.WRAPPER) + JADE_PATCH_STATES, IntType.SCENERY, "inspect", "guide", "check-health", "prune", "attack") { player, node ->
            JadeVinePatch.option(player, node.asScenery(), getUsedOption(player))
        }
        onUseWith(IntType.SCENERY, Q.JADE_VINE_SEED, JadeVinePatch.WRAPPER, *JADE_PATCH_STATES) { player, _, _ -> JadeVinePatch.plant(player) }
    }

    /** The sealed pot into Horacio's weeded patch: a fade, and the vine has gone wild. */
    private fun plantCutting(player: Player): Boolean {
        val s = Q.stage(player)
        if (s < Q.REPORTED) {
            sendMessage(player, "You should show Horacio the cutting before you plant it.")
            return true
        }
        if (s != Q.REPORTED) return true
        if (!inInventory(player, GARDENING_TROWEL)) {
            sendMessage(player, "You need a gardening trowel to plant the cutting.")
            return true
        }
        if (!removeItem(player, Q.SEALED_POT_ITEM)) return true
        lock(player, 10)
        animate(player, 2272)
        Q.setStage(player, Q.PLANTED)
        sendMessage(player, "You plant the jade vine cutting in Horacio's patch.")
        runWorldTask(2) {
            player.interfaceManager.closeOverlay()
            player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
        }
        runWorldTask(6) {
            Q.setStage(player, Q.VINE_WILD)
            player.interfaceManager.closeOverlay()
            player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
        }
        runWorldTask(10) {
            player.interfaceManager.closeOverlay()
            val horacio = findLocalNPC(player, Q.HORACIO) ?: return@runWorldTask
            openDialogue(player, HoracioWildDialogue(), horacio)
        }
        return true
    }
}

/** Garth's quest topic, asked for by the farmers' talk-to listener (content.quest.fairytale). */
object GarthRoots {
    @JvmStatic fun answer(player: Player, npc: NPC): Boolean {
        if (npc.id != Q.GARTH || Q.stage(player) !in Q.LID_MADE until Q.PLANTED) return false
        openDialogue(player, GarthRootsDialogue(), npc)
        return true
    }
}

object ZavisticHand {
    fun wants(player: Player) = Q.stage(player) >= Q.PACKAGE_OPENED && inInventory(player, Q.HAND) &&
        !getAttribute(player, Q.ATTR_HAND_GIVEN, false) && isQuestComplete(player, Quests.THE_HAND_IN_THE_SAND)
}
