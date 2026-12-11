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

    private fun withBoss(boss: Boss, tag: String, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(33, it) == boss }
        val p = TestUtils.getMockPlayer("dgab-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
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
        assertEquals(SkeletalHorde.TUNNEL_COUNT, h.tunnels().size, "the room's five tunnels")
        assertTrue(h.npc.skills.lifepoints > 0, "she ticks")
        // blocking before she calls for it shocks
        val lp = p.skills.lifepoints
        h.block(p, h.tunnels().first())
        assertTrue(p.skills.lifepoints < lp, "the portal shocks")
        assertEquals(0, h.blocked)
        h.talk(p)
        assertFalse(d.cleared, "the horde is not beaten yet")
        repeat(SkeletalHorde.TUNNEL_COUNT) {
            repeat(3) { assertNotNull(h.spawnSkeleton(), "a skeleton out of a tunnel") }
            h.skeletons.toList().forEach { it.clear() }
            TestUtils.advanceTicks(1, false)
            assertTrue(h.callForBlock, "she calls after three skeletons")
            h.block(p, h.tunnels().first())
        }
        assertEquals(SkeletalHorde.TUNNEL_COUNT, h.blocked)
        assertTrue(h.tunnels().isEmpty())
        h.skeletons.toList().forEach { it.clear() }
        TestUtils.advanceTicks(1, false)
        h.talk(p)
        assertTrue(d.cleared, "told, she opens the ladder")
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
