package content

import MockPlayer
import TestUtils
import content.minigame.castlewars.*
import content.data.skill.SkillingTool
import core.api.getScenery
import core.api.getVarbit
import core.api.getVarp
import core.api.inEquipment
import core.api.inInventory
import core.game.global.action.SpecialLadders
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.SlayerRewards
import org.rs09.consts.Items

/** A short Castle Wars game between two players: the portals, the start, a capture, the end and the tickets. */
class CastleWarsTest {
    companion object {
        /** Saradomin's side door (4465, "Unlock") in the castle's west wall, and a tile beside it. */
        val SIDE_DOOR = Location(2415, 3073, 0)
        val SIDE_DOOR_INSIDE = Location(2416, 3073, 0)

        init {
            TestUtils.preTestSetup()
            GameWorld.settings?.enable_castle_wars = true
            for (content in listOf(CastleWarsClock(), CastleWarsListeners(), CastleWarsWaitingArea(), CastleWarsGameArea(), CastleWarsCatapult()))
                ClassScanner.loadContentInterface(content)
        }
    }

    @BeforeEach
    fun shortGame() {
        CastleWarsGame.waitTicks = 5
        CastleWarsGame.gameTicks = 30
        CastleWarsGame.reset()
    }

    @Test
    fun theTicketShopSellsTheThreeHalosAt75TicketsEachAndOneIsWornOnTheHead() {
        Halos.Listeners().defineListeners()
        if (core.game.shops.Shops.shopsById.isEmpty()) core.game.shops.Shops().startup()
        val shop = core.game.shops.Shops.shopsById.getValue(255) // Lanthus's ticket exchange
        TestUtils.getMockPlayer("haloshopper").use { p ->
            val cont = shop.getContainer(p)
            p.setAttribute("shop-cont", cont)
            for (halo in Halos.ALL) {
                val slot = cont.getSlot(Item(halo))
                assertTrue(slot >= 0, "${Item(halo).name} is not in the shop")
                assertEquals(75, shop.getBuyPrice(p, slot).amount)
            }
            assertEquals("Guthix halo", Item(Halos.GUTHIX).name)
            assertEquals(0, ItemDefinition.forId(Halos.SARADOMIN).getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1), "a head item")
            assertFalse(ItemDefinition.forId(Halos.SARADOMIN).getConfiguration(core.game.system.config.ItemConfigParser.REMOVE_HEAD, false), "the hair stays")
            p.equipment.replace(Item(Halos.SARADOMIN), 0)
            core.game.container.impl.EquipmentContainer.updateBonuses(p)
            assertEquals(3, p.properties.bonuses[12], "+3 prayer")
            assertFalse(ItemDefinition.forId(Halos.ZAMORAK).isTradeable)
        }
    }

    /** Clicks [option] on the object [id] at [loc], then lets the world turn so the teleport lands. */
    private fun click(p: Player, id: Int, loc: Location, option: String) {
        val handler = InteractionListeners.get(id, IntType.SCENERY.ordinal, option) ?: fail("no handler for $id $option")
        p.setAttribute("interact:option", option.lowercase())
        handler.invoke(p, Scenery(id, loc))
        settle(p)
    }

    private fun settle(p: Player) {
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun lobby(p: Player) { p.location = Location(2442, 3090, 0) }

    @Test
    fun two_players_join_through_the_portals_play_a_game_and_the_winners_get_two_tickets() {
        TestUtils.getMockPlayer("cw-sara").use { sara ->
            TestUtils.getMockPlayer("cw-zam").use { zam ->
                // Given two players in the lobby, When each steps through a god's portal
                lobby(sara); lobby(zam)
                click(sara, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                click(zam, CastleWars.joinGuthixTeamPortal, Location(2438, 3089, 0), "Enter")
                // Then they wait in their rooms in their team's colours and the lobby clock runs
                assertTrue(CastleWarsTeam.SARADOMIN.waitingRoom.insideBorder(sara.location), "Saradomin waiting room, got ${sara.location}")
                assertTrue(CastleWarsTeam.ZAMORAK.waitingRoom.insideBorder(zam.location), "Guthix sent the second player to Zamorak, got ${zam.location}")
                assertTrue(inEquipment(sara, CastleWars.saradominTeamHoodedCloak))
                assertTrue(inEquipment(zam, CastleWars.zamorakTeamHoodedCloak))
                assertEquals(CastleWarsTeam.ZAMORAK, CastleWarsGame.waitingTeamOf(zam))

                // When the five "minutes" pass, Then the game starts in the respawn rooms with the team overlays
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(sara); settle(zam)
                assertTrue(CastleWarsGame.running)
                assertTrue(CastleWarsTeam.SARADOMIN.respawnRoom.insideBorder(sara.location), "respawn room, got ${sara.location}")
                assertTrue(CastleWarsTeam.ZAMORAK.respawnRoom.insideBorder(zam.location), "respawn room, got ${zam.location}")
                assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.teamOf(sara))
                assertTrue(sara.properties.isSafeZone, "no item loss on death inside")

                // When Saradomin takes the Zamorak standard from its stand and captures it on his own
                sara.location = Location(2370, 3132, 3)
                click(sara, CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation, "Capture")
                assertTrue(inEquipment(sara, CastleWars.zamorakFlag), "carries the banner")
                assertEquals(FlagState.TAKEN, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK])
                assertFalse(sara.zoneMonitor.teleport(0, null), "the standard's holder can't teleport")
                sara.location = Location(2428, 3075, 3)
                click(sara, CastleWars.saradominStand, CastleWarsTeam.SARADOMIN.standLocation, "Capture")
                // Then Saradomin leads 1-0 and both see it
                assertEquals(1, CastleWarsGame.score[CastleWarsTeam.SARADOMIN])
                assertEquals(FlagState.SAFE, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK])
                assertFalse(inEquipment(sara, CastleWars.zamorakFlag))
                assertEquals(1, getVarbit(zam, CastleWarsTeam.SARADOMIN.scoreVarbit))
                assertEquals(1, getVarbit(sara, CastleWarsTeam.SARADOMIN.scoreVarbit))
                assertEquals(0, getVarbit(sara, CastleWarsTeam.ZAMORAK.scoreVarbit))

                // When the game runs out, Then the winners get two tickets, the losers none, and everyone is in the lobby
                TestUtils.advanceTicks(CastleWarsGame.gameTicks + 1, false)
                settle(sara); settle(zam)
                assertFalse(CastleWarsGame.running)
                assertEquals(2, sara.inventory.getAmount(Items.CASTLE_WARS_TICKET_4067))
                assertEquals(0, zam.inventory.getAmount(Items.CASTLE_WARS_TICKET_4067))
                assertTrue(CastleWars.lobbyBankArea.insideBorder(sara.location), "back in the lobby, got ${sara.location}")
                assertFalse(inEquipment(sara, CastleWars.saradominTeamHoodedCloak), "the colours come off")
                assertNull(CastleWarsGame.teamOf(sara))
                // and the match is on the spectator page's rail: the captures each side and the winner
                val result = platform.live.Lines.since(0).last { it["event"] == "game_result" && it["game"] == "castle_wars" }
                assertEquals(listOf(listOf(1, 0), "Saradomin", CastleWarsGame.matchId), listOf(result["score"], result["winner"], result["match"]))
            }
        }
    }

    @Test
    fun a_draw_pays_one_ticket_each_and_nobody_starts_a_game_alone() {
        TestUtils.getMockPlayer("cw-alone").use { alone ->
            TestUtils.getMockPlayer("cw-late").use { late ->
                lobby(alone); lobby(late)
                click(alone, CastleWars.joinZamorakTeamPortal, Location(2438, 3082, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks * 3, false)
                assertFalse(CastleWarsGame.running, "one side empty: no game")
                assertEquals(0, getVarp(alone, 380), "the lobby clock shows nothing to wait for")

                click(late, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                assertTrue(CastleWarsGame.running)
                TestUtils.advanceTicks(CastleWarsGame.gameTicks + 1, false)
                assertFalse(CastleWarsGame.running)
                assertEquals(1, alone.inventory.getAmount(Items.CASTLE_WARS_TICKET_4067))
                assertEquals(1, late.inventory.getAmount(Items.CASTLE_WARS_TICKET_4067))
            }
        }
    }

    @Test
    fun capes_and_helms_stay_outside_and_the_colours_cannot_come_off() {
        TestUtils.getMockPlayer("cw-hat").use { p ->
            lobby(p)
            p.equipment.add(core.game.node.item.Item(Items.IRON_MED_HELM_1137))
            click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
            assertFalse(CastleWarsTeam.SARADOMIN.waitingRoom.insideBorder(p.location), "a helm keeps you out")
            p.equipment.clear()
            click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
            assertTrue(CastleWarsTeam.SARADOMIN.waitingRoom.insideBorder(p.location))
            val unequip = InteractionListeners.getUnequip(CastleWars.saradominTeamHoodedCloak) ?: fail("no unequip handler")
            assertFalse(unequip.invoke(p, p.equipment[1]!!), "the hooded cloak stays on")
            assertFalse(inInventory(p, CastleWars.saradominTeamHoodedCloak))
        }
    }

    @Test
    fun with_minigames_solo_one_player_starts_plays_and_wins_a_game_alone() {
        TestUtils.getMockPlayer("cw-solo").use { solo ->
            try {
                // Given the flag off, one player waiting starts nothing
                GameWorld.settings?.minigames_solo = false
                lobby(solo)
                click(solo, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks * 3, false)
                assertFalse(CastleWarsGame.running, "flag off: one side empty, no game")

                // When the flag is on, Then the same lone player's countdown runs and the game starts with Zamorak empty
                GameWorld.settings?.minigames_solo = true
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(solo)
                assertTrue(CastleWarsGame.running)
                assertTrue(CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).isEmpty())
                assertTrue(CastleWarsTeam.SARADOMIN.respawnRoom.insideBorder(solo.location), "respawn room, got ${solo.location}")

                // When they take the Zamorak standard and capture it on their own stand, Then Saradomin scores
                solo.location = Location(2370, 3132, 3)
                click(solo, CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation, "Capture")
                solo.location = Location(2428, 3075, 3)
                click(solo, CastleWars.saradominStand, CastleWarsTeam.SARADOMIN.standLocation, "Capture")
                assertEquals(1, CastleWarsGame.score[CastleWarsTeam.SARADOMIN])

                // When the clock runs out, Then the game ends, the win pays two tickets and they are back in the lobby
                TestUtils.advanceTicks(CastleWarsGame.gameTicks + 1, false)
                settle(solo)
                assertFalse(CastleWarsGame.running)
                assertEquals(2, solo.inventory.getAmount(Items.CASTLE_WARS_TICKET_4067))
                assertTrue(CastleWars.lobbyBankArea.insideBorder(solo.location), "back in the lobby, got ${solo.location}")
            } finally {
                GameWorld.settings?.minigames_solo = false
            }
        }
    }

    // ---- the owner's review --------------------------------------------------------------------------------------------

    /** Puts [p] on [team] in a running game at [at], as the start of a game does. */
    private fun playing(p: Player, team: CastleWarsTeam, at: Location) {
        CastleWarsGame.playing.getValue(team).add(p)
        p.location = at
    }

    @Test
    fun the_catapult_pad_is_the_arena_two_tiles_a_step_turned_half_round_for_zamorak() {
        // Saradomin: (0, 0) the arena's south-west corner, (30, 30) its north-east, (15, 15) its middle
        assertEquals(Location(2369, 3073, 0), CastleWarsCatapult.target(CastleWarsTeam.SARADOMIN, 0, 0))
        assertEquals(Location(2399, 3103, 0), CastleWarsCatapult.target(CastleWarsTeam.SARADOMIN, 15, 15))
        assertEquals(Location(2429, 3133, 0), CastleWarsCatapult.target(CastleWarsTeam.SARADOMIN, 30, 30))
        assertEquals(Location(2389, 3093, 0), CastleWarsCatapult.target(CastleWarsTeam.SARADOMIN, 10, 10))
        // the own catapult sits near the pad's bottom right and the enemy's near its top left, for either side
        for (team in CastleWarsTeam.values()) {
            val own = team.catapult.transform(1, 1, 0)          // the middle of the 3x3 catapult
            val enemy = team.other.catapult.transform(1, 1, 0)
            assertTrue(CastleWarsCatapult.target(team, 22, 8).withinDistance(own, 1), "$team's own catapult at (22, 8)")
            assertTrue(CastleWarsCatapult.target(team, 8, 22).withinDistance(enemy, 1), "$team's enemy catapult at (8, 22)")
        }
        // Zamorak's pad is Saradomin's turned about the arena's middle (2399.5, 3103.5)
        for ((x, y) in listOf(0 to 0, 30 to 30, 15 to 15, 3 to 27, 22 to 7)) {
            val s = CastleWarsCatapult.target(CastleWarsTeam.SARADOMIN, x, y)
            assertEquals(Location(4799 - s.x, 6207 - s.y, 0), CastleWarsCatapult.target(CastleWarsTeam.ZAMORAK, x, y), "($x, $y)")
        }
    }

    @Test
    fun a_staircase_climbs_from_the_middle_of_its_steps() {
        // Saradomin's stair up to the wall: its foot (Steps, Climb-up) at 3077, its head (Staircase, Climb-down) at 3075
        val middle = Location(2417, 3076, 0)
        for ((at, option) in listOf(Location(2417, 3077, 0) to "Climb-up", Location(2417, 3075, 0) to "Climb-down")) {
            TestUtils.getMockPlayer("cw-stairs-$option").use { p ->
                playing(p, CastleWarsTeam.SARADOMIN, middle)
                val stair = getScenery(at) ?: fail("no stair at $at")
                assertTrue(InteractionListeners.run(stair.id, IntType.SCENERY, option, p, stair))
                TestUtils.advanceTicks(3, false)
                val landed = p.properties.teleportLocation ?: p.location
                assertEquals(SpecialLadders.getDestination(at), landed, "$option from the middle step")
            }
        }
    }

    @Test
    fun the_team_unlocks_its_side_door_open_and_locks_it_shut_and_the_enemy_must_pick_it() {
        TestUtils.getMockPlayer("cw-door-sara").use { sara ->
            TestUtils.getMockPlayer("cw-door-zam").use { zam ->
                playing(sara, CastleWarsTeam.SARADOMIN, SIDE_DOOR_INSIDE)
                playing(zam, CastleWarsTeam.ZAMORAK, SIDE_DOOR_INSIDE)
                val locked = getScenery(SIDE_DOOR) ?: fail("no side door at $SIDE_DOOR")
                assertEquals(CastleWars.saradominSideDoor, locked.id, "the side door starts locked")

                // the team's Unlock swings it open, and its Lock shuts it again
                interact(sara, locked, "Unlock")
                assertNull(getScenery(SIDE_DOOR)?.takeIf { it.id == CastleWars.saradominSideDoor }, "unlocked, the door no longer stands shut")
                val open = openSideDoorNear(SIDE_DOOR) ?: fail("no open side door near $SIDE_DOOR")
                interact(zam, open, "Lock")
                assertNotNull(openSideDoorNear(SIDE_DOOR), "the enemy can't lock it")
                interact(sara, open, "Lock")
                assertNull(openSideDoorNear(SIDE_DOOR))
                assertEquals(CastleWars.saradominSideDoor, getScenery(SIDE_DOOR)?.id, "locked shut again")

                // the enemy's Unlock is a pick (30% at Thieving 1): it opens the door only when it succeeds
                zam.skills.setStaticLevel(Skills.THIEVING, 1)
                var tries = 0
                while (openSideDoorNear(SIDE_DOOR) == null && tries < 200) { interact(zam, getScenery(SIDE_DOOR)!!, "Unlock"); tries++ }
                assertNotNull(openSideDoorNear(SIDE_DOOR), "picked open")
            }
        }
    }

    /** The overlay's own words (cs2 1367, 1368): health in per cent, then 1 for unlocked, cleared, cleared, destroyed. */
    @Test
    fun the_overlay_tells_each_side_the_state_of_its_own_castle() {
        inGame("cw-castle-state").use { sara ->
            TestUtils.getMockPlayer("cw-castle-foe").use { zam ->
                playing(zam, CastleWarsTeam.ZAMORAK, SIDE_DOOR_INSIDE)
                CastleWarsGame.enterArena(zam, CastleWarsTeam.ZAMORAK)
                fun shown(p: Player, first: Int) = (0..4).map { getVarbit(p, first + it) }
                assertEquals(listOf(100, 0, 0, 0, 0), shown(sara, 136), "a whole castle at the start")

                CastleWarsListeners.doorHealth[platform.rl.Castle.DOORS.getValue(CastleWarsTeam.SARADOMIN)[0]] = 40
                interact(sara, getScenery(SIDE_DOOR)!!, "Unlock")
                core.game.world.map.RegionManager.getObject(CastleWars.rockSites[2])!!.let { rocks ->
                    repeat(2) { CastleWarsListeners.explodeRocks(zam, Item(CastleWars.cwExplosivePotion), getScenery(rocks.location)!!) }
                }
                val at = CastleWarsTeam.SARADOMIN.catapult
                val catapult = (-3..3).flatMap { dx -> (-3..3).mapNotNull { dy -> getScenery(at.transform(dx, dy, 0)) } }.first { it.id in CastleWars.catapults }
                CastleWarsListeners.explodeCatapult(zam, Item(CastleWars.cwExplosivePotion), catapult)
                CastleWarsGame.tick()
                assertEquals(listOf(40, 1, 0, 1, 1), shown(sara, 136))
                assertEquals(listOf(100, 0, 0, 0, 0), shown(zam, 146), "the enemy's own castle is whole")

                CastleWarsGame.reset()
            }
        }
    }

    @Test
    fun a_new_game_finds_the_large_doors_shut() {
        val doors = platform.rl.Castle.DOORS.values.flatten()
        TestUtils.getMockPlayer("cw-large-doors").use { p ->
            playing(p, CastleWarsTeam.SARADOMIN, SIDE_DOOR_INSIDE)
            val shut = doors.map { getScenery(it)?.id ?: -1 }
            assertTrue(shut.all { it in CastleWars.largeDoorsClosed }, "$shut")
            for (leaves in platform.rl.Castle.DOORS.values) interact(p, getScenery(leaves[0])!!, "Open")
            assertTrue(doors.none { (getScenery(it)?.id ?: -1) in CastleWars.largeDoorsClosed }, "both castles stand open")

            CastleWarsGame.reset()

            assertEquals(shut, doors.map { getScenery(it)?.id ?: -1 })
        }
    }

    @Test
    fun a_new_game_finds_the_floors_tinderboxes_and_buckets_back() {
        if (core.game.node.item.GroundItemManager.getItems().none { it is core.game.system.config.GroundSpawnLoader.GroundSpawn }) core.game.system.config.GroundSpawnLoader().load()
        val spawns = platform.rl.Castle.SPAWNS
        fun down() = spawns.map { s -> core.game.node.item.GroundItemManager.getItems().count { it === s } }
        assertEquals(List(6) { 1 }, down())
        spawns.forEach { core.game.node.item.GroundItemManager.destroy(it) }
        assertEquals(List(6) { 0 }, down())
        CastleWarsGame.reset()
        assertEquals(List(6) { 1 }, down())
        TestUtils.advanceTicks(200, false)
        assertEquals(List(6) { 1 }, down(), "the old respawn does not add a second one")
    }

    @Test
    fun a_side_door_shut_again_leaves_the_walls_about_it_as_they_were() {
        for (door in platform.rl.Castle.SIDE_DOORS.values) {
            fun walls() = (-3..3).flatMap { dx -> (-3..3).map { dy -> door.transform(dx, dy, 0) } }
                .map { core.game.world.map.RegionManager.getClippingFlag(it) to core.game.world.map.RegionManager.getClippingFlag(it, true) }
            val before = walls()
            CastleWarsListeners.openSideDoor(getScenery(door)!!)
            assertNotEquals(before, walls())
            CastleWarsListeners.resetScenery()
            assertEquals(before, walls(), "$door")
        }
    }

    private fun interact(p: Player, node: core.game.node.Node, option: String) {
        val handler = InteractionListeners.get(node.id, IntType.SCENERY.ordinal, option) ?: fail("no handler for ${node.id} $option")
        p.setAttribute("interact:option", option.lowercase())
        handler.invoke(p, node)
    }

    private fun openSideDoorNear(loc: Location) = (-1..1).flatMap { dx -> (-1..1).map { dy -> getScenery(loc.transform(dx, dy, 0)) } }
        .firstOrNull { it != null && it.id in CastleWars.sideDoorsOpen }

    @Test
    fun a_barricade_goes_up_on_the_tick_set_up_is_clicked() {
        TestUtils.getMockPlayer("cw-barricade").use { p ->
            val here = (0..20).map { Location(2390 + it, 3100, 0) }.first { core.game.world.map.RegionManager.isTeleportPermitted(it) }
            playing(p, CastleWarsTeam.SARADOMIN, here)
            p.inventory.add(Item(CastleWars.cwBarricade))
            // the inventory's Set-up, as the client's click arrives: no tick passes before the barricade stands
            val item = p.inventory[p.inventory.getSlot(Item(CastleWars.cwBarricade))]
            item.interaction.handleItemOption(p, item.interaction[0] ?: fail("no Set-up option"), p.inventory)
            assertTrue(CastleWarsListeners.barricadesNear(here, 0).any { it.location == here }, "standing on the click's tick")
            assertFalse(inInventory(p, CastleWars.cwBarricade))
        }
    }

    @Test
    fun the_rocks_take_a_carried_pickaxe_never_the_toolbelts() {
        TestUtils.getMockPlayer("cw-pick").use { p ->
            p.setAttribute("slayer-manager", content.skill.slayer.SlayerManager(p))
            GearTiers.setTier(p, Gear.TOOLBELT, 1)
            SlayerRewards.of(p).tools.add(Items.RUNE_PICKAXE_1275)
            p.skills.setStaticLevel(Skills.MINING, 41)
            lobby(p)
            assertEquals(SkillingTool.RUNE_PICKAXE, SkillingTool.getPickaxe(p), "outside, the belt's pickaxe counts")
            playing(p, CastleWarsTeam.SARADOMIN, Location(2400, 3100, 0))
            assertNull(SkillingTool.getPickaxe(p), "in the arena the belt sits out")
            p.inventory.add(Item(Items.BRONZE_PICKAXE_1265))
            assertEquals(SkillingTool.BRONZE_PICKAXE, SkillingTool.getPickaxe(p), "the table's bronze pickaxe does")
        }
    }

    @Test
    fun leaving_mid_game_takes_every_arena_item_but_leaves_what_you_brought() {
        TestUtils.getMockPlayer("cw-leaver").use { p ->
            lobby(p)
            p.inventory.add(Item(Items.TINDERBOX_590), Item(Items.BUCKET_1925))
            click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
            CastleWarsGame.startGame()
            settle(p)
            assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.teamOf(p))
            // picked up in the castle: a second tinderbox, a bucket filled at the tap, and one of everything off the tables
            p.inventory.add(Item(Items.TINDERBOX_590), Item(Items.BUCKET_OF_WATER_1929))
            for (id in CastleWars.cwTableItemRewardMap.values.toSet()) p.inventory.add(Item(id))
            click(p, CastleWars.saradominExitPortal, Location(2426, 3081, 1), "Leave")
            assertNull(CastleWarsGame.teamOf(p))
            assertEquals(1, p.inventory.getAmount(Items.TINDERBOX_590), "the tinderbox brought in stays, the arena's goes")
            assertEquals(1, p.inventory.getAmount(Items.BUCKET_1925) + p.inventory.getAmount(Items.BUCKET_OF_WATER_1929), "one bucket brought, one left")
            for (id in CastleWars.cwTableItemRewardMap.values.toSet()) assertFalse(inInventory(p, id), "${ItemDefinition.forId(id).name} taken back")
        }
    }

    /** A Saradomin player alone in a started game. */
    private fun inGame(name: String, rights: core.game.node.entity.player.info.Rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER): MockPlayer =
        TestUtils.getMockPlayer(name, rights = rights).also { p ->
            lobby(p)
            click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
            CastleWarsGame.startGame()
            settle(p)
            assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.teamOf(p))
        }

    @Test
    fun the_standard_carried_as_the_game_ends_goes_back_to_its_stand_not_into_the_lobby() {
        inGame("cw-flag-end").use { p ->
            p.location = Location(2370, 3132, 3)
            click(p, CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation, "Capture")
            assertTrue(inEquipment(p, CastleWars.zamorakFlag), "carries the banner")
            CastleWarsGame.endGame()
            settle(p)
            assertTrue(CastleWars.lobbyBankArea.insideBorder(p.location), "in the lobby, got ${p.location}")
            assertFalse(inEquipment(p, CastleWars.zamorakFlag) || inInventory(p, CastleWars.zamorakFlag), "the banner stays in the arena")
            assertEquals(FlagState.SAFE, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK])
        }
    }

    /** No standard goes into a respawn room, where no enemy can follow to take it back: the energy barrier and the
     *  trapdoor turn its carrier away, and let them through once it is back on its stand. */
    @Test
    fun a_standard_never_goes_through_the_barrier_or_down_the_trapdoor_into_the_respawn_room() {
        inGame("cw-flag-spawn").use { p ->
            p.location = Location(2370, 3132, 3)
            click(p, CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation, "Capture")
            assertTrue(inEquipment(p, CastleWars.zamorakFlag), "carries the banner")
            val room = CastleWarsTeam.SARADOMIN.respawnRoom
            fun find(id: Int, z: Int) = (2410..2433).flatMap { x -> (3070..3092).mapNotNull { y -> getScenery(Location(x, y, z))?.takeIf { it.id == id } } }
                .firstOrNull() ?: fail("no ${id} in Saradomin's castle on plane $z")
            fun beside(s: Scenery) = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).map { (dx, dy) -> s.location.transform(dx, dy, 0) }.first { !room.insideBorder(it) }
            fun goes(s: Scenery, option: String): Boolean {
                p.location = beside(s)
                interact(p, s, option)
                repeat(6) { settle(p) }
                return room.insideBorder(p.location)
            }
            val barrier = find(CastleWars.saradominEnergyBarrier, 1)
            val trapdoor = find(CastleWars.saradominTrapdoor, 2)
            assertFalse(goes(barrier, "Pass"), "through the barrier with the standard: ${p.location}")
            assertFalse(goes(trapdoor, "Climb-down"), "down the trapdoor with the standard: ${p.location}")
            assertTrue(inEquipment(p, CastleWars.zamorakFlag), "still carried")
            CastleWarsGame.dropFlag(p, CastleWarsTeam.ZAMORAK, returnToStand = true)
            assertTrue(goes(barrier, "Pass"), "without it the barrier lets them in: ${p.location}")
            assertTrue(goes(trapdoor, "Climb-down"), "and the trapdoor: ${p.location}")
        }
    }

    /** Leaving a game and stepping through the other god's portal never swaps sides: the game takes them back on the
     *  side that is short of people. */
    @Test
    fun leaving_a_game_for_the_other_gods_portal_puts_you_back_on_the_short_side() {
        TestUtils.getMockPlayer("cw-swap-a").use { a -> TestUtils.getMockPlayer("cw-swap-b").use { b ->
            try {
                CastleWarsGame.gameTicks = 5000
                lobby(a); lobby(b)
                click(a, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                click(b, CastleWars.joinZamorakTeamPortal, Location(2438, 3089, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(a); settle(b)
                assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.teamOf(a))
                click(a, CastleWars.saradominExitPortal, Location(2426, 3081, 1), "Leave")
                assertNull(CastleWarsGame.teamOf(a))
                click(a, CastleWars.joinZamorakTeamPortal, Location(2438, 3089, 0), "Enter")
                settle(a)
                assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.teamOf(a), "back on the side they left, the short one")
                assertEquals(1, CastleWarsGame.playing.getValue(CastleWarsTeam.ZAMORAK).size, "Zamorak never gets two")
            } finally {
                CastleWarsGame.leave(a); CastleWarsGame.leave(b)
            }
        } }
    }

    @Test
    fun a_death_under_way_as_the_game_ends_loses_nothing_and_respawns_in_the_lobby() {
        inGame("cw-last-tick").use { p ->
            p.inventory.add(Item(Items.RUNE_SCIMITAR_1333, 1)); p.inventory.add(Item(Items.LOBSTER_379, 5)); p.inventory.add(Item(Items.COINS_995, 10_000))
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4151, 1)); p.inventory.add(Item(Items.DRAGON_DAGGER_1215, 1))
            core.api.impact(p, p.skills.lifepoints)
            TestUtils.advanceTicks(1, false)
            assertTrue(core.game.node.entity.combat.DeathTask.isDead(p), "dying")
            CastleWarsGame.endGame() // the game's last tick
            TestUtils.advanceTicks(TestUtils.PLAYER_DEATH_TICKS, false)
            assertFalse(core.game.node.entity.combat.DeathTask.isDead(p))
            for ((id, n) in listOf(Items.RUNE_SCIMITAR_1333 to 1, Items.LOBSTER_379 to 5, Items.COINS_995 to 10_000, Items.ABYSSAL_WHIP_4151 to 1, Items.DRAGON_DAGGER_1215 to 1))
                assertEquals(n, p.inventory.getAmount(id), "${ItemDefinition.forId(id).name} kept: nobody loses anything in Castle Wars")
            assertNull(core.game.node.entity.combat.graves.GraveController.activeGraves[p.details.uid], "no grave")
            settle(p)
            assertTrue(CastleWars.lobbyBankArea.insideBorder(p.location), "respawns in the lobby, got ${p.location}")
            assertFalse(p.properties.isSafeZone, "out of the game, deaths are ordinary again")
        }
    }

    @Test
    fun a_rival_gods_gear_through_a_portal_turns_you_into_its_creature_until_the_game() {
        // 2009: Saradomin makes a hare of anyone wearing Zamorak or Guthix gear (Void counts as Guthix), Zamorak an imp
        // of anyone in Saradomin or Guthix gear, Guthix a sheep of anyone in Saradomin or Zamorak gear; plain gear passes
        val cases = listOf(
            Triple(Items.ZAMORAK_PLATEBODY_2653, CastleWars.joinSaradominTeamPortal, CastleWars.rabbit),
            Triple(Items.VOID_KNIGHT_TOP_8839, CastleWars.joinZamorakTeamPortal, CastleWars.imp),
            Triple(Items.VOID_SEAL8_11666, CastleWars.joinSaradominTeamPortal, CastleWars.rabbit),
            Triple(Items.SARADOMIN_STAFF_2415, CastleWars.joinGuthixTeamPortal, CastleWars.sheep),
            Triple(Items.RUNE_PLATEBODY_1127, CastleWars.joinZamorakTeamPortal, -1))
        for ((worn, portal, creature) in cases) {
            CastleWarsGame.reset()
            TestUtils.getMockPlayer("cw-creature-$worn").use { p ->
                lobby(p)
                val slot = ItemDefinition.forId(worn).getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1)
                p.equipment.replace(Item(worn), slot)
                click(p, portal, Location(2438, 3089, 0), "Enter")
                assertNotNull(CastleWarsGame.waitingTeamOf(p), "$worn: in a waiting room, got ${p.location}")
                assertEquals(creature, p.appearance.npcId, "$worn through $portal")
                assertEquals(creature != -1, p.walkingQueue.isRunDisabled, "a creature can't run")
                // the game starts with everyone in their own form
                CastleWarsGame.startGame()
                settle(p)
                assertNotNull(CastleWarsGame.teamOf(p))
                assertEquals(-1, p.appearance.npcId, "$worn: themselves for the game")
                assertFalse(p.walkingQueue.isRunDisabled)
            }
        }
        // and leaving the waiting room through its portal turns the creature back too
        CastleWarsGame.reset()
        TestUtils.getMockPlayer("cw-creature-leaves").use { p ->
            lobby(p)
            p.equipment.replace(Item(Items.ZAMORAK_PLATEBODY_2653), core.game.container.impl.EquipmentContainer.SLOT_CHEST)
            click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
            assertEquals(CastleWars.rabbit, p.appearance.npcId)
            click(p, CastleWars.saradominLeaveLobbyPortal, Location(2380, 9490, 0), "Exit")
            assertNull(CastleWarsGame.waitingTeamOf(p))
            assertEquals(-1, p.appearance.npcId)
        }
    }

    @Test
    fun a_person_reaching_a_waiting_room_mid_game_joins_the_short_side_and_a_game_nobody_plays_ends() {
        TestUtils.getMockPlayer("cw-first").use { first -> TestUtils.getMockPlayer("cw-late").use { late ->
            try {
                // Given a game running with one person on Saradomin
                GameWorld.settings?.minigames_solo = true
                CastleWarsGame.gameTicks = 5000
                lobby(first)
                click(first, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(first)
                assertTrue(CastleWarsGame.running)

                // When a second person steps into Saradomin's waiting room, Then they join the game at once, on Zamorak (the side with fewer people)
                lobby(late)
                click(late, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                settle(late)
                assertEquals(CastleWarsTeam.ZAMORAK, CastleWarsGame.teamOf(late))
                assertNull(CastleWarsGame.waitingTeamOf(late))

                // When both people leave, Then the game ends half a minute later instead of running out its clock
                CastleWarsGame.leave(first); CastleWarsGame.leave(late)
                TestUtils.advanceTicks(CastleWarsGame.ABANDON_SECONDS * core.tools.ticksPerMinute / 60 + 2, false)
                assertFalse(CastleWarsGame.running, "a game with nobody in it ran on")
            } finally {
                GameWorld.settings?.minigames_solo = false
            }
        } }
    }

    @Test
    fun a_side_with_more_people_turns_the_next_person_away_and_guthix_picks_the_short_side() {
        TestUtils.getMockPlayer("cw-bal-a").use { a -> TestUtils.getMockPlayer("cw-bal-b").use { b -> TestUtils.getMockPlayer("cw-bal-c").use { c ->
            try {
                // Given one person waiting for Saradomin before a game
                lobby(a)
                click(a, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                settle(a)
                assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.waitingTeamOf(a))

                // When a second person takes Saradomin's portal, Then they are turned away
                lobby(b)
                click(b, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                settle(b)
                assertNull(CastleWarsGame.waitingTeamOf(b))

                // When a third takes the Guthix portal, Then they go to Zamorak, the side with fewer people
                lobby(c)
                click(c, CastleWars.joinGuthixTeamPortal, Location(2441, 3096, 0), "Enter")
                settle(c)
                assertEquals(CastleWarsTeam.ZAMORAK, CastleWarsGame.waitingTeamOf(c))
            } finally {
                listOf(a, b, c).forEach { CastleWarsGame.leave(it) }
            }
        } } }
    }

    @Test
    fun a_bot_that_dies_carrying_the_standard_drops_it_and_is_not_given_it_back() {
        val bot = core.game.bots.AIPlayer(Location(2442, 3090, 0))
        TestUtils.getMockPlayer("cw-botkiller").use { killer ->
            try {
                // Given a solo game with a bot carrying the Zamorak standard between the castles
                GameWorld.settings?.minigames_solo = true
                click(bot, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(bot)
                assertTrue(CastleWarsGame.running)
                bot.location = Location(2370, 3132, 3)
                click(bot, CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation, "Capture")
                assertTrue(inEquipment(bot, CastleWars.zamorakFlag))
                bot.location = (2390..2410).flatMap { x -> (3095..3110).map { y -> Location(x, y, 0) } }.first { core.game.world.map.RegionManager.isTeleportPermitted(it) }
                // When a player kills it, Then the game's rule stands: the standard is on the ground, not back in its hand,
                // and the bot is in its respawn room with its life back
                bot.impactHandler.manualHit(killer, bot.skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
                TestUtils.advanceTicks(TestUtils.PLAYER_DEATH_TICKS, false)
                settle(bot)
                assertEquals(FlagState.DROPPED, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK])
                assertFalse(inEquipment(bot, CastleWars.zamorakFlag), "the kit came back with the standard")
                assertTrue(CastleWarsTeam.SARADOMIN.respawnRoom.insideBorder(bot.location), "respawn room, got ${bot.location}")
                assertEquals(bot.skills.maximumLifepoints, bot.skills.lifepoints)
            } finally {
                GameWorld.settings?.minigames_solo = false
                CastleWarsGame.leave(bot)
                core.game.bots.AIPlayer.deregister(bot.uid)
            }
        }
    }

    @Test
    fun a_dropped_standard_returns_to_its_stand_when_its_timer_ends() {
        TestUtils.getMockPlayer("cw-drop").use { p ->
            try {
                // Given a solo game with Saradomin carrying the Zamorak standard outside Zamorak's castle
                GameWorld.settings?.minigames_solo = true
                CastleWarsGame.gameTicks = CastleWarsGame.droppedFlagTicks + 20
                lobby(p)
                click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(p)
                assertTrue(CastleWarsGame.running)
                p.location = Location(2370, 3132, 3)
                click(p, CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation, "Capture")
                p.location = (2390..2410).flatMap { x -> (3095..3110).map { y -> Location(x, y, 0) } }.first { core.game.world.map.RegionManager.isTeleportPermitted(it) } // open ground between the castles
                // When they drop it and nobody picks it up
                CastleWarsGame.dropFlag(p, CastleWarsTeam.ZAMORAK)
                assertEquals(FlagState.DROPPED, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK])
                TestUtils.advanceTicks(CastleWarsGame.droppedFlagTicks - 1, false)
                assertEquals(FlagState.DROPPED, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK], "still on the ground before the timer ends")
                // Then when its timer ends it is back on its stand and off the ground
                TestUtils.advanceTicks(1, false)
                assertEquals(FlagState.SAFE, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK])
                assertNull(CastleWarsGame.droppedAt(CastleWarsTeam.ZAMORAK))
                assertEquals(CastleWars.zamorakStand, getScenery(CastleWarsTeam.ZAMORAK.standLocation)?.id)
            } finally {
                GameWorld.settings?.minigames_solo = false
                CastleWarsGame.leave(p)
            }
        }
    }

    /** The hint icon [p] is shown for Castle Wars, or null. */
    private fun hint(p: Player) = p.getAttribute("cw:hint", -1).takeIf { it >= 0 }?.let { p.hintIconManager.getIcon(it) }

    @Test
    fun the_yellow_arrow_points_to_the_opponents_standard_while_it_is_carried_or_dropped() {
        TestUtils.getMockPlayer("cw-hint").use { p ->
            try {
                // Given a solo game for Saradomin, with no arrow while Zamorak's standard is on its stand
                GameWorld.settings?.minigames_solo = true
                CastleWarsGame.gameTicks = 5000
                lobby(p)
                click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(p)
                assertNull(hint(p))
                // When the standard is carried, Then the arrow is over its carrier
                p.location = Location(2370, 3132, 3)
                click(p, CastleWars.zamorakStand, CastleWarsTeam.ZAMORAK.standLocation, "Capture")
                assertEquals(p.index, hint(p)?.index)
                // When it is dropped, Then the arrow points at where it lies
                p.location = (2390..2410).flatMap { x -> (3095..3110).map { y -> Location(x, y, 0) } }.first { core.game.world.map.RegionManager.isTeleportPermitted(it) }
                CastleWarsGame.dropFlag(p, CastleWarsTeam.ZAMORAK)
                assertEquals(CastleWarsGame.droppedAt(CastleWarsTeam.ZAMORAK), hint(p)?.location)
                // When its timer sends it back to its stand, Then the arrow is gone
                TestUtils.advanceTicks(CastleWarsGame.droppedFlagTicks, false)
                assertEquals(FlagState.SAFE, CastleWarsGame.flagState[CastleWarsTeam.ZAMORAK])
                assertNull(hint(p))
            } finally {
                GameWorld.settings?.minigames_solo = false
                CastleWarsGame.leave(p)
            }
        }
    }

    @Test
    fun a_player_back_within_two_minutes_of_logging_out_plays_on_and_later_waits_in_their_sides_room() {
        TestUtils.getMockPlayer("cw-relog").use { p ->
            try {
                // Given a solo game with one player on Saradomin
                GameWorld.settings?.minigames_solo = true
                CastleWarsGame.gameTicks = 5000
                lobby(p)
                click(p, CastleWars.joinSaradominTeamPortal, Location(2438, 3096, 0), "Enter")
                TestUtils.advanceTicks(CastleWarsGame.waitTicks + 1, false)
                settle(p)
                p.inventory.add(Item(CastleWars.cwBandages, 5))
                val stood = p.location
                // When they log out and are back a few ticks later, Then they are on their side where they stood, bandages and all
                CastleWarsClock().logout(p)
                assertNull(CastleWarsGame.teamOf(p))
                TestUtils.advanceTicks(5, false)
                CastleWarsClock().login(p)
                assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.teamOf(p))
                assertEquals(stood, p.location)
                assertEquals(5, p.inventory.getAmount(CastleWars.cwBandages))
                // When they stay logged out longer than two minutes, Then they come back in Saradomin's waiting room without the arena's items
                CastleWarsClock().logout(p)
                TestUtils.advanceTicks(CastleWarsGame.logoutGraceTicks + 1, false)
                CastleWarsClock().login(p)
                assertNull(CastleWarsGame.teamOf(p))
                assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.waitingTeamOf(p))
                assertTrue(CastleWarsTeam.SARADOMIN.waitingRoom.insideBorder(p.location), "waiting room, got ${p.location}")
                assertEquals(0, p.inventory.getAmount(CastleWars.cwBandages))
            } finally {
                GameWorld.settings?.minigames_solo = false
                CastleWarsGame.leave(p)
            }
        }
    }

    @Test
    fun the_catapult_panels_buttons_and_digits_are_the_caches_components() {
        fun def(c: Int) = core.cache.def.impl.IfaceDefinition.forId(54, c)
        fun op(c: Int) = def(c).ops?.firstOrNull { !it.isNullOrEmpty() }
        assertEquals("Fire", op(CastleWarsCatapult.FIRE))
        assertEquals("Close", op(CastleWarsCatapult.CLOSE))
        assertEquals(listOf("Up", "Down", "Right", "Left"), listOf(CastleWarsCatapult.UP, CastleWarsCatapult.DOWN, CastleWarsCatapult.RIGHT, CastleWarsCatapult.LEFT).map { op(it) })
        // the X digits share a layer with Left and Right, the Y digits with Up and Down
        CastleWarsCatapult.X_DIGITS.forEach { assertEquals(def(CastleWarsCatapult.LEFT).overlayer, def(it).overlayer, "X digit $it") }
        CastleWarsCatapult.Y_DIGITS.forEach { assertEquals(def(CastleWarsCatapult.UP).overlayer, def(it).overlayer, "Y digit $it") }
        assertNotEquals(def(CastleWarsCatapult.LEFT).overlayer, def(CastleWarsCatapult.UP).overlayer)
    }
}
