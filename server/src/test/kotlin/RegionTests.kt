import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import core.net.packet.out.BuildDynamicScene
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class RegionTests {
    companion object {
        init {TestUtils.preTestSetup();}
    }

    @Test fun testRegionLoad() {
        val region = RegionManager.forId(12850)
        Region.load(region)
        Assertions.assertNotEquals(0, region.objectCount, "Region has no objects! (Failed to parse?)")
    }

    @Test fun shouldHaveDifferentIdForDynamicCopy() {
        val region = RegionManager.forId(12850)
        val dynamic = DynamicRegion.create(12850)
        Assertions.assertNotEquals(region.regionId, (dynamic.x shl 8) or dynamic.y)
    }

    @Test fun dynamicRegionCreationShouldNotReplaceOriginal() {
        val region = RegionManager.forId(12850)
        val dynamic = DynamicRegion.create(12850)
        Assertions.assertEquals(false, RegionManager.forId(12850) is DynamicRegion)
    }

    @Test fun testDynamicRegionHasSameObjects() {
        val base = RegionManager.forId(12850)
        Region.load(base)
        val dynamic = DynamicRegion.create(12850)
        Region.load(dynamic)

        Assertions.assertEquals(true, dynamic.objectCount > 0, "Dynamic and standard have differing object counts!")
    }

    @Test fun testObjectExistsInStandardRegion() {
        val base = RegionManager.forId(12850)
        Region.load(base)

        val targetLoc = base.baseLocation.transform(23, 17, 0) //location of a bush
        Assertions.assertEquals(36782, RegionManager.getObject(targetLoc)?.id ?: -1, "Object does not exist at expected location!")
    }

    @Test fun testObjectExistsInDynamicRegion() {
        val base = RegionManager.forId(12850)
        val dynamic = DynamicRegion.create(12850)
        Region.load(base)
        Region.load(dynamic)

        val targetLoc = dynamic.baseLocation.transform(23, 17, 0)
        Assertions.assertEquals(36782, RegionManager.getObject(targetLoc)?.id ?: -1, "Object does not exist at expected location!")
    }

    @Test fun testObjectExistsInCopiedChunk() {
        val base = RegionManager.forId(12850)
        val dynamic = DynamicRegion.create(12851)
        Region.load(base)
        Region.load(dynamic)
        val targetLoc = dynamic.baseLocation.transform(23, 17, 0)
        Assertions.assertEquals(null, RegionManager.getObject(targetLoc), "Object exists pre-copy?")
        val replacement = base.getChunks()[2][2][0]
        dynamic.replaceChunk(0, 2, 2, replacement.copy(), base)
        Assertions.assertEquals(36782, RegionManager.getObject(targetLoc)?.id ?: -1, "Object does not exist at expected location!")
    }

    @Test fun testObjectExistsInCopiedChunkUsingBuildFlag() {
        val base = RegionManager.forId(12850)
        val dynamic = DynamicRegion.create(12851)
        Region.load(base, true)
        Region.load(dynamic, true)
        val targetLoc = dynamic.baseLocation.transform(23, 17, 0)
        Assertions.assertEquals(null, RegionManager.getObject(targetLoc), "Object exists pre-copy?")
        val replacement = base.getChunks()[2][2][0]
        dynamic.replaceChunk(0, 2, 2, replacement.copy(), base)
        Assertions.assertEquals(36782, RegionManager.getObject(targetLoc)?.id ?: -1, "Object does not exist at expected location!")
    }

    @Test fun testObjectExistsInCopiedChunkCopiedIntoBlankRegion() {
        val base = RegionManager.forId(12850)
        val borders = DynamicRegion.reserveArea(8,8)
        val dynamic = DynamicRegion(-1, borders.southWestX shr 6, borders.southWestY shr 6)
        dynamic.borders = borders
        RegionManager.addRegion(dynamic.id, dynamic)
        val targetLoc = dynamic.baseLocation.transform(23, 17, 0)
        val replacement = base.getChunks()[2][2][0]
        dynamic.replaceChunk(0, 2, 2, replacement.copy(), base)
        Assertions.assertEquals(36782, RegionManager.getObject(targetLoc)?.id ?: -1, "Object does not exist at expected location!")
    }

    @Test fun testObjectExistsInCopiedChunkInLinkedRegion() {
        val base = DynamicRegion.create(12850)
        val borders = DynamicRegion.reserveArea(8,8)
        val dynamic = DynamicRegion(-1, borders.southWestX shr 6, borders.southWestY shr 6)
        dynamic.borders = borders
        RegionManager.addRegion(dynamic.id, dynamic)
        val targetLoc = dynamic.baseLocation.transform(23, 17, 0)
        val replacement = base.getChunks()[2][2][0]
        dynamic.replaceChunk(0, 2, 2, replacement.copy(), base)
        base.link(dynamic)
        Assertions.assertEquals(36782, RegionManager.getObject(targetLoc)?.id ?: -1, "Object does not exist at expected location!")
    }

    @Test fun aNewAreaMissesAReservedOneItCrosses() {
        // a tall reservation the first wide candidate crosses with no corner of either inside the other
        @Suppress("UNCHECKED_CAST")
        val reserved = DynamicRegion::class.java.getDeclaredField("RESERVED_AREAS").apply { isAccessible = true }.get(null) as MutableList<core.game.world.map.zone.ZoneBorders>
        val saved = ArrayList(reserved)
        reserved.clear()
        try {
            val tall = core.game.world.map.zone.ZoneBorders(64, 0, 128, 192)
            reserved.add(tall)
            val wide = DynamicRegion.findZoneBorders(24, 8)
            val crosses = wide.southWestX <= tall.northEastX && wide.northEastX >= tall.southWestX &&
                wide.southWestY <= tall.northEastY && wide.northEastY >= tall.southWestY
            Assertions.assertFalse(crosses, "$wide overlaps the reserved $tall")
        } finally {
            reserved.clear()
            reserved.addAll(saved)
        }
    }

    @Test fun copiesPastTheOldCapHaveFreeRegionsOfTheirOwnAndFreedOnesAreReused() {
        // RL boss worlds broke past about 850 copies: copies were laid out in rows of 15 regions from the map's corner, and
        // past row 255 a region id's 8 bits of y ran into the next column's, so a copy's tiles were another's
        @Suppress("UNCHECKED_CAST")
        val reserved = DynamicRegion::class.java.getDeclaredField("RESERVED_AREAS").apply { isAccessible = true }.get(null) as MutableList<core.game.world.map.zone.ZoneBorders>
        val saved = ArrayList(reserved)
        reserved.clear()
        try {
            val areas = List(2000) { DynamicRegion.reserveArea(8, 8) }
            val regions = HashSet<Int>()
            for (b in areas) {
                val x = b.southWestX shr 6; val y = b.southWestY shr 6
                Assertions.assertTrue(x in 0..127 && y in 0..255, "$b lies past the regions an id can name")
                Assertions.assertTrue(regions.add(x shl 8 or y), "$b shares its region")
            }
            val maps = core.cache.Cache.getIndexes()[5]
            for (id in regions) {
                val x = id shr 8; val y = id and 0xFF
                for (nx in x - 1..x + 1) for (ny in y - 1..y + 1) {
                    if (nx == x && ny == y) continue
                    Assertions.assertFalse((nx shl 8 or ny) in regions, "copies at ($x, $y) and ($nx, $ny) touch")
                    Assertions.assertTrue(maps.getArchiveId("m${nx}_$ny") < 0, "the copy at ($x, $y) touches the map")
                }
                Assertions.assertTrue(maps.getArchiveId("m${x}_$y") < 0, "the copy at ($x, $y) lies on the map")
            }
            // a copy made past the cap holds its source's map, and one made after it is freed takes its place
            var at: Int? = null
            repeat(3) {
                val copy = DynamicRegion.create(12850)
                Region.load(copy)
                Assertions.assertEquals(36782, RegionManager.getObject(copy.baseLocation.transform(23, 17, 0))?.id ?: -1)
                Assertions.assertEquals(at ?: copy.id, copy.id, "a freed copy's place is used again")
                at = copy.id
                Assertions.assertTrue(copy.flagInactive(true))
            }
        } finally {
            reserved.clear()
            reserved.addAll(saved)
        }
    }

    /** A house or a boss's lair is drawn alone: a copy left in the region beside it (freed, its region still cached) is not sent. */
    @Test fun anInstanceIsSentWithoutTheCopiesBesideIt() {
        val own = DynamicRegion.create(12850)
        val beside = DynamicRegion.copy(12850, Location.create((own.x - 1) shl 6, own.y shl 6, 0))
        beside.borders = ZoneBorders((own.x - 1) shl 6, own.y shl 6, own.x shl 6, (own.y + 1) shl 6)
        try {
            val chunks = BuildDynamicScene.chunks(own.baseLocation.transform(4, 30, 0))
            // the build area starts six chunks west of the player's: its first six columns are the region beside
            for (x in 0 until 6) for (y in 0 until 13) Assertions.assertNull(chunks[x][y][0], "chunk ($x, $y) of the copy beside was sent")
            Assertions.assertNotNull(chunks[6][6][0], "the player's own chunk")
        } finally {
            RegionManager.removeRegion(beside.id)
        }
    }
}
