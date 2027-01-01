package tests

import TestUtils
import content.minigame.ViewingOrbs
import content.minigame.bountyhunter.BHScoreBoard
import content.minigame.bountyhunter.CraterType
import core.game.node.item.Item
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.bots.minigames.BotLoot
import platform.bots.minigames.Competence

/** Bounty Hunter's score boards, viewing orbs and the bots' part in it. */
class BountyHunterTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aNameStandsOnTheBoardOnceWithItsOwnScore() {
        val board = BHScoreBoard()
        val (a, b) = TestUtils.getMockPlayer("huntera") to TestUtils.getMockPlayer("hunterb")
        fun score(p: core.game.node.entity.player.Player, n: Int) { p.savedData.activityData.run { updateBountyHunterRate(n - bountyHunterRate) }; board.check(p) }
        score(a, 5); score(b, 7); score(a, 9); score(a, 8)
        assertEquals(listOf("Huntera 9", "Hunterb 7", "Nobody yet 0"), (0..2).map { board.line(it) })
    }

    @Test fun theOrbLooksFromTheCratersFloor() {
        for (crater in CraterType.values()) for ((name, at) in ViewingOrbs.craterPoints(crater))
            for (x in -2..2) for (y in -2..2) assertEquals(0, RegionManager.getClippingFlag(at.transform(x, y, 0)), "$crater $name $at")
    }

    @Test fun aDeadBotLeavesAFightsWorthOfRunes() {
        assertEquals(BotLoot.MOST, BotLoot.dropped(Item(560, 2_000)).amount)
        assertEquals(1, BotLoot.dropped(Item(4089)).amount)
    }

    @Test fun aFoeMadeForAPersonIsNoBeginner() {
        assertTrue((1..200).map { Competence.rival() }.all { it >= Competence.AVERAGE })
    }
}
