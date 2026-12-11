package content

import TestUtils
import content.data.Quests
import content.quest.asoulsbane.*
import core.api.getVarbit
import core.api.hasRequirement
import core.api.inInventory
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
import org.rs09.consts.Items

/** A Soul's Bane: the start, the rope, the rack's weapons, the rule for the angry creatures, the rewards and the rift's gate. */
class ASoulsBaneTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(ASoulsBane())
            ASoulsBaneListener().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.A_SOULS_BANE), stage)

    @Test
    fun the_rift_copy_is_still_there_after_a_scene_elsewhere_and_another_copy_meanwhile() {
        TestUtils.getMockPlayer("bane-held").use { p ->
            stage(p, ASoulsBane.IN_FEAR)
            TolnasRift.enter(p)
            val r = TolnasRift.rift(p)!!
            p.location = TolnasRift.at(r, TolnasRift.FEAR_ENTRY)
            val hole = TolnasRift.at(r, TolnasRift.HOLE_TILES[3].first, TolnasRift.HOLE_TILES[3].second)
            val name = core.api.getScenery(hole)?.name
            val scene = content.quest.asoulsbane.SoulsBaneCutscenes.TolnaLeaves(p) {}
            scene.start() // Varrock, years ago: the rift copy is left empty
            r.regions.forEach { it.flagInactive(true) } // what an empty copy's inactivity check does
            val other = core.game.world.map.build.DynamicRegion.create(12850) // someone else's copy, meanwhile
            scene.end(false)
            assertTrue(r.regions.all { core.game.world.map.RegionManager.forId(it.id) === it }, "the rift's regions were taken over")
            assertEquals(name, core.api.getScenery(hole)?.name)
            other.flagInactive(true)
            TolnasRift.leave(p, null)
        }
    }

    @Test
    fun the_rift_copy_is_still_held_while_the_scene_fades_back_to_it() {
        TestUtils.getMockPlayer("bane-fade").use { p ->
            stage(p, ASoulsBane.IN_FEAR)
            TolnasRift.enter(p)
            val r = TolnasRift.rift(p)!!
            p.location = TolnasRift.at(r, TolnasRift.FEAR_ENTRY)
            val hole = TolnasRift.at(r, TolnasRift.HOLE_TILES[3].first, TolnasRift.HOLE_TILES[3].second)
            val name = core.api.getScenery(hole)?.name
            val scene = content.quest.asoulsbane.SoulsBaneCutscenes.TolnaLeaves(p) {}
            scene.start()
            scene.end() // the fade: the player is sent back to the rift eight ticks from now
            r.regions.forEach { it.flagInactive(true) } // the empty copy's inactivity check, in that gap
            @Suppress("UNCHECKED_CAST")
            val reserved = core.game.world.map.build.DynamicRegion::class.java.getDeclaredField("RESERVED_AREAS").apply { isAccessible = true }.get(null) as List<Any>
            assertTrue(reserved.any { it === r.regions[0].borders }, "the rift's area was freed for the next copy while the player was on his way back")
            assertEquals(name, core.api.getScenery(hole)?.name)
            TestUtils.advanceTicks(20, false) // back in the rift: the hold lets go
            assertTrue(r.regions.none { it.isPermanent })
            TolnasRift.leave(p, null)
        }
    }

    @Test
    fun starting_sets_the_progress_varbit_to_one() {
        TestUtils.getMockPlayer("bane-start").use { p ->
            startQuest(p, Quests.A_SOULS_BANE)
            assertEquals(ASoulsBane.TALKED_LAUNA, ASoulsBane.stage(p))
            assertEquals(ASoulsBane.TALKED_LAUNA, getVarbit(p, ASoulsBane.PROG))
        }
    }

    @Test
    fun a_rope_on_the_rift_ties_it_once_the_quest_is_started() {
        TestUtils.getMockPlayer("bane-rope").use { p ->
            p.inventory.add(Item(Items.ROPE_954))
            p.location = Location.create(3310, 3451, 0) // beside the rift: the use-with walks there before it runs
            InteractionListeners.run(Item(Items.ROPE_954), Scenery(13968, Location.create(3310, 3452, 0)), IntType.SCENERY, p)
            TestUtils.advanceTicks(5, false)
            assertEquals(0, getVarbit(p, ASoulsBane.RIFTROPE_PRES))
            stage(p, ASoulsBane.TALKED_LAUNA)
            InteractionListeners.run(Item(Items.ROPE_954), Scenery(13968, Location.create(3310, 3452, 0)), IntType.SCENERY, p)
            TestUtils.advanceTicks(5, false)
            assertEquals(1, getVarbit(p, ASoulsBane.RIFTROPE_PRES))
            assertFalse(inInventory(p, Items.ROPE_954))
        }
    }

    @Test
    fun the_helper_names_the_real_confusion_beast_of_the_round() {
        TestUtils.getMockPlayer("bane-confusion").use { p ->
            stage(p, ASoulsBane.IN_CONFUSION)
            TolnasRift.enter(p)
            TolnasRift.enterRoom(p, TolnasRift.Room.CONFUSION)
            val r = TolnasRift.rift(p)!!
            val real = r.npcs.single { it.id == ASoulsBane.CONFUSION_REAL }
            val t = TolnasRift.realBeast(p)!!["target"] as Map<*, *>
            assertEquals(listOf(real.location.x, real.location.y), listOf(t["x"], t["y"]))
            assertEquals("${real.name} (${ASoulsBane.CONFUSION_REAL})", t["name"]) // by id: a fake that wanders nearer is not it
            TolnasRift.leave(p, null)
        }
    }

    @Test
    fun the_hopeless_creatures_first_forms_stay_where_a_player_can_reach_them() {
        TestUtils.getMockPlayer("bane-hopeless").use { p ->
            stage(p, ASoulsBane.IN_HOPELESS)
            TolnasRift.enter(p)
            TolnasRift.enterRoom(p, TolnasRift.Room.HOPELESS)
            val r = TolnasRift.rift(p)!!
            p.location = TolnasRift.at(r, TolnasRift.HOPE_ENTRY)
            val first = r.npcs.filter { it.id == ASoulsBane.HOPELESS_FORMS[0] }
            assertEquals(5, first.size)
            for (n in first) {
                assertFalse(n.isWalks, "${n.location}")
                val path = core.game.world.map.path.Pathfinder.find(p, n)
                assertTrue(path.isSuccessful && !path.isMoveNear, "${n.location}")
            }
            TolnasRift.leave(p, null)
        }
    }

    @Test
    fun the_racks_shown_form_in_the_rift_copy_stands_where_the_rack_does_and_is_reached() {
        TestUtils.getMockPlayer("bane-rack-copy").use { p ->
            stage(p, ASoulsBane.IN_ANGER)
            TolnasRift.enter(p)
            val r = TolnasRift.rift(p)!!
            p.location = TolnasRift.at(r, 3015, 5244)
            val rack = core.game.world.map.RegionManager.getObject(TolnasRift.at(r, 3012, 5243))!!
            val shown = rack.getChild(p)
            assertEquals(rack.location, shown.location)
            val path = core.game.world.map.path.Pathfinder.find(p, shown)
            assertTrue(path.isSuccessful && !path.isMoveNear)
            TolnasRift.leave(p, null)
        }
    }

    @Test
    fun the_rack_gives_one_weapon_at_a_time() {
        TestUtils.getMockPlayer("bane-rack").use { p ->
            TolnasRift.takeFromRack(p, 1)
            assertTrue(inInventory(p, Items.ANGER_SWORD_7806))
            assertEquals(1, getVarbit(p, ASoulsBane.ANGER_WEAPONMULTI))
            TolnasRift.takeFromRack(p, 4)
            assertFalse(inInventory(p, Items.ANGER_SWORD_7806))
            assertTrue(inInventory(p, Items.ANGER_BATTLEAXE_7807))
            TolnasRift.takeFromRack(p, 0)
            assertFalse(inInventory(p, Items.ANGER_BATTLEAXE_7807))
            assertEquals(0, getVarbit(p, ASoulsBane.ANGER_WEAPONMULTI))
        }
    }

    @Test
    fun angry_creatures_take_ten_times_from_their_own_weapon_and_nothing_else() {
        assertEquals(50, TolnasRift.angerHit(Items.ANGER_SWORD_7806, ASoulsBane.ANGRY_UNICORN, 5))
        assertEquals(0, TolnasRift.angerHit(Items.ANGER_SWORD_7806, ASoulsBane.ANGRY_BEAR, 5))
        assertEquals(30, TolnasRift.angerHit(Items.ANGER_SPEAR_7809, ASoulsBane.ANGRY_BEAR, 3))
        assertEquals(20, TolnasRift.angerHit(Items.ANGER_MACE_7808, ASoulsBane.ANGRY_RAT, 2))
        assertEquals(10, TolnasRift.angerHit(Items.ANGER_BATTLEAXE_7807, ASoulsBane.ANGRY_GOBLIN, 1))
        assertEquals(0, TolnasRift.angerHit(Items.RUNE_SCIMITAR_1333, ASoulsBane.ANGRY_GOBLIN, 9))
    }

    @Test
    fun finishing_pays_the_rewards_and_moves_launa_and_tolna() {
        TestUtils.getMockPlayer("bane-finish").use { p ->
            stage(p, ASoulsBane.TOLNA_SURFACE)
            val defence = p.skills.getExperience(Skills.DEFENCE)
            p.questRepository.getQuest(Quests.A_SOULS_BANE).finish(p)
            assertTrue(p.skills.getExperience(Skills.DEFENCE) > defence)
            assertTrue(inInventory(p, Items.COINS_995, 500))
            assertEquals(1, getVarbit(p, ASoulsBane.LAUNA_PRES))
            assertEquals(1, getVarbit(p, ASoulsBane.TOLNA_PRES))
            assertEquals(ASoulsBane.PROG_COMPLETE, getVarbit(p, ASoulsBane.PROG))
        }
    }

    @Test
    fun the_rift_dungeon_needs_the_quest() {
        TestUtils.getMockPlayer("bane-old").use { p ->
            p.questRepository.incrementPoints(5) // the unbuilt quest's rule (its requirements, none, and 5 quest points) no longer opens it
            assertFalse(hasRequirement(p, Quests.A_SOULS_BANE, false))
        }
    }

    @Test
    fun the_helper_names_the_hole_the_reaper_hides_in() {
        TestUtils.getMockPlayer("bane-fear").use { p ->
            stage(p, ASoulsBane.ANGER_DONE)
            TolnasRift.enter(p)
            val r = TolnasRift.rift(p)!!
            core.api.setVarbit(p, ASoulsBane.FEAR_ENEMYDOOR, 2)
            val click = TolnasRift.fearClicks(p)!!.single()
            val (hx, hy) = TolnasRift.HOLE_TILES[2]
            val at = TolnasRift.at(r, hx, hy)
            assertEquals(mapOf("object" to "Dark hole", "x" to at.x, "y" to at.y, "z" to at.z, "option" to "Look-inside"), click)
            TolnasRift.leave(p, null)
        }
    }
}
