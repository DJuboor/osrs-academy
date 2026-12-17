package content.minigame.dungeoneering

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import kotlin.random.Random

/**
 * Sleeping guards (Furnished on, in the icy pads' place; wiki, 2011): four brutes sleep in a room strewn with bottles,
 * each with a key to the doors. Take a key from one (Thieving helps, but is not needed), or wake them and kill one for
 * its key: running over the bottles or failing to take a key wakes them all, and so does trying a door with no key;
 * walking over a bottle rarely does. Ours: the cache has one guard room key, so any guard's opens the doors; a bottle
 * walked over wakes them one time in twenty; the brutes are the floor's level, a key falling where one dies.
 */
class SleepingGuards(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The key turns in the lock. All the doors in the room are now unlocked."

    inner class Guard(val npc: DungeonMonster) { var hasKey = true; var dropped = false }

    override val once get() = listOf(Dg.obj(KEY))
    val guards = ArrayList<Guard>()
    var awake = false; private set
    /** The bottles' tiles (the template's trash). */
    val bottles = HashSet<Location>()

    override fun start() {
        val brute = Monsters.pick("Brute", dungeon.monsterLevel) ?: Dg.npc(BRUTE)
        val step = brute - Dg.npc(BRUTE)
        bottles += locs(*TRASH.toIntArray()).map { it.location }
        for ((x, y) in TILES) guards += Guard(DungeonMonster(Dg.npc(GUARD + step), tile(x, y), dungeon, room).also {
            it.init()
            it.setAggressive(false); it.isWalks = false; it.setNeverWalks(true)
        })
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                for (g in guards) {
                    val at = g.npc.diedAt ?: continue
                    if (g.dropped || !g.hasKey || !awake) continue
                    g.dropped = true
                    DungeonDrops.place(Dg.obj(KEY), 1, DungeonDrops.spot(at, party().minByOrNull { it.location.getDistance(at) }))
                }
                return solved || guards.all { it.dropped || !it.hasKey }
            }
        })
    }

    /** [p] tries to take [n]'s key: a Thieving roll at the room's level; a slip wakes the room. */
    fun takeKey(p: Player, n: NPC) {
        val g = guards.firstOrNull { it.npc === n } ?: return
        if (awake) return
        if (!g.hasKey) { sendMessage(p, "This guard has no key."); return }
        animate(p, 881)
        if (!succeeds(p, Skills.THIEVING)) { sendMessage(p, "You fumble the key and the guard stirs!"); wake(p); return }
        if (!addItem(p, Dg.obj(KEY))) { sendMessage(p, "Not enough space in your inventory."); return }
        g.hasKey = false
        xp(p, Skills.THIEVING)
        sendMessage(p, "You carefully take the key from the guard.")
    }

    /** Wakes every guard, who turns on [p]. */
    fun wake(p: Player?) {
        if (awake) return
        awake = true
        for (g in guards) {
            val n = g.npc
            n.transform(Dg.npc(BRUTE) + (n.id - Dg.npc(GUARD)))
            n.setNeverWalks(false); n.isWalks = true; n.setAggressive(true)
            n.sendChat("Intruder!")
            (p ?: party().randomOrNull())?.let { n.attack(it) }
        }
        party().forEach { sendMessage(it, "The guards wake up!") }
    }

    override fun tryDoor(p: Player): Boolean {
        if (removeItem(p, Dg.obj(KEY))) { solve(); return true }
        sendMessage(p, "The door is locked. Your rattling at it wakes the guards!")
        wake(p)
        return true
    }

    override fun step(p: Player, from: Location, to: Location): Boolean {
        if (!awake && to in bottles && (p.walkingQueue.isRunningBoth || Random.nextInt(20) == 0)) {
            sendMessage(p, "You knock over a bottle with a clatter!")
            wake(p)
        }
        return true
    }

    companion object {
        const val GUARD = 10915; const val BRUTE = 10797; const val KEY = 17363
        val TRASH = listOf(49316, 49317, 49318)
        /** The guards' beds (ours: the template's floor clear of bottles). */
        val TILES = listOf(3 to 8, 12 to 8, 8 to 4, 8 to 12)
    }
}

class SleepingGuardListeners : InteractionListener {
    override fun defineListeners() {
        on((0 until 18).map { Dg.npc(SleepingGuards.GUARD + it) }.toIntArray(), IntType.NPC, "take-key") { p, node ->
            (Dungeon.of(p)?.puzzleAt(node.location) as? SleepingGuards)?.takeKey(p, node as NPC)
            true
        }
    }
}
