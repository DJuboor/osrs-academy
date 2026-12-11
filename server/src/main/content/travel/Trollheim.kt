package content.travel

import core.game.world.map.Location

/**
 * Where a Trollheim teleport lands (the spell, the tablet and the portal nexus): 2009's spot on the mountain, or with
 * the trollheim_gwd dial (Express) inside the God Wars Dungeon, where its rope lands you.
 * OSRS's Trollheim teleport tablet is obj 15664 (server/tools/cache Edits.kt; its data item_configs.json's), tradeable and on
 * the exchange like the other teleport tablets.
 */
object Trollheim {
    const val TABLET = 15664
    val MOUNTAIN: Location = Location.create(2891, 3678, 0)
    val GOD_WARS: Location = Location.create(2882, 5311, 2)

    @JvmStatic fun landing(): Location = if (platform.scaling.Preset.dials["trollheim_gwd"] == true) GOD_WARS else MOUNTAIN
}
