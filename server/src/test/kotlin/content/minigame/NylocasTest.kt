package content.minigame

import content.boss.BossHitListener
import content.boss.BossHits
import content.minigame.theatreofblood.Nylocas
import content.minigame.theatreofblood.Nylocas.Corner
import content.minigame.theatreofblood.Nylocas.Fight
import content.minigame.theatreofblood.Nylocas.Style
import content.minigame.theatreofblood.Theatre
import content.minigame.theatreofblood.Theatre.Mode
import core.api.getScenery
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Nylocas and their king (content.minigame.theatreofblood.Nylocas): the waves, the styles, the supports and Vasilias. */
class NylocasTest {
    private fun go(n: Int) = TheatreRig.go(n)
    private fun fighting(name: String, mode: Mode = Mode.NORMAL, block: (Player, Fight) -> Unit) = TheatreRig.fighting(name, Nylocas.PLACE, mode, block)
    private fun map(f: Fight) = TheatreRig.map(f, 14..50, 5..55)
    private fun swing(p: Player, f: Fight, n: core.game.node.entity.npc.NPC, style: CombatStyle, hit: Int) = f.takes(n, hit, BattleState(p, n).also { it.style = style })

    private fun hits(p: Player, block: () -> Unit): List<Int> {
        val heard = ArrayList<Int>()
        val ear = BossHitListener { _, who, _, damage, _, _ -> if (who === p) heard += damage }
        BossHits.listeners += ear
        try { block() } finally { BossHits.listeners -= ear }
        return heard
    }

    @Test fun theWavesAreTheRecordedOnes() {
        val all = Nylocas.WAVES.flatMap { it.spawns }
        assertEquals(listOf(31, 120, 43, 35, 53, 232), listOf(Nylocas.WAVES.size, all.size, all.count { it.big }, all.count { it.corner == null }, all.count { it.chain.size > 1 }, Nylocas.WAVES.sumOf { it.stall }))
        assertEquals(mapOf(Corner.SW to 23, Corner.SE to 21, Corner.NW to 19, Corner.NE to 22), all.mapNotNull { it.corner }.groupingBy { it }.eachCount())
    }

    @Test fun theBarrierLeadsInAndTheFloorIsTheRooms() = TheatreRig.inRoom<Fight>("nylo-way", Nylocas.PLACE, Mode.NORMAL) { p, f ->
        fun walks(from: Location, to: Location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }
        assertTrue(walks(p.location, f.local(31, 45)) && walks(f.local(31, 45), f.local(31, 32)), "from the doorway up to the barrier\n${map(f)}")
        assertFalse(walks(f.local(31, 32), f.local(31, 30)), "and not through it\n${map(f)}")
        for (x in 26..37) for (y in 19..30) if (Nylocas.floor(x, y)) assertEquals(0, RegionManager.getClippingFlag(f.local(x, y)) and 0x12c0100, "floor at $x $y\n${map(f)}")
        assertFalse(walks(f.local(30, 24), f.local(18, 24)), "no way up a web\n${map(f)}")
    }

    @Test fun wavesComeByTheirStallsAndGnawTheSupportsDown() = fighting("nylo-waves") { p, f ->
        go(4); assertEquals(1, f.wave); assertEquals(3, f.nylos.size)
        go(3); assertEquals(1, f.wave)
        go(1); assertEquals(2, f.wave)
        val whole = f.supports.map { it.npc.skills.lifepoints }
        assertEquals(listOf(330, 330, 330, 330), whole)
        p.location = f.local(31, 30)
        repeat(30) { p.skills.lifepoints = 99; go(1) }
        assertTrue(f.supports.any { it.npc.skills.lifepoints < 330 }, "gnawed")
        assertTrue(f.nylos.filter { !it.hunts && it.age > 40 }.all { n -> (f.x(n.npc.location) to f.y(n.npc.location)) == n.spot }, "each at its place")
    }

    @Test fun onlyItsOwnStyleHurtsANylocasAndABigOneSplits() = fighting("nylo-style") { p, f ->
        val small = f.add(f.local(30, 24), listOf(Style.MAGIC), false, Corner.NW)
        assertEquals(8, small.npc.skills.lifepoints)
        assertEquals(listOf(0, 0, 5), listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC).map { swing(p, f, small.npc, it, 5) })
        val big = f.add(f.local(31, 24), listOf(Style.MELEE), true, Corner.SE)
        assertEquals(16, big.npc.skills.lifepoints)
        f.takes(big.npc, 0, null)
        big.npc.skills.lifepoints = 0
        big.npc.startDeath(p)
        go(8)
        assertFalse(big.npc.isActive)
        assertEquals(2, f.nylos.count { !it.big && it.chain.size == 1 && it !== small && it.age < 8 && it.support != null && f.x(it.npc.location) in 26..37 && it.npc.location.y > f.base.y + 18 })
    }

    @Test fun oneThatChangesKeepsItsWounds() = fighting("nylo-flicker") { _, f ->
        val n = f.add(f.local(17, 24), listOf(Style.MELEE, Style.RANGED, Style.MAGIC), true, Corner.NW)
        n.npc.skills.lifepoints = 9
        val seen = (1..8).map { go(1); n.style }
        assertEquals(List(4) { Style.MELEE } + List(2) { Style.RANGED } + List(2) { Style.MAGIC }, seen)
        assertEquals(listOf(Nylocas.BIG + Style.MAGIC.ordinal, 9, 16), listOf(n.npc.id, n.npc.skills.lifepoints, n.npc.skills.maximumLifepoints))
    }

    @Test fun leftAloneItBurstsOnWhoeverIsNear() = fighting("nylo-burst") { p, f ->
        val n = f.add(f.local(28, 29), listOf(Style.MELEE), false, Corner.NW)
        n.age = Nylocas.SMALL_LIFE - 1
        p.location = f.local(30, 29)
        val hit = hits(p) { go(1) }
        assertEquals(1, hit.size); assertTrue(hit[0] in 1..18)
        assertFalse(n.npc.isActive)
        val far = f.add(f.local(28, 29), listOf(Style.MELEE), false, Corner.NW)
        far.age = Nylocas.SMALL_LIFE - 1
        p.location = f.local(31, 29)
        assertEquals(emptyList<Int>(), hits(p) { go(1) })
    }

    @Test fun aFallenSupportHurtsAndTheFourthKills() = fighting("nylo-fall") { p, f ->
        val hit = hits(p) { f.bite(f.supports[0], f.vasilias, 9999) }
        assertEquals(1, hit.size); assertTrue(hit[0] in 30..50)
        go(6)
        assertEquals(45014, f.supports[0].loc.id)
        p.skills.lifepoints = 99
        for (s in f.supports.drop(1)) { p.skills.lifepoints = 99; f.bite(s, f.vasilias, 9999) }
        repeat(12) { if (p !in f.fallen && Theatre.room(p) != null) go(1) }
        assertTrue(p in f.fallen || Theatre.room(p) == null)
    }

    @Test fun aBigOneStillSplitsWithNoSupportLeft() = fighting("nylo-bare") { p, f ->
        p.setAttribute("godMode", true)
        for (s in f.supports) f.bite(s, f.vasilias, 9999)
        assertTrue(f.supports.none { it.standing })
        val big = f.add(f.local(32, 30), listOf(Style.MELEE), true, null)
        big.age = Nylocas.BIG_LIFE
        go(8)
        assertFalse(big in f.nylos)
        assertEquals(2, f.nylos.count { !it.big && it.support == null && f.x(it.npc.location) in 30..35 && f.y(it.npc.location) in 28..33 })
    }

    @Test fun withNoSupportLeftThoseThatGnawedGoForTheTeam() = fighting("nylo-idle") { p, f ->
        p.setAttribute("godMode", true)
        val n = f.add(f.local(28, 24), listOf(Style.MELEE), false, Corner.NW)
        for (s in f.supports) f.bite(s, f.vasilias, 9999)
        p.location = f.local(34, 24)
        go(12)
        assertTrue(n.hunts && n.target === p && f.beside(n.npc, p.location), "${n.npc.location} ${p.location}")
    }

    @Test fun aTestWorldCanStartFromALaterWave() = fighting("nylo-later") { p, f ->
        f.startAt(Nylocas.WAVES.size)
        go(4); assertEquals("${Nylocas.WAVES.size} of ${Nylocas.WAVES.size}", f.observe(p)["wave"])
        assertEquals(Nylocas.WAVES.last().spawns.size, f.nylos.size)
    }

    @Test fun vasiliasLandsTurnsAndGivesBackTheWrongStyle() = fighting("nylo-king") { p, f ->
        f.wave = Nylocas.WAVES.size
        var waited = 0
        while (f.form == null) {
            go(1); assertTrue(++waited < 30)
            if (f.vasilias.isActive && f.form == null) assertEquals(60, f.vasilias.animator.animation.definition.cycles, "his landing's animation")
        }
        assertEquals(Style.MELEE, f.form)
        assertEquals(1875, f.vasilias.skills.maximumLifepoints)
        f.vasilias.skills.lifepoints = 1000
        assertEquals(40, swing(p, f, f.vasilias, CombatStyle.MELEE, 40))
        val back = hits(p) { assertEquals(0, swing(p, f, f.vasilias, CombatStyle.MAGIC, 40)) }
        assertEquals(listOf(40), back)
        assertEquals(1040, f.vasilias.skills.lifepoints)
        var held = 0; val styles = ArrayList<Style>()
        while (styles.size < 6) {
            assertFalse(f.over)
            p.skills.lifepoints = 99
            val was = f.form!!; go(1); held++
            if (f.form != was) { styles += f.form!!; if (styles.size > 1) assertEquals(10, held); held = 0 }
        }
        assertEquals(1040, f.vasilias.skills.lifepoints)
        assertEquals(1875, f.vasilias.skills.maximumLifepoints)
    }

    @Test fun hisDeathOpensTheWay() = fighting("nylo-death", Mode.ENTRY) { p, f ->
        f.wave = Nylocas.WAVES.size
        repeat(30) { if (f.form == null) go(1) }
        assertEquals(360, f.vasilias.skills.maximumLifepoints)
        f.vasilias.impactHandler.manualHit(p, 9999, HitsplatType.NORMAL)
        go(1)
        assertTrue(f.over)
        val way = Pathfinder.find(p, getScenery(f.local(39, 51, 1)) ?: getScenery(f.local(39, 51))!!)
        assertTrue(way.isSuccessful && !way.isMoveNear, "to the passage\n${map(f)}")
    }
}
