package tests

import TestUtils
import content.item.KorasiSword
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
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
                assertEquals(listOf(first, first / 2, first / 4), state.targets.map { it.estimatedHit })
            } finally {
                npcs.forEach { it.clear() }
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

    private fun arm(p: core.game.node.entity.player.Player) {
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH)) p.skills.setStaticLevel(s, 99).also { p.skills.setLevel(s, 99) }
        p.equipment.replace(Item(KorasiSword.ID), EquipmentContainer.SLOT_WEAPON)
        p.settings.specialEnergy = 100
        p.settings.setSpecialToggled(true)
    }
}
