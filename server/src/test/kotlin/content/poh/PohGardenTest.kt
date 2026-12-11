package content.poh

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.Decoration
import content.skill.construction.HouseLocation
import content.skill.construction.HouseManager
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

import content.skill.construction.AchievementGallery
import content.skill.construction.AchievementGalleryListener
import content.skill.construction.GardenTeleports
import content.skill.construction.GardenTeleportsListener
import content.skill.construction.Menagerie
import content.skill.construction.MenagerieListener
import content.skill.construction.MountedDigsitePendant
import content.skill.construction.MountedDigsitePendantListener
import content.skill.construction.Poh
import content.skill.construction.RejuvenationPool
import content.skill.construction.RejuvenationPoolListener
import content.skill.construction.SpellbookAltars
import content.skill.construction.SpellbookAltarsListener
import content.skill.construction.Tiers
/**
 * OSRS's superior garden, achievement gallery and menagerie rooms and their pieces. The cache must hold server/tools/cache's
 * NEW_LOCS and ROOM_CHUNKS (`just cache-edit`).
 */
class PohGardenTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            RejuvenationPoolListener().defineListeners() // the test world loads no listeners
            GardenTeleportsListener().defineListeners()
            SpellbookAltarsListener().defineListeners()
            MountedDigsitePendantListener().defineListeners()
            AchievementGalleryListener().defineListeners()
            MenagerieListener().defineListeners()
        }
    }

    /** A regular player at [level] Construction standing in their own house, in building mode, with [props] at room 4,4; the house is taken down after. */
    private fun <T> atHome(name: String, props: RoomProperties, level: Int, decorate: (Room) -> Unit = {}, building: Boolean = true, block: (MockPlayer, HouseManager) -> T): T {
        val p = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER)
        try {
            p.skills.setStaticLevel(Skills.CONSTRUCTION, level)
            p.skills.setLevel(Skills.CONSTRUCTION, level)
            val h = p.houseManager
            h.createNewHouseAt(HouseLocation.RIMMINGTON)
            h.rooms[0][4][4] = Room.create(p, props).also { it.rotation = Direction.NORTH; decorate(it) }
            h.enter(p, building)
            TestUtils.advanceTicks(3, false)
            p.inventory.add(Item(Items.HAMMER_2347), Item(Items.SAW_8794))
            return block(p, h)
        } finally {
            HouseManager.leave(p) // out of the house first: the house zone's logout listener removes itself mid-logout
            TestUtils.advanceTicks(3, false)
            core.api.clearLogoutListener(p, "houselogout")
            p.close()
            val h = p.houseManager
            for ((id, region) in RegionManager.regionCache.entries.toList()) {
                if (region.regionZones.none { it.zone === h.zone }) continue
                h.zone.unregisterRegion(id)
                RegionManager.removeRegion(id)
            }
        }
    }

    /**
     * Every skill at 99 (Construction too) and every quest done: the test world registers the quests,
     * so a quest requirement asks for the quest itself.
     */
    private fun meetsQuestRequirements(p: Player) {
        for (quest in core.game.node.entity.player.link.quest.QuestRepository.getQuests().values) p.questRepository.setStageNonmonotonic(quest, 100)
        p.questRepository.syncPoints()
        for (skill in 0 until Skills.NUM_SKILLS) {
            p.skills.setStaticLevel(skill, 99)
            p.skills.setLevel(skill, 99)
        }
    }

    /** The scenery at room 4,4's tile [x], [y]: a piece or its space, not the floor (type 22) under it. */
    private fun at(h: HouseManager, x: Int, y: Int): Scenery {
        val l = h.houseRegion.baseLocation.transform(32 + x, 32 + y, 0)
        return listOf(10, 11, 4, 5, 0, 1, 2, 3).firstNotNullOfOrNull { RegionManager.getObject(l.x, l.y, 0, -1, it) }
            ?: error("nothing at $x,$y in ${h.rooms[0][4][4].properties}")
    }

    private fun build(p: Player, h: HouseManager, space: Scenery, deco: Decoration) {
        BuildingUtils.buildDecoration(p, h.getHotspot(space), deco, space)
        TestUtils.advanceTicks(5, false)
    }

    private fun use(p: Player, piece: Scenery, option: String, ticks: Int = 8) {
        p.location = piece.location.transform(0, -1, 0)
        assertTrue(InteractionListeners.run(piece.id, IntType.SCENERY, option, p, piece), "no $option on ${piece.id}")
        TestUtils.advanceTicks(ticks, false)
    }

    @Test fun superiorGardenRoomHasOsrsSpacesAndItsPoolsBuildDirectlyOrUpgrade() {
        atHome("pohsupgarden", RoomProperties.SUPERIOR_GARDEN, 90) { p, h ->
            assertEquals(65, RoomProperties.SUPERIOR_GARDEN.level)
            assertEquals(75000, RoomProperties.SUPERIOR_GARDEN.cost)
            // the template: OSRS's spaces where OSRS's template has them, the benches two tiles long
            assertEquals(BuildHotspot.POOL_SPACE.getObjectId(h.style), at(h, 6, 0).id)
            assertEquals(BuildHotspot.GARDEN_TELEPORT.getObjectId(h.style), at(h, 3, 3).id)
            assertEquals(BuildHotspot.TOPIARY.getObjectId(h.style), at(h, 0, 6).id)
            // a two-tile space is one scenery, found on its first tile (its second holds the fence's space)
            for ((x, y) in listOf(0 to 1, 1 to 0)) assertEquals(BuildHotspot.GARDEN_SEATING.getObjectId(h.style), at(h, x, y).id, "seating at $x,$y")
            assertEquals(2, at(h, 0, 1).definition.let { maxOf(it.sizeX, it.sizeY) })
            p.inventory.add(Item(Items.MARBLE_BLOCK_8786, 3), Item(Items.ONYX_6573), Item(Items.FIRE_RUNE_554, 250), Item(Items.LAVA_RUNE_4699, 500))
            build(p, h, at(h, 0, 1), Decoration.OBSIDIAN_DECORATIVE_BENCH)
            assertEquals(Decoration.OBSIDIAN_DECORATIVE_BENCH.objectId, at(h, 0, 1).id)
            assertEquals(RejuvenationPool.POOLS.let { t -> (0..4).map { t.first + it } }, BuildHotspot.POOL_SPACE.decorations.map { it.objectId })

            // Revitalisation straight onto the empty space, for the Restoration pool's materials and its own
            RejuvenationPool.POOLS.cumulative(1).forEach { p.inventory.add(Item(it.id, it.amount)) }
            var xp = p.skills.getExperience(Skills.CONSTRUCTION)
            build(p, h, at(h, 6, 0), Decoration.REVITALISATION_POOL)
            assertEquals(Decoration.REVITALISATION_POOL.objectId, at(h, 6, 0).id)
            assertEquals(706.0 + 850.0, p.skills.getExperience(Skills.CONSTRUCTION) - xp, 1e-6)

            // Upgrade opens the pool space's menu over the pool; the fancy pool costs the rejuvenation and fancy steps alone
            use(p, at(h, 6, 0), "upgrade", 4)
            assertEquals(at(h, 6, 0), core.api.getAttribute<Scenery?>(p, content.skill.construction.ConstructionInterface.ATTRIBUTE_HOTSPOT_OBJ, null))
            RejuvenationPool.POOLS.upgradeCost(1, 3).forEach { p.inventory.add(Item(it.id, it.amount)) }
            xp = p.skills.getExperience(Skills.CONSTRUCTION)
            assertTrue(Tiers.pick(p, at(h, 6, 0), Decoration.FANCY_REJUVENATION_POOL))
            TestUtils.advanceTicks(5, false)
            assertEquals(Decoration.FANCY_REJUVENATION_POOL.objectId, at(h, 6, 0).id)
            assertEquals(900.0 + 1950.0, p.skills.getExperience(Skills.CONSTRUCTION) - xp, 1e-6)
            assertEquals(0, p.inventory.getAmount(Items.SUPER_RESTORE4_3024) + p.inventory.getAmount(Items.PRAYER_POTION4_2434))

            h.toggleBuildingMode(p, false)
            TestUtils.advanceTicks(3, false)
            p.settings.setSpecialEnergy(0)
            p.skills.prayerPoints = 0.0
            p.skills.setLevel(Skills.ATTACK, 1)
            use(p, at(h, 6, 0), "drink")
            assertEquals(100, p.settings.specialEnergy)
            assertEquals(p.skills.getStaticLevel(Skills.PRAYER).toDouble(), p.skills.prayerPoints, 1e-6)
            assertEquals(p.skills.getStaticLevel(Skills.ATTACK), p.skills.getLevel(Skills.ATTACK))
        }
    }

    @Test fun teleportSpaceListsEachTeleportAndTheFairyRingGoesToZanaris() {
        atHome("pohring", RoomProperties.SUPERIOR_GARDEN, 95) { p, h ->
            meetsQuestRequirements(p) // Fairy Tale I and II's, the fairy enchantment's stand-in
            assertEquals(listOf(Decoration.SPIRIT_TREE, Decoration.WILDERNESS_OBELISK, Decoration.FAIRY_RING, Decoration.SPIRIT_TREE_FAIRY_RING),
                BuildHotspot.GARDEN_TELEPORT.decorations.toList())
            p.inventory.add(Item(Items.SPIRIT_SAPLING_5375), Item(Items.MUSHROOM_6004, 10), Item(BuildingUtils.WATERING_CAN))
            val farming = p.skills.getExperience(Skills.FARMING)
            build(p, h, at(h, 3, 3), Decoration.SPIRIT_TREE_FAIRY_RING)
            assertEquals(GardenTeleports.COMBINED, at(h, 3, 3).id)
            assertEquals(Decoration.SPIRIT_TREE_FAIRY_RING.experience.toDouble(), p.skills.getExperience(Skills.FARMING) - farming, 1e-6)

            h.toggleBuildingMode(p, false)
            TestUtils.advanceTicks(3, false)
            p.equipment.replace(Item(Items.DRAMEN_STAFF_772), core.api.EquipmentSlot.WEAPON.ordinal)
            use(p, at(h, 3, 3), "ring-zanaris", 12)
            assertEquals(Location.create(2412, 4434, 0), p.location)
        }
    }

    @Test fun movedPiecesLeaveTheOldSpacesTheir530Lists() {
        assertEquals(listOf(Decoration.PORTAL, Decoration.GAZEBO, Decoration.DUNGEON_ENTRANCE, Decoration.SMALL_FOUNTAIN, Decoration.LARGE_FOUNTAIN, Decoration.POSH_FOUNTAIN),
            BuildHotspot.CENTREPIECE_2.decorations.toList())
        assertEquals(listOf(Decoration.PORTAL, Decoration.ROCK, Decoration.POND, Decoration.IMP_STATUE, Decoration.SMALL_OBELISK, Decoration.DUNGEON_ENTRANCE),
            BuildHotspot.CENTREPIECE_1.decorations.toList())
        assertEquals(listOf(Decoration.CRYSTAL_BALL, Decoration.ELEMENTAL_SPHERE, Decoration.CRYSTAL_OF_POWER), BuildHotspot.CRYSTAL_BALL.decorations.toList())
        assertEquals(listOf(Decoration.ANTIDRAGON_SHIELD, Decoration.AMULET_OF_GLORY, Decoration.CAPE_OF_LEGENDS), BuildHotspot.GUILD_TROPHY.decorations.toList())
        assertEquals(listOf(Decoration.OAK_TOY_BOX, Decoration.TEAK_TOY_BOX, Decoration.MAHOGANY_TOY_BOX), BuildHotspot.TOY_BOX.decorations.toList())
        // a house saved with a pool on the formal garden's centrepiece (index 6 on) or a cape hanger on the toy box
        // space (index 3) loads with the space empty
        val p = TestUtils.getMockPlayer("poholdsave")
        val json = org.json.simple.parser.JSONParser().parse("""{"location":"0","style":"0","rooms":[{"z":0,"x":4,"y":4,"properties":"${RoomProperties.FORMAL_GARDEN.ordinal}","rotation":"0","hotspots":[{"hotspotIndex":"0","decorationIndex":"8"}]},
            {"z":0,"x":5,"y":4,"properties":"${RoomProperties.COSTUME_ROOM.ordinal}","rotation":"0","hotspots":[{"hotspotIndex":"${RoomProperties.COSTUME_ROOM.hotspots.indexOfFirst { it.hotspot == BuildHotspot.TOY_BOX }}","decorationIndex":"3"}]}]}""") as org.json.simple.JSONObject
        p.houseManager.parse(json)
        assertEquals(-1, p.houseManager.rooms[0][4][4].hotspots[0].decorationIndex)
        assertEquals(-1, p.houseManager.rooms[0][5][4].getHotspot(BuildHotspot.TOY_BOX).decorationIndex)
        p.close()
    }

    @Test fun aSavedAchievementGalleryLoadsItsPiecesOnTheSameSpaces() {
        // the gallery's hotspots and their pieces keep their indices: a gallery saved before its spaces moved to OSRS's places
        val saved = listOf(0 to 2, 1 to 1, 2 to 0, 3 to 0, 4 to 0, 5 to 0) // occult altar, fancy box, boss lair, coins, quest list, pendant
        val p = TestUtils.getMockPlayer("pohgallerysave")
        val spots = saved.joinToString(",") { (h, d) -> """{"hotspotIndex":"$h","decorationIndex":"$d"}""" }
        // beside the garden's portal to the west, entered once by its west door: turned so a door of OSRS's meets the garden
        p.houseManager.parse(org.json.simple.parser.JSONParser().parse("""{"location":"0","style":"0","rooms":[
            {"z":0,"x":4,"y":4,"properties":"${RoomProperties.GARDEN.ordinal}","rotation":"0","hotspots":[{"hotspotIndex":"0","decorationIndex":"0"}]},
            {"z":0,"x":5,"y":4,"properties":"${RoomProperties.ACHIEVEMENT_GALLERY.ordinal}","rotation":"0","hotspots":[$spots]}]}""") as org.json.simple.JSONObject)
        val gallery = p.houseManager.rooms[0][5][4]
        val built = gallery.hotspots.filter { it.decorationIndex >= 0 }.map { it.hotspot.decorations[it.decorationIndex] }
        assertEquals(listOf(Decoration.OCCULT_ALTAR, Decoration.FANCY_JEWELLERY_BOX, Decoration.BOSS_LAIR_DISPLAY, Decoration.MOUNTED_COINS, Decoration.QUEST_LIST, Decoration.MOUNTED_DIGSITE_PENDANT), built)
        assertTrue(gallery.exits[2], "a door west, to the garden")
        p.close()
    }

    @Test fun achievementGalleryHasOsrsSpacesWhereOsrsHasThem() {
        atHome("pohgallerylayout", RoomProperties.ACHIEVEMENT_GALLERY, 90) { _, h ->
            // OSRS's gallery chunk (its region 7535): each space's tile and facing, doors north and south only
            val spaces = listOf(Triple(BuildHotspot.ADVENTURE_LOG_SPACE, 0 to 0, 3), Triple(BuildHotspot.QUEST_LIST_SPACE, 0 to 3, 0),
                Triple(BuildHotspot.BOSS_LAIR, 0 to 5, 3), Triple(BuildHotspot.JEWELLERY_BOX_SPACE, 6 to 1, 1),
                Triple(BuildHotspot.GALLERY_ALTAR, 6 to 3, 1), Triple(BuildHotspot.GALLERY_DISPLAY, 6 to 6, 1))
            for ((space, at, rotation) in spaces) {
                val loc = at(h, at.first, at.second)
                assertEquals(space.getObjectId(h.style) to rotation, loc.id to loc.rotation, "$space at $at")
            }
            assertEquals(listOf(false, true, false, true), h.rooms[0][4][4].exits.toList()) // east, south, west, north
        }
    }

    @Test fun superiorGardenAndMenagerieSavedBeforeTheirOsrsLayoutsLoad() {
        // the earlier superior garden: pool 0, teleport 1, topiary 2, seats 3 and 4, fence 5-24, then its 20 hedges (44 the last);
        // the earlier, indoor menagerie: house 0, feeder 1, windows 2-9
        val p = TestUtils.getMockPlayer("pohlayoutsave")
        fun hotspots(vararg spots: Pair<Int, Int>) = spots.joinToString(",") { (i, d) -> """{"hotspotIndex":"$i","decorationIndex":"$d"}""" }
        val json = org.json.simple.parser.JSONParser().parse("""{"location":"0","style":"0","rooms":[
            {"z":0,"x":4,"y":4,"properties":"${RoomProperties.SUPERIOR_GARDEN.ordinal}","rotation":"0","hotspots":[${hotspots(0 to 4, 1 to 2, 2 to 0, 3 to 3, 4 to 1, 5 to 6, 44 to 5)}]},
            {"z":0,"x":5,"y":4,"properties":"${RoomProperties.MENAGERIE.ordinal}","rotation":"0","hotspots":[${hotspots(0 to 5, 1 to 2, 9 to 0)}]},
            {"z":1,"x":5,"y":4,"properties":"${RoomProperties.ROOF_2_EXIT.ordinal}","rotation":"0","hotspots":[]}]}""") as org.json.simple.JSONObject
        p.houseManager.parse(json)
        val garden = p.houseManager.rooms[0][4][4]
        fun built(r: Room, spot: BuildHotspot) = r.hotspots.filter { it.hotspot == spot && it.decorationIndex >= 0 }.map { it.hotspot.decorations[it.decorationIndex] }
        assertEquals(listOf(Decoration.ORNATE_REJUVENATION_POOL), built(garden, BuildHotspot.POOL_SPACE))
        assertEquals(listOf(Decoration.FAIRY_RING), built(garden, BuildHotspot.GARDEN_TELEPORT))
        assertEquals(listOf(Decoration.TOPIARY_BUSH), built(garden, BuildHotspot.TOPIARY))
        assertEquals(listOf(Decoration.OBSIDIAN_DECORATIVE_BENCH, Decoration.GNOME_BENCH), built(garden, BuildHotspot.GARDEN_SEATING))
        assertEquals(Decoration.MARBLE_WALL, built(garden, BuildHotspot.FENCING).first())
        assertTrue(garden.hotspots.filter { it.hotspot.name.startsWith("HEDGE") }.all { it.hotspot.decorations[it.decorationIndex].name.startsWith("TALL_FANCY_HEDGE") })
        val menagerie = p.houseManager.rooms[0][5][4]
        assertEquals(listOf(Decoration.NATURE_PET_HOUSE), built(menagerie, BuildHotspot.PET_HOUSE_SPACE))
        assertEquals(listOf(Decoration.MAHOGANY_PET_FEEDER), built(menagerie, BuildHotspot.PET_FEEDER_SPACE))
        assertNull(p.houseManager.rooms[1][5][4], "the indoor menagerie's roof is still over the outdoor one")
        p.close()
    }

    @Test fun achievementGalleryTakesTheAltarsAndDigsitePendant() {
        atHome("pohgallery", RoomProperties.ACHIEVEMENT_GALLERY, 90) { p, h ->
            assertEquals(80, RoomProperties.ACHIEVEMENT_GALLERY.level)
            assertEquals(200000, RoomProperties.ACHIEVEMENT_GALLERY.cost)
            assertTrue(AchievementGallery.has(h))
            meetsQuestRequirements(p) // Desert Treasure's and Lunar Diplomacy's, the signets' stand-ins
            p.inventory.add(Item(Items.LIMESTONE_BRICK_3420, 10), Item(Items.MAGIC_STONE_8788), Item(Items.PHARAOHS_SCEPTRE_9050), Item(Items.BLOOD_RUNE_565, 1000))
            assertEquals(BuildHotspot.GALLERY_ALTAR.getObjectId(h.style), at(h, 6, 3).id)
            build(p, h, at(h, 6, 3), Decoration.ANCIENT_ALTAR)
            assertEquals(SpellbookAltars.ANCIENT, at(h, 6, 3).id)
            p.inventory.add(Item(Items.ASTRAL_RUNE_9075, 11000))
            use(p, at(h, 6, 3), "upgrade")
            assertEquals(SpellbookAltars.OCCULT, at(h, 6, 3).id)
            use(p, at(h, 6, 3), "lunar")
            assertEquals(SpellBook.LUNAR, SpellbookAltars.current(p))

            p.inventory.add(Item(Items.MAHOGANY_PLANK_8782), Item(Items.GOLD_LEAF_8784), Item(Items.DIGSITE_PENDANT_5_11194))
            assertEquals(BuildHotspot.AMULET_SPACE.getObjectId(h.style), at(h, 6, 0).id)
            build(p, h, at(h, 6, 0), Decoration.MOUNTED_DIGSITE_PENDANT)
            assertEquals(MountedDigsitePendant.LOC, at(h, 6, 0).id)
            h.toggleBuildingMode(p, false)
            TestUtils.advanceTicks(3, false)
            MountedDigsitePendant.teleport(p)
            TestUtils.advanceTicks(8, false)
            assertEquals(Location.create(3342, 3445, 0), p.location)
        }
    }

    @Test fun theMarbleAdventureLogOpensTheCollectionLog() {
        atHome("pohadvlog", RoomProperties.ACHIEVEMENT_GALLERY, 93) { p, h ->
            assertEquals(listOf(83, 88, 93), BuildHotspot.ADVENTURE_LOG_SPACE.decorations.map { it.level })
            p.inventory.add(Item(Items.MARBLE_BLOCK_8786, 2), Item(Items.LIMESTONE_BRICK_3420, 4), Item(Items.ENCHANTED_GEM_4155))
            build(p, h, at(h, 0, 0), Decoration.MARBLE_ADVENTURE_LOG)
            assertEquals(AchievementGallery.MARBLE_ADVENTURE_LOG, at(h, 0, 0).id)
            use(p, at(h, 0, 0), "collection log")
            assertEquals(content.system.CollectionLogInterface.IFACE, p.interfaceManager.opened?.id)
        }
    }

    @Test fun menageriePetHouseKeepsPetsThatRoamTheRoom() {
        val oak = BuildHotspot.PET_HOUSE_SPACE.getDecorationIndex(Decoration.OAK_PET_HOUSE)
        atHome("pohpets", RoomProperties.MENAGERIE, 40, decorate = { it.getHotspot(BuildHotspot.PET_HOUSE_SPACE).decorationIndex = oak }, building = false) { p, h ->
            assertEquals(37, RoomProperties.MENAGERIE.level)
            assertEquals(30000, RoomProperties.MENAGERIE.cost)
            assertTrue(RoomProperties.MENAGERIE.isLand) // outdoors, as OSRS's
            val house = at(h, 4, 4)
            assertEquals(Menagerie.HOUSE_FIRST, house.id)
            p.inventory.add(Item(Items.PET_KITTEN_1555), Item(Items.PET_KITTEN_1555))
            use(p, house, "store")
            assertEquals(listOf(Items.PET_KITTEN_1555, Items.PET_KITTEN_1555), Menagerie.kept(p))
            assertEquals(0, p.inventory.getAmount(Items.PET_KITTEN_1555))
            use(p, house, "view", 2)
            p.dialogueInterpreter.actions.removeLast().handle(p, 2) // the first kitten
            assertEquals(1, p.inventory.getAmount(Items.PET_KITTEN_1555))
            assertEquals(1, Menagerie.kept(p).size)

            // the kept kitten and the carried one roam the menagerie once the house is rebuilt, inside its edge
            h.toggleBuildingMode(p, true)
            TestUtils.advanceTicks(3, false)
            h.toggleBuildingMode(p, false)
            TestUtils.advanceTicks(3, false)
            val kittens = Poh.state(h).npcs.filter { it.id == content.skill.summoning.Pets.CAT.getNpcId(Items.PET_KITTEN_1555) }
            assertEquals(2, kittens.size)
            val room = h.houseRegion.baseLocation.transform(32, 32, 0)
            repeat(10) {
                TestUtils.advanceTicks(5, false)
                for (kitten in kittens) assertTrue(kitten.location.x - room.x in 1..6 && kitten.location.y - room.y in 1..6, "a kitten left the room's inside: ${kitten.location}")
            }
        }
    }

    @Test fun menagerieRoamsAtMostTenPetsAndTwoBigOnes() {
        val dragon = content.skill.summoning.Pets.BABY_DRAGON.babyItemId
        val bigItem = content.skill.summoning.Pets.BABY_DRAGON.grownItemId
        val big = core.cache.def.impl.NPCDefinition.forId(content.skill.summoning.Pets.BABY_DRAGON.getNpcId(bigItem)).size
        atHome("pohmanypets", RoomProperties.MENAGERIE, 40, building = false) { p, h ->
            p.bank.add(Item(bigItem), Item(bigItem), Item(bigItem), Item(dragon))
            repeat(12) { p.bank.add(Item(Items.PET_KITTEN_1555)) }
            h.toggleBuildingMode(p, true)
            TestUtils.advanceTicks(3, false)
            h.toggleBuildingMode(p, false)
            TestUtils.advanceTicks(3, false)
            val pets = Poh.state(h).npcs
            assertEquals(Menagerie.ROAMING, pets.size)
            assertTrue(pets.count { it.size() > 1 } <= Menagerie.BIG_ROAMING, "sizes ${pets.map { it.size() }}, the grown dragon's $big")
            val room = h.houseRegion.baseLocation.transform(32, 32, 0)
            for (pet in pets) assertTrue((0 until pet.size()).all { pet.location.x + it - room.x in 1..6 && pet.location.y + it - room.y in 1..6 }, "${pet.name} at ${pet.location}")
        }
    }
}
