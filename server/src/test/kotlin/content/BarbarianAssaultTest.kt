package content

import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import content.skill.hunter.ImpBoxListener
import content.skill.slayer.RewardMoves
import content.skill.slayer.SlayerRewards
import core.api.addItem
import core.api.amountInInventory
import core.api.getScenery
import core.api.inInventory
import core.cache.Cache
import core.cache.def.impl.AnimationDefinition
import core.game.global.action.PickupHandler
import core.game.interaction.IntType
import core.game.component.Component
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import platform.bots.minigames.barbassault.BarbAssaultBots
import platform.scaling.Scaling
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
                    if (!recruit.settings.isAcceptAid) recruit.settings.toggleAcceptAid()
                    BALobby.afterWave(linkedMapOf(lead to Role.ATTACKER, bot to Role.HEALER), 2)
                    val team = requireNotNull(BALobby.teamOf(lead))
                    try {
                        val left = team.countdown
                        BALobby.recruit(lead, recruit)
                        BALobby.answer(recruit, false)
                        assertEquals(Role.HEALER, team.roles[bot])
                        BALobby.recruit(lead, recruit)
                        BALobby.pick(recruit, Role.HEALER)
                        BALobby.answer(recruit, true)
                        recruit.location = BarbAssault.LOBBY
                        BALobby.decide(lead, true)
                        assertNull(BALobby.teamOf(recruit))
                        assertEquals(Role.HEALER, team.roles[bot])
                        recruit.location = spot
                        BALobby.recruit(lead, recruit)
                        BALobby.pick(recruit, Role.HEALER)
                        BALobby.answer(recruit, true)
                        BALobby.decide(lead, true)
                        assertEquals(Role.HEALER, team.roles[recruit])
                        assertFalse(bot in team.roles)
                        assertEquals(left, team.countdown)
                        BALobby.setLeaderRole(lead, Role.HEALER)
                        assertEquals(Role.HEALER, team.roles[lead], "a role may be held twice")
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
                assertNull(BALobby.teamOf(inRoom[0]), "it joined before the leader accepted")
                BALobby.decide(p, true)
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

    /** The skeleton animation [id]'s frames move: 0 is a person's, and any other throws a player's body about. */
    private fun skeletons(id: Int): Set<Int> = AnimationDefinition.forId(id).anIntArray2139.map { frame ->
        val data = Cache.getIndexes()[0].getFileData(frame ushr 16, frame and 0xffff)
        ((data[0].toInt() and 0xff) shl 8) or (data[1].toInt() and 0xff)
    }.toSet()

    @Test
    fun dunking_an_egg_in_a_crater_moves_the_player_as_a_person() {
        val dunks = listOf(
            Triple(Role.HEALER, BarbAssault.POISON_CRATERS[0], BarbAssault.YELLOW_EGG to BarbAssault.POISONED_EGG),
            Triple(Role.DEFENDER, BarbAssault.LAVA_CRATERS[0], BarbAssault.SPIKED_EGG to BarbAssault.OMEGA_EGG))
        for ((role, crater, eggs) in dunks) TestUtils.getMockPlayer("ba-dunk-$role").use { p ->
            val s = solo(p, role)
            settle(1, p)
            addItem(p, eggs.first)
            InteractionListeners.get(crater, IntType.SCENERY.ordinal, "dunk")!!.invoke(p, Scenery(crater, p.location))
            assertTrue(inInventory(p, eggs.second), "$role has the dunked egg")
            assertEquals(setOf(0), skeletons(p.animator.animation.id), "$role's move is a person's")
            s.end(false)
        }
        assertNotEquals(setOf(0), skeletons(5401), "the poison cloud's own is not")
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
            assertEquals(setOf(0), skeletons(p.animator.animation.id), "feeding it is a person's move, not the Penance's")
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
            settle(5, p)
            assertEquals(1, s.trapCharges[1])
            assertEquals(1, s.runnersKilled)
        }
    }

    private fun lying(s: BASession) = s.materials.map { Triple(it.id, s.rel(it.location).first, s.rel(it.location).second) }.toSet()

    /** The logs and the hammer lie where the OSRS wiki's pictures of both arenas show them, on tiles a player can stand on. */
    @Test
    fun two_logs_and_a_hammer_lie_in_the_north_and_come_back_once_taken() {
        TestUtils.getMockPlayer("ba-logs").use { p ->
            for (wave in intArrayOf(1, 10)) {
                val s = solo(p, Role.DEFENDER, wave)
                val east = if (wave == 10) 1 else 0
                val laid = setOf(Triple(BarbAssault.LOGS, 28 + east, 47), Triple(BarbAssault.LOGS, 29 + east, 46), Triple(BarbAssault.HAMMER, 32, 42))
                assertEquals(laid, lying(s), "wave $wave")
                for (m in s.materials) {
                    assertTrue(RegionManager.isTeleportPermitted(m.location), "wave $wave, ${m.id} at ${s.rel(m.location)}")
                    assertSame(m, GroundItemManager.get(m.id, m.location, p), "everyone sees it")
                }
                if (wave == 1) {
                    TestUtils.advanceTicks(1, false)
                    for (m in s.materials.toList()) { p.location = m.location; assertTrue(PickupHandler.take(p, m)) }
                    assertEquals(2, amountInInventory(p, BarbAssault.LOGS))
                    assertEquals(1, amountInInventory(p, BarbAssault.HAMMER))
                    assertTrue(s.materials.isEmpty(), "taken")
                    val back = Scaling.respawn(100)
                    TestUtils.advanceTicks(back - 2, false)
                    assertTrue(s.materials.isEmpty(), "not back yet")
                    TestUtils.advanceTicks(4, false)
                    assertEquals(laid, lying(s), "back again")
                    PickupHandler.take(p, s.materials.first())
                }
                val left = s.materials.toList()
                s.end(false)
                TestUtils.advanceTicks(Scaling.respawn(100) + 2, false)
                assertTrue(left.none { it in GroundItemManager.getItems() } && s.materials.isEmpty(), "gone with the wave, and none comes back")
                assertEquals(0, amountInInventory(p, BarbAssault.LOGS) + amountInInventory(p, BarbAssault.HAMMER), "the arena's stay in the arena")
            }
        }
    }

    @Test
    fun a_repair_takes_a_hammer_and_a_log_and_makes_the_trap_whole() {
        TestUtils.getMockPlayer("ba-fix").use { p ->
            ready(p)
            addItem(p, BarbAssault.HAMMER) // their own
            BALobby.start(1, linkedMapOf(p to Role.DEFENDER), null)
            val s = BASessions.of(p)!!
            settle(2, p)
            p.inventory.remove(Item(BarbAssault.HAMMER))
            p.location = s.traps[1].transform(0, 1, 0)
            s.trapCharges[1] = 0; s.setTrap(1)
            s.fixTrap(p, 1); TestUtils.advanceTicks(5, false)
            assertEquals(0, s.trapCharges[1], "nothing to mend it with")
            addItem(p, BarbAssault.LOGS); addItem(p, BarbAssault.LOGS)
            s.fixTrap(p, 1); TestUtils.advanceTicks(5, false)
            assertEquals(0, s.trapCharges[1], "no hammer")
            addItem(p, BarbAssault.HAMMER)
            s.fixTrap(p, 1); TestUtils.advanceTicks(5, false)
            assertEquals(2, s.trapCharges[1], "whole again")
            assertEquals(BarbAssault.RUNNER_TRAPS[0], getScenery(s.traps[1])!!.id)
            assertEquals(1, amountInInventory(p, BarbAssault.LOGS), "one log spent")
            assertEquals(1, amountInInventory(p, BarbAssault.HAMMER), "the hammer kept")

            val cave = s.at(35, 48)
            s.barricade(p, cave); TestUtils.advanceTicks(6, false)
            assertEquals(BarbAssault.PENANCE_CAVES[1], getScenery(cave)!!.id, "boarded up")
            assertEquals(0, amountInInventory(p, BarbAssault.LOGS))
            TestUtils.advanceTicks(100, false)
            assertEquals(BarbAssault.PENANCE_CAVES[2], getScenery(cave)!!.id, "smashed from inside")
            s.barricade(p, cave); TestUtils.advanceTicks(6, false)
            assertEquals(BarbAssault.PENANCE_CAVES[2], getScenery(cave)!!.id, "no log left to mend it with")
            addItem(p, BarbAssault.LOGS)
            s.barricade(p, cave); TestUtils.advanceTicks(6, false)
            assertEquals(BarbAssault.PENANCE_CAVES[1], getScenery(cave)!!.id, "mended")

            addItem(p, BarbAssault.HAMMER); addItem(p, BarbAssault.LOGS)
            assertEquals(2, amountInInventory(p, BarbAssault.HAMMER))
            s.end(false)
            assertEquals(1, amountInInventory(p, BarbAssault.HAMMER), "their own hammer is theirs still")
            assertEquals(0, amountInInventory(p, BarbAssault.LOGS))
        }
    }

    /** A barbarian defender mends without fetching: its hands are full of bait. */
    @Test
    fun a_barbarian_mends_a_trap_with_nothing_in_hand() {
        TestUtils.getMockPlayer("ba-atk").use { p ->
            val s = solo(p, Role.ATTACKER)
            val bot = s.player(Role.DEFENDER)!!
            s.trapCharges[1] = 0; s.setTrap(1)
            s.fixTrap(bot, 1); TestUtils.advanceTicks(5, false)
            assertEquals(2, s.trapCharges[1])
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

    /** Hurts [p] in every way a wave can. */
    private fun wearDown(p: Player) {
        p.skills.lifepoints = 7
        p.skills.prayerPoints = 3.0
        p.skills.setLevel(Skills.DEFENCE, 60)
        p.skills.setLevel(Skills.RANGE, 85)
        p.settings.runEnergy = 12.0
        p.settings.specialEnergy = 25
        core.api.applyPoison(p, p, 20)
        assertTrue(core.api.isPoisoned(p))
    }

    @Test
    fun a_won_wave_leaves_everyone_healed_and_the_next_one_starts_by_itself() {
        TestUtils.getMockPlayer("ba-ready").use { p ->
            TestUtils.getMockPlayer("ba-ready2").use { q ->
                ready(p); ready(q)
                BALobby.start(1, linkedMapOf(p to Role.ATTACKER, q to Role.DEFENDER), null)
                val s = BASessions.of(p)!!
                val bot = s.members.keys.first { it.isArtificial }
                settle(2, p, q)
                for (m in listOf(p, q, bot)) wearDown(m)
                s.end(true)
                for (m in listOf(p, q, bot)) {
                    assertEquals(m.skills.maximumLifepoints, m.skills.lifepoints, m.username)
                    assertEquals(m.skills.getStaticLevel(Skills.PRAYER).toDouble(), m.skills.prayerPoints, m.username)
                    assertEquals(100.0, m.settings.runEnergy, m.username)
                    assertEquals(100, m.settings.specialEnergy, m.username)
                    assertFalse(core.api.isPoisoned(m), m.username)
                    assertTrue(m.skills.getLevel(Skills.DEFENCE) >= m.skills.getStaticLevel(Skills.DEFENCE), "a drained level is back")
                    assertTrue(m.skills.getLevel(Skills.RANGE) >= 85, "a boost is kept")
                }
                // When nobody does anything for the minute, Then both are down in wave 2 in their own roles
                settle(BALobby.NEXT_WAVE + 2, p, q)
                val next = BASessions.of(p)
                assertEquals(2, next?.wave)
                assertSame(next, BASessions.of(q))
                assertEquals(Role.ATTACKER, next!!.role(p)); assertEquals(Role.DEFENDER, next.role(q))
                assertEquals(p.skills.maximumLifepoints, p.skills.lifepoints)
            }
        }
    }

    private fun assertReady(m: Player, how: String) {
        assertEquals(m.skills.maximumLifepoints, m.skills.lifepoints, "$how: ${m.username}")
        assertEquals(m.skills.getStaticLevel(Skills.PRAYER).toDouble(), m.skills.prayerPoints, "$how: ${m.username}")
        assertEquals(100.0, m.settings.runEnergy, "$how: ${m.username}")
        assertEquals(100, m.settings.specialEnergy, "$how: ${m.username}")
        assertFalse(core.api.isPoisoned(m), "$how: ${m.username} is still poisoned")
        assertTrue(m.skills.getLevel(Skills.DEFENCE) >= m.skills.getStaticLevel(Skills.DEFENCE), "$how: ${m.username}")
    }

    @Test
    fun a_wave_lost_or_left_heals_everyone_too() {
        // the queen's wave as well as the first; lost, left by the ladder, and ended by a teammate's leaving
        for (wave in listOf(1, 10)) for (how in listOf("lost", "left", "teammate left")) TestUtils.getMockPlayer("ba-lost").use { p ->
            TestUtils.getMockPlayer("ba-lost2").use { q ->
                ready(p); ready(q)
                BALobby.start(wave, if (how == "left") linkedMapOf(p to Role.ATTACKER) else linkedMapOf(p to Role.ATTACKER, q to Role.DEFENDER), null)
                val s = BASessions.of(p)!!
                settle(2, p, q)
                val team = s.members.keys.toList()
                for (m in team) wearDown(m)
                when (how) { "lost" -> s.end(false); "left" -> s.leave(p, true); else -> s.leave(q, true) }
                settle(3, p, q)
                assertTrue(s.over, how)
                for (m in team) assertReady(m, "wave $wave $how")
            }
        }
    }

    @Test
    fun a_solo_players_fall_heals_the_barbarians_and_one_falling_with_them_comes_back_to_the_lobby() {
        TestUtils.getMockPlayer("ba-fall-solo", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            val s = solo(p, Role.ATTACKER, 10)
            settle(2, p)
            val bots = s.members.keys.filter { it.isArtificial }
            for (b in bots) wearDown(b)
            val gear = bots[0].equipment.toArray().filterNotNull().map { it.id }
            p.impactHandler.manualHit(p, 200, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            settle(3, p)
            bots[0].impactHandler.manualHit(bots[0], 200, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            assertTrue(core.game.node.entity.combat.DeathTask.isDead(bots[0]))
            settle(25, p, *bots.toTypedArray())
            assertTrue(s.over); assertNull(BASessions.of(p))
            for (m in bots + p) assertReady(m, "fell")
            assertEquals(gear, bots[0].equipment.toArray().filterNotNull().map { it.id }, "the barbarian lost its gear")
            for (b in bots) assertEquals(BarbAssault.LOBBY.regionId, b.location.regionId, "${b.username} at ${b.location}")
        }
    }

    @Test
    fun one_who_falls_as_the_last_penance_dies_keeps_their_items() {
        TestUtils.getMockPlayer("ba-fall", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
            TestUtils.getMockPlayer("ba-stand").use { q ->
                ready(p); ready(q)
                BALobby.start(1, linkedMapOf(p to Role.ATTACKER, q to Role.DEFENDER), null)
                val s = BASessions.of(p)!!
                settle(1, p, q)
                p.inventory.add(Item(4151)); p.inventory.add(Item(11694)); p.inventory.add(Item(1127)); p.inventory.add(Item(1079)); p.inventory.add(Item(1163))
                // Given every Penance of the wave is out and dead, and one player on the way down in that same moment
                for (k in Kind.values()) s.spawned[k] = Kind.initial(k, 1) + Kind.reserve(k, 1)
                for (n in s.penance.toList()) n.clear()
                s.penance.clear()
                p.impactHandler.manualHit(p, 200, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
                assertTrue(core.game.node.entity.combat.DeathTask.isDead(p))
                settle(15, p, q)
                // Then the fall was the arena's safe one, and the wave is won for the one still standing
                for (id in intArrayOf(4151, 11694, 1127, 1079, 1163)) assertTrue(inInventory(p, id), "lost $id")
                assertNull(BASessions.of(p))
                assertEquals(2, BarbAssault.wave(q))
            }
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

    /** OSRS wiki, Penance Ranger: attack, defence, ranged, hitpoints and max hit in waves 1 to 9; wave 10's are wave 7's. */
    @Test
    fun every_waves_rangers_shoot_with_their_own_levels() {
        val table = arrayOf(intArrayOf(22, 21, 23, 20, 3), intArrayOf(27, 29, 24, 28, 4), intArrayOf(32, 33, 34, 29, 4), intArrayOf(41, 42, 40, 34, 5),
            intArrayOf(44, 46, 45, 41, 6), intArrayOf(51, 54, 52, 50, 6), intArrayOf(63, 61, 62, 50, 7), intArrayOf(69, 68, 70, 54, 8), intArrayOf(79, 80, 78, 58, 9))
        TestUtils.getMockPlayer("ba-ranger-levels").use { p ->
            for (wave in 1..10) {
                val r = BASession(wave).spawn(Kind.RANGER)
                val handler = r.getSwingHandler(false)
                assertEquals(core.game.node.entity.combat.CombatStyle.RANGE, handler.type, "wave $wave")
                assertEquals(table[if (wave == 10) 6 else wave - 1].toList(),
                    listOf(Skills.ATTACK, Skills.DEFENCE, Skills.RANGE).map { r.skills.getLevel(it) } + r.skills.lifepoints + handler.calculateHit(r, p, 1.0), "wave $wave")
                assertEquals(4, r.properties.attackSpeed, "wave $wave")
                r.clear()
            }
        }
    }

    /** The same for its Penance Fighter, with strength for ranged. */
    @Test
    fun every_waves_fighters_have_their_own_levels() {
        val table = arrayOf(intArrayOf(26, 25, 26, 28, 4), intArrayOf(28, 27, 29, 29, 3), intArrayOf(33, 34, 32, 32, 4), intArrayOf(36, 37, 38, 37, 5),
            intArrayOf(41, 44, 43, 38, 5), intArrayOf(50, 48, 48, 49, 6), intArrayOf(56, 52, 55, 50, 6), intArrayOf(60, 62, 61, 55, 7), intArrayOf(71, 66, 73, 56, 8))
        TestUtils.getMockPlayer("ba-fighter-levels").use { p ->
            for (wave in 1..10) {
                val f = BASession(wave).spawn(Kind.FIGHTER)
                assertEquals(table[if (wave == 10) 6 else wave - 1].toList(),
                    listOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH).map { f.skills.getLevel(it) } + f.skills.lifepoints + f.getSwingHandler(false).calculateHit(f, p, 1.0), "wave $wave")
                assertEquals(4, f.properties.attackSpeed, "wave $wave")
                f.clear()
            }
        }
    }

    /** OSRS wiki, Queen spawn; its combat level of 63 comes out of the same numbers. */
    @Test
    fun the_queens_spawn_has_its_own_levels() {
        TestUtils.getMockPlayer("ba-spawn-levels").use { p ->
            val n = core.game.node.entity.npc.NPC.create(BarbAssault.QUEEN_SPAWN, p.location)
            n.init()
            assertEquals(listOf(60, 62, 50, 45, 7, 4), listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE).map { n.skills.getLevel(it) } +
                n.skills.lifepoints + n.getSwingHandler(false).calculateHit(n, p, 1.0) + n.properties.attackSpeed)
            n.clear()
        }
    }

    @Test
    fun a_healer_poisons_a_player_then_mends_a_runner_and_without_runners_leaves_players_be() {
        TestUtils.getMockPlayer("ba-healer-mind").use { p ->
            val s = solo(p, Role.DEFENDER)
            walk(p, 3)
            for (k in Kind.values()) s.spawned[k] = 99
            for (n in s.penance.toList()) { s.penance.remove(n); s.runners.remove(n); s.healers.remove(n); n.clear() }
            for (m in s.members.keys.toList()) if (m !== p) s.leave(m, false)
            // Given a hurt runner that stands still, and a healer
            val runner = s.spawn(Kind.RUNNER)
            s.stunnedUntil[runner] = Int.MAX_VALUE
            runner.properties.teleportLocation = p.location.transform(-4, 2, 0)
            runner.skills.lifepoints = 1
            val healer = s.spawn(Kind.HEALER)
            healer.properties.teleportLocation = p.location.transform(4, 2, 0)
            settle(2, p)
            // Then the player is poisoned first, and the runner is mended after
            var poisonedAt = -1; var mendedAt = -1
            for (t in 0 until 100) {
                settle(1, p)
                if (poisonedAt < 0 && core.api.isPoisoned(p)) poisonedAt = t
                if (mendedAt < 0 && runner.skills.lifepoints == 5) mendedAt = t
                if (mendedAt >= 0) break
            }
            assertTrue(poisonedAt in 0 until mendedAt, "poisoned at $poisonedAt, mended at $mendedAt")
            assertFalse(healer.properties.combatPulse.isAttacking)
            // and with no runner about it goes for nobody
            s.penance.remove(runner); s.runners.remove(runner); runner.clear()
            core.api.curePoison(p)
            repeat(60) { settle(1, p); assertFalse(core.api.isPoisoned(p)); assertNull(s.healers[healer]?.target) }
        }
    }

    @Test
    fun a_runner_looks_for_food_zone_by_zone_from_the_north_east() {
        TestUtils.getMockPlayer("ba-runner-zones").use { p ->
            val s = solo(p, Role.DEFENDER)
            walk(p, 3)
            for (k in Kind.values()) s.spawned[k] = 99
            val runner = s.spawn(Kind.RUNNER)
            runner.location = s.at(31, 28)
            // Given food dropped to its west after food to its east, in the next zone
            s.dropBait(p, BarbAssault.BAIT[0], s.at(33, 28))
            s.baits.add(Bait(core.game.node.item.GroundItemManager.create(Item(BarbAssault.BAIT[1]), s.at(29, 28), p), 1, true, Int.MAX_VALUE))
            val mind = s.runners.getValue(runner)
            mind.heading = null
            while ((GameWorld.ticks - s.startedAt) % BASession.BEAT != BASession.LOOK) settle(1, p)
            s.tick()
            assertEquals(s.at(33, 28), mind.target?.item?.location)
        }
    }

    @Test
    fun a_ranger_shoots_from_where_it_stands_and_comes_out_of_its_cave() {
        TestUtils.getMockPlayer("ba-ranger-far").use { p ->
            val s = solo(p, Role.DEFENDER, 4)
            walk(p, 3)
            for (k in Kind.values()) s.spawned[k] = 99
            for (n in s.penance.toList()) { s.penance.remove(n); n.clear() }
            for (m in s.members.keys.toList()) if (m !== p) s.leave(m, false)
            s.stunnedUntil[s.spawn(Kind.RUNNER)] = Int.MAX_VALUE // one left at its cave, so the wave goes on
            val r = s.spawn(Kind.RANGER)
            val cave = r.location
            var furthest = 0.0 // it wanders, and may be back by its cave at any one moment
            repeat(100) { settle(1, p); furthest = maxOf(furthest, r.location.getDistance(cave)) }
            assertTrue(furthest > 2, "it stood at its cave")
            r.isWalks = false // it stays where it is put
            r.walkingQueue.reset()
            r.properties.teleportLocation = p.location.transform(6, 0, 0)
            settle(2, p)
            r.walkingQueue.reset()
            val from = r.location
            assertEquals(6.0, from.getDistance(p.location), "$from, ${p.location}")
            p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.setLevel(Skills.DEFENCE, 1)
            p.skills.lifepoints = p.skills.maximumLifepoints
            r.attack(p)
            var hurt = false
            repeat(40) { settle(1, p); if (p.skills.lifepoints < p.skills.maximumLifepoints) hurt = true }
            assertEquals(from, r.location, "it walked up")
            assertTrue(hurt, "none of its shots hit: $from to ${p.location}, attacking ${r.properties.combatPulse.isAttacking}")
        }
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
    fun the_clients_team_varps_give_every_member_and_their_role() {
        TestUtils.getMockPlayer("ba-roles").use { p ->
            TestUtils.getMockPlayer("ba-roles-bot", isBot = true).use { bot ->
                val s = solo(p, Role.ATTACKER)
                for (m in s.members.keys.toList()) if (m !== p) s.leave(m, false)
                s.members[p] = Role.DEFENDER
                s.members[bot] = Role.HEALER
                val was = p.index to bot.index
                try {
                    p.index = 7; bot.index = 2047
                    // the client's BaIds reads the same bits (its BaMinigameTest holds this very number)
                    assertEquals(listOf(7 or (1 shl 11) or ((2047 or (3 shl 11)) shl 13), 0, 0), BATrackerVarps.team(p).toList())
                } finally { p.index = was.first; bot.index = was.second }
                BATrackerVarps().tick()
                for (i in 0..2) assertEquals(BATrackerVarps.team(p)[i], core.api.getVarp(p, BATrackerVarps.TEAM + i))
                s.members.remove(bot)
                s.leave(p, false)
                BATrackerVarps().tick()
                for (i in 0..2) assertEquals(0, core.api.getVarp(p, BATrackerVarps.TEAM + i), "out of the wave, the team is forgotten")
            }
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

    @Test
    fun the_arena_keeps_its_own_runes_and_arrows() {
        TestUtils.getMockPlayer("ba-runes").use { p ->
            ready(p)
            val pouch = SlayerRewards.of(p).pouch
            pouch.add(560, 50) // their own
            BALobby.start(1, linkedMapOf(p to Role.DEFENDER), null)
            val s = BASessions.of(p)!!
            addItem(p, 560, 30); addItem(p, 556, 100); addItem(p, 888, 30) // a team-mate's, passed on
            RewardMoves.deposit(p, pouch, 560, 30)
            assertEquals(80, pouch.amount(560))
            s.leave(p, false)
            assertEquals(50, pouch.amount(560), "their own stay in the pouch, no more")
            for (id in listOf(556, 560, 888)) assertEquals(0, amountInInventory(p, id), "$id stays in the arena")
        }
    }

    @Test
    fun a_players_own_runes_leave_the_arena_with_them() {
        TestUtils.getMockPlayer("ba-own").use { p ->
            ready(p)
            val pouch = SlayerRewards.of(p).pouch
            pouch.add(560, 50)
            BALobby.start(1, linkedMapOf(p to Role.DEFENDER), null)
            RewardMoves.withdraw(p, pouch, 560, 20)
            BASessions.of(p)!!.leave(p, false)
            assertEquals(50, pouch.amount(560) + amountInInventory(p, 560))
        }
    }

    @Test
    fun an_imp_carries_nothing_out_of_the_arena() {
        TestUtils.getMockPlayer("ba-imp").use { p ->
            ImpBoxListener().defineInterfaceListeners()
            val s = solo(p, Role.ATTACKER)
            p.inventory.clear()
            addItem(p, 10027); addItem(p, 560, 30)
            val slot = p.inventory.getSlot(Item(560))
            repeat(20) { if (p.inventory[slot] != null) InterfaceListeners.run(p, Component(ImpBoxListener.RELEASE_IFACE), 155, 14, slot, 560) } // it refuses one in ten anyway
            assertEquals(30, amountInInventory(p, 560))
            assertEquals(0, p.bank.getAmount(560))
            s.leave(p, false)
        }
    }
}
