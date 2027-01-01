package tests

import MockSession
import TestUtils
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A player whose track is not playing is sent it once, not every 20 ticks, and again once after a track ends (after its
 *  rest); the world's own choice of the track playing is not sent again, a player's click on it in the music tab is. */
class MusicTickTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun anIdlePlayerIsSentItsTrackOnceAndAgainAfterItEnds() {
        val p = TestUtils.getMockPlayer("musictick")
        val session = p.session as MockSession
        fun sent(ticks: Int): Int {
            core.net.packet.PacketWriteQueue.flush()
            session.clear()
            repeat(ticks) { GameWorld.ticks++; p.musicPlayer.tick() }
            core.net.packet.PacketWriteQueue.flush()
            return session.getPacketsWithOpcode(4).size
        }
        p.musicPlayer.isPlaying = false // its track ended (Packet.TrackFinished, not looping)
        assertEquals(1, sent(100), "five resends' worth of ticks, one packet")
        p.musicPlayer.isPlaying = false // and ended again
        assertEquals(1, sent(100), "the ended track again, once")
        p.close()
    }

    @Test fun anotherAreasTrackDoesNotWaitOutTheRest() {
        val p = TestUtils.getMockPlayer("musicborder")
        val session = p.session as MockSession
        p.location = core.game.world.map.Location.create(3222, 3218, 0) // Lumbridge
        p.zoneMonitor.updateLocation(p.location)
        repeat(60) { GameWorld.ticks++; p.musicPlayer.tick() }
        val lumbridge = p.musicPlayer.currentMusicId
        p.musicPlayer.isPlaying = false // it ends as they walk into Varrock
        core.net.packet.PacketWriteQueue.flush()
        session.clear()
        p.location = core.game.world.map.Location.create(3213, 3424, 0)
        p.zoneMonitor.updateLocation(p.location)
        repeat(core.game.node.entity.player.link.music.MusicPlayer.AREA_HOLD_TICKS + 1) { GameWorld.ticks++; p.musicPlayer.tick(); p.zoneMonitor.updateLocation(p.location) }
        core.net.packet.PacketWriteQueue.flush()
        assertEquals(1, session.getPacketsWithOpcode(4).size)
        assertEquals(true, p.musicPlayer.currentMusicId != lumbridge)
        p.close()
    }

    @Test fun movingWhereATrackPlaysSendsItOnce() {
        val p = TestUtils.getMockPlayer("musicwalk")
        val session = p.session as MockSession
        val start = core.game.world.map.Location.create(3222, 3218, 0) // Lumbridge: the region's own track
        p.location = start
        p.musicPlayer.isPlaying = false
        core.net.packet.PacketWriteQueue.flush() // the packets queued so far go before the count starts
        session.clear()
        repeat(10) { p.zoneMonitor.updateLocation(start) } // ten location updates in one track's area
        core.net.packet.PacketWriteQueue.flush()
        assertEquals(0, session.getPacketsWithOpcode(4).size, "the ended track rests first (MusicPlayer.REST_TICKS)")
        repeat(core.game.node.entity.player.link.music.MusicPlayer.REST_TICKS) { GameWorld.ticks++; p.musicPlayer.tick(); p.zoneMonitor.updateLocation(start) }
        core.net.packet.PacketWriteQueue.flush()
        assertEquals(1, session.getPacketsWithOpcode(4).size, "then, through every update, the track sent once")
        session.clear()
        val playing = core.game.node.entity.player.link.music.MusicEntry.forId(p.musicPlayer.currentMusicId)
        p.musicPlayer.play(playing) // the player's own click on it in the music tab (MusicTabInterface)
        core.net.packet.PacketWriteQueue.flush()
        assertEquals(1, session.getPacketsWithOpcode(4).size, "a click on the track playing restarts it")
        p.close()
    }
}
