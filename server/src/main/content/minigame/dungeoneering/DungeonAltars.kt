package content.minigame.dungeoneering

import content.skill.prayer.Bones
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import org.rs09.consts.Sounds

/**
 * The floors' prayer altars ([ALTARS] and each theme's twin, [Dg.locs]): Frozen's, Abandoned's and Furnished's say
 * Pray-at (601's option), Occult's and Warped's Recharge and Quick-Recharge (634's). Each gives Prayer back from what
 * the floor holds for the player, shared by every altar on it: Prayer level times 1, 2 or 3 by size ([Floors.prayerCap];
 * the wiki's Altar (Dungeoneering): ten times the level, doubled or tripled, in the points of 2012 on). Spent, "all
 * altars will stop responding". Pray-at kneels as the surface's altars do; Quick-Recharge (6 October 2010: "to restore
 * prayer quickly during combat") does not. The messages are the surface altars'; the spent one is ours.
 *
 * Bones a floor's monsters drop can be offered at any of them for four times what burying gives, from 19 July 2010 on
 * (the wiki's Dungeoneering/Prayer, 2010-12: bones 18, bat bones 21.2, big bones 60, dragon bones 288), one after another
 * as at a house's altar, whose look and pace it has.
 */
object DungeonAltars {
    /** The two altars a room may hold (601's 51609 and 51610; Warped's are 634's 55992 and 55993, ours 53130 and 53131). */
    val ALTARS = listOf(51609, 51610)

    /** The bones a floor's monsters drop. */
    val BONES = listOf(Bones.DG_BONES, Bones.DG_BAT_BONES, Bones.DG_BIG_BONES, Bones.DG_DRAGON_BONES)
    private const val OFFERED = 4.0
    private const val OFFER_TICKS = 5
    private const val OFFER_ANIM = 896
    private const val OFFER_SPOT = 624

    /** Offers all [p]'s bones of the kind [id], one every [OFFER_TICKS], until they move or do something else. */
    fun offer(p: Player, id: Int) {
        if (Dungeon.of(p) == null) return
        val bones = BONES.firstOrNull { it.itemId == id } ?: return
        val start = p.location
        val spot = start.transform(p.direction, 1)
        submitIndividualPulse(p, object : Pulse(1) {
            override fun pulse(): Boolean {
                if (p.location != start || !removeItem(p, id)) return true
                delay = OFFER_TICKS
                animate(p, OFFER_ANIM)
                playAudio(p, Sounds.POH_OFFER_BONES_958)
                sendGraphics(OFFER_SPOT, spot)
                sendMessage(p, "The gods are very pleased with your offering.")
                rewardXP(p, Skills.PRAYER, bones.experience * OFFERED)
                return !inInventory(p, id)
            }
        })
    }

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
