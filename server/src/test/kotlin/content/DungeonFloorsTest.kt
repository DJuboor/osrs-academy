package content

import content.minigame.dungeoneering.Boss
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.EndScreen
import content.minigame.dungeoneering.FloorResult
import content.minigame.dungeoneering.Floors
import content.minigame.dungeoneering.DungeonParty
import content.minigame.dungeoneering.DungeonProgress
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.Member
import content.minigame.dungeoneering.Theme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Daemonheim's floors, bosses, tokens and prestige as the 2010 wiki gives them. */
class DungeonFloorsTest {
    @Test fun floorsThemesAndLevels() {
        assertEquals(listOf(Theme.FROZEN, Theme.FROZEN, Theme.ABANDONED, Theme.FURNISHED, Theme.ABANDONED, Theme.OCCULT, Theme.WARPED),
            listOf(1, 11, 12, 18, 30, 36, 60).map { Floors.theme(it) })
        assertEquals(39, Floors.level(20)) // "floor 20 needs 39"
        assertEquals(19, Floors.deepest(38)); assertEquals(20, Floors.deepest(39)); assertEquals(60, Floors.deepest(120))
        assertEquals(6, Floors.deepest(listOf(99, 11, 40)))
    }

    @Test fun bossesByFloor() {
        assertEquals(setOf(Boss.GLUTTONOUS_BEHEMOTH, Boss.ASTEA_FROSTWEB, Boss.ICY_BONES), Floors.bosses(1).toSet())
        assertEquals(6, Floors.bosses(11).size)
        // a boss's first floor F asks level 2F - 1: the Luminescent icefiend at 5, To'Kash at 17
        assertEquals(5, Floors.level(Boss.LUMINESCENT_ICEFIEND.firstFloor)); assertEquals(17, Floors.level(Boss.TOKASH_THE_BLOODCHILLER.firstFloor))
        // Abandoned 2 keeps Abandoned 1's four and adds its own two
        assertEquals(5, Floors.bosses(30).size); assertEquals(6, Floors.bosses(35).size)
        assertEquals(6, Floors.bosses(60).size)
    }

    @Test fun sizesTokensBindsAndComplexity() {
        assertEquals(listOf(DungeonSize.SMALL, DungeonSize.MEDIUM), Floors.sizes(2))
        assertEquals(3, Floors.sizes(3).size)
        assertEquals(103, Floors.tokens(1039))
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(19, 20, 50, 90, 120).map { Floors.binds(it) })
        assertEquals(listOf(0.5, 0.7, 1.0), listOf(1, 5, 6).map { Floors.complexityKept(it) })
        assertEquals(267, Floors.prayerCap(89, DungeonSize.LARGE))
    }

    @Test fun prestigeKeepsTheBestCount() {
        val p = DungeonProgress()
        for (f in 1..5) p.complete(f, 1, 120)
        assertEquals(false, p.complete(3, 1, 120)) // done again: adds nothing
        assertEquals(5, p.prestige)
        p.reset()
        assertEquals(5, p.prestige)
        for (f in 1..5) p.complete(f, 1, 120)
        assertEquals(5, p.prestige)
        p.complete(6, 1, 120)
        assertEquals(6, p.prestige)
    }

    @Test fun floorsAndComplexitiesOpenByClearing() {
        val p = DungeonProgress()
        p.complete(1, 1, 1) // level 1 does not reach floor 2 (level 3)
        assertEquals(1, p.unlocked)
        p.complete(1, 1, 3)
        assertEquals(2, p.unlocked)
        p.complete(5, 1, 99) // not the deepest open floor: opens nothing
        assertEquals(2, p.unlocked)
        for (c in 2..5) p.complete(1, c, 1)
        assertEquals(5, p.complexity) // complexity 6 needs a Summoning pouch made at 5
        p.complete(1, 5, 1, madePouch = true)
        assertEquals(6, p.complexity)
    }

    @Test fun keysAre601sObjs() {
        assertEquals(19602 to "Orange triangle key", Door.Key(0, 0, 0).let { it.obj to it.name })
        assertEquals(19726 to "Gold wedge key", Door.Key(7, 6, 0).let { it.obj to it.name })
    }

    @Test fun aPartyPlaysWhatEveryMemberMay() {
        val party = DungeonParty(Member("a", 99, DungeonProgress(unlocked = 40, complexity = 6)))
        assertEquals(40, party.deepest)
        party.join(Member("b", 21, DungeonProgress(unlocked = 15, complexity = 3)))
        assertEquals(11, party.deepest) // level 21 reaches floor 11
        assertEquals(3, party.complexity)
        assertNull(party.refuse(DungeonSettings(11, 3, DungeonSize.MEDIUM, 2)))
        assertNotNull(party.refuse(DungeonSettings(12, 3, DungeonSize.SMALL, 2)))
        assertNotNull(party.refuse(DungeonSettings(1, 4, DungeonSize.SMALL, 2)))
        assertNotNull(party.refuse(DungeonSettings(1, 1, DungeonSize.LARGE, 2)))
        assertNotNull(party.refuse(DungeonSettings(1, 1, DungeonSize.SMALL, 3)))
        party.leave("a")
        assertEquals("b", party.leader.name)
    }

    @Test fun xpMeetsTheNumbersOf2010And2011AndItsModifiers() {
        fun r(floor: Int, size: DungeonSize, c: Int = 6, deaths: Int = 0, repeat: Boolean = false, finished: Boolean = true, opened: Double = 1.0) =
            FloorResult(floor, floor, repeat, size, c, 1, 1, opened, 1.0, 1.0, deaths, finished)
        // small, complexity 1, floor by floor (Talk:Dungeoneering/Prestige, 2011)
        for ((floor, worth) in listOf(1 to 101, 10 to 299, 20 to 538, 30 to 1152, 35 to 1597))
            assertEquals(worth.toDouble(), Floors.floorXp(floor, DungeonSize.SMALL, complexity = 1), 0.01, "floor $floor")
        // the same table's prestiges: 42 on floors 1 and 30, 44 on floors 17 and 35
        for ((prestige, floor, worth) in listOf(Triple(42, 1, 2189), Triple(42, 30, 2355), Triple(44, 17, 2528), Triple(44, 35, 2643)))
            assertEquals(worth.toDouble(), Floors.prestigeXp(prestige, floor, DungeonSize.SMALL, complexity = 1), 30.0, "$prestige on $floor")
        assertEquals(1903.0, Floors.floorXp(19, DungeonSize.SMALL), 5.0) // an end screen, spring 2010
        assertEquals(1000.0, Floors.xp(r(1, DungeonSize.MEDIUM)).toDouble(), 100.0) // floor 1 "about 1,000 at max"
        fun five(floor: Int) = Floors.xp(FloorResult(floor, floor, false, DungeonSize.LARGE, 6, 5, 5, 1.0, 1.0, 1.0, 0, true)).toDouble()
        assertEquals(200_000.0, five(60), 10_000.0) // "about 200K"
        assertEquals(45_000.0, five(32), 5_000.0) // floors 30 to 35 "40k-50k"
        for (s in DungeonSize.values()) for (f in 1..59) assert(Floors.floorXp(f + 1, s) > Floors.floorXp(f, s)) // every floor pays more
        val full = Floors.xp(r(10, DungeonSize.SMALL))
        assertEquals(full * 0.9, Floors.xp(r(10, DungeonSize.SMALL, deaths = 1)).toDouble(), 2.0)
        assert(Floors.xp(r(10, DungeonSize.SMALL, c = 1)) < full * 0.6) // complexity 1: 50% off
        assert(Floors.xp(r(10, DungeonSize.SMALL, repeat = true)) < full * 0.6) // no prestige for a repeat
        assertEquals(0, Floors.xp(r(10, DungeonSize.SMALL, finished = false, opened = 0.4))) // left under half explored
        assertEquals(full * 0.4, Floors.xp(r(10, DungeonSize.SMALL, deaths = 15)).toDouble(), 2.0) // six deaths count
    }

    @Test fun theEndScreensLinesAddUpToItsXp() {
        val x = Floors.breakdown(FloorResult(10, 12, false, DungeonSize.MEDIUM, 4, 2, 3, 1.0, 0.5, 0.6, 1, true))
        assertEquals(x.base.toDouble(), (x.floor + x.prestige) / 2.0, 1.0) // base: floor and prestige averaged
        assertEquals(0.0792, x.size, 1e-9); assertEquals(0.06335, x.bonusRooms, 1e-9) // half the bonus rooms
        assertEquals(0.08, x.levelMod, 1e-9); assertEquals(0.019, x.difficulty, 1e-9) // 0.6 of 0.75 killed; 3:2
        assertEquals(0.65, x.complexityKept, 1e-9); assertEquals(0.9, x.deathsKept, 1e-9)
        assertEquals((1 + 0.0792 + 0.06335 + 0.08 + 0.019) * 0.65 * 0.9, x.modifier, 1e-9)
        assertEquals((x.base * x.modifier).toInt().toDouble(), x.xp.toDouble(), x.base * 0.001 + 1)
        assertEquals(x.xp / 10, x.tokens)
    }

    /** The end screen's scripts add four of the modifiers to a whole, then multiply by what the other three leave. */
    @Test fun theEndScreensScriptsReachTheTotalPaid() {
        val whole = 10000
        for (r in listOf(
            FloorResult(10, 12, false, DungeonSize.MEDIUM, 4, 2, 3, 1.0, 0.5, 0.6, 1, true, guide = true),
            FloorResult(60, 60, false, DungeonSize.LARGE, 6, 5, 5, 1.0, 1.0, 1.0, 0, true),
            FloorResult(9, 24, false, DungeonSize.SMALL, 1, 1, 1, 1.0, 0.0, 0.0, 3, true),
            FloorResult(9, 24, false, DungeonSize.SMALL, 1, 1, 1, 1.0, 0.0, 0.0, 15, true), // six deaths count
        )) {
            val x = Floors.breakdown(r)
            val v = EndScreen.values(x)
            fun at(varc: Int) = v.getValue(varc)
            val size = when (r.size) { DungeonSize.SMALL -> 0; DungeonSize.MEDIUM -> at(EndScreen.Varc.MEDIUM); DungeonSize.LARGE -> at(EndScreen.Varc.LARGE) }
            val sum = whole + size + at(EndScreen.Varc.BONUS_ROOMS) * at(EndScreen.Varc.BONUS_MOST) / whole + at(EndScreen.Varc.DIFFICULTY) + at(EndScreen.Varc.LEVEL_MOD)
            val total = listOf(EndScreen.Varc.COMPLEXITY, EndScreen.Varc.GUIDE, EndScreen.Varc.DEATHS_KEPT).fold(sum) { t, k -> t * at(k) / whole }
            assertEquals(x.modifier * whole, total.toDouble(), 5.0, "$r")
            assertEquals(x.xp * 10, at(EndScreen.Varc.XP)); assertEquals(x.tokens * 100, at(EndScreen.Varc.TOKENS))
        }
    }

    /** The scripts' own table: 5:5 +19%, 5:1 -30.4%; a clean floor alone pays what it did, within a point. */
    @Test fun difficultyPaysAsJagexsTableDoes() {
        assertEquals(0.19, Floors.difficulty(5, 5), 1e-9); assertEquals(-0.304, Floors.difficulty(5, 1), 1e-9)
        assertEquals(0.0507, Floors.difficulty(2, 2), 1e-9); assertEquals(0.0, Floors.difficulty(1, 1), 1e-9)
        fun r(d: Int) = Floors.xp(FloorResult(20, 20, false, DungeonSize.LARGE, 6, d, 5, 1.0, 1.0, 1.0, 0, true))
        assert(r(5) > r(4) && r(4) > r(3) && r(3) > r(2) && r(2) > r(1))
    }
}
