package platform.rl

import core.game.system.config.ServerConfigParser

/**
 * The lean profile: a world whose config says `lean = true` under [world] is one learning agent's world, and leaves
 * out what only a watched, populated world needs: the spectator page with its feed, roster and chat log, the examine
 * preload, the exchange bots' once-a-minute pass, the shooting star's three miner bots, the bot controllers' tick and
 * calls out to the wiki. deploy/config.py's LEAN table turns
 * the bot populations and random events off beside it, each by its own key, so a world can turn one back on.
 */
object Lean {
    private val configured by lazy { ServerConfigParser.tomlData?.getBoolean("world.lean") == true }
    /** Tests switch the profile here; null leaves it to the config. */
    @Volatile var forced: Boolean? = null
    @JvmStatic val on: Boolean get() = forced ?: configured

    /** Whether an agent's player goes undrawn (Player.update builds no packets for it): in every world, since nothing reads
     *  them (a clientless AI's own render and packets were most of its cost). Tests switch it here alone, to compare an episode drawn and undrawn in one world. */
    @Volatile var headlessForced: Boolean? = null
    @JvmStatic val headless: Boolean get() = headlessForced ?: true

    /** Whether [p] is an agent's player that goes undrawn ([headless]): nothing the server sends it is built (PacketRepository). */
    @JvmStatic fun undrawn(p: core.game.node.entity.player.Player): Boolean = headless && p.session is platform.agent.AgentSession && p.session.watchers == null // a watched one is drawn for its watchers (platform.live.Watch)

    /** Whether NPCs far from every player skip their tick ([ticks]): in a lean world. Tests switch it here alone. */
    @Volatile var freezeForced: Boolean? = null
    @JvmStatic val freeze: Boolean get() = freezeForced ?: on

    /**
     * How far past the observation's radius (Space.RADIUS) an NPC still ticks. Whether it ticks is asked every tick, so an
     * NPC wakes the tick a player comes within reach, and a player closes at most 2 tiles a tick (running), the NPC
     * standing: it wakes 24 or 25 tiles away, 9 or more (several ticks even at a run) outside the observation. 10 also covers the longest
     * attack an NPC makes from where it stands (ranged and magic, 10 tiles), so a frozen NPC could not have been hitting
     * anyone. An aggressive NPC looks for targets within its own radius (4 by default, 64 for a boss), so it ticks within
     * that radius + 2 of a player, whichever is further: a frozen one could not have picked the player.
     */
    const val MARGIN = 10

    /** Whether [npc] ticks this tick with [players] in the world. A dead NPC ticks (its respawn comes when it
     *  would), as does one in a fight, wherever it is. */
    @JvmStatic fun ticks(npc: core.game.node.entity.npc.NPC, players: List<core.game.node.entity.player.Player>): Boolean = ticks(npc, Near(players))

    @JvmStatic fun ticks(npc: core.game.node.entity.npc.NPC, near: Near): Boolean {
        if (npc.respawnTick >= core.game.world.GameWorld.ticks || npc.inCombat() || npc.properties.combatPulse.isAttacking) return true
        val agg = npc.aggressiveHandler
        val reach = Space.RADIUS + maxOf(MARGIN, if (npc.isAggressive && agg != null) agg.radius + 2 else 0)
        return near.any(npc.location, reach)
    }

    /**
     * The players' tiles bucketed by 32x32 cells, made once a tick: whether any player is within a reach of an NPC looks
     * at the cells that reach covers, not at every player (a world of 512 agents and copies of an area's NPCs had made
     * the NPCs' check a pass over every player each).
     */
    class Near(players: List<core.game.node.entity.player.Player>) {
        private val cells = HashMap<Long, ArrayList<core.game.world.map.Location>>()
        init { for (p in players) { val l = p.location; cells.getOrPut(key(l.x shr 5, l.y shr 5)) { ArrayList(4) }.add(l) } }
        private fun key(cx: Int, cy: Int) = (cx.toLong() shl 32) or (cy.toLong() and 0xffffffffL)
        /** Whether a player stands within [reach] tiles (Chebyshev, any plane) of [at]. */
        fun any(at: core.game.world.map.Location, reach: Int): Boolean {
            for (cx in ((at.x - reach) shr 5)..((at.x + reach) shr 5)) for (cy in ((at.y - reach) shr 5)..((at.y + reach) shr 5)) {
                val ls = cells[key(cx, cy)] ?: continue
                for (l in ls) if (maxOf(kotlin.math.abs(l.x - at.x), kotlin.math.abs(l.y - at.y)) <= reach) return true
            }
            return false
        }
    }
}
