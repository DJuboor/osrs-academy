package content

import MockSession
import TestUtils
import content.event.random.InstancedRandomEventBorders
import content.event.random.Pinball
import content.event.random.RandomEventInstance
import core.api.*
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Music
import org.rs09.consts.Sounds

/** What the Pinball event sounds like: its tune in the room, the tag, each post's own sound and the trolls' swat. */
class PinballSoundsTest {
    companion object { init { TestUtils.preTestSetup(); ClassScanner.loadContentInterface(InstancedRandomEventBorders()) } }

    private val posts = listOf(15001 to Location.create(1967, 5046, 0), 15003 to Location.create(1969, 5049, 0),
        15005 to Location.create(1972, 5050, 0), 15007 to Location.create(1975, 5049, 0), 15009 to Location.create(1977, 5046, 0))

    /** The sound effects sent to [session] since the last call: AudioPacket writes them raw, opcode 172 first, then the id. */
    private fun sounds(session: MockSession): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val out = session.receivedPackets.map { it.payload }.filter { it.size == 6 && (it[0].toInt() and 0xff) == 172 }
            .map { ((it[1].toInt() and 0xff) shl 8) or (it[2].toInt() and 0xff) }
        session.receivedPackets.clear()
        return out
    }

    @Test fun theRoomPlaysPinballWizard() {
        TestUtils.getMockPlayer("pinballtune").use { p ->
            Pinball.enter(p)
            Assertions.assertTrue(RandomEventInstance.region(p)!!.musicZones.any { it.musicId == Music.PINBALL_WIZARD_614 },
                "the room's copy plays Pinball Wizard")
            RandomEventInstance.clear(p)
        }
    }

    @Test fun aTagSoundsEveryTimeAScoringPostItsOwnSoundAndTheTrollsSwat() {
        TestUtils.getMockPlayer("pinballsound").use { p ->
            val session = p.session as MockSession
            for (post in posts.indices) {
                setAttribute(p, Pinball.ATTR_SCORE, 0)
                setAttribute(p, "pinball:lit", post)
                sounds(session)
                Pinball.tag(p, Scenery(posts[post].first - 1, posts[post].second))
                Assertions.assertEquals(listOf(Sounds.PILLARTAG_PINBALL_2278, Pinball.POST_SOUNDS[post]), sounds(session),
                    "post ${post + 1} scores: the tag, then its own sound")
            }
            Assertions.assertEquals(5, Pinball.POST_SOUNDS.distinct().size, "five posts, five sounds")

            val wrong = (0 until 5).first { it != getAttribute(p, "pinball:lit", -1) }
            Pinball.tag(p, Scenery(posts[wrong].first, posts[wrong].second))
            Assertions.assertEquals(listOf(Sounds.PILLARTAG_PINBALL_2278), sounds(session), "a dark post: only the tag")

            Pinball.exit(p)
            Assertions.assertTrue(Sounds.TROLL_PINBALL_2284 in sounds(session), "leaving early: the trolls' swat")
        }
    }
}
