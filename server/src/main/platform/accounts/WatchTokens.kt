package platform.accounts

import com.sun.net.httpserver.HttpExchange
import platform.agent.PlayerMcp
import platform.live.Http
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * A look at one character and nothing else: for a camera (deploy/camera.py) that must hold neither a password, nor a
 * Remember-me token, nor the token that plays the character. Whoever plays it trades that token for one of these
 * (POST /api/watch-token), which the game login takes in the password field for [LIFE_MS], with the watch's opcode alone
 * (LoginReadEvent: a login or a reconnect with it is refused). Its watch ends with it, moves nothing, pauses nobody
 * and is not sent the character's session key (platform.live.Watch). It is a login token's shape, kept as its hash in
 * this world's memory: one a character, the newest, and none after a restart.
 */
object WatchTokens {
    const val LIFE_MS = 600_000L
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val random = SecureRandom()
    /** Each character's token: its hash, and when it ends. */
    private val tokens = ConcurrentHashMap<String, Pair<String, Long>>()
    /** A test puts its own here. */
    @Volatile var clock: () -> Long = System::currentTimeMillis

    private fun key(name: String) = name.trim().lowercase().replace(' ', '_')

    /** A new token to look at [character]; the one before it ends. */
    fun issue(character: String): String {
        val now = clock()
        tokens.values.removeIf { it.second <= now }
        val token = String(CharArray(LoginTokens.LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        tokens[key(character)] = McpTokens.hash(token) to now + LIFE_MS
        return token
    }

    /** Whether [token] is one of these, whoever's: nothing else may be asked about it. */
    fun known(token: String): Boolean = LoginTokens.looksLike(token) && McpTokens.hash(token).let { h -> tokens.values.any { it.first == h } }

    /** When [token] ends, if it is [character]'s and still good; else null. */
    fun until(character: String, token: String): Long? =
        tokens[key(character)]?.takeIf { it.first == McpTokens.hash(token) && it.second > clock() }?.second

    /** POST /api/watch-token {"character"}, `Authorization: Bearer` a token that plays it: {"token", "seconds"}. */
    fun handle(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST"), 405)
        val character = PlayerMcp.mayLook(ex, Http.body(ex)["character"]?.toString()) ?: return
        Http.json(ex, mapOf("token" to issue(character), "seconds" to LIFE_MS / 1000))
    }
}
