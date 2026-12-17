package content

import TestUtils
import content.minigame.soulwars.*
import core.api.getAttribute
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Soul Wars: the camp's barriers, a short game, the places changing hands, the avatars, zeal and Nomad's rewards. */
class SoulWarsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (content in listOf(SoulWarsClock(), SoulWarsListeners(), SoulWarsWaitingArea(), SoulWarsGameArea())) ClassScanner.loadContentInterface(content)
        }
    }

    @BeforeEach
    fun shortGame() {
        SoulWarsGame.lobbyTicks = 5
        SoulWarsGame.gameTicks = 400
        SoulWarsGame.reset()
    }

    private fun settle(p: Player) {
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun intoRoom(p: Player, team: SoulWarsTeam) {
        p.location = team.lobbyOut
        SoulWarsListeners.passLobbyBarrier(p, team)
        settle(p)
    }

    @Test
    fun the_lobby_barriers_take_players_in_their_teams_capes_and_keep_capes_and_food_out() {
        TestUtils.getMockPlayer("sw-blue").use { blue ->
            TestUtils.getMockPlayer("sw-caped").use { caped ->
                intoRoom(blue, SoulWarsTeam.BLUE)
                assertTrue(SoulWarsTeam.BLUE.waitingRoom.insideBorder(blue.location), "in the blue room, got ${blue.location}")
                assertEquals(SoulWarsTeam.BLUE, SoulWarsGame.waitingTeamOf(blue))
                assertEquals(SoulWars.BLUE_CAPE, blue.equipment[1]?.id)

                caped.equipment.replace(Item(1007), 1) // a red cape of one's own
                intoRoom(caped, SoulWarsTeam.RED)
                assertNull(SoulWarsGame.waitingTeamOf(caped), "no cape over the barrier")
                caped.equipment.replace(null, 1)
                caped.inventory.add(Item(379)) // a lobster
                intoRoom(caped, SoulWarsTeam.RED)
                assertNull(SoulWarsGame.waitingTeamOf(caped), "no food over the barrier")
            }
        }
    }

    @Test
    fun a_game_starts_the_obelisk_falls_to_the_bigger_side_and_fragments_weaken_the_enemy_avatar() {
        TestUtils.getMockPlayer("sw-b1").use { b1 ->
            TestUtils.getMockPlayer("sw-r1").use { r1 ->
                intoRoom(b1, SoulWarsTeam.BLUE); intoRoom(r1, SoulWarsTeam.RED)
                TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                settle(b1); settle(r1)
                assertTrue(SoulWarsGame.running)
                assertEquals(SoulWarsTeam.BLUE, SoulWarsGame.teamOf(b1))
                assertTrue(SoulWarsTeam.BLUE.spawnRoom.insideBorder(b1.location), "blue spawn room, got ${b1.location}")
                assertTrue(b1.properties.isSafeZone, "a safe game")

                // Given blue alone on the obelisk, When the meter runs, Then blue holds it
                b1.location = Location(1884, 3229, 0)
                TestUtils.advanceTicks(SoulWarsGame.captureTicks + 1, false)
                assertEquals(SoulWarsTeam.BLUE, SoulWarsGame.obeliskOwner)

                // When blue offers five fragments, Then the red avatar needs five levels fewer
                b1.inventory.add(Item(SoulWars.SOUL_FRAGMENT, 5))
                assertTrue(SoulWarsGame.offerFragments(b1))
                assertEquals(95, SoulWarsGame.avatarLevel[SoulWarsTeam.RED])
                // and red, not holding it, can't
                r1.inventory.add(Item(SoulWars.SOUL_FRAGMENT, 1))
                assertFalse(SoulWarsGame.offerFragments(r1))
            }
        }
    }

    @Test
    fun the_side_whose_avatar_died_less_wins_three_zeal_and_the_other_one() {
        TestUtils.getMockPlayer("sw-b2").use { b ->
            TestUtils.getMockPlayer("sw-r2").use { r ->
                intoRoom(b, SoulWarsTeam.BLUE); intoRoom(r, SoulWarsTeam.RED)
                TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                settle(b); settle(r)
                SoulWarsGame.avatarDied(SoulWarsTeam.RED)
                assertEquals(SoulWars.START_SLAYER_LEVEL, SoulWarsGame.avatarLevel[SoulWarsTeam.RED], "it rises at level 100")
                b.inventory.add(Item(SoulWars.BANDAGES, 3))
                SoulWarsGame.endGame()
                settle(b); settle(r)
                assertEquals(platform.scaling.Scaling.minigamePoints(3), SoulWarsGame.zeal(b))
                assertEquals(platform.scaling.Scaling.minigamePoints(1), SoulWarsGame.zeal(r))
                assertFalse(b.inventory.contains(SoulWars.BANDAGES, 1), "the island's things stay on it")
                assertTrue(SoulWars.CAMP.insideBorder(b.location), "back in the camp, got ${b.location}")
            }
        }
    }

    @Test
    fun an_empty_activity_bar_sends_a_player_home_and_bars_the_rooms_for_ten_minutes() {
        TestUtils.getMockPlayer("sw-idle").use { idle ->
            TestUtils.getMockPlayer("sw-busy").use { busy ->
                intoRoom(idle, SoulWarsTeam.BLUE); intoRoom(busy, SoulWarsTeam.RED)
                TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                settle(idle); settle(busy)
                setAttribute(idle, "sw:activity", 1)
                TestUtils.advanceTicks(2, false)
                assertNull(SoulWarsGame.teamOf(idle), "kicked")
                assertNotNull(SoulWarsGame.joinError(idle), "and barred")
                // for ten minutes of the clock, which a restart does not set back as it does the world's ticks
                val left = getAttribute<Number>(idle, "/save:soulwars:ban-until", 0).toLong() - platform.clock.GameClock.wallMillis()
                assertTrue(left in 9 * 60_000L..10 * 60_000L, "the ban runs ten minutes of the clock: $left ms left")
            }
        }
    }

    /** The wiki's five minutes of idling, on the dev world's 100 ms tick and Express's 400 ms alike. */
    @Test
    fun an_idle_players_bar_empties_in_five_minutes_of_real_time_on_any_tick() {
        val tickMs = core.ServerConstants.TICK_MS
        try {
            for (ms in listOf(100L, 400L)) {
                core.ServerConstants.TICK_MS = ms
                SoulWarsGame.gameTicks = 20 * core.tools.ticksPerMinute
                SoulWarsGame.reset()
                TestUtils.getMockPlayer("sw-idle-$ms").use { idle ->
                    TestUtils.getMockPlayer("sw-other-$ms").use { other ->
                        intoRoom(idle, SoulWarsTeam.BLUE); intoRoom(other, SoulWarsTeam.RED)
                        TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                        settle(idle); settle(other)
                        for (p in listOf(idle, other)) setAttribute(p, "sw:activity", SoulWarsGame.ACTIVITY_MAX)
                        val fiveMinutes = (300_000 / ms).toInt()
                        TestUtils.advanceTicks(fiveMinutes - 2, false)
                        assertNotNull(SoulWarsGame.teamOf(idle), "still in a moment before five minutes at $ms ms a tick")
                        TestUtils.advanceTicks(3, false)
                        assertNull(SoulWarsGame.teamOf(idle), "out at five minutes at $ms ms a tick")
                    }
                }
            }
        } finally { core.ServerConstants.TICK_MS = tickMs }
    }

    @Test
    fun bones_are_buried_only_where_the_team_may_and_raise_the_avatar_at_most_to_100() {
        TestUtils.getMockPlayer("sw-burier").use { p ->
            TestUtils.getMockPlayer("sw-foe").use { foe ->
                intoRoom(p, SoulWarsTeam.BLUE); intoRoom(foe, SoulWarsTeam.RED)
                TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                settle(p); settle(foe)
                p.inventory.add(Item(SoulWars.BONES, 1))
                p.location = Location(1886, 3231, 0) // the obelisk: no graveyard
                assertFalse(SoulWarsGame.buryBones(p, Item(SoulWars.BONES)))
                SoulWarsGame.avatarLevel[SoulWarsTeam.BLUE] = 90
                p.location = Location(1810, 3240, 0) // its own base
                repeat(20) { p.inventory.add(Item(SoulWars.BONES)); SoulWarsGame.buryBones(p, Item(SoulWars.BONES)) }
                val level = SoulWarsGame.avatarLevel.getValue(SoulWarsTeam.BLUE)
                assertTrue(level in 91..100, "about half of twenty bones raise it: $level")
            }
        }
    }

    /** The avatar's blows are melee, and Protect from Melee stops them: the prayer drains only as it does anywhere. */
    @Test
    fun protect_from_melee_stops_the_avatars_blows() {
        TestUtils.getMockPlayer("sw-tank").use { p ->
            TestUtils.getMockPlayer("sw-still").use { still ->
                intoRoom(p, SoulWarsTeam.BLUE); intoRoom(still, SoulWarsTeam.RED)
                TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                settle(p); settle(still)
                val melee = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE
                for (x in listOf(p, still)) {
                    x.skills.setStaticLevel(Skills.PRAYER, 99); x.skills.rechargePrayerPoints()
                    x.skills.setStaticLevel(Skills.DEFENCE, 1)
                    assertTrue(x.prayer.toggle(melee))
                }
                p.location = Location(1960, 3214, 0) // the red avatar's pen
                still.location = Location(1964, 3240, 0) // red's base, away from it
                TestUtils.advanceTicks(60, false)
                val avatar = SoulWarsGame.avatars.getValue(SoulWarsTeam.RED)
                assertEquals(p, avatar.properties.combatPulse.getVictim(), "the avatar fights the enemy in its pen")
                assertEquals(p.skills.maximumLifepoints, p.skills.lifepoints, "no blow lands through the prayer")
                assertEquals(still.skills.prayerPoints, p.skills.prayerPoints, 1.0, "the prayer drains as it does away from the avatar")
            }
        }
    }

    /** The wiki: twelve pyrefiends and twelve jellies, the game's own (drops: fragments and bones), and no other creature. */
    @Test
    fun the_field_holds_twelve_pyrefiends_twelve_jellies_and_no_creature_of_the_world_besides() {
        val island = core.game.world.map.zone.ZoneBorders(1792, 3136, 1983, 3263)
        val strays = core.game.world.repository.Repository.npcs.filter { it.isActive && island.insideBorder(it.location) && it.id !in 9100..9113 }
        assertTrue(strays.isEmpty(), "the world's own NPCs on the island: ${strays.map { "${it.name} ${it.id} @${it.location}" }}")
        TestUtils.getMockPlayer("sw-c1").use { b ->
            TestUtils.getMockPlayer("sw-c2").use { r ->
                intoRoom(b, SoulWarsTeam.BLUE); intoRoom(r, SoulWarsTeam.RED)
                TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                assertTrue(SoulWarsGame.running)
                val ids = SoulWarsGame.creatures().map { it.id }
                assertEquals(12, ids.count { it == SoulWars.PYREFIEND }, "pyrefiends")
                assertEquals(12, ids.count { it == SoulWars.JELLY }, "jellies")
            }
        }
    }

    /** The wiki: the avatar cannot leave its enclosure. A foe who steps out of the pen is let go, not chased out. */
    @Test
    fun the_avatar_lets_a_foe_go_at_its_pens_edge_and_stays_in_its_den() {
        TestUtils.getMockPlayer("sw-bait").use { p ->
            TestUtils.getMockPlayer("sw-bait2").use { other ->
                intoRoom(p, SoulWarsTeam.BLUE); intoRoom(other, SoulWarsTeam.RED)
                TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
                settle(p); settle(other)
                p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
                val pen = SoulWarsTeam.RED.avatarPen
                p.location = Location(1960, 3214, 0)
                TestUtils.advanceTicks(10, false)
                val avatar = SoulWarsGame.avatars.getValue(SoulWarsTeam.RED)
                assertEquals(p, avatar.properties.combatPulse.getVictim(), "it fights the foe in its pen")
                // When the foe stands out of the pen, Then it lets go and stays in
                p.location = Location(pen.southWestX - 4, pen.southWestY + 6, 0)
                TestUtils.advanceTicks(20, false)
                assertNotEquals(p, avatar.properties.combatPulse.getVictim(), "it chased the foe out")
                assertTrue(pen.insideBorder(avatar.location), "the avatar left its den: ${avatar.location}")
                // Given the avatar in its pen's far corner, well off its spot, When a foe comes into the pen beside it,
                // Then it fights there: anywhere in the pen is its ground
                avatar.properties.combatPulse.stop(); avatar.walkingQueue.reset()
                avatar.location = Location(pen.southWestX + 1, pen.southWestY + 1, 0)
                p.location = Location(pen.southWestX, pen.southWestY, 0)
                TestUtils.advanceTicks(10, false)
                assertEquals(p, avatar.properties.combatPulse.getVictim(), "the avatar off its spot let the foe in its pen be")
                // and drawn out of the pen, it walks back in
                avatar.properties.combatPulse.stop(); p.location = Location(3093, 3493, 0)
                avatar.location = Location(pen.southWestX - 3, pen.southWestY + 4, 0)
                TestUtils.advanceTicks(30, false)
                assertTrue(pen.insideBorder(avatar.location), "the avatar stayed out of its pen: ${avatar.location}")
            }
        }
    }

    @Test
    fun a_lobby_of_bots_alone_starts_no_game() {
        val bot = core.game.bots.AIPlayer(SoulWarsTeam.BLUE.lobbyOut, "sw-lonebot")
        val bot2 = core.game.bots.AIPlayer(SoulWarsTeam.RED.lobbyOut, "sw-lonebot2")
        try {
            SoulWarsListeners.passLobbyBarrier(bot, SoulWarsTeam.BLUE); settle(bot)
            SoulWarsListeners.passLobbyBarrier(bot2, SoulWarsTeam.RED); settle(bot2)
            assertEquals(SoulWarsTeam.BLUE, SoulWarsGame.waitingTeamOf(bot))
            TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 5, false)
            assertFalse(SoulWarsGame.running, "bots started a game with no person in it")
        } finally { SoulWarsGame.leave(bot); SoulWarsGame.leave(bot2); bot.clear(); bot2.clear() }
    }

    @Test
    fun zeal_buys_the_wikis_experience_charms_and_pets() {
        // the wiki's tables: 25 and 34 give one band, 35 the next; 98+ the most (8,400)
        assertEquals(525, SoulWarsRewards.xpPerZeal(Skills.ATTACK, 25))
        assertEquals(525, SoulWarsRewards.xpPerZeal(Skills.STRENGTH, 34))
        assertEquals(1050, SoulWarsRewards.xpPerZeal(Skills.DEFENCE, 35))
        assertEquals(8400, SoulWarsRewards.xpPerZeal(Skills.HITPOINTS, 99))
        assertEquals(480, SoulWarsRewards.xpPerZeal(Skills.RANGE, 25))
        assertEquals(270, SoulWarsRewards.xpPerZeal(Skills.PRAYER, 25))
        assertEquals(82, SoulWarsRewards.xpPerZeal(Skills.SLAYER, 25))
        assertEquals(0, SoulWarsRewards.xpPerZeal(Skills.ATTACK, 24))
        assertEquals(14, SoulWarsRewards.Charm.GOLD.count(60))
        assertEquals(45, SoulWarsRewards.Charm.BLUE.count(138))

        TestUtils.getMockPlayer("sw-shopper").use { p ->
            p.skills.setStaticLevel(Skills.ATTACK, 40); p.skills.setLevel(Skills.ATTACK, 40)
            setAttribute(p, SoulWarsGame.ZEAL, 200)
            val before = p.skills.getExperience(Skills.ATTACK)
            assertTrue(SoulWarsRewards.buyXp(p, Skills.ATTACK, 100))
            assertEquals(100, SoulWarsGame.zeal(p))
            assertTrue(p.skills.getExperience(Skills.ATTACK) - before >= 100 * 1050 * 1.1 - 1, "a hundred at once is a tenth more")

            assertFalse(SoulWarsRewards.buyPet(p, SoulWarsRewards.Pet.BABY_KURASK), "no trophy, no pet")
            p.inventory.add(Item(7978)) // a kurask head
            assertTrue(SoulWarsRewards.buyPet(p, SoulWarsRewards.Pet.BABY_KURASK))
            assertTrue(p.inventory.contains(SoulWars.BABY_KURASK, 1))
            assertEquals(30, getAttribute(p, SoulWarsGame.ZEAL, 0))
            assertTrue(SoulWarsRewards.GAMBLE_PRIZES.none { it.first == 995 }, "Gamble! pays no coins (E7)")
        }
    }

    /** A death no player caused leaves the bones and fragments for anyone in the game. */
    @Test
    fun what_falls_with_a_player_no_player_killed_is_anyones() {
        TestUtils.getMockPlayer("sw-b5").use { b -> TestUtils.getMockPlayer("sw-r5").use { r ->
            intoRoom(b, SoulWarsTeam.BLUE); intoRoom(r, SoulWarsTeam.RED)
            TestUtils.advanceTicks(SoulWarsGame.lobbyTicks + 1, false)
            settle(b); settle(r)
            val at = Location(1884, 3229, 0)
            b.location = at
            b.inventory.add(Item(SoulWars.SOUL_FRAGMENT, 5))
            SoulWarsGame.died(b, null)
            for (id in listOf(SoulWars.BONES, SoulWars.SOUL_FRAGMENT)) assertNotNull(core.game.node.item.GroundItemManager.get(id, at, r), "item $id")
        } }
    }
}
