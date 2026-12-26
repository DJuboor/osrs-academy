package content

import MockSession
import TestUtils
import core.api.asItem
import core.api.setAttribute
import core.game.global.action.DropListener
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.IronmanMode
import core.game.node.item.GroundItemManager
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import core.game.node.entity.combat.graves.GraveType
import core.game.node.entity.combat.graves.GraveController
import core.game.world.GameWorld
import core.tools.secondsToTicks
class DeathTests {
    init {
        //explicitly register the GraveController as a tick listener because tests don't run reflection
        TestUtils.preTestSetup() // need cache parsed to properly evaluate item values
        if (GameWorld.tickListeners.none { it is GraveController }) GameWorld.tickListeners.add(GraveController()) // one for every test: two ran the clock twice as fast
    }
    //Grave requirements source: https://runescape.wiki/w/Gravestone?oldid=854455

    @Test fun graveUtilsProduceGraveShouldProduceCorrectGrave() {
        val type = GraveType.MEM_PLAQUE
        val grave = GraveController.produceGrave(type)

        Assertions.assertEquals(type, grave.type)
    }

    @Test fun graveInitializedWithItemsShouldInitializeCorrectly() {
        val inventory = arrayOf(
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.YELLOW_BEAD_1472.asItem()
        )
        val player = TestUtils.getMockPlayer("gravetest", IronmanMode.NONE, Rights.REGULAR_PLAYER)

        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave.initialize(player, Location.create(0,0,0), inventory)

        for (item in grave.getItems()) {
            Assertions.assertEquals(player, item.dropper)
            Assertions.assertEquals(player.details.uid, item.dropperUid)
            Assertions.assertEquals(
                    GameWorld.ticks + secondsToTicks(GraveType.MEM_PLAQUE.durationMinutes * 60),
                    item.decayTime
            )
            Assertions.assertEquals(true, item.isRemainPrivate)
            Assertions.assertEquals(true, item.id in inventory.map { it.id }.toIntArray())
            Assertions.assertEquals(true, grave.isActive)
        }
    }

    @Test fun graveInitializedWithNoItemsShouldNotSpawn() {
        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        val p = TestUtils.getMockPlayer("gravetest")

        grave.initialize(p, Location.create(0,0,0), arrayOf())
        Assertions.assertEquals(false, grave.isActive)
    }

    @Test fun graveInitializedWithEctophialAndPouchesShouldNotKeepThem() {
        val inventory = arrayOf(
                Items.ECTOPHIAL_4251.asItem(),
                Items.SMALL_POUCH_5509.asItem(),
                Items.MEDIUM_POUCH_5510.asItem(),
                Items.MEDIUM_POUCH_5511.asItem(),
                Items.LARGE_POUCH_5512.asItem(),
                Items.LARGE_POUCH_5513.asItem(),
                Items.GIANT_POUCH_5514.asItem(),
                Items.GIANT_POUCH_5515.asItem()
        )
        val p = TestUtils.getMockPlayer("gravetest")
        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave.initialize(p, Location.create(0,0,0), inventory)

        Assertions.assertEquals(true, grave.getItems().isEmpty())
        Assertions.assertEquals(false, grave.isActive)
    }

    @Test fun graveInitializedWithDroppableUntradablesShouldKeepThem() {
        val inventory = arrayOf(
                Items.FIRE_CAPE_6570.asItem(),
                Items.RUNE_DEFENDER_8850.asItem()
        )
        val p = TestUtils.getMockPlayer("gravetest")
        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave.initialize(p, Location.create(0,0,0), inventory)

        Assertions.assertEquals(2, grave.getItems().size)
        Assertions.assertEquals(true, grave.isActive)
    }

    @Test fun graveInitializedWithDestroyableItemsShouldNotKeepThem() {
        val inventory = arrayOf(
                Items.HOLY_GRAIL_19.asItem()
        )
        val p = TestUtils.getMockPlayer("gravetest")
        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave.initialize(p, Location.create(0,0,0), inventory)

        Assertions.assertEquals(0, grave.getItems().size)
        Assertions.assertEquals(false, grave.isActive)
    }

    @Test fun graveInitializedWithReleasableItemsShouldNotKeepThem() {
        val inventory = arrayOf(
                Items.CHINCHOMPA_10033.asItem(),
                Items.CHINCHOMPA_9976.asItem(),
                Items.BABY_IMPLING_JAR_11238.asItem()
        )
        val p = TestUtils.getMockPlayer("gravetest")
        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave.initialize(p, Location.create(0,0,0), inventory)

        Assertions.assertEquals(0, grave.getItems().size)
        Assertions.assertEquals(false, grave.isActive)
    }

    @Test fun graveInitializedWithItemThatHasDropTransformShouldContainTransformedItem() {
        //We actually don't have any items that have this implemented yet, but we should test it once we do.
    }

    @Test fun graveShouldSerializeAndDeserializeFromJsonCorrectly() {
        val inventory = arrayOf(
                Items.BRONZE_2H_SWORD_1307.asItem(),
                Items.BRONZE_AXE_1351.asItem()
        )

        val startTime = GameWorld.ticks
        val p = TestUtils.getMockPlayer("gravetest")
        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave.initialize(p, Location.create(0,0,0), inventory)

        TestUtils.advanceTicks(30, false)
        val expectedTicksRemaining = secondsToTicks(GraveType.MEM_PLAQUE.durationMinutes * 60) - (GameWorld.ticks - startTime)
        Assertions.assertEquals(expectedTicksRemaining, grave.ticksRemaining)

        GraveController.serializeToServerStore()
        GraveController.activeGraves.remove(p.details.uid)
        GraveController.deserializeFromServerStore()

        val newGrave = GraveController.activeGraves[p.details.uid]
        Assertions.assertNotNull(newGrave)
        Assertions.assertEquals(expectedTicksRemaining, newGrave?.ticksRemaining ?: -1)
        Assertions.assertEquals(2, newGrave?.getItems()?.size ?: -1)

        val expectedItemDecayTick = GameWorld.ticks + expectedTicksRemaining
        Assertions.assertEquals(expectedItemDecayTick, newGrave?.getItems()?.get(0)?.decayTime ?: -1)
        Assertions.assertEquals(true, newGrave?.isActive)
    }

    /** What its owner took from a standing grave is gone from it: neither its fall nor a restart gives it again. */
    @Test fun anItemTakenFromAGraveIsNeverGivenTwice() {
        TestUtils.getMockPlayer("gravetaken").use { p ->
            fun lying() = GroundItemManager.getItems().filter { it.droppedBy(p) }.map { it.id }
            val at = Location.create(3222, 3218, 0)
            p.location = at
            val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
            grave.initialize(p, at, arrayOf(Items.BRONZE_2H_SWORD_1307.asItem(), Items.BRONZE_AXE_1351.asItem()))
            Assertions.assertTrue(core.game.global.action.PickupHandler.take(p, GroundItemManager.get(Items.BRONZE_AXE_1351, at, p)))
            Assertions.assertEquals(1, p.inventory.getAmount(Items.BRONZE_AXE_1351))
            GraveController.serializeToServerStore()
            val kept = core.ServerStore.getArchive("active-graves")["${p.details.uid}"]
            Assertions.assertFalse(kept.toString().contains("\"id\":1351"), "the store: $kept")
            grave.collapse()
            Assertions.assertEquals(listOf(Items.BRONZE_2H_SWORD_1307), lying())
            GroundItemManager.getItems().filter { it.droppedBy(p) }.forEach { GroundItemManager.destroy(it) }
        }
    }

    /** A grave's fall takes its items off the ground and puts them back: its owner's client is told of both. */
    @Test fun aFallenGravesItemsStayInItsOwnersSight() {
        TestUtils.getMockPlayer("gravesight").use { p ->
            val at = Location.create(3222, 3218, 0)
            p.location = at
            p.renders = true
            val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
            grave.initialize(p, at, arrayOf(Items.BRONZE_2H_SWORD_1307.asItem()))
            TestUtils.advanceTicks(2, false)
            (p.session as MockSession).clear()
            grave.collapse()
            TestUtils.advanceTicks(1, false)
            // the bytes that draw it (ConstructGroundItem: 33, then the id, low byte first)
            val bytes = listOf(33, Items.BRONZE_2H_SWORD_1307 and 0xff, Items.BRONZE_2H_SWORD_1307 shr 8).map { it.toByte() }
            Assertions.assertEquals(1, (p.session as MockSession).receivedPackets.sumOf { it.payload.toList().windowed(3).count { w -> w == bytes } })
            GroundItemManager.getItems().filter { it.droppedBy(p) }.forEach { GroundItemManager.destroy(it) }
        }
    }

    /** What a fallen grave left on the ground rides a restart too: it stands again with the time they had left. */
    @Test fun aFallenGravesItemsStandAgainAfterARestart() {
        TestUtils.getMockPlayer("gravefallen").use { p ->
            val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
            grave.initialize(p, Location.create(3222, 3218, 0), arrayOf(Items.BRONZE_2H_SWORD_1307.asItem(), Items.BRONZE_AXE_1351.asItem()))
            grave.collapse()
            val (taken, left) = GroundItemManager.getItems().filter { it.droppedBy(p) }.partition { it.id == Items.BRONZE_AXE_1351 }
            GroundItemManager.destroy(taken.single()) // one was picked up before the stop
            GraveController.serializeToServerStore()
            GroundItemManager.destroy(left.single()); GraveController.fallen.clear() // the world stopped
            GraveController.deserializeFromServerStore()
            val again = GraveController.activeGraves[p.details.uid]
            Assertions.assertEquals(listOf(Items.BRONZE_2H_SWORD_1307), again?.getItems()?.map { it.id })
            Assertions.assertEquals(platform.scaling.Scaling.waits(300), again?.ticksRemaining)
            again?.collapse()
        }
    }

    @Test fun graveDeserializedFromServerStoreShouldNaturallyExpire() {
        TestUtils.getMockPlayer("graveExpirationFromDeserializationTest").use {p ->
            val inventory = arrayOf(
                Items.BRONZE_2H_SWORD_1307.asItem(),
                Items.BRONZE_AXE_1351.asItem()
            )
            val startTime = GameWorld.ticks
            val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
            grave.initialize(p, Location.create(0,0,0), inventory)
            val expectedTicksRemaining = secondsToTicks(GraveType.MEM_PLAQUE.durationMinutes * 60) - (GameWorld.ticks - startTime)
            Assertions.assertEquals(expectedTicksRemaining, grave.ticksRemaining)

            GraveController.serializeToServerStore()
            GraveController.activeGraves.remove(p.details.uid)
            GraveController.deserializeFromServerStore()

            var newGrave = GraveController.activeGraves[p.details.uid]
            Assertions.assertNotNull(newGrave)
            Assertions.assertEquals(expectedTicksRemaining, newGrave?.ticksRemaining ?: -1)
            Assertions.assertEquals(2, newGrave?.getItems()?.size ?: -1)

            TestUtils.advanceTicks(expectedTicksRemaining + 1, false)
            Assertions.assertEquals(null, GraveController.activeGraves[p.details.uid])
            TestUtils.advanceTicks(platform.scaling.Scaling.waits(300) + 1, false) // and what it left on the ground decays

            GraveController.serializeToServerStore()
            GraveController.deserializeFromServerStore()

            newGrave = GraveController.activeGraves[p.details.uid]
            Assertions.assertNull(newGrave)
        }
    }

    @Test fun regularDeathShouldSpawnGraveWithItems() {
        val inventory = arrayOf(
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(), //none of these should be in the grave due to having higher value
                Items.YELLOW_BEAD_1472.asItem(),
                Items.RED_BEAD_1470.asItem()
        )
        val p = TestUtils.getMockPlayer("gravetester", IronmanMode.NONE, Rights.REGULAR_PLAYER)
        p.location = Location.create(3222, 3218, 0) // academy: Lumbridge, clear of the dynamic regions (houses) reserved from region 0 up
        p.setAttribute("tutorial:complete", true)

        for (item in inventory)
            p.inventory.add(item)

        p.finalizeDeath(null)

        val grave = GraveController.activeGraves[p.details.uid]
        Assertions.assertNotNull(grave)
        Assertions.assertEquals(2, grave?.getItems()?.size ?: -1)
        Assertions.assertEquals(false, grave?.getItems()?.map { it.id }?.contains(Items.RUNE_SCIMITAR_1333))
    }

    @Test fun skulledDeathShouldNotSpawnGrave() {
        val inventory = arrayOf(
                Items.ABYSSAL_WHIP_4151.asItem(),
                Items.ABYSSAL_WHIP_4151.asItem(),
                Items.ABYSSAL_WHIP_4151.asItem(),
                Items.ABYSSAL_WHIP_4151.asItem(),
                Items.ABYSSAL_WHIP_4151.asItem()
        )
        val p = TestUtils.getMockPlayer("gravetester", IronmanMode.NONE, Rights.REGULAR_PLAYER)
        p.location = Location.create(3222, 3218, 0) // academy: Lumbridge, clear of the dynamic regions (houses) reserved from region 0 up
        p.setAttribute("tutorial:complete", true)

        for (item in inventory)
            p.inventory.add(item)

        p.skullManager.isSkulled = true
        p.finalizeDeath(null)

        val grave = GraveController.activeGraves[p.details.uid]
        Assertions.assertNull(grave)
    }

    @Test fun creatingNewGraveWithGraveAlreadyActiveShouldDestroyOldGrave() {
        val inventory1 = arrayOf(
                Items.RUNE_SCIMITAR_1333.asItem()
        )
        val grave1 = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        val p = TestUtils.getMockPlayer("gravetester")
        grave1.initialize(p, Location.create(0,0,0), inventory1)

        Assertions.assertEquals(true, grave1.isActive)
        Assertions.assertEquals(Items.RUNE_SCIMITAR_1333, GraveController.activeGraves[p.details.uid]?.getItems()?.getOrNull(0)?.id ?: -1)

        val inventory2 = arrayOf(
                Items.ABYSSAL_WHIP_4151.asItem()
        )
        val grave2 = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave2.initialize(p, Location.create(0,0,0), inventory2)

        Assertions.assertEquals(false, grave1.isActive)
        Assertions.assertEquals(true, grave2.isActive)
        Assertions.assertEquals(Items.ABYSSAL_WHIP_4151, GraveController.activeGraves[p.details.uid]?.getItems()?.getOrNull(0)?.id ?: -1)
    }

    @Test fun deathWithOnly3ItemsShouldNotProduceAGrave() {
        val inventory = arrayOf(
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem()
        )
        val p = TestUtils.getMockPlayer("gtester", IronmanMode.NONE, Rights.REGULAR_PLAYER)
        p.location = Location.create(3222, 3218, 0) // academy: Lumbridge, clear of the dynamic regions (houses) reserved from region 0 up
        p.setAttribute("tutorial:complete", true)

        for (item in inventory)
            p.inventory.add(item)

        p.finalizeDeath(null)

        Assertions.assertNull(GraveController.activeGraves[p.details.uid])
    }

    @Test fun deathInsideWildernessShouldNotProduceAGrave() {
        val inventory = arrayOf(
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem(),
                Items.RUNE_SCIMITAR_1333.asItem()
        )
        val p = TestUtils.getMockPlayer("tester3333", IronmanMode.NONE, Rights.REGULAR_PLAYER)
        p.skullManager.isWilderness = true

        for (item in inventory) {
            p.inventory.add(item)
        }

        p.finalizeDeath(null)

        Assertions.assertNull(GraveController.activeGraves[p.details.uid])
    }

    @Test fun deathWithRFDGlovesShouldKeepRFDGloves() {
        val inventory = arrayOf(
            Items.GLOVES_7453.asItem(),
            Items.GLOVES_7454.asItem(),
            Items.GLOVES_7455.asItem(),
            Items.GLOVES_7456.asItem(),
            Items.GLOVES_7457.asItem(),
            Items.GLOVES_7458.asItem(),
            Items.GLOVES_7459.asItem(),
            Items.GLOVES_7460.asItem(),
            Items.GLOVES_7461.asItem(),
            Items.GLOVES_7462.asItem()
        )
        val p = TestUtils.getMockPlayer("glovetest", IronmanMode.NONE, Rights.REGULAR_PLAYER)

        for(item in inventory)
            p.inventory.add(item)

        p.finalizeDeath(null)

        val g = GraveController.activeGraves[p.details.uid]
        Assertions.assertNotNull(g)
        Assertions.assertEquals(7, g?.getItems()?.size ?: -1)
    }

    @Test fun shouldNotBeAbleToDropItemOnGrave() {
        val inventory = arrayOf(
            Items.RUNE_SCIMITAR_1333.asItem(),
            Items.RUNE_SCIMITAR_1333.asItem(),
            Items.RUNE_SCIMITAR_1333.asItem(),
            Items.RUNE_SCIMITAR_1333.asItem()
        )
        val p = TestUtils.getMockPlayer("droptest", IronmanMode.NONE, Rights.REGULAR_PLAYER)

        for (item in inventory)
            p.inventory.add(item)

        p.finalizeDeath(null)
        p.inventory.add(Items.RUNE_SCIMITAR_1333.asItem())

        val g = GraveController.activeGraves[p.details.uid]

        Assertions.assertNotNull(g)
        Assertions.assertEquals(p.location, g?.location)

        setAttribute(p, "interact:option", "drop")
        val canDrop = DropListener.drop(p, p.inventory[0])
        Assertions.assertEquals(false, canDrop)
    }

    /** Where a death at [at] (with [originalLoc] set, if any) puts its grave; null when none stood. */
    private fun graveAfterDeathAt(name: String, at: Location, originalLoc: Location? = null): Location? {
        TestUtils.getMockPlayer(name, IronmanMode.NONE, Rights.REGULAR_PLAYER).use { p ->
            p.location = at
            if (originalLoc != null) setAttribute(p, "/save:original-loc", originalLoc)
            val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
            grave.initialize(p, at, arrayOf(Items.RUNE_SCIMITAR_1333.asItem()))
            val where = grave.location.takeIf { grave.isActive }
            grave.collapse()
            return where
        }
    }

    /** A death in a God Wars boss chamber leaves its grave outside the chamber's door, where no killcount is needed. */
    @Test fun aGraveFromAGodWarsChamberStandsOutsideItsDoor() {
        Assertions.assertEquals(Location.create(2839, 5294, 2), graveAfterDeathAt("gravearma", Location.create(2832, 5302, 2)), "Kree'arra's")
        Assertions.assertEquals(Location.create(2863, 5354, 2), graveAfterDeathAt("graveband", Location.create(2870, 5360, 2)), "Graardor's")
        Assertions.assertEquals(Location.create(2909, 5265, 0), graveAfterDeathAt("gravesara", Location.create(2898, 5265, 0)), "Zilyana's")
        Assertions.assertEquals(Location.create(2925, 5334, 2), graveAfterDeathAt("gravezam", Location.create(2927, 5324, 2)), "K'ril's")
        Assertions.assertEquals(Location.create(2850, 5290, 2), graveAfterDeathAt("gravefollowers", Location.create(2850, 5290, 2)), "among the followers: where you fell")
    }

    /** A stale original-loc on a player on the map (set on the way into a house, which was then left another way) no
     *  longer moves the grave there: a player's death in Kree'arra's chamber put theirs at their house portal in Rimmington. */
    @Test fun aStaleOriginalLocOnTheMapDoesNotMoveTheGrave() {
        val rimmingtonPortal = Location.create(2953, 3224, 0)
        Assertions.assertEquals(Location.create(3222, 3218, 0), graveAfterDeathAt("gravestale", Location.create(3222, 3218, 0), rimmingtonPortal))
    }

    /** A grave with no clock (ticksRemaining -1) is skipped, not the end of the tick: the graves after it still count down. */
    @Test fun aGraveWithNoClockDoesNotStopTheOthers() {
        TestUtils.getMockPlayer("graveclockless", IronmanMode.NONE, Rights.REGULAR_PLAYER).use { a ->
            TestUtils.getMockPlayer("graveclocked", IronmanMode.NONE, Rights.REGULAR_PLAYER).use { b ->
                val still = GraveController.produceGrave(GraveType.MEM_PLAQUE).also { it.initialize(a, Location.create(3222, 3218, 0), arrayOf(Items.RUNE_SCIMITAR_1333.asItem())) }
                val timed = GraveController.produceGrave(GraveType.MEM_PLAQUE).also { it.initialize(b, Location.create(3224, 3218, 0), arrayOf(Items.RUNE_SCIMITAR_1333.asItem())) }
                try {
                    still.ticksRemaining = -1
                    Assertions.assertEquals(listOf(a.details.uid, b.details.uid), GraveController.activeGraves.keys.filter { it == a.details.uid || it == b.details.uid }, "the clockless grave comes first")
                    val before = timed.ticksRemaining
                    GraveController().tick()
                    Assertions.assertEquals(before - 1, timed.ticksRemaining)
                } finally { still.collapse(); timed.collapse() }
            }
        }
    }

    /** Off the map (a random event's kidnap here) the grave still goes back to where the player was taken from. */
    @Test fun anOffMapDeathsGraveGoesToTheOriginalLoc() {
        val taken = Location.create(3222, 3218, 0)
        TestUtils.getMockPlayer("gravekidnap", IronmanMode.NONE, Rights.REGULAR_PLAYER).use { p ->
            p.location = Location.create(2527, 4777, 0) // a random event's place
            setAttribute(p, "/save:original-loc", taken)
            setAttribute(p, "kidnapped-by-random", true)
            val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
            grave.initialize(p, p.location, arrayOf(Items.RUNE_SCIMITAR_1333.asItem()))
            Assertions.assertEquals(taken, grave.location)
            grave.collapse()
        }
    }

    /** A grave that runs out leaves its items on the ground: the owner's alone at first, then anyone's, then gone. */
    @Test fun aCollapsedGraveLeavesItsItemsOnTheGround() {
        TestUtils.getMockPlayer("graveCollapseDrops").use { p ->
            val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
            grave.initialize(p, Location.create(3229, 3233, 0), arrayOf(Items.RUNE_SCIMITAR_1333.asItem()))
            val limit = grave.ticksRemaining + 2 // the class adds a GraveController per test, so graves here can run down faster
            var waited = 0
            while (GraveController.activeGraves[p.details.uid] != null && waited++ < limit) TestUtils.advanceTicks(1, false)
            Assertions.assertNull(GraveController.activeGraves[p.details.uid], "the grave collapsed")
            val left = core.game.node.item.GroundItemManager.getItems().filter { it.location == Location.create(3229, 3233, 0) && it.id == Items.RUNE_SCIMITAR_1333 && it.droppedBy(p) }
            Assertions.assertEquals(1, left.size, "the scimitar lies where the grave stood")
            val item = left.single()
            Assertions.assertTrue(item.isActive && item.isPrivate && item.droppedBy(p), "only the owner sees it at first")
            TestUtils.advanceTicks(platform.scaling.Scaling.waits(200) + 2, false)
            Assertions.assertTrue(item.isActive && !item.isPrivate, "then anyone can")
            TestUtils.advanceTicks(platform.scaling.Scaling.waits(100), false)
            Assertions.assertFalse(item.isActive, "then it is gone")
        }
    }

    /** The stop's graves stand again at the next boot, and only then: a boot after one that ended without a save finds none. */
    @Test fun theGravesOfAStopAreReadOnce() {
        TestUtils.getMockPlayer("graveonce").use { p ->
            val data = core.ServerConstants.DATA_PATH; val store = core.ServerConstants.STORE_PATH
            val dir = java.nio.file.Files.createTempDirectory("graves").toFile()
            try {
                core.ServerConstants.DATA_PATH = dir.path; core.ServerConstants.STORE_PATH = java.io.File(dir, "serverstore").also { it.mkdirs() }.path
                GraveController.produceGrave(GraveType.MEM_PLAQUE).initialize(p, Location.create(3222, 3218, 0), arrayOf(Items.BRONZE_AXE_1351.asItem()))
                GraveController().save(); core.ServerStore().save()
                fun boot(): List<Int> {
                    GroundItemManager.getItems().filter { it.droppedBy(p) }.forEach { GroundItemManager.destroy(it) }
                    GraveController.activeGraves.remove(p.details.uid)?.clear(); core.ServerStore.fileMap.remove("active-graves")
                    core.ServerStore().parse(); GraveController().parse()
                    return GraveController.activeGraves[p.details.uid]?.getItems()?.map { it.id } ?: emptyList()
                }
                Assertions.assertEquals(listOf(Items.BRONZE_AXE_1351), boot())
                Assertions.assertEquals(emptyList<Int>(), boot())
            } finally {
                core.ServerConstants.DATA_PATH = data; core.ServerConstants.STORE_PATH = store; dir.deleteRecursively()
            }
        }
    }
}
