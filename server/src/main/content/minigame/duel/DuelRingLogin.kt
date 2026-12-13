package content.minigame.duel

import core.api.TickListener
import core.api.LoginListener
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import core.tools.RandomFunction

/**
 * A duel cut short by the world's restart saved both fighters inside the ring, and a ring with no duel running holds
 * whoever stands in it: no step, no button, no drop, no teleport, and the forfeit trapdoor is out of reach (DuelArea's
 * handlers refuse all of it without a session); a champion's accept just before a restart can leave one there. At login
 * such a character is set down in the lobby, where a duel's end sets everyone down, and so is one found there on any
 * tick: a falling loser waits for its respawn, a winner already sent out keeps where it was sent, and the RL arena's
 * duellists end a match where they stand.
 */
class DuelRingLogin : LoginListener, TickListener {
    override fun login(player: Player) {
        if (player.getExtension<DuelSession>(DuelSession::class.java) != null) return // a reconnect into a running duel
        if (inRing(player)) player.location = RandomFunction.getRandomElement(DuelArea.RESPAWN_LOCATIONS)
    }

    override fun tick() {
        for (p in Repository.players) {
            if (p == null || !p.isActive || !inRing(p) || p.getExtension<DuelSession>(DuelSession::class.java) != null) continue
            if (DeathTask.isDead(p) || platform.rl.Duel.arenaCharacter(p)) continue
            if (p.properties.teleportLocation != null) continue // on its way out: a winner's teleport, set as its duel let go of it
            p.teleport(RandomFunction.getRandomElement(DuelArea.RESPAWN_LOCATIONS))
        }
    }

    private fun inRing(p: Player): Boolean {
        val l = p.location ?: return false
        return DuelArenaActivity.DUEL_AREAS.any { it.border.insideBorder(l) }
    }
}
