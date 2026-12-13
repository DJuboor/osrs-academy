package core.game.world.update

import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.player.Player
import core.game.world.update.flag.UpdateFlag
import core.game.world.update.flag.context.HitMark
import core.game.world.update.flag.*
import core.net.packet.IoBuffer
import core.net.packet.PacketHeader
import core.api.*
import core.tools.*
import java.util.concurrent.atomic.AtomicBoolean

class UpdateMasks (val owner: Entity) {
    var appearanceStamp: Long = 0
    private val type = EFlagType.of (owner)
    // academy: the chat's and the look's flag and slot, looked up once: each lookup boxed its key into a HashMap, several a
    // pair of players a render
    private val chatPresence = EntityFlags.getPresenceFlag(type, EntityFlag.Chat)
    private val chatOrdinal = EntityFlags.getOrdinal(type, EntityFlag.Chat)
    private val appearancePresence = EntityFlags.getPresenceFlag(type, EntityFlag.Appearance)
    private val updating = AtomicBoolean()
    private var presenceFlags = 0
    private var syncedPresenceFlags = 0
    private val elements = arrayOfNulls<MaskElement?>(SIZE)
    private val syncedElements = arrayOfNulls<MaskElement?>(SIZE)
    private data class MaskElement (val encoder: EFlagProvider, val context: Any?)

    @JvmOverloads
    fun register(flag: EntityFlag, context: Any?, sync: Boolean = false) : Boolean {
        var synced = sync
        var provider = EntityFlags.getFlagFor (type, flag)
        if (provider == null) {
            logWithStack(this::class.java, Log.ERR, "Tried to use flag ${flag.name} which is not available for ${type.name} in this revision.")
            return false
        }
        if (updating.get())
            return false
        if (flag == EntityFlag.Appearance) {
            // academy: the look its observers hold until now, the base a look patch changes (writeLook); a look never sent
            // (two changes in a tick) leaves the base as it was
            if (lookStamp == appearanceStamp) { if (lookExact) { baseStamp = lookStamp; baseBytes = lookBytes } else { baseStamp = 0; baseBytes = null } }
            appearanceStamp = STAMPS.incrementAndGet() // academy: a count, not the clock: two looks in one millisecond had one stamp
            synced = true
        }
        if (synced) {
            syncedElements[provider.ordinal] = MaskElement (provider, context)
            syncedPresenceFlags = syncedPresenceFlags or provider.presenceFlag
        }
        elements[provider.ordinal] = MaskElement (provider, context)
        presenceFlags = presenceFlags or provider.presenceFlag
        if (flag == EntityFlag.Chat && context is core.game.world.update.flag.context.ChatMessage) platform.beta.Recorder.chat(context.player, context.text) // academy: Beta's recordings hear everyone's public chat, bots' too
        return true
    }

    /**
     * Unregisters a synced update mask.
     * @param maskData The mask data.
     * @return `True` if the mask got removed.
     */
    fun unregisterSynced(ordinal: Int): Boolean {
        if (syncedElements[ordinal] != null) {
            syncedPresenceFlags = syncedPresenceFlags and syncedElements[ordinal]!!.encoder.presenceFlag.inv()
            syncedElements[ordinal] = null
            return true
        }
        return false
    }

    /**
     * Writes the flags.
     * @param p The player.
     * @param e The entity to update.
     * @param buffer The buffer to write on.
     */
    @JvmOverloads
    fun write(p: Player?, e: Entity?, buffer: IoBuffer, options: Int = 0) {
        val skip = skipped(options)
        var maskData = presenceFlags and skip.inv()
        if (maskData >= 0x100) {
            maskData = maskData or if (e is Player) 0x10 else 0x8
            buffer.put(maskData).put(maskData shr 8)
        } else {
            buffer.put(maskData)
        }
        for (i in elements.indices) {
            val element = elements[i]
            if (element == null || element.encoder.presenceFlag and skip != 0) continue
            if (element.encoder.flag == EntityFlag.Appearance) writeLook(buffer, element, p!!, options) else element.encoder.writeToDynamic(buffer, element.context, p!!)
        }
    }

    /**
     * Writes the update masks on synchronization.
     * @param p The player.
     * @param e The entity to update.
     * @param buffer The buffer to write on.
     * @param appearance If the appearance mask should be written.
     */
    @JvmOverloads
    fun writeSynced(p: Player?, e: Entity?, buffer: IoBuffer, appearance: Boolean, options: Int = 0) {
        val skip = skipped(options)
        var maskData = presenceFlags and skip.inv()
        var synced = syncedPresenceFlags
        if (!appearance && synced and appearancePresence != 0) {
            synced = synced and appearancePresence.inv()
        }
        maskData = maskData or synced
        if (maskData >= 0x100) {
            maskData = maskData or if (e is Player) 0x10 else 0x8
            buffer.put(maskData).put(maskData shr 8)
        } else {
            buffer.put(maskData)
        }
        for (i in elements.indices) {
            var element = elements[i]
            if (element == null) {
                element = syncedElements[i]
                if (!appearance && element != null && element.encoder.flag == EntityFlag.Appearance) {
                    continue
                }
            }
            if (element == null || element.encoder.presenceFlag and skip != 0) continue
            if (element.encoder.flag == EntityFlag.Appearance) writeLook(buffer, element, p!!, options) else element.encoder.writeToDynamic(buffer, element.context, p!!)
        }
    }

    /** academy: the look last encoded ([lookBytes]: the flag's bytes, its size and the look) and its stamp; [lookExact]
     *  while every encoding of that stamp came out the same (a look's bytes can follow the player's state without a new
     *  stamp, and then its observers may hold different bytes). [baseStamp] and [baseBytes]: the look before the
     *  current one, as its observers hold it, when exact. */
    private var lookStamp = 0L
    private var lookBytes: ByteArray? = null
    private var lookExact = false
    private var baseStamp = 0L
    private var baseBytes: ByteArray? = null

    /** academy: the look last encoded, as the flag's bytes (what an observer that got it holds). */
    val lastLook: ByteArray? get() = lookBytes

    /** academy: whether an observer holding the look stamped [held] can be sent the current look as a patch of it. */
    fun patchesLook(held: Long): Boolean = held != 0L && held == baseStamp && baseBytes != null

    /**
     * academy: the appearance flag's bytes, as its encoder writes them, or with [LOOK_PATCH] a patch of the look before
     * ([baseBytes]) for an observer that holds it and takes patches (PlayerRenderer.lookOptions): [lookPatch]. A full
     * look is written when the patch would not be smaller.
     */
    private fun writeLook(buffer: IoBuffer, element: MaskElement, observer: Player, options: Int) {
        val scratch = LOOK_SCRATCH.get().clear()
        element.encoder.writeToDynamic(scratch, element.context, observer)
        val bytes = scratch.array().copyOf(scratch.readableBytes())
        if (lookStamp != appearanceStamp) { lookStamp = appearanceStamp; lookBytes = bytes; lookExact = true }
        else if (!bytes.contentEquals(lookBytes)) lookExact = false
        val base = baseBytes
        if (options and LOOK_PATCH != 0 && base != null) {
            val patch = lookPatch(base, bytes)
            if (patch.size < bytes.size) { buffer.put(patch); return }
        }
        buffer.put(bytes)
    }

    /** academy: this frame's encoded blocks by variant ([NORMAL], [SYNCED], [SYNCED_NO_APPEARANCE], each with or
     *  without [NO_CHAT] and [LOOK_PATCH]), made by the first observer that needs one and copied by the rest; [frame]
     *  says which render they belong to. */
    private val blocks = arrayOfNulls<ByteArray>(16)
    private var blocksFrame = -1L
    private var blocksPerObserver = false

    /**
     * academy: writes the block [write] ([NORMAL]) or [writeSynced] (with or without the appearance) would write for
     * [observer], encoded once a render and shared by every observer: the update's masks were re-encoded for each of
     * them (an appearance, a chat's compression), most of a crowded tick. A block with a flag drawn relative to its
     * observer (a player's forced movement) is encoded for each. Safe from the render's threads: the lock covers the
     * encoding, which reads the entity and prepares its appearance (Appearance.prepareBodyData).
     */
    fun writeShared(observer: Player, buffer: IoBuffer, variant: Int) {
        val block = synchronized(this) {
            if (blocksFrame != frame) {
                blocks.fill(null)
                blocksFrame = frame
                blocksPerObserver = perObserver() // academy: once a render, not for each observer
            }
            if (blocksPerObserver) {
                encode(observer, buffer, variant)
                return
            }
            blocks[variant] ?: SCRATCH.get().let { s ->
                s.clear()
                encode(observer, s, variant)
                s.array().copyOf(s.readableBytes())
            }.also { blocks[variant] = it }
        }
        buffer.put(block)
    }

    private fun encode(observer: Player, buffer: IoBuffer, variant: Int) = when (variant and 3) {
        NORMAL -> write(observer, owner, buffer, variant)
        else -> writeSynced(observer, owner, buffer, variant and 3 == SYNCED, variant)
    }

    /** academy: the presence flags [options] leave out of a block: the chat for [NO_CHAT]. */
    private fun skipped(options: Int) = if (options and NO_CHAT != 0) chatPresence else 0

    /** academy: whether a [NORMAL] block with [options] has anything in it. */
    fun isUpdateRequired(options: Int): Boolean = presenceFlags and skipped(options).inv() != 0

    /** academy: this tick's public chat, if any. */
    val chat: core.game.world.update.flag.context.ChatMessage?
        get() = if (chatOrdinal < 0) null else elements[chatOrdinal]?.context as? core.game.world.update.flag.context.ChatMessage

    private fun perObserver(): Boolean {
        for (i in elements.indices) {
            if (elements[i]?.encoder?.perObserver == true || syncedElements[i]?.encoder?.perObserver == true) return true
        }
        return false
    }

    /**
     * Adds the dynamic update flags.
     * @param entity The entity.
     */
    fun prepare(entity: Entity) {
        val handler = entity.impactHandler
        for (i in 0..1) {
            if (handler.impactQueue.peek() == null) {
                break
            }
            val impact = handler.impactQueue.poll()
            registerHitUpdate(entity, impact, i == 1)
        }
        updating.set(true)
    }

    /**
     * Registers the hit update for the given [Impact].
     * @param e The entity.
     * @param impact The impact to update.
     * @param secondary If the hit update is secondary.
     */
    private fun registerHitUpdate(e: Entity, impact: ImpactHandler.Impact, secondary: Boolean): HitMark {
        val mark = HitMark(impact.amount, impact.type.ordinal, e)
        register(if (secondary) EntityFlag.SecondaryHit else EntityFlag.PrimaryHit, mark)
        return mark
    }

    /**
     * Resets the update masks.
     */
    /** academy: this tick's flags with their contexts, read by the live page's feed (platform.live.Feed) before [reset]. */
    fun academyFlags(): List<Pair<EntityFlag, Any?>> = elements.filterNotNull().map { it.encoder.flag to it.context }

    /** academy: the context of a synced flag (whom or where it faces) as a new observer gets it, or null; for the live map. */
    fun academySynced(flag: EntityFlag): Any? = syncedElements.firstOrNull { it?.encoder?.flag == flag }?.context

    fun reset() {
        for (i in elements.indices) {
            elements[i] = null
        }
        presenceFlags = 0
        updating.set(false)
    }

    fun isUpdating(): Boolean {
        return updating.get()
    }

    /**
     * Checks if an update is required.
     * @return `True` if so.
     */
    val isUpdateRequired: Boolean
        get() = presenceFlags != 0

    /** academy: whether this tick's flags carry the appearance (its observers then hold the look of [appearanceStamp]). */
    val appearanceChanged: Boolean
        get() = presenceFlags and appearancePresence != 0

    /**
     * Checks if synced update masks have been registered.
     * @return `True` if so.
     */
    fun hasSynced(): Boolean {
        return syncedPresenceFlags != 0
    }

    companion object {
        /**
         * The amount of update masks.
         */
        const val SIZE = 11

        /** academy: [writeShared]'s variants: this tick's flags, or an entity added to a view with its synced ones (with
         *  its appearance, or without for an observer that holds it already). */
        const val NORMAL = 0
        const val SYNCED = 1
        const val SYNCED_NO_APPEARANCE = 2

        /** academy: a variant's option: the block without this tick's public chat, for an observer whose chat filter
         *  would not show it (PlayerRenderer.hidesChat). */
        const val NO_CHAT = 4

        /** academy: a variant's option: the look as a patch of the one before, for an observer that holds that one and
         *  whose client takes patches (writeLook). */
        const val LOOK_PATCH = 8

        private val LOOK_SCRATCH = ThreadLocal.withInitial { IoBuffer(-1, PacketHeader.NORMAL) }

        /**
         * academy: [look] (an appearance flag's bytes: its size, plus 128, then the look) as a patch of [base]: 128 (a size
         * of 0, which no look has), how many of the look's bytes the two share at the start, how many of [base]'s it
         * drops after them, how many it puts in their place, and those bytes; the shared end stays after them
         * (the client's AcademyLook.patch).
         */
        @JvmStatic
        fun lookPatch(base: ByteArray, look: ByteArray): ByteArray {
            val a = base.size - 1
            val b = look.size - 1
            var start = 0
            while (start < minOf(a, b, 255) && base[1 + start] == look[1 + start]) start++
            var end = 0
            while (end < minOf(a, b) - start && base[base.size - 1 - end] == look[look.size - 1 - end]) end++
            val dropped = a - start - end
            val put = b - start - end
            val out = ByteArray(4 + put)
            out[0] = 128.toByte()
            out[1] = start.toByte()
            out[2] = dropped.toByte()
            out[3] = put.toByte()
            System.arraycopy(look, 1 + start, out, 4, put)
            return out
        }

        /** academy: the render [writeShared]'s blocks belong to, moved on by each ([nextFrame]): the game thread's only. */
        @Volatile @JvmStatic var frame = 0L
            private set

        @JvmStatic fun nextFrame() { frame++ }

        private val SCRATCH = ThreadLocal.withInitial { IoBuffer(-1, PacketHeader.NORMAL) }

        /** academy: the looks registered so far, every player's: a look's stamp (0 is none yet, which no observer holds). */
        private val STAMPS = java.util.concurrent.atomic.AtomicLong()
    }
}
