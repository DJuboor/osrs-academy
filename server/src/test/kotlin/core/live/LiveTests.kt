package core.live

import TestUtils
import content.minigame.duel.DuelRule
import content.minigame.duel.DuelSession
import content.minigame.duel.StakeContainer
import core.game.container.impl.EquipmentContainer
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Mcp
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.HttpURLConnection
import java.net.URL

import platform.live.Access
import platform.live.Actor
import platform.live.Feed
import platform.live.Fights
import platform.live.Games
import platform.live.Http
import platform.live.Academy
import platform.live.Lines
import platform.live.Live
import platform.live.Moments
import platform.live.TickTimes
import platform.live.Views
class LiveTests {
    companion object {
        init { TestUtils.preTestSetup() }
        /** The layer's HTTP with every route, on a free port (the layer's own start then finds the server running). */
        val served: Unit by lazy { Live.register(); Mcp.start(0); platform.agent.AgentLayer().startup() }
    }

    /** /api/world's `actors`: who is playing, by kind (the website's breakdown). Humans are people, each once however
     *  many of their characters are at a client or played by their AI; AI, RL agents and game bots are characters. */
    @Test
    fun theWorldCountsWhoIsPlayingByKind() {
        val mocks = listOf("count person", "count alt", "count own ai", "count resident", "count bot", "count rl", "anchor_bot", "anchor_model", "rl_gf1")
            .map { TestUtils.getMockPlayer(it, isBot = it == "count bot") }
        val (person, alt, ownAi) = mocks
        val bot = mocks[4]; val rl = mocks[5]
        val agents = listOf("anchor_bot", "anchor_model", "rl_gf1")
        try {
            for (p in listOf(person, alt, ownAi)) p.setAttribute("characters:account", "count_person")
            for (p in mocks.drop(2)) if (p !== bot) p.details.session = platform.agent.AgentSession(p.username) // the agent layer's
            for (a in agents) Agents.online[a] = Agent(a).also { it.byWorld = true }
            rl.setAttribute(platform.rl.Duel.ARENA, true)
            // a person with two clients and their own AI is one human; the AIs are their own AI and a resident; the RL
            // agents are the arena's fighter, the Ladder's model anchor and a Group Finder member; the game bots are a
            // scripted bot and the Ladder's scripted anchor
            assertEquals(mapOf("humans" to 1, "ai" to 2, "rl" to 3, "bots" to 2), Actor.counts(mocks + null, watchers = emptyList()))
            assertEquals(listOf("humans", "humans", "ai", "ai", "bots", "rl", "bots", "rl", "rl"), mocks.map(Actor::kind))
        } finally {
            agents.forEach { Agents.online.remove(it) }
            mocks.forEach { it.close() }
        }
    }

    @Test
    fun aPostedScorecardKeepsItsKnownPartsAsWholeNumbersInRange() {
        val s = Live.score(mapOf("score" to 42.6, "gear" to 140, "alts" to null, "wealth" to -3, "junk" to "x"))
        assertEquals(mapOf("score" to 42, "gear" to 100, "wealth" to 0, "alts" to null, "ge" to null, "deaths" to null), s)
    }

    @Test
    fun coinsPickedUpAreLedgeredAsTakenBesideTheDroppedOnes() {
        val p = TestUtils.getMockPlayer("coinpicker")
        platform.live.Progress.tookCoins(p, 1200)
        platform.live.Progress.tookCoins(p, 300)
        assertEquals(1500L, platform.live.Progress.ledger(p)["took:floor_coins"])
    }

    @Test
    fun anAltsOwnerIsTheFirstWordOfItsName() {
        assertEquals("thorn", Academy.owner("thorn pker1"))
        assertEquals("bxyz", Academy.owner("bxyz_cutter12"), "the engine keeps the space as an underscore")
        assertEquals(null, Academy.owner("thorn"))
        assertEquals(null, Academy.owner("big bob"), "a two-word name without a role number is a person, not an alt")
    }

    @Test
    fun aDuelBeingSetUpIsPendingWithItsRulesAndStake() {
        val a = TestUtils.getMockPlayer("dueler")
        val b = TestUtils.getMockPlayer("duelee")
        val s = DuelSession(a, b, true)
        s.rules[DuelRule.NO_FOOD.ordinal] = DuelRule.NO_FOOD
        s.playerContainer = StakeContainer(a, s)
        s.targetContainer = StakeContainer(b, s)
        s.playerContainer.add(Item(995, 5000))
        a.addExtension(DuelSession::class.java, s)
        b.addExtension(DuelSession::class.java, s)
        Fights.tick(listOf(a, b))
        @Suppress("UNCHECKED_CAST") val pending = Fights.view(1)["pending"] as List<Map<String, Any?>>
        val d = pending.single { it["a"] == "dueler" }
        assertEquals("setup", d["state"])
        assertEquals("duelee", d["b"])
        assertEquals(listOf("no food"), d["rules"])
        assertEquals(5000L * Academy.value(995), d["stake"])
    }

    @Test
    fun anObserverSpeaksInTheBotsChannel() {
        val line = Live.observerSays("  Alice ", "anyone at the GE?")!!
        assertEquals("bots", line["kind"])
        assertEquals("Alice", line["who"])
        assertEquals(true, line["observer"])
        assertEquals(line, Lines.since((line["id"] as Long) - 1).last())
        assertEquals(null, Live.observerSays("Alice", "   "), "an empty line says nothing")
    }

    @Test
    fun lookSendsKitsAndWornItemIds() {
        val p = TestUtils.getMockPlayer("looker")
        p.equipment.replace(Item(1333), EquipmentContainer.SLOT_WEAPON)
        p.appearance.sync()
        val look = Feed.look(p)
        @Suppress("UNCHECKED_CAST") val parts = look["parts"] as List<Int>
        assertEquals(12, parts.size)
        assertEquals(0x8000 + 1333, parts[3], "the weapon slot carries the item id, not the equip index")
        assertTrue(parts[4] in 256 until 0x8000, "an unworn torso is a kit")
        assertEquals(5, (look["colors"] as List<*>).size)
    }

    @Test
    fun feedCarriesASpotEffectsHeightAndDelay() {
        val p = TestUtils.getMockPlayer("caster")
        p.graphics(Graphics(85, 96, 10))
        val e = Feed.player(p)
        assertEquals(85, e["gfx"])
        assertEquals(96, e["gfxH"])
        assertEquals(10, e["gfxD"])
    }

    @Test
    fun feedCarriesThisTicksAnimation() {
        val p = TestUtils.getMockPlayer("animator")
        p.animate(Animation(808))
        val e = Feed.player(p)
        assertEquals(808, e["anim"])
        assertEquals("animator", e["n"])
    }

    @Test
    fun feedCarriesTheOverheadPrayerWhileItIsOn() {
        val p = TestUtils.getMockPlayer("prayerful")
        p.skills.setStaticLevel(core.game.node.entity.skill.Skills.PRAYER, 43); p.skills.rechargePrayerPoints()
        val missiles = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES
        assertFalse(Feed.player(p).containsKey("head"), "no icon without a prayer")
        assertTrue(p.prayer.toggle(missiles))
        assertEquals(1, Feed.player(p)["head"], "Protect from Missiles is the head icons' second")
        assertEquals(1, Feed.frame(p)["head"], "a replay's frame keeps it")
        p.prayer.toggle(missiles)
        assertFalse(Feed.player(p).containsKey("head"), "gone with the prayer")
    }

    @Test
    fun feedSendsALookOnlyWhenItChangedOrOnAFullTick() {
        val p = TestUtils.getMockPlayer("dresser")
        assertTrue(Feed.player(p, full = true).containsKey("look"), "a full tick carries every look")
        assertFalse(Feed.player(p, full = false).containsKey("look"), "an unchanged look is left out")
        p.equipment.replace(core.game.node.item.Item(org.rs09.consts.Items.BRONZE_SWORD_1277), 3)
        assertTrue(Feed.player(p, full = false).containsKey("look"), "a changed look is sent")
    }

    @Test
    fun panelCarriesQuestStatesForTheQuestTab() {
        val p = TestUtils.getMockPlayer("quester")
        val d = Views.panel(p)
        assertEquals(0, d["questPoints"])
        assertEquals(0, (d["quests"] as Map<*, *>)["Cook's Assistant"], "a quest not started")
    }

    @Test
    fun bankListsTabsBeforeTheMainTab() {
        val p = TestUtils.getMockPlayer("banker")
        p.bank.add(Item(995, 1000))
        p.bank.add(Item(379, 5))
        val view = Views.bank(p)
        @Suppress("UNCHECKED_CAST") val items = view["items"] as List<Map<String, Any?>>
        assertEquals(listOf(995, 379), items.map { it["id"] })
        assertEquals("Food", items[1]["group"])
        assertEquals(8, (view["tabSizes"] as List<*>).size)
    }

    @Test
    fun servesThePageCacheAndApi() {
        // the orb's files as the image has them where one was published (its own page is research/orb's): here two stand-ins
        val orb = java.nio.file.Files.createTempDirectory("orb").toFile()
        java.io.File(orb, "web").mkdirs()
        java.io.File(orb, "web/index.html").writeText("<html><body>the orb</body></html>")
        java.io.File(orb, "web/live.js").writeText("// the page's script\n".repeat(80))
        Live.orb = orb
        Live.register()
        Mcp.start(0) // a free port: other sessions' gates and worlds run on this machine too
        val port = Mcp.port!!
        fun get(path: String): Pair<Int, String> {
            val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
            val code = c.responseCode
            assertEquals("same-origin", c.getHeaderField("Cross-Origin-Opener-Policy"), path)
            return code to (if (code < 400) c.inputStream.bufferedReader().readText() else "")
        }
        val (pageCode, page) = get("/live")
        assertEquals(200, pageCode)
        assertTrue(page.contains("<html"), "the page's index")
        val caches = JSONValue.parse(get("/caches/caches.json").second) as List<*>
        assertEquals("rs2-530_2009scape", (caches[0] as Map<*, *>)["name"])
        assertTrue((JSONValue.parse(get("/caches/rs2-530_2009scape/keys.json").second) as Map<*, *>).isNotEmpty(), "the map keys from xteas.json")
        assertEquals(200, get("/sprite/item/995.png").first)
        assertTrue((JSONValue.parse(get("/api/chat").second) as Map<*, *>).containsKey("lines"))
        assertEquals(400, code("/sprite/../../pom.xml"), "a path that climbs is refused before any route")
        // the tick-time readout: the last minute's mean and worst tick, and the bot count
        TickTimes.reset(); TickTimes.record(10); TickTimes.record(30)
        val world = JSONValue.parse(get("/api/world").second) as Map<*, *>
        assertEquals(20.0, (world["tickMeanMs"] as Number).toDouble())
        assertEquals(30L, (world["tickWorstMs"] as Number).toLong())
        assertTrue(world.containsKey("bots") && world.containsKey("players") && world["actors"] is Map<*, *>)
        // a browser that takes gzip gets it, for the page's files and its JSON alike, with the same content
        for (path in listOf("/live/live.js", "/api/chat")) {
            val c = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
            c.setRequestProperty("Accept-Encoding", "gzip")
            assertEquals("gzip", c.getHeaderField("Content-Encoding"), path)
            assertEquals(get(path).second, java.util.zip.GZIPInputStream(c.inputStream).bufferedReader().readText(), path)
        }
        // a server image built without the orb has no /live, and the rest still answers
        Live.orb = java.io.File(orb, "none")
        assertEquals(404, code("/live"))
        assertEquals(200, code("/api/chat"))
    }

    private fun code(path: String, vararg headers: Pair<String, String>, post: String? = null): Int {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        headers.forEach { c.setRequestProperty(it.first, it.second) }
        if (post != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(post.toByteArray()) } }
        return c.responseCode
    }

    /** Runs [block] against a world whose token file is [file] and whose config opens the port or not; work the
     *  routes hand the game thread is run meanwhile, as the tick would. */
    private fun withAccess(file: java.io.File, open: Boolean, block: () -> Unit) {
        served
        val (wasFile, wasOpen) = Access.file to Access.open
        val done = java.util.concurrent.atomic.AtomicBoolean()
        val ticks = Thread { while (!done.get()) { platform.agent.Agents.tick(); Thread.sleep(10) } }.apply { isDaemon = true; start() }
        Access.file = { file }; Access.open = { open }
        try { block() } finally { Access.file = wasFile; Access.open = wasOpen; done.set(true); ticks.join(); file.delete() }
    }

    /** A request as written by hand: its Host and headers as given (HttpURLConnection keeps Host to itself); the status. */
    private fun raw(method: String, path: String, host: String, headers: Map<String, String> = emptyMap(), body: String = ""): Int =
        java.net.Socket("127.0.0.1", Mcp.port!!).use { s ->
            val head = "$method $path HTTP/1.1\r\nHost: $host\r\nConnection: close\r\nContent-Length: ${body.toByteArray().size}\r\n" +
                headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "\r\n"
            s.getOutputStream().write((head + body).toByteArray())
            s.getInputStream().bufferedReader().readLine().split(' ')[1].toInt()
        }

    /** Another site's page gets nowhere: on an open world a name this world is not (DNS rebinding) is refused; a write
     *  from another origin is refused without a bearer token; /mcp takes JSON only. */
    @Test
    fun anotherSitesPageIsRefused() {
        val file = java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        val here = "127.0.0.1:${Mcp.port}"
        val list = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
        val json = mapOf("Content-Type" to "application/json")
        withAccess(file, open = true) {
            assertEquals(421, raw("GET", "/api/world", "rebound.example"), "a name pointed here")
            for (host in listOf(here, "localhost:${Mcp.port}", "academy-dev-server-1:7797", "[::1]:${Mcp.port}")) assertEquals(200, raw("GET", "/api/world", host), host)
            assertEquals(200, raw("POST", "/mcp", here, json, list))
            assertEquals(403, raw("POST", "/mcp", here, json + ("Origin" to "http://localhost:9999"), list), "a page on another port")
            assertEquals(403, raw("POST", "/mcp", here, json + ("Origin" to "null"), list))
            assertEquals(200, raw("POST", "/mcp", here, json + ("Origin" to "http://$here"), list), "the world's own page")
            assertEquals(415, raw("POST", "/mcp", here, mapOf("Content-Type" to "text/plain"), list), "a form or plain text")
        }
        // withAccess deletes its token file: the enforced world has one of its own
        withAccess(java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }, open = false) {
            assertEquals(200, raw("GET", "/api/world", "play.example.org"), "where every route takes a credential, any name")
            val token = mapOf("Content-Type" to "application/json", Access.TOKEN_HEADER to "s3cret")
            assertEquals(403, raw("POST", "/mcp", "play.example.org", token + ("Origin" to "https://evil.example"), list))
            assertEquals(200, raw("POST", "/mcp", "play.example.org", token + ("Origin" to "https://play.example.org"), list))
            assertEquals(200, raw("POST", "/mcp", "play.example.org", token + ("Origin" to "https://example.org"), list), "the website beside it")
        }
    }

    /** Every route is public, a player's own or the operator's (rule M1): each class refuses a request without
     *  its credential and answers one with it. */
    @Test
    fun everyRouteClassRefusesWithoutItsCredentialAndAnswersWithIt() {
        val file = java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        val key = Access.issue(TestUtils.getMockPlayer("keyholder"))
        val token = Access.TOKEN_HEADER to "s3cret"
        withAccess(file, open = false) {
            // public: the cache list, the world's settings, the place search, and the one MCP call the wiki makes
            for (path in listOf("/caches/caches.json", "/api/world", "/api/access", "/api/places?q=bank", "/api/world/preset", "/health", "/api/hiscores/table?skill=attack", "/mcp/tools"))
                assertEquals(200, code(path), path)
            assertEquals(400, code("/api/hiscores/table?skill=nonsense"))
            // the website's live map, five minutes behind: everyone's place, and one character's panels (none here)
            assertEquals(200, code("/api/map/players"))
            assertEquals(404, code("/api/map/player?name=nobody"))
            // the website's signup has a token of its own: the operator's does not open it
            assertEquals(403, code("/api/signup", token, post = """{"name":"x","password":"hunter22"}"""))
            assertEquals(200, code("/mcp", post = """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"world_info"}}"""))

            // the operator's: the token, in the header or the page's cookie
            for (path in listOf("/api/live", "/api/chat", "/api/playerpositions", "/api/positions", "/api/characters", "/api/fights", "/api/moments", "/api/milestones", "/mcp")) {
                assertEquals(401, code(path), path)
                assertEquals(401, code(path, Access.TOKEN_HEADER to "guess"), path)
                assertEquals(401, code(path, Access.KEY_HEADER to key), "$path with a player's key")
                assertTrue(code(path, token) != 401, "$path with the token")
            }
            assertEquals(200, code("/api/chat", "Cookie" to "theme=dark; ${Access.TOKEN_COOKIE}=s3cret"))
            for (write in listOf("/api/chat", "/api/moments/hide", "/api/live/agent"))
                assertEquals(401, code(write, post = """{"id":"x","name":"x","text":"hello"}"""), "POST $write")
            // a daemon's next steps reach the tile as posted, the first three
            val steps = """["a (Construction level 38/40)","b","c","d"]"""
            assertEquals(200, code("/api/live/agent", token, post = """{"name":"Plan Ner","plan":$steps}"""))
            assertEquals(listOf("a (Construction level 38/40)", "b", "c"), Live.plans["plan_ner"])
            val list = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
            assertEquals(401, code("/mcp", post = list))
            assertEquals(200, code("/mcp", token, post = list))

            // a player's own: that player's session key (or the operator's token), never another player's key
            for (path in listOf("/api/player/panel?name=", "/api/player/bank?name=", "/api/copilot/spectate?player=", "/api/quest-helper?player=")) {
                assertEquals(401, code(path + "keyholder"), path)
                assertEquals(401, code(path + "keyholder", Access.KEY_HEADER to "0000000000000000"), path)
                assertEquals(401, code(path + "someone_else", Access.KEY_HEADER to key), "$path for someone else")
                assertEquals(200, code(path + "Keyholder", Access.KEY_HEADER to key), path)
                assertEquals(200, code(path + "keyholder", token), "$path as the operator")
            }
            // the co-pilot panel (its signed-in AIs): the key travels in the clear, so this login's secret comes with it
            TestUtils.getMockPlayer("panelholder").use { p ->
                val secret = "0123456789abcdef0123456789abcdef"
                p.session.loginSecret = secret
                val own = Access.issue(p)
                assertEquals(401, code("/api/copilot/panel?player=panelholder", Access.KEY_HEADER to own), "the key alone")
                assertEquals(401, code("/api/copilot/panel?player=panelholder", Access.KEY_HEADER to own, Access.LOGIN_HEADER to "f".repeat(32)))
                assertEquals(200, code("/api/copilot/panel?player=panelholder", Access.KEY_HEADER to own, Access.LOGIN_HEADER to secret))
                assertEquals(200, code("/api/copilot/panel?player=panelholder", token), "as the operator")
            }
        }
    }

    /** A refused request re-sends the player's key once in a while, not once a request (each was game-thread work). */
    @Test
    fun aRefusedRequestResendsThePlayersKeyAtMostOnceInAWhile() {
        assertTrue(Access.resend("victim", "k1", 1_000))
        assertFalse(Access.resend("victim", "k1", 2_000), "a flood within the window queues nothing more")
        assertTrue(Access.resend("victim", "k2", 2_000), "a new login's key goes at once")
        assertTrue(Access.resend("victim", "k1", 1_000 + Access.RESEND_MS))
    }

    /** The map's place search runs on 64 characters and 8 words at most, however long the query sent. */
    @Test
    fun thePlaceSearchRunsOnAShortQueryWhateverIsSent() {
        assertEquals("lumbridge castle", Live.placeQuery("  lumbridge castle "))
        val flood = Live.placeQuery("abc ".repeat(100_000))
        assertTrue(flood.length <= 64 && flood.split(' ').size <= 8, flood)
        served
        val t = System.nanoTime()
        assertEquals(200, code("/api/places?q=" + "bank+".repeat(500)))
        assertTrue(System.nanoTime() - t < 5_000_000_000L, "a long query is answered as a short one")
    }

    /** The proxy allows a path by its cleaned form and the JDK's server routes by the raw one, so `..`, `.`, `//`
     *  and their escapes are refused before any route sees them: no spelling reaches a route the proxy keeps back. */
    @Test
    fun aPathThatClimbsOrDoublesIsRefusedWhateverItsSpelling() {
        val file = java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        withAccess(file, open = false) {
            for (path in listOf("/metrics/../api/world", "/api/world/staff/../../world", "/metrics/%2e%2e/api/world", "/metrics/%2E%2e/api/world",
                    "/api/world/staff%2f..%2f..%2fworld", "/api/world/staff/./x", "/metrics//api/world", "/health/..", "/mcp/.."))
                assertEquals(400, code(path), path)
            assertEquals(400, code("/api/world/staff/../../world", post = """{"username":"x","password":"y"}"""))
            assertEquals(200, code("/api/world"))
            assertTrue(Mcp.plain("/live/renderer/static/main.js") && Mcp.plain("/sprite/map/0_50_50.png") && Mcp.plain("/caches/a..b"))
        }
    }

    /** The renderer's sprite export posts each file to /academy/sprites: the operator's, on a fixtures world, under its sprites. */
    @Test
    fun theSpriteExportWritesUnderTheSpritesOnAFixturesWorldForTheOperatorOnly() {
        val file = java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        val token = Access.TOKEN_HEADER to "s3cret"
        val written = java.io.File("data/academy/sprites/ui/export-test.png")
        val conf = core.game.system.config.ServerConfigParser.tomlData
        withAccess(file, open = false) {
            try {
                assertEquals(401, code("/academy/sprites?path=ui/export-test.png", post = "png"))
                assertEquals(403, code("/academy/sprites?path=ui/export-test.png", token, post = "png"), "a world without fixtures")
                core.game.system.config.ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
                assertEquals(200, code("/academy/sprites?path=ui/export-test.png", token, post = "png"))
                assertEquals("png", written.readText())
                assertEquals(400, code("/academy/sprites?path=ui/../../export-test.png", token, post = "png"))
                assertEquals(400, code("/academy/sprites?path=other/x.png", token, post = "png"))
            } finally { core.game.system.config.ServerConfigParser.tomlData = conf; written.delete() }
        }
    }

    /** What a client, agent or browser that uses the old names sends is still taken: the X-Lab-* headers, the lab_token
     *  cookie and the sprite export's /lab/sprites; a wrong value under the old name is refused as under the new. */
    @Test
    fun theNamesFromBeforeTheRenameAreStillTaken() {
        val file = java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        val key = Access.issue(TestUtils.getMockPlayer("oldclient"))
        val written = java.io.File("data/academy/sprites/ui/export-old.png")
        val conf = core.game.system.config.ServerConfigParser.tomlData
        withAccess(file, open = false) {
            try {
                assertEquals(200, code("/api/chat", "X-Lab-Token" to "s3cret"))
                assertEquals(401, code("/api/chat", "X-Lab-Token" to "guess"))
                assertEquals(200, code("/api/chat", "Cookie" to "lab_token=s3cret"))
                assertEquals(200, code("/api/player/panel?name=oldclient", "X-Lab-Key" to key))
                assertEquals(401, code("/api/player/panel?name=oldclient", "X-Lab-Key" to "0000000000000000"))
                core.game.system.config.ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
                assertEquals(200, code("/lab/sprites?path=ui/export-old.png", "X-Lab-Token" to "s3cret", post = "png"))
                assertEquals("png", written.readText())
            } finally { core.game.system.config.ServerConfigParser.tomlData = conf; written.delete() }
        }
    }

    /** A world with no token file makes one at its first request and enforces it: nothing answers a
     *  stranger because nobody set the world up. */
    @Test
    fun aWorldWithNoTokenMakesOneAndEnforcesIt() {
        val file = java.io.File(System.getProperty("java.io.tmpdir"), "operator-${System.nanoTime()}/operator.token")
        withAccess(file, open = false) {
            assertTrue(Access.enforced)
            val made = file.readText().trim()
            assertTrue(Regex("[0-9a-f]{48}").matches(made), "a long random token in the file")
            assertEquals(401, code("/api/chat"))
            assertEquals(200, code("/api/chat", Access.TOKEN_HEADER to made))
            assertEquals(made, Access.token(), "the file is made once")
        }
        file.parentFile.delete()
    }

    /** The one way to run open: agent_http_open in the world's config. Then nothing is asked for and no token is made. */
    @Test
    fun aWorldItsConfigOpensAsksForNothing() {
        val file = java.io.File(System.getProperty("java.io.tmpdir"), "operator-open-${System.nanoTime()}.token")
        withAccess(file, open = true) {
            assertTrue(!Access.enforced && !file.exists())
            assertEquals(200, code("/api/chat"))
            assertEquals(200, code("/mcp", post = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""))
            assertEquals(200, code("/api/player/panel?name=nobody"))
        }
    }

    /** A served file is inside its root by path element: a sibling whose name starts the same is not. */
    @Test
    fun aFileOutsideItsRootIsNotServed() {
        val dir = java.nio.file.Files.createTempDirectory("served").toFile()
        val root = java.io.File(dir, "web").apply { mkdirs() }
        java.io.File(root, "index.html").writeText("in")
        java.io.File(dir, "web-old").apply { mkdirs() }.resolve("secret.txt").writeText("out")
        assertEquals("in", Http.under(root, "/index.html")?.readText())
        assertEquals(null, Http.under(root, "../web-old/secret.txt"))
        assertEquals(null, Http.under(root, "../../etc/hosts"))
        dir.deleteRecursively()
    }

    @Test
    fun gridShowsTheBestOwnedGearWithItsTier() {
        val p = TestUtils.getMockPlayer("gearer")
        p.equipment.replace(Item(1323), EquipmentContainer.SLOT_WEAPON) // iron scimitar, worn
        p.bank.add(Item(1333)) // rune scimitar, banked: the better one owned
        val c = Academy.live(p)
        val weapon = Academy.gear(c).first { it["slot"] == "weapon" }
        assertEquals(1333, weapon["id"])
        assertEquals("rune", weapon["tier"])
        assertEquals(false, weapon["worn"])
        assertEquals(138, Academy.combat(Academy.Char("max", false, IntArray(24) { 99 }, DoubleArray(24), emptyList(), emptyList(), emptyList(), 516, 0, 0, 0, 0)))
    }

    /** The feed's near search (run once in a while, not every tick) reaches at least the 32 tiles it always did, on the watcher's floor. */
    @Test
    fun theFeedsNearSearchCoversThirtyTwoTilesOnTheSameFloor() {
        val at = core.game.world.map.Location.create(3200, 3200, 0)
        fun who(name: String, dx: Int, z: Int = 0) = TestUtils.getMockPlayer(name).also { it.location = at.transform(dx, 0, z) }
        val cells = Feed.cells(listOf(who("nearwatch", 0)))
        assertTrue(Feed.near(cells, who("near32", 32)) && Feed.near(cells, who("nearback", -32)))
        assertTrue(!Feed.near(cells, who("near100", 100)) && !Feed.near(cells, who("nearup", 0, 1)))
    }

    /** However many requests ask, the hiscores' snapshot of everyone is built at most once in its interval. */
    @Test
    fun aFullFeedDropsBotsBeforePeople() {
        val bots = List(2) { core.game.bots.AIPlayer(core.game.world.map.Location.create(3222, 3218, 0)) }
        try {
            TestUtils.getMockPlayer("feedperson").use { person ->
                assertEquals(listOf(person, bots[0]), Feed.capped(listOf(bots[0], bots[1], person), 2))
                assertEquals(listOf(bots[0], person), Feed.capped(listOf(bots[0], person), 2), "under the cap nothing moves")
            }
        } finally { bots.forEach { core.game.bots.AIPlayer.deregister(it.uid) } }
    }

    @Test
    fun theHiscoresSnapshotIsBuiltOncePerInterval() {
        var built = 0
        repeat(3) { Academy.everyone { built++; emptyList() } }
        assertTrue(built <= 1, "built $built times")
    }

    /** Two asks of the hiscores grid on one snapshot build it once (per view); a new snapshot builds it again. */
    @Test
    fun theHiscoresGridIsBuiltOncePerSnapshot() {
        TestUtils.getMockPlayer("gridcached").use { p ->
            val chars = listOf(Academy.live(p))
            val first = Academy.gridOf(chars, full = false)
            assertTrue(first === Academy.gridOf(chars, full = false), "the same snapshot: the grid built before")
            assertTrue(first !== Academy.gridOf(chars, full = true), "the operator's view is its own")
            assertTrue(first !== Academy.gridOf(listOf(Academy.live(p)), full = false), "a new snapshot: built again")
        }
    }

    @Test
    fun aJudgeRatingNeverReplacesAHandOne() {
        Moments.rate("t-1", 5.0, "mine", "Alice")
        Moments.rate("t-1", 1.0, "judge says no", "judge")
        val f = java.io.File("data/logs/live/moments.json")
        val r = (JSONValue.parse(f.readText()) as Map<*, *>)["t-1"] as Map<*, *>
        assertEquals(5.0, (r["score"] as Number).toDouble())
    }

    @Test
    fun theGridAnswersWhenNobodyHasFought() {
        val p = TestUtils.getMockPlayer("gridder")
        val grid = Academy.grid(listOf(Academy.live(p)))
        assertTrue((grid["rows"] as List<*>).isNotEmpty())
        JSONValue.toJSONString(grid) // every value serialises
        // what anyone may read has no bank and no position
        p.bank.add(Item(1333))
        val open = (Academy.grid(listOf(Academy.live(p)), full = false)["rows"] as List<*>).single() as Map<*, *>
        assertTrue(listOf("bankValue", "bankTop", "x").none { it in open.keys } && open["total"] != null)
        assertTrue((open["gear"] as List<*>).none { (it as Map<*, *>)["id"] == 1333 }, "banked gear is not shown")
    }

    /** Everyone is one of four kinds, and a person is a co-pilot only while the agent holds the controls. */
    @Test
    fun everyCharacterIsAPersonACopilotAResidentOrABot() {
        TestUtils.getMockPlayer("whobot", isBot = true).use { assertEquals("bot", Actor.of(it)) }
        TestUtils.getMockPlayer("whoresident").use { val own = it.details.session; it.details.session = platform.agent.AgentSession("whoresident"); assertEquals("resident", Actor.of(it)); it.details.session = own }
        TestUtils.getMockPlayer("whoperson").use { p ->
            assertEquals("person", Actor.of(p))
            platform.agent.Copilot.command(p, "fish")
            assertEquals("person", Actor.of(p), "asked for, not yet at the controls")
            platform.agent.Copilot.attach(platform.agent.Copilot.session("whoperson")!!.id)
            assertEquals("copilot", Actor.of(p))
            assertEquals("copilot", Actor.of("whoperson"), "by name too")
            platform.agent.Copilot.command(p, "pause")
            assertEquals("person", Actor.of(p), "paused: the owner plays")
            platform.agent.Copilot.command(p, "resume")
            assertEquals("copilot", Actor.of(p))
            platform.agent.Copilot.command(p, "stop")
            assertEquals("person", Actor.of(p))
            assertEquals("person", Feed.player(p)["actor"], "the feed's rows carry it")
            assertEquals("person", Lines.add("public", "whoperson", "hello")["actor"], "and the rail's lines")
        }
    }

    /** A hiscores row says who plays the character and how much of its XP a co-pilot earned; a bot has a row and holds no record. */
    @Test
    fun aHiscoresRowCarriesItsActorAndTheCopilotsXp() {
        TestUtils.getMockPlayer("rowbot", isBot = true).use { bot -> TestUtils.getMockPlayer("rowperson").use { p ->
            bot.skills.addExperience(core.game.node.entity.skill.Skills.MAGIC, 5_000_000.0)
            val grid = Academy.grid(listOf(Academy.live(p), Academy.live(bot)), full = false)
            val rows = (grid["rows"] as List<*>).map { it as Map<*, *> }.associateBy { it["username"] }
            assertEquals(listOf("person", "bot"), listOf(rows["rowperson"]!!["actor"], rows["rowbot"]!!["actor"]))
            val row = rows["rowperson"]!!
            assertEquals(0L, row["copilotXp"])
            assertEquals((0 until 24).sumOf { p.skills.getExperience(it) }.toLong(), row["xp"])
            assertEquals(0L, ((row["skills"] as Map<*, *>)["Hitpoints"] as Map<*, *>)["copilotXp"])
            assertTrue((grid["copilotXpSince"] as Long) > 0)
            assertEquals("rowperson", ((grid["records"] as Map<*, *>)["highestTotal"] as Map<*, *>)["name"], "a bot's levels are no record")
            JSONValue.toJSONString(grid)
        } }
    }

    /** A fight inside a minigame says which game and which match, and who plays each side; two bots' fight puts no line on the rail. */
    @Test
    fun aMinigameFightCarriesItsGameItsMatchAndBothActors() {
        val a = TestUtils.getMockPlayer("fogger")
        val b = TestUtils.getMockPlayer("fogbot", isBot = true)
        val c = TestUtils.getMockPlayer("fogbot2", isBot = true)
        val match = content.minigame.fistofguthix.FogMatch(a, b)
        a.setAttribute(content.minigame.fistofguthix.FogMatch.ATTR, match)
        a.properties.combatPulse.setVictim(b)
        c.properties.combatPulse.setVictim(b)
        val from = Lines.last
        Fights.tick(listOf(a, b, c))
        @Suppress("UNCHECKED_CAST") val live = Fights.view(1)["live"] as List<Map<String, Any?>>
        val f = live.single { it["a"] == "fogger" }
        assertEquals(listOf("game", "fist_of_guthix", match.id), listOf(f["kind"], f["game"], f["match"]))
        assertEquals(mapOf("fogger" to "person", "fogbot" to "bot"), f["actors"])
        assertEquals("wild", live.single { it["a"] == "fogbot2" }["kind"], "outside every game")
        val started = Lines.since(from).filter { it["event"] == "fight" }
        assertEquals(listOf("fogger"), started.map { it["who"] }, "only the person's fight is announced")
        assertEquals(listOf("fist_of_guthix", listOf("person", "bot")), listOf(started.single()["game"], started.single()["actors"]))
        a.properties.combatPulse.setVictim(null); c.properties.combatPulse.setVictim(null)
        a.removeAttribute(content.minigame.fistofguthix.FogMatch.ATTR)
        listOf(a, b, c).forEach { it.close() }
    }

    /** Two bots' fight writes nothing to the day's chat log (they were nearly all of it); a fight with a person in it writes its start and its end. */
    @Test
    fun aFightBetweenTwoBotsLeavesTheChatLogUntouched() {
        val bots = listOf(TestUtils.getMockPlayer("logbot1", isBot = true), TestUtils.getMockPlayer("logbot2", isBot = true))
        val person = TestUtils.getMockPlayer("logperson")
        try {
            fun fight(a: core.game.node.entity.player.Player, b: core.game.node.entity.player.Player) {
                a.properties.combatPulse.setVictim(b)
                Fights.tick(listOf(a, b))
                b.skills.lifepoints = 0
                Fights.tick(listOf(a, b))
                a.properties.combatPulse.setVictim(null)
                b.skills.lifepoints = b.skills.maximumLifepoints
            }
            val before = Lines.flush().let { if (it.isFile) it.readLines().size else 0 }
            fight(bots[0], bots[1])
            assertEquals(before, Lines.flush().readLines().size, "a bot-against-bot fight wrote to the chat log")
            assertTrue((Fights.view(1)["past"] as List<*>).any { (it as Map<*, *>)["a"] == "logbot1" && it["winner"] == "logbot1" }, "the fight itself is still recorded")
            fight(person, bots[1])
            val wrote = Lines.flush().readLines().drop(before).map { JSONValue.parse(it) as Map<*, *> }
            assertEquals(listOf("fight", "fight_end"), wrote.map { it["event"] })
            assertEquals(listOf("logperson", "logperson"), wrote.map { it["who"] })
        } finally { (bots + person).forEach { it.close() } }
    }

    /** A fight ends on a death; a winner still aiming at the fallen (an RL match ends in the ring, nobody leaves) starts no new fight. */
    @Test
    fun aWinnerStillAimingAtTheFallenOpensNoNewFight() {
        val run = (System.nanoTime() % 100000).toString() // the fights log outlives a test run: names of this run's own
        val a = TestUtils.getMockPlayer("rwin$run"); val b = TestUtils.getMockPlayer("rlos$run")
        try {
            a.properties.combatPulse.setVictim(b); b.properties.combatPulse.setVictim(a)
            Fights.tick(listOf(a, b))
            b.skills.lifepoints = 0
            repeat(5) { Fights.tick(listOf(a, b)) }
            val past = (Fights.view(1)["past"] as List<*>).map { it as Map<*, *> }.filter { it["a"] in setOf(a.name, b.name) }
            assertEquals(1, past.size, "one fight, not one a tick: ${past.map { it["id"] }}")
            assertEquals(a.name, past.single()["winner"])
        } finally { listOf(a, b).forEach { it.close() } }
    }

    /** A fight with a person in it is kept for a replay: each tick both fighters and their kits, who plays a side, and what stood out. */
    @Test
    fun aFightIsKeptForItsReplayWithWhatStoodOut() {
        val a = TestUtils.getMockPlayer("replayer")
        val b = TestUtils.getMockPlayer("replaybot", isBot = true)
        try {
            b.inventory.add(core.game.node.item.Item(385, 2)) // two sharks, never eaten
            b.setAttribute(Fights.PLAYS, "u1500")
            a.properties.combatPulse.setVictim(b)
            Fights.tick(listOf(a, b))
            core.game.node.entity.impl.Projectile.ranged(a, b, 27, 38, 36, 41, 5).send() // a bolt at the bot
            Fights.tick(listOf(a, b))
            b.skills.lifepoints = 0
            Fights.tick(listOf(a, b))
            @Suppress("UNCHECKED_CAST") val rec = (Fights.view(1)["past"] as List<Map<String, Any?>>).first { it["a"] == "replayer" }
            assertEquals(true, rec["replay"])
            assertEquals(mapOf("replaybot" to "u1500"), rec["plays"])
            assertTrue((rec["marks"] as List<*>).contains("u1500 died with 2 food"), "marks: ${rec["marks"]}")
            assertEquals(3, rec["ticks"], "one frame a tick")
            val file = java.io.File("data/logs/live/replays/${rec["id"]}.json.gz")
            for (i in 0 until 50) { if (file.isFile) break; Thread.sleep(100) }
            val body = JSONValue.parse(java.util.zip.GZIPInputStream(file.inputStream()).reader().readText()) as Map<*, *>
            val frames = body["frames"] as List<*>
            assertEquals(3, frames.size)
            assertTrue(((frames[0] as Map<*, *>)["k"] as Map<*, *>).keys == setOf("replayer", "replaybot"), "the first tick carries both kits")
            assertEquals(null, (frames[1] as Map<*, *>)["k"], "an unchanged kit is not kept again")
            val bolt = ((frames[1] as Map<*, *>)["p"] as List<*>).single() as Map<*, *>
            assertEquals(listOf(27L, "replayer", "replaybot"), listOf(bolt["id"], bolt["from"], bolt["at"]), "the bolt on the tick it was sent")
            assertEquals(null, (frames[0] as Map<*, *>)["p"])
        } finally {
            a.properties.combatPulse.setVictim(null)
            listOf(a, b).forEach { it.close() }
        }
    }

    /** A draw only bots played is not put on the rail (Fist of Guthix's bot pairs flooded it); a win is, and a game with a person always is. */
    @Test
    fun aDrawBetweenBotsAloneStaysOffTheRail() {
        val bots = listOf(TestUtils.getMockPlayer("drawbot1", isBot = true), TestUtils.getMockPlayer("drawbot2", isBot = true))
        val person = TestUtils.getMockPlayer("drawperson")
        try {
            val from = Lines.last
            Games.result("fist_of_guthix", "m-bots-draw", "drawbot1 and drawbot2 tied, 0 charges each", listOf("drawbot1", "drawbot2"), listOf(0, 0), null, bots)
            Games.result("fist_of_guthix", "m-bots-win", "drawbot1 beat drawbot2", listOf("drawbot1", "drawbot2"), listOf(5, 0), "drawbot1", bots)
            Games.result("fist_of_guthix", "m-person-draw", "drawperson and drawbot2 tied", listOf("drawperson", "drawbot2"), listOf(0, 0), null, listOf(person, bots[1]))
            assertEquals(listOf("m-bots-win", "m-person-draw"), Lines.since(from).filter { it["event"] == "game_result" }.map { it["match"] })
            assertEquals(listOf(true, null), Lines.since(from).filter { it["event"] == "game_result" }.map { it["quiet"] }, "a game only bots played is quiet")
            assertEquals(listOf("m-person-draw"), Lines.loudSince(from).filter { it["event"] == "game_result" }.map { it["match"] }, "the rail's history leaves it out")
        } finally { (bots + person).forEach { it.close() } }
    }

    /** The kept fights hold a bounded number of bot-against-bot ones, so the people's stay however many the bots fight. */
    @Test
    fun botFightsNeverCrowdOutThePeoples() {
        fun rec(i: Int, vararg actors: String) = mapOf<String, Any?>("id" to "$i", "actors" to mapOf("a" to actors[0], "b" to actors[1]))
        val duel = rec(-1, "bot", "bot") + ("replay" to true) // the RL duellists', recorded for a replay
        val all = listOf(duel, rec(0, "person", "bot"), rec(1, "resident", "resident")) + List(2_000) { rec(it + 2, "bot", "bot") }
        val kept = Fights.kept(all)
        assertEquals(listOf("-1", "0", "1"), kept.take(3).map { it["id"] })
        assertEquals(listOf(153, "2001"), listOf(kept.size, kept.last()["id"]))
    }

    /** The fights file is read from its end: the live world died on a 4 GB file read whole. */
    @Test fun theFightsFileIsReadFromItsEnd() {
        val f = java.io.File.createTempFile("fights", ".jsonl")
        try {
            f.bufferedWriter().use { w -> repeat(60_000) { w.write("{\"id\":\"$it\",\"pad\":\"${"x".repeat(80)}\"}\n") } } // about 6 MB
            val last = Fights.tail(f, 500)
            assertEquals(500, last.size)
            assertTrue(last.first().contains("\"id\":\"59500\"") && last.last().contains("\"id\":\"59999\""))
            assertEquals(listOf("{\"id\":\"59999\""), Fights.tail(f, 1).map { it.substringBefore(",") })
            f.writeText("{\"id\":\"only\"}\n")
            assertEquals(1, Fights.tail(f, 500).size)
        } finally { f.delete() }
    }
}
