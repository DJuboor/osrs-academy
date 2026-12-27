package platform.live

import com.sun.net.httpserver.HttpExchange
import core.ServerConstants
import core.api.LoginListener
import core.api.LogoutListener
import core.api.log
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.tools.Log
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Wrong guesses at a secret a person chose (a world owner's password): at most [perAddress] from one address and
 * [inAll] from everyone (no cap unless given: one let a few addresses close a page for all) within [windowMs]. Past
 * either, [blocked] is true and the caller refuses without checking the
 * secret, until old guesses age out (rule M5). The operator token and the session keys are long random values,
 * so they are only compared: a limit on those would let anyone on the network lock the residents out.
 */
class Guesses(private val perAddress: Int = 5, private val inAll: Int = Int.MAX_VALUE, private val windowMs: Long = 60_000, private val now: () -> Long = System::currentTimeMillis) {
    private val wrong = HashMap<String, ArrayDeque<Long>>()
    /** What [address] is counted under, whoever asks: a network's block is one address, anything else itself. */
    private fun key(address: String) = platform.accounts.LoginGuard.net(address)

    @Synchronized fun blocked(address: String): Boolean {
        prune()
        return (wrong[key(address)]?.size ?: 0) >= perAddress || wrong.values.sumOf { it.size } >= inAll
    }

    @Synchronized fun wrong(address: String) {
        prune()
        wrong.getOrPut(key(address)) { ArrayDeque() }.addLast(now())
    }

    /** The last one counted for [address] was no guess: it is taken back. */
    @Synchronized fun right(address: String) { wrong[key(address)]?.removeLastOrNull() }

    private fun prune() {
        val cut = now() - windowMs
        wrong.values.forEach { q -> while (q.isNotEmpty() && q.first() < cut) q.removeFirst() }
        wrong.values.removeIf { it.isEmpty() }
    }
}

/**
 * Who is asking, and with what: the checks every route of the layer's HTTP makes (rule M1). A route is one of
 * - public: no per-player data (prices, item stats, the world's settings, the hiscores without banks, the sprites);
 * - a player's own (the quest helper, the co-pilot panel, /api/player/...): the session key the world made at that
 *   player's login and sent to their client over the game connection (two varps), in the X-Academy-Key header;
 * - the operator's (/mcp, every write, the live feed, positions, chat, anyone's data): the operator token, in the
 *   X-Academy-Token header (the agents, scripts).
 *
 * The research token ([research]), in the same header, is the RL fight server's and the champions' arena's: /env/step
 * and the few /mcp tools they drive characters with (platform.agent.Mcp.RESEARCH), nothing else. A leak from those
 * services then reaches no fixture, login, anyone's data or chat. It is data/academy/research.token, made and re-read as
 * the operator token is.
 *
 * The token is a file on the host, data/academy/operator.token, beside the update token. **A world enforces unless its
 * config says otherwise**: where the file is missing the world makes it (a random value only the host's owner can
 * read) and logs where it is. The one way to run open is `agent_http_open = true` under [world] in the world's config,
 * for development on one's own machine: then every route answers anyone who can reach the port, and the layer says so
 * in one warning line at startup. The file is looked at again every few seconds, so a changed token needs no restart
 * (server/src/main/platform/agent/README.md).
 */
object Access {
    const val TOKEN_HEADER = "X-Academy-Token"
    const val KEY_HEADER = "X-Academy-Key"
    /**
     * The session key's two halves, as the client reads them (the client's AcademySession). Not 3441 and 3442, the rune pouch's
     * second and third (content.skill.slayer.RunePouchVarps): the key's resend wiped the pouch, and a pouch change the key
     * (no spells lit from the pouch, and bug reports answered 401).
     */
    const val VARP_KEY_HI = 3996
    const val VARP_KEY_LO = 3997
    /** 1 for a world owner (WorldPreset.ownerName), sent with the key: the client asks /api/world/staff only then. */
    const val VARP_OWNER = 3998
    /** The world's tick in ms, and its level curve's divisor in hundredths (the client's GlobalJsonConfig). */
    const val VARP_TICK = 3991
    const val VARP_CURVE = 3992
    internal const val KEY_ATTR = "academy:session-key"
    private const val RECHECK_MS = 5000L
    /** A refused request re-sends a player's key at most this often ([resend]). */
    const val RESEND_MS = 5000L
    private val resent = ConcurrentHashMap<String, Long>()

    val guesses = Guesses()
    private val keys = ConcurrentHashMap<String, String>()
    /** Each online player's login secret (IoSession.loginSecret) and when that login was, by the same name as [keys]; none for a client that sent none. */
    private val secrets = ConcurrentHashMap<String, Pair<String, Long>>()
    private val random = SecureRandom()

    /** The token's file on the host (a test puts its own here). */
    @Volatile var file: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/operator.token") }
        set(value) { field = value; checkedAt = 0 }
    /** Whether the world's config opens the port to anyone (a test puts its own answer here). */
    @Volatile var open: () -> Boolean = { ServerConfigParser.tomlData?.getBoolean("world.agent_http_open") == true }
        set(value) { field = value; checkedAt = 0 }
    /** The proxies whose X-Forwarded-For (and -Proto) is believed: `trusted_proxies` under [world] in the world's config,
     *  addresses or CIDR blocks separated by commas (the TLS proxy's, as the world sees it); none by default. A test puts
     *  its own here. */
    @Volatile var trustedProxies: () -> String = { try { ServerConfigParser.tomlData?.getString("world.trusted_proxies") ?: "" } catch (e: Exception) { "" } }
    /** The research token's file, beside the operator token's (a test puts its own here). */
    @Volatile var researchFile: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/research.token") }
        set(value) { field = value; checkedAt = 0 }
    @Volatile private var token: String? = null
    @Volatile private var researchToken: String? = null
    @Volatile private var checkedAt = 0L

    private fun hex(bytes: Int) = ByteArray(bytes).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** The token in [f]; a world without one makes it, readable by the file's owner only. */
    private fun read(f: File, what: String): String {
        f.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val made = hex(24)
        f.parentFile?.mkdirs()
        f.createNewFile()
        f.setReadable(false, false); f.setReadable(true, true)
        f.writeText(made + "\n")
        log(this::class.java, Log.WARN, "$what created at ${f.absolutePath}: the agent layer's HTTP asks for it ($TOKEN_HEADER)")
        return made
    }

    /** [f]'s token, null on a world run open; a file that can't be read or made never opens the port: [was] stands, or one nobody has. */
    private fun held(f: File, what: String, was: String?): String? = if (open()) null else try { read(f, what) } catch (e: Exception) {
        was ?: hex(24).also { log(this::class.java, Log.ERR, "$what: ${f.absolutePath} can't be read or made ($e), so the agent layer's HTTP refuses it until it can") }
    }

    /** The operator token, or null on a world whose config runs it open (nothing is enforced). */
    @Synchronized fun token(): String? {
        val now = System.currentTimeMillis()
        if (now - checkedAt > RECHECK_MS) {
            token = held(file(), "operator token", token)
            researchToken = held(researchFile(), "research token", researchToken)
            checkedAt = now
        }
        return token
    }

    /** The research token, or null on a world whose config runs it open. */
    @Synchronized fun research(): String? { token(); return researchToken }

    val enforced: Boolean get() = token() != null

    private fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    /**
     * A request header by its name, else by its old name (X-Lab-Key for X-Academy-Key): clients not yet updated and
     * published agent images still send those. Its value, trimmed; null when neither is there or it is empty.
     */
    fun header(ex: HttpExchange, name: String): String? =
        (ex.requestHeaders.getFirst(name) ?: ex.requestHeaders.getFirst(name.replace("X-Academy-", "X-Lab-")))?.trim()?.takeIf { it.isNotEmpty() }

    /** Whether the request is the operator's: it carries the token, or the world runs open. */
    fun operator(ex: HttpExchange): Boolean {
        val want = token() ?: return true
        val got = header(ex, TOKEN_HEADER) ?: return false
        return same(got, want)
    }

    /** Whether the request carries the research token (header only: the services send it so). Never true on a world run
     *  open, where [operator] already is. */
    fun research(ex: HttpExchange): Boolean {
        val want = research() ?: return false
        val got = header(ex, TOKEN_HEADER) ?: return false
        return same(got, want)
    }

    /** For an operator route: true to go on; otherwise the request has been answered 401. */
    fun requireOperator(ex: HttpExchange): Boolean {
        if (operator(ex)) return true
        Http.json(ex, mapOf("error" to "the operator token is needed ($TOKEN_HEADER)"), 401)
        return false
    }

    /** Whether the request may read [player]'s own data: the operator, or that player's client with its session key ([key]:
     *  of one who plays on another server yet). */
    fun player(ex: HttpExchange, player: String, key: String? = null): Boolean {
        if (operator(ex)) return true
        val want = key ?: keys[Live.key(player)] ?: return false
        val got = header(ex, KEY_HEADER)
        if (got != null && same(got, want)) return true
        resend(player, want)
        return false
    }

    /**
     * A refused request for a player who is online: their client is sent its current key again, so its retry signs
     * with it. The login's varps can be lost, and a client kept signing with a key its world no longer held (a
     * bug report through the world's restart was answered 401). The key goes only to that player's client.
     */
    internal fun resend(player: String, key: String, now: Long = System.currentTimeMillis()): Boolean {
        // once in RESEND_MS a player: every refusal queued work for the game thread, so a flood of keyless requests
        // naming someone re-sent their varps every tick and grew the game thread's queue without bound
        var due = false
        resent.compute(key) { _, last -> if (last == null || now - last >= RESEND_MS) { due = true; now } else last }
        if (!due) return false
        if (resent.size > 10_000) resent.entries.removeIf { now - it.value >= RESEND_MS }
        platform.agent.Agents.onGame {
            val p = core.game.world.repository.Repository.getPlayerByName(Live.key(player))
            if (p != null && p.isActive && p.getAttribute<String?>(KEY_ATTR, null) == key) send(p, key)
        }
        return true
    }

    /** What else a client is told with its key: whether its player is an owner, and the world's own tick and level curve (its config is one world's, whichever it plays). */
    private fun about(p: Player) {
        setVarp(p, VARP_OWNER, if (WorldPreset.ownerName(p.username)) 1 else 0)
        setVarp(p, VARP_TICK, ServerConstants.TICK_MS.toInt())
        setVarp(p, VARP_CURVE, Math.round(ServerConstants.XP_CURVE_DIVISOR * 100).toInt())
    }

    private fun send(p: Player, key: String) {
        setVarp(p, VARP_KEY_HI, key.substring(0, 8).toLong(16).toInt())
        setVarp(p, VARP_KEY_LO, key.substring(8).toLong(16).toInt())
        about(p)
    }

    const val LOGIN_HEADER = "X-Academy-Login"

    /**
     * For a route that hands out something that outlives the session (a login token): [player]'s session key and their
     * login secret in [LOGIN_HEADER]. The key travels as varps on the plain game connection, so an eavesdropper can read
     * it; the secret went only inside the login's RSA block. True to go on; otherwise answered 401.
     */
    fun requireLogin(ex: HttpExchange, player: String): Boolean {
        if (!requirePlayer(ex, player)) return false
        if (hasLogin(ex, player)) return true
        Http.json(ex, mapOf("error" to "this login's secret is needed ($LOGIN_HEADER): an older client updates first"), 401)
        return false
    }

    /** Whether the request carries [player]'s login secret in [LOGIN_HEADER] (answers nothing), of a login since the name
     *  joined its account, if it is on one (McpTokens.link). */
    fun hasLogin(ex: HttpExchange, player: String): Boolean {
        val (want, at) = secrets[Live.key(player)] ?: return false
        val got = header(ex, LOGIN_HEADER) ?: return false
        return same(got, want) && (platform.accounts.McpTokens.joined(player) ?: 0L) <= at
    }

    /** For a player's own route: true to go on; otherwise the request has been answered 401. */
    fun requirePlayer(ex: HttpExchange, player: String, key: String? = null): Boolean {
        if (player(ex, player, key)) return true
        Http.json(ex, mapOf("error" to "this player's session key is needed ($KEY_HEADER)"), 401)
        return false
    }

    /** A new session key for [p], sent to its client as two varps. On the game thread, at login. */
    fun issue(p: Player): String {
        fun half(): Int { while (true) { val v = random.nextInt(); if (v != 0) return v } }
        val hi = half(); val lo = half()
        val key = "%08x%08x".format(hi, lo)
        keys[Live.key(p)] = key
        val secret = p.session?.loginSecret
        if (secret.isNullOrEmpty()) secrets.remove(Live.key(p)) else secrets[Live.key(p)] = secret to System.currentTimeMillis()
        p.setAttribute(KEY_ATTR, key)
        setVarp(p, VARP_KEY_HI, hi)
        setVarp(p, VARP_KEY_LO, lo)
        about(p)
        // sent again once the client is in the game: the varps sent during the login never reached it (the test client
        // read 0 in both, so its bug reports and co-pilot panel went without a key and were answered 401)
        core.game.world.GameWorld.Pulser.submit(object : core.game.system.task.Pulse(3, p) {
            override fun pulse(): Boolean {
                if (p.isActive && p.getAttribute<String?>(KEY_ATTR, null) == key) send(p, key)
                return true
            }
        })
        return key
    }

    /** [p], come from another server while they play, keeps the [key] their client signs with. */
    internal fun keep(p: Player, key: String) {
        keys[Live.key(p)] = key
        p.session?.loginSecret?.takeIf { it.isNotEmpty() }?.let { secrets[Live.key(p)] = it to p.details.lastLogin }
        p.setAttribute(KEY_ATTR, key)
    }

    /** At logout the key goes, unless a newer login of the same name has already replaced it. */
    fun revoke(p: Player) {
        p.getAttribute<String?>(KEY_ATTR, null)?.let { if (keys.remove(Live.key(p), it)) secrets.remove(Live.key(p)) }
    }

    /** Whether the request carries the operator token or the session key of someone online. */
    fun signed(ex: HttpExchange): Boolean {
        if (operator(ex)) return true
        val got = header(ex, KEY_HEADER) ?: return false
        return keys.values.any { same(it, got) }
    }

    private val uploads = java.util.concurrent.Semaphore(8)
    private val unsigned = java.util.concurrent.Semaphore(2)

    /**
     * A large request body (a bug report with its screenshots), read and handled inside [block] by at most eight requests
     * at once, two of them unsigned ones (a client whose key was lost is told to sign again only once its body names its
     * player). A route that read megabytes from anyone before asking who they were let 256 requests at once fill the
     * world's heap. One address holds at most [UPLOADS_PER_ADDRESS] of the places at once: a player's key signs, so one
     * account's slow uploads from one machine held all eight. Past either limit the answer is 503 and nothing is read.
     */
    fun upload(ex: HttpExchange, block: () -> Unit) {
        if (!gated(signed(ex), address(ex), block)) Http.json(ex, mapOf("error" to "busy: try again in a moment"), 503)
    }

    const val UPLOADS_PER_ADDRESS = 2
    private val uploading = ConcurrentHashMap<String, Int>()

    /** Runs [block] in one of the upload places ([signed]: eight; else two; [UPLOADS_PER_ADDRESS] for one [address]);
     *  false, with nothing run, when they are taken. */
    fun gated(signed: Boolean, address: String, block: () -> Unit): Boolean {
        var mine = false
        uploading.compute(address) { _, n -> if ((n ?: 0) < UPLOADS_PER_ADDRESS) { mine = true; (n ?: 0) + 1 } else n }
        if (!mine) return false
        try {
            val gate = if (signed) uploads else unsigned
            if (!gate.tryAcquire()) return false
            try { block() } finally { gate.release() }
            return true
        } finally { uploading.compute(address) { _, n -> if (n == null || n <= 1) null else n - 1 } }
    }

    /** The caller's address, which the wrong-guess limits count by ([address] below). */
    fun address(ex: HttpExchange): String = address(ex.remoteAddress.address, ex.requestHeaders.getFirst("X-Forwarded-For"))

    /**
     * The visitor behind [peer]: the peer itself, unless the peer is one of [trustedProxies], which names the visitor as
     * the last hop of X-Forwarded-For. Anyone else names nobody: the header is theirs to write, and believed from them
     * (from any private-network peer, as it once was, which a published port's Docker gateway is) each request came from
     * a new address of its choosing, past every per-address limit.
     */
    fun address(peer: java.net.InetAddress, forwarded: String?): String {
        val told = forwarded?.substringAfterLast(',')?.trim()?.takeIf { it.isNotEmpty() && it.length <= 64 }
        return if (told != null && proxy(peer)) told else peer.hostAddress
    }

    /** Whether the request is from this host itself (the health check, the website), not one a proxy passed on, which names its visitor. */
    fun own(ex: HttpExchange): Boolean = ex.requestHeaders.getFirst("X-Forwarded-For") == null && proxy(ex.remoteAddress.address)

    /** Whether [peer] is one of [trustedProxies]. */
    fun proxy(peer: java.net.InetAddress): Boolean = trustedProxies().split(',').map { it.trim() }.filter { it.isNotEmpty() }.any { within(peer, it) }

    /** Whether [peer] is [block]: an address, or a CIDR block ("172.16.0.0/12"). */
    private fun within(peer: java.net.InetAddress, block: String): Boolean {
        val base = try { java.net.InetAddress.getByName(block.substringBefore('/').takeIf { b -> b.all { it.isDigit() || it in "abcdefABCDEF.:" } } ?: return false) } catch (e: Exception) { return false }
        val a = peer.address; val b = base.address
        if (a.size != b.size) return false
        val bits = block.substringAfter('/', "").toIntOrNull() ?: (a.size * 8)
        for (i in 0 until minOf(bits, a.size * 8)) if ((a[i / 8].toInt() shr (7 - i % 8) and 1) != (b[i / 8].toInt() shr (7 - i % 8) and 1)) return false
        return true
    }

    /** [address] as a per-address limit counts it (LoginGuard.net). */
    fun group(address: String): String = platform.accounts.LoginGuard.net(address)

    /** Too many wrong guesses lately: answers 429 and returns true. */
    fun throttled(ex: HttpExchange): Boolean {
        if (!guesses.blocked(address(ex))) return false
        Http.json(ex, mapOf("error" to "too many wrong attempts; wait a minute"), 429)
        return true
    }
}

/** Each login gets its session key; a logout takes it back. */
class SessionKeys : LoginListener, LogoutListener {
    override fun login(player: Player) { Access.issue(player) }
    override fun logout(player: Player) = Access.revoke(player)
}
