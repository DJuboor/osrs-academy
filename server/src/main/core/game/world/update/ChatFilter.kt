package core.game.world.update

import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.system.communication.CommunicationInfo
import core.net.packet.PacketRepository
import core.net.packet.context.GameMessageContext
import core.net.packet.out.GameMessage
import core.tools.StringUtils

/**
 * academy: the public chat a player's own chat filter would not show is not sent to it. A 530 client takes every public
 * line and its filter hides them when drawing (the overhead text and the chat box), so a crowd's chat reached everyone
 * whose public chat was off. Only for a client that says it can take the lines back ([CAPABILITY], at login): an
 * older client gets every line as before. The chat box kept those lines and showed them once public chat was turned
 * on, so the world keeps a player's last [KEPT] hidden lines and sends them when its filter would show them
 * ([replay]), each placed in its chat box by its age (the client's AcademyChatReplay); the overhead text is a moment's, not
 * kept. Lines from players it ignores are dropped as its client drops them (only the admin crown passes an ignore),
 * and the staff's lines always go out.
 */
object ChatFilter {
    /** The login's capability letter for a client that places replayed lines (the client's AcademyChatReplay). */
    const val CAPABILITY = 'P'

    /** The hidden lines a player keeps for its chat box: its client's own holds 100 lines of every kind. */
    const val KEPT = 50

    /** A game message that is a replayed public line: then age in ms, the name icon, the speaker's name as a base-37
     *  long and the text, split by ':' (the client's AcademyChatReplay.MARK). */
    const val MARK = "\u0001pub:"

    /** A public line [observer]'s filter hid: when, by whom, and what. */
    class Line(@JvmField val at: Long, @JvmField val speaker: String, @JvmField val name37: Long, @JvmField val icon: Int, @JvmField val text: String)

    /** Whether [observer] is not to get [speaker]'s public chat this tick. */
    @JvmStatic
    fun hides(observer: Player, speaker: Player): Boolean {
        val chat = speaker.updateMasks.chat ?: return false
        if (observer.session?.clientInfo?.capabilities?.indexOf(CAPABILITY) ?: -1 < 0) return false
        if ((chat.chatIcon == 1 || chat.chatIcon == 2) && speaker.details.rank != Rights.REGULAR_PLAYER) return false // not a crown that is only shown (platform.live.Staff.crown)
        return ignores(observer, speaker) || !shows(observer, speaker)
    }

    /** Keeps the line [hides] held back from [observer] for its chat box, unless it is one its client would drop. */
    @JvmStatic
    fun keep(observer: Player, speaker: Player) {
        if (ignores(observer, speaker)) return
        val chat = speaker.updateMasks.chat ?: return
        val kept = observer.renderInfo.hiddenChat
        synchronized(kept) {
            kept.addLast(Line(platform.clock.GameClock.millis(), speaker.name, StringUtils.stringToLong(speaker.username), chat.chatIcon, chat.text))
            if (kept.size > KEPT) kept.removeFirst()
        }
    }

    /** [player]'s public chat filter changed: the kept lines it now shows go to its chat box, oldest first. */
    @JvmStatic
    fun replay(player: Player) {
        val kept = player.renderInfo.hiddenChat
        val now = platform.clock.GameClock.millis()
        val shown = synchronized(kept) {
            val shown = kept.filter { line -> shows(player, line.speaker) }
            kept.removeAll(shown.toSet())
            shown
        }
        for (line in shown) PacketRepository.send(GameMessage::class.java, GameMessageContext(player, "$MARK${now - line.at}:${line.icon}:${line.name37}:${line.text}"))
    }

    private fun ignores(observer: Player, speaker: Player) = observer.communication.blocked.contains(speaker.name)

    /** Whether [observer]'s public filter shows [speaker]'s lines: on (0) and its "show" (3) do, friends (1) only a
     *  friend's, off (2) none (the client's ScriptRunner's overhead test). */
    private fun shows(observer: Player, speaker: Player) = shows(observer, speaker.name)

    private fun shows(observer: Player, speaker: String) = when (observer.settings.publicChatSetting) {
        1 -> CommunicationInfo.hasContact(observer, speaker)
        2 -> false
        else -> true
    }
}
