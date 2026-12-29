package core.game.world.update

import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.RegionManager
import core.net.packet.IoBuffer
import core.net.packet.PacketHeader
import core.game.world.map.MapDistance
import java.nio.ByteBuffer
import java.util.*

/**
 * The NPC renderer.
 * @author Emperor
 */
object NPCRenderer {
    /**
     * Handles the NPC rendering for a player.
     * @param player The player.
     */
    @JvmStatic
    fun render(player: Player) {
        UpdateMasks.nextFrame()
        player.session.write(build(player))
    }

    /** academy: [player]'s NPC update packet, as PlayerRenderer.build builds its player update (RenderPass's threads). */
    @JvmStatic
    @JvmOverloads
    fun build(player: Player, info: core.game.node.entity.player.info.RenderInfo = player.renderInfo): IoBuffer { // academy: [info] a watcher's own view (platform.live.Watch)
        val scratch = SCRATCH.get()
        val buffer = scratch.first.clear()
        val localNPCs = info.localNPCs
        val maskBuffer = scratch.second.clear()
        buffer.setBitAccess()
        buffer.putBits(8, localNPCs.size)
        val far = distantBoss(player, info)
        val it = localNPCs.iterator()
        while (it.hasNext()) {
            val npc = it.next()
            if (if (npc === far) npc.properties.isTeleporting else drops(player, npc)) {
                buffer.putBits(1, 1).putBits(2, 3)
                it.remove()
            } else if (npc.walkingQueue.runDir != -1) {
                // the client reads a run as two steps behind a 1 (a 0 there is one step, as a crawl)
                buffer.putBits(1, 1).putBits(2, 2).putBits(1, 1).putBits(3, npc.walkingQueue.walkDir).putBits(3, npc.walkingQueue.runDir)
                flagMaskUpdate(player, buffer, maskBuffer, npc, false)
            } else if (npc.walkingQueue.walkDir != -1) {
                buffer.putBits(1, 1).putBits(2, 1).putBits(3, npc.walkingQueue.walkDir)
                flagMaskUpdate(player, buffer, maskBuffer, npc, false)
            } else if (npc.updateMasks.isUpdateRequired) {
                buffer.putBits(1, 1).putBits(2, 0)
                writeMaskUpdates(player, maskBuffer, npc, false)
            } else {
                buffer.putBits(1, 0)
            }
        }
        // academy: what the view holds as a set: a contains on the held list for each NPC in range was a scan of up to 255
        val held = Collections.newSetFromMap(IdentityHashMap<NPC, Boolean>()).apply { addAll(localNPCs) }
        val nearby = RegionManager.getLocalNPCs(player.location, MapDistance.RENDERING.distance)
        for (npc in if (far == null) nearby else nearby + far) {
            if (localNPCs.size >= 255) {
                break
            }
            if (npc in held || npc.isHidden(player)) {
                continue
            }
            // academy: always placed, never walked there: one in the slot of an NPC gone this tick slid over from its tile
            buffer.putBits(15, npc.index).putBits(1, 1).putBits(3, npc.direction.ordinal)
            flagMaskUpdate(player, buffer, maskBuffer, npc, true)
            val dx = npc.location.x - player.location.x
            val dy = npc.location.y - player.location.y
            if (npc === far) {
                // (-16,-16) is outside the ordinary 15-tile search. Follow it with signed six-bit offsets.
                buffer.putBits(5, 16).putBits(14, npc.id).putBits(5, 16)
                buffer.putBits(6, dy and 63).putBits(6, dx and 63)
            } else {
                buffer.putBits(5, dy and 31).putBits(14, npc.id).putBits(5, dx and 31)
            }
            localNPCs.add(npc)
            held.add(npc) // academy: once: an NPC the search finds twice is added once
        }
        val masks = maskBuffer.toByteBuffer()
        masks.flip()
        if (masks.hasRemaining()) {
            buffer.putBits(15, 32767)
            PlayerRenderer.byteAccess(buffer)
            buffer.put(masks)
        } else {
            PlayerRenderer.byteAccess(buffer)
        }
        return PlayerRenderer.packet(32, buffer)
    }

    /** A boss drawn from beyond the add radius: from Zulrah's opposite arm its body is in sight while its south-west corner is
     * outside, and a room of the Theatre of Blood shows who waits at its far end from its entrance. Only its owner on a game
     * client that reads the extended add gets it (Z: Zulrah's only; F: any NPC's). Watchers use a separate view. */
    private fun distantBoss(player: Player, info: core.game.node.entity.player.info.RenderInfo): NPC? {
        if (info !== player.renderInfo) return null
        val reads = player.session?.clientInfo?.capabilities ?: return null
        val serpent = if ('Z' in reads) content.boss.zulrah.Zulrah.fight(player)?.takeIf { !it.over }?.zulrah else null
        val boss = serpent ?: (if ('F' in reads) content.minigame.theatreofblood.Theatre.room(player)?.boss else null) ?: return null
        val at = player.location
        return boss.takeIf { it.isActive && !it.isHidden(player) && it.location.z == at.z &&
            at.withinMaxnormDistance(it.location, if (serpent != null) 20 else SIX_BITS) && !at.withinMaxnormDistance(it.location, MapDistance.RENDERING.distance) }
    }

    /** The furthest an extended add reaches: its offsets are signed six-bit numbers. */
    private const val SIX_BITS = 31

    /** academy: whether [observer]'s view lets go of [npc], one of its local NPCs, this render (PlayerRenderer.drops). */
    @JvmStatic
    fun drops(observer: Player, npc: NPC): Boolean =
        npc.isHidden(observer) || !observer.location.withinMaxnormDistance(npc.location, MapDistance.RENDERING.distance + EDGE) || npc.properties.isTeleporting

    /** academy: NPCs come into view within its distance and leave it only [EDGE] tiles beyond (PlayerRenderer's), so one
     *  pacing at the edge is not removed and added again each step. */
    private const val EDGE = 2

    /** academy: each render thread's packet and mask buffers, reused (PlayerRenderer's). */
    private val SCRATCH = ThreadLocal.withInitial { IoBuffer(-1, PacketHeader.SHORT) to IoBuffer(-1, PacketHeader.NORMAL, ByteBuffer.allocate(1 shl 16)) }

    /**
     * Sets the mask update flag.
     * @param buffer The buffer to write on.
     * @param npc The NPC.
     */
    private fun flagMaskUpdate(player: Player, buffer: IoBuffer, maskBuffer: IoBuffer, npc: NPC, sync: Boolean) {
        if (npc.updateMasks.isUpdateRequired || sync && npc.updateMasks.hasSynced()) { // academy: an add carries the face it holds, as a player's does
            buffer.putBits(1, 1)
            writeMaskUpdates(player, maskBuffer, npc, sync)
        } else {
            buffer.putBits(1, 0)
        }
    }

    /**
     * Writes the mask updates.
     * @param maskBuffer The mask buffer to write on.
     * @param npc The NPC to update.
     * @param sync If called upon synchronization.
     */
    fun writeMaskUpdates(player: Player, maskBuffer: IoBuffer, npc: NPC, sync: Boolean) {
        npc.updateMasks.writeShared(player, maskBuffer, if (sync) UpdateMasks.SYNCED else UpdateMasks.NORMAL)
    }
}