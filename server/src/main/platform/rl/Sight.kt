package platform.rl

import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.RenderInfo
import core.game.world.map.RegionManager
import core.game.world.map.MapDistance
import core.game.world.update.NPCRenderer
import core.game.world.update.PlayerRenderer
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap

/**
 * What a team game's seat sees: the players and NPCs the world would send its client, kept for every seat a game
 * [watch]es (a set's players are headless, so the world renders no client for them). [render] moves each view on once
 * a tick after every player's tick, as the render does (UpdateSequence.run): players by [PlayerRenderer.view] (in on
 * the plane within 15 tiles, ten a tick, kept to 17, let go on a teleport, invisible or hidden), NPCs by NPCRenderer's
 * ranges (in within 15 tiles each way, kept to 17), a removed NPC let go. The kernel's duel::sight is this, tick for tick.
 */
object Sight {
    private class View(p: Player) {
        val info = RenderInfo(p)
        val npcs: MutableSet<NPC> = Collections.newSetFromMap(IdentityHashMap())
    }

    /** The views (game thread); a seat that left is forgotten with its player. */
    private val views = WeakHashMap<Player, View>()

    /** [p]'s view from nothing, as a client that just came in. */
    fun watch(p: Player) { views[p] = View(p) }

    /** [p]'s view kept, from nothing if it had none (a live game's roster). */
    fun keep(p: Player) { views.getOrPut(p) { View(p) } }

    fun forget(p: Player) { views.remove(p) }

    /** Whether [p]'s view holds [o] after this tick's render (true for a player no game watches: its own client's). */
    fun sees(p: Player, o: Player?): Boolean = o != null && (views[p]?.info?.localPlayers?.contains(o) ?: p.renderInfo.localPlayers.contains(o))

    /** Whether [p]'s view holds the NPC [n]. */
    fun sees(p: Player, n: NPC): Boolean = views[p]?.npcs?.contains(n) ?: p.renderInfo.localNPCs.contains(n)

    /** Every view's render this tick (game thread, after the players' ticks and before their reset). */
    fun render() {
        if (views.isEmpty()) return
        for ((p, v) in views.entries.toList()) {
            val view = PlayerRenderer.view(p, v.info)
            v.info.localPlayers.removeIf { view.isGone(it) }
            v.info.localPlayers.addAll(view.adds)
            v.npcs.removeIf { !it.isActive || NPCRenderer.drops(p, it) }
            for (n in RegionManager.getLocalNPCs(p.location, MapDistance.RENDERING.distance)) if (!n.isHidden(p)) v.npcs.add(n)
        }
    }
}
