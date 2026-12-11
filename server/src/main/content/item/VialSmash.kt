package content.item

import content.area.barcrawl.BarcrawlManager
import core.api.LoginListener
import core.api.getAttribute
import core.api.queueScript
import core.api.sendMessage
import core.api.setAttribute
import core.api.setVarp
import core.api.stopExecuting
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player

/**
 * OSRS's vial smashing: a player who has finished Alfred Grimhand's Barcrawl smashes a potion's
 * empty vial as they drink its last dose, while it is on. OSRS teaches it at the Barbarian Outpost's guard once the
 * barcrawl is done; here finishing the barcrawl is enough. On from the start; All Settings' row (the academy client's
 * AcademySettings, shown once learnt) switches it through the Options tab's button [BUTTON].
 */
object VialSmash {
    const val ATTR_OFF = "/save:academy:vial-smash-off"
    const val VARP = 3994 // 0 not learnt, 1 learnt and off, 2 on: the client lists the row from 1
    const val BUTTON = 101 // academy: sent by the academy client's All Settings, no component of the cache's tab (SettingsTabInterface)
    const val MESSAGE = "You quickly smash the empty vial using the trick a Barbarian taught you."

    @JvmStatic fun learnt(player: Player): Boolean = BarcrawlManager.getInstance(player).isFinished

    /** Whether [player]'s finished potion leaves no vial. */
    @JvmStatic fun on(player: Player): Boolean = learnt(player) && !getAttribute(player, ATTR_OFF, false)

    @JvmStatic fun send(player: Player) = setVarp(player, VARP, if (!learnt(player)) 0 else if (on(player)) 2 else 1)

    @JvmStatic fun toggle(player: Player) {
        if (!learnt(player)) sendMessage(player, "You haven't learnt how to smash vials. The barbarians teach it to those who finish Alfred Grimhand's Barcrawl.")
        else {
            setAttribute(player, ATTR_OFF, on(player))
            sendMessage(player, if (on(player)) "You will now smash empty vials as you finish a potion." else "You will no longer smash empty vials.")
        }
        send(player)
    }

    class Login : LoginListener {
        override fun login(player: Player) {
            // two ticks on, once the save's attributes and the barcrawl are read
            queueScript(player, 2, QueueStrength.SOFT) { send(player); stopExecuting(player) }
        }
    }
}
