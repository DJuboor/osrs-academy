package content.minigame.dungeoneering

import core.ServerConstants
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File
import kotlin.random.Random

/** A floor's look: which template squares its rooms come from (rs601_cache.py's template()). */
enum class Theme { FROZEN, ABANDONED, FURNISHED, OCCULT, WARPED }

/** What a template room is built for: the start room holds the exit ladder and the party's supplies. */
enum class RoomKind { START, NORMAL, PUZZLE, BOSS }

/**
 * One of Daemonheim's room templates: 16 x 16 tiles (two by two chunks) whose south-west tile is ([x], [y]) in the
 * template squares, with doorways on [doors]. From server/data/dungeoneering/rooms.json, which
 * `rs601_cache.py rooms` writes from cache 283's template squares.
 */
data class RoomTemplate(val theme: Theme, val kind: RoomKind, val x: Int, val y: Int, val doors: Set<Side>) {
    /**
     * The quarter turns clockwise that put this room's doorways exactly on [need], and its south doorway on [entry]
     * where one is given, or null if none does.
     */
    fun turnsFor(need: Set<Side>, entry: Side? = null): Int? =
        (0..3).firstOrNull { k -> doors.mapTo(HashSet()) { it.turned(k) } == need && (entry == null || Side.SOUTH.turned(k) == entry) }
}

object Rooms {
    val all: List<RoomTemplate> by lazy { load(File(ServerConstants.DATA_PATH, "dungeoneering/rooms.json")) }

    fun load(f: File): List<RoomTemplate> = (f.reader().use { JSONParser().parse(it) } as JSONArray).map {
        val o = it as JSONObject
        RoomTemplate(Theme.valueOf(o["theme"].toString().uppercase()), RoomKind.valueOf(o["kind"].toString().uppercase()),
            (o["x"] as Number).toInt(), (o["y"] as Number).toInt(), o["doors"].toString().map { c -> Side.values().first { s -> s.name[0] == c } }.toSet())
    }
}

/** A layout room's template and how it is turned. */
data class Placed(val template: RoomTemplate, val turns: Int)

/**
 * Which template stands in each room of a layout: a template of the floor's theme and the room's kind whose doorways,
 * turned, are exactly the room's links. A puzzle room with no puzzle template of its shape takes a normal room (normal
 * rooms come in every shape); a puzzle template's south doorway is its way in, so it faces the room's parent. Start rooms come with two to four doorways, which the generator gives the start. The
 * boss room is [bossRoom]'s template where one is given: each boss has its own.
 */
object DungeonPlan {
    fun plan(layout: DungeonLayout, theme: Theme, templates: List<RoomTemplate>, rnd: Random, bossRoom: Pair<Int, Int>? = null): Map<Int, Placed> =
        layout.rooms.associateWith { room ->
            val need = layout.sides(room)
            val kind = when (layout.role[room]) {
                RoomRole.START -> RoomKind.START; RoomRole.BOSS -> RoomKind.BOSS; RoomRole.PUZZLE -> RoomKind.PUZZLE; else -> RoomKind.NORMAL
            }
            val from = if (kind == RoomKind.BOSS && bossRoom != null) templates.filter { (it.x to it.y) == bossRoom } else templates
            val entry = if (kind == RoomKind.PUZZLE) Side.values().first { layout.neighbour(room, it) == layout.parent[room] } else null
            pick(from, theme, kind, need, rnd, entry) ?: (if (kind == RoomKind.PUZZLE) pick(templates, theme, RoomKind.NORMAL, need, rnd) else null)
                ?: error("no $theme $kind room with doorways $need")
        }

    private fun pick(templates: List<RoomTemplate>, theme: Theme, kind: RoomKind, need: Set<Side>, rnd: Random, entry: Side? = null): Placed? {
        val fits = templates.filter { it.theme == theme && it.kind == kind }.mapNotNull { t -> t.turnsFor(need, entry)?.let { Placed(t, it) } }
        return if (fits.isEmpty()) null else fits[rnd.nextInt(fits.size)]
    }

    /**
     * Where chunk ([i], [j]) of a room (each 0 or 1, from its south-west) lands after [turns] quarter turns clockwise:
     * with RegionChunk.rotate turning each chunk's own tiles the same way, a tile (x, y) of the room ends at
     * [turnTile] (x, y).
     */
    fun turnChunk(i: Int, j: Int, turns: Int): Pair<Int, Int> = when (turns and 3) {
        1 -> j to 1 - i
        2 -> 1 - i to 1 - j
        3 -> 1 - j to i
        else -> i to j
    }

    /** A room tile (0-15 each way) after [turns] quarter turns clockwise. */
    fun turnTile(x: Int, y: Int, turns: Int): Pair<Int, Int> = when (turns and 3) {
        1 -> y to 15 - x
        2 -> 15 - x to 15 - y
        3 -> 15 - y to x
        else -> x to y
    }
}
