package content.skill.thieving

import content.skill.farming.Plantable
import core.ServerConstants
import core.api.getStatLevel
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items

/**
 * What the marks whose pockets paid far more than in OSRS hold there (the wiki's page of each), on a world with
 * ServerConstants.OSRS_LOOT_ODDS: master farmers, heroes, rogues, H.A.M. members and gnomes. What the 2009 game has no
 * item for is left out: the hero's elite clue, snape grass, potato cactus and seaweed.
 */
object OsrsPickpockets {
    /** The table the mark is rolled on for the player. */
    @JvmStatic
    fun table(mark: Pickpockets, player: Player): WeightBasedTable = if (!ServerConstants.OSRS_LOOT_ODDS) mark.table else when (mark) {
        Pickpockets.MASTER_FARMER -> masterFarmer(getStatLevel(player, Skills.FARMING))
        Pickpockets.HERO -> HERO
        Pickpockets.ROGUE -> ROGUE
        Pickpockets.MALE_HAM_MEMBER, Pickpockets.FEMALE_HAM_MEMBER -> HAM
        Pickpockets.GNOME -> GNOME
        else -> mark.table
    }

    private fun one(id: Int, weight: Double) = WeightedItem(id, 1, 1, weight)
    private fun some(id: Int, min: Int, max: Int, weight: Double) = WeightedItem(id, min, max, weight)

    /** Out of 128. */
    val HERO: WeightBasedTable = WeightBasedTable.create(
        some(Items.COINS_995, 200, 300, 105.0), some(Items.DEATH_RUNE_560, 2, 2, 8.0), one(Items.JUG_OF_WINE_1993, 6.0),
        one(Items.BLOOD_RUNE_565, 5.0), one(Items.FIRE_ORB_569, 2.0), one(Items.DIAMOND_1601, 1.0), one(Items.GOLD_ORE_444, 1.0)
    )

    /** Out of 144. */
    val ROGUE: WeightBasedTable = WeightBasedTable.create(
        some(Items.COINS_995, 25, 40, 123.0), some(Items.AIR_RUNE_556, 8, 8, 9.0), one(Items.JUG_OF_WINE_1993, 6.0),
        one(Items.LOCKPICK_1523, 5.0), one(Items.IRON_DAGGERP_1219, 1.0)
    )

    /** Out of 128, and the medium clue's 1 in 150. */
    val GNOME: WeightBasedTable = WeightBasedTable.create(
        some(Items.ARROW_SHAFT_52, 2, 4, 56.0), some(Items.COINS_995, 300, 300, 30.0), one(Items.SWAMP_TOAD_2150, 24.0),
        one(Items.GOLD_ORE_444, 8.0), one(Items.EARTH_RUNE_557, 5.0), one(Items.KING_WORM_2162, 3.0), one(Items.FIRE_ORB_569, 2.0)
    ).insertMediumClue(128.0 / 149)

    /** Out of 100, and the easy clue's 1 in 50. */
    val HAM: WeightBasedTable = WeightBasedTable.create(
        one(Items.BOOTS_4310, 1.0), one(Items.HAM_CLOAK_4304, 1.0), one(Items.GLOVES_4308, 1.0), one(Items.HAM_HOOD_4302, 1.0),
        one(Items.HAM_LOGO_4306, 1.0), one(Items.HAM_ROBE_4300, 1.0), one(Items.HAM_SHIRT_4298, 1.0),
        some(Items.BRONZE_ARROW_882, 1, 13, 3.0), one(Items.BRONZE_AXE_1351, 3.0), one(Items.BRONZE_DAGGER_1205, 3.0),
        one(Items.BRONZE_PICKAXE_1265, 3.0), one(Items.IRON_AXE_1349, 3.0), one(Items.IRON_DAGGER_1203, 3.0),
        one(Items.IRON_PICKAXE_1267, 3.0), one(Items.LEATHER_BODY_1129, 3.0), some(Items.STEEL_ARROW_886, 1, 13, 2.0),
        one(Items.STEEL_AXE_1353, 2.0), one(Items.STEEL_DAGGER_1207, 2.0), one(Items.STEEL_PICKAXE_1269, 2.0),
        one(Items.BUTTONS_688, 4.0), some(Items.COINS_995, 1, 21, 17.0), some(Items.FEATHER_314, 1, 7, 3.0), one(Items.KNIFE_946, 2.0),
        one(Items.LOGS_1511, 3.0), one(Items.NEEDLE_1733, 2.0), one(Items.RAW_ANCHOVIES_321, 2.0), one(Items.RAW_CHICKEN_2138, 2.0),
        some(Items.THREAD_1734, 1, 10, 3.0), one(Items.TINDERBOX_590, 2.0), one(Items.UNCUT_OPAL_1625, 2.0), one(Items.COAL_453, 2.0),
        one(Items.COWHIDE_1739, 3.0), one(Items.DAMAGED_ARMOUR_697, 4.0), one(Items.GRIMY_GUAM_199, 12.0 / 11),
        one(Items.GRIMY_MARRENTILL_201, 6.0 / 11), one(Items.GRIMY_TARROMIN_203, 4.0 / 11), one(Items.IRON_ORE_440, 2.0),
        one(Items.RUSTY_SWORD_686, 4.0), one(Items.UNCUT_JADE_1627, 2.0)
    ).insertEasyClue(100.0 / 49)

    private val FARMERS = java.util.concurrent.ConcurrentHashMap<Int, WeightBasedTable>()

    /**
     * The master farmer's seeds: 48 in 1,000 a herb's, of which ranarr, snapdragon and torstol are a share that grows with
     * the Farming level up to 85, taken from guam's (the wiki's special seed calculator).
     */
    fun masterFarmer(farming: Int): WeightBasedTable = FARMERS.computeIfAbsent(farming.coerceIn(1, 85)) { level ->
        val special = (6 + level) / 1000.0
        val torstol = 0.048 * special * 2 / 81
        WeightBasedTable.create(
            some(Items.POTATO_SEED_5318, 1, 4, 1 / 5.65), some(Items.ONION_SEED_5319, 1, 3, 1 / 7.53),
            some(Items.CABBAGE_SEED_5324, 1, 3, 1 / 14.4), some(Items.TOMATO_SEED_5322, 1, 2, 1 / 15.7),
            some(Items.SWEETCORN_SEED_5320, 1, 2, 1 / 45.2), one(Items.STRAWBERRY_SEED_5323, 1 / 90.4),
            one(Items.WATERMELON_SEED_5321, 1 / 189.0),
            some(Items.BARLEY_SEED_5305, 1, 12, 1 / 18.0), some(Items.HAMMERSTONE_SEED_5307, 1, 9, 1 / 18.0),
            some(Items.ASGARNIAN_SEED_5308, 1, 6, 1 / 23.9), some(Items.JUTE_SEED_5306, 1, 9, 1 / 24.1),
            some(Items.YANILLIAN_SEED_5309, 1, 6, 1 / 36.1), some(Items.KRANDORIAN_SEED_5310, 1, 6, 1 / 72.2),
            some(Items.WILDBLOOD_SEED_5311, 1, 3, 1 / 142.0),
            one(Items.MARIGOLD_SEED_5096, 1 / 21.8), one(Items.NASTURTIUM_SEED_5098, 1 / 32.9), one(Items.ROSEMARY_SEED_5097, 1 / 50.9),
            one(Items.WOAD_SEED_5099, 1 / 68.9), one(Items.LIMPWURT_SEED_5100, 1 / 86.3),
            one(Items.REDBERRY_SEED_5101, 1 / 25.8), one(Items.CADAVABERRY_SEED_5102, 1 / 36.8), one(Items.DWELLBERRY_SEED_5103, 1 / 51.5),
            one(Items.JANGERBERRY_SEED_5104, 1 / 129.0), one(Items.WHITEBERRY_SEED_5105, 1 / 355.0), one(Items.POISON_IVY_SEED_5106, 1 / 937.0),
            one(Items.MUSHROOM_SPORE_5282, 1 / 492.0), one(Items.BELLADONNA_SEED_5281, 1 / 820.0), one(Items.CACTUS_SEED_5280, 1 / 1230.0),
            one(Items.GUAM_SEED_5291, 0.048 * (0.401 - special)), one(Items.MARRENTILL_SEED_5292, 1 / 95.6),
            one(Items.TARROMIN_SEED_5293, 1 / 140.0), one(Items.HARRALANDER_SEED_5294, 1 / 206.0),
            one(Items.RANARR_SEED_5295, 0.048 * special * 69 / 81), one(Items.TOADFLAX_SEED_5296, 1 / 443.0),
            one(Items.IRIT_SEED_5297, 1 / 651.0), one(Items.AVANTOE_SEED_5298, 1 / 947.0), one(Items.KWUARM_SEED_5299, 1 / 1389.0),
            one(Items.SNAPDRAGON_SEED_5300, 0.048 * special * 10 / 81), one(Items.CADANTINE_SEED_5301, 1 / 2976.0),
            one(Items.LANTADYME_SEED_5302, 1 / 4167.0), one(Items.DWARF_WEED_SEED_5303, 1 / 6944.0), one(Items.TORSTOL_SEED_5304, torstol),
            // not in OSRS, and 2011's list gave them no weights: torstol's, as in the usual table
            one(Plantable.FELLSTALK_SEED.itemID, torstol), one(Plantable.MORCHELLA_MUSHROOM_SPORE.itemID, torstol)
        )
    }
}
