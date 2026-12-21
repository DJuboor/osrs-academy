package tests

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.Decoration
import content.skill.construction.HouseLocation
import core.game.node.scenery.Scenery
import content.skill.construction.HouseLastTeleport
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import content.skill.construction.PortalChamberPlugin
import content.skill.construction.PortalChamberDialogue
import core.cache.Cache
import core.cache.def.impl.SceneryDefinition
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import content.skill.construction.DirectPortal
import content.skill.construction.PortalNexus
import content.skill.construction.PortalNexusListener
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's portal nexus (content.skill.construction.PortalNexus) and Direct on the portals (content.skill.construction.DirectPortal). The cache must hold server/tools/cache's edits (`just cache-edit`). */
class PortalNexusTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            PortalNexusListener().defineListeners()
            DirectPortal().defineListeners()
            PortalChamberPlugin().newInstance(null)
            core.plugin.ClassScanner.definePlugin(PortalChamberDialogue()) // the test world doesn't load dialogue plugins
        }
    }

    /** A player in their own house (building mode) with a portal chamber at room 4,4; the house is taken down after, as PohRoomsTest's. */
    private fun <T> atHome(name: String, block: (MockPlayer, Room) -> T): T {
        val p = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER)
        val house = p.houseManager
        house.createNewHouseAt(HouseLocation.RIMMINGTON)
        val room = Room.create(p, RoomProperties.PORTAL_CHAMBER)
        house.rooms[0][4][4] = room
        house.enter(p, true)
        TestUtils.advanceTicks(3, false)
        try { return block(p, room) } finally {
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            for ((id, region) in RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === house.zone }) continue
                house.zone.unregisterRegion(id)
                RegionManager.removeRegion(id)
            }
        }
    }

    private fun MockPlayer.at(room: Room, x: Int, y: Int) = houseManager.houseRegion.baseLocation.transform(4 * 8 + x, 4 * 8 + y, 0)

    private fun runesFor(player: MockPlayer, d: PortalNexus.Destination) = d.runes.forEach { player.inventory.add(Item(it.id, it.amount)) }

    @Test fun theNexusLocsCarryOsrsModelsSwirlAndUpgrade() {
        for ((id, model) in listOf(PortalNexus.MARBLE to 45720, PortalNexus.GILDED to 45721, PortalNexus.CRYSTALLINE to 45722)) {
            val def = SceneryDefinition.forId(id)
            assertEquals(listOf(model), def.modelIds.toList())
            assertEquals(11156, def.animationId)
            assertEquals(listOf("Teleport", "Teleport Menu", "Configuration", if (id == PortalNexus.CRYSTALLINE) null else "Upgrade", "Remove"), def.options.toList())
        }
    }

    /** The swirl as the client tweens it (the short way round, frame to frame and from the last back to the first): no rotation jumps more than 22.5 degrees. */
    @Test fun theSwirlTurnsTheShortWayEveryFrameAndOnTheLoop() {
        val seq = java.nio.ByteBuffer.wrap(Cache.getIndexes()[20].getFileData(11156 ushr 7, 11156 and 0x7f))
        check(seq.get().toInt() == 2); seq.short
        check(seq.get().toInt() == 1)
        val n = seq.short.toInt()
        repeat(n) { seq.short }
        val files = List(n) { seq.short.toInt() and 0xffff }
        val base = Cache.getIndexes()[1].getFileData(2435, 0)
        val count = base[0].toInt() and 0xff
        fun smart(b: ByteArray, at: Int): Pair<Int, Int> = (b[at].toInt() and 0xff).let { if (it < 128) (it - 64) to at + 1 else (((it shl 8) or (b[at + 1].toInt() and 0xff)) - 49152) to at + 2 }
        /** Each rotation transform's x, y, z in 2048ths of a turn, as AnimFrame reads them. */
        fun rotations(file: Int): Map<Int, List<Int>> {
            val f = Cache.getIndexes()[0].getFileData(2724, file)
            val len = f[2].toInt() and 0xff
            var at = 3 + len
            val out = HashMap<Int, List<Int>>()
            for (t in 0 until len) {
                val flags = f[3 + t].toInt() and 0xff
                val xyz = (0..2).map { a -> if (flags and (1 shl a) == 0) 0 else smart(f, at).also { at = it.second }.first }
                if (base[1 + t].toInt() == 2) out[t] = xyz.map { ((it and 0xff) shl 3) + (it shr 8 and 7) }
            }
            return out
        }
        val frames = files.map(::rotations)
        val transforms = (0 until count).filter { base[1 + it].toInt() == 2 }
        for (i in frames.indices) for (t in transforms) for (a in 0..2) {
            val from = frames[i][t]?.get(a) ?: 0
            val to = frames[(i + 1) % n][t]?.get(a) ?: 0
            val step = Math.floorMod(to - from, 2048).let { minOf(it, 2048 - it) }
            assertTrue(step <= 128, "frame $i to ${(i + 1) % n}, transform $t axis $a: $from to $to")
        }
    }

    @Test fun theDestinationsAreOsrsNexusTeleportsWithNoJewellery() {
        val names = PortalNexus.DESTINATIONS.map { it.name }
        assertTrue(listOf("Varrock", "Draynor Manor", "Barrows", "Kharyrll", "Lunar Isle", "Marim").all { it in names })
        assertTrue(listOf("Edgeville", "Karamja", "Burthorpe", "Champions' Guild").none { it in names }, names.toString())
        // OSRS's 1,000 casts: Varrock is 1,000 law, 1,000 fire, 3,000 air
        assertEquals(mapOf(Items.LAW_RUNE_563 to 1000, Items.FIRE_RUNE_554 to 1000, Items.AIR_RUNE_556 to 3000),
            PortalNexus.byId(1)!!.runes.associate { it.id to it.amount })
    }

    @Test fun lastDestinationRechecksSlotsAndDoesNotChangeTheDefault() {
        TestUtils.getMockPlayer("nexusrepeat").use { p ->
            p.skills.setStaticLevel(Skills.MAGIC, 99)
            for (id in listOf(1, 2, 3, 4, 21)) {
                val d = PortalNexus.byId(id)!!
                runesFor(p, d)
                assertTrue(PortalNexus.add(p, PortalNexus.GILDED, d))
            }
            val default = PortalNexus.leftClick(p, PortalNexus.GILDED)
            PortalNexus.openMenu(p, PortalNexus.GILDED)
            PortalNexus.click(p, PortalNexus.ROW + 4)
            TestUtils.advanceTicks(14, false)
            assertEquals(null, PortalNexus.last(p, PortalNexus.MARBLE))
            assertEquals(21, PortalNexus.last(p, PortalNexus.CRYSTALLINE)?.id)
            assertEquals(default, PortalNexus.leftClick(p, PortalNexus.GILDED))
            assertEquals(21, core.api.getVarp(p, HouseLastTeleport.VARP))
            p.teleport(Location.create(3222, 3218, 0))
            TestUtils.advanceTicks(2, false)
            val nexus = Scenery(PortalNexus.GILDED, p.location)
            assertTrue(HouseLastTeleport.travel(p, nexus)) // the menu's Last-destination
            TestUtils.advanceTicks(14, false)
            assertTrue(p.location.withinDistance(PortalNexus.byId(21)!!.location, 3), p.location.toString())
            assertFalse(HouseLastTeleport.travel(p, Scenery(13641, p.location)))
            PortalNexus.remove(p, PortalNexus.byId(21)!!)
            assertEquals(0, core.api.getVarp(p, HouseLastTeleport.VARP))
            assertFalse(HouseLastTeleport.travel(p, nexus))
        }
    }

    @Test fun addingPaysTheRunesOnceAndTheTierCapsTheSlots() {
        TestUtils.getMockPlayer("nexuspayer").use { player ->
            player.skills.setStaticLevel(Skills.MAGIC, 99)
            val (varrock, lumbridge, falador, camelot, draynor) = listOf(1, 2, 3, 4, 21).map { PortalNexus.byId(it)!! }
            assertFalse(PortalNexus.add(player, PortalNexus.MARBLE, varrock)) // no runes
            runesFor(player, varrock)
            assertTrue(PortalNexus.add(player, PortalNexus.MARBLE, varrock))
            assertEquals(0, player.inventory.getAmount(Items.LAW_RUNE_563))
            for (d in listOf(lumbridge, falador, camelot)) { runesFor(player, d); assertTrue(PortalNexus.add(player, PortalNexus.MARBLE, d)) }
            runesFor(player, draynor)
            assertFalse(PortalNexus.add(player, PortalNexus.MARBLE, draynor)) // marble holds 4
            assertTrue(PortalNexus.add(player, PortalNexus.GILDED, draynor)) // gilded 8
            assertEquals(listOf("Varrock", "Lumbridge", "Falador", "Camelot", "Draynor Manor"), PortalNexus.slots(player, PortalNexus.GILDED).map { it.name })
            // taken out, it costs again to put back
            PortalNexus.remove(player, lumbridge)
            assertFalse(PortalNexus.add(player, PortalNexus.GILDED, lumbridge))
            // the Magic level is the unboosted one
            player.skills.setStaticLevel(Skills.MAGIC, 30)
            player.skills.setLevel(Skills.MAGIC, 99)
            runesFor(player, lumbridge)
            assertFalse(PortalNexus.add(player, PortalNexus.GILDED, lumbridge))
        }
    }

    @Test fun theTeleportMenuSendsTheSlotsAndARowTeleports() {
        TestUtils.getMockPlayer("nexususer").use { player ->
            player.skills.setStaticLevel(Skills.MAGIC, 40)
            for (id in listOf(1, 3)) PortalNexus.byId(id)!!.let { runesFor(player, it); PortalNexus.add(player, PortalNexus.MARBLE, it) }
            player.location = Location.create(3222, 3218, 0)
            PortalNexus.openMenu(player, PortalNexus.MARBLE)
            val data = PortalNexus.data(player).split("|")
            assertEquals(listOf("T", "45720", "4", "Varrock"), data.take(4))
            assertEquals("27~Varrock,33~Falador", data[8])
            assertTrue("30~Lumbridge" in data[7] && "Camelot" !in data[7]) // Lumbridge can be added at 40 Magic, Camelot can't
            PortalNexus.click(player, PortalNexus.ROW + 1) // Falador, key 2
            TestUtils.advanceTicks(10, false)
            assertEquals(Location.create(2965, 3378, 0), player.location)
        }
    }

    @Test fun configurationAddsAfterConfirmAndSetsTheLeftClick() {
        TestUtils.getMockPlayer("nexusconfig").use { player ->
            player.skills.setStaticLevel(Skills.MAGIC, 40)
            PortalNexus.openConfig(player, PortalNexus.MARBLE)
            val lumbridge = PortalNexus.byId(2)!!
            runesFor(player, lumbridge)
            val at = PortalNexus.available(player).indexOf(lumbridge)
            PortalNexus.click(player, PortalNexus.AVAILABLE + at)
            PortalNexus.click(player, PortalNexus.ADD)
            assertTrue(PortalNexus.data(player).split("|")[6].startsWith("add:563*1000"))
            assertTrue(PortalNexus.slots(player, PortalNexus.MARBLE).isEmpty()) // nothing paid before Confirm
            PortalNexus.click(player, PortalNexus.CONFIRM)
            assertEquals(listOf(lumbridge), PortalNexus.slots(player, PortalNexus.MARBLE))
            PortalNexus.click(player, PortalNexus.SLOT)
            PortalNexus.click(player, PortalNexus.LEFT_CLICK)
            assertEquals(lumbridge, PortalNexus.leftClick(player, PortalNexus.MARBLE))
        }
    }

    /** At 72 Magic Barrows (83) was missing from the available list without a word, as if lost. */
    @Test fun configurationSaysWhatIsLockedAndWhy() {
        TestUtils.getMockPlayer("nexuslocked").use { player ->
            player.skills.setStaticLevel(Skills.MAGIC, 72)
            assertTrue(PortalNexus.byId(29)!! !in PortalNexus.available(player))
            val note = PortalNexus.lockedNote(player)!!
            assertTrue("Barrows (level 83 Magic" in note, note)
            assertFalse("Varrock" in note, note)
            player.skills.setStaticLevel(Skills.MAGIC, 99)
            assertTrue("Barrows (its quest)" in PortalNexus.lockedNote(player)!!) // the mock has no Priest in Peril
        }
    }

    @Test fun upgradingKeepsTheDestinationsAndRaisesTheCap() = atHome("nexusupgrade") { player, room ->
        player.skills.setStaticLevel(Skills.CONSTRUCTION, 82)
        player.skills.setStaticLevel(Skills.MAGIC, 99)
        val hotspot = room.getHotspot(BuildHotspot.TELEPORT_FOCUS)
        val at = player.at(room, 3, 3)
        BuildingUtils.buildDecoration(player, hotspot, Decoration.MARBLE_PORTAL_NEXUS, RegionManager.getObject(at)!!, true, true)
        TestUtils.advanceTicks(5, false)
        assertEquals(PortalNexus.MARBLE, RegionManager.getObject(at)!!.id)
        for (id in listOf(1, 2, 3, 4)) PortalNexus.byId(id)!!.let { runesFor(player, it); PortalNexus.add(player, PortalNexus.MARBLE, it) }
        player.inventory.add(Item(Items.MARBLE_BLOCK_8786, 4), Item(Items.GOLD_LEAF_8784, 2), Item(Items.HAMMER_2347), Item(Items.SAW_8794))

        PortalNexus.upgrade(player, RegionManager.getObject(at)!!) // the Upgrade option's handler
        TestUtils.advanceTicks(5, false)

        assertEquals(PortalNexus.GILDED, RegionManager.getObject(at)!!.id)
        assertEquals(Decoration.GILDED_PORTAL_NEXUS, hotspot.hotspot.decorations[hotspot.decorationIndex])
        assertEquals(0, player.inventory.getAmount(Items.GOLD_LEAF_8784))
        assertEquals(4, PortalNexus.slots(player, PortalNexus.GILDED).size)
        val draynor = PortalNexus.byId(21)!!
        runesFor(player, draynor)
        assertTrue(PortalNexus.add(player, PortalNexus.GILDED, draynor))
    }

    @Test fun aPortalIsDirectedFromItself() = atHome("nexusportal") { player, room ->
        assertEquals("Direct", SceneryDefinition.forId(13636).options[1])
        val hotspot = room.getHotspot(BuildHotspot.PORTAL1)
        val frameAt = player.at(room, hotspot.chunkX, hotspot.chunkY)
        BuildingUtils.buildDecoration(player, hotspot, Decoration.TEAK_PORTAL, RegionManager.getObject(frameAt)!!, true, true)
        TestUtils.advanceTicks(5, false)
        player.inventory.add(Item(Items.FIRE_RUNE_554, 100), Item(Items.AIR_RUNE_556, 300), Item(Items.LAW_RUNE_563, 100))
        player.location = player.at(room, 3, 2) // in the chamber: directing works on the room the player stands in

        DirectPortal().direct(player, RegionManager.getObject(frameAt)!!) // the Direct option's handler
        player.dialogueInterpreter.handle(228, 2) // Varrock Portal
        TestUtils.advanceTicks(3, false)

        assertEquals(Decoration.TEAK_VARROCK_PORTAL, hotspot.hotspot.decorations[hotspot.decorationIndex])
        assertEquals(0, player.inventory.getAmount(Items.LAW_RUNE_563))
    }
}
