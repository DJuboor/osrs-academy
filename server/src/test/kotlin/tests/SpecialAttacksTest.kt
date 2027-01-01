package tests

import TestUtils
import content.boss.SunderSpecialHandler
import content.item.*
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatPulse
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.world.map.RegionManager
import core.plugin.Plugin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The special attack audit: every special weapon held to OSRS's (the package's README names the source of each). */
class SpecialAttacksTest {
    companion object {
        private const val ARROWS = Items.RUNE_ARROW_892
        private const val SHORTBOW = 861
        private const val LONGBOW = 859
        private const val SEERCULL = 6724
        private const val THROWNAXE = 805
        private const val BONE_CROSSBOW = 8880

        init {
            TestUtils.preTestSetup()
            for (h in listOf<Plugin<*>>(SnapshotSpecialHandler(), PowershotSpecialHandler(), SeercullSpecialHandler(), ChainhitSpecialHandler(), SnipeSpecialHandler(), BackstabSpecialHandler(),
                DescentOfDarknessSpecialHandler(), EnergyDrainSpecialHandler(), ImpaleSpecialHandler(), SaradominsLightningHandler(), SunderSpecialHandler(), PowerstabSpecialHandler(),
                SpearWallSpecialHandler(), PunctureSpecialHandler(), CleaveSpecialHandler(), SeverSpecialHandler(), SweepSpecialHandler(), JudgementSpecialHandler(), WarstrikeSpecialHandler(),
                HealingBladeSpecialHandler(), IceCleaveSpecialHandler(), SliceAndDiceSpecialHandler(), ShatterSpecialHandler(), AncientMaceSpecialHandler(), WeakenSpecialHandler(), ClobberSpecialHandler())) h.newInstance(null)
        }
    }

    private val fighting = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS)

    private fun fighter(name: String, weapon: Int = -1, ammo: Int = 0) = TestUtils.getMockPlayer(name).also { p ->
        for (s in fighting) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.skills.lifepoints = 99
        p.skills.prayerPoints = 99.0
        if (weapon > 0) wield(p, weapon)
        if (ammo > 0) quiver(p, ammo)
    }

    private fun wield(p: Player, id: Int, amount: Int = 1) = p.equipment.replace(Item(id, amount), EquipmentContainer.SLOT_WEAPON).also { p.equipment.refresh() }
    private fun quiver(p: Player, amount: Int, id: Int = ARROWS) = p.equipment.replace(Item(id, amount), EquipmentContainer.SLOT_ARROWS).also { p.equipment.refresh() }
    private fun handler(p: Player, style: CombatStyle = CombatStyle.MELEE) = style.swingHandler.getSpecial(p.equipment[3].id)!!

    private fun ready(p: Player) {
        p.settings.specialEnergy = 100
        if (!p.settings.isSpecialToggled) p.settings.toggleSpecialBar()
    }

    private fun swing(p: Player, victim: Entity, style: CombatStyle = CombatStyle.MELEE, state: BattleState = BattleState(p, victim)): Pair<BattleState, Int> {
        ready(p)
        return state to handler(p, style).swing(p, victim, state)
    }

    /** What lies on the ground at [victim]'s feet of [id], and the floor cleared of it. */
    private fun swept(victim: Entity, id: Int): Int {
        val items = core.game.node.item.GroundItemManager.getItems().filter { it.id == id && it.location == victim.location }
        items.forEach { core.game.node.item.GroundItemManager.destroy(it) }
        return items.sumOf { it.amount }
    }

    @Test fun theBowSpecialsMaxHitIsTheLevelAndTheArrowAlone() {
        // OSRS's formula: floor(0.5 + (99 + 10) x (49 + 64) / 640) with rune arrows
        for (bow in listOf(SHORTBOW, LONGBOW, SEERCULL)) fighter("spec-max-$bow", bow, 100).use { p ->
            val special = handler(p, CombatStyle.RANGE)
            assertEquals(19, special.calculateHit(p, p, 1.0), "$bow")
            p.prayer.toggle(PrayerType.EAGLE_EYE)
            p.settings.toggleAttackStyleIndex(0)
            assertEquals(19, special.calculateHit(p, p, 1.0), "$bow: no prayer, no style")
            p.skills.setLevel(Skills.RANGE, 112)
            assertEquals(22, special.calculateHit(p, p, 1.0), "$bow: a potion counts")
        }
        fighter("spec-max-axe", THROWNAXE).use { p -> // 26 ranged strength; the arrows worn don't count
            val with = handler(p, CombatStyle.RANGE).calculateHit(p, p, 1.0)
            val strength = p.equipment[3].definition.getConfiguration<IntArray>(ItemConfigParser.BONUS)[14]
            assertEquals(Math.floor(0.5 + 109 * (strength + 64) / 640.0).toInt(), with)
            quiver(p, 100)
            assertEquals(with, handler(p, CombatStyle.RANGE).calculateHit(p, p, 1.0))
        }
    }

    @Test fun snapshotSpendsTwoArrowsAndAsksForThem() {
        fighter("spec-snap", SHORTBOW, 1).use { p -> fighter("spec-snap-victim").use { v ->
            assertEquals(-1, swing(p, v, CombatStyle.RANGE).second)
            assertEquals(100, p.settings.specialEnergy, "nothing spent with one arrow")
            quiver(p, 1000)
            val (state, delay) = swing(p, v, CombatStyle.RANGE)
            assertTrue(delay > 0)
            assertEquals(45, p.settings.specialEnergy)
            assertEquals(1000, p.equipment[13].amount)
            handler(p, CombatStyle.RANGE).postSwing(p, v, state)
            assertEquals(998, p.equipment[13].amount)
        } }
    }

    @Test fun noSpecialDropsMoreThanItSpends() {
        for ((weapon, spent) in listOf(SHORTBOW to 2, LONGBOW to 1, SEERCULL to 1)) fighter("spec-ammo-$weapon", weapon, 1000).use { p -> fighter("spec-ammo-v-$weapon").use { v ->
            swept(v, ARROWS)
            var dropped = 0
            repeat(60) {
                val before = p.equipment[13].amount
                v.skills.lifepoints = 99
                val (state, _) = swing(p, v, CombatStyle.RANGE)
                handler(p, CombatStyle.RANGE).postSwing(p, v, state)
                assertEquals(spent, before - p.equipment[13].amount, "$weapon")
                val fell = swept(v, ARROWS)
                assertTrue(fell <= spent, "$weapon dropped $fell of $spent")
                dropped += fell
            }
            assertTrue(dropped > 0)
        } }
    }

    @Test fun snipeAndBackstabNeverMissWhoeverTheyHaveNotHurt() {
        for ((weapon, style) in listOf(BONE_CROSSBOW to CombatStyle.RANGE, 8872 to CombatStyle.MELEE)) fighter("spec-dttd-$weapon", weapon).use { p -> fighter("spec-dttd-v-$weapon").use { v -> fighter("spec-dttd-o-$weapon").use { other ->
            core.api.setQuestStage(p, content.data.Quests.DEATH_TO_THE_DORGESHUUN, 100)
            if (style == CombatStyle.RANGE) quiver(p, 1000, Items.BONE_BOLTS_8882)
            fun landed(): Int = (1..150).count {
                v.skills.setLevel(Skills.DEFENCE, 99)
                v.properties.bonuses.indices.forEach { b -> v.properties.bonuses[b] = 3000 } // nothing lands by its roll
                v.skills.lifepoints = 99
                swing(p, v, style).first.estimatedHit > 0
            }
            assertTrue(landed() > 100, "nobody has hurt it")
            v.impactHandler.manualHit(p, 1, HitsplatType.NORMAL)
            assertTrue(landed() < 30, "the wielder hurt it last")
            v.impactHandler.manualHit(other, 1, HitsplatType.NORMAL)
            assertTrue(landed() > 100, "somebody else did")
            v.skills.setLevel(Skills.DEFENCE, 50)
            swing(p, v, style)
            assertEquals(50, v.skills.getLevel(Skills.DEFENCE), "a Defence lowered already is left")
        } } }
    }

    @Test fun theSpecialsRollAgainstTheirOwnDefence() {
        val slash = listOf(1215, 1305, 4151, 4587, 3204, 11694, 11696, 11698, 11700, 14484, 11730)
        val crush = listOf(1434, 11061)
        fighter("spec-def").use { p -> fighter("spec-def-v").use { v ->
            for ((ids, bonus) in listOf(slash to 1, crush to 2, listOf(6746) to 0)) for (id in ids) {
                wield(p, id)
                for (i in 0 until 4) {
                    p.settings.toggleAttackStyleIndex(i)
                    for (k in 5..7) v.properties.bonuses[k] = 100 * (k - 4)
                    val level = handler(p).calculateDefence(v, p) / (100 * (bonus + 1) + 64)
                    assertEquals(level * (100 * (bonus + 1) + 64), handler(p).calculateDefence(v, p), "$id style $i")
                    assertTrue(level in 107..110, "$id style $i: $level")
                }
            }
        } }
    }

    @Test fun energyDrainTakesATenthOfWhatIsLeftAndOnlyOnAHit() {
        fighter("spec-whip", 4151).use { p -> fighter("spec-whip-v").use { v ->
            var hit = false; var miss = false
            repeat(300) {
                p.settings.runEnergy = 20.0; v.settings.runEnergy = 50.0
                v.skills.lifepoints = 99
                if (swing(p, v).first.estimatedHit > 0) {
                    hit = true
                    assertEquals(45.0, v.settings.runEnergy, 0.001); assertEquals(25.0, p.settings.runEnergy, 0.001)
                } else if (v.settings.runEnergy == 50.0) { miss = true; assertEquals(20.0, p.settings.runEnergy, 0.001) }
            }
            assertTrue(hit && miss)
        } }
    }

    @Test fun saradominsLightningIsAMeleeHitAndAMagicOne() {
        fighter("spec-ss", 11730).use { p -> fighter("spec-ss-v").use { v ->
            v.skills.setLevel(Skills.DEFENCE, 0)
            fun rolls(): List<Pair<Int, Int>> = (1..200).map {
                v.skills.lifepoints = 99
                val state = swing(p, v).first
                handler(p).adjustBattleState(p, v, state)
                state.targets[0].estimatedHit to state.targets[1].estimatedHit
            }
            val max = handler(p).calculateHit(p, v, 1.1)
            rolls().let { r -> assertTrue(r.maxOf { it.first } > max * 0.7); assertEquals(16, r.maxOf { it.second }) }
            v.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            rolls().let { r -> assertTrue(r.maxOf { it.first } <= max * 0.6); assertEquals(16, r.maxOf { it.second }, "the lightning is magic's") }
            v.prayer.toggle(PrayerType.PROTECT_FROM_MAGIC)
            rolls().let { r -> assertTrue(r.maxOf { it.first } > max * 0.7); assertEquals(0, r.maxOf { it.second }, "and no use against its prayer") }
            val before = p.skills.getExperience(Skills.MAGIC)
            val state = BattleState(p, v)
            state.targets = arrayOf(BattleState(p, v).also { it.estimatedHit = 10 }, BattleState(p, v).also { it.estimatedHit = 5 })
            core.game.node.entity.combat.CombatSwingHandler.EXPERIENCE_MOD = 4.0
            handler(p).addExperience(p, v, state)
            assertEquals(10.0, (p.skills.getExperience(Skills.MAGIC) - before) / p.skills.experienceMultiplier, 0.2)
        } }
    }

    @Test fun sunderTakesDefenceFirstThenTheNext() {
        fighter("spec-anchor", SunderSpecialHandler.ANCHOR).use { p -> fighter("spec-anchor-v").use { v ->
            fun sundered(): Int {
                repeat(200) {
                    for (s in listOf(Skills.ATTACK, Skills.RANGE, Skills.MAGIC)) if (v.skills.getLevel(s) > 1) v.skills.setLevel(s, 99)
                    v.skills.lifepoints = 99
                    val was = fighting.map { v.skills.getLevel(it) }
                    if (swing(p, v).first.estimatedHit >= 10) return fighting.first { v.skills.getLevel(it) < was[fighting.indexOf(it)] }
                }
                error("never hit 10")
            }
            for (s in listOf(Skills.DEFENCE, Skills.ATTACK, Skills.RANGE, Skills.MAGIC)) { assertEquals(s, sundered()); v.skills.setLevel(s, 1) }
        } }
    }

    @Test fun everyTargetOfAWideSpecialTakesItsOwnHit() {
        fighter("spec-2h", 7158).use { p ->
            val a = NPC.create(83, p.location.transform(1, 0, 0)).also { it.init() }
            val b = NPC.create(83, p.location.transform(0, 1, 0)).also { it.init() }
            try {
                val state = BattleState(p, a)
                state.targets = arrayOf(BattleState(p, a).also { it.style = CombatStyle.MELEE; it.estimatedHit = 7 }, BattleState(p, b).also { it.style = CombatStyle.MELEE; it.estimatedHit = 9 })
                a.skills.lifepoints = 50; b.skills.lifepoints = 5
                handler(p).adjustBattleState(p, a, state)
                assertEquals(listOf(7, 5), state.targets.map { it.estimatedHit }, "each by its own hitpoints")
                b.skills.lifepoints = 50
                handler(p).impact(p, a, state)
                assertEquals(43 to 45, a.skills.lifepoints to b.skills.lifepoints)
            } finally { a.clear(); b.clear() }
        }
    }

    @Test fun chainHitFliesOnToOthersAndStopsAtAMiss() {
        fighter("spec-chain", THROWNAXE).use { p ->
            wield(p, THROWNAXE, 10000)
            val first = NPC.create(83, p.location.transform(3, 0, 0)).also { it.init() }
            val others = listOf(4 to 0, 3 to 1, 2 to 2, 3 to 2, 5 to 1, 4 to 2).map { (x, y) -> NPC.create(83, p.location.transform(x, y, 0)).also { it.init() } }
            val far = NPC.create(83, p.location.transform(3, 8, 0)).also { it.init() }
            val all = listOf(first) + others + far
            try {
                fun zone(multi: Boolean) = (all + p).forEach { it.properties.isMultiZone = multi }
                fun spent(def: Int): Int {
                    all.forEach { it.skills.setStaticLevel(Skills.DEFENCE, def); it.skills.setLevel(Skills.DEFENCE, def); it.skills.setStaticLevel(Skills.HITPOINTS, 9999); it.skills.lifepoints = 9999 }
                    val (state, delay) = swing(p, first, CombatStyle.RANGE)
                    assertTrue(delay > 0)
                    handler(p, CombatStyle.RANGE).postSwing(p, first, state)
                    return 100 - p.settings.specialEnergy
                }
                zone(false)
                repeat(20) { assertEquals(10, spent(1), "one target in single combat") }
                zone(true)
                val easy = (1..60).map { spent(1) }
                assertEquals(50, easy.maxOrNull(), "five at most, the bar's tenth each")
                assertTrue((1..40).map { spent(50000) }.average() < 15, "a miss ends it")
                TestUtils.advanceTicks(8, false)
                assertEquals(9999, far.skills.lifepoints, "one out of reach is never hit")
                assertTrue(others.any { it.skills.lifepoints < 9999 } )
            } finally { all.forEach { it.clear() } }
        }
    }

    @Test fun eachPlaysItsOwnSoundAlone() {
        for ((id, style) in listOf(SHORTBOW to CombatStyle.RANGE, LONGBOW to CombatStyle.RANGE, SEERCULL to CombatStyle.RANGE, THROWNAXE to CombatStyle.RANGE, BONE_CROSSBOW to CombatStyle.RANGE,
            11235 to CombatStyle.RANGE, SunderSpecialHandler.ANCHOR to CombatStyle.MELEE, 6739 to CombatStyle.MELEE)) assertTrue(style.swingHandler.getSpecial(id)!!.ownAudio, "$id")
        assertFalse(CombatStyle.RANGE.swingHandler.ownAudio || CombatStyle.MELEE.swingHandler.ownAudio)
    }

    @Test fun aWholeSnapshotThroughTheCombatPulse() {
        fighter("spec-pulse", SHORTBOW, 50).use { p ->
            val npc = NPC.create(83, p.location.transform(4, 0, 0)).also { it.init() }
            try {
                npc.skills.setStaticLevel(Skills.HITPOINTS, 9999); npc.skills.lifepoints = 9999
                npc.skills.setLevel(Skills.DEFENCE, 1)
                ready(p)
                assertTrue(CombatPulse.swing(p, npc, p.getSwingHandler(true)))
                assertEquals(1074, p.animator.animation.id)
                assertEquals(256, p.animator.graphics.id)
                assertEquals(48, p.equipment[13].amount)
            } finally { npc.clear() }
        }
    }
}
