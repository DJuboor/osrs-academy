package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Sounds

/**
 * The floors' prayer altars ([ALTARS] and each theme's twin, [Dg.locs]): Frozen's, Abandoned's and Furnished's say
 * Pray-at (601's option), Occult's and Warped's Recharge and Quick-Recharge (634's). Each gives Prayer back from what
 * the floor holds for the player, shared by every altar on it: Prayer level times 1, 2 or 3 by size ([Floors.prayerCap];
 * the wiki's Altar (Dungeoneering): ten times the level, doubled or tripled, in the points of 2012 on). Spent, "all
 * altars will stop responding". Pray-at kneels as the surface's altars do; Quick-Recharge (6 October 2010: "to restore
 * prayer quickly during combat") does not. The messages are the surface altars'; the spent one is ours.
 */
object DungeonAltars {
    /** The two altars a room may hold (601's 51609 and 51610; Warped's are 634's 55992 and 55993, ours 53130 and 53131). */
    val ALTARS = listOf(51609, 51610)

    fun pray(p: Player, quick: Boolean) {
        val d = Dungeon.of(p) ?: return
        val level = getStatLevel(p, Skills.PRAYER)
        val missing = level - p.skills.prayerPoints.toInt()
        if (missing <= 0) { sendMessage(p, "You already have full prayer points."); return }
        val left = Floors.prayerCap(level, d.settings.size) - (d.prayed[p.name] ?: 0)
        if (left <= 0) { sendMessage(p, "The altar does not respond."); return }
        val given = minOf(missing, left)
        if (!quick) { lock(p, 3); animate(p, 645) }
        playAudio(p, Sounds.PRAYER_RECHARGE_2674)
        p.skills.incrementPrayerPoints(given.toDouble())
        d.prayed[p.name] = (d.prayed[p.name] ?: 0) + given
        sendMessage(p, "You recharge your prayer points.")
    }
}
