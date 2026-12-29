package content.minigame

import TestUtils
import content.minigame.theatreofblood.Maiden
import content.minigame.theatreofblood.Maiden.Fight
import content.minigame.theatreofblood.Theatre
import content.minigame.theatreofblood.Theatre.Mode
import core.api.getScenery
import core.api.registerTimer
import core.api.spawnTimer
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The Maiden of Sugadinti (content.minigame.theatreofblood.Maiden): her room, her attacks, and what comes to heal her. */
class MaidenTest {
    private fun go(n: Int) = TheatreRig.go(n)
    private fun inRoom(name: String, mode: Mode, block: (Player, Fight) -> Unit) = TheatreRig.inRoom(name, Maiden.PLACE, mode, block)
    private fun fighting(name: String, mode: Mode, block: (Player, Fight) -> Unit) = TheatreRig.fighting(name, Maiden.PLACE, mode, block)
    private fun map(f: Fight) = TheatreRig.map(f, 20..92, 15..46)

    @Test fun sheIsDrawnFromTheEntrance() = TheatreRig.inRoom<Fight>("maiden-far", Maiden.PLACE, Mode.NORMAL) { p, f ->
        p.session.clientInfo = core.game.node.entity.player.info.ClientInfo(0, 0, 765, 503).also { it.capabilities = "PLCZ" }
        p.location = f.back
        Assertions.assertFalse(p.location.withinMaxnormDistance(f.maiden.location, 15))
        core.game.world.update.NPCRenderer.render(p)
        Assertions.assertFalse(f.maiden in p.renderInfo.localNPCs, "nothing an older client can't read")
        p.session.clientInfo.capabilities += "F"
        core.game.world.update.NPCRenderer.render(p)
        Assertions.assertTrue(f.maiden in p.renderInfo.localNPCs)
    }

    @Test fun theWayInLeadsToTheBarrierAndTheBarrierToHer() = inRoom("maiden-way", Mode.NORMAL) { p, f ->
        fun walks(from: Location, to: Location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }
        Assertions.assertEquals(f.local(83, 43), p.location, "at the top of the hall's steps")
        Assertions.assertTrue(listOf(83 to 43, 78 to 34, 62 to 30, 50 to 30).zipWithNext().all { (a, b) -> walks(f.local(a.first, a.second), f.local(b.first, b.second)) }, "down them and along the corridor to the barrier\n${map(f)}")
        Assertions.assertTrue((f.observe(p)["barrier"] as Map<*, *>).let { it["x"] == f.local(49, 30).x && it["y"] in (29..32).map { y -> f.local(49, y).y } }, "an agent is told where it is")
        Assertions.assertFalse(walks(f.local(50, 30), f.local(48, 30)), "and not through it")
        for (y in 29..32) Assertions.assertEquals(Theatre.BARRIER, getScenery(f.local(49, y))?.id)
        Assertions.assertTrue(Theatre.BARRIER <= 0xFFFF, "a client's click holds the id in 16 bits")
        Assertions.assertTrue(walks(f.local(48, 30), f.local(32, 30)), "from the barrier to her side")
        Assertions.assertEquals(core.game.world.map.Direction.EAST, f.maiden.direction, "facing the way in")
        for ((x, y) in Maiden.NORTH + Maiden.SOUTH) for (dx in 0..1) for (dy in 0..1) Assertions.assertTrue(RegionManager.isTeleportPermitted(f.local(x + dx, y + dy)), "the floor before the gate at $x,$y")
    }

    @Test fun hitpointsAndHitsGoByTheTeamAndTheMode() {
        Assertions.assertEquals(listOf(2625, 2625, 2625, 3062, 3500), (1..5).map { (3500 * Theatre.share(Mode.NORMAL, it)).toInt() })
        Assertions.assertEquals(listOf(500, 950, 1350, 1700, 2000), (1..5).map { (2000 * Theatre.share(Mode.ENTRY, it)).toInt() })
        Assertions.assertEquals(listOf(36, 40, 43), (0..2).map { Maiden.tornadoMax(Mode.NORMAL, it) })
        Assertions.assertEquals(18, Maiden.tornadoMax(Mode.ENTRY, 0))
    }

    @Test fun aLogoutLeadsBackToWhereOneCameFromThoughEnteredTwice() = TestUtils.getMockPlayer("maiden-twice").use { p ->
        p.location = Location.create(3677, 3219, 0)
        Theatre.enter(p, Mode.ENTRY, Maiden.PLACE); TheatreRig.land(p)
        val r = Theatre.enter(p, Mode.ENTRY, content.minigame.theatreofblood.Bloat.PLACE); TheatreRig.land(p)
        try {
            p.logoutListeners.values.toList().forEach { it(p) }
            Assertions.assertEquals(Location.create(3677, 3219, 0), p.location)
        } finally { r.raid.end() }
    }

    @Test fun theFirstThroughTheBarrierStartsTheFight() = inRoom("maiden-start", Mode.ENTRY) { p, f ->
        go(15)
        Assertions.assertFalse(f.started)
        Assertions.assertEquals(99, p.skills.lifepoints)
        p.location = f.local(50, 30)
        f.pass(p)
        Assertions.assertTrue(f.started)
        Assertions.assertEquals(f.local(48, 30), p.properties.teleportLocation)
        Assertions.assertEquals(content.boss.hitpoints(500, platform.scaling.Scaling.attackSpeed(p)), f.maiden.skills.lifepoints)
    }

    /** Two bunched lanes from the third gates take 11 ticks to meet, as the raid's strategies say; the healer then heals her twice what it has left. */
    @Test fun aMatomenosWalksStraightToHerAndHealsHer() = fighting("maiden-heal", Mode.NORMAL) { p, f ->
        p.location = f.local(55, 30) // out of her reach
        f.maiden.skills.lifepoints = f.maiden.skills.maximumLifepoints * 9 / 10 // over her first threshold
        f.call()
        val all = f.matomenos.toList()
        Assertions.assertEquals(2, all.size, "two for one player")
        for ((n, at) in all.zip(listOf(46 to 41, 46 to 19))) n.location = f.local(at.first, at.second)
        all[1].let { registerTimer(it, spawnTimer("frozen", 100, true)) }
        go(11)
        Assertions.assertEquals(f.local(35, 30), all[0].location, "eleven ticks: level with her")
        all[0].skills.lifepoints = 60
        val before = f.maiden.skills.lifepoints
        go(6)
        Assertions.assertEquals(before + 120, f.maiden.skills.lifepoints)
        Assertions.assertEquals(1, f.healed)
        Assertions.assertEquals(f.local(46, 19), all[1].location, "the frozen one stays")
    }

    @Test fun aBonusOf140AlwaysHoldsAMatomenos() = fighting("maiden-hold", Mode.NORMAL) { p, f ->
        f.call()
        val ice = content.skill.magic.IceSpells(); val n = f.matomenos.first()
        p.skills.setStaticLevel(Skills.MAGIC, 99); p.skills.setLevel(Skills.MAGIC, 99)
        fun chance(bonus: Int): Double? { p.properties.bonuses[3] = bonus; return Maiden.holdChance(p, n, ice) }
        Assertions.assertEquals(1.0, chance(140)); Assertions.assertEquals(64.0 / 204, chance(0)!!, 1e-9)
        Assertions.assertNull(Maiden.holdChance(p, f.maiden, ice))
    }

    @Test fun matomenosComeAtEachThresholdAndHerFormFollows() = fighting("maiden-forms", Mode.NORMAL) { p, f ->
        p.location = f.local(55, 30)
        val most = f.maiden.skills.maximumLifepoints
        for ((i, percent) in Maiden.THRESHOLDS.withIndex()) {
            f.maiden.skills.lifepoints = most * percent / 100
            go(1)
            Assertions.assertEquals(Maiden.FORMS[i + 1], f.maiden.id)
            Assertions.assertEquals(most, f.maiden.skills.maximumLifepoints)
            Assertions.assertEquals(2, f.matomenos.size)
            f.matomenos.forEach { it.clear() }
        }
    }

    @Test fun bloodUnderfootHurtsAndHealsHer() = fighting("maiden-blood", Mode.NORMAL) { p, f ->
        p.location = f.local(40, 30)
        f.maiden.skills.lifepoints -= 100
        val before = f.maiden.skills.lifepoints
        f.land(listOf(p.location))
        go(1)
        Assertions.assertEquals(89, p.skills.lifepoints)
        Assertions.assertEquals(94.0, p.skills.prayerPoints, 0.01)
        Assertions.assertEquals(before + 10, f.maiden.skills.lifepoints)
        p.location = f.local(44, 30)
        go(1)
        Assertions.assertEquals(89, p.skills.lifepoints, "off it")
    }

    @Test fun aThrowReachesEveryPlayerAndTwoTilesMoreAndRestsHer() = fighting("maiden-throw", Mode.NORMAL) { p, f ->
        p.location = f.local(40, 30)
        f.throwBlood(listOf(p))
        go(Maiden.BLOOD_TICKS)
        val tiles = f.blood.filter { it.splat }.map { it.tile }
        Assertions.assertEquals(3, tiles.size)
        Assertions.assertTrue(f.local(40, 30) in tiles)
        Assertions.assertEquals(Maiden.BLOOD_REST, f.rest)
    }

    @Test fun protectFromMagicHalvesTheTornado() = fighting("maiden-tornado", Mode.NORMAL) { p, f ->
        p.location = f.local(40, 30)
        val heard = ArrayList<Int>()
        val ear = content.boss.BossHitListener { _, who, _, damage, _, _ -> if (who === p) heard += damage }
        content.boss.BossHits.listeners += ear
        try {
            repeat(300) { f.tornado(listOf(p)) }
            Assertions.assertTrue(heard.maxOrNull()!! in 30..36)
            heard.clear()
            p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            repeat(300) { f.tornado(listOf(p)) }
            Assertions.assertTrue(heard.maxOrNull()!! in 14..18)
        } finally { content.boss.BossHits.listeners -= ear }
    }

    @Test fun aBloodSpawnLeavesATrail() = fighting("maiden-spawn", Mode.NORMAL) { p, f ->
        p.location = f.local(55, 30)
        repeat(400) { if (f.spawns.isEmpty()) f.land(listOf(f.local(40, 36))) }
        Assertions.assertEquals(1, f.spawns.size)
        go(12)
        val trail = f.blood.filter { !it.splat }.map { it.tile }
        Assertions.assertTrue(trail.size in 6..12, "$trail")
        Assertions.assertTrue(trail.all { f.inside(it) })
    }

    @Test fun aWipeStartsTheRoomAfresh() = fighting("maiden-wipe", Mode.ENTRY) { p, f ->
        val full = f.maiden.skills.lifepoints
        f.maiden.skills.lifepoints = 100
        val first = f.maiden
        Theatre.RoomZone.death(p, null)
        Assertions.assertEquals(f.local(55, 30), p.properties.teleportLocation, "behind the barrier")
        go(1)
        Assertions.assertNotSame(first, f.maiden)
        Assertions.assertFalse(f.started)
        Assertions.assertTrue(f.fallen.isEmpty())
        p.location = p.properties.teleportLocation
        f.pass(p)
        Assertions.assertEquals(full, f.maiden.skills.lifepoints)
    }

    @Test fun herDeathOpensTheWay() = fighting("maiden-death", Mode.ENTRY) { p, f ->
        f.call()
        f.maiden.impactHandler.manualHit(p, 9999, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        go(1)
        Assertions.assertTrue(f.over)
        Assertions.assertEquals(Maiden.DYING, f.maiden.id)
        Assertions.assertTrue(f.matomenos.isEmpty())
        Assertions.assertNull(getScenery(f.local(49, 30)))
        go(12)
        Assertions.assertTrue(f.inRoom(p) && p.skills.lifepoints == 99)
        p.location = f.local(43, 24)
        val way = Pathfinder.find(p, getScenery(f.local(40, 6, 1)) ?: getScenery(f.local(40, 6))!!)
        Assertions.assertTrue(way.isSuccessful && !way.isMoveNear, "to the passage\n${TheatreRig.map(f, 20..63, 0..45)}")
        f.goOn(p)
        Assertions.assertEquals("bloat", Theatre.room(p)!!.place.key)
        Assertions.assertSame(f.raid, Theatre.room(p)!!.raid)
    }
}
