package core.game.world.update

import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.world.map.RegionManager
import core.game.world.repository.InitializingNodeList
import core.net.packet.PacketRepository
import core.net.packet.context.PlayerContext
import core.net.packet.out.ClearMinimapFlag
import core.game.world.repository.Repository
import platform.integrations.grafana.*
/**
 * The entity update sequence.
 * @author Emperor
 */
class UpdateSequence
/**
 * Constructs a new `ParallelUpdatingSequence` `Object`.
 */
{
    var lobbyList: List<Player>? = null
    var playersList: List<Player>? = null
    var npcList: List<NPC>? = null

    /**
     * Starts the update sequence.
     * @return `True` if we should continue.
     */
    fun start() {
        lobbyList = Repository.lobbyPlayers
        playersList = renderablePlayers
        npcList = Repository.renderableNpcs
        lobbyList!!.map{ PacketRepository.send(ClearMinimapFlag::class.java, PlayerContext(it)) }

        var npcTickStart = System.currentTimeMillis()
        platform.live.TickTimes.part("npcs") { tickNpcs() }
        Grafana.npcTickTime = (System.currentTimeMillis() - npcTickStart).toInt()

        var playerTickStart = System.currentTimeMillis()
        platform.live.TickTimes.part("player_tick") { renderablePlayers.forEach(Player::tick) }
        Grafana.playerTickTime = (System.currentTimeMillis() - playerTickStart).toInt()
    }

    /** The NPCs' ticks; in a lean world only those near a player tick (platform.rl.Lean.ticks). */
    fun tickNpcs() {
        if (!platform.rl.Lean.freeze) { npcList!!.forEach(platform.rl.Rolls::tick); return }
        val near = platform.rl.Lean.Near(renderablePlayers.toList())
        npcList!!.forEach { if (platform.rl.Lean.ticks(it, near)) platform.rl.Rolls.tick(it) } // academy: an area's own rolls (Rolls.area)
    }

    /**
     * Runs the updating part of the sequence.
     */
    fun run() {
        var playerRenderStart = System.currentTimeMillis()
        platform.rl.Sight.render() // academy: the views of seats with no client (a team game's sets), as this render's
        RenderPass.begin() // academy: one render, its blocks encoded once and its packets built on all cores at its end
        try {
            renderablePlayers.forEach(Player::update)
        } finally {
            RenderPass.end()
        }
        Grafana.playerRenderTime = (System.currentTimeMillis() - playerRenderStart).toInt()
    }

    /**
     * Ends the sequence, calls the [Entity.reset] method..
     */
    fun end() {
        // Recording needs this tick's masks before reset, even on an isolated arena without a live feed.
        if (!platform.rl.PlayArea.on) platform.live.Feed.capture()
        else platform.live.LeagueReplays.captureArea()
        // academy: each entity's own flags cleared on all cores (each reset reads and writes only its own entity); what a
        // player's reset sends or saves after, here, in the players' order
        val players = playersList!!
        val npcs = npcList!!
        platform.live.TickTimes.part("resets") {
            RenderPass.forEach(players.size, RESET_CHUNK) { players[it].resetOwn() }
            players.forEach(Player::resetShared)
            RenderPass.forEach(npcs.size, RESET_CHUNK) { npcs[it].reset() }
        }
        renderablePlayers.sync()
        ChunkUpdateTracker.resetAll()
        GroundItemManager.pulse()
    }

    /**
     * Terminates the update sequence.
     */
    fun terminate() {
    }

    companion object {
        /**
         * Gets the renderablePlayers.
         * @return The renderablePlayers.
         */
        /**
         * The list of active players.
         */
        @JvmStatic
        val renderablePlayers = InitializingNodeList<Player>()

        /** The entities a thread resets at a time: a reset is a few fields. */
        private const val RESET_CHUNK = 64

    }
}
