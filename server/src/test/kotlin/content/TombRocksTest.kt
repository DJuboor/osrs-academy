package content

import MockPlayer
import TestUtils
import content.quest.shilovillage.ShiloVillage
import core.api.getScenery
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Rocks climbed by clicking them: whoever clicks on in the middle still lands, and OSRS's levels and landings hold. */
class TombRocksTest {
    companion object { init { Sweep.boot() } }

    private fun at(x: Int, y: Int) = Location.create(x, y, 0)

    private fun player(name: String, agility: Int = 99): MockPlayer = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also { p ->
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.skills.lifepoints = 99
        p.skills.setStaticLevel(Skills.AGILITY, agility); p.skills.setLevel(Skills.AGILITY, agility)
        p.equipment.replace(Item(Items.CLIMBING_BOOTS_3105), 10)
    }

    /** Climbs the rock [id] on [rock] from [from], and with [impatient] clicks it again and walks off every tick; returns where the player ends up. */
    private fun climb(p: MockPlayer, id: Int, rock: Location, from: Location, impatient: Boolean = false): Location {
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox(); p.unlock(); p.walkingQueue.reset(); p.skills.lifepoints = 99
        p.location = from; TestUtils.advanceTicks(2, false)
        PacketProcessor.enqueue(Packet.SceneryAction(p, 0, id, rock.x, rock.y))
        repeat(14) { t ->
            TestUtils.advanceTicks(1, false)
            if (impatient && t in 1..9) PacketProcessor.enqueue(if (t % 2 == 0) Packet.WorldspaceWalk(p, from.x, from.y, false) else Packet.SceneryAction(p, 0, id, rock.x, rock.y))
        }
        if (impatient) TestUtils.advanceTicks(14, false) // a click after a fall climbs again
        return p.location
    }

    @Test fun clicks_on_the_way_never_leave_anyone_halfway_up_bervirius_rocks() = player("rocks-bervi").use { p ->
        var out = 0
        repeat(40) {
            val end = climb(p, 2236, at(2765, 9376), at(2764, 9376), impatient = it % 2 == 0)
            if (end == at(2765, 2976)) out++ else assertTrue(end.x in 2760..2765 && end.y in 9374..9378, "left at $end")
        }
        assertTrue(out >= 30, "out $out times of 40 at level 99") // 251 in 256
    }

    @Test fun the_crevice_into_his_tomb_lets_everyone_in_or_out_again() = player("rocks-crevice").use { p ->
        setAttribute(p, ShiloVillage.ATTR_BURIED_ZAD_CORPSE, true)
        val rocks = (2755..2770).flatMap { x -> (2980..2995).map { y -> at(x, y) } }.first { getScenery(it)?.id == 2234 }
        var ins = 0
        repeat(20) {
            p.unlock(); p.walkingQueue.reset(); p.skills.lifepoints = 99; p.location = at(2762, 2989); TestUtils.advanceTicks(2, false)
            InteractionListeners.run(2234, IntType.SCENERY, "search", p, getScenery(rocks)!!); TestUtils.advanceTicks(4, false)
            for (b in intArrayOf(0, 2, 0)) { p.dialogueInterpreter.handle(0, b); TestUtils.advanceTicks(2, false) }
            repeat(14) { PacketProcessor.enqueue(Packet.WorldspaceWalk(p, 2761, 2987, false)); TestUtils.advanceTicks(1, false) }
            TestUtils.advanceTicks(6, false)
            if (p.location.y > 9000) ins++ else assertTrue(p.location.y < 2990 && !p.locks.isMovementLocked, "left at ${p.location}")
        }
        assertTrue(ins >= 12, "in $ins times of 20 at level 99")
    }

    @Test fun leaving_the_game_halfway_puts_you_back_at_the_foot() = player("rocks-logout").use { p ->
        p.location = at(2764, 9376); TestUtils.advanceTicks(2, false)
        PacketProcessor.enqueue(Packet.SceneryAction(p, 0, 2236, 2765, 9376))
        repeat(12) { if (p.location != at(2767, 9375)) TestUtils.advanceTicks(1, false) }
        assertEquals(at(2767, 9375), p.location)
        p.logoutListeners.values.toList().forEach { it(p) }
        assertEquals(at(2764, 9376), p.location)
    }

    @Test fun rashiliyias_rocks_go_both_ways_through_clicks() = player("rocks-rashi").use { p ->
        for (impatient in listOf(false, true)) {
            assertTrue(climb(p, 2257, at(2929, 9511), at(2929, 9510), impatient).y >= 9515, "up")
            assertTrue(climb(p, 2257, at(2928, 9515), at(2928, 9516), impatient).y <= 9511, "down")
        }
    }

    @Test fun arandars_rocks_ask_for_osrs_levels_from_any_tile_beside_them() {
        for ((level, rock, id) in listOf(Triple(59, at(2344, 3295), 9297), Triple(68, at(2338, 3285), 9297), Triple(85, at(2337, 3253), 9297))) {
            val from = when (level) { 59 -> at(2344, 3294); 68 -> at(2338, 3286); else -> at(2338, 3253) }
            val to = when (level) { 59 -> at(2346, 3300); 68 -> at(2338, 3281); else -> at(2332, 3252) }
            player("rocks-arandar-$level", level - 1).use { assertEquals(from, climb(it, id, rock, from), "below $level") }
            player("rocks-arandar-at-$level", level).use { assertEquals(to, climb(it, id, rock, from), "at $level") }
        }
        player("rocks-arandar-side", 68).use { assertEquals(at(2338, 3286), climb(it, 9296, at(2338, 3282), at(2337, 3282))) }
    }

    @Test fun trollheims_and_yanilles_rocks_lead_somewhere() {
        player("rocks-wild").use { assertEquals(at(2950, 3681), climb(it, 9327, at(2947, 3678), at(2946, 3678))) }
        player("rocks-43", 43).use { assertEquals(at(2878, 3668), climb(it, 9304, at(2878, 3666), at(2878, 3665))) }
        player("rocks-4", 4).use { assertEquals(at(2561, 3108), climb(it, 2298, at(2561, 3108), at(2561, 3108))) }
        player("rocks-5", 5).use { assertEquals(at(2561, 3111), climb(it, 2298, at(2561, 3108), at(2561, 3108))) }
    }
}
