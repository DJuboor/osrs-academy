package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Every Dungeoneering boss, in its room turned each of the four ways, can be fought in melee: a tile beside it the party
 * walks to from the boss door, and a swing from there that lands. The Necrolord is the one a melee fighter can't reach
 * (2013's page: "behind a barrier of dead hands and cannot be attacked with melee"); Kal'Ger comes over his lava to
 * the party first. The divine skinweaver is talked to, not fought: the skeletons of her horde are the fight.
 */
class DungeonBossReachTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    /** The seed of a floor with [boss] in its room turned [turns] times, if one of the first few thousand has it. */
    private fun seed(boss: Boss, turns: Int): Long? = (0L..4000L).firstOrNull { seed ->
        if (Dungeon.pickBoss(boss.firstFloor, seed) != boss) return@firstOrNull false
        val s = DungeonSettings(boss.firstFloor, 1, DungeonSize.SMALL, 1)
        val layout = DungeonGenerator.generate(Floors.rules(s) { 99 }, seed)
        val plan = DungeonPlan.plan(layout, Floors.theme(boss.firstFloor), Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }
            .filter { it.kind != RoomKind.START || it.x == Floors.startColumn(s.complexity) }, kotlin.random.Random(seed), Bosses.ROOMS[boss])
        plan.getValue(layout.boss).turns == turns
    }

    /** What went wrong fighting [boss] in melee in its room turned [turns] times, or null. */
    private fun melee(boss: Boss, turns: Int): String? {
        val seed = seed(boss, turns) ?: return null
        val p = TestUtils.getMockPlayer("dg-reach-${boss.ordinal}-$turns")
        try {
            p.properties.isRetaliating = false
            for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS)) p.skills.setStaticLevel(s, 99)
            p.skills.lifepoints = 990
            val d = Dungeon(DungeonSettings(boss.firstFloor, 1, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            val room = d.layout.boss
            d.open(room)
            val npc = d.bossMonster!!
            npc.isAggressive = false
            npc.skills.setLevel(Skills.DEFENCE, 1)
            (npc.fight as? KalGer)?.let { k -> // he hears his general out past his lava, then comes over
                p.properties.teleportLocation = d.map.tile(room, 7, 2)
                for (t in 0 until 50) { if (!k.busy) break; TestUtils.advanceTicks(1, false) }
            }
            val door = d.front(room, Side.values().first { d.layout.neighbour(room, it) == d.layout.parent[room] })
            val s = npc.size(); val at = npc.location
            val beside = (0 until s).flatMap { i -> listOf(at.transform(-1, i, 0), at.transform(s, i, 0), at.transform(i, -1, 0), at.transform(i, s, 0)) }
            (npc.fight as? Blink)?.let { b -> // nothing touches him while he runs: a pillar in his way
                TestUtils.advanceTicks(1, false)
                b.appear(1)
                b.raise(p, FurnishedBosses.find(b, Blink.SUNKEN).first { it.location == d.map.tile(room, 6, 6) })
                TestUtils.advanceTicks(6, false)
            }
            val reach = beside.filter { l ->
                if (Bosses.blocked(l) || d.map.roomAt(l) != room) return@filter false
                if (!Pathfinder.find(door, l).let { it.isSuccessful && !it.isMoveNear }) return@filter false
                p.location = l
                CombatSwingHandler.isProjectileClipped(p, npc, true) && MeleeSwingHandler.canMelee(p, npc, 1) &&
                    MeleeSwingHandler().canSwing(p, npc) != InteractionType.NO_INTERACT
            }
            val where = "$boss turned $turns (seed $seed, at ${at.x - d.map.roomBase(room).x},${at.y - d.map.roomBase(room).y})"
            if (boss == Boss.NECROLORD) return if (reach.isEmpty()) null else "$where: melee reaches him past his barrier from $reach"
            val l = reach.firstOrNull() ?: return "$where: no tile beside it to fight from in melee"
            p.properties.teleportLocation = l
            TestUtils.advanceTicks(1, false)
            (npc.fight as? YkLagor)?.myTurn() // nothing touches him while his mages hold him
            val before = npc.skills.lifepoints
            p.attack(npc)
            for (t in 0 until 40) { TestUtils.advanceTicks(1, false); if (npc.skills.lifepoints < before) break }
            return if (npc.getAttribute<Any?>("combat-attacker", null) !== p) "$where: no swing landed from ${l.x},${l.y}"
            else if (npc.skills.lifepoints >= before && boss in WHOLE) "$where: swings landed but took no damage" else null
        } finally { p.pulseManager.clear(); Dungeon.of(p)?.leave(p, false); p.close() }
    }

    /** The bosses a melee swing hurts whatever their own state: the rest have a phase that shrugs it off first. */
    private val WHOLE = setOf(Boss.STOMP, Boss.RAMMERNAUT, Boss.HARLAKK_THE_RIFTSPLITTER, Boss.GLUTTONOUS_BEHEMOTH, Boss.ICY_BONES, Boss.TOKASH_THE_BLOODCHILLER,
        Boss.SHADOW_FORGER_IHLAKHIZAN, Boss.DREADNAUT)

    /** Stomp's stones and magic ball land on the party without stopping the swings of whoever fights it. */
    @Test fun stomps_specials_leave_its_attacker_fighting() {
        val boss = Boss.STOMP
        val p = TestUtils.getMockPlayer("dg-reach-stomp")
        try {
            p.properties.isRetaliating = false; p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
            val d = Dungeon(DungeonSettings(boss.firstFloor, 1, DungeonSize.SMALL, 1), listOf(p), seed(boss, 1)!!).also { it.start() }
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            val s = d.bossMonster!!.fight as Stomp
            s.npc.isAggressive = false
            p.properties.teleportLocation = s.npc.location.transform(-1, 0, 0)
            TestUtils.advanceTicks(1, false)
            p.attack(s.npc)
            TestUtils.advanceTicks(1, false)
            s.stones(); s.ball(p); s.slowStone(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(p.properties.combatPulse.isAttacking, "still fighting Stomp")
        } finally { p.pulseManager.clear(); Dungeon.of(p)?.leave(p, false); p.close() }
    }

    /**
     * The behemoth's room in each turn: it stands clear of both carcasses, five tiles square between them, and a player on
     * any open tile between it and one, in line with the carcass, keeps it from that one.
     */
    @Test fun the_behemoth_can_be_kept_from_both_carcasses_in_every_turn_of_its_room() {
        for (turns in 0..3) {
            val ps = (1..2).map { TestUtils.getMockPlayer("dg-carcass-$turns-$it") }
            try {
                val boss = Boss.GLUTTONOUS_BEHEMOTH
                val d = Dungeon(DungeonSettings(boss.firstFloor, 1, DungeonSize.SMALL, 2), ps, seed(boss, turns)!!).also { it.start() }
                TestUtils.advanceTicks(2, false)
                val room = d.layout.boss
                assertEquals(turns, d.plan.getValue(room).turns)
                d.open(room)
                val b = d.bossMonster!!.fight as Behemoth
                val n = b.npc.location; val s = b.npc.size()
                assertEquals(5, s, "601's own size")
                val (sx, sy) = DungeonMap.turnSized(5, 10, 5, 5, turns)
                assertEquals(d.map.roomBase(room).transform(sx, sy, 0), n, "turned $turns: its own spot")
                assertTrue((0 until 25).none { Bosses.blocked(n.transform(it % 5, it / 5, 0)) }, "turned $turns: on open floor")
                assertEquals(2, b.carcasses.size, "two carcasses for a party of two")
                val tiles = (0..15).flatMap { x -> (0..15).map { y -> d.map.roomBase(room).transform(x, y, 0) } }.filter { !Bosses.blocked(it) }
                for (c in b.carcasses) {
                    assertTrue(Bosses.gap(b.npc, c, 1) == 2, "turned $turns: a tile's gap between it and the carcass at $c")
                    // the tiles after one's edge and before the other's, along the line that parts them
                    fun parts(v: Int, lo: Int, mid: Int) = v in mid + 2 until lo || v in lo + s until mid - 1
                    val gap = tiles.filter { parts(it.x, n.x, c.x) && it.y in c.y - 1..c.y + 1 || parts(it.y, n.y, c.y) && it.x in c.x - 1..c.x + 1 }
                    assertTrue(gap.isNotEmpty(), "turned $turns: a player can stand between it and the carcass at $c")
                    for (l in gap) { ps[0].location = l; assertTrue(b.blocked(c), "turned $turns: $l is between it and the carcass at $c") }
                }
            } finally { ps.forEach { it.pulseManager.clear(); Dungeon.of(it)?.leave(it, false); it.close() } }
        }
    }

    @Test fun every_boss_can_be_fought_in_melee_in_every_turn_of_its_room() {
        val wrong = (Bosses.ROOMS.keys - Boss.DIVINE_SKINWEAVER).flatMap { boss -> (0..3).mapNotNull { melee(boss, it) } }
        assertEquals(emptyList<String>(), wrong)
    }
}
