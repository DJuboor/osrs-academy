package platform.agent

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import core.api.log
import core.game.world.GameWorld
import core.tools.Log
import org.json.simple.JSONValue
import java.net.InetSocketAddress
import platform.live.Access
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * The agent layer's HTTP origin: the MCP (JSON-RPC over HTTP POST at /mcp) on port 7790 + world id (prod 7796, dev
 * 7797). Calls run on their own threads and touch the engine only through Agents.onGame, so a slow call never holds a
 * tick. /mcp needs the host's operator token (platform.live.Access: data/academy/operator.token, made at first start), or a
 * player's own token, which plays that player's character and nothing else ([PlayerMcp]), or the research token (the RL
 * services': [RESEARCH] and [RESEARCH_KEYED] only, and /env/step); every
 * other route is public, a player's own or the operator's; only a world whose config says `agent_http_open = true`
 * answers anyone who can reach the port, and it says so at startup. Requests run on at most [THREADS] threads.
 */
object Mcp {
    private var server: HttpServer? = null
    /** HTTP threads at most (AGENT_HTTP_THREADS): a tool call holds one for its own game work (a tick or two); its wait
     *  for the game is parked (Waits) and answered from Waits.replies, so far more calls than threads can be waiting. */
    private val THREADS = System.getenv("AGENT_HTTP_THREADS")?.toIntOrNull()?.coerceAtLeast(8) ?: 256
    private val extra = LinkedHashMap<String, com.sun.net.httpserver.HttpHandler>()
    /** Seconds a request may take to arrive (a bug report's megabytes on a slow line included). */
    const val REQUEST_WITHIN_S = 120

    /** The HTTP threads, with a queue of four calls a thread behind them: past that a call is refused (its connection
     *  closed) rather than held, so a flood of calls can't grow the heap without bound. */
    fun executor(threads: Int = THREADS): ThreadPoolExecutor =
        ThreadPoolExecutor(threads, threads, 60, TimeUnit.SECONDS, LinkedBlockingQueue(threads * 4)).apply { allowCoreThreadTimeOut(true) }

    /**
     * Another part of the academy layer serving on this origin (platform.live: /sprite, /api): register its paths here,
     * before or after startup, so everything shares one port.
     */
    @Synchronized
    fun context(path: String, handler: com.sun.net.httpserver.HttpHandler) {
        extra[path] = handler
        server?.createContext(path, clean(shared(handler)))
    }

    private val UNPLAIN = Regex("""(^|/)\.{1,2}(/|$)|//|\\""")

    /**
     * Whether a request's path (as decoded, %2e and %2f included) is spelt plainly: no `.` or `..` element, no empty
     * one, no backslash. The JDK's server picks a route by the path's start and resolves nothing, while the TLS proxy
     * allows a path by its cleaned form: `/metrics/../api/world` passed the proxy as the public `/api/world` and was
     * answered by /metrics, and so for every route the proxy keeps from the internet.
     */
    fun plain(path: String?): Boolean = path != null && path.startsWith("/") && !UNPLAIN.containsMatchIn(path)

    /** [handler], answering before any route sees it: 400 to a path that is not [plain], 421 to a name this world is not
     *  ([named]), 403 to another site's browser ([foreign]), 404 to AI play where the world has it off ([AiPlay]). */
    private fun clean(handler: com.sun.net.httpserver.HttpHandler) = com.sun.net.httpserver.HttpHandler { ex ->
        val refused = when {
            !plain(ex.requestURI.path) -> 400
            !named(ex.requestHeaders.getFirst("Host"), Access.enforced) -> 421
            foreign(ex) -> 403
            AiPlay.refuses(ex) -> 404
            else -> 0
        }
        if (refused == 0) fairly(ex, handler) else { ex.sendResponseHeaders(refused, -1); ex.close() }
    }

    /** The threads there are ([start]) and the requests that hold them, by who sent them. */
    @Volatile private var size = THREADS
    private val held = HashMap<String?, Int>()

    /**
     * [handler], on terms that leave the layer and the tick to everyone: a request holds its thread for as long as its body
     * takes to come and its answer to be read, so one sender (Access.group) has at most a third as many threads as are free,
     * and however many senders there are some stay free (past that: 429, its body unread). What it asks of the game thread
     * waits its turn there (Agents.asPlayer). The operator's and the fight server's are held to neither, and this host's
     * own (the health check, the website: Access.own) always get a thread.
     */
    private fun fairly(ex: HttpExchange, handler: com.sun.net.httpserver.HttpHandler) {
        val trusted = Access.operator(ex) || Access.research(ex)
        val sender = if (trusted || Access.own(ex)) null else Access.group(Access.address(ex))
        val room = synchronized(held) {
            val has = held[sender] ?: 0
            (sender == null || has < (size - held.values.sum()) / 3).also { if (it) held[sender] = has + 1 }
        }
        if (!room) { ex.responseHeaders.add("Retry-After", "1"); ex.sendResponseHeaders(429, -1); ex.close(); return }
        try { if (trusted) handler.handle(ex) else Agents.asPlayer { handler.handle(ex) } }
        finally { synchronized(held) { held.compute(sender) { _, n -> (n!! - 1).takeIf { it > 0 } } } }
    }

    /** [handler], but what a client asks of a player who is still on the server before this one (?player=, or /api/player/'s ?name=) is answered by that
     *  one, at its [aside] port: only it knows them, and whether the asker is who they say. What is written goes nowhere else:
     *  the stores are this server's. */
    private fun shared(handler: com.sun.net.httpserver.HttpHandler) = com.sun.net.httpserver.HttpHandler { ex ->
        val port = platform.relay.Crossing.pages
        if (port == 0 || ex.requestMethod != "GET" || whose(ex)?.let { platform.relay.Crossing.elsewhere(platform.live.Live.key(it)) } != true) return@HttpHandler handler.handle(ex)
        val c = java.net.URL("http://127.0.0.1:$port${ex.requestURI.rawPath}?${ex.requestURI.rawQuery}").openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = ASIDE_MS; c.readTimeout = ASIDE_MS
            for ((k, v) in ex.requestHeaders) v.forEach { c.addRequestProperty(k, it) }
            val status = c.responseCode
            val body = (c.errorStream ?: c.inputStream).readBytes()
            for ((k, v) in c.headerFields) if (k != null && k.lowercase() !in ITS_OWN) ex.responseHeaders[k] = v
            ex.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            ex.responseBody.use { it.write(body) }
        } catch (e: java.io.IOException) { ex.close() } finally { c.disconnect() } // it ended, or the asker is gone: they ask again
    }
    private fun whose(ex: HttpExchange) = platform.live.Http.query(ex).let { q -> q["player"] ?: q["name"]?.takeIf { ex.requestURI.path.startsWith("/api/player/") } }
    private const val ASIDE_MS = 10_000
    /** Headers of one connection, not of the answer. */
    private val ITS_OWN = setOf("content-length", "transfer-encoding", "connection", "keep-alive", "date")

    private val IP = Regex("""[0-9.]+|\[[0-9A-Fa-f:.]+]""")

    /** Names this world answers to besides an address and a one-word name (localhost, a container's): `hosts` under
     *  [world] in its config, separated by commas. */
    @Volatile var hosts: () -> String = { try { core.game.system.config.ServerConfigParser.tomlData?.getString("world.hosts") ?: "" } catch (e: Exception) { "" } }

    /**
     * Whether [host] (a request's Host) names this world. On an open world (no token needed: agent_http_open) only an
     * address, a one-word name (localhost, a container's) or one of [hosts] does: a page whose own name was made to point
     * here (DNS rebinding) would otherwise read and drive the world from the visitor's browser. Where every route takes a
     * credential, that page holds none of the visitor's, and any name does.
     */
    fun named(host: String?, enforced: Boolean): Boolean {
        if (enforced || host == null) return true
        val name = (if (host.startsWith("[")) host.substringBefore("]") + "]" else host.substringBefore(':')).lowercase()
        return IP.matches(name) || '.' !in name || name in hosts().split(',').map { it.trim().lowercase() }
    }

    /** OAuth's endpoints any page may call (OAuth.cors: no cookie rides on them). */
    private val ANY_PAGE = setOf("/token", "/register", "/revoke", "/device_authorization")

    /**
     * Whether [ex] is another site's browser asking to change something on the strength of what the browser holds or
     * where it is (an open world on this machine): a write whose Origin is not this origin, nor the
     * website beside a public world or the browser client's page (https://play.<domain>). The MCP transport asks this of a local server. A bearer token carries its own
     * authority, and OAuth's own endpoints take any page.
     */
    fun foreign(ex: HttpExchange): Boolean {
        val origin = ex.requestHeaders.getFirst("Origin") ?: return false
        if (ex.requestMethod in setOf("GET", "HEAD", "OPTIONS") || ex.requestURI.path in ANY_PAGE) return false
        if (ex.requestHeaders.getFirst("Authorization")?.trim()?.startsWith("Bearer ", ignoreCase = true) == true) return false
        val host = ex.requestHeaders.getFirst("Host")?.lowercase() ?: return true
        val o = try { java.net.URI(origin.trim()) } catch (e: Exception) { return true }
        val from = o.host?.lowercase() ?: return true // "null": a sandboxed page, a file
        if ((if (o.port == -1) from else "$from:${o.port}") == host) return false
        val site = platform.accounts.OAuth.website("https://$host")?.removePrefix("https://") ?: return true
        return origin.trim().lowercase() !in setOf("https://$site", "https://play.$site")
    }

    /** Whether a POST's body is JSON as it says: application/json, or no type at all (a script's); a browser's plain
     *  text or form (what another site can send unasked) is not. */
    fun json(ex: HttpExchange): Boolean = ex.requestHeaders.getFirst("Content-Type")?.lowercase()?.let { "application/json" in it } ?: true

    /** A port of this machine's alone, where the server after this one asks what it is asked of a player still here ([shared]). */
    @Synchronized fun aside(): Int = aside?.address?.port ?: HttpServer.create(InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 1024).also { s ->
        s.executor = executor(16)
        for ((path, h) in extra) s.createContext(path, clean(h))
        s.start(); aside = s
    }.address.port
    private var aside: HttpServer? = null

    /** The port goes to the server after this one (platform.relay.Crossing). */
    @Synchronized fun stop() { server?.stop(0); server = null }

    /** The port the layer's HTTP is bound to (null until started). */
    val port: Int? get() = server?.address?.port

    /** Starts the layer's HTTP on [port] (7790 + the world id, or AGENT_HTTP_PORT; 0 binds a free one, for tests that
     *  run beside another session's world or tests). */
    fun start(port: Int = (System.getenv("AGENT_HTTP_PORT")?.toIntOrNull()) ?: (7790 + (GameWorld.settings?.worldId ?: 0)), threads: Int = THREADS) {
        platform.live.Build.current()
        if (server != null || System.getenv("AGENT_MCP") == "off") return
        // every call here is a small request and a small reply (players' AIs, the fight service's env_steps, the site):
        // without TCP_NODELAY the JDK's server holds each reply for the client's delayed ACK, 40 ms a call (measured: 23
        // env_steps a second on a lockstep world, platform.rl.LockstepBenchTest; and the fight server's steps)
        System.setProperty("sun.net.httpserver.nodelay", "true")
        // a request has this long to arrive whole (the JDK's server reads it on one of the threads below, for as long as
        // its sender takes): without a limit 256 connections that each sent half a request line held every thread, and
        // the layer answered nobody. Read once, when the JDK's server is first made; a stream's or a tool call's answer
        // may take as long as it likes (no maxRspTime)
        if (System.getProperty("sun.net.httpserver.maxReqTime") == null) System.setProperty("sun.net.httpserver.maxReqTime", REQUEST_WITHIN_S.toString())
        val s = HttpServer.create(InetSocketAddress(port), 1024) // a few hundred AI clients may connect at once
        s.executor = executor(threads); size = threads
        s.createContext("/mcp", clean { ex -> handle(ex) })
        s.createContext("/env/step", clean { ex -> if (Access.research(ex) || Access.requireOperator(ex)) platform.rl.Env.serve(ex) }) // an environment's step, binary
        s.createContext("/health", clean { ex -> reply(ex, 200, mapOf("ok" to true, "tick" to GameWorld.ticks, "build" to platform.live.Build.current(), "agents" to if (Access.operator(ex)) Agents.online.keys.toList() else emptyList())) })
        synchronized(this) { for ((path, h) in extra) s.createContext(path, clean(shared(h))); server = s }
        s.start()
        log(this::class.java, Log.INFO, "agent MCP on port ${s.address.port}")
        if (!Access.enforced) log(this::class.java, Log.WARN, "agent HTTP on port ${s.address.port} is open (agent_http_open = true in the world's config): /mcp and every route answer anyone who can reach the port")
    }

    private fun handle(ex: HttpExchange) {
        if (ex.requestMethod == "POST" && !json(ex)) return reply(ex, 415, mapOf("error" to "POST JSON-RPC to /mcp as Content-Type: application/json"))
        // a player's own AI: its token says whose character, and it gets the players' tools and limits, never the operator's
        ex.requestHeaders.getFirst("Authorization")?.trim()?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.let { return PlayerMcp.handle(ex, it.substring(7).trim()) }
        val operator = Access.operator(ex)
        val research = !operator && Access.research(ex)
        // an MCP client with no credential at all is a player's whose setup lacks the token: told where to get one
        if (!operator && ex.requestMethod != "POST") return PlayerMcp.unauthorized(ex)
        if (ex.requestMethod != "POST") { if (Access.requireOperator(ex)) reply(ex, 405, mapOf("error" to "POST JSON-RPC to /mcp")); return }
        // a stranger's body is read only far enough to see the one call anyone may make (below)
        val req = try { JSONValue.parse(String(ex.requestBody.readNBytes(if (operator || research) Int.MAX_VALUE else 4096))) as Map<*, *> }
            catch (e: Exception) { if (research || Access.requireOperator(ex)) reply(ex, 400, rpcError(null, -32700, "parse error")); return }
        val id = req["id"]
        val params = (req["params"] as? Map<*, *>) ?: emptyMap<Any, Any>()
        // world_info says only how the world is set up (the wiki fills its numbers from it), so anyone may call it; the
        // research token reaches its few tools ([researchRefusal]); the rest of the MCP is the operator's
        if (!(req["method"] == "tools/call" && params["name"] == "world_info") && !operator) {
            if (!research) return PlayerMcp.unauthorized(ex)
            @Suppress("UNCHECKED_CAST")
            researchRefusal(req["method"], params["name"]?.toString(), (params["arguments"] as? Map<String, Any?>) ?: emptyMap(), Access.header(ex, AgentKeys.HEADER))
                ?.let { return reply(ex, 403, rpcError(id, -32001, it)) }
        }
        when (req["method"]) {
            "initialize" -> reply(ex, 200, rpc(id, mapOf(
                "protocolVersion" to (params["protocolVersion"] ?: "2025-03-26"),
                "capabilities" to mapOf("tools" to emptyMap<String, Any>()),
                "serverInfo" to mapOf("name" to "osrs-academy", "version" to "1"))))
            "notifications/initialized" -> { ex.sendResponseHeaders(202, -1); ex.close() }
            "ping" -> reply(ex, 200, rpc(id, emptyMap<String, Any>()))
            "tools/list" -> reply(ex, 200, rpc(id, mapOf("tools" to Tools.all.map {
                mapOf("name" to it.name, "description" to it.description,
                    // a player tool also takes the agent's key; where keys are required, player comes from the key
                    "inputSchema" to mapOf("type" to "object",
                        "properties" to if ("player" in it.properties) it.properties + (AgentKeys.ARG to AgentKeys.property) else it.properties,
                        "required" to if (AgentKeys.enforced) it.required - "player" else it.required))
            })))
            "tools/call" -> {
                // this world stopped for an update: no tick runs the call, so it is told when to come back, its character kept
                if (Restart.stopped) return reply(ex, 200, rpc(id, mapOf("content" to listOf(mapOf("type" to "text", "text" to JSONValue.toJSONString(Restart.ANSWER))), "isError" to false)))
                val name = params["name"]?.toString()
                val tool = Tools.all.find { it.name == name } ?: return reply(ex, 200, rpcError(id, -32602, "no tool named $name"))
                @Suppress("UNCHECKED_CAST")
                val given = (params["arguments"] as? Map<String, Any?>) ?: emptyMap()
                // the character comes from the agent's key where one is sent (and must be, with keys required)
                val args = try { AgentKeys.bind(given, platform.live.Access.header(ex, AgentKeys.HEADER), "player" in tool.properties) }
                    catch (e: ToolError) { return reply(ex, 200, rpc(id, mapOf("content" to listOf(mapOf("type" to "text", "text" to e.message)), "isError" to true))) }
                Agents.called(args)
                // the schema's required arguments: a missing one is an error, not a "null" (login would make a player "Null")
                val missing = tool.required.filter { args[it] == null || args[it].toString().isBlank() }
                if (missing.isNotEmpty()) return reply(ex, 200, rpc(id, mapOf("content" to listOf(mapOf("type" to "text", "text" to "missing required argument${if (missing.size > 1) "s" else ""}: ${missing.joinToString()}")), "isError" to true)))
                fun answer(text: String?, isError: Boolean) = reply(ex, 200, rpc(id, mapOf("content" to listOf(mapOf("type" to "text", "text" to text)), "isError" to isError)))
                val v = try { if (platform.rl.Lockstep.on) platform.rl.Env.call(tool, args) else tool.start(args) } catch (e: Exception) { e }
                // a parked wait (Waits) is answered when it ends, holding no thread meanwhile
                if (v is Parked) {
                    v.future.whenCompleteAsync({ r, e ->
                        try { outcome { if (e != null) throw e else r }.let { (text, isError) -> answer(text, isError) } } catch (_: Exception) { ex.close() }
                    }, Waits.replies)
                    return
                }
                val (text, isError) = outcome { if (v is Exception) throw v else v }
                answer(text, isError)
            }
            else -> reply(ex, 200, rpcError(id, -32601, "unknown method ${req["method"]}"))
        }
    }

    /**
     * What the research token reaches (Access.research): the RL fight server's and the champions' arena's calls. The
     * environment's tools, and the few player tools the fight server walks a seated player in and out with, each only
     * with that character's own agent key (the world hands the key with the fight: RlMembers.request); and the house's
     * Bench bots on the Ladder (rs_rl.ladderbots: ladder_bench, then ladder_step with the key it hands).
     */
    val RESEARCH = setOf("env_info", "env_contract", "env_reset", "env_seat", "env_step", "env_logout", "ladder_bench")
    val RESEARCH_KEYED = setOf("observe", "interact", "travel_to", "inventory_option", "cast_spell", "dialogue_choose", "ladder_step")

    /** Why the research token may not make this call, or null when it may. */
    internal fun researchRefusal(method: Any?, tool: String?, args: Map<String, Any?>, keyHeader: String?): String? {
        val reach = "the research token reaches only ${(RESEARCH + RESEARCH_KEYED).joinToString()}"
        if (method != "tools/call" || (tool !in RESEARCH && tool !in RESEARCH_KEYED)) return "$reach; this call needs the operator token"
        // env_step's action form runs any tool of the layer (on a lockstep world): the act form only
        if (tool == "env_step" && args["action"] != null) return "$reach, and env_step by act only; an action needs the operator token"
        // env_reset starts its characters over (their saves removed): only the arena's own duellists
        if (tool == "env_reset" && (listOfNotNull(args["player"]) + ((args["players"] as? List<*>) ?: emptyList<Any?>())).any { !platform.rl.Duel.arenaName(it.toString().lowercase().replace(' ', '_')) })
            return "$reach, and env_reset for the arena's own duellists only (rl_... or the gallery's names)"
        if (tool in RESEARCH_KEYED && args[AgentKeys.ARG]?.toString().isNullOrBlank() && keyHeader.isNullOrBlank())
            return "$reach, and $tool only with the character's own login key"
        return null
    }

    /** A tool's answer as the text an MCP result carries, or its error's and true. */
    internal fun outcome(run: () -> Any?): Pair<String?, Boolean> = try {
        JSONValue.toJSONString(run()) to false
    } catch (e: ToolError) {
        e.message to true
    } catch (e: Exception) {
        // work done on the game thread comes back wrapped (ExecutionException); a ToolError is meant for the agent as it is
        val cause = (e.cause ?: e)
        // its tick never came: the world stopped for a restart (Restart), and says when to call again
        if (cause is Restart.Stopped) JSONValue.toJSONString(Restart.ANSWER) to false
        else (if (cause is ToolError) cause.message else "${cause::class.java.simpleName}: ${cause.message}") to true
    }

    internal fun rpc(id: Any?, result: Any) = mapOf("jsonrpc" to "2.0", "id" to id, "result" to result)
    internal fun rpcError(id: Any?, code: Int, message: String) = mapOf("jsonrpc" to "2.0", "id" to id, "error" to mapOf("code" to code, "message" to message))

    internal fun reply(ex: HttpExchange, status: Int, body: Any) {
        val bytes = JSONValue.toJSONString(body).toByteArray()
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }
}
