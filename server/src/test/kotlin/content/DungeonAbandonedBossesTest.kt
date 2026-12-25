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

    @Test fun the_bulwark_beast_s_armour_stops_all_but_magic_until_a_pickaxe_breaks_it() = withBoss(Boss.BULWARK_BEAST, "bulwark") { p, _, f ->
        val b = f as BulwarkBeast
        val npc = b.npc
        val armoured = npc.id
        assertEquals(0, (armoured - Dg.npc(BulwarkBeast.FIRST)) % 2, "it comes armoured")
        val melee = BattleState(p, npc).apply { style = CombatStyle.MELEE; estimatedHit = 30 }
        b.hit(melee)
        assertEquals(0, melee.estimatedHit.coerceAtLeast(0), "the armour stops a sword")
        val magic = BattleState(p, npc).apply { style = CombatStyle.MAGIC; estimatedHit = 30 }
        b.hit(magic)
        assertEquals(30, magic.estimatedHit, "magic goes through")
        b.chip(p, BulwarkBeast.ARMOUR)
        assertEquals(0, b.armour)
        assertEquals(armoured + 1, npc.id, "bare once the armour breaks")
    }

    @Test fun the_cursebearer_s_rot_drains_until_the_font_cleanses_it_healing_him() = withBoss(Boss.UNHOLY_CURSEBEARER, "curse") { p, _, f ->
        val c = f as Cursebearer
        val npc = c.npc
        for (s in AbandonedBosses.COMBAT) p.skills.setStaticLevel(s, 99)
        c.rotOn(p)
        assertTrue(AbandonedBosses.COMBAT.all { p.skills.getLevel(it) < 99 }, "every combat stat drained")
        c.font(p)
        assertTrue(p.skills.getLevel(Skills.ATTACK) < 99, "the font does nothing so soon")
        repeat(5) { c.rotOn(p) }
        npc.skills.lifepoints = npc.skills.maximumLifepoints / 2
        val low = npc.skills.lifepoints
        c.font(p)
        assertTrue(AbandonedBosses.COMBAT.all { p.skills.getLevel(it) == 99 }, "cleansed")
        assertTrue(npc.skills.lifepoints > low, "the font heals him too")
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
