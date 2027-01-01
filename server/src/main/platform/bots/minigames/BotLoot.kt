package platform.bots.minigames

import core.api.LoginListener
import core.game.bots.AIPlayer
import core.game.event.EventHook
import core.game.event.SelfDeathEvent
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import java.util.Collections
import java.util.IdentityHashMap

/**
 * The ground items of a kill with a bot on one side (rule A2: what a player can lose to a bot, a bot can lose to a
 * player). A bot killed by a person drops what a shop or smith supplies ([commodity]; Player.finalizeDeath via
 * AIPlayer.dropsOnDeath), then gets its kit back.
 * - A person a bot kills finds their dropped items on the ground as theirs alone for the usual private time, then
 *   everyone's ([returnDrops]); the death path had made them the bot's.
 * - Bots pick up only what a bot dropped ([botDrops]), never what a person dropped or lost.
 */
object BotLoot {

    private val METALS = listOf("bronze ", "iron ", "steel ", "black ", "mithril ", "adamant ", "rune ")

    /** Ground items a bot's death left: all a bot may pick up. Entries go when the item does. */
    val botDrops: MutableSet<GroundItem> = Collections.newSetFromMap(IdentityHashMap())

    /**
     * Gear a bot can lose: what shops and smiths supply (metal up to rune, d'hide, mystic), tradeable. Never what it
     * was merely dressed in to look the part: whips, Barrows, godswords, dragon claws and the rest, or any defender.
     */
    fun commodity(item: Item): Boolean {
        val name = item.name.lowercase()
        if (!item.definition.isTradeable || name.contains("defender")) return false
        return METALS.any { name.startsWith(it) } || name.contains("d'hide") || name.startsWith("mystic ")
    }

    /** What a bot killed by a person drops: [commodity] gear and ammunition, and the tradeable food, potions and runes it carried. */
    @JvmStatic
    fun lostOnDeath(item: Item): Boolean = commodity(item) || item.definition.isTradeable &&
        (item.definition.hasAction("eat") || item.definition.hasAction("drink") || item.name.lowercase().endsWith(" rune"))

    /** The ground items lying at [at]: taken before a bot's death drops, so [markDrops] can tell which are new. */
    @JvmStatic
    fun itemsAt(at: Location): List<GroundItem> = RegionManager.getRegionChunk(at).items.filter { it.location == at }

    /** The most of one kind of rune or ammunition a dead bot leaves: it carries thousands, so as never to run out. */
    const val MOST = 100

    /** [item] as it falls from a dead bot. */
    @JvmStatic
    fun dropped(item: Item): Item = if (item.definition.isStackable && item.amount > MOST) Item(item.id, MOST, item.charge) else item

    private var swept = -1

    /**
     * Everything at [at] that was not there [before] is the dead bot's own drop (its bones and leftover food). Read from
     * the tile's chunk, where a drop is put as it is made, and gone items swept once a tick: reading
     * every ground item in the world twice and every bot drop once a death was a fifteenth of the tick thread at 10,000.
     */
    @JvmStatic
    fun markDrops(at: Location, before: List<GroundItem>) {
        if (swept != GameWorld.ticks) { swept = GameWorld.ticks; botDrops.removeIf { !it.isActive || it.isRemoved } }
        val old = Collections.newSetFromMap(IdentityHashMap<GroundItem, Boolean>()).apply { addAll(before) }
        for (g in RegionManager.getRegionChunk(at).items) if (g.location == at && g !in old) botDrops.add(g)
    }

    /**
     * [victim], a person, was killed by [bot] this tick: the death path dropped their items as the killer's (hidden
     * from the victim until they turn public). They become the victim's own for the private time instead, then
     * public as any drop; no bot takes them at any point ([botDrops]).
     */
    fun returnDrops(victim: Player, bot: AIPlayer) {
        val now = GameWorld.ticks
        for (g in GroundItemManager.getItems().toList()) {
            if (g.ticks != now || g.isRemoved || g in botDrops || !g.droppedBy(bot)) continue
            GroundItemManager.destroy(g)
            GroundItemManager.create(Item(g.id, g.amount, g.charge), g.location, victim)
        }
    }

    /** Hooks every person's death: one at a bot's hands gets its drops back as their own ([returnDrops]). */
    class Deaths : LoginListener {
        override fun login(player: Player) {
            if (!player.isArtificial) player.hook(SelfDeathEvent::class.java, HOOK)
        }

        private companion object {
            val HOOK = object : EventHook<SelfDeathEvent> {
                override fun process(entity: Entity, event: SelfDeathEvent) {
                    val victim = entity as? Player ?: return
                    val bot = event.killer as? AIPlayer ?: return
                    returnDrops(victim, bot)
                }
            }
        }
    }
}
