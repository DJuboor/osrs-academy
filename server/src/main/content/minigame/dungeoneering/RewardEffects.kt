package content.minigame.dungeoneering

import content.minigame.dungeoneering.RewardItems as R
import core.api.EquipmentSlot
import core.api.sendMessage
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import org.rs09.consts.Items

/**
 * What the Rewards trader's worn goods do in combat and prayer (the 2011 wiki), called from the engine where each
 * applies: the reward shields' soak, the magic damage bonuses, the ring of vigour, the spirit cape, the amulet of
 * zealots, the anti-poison totem and the bone necklaces. Hits are 530's, a tenth of 2011's life points.
 */
object RewardEffects {
    private fun worn(p: Player, slot: EquipmentSlot) = p.equipment[slot.ordinal]?.id ?: -1

    /** The part of a hit over this a reward shield soaks (2011's 200 life points). */
    const val SOAK_OVER = 20

    /** [hit] on [p] after the worn reward shield's soak: 7% or 14% (by style) of the part over [SOAK_OVER]. */
    @JvmStatic fun soak(p: Player, style: CombatStyle?, hit: Int): Int {
        if (hit <= SOAK_OVER) return hit
        val pct = when (worn(p, EquipmentSlot.SHIELD)) {
            R.CHAOTIC_KITESHIELD -> when (style) { CombatStyle.MELEE -> 0.07; CombatStyle.RANGE -> 0.14; else -> 0.0 }
            R.EAGLE_EYE_KITESHIELD -> when (style) { CombatStyle.RANGE -> 0.07; CombatStyle.MAGIC -> 0.14; else -> 0.0 }
            R.FARSEER_KITESHIELD -> when (style) { CombatStyle.MAGIC -> 0.07; CombatStyle.MELEE -> 0.14; else -> 0.0 }
            else -> 0.0
        }
        return hit - ((hit - SOAK_OVER) * pct).toInt()
    }

    /**
     * The magic damage multiplier: the arcane necklaces +5/10/15%, the chaotic staff +20%, the Gravite staff +5%, a
     * Daemonheim staff's ([SlayerUniques.staff]) and OSRS's malediction ward +2% (content.boss.early), added.
     */
    @JvmStatic fun magicDamage(e: Entity?): Double {
        if (e !is Player) return 1.0
        val neck = when (worn(e, EquipmentSlot.NECK)) {
            R.ARCANE_PULSE_NECKLACE -> 0.05; R.ARCANE_BLAST_NECKLACE -> 0.10; R.ARCANE_STREAM_NECKLACE -> 0.15; else -> 0.0
        }
        val staff = when (worn(e, EquipmentSlot.WEAPON)) { R.CHAOTIC_STAFF -> 0.20; R.GRAVITE_STAFF -> 0.05; else -> SlayerUniques.staff(e) }
        val shield = if (worn(e, EquipmentSlot.SHIELD) == content.boss.early.EarlyBosses.MALEDICTION_WARD) 0.02 else 0.0
        return 1.0 + neck + staff + shield
    }

    /** A special attack's energy with the ring of vigour worn: 90% of it. */
    @JvmStatic fun specialCost(p: Player, energy: Int) = if (worn(p, EquipmentSlot.RING) == R.RING_OF_VIGOUR) energy - energy / 10 else energy

    /** A combat familiar's scroll cost with the spirit cape worn: 20% less. */
    @JvmStatic fun familiarCost(p: Player, cost: Int, combat: Boolean): Int {
        if (!combat || worn(p, EquipmentSlot.CAPE) != R.SPIRIT_CAPE) return cost
        sendMessage(p, "Your spirit cape reduces the cost of your familiar's scroll.")
        return cost * 4 / 5
    }

    /** The amulet of zealots' +5% to a prayer that boosts one stat (not Chivalry, Piety, Rigour or Augury). */
    @JvmStatic fun zealots(p: Player, type: PrayerType) = if (type.bonuses.size == 1 && worn(p, EquipmentSlot.NECK) == R.AMULET_OF_ZEALOTS) 0.05 else 0.0

    /** No poison takes while the anti-poison totem is wielded. */
    @JvmStatic fun poisonProof(p: Player) = worn(p, EquipmentSlot.SHIELD) == R.ANTI_POISON_TOTEM

    private val SMALL = setOf(Items.BONES_526, Items.BURNT_BONES_528, Items.BAT_BONES_530, 19070, 19072)
    private val BIG = setOf(Items.BIG_BONES_532, Items.BABYDRAGON_BONES_534, Items.WYVERN_BONES_6812, 19074)
    private val DRAGON = setOf(Items.DRAGON_BONES_536, Items.OURG_BONES_4834, 19076)

    /** Bones buried with a bone necklace worn: 1, 2 or 3 prayer points by the bones, as far as the necklace reaches; and
     *  the Daemonheim aura's prayer ([DaemonheimTasks.buried]). */
    @JvmStatic fun buried(p: Player, bones: Int) {
        DaemonheimTasks.buried(p, bones in DRAGON)
        if (restored(p, bones)) sendMessage(p, "Your necklace restores some of your prayer.")
    }

    /** The bone necklace's points for [amount] of [bones], buried or crushed (Collectors.collect); true if there were any. */
    @JvmStatic fun restored(p: Player, bones: Int, amount: Int = 1): Boolean {
        val tier = when (worn(p, EquipmentSlot.NECK)) {
            R.TWISTED_BIRD_SKULL_NECKLACE -> 1; R.SPLIT_DRAGONTOOTH_NECKLACE -> 2; R.DEMON_HORN_NECKLACE -> 3; else -> return false
        }
        val points = when (bones) { in SMALL -> 1; in BIG -> 2; in DRAGON -> 3; else -> return false }
        if (points > tier) return false
        p.skills.incrementPrayerPoints(points.toDouble() * amount)
        return true
    }
}
