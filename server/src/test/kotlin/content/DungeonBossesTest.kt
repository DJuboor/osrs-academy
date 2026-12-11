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
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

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
        a.spawnSpider()
        assertEquals(1, a.spiders.size)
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
        withBoss(Boss.GLUTTONOUS_BEHEMOTH, "noadvice") { _, d, _ -> assertNull(Smuggler.advice(d), "no capture holds his words on the behemoth") }
    }

    @Test fun lakhrahnazs_ice_slides_a_step_on() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "slide") { ps, d, f ->
        val l = f as Lakhrahnaz
        val p = ps[0]
        val base = d.map.roomBase(d.layout.boss)
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        // an open tile of the ice from which a slide goes on past the next tile, some way
        val (start, dir) = (2..13).flatMap { x -> (2..13).map { y -> base.transform(x, y, 0) } }
            .filter { !Bosses.blocked(it) && Bosses.gap(l.npc, it) > 1 && !l.mat(it) }
            .flatMap { s -> dirs.map { s to it } }
            .first { (s, d) -> l.slide(s, d.first, d.second).getDistance(s) >= 2 }
        assertTrue(l.mat(base.transform(7, 1, 0)), "the tiles before a doorway are not ice")
        p.properties.teleportLocation = start
        TestUtils.advanceTicks(1, false)
        val end = l.slide(start, dir.first, dir.second)
        assertTrue(l.step(p, start, start.transform(dir.first, dir.second, 0)), "the step starts a slide")
        assertFalse(l.step(p, start, start.transform(-dir.first, -dir.second, 0)), "which no other step turns")
        TestUtils.advanceTicks(15, false)
        assertEquals(end, p.location, "walked the ice tile by tile to where the slide ends (no snap)")
        assertFalse(IceSlide.sliding(p))
    }

    @Test fun the_icefiends_icicles_strike_a_still_player_but_never_kill() = withBoss(Boss.LUMINESCENT_ICEFIEND, "ice") { ps, _, f ->
        val i = f as Icefiend
        val p = ps[0]
        i.npc.skills.lifepoints = i.npc.skills.maximumLifepoints * 7 / 10
        TestUtils.advanceTicks(2, false)
        assertTrue(i.block >= 0, "below 75% it is encased")
        TestUtils.advanceTicks(10, false)
        assertTrue(p in i.struck, "standing still, the icicles find you")
        TestUtils.advanceTicks(12, false)
        assertTrue(p.skills.lifepoints in 9 until 99, "hit, never below a tenth: ${p.skills.lifepoints}")
        assertEquals(-1, i.block, "the block ends")
    }

    @Test fun lakhrahnaz_pushes_a_player_away_from_him() = withBoss(Boss.PLANE_FREEZER_LAKHRAHNAZ, "push") { ps, _, f ->
        val l = f as Lakhrahnaz
        val p = ps[0]
        p.properties.teleportLocation = l.npc.location.transform(-1, l.npc.size() / 2, 0)
        TestUtils.advanceTicks(1, false)
        val to = l.pushTo(p)
        assertTrue(to.x < p.location.x, "west of him, pushed further west: $to from ${p.location}")
        assertTrue(p.location.getDistance(to) <= 6 * 1.5)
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
