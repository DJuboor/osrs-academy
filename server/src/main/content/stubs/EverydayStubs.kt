package content.stubs

import content.area.rellekka.RellekkaZone
import content.data.Quests
import core.api.closeInterface
import core.api.isQuestComplete
import core.api.sendDialogue
import core.api.sendMessage
import core.api.sendNPCDialogue
import core.api.setComponentVisibility
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.rs09.consts.Components

/**
 * Everyday options that had no handler (rule F1): train carts, gangplanks,
 * church organs, the Castle Wars scoreboard, quick Travel and Work-for on NPCs, the Trollheim warning's buttons.
 */
class EverydayStubs : InteractionListener, InterfaceListener {
    companion object {
        /** The Keldagrim carts under Ice Mountain and White Wolf Mountain, to the conductor who sells the ride. */
        val CARTS = mapOf(7029 to 2180, 7030 to 2181)

        /**
         * Gangplank -> where Cross puts you. A plank on the dock (plane 0) has its twin one tile on, on deck (plane 1);
         * boarding lands one tile past the twin and leaving one tile before the dock plank, as PortsObjectPlugin's do.
         */
        @JvmField val GANGPLANKS = mapOf(
            11211 to Location.create(3684, 2950, 1), // Mos Le'Harmless, on
            11212 to Location.create(3684, 2953, 0), // Mos Le'Harmless, off
            17406 to Location.create(3668, 2931, 1), // Mos Le'Harmless west dock, on
            17407 to Location.create(3671, 2931, 0), // Mos Le'Harmless west dock, off
            11210 to Location.create(3709, 3496, 0), // Port Phasmatys, Bill Teach's ship, off
            70 to Location.create(2804, 3421, 0), // Catherby, Arhein's ship, off
        )
        val ORGANS = intArrayOf(25818, 416)
        const val SCOREBOARD = 4484
        val TRAVEL = intArrayOf(2438, 2300) // Kathy Corkat (3831) travels through Swan Song
        /** Each Sailor's port of call and where one steps ashore, beside the other Sailor. */
        val MISCELLANIA_SAILORS = mapOf(1304 to ("Miscellania" to Location.create(2581, 3845, 0)), 1385 to ("Rellekka" to Location.create(2629, 3693, 0)))
        val WORK_FOR = intArrayOf(758, 918, 2237, 2238, 3806)
        const val TROLLHEIM_WARNING = 581
        const val COINSHARE_BUTTON = 33
    }

    override fun defineListeners() {
        on(CARTS.keys.toIntArray(), IntType.SCENERY, "ride") { player, node ->
            val conductor = CARTS.getValue(node.id)
            player.dialogueInterpreter.open(conductor, NPC(conductor, node.location)) // with no tile, opening it throws
            true
        }
        on(GANGPLANKS.keys.toIntArray(), IntType.SCENERY, "cross") { player, node ->
            player.properties.teleportLocation = GANGPLANKS.getValue(node.id)
            true
        }
        on(ORGANS, IntType.SCENERY, "play") { player, _ ->
            sendMessage(player, "You bash out a few notes on the organ. The tune is not a good one.")
            true
        }
        on(SCOREBOARD, IntType.SCENERY, "view") { player, _ ->
            content.minigame.castlewars.CastleWarsScoreboard.open(player) // the real board (interface 55)
            true
        }
        // Quick Travel: the same journey the NPC's dialogue offers, so it opens there (their own dialogue, else the default line).
        on(TRAVEL, IntType.NPC, "travel") { player, node -> DefaultTalk.noShop(player, node.asNpc()) }
        // The Sailors between Rellekka and Miscellania, for a Fremennik (the OSRS wiki's Sailor page: The Fremennik Trials done).
        on(MISCELLANIA_SAILORS.keys.toIntArray(), IntType.NPC, "travel") { player, node ->
            val (place, landing) = MISCELLANIA_SAILORS.getValue(node.id)
            if (isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)) RellekkaZone.sail(player, place, landing)
            else sendMessage(player, "Only a Fremennik may travel on this ship.")
            true
        }
        // Work-for is the 2009 Jobs board, which this world has no jobs for: the NPC says so.
        on(WORK_FOR, IntType.NPC, "work-for") { player, node ->
            sendNPCDialogue(player, node.id, "I've no work that needs doing at the moment, thanks. Try me another day.", FacialExpression.NEUTRAL)
            true
        }
    }

    override fun defineInterfaceListeners() {
        // The Trollheim warning (interface 581): 18 is "Stay out", every other button goes on.
        on(TROLLHEIM_WARNING) { player, _, _, buttonID, _, _ ->
            closeInterface(player)
            if (buttonID == 18) {
                player.walkingQueue.reset()
                player.walkingQueue.addPath(player.location.x, 3590)
            }
            true
        }
        // CoinShare is not in this world: its row on the clan setup screen is hidden rather than answering with a refusal.
        onOpen(Components.CLANSETUP_590) { player, _ ->
            setComponentVisibility(player, Components.CLANSETUP_590, COINSHARE_BUTTON, true)
            true
        }
    }
}
