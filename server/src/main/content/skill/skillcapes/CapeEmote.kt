package content.skill.skillcapes

import core.game.node.entity.impl.Animator
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import content.skill.SkillingItems

/**
 * The Skillcape emote for the academy's capes (Emotes.SKILLCAPE): 530 has none for them. Every Max cape plays [MONTAGE],
 * a few skillcape emotes in turn for [STEP] ticks each (about 7 s), as OSRS's is a montage of skill animations; the
 * Skilling master's cape plays the Woodcutting cape's; the Questing cape (content.minigame.questing.QuestingItems, a teal
 * recolour of the quest point cape's models) the quest point cape's, graphic 816 in its own colours.
 */
object CapeEmote {
    /** (graphic, animation) as Emotes.SKILLCAPE_INFO has them: Attack, Magic, Fishing and Agility. */
    val MONTAGE = listOf(823 to 4959, 813 to 4939, 819 to 4951, 830 to 4977)
    const val STEP = 3
    private val WOODCUTTING = 822 to 4957
    /** The quest point cape's row of Emotes.SKILLCAPE_INFO. */
    private val QUEST_POINT = 816 to 4945

    /** Plays [capeId]'s emote, false when it isn't one of the academy's capes. */
    @JvmStatic
    fun play(player: Player, capeId: Int): Boolean {
        when {
            MaxCape.isCape(capeId) -> montage(player)
            capeId == SkillingItems.CAPE || capeId == SkillingItems.CAPE_TRIMMED -> emote(player, WOODCUTTING, Animation.create(WOODCUTTING.second).duration)
            capeId == content.minigame.questing.QuestingItems.CAPE -> emote(player, QUEST_POINT, Animation.create(QUEST_POINT.second).duration)
            else -> return false
        }
        return true
    }

    private fun emote(player: Player, emote: Pair<Int, Int>, lock: Int) {
        player.animator.animate(Animation(emote.second), Graphics(emote.first))
        player.locks.lock("emote", lock)
        player.locks.lock(lock)
    }

    private fun montage(player: Player) {
        emote(player, MONTAGE[0], MONTAGE.size * STEP)
        GameWorld.Pulser.submit(object : Pulse(STEP, player) {
            var next = 1
            override fun pulse(): Boolean {
                if (next == MONTAGE.size) {
                    player.animator.animate(Animator.RESET_A)
                    return true
                }
                player.animator.animate(Animation(MONTAGE[next].second), Graphics(MONTAGE[next++].first))
                return false
            }
        })
    }
}
