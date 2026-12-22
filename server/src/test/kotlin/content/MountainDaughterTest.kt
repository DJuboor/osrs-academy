package content

import TestUtils
import content.data.Quests
import content.quest.mountaindaughter.*
import core.api.getScenery
import core.api.getVarbit
import core.api.setVarbit
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Mountain Daughter: its config and varbits, the way to the island, the errands, the Kendal, the burial, the rockslide gate. */
class MountainDaughterTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MountainDaughter())
            MountainDaughterListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.MOUNTAIN_DAUGHTER), stage)
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.run(p.inventory.getItem(Item(item)) ?: Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(8, false)
    }
    private fun option(p: Player, scenery: Int, loc: Location, option: String) {
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, Scenery(scenery, loc))
        TestUtils.advanceTicks(8, false)
    }
    /** Presses continue (0) or picks option [n] (1-based), stopping when the dialogue has ended. */
    private fun dialogue(p: Player, vararg buttons: Int) {
        for (b in buttons) {
            if (p.dialogueInterpreter.dialogue == null) return
            p.dialogueInterpreter.handle(0, if (b == 0) 0 else b + 1); TestUtils.advanceTicks(2, false)
        }
    }

    @Test
    fun the_stage_is_the_quest_config_and_complete_is_sent_as_70() {
        TestUtils.getMockPlayer("md-config").use { p ->
            stage(p, MountainDaughter.HEARD_SPIRIT)
            p.questRepository.getQuest(Quests.MOUNTAIN_DAUGHTER).updateVarps(p)
            assertEquals(20, getVarbit(p, MountainDaughter.VB_STAGE))
            stage(p, 100)
            p.questRepository.getQuest(Quests.MOUNTAIN_DAUGHTER).updateVarps(p)
            assertEquals(70, getVarbit(p, MountainDaughter.VB_STAGE))
            assertEquals(2, getVarbit(p, MountainDaughter.VB_BURIAL))
        }
    }

    @Test
    fun mud_the_tree_then_tree_pole_and_plank_reach_the_centre_island() {
        TestUtils.getMockPlayer("md-island").use { p ->
            stage(p, MountainDaughter.STARTED)
            p.inventory.add(Item(MountainDaughterListeners.MUD), Item(MountainDaughterListeners.POLE), Item(960))
            p.location = MountainDaughterListeners.TREE_SHORE
            option(p, MountainDaughterListeners.TALL_TREE, Location(2772, 3679, 0), "climb")
            assertEquals(MountainDaughterListeners.TREE_SHORE, p.location) // slippery bark
            useOn(p, MountainDaughterListeners.MUD, MountainDaughterListeners.TALL_TREE, Location(2772, 3679, 0))
            assertEquals(1, getVarbit(p, MountainDaughter.VB_MUD))
            assertEquals(0, p.inventory.getAmount(MountainDaughterListeners.MUD))
            option(p, MountainDaughterListeners.TALL_TREE, Location(2772, 3679, 0), "climb")
            assertEquals(MountainDaughterListeners.ISLAND_1, p.location)
            useOn(p, MountainDaughterListeners.POLE, MountainDaughterListeners.CLUMP, Location(2773, 3688, 0))
            assertEquals(MountainDaughterListeners.ISLAND_2, p.location)
            useOn(p, 960, MountainDaughterListeners.STONE_1, Location(2775, 3691, 0))
            assertEquals(MountainDaughterListeners.ISLAND_3, p.location)
            assertEquals(1, p.inventory.getAmount(960)) // the plank is kept
        }
    }

    @Test
    fun the_ancient_rock_splits_only_once_brundt_has_asked_for_it() {
        TestUtils.getMockPlayer("md-rock").use { p ->
            stage(p, MountainDaughter.HEARD_SPIRIT)
            p.inventory.add(Item(1265))
            p.location = Location(2799, 3662, 0)
            useOn(p, 1265, MountainDaughterListeners.ANCIENT_ROCK, Location(2799, 3660, 0))
            assertEquals(0, p.inventory.getAmount(MountainDaughterListeners.HALF_ROCK))
            setVarbit(p, MountainDaughter.VB_RELATIONS, MountainDaughter.REL_ASKED_BRUNDT)
            useOn(p, 1265, MountainDaughterListeners.ANCIENT_ROCK, Location(2799, 3660, 0))
            assertEquals(1, p.inventory.getAmount(MountainDaughterListeners.HALF_ROCK))
            assertEquals(MountainDaughter.REL_MINED_ROCK, MountainDaughter.relations(p))
        }
    }

    @Test
    fun the_rock_tents_flaps_open_both_ways() {
        TestUtils.getMockPlayer("md-tent").use { p ->
            stage(p, MountainDaughter.STARTED)
            val door = Location(2799, 3665, 0)
            fun flaps() = listOf(door, Location(2800, 3665, 0)).map { getScenery(it)?.id }
            fun goThrough() = InteractionListeners.run(5891, IntType.SCENERY, "go-through", p, getScenery(door)!!)
            assertEquals(listOf(5891, 5893), flaps())
            // In: the flaps stand open while you walk, and shut behind you
            p.location = Location(2799, 3666, 0)
            goThrough(); TestUtils.advanceTicks(2, false)
            assertEquals(listOf(5892, 5894), flaps())
            TestUtils.advanceTicks(6, false)
            assertEquals(door, p.location) // the door's own tile is inside
            assertEquals(listOf(5891, 5893), flaps())
            // Out again, straight away
            goThrough(); TestUtils.advanceTicks(8, false)
            assertEquals(Location(2799, 3666, 0), p.location)
            // And with half the rock: the guard asks, then lets you go
            p.location = door
            p.inventory.add(Item(MountainDaughterListeners.HALF_ROCK))
            goThrough(); TestUtils.advanceTicks(2, false)
            assertTrue(p.dialogueInterpreter.dialogue != null)
            dialogue(p, 0, 0, 0, 0)
            TestUtils.advanceTicks(6, false)
            assertEquals(Location(2799, 3666, 0), p.location)
            // but there is no going back in for another
            goThrough(); TestUtils.advanceTicks(6, false)
            assertEquals(Location(2799, 3666, 0), p.location)
        }
    }

    @Test
    fun the_white_pearl_needs_jokul_and_gloves_and_eating_it_leaves_the_seed() {
        TestUtils.getMockPlayer("md-pearl").use { p ->
            stage(p, MountainDaughter.HEARD_SPIRIT)
            p.location = Location(2849, 3496, 0)
            option(p, MountainDaughterListeners.BUSHES, Location(2849, 3497, 0), "pick-from")
            assertEquals(0, p.inventory.getAmount(MountainDaughterListeners.WHITE_PEARL)) // Jokul hasn't told of it
            setVarbit(p, MountainDaughter.VB_FOOD, MountainDaughter.FOOD_ASKED_JOKUL)
            option(p, MountainDaughterListeners.BUSHES, Location(2849, 3497, 0), "pick-from")
            assertEquals(0, p.inventory.getAmount(MountainDaughterListeners.WHITE_PEARL)) // no gloves: thorns
            p.equipment.replace(Item(1059), 9)
            option(p, MountainDaughterListeners.BUSHES, Location(2849, 3497, 0), "pick-from")
            assertEquals(1, p.inventory.getAmount(MountainDaughterListeners.WHITE_PEARL))
            InteractionListeners.run(MountainDaughterListeners.WHITE_PEARL, IntType.ITEM, "eat", p, p.inventory.getItem(Item(MountainDaughterListeners.WHITE_PEARL)))
            TestUtils.advanceTicks(2, false)
            assertEquals(1, p.inventory.getAmount(MountainDaughterListeners.WHITE_PEARL_SEED))
        }
    }

    @Test
    fun the_kendal_dies_for_the_bearhead_and_the_corpse_can_then_be_taken() {
        TestUtils.getMockPlayer("md-kendal").use { p ->
            stage(p, MountainDaughter.BEAR_REVEALED)
            p.location = Location(2788, 10081, 0)
            KendalFight.start(p)
            assertEquals(1, getVarbit(p, MountainDaughter.VB_BEAR_HIDDEN))
            val fighter = NPC(MountainDaughterListeners.KENDAL_FIGHTER, MountainDaughterListeners.KENDAL_SPOT)
            KendalFight.killed(p, fighter)
            assertEquals(MountainDaughter.BEAR_KILLED, MountainDaughter.stage(p))
            assertEquals(1, p.inventory.getAmount(MountainDaughterListeners.BEARHEAD))
            p.location = Location(2784, 10079, 0)
            val corpse = GroundItemManager.create(Item(MountainDaughterListeners.CORPSE), Location(2784, 10078, 0), p)
            InteractionListeners.run(MountainDaughterListeners.CORPSE, IntType.GROUNDITEM, "take", p, corpse)
            TestUtils.advanceTicks(5, false) // the step onto the corpse's tile, then the pick-up
            assertEquals(1, p.inventory.getAmount(MountainDaughterListeners.CORPSE))
        }
    }

    @Test
    fun burial_needs_the_island_and_the_necklace_and_five_rocks_finish_the_quest() {
        TestUtils.getMockPlayer("md-burial").use { p ->
            stage(p, MountainDaughter.BURIAL)
            p.inventory.add(Item(MountainDaughterListeners.CORPSE), Item(MountainDaughterListeners.MUDDY_ROCK, 5))
            p.location = MountainDaughterListeners.ISLAND_3
            InteractionListeners.run(MountainDaughterListeners.CORPSE, IntType.ITEM, "bury", p, p.inventory.getItem(Item(MountainDaughterListeners.CORPSE)))
            TestUtils.advanceTicks(8, false)
            assertEquals(0, getVarbit(p, MountainDaughter.VB_BURIAL)) // no necklace
            p.inventory.add(Item(MountainDaughterListeners.NECKLACE))
            InteractionListeners.run(MountainDaughterListeners.CORPSE, IntType.ITEM, "bury", p, p.inventory.getItem(Item(MountainDaughterListeners.CORPSE)))
            TestUtils.advanceTicks(10, false)
            assertEquals(1, getVarbit(p, MountainDaughter.VB_BURIAL))
            p.location = MountainDaughterListeners.GRAVE
            useOn(p, MountainDaughterListeners.MUDDY_ROCK, MountainDaughterListeners.MOUND, Location(2783, 3694, 0))
            assertTrue(p.questRepository.isComplete(Quests.MOUNTAIN_DAUGHTER))
            assertTrue(p.skills.getExperience(Skills.PRAYER) > 0.0) // rewarded (the world's xp dial may scale it)
        }
    }

    @Test
    fun the_rockslide_guard_stops_an_account_before_the_quest() {
        TestUtils.getMockPlayer("md-new").use { p ->
            p.location = Location(2760, 3657, 0)
            MountainDaughterListeners.rockslide(p, Scenery(MountainDaughterListeners.ROCKSLIDE, Location(2760, 3658, 0)))
            TestUtils.advanceTicks(8, false)
            assertEquals(Location(2760, 3657, 0), p.location)
            p.dialogueInterpreter.close()
        }
    }

    @Test
    fun every_dialogue_opens_at_every_stage() {
        val stages = intArrayOf(0, 10, 20, 30, 40, 50, 60, 100)
        val talks = listOf<Pair<Int, () -> core.game.dialogue.DialogueFile>>(
            1807 to { HamalDialogue() }, 1808 to { RagnarDialogue() }, 1810 to { JokulDialogue() }, 1809 to { SvidiDialogue() },
            1294 to { BrundtMountainDialogue() }, 1805 to { RockslideGuardDialogue() }, 1806 to { RockGuardDialogue() },
            1818 to { CampDwellerDialogue() }, 1815 to { CampDwellerDialogue() }, 1812 to { KendalDialogue() }, 1811 to { AsleifDialogue() })
        for (s in stages) for ((id, make) in talks) {
            TestUtils.getMockPlayer("md-talk-$s-$id").use { p ->
                stage(p, s)
                setVarbit(p, MountainDaughter.VB_RELATIONS, if (s == 20) 10 else 0)
                p.dialogueInterpreter.open(make(), NPC(id, Location(2811, 3672, 0)))
                dialogue(p, 0, 0, 0, 1, 0, 0, 0, 0)
                p.dialogueInterpreter.close()
            }
        }
    }
}
