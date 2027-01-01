package tests

import TestUtils
import content.item.AncientMaceSpecialHandler
import content.item.BackstabSpecialHandler
import content.item.BaneWeapons
import content.item.DescentOfDarknessSpecialHandler
import content.item.ImpaleSpecialHandler
import content.item.LiquefySpecialHandler
import content.item.PowershotSpecialHandler
import content.item.SeverSpecialHandler
import content.item.SpearWallSpecialHandler
import content.item.WarstrikeSpecialHandler
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.SwingHandlerFlag
import core.game.node.entity.combat.equipment.BoltEffect
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The weapon and armour audit's corrections: special attacks, worn and bolt effects, and the item data. */
class GearAuditTest {
    companion object { init {
        TestUtils.preTestSetup()
        for (h in listOf(WarstrikeSpecialHandler(), SeverSpecialHandler(), LiquefySpecialHandler(), BackstabSpecialHandler(), ImpaleSpecialHandler(),
            AncientMaceSpecialHandler(), SpearWallSpecialHandler(), PowershotSpecialHandler(), DescentOfDarknessSpecialHandler())) h.newInstance(null) // the test setup starts no plugins
    } }

    private val fighting = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS)

    private fun fighter(name: String, weapon: Int = -1, level: Int = 99) = TestUtils.getMockPlayer(name).also { p ->
        for (s in fighting) { p.skills.setStaticLevel(s, level); p.skills.setLevel(s, level) }
        p.skills.lifepoints = level
        p.skills.prayerPoints = level.toDouble()
        if (weapon > 0) wield(p, weapon)
    }

    private fun wield(p: Player, id: Int) {
        p.equipment.replace(Item(id), EquipmentContainer.SLOT_WEAPON)
        p.equipment.refresh()
    }

    /** One special of [p]'s weapon at [victim]: its state, the bar full before it. */
    private fun special(p: Player, victim: core.game.node.entity.Entity, style: CombatStyle = CombatStyle.MELEE): BattleState {
        p.settings.specialEnergy = 100
        p.settings.setSpecialToggled(true)
        return BattleState(p, victim).also { assertTrue(style.swingHandler.getSpecial(p.equipment[3].id)!!.swing(p, victim, it) > 0) }
    }

    private fun monster(name: String): NPC = (1 until 9000).first { NPC(it).name.equals(name, true) }.let { NPC(it) }

    @Test fun warstrikeGoesDownTheVictimsStatsInOrder() {
        fighter("gear-bgs", Items.BANDOS_GODSWORD_11696).use { p -> fighter("gear-bgs-victim").use { v ->
            var reached = false
            repeat(300) {
                v.skills.setLevel(Skills.DEFENCE, 1); v.skills.setLevel(Skills.STRENGTH, 2); v.skills.prayerPoints = 3.0
                v.skills.setLevel(Skills.ATTACK, 4); v.skills.setLevel(Skills.MAGIC, 5); v.skills.setLevel(Skills.RANGE, 99)
                var left = special(p, v).estimatedHit
                fun after(had: Int) = maxOf(0, had - left).also { left = maxOf(0, left - had) }
                val expected = listOf(1, 2, 3, 4, 5, 99).map(::after)
                assertEquals(expected, listOf(v.skills.getLevel(Skills.DEFENCE), v.skills.getLevel(Skills.STRENGTH), v.skills.prayerPoints.toInt(),
                    v.skills.getLevel(Skills.ATTACK), v.skills.getLevel(Skills.MAGIC), v.skills.getLevel(Skills.RANGE)))
                if (expected.last() < 99) reached = true
            }
            assertTrue(reached, "a hit past 15 goes through all of them")
        } }
    }

    @Test fun severKeepsProtectionPrayersOffFor8Ticks() {
        fighter("gear-sever", Items.DRAGON_SCIMITAR_4587).use { p -> fighter("gear-sever-victim").use { v ->
            for (s in listOf(Skills.DEFENCE)) v.skills.setLevel(s, 0)
            v.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            assertTrue(v.prayer.get(PrayerType.PROTECT_FROM_MELEE))
            var tries = 0
            while (v.prayer.get(PrayerType.PROTECT_FROM_MELEE) && tries++ < 200) special(p, v)
            assertFalse(v.prayer.get(PrayerType.PROTECT_FROM_MELEE), "the special turned it off")
            for (type in listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES)) {
                v.prayer.toggle(type)
                assertFalse(v.prayer.get(type), "$type")
            }
            v.prayer.toggle(PrayerType.THICK_SKIN)
            assertTrue(v.prayer.get(PrayerType.THICK_SKIN), "every other prayer still works")
            v.setAttribute("sever:no-protection", core.game.world.GameWorld.ticks)
            v.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            assertTrue(v.prayer.get(PrayerType.PROTECT_FROM_MELEE), "and it is over on its last tick")
        } }
    }

    @Test fun liquefyWorksUnderWaterAlone() {
        fighter("gear-brine", Items.BRINE_SABRE_11037).use { p -> fighter("gear-brine-victim").use { v ->
            v.skills.setLevel(Skills.DEFENCE, 0)
            p.location = Location.create(3222, 3222, 0)
            special(p, v)
            assertEquals(100, p.settings.specialEnergy, "no energy spent on land")
            assertEquals(99, p.skills.getLevel(Skills.STRENGTH))
            p.location = Location.create(2970, 9500, 1)
            var gained = false
            repeat(100) {
                for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) p.skills.setLevel(s, 99)
                v.skills.lifepoints = 99
                val hit = special(p, v).estimatedHit
                assertEquals(25, p.settings.specialEnergy)
                for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) assertEquals(minOf(99 + hit / 4, 111), p.skills.getLevel(s))
                if (hit >= 4) gained = true
            }
            assertTrue(gained)
        } }
    }

    @Test fun theBoneDaggerDrainsABoostedDefence() {
        fighter("gear-bone", 8872).use { p -> fighter("gear-bone-victim").use { v ->
            core.api.setQuestStage(p, content.data.Quests.DEATH_TO_THE_DORGESHUUN, 100) // Zanik teaches it
            var drained = false
            repeat(100) {
                v.skills.setLevel(Skills.DEFENCE, 118)
                v.skills.lifepoints = 99
                val hit = special(p, v).estimatedHit
                assertEquals(118 - hit, v.skills.getLevel(Skills.DEFENCE))
                if (hit > 0) drained = true
            }
            assertTrue(drained)
        } }
    }

    @Test fun theRuneClawsSpecialIsTheOneThatSlowsTheNextAttack() {
        assertTrue(CombatStyle.MELEE.swingHandler.getSpecial(3101) is ImpaleSpecialHandler)
        fighter("gear-claws", 3101).use { p ->
            val npc = NPC.create(1, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                npc.skills.setStaticLevel(Skills.HITPOINTS, 5000)
                fun wait(bar: Boolean): Int {
                    npc.skills.lifepoints = 5000
                    p.settings.specialEnergy = 100
                    if (p.settings.isSpecialToggled != bar) p.settings.toggleSpecialBar()
                    p.properties.combatPulse.setNextAttack(-1)
                    p.properties.combatPulse.setVictim(npc)
                    p.properties.combatPulse.pulse()
                    return p.properties.combatPulse.getNextAttack() - core.game.world.GameWorld.ticks
                }
                assertEquals(4 to 5, wait(false) to wait(true))
            } finally { npc.clear() }
        }
    }

    @Test fun theAncientMaceLiftsPrayerAboveItsLevelByOneHit() {
        fighter("gear-mace", Items.ANCIENT_MACE_11061).use { p -> fighter("gear-mace-victim").use { v ->
            v.skills.setLevel(Skills.DEFENCE, 0)
            var above = false
            repeat(100) {
                p.skills.prayerPoints = 95.0
                v.skills.prayerPoints = 99.0
                v.skills.lifepoints = 99
                val hit = special(p, v).estimatedHit
                assertEquals(95.0 + hit, p.skills.prayerPoints)
                if (hit > 4) above = true
                p.skills.prayerPoints = 150.0
                special(p, v)
                assertEquals(150.0, p.skills.prayerPoints, "one already higher is left as it is")
            }
            assertTrue(above)
        } }
    }

    @Test fun spearWallTurnsMeleeAsideFor8Ticks() {
        fighter("gear-spear", 13905).use { p -> fighter("gear-spear-foe").use { v ->
            assertFalse(SpearWallSpecialHandler.turnsAside(p, CombatStyle.MELEE))
            special(p, v)
            assertTrue(SpearWallSpecialHandler.turnsAside(p, CombatStyle.MELEE))
            for (style in listOf(CombatStyle.RANGE, CombatStyle.MAGIC)) assertFalse(SpearWallSpecialHandler.turnsAside(p, style))
            p.setAttribute("spear-wall:immune", core.game.world.GameWorld.ticks)
            assertFalse(SpearWallSpecialHandler.turnsAside(p, CombatStyle.MELEE))
        } }
    }

    @Test fun powershotLeavesPrayerOut() {
        fighter("gear-longbow", 859).use { p ->
            val shot = CombatStyle.RANGE.swingHandler.getSpecial(859)!!
            val before = shot.calculateHit(p, p, 1.0)
            p.prayer.toggle(PrayerType.EAGLE_EYE)
            assertTrue(p.prayer.get(PrayerType.EAGLE_EYE))
            assertEquals(before, shot.calculateHit(p, p, 1.0))
            assertTrue(CombatStyle.RANGE.swingHandler.calculateHit(p, p, 1.0) > before)
        }
    }

    @Test fun boltsAddAShareOfTheRangedLevel() {
        fighter("gear-bolts", Items.RUNE_CROSSBOW_9185).use { p ->
            fun lands(effect: BoltEffect, victim: core.game.node.entity.Entity, hit: Int) = BattleState(p, victim).also { it.estimatedHit = hit; effect.impact(it) }.estimatedHit
            val man = NPC(1)
            for (hit in listOf(0, 29, 45)) {
                assertEquals(hit + 9, lands(BoltEffect.OPAL, man, hit))
                assertEquals(hit + 4, lands(BoltEffect.PEARL, man, hit))
                assertEquals(hit + 6, lands(BoltEffect.PEARL, monster("Fire giant"), hit))
                assertEquals(hit + 19, lands(BoltEffect.DRAGON, man, hit))
            }
            p.skills.setLevel(Skills.RANGE, 112)
            assertEquals(listOf(11, 5, 22), listOf(BoltEffect.OPAL, BoltEffect.PEARL, BoltEffect.DRAGON).map { lands(it, man, 0) }, "a boosted level counts")
        }
    }

    @Test fun silverlightAndDarklightBiteDemons() {
        val demon = monster("Lesser demon")
        val man = NPC(1)
        fighter("gear-silver").use { p ->
            val melee = CombatStyle.MELEE.swingHandler
            for (id in listOf(Items.SILVERLIGHT_2402, Items.SILVERLIGHT_6745, Items.DARKLIGHT_6746)) {
                wield(p, id)
                assertEquals((melee.calculateHit(p, man, 1.0) * 1.6).toInt(), melee.calculateHit(p, demon, 1.0), "$id")
                p.properties.combatPulse.setVictim(man)
                val plain = melee.calculateAccuracy(p)
                p.properties.combatPulse.setVictim(demon)
                assertEquals((plain * 1.6).toInt(), melee.calculateAccuracy(p), "$id")
            }
            wield(p, Items.ABYSSAL_WHIP_4151)
            assertEquals(melee.calculateHit(p, man, 1.0), melee.calculateHit(p, demon, 1.0), "no other weapon does")
        }
    }

    @Test fun theGadderhammerBreaksShades() {
        val shade = monster("Loar Shade")
        fighter("gear-gadder", Items.GADDERHAMMER_7668).use { p ->
            val hits = List(2000) { BaneWeapons.gadderhammer(p, shade, 20) }
            assertEquals(setOf(25, 40), hits.toSet())
            assertTrue(hits.count { it == 40 } in 50..160, "about one in twenty: ${hits.count { it == 40 }}")
            assertEquals(20, BaneWeapons.gadderhammer(p, NPC(1), 20))
            wield(p, Items.ABYSSAL_WHIP_4151)
            assertEquals(20, BaneWeapons.gadderhammer(p, shade, 20))
        }
    }

    @Test fun dharoksScalesWithTheHitpointsLevel() {
        fun most(level: Int, hp: Int, set: Boolean): Int = fighter("gear-dharok-$level-$hp-$set").use { p ->
            p.skills.setStaticLevel(Skills.HITPOINTS, level)
            p.skills.lifepoints = hp
            p.properties.armourSet = if (set) core.game.node.entity.combat.equipment.ArmourSet.DHAROK else null
            p.properties.bonuses[11] = 105
            CombatStyle.MELEE.swingHandler.calculateHit(p, NPC(1), 1.0)
        }
        for ((level, extra) in listOf(70 to 1 + 0.69 * 0.70, 99 to 1 + 0.98 * 0.99)) {
            val plain = most(level, 1, false)
            assertEquals(plain * extra, most(level, 1, true).toDouble(), 1.5, "level $level")
        }
    }

    private fun def(id: Int) = ItemDefinition.forId(id)
    private fun bonuses(id: Int) = def(id).getConfiguration<IntArray>(ItemConfigParser.BONUS)!!
    private fun speed(id: Int) = def(id).getConfiguration(ItemConfigParser.ATTACK_SPEED, -1)
    private fun levels(id: Int) = def(id).getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS)
    private fun named(name: String) = (0 until 16000).filter { def(it).name == name && def(it).getConfiguration<Any>(ItemConfigParser.EQUIP_SLOT) != null }

    @Test fun eachAsksItsOwnLevels() {
        for ((id, asked) in mapOf(4158 to mapOf(Skills.ATTACK to 50, Skills.SLAYER to 55), 11061 to mapOf(Skills.ATTACK to 15, Skills.PRAYER to 25),
            8901 to mapOf(Skills.DEFENCE to 10, Skills.STRENGTH to 20), 8921 to mapOf(Skills.DEFENCE to 10, Skills.STRENGTH to 20),
            1357 to mapOf(Skills.ATTACK to 30), 1359 to mapOf(Skills.ATTACK to 40), 13280 to mapOf(Skills.SLAYER to 55, Skills.RANGE to 61),
            7051 to mapOf(Skills.SLAYER to 33))) assertEquals(asked, levels(id), "${def(id).name} ($id)")
    }

    @Test fun eachSwingsAtItsOwnSpeed() {
        for ((id, ticks) in mapOf(1359 to 5, 6739 to 5, 6603 to 5, 747 to 4, 10129 to 4, 12570 to 5, 10029 to 7)) assertEquals(ticks, speed(id), "${def(id).name} ($id)")
        for ((id, ticks) in mapOf(5666 to 3, 14121 to 6)) assertEquals(ticks, RangeWeapon.get(id).attackSpeed, "${def(id).name} ($id)")
        for (id in named("Silver sickle")) assertEquals(5, speed(id), "$id")
    }

    @Test fun veracsFlailAndAhrimsStaffTakeBothHands() {
        for (id in listOf(4755, 4710) + (4982..4986) + (4862..4866)) assertTrue(def(id).getConfiguration(ItemConfigParser.TWO_HANDED, false), "${def(id).name} ($id)")
    }

    @Test fun theBonusesAreJagexs() {
        val zaryte = bonuses(16013)
        assertEquals(listOf(-8, -8, -8, 0), zaryte.take(4))
        assertEquals(5 to 2, zaryte[8] to zaryte[14])
        for (id in listOf(15709, 15724, 15726)) assertEquals(5, bonuses(id)[11], "${def(id).name} ($id)")
        assertEquals(listOf(15, 14, 16, 6, 0), bonuses(16009).slice(5..9))
        assertEquals(listOf(47, 36, 56, 31), bonuses(16010).slice(5..8))
        assertEquals(listOf(31, 28, 34, 22), bonuses(16011).slice(5..8))
        assertEquals(6 to 12, bonuses(732).let { it[4] to it[14] })
        for (id in named("Slayer helmet")) assertEquals(0, bonuses(id)[8], "$id")
    }

    @Test fun noOtherHandlerIgnoresPrayer() = // Powershot's flag is its own: the ranged handler everyone shares keeps prayer
        assertFalse((CombatStyle.RANGE.swingHandler as CombatSwingHandler).flags.contains(SwingHandlerFlag.IGNORE_PRAYER_BOOSTS_DAMAGE))
}
