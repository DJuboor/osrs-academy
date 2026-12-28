package content.minigame

import content.boss.BossHitListener
import content.boss.BossHits
import content.minigame.theatreofblood.Sotetseg
import content.minigame.theatreofblood.Sotetseg.Fight
import content.minigame.theatreofblood.Theatre.Mode
import core.api.getScenery
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** Sotetseg (content.minigame.theatreofblood.Sotetseg): his balls and the great one, and the maze and its realm. */
class SotetsegTest {
    private fun go(n: Int) = TheatreRig.go(n)
    private fun fighting(name: String, mode: Mode = Mode.NORMAL, block: (Player, Fight) -> Unit) = TheatreRig.fighting(name, Sotetseg.PLACE, mode, block)
    private fun map(f: Fight) = TheatreRig.map(f, 0..34, 0..46)

    private fun hits(p: Player, block: () -> Unit): List<Int> {
        val heard = ArrayList<Int>()
        val ear = BossHitListener { _, who, _, damage, _, _ -> if (who === p) heard += damage }
        BossHits.listeners += ear
        try { block() } finally { BossHits.listeners -= ear }
        return heard
    }

    @Test fun aPathCrossesTheMazeATileAtATime() = repeat(200) {
        val path = Sotetseg.path()
        assertEquals(0, path.first().second); assertEquals(Sotetseg.DEEP - 1, path.last().second)
        assertTrue(path.zipWithNext().all { (a, b) -> abs(a.first - b.first) + abs(a.second - b.second) == 1 }, "$path")
        assertTrue(path.all { it.first in 0 until Sotetseg.WIDE } && path.first().first > 0)
        assertEquals(path.size, path.toSet().size)
    }

    @Test fun theWayInLeadsAcrossTheTilesToHim() = TheatreRig.inRoom<Fight>("sote-way", Sotetseg.PLACE, Mode.NORMAL) { p, f ->
        fun walks(from: Location, to: Location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }
        assertTrue(walks(p.location, f.local(15, 18)), "up to the barrier\n${map(f)}")
        assertFalse(walks(f.local(15, 18), f.local(15, 20)), "and not through it\n${map(f)}")
        assertTrue(walks(f.local(15, 20), f.local(15, 37)), "across the tiles\n${map(f)}")
    }

    @Test fun aBallIsPrayedAgainstAsItLandsAndElseTakesPrayerAway() = fighting("sote-ball") { p, f ->
        p.location = f.local(15, 30)
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        assertEquals(setOf(0), hits(p) { go(20) }.toSet())
        assertTrue(f.balls > 0)
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        while (hits(p) { go(1) }.isEmpty()) p.skills.lifepoints = 99
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        go(1)
        assertFalse(p.prayer.get(PrayerType.PROTECT_FROM_MAGIC), "his ball keeps it off")
        go(Sotetseg.NO_PRAYER_TICKS)
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        assertTrue(p.prayer.get(PrayerType.PROTECT_FROM_MAGIC))
    }

    @Test fun afterTenBallsComesTheGreatOne() = fighting("sote-great", Mode.ENTRY) { p, f ->
        p.location = f.local(15, 30)
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        var ticks = 0
        while (f.great == null) { p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0; go(1); assertTrue(++ticks < 70) }
        assertEquals(6 + 10 * 5, ticks)
        assertTrue(15 in hits(p) { go(Sotetseg.GREAT_TICKS + 1) })
    }

    @Test fun atTwoThirdsHeSendsOneThroughTheRealm() = fighting("sote-maze", Mode.ENTRY) { p, f ->
        p.location = f.local(15, 30)
        f.sotetseg.skills.setLevel(Skills.DEFENCE, 100)
        f.sotetseg.skills.lifepoints = f.sotetseg.skills.maximumLifepoints * 66 / 100
        go(1)
        val m = f.maze!!
        assertEquals(Sotetseg.IDLE, f.sotetseg.id)
        assertEquals(150, f.sotetseg.skills.getLevel(Skills.DEFENCE))
        go(Sotetseg.CALL_TICKS + 1); TheatreRig.land(p)
        assertEquals(f.realmTile(m.path[0].first to -1), p.location)
        assertEquals(45016, getScenery(f.realmTile(m.path[0]))?.id)
        // the path: a tile a tick hurts nobody but for the realm's own drain
        val walked = hits(p) { for (c in m.path) { p.skills.lifepoints = 99; p.location = f.realmTile(c); go(1); if (c.second == Sotetseg.VORTEX_ROW) assertNotNull(m.vortex) } }
        assertTrue(walked.all { it in Sotetseg.DRAIN }, "$walked")
        // a wrong tile does
        val off = (0 until Sotetseg.WIDE).first { (it to 0) !in m.tiles }
        p.skills.lifepoints = 99; p.location = f.realmTile(off to 0)
        assertTrue(11 + 6 in hits(p) { go(1) })
        p.location = f.local(32, 41 - 64, 3)
        go(1)
        f.leaveRealm(p); TheatreRig.land(p)
        go(Sotetseg.CYCLE + 1)
        assertNull(f.maze)
        assertEquals(Sotetseg.SOTETSEG, f.sotetseg.id)
        assertEquals(45015, getScenery(f.arenaTile(m.path[3]))?.id)
    }

    @Test fun hisDeathOpensTheWay() = fighting("sote-death", Mode.ENTRY) { p, f ->
        assertEquals(560, f.sotetseg.skills.maximumLifepoints)
        f.sotetseg.impactHandler.manualHit(p, 9999, HitsplatType.NORMAL)
        go(1)
        assertTrue(f.over)
        val way = Pathfinder.find(p, getScenery(f.local(15, 5, 1)) ?: getScenery(f.local(15, 5))!!)
        assertTrue(way.isSuccessful && !way.isMoveNear, "to the passage\n${map(f)}")
    }
}
