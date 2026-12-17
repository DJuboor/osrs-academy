package content

import TestUtils
import content.minigame.dungeoneering.*
import core.api.getWorldTicks
import core.api.hasTimerActive
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.timer.impl.Frozen
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * The Occult bosses' own mechanics (OccultBosses.kt), each on a floor-47 boss room with the party in it, the boss
 * unaggressive and still so its specials keep out of each test's way.
 */
class DungeonOccultBossesTest {
    companion object {
        init {
            TestUtils.preTestSetup(); DungeonListeners().defineListeners(); OccultBossListeners().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen()) // the binds (the class scan registers it)
        }
    }

    private fun withBoss(boss: Boss, tag: String, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(47, it) == boss }
        val p = TestUtils.getMockPlayer("dgoc-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
            val d = Dungeon(DungeonSettings(47, 1, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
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

    @Test fun the_skeletal_trio_pray_and_end_with_the_last_of_three() = withBoss(Boss.SKELETAL_TRIO, "trio") { p, d, f ->
        val t = f as SkeletalTrio
        assertEquals(listOf("Skeletal warrior", "Skeletal sorcerer", "Skeletal archer"), t.trio.map { it.name.trim() })
        for (m in t.trio) assertEquals((m.fight as TrioMember).protects(), m.properties.protectStyle, "${m.name}'s look is its prayer")
        val before = t.look()
        t.pray((before + 1) % 3)
        assertEquals((before + 1) % 3, t.look())
        val (w, s, a) = t.trio
        s.finalizeDeath(p); w.finalizeDeath(p)
        assertFalse(d.cleared, "one left standing")
        assertTrue((a.fight as TrioMember).ends())
        a.finalizeDeath(p)
        assertTrue(d.cleared, "the ladder once all three are down")
    }

    @Test fun the_runebound_behemoth_is_hurt_only_in_a_style_whose_crystal_is_spent() = withBoss(Boss.RUNEBOUND_BEHEMOTH, "rune") { p, d, f ->
        val r = f as RuneboundBehemoth
        assertEquals(0, hit(r, p, CombatStyle.MELEE, 50).estimatedHit, "all three prayers up")
        val all = r.npc.id
        val b = d.map.roomBase(d.layout.boss)
        val crystal = (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.x + x, b.y + y, 0) } }
            .first { Dg.loc601(it.id) == RuneboundBehemoth.CRYSTALS[0] }
        r.deactivate(p, crystal)
        assertTrue(r.down(0))
        assertEquals(50, hit(r, p, CombatStyle.MELEE, 50).estimatedHit, "melee lands")
        assertEquals(0, hit(r, p, CombatStyle.MAGIC, 50).estimatedHit, "magic doesn't")
        assertNotEquals(all, r.npc.id, "its look drops the melee prayer")
        repeat(26) { TestUtils.advanceTicks(1, false) }
        assertFalse(r.down(0), "back up after 25 ticks")
        assertEquals(all, r.npc.id)
    }

    @Test fun the_gravecreeper_burns_the_ground_and_burrows_at_his_first_death() = withBoss(Boss.GRAVECREEPER, "grave") { p, _, f ->
        val g = f as Gravecreeper
        p.properties.teleportLocation = g.npc.location
        TestUtils.advanceTicks(1, false)
        g.burn()
        TestUtils.advanceTicks(2, false)
        assertTrue(g.burns.isNotEmpty())
        val lp = p.skills.lifepoints
        TestUtils.advanceTicks(3, false)
        assertTrue(p.skills.lifepoints < lp, "burnt standing in it")
        val kill = hit(g, p, CombatStyle.MELEE, g.npc.skills.lifepoints + 10)
        assertTrue(kill.estimatedHit <= 0 && g.npc.skills.lifepoints == 1 && g.lastStand, "he burrows instead")
        assertTrue(g.burrowed > 0)
        repeat(12) { TestUtils.advanceTicks(1, false) }
        assertFalse(g.npc.isInvisible, "up again")
        // a lit tomb cleansed puts its plinth out
        if (g.lit.isEmpty()) return@withBoss
        val (x, y) = g.lit.first()
        val tomb = g.tomb(x, y)!!
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 99.0
        g.cleanse(p, tomb)
        assertFalse(x to y in g.lit)
        assertTrue(p.skills.prayerPoints < 99.0)
    }

    @Test fun the_gravecreeper_follows_the_floor_from_his_lowest_step() {
        val top = Monsters.level(Int.MAX_VALUE, DungeonSettings(47, 6, DungeonSize.MEDIUM, Floors.MAX_PARTY)) * 3 / 2
        val levels = (1..top).map { core.cache.def.impl.NPCDefinition.forId(Monsters.pick("Gravecreeper", it)!!).combatLevel }.distinct()
        assertEquals(listOf(150, 174, 209), levels, "an Occult floor's levels, to its most ($top)")
    }

    @Test fun the_necrolord_binds_and_raises_a_minion_a_player() = withBoss(Boss.NECROLORD, "necro") { p, _, f ->
        val n = f as Necrolord
        n.blast(p, true)
        TestUtils.advanceTicks(3, false)
        assertTrue(hasTimerActive<Frozen>(p), "bound")
        n.raise()
        TestUtils.advanceTicks(3, false)
        assertEquals(1, n.minions.size)
        assertEquals("Skeletal minion", n.minions[0].name)
        n.died()
        assertTrue(n.minions.isEmpty())
    }

    @Test fun flesh_spoiler_bursts_into_his_eye_and_five_spawn() = withBoss(Boss.FLESH_SPOILER_HAASGHENAHK, "flesh") { p, _, f ->
        val s = f as FleshSpoiler
        assertEquals(5, s.npc.size(), "the first form")
        val kill = hit(s, p, CombatStyle.MELEE, s.npc.skills.lifepoints + 10)
        assertTrue(kill.estimatedHit <= 0)
        repeat(10) { TestUtils.advanceTicks(1, false) }
        assertTrue(s.eye)
        assertEquals(3, s.npc.size(), "the eye")
        assertEquals(s.npc.skills.maximumLifepoints, s.npc.skills.lifepoints)
        assertEquals(5, s.spawn.size)
        assertTrue(s.spawn.all { it.name.trim() == "Flesh-Spoiler spawn" })
    }

    @Test fun yk_lagor_channels_till_four_mages_are_distracted_and_pulls_those_not_hidden() = withBoss(Boss.YKLAGOR_THE_THUNDEROUS, "yk") { p, d, f ->
        val y = f as YkLagor
        assertEquals(8, y.mages.size)
        assertTrue(y.channelling)
        assertEquals(0, hit(y, p, CombatStyle.MAGIC, 50).estimatedHit, "untouchable while they channel")
        y.mages.take(4).forEach { it.finalizeDeath(p) }
        repeat(60) { if (y.channelling) TestUtils.advanceTicks(1, false) }
        assertFalse(y.channelling, "his turn")
        assertTrue(y.mages.isEmpty(), "his strike takes the mages")
        val from = p.location
        y.pull(p)
        TestUtils.advanceTicks(4, false)
        assertNotEquals(from, p.location, "pulled to him")
        val pillar = YkLagor.PILLARS[0].let { (x, yy) -> d.map.tile(d.layout.boss, x, yy) }
        p.properties.teleportLocation = pillar
        TestUtils.advanceTicks(1, false)
        assertTrue(y.hidden(p), "behind a pillar")
    }
}
