package platform.accounts

import com.sun.net.httpserver.HttpExchange
import org.json.simple.JSONValue
import platform.live.Access
import platform.live.Guesses
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Sign-in for a player's own AI, as the MCP authorization spec has it (OAuth 2.1): an MCP client given only a world's
 * /mcp is told where to sign in (PlayerMcp.unauthorized's WWW-Authenticate), registers itself, opens the world's own
 * sign-in page in the person's browser, and gets a token, with no token copied by hand. /connect's made-by-hand tokens
 * stay as they are.
 * - `/.well-known/oauth-protected-resource` (RFC 9728) names this origin as /mcp's authorization server, and
 *   `/.well-known/oauth-authorization-server` (RFC 8414) its endpoints.
 * - `/register` (RFC 7591): any client registers its name and redirect URIs and gets a public client id (no secret).
 *   `osrs-agent`, the command-line agent's, is registered in the code, for the device grant only.
 * - `/authorize`: the code grant with PKCE (S256 only) and state, both required. The redirect URI is matched exactly to
 *   one registered, but for a loopback one's port (RFC 8252); an unknown client or a redirect URI it did not register is
 *   told so on the page, never redirected to. The page asks the name and password, the code where the account has
 *   two-factor, then the person's consent, naming the client and where it returns them.
 * - `/device_authorization` and `/device` (RFC 8628): a code the person types on the world's /device page, for an agent
 *   on a machine with no browser.
 * - `/token`: the code, the device code or a refresh token for an access token, which is one of the account's MCP tokens
 *   (McpTokens: five at most an account, listed and revoked on /connect, labelled by the client), and a refresh token.
 *   Its kind is the scope asked for (McpTokens.Grant): `play` a player grant (an MCP client such as
 *   Claude plays the player's own characters), `agents` a manager grant (a machine runs the account's agents, which
 *   AccountAgents mints tokens for, and may be the player's co-pilot when they ask for one). A refresh rotates both; a refresh token dies with its access token (revoked on /connect, a password
 *   change, pushed out by a sixth). An access token lasts [EXPIRES_S] (McpTokens.LIFE_MS); a refresh token is used
 *   once, and one used again (stolen, replayed) revokes every token of its sign-in. `/revoke` (RFC 7009) takes either.
 * - Any app may register under any name, so none is trusted by its name: the pages call every registered app
 *   unverified, show where it returns the person, and mark a well-known name ([RESERVED]) as not checked.
 *
 * No cookie: a step's state is a pending sign-in kept here, named by a random id in the page's form, and the password
 * itself is the proof, so a form posted from another site holds nothing of the person's (a code it got would go to that
 * sign-in's own client with its own state and PKCE). Wrong passwords and codes count as the game login's do
 * (LoginGuard, by address and by account; McpTokens.targets); codes live a minute and are used once; pending sign-ins
 * and device codes ten minutes, in this world's memory (a client signs in, polls and exchanges at the one origin). What
 * outlives a restart is in the account group's database: clients (academy_oauth_clients) and refresh tokens'
 * SHA-256 (academy_oauth_refresh), beside the MCP tokens' own.
 */
object OAuth {
    const val CLIENTS = "academy_oauth_clients"
    const val REFRESH = "academy_oauth_refresh"
    /** The scope of a player grant: the player's own characters. */
    const val SCOPE = "play"
    /** The scope of a manager grant: run the account's agents, and be the player's co-pilot. */
    const val AGENTS = "agents"
    const val AGENT = "osrs-agent"
    const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
    const val REFRESH_PREFIX = "rsrt_"
    const val CODE_MS = 60_000L
    const val PENDING_MS = 600_000L
    const val DEVICE_MS = 600_000L
    const val INTERVAL_S = 5
    /** How long an access token lasts (McpTokens.LIFE_MS), as its client is told: the client refreshes it before then,
     *  which rotates it. */
    const val EXPIRES_S = 30L * 86_400
    const val REDIRECTS_MAX = 10
    private const val SIGN_INS_MAX = 10_000
    /** The sign-ins one address has open at a time (an IPv6 /64 as one: Access.group): a new one past it ends its oldest. */
    private const val SIGN_INS_EACH = 20
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    /** A user code's letters: consonants only (no word spelt by accident, nothing read as another: RFC 8628 6.1). */
    private const val USER_LETTERS = "BCDFGHJKLMNPQRSTVWXZ"
    private val CHALLENGE = Regex("[A-Za-z0-9_-]{43}")
    private val VERIFIER = Regex("[A-Za-z0-9._~-]{43,128}")
    private val HOST = Regex("[A-Za-z0-9.-]{1,253}(:[0-9]{1,5})?|\\[[0-9A-Fa-f:.]{2,45}](:[0-9]{1,5})?")
    private val SCHEME = Regex("[a-z][a-z0-9+.-]{0,31}")
    /** Schemes a redirect may never take: they run or read something in the browser, or leave it for a stranger's host. */
    private val BANNED = setOf("javascript", "data", "file", "vbscript", "about", "blob", "ftp", "ws", "wss", "view-source", "chrome", "intent")
    private val random = SecureRandom()
    /** Names an app that registers itself may not pass for: they are shown marked as not checked. */
    val RESERVED = listOf("claude", "anthropic", "chatgpt", "openai", "gpt", "cursor", "copilot", "github", "microsoft", "google",
        "gemini", "osrs", "runescape", "academy", "jagex", "official", "admin")

    /** Registrations by address (each one counts, right or wrong). */
    @Volatile var registrations = Guesses(perAddress = 20, inAll = Int.MAX_VALUE, windowMs = 3_600_000L)
    /** Device sign-ins begun by address. */
    @Volatile var deviceStarts = Guesses(perAddress = 30, inAll = Int.MAX_VALUE, windowMs = 600_000L)
    /** Device sign-ins begun naming an account (login_hint), by that account: nobody floods one person with requests. */
    @Volatile var hinted = Guesses(perAddress = 5, inAll = Int.MAX_VALUE, windowMs = 600_000L)
    /** Wrong user codes typed at /device (and in the game client's Connect), by address (an IPv6 /64 as one: Access.group).
     *  No cap for all addresses together: one would let a stranger close /device for everyone. */
    @Volatile var userCodes = Guesses(perAddress = 10, inAll = Int.MAX_VALUE, windowMs = 600_000L)
    /** Wrong codes, verifiers, device codes and refresh tokens at /token, by address. */
    @Volatile var grants = Guesses(perAddress = 20, inAll = Int.MAX_VALUE, windowMs = 600_000L)
    @Volatile var clock: () -> Long = System::currentTimeMillis

    class Client(val id: String, val name: String, val redirects: List<String>) {
        /** Whether its name claims a well-known one: anyone may register any name, so the pages say it is not checked. */
        val lookalike get() = id != AGENT && name.lowercase().filter { it.isLetterOrDigit() }.let { n -> RESERVED.any { it in n } }
    }
    private val agent = Client(AGENT, "OSRS agent", emptyList())

    /** A sign-in under way: its client and what it returns to (the code grant) or its device code (the device grant). */
    class Pending(val id: String, val client: Client, val redirect: String?, val state: String?, val challenge: String?, val device: Device?, val expires: Long,
                  val kind: String = McpTokens.Grant.PLAYER, val from: String = "") {
        @Volatile var account: String? = null
        /** The name whose two-factor code is asked, or null for none. */
        @Volatile var codeFor: String? = null
        @Volatile var passed = false
        val ready get() = account != null && (codeFor == null || passed)
    }
    private class Code(val account: String, val client: String, val redirect: String, val challenge: String, val expires: Long, val kind: String)
    /** A device sign-in under way. [machine] names the machine (its token's label says it: "OSRS agent on spark"), [hint]
     *  the account it says it is for (login_hint), [address] where it began, which the approval shows. Nothing lists it
     *  to anyone: the person types the code their own terminal shows (/device, or the game client's Connect page). */
    class Device(val hash: String, val userCode: String, val client: Client, val expires: Long, val kind: String = McpTokens.Grant.PLAYER,
                 val machine: String? = null, val hint: String? = null, val address: String? = null, val begun: Long = 0L) {
        @Volatile var account: String? = null
        @Volatile var denied = false
        @Volatile var polled = 0L
        @Volatile var interval = INTERVAL_S
    }

    private val pending = ConcurrentHashMap<String, Pending>()
    private val codes = ConcurrentHashMap<String, Code>()
    private val devices = ConcurrentHashMap<String, Device>()
    private val users = ConcurrentHashMap<String, Device>()

    private fun secret(n: Int) = String(CharArray(n) { ALPHABET[random.nextInt(ALPHABET.length)] })

    // ---- the database: clients and refresh tokens ----

    private val db = AccountTables { c, s ->
        s.executeUpdate("CREATE TABLE IF NOT EXISTS $CLIENTS (id VARCHAR(40) NOT NULL PRIMARY KEY, name VARCHAR(64) NOT NULL, redirects TEXT NOT NULL, created BIGINT NOT NULL, used BIGINT NOT NULL DEFAULT 0)")
        s.executeUpdate("CREATE TABLE IF NOT EXISTS $REFRESH (hash CHAR(64) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, client VARCHAR(40) NOT NULL, access CHAR(64) NOT NULL, created BIGINT NOT NULL, family CHAR(64), spent BIGINT NOT NULL DEFAULT 0)")
        // a table from before refresh families gets their columns (SQLite has no ADD COLUMN IF NOT EXISTS)
        val columns = c.prepareStatement("SELECT * FROM $REFRESH WHERE 1 = 0").use { q -> q.executeQuery().use { r -> (1..r.metaData.columnCount).map { r.metaData.getColumnLabel(it).lowercase() } } }
        if ("family" !in columns) c.createStatement().use { it.executeUpdate("ALTER TABLE $REFRESH ADD COLUMN family CHAR(64)") }
        if ("spent" !in columns) c.createStatement().use { it.executeUpdate("ALTER TABLE $REFRESH ADD COLUMN spent BIGINT NOT NULL DEFAULT 0") }
        // and one from before unused clients were swept, its `used` (a client there then counts as used: kept)
        val clientColumns = c.prepareStatement("SELECT * FROM $CLIENTS WHERE 1 = 0").use { q -> q.executeQuery().use { r -> (1..r.metaData.columnCount).map { r.metaData.getColumnLabel(it).lowercase() } } }
        if ("used" !in clientColumns) c.createStatement().use { it.executeUpdate("ALTER TABLE $CLIENTS ADD COLUMN used BIGINT NOT NULL DEFAULT 1") }
    }

    /** The client [id], or null for one nobody registered. */
    fun client(id: String?): Client? {
        if (id.isNullOrEmpty() || id.length > 40) return null
        if (id == AGENT) return agent
        return db { c ->
            c.prepareStatement("SELECT name, redirects FROM $CLIENTS WHERE id = ?").use { s ->
                s.setString(1, id); s.executeQuery().use { r -> if (r.next()) Client(id, r.getString(1), r.getString(2).split('\n').filter { it.isNotEmpty() }) else null }
            }
        }
    }

    /** A registered client that got no token in this long is forgotten (a registration is free: rows must not pile up). */
    const val UNUSED_MS = 86_400_000L

    /** Registers a client; null when this world keeps no accounts. Clients registered over [UNUSED_MS] ago that never got
     *  a token go first. */
    fun register(name: String, redirects: List<String>, now: Long = clock()): Client? {
        val client = Client("c_" + secret(24), name, redirects)
        return db { c ->
            c.prepareStatement("DELETE FROM $CLIENTS WHERE used = 0 AND created < ?").use { it.setLong(1, now - UNUSED_MS); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $CLIENTS (id, name, redirects, created) VALUES (?, ?, ?, ?)").use {
                it.setString(1, client.id); it.setString(2, name); it.setString(3, redirects.joinToString("\n")); it.setLong(4, now); it.executeUpdate()
            }
            client
        }
    }

    // ---- the rules ----

    private fun loopback(u: URI) = u.host?.lowercase() in setOf("localhost", "127.0.0.1", "[::1]")

    /** Whether a client may register [uri] as a redirect: https, http to this machine's loopback only, or an app's own
     *  scheme (RFC 8252 7.1); no fragment, no user, no scheme that runs in the browser. */
    fun redirectAllowed(uri: String): Boolean {
        if (uri.length > 512 || uri.any { it.isWhitespace() || it.code < 0x21 || it.code > 0x7e } || '#' in uri) return false
        val u = try { URI(uri) } catch (e: Exception) { return false }
        val scheme = u.scheme?.lowercase() ?: return false
        if (u.rawUserInfo != null) return false
        return when (scheme) {
            "https" -> !u.host.isNullOrEmpty()
            "http" -> loopback(u)
            in BANNED -> false
            else -> SCHEME.matches(scheme) && !u.isOpaque
        }
    }

    /** Whether [given] is [registered]: the same text, or for a loopback http one the same but for its port (RFC 8252 7.3). */
    fun matches(registered: String, given: String): Boolean {
        if (registered == given) return true
        val r = try { URI(registered) } catch (e: Exception) { return false }
        val g = try { URI(given) } catch (e: Exception) { return false }
        return r.scheme == "http" && g.scheme == "http" && loopback(r) && r.host.equals(g.host, ignoreCase = true) && g.rawUserInfo == null &&
            g.rawFragment == null && r.rawPath == g.rawPath && r.rawQuery == g.rawQuery
    }

    /** Whether [verifier] is the one [challenge] was made from (S256). */
    fun pkce(verifier: String?, challenge: String): Boolean {
        if (verifier == null || !VERIFIER.matches(verifier)) return false
        val made = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        return MessageDigest.isEqual(made.toByteArray(), challenge.toByteArray())
    }

    /** The origin the caller reached: its Host, and the proxy's X-Forwarded-Proto where a trusted proxy sent it (as
     *  Access.address believes X-Forwarded-For: Access.trustedProxies). Every URL this answers with is under it. */
    fun origin(ex: HttpExchange): String {
        val host = ex.requestHeaders.getFirst("Host")?.trim()?.takeIf { HOST.matches(it) } ?: "localhost:${ex.localAddress.port}"
        val proxied = Access.proxy(ex.remoteAddress.address)
        val proto = ex.requestHeaders.getFirst("X-Forwarded-Proto")?.trim()?.lowercase()?.takeIf { proxied && (it == "http" || it == "https") } ?: "http"
        return "$proto://$host"
    }

    /** The website beside a public world (https://play.<domain> or https://w<id>.play.<domain>: https://<domain>). */
    fun website(origin: String): String? = Regex("https://(?:w[0-9]+\\.)?play\\.([a-z0-9.-]+)").matchEntire(origin.lowercase())?.let { "https://${it.groupValues[1]}" }

    /** The grant [scope] asks for: `play` (or none) a player's, `agents` a manager's; null for anything else. */
    fun kind(scope: String?): String? = when (scope?.split(' ')?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()) {
        emptySet<String>(), setOf(SCOPE) -> McpTokens.Grant.PLAYER
        setOf(AGENTS) -> McpTokens.Grant.MANAGER
        else -> null
    }

    private fun sweep(now: Long) {
        pending.values.removeIf { it.expires < now }
        codes.values.removeIf { it.expires < now }
        devices.values.removeIf { it.expires < now }
        users.values.removeIf { it.expires < now }
    }

    /** A sign-in begun [from] an address; null while the world has too many under way. */
    private fun begin(client: Client, redirect: String?, state: String?, challenge: String?, device: Device?, kind: String, from: String, now: Long = clock()): Pending? {
        sweep(now)
        pending.values.filter { it.from == from }.sortedBy { it.expires }.dropLast(SIGN_INS_EACH - 1).forEach { pending.remove(it.id) }
        if (pending.size >= SIGN_INS_MAX) return null
        return Pending(secret(32), client, redirect, state, challenge, device, now + PENDING_MS, kind, from).also { pending[it.id] = it }
    }

    // ---- the tokens ----

    /** An access token and a refresh token for [account] from [client]; null when this world keeps no tokens. [family]
     *  names the sign-in the refresh token descends from (a new sign-in: its own). */
    internal fun grant(account: String, client: Client, kind: String, label: String = client.name, now: Long = clock(), family: String? = null): Map<String, Any>? {
        val access = McpTokens.issue(account, label, now, McpTokens.Grant(kind)) ?: return null
        val refresh = REFRESH_PREFIX + secret(40)
        db { c ->
            c.prepareStatement("UPDATE $CLIENTS SET used = ? WHERE id = ? AND used = 0").use { it.setLong(1, now); it.setString(2, client.id); it.executeUpdate() }
            // a refresh token whose access token has gone (revoked, pushed out) is no one's: swept as the account's next comes;
            // a used one is kept a token's life, to know it if it comes again
            c.prepareStatement("DELETE FROM $REFRESH WHERE account = ? AND ((spent = 0 AND access NOT IN (SELECT hash FROM ${McpTokens.TABLE} WHERE account = ?)) OR (spent > 0 AND spent < ?))").use {
                it.setString(1, key(account)); it.setString(2, key(account)); it.setLong(3, now - McpTokens.LIFE_MS); it.executeUpdate()
            }
            c.prepareStatement("INSERT INTO $REFRESH (hash, account, client, access, created, family, spent) VALUES (?, ?, ?, ?, ?, ?, 0)").use {
                it.setString(1, hash(refresh)); it.setString(2, key(account)); it.setString(3, client.id); it.setString(4, hash(access)); it.setLong(5, now)
                it.setString(6, family ?: hash(refresh)); it.executeUpdate()
            }
        }
        return mapOf("access_token" to access, "token_type" to "Bearer", "expires_in" to EXPIRES_S, "refresh_token" to refresh, "scope" to if (kind == McpTokens.Grant.MANAGER) AGENTS else SCOPE)
    }

    private class Refresh(val account: String, val client: String, val access: String, val family: String, val spent: Boolean)

    private fun refreshRow(token: String): Refresh? = db { c ->
        c.prepareStatement("SELECT account, client, access, family, spent FROM $REFRESH WHERE hash = ?").use { s ->
            s.setString(1, hash(token)); s.executeQuery().use { r -> if (r.next()) Refresh(r.getString(1), r.getString(2), r.getString(3), r.getString(4) ?: hash(token), r.getLong(5) > 0) else null }
        }
    }

    /** Uses the refresh token [token] up (kept, marked used); whether this call was the one that did (two at once: one wins). */
    private fun spend(token: String, now: Long = clock()): Boolean = db { c ->
        c.prepareStatement("UPDATE $REFRESH SET spent = ? WHERE hash = ? AND spent = 0").use { it.setLong(1, now); it.setString(2, hash(token)); it.executeUpdate() == 1 }
    } == true

    /** A used refresh token came again: whoever holds the sign-in's tokens now may be a thief, so every token of [family]
     *  (the sign-in it descends from) is revoked. */
    private fun revokeFamily(account: String, family: String) {
        val accesses = db { c ->
            c.prepareStatement("SELECT access FROM $REFRESH WHERE family = ?").use { s -> s.setString(1, family); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() } }
                .also { c.prepareStatement("DELETE FROM $REFRESH WHERE family = ?").use { it.setString(1, family); it.executeUpdate() } }
        }.orEmpty()
        for (a in accesses) McpTokens.revoke(account, a.take(12))
        platform.agent.PlayerMcp.end(account)
    }

    private fun forgetAccess(accessHash: String) {
        db { c -> c.prepareStatement("DELETE FROM $REFRESH WHERE access = ?").use { it.setString(1, accessHash); it.executeUpdate() } }
    }

    // ---- the HTTP ----

    private fun cors(ex: HttpExchange) {
        // nothing here rides on a cookie, so any page (a browser-based MCP client) may ask
        ex.responseHeaders.set("Access-Control-Allow-Origin", "*")
        ex.responseHeaders.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        ex.responseHeaders.set("Access-Control-Allow-Headers", "Authorization, Content-Type, MCP-Protocol-Version")
        ex.responseHeaders.set("Access-Control-Max-Age", "600")
    }

    private fun json(ex: HttpExchange, body: Any?, status: Int = 200) {
        val bytes = JSONValue.toJSONString(body).toByteArray()
        cors(ex)
        ex.responseHeaders.set("Content-Type", "application/json")
        ex.responseHeaders.set("Cache-Control", "no-store")
        ex.responseHeaders.set("Pragma", "no-cache")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun error(ex: HttpExchange, error: String, why: String, status: Int = 400) = json(ex, mapOf("error" to error, "error_description" to why), status)

    /** OPTIONS answered (a browser's preflight), or anything but [methods] refused: true when the request is done. */
    private fun only(ex: HttpExchange, vararg methods: String): Boolean {
        if (ex.requestMethod == "OPTIONS") { cors(ex); ex.sendResponseHeaders(204, -1); ex.close(); return true }
        if (ex.requestMethod in methods) return false
        ex.responseHeaders.set("Allow", methods.joinToString(", "))
        error(ex, "invalid_request", "${methods.joinToString(" or ")} only", 405)
        return true
    }

    /** A path routed by prefix that is not exactly one of [paths]: a 404. */
    private fun elsewhere(ex: HttpExchange, vararg paths: String): Boolean {
        if (ex.requestURI.path in paths) return false
        platform.live.Http.notFound(ex)
        return true
    }

    private fun decode(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (pair in text.split('&')) {
            if (pair.isEmpty()) continue
            val (k, v) = (pair.split('=', limit = 2) + "").take(2)
            val name = URLDecoder.decode(k, "UTF-8")
            // a parameter sent twice is not believed either way (RFC 6749 3.1)
            if (name in out) out[name] = "\u0000" else out[name] = URLDecoder.decode(v, "UTF-8")
        }
        return out.filterValues { it != "\u0000" }
    }

    /** A request's parameters: its query, or its form (a JSON body is taken too); null for one that will not decode. */
    private fun params(ex: HttpExchange): Map<String, String>? = try {
        if (ex.requestMethod == "GET") decode(ex.requestURI.rawQuery ?: "")
        else {
            val body = String(ex.requestBody.readNBytes(16 * 1024))
            if (ex.requestHeaders.getFirst("Content-Type")?.contains("json") == true)
                ((JSONValue.parse(body) as? Map<*, *>) ?: emptyMap<Any, Any>()).entries.associate { it.key.toString() to it.value.toString() }
            else decode(body)
        }
    } catch (e: Exception) { null }

    /** The client id a token request names: its form's, or HTTP Basic's user (a client that sends one). */
    private fun clientId(ex: HttpExchange, p: Map<String, String>): String? = p["client_id"] ?: ex.requestHeaders.getFirst("Authorization")
        ?.takeIf { it.startsWith("Basic ", ignoreCase = true) }
        ?.let { try { URLDecoder.decode(String(Base64.getDecoder().decode(it.substring(6).trim())).substringBefore(':'), "UTF-8") } catch (e: Exception) { null } }

    /** GET /.well-known/oauth-protected-resource (and its /mcp form): /mcp is guarded by this origin's sign-in. */
    fun resource(ex: HttpExchange) {
        if (elsewhere(ex, "/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp") || only(ex, "GET")) return
        val o = origin(ex)
        json(ex, mapOf("resource" to "$o/mcp", "authorization_servers" to listOf(o), "scopes_supported" to listOf(SCOPE, AGENTS),
            "bearer_methods_supported" to listOf("header"), "resource_name" to name()))
    }

    /** The name the sign-in shows: the group's on a public host (world.site_name, deploy/config.py), else this world's. */
    fun name() = (core.game.system.config.ServerConfigParser.tomlData?.getString("world.site_name") ?: "").ifEmpty { core.ServerConstants.SERVER_NAME }.ifEmpty { "OSRS Academy" }

    /** GET /.well-known/oauth-authorization-server: the endpoints, all on this origin. */
    fun metadata(ex: HttpExchange) {
        if (elsewhere(ex, "/.well-known/oauth-authorization-server") || only(ex, "GET")) return
        val o = origin(ex)
        json(ex, mapOf("issuer" to o, "authorization_endpoint" to "$o/authorize", "token_endpoint" to "$o/token",
            "registration_endpoint" to "$o/register", "revocation_endpoint" to "$o/revoke", "device_authorization_endpoint" to "$o/device_authorization",
            "response_types_supported" to listOf("code"), "response_modes_supported" to listOf("query"),
            "grant_types_supported" to listOf("authorization_code", "refresh_token", DEVICE_GRANT),
            "code_challenge_methods_supported" to listOf("S256"), "token_endpoint_auth_methods_supported" to listOf("none"),
            "revocation_endpoint_auth_methods_supported" to listOf("none"), "scopes_supported" to listOf(SCOPE, AGENTS),
            "authorization_response_iss_parameter_supported" to true, "service_documentation" to "$o/connect"))
    }

    /** POST /register (RFC 7591): a public client, its name and its redirect URIs. */
    fun registration(ex: HttpExchange) {
        if (elsewhere(ex, "/register") || only(ex, "POST")) return
        val address = Access.group(Access.address(ex))
        if (registrations.blocked(address)) return error(ex, "invalid_request", "too many registrations from this address; wait an hour", 429)
        registrations.wrong(address)
        val body = try { JSONValue.parse(String(ex.requestBody.readNBytes(16 * 1024))) as? Map<*, *> } catch (e: Exception) { null }
            ?: return error(ex, "invalid_client_metadata", "a JSON object")
        val redirects = (body["redirect_uris"] as? List<*>)?.map { it.toString() } ?: emptyList()
        if (redirects.isEmpty() || redirects.size > REDIRECTS_MAX) return error(ex, "invalid_redirect_uri", "1 to $REDIRECTS_MAX redirect_uris")
        redirects.firstOrNull { !redirectAllowed(it) }?.let { return error(ex, "invalid_redirect_uri", "not allowed: https, http to localhost, or an app's own scheme; no fragment") }
        val grants = (body["grant_types"] as? List<*>)?.map { it.toString() } ?: listOf("authorization_code")
        if (grants.any { it !in setOf("authorization_code", "refresh_token", DEVICE_GRANT) }) return error(ex, "invalid_client_metadata", "grant_types: authorization_code, refresh_token, $DEVICE_GRANT")
        // printable ASCII only: no letter of another alphabet passes for a Latin one (a Cyrillic C in "Claude")
        val clientName = (body["client_name"]?.toString() ?: "").filter { it.code in 0x20..0x7e }.replace(Regex(" +"), " ").trim().take(48).ifEmpty { "An MCP client" }
        val client = try { register(clientName, redirects) } catch (e: Exception) { null } ?: return error(ex, "temporarily_unavailable", "this world keeps no accounts", 503)
        json(ex, mapOf("client_id" to client.id, "client_id_issued_at" to clock() / 1000, "client_name" to client.name, "redirect_uris" to client.redirects,
            "token_endpoint_auth_method" to "none", "grant_types" to listOf("authorization_code", "refresh_token", DEVICE_GRANT), "response_types" to listOf("code"), "scope" to SCOPE), 201)
    }

    /** [uri] with [extra] added to its query. */
    private fun withQuery(uri: String, extra: Map<String, String?>): String =
        uri + (if ('?' in uri) "&" else "?") + extra.filterValues { it != null }.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }

    private fun redirect(ex: HttpExchange, to: String) {
        ex.responseHeaders.set("Location", to)
        ex.responseHeaders.set("Cache-Control", "no-store")
        ex.responseHeaders.set("Referrer-Policy", "no-referrer")
        ex.sendResponseHeaders(302, -1)
        ex.close()
    }

    /** GET /authorize starts a sign-in (the page); POST /authorize is its steps. */
    fun authorize(ex: HttpExchange) {
        if (elsewhere(ex, "/authorize") || only(ex, "GET", "POST")) return
        val o = origin(ex)
        val q = params(ex) ?: return OAuthPages.problem(ex, o, "That sign-in link is broken", "Start again from your AI.")
        if (ex.requestMethod == "POST") return step(ex, o, q, device = false)
        val client = client(q["client_id"]) ?: return OAuthPages.problem(ex, o, "Unknown app", "This sign-in link names an app this world does not know. Remove the server from your AI and add it again.")
        val to = q["redirect_uri"]
        if (to == null || client.redirects.none { matches(it, to) }) return OAuthPages.problem(ex, o, "Unknown return address", "This sign-in link would send you somewhere ${OAuthPages.esc(client.name)} did not register, so it stops here.")
        val state = q["state"]
        if (state.isNullOrEmpty() || state.length > 1024) return OAuthPages.problem(ex, o, "That sign-in link is broken", "It has no state, which keeps your AI's sign-in its own. Update your AI client, or start again from it.")
        fun back(error: String, why: String) = redirect(ex, withQuery(to, mapOf("error" to error, "error_description" to why, "state" to state, "iss" to o)))
        if (q["response_type"] != "code") return back("unsupported_response_type", "code only")
        val challenge = q["code_challenge"]
        if (challenge == null || !CHALLENGE.matches(challenge)) return back("invalid_request", "PKCE is required: code_challenge")
        if (q["code_challenge_method"] != "S256") return back("invalid_request", "PKCE: S256 only")
        val kind = kind(q["scope"]) ?: return back("invalid_scope", "$SCOPE (play your own characters) or $AGENTS (run your agents)")
        // RFC 8707: a token is for this world's /mcp and nothing else
        q["resource"]?.let { r -> if (try { URI(r).path?.trimEnd('/') !in setOf("/mcp", "") } catch (e: Exception) { true }) return back("invalid_target", "the resource is this world's /mcp") }
        val p = begin(client, to, state, challenge, null, kind, Access.group(Access.address(ex))) ?: return OAuthPages.problem(ex, o, "Too many sign-ins", "This world has too many sign-ins under way; try again in a few minutes.", 503)
        OAuthPages.signIn(ex, o, p)
    }

    /** GET /device: the page where the person types the code their agent shows; POST: that code, then the sign-in's steps. */
    fun device(ex: HttpExchange) {
        if (elsewhere(ex, "/device") || only(ex, "GET", "POST")) return
        val o = origin(ex)
        val q = params(ex) ?: return OAuthPages.enterCode(ex, o, "", "That did not read; type the code again.", 400)
        if (ex.requestMethod == "GET") return OAuthPages.enterCode(ex, o, (q["user_code"] ?: "").take(12), null)
        if (q["request"] != null) return step(ex, o, q, device = true)
        val address = Access.group(Access.address(ex))
        val typed = (q["user_code"] ?: "").uppercase().filter { it in USER_LETTERS }
        if (userCodes.blocked(address)) return OAuthPages.enterCode(ex, o, "", "Too many wrong codes: wait ten minutes.", 429)
        val d = users[typed]?.takeIf { it.expires >= clock() && it.account == null && !it.denied }
            ?: run { userCodes.wrong(address); return OAuthPages.enterCode(ex, o, q["user_code"].orEmpty().take(12), "That code is not right, or it has expired: your agent shows a new one if you start it again.", 400) }
        val p = begin(d.client, null, null, null, d, d.kind, address) ?: return OAuthPages.problem(ex, o, "Too many sign-ins", "This world has too many sign-ins under way; try again in a few minutes.", 503)
        OAuthPages.signIn(ex, o, p)
    }

    /** A sign-in's next step, posted from its page: the name and password, the two-factor code, then allow or deny. */
    private fun step(ex: HttpExchange, o: String, f: Map<String, String>, device: Boolean) {
        val now = clock()
        val p = pending[f["request"] ?: ""]?.takeIf { it.expires >= now && (it.device != null) == device }
            ?: return OAuthPages.problem(ex, o, "This sign-in has expired", "Sign-ins last ten minutes. Start again from your AI.", 400)
        synchronized(p) { step(ex, o, f, p, now) } // one at a time: a step begins where the one before it ended
    }

    private fun step(ex: HttpExchange, o: String, f: Map<String, String>, p: Pending, now: Long) {
        val address = Access.address(ex)
        when (f["action"]) {
            "signin" -> {
                val name = key(f["username"] ?: "").take(12)
                val password = f["password"] ?: ""
                if (LoginGuard.wrong.blocked(address) || McpTokens.targets.blocked(McpTokens.target(name, address))) return OAuthPages.signIn(ex, o, p, "Too many wrong attempts: wait ten minutes.", 429)
                if (name.isEmpty() || password.isEmpty()) return OAuthPages.signIn(ex, o, p, "Enter your username and password.", 400)
                if (!LoginGuard.mayTry(name, address)) return OAuthPages.signIn(ex, o, p, "Too many attempts at this account: wait ten minutes.", 429)
                if (!McpTokens.password(name, password)) {
                    LoginGuard.wrong.wrong(address); McpTokens.targets.wrong(McpTokens.target(name, address))
                    return OAuthPages.signIn(ex, o, p, "Wrong username or password.", 401)
                }
                LoginGuard.succeeded(name, address)
                val account = Characters.owner(name)
                p.account = account; p.passed = false
                p.codeFor = TwoFactor.guard(name)
                if (p.codeFor == null && platform.live.Staff.mustTurnOn(name)) { p.account = null; return OAuthPages.signIn(ex, o, p, "Staff accounts need two-factor: turn it on at the website's Account page.", 403) }
                if (p.codeFor != null) OAuthPages.code(ex, o, p) else OAuthPages.consent(ex, o, p)
            }
            "code" -> {
                val who = p.codeFor ?: return if (p.account == null) OAuthPages.signIn(ex, o, p) else OAuthPages.consent(ex, o, p)
                when (TwoFactor.answer(who, f["code"] ?: "", address)) {
                    TwoFactor.Answer.OK -> {}
                    TwoFactor.Answer.WAIT -> return OAuthPages.code(ex, o, p, "Too many wrong codes: wait ten minutes.", 429)
                    else -> return OAuthPages.code(ex, o, p, "That code is not right. Codes change every 30 seconds and each works once: try the next one.", 401)
                }
                p.passed = true
                OAuthPages.consent(ex, o, p)
            }
            "allow", "deny" -> {
                if (!p.ready) return if (p.account == null) OAuthPages.signIn(ex, o, p) else OAuthPages.code(ex, o, p)
                val allow = f["action"] == "allow"
                // used once: a second post of the same form finds nothing
                if (pending.remove(p.id) == null) return OAuthPages.problem(ex, o, "This sign-in has expired", "Start again from your AI.", 400)
                val d = p.device
                if (d != null) {
                    if (allow) d.account = p.account else d.denied = true
                    return OAuthPages.deviceDone(ex, o, p, allow)
                }
                val to = p.redirect!!
                if (!allow) return redirect(ex, withQuery(to, mapOf("error" to "access_denied", "error_description" to "the player said no", "state" to p.state, "iss" to o)))
                val code = secret(32)
                codes[hash(code)] = Code(p.account!!, p.client.id, to, p.challenge!!, now + CODE_MS, p.kind)
                redirect(ex, withQuery(to, mapOf("code" to code, "state" to p.state, "iss" to o)))
            }
            else -> OAuthPages.signIn(ex, o, p)
        }
    }

    /** POST /device_authorization (RFC 8628): a device code for the agent and a user code for its person. */
    fun deviceAuthorization(ex: HttpExchange) {
        if (elsewhere(ex, "/device_authorization") || only(ex, "POST")) return
        val f = params(ex) ?: return error(ex, "invalid_request", "a form")
        val client = client(clientId(ex, f)) ?: return error(ex, "invalid_client", "unknown client_id", 401)
        val kind = kind(f["scope"]) ?: return error(ex, "invalid_scope", "$SCOPE (play your own characters) or $AGENTS (run your agents)")
        val address = Access.address(ex)
        if (deviceStarts.blocked(Access.group(address))) return error(ex, "slow_down", "too many sign-ins begun from this address; wait a few minutes", 429)
        // the machine's name (a hostname: letters, digits, - . _) for its token's label, and the account it is for
        val machine = f["machine"]?.filter { it.isLetterOrDigit() || it in "-._" }?.take(24)?.ifEmpty { null }
        val hint = f["login_hint"]?.let { key(it).take(12) }?.ifEmpty { null }
        if (hint != null && hinted.blocked(hint)) return error(ex, "slow_down", "too many sign-ins begun for this account; wait a few minutes", 429)
        deviceStarts.wrong(Access.group(address))
        if (hint != null) hinted.wrong(hint)
        val now = clock()
        sweep(now)
        if (devices.size >= SIGN_INS_MAX) return error(ex, "temporarily_unavailable", "too many sign-ins under way; try again shortly", 503)
        val deviceCode = secret(40)
        var user: String
        do { user = String(CharArray(8) { USER_LETTERS[random.nextInt(USER_LETTERS.length)] }) } while (users.containsKey(user))
        val d = Device(hash(deviceCode), user, client, now + DEVICE_MS, kind, machine, hint, address, now)
        devices[d.hash] = d; users[user] = d
        val shown = user.take(4) + "-" + user.drop(4)
        val o = origin(ex)
        json(ex, mapOf("device_code" to deviceCode, "user_code" to shown, "verification_uri" to "$o/device",
            "verification_uri_complete" to "$o/device?user_code=$shown", "expires_in" to DEVICE_MS / 1000, "interval" to INTERVAL_S))
    }

    // ---- approving a device from the game client (its Connect page): the code typed there ----

    /** A user code as the page shows it. */
    private fun shown(user: String) = user.take(4) + "-" + user.drop(4)

    /** What a sign-in of [kind] would be let do, said plainly. */
    fun what(kind: String) = if (kind == McpTokens.Grant.MANAGER) "run your agents and be your co-pilot" else "play your characters"

    /** The device sign-in waiting under the typed [code], or null; a wrong code counts against [address] as at /device. */
    private fun typed(code: String, address: String, now: Long = clock()): Device? {
        val d = users[code.uppercase().filter { it in USER_LETTERS }]?.takeIf { it.expires >= now && it.account == null && !it.denied }
        if (d == null) userCodes.wrong(Access.group(address))
        return d
    }

    private const val NO_CODE = "that code is not right, or it has expired: your machine shows a new one if you start it again"

    /** The device sign-in [code] typed in the game client, as its approval shows it: the code, the machine, what it would
     *  be let do and the address it began from; else why not. */
    fun look(code: String, address: String, now: Long = clock()): Pair<Map<String, Any?>?, String?> {
        if (userCodes.blocked(Access.group(address))) return null to "too many wrong codes: wait ten minutes"
        val d = typed(code, address, now) ?: return null to NO_CODE
        return linkedMapOf("code" to shown(d.userCode), "machine" to (d.machine ?: d.client.name), "what" to what(d.kind),
            "from" to (d.address ?: "an unknown address"), "age" to (now - d.begun) / 1000) to null
    }

    /** [account] approves (or denies) the device sign-in [code], typed in its client: null, else why not. */
    fun decide(account: String, address: String, code: String, allow: Boolean): String? {
        if (userCodes.blocked(Access.group(address))) return "too many wrong codes: wait ten minutes"
        val d = typed(code, address) ?: return NO_CODE
        if (allow) d.account = key(account) else d.denied = true
        return null
    }

    /** POST /token: the code, a device code or a refresh token, for tokens. */
    fun token(ex: HttpExchange) {
        if (elsewhere(ex, "/token") || only(ex, "POST")) return
        val address = Access.address(ex)
        if (grants.blocked(address)) return error(ex, "invalid_request", "too many failed attempts from this address; wait ten minutes", 429)
        val f = params(ex) ?: return error(ex, "invalid_request", "a form")
        val client = client(clientId(ex, f)) ?: run { grants.wrong(address); return error(ex, "invalid_client", "unknown client_id", 401) }
        val now = clock()
        fun refused(why: String) { grants.wrong(address); error(ex, "invalid_grant", why) }
        fun give(account: String, kind: String, label: String = client.name) = grant(account, client, kind, label, now)?.let { json(ex, it) }
            ?: error(ex, "temporarily_unavailable", "this world keeps no tokens", 503)
        when (f["grant_type"]) {
            "authorization_code" -> {
                // used once, right or wrong
                val c = codes.remove(hash(f["code"] ?: "")) ?: return refused("unknown or used code")
                if (c.expires < now) return refused("the code has expired")
                if (c.client != client.id) return refused("the code is another client's")
                if (c.redirect != f["redirect_uri"]) return refused("redirect_uri is not the one the code was given to")
                if (!pkce(f["code_verifier"], c.challenge)) return refused("code_verifier does not match the code_challenge")
                give(c.account, c.kind)
            }
            "refresh_token" -> {
                val t = f["refresh_token"] ?: ""
                val r = (if (t.startsWith(REFRESH_PREFIX)) refreshRow(t) else null) ?: return refused("unknown refresh token")
                if (r.client != client.id) return refused("the refresh token is another client's")
                if (r.spent) { revokeFamily(r.account, r.family); return refused("that refresh token was used already: every token of its sign-in is revoked; sign in again") }
                if (!spend(t, now)) return refused("unknown refresh token")
                // its access token revoked (on /connect, a new password, a sixth made): the refresh token goes with it
                val label = McpTokens.labelOf(r.access) ?: return refused("the token was revoked: sign in again")
                // the new token is the old one's kind (a refresh never turns a player grant into a machine's)
                val kind = McpTokens.grantOf(r.access).kind
                McpTokens.revoke(r.account, r.access.take(12))
                grant(r.account, client, kind, label, now, r.family)?.let { json(ex, it) } ?: error(ex, "temporarily_unavailable", "this world keeps no tokens", 503)
            }
            DEVICE_GRANT -> {
                val d = devices[hash(f["device_code"] ?: "")]?.takeIf { it.client.id == client.id } ?: return refused("unknown device code")
                if (d.expires < now) { devices.remove(d.hash); users.remove(d.userCode); return error(ex, "expired_token", "the code has expired: start again") }
                if (d.denied) { devices.remove(d.hash); users.remove(d.userCode); return error(ex, "access_denied", "the player said no") }
                val account = d.account
                if (account == null) {
                    val early = now - d.polled < d.interval * 1000L
                    d.polled = now
                    if (early) { d.interval += 5; return error(ex, "slow_down", "poll every ${d.interval} seconds") }
                    return error(ex, "authorization_pending", "waiting for the player to sign in at /device")
                }
                if (devices.remove(d.hash) == null) return refused("unknown device code")
                users.remove(d.userCode)
                give(account, d.kind, d.machine?.let { "${client.name} on $it" } ?: client.name)
            }
            else -> error(ex, "unsupported_grant_type", "authorization_code, refresh_token or $DEVICE_GRANT")
        }
    }

    /** POST /revoke (RFC 7009): an access or refresh token ends, with its pair. Always 200, as the RFC has it. */
    fun revoke(ex: HttpExchange) {
        if (elsewhere(ex, "/revoke") || only(ex, "POST")) return
        val f = params(ex) ?: return error(ex, "invalid_request", "a form")
        val client = client(clientId(ex, f)) ?: return error(ex, "invalid_client", "unknown client_id", 401)
        val t = f["token"] ?: ""
        val account = when {
            t.startsWith(McpTokens.PREFIX) -> McpTokens.account(t)?.also { McpTokens.revoke(it, t); forgetAccess(hash(t)) }
            t.startsWith(REFRESH_PREFIX) -> refreshRow(t)?.takeIf { it.client == client.id && !it.spent && spend(t) }?.also { McpTokens.revoke(it.account, it.access.take(12)) }?.account
            else -> null
        }
        if (account != null) platform.agent.PlayerMcp.end(account)
        json(ex, emptyMap<String, Any>())
    }

    /** The sign-in pages' routes, on the agent layer's HTTP (platform.agent.AgentLayer). */
    fun routes(context: (String, (HttpExchange) -> Unit) -> Unit) {
        context("/.well-known/oauth-protected-resource") { resource(it) }
        context("/.well-known/oauth-authorization-server") { metadata(it) }
        context("/register") { registration(it) }
        context("/authorize") { authorize(it) }
        context("/token") { token(it) }
        context("/revoke") { revoke(it) }
        context("/device_authorization") { deviceAuthorization(it) }
        context("/device") { device(it) }
    }

    /** Forgets every sign-in under way (a test's clean start). */
    internal fun clear() { pending.clear(); codes.clear(); devices.clear(); users.clear() }
}
