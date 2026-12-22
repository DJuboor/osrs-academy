package content

import MockSession
import TestUtils
import content.event.random.EvilTwin
import content.event.random.InstancedRandomEventBorders
import content.event.random.RandomEventInstance
import content.event.random.RandomEvents
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Music
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

/** Molly's claw as OSRS has it: its sounds and the room's tune, the suspects keeping apart, and the catch put in the cage. */
class EvilTwinClawTest {
    companion object { init { TestUtils.preTestSetup(); ClassScanner.loadContentInterface(InstancedRandomEventBorders()) } }

    private val look = 4
    private val cries = setOf(Sounds.FEMALE_HIT_506, Sounds.FEMALE_HIT_507, Sounds.FEMALE_HIT2_508, Sounds.FEMALE_HIT_2_510)

    /** The sound effects sent since the last call: AudioPacket writes them raw, opcode 172 first, then the id. */
    private fun sounds(p: Player): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.session as MockSession
        val out = session.receivedPackets.map { it.payload }.filter { it.size == 6 && (it[0].toInt() and 0xff) == 172 }
            .map { ((it[1].toInt() and 0xff) shl 8) or (it[2].toInt() and 0xff) }
        session.receivedPackets.clear()
        return out
    }

    private fun start(p: Player) {
        p.location = EvilTwin.enter(p, look)
        setAttribute(p, EvilTwin.ATTR_LOOK, look)
        EvilTwin.setState(p, 1)
        val base = RandomEventInstance.region(p)!!.baseLocation
        p.location = base.transform(1870 - 1856, 5136 - 5120, 0)
        EvilTwin.openPanel(p)
        sounds(p)
    }
    private fun at(p: Player, l: Location) = RandomEventInstance.region(p)!!.baseLocation.let { l.x - it.x + 1856 to l.y - it.y + 5120 }
    private fun tile(p: Player, x: Int, y: Int) = RandomEventInstance.region(p)!!.baseLocation.transform(x - 1856, y - 5120, 0)
    private fun has(p: Player, id: Int, x: Int, y: Int) = tile(p, x, y).let { RegionManager.getObject(it.x, it.y, 0, id) != null }

    /** Puts the suspect with this look under the claw (moved one row into the pen) and grabs. */
    private fun grab(p: Player, wanted: (NPC) -> Boolean): NPC {
        val npc = EvilTwin.pen(p)!!.suspects.map { it.npc }.first(wanted)
        val claw = getAttribute(p, "eviltwin:claw", intArrayOf(0, 0))
        EvilTwin.pen(p)!!.suspects.forEach { it.goal = null }
        val under = tile(p, claw[0], claw[1])
        EvilTwin.pen(p)!!.suspects.firstOrNull { it.npc.location == under }?.npc?.location = npc.location // whoever stands there makes room
        npc.location = under
        EvilTwin.button(p, 28)
        return npc
    }

    @Test fun theRoomPlaysHeadToHead() {
        TestUtils.getMockPlayer("twintune").use { p ->
            start(p)
            Assertions.assertTrue(RandomEventInstance.region(p)!!.musicZones.any { it.musicId == Music.HEAD_TO_HEAD_612 })
            EvilTwin.leave(p)
        }
    }

    @Test fun suspectsNeverShareATile() {
        TestUtils.getMockPlayer("twinwalk").use { p ->
            start(p)
            val pen = EvilTwin.pen(p)!!
            val from = pen.suspects.map { it.npc.location }
            Assertions.assertEquals(5, from.toSet().size, "each starts on a tile of her own")
            var moved = false
            repeat(400) {
                TestUtils.advanceTicks(1, false)
                val now = pen.suspects.map { it.npc.location }
                Assertions.assertEquals(5, now.toSet().size, "tick $it: ${now.map { l -> at(p, l) }}")
                Assertions.assertTrue(now.all { l -> l in pen.floor }, "all in the pen")
                if (now != from) moved = true
            }
            Assertions.assertTrue(moved, "and they do walk about")
            EvilTwin.leave(p)
        }
    }

    @Test fun theTwinIsCarriedToTheCageAndPutOnItsFloor() {
        TestUtils.getMockPlayer("twincatch").use { p ->
            start(p)
            EvilTwin.button(p, 29)
            Assertions.assertEquals(listOf(Sounds.TWIN_MOVE_CRANE_2273), sounds(p), "an arrow moves the claw with a sound")
            val npc = grab(p) { it.id == EvilTwin.suspectFor(look) }
            val first = sounds(p)
            Assertions.assertEquals(Sounds.TWIN_LOWER_CRANE_2272, first.first(), "the claw goes down")
            Assertions.assertTrue(first.size == 2 && first[1] in cries, "and she cries out: $first")
            EvilTwin.button(p, 29)
            Assertions.assertEquals(listOf<Int>(), sounds(p), "the panel waits for the claw")
            val heard = ArrayList<Int>(); var hung = false; var t = 0
            while (EvilTwin.state(p) != 2 && t++ < 40) {
                TestUtils.advanceTicks(1, false); heard += sounds(p)
                if (npc.id == EvilTwin.inClawFor(look)) hung = true
            }
            Assertions.assertTrue(hung, "she hangs in the claw on the way")
            Assertions.assertEquals(listOf(Sounds.TWIN_MOVE_CRANE_LOOP_2270, Sounds.TWIN_CRANE_DROP_2271), heard)
            Assertions.assertEquals(EvilTwin.suspectFor(look), npc.id, "out of the claw: the model that stands on the floor")
            Assertions.assertEquals(1866 to 5124, at(p, npc.location), "in the middle of the cage")
            Assertions.assertTrue(has(p, 14976, 1866, 5124) && has(p, 14977, 1866, 5124), "the claw and its mark are over the cage")
            Assertions.assertNull(p.interfaceManager.singleTab, "the panel closed")
            TestUtils.advanceTicks(20, false)
            Assertions.assertEquals(1866 to 5124, at(p, npc.location), "and she stays there")
            EvilTwin.leave(p)
        }
    }

    @Test fun anInnocentGoesInTheCageTooAndTheClawTakesNobodyOut() {
        TestUtils.getMockPlayer("twinwrong").use { p ->
            start(p)
            EvilTwin.button(p, 29)
            val npc = grab(p) { it.id != EvilTwin.suspectFor(look) }
            var t = 0
            while (EvilTwin.pen(p)!!.busy && t++ < 40) TestUtils.advanceTicks(1, false)
            TestUtils.advanceTicks(3, false)
            Assertions.assertEquals(1, getAttribute(p, "eviltwin:tries", 0))
            Assertions.assertEquals(1, EvilTwin.state(p), "one more try")
            Assertions.assertEquals(1865 to 5124, at(p, npc.location), "aside in the cage, room for the next")
            Assertions.assertEquals(EvilTwin.IFACE, p.interfaceManager.singleTab?.id, "the panel stays for the second try")
            sounds(p)
            EvilTwin.button(p, 28)
            Assertions.assertFalse(EvilTwin.pen(p)!!.busy, "nothing is lowered over the cage")
            Assertions.assertEquals(1, getAttribute(p, "eviltwin:tries", 0), "and no try is spent")
            Assertions.assertEquals(listOf<Int>(), sounds(p))
            // an empty grab spends the last one
            EvilTwin.pen(p)!!.suspects.clear()
            repeat(6) { EvilTwin.button(p, 31) }
            EvilTwin.button(p, 28)
            TestUtils.advanceTicks(8, false)
            Assertions.assertEquals(3, EvilTwin.state(p), "out of tries")
            EvilTwin.leave(p)
        }
    }

    /** Leaving while the claw carries someone: nothing left to run touches the next copy. */
    @Test fun leavingMidCarryEndsIt() {
        TestUtils.getMockPlayer("twinleave").use { p ->
            start(p)
            EvilTwin.button(p, 29)
            grab(p) { it.id == EvilTwin.suspectFor(look) }
            TestUtils.advanceTicks(6, false)
            EvilTwin.leave(p)
            start(p)
            TestUtils.advanceTicks(30, false)
            Assertions.assertEquals(1, EvilTwin.state(p), "a new round is not won by the old one")
            Assertions.assertEquals(5, EvilTwin.pen(p)!!.suspects.size)
            EvilTwin.leave(p)
        }
    }

    /** Logged in again mid-event: back in a fresh room, the twin among the suspects is this Molly's. */
    @Test fun aLoginGoesBackToMolly() {
        TestUtils.getMockPlayer("twinlogin").use { p ->
            RandomEventInstance.makeMandatory(p, RandomEvents.EVIL_TWIN)
            RandomEventInstance.recapture(p)
            TestUtils.advanceTicks(3, false)
            val region = RandomEventInstance.region(p)!!
            Assertions.assertEquals(region.id, p.location.regionId, "still in the room")
            val twin = EvilTwin.suspectFor(EvilTwin.look(p))
            Assertions.assertTrue(region.NPCs.any { it.id == NPCs.MOLLY_3892 + EvilTwin.look(p) }, "Molly has the look that is remembered")
            Assertions.assertEquals(1, EvilTwin.pen(p)!!.suspects.count { it.npc.id == twin }, "and her twin is in the pen")
            EvilTwin.leave(p)
        }
    }

    @Test fun outOfTriesMollyThrowsThePlayerAway() {
        TestUtils.getMockPlayer("twinthrown").use { p ->
            setAttribute(p, "/save:original-loc", Location.create(3222, 3218, 0))
            start(p)
            EvilTwin.fail(p)
            TestUtils.advanceTicks(8, false)
            Assertions.assertTrue(p.location in EvilTwin.FAILURE, "${p.location}")
            Assertions.assertNull(getAttribute<Location?>(p, "/save:original-loc", null))
        }
    }

    @Test fun mollyOnlyThrowsAPlayerWhereTheyCanStand() {
        for (l in EvilTwin.FAILURE) Assertions.assertFalse(RegionManager.isClipped(l), "$l")
    }
}
