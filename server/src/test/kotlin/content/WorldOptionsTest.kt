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
}
