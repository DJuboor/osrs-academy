package content.minigame.dungeoneering

import core.api.Commands
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.command.Privilege

/**
 * Dev fixture, on fixtures worlds only (platform.agent.Fixtures.check): a player alone into a fresh floor of a chosen
 * floor (and so theme), size, complexity and boss; opened, every room is built and every door unlocked, and every
 * puzzle solved unless asked not to, to walk straight to the boss (or to a puzzle). The setup tool's "dungeon" and
 * ::dgfloor; players never see it.
 */
class DungeonFixture : Commands {
    override fun defineCommands() {
        define("dgfloor", Privilege.ADMIN, "::dgfloor <floor> [boss|any] [small|medium|large] [complexity] [open|unsolved|shut]",
            "Fixtures worlds: a fresh Dungeoneering floor with that boss, every room open (puzzles solved but unsolved) unless shut.") { player, args ->
            try {
                platform.agent.Fixtures.check()
                val floor = args.getOrNull(1)?.toIntOrNull() ?: throw IllegalArgumentException("usage: ::dgfloor <floor> [boss|any] [small|medium|large] [complexity] [open|unsolved|shut]")
                val mode = args.getOrNull(5) ?: "open"
                val said = stage(player, floor, args.getOrNull(2), args.getOrNull(3), args.getOrNull(4)?.toIntOrNull(), mode != "shut", mode == "open")
                for (line in lines(said)) notify(player, line)
            } catch (e: platform.agent.ToolError) { reject(player, e.message ?: "fixtures are off") }
            catch (e: IllegalArgumentException) { reject(player, e.message ?: "bad floor") }
        }
    }

    companion object {
        /** The longest line of a reply: a chat message holds 254 characters, and notify adds its colour and arrow. */
        const val LINE = 200

        /** [s] cut at its commas into lines of at most [LINE] characters. */
        fun lines(s: String): List<String> {
            val out = ArrayList<String>()
            var cur = ""
            for (part in s.split(", ")) {
                cur = if (cur.isEmpty()) part else if (cur.length + 2 + part.length <= LINE) "$cur, $part" else { out += cur; part }
            }
            if (cur.isNotEmpty()) out += cur
            return out
        }

        /** [p] (packs cleared to the ring) into the floor [leader] is on, as a second member of its party. */
        fun join(p: Player, leader: Player?): String {
            val d = leader?.let { Dungeon.of(it) } ?: throw IllegalArgumentException("${leader?.username ?: "that player"} is on no floor")
            Dungeon.of(p)?.leave(p, false)
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            d.join(p)
            return "joined ${leader.username}'s floor ${d.settings.floor}"
        }

        /** Stages the floor for [p] (any floor of theirs left first, their packs cleared to the ring); returns what it made. */
        fun stage(p: Player, floor: Int, boss: String?, size: String?, complexity: Int?, open: Boolean, solve: Boolean = open): String {
            require(floor in 1..Floors.LAST) { "floor 1-${Floors.LAST}" }
            val sizes = DungeonSize.values()
            val sz = size?.let { s -> sizes.firstOrNull { it.name.equals(s, true) } ?: throw IllegalArgumentException("size: ${sizes.joinToString { it.name.lowercase() }}") } ?: DungeonSize.SMALL
            val c = complexity ?: 6
            require(c in 1..6) { "complexity 1-6" }
            val can = Floors.bosses(floor).filter { it in Monsters.BOSS_NAMES }
            val b = if (boss == null || boss.equals("any", true)) null else {
                val want = boss.uppercase().replace("'", "").replace(" ", "_")
                can.firstOrNull { it.name.contains(want) } ?: throw IllegalArgumentException("floor $floor's bosses: ${can.joinToString { it.name.lowercase() }}")
            }
            Dungeon.of(p)?.leave(p, false)
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val settings = DungeonSettings(floor, c, sz, 1)
            val d = if (b != null) Dungeon(settings, listOf(p), boss = b) else Dungeon(settings, listOf(p))
            if (open) d.unlocked += d.layout.rooms
            d.start()
            if (open) {
                d.layout.rooms.forEach { d.open(it) }
                if (solve) d.puzzles.values.forEach { it.solve() }
            }
            val bossRoom = d.layout.rooms.firstOrNull { d.layout.role[it] == RoomRole.BOSS }?.let { d.map.tile(it, 7, 7) }
            val puzzles = d.layout.rooms.filter { d.layout.role[it] == RoomRole.PUZZLE }.joinToString { r ->
                val at = d.map.tile(r, 7, 7)
                "${Puzzle.of(d.plan.getValue(r).template)?.name?.lowercase() ?: "puzzle"} at ${at.x},${at.y}"
            }
            return "floor $floor ${sz.name.lowercase()} c$c, boss ${d.boss?.name?.lowercase() ?: "none"} (its room at ${bossRoom?.x},${bossRoom?.y})" +
                (if (open) ", every room open" else "") + (if (open && !solve) ", puzzles unsolved" else "") + (if (puzzles.isEmpty()) "" else "; $puzzles")
        }
    }
}
