package content

import TestUtils
import content.activity.penguinhns.PenguinWeek
import content.minigame.castlewars.CastleWarsScoreboard
import content.minigame.duel.DuelArenaActivity
import content.minigame.gnomeball.Gnomeball
import content.minigame.vinesweeper.Vinesweeper
import core.ServerStore
import core.ServerStore.Companion.getInt
import core.game.world.map.Location
import org.json.simple.JSONArray
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The smaller activities of branch m-smallgames: one check per rule they keep. */
class SmallGamesTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun gnomeballPitchIsThe2004Zones() {
        assertTrue(Gnomeball.inPitch(Location(2400, 3488, 0)))
        assertTrue(Gnomeball.inPitch(Location(2383, 3488, 0)))
        assertFalse(Gnomeball.inPitch(Location(2382, 3488, 0)))
        assertFalse(Gnomeball.inPitch(Location(2384, 3481, 0)))
    }

    @Test fun statRandomRunsFromLowToHigh() {
        assertTrue((1..200).all { Gnomeball.statRandom(99, 256, 256) })
        assertTrue((1..200).none { Gnomeball.statRandom(1, 0, 256) })
    }

    @Test fun duelScoreboardKeepsTheLastFiftyNewestFirst() {
        ServerStore.getArchive("duel-scoreboard").clear()
        TestUtils.getMockPlayer("duelwin").use { w ->
            TestUtils.getMockPlayer("duellose").use { l ->
                repeat(55) { DuelArenaActivity.insertEntry(w, l) }
                DuelArenaActivity.insertEntry(l, w)
                val list = ServerStore.getArchive("duel-scoreboard")["entries"] as JSONArray
                assertEquals(50, list.size)
                // the board shows display names (Player.getUsername), as the old scoreboard did
                assertTrue(list[0].toString().startsWith("Duellose ("), list[0].toString())
                assertTrue(list[0].toString().contains(") beat Duelwin ("), list[0].toString())
            }
        }
    }

    @Test fun castleWarsBoardCountsWinsWithAPersonOnly() {
        ServerStore.getArchive("castlewars-scoreboard").clear()
        CastleWarsScoreboard.record(3, 1, true)
        CastleWarsScoreboard.record(0, 2, false)
        CastleWarsScoreboard.record(1, 1, true)
        val a = ServerStore.getArchive("castlewars-scoreboard")
        assertEquals(1, a.getInt("saradomin"))
        assertEquals(0, a.getInt("zamorak"))
    }

    @Test fun vinesweeperFlagsNeverExceedTen() {
        TestUtils.getMockPlayer("vineflags").use { p ->
            p.inventory.add(core.game.node.item.Item(Items.FLAG_12625, 4))
            p.setAttribute("/save:vinesweeper:stored-flags", 5)
            Vinesweeper.returnFlag(p) // off the farm: kept by the Winkins
            assertEquals(6, p.getAttribute("vinesweeper:stored-flags", 0))
            Vinesweeper.returnFlag(p) // ten held: nothing more
            assertEquals(6, p.getAttribute("vinesweeper:stored-flags", 0))
            assertEquals(4, p.inventory.getAmount(Items.FLAG_12625))
        }
    }

    @Test fun penguinWeekCountsFromTheCycleStart() {
        assertTrue(PenguinWeek.week() > 0)
    }
}
