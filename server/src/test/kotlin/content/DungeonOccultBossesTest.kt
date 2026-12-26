package content

import TestUtils
import content.minigame.dungeoneering.*
import core.api.getWorldTicks
import core.api.hasTimerActive
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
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

    /** [boss] left to himself in his room (turned [turns] times; any turn: null) with a party of 1 + [mates] of level 99 but for Defence, strong enough to live through him. */
    private fun fought(boss: Boss, tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, BossFight) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(47, it) == boss && (turns == null || turnsOf(boss, it, 1 + mates) == turns) }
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
            body(ps, d, d.bossMonster!!.fight!!)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private fun withTrio(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, List<TrioMember>) -> Unit) =
        fought(Boss.SKELETAL_TRIO, tag, mates, turns) { ps, d, f -> body(ps, d, (f as SkeletalTrio).trio.map { it.fight as TrioMember }) }
    private fun withRunebound(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, RuneboundBehemoth) -> Unit) =
        fought(Boss.RUNEBOUND_BEHEMOTH, tag, mates, turns) { ps, d, f -> body(ps, d, f as RuneboundBehemoth) }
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
    /** The trio's pieces lying in their room. */
    private fun bows(d: Dungeon): List<core.game.node.item.GroundItem> {
        val pieces = (0..10).map { DungeonDrops.id(DungeonDrops.BOSS.getValue("Skeletal warrior")(it)) }.toSet()
        return core.game.node.item.GroundItemManager.getItems().filter { it.id in pieces && d.map.roomAt(it.location) == d.layout.boss }
    }

    @Test fun the_skeletal_trio_drop_once_when_they_fall_together() = withTrio("together") { (p), d, ms ->
        for (m in ms) m.npc.impactHandler.manualHit(p, 5000, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        TestUtils.advanceTicks(20, false)
        assertTrue(d.cleared); assertEquals(1, bows(d).size, "one bow, from the last")
    }

    @Test fun the_skeletal_trio_fall_to_a_party_that_minds_their_prayers_and_drop_once() = withTrio("kill", mates = 1) { ps, d, ms ->
        put(ps[0] to d.at(7, 3), ps[1] to d.at(8, 3))
        val lp = ms.map { it.npc.skills.maximumLifepoints }; var ticks = 0; var blocked = 0; var fallen = 0
        while (!d.cleared && ticks++ < 4000) {
            val up = ms.filter { it.npc.isActive && it.npc.skills.lifepoints > 0 }
            val foe = up.firstOrNull { it.look() != 0 }
            for (p in ps) { feed(p); if (foe == null) p.properties.combatPulse.stop() else if (p.properties.combatPulse.getVictim() !== foe.npc) p.attack(foe.npc) }
            if (foe == null) blocked++
            TestUtils.advanceTicks(1, false)
            if (3 - up.size > fallen) { fallen = 3 - up.size; if (fallen < 3) { assertFalse(d.cleared); assertTrue(bows(d).isEmpty(), "nothing from the first two") } }
        }
        println("trio kill: $lp life points gone in $ticks ticks, all praying against melee for $blocked")
        assertTrue(d.cleared); assertEquals(1, bows(d).size, "one bow, from the last")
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

    /** The room's crystal of style [i] (0 melee, 1 ranged, 2 magic), charged or spent. */
    private fun crystal(d: Dungeon, i: Int): Scenery {
        val (x, y) = listOf(2 to 13, 13 to 8, 2 to 2)[i]
        val l = d.at(x, y)
        return RegionManager.getObject(l)!!.also { assertTrue(Dg.loc601(it.id) in listOf(RuneboundBehemoth.CRYSTALS[i], RuneboundBehemoth.SPENT[i]), "crystal $i") }
    }
    private fun charged(d: Dungeon, i: Int) = Dg.loc601(crystal(d, i).id) == RuneboundBehemoth.CRYSTALS[i]
    private val styles = listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC)

    @Test fun the_runebound_behemoth_is_hurt_only_in_a_style_whose_prayer_a_crystal_has_put_out() = withBoss(Boss.RUNEBOUND_BEHEMOTH, "rune") { p, d, f ->
        val r = f as RuneboundBehemoth
        val all = r.npc.id; val max = r.npc.skills.maximumLifepoints
        r.npc.skills.lifepoints = max - 9
        fun hurt() = styles.map { hit(r, p, it, 50).estimatedHit > 0 }
        assertEquals(listOf(false, false, false), hurt(), "all three prayers up")
        for (i in 0..2) {
            r.deactivate(p, crystal(d, i))
            assertEquals(List(3) { it == i }, hurt(), "crystal $i")
            assertNotEquals(all, r.npc.id, "his look drops the prayer")
            assertEquals(max to max - 9, r.npc.skills.maximumLifepoints to r.npc.skills.lifepoints); assertEquals(6, r.npc.properties.attackSpeed)
            assertFalse(charged(d, i))
            repeat(24) { TestUtils.advanceTicks(1, false) }
            assertTrue(r.down(i), "out for 24 ticks")
            repeat(2) { TestUtils.advanceTicks(1, false) }
            assertFalse(r.down(i), "back after 25"); assertEquals(all, r.npc.id)
            assertTrue(r.spent(i)); assertFalse(charged(d, i), "the prayer is back before the crystal")
            r.deactivate(p, crystal(d, i)); assertFalse(r.down(i), "a spent crystal does nothing")
            repeat(25) { TestUtils.advanceTicks(1, false) }
            assertTrue(charged(d, i) && !r.spent(i), "ready again after 50")
        }
        (0..2).forEach { r.deactivate(p, crystal(d, it)) }
        assertEquals(listOf(true, true, true), hurt(), "all three at once")
        repeat(26) { TestUtils.advanceTicks(1, false) }
        assertEquals(listOf(false, false, false), hurt())
        val beast = DgFamiliar(p)
        assertEquals(50, BattleState(beast, r.npc).apply { style = CombatStyle.MELEE; estimatedHit = 50 }.also { r.hit(it) }.estimatedHit, "a familiar's hits get through")
    }

    /** Stands still under four orbs, or steps clear of them. */
    @Test fun the_runebound_behemoth_s_orbs_hurt_who_stays_never_kill_and_put_his_prayers_back() = withRunebound("orbs") { ps, d, r ->
        val p = ps[0]
        // the orbs burst on the eighth tick; he stands where they fell till [after] two ticks before that
        fun run(after: () -> Unit = {}) { while (r.roaring > 0) TestUtils.advanceTicks(1, false); p.skills.lifepoints = 990; r.roar(); repeat(8) { if (it == 6) after(); TestUtils.advanceTicks(1, false) }; assertEquals(0, r.roaring) }
        put(p to d.at(7, 4)); p.skills.lifepoints = 990; val full = p.skills.maximumLifepoints
        repeat(10) {
            p.skills.lifepoints = 990
            p.prayer.reset(); p.skills.prayerPoints = 99.0
            assertTrue(p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC))
            run()
            assertTrue(990 - p.skills.lifepoints in full * 19 / 100 * 4..full * 23 / 100 * 4, "four orbs through prayer: ${990 - p.skills.lifepoints} of $full")
        }
        run(after = { p.properties.teleportLocation = d.at(12, 4) })
        assertEquals(990, p.skills.lifepoints, "run clear")
        run(after = { p.skills.lifepoints = 5 }); assertEquals(1, p.skills.lifepoints, "it never kills"); run(after = { p.skills.lifepoints = 1 }); assertEquals(1, p.skills.lifepoints)
        r.roar()
        TestUtils.advanceTicks(1, false); r.deactivate(p, crystal(d, 0)); assertTrue(r.down(0))
        repeat(8) { TestUtils.advanceTicks(1, false) }
        assertFalse(r.down(0), "his prayers are back"); assertTrue(r.spent(0)); assertFalse(charged(d, 0), "the crystal is still spent")
    }

    @Test fun the_runebound_behemoth_never_tramples_in_the_tick_he_swings() = withRunebound("both") { ps, _, r ->
        val p = ps[0]; var both = 0; val tramples = r.tramples
        repeat(400) {
            feed(p); p.properties.teleportLocation = r.npc.location.transform(2, 2, 0)
            val n = r.swings.values.sum(); val t = r.tramples
            TestUtils.advanceTicks(1, false)
            if (r.swings.values.sum() > n && r.tramples > t) both++
        }
        println("runebound under: ${r.tramples - tramples} tramples, ${r.swings} in 400")
        assertTrue(r.tramples - tramples > 40)
        assertEquals(0, both)
    }

    private fun gapsOf(r: RuneboundBehemoth, ticks: Int, each: () -> Unit): Map<Int, Int> {
        val gaps = HashMap<Int, Int>(); var last = -1
        for (now in 0 until ticks) {
            each()
            val n = r.swings.values.sum(); val busy = r.roars + r.tramples
            TestUtils.advanceTicks(1, false)
            if (r.roars + r.tramples != busy) last = -1
            if (r.swings.values.sum() > n) { if (last >= 0) gaps.merge(now - last, 1, Int::plus); last = now }
        }
        return gaps
    }

    @Test fun the_runebound_behemoth_s_attacks_turn_on_where_one_stands_and_what_one_prays() = withRunebound("fight") { ps, d, r ->
        val p = ps[0]; val n = r.npc
        var worst = 0; var had = 0; var roared = false
        fun each(away: Boolean, prayer: PrayerType?) = {
            feed(p)
            if (prayer != null && prayer !in p.prayer.active) p.prayer.toggle(prayer)
            val at = if (away) n.location.transform(-4, 2, 0).takeIf { d.map.roomAt(it) == n.room && !Bosses.blocked(it) } ?: n.location.transform(8, 2, 0) else n.location.transform(2, -1, 0)
            if (p.location != at && r.roaring == 0) p.properties.teleportLocation = at
            val dealt = p.impactHandler.npcImpactLog[n] ?: 0
            if (!roared && r.roaring == 0) worst = maxOf(worst, dealt - had)
            had = dealt; roared = r.roaring > 0
        }
        for (away in listOf(true, false)) for ((prayer, stops) in listOf(null to null, PrayerType.PROTECT_FROM_MELEE to CombatStyle.MELEE, PrayerType.PROTECT_FROM_MISSILES to CombatStyle.RANGE, PrayerType.PROTECT_FROM_MAGIC to CombatStyle.MAGIC)) {
            p.prayer.reset(); feed(p); r.swings.clear(); val roars = r.roars
            val gaps = gapsOf(r, 900, each(away, prayer))
            println("runebound ${if (away) "away" else "beside"} $prayer: ${r.swings} roars ${r.roars - roars} tramples ${r.tramples} gaps $gaps")
            val may = styles.filter { it != stops && !(away && it == CombatStyle.MELEE) }.toSet()
            assertEquals(may, r.swings.keys.toSet(), "away $away, $prayer")
            assertTrue(gaps.getOrDefault(6, 0) > gaps.values.sum() * 9 / 10 && gaps.keys.minOrNull()!! >= 6, "$gaps")
            assertTrue(r.roars - roars in 6..45, "${r.roars - roars} roars")
        }
        println("runebound most $worst of ${r.most}, all he did ${had}")
        assertTrue(worst in r.most * 8 / 10..r.most, "$worst of ${r.most}")
    }

    @Test fun the_runebound_behemoth_never_roars_while_a_prayer_is_out_and_two_crystals_keep_one_out() = withRunebound("pinned") { ps, d, r ->
        val p = ps[0]
        put(p to d.at(4, 4))
        var turn = 0; var up = 0
        repeat(1500) {
            feed(p)
            if (!r.down(0) && !r.down(2)) { if (r.roaring == 0) { val i = turn; if (!r.spent(i)) { r.deactivate(p, crystal(d, i)); turn = 2 - turn } } }
            if (!r.down(0) && !r.down(2)) up++
            TestUtils.advanceTicks(1, false)
        }
        println("runebound pinned: roars ${r.roars} in 1500, all prayers up $up, swings ${r.swings}")
        assertEquals(0, r.roars); assertTrue(up < 60, "$up")
        assertTrue(r.swings.values.sum() > 200)
    }

    @Test fun the_runebound_behemoth_tramples_at_once_and_roars_at_an_empty_room() = withRunebound("under") { ps, d, r ->
        val p = ps[0]; val n = r.npc
        assertTrue(r.party().isEmpty())
        repeat(400) { TestUtils.advanceTicks(1, false); assertTrue(r.orbs.isEmpty()) }
        println("runebound idle: ${r.idleRoars} in 400")
        assertTrue(r.idleRoars in 4..10 && r.roars == 0, "${r.idleRoars}")
        while (r.roaring > 0) TestUtils.advanceTicks(1, false)
        repeat(20) {
            p.skills.lifepoints = 990; assertTrue(it == 0 || r.tramples > 0)
            while (r.roaring > 0) TestUtils.advanceTicks(1, false)
            repeat(5) { p.properties.teleportLocation = d.home; TestUtils.advanceTicks(1, false) }
            while (r.roaring > 0) TestUtils.advanceTicks(1, false)
            p.skills.lifepoints = 990; val t = r.tramples
            p.properties.teleportLocation = n.location.transform(2, 2, 0)
            TestUtils.advanceTicks(2, false)
            assertEquals(t + 1, r.tramples, "within a tick or two")
            val took = 990 - p.skills.lifepoints
            assertTrue(took >= r.most * 56 / 100 && took <= r.most * 75 / 100 + r.most, "$took of ${r.most}")
        }
        // and leaves its attacker fighting
        while (r.roaring > 0) TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation = d.home; repeat(6) { TestUtils.advanceTicks(1, false) }
        while (r.roaring > 0) TestUtils.advanceTicks(1, false)
        feed(p); p.properties.teleportLocation = n.location.transform(2, 2, 0); TestUtils.advanceTicks(1, false)
        p.attack(n); val t = r.tramples; TestUtils.advanceTicks(1, false)
        repeat(3) { TestUtils.advanceTicks(1, false) }
        assertTrue(r.tramples >= t && r.tramples > 20 && p.properties.combatPulse.isAttacking, "still fighting him")
    }

    @Test fun the_runebound_behemoth_notices_one_five_tiles_off_on_every_side() = withRunebound("notice") { ps, d, r ->
        val p = ps[0]; val n = r.npc
        for ((x, y) in listOf(-5 to 2, 9 to 2, 2 to -5, 2 to 7)) {
            p.properties.teleportLocation = d.home; TestUtils.advanceTicks(3, false)
            while (r.roaring > 0) TestUtils.advanceTicks(1, false)
            n.properties.combatPulse.stop(); n.properties.teleportLocation = d.at(6, 8)
            TestUtils.advanceTicks(1, false)
            feed(p); put(p to d.at(6 + x, 8 + y))
            var ticks = 0
            while (r.target() !== p && ticks++ < 60) { feed(p); TestUtils.advanceTicks(1, false) }
            assertTrue(ticks < 60, "$x,$y")
        }
    }

    /** A party of three about him, each trading blows; two crystals keep his melee and magic prayers down by turns. */
    @Test fun the_runebound_behemoth_fought_to_the_kill_by_a_party() = withRunebound("kill", mates = 2) { ps, d, r ->
        val n = r.npc
        val tiles = listOf(2 to -1, -1 to 2, 5 to 2)
        var ticks = 0; var turn = 0
        while (n.skills.lifepoints > 0 && ticks < 4000) {
            for ((i, p) in ps.withIndex()) {
                feed(p)
                val at = n.location.transform(tiles[i].first, tiles[i].second, 0)
                if (p.location != at) p.properties.teleportLocation = at
            }
            if (ticks % 100 < 50 && r.roaring == 0 && !r.spent(turn) && (0..2).none { r.down(it) }) { r.deactivate(ps[0], crystal(d, turn)); turn = 2 - turn }
            if (r.down(0) && ticks % 5 == 0) for (p in ps) hit(r, p, CombatStyle.MELEE, 4).let { s -> if (s.estimatedHit > 0) n.impactHandler.manualHit(p, s.estimatedHit, HitsplatType.NORMAL) }
            TestUtils.advanceTicks(1, false); ticks++
        }
        println("runebound party: ${n.name} level ${n.definition.combatLevel}, ${n.skills.maximumLifepoints} life points in $ticks ticks, swings ${r.swings}, roars ${r.roars}, tramples ${r.tramples}, dealt ${ps.map { it.impactHandler.npcImpactLog[n] }}")
        assertTrue(n.skills.lifepoints <= 0)
        repeat(12) { ps.forEach(::feed); TestUtils.advanceTicks(1, false) }
        assertTrue(d.cleared, "the fight is over"); assertEquals(0, r.orbs.size)
    }

    @Test fun the_runebound_behemoth_s_room_whichever_way_it_is_turned() {
        for (turns in 0..3) withRunebound("rturn$turns", turns = turns) { ps, d, r ->
            for (i in 0..2) assertTrue(charged(d, i), "crystal $i, turned $turns times")
            val n = r.npc.location
            val cover = (0..4).flatMap { x -> (0..4).map { y -> n.transform(x, y, 0) } }.toSet()
            assertEquals((6..10).flatMap { x -> (8..12).map { y -> d.at(x, y) } }.toSet(), cover, "on his own spot, turned $turns times")
            for (l in cover) assertFalse(Bosses.beset(l))
            // a crystal between them: no shot passes
            val behind = d.at(1, 2); val front = d.at(4, 2)
            assertFalse(core.game.node.entity.combat.CombatSwingHandler.isProjectileClipped(front, behind, false), "behind the mage's crystal, turned $turns times")
        }
    }

    @Test fun the_runebound_behemoth_s_numbers_animations_and_words() {
        val lp = ArrayList<Int>()
        for (step in 0..14) {
            val all = (0..7).map { core.game.node.entity.npc.NPC.create(Dg.npc634(RuneboundBehemoth.LOOKS + 15 * it + step), core.game.world.map.Location.create(3200, 3200, 0)).also { n -> n.initConfig() } }
            assertEquals(1, all.map { n -> n.properties.bonuses.toList() + (0..6).map { n.skills.getStaticLevel(it) } + n.skills.maximumLifepoints + n.definition.combatLevel }.distinct().size, "nothing but his look differs by prayer")
            for (n in all) { assertEquals(6, n.properties.attackSpeed); assertTrue(n.isPoisonImmune); assertEquals(Dg.seq(14422), n.properties.defenceAnimation.id); assertEquals(Dg.seq(14425), n.properties.deathAnimation.id) }
            lp += all[0].skills.maximumLifepoints
        }
        assertEquals(listOf(202, 293, 1106, 1255), listOf(0, 1, 9, 11).map { lp[it] }, "2010-11's at levels 99, 145, 397 and 437, over ten"); assertEquals(lp.sorted(), lp)
        assertEquals(15, RuneboundBehemoth.MOST.size)
        fun sounds(a: Int) = core.cache.def.impl.AnimationDefinition.forId(Dg.seq(a)).handledSounds?.filterNotNull()?.map { it[0] shr 8 }.orEmpty()
        for ((a, x) in listOf(14423 to 8901, 14424 to 9597, 14427 to 9593, 14426 to 9599, 14428 to 9603, 14430 to 9595, 14425 to 9586, 14431 to 9588, 14432 to 9589, 14433 to 9598)) assertTrue(x in sounds(a), "$a's sound")
        for (x in listOf(8901, 9586, 9587, 9588, 9589) + (9592..9599) + listOf(9602, 9603, 9604)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(x, 0), "sound $x")
        for (g in listOf(2394, 2395, 2396, 2414, 2417, 2769, 2770, 2771, 2773)) assertTrue(Dg.spot(g) > 0)
        withRunebound("rwords") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.startsWith("The runebound behemoth is a beast enhanced by mages.")) }
    }

    /** The Gravecreeper left to himself in his room (turned [turns] times; any turn: null) with a party of 1 + [mates] of level 99 but for Defence, who do not fight back. */
    private fun withGrave(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, Gravecreeper) -> Unit) {
        val seed = (0L..10_000L).first { Dungeon.pickBoss(47, it) == Boss.GRAVECREEPER && (turns == null || turnsOf(Boss.GRAVECREEPER, it, 1 + mates) == turns) }
        val ps = (0..mates).map { TestUtils.getMockPlayer("dggr-$tag-$it") }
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
            body(ps, d, d.bossMonster!!.fight as Gravecreeper)
        } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }
    private fun dealt(p: Player, g: Gravecreeper) = p.impactHandler.npcImpactLog[g.npc] ?: 0
    /** Still, and at nobody: what a test then has him do is all he does. */
    private fun Gravecreeper.quiet() { npc.isAggressive = false; npc.isWalks = false; npc.setNeverWalks(true); npc.walkingQueue.reset(); npc.properties.isRetaliating = false; stopFighting(); TestUtils.advanceTicks(2, false) }
    /** He has [lp] left; the tick he then starts to burrow. */
    private fun Gravecreeper.down(lp: Int) { npc.skills.lifepoints = lp; TestUtils.advanceTicks(1, false) }
    private fun Gravecreeper.till(what: String, done: (Gravecreeper) -> Boolean): Int = (0..40).first { if (done(this)) true else { TestUtils.advanceTicks(1, false); false } }.also { assertTrue(done(this), what) }

    @Test fun the_gravecreeper_throws_his_axe_from_afar_and_swings_his_sword_beside_and_burns_the_ground() = withGrave("rate") { ps, d, g ->
        val p = ps[0]; val ticks = 3000
        fun fight(beside: Boolean): List<Int> {
            val had = listOf(g.swords, g.axes, g.burnt); var acts = had.sum(); var last = -1; val gaps = HashMap<Int, Int>(); var worst = 0; var dealt = dealt(p, g); var out = 0
            for (now in 0 until ticks) {
                feed(p)
                // out of his fire's way; an axe thrown from afar may land with the sword's next swing, so the most is taken once back
                val to = if (beside) listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1).firstNotNullOf { (x, y) -> Bosses.step(g.npc.location, x, y) } else d.at(7, 13)
                if (g.fire != null && beside) p.properties.teleportLocation = d.at(12, 12) else if (p.location != to && (!beside || Bosses.gap(g.npc, p.location) != 1)) p.properties.teleportLocation = to
                TestUtils.advanceTicks(1, false)
                (g.swords + g.axes + g.burnt).let { if (it > acts) { assertEquals(acts + 1, it); if (last >= 0) gaps.merge(now - last, 1, Int::plus); last = now; acts = it } }
                dealt(p, g).let { out = if (g.fire == null) out + 1 else 0; if (out > 8) worst = maxOf(worst, it - dealt); dealt = it }
            }
            val n = listOf(g.swords, g.axes, g.burnt).zip(had) { a, b -> a - b }
            println("grave rate beside=$beside: sword axe burn $n gaps $gaps worst $worst of ${g.most} at ${g.npc.location}")
            assertTrue(gaps.getValue(4) > gaps.values.sum() * 9 / 10 && gaps.keys.min() == 4, "$gaps")
            assertTrue(worst in g.most * 3 / 4..g.most, "$worst of ${g.most}")
            return n
        }
        put(p to d.at(7, 13))
        val spot = g.npc.location
        val (s, a, b) = fight(false)
        assertEquals(0, s); assertTrue(a > 550); assertTrue(b in 45..110, "$b burns")
        assertTrue(Bosses.gap(g.npc, p.location) > 4, "he comes only to where he can throw from: ${g.npc.location} from $spot")
        val (s2, a2, b2) = fight(true)
        assertTrue(s2 > 100 && a2 > 100, "both beside him: $s2 $a2"); assertTrue(b2 > 35)
        assertEquals(0, g.burrows)
    }

    @Test fun protect_from_melee_stops_the_gravecreeper_s_sword_and_missiles_some_of_his_axe() = withGrave("prays") { ps, _, g ->
        val p = ps[0]; g.quiet()
        for ((prayer, style, kept) in listOf(Triple(PrayerType.PROTECT_FROM_MELEE, CombatStyle.MELEE, 0), Triple(PrayerType.PROTECT_FROM_MISSILES, CombatStyle.RANGE, 6))) {
            p.prayer.reset(); feed(p); assertTrue(p.prayer.toggle(prayer))
            for (st in listOf(CombatStyle.MELEE, CombatStyle.RANGE)) {
                val s = BattleState(g.npc, p).apply { this.style = st; estimatedHit = 10 }
                st.swingHandler.adjustBattleState(g.npc, p, s)
                assertEquals(if (st == style) kept else 10, s.estimatedHit, "$st through $prayer")
            }
        }
    }

    @Test fun the_gravecreeper_s_burn_puts_prayers_out_once_and_burns_for_twenty_ticks() = withGrave("burn", mates = 1) { ps, d, g ->
        val (p, q) = ps; g.quiet()
        put(p to g.npc.location.transform(1, 1, 0), q to g.npc.location.transform(2, 0, 0))
        for (x in ps) assertTrue(x.prayer.toggle(PrayerType.PROTECT_FROM_MELEE))
        val had = ps.map { dealt(it, g) }
        g.burn()
        TestUtils.advanceTicks(1, false)
        assertTrue(p.prayer.active.isNotEmpty(), "a tick to get out of it")
        TestUtils.advanceTicks(1, false)
        assertTrue(p.prayer.active.isEmpty()); assertFalse(q.prayer.active.isEmpty(), "two squares off: ${q.location} ${g.fire}")
        assertTrue(p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE), "they may be put on again")
        var hits = 1; var sum = dealt(p, g); var points = p.skills.prayerPoints; var lost = 0.0; var ticks = 1
        while (g.fire != null) {
            TestUtils.advanceTicks(1, false); ticks++
            dealt(p, g).let { if (it > sum) { hits++; assertTrue(it - sum <= g.most) }; sum = it }
            lost += points - p.skills.prayerPoints; points = p.skills.prayerPoints
        }
        println("grave burn: $hits hits, ${sum - had[0]} life points, $lost prayer in $ticks ticks")
        assertEquals(Gravecreeper.BURNS / 2, hits, "every other tick, through prayer"); assertTrue(lost >= 2.0 * (hits - 1))
        assertTrue(PrayerType.PROTECT_FROM_MELEE in p.prayer.active, "only as it caught")
        assertEquals(had[1], dealt(q, g))
        val after = dealt(p, g); TestUtils.advanceTicks(6, false); assertEquals(after, dealt(p, g), "out")
    }

    /** Fought to the end by hand, over and over, in every turn of the room and by parties of one to three. */
    @Test fun the_gravecreeper_burrows_three_times_and_falls_to_a_hit_of_one() {
        val lit = HashMap<Int, ArrayList<Int>>()
        for (round in 0 until 12) withGrave("kill$round", mates = round % 3, turns = round % 4) { ps, d, g ->
            assertEquals(d.at(5, 5), g.npc.location); assertFalse(Bosses.beset(g.npc.location))
            ps.forEachIndexed { i, p -> put(p to d.at(6, 4 + i)); for (s in 0..6) p.skills.setStaticLevel(s, 99) }
            val max = g.npc.skills.maximumLifepoints; val at = ArrayList<Int>(); val under = ArrayList<Int>(); var ticks = 0; var seen = 0; var phase = g.phase; var began = 0; var lp = max
            val pieces = (0..10).map { DungeonDrops.id(DungeonDrops.BOSS.getValue("Gravecreeper")(it)) }.toSet()
            while (!d.cleared && ticks++ < 4000) {
                for (p in ps) { feed(p); if (g.phase == Gravecreeper.Phase.FIGHTS && p.properties.combatPulse.getVictim() !== g.npc) p.attack(g.npc) }
                TestUtils.advanceTicks(1, false)
                if (g.burrows > seen) { seen = g.burrows; at += g.npc.skills.lifepoints; began = ticks }
                val now = g.npc.skills.lifepoints
                if (g.phase != Gravecreeper.Phase.FIGHTS) { assertTrue(now > 0); assertFalse(g.npc.isAttackable(ps[0], CombatStyle.MELEE, false)) }
                if (now < 1 && lp > 0) { assertEquals(3, g.burrows); assertEquals(1, lp, "the last hit") }
                lp = now
                if (g.phase == Gravecreeper.Phase.RISES && phase != g.phase) { lit.getOrPut(ps.size) { ArrayList() } += g.glowing.size; assertTrue(g.glowing.isNotEmpty() || g.pools.size == 16, "one at least") }
                if (g.phase == Gravecreeper.Phase.FIGHTS && phase != g.phase) { under += ticks - began; assertTrue(g.glowing.isEmpty()); assertFalse(g.npc.isInvisible)
                    assertTrue(RegionManager.getObject(g.npc.location.x, g.npc.location.y, g.npc.location.z, type = 22) != null, "up at a plinth") }
                phase = g.phase
            }
            println("grave kill $round: ${ps.size} fighters, $max life points, $ticks ticks, burrows at $at lasting $under, ${g.swords} ${g.axes} ${g.burnt}")
            assertTrue(d.cleared); assertEquals(3, g.burrows)
            assertTrue(at.last() == 1 && at.size in 2..3 && at.first() * 3 <= max * 2, "$at of $max"); assertTrue(under.all { it in 11..15 }, "$under")
            assertEquals(1, core.game.node.item.GroundItemManager.getItems().count { it.id in pieces && d.map.roomAt(it.location) == d.layout.boss })
            assertTrue(g.pools.isEmpty() && g.fire == null, "the ground is out")
            for (x in 0..3) for (y in 0..3) { assertNotNull(g.plinth(x, y)); assertNotNull(g.tomb(x, y)) }
        }
        println("grave lit $lit")
        for (n in 1..3) assertTrue(lit.getValue(n).filterIndexed { i, _ -> i % 3 == 0 }.average() in 0.75 * n..6.5 * n, "a plinth in five a player: $lit") // four burrows each: a right rate falls outside once in 7,500 runs
    }

    @Test fun a_blessing_saves_its_plinth_and_brings_the_gravecreeper_up() = withGrave("bless", mates = 2) { ps, d, g ->
        val p = ps[0]; g.quiet()
        ps.forEach { put(it to d.at(7, 0)) }
        g.down(g.npc.skills.maximumLifepoints / 2)
        assertEquals(1, g.burrows)
        g.till("under") { it.phase == Gravecreeper.Phase.UNDER }
        assertTrue(g.npc.isInvisible)
        assertTrue(g.glowing.size >= 2)
        for ((x, y) in g.glowing) {
            assertTrue(Dg.loc601(g.tomb(x, y)!!.id) in Gravecreeper.LIT_TOMBS, "it has its Cleanse")
            assertEquals("cleanse", g.tomb(x, y)!!.definition.options.first { it != null }.lowercase())
        }
        val (x, y) = g.glowing.first(); val tomb = g.tomb(x, y)!!; val plinth = g.plinth(x, y)!!.id; val n = g.glowing.size
        val points = p.skills.prayerPoints; val lp = p.skills.lifepoints
        g.cleanse(p, tomb)
        assertEquals(points - 5, p.skills.prayerPoints); assertEquals(lp, p.skills.lifepoints)
        assertFalse(x to y in g.glowing); assertEquals(n - 1, g.glowing.size)
        assertNotEquals(plinth, g.plinth(x, y)!!.id); assertFalse(Dg.loc601(g.tomb(x, y)!!.id) in Gravecreeper.LIT_TOMBS)
        TestUtils.advanceTicks(1, false)
        assertEquals(Gravecreeper.Phase.RISES, g.phase); assertFalse(g.npc.isInvisible)
        // without prayer, life points
        val (i, j) = g.glowing.first()
        p.skills.prayerPoints = 1.5
        g.cleanse(p, g.tomb(i, j)!!)
        assertEquals(0.0, p.skills.prayerPoints); assertEquals(lp - 4, p.skills.lifepoints)
        val left = g.glowing.toSet()
        g.till("out") { it.phase == Gravecreeper.Phase.FIGHTS }
        assertEquals(left, g.pools.toSet(), "the rest burst"); assertTrue(g.glowing.isEmpty())
        for ((a, b) in left) assertFalse(Dg.loc601(g.tomb(a, b)!!.id) in Gravecreeper.LIT_TOMBS, "past blessing")
    }

    @Test fun a_tomb_hurts_whoever_is_near_as_it_bursts_and_its_pool_stays() {
        var near = 0; var burns = 0
        for (round in 0 until 16) withGrave("burst$round", mates = 2, turns = round % 4) { ps, d, g ->
            val (p, q, r) = ps; g.quiet()
            put(p to d.at(7, 0), q to d.at(7, 0), r to d.at(7, 0))
            g.down(g.npc.skills.maximumLifepoints / 2)
            g.till("rises") { it.phase == Gravecreeper.Phase.RISES }
            val b = d.map.roomBase(d.layout.boss)
            // beside the tomb and off its plinth; in a recess a square from a tomb, if one is lit there
            val beside = g.glowing.flatMap { (x, y) -> (-2..2).flatMap { i -> (-2..2).map { j -> g.tomb(x, y)!!.location.transform(i, j, 0) } } }.firstOrNull { l -> !Bosses.blocked(l) && l.x - b.x in 2..13 && l.y - b.y in 2..13 && g.glowing.none { (i, j) -> AbandonedBosses.near(l, g.plinthAt(i, j), 1) } && g.glowing.any { (i, j) -> AbandonedBosses.near(l, g.tomb(i, j)!!.location, 2) } } ?: return@withGrave
            put(p to beside, q to d.at(7, 0))
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); val had = ps.map { dealt(it, g) }
            assertTrue(p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC))
            g.till("out") { it.phase == Gravecreeper.Phase.FIGHTS }
            TestUtils.advanceTicks(1, false)
            val hit = dealt(p, g) - had[0]
            assertTrue(hit in 1..10, "through prayer: $hit"); near++
            assertEquals(had[1], dealt(q, g), "the way in is safe")
            assertTrue(p.prayer.active.isNotEmpty(), "a burst puts no prayer out")
            // the pool, long after
            TestUtils.advanceTicks(60, false)
            val (i, j) = g.pools.first(); put(r to g.plinthAt(i, j).let { it }); val before = dealt(r, g); r.skills.prayerPoints = 99.0
            TestUtils.advanceTicks(20, false)
            assertTrue(dealt(r, g) - before in 10..11 * g.most); assertTrue(r.skills.prayerPoints <= 99 - 18.0, "${r.skills.prayerPoints}"); burns++
            assertTrue(Dg.loc601(g.plinth(i, j)!!.id)!! > 0)
        }
        println("grave bursts $near"); assertTrue(near >= 8 && near == burns, "$near")
    }

    @Test fun a_hit_on_the_gravecreeper_gives_double_experience() = withGrave("xp") { ps, _, g ->
        val p = ps[0]; g.quiet(); val got = HashMap<CombatStyle, ArrayList<Double>>()
        for (style in listOf(CombatStyle.MELEE, CombatStyle.RANGE)) for ((foe, times) in listOf(g.npc to 2, core.game.node.entity.npc.NPC(1, p.location) to 1)) {
            p.properties.attackStyle = core.game.node.entity.combat.equipment.WeaponInterface.AttackStyle(if (style == CombatStyle.MELEE) core.game.node.entity.combat.equipment.WeaponInterface.STYLE_AGGRESSIVE else core.game.node.entity.combat.equipment.WeaponInterface.STYLE_RANGE_ACCURATE, 0)
            p.skills.setStaticLevel(Skills.STRENGTH, 50); p.skills.setStaticLevel(Skills.RANGE, 50)
            val of = if (style == CombatStyle.MELEE) Skills.STRENGTH else Skills.RANGE
            val s = BattleState(p, foe).apply { this.style = style; estimatedHit = 10 }
            val had = p.skills.getExperience(of)
            core.game.node.entity.combat.CombatSwingHandler.EXPERIENCE_MOD = 4.0
            style.swingHandler.addExperience(p, foe, s)
            got.getOrPut(style) { ArrayList() } += (p.skills.getExperience(of) - had) / times
        }
        for ((style, l) in got) { assertTrue(l[1] > 0); assertEquals(l[1], l[0], 0.2, "$style, twice as much as from another") }
        // a spell's share the core leaves out
        val s = BattleState(p, g.npc).apply { style = CombatStyle.MAGIC; spell = core.game.node.entity.player.link.SpellBookManager.SpellBook.MODERN.getSpell(1) as? core.game.node.entity.combat.spell.CombatSpell ?: content.skill.magic.BindSpell(); estimatedHit = 3 }
        core.game.node.entity.combat.CombatSwingHandler.EXPERIENCE_MOD = 4.0
        g.hit(s)
        assertEquals(8.0, core.game.node.entity.combat.CombatSwingHandler.EXPERIENCE_MOD)
        core.game.node.entity.combat.CombatSwingHandler.EXPERIENCE_MOD = 4.0
    }

    @Test fun the_gravecreeper_s_numbers_animations_and_words() {
        val steps = listOf(532, 533) + (11708..11720)
        val all = steps.map { core.game.node.entity.npc.NPC.create(Dg.npc634(it), core.game.world.map.Location.create(3200, 3200, 0)).also { n -> n.initConfig() } }
        val lp = all.map { it.skills.maximumLifepoints }
        assertEquals(listOf(250, 320), lp.take(2), "2,500 of 2011's at level 150, 3,200 at 174"); assertEquals(lp.sorted(), lp)
        val most = all.map { Gravecreeper.most(it.definition.combatLevel) }
        assertEquals(listOf(15, 15), most.take(2)); assertEquals(32, Gravecreeper.most(553)); assertEquals(most.sorted(), most)
        for (n in all) {
            assertEquals(4, n.properties.attackSpeed)
            val b = n.properties.bonuses
            assertTrue(b[8] < b[6] && b[6] < b[7] && b[7] < b[5] && b[5] < b[9], "weakest to magic, then slashes")
            for ((a, x) in listOf(n.properties.defenceAnimation to 14501, n.properties.deathAnimation to 14500, n.properties.attackAnimation to 14503)) assertEquals(Dg.seq(x), a.id)
        }
        for ((a, ticks) in listOf(14503 to 2, 14504 to 1, 14506 to 6, 14507 to 2, 14509 to 2, 14451 to 3, 14508 to 2, 14510 to 2, 14511 to 2))
            assertEquals(ticks, core.cache.def.impl.AnimationDefinition.forId(Dg.seq(a)).cycles.let { Math.round(it / 30.0).toInt() }, "animation $a's ticks")
        for (g in listOf(133, 175, 301, 2320, 2750, 2751, 2752, 2753)) assertTrue(Dg.spot(g) > 0, "spot $g")
        for (x in listOf(9685, 9686, 9691, 9692, 9693, 9696, 9697, 9701)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(x, 0), "sound $x")
        assertEquals(9685, MonsterSounds.attack("Gravecreeper", CombatStyle.RANGE)!!.id)
        assertTrue(MonsterSounds.voiced(Bosses.anim(14503))); assertFalse(MonsterSounds.voiced(Bosses.anim(14504)))
        withGrave("words") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.contains("If you don't bless these chosen graves before he rises again")) }
    }

    @Test fun the_gravecreeper_follows_the_floor_from_his_lowest_step() {
        val top = Monsters.level(Int.MAX_VALUE, DungeonSettings(47, 6, DungeonSize.MEDIUM, Floors.MAX_PARTY)) * 3 / 2
        val levels = (1..top).map { core.cache.def.impl.NPCDefinition.forId(Monsters.pick("Gravecreeper", it)!!).combatLevel }.distinct()
        assertEquals(listOf(150, 174, 209), levels, "an Occult floor's levels, to its most ($top)")
    }

    private fun withLord(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, Necrolord) -> Unit) =
        fought(Boss.NECROLORD, "necro$tag", mates, turns) { ps, d, f -> body(ps, d, f as Necrolord) }
    private fun dealt(p: Player, n: core.game.node.entity.npc.NPC) = p.impactHandler.npcImpactLog[n] ?: 0
    /** At his place by the hands, and at nobody. */
    private fun Necrolord.quiet(d: Dungeon, p: Player) {
        put(p to d.at(7, 3)); (0..30).first { TestUtils.advanceTicks(1, false); posted }
        npc.isAggressive = false; npc.properties.isRetaliating = false; stopFighting(); TestUtils.advanceTicks(6, false)
        minions.toList().forEach { it.finalizeDeath(p) }; TestUtils.advanceTicks(1, false)
    }
    private fun bow(p: Player) { p.equipment.replace(core.game.node.item.Item(861), 3); p.equipment.replace(core.game.node.item.Item(892, 10_000), 13); p.properties.updateDefenceAnimation() }
    private fun DungeonMonster.still() { isAggressive = false; isWalks = false; isNeverWalks = true; walkingQueue.reset(); properties.combatPulse.stop(); properties.isRetaliating = false }

    @Test fun the_necrolord_waits_at_the_far_side_and_comes_up_to_the_hands_for_good() {
        for (turn in 0..3) withLord("walk$turn", turns = turn) { ps, d, n ->
            val p = ps[0]; val seen = HashSet<core.game.world.map.Location>()
            repeat(60) { TestUtils.advanceTicks(1, false); seen += n.npc.location }
            assertFalse(n.posted, "nobody is in yet"); assertTrue(seen.size > 1, "he walks about")
            val hands = Necrolord.POSTS.map { (x, y) -> d.at(x, y) }
            put(p to d.at(4, 4))
            val took = (1..20).first { TestUtils.advanceTicks(1, false); n.posted }
            val at = n.npc.location
            println("necro walk turn $turn: $took ticks to $at of ${seen.size} tiles seen")
            assertTrue(at in hands, "$at is by the hands")
            assertEquals(hands.minOf { it.getDistance(p.location) }, at.getDistance(p.location), 1.5, "before who came in")
            for (x in listOf(12 to 1, 3 to 7, 7 to 8, 11 to 9)) { put(p to d.at(x.first, x.second)); repeat(15) { feed(p); TestUtils.advanceTicks(1, false); assertEquals(at, n.npc.location, "he stays") } }
        }
    }

    @Test fun the_necrolord_attacks_every_five_ticks_now_and_then_one_off_and_does_each_of_his_spells() = withLord("rate") { ps, d, n ->
        val p = ps[0]; put(p to d.at(7, 3)); val ticks = 4000
        var acts = 0; var last = -1; val gaps = HashMap<Int, Int>(); var most = 0
        for (now in 0 until ticks) {
            feed(p); if (p.location != d.at(7, 3)) p.properties.teleportLocation = d.at(7, 3)
            n.minions.toList().forEach { it.finalizeDeath(p) }
            TestUtils.advanceTicks(1, false)
            most = maxOf(most, n.minions.size)
            n.cast.values.sum().let { if (it > acts) { assertEquals(acts + 1, it); if (last >= 0) gaps.merge(now - last, 1, Int::plus); last = now; acts = it } }
        }
        println("necro rate: ${n.cast} raised ${n.raised} gaps $gaps dealt ${dealt(p, n.npc)} at ${n.npc.definition.combatLevel}")
        val all = gaps.values.sum()
        assertEquals(setOf(4, 5, 6), gaps.keys)
        assertTrue(gaps.getValue(5) in all * 65 / 100..all * 85 / 100, "$gaps"); assertTrue(minOf(gaps.getValue(4), gaps.getValue(6)) > all / 16, "$gaps")
        assertEquals(.5, n.cast.getValue(Necrolord.Spell.WAVE) / acts.toDouble(), .08)
        for (s in listOf(Necrolord.Spell.BIND, Necrolord.Spell.WEARY)) assertEquals(.25, n.cast.getValue(s) / acts.toDouble(), .07, "$s")
        assertEquals(.1, n.raised / acts.toDouble(), .05); assertEquals(1, most, "one for a party of one")
    }

    @Test fun protect_from_magic_stops_the_necrolord_s_wave_and_neither_of_the_others() = withLord("prays") { ps, d, n ->
        val p = ps[0]; put(p to d.at(7, 3)); n.quiet(d, p); n.npc.isAggressive = true
        val by = HashMap<Necrolord.Spell, ArrayList<Int>>(); var had = HashMap(n.cast); var spell: Necrolord.Spell? = null; var sum = dealt(p, n.npc)
        repeat(4000) {
            feed(p); if (PrayerType.PROTECT_FROM_MAGIC !in p.prayer.active) p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            n.minions.toList().forEach { it.finalizeDeath(p) }
            TestUtils.advanceTicks(1, false)
            dealt(p, n.npc).let { if (it > sum) by.getOrPut(spell!!) { ArrayList() } += it - sum; sum = it }
            Necrolord.Spell.values().firstOrNull { (n.cast[it] ?: 0) > (had[it] ?: 0) }?.let { spell = it; had = HashMap(n.cast) }
        }
        println("necro prays: most ${n.most} " + by.mapValues { (_, l) -> "${l.size}x ${l.min()}-${l.max()}" })
        assertFalse(Necrolord.Spell.WAVE in by, "the wave is stopped whole")
        for (s in listOf(Necrolord.Spell.BIND, Necrolord.Spell.WEARY)) { assertTrue(by.getValue(s).size > 120, "$s"); assertEquals(1 to n.most, by.getValue(s).let { it.min() to it.max() }, "$s") }
    }

    @Test fun the_necrolord_s_wave_hurts_up_to_his_most_without_prayer() = withLord("wave") { ps, d, n ->
        val p = ps[0]; put(p to d.at(7, 3)); n.quiet(d, p); n.npc.isAggressive = true
        var worst = 0; var sum = dealt(p, n.npc)
        repeat(3000) { feed(p); n.minions.toList().forEach { it.finalizeDeath(p) }; TestUtils.advanceTicks(1, false); dealt(p, n.npc).let { worst = maxOf(worst, it - sum); sum = it } }
        println("necro wave: worst $worst of ${n.most}")
        assertEquals(n.most, worst)
    }

    @Test fun the_necrolord_s_bind_and_weary_blast_hit_the_nine_tiles_they_were_aimed_at_and_who_moves_off_feels_nothing() = withLord("spot", mates = 2) { ps, d, n ->
        val (p, q, r) = ps; n.quiet(d, p)
        for (bind in listOf(true, false)) for (moves in listOf(false, true)) {
            put(p to d.at(7, 4), q to d.at(8, 5), r to d.at(9, 4))
            for (x in ps) { feed(x); x.timers.removeTimer<Frozen>(); x.timers.removeTimer<core.game.system.timer.impl.FrozenImmunity>(); x.settings.runEnergy = 80.0; x.prayer.reset(); assertTrue(x.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)) }
            val had = ps.map { dealt(it, n.npc) }
            n.blast(p, bind)
            if (moves) put(p to d.at(4, 2))
            var land = 0
            val took = (1..8).firstOrNull { TestUtils.advanceTicks(1, false); land = it; dealt(q, n.npc) > had[1] }
            val now = ps.mapIndexed { i, x -> dealt(x, n.npc) - had[i] }
            println("necro spot bind=$bind moves=$moves: lands after $land, hits $now energy ${ps.map { it.settings.runEnergy }}")
            assertNotNull(took); assertEquals(!moves, now[0] > 0); assertTrue(now[1] in 1..n.most); assertEquals(0, now[2], "two squares off")
            for ((x, felt) in listOf(p to !moves, q to true, r to false)) {
                assertEquals(bind && felt, hasTimerActive<Frozen>(x))
                assertEquals(!bind && felt, x.settings.runEnergy < 60, "${x.settings.runEnergy}")
            }
        }
        // held eight ticks, then free
        put(p to d.at(7, 4)); p.timers.removeTimer<core.game.system.timer.impl.FrozenImmunity>(); n.blast(p, true)
        while (!hasTimerActive<Frozen>(p)) TestUtils.advanceTicks(1, false)
        val held = (1..20).first { TestUtils.advanceTicks(1, false); !hasTimerActive<Frozen>(p) }
        println("necro spot: held $held ticks"); assertEquals(Necrolord.HOLD.toDouble(), held.toDouble(), 1.0)
    }

    @Test fun the_necrolord_raises_a_minion_a_player_of_his_own_step_on_their_side_and_again_while_they_live() {
        for (mates in listOf(0, 2)) for (turn in if (mates == 0) 0..3 else 0..0) withLord("raise$mates$turn", mates, turn) { ps, d, n ->
            n.quiet(d, ps[0])
            repeat(30) { set ->
                n.raise(); repeat(3) { TestUtils.advanceTicks(1, false) }
                val before = n.minions.size
                (1..3).firstOrNull { TestUtils.advanceTicks(1, false); n.minions.size > before }
                assertEquals(before + ps.size, n.minions.size, "set $set")
                val new = n.minions.takeLast(ps.size)
                assertEquals(new.size, new.map { it.location }.distinct().size)
                for (m in new) {
                    m.still()
                    assertEquals("Skeletal minion", m.name.trim())
                    assertEquals(Dg.id634(n.npc.id)!! - Necrolord.FIRST, Dg.id634(m.id)!! - Necrolord.Minion.FIRST, "his own step")
                    assertTrue((2..13).any { x -> (1..8).any { y -> d.at(x, y) == m.location } }, "on their side: ${m.location}")
                }
                if (set % 3 == 2) { n.minions.toList().forEach { it.finalizeDeath(ps[0]) }; TestUtils.advanceTicks(1, false) }
            }
            assertTrue((0..15).none { x -> (1..8).any { y -> RegionManager.getClippingFlag(d.at(x, y)) == 0x100 } }, "their tiles are open again")
        }
    }

    @Test fun a_minion_is_fast_goes_through_prayer_in_part_and_gives_no_experience() = withLord("minion") { ps, d, n ->
        val p = ps[0]; n.quiet(d, p); put(p to d.at(7, 3))
        n.raise(); repeat(5) { TestUtils.advanceTicks(1, false) }
        val m = n.minions.single(); val hits = ArrayList<Int>(); var sum = dealt(p, m); var last = -1; val gaps = HashMap<Int, Int>()
        for (pray in listOf(false, true)) {
            if (pray) { feed(p); p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); repeat(4) { TestUtils.advanceTicks(1, false) }; sum = dealt(p, m); last = -1 } // a swing begun before it
            hits.clear()
            repeat(1500) { t ->
                feed(p); if (pray && p.prayer.active.isEmpty()) p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
                TestUtils.advanceTicks(1, false)
                dealt(p, m).let { if (it > sum) { hits += it - sum; if (last >= 0) gaps.merge(t - last, 1, Int::plus); last = t }; sum = it }
            }
            println("necro minion pray=$pray: ${hits.size} hits to ${hits.max()} gaps ${gaps.toSortedMap().entries.take(5)} at level ${m.definition.combatLevel}")
            assertTrue(hits.size > 300, "very accurate"); assertEquals(3, gaps.keys.min())
            assertTrue(gaps.keys.all { it % 3 == 0 }, "$gaps")
            val full = MOST_MINION[Dg.id634(m.id)!! - Necrolord.Minion.FIRST]
            assertEquals(if (pray) (full * .6).toInt() else full, hits.max(), "of $full")
        }
        p.prayer.reset(); m.still()
        fun xp() = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE).map { p.skills.getExperience(it) }
        for (bowed in listOf(false, true)) {
            if (bowed) bow(p) else p.equipment.clear()
            for (s in 0..6) p.skills.setStaticLevel(s, 90)
            n.minions.toList().forEach { it.finalizeDeath(p) }
            n.raise(); repeat(5) { TestUtils.advanceTicks(1, false) }
            val foe = n.minions.single(); foe.still(); val had = xp()
            val took = (1..300).firstOrNull { feed(p); if (p.properties.combatPulse.getVictim() !== foe) p.attack(foe); TestUtils.advanceTicks(1, false); foe !in n.minions }
            println("necro minion xp bow=$bowed: dead in $took ticks")
            assertNotNull(took); assertEquals(had, xp(), "no experience")
        }
    }
    /** 113, 147 and 181 of the old life points at his first three steps (the wiki, 2011), 34 a step on. */
    private val MOST_MINION = (0..14).map { (113 + 34 * it) / 10 }

    @Test fun a_minion_in_the_way_stops_walkers_and_arrows() = withLord("way") { ps, d, n ->
        val p = ps[0]; n.quiet(d, p); bow(p); val at = n.npc.location
        val (hx, hy) = Necrolord.POSTS.first { (x, y) -> d.at(x, y) == at }
        put(p to d.at(hx, 3))
        assertTrue(n.npc.isAttackable(p, CombatStyle.RANGE, false))
        n.raise(); repeat(5) { TestUtils.advanceTicks(1, false) }
        val m = n.minions.single(); m.still()
        m.properties.teleportLocation = d.at(hx, 5); repeat(2) { TestUtils.advanceTicks(1, false) }
        assertEquals(d.at(hx, 5), m.location)
        assertTrue(n.shielded(p)); assertFalse(n.npc.isAttackable(p, CombatStyle.RANGE, false), "behind it")
        val lp = n.npc.skills.lifepoints; p.attack(n.npc); repeat(12) { feed(p); TestUtils.advanceTicks(1, false) }
        assertEquals(lp, n.npc.skills.lifepoints)
        fun route(to: core.game.world.map.Location) = core.game.world.map.path.Pathfinder.find(p, to, false, core.game.world.map.path.Pathfinder.SMART)
        fun walk(to: core.game.world.map.Location): Set<core.game.world.map.Location> {
            put(p to d.at(hx, 3)); route(to).walk(p); val on = HashSet<core.game.world.map.Location>()
            repeat(12) { feed(p); TestUtils.advanceTicks(1, false); on += p.location }; return on
        }
        assertFalse(m.location in walk(m.location), "nobody walks on to it")
        walk(d.at(hx, 7)).let { assertFalse(m.location in it); assertTrue(d.at(hx, 7) in it, "round it, not through: $it") }
        put(p to d.at(hx, 6)); assertFalse(n.shielded(p), "past it"); assertTrue(n.npc.isAttackable(p, CombatStyle.RANGE, false))
        put(p to d.at(hx, 3)); m.finalizeDeath(p); repeat(2) { TestUtils.advanceTicks(1, false) }
        assertFalse(n.shielded(p)); assertEquals(0, RegionManager.getClippingFlag(d.at(hx, 5)), "open again")
        p.attack(n.npc); repeat(60) { feed(p); TestUtils.advanceTicks(1, false) }
        assertTrue(n.npc.skills.lifepoints < lp, "arrows reach him over the hands")
    }

    @Test fun minions_crumble_half_a_minute_after_the_room_empties_and_not_before() = withLord("gone") { ps, d, n ->
        val p = ps[0]; n.quiet(d, p)
        n.raise(); repeat(5) { TestUtils.advanceTicks(1, false) }; n.minions.forEach { it.still() }
        repeat(200) { feed(p); TestUtils.advanceTicks(1, false) }
        assertEquals(1, n.minions.size, "idle, but not alone")
        val out = d.map.tile(d.layout.start, 8, 8)
        put(p to out); repeat(40) { TestUtils.advanceTicks(1, false) }; assertEquals(1, n.minions.size)
        put(p to d.at(7, 3)); put(p to out); val took = (1..80).first { TestUtils.advanceTicks(1, false); n.minions.isEmpty() }
        println("necro gone after $took"); assertEquals(Necrolord.CRUMBLE.toDouble(), took.toDouble(), 2.0)
        put(p to d.at(7, 3)); n.raise(); repeat(5) { TestUtils.advanceTicks(1, false) }; val m = n.minions.single()
        n.npc.finalizeDeath(p); repeat(8) { TestUtils.advanceTicks(1, false) }
        assertTrue(n.minions.isEmpty()); assertFalse(m.isActive && m.skills.lifepoints > 0, "they die with him")
    }

    @Test fun the_necrolord_s_numbers_are_the_old_game_s() {
        assertEquals(listOf(8, 11, 30, 32), listOf(1, 2, 11, 12).map { Necrolord.MOST[it] }) // 76, 107, 299 and 316 of the old life points
        assertEquals(Necrolord.MOST.sorted(), Necrolord.MOST); assertEquals(15, Necrolord.MOST.size)
        fun row(id: Int) = core.cache.def.impl.NPCDefinition.forId(Dg.npc634(id)).handlers
        for (i in 0..14) {
            val lord = row(Necrolord.FIRST + i); val m = row(Necrolord.Minion.FIRST + i)
            assertEquals(249 + 101 * i, lord["lifepoints"]); assertEquals(5, lord["attack_speed"]); assertNull(lord["spell_id"])
            assertEquals(12.5 + 2.5 * i, (m["lifepoints"] as Int).toDouble(), .5); assertEquals(3, m["attack_speed"]); assertEquals(true, m["poison_immune"])
        }
        val top = Monsters.level(Int.MAX_VALUE, DungeonSettings(47, 6, DungeonSize.MEDIUM, Floors.MAX_PARTY)) * 3 / 2
        val levels = (1..top).map { core.cache.def.impl.NPCDefinition.forId(Monsters.pick("Necrolord", it)!!).combatLevel }.distinct()
        println("necro levels $levels"); assertEquals(listOf(77, 108, 141, 169, 202), levels, "an Occult floor's levels, to its most ($top)")
        for (id in listOf(14209, 13433, 13434, 13442)) assertTrue(core.cache.def.impl.AnimationDefinition.forId(Bosses.anim(id).id).duration > 0, "$id")
    }

    @Test fun the_smuggler_tells_what_the_necrolord_s_dead_are_for() = withLord("words") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.contains("a bony sword makes rangers pay")) }

    /** Fought to the end with bows, by parties of one to three, whoever is shut off from him killing the dead. */
    @Test fun the_necrolord_falls_to_archers_and_drops_once() {
        val chaps = (0..10).map { DungeonDrops.id(DungeonDrops.BOSS.getValue("Necrolord")(it)) }.toSet()
        for (round in 0 until 9) withLord("kill$round", mates = round % 3, turns = if (round < 4) round else null) { ps, d, n ->
            val lp = n.npc.skills.maximumLifepoints; var ticks = 0; var idle = 0; var worst = 0; var acts = 0
            ps.forEachIndexed { i, p -> bow(p); p.properties.teleportLocation = d.at(6 + i, 3) }
            while (!d.cleared && ticks++ < 6000) {
                for (p in ps) {
                    feed(p)
                    val foe = if (!n.shielded(p)) n.npc else n.minions.filter { it.isActive && it.skills.lifepoints > 0 }.minByOrNull { it.location.getDistance(p.location) } ?: n.npc
                    if (p.properties.combatPulse.getVictim() !== foe) p.attack(foe)
                }
                TestUtils.advanceTicks(1, false)
                n.cast.values.sum().let { idle = if (it > acts || !n.posted) 0 else idle + 1; acts = it }; if (!d.cleared) worst = maxOf(worst, idle)
            }
            println("necro kill $round: ${ps.size} archers, $lp life points in $ticks ticks, ${n.cast} raised ${n.raised}, longest pause $worst")
            assertTrue(d.cleared); assertTrue(worst < 12, "he never stops: $worst")
            repeat(5) { TestUtils.advanceTicks(1, false) }
            assertTrue(n.minions.isEmpty())
            assertEquals(1, core.game.node.item.GroundItemManager.getItems().filter { it.id in chaps && d.map.roomAt(it.location) == d.layout.boss }.size, "one pair of chaps")
        }
    }

    private fun withFlesh(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, FleshSpoiler) -> Unit) =
        fought(Boss.FLESH_SPOILER_HAASGHENAHK, "f$tag", mates, turns) { ps, d, f -> body(ps, d, f as FleshSpoiler) }
    private val FleshSpoiler.swings get() = listOf(FleshSpoiler.Blow.LIGHT, FleshSpoiler.Blow.LIGHT_ALL, FleshSpoiler.Blow.EYEBALL).sumOf { done[it] ?: 0 }
    private fun FleshSpoiler.did(b: FleshSpoiler.Blow) = done[b] ?: 0
    private fun dealt(p: Player, s: FleshSpoiler) = p.impactHandler.npcImpactLog[s.npc] ?: 0
    private fun pray(p: Player, prayer: PrayerType?) { if (prayer == null) p.prayer.reset() else if (prayer !in p.prayer.active) { p.prayer.reset(); p.prayer.toggle(prayer) } }

    /** [ticks] of him, everybody fed and [each] done before each: the gaps between his swings, and the most he did to the first of [ps] in a tick with no pulse in it. */
    private fun watch(s: FleshSpoiler, ps: List<Player>, ticks: Int, each: (Int) -> Unit = {}): Pair<Map<Int, Int>, Int> {
        val gaps = HashMap<Int, Int>(); var last = -1; var worst = 0; var had = dealt(ps[0], s); val pulses = ArrayDeque(List(5) { s.did(FleshSpoiler.Blow.PULSE) })
        for (now in 0 until ticks) {
            ps.forEach(::feed); each(now)
            val before = s.swings
            TestUtils.advanceTicks(1, false)
            if (s.swings > before) { if (last >= 0) gaps.merge(now - last, 1, Int::plus); last = now }
            pulses.addLast(s.did(FleshSpoiler.Blow.PULSE)); pulses.removeFirst()
            val d = dealt(ps[0], s)
            if (pulses.first() == pulses.last() && now > 3) worst = maxOf(worst, d - had)
            had = d
        }
        return gaps to worst
    }

    @Test fun flesh_spoiler_strikes_every_eight_ticks_and_goes_by_his_target_s_prayer() = withFlesh("rate") { ps, d, s ->
        val p = ps[0]
        put(p to d.at(8, 2))
        val (gaps, worst) = watch(s, ps, 1200)
        println("flesh alone, no prayer: ${s.done} gaps $gaps most $worst of ${s.most}")
        assertEquals(setOf(FleshSpoiler.Blow.LIGHT, FleshSpoiler.Blow.PULSE), s.done.keys, "magic alone till it meets a prayer"); assertFalse(s.turned)
        assertEquals(setOf(8), gaps.keys); assertTrue(worst in s.most * 3 / 4..s.most, "$worst of ${s.most}")
        assertTrue(s.did(FleshSpoiler.Blow.PULSE) in 46..48, "every 25 ticks")
        // Protect from Magic turns him, and he comes over to use his eyeball
        s.done.clear(); pray(p, PrayerType.PROTECT_FROM_MAGIC)
        val (_, ball) = watch(s, ps, 1200) { pray(p, PrayerType.PROTECT_FROM_MAGIC) }
        println("flesh alone, praying against magic: ${s.done} most $ball")
        assertTrue(s.turned); assertTrue(Bosses.gap(s.npc, p.location) <= 1, "beside")
        assertTrue(s.did(FleshSpoiler.Blow.LIGHT) <= 2); assertTrue(s.did(FleshSpoiler.Blow.LIGHT_ALL) in 14..48, "${s.done}"); assertTrue(s.did(FleshSpoiler.Blow.EYEBALL) in 95..135, "${s.done}")
        assertTrue(ball in s.most * 3 / 4..s.most, "$ball of ${s.most}")
        // Protect from Melee turned on before the eyeball lands holds him
        s.done.clear(); var had = 0
        while (s.held == null && had++ < 800) { feed(p); pray(p, if (had % 16 < 8) PrayerType.PROTECT_FROM_MAGIC else PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(1, false) }
        assertSame(p, s.held); s.done.clear()
        val (held, light) = watch(s, ps, 1200) { pray(p, PrayerType.PROTECT_FROM_MELEE) }
        println("flesh alone, held: ${s.done} gaps $held most $light")
        assertSame(p, s.held); assertEquals(setOf(8), held.keys); assertEquals(0, s.did(FleshSpoiler.Blow.LIGHT)); assertTrue(s.did(FleshSpoiler.Blow.EYEBALL) > 95)
        assertTrue(s.did(FleshSpoiler.Blow.LIGHT_ALL) in 14..48)
        // and with no prayer he has either
        s.done.clear(); pray(p, null)
        val (free, _) = watch(s, ps, 1200)
        println("flesh alone, no prayer after: ${s.done} gaps $free")
        assertNull(s.held); assertEquals(setOf(8), free.keys); assertTrue(s.did(FleshSpoiler.Blow.EYEBALL) in 35..90 && s.did(FleshSpoiler.Blow.LIGHT) in 35..90, "${s.done}")
        assertEquals(0, s.did(FleshSpoiler.Blow.SLAM))
    }

    @Test fun flesh_spoiler_goes_from_one_to_another_till_one_holds_him() = withFlesh("party", mates = 2) { ps, d, s ->
        val at = listOf(2 to -1, -1 to 2, 5 to 2)
        fun stand() = ps.forEachIndexed { i, p -> s.npc.location.transform(at[i].first, at[i].second, 0).let { if (p.location != it) p.properties.teleportLocation = it } }
        put(*ps.mapIndexed { i, p -> p to d.at(7 + i, 2) }.toTypedArray())
        val on = HashMap<Player, Int>(); var before = 0
        watch(s, ps, 1200) { stand(); ps.forEach { pray(it, PrayerType.PROTECT_FROM_MAGIC) }; if (s.swings > before) { before = s.swings; s.target()?.let { t -> on.merge(t, 1, Int::plus) } } }
        println("flesh party, all against magic: ${s.done} on ${on.values}")
        assertEquals(3, on.size); assertTrue(on.values.all { it > 25 }, "$on"); assertNull(s.held)
        // one turns to melee, and has him; the others are left to his lights, which their prayer stops
        val had = IntArray(3); val tank = ps[1]; var ticks = 0
        while (s.held == null && ticks++ < 800) { ps.forEach(::feed); stand(); pray(tank, if (ticks % 16 < 8) PrayerType.PROTECT_FROM_MAGIC else PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(1, false) }
        println("flesh party: held after $ticks")
        assertSame(tank, s.held); s.done.clear()
        ps.forEachIndexed { i, p -> had[i] = dealt(p, s) }
        watch(s, ps, 1200) { stand(); assertSame(tank, s.target()) }
        val took = ps.mapIndexed { i, p -> dealt(p, s) - had[i] }
        println("flesh party, held: ${s.done}, dealt $took")
        assertSame(tank, s.held); assertTrue(took[1] > took[0] && took[1] > took[2], "his group's light, which she does not stop")
        // she leaves the room: he goes for the others again
        tank.properties.teleportLocation = d.home; watch(s, ps, 100) { }
        assertNull(s.held); assertNotSame(tank, s.target())
    }

    @Test fun flesh_spoiler_slams_down_on_whoever_is_under_him() = withFlesh("under") { ps, d, s ->
        val p = ps[0]; put(p to d.at(8, 2))
        repeat(10) { feed(p); TestUtils.advanceTicks(1, false) } // he may be on a walk of his own till he sees him
        repeat(20) {
            feed(p); pray(p, PrayerType.PROTECT_FROM_MELEE); p.properties.teleportLocation = s.npc.location.transform(it % 5, 2, 0)
            val slams = s.did(FleshSpoiler.Blow.SLAM); val had = dealt(p, s)
            TestUtils.advanceTicks(4, false) // he is seen under him by the second; an attack begun in it lands in the third
            assertEquals(slams + 1, s.did(FleshSpoiler.Blow.SLAM), "at once, $it: ${s.npc.location} ${p.location} ${s.done}"); assertTrue(dealt(p, s) - had >= s.most * 56 / 100, "through prayer")
            p.properties.teleportLocation = d.at(8, 2); repeat(6) { feed(p); TestUtils.advanceTicks(1, false) }
        }
    }

    /** The slam falls neither as he strikes nor as that blow lands, a tick later. */
    @Test fun flesh_spoiler_slams_in_no_tick_of_his_own_attack() = withFlesh("both") { ps, _, s ->
        val p = ps[0]; val slams = ArrayList<Int>(); val swings = ArrayList<Int>()
        repeat(600) {
            feed(p); p.properties.teleportLocation = s.npc.location.transform(2, 2, 0)
            val n = s.did(FleshSpoiler.Blow.SLAM); val m = s.swings
            TestUtils.advanceTicks(1, false)
            if (s.did(FleshSpoiler.Blow.SLAM) > n) slams += it
            if (s.swings > m) swings += it
        }
        println("flesh under: ${slams.size} slams, ${swings.size} attacks in 600")
        assertTrue(slams.size > 80 && swings.size > 60, "$slams $swings")
        assertEquals(emptyList<Int>(), slams.filter { it in swings || it - 1 in swings })
    }

    /** The first form brought down by [p]: how long till the core is out. */
    private fun down(s: FleshSpoiler, p: Player, n: Int): Int {
        s.npc.impactHandler.manualHit(p, n, HitsplatType.NORMAL)
        var ticks = 0
        while (!s.eye && ticks++ < 30) { feed(p); TestUtils.advanceTicks(1, false); if (!s.eye) s.npc.impactHandler.manualHit(p, 500, HitsplatType.POISON) }
        return ticks
    }

    @Test fun flesh_spoiler_bursts_into_his_eye_and_five_spawn() {
        for (turns in 0..3) withFlesh("burst$turns", turns = turns) { ps, d, s ->
            val p = ps[0]; put(p to d.at(8, 2))
            repeat(10) { feed(p); TestUtils.advanceTicks(1, false) }
            assertEquals(5, s.npc.size(), "the first form"); val lp = s.npc.skills.maximumLifepoints
            val centre = s.npc.location.transform(2, 2, 0)
            val ticks = down(s, p, lp + 500)
            assertTrue(ticks in 6..8, "$ticks ticks"); assertFalse(d.cleared)
            TestUtils.advanceTicks(1, false)
            assertEquals(3, s.npc.size(), "the eye"); assertEquals(lp, s.npc.skills.lifepoints, "whole, whatever hit him as he swelled")
            assertEquals(centre, s.npc.location.transform(1, 1, 0), "in the middle of where he was")
            repeat(4) { feed(p); TestUtils.advanceTicks(1, false) }
            assertEquals(5, s.spawn.size); assertTrue(s.spawn.all { it.name.trim() == "Flesh-Spoiler spawn" && it.summoned })
            assertEquals(5, s.spawn.map { it.definition.id }.count { it == s.spawn[0].id }); assertEquals(Dg.id634(s.npc.id)!! - FleshSpoiler.EYE, Dg.id634(s.spawn[0].id)!! - FleshSpoiler.SPAWN, "at his step")
        }
    }

    @Test fun his_core_stays_and_strikes_every_eight_ticks_and_his_spawn_hunt_one_player() = withFlesh("core", mates = 1) { ps, d, s ->
        val (a, b) = ps
        put(a to d.at(8, 2), b to d.at(5, 2)); repeat(5) { ps.forEach(::feed); TestUtils.advanceTicks(1, false) }
        down(s, a, 5000); val spot = s.npc.location.let { TestUtils.advanceTicks(1, false); s.npc.location }
        repeat(8) { ps.forEach(::feed); TestUtils.advanceTicks(1, false) }
        val prey = s.prey!!; val other = ps.first { it !== prey }
        assertTrue(s.spawn.all { it.properties.combatPulse.getVictim() === prey })
        s.done.clear(); val all = s.spawn.toList(); val had = all.sumOf { other.impactHandler.npcImpactLog[it] ?: 0 }
        val bites = s.bitten + s.leapt; var worst = 0; var last = all.map { prey.impactHandler.npcImpactLog[it] ?: 0 }
        val (gaps, most) = watch(s, ps, 600) { now -> if (now == 200) prey.properties.teleportLocation = d.at(12, 3); val t = all.map { prey.impactHandler.npcImpactLog[it] ?: 0 }; worst = maxOf(worst, t.zip(last).maxOf { (x, y) -> x - y }); last = t }
        val rate = 600.0 * 5 / (s.bitten + s.leapt - bites)
        println("flesh core: ${s.done} gaps $gaps most $most; spawn bit ${s.bitten} leapt ${s.leapt}, one in $rate ticks, most $worst of ${s.mostSpawn}")
        assertEquals(spot, s.npc.location); assertEquals(setOf(8), gaps.keys); assertEquals(setOf(FleshSpoiler.Blow.LIGHT, FleshSpoiler.Blow.PULSE), s.done.keys); assertTrue(s.did(FleshSpoiler.Blow.PULSE) in 23..25)
        assertTrue(rate in 3.0..3.4, "$rate"); assertTrue(s.bitten > 0 && s.leapt > 0); assertTrue(worst in s.mostSpawn - 2..s.mostSpawn, "$worst of ${s.mostSpawn}")
        assertSame(prey, s.prey); assertEquals(had, all.sumOf { other.impactHandler.npcImpactLog[it] ?: 0 }, "the other is let be")
        // Protect from Melee stops them
        val before = all.sumOf { prey.impactHandler.npcImpactLog[it] ?: 0 }
        TestUtils.advanceTicks(2, false); pray(prey, PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(2, false)
        val stopped = all.sumOf { prey.impactHandler.npcImpactLog[it] ?: 0 }; watch(s, ps, 100)
        assertTrue(before <= stopped); assertEquals(stopped, all.sumOf { prey.impactHandler.npcImpactLog[it] ?: 0 })
        // out of the room, they turn on the other
        prey.properties.teleportLocation = d.home; watch(s, ps, 10); assertSame(other, s.prey)
        // and die with him, leaving nothing
        s.npc.impactHandler.manualHit(other, 5000, HitsplatType.NORMAL); repeat(14) { feed(other); TestUtils.advanceTicks(1, false) }
        assertTrue(d.cleared); assertTrue(all.none { it.isActive && it.skills.lifepoints > 0 }); assertTrue(s.spawn.isEmpty())
    }

    @Test fun flesh_spoiler_falls_to_a_party_and_drops_once() = withFlesh("kill", mates = 2) { ps, d, s ->
        val pieces = (0..10).map { DungeonDrops.id(DungeonDrops.BOSS.getValue("Flesh-Spoiler Haasghenahk")(it)) }.toSet()
        fun drops() = core.game.node.item.GroundItemManager.getItems().filter { it.id in pieces && d.map.roomAt(it.location) == d.layout.boss }
        put(*ps.mapIndexed { i, p -> p to d.at(7 + i, 2) }.toTypedArray())
        var ticks = 0; var burst = 0; val lp = s.npc.skills.maximumLifepoints
        while (!d.cleared && ticks++ < 4000) {
            for (p in ps) { feed(p); pray(p, if (s.eye || (s.turned && p === ps[0])) PrayerType.PROTECT_FROM_MELEE else PrayerType.PROTECT_FROM_MAGIC); if (p.properties.combatPulse.getVictim() !== s.npc && s.npc.skills.lifepoints > 0) p.attack(s.npc) }
            TestUtils.advanceTicks(1, false)
            if (s.eye && burst == 0) { burst = ticks; assertFalse(d.cleared); assertTrue(drops().isEmpty()) }
        }
        println("flesh kill: twice $lp life points in $burst and ${ticks - burst} ticks, ${s.done}, spawn bit ${s.bitten} leapt ${s.leapt}")
        assertTrue(d.cleared && burst > 0); assertEquals(1, drops().size)
    }

    @Test fun flesh_spoiler_stands_in_the_middle_of_his_room_and_notices_from_every_side() {
        for (turns in 0..3) withFlesh("turn$turns", turns = turns) { ps, d, s ->
            val p = ps[0]; val n = s.npc
            val cover = (0..4).flatMap { x -> (0..4).map { y -> n.location.transform(x, y, 0) } }.toSet()
            assertEquals((6..10).flatMap { x -> (6..10).map { y -> d.at(x, y) } }.toSet(), cover, "on his own spot, turned $turns times")
            for (l in cover) assertFalse(Bosses.beset(l), "$l")
            if (turns == 0) for ((x, y) in listOf(-5 to 2, 9 to 2, 2 to -5, 2 to 8)) {
                p.properties.teleportLocation = d.home; TestUtils.advanceTicks(3, false)
                n.properties.combatPulse.stop(); n.walkingQueue.reset(); n.properties.teleportLocation = d.at(6, 6); TestUtils.advanceTicks(1, false)
                put(p to d.at(6 + x, 6 + y)); var ticks = 0
                while (s.target() !== p && ticks++ < 60) { feed(p); TestUtils.advanceTicks(1, false) }
                assertTrue(ticks < 60, "$x,$y")
            }
        }
    }

    @Test fun flesh_spoiler_s_numbers_animations_and_words() {
        fun row(id: Int) = core.game.node.entity.npc.NPC.create(Dg.npc634(id), core.game.world.map.Location.create(3200, 3200, 0)).also { it.initConfig() }
        val lp = ArrayList<Int>()
        for (step in 0..14) {
            val first = row(FleshSpoiler.FIRST + step); val eye = row(FleshSpoiler.EYE + step); val spawn = row(FleshSpoiler.SPAWN + step)
            assertEquals(listOf(8, 8, 3), listOf(first, eye, spawn).map { it.properties.attackSpeed }); assertEquals(listOf(5, 3, 1), listOf(first, eye, spawn).map { it.size() })
            assertEquals(first.skills.maximumLifepoints, eye.skills.maximumLifepoints)
            assertEquals(listOf(14466, 14471, 14476).map { Dg.seq(it) }, listOf(first, eye, spawn).map { it.properties.defenceAnimation.id }); assertEquals(listOf(14467, 14468, 14487).map { Dg.seq(it) }, listOf(first, eye, spawn).map { it.properties.deathAnimation.id })
            for (n in listOf(first, eye, spawn)) assertTrue(n.properties.bonuses[5] < n.properties.bonuses[6] && n.properties.bonuses[6] < n.properties.bonuses[7], "weak to stabs")
            lp += first.skills.maximumLifepoints
        }
        assertEquals(listOf(125, 297, 720), listOf(0, 1, 11).map { lp[it] }, "2010-12's at levels 84, 151 and 327, over ten"); assertEquals(lp.sorted(), lp)
        assertEquals(75, row(FleshSpoiler.SPAWN).skills.maximumLifepoints)
        for (t in listOf(FleshSpoiler.MOST, FleshSpoiler.MOST_SPAWN)) { assertEquals(15, t.size); assertEquals(t.sorted(), t) }
        fun sounds(a: Int) = core.cache.def.impl.AnimationDefinition.forId(Dg.seq(a)).handledSounds?.filterNotNull()?.map { it[0] shr 8 }.orEmpty()
        println("flesh sounds " + listOf(14463, 13320, 14466, 14467, 14468, 14469, 14471, 14472, 14474, 14475, 14476, 14477, 14487).associateWith(::sounds))
        for (a in listOf(14463, 13320, 14466, 14467, 14468, 14469, 14471, 14472, 14474, 14475, 14476)) { assertTrue(sounds(a).isNotEmpty(), "$a"); for (x in sounds(a)) assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(x, 0), "sound $x") }
        assertNotNull(core.cache.Cache.getIndexes()[4].getFileData(9616, 0)); assertTrue(sounds(14487).isEmpty())
        for (g in listOf(2765, 2766, 2774, 2775)) assertTrue(Dg.spot(g) > 0)
        withFlesh("words") { _, d, _ -> assertTrue(Smuggler.advice(d)!!.endsWith("there is more inside than meets the eye.")) }
    }

    private fun withYk(tag: String, mates: Int = 0, turns: Int? = null, body: (List<Player>, Dungeon, YkLagor) -> Unit) =
        fought(Boss.YKLAGOR_THE_THUNDEROUS, tag, mates, turns) { ps, d, f -> body(ps, d, f as YkLagor) }
    /** Yk'Lagor free, and past his blast. */
    private fun YkLagor.freed(ps: List<Player>) { ps.forEach(::feed); myTurn(); TestUtils.advanceTicks(4, false); ps.forEach(::feed) }

    @Test fun yk_lagor_is_held_till_four_mages_are_drawn_away() = withYk("ykbound") { (p), d, y ->
        assertEquals((13479..13486).toList(), y.mages.map { it.id }.sorted(), "each of Jagex's eight, once")
        put(p to d.at(7, 1))
        assertFalse(y.npc.isAttackable(p, CombatStyle.MAGIC, false), "nothing touches him while they hold him")
        assertEquals(FloorMusic.YKLAGOR_SUBDUED, FloorMusic.boss(d))
        repeat(150) { TestUtils.advanceTicks(1, false); assertEquals(5000, p.skills.lifepoints, "nobody fights who is not fought") }
        assertTrue(y.channelling); assertEquals(0, y.distracted())
        // three drawn away are not enough, however long
        val drawn = y.mages.take(4)
        fun anger(m: DungeonMonster) { m.impactHandler.handleImpact(p, 1, CombatStyle.MELEE); m.properties.combatPulse.attack(p); m.setAttribute("combat-time", platform.clock.GameClock.millis() + 10000) }
        drawn.take(3).forEach(::anger)
        var most = 0
        repeat(200) {
            TestUtils.advanceTicks(1, false)
            most = maxOf(most, 5000 - p.skills.lifepoints); feed(p)
            assertTrue(y.channelling, "three of eight"); assertEquals(3, y.distracted(), "tick $it: ${drawn.map { m -> m.location to m.properties.combatPulse.getVictim()?.name }} ${p.location} ${y.npc.location}")
        }
        assertTrue(most in 10..45, "three casting Fire Blast, 15 at most each: $most")
        // whoever drew them away gone, they go back to it
        put(p to d.home); TestUtils.advanceTicks(20, false)
        assertEquals(0, y.distracted()); put(p to d.at(7, 1)); feed(p)
        drawn.forEach(::anger)
        var t = 0
        while (y.subdued) { TestUtils.advanceTicks(1, false); assertTrue(++t < 100, "his turn comes") }
        assertEquals(FloorMusic.BOSS.getValue(Boss.YKLAGOR_THE_THUNDEROUS), FloorMusic.boss(d))
        t = 0
        while (y.channelling) { TestUtils.advanceTicks(1, false); t++ }
        assertEquals(YkLagor.BREAKS, t, "from his cry to his blast")
        assertTrue(y.mages.all { it.skills.lifepoints <= 0 }, "his blast takes every mage")
        TestUtils.advanceTicks(1, false)
        assertTrue(y.npc.isAttackable(p, CombatStyle.MAGIC, false))
        t = 1
        while (y.done.isEmpty()) { TestUtils.advanceTicks(1, false); assertTrue(++t < 12) }
        assertEquals(setOf(YkLagor.Move.PULL), y.done.keys, "the pull first")
        assertTrue(t in 5..6, "$t")
        TestUtils.advanceTicks(12, false)
        val bones = (0..15).flatMap { x -> (0..15).map { d.at(it, x) } }.flatMap { l -> core.game.node.item.GroundItemManager.getItems().filter { it.location == l } }
        assertTrue(bones.isNotEmpty() && bones.all { it.name == "Bones" }, "bones and nothing else: ${bones.map { it.name }}")
    }

    /** What he does over [ticks], as (tick, move); [each] a tick with what each player lost in it. */
    private fun watch(y: YkLagor, ps: List<Player>, ticks: Int, each: (YkLagor.Move?, List<Int>) -> Unit = { _, _ -> }): List<Pair<Int, YkLagor.Move>> {
        val seen = ArrayList<Pair<Int, YkLagor.Move>>(); var was = HashMap(y.done)
        ps.forEach(::feed)
        repeat(ticks) { t ->
            TestUtils.advanceTicks(1, false)
            val move = YkLagor.Move.values().firstOrNull { (y.done[it] ?: 0) > (was[it] ?: 0) }
            if (move != null) seen += t to move
            was = HashMap(y.done)
            each(move, ps.map { 5000 - it.skills.lifepoints })
            ps.forEach(::feed)
        }
        return seen
    }

    @Test fun yk_lagor_swings_every_three_ticks_and_takes_his_specials_in_turn() {
        for (turns in 0..3) withYk("ykrate$turns", turns = turns) { (p), d, y ->
            put(p to d.at(6, 4)); y.freed(listOf(p))
            val at = y.npc.location
            val hits = ArrayList<Int>()
            val seen = watch(y, listOf(p), 1500) { _, lost -> if (p !in y.held && lost[0] > 0) hits += lost[0]; assertEquals(at, y.npc.location) }
            val specials = seen.withIndex().filter { it.value.second in setOf(YkLagor.Move.PULL, YkLagor.Move.QUAKE) }
            assertEquals(YkLagor.Move.PULL, seen.first().second)
            specials.zipWithNext { a, b ->
                assertNotEquals(a.value.second, b.value.second, "in turn")
                assertTrue(b.index - a.index - 1 in 5..8, "${b.index - a.index - 1} between")
            }
            for ((a, b) in seen.zipWithNext()) assertEquals(when (a.second) { YkLagor.Move.PULL -> 9; YkLagor.Move.QUAKE -> 8; else -> 3 }, b.first - a.first, "after $a")
            assertTrue(seen.none { it.second == YkLagor.Move.MAGIC }, "beside him it is melee")
            println("yk turns=$turns level=${y.npc.definition.combatLevel} most=${y.most} ${y.done} specials=${specials.size}")
            assertTrue(specials.size in 35..60)
        }
    }

    @Test fun yk_lagor_beside_you_and_away() = withYk("ykstyles", mates = 1) { (p, q), d, y ->
        put(p to d.at(6, 4), q to d.at(8, 4)); y.freed(listOf(p, q))
        val struck = HashMap<Int, Int>()
        // both beside: one blow at a time, now one, now the other
        var plain = 0
        var quiet = 0
        watch(y, listOf(p, q), 1200) { m, lost ->
            if (y.warning || p in y.held || q in y.held) quiet = 6
            if (quiet-- > 0) return@watch
            if (lost.count { it > 0 } > 1) fail<Unit>("both at once: $lost")
            lost.forEachIndexed { i, n -> if (n > 0) { struck.merge(i, 1, Int::plus); plain = maxOf(plain, n) } }
        }
        println("yk melee $struck most $plain of ${y.most} ${y.done}")
        assertTrue(struck.size == 2 && struck.values.all { it > 30 }, "$struck")
        assertTrue(plain in y.most * 7 / 10..y.most, "$plain of ${y.most}")
        assertEquals(null, y.done[YkLagor.Move.MAGIC])
        // one of them away: magic at both
        y.done.clear()
        val got = IntArray(2); var magic = 0
        watch(y, listOf(p, q), 1200) { m, lost ->
            if (!y.warning && q !in y.held && q.location != d.at(1, 1)) q.properties.teleportLocation = d.at(1, 1)
            if (y.warning || p in y.held || q in y.held) quiet = 8
            if (quiet-- > 0) return@watch
            lost.forEachIndexed { i, n -> if (n > 0) got[i]++ }
            magic = maxOf(magic, lost.maxOrNull()!!)
        }
        println("yk magic ${got.toList()} most $magic ${y.done}")
        assertTrue(got.all { it > 50 }, "${got.toList()}")
        assertTrue(magic in y.most * 7 / 10..y.most)
    }

    @Test fun yk_lagor_and_prayer() = withYk("ykpray") { (p), d, y ->
        put(p to d.at(6, 4)); y.freed(listOf(p))
        var melee = 0; var drained = 0.0; var blows = 0; var quiet = 0
        watch(y, listOf(p), 900) { m, lost ->
            if (y.warning || p in y.held || p in y.injured) quiet = 4
            if (!p.prayer.get(PrayerType.PROTECT_FROM_MELEE) && p !in y.injured) { p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); quiet = 4 }
            if (quiet-- > 0) return@watch
            melee = maxOf(melee, lost[0])
            if (m == YkLagor.Move.MELEE) { blows++; drained += 99.0 - p.skills.prayerPoints }
        }
        println("yk melee prayer: $melee, $drained over $blows")
        assertEquals(0, melee, "Protect from Melee stops his blows")
        assertTrue(drained >= blows, "a point a blow")
        p.prayer.reset()
        var magic = 0; quiet = 0
        watch(y, listOf(p), 900) { _, lost ->
            if (!y.warning && p !in y.held && p.location != d.at(1, 1)) p.properties.teleportLocation = d.at(1, 1)
            if (y.warning || p in y.held || p in y.injured) quiet = 6
            if (!p.prayer.get(PrayerType.PROTECT_FROM_MAGIC) && p !in y.injured) { p.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC); quiet = 6 }
            if (quiet-- > 0) return@watch
            magic = maxOf(magic, lost[0])
        }
        println("yk magic prayer: $magic of ${y.most}")
        assertTrue(magic in y.most / 4..y.most * YkLagor.THROUGH / 100, "most of his magic: $magic")
    }

    @Test fun yk_lagor_pulls_and_quakes_all_but_those_behind_a_pillar() = withYk("ykhide", mates = 2) { (p, q, r), d, y ->
        val (a, b) = y.hides
        put(p to a, q to d.at(7, 1), r to d.at(14, 14)); y.freed(listOf(p, q, r))
        y.npc.skills.lifepoints = 100
        while (y.done[YkLagor.Move.PULL] == null) TestUtils.advanceTicks(1, false)
        listOf(p, q, r).forEach { feed(it); it.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC) }
        TestUtils.advanceTicks(YkLagor.GRABS, false)
        assertEquals(setOf(q, r), y.held.keys.toSet(), "whoever is not hidden")
        assertEquals(100 + 2 * (y.npc.skills.maximumLifepoints * 15 / 100), y.npc.skills.lifepoints, "15% each")
        assertTrue(p.prayer.get(PrayerType.PROTECT_FROM_MAGIC)); assertFalse(q.prayer.get(PrayerType.PROTECT_FROM_MAGIC))
        assertTrue(q.skills.prayerPoints < 51 && p.skills.prayerPoints > 90)
        TestUtils.advanceTicks(3, false)
        assertEquals(a, p.location); for (o in listOf(q, r)) assertEquals(1, Bosses.gap(y.npc, o.location), "beside him")
        assertNotEquals(q.location, r.location)
        assertFalse(y.npc.isAttackable(q, CombatStyle.MELEE, false)); assertTrue(q.locks.isMovementLocked)
        assertTrue(DgSpellbook.held(q, d)); assertFalse(DgSpellbook.held(p, d), "a teleport only from behind a pillar")
        q.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(1, false)
        assertFalse(q.prayer.get(PrayerType.PROTECT_FROM_MELEE), "injured")
        TestUtils.advanceTicks(4, false)
        q.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(1, false)
        assertTrue(q.prayer.get(PrayerType.PROTECT_FROM_MELEE), "again, still stunned"); assertTrue(q in y.held)
        TestUtils.advanceTicks(3, false)
        assertFalse(q.locks.isMovementLocked); assertTrue(y.npc.isAttackable(q, CombatStyle.MELEE, false))
        // the quake, forty times over: up to all one's life points, nothing behind a pillar
        val lost = ArrayList<Int>()
        repeat(40) {
            put(p to b, q to d.at(7, 1), r to d.at(14, 14))
            y.start(YkLagor.Move.QUAKE, q)
            TestUtils.advanceTicks(YkLagor.QUAKES, false)
            listOf(p, q, r).forEach(::feed)
            TestUtils.advanceTicks(1, false)
            assertEquals(5000, p.skills.lifepoints, "hidden")
            lost += 5000 - q.skills.lifepoints; lost += 5000 - r.skills.lifepoints
            TestUtils.advanceTicks(1, false)
        }
        println("yk quake $lost of ${q.skills.maximumLifepoints}")
        assertTrue(lost.minOrNull()!! >= 1 && lost.maxOrNull()!! in 80..q.skills.maximumLifepoints)
    }

    @Test fun yk_lagor_throws_nothing_at_a_party_in_hiding_and_waits_for_one_that_left() = withYk("ykidle", mates = 1) { (p, q), d, y ->
        put(p to y.hides[0], q to y.hides[2]); y.freed(listOf(p, q))
        assertTrue(watch(y, listOf(p, q), 100) { _, lost -> assertEquals(listOf(0, 0), lost) }.isEmpty())
        assertFalse(y.npc.isAttackable(p, CombatStyle.RANGE, false) && core.game.node.entity.combat.CombatSwingHandler.isProjectileClipped(p, y.npc, false), "nor can he be shot from there")
        put(p to d.home, q to d.home)
        TestUtils.advanceTicks(100, false)
        assertTrue(y.done.isEmpty(), "nobody there")
        put(p to d.at(7, 1))
        TestUtils.advanceTicks(8, false)
        assertEquals(setOf(YkLagor.Move.PULL), y.done.keys, "the first back is pulled")
    }

    @Test fun yk_lagor_fought_to_the_end() {
        for (round in 0..2) withYk("ykend$round", mates = round) { ps, d, y ->
            ps.forEachIndexed { i, p -> p.properties.teleportLocation = d.at(6 + i, 4); p.equipment.replace(core.game.node.item.Item(1333), 3); p.equipment.refresh() }
            y.freed(ps)
            var t = 0
            while (y.npc.isActive && y.npc.skills.lifepoints > 0) {
                ps.forEach { feed(it); if (!it.properties.combatPulse.isAttacking && !it.locks.isMovementLocked) it.attack(y.npc) }
                TestUtils.advanceTicks(1, false)
                assertTrue(++t < 20_000, "he can be killed: ${y.npc.skills.lifepoints} ${ps[0].location} ${y.npc.location} ${ps[0].properties.combatPulse.isAttacking} ${y.done}")
            }
            println("yk end round=$round after $t ticks ${y.done}")
            TestUtils.advanceTicks(10, false)
            assertTrue(d.cleared)
            for (p in ps) { assertTrue(y.held.isEmpty()); assertFalse(p.locks.isMovementLocked); p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE); TestUtils.advanceTicks(1, false); assertTrue(p.prayer.get(PrayerType.PROTECT_FROM_MELEE)) }
        }
    }

    @Test fun yk_lagor_gloats_over_the_dead_and_lets_go_of_them() = withYk("ykdead", mates = 1) { (p, q), d, y ->
        put(p to d.at(7, 1), q to y.hides[0]); y.freed(listOf(p, q))
        while (p !in y.held) TestUtils.advanceTicks(1, false)
        var gloated = 0
        p.skills.lifepoints = 1
        var t = 0
        while (d.map.roomAt(p.location) == d.layout.boss) {
            TestUtils.advanceTicks(1, false); feed(q)
            if (y.gloats > gloated) gloated = y.gloats
            assertTrue(++t < 60, "dead and gone to the start room")
        }
        assertEquals(1, gloated, "once")
        TestUtils.advanceTicks(5, false)
        assertFalse(p.locks.isMovementLocked); assertFalse(p in y.held)
    }
}
