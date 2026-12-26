package content

import TestUtils
import content.data.Quests
import content.quest.landofthegoblins.LandOfTheGoblins
import content.quest.landofthegoblins.LotgCompanion
import content.quest.landofthegoblins.LotgListeners
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** Land of the Goblins: the stage varbit, the crypt's six keys, the disguise rules and the rewards. */
class LandOfTheGoblinsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(LandOfTheGoblins())
            LotgListeners().defineListeners()
            content.npc.NPCTalkListener().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.LAND_OF_THE_GOBLINS), stage)
        p.questRepository.getQuest(Quests.LAND_OF_THE_GOBLINS).updateVarps(p) // the quest's own setStage sends the varbits
    }
    /** An object option, on the map's own object where it has one, with the ticks its walk takes. */
    private fun click(p: Player, id: Int, option: String, loc: Location) {
        val target = core.game.world.map.RegionManager.getObject(loc.x, loc.y, loc.z, id, -1) ?: Scenery(id, loc)
        InteractionListeners.run(id, IntType.SCENERY, option, p, target)
        TestUtils.advanceTicks(3, false)
    }

    @Test
    fun grubfoot_comes_through_the_city_gate_with_his_escort() {
        TestUtils.getMockPlayer("lotg-grubfoot").use { p ->
            stage(p, LandOfTheGoblins.STARTED)
            p.location = Location.create(3317, 9610, 0)
            LotgCompanion.summon(p, LandOfTheGoblins.GRUBFOOT)
            val grubfoot = LotgCompanion.of(p, LandOfTheGoblins.GRUBFOOT)!!
            p.location = LandOfTheGoblins.LAB // the gate puts the player in the city, far from the mines
            grubfoot.tick()
            assertEquals(grubfoot, LotgCompanion.of(p, LandOfTheGoblins.GRUBFOOT))
            assertEquals(LandOfTheGoblins.LAB, grubfoot.properties.teleportLocation)
            p.location = Location.create(3222, 3218, 0) // anywhere else he goes back to wait
            grubfoot.tick()
            assertEquals(null, LotgCompanion.of(p, LandOfTheGoblins.GRUBFOOT))
        }
    }

    /** Dorgesh-Kaan's people have something to say about the surface goblin with the player; without him they talk as ever. */
    @Test
    fun the_city_remarks_on_grubfoot() {
        TestUtils.getMockPlayer("lotg-city").use { p ->
            stage(p, LandOfTheGoblins.STARTED)
            p.location = Location.create(2719, 5334, 0)
            val people = listOf(NPCs.GUARD_5800, NPCs.CAVE_GOBLIN_5755, NPCs.UR_VASS_5771).map { core.game.node.entity.npc.NPC.create(it, Location.create(2720, 5334, 0)) }
            assertTrue(people.none { LotgCompanion.talk(p, it) }, "no Grubfoot")
            LotgCompanion.summon(p, LandOfTheGoblins.GRUBFOOT)
            for (npc in people) {
                InteractionListeners.run(npc.id, IntType.NPC, "talk-to", p, npc)
                TestUtils.advanceTicks(2, false)
                assertTrue(p.dialogueInterpreter.dialogue?.file is content.quest.landofthegoblins.GrubfootInCityDialogue, npc.name)
                p.dialogueInterpreter.close()
            }
            assertFalse(LotgCompanion.talk(p, core.game.node.entity.npc.NPC.create(NPCs.BANKER_5776, p.location)))
            for ((talk, next) in listOf("guard1" to "guard2", "guard2" to "guard3", "guard3" to "citizen1", "citizen1" to "citizen2", "citizen2" to "citizen3", "citizen3" to "council"))
                assertFalse(LabelRunOn.reaches(p, content.quest.landofthegoblins.GrubfootInCityDialogue(talk), talk, next), "$talk ends by itself")
            stage(p, LandOfTheGoblins.DREAM)
            assertTrue(people.none { LotgCompanion.talk(p, it) }, "Zanik is found")
        }
    }

    /** In the city Grubfoot marvels at it, then asks what to do as he does when talked to. */
    @Test
    fun grubfoot_marvels_at_the_city_and_offers_what_he_does_anywhere() {
        TestUtils.getMockPlayer("lotg-marvels").use { p ->
            stage(p, LandOfTheGoblins.STARTED)
            p.location = Location.create(2719, 5334, 0)
            LotgCompanion.summon(p, LandOfTheGoblins.GRUBFOOT)
            LotgCompanion.of(p, LandOfTheGoblins.GRUBFOOT)!!.tick()
            val talk = p.dialogueInterpreter.dialogue?.file as content.quest.landofthegoblins.GrubfootLotgDialogue
            talk.handle(0, 0) // his line, then
            assertEquals(228, p.interfaceManager.chatbox?.id, "'Follow me.' or 'I need to do something else.'")
            assertFalse(LabelRunOn.reaches(p, content.quest.landofthegoblins.GrubfootLotgDialogue("city"), "city", "followme"), "it waits for the choice")
        }
    }

    /** A player who walks on without an answer still has him at their heels. */
    @Test
    fun grubfoot_keeps_following_while_his_choice_is_open() {
        TestUtils.getMockPlayer("lotg-walks-on").use { p ->
            stage(p, LandOfTheGoblins.STARTED)
            p.location = Location.create(2719, 5334, 0)
            LotgCompanion.summon(p, LandOfTheGoblins.GRUBFOOT)
            val grubfoot = LotgCompanion.of(p, LandOfTheGoblins.GRUBFOOT)!!
            TestUtils.advanceTicks(2, false)
            assertTrue(p.dialogueInterpreter.dialogue?.file is content.quest.landofthegoblins.GrubfootLotgDialogue)
            p.location = Location.create(2719, 5341, 0) // as far as the floor goes, and near enough that he is not brought along
            TestUtils.advanceTicks(15, false)
            assertTrue(grubfoot.location.withinDistance(p.location, 2), "at ${grubfoot.location}")
        }
    }

    /** No random event's zombie or shade walks among Dorgesh-Kaan's people. */
    @Test
    fun no_undead_stand_in_the_city() {
        val there = core.game.system.config.NPCSpawner.spawns().filter { LandOfTheGoblins.DORGESH_KAAN_CITY.insideBorder(it.location) }
        assertTrue(there.isNotEmpty())
        assertEquals(emptyList<Int>(), there.map { it.id }.filter { core.cache.def.impl.NPCDefinition.forId(it).name in listOf("Zombie", "Shade") })
    }

    @Test
    fun the_stage_is_varbit_4105_and_completion_shows_18() {
        TestUtils.getMockPlayer("lotg-varbit").use { p ->
            stage(p, LandOfTheGoblins.STARTED)
            assertEquals(LandOfTheGoblins.STARTED, getVarbit(p, LandOfTheGoblins.VB_STAGE))
            stage(p, LandOfTheGoblins.MACHINE)
            assertEquals(16, getVarbit(p, LandOfTheGoblins.VB_STAGE))   // the fungus ring and Oldak's machine appear
            stage(p, LandOfTheGoblins.COMPLETE)
            assertEquals(18, getVarbit(p, LandOfTheGoblins.VB_STAGE))
        }
    }

    @Test
    fun the_crypt_door_needs_zanik_free_and_all_six_keys_and_keeps_them() {
        TestUtils.getMockPlayer("lotg-crypt").use { p ->
            p.location = Location(2783, 4267, 0)
            stage(p, LandOfTheGoblins.IN_TEMPLE)
            LandOfTheGoblins.KEYS.forEach { p.inventory.add(Item(it)) }
            click(p, 27333, "open", Location(2783, 4268, 0))
            assertEquals(LandOfTheGoblins.IN_TEMPLE, LandOfTheGoblins.stage(p))   // Zanik first
            stage(p, LandOfTheGoblins.ZANIK_FREE)
            p.inventory.remove(Item(LandOfTheGoblins.KEYS[0]))
            click(p, 27333, "open", Location(2783, 4268, 0))
            assertEquals(LandOfTheGoblins.ZANIK_FREE, LandOfTheGoblins.stage(p))  // five keys are not six
            p.inventory.add(Item(LandOfTheGoblins.KEYS[0]))
            click(p, 27333, "open", Location(2783, 4268, 0))
            assertEquals(LandOfTheGoblins.CRYPT, LandOfTheGoblins.stage(p))
            assertTrue(LandOfTheGoblins.KEYS.none { p.inventory.contains(it, 1) })
        }
    }

    @Test
    fun the_crate_holds_zaniks_sphere_once_inside_the_temple() {
        TestUtils.getMockPlayer("lotg-crate").use { p ->
            stage(p, LandOfTheGoblins.IN_TEMPLE)
            p.location = Location(2796, 4278, 0) // beside the crate
            click(p, 27305, "search", Location(2797, 4278, 0))
            assertTrue(p.inventory.contains(LandOfTheGoblins.DORGESH_KAAN_SPHERE, 1))
            assertEquals(1, getVarbit(p, LandOfTheGoblins.VB_FOUND_SPHERE))
        }
    }

    @Test
    fun the_goblin_potion_works_only_underground_and_undressed() {
        TestUtils.getMockPlayer("lotg-potion").use { p ->
            p.inventory.add(Item(LandOfTheGoblins.GOBLIN_POTION[1]))
            p.location = Location(3222, 3218, 0)   // Lumbridge, in the sun
            InteractionListeners.run(LandOfTheGoblins.GOBLIN_POTION[1], IntType.ITEM, "drink", p, p.inventory.getItem(Item(LandOfTheGoblins.GOBLIN_POTION[1])))
            assertTrue(p.inventory.contains(LandOfTheGoblins.GOBLIN_POTION[1], 1))
            p.location = Location(2581, 9850, 0)   // before the temple guards
            InteractionListeners.run(LandOfTheGoblins.GOBLIN_POTION[1], IntType.ITEM, "drink", p, p.inventory.getItem(Item(LandOfTheGoblins.GOBLIN_POTION[1])))
            assertTrue(p.inventory.contains(LandOfTheGoblins.GOBLIN_POTION[2], 1))
            LandOfTheGoblins.becomeGoblin(p, 3)
            assertTrue(LandOfTheGoblins.isGoblin(p))
            LandOfTheGoblins.revert(p)
            assertFalse(LandOfTheGoblins.isGoblin(p))
        }
    }

    @Test
    fun an_enclave_admits_a_goblin_in_its_tribes_colour_only() {
        TestUtils.getMockPlayer("lotg-tribe").use { p ->
            val black = LandOfTheGoblins.Companion.Tribe.HUZAMOGAARB
            LandOfTheGoblins.becomeGoblin(p, 1)
            assertFalse(LandOfTheGoblins.admitted(p, black))
            p.equipment.replace(Item(LandOfTheGoblins.BLACK_MAIL), core.game.container.impl.EquipmentContainer.SLOT_CHEST) // worn on the body
            assertTrue(LandOfTheGoblins.admitted(p, black))
            assertFalse(LandOfTheGoblins.admitted(p, LandOfTheGoblins.Companion.Tribe.SARAGORGAK))
        }
    }

    @Test
    fun finishing_gives_the_rewards_and_opens_blq() {
        TestUtils.getMockPlayer("lotg-finish").use { p ->
            startQuest(p, Quests.LAND_OF_THE_GOBLINS)
            val before = p.skills.getExperience(Skills.PRAYER)
            stage(p, LandOfTheGoblins.PORTAL)
            p.questRepository.getQuest(Quests.LAND_OF_THE_GOBLINS).finish(p)
            assertTrue(isQuestComplete(p, Quests.LAND_OF_THE_GOBLINS))
            assertTrue(p.skills.getExperience(Skills.PRAYER) > before)
            assertTrue(content.interfaces.FairyRing.BLQ.checkAccess(p))
            setVarbit(p, LandOfTheGoblins.VB_PORTAL, 0)
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("landofthegob-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.landofthegoblins.ZanikLabDialogue() }, "dontknow" to "where"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.landofthegoblins.GrubfootVillageDialogue() }, "after" to "shut"))
        }
    }

    /** "No wait, I guess." was the last thing said at the temple stairs: the name never came, and no disguise got past. */
    @Test
    fun the_guard_guesses_a_name() {
        TestUtils.getMockPlayer("lotg-guess").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.landofthegoblins.GoblinGuardsDialogue() }, "want" to "guess"))
        }
    }
}
