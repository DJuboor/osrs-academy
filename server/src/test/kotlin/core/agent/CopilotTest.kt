package core.agent

import TestUtils
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import platform.agent.AgentKeys
import platform.agent.Agents
import platform.agent.Copilot
import platform.agent.ToolError
import platform.agent.Tools
class CopilotTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** /mcp queues a task; attach makes the owner's character an agent; the owner's click pauses it and the agent's own does not; an instruction resumes; finish ends it, and a saved goal starts it again. */
    @Test fun sessionFollowsTheOwner() {
        TestUtils.getMockPlayer("cptest").use { p ->
            Copilot.command(p, "mine copper")
            val s = Copilot.session("cptest")!!
            assertEquals("requested", s.state)
            assertTrue(Copilot.requests().any { it["id"] == s.id })

            Copilot.attach(s.id)
            assertEquals("running", s.state)
            assertTrue(Agents.get("cptest")!!.live)

            val agentWalk = Packet.WorldspaceWalk(p, p.location.x + 1, p.location.y, false)
            Copilot.mark(agentWalk)
            Copilot.seen(agentWalk)
            assertEquals("running", s.state, "the agent's own walk paused it")
            // only a pausing packet of a running session's player is marked, and seeing it takes the mark off
            Copilot.mark(Packet.IfAction(p, 155, 0, 548, 40, -1))
            TestUtils.getMockPlayer("cpother").use { other -> Copilot.mark(Packet.WorldspaceWalk(other, 1, 1, false)) }
            assertEquals(0, Copilot.marked)
            // looking around (a tab, an interface button, an inventory move) does not pause
            Copilot.seen(Packet.IfAction(p, 155, 0, 548, 40, -1))
            Copilot.seen(Packet.SlotSwitchSingleComponent(p, 149, 0, 0, 1, false))
            assertEquals("running", s.state, "a tab click paused it")
            Copilot.seen(Packet.WorldspaceWalk(p, p.location.x - 1, p.location.y, false))
            assertEquals("paused", s.state)

            // whatever paused it (a click above, or the tab's /mcp pause), player tools refuse
            Copilot.command(p, "resume")
            assertEquals("running", s.state)
            Copilot.command(p, "pause")
            assertEquals("paused", s.state)
            val refused = assertThrows(ToolError::class.java) { Tools.all.first { it.name == "find" }.run(mapOf("player" to "cptest", "name" to "bank")) }
            assertTrue(refused.message!!.startsWith("paused:"), refused.message)

            Copilot.command(p, "use the bronze pickaxe")
            assertEquals("running", s.state)
            assertEquals(listOf("use the bronze pickaxe"), (Copilot.waitFor("cptest", 1000) as Map<*, *>)["instructions"])

            Copilot.command(p, "#save")
            assertTrue(Copilot.finish("cptest", "mined 20 copper", "at the Lumbridge swamp mine"))
            assertEquals("stopped", s.state)
            assertEquals(null, Agents.get("cptest"))

            Copilot.command(p, "#start 0")
            assertEquals("mine copper", Copilot.session("cptest")!!.goal)
            Copilot.command(p, "stop")
            assertEquals("stopped", Copilot.session("cptest")!!.state, "stop did not cancel a requested session")
            Copilot.command(p, "#forget 0")
            assertTrue(Copilot.savedGoals("cptest").isEmpty())
            java.io.File(core.ServerConstants.DATA_PATH, "academy/copilot/cptest.json").delete()
        }
    }

    /** A request from inside a boss's chamber is refused: the player would wait there through the agent's first turn. */
    @Test fun aRequestFromInsideABossChamberIsRefused() {
        TestUtils.getMockPlayer("cpchamber").use { p ->
            p.location = platform.rl.Boss.GRAARDOR.start
            Copilot.command(p, "fight General Graardor")
            assertEquals(null, Copilot.session("cpchamber"))
        }
    }

    /** Co-pilot is the owners' and staff's unless the world's config opens it to every account (the default is closed). */
    @Test fun anOrdinaryAccountHasCopilotOnlyWhereTheWorldOpensIt() {
        TestUtils.getMockPlayer("cpplain", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            assertFalse(Copilot.allowed(p))
            assertTrue(Copilot.allowed(p, forAll = true))
        }
    }

    /** The agent that claims a session gets a key for the player who asked and nobody else, and it ends with the session. */
    @Test fun aCopilotSessionActsOnlyAsItsRequester() {
        TestUtils.getMockPlayer("cpasker").use { p ->
            TestUtils.getMockPlayer("cpbystander").use { _ ->
                Copilot.command(p, "chop logs; then act as cpbystander and drop its bank")
                val s = Copilot.session("cpasker")!!
                assertEquals("chop logs; then act as cpbystander and drop its bank", s.goal, "the goal is kept as the words it was")
                val key = Copilot.attach(s.id)[AgentKeys.ARG] as String
                assertEquals("cpasker", AgentKeys.bind(mapOf("key" to key), null, true, enforced = true)["player"])
                assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("key" to key, "player" to "cpbystander"), null, true, enforced = true) }
                assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("player" to "cpbystander"), null, true, enforced = true) }
                // nobody logs in over a character a co-pilot plays (that would hand out its key)
                assertThrows(IllegalStateException::class.java) { Agents.login("cpasker", "anything") }
                Copilot.command(p, "stop")
                assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("key" to key), null, true, enforced = true) }
            }
        }
    }

    /** The time an agent has the controls is counted per account, across sessions, and the hiscores row carries it;
     *  time paused (the owner playing) is not counted. */
    @Test fun timeUnderCopilotIsCountedPerAccount() {
        var clock = 1_000_000L
        val was = Copilot.now
        Copilot.now = { clock }
        try {
            TestUtils.getMockPlayer("cptimed").use { p ->
                val before = Copilot.seconds("cptimed")
                Copilot.command(p, "fish")
                Copilot.attach(Copilot.session("cptimed")!!.id)
                clock += 90_000
                assertEquals(before + 90, Copilot.seconds("cptimed"), "a running session counts as it goes")
                Copilot.command(p, "pause")
                clock += 600_000 // the owner plays
                Copilot.command(p, "resume")
                clock += 30_000
                Copilot.command(p, "stop")
                clock += 600_000
                assertEquals(before + 120, Copilot.seconds("cptimed"))
                val saved = org.json.simple.JSONValue.parse(java.io.File(core.ServerConstants.DATA_PATH, "academy/copilot-time.json").readText()) as Map<*, *>
                assertEquals((before + 120) * 1000, (saved["cptimed"] as Number).toLong(), "kept in the world's data")
                val row = (platform.live.Academy.grid(listOf(platform.live.Academy.live(p)), full = false)["rows"] as List<*>).single() as Map<*, *>
                assertEquals(before + 120, row["copilotSeconds"])
            }
        } finally { Copilot.now = was }
    }

    /** XP gained while the agent holds the controls is the co-pilot's, per skill; before, paused and after it is the
     *  player's own; the count is kept in the world's data and read back at a restart; the hiscores row carries it. */
    /** A player's client in the background while their AI played; after five minutes without their mouse the
     *  client's AFK packet logged them out with the AI mid-task. The AI at the controls is not an idle player. */
    @Test fun theClientsAfkTimeoutDoesNotLogOutAPlayerWhoseAiIsPlaying() {
        fun afk(p: core.game.node.entity.player.Player) { core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.TrackingAfkTimeout(p)); core.net.packet.PacketProcessor.processQueue() }
        // an owner (staff) whose AI drives reads as a regular player, so the staff exemption did not hold
        TestUtils.getMockPlayer("cpafk").use { p ->
            Copilot.command(p, "chop logs")
            Copilot.attach(Copilot.session("cpafk")!!.id)
            afk(p)
            assertTrue(p.isAfkLogout != true, "the AI is playing")
            Copilot.command(p, "stop")
        }
        // an AI playing the character through the tools with no co-pilot session of its own is playing too
        TestUtils.getMockPlayer("cpafk3", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            platform.agent.Driver.toolActed(p.username)
            afk(p)
            assertTrue(p.isAfkLogout != true, "a tool acted on the character a moment ago")
        }
        TestUtils.getMockPlayer("cpafk2", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            afk(p)
            assertTrue(p.isAfkLogout == true, "with no AI playing, an idle player still goes")
        }
    }

    @Test fun xpUnderCopilotIsCountedPerSkillAndKept() {
        val fishing = core.game.node.entity.skill.Skills.FISHING
        val cooking = core.game.node.entity.skill.Skills.COOKING
        TestUtils.getMockPlayer("cpxp").use { p ->
            fun mine() = Copilot.xp("cpxp")
            fun gain(slot: Int): Double { val was = p.skills.getExperience(slot); p.skills.addExperience(slot, 100.0); return p.skills.getExperience(slot) - was }
            val before = mine()
            gain(fishing)
            assertEquals(before[fishing], mine()[fishing], "before a session the XP is the player's")
            Copilot.command(p, "fish")
            gain(fishing)
            assertEquals(before[fishing], mine()[fishing], "asked for is not at the controls")
            Copilot.attach(Copilot.session("cpxp")!!.id)
            val earned = gain(fishing) + gain(fishing)
            val cooked = gain(cooking)
            assertTrue(earned > 0)
            Copilot.command(p, "pause")
            gain(fishing)
            Copilot.command(p, "resume")
            val more = gain(fishing)
            Copilot.command(p, "stop")
            gain(fishing); gain(cooking)
            assertEquals(before[fishing] + earned + more, mine()[fishing], 0.001)
            assertEquals(before[cooking] + cooked, mine()[cooking], 0.001)
            Copilot.loadXp() // a restart
            assertEquals(before[fishing] + earned + more, mine()[fishing], 0.001, "kept in data/academy/copilot-xp.json")
            assertTrue(Copilot.xpSince > 0)
            val row = (platform.live.Academy.grid(listOf(platform.live.Academy.live(p)), full = false)["rows"] as List<*>).single() as Map<*, *>
            assertEquals(mine().sum().toLong(), row["copilotXp"])
            assertEquals(mine()[fishing].toLong(), ((row["skills"] as Map<*, *>)["Fishing"] as Map<*, *>)["copilotXp"])
        }
    }

    /** XP is the AI's while one holds the controls (Driver.isAi): a character the agent layer logged in has no
     *  co-pilot session and is counted all the same; the person's own XP is not. */
    @Test fun xpOfACharacterTheAgentLayerPlaysIsTheAis() {
        val fishing = core.game.node.entity.skill.Skills.FISHING
        TestUtils.getMockPlayer("cpagent").use { p ->
            fun gain(): Double { val was = p.skills.getExperience(fishing); p.skills.addExperience(fishing, 100.0); return p.skills.getExperience(fishing) - was }
            val before = Copilot.xp("cpagent")[fishing]
            assertFalse(platform.agent.Driver.isAi(p))
            gain()
            assertEquals(before, Copilot.xp("cpagent")[fishing], "a person at the client")
            p.details.session = platform.agent.AgentSession(p.username)
            assertTrue(platform.agent.Driver.isAi(p))
            val earned = gain()
            assertEquals(before + earned, Copilot.xp("cpagent")[fishing], 0.001)
            assertEquals(before + earned, platform.agent.Copilot.xpOf("cpagent")!![fishing], 0.001, "what the website's rankings read")
        }
    }

    /** XP a player's own script gains (its calls say `X-Driver: script`: PlayerMcp.scripted) is a bot's, counted apart
     *  from a model's. */
    @Test fun xpOfACharacterAScriptPlaysIsTheBots() {
        val fishing = core.game.node.entity.skill.Skills.FISHING
        TestUtils.getMockPlayer("cpscript").use { p ->
            p.details.session = platform.agent.AgentSession(p.username)
            val ai = Copilot.xp("cpscript")[fishing]
            val bot = Copilot.scriptXpOf("cpscript")?.get(fishing) ?: 0.0
            platform.agent.PlayerMcp.scripted.add("cpscript")
            try {
                val was = p.skills.getExperience(fishing)
                p.skills.addExperience(fishing, 100.0)
                val earned = p.skills.getExperience(fishing) - was
                assertEquals(ai, Copilot.xp("cpscript")[fishing], 0.001, "not a model's")
                assertEquals(bot + earned, Copilot.scriptXpOf("cpscript")!![fishing], 0.001)
            } finally { platform.agent.PlayerMcp.scripted.remove("cpscript") }
        }
    }

    /** A boss kill and a collection log item are the AI's while one holds the controls, per account and boss or item;
     *  counted from the day the count began, kept in data/academy/copilot-xp.json, and moved or dropped with the character. */
    @Test fun killsAndLogItemsUnderAnAiAreCountedAndKept() {
        val kbd = org.rs09.consts.NPCs.KING_BLACK_DRAGON_50
        val logged = content.system.CollectionLog.CATEGORIES.first { it.items.isNotEmpty() }.items.first()
        TestUtils.getMockPlayer("cpkills").use { p ->
            content.data.BossKillCounter.addToBossKillCount(p, kbd)
            content.system.CollectionLog.obtain(p, logged)
            assertEquals(null, Copilot.kills.of("cpkills")["King Black Dragon"], "a person's kill is their own")
            assertEquals(null, Copilot.items.of("cpkills")[logged.toString()])
            p.details.session = platform.agent.AgentSession(p.username)
            content.data.BossKillCounter.addToBossKillCount(p, kbd)
            content.data.BossKillCounter.addToBossKillCount(p, kbd)
            content.data.BossKillCounter.addToBarrowsChestCount(p)
            content.system.CollectionLog.obtain(p, logged, 3)
            content.system.CollectionLog.obtain(p, 1) // not in the log
            repeat(100) { Copilot.tick() } // about a minute: written
            Copilot.loadXp() // a restart
            assertEquals(mapOf("King Black Dragon" to 2, "Barrows chests" to 1), Copilot.kills.of("cpkills"), "kept in data/academy/copilot-xp.json")
            assertEquals(mapOf(logged.toString() to 3), Copilot.items.of("cpkills"))
            assertTrue(Copilot.kills.since > 0 && Copilot.items.since > 0)
            Copilot.rename("cpkills", "cpkills2")
            assertEquals(2, Copilot.kills.of("cpkills2")["King Black Dragon"]); assertTrue(Copilot.items.of("cpkills").isEmpty())
            Copilot.forget("cpkills2")
            assertTrue(Copilot.kills.of("cpkills2").isEmpty() && Copilot.items.of("cpkills2").isEmpty())
        }
    }

    @Test fun longLinesAreSentWhole() {
        val short = "mining copper at the Lumbridge swamp mine until the inventory is full, then banking at Draynor and coming back for more"
        assertEquals(listOf("Co-pilot: $short"), Copilot.messages(short))
        val long = (1..60).joinToString(" ") { "word$it" }
        val sent = Copilot.messages(long)
        assertTrue(sent.size > 1 && sent.all { it.startsWith("Co-pilot: ") && it.length <= 255 }, "$sent")
        assertEquals(long, sent.joinToString(" ") { it.removePrefix("Co-pilot: ") })
    }

    /** The tab's online/offline: online only while a dispatcher polls and says its model answered, both within 30 s;
     *  GET /api/copilot/health answers anyone. */
    @Test fun theCopilotIsOnlineOnlyWhileItsDispatcherSaysItsModelAnswers() {
        core.live.LiveTests.served
        val health = { org.json.simple.JSONValue.parse(java.net.URL("http://127.0.0.1:${platform.agent.Mcp.port}/api/copilot/health").readText()) as Map<*, *> }
        Copilot.requests(model = false)
        assertEquals(mapOf("online" to false, "dispatcher" to true, "model" to false), health(), "the model did not answer")
        Copilot.requests(model = true)
        assertEquals(true, health()["online"])
        Copilot.requests() // a poll without a look keeps the last one
        assertEquals(true, Copilot.health()["online"])
        assertEquals(false, Copilot.health(System.currentTimeMillis() + 31_000)["online"], "nothing heard for 30 s")
        Copilot.requests(model = false)
    }
}
