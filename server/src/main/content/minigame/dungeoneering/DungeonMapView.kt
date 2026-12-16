package content.minigame.dungeoneering

import core.api.*
import core.game.component.Component
import core.game.node.entity.player.Player
import core.game.interaction.InterfaceListener
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * The floor's map (601's interface 942, rebuilt as our 1173 by the cache tool's DgMap601.kt, whose component numbers
 * these mirror): opened from the world map button inside a floor. The floor's grid at its size, centred on the
 * parchment; each opened room drawn with its doorways (601's lighter set once a member has stepped in, its darker set
 * till then: which set meant what 601's server decided, so this reading is ours), each unopened room beside one as
 * "?" with the doorway it was seen through; the start room's ladder, the boss once its room is open; the party's markers where they stand (601's
 * five colours, in party order); the keys the party holds under it, "Hard Mode!" on a hard floor, and in guide mode a
 * mark on each room shown that lies on the way to the boss (RuneHQ's guide: "the safest and quickest path"). It redraws as
 * rooms open, keys are taken or used, and while open, as the party moves.
 */
object DungeonMapView {
    const val IFACE = 1173
    private const val FIRST_CELL = 4
    private const val VARIANTS = 34
    private const val START = 2180
    private const val BOSS = 2181
    private const val MARKERS = 2182
    const val KEY_SLOTS = 2187
    const val KEY_SLOT_COUNT = 16
    private const val HARD = 2203
    /** Guide mode's mark on a cell, the first of 64 (DgMap601.kt). */
    const val GUIDE = 2204
    private const val X = 131
    private const val Y = 38
    private const val CELL = 32
    private const val SHOWN = "dg:map-shown"

    /** 601's room shapes in its sprite order (DgMap601.kt's MAP_SHAPES): each the sides with a doorway. */
    private val SHAPES = listOf("S", "W", "N", "E", "SW", "NW", "NE", "ES", "NSW", "NEW", "NES", "ESW", "NESW", "NS", "EW")
        .map { s -> s.map { c -> Side.values().first { it.name[0] == c } }.toSet() }

    /**
     * The map as text, for an agent (platform.agent.Character.state's "dungeon"): the floor, each room the map draws with
     * its middle tile and what each of its doorways leads to (a room open beyond, "?" unopened, or the door standing in it
     * and what opens it), the start and the boss where the map marks them, each puzzle room's puzzle, whether it is solved
     * and what it shows only as an animation or a graphic ([PuzzleRoom.seen]), the room [p] stands in, the party's places
     * and the keys held. A player sees as much on the map and in the rooms they have opened.
     */
    fun read(d: Dungeon, p: Player): Map<String, Any?> {
        val l = d.layout
        fun mid(room: Int) = d.map.tile(room, 7, 7).let { listOf(it.x, it.y) }
        fun door(room: Int, beyond: Int): String {
            val inward = l.parent[beyond] == room
            val kind = if (inward && beyond !in d.unlocked) l.doors.getValue(beyond) else Door.Open
            val shut = if (inward) d.puzzles[room]?.takeIf { !it.solved }?.let { "locked until this room's puzzle is solved" } else null
            return shut ?: when (kind) {
                is Door.Key -> "locked: needs the ${kind.name.lowercase()}${if (kind.obj in d.keys) " (the party has it)" else ""}"
                Door.Guardian -> "guardian door: opens once this room's monsters are dead"
                is Door.Skill -> "skill door: ${core.game.node.entity.skill.Skills.SKILL_NAME[kind.skill]} ${kind.level}"
                Door.Boss -> "the boss's door"
                Door.Open -> if (beyond in d.map.opened) "open" else "unopened room (?)"
            }
        }
        val rooms = l.rooms.filter { drawn(d, it) != null && it in d.map.opened }.map { room ->
            linkedMapOf<String, Any?>("at" to mid(room)).apply {
                if (room == l.start) put("start", true)
                if (room == l.boss) put("boss", true)
                if (room !in d.entered) put("entered", false)
                d.puzzles[room]?.let { pz -> put("puzzle", linkedMapOf<String, Any?>("name" to (Puzzle.of(d.plan.getValue(room).template)?.name?.lowercase()?.replace('_', ' ')), "solved" to pz.solved).apply { pz.seen()?.let { putAll(it) } }) }
                put("doors", l.sides(room).associate { side -> side.name.lowercase() to door(room, l.neighbour(room, side)) })
            }
        }
        val here = d.map.roomAt(p.location)
        return linkedMapOf(
            "floor" to d.settings.floor, "complexity" to d.settings.complexity, "size" to d.settings.size.name.lowercase(),
            "room" to here?.let { mid(it) }, "rooms" to rooms, "roomsOpened" to "${d.map.opened.size} of ${l.rooms.size}",
            "keys" to d.keys.map { core.api.getItemName(it) },
            "party" to d.players.map { m -> mapOf("name" to m.username, "x" to m.location.x, "y" to m.location.y) },
            "bossDead" to d.cleared,
            "howTo" to "each room is 16 tiles square; a door is clicked from inside its room (interact), the first click opens the room beyond and the next walks through; the start room's Dungeon exit leaves the floor with its progress lost",
        )
    }

    /** The cell of [d]'s [room] on the 8 by 8 sheet: the floor centred, north up. */
    fun cell(d: Dungeon, room: Int): Int {
        val l = d.layout
        val cx = l.x(room) + (8 - l.width) / 2
        val cy = (l.height - 1 - l.y(room)) + (8 - l.height) / 2
        return cy * 8 + cx
    }

    /** The component that draws [room] as [d]'s map now shows it, or null if it does not show. */
    fun drawn(d: Dungeon, room: Int): Int? {
        val l = d.layout
        val base = FIRST_CELL + cell(d, room) * VARIANTS
        if (room in d.map.opened) return base + SHAPES.indexOf(l.sides(room)) + if (room in d.entered) 15 else 0
        // unopened: shown as "?" once a room through one of its doorways is open, with that doorway
        val seen = l.sides(room).firstOrNull { l.neighbour(room, it) in d.map.opened } ?: return null
        return base + 30 + seen.ordinal
    }

    /** What [p] should see: each component shown; in guide mode a mark on each room drawn on the way to the boss. */
    fun shown(d: Dungeon): Set<Int> = d.layout.rooms.mapNotNull { drawn(d, it) }.toSet() +
        if (!d.settings.guide) emptySet() else d.layout.criticalPath.filter { drawn(d, it) != null }.map { GUIDE + cell(d, it) }

    fun open(p: Player): Boolean {
        val d = Dungeon.of(p) ?: return false
        p.interfaceManager.open(Component(IFACE)) ?: return true
        p.removeAttribute(SHOWN)
        draw(p, d)
        // the markers follow the party while it is open
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!isOpen(p) || Dungeon.of(p) !== d) return true
                markers(p, d)
                return false
            }
        })
        return true
    }

    fun isOpen(p: Player) = p.interfaceManager.opened?.id == IFACE

    /** Redraws [d]'s map for each member who has it open. */
    fun refresh(d: Dungeon) = d.players.filter { isOpen(it) }.forEach { draw(it, d) }

    /** Sends [p] what changed since their last draw: rooms, icons, markers, keys. */
    fun draw(p: Player, d: Dungeon) {
        val before = p.getAttribute<Set<Int>>(SHOWN, emptySet())
        val now = shown(d)
        for (c in before - now) setComponentVisibility(p, IFACE, c, true)
        for (c in now - before) setComponentVisibility(p, IFACE, c, false)
        p.setAttribute(SHOWN, now)
        place(p, START, d.layout.start, d)
        if (d.layout.boss in d.map.opened) place(p, BOSS, d.layout.boss, d) else setComponentVisibility(p, IFACE, BOSS, true)
        setComponentVisibility(p, IFACE, HARD, !d.settings.hard)
        markers(p, d)
        val keys = d.keys.toList()
        for (i in 0 until KEY_SLOT_COUNT) {
            val k = keys.getOrNull(i)
            if (k != null) sendItemOnInterface(p, IFACE, KEY_SLOTS + i, k)
            setComponentVisibility(p, IFACE, KEY_SLOTS + i, k == null)
        }
    }

    private fun place(p: Player, comp: Int, room: Int, d: Dungeon) {
        val c = cell(d, room)
        p.packetDispatch.sendRepositionOnInterface(IFACE, comp, X + CELL * (c % 8), Y + CELL * (c / 8))
        setComponentVisibility(p, IFACE, comp, false)
    }

    /** Each member's marker on their tile: a room's 16 tiles across its 32 pixels, the marker's point on the tile. */
    fun markers(p: Player, d: Dungeon) {
        for (i in 0 until 5) {
            val m = d.players.getOrNull(i)
            val room = m?.let { d.map.roomAt(it.location) }
            if (m == null || room == null) { setComponentVisibility(p, IFACE, MARKERS + i, true); continue }
            val c = cell(d, room)
            val base = d.map.roomBase(room)
            val tx = (m.location.x - base.x) * 2; val ty = (15 - (m.location.y - base.y)) * 2
            p.packetDispatch.sendRepositionOnInterface(IFACE, MARKERS + i, X + CELL * (c % 8) + tx - 5, Y + CELL * (c / 8) + ty - 10)
            setComponentVisibility(p, IFACE, MARKERS + i, false)
        }
    }
}

class DungeonMapListeners : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(DungeonMapView.IFACE) { player, _, _, button, _, _ ->
            if (button == 3) player.interfaceManager.close()
            true
        }
    }
}
