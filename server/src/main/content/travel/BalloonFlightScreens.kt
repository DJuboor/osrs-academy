package content.travel

import core.api.sendAnimationOnInterface
import core.game.node.entity.player.Player

/**
 * Draws the scenery and balloon models for the balloon flight minigame interface.
 * @author Edith
 */

object BalloonFlightScreens {
    private const val BALLOON_FLIGHT_INTERFACE_470 = 470

    private const val MODEL_WHITE_BIRD_19779 = 19779
    private const val MODEL_BROWN_BIRD_19780 = 19780
    private const val ANIMATION_BIRD_341 = 341
    private const val MODEL_CLOUD_ANOMALY_19781 = 19781
    private const val ANIMATION_CLOUD_ANOMALY_5141 = 5141
    private const val MODEL_BALLOON_TOP_19517 = 19517
    private const val MODEL_BALLOON_BOTTOM_19518 = 19518

    /** Clears all model child slots used by the flight interface. */
    fun clear(player: Player) {
        for (child in 78..237) {
            player.packetDispatch.sendModelOnInterface(-1, BALLOON_FLIGHT_INTERFACE_470, child, 0)
        }
    }

    /** Draws the scenery for the selected route and screen. */
    fun draw(player: Player, destination: BalloonTravelLocation, screen: Int) {
        when (destination) {
            BalloonTravelLocation.TAVERLEY -> drawTaverleyScreen(player, screen)
            BalloonTravelLocation.CRAFTING_GUILD -> drawCraftingGuildScreen(player, screen)
            BalloonTravelLocation.VARROCK -> drawVarrockScreen(player, screen)
            BalloonTravelLocation.CASTLE_WARS -> drawCastleWarsScreen(player, screen)
            BalloonTravelLocation.GRAND_TREE -> drawGrandTreeScreen(player, screen)
            else -> {}
        }
    }

    /** Draws the top and bottom balloon models at the given grid position. */
    fun drawBalloon(player: Player, position: BalloonGridPosition) {
        val (topChild, bottomChild) = getBalloonChildren(position) ?: return
        player.packetDispatch.sendModelOnInterface(MODEL_BALLOON_TOP_19517, BALLOON_FLIGHT_INTERFACE_470, topChild, 2576)
        resetModelAngle(player, topChild)
        player.packetDispatch.sendModelOnInterface(MODEL_BALLOON_BOTTOM_19518, BALLOON_FLIGHT_INTERFACE_470, bottomChild, 2576)
        resetModelAngle(player, bottomChild)
    }

    /** Clears the top and bottom balloon models at the given grid position. */
    fun clearBalloon(player: Player, position: BalloonGridPosition) {
        val (topChild, bottomChild) = getBalloonChildren(position) ?: return
        player.packetDispatch.sendModelOnInterface(-1, BALLOON_FLIGHT_INTERFACE_470, topChild, 0)
        player.packetDispatch.sendModelOnInterface(-1, BALLOON_FLIGHT_INTERFACE_470, bottomChild, 0)
    }

    /** Gets the top and bottom interface children for a balloon grid position. */
    private fun getBalloonChildren(position: BalloonGridPosition): Pair<Int, Int>? {
        val topPosition = position.copy(row = position.row - 1)
        val topChild = BalloonFlightGrid.getGridChild(topPosition) ?: return null
        val bottomChild = BalloonFlightGrid.getGridChild(position) ?: return null
        return topChild to bottomChild
    }

    private fun resetModelAngle(player: Player, child: Int) {
        player.packetDispatch.sendAngleOnInterface(BALLOON_FLIGHT_INTERFACE_470, child, 2576, 0, 0)
    }

    private fun drawModels(player: Player, model: Int, vararg children: Int) {
        for (child in children) {
            player.packetDispatch.sendModelOnInterface(model, BALLOON_FLIGHT_INTERFACE_470, child, 2576)
            resetModelAngle(player, child)
        }
    }

    private fun drawAnimatedModels(
        player: Player,
        model: Int,
        animation: Int,
        zoom: Int,
        pitch: Int,
        yaw: Int,
        vararg children: Int
    ) {
        for (child in children) {
            player.packetDispatch.sendModelOnInterface(model, BALLOON_FLIGHT_INTERFACE_470, child, zoom)
            player.packetDispatch.sendAngleOnInterface(BALLOON_FLIGHT_INTERFACE_470, child, zoom, pitch, yaw)
            sendAnimationOnInterface(player, animation, BALLOON_FLIGHT_INTERFACE_470, child)
        }
    }

    private fun drawTaverleyScreen(player: Player, screen: Int) {
        when (screen) {
            1 -> drawTaverleyScreenOne(player)
            2 -> drawTaverleyScreenTwo(player)
            3 -> drawTaverleyScreenThree(player)
        }
    }

    private fun drawTaverleyScreenOne(player: Player) {
        // Ground
        drawModels(player, 19558, 40)
        drawModels(player, 19559, 45)
        drawModels(player, 19560, 50)
        drawModels(player, 19561, 55)

        // Trees
        drawModels(player, 19580, 123)
        drawModels(player, 19578, 124)
        drawModels(player, 19582, 125)
        drawModels(player, 19579, 103)
        drawModels(player, 19576, 104)
        drawModels(player, 19581, 105)
        drawModels(player, 19575, 83)
        drawModels(player, 19574, 84)
        drawModels(player, 19577, 85)
        drawModels(player, 19521, 102, 107, 106, 109)
        drawModels(player, 19519, 82, 87, 86, 89)
        drawModels(player, 19522, 91, 92)
        drawModels(player, 19570, 127, 128)
        drawModels(player, 19569, 107, 108)
        drawModels(player, 19568, 87, 88)

        // Clouds
        drawModels(player, 19525, 155, 210, 227, 172)
        drawModels(player, 19524, 211, 212, 228, 173)
        drawModels(player, 19526, 156, 213, 229, 174)

        // Launch base
        drawModels(player, 19572, 78)

        // Birds
        drawAnimatedModels(player, MODEL_BROWN_BIRD_19780, ANIMATION_BIRD_341, 2567, 100, 300, 145, 148, 177, 209)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 175, 230)
    }

    private fun drawTaverleyScreenTwo(player: Player) {
        // Ground
        drawModels(player, 19562, 40)
        drawModels(player, 19563, 45)
        drawModels(player, 19564, 50)
        drawModels(player, 19565, 55)

        // Clouds
        drawModels(player, 19526, 158)

        // Palm tree
        drawModels(player, 19551, 83)
        drawModels(player, 19553, 84)
        drawModels(player, 19552, 103)
        drawModels(player, 19527, 123)

        // Rock
        drawModels(player, 19616, 90)

        // Trees
        drawModels(player, 19530, 111, 112)
        drawModels(player, 19523, 91, 92)
        drawModels(player, 19570, 133)
        drawModels(player, 19569, 113)
        drawModels(player, 19568, 93)

        // Building
        drawModels(player, 19534, 154)
        drawModels(player, 19533, 134)
        drawModels(player, 19532, 114)
        drawModels(player, 19531, 94)
        drawModels(player, 19544, 155)
        drawModels(player, 19543, 135)
        drawModels(player, 19542, 115)
        drawModels(player, 19541, 95)
        drawModels(player, 19545, 156)
        drawModels(player, 19546, 136)
        drawModels(player, 19540, 116)
        drawModels(player, 19539, 96)
        drawModels(player, 19550, 157)
        drawModels(player, 19549, 137)
        drawModels(player, 19548, 117)
        drawModels(player, 19547, 97)

        // Clouds
        drawModels(player, 19525, 180, 201, 186)
        drawModels(player, 19524, 202, 187)
        drawModels(player, 19526, 181, 203, 188)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 161, 179, 185, 204, 219)
    }

    private fun drawTaverleyScreenThree(player: Player) {
        // Ground
        drawModels(player, 19566, 40)
        drawModels(player, 19554, 45)
        drawModels(player, 19555, 50)
        drawModels(player, 19556, 55)

        // Building
        drawModels(player, 19538, 138)
        drawModels(player, 19537, 118)
        drawModels(player, 19536, 99)
        drawModels(player, 19535, 78)

        // Trees
        drawModels(player, 19580, 119)
        drawModels(player, 19578, 120)
        drawModels(player, 19582, 121)
        drawModels(player, 19579, 98)
        drawModels(player, 19576, 100)
        drawModels(player, 19581, 101)
        drawModels(player, 19575, 79)
        drawModels(player, 19574, 80)
        drawModels(player, 19577, 81)
        drawModels(player, 19521, 102, 103, 113)
        drawModels(player, 19519, 82, 83, 93)
        drawModels(player, 19522, 84, 85, 92)
        drawModels(player, 19570, 126)
        drawModels(player, 19569, 106)
        drawModels(player, 19568, 86)

        // Landing base
        drawModels(player, 19567, 97)

        // Clouds
        drawModels(player, 19525, 168, 174, 212)
        drawModels(player, 19524, 169, 170, 175, 213)
        drawModels(player, 19526, 171, 176, 214)

        // Birds
        drawAnimatedModels(player, MODEL_BROWN_BIRD_19780, ANIMATION_BIRD_341, 2567, 100, 300, 146, 151, 192, 207, 208, 215)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 191)
    }

    private fun drawCraftingGuildScreen(player: Player, screen: Int) {
        when (screen) {
            1 -> drawCraftingGuildScreenOne(player)
            2 -> drawCraftingGuildScreenTwo(player)
            3 -> drawCraftingGuildScreenThree(player)
        }
    }

    private fun drawCraftingGuildScreenOne(player: Player) {
        // Ground
        drawModels(player, 19558, 40)
        drawModels(player, 19559, 45)
        drawModels(player, 19604, 50)
        drawModels(player, 19605, 55)

        // Launch base
        drawModels(player, 19572, 138)

        // Mountain
        drawModels(player, 19607, 118)
        drawModels(player, 19611, 119)
        drawModels(player, 19608, 98, 99)
        drawModels(player, 19612, 100)
        drawModels(player, 19609, 78, 79, 80)
        drawModels(player, 19613, 81)

        // Trees
        drawModels(player, 19570, 122, 124, 133, 137)
        drawModels(player, 19569, 102, 104, 113, 117)
        drawModels(player, 19568, 82, 84, 93, 97)
        drawModels(player, 19521, 103, 116)
        drawModels(player, 19519, 83, 96)

        // Building
        drawModels(player, 19618, 128)
        drawModels(player, 19633, 108)
        drawModels(player, 19630, 88)
        drawModels(player, 19619, 129)
        drawModels(player, 19603, 109)
        drawModels(player, 19602, 89)
        drawModels(player, 19620, 130)
        drawModels(player, 19629, 110)
        drawModels(player, 19628, 90)
        drawModels(player, 19621, 131)
        drawModels(player, 19632, 111)
        drawModels(player, 19631, 91)

        // Birds
        drawAnimatedModels(player, MODEL_BROWN_BIRD_19780, ANIMATION_BIRD_341, 2567, 100, 300, 220, 221, 206, 175, 151, 171, 148)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 183)

        // Clouds
        drawModels(player, 19525, 162, 192, 233)
        drawModels(player, 19524, 163, 193, 234)
        drawModels(player, 19526, 164, 194, 235)
    }

    private fun drawCraftingGuildScreenTwo(player: Player) {
        // Ground
        drawModels(player, 19606, 40)
        drawModels(player, 19561, 45)
        drawModels(player, 19562, 50, 55)

        // Clouds
        drawModels(player, 19525, 168, 200, 193, 205)
        drawModels(player, 19524, 169, 201, 206, 194)
        drawModels(player, 19526, 170, 202, 207, 195)

        // Trees
        drawModels(player, 19521, 99)
        drawModels(player, 19519, 78)
        drawModels(player, 19570, 119)
        drawModels(player, 19569, 98)
        drawModels(player, 19568, 79)

        // Ship
        drawModels(player, 19625, 103)
        drawModels(player, 19623, 83)
        drawModels(player, 19626, 124)
        drawModels(player, 19627, 104)
        drawModels(player, 19624, 84)

        // Rocks
        drawModels(player, 19617, 107, 109, 112)
        drawModels(player, 19615, 87, 89, 92)
        drawModels(player, 19616, 96)

        // Shark
        drawModels(player, 19717, 97)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 161, 187, 216, 217, 171)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 127, 132, 188)
    }

    private fun drawCraftingGuildScreenThree(player: Player) {
        // Ground
        drawModels(player, 19595, 40)
        drawModels(player, 19596, 45)
        drawModels(player, 19597, 50)
        drawModels(player, 19598, 55)

        // Landing base
        drawModels(player, 19567, 97)

        // Rocks
        drawModels(player, 19616, 79, 84)
        drawModels(player, 19617, 100)
        drawModels(player, 19615, 80)

        // Shark
        drawModels(player, 19717, 78)

        // Trees
        drawModels(player, 19601, 123, 130)
        drawModels(player, 19600, 103, 110)
        drawModels(player, 19599, 83, 90)
        drawModels(player, 19521, 105, 107, 108)
        drawModels(player, 19519, 85, 87, 88)
        drawModels(player, 19522, 86)
        drawModels(player, 19622, 89)

        // Clouds
        drawModels(player, 19526, 198, 224, 168, 175, 230, 212)
        drawModels(player, 19525, 222, 166, 173, 228, 210)
        drawModels(player, 19524, 223, 167, 174, 229, 211)

        // Birds
        drawAnimatedModels(player, MODEL_BROWN_BIRD_19780, ANIMATION_BIRD_341, 2567, 100, 300, 199, 120, 163, 209)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 143, 104)
    }

    private fun drawVarrockScreen(player: Player, screen: Int) {
        when (screen) {
            1 -> drawVarrockScreenOne(player)
            2 -> drawVarrockScreenTwo(player)
            3 -> drawVarrockScreenThree(player)
        }
    }

    private fun drawVarrockScreenOne(player: Player) {
        // Ground
        drawModels(player, 19731, 40)
        drawModels(player, 19735, 45)
        drawModels(player, 19736, 50)
        drawModels(player, 19737, 55)

        // Launch base
        drawModels(player, 19572, 99)

        // Hill
        drawModels(player, 19607, 78)
        drawModels(player, 19611, 79)

        // Trees
        drawModels(player, 19570, 120, 135, 137)
        drawModels(player, 19569, 100, 115, 117)
        drawModels(player, 19568, 80, 95, 97)
        drawModels(player, 19616, 83, 86)
        drawModels(player, 19529, 127, 129, 131)
        drawModels(player, 19528, 107, 109, 111)
        drawModels(player, 19523, 87, 88, 89, 90, 91)
        drawModels(player, 19530, 108, 110)
        drawModels(player, 19521, 113, 114)
        drawModels(player, 19519, 93, 94)

        // Clouds
        drawModels(player, 19525, 198, 144, 206, 188, 193)
        drawModels(player, 19524, 199, 145, 207, 189, 194)
        drawModels(player, 19526, 200, 146, 208, 190, 195)

        // Birds
        drawAnimatedModels(
            player,
            MODEL_WHITE_BIRD_19779,
            ANIMATION_BIRD_341,
            2567,
            100,
            300,
            122,
            161,
            163,
            170,
            174,
            157,
            216,
            232
        )
    }

    private fun drawVarrockScreenTwo(player: Player) {
        // Ground
        drawModels(player, 19738, 40)
        drawModels(player, 19739, 45)
        drawModels(player, 19740, 50)
        drawModels(player, 19741, 55)

        // Birds
        drawAnimatedModels(player, MODEL_BROWN_BIRD_19780, ANIMATION_BIRD_341, 2567, 100, 300, 139, 218, 214, 209, 190, 214, 154)

        // Trees
        drawModels(player, 19570, 119, 122, 134, 135, 137)
        drawModels(player, 19569, 98, 102, 114, 115, 117)
        drawModels(player, 19568, 79, 82, 94, 95, 97)
        drawModels(player, 19521, 101, 103, 113)
        drawModels(player, 19519, 81, 83, 93)

        // Clouds
        drawModels(player, 19525, 200, 224, 171, 215)
        drawModels(player, 19524, 201, 225, 172, 216)
        drawModels(player, 19526, 202, 226, 173, 217)

        // Building
        drawModels(player, 19753, 85)
        drawModels(player, 19744, 105, 125)
        drawModels(player, 19749, 145)
        drawModels(player, 19760, 86, 88)
        drawModels(player, 19763, 106)
        drawModels(player, 19745, 126, 128)
        drawModels(player, 19750, 146)
        drawModels(player, 19755, 166)
        drawModels(player, 19759, 87)
        drawModels(player, 19764, 107)
        drawModels(player, 19746, 127)
        drawModels(player, 19751, 147)
        drawModels(player, 19756, 167)
        drawModels(player, 19765, 108)
        drawModels(player, 19752, 148)
        drawModels(player, 19757, 168)
        drawModels(player, 19761, 89)
        drawModels(player, 19743, 109, 129)
        drawModels(player, 19754, 149)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 187, 192, 236)
    }

    private fun drawVarrockScreenThree(player: Player) {
        // Ground
        drawModels(player, 19742, 40)
        drawModels(player, 19732, 45)
        drawModels(player, 19733, 50)
        drawModels(player, 19734, 55)

        // Trees
        drawModels(player, 19570, 119, 120)
        drawModels(player, 19569, 98, 100)
        drawModels(player, 19568, 79, 80)
        drawModels(player, 19521, 101)
        drawModels(player, 19519, 81)

        // Birds
        drawAnimatedModels(player, MODEL_BROWN_BIRD_19780, ANIMATION_BIRD_341, 2567, 100, 300, 141, 199, 225, 230)

        // Clouds
        drawModels(player, 19526, 198, 202)
        drawModels(player, 19525, 201)

        // Building
        drawModels(player, 19729, 83, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 94)
        drawModels(player, 19729, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114)
        drawModels(player, 19729, 123, 124, 126, 127, 129, 130, 132, 133, 134)
        drawModels(player, 19730, 125, 128, 131)
        drawModels(player, 19724, 143, 144, 145, 146, 147, 148, 149, 150, 151, 152, 153, 154)
        drawModels(player, 19725, 163, 167, 171)
        drawModels(player, 19726, 164, 168, 172)
        drawModels(player, 19727, 183, 187, 191)
        drawModels(player, 19728, 184, 188, 192)

        // Landing base
        drawModels(player, 19567, 97)
    }

    private fun drawCastleWarsScreen(player: Player, screen: Int) {
        when (screen) {
            1 -> drawCastleWarsScreenOne(player)
            2 -> drawCastleWarsScreenTwo(player)
            3 -> drawCastleWarsScreenThree(player)
        }
    }

    private fun drawCastleWarsScreenOne(player: Player) {
        // Ground
        drawModels(player, 19583, 40)
        drawModels(player, 19588, 45, 50)
        drawModels(player, 19589, 55)

        // Launch base
        drawModels(player, 19572, 78)

        // Trees
        drawModels(player, 19570, 120)
        drawModels(player, 19569, 100)
        drawModels(player, 19568, 80)

        // Rocks
        drawModels(player, 19616, 83, 84, 93)
        drawModels(player, 19615, 85, 92)
        drawModels(player, 19617, 105, 112)

        // Shark
        drawModels(player, 19717, 97)

        // Clouds
        drawModels(player, 19525, 227, 181, 164, 169, 212, 175)
        drawModels(player, 19524, 228, 182, 165, 213, 176)
        drawModels(player, 19526, 229, 183, 166, 170, 214, 177)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 140, 147, 207, 130, 193, 136)
    }

    private fun drawCastleWarsScreenTwo(player: Player) {
        // Ground
        drawModels(player, 19590, 40)
        drawModels(player, 19591, 45)
        drawModels(player, 19592, 50)
        drawModels(player, 19593, 55)

        // Trees
        drawModels(player, 19568, 95)
        drawModels(player, 19569, 115)
        drawModels(player, 19570, 135)
        drawModels(player, 19519, 87, 88)
        drawModels(player, 19521, 107, 108)
        drawModels(player, 19575, 89)
        drawModels(player, 19574, 90)
        drawModels(player, 19577, 91)
        drawModels(player, 19579, 109)
        drawModels(player, 19576, 110)
        drawModels(player, 19581, 111)
        drawModels(player, 19580, 129)
        drawModels(player, 19578, 130)
        drawModels(player, 19582, 131)
        drawModels(player, 19599, 92, 96)
        drawModels(player, 19600, 112, 116)
        drawModels(player, 19601, 132, 136)
        drawModels(player, 19639, 93)
        drawModels(player, 19640, 113)
        drawModels(player, 19641, 133)
        drawModels(player, 19642, 153)
        drawModels(player, 19643, 173)

        // Rocks
        drawModels(player, 19616, 85, 86)

        // Shark
        drawModels(player, 19717, 79)

        // Clouds
        drawModels(player, 19525, 140, 180, 189, 203, 215, 228)
        drawModels(player, 19524, 141, 158, 190, 204, 216, 229, 230)
        drawModels(player, 19526, 142, 159, 181, 191, 205, 217, 231)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 152, 156)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 118, 197)
    }

    private fun drawCastleWarsScreenThree(player: Player) {
        // Ground
        drawModels(player, 19594, 40)
        drawModels(player, 19584, 45)
        drawModels(player, 19585, 50)
        drawModels(player, 19586, 55)

        // Landing base
        drawModels(player, 19567, 97)

        // Trees
        drawModels(player, 19599, 78, 86, 87)
        drawModels(player, 19600, 99, 106, 107)
        drawModels(player, 19601, 118, 126, 127)
        drawModels(player, 19568, 80, 93)
        drawModels(player, 19569, 100, 113)
        drawModels(player, 19570, 120, 133)
        drawModels(player, 19575, 83)
        drawModels(player, 19574, 84)
        drawModels(player, 19577, 85)
        drawModels(player, 19579, 103)
        drawModels(player, 19576, 104)
        drawModels(player, 19581, 105)
        drawModels(player, 19580, 123)
        drawModels(player, 19578, 124)
        drawModels(player, 19582, 125)
        drawModels(player, 19519, 92)
        drawModels(player, 19521, 112)

        // Clouds
        drawModels(player, 19525, 170, 183, 208, 215, 222)
        drawModels(player, 19524, 171, 184, 185, 198, 209, 210, 216)
        drawModels(player, 19526, 172, 186, 199, 211, 217, 223)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 140, 153, 179)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 138, 147)
    }

    private fun drawGrandTreeScreen(player: Player, screen: Int) {
        when (screen) {
            1 -> drawGrandTreeScreenOne(player)
            2 -> drawGrandTreeScreenTwo(player)
            3 -> drawGrandTreeScreenThree(player)
        }
    }

    private fun drawGrandTreeScreenOne(player: Player) {
        // Ground
        drawModels(player, 19560, 40)
        drawModels(player, 19561, 45)
        drawModels(player, 19562, 50, 55)

        // Launch base
        drawModels(player, 19572, 138)

        // Mountain
        drawModels(player, 19607, 118)
        drawModels(player, 19611, 119)
        drawModels(player, 19608, 98, 99)
        drawModels(player, 19612, 100)
        drawModels(player, 19609, 78, 79, 80)
        drawModels(player, 19613, 81)

        // Rocks
        drawModels(player, 19616, 93, 97)
        drawModels(player, 19615, 84, 90)
        drawModels(player, 19617, 104, 110)
        drawModels(player, 19622, 89)

        // Shark
        drawModels(player, 19717, 85, 94)

        // Clouds
        drawModels(player, 19525, 186, 192, 201, 230)
        drawModels(player, 19524, 187, 193, 194, 202, 231)
        drawModels(player, 19526, 188, 195, 203, 232)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 191, 229, 237, 144, 130)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 214)
    }

    private fun drawGrandTreeScreenTwo(player: Player) {
        // Ground
        drawModels(player, 19634, 40)
        drawModels(player, 19636, 45)
        drawModels(player, 19637, 50)
        drawModels(player, 19638, 55)

        // Trees
        drawModels(player, 19522, 79)
        drawModels(player, 19639, 80, 82, 84, 87, 92)
        drawModels(player, 19640, 100, 102, 104, 107, 112)
        drawModels(player, 19641, 127, 132)
        drawModels(player, 19642, 120, 122, 124, 147, 152)
        drawModels(player, 19643, 140, 142, 144, 167, 172)
        drawModels(player, 19519, 81, 83, 91)
        drawModels(player, 19521, 101, 103, 111)
        drawModels(player, 19575, 88)
        drawModels(player, 19574, 89)
        drawModels(player, 19577, 90)
        drawModels(player, 19579, 108)
        drawModels(player, 19576, 109)
        drawModels(player, 19581, 110)
        drawModels(player, 19580, 128)
        drawModels(player, 19578, 129)
        drawModels(player, 19582, 130)
        drawModels(player, 19599, 94, 95)
        drawModels(player, 19600, 114, 115)
        drawModels(player, 19601, 134, 135)
        drawModels(player, 19523, 96, 97)
        drawModels(player, 19529, 116, 117)

        // Clouds
        drawModels(player, 19525, 191, 200, 203, 208, 214)
        drawModels(player, 19524, 204, 215, 216)
        drawModels(player, 19526, 192, 201, 205, 209, 217)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 219, 183, 154, 196, 197, 149, 150)

        // Cloud anomaly
        drawAnimatedModels(player, MODEL_CLOUD_ANOMALY_19781, ANIMATION_CLOUD_ANOMALY_5141, 2567, 0, 300, 181, 220, 224, 228)
    }

    private fun drawGrandTreeScreenThree(player: Player) {
        // Ground
        drawModels(player, 19713, 40)
        drawModels(player, 19714, 45)
        drawModels(player, 19715, 50)
        drawModels(player, 19716, 55)

        // Landing base
        drawModels(player, 19567, 97)

        // Waterfall
        drawModels(player, 19644, 87)
        drawModels(player, 19645, 88)
        drawModels(player, 19646, 89)
        drawModels(player, 19647, 90)
        drawModels(player, 19648, 91)
        drawModels(player, 19649, 92)
        drawModels(player, 19650, 99)
        drawModels(player, 19651, 98)
        drawModels(player, 19652, 100)
        drawModels(player, 19653, 101)
        drawModels(player, 19654, 78)
        drawModels(player, 19655, 102)
        drawModels(player, 19656, 103)
        drawModels(player, 19657, 104)
        drawModels(player, 19658, 105)
        drawModels(player, 19659, 106)
        drawModels(player, 19660, 107, 108)
        drawModels(player, 19661, 109)
        drawModels(player, 19662, 110)
        drawModels(player, 19663, 111)
        drawModels(player, 19664, 112)
        drawModels(player, 19665, 79)
        drawModels(player, 19666, 120)
        drawModels(player, 19667, 121)
        drawModels(player, 19668, 122)
        drawModels(player, 19669, 123)
        drawModels(player, 19670, 124)
        drawModels(player, 19671, 125)
        drawModels(player, 19672, 126)
        drawModels(player, 19673, 127)
        drawModels(player, 19674, 128)
        drawModels(player, 19675, 129)
        drawModels(player, 19676, 80)
        drawModels(player, 19677, 130)
        drawModels(player, 19678, 131)
        drawModels(player, 19679, 132)
        drawModels(player, 19680, 140)
        drawModels(player, 19681, 141)
        drawModels(player, 19682, 142)
        drawModels(player, 19683, 143)
        drawModels(player, 19684, 144)
        drawModels(player, 19685, 145)
        drawModels(player, 19686, 146)
        drawModels(player, 19687, 81)
        drawModels(player, 19688, 147)
        drawModels(player, 19689, 148)
        drawModels(player, 19690, 149)
        drawModels(player, 19691, 150)
        drawModels(player, 19692, 151)
        drawModels(player, 19693, 161)
        drawModels(player, 19694, 162)
        drawModels(player, 19695, 163)
        drawModels(player, 19696, 164)
        drawModels(player, 19697, 165)
        drawModels(player, 19698, 82)
        drawModels(player, 19699, 166)
        drawModels(player, 19700, 167)
        drawModels(player, 19701, 168)
        drawModels(player, 19702, 169)
        drawModels(player, 19703, 170)
        drawModels(player, 19704, 182)
        drawModels(player, 19705, 183)
        drawModels(player, 19706, 187)
        drawModels(player, 19707, 188)
        drawModels(player, 19708, 189)
        drawModels(player, 19709, 83)
        drawModels(player, 19710, 84)
        drawModels(player, 19711, 85)
        drawModels(player, 19712, 86)

        // Clouds
        drawModels(player, 19525, 174, 198, 212)
        drawModels(player, 19524, 199, 213)
        drawModels(player, 19526, 175, 200, 214)

        // Birds
        drawAnimatedModels(player, MODEL_WHITE_BIRD_19779, ANIMATION_BIRD_341, 2567, 100, 300, 178, 225)
    }

}