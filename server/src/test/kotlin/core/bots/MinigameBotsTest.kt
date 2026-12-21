package core.bots

import TestUtils
import content.scenery.DoorManagingPlugin
import content.scenery.LadderManagingPlugin
import content.minigame.castlewars.*
import content.minigame.stealingcreation.StealingCreationDialogues
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationListeners
import content.minigame.stealingcreation.StealingCreationLobby
import content.minigame.stealingcreation.StealingCreationLobbyPlugin
import core.game.global.action.EquipHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.ClassScanner
import core.game.activity.ActivityManager
import content.minigame.duel.DuelArenaActivity
import content.minigame.duel.DuelSession
import content.minigame.clanwars.CWChallengeOption
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsChallengeRoom
import content.minigame.clanwars.ClanWarsArena
import content.minigame.clanwars.ClanWarsSetup
import core.game.system.communication.ClanRepository
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import platform.bots.minigames.clanwars.ClanWarsBots
import platform.bots.minigames.clanwars.CwarRole
import platform.bots.minigames.duel.DuelArenaBots
import platform.bots.minigames.bountyhunter.BountyHunterBots
import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.bountyhunter.CraterType
import platform.agent.nav.Nav
import platform.agent.nav.NavTicker
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.castlewars.CastleWarsBots
import platform.bots.minigames.soulwars.SoulWarsBots
import content.minigame.soulwars.SoulWarsClock
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsGameArea
import content.minigame.soulwars.SoulWarsListeners
import content.minigame.soulwars.SoulWarsTeam
import content.minigame.soulwars.SoulWarsWaitingArea
import platform.bots.minigames.stealingcreation.ScCombat
import platform.bots.minigames.stealingcreation.ScRole
import platform.bots.minigames.stealingcreation.ScStyle
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreation.Kind
import platform.bots.minigames.stealingcreation.StealingCreationBots
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestMethodOrder

/** The minigame bots fill a game around one person and play it through, with the games' own rules judging them. */
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class MinigameBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            GameWorld.settings?.enable_stealing_creation = true
            GameWorld.settings?.enable_castle_wars = true
            ClassScanner.definePlugins(DoorManagingPlugin(), LadderManagingPlugin())
            // the familiars the Clan Wars bots carry
            ClassScanner.definePlugins(content.skill.summoning.SteelTitanNPC(), content.skill.summoning.IronTitanNPC(), content.skill.summoning.DreadfowlNPC())
            for (content in listOf(StealingCreationLobbyPlugin(), StealingCreationListeners(), StealingCreationDialogues(), EquipHandler(),
                    CastleWarsClock(), CastleWarsListeners(), CastleWarsWaitingArea(), CastleWarsGameArea(), CastleWarsCatapult(),
                    SoulWarsClock(), SoulWarsListeners(), SoulWarsWaitingArea(), SoulWarsGameArea(),
                    NavTicker(), MinigameBotsTicker()))
                ClassScanner.loadContentInterface(content)
            ActivityManager.register(DuelArenaActivity())
            ActivityManager.register(BountyHunterActivity())
            ActivityManager.register(ClanWarsActivityPlugin())
            ClassScanner.definePlugin(ClanWarsChallengeRoom())
            // the planner over Castle Wars (the arena and the tunnels and rooms under it)
            Nav.init(listOf(9520, 9620, 9876))
        }
    }

    @AfterEach
    fun off() {
        MinigameBots.enabledOverride = false
        MinigameBots.countOverride.clear()
        MinigameBots.controllers.forEach { it.clear() }
    }

    /** Bots for [key] only: the other games' controllers stay empty while a person is near them from another test. */
    private fun only(key: String, n: Int) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0 // the crowds beside the games and Trouble Brewing have keys of their own
        MinigameBots.countOverride[key] = n
    }

    private fun until(max: Int, what: String, cond: () -> Boolean): Int {
        for (i in 0 until max) { if (cond()) return i; TestUtils.advanceTicks(1, false) }
        val bots = state()
        fail<Unit>("not within $max ticks: $what\n$bots")
        return max
    }

    @Test @Order(1) // first in its JVM: the tests before it left the world's ticks and uids where their own rolls did
    fun stealing_creation_bots_fill_the_pens_make_room_play_a_whole_game_and_queue_again() {
        // every bot's choices are rolls: one seed, the same game every run (unseeded, about one game in fifty left a team
        // that never deposited)
        platform.rl.Seed.seed(1)
        only("sc", 10)
        TestUtils.getMockPlayer("sc-person").use { person ->
            // Given a person at the camp, bots log in around the Head mystic and fill both pens, but start no game alone
            person.location = Location(3135, 3623, 0) // in the yard, clear of the stiles: a person waiting at one has a place kept for them
            until(600, "both pens full of bots: blue ${StealingCreationLobby.blue.size}, red ${StealingCreationLobby.red.size}") {
                StealingCreationLobby.blue.size == 5 && StealingCreationLobby.red.size == 5
            }
            TestUtils.advanceTicks(30, false)
            assertNull(StealingCreationLobby.game, "bots started a game on their own")
            val population = StealingCreationBots.bots.toList()
            assertEquals(ScRole.values().toSet(), population.map { StealingCreationBots.role(it) }.toSet(), "every role")
            assertEquals(ScStyle.values().toSet(), population.map { ScCombat.style(it) }.toSet(), "every combat style")

            // When the person climbs into the blue pen, Then a blue bot climbs out to make room
            person.location = Location(3128, 3624, 0)
            TestUtils.advanceTicks(1, false)
            assertTrue(person in StealingCreationLobby.blue)
            until(200, "a bot made room: blue ${StealingCreationLobby.blue.size}, red ${StealingCreationLobby.red.size}") {
                StealingCreationLobby.blue.size == 5 && StealingCreationLobby.red.size == 5 || StealingCreationLobby.game != null
            }

            // and the countdown starts a full game
            val game = StealingCreationLobby.game ?: run { until(300, "the game starts") { StealingCreationLobby.game != null }; StealingCreationLobby.game!! }
            TestUtils.advanceTicks(2, false)
            assertTrue(game.active)
            assertEquals(10, game.players.size)

            // When it plays its twenty minutes
            val bots = StealingCreationBots.bots.filter { game.teamOf(it.player) != null }
            val teams = game.teams.toMap() // the game forgets its teams as it pays out
            // each team with a PKer among its roles (pens filled by whoever came first once gave red both PKers every game)
            for (team in StealingCreationGame.Team.values()) assertTrue(bots.any { game.teamOf(it.player) == team && StealingCreationBots.role(it) in setOf(ScRole.COLLECTOR, ScRole.BLITZER) },
                "no PKer on $team: ${bots.map { "${game.teamOf(it.player)} ${it.profile.role}" }}")
            var gathered = false
            val geared = HashSet<String>()
            var fought = false
            // the most each team's tables held (a deposit, though a teammate may take it back), and each bot's tasks through
            // the game (the tick each began, its place then): what a failure below shows
            val stored = HashMap<StealingCreationGame.Team, Int>()
            val trace = bots.associateWith { ArrayList<String>() }
            var tick = 0
            until(game.ticksLeft + 20, "the game ends") {
                for (team in StealingCreationGame.Team.values()) stored.merge(team, game.stores.getValue(team).values.sum(), ::maxOf)
                if (game.active && tick++ % 10 == 0) for (b in bots) {
                    val l = b.player.location
                    val t = trace.getValue(b)
                    if (t.lastOrNull()?.substringAfter(" ")?.substringBefore(" (") != b.task)
                        t.add("$tick ${b.task} (${l.x - game.base.x},${l.y - game.base.y}${game.teamAt(l)?.let { " ${it.label} base" } ?: ""}; inv ${b.player.inventory.itemCount()}, score ${game.score(b.player)})")
                }
                if (!gathered) gathered = bots.any { b -> (1..5).any { b.player.inventory.getAmount(StealingCreation.Kind.CLAY.item(it)) > 0 } }
                for (b in bots) if (b.player.equipment.toArray().any { it != null && Kind.of(it.id)?.first in ScCombat.WEAPONS + ScCombat.ARMOUR }) geared.add(b.name)
                fought = fought || bots.any { it.player.impactHandler.playerImpactLog.isNotEmpty() }
                !game.active
            }

            // Then the bots gathered, made and wore their own kit, fought, deposited for both teams, scored, and were paid
            assertTrue(gathered, "no bot gathered clay")
            assertTrue(geared.size >= bots.size / 2, "only ${geared.size} of ${bots.size} bots wore clay kit")
            assertTrue(fought, "no bot fought")
            for (team in StealingCreationGame.Team.values()) {
                // deposited at some time: what lies on the tables at the end is less, by what the team's fighters took back
                assertTrue(stored.getValue(team) > 0) { "nothing deposited for $team\n${games(teams, trace, stored)}" }
                assertTrue(teams.filterValues { it == team }.keys.sumOf { game.score(it) } > 0, "$team scored nothing")
            }
            assertTrue(bots.count { game.score(it.player) > 0 } >= bots.size - 1, "the bots scored: ${bots.map { "${it.profile.role} ${game.score(it.player)}" }}")
            assertTrue(bots.all { game.rewards.containsKey(it.player) }, "every bot was paid")
            assertTrue(bots.none { StealingCreationGame.of(it.player) != null || game.borders.insideBorder(it.player.location) }, "bots still in the arena: ${bots.filter { game.borders.insideBorder(it.player.location) }.map { "${it.name} ${it.task}" }}")

            // and after a while about the camp they climb back into the pens for the next one
            until(600, "the pens filled again: blue ${StealingCreationLobby.blue.size}, red ${StealingCreationLobby.red.size}") {
                StealingCreationLobby.blue.size == 5 && StealingCreationLobby.red.size == 5
            }
        }
    }

    @Test
    fun a_second_stealing_creation_game_fills_with_bots_while_the_first_is_played() {
        only("sc", 10)
        TestUtils.getMockPlayer("sc-first").use { first -> TestUtils.getMockPlayer("sc-second").use { second ->
            // Given a full game being played by a person and the bots
            first.location = Location(3128, 3624, 0)
            until(900, "the first game") { StealingCreationLobby.games.size == 1 }
            val one = StealingCreationLobby.games.first()
            // When a second person climbs into the red pen, Then more bots log in, fill both pens and that game starts too
            second.location = Location(3142, 3624, 0)
            until(900, "a second game: blue ${StealingCreationLobby.blue.size}, red ${StealingCreationLobby.red.size}") { StealingCreationLobby.games.size == 2 }
            val two = StealingCreationLobby.games.last()
            TestUtils.advanceTicks(2, false)
            assertTrue(one.active && two.active)
            assertTrue(second in two.players && first in one.players)
            assertTrue(two.players.size >= 8, "the second game started short: ${two.players.size}")
            two.end(); one.end()
            TestUtils.advanceTicks(6, false)
        } }
    }

    @Test
    fun a_castle_wars_bot_leaves_its_coins_outside_and_one_that_cannot_get_in_makes_way() {
        CastleWarsGame.reset()
        only("cw", 1)
        TestUtils.getMockPlayer("cw-watch").use { person ->
            person.location = Location(2442, 3090, 0)
            until(200, "a bot in the lobby") { CastleWarsBots.bots.size == 1 }
            val bot = CastleWarsBots.bots.first()
            // Given a bot that never traded holding coins, When it puts aside what the portal refuses,
            // Then the coins stay outside, come back in the lobby, and it is still no trader
            bot.memory.remove("trade:on"); bot.memory.remove("trade:stash")
            bot.player.inventory.clear(); bot.player.inventory.add(core.game.node.item.Item(995, 500))
            platform.bots.BotTrade.stash(bot)
            assertEquals(0, bot.player.inventory.getAmount(995), "coins taken through the portal")
            platform.bots.BotTrade.unstash(bot)
            assertEquals(500, bot.player.inventory.getAmount(995), "coins back in the lobby")
            assertFalse(platform.bots.BotTrade.trader(bot), "a bot that never traded made a trader")
            // Given a bot sent to a side that has not got into its room for longer than the limit,
            // When it thinks, Then it retires so another goes in its place
            for (i in 0 until 20) {
                if (bot.retiring) break
                bot.side = CastleWarsTeam.ZAMORAK
                bot.memory["cw:joinSince"] = GameWorld.ticks - CastleWarsBots.JOIN_TICKS - 1
                CastleWarsBots.think(bot)
                TestUtils.advanceTicks(1, false)
            }
            assertTrue(bot.retiring, "a bot that could not get in kept its side")
        }
    }

    @Test
    fun castle_wars_bots_fill_the_teams_and_a_bot_captures_a_standard() {
        CastleWarsGame.waitTicks = 100 // long enough for every bot given a side to walk from the bank into its waiting room
        CastleWarsGame.gameTicks = 6000
        CastleWarsGame.reset()
        only("cw", 8)
        TestUtils.getMockPlayer("cw-person").use { person ->
            // Given a person in the lobby, bots log in by the bank
            person.location = Location(2442, 3090, 0)
            until(200, "eight bots in the lobby") { CastleWarsBots.bots.size == 8 }

            // When the person steps through the Saradomin portal, Then bots fill both rooms and the game starts
            val portal = InteractionListeners.get(CastleWars.joinSaradominTeamPortal, IntType.SCENERY.ordinal, "Enter")!!
            portal.invoke(person, Scenery(CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0)))
            until(400, "the game starts") { CastleWarsGame.running }
            val sara = CastleWarsGame.playing.getValue(CastleWarsTeam.SARADOMIN)
            val zam = CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK)
            assertTrue(sara.size >= 3 && zam.size >= 3, "teams ${sara.size} v ${zam.size}")
            assertTrue(person in sara)
            // and a bot may attack the other team's (it asks what an attack asks; the zone monitor's own check never said yes here)
            TestUtils.advanceTicks(3, false)
            val ours = CastleWarsBots.bots.first { it.player in sara }; val theirs = CastleWarsBots.bots.first { it.player in zam }
            assertTrue(ours.canAttack(theirs.player), "a Castle Wars bot may not attack the other team")
            assertFalse(ours.canAttack(CastleWarsBots.bots.first { it !== ours && it.player in sara }.player), "a Castle Wars bot may attack its own team")

            // Then within the game a bot carries the other side's standard home and captures it (the person stands still)
            until(5900, "a capture (score ${CastleWarsGame.score})") { CastleWarsGame.score.values.sum() > 0 }
            assertTrue(CastleWarsGame.running)

            // When a second person walks in mid-game they go to the side with no people, and a bot from the lobby
            // follows onto the other side, so the teams stay level
            TestUtils.getMockPlayer("cw-late").use { late ->
                late.location = Location(2442, 3090, 0)
                portal.invoke(late, Scenery(CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0)))
                until(20, "the late person in the game") { CastleWarsGame.teamOf(late) == CastleWarsTeam.ZAMORAK }
                until(300, "a bot evening the sides: ${sara.size} v ${zam.size}") { sara.size == zam.size }
            }
        }
    }

    @Test
    fun soul_wars_bots_fill_both_rooms_for_a_waiting_person_and_stay_in_the_game_while_they_play() {
        SoulWarsGame.lobbyTicks = 150 // long enough for every bot given a side to walk from the camp into its room
        SoulWarsGame.gameTicks = 3000 // six times an idle player's 500
        SoulWarsGame.reset()
        only("sw", 10)
        TestUtils.getMockPlayer("sw-person").use { person ->
            // Given a person in the camp, bots log in about it
            person.location = Location(1891, 3170, 0)
            until(200, "ten bots in the camp") { SoulWarsBots.bots.size == 10 }

            // When the person crosses into the blue room, Then bots fill both rooms and the game starts
            person.location = SoulWarsTeam.BLUE.lobbyOut
            SoulWarsListeners.passLobbyBarrier(person, SoulWarsTeam.BLUE)
            person.properties.teleportLocation?.let { person.location = it; person.properties.teleportLocation = null }
            until(400, "the game starts") { SoulWarsGame.running }
            val blue = SoulWarsGame.playing.getValue(SoulWarsTeam.BLUE)
            val red = SoulWarsGame.playing.getValue(SoulWarsTeam.RED)
            assertTrue(blue.size >= 4 && red.size >= 4, "teams ${blue.size} v ${red.size}")
            assertTrue(person in blue)

            // Then the bots play the whole game through, none put out for idling (an idle player's bar empties in a
            // sixth of it), and the teams are as full at the end as at the start
            val sides = blue.size to red.size
            val playing = SoulWarsBots.bots.filter { SoulWarsGame.teamOf(it.player) != null }.map { it.player }
            var bars = mapOf<core.game.node.entity.player.Player, Int>()
            while (SoulWarsGame.running) {
                SoulWarsGame.addActivity(person, SoulWarsGame.ACTIVITY_MAX) // the person is at the keys
                val out = playing.filter { SoulWarsGame.teamOf(it) == null }
                assertTrue(out.isEmpty(), "bots out of the game ${SoulWarsGame.gameTicks - SoulWarsGame.ticksLeft} ticks in, activity the tick before: ${out.map { "${it.username} ${bars[it]}" }}\n${state()}")
                bars = playing.associateWith { SoulWarsGame.activity(it) }
                if (SoulWarsGame.ticksLeft == 1) assertEquals(sides, blue.size to red.size, "the teams at the end")
                TestUtils.advanceTicks(1, false)
            }
        }
    }

    @Test
    fun soul_wars_bots_wait_in_both_rooms_before_a_person_joins_and_start_no_game_alone() {
        SoulWarsGame.lobbyTicks = 20
        SoulWarsGame.reset()
        only("sw", 10)
        TestUtils.getMockPlayer("sw-looker").use { person ->
            // Given a person in the camp who has joined no side, Then bots wait in both rooms
            person.location = Location(1891, 3170, 0)
            until(400, "bots in both rooms: ${SoulWarsGame.waiting.mapValues { it.value.size }}") {
                SoulWarsTeam.values().all { t -> SoulWarsGame.waiting.getValue(t).size >= 3 }
            }
            // and no game starts while no person waits
            TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 5, false)
            assertFalse(SoulWarsGame.running, "the bots started a game alone")
        }
    }

    @Test
    fun a_soul_wars_defender_bot_fights_the_enemy_who_comes_for_its_avatar() {
        SoulWarsGame.lobbyTicks = 5
        SoulWarsGame.gameTicks = 500
        SoulWarsGame.reset()
        only("sw", 0)
        val p = core.game.bots.AIPlayer(SoulWarsTeam.BLUE.lobbyOut, "sw-defender")
        val bot = platform.bots.minigames.MinigameBot(p, SoulWarsBots.profile(platform.bots.minigames.soulwars.SwRole.DEFENDER))
        TestUtils.getMockPlayer("sw-raider").use { raider ->
            try {
                SoulWarsListeners.passLobbyBarrier(p, SoulWarsTeam.BLUE)
                p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
                raider.location = SoulWarsTeam.RED.lobbyOut
                SoulWarsListeners.passLobbyBarrier(raider, SoulWarsTeam.RED)
                raider.properties.teleportLocation?.let { raider.location = it; raider.properties.teleportLocation = null }
                until(SoulWarsGame.lobbyTicks + 5, "the game starts") { SoulWarsGame.running }
                // Given the defender beside its avatar and a red raider in blue's base
                p.properties.teleportLocation = null; raider.properties.teleportLocation = null
                p.location = SoulWarsTeam.BLUE.avatarSpawn.transform(0, 6, 0)
                raider.location = SoulWarsTeam.BLUE.avatarSpawn.transform(3, -6, 0)
                // When its brain runs, Then it goes for the raider
                bot.nextAct = 0
                SoulWarsBots.play(bot, SoulWarsTeam.BLUE)
                assertSame(raider, p.properties.combatPulse.getVictim(), "the defender let the raider be: ${bot.task}")
            } finally { SoulWarsGame.reset(); p.clear() }
        }
    }

    @Test fun twoLivingEscortsStayWithTheCarrierWhenBothFlagsAreOut() {
        CastleWarsGame.reset()
        only("cw", 0)
        val team = CastleWarsTeam.SARADOMIN
        val middle = Location(2400, 3100, 0)
        TestUtils.getMockPlayer("cw-run").use { runner ->
            TestUtils.getMockPlayer("cw-steal").use { thief ->
                try {
                    runner.location = middle
                    thief.location = team.other.standLocation
                    CastleWarsGame.playing.getValue(team).add(runner)
                    CastleWarsGame.playing.getValue(team.other).add(thief)
                    CastleWarsGame.flagCarrier[team.other] = runner
                    CastleWarsGame.flagCarrier[team] = thief
                    val squad = (1..4).map { index ->
                        CastleWarsBots.spawn(middle.transform(index, 0, 0)).also {
                            CastleWarsGame.playing.getValue(team).add(it.player)
                        }
                    }
                    fun decide(i: Int) {
                        assertTrue(platform.bots.minigames.castlewars.CwBrains.instincts(squad[i], team))
                    }
                    squad.indices.forEach { decide(it) }
                    assertEquals(listOf(0, 1), squad.indices.filter { squad[it].task.startsWith("covering ") })
                    assertTrue(squad.drop(2).all { it.task.startsWith("chasing ") })
                    squad[0].player.skills.lifepoints = 0
                    decide(2)
                    assertTrue(squad[2].task.startsWith("covering "))
                    CastleWarsGame.flagCarrier.remove(team.other)
                    decide(1)
                    assertTrue(squad[1].task.startsWith("chasing "))
                } finally { CastleWarsGame.reset() }
            }
        }
    }

    @Test
    fun a_castle_wars_bot_of_any_role_holding_the_enemy_standard_keeps_it_through_a_fight_takes_it_home_and_breaks_a_barricade_in_its_way() {
        CastleWarsGame.waitTicks = 5
        CastleWarsGame.gameTicks = 500
        CastleWarsGame.reset()
        only("cw", 0)
        val p = core.game.bots.AIPlayer(Location(2442, 3090, 0), "cw-carrier")
        val bot = platform.bots.minigames.MinigameBot(p, platform.bots.minigames.BotProfile("PKER", emptyMap(), 0, 0.5, platform.bots.minigames.Competence.SKILLED))
        TestUtils.getMockPlayer("cw-foe").use { foe ->
            try {
                // Given a solo game with a fighter (not a runner) who has picked up the Zamorak standard, its rune
                // scimitar and a magic shortbow to spec with in its pack, and a hurt Zamorak player in its sights
                GameWorld.settings?.minigames_solo = true
                InteractionListeners.get(CastleWars.joinSaradominTeamPortal, IntType.SCENERY.ordinal, "Enter")!!.invoke(p, Scenery(CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0)))
                until(CastleWarsGame.waitTicks + 5, "the game starts") { CastleWarsGame.running }
                p.equipment.replace(core.game.node.item.Item(1333), core.game.container.impl.EquipmentContainer.SLOT_WEAPON)
                p.inventory.add(core.game.node.item.Item(861))
                p.setAttribute(platform.bots.minigames.Gear.MAIN, 1333); p.setAttribute(platform.bots.minigames.Gear.SPEC, 861)
                p.location = Location(2370, 3132, 3)
                InteractionListeners.get(CastleWars.zamorakStand, IntType.SCENERY.ordinal, "Capture")!!.invoke(p, Scenery(CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation))
                assertEquals(CastleWarsTeam.ZAMORAK, CastleWarsGame.carrying(p))
                p.location = (2390..2410).flatMap { x -> (3095..3110).map { y -> Location(x, y, 0) } }.first { core.game.world.map.RegionManager.isTeleportPermitted(it) }
                CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).add(foe)
                foe.location = p.location.transform(1, 0, 0)
                foe.skills.lifepoints = 1
                p.properties.combatPulse.setVictim(foe)
                p.settings.specialEnergy = 100
                // When its spec habit comes round (a one in three chance a tick on a hurt target), Then it never takes
                // the bow out: wielding anything drops the standard
                repeat(60) { bot.specials() }
                assertEquals(CastleWarsTeam.ZAMORAK, CastleWarsGame.carrying(p), "the spec switch dropped the standard")
                // and its brain runs it home rather than staying to fight
                platform.bots.minigames.castlewars.CwBrains.play(bot, CastleWarsTeam.SARADOMIN)
                assertEquals("carrying the Zamorak standard home", bot.task)
                // When it stands in the one-tile passage of Zamorak's ground floor with a Zamorak barricade across it
                // (the planner walks as if barricades weren't there), Then it hits the barricade down
                CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).remove(foe)
                p.properties.combatPulse.stop(); p.walkingQueue.reset()
                p.location = Location(2381, 3130, 0)
                val barricade = CastleWarsBarricade.spawn(CastleWarsTeam.ZAMORAK, Location(2381, 3129, 0))
                bot.nextAct = 0
                platform.bots.minigames.castlewars.CwBrains.play(bot, CastleWarsTeam.SARADOMIN)
                assertSame(barricade, p.properties.combatPulse.getVictim(), "the carrier left the barricade standing: ${bot.task}")
                barricade.clear()
            } finally {
                GameWorld.settings?.minigames_solo = false
                CastleWarsGame.leave(foe)
                CastleWarsGame.leave(p)
                core.game.bots.AIPlayer.deregister(p.uid)
            }
        }
    }

    @Test
    fun a_castle_wars_lobby_bot_gives_up_a_spot_it_cannot_reach() {
        CastleWarsGame.reset()
        only("cw", 1)
        TestUtils.getMockPlayer("cw-watcher").use { person ->
            person.location = Location(2442, 3090, 0)
            until(50, "a bot in the lobby") { CastleWarsBots.bots.size == 1 }
            val bot = CastleWarsBots.bots.single()
            // a spot with no way to it (four bots on the dev world stood a tile short of theirs for good)
            val nowhere = Location(2440, 3096, 1)
            bot.memory["lobbySpot"] = nowhere; bot.memory["lobbySpotAt"] = GameWorld.ticks
            until(CastleWarsBots.SPOT_TICKS + 60, "another spot") { bot.memory["lobbySpot"] != nowhere }
        }
    }

    @Test
    fun a_duel_arena_bot_accepts_a_persons_friendly_challenge_and_fights_it_out() {
        only("duel", 2)
        TestUtils.getMockPlayer("duel-person").use { person ->
            person.location = Location(3366, 3271, 0)
            until(100, "two duellers") { DuelArenaBots.bots.size == 2 }
            TestUtils.advanceTicks(3, false)
            val bot = DuelArenaBots.bots.first().player
            // When the person challenges a bot to a friendly duel (Challenge, Friendly, Send)
            DuelArenaActivity.CHALLENGE_OPTION.handler.handle(person, bot, "challenge")
            click(person, 640, 18); click(person, 640, 20)
            // Then the bot accepts by challenging back, and accepts the rules and the confirmation
            until(60, "the duel session") { person.getExtension<DuelSession>(DuelSession::class.java) != null }
            until(60, "the rules") { person.interfaceManager.opened?.id == 637 }
            click(person, 637, 83)
            until(60, "the confirmation") { person.interfaceManager.opened?.id == 639 }
            click(person, 639, 35)
            // and fights until one of them wins
            var hit = false
            until(1500, "the duel ends") { hit = hit || person.skills.lifepoints < person.skills.maximumLifepoints; person.getExtension<DuelSession>(DuelSession::class.java) == null }
            assertTrue(hit, "the bot never hit the person")
        }
    }

    @Test
    fun a_clan_wars_bot_clan_takes_up_a_persons_challenge_and_fights_on_the_arena_the_person_picks() {
        only("clanwars", 8)
        ClanWarsActivityPlugin.countdownSeconds = 30 // time for the clan to walk to the portal: nobody new goes in once the battle begins
        TestUtils.getMockPlayer("cwar-person").use { person ->
            val theirs = ClanRepository(person.name).also { it.name = "Testers"; ClanRepository.getClans()[person.name] = it }
            person.communication.clan = theirs
            theirs.enter(person)
            person.location = Location(3271, 3684, 0)
            until(100, "the bot clan in the hall") { ClanWarsBots.bots.size == 8 }
            TestUtils.advanceTicks(5, false)
            val bots = ClanWarsBots.bots.map { it.player }
            // Given the bot clan: combat levels show (not skill totals), a strong leader over mostly lesser players, familiars out
            assertTrue(bots.none { it.skullManager.isWilderness && it.skullManager.isWildernessDisabled }, "a bot flagged non-PvP in the hall")
            val leader = ClanWarsBots.bots.first { ClanWarsBots.role(it) == CwarRole.LEADER }.player
            val levels = bots.map { it.properties.currentCombatLevel }.sorted()
            assertTrue(leader.properties.currentCombatLevel >= 100 && levels[levels.size / 2] < leader.properties.currentCombatLevel, "levels $levels, leader ${leader.properties.currentCombatLevel}")
            assertTrue(bots.count { it.familiarManager.hasFamiliar() } in 1..3, "familiars")
            // When the person challenges a recruit, Then the challenge goes to the leader, who accepts
            val recruit = bots.first { it !== leader }
            assertSame(leader, ClanWarsBots.answerer(recruit))
            CWChallengeOption.OPTION.handler.handle(person, recruit, "challenge")
            until(60, "the terms to pick") { ClanWarsSetup.isPending(theirs) }
            // and the person picks Turrets, knock-out, everyone
            click(person, 234, 6, continueOption = true)
            click(person, 234, 2, continueOption = true)
            click(person, 234, 6, continueOption = true)
            val war = theirs.clanWar as ClanWarsActivityPlugin
            assertEquals(ClanWarsArena.TURRETS, war.settings.arena)
            // and the bots go through the portal, and once the battle begins they fight the person
            val botSide = war.sideOf(leader)!! // whichever side the war gave the bots' clan
            until(300, "bots in the war") { war.fighters[botSide].size >= 4 }
            person.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99); person.skills.setLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99)
            until(800, "a bot hits the person") { person.skills.lifepoints < 99 }
            // until the person is knocked out and the war ends cleanly: the result scroll in the hall
            until(3000, "the war ends") { war.ended }
            until(10, "back in the hall") { ClanWarsChallengeRoom.clanWarsChallengeRoomBorders.insideBorder(person.location) }
            assertEquals(ClanWarsActivityPlugin.RESULT, person.interfaceManager.opened?.id)
            assertTrue(ClanWarsBots.specialsCast > 0, "no familiar special in the war")
        }
    }

    @Test
    fun bounty_hunter_bots_follow_a_person_into_the_low_crater_and_hunt() {
        only("bh", 4)
        TestUtils.getMockPlayer("bh-person").use { person ->
            person.location = Location(3156, 3674, 0)
            until(100, "four hunters at the craters") { BountyHunterBots.bots.size == 4 }
            // Then they enter through the crater entrance and the waiting room, and fight in the crater
            until(800, "bots in the low crater") { BountyHunterBots.bots.count { CraterType.LOW_LEVEL.zone.insideBorder(it.player.location) } >= 2 }
            val inside = BountyHunterBots.bots.filter { CraterType.LOW_LEVEL.zone.insideBorder(it.player.location) }
            until(1500, "a fight in the crater") { inside.any { it.player.skills.lifepoints < it.player.skills.maximumLifepoints } }
        }
    }

    /** Per team: the most its tables held, then each bot's role and the tasks it took up through the game. */
    private fun games(teams: Map<core.game.node.entity.player.Player, StealingCreationGame.Team>, trace: Map<platform.bots.minigames.MinigameBot, List<String>>,
                      stored: Map<StealingCreationGame.Team, Int>) = StealingCreationGame.Team.values().joinToString("\n") { team ->
        "$team, its tables held at most ${stored[team]}:" + teams.filterValues { it == team }.keys.joinToString("") { p ->
            val b = trace.keys.firstOrNull { it.player === p } ?: return@joinToString "\n  ${p.username}, a person"
            "\n  ${b.name} ${b.profile.role}: " + trace.getValue(b).joinToString(" | ")
        }
    }

    private fun state() = MinigameBots.controllers.flatMap { it.bots }.joinToString("\n") { b ->
        val p = b.player
        "  ${b.name} ${b.profile.role} @${p.location} hp=${p.skills.lifepoints} task=${b.task} busy=${b.busy()} pulse=${p.pulseManager.current?.javaClass?.simpleName} inv=${p.inventory.itemCount()}"
    }

    private fun click(p: core.game.node.entity.player.Player, iface: Int, button: Int, continueOption: Boolean = false) {
        PacketProcessor.enqueue(if (continueOption) Packet.ContinueOption(p, iface, button, -1, 0) else Packet.IfAction(p, 155, 0, iface, button, -1))
        TestUtils.advanceTicks(1, false)
    }
}
