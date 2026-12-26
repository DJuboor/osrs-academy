package platform.live

import com.sun.net.httpserver.HttpExchange
import core.auth.AuthResponse
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.LogType
import core.game.node.entity.player.info.PlayerMonitor
import core.game.node.entity.player.info.Rights
import core.net.IoSession
import core.net.packet.`in`.Login
import core.net.packet.`in`.LoginInfo
import platform.accounts.LoginGuard
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * A character's connection moves to another client while it plays: a client that has a newer one ready behind it hands its
 * character over, and the player goes on where they stand. Nothing of the character is logged out, saved, stopped or
 * loaded: its fight, its walk and its open window go on, and only where its packets go changes.
 *
 * The client in the game asks for a ticket (POST /api/login-token/handover, with the session key and the login secret that
 * only its own login has), good once, for this character, for [LIFE_MS]. The new client logs in with it in the password's
 * field and the opcode [LOGIN]. It begins as a watcher (platform.live.Watch), so it is sent the whole of what the player's
 * client shows, and in that same tick it is the character's own connection ([take]): the old one gets the Logout packet
 * and closes. A handover that fails before then leaves the old client playing.
 */
object Handover {
    /** The login opcode of a handover (16 logs in, 18 reconnects, 19 watches). */
    const val LOGIN = 20
    const val LIFE_MS = 60_000L
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val LOGOUT_OPCODE = 86
    private val random = SecureRandom()
    /** Each character's ticket: its hash, and when it ends. */
    private val tickets = ConcurrentHashMap<String, Pair<String, Long>>()
    /** A test puts its own here. */
    @Volatile var clock: () -> Long = System::currentTimeMillis

    /** A new ticket for [character]; the one before it ends. */
    fun issue(character: String): String {
        val now = clock()
        tickets.values.removeIf { it.second <= now }
        val ticket = String(CharArray(LoginTokens.LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        tickets[Live.key(character)] = McpTokens.hash(ticket) to now + LIFE_MS
        return ticket
    }

    /** Whether [ticket] is [character]'s and still good: it is spent by this. */
    private fun spend(character: String, ticket: String): Boolean {
        val held = tickets[Live.key(character)] ?: return false
        return held.first == McpTokens.hash(ticket) && held.second > clock() && tickets.remove(Live.key(character), held)
    }

    /** Whether another client is on its way to [p]: its ticket is out, or it waits for its snapshot. Both are this server's alone (platform.relay.Passage). */
    fun coming(p: Player): Boolean = (tickets[Live.key(p.name)]?.second ?: 0L) > clock() || p.session?.watchers?.any { it.takes && it.session.isActive } == true

    /** POST /api/login-token/handover?player=: {"ticket", "seconds"}, to the client whose login it is. */
    fun handle(ex: HttpExchange) {
        val player = Http.query(ex)["player"] ?: ""
        if (!Access.requireLogin(ex, player)) return
        Http.json(ex, mapOf("ticket" to issue(player), "seconds" to LIFE_MS / 1000))
    }

    /** [session] logs in with a ticket as its password (LoginReadEvent, on the login pool). */
    fun login(session: IoSession, info: LoginInfo) {
        if (!spend(info.username, info.password)) { LoginGuard.wrong.wrong(LoginGuard.net(session.address)); session.write(AuthResponse.InvalidCredentials); return }
        val held = core.game.world.repository.Repository.getPlayerByName(info.username)
        if (held != null) refused(session, held)?.let { session.write(it); return }
        val rights = held?.details?.rights?.ordinal ?: 0
        session.loginSecret = info.loginSecret
        session.associatedUsername = info.username
        Watch.login(session, info, rights, takes = true)
    }

    /**
     * Whether [p], whose connection died, keeps its place in the world for its player to come back to: on a Dungeoneering
     * floor, which a logout ends for good with all that was found on it. The disconnection queue lets it go after five
     * minutes all the same. A player who logs out keeps nothing.
     */
    @JvmStatic fun kept(p: Player): Boolean = dropped(p) && content.minigame.dungeoneering.Dungeon.of(p) != null

    /** Whether [p] is still here though its connection is gone, and nobody asked for that. */
    fun dropped(p: Player): Boolean = !p.isArtificial && p.session?.isActive == false && p.isAfkLogout != true && !p.getAttribute(LEAVING, false)

    /** Whether [p]'s client says nothing on a connection that is still open here: its network vanished, or it is stuck. */
    private fun silent(p: Player): Boolean = p.session?.let { it.isActive && System.currentTimeMillis() - it.lastPing > IoSession.SILENT_MS } == true

    /** The player asks to log out: this is no lost connection. */
    fun leaving(p: Player) = p.setAttribute(LEAVING, true)
    private const val LEAVING = "logout:asked"

    /**
     * [session], whose login is checked, is [p]'s player back after their connection died, seen here ([dropped]) or not yet
     * ([silent]): they go on where they stand, as at a handover, in place of a logout there and a login. False: not so, or [p]
     * is dying or leaves just now.
     */
    fun resume(session: IoSession, info: LoginInfo, p: Player, rights: Int): Boolean {
        val queued = p.name in core.game.world.repository.Repository.disconnectionQueue
        if (!p.isActive || !(silent(p) && !queued || dropped(p) && queued)) return false
        refused(session, p)?.let { session.write(it); return true }
        session.loginSecret = info.loginSecret
        session.associatedUsername = info.username
        Watch.login(session, info, rights, takes = true)
        return true
    }

    /**
     * Why [session]'s address may not go on with [p], as an ordinary login from it would be answered (Login.proceedWith), or
     * null: the address is banned, or, where it is another than [p] played from, has its characters in this world already.
     * Another address is written down as a login's is: the staff's record of where an account was played from.
     */
    private fun refused(session: IoSession, p: Player): AuthResponse? {
        val address = session.address
        if (Moderation.refusesLogin(p.details, address)) return AuthResponse.AccountDisabled
        if (address == p.details.ipAddress) return null
        val staff = p.rights == Rights.ADMINISTRATOR || p.rights == Rights.PLAYER_MODERATOR
        if (!staff && Login.crowded(address)) return AuthResponse.LoginLimitExceeded
        PlayerMonitor.log(p, LogType.IP_LOG, address)
        return null
    }

    /** [w] has its snapshot and its first updates of [p]: from here on it is [p]'s connection. On the game thread. */
    internal fun take(p: Player, w: Watch.Watcher) {
        val old = p.session
        val new = w.session
        Watch.detach(w)
        val back = dropped(p) // its own player, after a lost connection
        if (!old.isActive && !back) { new.disconnect(); return } // the player is on their way out: the client logs in as ever
        if (back) core.game.world.repository.Repository.disconnectionQueue.remove(p.name)
        w.info.hiddenChat.addAll(p.renderInfo.hiddenChat)
        p.renderInfo = w.info
        // the frame is the old client's: a new one of another kind changes it below, as a client that changes its window does
        val window = new.clientInfo.windowMode
        new.clientInfo.windowMode = old.clientInfo.windowMode
        p.details.session = new
        new.`object` = p
        // whoever watched goes on watching
        synchronized(old) {
            new.watchers = old.watchers
            old.watchers = null
            new.watchers?.forEach { it.attached = new }
        }
        // nothing the old connection does from here reaches the player: it names no one (IoSession.getPlayer)
        old.`object` = null
        old.write(core.net.packet.IoBuffer(LOGOUT_OPCODE), true)
        old.disconnect("the player went on in another client")
        p.interfaceManager.switchWindowMode(window)
        Access.issue(p)
        Update.show(p)
    }
}
