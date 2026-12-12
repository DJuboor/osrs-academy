package platform.agent

import platform.live.Access
import platform.live.Live
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Agent sessions act only as themselves (rule M1). `login` over the MCP returns a key for that one character,
 * and `copilot_attach` returns one for the player who asked; a tool that acts as a player takes the character from the
 * key (the `key` argument, or the X-Academy-Agent-Key header for a client that holds one connection per agent), not from
 * its `player` argument. A key ends at that agent's logout, when its co-pilot session ends, or when a co-pilot claims
 * the character; a second login of an agent that is online (its password checked) gets the same key. A restart keeps
 * the key of each character the world logs back in, and a co-pilot's once its person's client is back (Restart).
 *
 * Keys are always issued and always checked when sent: a key that is not a live agent's is refused, and a `player`
 * argument that names someone else than the key's character is refused. **A key is required wherever the operator
 * token is** (platform.live.Access: every world but one whose config runs it open): there a tool that takes a player
 * refuses a call without one.
 */
object AgentKeys {
    const val HEADER = "X-Academy-Agent-Key"
    const val ARG = "key"

    private val random = SecureRandom()
    /** key -> character, and character -> its current key (one key per character). */
    private val byKey = ConcurrentHashMap<String, String>()
    private val byName = ConcurrentHashMap<String, String>()

    val enforced: Boolean get() = Access.enforced

    fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /** A new key for [player]'s character; the one it had before stops working. */
    fun issue(player: String): String {
        val n = Live.key(player)
        val bytes = ByteArray(24).also { random.nextBytes(it) }
        val key = bytes.joinToString("") { "%02x".format(it) }
        byName.put(n, key)?.let { byKey.remove(it) }
        byKey[key] = n
        return key
    }

    /** The key a login of [player] gets: while the character is [online], the one it has (its other sessions keep working);
     *  a login that brings it into the world, a new one, so a key from a session that ended without a logout stops working. */
    fun forLogin(player: String, online: Boolean = true): String = (if (online) byName[Live.key(player)] else null) ?: issue(player)

    /** [player]'s key stops working (logout, a co-pilot session's end). */
    fun revoke(player: String) { byName.remove(Live.key(player))?.let { byKey.remove(it) } }

    /** [player]'s key, or null with none. */
    fun keyOf(player: String): String? = byName[Live.key(player)]

    /** After a restart (Restart): [player]'s key from before it works again. */
    fun restore(player: String, key: String) {
        val n = Live.key(player)
        byName.put(n, key)?.let { byKey.remove(it) }
        byKey[key] = n
    }

    /** The character [key] acts as, or null for a key that is not (or no longer) an agent's. */
    fun nameFor(key: String): String? = byKey[key.trim()]

    /**
     * A tool call's arguments with the character taken from the key: [args]' own `key` or the [header]'s. [takesPlayer]
     * is whether the tool acts as or reads a player (its schema has `player`). Throws a ToolError, which the MCP returns
     * to the caller, for an unknown key, a key used for another character, or (switched on) a player tool called
     * without a key.
     */
    fun bind(args: Map<String, Any?>, header: String?, takesPlayer: Boolean, enforced: Boolean = this.enforced): Map<String, Any?> {
        val key = args[ARG]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: header?.trim()?.takeIf { it.isNotEmpty() }
        val rest = args - ARG
        if (!takesPlayer) return rest
        if (key == null) {
            if (enforced && rest["player"] != null)
                throw ToolError("this world takes the character from your login key: pass key (or the $HEADER header) from login's result")
            return rest
        }
        val asked = rest["player"]?.toString()?.takeIf { it.isNotBlank() }
        // worded as a logged-out player's refusal is, so a caller that logs in again on that does so here too
        val n = nameFor(key) ?: throw ToolError("${asked ?: "that key's character"} is not online; call login first (a key ends at logout)")
        if (asked != null && Live.key(asked) != n) throw ToolError("this key acts as $n, not $asked")
        return rest + ("player" to n)
    }

    /** The schema property a player tool lists beside `player`. */
    val property = mapOf("type" to "string", "description" to "your login key (from login's result); the tool acts as its character, and player may be left out")
}
