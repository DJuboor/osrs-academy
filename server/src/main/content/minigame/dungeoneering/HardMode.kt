package content.minigame.dungeoneering

import core.api.sendMessage
import core.api.setAttribute
import core.game.node.entity.player.Player

/**
 * 2013's hard mode (10 September 2013; the Dungeoneering/Hard mode page, 2013-10-22): complexity 6 only, for a leader
 * with the Elite Daemonheim Tasks and 95 Dungeoneering ([DaemonheimTasks.hardMode]), whose party may lack them; its
 * size set by the party's (medium for one or two, large for three to five); its monsters and bosses at the floor's most
 * ([Monsters.level]), every door held until the room's monsters are dead, its skill doors 90 or more ([Floors.rules],
 * [Dungeon]), no teleport in its boss room ([DgSpellbook.held]). Its floors are counted apart from the normal ones and never reset. A party that goes on from the end screen
 * keeps to it while its leader may lead one ([FloorEnd.following]).
 */
object HardMode {
    private const val DONE = "/save:dg:hard-floors"

    fun size(party: Int) = if (party <= 2) DungeonSize.MEDIUM else DungeonSize.LARGE

    /** The hard mode floors [p] has completed, a bit each (floor 1 the lowest). */
    fun done(p: Player): Long = p.getAttribute(DONE, 0L)

    /** [p] completed [floor] on hard mode: counted, and the page's line. */
    fun completed(p: Player, floor: Int) {
        val now = done(p) or (1L shl (floor - 1))
        setAttribute(p, DONE, now)
        val lowest = (1..Floors.LAST).firstOrNull { now and (1L shl (it - 1)) == 0L }
        sendMessage(p, "You have completed floor $floor on Hard Mode." +
            if (lowest == null) " You have completed every floor on Hard Mode." else " Your lowest floor incomplete on hard mode is: $lowest.")
    }
}
