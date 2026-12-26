package platform.accounts

import com.sun.net.httpserver.HttpExchange
import core.game.world.GameWorld
import platform.live.Access
import platform.live.Guesses
import platform.live.Http
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.util.concurrent.ConcurrentHashMap

/**
 * A player's own MCP tokens: the credential their AI client sends to /mcp (`Authorization: Bearer rsmcp_...`), which
 * acts as their one character and nothing else (platform.agent.PlayerMcp). Their AI client gets one by signing in on
 * the world's own page (OAuth: the code grant, or a device code typed on /device), labelled by the client; nobody copies
 * one by hand. A token lasts [LIFE_MS] from when it was made, until revoked. The world keeps only its SHA-256, in the account group's database beside the login tokens (academy_mcp_tokens), so every
 * world sharing the accounts takes it. At most [PER_ACCOUNT] an account, the newest; any of them can be revoked, and a
 * password change revokes them all. Tokens are the account's: one made from a character (its client's session) is its
 account's, and a name's own tokens end when it joins an account ([link], [adopt]): moved along, a token someone made
 on a character before giving it away would play everything on the account that took it in. A
 staff account has them like any other, and its staff character is played too: no staff rights are in force while an
 AI drives a character (PlayerDetails.getRights).
 *
 * One person, several characters: an account's token also plays the names **linked** to it (academy_mcp_links, name ->
 * owner), on every world they are on (Characters: one login, many characters). Linking takes the other name's password,
 * once: nobody links a name they could not log in to, and a name is linked to one owner at a time; a character the
 * account makes ([adopt]) is linked as it is made. An account holds at most Characters.MAX characters in all.
 */
object McpTokens {
    const val TABLE = "academy_mcp_tokens"
    const val PREFIX = "rsmcp_"
    const val PER_ACCOUNT = 5
    const val LINKS = "academy_mcp_links"
    /**
     * What each token is, by its hash; a token with no row (made by hand) is a player grant:
     * - [Grant.PLAYER]: an MCP client the person signed in (Claude, Cursor): plays the account's own characters, never an agent's.
     * - [Grant.MANAGER]: a machine the person signed in to run agents (the agent CLI): registers the account's agents and
     *   mints their tokens (AccountAgents); plays no character itself.
     * - [Grant.AGENT]: one agent's token, minted by a manager (its parent, which takes it along when revoked): plays that
     *   agent's characters only.
     */
    const val GRANTS = "academy_mcp_grants"
    /** Tokens one agent holds at once (a run each); a newer one ends the oldest. */
    const val PER_AGENT = 3
    private val grants = ConcurrentHashMap<String, Pair<Grant, Long>>()
    private val links = ConcurrentHashMap<String, Pair<List<String>, Long>>()
    private const val LENGTH = 32 // base62: about 190 bits
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val SHAPE = Regex("$PREFIX[0-9A-Za-z]{$LENGTH}")
    private val random = SecureRandom()
    /** How long a looked-up token is trusted without asking the database again (a revoke on another world of the group
     *  takes this long to reach this one; on this world it is immediate). */
    private const val CACHE_MS = 60_000L
    private val cache = ConcurrentHashMap<String, Pair<String, Long>>()
    /** Wrong passwords at the token routes, per address (a person's secret: platform.live.Guesses). */
    @Volatile var guesses = Guesses()
    /** Wrong passwords by the account guessed at and the address guessing ([target]): ten in ten minutes, then that
     *  address waits for that account. Counted by account alone, anyone could lock a named person out of their own
     *  sign-in; per address too, the person elsewhere is never held back by a stranger's guesses. */
    @Volatile var targets = Guesses(perAddress = 10, inAll = Int.MAX_VALUE, windowMs = 600_000L)

    /** What [targets] counts a guess at [account] from [address] under. */
    fun target(account: String, address: String) = key(account) + "@" + Access.group(address)

    /**
     * Whether [password] is [account]'s, asked from [address]; null once that has had its guesses. They are the game's
     * logins' as well (LoginGuard.mayTry): by account too, wherever they come from.
     */
    internal fun proves(account: String, password: String, address: String): Boolean? {
        if (guesses.blocked(address) || targets.blocked(target(account, address))) return null
        val typed = account.isNotEmpty() && password.isNotEmpty()
        if (typed && !LoginGuard.mayTry(account, address)) return null
        if (typed && this.password(account, password)) { LoginGuard.succeeded(account, address); return true }
        guesses.wrong(address); if (account.isNotEmpty()) targets.wrong(target(account, address))
        return false
    }

    internal fun hash(token: String) = platform.accounts.hash(token)

    /** The account database (the login tokens': Auth.configure, or a test's); null: no tokens on this world. */
    private val db = AccountTables { c, s ->
        core.tools.LegacyNames.renameTables(c, TABLE, LINKS)
        s.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (hash CHAR(64) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, label VARCHAR(64) NOT NULL, created BIGINT NOT NULL, last_used BIGINT NOT NULL)")
        s.executeUpdate("CREATE TABLE IF NOT EXISTS $LINKS (account VARCHAR(12) NOT NULL PRIMARY KEY, owner VARCHAR(12) NOT NULL, created BIGINT NOT NULL)")
        s.executeUpdate("CREATE TABLE IF NOT EXISTS $GRANTS (hash CHAR(64) NOT NULL PRIMARY KEY, kind VARCHAR(8) NOT NULL, agent VARCHAR(24), parent CHAR(64))")
        links.clear(); cache.clear()
    }

    /** A new token for [account] of kind [grant]; null when the world keeps none. The account's oldest of the same kind
     *  (an agent's: of that agent's) past [PER_ACCOUNT] ([PER_AGENT]) go, with the agent tokens a manager among them minted. */
    fun issue(account: String, label: String, now: Long = System.currentTimeMillis(), grant: Grant = Grant(Grant.PLAYER)): String? {
        val token = PREFIX + String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        val mine = hash(token)
        return db { c ->
            c.prepareStatement("INSERT INTO $TABLE (hash, account, label, created, last_used) VALUES (?, ?, ?, ?, 0)").use {
                it.setString(1, mine); it.setString(2, key(account)); it.setString(3, label.take(64)); it.setLong(4, now); it.executeUpdate()
            }
            c.prepareStatement("INSERT INTO $GRANTS (hash, kind, agent, parent) VALUES (?, ?, ?, ?)").use {
                it.setString(1, mine); it.setString(2, grant.kind); it.setString(3, grant.agent); it.setString(4, grant.parent); it.executeUpdate()
            }
            val same = c.prepareStatement("SELECT t.hash, g.kind, g.agent FROM $TABLE t LEFT JOIN $GRANTS g ON g.hash = t.hash WHERE t.account = ? ORDER BY t.created DESC").use { s ->
                s.setString(1, key(account))
                s.executeQuery().use { r -> generateSequence { if (r.next()) Triple(r.getString(1), r.getString(2) ?: Grant.PLAYER, r.getString(3)) else null }.toList() }
            }.filter { it.second == grant.kind && it.third == grant.agent && it.first != mine }.map { it.first }
            gone(c, same.drop((if (grant.kind == Grant.AGENT) PER_AGENT else PER_ACCOUNT) - 1))
            token
        }
    }

    /** The tokens [hashes] go, with the agent tokens each (a manager) minted, and every grant row left without its token. */
    private fun gone(c: Connection, hashes: List<String>) {
        for (h in hashes) {
            val children = c.prepareStatement("SELECT hash FROM $GRANTS WHERE parent = ?").use { s -> s.setString(1, h); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() } }
            for (x in children + h) { c.prepareStatement("DELETE FROM $TABLE WHERE hash = ?").use { it.setString(1, x); it.executeUpdate() }; cache.remove(x); grants.remove(x) }
        }
        c.createStatement().use { it.executeUpdate("DELETE FROM $GRANTS WHERE hash NOT IN (SELECT hash FROM $TABLE)") }
    }

    /** How long a token is good from when it was made ([OAuth.EXPIRES_S], as the sign-in tells its client): its client
     *  refreshes it before then (OAuth's refresh token), and an agent's run has a new one minted. */
    const val LIFE_MS = OAuth.EXPIRES_S * 1000

    /** The account [token] acts as, or null for one that is not (or no longer) anyone's: revoked, or past [LIFE_MS]. */
    fun account(token: String, now: Long = OAuth.clock()): String? {
        if (!SHAPE.matches(token)) return null
        val h = hash(token)
        cache[h]?.let { (account, at) -> if (now - at < CACHE_MS) return account }
        val account = db { c ->
            c.prepareStatement("SELECT account FROM $TABLE WHERE hash = ? AND created > ?").use { s ->
                s.setString(1, h); s.setLong(2, now - LIFE_MS)
                s.executeQuery().use { r -> if (r.next()) r.getString(1) else null }
            }?.also { c.prepareStatement("UPDATE $TABLE SET last_used = ? WHERE hash = ?").use { s -> s.setLong(1, now); s.setString(2, h); s.executeUpdate() } }
        }
        if (account == null) cache.remove(h) else cache[h] = account to now
        return account
    }

    /** The label of the token whose hash is [hash], or null when it is no one's (revoked, or pushed out by a newer). */
    fun labelOf(hash: String): String? = db { c ->
        c.prepareStatement("SELECT label FROM $TABLE WHERE hash = ?").use { s -> s.setString(1, hash); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null } }
    }

    /** [account]'s tokens, newest first: each one's id (the start of its hash), label, times, kind, agent and parent's id;
     *  never the token. */
    fun list(account: String): List<Map<String, Any?>> = db { c ->
        c.prepareStatement("SELECT t.hash, t.label, t.created, t.last_used, g.kind, g.agent, g.parent FROM $TABLE t LEFT JOIN $GRANTS g ON g.hash = t.hash WHERE t.account = ? ORDER BY t.created DESC").use { s ->
            s.setString(1, key(account))
            s.executeQuery().use { r -> generateSequence { if (r.next()) mapOf("id" to r.getString(1).take(12), "label" to r.getString(2), "created" to r.getLong(3), "lastUsed" to r.getLong(4),
                "kind" to (r.getString(5) ?: Grant.PLAYER), "agent" to r.getString(6), "parent" to r.getString(7)?.take(12)) else null }.toList() }
        }
    } ?: emptyList()

    // ---- what a token is ----

    /** A token's kind (PLAYER, MANAGER, AGENT), its agent's name and the manager that minted it (an AGENT's). */
    class Grant(val kind: String, val agent: String? = null, val parent: String? = null) {
        companion object { const val PLAYER = "player"; const val MANAGER = "manager"; const val AGENT = "agent" }
    }

    /** The grant of the token whose hash is [hash] as kept: a player's where there is no row. */
    fun grantOf(hash: String): Grant = db { c ->
        c.prepareStatement("SELECT kind, agent, parent FROM $GRANTS WHERE hash = ?").use { s ->
            s.setString(1, hash); s.executeQuery().use { r -> if (r.next()) Grant(r.getString(1), r.getString(2), r.getString(3)) else null }
        }
    } ?: Grant(Grant.PLAYER)

    /** [token]'s grant, looked up at most once a minute (a token's kind never changes). */
    fun grant(token: String, now: Long = System.currentTimeMillis()): Grant {
        val h = hash(token)
        grants[h]?.let { (g, at) -> if (now - at < CACHE_MS) return g }
        return grantOf(h).also { grants[h] = it to now }
    }

    /** Revokes [account]'s token [which]: the token itself or its id from [list]. Whether one went. */
    fun revoke(account: String, which: String): Boolean {
        val like = if (SHAPE.matches(which)) hash(which) else which.takeIf { Regex("[0-9a-f]{12}").matches(it) }?.plus("%") ?: return false
        // a manager's agent tokens go with it
        val ended = db { c ->
            val hashes = c.prepareStatement("SELECT hash FROM $TABLE WHERE account = ? AND hash LIKE ?").use { s -> s.setString(1, key(account)); s.setString(2, like); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() } }
            gone(c, hashes); hashes.isNotEmpty()
        } ?: false
        cache.values.removeIf { it.first == key(account) }
        return ended
    }

    /** Every token of [account] (a password change). */
    fun revokeAll(account: String) {
        db { c -> c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, key(account)); it.executeUpdate() } }
        cache.values.removeIf { it.first == key(account) }
    }

    /** The accounts linked to [owner], which its tokens also play (looked up at most once a minute). */
    fun linked(owner: String, now: Long = System.currentTimeMillis()): List<String> {
        // what is kept is this database's: one opened since is asked
        if (db.ready) links[key(owner)]?.let { (list, at) -> if (now - at < CACHE_MS) return list }
        val list = db { c ->
            c.prepareStatement("SELECT account FROM $LINKS WHERE owner = ? ORDER BY created").use { s ->
                s.setString(1, key(owner))
                s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() }
            }
        } ?: emptyList()
        links[key(owner)] = list to now
        return list
    }

    /** The account [name] is linked to, or null for a name that is its own. */
    fun ownerOf(name: String): String? = db { c ->
        c.prepareStatement("SELECT owner FROM $LINKS WHERE account = ?").use { s -> s.setString(1, key(name)); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null } }
    }

    /** When [name] joined the account it is linked to, or null for a name that is its own. */
    fun joined(name: String): Long? = db { c ->
        c.prepareStatement("SELECT created FROM $LINKS WHERE account = ?").use { s -> s.setString(1, key(name)); s.executeQuery().use { r -> if (r.next()) r.getLong(1) else null } }
    }

    /** [name] joined an account: its own tokens end (the account's play it from here). */
    private fun drop(c: Connection, name: String) {
        c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, key(name)); it.executeUpdate() }
        cache.values.removeIf { it.first == key(name) }
    }

    /** [name], a character [owner] just made, is the owner's (no password: nobody else ever had it). */
    fun adopt(owner: String, name: String, now: Long = System.currentTimeMillis()) {
        db { c -> c.prepareStatement("INSERT INTO $LINKS (account, owner, created) VALUES (?, ?, ?)").use { it.setString(1, key(name)); it.setString(2, key(owner)); it.setLong(3, now); it.executeUpdate() }; drop(c, name) }
        links.remove(key(owner))
    }

    /** Links [account] to [owner] (the caller has proved both passwords). Null when done, else why not. */
    fun link(owner: String, account: String, now: Long = System.currentTimeMillis()): String? {
        if (key(owner) == key(account)) return "that is the account itself"
        if (LoginTokens.connect == null) return "this world keeps no tokens"
        links.remove(key(owner))
        if (!Characters.room(owner, Characters.worldsOf(account).size.coerceAtLeast(1))) return "an account holds at most ${Characters.MAX} characters"
        return db<String?> { c ->
            // a refusal names whose it is, so the person knows where to go
            val holder = c.prepareStatement("SELECT owner FROM $LINKS WHERE account = ?").use { s -> s.setString(1, key(account)); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null } }
            val own = c.prepareStatement("SELECT COUNT(*) FROM $LINKS WHERE owner = ?").use { s -> s.setString(1, key(account)); s.executeQuery().use { r -> r.next(); r.getInt(1) } }
            when {
                holder == key(owner) -> "${key(account)} is on this account already"
                holder != null -> "${key(account)} belongs to account $holder; unlink it there first"
                own > 0 -> "${key(account)} is an account with characters of its own: log in as ${key(account)} and add ${key(owner)} to it instead, or take its characters off it first"
                else -> {
                    c.prepareStatement("INSERT INTO $LINKS (account, owner, created) VALUES (?, ?, ?)").use { it.setString(1, key(account)); it.setString(2, key(owner)); it.setLong(3, now); it.executeUpdate() }
                    drop(c, account)
                    null
                }
            }
        }.also { links.remove(key(owner)); if (it == null) signedOut(key(account)) }
    }

    /** [name] joined an account, whose sign-in opens it from here: its own end, in every world of the group. */
    private fun signedOut(name: String) {
        LoginTokens.revokeAll(name); Computers.removeAll(name); WebSessions.endAll(name); AccountEmail.unlink(name, AccountEmail.RESET)
        platform.agent.PlayerMcp.end(name)
        platform.live.Moderation.signOut(name, "joined an account")
    }

    /** A deleted name's links: as a character of another account, and every name linked to it. */
    fun forget(name: String) {
        db { c -> c.prepareStatement("DELETE FROM $LINKS WHERE account = ? OR owner = ?").use { it.setString(1, key(name)); it.setString(2, key(name)); it.executeUpdate() } }
        links.clear()
    }

    /** A rename moved names in the tables (platform.accounts.Rename): nothing looked up before it is trusted. */
    fun renamed() { cache.clear(); links.clear() }

    /** Takes [account] off [owner]'s linked accounts; whether it was one. */
    fun unlink(owner: String, account: String): Boolean = (db { c ->
        c.prepareStatement("DELETE FROM $LINKS WHERE owner = ? AND account = ?").use { it.setString(1, key(owner)); it.setString(2, key(account)); it.executeUpdate() > 0 }
    } ?: false).also { links.remove(key(owner)) }

    /** Whether [password] is [account]'s, and the account may hold a token (a test puts its own check here). */
    @Volatile var password: (String, String) -> Boolean = { account, password ->
        // the RL environment's characters sign in nowhere but through it
        !core.net.registry.AccountRegister.reserved(account) && GameWorld.authenticator.checkLogin(account, password).first.let { answer ->
            // already online says the password was right: a player makes a token while playing
            answer == core.auth.AuthResponse.Success || answer == core.auth.AuthResponse.AlreadyOnline
        }
    }
    /** Whether [account] is a staff account, which is linked to no other (a test puts its own answer here). */
    @Volatile var staff: (String) -> Boolean = { account ->
        try { GameWorld.authenticator.storageProvider.getAccountInfo(account).rights > 0 } catch (e: Exception) { true }
    }

    /**
     * The account a token route's caller may manage: [body]'s player with its password, or that player's client with
     * its session key. Null: the request has been answered (401, or 429 after too many wrong passwords). With two-factor
     * on the password takes the account's "code" too, or the "session" that /list answers once it was given one.
     */
    internal fun owner(ex: HttpExchange, body: Map<*, *>): String? {
        val account = key(body["player"]?.toString() ?: Http.query(ex)["player"] ?: "")
        val pass = body["password"]?.toString() ?: ""
        // the session key alone travels in the clear (varps): a token outlives the session, so it also takes the login's
        // secret, as login tokens do
        if (account.isNotEmpty() && pass.isEmpty() && Access.player(ex, account) && Access.hasLogin(ex, account)) return account
        when (proves(account, pass, Access.address(ex))) {
            null -> { Http.json(ex, mapOf("error" to "too many wrong attempts; wait a minute"), 429); return null }
            false -> { Http.json(ex, mapOf("error" to "wrong name or password"), 401); return null }
            true -> {}
        }
        val session = body["session"]?.toString() ?: ""
        if (session.isNotEmpty() && WebSessions.account(session) == account) return account
        if (path(ex) !in CODED && !coded(ex, body, account, "Enter your two-factor code.")) return null
        return account
    }

    private fun path(ex: HttpExchange) = ex.requestURI.path.substringAfterLast('/')
    /** The routes that take the account's code whoever asks ([handle]), so [owner] does not use it up first; and those
     *  whose "code" is a machine's (AgentRuns.device), which lets none in without two-factor's itself. */
    private val CODED = setOf("give", "link", "unlink", "approve", "deny")

    /** Whether [body]'s "code" is the two-factor code a sign-in by [name] gives, or none is due; else the request is
     *  answered, with [ask] where none was given and the kind "code". */
    internal fun coded(ex: HttpExchange, body: Map<*, *>, name: String, ask: String): Boolean {
        val login = TwoFactor.guard(name) ?: return true
        when (TwoFactor.answer(login, body["code"]?.toString() ?: "", Access.address(ex))) {
            TwoFactor.Answer.OK -> return true
            TwoFactor.Answer.ASK -> Http.json(ex, mapOf("error" to ask, "kind" to "code"), 401)
            TwoFactor.Answer.WAIT -> Http.json(ex, mapOf("error" to "too many wrong codes: wait ten minutes"), 429)
            else -> Http.json(ex, mapOf("error" to "That code is not right. Each works once: try the next one.", "kind" to "code"), 401)
        }
        return false
    }

    /**
     * The routes (the agent layer's HTTP), each a POST of JSON with `player` and `password` (or, from that player's
     * client, its session key in X-Academy-Key and no password):
     * - /api/mcp-token itself makes nothing (410): a token comes from signing in (OAuth).
     * - /api/mcp-token/list: {"tokens": [{id, label, created, lastUsed, kind, agent, parent}], "characters": [linked
     *   accounts], "agents": [{name, created, characters}], "own": [the player's own characters, name@world]}.
     * - /api/mcp-token/give {character, agent}: hands a character of the player's to one of the account's agents;
     *   /api/mcp-token/take {character} takes it back.
     * - /api/mcp-token/link {character, characterPassword}: links that account, so this one's tokens play it too;
     *   /api/mcp-token/unlink {character} takes it off again.
     * - /api/mcp-token/revoke {id}: {"revoked"}; or {token} alone, the token its own proof. A revoke also ends what
     *   that account's AI is doing (PlayerMcp.end).
     * With two-factor on, giving a character to an agent, linking one and taking one off give the account's `code`, and
     * linking a name that has it on gives that name's, `characterCode`.
     */
    fun handle(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST"), 405)
        val body = Http.body(ex)
        val path = ex.requestURI.path
        // no token is made here to copy: an AI client signs in on the world's own page (OAuth)
        if (listOf("/revoke", "/list", "/link", "/unlink", "/give", "/take").none { path.endsWith(it) })
            return Http.json(ex, mapOf("error" to "tokens are no longer made to copy: add this world's /mcp to your AI, and it opens a page to sign in"), 410)
        if (path.endsWith("/revoke") && body["token"] != null) {
            val account = account(body["token"].toString()) ?: return Http.json(ex, mapOf("revoked" to false))
            return Http.json(ex, mapOf("revoked" to revoke(account, body["token"].toString()).also { if (it) platform.agent.PlayerMcp.end(account) }))
        }
        // a character's client manages its account's tokens: it was opened with the account's login
        val asked = owner(ex, body) ?: return
        val account = Characters.owner(asked)
        // the game client has no field for a code: what it shows says where there is one
        if (path(ex) in CODED && !coded(ex, body, asked, if (Access.hasLogin(ex, asked)) "Two-factor is on: do this on the website's Account page." else "Enter your two-factor code.")) return
        // a session for the page only to a password and a code, both checked in owner: a client's key came past them
        val proved = !body["password"]?.toString().isNullOrEmpty() && body["code"] != null && TwoFactor.guard(asked) != null
        when {
            path.endsWith("/revoke") -> Http.json(ex, mapOf("revoked" to revoke(account, body["id"]?.toString() ?: "").also { if (it) platform.agent.PlayerMcp.end(account) }))
            path.endsWith("/list") -> Http.json(ex, (if (proved) mapOf("session" to WebSessions.issue(asked)) else emptyMap()) + mapOf("tokens" to list(account), "characters" to linked(account),
                "agents" to AccountAgents.view(account), "own" to AccountAgents.playerCharacters(account)))
            // the person hands a character of theirs to one of their agents, or takes one back (AccountAgents)
            path.endsWith("/give") -> (AccountAgents.give(account, body["character"]?.toString() ?: "", body["agent"]?.toString() ?: "")
                ?.let { Http.json(ex, mapOf("error" to it), 409) } ?: Http.json(ex, mapOf("agents" to AccountAgents.view(account))))
            path.endsWith("/take") -> (AccountAgents.take(account, body["character"]?.toString() ?: "")
                ?.let { Http.json(ex, mapOf("error" to it), 409) } ?: Http.json(ex, mapOf("agents" to AccountAgents.view(account))))
            path.endsWith("/unlink") -> {
                val other = key(body["character"]?.toString() ?: "")
                val password = body["characterPassword"]?.toString() ?: ""
                // a character made by create_character has a password nobody knows: unlinked as it is, nobody could log in to it
                if (other in linked(account) && Characters.noPassword(other)) {
                    if (password.isEmpty()) return Http.json(ex, mapOf("error" to "delete it instead, or set its password first (characterPassword)"), 409)
                    if (core.net.registry.AccountRegister.passwordProblem(other, password) != null) return Http.json(ex, mapOf("error" to "password"), 400)
                    GameWorld.authenticator.updatePassword(other, password)
                    Characters.passwordSet(other)
                }
                Http.json(ex, mapOf("unlinked" to unlink(account, other).also { if (it) platform.agent.PlayerMcp.end(other) }))
            }
            path.endsWith("/link") -> {
                val other = key(body["character"]?.toString() ?: "")
                // the linked account's password is a guess like any other: a caller signed with a session key came
                // past owner()'s count
                val right = proves(other, body["characterPassword"]?.toString() ?: "", Access.address(ex))
                when {
                    right == null -> Http.json(ex, mapOf("error" to "too many wrong attempts; wait a minute"), 429)
                    !right -> Http.json(ex, mapOf("error" to "wrong name or password for the account to link"), 401)
                    staff(other) || staff(account) -> Http.json(ex, mapOf("error" to "a staff account can't be linked"), 403)
                    !coded(ex, mapOf("code" to body["characterCode"]), other, "$other has two-factor on: add it on the website's Account page.") -> {}
                    else -> link(account, other).let { why -> if (why == null) Http.json(ex, mapOf("linked" to other, "characters" to linked(account))) else Http.json(ex, mapOf("error" to why), 409) }
                }
            }
        }
    }
}
