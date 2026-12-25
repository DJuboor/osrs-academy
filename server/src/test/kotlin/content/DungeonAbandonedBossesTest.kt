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
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); AbandonedBossListeners().defineListeners() } }

    private fun withBoss(boss: Boss, tag: String, level: Int = 1, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(33, it) == boss }
        val p = TestUtils.getMockPlayer("dgab-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
            if (level > 1) {
                listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.PRAYER).forEach { p.skills.setStaticLevel(it, level); p.skills.setLevel(it, level) }
                p.skills.updateCombatLevel()
                p.setAttribute("allow_admin_aggression", true)
            }
            val d = Dungeon(DungeonSettings(33, 1, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val npc = d.bossMonster!!
            npc.isAggressive = false; npc.isWalks = false; npc.walkingQueue.reset()
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
            TestUtils.advanceTicks(1, false)
            npc.properties.combatPulse.stop()
            assertEquals(boss, d.boss)
            body(p, d, npc.fight!!)
        } finally { Dungeon.of(p)?.leave(p, false); p.close() }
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
        val s = (f as SkeletalHorde).spawnSkeleton()!!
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

    @Test fun the_geomancer_drains_prayer_to_heal_and_teleports_as_he_weakens() = withBoss(Boss.HOBGOBLIN_GEOMANCER, "geo") { p, _, f ->
        val g = f as Geomancer
        val npc = g.npc
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
        npc.skills.lifepoints = npc.skills.maximumLifepoints / 2
        val low = npc.skills.lifepoints
        g.prayerSpell()
        assertEquals(0.0, p.skills.prayerPoints, 0.01, "prayer drained")
        assertTrue(npc.skills.lifepoints > low, "healed by the prayer drained")
        assertTrue(p in g.noPrayer, "prayer stopped for a while")
        val at = npc.location
        npc.skills.lifepoints = npc.skills.maximumLifepoints * 7 / 10
        TestUtils.advanceTicks(2, false)
        assertNotEquals(at, npc.location, "below three quarters he teleports")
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

    @Test fun ihlakhizan_s_flash_spares_only_those_behind_a_pillar() = withBoss(Boss.SHADOW_FORGER_IHLAKHIZAN, "flash") { p, d, f ->
        val ih = f as Ihlakhizan
        assertTrue(ih.pillars.isNotEmpty(), "the room's pillars")
        // a free tile of the room with a pillar between it and the boss
        val behind = (1..14).flatMap { x -> (1..14).map { y -> d.map.tile(d.layout.boss, x, y) } }
            .first { core.game.world.map.RegionManager.getClippingFlag(it) == 0 && ih.hidden(it) }
        p.properties.teleportLocation = behind
        // hiding there draws the shadow's one strike before the glow
        TestUtils.advanceTicks(2, false)
        assertTrue(ih.hidden(p), "behind the pillar")
        val lp = p.skills.lifepoints
        ih.glow(); TestUtils.advanceTicks(5, false)
        assertEquals(lp, p.skills.lifepoints, "the pillar shields the flash")
        p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
        TestUtils.advanceTicks(1, false)
        if (ih.hidden(p)) return@withBoss
        p.skills.setStaticLevel(Skills.ATTACK, 99)
        ih.glow(); TestUtils.advanceTicks(5, false)
        assertTrue(p.skills.lifepoints < lp, "caught in the open")
        assertTrue(p.skills.getLevel(Skills.ATTACK) < 99, "stats halved")
    }

    @Test fun bal_lak_s_defence_bar_cuts_damage_and_a_pool_lowers_it() = withBoss(Boss.BALLAK_THE_PUMMELLER, "ballak") { p, _, f ->
        val b = f as Ballak
        b.bar = 50
        val hit = BattleState(p, b.npc).apply { style = CombatStyle.MELEE; estimatedHit = 40 }
        b.hit(hit)
        assertEquals(20, hit.estimatedHit, "half the damage at half a bar")
        b.pool(b.npc.location)
        TestUtils.advanceTicks(4, false)
        assertTrue(b.bar < 50, "standing in a pool lowers it")
        assertTrue(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.HOOF_ROT), "lured onto his rift solo")
    }
}
