package content.skill.summoning

import core.api.hasLineOfSight
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location

/**
 * When a follower (familiar or pet) is lost and should be called to its owner's side, as 2009's and OSRS's followers
 * are: on another floor, or for [LOST_TICKS] ticks in a row out of sight of the owner (a wall between them) or not
 * moving while not beside the owner (stuck on a corner the path can't get round). A follower that is fighting is
 * never lost. Followers path round walls with the smart pathfinder (Familiar.startFollowing); this is the fallback.
 * A follower called while its owner stands still is not lost again until the owner moves: where the call's spot is no
 * better (a pack yak among Zilyana's pillars), it would be called every [LOST_TICKS] ticks and flicker.
 */
object FamiliarFollow {
    const val LOST_TICKS = 3
    private const val LAST = "academy:follow-last"
    private const val COUNT = "academy:follow-lost"
    private const val CALLED = "academy:follow-called"

    @JvmStatic
    fun lost(f: NPC, owner: Player): Boolean {
        val here = f.location
        val there = owner.location
        if (here.z != there.z) return reset(f, here, true)
        if (f.properties.combatPulse.isAttacking) return reset(f, here, false)
        if (f.getAttribute<Location>(CALLED, null) == there) return reset(f, here, false)
        val last = f.getAttribute<Location>(LAST, null)
        f.setAttribute(LAST, here)
        val sees = hasLineOfSight(f, owner)
        if (sees && beside(here, f.size(), there, owner.size())) return reset(f, here, false)
        val count = if (!sees || here == last) f.getAttribute(COUNT, 0) + 1 else 0
        if (count >= LOST_TICKS) {
            f.setAttribute(CALLED, there)
            return reset(f, here, true)
        }
        f.setAttribute(COUNT, count)
        return false
    }

    /** Whether the follower's footprint touches a tile next to the owner's (diagonals count). */
    private fun beside(a: Location, aSize: Int, b: Location, bSize: Int): Boolean {
        val dx = if (a.x + aSize - 1 < b.x) b.x - (a.x + aSize - 1) else if (b.x + bSize - 1 < a.x) a.x - (b.x + bSize - 1) else 0
        val dy = if (a.y + aSize - 1 < b.y) b.y - (a.y + aSize - 1) else if (b.y + bSize - 1 < a.y) a.y - (b.y + bSize - 1) else 0
        return dx <= 1 && dy <= 1
    }

    private fun reset(f: NPC, here: Location, lost: Boolean): Boolean {
        f.setAttribute(COUNT, 0)
        f.setAttribute(LAST, here)
        return lost
    }
}
