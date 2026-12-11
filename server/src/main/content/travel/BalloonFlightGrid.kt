package content.travel

/** Row and column within the balloon interface grid, starting from the top-left. */
data class BalloonGridPosition(val row: Int, val column: Int)

/**
 * Defines the interface grid and collision points for the balloon minigame.
 * @author Edith
 */
object BalloonFlightGrid {
    private const val GRID_ROWS = 13
    private const val GRID_COLUMNS = 20
    private const val TOP_LEFT_GRID_CHILD = 258
    private val FLIGHT_AREA_ROWS = 2..9

    const val SCREEN_ONE = 1
    const val SCREEN_TWO = 2
    const val SCREEN_THREE = 3

    private val childGrid = Array(GRID_ROWS) { row ->
        IntArray(GRID_COLUMNS) { column -> TOP_LEFT_GRID_CHILD - row * GRID_COLUMNS + column }
    }.apply {
        // Children 98 and 99 are reversed in interface 470.
        this[8][0] = 99
        this[8][1] = 98
    }

    /** Interface model children that cause a collision on each flight screen. */
    private val collisionGrids = mapOf(
        BalloonTravelLocation.TAVERLEY to mapOf(
            SCREEN_ONE to setOf(
                78, 82, 83, 84, 85, 86, 87, 88, 89, 91,
                92, 102, 103, 104, 105, 106, 107, 108, 109, 123,
                124, 125, 127, 128, 145, 148, 155, 156, 172, 173,
                174, 175, 177, 209, 210, 211, 212, 213, 227, 228,
                229, 230
            ),
            SCREEN_TWO to setOf(
                83, 84, 90, 91, 92, 93, 94, 95, 96, 97,
                103, 111, 112, 113, 114, 115, 116, 117, 123, 133,
                134, 135, 136, 137, 154, 155, 156, 157, 158, 161,
                179, 180, 181, 185, 186, 187, 188, 201, 202, 203,
                204, 219
            ),
            SCREEN_THREE to setOf(
                78, 79, 80, 81, 82, 83, 84, 85, 86, 92,
                93, 97, 98, 99, 100, 101, 102, 103, 106, 113,
                118, 119, 120, 121, 126, 138, 146, 151, 168, 169,
                170, 171, 174, 175, 176, 191, 192, 207, 208, 212,
                213, 214, 215
            )
        ),
        BalloonTravelLocation.CRAFTING_GUILD to mapOf(
            SCREEN_ONE to setOf(
                78, 79, 80, 81, 82, 83, 84, 88, 89, 90,
                91, 93, 96, 97, 98, 99, 100, 102, 103, 104,
                108, 109, 110, 111, 113, 116, 117, 118, 119, 122,
                124, 128, 129, 130, 131, 133, 137, 138, 148, 151,
                162, 163, 164, 171, 175, 183, 192, 193, 194, 206,
                220, 221, 233, 234, 235
            ),
            SCREEN_TWO to setOf(
                78, 79, 83, 84, 87, 89, 92, 96, 97, 98,
                99, 103, 104, 107, 109, 112, 119, 124, 127, 132,
                161, 168, 169, 170, 171, 187, 188, 193, 194, 195,
                200, 201, 202, 205, 206, 207, 216, 217
            ),
            SCREEN_THREE to setOf(
                78, 79, 80, 83, 84, 85, 86, 87, 88, 89,
                90, 97, 100, 103, 104, 105, 107, 108, 110, 120,
                123, 130, 143, 163, 166, 167, 168, 173, 174, 175,
                198, 199, 209, 210, 211, 212, 222, 223, 224, 228,
                229, 230
            )
        ),
        BalloonTravelLocation.VARROCK to mapOf(
            SCREEN_ONE to setOf(
                78, 79, 80, 83, 86, 87, 88, 89, 90, 91,
                93, 94, 95, 97, 99, 100, 107, 108, 109, 110,
                111, 113, 114, 115, 117, 120, 122, 127, 129, 131,
                135, 137, 144, 145, 146, 157, 161, 163, 170, 174,
                188, 189, 190, 193, 194, 195, 198, 199, 200, 206,
                207, 208, 216, 232
            ),
            SCREEN_TWO to setOf(
                79, 81, 82, 83, 85, 86, 87, 88, 89, 93,
                94, 95, 97, 98, 101, 102, 103, 105, 106, 107,
                108, 109, 113, 114, 115, 117, 119, 122, 125, 126,
                127, 128, 129, 134, 135, 137, 139, 145, 146, 147,
                148, 149, 154, 166, 167, 168, 171, 172, 173, 187,
                190, 192, 200, 201, 202, 209, 214, 215, 216, 217,
                218, 224, 225, 226, 236
            ),
            SCREEN_THREE to setOf(
                79, 80, 81, 83, 84, 85, 86, 87, 88, 89,
                90, 91, 92, 93, 94, 97, 98, 100, 101, 103,
                104, 105, 106, 107, 108, 109, 110, 111, 112, 113,
                114, 119, 120, 123, 124, 125, 126, 127, 128, 129,
                130, 131, 132, 133, 134, 141, 143, 144, 145, 146,
                147, 148, 149, 150, 151, 152, 153, 154, 163, 164,
                167, 168, 171, 172, 183, 184, 187, 188, 191, 192,
                198, 199, 201, 202, 225, 230
            )
        ),
        BalloonTravelLocation.CASTLE_WARS to mapOf(
            SCREEN_ONE to setOf(
                78, 80, 83, 84, 85, 92, 93, 97, 100, 105,
                112, 120, 130, 136, 140, 147, 164, 165, 166, 169,
                170, 175, 176, 177, 181, 182, 183, 193, 207, 212,
                213, 214, 227, 228, 229
            ),
            SCREEN_TWO to setOf(
                79, 85, 86, 87, 88, 89, 90, 91, 92, 93,
                95, 96, 107, 108, 109, 110, 111, 112, 113, 115,
                116, 118, 129, 130, 131, 132, 133, 135, 136, 140,
                141, 142, 152, 153, 156, 158, 159, 173, 180, 181,
                189, 190, 191, 197, 203, 204, 205, 215, 216, 217,
                228, 229, 230, 231
            ),
            SCREEN_THREE to setOf(
                78, 80, 83, 84, 85, 86, 87, 92, 93, 97,
                99, 100, 103, 104, 105, 106, 107, 112, 113, 118,
                120, 123, 124, 125, 126, 127, 133, 138, 140, 147,
                153, 170, 171, 172, 179, 183, 184, 185, 186, 198,
                199, 208, 209, 210, 211, 215, 216, 217, 222, 223
            )
        ),
        BalloonTravelLocation.GRAND_TREE to mapOf(
            SCREEN_ONE to setOf(
                78, 79, 80, 81, 84, 85, 89, 90, 93, 94,
                97, 98, 99, 100, 104, 110, 118, 119, 130, 138,
                144, 186, 187, 188, 191, 192, 193, 194, 195, 201,
                202, 203, 214, 229, 230, 231, 232, 237
            ),
            SCREEN_TWO to setOf(
                79, 80, 81, 82, 83, 84, 87, 88, 89, 90,
                91, 92, 94, 95, 96, 97, 100, 101, 102, 103,
                104, 107, 108, 109, 110, 111, 112, 114, 115, 116,
                117, 120, 122, 124, 127, 128, 129, 130, 132, 134,
                135, 140, 142, 144, 147, 149, 150, 152, 154, 167,
                172, 181, 183, 191, 192, 196, 197, 200, 201, 203,
                204, 205, 208, 209, 214, 215, 216, 217, 219, 220,
                224, 228
            ),
            SCREEN_THREE to setOf(
                78, 79, 80, 81, 82, 83, 84, 85, 86, 87,
                88, 89, 90, 91, 92, 97, 98, 99, 100, 101,
                102, 103, 104, 105, 106, 107, 108, 109, 110, 111,
                112, 120, 121, 122, 123, 124, 125, 126, 127, 128,
                129, 130, 131, 132, 140, 141, 142, 143, 144, 145,
                146, 147, 148, 149, 150, 151, 161, 162, 163, 164,
                165, 166, 167, 168, 169, 170, 174, 175, 178, 182,
                183, 187, 188, 189, 198, 199, 200, 212, 213, 214,
                225
            )
        )
    )

    /** Grid columns for crashing over ocean. */
    private val oceanColumns = mapOf(
        BalloonTravelLocation.TAVERLEY to mapOf(
            SCREEN_ONE to 17..19,
            SCREEN_TWO to 0..7
        ),
        BalloonTravelLocation.CRAFTING_GUILD to mapOf(
            SCREEN_TWO to 4..19,
            SCREEN_THREE to 0..2
        ),
        BalloonTravelLocation.VARROCK to mapOf(
            SCREEN_ONE to 2..6
        ),
        BalloonTravelLocation.CASTLE_WARS to mapOf(
            SCREEN_ONE to 4..19,
            SCREEN_TWO to 0..5
        ),
        BalloonTravelLocation.GRAND_TREE to mapOf(
            SCREEN_ONE to 4..19
        )
    )

    /** Checks whether balloon position is above the ocean. */
    fun isOverOcean(destination: BalloonTravelLocation, screen: Int, position: BalloonGridPosition): Boolean {
        return oceanColumns[destination]?.get(screen)?.contains(position.column) == true
    }

    /** Gets the interface child occupied by a grid position. */
    fun getGridChild(position: BalloonGridPosition): Int? {
        if (position.row !in childGrid.indices) {
            return null
        }
        if (position.column !in childGrid[position.row].indices) {
            return null
        }
        return childGrid[position.row][position.column]
    }

    /** Checks whether a grid position is inside the flight area. */
    fun isInFlightArea(position: BalloonGridPosition): Boolean {
        return position.row in FLIGHT_AREA_ROWS && position.column in 0 until GRID_COLUMNS
    }

    /** Checks whether either part of the balloon collides with the flight boundary or a model. */
    fun willBalloonCollide(destination: BalloonTravelLocation, screen: Int, position: BalloonGridPosition): Boolean {
        val topPosition = position.copy(row = position.row - 1)

        if (position.column == GRID_COLUMNS) {
            return topPosition.row !in FLIGHT_AREA_ROWS || position.row !in FLIGHT_AREA_ROWS
        }

        if (!isInFlightArea(topPosition) || !isInFlightArea(position)) {
            return true
        }

        val collisionChildren = collisionGrids[destination]?.get(screen) ?: return true
        val topChild = getGridChild(topPosition) ?: return true
        val bottomChild = getGridChild(position) ?: return true
        return topChild in collisionChildren || bottomChild in collisionChildren
    }
}