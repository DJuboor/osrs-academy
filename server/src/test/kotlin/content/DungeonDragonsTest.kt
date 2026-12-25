package content

import TestUtils
import content.minigame.dungeoneering.*
import core.cache.def.impl.AnimationDefinition
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.RenderAnimationDefinition
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.timer.impl.DragonFireImmunity
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Daemonheim's five dragons bite, breathe and cast beside a player, and only throw fire and cast at one out of reach. */
class DungeonDragonsTest {
    companion object { init {
        TestUtils.preTestSetup(); DungeonListeners().defineListeners(); core.game.system.timer.TimerRegistry.registerTimer(DragonFireImmunity())
    } }

    private val BREATH = mapOf(false to 13152, true to 13164); private val THROW = mapOf(false to 13155, true to 13160)

    private fun withDragon(name: String, body: (Player, DungeonMonster) -> Unit) {
        val p = TestUtils.getMockPlayer("dgd-${name.take(5)}")
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99
            val id = Monsters.pick(name, 90)!!; val size = NPCDefinition.forId(id).size
            // a room with nothing in the way from the dragon to six tiles past it
            val (d, room, at) = (1L..40L).asSequence().map { Dungeon(DungeonSettings(1, 1, DungeonSize.MEDIUM, 1), listOf(p), it) }.flatMap { d ->
                d.layout.rooms.asSequence().filter { d.layout.role[it] == RoomRole.NORMAL }.onEach { d.open(it) }.flatMap { r ->
                    (1..15 - size - 6).asSequence().flatMap { x -> (1..15 - size).asSequence().map { y -> Triple(d, r, x to y) } }
                }
            }.first { (d, r, at) -> (0 until size + 6).all { x -> (0 until size).all { y -> !Bosses.blocked(d.map.tile(r, at.first + x, at.second + y)) } } }
            d.start(); TestUtils.advanceTicks(2, false)
            d.guards[room].orEmpty().toList().forEach { it.clear() }
            val m = DungeonMonster(id, d.map.tile(room, at.first, at.second), d, room).also { it.init(); it.setAggressive(false); it.isWalks = false }
            try { body(p, m) } finally { m.clear() }
        } finally {
            Dungeon.of(p)?.leave(p, false)
            p.close()
        }
    }

    /** The player [n] tiles past the dragon's side. */
    private fun stand(p: Player, m: DungeonMonster, n: Int) {
        p.properties.teleportLocation = m.location.transform(m.size() - 1 + n, 1, 0); TestUtils.advanceTicks(1, false)
        p.walkingQueue.reset()
        assertEquals(m.room, m.dungeon!!.map.roomAt(p.location))
    }

    /** What [times] swings do: each one's animation (601's id, -1 the bite), its style and its max hit. */
    private fun swings(p: Player, m: DungeonMonster, times: Int): Map<Pair<Int, CombatStyle>, Int> {
        val iron = m.name == "Iron dragon"
        val names = mapOf(Dg.seq(BREATH.getValue(iron)) to BREATH.getValue(iron), Dg.seq(THROW.getValue(iron)) to THROW.getValue(iron), m.properties.attackAnimation.id to -1)
        val seen = HashMap<Pair<Int, CombatStyle>, Int>()
        repeat(times) {
            val h = m.getSwingHandler(true); val s = BattleState(m, p)
            val delay = h.swing(m, p, s)
            assertTrue(delay >= 1); m.animator.reset(); h.visualize(m, p, s)
            seen.merge(names.getValue(m.animator.animation.id) to s.style, s.maximumHit, ::maxOf)
        }
        return seen
    }

    @Test fun each_dragon_bites_breathes_and_casts_beside_you_and_throws_fire_and_casts_from_away() {
        for (name in DungeonDragons.NAMES) withDragon(name) { p, m ->
            val iron = name == "Iron dragon"; val throws = THROW.getValue(iron)
            stand(p, m, 1)
            val near = swings(p, m, 120)
            assertEquals(setOf(-1 to CombatStyle.MELEE, BREATH.getValue(iron) to CombatStyle.MAGIC, throws to CombatStyle.MAGIC), near.keys, "$name beside")
            assertEquals(DungeonDragons.FIRE_MAX, near.getValue(BREATH.getValue(iron) to CombatStyle.MAGIC), "$name: its breath")
            assertTrue(near.getValue(throws to CombatStyle.MAGIC) in 5..30, "$name beside only casts, it throws no fire: ${near.getValue(throws to CombatStyle.MAGIC)}")
            stand(p, m, 6)
            val far = swings(p, m, 120)
            assertEquals(setOf(throws to CombatStyle.MAGIC), far.keys, "$name out of reach")
            assertEquals(DungeonDragons.FIRE_MAX, far.getValue(throws to CombatStyle.MAGIC), "$name: its fire from away")
        }
    }

    @Test fun the_shield_the_potion_and_the_prayer_guard_from_the_fire() = withDragon("Frost dragon") { p, m ->
        fun most(): Int { stand(p, m, 1); return swings(p, m, 80).getValue(13152 to CombatStyle.MAGIC) }
        assertEquals(60, most())
        p.prayer.getActive().add(PrayerType.PROTECT_FROM_MAGIC)
        assertEquals(24, most(), "Protect from Magic")
        p.equipment.replace(Item(Dg.obj(16933)), 5)
        assertEquals(6, most(), "the shield, which the prayer adds nothing to")
        p.prayer.getActive().clear()
        assertEquals(6, most(), "the shield")
        core.api.registerTimer(p, core.api.spawnTimer<DragonFireImmunity>(500))
        assertEquals(0, most(), "the shield and a cure potion")
        p.equipment.clear()
        assertEquals(54, most(), "a cure potion")
    }

    @Test fun a_dragon_out_of_reach_burns_and_one_beside_too() {
        for (away in listOf(1, 6)) withDragon("Green dragon") { p, m ->
            stand(p, m, away)
            val at = m.location
            m.attack(p)
            val styles = HashSet<Int>(); var hurt = false
            repeat(160) {
                p.properties.combatPulse.stop(); p.skills.lifepoints = 99
                TestUtils.advanceTicks(1, false)
                m.animator.animation?.let { styles += it.id }
                hurt = hurt || p.skills.lifepoints < 99
            }
            assertTrue(Dg.seq(13155) in styles, "$away: throws or casts, $styles")
            assertEquals(away == 1, Dg.seq(13152) in styles, "$away: breathes only beside")
            assertEquals(away == 1, m.properties.attackAnimation.id in styles, "$away: bites only beside")
            assertTrue(hurt, "$away: it hurts")
            assertEquals(at, m.location, "it stands and fights from where it is")
        }
    }

    @Test fun a_dragon_does_not_burn_and_its_hide_stops_magic_as_before() = withDragon("Black dragon") { p, m ->
        assertEquals(0, core.api.calculateDragonfireMaxHit(m, 60))
        assertEquals(m.skills.getStaticLevel(Skills.ATTACK), m.skills.getStaticLevel(Skills.MAGIC), "casts at its level")
        assertEquals(10 * (m.properties.bonuses[8] + 64), CombatStyle.MAGIC.swingHandler.calculateDefence(m, p))
        val rat = DungeonMonster(Monsters.pick("Giant rat", 5)!!, m.location, m.dungeon, m.room).also { it.init() }
        try { assertEquals(60, core.api.calculateDragonfireMaxHit(rat, 60)); assertFalse(rat.getSwingHandler(true) is core.game.node.entity.combat.MultiSwingHandler) } finally { rat.clear() }
    }

    /** Every seq a dragon plays moves its own skeleton: the iron dragon's is not the others' (it came apart as it bit). */
    @Test fun each_dragon_moves_its_own_skeleton() {
        fun framesets(seq: Int) = AnimationDefinition.forId(seq).anIntArray2139.map { it ushr 16 }.toSet()
        for (name in DungeonDragons.NAMES) for ((id, _) in Monsters.byName.getValue(name)) {
            val def = NPCDefinition.forId(id); val iron = name == "Iron dragon"
            val stand = framesets(RenderAnimationDefinition.forId(def.renderAnimationId).standAnimationId)
            val m = DungeonMonster(id, core.game.world.map.Location(3200, 3200, 0)).also { it.initConfig() }
            for (seq in listOf(m.properties.attackAnimation.id, m.properties.defenceAnimation.id, m.properties.deathAnimation.id, Dg.seq(BREATH.getValue(iron)), Dg.seq(THROW.getValue(iron))))
                assertEquals(stand, framesets(seq), "$name $id: seq $seq")
        }
    }

    /** Wherever a dragon stands on a floor, the start room had one shield for the party, whatever the complexity; where none can come, it had none. */
    @Test fun the_start_room_has_a_shield_wherever_a_dragon_can_come() {
        val shield = DungeonDrops.id("Anti-dragon shield"); var met = 0
        for (level in listOf(3, 70, 99)) {
            val p = TestUtils.getMockPlayer("dgd-start-$level")
            try {
                for (s in 0 until Skills.NUM_SKILLS) p.skills.setStaticLevel(s, level)
                p.skills.updateCombatLevel(); p.properties.combatLevel = p.properties.currentCombatLevel
                for (floor in listOf(1, 12, 18, 36, 48)) for (c in 1..6) for (seed in 1L..3L) {
                    val d = Dungeon(DungeonSettings(floor, c, DungeonSize.SMALL, 1), listOf(p), seed)
                    d.open(d.layout.start); Supplies.lay(d)
                    val base = d.map.roomBase(d.layout.start)
                    val there = (0..15).sumOf { x -> (0..15).sumOf { y -> core.game.node.item.GroundItemManager.getItems().count { it.id == shield && it.location == base.transform(x, y, 0) } } }
                    assertEquals(if (StartRoom.needs(d).dragon) 1 else 0, there, "level $level floor $floor complexity $c: shields")
                    if (level == 3) assertEquals(0, there, "level 3: no dragon comes")
                    d.layout.rooms.forEach { d.open(it) }
                    if (d.guards.values.flatten().any { DungeonDragons.isDragon(it.name) }) { met++; assertEquals(1, there, "level $level floor $floor complexity $c seed $seed: a dragon and no shield") }
                }
            } finally { p.close() }
        }
        assertTrue(met > 10, "dragons met on $met floors")
    }

    @Test fun iron_dragons_and_night_spiders_drop_the_shield_commonly() {
        val shield = DungeonDrops.id("Anti-dragon shield"); val rnd = kotlin.random.Random(5)
        fun share(name: String) = (1..4000).count { DungeonDrops.roll(name, 90, rnd).any { it.first == shield } } / 4000.0
        for (name in DungeonDrops.DRAGON_SHIELD) assertEquals(0.2, share(name), 0.03, name)
        assertTrue(share("Frost dragon") < 0.02)
    }
}
