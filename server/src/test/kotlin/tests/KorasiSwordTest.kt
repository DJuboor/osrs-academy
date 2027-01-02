package tests

import TestUtils
import content.item.KorasiSword
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatPulse
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

class KorasiSwordTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theSwordIsTheVoidKnightsWithItsSpecial() {
        val def = ItemDefinition.forId(KorasiSword.ID)
        assertEquals("Korasi's sword", def.name)
        assertTrue(def.getConfiguration(ItemConfigParser.HAS_SPECIAL, false), "a special bar")
        // 2010's: +60 stab, +70 slash, -2 crush, +1 slash defence, +70 strength
        assertArrayEquals(intArrayOf(60, 70, -2, 0, 0, 0, 1, 0, 0, 0, 0, 70, 0, 0, 0), def.getConfiguration<IntArray>(ItemConfigParser.BONUS))
        assertEquals(4, def.getConfiguration(ItemConfigParser.ATTACK_SPEED, 0), "a longsword that swings as fast as a scimitar")
        assertEquals(70001, def.maleWornModelId1)
        assertEquals(1744, def.modelZoom, "634's own: the icon's 28 by 29 pixels of October 2010")
        assertEquals(1582, def.getConfiguration(ItemConfigParser.RENDER_ANIM_ID, 0), "634's own stance")
    }

    @Test fun disruptHitsFromHalfToOneAndAHalfTheMeleeMax() {
        val hits = (1..4000).map { KorasiSword.disrupt(20) }
        assertEquals(10, hits.minOrNull())
        assertEquals(30, hits.maxOrNull())
    }

    @Test fun inMultiCombatItHasNoLeastHit() {
        val hits = (1..4000).map { KorasiSword.disruptMulti(20) }
        assertEquals(0, hits.minOrNull())
        assertEquals(30, hits.maxOrNull())
    }

    @Test fun disruptTrainsMagicAndHitpointsAndNoMelee() {
        TestUtils.getMockPlayer("korasi_xp").use { p ->
            arm(p)
            val npc = NPC.create(NPCs.GREATER_DEMON_83, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                val handler = KorasiSword()
                val state = BattleState(p, npc)
                handler.swing(p, npc, state)
                handler.adjustBattleState(p, npc, state)
                val before = (0..23).map { p.skills.getExperience(it) }
                handler.addExperience(p, npc, state)
                val gained = (0..23).filter { p.skills.getExperience(it) > before[it] }
                assertEquals(setOf(Skills.HITPOINTS, Skills.MAGIC), gained.toSet())
                val hit = state.targets[0].estimatedHit
                val magic = p.skills.getExperience(Skills.MAGIC) - before[Skills.MAGIC]
                val hitpoints = p.skills.getExperience(Skills.HITPOINTS) - before[Skills.HITPOINTS]
                assertEquals(2.0 / 1.33, magic / hitpoints, 0.05, "2 Magic and 1.33 Hitpoints a point of $hit")
            } finally {
                npc.clear()
            }
        }
    }

    @Test fun disruptTakesSixtyPercentAndStrikesOneTargetOutsideMulti() {
        TestUtils.getMockPlayer("korasi_single").use { p ->
            arm(p)
            val npc = NPC.create(NPCs.GREATER_DEMON_83, p.location.transform(1, 0, 0)).also { it.init() }
            val near = NPC.create(NPCs.GREATER_DEMON_83, p.location.transform(1, 1, 0)).also { it.init() }
            try {
                val state = BattleState(p, npc)
                assertEquals(1, KorasiSword().swing(p, npc, state))
                assertEquals(40, p.settings.specialEnergy)
                assertEquals(listOf<Any>(npc), state.targets.map { it.victim })
                assertEquals(CombatStyle.MAGIC, state.targets[0].style)
                assertTrue(state.targets[0].estimatedHit > 0, "it never misses")
            } finally {
                npc.clear(); near.clear()
            }
        }
    }

    @Test fun inMultiCombatItJumpsTwiceForAHalfThenAQuarter() {
        TestUtils.getMockPlayer("korasi_multi").use { p ->
            arm(p)
            val at = p.location
            val npcs = listOf(at.transform(1, 0, 0), at.transform(3, 0, 0), at.transform(5, 0, 0), at.transform(7, 0, 0))
                .map { NPC.create(NPCs.GREATER_DEMON_83, it).also { n -> n.init(); n.properties.isMultiZone = true } }
            try {
                val state = BattleState(p, npcs[0])
                KorasiSword().swing(p, npcs[0], state)
                assertEquals(npcs.take(3), state.targets.map { it.victim }, "the nearest to the one before, three in all")
                val first = state.targets[0].estimatedHit
                assertTrue(first >= 0)
                assertEquals((0..2).map { KorasiSword.share(first, it) }, state.targets.map { it.estimatedHit })
            } finally {
                npcs.forEach { it.clear() }
            }
        }
    }

    @Test fun theOthersTakeAHalfAndAQuarterButOneAtTheLeast() {
        fun shares(first: Int) = (0..2).map { KorasiSword.share(first, it) }
        assertEquals(listOf(87, 43, 21), shares(87)) // the recording of October 2010
        assertEquals(listOf(193, 96, 48), shares(193))
        assertEquals(listOf(1, 1, 1), shares(1)) // "possible to hit 1, 1, 1"
        assertEquals(listOf(3, 1, 1), shares(3))
        assertEquals(listOf(0, 0, 0), shares(0))
    }

    /** A whole Disrupt through the combat pulse: who is struck in which tick, by what, and what it trains. */
    @Test fun eachIsStruckATickAfterTheOneBeforeByTheLightning() {
        for (multi in listOf(false, true)) TestUtils.getMockPlayer("korasi_turns_$multi").use { p ->
            arm(p)
            p.properties.isMultiZone = multi
            p.properties.isRetaliating = false // its own melee swings back would be counted
            val npcs = listOf(1, 3, 5, 7).map { x -> NPC.create(1, p.location.transform(x, 0, 0)).also { n ->
                n.init(); n.isNeverWalks = true; n.properties.isMultiZone = multi; n.skills.setStaticLevel(Skills.HITPOINTS, 9999); n.skills.lifepoints = 9999 } }
            try {
                val before = (0..23).map { p.skills.getExperience(it) }
                assertTrue(CombatPulse.swing(p, npcs[0], KorasiSword()))
                assertEquals(CAST, p.animator.graphics?.id, "634's bolt on the sword, not 530's purple 1729")
                assertTrue(npcs.none { it.animator.graphics?.id == STRIKE }, "the lightning comes with the hit")
                val struck = npcs.map { -1 }.toMutableList()
                repeat(6) { tick ->
                    TestUtils.advanceTicks(1, false)
                    npcs.forEachIndexed { i, n ->
                        if (struck[i] < 0 && n.skills.lifepoints < 9999) {
                            struck[i] = tick
                            assertEquals(STRIKE, n.animator.graphics?.id, "lightning on target $i")
                        }
                    }
                }
                val hits = npcs.map { 9999 - it.skills.lifepoints }
                if (hits[0] > 0) {
                    assertEquals(if (multi) listOf(0, 1, 2, -1) else listOf(0, -1, -1, -1), struck, "ticks, multi $multi")
                    assertEquals(if (multi) (0..2).map { KorasiSword.share(hits[0], it) } + 0 else listOf(hits[0], 0, 0, 0), hits)
                }
                val gained = (0..23).filter { p.skills.getExperience(it) > before[it] }.toSet()
                assertEquals(if (hits[0] > 0) setOf(Skills.HITPOINTS, Skills.MAGIC) else emptySet(), gained)
                assertEquals(hits.sum() * 2.0, p.skills.getExperience(Skills.MAGIC) - before[Skills.MAGIC], 0.01, "2 Magic a point of every hit")
            } finally {
                npcs.forEach { it.clear() }
            }
        }
    }

    @Test fun oneGoneBeforeItsTurnIsLeftOut() {
        TestUtils.getMockPlayer("korasi_gone").use { p ->
            arm(p)
            val npcs = listOf(1, 3, 5).map { x -> NPC.create(1, p.location.transform(x, 0, 0)).also { n -> n.init(); n.skills.lifepoints = 9999 } }
            try {
                val state = BattleState(p, npcs[0])
                state.targets = npcs.map { BattleState(p, it).also { s -> s.estimatedHit = 4 } }.toTypedArray()
                npcs[1].clear()
                KorasiSword().impact(p, npcs[0], state)
                TestUtils.advanceTicks(4, false)
                assertEquals(listOf(9995, 9999, 9995), npcs.map { it.skills.lifepoints })
            } finally {
                npcs.forEach { it.clear() }
            }
        }
    }

    /** Swings by the clock: four ticks apart, as a scimitar's, and no less after a Disrupt. */
    @Test fun itSwingsEveryFourTicks() {
        TestUtils.getMockPlayer("korasi_speed").use { p ->
            arm(p)
            p.settings.setSpecialToggled(true) // toggles: off again
            val npc = NPC.create(1, p.location.transform(1, 0, 0)).also { it.init(); it.isNeverWalks = true; it.skills.setStaticLevel(Skills.HITPOINTS, 9999); it.skills.lifepoints = 9999 }
            try {
                KorasiSword().newInstance(null) // the test world loads no plugins
                RegionManager.forId(p.location.regionId).flagActive()
                val swings = mutableListOf<Int>()
                p.attack(npc)
                var next = p.properties.combatPulse.getNextAttack()
                repeat(26) { tick ->
                    if (tick == 12) p.settings.toggleSpecialBar()
                    TestUtils.advanceTicks(1, false)
                    val now = p.properties.combatPulse.getNextAttack()
                    if (now != next) { swings += tick; next = now }
                }
                assertEquals(40, p.settings.specialEnergy, "one of them a Disrupt")
                assertTrue(swings.size >= 5, "$swings")
                assertEquals(setOf(4), swings.zipWithNext { a, b -> b - a }.toSet(), "$swings")
            } finally {
                npc.clear()
            }
        }
    }

    @Test fun protectFromMagicDoesNotCutIt() {
        TestUtils.getMockPlayer("korasi_a").use { a ->
            TestUtils.getMockPlayer("korasi_b").use { b ->
                arm(a)
                b.location = a.location.transform(1, 0, 0)
                b.prayer.getActive().add(PrayerType.PROTECT_FROM_MAGIC)
                val handler = KorasiSword()
                val state = BattleState(a, b)
                handler.swing(a, b, state)
                val hit = state.targets[0].estimatedHit
                handler.adjustBattleState(a, b, state)
                assertEquals(minOf(hit, b.skills.lifepoints), state.targets[0].estimatedHit)
            }
        }
    }

    private val CAST = 3800
    private val STRIKE = 3801

    private fun arm(p: core.game.node.entity.player.Player) {
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH)) p.skills.setStaticLevel(s, 99).also { p.skills.setLevel(s, 99) }
        p.equipment.replace(Item(KorasiSword.ID), EquipmentContainer.SLOT_WEAPON)
        p.settings.specialEnergy = 100
        p.settings.setSpecialToggled(true)
    }
}
