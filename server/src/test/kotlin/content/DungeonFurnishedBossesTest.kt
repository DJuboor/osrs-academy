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

    private fun withBoss(boss: Boss, tag: String, body: (Player, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(29, it) == boss }
        val p = TestUtils.getMockPlayer("dgfu-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
            val d = Dungeon(DungeonSettings(29, 1, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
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
        } finally { Dungeon.of(p)?.leave(p, false); p.close() }
    }

    @Test fun rammernaut_s_charge_knocks_back_stuns_and_shuts_prayer() = withBoss(Boss.RAMMERNAUT, "ram") { p, _, f ->
        val r = f as Rammernaut
        val c = r.npc.centerLocation
        p.properties.teleportLocation = Location(c.x, r.npc.location.y - 5, 0)
        TestUtils.advanceTicks(1, false)
        val lp = p.skills.lifepoints
        r.charge(p)
        repeat(8) { if (r.charging != null) TestUtils.advanceTicks(1, false) }
        assertNull(r.charging, "the run ends")
        assertTrue(p.skills.lifepoints < lp, "hit by the charge")
        assertTrue(p in r.noPrayer, "prayers off after it")
        r.died()
        assertFalse(DaemonheimTasks.isDone(p, DaemonheimTasks.Task.NICE_TO_MEET_YOU_WALL), "charged")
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
