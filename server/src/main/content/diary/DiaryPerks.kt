package content.diary

import core.api.addItemOrDrop
import core.api.inBorders
import core.api.inEquipment
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items

/** The 2009 diary reward items' effects that live in shared skill and shop code, each a small rule here. */
object DiaryPerks {
    /** Karamja: the main island, its small islands and the TzHaar city under the volcano. */
    private val KARAMJA = arrayOf(ZoneBorders(2740, 2880, 2990, 3240), ZoneBorders(2368, 5056, 2560, 5183))
    private val VARROCK = ZoneBorders(3170, 3370, 3290, 3510)
    private val PORT_SARIM_PATCHES = ZoneBorders(3046, 3298, 3064, 3315)
    private val ELEMENTAL_RUNES = intArrayOf(Items.AIR_RUNE_556, Items.WATER_RUNE_555, Items.EARTH_RUNE_557, Items.FIRE_RUNE_554)

    /**
     * A shop's price for [player]: Karamja gloves worn on Karamja, or Varrock armour worn in Varrock, take 2009's 13.33%
     * off what the shop charges and add as much to what it pays.
     */
    @JvmStatic fun shopPrice(player: Player, price: Int, buying: Boolean): Int = if (shopPerk(player)) shopPrice(price, buying) else price

    /** Whether [player] has the shop perk where they stand. */
    @JvmStatic fun shopPerk(player: Player): Boolean =
        (player.achievementDiaryManager.karamjaGlove >= 0 && KARAMJA.any { inBorders(player, it) }) ||
            (player.achievementDiaryManager.armour >= 0 && inBorders(player, VARROCK))

    /** A shop's price with the diary perk applied: 13.33% off a buy, 13.33% onto a sale. */
    @JvmStatic fun shopPrice(price: Int, buying: Boolean): Int {
        if (price <= 1) return price
        return if (buying) Math.max(1, Math.round(price * 0.8667).toInt()) else Math.round(price * 1.1333).toInt()
    }

    /** Varrock armour 2 and 3: a chance of smithing the item slightly faster. */
    @JvmStatic fun smithingFaster(player: Player): Boolean {
        if (player.achievementDiaryManager.armour < 1 || RandomFunction.random(10) != 0) return false
        sendMessage(player, "The Varrock armour allows you to smith the item slightly faster.")
        return true
    }

    /** Explorer's ring 2 and 3, worn: a 10% chance per essence of an extra air, water, earth or fire rune. */
    @JvmStatic fun explorerRunes(player: Player, rune: Int, essence: Int): Int {
        if (rune !in ELEMENTAL_RUNES) return 0
        if (!inEquipment(player, Items.EXPLORERS_RING_2_13561) && !inEquipment(player, Items.EXPLORERS_RING_3_13562)) return 0
        return (0 until essence).count { RandomFunction.random(10) == 0 }
    }

    /** The Seers' headband, worn with the easy tier claimed: a chance of an extra set of the arrows just made. */
    @JvmStatic fun seersArrows(player: Player, arrow: Int, made: Int) {
        if (!inEquipment(player, Items.SEERS_HEADBAND_14631) || !player.achievementDiaryManager.getDiary(DiaryType.SEERS_VILLAGE).isLevelRewarded(0)) return
        if (RandomFunction.random(10) != 0) return
        addItemOrDrop(player, arrow, made)
        sendMessage(player, "Your headband helps you make extra arrows.")
    }

    /** Falador shield 2 and 3, worn: 10% more Farming XP at the patches north of Port Sarim. */
    @JvmStatic fun faladorFarming(player: Player): Double =
        if ((inEquipment(player, Items.FALADOR_SHIELD_2_14578) || inEquipment(player, Items.FALADOR_SHIELD_3_14579)) && inBorders(player, PORT_SARIM_PATCHES)) 1.1 else 1.0
}
