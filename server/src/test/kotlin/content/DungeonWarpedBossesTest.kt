package content

import TestUtils
import content.minigame.dungeoneering.*
import core.api.forceWalk
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * The Warped bosses' own mechanics (WarpedBosses.kt), each on a floor-60 boss room with the party in it, the boss
 * unaggressive and still so its specials keep out of each test's way.
 */
class DungeonWarpedBossesTest {
    companion object {
        init {
            TestUtils.preTestSetup(); DungeonListeners().defineListeners(); WarpedBossListeners().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen()) // the lava pull's (the class scan registers it)
        }
    }

    private fun withBoss(boss: Boss, tag: String, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == boss }
        val p = TestUtils.getMockPlayer("dgwp-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99 // this world's hitpoints: 2011's life points over ten
            p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
            val d = Dungeon(DungeonSettings(60, 1, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val npc = d.bossMonster!!
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
            TestUtils.advanceTicks(1, false)
            npc.properties.combatPulse.stop()
            assertEquals(boss, d.boss)
            assertEquals(Monsters.BOSS_NAMES.getValue(boss), npc.name.trim())
            body(p, d, npc.fight!!)
        } finally { Dungeon.of(p)?.leave(p, false); p.close() }
    }

    private fun hit(f: BossFight, p: Player, style: CombatStyle, n: Int) = BattleState(p, f.npc).apply { this.style = style; estimatedHit = n }.also { f.hit(it) }

    @Test fun blink_runs_untouchable_till_a_raised_pillar_stops_him() = withBoss(Boss.BLINK, "blink") { p, d, f ->
        val b = f as Blink
        assertTrue(b.rushing)
        // the steam: 2011's 200 to 600 life points are 20 to 60 of our hitpoints (it killed whoever stood near him)
        p.properties.teleportLocation = b.npc.location.transform(1, 0, 0)
        TestUtils.advanceTicks(1, false)
        b.steam()
        TestUtils.advanceTicks(2, false)
        assertTrue(p.skills.lifepoints in 1..79, "steamed and alive: ${p.skills.lifepoints} of 99")
        p.skills.lifepoints = 99
        assertTrue(hit(b, p, CombatStyle.MELEE, 50).estimatedHit <= 0, "untouchable on the run")
        val pillars = FurnishedBosses.find(b, Blink.SUNKEN)
        assertEquals(16, pillars.size)
        b.appear(1, false) // the row through the pillars at y 6, west to east from the portal at x 2
        b.raise(p, pillars.first { it.location == d.map.tile(d.layout.boss, 3, 6) })
        assertNotNull(b.raised)
        b.raise(p, pillars.first { it.location == d.map.tile(d.layout.boss, 9, 9) })
        assertEquals(d.map.tile(d.layout.boss, 3, 6), b.raised!!.location, "one pillar at a time")
        repeat(4) { if (b.rushing) TestUtils.advanceTicks(1, false) }
        assertFalse(b.rushing, "stopped by the pillar")
        assertEquals(d.map.tile(d.layout.boss, 2, 6), b.npc.location, "short of it")
        assertTrue(hit(b, p, CombatStyle.MELEE, 50).estimatedHit > 0, "hurt once stopped")
        // a pillar raised as he dies goes down as any other: his death does not leave the mechanism locked
        TestUtils.advanceTicks(5, false)
        b.raise(p, pillars.first { it.location == d.map.tile(d.layout.boss, 9, 9) })
        assertNotNull(b.raised)
        b.npc.finalizeDeath(p)
        TestUtils.advanceTicks(5, false)
        assertNull(b.raised, "down four ticks on, dead or not")
        b.raise(p, pillars.first { it.location == d.map.tile(d.layout.boss, 6, 3) })
        assertEquals(d.map.tile(d.layout.boss, 6, 3), b.raised?.location, "another raises once he is dead")
    }

    @Test fun gulega_takes_half_and_its_tentacles_leave_whoever_stays_one_life_point() = withBoss(Boss.WARPED_GULEGA, "gulega") { p, _, f ->
        val g = f as WarpedGulega
        assertEquals(50, hit(g, p, CombatStyle.MELEE, 100).estimatedHit)
        // a swing's hit is capped at the life points left before it is halved: at its last one every hit was 0 (seen in game)
        g.npc.skills.lifepoints = 1
        assertEquals(1, hit(g, p, CombatStyle.MELEE, 1).estimatedHit, "a capped hit still finishes it")
        g.npc.skills.lifepoints = g.npc.skills.maximumLifepoints
        g.tentacles(p)
        TestUtils.advanceTicks(8, false)
        assertEquals(1, p.skills.lifepoints, "caught in the middle")
        p.skills.lifepoints = 99
        g.tentacles(p)
        p.properties.teleportLocation = p.location.transform(0, 2, 0)
        TestUtils.advanceTicks(8, false)
        assertEquals(99, p.skills.lifepoints, "ran clear")
        g.died()
        assertFalse(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.GULEGA_D_TO_REST), "caught once")
    }

    @Test fun dreadnaut_s_beam_stops_prayers_and_his_blobs_burn() = withBoss(Boss.DREADNAUT, "dread") { p, _, f ->
        val n = f as Dreadnaut
        p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        n.beam(p)
        TestUtils.advanceTicks(1, false)
        assertTrue(p.prayer.active.isEmpty(), "the beam turns it off")
        repeat(30) { if (n.puddles.isEmpty()) n.splash(p) }
        assertTrue(n.puddles.isNotEmpty())
        TestUtils.advanceTicks(2, false)
        p.properties.teleportLocation = n.puddles.keys.first()
        TestUtils.advanceTicks(1, false)
        p.skills.lifepoints = 99
        TestUtils.advanceTicks(3, false)
        assertTrue(p.skills.lifepoints < 99, "standing in a blob")
    }

    @Test fun hope_devourer_s_aura_and_roar_hurt_and_it_won_t_walk_over_players() = withBoss(Boss.HOPE_DEVOURER, "hope") { p, _, f ->
        val h = f as HopeDevourer
        for (s in AbandonedBosses.COMBAT) p.skills.setStaticLevel(s, 99)
        h.aura()
        TestUtils.advanceTicks(1, false)
        assertTrue(p.skills.lifepoints < 99, "the aura hurts")
        assertTrue(AbandonedBosses.COMBAT.sumOf { p.skills.getLevel(it) } < 5 * 99, "and lowers a stat")
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        h.npc.skills.lifepoints = h.npc.skills.maximumLifepoints / 2
        val lp = p.skills.lifepoints; val its = h.npc.skills.lifepoints
        h.roar()
        TestUtils.advanceTicks(4, false)
        assertTrue(p.skills.lifepoints < lp, "the roar eats the prayed")
        assertTrue(p.prayer.active.isEmpty())
        assertTrue(h.npc.skills.lifepoints > its, "and heals it")
        val from = h.npc.location
        p.properties.teleportLocation = from.transform(2, -1, 0)
        TestUtils.advanceTicks(1, false)
        forceWalk(h.npc, from.transform(0, -3, 0), "dumb")
        TestUtils.advanceTicks(2, false)
        assertEquals(from, h.npc.location, "a player in its way stops it")
    }

    @Test fun world_gorger_s_eyes_cap_its_damage_and_close_instead_of_dying() = withBoss(Boss.WORLD_GORGER_SHUKARHAZH, "gorger") { p, _, f ->
        val g = f as WorldGorger
        assertEquals(3, g.eyes.size)
        p.prayer.toggle(PrayerType.PROTECT_FROM_MISSILES)
        assertEquals(50, hit(g, p, CombatStyle.RANGE, 900).estimatedHit, "all three open")
        val mage = g.eye(CombatStyle.MAGIC)!!
        assertEquals(20, hit(mage, p, CombatStyle.RANGE, 100).estimatedHit, "an eye takes a fifth from the other styles")
        hit(mage, p, CombatStyle.MAGIC, mage.npc.skills.lifepoints + 10)
        assertTrue(mage.closed); assertTrue(mage.npc.isActive)
        assertEquals(150, hit(g, p, CombatStyle.RANGE, 2000).estimatedHit, "one closed")
        assertEquals(10, hit(g, p, CombatStyle.MAGIC, 100).estimatedHit, "a closed eye's style does a tenth")
        g.eye(CombatStyle.MELEE)!!.close()
        assertEquals(2000, hit(g, p, CombatStyle.RANGE, 2000).estimatedHit, "two closed: no cap")
        repeat(47) { TestUtils.advanceTicks(1, false) }
        assertFalse(mage.closed, "it opens again")
    }

    /**
     * The wiki (Kal'Ger the Warmonger, The fight): "Players can use the warped sphere to teleport over the gap"; the
     * fan server's sphere wanders by its tile and sends whoever it passes over to the far side, hurting them.
     */
    @Test fun kal_ger_s_warped_sphere_takes_a_player_over_the_lava() = withBoss(Boss.KALGER_THE_WARMONGER, "sphere") { p, d, f ->
        val k = f as KalGer
        val max = k.npc.skills.maximumLifepoints
        for (form in 2..3) {
            repeat(20) { if (k.swap >= 0) TestUtils.advanceTicks(1, false) }
            k.npc.skills.lifepoints = max * (7 - form) / 6 + 20
            hit(k, p, CombatStyle.MELEE, 40)
            repeat(20) { if (k.swap >= 0) TestUtils.advanceTicks(1, false) }
        }
        assertEquals(3, k.form, "his staff, past the lava")
        val s = k.sphere!!
        val across = d.map.tile(d.layout.boss, 6, 11)
        // standing in its way: it comes over the player's tile
        val at = s.location
        val (dx, dy) = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).first { (x, y) -> (1..2).none { content.minigame.dungeoneering.Bosses.blocked(at.transform(x * it, y * it, 0)) } } // the room may be turned
        p.properties.teleportLocation = at.transform(dx, dy, 0); TestUtils.advanceTicks(1, false)
        s.walkingQueue.reset(); s.walkingQueue.addPath(at.x + 2 * dx, at.y + 2 * dy)
        repeat(12) { if (p.location != across) TestUtils.advanceTicks(1, false) }
        assertEquals(across, p.location, "over the gap, the sphere passing over him")
        assertTrue(p.skills.lifepoints < 99, "hurt by its touch")
        // walking onto it where it stands
        p.skills.lifepoints = 99
        s.walkingQueue.reset(); s.isWalks = false
        p.properties.teleportLocation = s.location.transform(0, 1, 0); TestUtils.advanceTicks(1, false)
        p.walkingQueue.reset(); p.walkingQueue.addPath(s.location.x, s.location.y)
        repeat(12) { if (p.location != across) TestUtils.advanceTicks(1, false) }
        assertEquals(across, p.location, "over the gap, walking onto it")
    }

    @Test fun kal_ger_caps_hits_and_takes_his_weapons_off_the_walls() = withBoss(Boss.KALGER_THE_WARMONGER, "kalger") { p, d, f ->
        val k = f as KalGer
        assertNotNull(k.sphere)
        assertTrue(hit(k, p, CombatStyle.MELEE, 100).estimatedHit <= 0, "untouchable while he leaps in")
        repeat(20) { if (k.swap >= 0) TestUtils.advanceTicks(1, false) }
        assertEquals(-1, k.swap); assertEquals(1, k.form)
        val max = k.npc.skills.maximumLifepoints
        k.npc.skills.lifepoints = 100 * max
        assertEquals(50, hit(k, p, CombatStyle.MELEE, 900).estimatedHit, "capped at 50")
        k.npc.skills.lifepoints = max * 5 / 6 + 20
        assertEquals(20, hit(k, p, CombatStyle.MELEE, 40).estimatedHit, "a sixth, then his weapon")
        assertNotNull(k.weaponOf(2), "the longsword on its wall")
        repeat(20) { if (k.swap >= 0) TestUtils.advanceTicks(1, false) }
        assertEquals(2, k.form)
        assertNull(k.weaponOf(2), "taken")
        assertEquals("Kal'Ger the Warmonger", k.npc.name.trim())
        p.skills.lifepoints = 99
        k.startPull()
        repeat(12) { TestUtils.advanceTicks(1, false) }
        assertEquals(0, k.pull)
        assertTrue(p.skills.lifepoints in 1 until 99, "thrown in the lava, and out alive")
        assertEquals(1, Bosses.gap(k.npc, p.location), "out beside him: ${p.location} by ${k.npc.location}")
        // the throw is timed in client cycles, so on a 100 ms world it lands ticks later: seen on the dev world, the
        // landing put the player back in the lava after he had been set beside him
        val tickMs = core.ServerConstants.TICK_MS
        try {
            core.ServerConstants.TICK_MS = 100
            p.skills.lifepoints = 99 // the first pull's burns are still on them: a second lot could kill, and the start room is no place beside him
            k.startPull()
            val lava = d.map.tile(d.layout.boss, 9, 8)
            var thrown = false
            repeat(30) { TestUtils.advanceTicks(1, false); if (p.location == lava) thrown = true }
            assertTrue(thrown, "in the lava")
            assertEquals(0, k.pull)
            assertNotEquals(lava, p.location, "out of the lava on a fast clock")
            assertEquals(1, Bosses.gap(k.npc, p.location), "beside him: ${p.location} by ${k.npc.location}")
        } finally { core.ServerConstants.TICK_MS = tickMs }
    }
}
