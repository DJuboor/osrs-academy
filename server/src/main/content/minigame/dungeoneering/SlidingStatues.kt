package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.RegionManager

/**
 * Sliding statues: eight statues in four groups; the two groups in the north half stand fast, the two in the south can
 * be pushed; push each movable statue to the place in its group that matches its fellow's in the fixed group (wiki,
 * Dungeoneering/puzzles; 601's movable statues have Push alone). The statues are npcs the template lacks; ours (a fan
 * server's): each group a five by five square, west and east, the fixed ones from template tile (2, 9) and (9, 9), the
 * movable from (2, 2) and (9, 2), two statues (a ranger and a warrior) to a square; a movable statue matches when it
 * stands seven tiles south of its fellow; a push moves it a tile away from you, you following, and never out of its
 * square, onto another statue or onto a party member.
 */
class SlidingStatues(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a click. All the doors in the room are now unlocked."
    /** The fixed statues' and the movable ones' template tiles, in 601's order: ranger, warrior, ranger, warrior. */
    val fixed = ArrayList<Pair<Int, Int>>()
    val movable = ArrayList<Pair<Int, Int>>()
    val npcs = ArrayList<NPC>()

    override fun start() {
        for (i in 0 until 4) {
            val square = i / 2
            while (true) {
                val f = FIXED[square].first + rnd.nextInt(5) to FIXED[square].second + rnd.nextInt(5)
                val m = MOVABLE[square].first + rnd.nextInt(5) to MOVABLE[square].second + rnd.nextInt(5)
                if (f in fixed || f in movable || m in fixed || m in movable || m.first == f.first && m.second + 7 == f.second) continue
                fixed += f; movable += m
                break
            }
        }
        for (i in 0 until 4) {
            npcs += statue(STILL[i], fixed[i])
        }
        for (i in 0 until 4) npcs += statue(PUSHED[i], movable[i])
    }

    private fun statue(id601: Int, at: Pair<Int, Int>): NPC {
        val n = NPC(Dg.npc(id601, dungeon.theme), tile(at.first, at.second))
        n.isWalks = false
        n.isNeverWalks = true
        n.init()
        RegionManager.addClippingFlag(n.location, false, BLOCKED)
        return n
    }

    /** [p] pushes the movable statue [n]. */
    fun push(p: Player, n: NPC) {
        val i = npcs.indexOf(n) - 4
        if (i < 0 || solved) return
        val from = local(p) ?: return
        val at = movable[i]
        val dx = at.first - from.first; val dy = at.second - from.second
        if (kotlin.math.abs(dx) + kotlin.math.abs(dy) != 1) { sendMessage(p, "You need to stand beside the statue to push it."); return }
        val to = at.first + dx to at.second + dy
        val square = MOVABLE[i / 2]
        if (to.first !in square.first until square.first + 5 || to.second !in square.second until square.second + 5) {
            sendMessage(p, "You cannot push the statue there."); return
        }
        if (to in movable || to in fixed) { sendMessage(p, "A statue is blocking the way."); return }
        val dest = tile(to.first, to.second)
        if (dungeon.players.any { it != p && it.location == dest }) { sendMessage(p, "A party member is blocking the way."); return }
        RegionManager.removeClippingFlag(n.location, false, BLOCKED)
        movable[i] = to
        n.walkingQueue.reset()
        n.walkingQueue.addPath(dest.x, dest.y)
        // its new tile blocks once it stands there
        runTask(n, 1) { RegionManager.addClippingFlag(dest, false, BLOCKED) }
        forceMove(p, p.location, tile(at.first, at.second), 0, 30, null, Dg.seq(PUSH))
        if ((0 until 4).all { movable[it].first == fixed[it].first && movable[it].second + 7 == fixed[it].second }) solve()
    }

    /** [p]'s template tile in this room, or null. */
    private fun local(p: Player): Pair<Int, Int>? {
        for (x in 0 until 16) for (y in 0 until 16) if (tile(x, y) == p.location) return x to y
        return null
    }

    companion object {
        /** 601's Frozen statues: the fixed ones, then those with Push (each a ranger, a warrior, a ranger, a warrior). */
        val STILL = listOf(10942, 10943, 10944, 10945)
        val PUSHED = listOf(10954, 10955, 10956, 10957)
        val FIXED = listOf(2 to 9, 9 to 9)
        val MOVABLE = listOf(2 to 2, 9 to 2)
        private const val BLOCKED = 0x100
        private const val PUSH = 3065
    }
}
