package core.agent

import TestUtils
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.Characters
import platform.accounts.LoginGuard
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.accounts.OAuth
import platform.accounts.TwoFactor
import platform.agent.Agents
import platform.agent.Mcp
import platform.live.Access
import platform.live.Guesses
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.sql.DriverManager
import java.util.Base64

/** The MCP's own sign-in (platform.accounts.OAuth): discovery, registration, the code grant with PKCE, the device grant,
 *  refresh and revocation, and the rules that keep it an account's own. */
class OAuthTest {
    // the proxy's Host is sent as given (HttpURLConnection keeps it to itself otherwise)
    companion object { init { System.setProperty("sun.net.http.allowRestrictedHeaders", "true"); TestUtils.preTestSetup() } }

    private val db = File.createTempFile("oauth", ".db").also { it.deleteOnExit() }
    private val operator = File.createTempFile("operator", ".token").apply { writeText("s3cret"); deleteOnExit() }
    private val was = Triple(Access.file, Access.open, McpTokens.password)
    private var now = 1_000_000L
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Access.file = { operator }; Access.open = { false }
        McpTokens.password = { _, password -> password == "hunter22" }
        LoginGuard.wrong = Guesses(LoginGuard.PER_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        LoginGuard.tries = Guesses(LoginGuard.PER_ACCOUNT, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        McpTokens.targets = Guesses(perAddress = 10, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        // every test its own counts: they are the world's, and one class's tests share its JVM
        OAuth.registrations = Guesses(perAddress = 20, inAll = Int.MAX_VALUE, windowMs = 3_600_000L)
        OAuth.deviceStarts = Guesses(perAddress = 30, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.userCodes = Guesses(perAddress = 10, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.grants = Guesses(perAddress = 20, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.clock = { now }; OAuth.clear()
        Access.trustedProxies = { "127.0.0.1" } // the tests' requests name their visitor as the TLS proxy does
        Mcp.start(0)
        OAuth.routes { path, h -> Mcp.context(path) { ex -> h(ex) } }
        ticker.start()
    }

    @AfterEach fun off() {
        ticking = false; ticker.join()
        LoginTokens.connect = null; db.delete()
        Access.file = was.first; Access.open = was.second; McpTokens.password = was.third
        OAuth.clock = System::currentTimeMillis; OAuth.clear()
        Access.trustedProxies = { "" }
    }

    private class Answer(val code: Int, val headers: Map<String, List<String>>, val body: String) {
        val json get() = (JSONValue.parse(body) as? Map<*, *>) ?: emptyMap<Any, Any>()
        val location get() = headers.entries.firstOrNull { it.key.equals("Location", true) }?.value?.first()
        fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.first()
    }

    private fun http(method: String, path: String, body: String? = null, type: String = "application/x-www-form-urlencoded", headers: Map<String, String> = emptyMap()): Answer {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.requestMethod = method
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", type); c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        return Answer(code, c.headerFields.filterKeys { it != null }, text)
    }

    private fun form(vararg pairs: Pair<String, String?>) = pairs.filter { it.second != null }.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
    private fun post(path: String, vararg pairs: Pair<String, String?>) = http("POST", path, form(*pairs))
    private fun get(path: String, vararg pairs: Pair<String, String?>) = http("GET", "$path?" + form(*pairs))
    private fun query(url: String) = URI(url).rawQuery.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
    private fun request(page: String) = Regex("name=\"request\" value=\"([^\"]+)\"").find(page)!!.groupValues[1]

    private val verifier = "v".repeat(20) + "erifier-0123456789_abcdefghijklmnop"
    private val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
    private val redirect = "http://localhost:33418/callback"

    private fun register(name: String = "Claude", redirects: List<String> = listOf(redirect)) =
        http("POST", "/register", JSONValue.toJSONString(mapOf("client_name" to name, "redirect_uris" to redirects, "grant_types" to listOf("authorization_code", "refresh_token"))), "application/json")

    private fun authorize(client: String, to: String = redirect, state: String? = "st4te", method: String? = "S256", challenge: String? = this.challenge) =
        get("/authorize", "response_type" to "code", "client_id" to client, "redirect_uri" to to, "state" to state, "code_challenge" to challenge, "code_challenge_method" to method, "scope" to "play")

    /** Signs in as [name] at a fresh /authorize and allows: the redirect's query. */
    private fun signedIn(client: String, name: String = "oauthme", to: String = redirect): Map<String, String> {
        val page = authorize(client, to).body
        val consent = post("/authorize", "request" to request(page), "action" to "signin", "username" to name, "password" to "hunter22")
        assertTrue("Allow" in consent.body, consent.body)
        val back = post("/authorize", "request" to request(page), "action" to "allow")
        assertEquals(302, back.code)
        assertTrue(back.location!!.startsWith(to.substringBefore("?")), back.location)
        return query(back.location!!)
    }

    private fun exchange(client: String, code: String, verifier: String = this.verifier, to: String = redirect) =
        post("/token", "grant_type" to "authorization_code", "code" to code, "client_id" to client, "redirect_uri" to to, "code_verifier" to verifier)

    private fun tools(token: String) = http("POST", "/mcp", """{"jsonrpc":"2.0","id":1,"method":"tools/list"}""", "application/json", mapOf("Authorization" to "Bearer $token"))

    @Test fun anUnsignedClientIsToldWhereToSignIn() {
        val bare = http("POST", "/mcp", """{"jsonrpc":"2.0","id":1,"method":"initialize"}""", "application/json")
        assertEquals(401, bare.code)
        val challengeHeader = bare.header("WWW-Authenticate")!!
        val origin = "http://127.0.0.1:${Mcp.port}"
        assertTrue("resource_metadata=\"$origin/.well-known/oauth-protected-resource\"" in challengeHeader, challengeHeader)
        val resource = http("GET", "/.well-known/oauth-protected-resource").json
        assertEquals("$origin/mcp", resource["resource"])
        assertEquals(listOf(origin), resource["authorization_servers"])
        assertEquals(200, http("GET", "/.well-known/oauth-protected-resource/mcp").code)
        val meta = http("GET", "/.well-known/oauth-authorization-server")
        assertEquals("*", meta.header("Access-Control-Allow-Origin"), "a browser-based client may read it")
        assertEquals(origin, meta.json["issuer"])
        for (k in listOf("authorization_endpoint", "token_endpoint", "registration_endpoint", "revocation_endpoint", "device_authorization_endpoint"))
            assertTrue(meta.json[k].toString().startsWith(origin), k)
        assertEquals(listOf("S256"), meta.json["code_challenge_methods_supported"])
        assertTrue(OAuth.DEVICE_GRANT in (meta.json["grant_types_supported"] as List<*>))
        // behind the TLS proxy, the name and scheme the person used
        val proxied = http("GET", "/.well-known/oauth-authorization-server", headers = mapOf("Host" to "play.example.org", "X-Forwarded-Proto" to "https")).json
        assertEquals("https://play.example.org", proxied["issuer"])
        // a neighbour of a route is no route
        assertEquals(404, http("GET", "/.well-known/oauth-authorization-serverx").code)
        assertEquals(404, http("POST", "/tokens", "x=1").code)
    }

    @Test fun aClientSignsInWithPkceAndPlaysWithItsToken() {
        val reg = register("Claude Code")
        assertEquals(201, reg.code, reg.body)
        val client = reg.json["client_id"].toString()
        assertEquals("none", reg.json["token_endpoint_auth_method"])
        val page = authorize(client)
        assertEquals(200, page.code)
        assertEquals("DENY", page.header("X-Frame-Options"))
        assertTrue("frame-ancestors 'none'" in page.header("Content-Security-Policy")!!)
        assertTrue("Claude Code" in page.body && "name=\"password\"" in page.body)
        // a wrong password is counted and says so; the right one asks for consent, naming the client and what it may do
        val wrong = post("/authorize", "request" to request(page.body), "action" to "signin", "username" to "oauthme", "password" to "nope")
        assertEquals(401, wrong.code); assertTrue("Wrong username or password" in wrong.body)
        val back = query(run {
            val consent = post("/authorize", "request" to request(page.body), "action" to "signin", "username" to "OauthMe", "password" to "hunter22")
            assertTrue("Let Claude Code play your characters?" in consent.body && "Play the characters of your agents" in consent.body, consent.body)
            assertTrue("an app on this computer (localhost)" in consent.body)
            post("/authorize", "request" to request(page.body), "action" to "allow").location!!
        })
        assertEquals("st4te", back["state"])
        assertEquals("http://127.0.0.1:${Mcp.port}", back["iss"])
        val tokens = exchange(client, back["code"]!!)
        assertEquals(200, tokens.code, tokens.body)
        assertEquals("no-store", tokens.header("Cache-Control"))
        val access = tokens.json["access_token"].toString()
        assertEquals("Bearer", tokens.json["token_type"])
        assertNotNull(tokens.json["refresh_token"]); assertNotNull(tokens.json["expires_in"])
        // the access token is one of the account's MCP tokens: it plays, and /connect lists it under the client's name
        assertTrue(access.startsWith(McpTokens.PREFIX))
        assertEquals("oauthme", McpTokens.account(access))
        assertEquals(200, tools(access).code)
        assertEquals(listOf("Claude Code"), McpTokens.list("oauthme").map { it["label"] })
        // and only its hash is kept, as for the others
        LoginTokens.connect!!().use { c ->
            for (table in listOf(McpTokens.TABLE, OAuth.REFRESH)) c.createStatement().use { s -> s.executeQuery("SELECT * FROM $table").use { r ->
                while (r.next()) for (i in 1..r.metaData.columnCount) assertFalse(r.getString(i)?.let { it == access || it == tokens.json["refresh_token"] } == true, table)
            } }
        }
    }

    /** The consent page says how many characters the AI may play at once as the world allows it now (Characters.AI_MAX). */
    @Test fun theConsentPageNamesTheLiveCapOnAisAtOnce() {
        val was = Characters.people to Characters.cap
        try {
            val client = register().json["client_id"].toString()
            fun consent(people: Int): String {
                Characters.people = { people }; Characters.cap = { 2000 }
                return post("/authorize", "request" to request(authorize(client).body), "action" to "signin", "username" to "oauthme", "password" to "hunter22").body
            }
            assertTrue("chat), at most 50 at once." in consent(100), "a quiet world")
            assertTrue("chat), at most 3 at once." in consent(1900), "a nearly full one")
        } finally { Characters.people = was.first; Characters.cap = was.second }
    }

    /** Signed in as a character of an account, the AI gets the account's token (made under the
     *  character, the AI saw that one only and the account's other characters said "No AI here"). */
    /** A page that sends no referrer has its own form posted with "Origin: null", which the port refuses as another site's. */
    @Test fun aBrowserPostsThePagesOwnForm() {
        val page = authorize(register().json["client_id"] as String)
        assertFalse("no-referrer" in page.body + page.header("Referrer-Policy"), "a browser would post the form as another site's")
        val f = form("request" to request(page.body), "action" to "signin", "username" to "oauthme", "password" to "hunter22")
        val own = http("POST", "/authorize", f, headers = mapOf("Origin" to "http://127.0.0.1:${Mcp.port}"))
        assertTrue("Allow" in own.body, "${own.code} ${own.body}")
        assertEquals(403, http("POST", "/authorize", f, headers = mapOf("Origin" to "https://evil.example")).code)
    }

    @Test fun aSignInAsACharacterIsItsAccounts() {
        assertNull(McpTokens.link("oauthacct", "oauthchar"))
        val client = register().json["client_id"].toString()
        val access = exchange(client, signedIn(client, name = "oauthchar")["code"]!!).json["access_token"].toString()
        assertEquals("oauthacct", McpTokens.account(access))
    }

    @Test fun aCodeIsShortLivedUsedOnceAndBoundToItsVerifierClientAndRedirect() {
        val client = register().json["client_id"].toString()
        val other = register("Other").json["client_id"].toString()
        // a wrong verifier, another client, another redirect: each refused, and the code is spent by the try
        for (attempt in listOf<(String) -> Answer>({ exchange(client, it, verifier = "x".repeat(43)) }, { exchange(other, it) }, { exchange(client, it, to = "http://localhost:1/callback") })) {
            val code = signedIn(client)["code"]!!
            assertEquals("invalid_grant", attempt(code).json["error"])
            assertEquals("invalid_grant", exchange(client, code).json["error"], "spent by the failed try")
        }
        val code = signedIn(client)["code"]!!
        assertEquals(200, exchange(client, code).code)
        assertEquals("invalid_grant", exchange(client, code).json["error"], "used once")
        val late = signedIn(client)["code"]!!
        now += OAuth.CODE_MS + 1
        assertEquals("invalid_grant", exchange(client, late).json["error"], "a minute at most")
    }

    @Test fun pkceAndStateAreRequired() {
        val client = register().json["client_id"].toString()
        // no state: stopped on the page, never redirected
        val noState = authorize(client, state = null)
        assertEquals(400, noState.code); assertNull(noState.location)
        // PKCE missing or not S256: back to the client with the error and its state
        for (a in listOf(authorize(client, challenge = null), authorize(client, method = "plain"), authorize(client, method = null))) {
            assertEquals(302, a.code)
            val q = query(a.location!!)
            assertEquals("invalid_request", q["error"]); assertEquals("st4te", q["state"])
        }
    }

    @Test fun onlyARegisteredRedirectIsEverFollowed() {
        val client = register(redirects = listOf(redirect, "https://claude.ai/api/mcp/auth_callback")).json["client_id"].toString()
        // a loopback redirect may change its port (RFC 8252), nothing else may
        assertTrue(signedIn(client, to = "http://localhost:50123/callback")["code"] != null)
        assertTrue(signedIn(client, to = "https://claude.ai/api/mcp/auth_callback")["code"] != null)
        for (to in listOf("http://localhost:33418/elsewhere", "http://127.0.0.1:33418/callback", "https://claude.ai/api/mcp/auth_callback/x",
                "https://evil.example/api/mcp/auth_callback", "https://claude.ai/api/mcp/auth_callback?next=https://evil.example", "http://localhost:33418/callback#x")) {
            val a = authorize(client, to)
            assertEquals(400, a.code, to); assertNull(a.location, to)
        }
        // an unknown client is stopped on the page too
        assertNull(authorize("c_nobody").location)
        // what a client may register: https, loopback http, an app's own scheme
        for (bad in listOf("javascript:alert(1)", "http://evil.example/cb", "https://ok.example/cb#frag", "data:text/html,x", "file:///etc/passwd", "https://user@ok.example/cb", "not a uri"))
            assertEquals(400, register(redirects = listOf(bad)).code, bad)
        for (ok in listOf("cursor://anysphere.cursor-mcp/oauth/callback", "http://127.0.0.1/cb", "http://[::1]:9/cb", "https://chatgpt.com/connector_platform_oauth_redirect"))
            assertEquals(201, register(redirects = listOf(ok)).code, ok)
        // a client's name is shown as text, never as markup
        val sly = register(name = "<script>alert(1)</script>").json["client_id"].toString()
        val page = authorize(sly).body
        assertFalse("<script>" in page); assertTrue("&lt;script&gt;" in page)
    }

    @Test fun refreshRotatesAndDiesWithItsAccessToken() {
        val client = register().json["client_id"].toString()
        val first = exchange(client, signedIn(client)["code"]!!).json
        val again = post("/token", "grant_type" to "refresh_token", "refresh_token" to first["refresh_token"].toString(), "client_id" to client)
        assertEquals(200, again.code, again.body)
        val second = again.json
        assertNull(McpTokens.account(first["access_token"].toString()), "the old access token went with the refresh")
        assertEquals("oauthme", McpTokens.account(second["access_token"].toString()))
        assertEquals(1, McpTokens.list("oauthme").size)
        assertEquals("invalid_grant", post("/token", "grant_type" to "refresh_token", "refresh_token" to first["refresh_token"].toString(), "client_id" to client).json["error"], "used once")
        // another client cannot use it
        val other = register("Other").json["client_id"].toString()
        assertEquals("invalid_grant", post("/token", "grant_type" to "refresh_token", "refresh_token" to second["refresh_token"].toString(), "client_id" to other).json["error"])
        // revoked on /connect (by its id), the refresh token is no use either
        val third = exchange(client, signedIn(client)["code"]!!).json
        val id = McpTokens.hash(third["access_token"].toString()).take(12)
        assertTrue(id in McpTokens.list("oauthme").map { it["id"] })
        assertTrue(McpTokens.revoke("oauthme", id))
        assertEquals("invalid_grant", post("/token", "grant_type" to "refresh_token", "refresh_token" to third["refresh_token"].toString(), "client_id" to client).json["error"])
    }

    /** A refresh token used a second time (a thief's copy, or the thief's own use first) revokes every token of its
     *  sign-in; the account's other sign-ins stay. */
    @Test fun aReusedRefreshTokenRevokesItsSignIn() {
        val client = register().json["client_id"].toString()
        fun refresh(t: Any?) = post("/token", "grant_type" to "refresh_token", "refresh_token" to t.toString(), "client_id" to client)
        val first = exchange(client, signedIn(client)["code"]!!).json
        val other = exchange(client, signedIn(client)["code"]!!).json
        val second = refresh(first["refresh_token"]).json
        val third = refresh(second["refresh_token"]).json
        assertEquals("oauthme", McpTokens.account(third["access_token"].toString()))
        assertEquals("invalid_grant", refresh(first["refresh_token"]).json["error"], "used already")
        assertNull(McpTokens.account(third["access_token"].toString()), "its sign-in's newest token is revoked")
        assertEquals("invalid_grant", refresh(third["refresh_token"]).json["error"], "and its refresh token")
        assertEquals("oauthme", McpTokens.account(other["access_token"].toString()), "another sign-in of the account stays")
        assertEquals(200, refresh(other["refresh_token"]).code)
    }

    /** An access token lasts what its client is told, then answers no more; its refresh token renews it. */
    @Test fun anAccessTokenExpiresAndARefreshRenewsIt() {
        val client = register().json["client_id"].toString()
        val t = exchange(client, signedIn(client)["code"]!!).json
        assertEquals(OAuth.EXPIRES_S, t["expires_in"])
        now += OAuth.EXPIRES_S * 1000 - 120_000
        assertEquals("oauthme", McpTokens.account(t["access_token"].toString()))
        now += 180_000
        assertNull(McpTokens.account(t["access_token"].toString()))
        assertEquals(401, tools(t["access_token"].toString()).code)
        val renewed = post("/token", "grant_type" to "refresh_token", "refresh_token" to t["refresh_token"].toString(), "client_id" to client)
        assertEquals(200, renewed.code, renewed.body)
        assertEquals(200, tools(renewed.json["access_token"].toString()).code)
    }

    /** No app passes for another by its name: names are plain ASCII, a well-known name is marked as not checked, and the
     *  pages call every registered app unverified and name where it returns the person. */
    @Test fun anAppNamedLikeAWellKnownOneIsShownAsUnverified() {
        assertEquals("laude", register(name = "Сlaude").json["client_name"], "a Cyrillic C is no Latin one")
        val evil = register(name = "Claude", redirects = listOf("https://evil.example/cb")).json["client_id"].toString()
        val signIn = authorize(evil, to = "https://evil.example/cb").body
        assertTrue("Claude (name not checked) at evil.example" in signIn, signIn)
        assertTrue("Unverified app" in signIn, signIn)
        val consent = post("/authorize", "request" to request(signIn), "action" to "signin", "username" to "oauthme", "password" to "hunter22").body
        assertTrue("Let Claude (name not checked) at evil.example play your characters?" in consent, consent)
        val plain = register(name = "My Bot").json["client_id"].toString()
        assertTrue("My Bot at an app on this computer (localhost)" in authorize(plain).body)
    }

    @Test fun revocationEndsTheTokenAndItsPair() {
        val client = register().json["client_id"].toString()
        val t = exchange(client, signedIn(client)["code"]!!).json
        assertEquals(200, post("/revoke", "token" to t["refresh_token"].toString(), "client_id" to client).code)
        assertNull(McpTokens.account(t["access_token"].toString()))
        assertEquals(401, tools(t["access_token"].toString()).code)
        val u = exchange(client, signedIn(client)["code"]!!).json
        assertEquals(200, post("/revoke", "token" to u["access_token"].toString(), "token_type_hint" to "access_token", "client_id" to client).code)
        assertEquals("invalid_grant", post("/token", "grant_type" to "refresh_token", "refresh_token" to u["refresh_token"].toString(), "client_id" to client).json["error"])
        // an unknown token is still 200 (RFC 7009)
        assertEquals(200, post("/revoke", "token" to "rsrt_nothing", "client_id" to client).code)
    }

    @Test fun anAgentWithNoBrowserSignsInByADeviceCode() {
        val start = post("/device_authorization", "client_id" to OAuth.AGENT, "scope" to "play")
        assertEquals(200, start.code, start.body)
        val d = start.json
        val device = d["device_code"].toString(); val user = d["user_code"].toString()
        assertTrue(Regex("[A-Z]{4}-[A-Z]{4}").matches(user), user)
        assertEquals("http://127.0.0.1:${Mcp.port}/device", d["verification_uri"])
        assertEquals("http://127.0.0.1:${Mcp.port}/device?user_code=$user", d["verification_uri_complete"])
        assertEquals(OAuth.INTERVAL_S.toLong(), d["interval"]); assertEquals(600L, d["expires_in"])
        fun poll() = post("/token", "grant_type" to OAuth.DEVICE_GRANT, "device_code" to device, "client_id" to OAuth.AGENT).json
        assertEquals("authorization_pending", poll()["error"])
        assertEquals("slow_down", poll()["error"], "polled again at once")
        // the person types the code (any case, any dashes), signs in and allows, checking the code shown
        assertTrue(user in get("/device", "user_code" to user).body)
        val page = post("/device", "user_code" to user.lowercase().replace("-", " "))
        assertEquals(200, page.code, page.body)
        val consent = post("/device", "request" to request(page.body), "action" to "signin", "username" to "deviceme", "password" to "hunter22")
        assertTrue(user in consent.body && "OSRS agent" in consent.body, consent.body)
        // a pending sign-in of the device flow is not finished at /authorize
        assertEquals(400, post("/authorize", "request" to request(page.body), "action" to "allow").code)
        assertTrue("signed in" in post("/device", "request" to request(page.body), "action" to "allow").body)
        now += 11_000
        val tokens = poll()
        assertEquals("Bearer", tokens["token_type"], tokens.toString())
        assertEquals("deviceme", McpTokens.account(tokens["access_token"].toString()))
        assertNotNull(tokens["refresh_token"]); assertNotNull(tokens["expires_in"])
        assertEquals(200, tools(tokens["access_token"].toString()).code)
        assertEquals("invalid_grant", poll()["error"], "the device code is used once")
        // an unknown client, and a code past its ten minutes
        assertEquals(401, post("/device_authorization", "client_id" to "nobody").code)
        val late = post("/device_authorization", "client_id" to OAuth.AGENT).json
        now += OAuth.DEVICE_MS + 1
        assertEquals("expired_token", post("/token", "grant_type" to OAuth.DEVICE_GRANT, "device_code" to late["device_code"].toString(), "client_id" to OAuth.AGENT).json["error"])
        assertEquals(400, post("/device", "user_code" to late["user_code"].toString()).code)
    }

    @Test fun aDeniedDeviceIsToldSo() {
        val d = post("/device_authorization", "client_id" to OAuth.AGENT).json
        val page = post("/device", "user_code" to d["user_code"].toString())
        post("/device", "request" to request(page.body), "action" to "signin", "username" to "deviceno", "password" to "hunter22")
        post("/device", "request" to request(page.body), "action" to "deny")
        now += 11_000
        assertEquals("access_denied", post("/token", "grant_type" to OAuth.DEVICE_GRANT, "device_code" to d["device_code"].toString(), "client_id" to OAuth.AGENT).json["error"])
    }

    @Test fun guessesAreCountedLikeTheLogins() {
        val client = register().json["client_id"].toString()
        val page = authorize(client).body
        // passwords: ten wrong from an address, then even the right one waits
        repeat(LoginGuard.PER_ADDRESS) { assertEquals(401, post("/authorize", "request" to request(page), "action" to "signin", "username" to "victim$it", "password" to "nope").code) }
        assertEquals(429, post("/authorize", "request" to request(page), "action" to "signin", "username" to "oauthme", "password" to "hunter22").code)
        // user codes: ten wrong from an address, then even a right one waits
        val d = post("/device_authorization", "client_id" to OAuth.AGENT).json
        repeat(10) { assertEquals(400, post("/device", "user_code" to "BBBB-BBB$it").code) }
        assertEquals(429, post("/device", "user_code" to d["user_code"].toString()).code)
        // wrong grants at /token: twenty, then the address waits
        repeat(20) { assertEquals("invalid_grant", exchange(client, "guess$it").json["error"]) }
        assertEquals(429, exchange(client, "guess").code)
    }

    /** Guesses lock nobody else out: wrong passwords hold back the address guessing at that account, not the account's
     *  person elsewhere; wrong user codes are counted by address, an IPv6 /64 as one, with no cap for all together. */
    @Test fun guessesHoldBackTheGuesserNotThePerson() {
        val client = register().json["client_id"].toString()
        val page = authorize(client).body
        fun signIn(from: String, password: String) = http("POST", "/authorize", form("request" to request(page), "action" to "signin", "username" to "oauthme", "password" to password), headers = mapOf("X-Forwarded-For" to from))
        repeat(10) { assertEquals(401, signIn("198.51.100.1", "nope$it").code) }
        assertEquals(429, signIn("198.51.100.1", "hunter22").code)
        val elsewhere = signIn("198.51.100.2", "hunter22")
        assertTrue("Allow" in elsewhere.body, "the person elsewhere signs in: ${elsewhere.body}")
        val d = post("/device_authorization", "client_id" to OAuth.AGENT).json
        fun code(from: String, code: String) = http("POST", "/device", form("user_code" to code), headers = mapOf("X-Forwarded-For" to from)).code
        repeat(10) { assertEquals(400, code("2001:db8:1:2::$it", "BBBB-BBB$it")) }
        assertEquals(429, code("2001:db8:1:2:ffff::9", d["user_code"].toString()), "one /64")
        assertEquals(200, code("2001:db8:1:3::1", d["user_code"].toString()), "another's code goes on")
    }

    /** A registered client that never got a token is forgotten after a day; one that did stays. */
    @Test fun aClientThatNeverSignedAnyoneInIsForgotten() {
        val idle = register(name = "Idle").json["client_id"].toString()
        val used = register().json["client_id"].toString()
        exchange(used, signedIn(used)["code"]!!)
        now += OAuth.UNUSED_MS + 1
        register(name = "Next")
        assertNull(OAuth.client(idle))
        assertNotNull(OAuth.client(used))
    }

    /** [name] with two-factor on: its secret. */
    private fun enrolled(name: String): ByteArray {
        TwoFactor.key = { "test key" }; TwoFactor.clock = { now }
        val secret = base32(TwoFactor.begin(name, "Test")!!.first)
        assertNotNull(TwoFactor.confirm(name, TwoFactor.code(secret, now / 1000 / TwoFactor.STEP_S), now))
        now += TwoFactor.STEP_S * 1000 // the confirming code's step is taken
        return secret
    }

    @Test fun anAccountWithTwoFactorGivesItsCode() {
        val secret = enrolled("oauthmod")
        val client = register().json["client_id"].toString()
        val page = authorize(client).body
        val asked = post("/authorize", "request" to request(page), "action" to "signin", "username" to "oauthmod", "password" to "hunter22")
        assertTrue("Two-factor code" in asked.body, asked.body)
        // consent cannot be skipped to
        assertEquals(200, post("/authorize", "request" to request(page), "action" to "allow").code)
        assertNull(post("/authorize", "request" to request(page), "action" to "allow").location)
        assertEquals(401, post("/authorize", "request" to request(page), "action" to "code", "code" to "000000").code)
        val consent = post("/authorize", "request" to request(page), "action" to "code", "code" to TwoFactor.code(secret, now / 1000 / TwoFactor.STEP_S))
        assertTrue("Allow" in consent.body, consent.body)
        assertNotNull(query(post("/authorize", "request" to request(page), "action" to "allow").location!!)["code"])
    }

    /** A sign-in's steps are taken one at a time, each from where the one before it ended, however slow the accounts answer. */
    @Test fun aSignInsStepsAreTakenOneAtATime() {
        val secret = enrolled("oauthslow")
        val request = request(authorize(register().json["client_id"].toString()).body)
        val connect = LoginTokens.connect!!
        LoginTokens.connect = { Thread.sleep(100); connect() }
        val signIn = kotlin.concurrent.thread { post("/authorize", "request" to request, "action" to "signin", "username" to "oauthslow", "password" to "hunter22") }
        val sent = ArrayList<String?>()
        while (signIn.isAlive) sent += post("/authorize", "request" to request, "action" to "allow").location
        LoginTokens.connect = connect
        assertEquals(setOf(null), sent.toSet())
        val consent = post("/authorize", "request" to request, "action" to "code", "code" to TwoFactor.code(secret, now / 1000 / TwoFactor.STEP_S))
        assertTrue("Allow" in consent.body, consent.body)
    }

    /** An address has so many sign-ins open at a time: a new one ends its oldest, and nobody else's. */
    @Test fun anAddressHoldsSoManySignInsAtATime() {
        val client = register().json["client_id"].toString()
        fun open(from: String): String {
            now++ // each begun after the one before it
            return request(http("GET", "/authorize?" + form("response_type" to "code", "client_id" to client, "redirect_uri" to redirect, "state" to "s", "code_challenge" to challenge,
                "code_challenge_method" to "S256"), headers = mapOf("X-Forwarded-For" to from)).body)
        }
        fun signIn(request: String) = post("/authorize", "request" to request, "action" to "signin", "username" to "oauthme", "password" to "hunter22").code
        val oldest = open("203.0.113.5"); val theirs = open("203.0.113.6")
        val latest = (1..20).map { open("203.0.113.5") }.last()
        assertEquals(400, signIn(oldest)); assertEquals(200, signIn(theirs)); assertEquals(200, signIn(latest))
    }

    private fun base32(text: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0; var bits = 0
        for (ch in text) { buffer = (buffer shl 5) or "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(ch); bits += 5; if (bits >= 8) { out.write((buffer shr (bits - 8)) and 0xff); bits -= 8 } }
        return out.toByteArray()
    }
}
