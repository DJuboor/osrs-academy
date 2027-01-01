package content

import TestUtils
import content.skill.thieving.Stall
import content.skill.thieving.StallGuards
import content.skill.thieving.StallThiefPulse
import core.api.hasLineOfSight
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** Who sees a theft from a market stall, from where, and what their shout does to it (StallGuards, StallThiefPulse). */
class StallGuardsTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A tile of an open field, no guards near, with nothing on the seven tiles west of it. */
    private val field: Location by lazy {
        (2960..3000).flatMap { x -> (3520..3550).map { y -> Location.create(x, y, 0) } }.first { at ->
            (-7..1).all { dx -> (-1..2).all { dy -> RegionManager.isTeleportPermitted(at.transform(dx, dy, 0)) && RegionManager.getObject(at.transform(dx, dy, 0)) == null } }
        }
    }
    private val guards = ArrayList<NPC>()
    private var thief: Player? = null
    private val built = ArrayList<Scenery>()

    @AfterEach fun clean() {
        guards.forEach { it.properties.combatPulse.stop(); it.clear() }
        thief?.let { it.pulseManager.clear(); (it as AutoCloseable).close() }
        built.forEach { b -> RegionManager.getObject(b.location)?.let { SceneryBuilder.remove(it) } }
    }

    private fun guard(id: Int, at: Location) = NPC.create(id, at).also { it.init(); it.isWalks = false; guards.add(it) }
    private fun thief(name: String, at: Location): Player = TestUtils.getMockPlayer(name).also {
        thief = it; it.location = at
        it.skills.setStaticLevel(Skills.THIEVING, 99); it.skills.setLevel(Skills.THIEVING, 99)
    }
    private fun build(id: Int, at: Location) = Scenery(id, at, 10, 0).also { SceneryBuilder.add(it); built.add(it) }

    private fun steal(p: Player, stall: Scenery, ticks: Int = 4) {
        p.pulseManager.run(StallThiefPulse(p, stall, Stall.forObject(stall)))
        TestUtils.advanceTicks(ticks, false)
    }

    @Test fun aGuardWhoSeesStopsThatTheftAndTheNextWorksWhileHeWalksOver() {
        val stall = build(34383, field.transform(0, 1, 0)) // silk
        val p = thief("stall-seen", field)
        val g = guard(NPCs.GUARD_32, field.transform(-5, 0, 0))
        g.locks.lockMovement(100) // on his way for as long as the test needs
        steal(p, stall)
        assertEquals(0, p.inventory.getAmount(950), "the theft he saw gave silk")
        assertTrue(g.properties.combatPulse.isAttacking, "he didn't come")
        assertSame(p, g.properties.combatPulse.getVictim())
        assertFalse(p.inCombat(), "in combat before he struck")
        steal(p, stall)
        assertEquals(1, p.inventory.getAmount(950), "the next theft gave nothing while he walked over")
    }

    @Test fun nobodyLooksFromFarOffThroughAWallFromAnotherFloorOrInAFight() {
        val p = thief("stall-hidden", field)
        val g = guard(NPCs.GUARD_32, field.transform(-6, 0, 0))
        assertNull(StallGuards.witness(p, Stall.SILK_STALL), "six tiles off")
        g.location = field.transform(-5, 0, 0)
        assertSame(g, StallGuards.witness(p, Stall.SILK_STALL), "five tiles off")
        val wall = build(34383, field.transform(-3, 0, 0)) // another stall between them
        assertNull(StallGuards.witness(p, Stall.SILK_STALL), "behind a stall")
        SceneryBuilder.remove(wall)
        g.properties.combatPulse.attack(p)
        assertNull(StallGuards.witness(p, Stall.SILK_STALL), "already fighting")
        guard(NPCs.GUARD_32, field.transform(-1, 0, 1))
        assertNull(StallGuards.witness(p, Stall.SILK_STALL), "a floor up")
    }

    @Test fun eachKindMindsItsOwnStallsAndTheHighestComes() {
        val p = thief("stall-kinds", field)
        val g = guard(NPCs.GUARD_32, field.transform(-1, 0, 0))
        val k = guard(NPCs.KNIGHT_OF_ARDOUGNE_23, field.transform(-2, 0, 0))
        val pal = guard(NPCs.PALADIN_2256, field.transform(-3, 0, 0))
        val h = guard(NPCs.HERO_21, field.transform(-4, 0, 0))
        assertSame(g, StallGuards.witness(p, Stall.BAKER_STALL))
        assertSame(k, StallGuards.witness(p, Stall.SILK_STALL))
        assertSame(k, StallGuards.witness(p, Stall.FUR_STALL))
        assertSame(pal, StallGuards.witness(p, Stall.SILVER_STALL))
        assertSame(pal, StallGuards.witness(p, Stall.SPICE_STALL))
        assertSame(h, StallGuards.witness(p, Stall.GEM_STALL))
        assertNull(StallGuards.witness(p, Stall.CANDLES))
    }

    @Test fun anUnwatchedTheftNeverFails() {
        val p = thief("stall-alone", field)
        for (i in 1..12) {
            val stall = build(34383, field.transform(0, 1, 0))
            steal(p, stall)
            assertEquals(i, p.inventory.getAmount(950), "theft $i")
        }
    }

    /** The real map: behind Ardougne's east baker's stall, where the baker stands (the OSRS wiki's safe spot), the square's guards see nothing. */
    @Test fun theStallHidesAThiefBehindItFromArdougnesSquare() {
        val stall = RegionManager.getObject(2667, 3310, 0)!!
        assertSame(Stall.BAKER_STALL, Stall.forObject(stall))
        val p = thief("stall-market", field)
        val g = guard(NPCs.GUARD_32, field)
        for (x in 2664..2665) for (y in 3310..3311) {
            g.location = Location.create(x, y, 0)
            p.location = Location.create(2669, 3310, 0)
            assertFalse(hasLineOfSight(g, p), "from $x,$y behind the stall")
            p.location = Location.create(2666, 3310, 0)
            assertTrue(hasLineOfSight(g, p), "from $x,$y before the stall")
        }
    }

    @Test fun everyWatcherComesForTheThief() {
        val p = thief("stall-all", field)
        for (id in StallGuards.watchers(Stall.GEM_STALL).flatMap { it.toList() }) {
            val g = guard(id, field.transform(-3, 0, 0))
            assertTrue(StallGuards.spot(p, Stall.GEM_STALL), "$id saw nothing")
            assertTrue(g.properties.combatPulse.isAttacking, "$id stayed where he was")
            TestUtils.advanceTicks(2, false)
            assertTrue(g.properties.combatPulse.isAttacking, "$id gave up")
            g.properties.combatPulse.stop(); g.clear()
        }
    }

    @Test fun anOwnersCallBringsTheNearestGuardWhoSeesTheThief() {
        val p = thief("stall-called", field)
        val owner = guard(NPCs.SILK_MERCHANT_574, field.transform(-1, 0, 0))
        val far = guard(NPCs.GUARD_32, field.transform(-7, 0, 0))
        StallGuards.called(owner, p)
        assertFalse(far.properties.combatPulse.isAttacking, "six tiles from the merchant")
        val hero = guard(NPCs.HERO_21, field.transform(-4, 0, 0))
        val near = guard(NPCs.GUARD_32, field.transform(-3, 0, 0))
        StallGuards.called(owner, p)
        assertTrue(near.properties.combatPulse.isAttacking, "the nearest stayed")
        assertFalse(hero.properties.combatPulse.isAttacking, "two came")
    }
}
