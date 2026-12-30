package core.game.system.command

import core.game.node.entity.player.Player
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet

/**
 * academy: the players' "/" commands (players get one slash set with /help; staff keep "::"). Every
 * player has them on every world, whatever the world's player_commands says. The client's list (the client's
 * AcademyChat.COMMANDS) completes them as they are typed and sends a chosen one as the command line "/name args"; a "/name"
 * said in chat (an older client) runs the same, before any chat. A "/" line whose first word is no command goes to the
 * clan channel as 530 had it, or answers "Unknown command" outside one: it never reaches public chat (PacketProcessor).
 * The Chat commands name a channel outright: /all (public), /clan, /private <name>, /reply; /c, /p and /r are the
 * familiar OSRS habits for three of them, run but not listed. 530 has no friends or trade channel (its clan chat is
 * OSRS's friends chat; Trade and Assist are filters), so there is no /friends or /trade.
 */
object PlayerCommands {
    class Entry(val name: String, val usage: String, val description: String, val group: String, val handle: (Player, List<String>) -> Unit)

    private val entries = linkedMapOf<String, Entry>()
    private val aliases = mapOf("c" to "clan", "p" to "all", "r" to "reply")

    init {
        // said as it is in the channel named, through chat's own path (filter, mute, flood limit): no word of it a command
        register("all", "/all <message>", "say it in public chat", "Chat") { player, words ->
            if (words.isEmpty()) return@register
            PacketProcessor.enqueue(Packet.ChatMessage(player, 0, words.joinToString(" "), channel = 'p'))
        }
        register("clan", "/clan <message>", "say it in your clan chat channel", "Chat") { player, words ->
            if (words.isEmpty()) return@register
            PacketProcessor.enqueue(Packet.ChatMessage(player, 0, words.joinToString(" "), channel = 'c'))
        }
        register("unkick", "/unkick <name>", "let a player you kicked back into your clan chat channel", "Chat") { player, words ->
            val clan = player.communication.clan ?: return@register player.sendMessage("You are not in a clan chat channel.")
            if (words.isEmpty()) return@register player.sendMessage("Type /unkick and the name.")
            clan.unkick(player, words.joinToString("_").lowercase())
        }
        register("private", "/private <name> <message>", "send a private message (a name's spaces as _)", "Chat") { player, words ->
            if (words.size < 2) return@register player.sendMessage("Type /private, the name, then the message.")
            PacketProcessor.enqueue(Packet.PrivateMessage(player, words[0].lowercase(), words.drop(1).joinToString(" ")))
        }
        register("reply", "/reply <message>", "reply to the last private message you were sent", "Chat") { player, words ->
            if (words.isEmpty()) return@register
            val to = player.getAttribute("replyTo", "")
            if (to.isEmpty()) player.sendMessage("Nobody has sent you a private message to reply to.")
            else PacketProcessor.enqueue(Packet.PrivateMessage(player, to, words.joinToString(" ")))
        }
    }

    fun register(name: String, usage: String, description: String, group: String = "Game", handle: (Player, List<String>) -> Unit) {
        if (group == platform.agent.AiPlay.GROUP && platform.agent.AiPlay.off()) return // no AI play on this world
        entries[name] = Entry(name, usage, description, group, handle)
    }

    private fun words(line: String) = line.trim().removePrefix("/").trim().split(Regex("\\s+"))
    private fun name(line: String) = words(line)[0].lowercase().let { aliases[it] ?: it }

    /** "/name ..." names a command of this set, an alias of one, or /help ([player]: not where it is kept from them). */
    fun known(line: String, player: Player? = null): Boolean = line.trim().startsWith("/") && !line.trim().startsWith("//") &&
        name(line).let { it == "help" && !(player != null && platform.live.AdminOnly.hidden(player)) || it in entries }

    /** Runs "/name args": a command, /help, or "Unknown command" for any other name. */
    fun run(player: Player, line: String) {
        val words = words(line)
        val name = name(line)
        when {
            name == "help" && !platform.live.AdminOnly.hidden(player) -> {
                entries.values.groupBy { it.group }.forEach { (group, cmds) ->
                    player.sendMessage("$group commands:")
                    cmds.forEach { player.sendMessage("<col=0000ff>${it.usage.replace('<', '(').replace('>', ')')}</col> - ${it.description}") }
                }
                player.sendMessage(if (platform.agent.AiPlay.off()) "Type / in the chat box for the rest." else "Type / in the chat box for the rest, the co-pilot's among them.")
            }
            name in entries -> entries.getValue(name).handle(player, words.drop(1).filter { it.isNotEmpty() })
            else -> unknown(player, line)
        }
    }

    fun unknown(player: Player, line: String) =
        player.sendMessage("Unknown command: /${words(line)[0].lowercase().replace('<', '(').replace('>', ')')}${if (platform.live.AdminOnly.hidden(player)) "" else " (try /help)"}")
}
