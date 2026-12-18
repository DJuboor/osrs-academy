package platform.agent

import com.sun.net.httpserver.HttpExchange
import core.game.system.config.ServerConfigParser

/**
 * Whether players' own AIs play on this world: `ai_play` under [world] (config.yaml defaults.ai_play), on unless it
 * says false. Off, the world refuses, before any route sees the request (Mcp.clean), every way a player's AI comes in
 * or is run from: a player's token on /mcp (PlayerMcp), the connect page, the AI sign-in (OAuth and its device grant),
 * AI tokens, the agents' and the co-pilot's routes and the device approvals; the "Your AI" commands are never
 * registered (PlayerCommands.register) and the co-pilot's command is an unknown one (Copilot.command). The world's own services keep
 * /mcp with the operator's and the research token (the fight server drives the world's own fighters through it), and
 * the wiki's anonymous world_info stays. Players then read of the world's fighters as trained bots, never agents.
 */
object AiPlay {
    /** Whether AI play is off (read each time: a test or a config reload changes it). */
    @Volatile var off: () -> Boolean = { try { ServerConfigParser.tomlData?.getBoolean("world.ai_play") == false } catch (e: Exception) { false } }

    /** The routes AI play comes in by, each with what is under it. */
    val PATHS = listOf("/connect", "/mcp/tools", "/api/mcp-token", "/api/agents", "/api/copilot", "/api/devices",
        "/.well-known/oauth-protected-resource", "/.well-known/oauth-authorization-server", "/register", "/authorize",
        "/token", "/revoke", "/device_authorization", "/device")

    /** The commands' group that is AI play's (/agents). */
    const val GROUP = "Your AI"

    /** The names for the world's trained fighters as players read them while [off]: bots, never agents. */
    val NAMES = mapOf("RL agents" to "Trained bots", "RL agent" to "trained bot")

    /** [text] (one of [NAMES]' keys) as a player reads it. */
    fun shown(text: String): String = if (off()) NAMES[text] ?: text else text

    /** Whether [path] is one of [PATHS] or under one. */
    fun aiPath(path: String): Boolean = PATHS.any { path == it || path.startsWith("$it/") }

    /** Whether [ex] is AI play, which this world refuses while [off]: one of [PATHS], or /mcp with a player's bearer token. */
    fun refuses(ex: HttpExchange): Boolean {
        if (!off()) return false
        val path = ex.requestURI.path ?: return false
        if (aiPath(path)) return true
        return (path == "/mcp" || path.startsWith("/mcp/")) &&
            ex.requestHeaders.getFirst("Authorization")?.trim()?.startsWith("Bearer ", ignoreCase = true) == true
    }
}
