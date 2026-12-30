package core.game.system.command

import core.game.node.entity.player.Player
import core.ServerConstants
import core.api.sendChat
import core.game.node.entity.player.info.Rights
import core.game.world.GameWorld
import kotlin.collections.ArrayList

/**
 * Base class for Commands in the new system. Can pass a lambda as part of the constructor or after the constructor.
 * @author Ceikry, Player Name
 */
class Command(val name: String, val privilege: Privilege, val usage: String = "UNDOCUMENTED", val description: String = "UNDOCUMENTED", val handle: (Player, Array<String>) -> Unit) {
    /** academy: a staff command (moderation) answers to its rank even where the world's player_commands is off: a moderator could not mute on such a world. */
    var staff = false
    /** academy: who else may use it, whatever their own rights ("teleto": platform.live.Staff.mayTeleport). */
    var also: (Player) -> Boolean = { false }

    fun attemptHandling(player: Player, args: Array<String>?){
        args ?: return
        if (!platform.live.AdminOnly.mayRun(player, name)) { // academy: an administrator's alone here, on a dev world too
            if (name == "bank") sendChat(player, SILLY)
            return
        }
        val hasRights = player.rights == Rights.ADMINISTRATOR || ((ServerConstants.PLAYER_COMMANDS || staff) && player.rights.ordinal >= privilege.ordinal) || also(player)
        val isDev = GameWorld.settings?.isDevMode == true
        val isCheater = ServerConstants.I_AM_A_CHEATER
        if (hasRights || isDev || isCheater) {
            handle(player,args)
        } else if (ServerConstants.PLAYER_COMMANDS || args[0] == "bank") {
            // Authentically, if you attempt to use a command you shouldn't have access to, the game is supposed to say the below line.
            // We do this for all our custom commands if they are enabled (in which case this will only trigger for commands above your privilege level),
            // otherwise we only do it for the one command we have evidence existed authentically, "bank" (https://www.reddit.com/r/2007scape/comments/3n1c4d/hey_everyone_i_just_tried_to_do_something_very/)
            sendChat(player, SILLY)
        }
    }
}

private const val SILLY = "Hey, everyone, I just tried to do something very silly!"

object CommandMapping {
    private val mapping = hashMapOf<String, Command>()

    fun get(name: String): Command?{
        return mapping[name]
    }

    fun register(command: Command){
        mapping[command.name] = command
    }

    fun getCommands(): Array<Command> {
        return mapping.values.toTypedArray()
    }

    fun getPageIndices(rights: Int): IntArray {
        val list = ArrayList<Int>()
        list.add(0)

        var lineCounter = 0
        for ((index, command) in getCommands().filter { it.privilege.ordinal <= rights }.withIndex()) {

            lineCounter += 2
            if (command.usage.isNotEmpty()) lineCounter++
            if (command.description.isNotEmpty()) lineCounter++

            if (lineCounter > 306) {
                list.add(index)
                lineCounter = 0
            }
        }

        return list.toIntArray()
    }
}
