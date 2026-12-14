package platform.rl

import core.ServerConstants
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.system.config.NPCSpawner
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.impl.MultiwayCombatZone
import core.game.world.repository.Repository
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * A play area: a world started with `play_area = "<name>"` (or a list of names) under [world] holds only what lies
 * inside those areas of the map, named in `data/academy/play-areas.json` (how to add one: platform/rl/README.md). Everything
 * the engine does inside runs its own code paths, so an agent trained there meets the game it meets in a full world.
 *
 * - NPC and item spawns outside every area are not made at boot (NPCSpawner, GroundSpawnLoader), so nothing outside
 *   ticks; an episode's reset makes what a full world's reset makes (frozen unless a player is near), so it draws from
 *   the generators alike (Episodes.resetArea). Regions load only where a player stands or looks, and a player cannot
 *   walk or teleport out.
 * - The systems no area needs are not started (TickListeners and global pulses: [keeps]).
 * - An area marked `copies` can be instanced: [copy] k is the area's regions copied by the engine's own instancing
 *   (DynamicRegion, as Pest Control and the Fight Caves use) to a free part of the map, with the area's spawns made there
 *   and its own fence, so many independent fights or runs share one world without seeing each other (a duel pair a copy).
 *   An area whose content names its own tiles is not copyable (a God Wars boss reads its chamber from where it stands:
 *   GodwarsBossNPC moves its chamber with it in a copy). Multi-combat the source holds a rectangle in goes with it.
 */
object PlayArea {
    /** A rectangle of tiles on one plane, inclusive. */
    class Rect(val x1: Int, val y1: Int, val x2: Int, val y2: Int, val z: Int) {
        fun has(l: Location) = l.z == z && l.x in x1..x2 && l.y in y1..y2
        fun shift(dx: Int, dy: Int) = Rect(x1 + dx, y1 + dy, x2 + dx, y2 + dy, z)
        fun borders() = ZoneBorders(x1, y1, x2, y2, z)
    }

    class Area(val name: String, val rects: List<Rect>, val copies: Boolean, val keep: List<String>, val note: String) {
        fun has(l: Location) = rects.any { it.has(l) }
        /** The whole regions the rectangles lie in, as the engine copies them: [x0, x1] x [y0, y1] in region units. */
        val regionX = IntRange(rects.minOf { it.x1 } shr 6, rects.maxOf { it.x2 } shr 6)
        val regionY = IntRange(rects.minOf { it.y1 } shr 6, rects.maxOf { it.y2 } shr 6)
    }

    /** One instance of an area: its tiles are the original's moved by (dx, dy). */
    class Copy(val area: Area, val dx: Int, val dy: Int) {
        val rects = area.rects.map { it.shift(dx, dy) }
        fun at(l: Location): Location = l.transform(dx, dy, 0)
        /** The regions the copy lies in (its area's, moved by whole regions). */
        val regions: Set<Int> = area.regionX.flatMap { x -> area.regionY.map { y -> ((x + (dx shr 6)) shl 8) or (y + (dy shr 6)) } }.toSet()
        /** The NPCs made in this copy from its area's spawns (an episode's reset makes them again: [respawn]). */
        val npcs = ArrayList<core.game.node.entity.npc.NPC>()
    }

    /** The registry, data/academy/play-areas.json. */
    val registry: Map<String, Area> by lazy { read(File(ServerConstants.DATA_PATH, "academy/play-areas.json")) }

    @Suppress("UNCHECKED_CAST")
    internal fun read(f: File): Map<String, Area> {
        val areas = (JSONParser().parse(f.readText()) as JSONObject)["areas"] as Map<String, Any?>
        return areas.entries.associate { (k, v) ->
            val a = v as JSONObject
            val rects = (a["rects"] as JSONArray).map { r -> (r as JSONArray).map { (it as Number).toInt() }.let { Rect(it[0], it[1], it[2], it[3], it.getOrElse(4) { 0 }) } }
            k.toString() to Area(k.toString(), rects, a["copies"] == true, (a["keep"] as? JSONArray)?.map { it.toString() } ?: emptyList(), a["note"]?.toString() ?: "")
        }
    }

    private val configured: List<String> by lazy {
        val t = ServerConfigParser.tomlData ?: return@lazy emptyList()
        (runCatching { t.getList<String>("world.play_area") }.getOrNull() ?: listOfNotNull(runCatching { t.getString("world.play_area") }.getOrNull()))
            .filter { it.isNotBlank() }
    }
    /** Tests switch the areas here; null leaves them to the config. */
    @Volatile var forced: List<String>? = null
    val names: List<String> get() = forced ?: configured
    @JvmStatic val on: Boolean get() = names.isNotEmpty()
    fun areas(): List<Area> = names.map { registry[it] ?: throw IllegalStateException("play_area: no area named $it in data/academy/play-areas.json (${registry.keys.joinToString()})") }

    private val copies = LinkedHashMap<Pair<String, Int>, Copy>()

    /**
     * The TickListeners a play-area world runs, by simple class name: the agent layer (AgentLayer, which also runs the
     * RL layer's work), its travel (NavTicker), the live layer's health watch (LiveLayer) and graves (a death in a boss
     * room leaves one), and those an area names in `keep`. The rest (shops' restocking, telemetry, the content board's
     * progress, the minigames' lobbies and clocks, revenants, shooting stars, impling and fishing-spot movers, Discord)
     * act on places and people outside every area. The live page's feed and fight recorder (Feed, Fights) are off too:
     * nothing watches a play-area world.
     */
    val KEEP = setOf("AgentLayer", "NavTicker", "LiveLayer", "GraveController")
    @JvmStatic fun keeps(name: String): Boolean = !on || name in KEEP || areas().any { name in it.keep }

    /** Whether a spawn at [l] is made in this world: everywhere in a full world; in a play-area world, inside an area
     *  that is not copied (a copied area's spawns are made in each copy instead, and its original stands empty). */
    @JvmStatic fun spawns(l: Location): Boolean = !on || areas().any { !it.copies && it.has(l) }

    /** Whether [l] lies in an area of this world that is copied (its spawns are made in the copies, not there). */
    @JvmStatic fun copied(l: Location): Boolean = on && areas().any { it.copies && it.has(l) }

    /** npc_spawns.json, read once for the copies. */
    private val spawnList: List<NPCSpawner.Spawn> by lazy { NPCSpawner.spawns() }

    private fun populate(c: Copy) {
        for (s in spawnList) if (c.area.has(s.location)) c.npcs.add(NPCSpawner.Spawn(s.id, c.at(s.location), s.walks, s.direction).spawn())
    }

    /** Every copy's NPCs removed but those of copies in the regions [held] (another set's), game thread: an episode's
     *  reset, before [respawn] makes them again. */
    fun clearCopies(held: Set<Int> = emptySet()) {
        for (c in copies.values) if (c.regions.none { it in held }) { c.npcs.forEach(::remove); c.npcs.clear() }
    }

    /** The regions of area [name]'s copies [keys] made so far. */
    fun regions(name: String, keys: Collection<Int>): Set<Int> = keys.flatMapTo(HashSet()) { copies[name to it]?.regions ?: emptySet() }

    /** [npc] out of the world for good, as an episode's reset removes its area's (no respawn left pending). */
    private fun remove(npc: core.game.node.entity.npc.NPC) {
        npc.isRespawn = false
        npc.clear()
        Repository.npcs.remove(npc)
        Repository.removeRenderableNPC(npc)
    }

    /** Spawn [s] made again in every copy of an area that holds it but those in the regions [held], copies in the order
     *  they were made (game thread). */
    fun respawn(s: NPCSpawner.Spawn, held: Set<Int> = emptySet()) {
        for (c in copies.values) if (c.area.has(s.location) && c.regions.none { it in held }) c.npcs.add(NPCSpawner.Spawn(s.id, c.at(s.location), s.walks, s.direction).spawn())
    }

    /**
     * Copy [k] of area [name], made on first ask (game thread): the area's regions copied by DynamicRegion to a free part of
     * the map and kept loaded (permanent), the area's NPC spawns made there with their own AI, and the copy fenced. The
     * same k gives the same copy for the world's life. An area that is not `copies` has only itself: copy 0 at (0, 0).
     */
    fun copy(name: String, k: Int): Copy {
        val area = registry[name] ?: throw IllegalArgumentException("no play area $name")
        if (!area.copies) return copies.getOrPut(name to 0) { fence(area.rects); Copy(area, 0, 0) }
        return copies.getOrPut(name to k) {
            val x0 = area.regionX.first shl 6; val y0 = area.regionY.first shl 6
            val regions = DynamicRegion.create(ZoneBorders(x0, y0, (area.regionX.last + 1) shl 6, (area.regionY.last + 1) shl 6))
            for (r in regions) r.isPermanent = true
            val base = regions.minByOrNull { it.getX() * 4096 + it.getY() }!!
            val c = Copy(area, (base.getX() shl 6) - x0, (base.getY() shl 6) - y0)
            // the engine's copy brings along the NPCs standing in the source's regions at that moment
            // (DynamicRegion.replaceChunk), as they are and kept by nobody: they go, the area's and the rest of its regions'
            // (a play-area world's reset makes the spawns around an area, the God Wars followers beside Graardor's chamber),
            // and the area's spawns are made fresh
            val ids = regions.map { it.id }.toSet()
            for (n in Repository.npcs.toTypedArray()) if (n.location.regionId in ids) remove(n)
            // a rectangle that lies wholly in the source's multi-combat keeps it in the copy (the God Wars Dungeon's: a boss
            // and its minions fight together), before the NPCs are made so they stand in it from the start
            for ((r, cr) in area.rects.zip(c.rects)) if (multi(r)) MultiwayCombatZone.getInstance().register(cr.borders())
            populate(c)
            fence(c.rects)
            c
        }
    }

    /** Whether [r] lies wholly in the multi-combat zone where the map holds it. */
    private fun multi(r: Rect): Boolean = Location.create(r.x1, r.y1, r.z).region.regionZones.any { z ->
        z.zone === MultiwayCombatZone.getInstance() && z.borders.insideBorder(r.x1, r.y1, r.z) && z.borders.insideBorder(r.x2, r.y2, r.z) }

    /** Copy [c]'s spawns made again, its last ones removed (game thread: one task's reset of its own copy). */
    fun repopulate(c: Copy) { c.npcs.forEach(::remove); c.npcs.clear(); populate(c) }

    private var fenced = false
    /** Fences this world's areas that are not copied, once (game thread; env_reset calls it): a copyable area is fenced
     *  copy by copy as [copy] makes them. */
    fun ready() {
        if (fenced || !on) return
        fenced = true
        for (a in areas()) if (!a.copies) copy(a.name, 0)
    }

    /** Fences [rects]: a player in them cannot walk out of them, nor teleport but by force (a fixture's placing). */
    private fun fence(rects: List<Rect>) {
        fences.addAll(rects)
        val zone = Fence(rects)
        ZoneBuilder.configure(zone)
        for (r in rects) zone.register(r.borders())
    }

    /** Every fenced rectangle of this world, copies' too. */
    private val fences = ArrayList<Rect>()

    /** What a player leaving an area by a way a fence does not stop (a door, a ladder) is marked with: the tick. A fixture
     *  placing a player from one area into another (boss_gwd's next general's chamber) is no leaving: it lands in a fence. */
    const val LEFT = "rl:left-play-area"

    private class Fence(val rects: List<Rect>) : MapZone("play area ${rects.first().x1},${rects.first().y1}", true) {
        override fun move(e: Entity, from: Location, to: Location): Boolean = e !is Player || rects.any { it.has(to) }
        override fun teleport(e: Entity, type: Int, node: core.game.node.Node?): Boolean = e !is Player || type == -1
        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player && !logout && fences.none { it.has(e.location) }) e.setAttribute(LEFT, core.game.world.GameWorld.ticks)
            return super.leave(e, logout)
        }
    }

    /** Whether [p] left its play area since its episode began (Env ends the episode). */
    fun left(p: Player): Boolean = p.getAttribute<Int?>(LEFT, null) != null
}
