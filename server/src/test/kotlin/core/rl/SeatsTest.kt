package core.rl

import TestUtils
import content.minigame.duel.DuelArenaActivity
import content.minigame.duel.DuelRule
import content.minigame.duel.DuelSession
import core.game.activity.ActivityManager
import core.game.global.action.EquipHandler
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationListeners
import content.minigame.stealingcreation.StealingCreationLobby
import content.minigame.stealingcreation.StealingCreationLobbyPlugin
import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import content.system.groupfinder.RlMembers
import core.game.world.GameWorld
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.duel.DuelArenaBots
import platform.bots.minigames.stealingcreation.StealingCreationBots
import platform.rl.DuelMacro
import platform.rl.Seats
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore

/** The Duel Arena's bots fighting through the seat server in their own gear, an act that misses its tick's end played
 *  at the next tick's start, and the scripted fighter whenever the server is slower than that or down. */
class SeatsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ClassScanner.loadContentInterface(EquipHandler())
            ClassScanner.loadContentInterface(MinigameBotsTicker())
            for (c in listOf(StealingCreationLobbyPlugin(), StealingCreationListeners())) ClassScanner.loadContentInterface(c)
            ActivityManager.register(DuelArenaActivity())
        }
    }

    @AfterEach
    fun off() {
        Seats.reset(); Seats.urlOverride = null; Seats.dialOverride.clear(); Seats.shareOverride.clear(); Seats.stageOverride.clear()
        Seats.logOverride = null; metas.clear(); ends.clear()
        MinigameBots.enabledOverride = false
        MinigameBots.countOverride.clear()
        MinigameBots.controllers.forEach { it.clear() }
    }

    /** The last request's rows' meta (seat, policy, new), as the stub read it; every request's; the live log's ends. */
    @Volatile private var meta = ""
    private val metas = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val ends = java.util.concurrent.CopyOnWriteArrayList<String>()

    /** A stub seat server: each row's act read off its masks (melee if open, else ranged, else magic; protect from magic
     *  when open), after [delayMs]; its port, and the server to stop. */
    private fun stub(delayMs: Long = 0, gate: Semaphore? = null): Pair<Int, com.sun.net.httpserver.HttpServer> {
        val heads = DuelMacro.HEADS.values.toList()
        val names = DuelMacro.HEADS.keys.toList()
        val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/act") { ex ->
            val body = ex.requestBody.readAllBytes()
            val b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
            val n = b.int; val k = b.int
            meta = String(body, 8, k)
            metas.add(meta)
            val masks = 8 + k + n * 4 * DuelMacro.sizes.first
            val acts = (0 until n).map { r ->
                var at = masks + r * heads.sum()
                val open = names.zip(heads).associate { (h, w) -> h to (0 until w).map { body[at + it].toInt() == 1 }.also { at += w } }
                val attack = listOf(3, 2, 1).firstOrNull { open["attack"]!![it] } ?: 0
                names.map { h -> when (h) {
                    "attack" -> attack
                    "melee" -> if (attack == 3 && open["melee"]!![1]) 1 else 0
                    "mage" -> if (attack == 1 && open["mage"]!![1]) 1 else 0
                    "prayer" -> if (open["prayer"]!![1]) 1 else 0
                    else -> 0
                } }
            }
            gate?.acquire()
            Thread.sleep(delayMs)
            val out = org.json.simple.JSONValue.toJSONString(mapOf("acts" to acts)).toByteArray()
            ex.sendResponseHeaders(200, out.size.toLong()); ex.responseBody.use { it.write(out) }
        }
        server.createContext("/end") { ex -> ends.add(String(ex.requestBody.readAllBytes())); ex.sendResponseHeaders(200, -1); ex.close() }
        server.start()
        return server.address.port to server
    }

    /** A person's friendly duel with a Duel Arena bot (Prayer 99), as far as the fight's start; the bot. */
    private fun duel(person: Player): MinigameBot {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["duel"] = 1
        person.location = Location(3366, 3271, 0)
        until(100, "a dueller") { DuelArenaBots.bots.size == 1 }
        TestUtils.advanceTicks(3, false)
        val bot = DuelArenaBots.bots.single()
        bot.player.skills.setStaticLevel(Skills.PRAYER, 99); bot.player.skills.setLevel(Skills.PRAYER, 99)
        person.skills.setStaticLevel(Skills.HITPOINTS, 99); person.skills.setLevel(Skills.HITPOINTS, 99)
        DuelArenaActivity.CHALLENGE_OPTION.handler.handle(person, bot.player, "challenge")
        click(person, 640, 18); click(person, 640, 20)
        until(60, "the duel session") { person.getExtension<DuelSession>(DuelSession::class.java) != null }
        until(60, "the rules") { person.interfaceManager.opened?.id == 637 }
        click(person, 637, 83)
        until(60, "the confirmation") { person.interfaceManager.opened?.id == 639 }
        click(person, 639, 35)
        until(60, "the fight") { person.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1 }
        return bot
    }

    /** Until the request on its way is answered (at most 2 s). */
    private fun answered(gate: Semaphore? = null) {
        if (Seats.waiting) gate?.release()
        val t = System.currentTimeMillis()
        while (Seats.waiting && System.currentTimeMillis() - t < 2000) Thread.sleep(1)
        if (gate != null) assertFalse(Seats.waiting, "the stub did not answer")
    }

    /** [ticks] ticks of the duel; with [answered], each tick's request answered before the next tick (a server inside its
     *  tick). Whether the bot hit the person, and whether it prayed against magic (only the stub's choice does). */
    private fun fight(person: Player, bot: MinigameBot, ticks: Int, answered: Boolean, gate: Semaphore? = null, sustain: Int = 0): Pair<Boolean, Boolean> {
        var hit = false; var magic = false
        for (i in 0 until ticks) {
            TestUtils.advanceTicks(1, false)
            if (answered) answered(gate)
            hit = hit || person.skills.lifepoints < 99
            // Exercise the first 21 policy replies even when a high roll would finish the duel early.
            if (i < sustain) person.skills.lifepoints = 99
            magic = magic || bot.player.prayer.get(PrayerType.PROTECT_FROM_MAGIC)
            if (person.getExtension<DuelSession>(DuelSession::class.java) == null) break
        }
        return hit to magic
    }

    @Test
    fun a_duel_bot_fights_through_the_seat_server_with_its_acts() {
        val (port, server) = stub()
        try {
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["duel"] = true
            TestUtils.getMockPlayer("seat-person").use { person ->
                // Given a bot in a duel with the Duel Arena's dial on and a server inside every tick
                val bot = duel(person)
                // the setup's ticks wait on nothing: the request its last tick sent is let come back first
                answered()
                val setup = Seats.late
                // When the duel goes on
                val (hit, magic) = fight(person, bot, 120, answered = true, sustain = 24)
                // Then the bot is stepped with the server's acts: its attack lands and it prays as the stub told it, which
                // the scripted fighter never would against an unarmed person; no step answered in its tick was late
                assertTrue(Seats.steps > 20, "steps ${Seats.metrics()}")
                assertTrue(hit, "the bot never hit the person")
                assertTrue(magic, "the bot never took the stub's protect from magic")
                assertEquals(setup, Seats.late, "late ${Seats.metrics()}")
            }
        } finally { server.stop(0) }
    }

    @Test
    fun a_seated_bot_fights_in_its_own_gear_unforced_with_its_kits_tier() {
        val (port, server) = stub()
        try {
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["duel"] = true
            TestUtils.getMockPlayer("own-person").use { person ->
                // Given a bot in a duel with the Duel Arena's dial on
                val bot = duel(person)
                fight(person, bot, 3, answered = true)
                // Then it is seated in its gear as it stands (no kit named), every spell and special it holds open, no
                // forced engagement, and its rows ask for its kit's wall tier at its competence
                val side = Seats.side(bot.player) ?: fail("the bot is not seated")
                assertEquals("own", side.build.name)
                assertEquals((0 until 13).mapNotNull { bot.player.equipment[it]?.id }, side.build.sets[0])
                assertTrue(side.arms && !side.engage)
                assertTrue(meta.contains("\"${Seats.policy(bot)}\""), meta)
                assertTrue(Seats.policy(bot).matches(Regex("(pure|tribrid|main):(novice|adept|expert|champion)")), Seats.policy(bot))
            }
        } finally { server.stop(0) }
    }

    @Test
    fun a_logged_seat_tells_the_server_its_fights_opponent_gear_and_end() {
        val (port, server) = stub()
        try {
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["duel"] = true; Seats.logOverride = true
            TestUtils.getMockPlayer("log-person").use { person ->
                // Given a seated bot on a world that keeps its play
                val bot = duel(person)
                fight(person, bot, 5, answered = true)
                // When its game records the fight's end
                val id = Seats.side(bot.player)?.let { metas.first { it.contains("\"new\":true") } }
                Seats.record("duel", bot, person, false)
                val t = System.currentTimeMillis(); while (ends.isEmpty() && System.currentTimeMillis() - t < 2000) Thread.sleep(1)
                // Then its first row said whom it fought and in what gear, every row is marked for the log with what became of
                // the act before it (played at the tick's end or, back after it, at the next tick's start), and the end went
                // to the server with its seat and outcome
                assertNotNull(id, "the bot is not seated")
                assertTrue(id!!.contains("\"opp\":\"person\"") && id.contains("\"gear\":{\"sets\"") && id.contains("\"foe_gear\""), id)
                assertTrue(metas.last().contains("\"log\":true") && Regex("\"did\":\"(policy|start)\"").containsMatchIn(metas.last()), metas.last())
                assertEquals(1, ends.size)
                assertTrue(ends[0].contains("\"won\":false") && ends[0].contains("\"seat\":"), ends[0])
                // the duel, still fighting, is resigned (a bot logged out mid-fight takes its foe's session with it)
                bot.player.getExtension<DuelSession>(DuelSession::class.java)?.takeIf { it.fightState == 1 }?.leave(bot.player, 0)
            }
        } finally { server.stop(0) }
    }

    @Test
    fun a_seat_against_a_bench_bot_never_reaches_the_live_log() {
        val (port, server) = stub()
        try {
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["duel"] = true; Seats.logOverride = true
            platform.live.Ladder.benchCharacters.add("log-bench")
            TestUtils.getMockPlayer("log-bench").use { bench ->
                // Given a seated bot on a world that keeps its play, fighting a character that plays a Bench bot
                val bot = duel(bench)
                fight(bench, bot, 5, answered = true)
                // Then the policy plays it, and none of its rows is marked for the log a training arm reads
                assertTrue(metas.isNotEmpty())
                assertTrue(metas.none { it.contains("\"log\":true") }, metas.last())
                bot.player.getExtension<DuelSession>(DuelSession::class.java)?.takeIf { it.fightState == 1 }?.leave(bot.player, 0)
            }
        } finally { server.stop(0); platform.live.Ladder.benchCharacters.remove("log-bench") }
    }

    @Test
    fun an_act_back_after_its_ticks_end_is_played_at_the_next_ticks_start() {
        // Release one reply between ticks. A wall-clock sleep can expire inside a slow tick.
        val gate = Semaphore(0)
        val (port, server) = stub(gate = gate)
        try {
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["duel"] = true
            TestUtils.getMockPlayer("start-person").use { person ->
                // Given a server that answers after each tick's end but before the next tick starts: two ticks without
                // waiting leave a request out across a tick's end, then every answer is let come back between ticks
                val bot = duel(person)
                answered(gate)
                TestUtils.advanceTicks(2, false)
                answered(gate)
                val late = Seats.late
                // When the duel goes on
                val (hit, magic) = fight(person, bot, 120, answered = true, gate = gate, sustain = 24)
                // Then each act is played at the next tick's start (none late, none fought scripted for it) and the bot
                // fights with them: it hits and prays as the stub told it
                assertTrue(Seats.lateStart > 20, "${Seats.metrics()}")
                assertEquals(late, Seats.late, "${Seats.metrics()}")
                assertTrue(hit, "the bot never hit the person")
                assertTrue(magic, "the bot never took the stub's protect from magic")
            }
        } finally { gate.release(); server.stop(0) }
    }

    @Test
    fun a_staged_check_pairs_rl_bots_with_scripted_ones_of_their_own_competence_many_at_once() {
        val (port, server) = stub()
        try {
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["duel"] = true
            Seats.shareOverride["duel"] = 0.5; Seats.stageOverride["duel"] = true
            TestUtils.getMockPlayer("stage-person").use { person ->
                // Given a staged check's crowd of 40, half of it RL, and a person in the lobby (none of whom is challenged here)
                MinigameBots.enabledOverride = true
                for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
                for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
                MinigameBots.countOverride["duel"] = 40
                person.location = Location(3366, 3271, 0)
                // When the bots pair themselves
                val fights = HashMap<MinigameBot, MinigameBot>()
                until(600, "three staged duels") {
                    for (b in DuelArenaBots.bots) {
                        val foe = b.player.getExtension<DuelSession>(DuelSession::class.java)?.takeIf { it.fightState == 1 }?.getOpposite(b.player) ?: continue
                        DuelArenaBots.bots.firstOrNull { it.player === foe }?.let { fights[b] = it }
                    }
                    fights.size >= 6
                }
                // Then the crowd's duels are each an RL bot against a scripted one of the same competence, several at once
                assertTrue(DuelArenaBots.bots.any { Seats.rl(it, "duel") } && DuelArenaBots.bots.any { !Seats.rl(it, "duel") })
                for ((a, b) in fights) {
                    assertNotEquals(Seats.rl(a, "duel"), Seats.rl(b, "duel"), "${a.name} against ${b.name}")
                    assertEquals(a.profile.competence, b.profile.competence, "${a.name} against ${b.name}")
                }
                // the duels still fighting are resigned, as a person would (a bot logged out mid-fight takes its foe's
                // session with it, which the arena never sees: a bot is never retired while it duels)
                for (b in DuelArenaBots.bots) b.player.getExtension<DuelSession>(DuelSession::class.java)?.takeIf { it.fightState == 1 }?.leave(b.player, 0)
            }
        } finally { server.stop(0) }
    }

    @Test
    fun a_slow_server_leaves_the_bot_to_the_scripted_fighter_for_the_ticks_it_misses() {
        val (port, server) = stub(delayMs = 150)
        try {
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["duel"] = true
            TestUtils.getMockPlayer("slow-person").use { person ->
                // Given ticks that run faster than the server answers
                val bot = duel(person)
                val (hit, _) = fight(person, bot, 150, answered = false)
                // Then the answers that miss the next tick's start too are late and dropped, and the bot still fights
                // scripted meanwhile
                assertTrue(Seats.late > 0 && Seats.scripted > Seats.steps, "${Seats.metrics()}")
                assertTrue(hit, "the bot never hit the person")
            }
        } finally { server.stop(0) }
    }

    @Test
    fun a_server_that_is_down_seats_nobody_and_the_duel_goes_on_scripted() {
        Seats.urlOverride = "http://127.0.0.1:1"; Seats.dialOverride["duel"] = true
        TestUtils.getMockPlayer("down-person").use { person ->
            val bot = duel(person)
            val (hit, _) = fight(person, bot, 150, answered = true)
            assertEquals(0L, Seats.steps)
            assertTrue(hit, "the bot never hit the person")
        }
    }

    @Test
    fun a_duels_rules_close_what_they_forbid_and_a_forbidden_choice_is_dropped() {
        val open = DuelMacro.HEADS.mapValues { (_, n) -> List(n) { 1 } }
        val m = Seats.closed(open, setOf(DuelRule.NO_PRAYER, DuelRule.NO_MELEE))
        assertEquals(listOf(1) + List(DuelMacro.HEADS.getValue("prayer") - 1) { 0 }, m["prayer"])
        assertEquals(listOf(1, 1, 1, 0) + List(DuelMacro.HEADS.getValue("attack") - 4) { 1 }, m["attack"])
        assertEquals(listOf(1) + List(DuelMacro.HEADS.getValue("melee") - 1) { 0 }, m["melee"])
        val act = DuelMacro.HEADS.keys.map { when (it) { "attack" -> 3; "melee" -> 1; "prayer" -> 3; "food" -> 1; else -> 0 } }
        val legal = Seats.legal(act, m)
        assertEquals(DuelMacro.HEADS.keys.map { if (it == "food") 1 else 0 }, legal)
    }

    /** A stub seat server for Stealing Creation's rows: each row's act prays against magic where its mask allows, and
     *  nothing else; its port, and the server to stop. */
    private fun scStub(): Pair<Int, com.sun.net.httpserver.HttpServer> {
        val heads = platform.rl.Sc.HEADS.values.toList(); val names = platform.rl.Sc.HEADS.keys.toList()
        val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/act") { ex ->
            val body = ex.requestBody.readAllBytes()
            val b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
            val n = b.int; val k = b.int
            metas.add(String(body, 8, k))
            val masks = 8 + k + n * 4 * platform.rl.Sc.sizes.first
            val acts = (0 until n).map { r ->
                val prayer = masks + r * heads.sum() + heads.take(names.indexOf("prayer")).sum()
                names.map { h -> if (h == "prayer" && body[prayer + 1].toInt() == 1) 1 else 0 }
            }
            val out = org.json.simple.JSONValue.toJSONString(mapOf("acts" to acts)).toByteArray()
            ex.sendResponseHeaders(200, out.size.toLong()); ex.responseBody.use { it.write(out) }
        }
        server.createContext("/end") { ex -> ends.add(String(ex.requestBody.readAllBytes())); ex.sendResponseHeaders(200, -1); ex.close() }
        server.start()
        return server.address.port to server
    }

    @Test
    fun a_stealing_creation_group_member_plays_the_game_through_the_seat_server_and_its_end_is_told() {
        val (port, server) = scStub()
        val idle = GroupFinder.idleBots
        val wasOn = GameWorld.settings?.enable_stealing_creation
        try {
            GameWorld.settings?.enable_stealing_creation = true
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.dialOverride["sc"] = true; Seats.logOverride = true
            RlMembers.targetsOverride = mapOf("sc" to RlMembers.Target("sc", "r21-sc-s1/u00650", "checked"))
            MinigameBots.enabledOverride = true
            for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
            for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
            MinigameBots.countOverride["sc"] = 2
            TestUtils.getMockPlayer("sc-seat-person").use { person ->
                // Given a person leading a Stealing Creation group with RL agents ticked, waiting in the blue pen
                until(100, "the camp's bots") { StealingCreationBots.bots.size == 2 }
                GroupFinder.idleBots = { StealingCreationBots.bots.map { it.player } }
                val g = GroupFinder.create(person, Activities.get("sc")!!, size = 2, kinds = GroupFinder.Kind.RL.bit, first = 0) ?: fail("no group")
                assertEquals(GroupFinder.Kind.RL, GroupFinder.fill(g))
                val member = StealingCreationBots.bots.single { g.member(it.player) != null }
                assertEquals("checked", g.member(member.player)!!.tier, "the window says its policy's label")
                person.location = Location(3127, 3624, 0)
                StealingCreationLobby.blue.add(person)
                // When it climbs into its people's pen (the crowd's fill puts the other bot in red) and the game starts
                until(300, "the member in the blue pen") { member.player in StealingCreationLobby.blue }
                val game = StealingCreationLobby.start()
                until(10, "a row in the game's space") { answered(); metas.any { it.contains("\"space\":\"stealingcreation\"") } }
                var prayed = false
                for (i in 0 until 10) { TestUtils.advanceTicks(1, false); answered(); prayed = prayed || member.player.prayer.get(PrayerType.PROTECT_FROM_MAGIC) }
                // Then it plays on the person's team in its role's kit, every act its policy's: its rows ask for the
                // game's space, and the act that came back (pray against magic) is played
                assertEquals(StealingCreationGame.Team.BLUE, game.teamOf(member.player))
                val kit = platform.rl.Sc.ROLES.roles[StealingCreationBots.rlRole(member)].kit
                assertEquals(kit.stats["Hitpoints"], member.player.skills.getStaticLevel(Skills.HITPOINTS))
                assertTrue(metas.last().contains("\"policy\":\"stealingcreation\""), metas.last())
                assertTrue(prayed, "the policy's act was never played: ${Seats.metrics()} masks ${platform.rl.Sc.live(game)?.let { r -> platform.rl.Sc.masks(r, r.seat(member.player)) }}")
                assertTrue(Seats.steps > 0 && Seats.driven(member.player))
                // and the game's end tells the server its tally and its team's score
                game.end()
                val t = System.currentTimeMillis(); while (ends.none { it.contains("\"gathered\"") } && System.currentTimeMillis() - t < 2000) Thread.sleep(1) // the POST is not waited on
                val end = ends.firstOrNull { it.contains("\"gathered\"") } ?: fail("no end: $ends")
                assertTrue(end.contains("\"team_score\"") && end.contains("\"role\":\"${platform.rl.Sc.ROLES.roles[StealingCreationBots.rlRole(member)].name}\""), end)
                // and it keeps its place for the group's next game: never retired while the group lasts
                assertTrue(StealingCreationBots.committed(member), "a group's member retires between its games")
            }
        } finally {
            server.stop(0)
            GroupFinder.clear(); RlMembers.clear(); GroupFinder.idleBots = idle
            StealingCreationLobby.blue.clear(); StealingCreationLobby.red.clear()
            GameWorld.settings?.enable_stealing_creation = wasOn ?: false
        }
    }

    /** A person's own AI hands its Duel Arena duel to the policy (fight {target: "duel"}): from the fight's start its
     *  character is seated through the seat server under the person's key, with no game dial, and the session ends with
     *  the duel. */
    @Test
    fun a_persons_ai_hands_its_duel_to_the_policy() {
        val (port, server) = stub()
        try {
            Seats.urlOverride = "http://127.0.0.1:$port" // the bots' dial off: the bot fights scripted
            TestUtils.getMockPlayer("ai-person").use { person ->
                platform.agent.Agents.online["ai-person"] = platform.agent.Agent("ai-person", live = true)
                // Given the AI's session, asked for before the duel is set up
                val s = platform.agent.Fights.start("ai-person", "duel", platform.agent.Fights.Until(null, null, null, false))
                assertEquals("waiting for the game to start", s.view()["state"])
                val bot = duel(person)
                // When the duel goes on
                for (i in 0 until 40) { platform.agent.Agents.tick(); TestUtils.advanceTicks(1, false); answered(); if (s.stepped >= 15) break }
                // Then the person's character fights with the server's acts, under its own key, against the bot
                assertTrue(metas.any { it.contains("\"policy\":\"${Seats.PERSON}\"") }, metas.lastOrNull())
                assertEquals("playing", s.view()["state"], "${s.view()}")
                assertEquals(bot.player.username, s.foe)
                assertTrue(s.stepped >= 15, "${s.view()} ${Seats.metrics()}")
                // and when the bot leaves the fight, the session ends with the duel and is recorded
                bot.player.getExtension<DuelSession>(DuelSession::class.java)?.leave(bot.player, 0)
                for (i in 0 until 20) { if (s.done.isDone) break; platform.agent.Agents.tick(); TestUtils.advanceTicks(1, false) }
                assertTrue(s.ended?.startsWith("the duel is over") == true, "${s.view()}")
                assertEquals(1L, platform.agent.Fights.record(person)["Duel Arena"]?.get("sessions"))
            }
        } finally { server.stop(0); platform.agent.Agents.online.remove("ai-person") }
    }

    private fun until(max: Int, what: String, cond: () -> Boolean) {
        for (i in 0 until max) { if (cond()) return; TestUtils.advanceTicks(1, false) }
        fail<Unit>("not within $max ticks: $what")
    }

    private fun click(p: Player, iface: Int, button: Int) {
        PacketProcessor.enqueue(Packet.IfAction(p, 155, 0, iface, button, -1))
        TestUtils.advanceTicks(1, false)
    }
}
