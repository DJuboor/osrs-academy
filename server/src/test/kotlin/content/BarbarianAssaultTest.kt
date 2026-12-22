package content

import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.api.addItem
import core.api.inInventory
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.ClassScanner
import platform.bots.minigames.barbassault.BarbAssaultBots
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Barbarian Assault: a solo wave with bot teammates, the calls, the role rules, the points and Connad's rewards. */
class BarbarianAssaultTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker(), platform.bots.minigames.MinigameBotsTicker()))
                ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach
    fun tidy() {
        for (s in BASessions.running.toList()) s.end(false)
        BALobby.teams.clear()
        BALobby.inRooms.clear()
        BarbAssaultBots.clear()
    }

    private fun settle(ticks: Int = 1, vararg ps: Player) = repeat(ticks) {
        TestUtils.advanceTicks(1, false)
        for (p in ps) p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun ready(p: Player) {
        BarbAssault.setTutorial(p, 2)
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 80); p.skills.setLevel(s, 80) }
        p.inventory.clear()
    }

    private fun solo(p: Player, role: Role, wave: Int = 1): BASession {
        ready(p)
        BALobby.start(wave, linkedMapOf(p to role), null)
        return BASessions.of(p)!!
    }

    /** Moves [p] by its pending teleport, a tick at a time, [ticks] times. */
    private fun walk(p: Player, ticks: Int) = repeat(ticks) { settle(1, p) }

    @Test fun aPlayerCanRelieveAVolunteerBetweenWaves() {
        TestUtils.getMockPlayer("ba-lead").use { lead ->
            TestUtils.getMockPlayer("ba-human").use { recruit ->
                TestUtils.getMockPlayer("ba-heal", isBot = true).use { bot ->
                    val spot = BarbAssault.roomSpot(2)
                    BarbAssault.setWave(recruit, 2)
                    recruit.location = spot
                    BALobby.afterWave(linkedMapOf(lead to Role.ATTACKER, bot to Role.HEALER), 2)
                    val team = requireNotNull(BALobby.teamOf(lead))
                    try {
                        val left = team.countdown
                        BALobby.recruit(lead, recruit)
                        BALobby.answer(recruit, null)
                        assertEquals(Role.HEALER, team.roles[bot])
                        BALobby.recruit(lead, recruit)
                        recruit.location = BarbAssault.LOBBY
                        BALobby.answer(recruit, Role.HEALER)
                        assertNull(BALobby.teamOf(recruit))
                        assertEquals(Role.HEALER, team.roles[bot])
                        recruit.location = spot
                        BALobby.recruit(lead, recruit)
                        BALobby.answer(recruit, Role.HEALER)
                        assertEquals(Role.HEALER, team.roles[recruit])
                        assertFalse(bot in team.roles)
                        assertEquals(left, team.countdown)
                        BALobby.setLeaderRole(lead, Role.HEALER)
                        assertEquals(Role.ATTACKER, team.roles[lead])
                    } finally { BALobby.disband(lead) }
                }
            }
        }
    }

    @Test
    fun a_wave_rooms_door_lets_a_player_out_from_beside_it_and_back_in() {
        TestUtils.getMockPlayer("ba-door").use { p ->
            ready(p)
            BarbAssault.setWave(p, 1)
            val door = core.api.getScenery(Location(2579, 5298, 0))!!
            assertEquals(20199, door.id)
            // Given a player in wave room 1 a step from its door, When they pass it, Then they are out in the corridor
            p.location = Location(2579, 5297, 0)
            assertEquals(1, BarbAssault.roomAt(p.location))
            TestUtils.simulateInteraction(p, door, 0)
            walk(p, 6)
            assertEquals(0, BarbAssault.roomAt(p.location), "still in the room at ${p.location}")
            assertEquals(Location(2579, 5299, 0), p.location)
            // When they pass it again, Then they are back in the room
            TestUtils.simulateInteraction(p, door, 0)
            walk(p, 6)
            assertEquals(1, BarbAssault.roomAt(p.location), "not back in at ${p.location}")
        }
    }

    @Test
    fun the_rooms_overlays_count_who_is_in_and_shut_when_a_teleport_takes_the_player_away() {
        TestUtils.getMockPlayer("ba-tele").use { p ->
            TestUtils.getMockPlayer("ba-tele2").use { q ->
                ready(p); ready(q)
                p.location = BarbAssault.roomSpot(1); q.location = BarbAssault.roomSpot(1).transform(-1, 0, 0)
                settle(2, p, q)
                assertEquals(BAInterfaces.ROOM, p.interfaceManager.overlay?.id)
                assertEquals("# Players in room: 2", core.api.getAttribute<List<String>?>(p, "ba:room-sent", null)?.first(), "the count once both are in")
                BALobby.lead(p, 1)
                assertNotNull(BALobby.teamOf(p))
                // When a teleport takes the leader away, Then the room's and the team's overlays are shut and the team gone
                p.location = Location(3093, 3493, 0)
                settle(2, p, q)
                assertNull(p.interfaceManager.overlay, "an overlay stayed up: ${p.interfaceManager.overlay?.id}")
                assertNull(BALobby.teamOf(p))
                assertFalse(p in BALobby.inRooms)
            }
        }
    }

    @Test
    fun the_lobbys_bots_wait_in_a_persons_room_to_be_recruited() {
        platform.bots.minigames.MinigameBots.enabledOverride = true
        for (k in platform.bots.minigames.MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) platform.bots.minigames.MinigameBots.countOverride[k] = 0
        platform.bots.minigames.MinigameBots.countOverride["ba"] = 4
        try {
            TestUtils.getMockPlayer("ba-recruiter").use { p ->
                ready(p)
                p.location = BarbAssault.roomSpot(1)
                var inRoom = emptyList<Player>()
                for (i in 0 until 300) {
                    inRoom = BarbAssaultBots.bots.map { it.player }.filter { BarbAssault.roomAt(it.location) == 1 }
                    if (inRoom.size >= 3) break
                    settle(1, p)
                }
                assertTrue(inRoom.size >= 3, "bots in the room: ${BarbAssaultBots.bots.map { "${it.player.username} @${it.player.location} ${it.task}" }}")
                // When the person leads a team and recruits one with the scroll, Then it joins
                BALobby.lead(p, 1)
                BALobby.recruit(p, inRoom[0])
                assertEquals(p, BALobby.teamOf(inRoom[0])?.leader)
            }
        } finally {
            platform.bots.minigames.MinigameBots.enabledOverride = null
            platform.bots.minigames.MinigameBots.countOverride.clear()
        }
    }

    @Test
    fun barbarians_wait_in_every_wave_room_and_a_teams_worth_in_the_one_a_person_is_on() {
        val m = platform.bots.minigames.MinigameBots
        m.enabledOverride = true
        for (k in m.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) m.countOverride[k] = 0
        m.countOverride["ba"] = 24
        try {
            TestUtils.getMockPlayer("ba-wave-six").use { p ->
                ready(p)
                BarbAssault.setWave(p, 6)
                p.location = BarbAssault.LOBBY
                fun rooms() = BarbAssaultBots.bots.groupingBy { BarbAssault.roomAt(it.player.location) }.eachCount()
                for (i in 0 until 400) { if ((rooms()[6] ?: 0) >= 4 && (1..10).all { it in rooms() }) break; settle(1, p) }
                assertTrue((rooms()[6] ?: 0) >= 4 && (1..10).all { it in rooms() }, "rooms: ${rooms()}")
            }
        } finally { m.enabledOverride = null; m.countOverride.clear() }
    }

    @Test
    fun a_group_finder_groups_bots_are_the_team_that_goes_down() {
        TestUtils.getMockPlayer("ba-grouped").use { p ->
            ready(p)
            val bot = BarbAssaultBots.spawn(BarbAssault.roomSpot(1)).player
            val g = content.system.groupfinder.GroupFinder.create(p, content.system.groupfinder.Activities.get("ba")!!)!!
            try {
                g.members.add(content.system.groupfinder.GroupFinder.Member(bot.name, bot, content.system.groupfinder.GroupFinder.Kind.BOT, "Healer", null, false))
                BALobby.start(1, linkedMapOf(p to Role.ATTACKER), null)
                val s = BASessions.of(p)!!
                assertEquals(Role.HEALER, s.role(bot), "the group's bot took the role the group gave it")
            } finally { content.system.groupfinder.GroupFinder.clear() }
        }
    }

    @Test
    fun a_solo_player_gets_a_bot_in_every_other_role_a_second_attacker_and_their_horn() {
        TestUtils.getMockPlayer("ba-solo").use { p ->
            val s = solo(p, Role.DEFENDER)
            assertEquals(5, s.members.size)
            assertEquals(Role.values().toSet(), s.members.values.toSet())
            assertEquals(2, s.members.values.count { it == Role.ATTACKER })
            assertTrue(s.members.keys.filter { it !== p }.all { it.isArtificial })
            assertTrue(inInventory(p, BarbAssault.DEFENDER_HORN))
        }
    }

    @Test
    fun a_call_reaches_the_partner_and_the_mechanics_follow_the_true_call() {
        TestUtils.getMockPlayer("ba-call").use { p ->
            val s = solo(p, Role.ATTACKER)
            s.call(p, Channel.EGG, 2)
            val collector = s.player(Role.COLLECTOR)!!
            assertEquals(2, s.heard(collector))
            assertEquals(-1, s.heard(p).takeIf { s.called[Channel.STYLE.ordinal] < 0 } ?: -1)
        }
    }

    @Test
    fun the_wrong_egg_explodes_and_the_right_one_goes_in_the_bag() {
        TestUtils.getMockPlayer("ba-eggs").use { p ->
            val s = solo(p, Role.COLLECTOR)
            settle(1, p)
            val right = BarbAssault.EGGS[s.correct[Channel.EGG.ordinal]]
            val wrong = BarbAssault.EGGS.first { it != right }
            s.takeEgg(p, s.dropEgg(wrong, p.location))
            assertEquals(1, s.eggsExploded)
            s.takeEgg(p, s.dropEgg(right, p.location))
            assertEquals(1, s.eggsCollected)
            assertTrue(s.bagContents(p).contains("1"))
        }
    }

    @Test
    fun wrong_poisoned_food_is_a_penalty_and_the_right_food_poisons_the_healer() {
        TestUtils.getMockPlayer("ba-heal").use { p ->
            val s = solo(p, Role.HEALER)
            val healer = s.spawn(Kind.HEALER)
            val right = BarbAssault.POISON_FOOD[s.correct[Channel.POISON.ordinal]]
            val wrong = BarbAssault.POISON_FOOD.first { it != right }
            addItem(p, wrong); addItem(p, right)
            assertFalse(s.poisonHealer(p, healer, wrong))
            assertEquals(1, s.wrongPoison)
            assertTrue(s.poisonHealer(p, healer, right))
            assertEquals(8, s.poison[healer])
        }
    }

    @Test
    fun a_runner_that_eats_good_bait_at_a_charged_trap_dies_and_spends_a_charge() {
        TestUtils.getMockPlayer("ba-def").use { p ->
            val s = solo(p, Role.DEFENDER)
            val runner = s.spawn(Kind.RUNNER)
            runner.location = s.at(45, 35)
            val good = BarbAssault.BAIT[s.correct[Channel.BAIT.ordinal]]
            s.dropBait(p, good, s.at(45, 35))
            s.runners.getValue(runner).target = s.baits.last()
            s.tick()
            settle(3, p)
            assertEquals(1, s.trapCharges[1])
        }
    }

    @Test
    fun points_follow_the_role_formulas_and_a_won_wave_advances_the_player() {
        TestUtils.getMockPlayer("ba-pts").use { p ->
            val s = solo(p, Role.ATTACKER)
            s.rangersKilled = 4; s.fightersKilled = 4; s.wrongAttacks = 1
            assertEquals(6, s.rolePoints(Role.ATTACKER))
            s.runnersKilled = 2; s.runnersEscaped = 1
            assertEquals(3 - 3, s.rolePoints(Role.DEFENDER))
            val before = BarbAssault.points(p, Role.ATTACKER)
            s.end(true)
            assertTrue(BarbAssault.points(p, Role.ATTACKER) > before)
            assertEquals(2, BarbAssault.wave(p))
            assertFalse(inInventory(p, BarbAssault.ATTACKER_HORNS[0]), "the horn stayed with the player")
        }
    }

    @Test
    fun connad_sells_levels_for_points_and_the_torso_only_after_a_queen_kill() {
        TestUtils.getMockPlayer("ba-shop").use { p ->
            ready(p)
            BarbAssault.setPoints(p, Role.ATTACKER, 250)
            BARewards.buy(p, 0)
            assertEquals(2, BarbAssault.level(p, Role.ATTACKER))
            assertEquals(50, BarbAssault.points(p, Role.ATTACKER))
            for (r in Role.values()) BarbAssault.setPoints(p, r, 400)
            BARewards.buy(p, 8)
            assertFalse(inInventory(p, 10551), "the torso was sold without a queen kill")
            BarbAssault.addQueenKill(p)
            BARewards.buy(p, 8)
            assertTrue(inInventory(p, 10551))
            assertEquals(25, BarbAssault.points(p, Role.HEALER))
        }
    }

    @Test
    fun runes_arrows_and_food_stay_above() {
        TestUtils.getMockPlayer("ba-items").use { p ->
            ready(p)
            assertNull(BarbAssault.forbidden(p))
            p.inventory.add(Item(556, 10))
            assertNotNull(BarbAssault.forbidden(p))
            p.inventory.clear()
            p.inventory.add(Item(379))
            assertNotNull(BarbAssault.forbidden(p))
        }
    }

    @Test
    fun every_wave_table_row_and_wave_ten_uses_wave_sevens_creatures() {
        for (w in 1..10) for (k in Kind.values()) assertTrue(Kind.initial(k, w) > 0)
        assertEquals(Kind.FIGHTER.id(7), Kind.FIGHTER.id(10))
        assertEquals(5044, Kind.FIGHTER.id(1))
        assertTrue(GameWorld.ticks >= 0)
    }

    @Test
    fun the_clients_tracker_varps_follow_the_wave_the_score_and_the_points() {
        TestUtils.getMockPlayer("ba-varps").use { p ->
            val s = solo(p, Role.COLLECTOR, 3)
            for (r in Role.values()) BarbAssault.setPoints(p, r, 1000 + r.ordinal)
            s.stock[0] = 5; s.stock[3] = 2
            s.eggsCollected = 9; s.eggsExploded = 1; s.hpHealed = 504
            // the client's BaVarps reads the same bits (its BaMinigameTest holds these very numbers)
            assertEquals(3 or (2 shl 4) or (5 shl 6) or (2 shl 15), BATrackerVarps.state(p))
            assertEquals(9 or (1 shl 7) or (504 shl 14), BATrackerVarps.score(p))
            assertEquals(1000 or (1001 shl 13), BATrackerVarps.points(p, Role.ATTACKER, Role.DEFENDER))
            BATrackerVarps().tick()
            for (r in 0..3) assertEquals(listOf(BATrackerVarps.state(p), BATrackerVarps.score(p), 1000 or (1001 shl 13), 1002 or (1003 shl 13))[r],
                core.api.getVarp(p, BATrackerVarps.STATE + r))
            // When the wave is won, Then each role's points are sent and the wave's own varps go back to nothing
            val collector = s.teamPoints() + s.rolePoints(Role.COLLECTOR)
            s.end(true)
            assertEquals(collector, core.api.getVarp(p, BATrackerVarps.GAINED) shr 14 and 127)
            assertEquals(28, core.api.getVarp(p, BATrackerVarps.BREAKDOWN) shr 15 and 31, "504 healed is 28 points")
            BATrackerVarps().tick()
            assertEquals(0, core.api.getVarp(p, BATrackerVarps.STATE))
            assertEquals(1002 + collector, core.api.getVarp(p, BATrackerVarps.POINTS + 1) and 8191)
        }
    }

    @Test
    fun a_kind_is_all_dead_once_its_reserve_has_died_too() {
        TestUtils.getMockPlayer("ba-dead").use { p ->
            val s = solo(p, Role.ATTACKER) // wave 1 sends two fighters and holds two back
            val first = List(2) { s.spawn(Kind.FIGHTER) }
            for (n in first) { n.clear(); s.died(n, p) }
            assertFalse(s.allDead(Kind.FIGHTER))
            val last = List(Kind.initial(Kind.FIGHTER, 1) + Kind.reserve(Kind.FIGHTER, 1) - 2) { s.spawn(Kind.FIGHTER) }
            for (n in last.drop(1)) { n.clear(); s.died(n, p) }
            assertFalse(s.allDead(Kind.FIGHTER))
            last[0].clear(); s.died(last[0], p)
            assertTrue(s.allDead(Kind.FIGHTER))
            assertEquals(1, BATrackerVarps.state(p) shr 18 and 15, "only the fighters")
        }
    }
}
