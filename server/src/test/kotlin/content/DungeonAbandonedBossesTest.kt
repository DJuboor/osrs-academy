package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * The Abandoned bosses' own mechanics (AbandonedBosses.kt), each on a floor-33 boss room with the party in it, the boss
 * unaggressive and still so its specials keep out of each test's way.
 */
class DungeonAbandonedBossesTest {
    companion object {
        init {
            TestUtils.preTestSetup(); DungeonListeners().defineListeners(); AbandonedBossListeners().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen()) // the geomancer's hold (the class scan registers them)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
    }

    private fun withBoss(boss: Boss, tag: String, level: Int = 1, mates: Int = 0, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(33, it) == boss }
        val p = TestUtils.getMockPlayer("dgab-$tag")
        val others = (1..mates).map { TestUtils.getMockPlayer("dgab-$tag-$it").also { q -> q.inventory.clear(); q.equipment.clear(); q.properties.isRetaliating = false } }
        try {
            p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
            if (level > 1) {
                listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.PRAYER).forEach { p.skills.setStaticLevel(it, level); p.skills.setLevel(it, level) }
                p.skills.updateCombatLevel()
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, 1 + mates), listOf(p) + others, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val npc = d.bossMonster!!
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            for (q in d.players) q.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
            TestUtils.advanceTicks(1, false)
            npc.properties.combatPulse.stop()
            assertEquals(boss, d.boss)
            body(p, d, npc.fight!!)
        } finally { (others + p).forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    @Test fun the_skeletal_horde_ends_when_every_tunnel_is_blocked_on_call_and_the_skinweaver_is_told() = withBoss(Boss.DIVINE_SKINWEAVER, "horde") { p, d, f ->
        val h = f as SkeletalHorde
        fun fell(n: Int) { repeat(n) { assertNotNull(h.spawnSkeleton(), "a skeleton out of a tunnel") }; h.skeletons.toList().takeLast(n).forEach { it.clear() }; TestUtils.advanceTicks(1, false) }
        fun walls() = (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> d.map.roomBase(h.npc.room).let { b -> (49289..49291).firstNotNullOfOrNull { core.game.world.map.RegionManager.getObject(b.x + x, b.y + y, 0, Dg.loc(it, d.theme)) } } } }
        assertEquals(SkeletalHorde.TUNNEL_COUNT, h.tunnels().size, "the room's five tunnels")
        assertTrue(h.npc.skills.lifepoints > 0, "she ticks")
        assertTrue(Smuggler.advice(d)!!.startsWith("There is a room full of tunnels with skeletons pouring in."))
        // blocking before she calls for it shocks, through prayer
        val lp = p.skills.lifepoints
        h.block(p, h.tunnels().first())
        assertEquals(lp - p.skills.maximumLifepoints / 4, p.skills.lifepoints, "a quarter of one's life points")
        assertEquals(0, h.blocked)
        h.talk(p)
        assertFalse(d.cleared, "the horde is not beaten yet")
        repeat(SkeletalHorde.TUNNEL_COUNT) { n ->
            fell(2)
            assertFalse(h.callForBlock, "two are not enough")
            fell(1)
            assertTrue(h.callForBlock, "she calls after three skeletons")
            fell(3)
            val t = h.tunnels().random()
            val kind = SkeletalHorde.TUNNELS.first { Dg.loc(it, d.theme) == t.id }
            h.block(p, t)
            assertEquals(n + 1, h.blocked)
            assertEquals(n + 1, walls().size, "its wall stands whole")
            assertEquals(Dg.loc(kind + 3, d.theme), core.game.world.map.RegionManager.getObject(t.location.x, t.location.y, 0, Dg.loc(kind + 3, d.theme))?.id, "its own wall")
            assertFalse(h.callForBlock, "a call is good for one, and those killed during it do not count")
            assertEquals(0, h.killed)
        }
        assertTrue(h.tunnels().isEmpty())
        h.talk(p)
        assertEquals(h.skeletons.none { it.isActive }, d.cleared, "not while one stands")
        h.skeletons.toList().forEach { it.clear() }
        TestUtils.advanceTicks(1, false)
        h.talk(p)
        assertTrue(d.cleared, "told, she opens the ladder")
    }

    /** A whole fight: whoever stands on her platform is attacked, and every sixteenth tick a skeleton is struck dead, until all is done. */
    @Test fun the_skeletal_horde_fought_through() = withBoss(Boss.DIVINE_SKINWEAVER, "horde-fight", 80) { p, d, f ->
        val h = f as SkeletalHorde
        d.settings.let { assertEquals(1, it.difficulty) }
        val seen = LinkedHashMap<DungeonMonster, Int>()
        val swings = HashMap<DungeonMonster, ArrayList<Int>>()
        var most = 0; var calls = 0; var called = false; var kills = 0; var ticks = 0; var hurt = 0; var lost = 0
        val before = d.killed
        val nextAttack = core.game.node.entity.combat.CombatPulse::class.java.getDeclaredField("nextAttack").also { it.isAccessible = true }
        while (!h.done && ticks < 1500) {
            ticks++
            p.skills.lifepoints = 99
            TestUtils.advanceTicks(1, false)
            if (p.skills.lifepoints < 99) { hurt++; lost += 99 - p.skills.lifepoints }
            val alive = h.skeletons.filter { it.isActive }
            most = maxOf(most, alive.size)
            alive.forEach { s ->
                if (seen.putIfAbsent(s, ticks) == null) {
                    assertEquals(maxOf(1, s.skills.maximumLifepoints / 2), s.skills.lifepoints, "half its life points")
                    assertTrue(s.definition.combatLevel in 1..d.monsterLevel * 3 / 2, "level ${s.definition.combatLevel} of ${d.monsterLevel}")
                    val style = CombatStyle.values()[SkeletalHorde.STYLES.indexOfFirst { r -> r.any { Dg.npc(it) == s.id } }]
                    val first = SkeletalHorde.STYLES.flatten().first { Dg.npc(it) == s.id }
                    val hit = style.swingHandler.calculateHit(s, p, 1.0)
                    assertTrue(hit - SkeletalHorde.maxHit(first, s.definition.combatLevel) - (if (style == CombatStyle.MAGIC) 1 else 0) in 0..1, "$style ${s.definition.combatLevel} hits $hit")
                }
                nextAttack.getInt(s.properties.combatPulse).let { at -> swings.getOrPut(s) { ArrayList() }.let { l -> if (s.properties.combatPulse.getVictim() == p && l.lastOrNull() != at) l += at } }
            }
            if (h.callForBlock && !called) calls++
            called = h.callForBlock
            if (h.callForBlock && ticks % 7 == 0) h.tunnels().firstOrNull()?.let { h.block(p, it) }
            if (ticks % 16 == 0) alive.firstOrNull { it.skills.lifepoints > 0 }?.let { it.impactHandler.manualHit(p, 9999, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL); kills++ }
        }
        val spawns = seen.values.toList()
        val gaps = swings.values.flatMap { it.zipWithNext { a, b -> b - a } }.groupingBy { it }.eachCount()
        println("horde: monsters' level ${d.monsterLevel}, $ticks ticks, ${seen.size} skeletons of ${seen.keys.map { it.definition.combatLevel }.sorted()}, most at once $most, $calls calls, $kills kills, hurt in $hurt ticks for $lost, swings by style ${swings.entries.groupBy { it.key.properties.combatPulse.style }.mapValues { e -> e.value.sumOf { it.value.size - 1 } }}, swing gaps $gaps")
        swings.forEach { (s, l) -> l.zipWithNext { a, b -> b - a }.drop(1).forEach { assertTrue(it >= s.properties.attackSpeed, "${s.id} swings after $it, not ${s.properties.attackSpeed}") } }
        assertTrue(h.done, "beaten")
        assertEquals(SkeletalHorde.TUNNEL_COUNT, calls)
        assertTrue(kills >= 15)
        assertTrue(most <= SkeletalHorde.MOST, "five at most")
        assertTrue(spawns.zipWithNext { a, b -> b - a }.all { it >= SkeletalHorde.SPAWN_TICKS }, "$spawns")
        assertTrue(hurt > 0, "they attack whoever is on the platform")
        for (style in listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC)) if (seen.keys.count { it.properties.combatPulse.style == style } >= 3)
            assertTrue(swings.any { (s, l) -> s.properties.combatPulse.style == style && l.size > 1 }, "the $style ones attack too")
        assertEquals(before, d.killed, "no end to them: they count for nothing")
        val drops = core.game.node.item.GroundItemManager.getItems().filter { d.map.roomAt(it.location) == h.npc.room }
        assertTrue(drops.isEmpty(), "they drop nothing: $drops")
        h.talk(p)
        assertTrue(d.cleared)
    }

    @Test fun the_hordes_highest_hits_are_the_wikis() {
        fun top(ids: IntRange) = ids.map { core.cache.def.impl.NPCDefinition.forId(Dg.npc(it)).combatLevel to it }.sortedBy { it.first }.let { l -> listOf(l.first(), l.last()).map { (level, id) -> SkeletalHorde.maxHit(id, level) } }
        assertEquals(listOf(listOf(2, 40), listOf(2, 23), listOf(4, 30)), SkeletalHorde.STYLES.map { top(it) })
    }

    /** 601's own shot of the skeletal mages, as the wiki's picture of 2013 shows it. */
    @Test fun the_hordes_mages_cast_the_purple_flame() = withBoss(Boss.DIVINE_SKINWEAVER, "horde-flame", 80) { p, _, f ->
        assertEquals(34534, core.cache.def.impl.GraphicDefinition.forId(1651).defaultModel and 0xffff)
        val h = f as SkeletalHorde
        val mage = generateSequence { h.skeletons.toList().forEach { it.clear() }; h.spawnSkeleton() }.first { it.properties.combatPulse.style == CombatStyle.MAGIC }
        val state = core.game.node.entity.combat.BattleState(mage, p)
        assertTrue(CombatStyle.MAGIC.swingHandler.swing(mage, p, state) > 0, "it casts")
        val shot = core.game.node.entity.combat.spell.CombatSpell::class.java.getDeclaredField("projectile").also { it.isAccessible = true }.get(state.spell) as core.game.node.entity.impl.Projectile
        assertEquals(1651, shot.projectileId)
        assertTrue(mage.properties.combatPulse.style == CombatStyle.MAGIC && mage.properties.autocastSpell === state.spell)
        state.spell.visualize(mage, p) // as a swing does
    }

    /** The wiki, June 2012: no shadow silk hood hides one from them, as it does from the skeletons of other rooms. */
    @Test fun the_horde_sees_through_the_shadow_silk_hood() = withBoss(Boss.DIVINE_SKINWEAVER, "horde-hood", 80) { p, _, f ->
        val hood = (0 until 24_000).first { core.cache.def.impl.ItemDefinition.forId(it)?.let { d -> d.name.equals("Shadow silk hood", true) && d.isUnnoted } == true }
        p.equipment.replace(core.game.node.item.Item(hood), 0)
        val h = f as SkeletalHorde
        val s = generateSequence { h.skeletons.toList().forEach { it.clear() }; h.spawnSkeleton() }.first { it.properties.combatPulse.style != CombatStyle.MAGIC } // a mage sees the wearer in any room
        assertTrue(SlayerUniques.hidden(s, p), "it would hide from any other")
        assertTrue(s.canSelectTarget(p))
        s.seesHidden = false
        assertFalse(s.canSelectTarget(p))
    }

    @Test fun unbothered_the_horde_stands_at_five_and_never_calls() = withBoss(Boss.DIVINE_SKINWEAVER, "horde-idle", 80) { p, d, f ->
        val h = f as SkeletalHorde
        val ids = HashSet<Int>()
        val attacked = HashSet<DungeonMonster>()
        val full = HashSet<DungeonMonster>()
        repeat(600) {
            p.skills.lifepoints = 99
            TestUtils.advanceTicks(1, false)
            assertTrue(h.skeletons.size <= SkeletalHorde.MOST)
            h.skeletons.forEach { s ->
                ids += s.id
                if (s.properties.combatPulse.getVictim() == p) attacked += s
                if (s.skills.lifepoints * 2 > s.skills.maximumLifepoints + 1) full += s
            }
        }
        println("horde idle: ${h.skeletons.map { "${it.definition.combatLevel}/${it.properties.combatPulse.style}/${it.properties.attackSpeed} at ${it.location.x - d.map.roomBase(h.npc.room).x},${it.location.y - d.map.roomBase(h.npc.room).y}" }}, ${attacked.size} attacked")
        assertEquals(SkeletalHorde.MOST, h.skeletons.size)
        assertFalse(h.callForBlock)
        assertTrue(full.isEmpty(), "their life points stay at half")
        assertTrue(attacked.size >= 3, "most find who stands on the platform")
        // left alone, they wait
        p.properties.teleportLocation = d.map.tile(d.layout.start, 7, 7)
        TestUtils.advanceTicks(30, false)
        assertEquals(SkeletalHorde.MOST, h.skeletons.count { it.isActive })
    }

    @Test fun the_skinweaver_heals_more_the_longer_one_stands_on_her_platform() = withBoss(Boss.DIVINE_SKINWEAVER, "horde-heal") { p, d, f ->
        val h = f as SkeletalHorde
        /** The heals of [ticks] ticks at room tile ([dx], [dy]) from her, by tick. */
        fun heals(to: Location, ticks: Int): List<Pair<Int, Int>> {
            p.properties.teleportLocation = to
            TestUtils.advanceTicks(1, false)
            val l = ArrayList<Pair<Int, Int>>()
            repeat(ticks) {
                h.skeletons.toList().forEach { it.clear() }
                p.skills.lifepoints = 50
                TestUtils.advanceTicks(1, false)
                if (p.skills.lifepoints > 50) l += it to p.skills.lifepoints - 50
            }
            return l
        }
        val b = d.map.roomBase(h.npc.room)
        val tiles = (1..14).flatMap { x -> (1..14).map { y -> b.transform(x, y, 0) } }.filter { !core.game.world.map.RegionManager.isClipped(it) }
        val far = tiles.maxByOrNull { it.getDistance(h.npc.location) }!!
        val edge = tiles.filter { Bosses.gap(h.npc, it) == 3 }.random()
        assertTrue(heals(far, 12).isEmpty(), "not off her platform")
        val on = heals(edge, 26)
        println("horde heals $on")
        assertEquals(listOf(8, 17, 25, 34, 34), on.map { it.second }.take(5), "more each time, to 35%")
        assertTrue(on.zipWithNext { x, y -> y.first - x.first }.all { it == 4 }, "every four ticks: $on")
        assertTrue(heals(far, 6).isEmpty())
        assertEquals(8, heals(edge, 6).first().second, "from the start again once one has stepped off")
        assertTrue(heals(h.npc.location, 12).isEmpty(), "nobody on her own tile")
    }

    /** Beside [g], whom he can reach with his staff. */
    private fun beside(g: Geomancer, p: Player) {
        p.properties.teleportLocation = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).map { (x, y) -> g.npc.location.transform(x, y, 0) }
            .first { !Bosses.blocked(it) && g.dungeon.map.roomAt(it) == g.npc.room }
        TestUtils.advanceTicks(1, false)
    }

    /** Off from [g], within his sight. */
    private fun afar(g: Geomancer, p: Player) {
        p.properties.teleportLocation = (2..13).flatMap { x -> (2..13).map { y -> g.dungeon.map.roomBase(g.npc.room).transform(x, y, 0) } }
            .filter { !Bosses.blocked(it) && it.getDistance(g.npc.location) in 4.0..6.0 }.random()
        TestUtils.advanceTicks(1, false)
    }

    /** His fight left to itself for [ticks]: each spell's count, and how often he teleported. */
    private fun geomancerFight(g: Geomancer, p: Player, ticks: Int, near: Boolean): Pair<Map<Geomancer.Spell, Int>, Int> {
        g.cast.clear(); g.npc.attack(p)
        var hops = 0
        repeat(ticks) {
            g.dungeon.players.forEach { it.skills.lifepoints = 5000 }
            g.npc.skills.lifepoints = g.npc.skills.maximumLifepoints
            val at = g.npc.location; val staff = g.cast[Geomancer.Spell.STAFF]
            TestUtils.advanceTicks(1, false)
            if (g.cast[Geomancer.Spell.STAFF] != staff) assertTrue(Bosses.gap(g.npc, p.location) <= 1, "his staff reaches one tile")
            if (at.getDistance(g.npc.location) > 2) hops++
            // the player keeps near him or off from him, but for the moment he takes to teleport
            if (g.npc.properties.combatPulse.getNextAttack() - core.api.getWorldTicks() <= 2 && !core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p))
                if (near != Bosses.gap(g.npc, p.location) <= 1) if (near) beside(g, p) else afar(g, p)
        }
        assertEquals(p, g.target(), "he fights on")
        return g.cast.toMap() to hops
    }

    @Test fun the_geomancer_casts_each_of_his_spells_in_a_long_fight() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geofight") { p, _, f ->
        val g = f as Geomancer
        p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.setStaticLevel(Skills.MAGIC, 1)
        assertEquals(5, g.npc.properties.attackSpeed)
        val (near, hops) = geomancerFight(g, p, 1200, true)
        println("geomancer: level ${g.npc.definition.combatLevel}, most ${g.most}, beside him $near, $hops teleports")
        for (s in Geomancer.Spell.values()) assertTrue((near[s] ?: 0) > 0, "$s in $near")
        assertTrue(near.values.sum() in 200..241, "one every five ticks, a tick later after a teleport: $near")
        assertTrue(hops in 1..near.getValue(Geomancer.Spell.ENTANGLE), "he teleports after an entangle that took, and only then")
        val (far, _) = geomancerFight(g, p, 1200, false)
        println("geomancer: from afar $far")
        for (s in listOf(Geomancer.Spell.EARTH, Geomancer.Spell.ENTANGLE, Geomancer.Spell.PRAYER, Geomancer.Spell.CURSE)) assertTrue((far[s] ?: 0) > 0, "$s in $far")
        assertTrue((far[Geomancer.Spell.STAFF] ?: 0) < far.getValue(Geomancer.Spell.EARTH) / 3, "his staff only once he has teleported beside: $far")
    }

    @Test fun who_dies_held_by_the_geomancer_walks_and_prays_again_at_once() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geodead", 99) { p, d, f ->
        val g = f as Geomancer
        beside(g, p)
        g.entangle(p, true); g.noPrayer[p] = core.api.getWorldTicks() + Geomancer.NO_PRAYER
        core.api.impact(p, p.skills.lifepoints)
        while (p.location != d.home) TestUtils.advanceTicks(1, false)
        TestUtils.advanceTicks(2, false)
        assertTrue(p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.THICK_SKIN))
        core.api.forceWalk(p, d.home.transform(3, 0, 0), "")
        TestUtils.advanceTicks(4, false)
        assertEquals(d.home.transform(3, 0, 0), p.location); assertTrue(p.prayer.active.isNotEmpty())
    }

    @Test fun the_geomancer_teleports_once_his_entangle_has_taken_and_only_then() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geohop") { p, _, f ->
        val g = f as Geomancer; val npc = g.npc
        fun held() = core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p)
        beside(g, p)
        var at = npc.location
        g.entangle(p, false)
        assertFalse(held(), "one that misses holds nobody")
        TestUtils.advanceTicks(10, false)
        assertEquals(at, npc.location, "and he stays")
        g.entangle(p, true)
        assertTrue(held())
        TestUtils.advanceTicks(Geomancer.LANDS - 1, false)
        assertEquals(at, npc.location)
        TestUtils.advanceTicks(3, false)
        assertTrue(Bosses.gap(npc, p.location) >= 5, "far off from whoever he stood beside: ${Bosses.gap(npc, p.location)}")
        // the held cannot walk, and are told so
        val stood = p.location
        core.api.forceWalk(p, stood.transform(0, 2, 0), "")
        TestUtils.advanceTicks(Geomancer.HOLD - Geomancer.LANDS - 5, false)
        assertEquals(stood, p.location)
        assertTrue(held(), "for 20 ticks")
        TestUtils.advanceTicks(4, false)
        assertFalse(held())
        core.api.removeTimer(p, "frozen:immunity")
        assertTrue(Bosses.gap(npc, p.location) > 1)
        at = npc.location
        g.entangle(p, true)
        TestUtils.advanceTicks(Geomancer.LANDS + 2, false)
        assertNotEquals(at, npc.location)
        assertEquals(1, Bosses.gap(npc, p.location), "right beside whoever stood off")
    }

    @Test fun nothing_in_the_geomancer_s_room_hides_a_player_or_holds_him_up() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geohide") { p, d, f ->
        val g = f as Geomancer; val npc = g.npc
        val open = (1..14).flatMap { x -> (1..14).map { y -> d.map.roomBase(npc.room).transform(x, y, 0) } }.filter { !Bosses.beset(it) }
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        repeat(60) { // whatever he did last, he goes on from wherever each stands
            val (at, from) = open.shuffled().take(2)
            npc.properties.teleportLocation = from; p.properties.teleportLocation = at
            TestUtils.advanceTicks(1, false)
            g.cast.clear(); npc.attack(p)
            for (t in 1..12) { p.skills.lifepoints = 5000; if (g.cast.isEmpty()) TestUtils.advanceTicks(1, false) }
            assertTrue(g.cast.isNotEmpty(), "from $from at $at")
        }
    }

    @Test fun the_geomancer_s_ball_stops_prayer_for_25_ticks_and_heals_him_off_one_who_prayed() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geopray", mates = 2) { p, d, f ->
        val g = f as Geomancer; val npc = g.npc; val all = d.players.toList()
        assertEquals(3, g.party().size)
        val magic = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC
        for (q in all) { q.skills.setStaticLevel(Skills.PRAYER, 70); q.skills.prayerPoints = 50.0 }
        for (q in all.take(2)) assertTrue(q.prayer.toggle(magic))
        npc.skills.lifepoints = npc.skills.maximumLifepoints / 2
        val low = npc.skills.lifepoints
        g.prayerSpell(p) { true }
        TestUtils.advanceTicks(8, false)
        assertEquals(low + maxOf(1, npc.skills.maximumLifepoints / 20), npc.skills.lifepoints, "healed a twentieth, off one of the two")
        val points = maxOf(1, npc.definition.combatLevel / 20).toDouble()
        for (q in all.take(2)) assertEquals(50.0 - points, q.skills.prayerPoints, 0.9, "a few points")
        assertEquals(50.0, all[2].skills.prayerPoints, 0.01, "none from one who did not pray")
        for (q in all) { assertTrue(q in g.noPrayer); assertTrue(q.prayer.active.isEmpty()) }
        p.prayer.toggle(magic)
        TestUtils.advanceTicks(1, false)
        assertTrue(p.prayer.active.isEmpty(), "put out again")
        TestUtils.advanceTicks(Geomancer.NO_PRAYER, false)
        p.prayer.toggle(magic)
        TestUtils.advanceTicks(2, false)
        assertTrue(magic in p.prayer.active, "till it wears off")
        // one that misses does nothing
        g.prayerSpell(p) { false }
        TestUtils.advanceTicks(8, false)
        assertTrue(magic in p.prayer.active)
        // whoever leaves the floor leaves it behind
        g.prayerSpell(p) { true }; g.entangle(p, true)
        TestUtils.advanceTicks(8, false)
        g.left(p)
        assertFalse(p in g.noPrayer || core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(p))
    }

    @Test fun the_geomancer_s_curse_takes_five_in_a_hundred_at_most_and_prayer_stops_his_earth_blast() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geocurse", mates = 1) { p, d, f ->
        val g = f as Geomancer; val h = g.handler
        for (s in AbandonedBosses.COMBAT) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        g.curse(p, false)
        assertTrue(AbandonedBosses.COMBAT.all { p.skills.getLevel(it) == 99 })
        repeat(4) { g.curse(p, true) }
        assertTrue(AbandonedBosses.COMBAT.all { p.skills.getLevel(it) in 94..95 }, "each to 95% and no lower")
        val mate = d.players.first { it != p }
        val magic = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC
        for (s in AbandonedBosses.COMBAT) for (q in d.players) { q.skills.setStaticLevel(s, 1); q.skills.setLevel(s, 1) }
        fun blasts(): IntArray { // the most each was hurt by, over his earth blasts at [p]
            val most = IntArray(2)
            repeat(400) {
                g.cast.clear()
                d.players.forEach { q -> q.skills.lifepoints = 5000 }
                val state = BattleState(g.npc, p)
                h.swing(g.npc, p, state)
                if ((g.cast[Geomancer.Spell.EARTH] ?: 0) == 0) return@repeat
                h.adjustBattleState(g.npc, p, state); h.impact(g.npc, p, state)
                most[0] = maxOf(most[0], 5000 - p.skills.lifepoints); most[1] = maxOf(most[1], 5000 - mate.skills.lifepoints)
            }
            return most
        }
        val bare = blasts()
        println("geomancer: earth blasts of ${bare.toList()} at most, of ${g.most}")
        assertTrue(bare[0] in 1..g.most && bare[1] in 1..g.most, "one or all")
        for (q in d.players) { g.noPrayer.clear(); q.skills.setStaticLevel(Skills.PRAYER, 70); q.skills.prayerPoints = 70.0; assertTrue(q.prayer.toggle(magic)) }
        assertEquals(listOf(0, 0), blasts().toList(), "none through Protect from Magic")
    }

    @Test fun the_geomancer_s_numbers_are_the_wiki_s() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geonum") { p, d, f ->
        assertEquals(listOf(2, 14, 18, 26, 52), listOf(5, 103, 120, 164, 529).map { Geomancer.most(it) })
        val npcs = (10059..10072).map { core.game.node.entity.npc.NPC(Dg.npc(it), p.location).also { n -> n.init(); n.clear() } }
        val life = npcs.associate { it.definition.combatLevel to it.skills.maximumLifepoints }
        assertEquals(listOf(212, 225, 239, 343, 1350), listOf(85, 103, 120, 164, 529).map { life[it] })
        assertEquals(life.toSortedMap().values.toList(), life.values.sorted(), "more with each level")
        assertTrue(Smuggler.advice(d)!!.startsWith("The Hobgoblin Geomancer is a powerful hobgoblin."))
        assertEquals("Hobgoblin Geomancer", f.npc.name.trim())
    }

    /** A bulwark beast and a party of [party] in its room, nobody fighting yet. */
    private fun withBulwark(tag: String, party: Int, level: Int = 90, body: (List<Player>, Dungeon, BulwarkBeast) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(33, it) == Boss.BULWARK_BEAST }
        val ps = (1..party).map { TestUtils.getMockPlayer("dgab-$tag-$it") }
        try {
            ps.forEach {
                it.inventory.clear(); it.equipment.clear(); it.properties.isRetaliating = false
                it.skills.setStaticLevel(Skills.HITPOINTS, 99); it.skills.lifepoints = 5000
                it.setAttribute("allow_admin_aggression", true)
                listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.PRAYER).forEach { s -> it.skills.setStaticLevel(s, level) }
                it.skills.updateCombatLevel()
            }
            val d = Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val npc = d.bossMonster!!
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            assertTrue(ps.none { it in (npc.fight as BulwarkBeast).watching }, "no bar outside its room")
            ps.forEachIndexed { n, it -> it.properties.teleportLocation = d.map.tile(d.layout.boss, 3 + 4 * n, 2) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, npc.fight as BulwarkBeast)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    private fun wield(p: Player, name: String?) { p.equipment.clear(); name?.let { p.equipment.replace(Item(DungeonDrops.id(it)), 3) }; p.properties.updateDefenceAnimation() }
    private val nextAttack = core.game.node.entity.combat.CombatPulse::class.java.getDeclaredField("nextAttack").also { it.isAccessible = true }

    @Test fun the_bulwark_beast_s_armour_stops_a_player_s_blows_and_arrows_but_no_magic_until_a_pickaxe_breaks_it() = withBulwark("armour", 1) { ps, _, b ->
        val p = ps[0]; val npc = b.npc; val armoured = npc.id
        assertEquals(0, (armoured - Dg.npc(BulwarkBeast.FIRST)) % 2, "it comes armoured")
        assertTrue(p in b.watching, "its bar shows in its room")
        fun swing(style: CombatStyle, by: core.game.node.entity.Entity = p) = BattleState(by, npc).apply { this.style = style; estimatedHit = 30 }.also { b.hit(it) }.estimatedHit
        for (w in listOf(null, "Novite 2h sword", "Novite hatchet")) { wield(p, w); assertEquals(0, swing(CombatStyle.MELEE), "$w"); assertEquals(0, swing(CombatStyle.RANGE), "$w") }
        assertEquals(30, swing(CombatStyle.MAGIC), "magic goes through")
        assertEquals(30, swing(CombatStyle.MELEE, core.game.node.entity.npc.NPC(1)), "and what is no player's")
        assertEquals(BulwarkBeast.ARMOUR, b.armour, "none of it chips")
        // each tier's chips, up to its most
        for ((t, name) in listOf(0 to "Novite pickaxe", 9 to "Promethium pickaxe", 10 to "Primal pickaxe")) {
            wield(p, name)
            assertEquals(t, BulwarkBeast.pickaxe(p))
            val took = ArrayList<Int>()
            while (took.size < 400) {
                val before = b.armour
                if (before <= BulwarkBeast.chipMost(t)) { BulwarkBeast::class.java.getDeclaredField("armour").also { it.isAccessible = true }.setInt(b, BulwarkBeast.ARMOUR); continue }
                assertEquals(0, swing(CombatStyle.MELEE))
                took += before - b.armour
            }
            println("bulwark: $name chips ${took.minOrNull()} to ${took.maxOrNull()}, ${took.average()} on average")
            assertTrue(took.minOrNull()!! in 1..4 && took.maxOrNull()!! in 40 + 2 * t - 3..40 + 2 * t, "$name: ${took.maxOrNull()}")
        }
        wield(p, "Novite pickaxe")
        npc.skills.lifepoints -= 7
        val lp = npc.skills.lifepoints
        b.chip(b.armour - 1)
        assertEquals(armoured, npc.id); assertTrue(p in b.watching)
        swing(CombatStyle.MELEE)
        assertEquals(0, b.armour)
        assertEquals(armoured + 1, npc.id, "bare once the armour breaks")
        assertEquals(lp, npc.skills.lifepoints, "as hurt as it was")
        assertFalse(p in b.watching, "and the bar is gone")
        for (st in listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC)) assertEquals(30, swing(st), "bare, $st hurts")
    }

    /** A player beside it with a pickaxe, then far off: what it does, how often, and for how much. */
    @Test fun the_bulwark_beast_fought_through() { fought(1); fought(90) }

    private fun fought(level: Int) = withBulwark("fight$level", 1, level) { ps, _, b ->
        val p = ps[0]; val npc = b.npc
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        val kinds = listOf(13001 to "teeth", 13006 to "breath", 13004 to "lightning", 13007 to "rocks", 13003 to "trample")
        fun fight(ticks: Int, each: () -> Unit = {}): Pair<Map<String, Int>, IntArray> {
            val seen = LinkedHashMap<String, Int>(); val most = IntArray(1); val gaps = ArrayList<Int>()
            var last = nextAttack.getInt(npc.properties.combatPulse); var at = -1
            for (now in 1..ticks) {
                p.skills.lifepoints = 5000
                npc.skills.lifepoints = maxOf(npc.skills.lifepoints, 50)
                TestUtils.advanceTicks(1, false)
                each()
                most[0] = maxOf(most[0], 5000 - p.skills.lifepoints)
                val due = nextAttack.getInt(npc.properties.combatPulse)
                if (due != last) {
                    last = due
                    if (at >= 0) gaps += now - at
                    at = now
                    kinds.firstOrNull { Dg.seq(it.first) == npc.animator.animation?.id }?.let { seen.merge(it.second, 1, Int::plus) }
                }
            }
            println("bulwark: level ${npc.definition.combatLevel}, most ${b.most}; $seen in $ticks ticks, ticks between ${gaps.groupingBy { it }.eachCount()}, most in a tick ${most[0]}")
            assertTrue(gaps.count { it == 4 } >= gaps.size - 3, "every four ticks: $gaps")
            return seen to most
        }
        // beside it, with a pickaxe of its own wielding: the plates go, swing by swing
        assertTrue(Bosses.gap(npc, p.location) > 1)
        wield(p, "Novite pickaxe")
        npc.attack(p)
        var came = -1; var broke = -1; var n = 0; val armoured = npc.id
        val (near, hurt) = fight(2400) {
            n++
            if (came < 0 && Bosses.gap(npc, p.location) == 1) { came = n; p.attack(npc) }
            if (broke < 0 && npc.id == armoured + 1) { broke = n; p.properties.combatPulse.stop() }
        }
        println("bulwark: beside at $came, bare at $broke")
        assertTrue(came in 1..25, "it comes to you: $came")
        assertTrue(broke - came in 40..250, "some 24 swings of a novite pickaxe: $broke")
        val all = near.values.sum()
        assertTrue(all in 570..601, "$near")
        assertTrue(near.getValue("breath") in all * 52 / 100..all * 73 / 100, "$near")
        for (k in listOf("teeth", "lightning")) assertTrue(near.getValue(k) in all * 10 / 100..all * 22 / 100, "$k $near")
        assertTrue(near.getValue("rocks") in all * 3 / 100..all * 11 / 100, "$near")
        assertNull(near["trample"])
        assertTrue(hurt[0] in b.most * 3 / 4..b.most, "${hurt[0]} of ${b.most}")
        // each prayer stops its own: under all three (never so in play) only rocks hurt
        p.skills.setStaticLevel(Skills.PRAYER, 99)
        fun pray(vararg t: core.game.node.entity.player.link.prayer.PrayerType) { p.prayer.active.clear(); p.prayer.active.addAll(t) }
        pray(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)
        assertTrue(listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC).all { p.hasProtectionPrayer(it) })
        val points = p.skills.prayerPoints
        val (_, prayed) = fight(1200) { p.skills.prayerPoints = 99.0; pray(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC) }
        assertTrue(points > 0)
        assertTrue(prayed[0] in b.most / 3..b.most * 7 / 10, "rocks alone: ${prayed[0]} of ${b.most}")
        pray()
    }

    @Test fun the_bulwark_beast_s_lightning_jumps_once_to_each_and_drains_who_prays_against_it() = withBulwark("bolt", 3) { ps, d, b ->
        val (x, y, z) = ps; val npc = b.npc
        val magic = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC
        // in a row away from it: x, then y beside x, then z
        /** Who a bolt at [target] hurt, and when. */
        fun bolt(target: Player): Map<Player, Int> {
            val from = getTicks(); val at = LinkedHashMap<Player, Int>()
            ps.forEach { it.skills.lifepoints = 5000 }
            b.lightning(target)
            repeat(12) { TestUtils.advanceTicks(1, false); for (p in ps) if (p !in at && p.skills.lifepoints < 5000) at[p] = getTicks() - from }
            return at
        }
        /** One that missed nobody of [who]. */
        fun hurting(who: Int, target: Player) = generateSequence { bolt(target) }.take(200).first { it.size >= who }
        ps.forEach { it.skills.setStaticLevel(Skills.PRAYER, 99); it.skills.prayerPoints = 99.0; it.skills.setStaticLevel(Skills.DEFENCE, 1) }
        val at = hurting(3, x)
        println("bulwark: lightning at ${ps.map { it.location }} from ${npc.location} lands $at")
        assertEquals(listOf(x, y, z), at.keys.toList(), "the one it fights, then the nearest, then the next")
        assertEquals(listOf(1, 1), at.values.zipWithNext { a, c -> c - a }, "a tick a jump")
        assertEquals(listOf(99.0, 99.0, 99.0), ps.map { it.skills.prayerPoints }, "nobody prays")
        ps.forEach { it.prayer.active.add(magic) }
        repeat(5) { ps.forEach { it.skills.prayerPoints = 99.0; it.prayer.active.clear(); it.prayer.active.add(magic) }; bolt(y); ps.forEach { assertEquals(5000, it.skills.lifepoints, "prayer stops it") } }
        println("bulwark: prayer after a bolt at the middle one ${ps.map { it.skills.prayerPoints }}")
        assertTrue(y.skills.prayerPoints - x.skills.prayerPoints in 9.0..11.0 && y.skills.prayerPoints - z.skills.prayerPoints in 9.0..11.0, "drained where it jumped, not where it was aimed")
        ps.forEach { it.prayer.active.clear() }
        // nobody outside its room
        z.properties.teleportLocation = d.home
        TestUtils.advanceTicks(2, false)
        assertEquals(setOf(x, y), hurting(2, x).keys)
        repeat(10) { assertFalse(z in bolt(x)) }
        assertFalse(z in b.watching, "nor does its bar follow"); assertTrue(x in b.watching)
        d.leave(y, false)
        assertFalse(y in b.watching)
    }

    @Test fun the_bulwark_beast_s_rocks_fall_on_all_and_on_itself_and_its_breath_reaches_all() = withBulwark("rocks", 3) { ps, _, b ->
        val npc = b.npc
        npc.skills.setLifepoints(npc.skills.maximumLifepoints)
        val own = HashSet<Int>(); val theirs = HashSet<Int>()
        repeat(60) { n ->
            ps.forEach { it.skills.lifepoints = 5000; it.properties.teleportLocation = it.location.transform(if (n % 2 == 0) 1 else -1, 0, 0) } // nobody outruns them
            val lp = npc.skills.maximumLifepoints; npc.skills.lifepoints = lp
            val plates = b.armour
            b.rocks()
            TestUtils.advanceTicks(2, false)
            val took = lp - npc.skills.lifepoints
            own += took
            assertEquals((plates - 10 * took).coerceAtLeast(0), b.armour, "its plates lose as much")
            assertTrue(ps.all { it.skills.lifepoints == 5000 }, "still falling")
            TestUtils.advanceTicks(2, false)
            ps.forEach { val h = 5000 - it.skills.lifepoints; assertTrue(h in 1..b.most * 7 / 10, "$h"); theirs += h }
        }
        assertEquals(setOf(2, 3, 4, 5, 6), own)
        assertEquals(0, b.armour, "rocks alone can break them")
        assertTrue(theirs.size > b.most / 2)
        npc.skills.lifepoints = 1
        b.rocks(); TestUtils.advanceTicks(5, false)
        assertEquals(1, npc.skills.lifepoints, "it does not kill itself")
        npc.skills.lifepoints = npc.skills.maximumLifepoints
        ps.forEach { it.skills.setStaticLevel(Skills.DEFENCE, 1) }
        val hurt = HashMap<Player, Int>()
        repeat(60) { ps.forEach { it.skills.lifepoints = 5000 }; b.breath(); TestUtils.advanceTicks(5, false); ps.forEach { if (it.skills.lifepoints < 5000) hurt.merge(it, 1, Int::plus) } }
        println("bulwark: level ${npc.definition.combatLevel}, own $own, theirs ${theirs.sorted()}; of 60 breaths ${hurt.values} hurt")
        assertEquals(3, hurt.size); assertTrue(hurt.values.all { it > 10 })
        ps[0].prayer.active.add(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES)
        repeat(20) { ps[0].skills.prayerPoints = 1.0; ps[0].skills.lifepoints = 5000; b.breath(); TestUtils.advanceTicks(5, false); assertEquals(5000, ps[0].skills.lifepoints) }
    }

    @Test fun the_bulwark_beast_tramples_who_runs_under_it_not_whom_it_steps_over() = withBulwark("trample", 2) { ps, _, b ->
        val (p, q) = ps; val npc = b.npc
        p.prayer.active.addAll(listOf(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE))
        fun under(at: Player) { at.properties.teleportLocation = npc.location.transform(2, 2, 0); at.skills.lifepoints = 5000 }
        under(p); q.skills.lifepoints = 5000
        var hits = 0
        repeat(16) { val lp = p.skills.lifepoints; TestUtils.advanceTicks(1, false); if (p.skills.lifepoints < lp) { hits++; assertTrue(lp - p.skills.lifepoints in 1..b.most); assertEquals(Dg.seq(13003), npc.animator.animation?.id) }; if (p.location != npc.location.transform(2, 2, 0)) p.properties.teleportLocation = npc.location.transform(2, 2, 0) }
        assertEquals(4, hits, "once a swing, through prayer")
        assertEquals(5000, q.skills.lifepoints, "nobody beside it")
        // it steps over someone: not trampled till they come out and in again
        p.properties.teleportLocation = npc.location.transform(6, 0, 0)
        TestUtils.advanceTicks(5, false)
        val from = npc.location
        p.skills.lifepoints = 5000
        npc.properties.teleportLocation = from.transform(2, 0, 0)
        TestUtils.advanceTicks(8, false)
        assertTrue(p in OccultBosses.under(b), "${p.location} ${npc.location}")
        assertEquals(5000, p.skills.lifepoints, "stepped over")
        p.properties.teleportLocation = npc.location.transform(6, 0, 0); TestUtils.advanceTicks(2, false)
        under(p); TestUtils.advanceTicks(5, false)
        assertTrue(p.skills.lifepoints < 5000, "in again")
    }

    @Test fun the_bulwark_beast_tramples_in_an_attack_s_place_never_beside_it() = withBulwark("place", 1) { ps, _, b ->
        val p = ps[0]; val npc = b.npc
        p.skills.setStaticLevel(Skills.DEFENCE, 1)
        p.properties.isRetaliating = false // stays where they are
        fun tick() { p.skills.lifepoints = 5000; TestUtils.advanceTicks(1, false) }
        fun beside() { p.properties.teleportLocation = npc.location.transform(npc.size(), 0, 0); repeat(6) { tick() } } // near enough that it stands still
        fun due() = nextAttack.getInt(npc.properties.combatPulse)
        beside(); npc.attack(p)
        repeat(20) {
            // it has just attacked: whoever runs under it now is let be till its next attack is due
            var tries = 0; val was = due()
            while (due() == was && tries++ < 50) tick()
            assertTrue(tries < 50, "it attacks who is beside it")
            p.properties.teleportLocation = npc.location.transform(2, 2, 0)
            npc.animator.forceAnimation(core.game.world.update.flag.context.Animation(-1))
            val seen = (1..4).map { tick(); npc.animator.animation?.id?.takeIf { it >= 0 } }
            assertEquals(listOf(null, null, null, Dg.seq(13003)), seen)
            beside()
        }
    }

    /** Its target changes in a party, all three are hurt, and its numbers are the wiki's. */
    @Test fun the_bulwark_beast_turns_about_a_party_and_its_numbers_are_the_wiki_s() = withBulwark("party", 3) { ps, d, b ->
        val npc = b.npc
        npc.attack(ps[0])
        val targets = ArrayList<Player>(); val hurt = HashSet<Player>()
        repeat(900) {
            ps.forEach { it.skills.lifepoints = 5000 }; npc.skills.lifepoints = maxOf(npc.skills.lifepoints, 50)
            TestUtils.advanceTicks(1, false)
            b.target()?.let { if (targets.lastOrNull() != it) targets += it }
            hurt += ps.filter { it.skills.lifepoints < 5000 }
        }
        println("bulwark: turned ${targets.size - 1} times in 900 ticks")
        assertTrue(targets.size in 15..31, "every 30 to 60 ticks: ${targets.size}")
        assertEquals(ps.toSet(), hurt); assertEquals(ps.toSet(), targets.toSet())
        for ((level, most) in listOf(115 to 18, 129 to 20, 142 to 22, 153 to 24, 169 to 28)) assertEquals(most, BulwarkBeast.most(level))
        assertTrue((1..474).zipWithNext().all { (a, c) -> BulwarkBeast.most(a) <= BulwarkBeast.most(c) })
        val rows = (0 until 38).map { core.game.node.entity.npc.NPC(Dg.npc(BulwarkBeast.FIRST) + it).also { n -> n.location = d.home; n.initConfig() } }
        for ((level, lp) in listOf(19 to 28, 27 to 44, 52 to 94, 70 to 129, 92 to 173, 115 to 218, 129 to 251, 142 to 286, 153 to 314, 169 to 360))
            assertEquals(2, rows.count { it.definition.combatLevel == level && it.skills.maximumLifepoints == lp }, "level $level has $lp")
        assertTrue(rows.all { it.properties.deathAnimation.id == Dg.seq(13005) && it.properties.attackSpeed == 4 })
        val drops = (1..400).flatMap { DungeonDrops.boss("Bulwark beast", 129) }.map { core.api.itemDefinition(it.first).name.lowercase().substringAfterLast(' ') }.groupingBy { it }.eachCount()
        assertEquals(setOf("hatchet", "pickaxe"), drops.keys); assertTrue(drops.values.all { it in 140..260 }, "$drops")
        assertTrue(Smuggler.advice(d)!!.startsWith("The bulwark beast is a stalwart behemoth."))
        // the bar's fill: whole, half, a last pixel, none
        assertEquals(listOf(0, 72, 143, 144), listOf(500, 250, 1, 0).map { ArmourBar.gone(it, 500) })
        // and it dies with its bar down
        assertTrue(b.watching.isNotEmpty() || b.armour == 0)
        npc.impactHandler.manualHit(ps[0], 5000, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        TestUtils.advanceTicks(12, false)
        assertTrue(b.watching.isEmpty()); assertTrue(d.cleared)
    }

    private fun getTicks() = core.game.world.GameWorld.ticks

    /** A party of [party] before the unholy cursebearer that is Jagex's npc [row] of 17. */
    private fun withCurse(tag: String, party: Int, row: Int, body: (List<Player>, Dungeon, Cursebearer) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(33, it) == Boss.UNHOLY_CURSEBEARER }
        val ps = (1..party).map { TestUtils.getMockPlayer("dgab-$tag-$it") }
        try {
            ps.forEach {
                it.inventory.clear(); it.equipment.clear(); it.properties.isRetaliating = false
                it.skills.setStaticLevel(Skills.HITPOINTS, 99); it.skills.lifepoints = 5000
                it.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc(10111) + row, old.location, d, old.room, true)
            val c = Cursebearer(npc); npc.fight = c
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            ps.forEachIndexed { n, it -> it.properties.teleportLocation = d.map.tile(d.layout.boss, 5 + 2 * n, 3) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, c)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    /** How he attacks, tick by tick, told by his animation. */
    private fun watch(c: Cursebearer, ps: List<Player>, ticks: Int, each: (Int) -> Unit = {}): List<Triple<Int, Int, Player?>> {
        val kinds = mapOf(Dg.seq(13169) to 0, Dg.seq(13175) to 1, Dg.seq(13176) to 2)
        val out = ArrayList<Triple<Int, Int, Player?>>(); var last = nextAttack.getInt(c.npc.properties.combatPulse)
        repeat(ticks) { i ->
            ps.forEach { it.skills.lifepoints = 5000 }
            c.npc.skills.lifepoints = c.npc.skills.maximumLifepoints
            TestUtils.advanceTicks(1, false)
            val at = nextAttack.getInt(c.npc.properties.combatPulse)
            if (at != last && c.target() != null) { kinds[c.npc.animator.animation?.id]?.let { out += Triple(i, it, c.target()) } }
            last = at
            each(i)
        }
        return out
    }

    @Test fun the_cursebearer_attacks_at_jagex_s_rate_with_staff_and_skulls() {
        for ((row, gap, most) in listOf(Triple(0, 5, 3), Triple(5, 5, 16), Triple(6, 4, 19), Triple(13, 4, 37)))
            withCurse("rate$row", 1, row) { (p), d, c ->
                assertEquals(most, c.most)
                p.properties.teleportLocation = c.npc.location.transform(0, -1, 0); TestUtils.advanceTicks(2, false)
                c.npc.attack(p)
                var worst = 0
                val hits = watch(c, listOf(p), 700) { p.impactHandler.impactQueue.forEach { worst = maxOf(worst, it.amount) }; worst = maxOf(worst, 5000 - p.skills.lifepoints) }
                val gaps = hits.zipWithNext { a, b -> b.first - a.first }
                val kinds = (0..2).map { k -> hits.count { it.second == k } }
                println("cursebearer $row beside: ${hits.size} attacks, staff ${kinds[0]}, one ${kinds[1]}, all ${kinds[2]}, gaps ${gaps.groupingBy { it }.eachCount()}, worst tick $worst")
                assertTrue(gaps.all { it == gap }, "$gaps")
                assertTrue(kinds[0] in hits.size * 3 / 10..hits.size * 7 / 10 && kinds[1] > hits.size / 10 && kinds[2] > hits.size / 10, "$kinds")
                // from away, spells alone, and he keeps his place
                p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 3); TestUtils.advanceTicks(2, false)
                val stood = c.npc.location
                c.npc.attack(p)
                val far = watch(c, listOf(p), 300)
                assertTrue(far.none { it.second == 0 } && far.size >= 300 / gap - 3, "$far")
                assertEquals(stood, c.npc.location)
            }
    }

    /** Each attack is stopped by its own prayer; the rot by none, and what it does by its times. */
    @Test fun the_cursebearer_s_attacks_are_prayed_away_but_not_his_rot() = withCurse("pray", 1, 13) { (p), d, c ->
        val start = c.npc.location
        p.properties.teleportLocation = start.transform(0, -1, 0); TestUtils.advanceTicks(2, false)
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
        for (t in listOf(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC, core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)) {
            p.prayer.reset(); p.skills.prayerPoints = 99.0; p.prayer.toggle(t)
            assertTrue(p.prayer.get(t))
            c.rot.clear(); c.npc.attack(p)
            val lost = ArrayList<Int>(); var rots = 0; var was = 0
            var at = 0
            val seen = watch(c, listOf(p), 400) {
                p.skills.prayerPoints = 99.0
                val n = c.rot[p]?.times ?: 0
                val hurt = 5000 - p.skills.lifepoints
                if (n > was) { rots++; if (hurt > 0 && hurt < minOf(2 * n, p.skills.maximumLifepoints / 10)) fail<Unit>("rot $n hurt $hurt") }
                else if (hurt > 0) lost += hurt
                was = n; at = it
            }
            println("cursebearer under $t: ${seen.size} attacks, hurt ${lost.size} times, most ${lost.maxOrNull()}, rot $rots times")
            assertTrue(rots in 28..31, "$rots")
            assertTrue(lost.isNotEmpty(), "the other attack gets through")
        }
    }

    @Test fun the_cursebearer_s_rot_starts_with_the_fight_for_all_and_ends_at_the_door() = withCurse("rot", 3, 5) { ps, d, c ->
        val (p, q, r) = ps
        ps.forEach { for (s in AbandonedBosses.COMBAT) it.skills.setStaticLevel(s, 99); it.skills.setStaticLevel(Skills.PRAYER, 99) }
        TestUtils.advanceTicks(30, false)
        assertTrue(c.rot.isEmpty() && ps.all { it.skills.getLevel(Skills.ATTACK) == 99 }, "none before he fights")
        val away = d.map.tile(d.layout.start, 7, 7)
        r.properties.teleportLocation = away; TestUtils.advanceTicks(2, false)
        c.npc.attack(p)
        TestUtils.advanceTicks(1, false)
        val t0 = core.game.world.GameWorld.ticks
        assertEquals(setOf(p, q), c.rot.keys)
        // in, two hits' time, and out: nothing
        r.properties.teleportLocation = d.map.tile(d.layout.boss, 10, 3); TestUtils.advanceTicks(9, false)
        assertTrue(r in c.rot)
        r.properties.teleportLocation = away; TestUtils.advanceTicks(2, false)
        assertFalse(r in c.rot); assertTrue(AbandonedBosses.COMBAT.all { r.skills.getLevel(it) == 99 })
        val at = ArrayList<Int>(); var was = 0; val hurts = ArrayList<Int>(); val drains = HashSet<Int>()
        val lv = AbandonedBosses.COMBAT.associateWith { q.skills.getLevel(it) }.toMutableMap()
        // q stands apart from what the others are dealt: his attacks are prayed away
        q.skills.prayerPoints = 99.0; q.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)
        repeat(200) {
            ps.forEach { it.skills.lifepoints = 5000; it.skills.prayerPoints = 99.0 }
            TestUtils.advanceTicks(1, false)
            val n = c.rot[q]!!.times
            if (n > was) {
                at += core.game.world.GameWorld.ticks - t0; hurts += 5000 - q.skills.lifepoints
                for (s in AbandonedBosses.COMBAT) { val now = q.skills.getLevel(s); drains += lv[s]!! - now; lv[s] = now }
            }
            was = n
        }
        println("cursebearer's rot at $at, hurt $hurts, drains $drains")
        assertTrue(at.first() in 12..13 && at.zipWithNext { a, b -> b - a }.all { it == Cursebearer.EVERY }, "$at")
        assertEquals(hurts.indices.map { minOf(2 * (it + 1), 9) }, hurts)
        assertTrue(drains.all { it in 1..c.drain } && 1 in drains && c.drain in drains, "$drains")
        assertTrue(q.skills.getLevel(Skills.PRAYER) == 99, "prayer is left alone")
        // to nothing, never below
        repeat(60) { c.rotOn(q) }
        assertTrue(AbandonedBosses.COMBAT.all { q.skills.getLevel(it) == 0 })
        // the rot makes nobody fight back
        q.properties.isRetaliating = true; q.properties.combatPulse.stop(); c.npc.properties.combatPulse.stop(); c.npc.isAggressive = false
        c.rotOn(q); TestUtils.advanceTicks(1, false)
        assertNull(q.properties.combatPulse.getVictim())
    }

    @Test fun the_unholy_fonts_give_the_stats_back_once_the_rot_has_worked_and_heal_him() = withCurse("font", 1, 5) { (p), d, c ->
        val npc = c.npc
        val base = d.map.roomBase(npc.room)
        assertEquals(2, (0 until 16).sumOf { x -> (0 until 16).count { y -> core.game.world.map.RegionManager.getObject(base.x + x, base.y + y, 0, Dg.loc(Cursebearer.FONT, d.theme)) != null } }, "the room's two fonts")
        for (s in AbandonedBosses.COMBAT) p.skills.setStaticLevel(s, 99)
        npc.skills.lifepoints = 100
        c.font(p); assertEquals(100, npc.skills.lifepoints)
        repeat(5) { c.rotOn(p); c.font(p); assertTrue(p.skills.getLevel(Skills.ATTACK) < 99); assertEquals(100, npc.skills.lifepoints, "not yet") }
        c.rotOn(p)
        p.skills.setLevel(Skills.STRENGTH, 110)
        c.font(p)
        assertEquals(listOf(99, 99, 110, 99, 99), AbandonedBosses.COMBAT.map { p.skills.getLevel(it) })
        assertEquals(100 + 248 / 8, npc.skills.lifepoints, "an eighth")
        c.font(p); assertEquals(131, npc.skills.lifepoints, "not twice")
        // eased, not ended: it starts small again
        p.skills.lifepoints = 99; c.rotOn(p); assertEquals(97, p.skills.lifepoints)
        repeat(5) { c.rotOn(p) }; c.font(p); assertEquals(162, npc.skills.lifepoints, "and again after six more")
        npc.skills.lifepoints = 240; repeat(6) { c.rotOn(p) }; c.font(p); assertEquals(248, npc.skills.lifepoints)
    }

    @Test fun the_cursebearer_goes_for_mages_first_and_his_numbers_are_the_wiki_s() = withCurse("party", 3, 5) { ps, d, c ->
        val npc = c.npc
        ps[1].properties.autocastSpell = content.skill.magic.IbanBlast()
        npc.attack(ps[0])
        val hurt = HashSet<Player>()
        val hits = watch(c, ps, 900) { hurt += ps.filter { it.skills.lifepoints < 5000 } }
        val on = ps.map { p -> hits.count { it.third == p } }
        val runs = hits.map { it.third }.fold(ArrayList<Pair<Player?, Int>>()) { l, p -> if (l.lastOrNull()?.first == p) l[l.size - 1] = p to l.last().second + 1 else l += p to 1; l }
        println("cursebearer's party: attacks on melee, mage, melee $on, in turns ${runs.map { ps.indexOf(it.first) to it.second }}")
        assertTrue(hits.zipWithNext { a, b -> b.first - a.first }.all { it == 5 }, "turning costs no time")
        assertTrue(on[1] > on[0] + on[2] && on[0] + on[2] > 0, "$on")
        assertEquals(ps.toSet(), hurt)
        for ((level, most) in listOf(115 to 16, 279 to 35, 366 to 37, 401 to 37)) assertEquals(most, Cursebearer.most(level))
        assertTrue((1..475).zipWithNext().all { (a, b) -> Cursebearer.most(a) <= Cursebearer.most(b) })
        val rows = (0..16).map { core.game.node.entity.npc.NPC(Dg.npc(10111) + it).also { n -> n.location = d.home; n.initConfig() } }
        assertEquals(listOf(5, 5, 5, 5, 5, 5, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4), rows.map { it.properties.attackSpeed })
        for ((level, lp) in listOf(92 to 211, 115 to 248, 279 to 717, 366 to 1046, 401 to 1185))
            assertEquals(lp, rows.single { it.definition.combatLevel == level }.skills.maximumLifepoints, "level $level")
        assertTrue(rows.zipWithNext().all { (a, b) -> a.skills.maximumLifepoints < b.skills.maximumLifepoints })
        // his own sounds: the staff's and the spells' in their animations, his block's and his fall's sent
        for (a in listOf(13169, 13175, 13176)) assertTrue(MonsterSounds.voiced(core.game.world.update.flag.context.Animation(Dg.seq(a))), "$a")
        assertEquals(8966, npc.getAudio(1)?.id); assertEquals(8965, npc.getAudio(2)?.id)
        for (s in listOf(8961, 8965, 8966)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(s, 0), "sound $s")
        assertTrue(Smuggler.advice(d)!!.startsWith("The unholy cursebearer is a powerful user of magic."))
        npc.impactHandler.manualHit(ps[0], 5000, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        TestUtils.advanceTicks(12, false)
        assertTrue(d.cleared)
        val was = ps[0].skills.lifepoints; TestUtils.advanceTicks(30, false)
        assertTrue(ps[0].skills.lifepoints >= was, "the rot dies with him")
    }

    /** A party of [party] before the shadow-forger that is Jagex's npc [row] of 14, on tile [at] of his room, he still quiet. */
    private fun withForger(tag: String, party: Int, row: Int, at: Pair<Int, Int> = 7 to 2, body: (List<Player>, Dungeon, Ihlakhizan) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(33, it) == Boss.SHADOW_FORGER_IHLAKHIZAN }
        val ps = (0 until party).map { TestUtils.getMockPlayer("dgih-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0..6) p.skills.setStaticLevel(s, 99)
                p.skills.updateCombatLevel(); p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc(10143) + row, old.location, d, old.room, true)
            val f = Ihlakhizan(npc); npc.fight = f
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false
            ps.forEach { it.properties.teleportLocation = tile(d, at) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, f)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private fun tile(d: Dungeon, at: Pair<Int, Int>) = d.map.roomBase(d.layout.boss).transform(at.first, at.second, 0)

    /** His attacks in [ticks] ticks: the tick and which (0 sweep, 1 beam, 2 acid, 3 glow) of each; his party kept from dying. */
    private fun forge(f: Ihlakhizan, ps: List<Player>, ticks: Int, each: (Int) -> Unit = {}): List<Pair<Int, Int>> {
        val kinds = mapOf(Dg.seq(13029) to 0, Dg.seq(13025) to 1, Dg.seq(13019) to 2, Dg.seq(13030) to 3)
        val out = ArrayList<Pair<Int, Int>>(); var last = nextAttack.getInt(f.npc.properties.combatPulse)
        repeat(ticks) { i ->
            ps.forEach { it.skills.lifepoints = 5000; it.skills.prayerPoints = 99.0 }
            f.npc.skills.lifepoints = f.npc.skills.maximumLifepoints
            TestUtils.advanceTicks(1, false)
            val now = nextAttack.getInt(f.npc.properties.combatPulse)
            if (now != last && f.target() != null) out += i to kinds.getValue(f.npc.animator.animation.id)
            last = now
            each(i)
        }
        return out
    }

    /** Over his pit, the same whichever way the room is turned; and behind each pillar the places the wiki's players hid at. */
    @Test fun ihlakhizan_hangs_over_his_pit_and_every_pillar_hides_alike() {
        for (turns in 0..3) {
            val p = TestUtils.getMockPlayer("dgih-pit$turns")
            try {
                val d = (0L..10_000L).asSequence().filter { Dungeon.pickBoss(33, it) == Boss.SHADOW_FORGER_IHLAKHIZAN }
                    .map { Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, 1), listOf(p), it) }.first { it.plan.getValue(it.layout.boss).turns == turns }
                d.start(); TestUtils.advanceTicks(2, false); d.open(d.layout.boss)
                val f = d.bossMonster!!.fight as Ihlakhizan
                assertEquals(tile(d, 6 to 6), f.npc.location, "turned $turns")
                assertEquals(setOf(5 to 5, 5 to 10, 10 to 5, 10 to 10).map { tile(d, it) }.toSet(), f.pillars)
                for (x in 6..9) for (y in 6..9) assertTrue(Bosses.blocked(tile(d, x to y)), "nobody stands under him")
                for (i in 6..9) for (l in listOf(5 to i, 10 to i, i to 5, i to 10)) { assertFalse(Bosses.blocked(tile(d, l)), "the rim $l"); assertFalse(f.hidden(tile(d, l)), "seen on the rim $l") }
                // from the south-west pillar: the tile behind it, the one two south and one west (and its mirror), the corner
                for ((x, y) in listOf(4 to 4, 4 to 3, 3 to 4, 2 to 2)) for ((a, b) in listOf(x to y, 15 - x to y, x to 15 - y, 15 - x to 15 - y))
                    assertTrue(f.hidden(tile(d, a to b)), "behind a pillar at $a, $b")
                for (l in listOf(4 to 6, 3 to 7, 7 to 2, 8 to 13)) assertFalse(f.hidden(tile(d, l)), "in sight at $l")
            } finally { Dungeon.of(p)?.leave(p, false); p.close() }
        }
    }

    @Test fun ihlakhizan_attacks_every_three_ticks_and_glows_every_half_minute() {
        for ((row, most) in listOf(0 to 11, 2 to 16, 11 to 53)) withForger("rate$row", 1, row, 7 to 5) { (p), d, f ->
            assertEquals(most, f.most)
            f.npc.attack(p)
            var worst = 0; var flashed = 0
            val hits = forge(f, listOf(p), 1200) { val lost = 5000 - p.skills.lifepoints; if (lost > 0) { if (p.skills.getLevel(Skills.STRENGTH) == 99) worst = maxOf(worst, lost) else { flashed++; for (s in 0..6) p.skills.setLevel(s, 99) } } }
            val n = (0..3).map { k -> hits.count { it.second == k } }
            val after = hits.zipWithNext().groupBy({ it.first.second == 3 }, { it.second.first - it.first.first })
            val glows = hits.filter { it.second == 3 }.map { it.first }.zipWithNext { a, b -> b - a }
            println("ihlakhizan $row beside: ${hits.size} attacks, sweep, beam, acid, glow $n, gaps ${after.mapValues { it.value.groupingBy { g -> g }.eachCount() }}, between glows $glows, flashed $flashed, worst tick else $worst")
            assertTrue(after.getValue(false).all { it == 3 } && after.getValue(true).all { it == 6 }, "$after")
            assertTrue(n[3] in 18..30 && glows.all { it in 40..66 }, "$n $glows")
            assertTrue(n[0] in hits.size * 28 / 100..hits.size * 52 / 100 && n[1] > hits.size / 8 && n[2] > hits.size / 6, "$n")
            assertTrue(flashed >= n[3] - 1, "each glow ends in a flash: $flashed of ${n[3]}")
            // from away: no sweep, the acid most of all
            p.properties.teleportLocation = tile(d, 7 to 2); TestUtils.advanceTicks(2, false); f.npc.attack(p)
            val far = forge(f, listOf(p), 600) { for (s in 0..6) p.skills.setLevel(s, 99) }
            val m = (0..3).map { k -> far.count { it.second == k } }
            println("ihlakhizan $row away: $m")
            assertTrue(m[0] == 0 && m[2] > m[1] && m[1] > 0 && far.size > 170, "$m")
            assertEquals(tile(d, 6 to 6), f.npc.location)
        }
    }

    /** Protect from Melee stops the sweep whole; no prayer the beam; Protect from Missiles halves the acid. */
    @Test fun ihlakhizan_s_sweep_alone_is_stopped_by_prayer() = withForger("pray", 1, 11, 7 to 5) { (p), d, f ->
        fun lost(times: Int, wait: Int, act: () -> Unit): List<Int> = (1..times).map { p.skills.lifepoints = 5000; act(); TestUtils.advanceTicks(wait, false); 5000 - p.skills.lifepoints }
        fun pray(t: core.game.node.entity.player.link.prayer.PrayerType?) { p.prayer.reset(); p.skills.prayerPoints = 99.0; t?.let { p.prayer.toggle(it) } }
        val melee = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE
        val magic = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC
        val missiles = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES
        pray(null)
        val swept = lost(40, 2) { f.sweep() }
        assertTrue(swept.count { it > 0 } > 20 && swept.all { it <= f.most }, "$swept")
        pray(melee); assertTrue(p.hasProtectionPrayer(CombatStyle.MELEE))
        assertTrue(lost(40, 2) { f.sweep() }.all { it == 0 })
        for (l in listOf(7 to 5, 7 to 4)) { p.properties.teleportLocation = tile(d, l); pray(null); TestUtils.advanceTicks(1, false)
            assertEquals(l == 7 to 5, lost(40, 2) { f.sweep() }.any { it > 0 }, "only those beside him, at $l") }
        pray(magic)
        val beams = lost(40, 5) { f.beam(p) }
        assertTrue(beams.all { it in 1..f.most } && beams.maxOrNull()!! > f.most * 3 / 4, "$beams")
        val on = p.location
        pray(null)
        val bare = lost(200, 1) { f.land(listOf(on.transform(1, 1, 0))) }
        pray(missiles)
        val under = lost(200, 1) { f.land(listOf(on.transform(1, 1, 0))) }
        println("ihlakhizan's acid: ${bare.average()}, under Protect from Missiles ${under.average()}, beams ${beams.average()}")
        assertTrue(bare.maxOrNull()!! <= f.most && under.maxOrNull()!! <= f.most / 2 && bare.average() > f.most * 0.4 && under.average() in f.most * 0.18..f.most * 0.32)
        assertTrue(lost(20, 1) { f.land(listOf(on.transform(2, 0, 0))) }.all { it == 0 }, "two tiles off")
        assertTrue(lost(100, 1) { pray(null); f.land(listOf(on, on.transform(1, 0, 0))) }.maxOrNull()!! > f.most, "two blobs, two hits")
        // a whole volley on the open floor
        var hits = 0; var twice = 0
        repeat(300) { p.skills.lifepoints = 5000; val was = p.impactHandler.impactQueue.size; f.acid(); TestUtils.advanceTicks(1, false)
            var n = 0; repeat(2) { val b = p.skills.lifepoints; TestUtils.advanceTicks(1, false); if (p.skills.lifepoints < b) n++; if (b - p.skills.lifepoints > f.most) twice++ }; if (n > 0) hits++ }
        println("ihlakhizan's volleys: $hits of 300 hurt one on the floor, $twice of them past one blob's most")
        assertTrue(hits in 90..210 && twice > 0)
    }

    @Test fun ihlakhizan_s_flash_spares_only_those_behind_a_pillar() = withForger("flash", 4, 2) { ps, d, f ->
        val (open, behind, late, gone) = ps
        behind.properties.teleportLocation = tile(d, 4 to 3)
        late.properties.teleportLocation = tile(d, 4 to 6)
        TestUtils.advanceTicks(1, false)
        f.glow()
        TestUtils.advanceTicks(Ihlakhizan.FLASH_AFTER - 1, false)
        late.properties.teleportLocation = tile(d, 4 to 4) // a dash of two tiles, just in time
        TestUtils.advanceTicks(1, false)
        assertTrue(ps.all { it.skills.lifepoints == 99 && it.skills.getLevel(Skills.ATTACK) == 99 }, "not yet")
        gone.properties.teleportLocation = d.home // gone the tick he flashes: before the hurt lands
        TestUtils.advanceTicks(1, false)
        assertEquals(listOf(50, 99, 99, 50), ps.map { it.skills.getLevel(Skills.ATTACK) }, "stats go as he flashes")
        assertEquals(listOf(99, 99, 99, 99), ps.map { it.skills.lifepoints })
        TestUtils.advanceTicks(2, false)
        assertTrue(99 - open.skills.lifepoints in 74..85, "about four fifths: ${open.skills.lifepoints}")
        assertEquals(listOf(99, 99, 99), listOf(behind, late, gone).map { it.skills.lifepoints })
        for (s in AbandonedBosses.COMBAT) assertEquals(50, open.skills.getLevel(s), "stat $s")
        assertEquals(99, open.skills.prayerPoints.toInt(), "prayer is left alone")
        // again, from what is left
        open.skills.lifepoints = 99; behind.properties.teleportLocation = tile(d, 7 to 2)
        f.glow(); TestUtils.advanceTicks(7, false)
        assertEquals(25, open.skills.getLevel(Skills.MAGIC)); assertEquals(50, behind.skills.getLevel(Skills.MAGIC))
        // dead before it, he does not flash
        ps.forEach { it.skills.lifepoints = 99 }
        f.glow(); TestUtils.advanceTicks(1, false)
        f.npc.impactHandler.manualHit(open, 5000, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        TestUtils.advanceTicks(12, false)
        assertTrue(ps.all { it.skills.lifepoints >= 99 }); assertTrue(d.cleared)
    }

    @Test fun ihlakhizan_s_flash_does_not_wait_for_whoever_comes_back() = withForger("fled", 1, 2) { (p), d, f ->
        f.glow(); TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation = d.home; TestUtils.advanceTicks(Ihlakhizan.FLASH_AFTER + 10, false)
        p.properties.teleportLocation = tile(d, 7 to 2); TestUtils.advanceTicks(4, false)
        assertEquals(99, p.skills.getLevel(Skills.ATTACK)); assertEquals(99, p.skills.lifepoints)
    }

    /** Whoever stays behind a pillar is clawed every ten ticks, through prayer, but not while he glows; the rest of the party has him meanwhile. */
    @Test fun ihlakhizan_s_shadow_claws_those_who_hide_too_long() = withForger("shadow", 2, 2, 7 to 5) { (p, q), d, f ->
        q.properties.teleportLocation = tile(d, 4 to 3); TestUtils.advanceTicks(1, false)
        repeat(30) { TestUtils.advanceTicks(1, false) }
        assertEquals(99, q.skills.lifepoints, "nothing before the fight")
        // alone in the room but for the hider, he fights the one he sees
        f.npc.attack(q)
        val at = ArrayList<Int>(); val on = HashSet<Player?>(); var acid = 0
        q.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC)
        forge(f, listOf(p, q), 600) { i -> val lost = 5000 - q.skills.lifepoints
            if (i > 2) on += f.target()
            assertEquals(99, q.skills.getLevel(Skills.ATTACK), "hidden from every flash")
            if (lost > 0) { if (lost <= 9 && q.animator.graphics?.id == Dg.spot(2378)) at += i else acid++ } }
        println("ihlakhizan's shadow at $at, hit otherwise $acid times, fights ${on.map { if (it === p) "the one in sight" else "$it" }}")
        assertEquals(setOf<Player?>(p), on)
        assertTrue(at.size in 20..75, "$at")
        // both hidden: no attack at all, the shadow alone, every ten ticks
        p.properties.teleportLocation = tile(d, 11 to 11); TestUtils.advanceTicks(12, false)
        val times = ArrayList<Int>()
        val none = forge(f, listOf(p, q), 100) { i -> if (p.skills.lifepoints < 5000) { times += i; assertTrue(5000 - p.skills.lifepoints in 1..9) } }
        assertTrue(none.isEmpty(), "$none"); println("both hidden: clawed at $times")
        assertTrue(times.size in 9..10 && times.zipWithNext { a, b -> b - a }.all { it == Ihlakhizan.SHADOW_EVERY }, "$times")
        // none while he glows, and the ten ticks start again after it
        TestUtils.advanceTicks(8, false); f.glow(); val from = getTicks(); var clawed = -1
        for (i in 0 until 30) { p.graphics(core.game.world.update.flag.context.Graphics(-1)); TestUtils.advanceTicks(1, false); if (p.animator.graphics?.id == Dg.spot(2378)) { clawed = getTicks() - from; break } }
        assertTrue(clawed in Ihlakhizan.FLASH_AFTER + Ihlakhizan.SHADOW_EVERY..Ihlakhizan.FLASH_AFTER + Ihlakhizan.SHADOW_EVERY + 2, "$clawed")
        // out again, he goes on
        p.properties.teleportLocation = tile(d, 7 to 5); TestUtils.advanceTicks(2, false)
        assertTrue(forge(f, listOf(p, q), 30).size >= 5)
    }

    @Test fun ihlakhizan_sweeps_all_beside_him_and_his_numbers_are_the_wiki_s() = withForger("all", 3, 11, 7 to 5) { ps, d, f ->
        ps[1].properties.teleportLocation = tile(d, 10 to 8); ps[2].properties.teleportLocation = tile(d, 7 to 3); TestUtils.advanceTicks(1, false)
        val hurt = IntArray(3)
        repeat(60) { ps.forEach { it.skills.lifepoints = 5000 }; f.sweep(); TestUtils.advanceTicks(2, false); ps.forEachIndexed { i, p -> if (p.skills.lifepoints < 5000) hurt[i]++ } }
        assertTrue(hurt[0] > 30 && hurt[1] > 30 && hurt[2] == 0, hurt.toList().toString())
        f.npc.attack(ps[0])
        val on = HashMap<Player?, Int>()
        forge(f, ps, 400) { on.merge(f.target(), 1, Int::plus) }
        assertEquals(ps.toSet(), on.keys.filterNotNull().toSet(), "he turns to each")
        for ((level, most) in listOf(117 to 16, 146 to 20, 467 to 53, 520 to 53)) assertEquals(most, Ihlakhizan.most(level))
        val rows = (0..13).map { core.game.node.entity.npc.NPC(Dg.npc(10143) + it).also { n -> n.location = d.home; n.initConfig() } }
        for ((level, lp) in listOf(117 to 245, 146 to 319, 353 to 920, 467 to 1419, 520 to 1610))
            assertEquals(lp, rows.single { it.definition.combatLevel == level }.skills.maximumLifepoints, "level $level")
        assertTrue(rows.zipWithNext().all { (a, b) -> a.skills.maximumLifepoints < b.skills.maximumLifepoints })
        assertTrue(rows.all { it.properties.attackSpeed == 3 && it.isPoisonImmune })
        assertEquals(Dg.seq(13016), rows[0].properties.defenceAnimation.id); assertEquals(Dg.seq(13017), rows[0].properties.deathAnimation.id)
        for (a in listOf(13016, 13017, 13019, 13025, 13029, 13030)) assertTrue(MonsterSounds.voiced(core.game.world.update.flag.context.Animation(Dg.seq(a))), "$a")
        for (s in 8855..8872) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(s, 0), "sound $s")
        assertTrue(Smuggler.advice(d)!!.startsWith("Shadow Forger Ihlakhizan is a creature of both day and night."))
        f.npc.impactHandler.manualHit(ps[0], 5000, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        TestUtils.advanceTicks(2, false)
        assertEquals(Dg.seq(13017), f.npc.animator.animation.id, "his fall")
        assertFalse(d.cleared)
        TestUtils.advanceTicks(10, false)
        assertTrue(d.cleared)
    }

    @Test fun bal_lak_turns_from_a_familiar_to_the_party() = withBallak("cat", 1, 2) { (p), _, b -> turnsFromAFamiliar(p, b) }

    /** A party of [party] before the Bal'lak that is Jagex's npc [row] of 14, on tile [at] of his room, he still quiet. */
    private fun withBallak(tag: String, party: Int, row: Int, at: Pair<Int, Int> = 8 to 4, body: (List<Player>, Dungeon, Ballak) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(33, it) == Boss.BALLAK_THE_PUMMELLER }
        val ps = (0 until party).map { TestUtils.getMockPlayer("dgbl-$tag$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0..6) p.skills.setStaticLevel(s, 99)
                p.skills.updateCombatLevel(); p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, party), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val old = d.bossMonster!!
            val npc = DungeonMonster(Dg.npc(10128) + row, old.location, d, old.room, true)
            val b = Ballak(npc); npc.fight = b
            old.clear(); npc.init()
            Dungeon::class.java.getDeclaredField("bossMonster").also { it.isAccessible = true }.set(d, npc)
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            assertTrue(b.watching.isEmpty(), "no bar outside his room")
            ps.forEach { it.properties.teleportLocation = tile(d, at) }
            TestUtils.advanceTicks(2, false)
            npc.properties.combatPulse.stop()
            body(ps, d, b)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    /** His attacks in [ticks] ticks: the tick and which (0 a hammer, 1 the clap, 2 skulls, 3 roar or slam) of each; [hitting] him keeps him roaring. */
    private fun pummel(b: Ballak, ps: List<Player>, ticks: Int, hitting: Boolean = true, each: (Int) -> Unit = {}): List<Pair<Int, Int>> {
        val kinds = mapOf(13600 to 0, 13605 to 0, 13606 to 1, 13611 to 2, 13603 to 3).mapKeys { Dg.seq(it.key) }
        val out = ArrayList<Pair<Int, Int>>(); var last = nextAttack.getInt(b.npc.properties.combatPulse)
        repeat(ticks) { i ->
            ps.forEach { it.skills.lifepoints = 5000; it.skills.prayerPoints = 99.0; it.skills.setLevel(Skills.DEFENCE, 99) }
            b.npc.skills.lifepoints = b.npc.skills.maximumLifepoints
            if (hitting) b.npc.setAttribute("combat-time", platform.clock.GameClock.millis() + 10000)
            TestUtils.advanceTicks(1, false)
            val now = nextAttack.getInt(b.npc.properties.combatPulse)
            if (now != last && b.target() != null) out += i to (kinds[b.npc.animator.animation.id] ?: -1) // -1: he was struck and flinched
            last = now
            each(i)
        }
        return out
    }

    private fun lifePoints(p: Player, ticks: Int, act: () -> Unit): Int { p.skills.lifepoints = 5000; act(); TestUtils.advanceTicks(ticks, false); return 5000 - p.skills.lifepoints }

    @Test fun bal_lak_stands_on_his_spot_whichever_way_the_room_is_turned() {
        for (turns in 0..3) {
            val p = TestUtils.getMockPlayer("dgbl-spot$turns")
            try {
                val d = (0L..10_000L).asSequence().filter { Dungeon.pickBoss(33, it) == Boss.BALLAK_THE_PUMMELLER }
                    .map { Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, 1), listOf(p), it) }.first { it.plan.getValue(it.layout.boss).turns == turns }
                d.start(); TestUtils.advanceTicks(2, false); d.open(d.layout.boss)
                val (x, y) = Bosses.SPAWN.getValue(Boss.BALLAK_THE_PUMMELLER).let { (x, y) -> DungeonMap.turnSized(x, y, 5, 5, turns) }
                assertEquals(tile(d, x to y), d.bossMonster!!.location, "turned $turns")
                assertTrue(d.bossMonster!!.fight is Ballak)
                assertTrue(Smuggler.advice(d)!!.startsWith("Bal'lak the Pummeller is a potent demon."))
            } finally { Dungeon.of(p)?.leave(p, false); p.close() }
        }
    }

    /** Whole fights at three of his levels, beside him and away. */
    @Test fun bal_lak_attacks_every_two_ticks_and_uses_every_attack() {
        for ((row, most) in listOf(0 to 13, 2 to 17, 11 to 28)) withBallak("rate$row", 1, row) { (p), d, b ->
            assertEquals(most, b.most)
            b.npc.attack(p)
            var worst = 0; var opened = 0; var was = 0; var highest = 0; val beside = intArrayOf(0)
            val hits = pummel(b, listOf(p), 1200) {
                worst = maxOf(worst, 5000 - p.skills.lifepoints); if (b.pools.size == 3 && was != 3) opened++; was = b.pools.size; highest = maxOf(highest, b.bar)
                if (b.inMelee(p)) beside[0]++
            }
            val n = (0..3).map { k -> hits.count { it.second == k } }
            val gaps = hits.zipWithNext { x, y -> y.first - x.first }.groupingBy { it }.eachCount()
            println("ballak $row beside ${beside[0]} of 1200: ${hits.size} attacks, hammer, clap, skulls, roar $n, gaps $gaps, pools opened $opened times, bar up to $highest, worst tick $worst")
            assertEquals(setOf(2), gaps.keys)
            assertTrue(n[0] in 140..300 && n[1] in 60..160 && n[2] in 140..300 && n[3] in 25..60, "$n")
            assertTrue(opened in n[3] - 1..n[3], "each roar opens three pools: $opened of ${n[3]}")
            // he comes after whoever stands away, with skulls as he comes
            p.properties.teleportLocation = tile(d, 13 to 13); TestUtils.advanceTicks(1, false); b.npc.attack(p)
            var reached = -1
            val far = pummel(b, listOf(p), 30, hitting = false) { if (reached < 0 && b.inMelee(p)) reached = it }
            println("ballak $row away: beside again after $reached, first ${far.take(4)}")
            assertTrue(reached in 0..20 && far.isNotEmpty())
            assertTrue(far.filter { it.first < reached }.all { it.second >= 2 }, "from away only skulls and roars: $far")
        }
    }

    @Test fun nobody_hitting_him_bal_lak_never_roars_but_still_fights() = withBallak("calm", 1, 5) { (p), _, b ->
        b.npc.attack(p)
        val hits = pummel(b, listOf(p), 400, hitting = false)
        assertTrue(hits.size >= 198 && hits.none { it.second == 3 } && b.pools.isEmpty())
        assertTrue(b.bar == 100, "the bar fills all the same: ${b.bar}")
    }

    /** It fills with anyone in the room, empties with nobody, and takes its share of all damage, swings or not. */
    @Test fun bal_lak_s_defence_bar_fills_cuts_all_damage_and_empties_once_all_have_left() = withBallak("bar", 2, 5) { (p, q), d, b ->
        assertEquals(setOf(p, q), b.watching, "both see it")
        val from = b.bar
        TestUtils.advanceTicks(40, false)
        assertEquals(from + 20, b.bar, "one every two ticks")
        fun lands(n: Int): Int { val was = b.npc.skills.lifepoints; b.npc.impactHandler.manualHit(p, n, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL); return was - b.npc.skills.lifepoints }
        b.bar = 0; assertEquals(40, lands(40))
        b.bar = 50; assertEquals(20, lands(40), "half at half a bar")
        b.bar = 100; assertEquals(0, lands(40), "none at all at a full one")
        // a real blow: nothing gets through, but it is paid for in full
        val npc = b.npc
        npc.skills.lifepoints = npc.skills.maximumLifepoints
        val xp = p.skills.getExperience(Skills.HITPOINTS)
        p.equipment.clear(); p.equipment.replace(Item(DungeonDrops.id("Primal 2h sword")), 3); p.properties.updateDefenceAnimation()
        p.properties.combatPulse.attack(npc)
        repeat(60) { p.skills.lifepoints = 5000; b.bar = 100; b.pools.clear(); TestUtils.advanceTicks(1, false) }
        assertEquals(npc.skills.maximumLifepoints, npc.skills.lifepoints, "a full bar lets nothing through")
        assertTrue(p.skills.getExperience(Skills.HITPOINTS) > xp, "the experience is for the blow")
        repeat(60) { p.skills.lifepoints = 5000; b.bar = 0; b.pools.clear(); TestUtils.advanceTicks(1, false) }
        assertTrue(npc.skills.lifepoints < npc.skills.maximumLifepoints, "an empty one does")
        p.properties.combatPulse.stop(); npc.properties.combatPulse.stop()
        // one leaves: it keeps filling; both: it empties
        TestUtils.advanceTicks(3, false); b.pools.clear()
        b.bar = 60
        val out = d.map.tile(d.layout.start, 7, 7)
        p.properties.teleportLocation = out
        TestUtils.advanceTicks(20, false)
        assertTrue(b.bar in 69..71, "one is still in: ${b.bar}")
        assertEquals(setOf(q), b.watching)
        q.properties.teleportLocation = out
        TestUtils.advanceTicks(12, false)
        assertTrue(b.watching.isEmpty())
        q.properties.teleportLocation = tile(d, 8 to 4)
        TestUtils.advanceTicks(2, false)
        assertTrue(b.bar in 44..52, "two a tick with nobody in: ${b.bar}")
    }

    @Test fun bal_lak_s_pools_burn_drain_and_wear_his_bar() = withBallak("pools", 2, 5) { (p, q), d, b ->
        val npc = b.npc
        // his roar: three, on open tiles, a tick after
        b.roar()
        TestUtils.advanceTicks(2, false)
        assertEquals(3, b.pools.size)
        b.pools.keys.forEach { assertFalse(Bosses.beset(it)); assertEquals(npc.room, d.map.roomAt(it)) }
        b.pools.clear()
        // one under each corner of the floor: p on its edge, q two off
        val c = tile(d, 3 to 3)
        fun stand(x: Player, at: Pair<Int, Int>) { x.properties.teleportLocation = tile(d, at) }
        stand(p, 4 to 4); stand(q, 5 to 3); TestUtils.advanceTicks(1, false)
        npc.properties.teleportLocation = tile(d, 9 to 9); TestUtils.advanceTicks(1, false)
        fun burn(): List<Int> {
            b.pool(c); val out = ArrayList<Int>()
            p.skills.setLevel(Skills.DEFENCE, 99); p.skills.prayerPoints = 99.0
            repeat(24) { p.skills.lifepoints = 5000; q.skills.lifepoints = 5000; TestUtils.advanceTicks(1, false); (5000 - p.skills.lifepoints).let { if (it > 0) out += it }; assertEquals(5000, q.skills.lifepoints, "two tiles off is safe") }
            return out
        }
        val all = (1..12).map { b.bar = 50; burn().also { assertEquals(10, it.size, "ten times in its 20 ticks"); assertTrue(b.pools.isEmpty()); assertTrue(b.bar > 50, "far from him it wears nothing") } }
        println("ballak's pools: $all")
        assertEquals(89, p.skills.getLevel(Skills.DEFENCE)); assertEquals(89.0, p.skills.prayerPoints, 0.01)
        assertTrue(all.all { it[0] in 3..5 } && all.flatten().max() in 10..11 && all.flatten().min() == 3, "3 at first, 11 at most")
        assertTrue(all.sumOf { it.takeLast(3).sum() } > all.sumOf { it.take(3).sum() }, "the worse the longer")
        // two over each other hurt twice
        b.pool(tile(d, 3 to 4)); b.pool(c)
        val twice = (1..5).map { lifePoints(p, 1) {} }.filter { it > 0 }
        assertTrue(twice.size == 2 && twice.all { it >= 6 }, "two beats of two: $twice")
        b.pools.clear()
        // his bar: a pool he stands beside takes 30 in all, one a tile further none; two take 60
        stand(p, 2 to 13); stand(q, 2 to 13); TestUtils.advanceTicks(1, false)
        fun worn(vararg at: Pair<Int, Int>): Int { b.bar = 80; at.forEach { b.pool(tile(d, it)) }; return (1..24).sumOf { val was = b.bar; TestUtils.advanceTicks(1, false); maxOf(0, was - b.bar) } }
        npc.properties.teleportLocation = tile(d, 6 to 6); TestUtils.advanceTicks(1, false)
        assertEquals(30, worn(5 to 7), "beside him"); assertEquals(30, worn(8 to 8), "under him")
        assertEquals(60, worn(5 to 7, 7 to 5), "both")
        assertEquals(0, worn(4 to 7), "one too far")
        assertFalse(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.HOOF_ROT), "solo only")
    }

    @Test fun luring_bal_lak_over_his_fumes_alone_is_a_task() = withBallak("rot", 1, 5) { (p), _, b ->
        b.bar = 20; b.pool(b.npc.location); TestUtils.advanceTicks(4, false)
        assertTrue(b.bar < 20)
        assertTrue(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.HOOF_ROT))
    }

    /** Protect from Melee stops his hammers whole, Protect from Magic halves the skulls, nothing the clap. */
    @Test fun bal_lak_s_hammers_are_prayed_away_his_skulls_in_part_and_the_clap_not() = withBallak("pray", 3, 11) { (p, q, r), d, b ->
        val melee = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE; val magic = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MAGIC
        fun pray(t: core.game.node.entity.player.link.prayer.PrayerType?) { p.prayer.reset(); p.skills.prayerPoints = 99.0; t?.let { p.prayer.toggle(it) } }
        r.properties.teleportLocation = tile(d, 13 to 13)
        p.properties.teleportLocation = tile(d, 8 to 7); q.properties.teleportLocation = tile(d, 7 to 7); TestUtils.advanceTicks(1, false)
        assertTrue(b.inMelee(p) && b.inMelee(q) && !b.inMelee(r))
        fun hits(n: Int, act: () -> Unit) = (1..n).map { b.injured.clear(); p.skills.prayerPoints = 99.0; lifePoints(p, 5, act) }
        pray(null)
        val bare = hits(150) { b.hammer(p) }
        assertTrue(bare.max() in b.most + 1..2 * b.most, "two blows at times: ${bare.max()}")
        pray(melee)
        assertEquals(0, hits(40) { b.hammer(p) }.max())
        pray(null)
        val skull = hits(200) { b.skulls() }
        val top = (b.most * 6 + 5) / 10
        pray(magic)
        val softened = hits(200) { b.skulls() }
        println("ballak's hammers ${bare.max()}, skulls ${skull.max()} of $top, prayed ${softened.max()}")
        assertTrue(skull.max() in top - 3..top && softened.max() in top / 2 - 2..(top + 1) / 2)
        r.skills.lifepoints = 5000; q.skills.lifepoints = 5000
        repeat(20) { b.skulls(); TestUtils.advanceTicks(5, false) }
        assertTrue(r.skills.lifepoints < 5000 && q.skills.lifepoints < 5000, "at everyone")
        pray(melee); r.skills.lifepoints = 5000; q.skills.lifepoints = 5000
        val claps = hits(60) { b.clap() }
        assertTrue(claps.max() in b.most + 1..2 * b.most, "two blows through prayer: ${claps.max()}")
        assertTrue(q.skills.lifepoints < 5000, "all beside him"); assertEquals(5000, r.skills.lifepoints, "and nobody else")
    }

    @Test fun bal_lak_s_clap_keeps_protection_prayers_off_for_eight_ticks() = withBallak("off", 1, 11) { (p), d, b ->
        val T = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE; val other = core.game.node.entity.player.link.prayer.PrayerType.STEEL_SKIN
        p.properties.teleportLocation = tile(d, 8 to 7); TestUtils.advanceTicks(1, false)
        repeat(5) {
            p.prayer.reset(); p.skills.prayerPoints = 99.0
            p.prayer.toggle(other); p.prayer.toggle(T)
            assertTrue(p.prayer.get(other) && p.prayer.get(T))
            do { p.skills.lifepoints = 5000; b.clap(); TestUtils.advanceTicks(1, false) } while (p.skills.lifepoints == 5000)
            assertFalse(p.prayer.get(T)); assertTrue(p.prayer.get(other), "only the protection ones")
            var off = 0
            while (off < 30) { if (!p.prayer.get(T)) p.prayer.toggle(T); TestUtils.advanceTicks(1, false); if (p.prayer.get(T)) break; off++ }
            assertTrue(off in 7..8, "back after $off")
        }
        assertTrue(b.injured.isEmpty())
    }

    @Test fun bal_lak_hammers_whoever_stays_under_him() = withBallak("under", 1, 11) { (p), _, b ->
        p.prayer.toggle(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)
        p.properties.teleportLocation = b.npc.location.transform(2, 2, 0)
        val lost = (1..24).map { lifePoints(p, 1) {} }
        println("under ballak: $lost")
        assertTrue(lost.take(3).all { it == 0 }, "time to run through")
        val hits = lost.filter { it > 0 }
        assertTrue(hits.size in 5..6 && hits.all { it in b.most / 2 * 2..2 * b.most }, "$hits of ${b.most}")
    }

    /** He attacks once every two ticks, the hammers on whoever stays under him among them: one of the party under him, one he throws skulls at. */
    @Test fun bal_lak_hammers_who_is_under_him_in_an_attack_s_place_never_beside_it() = withBallak("place", 2, 11) { (p, q), d, b ->
        val npc = b.npc; npc.attack(p)
        var hammered = 0; var struck = 0
        repeat(240) {
            for (x in listOf(p, q)) { x.skills.lifepoints = 5000; x.skills.setLevel(Skills.DEFENCE, 1); x.skills.setLevel(Skills.MAGIC, 1) }
            q.properties.teleportLocation = npc.location.transform(2, 2, 0)
            p.properties.teleportLocation = listOf(npc.location.transform(-4, 2, 0), npc.location.transform(npc.size() + 3, 2, 0)).first { d.map.roomAt(it) == npc.room && !Bosses.blocked(it) }
            npc.animator.forceAnimation(core.game.world.update.flag.context.Animation(-1))
            TestUtils.advanceTicks(1, false)
            if (npc.animator.animation?.id == Dg.seq(13603)) hammered++
            if (p.skills.lifepoints < 5000) struck++
        }
        println("ballak in an attack's place: hammered $hammered, struck $struck in 240")
        assertTrue(hammered in 50..60 && struck > 20, "$hammered, $struck")
        assertTrue(hammered + struck <= 120, "$hammered and $struck of 120 attacks")
    }

    /** He keeps to his first, turns on who fights him defensively, and goes back; and to another once his first is gone. */
    @Test fun bal_lak_keeps_to_one_but_for_a_defensive_fighter() = withBallak("grudge", 3, 5) { (p, q, r), d, b ->
        val npc = b.npc
        npc.attack(p); pummel(b, listOf(p, q, r), 60)
        assertEquals(p, b.target()); assertEquals(p, b.grudge)
        fun style(x: Player, s: Int) { x.properties.attackStyle = core.game.node.entity.combat.equipment.WeaponInterface.AttackStyle(s, 0) }
        style(q, 0); q.properties.combatPulse.attack(npc); pummel(b, listOf(p, q, r), 10)
        assertEquals(p, b.target(), "an aggressive one does not draw him")
        style(q, core.game.node.entity.combat.equipment.WeaponInterface.STYLE_DEFENSIVE); pummel(b, listOf(p, q, r), 3)
        assertEquals(q, b.target(), "a defensive one does")
        q.properties.combatPulse.stop(); pummel(b, listOf(p, q, r), 3)
        assertEquals(p, b.target(), "and he goes back")
        p.properties.teleportLocation = d.map.tile(d.layout.start, 7, 7); TestUtils.advanceTicks(2, false)
        npc.attack(r); pummel(b, listOf(q, r), 6)
        assertEquals(r, b.grudge); assertEquals(r, b.target())
    }

    @Test fun bal_lak_s_numbers_are_the_wiki_s_and_he_dies_clean() {
        val defs = (0..13).map { core.cache.def.impl.NPCDefinition.forId(Dg.npc(10128) + it) }
        assertEquals(listOf(91, 108, 127, 150, 174, 196, 228, 262, 301, 343, 388, 433, 487, 543), defs.map { it.combatLevel })
        assertEquals(mapOf(127 to 17, 150 to 19, 388 to 27, 433 to 28), listOf(127, 150, 388, 433).associateWith { Ballak.most(it) })
        assertTrue(defs.map { Ballak.most(it.combatLevel) }.zipWithNext().all { (a, b) -> a <= b })
        for ((row, life) in listOf(2 to 290, 3 to 361, 7 to 748, 10 to 1113, 11 to 1420)) withBallak("num$row", 1, row) { (p), d, b ->
            val npc = b.npc
            assertEquals(life, npc.skills.maximumLifepoints); assertEquals(2, npc.properties.attackSpeed)
            assertTrue(npc.isPoisonImmune)
            b.pool(npc.location); npc.attack(p); b.bar = 0
            npc.impactHandler.manualHit(p, 99999, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            TestUtils.advanceTicks(2, false)
            assertTrue(b.watching.isEmpty() && b.pools.isEmpty() && b.injured.isEmpty(), "bar, pools and all go with him")
            p.skills.lifepoints = 5000
            TestUtils.advanceTicks(10, false)
            assertEquals(5000, p.skills.lifepoints, "and he is done")
            assertTrue(d.cleared)
        }
    }
}
