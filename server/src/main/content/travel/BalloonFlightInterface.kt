package content.travel

import content.data.Quests
import content.quest.enlightenedjourney.EnlightenedJourney
import core.api.closeInterface
import core.api.closeOverlay
import core.api.closeTabInterface
import core.api.face
import core.api.getAttribute
import core.api.getVarbit
import core.api.openInterface
import core.api.openOverlay
import core.api.openSingleTab
import core.api.playAudio
import core.api.queueScript
import core.api.removeAttributes
import core.api.sendMessage
import core.api.setAttribute
import core.api.setQuestStage
import core.api.setVarbit
import core.api.stopExecuting
import core.api.teleport
import core.api.unlock
import core.game.interaction.InterfaceListener
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.net.packet.PacketRepository
import core.net.packet.context.MinimapStateContext
import core.net.packet.out.MinimapState
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Handles the balloon flight minigame interface.
 * @author Edith
 */

/** Balloon movement when the player presses one of the balloon controls. */
private data class BalloonMove(val east: Int, val vertical: Int)

/** Crash destinations for when the player bails or enters an incorrect route input. */
private enum class BalloonCrashLocation {
    ENTRANA,
    OCEAN,
    WOODLAND_FALADOR,
    WOODLAND_ARDOUGNE
}

@Initializable
class BalloonFlightInterface : InterfaceListener {

    companion object {
        private const val BALLOON_FLIGHT_INTERFACE_470 = 470
        private const val BALLOON_CONTROL_INTERFACE_471 = 471

        private const val ATTRIBUTE_BALLOON_ROW = "enlightenedjourney_balloon_row"
        private const val ATTRIBUTE_BALLOON_COLUMN = "enlightenedjourney_balloon_column"

        private const val ATTRIBUTE_FLIGHT_PROGRESS = "enlightenedjourney_balloon_flight_progress"
        private const val ATTRIBUTE_FLIGHT_SCREEN = "enlightenedjourney_balloon_flight_screen"
        private const val ATTRIBUTE_FLIGHT_DESTINATION = "enlightenedjourney_balloon_flight_destination"

        private const val VARBIT_SANDBAGS_REMAINING_2880 = 2880
        private const val VARBIT_LOGS_REMAINING_2881 = 2881
        private const val STARTING_SANDBAGS = 8
        private const val STARTING_LOGS = 10

        private const val SOUND_RED_ROPE_3239 = 3239
        private const val SOUND_WIND_3240 = 3240
        private const val SOUND_ROPE_3242 = 3242
        private const val SOUND_BALLOON_MOVE_3246 = 3246
        private const val SOUND_RELAX_3247 = 3247
        private const val SOUND_SANDBAG_3249 = 3249
        private const val SOUND_BURN_LOG_3251 = 3251

        private const val MUSIC_FLOATING_FREE_206 = 206

        private val controlMoves = mapOf(
            BalloonFlightRoutes.BUTTON_SANDBAG to BalloonMove(1, -2),
            BalloonFlightRoutes.BUTTON_BURN_LOG to BalloonMove(1, -1),
            BalloonFlightRoutes.BUTTON_RELAX to BalloonMove(1, 0),
            BalloonFlightRoutes.BUTTON_NORMAL_ROPE to BalloonMove(1, 1),
            BalloonFlightRoutes.BUTTON_RED_ROPE to BalloonMove(1, 2)
        )

        /**
         * academy: the control to press next on a flight in progress, from the route's known answer (the quest_helper
         * "balloon-flight" puzzle), or null when no flight is open or the sequence is spent.
         */
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            if (!player.interfaceManager.isOpened || player.interfaceManager.opened?.id != BALLOON_FLIGHT_INTERFACE_470) return null
            val destination = getFlightDestination(player)
            val screen = getAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, 1)
            val progress = getAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            val button = BalloonFlightRoutes.getSequence(destination, screen).getOrNull(progress) ?: return null
            val name = when (button) {
                BalloonFlightRoutes.BUTTON_SANDBAG -> "Drop sandbag"
                BalloonFlightRoutes.BUTTON_BURN_LOG -> "Burn log"
                BalloonFlightRoutes.BUTTON_NORMAL_ROPE -> "Pull rope"
                BalloonFlightRoutes.BUTTON_RED_ROPE -> "Pull red rope"
                else -> "Relax"
            }
            return listOf(linkedMapOf("interface" to BALLOON_CONTROL_INTERFACE_471, "component" to button, "option" to name, "screen" to screen, "step" to progress + 1))
        }

        /** Quest flight from Entrana to Taverley. */
        fun startQuestFlight(player: Player) {
            val startPosition = BalloonFlightRoutes.getStartPosition(BalloonTravelLocation.TAVERLEY)
            setAttribute(player, ATTRIBUTE_FLIGHT_DESTINATION, BalloonTravelLocation.TAVERLEY)
            setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            setAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, 1)
            setBalloonPosition(player, startPosition)
            updateFlightSupplies(player)
            closeInterface(player)
            hideGameTabs(player)
            hideMinimap(player)
            player.musicPlayer.unlock(MUSIC_FLOATING_FREE_206)
            openInterface(player, BALLOON_FLIGHT_INTERFACE_470)
        }

        /** Post-quest flight from Entrana to a new unlockable destination. */
        fun startUnlockFlight(player: Player, destination: BalloonTravelLocation) {
            val startPosition = BalloonFlightRoutes.getStartPosition(destination)
            setAttribute(player, ATTRIBUTE_FLIGHT_DESTINATION, destination)
            setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            setAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, 1)
            setBalloonPosition(player, startPosition)
            updateFlightSupplies(player)
            closeInterface(player)
            hideGameTabs(player)
            hideMinimap(player)
            player.musicPlayer.unlock(MUSIC_FLOATING_FREE_206)
            openInterface(player, BALLOON_FLIGHT_INTERFACE_470)
        }

        private fun getFlightDestination(player: Player): BalloonTravelLocation {
            return getAttribute(player, ATTRIBUTE_FLIGHT_DESTINATION, BalloonTravelLocation.TAVERLEY)
        }

        private fun getScreenPosition(destination: BalloonTravelLocation, screen: Int): BalloonGridPosition {
            return when (destination) {
                BalloonTravelLocation.TAVERLEY -> when (screen) {
                    1 -> BalloonFlightRoutes.TAVERLEY_START
                    2 -> BalloonFlightRoutes.TAVERLEY_SECOND
                    3 -> BalloonFlightRoutes.TAVERLEY_THIRD
                    else -> BalloonFlightRoutes.TAVERLEY_START
                }

                BalloonTravelLocation.CRAFTING_GUILD -> when (screen) {
                    1 -> BalloonFlightRoutes.CRAFTING_GUILD_START
                    2 -> BalloonFlightRoutes.CRAFTING_GUILD_SECOND
                    3 -> BalloonFlightRoutes.CRAFTING_GUILD_THIRD
                    else -> BalloonFlightRoutes.CRAFTING_GUILD_START
                }

                BalloonTravelLocation.VARROCK -> when (screen) {
                    1 -> BalloonFlightRoutes.VARROCK_START
                    2 -> BalloonFlightRoutes.VARROCK_SECOND
                    3 -> BalloonFlightRoutes.VARROCK_THIRD
                    else -> BalloonFlightRoutes.VARROCK_START
                }

                BalloonTravelLocation.CASTLE_WARS -> when (screen) {
                    1 -> BalloonFlightRoutes.CASTLE_WARS_START
                    2 -> BalloonFlightRoutes.CASTLE_WARS_SECOND
                    3 -> BalloonFlightRoutes.CASTLE_WARS_THIRD
                    else -> BalloonFlightRoutes.CASTLE_WARS_START
                }

                BalloonTravelLocation.GRAND_TREE -> when (screen) {
                    1 -> BalloonFlightRoutes.GRAND_TREE_START
                    2 -> BalloonFlightRoutes.GRAND_TREE_SECOND
                    3 -> BalloonFlightRoutes.GRAND_TREE_THIRD
                    else -> BalloonFlightRoutes.GRAND_TREE_START
                }

                else -> BalloonFlightRoutes.TAVERLEY_START
            }
        }

        private fun handleBalloonCrash(player: Player, location: BalloonCrashLocation) {
            when (location) {
                BalloonCrashLocation.ENTRANA -> BalloonCrashSites.returnToEntrana(player)
                BalloonCrashLocation.OCEAN -> BalloonCrashSites.crashAtOceanSite(player)
                BalloonCrashLocation.WOODLAND_FALADOR -> BalloonCrashSites.crashAtWoodlandSite(
                    player,
                    BalloonCrashSites.WoodlandExit.FALADOR
                )

                BalloonCrashLocation.WOODLAND_ARDOUGNE -> BalloonCrashSites.crashAtWoodlandSite(
                    player,
                    BalloonCrashSites.WoodlandExit.ARDOUGNE
                )
            }
        }

        private fun setBalloonPosition(player: Player, position: BalloonGridPosition) {
            setAttribute(player, ATTRIBUTE_BALLOON_ROW, position.row)
            setAttribute(player, ATTRIBUTE_BALLOON_COLUMN, position.column)
        }

        private fun getBalloonPosition(player: Player, destination: BalloonTravelLocation, screen: Int): BalloonGridPosition {
            val startPosition = getScreenPosition(destination, screen)
            return BalloonGridPosition(
                getAttribute(player, ATTRIBUTE_BALLOON_ROW, startPosition.row),
                getAttribute(player, ATTRIBUTE_BALLOON_COLUMN, startPosition.column)
            )
        }

        /** Moves the balloon model on the interface according to the selected control, or returns false if it would collide. */
        private fun moveBalloon(player: Player, move: BalloonMove): Boolean {
            val destination = getFlightDestination(player)
            val screen = getAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, 1)
            val oldPosition = getBalloonPosition(player, destination, screen)
            val newPosition = oldPosition.copy(row = oldPosition.row + move.vertical, column = oldPosition.column + move.east)

            if (BalloonFlightGrid.willBalloonCollide(destination, screen, newPosition)) {
                handleBalloonCrash(player, getCrashLocation(destination, screen, newPosition))
                return false
            }

            BalloonFlightScreens.clearBalloon(player, oldPosition)
            setBalloonPosition(player, newPosition)
            BalloonFlightScreens.drawBalloon(player, newPosition)
            return true
        }

        /** Sets the starting amount of sandbags and logs, and deducts them when used. */
        private fun updateFlightSupplies(player: Player, buttonId: Int? = null): Boolean {
            if (buttonId == null) {
                setVarbit(player, VARBIT_SANDBAGS_REMAINING_2880, STARTING_SANDBAGS, true)
                setVarbit(player, VARBIT_LOGS_REMAINING_2881, STARTING_LOGS, true)
                return true
            }

            val varbit = when (buttonId) {
                BalloonFlightRoutes.BUTTON_SANDBAG -> VARBIT_SANDBAGS_REMAINING_2880
                BalloonFlightRoutes.BUTTON_BURN_LOG -> VARBIT_LOGS_REMAINING_2881
                else -> return true
            }

            val remaining = getVarbit(player, varbit)
            if (remaining <= 0) {
                return false
            }

            setVarbit(player, varbit, remaining - 1, true)
            return true
        }

        /** Handles a control button press and either advances, lands or crashes the route. */
        private fun handleControlButton(player: Player, buttonId: Int) {
            val destination = getFlightDestination(player)
            val screen = getAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, 1)

            if (buttonId == BalloonFlightRoutes.BUTTON_BAIL) {
                val position = getBalloonPosition(player, destination, screen)
                handleBalloonCrash(player, getCrashLocation(destination, screen, position))
                return
            }

            val move = controlMoves[buttonId] ?: return
            val routeLength = BalloonFlightRoutes.getSequence(destination, screen).size
            val progress = getAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)

            if (!updateFlightSupplies(player, buttonId)) {
                return
            }

            playControlSounds(player, buttonId)
            if (!moveBalloon(player, move)) {
                return
            }

            if (progress + 1 >= routeLength) {
                advanceFlightScreen(player, destination, screen)
            } else {
                setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, progress + 1)
            }
        }

        private fun advanceFlightScreen(player: Player, destination: BalloonTravelLocation, screen: Int) {
            when (destination) {
                BalloonTravelLocation.TAVERLEY -> advanceTaverleyScreen(player, screen)
                BalloonTravelLocation.CRAFTING_GUILD -> advanceCraftingGuildScreen(player, screen)
                BalloonTravelLocation.VARROCK -> advanceVarrockScreen(player, screen)
                BalloonTravelLocation.CASTLE_WARS -> advanceCastleWarsScreen(player, screen)
                BalloonTravelLocation.GRAND_TREE -> advanceGrandTreeScreen(player, screen)
                else -> {}
            }
        }

        private fun drawFlightScreen(player: Player, destination: BalloonTravelLocation, screen: Int) {
            BalloonFlightScreens.draw(player, destination, screen)
        }

        private fun getCrashLocation(destination: BalloonTravelLocation, screen: Int, position: BalloonGridPosition): BalloonCrashLocation {
            if (BalloonFlightGrid.isOverOcean(destination, screen, position)) {
                return BalloonCrashLocation.OCEAN
            }

            if (screen == BalloonFlightGrid.SCREEN_ONE) {
                return BalloonCrashLocation.ENTRANA
            }

            return when (destination) {
                BalloonTravelLocation.TAVERLEY,
                BalloonTravelLocation.CRAFTING_GUILD,
                BalloonTravelLocation.VARROCK -> BalloonCrashLocation.WOODLAND_FALADOR

                BalloonTravelLocation.CASTLE_WARS,
                BalloonTravelLocation.GRAND_TREE -> BalloonCrashLocation.WOODLAND_ARDOUGNE

                else -> BalloonCrashLocation.ENTRANA
            }
        }

        private fun advanceTaverleyScreen(player: Player, screen: Int) {
            when (screen) {
                1 -> startTaverleyScreen(player, 2, BalloonFlightRoutes.TAVERLEY_SECOND)
                2 -> startTaverleyScreen(player, 3, BalloonFlightRoutes.TAVERLEY_THIRD)
                3 -> landInTaverley(player)
            }
        }

        private fun startTaverleyScreen(player: Player, screen: Int, position: BalloonGridPosition) {
            BalloonFlightScreens.clear(player)
            BalloonFlightScreens.draw(player, BalloonTravelLocation.TAVERLEY, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            setBalloonPosition(player, position)
            BalloonFlightScreens.drawBalloon(player, position)
        }

        private fun landInTaverley(player: Player) {
            fadeTransition(player) {
                clearFlightAttributes(player)
                closeInterface(player)
                closeTabInterface(player)
                showGameTabs(player)
                showMinimap(player)
                teleport(player, BalloonFlightRoutes.TAVERLEY_LANDING)
                face(player, Location.create(2941, 3421, 0))
                sendMessage(player, "You arrive safely in Taverley.")
                setVarbit(player, EnlightenedJourney.VARBIT_TAVERLEY_BALLOON_2868, EnlightenedJourney.TAVERLEY_BALLOON_AUGUSTE_1, true)
                setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, EnlightenedJourney.STAGE_CLAIM_REWARD)
            }
        }

        private fun advanceCraftingGuildScreen(player: Player, screen: Int) {
            when (screen) {
                1 -> startCraftingGuildScreen(player, 2, BalloonFlightRoutes.CRAFTING_GUILD_SECOND)
                2 -> startCraftingGuildScreen(player, 3, BalloonFlightRoutes.CRAFTING_GUILD_THIRD)
                3 -> landAtCraftingGuild(player)
            }
        }

        private fun startCraftingGuildScreen(player: Player, screen: Int, position: BalloonGridPosition) {
            BalloonFlightScreens.clear(player)
            BalloonFlightScreens.draw(player, BalloonTravelLocation.CRAFTING_GUILD, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            setBalloonPosition(player, position)
            BalloonFlightScreens.drawBalloon(player, position)
        }

        private fun landAtCraftingGuild(player: Player) {
            fadeTransition(player) {
                clearFlightAttributes(player)
                closeInterface(player)
                closeTabInterface(player)
                showGameTabs(player)
                showMinimap(player)
                teleport(player, BalloonFlightRoutes.CRAFTING_GUILD_LANDING)
                BalloonTravelInterface.unlockDestination(player, BalloonTravelLocation.CRAFTING_GUILD)
            }
        }

        private fun advanceVarrockScreen(player: Player, screen: Int) {
            when (screen) {
                1 -> startVarrockScreen(player, 2, BalloonFlightRoutes.VARROCK_SECOND)
                2 -> startVarrockScreen(player, 3, BalloonFlightRoutes.VARROCK_THIRD)
                3 -> landAtVarrock(player)
            }
        }

        private fun startVarrockScreen(player: Player, screen: Int, position: BalloonGridPosition) {
            BalloonFlightScreens.clear(player)
            BalloonFlightScreens.draw(player, BalloonTravelLocation.VARROCK, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            setBalloonPosition(player, position)
            BalloonFlightScreens.drawBalloon(player, position)
        }

        private fun landAtVarrock(player: Player) {
            fadeTransition(player) {
                clearFlightAttributes(player)
                closeInterface(player)
                closeTabInterface(player)
                showGameTabs(player)
                showMinimap(player)
                teleport(player, BalloonFlightRoutes.VARROCK_LANDING)
                BalloonTravelInterface.unlockDestination(player, BalloonTravelLocation.VARROCK)
            }
        }

        private fun advanceCastleWarsScreen(player: Player, screen: Int) {
            when (screen) {
                1 -> startCastleWarsScreen(player, 2, BalloonFlightRoutes.CASTLE_WARS_SECOND)
                2 -> startCastleWarsScreen(player, 3, BalloonFlightRoutes.CASTLE_WARS_THIRD)
                3 -> landAtCastleWars(player)
            }
        }

        private fun startCastleWarsScreen(player: Player, screen: Int, position: BalloonGridPosition) {
            BalloonFlightScreens.clear(player)
            BalloonFlightScreens.draw(player, BalloonTravelLocation.CASTLE_WARS, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            setBalloonPosition(player, position)
            BalloonFlightScreens.drawBalloon(player, position)
        }

        private fun landAtCastleWars(player: Player) {
            fadeTransition(player) {
                clearFlightAttributes(player)
                closeInterface(player)
                closeTabInterface(player)
                showGameTabs(player)
                showMinimap(player)
                teleport(player, BalloonFlightRoutes.CASTLE_WARS_LANDING)
                BalloonTravelInterface.unlockDestination(player, BalloonTravelLocation.CASTLE_WARS)
            }
        }

        private fun advanceGrandTreeScreen(player: Player, screen: Int) {
            when (screen) {
                1 -> startGrandTreeScreen(player, 2, BalloonFlightRoutes.GRAND_TREE_SECOND)
                2 -> startGrandTreeScreen(player, 3, BalloonFlightRoutes.GRAND_TREE_THIRD)
                3 -> landAtGrandTree(player)
            }
        }

        private fun startGrandTreeScreen(player: Player, screen: Int, position: BalloonGridPosition) {
            BalloonFlightScreens.clear(player)
            BalloonFlightScreens.draw(player, BalloonTravelLocation.GRAND_TREE, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, screen)
            setAttribute(player, ATTRIBUTE_FLIGHT_PROGRESS, 0)
            setBalloonPosition(player, position)
            BalloonFlightScreens.drawBalloon(player, position)
        }

        private fun landAtGrandTree(player: Player) {
            fadeTransition(player) {
                clearFlightAttributes(player)
                closeInterface(player)
                closeTabInterface(player)
                showGameTabs(player)
                showMinimap(player)
                teleport(player, BalloonFlightRoutes.GRAND_TREE_LANDING)
                BalloonTravelInterface.unlockDestination(player, BalloonTravelLocation.GRAND_TREE)
            }
        }

        private fun clearFlightAttributes(player: Player) {
            removeAttributes(
                player, ATTRIBUTE_BALLOON_ROW,
                ATTRIBUTE_BALLOON_COLUMN,
                ATTRIBUTE_FLIGHT_DESTINATION,
                ATTRIBUTE_FLIGHT_SCREEN,
                ATTRIBUTE_FLIGHT_PROGRESS
            )
        }

        private fun playControlSounds(player: Player, buttonId: Int) {
            val sounds = when (buttonId) {
                BalloonFlightRoutes.BUTTON_SANDBAG -> intArrayOf(SOUND_SANDBAG_3249)
                BalloonFlightRoutes.BUTTON_BURN_LOG -> intArrayOf(SOUND_BURN_LOG_3251)
                BalloonFlightRoutes.BUTTON_RELAX -> intArrayOf(SOUND_BALLOON_MOVE_3246, SOUND_RELAX_3247)
                BalloonFlightRoutes.BUTTON_NORMAL_ROPE -> intArrayOf(SOUND_ROPE_3242, SOUND_WIND_3240)
                BalloonFlightRoutes.BUTTON_RED_ROPE -> intArrayOf(SOUND_RED_ROPE_3239)
                else -> return
            }

            sounds.forEach { playAudio(player, it) }
        }

        private fun hideMinimap(player: Player) {
            PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, 2))
        }

        private fun showMinimap(player: Player) {
            PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, 0))
        }

        private fun hideGameTabs(player: Player) {
            player.interfaceManager.removeTabs(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14)
        }

        private fun showGameTabs(player: Player) {
            player.interfaceManager.restoreTabs()
        }

        private fun fadeTransition(player: Player, whileBlack: () -> Unit) {
            whileBlack()
            closeOverlay(player)
            openOverlay(player, Components.FADE_FROM_BLACK_170)
            queueScript(player, 3, QueueStrength.SOFT) {
                closeOverlay(player)
                unlock(player)
                return@queueScript stopExecuting(player)
            }
        }

    }

    override fun defineInterfaceListeners() {
        onOpen(BALLOON_FLIGHT_INTERFACE_470) { player, _ ->
            val destination = getFlightDestination(player)
            val screen = getAttribute(player, ATTRIBUTE_FLIGHT_SCREEN, 1)
            val startPosition = getScreenPosition(destination, screen)
            player.lock()
            openSingleTab(player, BALLOON_CONTROL_INTERFACE_471)
            BalloonFlightScreens.clear(player)
            drawFlightScreen(player, destination, screen)
            BalloonFlightScreens.drawBalloon(player, startPosition)
            openOverlay(player, 333)
            true
        }

        onClose(BALLOON_FLIGHT_INTERFACE_470) { player, _ ->
            BalloonFlightScreens.clear(player)
            clearFlightAttributes(player)
            closeTabInterface(player)
            showGameTabs(player)
            showMinimap(player)
            true
        }

        on(BALLOON_CONTROL_INTERFACE_471) { player, _, _, buttonId, _, _ ->
            handleControlButton(player, buttonId)
            true
        }
    }

}