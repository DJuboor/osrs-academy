package content

import MockPlayer
import TestUtils
import content.area.mosle.Patchy
import content.quest.zogreflesheaters.OgreCoffins
import core.api.*
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** What the world's odd options do, each from its source; that they answer at all is WorldSweepTest's. */
class WorldOptionsTest {
    companion object { init { Sweep.boot() } }
    private fun with(name: String, body: (MockPlayer) -> Unit) { val p = TestUtils.getMockPlayer("world-options-$name", rights = Rights.REGULAR_PLAYER); try { body(p) } finally { p.close() } }
    private fun coins(p: MockPlayer) = amountInInventory(p, 995)

    @Test fun patchy_sews_for_500_and_unpicks_for_600() = with("patchy") { p ->
        for (s in Patchy.SEAMS) {
            p.inventory.clear(); listOf(Item(995, 1100), Item(s.a), Item(s.b)).forEach { p.inventory.add(it) }
            assertTrue(Patchy.sew(p, s)); assertEquals(600, coins(p)); assertTrue(inInventory(p, s.into) && !inInventory(p, s.a) && !inInventory(p, s.b), "${s.into}")
            val back = Patchy.unpickable(p).single()
            assertTrue(Patchy.unpick(p, back)); assertEquals(0, coins(p)); assertTrue(inInventory(p, back.a) && inInventory(p, back.b) && !inInventory(p, s.into))
        }
        p.inventory.clear(); val s = Patchy.SEAMS[0]; listOf(Item(995, 499), Item(s.a), Item(s.b)).forEach { p.inventory.add(it) }
        assertFalse(Patchy.sew(p, s)); assertTrue(inInventory(p, s.a) && inInventory(p, s.b) && coins(p) == 499)
        assertEquals(listOf(8924), Patchy.SEAMS.filter { it.a == 7112 && it.b == 1025 }.map { it.into }, "the white bandana, its right eye")
        for (x in Patchy.SEAMS) for (id in listOf(x.a, x.b, x.into)) assertFalse(Item(id).noteChange == -1 && !Item(id).definition.isUnnoted, "$id is a note")
    }

    @Test fun an_ogre_coffin_opens_to_its_key_or_a_thief() = with("coffin") { p ->
        val coffin = Scenery(6848, Location.create(2484, 3050, 0)); p.location = Location.create(2484, 3049, 0)
        p.inventory.add(Item(OgreCoffins.KEY, 1))
        OgreCoffins.open(p, coffin); assertTrue(inInventory(p, OgreCoffins.KEY), "Grish first")
        setQuestStage(p, content.data.Quests.ZOGRE_FLESH_EATERS, 1)
        OgreCoffins.open(p, coffin); assertFalse(inInventory(p, OgreCoffins.KEY)); assertTrue(p.inventory.toArray().any { it != null }, "something inside")
        assertEquals(listOf(10, 50, 15, 75), listOf(OgreCoffins.chance(20, false), OgreCoffins.chance(99, false), OgreCoffins.chance(20, true), OgreCoffins.chance(99, true)))
        p.skills.setStaticLevel(Skills.THIEVING, 99); p.skills.setLevel(Skills.THIEVING, 99); val xp = p.skills.getExperience(Skills.THIEVING)
        repeat(30) { p.removeAttribute("combat-time") /* the zogres about */; p.interfaceManager.closeChatbox(); p.skills.setLevel(Skills.THIEVING, 99); p.skills.lifepoints = 99; OgreCoffins.pick(p, coffin); TestUtils.advanceTicks(5, false); p.location = Location.create(2484, 3049, 0) }
        assertTrue(p.skills.getExperience(Skills.THIEVING) >= xp + 27, "a lock picked in thirty tries")
    }

    @Test fun a_pit_not_set_for_want_of_logs_is_not_counted() = with("pit") { p ->
        content.skill.hunter.HunterManager().login(p); p.skills.setStaticLevel(Skills.HUNTER, 99); p.skills.setLevel(Skills.HUNTER, 99)
        val pit = core.game.world.map.RegionManager.getObject(Location.create(2766, 3010, 0))!!
        repeat(8) { core.game.interaction.InteractionListeners.run(19227, core.game.interaction.IntType.SCENERY, "trap", p, pit.getChild(p).let { pit }); TestUtils.advanceTicks(12, false) }
        assertEquals(0, p.getAttribute("pitfall:count", 0))
    }

    @Test fun a_lean_on_the_arena_s_wall_ends_with_a_step() = with("lean") { p ->
        val wall = core.game.world.map.RegionManager.getObject(3360, 3215, 0, 3079)!!; p.location = Location.create(3360, 3214, 0)
        content.area.alkharid.ArenaWalls.lean(p, wall); TestUtils.advanceTicks(5, false)
        assertEquals(wall.location, p.location); assertTrue(p.pulseManager.hasPulseRunning())
        p.walkingQueue.reset(); p.pulseManager.clear()
        assertEquals(0x328, p.appearance.standAnimation, "standing as anyone does")
    }

    /** Where each click leaves [p], the next one can be walked to from; each landing follows. */
    private fun way(p: MockPlayer, from: Location, vararg clicks: Triple<Int, String, Location>): List<Location> {
        p.location = from
        return clicks.map { (id, option, at) ->
            val o = core.game.world.map.RegionManager.getObject(at.x, at.y, at.z, id)!!
            assertTrue(core.game.world.map.path.Pathfinder.find(p.location, o).let { it.isSuccessful && !it.isMoveNear }, "$option $id at $at from ${p.location}")
            var tries = 0; var landed = false
            while (!landed && tries++ < 40) { // a trip on the ice ends a walk: he clicks again
                core.game.interaction.InteractionListeners.run(id, core.game.interaction.IntType.SCENERY, option, p, o)
                var still = 0; var last = p.location
                for (t in 0 until 200) { TestUtils.advanceTicks(1, false); if (p.location.z != last.z || p.location.getDistance(last) > 3) landed = true; still = if (p.location == last) still + 1 else 0; last = p.location; if (still > 4) break }
            }
            p.location
        }
    }
    private fun done(p: MockPlayer, q: content.data.Quests) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), 100)

    @Test fun the_ice_path_goes_up_and_comes_down() = with("ice") { p ->
        done(p, content.data.Quests.DESERT_TREASURE); p.equipment.replace(Item(3107), 10)
        val l = way(p, Location.create(2838, 3805, 0), Triple(6455, "use", Location.create(2838, 3804, 0)), Triple(6461, "go-through", Location.create(2853, 3808, 1)),
            Triple(6456, "step-off", Location.create(2852, 3810, 2)), Triple(6455, "use", Location.create(2838, 3804, 1)))
        assertEquals(listOf(1, 2, 1, 0), l.map { it.z }); assertEquals(Location.create(2838, 3805, 0), l.last())
    }

    @Test fun movario_s_study_lets_one_out_into_the_first_room_and_back() = with("study") { p ->
        done(p, content.data.Quests.WHILE_GUTHIX_SLEEPS)
        val door = Location.create(2075, 4377, 1); val out = Location.create(2003, 4379, 0)
        way(p, Location.create(2070, 4377, 1), Triple(40902, "open", door), Triple(40902, "open", out), Triple(40902, "open", door), Triple(40900, "climb-down", Location.create(2004, 4396, 0)))
    }

    @Test fun the_tzhaar_mine_is_entered_worked_and_left() = with("mine") { p ->
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.TOKTZ_KET_DILL), content.quest.toktzketdill.TokTzKetDill.PERMITTED)
        val mouth = Triple(31292, "go-through", Location.create(2526, 5181, 0))
        way(p, Location.create(2527, 5178, 0), mouth)
        for (s in core.game.system.config.NPCSpawner.spawns().filter { it.id in listOf(7751, 7757, 7759, 7761, 7763, 7765) }) {
            val n = core.game.node.entity.npc.NPC.create(s.id, s.location); n.isWalks = false; n.init()
            assertTrue(core.game.world.map.path.Pathfinder.find(p.location, n).let { it.isSuccessful && !it.isMoveNear }, "${n.name} from ${p.location}"); n.isRespawn = false; n.clear()
        }
        way(p, p.location, Triple(31292, "go-through", Location.create(2542, 5190, 0)), mouth)
        assertEquals(content.quest.toktzketdill.TokTzKetDillListeners.MINE_IN, p.location)
    }
}
