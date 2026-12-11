package content.travel

import core.game.world.map.Location

/**
 * Flight route values used by the balloon flight minigame.
 * @author Edith
 */

object BalloonFlightRoutes {
    const val BUTTON_SANDBAG = 4
    const val BUTTON_RELAX = 5
    const val BUTTON_NORMAL_ROPE = 6
    const val BUTTON_BAIL = 8
    const val BUTTON_BURN_LOG = 9
    const val BUTTON_RED_ROPE = 10

    /** Balloon starting grid positions for each flight screen. */
    val TAVERLEY_START = BalloonGridPosition(8, 0)
    val TAVERLEY_SECOND = BalloonGridPosition(8, 1)
    val TAVERLEY_THIRD = BalloonGridPosition(5, 1)

    val CRAFTING_GUILD_START = BalloonGridPosition(5, 0)
    val CRAFTING_GUILD_SECOND = BalloonGridPosition(6, 1)
    val CRAFTING_GUILD_THIRD = BalloonGridPosition(6, 1)

    val VARROCK_START = BalloonGridPosition(7, 0)
    val VARROCK_SECOND = BalloonGridPosition(5, 1)
    val VARROCK_THIRD = BalloonGridPosition(5, 1)

    val CASTLE_WARS_START = BalloonGridPosition(8, 0)
    val CASTLE_WARS_SECOND = BalloonGridPosition(4, 1)
    val CASTLE_WARS_THIRD = BalloonGridPosition(6, 1)

    val GRAND_TREE_START = BalloonGridPosition(5, 0)
    val GRAND_TREE_SECOND = BalloonGridPosition(6, 1)
    val GRAND_TREE_THIRD = BalloonGridPosition(6, 1)

    /** Player landing locations. */
    val TAVERLEY_LANDING = Location.create(2941, 3420, 0)
    val CRAFTING_GUILD_LANDING = Location.create(2924, 3303, 0)
    val VARROCK_LANDING = Location.create(3298, 3481, 0)
    val CASTLE_WARS_LANDING = Location.create(2462, 3108, 0)
    val GRAND_TREE_LANDING = Location.create(2480, 3458, 0)

    private val taverleyRouteFirstScreen = listOf(
        BUTTON_SANDBAG, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX
    )

    private val taverleyRouteSecondScreen = listOf(
        BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX
    )

    private val taverleyRouteThirdScreen = listOf(
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_NORMAL_ROPE, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE
    )

    private val craftingGuildRouteFirstScreen = listOf(
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_BURN_LOG,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RED_ROPE, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RELAX
    )

    private val craftingGuildRouteSecondScreen = listOf(
        BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX
    )

    private val craftingGuildRouteThirdScreen = listOf(
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_SANDBAG, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE
    )

    private val varrockRouteFirstScreen = listOf(
        BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_NORMAL_ROPE, BUTTON_NORMAL_ROPE, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_NORMAL_ROPE, BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX
    )

    private val varrockRouteSecondScreen = listOf(
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_NORMAL_ROPE, BUTTON_NORMAL_ROPE,
        BUTTON_NORMAL_ROPE, BUTTON_NORMAL_ROPE, BUTTON_RELAX, BUTTON_RELAX, BUTTON_SANDBAG,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX
    )

    private val varrockRouteThirdScreen = listOf(
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_SANDBAG, BUTTON_RELAX,
        BUTTON_NORMAL_ROPE, BUTTON_NORMAL_ROPE, BUTTON_SANDBAG, BUTTON_RELAX, BUTTON_NORMAL_ROPE,
        BUTTON_NORMAL_ROPE, BUTTON_SANDBAG, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_RELAX,
        BUTTON_RED_ROPE, BUTTON_RELAX, BUTTON_NORMAL_ROPE
    )

    private val castleWarsRouteFirstScreen = listOf(
        BUTTON_SANDBAG, BUTTON_SANDBAG, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_BURN_LOG,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX
    )

    private val castleWarsRouteSecondScreen = listOf(
        BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_NORMAL_ROPE,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_SANDBAG, BUTTON_RELAX, BUTTON_NORMAL_ROPE,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_RELAX
    )

    private val castleWarsRouteThirdScreen = listOf(
        BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_RED_ROPE, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_SANDBAG, BUTTON_RED_ROPE,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE
    )

    private val grandTreeRouteFirstScreen = listOf(
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX
    )

    private val grandTreeRouteSecondScreen = listOf(
        BUTTON_BURN_LOG, BUTTON_NORMAL_ROPE, BUTTON_BURN_LOG, BUTTON_NORMAL_ROPE, BUTTON_BURN_LOG,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_BURN_LOG, BUTTON_NORMAL_ROPE, BUTTON_RELAX,
        BUTTON_SANDBAG, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_RELAX,
        BUTTON_NORMAL_ROPE, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX
    )

    private val grandTreeRouteThirdScreen = listOf(
        BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_NORMAL_ROPE, BUTTON_BURN_LOG, BUTTON_RELAX, BUTTON_RELAX, BUTTON_RELAX,
        BUTTON_RELAX, BUTTON_RELAX, BUTTON_RED_ROPE, BUTTON_RELAX, BUTTON_RED_ROPE,
        BUTTON_NORMAL_ROPE, BUTTON_RELAX, BUTTON_RELAX, BUTTON_NORMAL_ROPE
    )

    /** Gets the matching button sequence for the selected route and current flight screen. */
    fun getSequence(destination: BalloonTravelLocation, screen: Int): List<Int> {
        return when (destination) {
            BalloonTravelLocation.TAVERLEY -> getTaverleySequence(screen)
            BalloonTravelLocation.CRAFTING_GUILD -> getCraftingGuildSequence(screen)
            BalloonTravelLocation.VARROCK -> getVarrockSequence(screen)
            BalloonTravelLocation.CASTLE_WARS -> getCastleWarsSequence(screen)
            BalloonTravelLocation.GRAND_TREE -> getGrandTreeSequence(screen)
            else -> emptyList()
        }
    }

    /** Gets the starting grid position for the balloon models on the first screen of a route. */
    fun getStartPosition(destination: BalloonTravelLocation): BalloonGridPosition {
        return when (destination) {
            BalloonTravelLocation.TAVERLEY -> TAVERLEY_START
            BalloonTravelLocation.CRAFTING_GUILD -> CRAFTING_GUILD_START
            BalloonTravelLocation.VARROCK -> VARROCK_START
            BalloonTravelLocation.CASTLE_WARS -> CASTLE_WARS_START
            BalloonTravelLocation.GRAND_TREE -> GRAND_TREE_START
            else -> TAVERLEY_START
        }
    }

    private fun getTaverleySequence(screen: Int): List<Int> {
        return when (screen) {
            1 -> taverleyRouteFirstScreen
            2 -> taverleyRouteSecondScreen
            3 -> taverleyRouteThirdScreen
            else -> emptyList()
        }
    }

    private fun getCraftingGuildSequence(screen: Int): List<Int> {
        return when (screen) {
            1 -> craftingGuildRouteFirstScreen
            2 -> craftingGuildRouteSecondScreen
            3 -> craftingGuildRouteThirdScreen
            else -> emptyList()
        }
    }

    private fun getVarrockSequence(screen: Int): List<Int> {
        return when (screen) {
            1 -> varrockRouteFirstScreen
            2 -> varrockRouteSecondScreen
            3 -> varrockRouteThirdScreen
            else -> emptyList()
        }
    }

    private fun getCastleWarsSequence(screen: Int): List<Int> {
        return when (screen) {
            1 -> castleWarsRouteFirstScreen
            2 -> castleWarsRouteSecondScreen
            3 -> castleWarsRouteThirdScreen
            else -> emptyList()
        }
    }

    private fun getGrandTreeSequence(screen: Int): List<Int> {
        return when (screen) {
            1 -> grandTreeRouteFirstScreen
            2 -> grandTreeRouteSecondScreen
            3 -> grandTreeRouteThirdScreen
            else -> emptyList()
        }
    }

}