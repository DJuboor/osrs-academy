package content.minigame.castlewars

import core.cache.def.impl.ItemDefinition
import core.game.interaction.InteractionListener
import core.game.system.config.ItemConfigParser

/**
 * OSRS's Castle Wars halos (Saradomin's, Zamorak's, Guthix's): 75 tickets each at Lanthus's ticket shop
 * (data/configs/shops.json), worn on the head without hiding the hair, untradeable, with OSRS's bonuses: +11 stab,
 * +12 slash, +10 crush, +11 magic and -1 ranged defence, +3 prayer. Their models and inventory look are OSRS's
 * (server/tools/cache Edits.kt, objs 16017-16019).
 */
object Halos {
    const val SARADOMIN = 16017
    const val ZAMORAK = 16018
    const val GUTHIX = 16019
    val ALL = intArrayOf(SARADOMIN, ZAMORAK, GUTHIX)

    /** The server's half of the halos: their data (a party hat's head slot, which keeps the hair, with the halo's own numbers) is item_configs.json's; the party hat's other handlers. */
    fun configure() {
        for (id in ALL) for ((k, v) in ItemDefinition.forId(1038).handlers) if (k !in ItemConfigParser.DATA) ItemDefinition.forId(id).handlers[k] = v
    }

    class Listeners : InteractionListener {
        override fun defineListeners() = configure()
    }
}
