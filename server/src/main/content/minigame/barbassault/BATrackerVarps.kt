package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Role
import core.api.LoginListener
import core.api.TickListener
import core.api.getVarp
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.world.repository.Repository

/**
 * What this client's BA Minigame plugin needs that the game's own screens don't show (RuneLite reads it from OSRS's
 * varbits): the wave a player is in with its launcher eggs, the eggs and healing scored so far, their honour points in
 * each role, and what the wave just won gave each role. Looked at every tick and sent where changed; all of it at login,
 * as the client may still hold another account's. Players only; bots get none. The client's BaVarps holds the same layout.
 */
class BATrackerVarps : LoginListener, TickListener {
    override fun login(player: Player) {
        if (!player.isArtificial) send(player, true)
    }

    override fun tick() {
        for (p in Repository.players) if (!p.isArtificial) send(p, false)
    }

    companion object {
        /** wave (4 bits, 0 in no wave), role (2), launcher red, green, blue, omega eggs (3 each), fighters, rangers, healers, runners all dead (1 each) */
        const val STATE = 3580
        /** the team's eggs collected (7 bits), eggs exploded (7), hitpoints healed (14) this wave */
        const val SCORE = 3581
        /** honour points: attacker and defender, then collector and healer (13 bits each) */
        const val POINTS = 3582
        /** the wave just won: points gained by attacker, defender, collector, healer (7 bits each) */
        const val GAINED = 3584
        /** the wave just won, points for or lost to: wrong attacks, runners past, eggs, healing, wrong poison (5 bits each) */
        const val BREAKDOWN = 3585

        private fun pack(bits: Int, vararg values: Int): Int {
            var v = 0
            for (i in values.indices) v = v or (values[i].coerceIn(0, (1 shl bits) - 1) shl (i * bits))
            return v
        }

        fun state(p: Player): Int {
            val s = BASessions.of(p) ?: return 0
            val role = s.role(p) ?: return 0
            return s.wave or (role.ordinal shl 4) or (pack(3, *s.stock) shl 6) or
                (pack(1, *Kind.values().map { if (s.allDead(it)) 1 else 0 }.toIntArray()) shl 18)
        }

        fun score(p: Player): Int {
            val s = BASessions.of(p) ?: return 0
            return pack(7, s.eggsCollected, s.eggsExploded) or (s.hpHealed.coerceIn(0, 16383) shl 14)
        }

        fun points(p: Player, a: Role, b: Role): Int = pack(13, BarbAssault.points(p, a), BarbAssault.points(p, b))

        private fun send(p: Player, all: Boolean) {
            val now = intArrayOf(state(p), score(p), points(p, Role.ATTACKER, Role.DEFENDER), points(p, Role.COLLECTOR, Role.HEALER))
            for (i in now.indices) if (all || getVarp(p, STATE + i) != now[i]) setVarp(p, STATE + i, now[i])
        }

        /** A won wave's points for all four roles (wave-complete's screen shows the player's own), ahead of its chat line. */
        fun won(p: Player, s: BASession) {
            val roles = Role.values()
            setVarp(p, GAINED, pack(7, *IntArray(roles.size) { if (s.wave == 10) 80 else (s.teamPoints() + s.rolePoints(roles[it])).coerceAtLeast(0) }))
            val rows = IntArray(9)
            if (s.wave < 10) for (r in roles) s.roleRows(r).forEachIndexed { i, n -> rows[i] += n }
            setVarp(p, BREAKDOWN, pack(5, rows[8], rows[0], rows[7], rows[5], rows[6]))
        }
    }
}
