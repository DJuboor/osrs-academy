package content.minigame

import content.boss.BossHitListener
import content.boss.BossHits
import content.minigame.theatreofblood.Bloat
import content.minigame.theatreofblood.Bloat.Fight
import content.minigame.theatreofblood.Theatre
import content.minigame.theatreofblood.Theatre.Mode
import core.ServerConstants
import core.api.getScenery
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Pestilent Bloat (content.minigame.theatreofblood.Bloat): its round, its flies, its sleep and its flesh. */
class BloatTest {
    private fun go(n: Int) = TheatreRig.go(n)
    private fun fighting(name: String, mode: Mode = Mode.NORMAL, block: (Player, Fight) -> Unit) = TheatreRig.fighting(name, Bloat.PLACE, mode, block)
    private fun map(f: Fight) = TheatreRig.map(f, 0..50, 15..46)

    private fun hits(p: Player, block: () -> Unit): List<Int> {
        val heard = ArrayList<Int>()
        val ear = BossHitListener { _, who, _, damage, _, _ -> if (who === p) heard += damage }
        BossHits.listeners += ear
        try { block() } finally { BossHits.listeners -= ear }
        return heard
    }

    /** On the far side of the tank from it, wherever it is. */
    private fun hide(p: Player, f: Fight) {
        p.location = (24..39).flatMap { x -> (24..39).map { y -> f.local(x, y) } }.first { l -> (l.x - f.base.x !in 29..34 || l.y - f.base.y !in 29..34) && !f.sees(l) }
    }

    @Test fun theWayInLeadsRoundTheTank() = TheatreRig.inRoom<Fight>("bloat-way", Bloat.PLACE, Mode.NORMAL) { p, f ->
        fun walks(from: Location, to: Location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }
        assertTrue(walks(p.location, f.local(41, 31)), "up to the barrier\n${map(f)}")
        assertFalse(walks(f.local(41, 31), f.local(39, 31)), "and not through it\n${map(f)}")
        assertTrue(walks(f.local(39, 31), f.local(24, 31)), "round the tank\n${map(f)}")
        for (i in 0 until Bloat.ROUND) for (dx in 0..4) for (dy in 0..4) f.tile(i).transform(dx, dy, 0).let { t ->
            assertTrue(f.inside(t) && RegionManager.getClippingFlag(t) and 0x12c0100 == 0, "floor under it at step $i\n${map(f)}")
        }
    }

    @Test fun itWalksItsRoundATileATickAndSleepsThirtyThree() = fighting("bloat-round") { p, f ->
        val from = f.step; val way = f.way
        repeat(10) { hide(p, f); go(1) }
        assertEquals(Math.floorMod(from + 10 * way, Bloat.ROUND), f.step)
        assertEquals(f.tile(f.step), f.bloat.location)
        var walked = 10
        while (f.asleep < 0) { hide(p, f); go(1); walked++; assertTrue(walked < 60) }
        assertTrue(walked in 39..53, "$walked") // 39 to 47, and longer only after a turn at its end
        go(Bloat.SLEEP_TICKS - 1)
        assertTrue(f.asleep >= 0)
        hide(p, f); go(1)
        assertTrue(f.asleep < 0)
    }

    @Test fun itsFliesBiteWhoeverItSeesAndTheTankHides() = fighting("bloat-flies") { p, f ->
        hide(p, f)
        assertTrue(f.seenBy().isEmpty())
        p.location = f.bloat.location.transform(2, 7, 0).let { if (f.inside(it)) it else f.bloat.location.transform(2, -3, 0) }
        assertTrue(f.sees(p.location))
        val bare = hits(p) { repeat(200) { f.swarm(f.seenBy()) } }
        assertEquals(10..20, bare.minOrNull()!!..bare.maxOrNull()!!)
        p.prayer.toggle(PrayerType.PROTECT_FROM_MISSILES)
        val prayed = hits(p) { repeat(200) { f.swarm(f.seenBy()) } }
        assertEquals(7..15, prayed.minOrNull()!!..prayed.maxOrNull()!!)
    }

    @Test fun halfDamageWhileItMovesAndItsDefenceBackAtTheStomp() = fighting("bloat-stomp") { p, f ->
        assertEquals(20, f.takes(f.bloat, 41, null))
        f.bloat.skills.lifepoints.let { assertEquals(it, f.takes(f.bloat, it, null), "a blow for all it has left is its last") }
        f.fallAsleep()
        assertEquals(41, f.takes(f.bloat, 41, null))
        f.bloat.skills.setLevel(Skills.DEFENCE, 10)
        p.location = f.bloat.location.transform(2, 0, 0)
        val stomped = hits(p) { go(Bloat.STOMP_TICK) }
        assertEquals(1, stomped.size)
        assertTrue(stomped[0] in 40..80)
        assertEquals(100, f.bloat.skills.getLevel(Skills.DEFENCE))
    }

    @Test fun itRunsFromSixtyToFortyAndTurnsItsPaceAtEachAttackUnderThat() = fighting("bloat-pace") { p, f ->
        fun moved(percent: Int): Int { f.bloat.skills.lifepoints = f.bloat.skills.maximumLifepoints * percent / 100; val at = f.step; hide(p, f); go(1); return Math.floorMod((f.step - at) * f.way, Bloat.ROUND) }
        assertEquals(listOf(1, 2, 2), listOf(80, 60, 41).map(::moved))
        val before = moved(30)
        f.struck(f.bloat, p, BattleState(p, f.bloat))
        assertEquals(3 - before, moved(30))
    }

    @Test fun fleshStunsWhoeverStaysUnderIt() = fighting("bloat-flesh") { p, f ->
        f.fallAsleep(); p.location = f.local(39, 39)
        val hit = hits(p) { f.flesh(listOf(p.location)); go(Bloat.FLESH_TICKS + 1) }
        assertEquals(1, hit.size)
        assertTrue(hit[0] in 30..50 && p.locks.isMovementLocked)
        assertFalse(f.bloat.behavior.canBeAttackedBy(f.bloat, p, CombatStyle.MELEE, false), "nor can they fight")
        go(Bloat.STUN_TICKS + 1)
        assertTrue(f.bloat.behavior.canBeAttackedBy(f.bloat, p, CombatStyle.MELEE, false))
    }

    /** On a world of 400 ms ticks its round, its flesh and its stun last as long as on one of 600. */
    @Test fun aFasterWorldDoesNotHurryIt() {
        val was = ServerConstants.TICK_MS
        ServerConstants.TICK_MS = 400
        try {
            fighting("bloat-fast") { p, f ->
                val from = f.step
                repeat(30) { hide(p, f); go(1) }
                assertEquals(Math.floorMod(from + 20 * f.way, Bloat.ROUND), f.step)
                f.fallAsleep(); p.location = f.local(39, 39)
                val early = hits(p) { f.flesh(listOf(p.location)); go(3) }
                assertEquals(0, early.size, "three ticks here are two of its own")
                assertEquals(1, hits(p) { go(2) }.size)
                go(5); assertTrue(p.locks.isMovementLocked, "stunned for three seconds, not two")
                go(4); assertFalse(p.locks.isMovementLocked)
            }
        } finally { ServerConstants.TICK_MS = was }
    }

    @Test fun itsDeathOpensBothBarriersAndThePassage() = fighting("bloat-death", Mode.ENTRY) { p, f ->
        f.bloat.impactHandler.manualHit(p, 9999, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        go(4)
        assertTrue(f.over)
        assertTrue(f.bloat.isActive, "it lies where it fell")
        go(3)
        assertFalse(f.bloat.isActive)
        for (x in listOf(23, 40)) assertNotEquals(Theatre.BARRIER, getScenery(f.local(x, 31))?.id)
        p.location = f.local(20, 31)
        val way = Pathfinder.find(p, getScenery(f.local(5, 31, 1)) ?: getScenery(f.local(5, 31))!!)
        assertTrue(way.isSuccessful && !way.isMoveNear, "to the passage\n${map(f)}")
    }

    @Test fun inNormalModeTheFallOfTheLastEndsTheRaid() = fighting("bloat-lost") { p, f ->
        Theatre.RoomZone.death(p, null)
        go(2)
        assertNull(Theatre.room(p))
        assertFalse(f.inRoom(p))
    }
}
