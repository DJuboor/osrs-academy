package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player

/**
 * Shared experience (Dungeoneering page, 2010-09 and 2013-05): each player's own choice, the XP button by their name in
 * the party interface, changed at any time. The XP of a skill used in a dungeon, a skill door or a puzzle goes 55% to
 * whoever did it and 45% to the party members with sharing on who have the action's level; combat XP from fighting and
 * Prayer from bones are never shared. Turning it off only stops what one receives. On by default (2010: "countered by
 * simply turning off shared experience"). Ours: with more than one sharer, the 45% is split between them (the page
 * measured only a party of two).
 */
object SharedXp {
    private const val ATTR = "/save:dg:share-xp"

    fun on(p: Player): Boolean = p.getAttribute(ATTR, true)

    fun toggle(p: Player) {
        p.setAttribute(ATTR, !on(p))
        sendMessage(p, if (on(p)) "You will now receive shared experience." else "You will no longer receive shared experience.")
    }

    /** [p] earns [xp] in [skill] from an action of [level]: shared with the party as above. */
    fun reward(p: Player, skill: Int, xp: Double, level: Int = 1) {
        val sharers = Dungeon.of(p)?.players?.filter { it !== p && it.isActive && on(it) && getStatLevel(it, skill) >= level }.orEmpty()
        if (sharers.isEmpty()) { rewardXP(p, skill, xp); return }
        rewardXP(p, skill, xp * 0.55)
        for (s in sharers) rewardXP(s, skill, xp * 0.45 / sharers.size)
    }
}
