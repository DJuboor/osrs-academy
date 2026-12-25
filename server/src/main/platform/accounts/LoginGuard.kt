package platform.accounts

import core.net.IoSession
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * A network login's account check (a database read and a BCrypt hash, a few hundred ms), kept off the one thread that
 * reads and writes every connection, and counted. On that thread four wrong logins a second held every player's
 * packets; and nothing stopped a guess at a password, an owner's included, being made as often as the world could hash.
 * - The check runs on [THREADS] threads of its own with [QUEUE] waiting behind them; past that a login is told the login
 *   server is busy. One connection has one check at a time, and one address [IN_FLIGHT_PER_ADDRESS] at once: thirty
 *   connections logging one account in over and over held both threads, and nobody else got in.
 * - Wrong passwords are counted by address: past [PER_ADDRESS] in [WINDOW_MS] a login from it is refused before its
 *   password is hashed, until old ones age out.
 * - Every check of an account, right or wrong, is counted by account too ([mayTry]): past [PER_ACCOUNT] in [WINDOW_MS]
 *   from addresses it has not logged in from, the next from such an address is refused before the hash, however many
 *   addresses the guesser has. An address the account has logged in from has a budget of its own
 *   ([PER_KNOWN_ADDRESS]), so a guesser slows the account down for strangers and never locks its owner out at home.
 * - A wrong two-factor code is a wrong password from its address ([wrong]); codes have counts of their own, by account
 *   and address and kept in the accounts' database (TwoFactor.counted).
 * - An address is counted as [net] groups it: an IPv6 one by its /64, so one subscriber's block is one address.
 * - Where world.owner_networks lists networks, an owner or an administrator is checked only from them ([OwnerNetworks]).
 */
object LoginGuard {
    const val PER_ADDRESS = 10
    const val WINDOW_MS = 600_000L
    const val PER_ACCOUNT = 20
    const val PER_KNOWN_ADDRESS = 60
    const val IN_FLIGHT_PER_ADDRESS = 8
    private const val KNOWN_KEPT = 8
    // password checks: a BCrypt hash (cost 12) is ~250 ms of a core, so this pool bounds a burst of password logins
    // (~7 a second on 2 threads); it grows with the machine but leaves the tick its cores
    private val THREADS = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 8)
    private const val QUEUE = 256
    // remembered devices' token logins (a database read and a SHA-256): their own pool, so a burst of password logins
    // never holds up everyone reconnecting after an update
    private const val QUICK_THREADS = 4
    private const val QUICK_QUEUE = 2048

    @Volatile var wrong = platform.live.Guesses(PER_ADDRESS, Int.MAX_VALUE, WINDOW_MS)
    @Volatile var tries = platform.live.Guesses(PER_ACCOUNT, Int.MAX_VALUE, WINDOW_MS)
    @Volatile var ownTries = platform.live.Guesses(PER_KNOWN_ADDRESS, Int.MAX_VALUE, WINDOW_MS)
    /** The last few addresses each account logged in from with its password (since this world started). */
    private val known = ConcurrentHashMap<String, List<String>>()
    private val checks = ThreadPoolExecutor(THREADS, THREADS, 30, TimeUnit.SECONDS, ArrayBlockingQueue(QUEUE)) { r -> Thread(r, "login-check").apply { isDaemon = true } }
        .apply { allowCoreThreadTimeOut(true) }
    private val quick = ThreadPoolExecutor(QUICK_THREADS, QUICK_THREADS, 30, TimeUnit.SECONDS, ArrayBlockingQueue(QUICK_QUEUE)) { r -> Thread(r, "login-token").apply { isDaemon = true } }
        .apply { allowCoreThreadTimeOut(true) }
    private val waiting: MutableSet<Any> = ConcurrentHashMap.newKeySet()
    private val inFlight = ConcurrentHashMap<String, Int>()

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')
    private val V4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}")
    private val V6 = Regex("[0-9A-Fa-f:][0-9A-Fa-f:.]*") // a hex digit or ':' first: InetAddress reads it as a literal, never a name

    /**
     * [address] as every per-address limit counts it, keeping its first [v4] or [v6] bits: by default an IPv4 address
     * itself and an IPv6 one's /64, one subscriber's usual block, so stepping through it does not step past a limit
     * (Account's forgot counts networks: /24 and /48). One already written as a prefix ("2001:db8::/64", as the website
     * sends it) reads the same, an IPv4-mapped IPv6 one as its IPv4, and anything that is no address ("website") is
     * itself. Only literals are read: never a DNS lookup.
     */
    fun net(address: String, v4: Int = 32, v6: Int = 64): String {
        val bare = address.substringBefore('/').substringBefore('%')
        val ip = when {
            V4.matches(bare) -> bare.split('.').map { it.toInt() }.takeIf { b -> b.all { it <= 255 } }?.let { b -> InetAddress.getByAddress(ByteArray(4) { b[it].toByte() }) }
            ':' in bare && V6.matches(bare) -> try { InetAddress.getByName(bare) } catch (e: Exception) { null }
            else -> null
        } ?: return address
        val bits = if (ip is Inet4Address) v4 else v6
        val bytes = ip.address
        for (i in bytes.indices) bytes[i] = (bytes[i].toInt() and (0xff shl (8 - (bits - i * 8).coerceIn(0, 8)))).toByte()
        val kept = InetAddress.getByAddress(bytes).hostAddress
        return if (bits >= bytes.size * 8) kept else "$kept/$bits"
    }

    /** Whether a check of [account] from [address] may be made now; if so it is counted. */
    fun mayTry(account: String, address: String): Boolean {
        if (!OwnerNetworks.allows(account, address)) return false // an owner or administrator only from world.owner_networks
        val a = key(account)
        val at = net(address)
        return if (at in known[a].orEmpty()) {
            if (ownTries.blocked("$a@$at")) false else { ownTries.wrong("$a@$at"); true }
        } else if (tries.blocked(a)) false else { tries.wrong(a); true }
    }

    /**
     * [account]'s token was right from [address]: the check [mayTry] counted was no guess and cost no hash, so it is taken
     * back. A client that watches a character logs in with its token every five seconds until the character is in the
     * world, and spent the account's own checks at home in five minutes: its player was then refused.
     */
    fun tokenHeld(account: String, address: String) {
        val a = key(account)
        val at = net(address)
        if (at in known[a].orEmpty()) ownTries.right("$a@$at") else tries.right(a)
    }

    /** [account] logged in from [address] with its password: that address keeps a budget of its own ([mayTry]). */
    fun succeeded(account: String, address: String) {
        val at = net(address)
        known.merge(key(account), listOf(at)) { had, _ -> (had - at + at).takeLast(KNOWN_KEPT) }
    }

    /** Runs [check] for [session] on the check threads; false when the session has one waiting already, its address has
     *  [IN_FLIGHT_PER_ADDRESS], or the queue is full. */
    fun submit(session: IoSession, token: Boolean, check: () -> Unit): Boolean = submitAt(session, net(session.address), token, check)

    /** [token]: the login's password is a remembered device's token (LoginTokens.looksLike): it runs on the quick pool. */
    internal fun submitAt(session: Any, address: String, token: Boolean = false, check: () -> Unit): Boolean {
        if (!waiting.add(session)) return false
        var mine = false
        inFlight.compute(address) { _, n -> if ((n ?: 0) < IN_FLIGHT_PER_ADDRESS) { mine = true; (n ?: 0) + 1 } else n }
        if (!mine) { waiting.remove(session); return false }
        fun done() { waiting.remove(session); inFlight.compute(address) { _, n -> if (n == null || n <= 1) null else n - 1 } }
        return try {
            (if (token) quick else checks).execute { try { check() } finally { done() } }
            true
        } catch (e: RejectedExecutionException) {
            done()
            false
        }
    }
}
