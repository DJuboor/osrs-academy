import content.minigame.stealingcreation.StealingCreationBarriers
import content.minigame.stealingcreation.StealingCreationGame
import core.cache.Cache
import core.cache.misc.buffer.ByteBufferUtils
import core.cache.def.impl.SceneryDefinition
import core.game.component.Component
import core.game.component.InterfaceType
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.player.link.InterfaceManager
import core.game.node.item.GroundItem
import core.game.node.scenery.Scenery
import core.game.system.config.XteaParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.MapDistance
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import core.game.world.update.MapChunkRenderer
import core.game.world.update.UpdateSequence
import java.nio.ByteBuffer

/**
 * What [player]'s client shows of the world, worked out from the packets he is sent alone and held against what the
 * server has: a test that reads server state passes while the player was never told. Decoded as the client's Protocol,
 * LoginManager.loadRegion and ChangeLocRequest do: the scene (a map square's own scenery, or an instance's from the
 * templates the packet names), each change to it, ground items, NPCs, other players and where he stands himself; and the
 * windows, overlays, tabs, chatbox and hint arrows open on his screen.
 *
 * [watch] puts it on a mock player; from then each TestUtils.advanceTicks checks it ([check]) and [found] keeps what it
 * finds. [differences] is the comparison itself, after any tick. With -Dclient.view every mock player of every test is
 * watched ([sweeping]), and what is found goes to target/clientview-<test class>.txt.
 *
 * It holds tiles on the player's own plane, the only one the server updates. It does not see animations, graphics,
 * timing within a tick, what is drawn inside an interface but the open overlay's text and hidden parts, varps and the scenery they change, or how anything looks.
 */
class ClientView(val player: Player) {
    enum class Side { NOT_SHOWN, STILL_SHOWN, SHOWN_WRONG }

    /** [what] (and for a moving entity its index) at [tile]; [detail] says what each side has. */
    data class Difference(val what: String, val id: Int, val tile: Location?, val side: Side, val index: Int = -1, val detail: String = "") {
        /** The same difference a tick on: an entity's whatever tile it has walked to. */
        val key: List<Any?> get() = if (index >= 0) listOf(what, index, side) else listOf(what, id, tile, side)
        override fun toString() = "$what $id ${tile?.let { "at $it " } ?: ""}${side.name.lowercase().replace('_', ' ')}${if (detail.isEmpty()) "" else " ($detail)"}"
    }

    private class Loc(val id: Int, val type: Int, val rotation: Int) {
        val layer = LAYERS[type]
        fun same(o: Scenery) = o.id == id && o.type == type && o.rotation == rotation
        override fun toString() = "$id type $type turned $rotation"
    }
    private class Pile(val id: Int, var amount: Int)
    private class Body(var id: Int, var x: Int, var y: Int)

    // the scene: its south-west tile, each plane's scenery as the map has it, and an instance's chunk table
    private var zoneX = -1; private var zoneY = -1
    private val originX get() = (zoneX - 6) * 8
    private val originY get() = (zoneY - 6) * 8
    private var chunks: IntArray? = null
    private var map = arrayOfNulls<ArrayList<Loc>>(4 * SCENE * SCENE)
    private var plane = 0
    private var x = -1; private var y = -1

    /** The chunks whose scenery agreed at the last look, by south-west tile, with a sum of what the server held. */
    private val agreed = HashMap<Int, Long>()

    /** Changes to the scenery, by tile and layer: null for one taken away. */
    private val changed = HashMap<Long, Loc?>()
    private val piles = HashMap<Int, ArrayList<Pile>>()

    /** The tiles and ids where one of several piles of unlike size was taken away: the packet names the id alone and the
     *  client takes the first, so what is left may show another's size. The protocol's own limit: only their count is held. */
    private val mixed = HashSet<Pair<Int, Int>>()
    private val npcs = HashMap<Int, Body>()
    private var npcList = ArrayList<Int>()
    private val people = HashMap<Int, Body>()
    private var peopleList = ArrayList<Int>()

    /** The frame, what is open in it by place (frame and child), and the hint arrows by slot. */
    private var pane = 0
    private val windows = HashMap<Int, Int>()

    /** What is written in an interface's components, by its id and then the component's: its text, and whether it is hidden. The client drops
     *  it as the interface leaves the screen (InterfaceList.unload); [said] keeps what the server wrote for as long as it has the overlay open. */
    private val written = HashMap<Int, HashMap<Int, Any>>()
    private val said = HashMap<Int, HashMap<Int, Any>>()
    private val hints = HashMap<Int, List<Int>>()

    private fun tile(z: Int, x: Int, y: Int) = z shl 28 or (x shl 14) or y
    private fun location(tile: Int) = Location.create(tile shr 14 and 0x3fff, tile and 0x3fff, tile ushr 28)
    private fun inScene(x: Int, y: Int) = x - originX in 0 until SCENE && y - originY in 0 until SCENE

    // ---- the client's side: each packet as it comes

    fun read(opcode: Int, payload: ByteArray) {
        val b = In(payload)
        when (opcode) {
            REBUILD -> rebuild(b)
            REBUILD_INSTANCE -> rebuildInstance(b)
            PLAYERS -> players(b)
            NPCS -> npcs(b)
            WINDOW_PANE -> pane = b.ig2add()
            INTERFACE_OPEN -> { b.g1(); val at = b.mg4(); b.g2(); val id = b.g2(); windows.put(at, id)?.let { if (it != id) written.remove(it) } }
            INTERFACE_CLOSE -> { b.g2(); windows.remove(b.g4())?.let { written.remove(it) } }
            TEXT -> { val at = b.mg4(); write(at, TEXT, b.string()) }
            HIDDEN -> { val hidden = b.g1neg() == 1; b.g2(); write(b.ig4(), HIDDEN, hidden) }
            HINT -> { val flags = b.g1(); val type = flags and 63; b.g1()
                if (type == 0) hints.remove(flags shr 6) else hints[flags shr 6] = if (type == 1 || type == 10) listOf(type, b.g2()) else listOf(2, b.g2(), b.g2()) }
            ZONE_CLEAR -> { val cx = b.g1(); clearZone(cx, b.g1neg()) }
            ZONE -> { val cy = b.g1add(); val cx = b.g1sub(); while (b.left > 0) zoneUpdate(b, cx, cy) }
            ZONE_FOLLOWS -> { val cx = b.g1neg(); val cy = b.g1(); while (b.left > 0) zoneUpdate(b, cx, cy) }
        }
    }

    private fun write(at: Int, kind: Int, value: Any) {
        for (m in listOf(written, said)) m.getOrPut(at ushr 16) { HashMap() }[kind shl 16 or (at and 0xffff)] = value
    }

    private fun rebuild(b: In) {
        val sceneX = b.g2add()
        b.skip(b.left - 7)
        val z = b.g1sub(); val zx = b.g2(); val zy = b.g2add(); val sceneY = b.g2add()
        load(z, zx, zy, sceneX, sceneY, null)
    }

    private fun rebuildInstance(b: In) {
        val sceneX = b.ig2add(); val zx = b.ig2add(); val z = b.g1sub(); val sceneY = b.ig2add()
        val table = IntArray(4 * 13 * 13) { if (b.bits(1) == 1) b.bits(26) else -1 }
        b.endBits()
        b.skip(b.left - 2)
        load(z, zx, b.g2(), sceneX, sceneY, table)
    }

    /** LoginManager.loadRegion: a rebuild about the same zone with the same chunks is skipped; what is left of the new scene goes. */
    private fun load(z: Int, zx: Int, zy: Int, sceneX: Int, sceneY: Int, table: IntArray?) {
        if (zx == zoneX && zy == zoneY && table.contentEquals(chunks)) return
        zoneX = zx; zoneY = zy; chunks = table; plane = z
        x = originX + sceneX; y = originY + sceneY
        map = arrayOfNulls(4 * SCENE * SCENE)
        agreed.clear()
        for (p in 0..3) for (cx in 0 until 13) for (cy in 0 until 13) {
            val from = if (table != null) table[(p * 13 + cx) * 13 + cy] else p shl 24 or (zx - 6 + cx shl 14) or (zy - 6 + cy shl 3)
            if (from == -1) continue
            for ((tx, ty, loc) in template(from)) {
                val sx = cx * 8 + tx; val sy = cy * 8 + ty
                if (sx in 0 until SCENE && sy in 0 until SCENE) ((p * SCENE + sx) * SCENE + sy).let { i -> (map[i] ?: ArrayList<Loc>(2).also { l -> map[i] = l }) += loc }
            }
        }
        piles.keys.removeIf { !inScene(it shr 14 and 0x3fff, it and 0x3fff) }
        changed.keys.removeIf { k -> (k shr 2).toInt().let { !inScene(it shr 14 and 0x3fff, it and 0x3fff) } }
    }

    private fun clearZone(cx: Int, cy: Int) {
        agreed.remove(tile(plane, originX + cx, originY + cy))
        for (dx in 0 until 8) for (dy in 0 until 8) {
            val t = tile(plane, originX + cx + dx, originY + cy + dy)
            piles.remove(t)
            for (layer in 0..3) changed.remove(t.toLong() shl 2 or layer.toLong())
        }
    }

    private fun zoneUpdate(b: In, cx: Int, cy: Int) {
        fun at(coords: Int, act: (Int) -> Unit) {
            val sx = cx + (coords shr 4 and 7); val sy = cy + (coords and 7)
            if (sx < SCENE && sy < SCENE) act(tile(plane, originX + sx, originY + sy))
        }
        fun change(packed: Int, coords: Int, id: Int?) = at(coords) { t ->
            agreed.remove(tile(plane, originX + cx, originY + cy))
            changed[t.toLong() shl 2 or LAYERS[packed shr 2].toLong()] = id?.let { Loc(it, packed shr 2, packed and 3) }
        }
        when (val op = b.g1()) {
            LOC_DEL -> { val packed = b.g1neg(); change(packed, b.g1(), null) }
            LOC_ADD -> { val packed = b.g1add(); val c = b.g1(); change(packed, c, b.g2add()) }
            OBJ_REVEAL -> { val id = b.ig2(); val c = b.g1(); val n = b.g2add(); at(c) { piles.getOrPut(it) { ArrayList(1) } += Pile(id, n) } }
            OBJ_DEL -> { val c = b.g1sub(); val id = b.g2() and 0x7fff
                at(c) { t -> piles[t]?.let { s ->
                    if (s.filter { it.id == id }.distinctBy { it.amount }.size > 1) mixed += t to id
                    s.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { s.removeAt(it) }
                    if (s.none { it.id == id }) mixed -= t to id
                    if (s.isEmpty()) piles.remove(t)
                } } }
            OBJ_COUNT -> { val c = b.g1(); val id = b.g2() and 0x7fff; val was = b.g2(); val n = b.g2()
                at(c) { t -> piles[t]?.firstOrNull { it.id == id && it.amount == was }?.amount = n } }
            LOC_ANIM -> b.skip(4)
            SPOTANIM -> b.skip(6)
            SOUND -> b.skip(5)
            PROJECTILE -> b.skip(15)
            else -> error("zone update $op, which ClientView does not know")
        }
    }

    private fun Body.step(dir: Int) { x += STEP_X[dir]; y += STEP_Y[dir] }

    private fun players(b: In) {
        if (b.bits(1) == 1) when (b.bits(2)) {
            1 -> { step(b.bits(3)); b.bits(1) }
            2 -> { if (b.bits(1) == 1) { step(b.bits(3)); step(b.bits(3)) } else step(b.bits(3)); b.bits(1) }
            3 -> { val sy = b.bits(7); b.bits(1); plane = b.bits(2); b.bits(1); x = originX + b.bits(7); y = originY + sy }
        }
        peopleList = held(b, peopleList, people) {}
        while (b.bitsLeft >= 14) {
            val index = b.bits(14)
            if (index == 16383) break
            b.bits(1)
            val dx = b.bits(5).let { if (it > 15) it - 32 else it }
            b.bits(3); b.bits(1)
            val dy = b.bits(5).let { if (it > 15) it - 32 else it }
            people[index] = Body(index, x + dx, y + dy); peopleList.add(index)
        }
        people.keys.retainAll(peopleList.toSet())
    }

    private fun step(dir: Int) { x += STEP_X[dir]; y += STEP_Y[dir] }

    /** The entities the client holds, each kept, moved or let go as the packet says; [masked] gets those with a mask block. */
    private fun held(b: In, list: ArrayList<Int>, bodies: Map<Int, Body>, masked: (Int) -> Unit): ArrayList<Int> {
        val n = b.bits(8)
        check(n <= list.size) { "$n entities kept of ${list.size} held" }
        val out = ArrayList<Int>()
        for (i in 0 until n) {
            val index = list[i]; val body = bodies.getValue(index)
            if (b.bits(1) == 0) { out += index; continue }
            when (b.bits(2)) {
                0 -> { out += index; masked(index) }
                1 -> { out += index; body.step(b.bits(3)); if (b.bits(1) == 1) masked(index) }
                2 -> { out += index; if (b.bits(1) == 1) { body.step(b.bits(3)); body.step(b.bits(3)) } else body.step(b.bits(3)); if (b.bits(1) == 1) masked(index) }
            }
        }
        return out
    }

    fun npcTile(index: Int) = npcs[index]?.let { it.x to it.y }

    private fun npcs(b: In) {
        val masks = ArrayList<Int>()
        npcList = held(b, npcList, npcs) { masks += it }
        while (b.bitsLeft >= 27) {
            val index = b.bits(15)
            if (index == 32767) break
            b.bits(4)
            if (b.bits(1) == 1) masks += index
            val dy = b.bits(5).let { if (it > 15) it - 32 else it }
            val id = b.bits(14)
            val dx = b.bits(5).let { if (it > 15) it - 32 else it }
            if (dx == -16 && dy == -16 && id in 8720..8722) {
                val farY = b.bits(6).let { if (it > 31) it - 64 else it }
                val farX = b.bits(6).let { if (it > 31) it - 64 else it }
                npcs[index] = Body(id, x + farX, y + farY)
            } else npcs[index] = Body(id, x + dx, y + dy)
            npcList.add(index)
        }
        npcs.keys.retainAll(npcList.toSet())
        b.endBits()
        for (index in masks) {
            var flags = b.g1()
            if (flags and 0x8 != 0) flags += b.g1() shl 8
            if (flags and 0x40 != 0) b.skip(3)
            if (flags and 0x2 != 0) b.skip(2)
            if (flags and 0x10 != 0) b.skip(3)
            if (flags and 0x4 != 0) b.skip(2)
            if (flags and 0x80 != 0) b.skip(6)
            if (flags and 0x1 != 0) npcs.getValue(index).id = b.ig2()
            if (flags and 0x20 != 0) while (b.g1() != 0) { /* what it says */ }
            if (flags and 0x200 != 0) b.skip(4)
        }
        check(b.left == 0) { "${b.left} bytes of the NPC update unread" }
    }

    // ---- the server's side, and the two compared

    /** What the server has open for the player: each place with whatever may be drawn there. */
    private fun held(): Map<Int, List<Component>> {
        val m = player.interfaceManager
        val wide = m.isResizable
        return (listOf(m.opened, m.overlay, m.chatbox, m.singleTab) + m.tabs).filterNotNull().groupBy { c ->
            val type = c.definition.type
            c.definition.getWindowPaneId(wide) shl 16 or (c.definition.getChildId(wide) + if (type == InterfaceType.TAB) c.definition.tabIndex else 0)
        }
    }

    private fun interfaces(out: ArrayList<Difference>) {
        val m = player.interfaceManager
        if (pane != m.windowPaneId) out += Difference("frame", m.windowPaneId, null, Side.SHOWN_WRONG, detail = "shown $pane")
        val held = held()
        for ((at, cs) in held) if (cs.none { it.id == windows[at] })
            out += Difference("interface", cs.last().id, null, Side.NOT_SHOWN, detail = "in ${at shr 16}:${at and 0xffff}, the client has ${windows[at] ?: "nothing"}")
        // the places the interface manager opens things in: elsewhere content lays its own
        val places = InterfaceType.values().filter { it != InterfaceType.WINDOW_PANE && it != InterfaceType.TAB }
            .map { if (m.isResizable) it.resizablePaneId shl 16 or it.resizableChildId else it.fixedPaneId shl 16 or it.fixedChildId }.toSet()
        for (at in places) windows[at]?.let { id ->
            if (at !in held && id != InterfaceManager.DEFAULT_CHATBOX) out += Difference("interface", id, null, Side.STILL_SHOWN, detail = "in ${at shr 16}:${at and 0xffff}")
        }
        m.overlay?.id?.takeIf { it in windows.values }?.let { id ->
            for ((at, value) in said[id].orEmpty()) if (written[id]?.get(at) != value)
                out += Difference("overlay text", id, null, Side.NOT_SHOWN, detail = "component ${at and 0xffff} ${if (at shr 16 == TEXT) "reads" else "is hidden:"} $value")
        }
        val arrows = (0 until HintIconManager.MAXIMUM_SIZE).mapNotNull { player.hintIconManager.getIcon(it) }.associate { i ->
            i.slot to if (i.targetType == 1 || i.targetType == 10) listOf(i.targetType, i.index) else listOf(2, i.location.x, i.location.y) }
        for ((slot, a) in arrows) if (hints[slot] != a) out += Difference("hint arrow", slot, null, Side.NOT_SHOWN, detail = "$a, the client has ${hints[slot] ?: "nothing"}")
        for ((slot, a) in hints) if (slot !in arrows) out += Difference("hint arrow", slot, null, Side.STILL_SHOWN, detail = "$a")
    }

    /** Every difference between what the client shows and what the server holds that this player should see. */
    fun differences(): List<Difference> {
        val out = ArrayList<Difference>()
        val at = player.location
        if (x != at.x || y != at.y || plane != at.z) out += Difference("self", player.index, at, Side.SHOWN_WRONG, player.index, "shown at $x, $y, $plane")
        interfaces(out)
        if (zoneX < 0 || plane != at.z) return out // no scene yet, or all else is his plane's
        for (cx in 0 until 13) for (cy in 0 until 13) chunk(cx, cy, out)
        entities(out)
        return out
    }

    private fun chunk(cx: Int, cy: Int, out: ArrayList<Difference>) {
        val bx = originX + cx * 8; val by = originY + cy * 8
        val region = RegionManager.regionCache[(bx shr 6 shl 8) or (by shr 6)]
        val mine = player.location.region
        // an instance is drawn alone: whatever stands beside it, another's copy or the map, is black there
        if (chunks != null && (region !is DynamicRegion || region.borders != (mine as? DynamicRegion)?.borders)) return
        val held = region?.chunks?.get(bx shr 3 and 7)?.get(by shr 3 and 7)?.get(plane)
        if (region == null || region.isLoaded) {
            // a chunk that agreed, with nothing changed on either side since, is not gone through again
            val zone = tile(plane, bx, by)
            var sum = 1L
            if (held != null) for (dx in 0 until 8) for (dy in 0 until 8) for (o in held.getObjects(dx, dy)) sum = sum * 31 + if (o == null || !o.isRenderable) 0 else o.id * 128 + o.type * 4 + o.rotation + 1
            if (agreed[zone] != sum) {
                val before = out.size
                for (dx in 0 until 8) for (dy in 0 until 8) scenery(tile(plane, bx + dx, by + dy), held?.getObjects(dx, dy), held?.getStatObjects(dx, dy), out)
                if (out.size == before) agreed[zone] = sum
            }
        }
        items(bx, by, held, out)
    }

    private fun scenery(t: Int, held: Array<Scenery?>?, static: Array<Scenery?>?, out: ArrayList<Difference>) {
        val onMap = map[(plane * SCENE + (t shr 14 and 0x3fff) - originX) * SCENE + (t and 0x3fff) - originY]
        if (onMap == null && changed.isEmpty() && (held == null || held.all { it == null })) return
        val faces = held?.mapNotNull { o -> o?.takeIf { it.isRenderable }?.let { StealingCreationBarriers.faceFor(it, player) } } ?: emptyList()
        for (layer in 0..3) {
            val key = t.toLong() shl 2 or layer.toLong()
            val isChanged = key in changed; val change = changed[key]
            val map = onMap?.filter { it.layer == layer } ?: emptyList()
            // a change takes the place of the one thing the layer draws; a map tile with several there shows the rest still
            val shown = if (!isChanged) map else if (map.size > 1) map + listOfNotNull(change) else listOfNotNull(change)
            val here = faces.filter { LAYERS[it.type] == layer }
            for (o in here) if (shown.none { it.same(o) } && !drawnOver(o, here, shown) && !atTheEdge(o))
                out += Difference("scenery", o.id, location(t), Side.NOT_SHOWN, detail = "${Scenery(o.id, o.location, o.type, o.rotation)}, the client has ${shown.ifEmpty { "nothing" }}")
            for (s in if (isChanged) listOfNotNull(change) else map) if (here.none { s.same(it) }) {
                // the server keeps only the map's scenery with an option, or what a build region loads: the rest is the client's own
                if (!isChanged && static?.none { it != null && s.same(it) } != false) continue
                out += Difference("scenery", s.id, location(t), Side.STILL_SHOWN, detail = "$s, the server has ${here.ifEmpty { "nothing" }}")
            }
        }
    }

    /**
     * The server may hold several of one layer on a tile (a floor's ladder in its Strange wall, a tree grown out of a wall),
     * the client one, the last it was told of: that one stands for them all.
     */
    private fun drawnOver(o: Scenery, here: List<Scenery>, shown: List<Loc>) = here.size > 1 && shown.any { s -> here.any { it !== o && s.same(it) } }

    /** Whether [o] reaches the scene's outermost tiles, where the client builds nothing of the map (SceneGraph.readLocs) nor any change to it. */
    private fun atTheEdge(o: Scenery): Boolean {
        val turned = o.rotation and 1 == 1
        val dx = o.location.x - originX; val dy = o.location.y - originY
        return dx < 1 || dy < 1 || dx + (if (turned) o.definition.sizeY else o.definition.sizeX) > SCENE - 1 || dy + (if (turned) o.definition.sizeX else o.definition.sizeY) > SCENE - 1
    }

    private fun items(bx: Int, by: Int, held: RegionChunk?, out: ArrayList<Difference>) {
        val lies = HashMap<Int, ArrayList<GroundItem>>()
        // one that is nobody's is for everyone: private, no player could ever see it
        held?.items?.forEach { g -> if (!g.isPrivate || g.dropperUid == -1 || g.droppedBy(player)) lies.getOrPut(tile(plane, g.location.x, g.location.y)) { ArrayList(1) } += g }
        for (dx in 0 until 8) for (dy in 0 until 8) {
            val t = tile(plane, bx + dx, by + dy)
            val has = lies[t]; val shown = piles[t]
            if (has == null && shown == null) continue
            val left = ArrayList(shown ?: emptyList<Pile>())
            val unmatched = (has ?: emptyList<GroundItem>()).filter { g -> left.indexOfFirst { it.id == g.id && it.amount == minOf(g.amount, 65535) }.let { i -> if (i >= 0) left.removeAt(i); i < 0 } }
            for (g in unmatched) {
                val other = left.firstOrNull { it.id == g.id }
                if (other != null) left.remove(other)
                if (!g.isActive || other != null && t to g.id in mixed) continue // its time is up: taken off the ground as the tick ends
                if (other != null) { out += Difference("item", g.id, location(t), Side.SHOWN_WRONG, detail = "${g.amount} there, ${other.amount} shown") }
                else out += Difference("item", g.id, location(t), Side.NOT_SHOWN, detail = "${g.amount} there")
            }
            for (s in left) out += Difference("item", s.id, location(t), Side.STILL_SHOWN, detail = "${s.amount} shown")
        }
    }

    private fun entities(out: ArrayList<Difference>) {
        val here = player.location; val near = MapDistance.RENDERING.distance
        fun reach(l: Location) = maxOf(kotlin.math.abs(l.x - here.x), kotlin.math.abs(l.y - here.y))
        for (n in Repository.npcs) {
            if (n == null || n.location.z != here.z || reach(n.location) > near + 2 || n.isHidden(player)) continue
            val shown = npcs[n.index]
            if (shown == null) { if (reach(n.location) <= near && npcs.size < 255) out += Difference("npc", n.id, n.location, Side.NOT_SHOWN, n.index, n.name) }
            else if (shown.id != n.id || shown.x != n.location.x || shown.y != n.location.y)
                out += Difference("npc", n.id, n.location, Side.SHOWN_WRONG, n.index, "${n.name}, shown as ${shown.id} at ${shown.x}, ${shown.y}")
        }
        for ((index, s) in npcs) {
            val n = Repository.npcs[index]
            if (n == null || n.isHidden(player) || n.location.z != here.z || reach(n.location) > near + 2)
                out += Difference("npc", s.id, Location.create(s.x, s.y, plane), Side.STILL_SHOWN, index, if (n == null) "gone" else "${n.name} is at ${n.location}${if (n.isHidden(player)) ", hidden" else ""}")
        }
        fun sees(p: Player) = p.isActive && !p.isInvisible && !StealingCreationGame.hiddenFrom(player, p)
        for (p in Repository.players) {
            // a mock player no one watches is moved by its location alone, which no client is told
            if (p == null || p === player || (p as? MockPlayer)?.renders == false) continue
            val shown = people[p.index]
            if (shown == null) { if (sees(p) && p.location.withinDistance(here)) out += Difference("player", p.index, p.location, Side.NOT_SHOWN, p.index, p.name) }
            else if (!sees(p) || !p.location.withinDistance(here, near + 2)) out += Difference("player", p.index, p.location, Side.STILL_SHOWN, p.index, p.name)
            else if (shown.x != p.location.x || shown.y != p.location.y) out += Difference("player", p.index, p.location, Side.SHOWN_WRONG, p.index, "${p.name}, shown at ${shown.x}, ${shown.y}")
        }
        for (index in people.keys) if (Repository.players[index] == null) out += Difference("player", index, null, Side.STILL_SHOWN, index, "gone")
    }

    /** What [check] has found, each once, with the tick it was first seen. */
    val found = LinkedHashMap<List<Any?>, String>()
    private var last = emptyMap<List<Any?>, Int>()
    private var waiting = 0

    /**
     * Compares, and keeps what lasts: what a tick changes after its render (a drop that decays, a test's own act) reaches
     * the client in the next one, as in the real game, and a door walked through opens on the clients alone for two ticks
     * (SceneryBuilder.replaceClientSide).
     */
    fun check() {
        said.keys.removeIf { it != player.interfaceManager.overlay?.id }
        if (!player.isActive || player !in UpdateSequence.renderablePlayers || waiting-- > 0) { last = emptyMap(); return }
        val seen = HashMap<List<Any?>, Int>()
        for (d in differences()) {
            val n = (last[d.key] ?: 0) + 1
            seen[d.key] = n
            if (n == (if (d.what == "scenery") 4 else 2) && found.putIfAbsent(d.key, "tick ${GameWorld.ticks}: $d") == null && sweeping) report(d)
        }
        last = seen
    }

    /** A sweep's find, with the test it was found in. */
    private fun report(d: Difference) {
        if (found.size > 60) return
        val test = Thread.currentThread().stackTrace.lastOrNull { it.className.substringBefore('$').let { c -> c.endsWith("Test") || c.endsWith("Tests") } }
        java.io.File("target/clientview-${test?.className?.substringBefore('$') ?: "unknown"}.txt").appendText("${test?.className?.substringAfterLast('.')}.${test?.methodName} ${player.name}: $d\n")
    }

    /** Fails with what was found so far, if anything. */
    fun assertTold(during: String = "") {
        if (found.isEmpty()) return
        val lines = found.values.take(40).joinToString("\n  ")
        throw AssertionError("${player.name}'s client differs from the server${if (during.isEmpty()) "" else " ($during)"}, ${found.size}:\n  $lines")
    }

    /** A packet's bytes as the client's Buffer reads them. */
    private class In(private val data: ByteArray) {
        private var at = 0
        private var bit = 0
        val left get() = data.size - at
        val bitsLeft get() = data.size * 8 - bit
        fun skip(n: Int) { at += n }
        fun g1() = data[at++].toInt() and 0xff
        fun g1add() = g1() - 128 and 0xff
        fun g1neg() = -g1() and 0xff
        fun g1sub() = 128 - g1() and 0xff
        fun g2() = (g1() shl 8) + g1()
        fun g4() = (g2() shl 16) + g2()
        fun mg4(): Int { val b = g1(); val a = g1(); val d = g1(); return a shl 24 or (b shl 16) or (g1() shl 8) or d }
        fun g2add() = (g1() shl 8) + g1add()
        fun ig4() = ig2() + (ig2() shl 16)
        fun string(): String { val from = at; while (data[at].toInt() != 0) at++; return String(data, from, at++ - from, Charsets.ISO_8859_1) }
        fun ig2() = g1() + (g1() shl 8)
        fun ig2add() = g1add() + (g1() shl 8)
        fun bits(n: Int): Int {
            if (bit < at * 8) bit = at * 8
            var v = 0
            repeat(n) { v = v shl 1 or (data[bit shr 3].toInt() shr (7 - (bit and 7)) and 1); bit++ }
            return v
        }
        fun endBits() { at = bit + 7 shr 3 }
    }

    /** A session that shows [view] each packet as it is sent. */
    private class Shown(val view: ClientView) : MockSession() {
        override fun write(context: Any, instant: Boolean) {
            super.write(context, instant)
            if (context is core.net.packet.IoBuffer) receivedPackets.last().let { view.read(it.opcode, it.payload) }
        }
    }

    companion object {
        private const val SCENE = 104
        private const val REBUILD = 162; private const val REBUILD_INSTANCE = 214
        private const val PLAYERS = 225; private const val NPCS = 32
        private const val WINDOW_PANE = 145; private const val INTERFACE_OPEN = 155; private const val INTERFACE_CLOSE = 149; private const val HINT = 217
        private const val TEXT = 171; private const val HIDDEN = 21
        private const val ZONE_CLEAR = 112; private const val ZONE = 230; private const val ZONE_FOLLOWS = 26
        private const val LOC_DEL = 195; private const val LOC_ADD = 179; private const val LOC_ANIM = 20
        private const val OBJ_REVEAL = 33; private const val OBJ_DEL = 240; private const val OBJ_COUNT = 14
        private const val SPOTANIM = 17; private const val SOUND = 97; private const val PROJECTILE = 16

        /** The client's Loc.LAYERS: walls, wall decorations, scenery and roofs, floor decorations. */
        private val LAYERS = intArrayOf(0, 0, 0, 0, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3)
        private val STEP_X = intArrayOf(-1, 0, 1, -1, 1, -1, 0, 1)
        private val STEP_Y = intArrayOf(1, 1, 1, 0, 0, -1, -1, -1)

        private val open = ArrayList<ClientView>()

        /** Whether every mock player is watched (-Dclient.view), not only those a test asks for. */
        val sweeping = System.getProperty("client.view") != null

        private val walker = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE)

        /** Whether a test, not the server, is setting a mock player's location: it stands for a teleport. */
        fun setByTest(): Boolean = walker.walk { frames ->
            frames.map { it.declaringClass }.filter { it != MockPlayer::class.java && it != ClientView::class.java && it != Companion::class.java }.findFirst()
        }.map { it.protectionDomain?.codeSource?.location?.path?.contains("test-classes") == true }.orElse(false)

        /** Follows [p] from here on as his client would: its updates are built and sent from the next tick, his scene first. */
        fun watch(p: MockPlayer): ClientView {
            val view = ClientView(p)
            p.details.session = Shown(view).also { it.`object` = p }
            p.renders = true
            // what is open already was opened on the session before this one
            view.pane = p.interfaceManager.windowPaneId
            for ((at, cs) in view.held()) view.windows[at] = cs.last().id
            // nothing drawn yet, as on a login (Player.initReconnect)
            p.renderInfo.localNPCs.clear(); p.renderInfo.localPlayers.clear()
            p.playerFlags.lastViewport = Array(MapChunkRenderer.BUILD_AREA_SIZE) { arrayOfNulls<RegionChunk>(MapChunkRenderer.BUILD_AREA_SIZE) }
            p.playerFlags.viewRegions = null
            p.playerFlags.isUpdateSceneGraph = true
            view.waiting = 1
            open += view
            return view
        }

        /** [p]'s client is gone (MockPlayer.close). */
        fun unwatch(p: MockPlayer) { open.removeIf { it.player === p } }

        /** A tick has passed (TestUtils.advanceTicks). A test that gave the player a session of its own has taken the client away. */
        fun checkAll() {
            open.removeIf { (it.player.session as? Shown)?.view !== it }
            for (v in open) v.check()
        }

        /** A map chunk's own scenery by its place in the cache (an instance's table entry), turned as the entry says. */
        private val templates = HashMap<Int, List<Triple<Int, Int, Loc>>>()
        private fun template(from: Int): List<Triple<Int, Int, Loc>> = templates.getOrPut(from) {
            val cx = from shr 14 and 0x3ff; val cy = from shr 3 and 0x7ff; val turns = from shr 1 and 3; val z = from shr 24 and 3
            square(cx shr 3, cy shr 3)[(z * 8 + (cx and 7)) * 8 + (cy and 7)].map { (x, y, loc) ->
                val def = SceneryDefinition.forId(loc.id)
                val (tx, ty) = RegionChunk.getRotatedPosition(x, y, def.sizeX, def.sizeY, loc.rotation, turns).let { it[0] to it[1] }
                Triple(tx, ty, Loc(loc.id, loc.type, loc.rotation + turns and 3))
            }
        }

        private val squares = HashMap<Int, List<List<Triple<Int, Int, Loc>>>>()

        /** A map square's scenery by chunk, read from the cache as the client reads it (SceneGraph.readLocs): all of it, options or not. */
        private fun square(rx: Int, ry: Int) = squares.getOrPut(rx shl 8 or ry) {
            val out = List(4 * 64) { ArrayList<Triple<Int, Int, Loc>>(0) }
            val index = Cache.getIndexes()[5]
            val land = index.getArchiveId("m${rx}_$ry"); val locs = index.getArchiveId("l${rx}_$ry")
            if (land < 0 || locs < 0) return@getOrPut out
            // a tile under a bridge has its scenery a plane down
            val bridge = BooleanArray(64 * 64)
            val m = ByteBuffer.wrap(index.cacheFile.getContainerUnpackedData(land))
            for (z in 0..3) for (x in 0 until 64) for (y in 0 until 64) while (true) {
                val v = m.get().toInt() and 0xff
                if (v == 0) break
                if (v == 1) { m.get(); break }
                if (v <= 49) m.get() else if (v <= 81 && z == 1 && v - 49 and 2 == 2) bridge[x * 64 + y] = true
            }
            val data = index.getFileData(locs, 0, XteaParser.getRegionXTEA(rx shl 8 or ry)) ?: return@getOrPut out
            if (data.size < 4) return@getOrPut out
            val b = ByteBuffer.wrap(data)
            var id = -1
            while (true) {
                val step = ByteBufferUtils.getBigSmart(b)
                if (step == 0) break
                id += step
                var at = 0
                while (true) {
                    val s = ByteBufferUtils.getSmart(b)
                    if (s == 0) break
                    at += s - 1
                    val shape = b.get().toInt() and 0xff
                    val x = at shr 6 and 63; val y = at and 63
                    val z = (at shr 12) - if (bridge[x * 64 + y]) 1 else 0
                    if (z in 0..3) out[(z * 8 + (x shr 3)) * 8 + (y shr 3)] += Triple(x and 7, y and 7, Loc(id, shape shr 2, shape and 3))
                }
            }
            out
        }
    }
}
