package content.minigame

import content.boss.BossHitListener
import content.boss.BossHits
import content.minigame.theatreofblood.Theatre.Mode
import content.minigame.theatreofblood.Xarpus
import content.minigame.theatreofblood.Xarpus.Fight
import content.minigame.theatreofblood.Xarpus.Quarter
import core.api.getScenery
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.player.Player
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Xarpus (content.minigame.theatreofblood.Xarpus): the exhumed, his acid, and his stare. */
class XarpusTest {
    private fun go(n: Int) = TheatreRig.go(n)
    private fun fighting(name: String, mode: Mode = Mode.NORMAL, block: (Player, Fight) -> Unit) = TheatreRig.fighting(name, Xarpus.PLACE, mode, block)
    private fun map(f: Fight) = TheatreRig.map(f, 20..48, 10..50)

    private fun hits(p: Player, block: () -> Unit): List<Int> {
        val heard = ArrayList<Int>()
        val ear = BossHitListener { _, who, _, damage, _, _ -> if (who === p) heard += damage }
        BossHits.listeners += ear
        try { block() } finally { BossHits.listeners -= ear }
        return heard
    }

    @Test fun theWayInLeadsToHimThroughTheBarrier() = TheatreRig.inRoom<Fight>("xarp-way", Xarpus.PLACE, Mode.NORMAL) { p, f ->
        assertTrue(Pathfinder.find(p.location, f.local(34, 26)).let { it.isSuccessful && !it.isMoveNear }, map(f))
        assertFalse(Pathfinder.find(f.local(34, 26), f.local(34, 28)).let { it.isSuccessful && !it.isMoveNear }, map(f))
        f.pass(p); TheatreRig.land(p)
        assertTrue(f.started && f.inside(p.location))
        for (x in 27..41) for (y in 28..42) assertTrue(Pathfinder.find(p.location, f.local(x, y)).let { it.isSuccessful && !it.isMoveNear } || x in 33..35 && y in 34..36, "$x $y\n${map(f)}")
    }

    @Test fun anExhumedHealsHimUnlessStoodOn() = fighting("xarp-feed") { p, f ->
        assertEquals(3750, f.xarpus.skills.lifepoints)
        go(Xarpus.FIRST_EXHUMED)
        val e = f.exhumed.single()
        assertEquals(Xarpus.EXHUMED, getScenery(e.tile)?.id)
        p.location = e.tile
        go(Xarpus.EXHUMED_TICKS)
        assertEquals(0, f.orbs); assertTrue(f.exhumed.isEmpty())
        go(1)
        p.location = f.local(27, 28).let { if (it == f.exhumed.single().tile) f.local(28, 28) else it }
        go(Xarpus.EXHUMED_TICKS + 5)
        assertTrue(f.orbs >= Xarpus.ORBS)
        assertEquals(3750 + f.orbs * 20, f.xarpus.skills.lifepoints)
        assertTrue(f.stronger(1000) > 1000)
        go(Xarpus.FIRST_EXHUMED + 6 * 12 + Xarpus.WING_TICKS - 35)
        assertEquals(Xarpus.XARPUS, f.xarpus.id)
    }

    @Test fun hisAcidLiesWhereItFellAndBurns() = fighting("xarp-acid") { p, f ->
        f.wing()
        p.location = f.local(30, 30)
        go(Xarpus.FIRST_SPIT)
        assertTrue(f.acid.isEmpty())
        p.location = f.local(40, 41)
        go(6); p.skills.lifepoints = 99; go(10)
        assertEquals(Xarpus.ACID, getScenery(f.local(30, 30))?.id)
        assertTrue(f.acid.size >= 2, "and splattered")
        p.skills.lifepoints = 99; p.location = f.local(30, 30)
        assertTrue(hits(p) { go(1) }.any { it in 4..8 })
    }

    @Test fun underHimHeFoulsAndDoesNotSpit() = fighting("xarp-under") { p, f ->
        f.wing()
        p.location = f.local(34, 34)
        val h = hits(p) { repeat(14) { p.skills.lifepoints = 99; go(1) } }
        assertTrue(h.size >= 10 && h.all { it in 3..7 }, "$h")
        assertTrue(f.acid.isEmpty())
    }

    @Test fun aHitFromTheQuarterHeStaresAtIsAnswered() = fighting("xarp-stare") { p, f ->
        f.wing(); go(1)
        p.location = f.local(28, 41)
        f.xarpus.skills.lifepoints = 1200
        go(Xarpus.FIRST_SPIT)
        assertTrue(f.screeched > 0)
        val seen = ArrayList<Quarter>()
        repeat(6) { while (f.stare == null || f.stare == seen.lastOrNull()) go(1); seen += f.stare!!; go(Xarpus.STARE_TICKS - 1); assertEquals(seen.last(), f.stare) }
        f.look(Quarter.NORTH_WEST)
        assertTrue(hits(p) { f.xarpus.checkImpact(BattleState(p, f.xarpus)) }.single() in 50..75)
        f.look(Quarter.SOUTH_EAST)
        assertTrue(hits(p) { f.xarpus.checkImpact(BattleState(p, f.xarpus)) }.isEmpty())
    }

    @Test fun hisDeathClearsTheAcidAndOpensTheDoor() = fighting("xarp-death", Mode.ENTRY) { p, f ->
        f.wing(); f.lands(f.local(29, 40))
        f.xarpus.impactHandler.manualHit(p, 9999, HitsplatType.NORMAL)
        go(1)
        assertTrue(f.over && f.acid.isEmpty())
        val door = (0 downTo -1).firstNotNullOfOrNull { z -> getScenery(f.local(33, 48, z)) }!!
        val way = Pathfinder.find(p, door)
        assertTrue(way.isSuccessful && !way.isMoveNear, "to the door\n${map(f)}")
    }
}
