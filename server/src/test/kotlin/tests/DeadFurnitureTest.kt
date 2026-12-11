package tests

import MockPlayer
import TestUtils
import content.skill.construction.BuildHotspot
import content.skill.construction.Decoration
import content.skill.construction.HouseLocation
import content.skill.construction.HousingStyle
import content.skill.construction.Room
import content.skill.construction.RoomProperties
import content.skill.construction.ShavingStandHandler
import content.skill.construction.BurnerListener
import content.skill.construction.MountedHeads
import content.skill.fletching.KebbitBoltListener
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import content.skill.construction.DeadFurniture
import content.skill.construction.DeadFurnitureListener
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Board items s-small-recipe-gaps (kebbit bolts) and s-construction-dead-furniture. */
class DeadFurnitureTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            KebbitBoltListener().defineListeners()
            MountedHeads().defineListeners()
            DeadFurnitureListener().defineListeners()
            BurnerListener().defineListeners()
            ShavingStandHandler().newInstance(null)
        }
    }

    @Test fun chiselTurnsAKebbitSpikeIntoSixBolts() {
        TestUtils.getMockPlayer("kebbit-bolts").use { p ->
            p.skills.setStaticLevel(Skills.FLETCHING, 32)
            p.skills.setLevel(Skills.FLETCHING, 32)
            p.inventory.add(Item(Items.CHISEL_1755), Item(Items.KEBBIT_SPIKE_10105, 2))
            KebbitBoltListener.fletch(p, KebbitBoltListener.HuntingBolt.KEBBIT, 2)
            TestUtils.advanceTicks(10, false)
            assertEquals(12, p.inventory.getAmount(Items.KEBBIT_BOLTS_10158))
            assertEquals(0, p.inventory.getAmount(Items.KEBBIT_SPIKE_10105))
        }
    }

    @Test fun longKebbitBoltsNeedLevel42() {
        TestUtils.getMockPlayer("long-kebbit-bolts").use { p ->
            p.skills.setStaticLevel(Skills.FLETCHING, 41)
            p.skills.setLevel(Skills.FLETCHING, 41)
            p.inventory.add(Item(Items.CHISEL_1755), Item(Items.LONG_KEBBIT_SPIKE_10107))
            KebbitBoltListener.fletch(p, KebbitBoltListener.HuntingBolt.LONG_KEBBIT, 1)
            TestUtils.advanceTicks(5, false)
            assertEquals(1, p.inventory.getAmount(Items.LONG_KEBBIT_SPIKE_10107))
            assertEquals(0, p.inventory.getAmount(Items.LONG_KEBBIT_BOLTS_10159))
        }
    }

    @Test fun everyDresserPreens() {
        for (id in 13162..13168) assertTrue(SceneryDefinition.forId(id).handlers["option:preen"] is ShavingStandHandler, "dresser $id")
    }

    /** The option's registered handler, called as the walk to the object would at its end (run() only queues that walk). */
    private fun act(id: Int, option: String, p: core.game.node.entity.player.Player, node: Scenery) =
        InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, node)

    @Test fun everyHeadTrophyTalks() {
        for (id in intArrayOf(MountedHeads.CRAWLING_HAND, MountedHeads.BASILISK_HEAD, MountedHeads.KURASK_HEAD,
                MountedHeads.ABYSSAL_HEAD, MountedHeads.KBD_HEADS, MountedHeads.KQ_HEAD)) {
            TestUtils.getMockPlayer("head-$id").use { p ->
                act(id, "talk-to", p, Scenery(id, p.location, 10, 0))
                assertNotNull(p.dialogueInterpreter.dialogue, "head $id speaks")
            }
        }
    }

    @Test fun theOrganPlaysItsTrack() {
        TestUtils.getMockPlayer("organ").use { p ->
            act(DeadFurniture.ORGAN, "play", p, Scenery(DeadFurniture.ORGAN, p.location, 10, 0))
            assertEquals(DeadFurniture.ORGAN_MUSIC, p.musicPlayer.currentMusicId)
        }
    }

    @Test fun woodenTorchesLightWithATinderbox() {
        val at = Location.create(2972, 3528, 0) // open field
        val torch = Scenery(Decoration.WOODEN_TORCHES.objectId, at, 10, 0)
        SceneryBuilder.add(torch)
        TestUtils.getMockPlayer("torches").use { p ->
            p.location = at.transform(0, -1, 0)
            p.skills.setStaticLevel(Skills.FIREMAKING, 30)
            p.skills.setLevel(Skills.FIREMAKING, 30)
            p.inventory.add(Item(Items.TINDERBOX_590))
            act(torch.id, "light", p, torch)
            assertEquals(Decoration.WOODEN_TORCHES.objectId + 1, RegionManager.getObject(at)?.id)
            assertEquals(1, p.inventory.getAmount(Items.TINDERBOX_590), "no herb asked of a torch")
        }
        RegionManager.getObject(at)?.let { SceneryBuilder.remove(it) }
    }

    @Test fun toolStoreUpgradesInPlace() {
        val workshop = Room(RoomProperties.WORKSHOP)
        workshop.configure(HousingStyle.BASIC_WOOD)
        val spot = workshop.getHotspot(BuildHotspot.TOOL1)
        spot.decorationIndex = BuildHotspot.TOOL1.getDecorationIndex(Decoration.TOOL_STORE_1)
        val p: MockPlayer = TestUtils.getMockPlayer("tool-store", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER) // an administrator builds for free
        val house = p.houseManager
        house.createNewHouseAt(HouseLocation.RIMMINGTON)
        house.rooms[0][4][4] = workshop
        house.enter(p, true)
        p.location = house.enterLocation
        TestUtils.advanceTicks(2, false)
        val base = house.houseRegion.baseLocation.transform(32, 32, 0)
        val store = (0 until 64).map { base.transform(it % 8, it / 8, 0) }// by id: the store hangs on a wall square, whose first object is the wall
            .firstNotNullOf { RegionManager.getObject(it.x, it.y, it.z, Decoration.TOOL_STORE_1.objectId, -1) }
        p.skills.setStaticLevel(Skills.CONSTRUCTION, 25)
        p.skills.setLevel(Skills.CONSTRUCTION, 25)
        p.inventory.add(Item(Items.OAK_PLANK_8778, 2), Item(Items.HAMMER_2347), Item(Items.SAW_8794))
        p.location = store.location.transform(0, -1, 0)
        act(store.id, "upgrade", p, store)
        TestUtils.advanceTicks(8, false)
        assertEquals(Decoration.TOOL_STORE_2, BuildHotspot.TOOL1.decorations[spot.decorationIndex])
        assertEquals(0, p.inventory.getAmount(Items.OAK_PLANK_8778))
        p.location = house.location.exitLocation
        TestUtils.advanceTicks(2, false)
    }
}
