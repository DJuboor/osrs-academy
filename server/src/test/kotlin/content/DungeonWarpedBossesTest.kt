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
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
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

    /** A party of 1 + [mates] in the Warped Gulega's room of a floor 60, it at level [step] of its fifteen and quiet, the room turned [turns] times. */
    private fun withGulega(tag: String, mates: Int = 0, turns: Int = 0, step: Int = 14, body: (List<Player>, Dungeon, WarpedGulega) -> Unit) {
        fun turnsOf(seed: Long): Int {
            val s = DungeonSettings(60, 1, DungeonSize.SMALL, 1 + mates)
            val layout = DungeonGenerator.generate(Floors.rules(s) { 99 }, seed)
            return DungeonPlan.plan(layout, Floors.theme(60), Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }
                .filter { it.kind != RoomKind.START || it.x == Floors.startColumn(s.complexity) }, kotlin.random.Random(seed), Bosses.ROOMS[Boss.WARPED_GULEGA]).getValue(layout.boss).turns
        }
        val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == Boss.WARPED_GULEGA && turnsOf(it) == turns }
        val ps = (0..mates).map { TestUtils.getMockPlayer("dggu-$tag-$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0..6) p.skills.setStaticLevel(s, 99)
                p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.updateCombatLevel()
                p.setAttribute("allow_admin_aggression", true)
                feed(p)
            }
            val d = Dungeon(DungeonSettings(60, 1, DungeonSize.SMALL, 1 + mates), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc634(WarpedGulega.FIRST + step), old.location, d, old.room, true)
            val g = WarpedGulega(npc); npc.fight = g
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false
            ps.forEachIndexed { i, p -> p.properties.teleportLocation = d.map.tile(d.layout.boss, 6 + i, 2) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, g)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private fun feed(p: Player) { p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0 }
    private fun lost(e: core.game.node.entity.Entity) = 5000 - e.skills.lifepoints
    /** What [move] did to each of [es] by the time it is over. */
    private fun WarpedGulega.does(move: WarpedGulega.Move, es: List<core.game.node.entity.Entity>, ticks: Int = 5, meanwhile: (Int) -> Unit = {}): List<Int> {
        es.forEach { it.skills.lifepoints = 5000 }
        start(move, es[0] as? Player)
        repeat(ticks) { meanwhile(it); TestUtils.advanceTicks(1, false) }
        return es.map(::lost)
    }
    /** [p]'s own familiar of [family], beside it. */
    private fun familiar(p: Player, family: Summoning.Family): DgFamiliar {
        val f = DgFamiliar(p, DgFamiliars.npc(family, 0))
        f.location = p.location.transform(0, 1, 0)
        p.familiarManager.setFamiliar(f); f.init()
        f.skills.setStaticLevel(Skills.HITPOINTS, 5000); f.skills.lifepoints = 5000
        return f
    }

    @Test fun gulega_takes_half_of_a_player_s_hits_and_all_of_a_familiar_s() = withGulega("half") { (p), _, g ->
        assertEquals(50, hit(g, p, CombatStyle.MELEE, 100).estimatedHit)
        assertEquals(50, hit(g, p, CombatStyle.RANGE, 100).estimatedHit); assertEquals(50, hit(g, p, CombatStyle.MAGIC, 100).estimatedHit)
        // a swing's hit is capped at the life points left before it is halved: at its last one every hit was 0 (seen in game)
        g.npc.skills.lifepoints = 1
        assertEquals(1, hit(g, p, CombatStyle.MELEE, 1).estimatedHit, "a capped hit still finishes it")
        g.npc.skills.lifepoints = g.npc.skills.maximumLifepoints
        assertEquals(50, BattleState(DgFamiliar(p), g.npc).apply { style = CombatStyle.MELEE; estimatedHit = 50 }.also { g.hit(it) }.estimatedHit)
    }

    @Test fun gulega_s_tentacles_leave_whoever_stays_one_life_point_and_a_step_is_enough() = withGulega("trap", 1) { (p, q), d, g ->
        val at = d.map.tile(d.layout.boss, 7, 3)
        fun Player.on(l: core.game.world.map.Location) { properties.teleportLocation = l }
        fun closing(stay: Boolean) {
            p.on(at); q.on(at.transform(1, 0, 0)); TestUtils.advanceTicks(1, false); feed(p); feed(q)
            g.tentacles(p)
            assertEquals(at, g.trap)
            TestUtils.advanceTicks(WarpedGulega.CATCHES - 1, false)
            assertEquals(5000, p.skills.lifepoints, "not yet")
            if (!stay) p.on(at.transform(0, -1, 0))
            TestUtils.advanceTicks(2, false)
            assertNull(g.trap)
        }
        p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        closing(true)
        assertEquals(1, p.skills.lifepoints, "through prayer"); assertEquals(5000, q.skills.lifepoints, "a tile off")
        closing(false)
        assertEquals(5000, p.skills.lifepoints, "one step in the last tick will do")
        // whoever else stands there is caught as well, and it never kills
        p.on(at); q.on(at); TestUtils.advanceTicks(1, false); feed(p); q.skills.lifepoints = 1
        g.tentacles(p); TestUtils.advanceTicks(WarpedGulega.CATCHES + 1, false)
        assertEquals(1, p.skills.lifepoints); assertEquals(1, q.skills.lifepoints)
        // Vengeance answers it in full, not halved: "700+" of 990 (2011)
        feed(p); p.skills.lifepoints = 99; p.setAttribute("vengeance", true); val lp = g.npc.skills.lifepoints
        q.on(at.transform(2, 0, 0)); g.tentacles(p)
        TestUtils.advanceTicks(WarpedGulega.CATCHES + 2, false)
        assertEquals(1, p.skills.lifepoints)
        assertEquals(98 * 3 / 4, lp - g.npc.skills.lifepoints, 2)
    }

    private fun assertEquals(want: Int, got: Int, by: Int) = assertTrue(got in want - by..want + by, "$got, not about $want")

    @Test fun gulega_s_attacks_hit_the_whole_party_and_familiars_and_each_prayer_stops_its_own() = withGulega("all", 1) { (p, q), d, g ->
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 2, 2); q.properties.teleportLocation = d.map.tile(d.layout.boss, 13, 13)
        TestUtils.advanceTicks(1, false)
        val f = familiar(p, Summoning.Family.BLOODRAGER); f.walkingQueue.reset()
        g.npc.properties.isRetaliating = false // only the attacks told to it
        val styles = listOf(WarpedGulega.Move.MELEE to PrayerType.PROTECT_FROM_MELEE, WarpedGulega.Move.MAGIC to PrayerType.PROTECT_FROM_MAGIC, WarpedGulega.Move.RANGED to PrayerType.PROTECT_FROM_MISSILES)
        for ((move, prayer) in styles) {
            val all = (1..60).map { g.does(move, listOf(p, q, f)) }
            println("gulega $move of ${g.most}: hurt ${(0..2).map { i -> all.count { it[i] > 0 } }} of 60, most ${(0..2).map { i -> all.maxOf { it[i] } }}")
            for (i in 0..2) { assertTrue(all.count { it[i] > 0 } > 20, "$move $i"); assertTrue(all.all { it[i] in 0..g.most }) }
            assertTrue(all.any { it.min() > 0 }, "all three at once")
            for ((other, up) in styles) {
                p.prayer.toggle(up)
                val hurt = (1..15).sumOf { p.skills.prayerPoints = 99.0; g.does(move, listOf(p))[0] }
                if (up == prayer) assertEquals(0, hurt, "$move through $up") else assertTrue(hurt > 0, "$move, praying against $other")
                p.prayer.reset()
            }
        }
        // whoever is on the move is not where the arms strike
        assertEquals(0, (1..20).sumOf { n -> g.does(WarpedGulega.Move.MELEE, listOf(p)) { if (it == 0) p.properties.teleportLocation = d.map.tile(d.layout.boss, 2 + n % 2, 3) }[0] })
        // a prayer raised with the shot in the air counts
        assertEquals(0, (1..15).sumOf { g.does(WarpedGulega.Move.MAGIC, listOf(p)) { t -> if (t == 1) p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC) }[0].also { p.prayer.reset(); p.skills.prayerPoints = 99.0 } })
    }

    @Test fun gulega_attacks_every_five_ticks_and_seven_after_its_tentacles() {
        for (step in listOf(0, 7, 14)) withGulega("rate$step", 1, step = step) { (p, q), d, g ->
            q.properties.teleportLocation = d.map.tile(d.layout.boss, 13, 12); TestUtils.advanceTicks(1, false)
            val spot = g.npc.location
            g.npc.attack(p)
            var was = emptyMap<WarpedGulega.Move, Int>(); var last: WarpedGulega.Move? = null; var at = 0
            val gaps = HashMap<Pair<WarpedGulega.Move, Int>, Int>(); val worst = IntArray(2); val caught = IntArray(2); val sum = IntArray(2)
            repeat(3000) { t ->
                feed(p); feed(q)
                TestUtils.advanceTicks(1, false)
                g.done.entries.firstOrNull { was[it.key] != it.value }?.key?.let { now -> last?.let { gaps.merge(it to t - at, 1, Int::plus) }; last = now; at = t }
                was = HashMap(g.done)
                listOf(p, q).forEachIndexed { i, r -> val l = lost(r); if (l > 4000) caught[i]++ else { worst[i] = maxOf(worst[i], l); sum[i] += l } }
                assertEquals(spot, g.npc.location, "it keeps to its place")
            }
            val n = g.done.values.sum()
            println("gulega step $step, level ${g.npc.definition.combatLevel}, life ${g.npc.skills.maximumLifepoints}: ${g.done}, $gaps, most ${worst.toList()} of ${g.most}, caught ${caught.toList()}, ${sum.toList()} in 3000 ticks")
            assertTrue(gaps.keys.all { (m, gap) -> gap == if (m == WarpedGulega.Move.SPECIAL) WarpedGulega.REST else 5 }, "$gaps")
            for (m in WarpedGulega.Move.values()) assertTrue((g.done[m] ?: 0) in n * 17 / 100..n * 33 / 100, "$m: ${g.done}")
            assertTrue(worst.all { it in g.most * 8 / 10..g.most }); assertTrue(caught.all { it > 20 }, "it picks on either")
        }
    }

    @Test fun gulega_stands_on_its_spot_and_sees_who_comes_near_however_its_room_is_turned() {
        for (turns in 0..3) withGulega("turn$turns", 0, turns) { (p), d, g ->
            val n = g.npc; val base = d.map.roomBase(d.layout.boss); val s = n.size(); val spot = n.properties.spawnLocation
            n.isWalks = false; n.walkingQueue.reset(); n.location = spot // idle, it may wander out of reach
            assertTrue((0 until s * s).none { Bosses.blocked(spot.transform(it % s, it / s, 0)) }, "on open floor")
            // from every side
            for ((dx, dy) in listOf(-3 to 2, s + 2 to 2, 2 to -3, 2 to s + 2)) {
                val l = n.location.transform(dx, dy, 0)
                if (Bosses.blocked(l) || d.map.roomAt(l) != n.room) continue
                n.isAggressive = false; n.properties.combatPulse.stop(); g.done.clear()
                p.properties.teleportLocation = l; TestUtils.advanceTicks(2, false)
                n.isAggressive = true
                repeat(60) { if (g.done.isEmpty()) { feed(p); TestUtils.advanceTicks(1, false) } } // it looks about three ticks in ten
                assertTrue(g.done.isNotEmpty(), "turned $turns: it takes no notice of a player at $dx, $dy")
            }
            // the tentacles stay on the room's floor, wherever they close in
            for (x in 1..14) for (y in 1..14) { val l = base.transform(x, y, 0)
                if (!Bosses.blocked(l)) for (k in 1..2) assertTrue(g.corners(l, k).all { d.map.roomAt(it) == n.room && !Bosses.blocked(it) }) }
            assertEquals(4, g.corners(spot, 1).size)
            assertTrue((1..14).any { x -> g.corners(base.transform(x, 1, 0), 2).size == 2 }, "two at a wall")
        }
    }

    /** A whole fight, stepping off the tentacles or not. */
    @Test fun gulega_falls_and_its_task_is_done_only_uncaught() {
        for (steps in listOf(true, false)) withGulega("kill$steps", 0, step = 4) { (p), d, g ->
            g.npc.skills.setLevel(Skills.DEFENCE, 1)
            val here = d.map.tile(d.layout.boss, 7, 5); val there = here.transform(-2, 0, 0)
            p.properties.teleportLocation = here; TestUtils.advanceTicks(1, false)
            g.npc.attack(p)
            var ticks = 0; var caught = 0
            while (ticks < 6000 && g.npc.isActive && g.npc.skills.lifepoints > 0) {
                feed(p)
                if (steps && g.trap != null) p.properties.combatPulse.stop() // or he walks back on
                if (steps && g.trap == p.location) p.properties.teleportLocation = if (p.location == here) there else here
                TestUtils.advanceTicks(1, false); ticks++
                if (lost(p) > 4000) caught++
                if (!p.properties.combatPulse.isAttacking && g.trap == null && (steps || g.done[WarpedGulega.Move.SPECIAL] ?: 0 > 0)) p.attack(g.npc)
            }
            TestUtils.advanceTicks(12, false)
            println("gulega: killed in $ticks ticks, caught $caught times, ${g.done}")
            assertTrue(ticks < 6000)
            if (steps) assertEquals(0, caught) else assertTrue(caught > 0)
            assertEquals(steps, DaemonheimTasks.isDone(p, DaemonheimTasks.Task.GULEGA_D_TO_REST))
        }
    }

    @Test fun gulega_is_known_to_the_gorajo_and_to_the_smuggler() = withGulega("known") { (p), d, g ->
        assertTrue(Smuggler.advice(d)!!.startsWith("The warped gulega is a demented familiar"))
        assertEquals(15, WarpedGulega.MOST.size); assertEquals(63, g.most)
        val f = familiar(p, Summoning.Family.STORMBRINGER)
        TestUtils.advanceTicks(1, false)
        @Suppress("UNCHECKED_CAST")
        val greeted = WarpedGulega::class.java.getDeclaredField("greeted").also { it.isAccessible = true }.get(g) as Set<Player>
        assertTrue(p in greeted, "it has said its line"); assertTrue(f.isActive)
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

    private fun withHope(tag: String, party: Int = 1, turns: Int? = null, body: (List<Player>, Dungeon, HopeDevourer) -> Unit) {
        val ps = (1..party).map { TestUtils.getMockPlayer("dghd-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in AbandonedBosses.COMBAT + Skills.HITPOINTS + Skills.PRAYER) p.skills.setStaticLevel(s, 99)
                p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
            }
            val s = DungeonSettings(60, 1, DungeonSize.SMALL, party)
            val d = (0L..10_000L).asSequence().filter { Dungeon.pickBoss(60, it) == Boss.HOPE_DEVOURER }.map { Dungeon(s, ps, it) }
                .first { turns == null || it.plan.getValue(it.layout.boss).turns == turns }.also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val h = d.bossMonster!!.fight as HopeDevourer
            h.npc.isAggressive = false; h.npc.isWalks = false
            for (p in ps) p.to(d.map.tile(d.layout.boss, 3, 3))
            TestUtils.advanceTicks(1, false)
            body(ps, d, h)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    private fun whole(p: Player) { for (s in AbandonedBosses.COMBAT) p.skills.setLevel(s, 99); p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0 }
    private fun HopeDevourer.Move.of(h: HopeDevourer) = h.done[this] ?: 0

    /** Whoever stands beside it, fought for [ticks] and kept whole (thrown back, it comes after them): what was taken each tick, its aura left out, by the attack it made last. */
    private fun beside(h: HopeDevourer, p: Player, ticks: Int, pray: PrayerType?): Map<HopeDevourer.Move, List<Int>> {
        val took = HashMap<HopeDevourer.Move, ArrayList<Int>>()
        var last: HopeDevourer.Move? = null; var before = HashMap(h.done)
        h.done.clear(); before.clear()
        p.to(h.npc.location.transform(-1, 2, 0)); h.npc.attack(p)
        repeat(ticks) {
            whole(p); h.npc.skills.lifepoints = h.npc.skills.maximumLifepoints
            if (pray != null && p !in h.noProtection && !p.prayer.get(pray)) p.prayer.toggle(pray)
            TestUtils.advanceTicks(1, false)
            h.done.forEach { (m, n) -> if (n != (before[m] ?: 0)) last = m }
            before = HashMap(h.done)
            val lost = 99 - p.skills.lifepoints
            if (lost > 0 && lost != h.aura && last != null) took.getOrPut(last!!) { ArrayList() } += lost
        }
        return took
    }

    @Test fun hope_devourer_attacks_every_four_ticks_and_only_its_tusks_heed_prayer() = withHope("fight") { (p), _, h ->
        assertEquals(4, h.npc.properties.attackSpeed)
        val open = beside(h, p, 2000, null)
        val n = h.done.values.sum(); val ticks = 4 * (n - HopeDevourer.Move.ROAR.of(h)) + HopeDevourer.ROARS * HopeDevourer.Move.ROAR.of(h)
        println("hope level ${h.npc.definition.combatLevel}, life ${h.npc.skills.maximumLifepoints}, most ${h.most}, aura ${h.aura}: ${h.done}, $ticks of 2000 ticks; ${open.mapValues { (_, v) -> "${v.size} of ${v.min()} to ${v.max()}" }}")
        assertTrue(HopeDevourer.Move.ROAR.of(h) in n * 5 / 100..n * 16 / 100); assertTrue(HopeDevourer.Move.KNOCK_BACK.of(h) in n * 11 / 100..n * 26 / 100)
        assertTrue(ticks > 1700, "no turn lost but to a fall: $ticks"); assertEquals(0, h.fed, "nobody prayed")
        val most = h.most
        assertTrue(open.getValue(HopeDevourer.Move.MELEE).max() <= most + h.aura && open.getValue(HopeDevourer.Move.MELEE).max() >= most - 2)
        val prayed = beside(h, p, 2000, PrayerType.PROTECT_FROM_MELEE)
        println("hope prayed against: ${h.done}, fed ${h.fed}, most now ${h.most}; ${prayed.mapValues { (_, v) -> "${v.size} of ${v.min()} to ${v.max()}" }}")
        assertTrue(h.fed > 0); assertEquals(most * 120 / 100, h.most, "stronger, but not without end")
        assertTrue(prayed.getValue(HopeDevourer.Move.KNOCK_BACK).max() >= most * 85 / 100, "the knock-back comes through")
        assertTrue(prayed.getValue(HopeDevourer.Move.ROAR).max() >= most * 85 / 100, "and the roar")
        val leaks = prayed[HopeDevourer.Move.MELEE].orEmpty().size; val swings = HopeDevourer.Move.MELEE.of(h)
        assertTrue(leaks < swings / 10, "its tusks don't, but while its roar keeps the prayer off: $leaks of $swings")
    }

    @Test fun hope_devourer_s_roar_eats_only_those_who_still_pray_against_a_style() = withHope("roar", 3) { (a, b, c), _, h ->
        for (p in listOf(a, b, c)) p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        c.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); c.prayer.toggle(PrayerType.ULTIMATE_STRENGTH)
        a.prayer.toggle(PrayerType.STEEL_SKIN)
        TestUtils.advanceTicks(1, false)
        h.npc.skills.lifepoints = h.npc.skills.maximumLifepoints / 2
        for (p in listOf(a, b, c)) whole(p)
        val its = h.npc.skills.lifepoints; val most = h.most
        h.roar()
        TestUtils.advanceTicks(HopeDevourer.EATS - 1, false)
        assertEquals(listOf(99, 99, 99), listOf(a, b, c).map { it.skills.lifepoints }, "time to see it")
        b.prayer.toggle(PrayerType.PROTECT_FROM_MELEE) // in time
        TestUtils.advanceTicks(2, false)
        val lost = 99 - a.skills.lifepoints
        assertTrue(lost in most * 85 / 100..most, "$lost of $most")
        assertEquals(99, b.skills.lifepoints); assertEquals(99, c.skills.lifepoints, "other prayers are safe")
        assertFalse(a.hasProtectionPrayer(CombatStyle.MELEE)); assertTrue(a.prayer.get(PrayerType.STEEL_SKIN), "the others stay"); assertTrue(c.prayer.get(PrayerType.ULTIMATE_STRENGTH))
        assertTrue(a.skills.prayerPoints > 90, "no prayer points eaten: ${a.skills.prayerPoints}")
        assertEquals(its + lost, h.npc.skills.lifepoints, "healed by what it took")
        assertEquals(1, h.fed); assertTrue(h.most > most || most < 20)
        assertTrue(h.npc.skills.getLevel(Skills.DEFENCE) > h.npc.skills.getStaticLevel(Skills.DEFENCE))
        a.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(1, false)
        assertFalse(a.hasProtectionPrayer(CombatStyle.MELEE), "not yet")
        TestUtils.advanceTicks(HopeDevourer.NO_PROTECTION, false)
        a.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(1, false)
        assertTrue(a.hasProtectionPrayer(CombatStyle.MELEE), "again")
    }

    @Test fun hope_devourer_s_aura_comes_every_twenty_ticks_for_the_same_and_drains_who_does_not_pray_against_magic() = withHope("aura", 2) { (p, q), _, h ->
        val hits = ArrayList<Int>(); var kept = 0; val drained = HashSet<Int>()
        repeat(1000) {
            whole(p); whole(q)
            if (!q.prayer.get(PrayerType.PROTECT_FROM_MAGIC)) q.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            TestUtils.advanceTicks(1, false)
            if (p.skills.lifepoints < 99) { hits += it; assertEquals(h.aura, 99 - p.skills.lifepoints); assertEquals(h.aura, 99 - q.skills.lifepoints, "whatever they pray") }
            AbandonedBosses.COMBAT.filterTo(drained) { s -> p.skills.getLevel(s) < 99 }
            if (AbandonedBosses.COMBAT.any { s -> q.skills.getLevel(s) < 99 }) kept++
        }
        assertTrue(hits.size in 49..50, "$hits"); assertTrue(hits.zipWithNext().all { (x, y) -> y - x == HopeDevourer.AURA_EVERY })
        assertEquals(AbandonedBosses.COMBAT.toSet(), drained, "Magic too"); assertEquals(0, kept, "Protect from Magic keeps them")
        assertTrue(h.aura in 2..6)
    }

    @Test fun hope_devourer_s_knock_back_throws_straight_back_and_holds_and_no_further_than_the_wall() = withHope("knock") { (p), d, h ->
        val s = h.npc.location
        for ((dx, dy) in listOf(-1 to 2, 5 to 1, 3 to 5, 0 to -1, -1 to -1)) {
            whole(p); p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            p.to(s.transform(dx, dy, 0)); TestUtils.advanceTicks(1, false); whole(p)
            val from = p.location; val aura = h.auraAt
            h.knock(p)
            TestUtils.advanceTicks(2, false)
            assertTrue(99 - p.skills.lifepoints >= h.most * 85 / 100, "through prayer")
            if (h.auraAt == aura) assertEquals(98, p.skills.getLevel(Skills.DEFENCE)) // its aura may drain it too
            assertTrue(p.locks.isMovementLocked)
            TestUtils.advanceTicks(2, false)
            val out = (if (dx < 0) -1 else if (dx > 4) 1 else 0) to (if (dy < 0) -1 else if (dy > 4) 1 else 0)
            var to = from
            repeat(HopeDevourer.THROWS) { to = Bosses.step(to, out.first, out.second)?.takeIf { d.map.roomAt(it) == d.layout.boss } ?: to }
            assertEquals(to, p.location, "from $dx, $dy"); assertEquals(d.layout.boss, d.map.roomAt(p.location))
            TestUtils.advanceTicks(2, false)
            assertFalse(p.locks.isMovementLocked)
            p.prayer.reset()
        }
    }

    @Test fun hope_devourer_stomps_whoever_is_under_it_through_prayer_in_an_attack_s_place() = withHope("stomp", 2) { (p, q), _, h ->
        q.to(h.npc.location.transform(-1, 2, 0)); TestUtils.advanceTicks(1, false)
        h.npc.attack(q); h.done.clear()
        val hits = ArrayList<Int>()
        repeat(400) {
            whole(p); whole(q)
            if (p.location != h.npc.location.transform(2, 2, 0)) p.to(h.npc.location.transform(2, 2, 0))
            if (!p.prayer.get(PrayerType.PROTECT_FROM_MELEE) && p !in h.noProtection) p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            TestUtils.advanceTicks(1, false)
            (99 - p.skills.lifepoints).takeIf { it != 0 && it != h.aura }?.let { hits += it }
        }
        println("hope under: ${h.done}, ${hits.size} of ${hits.minOrNull()} to ${hits.maxOrNull()}, most ${h.most}")
        assertTrue(HopeDevourer.Move.STOMP.of(h) in 95..101, "${h.done}"); assertTrue(h.done.values.sum() <= 102, "one attack every four ticks")
        assertTrue(hits.size > 75); assertTrue(hits.max() in h.most - 4..h.most + h.aura)
    }

    @Test fun hope_devourer_can_t_get_past_a_player_in_its_way() = withHope("block", 2) { (p, q), d, h ->
        // one across the room behind the other: it comes to the one in its way and no further
        val from = h.npc.location
        p.to(from.transform(2, -4, 0)); q.to(from.transform(2, -1, 0)); TestUtils.advanceTicks(1, false)
        h.npc.attack(p)
        repeat(600) {
            whole(p); whole(q); if (it % 4 == 0) hit(h, p, CombatStyle.MAGIC, 1); TestUtils.advanceTicks(1, false)
            assertEquals(0, OccultBosses.under(h).size, "never over a player")
            assertTrue(h.npc.location.y >= from.y, "held")
        }
        assertEquals(0, HopeDevourer.Move.MELEE.of(h) + HopeDevourer.Move.KNOCK_BACK.of(h) + HopeDevourer.Move.STOMP.of(h))
        println("hope kept off: ${h.done}")
        assertTrue(HopeDevourer.Move.ROAR.of(h) in 3..32, "but it roars from afar")
        q.to(from.transform(-2, 6, 0)); TestUtils.advanceTicks(1, false)
        repeat(16) { whole(p); if (it % 4 == 0) hit(h, p, CombatStyle.MAGIC, 1); TestUtils.advanceTicks(1, false) }
        assertTrue(h.npc.location.y < from.y, "and free once they step aside")
    }

    @Test fun hope_devourer_keeps_to_one_who_fights_it_and_turns_to_another_when_they_stop() = withHope("turn", 2) { (p, q), _, h ->
        p.to(h.npc.location.transform(-1, 2, 0)); q.to(h.npc.location.transform(-1, 0, 0)); TestUtils.advanceTicks(1, false)
        h.npc.attack(p)
        repeat(40) {
            whole(p); whole(q)
            if (it % 4 == 0) { hit(h, p, CombatStyle.MELEE, 1); hit(h, q, CombatStyle.MELEE, 1) }
            TestUtils.advanceTicks(1, false)
            assertSame(p, h.target(), "as long as they fight on")
        }
        repeat(HopeDevourer.LOSES_INTEREST + 40) { whole(p); whole(q); if (it % 4 == 0) hit(h, q, CombatStyle.MELEE, 1); TestUtils.advanceTicks(1, false) }
        assertSame(q, h.target(), "to the one still fighting: ${h.done}")
        repeat(30) { whole(p); whole(q); TestUtils.advanceTicks(1, false) }
        assertSame(q, h.target(), "nobody fights: it stays")
    }

    @Test fun hope_devourer_stands_on_its_spot_and_nowhere_in_its_room_is_safe() {
        for (turns in 0..3) withHope("turn$turns", 1, turns) { _, d, h ->
            val room = d.layout.boss; val base = d.map.roomBase(room); val s = h.npc.size()
            val (x, y) = DungeonMap.turnSized(8, 6, s, s, turns)
            assertEquals(base.transform(x, y, 0), h.npc.location, "turned $turns: its own spot")
            val seen = hashSetOf(h.npc.location); val todo = ArrayDeque(seen)
            val walks = hashSetOf<core.game.world.map.Location>(base.transform(7, 7, 0)); val go = ArrayDeque(walks)
            while (todo.isNotEmpty()) {
                val l = todo.removeFirst()
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val to = l.transform(dx, dy, 0)
                    if (to !in seen && d.map.roomAt(to) == room && (0 until s * s).all { Bosses.step(l.transform(it % s, it / s, 0), dx, dy) != null }) { seen += to; todo += to }
                }
            }
            while (go.isNotEmpty()) {
                val l = go.removeFirst()
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) Bosses.step(l, dx, dy)?.let { if (d.map.roomAt(it) == room && walks.add(it)) go += it }
            }
            val safe = walks.filter { w -> seen.none { l -> w.x - l.x in -1..s && w.y - l.y in -1..s } }
            println("hope turned $turns: ${walks.size} tiles to walk, it on ${seen.size}, out of its reach ${safe.map { "${it.x - base.x},${it.y - base.y}" }}")
            assertTrue(walks.size > 150); assertTrue(safe.size <= 2, "$safe")
        }
    }

    /** A party of 1 + [mates] in World-gorger's room of a floor 60, he at level [step] of his fifteen and quiet, the room turned [turns] times. */
    private fun withGorger(tag: String, mates: Int = 0, turns: Int = 0, step: Int = 14, hard: Boolean = false, body: (List<Player>, Dungeon, WorldGorger) -> Unit) {
        val settings = DungeonSettings(60, 1, DungeonSize.SMALL, 1 + mates, hard = hard)
        fun turnsOf(seed: Long): Int {
            val layout = DungeonGenerator.generate(Floors.rules(settings) { 99 }, seed)
            return DungeonPlan.plan(layout, Floors.theme(60), Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }
                .filter { it.kind != RoomKind.START || it.x == Floors.startColumn(settings.complexity) }, kotlin.random.Random(seed), Bosses.ROOMS[Boss.WORLD_GORGER_SHUKARHAZH]).getValue(layout.boss).turns
        }
        val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == Boss.WORLD_GORGER_SHUKARHAZH && turnsOf(it) == turns }
        val ps = (0..mates).map { TestUtils.getMockPlayer("dgwg-$tag-$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0..6) p.skills.setStaticLevel(s, 99)
                p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.updateCombatLevel()
                p.setAttribute("allow_admin_aggression", true)
                feed(p)
            }
            val d = Dungeon(settings, ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc634(WorldGorger.OPEN + step), old.location, d, old.room, true)
            val g = WorldGorger(npc); npc.fight = g
            old.fight!!.died(); old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false; npc.isWalks = false
            ps.forEachIndexed { i, p -> p.properties.teleportLocation = d.map.tile(d.layout.boss, 6 + i, 2) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, g)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private val WorldGorger.watching get() = eyes.map { it.fight as FamishedEye }
    /** Whoever hits [e] for all it has left. */
    private fun shut(e: FamishedEye, p: Player) = e.npc.impactHandler.handleImpact(p, e.npc.skills.lifepoints, e.style)

    @Test fun world_gorger_s_open_eyes_cap_what_he_takes_and_leave_him_no_defence() = withGorger("cap") { (p), _, g ->
        fun bonus(i: Int) = g.npc.properties.bonuses[i]
        fun look() = Dg.id634(g.npc.id)!! - 14
        assertEquals(listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC), g.watching.map { it.style })
        assertEquals(WorldGorger.OPEN, look()); assertEquals(5, g.cap())
        assertEquals(5, hit(g, p, CombatStyle.RANGE, 90).estimatedHit); assertEquals(3, hit(g, p, CombatStyle.RANGE, 3).estimatedHit)
        assertEquals(listOf(-64, -64, 303, -64, -64), (5..9).map(::bonus))
        val lp = g.npc.skills.maximumLifepoints - 40; g.npc.skills.lifepoints = lp
        // each set of shut eyes, his body, its resistances (stab, magic, ranged) and the cap
        val e = g.watching.associateBy { it.style }
        val sets = listOf(listOf(CombatStyle.MELEE) to 12587, listOf(CombatStyle.RANGE) to 12553, listOf(CombatStyle.MAGIC) to 12677, listOf(CombatStyle.MELEE, CombatStyle.RANGE) to 12508,
            listOf(CombatStyle.MELEE, CombatStyle.MAGIC) to 12478, listOf(CombatStyle.RANGE, CombatStyle.MAGIC) to 12647, CombatStyle.values().toList().take(3) to 12538)
        for ((shut, body) in sets) {
            shut.forEach { shut(e.getValue(it), p) }
            TestUtils.advanceTicks(1, false)
            assertEquals(WorldGorger.OPEN, look(), "his lids are still going down")
            assertEquals(Dg.seq(WorldGorger.CLOSING[shut.sumOf(WorldGorger::bit) - 1]), g.npc.animator.animation.id)
            TestUtils.advanceTicks(3, false)
            assertEquals(body, look()); assertEquals(lp, g.npc.skills.lifepoints, "life points kept"); assertEquals("World-gorger Shukarhazh", g.npc.name); assertEquals(8, g.npc.properties.attackSpeed)
            assertEquals(CombatStyle.MELEE in shut, bonus(5) > 300); assertEquals(CombatStyle.MAGIC in shut, bonus(8) > 200); assertEquals(CombatStyle.RANGE in shut, bonus(9) > 300)
            assertEquals(if (shut.size == 1) 15 else null, g.cap())
            assertEquals(if (shut.size == 1) 15 else 90, hit(g, p, CombatStyle.RANGE, 90).estimatedHit)
            TestUtils.advanceTicks(FamishedEye.SHUT - 5, false)
            assertEquals(shut.size, g.shut(), "all but thirty seconds")
            TestUtils.advanceTicks(3, false)
            assertEquals(0, g.shut()); assertEquals(WorldGorger.OPEN, look())
            TestUtils.advanceTicks(4, false)
        }
        // whatever level: open always hit, shut hardly
        p.equipment.replace(core.game.node.item.Item(4587), 3); p.skills.setStaticLevel(Skills.ATTACK, 99)
        val melee = CombatStyle.MELEE.swingHandler
        assertTrue(melee.hitChance(p, g.npc) > 0.99, "${melee.hitChance(p, g.npc)}")
        shut(e.getValue(CombatStyle.MELEE), p); TestUtils.advanceTicks(4, false)
        println("gorger: a scimitar's chance with the warrior's eye shut ${melee.hitChance(p, g.npc)}")
        assertTrue(melee.hitChance(p, g.npc) < 0.1)
    }

    @Test fun world_gorger_s_eyes_shut_for_thirty_seconds_and_never_die() = withGorger("shut") { (p), _, g ->
        p.properties.teleportLocation = g.dungeon.map.tile(g.npc.room, 2, 2)
        val swap = core.game.world.update.flag.EntityFlag.TypeSwap
        for (e in g.watching) {
            assertEquals(135, e.npc.skills.maximumLifepoints); assertEquals(24, e.npc.properties.attackSpeed)
            assertTrue(e.npc.isAttackable(p, e.style, false))
            e.npc.impactHandler.handleImpact(p, 100, e.style); assertFalse(e.closed); assertEquals(35, e.npc.skills.lifepoints)
            val impact = e.npc.impactHandler.handleImpact(p, 35, e.style)
            assertEquals(35, impact.amount, "the whole hit shows"); assertTrue(e.closed); assertFalse(e.npc.isAttackable(p, e.style, false))
            assertEquals(0, e.takes(50, null), "nothing more hurts it")
            val from = core.api.getWorldTicks(); val spat = e.spat
            TestUtils.advanceTicks(5, false)
            assertEquals(Dg.npc634(FamishedEye.ENGORGED), e.npc.updateMasks.academySynced(swap))
            while (e.closed) { feed(p); TestUtils.advanceTicks(1, false) }
            assertEquals(50, core.api.getWorldTicks() - from, 1)
            assertEquals(spat, e.spat, "none while it is shut")
            assertTrue(e.npc.isActive); assertEquals(135, e.npc.skills.lifepoints); assertTrue(e.npc.isAttackable(p, e.style, false))
            assertNull(e.npc.updateMasks.academySynced(swap))
        }
        // its own style always finds it, others seldom, crushing blows the most of them
        p.equipment.replace(core.game.node.item.Item(4587), 3); TestUtils.advanceTicks(1, false)
        val chance = g.watching.associate { it.style to CombatStyle.MELEE.swingHandler.hitChance(p, it.npc) }
        println("gorger: a scimitar's chance on each eye $chance")
        assertTrue(chance.getValue(CombatStyle.MELEE) > 0.99); assertTrue(chance.getValue(CombatStyle.MAGIC) < 0.15); assertTrue(chance.getValue(CombatStyle.RANGE) < 0.15)
    }

    @Test fun world_gorger_swings_his_tail_till_an_eye_shuts_and_then_casts_every_eight_ticks() {
        for (step in listOf(0, 7, 14)) withGorger("rate$step", step = step) { (p), d, g ->
            /** His attacks over [ticks], as the gaps between them and what each tick took off [p]. */
            fun fight(ticks: Int, keepShut: CombatStyle?, x: Int, y: Int): Pair<Set<Int>, List<Int>> {
                p.properties.teleportLocation = d.map.tile(d.layout.boss, x, y); TestUtils.advanceTicks(1, false)
                g.npc.properties.combatPulse.stop(); g.done.clear()
                keepShut?.let { shut(g.eye(it)!!, p); TestUtils.advanceTicks(4, false) }
                g.npc.attack(p); g.done.clear()
                val gaps = HashSet<Int>(); val hurt = ArrayList<Int>(); var last = -1; var was = 0
                repeat(ticks) { t ->
                    feed(p); keepShut?.let { s -> g.eye(s)!!.let { if (!it.closed) shut(it, p) } }
                    val wasShut = g.shut() > 0
                    TestUtils.advanceTicks(1, false); hurt += lost(p)
                    val n = g.done.values.sum()
                    if (n != was) { was = n; if (last >= 0) gaps += t - last; last = t; if (keepShut != null) assertTrue(wasShut) }
                }
                return gaps to hurt
            }
            // the eyes' balls out of the count: no ball does anything through this
            p.prayer.toggle(PrayerType.PROTECT_FROM_MISSILES)
            val (gaps, tail) = fight(1200, null, 4, 4)
            println("gorger step $step, level ${g.npc.definition.combatLevel}, life ${g.npc.skills.maximumLifepoints}: tail ${g.done} gaps $gaps most ${tail.max()} of ${g.most}, ${tail.count { it > 0 }} hit, ${tail.sum()} in 1200 ticks")
            assertEquals(setOf(CombatStyle.MELEE), g.done.keys.toSet()); assertEquals(setOf(8), gaps); assertTrue(tail.max() in g.most * 8 / 10..g.most)
            val (gaps2, ball) = fight(1200, CombatStyle.MAGIC, 13, 2)
            println("gorger step $step: magic ${g.done} gaps $gaps2 most ${ball.max()} of ${g.most}, ${ball.count { it > 0 }} hit, ${ball.sum()} in 1200 ticks")
            assertEquals(setOf(CombatStyle.MAGIC), g.done.keys.toSet()); assertEquals(setOf(8), gaps2); assertTrue(ball.max() in g.most * 8 / 10..g.most)
            p.prayer.reset(); p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            g.watching.forEach { it.npc.clear() } // now nothing but him
            g.done.clear()
        }
    }

    @Test fun world_gorger_s_magic_is_softened_by_prayer_and_his_tail_stopped() = withGorger("pray") { (p), d, g ->
        fun worst(style: CombatStyle): Int = (1..200).maxOf { _ ->
            feed(p)
            val s = BattleState(g.npc, p); s.style = style; s.estimatedHit = 50
            p.getFormattedHitOf(s)
        }
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        assertEquals(30, worst(CombatStyle.MAGIC), "60% of 50"); assertEquals(50, worst(CombatStyle.MELEE))
        p.prayer.reset(); feed(p); p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        assertEquals(0, worst(CombatStyle.MELEE)); assertEquals(50, worst(CombatStyle.MAGIC))
    }

    /** What a hit of [s] comes to on this player. */
    private fun Player.getFormattedHitOf(s: BattleState): Int {
        val lp = skills.lifepoints
        s.style!!.swingHandler.adjustBattleState(s.attacker!!, this, s)
        return minOf(maxOf(0, s.estimatedHit), lp)
    }

    @Test fun world_gorger_s_eyes_spit_every_24_ticks_and_hit_three_by_three() = withGorger("spit", 1) { (p, q), d, g ->
        val at = d.map.tile(d.layout.boss, 3, 3)
        p.properties.teleportLocation = at; q.properties.teleportLocation = d.map.tile(d.layout.boss, 12, 3)
        TestUtils.advanceTicks(1, false)
        val times = g.watching.associateWith { ArrayList<Int>() }; val was = HashMap<FamishedEye, Int>(); val hurt = IntArray(2); var worst = 0
        repeat(1200) { t ->
            feed(p); feed(q); TestUtils.advanceTicks(1, false)
            for (e in g.watching) if (e.spat != was.put(e, e.spat)) times.getValue(e) += t
            hurt[0] += lost(p); hurt[1] += lost(q); worst = maxOf(worst, lost(p), lost(q))
        }
        println("gorger's eyes: ${times.values.map { l -> l.zipWithNext { a, b -> b - a }.toSet() }}, ${hurt.toList()} in 1200 ticks, most $worst")
        for (l in times.values) { val gaps = l.drop(1).zipWithNext { a, b -> b - a }; assertTrue(gaps.isNotEmpty() && gaps.all { it == 24 }, "$gaps") }
        val all = times.values.flatMap { it.drop(1) }.sorted().zipWithNext { a, b -> b - a }
        assertTrue(all.drop(3).dropLast(3).all { it == 8 }, "one of them every eight: $all")
        assertTrue(hurt.all { it > 0 }, "at either"); assertTrue(worst in 25..30)
        // one ball, told to: who is beside is hurt too, who is two off or has stepped away or prays is not
        g.watching.forEach { val f = FamishedEye::class.java.getDeclaredField("shotAt"); f.isAccessible = true; f.set(it, Int.MAX_VALUE) }
        TestUtils.advanceTicks(5, false)
        val e = g.eye(CombatStyle.RANGE)!!
        fun ball(where: core.game.world.map.Location, mid: () -> Unit = {}): List<Int> {
            p.properties.teleportLocation = at; q.properties.teleportLocation = where; TestUtils.advanceTicks(1, false); feed(p); feed(q)
            e.shoot(p); assertEquals(at, e.falls)
            TestUtils.advanceTicks(FamishedEye.LANDS - 2, false); mid(); TestUtils.advanceTicks(1, false); assertEquals(0, lost(p), "not yet"); TestUtils.advanceTicks(2, false)
            assertNull(e.falls)
            return listOf(lost(p), lost(q))
        }
        repeat(20) { assertTrue(ball(at.transform(1, 1, 0)).all { it in 7..30 }) }
        assertEquals(0, ball(at.transform(2, 0, 0))[1])
        assertEquals(0, ball(at.transform(1, 0, 0)) { p.properties.teleportLocation = at.transform(0, -2, 0) }[0])
        p.prayer.toggle(PrayerType.PROTECT_FROM_MISSILES)
        repeat(5) { assertEquals(0, ball(at.transform(1, 0, 0))[0]) }
    }

    @Test fun world_gorger_crushes_whoever_is_under_him_once_a_swing_whatever_they_pray() = withGorger("under") { (p), _, g ->
        g.watching.forEach { val f = FamishedEye::class.java.getDeclaredField("shotAt"); f.isAccessible = true; f.set(it, Int.MAX_VALUE) }
        p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
        p.properties.teleportLocation = g.npc.location.transform(2, 2, 0); TestUtils.advanceTicks(1, false)
        val hits = (1..160).map { feed(p); TestUtils.advanceTicks(1, false); lost(p) }
        assertEquals(20, hits.count { it > 0 }, 1); assertTrue(hits.max() <= g.most)
    }

    @Test fun world_gorger_crushes_in_an_attack_s_place_never_beside_it() = withGorger("place") { (p), _, g ->
        g.watching.forEach { val f = FamishedEye::class.java.getDeclaredField("shotAt"); f.isAccessible = true; f.set(it, Int.MAX_VALUE) }
        val n = g.npc; val crush = Bosses.anim(14894).id
        p.properties.isRetaliating = false // stays where he is
        n.attack(p)
        var tries = 0
        while (g.done.isEmpty() && tries++ < 60) { feed(p); TestUtils.advanceTicks(1, false) }
        assertEquals(1, g.done.values.sum(), "he attacks who is beside him")
        n.animator.forceAnimation(core.game.world.update.flag.context.Animation(-1))
        p.properties.teleportLocation = n.location.transform(2, 2, 0)
        val seen = (1..8).map { feed(p); TestUtils.advanceTicks(1, false); n.animator.animation?.id?.takeIf { it >= 0 } }
        assertEquals(List(7) { null } + crush, seen, "crushed when his next attack is due")
        assertEquals(1, g.done.values.sum(), "in its place")
    }

    @Test fun world_gorger_stands_on_his_spot_and_his_eyes_look_in_from_their_walls_however_his_room_is_turned() {
        for (turns in 0..3) withGorger("turn$turns", 0, turns) { (p), d, g ->
            val n = g.npc; val base = d.map.roomBase(d.layout.boss); val s = n.size(); val spot = n.properties.spawnLocation
            assertEquals(5, s); assertTrue((0 until s * s).none { Bosses.blocked(spot.transform(it % s, it / s, 0)) }, "on open floor")
            for ((e, tile) in g.watching.zip(listOf(0 to 7, 7 to 15, 15 to 8))) {
                val l = e.npc.location; assertEquals(d.map.tile(d.layout.boss, tile.first, tile.second), l)
                // its model looks a quarter turn to the right of the way it faces
                val inward = when { l.x == base.x -> 1 to 0; l.x == base.x + 15 -> -1 to 0; l.y == base.y -> 0 to 1; else -> 0 to -1 }
                val f = e.npc.direction
                assertEquals(inward, f.stepY to -f.stepX, "turned $turns, the ${e.style} eye")
                val was = e.npc.direction; e.npc.attack(p); TestUtils.advanceTicks(2, false); assertEquals(was, e.npc.direction); assertNull(e.npc.properties.combatPulse.getVictim())
            }
            for ((dx, dy) in listOf(-3 to 2, s + 2 to 2, 2 to -3, 2 to s + 2)) {
                n.isAggressive = false; n.properties.combatPulse.stop(); n.location = spot; g.done.clear()
                val l = spot.transform(dx, dy, 0)
                if (Bosses.blocked(l) || d.map.roomAt(l) != n.room) continue
                p.properties.teleportLocation = l; TestUtils.advanceTicks(2, false)
                n.isAggressive = true
                repeat(60) { if (g.done.isEmpty()) { feed(p); TestUtils.advanceTicks(1, false) } }
                assertTrue(g.done.isNotEmpty(), "turned $turns: he takes no notice of a player at $dx, $dy")
            }
        }
    }

    @Test fun world_gorger_s_eyes_can_be_hit_from_his_room_in_every_style_however_it_is_turned() {
        for (turns in 0..3) withGorger("reach$turns", turns = turns) { (p), d, g ->
            g.npc.isInvisible = true
            for (e in g.watching) for ((style, weapon, ammo) in listOf(Triple(CombatStyle.MELEE, 4587, 0), Triple(CombatStyle.RANGE, 861, 892))) {
                p.equipment.replace(core.game.node.item.Item(weapon), 3); p.equipment.replace(if (ammo > 0) core.game.node.item.Item(ammo, 1000) else null, 13)
                p.properties.combatPulse.stop()
                p.properties.teleportLocation = d.map.tile(d.layout.boss, 3, 3); TestUtils.advanceTicks(2, false)
                val own = e.style == style
                var ticks = 0
                p.attack(e.npc)
                while (ticks < 400 && !e.closed && e.npc.skills.lifepoints == e.npc.skills.maximumLifepoints) { feed(p); TestUtils.advanceTicks(1, false); ticks++; if (!p.properties.combatPulse.isAttacking) p.attack(e.npc) }
                assertTrue(e.closed || e.npc.skills.lifepoints < e.npc.skills.maximumLifepoints, "turned $turns, the ${e.style} eye by $style from ${p.location}, eye at ${e.npc.location}, swinging ${p.properties.combatPulse.isAttacking}")
                if (own) assertTrue(ticks < 40, "$ticks")
                assertTrue(Bosses.blocked(e.npc.location), "nobody walks into the wall")
            }
        }
    }

    @Test fun world_gorger_falls_with_two_eyes_shut_and_his_eyes_go_with_him() = withGorger("kill", step = 9) { (p), d, g ->
        p.equipment.replace(core.game.node.item.Item(4587), 3)
        val worst = HashMap<Int, Int>(); val eyes = g.watching; var ticks = 0
        while (ticks < 6000 && g.npc.isActive && g.npc.skills.lifepoints > 0) {
            feed(p)
            if (ticks == 600) shut(g.eye(CombatStyle.RANGE)!!, p)
            if (ticks > 700) for (s in listOf(CombatStyle.RANGE, CombatStyle.MAGIC)) g.eye(s)!!.let { if (!it.closed) shut(it, p) }
            if (p.properties.combatPulse.getVictim() !== g.npc) p.attack(g.npc)
            val lp = g.npc.skills.lifepoints; val k = g.shut()
            TestUtils.advanceTicks(1, false); ticks++
            worst.merge(k, lp - g.npc.skills.lifepoints, ::maxOf)
        }
        TestUtils.advanceTicks(12, false)
        println("gorger: killed in $ticks ticks, most by eyes shut $worst, ${g.done}, his eyes spat ${eyes.map { it.spat }}")
        assertTrue(ticks < 6000); assertEquals(5, worst[0]); assertEquals(15, worst[1]); assertTrue(worst.getValue(2) > 15)
        assertTrue(eyes.none { it.npc.isActive }); assertFalse(g.npc.isActive)
    }

    @Test fun world_gorger_heals_while_nobody_is_with_him_on_hard_mode_alone() {
        for (hard in listOf(true, false)) withGorger("hard$hard", hard = hard) { (p), d, g ->
            g.npc.skills.lifepoints = 100
            TestUtils.advanceTicks(3, false); assertEquals(100, g.npc.skills.lifepoints, "someone is there")
            p.properties.teleportLocation = d.home; TestUtils.advanceTicks(14, false)
            assertEquals(if (hard) g.npc.skills.maximumLifepoints else 100, g.npc.skills.lifepoints)
        }
    }

    @Test fun world_gorger_sounds_as_himself_and_the_smuggler_knows_him() = withGorger("known") { (p), d, g ->
        assertTrue(Smuggler.advice(d)!!.startsWith("The World-gorger's strengths and weaknesses"))
        for (a in listOf(14889, 14891, 14892, 14893, 14894)) assertTrue(MonsterSounds.voiced(Bosses.anim(a)), "$a")
        assertEquals(Dg.seq(14889), g.npc.properties.defenceAnimation.id); assertEquals(Dg.seq(14891), g.npc.properties.deathAnimation.id)
        assertEquals(3700, Dg.spot(2847)); assertEquals("The gaze of this seeker dissolves your innards.", g.npc.definition.examine)
        // he says how his hide takes it once, till an eye changes
        val f = WorldGorger::class.java.getDeclaredField("told").also { it.isAccessible = true }
        @Suppress("UNCHECKED_CAST") val told = f.get(g) as Map<Player, Int>
        assertNull(told[p]); hit(g, p, CombatStyle.MELEE, 3); assertEquals(0, told[p])
        shut(g.eye(CombatStyle.RANGE)!!, p); hit(g, p, CombatStyle.MELEE, 3); assertEquals(2, told[p])
    }

    /** A party of 1 + [mates] in Kal'Ger's room of a floor 60, he at level [step] of his fifteen and quiet, the room turned [turns] times, his general heard out unless [intro]. */
    private fun withKalGer(tag: String, mates: Int = 0, turns: Int = 0, step: Int = 14, intro: Boolean = false, body: (List<Player>, Dungeon, KalGer) -> Unit) {
        val settings = DungeonSettings(60, 1, DungeonSize.SMALL, 1 + mates)
        fun turnsOf(seed: Long): Int {
            val layout = DungeonGenerator.generate(Floors.rules(settings) { 99 }, seed)
            return DungeonPlan.plan(layout, Floors.theme(60), Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }
                .filter { it.kind != RoomKind.START || it.x == Floors.startColumn(settings.complexity) }, kotlin.random.Random(seed), Bosses.ROOMS[Boss.KALGER_THE_WARMONGER]).getValue(layout.boss).turns
        }
        val seed = (0L..10_000L).first { Dungeon.pickBoss(60, it) == Boss.KALGER_THE_WARMONGER && turnsOf(it) == turns }
        val ps = (0..mates).map { TestUtils.getMockPlayer("dgkg-$tag-$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0..6) p.skills.setStaticLevel(s, 99)
                p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.updateCombatLevel()
                p.setAttribute("allow_admin_aggression", true)
                feed(p)
            }
            val d = Dungeon(settings, ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            assertEquals(d.map.tile(d.layout.boss, 8, 11), old.centerLocation, "past his lava, however the room is turned")
            old.fight!!.died(); old.clear()
            val npc = DungeonMonster(Dg.npc634(KalGer.FIRST + step), old.location, d, old.room, true)
            val k = KalGer(npc); npc.fight = k; npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false
            if (!intro) {
                ps.forEachIndexed { i, p -> p.properties.teleportLocation = d.map.tile(d.layout.boss, 9 + i, 6) }
                free(k, ps, 50)
                assertEquals(1, k.form)
            }
            body(ps, d, k)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    /** Till he is done with what he is about, [most] ticks at the most; how many it took. */
    private fun free(k: KalGer, ps: List<Player>, most: Int = 40): Int {
        var n = 0
        while (k.busy || k.burning) { assertTrue(n++ < most, "still busy, form ${k.form}"); ps.forEach(::feed); TestUtils.advanceTicks(1, false) }
        return n
    }
    /** Down to the end of the weapon he has, by [p]'s hits, and on to form [f]. */
    private fun on(k: KalGer, ps: List<Player>, f: Int) {
        while (k.form < f) {
            val was = k.form
            repeat(200) { if (!k.busy) k.npc.impactHandler.handleImpact(ps[0], 50, CombatStyle.MELEE) }
            assertTrue(k.busy); free(k, ps); assertEquals(was + 1, k.form)
        }
    }
    private fun KalGer.at(p: Player, x: Int, y: Int) { p.walkingQueue.reset(); p.properties.teleportLocation = dungeon.map.tile(npc.room, x, y); TestUtils.advanceTicks(1, false) }
    /** Beside him, on the lava's near or far side as he is. */
    private fun beside(k: KalGer, p: Player) {
        p.walkingQueue.reset()
        p.properties.teleportLocation = FurnishedBosses.free(k).first { Bosses.gap(k.npc, it) == 1 && k.past(it) == k.past(k.npc.location) }
        TestUtils.advanceTicks(1, false)
    }

    @Test fun kal_ger_hears_each_general_out_before_he_turns_on_the_party() = withKalGer("general", intro = true) { (p), d, k ->
        assertNotNull(k.general); assertFalse(k.npc.isAttackable(p, CombatStyle.MELEE, true))
        for (who in KalGer.Report.values()) for (safe in listOf(true, false)) {
            k.said.clear(); k.hearGeneral(who, safe)
            val g = k.general!!
            assertEquals(Dg.npc634(who.npc), g.id); assertTrue(g.name.isNotBlank()); assertFalse(g.isAttackable(p, CombatStyle.MELEE, false))
            assertFalse(k.past(g.centerLocation)); assertTrue(k.past(k.npc.centerLocation))
            for (x in 0 until g.size()) for (y in 0 until g.size()) assertFalse(Bosses.blocked(g.location.transform(x, y, 0)), "he stands on open floor")
            TestUtils.advanceTicks(16, false)
            assertEquals(listOf("You summoned me, Master?", "What news from your watch?", if (safe) who.safe else who.lost, if (safe) who.dismissed else who.doomed), k.said.toList())
            assertTrue(g.isActive)
            TestUtils.advanceTicks(2, false)
            assertEquals(safe, g.skills.lifepoints > 0, "dismissed alive, or dead in one blow")
            TestUtils.advanceTicks(12, false)
            assertFalse(g.isActive); assertTrue(k.busy); assertEquals(0, k.form); assertEquals(4, k.said.size, "nobody there to turn on")
        }
        assertEquals(0, k.takes(50, null)); assertEquals(0, hit(k, p, CombatStyle.MELEE, 50).estimatedHit.coerceAtLeast(0))
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
        val n = free(k, listOf(p))
        assertEquals("Now it's your turn!", k.said.last()); assertEquals(1, k.form)
        assertEquals(KalGer.FLIES, n, 2)
        assertEquals(WarpedBosses.sized(k, 4, 2), k.npc.location); assertTrue(k.npc.isAttackable(p, CombatStyle.MELEE, false))
    }

    @Test fun kal_ger_takes_each_weapon_off_its_wall_however_his_room_is_turned() {
        for (turns in 0..3) withKalGer("weapons$turns", turns = turns, step = turns * 4) { ps, _, k ->
            val most = k.npc.skills.maximumLifepoints
            assertEquals(Math.round(k.npc.definition.combatLevel * 2170 / 703.0).toInt(), most)
            for (f in 2..6) {
                val lp = most * (6 - f) / 5
                assertNotNull(k.weaponOf(f), "form $f's on its wall")
                k.npc.skills.lifepoints = maxOf(1, lp) + 20
                assertEquals(20, hit(k, ps[0], CombatStyle.MELEE, 40).estimatedHit, "no further than this weapon's end")
                k.npc.impactHandler.handleImpact(ps[0], 40, CombatStyle.MELEE)
                assertTrue(k.busy); assertEquals(maxOf(1, lp), k.npc.skills.lifepoints)
                assertFalse(k.npc.isAttackable(ps[0], CombatStyle.MELEE, true))
                k.npc.impactHandler.manualHit(ps[0], 30, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
                assertEquals(maxOf(1, lp), k.npc.skills.lifepoints, "nothing hurts him meanwhile")
                val n = free(k, ps)
                println("kal'ger turned $turns: form $f after $n ticks")
                assertTrue(n in if (f == 2) 7..12 else 17..26, "$n")
                assertEquals(f, k.form); assertNull(k.weaponOf(f), "taken")
                assertEquals(KalGer.FIRST + 15 * (f - 1) + turns * 4, Dg.id634(k.npc.id)); assertEquals("Kal'Ger the Warmonger", k.npc.name.trim())
                assertEquals(if (f == 6) 3 else 4, k.npc.properties.attackSpeed)
                assertEquals(f == 3 || f == 5, k.past(k.npc.centerLocation), "by the way in for melee, past the lava else")
                assertEquals(if (f == 6) 1 + most * 15 / 100 else maxOf(1, lp), k.npc.skills.lifepoints, "a little healed before the maul alone")
                assertFalse(k.npc.isAggressive)
            }
        }
    }

    @Test fun kal_ger_feels_fifty_at_most_and_is_weak_where_his_weapon_is_not() = withKalGer("cap", step = 9) { ps, _, k ->
        val p = ps[0]; val lp = k.npc.skills.lifepoints
        assertEquals(50, hit(k, p, CombatStyle.RANGE, 90).estimatedHit); assertEquals(31, hit(k, p, CombatStyle.RANGE, 31).estimatedHit)
        k.npc.impactHandler.handleImpact(p, 200, CombatStyle.MAGIC); assertEquals(lp - 50, k.npc.skills.lifepoints)
        val b = { i: Int -> k.npc.properties.bonuses[i] } // stab, slash, crush, magic, ranged from 5 on
        assertTrue(b(7) < 10 && b(8) < 0 && b(5) > 400 && b(6) > 400 && b(9) > 400)
        on(k, ps, 3); assertTrue(b(5) < 10 && b(9) < 0 && b(6) > 400 && b(7) > 400 && b(8) > 400)
        on(k, ps, 5); assertTrue(b(6) < 0 && b(5) < 10 && b(8) > 400 && b(9) > 400)
        on(k, ps, 6); assertTrue(b(7) < 10 && b(8) < 0 && b(6) > 400)
        assertTrue(Smuggler.advice(k.dungeon)!!.startsWith("Kal'Ger the Warmonger possesses knowledge"))
    }

    @Test fun kal_ger_attacks_every_four_ticks_and_every_three_with_the_maul() {
        for (step in listOf(0, 14)) withKalGer("rate$step", mates = 1, step = step) { ps, _, k ->
            val (p, q) = ps
            for (f in 1..6) {
                on(k, ps, f)
                val far = f == 3 || f == 5
                beside(k, p); k.at(q, 9, 6) // q by the way in all along: over the lava from him in 3 and 5
                if (!far) { k.at(q, 13, 7); if (OccultBosses.under(k).isNotEmpty()) k.at(q, 2, 7) }
                val own = when (f) { 3 -> KalGer.Move.STAFF; 5 -> KalGer.Move.BOW; else -> KalGer.Move.MELEE }
                k.npc.attack(p); k.done.clear()
                var last = -1; var was = 0; val gaps = HashSet<Int>(); var top = 0; var other = 0
                repeat(if (f == 6) 260 else 200) { t ->
                    ps.forEach(::feed); TestUtils.advanceTicks(1, false)
                    top = maxOf(top, lost(p)); other = maxOf(other, lost(q))
                    val n = k.done.values.sum()
                    if (n != was) { was = n; if (last >= 0) gaps += t - last; last = t }
                }
                println("kal'ger step $step form $f: ${k.done}, gaps $gaps, top $top of ${k.most}, the other's $other")
                assertEquals(setOf(own), k.done.keys); assertEquals(setOf(if (f == 6) 3 else 4), gaps)
                assertTrue(top in k.most * 7 / 10..k.most, "form $f: $top of ${k.most}")
                if (far) assertTrue(other in k.most * 7 / 10..k.most, "over the lava too: $other") else assertEquals(0, other, "his blows are for one")
                if (f == 6) assertEquals(99, k.most)
            }
        }
    }

    @Test fun kal_ger_s_hits_are_softened_by_prayer_and_by_armour_alike() = withKalGer("soft") { ps, _, k ->
        val (p) = ps
        fun top(style: CombatStyle, prayer: PrayerType?, n: Int = 90): Double {
            var top = 0; var free = 0
            beside(k, p); k.npc.attack(p)
            repeat(n) {
                feed(p); if (prayer != null && !p.prayer.get(prayer) && k.noProtection.isEmpty()) p.prayer.toggle(prayer)
                TestUtils.advanceTicks(1, false)
                // the tenth blow is another matter, and those till his prayers are back
                free = if (k.noProtection.isEmpty()) free + 1 else 0
                if (free > 4) top = maxOf(top, lost(p))
            }
            k.npc.properties.combatPulse.stop(); TestUtils.advanceTicks(5, false); p.prayer.reset()
            return top / k.most.toDouble()
        }
        assertEquals(0, KalGer.armour(p))
        for (f in 1..6) {
            on(k, ps, f)
            val prayer = when (f) { 3 -> PrayerType.PROTECT_FROM_MAGIC; 5 -> PrayerType.PROTECT_FROM_MISSILES; else -> PrayerType.PROTECT_FROM_MELEE }
            val style = when (f) { 3 -> CombatStyle.MAGIC; 5 -> CombatStyle.RANGE; else -> CombatStyle.MELEE }
            val prayed = top(style, prayer, 300)
            println("kal'ger form $f: through a prayer $prayed")
            assertTrue(prayed in if (f == 4) 0.18..0.30 else 0.40..0.61, "form $f: $prayed")
        }
        // promethium, tier 10, head to foot: as a prayer
        fun wear(material: String) = listOf("full helm" to 0, "platebody" to 4, "platelegs" to 7, "gauntlets" to 9, "boots" to 10)
            .forEach { (piece, slot) -> p.equipment.replace(core.game.node.item.Item(DungeonDrops.id("$material $piece")), slot) }
        wear("Novite"); println("kal'ger: novite ${KalGer.armour(p)}"); assertTrue(KalGer.armour(p) < 5)
        wear("Promethium"); assertEquals(100, KalGer.armour(p))
        val worn = top(CombatStyle.MELEE, null, 1500)
        println("kal'ger: through promethium $worn")
        assertTrue(worn in 0.35..0.61, "$worn")
    }

    @Test fun kal_ger_growls_at_eight_prayers_and_at_ten_has_had_enough() = withKalGer("anger", mates = 1) { ps, _, k ->
        val (p, q) = ps
        fun swing() { val n = k.done.values.sum(); repeat(8) { if (k.done.values.sum() == n) TestUtils.advanceTicks(1, false) }; assertEquals(n + 1, k.done.values.sum()) }
        beside(k, p); k.npc.attack(p)
        val melee = PrayerType.PROTECT_FROM_MELEE
        p.prayer.toggle(melee)
        for (n in 1..9) { feed(p); swing(); assertEquals(n, k.anger); assertEquals(n >= 8, "GRRRR!" in k.said) }
        // unprayed hits calm him, one each
        p.prayer.toggle(melee)
        var calmer = k.anger
        repeat(40) { if (k.anger > 5) { feed(p); val a = k.anger; swing(); assertTrue(k.anger in a - 1..a); calmer = k.anger } }
        assertEquals(5, calmer)
        TestUtils.advanceTicks(1, false); p.prayer.toggle(melee)
        for (n in 6..9) { feed(p); swing(); assertEquals(n, k.anger) }
        feed(p); swing()
        assertEquals("ENOUGH!", k.said.last()); assertEquals(0, k.anger); assertFalse(p.prayer.get(melee), "out")
        TestUtils.advanceTicks(1, false)
        assertEquals(1, p.skills.lifepoints)
        feed(p); p.prayer.toggle(melee); TestUtils.advanceTicks(1, false); assertFalse(p.prayer.get(melee), "and kept out")
        TestUtils.advanceTicks(KalGer.NO_PROTECTION, false)
        assertTrue(k.noProtection.isEmpty()); p.prayer.toggle(melee); TestUtils.advanceTicks(1, false); assertTrue(p.prayer.get(melee))
        // a volley at two who pray is one
        k.npc.properties.combatPulse.stop(); on(k, ps, 3)
        ps.forEach { it.prayer.reset(); it.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC) }
        val was = k.anger; k.npc.attack(p); ps.forEach(::feed); swing(); assertEquals(was + 1, k.anger); assertTrue(q.prayer.get(PrayerType.PROTECT_FROM_MAGIC))
    }

    @Test fun kal_ger_comes_down_on_everyone_near_who_hides_under_him() = withKalGer("stomp", mates = 1) { ps, _, k ->
        val (p, q) = ps
        p.properties.teleportLocation = k.npc.centerLocation; q.properties.teleportLocation = FurnishedBosses.free(k).first { Bosses.gap(k.npc, it) == 2 && !k.past(it) }
        TestUtils.advanceTicks(1, false)
        k.done.clear(); val hurt = ArrayList<Int>(); val his = ArrayList<Int>()
        repeat(60) { ps.forEach(::feed); TestUtils.advanceTicks(1, false); if (lost(p) > 0) hurt += lost(p); if (lost(q) > 0) his += lost(q) }
        println("kal'ger: stomps ${k.done}, $hurt, $his")
        assertEquals(setOf(KalGer.Move.STOMP), k.done.keys); assertEquals(15, k.done[KalGer.Move.STOMP]!!, 1)
        assertTrue(hurt.size >= 14 && his.size >= 14 && (hurt + his).all { it in 30..73 })
    }

    @Test fun kal_ger_burns_the_party_when_one_stays_past_the_lava_or_keeps_away() {
        for (turns in listOf(0, 3)) withKalGer("burn$turns", mates = 1, turns = turns, step = 7) { ps, d, k ->
            val (p, q) = ps
            on(k, ps, 3)
            k.at(p, 6, 11); k.at(q, 9, 6)
            repeat(20) { ps.forEach(::feed); TestUtils.advanceTicks(1, false) }
            assertNull(k.done[KalGer.Move.BURN], "past the lava with his staff, all is fair")
            on(k, ps, 4)
            k.at(p, 6, 11); k.at(q, 13, 6); k.npc.properties.combatPulse.stop()
            val lp = k.npc.skills.lifepoints
            var n = 0
            while (!k.burning) { assertTrue(n++ < 15); TestUtils.advanceTicks(1, false) }
            assertEquals("You dare hide from me? BURN!", k.said.last())
            assertEquals(k.npc.skills.maximumLifepoints * 20 / 100, k.npc.skills.lifepoints - lp, 1)
            assertTrue(k.takes(50, null) <= 50); assertFalse(k.busy)
            val lava = d.map.tile(d.layout.boss, 9, 8)
            ps.forEach(::feed); var swam = false
            n = 0
            while (k.burning) { assertTrue(n++ < 20); TestUtils.advanceTicks(1, false); if (p.location == lava && q.location == lava) swam = true }
            assertTrue(swam, "in it, the two of them")
            TestUtils.advanceTicks(1, false)
            println("kal'ger: burnt for ${ps.map(::lost)} in $n ticks")
            for (e in ps) { assertTrue(lost(e) in 6 * 3..6 * 8, "${lost(e)}"); assertEquals(1, Bosses.gap(k.npc, e.location), "out beside him") }
            // from afar, for 35 ticks
            ps.forEach { k.at(it, 13, 7) }; k.npc.properties.combatPulse.stop(); k.done.clear()
            n = 0
            while (!k.burning) { assertTrue(n++ < 40); k.npc.properties.combatPulse.stop(); ps.forEach(::feed); TestUtils.advanceTicks(1, false) }
            assertTrue(n >= 28, "$n"); free(k, ps)
            // the throw is timed in client cycles, so on a 100 ms world it lands ticks later: seen on the dev world, the
            // landing put the player back in the lava after he had been set beside him
            val tickMs = core.ServerConstants.TICK_MS
            try {
                core.ServerConstants.TICK_MS = 100
                TestUtils.advanceTicks(5, false); ps.forEach(::feed)
                k.burn(); swam = false
                repeat(40) { TestUtils.advanceTicks(1, false); if (p.location == lava) swam = true }
                assertTrue(swam); assertFalse(k.burning); assertNotEquals(lava, p.location, "out of the lava on a fast clock")
                assertEquals(1, Bosses.gap(k.npc, p.location), "beside him: ${p.location} by ${k.npc.location}")
            } finally { core.ServerConstants.TICK_MS = tickMs }
        }
    }

    @Test fun kal_ger_with_the_maul_steals_piety() = withKalGer("steal", mates = 1) { ps, _, k ->
        val (p) = ps
        p.skills.setStaticLevel(Skills.DEFENCE, 70); p.setAttribute(content.quest.kingsransom.KnightWaves.ATTR_DONE, true)
        on(k, ps, 6); beside(k, p); k.npc.attack(p)
        val attack = k.npc.skills.getLevel(Skills.ATTACK)
        repeat(20) { feed(p); TestUtils.advanceTicks(1, false) }
        assertFalse("Your god can't help you now!" in k.said); assertEquals(0, k.stolenUntil)
        p.prayer.toggle(PrayerType.PIETY)
        var n = 0; while (k.stolenUntil == 0) { assertTrue(n++ < 60); feed(p); TestUtils.advanceTicks(1, false) }
        assertEquals("Your god can't help you now!", k.said.last()); assertTrue(p.prayer.get(PrayerType.PIETY), "the player's own still works")
        assertEquals(attack * 120 / 100, k.npc.skills.getLevel(Skills.ATTACK))
        p.prayer.reset(); repeat(KalGer.STEALS + 2) { feed(p); TestUtils.advanceTicks(1, false) }
        assertEquals(attack, k.npc.skills.getLevel(Skills.ATTACK))
    }

    @Test fun kal_ger_s_last_blast_kills_nobody() = withKalGer("death", mates = 1) { ps, _, k ->
        val (p, q) = ps
        on(k, ps, 6); beside(k, p); k.at(q, 14, 7)
        ps.forEach { it.skills.lifepoints = 99 }
        k.npc.skills.lifepoints = 5; k.npc.impactHandler.handleImpact(p, 20, CombatStyle.MELEE)
        TestUtils.advanceTicks(4, false)
        assertEquals("IMPOSSIBLE!", k.said.last())
        println("kal'ger: his blast leaves ${ps.map { it.skills.lifepoints }}")
        assertTrue(p.skills.lifepoints in 1..10); assertTrue(q.skills.lifepoints == 99 || q.skills.lifepoints in 1..10)
        repeat(15) { TestUtils.advanceTicks(1, false) }
        assertFalse(k.npc.isActive); assertFalse(k.sphere!!.isActive); assertTrue(ps.all { it.skills.lifepoints > 0 })
    }

    @Test fun whoever_is_past_the_lava_as_kal_ger_dies_is_brought_back() {
        for (turns in listOf(0, 3)) withKalGer("far$turns", mates = 1, turns = turns, step = 3) { ps, _, k ->
            val (p, q) = ps
            on(k, ps, 6); beside(k, p); k.at(q, 6, 11); assertTrue(k.past(q.location))
            k.npc.skills.lifepoints = 5; k.npc.impactHandler.handleImpact(p, 20, CombatStyle.MELEE)
            TestUtils.advanceTicks(20, false)
            assertFalse(k.npc.isActive); assertFalse(k.past(q.location), "turned $turns: still at ${q.location}")
        }
    }

    @Test fun kal_ger_s_warped_sphere_carries_the_party_over_the_lava_and_back() {
        for (turns in 0..3) withKalGer("sphere$turns", turns = turns, step = 3) { ps, d, k ->
            val (p) = ps; val s = k.sphere!!
            /** By each way of touching it; it lands them at ([x], [y]), unless he burns them first for staying past the lava. */
            fun touch(x: Int, y: Int, how: Int): Boolean {
                s.isWalks = false; s.walkingQueue.reset()
                s.properties.teleportLocation = s.properties.spawnLocation; TestUtils.advanceTicks(2, false)
                val at = s.location
                val (dx, dy) = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).first { (x, y) -> (-1..1).none { Bosses.blocked(at.transform(x * it, y * it, 0)) } }
                feed(p); p.properties.teleportLocation = at.transform(dx, dy, 0); TestUtils.advanceTicks(1, false); feed(p)
                when (how) {
                    0 -> { p.walkingQueue.reset(); p.walkingQueue.addPath(at.x, at.y) } // onto it
                    1 -> { s.walkingQueue.reset(); s.walkingQueue.addPath(at.x + 2 * dx, at.y + 2 * dy) } // it comes over them
                    2 -> { p.walkingQueue.reset(); p.walkingQueue.addPath(at.x, at.y); s.walkingQueue.reset(); s.walkingQueue.addPath(at.x + dx, at.y + dy) } // past one another
                    else -> { p.walkingQueue.reset(); p.walkingQueue.isRunning = true; p.walkingQueue.addPath(at.x - dx, at.y - dy) } // at a run
                }
                val to = d.map.tile(d.layout.boss, x, y); var n = 0
                k.npc.properties.combatPulse.stop()
                while (p.location != to) { if (k.burning) { free(k, ps); return false }; assertTrue(n++ < 10, "turned $turns, way $how: ${p.location} not $to"); TestUtils.advanceTicks(1, false) }
                assertEquals(10, lost(p)); assertTrue(n >= 5, "turned $turns, way $how: after $n")
                TestUtils.advanceTicks(2, false); return true
            }
            // while he is unarmed or has the longsword it does nothing
            s.isWalks = false; s.walkingQueue.reset(); TestUtils.advanceTicks(1, false)
            feed(p); p.properties.teleportLocation = s.location; TestUtils.advanceTicks(8, false); assertEquals(s.location, p.location); assertEquals(0, lost(p))
            for ((f, to) in listOf(3 to (6 to 11), 4 to (10 to 4), 5 to (10 to 11), 6 to (10 to 4))) {
                on(k, ps, f)
                for (how in 0..3) { var tries = 0; while (!touch(to.first, to.second, how)) assertTrue(tries++ < 3) }
            }
        }
    }

    @Test fun kal_ger_fights_a_party_to_the_end_by_himself() {
        for (turns in 0..3) withKalGer("whole$turns", mates = 2, turns = turns, step = 1) { ps, d, k ->
            k.npc.isAggressive = true; k.sphere!!.isWalks = false // it would carry one of them over, and he burns the party for that
            var n = 0
            while (k.npc.skills.lifepoints > 0) {
                assertTrue(n++ < 1500, "form ${k.form}, ${k.npc.skills.lifepoints} left, ${k.done}")
                ps.forEach { if (it.skills.lifepoints < 50) feed(it) }
                if (n % 4 == 0) { val p = ps[n / 4 % 3]; if (k.npc.isAttackable(p, CombatStyle.RANGE, false)) k.npc.impactHandler.handleImpact(p, 12, CombatStyle.RANGE) }
                TestUtils.advanceTicks(1, false)
                assertEquals(d.layout.boss, d.map.roomAt(k.npc.location))
            }
            println("kal'ger turned $turns: dead after $n ticks, ${k.done}")
            assertEquals(6, k.form)
            for (m in listOf(KalGer.Move.MELEE, KalGer.Move.STAFF, KalGer.Move.BOW)) assertTrue(k.done[m]!! >= 5, "$m ${k.done}")
            assertNull(k.done[KalGer.Move.BURN], "he walks up to whoever does not come to him")
        }
    }

    @Test fun kal_ger_s_animations_and_sounds_are_his_own() = withKalGer("own", step = 5) { ps, _, k ->
        val blocks = listOf(14370, 14418, 14418, 14971, 14539, 14965)
        for (f in 1..6) {
            on(k, ps, f)
            val def = k.npc.definition
            assertEquals(Dg.seq(blocks[f - 1]), k.npc.properties.defenceAnimation.id); assertEquals(Dg.seq(14964), k.npc.properties.deathAnimation.id)
            assertEquals("The leader and namesake of the Kal'Gerion.", def.examine)
            assertNull(def.handlers["spell_id"]?.takeIf { it != -1 && it != 0 })
        }
        for (a in KalGer.SWINGS + listOf(14968, 14995, 14964)) assertTrue(MonsterSounds.voiced(Bosses.anim(a)), "$a")
        assertEquals(listOf(14620, 14621, 14622), listOf(13493, 13494, 14539).map(Dg::seq)); assertEquals(listOf(3710, 3711), listOf(2435, 2437).map(Dg::spot))
        assertTrue(k.npc.isPoisonImmune)
    }
}
