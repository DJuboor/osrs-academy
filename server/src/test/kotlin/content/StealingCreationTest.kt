package content

import MockPlayer
import platform.bots.minigames.stealingcreation.ScBrains
import TestUtils
import content.skill.magic.SpellUtils
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreation.Kind
import content.minigame.stealingcreation.StealingCreationBarriers
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationKiln
import content.minigame.stealingcreation.StealingCreationFamiliars
import content.minigame.stealingcreation.StealingCreationLayout
import content.minigame.stealingcreation.StealingCreationListeners
import content.minigame.stealingcreation.StealingCreationLobby
import content.minigame.stealingcreation.StealingCreationObstacles
import content.minigame.stealingcreation.StealingCreationRewards
import core.api.getAttribute
import core.api.getVarbit
import core.api.getVarp
import core.api.registerTimer
import core.api.getScenery
import core.api.inEquipment
import core.api.rewardXP
import core.api.setAttribute
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Scenery
import org.rs09.consts.Items
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Stealing Creation: four players, two a team, through a short game: join, start, gather, craft, deposit, score, end. */
class StealingCreationTest {
    companion object { init { TestUtils.preTestSetup(); StealingCreationListeners().defineListeners(); StealingCreationLobby.defineListeners() } }

    private fun players() = listOf("sc-b1", "sc-b2", "sc-r1", "sc-r2").map { TestUtils.getMockPlayer(it) }

    /** Puts [p] inside the arena beside the first deposit of [clazz] and advances a tick so the zone sees them. */
    private fun standAt(p: Player, game: StealingCreationGame, loc: core.game.world.map.Location) = standAt(p, loc.transform(1, 0, 0))

    /** Puts [p] on [loc] and advances a tick so the zone sees them. */
    private fun standAt(p: Player, loc: core.game.world.map.Location) {
        p.properties.teleportLocation = loc
        TestUtils.advanceTicks(1, false)
    }

    @Test
    fun a_short_game_from_the_pens_to_the_reward_points() {
        val (b1, b2, r1, r2) = players()
        try {
            // Given both pens hold a team
            StealingCreationLobby.blue.addAll(listOf(b1, b2)); StealingCreationLobby.red.addAll(listOf(r1, r2))
            val game = StealingCreationLobby.start()
            TestUtils.advanceTicks(2, false)
            assertTrue(game.active)
            assertEquals(StealingCreationGame.Team.BLUE, game.teamOf(b1))
            assertEquals(StealingCreationGame.Team.RED, game.teamOf(r2))
            for (p in listOf(b1, b2, r1, r2)) {
                assertTrue(game.baseOf(game.teamOf(p)!!).insideBorder(p.location), "${p.name} did not start in their base")
                assertEquals(game.teamOf(p)!!.cape, p.equipment.get(1)?.id, "${p.name} has no team cape")
            }
            assertTrue(StealingCreationLobby.blue.isEmpty() && StealingCreationLobby.red.isEmpty())

            // When each gathers one clay from the loose fragments (class 1, bare hands)
            val fragments = game.stock.keys.first { getScenery(it)?.id == StealingCreation.FRAGMENTS }
            for (p in listOf(b1, b2, r1, r2)) {
                standAt(p, game, fragments)
                game.gather(p, getScenery(fragments)!!)
                assertEquals(1, p.inventory.getAmount(Kind.CLAY.item(1)), "${p.name} got no clay")
                assertEquals(StealingCreation.GATHER_POINTS, game.score(p))
            }
            assertEquals(StealingCreation.plotStock(1, 4) - 4, game.stock[fragments])

            // and a rock of class 2 needs level 20 and takes a while with bare hands
            val rock = game.stock.keys.first { getScenery(it)?.let { o -> StealingCreation.Plot.ROCK.classOf(o.id) == 2 } == true }
            standAt(b1, game, rock)
            game.gather(b1, getScenery(rock)!!)
            TestUtils.advanceTicks(5, false)
            assertEquals(0, b1.inventory.getAmount(Kind.CLAY.item(2)), "a level-1 miner mined class 2 clay")
            b1.skills.setStaticLevel(Skills.MINING, 60); b1.skills.setLevel(Skills.MINING, 60)
            game.gather(b1, getScenery(rock)!!)
            TestUtils.advanceTicks(400, false)
            val mined = b1.inventory.getAmount(Kind.CLAY.item(2))
            assertTrue(mined >= 1, "a level-60 miner got no class 2 clay in 400 ticks")
            assertEquals(StealingCreation.plotStock(2, 4) - mined, game.stock[rock])
            b1.pulseManager.clear()
            b1.inventory.remove(Item(Kind.CLAY.item(2), mined))  // the pulse keeps collecting; one clay is enough for the rest

            // and each shapes a clay at the kiln: a pickaxe for blue, food for red
            assertEquals(1, StealingCreationKiln.make(b1, game, Kind.PICKAXE, 1))
            assertEquals(1, b1.inventory.getAmount(Kind.PICKAXE.item(1)))
            assertEquals(1, StealingCreationKiln.make(b2, game, Kind.PICKAXE))
            assertEquals(1, StealingCreationKiln.make(r1, game, Kind.FOOD))
            assertEquals(1, StealingCreationKiln.make(r2, game, Kind.ARROWS))
            assertEquals(15, r2.inventory.getAmount(Kind.ARROWS.item(1)))
            assertEquals(0, StealingCreationKiln.make(r2, game, Kind.FOOD), "a clay was made twice")
            assertEquals(StealingCreation.GATHER_POINTS + StealingCreation.PROCESS_POINTS, game.score(r1))

            // and red deposits at the table (the class 2 clay stays with blue, tools stay out of a plain deposit)
            b1.inventory.add(Item(Kind.CLAY.item(2)))
            assertEquals(StealingCreation.DEPOSIT_CLAY_POINTS * 2, game.deposit(b1))
            assertEquals(1, b1.inventory.getAmount(Kind.PICKAXE.item(1)), "the gathering tool was deposited")
            assertEquals(StealingCreation.DEPOSIT_ITEM_POINTS, game.deposit(r1))
            assertEquals(StealingCreation.DEPOSIT_ITEM_POINTS, game.deposit(r2))
            assertEquals(2, game.stores[StealingCreationGame.Team.RED]!!.size)
            // taking it back costs what it paid
            assertTrue(game.withdraw(r1, Kind.FOOD.item(1)))
            assertEquals(StealingCreation.GATHER_POINTS + StealingCreation.PROCESS_POINTS, game.score(r1))

            // Then the teams cannot hit their own side, and can hit the other
            assertFalse(game.zone.continueAttack(b1, b2, CombatStyle.MELEE, false))
            standAt(b1, game, rock); standAt(r1, game, rock)
            assertTrue(game.zone.continueAttack(b1, r1, CombatStyle.MELEE, false))

            // and the end pays reward points by the article's table, with the winner's tenth
            game.scores[b1] = 3_500; game.scores[b2] = 1_000; game.scores[r1] = 25_000; game.scores[r2] = 0
            game.end()
            TestUtils.advanceTicks(6, false)
            assertFalse(game.active)
            // the game is on the spectator page's rail: the teams' scores and the winner
            val result = platform.live.Lines.since(0).last { it["event"] == "game_result" && it["match"] == game.id }
            assertEquals(listOf(listOf(4_500, 25_000), "red"), listOf(result["score"], result["winner"]))
            assertEquals(3, getAttribute(b1, StealingCreation.REWARD_POINTS, 0))      // 3,500 -> 3
            assertEquals(1, getAttribute(b2, StealingCreation.REWARD_POINTS, 0))
            assertEquals(22, getAttribute(r1, StealingCreation.REWARD_POINTS, 0))     // 25,000 + 10% = 27,500 -> 22
            assertEquals(0, getAttribute(r2, StealingCreation.REWARD_POINTS, 0))
            for (p in listOf(b1, b2, r1, r2)) {
                assertNull(StealingCreationGame.of(p))
                assertEquals(StealingCreation.CAMP_EXIT, p.properties.teleportLocation ?: p.location)
                assertNull(p.equipment.get(1), "${p.name} kept the cape")
                assertEquals(0, p.inventory.itemCount(), "${p.name} kept arena items")
            }
            assertNull(StealingCreationLobby.game)
        } finally {
            listOf(b1, b2, r1, r2).forEach { it.close() }
        }
    }

    /** Starts a four-player game (two a side), runs [body], then ends it and closes the players. */
    private fun withGame(tag: String, perTeam: Int = 2, body: (StealingCreationGame, Player, Player, Player, Player) -> Unit) {
        val blue = (1..perTeam).map { TestUtils.getMockPlayer("sc-$tag-b$it") }
        val red = (1..perTeam).map { TestUtils.getMockPlayer("sc-$tag-r$it") }
        val (b1, b2) = blue; val (r1, r2) = red
        try {
            StealingCreationLobby.blue.addAll(blue); StealingCreationLobby.red.addAll(red)
            val game = StealingCreationLobby.start()
            TestUtils.advanceTicks(2, false)
            body(game, b1, b2, r1, r2)
            game.end()
            TestUtils.advanceTicks(6, false)
        } finally {
            (blue + red).forEach { it.close() }
        }
    }

    private fun arenaObjects(game: StealingCreationGame) = game.regions.flatMap { it.assembleObjectList(0) }

    @Test
    fun a_crossing_takes_the_games_ticks_on_a_world_of_any_clock() {
        val was = core.ServerConstants.TICK_MS
        try {
            for (ms in listOf(600L, 400L, 100L)) {
                core.ServerConstants.TICK_MS = ms
                // the force field's pass, a wall's climb and a rift's jump land in 1, 2 and 2 ticks, as at 600 ms
                assertEquals(listOf(1, 2, 2), listOf(30, 45, 60).map { core.tools.cyclesToTicks(StealingCreation.cycles(it)) }, "at $ms ms")
            }
        } finally {
            core.ServerConstants.TICK_MS = was
        }
    }

    @Test
    fun damage_dealt_before_a_game_earns_nothing_in_it() {
        val blue = (1..2).map { TestUtils.getMockPlayer("sc-dmg-b$it") }
        val red = (1..2).map { TestUtils.getMockPlayer("sc-dmg-r$it") }
        val (b1, _) = blue; val (r1, _) = red
        try {
            // Given blue's first player hit red's for 40 in an earlier game (a player's impact log lasts until they die)
            r1.impactHandler.playerImpactLog[b1.details.uid] = 40
            StealingCreationLobby.blue.addAll(blue); StealingCreationLobby.red.addAll(red)
            val game = StealingCreationLobby.start()
            TestUtils.advanceTicks(2, false)
            // When the new game counts its damage, Then the earlier game's earns nothing
            assertEquals(0, game.score(b1))
            // and a hit in this game earns its points
            r1.impactHandler.playerImpactLog[b1.details.uid] = 43
            TestUtils.advanceTicks(1, false)
            assertEquals(3 * StealingCreation.DAMAGE_POINTS, game.score(b1))
            game.end()
            TestUtils.advanceTicks(6, false)
        } finally {
            (blue + red).forEach { it.close() }
        }
    }

    @Test
    fun a_base_force_field_lets_its_own_team_through_and_stops_the_other() = withGame("ff") { game, b1, _, r1, _ ->
        // Given the blue base's north gap holds blue's coloured force fields, and no uncoloured template field is left
        assertTrue(arenaObjects(game).none { it.id == Scenery.FORCE_FIELD_39489 || it.id == Scenery.FORCE_FIELD_39490 })
        assertEquals(4, arenaObjects(game).count { it.id in StealingCreationLayout.BLUE_FIELDS })
        assertEquals(4, arenaObjects(game).count { it.id in StealingCreationLayout.RED_FIELDS })
        val gap = arenaObjects(game).first { it.id in StealingCreationLayout.BLUE_FIELDS && it.rotation == 1 }
        val outside = gap.location.transform(0, 1, 0)
        val blueBase = game.baseOf(StealingCreationGame.Team.BLUE)
        assertTrue(blueBase.insideBorder(gap.location) && !blueBase.insideBorder(outside))
        // When a red player tries to pass, Then they stay outside
        standAt(r1, outside)
        TestUtils.simulateInteraction(r1, gap, 0)
        TestUtils.advanceTicks(5, false)
        assertFalse(blueBase.insideBorder(r1.location), "red passed blue's force field")
        // When a blue player passes, Then they are inside their base
        r1.properties.teleportLocation = game.baseOf(StealingCreationGame.Team.RED).randomWalkableLoc
        standAt(b1, outside)
        TestUtils.simulateInteraction(b1, gap, 0)
        TestUtils.advanceTicks(5, false)
        assertEquals(gap.location, b1.location, "blue did not pass its own force field")
    }

    @Test
    fun a_player_starts_and_wakes_only_where_they_can_walk_out_of_their_base() = withGame("wake") { game, _, _, _, _ ->
        fun walksTo(from: Location, to: Location) = core.game.world.map.path.Pathfinder.find(from, to, true, core.game.world.map.path.Pathfinder.SMART).let { it.isSuccessful && !it.isMoveNear }
        // Given blue's corner tile shut in by the exit portal, a tool table and the walls (two bots stood there all game)
        val field = arenaObjects(game).first { it.id in StealingCreationLayout.BLUE_FIELDS }.location
        assertFalse(walksTo(game.base.transform(1, 0, 0), field), "blue's corner is no longer shut in: this test needs another")
        // Then every tile either team starts or wakes on has a way to its force fields
        for (team in StealingCreationGame.Team.values()) {
            val ids = if (team == StealingCreationGame.Team.BLUE) StealingCreationLayout.BLUE_FIELDS else StealingCreationLayout.RED_FIELDS
            val fields = arenaObjects(game).filter { it.id in ids }.map { it.location }
            for (at in (1..300).map { game.spawnIn(team) }.toSet()) {
                assertTrue(game.baseOf(team).insideBorder(at))
                assertTrue(fields.any { walksTo(at, it) }, "$team wakes shut in at ${at.x - game.base.x},${at.y - game.base.y}")
            }
        }
    }

    @Test
    fun a_force_field_pass_under_way_as_the_game_ends_lands_its_player_in_the_camp() = withGame("ffend") { game, b1, _, _, _ ->
        // Given a blue player stepping out through their base's force field
        val gap = arenaObjects(game).first { it.id in StealingCreationLayout.BLUE_FIELDS && it.rotation == 1 }
        standAt(b1, gap.location)
        TestUtils.simulateInteraction(b1, gap, 0)
        TestUtils.advanceTicks(1, false)
        assertTrue(b1.scripts.hasTypeInQueue(core.game.interaction.QueueStrength.SOFT), "the pass has not begun")
        // When the game ends mid-pass, Then they land in the camp and are never put back in the arena
        game.end()
        repeat(12) {
            TestUtils.advanceTicks(1, false)
            assertFalse(game.borders.insideBorder(b1.location), "back in the arena ${it + 1} ticks after the end")
        }
        assertEquals(StealingCreation.CAMP_EXIT, b1.location)
    }

    @Test
    fun the_arena_has_no_void_chunks_and_its_few_fog_banks_stop_attacks() = withGame("fog") { game, b1, _, r1, _ ->
        // Given every chunk the arena draws has a floor on every tile (the old open-ground chunk, 4,6, had none)
        val template = core.game.world.map.RegionManager.forId(StealingCreationLayout.TEMPLATE)
        core.game.world.map.Region.load(template, true)
        fun floored(piece: Pair<Int, Int>) = template.chunks[piece.first][piece.second][0].flags.landscape.all { col -> col.all { it } }
        assertFalse(floored(4 to 6), "the void chunk reads as floored: the check proves nothing")
        for (size in listOf(StealingCreationLayout.MIN_SIZE, 11, StealingCreationLayout.MAX_SIZE)) {
            val plan = StealingCreationLayout.plan(size)
            for (col in plan) for (piece in col) assertTrue(floored(piece), "template chunk $piece has void tiles")
        }
        // and a few fog banks, size / 4 of them
        assertEquals(game.size / 4, game.fogs.size)
        assertEquals(game.fogs.size, arenaObjects(game).count { it.id == StealingCreationLayout.FOG_LOC })
        // When a red player stands in the fog, Then blue can't attack them, nor they blue
        val fog = game.fogs.first()
        standAt(r1, Location(fog.southWestX + 1, fog.southWestY + 1, 0))
        standAt(b1, Location(fog.southWestX - 1, fog.southWestY + 1, 0))
        assertTrue(game.inFog(r1.location) && !game.inFog(b1.location))
        assertFalse(game.zone.continueAttack(b1, r1, CombatStyle.MELEE, false))
        assertFalse(game.zone.continueAttack(r1, b1, CombatStyle.MAGIC, false))
        // and once they step out they can be attacked
        standAt(r1, Location(fog.southWestX - 1, fog.southWestY + 2, 0))
        assertTrue(game.zone.continueAttack(b1, r1, CombatStyle.MELEE, false))
    }

    @Test
    fun a_player_in_a_fog_bank_is_left_out_of_the_player_update_of_viewers_outside_it() = withGame("hide") { game, b1, _, r1, _ ->
        val fog = game.fogs.first()
        fun seen() = core.game.world.update.PlayerRenderer.render(b1).let { r1 in b1.renderInfo.localPlayers }
        // Given blue stands beside a fog bank and red just outside it, blue sees red
        standAt(b1, Location(fog.southWestX - 1, fog.southWestY + 1, 0))
        standAt(r1, Location(fog.southWestX - 1, fog.southWestY + 2, 0))
        assertTrue(seen(), "red is not in blue's update to begin with")
        // When red steps into the fog, Then blue's update drops them (screen and minimap), red sees no one, and red's
        // client is told to hide red too
        standAt(r1, Location(fog.southWestX + 1, fog.southWestY + 1, 0))
        assertFalse(seen(), "red is visible inside the fog")
        core.game.world.update.PlayerRenderer.render(r1)
        assertFalse(b1 in r1.renderInfo.localPlayers, "a player in the fog sees out")
        TestUtils.advanceTicks(1, false) // the game's tick runs before the move lands, so the varp follows on the next one
        assertEquals(1, core.api.getVarp(r1, StealingCreationGame.VARP_FOG), "red's own client still draws red")
        // When red steps out again, Then blue sees them, and red themself
        standAt(r1, Location(fog.southWestX - 1, fog.southWestY + 2, 0))
        assertTrue(seen(), "red stayed hidden after leaving the fog")
        TestUtils.advanceTicks(1, false)
        assertEquals(0, core.api.getVarp(r1, StealingCreationGame.VARP_FOG))
    }

    @Test
    fun a_shot_in_flight_misses_a_target_who_steps_into_the_fog() = withGame("shot") { game, b1, _, r1, _ ->
        // a ranged attack that takes four ticks to land, for three damage
        val shot = object : core.game.node.entity.combat.CombatSwingHandler(CombatStyle.RANGE) {
            override fun swing(entity: core.game.node.entity.Entity?, victim: core.game.node.entity.Entity?, state: core.game.node.entity.combat.BattleState?): Int { state!!.estimatedHit = 3; return 4 }
            override fun impact(entity: core.game.node.entity.Entity?, victim: core.game.node.entity.Entity?, state: core.game.node.entity.combat.BattleState?) { victim!!.impactHandler.handleImpact(entity, state!!.estimatedHit, CombatStyle.RANGE, state) }
            override fun visualizeImpact(entity: core.game.node.entity.Entity?, victim: core.game.node.entity.Entity?, state: core.game.node.entity.combat.BattleState?) {}
            override fun calculateAccuracy(entity: core.game.node.entity.Entity?) = 0
            override fun calculateHit(entity: core.game.node.entity.Entity?, victim: core.game.node.entity.Entity?, modifier: Double) = 0
            override fun calculateDefence(victim: core.game.node.entity.Entity?, attacker: core.game.node.entity.Entity?) = 0
            override fun getSetMultiplier(e: core.game.node.entity.Entity?, skillId: Int) = 1.0
            override fun adjustBattleState(entity: core.game.node.entity.Entity, victim: core.game.node.entity.Entity, state: core.game.node.entity.combat.BattleState) {}
            override fun addExperience(entity: core.game.node.entity.Entity?, victim: core.game.node.entity.Entity?, state: core.game.node.entity.combat.BattleState?) {}
        }
        val fog = game.fogs.first()
        standAt(b1, Location(fog.southWestX - 3, fog.southWestY + 1, 0))
        standAt(r1, Location(fog.southWestX - 1, fog.southWestY + 1, 0))
        val full = r1.skills.lifepoints
        r1.properties.isRetaliating = false // or red walks out of the fog to hit back, and the shot rightly lands
        // Given red stays out of the fog, the shot lands
        assertTrue(core.game.node.entity.combat.CombatPulse.swing(b1, r1, shot))
        TestUtils.advanceTicks(6, false)
        assertEquals(full - 3, r1.skills.lifepoints, "the shot did not land outside the fog")
        // When red steps into the fog while the next one is in flight, Then it misses
        r1.skills.heal(3)
        assertTrue(core.game.node.entity.combat.CombatPulse.swing(b1, r1, shot))
        standAt(r1, Location(fog.southWestX + 1, fog.southWestY + 1, 0))
        TestUtils.advanceTicks(6, false)
        assertEquals(full, r1.skills.lifepoints, "the shot hit someone inside the fog (red at ${r1.location}, fog ${fog.southWestX},${fog.southWestY}, in fog ${game.inFog(r1.location)}, in this game ${StealingCreationGame.of(r1) === game}, fogs ${game.fogs.size})")
    }

    @Test
    fun logging_out_strips_the_arena_items_and_a_mid_game_save_wakes_in_the_camp_stripped() = withGame("relog") { game, b1, b2, _, _ ->
        val loot = listOf(Kind.CLAY.item(2), Items.SUPER_ATTACK4_14229, Items.SACRED_CLAY_POUCH_CLASS_1_14422, Items.ELEMENTAL_RUNE_12850)
        fun arenaItems(p: Player) = (p.inventory.toArray() + p.equipment.toArray()).filterNotNull().filter { StealingCreation.isArenaItem(it.id) }
        // Given a logout mid-game, Then the logout takes every arena item, worn or carried, and leaves them in the camp
        loot.forEach { b1.inventory.add(Item(it, 15)) }
        b1.equipment.replace(Item(Kind.HELM.item(1)), EquipmentContainer.SLOT_HAT)
        game.leave(b1, true)
        assertEquals(emptyList<Item>(), arenaItems(b1))
        assertEquals(StealingCreation.CAMP_EXIT, b1.location)
        // Given a save taken mid-game (a restart, a crash) with the items and the arena's tile in it
        loot.forEach { b2.inventory.add(Item(it, 15)) }
        b2.equipment.replace(Item(Kind.HELM.item(1)), EquipmentContainer.SLOT_HAT)
        val arenaTile = b2.location
        (b2 as MockPlayer).relog()
        assertTrue(arenaItems(b2).isNotEmpty(), "the save did not carry the arena items: the check proves nothing")
        assertEquals(arenaTile, b2.location)
        // When they log in with no game for them, Then they wake in the camp with none of it
        StealingCreationLobby.login(b2)
        assertEquals(emptyList<Item>(), arenaItems(b2))
        assertEquals(StealingCreation.CAMP_EXIT, b2.location)
        assertFalse(getAttribute(b2, StealingCreation.IN_ARENA, false))
        assertNull(game.teamOf(b2))
    }

    @Test
    fun the_whole_arena_is_multi_combat() = withGame("multi") { game, b1, _, r1, _ ->
        // Given players anywhere in the arena, a base or the open middle
        assertTrue(b1.properties.isMultiZone, "a player in their base is not in multi-combat")
        standAt(r1, game.base.transform(game.size * 4, game.size * 4, 0))
        assertTrue(r1.properties.isMultiZone, "a player in the middle of the arena is not in multi-combat")
    }

    @Test
    fun the_timer_counts_the_games_seconds_and_the_skull_varbit_and_timer_go_on_every_way_out() {
        val ps = players(); val (b1, b2, r1, _) = ps
        try {
            val game = startGame(ps)
            // Given a game running: the timer varp shows its real seconds left and the rune varbit is set
            TestUtils.advanceTicks(3, false)
            assertEquals(game.secondsLeft(), getVarp(b1, StealingCreationGame.VARP_TIMER))
            assertTrue(getVarp(b1, StealingCreationGame.VARP_TIMER) in 1..StealingCreation.GAME_MINUTES * 60 * 2)
            assertNotEquals(0, getVarbit(b1, StealingCreationGame.VARBIT_IN_GAME))
            fun skull(p: Player) { registerTimer(p, core.game.system.timer.impl.Skulled().getTimer(2000)); TestUtils.advanceTicks(1, false); assertTrue(p.skullManager.isSkulled) }
            fun clean(p: Player, how: String) {
                assertFalse(p.skullManager.isSkulled, "$how: still skulled")
                assertEquals(-1, p.appearance.skullIcon, "$how: the skull still shows")
                assertEquals(0, getVarbit(p, StealingCreationGame.VARBIT_IN_GAME), "$how: the rune varbit stayed")
                assertEquals(0, getVarp(p, StealingCreationGame.VARP_TIMER), "$how: the timer stayed")
            }
            // When one logs out skulled, Then the skull goes with the game
            skull(b2); game.leave(b2, true); clean(b2, "logout")
            // When a save from mid-game logs in with a skull, Then the login clears it
            skull(b2); setAttribute(b2, StealingCreation.IN_ARENA, true); StealingCreationLobby.login(b2); clean(b2, "login after a crash")
            // When the game ends with players skulled, Then none keeps the skull
            skull(b1); skull(r1)
            game.end(); TestUtils.advanceTicks(2, false)
            clean(b1, "game end"); clean(r1, "game end")
            TestUtils.advanceTicks(4, false)
        } finally {
            ps.forEach { it.close() }
        }
    }

    @Test
    fun the_exit_portal_in_a_base_takes_you_out_of_the_game_stripped() = withGame("exit") { game, b1, _, _, _ ->
        val portals = arenaObjects(game).filter { it.id == StealingCreationLayout.EXIT_PORTAL }
        assertEquals(1, portals.count { game.baseOf(StealingCreationGame.Team.BLUE).insideBorder(it.location) })
        assertEquals(1, portals.count { game.baseOf(StealingCreationGame.Team.RED).insideBorder(it.location) })
        val portal = portals.first { game.baseOf(StealingCreationGame.Team.BLUE).insideBorder(it.location) }
        b1.inventory.add(Item(Kind.CLAY.item(1)))
        standAt(b1, portal.location.transform(1, 0, 0))
        TestUtils.simulateInteraction(b1, portal, 0)
        TestUtils.advanceTicks(5, false)
        assertNull(game.teamOf(b1))
        assertNull(StealingCreationGame.of(b1))
        assertEquals(StealingCreation.CAMP_EXIT, b1.location)
        assertEquals(0, b1.inventory.getAmount(Kind.CLAY.item(1)))
        assertNull(b1.equipment.get(EquipmentContainer.SLOT_CAPE), "the team cape went home with them")
    }

    @Test
    fun the_bases_sit_in_opposite_corners_with_their_gaps_facing_the_arena() {
        for (perTeam in listOf(2, 5)) withGame("corner$perTeam", perTeam) { game, _, _, r1, _ ->
            val n = game.size * 8
            val blue = game.baseOf(StealingCreationGame.Team.BLUE); val red = game.baseOf(StealingCreationGame.Team.RED)
            assertEquals(game.base.x to game.base.y, blue.southWestX to blue.southWestY)
            assertEquals(game.base.x + n - 1 to game.base.y + n - 1, red.northEastX to red.northEastY)
            // the gaps: blue's on its north and east walls (rotations 1, 2), red's on its south and west (3, 0)
            val objects = arenaObjects(game)
            val blueFields = objects.filter { it.id in StealingCreationLayout.BLUE_FIELDS }
            val redFields = objects.filter { it.id in StealingCreationLayout.RED_FIELDS }
            assertEquals(4, blueFields.size); assertEquals(4, redFields.size)
            assertEquals(setOf(1, 2), blueFields.map { it.rotation }.toSet())
            assertEquals(setOf(0, 3), redFields.map { it.rotation }.toSet())
            assertTrue(blueFields.all { blue.insideBorder(it.location) } && redFields.all { red.insideBorder(it.location) })
            // and red's base kept its furniture, turned with it, with a clay pit and kiln outside its gaps
            for (table in StealingCreationGame.TABLE_KINDS.keys) assertEquals(1, objects.count { it.id == table && red.insideBorder(it.location) }, "red base table $table")
            val r = game.size - 1
            fun cell(cx: Int, cy: Int) = core.game.world.map.zone.ZoneBorders(game.base.x + cx * 8, game.base.y + cy * 8, game.base.x + cx * 8 + 7, game.base.y + cy * 8 + 7)
            assertTrue(objects.any { it.id == StealingCreation.FRAGMENTS && cell(r, r - 1).insideBorder(it.location) }, "no clay pit south of red's base")
            assertTrue(objects.any { it.id == StealingCreation.KILN && cell(r - 1, r - 1).insideBorder(it.location) }, "no kiln by red's base")
            assertTrue(objects.any { it.id == StealingCreation.FRAGMENTS && cell(0, 1).insideBorder(it.location) }, "no clay pit north of blue's base")
            // and a red player passes red's south gap from the arena into the base
            val gap = redFields.first { it.rotation == 3 }
            standAt(r1, gap.location.transform(0, -1, 0))
            assertFalse(red.insideBorder(r1.location))
            TestUtils.simulateInteraction(r1, gap, 0)
            TestUtils.advanceTicks(5, false)
            assertEquals(gap.location, r1.location, "red did not pass its own south gap")
        }
    }

    @Test
    fun the_team_force_fields_shimmer() = withGame("anim") { game, _, _, _, _ ->
        assertTrue(StealingCreationLayout.fieldsAnimated, "the cache has no animated force fields (42210-42213): run just cache-edit")
        val fields = arenaObjects(game).filter { it.id in StealingCreationLayout.BLUE_FIELDS + StealingCreationLayout.RED_FIELDS }
        assertEquals(8, fields.size)
        for (f in fields) {
            assertEquals(7382, f.definition.animationId, "force field ${f.id} stands still")
            assertFalse(f.definition.isaBoolean3895(), "force field ${f.id} starts on a random frame, out of step with the rest")
            assertEquals("Pass-through", f.definition.options[0])
        }
    }

    @Test
    fun resources_thin_out_by_class_and_most_free_squares_are_empty() {
        for (size in StealingCreationLayout.MIN_SIZE..StealingCreationLayout.MAX_SIZE) {
            val counts = StealingCreationLayout.counts(size)
            val free = size * size - StealingCreationLayout.fixed(size).size
            assertEquals(free, counts.values.sum())
            val byClass = IntArray(6)
            for ((piece, n) in counts) byClass[StealingCreationLayout.classOf(piece)] += n
            assertTrue(byClass[2] > byClass[3] && byClass[3] > byClass[4] && byClass[4] > byClass[5] && byClass[5] >= 1, "size $size: ${byClass.toList()}")
            assertTrue(byClass[2] + byClass[3] + byClass[4] + byClass[5] <= free / 3, "size $size: too many deposits")
            assertTrue(counts[StealingCreationLayout.EMPTY]!! * 100 >= free * 40, "size $size: under 40% open ground")
            // and the plan draws that bag (deposits by class: the kind a class lands on is drawn afresh each game)
            fun key(piece: Pair<Int, Int>): Any = StealingCreationLayout.classOf(piece).takeIf { it > 1 } ?: piece
            val drawn = StealingCreationLayout.plan(size).flatten().groupingBy { key(it) }.eachCount()
            val want = (counts.flatMap { (p, n) -> List(n) { p } } + StealingCreationLayout.fixed(size).values).groupingBy { key(it) }.eachCount()
            assertEquals(want, drawn, "size $size")
        }
    }

    @Test
    fun the_arena_grows_with_the_player_count_from_eight_chunks_to_sixteen() {
        assertEquals(8, StealingCreationLayout.sizeFor(1))
        assertEquals(8, StealingCreationLayout.sizeFor(4))
        assertEquals(8, StealingCreationLayout.sizeFor(10))      // 5 a side
        assertEquals(9, StealingCreationLayout.sizeFor(20))
        assertEquals(12, StealingCreationLayout.sizeFor(40))     // 20 a side: small enough that the teams keep meeting
        // a sixteen-chunk arena spans two by two linked regions, every chunk drawn from the template
        val regions = StealingCreationLayout.build(16)
        try {
            assertEquals(4, regions.size)
            val base = regions[0].baseLocation
            for (x in 0 until 16) for (y in 0 until 16) {
                val chunk = core.game.world.map.RegionManager.getRegionChunk(base.transform(x * 8, y * 8, 0))
                assertEquals(StealingCreationLayout.TEMPLATE, chunk.base.regionId, "arena chunk $x,$y is not a template copy")
            }
        } finally {
            regions[0].flagInactive(true)
        }
    }

    @Test
    fun a_deposited_item_lies_on_its_table_for_a_teammate_to_take() = withGame("table") { game, b1, b2, _, _ ->
        // Given blue deposits a class 1 food
        b1.inventory.add(Item(Kind.FOOD.item(1)))
        assertEquals(StealingCreation.DEPOSIT_ITEM_POINTS, game.deposit(b1))
        // Then it lies on blue's food table, visible to everyone
        val table = game.tableFor(StealingCreationGame.Team.BLUE, Kind.FOOD.item(1))!!
        assertEquals(org.rs09.consts.Scenery.FOOD_TABLE_39544, game.tables[table])
        val onTable = GroundItemManager.get(Kind.FOOD.item(1), table, b2)
        assertNotNull(onTable, "the food is not on the table")
        assertFalse(onTable!!.isPrivate)
        // When a teammate takes it off the table, Then they hold it, the store is empty and the table is bare
        game.scores[b2] = 100
        standAt(b2, table.transform(0, 1, 0))   // the food table stands on the base's south wall, open to the north
        TestUtils.simulateInteraction(b2, onTable, (0 until 5).first { onTable.interaction[it]?.name.equals("take", true) })
        TestUtils.advanceTicks(5, false)
        assertEquals(1, b2.inventory.getAmount(Kind.FOOD.item(1)), "the teammate did not get the food")
        assertNull(game.stores[StealingCreationGame.Team.BLUE]!![Kind.FOOD.item(1)])
        assertNull(GroundItemManager.get(Kind.FOOD.item(1), table, b2))
        assertEquals(100 - StealingCreation.DEPOSIT_ITEM_POINTS, game.score(b2))
    }

    @Test
    fun taking_the_teams_runes_out_and_putting_them_back_earns_nothing() = withGame("recycle") { game, b1, b2, _, _ ->
        // Given blue's table holds a stack of class 1 runes worth more than a teammate's score
        val runes = Kind.ELEMENTAL_RUNES.item(1)
        b1.inventory.add(Item(runes, 15 * Kind.ELEMENTAL_RUNES.perClay))
        val worth = game.deposit(b1)
        game.scores[b2] = 100
        assertTrue(worth > 100)
        // When the teammate takes the stack and deposits it again, Then their score is what it was
        assertTrue(game.withdraw(b2, runes, Int.MAX_VALUE))
        assertEquals(100 - worth, game.score(b2))
        assertEquals(worth, game.deposit(b2))
        assertEquals(100, game.score(b2))
        // And a score under zero earns no reward points, and takes none
        assertEquals(0, StealingCreation.rewardPoints(-5_000))
    }

    /** XP [p] gains in [skill] from a reward of [xp], at the world's rate and with whatever it carries. */
    private fun gain(p: Player, skill: Int, xp: Double): Double {
        val before = p.skills.getExperience(skill)
        rewardXP(p, skill, xp)
        return p.skills.getExperience(skill) - before
    }

    @Test
    fun a_sacred_clay_tool_doubles_its_skill_until_its_charge_is_spent() {
        val p = TestUtils.getMockPlayer("sc-tool")
        try {
            p.flagTutComplete(true)
            val plain = gain(p, Skills.MINING, 100.0)
            val key = StealingCreationRewards.chargeKey(StealingCreation.PROTO_TOOL)
            // Given a sacred clay pickaxe in the pack, mining XP doubles and the proto-tool's charge drops; other skills do not
            p.inventory.add(Item(Items.SACRED_CLAY_PICKAXE_14107))
            assertEquals(2 * plain, gain(p, Skills.MINING, 100.0), 0.01)
            assertTrue(getAttribute(p, key, StealingCreationRewards.FULL) < StealingCreationRewards.FULL)
            assertEquals(plain, gain(p, Skills.WOODCUTTING, 100.0), 0.01)
            // When the charge is down to its last 30 XP (40 ten-thousandths of a 7,500-XP pickaxe), the pickaxe gives them and turns back into a spent proto-tool
            setAttribute(p, key, 40)
            assertEquals(plain + 30.0, gain(p, Skills.MINING, 100.0), 0.01)
            assertFalse(p.inventory.containsItem(Item(Items.SACRED_CLAY_PICKAXE_14107)), "the spent pickaxe is still there")
            assertTrue(p.inventory.containsItem(Item(StealingCreation.PROTO_TOOL)), "no proto-tool to recharge")
            assertEquals(0, StealingCreationRewards.charge(p, StealingCreation.PROTO_TOOL))
            assertEquals(plain, gain(p, Skills.MINING, 100.0), 0.01)
        } finally {
            p.close()
        }
    }

    @Test
    fun sacred_clay_armour_doubles_its_style_until_spent_and_the_mystic_recharges_it() {
        val p = TestUtils.getMockPlayer("sc-armour")
        try {
            p.flagTutComplete(true)
            val plain = gain(p, Skills.STRENGTH, 100.0)
            val body = Items.SACRED_CLAY_PLATEBODY_14094
            // Given a sacred clay platebody worn, melee XP doubles; magic does not
            p.equipment.replace(Item(body), EquipmentContainer.SLOT_CHEST)
            assertEquals(2 * plain, gain(p, Skills.STRENGTH, 100.0), 0.01)
            assertEquals(plain, gain(p, Skills.MAGIC, 100.0), 0.01)
            // When its charge runs out it gives what is left, stays on, and the bonus stops
            setAttribute(p, StealingCreationRewards.chargeKey(body), 1)
            assertEquals(plain + 1.665, gain(p, Skills.STRENGTH, 100.0), 0.01)
            assertEquals(0, StealingCreationRewards.charge(p, body))
            assertTrue(inEquipment(p, body), "spent armour was removed")
            assertEquals(plain, gain(p, Skills.STRENGTH, 100.0), 0.01)
            // Then the Rewards mystic recharges it for 20 points
            setAttribute(p, StealingCreation.REWARD_POINTS, 25)
            assertEquals(1, StealingCreationRewards.recharge(p))
            assertEquals(StealingCreationRewards.FULL, StealingCreationRewards.charge(p, body))
            assertEquals(5, getAttribute(p, StealingCreation.REWARD_POINTS, 0))
        } finally {
            p.close()
        }
    }

    @Test
    fun a_deposit_holds_more_clay_the_higher_its_class_and_the_more_players() {
        assertEquals(StealingCreation.PLOT_STOCK, StealingCreation.plotStock(5, 0))
        assertTrue(StealingCreation.plotStock(5, 10) > StealingCreation.plotStock(2, 10), "a class 5 deposit holds no more than a class 2")
        assertTrue(StealingCreation.plotStock(5, 10) >= 300, "a class 5 deposit in a ten-player game won't last the game")
        assertTrue(StealingCreation.plotStock(3, 20) > StealingCreation.plotStock(3, 4))
        // the arena barely grows with the players, so the deposits' stock does, up to a full game
        assertTrue(StealingCreation.plotStock(5, 40) > StealingCreation.plotStock(5, 10))
        assertEquals(StealingCreation.plotStock(5, 40), StealingCreation.plotStock(5, 60))
    }

    @Test
    fun deposit_all_keeps_only_the_best_tool_of_each_kind_the_player_can_use() = withGame("tools") { game, b1, _, _, _ ->
        b1.skills.setStaticLevel(Skills.MINING, 40); b1.skills.setLevel(Skills.MINING, 40)
        for (c in listOf(1, 2, 3, 4)) b1.inventory.add(Item(Kind.PICKAXE.item(c)))
        b1.inventory.add(Item(Kind.HATCHET.item(1)))
        game.deposit(b1)
        // the class 3 pickaxe (Mining 40) and the only hatchet stay; the lower pickaxes and the class 4 one go in
        assertEquals(listOf(Kind.PICKAXE.item(3), Kind.HATCHET.item(1)), b1.inventory.toArray().filterNotNull().map { it.id })
        assertEquals(3, listOf(1, 2, 4).count { game.stores[StealingCreationGame.Team.BLUE]!![Kind.PICKAXE.item(it)] == 1 })
    }

    @Test
    fun builder_finishes_one_class_before_making_a_second_ring() = withGame("builder") { game, p, _, _, _ ->
        p.skills.setStaticLevel(Skills.CONSTRUCTION, 20)
        p.skills.setLevel(Skills.CONSTRUCTION, 20)
        p.inventory.add(Item(Kind.CLAY.item(5), 4))
        p.inventory.add(Item(Kind.BARRIER.item(2), 3))
        p.inventory.add(Item(Kind.CLAY.item(1), 1))
        assertNull(ScBrains.ringClass(p))
        p.inventory.add(Item(Kind.CLAY.item(1), 3))
        assertEquals(1, ScBrains.ringClass(p))
        p.inventory.add(Item(Kind.CLAY.item(2)))
        val c = requireNotNull(ScBrains.ringClass(p))
        assertEquals(2, c)
        StealingCreationKiln.make(p, game, Kind.BARRIER, c)
        val site = requireNotNull(StealingCreationBarriers.bestSite(game, c, game.base, game.teamOf(p)!!))
        assertEquals(2, StealingCreationBarriers.build(p, game, site)?.clazz)
        assertEquals(4, p.inventory.getAmount(Kind.CLAY.item(5)))
        assertEquals(1, ScBrains.ringClass(p))
    }

    @Test
    fun low_ammunition_counts_equipped_arrows_and_each_rune_separately() = withGame("ammo") { _, p, _, _, _ ->
        p.equipment.replace(Item(Kind.ARROWS.item(3), 29), EquipmentContainer.SLOT_ARROWS)
        assertTrue(ScBrains.needs(p, Kind.ARROWS))
        p.inventory.add(Item(Kind.ARROWS.item(3)))
        assertFalse(ScBrains.needs(p, Kind.ARROWS))
        p.inventory.add(Item(Kind.ELEMENTAL_RUNES.first, 36))
        assertFalse(ScBrains.needs(p, Kind.ELEMENTAL_RUNES))
        assertTrue(ScBrains.needs(p, Kind.CATALYTIC_RUNES))
    }

    @Test
    fun a_barrier_goes_round_the_site_its_class_is_worth() = withGame("site") { game, b1, _, r1, _ ->
        // Given a choice of classes, Then a site gets the strongest not above its worth, else the weakest
        assertEquals(1, StealingCreationBarriers.classFor(1, listOf(5, 1)))
        assertEquals(3, StealingCreationBarriers.classFor(4, listOf(5, 3, 1)))
        assertEquals(5, StealingCreationBarriers.classFor(2, listOf(5)))
        // and a class 5 barrier's best site is a class 5 deposit or a kiln, a class 1's the fragments
        val home = game.base
        fun origin(base: core.game.node.scenery.Scenery) = Location(base.location.x and 7.inv(), base.location.y and 7.inv(), 0)
        assertEquals(5, StealingCreationBarriers.siteClass(game, origin(StealingCreationBarriers.bestSite(game, 5, home, game.teamOf(b1)!!)!!)))
        assertEquals(1, StealingCreationBarriers.siteClass(game, origin(StealingCreationBarriers.bestSite(game, 1, home, game.teamOf(b1)!!)!!)))
        // When b1 holds class 1 and class 5 barriers and builds round the fragments, Then the class 1 ones go up
        b1.skills.setStaticLevel(Skills.CONSTRUCTION, 80); b1.skills.setLevel(Skills.CONSTRUCTION, 80)
        b1.inventory.add(Item(Kind.BARRIER.item(1), 4)); b1.inventory.add(Item(Kind.BARRIER.item(5), 4))
        // but not while one of the other team stands in the ring, which is then nobody's best site either
        val base = StealingCreationBarriers.bestSite(game, 1, home, game.teamOf(b1)!!)!!
        val away = r1.location
        r1.location = origin(base).transform(3, 3, 0)
        assertNull(StealingCreationBarriers.build(b1, game, base))
        assertEquals(4, b1.inventory.getAmount(Kind.BARRIER.item(1)))
        assertNotEquals(origin(base), StealingCreationBarriers.bestSite(game, 1, home, game.teamOf(b1)!!)?.let { origin(it) })
        r1.location = away
        val barrier = StealingCreationBarriers.build(b1, game, base) ?: fail("no barrier built")
        assertEquals(1, barrier.clazz)
        assertEquals(4, b1.inventory.getAmount(Kind.BARRIER.item(5)))
    }

    @Test
    fun a_rift_is_jumped_and_a_wall_climbed_straight_across_with_the_agility() {
        val ps = players(); val (b1, _, _, _) = ps
        try {
            val game = startGame(ps)
            val arena = arenaObjects(game)
            for ((ids, level) in listOf(intArrayOf(StealingCreationObstacles.RIFT) to 40, StealingCreationObstacles.WALLS to 60)) {
                val obj = arena.first { it.id in ids && it.id == ids[0] }
                val (x0, y0, x1, y1) = StealingCreationObstacles.line(obj).toList()
                assertTrue(y1 - y0 > x1 - x0, "the template's ${obj.name} lines run north-south")
                val west = Location(x0 - 1, obj.location.y, 0)
                standAt(b1, west)
                // Given too little Agility, Then nothing happens
                b1.skills.setStaticLevel(Skills.AGILITY, level - 1); b1.skills.setLevel(Skills.AGILITY, level - 1)
                assertFalse(StealingCreationObstacles.cross(b1, obj))
                TestUtils.advanceTicks(3, false)
                assertEquals(west, b1.location)
                // When they have it, Then one click puts them on the far side, and back
                b1.skills.setStaticLevel(Skills.AGILITY, level); b1.skills.setLevel(Skills.AGILITY, level)
                assertTrue(StealingCreationObstacles.cross(b1, obj))
                TestUtils.advanceTicks(8, false)
                assertEquals(Location(x1 + 1, west.y, 0), b1.location, "${obj.name}: not across")
                assertTrue(StealingCreationObstacles.cross(b1, obj))
                TestUtils.advanceTicks(8, false)
                assertEquals(west, b1.location, "${obj.name}: not back")
            }
            game.end(); TestUtils.advanceTicks(6, false)
        } finally {
            ps.forEach { it.close() }
        }
    }

    @Test
    fun a_fog_bank_is_entered_with_its_option_and_left_on_foot() = withGame("enter") { game, b1, _, _, _ ->
        val fog = game.fogs.first()
        val bank = arenaObjects(game).first { it.id == StealingCreationLayout.FOG_LOC && fog.insideBorder(it.location) }
        assertEquals("Enter", bank.definition.options[0])
        standAt(b1, Location(fog.southWestX - 1, fog.southWestY + 2, 0))
        // When b1 clicks Enter, Then they step in at the near edge
        assertTrue(StealingCreationObstacles.enterFog(b1, game, bank))
        TestUtils.advanceTicks(3, false)
        assertEquals(Location(fog.southWestX, fog.southWestY + 2, 0), b1.location)
        assertTrue(game.inFog(b1.location))
    }

    @Test
    fun a_base_shelters_its_team_who_can_still_strike_out_at_raiders() = withGame("base") { game, b1, _, r1, _ ->
        val blue = game.baseOf(StealingCreationGame.Team.BLUE)
        val gap = arenaObjects(game).first { it.id in StealingCreationLayout.BLUE_FIELDS && it.rotation == 1 }
        // Given red camps just outside blue's gap and blue stands inside
        standAt(r1, gap.location.transform(0, 1, 0))
        standAt(b1, gap.location)
        assertTrue(blue.insideBorder(b1.location) && !blue.insideBorder(r1.location))
        // Then blue can attack red, and red can't attack blue
        assertTrue(game.zone.continueAttack(b1, r1, CombatStyle.RANGE, false), "the base's team can't strike out")
        assertFalse(game.zone.continueAttack(r1, b1, CombatStyle.RANGE, false), "a raider hit someone in their base")
    }

    @Test
    fun the_camp_bank_chest_has_the_bank_map_icon_beside_it() {
        // The server keeps no shape-22 map loc (LandscapeParser flags its tile only), so it cannot see the marker: this
        // checks the chest is in place and that the cache edits declare the bank's marker (loc 2738) beside it. That the
        // minimap draws it is a client check.
        assertEquals(4483, core.game.world.map.RegionManager.getObject(3138, 3628, 0, -1, 10)?.id, "the camp's bank chest")
        val edits = java.io.File("tools/cache/src/Edits.kt").readText()
        assertTrue(edits.contains("LocAddition(2738, 0, 3139, 3628, type = 22)"), "the cache edits place no bank marker beside the camp's bank chest")
    }

    @Test
    fun reward_points_follow_the_2009_table() {
        assertEquals(0, StealingCreation.rewardPoints(999))
        assertEquals(1, StealingCreation.rewardPoints(1_000))
        assertEquals(19, StealingCreation.rewardPoints(19_999))
        assertEquals(20, StealingCreation.rewardPoints(21_999))
        assertEquals(21, StealingCreation.rewardPoints(22_000))
        assertEquals(24, StealingCreation.rewardPoints(50_000))
        assertEquals(26, StealingCreation.rewardPoints(146_000))
    }

    @Test
    fun with_minigames_solo_one_player_starts_plays_and_is_rewarded() {
        val p = TestUtils.getMockPlayer("sc-solo")
        val settings = core.game.world.GameWorld.settings!!
        try {
            // Given the flag off, one player in the blue pen starts no countdown
            settings.minigames_solo = false
            StealingCreationLobby.countdown = -1
            p.location = Location(3127, 3624, 0) // in the blue pen: the lobby drops whoever has left their pen
            StealingCreationLobby.blue.add(p)
            repeat(5) { StealingCreationLobby.tick() }
            assertEquals(-1, StealingCreationLobby.countdown, "flag off: a short team starts nothing")

            // When the flag is on, Then the countdown runs and the game starts with the red team empty
            settings.minigames_solo = true
            repeat(StealingCreation.WAIT_MINUTES * core.tools.ticksPerMinute + 1) { if (StealingCreationLobby.game == null) StealingCreationLobby.tick() }
            val game = StealingCreationLobby.game ?: fail("no game started")
            TestUtils.advanceTicks(2, false)
            assertTrue(game.active)
            assertEquals(StealingCreationGame.Team.BLUE, game.teamOf(p))
            assertEquals(0, game.teamScore(StealingCreationGame.Team.RED))

            // When they gather a clay and deposit it, Then it scores
            val fragments = game.stock.keys.first { getScenery(it)?.id == StealingCreation.FRAGMENTS }
            standAt(p, game, fragments)
            game.gather(p, getScenery(fragments)!!)
            assertEquals(StealingCreation.DEPOSIT_CLAY_POINTS, game.deposit(p))
            assertEquals(StealingCreation.GATHER_POINTS + StealingCreation.DEPOSIT_CLAY_POINTS, game.score(p))

            // When the clock runs out, Then the game ends and blue's win pays reward points with the tenth
            game.scores[p] = 2_000
            game.ticksLeft = 2
            TestUtils.advanceTicks(4, false)
            assertFalse(game.active)
            assertEquals(2, getAttribute(p, StealingCreation.REWARD_POINTS, 0))   // 2,000 + 10% = 2,200 -> 2
            assertNull(StealingCreationGame.of(p))
            assertNull(StealingCreationLobby.game)
        } finally {
            settings.minigames_solo = false
            StealingCreationLobby.blue.clear()
            p.close()
        }
    }

    @Test
    fun a_second_game_starts_beside_one_already_running() {
        val first = TestUtils.getMockPlayer("sc-first")
        val second = TestUtils.getMockPlayer("sc-second")
        val settings = core.game.world.GameWorld.settings!!
        try {
            // Given a game running
            settings.minigames_solo = true
            StealingCreationLobby.countdown = -1
            StealingCreationLobby.blue.add(first)
            val one = StealingCreationLobby.start()
            TestUtils.advanceTicks(2, false)
            assertTrue(one.active)

            // When the pens fill again, Then the countdown runs and a second game starts in its own instance
            second.location = Location(3127, 3624, 0) // in the blue pen: the lobby drops whoever has left their pen
            StealingCreationLobby.blue.add(second)
            repeat(StealingCreation.WAIT_MINUTES * core.tools.ticksPerMinute + 1) { if (StealingCreationLobby.game === one) StealingCreationLobby.tick() }
            val two = StealingCreationLobby.game ?: fail("no second game")
            assertNotSame(one, two)
            TestUtils.advanceTicks(2, false)
            assertTrue(one.active && two.active)
            assertEquals(setOf(one, two), StealingCreationLobby.games.toSet())

            // When both end, Then nothing is left running
            two.end(); one.end()
            assertTrue(StealingCreationLobby.games.isEmpty())
            assertNull(StealingCreationLobby.game)
        } finally {
            settings.minigames_solo = false
            StealingCreationLobby.blue.clear()
            first.close(); second.close()
        }
    }

    @Test
    fun a_spell_needs_a_catalytic_and_an_elemental_rune_and_the_kiln_makes_both() {
        val (b1, b2, r1, r2) = players()
        try {
            StealingCreationLobby.blue.addAll(listOf(b1, b2)); StealingCreationLobby.red.addAll(listOf(r1, r2))
            val game = StealingCreationLobby.start()
            TestUtils.advanceTicks(2, false)
            // Given class 2 clay, the kiln makes 30 of either kind
            b1.skills.setStaticLevel(Skills.RUNECRAFTING, 20); b1.skills.setLevel(Skills.RUNECRAFTING, 20)
            b1.inventory.add(Item(Kind.CLAY.item(2), 2))
            assertEquals(2, StealingCreationKiln.make(b1, game, Kind.ELEMENTAL_RUNES))
            assertEquals(30, b1.inventory.getAmount(Items.ELEMENTAL_RUNE_12850))
            val windStrike = arrayOf(Item(Items.AIR_RUNE_556), Item(Items.MIND_RUNE_558))
            // When b1 holds only elemental runes, Then Wind Strike lacks its mind rune
            assertEquals(Items.MIND_RUNE_558, SpellUtils.hasRunes(b1, windStrike)?.id)
            // When the kiln makes catalytic runes too, Then it casts with one of each
            assertEquals(2, StealingCreationKiln.make(b1, game, Kind.CATALYTIC_RUNES))
            assertEquals(30, b1.inventory.getAmount(Items.CATALYTIC_RUNE_12851))
            assertNull(SpellUtils.hasRunes(b1, windStrike))
            assertEquals(listOf(Items.ELEMENTAL_RUNE_12850 to 1, Items.CATALYTIC_RUNE_12851 to 1),
                getAttribute(b1, "spell:runes", ArrayList<Item>()).filter { it.amount > 0 }.map { it.id to it.amount }.sortedBy { it.first })
            // and each stands in for one rune: Fire Blast (5 fire, 4 air, 1 death) takes 9 elemental
            assertNull(SpellUtils.hasRunes(b1, arrayOf(Item(Items.FIRE_RUNE_554, 5), Item(Items.AIR_RUNE_556, 4), Item(Items.DEATH_RUNE_560))))
            assertEquals(9, getAttribute(b1, "spell:runes", ArrayList<Item>()).first { it.id == Items.ELEMENTAL_RUNE_12850 }.amount)
            game.end()
            TestUtils.advanceTicks(6, false)
        } finally {
            listOf(b1, b2, r1, r2).forEach { it.close() }
        }
    }

    @Test
    fun the_kiln_makes_clay_pouches_and_scrolls_and_a_clay_familiar_carries_a_load_home_and_lasts_the_game() {
        val ps = players(); val (b1, b2, _, _) = ps
        try {
            val game = startGame(ps)
            // Given level 40 Summoning with 30 points left: no class 3 pouch (the points left count, not the level)
            b1.skills.setStaticLevel(Skills.SUMMONING, 40); b1.skills.setLevel(Skills.SUMMONING, 30)
            b1.inventory.add(Item(Kind.CLAY.item(3), 3))
            assertEquals(0, StealingCreationKiln.usableClass(b1, Kind.POUCH))
            // When the points are back, a class 3 clay makes a class 3 pouch, and another three deposit scrolls
            b1.skills.setLevel(Skills.SUMMONING, 40)
            assertEquals(3, StealingCreationKiln.make(b1, game, Kind.POUCH))
            assertEquals(1, b1.inventory.getAmount(Kind.POUCH.item(3)))
            assertEquals(3, StealingCreationKiln.make(b1, game, Kind.SCROLL))
            assertEquals(3, b1.inventory.getAmount(StealingCreationFamiliars.SCROLL))
            // and the pouch summons a class 3 clay familiar in its combat form, room for twelve (from a tile with room for
            // its two tiles square: one of the 42 the base's random start picks from, 2,2, has none)
            standAt(b1, game.base.transform(2, 5, 0))
            core.game.interaction.InteractionListeners.run(Kind.POUCH.item(3), core.game.interaction.IntType.ITEM, "summon", b1, b1.inventory.getItem(Item(Kind.POUCH.item(3))))
            TestUtils.advanceTicks(2, false)
            val fam = b1.familiarManager.familiar as content.minigame.stealingcreation.ClayFamiliar
            assertEquals(StealingCreationFamiliars.npcFor(3) + 1, fam.id)
            assertEquals(12, fam.container.capacity())
            assertEquals(0, b1.inventory.getAmount(Kind.POUCH.item(3)))
            assertFalse(fam.isAttackable(b2, CombatStyle.MELEE, false), "a teammate attacked the familiar")
            // Then it carries clay and arrows, and a scroll sends them to the base for their deposit points
            b1.inventory.add(Item(Kind.ARROWS.item(1), 30))
            fam.transfer(b1.inventory.getItem(Item(Kind.CLAY.item(3))), 1, false)
            fam.transfer(b1.inventory.getItem(Item(Kind.ARROWS.item(1))), 30, false)
            assertEquals(2, fam.container.itemCount())
            val before = game.score(b1)
            assertTrue(fam.executeSpecialMove(content.skill.summoning.FamiliarSpecial(b1)))
            assertTrue(fam.container.isEmpty)
            assertEquals(2, b1.inventory.getAmount(StealingCreationFamiliars.SCROLL))
            assertEquals(before + StealingCreation.DEPOSIT_CLAY_POINTS * 3 + StealingCreation.DEPOSIT_ITEM_POINTS * 30 / 15, game.score(b1))
            assertEquals(1, game.stores[StealingCreationGame.Team.BLUE]!![Kind.CLAY.item(3)])
            assertEquals(30, game.stores[StealingCreationGame.Team.BLUE]!![Kind.ARROWS.item(1)])
            // and it stays until the game ends, which takes it
            TestUtils.advanceTicks(200, false)
            assertTrue(fam.isActive && b1.familiarManager.familiar === fam, "the familiar left before the game ended")
            game.end()
            TestUtils.advanceTicks(6, false)
            assertFalse(b1.familiarManager.hasFamiliar())
        } finally {
            ps.forEach { it.close() }
        }
    }

    @Test
    fun the_arena_altar_restores_prayer_summoning_points_and_run_energy() {
        val p = TestUtils.getMockPlayer("sc-altar")
        try {
            // Given prayer, summoning points and run energy all down
            p.skills.setStaticLevel(Skills.PRAYER, 70); p.skills.prayerPoints = 10.0
            p.skills.setStaticLevel(Skills.SUMMONING, 60); p.skills.setLevel(Skills.SUMMONING, 5)
            p.settings.runEnergy = 20.0
            // When it prays at the altar
            assertTrue(StealingCreationListeners.pray(p))
            // Then all three are back, and a full player is told so
            assertEquals(70.0, p.skills.prayerPoints)
            assertEquals(60, p.skills.getLevel(Skills.SUMMONING))
            assertEquals(100.0, p.settings.runEnergy)
            assertFalse(StealingCreationListeners.pray(p), "a full player prayed again")
        } finally {
            p.close()
        }
    }

    /** Starts a game for the four [players], two a side. */
    private fun startGame(ps: List<Player>): StealingCreationGame {
        StealingCreationLobby.blue.addAll(ps.take(2)); StealingCreationLobby.red.addAll(ps.drop(2))
        val game = StealingCreationLobby.start()
        TestUtils.advanceTicks(2, false)
        return game
    }

    @Test
    fun a_barrier_rings_a_deposit_with_four_pillars_and_team_doors_and_takes_four_pieces() {
        val ps = players(); val (b1, _, r1, _) = ps
        try {
            val game = startGame(ps)
            val base = game.regions.flatMap { it.assembleObjectList(0) }.first { it.id == StealingCreationBarriers.CORNER }
            val origin = Location(base.location.x and 7.inv(), base.location.y and 7.inv(), 0)
            fun ring() = (0..7).flatMap { x -> (0..7).mapNotNull { y -> getScenery(origin.transform(x, y, 0)) } }
                .filter { it.id in StealingCreationBarriers.BASES || it.id in StealingCreationBarriers.OWN_FACES }
            assertEquals(20, ring().size, "the template ring has 20 edge pieces")

            // Given three class 1 barriers, When b1 builds, Then nothing is built
            b1.inventory.add(Item(Kind.BARRIER.item(1), 3))
            assertNull(StealingCreationBarriers.build(b1, game, base))
            assertEquals(3, b1.inventory.getAmount(Kind.BARRIER.item(1)))
            // When b1 has four, Then the four are used and the ring is built
            b1.inventory.add(Item(Kind.BARRIER.item(1)))
            val barrier = StealingCreationBarriers.build(b1, game, base) ?: fail("no barrier built")
            assertEquals(0, b1.inventory.getAmount(Kind.BARRIER.item(1)))
            val pieces = ring()
            // four corners of three solid pillar pieces each, and two blue door tiles a side
            val pillars = pieces.filter { it.id == StealingCreationBarriers.pillarId(1, 0) }
            val doors = pieces.filter { it.id in StealingCreationBarriers.DOORS }
            assertEquals(12, pillars.size)
            assertEquals(8, doors.size)
            assertTrue(doors.all { it.id - StealingCreationBarriers.BLUE_DOOR in 0..1 }, "the doors are not blue")
            for (corner in listOf(1 to 1, 1 to 6, 6 to 1, 6 to 6)) assertTrue(pillars.any { it.location == origin.transform(corner.first, corner.second, 0) }, "no pillar at $corner")
            for (d in doors) assertTrue((d.location.x - origin.x) in 3..4 || (d.location.y - origin.y) in 3..4, "a door off a side's middle at ${d.location}")

            // Then the red team is shown the Attack faces, the blue team its own
            val door = doors.first()
            assertEquals(door.id, StealingCreationBarriers.faceFor(door, b1).id)
            assertEquals(door.id + StealingCreationBarriers.ENEMY_FACE, StealingCreationBarriers.faceFor(door, r1).id)
            assertNotNull(StealingCreationBarriers.clicked(r1, door.location.x, door.location.y, 0, door.id + StealingCreationBarriers.ENEMY_FACE))

            // and a teammate goes through a door into the ring and back out; the other team cannot
            b1.properties.teleportLocation = door.location; TestUtils.advanceTicks(1, false)
            assertFalse(barrier.encloses(b1.location), "b1 should start outside")
            assertTrue(StealingCreationBarriers.goThrough(b1, game, barrier, door)); TestUtils.advanceTicks(1, false)
            assertTrue(barrier.encloses(b1.location), "b1 did not go in")
            assertTrue(StealingCreationBarriers.goThrough(b1, game, barrier, door)); TestUtils.advanceTicks(1, false)
            assertFalse(barrier.encloses(b1.location), "b1 did not come out")
            r1.properties.teleportLocation = door.location; TestUtils.advanceTicks(1, false)
            assertFalse(StealingCreationBarriers.goThrough(r1, game, barrier, door)); TestUtils.advanceTicks(1, false)
            assertFalse(barrier.encloses(r1.location), "red went through blue's barrier")
            game.end(); TestUtils.advanceTicks(6, false)
        } finally {
            ps.forEach { it.close() }
        }
    }

    @Test
    fun a_barrier_cracks_through_four_states_falls_and_is_repaired() {
        val ps = players(); val (b1, _, r1, _) = ps
        try {
            val game = startGame(ps)
            val base = game.regions.flatMap { it.assembleObjectList(0) }.first { it.id == StealingCreationBarriers.CORNER }
            b1.skills.setStaticLevel(Skills.CONSTRUCTION, 20); b1.skills.setLevel(Skills.CONSTRUCTION, 20)
            b1.inventory.add(Item(Kind.BARRIER.item(2), 6))
            val barrier = StealingCreationBarriers.build(b1, game, base) ?: fail("no barrier built")
            val max = StealingCreationBarriers.maxHp(2)
            fun pillar() = getScenery(base.location)!!.id
            assertEquals(StealingCreationBarriers.pillarId(2, 0), pillar())
            // When the red team takes a quarter at a time, Then the pillars show each damage state in turn
            for (state in 1..3) {
                StealingCreationBarriers.damage(game, barrier, max / 4)
                assertEquals(StealingCreationBarriers.pillarId(2, state), pillar(), "state $state")
            }
            // and a repair with a class 2 barrier puts back a quarter
            assertTrue(StealingCreationBarriers.repair(b1, game, barrier))
            assertEquals(StealingCreationBarriers.pillarId(2, 2), pillar())
            assertFalse(StealingCreationBarriers.repair(r1, game, barrier), "red repaired blue's barrier")
            // When it is hit down to nothing, Then it falls and the bases are back
            StealingCreationBarriers.damage(game, barrier, max)
            assertEquals(StealingCreationBarriers.CORNER, pillar())
            assertTrue(game.barriers.isEmpty() && game.barrierPieces.isEmpty())
            game.end(); TestUtils.advanceTicks(6, false)
        } finally {
            ps.forEach { it.close() }
        }
    }

    @Test
    fun gathering_shows_the_clay_tool_and_the_toolbelt_stays_out() {
        val ps = players(); val (b1, _, _, _) = ps
        try {
            // Given a toolbelt holding a rune pickaxe
            b1.setAttribute("slayer-manager", content.skill.slayer.SlayerManager(b1))
            content.skill.slayer.GearTiers.setTier(b1, content.skill.slayer.Gear.TOOLBELT, 1)
            content.skill.slayer.SlayerRewards.of(b1).tools.add(Items.RUNE_PICKAXE_1275)
            assertTrue(b1.inventory.containsItem(Item(Items.RUNE_PICKAXE_1275)), "the belt's pickaxe should count outside the game")
            val game = startGame(ps)
            // Then inside the game the belt's tools are not carried
            assertFalse(b1.inventory.containsItem(Item(Items.RUNE_PICKAXE_1275)), "the toolbelt's pickaxe counts in Stealing Creation")
            // When b1 mines with a class 3 clay pickaxe, Then the animation is the class 3 clay pickaxe's
            b1.skills.setStaticLevel(Skills.MINING, 60); b1.skills.setLevel(Skills.MINING, 60)
            b1.inventory.add(Item(Kind.PICKAXE.item(3)))
            val rock = game.stock.keys.first { getScenery(it)?.let { o -> StealingCreation.Plot.ROCK.classOf(o.id) == 2 } == true }
            standAt(b1, game, rock)
            game.gather(b1, getScenery(rock)!!)
            TestUtils.advanceTicks(2, false)
            assertEquals(10610, b1.animator.animation?.id)
            assertEquals(10610, StealingCreation.Plot.ROCK.animation(3))
            assertEquals(10603, StealingCreation.Plot.TREE.animation(1))
            assertEquals(10617, StealingCreation.Plot.POOL.animation(5))
            assertEquals(10618, StealingCreation.Plot.SWARM.animation(1))
            b1.pulseManager.clear()
            game.end(); TestUtils.advanceTicks(6, false)
        } finally {
            ps.forEach { it.close() }
        }
    }

    @Test
    fun an_ancient_spell_casts_and_autocasts_with_a_clay_staff_and_kiln_runes() {
        val ps = players(); val (b1, _, _, _) = ps
        try {
            val game = startGame(ps)
            b1.spellBookManager.setSpellBook(core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT)
            for (skill in listOf(Skills.MAGIC, Skills.RUNECRAFTING, Skills.CRAFTING)) { b1.skills.setStaticLevel(skill, 50); b1.skills.setLevel(skill, 50) }
            // Given a clay staff wielded and runes of both kinds from the kiln
            b1.inventory.add(Item(Kind.CLAY.item(1), 3))
            assertEquals(1, StealingCreationKiln.make(b1, game, Kind.STAFF))
            b1.equipment.replace(Item(Kind.STAFF.item(1)), EquipmentContainer.SLOT_WEAPON)
            b1.inventory.remove(Item(Kind.STAFF.item(1)))
            assertEquals(1, StealingCreationKiln.make(b1, game, Kind.ELEMENTAL_RUNES))
            assertEquals(1, StealingCreationKiln.make(b1, game, Kind.CATALYTIC_RUNES))
            // Then Smoke Rush (Magic 50: fire, air, two chaos, two death) meets its needs on them
            val book = core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT
            content.skill.magic.SmokeSpells().newInstance(null)
            val smokeRush = book.getSpell(8)!!
            assertTrue(smokeRush.meetsRequirements(b1, true, false), "Smoke Rush could not be cast with kiln runes")
            assertEquals(listOf(Items.ELEMENTAL_RUNE_12850 to 2, Items.CATALYTIC_RUNE_12851 to 4),
                getAttribute(b1, "spell:runes", ArrayList<Item>()).filter { it.amount > 0 }.map { it.id to it.amount }.sortedBy { it.first })
            // and the clay staff autocasts Ancient Magicks
            val tab = core.game.node.entity.combat.equipment.WeaponInterface(b1)
            tab.updateInterface()
            assertTrue(tab.canAutocast(false), "a clay staff could not autocast ancients")
            game.end(); TestUtils.advanceTicks(6, false)
        } finally {
            ps.forEach { it.close() }
        }
    }

    @Test
    fun a_game_with_only_bots_left_in_it_ends_half_a_minute_later_and_a_pen_is_never_full_for_a_person() {
        val person = TestUtils.getMockPlayer("sc-leaver")
        val bots = (0 until StealingCreation.MAX_TEAM + 2).map { TestUtils.getMockPlayer("sc-bot$it", isBot = true) }
        try {
            // Given a pen holding more bots than a team: a game takes the person and bots up to the team's size
            StealingCreationLobby.blue.addAll(bots); StealingCreationLobby.blue.add(person)
            StealingCreationLobby.red.add(bots.last()); StealingCreationLobby.blue.remove(bots.last())
            val game = StealingCreationLobby.start()
            assertEquals(StealingCreationGame.Team.BLUE, game.teamOf(person), "the person was left behind for a bot")
            assertEquals(StealingCreation.MAX_TEAM, game.teams.values.count { it == StealingCreationGame.Team.BLUE })
            assertEquals(2, StealingCreationLobby.blue.size, "the bots over the limit wait for the next game")
            TestUtils.advanceTicks(3, false)
            assertTrue(game.active)

            // When the person leaves, Then the bots' game ends after ABANDON_SECONDS, long before its clock
            game.leave(person, false)
            TestUtils.advanceTicks(StealingCreationGame.ABANDON_SECONDS * core.tools.ticksPerMinute / 60 + 3, false)
            assertFalse(game.active, "the bots played on with nobody there")
            assertNull(StealingCreationLobby.game)
        } finally {
            StealingCreationLobby.blue.clear(); StealingCreationLobby.red.clear()
            person.close(); bots.forEach { it.close() }
        }
    }

    @Test
    fun a_bots_held_kit_survives_a_second_store_and_comes_back_whole() {
        TestUtils.getMockPlayer("sc-kit", isBot = true).use { bot ->
            // Given a bot wearing a sword and carrying a lobster puts its kit away
            bot.equipment.replace(Item(Items.BRONZE_SWORD_1277), EquipmentContainer.SLOT_WEAPON)
            bot.inventory.add(Item(Items.LOBSTER_379))
            assertTrue(StealingCreation.storeOwnItems(bot))
            // When it picks up something of its own and is stored again (the stile, then the pen)
            bot.inventory.add(Item(Items.TINDERBOX_590))
            StealingCreation.storeOwnItems(bot)
            // Then after the game it has all three back
            assertTrue(StealingCreation.restoreOwnKit(bot))
            assertTrue(inEquipment(bot, Items.BRONZE_SWORD_1277), "the sword held from the first store")
            assertEquals(1, bot.inventory.getAmount(Items.LOBSTER_379))
            assertEquals(1, bot.inventory.getAmount(Items.TINDERBOX_590))
        }
    }

    @Test
    fun a_staged_rl_check_counts_the_game_in_2009s_ticks_and_tallies_each_players_play() {
        val (b1, b2, r1, r2) = players()
        try {
            // Given a measuring world with its RL members' check staged
            platform.rl.Seats.urlOverride = "http://seats"; platform.rl.Seats.dialOverride["sc"] = true; platform.rl.Seats.stageOverride["sc"] = true
            StealingCreationLobby.blue.addAll(listOf(b1, b2)); StealingCreationLobby.red.addAll(listOf(r1, r2))
            // When a game starts and a player gathers a clay, shapes it and deposits what it made
            val game = StealingCreationLobby.start()
            TestUtils.advanceTicks(2, false)
            val fragments = game.stock.keys.first { getScenery(it)?.id == StealingCreation.FRAGMENTS }
            standAt(b1, game, fragments)
            game.gather(b1, getScenery(fragments)!!)
            StealingCreationKiln.make(b1, game, Kind.FOOD)
            game.deposit(b1)
            // Then its clock is the 2,000 ticks the policy trained on, and its tally counts one gathered, one made and
            // the deposit's points
            assertEquals(StealingCreation.GAME_MINUTES * 100, game.length)
            val t = game.tally[b1]!!
            assertEquals(1, t[0]); assertEquals(1, t[2]); assertTrue(t[1] > 0, t.toList().toString())
            game.end()
        } finally {
            platform.rl.Seats.urlOverride = null; platform.rl.Seats.dialOverride.clear(); platform.rl.Seats.stageOverride.clear()
            StealingCreationLobby.blue.clear(); StealingCreationLobby.red.clear()
            listOf(b1, b2, r1, r2).forEach { it.close() }
        }
    }
}
