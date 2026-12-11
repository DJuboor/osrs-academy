package core.net

import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.MapDistance
import core.game.world.map.Region
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.net.packet.IoBuffer
import core.net.packet.PacketHeader
import core.net.packet.PacketRepository
import core.net.packet.context.ClearChunkContext
import core.net.packet.out.ClearRegionChunk
import java.nio.ByteBuffer

/**
 * PlayerRenderer and NPCRenderer as they were before a render shared its encoded blocks and ran on all cores (each
 * observer encoding every block itself, on fresh buffers): the reference RenderBytesTest holds the new path to, byte
 * for byte. Kept verbatim but for returning the packet's bytes instead of writing them, and for who comes into view and
 * leaves it (PlayerRenderer.view and NPCRenderer.drops: the view's edge, ten adds a tick, the nearest when it is full), which RenderBytesTest's
 * own cases check, for the look an observer holds once a normal update brought it, for an added NPC's held face, the chat an observer's filter hides (ChatFilter) and the look sent as a patch (PlayerRenderer.lookOptions). And MapChunkRenderer's drawn
 * render as it was (a list scanned for each chunk), for RenderBenchTest's before.
 */
object LegacyRender {
    private const val INDEX_BITS = 14
    private const val END_OF_LIST = (1 shl INDEX_BITS) - 1

    fun players(player: Player): ByteArray {
        val buffer = IoBuffer(225, PacketHeader.SHORT)
        val flags = IoBuffer(-1, PacketHeader.NORMAL)
        val info = player.renderInfo
        val view = core.game.world.update.PlayerRenderer.view(player)
        updateLocalPosition(player, buffer, flags)
        buffer.putBits(8, info.localPlayers.size)
        val it = info.localPlayers.iterator()
        while (it.hasNext()) {
            val other = it.next()
            if (view.isGone(other)) {
                buffer.putBits(1, 1)
                buffer.putBits(2, 3)
                it.remove()
                continue
            }
            renderLocalPlayer(player, other, buffer, flags)
        }
        for (other in view.adds) addLocalPlayer(player, other, buffer, flags)
        val masks = flags.toByteBuffer()
        masks.flip()
        if (masks.hasRemaining()) {
            buffer.putBits(INDEX_BITS, END_OF_LIST)
            buffer.setByteAccess()
            buffer.put(masks)
        } else {
            buffer.setByteAccess()
        }
        return buffer.array().copyOf(buffer.readableBytes())
    }

    /** The chat filter's option for [other]'s blocks to [player] (ChatFilter.hides; what it keeps is the renderer's). */
    private fun options(player: Player, other: Player) = core.game.world.update.PlayerRenderer.lookOptions(player, other) or
        if (player !== other && core.game.world.update.ChatFilter.hides(player, other)) core.game.world.update.UpdateMasks.NO_CHAT else 0

    private fun renderLocalPlayer(player: Player, other: Player, buffer: IoBuffer, flags: IoBuffer) {
        val options = options(player, other)
        if (other.walkingQueue.runDir != -1) {
            buffer.putBits(1, 1)
            buffer.putBits(2, 2)
            buffer.putBits(1, 1)
            buffer.putBits(3, other.walkingQueue.walkDir)
            buffer.putBits(3, other.walkingQueue.runDir)
            flagMaskUpdate(player, other, buffer, flags, options)
        } else if (other.walkingQueue.walkDir != -1) {
            buffer.putBits(1, 1)
            buffer.putBits(2, 1)
            buffer.putBits(3, other.walkingQueue.walkDir)
            flagMaskUpdate(player, other, buffer, flags, options)
        } else if (other.updateMasks.isUpdateRequired(options)) {
            buffer.putBits(1, 1)
            buffer.putBits(2, 0)
            writeNormal(player, other, flags, options)
        } else {
            buffer.putBits(1, 0)
        }
    }

    private fun addLocalPlayer(player: Player, other: Player, buffer: IoBuffer, flags: IoBuffer) {
        val info = player.renderInfo
        buffer.putBits(INDEX_BITS, other.index)
        var offsetX = other.location.x - player.location.x
        var offsetY = other.location.y - player.location.y
        if (offsetY < 0) offsetY += 32
        if (offsetX < 0) offsetX += 32
        val options = options(player, other)
        val appearance = info.getAppearanceStamp(other.index) != other.updateMasks.appearanceStamp
        val update = appearance || other.updateMasks.isUpdateRequired(options) || other.updateMasks.hasSynced()
        buffer.putBits(1, if (update) 1 else 0)
        buffer.putBits(5, offsetX)
        buffer.putBits(3, other.direction.ordinal)
        buffer.putBits(1, if (other.properties.isTeleporting) 1 else 0)
        buffer.putBits(5, offsetY)
        info.localPlayers.add(other)
        if (update) {
            if (appearance) info.setAppearanceStamp(other.index, other.updateMasks.appearanceStamp)
            other.updateMasks.writeSynced(player, other, flags, appearance, options)
        }
    }

    private fun updateLocalPosition(local: Player, buffer: IoBuffer, flags: IoBuffer) {
        if (local.playerFlags.isUpdateSceneGraph || local.properties.isTeleporting) {
            buffer.putBits(1, 1)
            buffer.putBits(2, 3)
            buffer.putBits(7, local.location.getSceneY(local.playerFlags.lastSceneGraph))
            buffer.putBits(1, if (local.properties.isTeleporting) 1 else 0)
            buffer.putBits(2, local.location.z)
            flagMaskUpdate(local, local, buffer, flags, 0)
            buffer.putBits(7, local.location.getSceneX(local.playerFlags.lastSceneGraph))
        } else {
            renderLocalPlayer(local, local, buffer, flags)
        }
    }

    private fun flagMaskUpdate(local: Player, player: Player, buffer: IoBuffer, maskBuffer: IoBuffer, options: Int) {
        if (player.updateMasks.isUpdateRequired(options)) {
            buffer.putBits(1, 1)
            writeNormal(local, player, maskBuffer, options)
        } else {
            buffer.putBits(1, 0)
        }
    }

    private fun writeNormal(local: Player, player: Player, flags: IoBuffer, options: Int) {
        player.updateMasks.write(local, player, flags, options)
        if (player.updateMasks.appearanceChanged) local.renderInfo.setAppearanceStamp(player.index, player.updateMasks.appearanceStamp)
    }

    fun npcs(player: Player): ByteArray {
        val buffer = IoBuffer(32, PacketHeader.SHORT)
        val localNPCs = player.renderInfo.localNPCs
        val maskBuffer = IoBuffer(-1, PacketHeader.NORMAL, ByteBuffer.allocate(1 shl 16))
        buffer.setBitAccess()
        buffer.putBits(8, localNPCs.size)
        val toRemove: MutableList<NPC> = ArrayList()
        for (npc in localNPCs) {
            if (core.game.world.update.NPCRenderer.drops(player, npc)) {
                buffer.putBits(1, 1).putBits(2, 3)
                toRemove.add(npc)
            } else if (npc.walkingQueue.runDir != -1) {
                buffer.putBits(1, 1).putBits(2, 2).putBits(1, 1).putBits(3, npc.walkingQueue.walkDir).putBits(3, npc.walkingQueue.runDir)
                npcFlagMaskUpdate(player, buffer, maskBuffer, npc, false)
            } else if (npc.walkingQueue.walkDir != -1) {
                buffer.putBits(1, 1).putBits(2, 1).putBits(3, npc.walkingQueue.walkDir)
                npcFlagMaskUpdate(player, buffer, maskBuffer, npc, false)
            } else if (npc.updateMasks.isUpdateRequired) {
                buffer.putBits(1, 1).putBits(2, 0)
                npc.updateMasks.write(player, npc, maskBuffer)
            } else {
                buffer.putBits(1, 0)
            }
        }
        localNPCs.removeAll(toRemove)
        for (npc in RegionManager.getLocalNPCs(player.location, MapDistance.RENDERING.distance)) {
            if (localNPCs.size >= 255) break
            if (localNPCs.contains(npc) || npc.isHidden(player)) continue
            buffer.putBits(15, npc.index).putBits(1, if (npc.properties.isTeleporting) 1 else 0).putBits(3, npc.direction.ordinal)
            npcFlagMaskUpdate(player, buffer, maskBuffer, npc, true)
            var offsetX = npc.location.x - player.location.x
            var offsetY = npc.location.y - player.location.y
            if (offsetX < 0) offsetX += 32
            if (offsetY < 0) offsetY += 32
            buffer.putBits(5, offsetY)
            buffer.putBits(14, npc.id)
            buffer.putBits(5, offsetX)
            localNPCs.add(npc)
        }
        val masks = maskBuffer.toByteBuffer()
        masks.flip()
        if (masks.hasRemaining()) {
            buffer.putBits(15, 32767)
            buffer.setByteAccess()
            buffer.put(masks)
        } else {
            buffer.setByteAccess()
        }
        return buffer.array().copyOf(buffer.readableBytes())
    }

    private fun npcFlagMaskUpdate(player: Player, buffer: IoBuffer, maskBuffer: IoBuffer, npc: NPC, sync: Boolean) {
        if (npc.updateMasks.isUpdateRequired || sync && npc.updateMasks.hasSynced()) {
            buffer.putBits(1, 1)
            if (sync) npc.updateMasks.writeSynced(player, npc, maskBuffer, true) else npc.updateMasks.write(player, npc, maskBuffer)
        } else {
            buffer.putBits(1, 0)
        }
    }

    fun chunks(player: Player) {
        val last = player.playerFlags.lastViewport
        val updated: ArrayList<RegionChunk> = ArrayList()
        val anchor = player.playerFlags.lastSceneGraph ?: player.location
        val center = Location.create(anchor.x, anchor.y, player.location.z)
        val current = List(13) { x -> List(13) { y -> center.transform((x - 6) * RegionChunk.SIZE, (y - 6) * RegionChunk.SIZE, 0).chunk } }
        val previousRegions = mutableSetOf<Region>()
        val currentRegions = mutableSetOf<Region>()
        for (x in last.indices) for (y in last[x].indices) {
            val previous = last[x][y] ?: continue
            previousRegions.add(previous.currentBase.region)
            if (current.any { row -> row.any { it === previous } }) updated.add(previous)
            else PacketRepository.send(ClearRegionChunk::class.java, ClearChunkContext(player, previous))
        }
        for (x in current.indices) for (y in current[x].indices) {
            val chunk = current[x][y]
            currentRegions.add(chunk.currentBase.region)
            if (updated.contains(chunk)) chunk.update(player) else chunk.synchronize(player)
            last[x][y] = chunk
        }
        for (region in previousRegions) if (!currentRegions.contains(region)) { region.decrementViewAmount(player.name); if (region.isActive) region.checkInactive() }
        for (region in currentRegions) { if (!previousRegions.contains(region)) region.incrementViewAmount(player.name); if (!region.isActive) region.flagActive() }
        player.playerFlags.viewRegions = null
    }
}
