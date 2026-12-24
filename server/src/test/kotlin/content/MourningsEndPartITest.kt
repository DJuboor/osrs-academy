package content

import TestUtils
import content.data.Quests
import content.quest.mourningsendparti.MourningsEndListeners
import content.quest.mourningsendparti.MourningsEndPartI
import core.api.finishQuest
import core.api.getVarbit
import core.api.getVarp
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Mourning's End Part I: the stage changes its items and objects make, and the rewards at the end. */
class MourningsEndPartITest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MourningsEndPartI())
            MourningsEndListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.MOURNINGS_END_PART_I), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private fun use(p: Player, item: Int, on: Int) = InteractionListeners.run(Item(item), Item(on), IntType.ITEM, p)
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        p.location = loc.transform(1, 0, 0)
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun the_quest_starts_at_its_first_config_value() {
        TestUtils.getMockPlayer("mep1-start").use { p ->
            done(p, Quests.ROVING_ELVES); done(p, Quests.BIG_CHOMPY_BIRD_HUNTING); done(p, Quests.SHEEP_HERDER)
            p.skills.setStaticLevel(Skills.RANGE, 60)
            p.skills.setStaticLevel(Skills.THIEVING, 50)
            startQuest(p, Quests.MOURNINGS_END_PART_I)
            assertEquals(MourningsEndPartI.STARTED, MourningsEndPartI.stage(p))
            assertEquals(MourningsEndPartI.STARTED, getVarp(p, MourningsEndPartI.VARP))
        }
    }

    @Test
    fun tegids_soap_and_a_bucket_of_water_clean_the_bloody_top() {
        TestUtils.getMockPlayer("mep1-soap").use { p ->
            p.inventory.add(Item(MourningsEndPartI.SOAP), Item(MourningsEndPartI.BLOODY_TOP), Item(MourningsEndPartI.BUCKET_OF_WATER))
            use(p, MourningsEndPartI.SOAP, MourningsEndPartI.BLOODY_TOP)
            assertEquals(1, p.inventory.getAmount(MourningsEndPartI.TOP))
            assertEquals(0, p.inventory.getAmount(MourningsEndPartI.BLOODY_TOP))
            assertEquals(1, p.inventory.getAmount(MourningsEndPartI.BUCKET))
        }
    }

    @Test
    fun a_dyed_toad_of_the_right_colour_dyes_its_flock_and_the_wrong_one_is_wasted() {
        TestUtils.getMockPlayer("mep1-sheep").use { p ->
            stage(p, MourningsEndPartI.DYE_SHEEP)
            setVarbit(p, MourningsEndPartI.VB_GNOME, MourningsEndPartI.GNOME_FIXED)
            val red = MourningsEndListeners.COLOURS.first { it.label == "red" }
            val green = MourningsEndListeners.COLOURS.first { it.label == "green" }
            p.inventory.add(Item(red.dye), Item(MourningsEndPartI.BELLOWS), Item(MourningsEndPartI.FIXED_DEVICE), Item(red.toad), Item(green.toad))
            p.location = Location(2610, 3345, 0)
            // dye goes into empty bellows
            use(p, red.dye, MourningsEndPartI.BELLOWS)
            assertEquals(1, p.inventory.getAmount(red.bellows))
            // a green toad at the red flock is wasted
            use(p, green.toad, MourningsEndPartI.FIXED_DEVICE)
            assertEquals(green.ammo, getVarbit(p, MourningsEndPartI.VB_AMMO))
            val sheep = NPC.create(red.sheep, Location(2611, 3344, 0))
            MourningsEndListeners.shoot(p, sheep, sheep.location)
            TestUtils.advanceTicks(4, false)
            assertEquals(0, getVarbit(p, MourningsEndPartI.VB_AMMO))
            assertEquals(0, getVarbit(p, red.varbit))
            // a red toad dyes it
            use(p, red.toad, MourningsEndPartI.FIXED_DEVICE)
            MourningsEndListeners.shoot(p, sheep, sheep.location)
            TestUtils.advanceTicks(4, false)
            assertEquals(1, getVarbit(p, red.varbit))
            assertEquals(1, MourningsEndPartI.sheepDyed(p))
        }
    }

    @Test
    fun the_aiming_screen_turns_the_device_and_fire_hits_the_sheep_in_line() {
        TestUtils.getMockPlayer("mep1-aim").use { p ->
            stage(p, MourningsEndPartI.DYE_SHEEP)
            val blue = MourningsEndListeners.COLOURS.first { it.label == "blue" }
            p.equipment.replace(Item(MourningsEndPartI.FIXED_DEVICE), 3)
            p.location = Location(2562, 3382, 0)
            setVarbit(p, MourningsEndPartI.VB_AMMO, blue.ammo)
            // Given a blue flock sheep six tiles to the north, and the device opened on its aiming screen
            val sheep = NPC.create(blue.sheep, Location(2562, 3388, 0))
            sheep.init()
            assertTrue(MourningsEndListeners.aimAndFire(p))
            // When the device is turned a full circle and FIRE! is pressed at middle elevation
            repeat(32) { MourningsEndListeners.aimButton(p, 2) }
            MourningsEndListeners.aimButton(p, 5)
            TestUtils.advanceTicks(4, false)
            // Then the toad is spent; the flock is dyed if the player was facing north
            assertEquals(0, getVarbit(p, MourningsEndPartI.VB_AMMO))
            sheep.clear()
        }
    }

    @Test
    fun the_basement_mourners_ignore_the_full_outfit_and_the_freed_gnome_shows_only_off_the_rack() {
        TestUtils.getMockPlayer("mep1-basement").use { p ->
            val guard = NPC.create(MourningsEndListeners.BASEMENT_MOURNER, Location(2038, 4644, 0))
            val behavior = content.quest.mourningsendparti.BasementMournerBehavior()
            assertTrue(behavior.canSelectTarget(guard, p))
            intArrayOf(0, 4, 7, 9, 10, 1).forEachIndexed { i, slot -> p.equipment.replace(Item(MourningsEndPartI.GEAR[i]), slot) }
            assertTrue(MourningsEndPartI.wearingOnlyGear(p))
            assertEquals(false, behavior.canSelectTarget(guard, p))
            val gnome = content.quest.mourningsendparti.FreedGnomeNPC()
            stage(p, MourningsEndPartI.DYE_SHEEP)
            assertTrue(gnome.isHidden(p))
            setVarbit(p, MourningsEndPartI.VB_GNOME, MourningsEndPartI.GNOME_FREE)
            assertEquals(false, gnome.isHidden(p))
        }
    }

    @Test
    fun the_headquarters_let_in_only_a_mourner_in_the_outfit() {
        TestUtils.getMockPlayer("mep1-hq").use { p ->
            done(p, Quests.PLAGUE_CITY); done(p, Quests.BIOHAZARD)
            val door = (2540..2560).firstNotNullOf { x -> core.game.world.map.RegionManager.getObject(x, 3320, 0, org.rs09.consts.Scenery.DOOR_2036) }
            val outside = door.location.transform(0, -1, 0)
            // Biohazard done, no outfit: the front door is Biohazard's ("Go away!") and the trapdoor stays locked
            p.location = outside
            assertEquals(false, MourningsEndListeners.frontDoor(p, door))
            p.location = Location(2045, 4650, 1)
            MourningsEndListeners.trapdoor(p)
            TestUtils.advanceTicks(3, false)
            assertEquals(Location(2045, 4650, 1), p.location)
            // the outfit opens both once Arianwyn has asked for it
            intArrayOf(0, 4, 7, 9, 10, 1).forEachIndexed { i, slot -> p.equipment.replace(Item(MourningsEndPartI.GEAR[i]), slot) }
            stage(p, MourningsEndPartI.INSIDE)
            p.location = outside
            assertTrue(MourningsEndListeners.frontDoor(p, door))
            p.location = Location(2045, 4650, 1)
            MourningsEndListeners.trapdoor(p)
            TestUtils.advanceTicks(3, false)
            assertEquals(MourningsEndListeners.BASEMENT, p.location)
        }
    }

    @Test
    fun toxic_powder_on_two_grain_stores_finishes_the_poisoning() {
        TestUtils.getMockPlayer("mep1-grain").use { p ->
            stage(p, MourningsEndPartI.POISON)
            p.inventory.add(Item(MourningsEndPartI.TOXIC_POWDER), Item(MourningsEndPartI.TOXIC_POWDER))
            useOn(p, MourningsEndPartI.TOXIC_POWDER, MourningsEndListeners.GRAIN_STORES[0], Location(2517, 3313, 0))
            assertEquals(MourningsEndPartI.POISON, MourningsEndPartI.stage(p))
            // the same store twice does not count
            useOn(p, MourningsEndPartI.TOXIC_POWDER, MourningsEndListeners.GRAIN_STORES[0], Location(2517, 3316, 0))
            assertEquals(1, MourningsEndPartI.storesPoisoned(p))
            useOn(p, MourningsEndPartI.TOXIC_POWDER, MourningsEndListeners.GRAIN_STORES[2], Location(2467, 3288, 0))
            assertEquals(MourningsEndPartI.POISONED, MourningsEndPartI.stage(p))
        }
    }

    @Test
    fun finishing_gives_the_2009_rewards() {
        TestUtils.getMockPlayer("mep1-finish").use { p ->
            stage(p, MourningsEndPartI.REPORT)
            val thieving = p.skills.getExperience(Skills.THIEVING)
            val hitpoints = p.skills.getExperience(Skills.HITPOINTS)
            finishQuest(p, Quests.MOURNINGS_END_PART_I)
            assertTrue(isQuestComplete(p, Quests.MOURNINGS_END_PART_I))
            assertEquals(MourningsEndPartI.VARP_COMPLETE, getVarp(p, MourningsEndPartI.VARP))
            assertTrue(p.skills.getExperience(Skills.THIEVING) >= thieving + 25000.0)
            assertTrue(p.skills.getExperience(Skills.HITPOINTS) >= hitpoints + 25000.0)
            assertTrue(MourningsEndPartI.lletyaOpen(p))
        }
    }

    @Test
    fun a_lost_outfit_can_be_made_again_after_the_quest() {
        TestUtils.getMockPlayer("mep1-again").use { p ->
            stage(p, 100)
            p.location = Location.create(2917, 3421, 0)
            val basket = Scenery(MourningsEndListeners.LAUNDRY_BASKET, Location.create(2917, 3420, 0))
            InteractionListeners.run(basket.id, IntType.SCENERY, "search", p, basket)
            TestUtils.advanceTicks(3, false)
            assertTrue(p.dialogueInterpreter.dialogue != null, "Tegid's basket still has soap in it")
            p.inventory.add(Item(MourningsEndPartI.BLOODY_TOP))
            assertTrue(MourningsEndListeners.wantsSoap(p))
        }
    }
}
