package content.area.wilderness

import TestUtils
import content.area.desert.KalphiteQueenNPC
import core.api.EquipmentSlot
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.FireType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The King Black Dragon, the Chaos Elemental and the Kalphite Queen as they were in 2009 (each class's notes name the sources). */
class PvmBossesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun loaded(l: Location) = l.also { Region.load(RegionManager.forId(it.regionId)) }

    @Test fun theKbdsFireHits65AndHisOtherBreaths50UnprotectedAndTheShieldLeavesThe10() {
        TestUtils.getMockPlayer("kbd-breath").use { p ->
            val at = loaded(Location(2273, 4698, 0))
            val kbd = KingBlackDragonNPC(50, at).also { it.isRespawn = false; it.init() }
            p.location = at.transform(2, -6, 0)
            val handler = kbd.getSwingHandler(true) as KingBlackDragonNPC.KBDCombatSwingHandler
            fun maxes(): Map<FireType, Int> {
                val seen = HashMap<FireType, Int>()
                repeat(200) {
                    val s = BattleState(kbd, p)
                    handler.swing(kbd, p, s)
                    if (s.style == CombatStyle.RANGE) seen[handler.fireType] = handler.calculateHit(kbd, p, 1.0)
                }
                return seen
            }
            val bare = maxes()
            assertEquals(65, bare[FireType.FIERY_BREATH], "fire, unprotected (OSRS 65; 2009 \"60+\")")
            for (t in listOf(FireType.SHOCKING_BREATH, FireType.TOXIC_BREATH, FireType.ICY_BREATH)) assertEquals(50, bare[t], "$t, unprotected")
            p.equipment.replace(Item(Items.ANTI_DRAGON_SHIELD_1540), EquipmentSlot.SHIELD.ordinal)
            val shielded = maxes()
            assertEquals(6, shielded[FireType.FIERY_BREATH], "fire through the shield")
            assertEquals(10, shielded[FireType.ICY_BREATH], "the other breaths keep their 10 through any protection")

            p.location = at.transform(-1, 2, 0) // beside him
            var melee = -1
            repeat(100) { val s = BattleState(kbd, p); handler.swing(kbd, p, s); if (s.style == CombatStyle.MELEE) melee = handler.calculateHit(kbd, p, 1.0) }
            assertEquals(KingBlackDragonNPC.MELEE_MAX, melee, "his melee: 25 (2009 and OSRS)")
            kbd.clear()
        }
    }

    @Test fun theShockBreathTakesTwoOffEveryCombatStat() {
        TestUtils.getMockPlayer("kbd-shock").use { p ->
            val combat = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)
            for (s in combat) p.skills.setStaticLevel(s, 99)
            var tries = 0
            while (p.skills.getLevel(Skills.ATTACK) == 99 && tries++ < 200) FireType.SHOCKING_BREATH.task.exec(p, p)
            for (s in combat) assertEquals(97, p.skills.getLevel(s), "${Skills.SKILL_NAME[s]} down 2")
        }
    }

    @Test fun theChaosElementalsDiscordHits28ThroughPrayerAndMadnessTakesTheWeaponFirst() {
        TestUtils.getMockPlayer("chaos-madness").use { p ->
            val ce = ChaosElementalNPC(3200, loaded(Location(3263, 3932, 0))).also { it.isRespawn = false; it.init() }
            val handler = ce.getSwingHandler(true) as MultiSwingHandler
            assertEquals(listOf(28, 28, 28), handler.attacks.take(3).map { it.maximumHit }, "Discord's three styles: 28 (2009)")
            for (style in CombatStyle.values()) assertTrue(ce.isIgnoreProtection(style), "no prayer blocks it (2009)")

            for ((slot, id) in listOf(EquipmentSlot.WEAPON to Items.ABYSSAL_WHIP_4151, EquipmentSlot.SHIELD to Items.RUNE_DEFENDER_8850,
                    EquipmentSlot.HEAD to Items.HELM_OF_NEITIZNOT_10828, EquipmentSlot.FEET to Items.DRAGON_BOOTS_11732)) p.equipment.replace(Item(id), slot.ordinal)
            assertEquals(2, ChaosElementalNPC.ChaosCombatHandler.madness(p, 2))
            assertNull(p.equipment.get(EquipmentSlot.WEAPON.ordinal), "the weapon goes first")
            assertTrue(p.inventory.containsItem(Item(Items.ABYSSAL_WHIP_4151)))
            p.inventory.clear()
            repeat(28) { p.inventory.add(Item(Items.SHARK_385)) }
            assertEquals(0, ChaosElementalNPC.ChaosCombatHandler.madness(p, 4), "nothing comes off without room for it")
            ce.clear()
        }
    }

    @Test fun theQueensPrayersHardenButDoNotBlockAndHerHitsReach31() {
        TestUtils.getMockPlayer("kq-prayer").use { p ->
            val at = loaded(Location(3480, 9495, 0))
            val kq = KalphiteQueenNPC(1158, at).also { it.isRespawn = false; it.init() }
            assertTrue(kq.hasProtectionPrayer(CombatStyle.RANGE) && kq.hasProtectionPrayer(CombatStyle.MAGIC), "her first form's prayers are up")
            assertFalse(kq.protectionBlocks(CombatStyle.RANGE))
            val shot = BattleState(p, kq).also { it.style = CombatStyle.RANGE }
            assertEquals(30, p.getFormattedHit(shot, 30).toInt(), "a ranged hit lands whole (2009: \"at full damage\")")

            p.location = at.transform(0, -7, 0)
            p.skills.setStaticLevel(Skills.DEFENCE, 1)
            val handler = kq.getSwingHandler(true)
            var top = -1
            repeat(600) {
                val s = BattleState(kq, p)
                handler.swing(kq, p, s)
                for (t in s.targets ?: arrayOf(s)) top = maxOf(top, t.estimatedHit)
            }
            assertEquals(KalphiteQueenNPC.MAX_HIT, top, "31 lands and nothing passes it")
            kq.clear()
        }
    }
}
