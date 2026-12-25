package content

import TestUtils
import content.minigame.dungeoneering.*
import core.api.isPoisoned
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * The Furnished bosses' own mechanics (FurnishedBosses.kt), each on a floor-29 boss room with the party in it, the boss
 * unaggressive and still so its specials keep out of each test's way.
 */
class DungeonFurnishedBossesTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); FurnishedBossListeners().defineListeners() } }

    private fun withBoss(boss: Boss, tag: String, mates: Int = 0, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(29, it) == boss }
        val p = TestUtils.getMockPlayer("dgfu-$tag")
        val others = (1..mates).map { TestUtils.getMockPlayer("dgfu-$tag-$it").also { q -> q.inventory.clear(); q.equipment.clear(); q.properties.isRetaliating = false; q.skills.setStaticLevel(Skills.HITPOINTS, 99) } }
        try {
            p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
            val d = Dungeon(DungeonSettings(29, 1, DungeonSize.SMALL, 1 + mates), listOf(p) + others, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val npc = d.bossMonster!!
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
            TestUtils.advanceTicks(1, false)
            npc.properties.combatPulse.stop()
            assertEquals(boss, d.boss)
            assertEquals(Monsters.BOSS_NAMES.getValue(boss), npc.name)
            body(p, d, npc.fight!!)
        } finally { (others + p).forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    /** The Rammernaut and a party of 1 + [mates], everyone strong enough to live through him. */
    private fun withRam(tag: String, mates: Int = 0, body: (List<Player>, Dungeon, Rammernaut) -> Unit) = withBoss(Boss.RAMMERNAUT, tag, mates) { _, d, f ->
        val ps = d.players.toList()
        for (q in ps) {
            q.skills.setStaticLevel(Skills.PRAYER, 70); q.skills.prayerPoints = 70.0
            q.skills.lifepoints = 5000
        }
        body(ps, d, f as Rammernaut)
    }
    private fun Dungeon.at(e: Rammernaut, x: Int, y: Int) = map.roomBase(e.npc.room).transform(x, y, 0)
    private fun place(r: Rammernaut, d: Dungeon, him: Pair<Int, Int>, vararg ps: Pair<Player, Pair<Int, Int>>) {
        r.npc.properties.teleportLocation = d.at(r, him.first, him.second)
        for ((p, l) in ps) p.properties.teleportLocation = d.at(r, l.first, l.second)
        TestUtils.advanceTicks(1, false)
    }
    private val melee = PrayerType.PROTECT_FROM_MELEE

    @Test fun rammernaut_s_charge_flings_stuns_and_shuts_all_prayer() = withRam("ram") { ps, d, r ->
        val p = ps[0]; val npc = r.npc
        for (q in listOf(melee, PrayerType.THICK_SKIN)) assertTrue(p.prayer.toggle(q))
        place(r, d, 6 to 10, p to (7 to 7))
        val lp = p.skills.lifepoints
        r.charge(p)
        TestUtils.advanceTicks(Rammernaut.WIND_UP - 1, false)
        assertEquals(d.at(r, 6, 10), npc.location, "he turns first")
        repeat(4) { if (r.charging != null) TestUtils.advanceTicks(1, false) }
        assertNull(r.charging, "he has reached the player")
        assertEquals(lp, p.skills.lifepoints, "hurt only as they land")
        TestUtils.advanceTicks(4, false)
        assertEquals(d.at(r, 7, 1), p.location, "six squares straight back")
        assertTrue(lp - p.skills.lifepoints in (r.most + 1) / 2..r.most, "through prayer: ${lp - p.skills.lifepoints} of ${r.most}")
        assertTrue(p.prayer.active.isEmpty(), "every prayer out")
        assertTrue(core.api.isStunned(p))
        p.prayer.toggle(PrayerType.THICK_SKIN)
        TestUtils.advanceTicks(1, false)
        assertTrue(p.prayer.active.isEmpty(), "and kept out")
        core.api.forceWalk(p, d.at(r, 7, 3), "")
        TestUtils.advanceTicks(3, false)
        assertEquals(d.at(r, 7, 1), p.location, "no walking while stunned")
        TestUtils.advanceTicks(Rammernaut.STUN, false)
        assertFalse(core.api.isStunned(p))
        TestUtils.advanceTicks(Rammernaut.NO_PRAYER, false)
        assertTrue(p.prayer.toggle(melee)); TestUtils.advanceTicks(1, false)
        r.noPrayer.clear()
        r.died()
        assertFalse(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.NICE_TO_MEET_YOU_WALL), "charged")
    }

    @Test fun rammernaut_follows_the_charge_with_a_crush_through_prayer_that_lowers_defence() = withRam("ramcrush") { ps, d, r ->
        val p = ps[0]
        p.skills.setStaticLevel(Skills.DEFENCE, 50); p.skills.setLevel(Skills.DEFENCE, 50)
        place(r, d, 6 to 9, p to (7 to 5))
        r.done.clear(); r.charge(p)
        repeat(40) { p.skills.lifepoints = 5000; if (Rammernaut.Move.CRUSH !in r.done) TestUtils.advanceTicks(1, false) }
        assertEquals(1, r.done[Rammernaut.Move.CRUSH], "his next blow: ${r.done}")
        assertEquals(setOf(Rammernaut.Move.CHARGE, Rammernaut.Move.CRUSH), r.done.keys)
        r.npc.properties.combatPulse.stop()
        TestUtils.advanceTicks(2, false)
        assertEquals(49, p.skills.getLevel(Skills.DEFENCE), "by one, whether or not it hurt")
        // through prayer
        p.skills.setStaticLevel(Skills.DEFENCE, 1); r.noPrayer.clear(); p.prayer.toggle(melee)
        place(r, d, 6 to 6, p to (7 to 5))
        fun hurt(spin: () -> Unit): Int { val lp = 5000; p.skills.lifepoints = lp; spin(); TestUtils.advanceTicks(3, false); r.npc.properties.combatPulse.stop(); return lp - p.skills.lifepoints }
        assertTrue((1..12).maxOf { hurt { r.spin(p) } } > 0, "the crush")
        assertTrue(melee in p.prayer.active)
        assertEquals(0, (1..12).maxOf { hurt { r.spin() } }, "the spin does not")
    }

    @Test fun rammernaut_s_spin_reaches_two_squares() = withRam("ramspin", mates = 2) { ps, d, r ->
        for (q in ps) { q.skills.setStaticLevel(Skills.DEFENCE, 1) }
        place(r, d, 6 to 6, ps[0] to (7 to 5), ps[1] to (9 to 6), ps[2] to (10 to 6))
        repeat(12) { r.spin(); TestUtils.advanceTicks(3, false); r.npc.properties.combatPulse.stop() }
        assertTrue(ps[0].skills.lifepoints < 5000); assertTrue(ps[1].skills.lifepoints < 5000, "two off")
        assertEquals(5000, ps[2].skills.lifepoints, "three off")
    }

    @Test fun rammernaut_runs_into_the_wall_past_one_who_steps_aside_and_lies_there() = withRam("ramwall") { ps, d, r ->
        val p = ps[0]; val npc = r.npc
        place(r, d, 6 to 8, p to (7 to 2))
        r.charge(p)
        TestUtils.advanceTicks(Rammernaut.WIND_UP + 2, false)
        p.walkingQueue.reset(); p.walkingQueue.setRunning(true)
        d.at(r, 1, 1).let { p.walkingQueue.addPath(it.x, it.y) }
        repeat(12) { if (r.charging != null) TestUtils.advanceTicks(1, false) }
        assertNull(r.charging)
        assertEquals(5000, p.skills.lifepoints, "missed")
        assertFalse(core.api.isStunned(p))
        val fell = npc.location
        assertEquals(1, fell.y - d.map.roomBase(npc.room).y, "at the wall")
        assertEquals(Rammernaut.DOWN - 1, r.busyUntil - core.api.getWorldTicks())
        repeat(Rammernaut.DOWN - 2) {
            npc.impactHandler.manualHit(p, 1, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            TestUtils.advanceTicks(1, false)
            assertEquals(fell, npc.location, "down, and hit there")
            assertNull(r.target())
        }
        TestUtils.advanceTicks(4, false)
        assertEquals(p, r.target(), "up again and at them")
        r.died()
        assertTrue(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.NICE_TO_MEET_YOU_WALL))
    }

    @Test fun rammernaut_falls_at_once_in_a_corner_and_runs_on_when_his_target_is_gone() = withRam("ramcorner") { ps, d, r ->
        val p = ps[0]; val npc = r.npc
        for ((x, y) in listOf(1 to 1, 1 to 13, 13 to 1, 13 to 13)) {
            place(r, d, x to y, p to (7 to 7))
            r.charge(p)
            TestUtils.advanceTicks(Rammernaut.WIND_UP + 1, false)
            assertNull(r.charging, "from $x, $y")
            assertEquals(d.at(r, x, y), npc.location)
            TestUtils.advanceTicks(Rammernaut.DOWN + 1, false)
            npc.properties.combatPulse.stop()
        }
        assertEquals(5000, p.skills.lifepoints)
        place(r, d, 6 to 10, p to (7 to 6))
        r.charge(p)
        TestUtils.advanceTicks(Rammernaut.WIND_UP, false)
        p.properties.teleportLocation = d.map.tile(d.layout.start, 7, 7)
        repeat(14) { if (r.charging != null) TestUtils.advanceTicks(1, false) }
        assertNull(r.charging)
        assertTrue(npc.location.y - d.map.roomBase(npc.room).y in listOf(1, 13) || npc.location.x - d.map.roomBase(npc.room).x in listOf(1, 13), "at a wall")
        assertEquals(5000, p.skills.lifepoints)
    }

    @Test fun rammernaut_reaches_whoever_stands_still_wherever_they_are() = withRam("ramall") { ps, d, r ->
        val p = ps[0]
        val spots = (1..14).flatMap { x -> (1..14).map { x to it } }.shuffled().take(80)
        for (s in spots) {
            val from = (2..12).random() to (2..12).random()
            place(r, d, from, p to s)
            p.skills.lifepoints = 5000
            r.charge(p)
            repeat(Rammernaut.WIND_UP + 12) { if (r.charging != null) TestUtils.advanceTicks(1, false) }
            val under = s.first - from.first in 0..1 && s.second - from.second in 0..1
            TestUtils.advanceTicks(4, false)
            if (!under) assertTrue(p.skills.lifepoints < 5000, "from $from at $s")
            r.left(p); TestUtils.advanceTicks(10, false); r.npc.properties.combatPulse.stop()
        }
    }

    @Test fun rammernaut_bowls_over_whoever_is_in_the_way() = withRam("ramway", mates = 2) { ps, d, r ->
        place(r, d, 6 to 11, ps[0] to (7 to 2), ps[1] to (7 to 7), ps[2] to (11 to 7))
        r.charge(ps[0])
        TestUtils.advanceTicks(Rammernaut.WIND_UP + 7, false)
        assertTrue(ps[1].skills.lifepoints < 5000, "in his way")
        assertEquals(5000, ps[2].skills.lifepoints, "off to the side")
    }

    /** His fight left to itself for [ticks]: what he did, how often he fell, and the shortest gap between shouts. */
    private fun ramFight(r: Rammernaut, p: Player, ticks: Int, prayer: Boolean, near: Boolean): Map<Rammernaut.Move, Int> {
        r.done.clear(); r.npc.attack(p)
        val base = r.dungeon.map.roomBase(r.npc.room)
        var idle = 0; var last = 0
        repeat(ticks) {
            p.skills.lifepoints = 5000; p.skills.prayerPoints = 70.0; p.skills.setLevel(Skills.DEFENCE, 1)
            r.npc.skills.lifepoints = r.npc.skills.maximumLifepoints
            if (prayer && p !in r.noPrayer && p !in r.noProtection && melee !in p.prayer.active) p.prayer.toggle(melee)
            if (!near && r.charging == null && !core.api.isStunned(p) && Bosses.gap(r.npc, p.location) < 5) // off to whichever corner is farthest
                p.properties.teleportLocation = listOf(2 to 2, 2 to 13, 13 to 2, 13 to 13).map { (x, y) -> base.transform(x, y, 0) }.maxBy { it.getDistance(r.npc.location) }
            TestUtils.advanceTicks(1, false)
            val n = r.done.values.sum()
            idle = if (n != last || !near) 0 else idle + 1
            last = n
            assertTrue(idle < 45, "he stands idle: ${r.npc.location} ${p.location} ${r.charging} ${r.target()}")
        }
        return r.done.toMap()
    }

    @Test fun rammernaut_charges_seldom_unless_one_prays_against_melee() = withRam("ramfight") { ps, _, r ->
        val p = ps[0]
        assertEquals(6, r.npc.properties.attackSpeed)
        val plain = ramFight(r, p, 1800, prayer = false, near = true)
        val prayed = ramFight(r, p, 1800, prayer = true, near = true)
        val off = ramFight(r, p, 1800, prayer = false, near = false)
        println("rammernaut: level ${r.npc.definition.combatLevel}, most ${r.most}; plain $plain, prayed $prayed, kept away from $off")
        for (m in Rammernaut.Move.values()) assertTrue((plain[m] ?: 0) > 0, "$m in $plain")
        assertTrue(plain.getValue(Rammernaut.Move.SWING) > plain.getValue(Rammernaut.Move.SPIN))
        assertTrue(prayed.getValue(Rammernaut.Move.CHARGE) > 2 * plain.getValue(Rammernaut.Move.CHARGE), "$prayed against $plain")
        assertTrue((off[Rammernaut.Move.CHARGE] ?: 0) in 5..60, "$off")
    }

    @Test fun rammernaut_s_lookalike_blow_puts_out_protection_prayers_alone() = withRam("rambreak") { ps, d, r ->
        val p = ps[0]
        place(r, d, 6 to 6, p to (7 to 5))
        val h = r.handler
        val seen = HashSet<Boolean>()
        repeat(400) {
            if (seen.size == 2) return@repeat
            r.noProtection.clear(); r.noPrayer.clear(); p.skills.prayerPoints = 70.0
            for (q in listOf(melee, PrayerType.THICK_SKIN)) if (q !in p.prayer.active) p.prayer.toggle(q)
            val before = r.done[Rammernaut.Move.BREAKER] ?: 0; val all = r.done.values.sum()
            val s = BattleState(r.npc, p)
            val swung = h.swing(r.npc, p, s)
            if (swung < 0) { r.npc.animator.reset(); if (r.charging != null) { while (r.charging != null) TestUtils.advanceTicks(1, false); r.npc.properties.combatPulse.stop(); place(r, d, 6 to 6, p to (7 to 5)) }; return@repeat }
            h.visualize(r.npc, p, s); h.adjustBattleState(r.npc, p, s); h.impact(r.npc, p, s)
            val breaker = (r.done[Rammernaut.Move.BREAKER] ?: 0) > before
            assertEquals(all + 1, r.done.values.sum())
            assertEquals(0, s.estimatedHit.coerceAtLeast(0), "Protect from Melee stops both")
            assertEquals(!breaker, melee in p.prayer.active)
            assertTrue(PrayerType.THICK_SKIN in p.prayer.active)
            assertEquals(Dg.seq(if (breaker) 13706 else 13703), r.npc.animator.animation.id)
            seen += breaker
        }
        assertEquals(2, seen.size)
    }

    @Test fun no_binding_spell_holds_the_rammernaut() = withRam("rambind") { ps, _, r ->
        r.hit(BattleState(ps[0], r.npc).also { it.spell = content.skill.magic.BindSpell() })
        r.npc.locks.lockMovement(25)
        TestUtils.advanceTicks(2, false)
        assertFalse(r.npc.locks.isMovementLocked)
        TestUtils.advanceTicks(8, false)
        r.npc.locks.lockMovement(17)
        TestUtils.advanceTicks(2, false)
        assertTrue(r.npc.locks.isMovementLocked, "a snare of another kind does")
        r.npc.locks.unlockMovement()
    }

    @Test fun rammernaut_s_numbers_are_the_wiki_s() = withRam("ramnum") { ps, d, r ->
        assertEquals(listOf(17, 23, 31, 65), listOf(88, 116, 154, 416).map { Rammernaut.most(it) })
        val npcs = (9767..9780).map { core.game.node.entity.npc.NPC(Dg.npc(it), ps[0].location).also { n -> n.init(); n.clear() } }
        val life = npcs.associate { it.definition.combatLevel to it.skills.maximumLifepoints }
        assertEquals(listOf(95, 170, 281, 1070), listOf(88, 116, 154, 416).map { life[it] })
        assertEquals(life.toSortedMap().values.toList(), life.values.sorted(), "more with each level")
        assertEquals(life.keys.map { Rammernaut.most(it) }, life.keys.map { Rammernaut.most(it) }.sorted())
        for (s in listOf(13698, 13701, 13702, 13703, 13705, 13706, 13707)) assertEquals(s != 13698, MonsterSounds.voiced(Bosses.anim(s)), "$s")
        for (n in npcs) assertEquals(listOf(13703, 13701, 13702).map { Dg.seq(it) }, n.properties.run { listOf(attackAnimation, defenceAnimation, deathAnimation) }.map { it.id }, "swing, block and fall")
        assertEquals(setOf(d.at(r, 7, 7)), setOf(r.npc.properties.spawnLocation), "his own spot")
        assertTrue(Smuggler.advice(d)!!.startsWith("Rammernaut is a brutish human."))
    }

    @Test fun rammernaut_killed_uncharged_ticks_off_nice_to_meet_you_wall() = withBoss(Boss.RAMMERNAUT, "ram2") { p, _, f ->
        f.died()
        assertTrue(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.NICE_TO_MEET_YOU_WALL))
    }

    @Test fun stomp_faces_the_room_and_cover_works_only_behind_fallen_debris() = withBoss(Boss.STOMP, "cover") { p, d, f ->
        val s = f as Stomp
        val npc = s.npc
        val toward = core.game.world.map.Direction.getDirection(d.map.tile(npc.room, 7, 10), d.map.tile(npc.room, 7, 2))
        assertEquals(toward, npc.direction)
        assertFalse(npc.face(p))
        s.stand()
        val rock = npc.centerLocation.transform(toward, 4)
        val behind = rock.transform(toward, 1)
        s.shadows.clear()
        s.shadows.add(rock)
        repeat(Stomp.FALL - 1) { TestUtils.advanceTicks(1, false) }
        assertFalse(s.sheltered(behind))
        TestUtils.advanceTicks(1, false)
        assertTrue(s.sheltered(behind))
        assertFalse(s.sheltered(rock))
        assertTrue(Stomp.BEAM > Stomp.FALL)
    }

    @Test fun stomp_s_lodestones_take_a_bar_only_with_both_crystals_in() = withBoss(Boss.STOMP, "stomp") { p, _, f ->
        val s = f as Stomp
        s.npc.skills.lifepoints = s.npc.skills.maximumLifepoints * 6 / 10
        TestUtils.advanceTicks(1, false)
        assertTrue(s.stance > 0, "below two thirds it stands guard")
        val hit = BattleState(p, s.npc).apply { style = CombatStyle.MELEE; estimatedHit = 50 }
        s.hit(hit)
        assertTrue(hit.estimatedHit <= 0, "invulnerable while it stands")
        assertEquals(11, s.shadows.size)
        val crystal = Dg.obj(Stomp.CRYSTALS[s.colour])
        p.inventory.add(Item(crystal, 2))
        s.charge(p, 0); s.charge(p, 1)
        assertTrue(s.charged.all { it })
        assertFalse(p.inventory.contains(crystal, 1), "both crystals placed")
        repeat(Stomp.STANCE + 1) { TestUtils.advanceTicks(1, false) }
        assertEquals(1, s.stage, "a bar gone")
        assertTrue(s.npc.skills.lifepoints <= s.npc.skills.maximumLifepoints * 2 / 3)
    }

    @Test fun har_lakk_s_miasma_portal_poisons_and_his_death_cures_it() = withBoss(Boss.HARLAKK_THE_RIFTSPLITTER, "harlakk") { p, _, f ->
        val h = f as HarLakk
        h.portal(p, 1)
        assertEquals(1, h.portals.size)
        TestUtils.advanceTicks(3, false)
        assertTrue(isPoisoned(p), "poisoned standing in the miasma")
        h.died()
        assertFalse(isPoisoned(p), "his death cures it")
        // through Protect from Magic his magic drains prayer instead
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        h.magic(p)
        assertTrue(p.skills.prayerPoints < 99.0)
    }

    @Test fun lexicus_reflects_melee_calls_his_army_and_bursts_books_where_you_stood() = withBoss(Boss.LEXICUS_RUNEWRIGHT, "lexicus") { p, _, f ->
        val l = f as Lexicus
        var lp = p.skills.lifepoints
        l.hit(BattleState(p, l.npc).apply { style = CombatStyle.MELEE; estimatedHit = 90 })
        TestUtils.advanceTicks(1, false)
        assertTrue(p.skills.lifepoints < lp, "a third rebounds")
        l.army()
        assertEquals(2, l.books.size)
        assertTrue(l.books.all { it.name.startsWith("Tome of") })
        lp = p.skills.lifepoints
        l.bookBarrage()
        assertTrue(p.location in l.barrage)
        TestUtils.advanceTicks(5, false)
        assertTrue(p.skills.lifepoints < lp, "the books burst where you stood")
        l.died()
        assertTrue(l.books.isEmpty())
    }

    @Test fun sagittare_shrugs_off_arrows_and_rains_them_as_he_weakens() = withBoss(Boss.SAGITTARE, "sag") { p, _, f ->
        val s = f as Sagittare
        val ranged = BattleState(p, s.npc).apply { style = CombatStyle.RANGE; estimatedHit = 100 }
        s.hit(ranged)
        assertEquals(40, ranged.estimatedHit)
        val at = s.npc.location
        s.npc.skills.lifepoints = s.npc.skills.maximumLifepoints * 7 / 10
        TestUtils.advanceTicks(1, false)
        assertNotNull(s.rain, "below three quarters, arrow rain")
        assertEquals(2, s.marks)
        repeat(10) { TestUtils.advanceTicks(1, false) }
        assertNull(s.rain)
        assertNotEquals(at, s.npc.location, "he lands elsewhere")
    }

    @Test fun the_night_gazer_is_hurt_only_through_lit_pillars_and_rises_once() = withBoss(Boss.NIGHT_GAZER_KHIGHORAHK, "gazer") { p, _, f ->
        val g = f as NightGazer
        val dark = BattleState(p, g.npc).apply { style = CombatStyle.MAGIC; estimatedHit = 80 }
        g.hit(dark)
        assertEquals(0, dark.estimatedHit, "no pillar lit")
        val pillar = g.pillars().first()
        g.light(pillar, p)
        assertTrue(g.lit.isEmpty(), "no tinderbox")
        p.inventory.add(Item(Dg.obj(Provisions.TINDERBOX)))
        g.light(pillar, p)
        assertEquals(1, g.lit.size)
        val one = BattleState(p, g.npc).apply { style = CombatStyle.MAGIC; estimatedHit = 80 }
        g.hit(one)
        assertEquals(20, one.estimatedHit, "a quarter through one pillar")
        val id = g.npc.id
        val kill = BattleState(p, g.npc).apply { style = CombatStyle.MAGIC; estimatedHit = 4 * (g.npc.skills.lifepoints + 10) }
        g.hit(kill)
        assertTrue(g.second, "he rejuvenates")
        assertEquals(id + 14, g.npc.id)
        assertEquals(g.npc.skills.maximumLifepoints, g.npc.skills.lifepoints)
        assertEquals(4, g.lit.size, "his pillars all lit after")
    }

    @Test fun the_night_gazer_starts_in_a_starting_form_and_rises_in_its_own_pair() {
        val name = Monsters.BOSS_NAMES.getValue(Boss.NIGHT_GAZER_KHIGHORAHK)
        val top = Monsters.level(Int.MAX_VALUE, DungeonSettings(29, 6, DungeonSize.MEDIUM, Floors.MAX_PARTY, hard = true)) * 3 / 2
        val starts = (1..top).map { Monsters.pick(name, it)!! }.distinct()
        assertTrue(starts.all { it in NightGazer.STARTING }, "only his starting forms: $starts")
        val pairs = starts.map { id ->
            val second = core.cache.def.impl.NPCDefinition.forId(NightGazer.rejuvenated(id))
            assertEquals(name, second.name)
            core.cache.def.impl.NPCDefinition.forId(id).combatLevel to second.combatLevel
        }
        assertEquals(listOf(39 to 36, 85 to 73, 117 to 100, 143 to 122, 172 to 148, 186 to 174, 206 to 193), pairs)
    }
}
