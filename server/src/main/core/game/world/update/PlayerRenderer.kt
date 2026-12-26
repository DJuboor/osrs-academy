package core.game.world.update

import core.game.node.entity.player.Player
import core.game.node.entity.player.info.RenderInfo
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.MapDistance
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.net.packet.IoBuffer
import core.net.packet.PacketHeader
import java.nio.ByteBuffer

/**
 * Handles the player rendering.
 * @author Emperor
 */
object PlayerRenderer {
    /**
     * The maximum amount of players to add per cycle.
     */
    private const val MAX_ADD_COUNT = 10

    /**
     * academy: a view takes in players within its distance (15 tiles, a circle) and lets go of them only beyond it and
     * [EDGE] more, so one at the edge is not dropped and added again each tick (the search was a square and the drop a
     * circle, so a square's corner flapped every tick, using the adds and resending each one's blocks).
     */
    private const val EDGE = 2

    /**
     * academy: a player's index on the wire: 14 bits (530's 11 held 2,000 players a world), 1 to 16382, and 16383 ends the
     * list of added players (the client's rt4.PlayerList.INDEX_BITS and SELF, where it keeps the local player).
     */
    private const val INDEX_BITS = 14
    private const val END_OF_LIST = (1 shl INDEX_BITS) - 1

    /**
     * Handles the player rendering for a player.
     * @param player The player.
     */
    @JvmStatic
    fun render(player: Player) {
        UpdateMasks.nextFrame()
        player.details.session.write(build(player))
    }

    /**
     * academy: [player]'s update packet, built from what the tick left (read only, but for [player]'s own RenderInfo) and
     * each other player's blocks as UpdateMasks.writeShared encoded them once this render: RenderPass builds every
     * player's on its threads.
     */
    @JvmStatic
    fun build(player: Player): IoBuffer = build(player, player.renderInfo, false)

    /**
     * academy: [player]'s update for a client whose view [info] holds (a watcher's own: platform.live.Watch). [fresh]: that
     * client's first, which places its player and sends its whole look, as a login's first update does.
     */
    @JvmStatic
    fun build(player: Player, info: RenderInfo, fresh: Boolean): IoBuffer {
        val scratch = SCRATCH.get()
        val buffer = scratch.first.clear()
        val flags = scratch.second.clear()
        val view = view(player, info)
        updateLocalPosition(player, buffer, flags, info, fresh)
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
            renderLocalPlayer(player, other, buffer, flags, info)
        }
        for (other in view.adds) addLocalPlayer(player, other, info, buffer, flags)
        val masks = flags.toByteBuffer()
        masks.flip()
        if (masks.hasRemaining()) {
            buffer.putBits(INDEX_BITS, END_OF_LIST)
            byteAccess(buffer)
            buffer.put(masks)
        } else {
            byteAccess(buffer)
        }
        return packet(225, buffer)
    }

    /** academy: whom a view lets go of this render ([isGone]) and whom it adds, in order ([view]). Read before the thread's next [view]. */
    class View internal constructor(private val marks: Marks, private val stamp: Int, @JvmField val adds: List<Player>) {
        fun isGone(player: Player): Boolean = marks.has(marks.gone, player.index, stamp)
    }

    /**
     * academy: a render thread's marks by player index for the view it is building: an index is in a set when its entry
     * holds the view's stamp, so a membership test is an array read. Two identity sets built for each view each render
     * (the players it holds and those it lets go) were a fifth of a crowded render.
     */
    internal class Marks {
        var held = IntArray(2048)
        var gone = IntArray(2048)
        private var stamp = 0

        /** A new view's stamp; every entry is cleared when the count comes round. */
        fun next(): Int {
            if (++stamp == Int.MAX_VALUE) { held.fill(0); gone.fill(0); stamp = 1 }
            return stamp
        }

        fun has(marks: IntArray, index: Int, stamp: Int) = index < marks.size && marks[index] == stamp

        fun mark(gone: Boolean, index: Int, stamp: Int) {
            if (index >= held.size) { val n = maxOf(index + 1, held.size * 2); held = held.copyOf(n); this.gone = this.gone.copyOf(n) }
            (if (gone) this.gone else held)[index] = stamp
        }
    }

    private val MARKS = ThreadLocal.withInitial { Marks() }

    /**
     * academy: [observer]'s view this render: it lets go of whom [drops] says, and adds up to ten players in its distance
     * that it does not hold (as the search finds them). When more want in than its 255 places hold, the nearest win:
     * newcomers come in nearest first, and a held player gives way to one at least [EDGE] tiles nearer, so a crowd's
     * view is the players about the observer rather than whoever came first (the margin keeps two at a like distance
     * from trading places each tick). Players are told apart by index: one that took the index of a held player who
     * left comes in the render after that one is let go. One held as a stand-in ([stands]) is the player once they are here:
     * let go and added in one update, which the client takes as a step to where they are now.
     */
    @JvmStatic
    @JvmOverloads
    fun view(observer: Player, info: RenderInfo = observer.renderInfo): View {
        val held = info.localPlayers
        val m = MARKS.get()
        val stamp = m.next()
        var gone = 0
        val come = ArrayList<Player>(0)
        val each = held.listIterator()
        while (each.hasNext()) {
            var other = each.next()
            m.mark(false, other.index, stamp)
            val real = if (stands(other)) Repository.players[other.index]?.takeIf { it.isActive && it.username == other.username } else null
            if (real != null && (real.location != other.location || real.walkingQueue.walkDir != -1)) {
                if (!drops(observer, real) && real.location.withinDistance(observer.location)) {
                    if (come.size == MAX_ADD_COUNT) continue // the stand-in stays a tick more
                    come += real
                }
                m.mark(true, other.index, stamp); gone++
                continue
            }
            if (real != null) { each.set(real); other = real }
            if (drops(observer, other)) { m.mark(true, other.index, stamp); gone++ }
        }
        val here = observer.location
        val newcomers = ArrayList<Player>()
        for (other in RegionManager.getLocalPlayers(here, MapDistance.RENDERING.distance)) {
            if (other === observer || !other.isActive || !other.location.withinDistance(here) || m.has(m.held, other.index, stamp) || other.isInvisible || content.minigame.stealingcreation.StealingCreationGame.hiddenFrom(observer, other)) { // academy: and keeps them hidden
                continue
            }
            m.mark(false, other.index, stamp) // academy: once: a player the search finds twice (listed in two chunks a moment) is added once
            newcomers += other
        }
        var room = 255 - (held.size - gone) - come.size
        if (newcomers.size <= room) return View(m, stamp, (if (come.isEmpty()) newcomers else come + newcomers).let { if (it.size > MAX_ADD_COUNT) it.subList(0, MAX_ADD_COUNT) else it })
        // academy: the few of each that can change places, picked in the order a sort by distance leaves them: sorting all who
        // want in and all it holds, every observer every tick, was most of a crowd's render (1,000 about the Grand
        // Exchange: 750 wanting in to each of 1,000 views)
        val adds = minOf(MAX_ADD_COUNT - come.size, newcomers.size)
        val nearest = firstByDistance(newcomers, here, adds, false, null, 0)
        if (adds > room) {
            for (far in firstByDistance(held, here, adds - room, true, m, stamp)) {
                if (room >= adds || far.location.getDistance(here) - nearest[room].location.getDistance(here) < EDGE) break
                m.mark(true, far.index, stamp)
                room++
            }
        }
        return View(m, stamp, nearest.subList(0, minOf(adds, room)).let { if (come.isEmpty()) it else come + it })
    }

    /** academy: the first [k] of [players] as a stable sort by their distance from [here] orders them (nearest first, or
     *  [farthest] first; players at one distance in the list's order), leaving out those [marks] has as gone. */
    private fun firstByDistance(players: List<Player>, here: Location, k: Int, farthest: Boolean, marks: Marks?, stamp: Int): List<Player> {
        val best = arrayOfNulls<Player>(k)
        val keys = IntArray(k)
        var count = 0
        for (p in players) {
            if (marks != null && marks.has(marks.gone, p.index, stamp)) continue
            val l = p.location
            val dx = l.x - here.x; val dy = l.y - here.y
            val key = if (farthest) -(dx * dx + dy * dy) else dx * dx + dy * dy // the distance's square orders as the distance does
            if (count == k && (k == 0 || key >= keys[k - 1])) continue
            var i = if (count < k) count++ else k - 1
            while (i > 0 && keys[i - 1] > key) { keys[i] = keys[i - 1]; best[i] = best[i - 1]; i-- }
            keys[i] = key; best[i] = p
        }
        @Suppress("UNCHECKED_CAST")
        return java.util.Arrays.asList(*best).subList(0, count) as List<Player>
    }

    /** academy: whether [observer]'s view lets go of [other], one of its local players, this render (and a Stealing
     *  Creation fog bank hides who stands in it); BandwidthBudgetTest's accounting reads it too. */
    @JvmStatic
    fun drops(observer: Player, other: Player): Boolean =
        !other.isActive && !stands(other) || !other.location.withinDistance(observer.location, MapDistance.RENDERING.distance + EDGE) || other.properties.isTeleporting || other.isInvisible ||
            content.minigame.stealingcreation.StealingCreationGame.hiddenFrom(observer, other)

    /** academy: whether [other] is on the other server of an update, and stands here for those who have them in view (platform.relay.Passage). */
    private fun stands(other: Player) = !other.isActive && other.standsTill > GameWorld.ticks

    /** academy: each render thread's packet and mask buffers, reused: two fresh 64 KB buffers a player a tick were most of
     *  a crowded render's allocation. */
    private val SCRATCH = ThreadLocal.withInitial { IoBuffer(-1, PacketHeader.SHORT) to IoBuffer(-1, PacketHeader.NORMAL) }

    /** academy: the bits' last byte padded with zeros, as a fresh buffer's were (a bit write keeps the bits after it, and
     *  a reused buffer's are the last packet's), then byte access. */
    @JvmStatic
    fun byteAccess(buffer: IoBuffer) {
        val pad = (8 - (buffer.bitPosition and 7)) and 7
        if (pad != 0) buffer.putBits(pad, 0)
        buffer.setByteAccess()
    }

    /** academy: the bytes built in [scratch] as a packet of their own. */
    @JvmStatic
    fun packet(opcode: Int, scratch: IoBuffer): IoBuffer {
        val length = scratch.readableBytes()
        return IoBuffer(opcode, PacketHeader.SHORT, ByteBuffer.wrap(scratch.array().copyOf(length)).position(length) as ByteBuffer)
    }

    /** academy: the block options [player]'s updates take for [observer]: without the public chat its filter would
     *  hide (ChatFilter, which keeps the line for its chat box), and its look as a patch ([lookOptions]). */
    private fun options(observer: Player, player: Player, info: RenderInfo): Int =
        lookOptions(observer, player, info.getAppearanceStamp(player.index)) or if (observer !== player && ChatFilter.hides(observer, player)) UpdateMasks.NO_CHAT.also { if (info === observer.renderInfo) ChatFilter.keep(observer, player) } else 0

    /** academy: the client's capability letter for look patches (UpdateMasks.lookPatch, the client's AcademyLook). */
    const val LOOK_PATCHES = 'L'

    /** academy: [UpdateMasks.LOOK_PATCH] when [observer]'s client takes look patches and holds the look before [player]'s
     *  current one; an older client always gets the whole look. */
    @JvmStatic
    @JvmOverloads
    fun lookOptions(observer: Player, player: Player, held: Long = observer.renderInfo.getAppearanceStamp(player.index)): Int =
        if (player.updateMasks.patchesLook(held) && observer.session?.clientInfo?.capabilities?.indexOf(LOOK_PATCHES) ?: -1 >= 0) UpdateMasks.LOOK_PATCH else 0 // academy: the rare test first: the capabilities' scan was a tenth of a render, asked for every pair

    /**
     * Renders a local player.
     * @param player The player we're updating for.
     * @param other The player.
     * @param buffer The buffer.
     * @param flags The update flags buffer.
     */
    private fun renderLocalPlayer(player: Player, other: Player, buffer: IoBuffer, flags: IoBuffer, info: RenderInfo) {
        val options = options(player, other, info)
        if (other.walkingQueue.runDir != -1) {
            buffer.putBits(1, 1) // Updating
            buffer.putBits(2, 2) // Sub opcode
            buffer.putBits(1, 1)
            buffer.putBits(3, other.walkingQueue.walkDir)
            buffer.putBits(3, other.walkingQueue.runDir)
            flagMaskUpdate(player, other, buffer, flags, options, info)
        } else if (other.walkingQueue.walkDir != -1) {
            buffer.putBits(1, 1) // Updating
            buffer.putBits(2, 1) // Sub opcode
            buffer.putBits(3, other.walkingQueue.walkDir)
            flagMaskUpdate(player, other, buffer, flags, options, info)
        } else if (other.updateMasks.isUpdateRequired(options)) {
            buffer.putBits(1, 1)
            buffer.putBits(2, 0)
            writeMaskUpdates(player, other, flags, UpdateMasks.NORMAL or options, info)
        } else {
            buffer.putBits(1, 0)
        }
    }

    /**
     * Adds a local player.
     * @param player The player.
     * @param other The player to add.
     * @param info The render info of the player.
     * @param buffer The buffer.
     * @param flags The flag based buffer.
     */
    private fun addLocalPlayer(player: Player, other: Player, info: RenderInfo, buffer: IoBuffer, flags: IoBuffer) {
        buffer.putBits(INDEX_BITS, other.index)
        var offsetX = other.location.x - player.location.x
        var offsetY = other.location.y - player.location.y
        if (offsetY < 0) {
            offsetY += 32
        }
        if (offsetX < 0) {
            offsetX += 32
        }
        val options = options(player, other, info)
        val appearance = info.getAppearanceStamp(other.index) != other.updateMasks.appearanceStamp
        val update = appearance || other.updateMasks.isUpdateRequired(options) || other.updateMasks.hasSynced()
        buffer.putBits(1, if (update) 1 else 0)
        buffer.putBits(5, offsetX)
        buffer.putBits(3, other.direction.ordinal)
        buffer.putBits(1, if (other.properties.isTeleporting) 1 else 0)
        buffer.putBits(5, offsetY)
        info.localPlayers.add(other)
        if (update) {
            if (appearance) {
                info.setAppearanceStamp(other.index, other.updateMasks.appearanceStamp)
            }
            writeMaskUpdates(player, other, flags, (if (appearance) UpdateMasks.SYNCED else UpdateMasks.SYNCED_NO_APPEARANCE) or options, info)
        }
    }

    /**
     * Updates the local player's client position.
     * @param local The local player.
     * @param buffer The i/o buffer.
     * @param flags The update flags buffer.
     */
    private fun updateLocalPosition(local: Player, buffer: IoBuffer, flags: IoBuffer, info: RenderInfo, fresh: Boolean) {
        if (fresh || local.playerFlags.isUpdateSceneGraph || local.properties.isTeleporting) {
            buffer.putBits(1, 1) // Updating
            buffer.putBits(2, 3) // Sub opcode
            buffer.putBits(7, local.location.getSceneY(local.playerFlags.lastSceneGraph))
            buffer.putBits(1, if (fresh || local.properties.isTeleporting) 1 else 0)
            buffer.putBits(2, local.location.z)
            if (fresh) { // academy: a watcher's first: its player's whole look, as a login's first update has it
                buffer.putBits(1, 1)
                writeMaskUpdates(local, local, flags, UpdateMasks.SYNCED, info)
            } else flagMaskUpdate(local, local, buffer, flags, 0, info)
            buffer.putBits(7, local.location.getSceneX(local.playerFlags.lastSceneGraph))
        } else {
            renderLocalPlayer(local, local, buffer, flags, info)
        }
    }

    /** The mask flag and, when [player] has a block for [local] with [options], the block. */
    private fun flagMaskUpdate(local: Player, player: Player, buffer: IoBuffer, maskBuffer: IoBuffer, options: Int, info: RenderInfo) {
        if (player.updateMasks.isUpdateRequired(options)) {
            buffer.putBits(1, 1)
            writeMaskUpdates(local, player, maskBuffer, UpdateMasks.NORMAL or options, info)
        } else {
            buffer.putBits(1, 0)
        }
    }

    /** [player]'s block [variant] (UpdateMasks.writeShared) for [local]. */
    private fun writeMaskUpdates(local: Player, player: Player, flags: IoBuffer, variant: Int, info: RenderInfo) {
        player.updateMasks.writeShared(local, flags, variant)
        // academy: a look changed in view is one this observer holds: a later re-add need not send it again
        if (variant and 3 == UpdateMasks.NORMAL && player.updateMasks.appearanceChanged) info.setAppearanceStamp(player.index, player.updateMasks.appearanceStamp)
    }
}
