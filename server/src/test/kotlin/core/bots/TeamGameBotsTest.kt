package core.bots

import TestUtils
import content.item.ItemQuestRequirementListener
import content.minigame.castlewars.*
import content.minigame.soulwars.*
import content.scenery.DoorManagingPlugin
import content.scenery.LadderManagingPlugin
import core.game.global.action.EquipHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.agent.nav.Nav
import platform.agent.nav.NavTicker
import platform.bots.minigames.Arm
import platform.bots.minigames.Arms
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.Pvp
import platform.bots.minigames.Tactics
import platform.bots.minigames.castlewars.CastleWarsBots
import platform.bots.minigames.castlewars.CwBrains
import platform.bots.minigames.castlewars.CwPlan
import platform.bots.minigames.castlewars.CwRole
import platform.bots.minigames.castlewars.CwWay
import platform.bots.minigames.soulwars.SoulWarsBots
import platform.bots.minigames.soulwars.SwJob
import platform.bots.minigames.soulwars.SwPlan
import platform.bots.minigames.soulwars.SwRole
import platform.rl.Castle

/** Castle Wars' and Soul Wars' bots: two even sides built around the people, and the tactics they play with. */
class TeamGameBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            GameWorld.settings?.enable_castle_wars = true
            ClassScanner.definePlugins(DoorManagingPlugin(), LadderManagingPlugin())
            for (c in listOf(EquipHandler(), ItemQuestRequirementListener(), CastleWarsClock(), CastleWarsListeners(), CastleWarsWaitingArea(), CastleWarsGameArea(), CastleWarsCatapult(),
                SoulWarsClock(), SoulWarsListeners(), SoulWarsWaitingArea(), SoulWarsGameArea(), NavTicker(), MinigameBotsTicker())) ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach fun off() { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); MinigameBots.controllers.forEach { it.clear() }; CastleWarsGame.reset(); SoulWarsGame.reset() }

    private fun only(key: String, n: Int) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride[key] = n
    }

    private fun Player.levels(lv: Int) = apply {
        for (s in 0 until Skills.NUM_SKILLS) { skills.setStaticLevel(s, lv); skills.setLevel(s, lv) }
        if (lv < 10) { skills.setStaticLevel(Skills.HITPOINTS, 10); skills.setLevel(Skills.HITPOINTS, 10) }
        skills.updateCombatLevel()
    }

    private fun until(ticks: Int, done: () -> Boolean) { var n = 0; while (!done() && n++ < ticks) TestUtils.advanceTicks(1, false); assertTrue(done()) }

    private fun castleGame(p: Player, bots: Int = 32) {
        CastleWarsGame.waitTicks = 120; CastleWarsGame.gameTicks = 2000; CastleWarsGame.reset(); only("cw", bots)
        p.location = Location(2442, 3090, 0)
        until(300) { CastleWarsBots.bots.size >= bots }
        joinCastle(p, CastleWarsTeam.SARADOMIN)
        until(500) { CastleWarsGame.running }
        TestUtils.advanceTicks(2, false)
    }

    private fun joinCastle(p: Player, team: CastleWarsTeam) {
        val portal = if (team == CastleWarsTeam.SARADOMIN) CastleWars.joinSaradominTeamPortal else CastleWars.joinZamorakTeamPortal
        InteractionListeners.get(portal, IntType.SCENERY.ordinal, "Enter")!!.invoke(p, Scenery(portal, Location(2438, 3096, 0)))
    }

    /** The two sides of a full game are the same row of players: as strong as each other, one maxed on each. */
    private fun even(sides: List<Collection<Player>>, person: Player, what: String) {
        val levels = sides.map { side -> side.map { it.properties.currentCombatLevel }.sorted() }
        assertEquals(levels[0].size, levels[1].size, "$what: $levels")
        assertTrue(Math.abs(levels[0].average() - levels[1].average()) <= 4, "$what: even sides, $levels")
        val cb = person.properties.currentCombatLevel
        for ((side, l) in sides.zip(levels)) {
            val maxed = side.filter { it !== person && it.properties.currentCombatLevel >= Levels.MAXED }
            assertEquals(1, maxed.size, "$what: one maxed player a side, $l")
            assertEquals(99, maxed.single().skills.getStaticLevel(Skills.STRENGTH))
            assertTrue(l.count { Math.abs(it - cb) <= 20 } >= l.size / 2, "$what: most about $cb, $l")
        }
        assertEquals(sides[0].count { it.isArtificial } + 1, sides[1].count { it.isArtificial })
    }

    @Test fun a_castle_wars_game_is_two_even_sides_about_a_middling_and_a_brand_new_person() {
        for (lv in listOf(42, 1)) {
            TestUtils.getMockPlayer("cw-even-$lv").use { p ->
                p.levels(lv); castleGame(p)
                even(CastleWarsTeam.values().map { CastleWarsGame.playing.getValue(it) }, p, "a person of ${p.properties.currentCombatLevel}")
                val sharp = CastleWarsBots.bots.filter { Levels.maxed(it.memory["match:place"] as? Int ?: 0) && it.player.properties.currentCombatLevel >= Levels.MAXED && CastleWarsGame.teamOf(it.player) != null }
                assertEquals(2, sharp.size)
                assertTrue(sharp.all { it.profile.gearTier == 7 && it.profile.competence >= Competence.SKILLED }, "the maxed one has the top gear and plays well")
                for (b in CastleWarsBots.bots) CastleWarsGame.teamOf(b.player)?.let { assertTrue(b.player.equipment.contains(it.cloak, 1), "${b.name} in its colours") }
            }
            off()
        }
    }

    @Test fun a_soul_wars_game_is_two_even_sides_about_a_middling_and_a_brand_new_person() {
        for (lv in listOf(42, 1)) {
            TestUtils.getMockPlayer("sw-even-$lv").use { p ->
                p.levels(lv)
                SoulWarsGame.lobbyTicks = 200; SoulWarsGame.gameTicks = 2000; SoulWarsGame.reset(); only("sw", 32)
                p.location = Location(1891, 3177, 0)
                until(300) { SoulWarsBots.bots.size >= 32 }
                p.location = SoulWarsTeam.BLUE.lobbyOut
                SoulWarsListeners.passLobbyBarrier(p, SoulWarsTeam.BLUE)
                p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
                until(500) { SoulWarsGame.running }
                TestUtils.advanceTicks(2, false)
                even(SoulWarsTeam.values().map { SoulWarsGame.playing.getValue(it) }, p, "a person of ${p.properties.currentCombatLevel}")
            }
            off()
        }
    }

    @Test fun two_people_far_apart_each_have_players_about_them_and_a_bot_that_joins_takes_the_empty_place() {
        TestUtils.getMockPlayer("cw-low").use { low -> TestUtils.getMockPlayer("cw-high").use { high ->
            low.levels(30); high.levels(80)
            CastleWarsGame.waitTicks = 120; CastleWarsGame.gameTicks = 2000; CastleWarsGame.reset(); only("cw", 32)
            low.location = Location(2442, 3090, 0); high.location = Location(2442, 3091, 0)
            until(300) { CastleWarsBots.bots.size >= 32 }
            joinCastle(low, CastleWarsTeam.SARADOMIN); joinCastle(high, CastleWarsTeam.ZAMORAK)
            until(500) { CastleWarsGame.running }
            TestUtils.advanceTicks(2, false)
            fun side(t: CastleWarsTeam) = CastleWarsGame.playing.getValue(t).map { it.properties.currentCombatLevel }.sorted()
            for (t in CastleWarsTeam.values()) for (p in listOf(low, high))
                assertTrue(side(t).count { Math.abs(it - p.properties.currentCombatLevel) <= 15 } >= 4, "$t about ${p.properties.currentCombatLevel}: ${side(t)}")
            assertTrue(Math.abs(side(CastleWarsTeam.SARADOMIN).average() - side(CastleWarsTeam.ZAMORAK).average()) <= 4, "${side(CastleWarsTeam.SARADOMIN)} v ${side(CastleWarsTeam.ZAMORAK)}")
            // the maxed one goes: whoever comes in for it is the maxed one
            val gone = CastleWarsBots.bots.first { CastleWarsGame.teamOf(it.player) == CastleWarsTeam.ZAMORAK && it.player.properties.currentCombatLevel >= Levels.MAXED }
            CastleWarsBots.despawn(gone)
            until(300) { CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).size == 13 }
            TestUtils.advanceTicks(2, false)
            assertEquals(1, CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).count { it.isArtificial && it.properties.currentCombatLevel >= Levels.MAXED }, "${side(CastleWarsTeam.ZAMORAK)}")
        } }
    }

    // ---- Castle Wars' tactics ---------------------------------------------------------------------------------------

    /** A bot of [skill] on [team] at [at], in a game nobody has started: it decides when asked. */
    private fun fighter(team: CastleWarsTeam, at: Location, skill: Competence, role: CwRole = CwRole.PKER): MinigameBot = CastleWarsBots.spawn(at).also {
        CastleWarsBots.refit(it, BotProfile(role.name, Levels.combat(70, 0), 5, 0.9, skill))
        CastleWarsGame.playing.getValue(team).add(it.player)
    }

    @Test fun a_good_player_steps_out_of_a_clump_with_a_mage_about_and_a_novice_does_not() {
        only("cw", 0)
        val at = Location(2400, 3100, 0)
        TestUtils.getMockPlayer("cw-mage").use { mage ->
            mage.location = at.transform(6, 0, 0)
            mage.equipment.replace(Item(4675), EquipmentContainer.SLOT_WEAPON)
            val good = fighter(CastleWarsTeam.SARADOMIN, at, Competence.ELITE)
            val novice = fighter(CastleWarsTeam.SARADOMIN, at.transform(1, 0, 0), Competence.NOVICE)
            val side = listOf(good.player, novice.player)
            assertFalse(Tactics.spread(novice, side, listOf(mage)))
            assertFalse(Tactics.spread(good, side, emptyList()), "no mage, no need")
            assertTrue(Tactics.spread(good, side, listOf(mage)))
            until(5) { good.player.location.getDistance(novice.player.location) >= 2 }
        }
    }

    @Test fun a_castle_wars_side_goes_after_only_who_its_players_can_see() {
        CastleWarsGame.reset(); CwPlan.reset(); only("cw", 0)
        val team = CastleWarsTeam.SARADOMIN
        TestUtils.getMockPlayer("cw-hid").use { intruder ->
            intruder.location = team.standLocation
            CastleWarsGame.playing.getValue(team.other).add(intruder)
            val guard = fighter(team, Location(2373, 3105, 0), Competence.ELITE, CwRole.DEFENDER)
            assertFalse(CwBrains.instincts(guard, team), "nobody of the side has seen the intruder: ${guard.task}")
            fighter(team, team.standLocation.transform(-1, 0, 0), Competence.NOVICE)
            TestUtils.advanceTicks(1, false)
            assertTrue(CwBrains.instincts(guard, team))
            assertTrue(guard.task.startsWith("defending the castle"), guard.task)
        }
    }

    @Test fun a_side_two_down_sends_a_guard_forward_and_novices_keep_their_job() {
        CastleWarsGame.reset(); CwPlan.reset(); only("cw", 0)
        val team = CastleWarsTeam.SARADOMIN
        val guards = listOf(Competence.NOVICE, Competence.SKILLED, Competence.NOVICE).mapIndexed { i, c -> fighter(team, Location(2400 + i, 3100, 0), c, CwRole.DEFENDER) }
        CastleWarsGame.score[team.other] = 3
        val plan = CwPlan.of(team)
        repeat(3) { plan.settle(guards) }
        assertEquals(listOf(CwRole.DEFENDER, CwRole.RUNNER, CwRole.DEFENDER), guards.map { plan.job(it) })
    }

    @Test fun with_both_standards_gone_the_carrier_shelters_by_its_stand_and_its_side_goes_for_theirs() {
        CastleWarsGame.reset(); CwPlan.reset(); only("cw", 0)
        val team = CastleWarsTeam.SARADOMIN
        TestUtils.getMockPlayer("cw-keeper").use { thief ->
            thief.location = team.other.standLocation
            CastleWarsGame.playing.getValue(team.other).add(thief)
            val carrier = fighter(team, team.standLocation.transform(-1, 0, 0), Competence.SKILLED, CwRole.RUNNER)
            val rest = (1..3).map { fighter(team, Location(2400 + it, 3100, 0), Competence.SKILLED) }
            CastleWarsGame.flagCarrier[team.other] = carrier.player; CastleWarsGame.flagCarrier[team] = thief
            CastleWarsTeam.values().forEach { CastleWarsGame.flagState[it] = FlagState.TAKEN }
            CwBrains.instincts(carrier, team)
            assertEquals("holding their standard by our stand", carrier.task)
            rest.forEach { CwBrains.instincts(it, team) }
            assertTrue(rest.all { it.task.startsWith("chasing ") }, "${rest.map { it.task }}")
        }
    }

    @Test fun a_carrier_keeps_the_standard_in_hand_where_a_fighter_would_change_its_weapon() {
        CastleWarsGame.reset(); CwPlan.reset(); only("cw", 0)
        val team = CastleWarsTeam.SARADOMIN
        TestUtils.getMockPlayer("cw-praying").use { foe ->
            // Given a bot with a whip and a crossbow, its swing due at someone praying against the whip
            val whip = 4151; val crossbow = 9185
            val bot = fighter(team, Location(2400, 3100, 0), Competence.ELITE)
            val p = bot.player
            p.levels(99); foe.levels(99)
            foe.location = p.location.transform(1, 0, 0)
            CastleWarsGame.playing.getValue(team.other).add(foe)
            TestUtils.advanceTicks(1, false)
            foe.prayer.toggle(PrayerType.PROTECT_FROM_MELEE)
            fun dueIn(held: Int): Int? {
                p.equipment.clear(); p.inventory.clear()
                p.equipment.replace(Item(held), EquipmentContainer.SLOT_WEAPON); p.setAttribute(Gear.MAIN, whip); p.setAttribute(Gear.SPEC, 0)
                p.inventory.add(Item(crossbow)); if (held != whip) p.inventory.add(Item(whip))
                p.equipment.replace(Item(9144, 100), EquipmentContainer.SLOT_ARROWS)
                p.setAttribute(Arms.KEY, linkedMapOf(Pvp.Style.MELEE to Arm(Pvp.Style.MELEE, whip, hashMapOf()), Pvp.Style.RANGED to Arm(Pvp.Style.RANGED, crossbow, hashMapOf())))
                Pvp.engage(bot, foe)
                p.properties.combatPulse.setNextAttack(1)
                repeat(6) { bot.memory.remove("pvp:swapAt"); Pvp.tick(bot) }
                return p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id
            }
            assertEquals(crossbow, dueIn(whip), "a fighter shoots past the prayer")
            // When it carries their standard, Then that stays in its hands
            CastleWarsGame.flagCarrier[team.other] = p
            assertEquals(team.other.flag, dueIn(team.other.flag))
        }
    }

    @Test fun runners_go_round_by_the_stepping_stones_and_under_by_the_tunnels() {
        Nav.init(listOf(9520, 9620, 9876))
        TestUtils.getMockPlayer("cw-ways").use { p ->
            p.levels(60); castleGame(p, 12)
            val team = CastleWarsTeam.SARADOMIN
            val mine = CastleWarsBots.bots.filter { CastleWarsGame.teamOf(it.player) == team }.take(2)
            for ((bot, way) in mine.zip(listOf(CwWay.STONES, CwWay.TUNNEL))) {
                bot.profile = BotProfile(CwRole.RUNNER.name, bot.profile.levels, bot.profile.gearTier, 0.4, Competence.ELITE)
                bot.memory["way"] = way
            }
            var stones = false; var under = false; var up = false
            until(400) {
                for (bot in mine) { if (bot.memory["way"] == null) bot.memory["way"] = if (bot === mine[0]) CwWay.STONES else CwWay.TUNNEL }
                stones = stones || mine[0].player.location in Castle.STONES
                under = under || mine[1].player.location.y > 9000
                up = up || under && team.other.castle.insideBorder(mine[1].player.location.x, mine[1].player.location.y)
                stones && up
            }
        }
    }

    // ---- Soul Wars' tactics -----------------------------------------------------------------------------------------

    /** A game under way of nobody but the bots a test adds with [soldier]. */
    private fun soulGame() { SoulWarsGame.gameTicks = 2000; SoulWarsGame.reset(); SwPlan.reset(); only("sw", 0); SoulWarsGame.startGame() }

    private fun soldier(team: SoulWarsTeam, at: Location, role: SwRole, slayer: Int, skill: Competence = Competence.SKILLED): MinigameBot = SoulWarsBots.spawn(at).also {
        SoulWarsBots.refit(it, BotProfile(role.name, Levels.combat(70, 0) + (Skills.SLAYER to slayer), 5, 0.9, skill))
        SoulWarsGame.playing.getValue(team).add(it.player)
    }

    @Test fun a_side_goes_for_the_avatar_once_enough_of_it_have_the_slayer_and_a_third_hunts_on() {
        soulGame()
        val team = SoulWarsTeam.BLUE
        val side = List(8) { soldier(team, Location(1880 + it, 3231, 0), if (it < 6) SwRole.SLAYER else SwRole.FIGHTER, if (it < 4) 80 else if (it < 6) 40 else 20) }
        val hunters = { side.filter { SwPlan.of(team).job(it) == SwJob.HUNT } }
        SoulWarsGame.graveOwner[Graveyard.WEST] = team; SoulWarsGame.graveOwner[Graveyard.EAST] = team
        SwPlan.of(team).settle(side)
        assertTrue(side.none { SwPlan.of(team).job(it) == SwJob.PUSH }, "nobody can hurt it at level 100")
        SoulWarsGame.avatarLevel[team.other] = 75
        SwPlan.of(team).settle(side)
        val push = side.filter { SwPlan.of(team).job(it) == SwJob.PUSH }
        assertTrue(push.count { it.level(Skills.SLAYER) == 80 } >= 3, "those with the Slayer for it")
        assertTrue(push.any { SoulWarsBots.role(it) == SwRole.FIGHTER }, "and fighters to cover them")
        assertEquals(3, hunters().size, "a third still brings fragments")
        assertEquals(2, hunters().count { it.level(Skills.SLAYER) == 40 }, "those who can't hurt it yet first")
        SoulWarsGame.avatars.getValue(team.other).let { it.skills.lifepoints = it.skills.maximumLifepoints / 3 }
        SwPlan.of(team).settle(side)
        assertTrue(side.count { SwPlan.of(team).job(it) == SwJob.PUSH } >= 5, "all in once it is nearly down")
        // on it, one with the Slayer stays on it
        val hitter = push.first { it.level(Skills.SLAYER) == 80 }
        hitter.player.location = team.other.avatarSpawn.transform(0, 5, 0)
        TestUtils.advanceTicks(1, false)
        hitter.memory.clear(); hitter.memory["pvp:prays"] = true
        until(20) { hitter.nextAct = 0; SoulWarsBots.play(hitter, team); hitter.player.properties.combatPulse.getVictim() === SoulWarsGame.avatars[team.other] && hitter.player.prayer.get(PrayerType.PROTECT_FROM_MELEE) }
    }

    @Test fun a_load_of_fragments_is_offered_whatever_its_carrier_was_about() {
        soulGame()
        val team = SoulWarsTeam.BLUE
        TestUtils.getMockPlayer("sw-offer").use { person -> // a game with nobody in it is over
            person.location = SoulWars.OBELISK_TILE
            SoulWarsGame.playing.getValue(team).add(person)
            val holder = soldier(team, SoulWars.OBELISK_TILE.transform(-12, 0, 0), SwRole.FIGHTER, 40)
            TestUtils.advanceTicks(2, false) // fitted to the person first, which empties its pack
            assertTrue(holder.player.inventory.add(Item(SoulWars.SOUL_FRAGMENT, 4)))
            until(200) { holder.nextAct = 0; SoulWarsBots.play(holder, team); !holder.player.inventory.contains(SoulWars.SOUL_FRAGMENT, 1) }
            assertEquals(96, SoulWarsGame.avatarLevel.getValue(team.other))
        }
    }

    @Test fun a_raid_on_the_base_and_a_lost_graveyard_each_draw_the_nearest_of_the_side() {
        soulGame()
        val team = SoulWarsTeam.BLUE
        val home = soldier(team, team.avatarSpawn.transform(0, 7, 0), SwRole.FIGHTER, 40)
        val field = List(4) { soldier(team, Location(1860 + it, 3228, 0), SwRole.FIGHTER, 20) }
        SwPlan.of(team).settle(listOf(home) + field)
        assertEquals(2, (field + home).count { SwPlan.of(team).job(it) == SwJob.GRAVE }, "two for the graveyard on its side of the field")
        TestUtils.getMockPlayer("sw-raid").use { raider ->
            raider.location = team.avatarSpawn.transform(3, 4, 0)
            SoulWarsGame.playing.getValue(team.other).add(raider)
            TestUtils.advanceTicks(1, false)
            SwPlan.of(team).raiders()
            SwPlan.of(team).settle(listOf(home) + field)
            assertEquals(SwJob.GUARD, SwPlan.of(team).job(home), "the one at home meets the raider")
        }
    }

    @Test fun one_who_can_hit_no_creature_goes_to_the_enemy_before_its_activity_bar_is_empty() {
        soulGame()
        val team = SoulWarsTeam.BLUE
        SoulWarsGame.graveOwner[Graveyard.WEST] = team; SoulWarsGame.graveOwner[Graveyard.EAST] = team
        // Given a side that holds everything, and one of it at the far graveyard without the Slayer for any creature
        val bot = soldier(team, Graveyard.WEST.barrier, SwRole.BURIER, 1)
        TestUtils.getMockPlayer("sw-red").use { person -> // a game without a person is given up
            person.location = team.other.spawnRoom.randomWalkableLoc
            SoulWarsGame.playing.getValue(team.other).add(person)
            TestUtils.advanceTicks(1, false)
            SoulWarsGame.addActivity(bot.player, -SoulWarsGame.ACTIVITY_MAX * 6 / 10)
            // Then it is in the enemy's base, where they come back into the game, with some of the bar left
            until(220) { team.other.base.insideBorder(bot.player.location) }
            assertTrue(SoulWarsGame.activity(bot.player) > 0 && SoulWarsGame.teamOf(bot.player) == team)
        }
    }
}
