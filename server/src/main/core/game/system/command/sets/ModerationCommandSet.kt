package core.game.system.command.sets

import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.plugin.Initializable
import core.game.system.command.Command
import core.game.system.command.CommandMapping
import platform.live.Moderation
import platform.live.Moderation.By
import platform.live.Reports
import core.game.system.command.Privilege
import core.game.world.GameWorld
import core.game.world.repository.Repository
import java.util.concurrent.TimeUnit

@Initializable
/**
 * Moderation commands
 * @author Ceikry
 */
class ModerationCommandSet : CommandSet(Privilege.MODERATOR){
    override fun defineCommands() {
        val MAX_JAIL_TIME = 1800 //Max jail time (in seconds)


        // academy: mutes, bans, kicks, address bans, the reports and the log are platform.live.Moderation's: it checks the rank
        // again itself, keeps each in the account's row or its own tables (so they hold across worlds and restarts) and
        // logs who did what to whom and why. They are staff commands: a moderator has them on a world with player_commands off.
        fun staff(name: String, privilege: Privilege, usage: String, description: String, handle: (Player, Array<String>) -> String?) {
            CommandMapping.register(Command(name, privilege, usage, description) { player, args ->
                try {
                    handle(player, args)?.let { notify(player, it) }
                } catch (e: Moderation.Refused) {
                    reject(player, e.message ?: "Refused.")
                }
            }.also { it.staff = true })
        }
        fun name(args: Array<String>, usage: String) = args.getOrNull(1) ?: throw Moderation.Refused("Usage: $usage")
        fun rest(args: Array<String>, from: Int) = args.drop(from).joinToString(" ")
        fun time(args: Array<String>, usage: String) = Moderation.duration(args.getOrNull(2) ?: throw Moderation.Refused("Usage: $usage"))

        staff("kick", Privilege.MODERATOR, "::kick <lt>player<gt> [reason]", "Disconnects the player from the game.") { player, args ->
            Moderation.kick(By.of(player), name(args, "::kick player [reason]"), rest(args, 2))
        }
        staff("mute", Privilege.MODERATOR, "::mute <lt>player<gt> <lt>time<gt> [reason]", "Mutes the player: no public, clan or private chat. Time: 30m, 12h, 7d (a moderator's most), perm.") { player, args ->
            Moderation.mute(By.of(player), name(args, "::mute player time [reason]"), time(args, "::mute player time [reason]"), rest(args, 3))
        }
        staff("unmute", Privilege.MODERATOR, "::unmute <lt>player<gt>", "Lifts the player's mute.") { player, args ->
            Moderation.unmute(By.of(player), name(args, "::unmute player"), rest(args, 2))
        }
        staff("ban", Privilege.MODERATOR, "::ban <lt>player<gt> <lt>time<gt> [reason]", "Bans the account and kicks it. Time: 30m, 12h, 7d (a moderator's most), perm.") { player, args ->
            Moderation.ban(By.of(player), name(args, "::ban player time [reason]"), time(args, "::ban player time [reason]"), rest(args, 3))
        }
        staff("unban", Privilege.MODERATOR, "::unban <lt>player<gt>", "Lifts the account's ban.") { player, args ->
            Moderation.unban(By.of(player), name(args, "::unban player"), rest(args, 2))
        }
        staff("ipban", Privilege.ADMIN, "::ipban <lt>player or address<gt> <lt>time<gt> [reason]", "Bans an address (a player's last one): no login and no new account from it.") { player, args ->
            Moderation.banAddress(By.of(player), name(args, "::ipban player-or-address time [reason]"), time(args, "::ipban player-or-address time [reason]"), rest(args, 3))
        }
        staff("unipban", Privilege.ADMIN, "::unipban <lt>address<gt>", "Lifts an address ban.") { player, args ->
            Moderation.unbanAddress(By.of(player), name(args, "::unipban address"), rest(args, 2))
        }
        staff("alts", Privilege.MODERATOR, "::alts <lt>player<gt>", "The other accounts that last played from the player's address.") { player, args ->
            val a = Moderation.alts(By.of(player), name(args, "::alts player"))
            val others = a["others"] as List<*>
            "${a["account"]}${a["address"]?.let { " ($it)" } ?: ""}${if (a["addressBanned"] == true) " [address banned]" else ""}: " + if (others.isEmpty()) "no other accounts." else others.joinToString()
        }
        staff("reports", Privilege.MODERATOR, "::reports [number]", "The latest Report Abuse reports; with a number, that report and what its player last said.") { player, args ->
            if (By.of(player).rights < 1) throw Moderation.Refused("Only staff can do that.")
            val reports = Reports.latest()
            val n = args.getOrNull(1)?.toIntOrNull()
            if (n == null) {
                if (reports.isEmpty()) notify(player, "No reports.")
                reports.take(10).forEachIndexed { i, r -> notify(player, Moderation.reportLine(i + 1, r as Map<*, *>)) }
            } else {
                val r = reports.getOrNull(n - 1) as? Map<*, *> ?: throw Moderation.Refused("There is no report #$n.")
                notify(player, Moderation.reportLine(n, r))
                (r["chat"] as? List<*>).orEmpty().forEach { notify(player, "  ${r["target"]}: $it") }
            }
            null
        }
        staff("modlog", Privilege.MODERATOR, "::modlog [player]", "The moderation log's latest lines: who did what to whom, when and why.") { player, args ->
            if (By.of(player).rights < 1) throw Moderation.Refused("Only staff can do that.")
            val lines = Moderation.log(10, args.getOrNull(1))
            if (lines.isEmpty()) notify(player, "Nothing logged.")
            lines.forEach { notify(player, Moderation.line(it)) }
            null
        }

        /**
         * Jail a player
         * =============================================================================================================
         */
        define("jail", Privilege.MODERATOR, "::jail <lt>SECONDS<gt> <lt>USERNAME<gt>", "Sends the player to the jail cells in Varrock."){player,args ->
            if(args.size < 3) {
                reject(player,"Usage: ::jail <seconds> <player>")
            }

            val timeSeconds = args[1].toIntOrNull()
            if(timeSeconds == null){
                reject(player, "<seconds> Must be a valid integer!")
            }
            if(timeSeconds!! > MAX_JAIL_TIME){
                reject(player, "Maximum jail time is $MAX_JAIL_TIME seconds.")
            }
            val name = args.slice(2 until args.size).joinToString("_")
            val otherPlayer = Repository.getPlayerByName(name)
            if(otherPlayer == null){
                reject(player, "Can not find $name in the player list!")
            }

            if (otherPlayer?.rights == Rights.ADMINISTRATOR){
                reject(player, "You cannot jail $name, they are a god. Nice try though ${player.username}!")
            }

            notify(player, "Jailing ${otherPlayer!!.username} for $timeSeconds seconds.")
            notify(otherPlayer, "${player.username} has jailed you for $timeSeconds seconds.")
            GameWorld.Pulser.submit(object : Pulse(3){
                val originalLoc = otherPlayer.location
                val releaseTime = platform.clock.GameClock.wallMillis() + TimeUnit.SECONDS.toMillis(timeSeconds.toLong()) // academy: game clock
                override fun pulse(): Boolean {
                    val done = platform.clock.GameClock.wallMillis() >= releaseTime // academy: game clock
                    if(otherPlayer.location != Location.create(3228, 3407, 0)){
                        otherPlayer.properties.teleportLocation = Location.create(3228, 3407, 0)
                    }
                    if(done){
                        otherPlayer.properties.teleportLocation = originalLoc
                    }
                    return done
                }
            })
        }
        /**
         * =============================================================================================================
         */

        define("getattribute", Privilege.ADMIN, "::getattribute <lt>username<gt> <lt>attribute<gt>", "Gets the value of an attribute for a player.") {player, args ->
            val username = args.getOrNull(1) ?: ""
            val attribute = args.getOrNull(2) ?: ""
            if (username.isEmpty() || attribute.isEmpty()) {
                reject(player, "Usage: ::getattribute username attribute")
                return@define
            }
            val p = Repository.getPlayerByName(username)
            if (p == null) {
                reject(player, "Unable to find player $username.")
                return@define
            }
            val value = p.getAttribute<Any>(attribute)
            if (value == null) {
                reject(player, "Unable to find attribute $attribute for player $username.")
                return@define
            }
            notify(player, "Attribute $attribute for player $username is $value.")
        }
    }
}
