package tests

import MockPlayer
import TestUtils
import content.boss.zulrah.ZulrahWeapons
import content.minigame.inferno.Inferno
import content.minigame.inferno.Jal
import content.minigame.inferno.JalAttack
import content.quest.kingsransom.KnightWaves
import core.api.setAttribute
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * The Inferno is as hard here as in OSRS: each monster's chance to be hit by, and to hit, a player in this world's kits
 * is OSRS's chance for the same kits in OSRS's gear (the Inferno README's method and table). The targets are OSRS's
 * formulas (its wiki's Damage per second/Ranged, /Melee and /Magic, and Defence's 70% Magic, 30% Defence for magic
 * defence) on its wiki's monster infoboxes and item bonuses, fetched 2026-12-05; this world's chances are the engine's own
 * rolls, so a formula or a stat change shows here.
 */
class InfernoHitChanceTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A kit: this world's gear, the style it is used in, its prayer and boosted levels (99s, potions as at the Inferno). */
    private class Kit(val gear: List<Int>, val style: WeaponInterface.AttackStyle, val prayer: PrayerType, val handler: CombatSwingHandler)

    /**
     * OSRS's counterparts, from its wiki's "Inferno/Strategies" first-cape gear: ZCB = zaryte crossbow, ruby dragon bolts
     * (e), Masori (f), necklace of anguish, Ava's assembler, zaryte vambraces, pegasian boots, ring of suffering (ri), elysian;
     * blowpipe = the same with a toxic blowpipe (dragon darts) on rapid; melee = abyssal tentacle, Neitiznot faceguard,
     * amulet of torture, infernal cape, Bandos chestplate and tassets, ferocious gloves, primordial boots, berserker ring
     * (i), avernic defender; magic = trident of the swamp, Ancestral, occult, imbued Saradomin cape, tormented bracelet,
     * eternal boots, magus ring, arcane spirit shield.
     */
    private val ZCB = Kit(listOf(16012, 16038, 13876, 13870, 13873, 6585, 10499, 16013, 2577, 6733, 13742),
        WeaponInterface.AttackStyle(WeaponInterface.STYLE_LONG_RANGE, WeaponInterface.BONUS_RANGE), PrayerType.RIGOR, CombatStyle.RANGE.swingHandler)
    private val BLOWPIPE = Kit(listOf(15703, 13876, 13870, 13873, 6585, 10499, 16013, 2577, 6733),
        WeaponInterface.AttackStyle(WeaponInterface.STYLE_RAPID, WeaponInterface.BONUS_RANGE), PrayerType.RIGOR, ZulrahWeapons.Blowpipe)
    private val MELEE = Kit(listOf(4151, 10828, 6585, 16600, 11724, 11726, 7462, 11732, 6737, 14670),
        WeaponInterface.AttackStyle(WeaponInterface.STYLE_ACCURATE, WeaponInterface.BONUS_SLASH), PrayerType.PIETY, CombatStyle.MELEE.swingHandler)
    private val MAGIC = Kit(listOf(15705, 16009, 16010, 16011, 6585, 2412, 7462, 6920, 6731, 13738),
        WeaponInterface.AttackStyle(WeaponInterface.STYLE_DEFENSIVE, WeaponInterface.BONUS_MAGIC), PrayerType.AUGURY, ZulrahWeapons.Trident)

    /** OSRS's chances (%) to hit [id] with each kit, and its attacks' chances to hit the ZCB kit. */
    private class Row(val id: Int, val zcb: Double, val blowpipe: Double, val melee: Double, val magic: Double, val hits: Map<CombatStyle, Double>)

    private val OSRS = listOf(
        Row(Inferno.NIB, 98.8, 98.4, 98.4, 98.3, mapOf(CombatStyle.MELEE to 0.8)),
        Row(Inferno.MEJRAH, 92.0, 89.3, 91.0, 91.0, mapOf(CombatStyle.RANGE to 16.3)),
        Row(Inferno.AK, 89.5, 85.8, 86.2, 76.1, mapOf(CombatStyle.MELEE to 13.5, CombatStyle.MAGIC to 31.9, CombatStyle.RANGE to 24.7)),
        Row(Inferno.AK_MEJ, 92.4, 89.8, 90.0, 81.7, mapOf(CombatStyle.MAGIC to 19.9)),
        Row(Inferno.AK_XIL, 89.5, 85.8, 90.0, 99.0, mapOf(CombatStyle.RANGE to 15.4)),
        Row(Inferno.AK_KET, 92.4, 89.8, 86.2, 99.0, mapOf(CombatStyle.MELEE to 10.3)),
        Row(Inferno.IMKOT, 83.2, 77.4, 75.1, 80.7, mapOf(CombatStyle.MELEE to 19.4)),
        Row(Inferno.XIL, 95.0, 93.2, 93.4, 89.9, mapOf(CombatStyle.MELEE to 11.9, CombatStyle.RANGE to 36.2)),
        Row(Inferno.ZEK, 80.4, 73.5, 74.3, 68.5, mapOf(CombatStyle.MAGIC to 67.6, CombatStyle.MELEE to 32.7)),
        Row(Inferno.JAD, 64.3, 51.9, 53.2, 47.3, mapOf(CombatStyle.MAGIC to 83.0, CombatStyle.RANGE to 87.4, CombatStyle.MELEE to 61.8)),
        Row(Inferno.HURKOT, 75.9, 67.5, 89.6, 50.9, mapOf(CombatStyle.MELEE to 13.9)),
        Row(Inferno.ZUK, 49.7, 36.9, 74.3, 23.9, mapOf()),
        Row(Inferno.MEJJAK, 92.0, 89.3, 89.6, 99.0, mapOf()),
    )
    /** Zuk's set and Jad are the waves' own. */
    private val SAME = mapOf(Inferno.ZUK_XIL to Inferno.XIL, Inferno.ZUK_ZEK to Inferno.ZEK, Inferno.ZUK_JAD to Inferno.JAD, Inferno.ZUK_HURKOT to Inferno.HURKOT)

    private fun wear(p: MockPlayer, kit: Kit) {
        for (id in kit.gear) p.equipment.replace(Item(id, if (id == 16038) 100 else 1), ItemDefinition.forId(id).getConfiguration(ItemConfigParser.EQUIP_SLOT, -1))
        EquipmentContainer.updateBonuses(p)
        p.properties.attackStyle = kit.style
        for (pr in PrayerType.values()) if (p.prayer.get(pr)) p.prayer.toggle(pr)
        p.prayer.toggle(kit.prayer)
        Assertions.assertTrue(p.prayer.get(kit.prayer), "${kit.prayer} on")
    }

    private fun player(): MockPlayer {
        val p = TestUtils.getMockPlayer("hitchance")
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS)) p.skills.setStaticLevel(s, 99)
        p.skills.setLevel(Skills.ATTACK, 118) // a super combat
        p.skills.setLevel(Skills.STRENGTH, 118)
        p.skills.setLevel(Skills.RANGE, 112) // a ranging potion
        p.skills.prayerPoints = 99.0
        setAttribute(p, "/save:prayer:rigor", true)
        setAttribute(p, "/save:prayer:augury", true)
        setAttribute(p, KnightWaves.ATTR_DONE, true) // Piety
        return p
    }

    private fun near(want: Double, got: Double, what: String) =
        Assertions.assertEquals(want, got * 100, 2.0, "$what: OSRS $want%, here ${"%.1f".format(got * 100)}%")

    @Test fun eachMonsterIsHitAsOftenAsInOsrs() {
        player().use { p ->
            for (row in OSRS) for (id in listOf(row.id) + SAME.filterValues { it == row.id }.keys) {
                val n = NPC.create(id, Location.create(3200, 3200, 0)).also { it.init() }
                for ((kit, want) in listOf(ZCB to row.zcb, BLOWPIPE to row.blowpipe, MELEE to row.melee, MAGIC to row.magic)) {
                    wear(p, kit)
                    near(want, kit.handler.hitChance(p, n), "${n.name} ($id) by ${kit.prayer}/${kit.gear[0]}")
                }
                n.clear()
            }
        }
    }

    @Test fun eachMonsterHitsAsOftenAsInOsrs() {
        player().use { p ->
            wear(p, ZCB)
            for (row in OSRS) for (id in listOf(row.id) + SAME.filterValues { it == row.id }.keys) {
                val n = NPC.create(id, Location.create(3200, 3200, 0)).also { it.init() }
                for ((style, want) in row.hits) {
                    Jal.swing(n).aim(n, JalAttack(style, 0, 0))
                    near(want, style.swingHandler.hitChance(n, p), "${n.name} ($id) ${style.name}")
                }
                n.clear()
            }
        }
    }
}
