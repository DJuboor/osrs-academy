package content

import TestUtils
import content.minigame.dungeoneering.*
import core.api.getWorldTicks
import core.api.hasTimerActive
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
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
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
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

    /** How often [boss]'s room is turned on floor 47 of [seed], for a party of [size]. */
    private fun turnsOf(boss: Boss, seed: Long, size: Int): Int {
        val s = DungeonSettings(47, 1, DungeonSize.SMALL, size)
        val layout = DungeonGenerator.generate(Floors.rules(s) { 99 }, seed)
        return DungeonPlan.plan(layout, Floors.theme(47), Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }
            .filter { it.kind != RoomKind.START || it.x == Floors.startColumn(s.complexity) }, kotlin.random.Random(seed), Bosses.ROOMS[boss]).getValue(layout.boss).turns
    }

    /** The trio left to themselves in their room (turned [turns] times; any turn: null) with a party of 1 + [mates] of level 99 but for Defence, strong enough to live through them. */
    private fun withTrio(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, List<TrioMember>) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(47, it) == Boss.SKELETAL_TRIO && (turns == null || turnsOf(Boss.SKELETAL_TRIO, it, 1 + mates) == turns) }
        val ps = (0..mates).map { TestUtils.getMockPlayer("dgtr-$tag-$it") }
        try {
            for (p in ps) {
                p.inventory.clear(); p.equipment.clear(); p.properties.isRetaliating = false
                for (s in 0..6) p.skills.setStaticLevel(s, 99)
                p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.updateCombatLevel()
                p.setAttribute("allow_admin_aggression", true)
                feed(p)
            }
            val d = Dungeon(DungeonSettings(47, 1, DungeonSize.SMALL, 1 + mates), ps, seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val t = d.bossMonster!!.fight as SkeletalTrio
            body(ps, d, t.trio.map { it.fight as TrioMember })
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private fun feed(p: Player) { p.skills.lifepoints = 5000; p.skills.prayerPoints = 99.0; p.skills.setLevel(Skills.DEFENCE, 1) }
    private fun Dungeon.at(x: Int, y: Int) = map.tile(layout.boss, x, y)
    private fun put(vararg at: Pair<Player, core.game.world.map.Location>) { at.forEach { (p, l) -> p.properties.teleportLocation = l }; TestUtils.advanceTicks(1, false) }
    private fun dealt(p: Player, m: TrioMember) = p.impactHandler.npcImpactLog[m.npc] ?: 0

    @Test fun the_skeletal_trio_pray_and_end_with_the_last_of_three() = withBoss(Boss.SKELETAL_TRIO, "trio") { p, d, f ->
        val t = f as SkeletalTrio
        assertEquals(listOf("Skeletal warrior", "Skeletal sorcerer", "Skeletal archer"), t.trio.map { it.name.trim() })
        for (m in t.trio) {
            val f = m.fight as TrioMember
            val lp = m.skills.maximumLifepoints; m.skills.lifepoints = lp - 7
            for (look in listOf(0, 1, 2, 0)) {
                f.pray(look)
                assertEquals(look, f.look())
                assertEquals(listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC)[look], m.properties.protectStyle, "${m.name}'s look is its prayer")
                assertEquals(lp to lp - 7, m.skills.maximumLifepoints to m.skills.lifepoints, "neither its life points nor their most change")
                for (style in listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC)) {
                    val s = BattleState(p, m).apply { this.style = style; estimatedHit = 5 }
                    style.swingHandler.adjustBattleState(p, m, s)
                    assertEquals(style != m.properties.protectStyle, s.estimatedHit > 0, "$style at one praying against ${m.properties.protectStyle}")
                }
            }
        }
        val (w, s, a) = t.trio
        s.finalizeDeath(p); w.finalizeDeath(p)
        assertFalse(d.cleared, "one left standing")
        assertTrue((a.fight as TrioMember).ends())
        a.finalizeDeath(p)
        assertTrue(d.cleared, "the ladder once all three are down")
    }

    @Test fun the_skeletal_trio_each_fight_at_their_own_rate_and_change_prayers_each_by_itself() = withTrio("solo") { ps, d, ms ->
        val p = ps[0]
        put(p to d.at(7, 3))
        val gaps = ms.map { HashMap<Int, Int>() }; val last = IntArray(3) { -1 }; val changes = IntArray(3); val worst = IntArray(3); val had = IntArray(3)
        var alike = 0; var looks = ms.map { it.look() }; val lp = ms.map { it.npc.skills.maximumLifepoints }
        val ticks = 3000
        for (now in 0 until ticks) {
            feed(p)
            val before = ms.map { it.swings }
            TestUtils.advanceTicks(1, false)
            ms.forEachIndexed { i, m ->
                if (m.swings > before[i]) { if (last[i] >= 0) gaps[i].merge(now - last[i], 1, Int::plus); last[i] = now }
                dealt(p, m).let { worst[i] = maxOf(worst[i], it - had[i]); had[i] = it }
                if (m.look() != looks[i]) changes[i]++
            }
            looks = ms.map { it.look() }
            if (looks.distinct().size == 1) alike++
        }
        println("trio solo: gaps $gaps changes ${changes.toList()} picks ${ms.map { it.picks }} all alike $alike most ${worst.toList()} dealt ${had.toList()} swings ${ms.map { it.swings }}")
        assertEquals(listOf(setOf(6), setOf(4), setOf(4)), gaps.map { it.keys.toSet() }, "$gaps")
        for ((i, m) in ms.withIndex()) {
            assertTrue(worst[i] in m.most * 3 / 4..m.most, "${m.npc.name}: ${worst[i]} of ${m.most}")
            assertTrue(m.picks in 140..260, "${m.picks} picks in $ticks ticks"); assertTrue(changes[i] in 85..185, "${changes[i]} changes")
            assertEquals(lp[i], m.npc.skills.maximumLifepoints)
            assertEquals(0, m.turns, "nobody else to turn to")
        }
        assertTrue(alike in ticks / 20..ticks / 5, "all three pray alike one time in nine: $alike of $ticks")
    }

    @Test fun a_protection_prayer_stops_the_one_whose_style_it_is() = withTrio("prays") { ps, d, ms ->
        val p = ps[0]
        put(p to d.at(7, 3))
        for ((i, prayer) in listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES).withIndex()) {
            TestUtils.advanceTicks(8, false)
            assertTrue(p.prayer.toggle(prayer)); TestUtils.advanceTicks(8, false)
            val had = ms.map { dealt(p, it) }; val swings = ms[i].swings
            repeat(300) { feed(p); TestUtils.advanceTicks(1, false) }
            assertTrue(prayer in p.prayer.active)
            assertTrue(ms[i].swings - swings >= 48, "still swinging")
            ms.forEachIndexed { k, m -> if (k == i) assertEquals(had[k], dealt(p, m), "$prayer against ${m.npc.name}") else assertTrue(dealt(p, m) > had[k], "$prayer against ${m.npc.name}") }
        }
    }

    @Test fun the_skeletal_trio_pile_onto_one_and_all_turn_and_the_warrior_turns_by_himself_too() = withTrio("party", mates = 2) { ps, d, ms ->
        put(ps[0] to d.at(4, 3), ps[1] to d.at(10, 3), ps[2] to d.at(7, 11))
        val on = ms.map { HashMap<Player, Int>() }; var apart = 0; var warriorApart = 0
        val ticks = 3000
        repeat(ticks) {
            ps.forEach { feed(it) }
            TestUtils.advanceTicks(1, false)
            val t = ms.map { it.target() }
            t.forEachIndexed { i, p -> if (p != null) on[i].merge(p, 1, Int::plus) }
            if (t[1] !== t[2]) apart++
            if (t[0] !== t[1]) warriorApart++
        }
        println("trio party: turns ${ms[0].band.turns} own ${ms.map { it.turns }} apart $apart warrior apart $warriorApart swings ${ms.map { it.swings }} on ${on.map { it.values }}")
        assertTrue(ms[0].band.turns in 75..170, "${ms[0].band.turns} turns together")
        assertTrue(ms[0].turns > 60); assertEquals(0, ms[1].turns + ms[2].turns)
        assertTrue(apart < ticks / 10, "sorcerer and archer together but for $apart ticks")
        assertTrue(warriorApart in ticks / 4..ticks * 4 / 5, "the warrior off by himself $warriorApart")
        for (o in on) assertTrue(o.size == 3 && o.values.all { it > ticks / 12 }, "$on")
        // one's death changes nothing for the others
        ms[0].npc.finalizeDeath(ps[0])
        val s = ms.map { it.swings }; val turned = ms[1].band.turns
        repeat(400) { ps.forEach { feed(it) }; TestUtils.advanceTicks(1, false) }
        assertTrue((1..2).all { ms[it].swings - s[it] > 80 }, "they fight on"); assertTrue(ms[1].band.turns > turned)
        assertEquals(s[0], ms[0].swings)
        assertFalse(d.cleared)
    }

    /** Fought to the end by hand, by a party that hits whichever of them does not pray against melee. */
    @Test fun the_skeletal_trio_fall_to_a_party_that_minds_their_prayers_and_drop_once() = withTrio("kill", mates = 1) { ps, d, ms ->
        put(ps[0] to d.at(7, 3), ps[1] to d.at(8, 3))
        val lp = ms.map { it.npc.skills.maximumLifepoints }; var ticks = 0; var blocked = 0; var fallen = 0
        val pieces = (0..10).map { DungeonDrops.id(DungeonDrops.BOSS.getValue("Skeletal warrior")(it)) }.toSet()
        fun drops() = core.game.node.item.GroundItemManager.getItems().filter { it.id in pieces && d.map.roomAt(it.location) == d.layout.boss }
        while (!d.cleared && ticks++ < 4000) {
            val up = ms.filter { it.npc.isActive && it.npc.skills.lifepoints > 0 }
            val foe = up.firstOrNull { it.look() != 0 }
            for (p in ps) { feed(p); if (foe == null) p.properties.combatPulse.stop() else if (p.properties.combatPulse.getVictim() !== foe.npc) p.attack(foe.npc) }
            if (foe == null) blocked++
            TestUtils.advanceTicks(1, false)
            if (3 - up.size > fallen) { fallen = 3 - up.size; if (fallen < 3) { assertFalse(d.cleared); assertTrue(drops().isEmpty(), "nothing from the first two") } }
        }
        println("trio kill: $lp life points gone in $ticks ticks, all praying against melee for $blocked")
        assertTrue(d.cleared); assertEquals(1, drops().size, "one bow, from the last")
    }

    @Test fun the_skeletal_trio_can_be_bound_whatever_they_pray() = withTrio("bind") { ps, d, ms ->
        val p = ps[0]; content.skill.magic.BindSpell().newInstance(null)
        val bind = core.game.node.entity.player.link.SpellBookManager.SpellBook.MODERN.getSpell(12) as core.game.node.entity.combat.spell.CombatSpell
        ms.forEach { it.npc.isAggressive = false; it.npc.properties.isRetaliating = false }
        put(p to d.at(7, 2))
        for (m in ms) {
            var held = 0
            repeat(20) {
                m.pray(2)
                val s = BattleState(p, m.npc).apply { style = CombatStyle.MAGIC; spell = bind; estimatedHit = 3 }
                CombatStyle.MAGIC.swingHandler.adjustBattleState(p, m.npc, s)
                bind.fireEffect(p, m.npc, s)
                if (m.npc.locks.isMovementLocked) held++
                m.pray(0)
                assertTrue(m.npc.locks.isMovementLocked, "a new prayer does not free it")
            }
            assertEquals(20, held)
        }
        val w = ms[0]; val at = w.npc.location
        w.npc.attack(p)
        TestUtils.advanceTicks(5, false)
        assertEquals(at, w.npc.location, "held")
        TestUtils.advanceTicks(12, false)
        assertNotEquals(at, w.npc.location, "free again")
    }

    @Test fun the_skeletal_trio_stand_on_open_floor_whichever_way_their_room_is_turned() {
        for (turns in 0..3) withTrio("turn$turns", turns = turns) { _, d, ms ->
            assertEquals(listOf(d.at(5, 6), d.at(7, 6), d.at(7, 9)), ms.map { it.npc.location }, "turned $turns times")
            for (m in ms) assertFalse(Bosses.beset(m.npc.location), "${m.npc.name}, turned $turns times")
        }
    }

    @Test fun the_skeletal_trio_s_numbers_animations_and_words() {
        fun def(first: Int, step: Int, look: Int) = core.game.node.entity.npc.NPC.create(Dg.npc634(first + 3 * step + look), core.game.world.map.Location.create(3200, 3200, 0)).also { it.initConfig() }
        val lp = ArrayList<Int>()
        for (step in 0..14) {
            val all = listOf(TrioMember.WARRIOR to 6, TrioMember.SORCERER to 4, TrioMember.ARCHER to 4).flatMap { (first, speed) -> (0..2).map { look -> def(first, step, look).also { assertEquals(speed, it.properties.attackSpeed) } } }
            assertEquals(1, all.map { it.skills.maximumLifepoints }.distinct().size, "one life total a step")
            assertEquals(1, all.map { it.skills.getStaticLevel(Skills.DEFENCE) }.distinct().size)
            for (k in 0..6 step 3) assertEquals(1, all.subList(k, k + 3).map { n -> n.properties.bonuses.toList() + (0..6).map { n.skills.getStaticLevel(it) } }.distinct().size, "nothing but its look differs by prayer")
            lp += all[0].skills.maximumLifepoints
            // weak: the warrior to magic, the sorcerer to magic, then ranged, the archer to melee
            val (w, s, a) = listOf(0, 3, 6).map { all[it].properties.bonuses }
            assertTrue(w[8] < w[6] && w[6] < w[9] && s[8] < s[9] && s[9] < s[6] && a[6] < a[9] && a[6] < a[8], "step $step")
        }
        assertEquals(140, lp[2], "1,400 of 2011's at level 96"); assertEquals(lp.sorted(), lp); assertEquals(75 to 519, lp.first() to lp.last())
        for (l in listOf(TrioMember.MOST, TrioMember.MOST_ARCHER)) { assertEquals(15, l.size); assertEquals(l.sorted(), l) }
        for ((first, block) in listOf(TrioMember.WARRIOR to 13051, TrioMember.SORCERER to 12806, TrioMember.ARCHER to 11974)) {
            val n = def(first, 7, 1)
            assertEquals(Dg.seq(block), n.properties.defenceAnimation.id); assertEquals(Dg.seq(836), n.properties.deathAnimation.id)
        }
        for (a in listOf(13052, 13051, 13037, 11974, 12806, 14209)) assertTrue(core.cache.def.impl.AnimationDefinition.forId(Dg.seq(a)).duration > 0, "animation $a")
        for ((a, x) in listOf(13052 to 6980, 13037 to 9232)) assertTrue(core.cache.def.impl.AnimationDefinition.forId(Dg.seq(a)).handledSounds.any { it != null && it[0] shr 8 == x }, "$a's sound")
        for (x in (6977..6986) + listOf(6988, 6989, 134, 135)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(x, 0), "sound $x")
        for (g in listOf(2486, 2487, 2716, 2721, 2726)) assertTrue(Dg.spot(g) > 0)
        withTrio("words") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.startsWith("The skeletal trio fight as any adventurer would")) }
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
