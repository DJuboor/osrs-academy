package content.skill.firemaking

import core.api.playAudio
import core.api.playAudioNearby
import core.api.resetAnimator
import core.api.animate
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import org.rs09.consts.Sounds

/**
 * The moment a fire catches. The tinderbox animation (733) loops until something else plays, so it ran on beside the
 * lit fire; a fire catching makes the 530 cache's fire-lit sound (2596).
 */
object FireCatch {
    const val LIT = Sounds.FIRE_LIT_2596

    /** [p]'s fire has caught: the tinderbox put away, and the flames' sound. */
    @JvmStatic fun caught(p: Player) {
        resetAnimator(p)
        playAudioNearby(p, LIT)
    }

    /** [p] lights something that takes at once (a range, a censer, a pillar): the tinderbox struck for [ticks], then it catches. */
    @JvmStatic fun strike(p: Player, ticks: Int = 2) {
        animate(p, ANIM)
        GameWorld.Pulser.submit(object : Pulse(ticks) { override fun pulse(): Boolean { if (p.isActive) caught(p); return true } })
    }
    const val ANIM = 733
}
