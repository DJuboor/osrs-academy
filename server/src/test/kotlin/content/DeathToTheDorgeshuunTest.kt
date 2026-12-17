package content

import TestUtils
import content.data.Quests
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun
import content.quest.deathtothedorgeshuun.DttdListeners
import content.quest.deathtothedorgeshuun.DttdStoreroom
import content.quest.deathtothedorgeshuun.DttdZanik
import core.api.getVarbit
import core.api.setVarbit
import core.game.event.SelfDeathEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.impl.WalkingQueue
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Death to the Dorgeshuun: the start, the robes Zanik needs, the tour's checklist, and the city door at the end. */
class DeathToTheDorgeshuunTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DeathToTheDorgeshuun())
            QuestRepository.register(content.quest.thelosttribe.LostTribe())
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEATH_TO_THE_DORGESHUUN), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    // the city's north-west stairs said "The ladder doesn't seem to lead anywhere."
    @Test
    fun the_city_s_north_west_stairs_climb_up() {
        TestUtils.getMockPlayer("dk-stairs").use { p ->
            val stairs = RegionManager.getObject(Location.create(2720, 5359, 0))!!
            p.location = Location.create(2720, 5357, 0)
            core.game.global.action.ClimbActionHandler.climbLadder(p, stairs, "climb-up")
            TestUtils.advanceTicks(4, false)
            assertEquals(1, p.location.z, "at ${p.location}")
            assertFalse(RegionManager.isClipped(p.location))
        }
    }

    @Test
    fun mistag_starts_it_only_with_the_lost_tribe_and_23_agility_and_thieving() {
        TestUtils.getMockPlayer("dttd-start").use { p ->
            assertFalse(DttdZanik.start(p))
            done(p, Quests.THE_LOST_TRIBE)
            p.skills.setStaticLevel(Skills.AGILITY, 23); p.skills.setLevel(Skills.AGILITY, 23)
            p.skills.setStaticLevel(Skills.THIEVING, 23); p.skills.setLevel(Skills.THIEVING, 23)
            assertTrue(DttdZanik.start(p))
            assertEquals(DeathToTheDorgeshuun.TALKED_MISTAG, DeathToTheDorgeshuun.stage(p))
            assertEquals(1, getVarbit(p, DeathToTheDorgeshuun.VB_MAIN))
            assertEquals(1, getVarbit(p, DeathToTheDorgeshuun.VB_IN_CELLAR), "Zanik is not in the cellar to be met")
        }
    }

    @Test
    fun zanik_needs_two_full_sets_of_robes() {
        TestUtils.getMockPlayer("dttd-robes").use { p ->
            for (id in DeathToTheDorgeshuun.HAM_SET) p.inventory.add(Item(id, 1))
            assertFalse(DeathToTheDorgeshuun.hasTwoSets(p))
            for (id in DeathToTheDorgeshuun.HAM_SET.dropLast(1)) p.inventory.add(Item(id, 1))
            assertFalse(DeathToTheDorgeshuun.hasTwoSets(p))
            p.inventory.add(Item(DeathToTheDorgeshuun.HAM_SET.last(), 1))
            assertTrue(DeathToTheDorgeshuun.hasTwoSets(p))
        }
    }

    @Test
    fun the_tour_is_done_when_all_six_sights_are_seen() {
        TestUtils.getMockPlayer("dttd-tour").use { p ->
            stage(p, DeathToTheDorgeshuun.TOUR)
            val sights = intArrayOf(DeathToTheDorgeshuun.VB_DUKE, DeathToTheDorgeshuun.VB_CITIZENS, DeathToTheDorgeshuun.VB_PRIEST,
                DeathToTheDorgeshuun.VB_GOBLINS, DeathToTheDorgeshuun.VB_SHOP)
            for (v in sights) DttdZanik.toured(p, v)
            assertFalse(DeathToTheDorgeshuun.tourDone(p))
            DttdZanik.toured(p, DeathToTheDorgeshuun.VB_SUN)
            assertTrue(DeathToTheDorgeshuun.tourDone(p))
        }
    }

    @Test
    fun the_storeroom_copy_shows_the_meeting_doors_to_listen_at() {
        DttdListeners().defineListeners()
        TestUtils.getMockPlayer("dttd-listen").use { p ->
            stage(p, DeathToTheDorgeshuun.STOREROOM)
            // a mock player has no last step yet, which the storeroom zone's location update reads on the way in
            WalkingQueue::class.java.getDeclaredField("footPrint").apply { isAccessible = true }.set(p.walkingQueue, DttdStoreroom.HIDEOUT_TRAPDOOR)
            DttdStoreroom.enter(p)
            val s = DttdStoreroom.state(p)!!
            for (i in 0..1) {
                val door = RegionManager.getObject(DttdStoreroom.local(s, DttdStoreroom.DOOR.transform(i, 0, 0)))!!
                assertEquals(DttdListeners.DOORS[i], door.id, "the map's plain Large door has only Open")
                assertNotNull(InteractionListeners.get(door.id, IntType.SCENERY.ordinal, "listen-at"))
            }
            DttdStoreroom.cleanup(p)
        }
    }

    @Test
    fun the_city_door_opens_only_after_the_quest() {
        TestUtils.getMockPlayer("dttd-door").use { p ->
            assertFalse(DttdListeners.cityDoor(p))
            stage(p, DeathToTheDorgeshuun.COMPLETE)
            p.questRepository.getQuest(Quests.DEATH_TO_THE_DORGESHUUN).updateVarps(p)
            assertEquals(DeathToTheDorgeshuun.VARBIT_COMPLETE, getVarbit(p, DeathToTheDorgeshuun.VB_MAIN))
            assertTrue(DttdListeners.cityDoor(p))
        }
    }

    @Test
    fun the_store_room_entry_reaches_the_tile_behind_the_first_guard() {
        // the 2009 map: the ladder up stands at 2567,5185 and the floor beside it runs east; 2567,5186 is wall
        TestUtils.getMockPlayer("dttd-entry").use { p ->
            DttdStoreroom.enter(p)
            TestUtils.advanceTicks(3, false)
            val s = DttdStoreroom.state(p)!!
            assertEquals(DttdStoreroom.ENTRY, DttdStoreroom.global(s, p.location))
            val path = core.game.world.map.path.Pathfinder.find(p, DttdStoreroom.local(s, DttdStoreroom.BEHIND_G1))
            assertTrue(path.isSuccessful && !path.isMoveNear, "no walk from the entry to behind guard 1")
            DttdStoreroom.cleanup(p)
        }
    }

    @Test
    fun the_lure_answer_calls_zanik_back_sets_her_at_the_corridor_end_and_walks_round_to_guard_4() {
        TestUtils.getMockPlayer("dttd-lure").use { p ->
            DttdStoreroom.enter(p)
            TestUtils.advanceTicks(3, false)
            val s = DttdStoreroom.state(p)!!
            for (i in 0..2) setVarbit(p, DeathToTheDorgeshuun.VB_GUARD_DEAD[i], 1)
            val zanik = DttdZanik.current(p)!!
            fun at(x: Int, y: Int) = DttdStoreroom.local(s, Location.create(x, y, 0))
            fun move() = DttdStoreroom.lureMove(p)!!
            // waiting where guard 3 was shot: called back
            zanik.waiting = true
            assertEquals(listOf("Follow me!"), move()["dialogue"])
            // following, and on the tile behind the player at the corridor's end: told to wait
            zanik.waiting = false
            zanik.location = at(2575, 5195)
            p.location = at(2576, 5195)
            assertEquals(listOf("Wait here."), move()["dialogue"])
            // waiting there: the walk to the bottom of the east corridor
            zanik.waiting = true
            val to = move()["target"] as Map<*, *>
            assertEquals(at(2577, 5191).x to at(2577, 5191).y, to["x"] to to["y"])
            DttdStoreroom.cleanup(p)
        }
    }

    @Test
    fun zanik_told_to_wait_stays_put_when_the_player_walks_away() {
        TestUtils.getMockPlayer("dttd-wait").use { p ->
            DttdStoreroom.enter(p)
            TestUtils.advanceTicks(3, false)
            val s = DttdStoreroom.state(p)!!
            fun at(x: Int, y: Int) = DttdStoreroom.local(s, Location.create(x, y, 0))
            val zanik = DttdZanik.current(p)!!
            zanik.properties.teleportLocation = at(2575, 5195)
            p.properties.teleportLocation = at(2576, 5195)
            TestUtils.advanceTicks(3, false) // following: her walk after the player is under way
            zanik.waiting = true
            val told = zanik.location
            p.walkingQueue.reset(); p.walkingQueue.addPath(at(2577, 5191).x, at(2577, 5191).y)
            TestUtils.advanceTicks(8, false)
            assertEquals(at(2577, 5191), p.location)
            assertEquals(told, zanik.location, "Zanik walked after the player while told to wait")
            DttdStoreroom.cleanup(p)
        }
    }

    @Test
    fun zanik_told_to_wait_at_guard_fives_corridor_stays_there() {
        // that spot is 17 tiles from where she joins you by the ladder: past 1.5x her walk radius she walked back to it
        TestUtils.getMockPlayer("dttd-wait5").use { p ->
            DttdStoreroom.enter(p)
            TestUtils.advanceTicks(3, false)
            val s = DttdStoreroom.state(p)!!
            fun at(x: Int, y: Int) = DttdStoreroom.local(s, Location.create(x, y, 0))
            val zanik = DttdZanik.current(p)!!
            zanik.waiting = true // told to wait, then (as when she has walked there with you) standing on the spot
            zanik.properties.teleportLocation = at(2577, 5200)
            p.properties.teleportLocation = at(2566, 5203) // gone round to the lure tile
            TestUtils.advanceTicks(14, false)
            assertEquals(at(2577, 5200), zanik.location, "Zanik walked off guard 5's spot while told to wait")
            DttdStoreroom.cleanup(p)
        }
    }

    @Test
    fun the_ham_jail_cell_is_left_by_picking_its_lock_and_entered_freely() {
        // jailed after the store room (DttdStoreroom.JAIL): the cell door (5501) had no lock to pick and never opened
        TestUtils.getMockPlayer("dttd-cell").use { p ->
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.THIEVING, 30)
            val door = core.api.getScenery(Location.create(3183, 9611, 0))!!
            val handler = content.skill.thieving.PickableDoorHandler().also { it.newInstance(null) }
            p.location = DttdStoreroom.JAIL
            handler.handle(p, door, "open")
            assertEquals(DttdStoreroom.JAIL, p.location) // locked from inside
            var tries = 0
            while (p.location.x > 3182 && tries++ < 40) { handler.handle(p, door, "pick-lock"); TestUtils.advanceTicks(4, false) }
            assertTrue(p.location.x <= 3182, "never out of the cell: ${p.location}")
            handler.handle(p, door, "open") // from outside the cell, the door simply opens
            TestUtils.advanceTicks(4, false)
            assertTrue(p.location.x >= 3183, "the cell door would not open from outside: ${p.location}")
        }
    }

    /** The body went with everything else on a death in the swamp caves, and Juna then knew nothing of Zanik. */
    @Test
    fun zanik_s_body_lost_on_a_death_lies_outside_the_hideout_again() {
        TestUtils.getMockPlayer("dttd-body").use { p ->
            DttdListeners().login(p)
            stage(p, DeathToTheDorgeshuun.ZANIK_DEAD)
            p.inventory.add(Item(DeathToTheDorgeshuun.ZANIK_BODY))
            p.dispatch(SelfDeathEvent(p))
            assertEquals(0, DeathToTheDorgeshuun.vb(p, DeathToTheDorgeshuun.VB_CORPSE), "still carried")
            p.inventory.clear()
            p.dispatch(SelfDeathEvent(p))
            assertEquals(1, DeathToTheDorgeshuun.vb(p, DeathToTheDorgeshuun.VB_CORPSE))
        }
    }
}
