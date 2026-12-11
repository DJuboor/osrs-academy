package tests

import MockPlayer
import TestUtils
import com.moandjiezana.toml.Toml
import content.data.Quests
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.net.packet.`in`.Packet
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.agent.Fixtures
import platform.agent.ToolError
import platform.beta.Beta
import platform.beta.Recorder
import platform.beta.TestIssues
import platform.live.ReportOutbox
import java.io.File
import java.nio.file.Files

/**
 * Beta, the manual-test world (platform.beta): a test's setup and the character put back, the issues it lists (those
 * the Mac pushed whose commit is in its build), the results it keeps in the outbox for the Mac to apply
 * (it holds no GitHub key), and what it records.
 */
@Suppress("UNCHECKED_CAST")
class BetaTest {
    companion object {
        init { TestUtils.preTestSetup() }
        const val BUILD = "b2b2b2b2"
    }

    /** The issues as the Mac pushes them: GitHub's JSON with holds. */
    private val issues = ArrayList<Map<String, Any?>>()

    private val conf = ServerConfigParser.tomlData
    private val dir = Files.createTempDirectory("beta").toFile()

    @BeforeEach fun betaWorld() {
        ServerConfigParser.tomlData = Toml(conf).read("[world]\nmanual_tests = true")
        Beta.dir = dir
        Beta.build = { BUILD }
        Beta.runs.clear()
        TestIssues.reset()
        issues.clear()
        ReportOutbox.on = true; ReportOutbox.dir = File(dir, "reports"); ReportOutbox.reset()
    }

    // a result still filing would land in the next test's outbox
    @AfterEach fun back() { Beta.settle(); ServerConfigParser.tomlData = conf; Beta.runs.clear(); ReportOutbox.dir = outboxWas; ReportOutbox.reset(); dir.deleteRecursively() }
    private val outboxWas = ReportOutbox.dir

    private fun player(tag: String): MockPlayer = TestUtils.getMockPlayer("b$tag" + System.nanoTime().toString(36).takeLast(5))

    private fun body(covers: String, setup: String = """{"stats": {"Magic": 60}, "inventory": [{"item": "Lobster", "count": 5}], "x": 3185, "y": 3438, "z": 0}""", on: String? = null) =
        "**Check:** Deposit inventory empties the backpack.\n**Covers:** $covers\n**Area:** Interfaces\n**Where:** Varrock West bank\n" +
            (on?.let { "**On:** $it\n" } ?: "") + "\n### Steps\n1. Open the bank at the booth.\n2. Deposit inventory: the backpack empties.\n\n### Setup\n```json\n$setup\n```\n"

    /** An open issue as the Mac pushes it ([holds]: its covers in Beta's build); its number. */
    private fun issue(title: String, body: String, vararg labels: String, holds: Boolean = true): Int {
        val n = 241 + issues.size
        issues.add(mapOf("number" to n, "title" to title, "body" to body, "labels" to labels.map { mapOf("name" to it) }, "created_at" to "2026-11-30T12:00:00Z", "holds" to holds))
        TestIssues.load(issues)
        return n
    }

    private fun bank(): TestIssues.TestIssue {
        val n = issue("Bank buttons", body("a1a1a1a1"), "manual-test")
        return TestIssues.refresh().single { it.number == n }
    }

    /** Issue [n]'s result in the outbox, once the filer has written it: result.json and the files. */
    private fun result(n: Int): Pair<Map<String, Any?>, Map<String, ByteArray>> {
        Beta.settle()
        val zip = ReportOutbox.dir.listFiles()!!.single { it.name.startsWith("test-$n-") && it.name.endsWith(".zip") }
        val files = ReportOutbox.unzip(zip.readBytes())
        return (JSONValue.parse(String(files["result.json"]!!)) as Map<String, Any?>) to files
    }

    private fun stage(p: Player, q: Quests) = p.questRepository.getStage(q)

    // ---- setup and restore ----

    /** Set up changes only the Beta character, and End test puts every part of it back. */
    @Test fun setUpAppliesTheTestAndEndTestPutsTheCharacterBack() {
        player("restore").use { p ->
            p.skills.setStaticLevel(Skills.MAGIC, 20)
            p.inventory.add(Item(1351)); p.bank.add(Item(995, 500)); p.equipment.replace(Item(1205), 3)
            p.questRepository.setStageNonmonotonic(core.game.node.entity.player.link.quest.QuestRepository.getQuests()[Quests.COOKS_ASSISTANT]!!, 10)
            core.api.setVarp(p, 2000, 7, true)
            p.setAttribute("/save:beta:mine", 3)
            p.location = Location.create(3222, 3218, 0)
            val t = TestIssues.TestIssue(241, "Bank", TestIssues.CHECK, setOf("manual-test"), "c", "a1", "Interfaces", "Varrock", null, listOf("one", "two"),
                mapOf("stats" to mapOf("Magic" to 60), "inventory" to listOf(mapOf("item" to "Lobster", "count" to 5)), "bank" to emptyList<Any>(),
                    "quests" to mapOf("Cook's Assistant" to 100), "varps" to mapOf("2000" to 9, "2001" to 4), "attributes" to mapOf("/save:beta:theirs" to 1), "x" to 3185, "y" to 3438, "z" to 0))
            Beta.setUp(p, t)
            assertEquals(60, p.skills.getStaticLevel(Skills.MAGIC))
            assertEquals(5, p.inventory.getAmount(379)); assertEquals(0, p.inventory.getAmount(1351)); assertEquals(0, p.bank.getAmount(995))
            assertEquals(100, stage(p, Quests.COOKS_ASSISTANT))
            assertEquals(Location(3185, 3438, 0), p.properties.teleportLocation)
            assertTrue(Beta.snapshotFile(Beta.runs.keys.single()).exists(), "the snapshot is on disk while the test runs")
            assertTrue(Beta.end(p))
            assertEquals(20, p.skills.getStaticLevel(Skills.MAGIC))
            assertEquals(1, p.inventory.getAmount(1351)); assertEquals(0, p.inventory.getAmount(379)); assertEquals(500, p.bank.getAmount(995))
            assertEquals(1205, p.equipment[3]?.id)
            assertEquals(10, stage(p, Quests.COOKS_ASSISTANT))
            assertEquals(7, p.varpMap[2000]); assertEquals(0, p.varpMap[2001] ?: 0)
            assertEquals(3, p.getAttribute("beta:mine", 0)); assertNull(p.getAttribute<Any?>("beta:theirs", null))
            assertEquals(Location(3222, 3218, 0), p.properties.teleportLocation)
            assertTrue(Beta.runs.isEmpty())
        }
    }

    /** A logout ends the test before the save; a snapshot left by a crash is put back at the next login. */
    @Test fun aLogoutOrACrashPutsTheCharacterBack() {
        val t = bank()
        player("logout").use { p ->
            p.inventory.add(Item(1351))
            Beta.setUp(p, t)
            platform.beta.BetaLogout().logout(p)
            assertEquals(1, p.inventory.getAmount(1351)); assertEquals(0, p.inventory.getAmount(379))
            // a crash: the run is gone from memory, its snapshot is on disk
            Beta.setUp(p, t)
            Beta.runs.clear()
            platform.beta.BetaLogin().login(p)
            assertEquals(1, p.inventory.getAmount(1351)); assertEquals(0, p.inventory.getAmount(379))
            assertFalse(Beta.snapshotFile(platform.live.Live.key(p)).exists())
        }
    }

    /** A new Beta character skips Tutorial Island: in Lumbridge past the tutorial, a standard account, its starter pack
     *  carried, with no character design or mouse question. */
    @Test fun aNewBetaCharacterStartsInLumbridge() {
        player("new").use { p ->
            p.flagTutComplete(false)
            content.area.tutisland.TutorialLoginCheck().login(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(platform.agent.Tutorial.done(p))
            assertEquals(platform.agent.Tutorial.LUMBRIDGE, p.properties.teleportLocation ?: p.location)
            assertEquals(core.game.node.entity.player.link.IronmanMode.NONE, p.ironmanManager.mode)
            assertTrue(p.inventory.contains(1351, 1), "the starter pack's axe")
            assertFalse(p.interfaceManager.isOpened, "no character design")
        }
    }

    /** A Beta character's first login copies the account's Express character: its levels, worn gear,
     *  pack, bank and quests, standing in Lumbridge; after that Beta keeps its own save. */
    @Test fun aBetaCharactersFirstLoginCopiesTheExpressCharacter() {
        val home = Files.createTempDirectory("home-saves").toFile()
        val saves = Files.createTempDirectory("beta-saves").toFile()
        val was = Beta.homeSaves
        Beta.homeSaves = home
        try {
            player("copy").use { p ->
                p.skills.setStaticLevel(Skills.ATTACK, 70)
                p.equipment.replace(Item(4151), 3)
                p.inventory.add(Item(379, 5))
                p.bank.add(Item(995, 1234))
                p.questRepository.setStageNonmonotonic(core.game.node.entity.player.link.quest.QuestRepository.getQuests()[Quests.COOKS_ASSISTANT]!!, 100)
                p.location = Location(2900, 3500, 0)
                File(home, "${p.name}.json").writeText(core.game.node.entity.player.info.login.PlayerSaver(p).populate().toJSONString())
                assertFalse(Beta.seed("nobody", saves), "no Express character: nothing to copy")
                assertTrue(Beta.seed(p.name, saves))
                assertFalse(Beta.seed(p.name, saves), "once: the Beta character's own save is kept after")
                player("load").use { b ->
                    Beta.restore(b, org.json.simple.parser.JSONParser().parse(File(saves, "${p.name}.json").readText()) as org.json.simple.JSONObject, false)
                    assertEquals(70, b.skills.getStaticLevel(Skills.ATTACK))
                    assertEquals(4151, b.equipment.get(3)?.id)
                    assertEquals(5, b.inventory.getAmount(379))
                    assertEquals(1234, b.bank.getAmount(995))
                    assertEquals(100, b.questRepository.getStage(Quests.COOKS_ASSISTANT))
                    assertEquals(core.ServerConstants.HOME_LOCATION, b.location, "in Lumbridge")
                }
            }
        } finally { Beta.homeSaves = was; home.deleteRecursively(); saves.deleteRecursively() }
    }

    /** The setup path holds only on Beta and only for the player Beta is setting up. */
    @Test fun theTestSetupHoldsOnlyForThePlayerBetaSetsUp() {
        player("gate").use { p ->
            assertThrows(ToolError::class.java) { Fixtures.setup(p, mapOf("stats" to mapOf("Magic" to 99)), test = true) }
            ServerConfigParser.tomlData = conf
            Beta.staging = p
            try { assertThrows(ToolError::class.java) { Fixtures.setup(p, mapOf("stats" to mapOf("Magic" to 99)), test = true) } } finally { Beta.staging = null }
            assertEquals(1, p.skills.getStaticLevel(Skills.MAGIC))
            assertThrows(IllegalStateException::class.java) { Beta.setUp(p, bankOffline()) }
        }
    }

    /** A boss test set up invulnerable: a lethal hit shows whole and leaves 1 lifepoint; the flag ends with a logout,
     *  and no other world's setup takes it. */
    @Test fun anInvulnerableTestKeepsThePlayerAliveOnBetaOnly() {
        val t = TestIssues.TestIssue(242, "Zuk", TestIssues.CHECK, setOf("manual-test"), "c", "a1", "Bosses", "Inferno", null, listOf("one"),
            mapOf("invulnerable" to true, "stats" to mapOf("Hitpoints" to 99), "x" to 3222, "y" to 3218, "z" to 0))
        player("god").use { p ->
            p.setAttribute("tutorial:complete", true)
            Beta.setUp(p, t)
            assertTrue(Beta.invulnerable(p))
            val impact = p.impactHandler.handleImpact(p, 500, null)
            assertEquals(500, impact.amount, "the whole hit is shown")
            assertEquals(1, p.skills.lifepoints)
            assertFalse(core.game.node.entity.combat.DeathTask.isDead(p))
            platform.beta.BetaLogout().logout(p)
            assertFalse(Beta.invulnerable(p), "a logout ends it")
            p.skills.lifepoints = 10
            p.skills.hit(50)
            assertEquals(0, p.skills.lifepoints)
            // off Beta: no setup takes it, and a run left over grants nothing
            Beta.setUp(p, t)
            ServerConfigParser.tomlData = conf
            assertFalse(Beta.invulnerable(p))
            assertThrows(IllegalStateException::class.java) { Beta.setUp(p, t) }
            val e = assertThrows(ToolError::class.java) { Fixtures.setup(p, mapOf("invulnerable" to true), test = true) }
            assertTrue("invulnerable" in e.message!!, e.message)
        }
    }

    /** A boss kit (BossStage's nested setup) stages on Beta, which has no fixtures of its own. */
    @Test fun aBossKitStagesOnBeta() {
        val t = TestIssues.TestIssue(243, "Corp", TestIssues.CHECK, setOf("manual-test"), "c", "a1", "Bosses", "Corp's lair", null, listOf("one"),
            mapOf("corp" to mapOf("kit" to "melee"), "invulnerable" to true))
        player("kit").use { p ->
            Beta.setUp(p, t)
            assertEquals(platform.agent.BossStage.CORP_LAIR, p.properties.teleportLocation)
            assertEquals(99, p.skills.getStaticLevel(Skills.ATTACK))
            assertTrue(Beta.end(p))
        }
    }

    private fun bankOffline() = TestIssues.TestIssue(1, "x", TestIssues.CHECK, emptySet(), "c", null, "a", "w", null, listOf("s"), mapOf("x" to 1))

    // ---- the list ----

    /** Beta lists a test only when its covers commit is in its build; a body that does not parse, an orb check or a
     *  setup-error is left out; World 6's shows without Set up. */
    @Test fun aTestIsListedOnlyWhenItsCommitIsInTheBuild() {
        val shipped = issue("Shipped", body("a1a1a1a1"), "manual-test")
        val later = issue("Not yet", body("c3c3c3c3"), "manual-test", holds = false)
        issue("Orb", body("a1a1a1a1", on = "the orb"), "manual-test")
        issue("Broken", "no fields here", "manual-test")
        issue("Bad setup", body("a1a1a1a1"), "manual-test", "setup-error")
        val world6 = issue("Duel", body("a1a1a1a1", on = "World 6"), "manual-test")
        val listed = TestIssues.refresh()
        assertEquals(listOf(shipped, world6), listed.map { it.number })
        val t = listed.first()
        assertEquals(listOf("Open the bank at the booth.", "Deposit inventory: the backpack empties."), t.steps)
        assertEquals("Varrock West bank", t.where); assertEquals("Interfaces", t.area); assertEquals(60L, (t.setup!!["stats"] as Map<*, *>)["Magic"])
        assertTrue(t.settable); assertFalse(listed[1].settable)
        assertFalse(TestIssues.listed.any { it.number == later })
        // the push is kept on the world: a restart reads it again
        TestIssues.load(issues, Beta.issuesFile()); TestIssues.reset()
        Beta.loadKept()
        assertEquals(listOf(shipped, world6), TestIssues.listed.map { it.number })
    }

    // ---- the results' label moves ----

    @Test fun theOutcomeFollowsFromTheSteps() {
        assertEquals(TestIssues.PASS, TestIssues.outcome(listOf("pass", "pass")))
        assertEquals(TestIssues.NIT, TestIssues.outcome(listOf("pass", "nit")))
        assertEquals(TestIssues.FAIL, TestIssues.outcome(listOf("nit", "fail", "pass")))
    }

    @Test fun aPassKeepsAResultThatClosesTheIssue() {
        val t = bank()
        player("pass").use { p ->
            Beta.setUp(p, t)
            assertEquals("pass", Beta.result(p, t.number, listOf(Beta.Step("pass", ""), Beta.Step("pass", "")), null, emptyList(), null))
            val (r, files) = result(t.number)
            assertEquals(mapOf("add" to emptyList<Any>(), "remove" to listOf("failed"), "close" to true), r["move"])
            assertTrue((r["comment"] as String).startsWith("**Passed** by ${platform.live.Live.key(p)} on Beta, build `$BUILD`."), "${r["comment"]}")
            assertTrue("repro.json" in files && "moment.json" in files)
            assertTrue(Beta.runs.isEmpty(), "the character is put back")
            assertNull(TestIssues.find(t.number), "a closed test leaves the list at once")
        }
    }

    /** A pass takes the test off the list as the result returns, and the Mac's next push, which can still list it open,
     *  does not bring it back. A fail stays, to show greyed. */
    @Test fun aPassLeavesTheListBeforeTheMacHasIt() {
        val t = bank()
        player("gone").use { p ->
            Beta.setUp(p, t)
            Beta.result(p, t.number, listOf(Beta.Step("pass", ""), Beta.Step("pass", "")), null, emptyList(), null)
            assertNull(TestIssues.find(t.number), "off the list as the result returns")
        }
        TestIssues.load(issues)
        assertFalse(TestIssues.refresh().any { it.number == t.number })
        assertTrue(TestIssues.leaves(TestIssues.move(TestIssues.CHECK, TestIssues.NIT)))
        assertFalse(TestIssues.leaves(TestIssues.move(TestIssues.CHECK, TestIssues.FAIL)))
    }

    /** A player's AI takes a test as a person does (beta_tests, beta_start, beta_result) and its result is an AI check
     *  labelled, information only, the test left open and listed; a person's pass still closes it. */
    @Test fun anAisResultIsAnAiCheckAndOnlyAPersonsPassClosesTheTest() {
        val t = bank()
        val pool = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r).also { it.isDaemon = true } }
        fun call(tool: String, player: String, vararg args: Pair<String, Any?>): Map<String, Any?> {
            val f = pool.submit<Any?> { platform.agent.Tools.all.first { it.name == tool }.run(mapOf("player" to player, *args)) }
            while (!f.isDone) { platform.agent.Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) }
            return f.get() as Map<String, Any?>
        }
        fun listed(player: String) = (call("beta_tests", player)["tests"] as List<Map<String, Any?>>).single { it["number"] == t.number }
        player("ai").use { p ->
            platform.agent.Agents.online[platform.live.Live.key(p)] = platform.agent.Agent(platform.live.Live.key(p), live = true)
            try {
                assertEquals(t.steps, listed(platform.live.Live.key(p))["steps"])
                assertEquals(false, listed(platform.live.Live.key(p))["ran"])
                assertEquals(t.steps, (call("beta_start", platform.live.Live.key(p), "number" to t.number)["test"] as Map<*, *>)["steps"])
                assertEquals(5, p.inventory.getAmount(379), "staged with the test's kit"); assertEquals(60, p.skills.getStaticLevel(Skills.MAGIC))
                val posted = call("beta_result", platform.live.Live.key(p), "number" to t.number, "outcome" to "fail", "notes" to "step 2: the lobsters stayed")
                assertEquals(false, (posted["posted"] as Map<*, *>)["closes"])
                assertTrue(Beta.runs.isEmpty()); assertEquals(0, p.inventory.getAmount(379), "the character is put back")
                val (r, files) = result(t.number)
                assertEquals(mapOf("add" to listOf("ai-check"), "remove" to emptyList<Any>(), "close" to false), r["move"])
                assertEquals(true, r["ai"])
                val comment = r["comment"] as String
                assertTrue(comment.startsWith("**AI check: failed** by ${platform.live.Live.key(p)}'s AI on Beta"), comment)
                assertTrue("> step 2: the lobsters stayed" in comment && "1. Open the bank at the booth." in comment, comment)
                assertTrue("setup.json" in files && "repro.json" in files && "screen.png" !in files)
                assertTrue(TestIssues.find(t.number) != null, "still listed")
                assertEquals(true, listed(platform.live.Live.key(p))["ran"])
            } finally { platform.agent.Agents.online.remove(platform.live.Live.key(p)); pool.shutdown() }
        }
        player("person").use { q ->
            Beta.setUp(q, TestIssues.find(t.number)!!)
            Beta.result(q, t.number, listOf(Beta.Step("pass", ""), Beta.Step("pass", "")), null, emptyList(), null)
            Beta.settle()
            val zip = ReportOutbox.dir.listFiles()!!.single { it.name.startsWith("test-${t.number}-") && it.name.endsWith("-${platform.live.Live.key(q)}.zip") }
            val r = JSONValue.parse(String(ReportOutbox.unzip(zip.readBytes())["result.json"]!!)) as Map<String, Any?>
            assertEquals(true, (r["move"] as Map<*, *>)["close"], "a person's pass closes it")
        }
    }

    @Test fun passWithNitsClosesItAndAsksForALinkedEnhancement() {
        val t = bank()
        player("nits").use { p ->
            Beta.setUp(p, t)
            assertEquals("nit", Beta.result(p, t.number, listOf(Beta.Step("pass", ""), Beta.Step("nit", "the count flickers")), null, emptyList(), null))
            val (r, _) = result(t.number)
            val nits = r["nits"] as Map<*, *>
            assertEquals("Nits from #${t.number}: Bank buttons", nits["title"])
            assertTrue(nits["body"].toString().contains("Nits from #${t.number}") && nits["body"].toString().contains("> the count flickers"), "$nits")
            assertTrue((r["comment"] as String).contains("2. nit Deposit inventory: the backpack empties.\n   > the count flickers"))
            assertEquals(true, (r["move"] as Map<*, *>)["close"])
        }
    }

    @Test fun aFailCommentsEveryStepAndAddsFailed() {
        val t = bank()
        player("fail").use { p ->
            Beta.setUp(p, t)
            val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(java.awt.image.BufferedImage(4, 3, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
            Beta.result(p, t.number, listOf(Beta.Step("fail", "it kept the staff"), Beta.Step("pass", "")), png, emptyList(), "log")
            val (r, files) = result(t.number)
            assertEquals(mapOf("add" to listOf("failed"), "remove" to emptyList<Any>(), "close" to false), r["move"])
            assertTrue((r["comment"] as String).startsWith("**Failed** by"))
            assertTrue((r["comment"] as String).contains("![screen](${Beta.FILES}/screen.jpg?raw=true)"), "${r["comment"]}")
            // the rest of the recording stays on the world, never in the outbox
            val kept = File(dir, "recordings/${t.number}").listFiles()!!.single()
            assertTrue(File(kept, "client.log").exists() && File(kept, "messages.jsonl").exists() && File(kept, "trail.jsonl").exists())
            assertEquals(setOf("result.json", "screen.jpg", "setup.json", "moment.json", "repro.json"), files.keys)
        }
    }

    @Test fun aVerifyThatFailsGoesBackToReproduced() {
        assertEquals(TestIssues.Move(listOf("reproduced", "failed"), listOf("verify"), false, false), TestIssues.move(TestIssues.VERIFY, TestIssues.FAIL))
        assertEquals(TestIssues.Move(emptyList(), listOf("verify", "failed"), true, false), TestIssues.move(TestIssues.VERIFY, TestIssues.PASS))
    }

    /** Help reproduce: Reproduced makes it reproduced at once; a Couldn't is kept for the Mac, which counts three
     *  different players' (deploy/issues/tests.py apply). */
    @Test fun helpReproduceKeepsEachAnswer() {
        val n = issue("Bank tabs out of order", "Bank tabs moved after Sort.\n\n| | |\n|---|---|\n| World | 6, preset express |\n", "in-game", "bug", "needs-repro")
        TestIssues.refresh()
        player("couldnt").use { p -> Beta.reproduce(p, n, false, null, emptyList(), null) }
        val (r, _) = result(n)
        assertEquals(listOf("reproduce", "fail"), listOf(r["kind"], r["outcome"]))
        assertTrue((r["comment"] as String).startsWith("**Couldn't reproduce** by"))
        val m = issue("Another", "It broke.\n\n| | |\n|---|---|\n| World | 6, preset express |\n", "in-game", "bug", "needs-repro")
        TestIssues.refresh()
        player("repro").use { p -> Beta.reproduce(p, m, true, null, emptyList(), null) }
        assertEquals(mapOf("add" to listOf("reproduced"), "remove" to listOf("needs-repro"), "close" to false), result(m).first["move"])
    }

    // ---- what Beta records ----

    @Test fun betaRecordsActionsAndWritesARepro() {
        player("rec").use { p ->
            p.location = Location.create(3200, 3200, 0)
            Recorder.seen(Packet.WorldspaceWalk(p, 3205, 3201, false))
            Recorder.message(p, "You can't reach that.")
            Recorder.seen(Packet.ContinueOption(p, 232, 3, -1, 0))
            Recorder.seen(Packet.IfAction(p, 155, 0, 762, 4, -1, -1))
            Recorder.seen(Packet.Command(p, "::bank"))
            val r = Recorder.take(p)
            assertEquals(listOf("walk", "dialogue", "button", "command"), r["actions"]!!.map { it["kind"] })
            assertEquals("You can't reach that.", r["messages"]!!.last()["text"]) // after the login's own messages
            assertTrue(r["actions"]!!.all { it["tick"] == GameWorld.ticks })
            val script = Recorder.repro(mapOf("x" to 3200, "y" to 3200), r["actions"]!!, mapOf("x" to 3200, "y" to 3200, "z" to 0), mapOf("x" to 3205, "y" to 3201, "z" to 0))
            assertEquals(listOf("setup", "walk_to", "dialogue_choose", "press_button", "expect"), script.map { it["tool"] })
            assertEquals("2", (script[2]["args"] as Map<*, *>)["option"])
            assertEquals(mapOf("x" to 3205, "y" to 3201, "z" to 0), script.last()["args"])
            assertEquals(listOf("Walk to 3205, 3201.", "Choose option 2.", "Press button 762:4."), Recorder.describe(script))
            // expect holds the saved varps that changed, never the client's own (a replay's session sets those anew)
            val at = mapOf("varps" to mapOf("3500" to 5), "setup" to mapOf("varps" to mapOf("43" to 0)))
            assertEquals(mapOf("varps" to mapOf("43" to 3)), Recorder.expect(at, mapOf("varps" to mapOf("3500" to 1), "setup" to mapOf("varps" to mapOf("43" to 3)))))
        }
    }

    /** A bot's public chat (no packet: it speaks over its head) is in the record of the person beside it. */
    @Test fun aBotsPublicChatIsRecorded() {
        player("hear").use { p ->
            player("bot").use { bot ->
                bot.updateMasks.register(core.game.world.update.flag.EntityFlag.Chat, core.game.world.update.flag.context.ChatMessage(bot, "Selling lobsters", 0, 0))
                assertTrue(Recorder.take(p)["messages"]!!.any { it["kind"] == "chat" && it["text"] == "Selling lobsters" }, "${Recorder.take(p)["messages"]}")
            }
        }
    }

    /** What a random event gives while it runs is left out of a script's expect and listed as its ignore (a mystery box). */
    @Test fun aRandomEventsItemsAreLeftOutOfTheExpect() {
        player("revent").use { p ->
            p.inventory.add(Item(946))
            p.setAttribute(core.game.system.timer.impl.AntiMacro.EVENT_NPC, Any())
            Recorder.tick()
            p.inventory.add(Item(6199))
            Recorder.tick()
            p.removeAttribute(core.game.system.timer.impl.AntiMacro.EVENT_NPC)
            Recorder.tick()
            assertEquals(setOf(6199), Recorder.eventItems(p))
            val after = mapOf("inventory" to listOf(mapOf("id" to 946, "count" to 1), mapOf("id" to 6199, "count" to 1)))
            val script = Recorder.repro(null, emptyList(), mapOf("inventory" to emptyList<Any>()), after, Recorder.eventItems(p))
            assertEquals(mapOf("inventory" to listOf(mapOf("id" to 946, "count" to 1)), "ignore" to listOf(6199)), script.last()["args"])
        }
    }

    /** Live's short buffer leaves Beta's recording as it was: its five minutes, uncapped at 300, messages and commands. */
    @Test fun betaKeepsItsOwnRecordingBesideLivesBuffer() {
        ServerConfigParser.tomlData = Toml(conf).read("[world]\nmanual_tests = true\naction_buffer = true")
        var t = 1_000_000L
        Recorder.now = { t }
        try {
            player("long").use { p ->
                repeat(30) { Recorder.seen(Packet.WorldspaceWalk(p, 3000 + it, 3200, false)) }
                t += 120_000
                repeat(400) { Recorder.seen(Packet.WorldspaceWalk(p, 3100 + it, 3200, false)) }
                Recorder.seen(Packet.Command(p, "::bank"))
                Recorder.message(p, "hello")
                Recorder.tick()
                val r = Recorder.take(p, t - Recorder.KEEP_MS)
                assertEquals(431, r["actions"]!!.size)
                assertEquals("hello", r["messages"]!!.last()["text"])
                assertTrue(r["actions"]!!.none { "n" in it } && Recorder.start(p) == null, "none of live's numbering or snapshots")
            }
        } finally { Recorder.now = System::currentTimeMillis }
    }

    @Test fun noOtherWorldRecords() {
        ServerConfigParser.tomlData = conf
        player("off").use { p ->
            Recorder.seen(Packet.WorldspaceWalk(p, 3205, 3201, false))
            Recorder.message(p, "hello")
            assertTrue(Recorder.take(p).values.all { it.isEmpty() })
        }
    }
}
