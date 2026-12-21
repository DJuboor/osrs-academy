package tests

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.Decoration
import content.skill.construction.HouseLocation
import content.skill.construction.HouseLastTeleport
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import content.skill.construction.Servant
import content.skill.construction.ServantType
import content.skill.construction.Storable
import content.skill.construction.StorableFamily
import content.skill.construction.StorageInterface
import content.skill.construction.StorageOptionPlugin
import content.skill.construction.LecternPlugin
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import content.item.Defenders
import content.skill.construction.CapeHanger
import content.skill.construction.JewelleryBox
import content.skill.construction.Moneybag
import content.skill.construction.ServantErrands
import content.skill.skillcapes.MaxCape
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/**
 * OSRS's POH storage and services (content.skill.construction): the jewellery box, the lectern's city tablets, the cape hanger and cape
 * rack, the servant's bank and un-note errands, the money bag. The cache must hold server/tools/cache's POH_LOCS (`just cache-edit`).
 */
class PohStorageTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            StorageInterface()
        }
    }

    /** A player in their own house, [room] at room 4,4, at Construction 99. */
    private fun atHome(name: String, room: RoomProperties? = null, building: Boolean = false): MockPlayer {
        val p = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER)
        p.skills.setStaticLevel(Skills.CONSTRUCTION, 99)
        p.skills.setLevel(Skills.CONSTRUCTION, 99)
        val house = p.houseManager
        house.createNewHouseAt(HouseLocation.RIMMINGTON)
        if (room != null) house.rooms[0][4][4] = Room.create(p, room)
        house.enter(p, building)
        p.location = house.enterLocation
        TestUtils.advanceTicks(3, false)
        return p
    }

    /** Out of the house and its instance torn down (as PohFixesTest). */
    private fun leaveHome(p: MockPlayer) {
        val house = p.houseManager
        p.location = house.location.exitLocation
        TestUtils.advanceTicks(2, false)
        val region = house.houseRegion
        if (RegionManager.regionCache[region.id] === region) {
            house.zone.unregisterRegion(region.id)
            RegionManager.removeRegion(region.id)
        }
    }

    /** Where loc [id] stands in room 4,4. */
    private fun find(p: Player, id: Int): Location {
        val base = p.houseManager.houseRegion.baseLocation.transform(32, 32, 0)
        return (0 until 64).map { base.transform(it % 8, it / 8, 0) }.first { RegionManager.getObject(it.x, it.y, 0, id, -1) != null }
    }

    /** Loc [id] in room 4,4 (a tile may hold a wall as well). */
    private fun loc(p: Player, id: Int): Scenery = find(p, id).let { RegionManager.getObject(it.x, it.y, 0, id, -1)!! }

    @Test fun aJewelleryBoxBuildsUpgradesAndTeleports() {
        val p = atHome("jewellery-box", RoomProperties.ACHIEVEMENT_GALLERY, building = true) // its jewellery box space, as OSRS's
        val space = loc(p, BuildHotspot.JEWELLERY_BOX_SPACE.getObjectId(p.houseManager.style))
        p.inventory.add(Item(Items.HAMMER_2347), Item(Items.SAW_8794), Item(Items.BOLT_OF_CLOTH_8790), Item(Items.STEEL_BAR_2353),
            Item(Items.GAMES_NECKLACE8_3853, 3), Item(Items.RING_OF_DUELLING8_2552, 3))
        BuildingUtils.buildDecoration(p, p.houseManager.rooms[0][4][4].getHotspot(BuildHotspot.JEWELLERY_BOX_SPACE), Decoration.BASIC_JEWELLERY_BOX, space)
        TestUtils.advanceTicks(5, false)
        val basic = loc(p, JewelleryBox.BASIC)
        assertEquals(JewelleryBox.PIECES[0].places + JewelleryBox.PIECES[1].places, JewelleryBox.held(JewelleryBox.BASIC), "duelling and games")

        // the space's menu lists all three tiers; Upgrade to the fancy box: OSRS's fancy-box materials, and the xp
        assertEquals(listOf(Decoration.BASIC_JEWELLERY_BOX, Decoration.FANCY_JEWELLERY_BOX, Decoration.ORNATE_JEWELLERY_BOX), BuildHotspot.JEWELLERY_BOX_SPACE.decorations.toList())
        assertEquals(listOf(81, 86, 91), BuildHotspot.JEWELLERY_BOX_SPACE.decorations.map { it.level })
        p.inventory.add(Item(Items.GOLD_LEAF_8784), Item(Items.SKILLS_NECKLACE4_11105, 5), Item(Items.COMBAT_BRACELET4_11118, 5))
        val xp = p.skills.getExperience(Skills.CONSTRUCTION)
        JewelleryBox.TIERS.menuPick(p, basic, Decoration.FANCY_JEWELLERY_BOX)
        TestUtils.advanceTicks(5, false)
        assertEquals(basic.location, loc(p, JewelleryBox.FANCY).location)
        assertEquals(0, p.inventory.getAmount(Items.COMBAT_BRACELET4_11118))
        assertEquals(1350.0, p.skills.getExperience(Skills.CONSTRUCTION) - xp, 1.0)

        // Teleport Menu opens the window: OSRS's six panels, the wealth's and glory's dimmed; its Warriors' Guild row goes there
        JewelleryBox.open(p, JewelleryBox.FANCY)
        val panels = JewelleryBox.panels(JewelleryBox.FANCY).split("|")
        assertEquals(6, panels.size)
        assertTrue(panels[2].startsWith("${Items.COMBAT_BRACELET4_11118}~1~") && panels[4].startsWith("${Items.RING_OF_WEALTH_2572}~0~") &&
            panels[5].startsWith("${Items.AMULET_OF_GLORY4_1712}~0~"), panels.toString())
        assertEquals(24, JewelleryBox.held(JewelleryBox.ORNATE).size, "the ornate box's places fill the window's 24 keys")
        val row = JewelleryBox.held(JewelleryBox.FANCY).indexOfFirst { it.name == "Warriors' Guild" }
        JewelleryBox.click(p, JewelleryBox.ROW + row)
        assertEquals(null, JewelleryBox.last(p, JewelleryBox.BASIC))
        assertEquals("Warriors' Guild", JewelleryBox.last(p, JewelleryBox.FANCY)?.name)
        assertEquals("Warriors' Guild", JewelleryBox.last(p, JewelleryBox.ORNATE)?.name)
        assertEquals(0, core.api.getVarp(p, HouseLastTeleport.VARP), "building mode keeps Remove")
        TestUtils.advanceTicks(10, false)
        assertEquals(Location.create(2878, 3546, 0), p.location)
        assertEquals("Warriors' Guild", HouseLastTeleport.PLACES[(HouseLastTeleport.value(p) shr 8) - 1])
        leaveHome(p)
    }

    @Test fun theEagleLecternMakesCamelotTabletsOnTheStandardSpellbook() {
        TestUtils.getMockPlayer("lectern").use { p ->
            p.skills.setStaticLevel(Skills.MAGIC, 45)
            p.skills.setLevel(Skills.MAGIC, 45)
            p.inventory.add(Item(Items.SOFT_CLAY_1761), Item(Items.LAW_RUNE_563), Item(Items.AIR_RUNE_556, 5))
            setAttribute(p, "ttb:objectid", Decoration.EAGLE_LECTERN.objectId)
            assertTrue(LecternPlugin.TeleTabButton.CAMELOT.canMake(p), "Camelot at the eagle lectern, as OSRS's")
            setAttribute(p, "ttb:objectid", Decoration.OAK_LECTERN.objectId)
            assertFalse(LecternPlugin.TeleTabButton.CAMELOT.canMake(p), "not the oak lectern")
            setAttribute(p, "ttb:objectid", Decoration.EAGLE_LECTERN.objectId)
            p.spellBookManager.setSpellBook(core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT)
            assertFalse(LecternPlugin.TeleTabButton.CAMELOT.canMake(p), "the standard spellbook only")
        }
    }

    @Test fun aFancyJewelleryBoxBuildsStraightOnTheEmptySpaceForBothTiersMaterials() {
        val p = atHome("jewellery-box-fancy", RoomProperties.ACHIEVEMENT_GALLERY, building = true)
        assertEquals(listOf(Item(Items.BOLT_OF_CLOTH_8790), Item(Items.STEEL_BAR_2353), Item(Items.GAMES_NECKLACE8_3853, 3), Item(Items.RING_OF_DUELLING8_2552, 3),
            Item(Items.GOLD_LEAF_8784), Item(Items.SKILLS_NECKLACE4_11105, 5), Item(Items.COMBAT_BRACELET4_11118, 5)).map { it.id to it.amount },
            Decoration.FANCY_JEWELLERY_BOX.items.map { it.id to it.amount })
        val space = loc(p, BuildHotspot.JEWELLERY_BOX_SPACE.getObjectId(p.houseManager.style))
        p.inventory.add(Item(Items.HAMMER_2347), Item(Items.SAW_8794), *Decoration.FANCY_JEWELLERY_BOX.items)
        BuildingUtils.buildDecoration(p, p.houseManager.rooms[0][4][4].getHotspot(BuildHotspot.JEWELLERY_BOX_SPACE), Decoration.FANCY_JEWELLERY_BOX, space)
        TestUtils.advanceTicks(5, false)
        assertEquals(space.location, loc(p, JewelleryBox.FANCY).location)
        leaveHome(p)
    }

    @Test fun theCapeHangerMountsACapeThatStaysThroughARebuild() {
        val p = atHome("cape-hanger", RoomProperties.ACHIEVEMENT_GALLERY, building = true) // the display space, as OSRS's
        val space = loc(p, BuildHotspot.GALLERY_DISPLAY.getObjectId(p.houseManager.style))
        p.inventory.add(Item(Items.HAMMER_2347), Item(Items.SAW_8794), Item(Items.MARBLE_BLOCK_8786), Item(Items.GOLD_LEAF_8784), Item(Items.ATTACK_CAPET_9748))
        BuildingUtils.buildDecoration(p, p.houseManager.rooms[0][4][4].getHotspot(BuildHotspot.GALLERY_DISPLAY), Decoration.CAPE_HANGER, space)
        TestUtils.advanceTicks(5, false)
        val hanger = loc(p, CapeHanger.HANGER)

        CapeHanger.mount(p, hanger, Item(Items.ATTACK_CAPET_9748))
        assertEquals(hanger.location, loc(p, 42057).location, "the mounted Attack cape (t)")
        assertEquals(0, p.inventory.getAmount(Items.ATTACK_CAPET_9748))

        p.houseManager.toggleBuildingMode(p, false) // the house is built again
        TestUtils.advanceTicks(3, false)
        val mounted = loc(p, 42057) // shown again once the house is rebuilt
        CapeHanger.take(p, mounted)
        assertEquals(1, p.inventory.getAmount(Items.ATTACK_CAPET_9748))
        loc(p, CapeHanger.HANGER) // the hanger empty again
        leaveHome(p)
    }

    @Test fun theCapeRackStoresAMaxCapeAndATrimmedSkillcape() {
        TestUtils.getMockPlayer("cape-rack").use { p ->
            val transact = StorageInterface::class.java.getDeclaredMethod("processItemTransaction", Player::class.java, Storable::class.java, StorableFamily::class.java)
                .apply { isAccessible = true }
            fun click(storable: Storable) = transact.invoke(StorageInterface.instance, p, storable, StorableFamily.CAPE_RACK_SKILL)
            StorageInterface.openStorage(p, StorableFamily.CAPE_RACK_SKILL, StorageOptionPlugin.StorageBox.CAPE_RACK_ALL)
            val blueMax = MaxCape.COLOURS.getValue("Blue")
            p.inventory.add(Item(blueMax), Item(blueMax + 1), Item(Items.STRENGTH_CAPET_9751), Item(Items.STRENGTH_HOOD_9752))

            click(Storable.fromId(blueMax)!!)
            click(Storable.fromId(Items.STRENGTH_CAPET_9751)!!)
            assertEquals(28, p.inventory.freeSlots(), "all four in the rack")

            click(Storable.fromId(blueMax)!!)
            click(Storable.fromId(Items.STRENGTH_CAPET_9751)!!)
            for (id in listOf(blueMax, blueMax + 1, Items.STRENGTH_CAPET_9751, Items.STRENGTH_HOOD_9752)) assertEquals(1, p.inventory.getAmount(id), "$id back")
            // every rack takes the Max cape (it isn't a cape of accomplishment); the armour case the defenders
            assertEquals(StorableFamily.CAPE_RACK, Storable.fromId(MaxCape.FIRE_COLOURS.getValue("Rainbow"))!!.type)
            assertEquals(StorableFamily.ARMOUR_CASE, Storable.fromId(Defenders.AVERNIC)!!.type)
        }
    }

    @Test fun theServantBanksAndUnnotesWhatIsUsedOnIt() {
        val p = atHome("servant-errands")
        val house = p.houseManager
        house.servant = Servant(ServantType.BUTLER).also { it.item = Item(0, 0) }
        house.enter(p, false)
        p.location = house.enterLocation
        TestUtils.advanceTicks(2, false)
        val servant = house.servant

        // Un-note: 30 noted planks, the butler carries 20 and brings them back as planks
        p.inventory.add(Item(Items.PLANK_961, 30))
        ServantErrands.use(p, servant, Item(Items.PLANK_961, 30))
        p.dialogueInterpreter.actions.removeLast().handle(p, 3)
        assertEquals(10, p.inventory.getAmount(Items.PLANK_961))
        TestUtils.advanceTicks(25, false)
        assertEquals(Items.PLANK_960 to 20, servant.item.id to servant.item.amount)
        assertEquals(1, servant.uses)

        // Take to the bank, once it has handed the planks over
        servant.item = Item(0, 0)
        ServantErrands.use(p, servant, Item(Items.PLANK_961, 10))
        p.dialogueInterpreter.actions.removeLast().handle(p, 2)
        assertEquals(0, p.inventory.getAmount(Items.PLANK_961))
        assertEquals(10, p.bank.getAmount(Items.PLANK_960), "banked unnoted")
        TestUtils.advanceTicks(25, false)
        assertEquals(2, servant.uses)
        leaveHome(p)
    }

    @Test fun theMoneyBagPaysTheServantsWages() {
        TestUtils.getMockPlayer("money-bag").use { p ->
            p.inventory.add(Item(Items.COINS_995, 10_050))
            assertEquals(10_000, Moneybag.deposit(p, 10_050), "100 at a time")
            assertEquals(50, p.inventory.getAmount(Items.COINS_995))
            val servant = Servant(ServantType.BUTLER).also { it.uses = 8 }
            assertTrue(Moneybag.wagesPaid(p, servant))
            assertEquals(0, servant.uses)
            assertEquals(5_000, Moneybag.coins(p))
            servant.uses = 8
            assertTrue(Moneybag.wagesPaid(p, servant))
            servant.uses = 8
            assertFalse(Moneybag.wagesPaid(p, servant), "the bag is empty")
        }
    }
}
