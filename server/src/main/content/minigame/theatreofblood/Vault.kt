package content.minigame.theatreofblood

import content.minigame.theatreofblood.Theatre.Mode
import core.api.*
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.component.Component
import core.game.container.access.InterfaceContainer
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Components
import org.rs09.consts.Items
import kotlin.math.roundToInt

/**
 * Verzik's treasure vault, under her throne: a monumental chest for each of the team, an arrow over one's own. What a chest holds is
 * its player's from the moment they come down ([ATTR_LOOT] is saved with them): what they don't take there waits in the chest by
 * Ver Sinhaza's bank. The stairs and the crystal lead out.
 */
object Vault {
    val PLACE = Theatre.Place("Verzik's treasure vault", "vault", 52, 72, ::Room)
    const val SHUT = 45028
    const val OPEN = 45032
    const val STAIRS = 45033
    const val CRYSTAL = 45034
    /** The chest by the bank in Ver Sinhaza. */
    const val CLAIM = 45046
    const val ATTR_LOOT = "/save:theatreofblood:loot"
    private const val ROLLS = 3
    /** Entry mode's share of normal mode's loot. */
    private const val ENTRY_SHARE = 0.2
    private val REACH_IN = Animation(536)

    /** Where the chests stand, and how they are turned: the first at the north end, two down either side. */
    val CHESTS = listOf(Triple(33, 42, 0), Triple(26, 39, 3), Triple(26, 35, 3), Triple(40, 39, 1), Triple(40, 35, 1))

    private val COMMON = WeightBasedTable.create(*listOf(
        Triple(Items.DEATH_RUNE_560, 500, 600), Triple(Items.BLOOD_RUNE_565, 500, 600), Triple(Items.SWAMP_TAR_1939, 500, 600),
        Triple(Items.COAL_453, 500, 600), Triple(Items.GOLD_ORE_444, 300, 360), Triple(Items.MOLTEN_GLASS_1775, 200, 240),
        Triple(Items.ADAMANTITE_ORE_449, 130, 156), Triple(Items.RUNITE_ORE_451, 60, 72), Triple(Items.WINE_OF_ZAMORAK_245, 50, 60),
        Triple(Items.POTATO_CACTUS_3138, 50, 60), Triple(Items.GRIMY_CADANTINE_215, 50, 60), Triple(Items.GRIMY_AVANTOE_211, 40, 48),
        Triple(Items.GRIMY_TOADFLAX_3049, 37, 44), Triple(Items.GRIMY_KWUARM_213, 36, 43), Triple(Items.GRIMY_IRIT_209, 34, 40),
        Triple(Items.GRIMY_RANARR_207, 30, 36), Triple(Items.GRIMY_SNAPDRAGON_3051, 27, 32), Triple(Items.GRIMY_LANTADYME_2485, 26, 31),
        Triple(Items.GRIMY_DWARF_WEED_217, 24, 28), Triple(Items.GRIMY_TORSTOL_219, 18, 24), Triple(Items.BATTLESTAFF_1391, 15, 18),
        Triple(Items.RUNE_BATTLEAXE_1373, 4, 4), Triple(Items.RUNE_PLATEBODY_1127, 4, 4), Triple(Items.RUNE_CHAINBODY_1113, 4, 4),
        Triple(Items.PALM_TREE_SEED_5289, 3, 3), Triple(Items.YEW_SEED_5315, 3, 3), Triple(Items.MAGIC_SEED_5316, 3, 3),
    ).map { (id, least, most) -> WeightedItem(id, least, most, 1.0) }.toTypedArray())

    /** What one of a raid that is won has in their chest: a cabbage for one who never struck a blow. */
    fun roll(mode: Mode, helped: Boolean): List<Item> {
        if (!helped) return listOf(Item(Items.CABBAGE_1965))
        val loot = LinkedHashMap<Int, Int>()
        repeat(ROLLS) {
            val i = COMMON.roll(null, 1)[0]
            val n = if (mode == Mode.ENTRY) (i.amount * ENTRY_SHARE).roundToInt().coerceAtLeast(1) else i.amount
            loot.merge(if (i.definition.isStackable) i.id else note(i).id, n, Int::plus)
        }
        return loot.map { Item(it.key, it.value) }
    }

    fun owed(p: Player): List<Item> = getAttribute(p, ATTR_LOOT, "").split(',').filter { it.isNotEmpty() }.map { s -> s.split(':').let { Item(it[0].toInt(), it[1].toInt()) } }
    private fun owe(p: Player, items: List<Item>) =
        if (items.isEmpty()) removeAttribute(p, ATTR_LOOT) else setAttribute(p, ATTR_LOOT, items.joinToString(",") { "${it.id}:${it.amount}" })

    /** What [p] is owed, into their inventory as far as it holds it. */
    fun claim(p: Player) {
        val all = owed(p)
        if (all.isEmpty()) { sendMessage(p, "The chest is empty."); return }
        InterfaceContainer.generateItems(p, all.toTypedArray(), arrayOf("Examine"), Components.TRAIL_REWARD_364, 4, 3, 4)
        p.interfaceManager.open(Component(Components.TRAIL_REWARD_364))
        val got = all.filter { p.inventory.add(it) }
        content.system.CollectionLog.obtain(p, got)
        platform.market.CoinFlow.loot(p, "minigames", got)
        owe(p, all - got.toSet())
        if (got.size < all.size) sendMessage(p, "You can't carry it all. Search the chest again for the rest, or find it in the chest by Ver Sinhaza's bank.")
    }

    class Room(raid: Theatre.Raid, base: Location, regionIds: Set<Int>) : Theatre.Room(raid, PLACE, base, regionIds) {
        private val chests = LinkedHashMap<Player, Scenery>()
        override val boss = null
        override val arrive = local(37, 20)
        override fun inside(l: Location) = true
        override fun past(from: Location) = from

        override fun prepare() {
            for ((p, spot) in raid.party.zip(CHESTS)) {
                chests[p] = addScenery(SHUT, local(spot.first, spot.second), spot.third, 10)
                owe(p, owed(p) + roll(mode, p in raid.helped))
                Lobby.count(p, mode)
            }
        }

        override fun arrived(p: Player) { chests[p]?.let { registerHintIcon(p, it.location, 100) } }

        /** [p] opens the chest at [at], if it is theirs. */
        fun open(p: Player, at: Scenery) {
            val mine = chests[p]
            if (mine == null || mine.location != at.location) { sendMessage(p, "That chest is not yours. An arrow is over the one that is."); return }
            animate(p, REACH_IN)
            if (mine.id == SHUT) {
                val open = Scenery(OPEN, mine.location, 10, mine.rotation)
                SceneryBuilder.replace(mine, open)
                chests[p] = open
                clearHintIcon(p)
            }
            claim(p)
        }

        /** [p] out of the Theatre, to where they came from. */
        fun out(p: Player) { clearHintIcon(p); raid.out(p) }

        override fun fight() {}
        override fun clearUp() { for ((p, c) in chests) { clearHintIcon(p); removeScenery(c) }; chests.clear() }
        override fun seen(p: Player): Map<String, Any?> = emptyMap()
        override fun observe(p: Player): Map<String, Any?> = linkedMapOf(
            "room" to place.key, "mode" to mode.name.lowercase(),
            "fight" to "the raid is won: open your chest, then Climb the Stairs or Use the Teleport crystal to leave",
            "yourChest" to chests[p]?.let { at(it.location) }, "owed" to owed(p).map { mapOf("id" to it.id, "name" to it.name, "amount" to it.amount) })
    }
}
