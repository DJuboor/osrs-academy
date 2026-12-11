package content.area.keldagrim

import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.game.component.Component
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.map.Direction
import core.game.world.map.Location
import org.rs09.consts.Components
import core.game.world.GameWorld
import core.api.*
import content.data.Quests

object KeldagrimCartMethods {
    @JvmStatic
    fun goToKeldagrim(player: Player){
        if (!hasRequirement(player, QuestReq(QuestRequirements.GIANT_DWARF, 10))) // academy: the carts run once Veldaban has let you loose in the city, as in 2009
            return
        GameWorld.Pulser.submit(TravelToKeldagrimPulse(player))
    }

    @JvmStatic
    fun leaveKeldagrimTo(player: Player, dest: Location){
        if (!hasRequirement(player, QuestReq(QuestRequirements.GIANT_DWARF, 10))) // academy: the carts run once Veldaban has let you loose in the city, as in 2009
            return
        GameWorld.Pulser.submit(TravelFromKeldagrimPulse(player,dest))
    }
}


class TravelFromKeldagrimPulse(val player: Player, val dest: Location): Pulse(){
    var counter = 0
    override fun pulse(): Boolean {
        when(counter++){
            0 -> player.lock().also { player.interfaceManager.open(Component(Components.FADE_FROM_BLACK_170)) }
            4 -> {
                player.properties.teleportLocation = Location.create(2911, 10171, 0)
                player.appearance.rideCart(true)
            }
            5 -> {
                player.walkingQueue.reset()
                player.walkingQueue.addPath(2936, 10171)
            }
            6 -> {
                player.interfaceManager.close(Component(Components.FADE_FROM_BLACK_170))
                player.interfaceManager.open(Component(Components.FADE_FROM_BLACK_170))
            }
            14 -> {
                player.interfaceManager.open(Component(Components.FADE_TO_BLACK_120))
            }
            21 -> {
                player.walkingQueue.reset()
                player.properties.teleportLocation = dest
                player.appearance.rideCart(false)
            }
            23 -> {
                player.interfaceManager.close(Component(Components.FADE_TO_BLACK_120))
                player.interfaceManager.open(Component(Components.FADE_FROM_BLACK_170))
            }
            25 -> {
                player.unlock()
                player.interfaceManager.close(Component(Components.FADE_FROM_BLACK_170))
                return true
            }
        }
        return false
    }
}

/**
 * A cart ride cut short (a logout or the world's restart mid-ride) saved the character on the track, where no step leads
 * off (a resident stood ten hours at 2942,10175, where the ride in sets you down): at login such a
 * character is set down where the ride into the city ends.
 */
class KeldagrimCartLogin : LoginListener {
    override fun login(player: Player) {
        val l = player.location ?: return
        if (l.z == 0 && (l.y == 10175 && l.x in 2915..2942 || l.y == 10171 && l.x in 2911..2936)) player.location = STATION
    }

    companion object {
        val STATION: Location = Location.create(2915, 10176, 0) // the ride in's last step off the cart
    }
}

class TravelToKeldagrimPulse(val player: Player) : Pulse(){
    var counter = 0
    var cartNPC = NPC(1544)
    override fun pulse(): Boolean {
        when(counter++){
            0 -> player.lock().also { player.interfaceManager.open(Component(115)) }
            3 -> player.properties.teleportLocation = Location.create(2942, 10175, 0).also { player.appearance.rideCart(true) }
            5 -> {
                player.walkingQueue.reset()
                player.walkingQueue.addPath(2915, 10175)
            }
            7 -> {
                player.interfaceManager.close(Component(115))
                player.interfaceManager.open(Component(170))
            }
            19 -> {
                player.interfaceManager.close(Component(170))
                player.unlock()
                player.appearance.rideCart(false)
                cartNPC.location = player.location
                cartNPC.direction = Direction.WEST
                cartNPC.init()
                player.properties.teleportLocation = player.location.transform(0,1,0)
            }
            33 -> return true.also { cartNPC.clear() }

        }
        return false
    }
}
