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
            // Astea's and Icy Bones's ice (the class scan registers them)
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
        npc.skills.setStaticLevel(Skills.HITPOINTS, 200) // more than a bite or two
        npc.skills.lifepoints = npc.skills.maximumLifepoints / 3
        val low = npc.skills.lifepoints
        TestUtils.advanceTicks(5, false)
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
        ps.forEach { it.skills.setStaticLevel(Skills.DEFENCE, 1) }
        b.npc.attack(ps[0])
        // 60 swings: at its low level most of them miss or hit nothing, so 6 (30 ticks) were too few to be sure of one that hurts
        var hurt = 0
        repeat(300) {
            ps.forEach { it.skills.lifepoints = 5000 }
            TestUtils.advanceTicks(1, false)
            hurt += ps.sumOf { 5000 - it.skills.lifepoints }
            assertEquals(spot, b.npc.location, "it neither wanders nor follows")
            assertNull(b.eating)
            assertTrue(b.npc.skills.lifepoints <= low + 6, "and does not heal")
        }
        assertTrue(hurt > 0, "it fought all the while")
    }

    /** The behemoth's fight with [ps], [ticks] long, on whom it turns itself: the animations it played, 601's, and who was hurt. */
    private fun watch(b: Behemoth, ps: List<Player>, ticks: Int, each: () -> Unit = {}): Pair<Map<Int, Int>, IntArray> {
        val names = (13716..13721).associateBy { Bosses.anim(it).id }
        val n = sortedMapOf<Int, Int>(); val hurt = IntArray(ps.size)
        repeat(ticks) {
            ps.forEach { it.skills.lifepoints = 5000 }
            each()
            b.npc.animator.forceAnimation(core.game.world.update.flag.context.Animation(-1))
            TestUtils.advanceTicks(1, false)
            b.npc.animator.animation?.let { a -> names[a.id]?.let { n.merge(it, 1, Int::plus) } }
            ps.forEachIndexed { i, p -> hurt[i] += 5000 - p.skills.lifepoints }
        }
        return n to hurt
    }

    /** A tile beside the behemoth that its bite reaches and no carcass is by. */
    private fun bitten(b: Behemoth, d: Dungeon): Location = (0..15).flatMap { x -> (0..15).map { y -> d.map.roomBase(b.npc.room).transform(x, y, 0) } }
            .first { l -> !Bosses.blocked(l) && Bosses.gap(b.npc, l) == 1 && b.carcasses.none { between(l, b.npc, it) } && core.game.node.entity.combat.MeleeSwingHandler().canSwing(b.npc, core.game.node.entity.npc.NPC(1, l)) == core.game.node.entity.combat.InteractionType.STILL_INTERACT }

    @Test fun the_behemoth_uses_every_style_beside_it_and_two_from_afar() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "styles") { ps, d, f ->
        val b = f as Behemoth; val p = ps[0]
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        p.properties.teleportLocation = bitten(b, d)
        TestUtils.advanceTicks(1, false)
        assertEquals(1, Bosses.gap(b.npc, p.location))
        b.npc.attack(p)
        val (near, hurt) = watch(b, ps, 1200)
        println("behemoth: level ${b.npc.definition.combatLevel}, most ${b.most}, beside it $near, hurt ${hurt[0]}")
        for (a in listOf(13717, 13719, 13721)) assertTrue(near[a] ?: 0 in 50..110, "a third of 240 swings each: $near")
        assertTrue(near.filterKeys { it in listOf(13717, 13719, 13721) }.values.sum() in 230..241, "one every 5 ticks: $near")
        assertNull(near[13718], "no stomp on whoever is not under it")
        assertTrue(hurt[0] > 0)
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
        TestUtils.advanceTicks(1, false)
        assertTrue(Bosses.gap(b.npc, p.location) > 3)
        val at = b.npc.location
        val (far, shot) = watch(b, ps, 1200)
        println("behemoth: from afar $far, hurt ${shot[0]}")
        assertNull(far[13717], "no bite across the room")
        for (a in listOf(13719, 13721)) assertTrue(far[a] ?: 0 in 85..155, "half each: $far")
        assertTrue(shot[0] > 0)
        assertEquals(at, b.npc.location, "it holds its spot")
    }

    @Test fun the_behemoth_stomps_every_swing_on_whoever_stays_under_it() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "stomps") { ps, _, f ->
        val b = f as Behemoth
        ps[0].properties.teleportLocation = b.npc.location.transform(2, 2, 0)
        TestUtils.advanceTicks(1, false)
        val (n, hurt) = watch(b, ps, 300)
        assertTrue(n[13718] ?: 0 in 58..61, "every 5 ticks: $n")
        assertTrue(hurt[0] in 58..61 * b.most, "each hurts, no more than its most: ${hurt[0]}")
    }

    @Test fun the_behemoth_stomps_in_a_swings_place_never_beside_it() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "place") { ps, d, f ->
        val b = f as Behemoth; val p = ps[0]
        val stomp = Bosses.anim(13718).id
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        p.properties.teleportLocation = bitten(b, d)
        TestUtils.advanceTicks(1, false)
        b.npc.attack(p)
        /** The animation of the next tick, or null, and whether it hurt. */
        fun next(): Pair<Int?, Boolean> {
            p.skills.lifepoints = 5000
            b.npc.animator.forceAnimation(core.game.world.update.flag.context.Animation(-1))
            TestUtils.advanceTicks(1, false)
            return b.npc.animator.animation?.id?.takeIf { it >= 0 } to (p.skills.lifepoints < 5000)
        }
        assertTrue((1..10).any { next().first != null }, "it swings at who is beside it")
        p.properties.teleportLocation = b.npc.location.transform(2, 2, 0)
        assertEquals(listOf(null, null, null, null, stomp), (1..5).map { next().first }, "who runs under it is stomped when its next attack is due")
        repeat(100) { next().let { (a, hurt) -> assertEquals(a == stomp, hurt, "nothing but the stomps hurts under it: $a") } }
    }

    @Test fun the_behemoth_eats_5_to_10_a_tick_to_full_once_while_it_is_hit() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "rate") { ps, _, f ->
        val b = f as Behemoth; val npc = b.npc
        npc.skills.setStaticLevel(Skills.HITPOINTS, 200)
        npc.skills.lifepoints = 80
        assertEquals(200, npc.skills.maximumLifepoints)
        val gains = ArrayList<Int>(); var chews = 0
        repeat(60) {
            val lp = npc.skills.lifepoints
            npc.animator.forceAnimation(core.game.world.update.flag.context.Animation(-1))
            TestUtils.advanceTicks(1, false)
            if (npc.animator.animation?.id == Bosses.anim(13720).id) chews++
            if (npc.skills.lifepoints > lp && npc.skills.lifepoints < 200) gains += npc.skills.lifepoints - lp
        }
        println("behemoth: ate $gains in ${gains.size} ticks, chewed $chews times")
        assertTrue(b.ateToFull)
        assertTrue(gains.all { it in 5..10 } && gains.size in 11..24, "5 to 10 a tick: $gains")
        assertTrue(chews in 1..2, "its animation runs on by itself, 14 ticks a time: $chews")
        assertNotEquals(Bosses.anim(13720).id, npc.animator.animation?.id, "the meal over, it stops chewing")
        npc.skills.lifepoints = 80
        TestUtils.advanceTicks(20, false)
        assertTrue(npc.skills.lifepoints < 90, "to full once a dungeon")
    }

    @Test fun the_behemoth_hungry_turns_on_whoever_stands_by_its_food_and_not_before() = withBoss(Boss.GLUTTONOUS_BEHEMOTH, "turn", party = 3) { ps, _, f ->
        val b = f as Behemoth
        assertEquals(2, b.carcasses.size)
        assertEquals(listOf(Behemoth.CARCASS, Behemoth.CARCASS_2), b.carcasses.map { Dg.loc601(core.game.world.map.RegionManager.getObject(it.transform(-1, -1, 0))!!.id) })
        ps.forEachIndexed { i, p ->
            p.skills.lifepoints = 5000; p.skills.setStaticLevel(Skills.DEFENCE, 1)
            if (i < 2) p.properties.teleportLocation = b.carcasses[i].let { c -> (-2..2).flatMap { x -> (-2..2).map { y -> c.transform(x, y, 0) } }.first { between(it, b.npc, c) && !Bosses.blocked(it) } }
        }
        TestUtils.advanceTicks(1, false)
        b.npc.attack(ps[2])
        TestUtils.advanceTicks(10, false)
        assertEquals(ps[2], b.target(), "not hungry, it leaves them be")
        b.npc.skills.lifepoints = b.npc.skills.maximumLifepoints / 3
        TestUtils.advanceTicks(2, false)
        assertTrue(b.target() in ps.take(2), "hungry, it turns on one of the two")
        TestUtils.advanceTicks(5, false) // what it threw at the third before is past
        val by = b.target()
        val (_, hurt) = watch(b, ps, 300) { assertEquals(by, b.target()); assertNull(b.eating) }
        assertEquals(0, hurt[2], "the third fights unscathed")
        assertTrue(hurt.sum() > 0)
    }

    @Test fun the_behemoths_levels_and_most_are_those_of_march_2011() {
        val defs = (10237..10253).map { core.cache.def.impl.NPCDefinition.forId(it) }
        assertEquals(listOf(5, 25, 41, 63, 91, 132, 170, 199, 238, 278, 299, 334, 362, 389, 437, 476, 518), defs.map { it.combatLevel })
        assertEquals(listOf(2, 14, 17, 22), listOf(5, 91, 132, 170).map { Behemoth.most(it) })
        assertEquals(defs.map { Behemoth.most(it.combatLevel) }.sorted(), defs.map { Behemoth.most(it.combatLevel) })
        val lp = (10237..10253).map { core.cache.def.impl.NPCDefinition.forId(it).getConfiguration(core.game.system.config.NPCConfigParser.LIFEPOINTS, 0) }
        println("behemoth: life points $lp, most ${defs.map { Behemoth.most(it.combatLevel) }}")
        assertEquals(listOf(12, 177, 300, 400), listOf(0, 4, 5, 6).map { lp[it] })
        assertEquals(lp.sorted(), lp)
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

    @Test fun icy_bones_stalagmites_stand_in_a_square_or_a_passage_and_hurt_whoever_stays_on_one() = withBoss(Boss.ICY_BONES, "spike", party = 3) { ps, d, f ->
        val b = f as IcyBones; val at = b.npc.location
        val square = b.square()
        assertTrue(square.isNotEmpty() && square.all { Bosses.gap(b.npc, it) == 3 }, "two clear tiles between")
        for (x in listOf(-3, 4)) for (y in listOf(-3, 4)) assertFalse(at.transform(x, y, 0) in square, "its corners are open")
        val south = b.passage(at.transform(0, -4, 0))
        for (l in listOf(at.transform(-1, 0, 0), at.transform(-1, -1, 0), at.transform(2, -1, 0), at.transform(-2, -2, 0), at.transform(3, -4, 0))) assertTrue(l in south, "$l from $at")
        assertTrue(south.none { it.x in at.x..at.x + 1 || it.y > at.y }, "the way to him is clear")
        // a player who stays, one who steps off as they rise, one beside him
        val on = square.first { it.y == at.y - 3 && !Bosses.blocked(it.transform(0, -1, 0)) }
        val steps = square.last { it.y == at.y - 3 && it != on }
        ps[0].properties.teleportLocation = on; ps[1].properties.teleportLocation = steps; ps[2].properties.teleportLocation = beside(b)
        TestUtils.advanceTicks(2, false)
        repeat(30) { // each tile comes up four times in five
            if (b.spikes.none { it.location == on } || b.spikes.none { it.location == steps }) {
                TestUtils.advanceTicks(14, false)
                assertTrue(b.spikes.isEmpty(), "they sink, and do not rise again")
                ps.forEach { it.skills.lifepoints = 99 }
                b.spikes(square)
            }
        }
        ps[1].walkingQueue.reset(); ps[1].walkingQueue.addPath(steps.x, steps.y - 1)
        TestUtils.advanceTicks(3, false)
        assertTrue(ps[0].skills.lifepoints in 99 - b.most until 99, "the one who stayed is hurt")
        assertEquals(99, ps[1].skills.lifepoints, "not the one who stepped off")
        assertEquals(99, ps[2].skills.lifepoints, "nor the one beside him")
        assertTrue(b.spikes.all { core.game.world.map.RegionManager.isClipped(it.location) }, "they stop steps")
        TestUtils.advanceTicks(10, false)
        assertTrue(b.spikes.isEmpty(), "sunk after 12 ticks")
        assertFalse(core.game.world.map.RegionManager.isClipped(on))
    }

    @Test fun icy_bones_freeze_holds_without_hurting_and_can_come_again() = withBoss(Boss.ICY_BONES, "freeze") { ps, _, f ->
        val b = f as IcyBones; val p = ps[0]
        fun frozen() = core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p)
        repeat(2) {
            b.freeze(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(frozen())
            assertEquals(99, p.skills.lifepoints)
            TestUtils.advanceTicks(7, false)
            assertFalse(frozen(), "gone after six ticks, and nothing keeps the next off")
        }
    }

    @Test fun icy_bones_circle_hits_all_beside_him_through_prayer_and_his_plain_swing_one_not_through_it() = withBoss(Boss.ICY_BONES, "club", party = 2) { ps, d, f ->
        val b = f as IcyBones; val h = b.handler as core.game.node.entity.combat.MultiSwingHandler
        b.npc.isAggressive = false
        ps[0].properties.teleportLocation = beside(b); ps[1].properties.teleportLocation = b.npc.location.transform(0, -1, 0)
        TestUtils.advanceTicks(2, false)
        ps.forEach {
            it.skills.setStaticLevel(Skills.DEFENCE, 1); it.skills.setStaticLevel(Skills.PRAYER, 99); it.skills.prayerPoints = 99.0
            it.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)
            assertTrue(it.hasProtectionPrayer(core.game.node.entity.combat.CombatStyle.MELEE))
        }
        val most = IntArray(4); val n = IntArray(3)
        for (i in 1..1500) {
            ps.forEach { it.skills.lifepoints = 5000 }
            val state = core.game.node.entity.combat.BattleState(b.npc, ps[0])
            h.swing(b.npc, ps[0], state)
            if (state.style != core.game.node.entity.combat.CombatStyle.MELEE) { if (state.style != null) n[2]++; continue }
            h.adjustBattleState(b.npc, ps[0], state)
            h.impact(b.npc, ps[0], state)
            val k = if (b.circle) 0 else 2
            n[k / 2]++
            ps.forEachIndexed { j, p -> most[k + j] = maxOf(most[k + j], 5000 - p.skills.lifepoints) }
        }
        println("icy bones: ${n.toList()} circles, plain, shots; most through prayer ${most.toList()} of ${b.most}")
        val part = (b.most * 0.6).toInt()
        assertTrue(most[0] in 1..part && most[1] in 1..part, "the circle hits both, in part")
        assertEquals(0, most[2] + most[3], "the plain swing neither")
        assertTrue(n[0] > 2 * n[1] && n[1] > 0 && n[2] > 0)
    }

    @Test fun icy_bones_uses_each_of_his_attacks_and_comes_after_whoever_keeps_away() = withBoss(Boss.ICY_BONES, "fight2") { ps, d, f ->
        val b = f as IcyBones; val p = ps[0]
        assertEquals(listOf(2, 13, 17, 27, 39), listOf(5, 95, 124, 188, 258).map { IcyBones.most(it) })
        val defs = (10329..10346).map { core.cache.def.impl.NPCDefinition.forId(it) }
        assertEquals(defs.map { IcyBones.most(it.combatLevel) }.sorted(), defs.map { IcyBones.most(it.combatLevel) })
        p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.lifepoints = 5000
        assertTrue(Bosses.gap(b.npc, p.location) > 3)
        b.npc.attack(p)
        TestUtils.advanceTicks(12, false)
        assertTrue(b.spikes.isNotEmpty() || Bosses.gap(b.npc, p.location) <= 1, "he came")
        var rose = 0; var froze = 0; var damage = 0; var stood = 0; var was = false
        repeat(1200) {
            if (!was && Bosses.gap(b.npc, p.location) != 1) p.properties.teleportLocation = listOf(2 to 0, -1 to 0, 0 to 2, 0 to -1).map { (x, y) -> b.npc.location.transform(x, y, 0) }.first { !Bosses.blocked(it) }
            val lp = p.skills.lifepoints
            TestUtils.advanceTicks(1, false)
            damage += maxOf(0, lp - p.skills.lifepoints)
            val now = core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p)
            if (now && !was) froze++
            was = now
            if (b.spikes.size > stood) rose++
            stood = b.spikes.size
            p.skills.lifepoints = 5000
        }
        println("icy bones: level ${b.npc.definition.combatLevel}, most ${b.most}, in 300 attacks stalagmites $rose, froze $froze, damage $damage")
        assertTrue(rose in 15..85, "stalagmites $rose times: about 56 of 300, less those whose tiles were taken")
        assertTrue(froze in 6..45, "froze $froze times: about 25 of 300, less those that came on one still frozen")
        assertTrue(damage > 0)
        b.died()
        assertTrue(b.spikes.isEmpty(), "they go with him")
    }

    @Test fun the_smuggler_advises_on_icy_bones_once_his_room_is_open() {
        withBoss(Boss.ICY_BONES, "advice") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.startsWith("Icy Bones is a slow but strong ice troll")) }
        withBoss(Boss.ASTEA_FROSTWEB, "advice2") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.contains("dominion over ice")) }
        withBoss(Boss.GLUTTONOUS_BEHEMOTH, "advice4") { _, d, _ ->
            val pages = Smuggler.pages(Smuggler.advice(d)!!)
            assertEquals(Smuggler.advice(d), pages.joinToString(" "))
            assertTrue(pages.first().startsWith("The gluttonous behemoth is a great beast") && pages.last().endsWith("anyone blocking its path."))
            assertTrue(pages.all { it.length <= 4 * 54 })
        }
        withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "advice3") { _, d, _ ->
            val pages = Smuggler.pages(Smuggler.advice(d)!!)
            assertEquals(Smuggler.advice(d), pages.joinToString(" "))
            assertTrue(pages.size > 1 && pages.all { it.length <= 4 * 54 }, pages.joinToString { "${it.length}/${core.api.splitLines(it).toList()}" })
        }
    }

    @Test fun a_boss_s_specials_come_while_nobody_hits_it() = withBoss(Boss.ICY_BONES, "unhit") { ps, _, f ->
        val p = ps[0]; val npc = f.npc
        var due = 0
        val b = object : BossFight(npc) { override fun tick(): Boolean { if (specialDue(12..20)) due++; return false } }
        npc.fight = b
        p.properties.teleportLocation = beside(b)
        TestUtils.advanceTicks(30, false)
        assertEquals(0, due, "none before the fight")
        npc.attack(p)
        repeat(600) { p.skills.lifepoints = 5000; TestUtils.advanceTicks(1, false); assertFalse(npc.inCombat(), "nobody hits it") }
        assertTrue(due in 28..52, "every 12 to 20 of 600 ticks: $due")
        p.skills.lifepoints = 0
        assertFalse(b.fighting(), "not against the dead")
        p.skills.lifepoints = 99
        b.stopFighting()
        assertFalse(b.fighting(), "nor once it stops")
    }

    @Test fun a_wall_beside_a_tile_stops_the_step_through_it_and_nothing_else() {
        var walled = 0; var crossed = 0; var pillars = 0
        for (boss in Boss.values().filter { it in Bosses.ROOMS && it.firstFloor <= 9 }) withBoss(boss, "walls${boss.ordinal}") { _, d, _ ->
            val base = d.map.roomBase(d.layout.boss)
            for (x in 1..14) for (y in 1..14) {
                val l = base.transform(x, y, 0); val flag = core.game.world.map.RegionManager.getClippingFlag(l)
                if (flag and 0x12c0100 != 0) { pillars++; assertTrue(Bosses.blocked(l), "$boss $x,$y: solid"); continue }
                if (flag and 0xaa == 0) { assertFalse(Bosses.blocked(l)); continue }
                assertTrue(Bosses.beset(l)); if (Bosses.blocked(l)) continue
                walled++
                for ((bit, by) in listOf(0x2 to (0 to 1), 0x8 to (1 to 0), 0x20 to (0 to -1), 0x80 to (-1 to 0))) if (flag and bit != 0) {
                    val other = l.transform(by.first, by.second, 0)
                    assertNull(Bosses.step(other, -by.first, -by.second), "$boss $x,$y: no step in through its wall")
                    if (Bosses.step(l, by.first, by.second) != null) crossed++
                }
            }
        }
        println("walls: $walled tiles beside one, $crossed crossed from inside, $pillars solid")
        assertTrue(walled > 0 && pillars > 0)
        assertEquals(0, crossed, "nor out through it")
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
        val spot = l.npc.location
        var at = spot
        l.npc.attack(p)
        repeat(1200) { t ->
            p.skills.lifepoints = 5000
            // out of the corner a fight drives him into, where he is held for good (as he should be), every minute
            val put = t % 100 == 99
            if (put) l.npc.properties.teleportLocation = spot
            // back beside him after each shove and step, as a fighter goes: left alone he has nobody to back away from
            if (!IceSlide.sliding(p) && Bosses.gap(l.npc, p.location) > 1) pushable(l).let { if (it.isNotEmpty()) p.properties.teleportLocation = it.random().first }
            TestUtils.advanceTicks(1, false)
            val lp = l.npc.location
            if (!put && lp != at) { moved++; assertTrue(maxOf(kotlin.math.abs(lp.x - at.x), kotlin.math.abs(lp.y - at.y)) == 1, "a tile a tick: $at to $lp, tick $t, player ${p.location}") }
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
        assertTrue(orbs > 2 * spins && spins > 10, "mostly orbs")
        assertTrue(shoves in 5..48)
        assertTrue(moved > 20, "he backs off: $moved steps")
    }

    @Test fun lakhrahnaz_waits_at_the_entrance_when_everyone_leaves() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "home") { ps, d, f ->
        val l = f as Lakhrahnaz; val p = ps[0]
        assertNotEquals(l.door(), l.npc.location)
        // more than once: his first swing at who comes back once let him step away, one time in eight
        repeat(8) {
            p.skills.lifepoints = 99
            p.properties.teleportLocation = d.map.tile(d.layout.start, 8, 8)
            TestUtils.advanceTicks(40, false)
            assertEquals(l.door(), l.npc.location, "he came to the entrance")
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 1)
            TestUtils.advanceTicks(1, false)
            l.npc.attack(p)
            TestUtils.advanceTicks(12, false)
            assertEquals(l.door(), l.npc.location, "and stays a little")
        }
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

    /** Ticks on until [t] has [p] in ice, at most a cycle and its start. */
    private fun untilFrozen(t: ToKash, p: Player) { var n = 0; while (!t.frozen(p)) { assertTrue(n++ < 100, "no freeze"); p.skills.lifepoints = 5000; TestUtils.advanceTicks(1, false) } }

    @Test fun tokash_freezes_every_thirty_seconds_and_his_blow_breaks_the_ice() = withBoss(Boss.TOKASH_THE_BLOODCHILLER, "fight") { ps, _, f ->
        val t = f as ToKash; val p = ps[0]; val npc = t.npc
        p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.lifepoints = 5000
        assertTrue(Bosses.gap(npc, p.location) > 3)
        npc.attack(p)
        val froze = ArrayList<Int>(); val held = ArrayList<Int>(); val shouts = ArrayList<Int>(); val breaks = ArrayList<Int>()
        var claws = 0; var throws = 0; var most = 0; var was = false; var came = -1; var blocks = 0
        var last: Any? = null; var next = -1; val gaps = ArrayList<Int>()
        for (now in 1..1200) {
            val lp = p.skills.lifepoints; val at = p.location
            TestUtils.advanceTicks(1, false)
            val a = npc.animator.animation; val due = npc.properties.combatPulse.getNextAttack()
            if (due != next) { if (next >= 0) gaps += due - next; next = due; when (a?.id) { Dg.seq(13605) -> claws++; Dg.seq(13604) -> throws++ } }
            if (a !== last) { last = a; if (a?.id == Dg.seq(13283)) shouts += now }
            if (came < 0 && Bosses.gap(npc, p.location) <= 1) came = now
            val is_ = t.frozen(p)
            if (is_ && !was) { froze += now; assertTrue(p.locks.isMovementLocked && p.locks.isTeleportLocked && !p.locks.isInteractionLocked, "held, but can eat"); assertFalse(npc.isAttackable(p, core.game.node.entity.combat.CombatStyle.MELEE, false)) }
            if (is_ && was) assertEquals(at, p.location)
            if (p.appearance.npcId == Dg.npc(ToKash.FROZEN_ADVENTURER)) { blocks++; assertTrue(is_) }
            if (!is_ && was) { held += now - froze.last(); breaks += lp - p.skills.lifepoints; assertFalse(p.locks.isMovementLocked); assertEquals(-1, p.appearance.npcId) }
            most = maxOf(most, lp - p.skills.lifepoints)
            was = is_
            p.skills.lifepoints = 5000
        }
        println("to'kash: level ${npc.definition.combatLevel}, most ${t.most}, beside at $came; claws $claws, throws $throws, ticks between ${gaps.groupingBy { it }.eachCount()}, froze ${froze.size}, held $held, broke for $breaks, shouts ${shouts.size}, most in a tick $most, $blocks ticks a block")
        assertTrue(came in 1..25, "he comes to you: $came")
        assertTrue(froze.size in 23..24 && froze.zipWithNext().all { (a, b) -> b - a == ToKash.CYCLE }, "$froze")
        assertTrue(shouts.size in 23..24, "$shouts")
        assertTrue(held.all { it in 0..14 } && breaks.all { it >= (t.most + 1) / 2 }, "$held $breaks")
        assertTrue(held.count { it < 14 } > held.size * 3 / 4, "mostly by his blow, not by the shout: $held")
        assertTrue(claws + throws in 215..285 && throws in 20..75, "$claws, $throws")
        assertTrue(blocks > 0)
    }

    @Test fun tokash_freezes_the_whole_party_and_only_one_who_is_out_frees_a_teammate() = withBoss(Boss.TOKASH_THE_BLOODCHILLER, "trio", party = 3) { ps, d, f ->
        val t = f as ToKash
        val (a, b, c) = ps
        ps.forEach { it.skills.lifepoints = 5000 }
        // a is out of the room as the ice comes; nobody is fighting him
        a.properties.teleportLocation = d.home
        TestUtils.advanceTicks(1, false)
        untilFrozen(t, b)
        assertTrue(t.frozen(c)); assertFalse(t.frozen(a), "not in his room")
        fun blocks() = core.game.world.map.RegionManager.getLocalEntities(b.location, 12).filterIsInstance<core.game.node.entity.npc.NPC>().filter { it.id == Dg.npc(ToKash.FROZEN_ADVENTURER) }
        TestUtils.advanceTicks(3, false)
        assertEquals(2, blocks().size)
        a.properties.teleportLocation = b.location.transform(1, 0, 0)
        TestUtils.advanceTicks(1, false)
        assertFalse(t.frozen(a), "nor by coming back")
        fun free(by: Player, of: Player) { val n = blocks().first { it.location == of.location }; assertEquals("Free", n.definition.options.first { it != null && it != "null" }); assertTrue(core.game.interaction.InteractionListeners.run(n.id, core.game.interaction.IntType.NPC, "Free", by, n) || t.frozen(by)); TestUtils.advanceTicks(6, false) }
        val block = blocks().first { it.location == b.location }
        t.free(c, block)
        assertTrue(t.frozen(b), "ice frees nobody")
        val before = b.skills.lifepoints
        free(a, b)
        assertFalse(t.frozen(b), "a teammate's click frees")
        assertEquals(before, b.skills.lifepoints, "without harm")
        assertEquals(-1, b.appearance.npcId)
        assertFalse(b.locks.isMovementLocked)
        assertTrue(t.frozen(c))
        assertEquals(1, blocks().size, "its block goes")
        val lc = c.skills.lifepoints; val la = a.skills.lifepoints; val lb = b.skills.lifepoints
        TestUtils.advanceTicks(14, false)
        assertFalse(t.frozen(c), "his shout breaks the rest")
        assertTrue(lc - c.skills.lifepoints in (t.most + 1) / 2..t.most, "and hurts them: ${lc - c.skills.lifepoints} of ${t.most}")
        assertEquals(la to lb, a.skills.lifepoints to b.skills.lifepoints, "nobody else")
        assertEquals(0, blocks().size)
    }

    @Test fun tokash_lets_go_whoever_dies_or_leaves_and_all_as_he_dies() = withBoss(Boss.TOKASH_THE_BLOODCHILLER, "thaw", party = 2) { ps, d, f ->
        val t = f as ToKash
        val (a, b) = ps
        untilFrozen(t, a); assertTrue(t.frozen(b))
        TestUtils.advanceTicks(3, false)
        d.leave(b, false)
        assertFalse(t.frozen(b)); assertEquals(-1, b.appearance.npcId); assertFalse(b.locks.isMovementLocked)
        assertTrue(t.frozen(a))
        core.api.impact(t.npc, t.npc.skills.maximumLifepoints)
        TestUtils.advanceTicks(2, false)
        assertFalse(t.frozen(a), "with his last life point the ice goes"); assertEquals(-1, a.appearance.npcId); assertFalse(a.locks.isMovementLocked)
        assertEquals(5000, a.skills.lifepoints)
    }

    @Test fun prayer_takes_half_off_tokashs_blows_and_nothing_off_his_ice() = withBoss(Boss.TOKASH_THE_BLOODCHILLER, "pray") { ps, _, f ->
        val t = f as ToKash; val p = ps[0]; val h = t.handler
        p.properties.teleportLocation = beside(t)
        TestUtils.advanceTicks(1, false)
        p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
        fun most(style: core.game.node.entity.combat.CombatStyle): Int {
            var m = 0
            repeat(1500) {
                p.skills.lifepoints = 5000
                val state = core.game.node.entity.combat.BattleState(t.npc, p)
                h.swing(t.npc, p, state)
                if (state.style != style) return@repeat
                h.adjustBattleState(t.npc, p, state); h.impact(t.npc, p, state)
                m = maxOf(m, 5000 - p.skills.lifepoints)
            }
            return m
        }
        val melee = core.game.node.entity.combat.CombatStyle.MELEE; val magic = core.game.node.entity.combat.CombatStyle.MAGIC
        assertEquals(t.most to t.most, most(melee) to most(magic))
        p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)
        assertEquals(t.most / 2 to t.most, most(melee) to most(magic))
        p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)
        assertEquals(t.most to t.most / 2, most(melee) to most(magic))
    }

    @Test fun tokash_turns_to_another_of_the_party_in_time() = withBoss(Boss.TOKASH_THE_BLOODCHILLER, "turn", party = 2) { ps, _, f ->
        val t = f as ToKash
        t.npc.attack(ps[0])
        val on = IntArray(2); var turns = 0; var who: Player? = null
        repeat(600) {
            ps.forEach { it.skills.lifepoints = 5000 }
            TestUtils.advanceTicks(1, false)
            val v = t.target() ?: return@repeat
            on[ps.indexOf(v)]++
            if (who != null && v !== who) turns++
            who = v
        }
        println("to'kash: ticks on each ${on.toList()}, turns $turns")
        assertTrue(turns in 6..22 && on.all { it > 100 }, "$turns ${on.toList()}")
    }

    @Test fun tokashs_life_points_and_most_are_the_wikis_where_known() {
        val defs = (10313..10328).map { core.cache.def.impl.NPCDefinition.forId(it) }.associateBy { it.combatLevel }
        for ((level, lp) in listOf(104 to 270, 127 to 330, 159 to 390, 188 to 434)) assertEquals(lp.toString(), defs.getValue(level).handlers["lifepoints"].toString())
        for ((level, most) in listOf(104 to 9, 127 to 12, 159 to 20, 188 to 26)) assertEquals(most, ToKash.most(level))
        assertTrue((1..512).zipWithNext().all { (a, b) -> ToKash.most(a) <= ToKash.most(b) })
        withBoss(Boss.TOKASH_THE_BLOODCHILLER, "advice4") { _, d, _ ->
            val pages = Smuggler.pages(Smuggler.advice(d)!!)
            assertEquals(Smuggler.advice(d), pages.joinToString(" "))
            assertTrue(pages.all { it.length <= 4 * 54 })
        }
    }
}
