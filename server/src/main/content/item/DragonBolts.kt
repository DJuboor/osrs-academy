package content.item

/**
 * OSRS's dragon bolts (server/tools/cache Edits.kt's DRAGON_BOLT_OBJS; the item, ammunition and ranged configs in
 * data/configs): the unfinished bolts, dropped by Nex, mithril dragons and the King Black Dragon (data/configs/drop_tables.json,
 * NexLoot); the bolts, feathered from them at 84 Fletching (BoltCraftInfo); each gem's tipped bolts, the gem's bolt tips
 * on the bolts at 84 (GemBoltsCraftInfo); and the enchanted ones, by the gem's Enchant Crossbow Bolt
 * (BoltEnchantingInterface), with the gem's bolt effect (BoltEffect). All need 64 Ranged and have 122 ranged strength;
 * this world's one crossbow that fires them is the zaryte crossbow, as OSRS's dragon, Armadyl and dragon hunter
 * crossbows are not here.
 */
object DragonBolts {
    const val UNF = 16020
    const val BOLTS = 16021
    /** The gems' tipped bolts: opal, jade, pearl, topaz, sapphire, emerald, ruby, diamond, dragonstone, onyx. */
    val TIPPED = (16022..16031).toList()
    /** The gems' enchanted bolts, in the same order. */
    val ENCHANTED = (16032..16041).toList()
    /** The Fletching level to feather or tip them, as OSRS's. */
    const val LEVEL = 84
}
