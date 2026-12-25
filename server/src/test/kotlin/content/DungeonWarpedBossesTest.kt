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

    /** Blink's pillar at template tile ([x], [y]). */
    private fun pillar(b: Blink, x: Int, y: Int) = FurnishedBosses.find(b, Blink.SUNKEN).first { it.location == b.dungeon.map.tile(b.npc.room, x, y) }

    /** Blink stopped in the row at y 6, at x 5, before its second pillar. */
    private fun stop(b: Blink, p: Player) {
        b.appear(1)
        b.raise(p, pillar(b, 6, 6))
        repeat(6) { if (b.rushing) TestUtils.advanceTicks(1, false) }
        assertFalse(b.rushing, "stopped by the pillar")
    }

    @Test fun blink_runs_untouchable_till_a_raised_pillar_stops_him() = withBoss(Boss.BLINK, "blink") { p, d, f ->
        val b = f as Blink
        assertTrue(b.rushing)
        assertEquals(Dg.npc634(Blink.RUNNER), b.npc.updateMasks.academySynced(core.game.world.update.flag.EntityFlag.TypeSwap), "no level and no Attack option on the run")
        assertTrue(hit(b, p, CombatStyle.MELEE, 50).estimatedHit <= 0, "untouchable on the run")
        assertFalse(b.npc.isAttackable(p, CombatStyle.MELEE, true)); assertEquals(0, b.takes(20, null))
        assertEquals(16, FurnishedBosses.find(b, Blink.SUNKEN).size)
        b.raise(p, pillar(b, 3, 3))
        assertNull(b.raised, "the south-western one is broken")
        b.appear(1) // the row through the pillars at y 6, from the portal at x 2
        b.raise(p, pillar(b, 3, 6))
        assertNotNull(b.raised)
        b.raise(p, pillar(b, 9, 9))
        assertEquals(d.map.tile(d.layout.boss, 3, 6), b.raised!!.location, "one pillar at a time")
        repeat(6) { if (b.rushing) TestUtils.advanceTicks(1, false) }
        assertFalse(b.rushing, "stopped by the pillar")
        assertNull(b.npc.updateMasks.academySynced(core.game.world.update.flag.EntityFlag.TypeSwap), "himself again")
        assertEquals(d.map.tile(d.layout.boss, 3, 7), b.npc.location, "thrown out of the portal, beside the pillar")
        assertTrue(hit(b, p, CombatStyle.MELEE, 50).estimatedHit > 0, "hurt once stopped")
        assertTrue(b.npc.isAttackable(p, CombatStyle.MELEE, false))
        TestUtils.advanceTicks(Blink.STANDS_UP - 4, false)
        assertNotNull(b.raised, "it stands eight ticks")
        TestUtils.advanceTicks(3, false)
        assertNull(b.raised)
        assertEquals(16, FurnishedBosses.find(b, Blink.SUNKEN).size, "all sunk again")
        // a pillar raised as he dies goes down as any other: his death does not leave the mechanism locked
        b.raise(p, pillar(b, 9, 9))
        assertNotNull(b.raised)
        b.npc.finalizeDeath(p)
        TestUtils.advanceTicks(Blink.STANDS_UP + 1, false)
        assertNull(b.raised, "down again, dead or not")
        b.raise(p, pillar(b, 6, 3))
        assertEquals(d.map.tile(d.layout.boss, 6, 3), b.raised?.location, "another raises once he is dead")
    }

    @Test fun blink_runs_one_way_and_steams_once_a_run() = withBoss(Boss.BLINK, "blinkrun") { p, d, f ->
        val b = f as Blink
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 14) // out of the way
        val starts = HashSet<core.game.world.map.Location>()
        val lines = (0..7).map { l -> (0..11).map { b.at(it, l) } }
        var runs = 0; var at = b.npc.location; var i = -1; var line = -1
        repeat(1200) {
            p.skills.lifepoints = 99
            TestUtils.advanceTicks(1, false)
            assertTrue(b.rushing)
            if (b.npc.location != at) {
                val from = at; at = b.npc.location
                val l = (0..7).firstOrNull { from in lines[it] && at in lines[it] && from == lines[it][maxOf(0, lines[it].indexOf(at) - if (at == lines[it][11]) lines[it].indexOf(at) - lines[it].indexOf(from) else 2)] }
                if (lines.any { it[0] == at }) { starts += at; runs++; i = 0; line = lines.indexOfFirst { it[0] == at } }
                else { assertNotNull(l, "from $from to $at"); assertTrue(lines[line].indexOf(at) > i, "on along his line"); i = lines[line].indexOf(at) }
            }
        }
        assertEquals(8, starts.size, "every line, from its west or south end")
        println("blink: $runs runs in 1200 ticks, steamed ${b.steamed}")
        assertTrue(runs in 95..125 && b.steamed in runs - 1..runs)
    }

    @Test fun blink_stopped_at_any_portal_can_be_reached() = withBoss(Boss.BLINK, "blinkwall") { p, d, f ->
        for (l in 1..7) if (l != 4) { // the south-western pillar, broken, is the first of lines 0 and 4
            val b = Blink(f.npc).also { f.npc.fight = it }
            b.appear(l)
            b.raise(p, FurnishedBosses.find(b, Blink.SUNKEN).first { it.location == b.at(1, l) })
            repeat(6) { if (b.rushing) TestUtils.advanceTicks(1, false) }
            TestUtils.advanceTicks(1, false)
            assertFalse(b.rushing, "line $l: ${b.raised?.location} ${b.at(0, l)} ${b.npc.location}")
            assertNotEquals(b.at(0, l), b.npc.location)
            assertTrue(listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).any { (x, y) -> Bosses.step(b.npc.location, x, y) != null }, "line $l, at ${b.npc.location}")
            assertFalse(Bosses.blocked(b.npc.location))
            TestUtils.advanceTicks(Blink.STANDS_UP, false)
        }
    }

    @Test fun blink_s_steam_is_halved_by_protect_from_missiles_alone_and_stopped_by_a_pillar() = withBoss(Boss.BLINK, "blinksteam") { p, d, f ->
        val b = f as Blink
        fun steam(x: Int, y: Int): Int {
            p.properties.teleportLocation = d.map.tile(d.layout.boss, x, y); TestUtils.advanceTicks(1, false)
            p.skills.lifepoints = 99; b.steam(d.map.tile(d.layout.boss, 5, 6)); TestUtils.advanceTicks(2, false)
            return 99 - p.skills.lifepoints
        }
        b.appear(3) // he runs elsewhere, along the north
        fun hits() = (1..12).map { b.appear(3); steam(7, 6) }
        assertTrue(hits().all { it in 20..60 })
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        assertTrue(hits().also { assertTrue(it.max() > 30, "$it") }.all { it in 20..60 }, "Protect from Magic does nothing")
        p.prayer.toggle(PrayerType.PROTECT_FROM_MISSILES)
        assertTrue(hits().all { it in 10..30 }, "Protect from Missiles halves it")
        assertEquals(0, steam(10, 6), "five tiles off")
        b.appear(3)
        b.raise(p, pillar(b, 6, 6))
        assertEquals(0, steam(7, 6), "behind the pillar")
        assertTrue(steam(5, 8) > 0, "beside it is not behind it")
    }

    @Test fun blink_lies_a_while_and_runs_again_at_90_70_and_40_percent() = withBoss(Boss.BLINK, "blinklp") { p, _, f ->
        val b = f as Blink
        val most = b.npc.skills.maximumLifepoints
        for (percent in Blink.RUNS_AT) {
            stop(b, p)
            b.npc.skills.lifepoints = most * percent / 100 + 1
            TestUtils.advanceTicks(20, false)
            assertFalse(b.rushing, "above $percent%")
            b.npc.skills.lifepoints = most * percent / 100
            TestUtils.advanceTicks(1, false)
            assertTrue(b.rushing, "at $percent%")
        }
        stop(b, p)
        b.npc.skills.lifepoints = 1
        TestUtils.advanceTicks(20, false)
        assertFalse(b.rushing, "never after")
    }

    @Test fun blink_s_kapow_goes_through_prayer_but_not_a_pillar() = withBoss(Boss.BLINK, "blinkpow") { p, d, f ->
        val b = f as Blink
        stop(b, p) // at 5, 6
        fun kapow(x: Int, y: Int, meanwhile: () -> Unit = {}): Int {
            p.properties.teleportLocation = d.map.tile(d.layout.boss, x, y); TestUtils.advanceTicks(1, false)
            p.skills.lifepoints = 99; b.warn(); meanwhile()
            TestUtils.advanceTicks(Blink.WARNING - 1, false)
            assertEquals(99, p.skills.lifepoints, "a warning first")
            TestUtils.advanceTicks(3, false)
            return 99 - p.skills.lifepoints
        }
        TestUtils.advanceTicks(Blink.STANDS_UP, false)
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        (1..10).map { kapow(6, 9) }.let { all -> assertTrue(all.all { it in 49..74 }, "$all") }
        assertEquals(0, kapow(7, 6) { b.raise(p, pillar(b, 6, 6)) }, "behind a raised pillar")
        TestUtils.advanceTicks(Blink.STANDS_UP, false)
        assertEquals(0, kapow(8, 13), "in the alcove")
        p.setAttribute("vengeance", true)
        val lp = b.npc.skills.lifepoints
        assertTrue(kapow(6, 9) > 0)
        assertTrue(b.npc.skills.lifepoints < lp, "Vengeance answers it")
        // he runs off as he shouts: it comes all the same
        assertTrue(kapow(6, 9) { b.npc.skills.lifepoints = 1 } > 0)
        assertTrue(b.rushing)
    }

    /** A fight of [ticks] ticks, Blink stopped; each tick's damage to the player, who stands still. */
    private fun fight(b: Blink, p: Player, ticks: Int, x: Int, y: Int, prayer: PrayerType? = null, at: () -> core.game.world.map.Location = { b.dungeon.map.tile(b.npc.room, x, y) }): List<Int> {
        p.properties.teleportLocation = at()
        TestUtils.advanceTicks(1, false)
        prayer?.let { p.prayer.toggle(it) }
        b.npc.attack(p)
        val hits = ArrayList<Int>()
        repeat(ticks) {
            p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
            TestUtils.advanceTicks(1, false)
            hits += 99 - p.skills.lifepoints
        }
        return hits
    }

    @Test fun blink_fights_in_all_his_ways_every_three_ticks() = withBoss(Boss.BLINK, "blinkfight") { p, d, f ->
        val b = f as Blink
        val level = b.npc.definition.combatLevel
        for (s in listOf(Skills.DEFENCE, Skills.MAGIC)) p.skills.setStaticLevel(s, 1)
        stop(b, p); TestUtils.advanceTicks(Blink.DOWN, false)
        val hits = fight(b, p, 2000, 8, 8) + b.npc.location.let { at -> fight(b, p, 1000, 8, 8, null) { listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).firstNotNullOf { (x, y) -> Bosses.step(at, x, y) } } } // across the room, and beside him
        println("blink level $level, life ${b.npc.skills.maximumLifepoints}, most ${CombatStyle.values().take(3).map { Blink.most(it, level) }}: ${b.done}, ${hits.count { it > 0 }} hits, most ${hits.max()}, ${hits.sum()} in 3000 ticks")
        for (m in Blink.Move.values()) assertTrue((b.done[m] ?: 0) > 0, "$m: ${b.done}")
        // each Kapow takes eight ticks, all else three
        val time = b.done.entries.sumOf { (m, n) -> if (m == Blink.Move.KAPOW) 8 * n else 3 * n }
        assertTrue(time in 2700..3060, "he keeps at it: $time of 3000 ticks, ${b.done}")
        assertTrue(b.done.getValue(Blink.Move.KAPOW) in 40..110)
        assertFalse(b.rushing)
    }

    @Test fun blink_is_told_off_by_prayer_but_for_his_magic_in_your_face() = withBoss(Boss.BLINK, "blinkpray") { p, _, f ->
        val b = f as Blink
        val magic = Blink.most(CombatStyle.MAGIC, b.npc.definition.combatLevel)
        stop(b, p); TestUtils.advanceTicks(Blink.DOWN, false)
        val hits = fight(b, p, 1500, 8, 8, PrayerType.PROTECT_FROM_MAGIC)
        assertTrue(hits.any { it in 1..magic })
        assertTrue(b.done.getValue(Blink.Move.IN_YOUR_FACE) > 0)
    }

    @Test fun blink_falls_to_one_who_raises_pillars_on_his_own_runs() = withBoss(Boss.BLINK, "blinkkill") { p, d, f ->
        val b = f as Blink
        for (s in listOf(Skills.ATTACK, Skills.STRENGTH)) p.skills.setStaticLevel(s, 99)
        b.npc.isAggressive = true
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 8, 8)
        var stops = 0; var ticks = 0; var idle = 0; var longest = 0; var was = true; var moves = 0
        while (ticks < 4000 && b.npc.isActive && b.npc.skills.lifepoints > 0) {
            ticks++; p.skills.lifepoints = 99
            if (b.rushing && !b.npc.isInvisible) (0..7).firstOrNull { b.at(0, it) == b.npc.location }?.let { l ->
                if (b.raised == null) b.raise(p, FurnishedBosses.find(b, Blink.SUNKEN).first { it.location == b.at(4, l) })
            }
            TestUtils.advanceTicks(1, false)
            if (was && !b.rushing) stops++
            was = b.rushing
            val n = b.done.values.sum(); idle = if (b.rushing || n != moves) 0 else idle + 1; moves = n; longest = maxOf(longest, idle)
            if (!b.rushing && !p.properties.combatPulse.isAttacking) p.attack(b.npc)
        }
        println("blink: killed in $ticks ticks, stopped $stops times, ${b.done}, steamed ${b.steamed}, longest pause $longest")
        assertTrue(ticks < 4000)
        assertEquals(4, stops, "stopped once at first and once after each of his three runs")
        assertTrue(longest <= 15, "$longest")
    }

    @Test fun blink_s_portal_knives_hit_where_you_stood() = withBoss(Boss.BLINK, "blinkknife") { p, d, f ->
        val b = f as Blink
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        stop(b, p); TestUtils.advanceTicks(Blink.STANDS_UP, false)
        val most = Blink.most(CombatStyle.RANGE, b.npc.definition.combatLevel)
        fun knives(moves: Boolean): Int {
            var hits = 0
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 8, 8); TestUtils.advanceTicks(1, false)
            b.portalKnives()
            repeat(8) { i ->
                p.skills.lifepoints = 99
                if (moves) p.properties.teleportLocation = d.map.tile(d.layout.boss, 5 + 3 * (i % 3), 8)
                TestUtils.advanceTicks(1, false)
                val lost = 99 - p.skills.lifepoints
                assertTrue(lost <= most); if (lost > 0) hits++
            }
            return hits
        }
        val still = (1..20).sumOf { knives(false) }; val moving = (1..20).sumOf { knives(true) }
        println("blink: portal knives hit $still times of 60 standing still, $moving moving")
        assertTrue(still > 20); assertTrue(moving < still / 2)
    }

    @Test fun blink_stands_on_his_spot_however_his_room_is_turned() {
        for (turns in 0..3) assertEquals(DungeonPlan.turnTile(5, 6, turns), DungeonMap.turnSized(5, 6, 1, 1, turns))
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

    /** Dreadnaut on a floor of [party], his room turned [turns] times (or as it falls), no brutes about him. */
    private fun withDreadnaut(tag: String, party: Int = 1, turns: Int? = null, body: (List<Player>, Dungeon, Dreadnaut) -> Unit) {
        val ps = (1..party).map { TestUtils.getMockPlayer("dgdn-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in listOf(Skills.HITPOINTS, Skills.PRAYER, Skills.MAGIC)) p.skills.setStaticLevel(s, 99)
                p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
            }
            val s = DungeonSettings(60, 1, DungeonSize.SMALL, party)
            val d = (0L..10_000L).asSequence().filter { Dungeon.pickBoss(60, it) == Boss.DREADNAUT }.map { Dungeon(s, ps, it) }
                .first { turns == null || it.plan.getValue(it.layout.boss).turns == turns }.also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val n = d.bossMonster!!.fight as Dreadnaut
            n.npc.isAggressive = false; n.npc.isWalks = false
            n.brutes.forEach { it.clear() }; n.brutes.clear()
            for (p in ps) p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
            TestUtils.advanceTicks(1, false)
            body(ps, d, n)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    private fun Player.to(l: core.game.world.map.Location) { properties.teleportLocation = l; TestUtils.advanceTicks(1, false) }

    @Test fun dreadnaut_attacks_every_five_ticks_and_prayer_only_softens_his_maul() = withDreadnaut("fight") { (p), _, n ->
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        /** What his mauls took, tick by tick, and how many: a beam's blow left out, and the two after it, no prayer against them. */
        fun fight(ticks: Int, prayer: Boolean): Pair<List<Int>, Int> {
            val hits = ArrayList<Int>(); var beams = 0; var beamed = -20; var mauls = 0; var counted = 0
            n.npc.properties.combatPulse.stop(); TestUtils.advanceTicks(12, false) // the last beam worn off
            n.puddles.clear(); n.done.clear()
            p.to(n.npc.location.transform(-1, 0, 0))
            n.npc.attack(p)
            repeat(ticks) {
                p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
                if (prayer && !p.hasProtectionPrayer(CombatStyle.MELEE) && p !in n.noProtection) p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
                n.puddles.clear() // his blows alone
                TestUtils.advanceTicks(1, false)
                val b = n.done[Dreadnaut.Move.BEAM] ?: 0
                if (b > beams) { beams = b; beamed = it }
                val m = n.done[Dreadnaut.Move.MAUL] ?: 0
                if (it - beamed > 11) { hits += 99 - p.skills.lifepoints; counted += m - mauls }
                mauls = m
            }
            return hits to counted
        }
        val (plain, mauls) = fight(1500, false); val swings = n.done.toString(); val each = plain.sum() / mauls.toDouble()
        assertEquals(5, n.npc.properties.attackSpeed)
        assertTrue(n.done.values.sum() in 290..301, "one in five ticks: $swings")
        assertTrue(n.done.getValue(Dreadnaut.Move.BEAM) in 35..90, swings)
        assertNull(n.done[Dreadnaut.Move.SCREAM], "nobody ran")
        assertTrue(plain.max() in n.most - 2..n.most, "${plain.max()} of ${n.most}")
        val (prayed, softened) = fight(3000, true); val eased = prayed.sum() / softened.toDouble()
        println("dreadnaut level ${n.npc.definition.combatLevel}, life ${n.npc.skills.maximumLifepoints}, most ${n.most} and ${n.mostRanged}: $swings, $each a maul; prayed against ${n.done}, $eased a maul")
        assertTrue(prayed.max() in 9..(n.most * Dreadnaut.PRAYED).toInt(), "${prayed.max()}"); assertTrue(eased / each in 0.35..0.8, "$eased of $each")
        assertEquals(0, n.splashed, "no goo flies with nobody else there")
    }

    @Test fun dreadnaut_screams_at_whoever_keeps_out_of_his_reach_and_not_behind_him() = withDreadnaut("run", 2) { (p, q), d, n ->
        // round and round the room, two tiles a tick, as a player runs
        val ring = (3..12).map { it to 3 } + (4..12).map { 12 to it } + (11 downTo 3).map { it to 12 } + (11 downTo 4).map { 3 to it }
        q.to(d.map.tile(d.layout.boss, 7, 2))
        n.npc.attack(p)
        var at = 0; var drained = 0; var hurt = 0; var screams = 0
        repeat(1200) {
            p.skills.lifepoints = 99; q.skills.lifepoints = 99; n.puddles.clear()
            p.skills.setLevel(Skills.MAGIC, 99); q.skills.setLevel(Skills.MAGIC, 99)
            at = (at + 2) % ring.size
            p.properties.teleportLocation = d.map.tile(d.layout.boss, ring[at].first, ring[at].second)
            if (n.target() !== p && (n.done[Dreadnaut.Move.SCREAM] ?: 0) == screams) n.npc.attack(p)
            screams = n.done[Dreadnaut.Move.SCREAM] ?: 0
            val maul = n.done[Dreadnaut.Move.MAUL]
            TestUtils.advanceTicks(1, false)
            val lost = 99 - p.skills.getLevel(Skills.MAGIC)
            if (lost > 0) { drained += lost; hurt += 99 - p.skills.lifepoints; if (n.done[Dreadnaut.Move.MAUL] == maul) assertTrue(99 - p.skills.lifepoints >= lost, "a level a life point") }
        }
        println("dreadnaut chasing a runner for 1200 ticks: ${n.done}, took $drained Magic levels")
        assertTrue(n.done.getValue(Dreadnaut.Move.SCREAM) in 5..45, "${n.done}")
        assertTrue(drained > 0)
        // behind him
        n.npc.properties.combatPulse.stop(); TestUtils.advanceTicks(8, false)
        n.npc.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 7); TestUtils.advanceTicks(2, false)
        q.skills.lifepoints = 99; q.skills.setLevel(Skills.MAGIC, 99)
        val l = n.npc.location
        p.to(l.transform(0, -2, 0)); q.to(l.transform(0, 3, 0))
        var hits = 0
        repeat(20) {
            p.skills.lifepoints = 99; q.skills.lifepoints = 99
            n.scream(p); TestUtils.advanceTicks(4, false); n.npc.properties.combatPulse.stop()
            if (p.skills.lifepoints < 99) hits++
            assertEquals(99, q.skills.lifepoints, "behind him"); assertEquals(99, q.skills.getLevel(Skills.MAGIC))
        }
        assertTrue(hits > 0)
    }

    @Test fun dreadnaut_s_goo_flies_at_those_before_him_and_leaves_puddles() = withDreadnaut("goo", 3) { (p, q, r), _, n ->
        for (x in listOf(p, q, r)) x.skills.setStaticLevel(Skills.DEFENCE, 1)
        val l = n.npc.location
        p.to(l.transform(-1, 0, 0)); q.to(l.transform(-2, 1, 0)); r.to(l.transform(2, 1, 0))
        n.npc.attack(p)
        var most = 0
        repeat(600) {
            for (x in listOf(p, q, r)) x.skills.lifepoints = 99
            TestUtils.advanceTicks(1, false)
            most = maxOf(most, n.puddles.size)
            assertEquals(99, r.skills.lifepoints, "behind him")
        }
        println("dreadnaut's goo: ${n.done}, flew ${n.splashed} times")
        assertEquals(n.done.getValue(Dreadnaut.Move.MAUL), n.splashed, "at the one beside his target, each time")
        assertEquals(2, most, "one under each he hurts")
        assertTrue(r.location !in n.puddles)
    }

    @Test fun dreadnaut_s_puddles_burn_drain_prayer_and_dry() = withDreadnaut("puddle") { (p), _, n ->
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        p.to(n.npc.location.transform(-1, 0, 0))
        n.npc.attack(p)
        for (t in 0 until 200) { if (n.puddles.isNotEmpty()) break; p.skills.lifepoints = 99; TestUtils.advanceTicks(1, false) }
        n.npc.properties.combatPulse.stop()
        assertEquals(setOf(p.location), n.puddles.keys)
        TestUtils.advanceTicks(3, false) // whatever he had under way
        val left = n.puddles.values.first() - core.api.getWorldTicks()
        assertTrue(left in 40..Dreadnaut.PUDDLE)
        var burns = 0; var points = 0.0
        repeat(left + 4) {
            p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
            TestUtils.advanceTicks(1, false)
            if (p.skills.lifepoints < 99) { burns++; assertTrue(99 - p.skills.lifepoints in 1..25); points += 99.0 - p.skills.prayerPoints }
        }
        assertTrue(burns in (left - 2) / 2..left / 2 + 1, "every second tick: $burns in $left")
        assertEquals(burns * Dreadnaut.PRAYER_DRAIN, points, 0.01)
        assertTrue(n.puddles.isEmpty(), "dry")
    }

    @Test fun dreadnaut_s_beam_goes_through_prayer_and_keeps_protection_off_five_seconds() = withDreadnaut("beam") { (p), _, n ->
        p.to(n.npc.location.transform(-1, 0, 0))
        repeat(10) {
            p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
            p.prayer.toggle(PrayerType.STEEL_SKIN); p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            n.beam(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(99 - p.skills.lifepoints in 1..n.most)
            assertFalse(p.hasProtectionPrayer(CombatStyle.MELEE))
            assertTrue(p.prayer.get(PrayerType.STEEL_SKIN), "only protection goes out")
            p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            TestUtils.advanceTicks(1, false)
            assertFalse(p.prayer.get(PrayerType.PROTECT_FROM_MAGIC), "kept off")
            TestUtils.advanceTicks(Dreadnaut.NO_PROTECTION, false)
            p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            TestUtils.advanceTicks(2, false)
            assertTrue(p.prayer.get(PrayerType.PROTECT_FROM_MAGIC), "and free again")
            p.prayer.reset()
        }
    }

    @Test fun dreadnaut_kills_the_brutes_who_talk_to_him_then_fights() = withDreadnaut("brutes") { (p), _, n ->
        fun bones() = core.game.node.item.GroundItemManager.getItems().count { it.id == DungeonDrops.id("Bones") && n.dungeon.map.roomAt(it.location) == n.npc.room }
        n.npc.isAggressive = true
        n.callBrutes()
        val both = n.brutes.toList()
        assertEquals(2, both.size)
        repeat(Dreadnaut.ENOUGH) {
            TestUtils.advanceTicks(1, false)
            assertTrue(both.all { it.skills.lifepoints == Dreadnaut.BRUTE_LIFE }); assertFalse(n.npc.properties.combatPulse.isAttacking)
        }
        TestUtils.advanceTicks(3, false)
        assertTrue(both.all { it.skills.lifepoints <= 0 }, "one blow")
        assertEquals(2, bones())
        repeat(20) { p.skills.lifepoints = 99; TestUtils.advanceTicks(1, false) }
        assertTrue(both.none { it.isActive })
        assertSame(p, n.target(), "and then the party")
        // struck, he does not hear them out
        n.npc.properties.combatPulse.stop(); n.npc.isAggressive = false; n.puddles.clear(); TestUtils.advanceTicks(6, false); p.skills.lifepoints = 99
        n.callBrutes()
        val more = n.brutes.toList(); assertEquals(2, more.size)
        TestUtils.advanceTicks(3, false)
        hit(n, p, CombatStyle.MELEE, 1)
        TestUtils.advanceTicks(3, false)
        assertTrue(more.all { it.skills.lifepoints <= 0 })
        TestUtils.advanceTicks(6, false)
        assertSame(p, n.target())
    }

    @Test fun dreadnaut_stands_on_his_own_spot_and_reaches_his_whole_room_in_every_turn() {
        for (turns in 0..3) withDreadnaut("turn$turns", 1, turns) { _, d, n ->
            val room = d.layout.boss; val base = d.map.roomBase(room)
            val (x, y) = DungeonMap.turnSized(7, 5, 2, 2, turns)
            assertEquals(base.transform(x, y, 0), n.npc.location, "turned $turns: his own spot")
            n.callBrutes()
            assertEquals(2, n.brutes.size, "turned $turns: room for the brutes")
            // where his two by two can walk, and what that leaves out of his reach
            val seen = hashSetOf(n.npc.location); val todo = ArrayDeque(seen)
            while (todo.isNotEmpty()) {
                val l = todo.removeFirst()
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val to = l.transform(dx, dy, 0)
                    if (to !in seen && d.map.roomAt(to) == room && (0 until 4).all { Bosses.step(l.transform(it % 2, it / 2, 0), dx, dy) != null }) { seen += to; todo += to }
                }
            }
            val walks = hashSetOf<core.game.world.map.Location>(base.transform(7, 7, 0)); val go = ArrayDeque(walks)
            while (go.isNotEmpty()) {
                val l = go.removeFirst()
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) Bosses.step(l, dx, dy)?.let { if (d.map.roomAt(it) == room && walks.add(it)) go += it }
            }
            val safe = walks.filter { w -> seen.none { l -> w.x - l.x in -1..2 && w.y - l.y in -1..2 } }
            println("dreadnaut turned $turns: ${walks.size} tiles to walk, he on ${seen.size}, out of his reach ${safe.map { "${it.x - base.x},${it.y - base.y}" }}")
            assertTrue(walks.size > 100)
        }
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
