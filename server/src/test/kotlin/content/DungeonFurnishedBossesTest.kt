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

/** With [p]'s familiar before him, [f]'s boss goes for [p]. */
internal fun turnsFromAFamiliar(p: Player, f: BossFight) {
    p.familiarManager.summon(Item(content.skill.summoning.Pets.CAT.grownItemId), true, false)
    val cat = p.familiarManager.familiar
    cat.properties.teleportLocation = p.location; TestUtils.advanceTicks(2, false)
    f.npc.attack(cat); TestUtils.advanceTicks(10, false)
    assertSame(p, f.target(), "${f.npc.name} fights the party")
    p.familiarManager.dismiss()
}

/**
 * The Furnished bosses' own mechanics (FurnishedBosses.kt), each on a floor-29 boss room with the party in it, the boss
 * unaggressive and still so its specials keep out of each test's way.
 */
class DungeonFurnishedBossesTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); FurnishedBossListeners().defineListeners()
        for (t in listOf(core.game.system.timer.impl.Frozen(), core.game.system.timer.impl.FrozenImmunity())) core.game.system.timer.TimerRegistry.registerTimer(t)
    } }

    /** How often [boss]'s room is turned on floor 29 of [seed], for a party of [size]. */
    private fun turnsOf(boss: Boss, seed: Long, size: Int): Int {
        val s = DungeonSettings(29, 1, DungeonSize.SMALL, size)
        val layout = DungeonGenerator.generate(Floors.rules(s) { 99 }, seed)
        return DungeonPlan.plan(layout, Floors.theme(29), Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }
            .filter { it.kind != RoomKind.START || it.x == Floors.startColumn(s.complexity) }, kotlin.random.Random(seed), Bosses.ROOMS[boss]).getValue(layout.boss).turns
    }

    private fun withBoss(boss: Boss, tag: String, mates: Int = 0, turns: Int? = null, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(29, it) == boss && (turns == null || turnsOf(boss, it, 1 + mates) == turns) }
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

    /** Stomp and a party of 1 + [mates] in his room turned [turns] times (any turn: null), everyone strong enough to live through him. */
    private fun withStomp(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, Stomp) -> Unit) = withBoss(Boss.STOMP, "st$tag", mates, turns) { _, d, f ->
        val ps = d.players.toList()
        for (q in ps) { q.skills.setStaticLevel(Skills.PRAYER, 70); q.skills.prayerPoints = 70.0; q.skills.lifepoints = 5000 }
        body(ps, d, f as Stomp)
    }
    private fun Dungeon.t(x: Int, y: Int) = map.tile(layout.boss, x, y)
    private fun Dungeon.put(vararg at: Pair<Player, Pair<Int, Int>>) {
        for ((p, l) in at) p.properties.teleportLocation = t(l.first, l.second)
        TestUtils.advanceTicks(1, false)
    }
    private fun max(s: Stomp) = s.npc.skills.maximumLifepoints
    /** Takes [s] down to the end of this third, and waits for his stance. */
    private fun down(s: Stomp) {
        s.npc.skills.lifepoints = if (s.stage == 2) 1 else max(s) * (2 - s.stage) / 3
        TestUtils.advanceTicks(1, false)
        assertTrue(s.invulnerable, "third ${s.stage}")
    }
    /** Puts both crystals in, given to [p], and waits for the light to go. */
    private fun through(s: Stomp, p: Player) {
        p.inventory.add(Item(Dg.obj(Stomp.CRYSTALS[s.colour]), 2))
        s.charge(p, 0); s.charge(p, 1)
        TestUtils.advanceTicks(Stomp.STANCE, false)
        assertFalse(s.invulnerable)
    }
    private fun loc(l: Location) = core.game.world.map.RegionManager.getObject(l.x, l.y, l.z, type = 10)?.takeIf { it.isActive }?.id
    private val missiles = PrayerType.PROTECT_FROM_MISSILES

    @Test fun stomp_stands_in_the_wall_between_his_lodestones_in_every_turn_of_his_room() {
        for (turns in 0..3) withStomp("wall$turns", turns = turns) { ps, d, s ->
            val npc = s.npc; val room = npc.room
            assertEquals(turns, d.plan.getValue(room).turns)
            val (x, y) = DungeonMap.turnSized(6, 9, 4, 4, turns)
            assertEquals(d.map.roomBase(room).transform(x, y, 0), npc.location, "turned $turns: in the wall")
            assertEquals(core.game.world.map.Direction.getDirection(d.t(7, 10), d.t(7, 2)), npc.direction, "turned $turns: looking into the room")
            assertFalse(npc.face(ps[0]), "he does not turn")
            assertEquals(listOf(d.t(5, 10), d.t(10, 10)), s.lodestones(), "turned $turns")
            assertEquals(listOf(Dg.loc(Stomp.IDLE), Dg.loc(Stomp.IDLE + 1)), s.lodestones().map { loc(it) })
            // a bow or a spell reaches him from wherever they can stand, and he them
            val open = (1..14).flatMap { a -> (1..14).map { b -> a to b } }.filter { (a, b) ->
                !Bosses.blocked(d.t(a, b)) && core.game.world.map.path.Pathfinder.find(d.t(7, 1), d.t(a, b)).let { it.isSuccessful && !it.isMoveNear } }
            assertTrue(open.size > 70, "turned $turns: ${open.size} tiles")
            val dark = open.filter { (a, b) -> ps[0].location = d.t(a, b); !core.game.node.entity.combat.CombatSwingHandler.isProjectileClipped(ps[0], npc, false) }
            assertEquals(emptyList<Any>(), dark, "turned $turns: no shot at him from there")
            assertEquals(emptyList<Any>(), open.filter { (a, b) -> ps[0].location = d.t(a, b); s.handler.canSwing(npc, ps[0]) != core.game.node.entity.combat.InteractionType.STILL_INTERACT }, "turned $turns: he cannot reach")
        }
    }

    /** His fight left to itself for [ticks]: what he did; his swings are four ticks apart, no more and no less. */
    private fun stompFight(s: Stomp, p: Player, ticks: Int): Map<Stomp.Attack, Int> {
        s.done.clear(); s.npc.attack(p)
        val hold = if (s.stage == 2) max(s) / 3 else max(s) * (3 - s.stage) / 3
        val at = ArrayList<Int>(); var last = 0
        repeat(ticks) {
            p.skills.lifepoints = 5000; s.npc.skills.lifepoints = hold
            TestUtils.advanceTicks(1, false)
            val n = s.done.values.sum()
            if (n != last) at += it
            last = n
            assertEquals(at.size, n)
        }
        assertEquals(setOf(4), at.zipWithNext { a, b -> b - a }.toSet(), "a swing every four ticks, all along: ${at.size} in $ticks")
        assertTrue(at.first() < 8)
        s.npc.properties.combatPulse.stop()
        return s.done.toMap()
    }

    @Test fun stomp_fights_on_by_thirds_near_and_far_in_every_turn_of_his_room() {
        val near = arrayOf(HashMap<Stomp.Attack, Int>(), HashMap(), HashMap()); val far = arrayOf(HashMap<Stomp.Attack, Int>(), HashMap(), HashMap())
        for (turns in 0..3) withStomp("fight$turns", turns = turns) { ps, d, s ->
            val p = ps[0]
            for (third in 0..2) {
                assertEquals(third, s.stage)
                for ((spot, seen) in listOf((7 to 8) to near[third], (listOf(2 to 2, 7 to 2, 11 to 6, 13 to 7)[turns]) to far[third])) {
                    s.rocks.toList().forEach { l -> while (l in s.rocks) { s.stones(); TestUtils.advanceTicks(3, false) } }
                    d.put(p to spot)
                    for ((k, n) in stompFight(s, p, 600)) seen.merge(k, n, Int::plus)
                }
                if (third < 2) { down(s); through(s, p) }
            }
        }
        val a = Stomp.Attack.values()
        assertEquals(setOf(a[0], a[1]), near[0].keys, "first third, beside him"); assertEquals(setOf(a[1]), far[0].keys, "and away")
        assertEquals(setOf(a[0], a[1], a[2]), near[1].keys, "second"); assertEquals(setOf(a[1], a[2]), far[1].keys)
        assertEquals(a.toSet(), near[2].keys, "last"); assertEquals(setOf(a[1], a[2], a[3]), far[2].keys)
        println("Stomp near ${near.toList()} far ${far.toList()}")
    }

    @Test fun stomp_loses_a_third_only_with_both_crystals_in_and_takes_it_back_otherwise() = withStomp("thirds") { ps, d, s ->
        val p = ps[0]; val npc = s.npc
        d.put(p to (7 to 5)); npc.attack(p)
        val names = ArrayList<String>()
        for (third in 0..2) {
            val lights = Stomp.CHARGE + 2 * s.colour; val crystal = Dg.obj(Stomp.CRYSTALS[s.colour])
            names += core.api.getItemName(crystal).lowercase()
            down(s)
            val lp = npc.skills.lifepoints
            assertEquals(listOf(Dg.loc(lights), Dg.loc(lights + 1)), s.lodestones().map { loc(it) }, "lit")
            // nothing hurts him, he does nothing
            val hit = BattleState(p, npc).apply { style = CombatStyle.MELEE; estimatedHit = 50 }
            s.hit(hit); assertTrue(hit.estimatedHit <= 0)
            npc.impactHandler.manualHit(p, 20, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            assertFalse(npc.isAttackable(p, CombatStyle.MELEE, true))
            s.done.clear()
            // two crystals on the floor by the second tick, before any rock
            TestUtils.advanceTicks(Stomp.CRYSTALS_LAND, false)
            fun lying() = core.game.node.item.GroundItemManager.getItems().filter { it.id == crystal && it.isActive && d.map.roomAt(it.location) == npc.room }
            val two = lying()
            assertEquals(2, two.size); assertTrue(s.falling.isEmpty())
            assertTrue(two.all { core.game.world.map.RegionManager.getClippingFlag(it.location) == 0 })
            // one alone is not enough: he takes his third back after the whole stance, and the crystal in hand is kept
            p.inventory.add(Item(crystal, 2)); core.game.node.item.GroundItemManager.destroy(two[0])
            s.charge(p, 0)
            assertEquals(Dg.loc(Stomp.POWERED[s.colour]), loc(s.lodestones()[0]))
            TestUtils.advanceTicks(Stomp.STANCE - Stomp.CRYSTALS_LAND - 1, false)
            assertTrue(s.invulnerable); assertEquals(lp, npc.skills.lifepoints, "not a scratch"); assertTrue(s.done.isEmpty(), "nor a blow")
            TestUtils.advanceTicks(1, false)
            assertFalse(s.invulnerable); assertEquals(third, s.stage)
            assertEquals(lp + max(s) / 3, npc.skills.lifepoints, "a third back")
            assertTrue(lying().isEmpty(), "what nobody took is gone"); assertEquals(1, p.inventory.getAmount(crystal), "what they took is not")
            assertEquals(listOf(Dg.loc(Stomp.IDLE), Dg.loc(Stomp.IDLE + 1)), s.lodestones().map { loc(it) })
            assertEquals(p, s.target(), "and he fights on")
            // again: the kept one works, and he stays the whole time with both in
            down(s)
            p.inventory.add(Item(crystal, 1))
            s.charge(p, 1); s.charge(p, 0)
            assertTrue(s.charged.all { it }); assertEquals(0, p.inventory.getAmount(crystal))
            TestUtils.advanceTicks(Stomp.STANCE - 1, false); assertTrue(s.invulnerable, "the whole time")
            TestUtils.advanceTicks(1, false); assertEquals(third + 1, s.stage)
            if (third < 2) assertEquals(lp, npc.skills.lifepoints, "no third back")
        }
        assertEquals(listOf("blue power crystal", "green power crystal", "red power crystal"), names)
        // the third time for good
        val at = npc.location
        repeat(12) { if (npc.isActive) TestUtils.advanceTicks(1, false) }
        assertFalse(npc.isActive, "dead")
        val body = core.game.world.repository.Repository.npcs.filterNotNull().single { it is Stomp.Body && it.location == at }
        assertEquals(npc.direction, body.direction)
        assertTrue(s.rocks.isEmpty())
        assertTrue((1..14).none { x -> (1..14).any { y -> loc(d.t(x, y)).let { it == Dg.loc(Stomp.DEBRIS) || it == Dg.loc(Stomp.SHADOW) } } }, "rocks gone")
        val drops = core.game.node.item.GroundItemManager.getItems().filter { it.isActive && it.dropper == null && d.map.roomAt(it.location) == npc.room } // but for a journal, by the ladder
        assertTrue((0..15).any { x -> (0..15).any { y -> d.t(x, y).let { core.game.world.map.RegionManager.getObject(it.x, it.y, 0, Dg.loc(49696, Theme.FURNISHED)) != null } } }, "the ladder")
        assertTrue(drops.isNotEmpty()); assertEquals(setOf(d.t(7, 7)), drops.map { it.location }.toSet(), "on the floor before him")
        TestUtils.advanceTicks(40, false)
        assertTrue(body.isActive, "he lies there for good")
        assertEquals(Dg.seq(13461), body.animator.animation.id)
    }

    /** A player's own fight with him from beginning to end: their blows, the crystals off the floor and the lodestones by their Charge. */
    @Test fun stomp_can_be_killed_by_one_player_in_every_turn_of_his_room() {
        for (turns in 0..3) withStomp("kill$turns", turns = turns) { ps, d, s ->
            val p = ps[0]; val npc = s.npc
            for (k in listOf(Skills.ATTACK, Skills.STRENGTH)) { p.skills.setStaticLevel(k, 99); p.skills.setLevel(k, 99) }
            npc.skills.setLevel(Skills.DEFENCE, 1)
            npc.isAggressive = true
            d.put(p to (7 to 8))
            var ticks = 0; val lit = HashSet<Int>()
            while (npc.isActive && ticks++ < 3000) {
                p.skills.lifepoints = 5000
                if (npc.skills.lifepoints > 0 && s.invulnerable) {
                    val crystal = Dg.obj(Stomp.CRYSTALS[s.colour]); lit += s.stage
                    core.game.node.item.GroundItemManager.getItems().firstOrNull { it.id == crystal && it.isActive && d.map.roomAt(it.location) == npc.room }?.let {
                        p.location = it.location; p.pulseManager.clear()
                        core.game.global.action.PickupHandler.take(p, it)
                    }
                    if (p.inventory.contains(crystal, 1)) (0..1).firstOrNull { !s.charged[it] }?.let { i ->
                        p.location = d.t(if (i == 0) 5 else 10, 9)
                        val stone = core.game.world.map.RegionManager.getObject(s.lodestones()[i])!!
                        assertTrue(core.game.interaction.InteractionListeners.run(stone.id, core.game.interaction.IntType.SCENERY, "charge", p, stone))
                    }
                } else if (npc.skills.lifepoints > 0 && !p.properties.combatPulse.isAttacking) { p.location = d.t(7, 8); p.attack(npc) }
                TestUtils.advanceTicks(1, false)
            }
            assertFalse(npc.isActive, "turned $turns: third ${s.stage}, ${npc.skills.lifepoints} left after $ticks ticks")
            assertEquals(3, s.stage); assertEquals(setOf(0, 1, 2), lit)
            println("Stomp killed in $ticks ticks, turned $turns: ${s.done}")
        }
    }

    @Test fun nothing_but_the_lodestones_takes_stomp_s_last_life_point() = withStomp("last") { ps, _, s ->
        s.npc.impactHandler.manualHit(ps[0], 5000, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        assertEquals(1, s.npc.skills.lifepoints)
        TestUtils.advanceTicks(2, false)
        assertTrue(s.invulnerable); assertEquals(1, s.npc.skills.lifepoints); assertEquals(0, s.stage, "it is still the first third he must lose")
    }

    @Test fun stomp_s_rocks_fall_where_the_shadows_lay_and_spare_the_square_of_whoever_they_hit() = withStomp("rocks", mates = 2) { ps, d, s ->
        val (p, q, r) = ps
        d.put(p to (7 to 1), q to (8 to 1), r to (6 to 1))
        down(s)
        val b = d.map.roomBase(s.npc.room)
        fun all(id: Int) = (0..15).flatMap { x -> (0..15).map { y -> b.transform(x, y, 0) } }.filter { loc(it) == Dg.loc(id) }
        val shown = all(Stomp.SHADOW)
        assertEquals(Stomp.ROCKS + 2, shown.size, "a shadow for each rock and crystal")
        TestUtils.advanceTicks(Stomp.CRYSTALS_LAND, false)
        val rocks = all(Stomp.SHADOW); assertEquals(Stomp.ROCKS, rocks.size)
        p.properties.teleportLocation = rocks[0]; q.properties.teleportLocation = rocks[1]
        assertTrue(q.prayer.toggle(missiles))
        TestUtils.advanceTicks(Stomp.ROCKS_DROP - Stomp.CRYSTALS_LAND, false)
        assertEquals(rocks.toSet(), all(Stomp.DEBRIS).toSet()); assertEquals(0, all(Stomp.SHADOW).size)
        TestUtils.advanceTicks(Stomp.ROCKS_LAND - Stomp.ROCKS_DROP - 1, false)
        assertEquals(listOf(5000, 5000, 5000), ps.map { it.skills.lifepoints }, "still in the air")
        TestUtils.advanceTicks(2, false)
        assertEquals(listOf(99 / 4, 99 / 8, 0), ps.map { 5000 - it.skills.lifepoints }, "a quarter, half of that behind Protect from Missiles")
        assertEquals(rocks.drop(2).toSet(), s.rocks); assertEquals(s.rocks, all(Stomp.DEBRIS).toSet(), "their squares are clear")
        // his stones break some, and only some, each time
        TestUtils.advanceTicks(Stomp.STANCE, false); s.npc.properties.combatPulse.stop(); TestUtils.advanceTicks(4, false)
        val n = s.rocks.size
        if (n == Stomp.ROCKS - 2) { s.stones(); TestUtils.advanceTicks(3, false); s.npc.properties.combatPulse.stop(); assertTrue(n - s.rocks.size in 6..8, "$n to ${s.rocks.size}") }
        assertEquals(s.rocks, all(Stomp.DEBRIS).toSet())
    }

    @Test fun a_pickaxe_clears_stomp_s_rocks() = withStomp("mine") { ps, d, s ->
        val p = ps[0]
        d.put(p to (7 to 1)); down(s)
        TestUtils.advanceTicks(Stomp.ROCKS_LAND + 1, false)
        val l = s.rocks.first()
        val rock = core.game.world.map.RegionManager.getObject(l.x, l.y, l.z, type = 10)!!
        assertEquals("Mine", rock.definition.options[0], "Jagex's option of 2012")
        fun mine() = core.game.interaction.InteractionListeners.run(rock.id, core.game.interaction.IntType.SCENERY, "mine", p, rock)
        mine(); TestUtils.advanceTicks(5, false)
        assertTrue(l in s.rocks, "not without a pickaxe")
        p.inventory.add(Item(Dg.obj(16295), 1)); mine()
        repeat(12) { if (l in s.rocks) TestUtils.advanceTicks(1, false) }
        assertFalse(l in s.rocks); assertNotEquals(rock.id, loc(l))
    }

    @Test fun stomp_s_slow_stone_hurts_all_within_a_square_of_where_it_was_thrown() = withStomp("slow", mates = 3) { ps, d, s ->
        val (p, q, r, t) = ps
        d.put(p to (6 to 5), q to (7 to 6), r to (8 to 5), t to (6 to 4))
        assertTrue(t.prayer.toggle(missiles))
        s.npc.properties.combatPulse.stop()
        s.slowStone(p)
        TestUtils.advanceTicks(Stomp.SLOW_FLIGHT - 1, false); s.npc.properties.combatPulse.stop()
        assertEquals(listOf(5000, 5000, 5000, 5000), ps.map { it.skills.lifepoints }, "still in the air")
        TestUtils.advanceTicks(2, false)
        assertEquals(listOf(24, 24, 0, 12), ps.map { 5000 - it.skills.lifepoints }, "on it, a square off, two squares off, and praying")
        // whoever walks two squares off is out of its way
        for (x in ps) x.skills.lifepoints = 5000
        d.put(q to (13 to 1), r to (12 to 1), t to (2 to 1))
        s.npc.properties.combatPulse.stop(); TestUtils.advanceTicks(4, false); for (x in ps) x.skills.lifepoints = 5000
        s.slowStone(p); core.api.forceWalk(p, d.t(6, 3), "")
        TestUtils.advanceTicks(Stomp.SLOW_FLIGHT + 2, false)
        assertEquals(5000, p.skills.lifepoints)
    }

    @Test fun protection_prayers_stop_stomp_s_blows_but_for_half_of_them_in_his_last_third() = withStomp("pray") { ps, d, s ->
        val p = ps[0]
        p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.setStaticLevel(Skills.MAGIC, 1)
        for (third in 0..2) {
            for ((prayer, blow) in listOf(missiles to { s.stones() }, PrayerType.PROTECT_FROM_MAGIC to { s.ball(p) })) {
                fun hurt(): Int = (1..30).maxOf {
                    p.skills.lifepoints = 5000; p.skills.prayerPoints = 70.0
                    blow(); TestUtils.advanceTicks(4, false); s.npc.properties.combatPulse.stop()
                    5000 - p.skills.lifepoints
                }
                d.put(p to (7 to 2))
                assertTrue(hurt() in s.most / 2 + 1..s.most, "third $third, unprayed")
                assertTrue(p.prayer.toggle(prayer))
                val got = hurt()
                assertTrue(if (third < 2) got == 0 else got in 1..s.most / 2, "third $third, prayed: $got of ${s.most}")
                p.prayer.reset()
            }
            // his claw, by the swing itself
            d.put(p to (7 to 8))
            p.prayer.toggle(melee)
            val claws = ArrayList<Int>()
            repeat(400) {
                if (claws.size >= 40) return@repeat
                p.skills.prayerPoints = 70.0
                val state = BattleState(s.npc, p)
                if (s.handler.swing(s.npc, p, state) < 0) return@repeat
                s.handler.adjustBattleState(s.npc, p, state); claws += state.estimatedHit.coerceAtLeast(0)
            }
            assertEquals(40, claws.size)
            assertTrue(if (third < 2) claws.max() == 0 else claws.max() in 1..s.most / 2, "third $third, claw: ${claws.max()} of ${s.most}")
            p.prayer.reset(); TestUtils.advanceTicks(5, false); s.npc.properties.combatPulse.stop()
            if (third < 2) { down(s); through(s, p); s.npc.properties.combatPulse.stop() }
        }
    }

    @Test fun stomp_s_numbers_are_the_wiki_s_and_jagex_s() = withStomp("num") { ps, d, _ ->
        val npcs = (9782..9841).map { core.game.node.entity.npc.NPC(Dg.npc(it), ps[0].location).also { n -> n.init(); n.clear() } }
        val life = npcs.associate { it.definition.combatLevel to it.skills.maximumLifepoints }
        assertEquals(15, life.size); assertEquals(listOf(188, 294), listOf(88, 122).map { life[it] })
        assertEquals(13, Stomp.most(122))
        assertEquals(life.toSortedMap().values.toList(), life.values.sorted(), "more with each level")
        for (n in npcs) {
            assertEquals(4, n.properties.attackSpeed); assertEquals(4, n.size()); assertTrue(n.isPoisonImmune)
            assertEquals(listOf(13448, 13447, 13459).map { Dg.seq(it) }, n.properties.run { listOf(attackAnimation, defenceAnimation, deathAnimation) }.map { it.id }, "claw, block and fall")
        }
        assertTrue(Smuggler.advice(d)!!.startsWith("Stomp is an enormous behemoth."))
    }

    /** A party of [party] before the Har'Lakk that is Jagex's npc [row] of 14, on tile [at] of his room, he still quiet. */
    private fun withLakk(tag: String, party: Int, row: Int, at: Pair<Int, Int> = 8 to 4, body: (List<Player>, Dungeon, HarLakk) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(29, it) == Boss.HARLAKK_THE_RIFTSPLITTER }
        val ps = (0 until party).map { TestUtils.getMockPlayer("dghl-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0 until Skills.NUM_SKILLS) p.skills.setStaticLevel(s, 99)
                p.skills.updateCombatLevel(); p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(29, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc(9898) + row, old.location, d, old.room, true)
            val h = HarLakk(npc); npc.fight = h
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            ps.forEach { it.properties.teleportLocation = lakk(d, at) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, h)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private fun lakk(d: Dungeon, at: Pair<Int, Int>) = d.map.roomBase(d.layout.boss).transform(at.first, at.second, 0)
    private fun HarLakk.count(vararg m: HarLakk.Move) = m.sumOf { done[it] ?: 0 }
    private val opened = arrayOf(HarLakk.Move.FIRE, HarLakk.Move.MIASMA, HarLakk.Move.DRAIN)
    /** Life lost by [p] in each of [ticks] ticks. */
    private fun losses(p: Player, ticks: Int) = (1..ticks).map { p.skills.lifepoints = 5000; TestUtils.advanceTicks(1, false); 5000 - p.skills.lifepoints }

    /** [ticks] ticks of a real fight, the party kept alive; the tick of each of his attacks. */
    private fun riftFight(h: HarLakk, ps: List<Player>, ticks: Int, each: (Int) -> Unit = {}): List<Int> {
        val at = ArrayList<Int>(); var was = h.done.values.sum()
        repeat(ticks) { i ->
            for (p in ps) {
                p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0; core.api.curePoison(p)
                for (s in HarLakk.DRAINED) p.skills.setLevel(s, 99)
            }
            h.npc.skills.lifepoints = h.npc.skills.maximumLifepoints
            TestUtils.advanceTicks(1, false)
            val n = h.done.values.sum(); if (n != was) at += i; was = n
            each(i)
        }
        return at
    }

    /** Whole fights: beside him at three levels, unprotected and praying; from afar; none hits him. */
    @Test fun har_lakk_fights_every_five_ticks_with_every_attack_and_minds_prayers() {
        for (row in listOf(0, 5, 11)) withLakk("rate$row", 1, row) { (p), d, h ->
            val pulse = h.npc.properties.combatPulse
            p.properties.teleportLocation = lakk(d, 8 to 5); TestUtils.advanceTicks(1, false)
            assertTrue(h.inMelee(p)); h.npc.attack(p)
            for ((tag, prayer) in listOf("bare" to null, "magic" to PrayerType.PROTECT_FROM_MAGIC, "melee" to melee, "missiles" to PrayerType.PROTECT_FROM_MISSILES)) {
                p.prayer.reset(); prayer?.let { p.prayer.toggle(it) }
                h.done.clear(); var under = 0
                val at = riftFight(h, listOf(p), 1200) { if (Bosses.gap(h.npc, p.location) == 0) under++ }
                val gaps = at.zipWithNext { a, b -> b - a }.groupingBy { it }.eachCount()
                println("har'lakk $row $tag: ${at.size} attacks ${h.done}, gaps $gaps, under him $under")
                assertEquals(setOf(5), gaps.keys, tag); assertTrue(at.size in 238..241)
                assertEquals(0, h.count(HarLakk.Move.SWEEP), "nobody under him")
                if (prayer == null || prayer == PrayerType.PROTECT_FROM_MISSILES) {
                    assertTrue(h.count(HarLakk.Move.SWIPE) in 60..135); assertTrue(h.count(HarLakk.Move.SLUDGE) in 60..135)
                } else { assertEquals(0, h.count(HarLakk.Move.SWIPE), tag); assertTrue(h.count(HarLakk.Move.SLUDGE) > 180) }
                assertTrue(h.count(*opened) in (if (tag == "magic") 8..40 else 18..60), "$tag ${h.done}")
            }
            // from afar he casts and seldom walks up
            p.prayer.reset(); h.done.clear(); pulse.stop()
            var beside = 0
            repeat(20) {
                h.npc.properties.teleportLocation = lakk(d, 2 to 5); p.properties.teleportLocation = lakk(d, 12 to 7); TestUtils.advanceTicks(1, false)
                h.npc.attack(p); riftFight(h, listOf(p), 30) { if (h.inMelee(p)) beside++ }
            }
            println("har'lakk $row afar: ${h.done}, beside $beside of 600")
            assertTrue(h.count(HarLakk.Move.SLUDGE) > 60 && h.count(*opened) in 5..50 && h.count(HarLakk.Move.SWIPE) < 30)
            assertTrue(beside in 1..350, "now and then he closes in: $beside")
        }
    }

    @Test fun har_lakk_s_flame_portal_grows_with_its_age_through_prayer() = withLakk("fire", 2, 5) { (p, q), d, h ->
        p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC); p.prayer.toggle(melee)
        q.properties.teleportLocation = lakk(d, 12 to 4); TestUtils.advanceTicks(1, false)
        h.portal(p, HarLakk.Move.FIRE)
        assertEquals(9, h.portals.single().tiles.size)
        val lost = losses(p, 11); q.properties.teleportLocation = p.location; val late = losses(p, 2)
        val both = losses(q, 11)
        println("flame: $lost then $late, late comer $both")
        val max = 99
        fun share(n: Int) = Math.round(max * 5 * n / 100.0).toInt()
        assertEquals((1..5).map(::share), lost.filter { it > 0 }, "5% more each time")
        assertEquals(listOf(share(6)), late.filter { it > 0 })
        assertEquals((7..10).map(::share), both.filter { it > 0 }, "as hard on one who was not there before, and over after ${HarLakk.PORTAL_TICKS} ticks")
        assertTrue(h.portals.isEmpty())
        h.portal(p, HarLakk.Move.FIRE); p.properties.teleportLocation = p.location.transform(2, 0, 0); q.properties.teleportLocation = lakk(d, 2 to 2)
        assertEquals(0, losses(p, 24).sum(), "one step out of it is out")
        h.portal(p, HarLakk.Move.FIRE); h.npc.impactHandler.manualHit(p, 99999, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        assertEquals(0, losses(p, 24).sum(), "nothing falls once he is dead")
        assertTrue(d.cleared)
    }

    @Test fun har_lakk_s_miasma_stacks_and_his_death_cures_it() = withLakk("miasma", 2, 5) { (p, q), _, h ->
        fun poison(x: Player) = core.api.getTimer<core.game.system.timer.impl.Poison>(x)?.severity ?: 0
        q.properties.teleportLocation = p.location
        core.api.registerTimer(q, core.game.system.timer.impl.PoisonImmunity().also { it.ticksRemaining = 500 })
        h.portal(p, HarLakk.Move.MIASMA)
        val seen = (1..7).map { TestUtils.advanceTicks(1, false); poison(p) }
        println("miasma: $seen")
        assertEquals(listOf(0, 0, 25, 25, 75, 75, 150), seen, "5, 10, 15 more of 99 a hit")
        assertFalse(isPoisoned(q), "a cure potion's immunity holds")
        TestUtils.advanceTicks(14, false)
        assertTrue(poison(p) in 485..495, "never more than all of one's life points: ${poison(p)}")
        h.dying(); assertFalse(isPoisoned(p))
    }

    @Test fun har_lakk_s_third_portal_drains_every_skill_but_four() = withLakk("drain", 1, 5) { (p), d, h ->
        p.skills.setLevel(Skills.COOKING, 4)
        h.portal(p, HarLakk.Move.DRAIN)
        TestUtils.advanceTicks(7, false)
        for (s in 0 until Skills.NUM_SKILLS) when (s) {
            Skills.HITPOINTS, Skills.PRAYER, Skills.SUMMONING, Skills.DUNGEONEERING -> assertEquals(99, p.skills.getLevel(s), Skills.SKILL_NAME[s])
            Skills.COOKING -> assertEquals(1, p.skills.getLevel(s))
            else -> assertEquals(93, p.skills.getLevel(s), Skills.SKILL_NAME[s])
        }
        TestUtils.advanceTicks(16, false)
        assertTrue(p.skills.getLevel(Skills.ATTACK) in 44..45, "55 in all: ${p.skills.getLevel(Skills.ATTACK)}")
        d.leave(p, false)
        assertEquals(99, p.skills.getLevel(Skills.ATTACK), "not carried out of the floor"); assertEquals(99, p.skills.getLevel(Skills.COOKING))
    }

    @Test fun har_lakk_s_sludge_drains_prayer_only_against_protect_from_magic() = withLakk("sludge", 1, 11, 8 to 4) { (p), _, h ->
        for (s in listOf(Skills.DEFENCE, Skills.MAGIC)) p.skills.setStaticLevel(s, 1)
        fun casts(prayer: PrayerType?): Pair<Int, Double> {
            p.prayer.reset(); prayer?.let { p.prayer.toggle(it) }
            var life = 0; var points = 0.0
            repeat(30) { p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0; h.sludge(p); TestUtils.advanceTicks(4, false); life += 5000 - p.skills.lifepoints; points = maxOf(points, 99.0 - p.skills.prayerPoints) }
            return life to points
        }
        val bare = casts(null); val magic = casts(PrayerType.PROTECT_FROM_MAGIC); val other = casts(melee)
        println("sludge bare $bare, against magic $magic, against melee $other")
        assertTrue(bare.first > 0 && bare.second < 1); assertTrue(other.first > 0 && other.second < 3)
        assertEquals(0, magic.first); assertTrue(magic.second in 10.0..32.0)
    }

    @Test fun har_lakk_sweeps_whoever_is_under_him_and_all_beside_him() = withLakk("sweep", 3, 11) { (p, q, r), d, h ->
        val steel = PrayerType.STEEL_SKIN
        for (x in listOf(p, q, r)) { x.skills.setStaticLevel(Skills.DEFENCE, 1); x.prayer.toggle(melee) }
        p.prayer.toggle(steel)
        val n = h.npc.location
        p.properties.teleportLocation = n.transform(2, 2, 0); q.properties.teleportLocation = n.transform(2, -1, 0); r.properties.teleportLocation = n.transform(2, -2, 0)
        TestUtils.advanceTicks(1, false); h.npc.attack(p); h.done.clear()
        val worst = IntArray(3); var none = 0
        val at = riftFight(h, listOf(p, q, r), 200) {
            if (Bosses.gap(h.npc, p.location) != 0) { none++; p.properties.teleportLocation = h.npc.location.transform(2, 2, 0) }
            listOf(p, q, r).forEachIndexed { i, x -> worst[i] = maxOf(worst[i], 5000 - x.skills.lifepoints) }
        }
        println("sweep: ${h.done} worst ${worst.toList()} of ${h.most}, not under $none, gaps ${at.zipWithNext { a, b -> b - a }.toSet()}")
        assertEquals(setOf(HarLakk.Move.SWEEP), h.done.keys); assertTrue(at.size in 39..41)
        assertTrue(worst[0] in h.most..2 * h.most && worst[1] in h.most..2 * h.most, "two blows, through prayer"); assertEquals(0, worst[2], "a tile off")
        assertFalse(p.prayer.get(melee)); assertTrue(p.prayer.get(steel), "only the protection ones"); assertTrue(r.prayer.get(melee))
        h.npc.properties.combatPulse.stop(); listOf(p, q).forEach { it.properties.teleportLocation = lakk(d, 13 to 2) }
        TestUtils.advanceTicks(12, false); assertTrue(h.injured.isEmpty())
        q.properties.teleportLocation = h.npc.location.transform(2, -1, 0); TestUtils.advanceTicks(1, false); if (!q.prayer.get(melee)) q.prayer.toggle(melee)
        do { q.skills.lifepoints = 5000; h.sweep(); TestUtils.advanceTicks(1, false) } while (q.skills.lifepoints == 5000)
        var off = 0
        while (off < 30) { if (!q.prayer.get(melee)) q.prayer.toggle(melee); TestUtils.advanceTicks(1, false); if (q.prayer.get(melee)) break; off++ }
        assertTrue(off in 7..8, "back after $off")
    }

    @Test fun har_lakk_opens_a_portal_at_once_over_one_he_cannot_reach() = withLakk("props", 2, 5) { (p, q), d, h ->
        val open = (1..14).flatMap { x -> (1..14).map { y -> x to y } }.filter { (x, y) -> core.game.world.map.RegionManager.getClippingFlag(lakk(d, x to y)) == 0 }
        val hidden = open.filter { p.properties.teleportLocation = lakk(d, it); p.location = lakk(d, it); h.cornered(p) }
        println("har'lakk cannot reach ${hidden.size} of ${open.size}: $hidden")
        val home = h.npc.location
        q.properties.teleportLocation = d.map.roomBase(d.layout.start).transform(7, 7, 0) // out of his way
        assertTrue(hidden.isNotEmpty() && hidden.size < open.size / 3); assertFalse((8 to 4) in hidden)
        for (at in hidden) {
            h.npc.properties.combatPulse.stop(); h.npc.walkingQueue.reset(); h.npc.properties.teleportLocation = home; p.properties.teleportLocation = lakk(d, 8 to 4); TestUtils.advanceTicks(2, false)
            h.portals.clear(); h.npc.attack(p); riftFight(h, listOf(p), 7)
            assertTrue(Bosses.gap(h.npc, p.location) > 0, "he never walks onto anyone"); h.npc.properties.combatPulse.attack(p)
            h.portals.clear(); p.properties.teleportLocation = lakk(d, at)
            var after = -1
            riftFight(h, listOf(p), 8) { if (after < 0 && h.portals.any { c -> p.location in c.tiles }) after = it }
            assertTrue(after in 0..6, "at $at: $after")
        }
        // with a mate beside, more of them
        fun share(near: Boolean): Int {
            h.npc.properties.combatPulse.stop(); h.npc.walkingQueue.reset(); h.npc.properties.teleportLocation = home; p.properties.teleportLocation = lakk(d, 8 to 5); q.properties.teleportLocation = lakk(d, if (near) 9 to 5 else 13 to 2)
            TestUtils.advanceTicks(1, false); h.portals.clear(); h.npc.attack(p); h.done.clear(); riftFight(h, listOf(p, q), 1500) { h.portals.clear() }
            return h.count(*opened)
        }
        val alone = share(false); val close = share(true)
        println("portals in 300 attacks: alone $alone, close $close")
        assertTrue(alone in 50..100 && close in 115..185)
    }

    @Test fun har_lakk_s_numbers_are_the_wiki_s_and_he_stands_on_his_spot() {
        val defs = (0..13).map { core.cache.def.impl.NPCDefinition.forId(Dg.npc(9898) + it) }
        assertEquals(listOf(84, 117, 162, 205, 243, 283, 321, 358, 397, 433, 472, 508, 547, 582), defs.map { it.combatLevel })
        assertEquals(listOf(17, 21, 25, 60), listOf(84, 117, 162, 508).map { HarLakk.most(it) })
        val rows = defs.indices.map { core.game.node.entity.npc.NPC(Dg.npc(9898) + it).also { n -> n.location = Location(3200, 3200, 0); n.initConfig() } }
        assertEquals(listOf(71, 205, 340, 1471), listOf(0, 1, 2, 11).map { rows[it].skills.maximumLifepoints })
        assertTrue(rows.zipWithNext().all { (a, b) -> a.skills.maximumLifepoints < b.skills.maximumLifepoints })
        assertTrue(rows.all { it.properties.attackSpeed == 5 && it.isPoisonImmune })
        for (a in listOf(13599, 13604, 13606)) assertTrue(MonsterSounds.voiced(core.game.world.update.flag.context.Animation(Dg.seq(a))), "$a")
        for (a in listOf(13780, 13690)) assertTrue(core.cache.def.impl.AnimationDefinition.forId(Dg.seq(a)).handledSounds.any { it != null && it[0] shr 8 == 10166 }, "the rain's sound $a")
        for (s in listOf(9089, 9094, 9108, 9015, 10166)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(s, 0), "sound $s")
        for (turns in 0..3) {
            val p = TestUtils.getMockPlayer("dghl-spot$turns")
            try {
                val d = (0L..10_000L).asSequence().filter { Dungeon.pickBoss(29, it) == Boss.HARLAKK_THE_RIFTSPLITTER }
                    .map { Dungeon(DungeonSettings(29, 1, DungeonSize.SMALL, 1), listOf(p), it) }.first { it.plan.getValue(it.layout.boss).turns == turns }
                d.start(); TestUtils.advanceTicks(2, false); d.open(d.layout.boss)
                val (x, y) = Bosses.SPAWN.getValue(Boss.HARLAKK_THE_RIFTSPLITTER).let { (x, y) -> DungeonMap.turnSized(x, y, 5, 5, turns) }
                assertEquals(lakk(d, x to y), d.bossMonster!!.location, "turned $turns")
                assertTrue(Smuggler.advice(d)!!.startsWith("Har'Lakk the Riftsplitter is a mighty demon."))
            } finally { Dungeon.of(p)?.leave(p, false); p.close() }
        }
    }

    /** A party of [party], all levels 99, before the Lexicus that is Jagex's npc [row] of 14, he still quiet at his place; his room turned [turns]. */
    private fun withLexicus(tag: String, party: Int, row: Int, turns: Int? = null, at: Pair<Int, Int> = 8 to 3, body: (List<Player>, Dungeon, Lexicus) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(29, it) == Boss.LEXICUS_RUNEWRIGHT && (turns == null || turnsOf(Boss.LEXICUS_RUNEWRIGHT, it, party) == turns) }
        val ps = (0 until party).map { TestUtils.getMockPlayer("dglex-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0 until Skills.NUM_SKILLS) p.skills.setStaticLevel(s, 99)
                p.skills.updateCombatLevel(); p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(29, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc(Lexicus.FIRST) + row, old.location, d, old.room, true)
            val l = Lexicus(npc); npc.fight = l
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            ps.forEach { it.properties.teleportLocation = d.t(at.first, at.second) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, l)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private operator fun Lexicus.get(m: Lexicus.Move) = done[m] ?: 0
    private fun Lexicus.clearBooks() { books.forEach { it.clear() }; books.clear() }
    private val swings = arrayOf(Lexicus.Move.SLAM, Lexicus.Move.WORDS, Lexicus.Move.PAGES, Lexicus.Move.BARRAGE)

    /** [ticks] ticks of a real fight, party and Lexicus kept whole and his tomes away; the tick of each attack. */
    private fun bookFight(l: Lexicus, ps: List<Player>, ticks: Int, each: (Int) -> Unit = {}): List<Int> {
        val at = ArrayList<Int>()
        repeat(ticks) { i ->
            for (p in ps) { p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0 }
            l.npc.skills.lifepoints = l.npc.skills.maximumLifepoints; l.clearBooks()
            val was = swings.sumOf { l[it] }
            TestUtils.advanceTicks(1, false)
            if (swings.sumOf { l[it] } != was) at += i
            each(i)
        }
        return at
    }

    /** Whole fights in each turn of his room and at four of his levels, beside him and across the room, bare and praying. */
    @Test fun lexicus_attacks_every_four_ticks_with_words_pages_book_and_barrages() {
        for ((turns, row) in listOf(0, 3, 7, 13).withIndex()) withLexicus("fight$row", 1, row, turns) { (p), d, l ->
            l.npc.properties.combatPulse.stop()
            assertEquals(d.t(8, 7), l.npc.location, "in the middle of his room, turned $turns")
            l.npc.attack(p)
            for (prayer in listOf(null, melee, missiles, PrayerType.PROTECT_FROM_MAGIC)) {
                p.prayer.reset(); prayer?.let { p.prayer.toggle(it) }
                p.properties.teleportLocation = l.npc.location.transform(1, 0, 0)
                TestUtils.advanceTicks(8, false); l.done.clear()
                val at = bookFight(l, listOf(p), 1200)
                println("lexicus $row turned $turns ${prayer?.name}: ${at.size} attacks ${l.done}")
                assertEquals(setOf(4), at.zipWithNext { a, b -> b - a }.toSet(), "$prayer")
                assertTrue(at.size in 298..301)
                assertTrue(l[Lexicus.Move.SLAM] in 80..175 && l[Lexicus.Move.WORDS] in 55..140 && l[Lexicus.Move.PAGES] in 12..60 && l[Lexicus.Move.BARRAGE] in 18..55, "${l.done}")
                assertEquals(0, l[Lexicus.Move.ARMY] + l[Lexicus.Move.TELEPORT], "one call, as they met; no teleport while he is whole")
            }
            // from afar he casts, and comes up now and then
            p.prayer.reset(); l.done.clear()
            var beside = 0
            repeat(20) {
                l.npc.properties.combatPulse.stop()
                l.npc.properties.teleportLocation = d.t(8, 7); p.properties.teleportLocation = d.t(4, 4); TestUtils.advanceTicks(1, false)
                l.npc.attack(p); bookFight(l, listOf(p), 30) { if (Bosses.gap(l.npc, p.location) <= 1) beside++ }
            }
            println("lexicus $row afar: ${l.done}, beside $beside of 600")
            assertTrue(l[Lexicus.Move.WORDS] in 40..130 && l[Lexicus.Move.PAGES] in 8..50 && l[Lexicus.Move.BARRAGE] in 5..35, "${l.done}")
            assertTrue(beside > 60, "he comes up to whom he fights: $beside")
            // three steps off with nothing between: sooner or later he walks up, casting till then
            val came = (1..30).map {
                l.npc.properties.combatPulse.stop()
                l.npc.properties.teleportLocation = d.t(5, 5); p.properties.teleportLocation = d.t(2, 5); TestUtils.advanceTicks(8, false)
                assertEquals(3, Bosses.gap(l.npc, p.location)); l.npc.attack(p)
                var n = 0; while (n < 200 && Bosses.gap(l.npc, p.location) > 1) { bookFight(l, listOf(p), 1); n++ }; n
            }
            println("lexicus $row walks up after $came")
            assertTrue(came.all { it < 200 } && came.count { it > 6 } > 8, "$came")
        }
    }

    @Test fun lexicus_s_attacks_each_mind_their_own_prayer_and_hit_as_hard_as_told() {
        assertEquals(listOf(21, 23, 26), listOf(108, 139, 169).map { Lexicus.most(it) })
        withLexicus("most", 1, 5) { (p), _, l ->
            p.properties.teleportLocation = l.npc.location.transform(1, 0, 0); TestUtils.advanceTicks(1, false)
            l.npc.attack(p); TestUtils.advanceTicks(8, false)
            for ((prayer, stopped) in listOf(null to null, melee to Lexicus.Move.SLAM, PrayerType.PROTECT_FROM_MAGIC to Lexicus.Move.WORDS, missiles to Lexicus.Move.PAGES)) {
                p.prayer.reset(); prayer?.let { p.prayer.toggle(it) }
                val hurt = java.util.EnumMap<Lexicus.Move, Int>(Lexicus.Move::class.java)
                var last: Lexicus.Move? = null; var was = l.done.toMap()
                repeat(2400) {
                    p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0; l.npc.skills.lifepoints = l.npc.skills.maximumLifepoints
                    l.clearBooks(); l.barrage.clear() // his own blows alone
                    TestUtils.advanceTicks(1, false)
                    val lost = 5000 - p.skills.lifepoints
                    swings.firstOrNull { l[it] != (was[it] ?: 0) }?.let { last = it }; was = l.done.toMap()
                    if (lost > 0) hurt.merge(last!!, lost, ::maxOf)
                }
                println("lexicus's hardest of ${l.most}, ${prayer?.name}: $hurt")
                for (m in swings.take(3)) if (m == stopped) assertNull(hurt[m], "$prayer") else assertTrue(hurt[m]!! in l.most - 6..l.most, "$prayer $m ${hurt[m]}")
            }
        }
    }

    @Test fun lexicus_gives_back_a_third_of_melee_and_of_nothing_else() = withLexicus("back", 1, 5) { (p), _, l ->
        fun back(style: CombatStyle, hit: Int): Int {
            p.skills.lifepoints = 5000; l.npc.skills.lifepoints = l.npc.skills.maximumLifepoints
            assertEquals(hit, l.takes(hit, BattleState(p, l.npc).apply { this.style = style }), "he takes it whole")
            l.npc.properties.combatPulse.stop()
            TestUtils.advanceTicks(1, false)
            return 5000 - p.skills.lifepoints
        }
        assertEquals(listOf(0, 0, 1, 10, 30), listOf(0, 2, 3, 32, 90).map { back(CombatStyle.MELEE, it) })
        assertEquals(listOf(0, 0), listOf(CombatStyle.RANGE, CombatStyle.MAGIC).map { back(it, 60) })
    }

    @Test fun lexicus_s_army_is_of_his_step_near_the_party_and_hits_from_afar() {
        // two a player, one from his two lowest
        for ((party, row, tomes) in listOf(Triple(1, 5, 2), Triple(5, 5, 10), Triple(1, 0, 1), Triple(3, 1, 3), Triple(2, 2, 4))) withLexicus("army$party$row", party, row) { ps, _, l ->
            l.army()
            assertTrue(l.books.isEmpty()); TestUtils.advanceTicks(2, false)
            assertEquals(tomes, l.books.size, "$party before level ${l.npc.definition.combatLevel}")
            for (b in l.books) {
                assertEquals(row, (b.id - Dg.npc(Lexicus.TOMES)) / 3, b.name); assertEquals(1, b.skills.lifepoints)
                assertEquals(5, b.properties.attackSpeed); assertTrue(ps.any { Bosses.gap(it, b.location) <= 5 }, "near one of them"); assertTrue(b.summoned)
            }
        }
        // each kind by itself, across the room: how hard, and through its prayer
        for ((kind, prayer) in listOf(melee, missiles, PrayerType.PROTECT_FROM_MAGIC).withIndex()) withLexicus("tome$kind", 1, 5) { (p), d, l ->
            val b = DungeonMonster(Dg.npc(Lexicus.TOMES + 15 + kind), d.t(7, 7), d, l.npc.room); val t = Lexicus.Tome(b, l); b.fight = t; b.init()
            l.npc.properties.teleportLocation = d.t(12, 13); p.properties.teleportLocation = d.t(4, 4); TestUtils.advanceTicks(1, false)
            assertEquals(listOf("Strength", "Ranging", "Magic")[kind], b.name.substringAfter("Tome of ").replace("Range", "Ranging"))
            b.attack(p)
            val hardest = listOf(null, prayer).map { pr ->
                p.prayer.reset(); pr?.let { p.prayer.toggle(it) }
                TestUtils.advanceTicks(6, false) // a shot sent before the prayer went on has landed
                val at = ArrayList<Int>()
                val most = (0 until 900).maxOf { i ->
                    p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0; TestUtils.advanceTicks(1, false)
                    (5000 - p.skills.lifepoints).also { if (it > 0) at += i }
                }
                assertTrue(at.zipWithNext { x, y -> y - x }.all { it % 5 == 0 }, "every five ticks"); assertTrue(at.size > 60, "${b.name} hits often: ${at.size} of 180")
                most
            }
            println("${b.name} most ${t.most}: $hardest at ${Bosses.gap(b, p.location)} tiles")
            assertTrue(Bosses.gap(b, p.location) > 1, "from afar")
            assertEquals(t.most, hardest[0]); assertTrue(hardest[1] in 1..(t.most * 0.6).toInt() + 1, "$hardest")
            // and any hit is its end
            b.impactHandler.manualHit(p, 1, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL); TestUtils.advanceTicks(8, false)
            assertFalse(b.isActive)
        }
    }

    @Test fun lexicus_s_barrage_bursts_where_each_stood_five_ticks_on_whatever_they_pray() = withLexicus("barrage", 3, 5) { ps, d, l ->
        val (p, q, r) = ps
        d.put(p to (3 to 3), q to (8 to 2), r to (12 to 12))
        for (x in ps) x.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
        fun lost() = ps.map { (5000 - it.skills.lifepoints).also { _ -> it.skills.lifepoints = 5000 } }
        lost()
        repeat(12) { n ->
            d.put(p to (3 to 3), q to (8 to 2), r to (12 to 12)); lost()
            l.bookBarrage()
            assertEquals(ps.map { it.location }.toSet(), l.barrage.map { it.at }.toSet()); val books = ps.map { x -> l.barrage.count { it.at == x.location } }
            assertTrue(books.all { it in 2..4 }, "$books")
            // the second steps two tiles off, the third one
            if (n % 2 == 0) d.put(q to (10 to 2), r to (11 to 12)) else TestUtils.advanceTicks(1, false)
            TestUtils.advanceTicks(Lexicus.FLIGHT - 2, false); assertEquals(listOf(0, 0, 0), lost(), "in the air")
            TestUtils.advanceTicks(2, false)
            val lost = lost(); val range = books.map { it * ((l.mostBook + 1) / 2)..it * l.mostBook }
            assertTrue(lost[0] in range[0] && lost[2] in range[2], "$lost of $books"); if (n % 2 == 0) assertEquals(0, lost[1], "two tiles off") else assertTrue(lost[1] in range[1])
            assertTrue(l.barrage.isEmpty())
        }
        // a familiar there loses more
        p.familiarManager.summon(Item(content.skill.summoning.Pets.CAT.grownItemId), true, false); val cat = p.familiarManager.familiar
        cat.skills.setStaticLevel(Skills.HITPOINTS, 2000); cat.skills.lifepoints = 2000; cat.properties.teleportLocation = d.t(3, 2); TestUtils.advanceTicks(1, false)
        cat.walkingQueue.reset(); l.bookBarrage(); TestUtils.advanceTicks(Lexicus.FLIGHT + 1, false)
        assertEquals(1900, cat.skills.lifepoints); p.familiarManager.dismiss()
        // two on one tile: each one's books hit both
        d.put(p to (8 to 2), q to (8 to 2)); lost(); l.bookBarrage(); val both = l.barrage.count { it.at == p.location }
        assertTrue(both in 4..8); TestUtils.advanceTicks(Lexicus.FLIGHT + 1, false)
        lost().take(2).forEach { assertTrue(it >= both * ((l.mostBook + 1) / 2), "$it of $both") }
    }

    @Test fun lexicus_teleports_at_each_fifth_of_his_life_and_calls_again() {
        for (turns in 0..3) withLexicus("tele$turns", 2, 6, turns) { ps, d, l ->
            val (p, _) = ps; val npc = l.npc
            // a loner's teleport: a shout, and no tome
            var waited = 0
            while (l[Lexicus.Move.TELEPORT] == 0 && waited < 80) { TestUtils.advanceTicks(1, false); waited++ }
            assertTrue(waited in 30..60, "alone for $waited"); TestUtils.advanceTicks(8, false)
            assertTrue(l.books.isEmpty()); assertEquals(0, l[Lexicus.Move.ARMY]); assertTrue(l.attackable(p, false))
            npc.attack(p); TestUtils.advanceTicks(6, false)
            assertEquals(1, l[Lexicus.Move.ARMY], "as they meet"); assertEquals(4, l.books.size)
            for (fifth in 4 downTo 1) {
                l.clearBooks(); ps.forEach { it.skills.lifepoints = 5000 }
                if (!l.fighting()) npc.attack(p)
                val from = npc.location
                npc.skills.lifepoints = npc.skills.maximumLifepoints * fifth / 5 + 1; TestUtils.advanceTicks(1, false)
                assertEquals(4 - fifth + 1, l[Lexicus.Move.TELEPORT], "not yet at $fifth")
                val here = npc.location
                npc.skills.lifepoints = npc.skills.maximumLifepoints * fifth / 5; TestUtils.advanceTicks(1, false)
                assertEquals(4 - fifth + 2, l[Lexicus.Move.TELEPORT], "at $fifth fifths, from $from"); assertFalse(l.attackable(p, false)); assertFalse(l.fighting())
                TestUtils.advanceTicks(6, false)
                assertFalse(AbandonedBosses.near(npc.location, here, 3), "elsewhere"); assertTrue(Lexicus.TELEPORTS.any { (x, y) -> AbandonedBosses.near(npc.location, d.t(x, y), 1) }, "turned $turns: ${npc.location}")
                assertEquals(4, l.books.size); assertTrue(l.attackable(p, false)); assertFalse(l.fighting(), "he waits to be confronted")
                assertEquals(0, l.marks - (fifth - 1))
            }
            // his tomes go with him
            val books = l.books.toList(); npc.attack(p); TestUtils.advanceTicks(1, false)
            npc.impactHandler.manualHit(p, 99999, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL); TestUtils.advanceTicks(10, false)
            assertFalse(npc.isActive); assertTrue(books.none { it.isActive }); assertTrue(l.books.isEmpty())
        }
    }

    /** Nobody hits him and nothing is set up: he starts by himself on whoever he sees, and his army lives with him. */
    @Test fun lexicus_left_to_himself_starts_the_fight_with_a_call() {
        for (turns in 0..3) for (at in listOf(4 to 4, 8 to 2)) withLexicus("self$turns${at.first}", 1, 5, turns, at) { (p), d, l ->
            l.npc.isAggressive = true; var first = -1; var most = 0
            repeat(300) { i -> p.skills.lifepoints = 5000; TestUtils.advanceTicks(1, false); if (first < 0 && l.books.isNotEmpty()) first = i; most = maxOf(most, l.books.size) }
            println("lexicus by himself, turned $turns, player at $at: ${l.done}, first tomes at $first, most $most")
            if (at.first == 8) assertTrue(l[Lexicus.Move.TELEPORT] in 1..5, "he does not stay behind the shelves: ${l.done}")
            else { assertTrue(first in 1..60, "$first"); assertEquals(2, most); assertEquals(1, l[Lexicus.Move.ARMY]); assertTrue(swings.sumOf { l[it] } > 60) }
        }
    }

    /** Killed from start to finish by one with a sword, who goes after him each time he has moved and kills tomes on the way or not. */
    @Test fun lexicus_killed_by_sword_from_start_to_finish() {
        for (turns in 0..3) withLexicus("kill$turns", 1, 4, turns) { (p), _, l ->
            p.equipment.replace(Item(4587), 3)
            var ticks = 0; val places = HashSet<Location>(); var tomes = 0
            while (l.npc.isActive && ticks++ < 3000) {
                p.skills.lifepoints = 5000
                if (!p.properties.combatPulse.isAttacking && l.npc.skills.lifepoints > 0) {
                    val b = l.books.firstOrNull { it.isActive && it.skills.lifepoints > 0 }
                    if (b != null) { p.attack(b); tomes++ } else p.attack(l.npc)
                }
                TestUtils.advanceTicks(1, false); places += l.npc.location
            }
            println("Lexicus killed in $ticks ticks, turned $turns: ${l.done}, $tomes goes at tomes")
            assertFalse(l.npc.isActive, "turned $turns: ${l.npc.skills.lifepoints} left, ${l.done}")
            assertTrue(l[Lexicus.Move.TELEPORT] in 2..6 && l[Lexicus.Move.ARMY] in 2..6 && swings.sumOf { l[it] } > 5, "${l.done}")
        }
    }

    /** A party of [party] in the room of the Sagittare that is Jagex's npc [row] of 14, by the door, he still quiet. */
    private fun withSag(tag: String, party: Int, row: Int, turns: Int = 0, body: (List<Player>, Dungeon, Sagittare) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(29, it) == Boss.SAGITTARE && turnsOf(Boss.SAGITTARE, it, party) == turns }
        val ps = (0 until party).map { TestUtils.getMockPlayer("dgsa-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0 until Skills.NUM_SKILLS) p.skills.setStaticLevel(s, 99)
                p.skills.updateCombatLevel(); p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(29, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc(9753) + row, old.location, d, old.room, true)
            val s = Sagittare(npc); npc.fight = s
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false
            ps.forEach { it.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 1) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, s)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private val fromMagic = PrayerType.PROTECT_FROM_MAGIC
    private val fromMissiles = PrayerType.PROTECT_FROM_MISSILES
    private fun Sagittare.sag(n: Int) = npc.skills.maximumLifepoints * n / 100
    private fun Player.stand(d: Dungeon, x: Int, y: Int) { properties.teleportLocation = d.map.tile(d.layout.boss, x, y) }

    /** Whole fights at three levels, bare and praying: 1200 ticks each. */
    @Test fun sagittare_shoots_every_three_ticks_and_minds_no_prayer() {
        for (row in listOf(0, 4, 13)) withSag("rate$row", 2, row) { (p, q), d, s ->
            q.stand(d, 14, 9); TestUtils.advanceTicks(1, false)
            s.npc.attack(p)
            for ((tag, prayer) in listOf("bare" to null, "magic" to fromMagic, "missiles" to fromMissiles)) {
                for (r in listOf(p, q)) { r.prayer.reset(); prayer?.let { r.prayer.toggle(it) } }
                TestUtils.advanceTicks(15, false) // whom he holds comes free first
                s.done.clear()
                val gaps = HashMap<Pair<Sagittare.Shot, Int>, Int>()
                var was = emptyMap<Sagittare.Shot, Int>(); var shot: Sagittare.Shot? = null; var at = 0
                var hurt = 0; var worst = 0; var mates = 0; var heldTicks = 0; var lameTicks = 0
                repeat(1200) { i ->
                    for (r in listOf(p, q)) { r.skills.lifepoints = 5000; r.skills.prayerPoints = 99.0 }
                    TestUtils.advanceTicks(1, false)
                    s.done.entries.firstOrNull { was[it.key] != it.value }?.key?.let { now -> shot?.let { gaps.merge(it to i - at, 1, Int::plus) }; shot = now; at = i }
                    was = HashMap(s.done)
                    val lost = 5000 - p.skills.lifepoints
                    if (lost > 0) { hurt++; worst = maxOf(worst, lost) }
                    if (q.skills.lifepoints < 5000) mates++
                    if (core.api.hasTimerActive(p, "frozen")) heldTicks++
                    if (p.walkingQueue.isRunDisabled) lameTicks++
                }
                println("sagittare $row $tag: ${s.done} $gaps hurt $hurt worst $worst of ${s.most}, mate $mates, held $heldTicks, lame $lameTicks")
                assertTrue(gaps.keys.all { (shot, gap) -> gap == shot.ticks }, "$tag: $gaps")
                val n = s.done.values.sum(); assertTrue(n in 340..376, "$n")
                for (x in Sagittare.Shot.values()) assertTrue(s.done.getValue(x) in n * x.weight / 20..n * x.weight * 2 / 10, "$x of $n: ${s.done}")
                val magic = s.done.filterKeys { it.style == CombatStyle.MAGIC }.values.sum()
                when (prayer) {
                    fromMagic -> { assertEquals(0, heldTicks, "nothing holds through it"); assertTrue(hurt <= n - magic) }
                    fromMissiles -> { assertTrue(hurt <= magic + 1); assertTrue(heldTicks > 0) }
                    else -> { assertTrue(hurt > n / 4 || row == 0); assertTrue(heldTicks > 0) }
                }
                assertTrue(hurt > 0 && mates in 1..hurt, "$hurt, the mate less: $mates")
                assertTrue(worst <= s.most || worst <= 2 * s.most && hurt > 0)
                assertTrue(lameTicks > 100, "the barbs take through prayer: $lameTicks")
            }
            assertEquals(d.map.tile(d.layout.boss, 1, 14), s.npc.location, "he never walks")
        }
    }

    /** Takes a full draw's shots till [shot] does its work on [p]. */
    private fun till(s: Sagittare, p: Player, shot: Sagittare.Shot, done: () -> Boolean) {
        for (i in 0 until 60) { p.skills.lifepoints = 5000; s.shoot(shot, p); repeat(5) { if (!done()) TestUtils.advanceTicks(1, false) }; if (done()) return }
        fail<Unit>("$shot never took")
    }

    @Test fun sagittare_s_arrows_hold_for_eight_ticks_or_stop_running_for_fifteen() = withSag("hold", 1, 13) { (p), d, s ->
        fun x(l: Location) = l.x - d.map.roomBase(d.layout.boss).x
        p.settings.isRunToggled = true
        till(s, p, Sagittare.Shot.FREEZE) { core.api.hasTimerActive(p, "frozen") }
        assertFalse(p.walkingQueue.isRunDisabled, "held, not lamed")
        val at = p.location; var ticks = 0
        while (p.location == at && ticks < 30) { core.api.forceWalk(p, d.map.tile(d.layout.boss, 1, 1), ""); TestUtils.advanceTicks(1, false); ticks++ }
        println("held for $ticks ticks"); assertTrue(ticks in Sagittare.HOLD..Sagittare.HOLD + 2, "$ticks")
        // the barbs, through Protect from Missiles
        p.prayer.toggle(fromMissiles)
        p.stand(d, 14, 1); TestUtils.advanceTicks(1, false)
        p.skills.lifepoints = 5000
        till(s, p, Sagittare.Shot.BARBS) { p.walkingQueue.isRunDisabled }
        assertEquals(5000, p.skills.lifepoints)
        val steps = ArrayList<Int>()
        core.api.forceWalk(p, d.map.tile(d.layout.boss, 1, 1), "")
        repeat(10) { val was = x(p.location); TestUtils.advanceTicks(1, false); steps += was - x(p.location) }
        assertTrue(steps.all { it <= 1 } && steps.sum() >= 8, "at a walk: $steps")
        TestUtils.advanceTicks(Sagittare.NO_RUN - 10 + 1, false)
        assertFalse(p.walkingQueue.isRunDisabled); assertTrue(p.settings.isRunToggled, "and his run is as he left it")
        p.stand(d, 14, 1); TestUtils.advanceTicks(1, false); core.api.forceWalk(p, d.map.tile(d.layout.boss, 1, 1), ""); TestUtils.advanceTicks(3, false)
        assertTrue(x(p.location) <= 9, "running again: ${x(p.location)}")
        // Protect from Magic stops the freeze whole
        p.prayer.reset(); p.prayer.toggle(fromMagic); p.skills.lifepoints = 5000; core.api.removeTimer(p, "frozen:immunity")
        repeat(40) { s.shoot(Sagittare.Shot.FREEZE, p); TestUtils.advanceTicks(1, false) }
        TestUtils.advanceTicks(5, false)
        assertEquals(5000, p.skills.lifepoints); assertFalse(core.api.hasTimerActive(p, "frozen"))
    }

    @Test fun sagittare_s_arrow_rain_falls_two_squares_round_and_he_is_off() = withSag("rain", 4, 13) { ps, d, s ->
        val npc = s.npc; val home = npc.location; val (near, two, three, far) = ps
        near.stand(d, 2, 14); two.stand(d, 1, 12); three.stand(d, 4, 14); far.stand(d, 7, 1)
        for (p in ps) { p.prayer.toggle(fromMissiles); p.prayer.toggle(PrayerType.THICK_SKIN) }
        TestUtils.advanceTicks(1, false); npc.attack(far)
        npc.skills.lifepoints = s.sag(81); TestUtils.advanceTicks(5, false)
        assertNull(s.rain); assertEquals(0, s.rains)
        npc.skills.lifepoints = s.sag(80); npc.properties.combatPulse.stop(); near.skills.lifepoints = 5000
        TestUtils.advanceTicks(1, false)
        assertEquals(home, s.rain!!.first); assertEquals(3, s.marks)
        assertFalse(s.attackable(near, true), "nobody starts on him now")
        core.api.registerTimer(near, core.api.spawnTimer<core.game.system.timer.impl.FrozenImmunity>(40)) // even so
        for (p in ps) p.skills.lifepoints = 5000
        val shots = s.done.values.sum() // one may still be in the air
        var gone = -1; var landed = -1; var fell = -1; var again = -1
        for (i in 1..16) {
            if (i < 6) for (p in ps) { p.skills.lifepoints = 5000; s.left(p) }
            TestUtils.advanceTicks(1, false)
            if (gone < 0 && npc.location != home) gone = i
            if (fell < 0 && near.skills.lifepoints < 5000) {
                fell = i
                assertTrue(5000 - near.skills.lifepoints in s.most / 10..s.most, "through Protect from Missiles")
                assertTrue(5000 - two.skills.lifepoints in s.most / 10..s.most, "two squares off")
                assertEquals(5000, three.skills.lifepoints, "three off"); assertEquals(5000, far.skills.lifepoints)
                for (p in listOf(near, two)) { assertTrue(core.api.hasTimerActive(p, "frozen")); assertTrue(p.walkingQueue.isRunDisabled) }
                for (p in listOf(three, far)) { assertFalse(core.api.hasTimerActive(p, "frozen")); assertFalse(p.walkingQueue.isRunDisabled) }
            }
            if (again < 0 && s.done.values.sum() > shots) again = i
        }
        println("rain: gone $gone, falls $fell, shoots again $again")
        assertTrue(gone in 7..8 && fell in 8..9 && fell >= gone && again in 9..12, "$gone $fell $again")
        assertNull(s.rain); assertTrue(s.attackable(near, true))
        // one blow past two marks is one rain
        npc.skills.lifepoints = s.sag(35); TestUtils.advanceTicks(20, false)
        assertEquals(2, s.rains); assertEquals(1, s.marks)
    }

    /** Down to nothing, by hits of [by]. */
    private fun Sagittare.hurt(by: Player, n: Int) = npc.impactHandler.manualHit(by, n, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)

    @Test fun sagittare_clings_to_his_last_life_point_for_one_more_rain() {
        withSag("last", 1, 13) { (p), d, s ->
            s.npc.attack(p)
            s.hurt(p, 99999); assertEquals(1, s.npc.skills.lifepoints)
            TestUtils.advanceTicks(12, false)
            assertEquals(1, s.rains, "all the marks and the last in one"); assertEquals(0, s.marks)
            val b = d.map.roomBase(d.layout.boss)
            assertTrue(s.npc.location.x - b.x in 7..8 && s.npc.location.y - b.y in 7..8, "to the middle")
            assertEquals(1, s.npc.skills.lifepoints)
            TestUtils.advanceTicks(20, false); assertEquals(1, s.rains, "no more of them")
            p.skills.lifepoints = 5000; till(s, p, Sagittare.Shot.BARBS) { p.walkingQueue.isRunDisabled }
            s.hurt(p, 5); TestUtils.advanceTicks(1, false)
            assertEquals(0, s.npc.skills.lifepoints); assertFalse(p.walkingQueue.isRunDisabled, "dead, he lames nobody")
            TestUtils.advanceTicks(12, false); assertFalse(s.npc.isActive)
        }
        // a second hurt before he is off kills him where he stands, and no arrows fall
        withSag("second", 1, 13) { (p), d, s ->
            val home = s.npc.location
            p.stand(d, 2, 14); TestUtils.advanceTicks(1, false)
            s.hurt(p, 99999); TestUtils.advanceTicks(3, false); assertNotNull(s.rain)
            p.skills.lifepoints = 5000
            s.hurt(p, 1); assertEquals(0, s.npc.skills.lifepoints)
            TestUtils.advanceTicks(3, false); assertEquals(home, s.npc.location)
            TestUtils.advanceTicks(10, false); assertEquals(5000, p.skills.lifepoints); assertFalse(s.npc.isActive)
        }
    }

    /** Sixty times four teleports, the player beside him each time: where he goes and what they have to walk. */
    @Test fun sagittare_teleports_a_short_walk_off_and_last_to_the_middle() = withSag("walk", 1, 13) { (p), d, s ->
        val b = d.map.roomBase(d.layout.boss)
        assertEquals(133, s.path.size, "the whole spiral"); assertEquals(19, s.path[s.npc.location])
        val rainOn = Sagittare::class.java.getDeclaredMethod("landing").also { it.isAccessible = true }
        Sagittare::class.java.getDeclaredField("foe").also { it.isAccessible = true }.set(s, p)
        var inward = 0; var n = 0; val fifth = HashMap<Int, Int>()
        repeat(60) {
            var at = s.path.getValue(s.npc.location)
            p.properties.teleportLocation = s.npc.location.transform(1, 0, 0); TestUtils.advanceTicks(1, false)
            for (i in 1..4) {
                val to = rainOn.invoke(s) as Location; val step = s.path.getValue(to); val here = s.path.getValue(p.location)
                assertTrue(kotlin.math.abs(step - here) in Sagittare.WALK, "$here to $step"); n++; if (step > here) inward++
                p.properties.teleportLocation = to; TestUtils.advanceTicks(1, false); at = step
            }
            fifth.merge(at / 10, 1, Int::plus)
        }
        println("teleports: $inward of $n inward; after four, by tens of steps from the door ${fifth.toSortedMap()}")
        assertTrue(inward * 10 in n * 6..n * 9)
        // from every tile of it he can shoot at every other
        val npc = s.npc; var blind = 0
        for (l in s.path.keys.filterIndexed { i, _ -> i % 6 == 0 }) {
            npc.location = l
            for (m in s.path.keys) { p.location = m; if (npc.getSwingHandler(false).canSwing(npc, p) == core.game.node.entity.combat.InteractionType.NO_INTERACT) blind++ }
        }
        assertEquals(0, blind, "tiles he cannot shoot at")
        npc.location = d.map.tile(d.layout.boss, 1, 14); p.location = d.map.tile(d.layout.boss, 7, 1)
        assertTrue(p.location.x - b.x in 0..15)
    }

    /** Beaten down from full, chased about his room, three times: five rains each. */
    @Test fun sagittare_s_whole_fight() {
        repeat(3) { n -> withSag("whole$n", 1, 4) { (p), _, s ->
            s.npc.isAggressive = true
            var ticks = 0; var chased = 0
            repeat(20) { TestUtils.advanceTicks(1, false) }
            assertTrue(s.done.isNotEmpty(), "he shoots at one by the door")
            while (s.npc.skills.lifepoints > 0 && ticks++ < 3000) {
                p.skills.lifepoints = 5000
                if (Bosses.gap(s.npc, p.location) <= 1) { if (ticks % 4 == 0 && s.attackable(p, false)) s.hurt(p, 25) }
                else if (!p.walkingQueue.isMoving) { chased++; core.api.forceWalk(p, s.npc.location, "smart") }
                TestUtils.advanceTicks(1, false)
            }
            println("whole fight $n: $ticks ticks, ${s.rains} rains, ${s.done}, walks $chased")
            assertEquals(5, s.rains); assertTrue(ticks < 3000); assertTrue(s.done.size >= 3)
            assertTrue(s.done.values.sum() * 4 > (ticks - 50) * 3 / 4, "he shoots all through")
        } }
    }

    @Test fun sagittare_s_numbers_are_the_wiki_s_and_he_starts_in_his_corner() {
        val defs = (0..13).map { core.cache.def.impl.NPCDefinition.forId(Dg.npc(9753) + it) }
        assertEquals(listOf(67, 96, 134, 167, 201, 234, 266, 296, 329, 359, 391, 421, 454, 483), defs.map { it.combatLevel })
        assertEquals(listOf(12, 15, 18, 22), listOf(67, 96, 134, 201).map { Sagittare.most(it) })
        val rows = defs.indices.map { core.game.node.entity.npc.NPC(Dg.npc(9753) + it).also { n -> n.location = Location(3200, 3200, 0); n.initConfig() } }
        assertEquals(listOf(139, 171, 283, 493), listOf(0, 1, 2, 4).map { rows[it].skills.maximumLifepoints })
        assertTrue(rows.zipWithNext().all { (a, b) -> a.skills.maximumLifepoints < b.skills.maximumLifepoints })
        assertTrue(rows.all { it.properties.attackSpeed == 3 && !it.isPoisonImmune && it.properties.deathAnimation.id == Dg.seq(13353) })
        for (a in listOf(13270, 13271, 13276)) assertTrue(MonsterSounds.voiced(core.game.world.update.flag.context.Animation(Dg.seq(a))), "$a")
        for (x in listOf(9061, 9073, 9221, 9222, 9225, 9227, 9228, 9232, 9233, 9235)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(x, 0), "sound $x")
        for (turns in 0..3) withBoss(Boss.SAGITTARE, "sagspot$turns", turns = turns) { p, d, f ->
            assertEquals(d.map.tile(d.layout.boss, 1, 14), f.npc.location, "turned $turns")
            assertTrue(Smuggler.advice(d)!!.startsWith("Sagittare is a skilled mercenary."))
            // arrows do nothing to him, all fight
            for ((style, left) in listOf(CombatStyle.RANGE to 0, CombatStyle.MELEE to 90)) {
                val b = BattleState(p, f.npc).apply { this.style = style; estimatedHit = 90 }
                style.swingHandler.adjustBattleState(p, f.npc, b)
                assertEquals(left, b.estimatedHit, "$style")
            }
        }
    }

    @Test fun who_leaves_sagittare_s_floor_is_held_and_lamed_no_more() = withSag("left", 1, 13) { (p), d, s ->
        till(s, p, Sagittare.Shot.BARBS) { p.walkingQueue.isRunDisabled }
        till(s, p, Sagittare.Shot.FREEZE) { core.api.hasTimerActive(p, "frozen") }
        d.leave(p, false)
        assertFalse(p.walkingQueue.isRunDisabled); assertFalse(core.api.hasTimerActive(p, "frozen"))
    }

    /** A party of [party] in the room of the Night-gazer that is Jagex's npc [row] of his first 14, across it from him, he still quiet; his room turned [turns]. */
    private fun withGaze(tag: String, party: Int, row: Int, turns: Int = 0, body: (List<Player>, Dungeon, NightGazer) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(29, it) == Boss.NIGHT_GAZER_KHIGHORAHK && turnsOf(Boss.NIGHT_GAZER_KHIGHORAHK, it, party) == turns }
        val ps = (0 until party).map { TestUtils.getMockPlayer("dgng-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0 until Skills.NUM_SKILLS) p.skills.setStaticLevel(s, 99)
                p.skills.updateCombatLevel(); p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(29, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(NightGazer.STARTING.first + row, old.location, d, old.room, true)
            val g = NightGazer(npc); npc.fight = g
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false
            for (p in ps) p.stand(d, 7, 2)
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, g)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private operator fun NightGazer.get(m: NightGazer.Move) = done[m] ?: 0
    private fun NightGazer.hurt(by: Player, n: Int) {
        val b = BattleState(by, npc).apply { style = CombatStyle.MAGIC; estimatedHit = n }; hit(b)
        npc.impactHandler.handleImpact(by, b.estimatedHit, CombatStyle.MAGIC, b)
    }
    /** What a swing of [by]'s at him for [hit] comes to. */
    private fun NightGazer.swung(by: Player, hit: Int) = BattleState(by, npc).apply { style = CombatStyle.MAGIC; estimatedHit = hit; secondaryHit = hit }.also { hit(it) }.also { assertEquals(it.estimatedHit, it.secondaryHit) }.estimatedHit
    private fun NightGazer.rise(by: Player) {
        npc.skills.lifepoints = 1
        pillars().forEach { light(it, by); TestUtils.advanceTicks(2, false) }
        hurt(by, 50); TestUtils.advanceTicks(2, false)
        assertTrue(second)
        npc.isAggressive = false; npc.properties.combatPulse.stop()
        TestUtils.advanceTicks(NightGazer.REBORN, false)
    }

    @Test fun har_lakk_sagittare_and_the_night_gazer_turn_from_a_familiar_to_the_party() {
        withLakk("cat", 1, 2) { (p), _, h -> turnsFromAFamiliar(p, h) }
        withSag("cat", 1, 2) { (p), _, s -> turnsFromAFamiliar(p, s) }
        withGaze("cat", 1, 2) { (p), _, g -> turnsFromAFamiliar(p, g) }
    }

    @Test fun the_night_gazer_is_hurt_only_by_the_light_of_his_pillars() = withGaze("light", 3, 6) { (p, q, r), d, g ->
        assertEquals(setOf(1 to 1, 1 to 14, 14 to 1, 14 to 14).map { (x, y) -> d.t(x, y) }.toSet(), g.pillars().toSet())
        assertEquals(0, g.swung(p, 80)); g.hurt(p, 80); TestUtils.advanceTicks(1, false)
        assertEquals(g.npc.skills.maximumLifepoints, g.npc.skills.lifepoints, "none lit: nothing")
        // lit by hand, with no tinderbox, through the option
        g.pillars().forEachIndexed { n, l ->
            val pillar = core.game.world.map.RegionManager.getObject(l.x, l.y, l.z, type = 10)!!
            p.properties.teleportLocation = l.transform(if (l.x > g.npc.location.x) -1 else 1, 0, 0); TestUtils.advanceTicks(1, false)
            assertTrue(core.game.interaction.InteractionListeners.run(pillar.id, core.game.interaction.IntType.SCENERY, "light", p, pillar))
            var ticks = 0; while (g.lit.size == n && ticks++ < 4) TestUtils.advanceTicks(1, false)
            assertEquals(n + 1, g.lit.size)
            assertEquals(Dg.locs(NightGazer.LIT).single(), loc(l))
            assertEquals(20 * (n + 1), g.swung(p, 80))
        }
        val was = g.npc.skills.lifepoints; g.goOutAll(); TestUtils.advanceTicks(1, false)
        assertEquals(was, g.npc.skills.lifepoints)
        // each goes out by itself, and burns through prayer whoever is within two squares
        g.light(g.pillars()[0], p); TestUtils.advanceTicks(2, false)
        val at = g.pillars()[0]; val dx = if (at.x > g.npc.location.x) -1 else 1; val dy = if (at.y > g.npc.location.y) -1 else 1
        p.properties.teleportLocation = at.transform(2 * dx, 2 * dy, 0); q.properties.teleportLocation = at.transform(3 * dx, 0, 0); r.properties.teleportLocation = at.transform(dx, 0, 0)
        for (x in listOf(p, q, r)) { x.prayer.toggle(fromMagic); x.skills.lifepoints = 5000 }
        var n = 0; while (g.lit.isNotEmpty()) { TestUtils.advanceTicks(1, false); n++ }
        TestUtils.advanceTicks(2, false)
        println("night-gazer's pillar burnt $n ticks for three; hurt ${5000 - p.skills.lifepoints}, ${5000 - r.skills.lifepoints}")
        assertTrue(n in NightGazer.burns(3) - 2..NightGazer.burns(3) + 1)
        assertTrue(5000 - p.skills.lifepoints in 1..24 && 5000 - r.skills.lifepoints in 1..24); assertEquals(5000, q.skills.lifepoints, "three squares off")
        assertEquals(Dg.locs(NightGazer.PILLAR).single(), loc(at))
        assertTrue(NightGazer.burns(1) > NightGazer.burns(2) && NightGazer.burns(4) > NightGazer.burns(5))
    }
    private fun NightGazer.goOutAll() { for (l in lit.keys.toList()) lit[l] = 0 }

    @Test fun the_night_gazer_killed_rises_once_more_whole_with_every_pillar_lit() = withGaze("rise", 1, 2) { (p), d, g ->
        val id = g.npc.id
        g.light(g.pillars()[0], p); TestUtils.advanceTicks(2, false)
        g.npc.attack(p)
        // damage that is no swing, a ring's: cut too, and as deadly
        g.npc.impactHandler.manualHit(p, 80, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL); assertEquals(331 - 20, g.npc.skills.lifepoints)
        g.npc.skills.lifepoints = 10
        g.hurt(p, 100); g.hurt(p, 100) // two at once, in the light of one
        TestUtils.advanceTicks(1, false)
        if (!g.second) TestUtils.advanceTicks(1, false)
        assertTrue(g.second); assertEquals(id + 14, g.npc.id); assertEquals(265, g.npc.skills.lifepoints)
        assertEquals(4, g.lit.size); assertTrue(g.pillars().all { loc(it) == Dg.locs(NightGazer.LIT).single() })
        assertEquals(Dg.seq(13764), g.npc.animator.animation!!.id)
        g.done.clear(); TestUtils.advanceTicks(3, false); assertTrue(g.done.isEmpty(), "he does nothing as he rises")
        TestUtils.advanceTicks(8, false); assertTrue(g.done.isNotEmpty(), "and fights on")
        assertEquals(80, g.swung(p, 80), "the light is all on him")
        repeat(120) { p.skills.lifepoints = 5000; TestUtils.advanceTicks(1, false) }
        assertEquals(4, g.lit.size, "they stay lit")
        g.hurt(p, 5000); TestUtils.advanceTicks(12, false)
        assertFalse(g.npc.isActive && g.npc.skills.lifepoints > 0, "the second time is the last")
    }

    /** Whole fights of both his forms in each turn of his room and at three of his levels, afar and beside him, bare and praying. */
    @Test fun the_night_gazer_fights_on_with_every_attack_as_he_should() {
        val lasts = mapOf(NightGazer.Move.MAGIC to (4 to 4), NightGazer.Move.GOO to (4 to 4), NightGazer.Move.SLAM to (6 to 6), NightGazer.Move.SPIN to (10 to 5), NightGazer.Move.FLASH to (0 to 5))
        for ((turns, row) in listOf(1, 2, 6, 13).withIndex()) withGaze("fight$row", 1, row, turns) { (p), d, g ->
            val (sx, sy) = DungeonMap.turnSized(6, 6, 5, 5, turns)
            assertEquals(d.map.roomBase(d.layout.boss).transform(sx, sy, 0), g.npc.location, "in the middle of his room, turned $turns")
            for (form in 1..2) {
                if (form == 2) { g.npc.properties.combatPulse.stop(); g.rise(p) }
                val home = g.npc.location; val spots = HashSet<Location>()
                for (beside in listOf(false, true)) for (prayer in listOf(null, fromMagic, fromMissiles)) {
                    g.npc.properties.combatPulse.stop(); TestUtils.advanceTicks(20, false)
                    p.prayer.reset(); prayer?.let { p.prayer.toggle(it) }
                    fun put() { if (beside) { if (Bosses.gap(g.npc, p.location) != 1) p.properties.teleportLocation = g.npc.location.transform(2, -1, 0) } else if (p.location != d.t(7, 1)) p.stand(d, 7, 1) }
                    put(); TestUtils.advanceTicks(1, false)
                    if (!g.npc.properties.combatPulse.isAttacking) g.npc.attack(p)
                    g.done.clear()
                    var was = emptyMap<NightGazer.Move, Int>(); var move: NightGazer.Move? = null; var at = 0
                    val gaps = HashMap<Pair<NightGazer.Move, Int>, Int>(); val worst = HashMap<NightGazer.Move, Int>(); var stunned = 0; var run = 0
                    repeat(1200) { i ->
                        p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0; p.settings.runEnergy = 100.0
                        put()
                        TestUtils.advanceTicks(1, false)
                        val lost = 5000 - p.skills.lifepoints
                        if (lost > 0) move?.let { worst.merge(it, lost, ::maxOf) }
                        if (p.settings.runEnergy < 75) run++
                        g.done.entries.firstOrNull { was[it.key] != it.value }?.key?.let { now -> move?.let { gaps.merge(it to i - at, 1, Int::plus) }; move = now; at = i }
                        was = HashMap(g.done)
                        if (core.api.isStunned(p)) stunned++
                        spots += g.npc.location
                    }
                    println("night-gazer $row turned $turns form $form ${if (beside) "beside" else "afar"} ${prayer?.name}: ${g.done} $gaps worst $worst of ${g.most}/${g.mostGoo}, stunned $stunned, drained $run")
                    assertTrue(gaps.keys.all { (m, gap) -> gap == lasts.getValue(m).toList()[form - 1] }, "$gaps")
                    val n = g.done.values.sum() - g[NightGazer.Move.SLAM]
                    if (beside) assertTrue(g[NightGazer.Move.SLAM] in n / 4..n * 3 / 4, "often: ${g.done}") else assertEquals(0, g[NightGazer.Move.SLAM], "never at one who keeps off")
                    assertTrue(g[NightGazer.Move.SPIN] in n * 3 / 50..n / 4 && g[NightGazer.Move.GOO] in n / 10..n / 3 && g[NightGazer.Move.MAGIC] in n * 35 / 100..n * 4 / 5, "${g.done}")
                    assertTrue(run in g[NightGazer.Move.SPIN] - 1..g[NightGazer.Move.SPIN] + 1, "each spin drains, whatever one prays")
                    if (form == 1) { assertEquals(0, g[NightGazer.Move.FLASH] + stunned) } else assertTrue(g[NightGazer.Move.FLASH] in n / 20..n / 4 && stunned > 0, "${g.done} $stunned")
                    if (prayer == fromMagic && !beside) assertTrue(listOf(NightGazer.Move.MAGIC, NightGazer.Move.SPIN, NightGazer.Move.FLASH).all { (worst[it] ?: 0) <= g.mostGoo / 2 }, "$worst")
                }
                if (form == 1) assertEquals(setOf(home), spots, "rooted") else {
                    assertTrue(spots.size > 20, "he floats about: ${spots.size}")
                    val b = d.map.roomBase(d.layout.boss); assertTrue(spots.all { it.x - b.x in NightGazer.FLOOR && it.y - b.y in NightGazer.FLOOR })
                }
            }
            assertEquals(4, g.lit.size)
        }
    }

    @Test fun nothing_stands_where_the_night_gazer_floats_in_any_turn_of_his_room() {
        for (turns in 0..3) withGaze("floor$turns", 1, 0, turns) { _, d, g ->
            val b = d.map.roomBase(d.layout.boss)
            for (x in 2..13) for (y in 2..13) {
                val l = b.transform(x, y, 0)
                assertFalse(Bosses.beset(l), "$x, $y turned $turns")
            }
            assertEquals(5, g.npc.size())
        }
    }

    @Test fun the_night_gazer_s_slam_takes_three_quarters_of_whoever_stays_and_throws_off_whoever_has_come() = withGaze("slam", 4, 0) { (stays, goes, comes, off), d, g ->
        val b = g.npc.location; val home = listOf(stays to b.transform(-1, 2, 0), goes to b.transform(2, 5, 0), comes to b.transform(-3, 0, 0), off to b.transform(6, 2, 0))
        var worst = 0
        for (form in 1..2) {
            if (form == 2) g.rise(stays)
            repeat(60) { n ->
                for ((p, l) in home) { p.properties.teleportLocation = g.npc.location.transform(l.x - b.x, l.y - b.y, 0); p.skills.lifepoints = 5000 }
                stays.prayer.reset(); if (n % 2 == 0) stays.prayer.toggle(listOf(melee, fromMagic, fromMissiles).random())
                TestUtils.advanceTicks(1, false)
                g.start(NightGazer.Move.SLAM, stays)
                TestUtils.advanceTicks(2, false)
                goes.properties.teleportLocation = goes.location.transform(0, 1, 0)
                TestUtils.advanceTicks(1, false)
                comes.properties.teleportLocation = g.npc.location.transform(-1, 0, 0)
                TestUtils.advanceTicks(NightGazer.CRASH - 4, false)
                assertEquals(5000, stays.skills.lifepoints, "not before it lands")
                TestUtils.advanceTicks(4, false)
                assertTrue(5000 - stays.skills.lifepoints in 1..74, "${5000 - stays.skills.lifepoints}"); worst = maxOf(worst, 5000 - stays.skills.lifepoints)
                assertEquals(listOf(5000, 5000, 5000), listOf(goes, comes, off).map { it.skills.lifepoints }, "stepped off, come since, a square off")
                assertEquals(1 + NightGazer.THROWN, Bosses.gap(g.npc, stays.location)); assertEquals(1 + NightGazer.THROWN, Bosses.gap(g.npc, comes.location))
                assertEquals(2, Bosses.gap(g.npc, off.location))
            }
        }
        println("night-gazer's slam at level ${g.npc.definition.combatLevel}: $worst")
        assertTrue(worst > 65, "at every level: $worst")
        // under him, one is thrown off too
        stays.properties.teleportLocation = g.npc.centerLocation; TestUtils.advanceTicks(1, false); stays.skills.lifepoints = 5000
        g.start(NightGazer.Move.SLAM, stays); TestUtils.advanceTicks(9, false)
        assertTrue(stays.skills.lifepoints < 5000 && stays.location != g.npc.centerLocation)
        // his victim off the floor: he goes on
        g.start(NightGazer.Move.SLAM, stays); d.leave(stays, false); TestUtils.advanceTicks(9, false)
    }

    @Test fun the_night_gazer_s_first_spin_blows_pillars_out() = withGaze("spin", 2, 6) { (p, q), _, g ->
        for (form in 1..2) {
            if (form == 2) g.rise(p)
            var out = 0; var hurt = 0
            repeat(40) { n ->
                if (form == 1) { g.goOutAll(); TestUtils.advanceTicks(1, false); g.pillars().forEach { g.light(it, p); TestUtils.advanceTicks(2, false) } }
                q.prayer.reset(); if (n % 2 == 0) q.prayer.toggle(fromMagic)
                for (x in listOf(p, q)) { x.skills.lifepoints = 5000; x.settings.runEnergy = 80.0 }
                g.start(NightGazer.Move.SPIN, p); TestUtils.advanceTicks(9, false)
                assertTrue(listOf(p, q).all { it.settings.runEnergy in 50.0..62.0 }, "${p.settings.runEnergy} ${q.settings.runEnergy} three tenths of it all, prayer or no")
                if (n % 2 == 0) assertEquals(5000, q.skills.lifepoints, "his goo, stopped") else hurt = maxOf(hurt, 5000 - q.skills.lifepoints)
                out += 4 - g.lit.size
            }
            println("night-gazer's spin, form $form: $out of 160 blown out, hardest $hurt of ${g.mostGoo}")
            if (form == 1) assertTrue(out in 50..110, "$out") else assertEquals(0, out)
            assertTrue(hurt in g.mostGoo / 2..g.mostGoo)
        }
    }

    @Test fun the_night_gazer_s_flash_stuns_through_prayer_and_holds() = withGaze("flash", 1, 6) { (p), d, g ->
        g.rise(p); p.prayer.toggle(fromMagic)
        fun flash() { for (i in 0 until 60) { p.skills.lifepoints = 5000; g.start(NightGazer.Move.FLASH, p); TestUtils.advanceTicks(4, false); if (core.api.isStunned(p)) return; TestUtils.advanceTicks(1, false) }; fail<Unit>("never took") }
        p.stand(d, 2, 3); TestUtils.advanceTicks(1, false)
        flash(); assertEquals(5000, p.skills.lifepoints, "its damage stopped")
        assertFalse(g.attackable(p, true))
        val at = p.location; var stunned = 0; var held = 0
        while (p.location == at && held < 40) { core.api.forceWalk(p, at.transform(0, 3, 0), ""); if (!g.attackable(p, false)) stunned++; TestUtils.advanceTicks(1, false); held++ }
        println("night-gazer's flash: stunned $stunned, held $held")
        assertTrue(stunned in NightGazer.STUN..NightGazer.STUN + 1 && held in NightGazer.HELD..NightGazer.HELD + 2)
        // who leaves, and whoever is left when he dies, is free
        flash(); assertTrue(g.held.isNotEmpty()); g.hurt(p, 5000); TestUtils.advanceTicks(2, false)
        assertTrue(g.held.isEmpty()); assertFalse(core.api.isStunned(p)); assertFalse(p.locks.isMovementLocked)
    }

    @Test fun who_leaves_the_night_gazer_s_floor_is_held_no_more() = withGaze("left", 1, 6) { (p), d, g ->
        g.rise(p)
        for (i in 0 until 60) if (g.held.isEmpty()) { p.skills.lifepoints = 5000; g.start(NightGazer.Move.FLASH, p); TestUtils.advanceTicks(5, false) }
        assertTrue(g.held.isNotEmpty())
        d.leave(p, false)
        assertFalse(core.api.isStunned(p)); assertFalse(p.locks.isMovementLocked)
    }

    @Test fun the_night_gazer_alone_with_one_player_from_start_to_finish() {
        repeat(3) { n -> withGaze("whole$n", 1, 1, n) { (p), _, g ->
            g.npc.isAggressive = true
            TestUtils.advanceTicks(20, false); assertTrue(g.done.isNotEmpty(), "he notices one by the door")
            var ticks = 0; var lit = 0
            while (g.npc.skills.lifepoints > 0 && ticks++ < 3000) {
                p.skills.lifepoints = 5000
                val dark = g.pillars().filter { it !in g.lit }
                if (!g.second && dark.size > 2 && !p.walkingQueue.isMoving && !p.pulseManager.hasPulseRunning()) {
                    val to = dark.minByOrNull { it.getDistance(p.location) }!!
                    if (to.getDistance(p.location) < 1.5) { g.light(to, p); lit++ } else core.api.forceWalk(p, to, "smart")
                }
                if (ticks % 4 == 0 && g.attackable(p, false)) g.hurt(p, 20)
                TestUtils.advanceTicks(1, false)
            }
            println("night-gazer's whole fight $n: $ticks ticks, $lit pillars lit, ${g.done}")
            assertTrue(ticks < 3000 && g.second && lit >= 3)
        } }
    }

    @Test fun the_night_gazer_s_numbers_are_the_wiki_s_and_jagex_s() {
        val rows = (NightGazer.STARTING + NightGazer.REJUVENATED).map { core.game.node.entity.npc.NPC(it).also { n -> n.location = Location(3200, 3200, 0); n.initConfig() } }
        assertEquals(listOf(225, 331, 180, 265), listOf(1, 2, 15, 16).map { rows[it].skills.maximumLifepoints })
        assertEquals(listOf(7, 9), listOf(85, 117).map { NightGazer.most(it) })
        for ((i, r) in rows.withIndex()) {
            assertTrue(r.properties.attackSpeed == 4 && r.isPoisonImmune, "$i"); assertEquals(Dg.seq(13424), r.properties.deathAnimation.id)
            assertTrue(r.properties.bonuses[8] > r.properties.bonuses[9] && r.properties.bonuses[8] > r.properties.bonuses[5], "best shot or stabbed")
        }
        assertTrue(rows.take(14).zipWithNext().all { (a, b) -> a.skills.maximumLifepoints < b.skills.maximumLifepoints })
        for (a in listOf(13430, 13431, 13432, 13433, 13427, 13428, 13429)) assertTrue(MonsterSounds.voiced(core.game.world.update.flag.context.Animation(Dg.seq(a))), "$a")
        for (x in listOf(8846, 8847, 8849, 8850, 8852, 8853, 8854, 9176)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(x, 0), "sound $x")
        withGaze("advice", 1, 0) { _, d, _ -> assertTrue(Smuggler.advice(d)!!.startsWith("Night-gazer Khighorahk is a stalker that cloaks itself")) }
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
