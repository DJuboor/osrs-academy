package core.live

import MockSession
import TestUtils
import content.data.Quests
import core.api.setVarp
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.tools.Log
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Copilot
import platform.agent.Fixtures
import platform.agent.Mcp
import platform.agent.ToolError
import platform.agent.Tools
import platform.beta.Recorder
import platform.bots.BotLog
import platform.live.Access
import platform.live.BugReports
import platform.live.Live
import platform.live.ReportOutbox

/**
 * A bug report: a player's own client files one over the layer's HTTP, a resident through report_bug
 * (platform.live.BugReports). Each becomes one zip in the world's outbox (platform.live.ReportOutbox); no world talks
 * to GitHub.
 */
@Suppress("UNCHECKED_CAST")
class BugReportsTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val served: Unit by lazy { Live.register(); Mcp.start(0); platform.agent.AgentLayer().startup() }
        private val pool = Executors.newCachedThreadPool()
    }

    /** A real PNG: the client's frame. */
    private val png: ByteArray = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(4, 3, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private fun post(body: ByteArray, vararg headers: Pair<String, String>): Pair<Int, Map<*, *>> {
        val c = URL("http://127.0.0.1:${Mcp.port}/api/bugreport").openConnection() as HttpURLConnection
        headers.forEach { c.setRequestProperty(it.first, it.second) }
        c.requestMethod = "POST"; c.doOutput = true
        c.outputStream.use { it.write(body) }
        val text = (if (c.responseCode < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "{}"
        return c.responseCode to (JSONValue.parse(text) as Map<*, *>)
    }

    private fun report(player: String, text: String) = JSONValue.toJSONString(mapOf("player" to player, "text" to text, "screen" to Base64.getEncoder().encodeToString(png),
        "log" to "client started\nopened the bank", "client" to mapOf("renderer" to "software", "build" to mapOf("commit" to "6ff43392"), "chat" to listOf("Welcome to RuneScape."),
            "interfaces" to mapOf("top" to 548, "open" to listOf(mapOf("id" to 149, "in" to "548:69", "type" to 1)))))).toByteArray()

    /** Runs [block] against a world enforcing a token, with the work routes hand the game thread run meanwhile. */
    private fun enforced(block: () -> Unit) {
        served
        val file = File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        val (wasFile, wasOpen) = Access.file to Access.open
        val done = java.util.concurrent.atomic.AtomicBoolean()
        val ticks = Thread { while (!done.get()) { Agents.tick(); Thread.sleep(5) } }.apply { isDaemon = true; start() }
        Access.file = { file }; Access.open = { false }
        BugReports.reset()
        val box = Files.createTempDirectory("reports").toFile()
        val (wasOn, wasDir) = ReportOutbox.on to ReportOutbox.dir
        ReportOutbox.on = true; ReportOutbox.dir = box; ReportOutbox.reset()
        try { block() } finally {
            Access.file = wasFile; Access.open = wasOpen; done.set(true); ticks.join(); file.delete()
            ReportOutbox.on = wasOn; ReportOutbox.dir = wasDir; ReportOutbox.reset(); box.deleteRecursively()
        }
    }

    /** Report [id]'s files in the outbox and its report.json. */
    private fun filed(id: Any?): Pair<Map<String, ByteArray>, Map<String, Any?>> {
        val zip = File(ReportOutbox.dir, "$id.zip")
        assertTrue(zip.isFile, "no $id.zip in ${ReportOutbox.dir.list()?.toList()}")
        val files = ReportOutbox.unzip(zip.readBytes())
        return files to (JSONValue.parse(String(files["report.json"]!!)) as Map<String, Any?>)
    }

    /** Waits until the world has sent [p] a game message holding [text]. */
    private fun told(p: core.game.node.entity.player.Player, text: String) {
        val until = System.currentTimeMillis() + 10_000
        while (true) {
            core.net.packet.PacketWriteQueue.flush()
            if ((p.details.session as MockSession).receivedPackets.any { String(it.payload, Charsets.ISO_8859_1).contains(text) }) return
            check(System.currentTimeMillis() < until) { "${p.username} was not told \"$text\"" }
            Thread.sleep(20)
        }
    }

    /** A client at the login screen has no session key: its report is filed unsigned, naming nobody, with its screen and
     *  log, and counted against its address's hourly cap. */
    @Test fun aReportFromTheLoginScreenIsFiledUnsignedWithinItsAddresssCap() = enforced {
        fun title(text: String): Pair<Int, Map<*, *>> {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/bugreport/title").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(JSONValue.toJSONString(mapOf("kind" to "bug", "text" to text, "screen" to Base64.getEncoder().encodeToString(png), "log" to "at the title")).toByteArray()) }
            val body = (if (c.responseCode < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "{}"
            return c.responseCode to (JSONValue.parse(body) as Map<*, *>)
        }
        val (code, answer) = title("I can't log in after the hop")
        assertEquals(200, code, answer.toString())
        val (files, report) = filed(answer["id"])
        assertEquals(listOf("", "title", false, "I can't log in after the hop"), listOf(report["player"], report["source"], report["signed"], report["text"]))
        assertTrue("client.log" in files && files.keys.any { it.startsWith("screen") }, files.keys.toString())
        repeat(ReportOutbox.PER_HOUR - 1) { assertEquals(200, title("again $it").first) }
        assertEquals(429, title("one too many").first, "the address's hourly cap")
    }

    @Test fun botReportsOnlyKeepTheRouteAndDescription() = enforced {
        TestUtils.getMockPlayer("botobserver").use { p ->
            val trail = (1..40).joinToString(" / ") { "$it,30,0" }
            val input = mapOf("player" to p.username, "text" to "walking in circles", "bot" to "Smith",
                "trail" to trail, "client" to mapOf("chat" to "private"), "log" to "private")
            val (code, body) = post(JSONValue.toJSONString(input).toByteArray(), Access.KEY_HEADER to Access.issue(p))
            assertEquals(200, code)
            val (files, report) = filed(body["id"])
            assertEquals(setOf("report.json"), files.keys)
            assertEquals("", report["player"])
            assertTrue(!report.toString().contains("private"))
            val tiles = (report["bot"] as Map<*, *>)["observedTiles"] as List<*>
            assertEquals(32, tiles.size)
            assertEquals("9,30,0", tiles.first())
        }
    }

    /** A bot's script with a state machine, for a report to read: it walks into the sea, then fails. */
    private class Wanderer(val failAt: Int) : core.game.bots.Script() {
        enum class State { CHOPPING, BANKING }
        var state = State.CHOPPING
        var logs = 3
        private val home = Location.create(3222, 3218, 0)
        private var thought = 0
        override fun tick() {
            thought++
            if (thought == 2) state = State.BANKING
            if (thought == failAt) throw IllegalStateException("no bank here")
            core.api.sendMessage(bot, "I can't reach that!")
        }
        override fun newInstance() = Wanderer(failAt)
    }

    private fun botWorld(name: String, script: core.game.bots.Script, block: (core.game.bots.AIPlayer) -> Unit) {
        val kept = core.ServerConstants.PLAYER_REPORTS
        core.ServerConstants.PLAYER_REPORTS = true
        val bot = core.game.bots.AIPlayer(Location.create(3222, 3218, 0), name)
        try {
            bot.isHighPriority = true // no random rests
            core.game.bots.GeneralBotCreator(script, bot)
            block(bot)
        } finally {
            script.running = false
            core.ServerConstants.PLAYER_REPORTS = kept
            core.game.bots.AIPlayer.deregister(bot.uid)
        }
    }

    private fun ticks(n: Int) = repeat(n) { core.game.bots.GeneralBotCreator.botPulsesTriggeredThisTick = 0; TestUtils.advanceTicks(1, false); BotLog.tick() }

    private fun aboutBot(p: core.game.node.entity.player.Player, bot: String): Pair<Map<String, ByteArray>, Map<String, Any?>> {
        val input = mapOf("player" to p.username, "text" to "it just stands there", "bot" to bot, "trail" to "3222,3218,0",
            "screen" to Base64.getEncoder().encodeToString(png), "log" to "private", "client" to mapOf("chat" to "private"))
        val (code, body) = post(JSONValue.toJSONString(input).toByteArray(), Access.KEY_HEADER to Access.issue(p))
        assertEquals(200, code, "$body")
        return filed(body["id"])
    }

    /** A report about a scripted bot says who sent it, what the bot runs, its state and memory, what it did, and why it stopped. */
    @Test fun aBotsReportHoldsWhatItWasDoingAndWhyItStopped() = enforced {
        TestUtils.getMockPlayer("botwatcher").use { p ->
            p.location = Location.create(3224, 3218, 0)
            botWorld("Stuck Bob", Wanderer(6)) { bot ->
                ticks(20)
                val (files, r) = aboutBot(p, "Stuck Bob")
                assertEquals(setOf("report.json", "bot.json", "bot-history.txt", "bot-map.txt", "bot-state.json", "screen.jpg"), files.keys - "server.log")
                assertEquals(listOf("botwatcher", "bot", "it just stands there"), listOf(r["player"], r["source"], r["text"]))
                assertFalse(files.filterKeys { it != "screen.jpg" }.values.any { String(it).contains("private") }, "never the reporter's chat or log")
                val about = r["bot"] as Map<*, *>
                assertEquals(listOf("Stuck Bob", "scripted bot", "Wanderer", "3222,3218,0"), listOf(about["name"], about["kind"], about["runs"], about["at"]))
                assertTrue(about["doing"].toString().contains("state BANKING"), "${about["doing"]}")
                val clues = about["clues"] as List<*>
                assertTrue(clues.any { it.toString().contains("no bank here") }, "$clues")
                assertTrue(clues.any { it.toString().contains("script has stopped") }, "$clues")
                assertTrue(clues.any { it.toString().contains("I can't reach that!") && it.toString().contains("times") }, "$clues")
                val history = String(files["bot-history.txt"]!!)
                for (want in listOf("state CHOPPING", "state BANKING", "I can't reach that!", "no bank here", "Wanderer.tick")) assertTrue(history.contains(want), "$want in\n$history")
                val detail = JSONValue.parse(String(files["bot.json"]!!)) as Map<*, *>
                val script = detail["script"] as Map<*, *>
                assertEquals(listOf("BANKING", "3", "3222,3218,0"), (script["fields"] as Map<*, *>).let { listOf(it["state"], it["logs"], it["home"]) })
                assertEquals(false, script["pulseRunning"])
                assertTrue((detail["engine"] as Map<*, *>).containsKey("movementLocked"), "${detail["engine"]}")
                val map = String(files["bot-map.txt"]!!).lines()
                assertEquals('B', map[13][12], map.joinToString("\n"))
                val state = JSONValue.parse(String(files["bot-state.json"]!!)) as Map<*, *>
                assertTrue((state["nearby"] as Map<*, *>).containsKey("players") && "bank" !in state)
            }
        }
    }

    /** A walk with nowhere to go is named: scripted bots are not among the names a login puts in the Repository, so their
     *  reports never had it. */
    @Test fun aBotsReportNamesTheWalkThatFoundNoWay() = enforced {
        TestUtils.getMockPlayer("pathwatcher").use { p ->
            p.location = Location.create(3224, 3218, 0)
            botWorld("Lost Bob", content.bots.Idler()) { bot ->
                ticks(2)
                repeat(2) {
                    BugReports.missedRoute(bot, Location.create(3260, 3260, 0)); ticks(1)
                }
                val (_, r) = aboutBot(p, "Lost Bob")
                val about = r["bot"] as Map<*, *>
                assertEquals(listOf(3260L, 3260L, 0L), (about["lastFailureTickFromTo"] as List<*>).takeLast(3))
                assertTrue((about["clues"] as List<*>).any { it.toString().contains("found no way") }, "${about["clues"]}")
            }
        }
    }

    /** A minigame's or the everyday world's bot has a brain in place of a script: its task and memory go in. */
    @Test fun aBrainsTaskAndMemoryAreInItsReport() = enforced {
        val kept = core.ServerConstants.PLAYER_REPORTS
        core.ServerConstants.PLAYER_REPORTS = true
        val body = core.game.bots.AIPlayer(Location.create(3222, 3218, 0), "Brainy Bob")
        try {
            TestUtils.getMockPlayer("brainwatcher").use { p ->
                p.location = Location.create(3224, 3218, 0)
                val bot = platform.bots.minigames.MinigameBot(body, platform.bots.minigames.BotProfile("CROWD", emptyMap(), 0, 0.5, platform.bots.minigames.Competence.AVERAGE))
                BotLog.brain(bot, "world")
                bot.task = "walking over"; bot.memory["crowd:spot"] = Location.create(3200, 3200, 0); bot.memory["crowd:habit"] = platform.bots.minigames.Crowd.Habit.IDLER
                ticks(2)
                bot.task = "standing about"
                repeat(2) { body.skills.lifepoints = 0; BotLog.tick(); body.skills.lifepoints = 10; BotLog.tick() }
                ticks(120)
                val (files, r) = aboutBot(p, "Brainy Bob")
                assertTrue(((r["bot"] as Map<*, *>)["clues"] as List<*>).any { it.toString().startsWith("It died 2 times") }, "$r")
                val about = r["bot"] as Map<*, *>
                assertEquals(listOf("everyday bot", "world"), listOf(about["kind"], about["runs"]))
                assertTrue((about["clues"] as List<*>).any { it.toString().contains("stands about on purpose") }, "${about["clues"]}")
                assertTrue((about["clues"] as List<*>).any { it.toString().contains("same tile for") }, "${about["clues"]}")
                val brain = (JSONValue.parse(String(files["bot.json"]!!)) as Map<*, *>)["brain"] as Map<*, *>
                assertEquals(listOf("standing about", "3200,3200,0"), listOf(brain["task"], (brain["memory"] as Map<*, *>)["crowd:spot"]))
                val history = String(files["bot-history.txt"]!!)
                assertTrue(history.indexOf("walking over") in 0 until history.indexOf("standing about"), history)
            }
        } finally { core.ServerConstants.PLAYER_REPORTS = kept; core.game.bots.AIPlayer.deregister(body.uid) }
    }

    /** A bot that left while its report was written is still told of; a person never has a log. */
    @Test fun aBotThatLeftIsStillReportedAndAPersonIsNeverLogged() = enforced {
        TestUtils.getMockPlayer("latewatcher").use { p ->
            botWorld("Gone Bob", Wanderer(1000)) { ticks(5) }
            ticks(3)
            val (files, r) = aboutBot(p, "Gone Bob")
            assertTrue(((r["bot"] as Map<*, *>)["clues"] as List<*>).first().toString().startsWith("It left the world"), "$r")
            assertTrue(String(files["bot-history.txt"]!!).contains("state CHOPPING"))
            assertFalse("bot-state.json" in files)
            assertEquals(null, BotLog.of(p), "a person's play is not logged")
            assertFalse(((aboutBot(p, "latewatcher").second["bot"] as Map<*, *>)).containsKey("doing"), "nor reported as a bot")
            ticks(BotLog.KEEP + 101)
            assertFalse(((aboutBot(p, "Gone Bob").second["bot"] as Map<*, *>)).containsKey("doing"), "dropped after a while")
        }
    }

    @Test fun aReportFromAPlayersOwnClientBecomesOneZipInTheOutbox() = enforced {
        TestUtils.getMockPlayer("bugger").use { p ->
            val key = Access.issue(p)
            p.location = Location.create(3222, 3218, 0)
            p.inventory.add(Item(1351))
            p.bank.add(Item(995, 500))
            core.api.log(this::class.java, Log.ERR, "bugger walked into a wall")
            Copilot.command(p, "chop logs")
            Copilot.attach(Copilot.session("bugger")!!.id)
            Copilot.setStatus("bugger", "walking to the trees", false)
            val (code, body) = post(report("bugger", "  the door  does nothing \n\n  it stays   shut "), Access.KEY_HEADER to key)
            assertEquals(200, code, "$body")
            val id = body["id"].toString()
            assertTrue(Regex("\\d{8}-\\d{6}-bugger").matches(id), id)
            val (files, r) = filed(id)
            // the files: the screenshot a small JPEG, as the outbox keeps it
            assertEquals(setOf("report.json", "screen.jpg", "client.log", "state.json", "server.log", "copilot.jsonl"), files.keys)
            assertEquals("client started\nopened the bank", String(files["client.log"]!!))
            assertTrue(String(files["server.log"]!!).contains("bugger walked into a wall"))
            assertEquals(listOf("bugger", "the door does nothing\nit stays shut", "client", "bug"), listOf(r["player"], r["text"], r["source"], r["kind"]))
            assertEquals(files.keys, (r["files"] as List<*>).toSet())
            assertEquals("software", (r["client"] as Map<*, *>)["renderer"])
            assertTrue((r["world"] as Map<*, *>).keys.containsAll(listOf("world_id", "build", "preset", "dials", "tickMeanMs")), "${(r["world"] as Map<*, *>).keys}")
            val s = JSONValue.parse(String(files["state.json"]!!)) as Map<String, Any?>
            assertEquals(listOf(3222L, 3218L, 0L), listOf(s["x"], s["y"], s["z"]))
            assertTrue((s["inventory"] as List<Map<*, *>>).any { it["id"] == 1351L })
            assertEquals(500L, (s["bank"] as List<Map<*, *>>).single { it["id"] == 995L }["count"])
            assertTrue((s["nearby"] as Map<*, *>).keys.containsAll(listOf("npcs", "objects", "items", "players")))
            assertFalse((s["varps"] as Map<*, *>).keys.any { it == "${Access.VARP_KEY_HI}" || it == "${Access.VARP_KEY_LO}" }, "the session key stays out")
            val copilot = String(files["copilot.jsonl"]!!).lines().map { JSONValue.parse(it) as Map<*, *> }
            assertEquals("session", copilot[0]["kind"])
            assertTrue(copilot.any { it["kind"] == "status" && it["text"] == "walking to the trees" })
            told(p, BugReports.SENT)
            Copilot.finish("bugger", "done", null)
        }
    }

    @Test fun aFeatureRequestIsKeptAsOneAndHoldsFourThousandCharacters() = enforced {
        TestUtils.getMockPlayer("wisher", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            val key = Access.issue(p)
            val wish = "potion store ".repeat(400) // 5,200 characters
            val body = JSONValue.toJSONString(mapOf("player" to "wisher", "kind" to "feature", "text" to wish, "screen" to Base64.getEncoder().encodeToString(png))).toByteArray()
            val (code, said) = post(body, Access.KEY_HEADER to key)
            assertEquals(200, code, "$said")
            val (_, r) = filed(said["id"])
            assertEquals("feature", r["kind"])
            assertEquals(false, r["developer"], "a player's: held to the outbox's caps")
            assertEquals(BugReports.TEXT_MAX, (r["text"] as String).length)
            assertEquals(4000, BugReports.TEXT_MAX)
            val (_, bug) = post(report("wisher", "the door does nothing"), Access.KEY_HEADER to key)
            assertEquals("bug", filed(bug["id"]).second["kind"], "a report is a bug unless it says otherwise")
            told(p, BugReports.SENT)
        }
    }

    @Test fun aReportForAnotherPlayerOrWithoutTheirKeyIsRefused() = enforced {
        TestUtils.getMockPlayer("victim").use { _ ->
            TestUtils.getMockPlayer("prankster").use { other ->
                val theirs = Access.issue(other)
                assertEquals(401, post(report("victim", "fake")).first, "no key")
                assertEquals(401, post(report("victim", "fake"), Access.KEY_HEADER to "0000000000000000").first, "a guessed key")
                assertEquals(401, post(report("victim", "fake"), Access.KEY_HEADER to theirs).first, "another player's key")
                assertEquals(0, ReportOutbox.dir.list()?.size ?: 0, "nothing kept")
            }
        }
    }

    /** A report with no key of anyone online is read only as far as its player's name, never its megabytes: the rest
     *  of this body is not even JSON, and the answer is still the 401 that has the client sign and send again. */
    @Test fun anUnsignedReportIsReadOnlyAsFarAsItsPlayer() = enforced {
        val body = ("""{"player":"victim","text":"x","screen":"""" + "A".repeat(BugReports.UNSIGNED_HEAD * 4)).toByteArray()
        assertEquals(401, post(body).first)
        assertEquals(400, post("""{"text":"no name"}""".toByteArray()).first)
    }

    /** A world with its outbox off (REPORTS_OUTBOX=0) refuses a report rather than lose it. */
    @Test fun aWorldWithItsOutboxOffRefusesReports() = enforced {
        TestUtils.getMockPlayer("nooutbox").use { p ->
            val key = Access.issue(p)
            ReportOutbox.on = false
            val (code, body) = post(report("nooutbox", "the door does nothing"), Access.KEY_HEADER to key)
            assertEquals(503, code, "$body")
        }
    }

    /** Runs [block] with the public host's outbox on, in a folder of its own, its counts at zero. */
    private fun outbox(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("reports").toFile()
        val (wasOn, wasDir) = ReportOutbox.on to ReportOutbox.dir
        ReportOutbox.on = true; ReportOutbox.dir = dir; ReportOutbox.reset()
        try { block(dir) } finally { ReportOutbox.on = wasOn; ReportOutbox.dir = wasDir; ReportOutbox.reset(); dir.deleteRecursively() }
    }

    /** A developer's report (an administrator here; a world owner alike) is marked so and passes the outbox's caps for
     *  strangers; rights come from the database only (no GitHub sign-in). */
    @Test fun anAdministratorsReportIsADevelopersAndPassesTheOutboxsCaps() = enforced {
        TestUtils.getMockPlayer("publicdev").use { p ->
            p.details.rights = core.game.node.entity.player.info.Rights.ADMINISTRATOR
            val key = Access.issue(p)
            repeat(ReportOutbox.PER_HOUR + 1) {
                val (code, body) = post(report("publicdev", "the door does nothing $it"), Access.KEY_HEADER to key)
                assertEquals(200, code, "$body")
                assertEquals(true, filed(body["id"]).second["developer"])
            }
            told(p, BugReports.SENT)
        }
    }

    /** A character of a developer's account is the developer's too: its reports pass the caps. */
    @Test fun aDevelopersOtherCharactersPassTheCapsToo() = enforced {
        val was = BugReports.ownerOf
        BugReports.ownerOf = { if (it == "devalt") "publicdev2" else it }
        try {
            TestUtils.getMockPlayer("publicdev2").use { owner ->
                owner.details.rights = core.game.node.entity.player.info.Rights.ADMINISTRATOR
                TestUtils.getMockPlayer("devalt").use { p ->
                    val key = Access.issue(p)
                    repeat(ReportOutbox.PER_HOUR + 1) {
                        val (code, body) = post(report("devalt", "the door does nothing $it"), Access.KEY_HEADER to key)
                        assertEquals(200, code, "$body")
                        assertEquals(true, filed(body["id"]).second["developer"])
                    }
                }
            }
        } finally { BugReports.ownerOf = was }
    }

    @Test fun theOutboxsCapsRefuseAtTheirLimits() = outbox { dir ->
        var t = 1_000L * 86_400_000L // midnight UTC
        val was = ReportOutbox.now
        ReportOutbox.now = { t }
        try {
            fun refused(account: String, address: String?) = assertThrows(BugReports.Refused::class.java) { ReportOutbox.take(account, address) }.status
            repeat(ReportOutbox.PER_HOUR) { ReportOutbox.take("flooder", "192.0.2.1") }
            assertEquals(429, refused("flooder", "192.0.2.9"), "the account's sixth in an hour")
            assertEquals(429, refused("sockpuppet", "192.0.2.1"), "the address's sixth in an hour, as another account")
            repeat(3) { t += 3_600_000; repeat(ReportOutbox.PER_HOUR) { ReportOutbox.take("flooder", "192.0.2.1") } }
            t += 3_600_000
            assertEquals(429, refused("flooder", "192.0.2.1"), "the 21st of the day")
            t += 86_400_000
            ReportOutbox.take("flooder", "192.0.2.1") // a day on
            ReportOutbox.reset()
            repeat(ReportOutbox.WORLD_PER_DAY) { ReportOutbox.take("p$it", "10.0.0.$it") }
            assertEquals(429, refused("newcomer", "203.0.113.1"), "the world's day is full")
            t += 86_400_000
            ReportOutbox.take("newcomer", "203.0.113.1") // the next UTC day
            // an outbox the uploads have not drained (deploy/host/reports.sh stuck) takes no more
            java.io.RandomAccessFile(File(dir, "stuck.zip"), "rw").use { it.setLength(ReportOutbox.WORLD_BYTES_PER_DAY) }
            assertEquals(429, assertThrows(BugReports.Refused::class.java) { ReportOutbox.write("x", mapOf("report.json" to "{}".toByteArray())) }.status)
            File(dir, "stuck.zip").delete()
            ReportOutbox.write("x", mapOf("report.json" to "{}".toByteArray()))
            assertTrue(File(dir, "x.zip").isFile && dir.list()!!.none { it.endsWith(".part") })
        } finally { ReportOutbox.now = was }
    }

    @Test fun theOutboxShrinksAReportsFiles() {
        fun png(w: Int, h: Int) = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val log = ByteArray(ReportOutbox.FILE_MAX + 1000) { (it % 26 + 'a'.code).toByte() }
        val out = ReportOutbox.shrink(mapOf("screen.png" to png(2560, 1440), "client.log" to log, "state.json" to "{}".toByteArray()))
        assertEquals(setOf("screen.jpg", "client.log", "state.json"), out.keys)
        val jpg = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(out["screen.jpg"]))
        assertEquals(ReportOutbox.SCREEN_WIDTH to 720, jpg.width to jpg.height)
        assertTrue(out["screen.jpg"]!!.size <= ReportOutbox.SCREEN_MAX)
        assertTrue(log.copyOfRange(1000, log.size).contentEquals(out["client.log"]), "the log's last bytes")
        // a PNG of too many pixels is never decoded, and goes
        assertEquals(setOf("state.json"), ReportOutbox.shrink(mapOf("screen.png" to png(1, ReportOutbox.SCREEN_PIXELS + 1), "state.json" to "{}".toByteArray())).keys)
        assertEquals("the client's view was over 256 KB", ReportOutbox.client(mapOf("chat" to "x".repeat(ReportOutbox.FILE_MAX)))!!["dropped"])
        assertEquals(mapOf("renderer" to "gl"), ReportOutbox.client(mapOf("renderer" to "gl")))
    }

    /** The session key's varps this player's client was sent since [session] was cleared, as (varp, value). */
    private fun keyVarpsSent(session: MockSession): List<Pair<Int, Int>> {
        core.net.packet.PacketWriteQueue.flush()
        fun id(hi: Byte, lo: Byte) = ((hi.toInt() and 0xff) shl 8) or ((lo.toInt() - 128) and 0xff)
        return session.receivedPackets.mapNotNull { p ->
            val b = java.nio.ByteBuffer.wrap(p.payload)
            when {
                p.opcode == 226 && p.payload.size == 6 -> id(p.payload[4], p.payload[5]) to b.getInt(0) // Config: value, then id (short A)
                p.opcode == 60 && p.payload.size == 3 -> id(p.payload[0], p.payload[1]) to -p.payload[2].toInt() // id (short A), value (byte C)
                else -> null
            }
        }.filter { it.first == Access.VARP_KEY_HI || it.first == Access.VARP_KEY_LO }
    }

    /** A client that signs with a key its world no longer holds (a player's, through the world's restart) or
     *  with none (its login's varps lost) is refused, and the world sends that player's client its current key again,
     *  so the client's retry goes through. */
    @Test fun aRefusedPlayerIsSentTheirCurrentKeyAgain() = enforced {
        TestUtils.getMockPlayer("stale").use { p ->
            val key = Access.issue(p)
            val session = p.details.session as MockSession
            TestUtils.advanceTicks(4, false) // the login's own resend
            keyVarpsSent(session); session.clear()
            assertEquals(401, post(report("stale", "x"), Access.KEY_HEADER to "0123456789abcdef").first)
            val until = System.currentTimeMillis() + 5000
            var sent = keyVarpsSent(session)
            while (sent.size < 2 && System.currentTimeMillis() < until) { Thread.sleep(20); sent = sent + keyVarpsSent(session) }
            val want = listOf(Access.VARP_KEY_HI to key.substring(0, 8).toLong(16).toInt(), Access.VARP_KEY_LO to key.substring(8).toLong(16).toInt())
            assertEquals(want.toSet(), sent.toSet(), "the current key, sent again")
            assertEquals(200, post(report("stale", "x"), Access.KEY_HEADER to key).first, "the retry with it")
        }
    }

    @Test fun thirtyADayBackToBackAndAtMostThreeMegabytes() = enforced {
        var t = 1_000_000_000L
        val was = BugReports.now
        BugReports.now = { t }
        try {
            repeat(30) { t += 1_000; BugReports.take("limited") } // a second apart: no one-a-minute rule
            BugReports.take("someone_else") // per account
            t += 1_000
            assertEquals(429, assertThrows(BugReports.Refused::class.java) { BugReports.take("limited") }.status, "the 31st of the day")
            t += 86_400_000
            BugReports.take("limited") // a day on
        } finally { BugReports.now = was }
        TestUtils.getMockPlayer("bigshot").use { p ->
            val key = Access.issue(p)
            val big = """{"player":"bigshot","text":"x","log":"${"a".repeat(BugReports.MAX_BYTES)}"}""".toByteArray()
            assertEquals(413, post(big, Access.KEY_HEADER to key).first)
            val (_, first) = post(report("bigshot", "first"), Access.KEY_HEADER to key)
            val (code, again) = post(report("bigshot", "again"), Access.KEY_HEADER to key)
            assertEquals(200, code, "a second report at once")
            assertTrue(first["id"] != again["id"], "a second report in the same second has an id of its own")
            filed(first["id"]); filed(again["id"])
        }
    }

    /** Calls a tool as the MCP does, off the game thread, while this thread runs the world's ticks. */
    private fun call(tool: String, player: String, vararg args: Pair<String, Any?>): Map<String, Any?> {
        val f = pool.submit<Any?> { Tools.all.first { it.name == tool }.run(mapOf("player" to player, *args)) }
        while (!f.isDone) { Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) }
        return try { f.get() as Map<String, Any?> } catch (e: ExecutionException) { throw e.cause!! }
    }

    @Test fun reportBugFilesAReportForTheAgentsCharacter() = enforced {
        TestUtils.getMockPlayer("bugagent").use { p ->
            val a = Agent("bugagent")
            Agents.online["bugagent"] = a
            try {
                a.log.add("message", mapOf("text" to "Nothing interesting happens."))
                p.inventory.add(Item(1925))
                val (files, r) = filed(call("report_bug", "bugagent", "text" to "the well does nothing with a bucket")["id"])
                assertEquals(setOf("report.json", "state.json", "agent.jsonl"), files.keys - "server.log")
                assertEquals(listOf("bugagent", "agent", "the well does nothing with a bucket"), listOf(r["player"], r["source"], r["text"]))
                assertTrue(((JSONValue.parse(String(files["state.json"]!!)) as Map<*, *>)["inventory"] as List<Map<*, *>>).any { it["id"] == 1925L })
                assertTrue(String(files["agent.jsonl"]!!).contains("Nothing interesting happens."))
                filed(call("report_bug", "bugagent", "text" to "again")["id"]) // a second at once: no one-a-minute rule
                val before = ReportOutbox.dir.list()!!.size
                assertTrue(call("report_bug", "bugagent", "text" to "the harness's check", "dry" to true)["id"].toString().isNotEmpty())
                assertEquals(before, ReportOutbox.dir.list()!!.size, "a dry report keeps nothing")
            } finally { Agents.online.remove("bugagent") }
        }
    }

    /** bug-stage hands a fresh account the report's setup: the account then has the reporter's state. */
    @Test fun aReportsSetupStagesTheSameStateOnAnotherAccount() {
        val conf = ServerConfigParser.tomlData
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        try {
            TestUtils.getMockPlayer("reporter").use { a ->
                TestUtils.getMockPlayer("stager").use { b ->
                    a.skills.setStaticLevel(Skills.WOODCUTTING, 41)
                    a.skills.setStaticLevel(Skills.ATTACK, 30)
                    a.inventory.add(Item(1351)); a.inventory.add(Item(995, 1234))
                    a.bank.add(Item(1511, 27)); a.bank.add(Item(2309, 3))
                    a.equipment.replace(Item(1205), core.game.container.impl.EquipmentContainer.SLOT_WEAPON)
                    val quest = a.questRepository.getQuest(Quests.COOKS_ASSISTANT)
                    a.questRepository.setStageNonmonotonic(quest, 10); quest.updateVarps(a)
                    setVarp(a, 1050, 9, true)
                    a.location = Location.create(3208, 3216, 2)
                    val want = BugReports.state(a)["setup"] as Map<String, Any?>
                    // as bug-stage sends it: through JSON
                    Fixtures.setup(b, JSONValue.parse(JSONValue.toJSONString(want)) as Map<String, Any?>)
                    val got = BugReports.state(b)["setup"] as Map<String, Any?>
                    for (k in want.keys - setOf("x", "y", "z")) assertEquals(JSONValue.toJSONString(want[k]), JSONValue.toJSONString(got[k]), k)
                    assertEquals(Location.create(3208, 3216, 2), b.properties.teleportLocation)
                }
            }
        } finally { ServerConfigParser.tomlData = conf }
    }

    // ---- live's action buffer: in memory, sent only with a bug report ----

    /** Runs [block] on a world with world.action_buffer (live's) and [more] of [world], Beta's recordings directory an empty temp one. */
    private fun live(more: String = "", block: (File) -> Unit) {
        val conf = ServerConfigParser.tomlData
        val dir = java.nio.file.Files.createTempDirectory("recordings").toFile()
        val wasDir = platform.beta.Beta.dir
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\naction_buffer = true\n$more")
        platform.beta.Beta.dir = dir
        try { block(dir) } finally { ServerConfigParser.tomlData = conf; platform.beta.Beta.dir = wasDir; Recorder.now = System::currentTimeMillis; dir.deleteRecursively() }
    }

    private fun walk(p: core.game.node.entity.player.Player, x: Int) = Recorder.seen(Packet.WorldspaceWalk(p, x, 3200, false))

    @Test fun liveKeepsTheLastNinetySecondsAndAtLeastTwentyActionsAtMostThreeHundred() = live { _ ->
        TestUtils.getMockPlayer("buffered").use { p ->
            var t = 1_000_000L
            Recorder.now = { t }
            repeat(30) { walk(p, 3000 + it) }
            t += 120_000
            assertEquals((10 until 30).map { 3000 + it }, Recorder.buffer(p).map { it["x"] }, "past 90 s: the last 20 all the same")
            repeat(30) { t += 1000; walk(p, 3100 + it) }
            assertEquals((0 until 30).map { 3100 + it }, Recorder.buffer(p).map { it["x"] }, "within 90 s: all of them, none older")
            repeat(400) { walk(p, 3200 + it) }
            assertEquals((100 until 400).map { 3200 + it }, Recorder.buffer(p).map { it["x"] }, "at most 300")
            // the actions alone: no chat, no game messages, no commands, no trail
            Recorder.seen(Packet.ChatMessage(p, 0, "hello"))
            Recorder.seen(Packet.Command(p, "::bank"))
            Recorder.message(p, "You can't reach that.")
            Recorder.seen(Packet.ContinueOption(p, 232, 3, -1, 0))
            assertEquals(listOf("walk", "dialogue"), Recorder.buffer(p).takeLast(2).map { it["kind"] })
            assertTrue(Recorder.take(p).let { it["messages"]!!.isEmpty() && it["trail"]!!.isEmpty() })
        }
    }

    /** A replay starts from the newest snapshot (one a minute) before the window's first action, with every action from
     *  it on; an hour idle keeps at most three snapshots. */
    @Test fun aLiveReplayStartsFromTheNewestSnapshotBeforeItsFirstAction() = live { _ ->
        TestUtils.getMockPlayer("snapped").use { p ->
            var t = 1_000_000L
            Recorder.now = { t }
            for (i in 0 until 180) { // three minutes, a walk a second, the world ticking
                p.location = Location.create(3000 + i, 3200, 0)
                Recorder.tick()
                walk(p, 3001 + i)
                t += 1000
            }
            fun check() {
                val window = Recorder.buffer(p)
                val (snap, actions) = Recorder.start(p)!!
                val first = window.first()["n"] as Long
                assertTrue(snap.n <= first && snap.ms <= window.first()["ms"] as Long, "the snapshot precedes the window's first action")
                assertTrue(first - snap.n < 60, "the newest such: ${first - snap.n} actions before the window")
                assertEquals((snap.n until snap.n + actions.size).toList(), actions.map { it["n"] }, "every action from it on")
                assertEquals(window, actions.takeLast(window.size))
                assertEquals(3000 + snap.n.toInt(), snap.setup["x"], "its state: where the player stood when it was taken")
            }
            check()
            assertEquals(90, Recorder.buffer(p).size)
            repeat(60) { t += 60_000; Recorder.tick() } // an hour idle
            check()
            assertTrue(Recorder.books["snapped"]!!.snaps.size <= 3, "${Recorder.books["snapped"]!!.snaps.size} snapshots")
        }
    }

    @Test fun liveWritesNothingToDiskAndALogoutDropsTheBuffer() = live { dir ->
        TestUtils.getMockPlayer("forgotten").use { p ->
            Recorder.tick()
            repeat(5) { walk(p, 3000 + it) }
            assertEquals(5, Recorder.buffer(p).size)
            assertEquals(5, Recorder.start(p)!!.second.size, "the snapshot is held")
            platform.beta.ActionBuffer().logout(p)
            assertTrue(Recorder.buffer(p).isEmpty())
            assertEquals(null, Recorder.start(p), "the snapshot went with it")
            assertTrue(dir.walk().none { it.isFile }, "${dir.walk().toList()}")
        }
    }

    @Test fun aBugReportFromLiveCarriesTheBufferAsReproJson() = live { dir ->
        enforced {
            TestUtils.getMockPlayer("replayer").use { p ->
                val key = Access.issue(p)
                p.location = Location.create(3200, 3200, 0)
                Recorder.tick() // the snapshot the actions start from
                walk(p, 3205)
                Recorder.seen(Packet.ContinueOption(p, 232, 3, -1, 0))
                p.location = Location.create(3205, 3200, 0)
                p.inventory.add(Item(1511))
                val (code, body) = post(report("replayer", "the door does nothing"), Access.KEY_HEADER to key)
                assertEquals(200, code, "$body")
                val (files, _) = filed(body["id"])
                val script = JSONValue.parse(String(files["repro.json"]!!)) as List<Map<String, Any?>>
                assertEquals(listOf("setup", "walk_to", "dialogue_choose", "expect"), script.map { it["tool"] })
                val setup = script[0]["args"] as Map<*, *>
                assertEquals(3200L, setup["x"], "the setup: the player where the actions began")
                assertFalse((setup["inventory"] as List<Map<*, *>>).any { it["id"] == 1511L })
                val expect = script.last()["args"] as Map<*, *>
                assertEquals(listOf(3205L, 3200L, 0L), listOf(expect["x"], expect["y"], expect["z"]), "the expect: the player as the report found them")
                assertTrue((expect["inventory"] as List<Map<*, *>>).any { it["id"] == 1511L }, "$expect")
                assertTrue("repro.json" in (JSONValue.parse(String(files["report.json"]!!)) as Map<*, *>)["files"] as List<*>)
                // a feature request carries none, and nothing goes to disk either way
                val (_, wish) = post(JSONValue.toJSONString(mapOf("player" to "replayer", "kind" to "feature", "text" to "a potion store")).toByteArray(), Access.KEY_HEADER to key)
                assertFalse("repro.json" in filed(wish["id"]).first)
                assertTrue(dir.walk().none { it.isFile }, "${dir.walk().toList()}")
            }
        }
    }

    /** A live report's repro.json replayed on a fresh account, as bugs.py repro does on the dev world: a walk to Lumbridge's bank
     *  and a deposit end where the reporter's did. */
    @Test fun aLiveReportsWalkAndBankDepositReplaysToTheSameEnd() {
        var script: List<Map<String, Any?>> = emptyList()
        content.scenery.BankBoothListener().defineListeners() // as the world registers them at start
        content.interfaces.BankInterface().defineInterfaceListeners()
        live("fixtures = true") { _ ->
            enforced {
                TestUtils.getMockPlayer("depositor").use { p ->
                    val key = Access.issue(p)
                    p.interfaceManager.openDefaultTabs()
                    p.location = Location.create(3208, 3216, 2)
                    p.inventory.add(Item(1511, 1)); p.inventory.add(Item(1351))
                    Recorder.tick() // the snapshot the actions start from
                    fun until(what: String, done: () -> Boolean) { repeat(40) { if (!done()) TestUtils.advanceTicks(1, false) }; assertTrue(done(), "$what: at ${p.location}") }
                    PacketProcessor.enqueue(Packet.WorldspaceWalk(p, 3208, 3219, false))
                    until("the walk") { p.location == Location.create(3208, 3219, 2) }
                    val booth = (-3..3).flatMap { dx -> (-3..3).mapNotNull { dy -> core.game.world.map.RegionManager.getObject(3208 + dx, 3219 + dy, 2) } }
                        .first { it.name == "Bank booth" }
                    val options = (booth.getChild(p) ?: booth).interaction.options.map { it?.name }
                    PacketProcessor.enqueue(Packet.SceneryAction(p, options.indexOf("Open"), booth.id, booth.location.x, booth.location.y))
                    until("the bank from ${booth.id} at ${booth.location} ($options)") { p.bank.isOpen }
                    PacketProcessor.enqueue(Packet.IfAction(p, 168, 5, 763, 0, p.inventory.getSlot(Item(1511)), 1511)) // Deposit-All
                    until("the deposit") { !p.inventory.contains(1511, 1) }
                    val (code, body) = post(report("depositor", "the bank took my logs"), Access.KEY_HEADER to key)
                    assertEquals(200, code, "$body")
                    script = JSONValue.parse(String(filed(body["id"]).first["repro.json"]!!)) as List<Map<String, Any?>>
                }
            }
            assertEquals(listOf("setup", "walk_to", "interact", "press_button", "expect"), script.map { it["tool"] })
            TestUtils.getMockPlayer("redo").use { r ->
                r.interfaceManager.openDefaultTabs()
                Agents.online["redo"] = Agent("redo")
                try {
                    for (c in script.dropLast(1)) call(c["tool"].toString(), "redo", *(c["args"] as Map<String, Any?>).toList().toTypedArray())
                    val want = script.last()["args"] as Map<*, *>
                    val got = JSONValue.parse(JSONValue.toJSONString(BugReports.state(r))) as Map<*, *>
                    fun items(v: Any?) = (v as List<Map<*, *>>).map { listOf(it["id"], it["count"]) }.sortedBy { it.toString() }
                    assertEquals(listOf(want["x"], want["y"], want["z"]), listOf(got["x"], got["y"], got["z"]), "the position")
                    assertEquals(items(want["inventory"]), items(got["inventory"]), "the inventory")
                    assertEquals(items(want["equipment"]), items(got["equipment"]), "the equipment")
                    assertFalse(items(want["inventory"]).any { it[0] == 1511L }, "the logs deposited")
                } finally { Agents.online.remove("redo") }
            }
        }
    }

    /** The login line says so on live, and only there. */
    @Test fun liveSaysSoAtLogin() {
        TestUtils.getMockPlayer("informed").use { p ->
            platform.beta.ActionBuffer().login(p)
            live { _ -> platform.beta.ActionBuffer().login(p) }
            core.net.packet.PacketWriteQueue.flush()
            val said = (p.details.session as MockSession).receivedPackets.count { String(it.payload, Charsets.ISO_8859_1).contains("last 90 seconds of actions") }
            assertEquals(1, said)
        }
    }
}
