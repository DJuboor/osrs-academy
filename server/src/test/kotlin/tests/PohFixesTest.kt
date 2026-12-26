package tests

import MockPlayer
import MockSession
import TestUtils
import com.moandjiezana.toml.Toml
import content.skill.construction.BuildHotspot
import content.skill.construction.Decoration
import content.skill.construction.HouseLocation
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import content.skill.construction.Servant
import content.skill.construction.ServantType
import content.skill.construction.BoneOfferPlugin
import content.skill.construction.BellPullListener
import content.skill.construction.ScryingPool
import content.skill.construction.WorkbenchListeners
import content.skill.construction.HouseServantDialogue
import content.skill.construction.HouseServantPlugin
import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import content.skill.magic.ModernListeners
import content.skill.magic.Modern
import content.skill.prayer.Bones
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.NodeUsageEvent
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.BankPinManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.ServerConfigParser
import core.api.getCutscene
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import platform.scaling.Preset
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.io.File

/** The player-owned house fixes: altars, the bell-pull, the workbench, servants, the house teleport, trophy heads. */
class PohFixesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            BellPullListener().defineListeners()
            WorkbenchListeners().defineListeners()
            HouseServantPlugin().newInstance(null)
            ModernListeners().defineListeners()
            content.item.HouseTeleTabOptionListener().defineListeners()
        }
    }

    /** A player standing in their own house, with an extra [room] at room 4,4 when given. */
    private fun atHome(name: String, building: Boolean = false, room: Room? = null): MockPlayer {
        val p = TestUtils.getMockPlayer(name)
        val house = p.houseManager
        house.createNewHouseAt(HouseLocation.RIMMINGTON)
        if (room != null) house.rooms[0][4][4] = room
        house.enter(p, building)
        p.location = house.enterLocation
        TestUtils.advanceTicks(2, false)
        return p
    }

    /** Walks [p] out of their house and tears it down: a house left standing keeps its zone on its instance region,
     *  and dynamic regions start at 0,0, where DeathTests and KeptOnDeathTest die (inside it, a death is a house death). */
    private fun leaveHome(p: MockPlayer) {
        val house = p.houseManager
        p.location = house.location.exitLocation
        TestUtils.advanceTicks(2, false) // the house zone's leave removes the region it was entered in
        val region = house.houseRegion // a rebuild since the last enter is a region the leave does not know of
        if (RegionManager.regionCache[region.id] === region) {
            house.zone.unregisterRegion(region.id)
            RegionManager.removeRegion(region.id)
        }
    }

    @Test fun oakAltarTakesBonesAtItsOwnRate() {
        val altarAt = Location.create(2970, 3525, 0) // open field: no burners either side
        assertNull(RegionManager.getObject(altarAt.transform(3, 0, 0)))
        assertNull(RegionManager.getObject(altarAt.transform(-2, 0, 0)))
        TestUtils.getMockPlayer("oak-altar").use { p ->
            p.location = altarAt.transform(0, -1, 0)
            p.inventory.add(Item(Items.BONES_526))
            val before = p.skills.getExperience(Skills.PRAYER)
            BoneOfferPlugin().handle(NodeUsageEvent(p, 0, p.inventory[0], Scenery(13179, altarAt, 10, 0)))
            TestUtils.advanceTicks(2, false)
            val control = TestUtils.getMockPlayer("oak-altar-control")
            control.skills.addExperience(Skills.PRAYER, Bones.BONES.experience * 1.0) // 100%, no burners lit
            assertEquals(control.skills.getExperience(Skills.PRAYER), p.skills.getExperience(Skills.PRAYER) - before, 1e-6)
            assertEquals(0, p.inventory.getAmount(Items.BONES_526))
        }
    }

    @Test fun bellPullCallsTheServantOver() {
        val p = atHome("bell-pull")
        val house = p.houseManager
        house.servant = Servant(ServantType.BUTLER).also { it.item = Item(0, 0) }
        house.enter(p, false)
        p.location = house.enterLocation
        TestUtils.advanceTicks(2, false)
        val servant = house.servant
        assertTrue(servant.isActive, "the servant came to the house")
        p.location = house.enterLocation.transform(3, 3, 0)
        InteractionListeners.run(Decoration.ROPE_PULL.objectId, IntType.SCENERY, "ring", p, Scenery(Decoration.ROPE_PULL.objectId, p.location, 10, 0))
        TestUtils.advanceTicks(2, false)
        assertTrue(servant.location.getDistance(p.location) <= 2, "servant at ${servant.location}, player at ${p.location}")
        assertNotNull(p.dialogueInterpreter.dialogue, "the servant speaks")
        leaveHome(p)
    }

    @Test fun workbenchUpgradeSurvivesARebuild() {
        val workshop = Room(RoomProperties.WORKSHOP)
        workshop.configure(content.skill.construction.HousingStyle.BASIC_WOOD)
        val spot = workshop.getHotspot(BuildHotspot.WORKBENCH)
        spot.decorationIndex = BuildHotspot.WORKBENCH.getDecorationIndex(Decoration.WORKBENCH_STEEL_FRAME)
        val p = atHome("workbench", building = true, room = workshop)
        val house = p.houseManager
        val base = house.houseRegion.baseLocation.transform(32, 32, 0)
        val bench = (0 until 64).map { base.transform(it % 8, it / 8, 0) }.mapNotNull { RegionManager.getObject(it) }
            .first { it.id == Decoration.WORKBENCH_STEEL_FRAME.objectId }
        p.skills.setStaticLevel(Skills.CONSTRUCTION, 62)
        p.skills.setLevel(Skills.CONSTRUCTION, 62)
        p.inventory.add(Item(Items.OAK_PLANK_8778, 2), Item(Items.STEEL_BAR_2353), Item(Items.HAMMER_2347), Item(Items.SAW_8794))
        p.location = bench.location.transform(0, -1, 0)
        InteractionListeners.run(bench.id, IntType.SCENERY, "upgrade", p, bench)
        TestUtils.advanceTicks(8, false)
        assertEquals(Decoration.WORKBENCH_WITH_VICE, BuildHotspot.WORKBENCH.decorations[spot.decorationIndex], "the room's hotspot holds the vice")
        house.construct()
        assertEquals(Decoration.WORKBENCH_WITH_VICE.objectId, RegionManager.getObject(house.houseRegion.baseLocation.transform(bench.location.localX, bench.location.localY, 0))?.id)
        leaveHome(p)
    }

    @Test fun bankFetchAlwaysBringsTheServantBack() {
        val p = atHome("servant-fetch")
        val house = p.houseManager
        house.servant = Servant(ServantType.DEMON_BUTLER).also { it.item = Item(0, 0) }
        house.enter(p, false)
        p.location = house.enterLocation
        TestUtils.advanceTicks(2, false)
        val servant = house.servant
        val fetch = HouseServantDialogue::class.java.getDeclaredMethod("bankFetch", Player::class.java, Item::class.java).apply { isAccessible = true }
        // the bank runs out while it is away: it comes back empty-handed, visible and free to move
        p.bank.add(Item(Items.PLANK_960, 10))
        fetch.invoke(HouseServantDialogue(p), p, Item(Items.PLANK_960))
        assertTrue(servant.isInvisible, "off to the bank")
        p.bank.remove(Item(Items.PLANK_960, 10))
        TestUtils.advanceTicks(15, false)
        assertFalse(servant.isInvisible, "back from the bank")
        assertFalse(servant.locks.isMovementLocked, "free to move")
        assertEquals(0, servant.item.amount)
        assertEquals(0, servant.uses, "no use charged for nothing")
        // the owner leaves while it is away: it still fetches, and holds the planks for next time
        p.bank.add(Item(Items.PLANK_960, 10))
        fetch.invoke(HouseServantDialogue(p), p, Item(Items.PLANK_960))
        p.location = HouseLocation.RIMMINGTON.exitLocation
        TestUtils.advanceTicks(15, false)
        assertFalse(servant.locks.isMovementLocked, "free to move")
        assertEquals(Items.PLANK_960 to 10, servant.item.id to servant.item.amount)
        assertEquals(0, p.bank.getAmount(Items.PLANK_960))
        assertEquals(1, servant.uses)
    }

    @Test fun aServantFetchesOnlyOnceTheBanksPinIsEntered() {
        val settings = GameWorld.settings!!; val dev = settings.isDevMode
        val p = atHome("servant-pin")
        try {
            settings.isDevMode = false // a dev world asks for no PIN
            p.houseManager.servant = Servant(ServantType.DEMON_BUTLER).also { it.item = Item(0, 0) }
            p.bankPinManager.setPin("4826"); p.bankPinManager.setStatus(BankPinManager.PinStatus.ACTIVE)
            p.bank.add(Item(Items.PLANK_960, 10))
            val fetch = HouseServantDialogue::class.java.getDeclaredMethod("bankFetch", Player::class.java, Item::class.java).apply { isAccessible = true }
            fun send() { fetch.invoke(HouseServantDialogue(p), p, Item(Items.PLANK_960)); TestUtils.advanceTicks(15, false) }
            send()
            assertEquals(10, p.bank.getAmount(Items.PLANK_960))
            assertEquals(13, p.interfaceManager.opened?.id, "the PIN's pad")
            p.interfaceManager.close()
            p.bankPinManager.isUnlocked = true
            send()
            assertEquals(0, p.bank.getAmount(Items.PLANK_960))
        } finally { settings.isDevMode = dev; leaveHome(p) }
    }

    @Test fun refusedHouseTeleportTakesNoRunesOrXp() {
        val noTeleports = object : MapZone("poh-test-no-teleports", true) {
            override fun teleport(e: Entity, type: Int, node: Node?) = false
            override fun configure() = register(ZoneBorders(3090, 3490, 3100, 3500))
        }
        ZoneBuilder.configure(noTeleports)
        TestUtils.getMockPlayer("house-tele").use { p ->
            p.houseManager.createNewHouseAt(HouseLocation.RIMMINGTON)
            p.location = Location.create(3095, 3495, 0)
            p.skills.setStaticLevel(Skills.MAGIC, 40)
            p.skills.setLevel(Skills.MAGIC, 40)
            p.inventory.add(Item(Items.LAW_RUNE_563), Item(Items.AIR_RUNE_556), Item(Items.EARTH_RUNE_557))
            val xp = p.skills.getExperience(Skills.MAGIC)
            SpellListeners.run(Modern.TELEPORT_TO_HOUSE, SpellListener.NONE, "modern", p)
            TestUtils.advanceTicks(5, false)
            assertEquals(3, p.inventory.itemCount(), "the runes stay")
            assertEquals(xp, p.skills.getExperience(Skills.MAGIC))
            assertEquals(Location.create(3095, 3495, 0), p.location)
            assertNull(p.getAttribute("original-loc"), "no stale return point")
            leaveHome(p) // the refused spell still built the house
        }
    }

    /** A live house to stand in: the player's own instance, the one the map holds for its id, with its objects about them. */
    private fun assertInLiveHouse(p: MockPlayer) {
        val house = p.houseManager
        assertTrue(house.isInHouse(p), "in the house at ${p.location}")
        assertSame(house.houseRegion, RegionManager.regionCache[house.houseRegion.id], "the instance is the one the map holds")
        val chunk = RegionManager.getRegionChunk(p.location)
        assertTrue((0 until 64).any { chunk.getObjects(it % 8, it / 8).any { o -> o != null } }, "the garden's objects are there")
    }

    /** A player's house instance was taken down while they stood in it and stayed flagged active, so each
     *  house tablet sent them to the tile they stood on in no house at all, and took the tablet. The next way home builds a
     *  new house. */
    @Test fun aHouseTornDownUnderItsOwnerIsRebuiltByTheNextTablet() {
        val p = atHome("poh-gone")
        val house = p.houseManager
        val gone = house.houseRegion
        RegionManager.removeRegion(gone.id) // as the leave's teardown did, with him in it
        gone.flagActive() // and his view kept it flagged active (Region.unload while viewed)
        p.inventory.add(Item(Items.TELEPORT_TO_HOUSE_8013, 2))
        val tablet = p.inventory.toArray().first { it != null && it.id == Items.TELEPORT_TO_HOUSE_8013 }!!
        InteractionListeners.run(tablet.id, IntType.ITEM, "break", p, tablet)
        TestUtils.advanceTicks(10, false)
        assertInLiveHouse(p)
        assertEquals(1, p.inventory.getAmount(Items.TELEPORT_TO_HOUSE_8013), "one tablet for one trip")
        leaveHome(p)
    }

    /** Out of the house and straight back in, before the leave's teardown (a tick later) runs: the teardown leaves the
     *  instance its owner is on the way into standing. */
    @Test fun backInBeforeTheTeardownStaysInALiveHouse() {
        val p = atHome("poh-back")
        val house = p.houseManager
        p.properties.teleportLocation = house.location.exitLocation
        TestUtils.advanceTicks(1, false)
        assertFalse(house.isInHouse(p), "out at ${p.location}")
        house.enter(p, false)
        TestUtils.advanceTicks(3, false)
        assertInLiveHouse(p)
        leaveHome(p)
    }

    @Test fun scryingLooksUnseenThenReturnsToThePoolStillLoggedIn() {
        val p = atHome("scrying")
        val house = p.houseManager
        val pool = p.location
        ScryingPool.scry(p, mapOf("VARROCK" to Location.create(3213, 3428, 0)))
        TestUtils.advanceTicks(2, false)
        assertFalse(house.isInHouse(p), "looking out at ${p.location}")
        assertEquals(3213 % 64 to 3428 % 64, p.location.localX to p.location.localY, "at the portal's destination, in a copy of its region")
        assertEquals(ScryingPool.UNSEEN_NPC, p.appearance.npcId, "the player's own model is hidden")
        assertTrue(p.locks.isMovementLocked, "rooted while looking")
        assertNull(p.getCutscene(), "no cutscene: the camera stays the player's")
        assertTrue(house.isLoaded, "the house stands while the owner looks away")
        TestUtils.advanceTicks(ScryingPool.VIEW_TICKS + 2, false)
        assertEquals(pool, p.location, "back by the pool")
        assertTrue(house.isInHouse(p))
        assertEquals(-1, p.appearance.npcId)
        assertFalse(p.locks.isMovementLocked)
        assertFalse(p.getAttribute(ScryingPool.ATTRIBUTE_SCRYING, false))
        assertTrue(p.isActive && !(p.session as MockSession).disconnected && p.name !in Repository.disconnectionQueue, "still logged in")
    }

    @Test fun trophyHeadsDropFromTheirMonsters() {
        Preset.apply(Toml().read("[world]\npreset = \"express\""))
        try {
            val p = TestUtils.getMockPlayer("heads")
            for ((npc, head) in listOf(1648 to Items.CRAWLING_HAND_7975, 1620 to Items.COCKATRICE_HEAD_7976, 1616 to Items.BASILISK_HEAD_7977,
                    1608 to Items.KURASK_HEAD_7978, 1615 to Items.ABYSSAL_HEAD_7979, 50 to Items.KBD_HEADS_7980, 1160 to Items.KQ_HEAD_7981)) {
                val table = NPCDefinition.forId(npc).dropTables.table
                assertTrue((1..20_000).any { table.roll(p, 1).any { it.id == head } }, "npc $npc drops $head")
            }
        } finally { Preset.apply(ServerConfigParser.tomlData!!) }
        // the skull (skeleton throne, hanging skeleton, skull torches): a ground spawn north of the Goblin Village
        val spawns = JSONParser().parse(File("data/configs/ground_spawns.json").readText()) as JSONArray
        val skull = spawns.map { it as JSONObject }.first { it["item_id"] == "${Items.SKULL_964}" }
        val (x, y) = Regex("""\{1,(\d+),(\d+),0,""").find(skull["loc_data"] as String)!!.destructured
        val tile = Location.create(x.toInt(), y.toInt(), 0)
        assertTrue(RegionManager.isTeleportPermitted(tile) && !RegionManager.isClipped(tile), "walkable at $tile")
    }

    @Test fun aPieceBuiltOverItsBuilderStepsThemOffIt() {
        TestUtils.getMockPlayer("zarosaltar").use { p ->
            val base = Location.create(3221, 3217, 0) // open ground: Lumbridge, where players arrive
            p.location = base.transform(1, 1, 0)
            content.skill.construction.BuildingUtils.stepOff(p, Scenery(Decoration.ZAROSIAN_ALTAR.objectId, base, 10, 0))
            val to = p.properties.teleportLocation
            assertTrue(to != null && (to.x !in base.x..base.x + 1 || to.y !in base.y..base.y + 1), "stepped off the 2 by 2 altar: $to")
            assertTrue(to!!.getDistance(p.location) < 1.5, "to a tile beside it")
        }
    }
}
