package content.skill.magic

import core.api.delayScript
import core.api.getAttribute
import core.api.getWorldTicks
import core.api.playGlobalAudio
import core.api.queueScript
import core.api.removeAttribute
import core.api.resetAnimator
import core.api.sendMessage
import core.api.setAttribute
import core.api.stopExecuting
import core.game.event.TeleportEvent
import core.game.interaction.MovementPulse
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.world.map.Location
import core.game.world.map.zone.ZoneRestriction

val HOME_ANIMATIONS = arrayOf(1722, 1723, 1724, 1725, 2798, 2799, 2800, 3195, 4643, 4645, 4646, 4847, 4848, 4849, 4850, 4851, 4852, 65535)
val HOME_GRAPHICS = arrayOf(775, 800, 801, 802, 803, 804, 1703, 1704, 1705, 1706, 1707, 1708, 1709, 1710, 1711, 1712, 1713, 65535)
fun getAudio(count: Int): Int {
    return when (count) {
        0 -> 193
        4 -> 194
        11 -> 195
        else -> -1
    }
}

private const val CHANNEL = "home-teleport:tick"

/**
 * Whether [player] is in Home Teleport's channel: a queued script, not a pulse, so nothing else reads it as busy; the
 * agent tools ask this, or their cast would answer "idle" at once while the player still stood there.
 */
fun homeTeleporting(player: Player): Boolean = getAttribute(player, CHANNEL, -10) >= getWorldTicks() - 1

/**
 * A hit, poison or the fight's own start drops the channel's script (a weak one) without a word, and the caster stood
 * there taking hits: once it stops a tick short of landing in a fight, the caster is told.
 */
private fun watchInterruption(player: Player) {
    core.game.world.GameWorld.Pulser.submit(object : core.game.system.task.Pulse(1, player) {
        override fun pulse(): Boolean {
            val last = getAttribute(player, CHANNEL, -10)
            if (last == -10) return true // landed
            if (last >= getWorldTicks() - 2) return false
            removeAttribute(player, CHANNEL)
            if (player.inCombat() || core.api.isPoisoned(player)) sendMessage(player, INTERRUPTED)
            return true
        }
    })
}

const val INTERRUPTED = "You are under attack: your home teleport was interrupted."

/** [arrived] runs when the teleport lands (not on a Daemonheim floor): the book's own task, as Varrock's Ancient home teleport. */
@JvmOverloads
fun homeTeleport(player: Player, home: Location, arrived: (Player) -> Unit = {}) {
    // academy: in a dungeon, home is the floor's start room, as Daemonheim's own home teleport; never out of it
    val dungeon = content.minigame.dungeoneering.Dungeon.of(player)
    val dest = dungeon?.home ?: home
    player.walkingQueue.reset()
    player.pulseManager.clear()
    if (player.timers.getTimer("teleblock") != null) {
        sendMessage(player, "A magical force prevents you from teleporting.")
        return
    }
    // a floor bars teleports out, not its own home teleport to its start room (it moved no one)
    if (player.locks.isTeleportLocked || (dungeon == null && player.zoneMonitor.isRestricted(ZoneRestriction.TELEPORT))) {
        sendMessage(player, "A magical force has stopped you from teleporting.")
        return
    }
    // a floor's home teleport is the way out of a fight to the start room: a monster's hit clears the victim's weak and normal
    // scripts (CombatPulse), which cancelled it on its first hit, so the button moved no one; it lands unless the floor is left
    // but the caster's own click to walk or to use something ends it, as it ends the surface's weak one (nothing did,
    // and the caster was taken to the start room however far they had walked): such a click runs a movement pulse
    val before = player.pulseManager.current
    setAttribute(player, CHANNEL, getWorldTicks())
    watchInterruption(player)
    queueScript(player, 0, if (dungeon != null) QueueStrength.SOFT else QueueStrength.WEAK) { stage ->
        // academy: the speedy home teleport (the Questing shop's scroll): OSRS's one sequence over the same 18 ticks, and its arrival
        val speedy = content.minigame.questing.QuestingItems.speedy(player)
        if (dungeon != null && content.minigame.dungeoneering.Dungeon.of(player) !== dungeon) {
            removeAttribute(player, CHANNEL)
            return@queueScript stopExecuting(player)
        }
        if (dungeon != null && player.pulseManager.current.let { it !== before && it is MovementPulse }) {
            removeAttribute(player, CHANNEL)
            resetAnimator(player)
            player.packetDispatch.sendGraphic(-1)
            return@queueScript stopExecuting(player)
        }
        setAttribute(player, CHANNEL, getWorldTicks())
        if (stage == 18) {
            removeAttribute(player, CHANNEL)
            if (dungeon != null) player.properties.combatPulse.stop() // out of the fight, as any teleport: not walking back to it
            player.properties.teleportLocation = dest
            player.dispatch(TeleportEvent(TeleportManager.TeleportType.NORMAL, TeleportMethod.SPELL, -1, dest))
            if (dungeon == null) arrived(player)
            if (speedy) {
                player.packetDispatch.sendGraphic(content.minigame.questing.QuestingItems.SPEEDY_ARRIVE_SPOT)
                player.packetDispatch.sendAnimation(content.minigame.questing.QuestingItems.SPEEDY_ARRIVE_SEQ)
            }
            return@queueScript stopExecuting(player)
        }
        playGlobalAudio(player.location, getAudio(stage))
        if (speedy) {
            if (stage == 0) {
                player.packetDispatch.sendGraphic(content.minigame.questing.QuestingItems.SPEEDY_SPOT)
                player.packetDispatch.sendAnimation(content.minigame.questing.QuestingItems.SPEEDY_SEQ)
            }
            return@queueScript delayScript(player, 1)
        }
        player.packetDispatch.sendGraphic(HOME_GRAPHICS[stage])
        player.packetDispatch.sendAnimation(HOME_ANIMATIONS[stage])
        return@queueScript delayScript(player, 1)
    }
}
