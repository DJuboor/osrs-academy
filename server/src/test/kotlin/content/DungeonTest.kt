package content

import MockPlayer
import MockSession
import TestUtils
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Dungeoneering
import content.minigame.dungeoneering.FloorEnd
import content.minigame.dungeoneering.Floors
import content.minigame.dungeoneering.Puzzle
import content.minigame.dungeoneering.DungeonFixture
import content.minigame.dungeoneering.EndScreen
import content.minigame.dungeoneering.FloorResult
import content.minigame.dungeoneering.Monsters
import content.minigame.dungeoneering.Theme
import content.minigame.dungeoneering.Side
import content.minigame.dungeoneering.Smuggler
import content.minigame.dungeoneering.Supplies
import content.minigame.dungeoneering.ResourceListeners
import content.minigame.dungeoneering.GatherTool
import core.api.getScenery
import core.api.getStatLevel
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.shops.Shop
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** A solo floor of Daemonheim from the way in to the way out: entry, the kit, the Smuggler, doors and keys, the boss's ladder. */
class DungeonTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private val ring = Dg.obj(Dungeon.RING_OF_KINSHIP)

    private fun withFloor(tag: String, s: DungeonSettings = DungeonSettings(1, 1, DungeonSize.SMALL, 1), body: (Player, Dungeon) -> Unit) {
        val p = TestUtils.getMockPlayer("dg-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(ring))
            val d = Dungeoneering.start(listOf(p), s)!!
            TestUtils.advanceTicks(2, false)
            body(p, d)
        } finally {
            Dungeon.of(p)?.leave(p, false)
            p.close()
        }
    }

    /** A room's monsters are of the level it asks: no frost dragon (84 at its weakest) on a low party's first floor, and
     *  one where the floor is deep enough. */
    @Test fun aFloorsMonstersAreAsWeakAsItAsks() {
        val rnd = kotlin.random.Random(7)
        fun met(theme: Theme, floor: Int, complexity: Int, best: Int, size: Int) = Monsters.level(best, DungeonSettings(floor, complexity, DungeonSize.SMALL, size)).let { level ->
            level to (0 until 3000).flatMap { Monsters.room(theme, level, true, rnd) }.map { core.cache.def.impl.NPCDefinition.forId(it) } }
        for ((theme, floor) in listOf(Theme.FROZEN to 1, Theme.ABANDONED to 12, Theme.FURNISHED to 18, Theme.OCCULT to 36, Theme.WARPED to 48)) {
            val (level, all) = met(theme, floor, 1, 39, 1)
            println("$theme floor $floor: level $level, met ${all.map { it.name.trim() to it.combatLevel }.distinct().sortedBy { it.second }}")
            assertTrue(all.all { it.combatLevel <= level * 2.25 }, "$theme floor $floor, level $level: ${all.maxByOrNull { it.combatLevel }!!.let { it.name + " " + it.combatLevel }}")
        }
        assertTrue(met(Theme.FROZEN, 11, 6, 138, 5).let { (l, all) -> l * 1.5 < 84 || all.any { it.name.trim() == "Frost dragon" } })
        assertTrue((0 until 3000).flatMap { Monsters.room(Theme.FROZEN, 60, true, rnd) }.any { core.cache.def.impl.NPCDefinition.forId(it).name.trim() == "Frost dragon" })
    }

    @Test fun only_the_ring_goes_in() {
        val p = TestUtils.getMockPlayer("dg-bank")
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(ring)); p.inventory.add(Item(995, 10))
            assertNull(Dungeoneering.start(listOf(p)))
            assertNull(Dungeon.of(p))
        } finally { p.close() }
    }

    @Test fun a_floor_starts_in_its_start_room_with_a_kit() = withFloor("start") { p, d ->
        assertSame(d, Dungeon.of(p))
        assertEquals(d.layout.start, d.map.roomAt(p.location))
        assertTrue(d.layout.start in d.map.opened)
        // a melee player's kit: armour and a weapon worn, food in the pack
        assertNotNull(p.equipment[3]); assertNotNull(p.equipment[4])
        assertTrue(p.inventory.toArray().any { it?.name == "Heim crab" })
    }

    /**
     * Every theme's altar answers its Recharge, Pray-at and Quick-Recharge (not "Nothing interesting happens."), and
     * gives Prayer back from the floor's store: Prayer level times 1, 2 or 3 by size, shared by every altar on the floor.
     */
    @Test fun an_altar_recharges_prayer_from_the_floors_store() = withFloor("altar", DungeonSettings(1, 1, DungeonSize.MEDIUM, 1)) { p, _ ->
        val altars = Dg.locs(content.minigame.dungeoneering.DungeonAltars.ALTARS)
        assertEquals(10, altars.size)
        assertTrue(53130 in altars && 53131 in altars, "Warped's two, both seen on floor 56") // 634's 55992 and 55993
        for (id in altars) for (o in listOf("recharge", "pray-at", "quick-recharge"))
            assertNotNull(core.game.interaction.InteractionListeners.get(id, core.game.interaction.IntType.SCENERY.ordinal, o), "$id $o")
        p.skills.setStaticLevel(Skills.PRAYER, 10); p.skills.setLevel(Skills.PRAYER, 10)
        repeat(2) {
            p.skills.setPrayerPoints(0.0)
            content.minigame.dungeoneering.DungeonAltars.pray(p, quick = it == 1)
            assertEquals(10.0, p.skills.prayerPoints, "the store holds 20: two full recharges")
        }
        p.skills.setPrayerPoints(0.0)
        content.minigame.dungeoneering.DungeonAltars.pray(p, quick = false)
        assertEquals(0.0, p.skills.prayerPoints, "spent")
    }

    /** 19 July 2010: bones on an altar give four times burying's XP, one after another; every theme's altars take them. */
    @Test fun bones_offered_at_an_altar_give_four_times_the_xp() = withFloor("bones") { p, _ ->
        val altars = content.minigame.dungeoneering.DungeonAltars
        for ((bones, xp) in altars.BONES.zip(listOf(18.0, 21.2, 60.0, 288.0))) {
            for (id in Dg.locs(altars.ALTARS)) assertNotNull(core.game.interaction.InteractionListeners.get(bones.itemId, id, core.game.interaction.IntType.SCENERY.ordinal), "$bones on $id")
            p.inventory.clear(); p.inventory.add(core.game.node.item.Item(bones.itemId, 2))
            val before = p.skills.getExperience(Skills.PRAYER)
            altars.offer(p, bones.itemId)
            TestUtils.advanceTicks(3, false)
            assertEquals(xp, p.skills.getExperience(Skills.PRAYER) - before, 0.05, "$bones, one")
            TestUtils.advanceTicks(8, false)
            assertEquals(2 * xp, p.skills.getExperience(Skills.PRAYER) - before, 0.05, "$bones, both")
            assertEquals(0, p.inventory.getAmount(bones.itemId))
        }
    }

    @Test fun home_teleport_goes_to_the_start_room() = withFloor("home") { p, d ->
        val room = d.layout.rooms.first { it != d.layout.start }
        d.open(room)
        p.properties.teleportLocation = d.map.tile(room, 7, 7); TestUtils.advanceTicks(1, false)
        content.skill.magic.homeTeleport(p, core.game.world.map.Location(3222, 3218, 0))
        TestUtils.advanceTicks(20, false)
        assertSame(d, Dungeon.of(p), "still on the floor")
        assertEquals(d.home, p.location)
    }

    /** 2010: a death on a floor wakes you in its start room with everything, costs XP off the floor's reward, and shows no tips. */
    @Test fun a_death_wakes_in_the_start_room_keeping_everything() = withFloor("death") { p, d ->
        val room = d.layout.rooms.first { it != d.layout.start }
        d.open(room)
        p.properties.teleportLocation = d.map.tile(room, 7, 7); TestUtils.advanceTicks(1, false)
        val worn = p.equipment.toArray().filterNotNull().map { it.id to it.amount }
        val held = p.inventory.toArray().filterNotNull().map { it.id to it.amount }
        p.properties.teleportLocation = p.properties.spawnLocation // as DeathTask leaves it
        p.finalizeDeath(p)
        TestUtils.advanceTicks(1, false)
        assertEquals(d.home, p.location)
        assertSame(d, Dungeon.of(p))
        assertEquals(worn, p.equipment.toArray().filterNotNull().map { it.id to it.amount })
        assertEquals(held, p.inventory.toArray().filterNotNull().map { it.id to it.amount })
        assertEquals(1, d.deaths[p.name])
        assertNotEquals(153, p.interfaceManager.opened?.id, "no death tips window")
    }

    /** The Smuggler's stock is unlimited: all 100 of his rune essence bought, he still has 100 to sell. */
    @Test fun the_smugglers_stock_never_falls() = withFloor("smuggler") { p, _ ->
        val shop = Smuggler.tab(Smuggler.shops(5), Dg.obj(17776))!!
        val slot = shop.getStockSlot(Dg.obj(17776))
        core.api.setAttribute(p, "shop-cont", shop.getContainer(p))
        p.inventory.add(Item(Smuggler.COINS, 1_000_000))
        val had = p.inventory.getAmount(Dg.obj(17776))
        repeat(2) {
            assertTrue(shop.buy(p, slot, 100) is core.game.shops.Shop.TransactionStatus.Success)
            assertEquals(100, shop.getContainer(p)[slot].amount)
        }
        assertEquals(had + 200, p.inventory.getAmount(Dg.obj(17776)))
    }

    /** 2013: what a party member drops on a floor the whole party sees, the one who dropped it too, and picks up at once, and it stays. */
    @Test fun a_party_members_drop_is_the_partys_at_once() {
        val a = TestUtils.getMockPlayer("dg-dropa"); val b = TestUtils.getMockPlayer("dg-dropb")
        try {
            for (p in listOf(a, b)) { p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(ring)) }
            val d = Dungeoneering.start(listOf(a, b), DungeonSettings(1, 1, DungeonSize.SMALL, 2))!!
            TestUtils.advanceTicks(2, false)
            val coins = Item(Smuggler.COINS, 83).also { a.inventory.add(it) }
            val at = a.location
            core.api.setAttribute(a, "interact:option", "drop")
            listOf(a, b).forEach { it.renders = true }
            TestUtils.advanceTicks(2, false)
            listOf(a, b).forEach { (it.session as MockSession).clear() }
            core.game.global.action.DropListener.drop(a, a.inventory[a.inventory.getSlot(coins)])
            TestUtils.advanceTicks(2, false)
            // the bytes that draw it (ConstructGroundItem: 33, then the id, low byte first)
            val bytes = listOf(33, coins.id and 0xff, coins.id shr 8).map { it.toByte() }
            fun drawn(p: MockPlayer) = (p.session as MockSession).receivedPackets.sumOf { it.payload.toList().windowed(3).count { w -> w == bytes } }
            assertEquals(listOf(1, 1), listOf(a, b).map { drawn(it) }, "the one who dropped it and the other member have it drawn, once")
            val g = core.game.node.item.GroundItemManager.get(coins.id, at, b)
            assertNotNull(g, "the other member sees the drop")
            TestUtils.advanceTicks(300, false)
            assertTrue(g!!.isActive, "it lies there as the floor's own items do")
            core.game.global.action.PickupHandler.take(b, g)
            assertEquals(83, b.inventory.getAmount(coins.id), "and picks it up")
            assertSame(d, Dungeon.of(b))
        } finally { listOf(a, b).forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
    }

    @Test fun a_door_shows_the_room_then_lets_you_through()= withFloor("door") { p, d ->
        // the first room with a plain door to a room of its own, shown and its child not
        val (room, side) = d.layout.rooms.firstNotNullOfOrNull { plainDoorFrom(d, it) } ?: return@withFloor fail("no plain door on the floor")
        d.open(room)
        assertFalse(d.layout.neighbour(room, side) in d.map.opened)
        p.properties.teleportLocation = d.map.tile(room, 7, 7); TestUtils.advanceTicks(1, false)
        val beyond = d.layout.neighbour(room, side)
        val door = getScenery(d.doorAt(room, side))!!
        d.use(p, room, side, door)
        assertTrue(beyond in d.map.opened)
        assertEquals(room, d.map.roomAt(p.location))
        d.use(p, room, side, door)
        TestUtils.advanceTicks(1, false)
        assertEquals(beyond, d.map.roomAt(p.location))
    }

    @Test fun a_key_door_needs_its_key() {
        // a floor with a key door off the start room or a room past it: seeds are tried until one has it
        for (seed in 1L..40L) {
            val p = TestUtils.getMockPlayer("dg-key-$seed")
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(ring))
                val d = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
                TestUtils.advanceTicks(2, false)
                val child = d.layout.rooms.firstOrNull { d.layout.parent[it] == d.layout.start && d.layout.doors[it] is Door.Key } ?: continue
                val key = d.layout.doors[child] as Door.Key
                val side = Side.values().first { d.layout.neighbour(d.layout.start, it) == child }
                val door = getScenery(d.doorAt(d.layout.start, side))!!
                assertNotEquals(Dg.loc(Dungeon.PLAIN_DOOR), door.id)
                d.use(p, d.layout.start, side, door)
                assertFalse(child in d.map.opened)
                d.keys += key.obj // the party's (Dungeon.keys)
                d.use(p, d.layout.start, side, door)
                assertTrue(child in d.map.opened)
                assertFalse(key.obj in d.keys, "used up")
                d.leave(p, false)
                return
            } finally { p.close() }
        }
        fail<Unit>("no seed in 40 put a key door by the start room")
    }

    @Test fun the_boss_ladder_rises_in_the_wall_and_tiered_items_examine_with_their_tier() = withFloor("ladderwall") { _, d ->
        d.layout.rooms.forEach { d.open(it) }
        d.bossKilled()
        val base = d.map.roomBase(d.layout.boss)
        val ladder = (0..15).flatMap { x -> (0..15).map { y -> base.transform(x, y, 0) } }
            .mapNotNull { RegionManager.getObject(it.x, it.y, it.z, d.loc(Dungeon.LADDER)) }.single()
        val (x, y) = ladder.location.x - base.x to ladder.location.y - base.y
        assertTrue(x == 0 || x == 15 || y == 0 || y == 15, "the ladder stands in the room's wall row, not a tile before it: $x, $y")
        assertEquals(5, Supplies.tier(Supplies.byName.getValue("Fractite platebody")))
        assertEquals(8, Supplies.tier(Supplies.byName.getValue("Salve eel")), "the fish, not Salve cloth's tier")
        assertEquals(8, Supplies.tier(Supplies.byName.getValue("Ectoshoes")), "the eighth cloth, one word")
        assertTrue(Supplies.examine(Supplies.byName.getValue("Novite pickaxe"))!!.endsWith(" (Tier 1)"))
        assertNull(Supplies.examine(Supplies.byName.getValue("Tinderbox")))
        assertNull(Supplies.examine(4151))
    }

    /** On every theme's floors the ladder stands in the boss room's Strange wall, turned as the wall is. */
    @Test fun the_boss_ladder_stands_in_the_strange_wall_on_every_theme() {
        var walls = 0
        for (floor in listOf(1, 9, 12, 18, 29, 36, 37, 47, 48, 60)) for (seed in 1L..4L) {
            val p = TestUtils.getMockPlayer("dg-strange-$floor-$seed")
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(ring))
                val d = Dungeon(DungeonSettings(floor, 1, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
                TestUtils.advanceTicks(2, false)
                d.open(d.layout.boss)
                val base = d.map.roomBase(d.layout.boss)
                val tiles = (0..15).flatMap { x -> (0..15).map { y -> base.transform(x, y, 0) } }
                fun wall(l: core.game.world.map.Location) = RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY)
                    .firstOrNull { it != null && it.isRenderable && it.location == l && it.name == "Strange wall" }
                fun strange(l: core.game.world.map.Location) = wall(l) != null
                if (tiles.none { strange(it) }) continue
                walls++
                d.bossKilled()
                val ladder = tiles.mapNotNull { RegionManager.getObject(it.x, it.y, it.z, d.loc(Dungeon.LADDER)) }.single()
                assertTrue(strange(ladder.location), "floor $floor seed $seed (${d.theme}): the ladder at ${ladder.location.x - base.x}, " +
                    "${ladder.location.y - base.y}; the Strange wall at ${tiles.filter { strange(it) }.map { (it.x - base.x) to (it.y - base.y) }}")
                assertEquals(wall(ladder.location)!!.rotation, ladder.rotation, "floor $floor seed $seed (${d.theme}): the ladder has its back to the room")
            } finally { Dungeon.of(p)?.leave(p, false); p.close() }
        }
        assertTrue(walls > 10, "only $walls boss rooms had a Strange wall")
    }

    @Test fun a_monster_fights_only_its_own_room_and_a_restart_gives_the_spellbook_back() = withFloor("rooms") { p, d ->
        d.layout.rooms.forEach { d.open(it) }
        val room = d.layout.rooms.first { it != d.layout.start && it != d.layout.boss }
        val m = content.minigame.dungeoneering.DungeonMonster(content.minigame.dungeoneering.Monsters.pick("Giant rat", 5)!!, d.map.tile(room, 7, 7), d, room)
        m.init()
        assertFalse(m.isAttackable(p, core.game.node.entity.combat.CombatStyle.MELEE, false), "not from the start room")
        assertFalse(m.canSelectTarget(p))
        assertFalse(m.aggressiveHandler.behavior.canSelectTarget(m, p), "nor does its aggression pick a player beyond a door")
        p.properties.teleportLocation = d.map.tile(room, 8, 8); TestUtils.advanceTicks(1, false)
        assertTrue(m.canSelectTarget(p), "in its room it does")
        assertTrue(m.aggressiveHandler.behavior.canSelectTarget(m, p))
        m.clear()
        // a world restart mid-floor left the floor's book open outside
        assertEquals(core.game.node.entity.player.link.SpellBookManager.SpellBook.DUNGEONEERING.interfaceId, p.spellBookManager.spellBook)
        p.removeAttribute("dg:dungeon")
        Dungeon.Restart().login(p)
        assertNotEquals(core.game.node.entity.player.link.SpellBookManager.SpellBook.DUNGEONEERING.interfaceId, p.spellBookManager.spellBook)
        assertFalse(core.tools.StringUtils.isPlusN("Hailstorm dagger"), "a hailstorm dagger, not an")
        assertTrue(core.tools.StringUtils.isPlusN("hour") && core.tools.StringUtils.isPlusN("Iron bar"))
    }

    @Test fun the_boss_ladder_ends_the_floor_with_xp_tokens_and_progress() = withFloor("end") { p, d ->
        val before = p.skills.getExperience(Skills.DUNGEONEERING)
        val timed = platform.scaling.Telemetry.skillMs(p, Skills.DUNGEONEERING)
        d.startedAt = core.game.world.GameWorld.ticks - 1000 // a floor of 1,000 ticks
        d.layout.rooms.forEach { d.open(it) }
        d.bossKilled()
        d.ladder(p, d.map.tile(d.layout.boss, 7, 7))
        FloorEnd.choose(p, FloorEnd.LEAVE) // the end screen's Leave (DungeonPartyTest has the screen)
        TestUtils.advanceTicks(2, false)
        assertNull(Dungeon.of(p))
        assertEquals(Dungeon.OUTSIDE, p.location)
        assertTrue(p.skills.getExperience(Skills.DUNGEONEERING) > before)
        assertTrue(platform.scaling.Telemetry.skillMs(p, Skills.DUNGEONEERING) - timed >= 1000L * core.ServerConstants.TICK_MS,
            "the floor's whole time is Dungeoneering's, not the seconds since the last combat XP")
        assertTrue(Dungeoneering.tokens(p) > 0)
        assertTrue(Dungeoneering.progress(p).isDone(1))
        // everything but the ring stays behind
        assertTrue((p.inventory.toArray() + p.equipment.toArray()).filterNotNull().all { it.id == ring })
        assertTrue(getStatLevel(p, Skills.DUNGEONEERING) >= 1)
    }

    @Test fun leaving_a_floor_restores_hitpoints_and_prayer() = withFloor("restore") { p, d ->
        p.skills.lifepoints = 1
        p.skills.decrementPrayerPoints(p.skills.prayerPoints)
        d.leave(p, false)
        assertEquals(p.skills.maximumLifepoints, p.skills.lifepoints)
        assertEquals(p.skills.getStaticLevel(Skills.PRAYER).toDouble(), p.skills.prayerPoints)
    }

    @Test fun the_smuggler_sells_nothing_at_complexity_one()= withFloor("smuggler-c1") { _, d ->
        assertTrue(d.smuggler.isEmpty())
        assertTrue(RegionManager.getLocalNPCs(d.home, 3).any { it.id == Dg.npc(Smuggler.NPC_ID) })
    }

    @Test fun the_smuggler_trades_in_rusty_coins() {
        // complexity 2, which a new player can't choose: the floor is made directly
        val p = TestUtils.getMockPlayer("dg-smuggler")
        try {
            val d = Dungeon(DungeonSettings(1, 2, DungeonSize.SMALL, 1), listOf(p), 1L).also { it.start() }
            TestUtils.advanceTicks(2, false)
            smugglerTrades(p, d)
            d.leave(p, false)
        } finally { p.close() }
    }

    private fun smugglerTrades(p: Player, d: Dungeon) {
        // complexity 2: 601's two goods and five tools, under his window's tabs: the branches, the essence, the tools
        assertEquals(Smuggler.stock(2).toSet(), d.smuggler.flatMap { s -> s.stock.map { it.itemId } }.toSet())
        assertEquals(listOf(1, 1, 5), d.smuggler.map { it.stock.size })
        p.inventory.clear()
        p.inventory.add(Item(Smuggler.COINS, 1000))
        Smuggler.trade(p, d)
        val tools = d.smuggler[2].also { it.switchTo(p) }
        // a novite hatchet: 601's value 350 x 125%
        val hatchet = Dg.obj(16361)
        assertTrue(tools.buy(p, tools.stock.indexOfFirst { it.itemId == hatchet }, 1) is Shop.TransactionStatus.Success)
        assertTrue(p.inventory.contains(hatchet, 1))
        assertEquals(1000 - 437, p.inventory.getAmount(Smuggler.COINS))
        // he buys what can't be traded, a cooked heim crab, for the wiki's 72, whichever tab is open; never a key
        val crab = Dg.obj(18159)
        val key = Dg.obj(18202)
        p.inventory.add(Item(key))
        for ((i, tab) in d.smuggler.withIndex()) {
            tab.switchTo(p)
            p.inventory.add(Item(crab))
            assertTrue(tab.sell(p, p.inventory.getSlot(Item(crab)), 1) is Shop.TransactionStatus.Success)
            assertEquals(1000 - 437 + 72 * (i + 1), p.inventory.getAmount(Smuggler.COINS))
            assertTrue(tab.sell(p, p.inventory.getSlot(Item(key)), 1) is Shop.TransactionStatus.Failure)
        }
    }

    @Test fun the_smuggler_buys_with_his_grid_full() { // "The shop is too full to buy any more items."
        val p = TestUtils.getMockPlayer("dg-smuggler-full")
        try {
            val d = Dungeon(DungeonSettings(1, 5, DungeonSize.SMALL, 1), listOf(p), 1L).also { it.start() }
            TestUtils.advanceTicks(2, false)
            val shop = d.smuggler.first() // complexity 5's resources: 40, a full grid
            p.setAttribute("shop-cont", shop.getContainer(p))
            assertEquals(0, shop.getContainer(p).freeSlots(), "complexity 5's resources fill the grid")
            val helm = Dg.obj(16709) // a promethium full helm: nothing he stocks
            assertEquals(-1, shop.getStockSlot(helm))
            p.inventory.clear()
            p.inventory.add(Item(helm))
            assertTrue(shop.sell(p, p.inventory.getSlot(Item(helm)), 1) is Shop.TransactionStatus.Success)
            assertEquals(Smuggler.pays(helm), p.inventory.getAmount(Smuggler.COINS))
            assertFalse(p.inventory.contains(helm, 1))
            d.leave(p, false)
        } finally { p.close() }
    }

    /** A floor its last member has left gives back its map: its region copies, monsters and ground items go. */
    @Test fun a_left_floor_gives_back_its_regions_monsters_and_items() {
        var d: Dungeon? = null
        fun onFloor(l: core.game.world.map.Location) = d!!.map.regions.any { it.id == l.regionId }
        withFloor("release") { _, floor ->
            d = floor; floor.layout.rooms.forEach { floor.open(it) }
            assertTrue(core.game.world.repository.Repository.npcs.count { onFloor(it.location) } > 0, "monsters on the floor")
            assertTrue(core.game.node.item.GroundItemManager.getItems().count { onFloor(it.location) } > 0, "keys on the floor")
        }
        val floor = d!!
        // withFloor's leave: the party is out; a tick to step off, a few for the release
        TestUtils.advanceTicks(5, false)
        assertTrue(floor.map.regions.none { RegionManager.regionCache[it.id] === it }, "the copies are freed")
        assertEquals(0, core.game.world.repository.Repository.npcs.count { onFloor(it.location) }, "no monster left on the floor")
        assertEquals(0, core.game.node.item.GroundItemManager.getItems().count { onFloor(it.location) }, "no item left on the floor")
    }

    @Test fun a_floor_with_a_member_inside_keeps_its_map() = withFloor("keep") { _, d ->
        d.layout.rooms.forEach { d.open(it) }
        TestUtils.advanceTicks(5, false)
        assertTrue(d.map.regions.all { RegionManager.regionCache[it.id] === it })
        assertTrue(core.game.world.repository.Repository.npcs.any { it.location.regionId in d.map.regions.map { r -> r.id } })
    }

    @Test fun the_fixture_stages_a_floor_with_the_boss_asked_and_every_room_open() {
        val p = TestUtils.getMockPlayer("dg-fixture")
        try {
            for (boss in Floors.bosses(60)) {
                DungeonFixture.stage(p, 60, boss.name.lowercase(), "small", 6, true)
                TestUtils.advanceTicks(2, false)
                val d = Dungeon.of(p)!!
                assertEquals(boss, d.boss)
                assertEquals(d.layout.rooms.toSet(), d.map.opened, "every room built")
                assertEquals(d.layout.rooms.toSet(), d.unlocked, "every door unlocked")
                assertTrue(d.puzzles.values.all { it.solved }, "every puzzle solved")
                assertEquals(d.layout.start, d.map.roomAt(p.location), "in the start room")
            }
            val first = Dungeon.of(p)
            DungeonFixture.stage(p, 12, null, null, null, false)
            assertNull(first!!.players.firstOrNull(), "the floor before left")
            assertEquals(setOf(Dungeon.of(p)!!.layout.start), Dungeon.of(p)!!.map.opened, "shut: only the start room")
            val said = DungeonFixture.stage(p, 60, null, "large", 6, true, solve = false)
            val u = Dungeon.of(p)!!
            assertEquals(u.layout.rooms.toSet(), u.map.opened, "unsolved: every room built")
            assertTrue(u.puzzles.isNotEmpty() && u.puzzles.values.none { it.solved }, "unsolved: no puzzle solved")
            assertTrue(u.puzzles.keys.all { r -> Puzzle.of(u.plan.getValue(r).template)!!.name.lowercase() in said }, "the puzzles named: $said")
            // said in lines a chat message holds (a large floor's list ran past it and was cut)
            val lines = DungeonFixture.lines(said)
            assertTrue(lines.size > 1 && lines.all { it.length <= DungeonFixture.LINE }, "${lines.map { it.length }}")
            assertEquals(said, lines.joinToString(", "))
            assertThrows(IllegalArgumentException::class.java) { DungeonFixture.stage(p, 60, "stomp", null, null, true) }
        } finally {
            Dungeon.of(p)?.leave(p, false)
            p.close()
        }
    }

    @Test fun the_end_screen_sends_what_its_scripts_show() = withFloor("endscreen") { p, d ->
        val s = p.details.session as MockSession
        core.net.packet.PacketWriteQueue.flush()
        s.receivedPackets.clear()
        val x = Floors.breakdown(FloorResult(10, 12, false, DungeonSize.SMALL, 6, 1, 3, 1.0, 1.0, 1.0, 0, true))
        EndScreen.open(p, d, x)
        core.net.packet.PacketWriteQueue.flush()
        val sent = s.receivedPackets.filter { it.opcode == 65 || it.opcode == 69 }.associate { pk -> // varcs, by a byte or an int
            val b = pk.payload.map { it.toInt() and 0xff }
            if (pk.opcode == 65) (((b[3] - 128) and 0xff) or (b[4] shl 8)) to (-b[2] and 0xff)
            else ((b[6] shl 8) or ((b[7] - 128) and 0xff)) to java.nio.ByteBuffer.wrap(pk.payload, 2, 4).int
        }
        for ((varc, value) in EndScreen.values(x)) assertEquals(value, sent[varc], "varc $varc")
        assertEquals(-1520, sent[EndScreen.Varc.DIFFICULTY], "a loss keeps its sign")
        assertEquals(listOf(1, 0, 0, 0, 0), (0 until 5).map { sent[EndScreen.Varc.MEMBERS + it] })
        assertTrue(p.interfaceManager.hasMainComponent(EndScreen.IFACE))
    }

    @Test fun a_restart_mid_floor_wakes_you_outside_without_the_floors_items() = withFloor("restart") { p, d ->
        d.layout.rooms.forEach { d.open(it) }
        assertTrue(p.inventory.toArray().any { it != null && it.id != ring }, "the floor's supplies are carried")
        // the world's shutdown saves the player as he stands, inside, before any logout runs
        (p as MockPlayer).relog()
        Dungeon.Restart().login(p)
        TestUtils.advanceTicks(2, false)
        assertEquals(Dungeon.OUTSIDE, p.location, "back at the entrance, not in the floor's empty copy")
        assertEquals(listOf(ring), p.inventory.toArray().filterNotNull().map { it.id }, "only the ring kept")
        assertNull(Dungeon.canEnter(p), "and he may go in again")
    }

    @Test fun a_login_outside_with_a_floors_items_loses_them() {
        // saved on a floor before the restart flag existed, woken in Lumbridge in its promethium
        val p = TestUtils.getMockPlayer("dg-old-save")
        try {
            p.inventory.clear(); p.equipment.clear()
            p.inventory.add(Item(ring)); p.inventory.add(Item(995, 10)); p.inventory.add(Item(Dg.obj(18159)))
            p.equipment.replace(Item(Dg.obj(16709)), 0)
            Dungeon.Restart().login(p)
            assertEquals(listOf(ring, 995), p.inventory.toArray().filterNotNull().map { it.id }, "the heim crab goes, the ring and coins stay")
            assertNull(p.equipment[0], "the promethium full helm goes")
        } finally { p.close() }
    }

    /** A player of 99 in every skill, with a toolbelt (tier 1) holding [belt]. */
    private fun belted(tag: String, vararg belt: Int, body: (Player) -> Unit) {
        val p = TestUtils.getMockPlayer("dg-$tag")
        try {
            for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            p.setAttribute("slayer-manager", content.skill.slayer.SlayerManager(p))
            content.skill.slayer.GearTiers.setTier(p, content.skill.slayer.Gear.TOOLBELT, 1)
            content.skill.slayer.SlayerRewards.of(p).tools.addAll(belt.toList())
            p.inventory.clear(); p.equipment.clear()
            body(p)
        } finally { p.close() }
    }

    /** The kit is the wiki's (Complexity page, 2010-04 and 2011-08): armour and weapons at complexities 1-2, armour at 3, none
     *  from 4, the type by the player's levels and none of it above the first tier; food by difficulty at every one. */
    @Test fun the_kit_gives_armour_and_weapons_only_where_the_complexity_provides_them() = belted("kit") { p ->
        fun kit(c: Int) = Supplies.kit(p, DungeonSettings(1, c, DungeonSize.SMALL, 1)).map { it.first }
        assertTrue(listOf("Novite full helm", "Novite platebody", "Novite platelegs", "Novite kiteshield", "Novite warhammer").all { it in kit(1) }, "${kit(1)}")
        assertTrue("Novite warhammer" in kit(2))
        assertTrue("Novite platebody" in kit(3) && "Novite warhammer" !in kit(3), "${kit(3)}")
        for (c in 4..6) assertTrue(kit(c).none { it.startsWith("Novite") && !it.endsWith("hatchet") && !it.endsWith("pickaxe") }, "${kit(c)}")
        assertTrue(kit(6).none { Supplies.METALS.drop(1).any { m -> it.startsWith(m) } }, "${kit(6)}")
        assertTrue("Heim crab" in kit(6))
    }

    /** A floor's kit carries every tool its complexity needs, whatever the player's belt holds: no belt works on a floor. */
    @Test fun the_kit_carries_the_tools_the_belt_holds_too() = belted("kitbelt", org.rs09.consts.Items.HAMMER_2347, org.rs09.consts.Items.TINDERBOX_590,
        org.rs09.consts.Items.BRONZE_AXE_1351) { p ->
        val kit = Supplies.kit(p, DungeonSettings(1, 3, DungeonSize.SMALL, 1)).map { it.first }
        assertTrue(listOf("Hammer", "Tinderbox", "Novite hatchet", "Novite pickaxe").all { it in kit }, "$kit")
    }

    private fun plainDoorFrom(d: Dungeon, room: Int): Pair<Int, Side>? = Side.values().firstOrNull { s ->
        val n = d.layout.neighbour(room, s)
        n >= 0 && n != d.layout.start && n in d.layout.rooms && d.layout.parent[n] == room && d.layout.doors[n] == Door.Open
    }?.let { room to it }
}
