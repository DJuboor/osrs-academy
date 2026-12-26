package core.game.world.map

import core.api.log
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.zone.ZoneBorders
import core.tools.Log
import core.tools.RandomFunction
import org.rs09.consts.Components
import java.util.*
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Manages the regions.
 * @author Emperor
 */
object RegionManager {
    /**
     * The region cache mapping.
     */
    private val REGION_CACHE: MutableMap<Int, Region> = RegionCache() // academy: read without the lock (forId, the pathfinder's every tile)
    @JvmStatic val CLIPPING_FLAGS = FlagTable(-1) // academy: ints, not boxed Integers (each tile's flag its own object), found by arrays (FlagTable)
    @JvmStatic val PROJECTILE_FLAGS = FlagTable(0)

    /** academy: REGION_CACHE's regions in an array by id as well, kept by its put and remove: forId runs for every tile the
     *  pathfinder reads, and the map's lookup (a boxed key, its hash and node) was the largest part of a search. */
    private val REGIONS = java.util.concurrent.atomic.AtomicReferenceArray<Region?>(65536)

    private class RegionCache : java.util.concurrent.ConcurrentHashMap<Int, Region>() {
        override fun put(key: Int, value: Region): Region? = super.put(key, value).also { if (key ushr 16 == 0) REGIONS.set(key, value) }
        override fun remove(key: Int): Region? = super.remove(key).also { if (key ushr 16 == 0) REGIONS.set(key, null) }
    }

    private val LOCK = ReentrantLock()
    private val BANKS = setOf(Components.BANK_V2_MAIN_762, Components.BANK_DEPOSIT_BOX_11)

    /**
     * Gets the region for the given region id.
     * @param regionId The region id.
     * @return The region.
     */
    @JvmStatic
    fun forId(regionId: Int): Region {
        if (regionId ushr 16 == 0) REGIONS.get(regionId)?.let { return it } // academy: a region already made needs no lock (the pathfinder asks for every tile)
        // academy: no region is made or kept past the map's 256 by 256 (an x or y from 16384 up is negative in a Location):
        // a client's coordinates made and kept one for any id, a duplicate of a real map square's
        else return Region(0, 0)
        REGION_CACHE[regionId]?.let { return it }
        if (LOCK.tryLock() || LOCK.tryLock(10000, TimeUnit.MILLISECONDS)) {
            var region = REGION_CACHE[regionId]
            if (region == null) {
                region = Region((regionId shr 8) and 0xFF, regionId and 0xFF)
                REGION_CACHE[regionId] = region
            }
            LOCK.unlock()
            return REGION_CACHE[regionId]!!
        }
        log(this::class.java, Log.ERR, "UNABLE TO OBTAIN LOCK WHEN GETTING REGION BY ID. RETURNING BLANK REGION.")
        return Region(0, 0)
    }

    /**
     * Applies a function to all active regions
     */
    @JvmStatic
    fun apply(callback: (r: Region) -> Unit) {
        if (LOCK.tryLock() || LOCK.tryLock(10000,TimeUnit.MILLISECONDS)) {
            for (r in REGION_CACHE.values) {
                if (r.isActive) {
                    callback(r)
                }
            }
            LOCK.unlock()
        }
    }

    /**
     * Gets the clipping flag.
     * @param z The plane.
     * @param x The absolute x-coordinate.
     * @param y The absolute y-coordinate.
     * @return The clipping flags.
     */
    @JvmStatic
    fun getClippingFlag(z: Int, x: Int, y: Int): Int = clippingFlag(z, x, y, false)

    /**
     * Gets the clipping flag.
     * @param loc The location.
     * @param projectile Clipping flags or projectile flags.
     */
    @JvmStatic
    fun getClippingFlag(loc: Location, projectile: Boolean = false) : Int = clippingFlag(loc.z, loc.x, loc.y, projectile)

    /** academy: a tile's flag from its coordinates, with no Location or Pair made: the pathfinder reads one for every tile it
     *  tries, and those allocations and the region lookup's lock were most of a bot-heavy tick. */
    private fun clippingFlag(z: Int, x: Int, y: Int, projectile: Boolean): Int {
        val region = forId((x shr 6 shl 8) or (y shr 6))
        Region.load(region)
        if (!region.isHasFlags) {
            return -1
        }
        // Index by absChunkX and absChunkY coordinates; these give the position of the chunk on the world map. Together with chunkOffsetX and chunkOffsetY, they identify individual tiles.
        return getFlags((z shl 22) or ((x shr 3) shl 11) or (y shr 3), projectile)[(x and 7) * 8 + (y and 7)]
    }

    /** academy: each region's count of changes to its clipping (a flag set or cleared; the region loaded, unloaded, added or
     *  dropped), so work done against the map is known still good while the counts of the regions it read stand still
     *  (core.game.interaction.PathPrefetch). */
    private val clipEpochs = IntArray(65536)

    /** academy: region [regionId]'s clipping changed (see [clipEpochs]). */
    @JvmStatic fun clipChanged(regionId: Int) { clipEpochs[regionId and 0xffff]++ }

    /** academy: each region's count of changes to the region itself (loaded, unloaded, added, dropped, a chunk of it put in
     *  place): what a player's kept view of its chunks stands on (MapChunkRenderer), which a tree felled in it does not move. */
    private val regionEpochs = IntArray(65536)

    /** academy: region [regionId] itself changed (see [regionEpochs]), and its clipping with it. */
    @JvmStatic fun regionChanged(regionId: Int) { regionEpochs[regionId and 0xffff]++; clipEpochs[regionId and 0xffff]++ }

    /** academy: [regionEpochs] of the regions under tiles [x0]..[x1], [y0]..[y1], summed. */
    @JvmStatic fun regionEpoch(x0: Int, y0: Int, x1: Int, y1: Int): Long {
        var sum = 0L
        for (rx in (x0 shr 6)..(x1 shr 6)) for (ry in (y0 shr 6)..(y1 shr 6)) sum += regionEpochs[((rx shl 8) or ry) and 0xffff]
        return sum
    }

    /** academy: the change counts of the regions under tiles [x0]..[x1], [y0]..[y1], summed: it moves when any of them changes. */
    @JvmStatic fun clipEpoch(x0: Int, y0: Int, x1: Int, y1: Int): Long {
        var sum = 0L
        for (rx in (x0 shr 6)..(x1 shr 6)) for (ry in (y0 shr 6)..(y1 shr 6)) sum += clipEpochs[((rx shl 8) or ry) and 0xffff]
        return sum
    }

    /** academy: [getClippingFlag] for a thread other than the game thread, while the game thread waits: reads only, so
     *  [UNREADY] where the game thread's read would create or load a region (and -1 where it would add a chunk's flags). */
    @JvmStatic
    fun peekClippingFlag(z: Int, x: Int, y: Int): Int {
        val id = (x shr 6 shl 8) or (y shr 6)
        val region = REGIONS.get(id) ?: REGION_CACHE[id] ?: return UNREADY
        if (!region.isLoaded) return UNREADY
        if (!region.isHasFlags) return -1
        return CLIPPING_FLAGS[(z shl 22) or ((x shr 3) shl 11) or (y shr 3)]?.get((x and 7) * 8 + (y and 7)) ?: -1
    }

    /** [peekClippingFlag]'s answer for a tile it cannot read without changing the map. */
    const val UNREADY = Int.MIN_VALUE

    private fun getFlagIndex(absChunkX: Int, absChunkY: Int, z: Int, chunkOffsetX: Int, chunkOffsetY: Int) : Pair<Int, Int> {
        return Pair((z shl 22) or (absChunkX shl 11) or absChunkY, (chunkOffsetX * 8) + chunkOffsetY)
    }

    @JvmStatic
    fun getFlags(chunkId: Int, projectile: Boolean) : IntArray {
        return if (projectile)
            PROJECTILE_FLAGS.getOrMake(chunkId)
        else
            CLIPPING_FLAGS.getOrMake(chunkId)
    }

    /**
     * Gets the water variant of a tile's clipping flag
     * Essentially strips the landscape flag off a tile and keeps other flags, and makes normally walkable tiles unwalkable.
     * @author Ceikry
     */
    @JvmStatic
    fun getWaterClipFlag(z: Int, x: Int, y: Int): Int {
        return getWaterClipFlag(Location(x, y, z))
    }

    /**
     * Gets the water variant of a tile's clipping flag
     * Essentially strips the landscape flag off a tile and keeps other flags, and makes normally walkable tiles unwalkable.
     */
    @JvmStatic
    fun getWaterClipFlag(loc: Location): Int {
        val flag = getClippingFlag(loc)
        return if (!isClipped(loc)) {
            flag or 0x100
        } else flag and 0x200000.inv()
    }

    /**
     * Checks if the tile is part of the landscape.
     * @param loc The location.
     * @return `True` if so.
     */
    @JvmStatic
    fun isLandscape(loc: Location): Boolean {
        val region = forId(loc.regionId)
        Region.load(region)
        if (!region.isHasFlags) {
            return false
        }
        if (loc.chunk.flags.landscape == null) {
            return false
        }
        return loc.chunk.flags.landscape[loc.chunkOffsetX][loc.chunkOffsetY]
    }

    /**
     * Adds a clipping flag.
     * @param z The plane.
     * @param x The absolute x-coordinate.
     * @param y The absolute y-coordinate.
     * @param projectile If the flag is being set for projectile pathfinding.
     * @param flag The clipping flag.
     */
    @JvmStatic
    fun addClippingFlag(z: Int, x: Int, y: Int, projectile: Boolean, flag: Int) {
        return addClippingFlag(Location(x, y, z), projectile, flag)
    }

    /**
     * Adds a clipping flag.
     * @param loc The location.
     * @param projectile If the flag is being set for projectile pathfinding.
     * @param flag The clipping flag.
     */
    @JvmStatic
    fun addClippingFlag(loc: Location, projectile: Boolean, flag: Int) {
        val region = forId(loc.regionId)
        Region.load(region)
        if (!region.isHasFlags) {
            return
        }
        if (projectile) {
            loc.chunk.projectileFlags.flag(loc.chunkOffsetX, loc.chunkOffsetY, flag)
        } else {
            loc.chunk.flags.flag(loc.chunkOffsetX, loc.chunkOffsetY, flag)
        }
    }

    /**
     * Removes a clipping flag.
     * @param z The plane.
     * @param x The absolute x-coordinate.
     * @param y The absolute y-coordinate.
     * @param projectile If the flag is being set for projectile pathfinding.
     * @param flag The clipping flag.
     */
    @JvmStatic
    fun removeClippingFlag(z: Int, x: Int, y: Int, projectile: Boolean, flag: Int) {
        return removeClippingFlag(Location(x, y, z), projectile, flag)
    }

    /**
     * Removes a clipping flag.
     * @param loc The location.
     * @param projectile If the flag is being set for projectile pathfinding.
     * @param flag The clipping flag.
     */
    @JvmStatic
    fun removeClippingFlag(loc: Location, projectile: Boolean, flag: Int) {
        val region = forId(loc.regionId)
        Region.load(region)
        if (!region.isHasFlags) {
            return
        }
        if (projectile) {
            loc.chunk.projectileFlags.unflag(loc.chunkOffsetX, loc.chunkOffsetY, flag)
        } else {
            loc.chunk.flags.unflag(loc.chunkOffsetX, loc.chunkOffsetY, flag)
        }
    }

    /**
     * Gets the projectile flag.
     * @param z The plane.
     * @param x The absolute x-coordinate.
     * @param y The absolute y-coordinate.
     * @return The clipping flags.
     */
    @JvmStatic
    fun getProjectileFlag(z: Int, x: Int, y: Int): Int {
        return getClippingFlag(Location(x, y, z), true)
    }

    /**
     * Checks if teleport is permitted.
     * @param loc The Location.
     * @return If teleport is permitted.
     */
    @JvmStatic
    fun isTeleportPermitted(loc: Location): Boolean {
        if (!isLandscape(loc)) {
            return false
        }
        val flag = getClippingFlag(loc)
        return flag and 0x12c0102 == 0 || flag and 0x12c0108 == 0 || flag and 0x12c0120 == 0 || flag and 0x12c0180 == 0
    }

    /**
     * Checks if the location has any clipping flags.
     * @param loc The location.
     * @return `True` if a clipping flag disables access for this location.
     */
    @JvmStatic
    fun isClipped(loc: Location): Boolean {
        if (!isLandscape(loc)) {
            return true
        }
        val flag = getClippingFlag(loc)
        return flag and 0x12c0102 != 0 || flag and 0x12c0108 != 0 || flag and 0x12c0120 != 0 || flag and 0x12c0180 != 0
    }

    /**
     * Gets the spawn location of a node.
     * @param owner the owner.
     * @param node the node.
     * @return the location.
     */
    @JvmStatic
    fun getSpawnLocation(owner: Player?, node: Node?): Location? {
        if (owner == null || node == null) {
            return null
        }
        // academy: a tile with no wall between it and the owner first, so a called familiar doesn't land behind one
        var walled: Location? = null
        outer@ for (i in 0..7) {
            val dir = Direction.get(i)
            var stepX = dir.stepX
            var stepY = dir.stepY
            // For objects that are larger than 1, the below corrects for the fact that their origin is on the SW tile
            if (dir.stepX < 0) {
                stepX -= (node.size() - 1)
            }
            if (dir.stepY < 0) {
                stepY -= (node.size() - 1)
            }
            if (owner.size() > 1) { //e.g. if you used ::pnpc to morph yourself into a large NPC
                if (dir.stepX > 0) {
                    stepX += (owner.size() - 1)
                }
                if (dir.stepY > 0) {
                    stepY += (owner.size() - 1)
                }
            }
            val l = owner.location.transform(stepX, stepY, 0)
            // Check if ALL target tiles are unclipped
            for (x in 0 until node.size()) {
                for (y in 0 until node.size()) {
                    if (!isTeleportPermitted(l.transform(x, y, 0))) {
                        continue@outer
                    }
                }
            }
            if (!core.game.node.entity.combat.CombatSwingHandler.isProjectileClipped(l, owner, false)) { // academy: see above
                if (walled == null) walled = l
                continue@outer
            }
            return l
        }
        return walled // academy: see above
    }

    /**
     * Gets the scenery on the current location.
     * @param l The location.
     * @return The scenery, or `null` if no object was found.
     */
    @JvmStatic
    fun getObject(l: Location): Scenery? {
        return getObject(l.x, l.y, l.z)
    }

    /**
     * Gets the scenery on the current absolute coordinates.
     * @param x The x-coordinate.
     * @param y The y-coordinate.
     * @param z The height.
     * @return The scenery, or `null` if no object was found.
     */
    @JvmStatic
    fun getObject(x: Int, y: Int, z: Int): Scenery? {
        return getObject(x, y, z, -1, -1)
    }

    /**
     * Gets the object on the given absolute coordinates.
     * @param x The x-coordinate.
     * @param y The y-coordinate.
     * @param z The height.
     * @param objectId The object id. May be -1, which means 'any'.
     * @param type The scenery type. May be -1, which means 'any'.
     * @return The scenery, or `null` if no object was found.
     */
    @JvmStatic
    fun getObject(x: Int, y: Int, z: Int, objectId: Int = -1, type: Int = -1): Scenery? {
        val loc = Location(x, y, z)
        // academy: off the map (a ladder's twin looked for 6400 tiles away, below y 0) is no scenery, and forId would
        // make and load a throwaway region for it at every tile the planner looks at while it builds at boot
        if (loc.regionId ushr 16 != 0) return null
        return objectIn(forId(loc.regionId), loc, objectId, type)
    }

    /** academy: the region of [regionId] if one has been made, making none: what a packet's coordinates look up (the
     *  regions about a player are made by their view; a far x/y from a client made and kept a region a packet). */
    @JvmStatic fun peek(regionId: Int): Region? = if (regionId ushr 16 == 0) REGIONS.get(regionId) else null

    /** academy: [getObject] in a region already made ([peek]); null where none is. */
    @JvmStatic
    fun peekObject(x: Int, y: Int, z: Int, objectId: Int = -1, type: Int = -1): Scenery? {
        val region = peek(((x shr 6) shl 8) or (y shr 6)) ?: return null
        return objectIn(region, Location(x, y, z), objectId, type)
    }

    /** academy: [getRegionChunk] of a region already made ([peek]); null where none is. */
    @JvmStatic
    fun peekRegionChunk(l: Location): RegionChunk? = peek(((l.x shr 6) shl 8) or (l.y shr 6))?.chunks?.get(l.chunkX)?.get(l.chunkY)?.get(l.z)

    private fun objectIn(region: Region, loc: Location, objectId: Int, type: Int): Scenery? {
        Region.load(region)
        val chunk = region.chunks[loc.chunkX][loc.chunkY][loc.z]
        val index = chunk.getIndex(loc.chunkOffsetX, loc.chunkOffsetY, objectId, type)
        if (index == -1) {
            return null
        }
        val obj = chunk.objects[loc.chunkOffsetX][loc.chunkOffsetY][index]
        if (obj != null && !obj.isRenderable) {
            return null
        }
        return obj
    }

    /**
     * Gets a region chunk.
     * @param l The location.
     * @return The region chunk.
     */
    @JvmStatic
    fun getRegionChunk(l: Location): RegionChunk {
        val regionId = ((l.x shr 6) shl 8) or (l.y shr 6)
        return forId(regionId).chunks[l.chunkX][l.chunkY][l.z]
    }

    /**
     * Moves the entity from the current chunk to the new one.
     * @param entity The entity.
     */
    @JvmStatic
    fun move(entity: Entity, src: Location?, dst: Location) {
        // academy: a bank is used where it was opened: a teleport (more than a run's two tiles) does not take the window along
        if (entity is Player && src != null && !src.withinDistance(dst, 2) && entity.interfaceManager.opened?.id in BANKS) entity.interfaceManager.close()
        if (src?.chunk != dst.chunk) {
            when (entity) {
                // academy: a player logged out keeps ticking until the tick's end (the renderable list drops it at its sync); a
                // teleport it still had pending put it into a chunk it was never taken out of again (BotLogoutTest)
                is Player -> if (entity.isActive) {
                    val player = entity.asPlayer()
                    val sameRegion = src?.region == dst.region
                    if (src != null && sameRegion) {
                        src.chunk.removePlayer(player)
                        dst.chunk.addPlayer(player)
                        playersChanged(src); playersChanged(dst)
                    } else {
                        if (src != null) {
                            src.chunk.removePlayer(player)
                            src.region.tolerances.remove(player.name)
                            playersChanged(src)
                        }
                        dst.chunk.addPlayer(entity)
                        playersChanged(dst)
                        dst.region.tolerances[entity.asPlayer().name] = platform.clock.GameClock.millis() // academy: game clock
                    }
                }
                is NPC -> {
                    src?.chunk?.remove(entity)
                    // A familiar can be dismissed with a teleport still queued.
                    // Its final movement must leave it out of the spatial index.
                    if (entity.isActive) dst.chunk.add(entity)
                }
                else -> log(this::class.java, Log.ERR, "Tried to move an Entity that was neither Player nor NPC, but $entity of class ${entity.javaClass}! It tried to move from $src to $dst.")
            }
        }
        entity.zoneMonitor.updateLocation(entity.walkingQueue.footPrint)
    }

    /**
     * Gets local entities. You never call the below function directly (it's inlined); instead, you use one of the typed helpers defined directly below this function.
     * @param location the location.
     * @param distance the distance.
     * @return the list.
     */
    private inline fun<reified T: Entity> getLocalEntitiesOfType(location: Location, distance: Int): List<T> {
        if (!platform.rl.Lockstep.on) return localEntities(location, distance, T::class.java.isAssignableFrom(Player::class.java), T::class.java.isAssignableFrom(NPC::class.java))
        val entities: ArrayList<T> = ArrayList(20)
        val radius = (distance / 8) + 1
        // academy: the per-chunk gather, not localEntities' one-pass filter: that one keeps the same entities in the same
        // order yet moved the kernel's lair and seat goldens (kq.txt, seat_specials.txt), cause not found, so the RL
        // kernel is held to this one
        for (cx in (location.absChunkX - radius)..(location.absChunkX + radius)) {
            for (cy in (location.absChunkY - radius)..(location.absChunkY + radius)) {
                val chunk = Location(cx shl 3, cy shl 3, location.z).chunk
                if (T::class.java.isAssignableFrom(Player::class.java)) {
                    entities.addAll(chunk.players.filterIsInstance<T>())
                }
                if (T::class.java.isAssignableFrom(NPC::class.java)) {
                    entities.addAll(chunk.npcs.filterIsInstance<T>())
                }
            }
        }
        val b = ZoneBorders(location.x - distance, location.y - distance, location.x + distance, location.y + distance)
        return entities.filter { b.insideBorder(it.location.x, it.location.y) }
    }
    /** academy: the list of players of the chunk under [l] changed: its bit in its region's [Region.playerChunks] follows
     *  it (set while the list holds anyone). Whoever adds a player to a chunk's list or takes one out calls this. */
    @JvmStatic fun playersChanged(l: Location) {
        val region = l.region
        val bit = 1L shl (l.chunkX * 8 + l.chunkY)
        if (region.chunks[l.chunkX][l.chunkY][l.z].players.isEmpty()) region.playerChunks[l.z] = region.playerChunks[l.z] and bit.inv()
        else region.playerChunks[l.z] = region.playerChunks[l.z] or bit
    }

    /**
     * academy: the entities [getLocalEntitiesOfType] gathers, in its order (chunk by chunk west to east, then south to north; a
     * chunk's players, then its NPCs; those inside the square), read from the regions already made with nothing made for a
     * chunk: the gather above makes a Location and a list for each chunk and finds (or makes) its region, and a boss looking
     * for a target 64 tiles about it asks for 361 chunks a tick: a tenth of the tick thread at 2,000 characters with 333
     * boss rooms (WorldScaleBenchTest). A search for players alone looks only in the chunks its regions mark as
     * having one ([Region.playerChunks]): 361 chunks read cold, 1,665 bosses a tick, were still a fifth of the tick
     * thread at 10,000. Not in a lockstep world: the RL kernel's goldens are held to the gather above.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <T : Entity> localEntities(location: Location, distance: Int, players: Boolean, npcs: Boolean): List<T> {
        val out = ArrayList<T>(20)
        val radius = (distance / 8) + 1
        val z = location.z
        val x0 = location.x - distance; val x1 = location.x + distance
        val y0 = location.y - distance; val y1 = location.y + distance
        var regionId = -1
        var chunks: Array<Array<Array<RegionChunk>>>? = null
        var occupied = -1L // the region's chunks to look in: for players alone, those with a player (Region.playerChunks)
        for (cx in (location.absChunkX - radius)..(location.absChunkX + radius)) {
            for (cy in (location.absChunkY - radius)..(location.absChunkY + radius)) {
                if (cx < 0 || cy < 0 || cx >= 2048 || cy >= 2048) continue // off the map: nobody stands there
                val id = ((cx shr 3) shl 8) or (cy shr 3)
                if (id != regionId) {
                    regionId = id
                    val region = REGIONS.get(id)
                    chunks = region?.chunks
                    occupied = if (region == null) 0L else if (npcs) -1L else region.playerChunks[z]
                }
                if (occupied and (1L shl ((cx and 7) * 8 + (cy and 7))) == 0L) continue
                val chunk = chunks?.get(cx and 7)?.get(cy and 7)?.get(z) ?: continue
                // by index: an iterator a chunk was a twelfth of a crowded world's garbage
                if (players) { val ps = chunk.players; for (i in 0 until ps.size) { val p = ps[i]; val l = p.location; if (l.x in x0..x1 && l.y in y0..y1) out.add(p as T) } }
                if (npcs) { val ns = chunk.npcs; for (i in 0 until ns.size) { val n = ns[i]; val l = n.location; if (l.x in x0..x1 && l.y in y0..y1) out.add(n as T) } }
            }
        }
        return out
    }

    @JvmStatic fun getLocalEntities(location: Location, distance: Int) = getLocalEntitiesOfType<Entity>(location, distance)
    @JvmStatic fun getLocalPlayers(location: Location, distance: Int) = getLocalEntitiesOfType<Player>(location, distance)
    @JvmStatic fun getLocalNPCs(location: Location, distance: Int) = getLocalEntitiesOfType<NPC>(location, distance)
    @JvmStatic fun getLocalPlayers(location: Location): List<Player> = getLocalPlayers(location, MapDistance.RENDERING.distance)
    @JvmStatic fun getLocalNPCs(location: Location): List<NPC> = getLocalNPCs(location, MapDistance.RENDERING.distance)

    /**
     * Gets a random teleport location in the radius around the given location.
     * @param location The centre location.
     * @param radius The radius.
     * @return A random teleport location.
     */
    @JvmStatic
    fun getTeleportLocation(location: Location, radius: Int): Location {
        var radius = radius
        var mod = radius shr 1
        if (mod == 0) {
            mod++
            radius--
        }
        return getTeleportLocation(location.transform(-mod, -mod, 0), mod + radius, mod + radius)
    }

    /**
     * Gets a random teleport location in the radius around the given location.
     * @param location The centre location.
     * @return A random teleport location.
     */
    @JvmStatic
    fun getTeleportLocation(location: Location, areaX: Int, areaY: Int): Location {
        var destination = location
        var x: Int = RandomFunction.random(1 + areaX)
        var y: Int = RandomFunction.random(1 + areaY)
        var count = 0
        while (!isTeleportPermitted(location.transform(x, y, 0).also { destination = it })) {
            x = RandomFunction.random(1 + areaX)
            y = RandomFunction.random(1 + areaY)
            if (count++ >= areaX * 2) {
                //This would be able to keep looping for several seconds otherwise (this actually happens).
                x = 0
                while (x < areaX + 1) {
                    y = 0
                    while (y < areaY + 1) {
                        if (isTeleportPermitted(location.transform(x, y, 0).also { destination = it })) {
                            return destination
                        }
                        y++
                    }
                    x++
                }
                break
            }
        }
        return destination
    }

    /**
     * Gets an npc near a location.
     * @param id the id,
     * @param distance the distance.
     * @return the npc.
     */
    @JvmStatic
    fun getNpc(location: Location, id: Int, distance: Int): NPC? {
        val npcs: List<NPC> = getLocalNPCs(location, distance)
        for (n in npcs) {
            if (n.id == id) {
                return n
            }
        }
        return null
    }

    @JvmStatic
    fun addRegion(id: Int, region: Region){
        if(lock.tryLock() || LOCK.tryLock(10000, TimeUnit.MILLISECONDS)) {
            REGION_CACHE[id] = region
            regionChanged(id)
            LOCK.unlock()
        }
    }

    @JvmStatic
    fun removeRegion(id: Int) {
        if (lock.tryLock() || LOCK.tryLock(10000, TimeUnit.MILLISECONDS)) {
            val r = REGION_CACHE.remove(id)
            r?.flagInactive(true)
            regionChanged(id)
            LOCK.unlock()
        }
    }

    /** academy: drops [region] if it is the one held for its id, with no unload (a copy that unloaded itself:
     *  DynamicRegion.flagInactive), so its id names no copy that is gone. */
    @JvmStatic
    fun forget(region: Region) {
        if (REGION_CACHE[region.id] !== region) return
        LOCK.lock()
        try {
            if (REGION_CACHE[region.id] === region) { REGION_CACHE.remove(region.id); regionChanged(region.id) }
        } finally { LOCK.unlock() }
    }

    /**
     * Gets the regionCache.
     * @return The regionCache.
     */
    val regionCache: Map<Int, Region>
       @JvmStatic get(){
            return REGION_CACHE
       }

    val lock: ReentrantLock
        @JvmStatic get() = LOCK
}
