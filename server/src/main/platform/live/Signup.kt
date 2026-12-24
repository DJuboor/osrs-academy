package platform.live

import com.sun.net.httpserver.HttpExchange
import core.ServerConstants
import core.auth.UserAccountInfo
import core.game.world.GameWorld
import core.net.registry.AccountRegister
import core.net.registry.RegistryResponse
import platform.accounts.AccountEmail
import platform.accounts.LoginGuard
import platform.agent.Mcp
import java.io.File
import java.security.MessageDigest

/**
 * Making an account from the website: POST /api/signup {name, password, address, email?} and GET /api/signup/name?name=&address=
 * (whether a name is free, with 2009's suggestions for a taken one). Only for the website's server: a request carries the
 * token in the world's data (academy/signup.token, written by deploy/stack.sh from the host's secrets, never in the repo), and
 * a world without the file refuses, so the route is not public (DESIGN.md M1) and the `address` it is told (the
 * visitor's, as the website's proxy saw it) can be believed. The rules are the client's create window's own
 * (core.net.registry.AccountRegister): its name and password rules, its hashing (the authenticator's), an owner's name
 * never made, and its count of accounts an address may make in a day, shared with the game's path. On top of those, for
 * the open internet: [HOURLY] accounts an hour from everyone, and [asks] name questions a minute from one address, so
 * the route says no more of who has an account than the create window does.
 */
object Signup {
    const val HEADER = "X-Signup-Token"
    const val HOURLY = 2000

    @Volatile var file: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/signup.token") }
    @Volatile var hourly = Guesses(Int.MAX_VALUE, HOURLY, 3_600_000L)
    @Volatile var asks = Guesses(30, Int.MAX_VALUE, 60_000L)

    internal fun token(): String? = file().takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    /** A name as the create window sends it: lower case, underscores for spaces. */
    fun name(raw: String): String = raw.trim().replace(" ", "_").lowercase().replace("|", "")

    private fun free(name: String): Boolean = GameWorld.authenticator.canCreateAccountWith(UserAccountInfo.createDefault().also { it.username = name })

    private fun taken(name: String) = mapOf("name" to name, "available" to false, "error" to "taken", "suggestions" to AccountRegister.suggestions(name) { free(it) })

    /** Whether [raw] can be made: (status, {name, available, error?, suggestions?}). */
    fun available(raw: String, address: String): Pair<Int, Map<String, Any?>> {
        val n = name(raw)
        if (AccountRegister.invalidUsername(n)) return 200 to mapOf("name" to n, "available" to false, "error" to "name")
        if (asks.blocked(address)) return 429 to mapOf("error" to "limit")
        asks.wrong(address)
        return 200 to if (free(n)) mapOf("name" to n, "available" to true) else taken(n)
    }

    /**
     * Makes the account: (status, {ok, name} or {error: name|email|password_length|password|password_name|limit|taken|failed}).
     * An [email] is optional and kept for password recovery only ([Account]); its confirmation is the answer's `mail`.
     */
    fun create(raw: String, password: String, address: String, email: String = ""): Pair<Int, Map<String, Any?>> {
        val n = name(raw)
        val mail = email.trim().lowercase()
        if (AccountRegister.invalidUsername(n)) return 400 to mapOf("error" to "name")
        if (mail.isNotEmpty() && !AccountEmail.valid(mail)) return 400 to mapOf("error" to "email")
        when (AccountRegister.passwordProblem(n, password)) {
            null -> {}
            RegistryResponse.INVALID_PASS_LENGTH -> return 400 to mapOf("error" to "password_length")
            RegistryResponse.PASS_SIMILAR_TO_USER -> return 400 to mapOf("error" to "password_name")
            else -> return 400 to mapOf("error" to "password")
        }
        // refused before the name is looked at: an address past its limit learns nothing of who has an account; nor is
        // an account made whose confirmation could not be mailed ([Account.mayConfirm])
        if (AccountRegister.CREATES.blocked(address) || hourly.blocked(address) || asks.blocked(address)
            || (mail.isNotEmpty() && AccountEmail.on() && !Account.mayConfirm(n, address))) return 429 to mapOf("error" to "limit")
        if (!free(n)) { asks.wrong(address); return 409 to taken(n) }
        val info = UserAccountInfo.createDefault().also { it.username = n; it.password = password }
        if (!GameWorld.authenticator.createAccountWith(info)) return 500 to mapOf("error" to "failed")
        AccountRegister.CREATES.wrong(address); hourly.wrong(address)
        NewAccounts.made(n, address, "on the website") // told to staff where world.new_account_posts is on
        val mails = if (mail.isNotEmpty() && AccountEmail.on()) Account.first(n, mail, address) else emptyList()
        return 201 to mapOf("ok" to true, "name" to n) + if (mails.isEmpty()) emptyMap() else mapOf("mail" to mails)
    }

    /** [route] under [path], for the website alone: a request without the world's signup token is refused. */
    fun guarded(path: String, route: (HttpExchange) -> Pair<Int, Map<String, Any?>>) {
        Mcp.context(path) { ex ->
            try {
                val want = token()
                val got = ex.requestHeaders.getFirst(HEADER)
                if (want == null || got == null || !MessageDigest.isEqual(got.toByteArray(), want.toByteArray())) return@context Http.json(ex, mapOf("error" to "forbidden"), 403)
                val (status, body) = route(ex)
                Http.json(ex, body, status)
            } catch (e: Throwable) {
                e.printStackTrace()
                try { Http.json(ex, mapOf("error" to "failed"), 500) } catch (_: Exception) { ex.close() }
            }
        }
    }

    fun register() {
        guarded("/api/signup") { ex ->
            when {
                ex.requestURI.path == "/api/signup/name" && ex.requestMethod == "GET" -> Http.query(ex).let { q -> available(q["name"] ?: "", address(q["address"])) }
                ex.requestURI.path == "/api/signup" && ex.requestMethod == "POST" -> body(ex).let { b -> create(b["name"]?.toString() ?: "", b["password"]?.toString() ?: "", address(b["address"]), b["email"]?.toString() ?: "") }
                else -> 404 to mapOf("error" to "not found")
            }
        }
        Account.register()
        Staff.register()
    }

    /** The visitor's address as the website tells it, as the limits count it ([LoginGuard.net]: an IPv6 one's /64); a
     *  request without one is counted as one address. */
    internal fun address(told: Any?): String = told?.toString()?.trim()?.take(64)?.takeIf { it.isNotEmpty() }?.let { LoginGuard.net(it) } ?: "website"

    internal fun body(ex: HttpExchange): Map<*, *> =
        String(ex.requestBody.readNBytes(4096)).let { try { org.json.simple.JSONValue.parse(it) as? Map<*, *> } catch (e: Exception) { null } } ?: emptyMap<Any, Any>()
}
