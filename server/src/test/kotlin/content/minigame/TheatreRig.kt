package content.minigame

import TestUtils
import content.minigame.theatreofblood.Theatre
import content.minigame.theatreofblood.Theatre.Mode
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.timer.TimerRegistry
import core.game.system.timer.impl.Frozen
import core.game.world.map.RegionManager

/** A room of the Theatre of Blood and a strong player in it, for each boss's tests. */
object TheatreRig {
    init {
        TestUtils.preTestSetup()
        Theatre.Listeners().let { it.defineListeners(); it.defineDestinationOverrides() }
        TimerRegistry.registerTimer(Frozen())
        Theatre.Creatures().let { NPCBehavior.register(it.ids, it) } // as ClassScanner does
    }

    fun go(n: Int) = TestUtils.advanceTicks(n, false)

    /** [p] where they are being sent, at once. */
    fun land(p: Player) { p.properties.teleportLocation?.let { p.location = it }; p.properties.teleportLocation = null }

    @Suppress("UNCHECKED_CAST")
    fun <F : Theatre.Room> inRoom(name: String, place: Theatre.Place, mode: Mode, block: (Player, F) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        for (s in listOf(Skills.HITPOINTS, Skills.PRAYER, Skills.ATTACK, Skills.MAGIC, Skills.RANGE)) p.skills.setStaticLevel(s, 99)
        p.skills.lifepoints = 99; p.skills.prayerPoints = 99.0
        val f = Theatre.enter(p, mode, place) as F
        try { land(p); block(p, f) } finally { f.raid.end() }
    }

    /** Through the barrier, the fight begun. */
    fun <F : Theatre.Room> fighting(name: String, place: Theatre.Place, mode: Mode, block: (Player, F) -> Unit) = inRoom<F>(name, place, mode) { p, f -> f.pass(p); land(p); block(p, f) }

    /** The room's floor as walking has it, for a failure to show. */
    fun map(f: Theatre.Room, xs: IntRange, ys: IntRange) = ys.reversed().joinToString("\n") { y -> "%2d ".format(y) + xs.joinToString("") { x -> if (RegionManager.getClippingFlag(f.local(x, y)) and 0x12c0100 == 0) "." else "#" } }
}
