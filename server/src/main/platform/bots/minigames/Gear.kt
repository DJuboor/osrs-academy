package platform.bots.minigames

import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.item.Defenders
import kotlin.random.Random

/**
 * Gear by tier for the minigame bots, as 2009 accounts wore it: low levels in iron to adamant, mid levels in rune and
 * dragon with a glory and a dragon dagger to spec with, high levels in members' kit (a Barrows set, or a whip or
 * godsword with bandos or a fighter torso, a dragon defender (an avernic at the very top), dragon claws to spec
 * with, dragon boots, a fury and a fire or god cape; dark bows, magic
 * shortbows and Karil's for rangers; mystic or Ahrim's with an ancient staff for mages). A bot only gets a tier its
 * levels allow ([Levels.tierFor]); ids are the 530 cache's. A spec weapon goes in the pack and its id on the player
 * ([SPEC], [MAIN]), and [MinigameBot.specials] swaps to it in a fight.
 */
object Gear {
    // tier -> (weapons, platebody, platelegs, kiteshield, full helm, boots): the metals
    private val METAL = mapOf(
        1 to Set(intArrayOf(1323, 1293), 1115, 1067, 1191, 1153, 4121),       // iron scimitar / longsword
        2 to Set(intArrayOf(1325, 1295), 1119, 1069, 1193, 1157, 4123),       // steel
        3 to Set(intArrayOf(1329, 1299), 1121, 1071, 1197, 1159, 4127),       // mithril
        4 to Set(intArrayOf(1331, 1301), 1123, 1073, 1199, 1161, 4129),       // adamant
        5 to Set(intArrayOf(1333, 1303), 1127, 1079, 1201, 1163, 4131),       // rune
    )
    class Set(val weapons: IntArray, val body: Int, val legs: Int, val shield: Int, val helm: Int, val boots: Int)

    // tier -> (bow, arrows, body, chaps)
    private val RANGED = mapOf(
        1 to intArrayOf(841, 884, 1129, 1095),     // shortbow, iron arrows, leather
        2 to intArrayOf(849, 886, 1129, 1095),     // willow shortbow, steel arrows
        3 to intArrayOf(853, 888, 1129, 1095),     // maple shortbow, mithril arrows
        4 to intArrayOf(853, 890, 1135, 1099),     // maple shortbow, adamant arrows, green d'hide
        5 to intArrayOf(861, 890, 1135, 1099),     // magic shortbow
        6 to intArrayOf(861, 892, 2503, 2497),     // magic shortbow, rune arrows, black d'hide
    )

    // members' pieces
    private const val WHIP = 4151; private const val DDS = 5698; private const val DRAGON_DAGGER = 1215; private const val DLONG = 1305
    private const val DSCIM = 4587; private const val DMACE = 1434; private const val GMAUL = 4153; private const val DCLAWS = 14484
    private const val AGS = 11694; private const val BGS = 11696; private const val SGS = 11698; private const val ZGS = 11700
    private const val DARK_BOW = 11235; private const val MSB = 861; private const val KARIL_CBOW = 4734
    private const val RUNE_DEFENDER = 8850; private const val DRAGON_DEFENDER = Defenders.DRAGON; private const val AVERNIC = Defenders.AVERNIC
    private const val DRAGON_BOOTS = 11732; private const val FURY = 6585; private const val GLORY = 1712
    private val CAPES_HIGH = intArrayOf(6570, 6570, 2412, 2413, 2414, 6568)      // fire cape, god capes, obsidian
    private val CAPES_MID = intArrayOf(6568, 1052, 1019, 2412, 2414)             // obsidian, legends, black, god capes
    private val MELEE_HELMS = intArrayOf(10828, 10828, 3751, 1149, 1163)         // neitiznot, berserker, dragon med, rune full
    /** Barrows sets: helm, weapon, body, legs */
    private val BARROWS = listOf(
        intArrayOf(4716, 4718, 4720, 4722),   // Dharok's
        intArrayOf(4753, 4755, 4757, 4759),   // Verac's
        intArrayOf(4745, 4747, 4749, 4751),   // Torag's
        intArrayOf(4724, 4726, 4728, 4730),   // Guthan's
    )
    private val TWO_HANDED = setOf(AGS, BGS, SGS, ZGS, GMAUL, DCLAWS, DARK_BOW, MSB, KARIL_CBOW, 4718, 4755, 4747, 4726, 4710, 841, 849, 853, 861)

    /** Special attack energy each spec weapon spends (530's). */
    val SPEC_COST = mapOf(DDS to 25, DRAGON_DAGGER to 25, DLONG to 25, DMACE to 25, DSCIM to 55, GMAUL to 50, DCLAWS to 50, AGS to 50, BGS to 100, SGS to 50, ZGS to 50,
        WHIP to 50, DARK_BOW to 55, MSB to 55)

    /** player attributes: the weapon a bot specs with, and the one it fights with otherwise */
    const val SPEC = "bot:spec"
    const val MAIN = "bot:main"

    val FOOD = intArrayOf(333, 379, 373, 385)        // trout, lobster, swordfish, shark: by tier
    fun foodFor(tier: Int) = FOOD[(tier / 2).coerceIn(0, FOOD.size - 1)]

    /**
     * Dresses [p] for [tier] (1..7): [mage], else ranged when [ranged], else melee; [helm] false for Castle Wars (no
     * headgear inside); [food] pieces of tier food into the pack; a mage gets [runes] to cast with ([Pvp.equipMage]) unless
     * the game hands out its own. Puts the gear straight on: the bot arrives dressed.
     */
    fun dress(p: Player, tier: Int, ranged: Boolean = false, helm: Boolean = true, food: Int = 0, mage: Boolean = false, runes: Boolean = true) {
        p.removeAttribute(SPEC) // academy: a kit without a spec weapon specced with the last one's (it outlived the episode that dressed it)
        if (tier <= 0) return
        val t = tier.coerceIn(1, 7)
        when {
            mage -> { mage(p, t, helm); if (runes) Pvp.equipMage(p) }
            ranged -> ranged(p, t, helm)
            else -> melee(p, t, helm)
        }
        p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.let { p.setAttribute(MAIN, it.id); if (it.id == MSB || it.id == DARK_BOW) p.setAttribute(SPEC, it.id) }
        if (food > 0) p.inventory.add(Item(foodFor(t), food))
    }

    private fun melee(p: Player, t: Int, helm: Boolean) {
        when {
            t <= 5 -> {
                val s = METAL.getValue(t)
                wear(p, s.weapons.random(), EquipmentContainer.SLOT_WEAPON)
                wear(p, s.body, EquipmentContainer.SLOT_CHEST)
                wear(p, s.legs, EquipmentContainer.SLOT_LEGS)
                if (Random.nextInt(3) > 0) wear(p, if (t == 5 && Random.nextInt(3) == 0) RUNE_DEFENDER else s.shield, EquipmentContainer.SLOT_SHIELD)
                if (helm) wear(p, s.helm, EquipmentContainer.SLOT_HAT)
                if (Random.nextBoolean()) wear(p, s.boots, EquipmentContainer.SLOT_FEET)
                if (Random.nextBoolean()) wear(p, 1059, EquipmentContainer.SLOT_HANDS)                    // leather gloves
                if (t >= 3) wear(p, if (t == 5 && Random.nextBoolean()) GLORY else 1725, EquipmentContainer.SLOT_AMULET) // strength
                // the dagger wants 60 Attack, which a tier-5 bot (its lower of Attack and Defence 40-59) may lack
                if (t == 5 && Random.nextInt(3) == 0 && p.skills.getStaticLevel(Skills.ATTACK) >= 60) spec(p, DRAGON_DAGGER)
            }
            t == 6 -> {
                wear(p, intArrayOf(DSCIM, DSCIM, DLONG, DMACE).random(), EquipmentContainer.SLOT_WEAPON)
                wear(p, if (Random.nextBoolean()) 1127 else 3140, EquipmentContainer.SLOT_CHEST)      // rune platebody / dragon chainbody
                wear(p, if (Random.nextBoolean()) 4087 else 1079, EquipmentContainer.SLOT_LEGS)       // dragon / rune platelegs
                wear(p, intArrayOf(DRAGON_DEFENDER, DRAGON_DEFENDER, DRAGON_DEFENDER, RUNE_DEFENDER, 1187).random(), EquipmentContainer.SLOT_SHIELD) // dragon sq shield
                if (helm) wear(p, MELEE_HELMS.random(), EquipmentContainer.SLOT_HAT)
                wear(p, if (Random.nextInt(3) == 0) DRAGON_BOOTS else intArrayOf(3105, 4131).random(), EquipmentContainer.SLOT_FEET)
                wear(p, if (Random.nextInt(4) == 0) 1731 else GLORY, EquipmentContainer.SLOT_AMULET)  // power / glory
                wear(p, CAPES_MID.random(), EquipmentContainer.SLOT_CAPE)
                wear(p, if (Random.nextBoolean()) 7460 else 7461, EquipmentContainer.SLOT_HANDS)      // rune / dragon gloves
                if (Random.nextBoolean()) wear(p, intArrayOf(6735, 6737).random(), EquipmentContainer.SLOT_RING)
                if (Random.nextInt(5) < 3) spec(p, if (Random.nextInt(4) == 0) DCLAWS else DDS)
            }
            else -> {
                if (Random.nextInt(5) < 2) {
                    // a Barrows set, with its own weapon or a whip
                    val set = BARROWS.random()
                    if (helm) wear(p, set[0], EquipmentContainer.SLOT_HAT)
                    wear(p, set[2], EquipmentContainer.SLOT_CHEST)
                    wear(p, set[3], EquipmentContainer.SLOT_LEGS)
                    if (set[1] in TWO_HANDED || Random.nextBoolean()) wear(p, set[1], EquipmentContainer.SLOT_WEAPON)
                    else { wear(p, WHIP, EquipmentContainer.SLOT_WEAPON); wear(p, topDefender(p), EquipmentContainer.SLOT_SHIELD) }
                } else {
                    val main = if (Random.nextInt(4) == 0) intArrayOf(AGS, BGS, SGS, ZGS).random() else WHIP
                    wear(p, main, EquipmentContainer.SLOT_WEAPON)
                    if (main !in TWO_HANDED) wear(p, topDefender(p), EquipmentContainer.SLOT_SHIELD)
                    wear(p, intArrayOf(11724, 10551, 10551, 1127).random(), EquipmentContainer.SLOT_CHEST) // bandos, fighter torso, rune
                    wear(p, intArrayOf(11726, 4087, 4087).random(), EquipmentContainer.SLOT_LEGS)         // tassets, dragon legs
                    if (helm) wear(p, MELEE_HELMS.random(), EquipmentContainer.SLOT_HAT)
                }
                wear(p, DRAGON_BOOTS, EquipmentContainer.SLOT_FEET)
                wear(p, if (Random.nextInt(3) > 0) FURY else GLORY, EquipmentContainer.SLOT_AMULET)
                wear(p, CAPES_HIGH.random(), EquipmentContainer.SLOT_CAPE)
                wear(p, if (Random.nextInt(3) > 0) 7462 else 7461, EquipmentContainer.SLOT_HANDS)     // barrows / dragon gloves
                wear(p, intArrayOf(6737, 6737, 6735).random(), EquipmentContainer.SLOT_RING)          // berserker, warrior
                val weapon = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id
                if (weapon !in setOf(AGS, BGS, SGS, ZGS)) spec(p, intArrayOf(DCLAWS, DCLAWS, DCLAWS, DDS, DDS, AGS, GMAUL, DLONG, BGS, SGS).random())
            }
        }
    }

    private fun ranged(p: Player, t: Int, helm: Boolean) {
        if (t <= 6) {
            val r = RANGED.getValue(t)
            wear(p, r[0], EquipmentContainer.SLOT_WEAPON)
            p.equipment.replace(Item(r[1], 150), EquipmentContainer.SLOT_ARROWS)
            wear(p, r[2], EquipmentContainer.SLOT_CHEST)
            wear(p, r[3], EquipmentContainer.SLOT_LEGS)
            if (helm) wear(p, if (t == 6 && Random.nextBoolean()) 3749 else 1169, EquipmentContainer.SLOT_HAT) // archer helm / coif
            if (t >= 5) { wear(p, GLORY, EquipmentContainer.SLOT_AMULET); wear(p, 2491, EquipmentContainer.SLOT_HANDS) }
            if (t == 6) { wear(p, 10499, EquipmentContainer.SLOT_CAPE); wear(p, 2577, EquipmentContainer.SLOT_FEET) }  // ava's, ranger boots
            if (Random.nextBoolean()) wear(p, 1063, EquipmentContainer.SLOT_HANDS)
            return
        }
        when (Random.nextInt(3)) {
            0 -> { wear(p, DARK_BOW, EquipmentContainer.SLOT_WEAPON); p.equipment.replace(Item(11212, 100), EquipmentContainer.SLOT_ARROWS) } // dragon arrows
            1 -> { wear(p, KARIL_CBOW, EquipmentContainer.SLOT_WEAPON); p.equipment.replace(Item(4740, 150), EquipmentContainer.SLOT_ARROWS) } // bolt racks
            else -> { wear(p, MSB, EquipmentContainer.SLOT_WEAPON); p.equipment.replace(Item(892, 200), EquipmentContainer.SLOT_ARROWS) }
        }
        val karil = Random.nextInt(3) == 0
        wear(p, if (karil) 4736 else 2503, EquipmentContainer.SLOT_CHEST)
        wear(p, if (karil) 4738 else 2497, EquipmentContainer.SLOT_LEGS)
        if (helm) wear(p, if (karil) 4732 else 3749, EquipmentContainer.SLOT_HAT)
        wear(p, if (Random.nextBoolean()) 7462 else 2491, EquipmentContainer.SLOT_HANDS)
        wear(p, if (Random.nextBoolean()) FURY else GLORY, EquipmentContainer.SLOT_AMULET)
        wear(p, intArrayOf(10499, 10499, 6570).random(), EquipmentContainer.SLOT_CAPE)
        wear(p, intArrayOf(2577, 11732).random(), EquipmentContainer.SLOT_FEET)
        wear(p, 6733, EquipmentContainer.SLOT_RING)                                                     // archers' ring
    }

    private fun mage(p: Player, t: Int, helm: Boolean) {
        when {
            t <= 4 -> {
                wear(p, intArrayOf(1387, 1381, 1383).random(), EquipmentContainer.SLOT_WEAPON)       // staff of fire / air / water
                if (helm) wear(p, 579, EquipmentContainer.SLOT_HAT)
                wear(p, 577, EquipmentContainer.SLOT_CHEST); wear(p, 1011, EquipmentContainer.SLOT_LEGS)
                if (t >= 3) wear(p, 1727, EquipmentContainer.SLOT_AMULET)                           // amulet of magic
            }
            t <= 6 -> {
                wear(p, intArrayOf(1393, 1401, 4675).random(), EquipmentContainer.SLOT_WEAPON)       // fire battlestaff, mystic fire staff, ancient staff
                if (helm) wear(p, 4089, EquipmentContainer.SLOT_HAT)
                wear(p, 4091, EquipmentContainer.SLOT_CHEST); wear(p, 4093, EquipmentContainer.SLOT_LEGS)
                wear(p, 4095, EquipmentContainer.SLOT_HANDS); wear(p, 4097, EquipmentContainer.SLOT_FEET)
                wear(p, GLORY, EquipmentContainer.SLOT_AMULET)
                wear(p, 6889, EquipmentContainer.SLOT_SHIELD)                                        // mage's book
                if (t == 6) wear(p, CAPES_MID.random(), EquipmentContainer.SLOT_CAPE)
            }
            else -> {
                wear(p, if (Random.nextInt(3) > 0) 4675 else 4710, EquipmentContainer.SLOT_WEAPON)   // ancient staff / Ahrim's staff
                val ahrim = Random.nextInt(3) > 0
                if (helm) wear(p, if (ahrim) 4708 else 4089, EquipmentContainer.SLOT_HAT)
                wear(p, if (ahrim) 4712 else 4091, EquipmentContainer.SLOT_CHEST)
                wear(p, if (ahrim) 4714 else 4093, EquipmentContainer.SLOT_LEGS)
                if (p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id != 4710) wear(p, 6889, EquipmentContainer.SLOT_SHIELD)
                wear(p, intArrayOf(2412, 2413, 2414, 6570).random(), EquipmentContainer.SLOT_CAPE)
                wear(p, if (Random.nextBoolean()) FURY else GLORY, EquipmentContainer.SLOT_AMULET)
                wear(p, if (Random.nextBoolean()) 7462 else 4095, EquipmentContainer.SLOT_HANDS)
                wear(p, intArrayOf(4097, 11732).random(), EquipmentContainer.SLOT_FEET)
                wear(p, 6731, EquipmentContainer.SLOT_RING)                                           // seers' ring
            }
        }
    }

    /** The top tier's defender: an avernic for the very top (attack and defence 85 or more, or one in four), else a dragon. */
    private fun topDefender(p: Player): Int {
        val lv = minOf(p.skills.getStaticLevel(Skills.ATTACK), p.skills.getStaticLevel(Skills.DEFENCE))
        return if (lv >= 85 || Random.nextInt(4) == 0) AVERNIC else DRAGON_DEFENDER
    }

    /** A spec weapon in the pack (or the bow in hand, which specs itself). */
    private fun spec(p: Player, id: Int) {
        p.inventory.add(Item(id))
        p.setAttribute(SPEC, id)
    }

    /** True for a weapon that takes both hands, so the shield comes off for it. */
    fun twoHanded(id: Int) = id in TWO_HANDED

    private fun wear(p: Player, id: Int, slot: Int) { p.equipment.replace(Item(id), slot) }
}
