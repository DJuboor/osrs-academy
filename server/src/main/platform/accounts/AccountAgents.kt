package platform.accounts

import com.sun.net.httpserver.HttpExchange
import platform.live.Http
import java.sql.Connection
import java.util.concurrent.ConcurrentHashMap

/**
 * An account's agents: programs the person runs on their own machines (the agent CLI), each with a
 * name and characters of its own. Every character has an owner: the player (the default, and every character from
 * before), or one agent of its account. An agent's token (McpTokens.Grant.AGENT) plays its own characters only, and a
 * player grant (an MCP client like Claude) the player's own only.
 * - A character an agent makes (create_character with its token) is that agent's: its alts.
 * - The person hands one of their own characters to an agent ([give]: `/agents give` in the game client, /connect, or
 *   the website's account page), which moves it; [take] returns it.
 * - A manager token (a machine signed in to run agents) registers agents and mints their tokens: [handle].
 * Kept beside the accounts (the login tokens' database): [TABLE] (account, name, created) and [OWNED] (name, world ->
 * account, agent; no row: the player's).
 */
object AccountAgents {
    const val TABLE = "academy_agents"
    const val OWNED = "academy_agent_characters"
    /** Agents an account holds. */
    const val MAX = 20
    private val NAME = Regex("[a-z0-9][a-z0-9_-]{0,23}")
    /** How long a character's owner is trusted without asking the database again (a take-back on another world reaches
     *  this one in this long; on this world at once). */
    private const val CACHE_MS = 10_000L
    private val owners = ConcurrentHashMap<String, Pair<String?, Long>>()
    @Volatile private var made: Any? = null

    private fun key(name: String) = name.trim().lowercase().replace(' ', '_')
    /** An agent's name as kept: lower case, a space as a dash. */
    fun name(raw: String) = raw.trim().lowercase().replace(' ', '-')

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                c.createStatement().use {
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (account VARCHAR(12) NOT NULL, name VARCHAR(24) NOT NULL, created BIGINT NOT NULL, PRIMARY KEY (account, name))")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $OWNED (name VARCHAR(12) NOT NULL, world INT NOT NULL, account VARCHAR(12) NOT NULL, agent VARCHAR(24) NOT NULL, PRIMARY KEY (name, world))")
                }
                made = connect
            }
            block(c)
        }
    }

    /** [account]'s agents, oldest first, with when each was made. */
    fun list(account: String): List<Pair<String, Long>> = db { c ->
        c.prepareStatement("SELECT name, created FROM $TABLE WHERE account = ? ORDER BY created, name").use { s ->
            s.setString(1, key(account)); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) to r.getLong(2) else null }.toList() }
        }
    } ?: emptyList()

    fun exists(account: String, agent: String) = list(account).any { it.first == name(agent) }

    /** Registers [raw] as an agent of [account] (one there already is fine): null, else why not. */
    fun register(account: String, raw: String, now: Long = System.currentTimeMillis()): String? {
        val agent = name(raw)
        if (!NAME.matches(agent)) return "an agent's name is 1-24 letters, digits, - and _"
        val have = list(account)
        if (have.any { it.first == agent }) return null
        if (have.size >= MAX) return "an account has at most $MAX agents"
        db { c -> c.prepareStatement("INSERT INTO $TABLE (account, name, created) VALUES (?, ?, ?)").use { it.setString(1, key(account)); it.setString(2, agent); it.setLong(3, now); it.executeUpdate() } }
            ?: return "this world keeps no accounts"
        return null
    }

    /** The agent [name]@[world] is played by, or null for its player's own. */
    fun owner(name: String, world: Int, now: Long = System.currentTimeMillis()): String? {
        val id = "${key(name)}@$world"
        owners[id]?.let { (o, at) -> if (now - at < CACHE_MS) return o }
        val o = db { c ->
            c.prepareStatement("SELECT agent FROM $OWNED WHERE name = ? AND world = ?").use { s -> s.setString(1, key(name)); s.setInt(2, world); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null } }
        }
        owners[id] = o to now
        return o
    }

    /** The account whose agent plays [name]@[world], or null for a player's own character. */
    fun account(name: String, world: Int): String? = db { c ->
        c.prepareStatement("SELECT account FROM $OWNED WHERE name = ? AND world = ?").use { s -> s.setString(1, key(name)); s.setInt(2, world); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null } }
    }

    private fun set(account: String, character: String, world: Int, agent: String?) {
        db { c ->
            c.prepareStatement("DELETE FROM $OWNED WHERE name = ? AND world = ?").use { it.setString(1, key(character)); it.setInt(2, world); it.executeUpdate() }
            if (agent != null) c.prepareStatement("INSERT INTO $OWNED (name, world, account, agent) VALUES (?, ?, ?, ?)").use {
                it.setString(1, key(character)); it.setInt(2, world); it.setString(3, key(account)); it.setString(4, agent); it.executeUpdate()
            }
        }
        owners.remove("${key(character)}@$world")
    }

    /** [agent] of [account] made [character]@[world]: it is that agent's. */
    fun own(account: String, agent: String, character: String, world: Int) = set(account, character, world, name(agent))

    /** [name]@[world] is no more (deleted): its owner goes with it. */
    fun forget(name: String, world: Int) = set("", name, world, null)

    /** [account]'s characters, each with its owner (null: the player's). */
    private fun owned(account: String): List<Pair<Characters.Char, String?>> = Characters.choices(account).map { it to owner(it.name, it.world) }

    /** [agent]'s characters on [account], as name@world. */
    fun agentCharacters(account: String, agent: String): List<String> = owned(account).filter { it.second == agent }.map { Characters.full(it.first) }

    /** The player's own characters (no agent's), as name@world. */
    fun playerCharacters(account: String): List<String> = owned(account).filter { it.second == null }.map { Characters.full(it.first) }

    /** [account]'s agents, each with its characters (name@world). */
    fun view(account: String): List<Map<String, Any?>> {
        val all = owned(account)
        return list(account).map { (agent, created) -> mapOf("name" to agent, "created" to created, "characters" to all.filter { it.second == agent }.map { Characters.full(it.first) }) }
    }

    /**
     * The AI Spectator's board grouped by agent: [board]'s rows (platform.live.Watch.board: the
     * characters an AI plays in this world) each with the agent that owns it (null: the player's own), `own` the
     * player's own characters on every world, and `team` each agent with its machine (where it runs now: AgentRuns) and
     * its characters. Off the game thread.
     */
    fun team(account: String, board: Map<String, Any?>): Map<String, Any?> {
        val agents = view(account)
        val world = Characters.worldName(Characters.here())
        val runs = AgentRuns.of(account)
        @Suppress("UNCHECKED_CAST")
        val rows = (board["agents"] as? List<Map<String, Any?>>).orEmpty().map { r ->
            r + ("agent" to agents.firstOrNull { "${r["name"]}@$world" in (it["characters"] as List<*>) }?.get("name"))
        }
        return board + ("agents" to rows) + ("own" to playerCharacters(account)) + ("team" to agents.map { a ->
            linkedMapOf("agent" to a["name"], "machine" to runs.firstOrNull { it.agent == a["name"] }?.machine, "characters" to a["characters"])
        })
    }

    // ---- the player's own game client: the Agents panel and the title screen ----

    /** Statuses, the most active first: an agent's is its most active character's. */
    private val RANK = listOf("running", "waiting", "paused", "stopping", "online", "offline")

    /**
     * [account]'s characters and agents on every world of its group, as the client's Agents panel and title screen show
     * them: `own` (the player's own characters), `agents` (each with its status, the world it plays on and its machine),
     * every character with its world, its status (running, waiting, paused, stopping: an AI plays it; online: the person
     * at a client; offline) and its action line (its run's newest line, else its goal). Read from the account group's
     * shared tables (the characters, the AI-driven marks, the members' online world, the agent runs and their lines),
     * which every world of the group writes, so each world answers the same for all of them; [local] adds what only this
     * world knows of its own characters (a co-pilot session's pause and newest line: name -> (state, line), Watch.board's).
     * Every character carries its total level; one in this world its overall rank now and when yesterday ended
     * (Hiscores), and, while it is here, [vitals]' hitpoints, Wilderness level and the skill it trains (Watch.vitals).
     * Off the game thread.
     */
    fun overview(account: String, local: Map<String, Pair<String, String?>> = emptyMap(), now: Long = System.currentTimeMillis(),
                 vitals: Map<String, Map<String, Any?>> = emptyMap()): Map<String, Any?> {
        val here = Characters.here()
        val rows = Characters.rows()
        fun worldName(id: Int) = rows.firstOrNull { it.id == id }?.name ?: "World $id"
        val runs = AgentRuns.of(account, now).filter { !it.copilot }.associateBy { it.character }
        val lines = AgentRuns.newest(account, runs.keys.toList())
        val chars = Characters.view(account, now).map { c ->
            val name = c["name"] as String
            val w = c["worldId"] as Int
            val id = AgentRuns.id(name, w)
            val run = runs[id]
            val mine = if (w == here) local[name] else null
            val status = when {
                run != null -> when (run.view(now)["state"]) { "paused" -> "paused"; "stopping" -> "stopping"; "waiting" -> "waiting"; else -> "running" }
                mine != null -> if (mine.first == "paused") "paused" else "running"
                c["driver"] == "ai" -> "running"
                c["online"] == true -> "online"
                else -> "offline"
            }
            val goal = run?.goal?.ifEmpty { null }
            val row = linkedMapOf("character" to c["character"], "name" to name, "world" to c["world"], "worldId" to w, "number" to c["number"],
                "worldName" to worldName(w), "status" to status, "line" to (lines[id] ?: mine?.second ?: goal), "goal" to goal, "agent" to owner(name, w),
                "total" to c["total"])
            if (w == here) {
                row["rank"] = platform.live.Hiscores.rank(name)
                row["rankYesterday"] = platform.live.Hiscores.rankYesterday(name)
                vitals[name]?.let { row.putAll(it) }
            }
            row
        }
        fun best(of: List<Map<String, Any?>>) = of.minByOrNull { RANK.indexOf(it["status"]) }
        val agents = list(account).map { (agent, _) ->
            val its = chars.filter { it["agent"] == agent }
            val top = best(its)?.takeIf { RANK.indexOf(it["status"]) < RANK.indexOf("online") }
            linkedMapOf("name" to agent, "status" to (top?.get("status") ?: "offline"), "machine" to runs.values.firstOrNull { it.agent == agent }?.machine,
                "world" to top?.get("world"), "worldId" to top?.get("worldId"), "number" to top?.get("number"), "worldName" to top?.get("worldName"),
                "characters" to its)
        }
        return linkedMapOf("account" to Characters.key(account),
            "here" to mapOf("id" to here, "number" to WorldGroups.number(rows, here), "name" to worldName(here)),
            "worlds" to Characters.worlds().map { mapOf("id" to it.id, "number" to WorldGroups.number(rows, it.id), "name" to it.name, "world" to Characters.worldKey(it)) },
            "own" to chars.filter { it["agent"] == null }, "agents" to agents)
    }

    /**
     * The player's own client (never a machine's token):
     * - GET /api/agents/mine?player= with the player's session key (X-Academy-Key: in the game), or POST /api/agents/mine
     *   {player, token} with the account's Remember-me token (the title screen, or while watching): [overview].
     * - /api/agents/mine/near, /bank, /quests and /idle, as [overview]: the Fleet view's feed (platform.live.Watch.near),
     *   its swarm bank ([bank]), its quest journal across characters ([quests]) and its idle bars ([idle]), of the
     *   account's characters in this world.
     * - /api/agents/mine/fleet, as those: the Command page's list and the account's saved groups; POST /api/agents/mine/order
     *   {characters, order, text, x, y} its orders to several, /groups {groups} its groups (platform.live.FleetOrders).
     * - POST /api/agents/mine/pause|resume|stop {player, character} (the Agents panel's buttons): with the token, or the
     *   session key and this login's secret, as Hand over. The run of the character is told at its next beat, on any
     *   world (AgentRuns); a stop ends what an AI does with a character of this world now.
     * A wrong token counts against the caller's address (Characters.guesses); a token of a name joined to another
     * account is told to sign in with that account, as the character list is.
     */
    fun mine(ex: HttpExchange) {
        val post = ex.requestMethod == "POST"
        val b = if (post) Http.body(ex) else emptyMap<Any, Any>()
        val player = Characters.key((b["player"] ?: Http.query(ex)["player"])?.toString() ?: "")
        val token = b["token"]?.toString().orEmpty()
        val address = platform.live.Access.address(ex)
        if (token.isNotEmpty() && Characters.guesses.blocked(address)) return Http.json(ex, mapOf("error" to "too many wrong attempts; wait a minute"), 429)
        val signed = player.isNotEmpty() && if (token.isNotEmpty()) LoginTokens.check(player, token) else platform.live.Access.player(ex, player)
        if (!signed) {
            if (token.isNotEmpty()) Characters.guesses.wrong(address)
            return Http.json(ex, mapOf("error" to if (token.isNotEmpty()) "log in again with your password" else "this player's session key is needed"), 401)
        }
        val account = Characters.owner(player)
        if (token.isNotEmpty() && account != player) return Http.json(ex, mapOf("error" to "$player is a character of the account $account: log in with $account", "account" to account), 409)
        val action = ex.requestURI.path.removePrefix("/api/agents/mine").trim('/')
        if (action.isEmpty()) {
            val names = Characters.names(account)
            val (local, vitals) = try {
                val (board, vitals) = platform.agent.Agents.onGame { platform.live.Watch.board(player, names) to platform.live.Watch.vitals(names) }.get(5, java.util.concurrent.TimeUnit.SECONDS)
                @Suppress("UNCHECKED_CAST")
                val rows = board["agents"] as List<Map<String, Any?>>
                rows.associate { it["name"] as String to ((it["state"] as? String ?: "running") to it["line"] as String?) } to vitals
            } catch (e: Exception) { emptyMap<String, Pair<String, String?>>() to emptyMap() }
            return Http.json(ex, overview(account, local, vitals = vitals))
        }
        if (action == "near") return try {
            Http.json(ex, mapOf("characters" to platform.agent.Agents.onGame { platform.live.Watch.near(Characters.names(account)) }.get(5, java.util.concurrent.TimeUnit.SECONDS)))
        } catch (e: Exception) { Http.json(ex, mapOf("error" to "the world is busy; ask again"), 503) }
        if (action == "bank") {
            val banks = try { banks(Characters.names(account)) } catch (e: Exception) { return Http.json(ex, mapOf("error" to "the world is busy; ask again"), 503) }
            // the guides as the hiscores read them: none where the exchange's database does not answer
            return Http.json(ex, bank(banks, try { core.game.ge.PriceIndex.allValues() } catch (e: Exception) { emptyMap() }))
        }
        if (action == "quests") {
            val journals = try { journals(Characters.names(account)) } catch (e: Exception) { return Http.json(ex, mapOf("error" to "the world is busy; ask again"), 503) }
            return Http.json(ex, quests(journals))
        }
        if (action == "idle") return try {
            Http.json(ex, mapOf("characters" to platform.agent.Agents.onGame { idle(Characters.names(account)) }.get(5, java.util.concurrent.TimeUnit.SECONDS)))
        } catch (e: Exception) { Http.json(ex, mapOf("error" to "the world is busy; ask again"), 503) }
        if (action == "fleet") return try {
            val names = Characters.names(account)
            Http.json(ex, mapOf("characters" to platform.agent.Agents.onGame { platform.live.FleetOrders.board(names) }.get(5, java.util.concurrent.TimeUnit.SECONDS),
                "groups" to platform.live.FleetOrders.groups(account)))
        } catch (e: Exception) { Http.json(ex, mapOf("error" to "the world is busy; ask again"), 503) }
        val cmd = when (action) { "pause" -> AgentRuns.Cmd.PAUSE; "resume" -> AgentRuns.Cmd.NONE; "stop" -> AgentRuns.Cmd.STOP; else -> null }
        if (cmd == null && action != "order" && action != "groups")
            return Http.json(ex, mapOf("error" to "POST /api/agents/mine/pause, /resume, /stop, /order or /groups; /api/agents/mine/near, /fleet, /bank, /quests, /idle"), 404)
        if (!post) return Http.json(ex, mapOf("error" to "POST"), 405)
        if (token.isEmpty() && !platform.live.Access.hasLogin(ex, player)) return Http.json(ex, mapOf("error" to "this login's secret is needed (${platform.live.Access.LOGIN_HEADER})"), 401)
        if (action == "order") return platform.live.FleetOrders.handleOrder(ex, account, b)
        if (action == "groups") return Http.json(ex, mapOf("groups" to platform.live.FleetOrders.keepGroups(account, b["groups"] as? List<*> ?: emptyList<Any>(), Characters.names(account))))
        val (n, w) = try { Characters.resolve(account, b["character"]?.toString()) } catch (e: Characters.Refused) { return Http.json(ex, mapOf("error" to e.message), 404) }
        val shown = "$n@${Characters.worldName(w)}"
        val ran = AgentRuns.command(account, AgentRuns.id(n, w), cmd!!)
        val here = w == Characters.here()
        val held = here && !ran && cmd != AgentRuns.Cmd.STOP && (platform.live.FleetOrders.order(account, listOf(n), action)["done"] as List<*>).isNotEmpty() // an AI with no run
        if (cmd == AgentRuns.Cmd.STOP && here) platform.agent.PlayerMcp.letGo(n, w)
        if (!ran && !held && !(cmd == AgentRuns.Cmd.STOP && here)) return Http.json(ex, mapOf("error" to "no agent of yours is running $shown now" +
            if (here) "" else ": an AI that is not an agent run is stopped from ${Characters.worldName(w)}"), 404)
        Http.json(ex, mapOf(when (cmd) { AgentRuns.Cmd.STOP -> "stopping"; AgentRuns.Cmd.PAUSE -> "paused"; AgentRuns.Cmd.NONE -> "resumed" } to shown))
    }

    /** One character's bank in this world: read [live] from the game, else from its save; [at]: where each item first
     *  sits in it, {tab, slot} by item id (the tabs 1-9, then the main tab, 10, as the game lays the bank out). */
    class Bank(val name: String, val live: Boolean, val items: List<Pair<Int, Int>>, val at: Map<Int, Pair<Int, Int>> = emptyMap())

    /** The tab of [slot] for the tabs' first slots [starts], as BankContainer.getTabByItemSlot reads them. */
    private fun tabOf(starts: IntArray, slot: Int): Int = starts.indices.lastOrNull { slot >= starts[it] } ?: 0

    /** Where each item first sits in a save's bank: its items' slots and its tabs' first slots (PlayerSaver). */
    private fun savedAt(save: java.io.File): Map<Int, Pair<Int, Int>> = try {
        val data = (org.json.simple.JSONValue.parse(save.readText()) as Map<*, *>)["core_data"] as Map<*, *>
        val starts = IntArray(core.game.container.impl.BankContainer.TAB_SIZE)
        (data["bankTabs"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.forEach { t ->
            val i = t["index"].toString().toInt()
            if (i in starts.indices) starts[i] = t["startSlot"].toString().toInt()
        }
        val out = LinkedHashMap<Int, Pair<Int, Int>>()
        (data["bank"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapNotNull { i ->
            i["slot"]?.toString()?.toIntOrNull()?.let { slot -> i["id"].toString().toInt() to slot }
        }.sortedBy { it.second }.forEach { (id, slot) -> out.putIfAbsent(id, tabOf(starts, slot) to slot) }
        out
    } catch (e: Exception) { emptyMap() }

    /**
     * The banks of [names] in this world: each online character's as the game holds it now, the others' from their saves
     * in [saves] (a character's save is its bank as it logged out, so neither is ever stale); a name with neither has no
     * bank here. A bank its player keeps off the hiscores (`/bankprivacy`) is still read: this view is the owner's own.
     */
    fun banks(names: List<String>, saves: java.io.File = java.io.File(core.ServerConstants.PLAYER_SAVE_PATH ?: "data/players")): List<Bank> {
        val live = platform.agent.Agents.onGame {
            names.distinct().mapNotNull { n -> core.game.world.repository.Repository.getPlayerByName(n)?.takeIf { it.isActive }?.let { p ->
                val slots = p.bank.toArray()
                val at = LinkedHashMap<Int, Pair<Int, Int>>()
                slots.forEachIndexed { slot, it -> if (it != null) at.putIfAbsent(it.id, p.bank.getTabByItemSlot(slot) to slot) }
                n to Bank(n, true, slots.filterNotNull().map { it.id to it.amount }, at)
            } }.toMap()
        }.get(5, java.util.concurrent.TimeUnit.SECONDS)
        return names.distinct().mapNotNull { n ->
            live[n] ?: java.io.File(saves, "$n.json").takeIf { it.isFile }?.let { f -> platform.live.Academy.saved(f)?.let { Bank(n, false, it.bank, savedAt(f)) } }
        }
    }

    /**
     * The swarm bank (GET|POST /api/agents/mine/bank, the client's Fleet view): [banks] as one, valued at the exchange's
     * guide prices [guides] as the hiscores value wealth (platform.market.Prices.worth). Every item with its total, worth
     * and holders (each character with its count and, where known, the item's tab and slot in its bank, in [banks]'
     * order), the most valuable first; each character's kinds and
     * worth; and in all the kinds, the worth and how many kinds the exchange does not price (`unpriced`: worth 0).
     */
    fun bank(banks: List<Bank>, guides: Map<Int, Int>): Map<String, Any?> {
        val world = Characters.worldName(Characters.here())
        val held = LinkedHashMap<Int, MutableList<Map<String, Any?>>>()
        val per = banks.map { b ->
            val stacks = b.items.filter { it.second > 0 }.groupBy({ it.first }, { it.second.toLong() }).mapValues { it.value.sum() }
            stacks.forEach { (id, n) -> held.getOrPut(id) { ArrayList() }.add(linkedMapOf("character" to "${b.name}@$world", "count" to n)
                .also { h -> b.at[id]?.let { (tab, slot) -> h["tab"] = tab; h["slot"] = slot } }) }
            Triple(b, stacks, stacks.entries.sumOf { (id, n) -> platform.market.Prices.worth(listOf(id to 1), guides) * n })
        }
        val items = held.map { (id, holders) ->
            val total = holders.sumOf { it["count"] as Long }
            linkedMapOf("id" to id, "name" to platform.live.Academy.itemName(id), "total" to total,
                "value" to platform.market.Prices.worth(listOf(id to 1), guides) * total, "holders" to holders)
        }.sortedWith(compareByDescending<Map<String, Any?>> { it["value"] as Long }.thenBy { it["name"] as String })
        return linkedMapOf("world" to world, "kinds" to items.size, "value" to items.sumOf { it["value"] as Long },
            "unpriced" to items.count { it["value"] == 0L },
            "characters" to per.map { (b, stacks, value) -> linkedMapOf("character" to "${b.name}@$world", "name" to b.name, "live" to b.live, "kinds" to stacks.size, "value" to value) },
            "items" to items)
    }

    /** One character's quest stages in this world, by quest: read [live] from the game, else from its save; [points]
     *  its quest points. */
    class Journal(val name: String, val live: Boolean, val points: Int, val stages: Map<content.data.Quests, Int>)

    /**
     * The quest journals of [names] in this world, as [banks] reads banks: each online character's stages as the game
     * holds them now, the others' from their saves (a save keys a quest by its index); a name with neither has none here.
     */
    fun journals(names: List<String>, saves: java.io.File = java.io.File(core.ServerConstants.PLAYER_SAVE_PATH ?: "data/players")): List<Journal> {
        val all = core.game.node.entity.player.link.quest.QuestRepository.getQuests()
        val live = platform.agent.Agents.onGame {
            names.distinct().mapNotNull { n -> core.game.world.repository.Repository.getPlayerByName(n)?.takeIf { it.isActive }?.let { p ->
                n to Journal(n, true, p.questRepository.points, all.keys.associateWith { p.questRepository.getStage(it) })
            } }.toMap()
        }.get(5, java.util.concurrent.TimeUnit.SECONDS)
        val byIndex = all.values.associateBy { it.index }
        return names.distinct().mapNotNull { n ->
            live[n] ?: java.io.File(saves, "$n.json").takeIf { it.isFile }?.let { f -> try {
                val q = (org.json.simple.JSONValue.parse(f.readText()) as Map<*, *>)["quests"] as? Map<*, *>
                val stages = (q?.get("questStages") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.mapNotNull { s ->
                    byIndex[s["questId"]?.toString()?.toIntOrNull()]?.let { it.quest to (s["questStage"]?.toString()?.toIntOrNull() ?: 0) }
                }.toMap()
                Journal(n, false, q?.get("points")?.toString()?.toIntOrNull() ?: 0, stages)
            } catch (e: Exception) { null } }
        }
    }

    /**
     * The quest journal across characters (GET|POST /api/agents/mine/quests, the client's Fleet view): the characters of
     * [journals] (each with its quest points, live or from its save), and every quest the world has with how many of
     * them finished it (stage 100 and up), how many are on it, and each one's stage in the characters' order; the most
     * finished first, then by name.
     */
    fun quests(journals: List<Journal>): Map<String, Any?> {
        val world = Characters.worldName(Characters.here())
        val list = core.game.node.entity.player.link.quest.QuestRepository.getQuests().keys.map { q ->
            val stages = journals.map { it.stages[q] ?: 0 }
            linkedMapOf("quest" to q.questName, "done" to stages.count { it >= 100 }, "started" to stages.count { it in 1..99 }, "stages" to stages)
        }.sortedWith(compareByDescending<Map<String, Any?>> { it["done"] as Int }.thenBy { it["quest"] as String })
        return linkedMapOf("world" to world,
            "characters" to journals.map { linkedMapOf("character" to "${it.name}@$world", "name" to it.name, "live" to it.live, "points" to it.points) },
            "quests" to list)
    }

    /**
     * The Fleet view's idle bars (GET|POST /api/agents/mine/idle): each of [names] an AI drives in this world (an agent
     * of the layer plays it: an operator's, a player's own AI, a co-pilot), with how it spent its ticks (platform.agent.Idle).
     * Game thread.
     */
    fun idle(names: List<String>, now: Long = System.currentTimeMillis()): List<Map<String, Any?>> {
        val world = Characters.worldName(Characters.here())
        return names.distinct().mapNotNull { n -> platform.agent.Agents.get(n)?.let { a ->
            linkedMapOf<String, Any?>("character" to "$n@$world", "name" to n) + a.idle.view(now, core.ServerConstants.TICK_MS)
        } }
    }

    /** The person hands their own [character] (name@world, or a name on one world) to [agent]: null, else why not. */
    fun give(account: String, character: String, agent: String): String? {
        val a = name(agent)
        if (!exists(account, a)) return "no agent named $a: ${list(account).joinToString { it.first }.ifEmpty { "this account has none yet" }}"
        val (n, w) = try { Characters.resolve(account, character) } catch (e: Characters.Refused) { return e.message }
        owner(n, w, 0)?.let { return if (it == a) "$n@${Characters.worldName(w)} is $a's already" else "$n@${Characters.worldName(w)} is agent $it's: take it back first" }
        set(account, n, w, a)
        return null
    }

    /** The person takes [character] back from its agent: null, else why not. */
    fun take(account: String, character: String): String? {
        val (n, w) = try { Characters.resolve(account, character) } catch (e: Characters.Refused) { return e.message }
        if (owner(n, w, 0) == null) return "$n@${Characters.worldName(w)} is yours already"
        set(account, n, w, null)
        platform.agent.PlayerMcp.letGo(n, w)
        return null
    }

    const val BY_HAND = "Only you, at your own client on a character of your own, can give or take a character."

    /**
     * `/agents` in the game client, by the person logged in with their password: the account's agents and their
     * characters; `/agents give <character> <agent>` hands one of theirs to an agent, `/agents take <character>` takes it
     * back. The database is asked off the game thread; the answer comes back as game messages.
     */
    fun command(p: core.game.node.entity.player.Player, words: List<String>) {
        val account = p.username
        val changes = words.firstOrNull()?.lowercase() in setOf("give", "take")
        // only the person at their own client gives or takes: never an AI playing this character (an agent's login, a
        // co-pilot at the controls), nor from a character an agent owns
        if (changes && platform.agent.Copilot.driven(p.details)) { p.sendMessage(BY_HAND); return }
        Thread({
            val lines = try {
                val owner = Characters.owner(account)
                if (changes && owner(account, Characters.here()) != null) listOf(BY_HAND) else when (words.firstOrNull()?.lowercase()) {
                    "give" -> if (words.size < 3) listOf("Type /agents give, the character (name@world) and the agent's name.")
                        else listOf(give(owner, words[1], words[2]) ?: "${words[1]} is agent ${name(words[2])}'s now; /agents take ${words[1]} returns it.")
                    "take" -> if (words.size < 2) listOf("Type /agents take and the character (name@world).")
                        else listOf(take(owner, words[1]) ?: "${words[1]} is yours again.")
                    else -> view(owner).let { all ->
                        if (all.isEmpty()) listOf("No agents yet: a machine signed in to run agents (the agent CLI) registers them.")
                        else all.map { a -> "Agent ${a["name"]}: ${(a["characters"] as List<*>).joinToString().ifEmpty { "no characters yet" }}" } +
                            "/agents give <character> <agent> hands one of yours over; /agents take <character> takes it back."
                    }
                }
            } catch (e: Exception) { listOf("Agents are not answering; try again shortly.") }
            platform.agent.Agents.onGame { lines.forEach { p.sendMessage(it) } }
        }, "agents-command").apply { isDaemon = true }.start()
    }

    /**
     * The routes for a manager token (a machine signed in to run agents), `Authorization: Bearer rsmcp_...`:
     * - GET /api/agents: {account, agents: [{name, created, characters: [name@world]}]}.
     * - POST /api/agents {name}: registers the agent (one there already is fine): 201 {agent, agents}.
     * - POST /api/agents/token {name}: a token for that agent's run: {access_token, token_type, agent, mcp}; the
     *   agent's oldest past McpTokens.PER_AGENT ends. It plays only that agent's characters; revoking the manager ends it.
     * - The hub (AgentRuns): GET /api/agents also lists `runs` (what each agent plays now, on which
     *   machine) and `copilot` (the machines serving co-pilot requests); POST /api/agents/say|stop|pause|resume
     *   {character} reach a run from any machine of the account; GET /api/agents/lines its stream; POST /api/agents/beat
     *   is the run's own (its agent's token).
     */
    fun handle(ex: HttpExchange) {
        val bearer = ex.requestHeaders.getFirst("Authorization")?.trim()?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim() ?: ""
        val account = McpTokens.account(bearer)
        val grant = if (account == null) null else McpTokens.grant(bearer)
        val path = ex.requestURI.path
        // the player's own client, by its session or its Remember-me token: no machine's token
        if (path == "/api/agents/mine" || path.startsWith("/api/agents/mine/")) return mine(ex)
        // a run's beat comes with its agent's token (a machine's for its co-pilot): AgentRuns, the hub
        if (path == "/api/agents/beat" && ex.requestMethod == "POST" && account != null && grant!!.kind != McpTokens.Grant.PLAYER) return AgentRuns.beat(ex, account, grant, bearer)
        if (account == null || grant!!.kind != McpTokens.Grant.MANAGER) {
            ex.responseHeaders.add("WWW-Authenticate", "Bearer realm=\"agents\", scope=\"${OAuth.AGENTS}\"")
            return Http.json(ex, mapOf("error" to "a manager token: sign this machine in with scope=${OAuth.AGENTS} (the device grant)"), 401)
        }
        // what any machine of the account may do with any run, wherever it runs (AgentRuns)
        when {
            path == "/api/agents/say" && ex.requestMethod == "POST" -> return AgentRuns.say(ex, account)
            path == "/api/agents/stop" && ex.requestMethod == "POST" -> return AgentRuns.command(ex, account, AgentRuns.Cmd.STOP, bearer)
            path == "/api/agents/pause" && ex.requestMethod == "POST" -> return AgentRuns.command(ex, account, AgentRuns.Cmd.PAUSE, bearer)
            path == "/api/agents/resume" && ex.requestMethod == "POST" -> return AgentRuns.command(ex, account, AgentRuns.Cmd.NONE, bearer)
            path == "/api/agents/lines" && ex.requestMethod == "GET" -> return AgentRuns.lines(ex, account)
        }
        val body = if (ex.requestMethod == "POST") Http.body(ex) else emptyMap<Any, Any>()
        when {
            path == "/api/agents" && ex.requestMethod == "GET" -> {
                val now = System.currentTimeMillis()
                val runs = AgentRuns.of(account, now)
                Http.json(ex, mapOf("account" to account, "agents" to view(account), "own" to playerCharacters(account),
                    "runs" to runs.filter { !it.copilot }.map { it.view(now) }, "copilot" to runs.filter { it.copilot }.map { it.view(now) },
                    "machine" to AgentRuns.machine(McpTokens.labelOf(McpTokens.hash(bearer)))))
            }
            path == "/api/agents" && ex.requestMethod == "POST" -> register(account, body["name"]?.toString() ?: "")
                ?.let { Http.json(ex, mapOf("error" to it), 400) } ?: Http.json(ex, mapOf("agent" to name(body["name"].toString()), "agents" to view(account)), 201)
            path == "/api/agents/token" && ex.requestMethod == "POST" -> {
                val agent = name(body["name"]?.toString() ?: "")
                if (!exists(account, agent)) return Http.json(ex, mapOf("error" to "no agent named $agent: register it first (POST /api/agents)"), 404)
                val token = McpTokens.issue(account, "agent $agent", grant = McpTokens.Grant(McpTokens.Grant.AGENT, agent, McpTokens.hash(bearer)))
                    ?: return Http.json(ex, mapOf("error" to "this world keeps no tokens"), 503)
                Http.json(ex, mapOf("access_token" to token, "token_type" to "Bearer", "agent" to agent, "mcp" to OAuth.origin(ex) + "/mcp"))
            }
            else -> Http.json(ex, mapOf("error" to "GET or POST /api/agents; POST /api/agents/token, /say, /stop, /pause, /resume, /beat; GET /api/agents/lines"), 404)
        }
    }
}
