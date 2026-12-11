package content.data

import core.game.node.item.Item

/**
 * Represents the repair item type.
 * @author Vexia
 * @author Damighty - Kotlin conversion
 */
enum class RepairItem(
    val item: Item,
    val product: Item,
    val cost: Int
) {
    BRONZE_HATCHET(Item(494, 1), Item(1351, 1), 0),
    BRONZE_PICKAXE(Item(468, 1), Item(1265, 1), 0),
    IRON_HATCHET(Item(496, 1), Item(1349, 1), 0),
    IRON_PICKAXE(Item(470, 1), Item(1267, 1), 0),
    STEEL_HATCHET(Item(498, 1), Item(1353, 1), 0),
    STEEL_PICKAXE(Item(472, 1), Item(1269, 1), 14),
    BLACK_HATCHET(Item(500, 1), Item(1361, 1), 10),
    MITHRIL_HATCHET(Item(502, 1), Item(1355, 1), 18),
    MITHRIL_PICKAXE(Item(474, 1), Item(1273, 1), 43),
    ADAMANT_HATCHET(Item(504, 1), Item(1357, 1), 43),
    ADAMANT_PICKAXE(Item(476, 1), Item(1271, 1), 107),
    RUNE_HATCHET(Item(506, 1), Item(1359, 1), 427),
    RUNE_PICKAXE(Item(478, 1), Item(1275, 1), 1100),
    DRAGON_HATCHET(Item(6741, 1), Item(6739, 1), 1800),
    // academy: the tier-90 rewards (content.item.tier90.Tier90), broken 17 ids on
    DRYGORE_RAPIER(Item(16317, 1), Item(16300, 1), 300000),
    DRYGORE_LONGSWORD(Item(16318, 1), Item(16301, 1), 300000),
    DRYGORE_MACE(Item(16319, 1), Item(16302, 1), 300000),
    OFF_HAND_DRYGORE_RAPIER(Item(16320, 1), Item(16303, 1), 150000),
    OFF_HAND_DRYGORE_LONGSWORD(Item(16321, 1), Item(16304, 1), 150000),
    OFF_HAND_DRYGORE_MACE(Item(16322, 1), Item(16305, 1), 150000),
    MALEVOLENT_KITESHIELD(Item(16323, 1), Item(16306, 1), 200000),
    MERCILESS_KITESHIELD(Item(16324, 1), Item(16307, 1), 200000),
    VENGEFUL_KITESHIELD(Item(16325, 1), Item(16308, 1), 200000),
    MALEVOLENT_HELM(Item(16326, 1), Item(16309, 1), 150000),
    MALEVOLENT_CUIRASS(Item(16327, 1), Item(16310, 1), 300000),
    MALEVOLENT_GREAVES(Item(16328, 1), Item(16311, 1), 225000);

    companion object {
        /**
         * List of all repairable item IDs.
         */
        @JvmStatic
        val repairableItemIds: List<Int> = values().map { it.item.id }

        /**
         * Gets the repair item by the broken items ID.
         */
        @JvmStatic
        fun forId(id: Int): RepairItem? = values().firstOrNull { it.item.id == id }
    }
}
