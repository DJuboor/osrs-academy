package content

import TestUtils
import content.minigame.dungeoneering.Astea
import content.minigame.dungeoneering.Behemoth
import content.minigame.dungeoneering.Boss
import content.minigame.dungeoneering.BossFight
import content.minigame.dungeoneering.Bosses
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.IceSlide
import content.minigame.dungeoneering.Icefiend
import content.minigame.dungeoneering.IcyBones
import content.minigame.dungeoneering.Lakhrahnaz
import content.minigame.dungeoneering.Smuggler
import content.minigame.dungeoneering.ToKash
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * The Frozen bosses' own mechanics (Bosses.kt), each on a floor-9 boss room with the party in it. The boss is made
 * unaggressive and still so its own specials (which wait on a fight) keep out of each test's way.
 */
class DungeonBossesTest {
    companion object {
        init {
            TestUtils.preTestSetup(); DungeonListeners().defineListeners()
            // Astea's ice (the class scan registers them)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
    }

    private fun withBoss(boss: Boss, tag: String, party: Int = 1, body: (List<Player>, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(9, it) == boss }
        val ps = (1..party).map { TestUtils.getMockPlayer("dgb-$tag-$it") }
        try {
            ps.forEach {
                it.inventory.clear(); it.equipment.clear(); it.properties.isRetaliating = false
                it.skills.setStaticLevel(Skills.HITPOINTS, 99); it.skills.lifepoints = 99
            }
            val d = Dungeon(DungeonSettings(9, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            d.bossMonster!!.isAggressive = false
            // nor wandering, so where it stands is where the test put the party beside it
            d.bossMonster!!.isWalks = false
            d.bossMonster!!.walkingQueue.reset()
            ps.forEach { it.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2) }
            TestUtils.advanceTicks(1, false)
            val fight = d.bossMonster!!.fight!!
            fight.npc.properties.combatPulse.stop()
            assertEquals(boss, d.boss)
            body(ps, d, fight)
        } finally {
            ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() }
        }
    }

    private fun beside(f: BossFight): Location = f.npc.location.transform(f.npc.size(), 0, 0)

    @Test fun the_behemoth_eats_below_half_until_a_player_blocks_the_carcass() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "eat") { ps, _, f ->
        val b = f as Behemoth
        assertEquals(1, b.carcasses.size, "one carcass for a party of one")
        val npc = b.npc
        npc.skills.lifepoints = npc.skills.maximumLifepoints / 3
        val low = npc.skills.lifepoints
        TestUtils.advanceTicks(12, false)
        assertTrue(npc.skills.lifepoints > low, "it ate")
        ps[0].properties.teleportLocation = b.carcasses[0].transform(2, 0, 0)
        TestUtils.advanceTicks(2, false)
        assertNull(b.eating, "a player by the carcass stops the feed")
        assertFalse(b.ateToFull, "stopped short of full, it may eat again")
    }

    /** Whether [l] lies between [npc]'s footprint and the three by three about [c], on a line from one to the other. */
    private fun between(l: Location, npc: core.game.node.entity.Entity, c: Location): Boolean {
        val s = npc.size(); val n = npc.location
        fun mid(v: Int, lo: Int, hi: Int, cc: Int) = if (cc + 1 < lo) v in cc + 2 until lo else if (cc - 1 > hi) v in hi + 1 until cc - 1 else false
        return mid(l.x, n.x, n.x + s - 1, c.x) && l.y in c.y - 1..c.y + 1 || mid(l.y, n.y, n.y + s - 1, c.y) && l.x in c.x - 1..c.x + 1
    }

    @Test fun the_behemoth_blocked_holds_its_spot_and_fights() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "hold", party = 2) { ps, d, f ->
        val b = f as Behemoth
        val spot = b.npc.location
        val by = b.carcasses.map { c -> (0..15).flatMap { x -> (0..15).map { y -> d.map.roomBase(b.npc.room).transform(x, y, 0) } }
            .first { between(it, b.npc, c) && !Bosses.blocked(it) } }
        ps.forEachIndexed { i, p -> p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 5000; p.properties.teleportLocation = by[i] }
        TestUtils.advanceTicks(1, false)
        val low = b.npc.skills.maximumLifepoints / 3
        b.npc.skills.lifepoints = low
        b.npc.attack(ps[0])
        repeat(30) {
            TestUtils.advanceTicks(1, false)
            assertEquals(spot, b.npc.location, "it neither wanders nor follows")
            assertNull(b.eating)
        }
        assertTrue(b.npc.skills.lifepoints <= low + 1, "and does not heal")
        assertTrue(ps[0].skills.lifepoints < 5000, "it fought all the while")
    }

    @Test fun the_behemoth_walks_back_to_its_spot_from_a_feed() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "home") { ps, _, f ->
        val b = f as Behemoth
        val spot = b.npc.location
        b.npc.skills.lifepoints = b.npc.skills.maximumLifepoints / 3
        TestUtils.advanceTicks(40, false)
        assertTrue(b.ateToFull, "it ate to full")
        assertEquals(spot, b.npc.location, "and went back")
        assertTrue(b.npc.properties.isRetaliating, "ready to fight")
        b.npc.skills.lifepoints = b.npc.skills.maximumLifepoints / 3
        TestUtils.advanceTicks(5, false)
        assertNull(b.eating, "once a dungeon")
        assertTrue(ps[0].isActive)
    }

    @Test fun the_behemoth_is_hit_in_melee_only_from_beside_it() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "reach") { ps, d, f ->
        val p = ps[0]; val n = f.npc
        for (x in 0..15) for (y in 0..15) {
            val l = d.map.roomBase(n.room).transform(x, y, 0)
            if (Bosses.blocked(l) || Bosses.gap(n, l) <= 1) continue
            p.location = l
            assertNotEquals(core.game.node.entity.combat.InteractionType.STILL_INTERACT,
                core.game.node.entity.combat.MeleeSwingHandler().canSwing(p, n), "a sword reaches it from $x,$y, ${Bosses.gap(n, l)} tiles off")
        }
    }

    @Test fun the_behemoth_stomps_whoever_hides_under_it_through_prayer() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "stomp") { ps, _, f ->
        val p = ps[0]
        p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)
        p.properties.teleportLocation = f.npc.location.transform(2, 2, 0)
        TestUtils.advanceTicks(4, false)
        assertTrue(p.skills.lifepoints < 99, "stomped")
    }

    @Test fun astea_switches_her_protection_prayer_keeping_her_life_points() = withBoss(Boss.ASTEA_FROSTWEB, "pray") { _, _, f ->
        val a = f as Astea
        val npc = a.npc
        npc.skills.lifepoints = npc.skills.maximumLifepoints - 1
        val before = npc.properties.protectStyle
        a.switchPrayer()
        assertNotEquals(before, npc.properties.protectStyle)
        assertEquals(a.protects(), npc.properties.protectStyle)
        assertEquals("Astea Frostweb", npc.name)
        assertEquals(npc.skills.maximumLifepoints - 1, npc.skills.lifepoints)
    }

    /** Protect from Magic, and the points for it. */
    private fun pray(p: Player) {
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
        p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)
        assertTrue(p.hasProtectionPrayer(core.game.node.entity.combat.CombatStyle.MAGIC))
    }

    @Test fun astea_calls_a_spider_a_player_up_to_her_limit() {
        withBoss(Boss.ASTEA_FROSTWEB, "spider1") { ps, d, f ->
            val a = f as Astea
            for ((call, n) in listOf(1 to 1, 2 to 3, 1 to 4, 1 to 5, 2 to 6, 1 to 6)) { a.callSpiders(call); assertEquals(n, a.spiders.size, "alone, six at most") }
            val killed = d.killed
            a.spiders.first().let { it.finalizeDeath(ps[0]); it.skills.lifepoints = 0 }
            assertEquals(killed, d.killed, "a called spider counts for nothing")
            a.callSpiders()
            assertEquals(6, a.spiders.size, "a dead one is replaced")
            TestUtils.advanceTicks(55, false)
            assertTrue(a.spiders.isEmpty(), "they go after a while")
        }
        withBoss(Boss.ASTEA_FROSTWEB, "spider3", party = 3) { _, _, f ->
            val a = f as Astea
            for (n in listOf(3, 6, 6)) { a.callSpiders(1); assertEquals(n, a.spiders.size, "two for each of three") }
            a.died()
            assertTrue(a.spiders.isEmpty(), "gone with her")
        }
    }

    @Test fun astea_s_spikes_hurt_only_whoever_stays_on_them_through_prayer() = withBoss(Boss.ASTEA_FROSTWEB, "spike2", party = 2) { ps, _, f ->
        val a = f as Astea
        ps.forEach { pray(it) }
        ps[1].properties.teleportLocation = ps[0].location.transform(2, 0, 0)
        TestUtils.advanceTicks(2, false)
        ps.forEach { it.skills.lifepoints = 99 }
        a.spikes()
        ps[1].walkingQueue.reset(); ps[1].walkingQueue.addPath(ps[1].location.x, ps[1].location.y + 1)
        TestUtils.advanceTicks(2, false)
        assertEquals(99, ps[0].skills.lifepoints, "not before they break")
        TestUtils.advanceTicks(3, false)
        assertTrue(ps[0].skills.lifepoints < 99, "it hurt the one who stood")
        assertEquals(99, ps[1].skills.lifepoints, "not the one who stepped off")
    }

    @Test fun astea_freezes_through_prayer_and_steps_back_and_hits_no_harder_than_her_most() = withBoss(Boss.ASTEA_FROSTWEB, "fight") { ps, d, f ->
        val a = f as Astea; val p = ps[0]
        assertEquals(listOf(2, 12, 18, 20), listOf(3, 97, 134, 155).map { Astea.most(it) })
        val levels = (0 until 19).map { core.cache.def.impl.NPCDefinition.forId(Dg.npc(Astea.FIRST + 3 * it)).combatLevel }
        assertEquals(levels.map { Astea.most(it) }.sorted(), levels.map { Astea.most(it) })
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 8)
        TestUtils.advanceTicks(1, false)
        p.skills.lifepoints = 5000
        var froze = 0; var back = 0; var damage = 0; var was = false
        a.npc.attack(p)
        repeat(600) {
            // beside her whenever it can be
            if (!was && Bosses.gap(a.npc, p.location) > 1) listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).shuffled().map { (x, y) -> a.npc.location.transform(x, y, 0) }
                .firstOrNull { !Bosses.blocked(it) && d.map.roomAt(it) == d.layout.boss }?.let { p.properties.teleportLocation = it }
            val lp = p.skills.lifepoints; val beside = Bosses.gap(a.npc, p.location) <= 1
            TestUtils.advanceTicks(1, false)
            damage += maxOf(0, lp - p.skills.lifepoints)
            val now = core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p)
            if (now && !was) { froze++; TestUtils.advanceTicks(2, false); if (beside && Bosses.gap(a.npc, p.location) > 1) back++ }
            was = now
            p.skills.lifepoints = 5000
        }
        println("astea: level ${a.npc.definition.combatLevel}, most ${a.most}, froze $froze, stepped back $back, damage $damage in 600 ticks")
        assertTrue(froze in 12..28, "froze $froze times: every 14 to 22 seconds")
        assertTrue(back > 0, "and stepped back")
        assertTrue(damage > 0)
    }

    /** Her fight left to itself, the player beside her ([near]) or five or six tiles off, never hitting back: how often each of her attacks came in [ticks]. */
    private fun asteaFight(tag: String, near: Boolean, prayer: Boolean, ticks: Int = 1200): Map<String, Int> {
        val n = linkedMapOf("spikes" to 0, "freezes" to 0, "spiders" to 0, "most" to 0)
        withBoss(Boss.ASTEA_FROSTWEB, tag) { ps, d, f ->
            val a = f as Astea; val p = ps[0]
            p.skills.setStaticLevel(Skills.DEFENCE, 1)
            if (prayer) pray(p)
            p.properties.teleportLocation = (0..15).flatMap { x -> (0..15).map { y -> d.map.roomBase(a.npc.room).transform(x, y, 0) } }.first {
                val gap = Bosses.gap(a.npc, it)
                !Bosses.blocked(it) && (if (near) gap == 1 else gap in 5..6) && core.game.node.entity.combat.CombatSwingHandler.isProjectileClipped(a.npc, core.game.node.entity.npc.NPC(1, it), false)
            }
            TestUtils.advanceTicks(1, false)
            a.npc.attack(p)
            var up = false; var ice = false; var seen = emptySet<Any>()
            repeat(ticks) {
                p.skills.lifepoints = 5000; if (prayer) p.skills.prayerPoints = 99.0
                TestUtils.advanceTicks(1, false)
                if (a.spiking && !up) n.merge("spikes", 1, Int::plus)
                val frozen = core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p)
                if (frozen && !ice) n.merge("freezes", 1, Int::plus)
                up = a.spiking; ice = frozen
                val now = a.spiders.toSet<Any>()
                n.merge("spiders", (now - seen).size, Int::plus); n["most"] = maxOf(n["most"]!!, now.size)
                seen = now
            }
        }
        println("astea: $tag $n in $ticks ticks")
        return n
    }

    @Test fun astea_uses_all_she_has_in_a_fight_left_to_itself() {
        for ((tag, near, prayer) in listOf(Triple("far", false, false), Triple("near", true, false), Triple("farpray", false, true), Triple("nearpray", true, true))) {
            val n = asteaFight(tag, near, prayer)
            assertTrue(n["spikes"]!! in 10..45, "$tag: spikes one attack in nine of about 240: $n")
            assertTrue(n["freezes"]!! in 20..50, "$tag: a freeze every 14 to 22 seconds: $n")
            assertTrue(n["spiders"]!! in (if (prayer) 35..100 else 4..30), "$tag: spiders: $n")
        }
    }

    @Test fun astea_s_ice_holds_through_protect_from_magic_and_hurts_none() = withBoss(Boss.ASTEA_FROSTWEB, "ice") { ps, _, f ->
        val a = f as Astea; val p = ps[0]
        p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.setStaticLevel(Skills.MAGIC, 1)
        val state = core.game.node.entity.combat.BattleState(a.npc, p)
        val h = a.handler as core.game.node.entity.combat.MultiSwingHandler
        pray(p)
        TestUtils.advanceTicks(40, false) // her barrage is due after 22 to 35
        for (i in 1..200) {
            h.swing(a.npc, p, state)
            if (state.estimatedHit > 0) break
        }
        assertTrue(state.estimatedHit > 0)
        h.adjustBattleState(a.npc, p, state)
        assertEquals(0, maxOf(0, state.estimatedHit), "the prayer stops its damage")
        h.impact(a.npc, p, state)
        assertTrue(core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p), "not its ice")
    }

    @Test fun icy_bones_spikes_hit_only_those_away_from_him() = withBoss(Boss.ICY_BONES, "spike", party = 2) { ps, _, f ->
        val b = f as IcyBones
        ps[1].properties.teleportLocation = beside(b)
        TestUtils.advanceTicks(1, false)
        b.spikes(listOf(ps[0]))
        TestUtils.advanceTicks(1, false)
        assertTrue(ps[0].skills.lifepoints < 99, "the far player is hit")
        assertTrue(b.spikes.isNotEmpty())
        TestUtils.advanceTicks(11, false)
        assertTrue(b.spikes.isEmpty(), "the spikes sink after ten ticks")
    }

    @Test fun icy_bones_stalagmites_stand_about_the_room_and_rise_again() = withBoss(Boss.ICY_BONES, "about") { ps, _, f ->
        val b = f as IcyBones
        b.spikes(listOf(ps[0]))
        TestUtils.advanceTicks(1, false)
        assertTrue(b.spikes.any { Bosses.gap(b.npc, it.location) > 2 }, "some stand away from his ring")
        TestUtils.advanceTicks(13, false)
        assertTrue(b.spikes.isNotEmpty(), "sunk, they come up again")
        TestUtils.advanceTicks(11, false)
        assertTrue(b.spikes.isEmpty())
    }

    @Test fun the_smuggler_advises_on_icy_bones_once_his_room_is_open() {
        withBoss(Boss.ICY_BONES, "advice") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.startsWith("Icy Bones is a slow but strong ice troll")) }
        withBoss(Boss.ASTEA_FROSTWEB, "advice2") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.contains("dominion over ice")) }
        withBoss(Boss.GLUTTONOUS_BEHEMOTH, "noadvice") { _, d, _ -> assertNull(Smuggler.advice(d), "no capture holds his words on the behemoth") }
        withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "advice3") { _, d, _ ->
            val pages = Smuggler.pages(Smuggler.advice(d)!!)
            assertEquals(Smuggler.advice(d), pages.joinToString(" "))
            assertTrue(pages.size > 1 && pages.all { it.length <= 4 * 54 }, pages.joinToString { "${it.length}/${core.api.splitLines(it).toList()}" })
        }
    }

    @Test fun lakhrahnazs_ice_slides_a_step_on() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "slide") { ps, d, f ->
        val l = f as Lakhrahnaz
        val p = ps[0]
        val base = d.map.roomBase(d.layout.boss)
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        // an open tile of the ice from which a slide goes on past the next tile, some way
        val (start, dir) = (2..13).flatMap { x -> (2..13).map { y -> base.transform(x, y, 0) } }
            .filter { !Bosses.blocked(it) && Bosses.gap(l.npc, it) > 1 && !l.snow(it) }
            .flatMap { s -> dirs.map { s to it } }
            .first { (s, d) -> l.slide(s, d.first, d.second).getDistance(s) >= 2 }
        assertTrue(l.snow(d.map.tile(d.layout.boss, 7, 1)) && l.snow(d.map.tile(d.layout.boss, 1, 14)), "the entrance's snow and the corners'")
        assertFalse(l.snow(d.map.tile(d.layout.boss, 1, 7)), "none by the side walls")
        p.properties.teleportLocation = start
        TestUtils.advanceTicks(1, false)
        val end = l.slide(start, dir.first, dir.second)
        assertTrue(l.step(p, start, start.transform(dir.first, dir.second, 0)), "the step starts a slide")
        assertFalse(l.step(p, start, start.transform(-dir.first, -dir.second, 0)), "which no other step turns")
        assertEquals(1429, p.appearance.renderAnimation, "arms out")
        TestUtils.advanceTicks(15, false)
        assertEquals(end, p.location, "walked the ice tile by tile to where the slide ends (no snap)")
        assertFalse(IceSlide.sliding(p))
        assertNotEquals(1429, p.appearance.renderAnimation)
    }

    /** A swing of [p]'s of [hit] landing on the icefiend. */
    private fun swing(i: Icefiend, p: Player, hit: Int) {
        val state = core.game.node.entity.combat.BattleState(p, i.npc).also { it.style = core.game.node.entity.combat.CombatStyle.MELEE; it.estimatedHit = hit }
        i.npc.impactHandler.handleImpact(p, hit, state.style, state)
        i.npc.onImpact(p, state)
    }

    @Test fun the_icefiend_s_ice_closes_at_each_quarter_and_at_its_last_life_point() = withBoss(Boss.LUMINESCENT_ICEFIEND, "stages") { ps, _, f ->
        val i = f as Icefiend; val p = ps[0]; val npc = i.npc
        p.skills.setStaticLevel(Skills.HITPOINTS, 99)
        npc.properties.isRetaliating = false
        val full = npc.skills.maximumLifepoints
        for (at in listOf(full * 3 / 4, full / 2, full / 4, 1)) {
            assertTrue(npc.isAttackable(p, core.game.node.entity.combat.CombatStyle.MELEE, false))
            swing(i, p, full)
            assertEquals(at, npc.skills.lifepoints, "a player's hit stops there")
            TestUtils.advanceTicks(1, false)
            assertEquals(0, i.block, "and the ice closes")
            assertFalse(npc.isAttackable(p, core.game.node.entity.combat.CombatStyle.MELEE, false), "no player can attack it")
            p.skills.lifepoints = 5 // too low to hurt
            TestUtils.advanceTicks(17, false)
            assertTrue(i.block > 0)
            TestUtils.advanceTicks(1, false)
            assertEquals(-1, i.block, "18 ticks")
            npc.properties.combatPulse.stop()
        }
        swing(i, p, 1)
        assertEquals(0, npc.skills.lifepoints)
    }

    @Test fun only_a_player_s_swing_closes_the_icefiend_s_ice_a_miss_too() = withBoss(Boss.LUMINESCENT_ICEFIEND, "arm") { ps, _, f ->
        val i = f as Icefiend; val npc = i.npc
        npc.properties.isRetaliating = false
        npc.impactHandler.manualHit(ps[0], npc.skills.maximumLifepoints * 6 / 10, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        assertTrue(npc.skills.lifepoints * 2 < npc.skills.maximumLifepoints, "a burn passes the quarters")
        TestUtils.advanceTicks(3, false)
        assertEquals(-1, i.block, "and closes no ice")
        swing(i, ps[0], 0)
        TestUtils.advanceTicks(1, false)
        assertEquals(0, i.block)
        TestUtils.advanceTicks(18, false)
        swing(i, ps[0], 0)
        TestUtils.advanceTicks(2, false)
        assertEquals(-1, i.block, "once for both")
    }

    @Test fun the_icefiend_s_icicles_hurt_whoever_stops_and_miss_a_walker_and_never_kill() = withBoss(Boss.LUMINESCENT_ICEFIEND, "ice", party = 2) { ps, d, f ->
        val i = f as Icefiend; val (still, walker) = ps
        i.npc.properties.isRetaliating = false
        ps.forEach { pray(it) }
        still.properties.teleportLocation = d.map.tile(d.layout.boss, 13, 12)
        walker.properties.teleportLocation = d.map.tile(d.layout.boss, 2, 2)
        TestUtils.advanceTicks(2, false)
        swing(i, still, i.npc.skills.maximumLifepoints)
        TestUtils.advanceTicks(5, false)
        val base = d.map.roomBase(d.layout.boss)
        // a straight line off across the room, then a turn: a tile a tick
        walker.walkingQueue.reset()
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        fun run(from: Location, dir: Pair<Int, Int>) = generateSequence(from) { it.transform(dir.first, dir.second, 0) }.drop(1).takeWhile { !Bosses.blocked(it) && d.map.roomAt(it) == d.layout.boss && Bosses.gap(i.npc, it) > 0 }.toList()
        val at = walker.location
        val (corner, end) = dirs.flatMap { a -> val leg = run(at, a); if (leg.isEmpty()) emptyList() else dirs.filter { it.first * a.first + it.second * a.second == 0 }.map { leg to run(leg.last(), it) } }
            .maxBy { (a, b) -> if (a.size in 5..14) a.size + b.size else 0 }
        assertTrue(corner.size + end.size >= 14, "room to walk: ${corner.size} and ${end.size} from ${at.x - base.x}, ${at.y - base.y}")
        walker.settings.isRunToggled = false
        walker.walkingQueue.addPath(corner.last().x, corner.last().y)
        walker.walkingQueue.addPath(end.last().x, end.last().y)
        var hits = 0; var fell = false; var moved = false; val from = still.location
        repeat(12) {
            val lp = still.skills.lifepoints
            TestUtils.advanceTicks(1, false)
            if (still.skills.lifepoints < lp) hits++
            fell = fell || i.isDown(still); moved = moved || still.location != from
        }
        assertEquals(99, walker.skills.lifepoints, "a walker is not hit")
        assertTrue(fell && hits >= 8, "standing still, thrown down and struck again and again: $hits")
        assertTrue(moved, "a tile on")
        assertTrue(still.skills.lifepoints in 1..98)
        TestUtils.advanceTicks(5, false)
        assertFalse(still.locks.isMovementLocked, "up again")
        // the lowest it can leave
        still.skills.lifepoints = 10
        swing(i, still, i.npc.skills.maximumLifepoints)
        TestUtils.advanceTicks(18, false)
        assertTrue(still.skills.lifepoints in 1..10, "never killed: ${still.skills.lifepoints}")
    }

    @Test fun the_icefiend_holds_its_spot_and_strikes_by_both_styles_across_the_room() = withBoss(Boss.LUMINESCENT_ICEFIEND, "hold") { ps, d, f ->
        val i = f as Icefiend; val p = ps[0]; val npc = i.npc
        assertEquals(listOf(2, 5, 11, 19, 30), listOf(3, 40, 95, 124, 197).map { Icefiend.most(it) })
        val npcs = (0 until 17).map { core.cache.def.impl.NPCDefinition.forId(10201 + it) }
        assertEquals(npcs.map { Icefiend.most(it.combatLevel) }.sorted(), npcs.map { Icefiend.most(it.combatLevel) })
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 1)
        TestUtils.advanceTicks(1, false)
        val spot = npc.location; val seen = HashSet<Int>(); var most = 0; var hit = 0
        npc.attack(p)
        repeat(240) {
            p.skills.lifepoints = 99
            TestUtils.advanceTicks(1, false)
            most = maxOf(most, 99 - p.skills.lifepoints); if (p.skills.lifepoints < 99) hit++
            npc.animator.animation?.id?.let { seen += it }
        }
        println("icefiend: level ${npc.definition.combatLevel}, most ${i.most}, hit $hit times in 240 ticks for up to $most, anims $seen")
        assertEquals(spot, npc.location)
        assertTrue(core.cache.def.impl.AnimationDefinition.forId(Icefiend.FALL).duration > 0, "530 has the fall")
        assertTrue(Bosses.anim(13337).id in seen && Bosses.anim(13352).id in seen, "$seen")
        assertTrue(hit in 5..60 && most <= i.most * 2)
    }

    @Test fun a_whole_fight_with_the_icefiend_has_its_four_ices() = withBoss(Boss.LUMINESCENT_ICEFIEND, "fight") { ps, d, f ->
        val i = f as Icefiend; val p = ps[0]; val npc = i.npc
        listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE).forEach { p.skills.setStaticLevel(it, 40) }
        npc.isAggressive = true
        p.properties.teleportLocation = beside(i)
        TestUtils.advanceTicks(1, false)
        var ices = 0; var was = -1; val gaps = ArrayList<Int>(); var thawed = -1; var swings = 0; var tick = 0; var refused = 0
        var last = npc.properties.combatPulse.getNextAttack()
        while (npc.isActive && npc.skills.lifepoints > 0 && tick++ < 600) {
            p.skills.lifepoints = 99
            if (p.properties.combatPulse.getVictim() != npc || !p.properties.combatPulse.isAttacking) p.attack(npc)
            TestUtils.advanceTicks(1, false)
            if (i.block >= 0 && was < 0) ices++
            if (i.block < 0 && was >= 0) thawed = tick
            if (i.block > 0) { assertEquals(null, npc.properties.combatPulse.getVictim().takeIf { npc.properties.combatPulse.isAttacking }); refused++ }
            val next = npc.properties.combatPulse.getNextAttack()
            if (next > last) { swings++; if (thawed >= 0) { gaps += tick - thawed; thawed = -1 } }
            last = next; was = i.block
        }
        println("icefiend: fought in $tick ticks, $ices ices of $refused ticks, $swings swings, first swing after each ice $gaps")
        assertEquals(4, ices)
        assertEquals(0, npc.skills.lifepoints)
        assertTrue(swings >= 3)
        assertTrue(gaps.all { it <= 1 }, "it strikes as the ice goes: $gaps")
    }

    @Test fun the_smuggler_s_advice_fits_his_boxes() = withBoss(Boss.LUMINESCENT_ICEFIEND, "advice3") { _, d, _ ->
        val said = Smuggler.advice(d)!!
        val pages = Smuggler.pages(said)
        assertEquals(said, pages.joinToString(" "))
        assertTrue(pages.size > 1)
        pages.forEach { assertEquals(it, core.api.splitLines(it).joinToString(" "), "in four lines, none merged") }
    }

    /** A tile beside [l] on ice, from which his shove goes on some way, and where it ends. */
    private fun pushable(l: Lakhrahnaz): List<Pair<Location, Location>> {
        val n = l.npc.location
        return (-1..2).flatMap { x -> (-1..2).map { y -> n.transform(x, y, 0) } }
            .filter { Bosses.gap(l.npc, it) == 1 && !Bosses.blocked(it) && !l.snow(it) }
            .map { it to l.away(it).let { (dx, dy) -> l.slide(it, dx, dy) } }.filter { (from, to) -> to.getDistance(from) >= 2 }
    }

    @Test fun lakhrahnaz_shoves_everyone_beside_him_until_something_stops_them() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "push", party = 3) { ps, d, f ->
        val l = f as Lakhrahnaz
        val ways = pushable(l)
        assertTrue(ways.size >= 2)
        val pair = ways.flatMap { a -> ways.map { a to it } }.first { (a, b) -> a.first != b.first && a.second != b.second }.toList()
        for (i in 0..1) ps[i].properties.teleportLocation = pair[i].first
        TestUtils.advanceTicks(1, false)
        val far = ps[2].location
        l.shove()
        TestUtils.advanceTicks(20, false)
        for (i in 0..1) { assertEquals(pair[i].second, ps[i].location, "slid straight away"); assertFalse(IceSlide.sliding(ps[i])) }
        assertEquals(far, ps[2].location, "nobody else moves")
    }

    @Test fun lakhrahnaz_cannot_push_whoever_stands_on_snow() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "snow") { ps, d, f ->
        val l = f as Lakhrahnaz; val p = ps[0]
        l.npc.properties.teleportLocation = l.door()
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 1)
        TestUtils.advanceTicks(1, false)
        assertEquals(1, Bosses.gap(l.npc, p.location), "beside him")
        assertFalse(l.canPush(p))
        val at = p.location
        l.shove()
        TestUtils.advanceTicks(4, false)
        assertEquals(at, p.location)
    }

    @Test fun lakhrahnazs_spikes_hit_the_whole_room_and_protect_from_magic_stops_them() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "spikes", party = 3) { ps, _, f ->
        val l = f as Lakhrahnaz
        ps.forEach { it.skills.setStaticLevel(Skills.HITPOINTS, 99); it.skills.lifepoints = 5000 }
        pray(ps[2])
        repeat(40) { l.volley(); TestUtils.advanceTicks(3, false) }
        assertTrue(ps[0].skills.lifepoints < 5000 && ps[1].skills.lifepoints < 5000, "both are hit")
        assertTrue(ps[2].skills.lifepoints >= 5000, "not who prays")
    }

    @Test fun lakhrahnaz_shoves_seldom_throws_mostly_orbs_and_backs_off() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "fight") { ps, d, f ->
        val l = f as Lakhrahnaz; val p = ps[0]
        l.npc.isAggressive = true
        p.skills.setStaticLevel(Skills.HITPOINTS, 99)
        var orbs = 0; var spins = 0; var shoves = 0; var moved = 0; var lastShove = -100
        var at = l.npc.location
        l.npc.attack(p)
        repeat(1200) { t ->
            p.skills.lifepoints = 5000
            if (t % 40 == 0) pushable(l).firstOrNull()?.let { p.properties.teleportLocation = it.first }
            TestUtils.advanceTicks(1, false)
            val lp = l.npc.location
            if (lp != at) { moved++; assertTrue(maxOf(kotlin.math.abs(lp.x - at.x), kotlin.math.abs(lp.y - at.y)) == 1, "a tile a tick: $at to $lp, tick $t, player ${p.location}") }
            at = lp
            if (!l.npc.properties.combatPulse.isAttacking) l.npc.attack(p)
            val id = l.npc.animator.animation?.id
            l.npc.animator.animation = null
            when (id) {
                Dg.seq(13775) -> orbs++
                Dg.seq(13779) -> spins++
                Dg.seq(13770) -> { shoves++; assertTrue(t - lastShove >= 25, "15 seconds between shoves"); lastShove = t }
            }
        }
        println("lakhrahnaz: orbs $orbs, spins $spins, shoves $shoves, steps $moved in 1200 ticks")
        assertTrue(orbs + spins + shoves in 200..301, "an attack in four ticks: ${orbs + spins + shoves}")
        assertTrue(orbs > 3 * spins && spins > 10, "mostly orbs")
        assertTrue(shoves in 5..48)
        assertTrue(moved > 10, "he backs off")
    }

    @Test fun lakhrahnaz_waits_at_the_entrance_when_everyone_leaves() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "home") { ps, d, f ->
        val l = f as Lakhrahnaz; val p = ps[0]
        assertNotEquals(l.door(), l.npc.location)
        p.properties.teleportLocation = d.map.tile(d.layout.start, 8, 8)
        TestUtils.advanceTicks(40, false)
        assertEquals(l.door(), l.npc.location, "he came to the entrance")
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 1)
        TestUtils.advanceTicks(1, false)
        l.npc.attack(p)
        TestUtils.advanceTicks(12, false)
        assertEquals(l.door(), l.npc.location, "and stays a little")
    }

    @Test fun lakhrahnazs_ice_stays_when_he_dies_and_his_drop_lies_on_the_exits_snow() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "dead") { ps, d, f ->
        val l = f as Lakhrahnaz
        assertTrue(l.snow(l.dropsAt(l.npc.location)))
        l.npc.finalizeDeath(ps[0])
        assertEquals(l, d.bossMonster!!.fight)
        // from every free tile some way of sliding leads to the drop and to the entrance
        val tiles = (1..14).flatMap { x -> (1..14).map { y -> d.map.tile(d.layout.boss, x, y) } }.filter { core.game.world.map.RegionManager.getClippingFlag(it) and 0x12c0100 == 0 }
        val dirs = (-1..1).flatMap { x -> (-1..1).map { y -> x to y } }.filter { it != 0 to 0 }
        for (goal in listOf(d.map.tile(d.layout.boss, 7, 14), d.map.tile(d.layout.boss, 7, 1))) for (from in tiles) {
            val seen = hashSetOf(from); val queue = ArrayDeque(listOf(from))
            while (queue.isNotEmpty() && goal !in seen) { val t = queue.removeFirst(); for ((x, y) in dirs) l.slide(t, x, y).let { if (seen.add(it)) queue.add(it) } }
            assertTrue(goal in seen, "$from can reach $goal")
        }
    }

    @Test fun lakhrahnazs_most_is_the_wikis_where_known() {
        for ((level, most) in listOf(104 to 9, 174 to 15, 203 to 17, 262 to 25)) assertEquals(most, Lakhrahnaz.most(level))
        assertTrue((1..491).zipWithNext().all { (a, b) -> Lakhrahnaz.most(a) <= Lakhrahnaz.most(b) })
    }

    @Test fun tokash_deep_freeze_shatters_alone_and_a_teammate_breaks_it() {
        withBoss(Boss.TOKASH_THE_BLOODCHILLER, "solo") { ps, _, f ->
            val t = f as ToKash
            val p = ps[0]
            t.deepFreeze(p)
            assertEquals(Dg.npc(ToKash.FROZEN_ADVENTURER), p.appearance.npcId)
            p.skills.lifepoints = 99
            TestUtils.advanceTicks(4, false)
            assertNull(t.frozen)
            assertEquals(-1, p.appearance.npcId)
            assertTrue(p.skills.lifepoints < 99, "alone, the ice shatters on you")
        }
        withBoss(Boss.TOKASH_THE_BLOODCHILLER, "duo", party = 2) { ps, _, f ->
            val t = f as ToKash
            ps[1].properties.teleportLocation = ps[0].location.transform(3, 0, 0)
            TestUtils.advanceTicks(1, false)
            t.deepFreeze(ps[0])
            TestUtils.advanceTicks(2, false)
            assertEquals(ps[0], t.frozen, "nobody beside you yet")
            ps[1].properties.teleportLocation = ps[0].location.transform(1, 0, 0)
            TestUtils.advanceTicks(2, false)
            assertNull(t.frozen, "a teammate beside you breaks the ice")
            assertEquals(-1, ps[0].appearance.npcId)
        }
    }
}
