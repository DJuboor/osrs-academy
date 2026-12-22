package content

import TestUtils
import content.item.ChinchompaSwingHandler
import core.api.EquipmentSlot
import core.game.container.impl.EquipmentContainer.updateBonuses
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.MagicSwingHandler
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.combat.SwingHandlerFlag
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

class CombatTests {
    init {
        TestUtils.preTestSetup()
    }

    @Test
    fun swingHandlersFlaggedAsIgnoreStatsShouldNotInfluenceDamage() {
        val testRangeHandler = RangeSwingHandler(SwingHandlerFlag.IGNORE_STAT_BOOSTS_DAMAGE)
        val testMeleeHandler = MeleeSwingHandler(SwingHandlerFlag.IGNORE_STAT_BOOSTS_DAMAGE)

        TestUtils.getMockPlayer("ignorestatdamage").use { p ->
            p.skills.setLevel(Skills.RANGE, 99)
            val baselineRanged = testRangeHandler.calculateHit(p, p, 1.0)
            p.properties.bonuses[14] = 250
            Assertions.assertEquals(baselineRanged, testRangeHandler.calculateHit(p, p, 1.0))

            p.skills.setLevel(Skills.STRENGTH, 99)
            val baselineMelee = testMeleeHandler.calculateHit(p, p, 1.0)
            p.properties.bonuses[11] = 250
            Assertions.assertEquals(baselineMelee, testMeleeHandler.calculateHit(p, p, 1.0))
        }
    }

    @Test
    fun swingHandlersFlaggedAsIgnoreStatsShouldNotInfluenceAccuracy() {
        val testRangeHandler = RangeSwingHandler(SwingHandlerFlag.IGNORE_STAT_BOOSTS_ACCURACY)
        val testMeleeHandler = MeleeSwingHandler(SwingHandlerFlag.IGNORE_STAT_BOOSTS_ACCURACY)
        val testMagicHandler = MagicSwingHandler(SwingHandlerFlag.IGNORE_STAT_BOOSTS_ACCURACY)

        TestUtils.getMockPlayer("ignorestataccuracy").use { p ->
            p.properties.attackStyle = WeaponInterface.AttackStyle(0, WeaponInterface.BONUS_RANGE)
            p.skills.setLevel(Skills.RANGE, 99)
            val baselineRanged = testRangeHandler.calculateAccuracy(p)
            p.properties.bonuses[WeaponInterface.BONUS_RANGE] = 250
            Assertions.assertEquals(baselineRanged, testRangeHandler.calculateAccuracy(p))

            p.properties.attackStyle = WeaponInterface.AttackStyle(0, WeaponInterface.BONUS_STAB)
            p.skills.setLevel(Skills.STRENGTH, 99)
            val baselineMelee = testMeleeHandler.calculateAccuracy(p)
            p.properties.bonuses[WeaponInterface.BONUS_STAB] = 250
            Assertions.assertEquals(baselineMelee, testMeleeHandler.calculateAccuracy(p))

            p.properties.attackStyle = WeaponInterface.AttackStyle(0, WeaponInterface.BONUS_MAGIC)
            p.skills.setLevel(Skills.MAGIC, 99)
            val baselineMagic = testMagicHandler.calculateAccuracy(p)
            p.properties.bonuses[WeaponInterface.BONUS_MAGIC] = 250
            Assertions.assertEquals(baselineMagic, testMagicHandler.calculateAccuracy(p))
        }
    }

    @Test
    fun swingHandlersFlaggedAsIgnorePrayerShouldNotInfluenceDamage() {
        val testRangeHandler = RangeSwingHandler(SwingHandlerFlag.IGNORE_PRAYER_BOOSTS_DAMAGE)
        val testMeleeHandler = MeleeSwingHandler(SwingHandlerFlag.IGNORE_PRAYER_BOOSTS_DAMAGE)

        TestUtils.getMockPlayer("ignoreprayerdamage").use { p ->
            p.skills.setStaticLevel(Skills.PRAYER, 99)
            p.skills.prayerPoints = 1000.0

            p.skills.setLevel(Skills.RANGE, 99)
            val baselineRanged = testRangeHandler.calculateHit(p, p, 1.0)
            p.prayer.toggle(PrayerType.EAGLE_EYE)
            Assertions.assertEquals(baselineRanged, testRangeHandler.calculateHit(p, p, 1.0))
            p.prayer.toggle(PrayerType.EAGLE_EYE)

            p.skills.setLevel(Skills.STRENGTH, 99)
            val baselineMelee = testMeleeHandler.calculateHit(p, p, 1.0)
            p.prayer.toggle(PrayerType.SUPERHUMAN_STRENGTH)
            Assertions.assertEquals(baselineMelee, testMeleeHandler.calculateHit(p, p, 1.0))
            p.prayer.toggle(PrayerType.SUPERHUMAN_STRENGTH)
        }
    }

    @Test
    fun swingHandlersFlaggedAsIgnorePrayerShouldNotInfluenceAccuracy() {
        val testRangeHandler = RangeSwingHandler(SwingHandlerFlag.IGNORE_PRAYER_BOOSTS_ACCURACY)
        val testMeleeHandler = MeleeSwingHandler(SwingHandlerFlag.IGNORE_PRAYER_BOOSTS_ACCURACY)
        val testMagicHandler = MagicSwingHandler(SwingHandlerFlag.IGNORE_PRAYER_BOOSTS_ACCURACY)

        TestUtils.getMockPlayer("ignoreprayeraccuracy").use { p ->
            p.skills.setStaticLevel(Skills.PRAYER, 99)
            p.skills.prayerPoints = 1000.0

            p.skills.setLevel(Skills.RANGE, 99)
            val baselineRanged = testRangeHandler.calculateAccuracy(p)
            p.prayer.toggle(PrayerType.EAGLE_EYE)
            Assertions.assertEquals(baselineRanged, testRangeHandler.calculateAccuracy(p))
            p.prayer.toggle(PrayerType.EAGLE_EYE)

            p.skills.setLevel(Skills.ATTACK, 99)
            val baselineMelee = testMeleeHandler.calculateAccuracy(p)
            p.prayer.toggle(PrayerType.INCREDIBLE_REFLEXES)
            Assertions.assertEquals(baselineMelee, testMeleeHandler.calculateAccuracy(p))
            p.prayer.toggle(PrayerType.INCREDIBLE_REFLEXES)

            p.skills.setLevel(Skills.MAGIC, 99)
            val baselineMagic = testMagicHandler.calculateAccuracy(p)
            p.prayer.toggle(PrayerType.MYSTIC_MIGHT)
            Assertions.assertEquals(baselineMagic, testMagicHandler.calculateAccuracy(p))
            p.prayer.toggle(PrayerType.MYSTIC_MIGHT)
        }
    }

    @Test fun chinchompaSwingHandlerIgnoresAmmoSlotForDamage() {
        val handler = ChinchompaSwingHandler()

        TestUtils.getMockPlayer("chinchompaStatTest").use { p ->
            p.skills.staticLevels[Skills.RANGE] = 99
            p.skills.dynamicLevels[Skills.RANGE] = 99
            p.equipment.replace(Item(Items.CHINCHOMPA_10033), EquipmentSlot.WEAPON.ordinal)
            updateBonuses(p)
            val damageBaseline = handler.calculateHit(p, p, 1.0)
            p.equipment.replace(Item(Items.DRAGON_ARROW_11212), EquipmentSlot.AMMO.ordinal)
            updateBonuses(p)
            Assertions.assertEquals(damageBaseline, handler.calculateHit(p, p, 1.0))
        }
    }

    /** The shared roll (CombatSwingHandler.rollHit): a multi-attack NPC's set max hit lands and is never passed; a magic
     *  handler's own calculateHit, one above its max, keeps its exclusive roll. */
    @Test fun aMultiAttackNpcsMaxHitLandsAndMagicKeepsItsOwnMax() {
        TestUtils.getMockPlayer("maxhit-roll").use { p ->
            p.location = core.game.world.map.Location(3101, 3500, 0)
            p.skills.setStaticLevel(Skills.DEFENCE, 1)
            val npc = core.game.node.entity.npc.NPC.create(100, core.game.world.map.Location(3100, 3500, 0)).also { it.isRespawn = false; it.init() }
            fun most(attack: core.game.node.entity.combat.equipment.SwitchAttack): Pair<Int, Int> {
                val handler = core.game.node.entity.combat.MultiSwingHandler(attack)
                var top = -1; var max = -1
                repeat(600) {
                    val s = core.game.node.entity.combat.BattleState(npc, p)
                    handler.swing(npc, p, s)
                    top = maxOf(top, s.estimatedHit); max = maxOf(max, s.maximumHit)
                }
                return top to max
            }
            val melee = core.game.node.entity.combat.equipment.SwitchAttack(core.game.node.entity.combat.CombatStyle.MELEE.swingHandler, null).setMaximumHit(3)
            Assertions.assertEquals(3 to 3, most(melee), "a set max of 3 lands, never 4")
            val (top, calc) = most(core.game.node.entity.combat.equipment.SwitchAttack(core.game.node.entity.combat.CombatStyle.MAGIC.swingHandler, null))
            Assertions.assertEquals(calc - 1, top, "magic's calculateHit is one above what it can hit")
            npc.clear()
        }
    }

    /** Nobody attacks from its victim's own tile, whichever of the two logged in first and in any style. */
    @Test fun nobodyAttacksAPlayerFromItsOwnTile() {
        TestUtils.getMockPlayer("tile-one").use { a -> TestUtils.getMockPlayer("tile-two").use { b ->
            val at = core.game.world.map.Location(3101, 3500, 0)
            a.location = at; b.location = at
            a.properties.combatPulse.setVictim(b); b.properties.combatPulse.setVictim(a)
            for (style in core.game.node.entity.combat.CombatStyle.values()) for ((me, them) in listOf(a to b, b to a))
                Assertions.assertEquals(core.game.node.entity.combat.InteractionType.NO_INTERACT, style.swingHandler.isAttackable(me, them), "$style on one tile")
            b.location = at.transform(1, 0, 0)
            Assertions.assertEquals(core.game.node.entity.combat.InteractionType.STILL_INTERACT, MeleeSwingHandler().isAttackable(a, b), "beside it")
        } }
    }
}
