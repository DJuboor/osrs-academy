package core.rl

import TestUtils
import content.area.tzhaar.TzhaarFightPitsPlugin
import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.bountyhunter.CraterType
import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsClock
import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsGameArea
import content.minigame.castlewars.CastleWarsListeners
import content.minigame.castlewars.CastleWarsTeam
import content.minigame.castlewars.CastleWarsWaitingArea
import content.minigame.fistofguthix.FistOfGuthix
import content.minigame.fistofguthix.FogListeners
import content.minigame.fistofguthix.FogLobbyPlugin
import content.minigame.fistofguthix.FogMatch
import content.minigame.fistofguthix.FogWaitingRoomPlugin
import core.game.activity.ActivityManager
import core.game.global.action.EquipHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.impl.WildernessZone
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Fights
import platform.agent.ToolError
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.fistofguthix.FistOfGuthixBots
import platform.rl.Bounty
import platform.rl.Castle
import platform.rl.Fog
import platform.rl.Pit
import platform.rl.Seats
import platform.rl.Wild
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A person's own AI hands its character's Fist of Guthix match, Castle Wars game, Fight Pit round, Bounty Hunter
 *  crater or Wilderness fight to the policy: seated through the seat server in the game's own space while the game
 *  lasts, its acts played, and the session ending with the game. */
class LiveSeatsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            GameWorld.settings?.enable_fist_of_guthix = true
            GameWorld.settings?.enable_castle_wars = true
            ClassScanner.loadContentInterface(EquipHandler())
            for (c in listOf(FogLobbyPlugin(), FogWaitingRoomPlugin(), FogListeners(), CastleWarsClock(), CastleWarsListeners(), CastleWarsWaitingArea(), CastleWarsGameArea()))
                ClassScanner.loadContentInterface(c)
            ZoneBuilder.configure(WildernessZone.getInstance())
        }
    }

    @AfterEach
    fun off() {
        Seats.reset(); Seats.urlOverride = null; Seats.gamesOverride = null
        metas.clear()
    }

    private val metas = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val none = Fights.Until(null, null, null, false)

    /** A stub seat server for one space ([floats] float32 a row, its [heads]): each row's act is [choose]'s of what its
     *  masks open (an option they shut is nothing), the rows answered so far its second argument; its port, and the
     *  server to stop. */
    private fun stub(floats: Int, heads: Map<String, Int>, choose: (Map<String, List<Boolean>>, Int) -> Map<String, Int>): Pair<Int, com.sun.net.httpserver.HttpServer> {
        val names = heads.keys.toList(); val widths = heads.values.toList()
        var answered = 0
        val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/act") { ex ->
            val body = ex.requestBody.readAllBytes()
            val b = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
            val n = b.int; val k = b.int
            metas.add(String(body, 8, k))
            val masks = 8 + k + n * 4 * floats
            val acts = (0 until n).map { r ->
                var at = masks + r * widths.sum()
                val open = names.zip(widths).associate { (h, w) -> h to (0 until w).map { body[at + it].toInt() == 1 }.also { at += w } }
                val want = choose(open, answered++)
                names.map { h -> want[h]?.takeIf { open[h]!![it] } ?: 0 }
            }
            val out = org.json.simple.JSONValue.toJSONString(mapOf("acts" to acts)).toByteArray()
            ex.sendResponseHeaders(200, out.size.toLong()); ex.responseBody.use { it.write(out) }
        }
        server.createContext("/end") { ex -> ex.sendResponseHeaders(200, -1); ex.close() }
        server.start()
        return server.address.port to server
    }

    /** One tick of the world with the AIs' sessions, the request it sent answered, and any teleport landed as a client's
     *  update would. */
    private fun tick(vararg ps: Player) {
        Agents.tick()
        TestUtils.advanceTicks(1, false)
        val t = System.currentTimeMillis(); while (Seats.waiting && System.currentTimeMillis() - t < 2000) Thread.sleep(1)
        for (p in ps) p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun strong(p: Player) {
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.skills.updateCombatLevel()
        p.equipment.replace(Item(Items.ABYSSAL_WHIP_4151), 3)
    }

    /** [name]'s mock character with its AI's agent online, a server stub for [space] its world's seat server. */
    private fun handed(name: String, port: Int, space: String, body: (Player) -> Unit) {
        Seats.urlOverride = "http://127.0.0.1:$port"; Seats.gamesOverride = setOf(space)
        TestUtils.getMockPlayer(name).use { p ->
            Agents.online[name] = Agent(name, live = true)
            try { strong(p); body(p) } finally { Agents.online.remove(name) }
        }
    }

    private fun rows(space: String) = metas.count { it.contains("\"space\":\"$space\"") && it.contains("\"policy\":\"$space\"") }

    @Test
    fun a_fist_of_guthix_match_is_played_by_the_policy_as_the_hunter_and_as_the_hunted() {
        // the hunted: to the dispenser, a stone taken and wielded; the hunter (those shut): a melee attack
        val (port, server) = stub(Fog.sizes.first, Fog.HEADS) { open, _ -> mapOf("fog" to (listOf(1, 2).firstOrNull { open.getValue("fog")[it] } ?: 0), "move" to 11, "attack" to 3, "melee" to 1, "prayer" to 1) }
        try {
            handed("fog-ai", port, "fog") { p -> TestUtils.getMockPlayer("fog-foe").use { o ->
                // Given a world whose seat server does not serve the game: the hand-off is refused, nothing sent
                Seats.gamesOverride = emptySet()
                assertThrows(ToolError::class.java) { Fights.start("fog-ai", "Fist of Guthix", none) }
                Seats.gamesOverride = setOf("fog")
                // Given the AI's session, asked for in the waiting room, and a match of two short rounds
                strong(o); for (q in listOf(p, o)) q.location = FistOfGuthix.WAITING_ARRIVAL
                val s = Fights.start("fog-ai", "Fist of Guthix", none)
                assertEquals("waiting for the game to start", s.view()["state"])
                val m = FogMatch(p, o, 40, 300)
                m.start()
                // When the match is played out
                var attacked = false
                for (i in 0 until 300) {
                    tick(p, o)
                    attacked = attacked || p.properties.combatPulse.let { it.isAttacking && it.getVictim() === o }
                    if (s.done.isDone) break
                }
                // Then its rows went out in the game's space, the hunter's turn attacked the hunted, the hunted's took a
                // stone, wielded it and gathered, and the session ended with the match, won on charges
                assertTrue(rows("fog") > 0, metas.lastOrNull())
                assertTrue(attacked, "the hunter never attacked: ${s.view()} ${Seats.metrics()}")
                assertTrue(m.charges(p) > 0, "the hunted gathered nothing: ${s.view()} ${Seats.metrics()}")
                assertEquals("the match is over: won", s.ended, "${s.view()}")
                assertEquals(o.username, s.foe)
                assertTrue(s.stepped > 20, "${s.view()}")
                assertEquals(1L, Fights.record(p)["Fist of Guthix"]?.get("won"))
            } }
        } finally { server.stop(0) }
    }

    @Test
    fun a_fist_of_guthix_bot_plays_its_match_by_the_policy_and_its_result_goes_to_the_live_check() {
        val (port, server) = stub(Fog.sizes.first, Fog.HEADS) { open, _ -> mapOf("fog" to (listOf(1, 2).firstOrNull { open.getValue("fog")[it] } ?: 0), "move" to 11, "attack" to 3, "melee" to 1, "prayer" to 1) }
        val log = java.io.File("data/logs/rl-seats.jsonl"); val before = if (log.exists()) log.length() else 0L
        try {
            ClassScanner.loadContentInterface(platform.bots.minigames.MinigameBotsTicker())
            MinigameBots.enabledOverride = true
            for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
            for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
            MinigameBots.countOverride["fog"] = 2
            for (i in 0 until 100) { if (FistOfGuthixBots.bots.size == 2) break; TestUtils.advanceTicks(1, false) }
            val (a, b) = FistOfGuthixBots.bots.map { it.player }
            // Given the game's RL bots on (rl_bots_fog, every bot of it) and a seat server that serves its space
            Seats.urlOverride = "http://127.0.0.1:$port"; Seats.gamesOverride = setOf("fog"); Seats.dialOverride["fog"] = true
            for (q in listOf(a, b)) q.location = FistOfGuthix.WAITING_ARRIVAL
            val m = FogMatch(a, b, 40, 300)
            m.start()
            // When the two bots play the match out
            var driven = false
            for (i in 0 until 700) { tick(a, b); driven = driven || (Seats.driven(a) && Seats.driven(b)); if (m.phase == FogMatch.Phase.OVER) break }
            // Then both played it by the policy, their rows in the game's space, and each one's result went to the game's
            // live check: its charges, the other's, and that it met another RL bot
            assertTrue(driven && rows("fog") > 0, "never seated: ${Seats.metrics()}")
            assertEquals(FogMatch.Phase.OVER, m.phase, "the match never ended: ${Seats.metrics()}")
            val lines = log.readText().substring(before.toInt()).lines().filter { it.contains("\"fog_match\"") }
            assertEquals(2, lines.size, lines.toString())
            assertTrue(lines.all { it.contains("\"game\":\"fog\"") && it.contains("\"foe_rl\":true") && it.contains("\"charges\"") }, lines.toString())
        } finally {
            server.stop(0)
            Seats.dialOverride.clear()
            MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); MinigameBots.controllers.forEach { it.clear() }
        }
    }

    @Test
    fun a_castle_wars_game_is_played_by_the_policy_from_its_respawn_room_to_the_games_end() {
        val (port, server) = stub(Castle.sizes.first, Castle.HEADS) { _, _ -> mapOf("walk" to 11, "prayer" to 1) }
        fun enter(p: Player, portal: Int, at: Location) {
            p.location = Location(2442, 3090, 0)
            val handler = InteractionListeners.get(portal, IntType.SCENERY.ordinal, "enter") ?: fail("no portal handler")
            p.setAttribute("interact:option", "enter")
            handler.invoke(p, Scenery(portal, at))
            tick(p)
        }
        val (wait, game) = CastleWarsGame.waitTicks to CastleWarsGame.gameTicks
        try {
            CastleWarsGame.waitTicks = 5; CastleWarsGame.gameTicks = 80; CastleWarsGame.reset()
            handed("cw-ai", port, "castlewars") { p -> TestUtils.getMockPlayer("cw-foe").use { o ->
                // Given the two in their waiting rooms through the portals (the whip stays: no hat, no cape), the AI's
                // session asked for there
                strong(o)
                enter(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0))
                enter(o, CastleWars.joinGuthixTeamPortal, Location(2438, 3089, 0))
                assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.waitingTeamOf(p), "${p.location}")
                Fights.gameWait = 2 // shorter than the room's wait: in the game's own waiting room the session waits on
                val s = Fights.start("cw-ai", "Castle Wars", none)
                // When the game starts and is played to its clock's end
                val room = CastleWarsTeam.SARADOMIN.respawnRoom
                var began = false; var left = false; var prayed = false
                for (i in 0 until 200) {
                    tick(p, o)
                    began = began || (CastleWarsGame.running && room.insideBorder(p.location))
                    left = left || (began && CastleWarsGame.running && !room.insideBorder(p.location))
                    prayed = prayed || p.prayer.get(PrayerType.PROTECT_FROM_MAGIC)
                    if (s.done.isDone) break
                }
                // Then it was seated in the game's space from its respawn room, prayed and
                // set off for the other side's standard through its room's barrier, and the session ended with the game
                assertTrue(began, "the game never took it to its respawn room: ${p.location}")
                assertTrue(rows("castlewars") > 0, metas.lastOrNull())
                assertTrue(prayed, "the policy's act was never played: ${s.view()} ${Seats.metrics()}")
                assertTrue(left, "it never left its respawn room: ${p.location} ${s.view()} ${Seats.metrics()}")
                assertEquals("the game is over: drawn", s.ended, "${s.view()}")
                assertEquals(1L, Fights.record(p)["Castle Wars"]?.get("drawn"))
            } }
        } finally { server.stop(0); Fights.gameWait = Fights.GAME_WAIT_TICKS; CastleWarsGame.waitTicks = wait; CastleWarsGame.gameTicks = game; CastleWarsGame.reset() }
    }

    @Test
    fun a_fight_pit_round_is_played_by_the_policy_until_it_is_the_last_one_standing() {
        val (port, server) = stub(Pit.sizes.first, Pit.HEADS) { _, _ -> mapOf("attack" to 3, "melee" to 1, "prayer" to 1) }
        try {
            Pit.ready()
            handed("pit-ai", port, "pit") { p -> TestUtils.getMockPlayer("pit-a").use { a -> TestUtils.getMockPlayer("pit-b").use { b ->
                // Given the AI's session asked for at the pit, and a round of three with the fight called
                for (q in listOf(p, a, b)) { strong(q); q.location = Pit.OUTSIDE; q.setAttribute("fight_pits", true) }
                val s = Fights.start("pit-ai", "Fight Pit", none)
                TzhaarFightPitsPlugin.academyRound(listOf(p, a, b))
                // When the round is fought
                var attacked = false; var prayed = false
                for (i in 0 until 30) {
                    tick(p, a, b)
                    attacked = attacked || p.properties.combatPulse.let { it.isAttacking && (it.getVictim() === a || it.getVictim() === b) }
                    prayed = prayed || p.prayer.get(PrayerType.PROTECT_FROM_MAGIC)
                }
                // Then it is seated in the pit's space, prays and attacks one of the others
                assertTrue(rows("pit") > 0, metas.lastOrNull())
                assertEquals("playing", s.view()["state"], "${s.view()}")
                assertTrue(prayed && attacked, "prayed $prayed attacked $attacked: ${s.view()} ${Seats.metrics()}")
                // and when the others are out it has won: the session ends with the round
                val pit = ActivityManager.getActivity("fight pits") as TzhaarFightPitsPlugin
                pit.removeFromBattle(a); pit.removeFromBattle(b)
                for (i in 0 until 10) { if (s.done.isDone) break; tick(p, a, b) }
                assertEquals("the round is over: won", s.ended, "${s.view()}")
                pit.removeFromBattle(p)
            } } }
        } finally { server.stop(0) }
    }

    @Test
    fun a_bounty_hunter_crater_is_played_by_the_policy_against_its_target_until_it_leaves_by_the_portal() {
        // pray where it came in, beside a portal, then out by it
        val (port, server) = stub(Bounty.sizes.first, Bounty.HEADS) { _, n -> if (n < 12) mapOf("prayer" to 1) else mapOf("bounty" to 1) }
        try {
            Bounty.ready()
            handed("bh-ai", port, "bounty") { p -> TestUtils.getMockPlayer("bh-foe").use { o ->
                // Given the two in the high crater, each the other's target, and the AI's session asked for inside
                strong(o)
                val act = Bounty.activity(CraterType.HIGH_LEVEL)
                act.enterCrater(p); act.enterCrater(o)
                for (i in 0 until 5) { tick(p, o); if (act.entry(p) != null && act.entry(o) != null) break }
                val mine = act.entry(p) ?: fail("the crater never took it: ${p.location}")
                mine.target = o; act.entry(o)!!.hunter = p
                val s = Fights.start("bh-ai", "Bounty Hunter", none)
                // When the crater is played
                var prayed = false
                for (i in 0 until 60) { tick(p, o); prayed = prayed || p.prayer.get(PrayerType.PROTECT_FROM_MAGIC); if (s.done.isDone) break }
                // Then it was seated in the crater's space against its target, prayed, and left as the game lets it: by
                // the portal's Exit, which ended the session
                assertTrue(rows("bounty") > 0, metas.lastOrNull())
                assertEquals(o.username, s.foe, "${s.view()}")
                assertTrue(prayed, "the policy's act was never played: ${s.view()} ${Seats.metrics()}")
                assertEquals("you left the crater", s.ended, "${s.view()} at ${p.location}, portals ${Bounty.portals[CraterType.HIGH_LEVEL]?.sortedBy { it.getDistance(p.location) }?.take(2)}")
                assertNull(p.getExtension<BountyHunterActivity>(BountyHunterActivity::class.java)?.entry(p))
            } }
        } finally { server.stop(0) }
    }

    @Test
    fun a_wilderness_fight_is_played_by_the_policy_against_its_attacker_and_never_logs_out() {
        var logout = false
        val (port, server) = stub(Wild.sizes.first, Wild.HEADS) { open, _ -> logout = logout || open.getValue("wild")[6]; mapOf("attack" to 3, "melee" to 1, "prayer" to 1) }
        val pvp = GameWorld.settings!!.wild_pvp_enabled
        try {
            GameWorld.settings!!.wild_pvp_enabled = true
            handed("wild-ai", port, "wild") { p -> TestUtils.getMockPlayer("wild-foe").use { o ->
                // Given the two at level 11 of the Wilderness, off the task's stretch, the other attacking, and the AI's
                // session asked for there
                strong(o)
                // This case needs both fighters alive for the exit. Keep the 30 combat ticks reproducible.
                platform.rl.Rolls.group(listOf(p, o), 0L, 0)
                for (q in listOf(p, o)) { q.location = Location.create(3100, 3600, 0); q.skullManager.isWilderness = true; q.skullManager.level = 11 }
                o.location = Location.create(3101, 3600, 0)
                tick(p, o)
                o.properties.combatPulse.attack(p)
                val s = Fights.start("wild-ai", "Wilderness", none)
                // When the fight goes on
                var prayed = false; var fought = false
                for (i in 0 until 30) {
                    tick(p, o)
                    prayed = prayed || p.prayer.get(PrayerType.PROTECT_FROM_MAGIC)
                    fought = fought || p.properties.combatPulse.let { it.isAttacking && it.getVictim() === o }
                }
                // Then it was seated in the Wilderness's space against its attacker, prayed and fought back, with the
                // log out shut on every row
                assertTrue(rows("wild") > 0, metas.lastOrNull())
                assertEquals(o.username, s.foe, "${s.view()}")
                assertTrue(prayed && fought, "prayed $prayed fought $fought: ${s.view()} ${Seats.metrics()}")
                assertFalse(logout, "a person's seat was offered the log out")
                // and out of the Wilderness the session ends
                o.properties.combatPulse.stop(); p.properties.combatPulse.stop()
                p.location = Wild.LOBBY
                // the session sees the way out on a tick it processes, which waits on the seat server's round trip in
                // wall time: ticked until its end lands, within a bound
                val by = System.currentTimeMillis() + 15_000
                while (s.ended == null && System.currentTimeMillis() < by) tick(p, o)
                assertEquals("you are out of the Wilderness", s.ended, "${s.view()}")
            } }
        } finally { server.stop(0); GameWorld.settings!!.wild_pvp_enabled = pvp }
    }
}
